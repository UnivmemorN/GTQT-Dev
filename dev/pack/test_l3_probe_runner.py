"""Offline L3 harness tests. Only the compiler and symbol tests invoke JDK tools."""

import io
from pathlib import Path
import queue
import subprocess
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import client
import l3_probe_runner as l3
import stage_cleanroom_pack as staging
import verify_batch as batch


class ProbeRunnerTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)

    def test_log_observer_precedes_queue_and_preserves_receipts(self):
        lines = ["ready\n", "player joined\n", "RIG_FAILED\n"]
        events, out, observed = queue.Queue(), io.StringIO(), []
        batch.pump_log(SimpleNamespace(stdout=lines), out, events,
                       on_line=lambda line: observed.append((events.qsize(), line)))
        self.assertEqual(list(enumerate([*lines, None])), observed)
        self.assertEqual([*lines, None], [events.get_nowait() for _ in observed])
        self.assertEqual("".join(lines), out.getvalue())

    def test_abort_terminates_hidden_client_and_closes_handles(self):
        process, thread, desktop = Mock(), Mock(), Mock()
        winproc = Mock()
        winproc.CreateProcess.return_value = (process, thread, 1, 2)
        event = Mock(WAIT_TIMEOUT=258, WAIT_OBJECT_0=0)
        event.WaitForSingleObject.side_effect = [258, 258, 258, 0]
        modules = dict(win32con=Mock(), win32event=event, win32process=winproc,
                       win32service=Mock(CreateDesktop=Mock(return_value=desktop)), pywintypes=Mock())
        check = Mock(side_effect=[None, "SERVER_RIG_FAILED tick=1"])
        with patch.dict(sys.modules, modules), patch.object(client.os, "set_handle_inheritable"):
            with self.assertRaisesRegex(RuntimeError, "SERVER_RIG_FAILED tick=1"):
                client.hidden_client(["unused.exe"], self.root, self.root / "client.log", 600, abort_check=check)
        self.assertEqual(2, check.call_count)
        winproc.TerminateProcess.assert_called_once_with(process, 1)
        thread.Close.assert_called_once()
        process.Close.assert_called_once()
        desktop.CloseDesktop.assert_called_once()

    def test_watch_preserves_first_failure_through_eof(self):
        watch = l3._ServerWatch(("RIG_FAILED",))
        watch("joined\n")
        self.assertFalse(watch.reason)
        watch("RIG_FAILED tick=2\n")
        watch(None)
        self.assertIn("RIG_FAILED tick=2", watch.reason)
        eof = l3._ServerWatch(())
        eof(None)
        self.assertTrue(eof.reason)
        crash = l3._ServerWatch(())
        crash("This crash report has been saved to: crash.txt")
        self.assertIn("crash.txt", crash.reason)

    def test_tail_detects_marker_split_across_polls(self):
        path = self.root / "latest.log"
        tail = l3._LogTail(path, ("SCREENSHOT_FAILED",))
        self.assertIsNone(tail.check())
        path.write_bytes(b"init\nSCREENSHOT_")
        self.assertIsNone(tail.check())
        with path.open("ab") as out:
            out.write(b"FAILED stage=2\n")
        self.assertIn("SCREENSHOT_FAILED", tail.check())

    def test_ready_requires_both_markers_in_either_order(self):
        ready, ok = 'Done! For help, type "help"', "PREFLIGHT_OK"
        for pair in [(ready, ok), (ok, ready)]:
            with self.subTest(pair=pair):
                events = queue.Queue()
                for line in (*pair, "next receipt"):
                    events.put(line)
                self.assertEqual(ready, l3.wait_server_ready_fail_fast(events, 1, preflight_ok_marker=ok))
                self.assertEqual("next receipt", events.get_nowait())

    def test_preflight_failure_before_or_after_ready_is_fatal(self):
        for lines in [("PREFLIGHT_FAILED",), ("For help, type", "PREFLIGHT_FAILED")]:
            with self.subTest(lines=lines):
                events = queue.Queue()
                for line in lines:
                    events.put(line)
                with self.assertRaisesRegex(RuntimeError, "PREFLIGHT_FAILED"):
                    l3.wait_server_ready_fail_fast(events, 1, preflight_ok_marker="PREFLIGHT_OK",
                                                   preflight_failed_marker="PREFLIGHT_FAILED")

    def test_rejected_server_preflight_never_launches_client(self):
        config = l3.L3ProbeConfig("demo", self.root / "Demo.java", self.root / "pack",
                                  self.root / "rig", self.root / "results",
                                  preflight_ok_marker="PREFLIGHT_OK", preflight_failed_marker="PREFLIGHT_FAILED")
        server = Mock(stdout=io.StringIO("For help, type\nPREFLIGHT_FAILED missing recipe\n"),
                      stdin=io.StringIO(), returncode=1)
        server.poll.return_value = 1
        args = SimpleNamespace(rig_dir=config.default_rig, timeout=1)
        with patch.object(subprocess, "Popen", return_value=server), patch.object(client, "hidden_client") as launch:
            with self.assertRaisesRegex(RuntimeError, "PREFLIGHT_FAILED missing recipe"):
                l3._run_pair(config, args, self.root, ["unused.exe"], {})
            launch.assert_not_called()

    def test_staged_mod_and_srg_symbols_match_exactly(self):
        source = self.root / "Fixture.java"
        source.write_text("package test; public class Fixture { private int amount; "
                          "public boolean ready(int n) { return n >= amount; } }", encoding="ascii")
        subprocess.run([l3.JAVAC_EXE, "--release", "8", "-proc:none", "-d", self.root, source], check=True)
        mods = self.root / "mods"
        mods.mkdir()
        jar = mods / "fixture.jar"
        with ZipFile(jar, "w") as archive:
            archive.write(self.root / "test/Fixture.class", "test/Fixture.class")
        loader = self.root / "loader.jar"
        with ZipFile(loader, "w") as archive:
            archive.writestr("deobf_data-1.12.2.tsrg",
                             "fa net/minecraft/util/EnumFacing\n\tn field_82609_l\n"
                             "et net/minecraft/util/math/BlockPos\n\ta (Lfa;)Let; func_177972_a\n")
        l3.verify_probe_symbols({"test.Fixture": ("ready", "ready:(I)Z", "amount:I")},
                                ("field_82609_l", "func_177972_a"), mods_dir=mods, cleanroom_jar=loader)
        for missing in ("read", "ready:(J)Z"):
            with self.subTest(missing=missing):
                with self.assertRaises(ValueError) as exc:
                    l3.verify_probe_symbols({"test.Fixture": (missing,)}, (), jars=(jar,), cleanroom_jar=loader)
                self.assertIn(missing, str(exc.exception))
        with self.assertRaisesRegex(ValueError, "func_177972_b"):
            l3.verify_probe_symbols({}, ("func_177972_b",), cleanroom_jar=loader)

    def test_compile_common_and_phase_targets_java8_and_preserves_launch_classpath(self):
        mods = HERE.parents[1] / "work/tp-phase2d1-l3/pack/server/mods"
        jars = [jar for stem in ("gregtech", "gtqtcore", "modularui") for jar in mods.glob(stem + "*.jar")]
        libraries = l3.CLIENT_VERSION_JSON.parents[2] / "libraries"
        log4j = list(libraries.glob("org/apache/logging/log4j/log4j-api/*/log4j-api-*.jar"))
        if not l3.LOADER.is_file() or not log4j or not any(p.name.startswith("gregtech") for p in jars):
            self.skipTest("Requires cached Cleanroom 0.6.13-alpha, Log4j API and staged GregTech")
        runtime = [l3.LOADER, *log4j]
        launch = runtime.copy()
        phase = self.root / "Phase.java"
        phase.write_text("class Phase { gtqtprobe.ProbeCommon common; }", encoding="ascii")
        with patch.object(subprocess, "run", wraps=subprocess.run) as run:
            jar = l3.compile_probe_jar(self.root, runtime, [l3.PROBE_COMMON, phase], "probe.jar",
                                       compile_only_jars=jars)
        command = run.call_args.args[0]
        self.assertEqual("8", command[command.index("--release") + 1])
        self.assertIn("-proc:none", command)
        self.assertEqual(launch, runtime)
        with ZipFile(jar) as archive:
            self.assertIn("Phase.class", archive.namelist())
            self.assertIn("gtqtprobe/ProbeCommon.class", archive.namelist())
            for name in archive.namelist():
                self.assertTrue(name.startswith("gtqtprobe/ProbeCommon") or name == "Phase.class")
                self.assertEqual(52, int.from_bytes(archive.read(name)[6:8], "big"))

    def test_reject_overlapping_paths_and_repository(self):
        pack, rig, results = (self.root / name for name in ("pack", "rig", "results"))
        pack.mkdir()
        repo = self.root / "checkout"
        repo.mkdir()
        (repo / ".git").touch()
        for paths in [(pack, pack, results), (pack, self.root / "rig/../pack/server", results),
                      (pack, self.root, results), (pack, results / "rig", results),
                      (pack, rig, pack / "results"), (pack, repo / "rig", results)]:
            with self.subTest(paths=paths), self.assertRaises(ValueError):
                l3.validate_runtime_dirs(*paths)

    def test_nonempty_rig_requires_matching_marker(self):
        pack, rig, results = (self.root / name for name in ("pack", "rig", "results"))
        pack.mkdir()
        rig.mkdir()
        sentinel = rig / "sentinel"
        sentinel.write_bytes(b"keep")
        for kind in (None, "other-purpose"):
            if kind:
                staging.write_directory_marker(rig, l3.RIG_MARKER_FILE, kind)
            with self.assertRaises(RuntimeError):
                l3.validate_runtime_dirs(pack, rig, results)
        staging.write_directory_marker(rig, l3.RIG_MARKER_FILE, l3.RIG_MARKER_KIND)
        self.assertEqual((pack.resolve(), rig.resolve(), results.resolve()),
                         l3.validate_runtime_dirs(pack, rig, results))
        self.assertEqual(b"keep", sentinel.read_bytes())


if __name__ == "__main__":
    unittest.main()
