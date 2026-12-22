"""Cleanroom 0.6.13-alpha L3 acceptance runner for Thermal & Pressure Phase 2.5.

Uses shared `l3_probe_runner.py` + `probe/ProbeCommon.java` to verify:
1. Dedicated-server preflight (`GTQT_PHASE25_PREFLIGHT_OK`) confirming:
   - zero client-linkage leaks across PR 2.5-A / 2.5-B / 2.5-C shared classes;
   - L2 Refrigerant Regenerator `80 EU / 180 HU` recipe + Mixer `200 L` (circuit 25) & `1000 L` (circuit 24);
   - survival craftability audit of Phase 3 reuse targets (`1504`, `1905`, `1906`, `1907`).
2. Live L2 Refrigerant Regenerator (`80 EU / 180 HU` + break/replace condenser heat debt NBT);
3. Live VacuumFreezer + External Cold Exchange (`842`) partial settlement (`hotFreeSpace=24 L`) + `HOT_OUTPUT_FULL`
   cutoff + live bottleneck UI;
4. Live `CoverHeatRegulator` native redstone (`HIGH` / `LOW`) on free host face + live telemetry UI +
   `HeatTrendPanel` 3-state margin popup;
5. Live Vacuum Chamber -> `gtqtcore_pressure_details` (`PressureTrendWidget`) -> `ThermalSimPanel` guided A/B
   (`import_current`, `copy_a_to_b`, `differences`, 4 presets) -> `?` `GuideQuickHelpPanel` -> tick-deferred
   GuideQT bridge;
6. Live GuideQT `GuideQTConfig.updateDefaults` 2-launch persistence + `GuideLoader.validate` (0 warnings, all 7
   `gtqt` pages) + `<Chart>` & JLaTeXMath rendering on `gtqt/refrigeration`;
7. Six native 1280x720 FBO `.png` screenshots with zero crash/Groovy/recipe/asset hygiene errors.
"""

from __future__ import annotations

import hashlib
from pathlib import Path
import re
import sys

HERE = Path(__file__).resolve().parent
DEV = HERE.parents[1]
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

from client import USER
import l3_probe_runner as runner

