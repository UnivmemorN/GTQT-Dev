"""Cleanroom 0.6.13-alpha L3 acceptance runner for Wave 3 (GT wood_slab + #43 Batch 2 MUI2, DrTech #32 MobEntityHelper + #33C MUI2, Pollution #96B MUI2 + AspectStorageRenderer, QuantumHue #13B, Pack #83-B1/#84-A)."""

from __future__ import annotations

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
    phase="w3",
    probe_source=HERE / "probe/Wave3ClosureProbe.java",
    default_pack=DEV / "work/tp-w3-l3/pack",
    default_rig=DEV / "work/tp-w3-l3/rig",
    default_results=DEV / "work/tp-w3-l3/verification",
    expected_server_markers=(
        "GTQT_W3_PREFLIGHT_OK woodSlab=ok ae2Items=6 ",
        "GTQT_W3_SERVER_RIG_OK machines=9 slabs=2",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=w3 user=" + USER,
        "GTQT_W3_CLIENT_PREFLIGHT_OK creeperXp=5 ",
        "GTQT_W3_SCREENSHOT_OK file=01_gt_charger_mui2.png ",
        "GTQT_W3_SCREENSHOT_OK file=02_drtech_energy_sink_mui2.png ",
        "GTQT_W3_SCREENSHOT_OK file=03_drtech_mob_age_sorter_mui2.png ",
        "GTQT_W3_SCREENSHOT_OK file=04_pollution_mana_plate_mui2.png ",
        "GTQT_W3_SCREENSHOT_OK file=05_wood_slab_and_aspect_tank_3d.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_gt_charger_mui2.png",
        "02_drtech_energy_sink_mui2.png",
        "03_drtech_mob_age_sorter_mui2.png",
        "04_pollution_mana_plate_mui2.png",
        "05_wood_slab_and_aspect_tank_3d.png",
    ),
    server_fatal_markers=("GTQT_W3_SERVER_RIG_FAILED", "GTQT_W3_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_W3_SCREENSHOT_FAILED", "GTQT_W3_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_W3_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_W3_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.common.blocks.wood.WoodSlabModel": ("variant",),
        "gregtech.common.mui.MachineSlotPanel": (),
        "gregtech.common.mui.CoolantHatchPanel": (),
        "com.drppp.drtech.intergations.jei.MobEntityHelper": ("getXp", "getLootTable"),
        "meowmel.pollution.client.textures.custom.AspectStorageRenderer": (),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_176223_P",
        "func_176203_a",
        "field_150350_a",
        "field_71305_c",
        "field_71069_bz",
        "field_71070_bA",
        "func_72877_b",
        "func_82736_K",
        "func_82766_b",
        "func_180263_c",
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
        "func_147108_a",
        "func_71400_g",
        "func_71403_a",
        "func_72882_A",
        "func_184103_al",
        "func_181057_v",
        "field_70170_p",
        "field_70173_aa",
        "field_70165_t",
        "field_70163_u",
        "field_70161_v",
        "func_70005_c_",
        "func_70107_b",
        "func_70047_e",
        "field_70159_w",
        "field_70181_x",
        "field_70179_y",
        "field_70177_z",
        "field_70126_B",
        "field_70125_A",
        "field_70127_C",
        "field_70759_as",
        "field_70758_at",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
    ),
    feature_token_re=re.compile(
        r"(?:gregtech:wood_slab|WoodSlabModel|MachineSlotPanel|CoolantHatchPanel|MobEntityHelper|experienceValue|field_70728_aV|EnergySink|FoodMetaTileEntityMobAgeSorter|FoodMetaTileEntityMobExterminator|AspectStorageRenderer|MetaTileEntityMagicBattery|MetaTileEntityManaPlate|GameRuleMonitorNSetter)",
        re.IGNORECASE,
    ),
)

def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
