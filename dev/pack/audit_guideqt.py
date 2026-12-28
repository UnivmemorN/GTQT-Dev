"""Static validator & anti-drift audit for GTQT official GuideQT pages.

Mirrors StructureLib's GuideLoader/InlineParser/ChartData rules while enforcing:
1. GTQT-Pack never writes protected StructureLib bundled files (`book.json`,
   `settings.json`, `pages/index.md`, `pages/guide/*`, `pages/examples/*`);
2. Every page under `pages/gtqt/` has valid YAML frontmatter, unique IDs,
   acyclic parent references, valid `page:` cross-links, existing assets/structures,
   numeric `<Chart>` tables, and ASCII-safe LaTeX formulas for JLaTeXMath;
3. Key Phase 2.5 numerical invariants match the live GregTech / GTQTCore code.
"""

from __future__ import annotations

import argparse
import csv
import io
import json
import math
from pathlib import Path
import re
import sys

PROTECTED_ROOT_FILES = frozenset({"book.json", "settings.json"})
PROTECTED_PREFIXES = ("pages/index.md", "pages/guide/", "pages/examples/")
ALLOWED_SYNC_SUBDIRS = ("pages/gtqt", "assets/gtqt", "structures/gtqt")
VALID_CHART_TYPES = frozenset({"line", "bar", "pie", "折线", "柱状", "饼图"})
VALID_SIM_KEYS = frozenset({"scene", "preset", "mode", "view", "height"})
KNOWN_SIM_SCENES = frozenset({
    "gtqtcore:process_window",
    "gtqtcore:network_compare",
    "gtqtcore:failure_lab",
})
SIM_SCENE_RE = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_./-]+$")
SIM_TOKEN_RE = re.compile(r"^[a-zA-Z0-9_./-]+$")

FRONTMATTER_RE = re.compile(r"\A---\s*\n(.*?)\n---(?:\s*\n|\Z)", re.DOTALL)
A_HREF_RE = re.compile(r"<a\b[^>]*\bhref\s*=\s*['\"]([^'\"]+)['\"][^>]*>", re.IGNORECASE)
ITEMLINK_PAGE_RE = re.compile(r"<itemlink\b[^>]*\bpage\s*=\s*['\"]([^'\"]+)['\"][^>]*>", re.IGNORECASE)
IMG_MD_RE = re.compile(r"^!\[[^\]]*\]\(([^)]+)\)\s*$")
TAG_ATTR_RE = re.compile(r"([a-zA-Z_][a-zA-Z0-9_-]*)\s*=\s*(?:\"([^\"]*)\"|'([^']*)'|([^\s/>]+))")
DISPLAY_MATH_RE = re.compile(r"\$\$(.*?)\$\$", re.DOTALL)
INLINE_MATH_RE = re.compile(r"(?<!\$)\$(?!\$)([^\n$]+?)(?<!\$)\$(?!\$)")
NON_ASCII_RE = re.compile(r"[^\x00-\x7F]")

