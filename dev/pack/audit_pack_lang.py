"""Merged full-pack Minecraft 1.12.2 localization audit with source attribution.

Merges all staged client mod JARs (applying gtqtpackcompat last to match its @Mod after:*
dependency order) plus ResourceLoader `resources/<domain>/lang/` overlays, then audits
placeholder count/type mismatches, unescaped percent risks, and duplicated `key=key=` prefixes.
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass, asdict
import json
from pathlib import Path
import re
import sys
import zipfile

DEV = Path(__file__).resolve().parents[2]
DEFAULT_CLIENT = DEV / "work/step3-cleanroom-fullpack/pack/client"

# Matches Java Formatter specifiers (excluding space flag so "50% speed" / "99% This" are inspected separately).
FORMAT_SPEC_RE = re.compile(
    r"%(?P<pct>%)|%(?:(?P<index>[1-9]\d*)\$)?(?P<flags>[-+#0,(]*)(?P<width>\d+)?(?:\.(?P<prec>\d+))?(?P<conv>[sSdDfFeEgGxXoOcCbBhH])"
)
# MC 1.12.2 Locale.java normalizes %[d|f] (with optional index/width/precision) to %[index$]s.
MC_LOCALE_NUMERIC_RE = re.compile(r"%(\d+\$)?[\d.]*[df]")
# Matches an unescaped percent followed by space + ASCII letter (classic "99% This" String.format trap).
UNESCAPED_PERCENT_SPACE_WORD_RE = re.compile(r"(?<!%)(?:%%)*%\s+[A-Za-z]")
# Keys guarded by GTQTPackCompat overrides that must stay 100% clean in the merged pack.
GUARDED_OVERRIDE_KEYS = (
    "hei.tooltip.organizer.2",
    "hei.tooltip.organizer.3",
    "hei.tooltip.organizer.5",
    "hei.tooltip.autocraft.wrong_container",
    "hei.tooltip.search.title",
    "hei.tooltip.search.info",
    "hei.tooltip.search.note",
    "hei.tooltip.search.mode.both",
    "hei.tooltip.search.mode.input",
    "hei.tooltip.search.mode.output",
    "hei.tooltip.search.mode.none",
    "key.hei.bookmarkNewGroup",
    "key.hei.bookmarkNewGroupToTop",
    "key.hei.moveGroupUp",
    "key.hei.moveGroupDown",
    "key.hei.previousCategory",
    "key.hei.nextCategory",
    "config.jei.category.disabledRecipeCategoryUids",
    "config.jei.category.disabledRecipeCategoryUids.comment",
    "config.jei.misc.configButtonPosition",
    "config.jei.misc.configButtonPosition.comment",
    "config.jei.misc.holdToDragGhostIngredients",
    "config.jei.misc.holdToDragGhostIngredients.comment",
    "genetics.gui.analyst.mutations.chance",
    "botania.armorset.manasteel.desc",
    "botania.armorset.terrasteel.desc0",
    "botania.armorset.manaweave.desc0",
    "tooltip.bloodmagic.diviner.currentRitual",
    "commands.bloodmagic.bind.success",
    "commands.bloodmagic.network.syphon.success",
    "thaumicaugmentation.text.mirror_link",
    "gui.reactor.failSafe.txt",
)


@dataclass
class LangEntry:
    value: str
    source: str
    domain: str


@dataclass
class SpecInfo:
    raw: str
    index: int | None
    conv: str


def parse_lang_lines(text: str) -> list[tuple[str, str]]:
    entries: list[tuple[str, str]] = []
    for raw_line in text.splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in raw_line:
            continue
        key, value = raw_line.split("=", 1)
        key = key.strip()
        if key:
            entries.append((key, value))
    return entries


def extract_specifiers(text: str) -> list[SpecInfo]:
    specs: list[SpecInfo] = []
    for match in FORMAT_SPEC_RE.finditer(text):
        if match.group("pct"):
            continue
        conv = match.group("conv")
        end = match.end()
        # Ignore uppercase named tokens like %MODNAME or %STEAM while preserving exact
        # Java/MC Formatter specifiers (including %sns, %scontroller, %sbulk, %scoolant).
        if conv.isupper() and end < len(text) and (text[end].isalnum() or text[end] == "_"):
            continue
        idx_str = match.group("index")
        specs.append(SpecInfo(raw=match.group(0), index=int(idx_str) if idx_str else None, conv=conv))
    return specs


def required_arg_slots(specs: list[SpecInfo]) -> dict[int, set[str]]:
    """Map 1-based argument slot index -> set of conversion families ('s', 'd', 'f', etc.)."""
    slots: dict[int, set[str]] = {}
    implicit = 0
    for spec in specs:
        if spec.index is not None:
            pos = spec.index
        else:
            implicit += 1
            pos = implicit
        slots.setdefault(pos, set()).add(spec.conv.lower())
    return slots


def count_unescaped_percents(text: str) -> int:
    count = 0
    i = 0
    n = len(text)
    while i < n:
        if text[i] == "%":
            j = i + 1
            while j < n and text[j] == "%":
                j += 1
            if (j - i) % 2 == 1:
                count += 1
            i = j
        else:
            i += 1
    return count


def jar_load_priority(jar_path: Path) -> tuple[int, str]:
    low = jar_path.name.casefold()
    # GTQTPackCompat declares after:* dependencies on overridden mods so its lang files apply after them.
    if low.startswith("gtqtpackcompat"):
        return (2, low)
    if low.startswith(("gregtech-", "gtqtcore-", "drtech-", "pollution-", "gtqtgalaxy-", "quantumhue-")):
        return (1, low)
    return (0, low)


def merge_client_lang(client_dir: Path) -> tuple[dict[str, dict[str, LangEntry]], list[dict]]:
    """Merge all en_us and zh_cn entries from client/mods/*.jar and client/resources/."""
    merged: dict[str, dict[str, LangEntry]] = {"en_us": {}, "zh_cn": {}}
    dup_key_prefixes: list[dict] = []

    mods_dir = client_dir / "mods"
    if not mods_dir.is_dir():
        raise FileNotFoundError(f"Missing client mods directory: {mods_dir}")

    jars = sorted((p for p in mods_dir.glob("*.jar") if p.is_file()), key=jar_load_priority)
    for jar_path in jars:
        with zipfile.ZipFile(jar_path) as archive:
            for member in sorted(archive.namelist()):
                low = member.lower()
                if not low.startswith("assets/") or "/lang/" not in low or not low.endswith(".lang"):
                    continue
                parts = member.split("/")
                if len(parts) != 4 or parts[2].lower() != "lang":
                    continue
                lang_name = parts[3][:-5].lower()
                if lang_name not in merged:
                    continue
                domain = parts[1]
                source = f"mods/{jar_path.name}!/{member}"
                text = archive.read(member).decode("utf-8", errors="replace")
                for key, value in parse_lang_lines(text):
                    merged[lang_name][key] = LangEntry(value=value, source=source, domain=domain)

    resources_dir = client_dir / "resources"
    if resources_dir.is_dir():
        for lang_file in sorted(resources_dir.rglob("*.lang")):
            if not lang_file.is_file():
                continue
            lang_name = lang_file.stem.lower()
            if lang_name not in merged:
                continue
            rel = lang_file.relative_to(resources_dir).as_posix()
            domain = rel.split("/", 1)[0]
            source = f"resources/{rel}"
            text = lang_file.read_text(encoding="utf-8", errors="replace")
            for key, value in parse_lang_lines(text):
                merged[lang_name][key] = LangEntry(value=value, source=source, domain=domain)

    for lang_name, entries in merged.items():
        for key, entry in sorted(entries.items()):
            if entry.value.startswith(key + "="):
                dup_key_prefixes.append({
                    "lang": lang_name,
                    "key": key,
                    "value": entry.value,
                    "source": entry.source,
                })

    return merged, dup_key_prefixes


def audit_merged_lang(merged: dict[str, dict[str, LangEntry]], dup_key_prefixes: list[dict]) -> dict:
    en_map = merged["en_us"]
    zh_map = merged["zh_cn"]

    placeholder_mismatches: list[dict] = []
    arg_type_mismatches: list[dict] = []
    unescaped_percent_risks: list[dict] = []

    for key in sorted(set(en_map) & set(zh_map)):
        en_entry = en_map[key]
        zh_entry = zh_map[key]
        en_specs = extract_specifiers(en_entry.value)
        zh_specs = extract_specifiers(zh_entry.value)
        en_slots = required_arg_slots(en_specs)
        zh_slots = required_arg_slots(zh_specs)
        en_arity = max(en_slots, default=0)
        zh_arity = max(zh_slots, default=0)

        if en_arity != zh_arity:
            placeholder_mismatches.append({
                "key": key,
                "enArity": en_arity,
                "zhArity": zh_arity,
                "enSpecs": [s.raw for s in en_specs],
                "zhSpecs": [s.raw for s in zh_specs],
                "enValue": en_entry.value,
                "zhValue": zh_entry.value,
                "enSource": en_entry.source,
                "zhSource": zh_entry.source,
            })
        elif en_arity > 0:
            # Check per-slot conversion compatibility (e.g. %d vs %s swap like syphon.success / mirror_link)
            incompatible = {}
            for slot in sorted(set(en_slots) | set(zh_slots)):
                en_convs = en_slots.get(slot, set())
                zh_convs = zh_slots.get(slot, set())
                # If en uses a numeric specifier (%d/%f) and zh uses %s at the same slot (or vice versa),
                # and another slot has the opposite, that indicates swapped argument order.
                if en_convs != zh_convs and (("d" in en_convs or "f" in en_convs) != ("d" in zh_convs or "f" in zh_convs)):
                    incompatible[str(slot)] = {"en": sorted(en_convs), "zh": sorted(zh_convs)}
            if incompatible:
                arg_type_mismatches.append({
                    "key": key,
                    "slotDiffs": incompatible,
                    "enValue": en_entry.value,
                    "zhValue": zh_entry.value,
                    "enSource": en_entry.source,
                    "zhSource": zh_entry.source,
                })

        # Unescaped percent risk: en uses %% (escaped for String.format) while zh uses single unescaped %,
        # or either side has "% <Letter>" which fails String.format (e.g. "99% This").
        if "%%" in en_entry.value and count_unescaped_percents(zh_entry.value) > len(zh_specs):
            unescaped_percent_risks.append({
                "lang": "zh_cn",
                "key": key,
                "reason": "en_us escapes %% but zh_cn has unescaped %",
                "enValue": en_entry.value,
                "zhValue": zh_entry.value,
                "source": zh_entry.source,
            })

    for lang_name, entries in merged.items():
        for key, entry in sorted(entries.items()):
            if UNESCAPED_PERCENT_SPACE_WORD_RE.search(entry.value):
                # Thaumcraft research.* pages and Tinker modifier.*.desc use I18n.translateToLocal
                # without String.format, so standalone "15% chance" is intentional when no format args exist.
                if (
                    key.startswith(("research.", "modifier."))
                    and not extract_specifiers(entry.value)
                    and "%%" not in entry.value
                ):
                    continue
                unescaped_percent_risks.append({
                    "lang": lang_name,
                    "key": key,
                    "reason": "unescaped '% <word>' fails String.format",
                    "value": entry.value,
                    "source": entry.source,
                })

    guarded_issues: list[dict] = []
    mismatch_keys = {item["key"] for item in placeholder_mismatches}
    type_mismatch_keys = {item["key"] for item in arg_type_mismatches}
    dup_keys = {item["key"] for item in dup_key_prefixes}
    percent_keys = {item["key"] for item in unescaped_percent_risks}

    for key in GUARDED_OVERRIDE_KEYS:
        if key not in en_map and key not in zh_map:
            guarded_issues.append({"key": key, "issue": "missing_both"})
            continue
        if key not in zh_map:
            guarded_issues.append({"key": key, "issue": "missing_zh_cn", "enSource": en_map[key].source})
        if key in mismatch_keys:
            guarded_issues.append({"key": key, "issue": "placeholder_mismatch"})
        if key in type_mismatch_keys:
            guarded_issues.append({"key": key, "issue": "arg_type_mismatch"})
        if key in dup_keys:
            guarded_issues.append({"key": key, "issue": "dup_key_prefix"})
        if key in percent_keys:
            guarded_issues.append({"key": key, "issue": "unescaped_percent_risk"})

    return {
        "enKeyCount": len(en_map),
        "zhKeyCount": len(zh_map),
        "placeholderMismatchCount": len(placeholder_mismatches),
        "argTypeMismatchCount": len(arg_type_mismatches),
        "dupKeyPrefixCount": len(dup_key_prefixes),
        "unescapedPercentRiskCount": len(unescaped_percent_risks),
        "guardedOverrideKeyCount": len(GUARDED_OVERRIDE_KEYS),
        "guardedOverrideIssues": guarded_issues,
        "placeholderMismatches": placeholder_mismatches,
        "argTypeMismatches": arg_type_mismatches,
        "dupKeyPrefixes": dup_key_prefixes,
        "unescapedPercentRisks": unescaped_percent_risks,
    }


def audit_client_dir(client_dir: Path) -> dict:
    merged, dup_key_prefixes = merge_client_lang(client_dir)
    report = audit_merged_lang(merged, dup_key_prefixes)
    report["clientDir"] = str(client_dir)
    return report


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--client", type=Path, default=DEFAULT_CLIENT, help="staged client pack directory")
    parser.add_argument("--json", type=Path, default=None, help="optional JSON output report path")
    parser.add_argument(
        "--fail-on-guarded",
        action="store_true",
        help="exit non-zero if any guarded GTQTPackCompat override key has an issue",
    )
    parser.add_argument(
        "--fail-on-gtqt",
        action="store_true",
        help="exit non-zero if any GTQT-owned mod JAR has a placeholder mismatch or dup-key prefix",
    )
    return parser.parse_args(argv)


def find_gtqt_issues(report: dict) -> list[dict]:
    gtqt_prefixes = (
        "mods/gregtech-",
        "mods/gtqtcore-",
        "mods/drtech-",
        "mods/pollution-",
        "mods/gtqtgalaxy-",
        "mods/quantumhue-",
        "mods/gtqtpackcompat-",
    )

    def is_gtqt(source: str) -> bool:
        return source.casefold().startswith(gtqt_prefixes)

    hits: list[dict] = []
    for item in report["placeholderMismatches"]:
        if is_gtqt(item["enSource"]) or is_gtqt(item["zhSource"]):
            hits.append({"kind": "placeholderMismatch", **item})
    for item in report["argTypeMismatches"]:
        if is_gtqt(item["enSource"]) or is_gtqt(item["zhSource"]):
            hits.append({"kind": "argTypeMismatch", **item})
    for item in report["dupKeyPrefixes"]:
        if is_gtqt(item["source"]):
            hits.append({"kind": "dupKeyPrefix", **item})
    for item in report["unescapedPercentRisks"]:
        if is_gtqt(item["source"]):
            hits.append({"kind": "unescapedPercentRisk", **item})
    return hits


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    report = audit_client_dir(args.client.resolve(strict=True))
    gtqt_issues = find_gtqt_issues(report)
    report["gtqtOwnedIssues"] = gtqt_issues

    if args.json is not None:
        args.json.parent.mkdir(parents=True, exist_ok=True)
        args.json.write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    print(
        f"LANG AUDIT {report['clientDir']}: "
        f"en={report['enKeyCount']} zh={report['zhKeyCount']} "
        f"placeholderMismatches={report['placeholderMismatchCount']} "
        f"argTypeMismatches={report['argTypeMismatchCount']} "
        f"dupKeyPrefixes={report['dupKeyPrefixCount']} "
        f"unescapedPercentRisks={report['unescapedPercentRiskCount']} "
        f"guardedIssues={len(report['guardedOverrideIssues'])} "
        f"gtqtOwnedIssues={len(gtqt_issues)}"
    )

    if args.fail_on_guarded and report["guardedOverrideIssues"]:
        print("GUARDED OVERRIDE ISSUES:", json.dumps(report["guardedOverrideIssues"], ensure_ascii=False), file=sys.stderr)
        return 1
    if args.fail_on_gtqt and gtqt_issues:
        print("GTQT OWNED LANG ISSUES:", json.dumps(gtqt_issues[:20], ensure_ascii=False), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
