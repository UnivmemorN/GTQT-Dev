"""Capture three live Cleanroom player journeys and audit the same pack's recipe and quest graph."""

from __future__ import annotations

import json
from pathlib import Path
import re
import shutil
import sys

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

from analyze_pack_progression import run_audit
from client import USER
import l3_probe_runner as runner

ROOT = HERE.parents[1] / "work/tp-ai-playtest-l3"
SOURCE = HERE / "probe/AiPlaytestAndAuditProbe.java"
SHOTS = (
    "01_j1_guideqt_index.png",
    "02_j1_guideqt_thermal.png",
    "03_j1_thermalsim_window.png",
    "04_j1_external_thermal_exchange_gui.png",
    "05_j1_thermal_storage_gui.png",
    "06_j1_l2_regenerator_gui.png",
    "07_j2_industrial_farm_gui.png",
    "08_j2_electric_baking_oven_gui.png",
    "09_j2_crop_manager_gui.png",
    "10_j3_life_garden_gui.png",
    "11_j3_annihilation_generator_gui.png",
    "12_j3_locked_safe_gui.png",
)
SRG_SYMBOLS = tuple(sorted(set(re.findall(r'"((?:func|field)_\d+_\w+|NORMAL)"', SOURCE.read_text(encoding="utf-8")))))
MOD_SYMBOLS = {
    "meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities": (
        "EXTERNAL_HEAT_EXCHANGE_MODULE:Lmeowmel/gtqtcore/common/metatileentities/electric/MetaTileEntityExternalThermalExchange;",
        "THERMAL_STORAGE:Lmeowmel/gtqtcore/common/metatileentities/multi/steam/heat/MetaTileEntityThermalStorage;",
        "L2_REFRIGERANT_REGENERATOR:Lmeowmel/gtqtcore/common/metatileentities/electric/MetaTileEntityL2RefrigerantRegenerator;",
        "CRYOGENIC_FREEZER:Lmeowmel/gtqtcore/common/metatileentities/multi/electric/MetaTileEntityCryogenicFreezer;",
    ),
    "com.drppp.drtech.common.metaTileEntities.DrTechMetaTileEntities": (
        "INDUSTRIAL_FARM:Lcom/meowmel/cropQT/machine/MetaTileEntityIndustrialFarm;",
        "CROP_MANAGER:[Lcom/meowmel/cropQT/machine/MetaTileEntityCropManager;",
        "ANNIHILATION_GENERATOR:Lcom/drppp/drtech/common/metaTileEntities/muti/electric/generator/AnnihilationGenerator;",
    ),
    "com.drppp.drtech.common.metaTileEntities.FoodMetaTileEntities": (
        "LARGE_ELECTRIC_BAKING_OVEN:Lcom/drppp/drtech/common/metaTileEntities/muti/electric/food/FoodMetaTileEntityElectricBakingOven;",
    ),
    "meowmel.pollution.common.metatileentity.PollutionMetaTileEntities": (
        "Muti_Dan_De_Life_On:Lmeowmel/pollution/common/metatileentity/multiblock/generator/MetaTileEntityMultiDanDeLifeOn;",
    ),
    "gregtech.common.metatileentities.MetaTileEntities": (
        "LOCKED_SAFE:Lgregtech/common/metatileentities/storage/MetaTileEntityLockedSafe;",
    ),
    "gregtech.common.metatileentities.storage.MetaTileEntityLockedSafe": (
        "usesMui2:()Z", "generateUnlockComponents:()V",
        "buildUI:(Lcom/cleanroommc/modularui/factory/PosGuiData;Lcom/cleanroommc/modularui/value/sync/PanelSyncManager;Lcom/cleanroommc/modularui/screen/UISettings;)Lcom/cleanroommc/modularui/screen/ModularPanel;",
    ),
    "gregtech.api.metatileentity.MetaTileEntity": (
        "metaTileEntityId:Lnet/minecraft/util/ResourceLocation;", "usesMui2:()Z",
        "getStackForm:()Lnet/minecraft/item/ItemStack;", "getBlock:()Lgregtech/api/block/machines/BlockMachine;",
        "setFrontFacing:(Lnet/minecraft/util/EnumFacing;)V",
        "onPlacement:(Lnet/minecraft/entity/EntityLivingBase;)V", "isMuffled:()Z", "toggleMuffled:()V",
    ),
    "gregtech.api.metatileentity.interfaces.IGregTechTileEntity": (
        "setMetaTileEntity:(Lgregtech/api/metatileentity/MetaTileEntity;)Lgregtech/api/metatileentity/MetaTileEntity;",
        "getMetaTileEntity:()Lgregtech/api/metatileentity/MetaTileEntity;",
    ),
    "gregtech.api.mui.factory.MetaTileEntityGuiFactory": (
        "open:(Lnet/minecraft/entity/player/EntityPlayer;Lgregtech/api/metatileentity/MetaTileEntity;)V",
    ),
    "gregtech.api.GregTechAPI": ("mteManager:Lgregtech/api/metatileentity/registry/MTEManager;",),
    "gregtech.api.metatileentity.registry.MTEManager": ("getRegistries:()Ljava/util/Collection;",),
    "gregtech.api.GTValues": ("VN:[Ljava/lang/String;",),
    "gregtech.api.util.GTUtility": ("getTierByVoltage:(J)B",),
    "gregtech.api.recipes.RecipeMap": (
        "getRecipeMaps:()Ljava/util/List;", "unlocalizedName:Ljava/lang/String;", "getMaxInputs:()I",
        "getMaxOutputs:()I", "getMaxFluidInputs:()I", "getMaxFluidOutputs:()I",
        "getRecipeList:()Ljava/util/Collection;",
        "getPrimaryRecipeCategory:()Lgregtech/api/recipes/category/GTRecipeCategory;",
    ),
    "gregtech.api.recipes.category.GTRecipeCategory": ("getUniqueID:()Ljava/lang/String;",),
    "gregtech.api.recipes.Recipe": (
        "getInputs:()Ljava/util/List;", "getFluidInputs:()Ljava/util/List;",
        "getAllItemOutputs:()Ljava/util/List;", "getAllFluidOutputs:()Ljava/util/List;", "getEUt:()J",
        "getDuration:()I",
    ),
    "gregtech.api.recipes.ingredients.GTRecipeInput": (
        "getInputStacks:()[Lnet/minecraft/item/ItemStack;",
        "getInputFluidStack:()Lnet/minecraftforge/fluids/FluidStack;",
    ),
    "meowmel.guideqt.GuideQT": ("book:()Lmeowmel/guideqt/content/GuideBook;", "open:(Ljava/lang/String;)V",),
    "meowmel.guideqt.content.GuideBook": ("page:(Ljava/lang/String;)Lmeowmel/guideqt/content/GuidePage;",),
    "meowmel.guideqt.content.GuidePage": (
        "title:()Ljava/lang/String;", "id:()Ljava/lang/String;", "blocks:()Ljava/util/List;",
    ),
    "meowmel.guideqt.gui.GuideScreen": (
        "context:Lmeowmel/guideqt/render/GuiRenderContext;", "layoutWidth:I",
        "page:Lmeowmel/guideqt/content/GuidePage;",
    ),
    "meowmel.guideqt.render.RenderContext": (
        "drawText:(Ljava/lang/String;IIIFZ)V", "drawLatex:(Ljava/lang/String;IIFIII)V",
        "drawImage:(Ljava/lang/String;IIII)Z",
    ),
    "meowmel.guideqt.doc.DocBlock": (
        "layout:(Lmeowmel/guideqt/render/RenderContext;I)I", "draw:(Lmeowmel/guideqt/render/RenderContext;IIII)V",
    ),
    "meowmel.gtqtcore.api.thermal.ThermalSimRequest": (
        "parse:([Ljava/lang/String;)Lmeowmel/gtqtcore/api/thermal/ThermalSimRequest;",
    ),
    "meowmel.gtqtcore.client.command.CommandThermalSim": (
        "requestOpen:(Lmeowmel/gtqtcore/api/thermal/ThermalSimRequest;)V",
    ),
    "meowmel.gtqtcore.client.gui.thermal.ThermalSimPanel": (
        "getExperimentId:()Ljava/lang/String;", "getPresetId:()Ljava/lang/String;",
    ),
    "com.cleanroommc.modularui.api.IMuiScreen": ("getScreen:()Lcom/cleanroommc/modularui/screen/ModularScreen;",),
    "com.cleanroommc.modularui.screen.ModularScreen": (
        "getContainer:()Lcom/cleanroommc/modularui/screen/ModularContainer;",
        "getCurrent:()Lcom/cleanroommc/modularui/screen/ModularScreen;",
        "getPanelManager:()Lcom/cleanroommc/modularui/screen/PanelManager;",
    ),
    "com.cleanroommc.modularui.screen.PanelManager": (
        "getOpenPanel:(Ljava/lang/String;)Lcom/cleanroommc/modularui/screen/ModularPanel;",
    ),
    "com.cleanroommc.modularui.screen.ModularContainer": (
        "getGuiData:()Lcom/cleanroommc/modularui/factory/GuiData;",
    ),
    "com.cleanroommc.modularui.factory.PosGuiData": ("getBlockPos:()Lnet/minecraft/util/math/BlockPos;",),
    "gregtech.integration.jei.JustEnoughItemsModule": ("jeiRuntime:Lmezz/jei/api/IJeiRuntime;",),
    "mezz.jei.api.IJeiRuntime": ("getRecipeRegistry:()Lmezz/jei/api/IRecipeRegistry;",),
    "mezz.jei.api.IRecipeRegistry": (
        "getRecipeCategories:()Ljava/util/List;",
        "getRecipeWrappers:(Lmezz/jei/api/recipe/IRecipeCategory;)Ljava/util/List;",
    ),
    "mezz.jei.api.recipe.IRecipeCategory": ("getUid:()Ljava/lang/String;", "getTitle:()Ljava/lang/String;",),
    "mezz.jei.api.recipe.IRecipeWrapper": ("getIngredients:(Lmezz/jei/api/ingredients/IIngredients;)V",),
    "mezz.jei.ingredients.Ingredients": (
        "mezz.jei.ingredients.Ingredients:()V",
        "getInputs:(Lmezz/jei/api/recipe/IIngredientType;)Ljava/util/List;",
        "getOutputs:(Lmezz/jei/api/recipe/IIngredientType;)Ljava/util/List;",
    ),
    "mezz.jei.api.ingredients.VanillaTypes": (
        "ITEM:Lmezz/jei/api/recipe/IIngredientType;", "FLUID:Lmezz/jei/api/recipe/IIngredientType;",
    ),
    "net.minecraftforge.fml.common.registry.ForgeRegistries": (
        "RECIPES:Lnet/minecraftforge/registries/IForgeRegistry;",
        "ITEMS:Lnet/minecraftforge/registries/IForgeRegistry;",
    ),
    "net.minecraftforge.registries.IForgeRegistry": ("getKeys:()Ljava/util/Set;",),
    "net.minecraftforge.registries.IForgeRegistryEntry": ("getRegistryName:()Lnf;",),
    "net.minecraftforge.fluids.FluidStack": (
        "getFluid:()Lnet/minecraftforge/fluids/Fluid;", "getLocalizedName:()Ljava/lang/String;", "amount:I",
    ),
    "net.minecraftforge.fluids.Fluid": ("getName:()Ljava/lang/String;",),
    "net.minecraftforge.fluids.FluidRegistry": ("getRegisteredFluids:()Ljava/util/Map;",),
    "net.minecraftforge.event.ServerChatEvent": (
        "getMessage:()Ljava/lang/String;", "getUsername:()Ljava/lang/String;",
    ),
    "net.minecraftforge.fml.common.eventhandler.Event": ("setCanceled:(Z)V",),
    "net.minecraftforge.fml.common.FMLCommonHandler": (
        "instance:()Lnet/minecraftforge/fml/common/FMLCommonHandler;",
        "getMinecraftServerInstance:()Lnet/minecraft/server/MinecraftServer;",
    ),
}

