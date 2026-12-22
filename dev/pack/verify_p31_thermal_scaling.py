"""Cleanroom 0.6.13-alpha L3 acceptance runner for Thermal & Pressure P3.1-A/B.

Uses shared `l3_probe_runner.py` + `probe/ProbeCommon.java` to verify:
1. Dedicated-server preflight (`GTQT_P31_PREFLIGHT_OK`) confirming:
   - zero client-linkage leaks across P3.1-A/B shared classes;
   - MTE registrations 840 (HV), 843 (EV), 844 (IV), 842 (64,000 L dual tanks);
   - single canonical HEI recipe (100 L / 80 EU / 1 t) + live survival recipes for EV/IV regenerators and
     Titanium/TungstenSteel serpentine blocks.
2. Live EV (843) & IV (844) L2 Refrigerant Regenerators + max-size 11x17 TungstenSteel HeatRadiator (1017,
   radiator_tier=3, area=135, AIR max=4,320 HU/t), including mixed-tier rejection, 363 K 3,600 HU/t export
   through an insulated 16x TungstenSteel heat conductor into an IV heat hatch, and break/replace heat debt NBT;
3. Live VacuumFreezer + External Cold Exchange (842) with 64,000 L tanks: partial settlement near 64,000 L
   (24 L free -> exact 24 EU credit -> HOT_OUTPUT_FULL cutoff), recovery + 5-tick prepaid ledger batching
   (exact mass conservation every tick, pick-block non-mutation, fresh item stackability);
4. Live GuideQT autoUpdate=true 2-launch persistence + GuideLoader.validate (0 warnings, all 7 gtqt pages) +
   updated P3.1-AB refrigeration page rendering;
5. Four native 1280x720 FBO .png screenshots with zero crash/Groovy/recipe/asset hygiene errors.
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
    phase="p31",
    probe_source=HERE / "probe/P31ThermalScalingProbe.java",
    default_pack=DEV / "work/tp-p31ab-l3/pack",
    default_rig=DEV / "work/tp-p31ab-l3/rig",
    default_results=DEV / "work/tp-p31ab-l3/verification",
    expected_server_markers=(
        "GTQT_P31_PREFLIGHT_OK ",
        "GTQT_P31_IV_REGEN_RADIATOR_OK ",
        "GTQT_P31_EV_REGEN_OK ",
        "GTQT_P31_COLD_LEDGER_OK ",
        "GTQT_P31_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P31_SCREENSHOT_OK file=01_l2_regenerator_iv_mui2.png ",
        "GTQT_P31_SCREENSHOT_OK file=02_heat_radiator_tungstensteel_mui2.png ",
        "GTQT_P31_SCREENSHOT_OK file=03_external_cold_exchange_64kl_mui2.png ",
        "GTQT_P31_GUIDEQT_OK ",
        "GTQT_P31_SCREENSHOT_OK file=04_guideqt_p31_refrigeration.png ",
        "GTQT_PACK_CLIENT_OK phase=p31 user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_l2_regenerator_iv_mui2.png",
        "02_heat_radiator_tungstensteel_mui2.png",
        "03_external_cold_exchange_64kl_mui2.png",
        "04_guideqt_p31_refrigeration.png",
    ),
    server_fatal_markers=("GTQT_P31_SERVER_RIG_FAILED", "GTQT_P31_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P31_SCREENSHOT_FAILED", "GTQT_P31_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P31_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P31_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.heat.PrepaidColdLedger": ("settle", "flushHot", "snapshot", "restore"),
        "meowmel.gtqtcore.api.heat.ThermalExchangeSnapshot": ("heat", "cold"),
        "meowmel.gtqtcore.api.heat.L2Regeneration": ("HV", "EV", "IV"),
        "meowmel.gtqtcore.api.heat.ExternalThermalExchangeEngine": ("COLD_TANK_CAPACITY_L", "diagnoseCold"),
        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityExternalThermalExchange": (
            "getPrepaidColdLiters",
            "getPendingHotReturnLiters",
            "getExchangeSnapshot",
        ),
        "meowmel.gtqtcore.common.metatileentities.electric.logic.RefrigerantCondenser": ("getProfile",),
        "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator": (
            "getRadiatorTier",
            "getMaxDissipationRate",
            "getArea",
        ),
        "meowmel.gtqtcore.common.blocks.BlockSerpentine": ("casings",),
        "meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities": (
            "L2_REFRIGERANT_REGENERATOR",
            "L2_REFRIGERANT_REGENERATOR_EV",
            "L2_REFRIGERANT_REGENERATOR_IV",
            "EXTERNAL_COLD_EXCHANGE_MODULE",
            "HEAT_RADIATOR",
        ),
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
        "func_70005_c_",
        "field_71070_bA",
        "field_71069_bz",
        "field_193380_a",
        "func_77571_b",
        "func_77989_b",
        "func_77960_j",
        "func_190926_b",
        "func_190916_E",
        "func_77973_b",
        "field_190927_a",
        "func_74763_f",
        "func_74781_a",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:PrepaidColdLedger|L2Regeneration|L2Refrigerant|ExternalThermalExchange|HeatRadiator|BlockSerpentine|serpentine|GuideQT)",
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
        raise RuntimeError(
            f"GuideQT pages/gtqt mismatch after launch: expected={sorted(expected)} actual={sorted(actual)}"
        )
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
