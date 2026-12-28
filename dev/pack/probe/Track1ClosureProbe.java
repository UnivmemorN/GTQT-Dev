package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import javax.imageio.ImageIO;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.ModContainer;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_track1_closure_probe", name = "GTQT Track 1 Closure Probe", version = "1.0.0",
        acceptableRemoteVersions = "*")
public final class Track1ClosureProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_track1_closure_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.track1_closure.probe");

    private static final String[] GALAXY_ORES = {
            "gtqtgalaxy/scheelite_vein", "gtqtgalaxy/ilmenite_vein", "gtqtgalaxy/chromite_vein",
            "gtqtgalaxy/monazite_vein", "gtqtgalaxy/tantalite_vein", "gtqtgalaxy/tungstate_vein",
            "gtqtgalaxy/bastnasite_vein", "gtqtgalaxy/cooperite_vein", "gtqtgalaxy/pitchblende_vein",
            "gtqtgalaxy/platinum_vein", "gtqtgalaxy/zircon_vein", "gtqtgalaxy/naquadah_vein"
    };
    private static final String[] GALAXY_FLUIDS = {
            "gtqtgalaxy/methane_deposit", "gtqtgalaxy/argon_deposit", "gtqtgalaxy/neon_deposit",
            "gtqtgalaxy/krypton_deposit", "gtqtgalaxy/xenon_deposit", "gtqtgalaxy/deuterium_deposit",
            "gtqtgalaxy/natural_gas_deposit", "gtqtgalaxy/helium_deposit", "gtqtgalaxy/radon_deposit",
            "gtqtgalaxy/sulfur_dioxide_deposit", "gtqtgalaxy/hydrogen_deposit", "gtqtgalaxy/helium_3_deposit"
    };
    private static final int[] GALAXY_DIMS = {
            -1401, -1402, -1403, -1404, -1405, -1406, -1407, -1408, -1409, -1410, -1411, -1412
    };

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private boolean screenOpened;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    private boolean serverFailed;
    private boolean serverRigDone;
    private Object placedWireless;
    private boolean wirelessGuiOpened;
    private int serverTicks;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_T1_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        loadComplete = true;
    }

    @Mod.EventHandler
    public void onServerStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            verifyMods();
            verifyGalaxyWorldgen();
            verifyGregTechMui2();
            verifyRtgcRuntime();
            LOGGER.info("GTQT_T1_PREFLIGHT_OK allChecks=passed");
        } catch (Throwable t) {
            serverFailed = true;
            LOGGER.error("GTQT_T1_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyMods() {
        for (String mod : new String[]{
                "gregtech", "gtqtcore", "gtqtgalaxy", "quantumhue", "rtgc",
                "biomesoplenty", "galacticraftcore", "galaxyspace"}) {
            if (!Loader.isModLoaded(mod)) {
                throw new IllegalStateException("Missing required mod: " + mod);
            }
        }
        Map<String, ModContainer> indexed = Loader.instance().getIndexedModList();
        ModContainer rtgcMod = indexed.get("rtgc");
        if (rtgcMod == null || !"1.1.0".equals(rtgcMod.getVersion())) {
            throw new IllegalStateException("Expected rtgc 1.1.0, got " + (rtgcMod == null ? "null" : rtgcMod.getVersion()));
        }
    }

    private void verifyGalaxyWorldgen() throws Exception {
        Class<?> regCls = Class.forName("gregtech.api.worldgen.config.WorldGenRegistry");
        List<?> ores = (List<?>) regCls.getMethod("getOreDeposits").invoke(null);
        Set<String> oreNames = new HashSet<>();
        Method getOreName = Class.forName("gregtech.api.worldgen.config.OreDepositDefinition").getMethod("getDepositName");
        for (Object d : ores) {
            oreNames.add(String.valueOf(getOreName.invoke(d)));
        }
        for (String expected : GALAXY_ORES) {
            if (!oreNames.contains(expected)) {
                throw new IllegalStateException("Missing Galaxy ore deposit: " + expected);
            }
        }

        List<?> fluids = (List<?>) regCls.getMethod("getBedrockVeinDeposits").invoke(null);
        Set<String> fluidNames = new HashSet<>();
        Class<?> fluidDefCls = Class.forName("gregtech.api.worldgen.config.BedrockFluidDepositDefinition");
        Method getFluidName = fluidDefCls.getMethod("getDepositName");
        Method getFluidWeight = fluidDefCls.getMethod("getWeight");
        for (Object d : fluids) {
            String name = String.valueOf(getFluidName.invoke(d));
            if ((Integer) getFluidWeight.invoke(d) > 0) {
                fluidNames.add(name);
            }
        }
        for (String expected : GALAXY_FLUIDS) {
            if (!fluidNames.contains(expected)) {
                throw new IllegalStateException("Missing Galaxy bedrock fluid deposit: " + expected);
            }
        }

        Map<?, ?> namedDims = (Map<?, ?>) regCls.getMethod("getNamedDimensions").invoke(null);
        for (int dim : GALAXY_DIMS) {
            if (!namedDims.containsKey(dim)) {
                throw new IllegalStateException("Missing JEI named dimension: " + dim);
            }
        }

        Class<?> veinRegCls = Class.forName("gregtech.api.worldgen.bedrockOres.VeinRegistry");
        Method getVein = veinRegCls.getMethod("get", String.class);
        Method isAllowed = Class.forName("gregtech.api.worldgen.bedrockOres.VeinType")
                .getMethod("isAllowedInDimension", int.class);
        for (int i = 0; i < GALAXY_ORES.length; i++) {
            String veinId = "gt_" + GALAXY_ORES[i].replace('/', '_');
            Object vein = getVein.invoke(null, veinId);
            if (vein == null) {
                throw new IllegalStateException("Missing virtual vein: " + veinId);
            }
            if (!(Boolean) isAllowed.invoke(vein, GALAXY_DIMS[i])) {
                throw new IllegalStateException("Virtual vein " + veinId + " disallowed in dim " + GALAXY_DIMS[i]);
            }
            for (int vanillaDim : new int[]{0, -1, 1}) {
                if ((Boolean) isAllowed.invoke(vein, vanillaDim)) {
                    throw new IllegalStateException("Virtual vein " + veinId + " leaked into vanilla dim " + vanillaDim);
                }
            }
        }
        LOGGER.info("GTQT_T1_GALAXY_WORLDGEN_OK veins=12 fluids=12 namedDims=12 virtualIsolated=12");
    }

    private void verifyGregTechMui2() throws Exception {
        Class<?> mapsCls = Class.forName("gregtech.api.recipes.RecipeMaps");
        Class<?> gcymCls = Class.forName("gregtech.api.recipes.GCYMRecipeMaps");
        Class<?> mapCls = Class.forName("gregtech.api.recipes.RecipeMap");
        Method getUi = mapCls.getMethod("getRecipeMapUI");
        Method maxIn = mapCls.getMethod("getMaxInputs");
        Method maxOut = mapCls.getMethod("getMaxOutputs");
        Method maxFlIn = mapCls.getMethod("getMaxFluidInputs");
        Method maxFlOut = mapCls.getMethod("getMaxFluidOutputs");
        Method resolve = Class.forName("gregtech.api.recipes.ui.JeiRecipeLayout")
                .getMethod("resolve", Object.class, int.class, int.class, int.class, int.class);

        String[] gtMapFields = {
                "BLAST_RECIPES", "FUSION_RECIPES", "IMPLOSION_RECIPES", "ELECTRIC_IMPLOSION_RECIPES",
                "LARGE_CHEMICAL_RECIPES", "PRIMITIVE_BLAST_FURNACE_RECIPES", "PYROLYSE_RECIPES",
                "VACUUM_RECIPES", "COMBS_PRODUCT", "ATTRACTOR_RECIPES", "BATTERY_ACCUMULATOR_RECIPES",
                "WIREMILL_RECIPES"
        };
        int nativeCount = 0;
        for (String name : gtMapFields) {
            Object map = mapsCls.getField(name).get(null);
            Object layout = resolve.invoke(null, getUi.invoke(map), maxIn.invoke(map), maxOut.invoke(map),
                    maxFlIn.invoke(map), maxFlOut.invoke(map));
            if (layout == null) {
                throw new IllegalStateException("Expected native MUI2 JeiRecipeLayout for " + name);
            }
            nativeCount++;
        }
        Object alloyBlast = gcymCls.getField("ALLOY_BLAST_RECIPES").get(null);
        if (resolve.invoke(null, getUi.invoke(alloyBlast), maxIn.invoke(alloyBlast), maxOut.invoke(alloyBlast),
                maxFlIn.invoke(alloyBlast), maxFlOut.invoke(alloyBlast)) == null) {
            throw new IllegalStateException("Expected native MUI2 JeiRecipeLayout for ALLOY_BLAST_RECIPES");
        }
        nativeCount++;

        Class<?> mtesCls = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Method usesMui2 = Class.forName("gregtech.api.metatileentity.MetaTileEntity").getMethod("usesMui2");
        int wirelessOk = 0;
        for (String arrField : new String[]{
                "WIRELESS_INPUT_ENERGY_HATCH", "WIRELESS_CONTROLLERS", "CLOUD_COMPUTATION_HATCH_UPLINK"}) {
            Object mte = firstNonNull((Object[]) mtesCls.getField(arrField).get(null));
            if (mte == null || !(Boolean) usesMui2.invoke(mte)) {
                throw new IllegalStateException("Expected usesMui2()==true on " + arrField);
            }
            wirelessOk++;
        }

        Class<?> frCls = Class.forName("net.minecraftforge.fluids.FluidRegistry");
        Method getFluidColor = Class.forName("gregtech.api.util.ColorUtil")
                .getMethod("getFluidColor", Class.forName("net.minecraftforge.fluids.Fluid"));
        int waterColor = (Integer) getFluidColor.invoke(null, frCls.getField("WATER").get(null));
        int lavaColor = (Integer) getFluidColor.invoke(null, frCls.getField("LAVA").get(null));
        if (waterColor != 0x3094CF || lavaColor != 0xFFD700) {
            throw new IllegalStateException("Unexpected ColorUtil fluid colors: water=" + waterColor + " lava=" + lavaColor);
        }
        LOGGER.info("GTQT_T1_GT_MUI2_OK nativeLayouts=" + nativeCount + " wirelessMui2=" + wirelessOk + " fluidColor=ok");
    }

    private void verifyRtgcRuntime() throws Exception {
        Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
        Object world = Class.forName("net.minecraft.server.MinecraftServer")
                .getMethod("func_71218_a", int.class).invoke(server, 0);

        Object bopDirt = Class.forName("biomesoplenty.api.block.BOPBlocks").getField("dirt").get(null);
        Object bopGrass = Class.forName("biomesoplenty.api.block.BOPBlocks").getField("grass").get(null);
        Class<?> propCls = Class.forName("net.minecraft.block.properties.IProperty");
        Method withProp = Class.forName("net.minecraft.block.state.IBlockState")
                .getMethod("func_177226_a", propCls, Comparable.class);
        Object dirtVarProp = Class.forName("biomesoplenty.common.block.BlockBOPDirt").getField("VARIANT").get(null);
        Object siltyEnum = Class.forName("biomesoplenty.common.block.BlockBOPDirt$BOPDirtType").getField("SILTY").get(null);
        Object siltyState = withProp.invoke(defaultState(bopDirt), dirtVarProp, siltyEnum);

        Object grassVarProp = Class.forName("biomesoplenty.common.block.BlockBOPGrass").getField("VARIANT").get(null);
        Object overgrownEnum = Class.forName("biomesoplenty.common.block.BlockBOPGrass$BOPGrassType")
                .getField("OVERGROWN_STONE").get(null);
        Object overgrownState = withProp.invoke(defaultState(bopGrass), grassVarProp, overgrownEnum);

        Object tree = Class.forName("rtg.api.world.gen.feature.tree.rtg.TreeRTGQuercusNigra").getConstructor().newInstance();
        Method isGroundValid = Class.forName("rtg.api.world.gen.feature.tree.rtg.TreeRTG")
                .getDeclaredMethod("isGroundValid", Class.forName("net.minecraft.world.World"),
                        Class.forName("net.minecraft.util.math.BlockPos"));
        isGroundValid.setAccessible(true);
        Object pSiltyGround = ProbeCommon.newBlockPos(32, 90, 32);
        Object pSiltyAbove = ProbeCommon.newBlockPos(32, 91, 32);
        Object pStoneGround = ProbeCommon.newBlockPos(35, 90, 32);
        Object pStoneAbove = ProbeCommon.newBlockPos(35, 91, 32);
        setBlockState(world, pSiltyGround, siltyState);
        setBlockState(world, pStoneGround, overgrownState);
        if (!(Boolean) isGroundValid.invoke(tree, world, pSiltyAbove)) {
            throw new IllegalStateException("TreeRTG.isGroundValid rejected BOP silty dirt!");
        }
        if ((Boolean) isGroundValid.invoke(tree, world, pStoneAbove)) {
            throw new IllegalStateException("TreeRTG.isGroundValid accepted BOP overgrown stone (Material.ROCK)!");
        }

        Object airState = defaultState(Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null));
        Object saplingState = defaultState(Class.forName("net.minecraft.init.Blocks").getField("field_150345_g").get(null));
        Object glassState = defaultState(Class.forName("net.minecraft.init.Blocks").getField("field_150359_w").get(null));
        clearVolume(world, 28, 91, 28, 38, 102, 38, airState);
        Object s1 = ProbeCommon.newBlockPos(32, 91, 32);
        Object s2 = ProbeCommon.newBlockPos(33, 91, 32);
        setBlockState(world, ProbeCommon.newBlockPos(33, 90, 32), siltyState);
        setBlockState(world, s1, saplingState);
        setBlockState(world, s2, saplingState);
        for (int dx = -1; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                setBlockState(world, ProbeCommon.newBlockPos(32 + dx, 95, 32 + dz), glassState);
            }
        }
        Object growEvent = Class.forName("net.minecraftforge.event.terraingen.SaplingGrowTreeEvent")
                .getConstructor(Class.forName("net.minecraft.world.World"), Random.class,
                        Class.forName("net.minecraft.util.math.BlockPos"))
                .newInstance(world, new Random(42L), s1);
        boolean grew = (Boolean) Class.forName("rtg.api.world.gen.feature.tree.rtg.RTGSaplingManager")
                .getMethod("manage", Class.forName("net.minecraftforge.event.terraingen.SaplingGrowTreeEvent"))
                .invoke(null, growEvent);
        if (grew) {
            throw new IllegalStateException("Expected 2x1 oak sapling under y+4 glass roof to fail generation");
        }
        if (!getBlockState(world, s1).equals(saplingState) || !getBlockState(world, s2).equals(saplingState)) {
            throw new IllegalStateException("Failed RTG sapling generation did not preserve both saplings!");
        }
        for (int dy = 1; dy <= 3; dy++) {
            if (!getBlockState(world, ProbeCommon.newBlockPos(32, 91 + dy, 32)).equals(airState)
                    || !getBlockState(world, ProbeCommon.newBlockPos(33, 91 + dy, 32)).equals(airState)) {
                throw new IllegalStateException("Partial log leaked at y+" + dy + " after failed RTG sapling generation!");
            }
        }
        LOGGER.info("GTQT_T1_RTGC_SAPLING_OK version=1.1.0 siltyValid=true overgrownRejected=true glassRoofRollback=ok");
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || serverFailed || event.phase != TickEvent.Phase.END) return;
        try {
            Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) return;
            Object player = findPlayer(server);
            if (player == null) return;
            serverTicks++;
            if (!serverRigDone) {
                Object world = Class.forName("net.minecraft.entity.Entity").getField("field_70170_p").get(player);
                int px = (int) Math.floor(Class.forName("net.minecraft.entity.Entity").getField("field_70165_t").getDouble(player));
                int py = Math.max(4, (int) Math.floor(Class.forName("net.minecraft.entity.Entity").getField("field_70163_u").getDouble(player)));
                int pz = (int) Math.floor(Class.forName("net.minecraft.entity.Entity").getField("field_70161_v").getDouble(player));
                Object[] hatches = (Object[]) Class.forName("gregtech.common.metatileentities.MetaTileEntities")
                        .getField("WIRELESS_INPUT_ENERGY_HATCH").get(null);
                Object template = firstNonNull(hatches);
                Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");
                placedWireless = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px, py, pz - 3), template, north, player);
                serverRigDone = true;
                return;
            }
            if (!wirelessGuiOpened && serverTicks >= 40) {
                openMteGui(placedWireless, player);
                wirelessGuiOpened = true;
            }
        } catch (Throwable t) {
            serverFailed = true;
            LOGGER.error("GTQT_T1_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || clientDone || clientFailed || !loadComplete || event.phase != TickEvent.Phase.END) return;
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            Object screen = mcCls.getField("field_71462_r").get(mc);
            Object world = mcCls.getField("field_71441_e").get(mc);
            Object player = mcCls.getField("field_71439_g").get(mc);

            if (!connectAttempted) {
                connectIfAtMainMenu(mc, screen);
                return;
            }
            if (world == null || player == null) {
                if (clientStage >= 3) handleDisconnect(mcCls, mc, screen, world);
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) Class.forName("net.minecraft.entity.Entity")
                            .getMethod("func_70005_c_").invoke(player);
                    verifyQuantumHueClient();
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=track1_closure user=" + name);
                }
                return;
            }

            File shotDir = new File(System.getProperty("gtqt.track1_closure.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage == 0) {
                if (currentMuiBlockPos(screen) == null) {
                    guiOpenTicks = 0;
                    if (stageTicks > 400) throw new IllegalStateException("Timeout waiting for WirelessEnergyHatch MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_T1", new File(shotDir, "01_t1_gt_wireless_energy_hatch_mui2.png"));
                closeGui(mc);
                clientStage = 1;
                stageTicks = 0;
                guiOpenTicks = 0;
                screenOpened = false;
                return;
            }

            if (clientStage == 1) {
                if (!screenOpened) {
                    if (screen != null && stageTicks < 15) return;
                    openHeiCategory("gregtech.fusion_reactor");
                    screenOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timeout waiting for Fusion HEI native layout");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_T1", new File(shotDir, "02_t1_gt_fusion_native_hei_layout.png"));
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                screenOpened = false;
                return;
            }

            if (clientStage == 2) {
                if (!screenOpened) {
                    if (screen != null && stageTicks < 15) return;
                    openOreFocus("Zircon");
                    screenOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timeout waiting for Galaxy Zircon ore vein HEI");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_T1", new File(shotDir, "03_t1_galaxy_t7_t9_ore_vein_hei.png"));
                closeGui(mc);
                clientStage = 3;
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                Class.forName("net.minecraft.world.World").getMethod("func_72882_A").invoke(world);
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            handleDisconnect(mcCls, mc, screen, world);
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_T1_CLIENT_FAILED error=" + t, t);
        }
    }

    private static void verifyQuantumHueClient() throws Exception {
        Object biomeCfg = Class.forName("meowmel.quantumhue.QuantumHueConfig").getField("biome_info").get(null);
        int delay = biomeCfg.getClass().getField("CHANGE_DELAY_TICKS").getInt(biomeCfg);
        if (delay != 20) {
            throw new IllegalStateException("Expected QuantumHue CHANGE_DELAY_TICKS=20, got " + delay);
        }
        Class<?> stateCls = Class.forName("meowmel.quantumhue.biomeInfo.BiomeInfoState");
        java.lang.reflect.Constructor<?> ctor = stateCls.getDeclaredConstructor();
        ctor.setAccessible(true);
        Object state = ctor.newInstance();
        Method tick = stateCls.getDeclaredMethod("tick", String.class, int.class, int.class, boolean.class, int.class);
        tick.setAccessible(true);
        Method displayed = stateCls.getDeclaredMethod("displayedBiome");
        displayed.setAccessible(true);
        tick.invoke(state, "Plains", 20, 40, true, 8);
        tick.invoke(state, "Desert", 20, 40, true, 8);
        if (!"Plains".equals(displayed.invoke(state))) {
            throw new IllegalStateException("BiomeInfoState switched immediately despite delay=20");
        }
        LOGGER.info("GTQT_T1_QUANTUMHUE_OK delayTicks=" + delay + " debounce=ok");
    }

    private static void openHeiCategory(String categoryUid) throws Exception {
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        Object recipesGui = Class.forName("mezz.jei.api.IJeiRuntime").getMethod("getRecipesGui").invoke(jeiRuntime);
        Class.forName("mezz.jei.api.IRecipesGui").getMethod("showCategories", List.class)
                .invoke(recipesGui, Collections.singletonList(categoryUid));
    }

    private static void openOreFocus(String matName) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField("ore").get(null);
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        Object stack = Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", Class.forName("gregtech.api.unification.ore.OrePrefix"),
                        Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, 1);
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        Class<?> runtimeIf = Class.forName("mezz.jei.api.IJeiRuntime");
        Object recipesGui = runtimeIf.getMethod("getRecipesGui").invoke(jeiRuntime);
        Object recipeReg = runtimeIf.getMethod("getRecipeRegistry").invoke(jeiRuntime);
        Class<?> modeCls = Class.forName("mezz.jei.api.recipe.IFocus$Mode");
        Object outputMode = Enum.valueOf((Class<Enum>) modeCls, "OUTPUT");
        Object focus = Class.forName("mezz.jei.api.IRecipeRegistry")
                .getMethod("createFocus", modeCls, Object.class).invoke(recipeReg, outputMode, stack);
        Class.forName("mezz.jei.api.IRecipesGui")
                .getMethod("show", Class.forName("mezz.jei.api.recipe.IFocus")).invoke(recipesGui, focus);
    }

    private static Object firstNonNull(Object[] arr) {
        if (arr == null) return null;
        for (Object o : arr) {
            if (o != null) return o;
        }
        return null;
    }

    private static Object defaultState(Object block) throws Exception {
        return Class.forName("net.minecraft.block.Block").getMethod("func_176223_P").invoke(block);
    }

    private static Object getBlockState(Object world, Object pos) throws Exception {
        return Class.forName("net.minecraft.world.World")
                .getMethod("func_180495_p", Class.forName("net.minecraft.util.math.BlockPos")).invoke(world, pos);
    }

    private static void setBlockState(Object world, Object pos, Object state) throws Exception {
        Class.forName("net.minecraft.world.World").getMethod("func_180501_a",
                        Class.forName("net.minecraft.util.math.BlockPos"),
                        Class.forName("net.minecraft.block.state.IBlockState"), int.class)
                .invoke(world, pos, state, 3);
    }

    private static void clearVolume(Object world, int x0, int y0, int z0, int x1, int y1, int z1, Object air) throws Exception {
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    setBlockState(world, ProbeCommon.newBlockPos(x, y, z), air);
                }
            }
        }
    }

    private static Object placeMetaTileEntity(Object world, Object pos, Object template, Object frontFacing, Object placer) throws Exception {
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object machineBlock = mteCls.getMethod("getBlock").invoke(template);
        setBlockState(world, pos, defaultState(machineBlock));
        Object holder = ProbeCommon.getTileEntity(world, pos);
        if (holder == null) throw new IllegalStateException("Missing MetaTileEntityHolder at " + pos);
        Object placed = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls).invoke(holder, template);
        if (frontFacing != null) {
            mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, frontFacing);
        }
        if (placer != null) {
            mteCls.getMethod("onPlacement", Class.forName("net.minecraft.entity.EntityLivingBase")).invoke(placed, placer);
        }
        return placed;
    }

    private static void openMteGui(Object mte, Object player) throws Exception {
        Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory")
                .getMethod("open", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                        Class.forName("gregtech.api.metatileentity.MetaTileEntity"))
                .invoke(null, player, mte);
    }

    private static Object currentMuiBlockPos(Object screen) throws Exception {
        if (screen == null) return null;
        Class<?> mui = Class.forName("com.cleanroommc.modularui.api.IMuiScreen");
        if (!mui.isInstance(screen)) return null;
        Object ms = mui.getMethod("getScreen").invoke(screen);
        Object container = Class.forName("com.cleanroommc.modularui.screen.ModularScreen").getMethod("getContainer").invoke(ms);
        Object data = Class.forName("com.cleanroommc.modularui.screen.ModularContainer").getMethod("getGuiData").invoke(container);
        Class<?> posData = Class.forName("com.cleanroommc.modularui.factory.PosGuiData");
        if (!posData.isInstance(data)) return null;
        return posData.getMethod("getBlockPos").invoke(data);
    }

    private static void saveScreenFramebuffer(Class<?> mcCls, Object mc, String prefix, File file) throws Exception {
        int width = mcCls.getField("field_71443_c").getInt(mc);
        int height = mcCls.getField("field_71440_d").getInt(mc);
        Object fbo = mcCls.getMethod("func_147110_a").invoke(mc);
        BufferedImage image = (BufferedImage) Class.forName("net.minecraft.util.ScreenShotHelper")
                .getMethod("func_186719_a", int.class, int.class, Class.forName("net.minecraft.client.shader.Framebuffer"))
                .invoke(null, width, height, fbo);
        Set<Integer> colors = new HashSet<>();
        for (int y = 0; y < height; y += Math.max(1, height / 64)) {
            for (int x = 0; x < width; x += Math.max(1, width / 64)) {
                colors.add(image.getRGB(x, y) & 0xffffff);
            }
        }
        if (colors.size() < 16) throw new IllegalStateException("Blank framebuffer for " + file.getName());
        if (!ImageIO.write(image, "png", file) || file.length() < 1024L) {
            throw new IOException("Invalid screenshot " + file);
        }
        LOGGER.info(prefix + "_SCREENSHOT_OK file=" + file.getName() + " width=" + width + " height=" + height);
    }

    private static void closeGui(Object mc) throws Exception {
        Class.forName("net.minecraft.client.Minecraft")
                .getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen"))
                .invoke(mc, (Object) null);
    }

    private void handleDisconnect(Class<?> mcCls, Object mc, Object screen, Object world) throws Exception {
        if (closingNetwork != null) {
            if ((Boolean) closingNetwork.getClass().getMethod("func_150724_d").invoke(closingNetwork)) return;
            if (++closedTicks < 20) return;
            LOGGER.info("GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=" + closedTicks);
            closingNetwork = null;
            if (mcCls.getField("field_71441_e").get(mc) != null) {
                mcCls.getMethod("func_71403_a", Class.forName("net.minecraft.client.multiplayer.WorldClient"))
                        .invoke(mc, (Object) null);
            }
            Object menu = Class.forName("net.minecraft.client.gui.GuiMainMenu").getConstructor().newInstance();
            mcCls.getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen")).invoke(mc, menu);
            return;
        }
        if (world == null && Class.forName("net.minecraft.client.gui.GuiMainMenu").isInstance(screen) && ++menuTicks >= 5) {
            LOGGER.info("GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=" + menuTicks);
            clientDone = true;
            mcCls.getMethod("func_71400_g").invoke(mc);
        }
    }

    private void failClient(String reason) {
        clientFailed = true;
        LOGGER.error("GTQT_T1_CLIENT_FAILED reason=" + reason);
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

    private static Object findPlayer(Object server) throws Exception {
        Object playerList = Class.forName("net.minecraft.server.MinecraftServer").getMethod("func_184103_al").invoke(server);
        List<?> players = (List<?>) Class.forName("net.minecraft.server.management.PlayerList")
                .getMethod("func_181057_v").invoke(playerList);
        return players.isEmpty() ? null : players.get(0);
    }

    private static Object facingByName(Object[] facings, String name) {
        for (Object f : facings) {
            if (((Enum<?>) f).name().equals(name)) return f;
        }
        throw new IllegalArgumentException("Unknown facing " + name);
    }
}