CONFIG = runner.L3ProbeConfig(
    phase="ai_playtest",
    probe_source=SOURCE,
    default_pack=ROOT / "pack",
    default_rig=ROOT / "rig",
    default_results=ROOT / "verification",
    include_common=False,
    compile_only_jars=(runner.LOADER,),
    mod_symbols=MOD_SYMBOLS,
    srg_symbols=SRG_SYMBOLS,
    expected_screenshots=SHOTS,
    expected_server_markers=(
        "GTQT_AI_PLAYTEST_PREFLIGHT_OK maps=",
        " snapshot=ok",
        "GTQT_AI_PLAYTEST_SERVER_RIG_OK machines=10",
    ),
    expected_client_markers=(
        "GTQT_PACK_CLIENT_OK phase=ai_playtest user=" + USER,
        *(f"GTQT_AI_PLAYTEST_SCREENSHOT_OK file={shot} width=1280 height=720" for shot in SHOTS),
        "GTQT_AI_PLAYTEST_TRANSCRIPT_OK machines=10 guidePages=8",
        "GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20",
        "GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5",
    ),
    preflight_ok_marker="GTQT_AI_PLAYTEST_PREFLIGHT_OK ",
    preflight_failed_marker="GTQT_AI_PLAYTEST_PREFLIGHT_FAILED",
    server_fatal_markers=("GTQT_AI_PLAYTEST_SERVER_RIG_FAILED",),
    client_fatal_markers=("GTQT_AI_PLAYTEST_CLIENT_FAILED", "GTQT_PACK_CLIENT_FAILED"),
    feature_token_re=re.compile(
        r"IndustrialFarm|LockedSafe|FuelRodImportBus|ThermalSimPanel|StandardProgressUI|RocketFabricator|PipeItemHelper", re.I),
)