PHASE25_ANTI_DRIFT_TOKENS: dict[str, tuple[str, ...]] = {
    "gtqt": ("GTQT 热力与气压指南", "/guideqt validate", "/thermalsim"),
    "gtqt/thermal": (
        "293 K", "0.255", "1000", "1350", "1550", "2200", "超温拒收", "工艺温差", "耐温余量",
        "573 K", "850 K", "1,193 K", "432,000 HU", "864,000 HU", "1,296,000 HU",
        "281–293 K", "120,000 HU", "100 L/t", "1,000 HU/t",
        "256 HU/L", "1,073 K", "1,123 K", "101,325 Pa·L", "4 HU/L", "323 K", "120 EU/L",
        "100 MPa / 1 GPa / 10 GPa", "23 / 23 / 91", "gtqtcore:network_compare", "pcm_storage",
    ),
    "gtqt/pressure": (
        "101.3 kPa", "Pa·L/s", "工艺压强裕量", "105%", "95%",
        "0.25 L", "383 K", "423 K", "463 K", "90%", "85%", "200 tick", "75%", "85.7%", "1784 K",
        "14,960 HU", "16,560 HU", "38,400 EU", "0.2 MPa/t", "pendingOutputs", "REWORK_WAIT", "ingotHot", "25%",
        "1,000 Pa", "2,000 Pa", "96 L/s", "0.001 Pa", "250,000 Pa·L", "576 L/s", "1.0E-5 Pa", "384 L/s", "1,000,000 Pa·L",
        "1,941 K", "1,500 tick", "1,400 K", "17 Pa", "1,132 K", "180 Pa", "353 K", "7.5 HU/t", "15.0 HU/t", "20,000 Pa/tick",
        "gtqtcore:process_window", "gtqtcore:tungsten_steel_gear",
    ),
    "gtqt/exchange": ("573–2200 K", "20%", "2 HU", "1 EU", "1 L", "2 EU", "12%", "64,000 L", "预付有限冷量账本", "5 tick"),
    "gtqt/refrigeration": (
        "25", "200 L", "80 EU", "180 HU", "363 K", "13.9 L/t", "100 L/t",
        "12,000 EU", "10560", "1,440 EU", "12%", "1,200 L", "500 L/t", "2,000 L/t", "3,600 HU/t",
        "64,000 L", "1,080 HU/t", "2,160 HU/t", "4,320 HU/t",
        "77 K", "4.2 K", "780 HU", "1,920 EU", "2,720 HU", "250 L 液氮", "500 L 液氦", "160 tick",
        "848", "20 L/t", "GTQTCore_ThermalRelays.dat", "Settling", "Reclaim", "生产预算",
    ),
    "gtqt/regulator": (
        "红石高开", "红石低开", "热源超出管道或受端耐温", "目标温度上限",
        "等待受端降温", "滞回", "安全调温器", "1,350 K", "1,673 K", "2,200 K", "输入输出热网相连",
    ),
    "gtqt/simulator": (
        "/thermalsim", "/thermalsim compare", "/thermalsim window", "/thermalsim lab",
        "gtqtcore:network_compare", "真空缓冲", "热管保温", "储热缓冲", "相变稳温", "铝硅 PCM", "阀门隔离",
    ),
    "gtqt/troubleshooting": (
        "典型事故与故障复现台", "gtqtcore:failure_lab", "boiler_starve", "pipe_overheat",
        "vacuum_dead_volume", "backpressure_surge", "wall_envelope_breach", "storage_pingpong",
        "/thermalsim lab", "PIPE_TEMP_MISMATCH", "EXCESS_DEAD_VOLUME", "ChamberSafety",
    ),
    "gtqt/virtual_circuit": (
        "applygray:circuit_card",
        "1,920 EU/t",
        "200 tick",
        "ae2:advanced_card",
        "ae2:calculation_processor",
        "72 mB 焊锡",
        "144 mB 锡",
        "36 mB 高级焊接合金",
        "0–32",
        "NO_CONFIG",
        "CUSTOM_ITEM_CONFIG",
        "MoldItemBus",
        "previousRecipe",
        "hasMultipleFormedControllers",
        "MetaTileEntityMEPatternProvider",
        "PatternBuffer",
        "Smart Copy",
        "扇板",
        "末影物品连接覆盖板",
        "物品销毁覆盖板",
    ),
}


def page_id_for(relative_posix: str) -> str:
    if relative_posix == "index.md":
        return "index"
    if relative_posix.endswith("/index.md"):
        return relative_posix[: -len("/index.md")]
    return relative_posix[:-3]


def _parse_attrs(tag_inner: str) -> dict[str, str]:
    attrs: dict[str, str] = {}
    for m in TAG_ATTR_RE.finditer(tag_inner):
        val = m.group(2) if m.group(2) is not None else (m.group(3) if m.group(3) is not None else m.group(4))
        attrs[m.group(1).lower()] = val or ""
    return attrs


def _parse_frontmatter(text: str) -> tuple[dict[str, str], str] | None:
    normalized = text.replace("\r\n", "\n").replace("\r", "\n")
    m = FRONTMATTER_RE.match(normalized)
    if not m:
        return None
    meta: dict[str, str] = {}
    for raw_line in m.group(1).splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if ":" not in line:
            continue
        key, val = line.split(":", 1)
        val = val.strip()
        if len(val) >= 2 and val[0] == val[-1] and val[0] in ("'", '"'):
            val = val[1:-1]
        meta[key.strip().lower()] = val
    return meta, normalized[m.end() :]


def _is_finite_number(text: str) -> bool:
    try:
        v = float(text.strip())
    except ValueError:
        return False
    return not math.isnan(v) and not math.isinf(v)