CONFIG = runner.L3ProbeConfig(
    phase="phase25",
    probe_source=HERE / "probe/Phase25ThermalPressureProbe.java",
    default_pack=DEV / "work/tp-phase25-l3/pack",
    default_rig=DEV / "work/tp-phase25-l3/rig",
    default_results=DEV / "work/tp-phase25-l3/verification",
    expected_server_markers=(
        "GTQT_PHASE25_PREFLIGHT_OK ",
        "GTQT_PHASE25_PHASE3_CRAFTABILITY_AUDIT ",
        "GTQT_PHASE25_L2_REGEN_OK ",
        "GTQT_PHASE25_COLD_PARTIAL_OK ",
        "GTQT_PHASE25_REGULATOR_REDSTONE_OK ",
        "GTQT_PHASE25_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_PHASE25_SCREENSHOT_OK file=01_external_cold_exchange_bottleneck_mui2.png ",
        "GTQT_PHASE25_SCREENSHOT_OK file=02_heat_regulator_redstone_telemetry_mui2.png ",
        "GTQT_PHASE25_SCREENSHOT_OK file=03_heat_trend_3state_margin_mui2.png ",
        "GTQT_PHASE25_SIM_GUIDED_OK ",
        "GTQT_PHASE25_SCREENSHOT_OK file=04_thermal_sim_guided_ab_import_mui2.png ",
        "GTQT_PHASE25_SCREENSHOT_OK file=05_guide_quick_help_popup_mui2.png ",
        "GTQT_PHASE25_GUIDEQT_OK ",
        "GTQT_PHASE25_SCREENSHOT_OK file=06_guideqt_refrigeration_chart.png ",
        "GTQT_PACK_CLIENT_OK phase=phase25 user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_external_cold_exchange_bottleneck_mui2.png",
        "02_heat_regulator_redstone_telemetry_mui2.png",
        "03_heat_trend_3state_margin_mui2.png",
        "04_thermal_sim_guided_ab_import_mui2.png",
        "05_guide_quick_help_popup_mui2.png",
        "06_guideqt_refrigeration_chart.png",
    ),
    server_fatal_markers=("GTQT_PHASE25_SERVER_RIG_FAILED", "GTQT_PHASE25_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_PHASE25_SCREENSHOT_FAILED", "GTQT_PHASE25_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_PHASE25_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_PHASE25_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.heat.ExternalThermalExchangeEngine": ("diagnoseHeat", "diagnoseCold"),
        "meowmel.gtqtcore.api.thermal.ThermalSimSnapshot": ("heatExchange", "imported"),
        "meowmel.gtqtcore.api.thermal.ThermalSimDiagnosis": ("analyze",),
        "meowmel.gtqtcore.api.thermal.ThermalPresets": ("PIPE_INSULATION", "THERMAL_STORAGE"),
        "meowmel.gtqtcore.client.gui.thermal.ThermalSimPanel": (
            "getPresetId",
            "getResultA",
            "getResultB",
        ),
        "meowmel.gtqtcore.client.gui.thermal.GuideQuickHelpPanel": ("openPending",),
        "gregtech.common.covers.CoverHeatRegulator": (
            "setRedstoneMode",
            "getRedstoneMode",
            "getThermalStatus",
            "getLastPassedHu",
            "getRemainingQuota",
            "isPassAllowed",
        ),
        "gregtech.api.heat.HeatTrendBuffer": ("marginKind",),
        "gregtech.api.mui.widget.HeatTrendPanel": ("SYNC_KEY",),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_180495_p",
        "func_175623_d",
        "func_176223_P",
        "func_177972_a",
        "func_177958_n",
        "func_177956_o",
        "func_177952_p",
        "func_71410_x",
        "field_71462_r",
        "field_71443_c",
        "field_71440_d",
        "func_147110_a",
        "func_186719_a",
        "field_71439_g",
        "field_71441_e",
        "field_71442_b",
        "func_147108_a",
        "func_71400_g",
        "func_71403_a",
        "func_72882_A",
        "func_187099_a",
        "func_184103_al",
        "func_181057_v",
        "field_70170_p",
        "field_70173_aa",
        "field_70165_t",
        "field_70163_u",
        "field_70161_v",
        "func_70634_a",
        "func_70005_c_",
        "field_71070_bA",
        "field_71069_bz",
        "field_193380_a",
        "func_77571_b",
        "func_77989_b",
        "func_77960_j",
        "func_190926_b",
        "func_190916_E",
        "func_77946_l",
        "func_77976_d",
        "func_190920_e",
        "field_150350_a",
        "field_150451_bX",
        "func_74763_f",
        "func_82737_E",
        "func_77973_b",
        "field_190927_a",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:GuideQT|GuideQuickHelpPanel|ThermalSimSnapshot|ThermalSimDiagnosis|CoverHeatRegulator|HeatTrend|ExternalThermalExchange|L2Refrigerant)",
        re.IGNORECASE,
    ),
)


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def verify_guideqt_disk_persistence(pack_dir: Path, result_dir: Path) -> None:
    src_pages = pack_dir / "client/config/guideQT/pages/gtqt"
    dst_pages = result_dir / "client/game/config/guideQT/pages/gtqt"
    if not src_pages.is_dir():
        raise RuntimeError(f"Missing staged GuideQT pages in pack: {src_pages}")
    if not dst_pages.is_dir():
        raise RuntimeError(f"Missing runtime GuideQT pages after Cleanroom launch: {dst_pages}")
    expected = {p.name: _sha256(p) for p in sorted(src_pages.glob("*.md"))}
    actual = {p.name: _sha256(p) for p in sorted(dst_pages.glob("*.md"))}
    if len(expected) != 7 or actual != expected:
        raise RuntimeError(f"GuideQT pages/gtqt mismatch after launch: expected={sorted(expected)} actual={sorted(actual)}")
    if not (result_dir / "client/game/config/guideQT/book.json").is_file():
        raise RuntimeError("StructureLib did not seed/update book.json alongside pages/gtqt")


def main(argv=None) -> None:
    receipt = runner.run_l3_probe(CONFIG, argv)
    if receipt.name == "result.json":
        import json

        data = json.loads(receipt.read_text(encoding="utf-8"))
        verify_guideqt_disk_persistence(Path(data["packDir"]), receipt.parent)
        print("GUIDEQT_DISK_PERSISTENCE_OK", receipt.parent / "client/game/config/guideQT/pages/gtqt", flush=True)


if __name__ == "__main__":
    main()
