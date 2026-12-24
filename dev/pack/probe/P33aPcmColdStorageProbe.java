package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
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

@Mod(modid = "gtqt_p33a_probe", name = "GTQT P3.3-A Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P33aPcmColdStorageProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p33a_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p33a.probe");
    private static final String[] EXPECTED_GUIDEQT_PAGES = {
            "gtqt",
            "gtqt/thermal",
            "gtqt/pressure",
            "gtqt/exchange",
            "gtqt/refrigeration",
            "gtqt/regulator",
            "gtqt/simulator"
    };

    private boolean loadComplete;
    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private boolean serverSummaryPrinted;
    private int serverTicks;
    private int serverGuiStage;
    private int serverGuiWaitTicks;

    private Object pcmController;
    private Object pcmEmitter;
    private Object pcmInputHatch;
    private boolean pcmVerified;
    private int pcmSubTicks;

    private Object coldController;
    private Object coldImportHatch;
    private Object coldExportHatch;
    private Object coldWarmHatch;
    private Object coldEmitter;
    private int coldStage;
    private int coldSubTicks;
    private int coldImportBeforeBlock;
    private double coldStoredBeforeDischarge;
    private boolean coldVerified;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P33A_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        loadComplete = true;
    }

    @Mod.EventHandler
    public void onServerStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            verifyServerPreflight();
            LOGGER.info("GTQT_P33A_PREFLIGHT_OK cores=NITRATE_PCM,AL_SI_PCM,CU_SI_PCM,COLD_STORAGE_CORE");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P33A_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class.forName("gregtech.api.heat.SensibleHeatLedger").getConstructor(Class.forName("gregtech.api.heat.HeatBodySpec"));
        Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase")
                .getMethod("resolveToolingPreviewRuntime", Map.class);
        Class<?> casingTypeCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSteamCasing$CasingType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object steamCasing = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks")
                .getField("STEAM_CASING").get(null);
        Method getItemVariant = steamCasing.getClass().getMethod("getItemVariant", strSer, int.class);
        Object assembler = Class.forName("gregtech.api.recipes.RecipeMaps").getField("ASSEMBLER_RECIPES").get(null);
        java.util.Collection<?> recipes = (java.util.Collection<?>) invokeNoArg(assembler, "getRecipeList");

        for (String name : new String[] { "NITRATE_PCM", "AL_SI_PCM", "CU_SI_PCM", "COLD_STORAGE_CORE" }) {
            Object enumVal = Enum.valueOf((Class<? extends Enum>) casingTypeCls, name);
            Object target = getItemVariant.invoke(steamCasing, enumVal, 1);
            if (!hasRecipeOutput(recipes, target)) {
                throw new IllegalStateException("Missing ASSEMBLER_RECIPES entry for BlockSteamCasing." + name);
            }
        }
    }

    private static boolean hasRecipeOutput(java.util.Collection<?> recipes, Object targetStack) throws Exception {
        for (Object recipe : recipes) {
            List<?> outputs = (List<?>) recipe.getClass().getMethod("getOutputs").invoke(recipe);
            for (Object out : outputs) {
                if (sameItemMeta(targetStack, out)) return true;
            }
        }
        return false;
    }

    private static boolean sameItemMeta(Object a, Object b) throws Exception {
        if (ProbeCommon.isEmptyStack(a) || ProbeCommon.isEmptyStack(b)) return false;
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method getItem = stackCls.getMethod("func_77973_b");
        Method getMeta = stackCls.getMethod("func_77960_j");
        return getItem.invoke(a) == getItem.invoke(b) && getMeta.invoke(a).equals(getMeta.invoke(b));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || serverRigFailed) return;
        if (event.phase == TickEvent.Phase.START) {
            if (serverRigBuilt) {
                try {
                    maintainSupplies();
                } catch (Throwable t) {
                    failServer(t);
                }
            }
            return;
        }
        if (event.phase != TickEvent.Phase.END) return;
        try {
            Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) return;
            Object player = findPlayer(server);
            if (player == null) return;
            int ticksExisted = player.getClass().getField("field_70173_aa").getInt(player);
            if (ticksExisted < 25) return;
            Object world = player.getClass().getField("field_70170_p").get(player);

            if (!serverRigBuilt) {
                buildRigs(world, player);
                serverRigBuilt = true;
                maintainSupplies();
                return;
            }
            serverTicks++;
            if (!pcmVerified) stepPcmAssertions();
            if (!coldVerified) stepColdAssertions();

            boolean allDone = pcmVerified && coldVerified;
            if (serverTicks > 400 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.3-A rigs: pcm=" + pcmVerified
                        + " cold=" + coldVerified + " coldStage=" + coldStage);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_P33A_SERVER_RIG_OK tick=" + serverTicks);
            }
            if (serverSummaryPrinted) {
                driveServerGuiStages(player);
            }
        } catch (Throwable t) {
            failServer(t);
        }
    }

    private void failServer(Throwable t) {
        serverRigFailed = true;
        LOGGER.error("GTQT_P33A_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
    }

    private void buildRigs(Object world, Object player) throws Exception {
        int px = (int) Math.floor(player.getClass().getField("field_70165_t").getDouble(player));
        int baseY = Math.max(12, (int) Math.floor(player.getClass().getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(player.getClass().getField("field_70161_v").getDouble(player));

        Object[] facings = ProbeCommon.enumFacings();
        Object north = facingByName(facings, "NORTH");
        Object south = facingByName(facings, "SOUTH");
        Object east = facingByName(facings, "EAST");
        Object west = facingByName(facings, "WEST");

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object invar = Class.forName("gregtech.api.unification.material.Materials").getField("Invar").get(null);
        Object steelState = getSolidSteelState();
        Object alSiState = getSteamCasingState("AL_SI_PCM");
        Object coldCoreState = getSteamCasingState("COLD_STORAGE_CORE");

        int rx = px - 12;
        int ry = baseY + 2;
        int rz = pz - 12;
        buildThermalStorageShell(world, rx, ry, rz, steelState, alSiState);
        pcmController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx, ry, rz),
                coreMtes.getField("THERMAL_STORAGE").get(null), north);
        pcmInputHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx - 2, ry, rz + 2),
                coreMtes.getField("THERMAL_STORAGE_INPUT_HATCH").get(null), west);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx + 2, ry, rz + 2),
                coreMtes.getField("THERMAL_STORAGE_OUTPUT_HATCH").get(null), east);
        attachHeatRegulatorCover(pcmInputHatch, west, 600L, 850, 10);
        Object[] heatOut = (Object[]) gtMtes.getField("HEAT_OUTPUT_HATCH").get(null);
        pcmEmitter = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx - 4, ry, rz + 2), heatOut[3], east);
        placeConductor(world, rx - 3, ry, rz + 2, invar, true, west, east);
        long worldTick = ((Number) invokeNoArg(world, "func_82737_E")).longValue();
        seedHatchHeat(pcmEmitter, 30_000L, 1073);
        seedStorageNbt(pcmController, 5, 399_000.0, "CHARGE_ONLY", Math.max(0L, worldTick - 1L));
        invokeNoArg(pcmController, "checkStructurePattern");

        int cx = px + 6;
        int cy = baseY + 2;
        int cz = pz - 12;
        buildThermalStorageShell(world, cx, cy, cz, steelState, coldCoreState);
        coldController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx, cy, cz),
                coreMtes.getField("THERMAL_STORAGE").get(null), north);
        Object[] fluidIn = (Object[]) gtMtes.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidOut = (Object[]) gtMtes.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] heatIn = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        coldImportHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx - 2, cy, cz + 2), fluidIn[1], west);
        coldExportHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx + 2, cy, cz + 2), fluidOut[1], east);
        coldWarmHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx, cy, cz + 4), heatIn[2], south);
        attachHeatRegulatorCover(coldWarmHatch, south, 200L, 873, 0);
        coldEmitter = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx, cy, cz + 6), heatOut[2], north);
        placeConductor(world, cx, cy, cz + 5, invar, true, north, south);
        seedHatchHeat(coldEmitter, 20_000L, 873);
        setImportFluidHatch(coldImportHatch, "L2RefrigerantCold", 8000);
        seedStorageNbt(coldController, 7, -40_000.0, "CHARGE_ONLY", Math.max(0L, worldTick - 1L));
        invokeNoArg(coldController, "checkStructurePattern");
    }

    private void buildThermalStorageShell(Object world, int cx, int cy, int cz, Object steelState, Object coreState)
            throws Exception {
        for (int z = 0; z <= 4; z++) {
            for (int y = -2; y <= 2; y++) {
                for (int x = -2; x <= 2; x++) {
                    if (x == 0 && y == 0 && z == 0) continue;
                    boolean interior = z >= 1 && z <= 3 && Math.abs(x) <= 1 && Math.abs(y) <= 1;
                    setBlockState(world, ProbeCommon.newBlockPos(cx + x, cy + y, cz + z),
                            interior ? coreState : steelState);
                }
            }
        }
    }

    private void maintainSupplies() throws Exception {
        if (pcmEmitter != null && queryHeatStored(pcmEmitter) < 15_000L) {
            seedHatchHeat(pcmEmitter, 30_000L, 1073);
        }
        if (coldEmitter != null && queryHeatStored(coldEmitter) < 10_000L) {
            seedHatchHeat(coldEmitter, 20_000L, 873);
        }
    }

    private void stepPcmAssertions() throws Exception {
        pcmSubTicks++;
        if (pcmSubTicks < 25) return;
        boolean formed = (Boolean) invokeNoArg(pcmController, "isStructureFormed");
        if (!formed) {
            invokeNoArg(pcmController, "checkStructurePattern");
            return;
        }
        String medium = String.valueOf(invokeNoArg(pcmController, "getActiveMedium"));
        boolean isPcm = (Boolean) invokeNoArg(pcmController, "isPhaseChange");
        double tempK = (Double) invokeNoArg(pcmController, "getTemperatureK");
        double meltFrac = (Double) invokeNoArg(pcmController, "meltFraction");
        double latentHu = (Double) invokeNoArg(pcmController, "latentRemainingHu");
        double storedHu = (Double) invokeNoArg(pcmController, "getStoredHeatHu");
        Object handler = findStorageHandler(pcmInputHatch);
        Object ledger = invokeNoArg(handler, "getSensibleHeatLedger");
        Object spec = invokeNoArg(ledger, "spec");
        boolean specPcm = spec.getClass().getField("hasPhaseChange").getBoolean(spec);
        double specTm = spec.getClass().getField("meltingTemperature").getDouble(spec);

        if (!"AL_SI_PCM".equals(medium) || !isPcm || !specPcm || Math.abs(specTm - 850.0) > 1e-6) {
            throw new IllegalStateException("PCM binding mismatch: medium=" + medium + " isPcm=" + isPcm
                    + " specPcm=" + specPcm + " specTm=" + specTm);
        }
        if (storedHu > 401_040.0 && Math.abs(tempK - 850.0) < 1e-6 && meltFrac > 0.0 && latentHu > 0.0
                && latentHu < 864_000.0) {
            pcmVerified = true;
            LOGGER.info(String.format(Locale.ROOT,
                    "GTQT_P33A_PCM_OK medium=%s tempK=%.2f meltFrac=%.4f latentHu=%.1f storedHu=%.1f",
                    medium, tempK, meltFrac, latentHu, storedHu));
        }
    }

    private void stepColdAssertions() throws Exception {
        coldSubTicks++;
        boolean formed = (Boolean) invokeNoArg(coldController, "isStructureFormed");
        if (!formed) {
            invokeNoArg(coldController, "checkStructurePattern");
            return;
        }
        if (coldStage == 0) {
            if (coldSubTicks < 20) return;
            String medium = String.valueOf(invokeNoArg(coldController, "getActiveMedium"));
            boolean isCold = (Boolean) invokeNoArg(coldController, "isColdBuffer");
            double stored = (Double) invokeNoArg(coldController, "getStoredHeatHu");
            double tempK = (Double) invokeNoArg(coldController, "getTemperatureK");
            int coldRemaining = importTank(coldImportHatch).getFluidAmount();
            int hotReturned = exportTank(coldExportHatch).getFluidAmount();
            int drained = 8000 - coldRemaining;
            if (!"COLD_STORAGE_CORE".equals(medium) || !isCold) {
                throw new IllegalStateException("Cold buffer mismatch: medium=" + medium + " isCold=" + isCold);
            }
            if (drained >= 1000 && hotReturned == drained && stored < -40_900.0 && tempK < 289.0) {
                int cap = exportTank(coldExportHatch).getCapacity();
                setExportFluidHatch(coldExportHatch, "L2RefrigerantHot", cap);
                coldImportBeforeBlock = importTank(coldImportHatch).getFluidAmount();
                coldStage = 1;
                coldSubTicks = 0;
            }
        } else if (coldStage == 1) {
            if (coldSubTicks < 6) return;
            int afterBlock = importTank(coldImportHatch).getFluidAmount();
            int pending = (Integer) invokeNoArg(coldController, "pendingHotReturnLiters");
            if (afterBlock != coldImportBeforeBlock || pending != 0) {
                throw new IllegalStateException("Cold buffer drained L2 with full return hatch: before="
                        + coldImportBeforeBlock + " after=" + afterBlock + " pending=" + pending);
            }
            ProbeCommon.setTankFluid(exportTank(coldExportHatch), null);
            coldStoredBeforeDischarge = (Double) invokeNoArg(coldController, "getStoredHeatHu");
            setStorageControlMode(coldController, "DISCHARGE_ONLY");
            coldStage = 2;
            coldSubTicks = 0;
        } else if (coldStage == 2) {
            // Wait past 20-tick reversal hold so cold bed actively absorbs warm hatch heat.
            if (coldSubTicks < 35) return;
            String state = String.valueOf(invokeNoArg(coldController, "getOperatingState"));
            double stored = (Double) invokeNoArg(coldController, "getStoredHeatHu");
            double absorbed = (Double) invokeNoArg(coldController, "getLastDischargedHu");
            if (!"DISCHARGE".equals(state) || !(absorbed > 0.0) || !(stored > coldStoredBeforeDischarge)) {
                if (coldSubTicks > 90) {
                    throw new IllegalStateException("Cold buffer did not absorb warm hatch heat: state=" + state
                            + " absorbed=" + absorbed + " stored=" + stored + " before=" + coldStoredBeforeDischarge);
                }
                return;
            }
            double ext = (Double) coldController.getClass()
                    .getMethod("absorbExternalHeat", double.class, double.class, boolean.class)
                    .invoke(coldController, 200.0, 400.0, false);
            if (!(ext > 0.0)) {
                throw new IllegalStateException("absorbExternalHeat returned non-positive: " + ext);
            }
            double finalStored = (Double) invokeNoArg(coldController, "getStoredHeatHu");
            double finalTempK = (Double) invokeNoArg(coldController, "getTemperatureK");
            if (finalStored >= 0.0 || finalTempK >= 293.0) {
                throw new IllegalStateException("Cold buffer exceeded ambient: stored=" + finalStored + " tempK=" + finalTempK);
            }
            coldVerified = true;
            LOGGER.info(String.format(Locale.ROOT,
                    "GTQT_P33A_COLD_OK medium=COLD_STORAGE_CORE tempK=%.2f storedHu=%.1f l2Ratio=1:1 blockedSafe=true absorbed=%.1f ext=%.1f",
                    finalTempK, finalStored, absorbed, ext));
        }
    }

    private void driveServerGuiStages(Object player) throws Exception {
        Object container = player.getClass().getField("field_71070_bA").get(player);
        Object invContainer = player.getClass().getField("field_71069_bz").get(player);
        boolean atBase = container == null || container == invContainer;
        if (!atBase) {
            serverGuiWaitTicks = 0;
            return;
        }
        serverGuiWaitTicks++;
        if (serverGuiWaitTicks < 5) return;
        serverGuiWaitTicks = 0;
        if (serverGuiStage == 0) {
            serverGuiStage = 1;
            openMui2Gui(player, pcmController);
        } else if (serverGuiStage == 1) {
            serverGuiStage = 2;
            openMui2Gui(player, coldController);
        }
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
                if (worldJoinTicks < 30) return;
                if (!joinLogged) {
                    joinLogged = true;
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p33a user="
                            + player.getClass().getMethod("func_70005_c_").invoke(player));
                }
                clientStage = 1;
                stageTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.p33a.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 400) throw new IllegalStateException("Timed out waiting for AL_SI_PCM GUI");
                    return;
                }
                if (stageTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P33A",
                        new File(shotDir, "01_thermal_storage_al_si_pcm_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 01 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                return;
            }

            if (clientStage == 2) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 250) throw new IllegalStateException("Timed out waiting for COLD_STORAGE_CORE GUI");
                    return;
                }
                if (stageTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P33A",
                        new File(shotDir, "02_thermal_storage_cold_buffer_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                closeGui(mc);
                verifyGuideQtAutoUpdateAndValidation();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/thermal");
                clientStage = 3;
                stageTicks = 0;
                return;
            }

            if (clientStage == 3) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen) || stageTicks < 20) {
                    if (stageTicks > 120) throw new IllegalStateException("GuideScreen(gtqt/thermal) did not open");
                    return;
                }
                if (!captureAnyGuiScreenshot("GTQT_P33A",
                        new File(shotDir, "03_guideqt_p33a_thermal.png"), guideScreenCls)) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientStage = 4;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage == 4) {
                if (closingNetwork != null) {
                    if ((Boolean) closingNetwork.getClass().getMethod("func_150724_d").invoke(closingNetwork)) {
                        return;
                    }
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
                if (world == null && Class.forName("net.minecraft.client.gui.GuiMainMenu").isInstance(screen)
                        && ++menuTicks >= 5) {
                    LOGGER.info("GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=" + menuTicks);
                    clientDone = true;
                    mcCls.getMethod("func_71400_g").invoke(mc);
                }
            }
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_P33A_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyGuideQtAutoUpdateAndValidation() throws Exception {
        Class<?> cfgCls = Class.forName("meowmel.guideqt.GuideQTConfig");
        File guideDir = (File) cfgCls.getMethod("guideDir").invoke(null);
        File gtqtPagesDir = new File(guideDir, "pages/gtqt");
        Map<String, String> before = hashMarkdownDir(gtqtPagesDir);
        if (before.size() != EXPECTED_GUIDEQT_PAGES.length) {
            throw new IllegalStateException("Expected " + EXPECTED_GUIDEQT_PAGES.length
                    + " pages under " + gtqtPagesDir + ", found " + before.keySet());
        }
        cfgCls.getMethod("updateDefaults", File.class).invoke(null, guideDir);
        Map<String, String> after = hashMarkdownDir(gtqtPagesDir);
        if (!before.equals(after)) {
            throw new IllegalStateException("GuideQTConfig.updateDefaults modified GTQT pages!");
        }
        Object book = Class.forName("meowmel.guideqt.GuideQT").getMethod("reload").invoke(null);
        List<?> warnings = (List<?>) Class.forName("meowmel.guideqt.content.GuideLoader")
                .getMethod("validate", book.getClass()).invoke(null, book);
        if (!warnings.isEmpty()) {
            throw new IllegalStateException("GuideLoader.validate returned warnings: " + warnings);
        }
        Method pageMethod = book.getClass().getMethod("page", String.class);
        for (String id : EXPECTED_GUIDEQT_PAGES) {
            if (pageMethod.invoke(book, id) == null) {
                throw new IllegalStateException("GuideBook missing expected GTQT page: " + id);
            }
        }
        LOGGER.info("GTQT_P33A_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length + " warnings=0");
    }

    private static Map<String, String> hashMarkdownDir(File dir) throws Exception {
        Map<String, String> hashes = new LinkedHashMap<>();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".md"));
        if (files == null) return hashes;
        java.util.Arrays.sort(files);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (File f : files) {
            byte[] digest = md.digest(Files.readAllBytes(f.toPath()));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            hashes.put(f.getName(), sb.toString());
        }
        return hashes;
    }

    private static boolean captureAnyGuiScreenshot(String prefix, File file, Class<?> expectedScreenCls) {
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            Object gui = mcCls.getField("field_71462_r").get(mc);
            if (!expectedScreenCls.isInstance(gui)) {
                throw new IllegalStateException("Expected screen " + expectedScreenCls.getName() + ", got " + gui);
            }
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
            return true;
        } catch (Throwable t) {
            LOGGER.error(prefix + "_SCREENSHOT_FAILED file=" + file + " error=" + t, t);
            return false;
        }
    }

    private void failClient(String reason) {
        clientFailed = true;
        LOGGER.error("GTQT_P33A_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static Object getSolidSteelState() throws Exception {
        Object block = Class.forName("gregtech.common.blocks.MetaBlocks").getField("METAL_CASING").get(null);
        Class<?> enumCls = Class.forName("gregtech.common.blocks.BlockMetalCasing$MetalCasingType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object steel = Enum.valueOf((Class<? extends Enum>) enumCls, "STEEL_SOLID");
        return block.getClass().getMethod("getState", strSer).invoke(block, steel);
    }

    private static Object getSteamCasingState(String variantName) throws Exception {
        Object block = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("STEAM_CASING").get(null);
        Class<?> enumCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSteamCasing$CasingType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object variant = Enum.valueOf((Class<? extends Enum>) enumCls, variantName);
        return block.getClass().getMethod("getState", strSer).invoke(block, variant);
    }

    private static void seedStorageNbt(Object controller, int boundTier, double heatHu, String modeName, long tick)
            throws Exception {
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object root = controller.getClass().getMethod("writeToNBT", nbtCls)
                .invoke(controller, nbtCls.getConstructor().newInstance());
        Object data = nbtCls.getConstructor().newInstance();
        nbtCls.getMethod("func_74768_a", String.class, int.class).invoke(data, "Schema", 2);
        nbtCls.getMethod("func_74768_a", String.class, int.class).invoke(data, "BoundMedium", boundTier);
        nbtCls.getMethod("func_74780_a", String.class, double.class).invoke(data, "HeatHu", heatHu);
        nbtCls.getMethod("func_74780_a", String.class, double.class).invoke(data, "CompensationHu", 0.0);
        nbtCls.getMethod("func_74778_a", String.class, String.class).invoke(data, "ControlMode", modeName);
        nbtCls.getMethod("func_74772_a", String.class, long.class).invoke(data, "Tick", tick);
        nbtCls.getMethod("func_74768_a", String.class, int.class).invoke(data, "PendingHotReturnLiters", 0);
        nbtCls.getMethod("func_74782_a", String.class, Class.forName("net.minecraft.nbt.NBTBase"))
                .invoke(root, "ThermalStorage", data);
        controller.getClass().getMethod("readFromNBT", nbtCls).invoke(controller, root);
    }

    private static void setStorageControlMode(Object controller, String modeName) throws Exception {
        Class<?> modeCls = Class.forName("meowmel.gtqtcore.api.heat.ThermalStorageEngine$ControlMode");
        Object mode = Enum.valueOf((Class<? extends Enum>) modeCls, modeName);
        controller.getClass().getMethod("setControlMode", modeCls).invoke(controller, mode);
    }

    private static Object findStorageHandler(Object storageHatch) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_HEAT_CONTAINER").get(null);
        Object front = invokeNoArg(storageHatch, "getFrontFacing");
        return storageHatch.getClass().getMethod("getCapability",
                Class.forName("net.minecraftforge.common.capabilities.Capability"),
                Class.forName("net.minecraft.util.EnumFacing")).invoke(storageHatch, cap, front);
    }

    private static IFluidTank tankAt0(Object tankList) throws Exception {
        return (IFluidTank) tankList.getClass().getMethod("getTankAt", int.class).invoke(tankList, 0);
    }

    private static IFluidTank importTank(Object fluidHatch) throws Exception {
        return tankAt0(invokeNoArg(fluidHatch, "getImportFluids"));
    }

    private static IFluidTank exportTank(Object fluidHatch) throws Exception {
        return tankAt0(invokeNoArg(fluidHatch, "getExportFluids"));
    }

    private static FluidStack queryGtqtFluid(String materialField, int amount) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials")
                .getField(materialField).get(null);
        return (FluidStack) mat.getClass().getMethod("getFluid", int.class).invoke(mat, amount);
    }

    private static void setImportFluidHatch(Object fluidHatch, String materialField, int amount) throws Exception {
        ProbeCommon.setTankFluid(importTank(fluidHatch), amount <= 0 ? null : queryGtqtFluid(materialField, amount));
    }

    private static void setExportFluidHatch(Object fluidHatch, String materialField, int amount) throws Exception {
        ProbeCommon.setTankFluid(exportTank(fluidHatch), amount <= 0 ? null : queryGtqtFluid(materialField, amount));
    }

    private static Object findPlayer(Object server) throws Exception {
        Object playerList = server.getClass().getMethod("func_184103_al").invoke(server);
        List<?> players = (List<?>) playerList.getClass().getMethod("func_181057_v").invoke(playerList);
        return players.isEmpty() ? null : players.get(0);
    }

    private static Object invokeNoArg(Object obj, String name) throws Exception {
        return obj.getClass().getMethod(name).invoke(obj);
    }

    private static Object facingByName(Object[] facings, String name) {
        for (Object f : facings) {
            if (name.equals(((Enum<?>) f).name())) return f;
        }
        throw new IllegalStateException("Missing EnumFacing " + name);
    }

    private static Object placeMetaTileEntity(Object world, Object pos, Object sample, Object facing) throws Exception {
        Object machineBlock = sample.getClass().getMethod("getBlock").invoke(sample);
        Object state = machineBlock.getClass().getMethod("func_176223_P").invoke(machineBlock);
        setBlockState(world, pos, state);
        Object holder = ProbeCommon.getTileEntity(world, pos);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object placed = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls).invoke(holder, sample);
        mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, facing);
        return placed;
    }

    private static void setBlockState(Object world, Object pos, Object state) throws Exception {
        world.getClass().getMethod("func_180501_a",
                Class.forName("net.minecraft.util.math.BlockPos"),
                Class.forName("net.minecraft.block.state.IBlockState"), int.class)
                .invoke(world, pos, state, 3);
    }

    private static void placeConductor(Object world, int x, int y, int z, Object material, boolean insulated,
                                       Object... conns) throws Exception {
        Object map = Class.forName("gregtech.common.blocks.MetaBlocks").getField("HEAT_CONDUCTOR").get(null);
        Object[] blocks = (Object[]) map.getClass().getMethod("get", Object.class).invoke(map, "gregtech");
        Object pipeBlock = blocks[insulated ? 5 : 0];
        Object state = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Object stack = pipeBlock.getClass().getMethod("getItem", Class.forName("gregtech.api.unification.material.Material"))
                .invoke(pipeBlock, material);
        Class<?> pipeBase = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> facingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object pos = ProbeCommon.newBlockPos(x, y, z);
        setBlockState(world, pos, state);
        Object tile = ProbeCommon.getTileEntity(world, pos);
        pipeBlock.getClass().getMethod("setTileEntityData", pipeBase, stack.getClass()).invoke(pipeBlock, tile, stack);
        Method setConn = tile.getClass().getMethod("setConnection", facingCls, boolean.class, boolean.class);
        for (Object side : conns) setConn.invoke(tile, side, true, false);
    }

    private static Object attachHeatRegulatorCover(Object mte, Object side, long flux, int tempK, int hystK)
            throws Exception {
        Object rl = Class.forName("net.minecraft.util.ResourceLocation").getConstructor(String.class, String.class)
                .newInstance("gregtech", "heat.regulator");
        Class<?> defCls = Class.forName("gregtech.api.cover.CoverDefinition");
        Object def = defCls.getMethod("getCoverById", rl.getClass()).invoke(null, rl);
        Object cover = defCls.getMethod("createCover", Class.forName("gregtech.api.cover.CoverableView"),
                Class.forName("net.minecraft.util.EnumFacing")).invoke(def, mte, side);
        mte.getClass().getMethod("addCover", Class.forName("net.minecraft.util.EnumFacing"),
                Class.forName("gregtech.api.cover.Cover")).invoke(mte, side, cover);
        cover.getClass().getMethod("setMaxFluxHuPerTick", long.class).invoke(cover, flux);
        cover.getClass().getMethod("setMaxAllowedTargetTempK", int.class).invoke(cover, tempK);
        cover.getClass().getMethod("setHysteresisK", int.class).invoke(cover, hystK);
        return cover;
    }

    private static Object findHeatContainer(Object mte) throws Exception {
        Method getTrait = Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getDeclaredMethod("getMTETrait", String.class);
        getTrait.setAccessible(true);
        return getTrait.invoke(mte, "HeatContainerHandler");
    }

    private static void seedHatchHeat(Object hatchMte, long heatHu, int tempK) throws Exception {
        Object c = findHeatContainer(hatchMte);
        Class<?> cls = Class.forName("gregtech.api.capability.impl.HeatContainerHandler");
        cls.getMethod("setHeatStored", long.class).invoke(c, heatHu);
        cls.getMethod("setTemperature", int.class).invoke(c, tempK);
    }

    private static long queryHeatStored(Object mte) throws Exception {
        return (Long) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getHeatStored").invoke(findHeatContainer(mte));
    }

    private static void openMui2Gui(Object player, Object mte) throws Exception {
        Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory")
                .getMethod("open", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                        Class.forName("gregtech.api.metatileentity.MetaTileEntity"))
                .invoke(null, player, mte);
    }

    private static void closeGui(Object mc) throws Exception {
        mc.getClass().getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen"))
                .invoke(mc, (Object) null);
    }

    private static Object currentModularScreen() throws Exception {
        return Class.forName("com.cleanroommc.modularui.screen.ModularScreen").getMethod("getCurrent").invoke(null);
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
}
