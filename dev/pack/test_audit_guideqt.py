"""Unit tests for audit_guideqt.py and client-only GuideQT staging."""

from pathlib import Path
import sys
import tempfile
import unittest

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

import audit_guideqt as ag
import stage_cleanroom_pack as stg


class GuideQTAuditTest(unittest.TestCase):

    def setUp(self) -> None:
        self._tmp = tempfile.TemporaryDirectory()
        self.root = Path(self._tmp.name) / "guideQT"
        (self.root / "pages/gtqt").mkdir(parents=True)

    def tearDown(self) -> None:
        self._tmp.cleanup()

    def _write(self, rel: str, content: str) -> None:
        target = self.root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8")

    def test_valid_minimal_tree_passes_without_anti_drift(self) -> None:
        self._write("pages/gtqt/index.md", "---\ntitle: Root\nposition: 1\n---\n# Root\n<a href=\"page:gtqt/sub\">Sub</a>\n")
        self._write(
            "pages/gtqt/sub.md",
            "---\ntitle: Sub\nparent: gtqt\nposition: 10\n---\n$$Q = C \\cdot (T - 293)$$\n"
            "<Chart type=\"bar\" title=\"Demo\">\nA,Val\nX,10\nY,20.5\n</Chart>\n",
        )
        rep = ag.validate_guideqt_dir(self.root, check_anti_drift=False)
        self.assertTrue(rep["passed"], rep["errors"])
        self.assertEqual(2, rep["pageCount"])
        self.assertEqual(1, rep["chartCount"])
        self.assertEqual(1, rep["linkCount"])

    def test_rejects_protected_structurelib_paths(self) -> None:
        self._write("book.json", "{}")
        self._write("pages/gtqt/index.md", "---\ntitle: Root\nposition: 1\n---\n# Root\n")
        rep = ag.validate_guideqt_dir(self.root, check_anti_drift=False)
        self.assertFalse(rep["passed"])
        self.assertTrue(any("Protected StructureLib bundled path" in e for e in rep["errors"]))

    def test_rejects_broken_link_non_numeric_chart_and_cjk_latex(self) -> None:
        self._write(
            "pages/gtqt/index.md",
            "---\ntitle: Root\nposition: 1\n---\n"
            "<a href=\"page:gtqt/missing\">Broken</a>\n"
            "$Q_{\\text{排热}}$\n"
            "<Chart type=\"bar\">\nK,V\nX,not_a_num\n</Chart>\n",
        )
        rep = ag.validate_guideqt_dir(self.root, check_anti_drift=False)
        self.assertFalse(rep["passed"])
        joined = "\n".join(rep["errors"])
        self.assertIn("broken page link", joined)
        self.assertIn("non-ASCII", joined)
        self.assertIn("not a finite number", joined)

    def test_sync_guideqt_client_preserves_other_files_and_updates_gtqt_namespace(self) -> None:
        self._write("pages/gtqt/index.md", "---\ntitle: Root\nposition: 1\n---\n# Root\n")
        dst = Path(self._tmp.name) / "client"
        (dst / "config/guideQT").mkdir(parents=True)
        (dst / "config/guideQT/settings.json").write_text('{"autoUpdate":true}', encoding="utf-8")
        # Patch anti-drift off for isolated minimal tree test
        orig = ag.validate_guideqt_dir
        try:
            ag.validate_guideqt_dir = lambda d, **kw: orig(d, check_anti_drift=False)
            stg.sync_guideqt_client(dst, self.root)
        finally:
            ag.validate_guideqt_dir = orig
        self.assertTrue((dst / "config/guideQT/pages/gtqt/index.md").is_file())
        self.assertEqual('{"autoUpdate":true}', (dst / "config/guideQT/settings.json").read_text(encoding="utf-8"))

    def test_validates_simulation_fences(self) -> None:
        self._write(
            "pages/gtqt/index.md",
            "---\ntitle: Root\nposition: 1\n---\n"
            "```simulation\nscene: gtqtcore:process_window\npreset: gtqtcore:tungsten_steel_gear\nview: tp\nheight: 280\n```\n",
        )
        rep = ag.validate_guideqt_dir(self.root, check_anti_drift=False)
        self.assertTrue(rep["passed"], rep["errors"])
        self.assertEqual(1, rep["simulationCount"])

        self._write(
            "pages/gtqt/bad.md",
            "---\ntitle: Bad\nparent: gtqt\nposition: 2\n---\n"
            "```simulation\nscene: bad_id\nunknown: 1\nheight: tall\n```\n",
        )
        rep_bad = ag.validate_guideqt_dir(self.root, check_anti_drift=False)
        self.assertFalse(rep_bad["passed"])
        joined = "\n".join(rep_bad["errors"])
        self.assertIn("invalid scene id", joined)
        self.assertIn("unknown parameter", joined)
        self.assertIn("invalid height", joined)

    def test_anti_drift_requires_virtual_circuit_page_and_tokens(self) -> None:
        self._write("pages/gtqt/index.md", "---\ntitle: GTQT 热力与气压指南\nposition: 5\n---\n/guideqt validate /thermalsim\n")
        self._write(
            "pages/gtqt/virtual_circuit.md",
            "---\ntitle: AE2 虚拟电路卡与 ME 样板总成\nparent: gtqt\nposition: 80\n---\napplygray:circuit_card\n",
        )
        rep = ag.validate_guideqt_dir(self.root, check_anti_drift=True)
        self.assertFalse(rep["passed"])
        joined = "\n".join(rep["errors"])
        self.assertIn("gtqt/virtual_circuit", joined)
        self.assertIn("MetaTileEntityMEPatternProvider", joined)


if __name__ == "__main__":
    unittest.main()
