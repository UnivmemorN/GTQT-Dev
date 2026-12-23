package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

@Mod(modid = "gtqt_p32_probe", name = "GTQT P3.2 Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P32ThermalControlProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p32_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p32.probe");
    private static final String[] EXPECTED_GUIDEQT_PAGES = {
            "gtqt",
            "gtqt/thermal",
            "gtqt/pressure",
            "gtqt/exchange",
            "gtqt/refrigeration",
            "gtqt/regulator",
            "gtqt/simulator"
    };
    private static final String[] TEMPERER_SYNC_KEYS = {
            "temperer_enabled",
            "temperer_setpoint",
            "temperer_flux",
            "temperer_input_k",
            "temperer_output_k",
            "temperer_stored",
            "temperer_in",
            "temperer_out",
            "temperer_status",
            "temperer_output_face"
    };

    private boolean loadComplete;
    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private boolean serverSummaryPrinted;
    private int serverTicks;
    private int serverGuiStage;
    private int serverGuiWaitTicks;

    private Object hystEmitter;
    private Object hystRecvA;
    private Object hystRecvB;
    private Object hystCoverA;
    private Object hystBranchCover;
    private int hystStage;
    private int hystSubTicks;
    private long hystHeldBaselineA;
    private long hystBaselineB;
    private long hystCooledBaselineA;
    private boolean hystVerified;

    private Object directEmitter;
    private Object directLvRecv;
    private Object tempEmitter;
    private Object tempererMte;
    private Object tempererPos;
    private Object tempLvRecv;
    private int tempStage;
    private int tempSubTicks;
    private long tempBufferBeforeDrop;
    private boolean tempVerified;

    private Object loopTemperer;
    private long loopBaselineHu;
    private int loopSubTicks;
    private boolean loopVerified;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private int planQtPass;
    private long planQtBuiltAt1;
    private int planQtRecipes1;
    private int planQtMachines1;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P32_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_P32_PREFLIGHT_OK tempererRecipes=MV,HV,EV regulatorRecipe=true");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P32_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class.forName("gregtech.api.heat.IHeatRegulatorCover");
        Class.forName("gregtech.common.covers.CoverHeatRegulator");
        Class.forName("meowmel.gtqtcore.api.heat.ThermalTempererProfile");
        Class.forName("meowmel.gtqtcore.api.heat.ThermalTempererEngine");
        Class.forName("meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityThermalTemperer");

        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        for (String field : new String[] { "THERMAL_TEMPERER_MV", "THERMAL_TEMPERER_HV", "THERMAL_TEMPERER_EV" }) {
            Object mte = coreMtes.getField(field).get(null);
            if (mte == null) throw new IllegalStateException("Missing MTE field " + field);
            Object stack = invokeNoArg(mte, "getStackForm");
            if (!hasCraftingRecipe(stack)) {
                throw new IllegalStateException("Missing crafting recipe for " + field);
            }
        }
        Object regItem = Class.forName("gregtech.common.items.MetaItems").getField("COVER_HEAT_REGULATOR").get(null);
        if (regItem == null) throw new IllegalStateException("Missing MetaItems.COVER_HEAT_REGULATOR");
        Object regStack = invokeNoArg(regItem, "getStackForm");
        if (!hasCraftingRecipe(regStack)) {
            throw new IllegalStateException("Missing crafting recipe for COVER_HEAT_REGULATOR");
        }
    }

    private static boolean hasCraftingRecipe(Object targetStack) throws Exception {
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method stacksEqual = stackCls.getMethod("func_77989_b", stackCls, stackCls);
        Method isEmpty = stackCls.getMethod("func_190926_b");
        Object registry = Class.forName("net.minecraft.item.crafting.CraftingManager")
                .getField("field_193380_a").get(null);
        for (Object recipe : (Iterable<?>) registry) {
            Object out = recipe.getClass().getMethod("func_77571_b").invoke(recipe);
            if (out != null && !(Boolean) isEmpty.invoke(out) && (Boolean) stacksEqual.invoke(null, targetStack, out)) {
                return true;
            }
        }
        return false;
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
            if (!hystVerified) stepHysteresisAssertions(world);
            if (!tempVerified) stepTempererAssertions(world);
            if (!loopVerified) stepLoopGuardAssertions();

            boolean allDone = hystVerified && tempVerified && loopVerified;
            if (serverTicks > 350 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.2 server rigs: hyst=" + hystVerified
                        + " (stage=" + hystStage + ") temp=" + tempVerified
                        + " (stage=" + tempStage + ") loop=" + loopVerified);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_P32_SERVER_RIG_OK tick=" + serverTicks);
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
        LOGGER.error("GTQT_P32_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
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
        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object[] heatOutHatches = (Object[]) gtMtes.getField("HEAT_OUTPUT_HATCH").get(null);
        Object invar = Class.forName("gregtech.api.unification.material.Materials").getField("Invar").get(null);

        int hx = px - 10;
        int hz = pz - 10;
        hystEmitter = placeMetaTileEntity(world, ProbeCommon.newBlockPos(hx, baseY, hz), heatOutHatches[1], east);
        hystRecvA = placeMetaTileEntity(world, ProbeCommon.newBlockPos(hx + 2, baseY, hz), heatInHatches[1], west);
        hystRecvB = placeMetaTileEntity(world, ProbeCommon.newBlockPos(hx + 1, baseY, hz + 1), heatInHatches[1], north);
        placeConductor(world, hx + 1, baseY, hz, invar, true, west, east, south);
        seedHatchHeat(hystEmitter, 2000L, 673);
        hystBranchCover = attachHeatRegulatorCover(hystEmitter, east, 400L, 500, 50);
        hystCoverA = attachHeatRegulatorCover(hystRecvA, west, 400L, 500, 50);

        int dx = px + 2;
        int dz = pz - 10;
        directEmitter = placeMetaTileEntity(world, ProbeCommon.newBlockPos(dx, baseY, dz), heatOutHatches[3], east);
        directLvRecv = placeMetaTileEntity(world, ProbeCommon.newBlockPos(dx + 2, baseY, dz), heatInHatches[1], west);
        placeConductor(world, dx + 1, baseY, dz, invar, true, west, east);
        seedHatchHeat(directEmitter, 20_000L, 1073);

        int tx = px + 2;
        int tz = pz - 6;
        tempEmitter = placeMetaTileEntity(world, ProbeCommon.newBlockPos(tx, baseY, tz), heatOutHatches[3], east);
        tempererPos = ProbeCommon.newBlockPos(tx + 2, baseY, tz);
        tempererMte = placeMetaTileEntity(world, tempererPos, coreMtes.getField("THERMAL_TEMPERER_MV").get(null), north);
        tempererMte.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(tempererMte, east);
        tempererMte.getClass().getMethod("setSetpointTempK", int.class).invoke(tempererMte, 650);
        tempLvRecv = placeMetaTileEntity(world, ProbeCommon.newBlockPos(tx + 4, baseY, tz), heatInHatches[1], west);
        placeConductor(world, tx + 1, baseY, tz, invar, true, west, east);
        placeConductor(world, tx + 3, baseY, tz, invar, true, west, east);
        seedHatchHeat(tempEmitter, 30_000L, 1073);

        int lx = px - 10;
        int lz = pz - 5;
        loopTemperer = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx, baseY, lz),
                coreMtes.getField("THERMAL_TEMPERER_MV").get(null), north);
        loopTemperer.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(loopTemperer, east);
        seedSensibleHeat(loopTemperer, 4_000.0);
        loopBaselineHu = (Long) invokeNoArg(loopTemperer, "getTrendStoredHu");
        placeConductor(world, lx + 1, baseY, lz, invar, true, west, south);
        placeConductor(world, lx + 1, baseY, lz + 1, invar, true, north, west);
        placeConductor(world, lx, baseY, lz + 1, invar, true, east, north);
    }

    private void maintainSupplies() throws Exception {
        if (hystEmitter != null && queryHeatStored(hystEmitter) < 1_500L) {
            seedHatchHeat(hystEmitter, 2_000L, 673);
        }
        if (directEmitter != null && queryHeatStored(directEmitter) < 10_000L) {
            seedHatchHeat(directEmitter, 20_000L, 1073);
        }
        if (tempEmitter != null && queryHeatStored(tempEmitter) < 15_000L) {
            seedHatchHeat(tempEmitter, 30_000L, 1073);
        }
        if (tempVerified && tempLvRecv != null && queryHeatStored(tempLvRecv) > 800L) {
            // Keep downstream LV hatch consuming heat so Temperer stays actively PASSING for GUI screenshot.
            drainSensibleHeat(tempLvRecv, 400.0);
        }
    }

    private void stepHysteresisAssertions(Object world) throws Exception {
        hystSubTicks++;
        long tick = ((Number) invokeNoArg(world, "func_82737_E")).longValue();
        if (hystStage == 0) {
            long storedA = queryHeatStored(hystRecvA);
            // LV input hatch at 500 K -> maximumHu = 836.7158 HU; whole-HU emitter latches at 836 HU
            if (storedA >= 836L && hystSubTicks >= 4) {
                drainSensibleHeat(hystRecvA, 20.0); // ~494.8 K: inside hysteresis band (450..500 K)
                drainSensibleHeat(hystRecvB, 300.0); // Drop B well below resume (<= 420 K) so B demands heat
                hystHeldBaselineA = queryHeatStored(hystRecvA);
                hystBaselineB = queryHeatStored(hystRecvB);
                hystStage = 1;
                hystSubTicks = 0;
            }
        } else if (hystStage == 1 && hystSubTicks >= 4) {
            long storedA = queryHeatStored(hystRecvA);
            long storedB = queryHeatStored(hystRecvB);
            String statusA = String.valueOf(hystCoverA.getClass()
                    .getMethod("getThermalStatus", long.class).invoke(hystCoverA, tick));
            if (storedA != hystHeldBaselineA || !"HYSTERESIS_HOLD".equals(statusA)) {
                throw new IllegalStateException("Receiver A did not hold in hysteresis band: storedA=" + storedA
                        + " baselineA=" + hystHeldBaselineA + " statusA=" + statusA);
            }
            if (storedB <= hystBaselineB) {
                throw new IllegalStateException("Receiver B starved while Receiver A was held: storedB=" + storedB
                        + " baselineB=" + hystBaselineB);
            }
            // Now cool A below resume temperature (450 K -> ~634.61 HU): drain 220 HU -> ~596 HU (~440 K)
            drainSensibleHeat(hystRecvA, 220.0);
            hystCooledBaselineA = queryHeatStored(hystRecvA);
            hystStage = 2;
            hystSubTicks = 0;
        } else if (hystStage == 2 && hystSubTicks >= 4) {
            long storedA = queryHeatStored(hystRecvA);
            if (storedA <= hystCooledBaselineA) {
                throw new IllegalStateException("Receiver A did not resume below 450 K: storedA=" + storedA
                        + " cooledBaselineA=" + hystCooledBaselineA);
            }
            // Wait until A re-latches within one lossy-pipe step of 836.7158 HU (500 K), then drop 20 HU for HYSTERESIS_HOLD screenshot
            String statusA = String.valueOf(hystCoverA.getClass()
                    .getMethod("getThermalStatus", long.class).invoke(hystCoverA, tick));
            if (storedA >= 835L && ("TEMP_CEILING".equals(statusA) || "HYSTERESIS_HOLD".equals(statusA))) {
                drainSensibleHeat(hystRecvA, 20.0);
                hystStage = 3;
                hystSubTicks = 0;
            }
        } else if (hystStage == 3 && hystSubTicks >= 2) {
            int hystVal = (Integer) invokeNoArg(hystCoverA, "getHysteresisK");
            int resumeVal = (Integer) invokeNoArg(hystCoverA, "getResumeTempK");
            String statusA = String.valueOf(hystCoverA.getClass()
                    .getMethod("getThermalStatus", long.class).invoke(hystCoverA, tick));
            if (hystVal != 50 || resumeVal != 450 || !"HYSTERESIS_HOLD".equals(statusA)) {
                throw new IllegalStateException("Unexpected final hysteresis state: hyst=" + hystVal
                        + " resume=" + resumeVal + " status=" + statusA);
            }
            hystVerified = true;
            LOGGER.info("GTQT_P32_HYSTERESIS_OK stopK=500 hystK=50 resumeK=450 heldA=" + queryHeatStored(hystRecvA)
                    + " unstarvedB=" + queryHeatStored(hystRecvB) + " status=" + statusA);
        }
    }

    private void stepTempererAssertions(Object world) throws Exception {
        tempSubTicks++;
        long tick = ((Number) invokeNoArg(world, "func_82737_E")).longValue();
        if (tempStage == 0 && tempSubTicks >= 6) {
            long directStored = queryHeatStored(directLvRecv);
            Object directHc = findHeatContainer(directLvRecv);
            Object directWarn = invokeNoArg(directHc, "getOverheatWarning");
            boolean directOverheated = (Boolean) directWarn.getClass().getMethod("isActive", long.class)
                    .invoke(directWarn, tick);
            if (directStored != 0L || !directOverheated) {
                throw new IllegalStateException("Direct 1073K->673K control failed: stored=" + directStored
                        + " overheated=" + directOverheated);
            }
            long lvStored = queryHeatStored(tempLvRecv);
            int lvTemp = queryHeatTemp(tempLvRecv);
            Object lvHc = findHeatContainer(tempLvRecv);
            Object lvWarn = invokeNoArg(lvHc, "getOverheatWarning");
            boolean lvOverheated = (Boolean) lvWarn.getClass().getMethod("isActive", long.class).invoke(lvWarn, tick);
            int bufTemp = (Integer) invokeNoArg(tempererMte, "getTrendTemperatureK");
            if (lvOverheated) {
                throw new IllegalStateException("Tempered LV hatch unexpectedly overheated!");
            }
            if (lvStored >= 400L && bufTemp >= 700) {
                if (lvTemp > 650) {
                    throw new IllegalStateException("Tempered LV hatch exceeded 650 K setpoint: " + lvTemp);
                }
                tempBufferBeforeDrop = (Long) invokeNoArg(tempererMte, "getTrendStoredHu");
                tempererMte.getClass().getMethod("setSetpointTempK", int.class).invoke(tempererMte, 480);
                tempStage = 1;
                tempSubTicks = 0;
            }
        } else if (tempStage == 1 && tempSubTicks >= 2) {
            long bufAfterDrop = (Long) invokeNoArg(tempererMte, "getTrendStoredHu");
            int outTempAfterDrop = (Integer) invokeNoArg(tempererMte, "getOutputTempK");
            if (bufAfterDrop < tempBufferBeforeDrop) {
                throw new IllegalStateException("Lowering setpoint destroyed buffer heat: before="
                        + tempBufferBeforeDrop + " after=" + bufAfterDrop);
            }
            if (outTempAfterDrop > 480) {
                throw new IllegalStateException("Output temperature did not drop to <= 480 K: " + outTempAfterDrop);
            }
            tempererMte.getClass().getMethod("setSetpointTempK", int.class).invoke(tempererMte, 650);
            drainSensibleHeat(tempLvRecv, 400.0);
            tempStage = 2;
            tempSubTicks = 0;
        } else if (tempStage == 2 && tempSubTicks >= 3) {
            String status = String.valueOf(invokeNoArg(tempererMte, "getStatus"));
            long outFlow = (Long) invokeNoArg(tempererMte, "getTrendOutputHuPerTick");
            int outK = (Integer) invokeNoArg(tempererMte, "getOutputTempK");
            if (!"PASSING".equals(status) || outFlow <= 0L || outK != 650) {
                throw new IllegalStateException("Temperer did not resume active PASSING at 650 K: status=" + status
                        + " outFlow=" + outFlow + " outK=" + outK);
            }
            tempVerified = true;
            LOGGER.info("GTQT_P32_TEMPERER_OK directBypassBlocked=true bufK="
                    + invokeNoArg(tempererMte, "getTrendTemperatureK") + " outK=" + outK
                    + " lvStored=" + queryHeatStored(tempLvRecv) + " hotDropConserved=true");
        }
    }

    private void stepLoopGuardAssertions() throws Exception {
        loopSubTicks++;
        if (loopSubTicks < 5) return;
        boolean loopFlag = (Boolean) invokeNoArg(loopTemperer, "isLoopDetected");
        String status = String.valueOf(invokeNoArg(loopTemperer, "getStatus"));
        long stored = (Long) invokeNoArg(loopTemperer, "getTrendStoredHu");
        if (!loopFlag || !"LOOP_DETECTED".equals(status) || stored != loopBaselineHu) {
            throw new IllegalStateException("Loop guard failed: loop=" + loopFlag + " status=" + status
                    + " stored=" + stored + " baseline=" + loopBaselineHu);
        }
        loopVerified = true;
        LOGGER.info("GTQT_P32_LOOP_GUARD_OK status=" + status + " preservedHu=" + stored);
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
            hystCoverA.getClass().getMethod("openUI", Class.forName("net.minecraft.entity.player.EntityPlayerMP"))
                    .invoke(hystCoverA, player);
        } else if (serverGuiStage == 1) {
            serverGuiStage = 2;
            openMui2Gui(player, tempererMte);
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
                    verifyPlanQtColdAtJoin();
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p32 user="
                            + player.getClass().getMethod("func_70005_c_").invoke(player));
                }
                clientStage = 1;
                stageTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.p32.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 400) throw new IllegalStateException("Timed out waiting for CoverHeatRegulator GUI");
                    return;
                }
                if (stageTicks < 20) return;
                Object hystVal = ProbeCommon.syncedValue(mui, "heat_reg_hysteresis");
                Object statusVal = ProbeCommon.syncedValue(mui, "heat_reg_status");
                if (!Integer.valueOf(50).equals(hystVal) || statusVal == null) {
                    throw new IllegalStateException("Unexpected CoverHeatRegulator sync: hyst=" + hystVal
                            + " status=" + statusVal);
                }
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P32",
                        new File(shotDir, "01_heat_regulator_hysteresis_mui2.png"), null, s -> true)) {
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
                    if (stageTicks > 250) throw new IllegalStateException("Timed out waiting for Thermal Temperer GUI");
                    return;
                }
                if (stageTicks < 20) return;
                for (String key : TEMPERER_SYNC_KEYS) {
                    if (ProbeCommon.syncedValue(mui, key) == null) {
                        throw new IllegalStateException("Null synced value for " + key);
                    }
                }
                Object syncedOutK = ProbeCommon.syncedValue(mui, "temperer_output_k");
                if (!Integer.valueOf(650).equals(syncedOutK)) {
                    throw new IllegalStateException("Expected synced temperer_output_k=650 while passing, got " + syncedOutK);
                }
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P32",
                        new File(shotDir, "02_thermal_temperer_mv_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                closeGui(mc);
                verifyGuideQtAutoUpdateAndValidation();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/regulator");
                clientStage = 3;
                stageTicks = 0;
                return;
            }

            if (clientStage == 3) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen) || stageTicks < 20) {
                    if (stageTicks > 120) throw new IllegalStateException("GuideScreen(gtqt/regulator) did not open");
                    return;
                }
                if (!captureAnyGuiScreenshot("GTQT_P32",
                        new File(shotDir, "03_guideqt_p32_regulator.png"), guideScreenCls)) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                closeGui(mc);
                Class.forName("meowmel.planqt.PlanQtData").getMethod("reloadAsync").invoke(null);
                planQtPass = 0;
                clientStage = 4;
                stageTicks = 0;
                return;
            }

            if (clientStage == 4) {
                Class<?> dataCls = Class.forName("meowmel.planqt.PlanQtData");
                boolean loading = (Boolean) dataCls.getMethod("loading").invoke(null);
                if (loading) {
                    if (stageTicks > 1200) {
                        throw new IllegalStateException("Timed out waiting for PlanQtData.reloadAsync pass " + planQtPass);
                    }
                    return;
                }
                String lastError = String.valueOf(dataCls.getMethod("lastError").invoke(null));
                boolean ready = (Boolean) dataCls.getMethod("ready").invoke(null);
                long builtAt = (Long) dataCls.getMethod("builtAt").invoke(null);
                Map<?, ?> counts = (Map<?, ?>) dataCls.getMethod("counts").invoke(null);
                int recipes = (Integer) invokeNoArg(dataCls.getMethod("index").invoke(null), "size");
                int machines = (Integer) invokeNoArg(dataCls.getMethod("machines").invoke(null), "size");
                int gtCount = counts.get("gt") instanceof Number ? ((Number) counts.get("gt")).intValue() : 0;
                int vanillaCount = counts.get("vanilla") instanceof Number ? ((Number) counts.get("vanilla")).intValue() : 0;
                if (!lastError.isEmpty() || !ready || builtAt <= 0L || recipes <= 1000 || machines <= 0
                        || gtCount <= 0 || vanillaCount <= 0) {
                    throw new IllegalStateException("PlanQtData reload pass " + planQtPass + " invalid: ready=" + ready
                            + " builtAt=" + builtAt + " error=" + lastError + " recipes=" + recipes
                            + " machines=" + machines + " counts=" + counts);
                }
                if (planQtPass == 0) {
                    planQtBuiltAt1 = builtAt;
                    planQtRecipes1 = recipes;
                    planQtMachines1 = machines;
                    dataCls.getMethod("reloadAsync").invoke(null);
                    planQtPass = 1;
                    stageTicks = 0;
                    return;
                }
                if (builtAt < planQtBuiltAt1 || recipes != planQtRecipes1 || machines != planQtMachines1) {
                    throw new IllegalStateException("PlanQtData second reload drifted: builtAt=" + builtAt
                            + " (first=" + planQtBuiltAt1 + ") recipes=" + recipes + " (first=" + planQtRecipes1
                            + ") machines=" + machines + " (first=" + planQtMachines1 + ")");
                }
                Runtime rt = Runtime.getRuntime();
                long usedMiB = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
                LOGGER.info("GTQT_P32_PLANQT_RELOAD_OK recipes=" + recipes + " machines=" + machines
                        + " gt=" + gtCount + " vanilla=" + vanillaCount + " producedKeys=" + counts.get("producedKeys")
                        + " consumedKeys=" + counts.get("consumedKeys")
                        + " builtAt1=" + planQtBuiltAt1 + " builtAt2=" + builtAt + " usedMiB=" + usedMiB);
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientStage = 5;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage == 5) {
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
            LOGGER.error("GTQT_P32_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyPlanQtColdAtJoin() throws Exception {
        Class<?> dataCls = Class.forName("meowmel.planqt.PlanQtData");
        boolean loading = (Boolean) dataCls.getMethod("loading").invoke(null);
        boolean ready = (Boolean) dataCls.getMethod("ready").invoke(null);
        long builtAt = (Long) dataCls.getMethod("builtAt").invoke(null);
        String lastError = String.valueOf(dataCls.getMethod("lastError").invoke(null));
        if (loading || ready || builtAt != 0L || !lastError.isEmpty()) {
            throw new IllegalStateException("PlanQtData was not cold at world join: loading=" + loading
                    + " ready=" + ready + " builtAt=" + builtAt + " lastError=" + lastError);
        }
        LOGGER.info("GTQT_P32_PLANQT_COLD_OK loading=false ready=false builtAt=0");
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
        LOGGER.info("GTQT_P32_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length + " warnings=0");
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
        LOGGER.error("GTQT_P32_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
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

    private static void seedSensibleHeat(Object mte, double heatHu) throws Exception {
        Object c = findHeatContainer(mte);
        Class.forName("gregtech.api.capability.impl.HeatContainerHandler")
                .getMethod("changeHeatExact", double.class).invoke(c, heatHu);
    }

    private static void drainSensibleHeat(Object mte, double heatHu) throws Exception {
        Object c = findHeatContainer(mte);
        Class.forName("gregtech.api.capability.impl.HeatContainerHandler")
                .getMethod("changeHeatExact", double.class).invoke(c, -heatHu);
    }

    private static long queryHeatStored(Object mte) throws Exception {
        return (Long) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getHeatStored").invoke(findHeatContainer(mte));
    }

    private static int queryHeatTemp(Object mte) throws Exception {
        return (Integer) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getTemperature").invoke(findHeatContainer(mte));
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