def _validate_chart_rows(page_id: str, data_lines: list[str], errors: list[str]) -> None:
    if not data_lines:
        errors.append(f"{page_id}: <Chart> has no data rows")
        return
    delimiter = ";" if ("," not in data_lines[0] and ";" in data_lines[0]) else ","
    rows: list[list[str]] = []
    for line in data_lines:
        parsed = next(csv.reader(io.StringIO(line), delimiter=delimiter))
        if any(cell.strip() for cell in parsed):
            rows.append([cell.strip() for cell in parsed])
    if not rows:
        errors.append(f"{page_id}: <Chart> has no non-empty rows")
        return
    cols = max(len(r) for r in rows)
    if cols < 2:
        errors.append(f"{page_id}: <Chart> requires at least 2 columns")
        return
    header = False
    if len(rows) >= 2:
        value_cells = [rows[0][c] for c in range(1, cols) if c < len(rows[0]) and rows[0][c]]
        if value_cells and all(not _is_finite_number(v) for v in value_cells):
            header = True
    start = 1 if header else 0
    if start >= len(rows):
        errors.append(f"{page_id}: <Chart> has header only, no numeric rows")
        return
    for r_idx in range(start, len(rows)):
        row = rows[r_idx]
        for c_idx in range(1, cols):
            cell = row[c_idx] if c_idx < len(row) else ""
            if not cell:
                continue
            if not _is_finite_number(cell):
                errors.append(f"{page_id}: <Chart> row {r_idx + 1} cell {cell!r} is not a finite number")


def _normalize_page_target(raw: str) -> str | None:
    trimmed = raw.strip()
    if trimmed.startswith("page:"):
        trimmed = trimmed[5:].strip()
    elif "://" in trimmed or trimmed.startswith("#"):
        return None
    return trimmed or None


