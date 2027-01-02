"""Cleanroom 0.6.13-alpha L3 acceptance runner for P3.5-D (Metallurgy Heat/Pressure Governance, Graded Casting Yield & Arc Furnace Remelt)."""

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
    phase="p35d",
    probe_source=HERE / "probe/P35dMetallurgyGovernanceProbe.java",
    default_pack=DEV / "work/tp-p35d-l3/pack",
    default_rig=DEV / "work/tp-p35d-l3/rig",
    default_results=DEV / "work/tp-p35d-l3/verification",
    expected_server_markers=(
        "GTQT_P35D_PREFLIGHT_OK alloys=21 gtScrap=15 gtqtScrap=6 castingRecipes=42 l3Recipes=6 l3Pressure=3 heiProps=true remeltRecipes=21 vacuumFallbacks=42 bootstrapSafe=true",
        "GTQT_P35D_ABS_849_OK ",
        "GTQT_P35D_BARE_VF_OK ",
        "GTQT_P35D_L3_GATE_OK ",
        "GTQT_P35D_CASTING_OK ",
        "GTQT_P35D_REMELT_OK scrap=gtqtcore:enriched_naquadah_alloy ",
        "GTQT_P35D_ME_HATCH_SERVER_OK ",
        "GTQT_P35D_SERVER_RIG_OK ",
    ),
    expected_client_markers=(
        "GTQT_P35D_SCREENSHOT_OK file=01_abs_849_preheat_mui2.png ",
        "GTQT_P35D_SCREENSHOT_OK file=02_casting_850_pressure_mui2.png ",
        "GTQT_P35D_SCREENSHOT_OK file=03_cryogenic_freezer_mode3_casting_mui2.png ",
        "GTQT_P35D_MUI_TOOLTIP_MODNAME_OK ",
        "GTQT_P35D_ME_BUS_HOVER_OK ",
        "GTQT_P35D_SCREENSHOT_OK file=08_me_output_bus_tooltip_mui2.png ",
        "GTQT_P35D_SCREENSHOT_OK file=04_controlled_casting_hei.png ",
        "GTQT_P35D_SCREENSHOT_OK file=05_scrap_billet_arc_remelt_hei.png ",
        "GTQT_P35D_SCREENSHOT_OK file=06_l3_cryogenic_hssg_hei.png ",
        "GTQT_P35D_ME_HATCH_CLIENT_OK ",
        "GTQT_P35D_SCREENSHOT_OK file=07_cryogenic_freezer_me_hatch_ctm_3d.png ",
        "GTQT_PACK_CLIENT_OK phase=p35d user=" + USER,
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_abs_849_preheat_mui2.png",
        "02_casting_850_pressure_mui2.png",
        "03_cryogenic_freezer_mode3_casting_mui2.png",
        "04_controlled_casting_hei.png",
        "05_scrap_billet_arc_remelt_hei.png",
        "06_l3_cryogenic_hssg_hei.png",
        "07_cryogenic_freezer_me_hatch_ctm_3d.png",
        "08_me_output_bus_tooltip_mui2.png",
    ),
    server_fatal_markers=("GTQT_P35D_SERVER_RIG_FAILED", "GTQT_P35D_PREFLIGHT_FAILED"),
    client_fatal_markers=("GTQT_P35D_SCREENSHOT_FAILED", "GTQT_P35D_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    preflight_ok_marker="GTQT_P35D_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_P35D_PREFLIGHT_FAILED",
    mod_symbols={
        "meowmel.gtqtcore.api.metallurgy.MetallurgyAlloy": (
            "forMaterial",
            "matches",
            "isExempt",
            "coldLiters",
            "fallbackEu",
            "HSSG",
            "HSSE",
            "NAQUADAH_ALLOY",
            "TRINAQUADALLOY",
            "INCOLOY_MA_956",
            "HASTELLOY_W",
            "STELLITE",
            "SUPER_AUSTENITIC_STAINLESS_STEEL_904_L",
            "MAR_M_200_STEEL",
            "MAR_M_200_CE_STEEL",
            "ABYSSALALLOY",
            "ENRICHED_NAQUADAH_ALLOY",
            "HIGH_DURABILITY_COMPOUND_STEEL",
        ),
        "meowmel.gtqtcore.api.unification.material.GTQTMaterials": (
            "EnrichedNaquadahAlloy",
            "L2RefrigerantCold",
            "L2RefrigerantHot",
        ),
        "meowmel.gtqtcore.api.recipes.CastingCharge": (
            "of",
            "values",
            "material",
            "scrap",
            "ingots",
            "molten",
            "identify",
            "alloy",
        ),
        "meowmel.gtqtcore.api.recipes.L3Operation": (
            "identify",
            "HSSG",
            "HSSE",
            "NAQUADAH_ALLOY",
        ),
        "meowmel.gtqtcore.api.recipes.properties.CastingPressureProperty": (
            "getInstance",
        ),
        "meowmel.gtqtcore.api.recipes.properties.CastingCoolingProperty": (
            "getInstance",
        ),
        "meowmel.gtqtcore.api.recipes.GTQTRecipeMaps": (
            "CONTROLLED_CASTING_RECIPES",
            "L3_CRYOGENIC_RECIPES",
        ),
        "meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities": (
            "ABS_ATMOSPHERE_PREHEAT_MODULE",
            "CASTING_PRESSURE_MODULE",
            "CRYOGENIC_FREEZER",
            "EXTERNAL_COLD_EXCHANGE_MODULE",
        ),
        "meowmel.gtqtcore.api.unification.ore.GTQTOrePrefix": (
            "scrapBillet",
        ),
        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityMetallurgyAttachment": (
            "getPressureContainer",
            "getLivePressurePa",
            "getBindingStatus",
            "isWorkingEnabled",
            "setWorkingEnabled",
        ),
        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityAbsAtmospherePreheatModule": (
            "isRefining",
            "setRefining",
            "getHeatReceiver",
            "availablePreheatHu",
            "consumePreheatHu",
            "getSpeedPercent",
        ),
        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityCastingPressureModule": (
            "findBound",
        ),
        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityExternalThermalExchange": (
            "getColdTank",
            "getHotTank",
            "getStatus",
            "getLastCreditEu",
            "setWorkingEnabled",
        ),
        "meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCryogenicFreezer": (
            "getCasingState",
            "isL3Mode",
            "getL3Status",
            "getL3ProgressTicks",
            "isCastingMode",
            "isPrecisionCasting",
            "toggleCastingMode",
            "getCastingStatus",
            "getCastingProgressTicks",
            "getCastingParallel",
            "getMaxCastingParallel",
            "getCastingRatedPerTick",
            "getPendingIngots",
            "getPendingScrap",
            "getPendingHotL2",
            "setRecipeMapIndex",
            "writeItemStackData",
            "getItemStackLimit",
        ),
        "gregtech.api.metatileentity.MetaTileEntity": (
            "setMuffled",
            "getCapability",
            "getImportItems",
            "getExportItems",
            "getImportFluids",
            "getExportFluids",
        ),
        "gregtech.common.metatileentities.multi.electric.MetaTileEntityAlloyBlastSmelter": (
            "getCasingState",
            "getCurrentTemperature",
        ),
        "gregtech.common.metatileentities.multi.electric.MetaTileEntityVacuumFreezer": (
            "getCasingState",
        ),
        "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityMultiblockPart": (
            "getController",
            "isAttachedToMultiBlock",
            "getCasingBlock",
            "getBaseTexture",
        ),
        "applygray.common.ApplyGrayMetaTileEntities": (
            "FLUID_EXPORT_HATCH_ME",
            "ITEM_EXPORT_BUS_ME",
        ),
    },
    srg_symbols=(
        "func_175625_s",
        "func_180501_a",
        "func_180495_p",
        "func_176223_P",
        "field_150350_a",
        "field_150348_b",
        "func_72877_b",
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
        "func_70634_a",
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
        "func_177958_n",
        "func_177956_o",
        "func_177952_p",
        "field_71070_bA",
        "field_71069_bz",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
        "func_190916_E",
        "func_190920_e",
        "func_190926_b",
        "func_77946_l",
        "func_77976_d",
        "func_77973_b",
        "func_77960_j",
        "func_77982_d",
        "func_74764_b",
        "func_110646_a",
        "field_190927_a",
    ),
    feature_token_re=re.compile(
        r"(?:MetallurgyAlloy|MetallurgyGovernance|CastingYield|ContinuousCasting|"
        r"ControlledCasting|CastingCharge|AbsAtmospherePreheat|CastingPressure|"
        r"MetallurgyAttachment|scrap_billet|scrapBillet)",
        re.IGNORECASE,
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
