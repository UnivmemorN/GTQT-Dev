"""Cleanroom 0.6.13-alpha L3 acceptance runner for Virtual Circuit Card Execution Guarantee."""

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
    phase="virtual_circuit_card",
    probe_source=HERE / "probe/VirtualCircuitCardProbe.java",
    default_pack=DEV / "work/tp-vcc-l3/pack",
    default_rig=DEV / "work/tp-vcc-l3/rig",
    default_results=DEV / "work/tp-vcc-l3/verification",
    expected_server_markers=(
        "GTQT_VCC_PREFLIGHT_OK mods=5/5 mixins=ok ",
        "GTQT_VCC_WIREMILL_EXEC_OK c1_out=2x_wire1x c2_out=1x_wire2x ghost=2 physicalCircuits=0",
        "GTQT_VCC_SIDED_COVER_MIXED_CLEAR_OK outputBlocked=ok shutterBlocked=ok voidCoverBlocked=ok mixedChest=ok cardSwapMerge=ok clear=-1",
        "GTQT_VCC_ME_PATTERN_PROVIDER_OK builtinVirtual=true isolatedBuffers=2 circuits=1,2 physicalCircuits=0",
        "GTQT_VCC_SERVER_RIG_OK allCases=passed",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=virtual_circuit_card user=" + USER,
        "GTQT_VCC_SCREENSHOT_OK file=01_vcc_me_pattern_provider_buffers_gui.png ",
        "GTQT_VCC_SCREENSHOT_OK file=02_vcc_wiremill_virtual_circuit_gui.png ",
        "GTQT_VCC_SCREENSHOT_OK file=03_vcc_hei_circuit_card_recipe.png ",
        "GTQT_VCC_GUIDEQT_AND_CONFIG_OK pages=9 warnings=0 powerUnit=EU terminalStyle=TALL takeOverCpu=false",
        "GTQT_VCC_SCREENSHOT_OK file=04_vcc_guideqt_virtual_circuit.png ",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    expected_screenshots=(
        "01_vcc_me_pattern_provider_buffers_gui.png",
        "02_vcc_wiremill_virtual_circuit_gui.png",
        "03_vcc_hei_circuit_card_recipe.png",
        "04_vcc_guideqt_virtual_circuit.png",
    ),
    server_fatal_markers=(
        "GTQT_VCC_PREFLIGHT_FAILED",
        "GTQT_VCC_SERVER_RIG_FAILED",
    ),
    client_fatal_markers=(
        "GTQT_VCC_CLIENT_FAILED",
        "GTQT_PACK_CLIENT_FAILED",
    ),
    preflight_ok_marker="GTQT_VCC_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_VCC_PREFLIGHT_FAILED",
    mod_symbols={
        "gregtech.api.capability.ICircuitRecipeInput": ("getCircuitInput", "simulate", "tryCommit"),
        "gregtech.api.capability.CircuitIntent": ("getConfiguration",),
        "gregtech.api.capability.impl.AbstractRecipeLogic": ("setWorkingEnabled",),
        "gregtech.api.metatileentity.SimpleMachineMetaTileEntity": ("getGhostCircuitConfig", "setOutputFacing"),
        "gregtech.api.cover.CoverDefinition": ("getCoverById", "createCover"),
        "applygray.common.items.ApplyGrayAeItems": ("CIRCUIT_CARD",),
        "applygray.integration.ae2.circuit.GregTechCircuitPatternDetails": ("virtualize", "unwrap", "getIntent"),
        "applygray.integration.ae2.circuit.CircuitPatternRoutes$Tunnel": ("applygray$isSource",),
        "applygray.integration.ae2.IRecipeBoundInput": ("getCircuitIntent",),
        "applygray.common.metatileentities.multiblock.multiblockpart.MetaTileEntityMEPatternProvider": (
            "getAvailablePatterns", "pushPattern", "getBufferPool", "getPatternSlot",
        ),
        "applygray.common.metatileentities.multiblock.multiblockpart.MetaTileEntityMEPatternProvider$PatternBuffer": (
            "isEmpty", "getItemHandler", "getDualHandler",
        ),
        "ae2.helpers.patternprovider.PatternProviderLogic": (
            "getAvailablePatterns", "pushPattern", "getMaxPatternPushMultiplier", "getUpgrades", "getPatternInv", "updatePatterns", "mainNode",
        ),
        "ae2.api.crafting.CraftingTaskPatterns": ("write", "read"),
        "ae2.core.AEConfig": ("instance", "getSelectedEnergyUnit", "getTerminalStyle"),
        "applygray.common.metatileentities.multiblock.eco.EcoConfig": ("takeOverAeCraftingCpus",),
        "meowmel.guideqt.GuideQT": ("reload", "open"),
        "meowmel.guideqt.GuideQTConfig": ("guideDir",),
        "meowmel.guideqt.content.GuideLoader": ("validate",),
    },
    srg_symbols=(
        "func_71410_x",
        "field_71462_r",
        "field_71439_g",
        "field_71441_e",
        "field_71443_c",
        "field_71440_d",
        "func_147110_a",
        "func_186719_a",
        "func_147108_a",
        "func_71400_g",
        "func_71403_a",
        "func_72882_A",
        "func_70005_c_",
        "func_147114_u",
        "func_147298_b",
        "func_150724_d",
        "func_77973_b",
        "func_77960_j",
        "func_77946_l",
        "func_190916_E",
        "func_190926_b",
        "field_190927_a",
        "func_71218_a",
        "func_184103_al",
        "func_181057_v",
        "field_70170_p",
        "field_70165_t",
        "field_70163_u",
        "field_70161_v",
        "field_71070_bA",
        "field_71069_bz",
        "func_72877_b",
        "func_176223_P",
        "field_150350_a",
        "field_150486_ae",
        "func_180501_a",
    ),
    feature_token_re=re.compile(
        r"(?:GregTechCircuitPatternDetails|CircuitPatternRoutes|CircuitPatternDispatcher|CircuitRecipeInput|MixinPatternProviderLogic|CIRCUIT_CARD|MetaTileEntityMEPatternProvider)",
    ),
)


def main(argv=None) -> None:
    runner.run_l3_probe(CONFIG, argv)


if __name__ == "__main__":
    main()
