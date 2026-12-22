package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_copper_unify_probe", name = "GTQT Copper Unification Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public class CopperUnificationThermalCoreProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_copper_unify_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.copperunify.probe");

    private static final int CTRL_X = 24;
    private static final int CTRL_Y = 7;
    private static final int CTRL_Z = 24;

    private static final String[] FFD_CUT_COPPER_BASES = {
            "cut_copper",
            "exposed_cut_copper",
            "weathered_cut_copper",
            "oxidized_cut_copper",
            "waxed_cut_copper",
            "waxed_exposed_cut_copper",
            "waxed_weathered_cut_copper",
            "waxed_oxidized_cut_copper"
    };

    private static final String[] BANNED_RECIPE_IDS = {
            "galacticraftcore:basic_block_core_9",
            "galacticraftcore:basic_block_core_10",
            "galacticraftcore:basic_block_core_11",
            "galacticraftcore:basic_item_3",
            "galacticraftcore:basic_item_4",
            "galacticraftcore:basic_item_5",
            "farmers_future_delight:copper_block",
            "farmers_future_delight:copper_ingot",
            "farmers_future_delight:copper_ingot_from_waxed_copper_block"
    };

    private boolean serverRigDone;
    private boolean serverRigFailed;
    private int serverTicks;
    private int serverTicksAfterRig;
    private boolean serverOpenedGuiFallback;
    private Object storageController;

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int clientStage;
    private int stageTicks;
    private int worldJoinTicks;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;
    private boolean joinLogged;
    private Object controllerPos;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_COPPER_UNIFY_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        loadComplete = true;
    }

    @Mod.EventHandler
    public void onServerStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            verifyOreDictAndUnifier();
            verifyCraftingRecipes();
            verifyTConstructMeltingClosed();
            verifyCopperThermalCoreRecipes();
            LOGGER.info("GTQT_COPPER_UNIFY_PREFLIGHT_OK blockCopper=gregtech:meta_block_compressed_1:9 cutCopperMelts=0 copperCoreMeta=7");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_COPPER_UNIFY_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyOreDictAndUnifier() throws Exception {
        Class<?> odCls = Class.forName("net.minecraftforge.oredict.OreDictionary");
        Method getOres = odCls.getMethod("getOres", String.class);

        List<?> blockCopper = (List<?>) getOres.invoke(null, "blockCopper");
        boolean foundGtCopper = false;
        for (Object st : blockCopper) {
            String key = stackKey(st);
            if ("gregtech:meta_block_compressed_1:9".equals(key)) {
                foundGtCopper = true;
            }
            if (key.startsWith("farmers_future_delight:")
                    || "galacticraftcore:basic_block_core:9".equals(key)
                    || "forestry:resource_storage:1".equals(key)) {
                throw new IllegalStateException("Unexpected duplicate entry in blockCopper OreDict: " + key);
            }
        }
        if (!foundGtCopper) {
            throw new IllegalStateException("GT Copper Block missing from blockCopper OreDict");
        }

        assertOreExcludes(getOres, "blockTin", "galacticraftcore:basic_block_core:10", "forestry:resource_storage:2");
        assertOreExcludes(getOres, "blockAluminum", "galacticraftcore:basic_block_core:11");
        assertOreExcludes(getOres, "blockAluminium", "galacticraftcore:basic_block_core:11");
        assertOreExcludes(getOres, "blockApatite", "forestry:resource_storage:0");
        assertOreExcludes(getOres, "blockBronze", "forestry:resource_storage:3");

        assertOreContains(getOres, "blockSilicon", "galacticraftcore:basic_block_core:13");
        assertOreContains(getOres, "blockCopperCut", "farmers_future_delight:cut_copper:0");

        Class<?> unifierCls = Class.forName("gregtech.api.unification.OreDictUnifier");
        Class<?> prefixCls = Class.forName("gregtech.api.unification.ore.OrePrefix");
        Class<?> matCls = Class.forName("gregtech.api.unification.material.Material");
        Class<?> matsCls = Class.forName("gregtech.api.unification.material.Materials");
        Object blockPrefix = prefixCls.getField("block").get(null);
        Object copperMat = matsCls.getField("Copper").get(null);
        Object unified = unifierCls.getMethod("get", prefixCls, matCls).invoke(null, blockPrefix, copperMat);
        String unifiedKey = stackKey(unified);
        if (!"gregtech:meta_block_compressed_1:9".equals(unifiedKey)) {
            throw new IllegalStateException("OreDictUnifier(block, Copper) resolved to " + unifiedKey);
        }

        Object compMap = Class.forName("gregtech.api.recipes.RecipeMaps").getField("COMPRESSOR_RECIPES").get(null);
        ProbeCommon.findLiveRecipe(compMap, recipe -> {
            List<?> outs = (List<?>) recipe.getClass().getMethod("getOutputs").invoke(recipe);
            for (Object out : outs) {
                if ("gregtech:meta_block_compressed_1:9".equals(stackKey(out))) {
                    return true;
                }
            }
            return false;
        });
    }

    private void verifyCraftingRecipes() throws Exception {
        Class<?> forgeRegs = Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries");
        Object recipeReg = forgeRegs.getField("RECIPES").get(null);
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Method getValue = recipeReg.getClass().getMethod("getValue", Class.forName("net.minecraft.util.ResourceLocation"));
        Class<?> dummyCls = Class.forName("gregtech.api.recipes.recipes.DummyRecipe");

        for (String idStr : BANNED_RECIPE_IDS) {
            Object rl = rlCls.getConstructor(String.class).newInstance(idStr);
            Object rec = getValue.invoke(recipeReg, rl);
            if (rec != null && !dummyCls.isInstance(rec)) {
                throw new IllegalStateException("Expected banned recipe to be DummyRecipe: " + idStr + " was " + rec.getClass().getName());
            }
        }

        for (String keepId : new String[]{"galacticraftcore:basic_block_core_12", "galacticraftcore:basic_block_core_13"}) {
            Object rl = rlCls.getConstructor(String.class).newInstance(keepId);
            Object rec = getValue.invoke(recipeReg, rl);
            if (rec == null || dummyCls.isInstance(rec)) {
                throw new IllegalStateException("Expected preserved GC recipe to remain active: " + keepId);
            }
        }

        Object decoRl = rlCls.getConstructor(String.class).newInstance("gtqtpackcompat:farmers_future_delight/copper_block");
        Object decoRec = getValue.invoke(recipeReg, decoRl);
        if (decoRec == null || dummyCls.isInstance(decoRec)) {
            throw new IllegalStateException("Missing decorative conversion recipe gtqtpackcompat:farmers_future_delight/copper_block");
        }
        Object decoOut = decoRec.getClass().getMethod("func_77571_b").invoke(decoRec);
        if (!"farmers_future_delight:copper_block:0".equals(stackKey(decoOut))) {
            throw new IllegalStateException("Unexpected decorative conversion output: " + stackKey(decoOut));
        }

        Object gtBlock = itemStack("gregtech:meta_block_compressed_1", 9, 1);
        Object ffdBlock = itemStack("farmers_future_delight:copper_block", 0, 1);
        if (!matchesSingleSlot(decoRec, gtBlock)) {
            throw new IllegalStateException("Decorative copper recipe did not match GT Copper Block");
        }
        if (matchesSingleSlot(decoRec, ffdBlock)) {
            throw new IllegalStateException("Decorative copper recipe self-matched FFD Copper Block");
        }
    }

    private void verifyTConstructMeltingClosed() throws Exception {
        Class<?> tinkerReg = Class.forName("slimeknights.tconstruct.library.TinkerRegistry");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method getAll = tinkerReg.getMethod("getAllMeltingRecipies");
        Collection<?> allMeltings = (Collection<?>) getAll.invoke(null);
        Method matches = Class.forName("slimeknights.tconstruct.library.smeltery.MeltingRecipe")
                .getMethod("matches", stackCls);

        for (String base : FFD_CUT_COPPER_BASES) {
            for (String suffix : new String[]{"", "_stairs", "_slab"}) {
                String id = "farmers_future_delight:" + base + suffix;
                Object st = itemStack(id, 0, 1);
                for (Object melt : allMeltings) {
                    if ((Boolean) matches.invoke(melt, st)) {
                        throw new IllegalStateException("Forbidden TiC melting still present for " + id + ": " + melt);
                    }
                }
            }
        }

        Object gtBlock = itemStack("gregtech:meta_block_compressed_1", 9, 1);
        boolean foundGt1296 = false;
        for (Object melt : allMeltings) {
            if ((Boolean) matches.invoke(melt, gtBlock)) {
                Object fluidStack = melt.getClass().getMethod("getResult").invoke(melt);
                int amount = fluidStack.getClass().getField("amount").getInt(fluidStack);
                Object fluid = fluidStack.getClass().getMethod("getFluid").invoke(fluidStack);
                String fluidName = (String) fluid.getClass().getMethod("getName").invoke(fluid);
                if ("copper".equals(fluidName) && amount == 1296) {
                    foundGt1296 = true;
                }
            }
        }
        if (!foundGt1296) {
            throw new IllegalStateException("Expected 1296 mB copper TiC melting recipe matching GT Copper Block");
        }
    }

    private void verifyCopperThermalCoreRecipes() throws Exception {
        Object steamCasing = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks")
                .getField("STEAM_CASING").get(null);
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        Class<?> enumCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSteamCasing$CasingType");
        Object coreEnum = enumCls.getField("COPPER_THERMAL_CORE").get(null);
        Object waterEnum = enumCls.getField("SEALED_WATER_CELL").get(null);
        Object coreStack = steamCasing.getClass().getMethod("getItemVariant", strSerCls).invoke(steamCasing, coreEnum);
        Object waterStack = steamCasing.getClass().getMethod("getItemVariant", strSerCls).invoke(steamCasing, waterEnum);

        if (!"gtqtcore:steam_casing:7".equals(stackKey(coreStack))) {
            throw new IllegalStateException("Expected COPPER_THERMAL_CORE stack gtqtcore:steam_casing:7, got " + stackKey(coreStack));
        }
        if (!"gtqtcore:steam_casing:6".equals(stackKey(waterStack))) {
            throw new IllegalStateException("SEALED_WATER_CELL metadata shifted: " + stackKey(waterStack));
        }

        Object forgeRecs = Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries").getField("RECIPES").get(null);
        Method getRecipeOut = Class.forName("net.minecraft.item.crafting.IRecipe").getMethod("func_77571_b");
        boolean foundShaped = false;
        for (Object rec : (Iterable<?>) forgeRecs) {
            Object out = getRecipeOut.invoke(rec);
            if ("gtqtcore:steam_casing:7".equals(stackKey(out))) {
                foundShaped = true;
                break;
            }
        }
        if (!foundShaped) {
            throw new IllegalStateException("Missing survival crafting recipe for COPPER_THERMAL_CORE");
        }

        Object asmMap = Class.forName("gregtech.api.recipes.RecipeMaps").getField("ASSEMBLER_RECIPES").get(null);
        ProbeCommon.findLiveRecipe(asmMap, recipe -> {
            List<?> outs = (List<?>) recipe.getClass().getMethod("getOutputs").invoke(recipe);
            for (Object out : outs) {
                if ("gtqtcore:steam_casing:7".equals(stackKey(out))) return true;
            }
            return false;
        });
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || serverRigFailed) return;
        try {
            if (serverRigDone) {
                serverTicksAfterRig++;
                if (!serverOpenedGuiFallback && serverTicksAfterRig == 160 && storageController != null) {
                    Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
                    if (server != null) {
                        Object playerList = server.getClass().getMethod("func_184103_al").invoke(server);
                        List<?> players = (List<?>) playerList.getClass().getMethod("func_181057_v").invoke(playerList);
                        if (!players.isEmpty()) {
                            Object player = players.get(0);
                            Object curCont = player.getClass().getField("field_71070_bA").get(player);
                            Object invCont = player.getClass().getField("field_71069_bz").get(player);
                            if (curCont == null || curCont == invCont) {
                                serverOpenedGuiFallback = true;
                                Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory")
                                        .getMethod("open", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                                                Class.forName("gregtech.api.metatileentity.MetaTileEntity"))
                                        .invoke(null, player, storageController);
                            }
                        }
                    }
                }
                return;
            }
            Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) return;
            Object playerList = server.getClass().getMethod("func_184103_al").invoke(server);
            List<?> players = (List<?>) playerList.getClass().getMethod("func_181057_v").invoke(playerList);
            if (players.isEmpty()) return;
            serverTicks++;
            if (serverTicks < 10) return;

            Object player = players.get(0);
            Object world = player.getClass().getField("field_70170_p").get(player);
            buildAndVerifyThermalStorageRig(world, player);
            serverRigDone = true;
            LOGGER.info("GTQT_COPPER_UNIFY_SERVER_RIG_OK formed=true medium=COPPER capacity=421200 maxTemp=1073 rawCopperRejected=true");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_COPPER_UNIFY_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildAndVerifyThermalStorageRig(Object world, Object player) throws Exception {
        Class<?> gtBlocks = Class.forName("gregtech.common.blocks.MetaBlocks");
        Class<?> metalEnum = Class.forName("gregtech.common.blocks.BlockMetalCasing$MetalCasingType");
        Object metalCasing = gtBlocks.getField("METAL_CASING").get(null);
        Object steelState = metalCasing.getClass().getMethod("getState", Class.forName("net.minecraft.util.IStringSerializable"))
                .invoke(metalCasing, metalEnum.getField("STEEL_SOLID").get(null));

        Object steamCasing = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("STEAM_CASING").get(null);
        Class<?> steamEnum = Class.forName("meowmel.gtqtcore.common.blocks.BlockSteamCasing$CasingType");
        Object copperCoreState = steamCasing.getClass().getMethod("getState", Class.forName("net.minecraft.util.IStringSerializable"))
                .invoke(steamCasing, steamEnum.getField("COPPER_THERMAL_CORE").get(null));

        // 5x5x5 centered around (CTRL_X, CTRL_Y, CTRL_Z+2) with controller at (CTRL_X, CTRL_Y, CTRL_Z) facing NORTH
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = 0; dz <= 4; dz++) {
                    boolean interior = Math.abs(dx) <= 1 && Math.abs(dy) <= 1 && dz >= 1 && dz <= 3;
                    setBlockState(world, CTRL_X + dx, CTRL_Y + dy, CTRL_Z + dz, interior ? copperCoreState : steelState);
                }
            }
        }

        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object[] facings = ProbeCommon.enumFacings();
        Object north = facingByName(facings, "NORTH");

        storageController = placeMte(world, CTRL_X, CTRL_Y, CTRL_Z, coreMtes.getField("THERMAL_STORAGE").get(null), north);
        placeMte(world, CTRL_X - 1, CTRL_Y, CTRL_Z, coreMtes.getField("THERMAL_STORAGE_INPUT_HATCH").get(null), north);
        placeMte(world, CTRL_X + 1, CTRL_Y, CTRL_Z, coreMtes.getField("THERMAL_STORAGE_OUTPUT_HATCH").get(null), north);

        storageController.getClass().getMethod("checkStructurePattern").invoke(storageController);
        boolean formed = (Boolean) storageController.getClass().getMethod("isStructureFormed").invoke(storageController);
        if (!formed) {
            throw new IllegalStateException("ThermalStorage failed to form with COPPER_THERMAL_CORE interior");
        }
        Object activeMedium = storageController.getClass().getMethod("getActiveMedium").invoke(storageController);
        int maxTemp = (Integer) storageController.getClass().getMethod("getMaxTemperatureK").invoke(storageController);
        double maxCap = (Double) storageController.getClass().getMethod("getMaxHeatCapacityHu").invoke(storageController);
        if (activeMedium == null || !"COPPER".equals(((Enum<?>) activeMedium).name()) || maxTemp != 1073 || Math.round(maxCap) != 421200L) {
            throw new IllegalStateException("Unexpected Tier-3 specs: medium=" + activeMedium + " maxTemp=" + maxTemp + " maxCap=" + maxCap);
        }

        // Negative test: replacing one interior block with GT raw Copper Block must invalidate the structure
        Object gtCopperState = resolveGtCopperBlockState();
        setBlockState(world, CTRL_X, CTRL_Y, CTRL_Z + 2, gtCopperState);
        storageController.getClass().getMethod("checkStructurePattern").invoke(storageController);
        boolean formedWithRawCopper = (Boolean) storageController.getClass().getMethod("isStructureFormed").invoke(storageController);
        if (formedWithRawCopper) {
            throw new IllegalStateException("ThermalStorage must NOT accept legacy raw GT Copper Block after 2B migration");
        }
        setBlockState(world, CTRL_X, CTRL_Y, CTRL_Z + 2, copperCoreState);
        storageController.getClass().getMethod("checkStructurePattern").invoke(storageController);
        if (!(Boolean) storageController.getClass().getMethod("isStructureFormed").invoke(storageController)) {
            throw new IllegalStateException("ThermalStorage failed to re-form after restoring COPPER_THERMAL_CORE");
        }

        // Viewing platform so the player stands at eye level without falling
        Object stoneBlock = resolveBlock("minecraft:stone");
        Object stoneState = stoneBlock.getClass().getMethod("func_176223_P").invoke(stoneBlock);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -5; dz <= -1; dz++) {
                setBlockState(world, CTRL_X + dx, CTRL_Y - 2, CTRL_Z + dz, stoneState);
            }
        }

        // Showcase row in front of the storage: Copper Thermal Core, GT Copper Block, FFD Copper Block
        Object ffdCopperBlock = resolveBlock("farmers_future_delight:copper_block");
        Object ffdCopperState = ffdCopperBlock.getClass().getMethod("func_176223_P").invoke(ffdCopperBlock);
        setBlockState(world, CTRL_X - 1, CTRL_Y - 1, CTRL_Z - 1, copperCoreState);
        setBlockState(world, CTRL_X, CTRL_Y - 1, CTRL_Z - 1, gtCopperState);
        setBlockState(world, CTRL_X + 1, CTRL_Y - 1, CTRL_Z - 1, ffdCopperState);

        // Place player on the viewing platform facing SOUTH directly at the ThermalStorage front + showcase blocks
        player.getClass().getMethod("func_70080_a", double.class, double.class, double.class, float.class, float.class)
                .invoke(player, CTRL_X + 0.5D, CTRL_Y - 1.0D, CTRL_Z - 2.8D, 0.0F, 12.0F);
        player.getClass().getMethod("func_70634_a", double.class, double.class, double.class)
                .invoke(player, CTRL_X + 0.5D, CTRL_Y - 1.0D, CTRL_Z - 2.8D);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || FMLCommonHandler.instance().getSide() != Side.CLIENT) return;
        if (clientDone || clientFailed) return;
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            Object world = mcCls.getField("field_71441_e").get(mc);
            Object player = mcCls.getField("field_71439_g").get(mc);
            Object screen = mcCls.getField("field_71462_r").get(mc);

            if (clientStage == 0) {
                if (world == null || player == null) {
                    connectIfAtMainMenu(mc, screen);
                    return;
                }
                worldJoinTicks++;
                if (worldJoinTicks < 45) return;
                if (!joinLogged) {
                    joinLogged = true;
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=copperunify user=" + player.getClass().getMethod("func_70005_c_").invoke(player));
                }
                controllerPos = ProbeCommon.newBlockPos(CTRL_X, CTRL_Y, CTRL_Z);
                if (ProbeCommon.getTileEntity(world, controllerPos) == null) {
                    if (worldJoinTicks > 400) throw new IllegalStateException("ThermalStorage tile never synced to client");
                    return;
                }
                verifyClientHeiAndLocalization();
                // Lock camera onto the storage front and showcase blocks
                player.getClass().getField("field_70177_z").setFloat(player, 0.0F);
                player.getClass().getField("field_70125_A").setFloat(player, 8.0F);
                clientStage = 1;
                stageTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.copperunify.screenshots", "screenshots"));
            if (clientStage == 1) {
                // Dismiss any first-join welcome/announcement popup (e.g. QuantumHue) before taking world screenshot
                if (screen != null) {
                    mcCls.getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen"))
                            .invoke(mc, (Object) null);
                    stageTicks = 0;
                    return;
                }
                player.getClass().getField("field_70177_z").setFloat(player, 0.0F);
                player.getClass().getField("field_70125_A").setFloat(player, 12.0F);
                if (stageTicks < 20) return;
                captureWorldScreenshot(mc, new File(shotDir, "01_copper_thermal_core_showcase_world.png"));
                rightClickBlock(mc, world, player, controllerPos);
                clientStage = 2;
                stageTicks = 0;
                return;
            }

            if (clientStage == 2) {
                Object curScreen = Class.forName("com.cleanroommc.modularui.screen.ModularScreen").getMethod("getCurrent").invoke(null);
                if (curScreen == null) {
                    if (stageTicks == 30 || stageTicks == 60) {
                        rightClickBlock(mc, world, player, controllerPos);
                    }
                    if (stageTicks > 260) throw new IllegalStateException("ThermalStorage MUI2 screen never opened");
                    return;
                }
                if (stageTicks < 25) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_COPPER_UNIFY",
                        new File(shotDir, "02_thermal_storage_copper_core_mui2.png"), controllerPos, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                disconnectToMenu(mc, world);
                clientStage = 3;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage == 3) {
                if (world != null) {
                    if (++closedTicks > 200) throw new IllegalStateException("Client failed to unload world");
                    return;
                }
                if (++closedTicks == 20) {
                    LOGGER.info("GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20");
                }
                if (closedTicks >= 20 && ++menuTicks >= 5) {
                    LOGGER.info("GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5");
                    clientDone = true;
                    mcCls.getMethod("func_71400_g").invoke(mc);
                }
            }
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_COPPER_UNIFY_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientHeiAndLocalization() throws Exception {
        Class<?> internalCls = Class.forName("mezz.jei.Internal");
        Object ingReg = internalCls.getMethod("getIngredientRegistry").invoke(null);
        Object itemType = Class.forName("mezz.jei.api.ingredients.VanillaTypes").getField("ITEM").get(null);
        Collection<?> liveItems = (Collection<?>) ingReg.getClass()
                .getMethod("getAllIngredients", Class.forName("mezz.jei.api.recipe.IIngredientType"))
                .invoke(ingReg, itemType);

        Set<String> visibleKeys = new HashSet<>();
        for (Object st : liveItems) {
            visibleKeys.add(stackKey(st));
        }

        for (String mustShow : new String[]{
                "gregtech:meta_block_compressed_1:9",
                "farmers_future_delight:copper_block:0",
                "gtqtcore:steam_casing:7",
                "galacticraftcore:basic_block_core:12",
                "galacticraftcore:basic_block_core:13"
        }) {
            if (!visibleKeys.contains(mustShow)) {
                throw new IllegalStateException("Expected item to remain visible in HEI: " + mustShow);
            }
        }
        for (String mustHide : new String[]{
                "galacticraftcore:basic_block_core:9",
                "galacticraftcore:basic_block_core:10",
                "galacticraftcore:basic_block_core:11"
        }) {
            if (visibleKeys.contains(mustHide)) {
                throw new IllegalStateException("Expected duplicate GC storage block to be hidden in HEI: " + mustHide);
            }
        }

        Object coreStack = itemStack("gtqtcore:steam_casing", 7, 1);
        String displayName = (String) coreStack.getClass().getMethod("func_82833_r").invoke(coreStack);
        if (displayName == null || displayName.isEmpty() || displayName.startsWith("tile.")) {
            throw new IllegalStateException("Missing localization for COPPER_THERMAL_CORE: " + displayName);
        }
        LOGGER.info("GTQT_COPPER_UNIFY_HEI_OK visibleCount=" + visibleKeys.size() + " coreName=" + displayName);
    }

    private void captureWorldScreenshot(Object mc, File file) throws Exception {
        Class<?> minecraft = Class.forName("net.minecraft.client.Minecraft");
        int width = minecraft.getField("field_71443_c").getInt(mc);
        int height = minecraft.getField("field_71440_d").getInt(mc);
        Object fbo = minecraft.getMethod("func_147110_a").invoke(mc);
        BufferedImage image = (BufferedImage) Class.forName("net.minecraft.util.ScreenShotHelper")
                .getMethod("func_186719_a", int.class, int.class, Class.forName("net.minecraft.client.shader.Framebuffer"))
                .invoke(null, width, height, fbo);
        Set<Integer> colors = new HashSet<>();
        for (int y = 0; y < height; y += Math.max(1, height / 64)) {
            for (int x = 0; x < width; x += Math.max(1, width / 64)) {
                colors.add(image.getRGB(x, y) & 0xffffff);
            }
        }
        if (colors.size() < 16) throw new IllegalStateException("Blank world framebuffer");
        if (!ImageIO.write(image, "png", file) || file.length() < 1024L) {
            throw new IOException("Invalid world screenshot " + file);
        }
        LOGGER.info("GTQT_COPPER_UNIFY_SCREENSHOT_OK file=" + file.getName() + " width=" + width + " height=" + height);
    }

    private static Object resolveGtCopperBlockState() throws Exception {
        Class<?> matsCls = Class.forName("gregtech.api.unification.material.Materials");
        Object copperMat = matsCls.getField("Copper").get(null);
        Object compressedMap = Class.forName("gregtech.common.blocks.MetaBlocks").getField("COMPRESSED").get(null);
        Object compBlock = compressedMap.getClass().getMethod("get", Object.class).invoke(compressedMap, copperMat);
        return compBlock.getClass().getMethod("getBlock", Class.forName("gregtech.api.unification.material.Material"))
                .invoke(compBlock, copperMat);
    }

    private static Object resolveBlock(String id) throws Exception {
        Object blockReg = Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries").getField("BLOCKS").get(null);
        Object rl = Class.forName("net.minecraft.util.ResourceLocation").getConstructor(String.class).newInstance(id);
        Object block = blockReg.getClass().getMethod("getValue", Class.forName("net.minecraft.util.ResourceLocation")).invoke(blockReg, rl);
        if (block == null) throw new IllegalStateException("Missing block " + id);
        return block;
    }

    private static void setBlockState(Object world, int x, int y, int z, Object state) throws Exception {
        Object pos = ProbeCommon.newBlockPos(x, y, z);
        world.getClass().getMethod("func_180501_a", pos.getClass(), Class.forName("net.minecraft.block.state.IBlockState"), int.class)
                .invoke(world, pos, state, 3);
    }

    private Object placeMte(Object world, int x, int y, int z, Object blueprint, Object facing) throws Exception {
        Class<?> gtBlocks = Class.forName("gregtech.common.blocks.MetaBlocks");
        Object machineBlock = gtBlocks.getField("MACHINE").get(null);
        Object state = machineBlock.getClass().getMethod("func_176223_P").invoke(machineBlock);
        setBlockState(world, x, y, z, state);
        Object holder = ProbeCommon.getTileEntity(world, ProbeCommon.newBlockPos(x, y, z));
        if (holder == null) throw new IllegalStateException("Missing MetaTileEntityHolder");
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object placed = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls).invoke(holder, blueprint);
        mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, facing);
        return placed;
    }

    @SuppressWarnings("unchecked")
    private static boolean matchesSingleSlot(Object recipe, Object inputStack) throws Exception {
        Class<?> containerCls = Class.forName("net.minecraft.inventory.Container");
        Class<?> invCraftCls = Class.forName("net.minecraft.inventory.InventoryCrafting");
        Constructor<?> invCtor = invCraftCls.getConstructor(containerCls, int.class, int.class);
        Object grid = invCtor.newInstance(null, 3, 3);
        List<Object> backing = null;
        for (java.lang.reflect.Field f : invCraftCls.getDeclaredFields()) {
            if (List.class.isAssignableFrom(f.getType())) {
                f.setAccessible(true);
                backing = (List<Object>) f.get(grid);
                break;
            }
        }
        if (backing == null) {
            throw new IllegalStateException("Could not locate InventoryCrafting stack list field");
        }
        backing.set(0, inputStack);
        return (Boolean) recipe.getClass().getMethod("func_77569_a", invCraftCls, Class.forName("net.minecraft.world.World"))
                .invoke(recipe, grid, null);
    }

    private static Object itemStack(String id, int meta, int count) throws Exception {
        Object itemReg = Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries").getField("ITEMS").get(null);
        Object rl = Class.forName("net.minecraft.util.ResourceLocation").getConstructor(String.class).newInstance(id);
        Object item = itemReg.getClass().getMethod("getValue", Class.forName("net.minecraft.util.ResourceLocation")).invoke(itemReg, rl);
        if (item == null) throw new IllegalStateException("Missing item " + id);
        return Class.forName("net.minecraft.item.ItemStack")
                .getConstructor(Class.forName("net.minecraft.item.Item"), int.class, int.class)
                .newInstance(item, count, meta);
    }

    private static String stackKey(Object stack) throws Exception {
        if (ProbeCommon.isEmptyStack(stack)) return "<empty>";
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object item = stackCls.getMethod("func_77973_b").invoke(stack);
        Object rl = Class.forName("net.minecraftforge.registries.IForgeRegistryEntry")
                .getMethod("getRegistryName").invoke(item);
        int meta = (Integer) stackCls.getMethod("func_77960_j").invoke(stack);
        return rl + ":" + meta;
    }

    private static void assertOreExcludes(Method getOres, String oreName, String... forbiddenKeys) throws Exception {
        List<?> ores = (List<?>) getOres.invoke(null, oreName);
        for (Object st : ores) {
            String key = stackKey(st);
            for (String bad : forbiddenKeys) {
                if (bad.equals(key)) {
                    throw new IllegalStateException("Forbidden entry " + bad + " still present in OreDict " + oreName);
                }
            }
        }
    }

    private static void assertOreContains(Method getOres, String oreName, String expectedKey) throws Exception {
        List<?> ores = (List<?>) getOres.invoke(null, oreName);
        for (Object st : ores) {
            if (expectedKey.equals(stackKey(st))) return;
        }
        throw new IllegalStateException("Expected preserved entry " + expectedKey + " missing from OreDict " + oreName);
    }

    private static Object facingByName(Object[] facings, String name) {
        for (Object f : facings) {
            if (name.equals(((Enum<?>) f).name())) return f;
        }
        throw new IllegalStateException("Missing EnumFacing " + name);
    }

    private void failClient(String reason) {
        clientFailed = true;
        LOGGER.error("GTQT_COPPER_UNIFY_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private void connectIfAtMainMenu(Object mc, Object screen) throws Exception {
        if (!loadComplete || connectAttempted || screen == null) return;
        String guiName = screen.getClass().getName();
        if ("net.minecraft.client.gui.GuiDisconnected".equals(guiName)) {
            throw new IllegalStateException("Client disconnected before joining");
        }
        if (!Class.forName("net.minecraft.client.gui.GuiMainMenu").isInstance(screen)) {
            menuWaitTicks = 0;
            return;
        }
        if ("net.minecraft.client.multiplayer.GuiConnecting".equals(guiName) || ++menuWaitTicks < 40) return;
        connectAttempted = true;
        int port = Integer.getInteger("gtqt.probe.port", 25565);
        Class<?> serverDataCls = Class.forName("net.minecraft.client.multiplayer.ServerData");
        Object data = serverDataCls.getConstructor(String.class, String.class, boolean.class)
                .newInstance("probe", "127.0.0.1:" + port, false);
        Class.forName("net.minecraft.client.multiplayer.GuiConnecting")
                .getConstructor(Class.forName("net.minecraft.client.gui.GuiScreen"),
                        Class.forName("net.minecraft.client.Minecraft"), serverDataCls)
                .newInstance(null, mc, data);
    }

    private static void rightClickBlock(Object mc, Object world, Object player, Object pos) throws Exception {
        Object controller = mc.getClass().getField("field_71442_b").get(mc);
        Object facing = facingByName(ProbeCommon.enumFacings(), "NORTH");
        Object vec = Class.forName("net.minecraft.util.math.Vec3d")
                .getConstructor(double.class, double.class, double.class)
                .newInstance(CTRL_X + 0.5D, CTRL_Y + 0.5D, CTRL_Z);
        Object hand = Class.forName("net.minecraft.util.EnumHand").getEnumConstants()[0];
        controller.getClass().getMethod("func_187099_a",
                Class.forName("net.minecraft.client.entity.EntityPlayerSP"),
                Class.forName("net.minecraft.client.multiplayer.WorldClient"),
                pos.getClass(), facing.getClass(), vec.getClass(), hand.getClass())
                .invoke(controller, player, world, pos, facing, vec, hand);
    }

    private static void disconnectToMenu(Object mc, Object world) throws Exception {
        world.getClass().getMethod("func_72882_A").invoke(world);
        mc.getClass().getMethod("func_71403_a", Class.forName("net.minecraft.client.multiplayer.WorldClient"))
                .invoke(mc, (Object) null);
        Object menu = Class.forName("net.minecraft.client.gui.GuiMainMenu").getConstructor().newInstance();
        mc.getClass().getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen")).invoke(mc, menu);
    }
}
