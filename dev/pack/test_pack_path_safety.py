"""Sentinel & overlap path-safety tests for stage_cleanroom_pack.py and verify_phase2a_thermal.py."""

from pathlib import Path
import sys
import tempfile
import unittest

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import stage_cleanroom_pack as stg
import verify_phase2a_thermal as vrf


class PackPathSafetyTest(unittest.TestCase):

    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.fake_dev = Path(self._tmp.name) / "dev-root"
        (self.fake_dev / "work").mkdir(parents=True)
        (self.fake_dev / ".git").mkdir()

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def test_stage_out_refuses_non_empty_sentinel_directory_without_staging_marker(self) -> None:
        sentinel_dir = self.fake_dev / "work/sentinel-out"
        sentinel_dir.mkdir(parents=True)
        sentinel_file = sentinel_dir / "do-not-delete.txt"
        sentinel_file.write_text("precious-data", encoding="utf-8")

        with self.assertRaises(RuntimeError):
            stg.validate_stage_out_dir(sentinel_dir, dev_root=self.fake_dev)
        self.assertTrue(sentinel_file.is_file())
        self.assertEqual("precious-data", sentinel_file.read_text(encoding="utf-8"))

    def test_stage_out_accepts_empty_or_marked_directory_and_rejects_git_worktree(self) -> None:
        fresh_out = self.fake_dev / "work/fresh-staged/pack"
        self.assertEqual(fresh_out.resolve(), stg.validate_stage_out_dir(fresh_out, dev_root=self.fake_dev))

        fresh_out.mkdir(parents=True)
        (fresh_out / "runtime-lock.json").write_text("{}", encoding="utf-8")
        stg.write_directory_marker(fresh_out, stg.STAGING_MARKER_FILE, stg.STAGING_MARKER_KIND)
        self.assertEqual(fresh_out.resolve(), stg.validate_stage_out_dir(fresh_out, dev_root=self.fake_dev))

        git_worktree = self.fake_dev / "work/tp-source-worktree"
        git_worktree.mkdir(parents=True)
        (git_worktree / ".git").write_text("gitdir: ../fake\n", encoding="utf-8")
        with self.assertRaises(ValueError):
            stg.validate_stage_out_dir(git_worktree / "pack", dev_root=self.fake_dev)

    def test_verify_runtime_dirs_forbid_rig_overlapping_pack_results_or_source_repos(self) -> None:
        pack_dir = self.fake_dev / "work/l3/pack"
        results_dir = self.fake_dev / "work/l3/verification"
        pack_dir.mkdir(parents=True)

        with self.assertRaises(ValueError):
            vrf.validate_runtime_dirs(pack_dir, pack_dir, results_dir, dev_root=self.fake_dev)
        with self.assertRaises(ValueError):
            vrf.validate_runtime_dirs(pack_dir, pack_dir / "nested-rig", results_dir, dev_root=self.fake_dev)
        with self.assertRaises(ValueError):
            vrf.validate_runtime_dirs(pack_dir, self.fake_dev / "work/l3", results_dir, dev_root=self.fake_dev)
        with self.assertRaises(ValueError):
            vrf.validate_runtime_dirs(pack_dir, results_dir / "rig", results_dir, dev_root=self.fake_dev)
        with self.assertRaises(ValueError):
            vrf.validate_runtime_dirs(
                pack_dir, Path(r"D:\GTQT-Core-1.12.2\rig"), results_dir, dev_root=self.fake_dev
            )

    def test_verify_rig_dir_refuses_non_empty_sentinel_without_rig_marker(self) -> None:
        pack_dir = self.fake_dev / "work/l3/pack"
        results_dir = self.fake_dev / "work/l3/verification"
        rig_dir = self.fake_dev / "work/l3/rig"
        pack_dir.mkdir(parents=True)
        rig_dir.mkdir(parents=True)
        sentinel = rig_dir / "sentinel.txt"
        sentinel.write_text("keep-me", encoding="utf-8")

        with self.assertRaises(RuntimeError):
            vrf.validate_runtime_dirs(pack_dir, rig_dir, results_dir, dev_root=self.fake_dev)
        self.assertTrue(sentinel.is_file())

        stg.write_directory_marker(rig_dir, vrf.RIG_MARKER_FILE, vrf.RIG_MARKER_KIND)
        resolved_pack, resolved_rig, resolved_results = vrf.validate_runtime_dirs(
            pack_dir, rig_dir, results_dir, dev_root=self.fake_dev
        )
        self.assertEqual(rig_dir.resolve(), resolved_rig)
        self.assertEqual(pack_dir.resolve(), resolved_pack)
        self.assertEqual(results_dir.resolve(), resolved_results)

    def test_sync_pack_configs_copies_default_quests_override(self) -> None:
        dst = Path(self._tmp.name) / "staged-side"
        dst.mkdir(parents=True)
        override_quests = Path(self._tmp.name) / "DefaultQuests.json"
        override_quests.write_text('{"questDatabase:9":{}}\n', encoding="utf-8")

        stg.sync_pack_configs(dst, default_quests=override_quests)
        staged = dst / "config" / stg.DEFAULT_QUESTS_REL
        self.assertTrue(staged.is_file())
        self.assertEqual(override_quests.read_text(encoding="utf-8"), staged.read_text(encoding="utf-8"))

        empty_quests = Path(self._tmp.name) / "EmptyQuests.json"
        empty_quests.write_text("", encoding="utf-8")
        with self.assertRaises(ValueError):
            stg.sync_pack_configs(dst, default_quests=empty_quests)

    def test_sync_pack_configs_stages_ae2_and_applygray_configs_and_omits_legacy_ae2(self) -> None:
        dst = Path(self._tmp.name) / "staged-ae2"
        dst.mkdir(parents=True)
        override_quests = Path(self._tmp.name) / "DefaultQuests.json"
        override_quests.write_text('{"questDatabase:9":{}}\n', encoding="utf-8")

        stg.sync_pack_configs(dst, default_quests=override_quests)
        stg.verify_forge_config_sections(
            dst / "config/ae2.cfg",
            {
                "client": ("S:powerUnit=EU",),
                "terminals": ("S:terminalStyle=TALL",),
                "general": ("S:channels=DEFAULT",),
            },
        )
        stg.verify_forge_config_sections(
            dst / "config/applygray-eco.cfg",
            {"general": ("B:takeOverAeCraftingCpus=false",)},
        )
        stg.verify_forge_config_sections(
            dst / "config/applygray/matter-manipulator.cfg",
            {"building": ("B:meEmptying=true", "I:mk3BlocksPerPlace=256")},
        )
        self.assertIn("config/AppliedEnergistics2", stg.OMIT_REL_PATHS)
        self.assertIn("config/futuremc", stg.OMIT_REL_PATHS)
        self.assertIn("applygray-*.jar", stg.REQUIRED_STAGED_MOD_PATTERNS)
        stg.verify_config_lines(dst / "config/fugue.cfg", ('B:"Enable TickCentral Patch"=false',))


if __name__ == "__main__":
    unittest.main()