def main(argv=None):
    args = runner._parse_args(CONFIG, argv)
    if (args.width, args.height) != (1280, 720):
        raise ValueError("The playtest requires a 1280x720 framebuffer")
    client_mods = args.pack / "client/mods"
    if not client_mods.is_dir():
        raise FileNotFoundError(f"Pass --pack pointing to a staged Cleanroom pack. Missing {client_mods}")
    runner.verify_probe_symbols(CONFIG.mod_symbols, (), mods_dir=client_mods, jars=CONFIG.compile_only_jars)
    receipt = runner.run_l3_probe(CONFIG, argv)
    if args.prepare_only:
        return
    result = receipt.parent
    snapshot = result / "tier2_registry_snapshot.json"
    shutil.copyfile(args.rig_dir / snapshot.name, snapshot)
    transcript = json.loads((result / "tier1_player_transcript.json").read_text(encoding="utf-8"))
    machines = transcript["machines"]
    pages = transcript["guidePages"]
    if len({m["id"] for m in machines if m["displayName"] and m["tooltip"]}) != 10:
        raise ValueError("Incomplete player-visible machine transcript")
    if len({p["id"] for p in pages if p["title"] and p["body"]}) != 8:
        raise ValueError("Incomplete GuideQT transcript")
    if not transcript["hei"]["categoryCount"]:
        raise ValueError("Empty HEI registry")
    run_audit(snapshot, args.pack)


if __name__ == "__main__":
    main()