def validate_guideqt_dir(guideqt_dir: Path, *, check_anti_drift: bool = True) -> dict:
    errors: list[str] = []
    if not guideqt_dir.is_dir():
        return {
            "guideqtDir": str(guideqt_dir),
            "pageCount": 0,
            "pages": [],
            "chartCount": 0,
            "simulationCount": 0,
            "linkCount": 0,
            "errors": [f"GuideQT directory does not exist: {guideqt_dir}"],
            "passed": False,
        }

    all_files = sorted(p for p in guideqt_dir.rglob("*") if p.is_file())
    for fpath in all_files:
        rel = fpath.relative_to(guideqt_dir).as_posix()
        rel_low = rel.lower()
        if rel_low in PROTECTED_ROOT_FILES or any(rel_low == p or rel_low.startswith(p) for p in PROTECTED_PREFIXES):
            errors.append(f"Protected StructureLib bundled path must not exist in pack overrides: {rel}")
            continue
        if not any(rel_low.startswith(prefix + "/") for prefix in ALLOWED_SYNC_SUBDIRS):
            errors.append(f"Unexpected file outside GTQT GuideQT namespace {ALLOWED_SYNC_SUBDIRS}: {rel}")

    pages_dir = guideqt_dir / "pages"
    pages: dict[str, dict] = {}
    if not pages_dir.is_dir():
        errors.append(f"Missing pages directory under {guideqt_dir}")
    else:
        for md_file in sorted(pages_dir.rglob("*.md")):
            rel = md_file.relative_to(pages_dir).as_posix()
            fallback_id = page_id_for(rel)
            try:
                raw_text = md_file.read_text(encoding="utf-8")
            except OSError as exc:
                errors.append(f"Could not read {rel}: {exc}")
                continue
            parsed = _parse_frontmatter(raw_text)
            if parsed is None:
                errors.append(f"{rel}: missing YAML frontmatter (--- ... ---)")
                continue
            meta, body = parsed
            page_id = meta.get("id") or fallback_id
            if page_id in pages:
                errors.append(f"Duplicate GuideQT page id {page_id!r} ({rel})")
                continue
            if not meta.get("title"):
                errors.append(f"{page_id}: missing frontmatter 'title'")
            if "position" not in meta:
                errors.append(f"{page_id}: missing frontmatter 'position'")
            else:
                try:
                    int(meta["position"])
                except ValueError:
                    errors.append(f"{page_id}: frontmatter 'position' must be an integer, got {meta['position']!r}")
            pages[page_id] = {
                "id": page_id,
                "rel": rel,
                "title": meta.get("title", ""),
                "parent": meta.get("parent", ""),
                "body": body,
            }

    # Validate parent links and acyclicity
    for pid, info in pages.items():
        parent = info["parent"]
        if parent and parent not in pages:
            errors.append(f"{pid}: parent {parent!r} does not exist")
            continue
        seen = {pid}
        cur = parent
        while cur:
            if cur in seen:
                errors.append(f"{pid}: cyclic parent chain involving {cur!r}")
                break
            seen.add(cur)
            cur = pages.get(cur, {}).get("parent", "")

    # Validate body links, assets, charts, simulation fences, and JLaTeXMath ASCII safety
    chart_count = 0
    simulation_count = 0
    link_count = 0
    for pid, info in pages.items():
        body = info["body"]
        for m in A_HREF_RE.finditer(body):
            target = _normalize_page_target(m.group(1))
            if target is not None:
                link_count += 1
                if target not in pages:
                    errors.append(f"{pid}: broken page link {m.group(1)!r} -> {target!r}")
        for m in ITEMLINK_PAGE_RE.finditer(body):
            target = _normalize_page_target(m.group(1))
            if target is not None:
                link_count += 1
                if target not in pages:
                    errors.append(f"{pid}: broken ItemLink page {target!r}")

        for math_match in DISPLAY_MATH_RE.finditer(body):
            if NON_ASCII_RE.search(math_match.group(1)):
                errors.append(f"{pid}: display LaTeX contains non-ASCII characters (unsafe for JLaTeXMath): {math_match.group(1).strip()!r}")
        body_no_display = DISPLAY_MATH_RE.sub("", body)
        for math_match in INLINE_MATH_RE.finditer(body_no_display):
            if NON_ASCII_RE.search(math_match.group(1)):
                errors.append(f"{pid}: inline LaTeX contains non-ASCII characters (unsafe for JLaTeXMath): {math_match.group(1).strip()!r}")

        lines = body.splitlines()
        i = 0
        while i < len(lines):
            trimmed = lines[i].strip()
            low = trimmed.lower()
            if trimmed == "```simulation":
                simulation_count += 1
                close_idx = -1
                for j in range(i + 1, len(lines)):
                    if lines[j].strip() == "```":
                        close_idx = j
                        break
                if close_idx < 0:
                    errors.append(f"{pid}: unclosed ```simulation block at line {i + 1}")
                    break
                body_len = close_idx - i - 1
                if body_len > 32:
                    errors.append(f"{pid}: ```simulation block exceeds 32 lines ({body_len})")
                params: dict[str, str] = {}
                for k in range(i + 1, close_idx):
                    raw_line = lines[k]
                    if len(raw_line) > 256:
                        errors.append(f"{pid}: ```simulation line {k + 1} exceeds 256 characters")
                    cleaned = raw_line.split("#", 1)[0].strip()
                    if not cleaned:
                        continue
                    if len(params) >= 16:
                        errors.append(f"{pid}: ```simulation block exceeds 16 parameters")
                        break
                    if ":" not in cleaned:
                        errors.append(f"{pid}: ```simulation line {k + 1} missing 'key: value'")
                        continue
                    key, val = cleaned.split(":", 1)
                    key = key.strip()
                    val = val.strip()
                    if key == "view":
                        key = "mode"
                    if key not in VALID_SIM_KEYS:
                        errors.append(f"{pid}: ```simulation unknown parameter {key!r}")
                        continue
                    if key in params:
                        errors.append(f"{pid}: ```simulation duplicate parameter {key!r}")
                        continue
                    if key == "scene":
                        if not SIM_SCENE_RE.match(val):
                            errors.append(f"{pid}: ```simulation invalid scene id {val!r}")
                        elif check_anti_drift and val not in KNOWN_SIM_SCENES:
                            errors.append(f"{pid}: ```simulation unregistered GTQT scene {val!r}")
                    elif key in ("preset", "mode"):
                        if not (SIM_TOKEN_RE.match(val) or SIM_SCENE_RE.match(val)):
                            errors.append(f"{pid}: ```simulation invalid {key} value {val!r}")
                    elif key == "height":
                        try:
                            int(val)
                        except ValueError:
                            errors.append(f"{pid}: ```simulation invalid height {val!r}")
                    params[key] = val
                if "scene" not in params:
                    errors.append(f"{pid}: ```simulation block missing required 'scene' parameter")
                i = close_idx + 1
                continue
            elif trimmed.startswith("```"):
                close_idx = -1
                for j in range(i + 1, len(lines)):
                    if lines[j].strip().startswith("```"):
                        close_idx = j
                        break
                if close_idx >= 0:
                    i = close_idx + 1
                    continue
            if low.startswith("<chart"):
                chart_count += 1
                inner = trimmed[1 : trimmed.find(">")] if ">" in trimmed else trimmed[1:]
                attrs = _parse_attrs(inner)
                chart_type = attrs.get("type")
                if chart_type and chart_type.lower() not in VALID_CHART_TYPES:
                    errors.append(f"{pid}: unknown <Chart> type {chart_type!r}")
                src = attrs.get("src", "").strip()
                if src:
                    if not (guideqt_dir / src).is_file():
                        errors.append(f"{pid}: missing <Chart> src file {src!r}")
                elif trimmed.endswith("/>"):
                    errors.append(f"{pid}: self-closing <Chart/> without src")
                else:
                    close_idx = -1
                    for j in range(i + 1, len(lines)):
                        if lines[j].strip().lower().startswith("</chart"):
                            close_idx = j
                            break
                    if close_idx < 0:
                        errors.append(f"{pid}: unclosed <Chart> block at line {i + 1}")
                    else:
                        data_lines = [
                            lines[k]
                            for k in range(i + 1, close_idx)
                            if lines[k].strip() and not lines[k].strip().startswith("#")
                        ]
                        _validate_chart_rows(pid, data_lines, errors)
                        i = close_idx
            elif low.startswith("<structure"):
                inner = trimmed[1 : trimmed.find(">")] if ">" in trimmed else trimmed[1:]
                attrs = _parse_attrs(inner)
                gt_id = attrs.get("gt", "").strip()
                blueprint = attrs.get("blueprint", "").strip()
                if gt_id:
                    if ":" not in gt_id:
                        errors.append(f"{pid}: <Structure gt=...> must be modid:key, got {gt_id!r}")
                elif blueprint:
                    if not (guideqt_dir / "structures" / f"{blueprint}.nbt").is_file():
                        errors.append(f"{pid}: missing structure blueprint structures/{blueprint}.nbt")
            elif low.startswith(("<image ", "<floatingimage ", "<csvtable ")):
                inner = trimmed[1 : trimmed.find(">")] if ">" in trimmed else trimmed[1:]
                attrs = _parse_attrs(inner)
                src = attrs.get("src", "").strip()
                if src and not (guideqt_dir / src).is_file():
                    errors.append(f"{pid}: missing referenced file {src!r}")
            else:
                img_m = IMG_MD_RE.match(trimmed)
                if img_m:
                    src = img_m.group(1).strip()
                    if src and not (guideqt_dir / src).is_file():
                        errors.append(f"{pid}: missing markdown image {src!r}")
            i += 1

    if check_anti_drift:
        for req_pid, tokens in PHASE25_ANTI_DRIFT_TOKENS.items():
            if req_pid not in pages:
                errors.append(f"Missing required Phase 2.5 GuideQT page: {req_pid}")
                continue
            combined = pages[req_pid]["title"] + "\n" + pages[req_pid]["body"]
            for tok in tokens:
                if tok not in combined:
                    errors.append(f"Anti-drift check failed for {req_pid}: missing expected token {tok!r}")

    return {
        "guideqtDir": str(guideqt_dir),
        "pageCount": len(pages),
        "pages": sorted(pages.keys()),
        "chartCount": chart_count,
        "simulationCount": simulation_count,
        "linkCount": link_count,
        "errors": errors,
        "passed": len(errors) == 0,
    }


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dir", type=Path, required=True, help="path to overrides/config/guideQT directory")
    parser.add_argument("--no-anti-drift", action="store_true", help="skip Phase 2.5 numerical anti-drift assertions")
    args = parser.parse_args(argv)
    report = validate_guideqt_dir(args.dir, check_anti_drift=not args.no_anti_drift)
    print(json.dumps(report, indent=2, ensure_ascii=False))
    return 0 if report["passed"] else 1


if __name__ == "__main__":
    sys.exit(main())
