package gtqtdev.phase2bprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.imageio.ImageIO;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqtphase2bthermalpressureprobe", version = "1", acceptableRemoteVersions = "*")
public final class Phase2BThermalPressureProbe {

    private static final Logger LOGGER = LogManager.getLogger("gtqtphase2bthermalpressureprobe");
    private static final String USER = "Pack19Probe";
    private static final double ATM_PA = 101_325.0D;
    private static final double MV_TARGET_PA = 82_000_000.0D;

    private static final String[] SCREENSHOT_NAMES = {
            "01_mv_compressor_intercooled_mui2.png",
            "02_heat_distillation_vacuum_mui2.png",
            "03_pressure_regulator_valve_mui2.png",
            "04_pressure_isolation_flash_mui2.png"
    };

    private boolean enabled;
    private boolean loadComplete;

    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private int serverTicksAfterRig;
    private int serverGuiStage;
    private boolean serverSummaryPrinted;

    private Object bareMvComp;
    private Object bareMvHatch;
    private Object deadEndMvComp;
    private Object deadEndMvHatch;
    private Object intercooledMvComp;
    private Object intercooledMvHatch;
    private Object rad2A3;

    private Object axialComp;
    private Object axialPressureHatch;
    private Object axialSinkTank;
    private Object axialHeatOutHatch;
    private Object rad2A4;

    private Object swapControllerPos;
    private Object swapController;
    private Object swapPressureHatch;
    private Object swapEvHeatOutHatch;
    private long swapStored373HuAt15;
    private double swapPressureAt15;
    private boolean swapNoPromoteVerified;

    private double bareParticlesAt49;
    private double deadEndParticlesAt49;
    private double intercooledParticlesAt49;
    private double axialParticlesAt49;
    private double bareRateAt50;
    private double deadEndRateAt50;
    private double intercooledRateAt50;
    private double axialRateAt50;
    private long deadEndResidualHuAt50 = -1L;
    private long intercooledResidualHuAt50 = -1L;
    private long rad2A3DissipatedAt50;
    private long rad2A4DissipatedAt50;
    private int maxObservedAxialOutTempK;
    private int bareReachedTick = -1;
    private int deadEndReachedTick = -1;
    private int intercooledReachedTick = -1;

    private Object atmTower;
    private Object vacTower;
    private Object vacTowerPressureHatch;
    private int atmTargetTempK = 540;
    private boolean atmPausedAt540Verified;
    private boolean atmActiveAt620Verified;
    private boolean vacStartedAt540Verified;

    private Object prvUpstreamTank;
    private Object prvPipePosA;
    private Object prvPipePosB;
    private Object prvDownstreamHatch;
    private Object prvCover;
    private double prvRegulatedDownPa;
    private boolean prvSplitVerified;
    private boolean prvRegulatedVerified;
    private boolean prvNoBackflowVerified;

    private Object stage1Tank;
    private Object flashChamber;
    private Object stage2Tank;
    private Object isoValve1;
    private Object isoValve2;
    private double nBeforeStage1;
    private double nBeforeStage2;
    private double stage1EqPa;
    private double stage2EqPa;
    private boolean flashCascadeVerified;

    private Object sharedTankB;
    private Object sharedChamber;
    private Object sharedTankC;
    private Object sharedValveB;
    private Object sharedValveC;
    private double nSharedBefore;

    private Object checkHost;
    private Object checkDownstream;
    private double nCheckForwardBefore;
    private boolean checkReverseBlockedVerified;

    private Object reliefHost;
    private Object reliefRecoveryTank;
    private double nReliefBefore;
    private double nReliefSaturatedBefore;
    private boolean reliefBufferRecoveryVerified;
    private boolean sharedCheckReliefVerified;

    private Object asymSourceA;
    private Object asymTargetB;
    private Object asymTargetC;
    private boolean asymSharedVerified;

    private Object chain1A;
    private Object chain1B;
    private Object chain1C;
    private Object chain1ValveAB;
    private Object chain1ValveBC;
    private Object chain2A;
    private Object chain2B;
    private Object chain2C;
    private Object chain2ValveAB;
    private Object chain2ValveBC;
    private double chainStep1CPa;
    private boolean chainStep1Verified;
    private boolean chainOrderVerified;

    private Object breakPipePosA;
    private Object breakPipePosB;
    private double breakSurvivingPa;
    private boolean pipeTickableUpgradeVerified;
    private boolean pipeBreakVerified;

    private boolean clientFinished;
    private boolean clientConnectAttempted;
    private int clientMenuTicksBeforeConnect;
    private boolean clientReturningToMenu;
    private Object clientClosingNetwork;
    private int clientClosedTicks;
    private int clientMenuTicks;
    private int clientValidChunkTicks;

    private int clientGuiStageCompleted;
    private int clientStageTicks;
    private boolean clientStageCaptured;
    private String pendingScreenshotName;
    private int pendingScreenshotStage = -1;
    private int capturedScreenshots;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        this.enabled = Boolean.getBoolean("gtqt.phase2b.probe");
        if (this.enabled) {
            MinecraftForge.EVENT_BUS.register(this);
        }
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        this.loadComplete = true;
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!enabled || serverRigFailed) {
            return;
        }
        if (event.phase == TickEvent.Phase.START) {
            if (serverRigBuilt) {
                try {
                    maintainRigSupplies();
                } catch (Throwable t) {
                    failServerRig(t);
                }
            }
            return;
        }
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        try {
            Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) {
                return;
            }
            Object player = findProbePlayer(server);
            if (player == null) {
                return;
            }
            int ticksExisted = getField(player, "field_70173_aa", "ticksExisted").getInt(player);
            if (ticksExisted < 25) {
                return;
            }
            Object world = getField(player, "field_70170_p", "world").get(player);
            if (!serverRigBuilt) {
                buildServerTestRig(world, player);
                serverRigBuilt = true;
                maintainRigSupplies();
                return;
            }

            serverTicksAfterRig++;
            stepServerAssertions(world, player);
        } catch (Throwable t) {
            failServerRig(t);
        }
    }

    private void failServerRig(Throwable t) {
        serverRigFailed = true;
        LOGGER.error("GTQT_PHASE2B_SERVER_RIG_FAILED tick=" + serverTicksAfterRig + " error="
                + t.getClass().getName() + ":" + t.getMessage(), t);
    }

    private void maintainRigSupplies() throws Exception {
        topUpSingleblockEnergy(bareMvComp);
        topUpSingleblockEnergy(deadEndMvComp);
        topUpSingleblockEnergy(intercooledMvComp);
        topUpMultiblockEnergy(axialComp);
        topUpMultiblockEnergy(swapController);
        pinMultiblockHeatTemperature(atmTower, atmTargetTempK);
        pinMultiblockHeatTemperature(vacTower, 540);
    }

    private void buildServerTestRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(getField(player, "field_70165_t", "posX").getDouble(player));
        int baseY = Math.max(5, (int) Math.floor(getField(player, "field_70163_u", "posY").getDouble(player)));
        int pz = (int) Math.floor(getField(player, "field_70161_v", "posZ").getDouble(player));

        verifyValveMetaItemsAndDefinitions();

        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object north = enumFacingCls.getField("NORTH").get(null);
        Object south = enumFacingCls.getField("SOUTH").get(null);
        Object east = enumFacingCls.getField("EAST").get(null);
        Object west = enumFacingCls.getField("WEST").get(null);

        Class<?> gtqtMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");

        Object[] pressureCompressors = (Object[]) gtqtMtes.getField("PRESSURE_COMPRESSOR").get(null);
        Object[] pressureHatches = (Object[]) gtqtMtes.getField("PRESSURE_HATCH").get(null);
        Object[] gasTanks = (Object[]) gtqtMtes.getField("GAS_TANK").get(null);
        Object[] heatInputHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object[] heatOutputHatches = (Object[]) gtMtes.getField("HEAT_OUTPUT_HATCH").get(null);
        Object[] energyInputHatches = (Object[]) gtMtes.getField("ENERGY_INPUT_HATCH").get(null);
        Object radiatorSample = gtqtMtes.getField("HEAT_RADIATOR").get(null);
        Object distillSample = gtqtMtes.getField("HEAT_DISTILLATION_TOWER").get(null);
        Object axialSample = gtqtMtes.getField("SUBSONIC_AXIAL_COMPRESSOR").get(null);
        Object turboSample = gtqtMtes.getField("LOW_POWER_TURBOMOLECULAR_PUMP").get(null);
        Object copper = Class.forName("gregtech.api.unification.material.Materials").getField("Copper").get(null);

        bareMvComp = placeMetaTileEntity(world, newBlockPos(px + 4, baseY, pz - 10), pressureCompressors[1], north);
        setOutputFacing(bareMvComp, south);
        setCompressorTarget(bareMvComp, MV_TARGET_PA);
        bareMvHatch = placeMetaTileEntity(world, newBlockPos(px + 4, baseY, pz - 9), pressureHatches[2], south);

        deadEndMvComp = placeMetaTileEntity(world, newBlockPos(px + 6, baseY, pz - 10), pressureCompressors[1], north);
        setOutputFacing(deadEndMvComp, south);
        setCompressorTarget(deadEndMvComp, MV_TARGET_PA);
        deadEndMvHatch = placeMetaTileEntity(world, newBlockPos(px + 6, baseY, pz - 9), pressureHatches[2], south);
        placeHeatConductorSegment(world, newBlockPos(px + 7, baseY, pz - 10), copper, 0, west, east);
        placeHeatConductorSegment(world, newBlockPos(px + 8, baseY, pz - 10), copper, 0, west, east);

        Map<String, Integer> radSmallChannels = new HashMap<>();
        radSmallChannels.put(queryStructureChannelName("STRUCTURE_WIDTH"), 5);
        radSmallChannels.put(queryStructureChannelName("STRUCTURE_HEIGHT"), 6);
        rad2A3 = placeMetaTileEntity(world, newBlockPos(px + 12, baseY, pz - 5), radiatorSample, north);
        creativeAutoBuildMultiblock(player, rad2A3, radSmallChannels);
        Object rad2A3InHatch = replaceFirstInputHeatHatch(world, rad2A3, heatInputHatches[2], north);
        invokeNoArg(rad2A3, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(rad2A3, "isStructureFormed")) {
            throw new IllegalStateException("Small HeatRadiator failed to form");
        }
        Object rad3HatchPos = invokeNoArg(rad2A3InHatch, "getPos");
        int hx = (Integer) invokeNoArg(rad3HatchPos, "func_177958_n", "getX");
        int hy = (Integer) invokeNoArg(rad3HatchPos, "func_177956_o", "getY");
        int hz = (Integer) invokeNoArg(rad3HatchPos, "func_177952_p", "getZ");
        placeHeatConductorSegment(world, newBlockPos(hx, hy, hz - 1), copper, 5, north, south);
        placeHeatConductorSegment(world, newBlockPos(hx, hy, hz - 2), copper, 5, north, south);
        intercooledMvComp = placeMetaTileEntity(world, newBlockPos(hx, hy, hz - 3), pressureCompressors[1], east);
        setOutputFacing(intercooledMvComp, north);
        setCompressorTarget(intercooledMvComp, MV_TARGET_PA);
        intercooledMvHatch = placeMetaTileEntity(world, newBlockPos(hx, hy, hz - 4), pressureHatches[2], north);

        Map<String, Integer> zeroHeatOutChannels = Collections.singletonMap(
                queryAbilityChannelKey(false, "OUTPUT_HEAT"), 0);
        axialComp = placeMetaTileEntity(world, newBlockPos(px + 18, baseY + 1, pz + 8), axialSample, north);
        creativeAutoBuildMultiblock(player, axialComp, zeroHeatOutChannels);
        if (!(Boolean) invokeNoArg(axialComp, "isStructureFormed")
                || !queryMultiblockAbilityList(axialComp, false, "OUTPUT_HEAT").isEmpty()) {
            throw new IllegalStateException("SubsonicAxialCompressor failed initial 0-heat-hatch form");
        }
        upgradeAxialPressureAndHeatOut(world, player, axialComp, pressureHatches[5], gasTanks[5],
                energyInputHatches[4], heatOutputHatches[4], heatInputHatches[4], radiatorSample, copper, px, baseY);
        buildControllerSwapRig(world, player, turboSample, pressureHatches[5], gasTanks[5],
                energyInputHatches[4], heatOutputHatches[4], zeroHeatOutChannels, px + 22, baseY, pz + 8);

        Map<String, Integer> atmDistillChannels = new HashMap<>();
        atmDistillChannels.put(queryStructureChannelName("STRUCTURE_HEIGHT"), 4);
        atmDistillChannels.put(queryAbilityChannelKey(true, "PRESSURE_CONTAINER"), 0);

        atmTower = placeMetaTileEntity(world, newBlockPos(px - 10, baseY + 1, pz - 8), distillSample, north);
        creativeAutoBuildMultiblock(player, atmTower, atmDistillChannels);
        replaceAllInputHeatHatches(world, atmTower, heatInputHatches[4]);
        invokeNoArg(atmTower, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(atmTower, "isStructureFormed")
                || !queryMultiblockAbilityList(atmTower, true, "PRESSURE_CONTAINER").isEmpty()) {
            throw new IllegalStateException("0-PressureHatch HeatDistillationTower failed formation check");
        }
        insertMultiblockInputFluid(atmTower, "wood_vinegar", 1000);

        Map<String, Integer> vacDistillChannels = new HashMap<>();
        vacDistillChannels.put(queryStructureChannelName("STRUCTURE_HEIGHT"), 4);
        vacDistillChannels.put(queryAbilityChannelKey(true, "PRESSURE_CONTAINER"), 1);

        vacTower = placeMetaTileEntity(world, newBlockPos(px - 10, baseY + 1, pz + 2), distillSample, north);
        creativeAutoBuildMultiblock(player, vacTower, vacDistillChannels);
        List<?> autoBuiltVacPressure = new ArrayList<>(
                queryMultiblockAbilityList(vacTower, true, "PRESSURE_CONTAINER"));
        Object oldVacPos = null;
        Object oldVacFacing = null;
        if (!autoBuiltVacPressure.isEmpty()) {
            Object oldVacPHatch = invokeNoArg(autoBuiltVacPressure.get(0), "getMetaTileEntity");
            oldVacPos = invokeNoArg(oldVacPHatch, "getPos");
            oldVacFacing = invokeNoArg(oldVacPHatch, "getFrontFacing");
        }
        replaceAllInputHeatHatches(world, vacTower, heatInputHatches[4]);
        if (oldVacPos != null) {
            Object outward = resolveOutwardAirFacing(world, oldVacPos, oldVacFacing);
            vacTowerPressureHatch = placeMetaTileEntity(world, oldVacPos, pressureHatches[1], outward);
        } else {
            vacTowerPressureHatch = installDistillationPressureHatch(world, vacTower, pressureHatches[1],
                    px - 10, baseY + 1, pz + 2);
        }
        invokeNoArg(vacTower, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(vacTower, "isStructureFormed")
                || queryMultiblockAbilityList(vacTower, true, "PRESSURE_CONTAINER").size() != 1) {
            throw new IllegalStateException("1-PressureHatch HeatDistillationTower failed formation check");
        }
        seedPressurePa(queryMtePressureContainer(vacTowerPressureHatch), 20_000.0D);
        insertMultiblockInputFluid(vacTower, "wood_vinegar", 1000);

        buildRig4Valves(world, player, px, baseY, pz, gasTanks, pressureHatches, north, south, east, west);

        LOGGER.info("GTQT_PHASE2B_RIG_BUILT origin=" + px + "," + baseY + "," + pz
                + " rad2A3Formed=" + invokeNoArg(rad2A3, "isStructureFormed")
                + " axialFormed=" + invokeNoArg(axialComp, "isStructureFormed")
                + " rad2A4Formed=" + invokeNoArg(rad2A4, "isStructureFormed")
                + " atmTowerFormed=" + invokeNoArg(atmTower, "isStructureFormed")
                + " vacTowerFormed=" + invokeNoArg(vacTower, "isStructureFormed"));
    }

    private void upgradeAxialPressureAndHeatOut(Object world, Object player, Object controller,
                                                Object luvPressureHatchSample, Object tsGasTankSample,
                                                Object evEnergyInSample, Object evHeatOutSample,
                                                Object evHeatInSample, Object radiatorSample, Object copper,
                                                int px, int baseY) throws Exception {
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object east = enumFacingCls.getField("EAST").get(null);
        Object west = enumFacingCls.getField("WEST").get(null);

        List<?> pContainers = new ArrayList<>(queryMultiblockAbilityList(controller, true, "PRESSURE_CONTAINER"));
        if (pContainers.isEmpty()) {
            throw new IllegalStateException("SubsonicAxialCompressor missing PRESSURE_CONTAINER");
        }
        Object oldPHatch = invokeNoArg(pContainers.get(0), "getMetaTileEntity");
        Object pPos = invokeNoArg(oldPHatch, "getPos");
        Object pFacing = resolveOutwardAirFacing(world, pPos, invokeNoArg(oldPHatch, "getFrontFacing"));

        replaceAllInputEnergyHatches(world, controller, evEnergyInSample);

        axialPressureHatch = placeMetaTileEntity(world, pPos, luvPressureHatchSample, pFacing);
        Object tankPos = pPos.getClass().getMethod("func_177972_a", enumFacingCls).invoke(pPos, pFacing);
        Object oppFacing = invokeNoArg(pFacing, "func_176734_d", "getOpposite");
        Object tankFront = oppFacing.equals(east) ? west : east;
        axialSinkTank = placeMetaTileEntity(world, tankPos, tsGasTankSample, tankFront);
        setOutputFacing(axialSinkTank, oppFacing);

        Object controllerPos = invokeNoArg(controller, "getPos");
        int axX = (Integer) invokeNoArg(controllerPos, "func_177958_n", "getX");
        int axZ = (Integer) invokeNoArg(controllerPos, "func_177952_p", "getZ");
        Object targetCasingState = invokeNoArg(controller, "getCasingBlock");
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Object chosenCasingPos = null;
        int chosenZ = axZ;
        for (int dz = -4; dz <= 4; dz++) {
            if (dz == 0) {
                continue;
            }
            int z = axZ + dz;
            Object candidate = newBlockPos(axX - 1, baseY, z);
            Object state = world.getClass().getMethod("func_180495_p", blockPosCls).invoke(world, candidate);
            if (targetCasingState.equals(state)) {
                chosenCasingPos = candidate;
                chosenZ = z;
                break;
            }
        }
        if (chosenCasingPos == null) {
            throw new IllegalStateException("Failed to locate exterior Titanium Stable Casing on SubsonicAxialCompressor");
        }
        axialHeatOutHatch = placeMetaTileEntity(world, chosenCasingPos, evHeatOutSample, west);
        invokeNoArg(controller, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(controller, "isStructureFormed")
                || queryMultiblockAbilityList(controller, false, "OUTPUT_HEAT").size() != 1) {
            throw new IllegalStateException("SubsonicAxialCompressor failed to form with 1 EV OUTPUT_HEAT hatch");
        }
        insertMultiblockInputFluid(controller, "lubricant", 8000);

        Map<String, Integer> radLargeChannels = new HashMap<>();
        radLargeChannels.put(queryStructureChannelName("STRUCTURE_WIDTH"), 9);
        radLargeChannels.put(queryStructureChannelName("STRUCTURE_HEIGHT"), 12);
        rad2A4 = placeMetaTileEntity(world, newBlockPos(px + 10, baseY, chosenZ), radiatorSample, east);
        creativeAutoBuildMultiblock(player, rad2A4, radLargeChannels);
        Object rad2A4InHatch = replaceFirstInputHeatHatch(world, rad2A4, evHeatInSample, east);
        invokeNoArg(rad2A4, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(rad2A4, "isStructureFormed")) {
            throw new IllegalStateException("Large HeatRadiator for SubsonicAxialCompressor failed to form");
        }

        Object radInPos = invokeNoArg(rad2A4InHatch, "getPos");
        int rx = (Integer) invokeNoArg(radInPos, "func_177958_n", "getX");
        int ry = (Integer) invokeNoArg(radInPos, "func_177956_o", "getY");
        int rz = (Integer) invokeNoArg(radInPos, "func_177952_p", "getZ");
        connectHeatConductorPath(world, axX - 2, baseY, chosenZ, east, rx + 1, ry, rz, west, copper, 9);
    }

    private void buildControllerSwapRig(Object world, Object player, Object turboSample,
                                        Object luvPressureHatchSample, Object tsGasTankSample,
                                        Object evEnergyInSample, Object evHeatOutSample,
                                        Map<String, Integer> zeroHeatOutChannels,
                                        int cx, int baseY, int cz) throws Exception {
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object north = enumFacingCls.getField("NORTH").get(null);
        Object east = enumFacingCls.getField("EAST").get(null);
        Object west = enumFacingCls.getField("WEST").get(null);

        swapControllerPos = newBlockPos(cx, baseY + 1, cz);
        swapController = placeMetaTileEntity(world, swapControllerPos, turboSample, north);
        creativeAutoBuildMultiblock(player, swapController, zeroHeatOutChannels);
        if (!(Boolean) invokeNoArg(swapController, "isStructureFormed")) {
            throw new IllegalStateException("LowPowerTurbomolecularPump failed initial form");
        }
        List<?> pContainers = new ArrayList<>(queryMultiblockAbilityList(swapController, true, "PRESSURE_CONTAINER"));
        if (pContainers.isEmpty()) {
            throw new IllegalStateException("LowPowerTurbomolecularPump missing PRESSURE_CONTAINER");
        }
        Object oldPHatch = invokeNoArg(pContainers.get(0), "getMetaTileEntity");
        Object pPos = invokeNoArg(oldPHatch, "getPos");
        Object pFacing = resolveOutwardAirFacing(world, pPos, invokeNoArg(oldPHatch, "getFrontFacing"));
        replaceAllInputEnergyHatches(world, swapController, evEnergyInSample);
        swapPressureHatch = placeMetaTileEntity(world, pPos, luvPressureHatchSample, pFacing);
        Object tankPos = pPos.getClass().getMethod("func_177972_a", enumFacingCls).invoke(pPos, pFacing);
        Object oppFacing = invokeNoArg(pFacing, "func_176734_d", "getOpposite");
        Object tankFront = oppFacing.equals(east) ? west : east;
        Object sinkTank = placeMetaTileEntity(world, tankPos, tsGasTankSample, tankFront);
        setOutputFacing(sinkTank, oppFacing);

        Object targetCasingState = invokeNoArg(swapController, "getCasingBlock");
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Object chosenPos = null;
        for (int dz = -4; dz <= 4; dz++) {
            if (dz == 0) {
                continue;
            }
            Object candidate = newBlockPos(cx + 1, baseY, cz + dz);
            Object state = world.getClass().getMethod("func_180495_p", blockPosCls).invoke(world, candidate);
            if (targetCasingState.equals(state)) {
                chosenPos = candidate;
                break;
            }
        }
        if (chosenPos == null) {
            throw new IllegalStateException("Failed to locate exterior casing on LowPowerTurbomolecularPump");
        }
        swapEvHeatOutHatch = placeMetaTileEntity(world, chosenPos, evHeatOutSample, east);
        invokeNoArg(swapController, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(swapController, "isStructureFormed")
                || queryMultiblockAbilityList(swapController, false, "OUTPUT_HEAT").size() != 1) {
            throw new IllegalStateException("LowPowerTurbomolecularPump failed to form with EV OUTPUT_HEAT");
        }
        insertMultiblockInputFluid(swapController, "lubricant", 8000);
    }

    private void buildRig4Valves(Object world, Object player, int px, int baseY, int pz,
                                 Object[] gasTanks, Object[] pressureHatches,
                                 Object north, Object south, Object east, Object west) throws Exception {
        prvUpstreamTank = placeMetaTileEntity(world, newBlockPos(px - 15, baseY, pz + 12), gasTanks[2], north);
        setOutputFacing(prvUpstreamTank, east);
        prvPipePosA = newBlockPos(px - 14, baseY, pz + 12);
        prvPipePosB = newBlockPos(px - 13, baseY, pz + 12);
        placePressurePipe(world, prvPipePosA, 7, west, east);
        placePressurePipe(world, prvPipePosB, 7, west, east);
        prvDownstreamHatch = placeMetaTileEntity(world, newBlockPos(px - 12, baseY, pz + 12), pressureHatches[1], west);

        stage1Tank = placeMetaTileEntity(world, newBlockPos(px - 14, baseY, pz + 15), gasTanks[5], north);
        setOutputFacing(stage1Tank, east);
        seedPressurePa(queryMtePressureContainer(stage1Tank), 1.0D);
        flashChamber = placeMetaTileEntity(world, newBlockPos(px - 13, baseY, pz + 15), pressureHatches[3], north);
        seedPressurePa(queryMtePressureContainer(flashChamber), ATM_PA);
        stage2Tank = placeMetaTileEntity(world, newBlockPos(px - 12, baseY, pz + 15), gasTanks[5], north);
        setOutputFacing(stage2Tank, west);
        seedPressurePa(queryMtePressureContainer(stage2Tank), 1.0D);

        isoValve1 = attachValveCover(world, player, invokeNoArg(stage1Tank, "getPos"), east,
                "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");
        isoValve2 = attachValveCover(world, player, invokeNoArg(stage2Tank, "getPos"), west,
                "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");
        if (isCoverWorkingEnabled(isoValve1) || isCoverWorkingEnabled(isoValve2)) {
            throw new IllegalStateException("Isolation valve must default to workingEnabled=false on placement");
        }

        sharedTankB = placeMetaTileEntity(world, newBlockPos(px - 14, baseY, pz + 18), gasTanks[5], north);
        setOutputFacing(sharedTankB, east);
        seedPressurePa(queryMtePressureContainer(sharedTankB), 1.0D);
        sharedChamber = placeMetaTileEntity(world, newBlockPos(px - 13, baseY, pz + 18), pressureHatches[3], north);
        seedPressurePa(queryMtePressureContainer(sharedChamber), ATM_PA);
        sharedTankC = placeMetaTileEntity(world, newBlockPos(px - 12, baseY, pz + 18), gasTanks[5], north);
        setOutputFacing(sharedTankC, west);
        seedPressurePa(queryMtePressureContainer(sharedTankC), 1.0D);
        sharedValveB = attachValveCover(world, player, invokeNoArg(sharedTankB, "getPos"), east,
                "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");
        sharedValveC = attachValveCover(world, player, invokeNoArg(sharedTankC, "getPos"), west,
                "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");

        checkHost = placeMetaTileEntity(world, newBlockPos(px - 14, baseY, pz + 21), gasTanks[1], north);
        setOutputFacing(checkHost, east);
        seedPressurePa(queryMtePressureContainer(checkHost), ATM_PA);
        checkDownstream = placeMetaTileEntity(world, newBlockPos(px - 13, baseY, pz + 21), gasTanks[1], north);
        setOutputFacing(checkDownstream, west);
        seedPressurePa(queryMtePressureContainer(checkDownstream), 500_000.0D);
        attachValveCover(world, player, invokeNoArg(checkHost, "getPos"), east,
                "COVER_PRESSURE_CHECK_VALVE", "pressure.check");

        reliefHost = placeMetaTileEntity(world, newBlockPos(px - 14, baseY, pz + 24), gasTanks[1], north);
        setOutputFacing(reliefHost, east);
        seedPressurePa(queryMtePressureContainer(reliefHost), 500_000.0D);
        reliefRecoveryTank = placeMetaTileEntity(world, newBlockPos(px - 13, baseY, pz + 24), gasTanks[1], south);
        setOutputFacing(reliefRecoveryTank, west);
        seedPressurePa(queryMtePressureContainer(reliefRecoveryTank), ATM_PA);
        Object reliefCover = attachValveCover(world, player, invokeNoArg(reliefHost, "getPos"), east,
                "COVER_PRESSURE_RELIEF_VALVE", "pressure.relief");
        if (queryAllowAtmosphereVent(reliefCover)) {
            throw new IllegalStateException("Relief valve must default allowAtmosphereVent to false");
        }
        configureValveSetpointPa(reliefCover, 300_000.0D);
        nReliefBefore = queryParticles(queryMtePressureContainer(reliefHost))
                + queryParticles(queryMtePressureContainer(reliefRecoveryTank));

        asymTargetB = placeMetaTileEntity(world, newBlockPos(px - 14, baseY, pz + 27), pressureHatches[1], north);
        seedPressurePa(queryMtePressureContainer(asymTargetB), 102_000.0D);
        asymSourceA = placeMetaTileEntity(world, newBlockPos(px - 13, baseY, pz + 27), pressureHatches[1], north);
        seedPressurePa(queryMtePressureContainer(asymSourceA), 300_000.0D);
        asymTargetC = placeMetaTileEntity(world, newBlockPos(px - 12, baseY, pz + 27), pressureHatches[1], north);
        seedPressurePa(queryMtePressureContainer(asymTargetC), 250_000.0D);
        Object asymPrv = attachValveCover(world, player, invokeNoArg(asymSourceA, "getPos"), west,
                "COVER_PRESSURE_REGULATOR", "pressure.regulator");
        configureValveSetpointPa(asymPrv, 110_000.0D);
        Object asymRelief = attachValveCover(world, player, invokeNoArg(asymSourceA, "getPos"), east,
                "COVER_PRESSURE_RELIEF_VALVE", "pressure.relief");
        configureValveSetpointPa(asymRelief, 280_000.0D);
        setAllowAtmosphereVent(asymRelief, true);
        if (!queryAllowAtmosphereVent(asymRelief)) {
            throw new IllegalStateException("Failed to enable allowAtmosphereVent on asymmetric Relief valve");
        }

        chain1A = placeMetaTileEntity(world, newBlockPos(px - 14, baseY, pz + 30), gasTanks[1], north);
        setOutputFacing(chain1A, east);
        seedPressurePa(queryMtePressureContainer(chain1A), 900_000.0D);
        chain1B = placeMetaTileEntity(world, newBlockPos(px - 13, baseY, pz + 30), gasTanks[1], north);
        setOutputFacing(chain1B, east);
        seedPressurePa(queryMtePressureContainer(chain1B), 110_000.0D);
        chain1C = placeMetaTileEntity(world, newBlockPos(px - 12, baseY, pz + 30), gasTanks[1], north);
        setOutputFacing(chain1C, south);
        seedPressurePa(queryMtePressureContainer(chain1C), 100_000.0D);
        chain1ValveAB = attachValveCover(world, player, invokeNoArg(chain1A, "getPos"), east,
                "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");
        chain1ValveBC = attachValveCover(world, player, invokeNoArg(chain1B, "getPos"), east,
                "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");
        configureValveMaxFlow(chain1ValveAB, 10_000_000.0D);
        configureValveMaxFlow(chain1ValveBC, 10_000_000.0D);

        chain2A = placeMetaTileEntity(world, newBlockPos(px - 14, baseY, pz + 33), gasTanks[1], north);
        setOutputFacing(chain2A, east);
        seedPressurePa(queryMtePressureContainer(chain2A), 900_000.0D);
        chain2B = placeMetaTileEntity(world, newBlockPos(px - 13, baseY, pz + 33), gasTanks[1], north);
        setOutputFacing(chain2B, east);
        seedPressurePa(queryMtePressureContainer(chain2B), 110_000.0D);
        chain2C = placeMetaTileEntity(world, newBlockPos(px - 12, baseY, pz + 33), gasTanks[1], north);
        setOutputFacing(chain2C, south);
        seedPressurePa(queryMtePressureContainer(chain2C), 100_000.0D);
        chain2ValveBC = attachValveCover(world, player, invokeNoArg(chain2B, "getPos"), east,
                "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");
        chain2ValveAB = attachValveCover(world, player, invokeNoArg(chain2A, "getPos"), east,
                "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");
        configureValveMaxFlow(chain2ValveAB, 10_000_000.0D);
        configureValveMaxFlow(chain2ValveBC, 10_000_000.0D);

        breakPipePosA = newBlockPos(px - 14, baseY, pz + 36);
        breakPipePosB = newBlockPos(px - 13, baseY, pz + 36);
        placePressurePipe(world, breakPipePosA, 7, null, east);
        placePressurePipe(world, breakPipePosB, 7, west, null);
    }

    private void stepServerAssertions(Object world, Object player) throws Exception {
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object north = enumFacingCls.getField("NORTH").get(null);
        Object east = enumFacingCls.getField("EAST").get(null);
        Object west = enumFacingCls.getField("WEST").get(null);
        Object south = enumFacingCls.getField("SOUTH").get(null);

        if (serverTicksAfterRig == 16) {
            int swapTempK = queryTemperature(swapEvHeatOutHatch);
            long swapStoredHu = queryHeatStored(swapEvHeatOutHatch);
            long usableAt473 = queryUsableHeat(swapEvHeatOutHatch, 473);
            if (swapStoredHu != swapStored373HuAt15 || swapTempK > 373 || usableAt473 != 0L) {
                throw new IllegalStateException("Controller swap 1937->1935 promoted 373K stock: stored="
                        + swapStoredHu + " expected=" + swapStored373HuAt15 + " tempK=" + swapTempK
                        + " usableAt473=" + usableAt473);
            }
            swapController.getClass().getMethod("setWorkingEnabled", boolean.class).invoke(swapController, true);
        } else if (serverTicksAfterRig >= 17 && serverTicksAfterRig <= 30) {
            int swapTempK = queryTemperature(swapEvHeatOutHatch);
            long swapStoredHu = queryHeatStored(swapEvHeatOutHatch);
            long maxAllowedStoredHu = swapStored373HuAt15 + (serverTicksAfterRig - 16L) * 480L;
            double swapCooling = (Double) invokeNoArg(swapController, "getCoolingFactor01");
            if (swapTempK > 473 || swapStoredHu > maxAllowedStoredHu || swapCooling > 1.0E-9D) {
                throw new IllegalStateException("Controller swap 1937->1935 violated Second-Law/conservation at tick "
                        + serverTicksAfterRig + ": tempK=" + swapTempK + " stored=" + swapStoredHu
                        + " maxAllowed=" + maxAllowedStoredHu + " cooling=" + swapCooling);
            }
        }

        if (serverTicksAfterRig <= 120) {
            int outTemp = queryTemperature(axialHeatOutHatch);
            if (outTemp > maxObservedAxialOutTempK) {
                maxObservedAxialOutTempK = outTemp;
            }
            if (outTemp > 473) {
                throw new IllegalStateException("SubsonicAxialCompressor OUTPUT_HEAT exceeded 473 K Second-Law cap: "
                        + outTemp + " K at tick " + serverTicksAfterRig);
            }
        }

        if (bareReachedTick < 0 && queryPressure(queryMtePressureContainer(bareMvHatch)) >= MV_TARGET_PA - 1.0D) {
            bareReachedTick = serverTicksAfterRig;
        }
        if (deadEndReachedTick < 0 && queryPressure(queryMtePressureContainer(deadEndMvHatch)) >= MV_TARGET_PA - 1.0D) {
            deadEndReachedTick = serverTicksAfterRig;
        }
        if (intercooledReachedTick < 0
                && queryPressure(queryMtePressureContainer(intercooledMvHatch)) >= MV_TARGET_PA - 1.0D) {
            intercooledReachedTick = serverTicksAfterRig;
        }

        if (serverTicksAfterRig == 2) {
            Object pipeA = getTileEntity(world, prvPipePosA);
            Object pipeB = getTileEntity(world, prvPipePosB);
            pipeA.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeA, west, true, false);
            pipeA.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeA, east, true, false);
            pipeB.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeB, west, true, false);
            pipeB.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeB, east, true, false);
            Object mergedA = invokeNoArg(pipeA, "getPipeNet");
            Object mergedB = invokeNoArg(pipeB, "getPipeNet");
            if (mergedA == null || mergedA != mergedB) {
                throw new IllegalStateException("Expected connected pressure pipes to share 1 PipeNet pre-valve");
            }
            Class<?> tickablePipeCls = Class.forName(
                    "meowmel.gtqtcore.common.pipelike.pressure.tile.TileEntityPressurePipeTickable");
            if (tickablePipeCls.isInstance(pipeA) || (Boolean) invokeNoArg(pipeA, "supportsTicking")) {
                throw new IllegalStateException("Expected newly placed pressure pipe to start non-tickable");
            }
            prvCover = attachValveCover(world, player, prvPipePosA, east,
                    "COVER_PRESSURE_REGULATOR", "pressure.regulator");
            configureValveSetpointPa(prvCover, 2_000_000.0D);
            pipeA = getTileEntity(world, prvPipePosA);
            pipeB = getTileEntity(world, prvPipePosB);
            if (!tickablePipeCls.isInstance(pipeA) || !(Boolean) invokeNoArg(pipeA, "supportsTicking")) {
                throw new IllegalStateException("Expected CoverPressureValve attachment to upgrade pipeA to tickable");
            }
            Object splitA = invokeNoArg(pipeA, "getPipeNet");
            Object splitB = invokeNoArg(pipeB, "getPipeNet");
            boolean armA = (Boolean) pipeA.getClass().getMethod("isConnected", enumFacingCls).invoke(pipeA, east);
            boolean armB = (Boolean) pipeB.getClass().getMethod("isConnected", enumFacingCls).invoke(pipeB, west);
            if (splitA == null || splitB == null || splitA == splitB || !armA || !armB) {
                throw new IllegalStateException("PRV attachment failed permanent split or disconnected visual arm: "
                        + "sameNet=" + (splitA == splitB) + " armA=" + armA + " armB=" + armB);
            }
            prvSplitVerified = true;
            seedPressurePa(queryMtePressureContainer(prvUpstreamTank), 5_000_000.0D);
            seedPressurePa(splitA, 5_000_000.0D);
            seedPressurePa(splitB, ATM_PA);
            seedPressurePa(queryMtePressureContainer(prvDownstreamHatch), ATM_PA);

            Object bPipeA = getTileEntity(world, breakPipePosA);
            Object bPipeB = getTileEntity(world, breakPipePosB);
            bPipeA.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(bPipeA, east, true, false);
            bPipeB.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(bPipeB, west, true, false);
            if (invokeNoArg(bPipeA, "getPipeNet") == null
                    || invokeNoArg(bPipeA, "getPipeNet") != invokeNoArg(bPipeB, "getPipeNet")) {
                throw new IllegalStateException("Expected break-test pipes to share 1 PipeNet pre-valve");
            }
            if (tickablePipeCls.isInstance(bPipeA) || (Boolean) invokeNoArg(bPipeA, "supportsTicking")) {
                throw new IllegalStateException("Expected break-test pipeA to start non-tickable");
            }
            Object breakIso = attachValveCover(world, player, breakPipePosA, east,
                    "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");
            if (isCoverWorkingEnabled(breakIso)) {
                throw new IllegalStateException("Break-test Isolation valve must default to closed");
            }
            bPipeA = getTileEntity(world, breakPipePosA);
            bPipeB = getTileEntity(world, breakPipePosB);
            if (!tickablePipeCls.isInstance(bPipeA) || !(Boolean) invokeNoArg(bPipeA, "supportsTicking")) {
                throw new IllegalStateException("Expected break-test pipeA to upgrade to TileEntityPressurePipeTickable");
            }
            pipeTickableUpgradeVerified = true;
            seedPressurePa(invokeNoArg(bPipeA, "getPipeNet"), 5_000_000.0D);
            seedPressurePa(invokeNoArg(bPipeB, "getPipeNet"), 1_000_000.0D);
        }

        if (serverTicksAfterRig == 5) {
            setCoverWorkingEnabled(chain1ValveAB, true);
            setCoverWorkingEnabled(chain1ValveBC, true);
            setCoverWorkingEnabled(chain2ValveBC, true);
            setCoverWorkingEnabled(chain2ValveAB, true);
        }

        if (serverTicksAfterRig == 6) {
            double p1A = queryPressure(queryMtePressureContainer(chain1A));
            double p1B = queryPressure(queryMtePressureContainer(chain1B));
            double p1C = queryPressure(queryMtePressureContainer(chain1C));
            double p2A = queryPressure(queryMtePressureContainer(chain2A));
            double p2B = queryPressure(queryMtePressureContainer(chain2B));
            double p2C = queryPressure(queryMtePressureContainer(chain2C));
            if (Math.abs(p1A - p2A) > 1.0E-3D || Math.abs(p1B - p2B) > 1.0E-3D || Math.abs(p1C - p2C) > 1.0E-3D
                    || Math.abs(p1C - 105_000.0D) > 2.0D) {
                throw new IllegalStateException("3-tank chain step-1 order/passthrough check failed: chain1=("
                        + p1A + "," + p1B + "," + p1C + ") chain2=(" + p2A + "," + p2B + "," + p2C + ")");
            }
            chainStep1CPa = p1C;
            chainStep1Verified = true;
        }

        if (serverTicksAfterRig == 10) {
            Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
            world.getClass().getMethod("func_175655_b", blockPosCls, boolean.class)
                    .invoke(world, breakPipePosA, false);
            Object survivingPipeB = getTileEntity(world, breakPipePosB);
            Object survivingNetB = invokeNoArg(survivingPipeB, "getPipeNet");
            double survivingPa = queryPressure(survivingNetB);
            if (Math.abs(survivingPa - 1_000_000.0D) > 2.0D) {
                throw new IllegalStateException("Breaking valve-bearing pipe pre-merged closed domains: expected 1MPa, got "
                        + survivingPa + " Pa");
            }
            breakSurvivingPa = survivingPa;
            placePressurePipe(world, breakPipePosA, 7, null, east);
        }

        if (serverTicksAfterRig == 12) {
            Object rejoinedPipeA = getTileEntity(world, breakPipePosA);
            Object rejoinedPipeB = getTileEntity(world, breakPipePosB);
            Object rejoinedNetA = invokeNoArg(rejoinedPipeA, "getPipeNet");
            Object rejoinedNetB = invokeNoArg(rejoinedPipeB, "getPipeNet");
            if (rejoinedNetA == null || rejoinedNetA != rejoinedNetB) {
                throw new IllegalStateException("Newly placed unvalved pipe failed to merge with surviving neighbor "
                        + "(stale blocked bit?): netA=" + rejoinedNetA + " netB=" + rejoinedNetB);
            }
            double rejoinedPa = queryPressure(rejoinedNetA);
            if (Math.abs(rejoinedPa - 550_662.5D) > 2.0D || !pipeTickableUpgradeVerified) {
                throw new IllegalStateException("Rejoined unvalved pipe pressure mismatch: expected 550662.5 Pa, got "
                        + rejoinedPa + " Pa (tickableUpgraded=" + pipeTickableUpgradeVerified + ")");
            }
            pipeBreakVerified = true;
            LOGGER.info("GTQT_PHASE2B_RIG4_PIPE_BREAK_OK survivingPa="
                    + String.format(Locale.ROOT, "%.1f", breakSurvivingPa)
                    + " rejoinedPa=" + String.format(Locale.ROOT, "%.1f", rejoinedPa)
                    + " tickableUpgraded=" + pipeTickableUpgradeVerified);
        }

        if (serverTicksAfterRig == 15) {
            swapStored373HuAt15 = queryHeatStored(swapEvHeatOutHatch);
            int preSwapTempK = queryTemperature(swapEvHeatOutHatch);
            long usableAbove373 = queryUsableHeat(swapEvHeatOutHatch, 374);
            if (swapStored373HuAt15 <= 0L || preSwapTempK > 373 || usableAbove373 != 0L) {
                throw new IllegalStateException("Expected 1937 to leave <=373K stock in EV OUTPUT_HEAT, got stored="
                        + swapStored373HuAt15 + " tempK=" + preSwapTempK + " usable374=" + usableAbove373);
            }
            Object axialSample = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities")
                    .getField("SUBSONIC_AXIAL_COMPRESSOR").get(null);
            swapController = placeMetaTileEntity(world, swapControllerPos, axialSample, north);
            invokeNoArg(swapController, "checkStructurePattern");
            if (!(Boolean) invokeNoArg(swapController, "isStructureFormed")) {
                throw new IllegalStateException("Swapped 1935 SubsonicAxialCompressor failed to form");
            }
            swapController.getClass().getMethod("setWorkingEnabled", boolean.class).invoke(swapController, false);
            topUpMultiblockEnergy(swapController);
            swapPressureAt15 = queryPressure(queryMtePressureContainer(swapPressureHatch));
        }

        if (serverTicksAfterRig == 25) {
            Object atmWorkable = invokeNoArg(atmTower, "getRecipeMapWorkable");
            boolean atmActive = (Boolean) invokeNoArg(atmWorkable, "isActive");
            int atmProgress = (Integer) invokeNoArg(atmWorkable, "getProgress");
            if (atmActive || atmProgress != 0) {
                throw new IllegalStateException("0-PressureHatch HeatDistillationTower must pause on WoodVinegar at 540K: "
                        + "active=" + atmActive + " progress=" + atmProgress);
            }
            atmPausedAt540Verified = true;

            Object vacWorkable = invokeNoArg(vacTower, "getRecipeMapWorkable");
            boolean vacActive = (Boolean) invokeNoArg(vacWorkable, "isActive");
            int vacMaxProgress = (Integer) invokeNoArg(vacWorkable, "getMaxProgress");
            int vacHeat = (Integer) invokeNoArg(vacWorkable, "getRecipeHeat");
            int vacProgress = (Integer) invokeNoArg(vacWorkable, "getProgress");
            double vacPa = queryPressure(queryMtePressureContainer(vacTowerPressureHatch));
            if (!vacActive || vacMaxProgress != 800 || vacHeat != 25 || vacProgress <= 0
                    || Math.abs(vacPa - 20_000.0D) > 2.0D) {
                throw new IllegalStateException("Vacuum HeatDistillationTower failed 540K/20kPa start check: active="
                        + vacActive + " maxProgress=" + vacMaxProgress + " heat=" + vacHeat
                        + " progress=" + vacProgress + " pressurePa=" + vacPa);
            }
            vacStartedAt540Verified = true;

            double aPa = queryPressure(queryMtePressureContainer(asymSourceA));
            double bPa = queryPressure(queryMtePressureContainer(asymTargetB));
            double cPa = queryPressure(queryMtePressureContainer(asymTargetC));
            double asymTotalN = queryParticles(queryMtePressureContainer(asymSourceA))
                    + queryParticles(queryMtePressureContainer(asymTargetB))
                    + queryParticles(queryMtePressureContainer(asymTargetC));
            if (Math.abs(asymTotalN - 652_000.0D) > 1.0E-2D
                    || Math.abs(aPa - 277_200.0D) > 5.0D
                    || Math.abs(bPa - 110_000.0D) > 5.0D
                    || Math.abs(cPa - 264_800.0D) > 5.0D) {
                throw new IllegalStateException("Asymmetric PRV+RELIEF shared-source check failed: aPa="
                        + aPa + " bPa=" + bPa + " cPa=" + cPa + " totalN=" + asymTotalN);
            }
            asymSharedVerified = true;
            LOGGER.info("GTQT_PHASE2B_RIG4_ASYM_SHARED_OK aPa=" + String.format(Locale.ROOT, "%.1f", aPa)
                    + " bPa=" + String.format(Locale.ROOT, "%.1f", bPa)
                    + " cPa=" + String.format(Locale.ROOT, "%.1f", cPa)
                    + " ventLossPaL=0.0");

            double s1A = queryPressure(queryMtePressureContainer(chain1A));
            double s1B = queryPressure(queryMtePressureContainer(chain1B));
            double s1C = queryPressure(queryMtePressureContainer(chain1C));
            double s2A = queryPressure(queryMtePressureContainer(chain2A));
            double s2B = queryPressure(queryMtePressureContainer(chain2B));
            double s2C = queryPressure(queryMtePressureContainer(chain2C));
            double maxOrderDiff = Math.max(Math.abs(s1A - s2A), Math.max(Math.abs(s1B - s2B), Math.abs(s1C - s2C)));
            if (!chainStep1Verified || maxOrderDiff > 1.0E-3D) {
                throw new IllegalStateException("3-tank chain steady-state order mismatch: diff=" + maxOrderDiff);
            }
            chainOrderVerified = true;
            LOGGER.info("GTQT_PHASE2B_RIG4_CHAIN_ORDER_OK step1CPa="
                    + String.format(Locale.ROOT, "%.1f", chainStep1CPa)
                    + " steadyCPa=" + String.format(Locale.ROOT, "%.1f", s1C)
                    + " maxOrderDiffPa=" + String.format(Locale.ROOT, "%.6f", maxOrderDiff));
        }

        if (serverTicksAfterRig == 30) {
            int postSwapTempK = queryTemperature(swapEvHeatOutHatch);
            long postSwapUsable474 = queryUsableHeat(swapEvHeatOutHatch, 474);
            double postSwapCooling = (Double) invokeNoArg(swapController, "getCoolingFactor01");
            double postSwapPa = queryPressure(queryMtePressureContainer(swapPressureHatch));
            if (postSwapTempK > 473 || postSwapUsable474 != 0L || postSwapCooling > 1.0E-9D
                    || postSwapPa <= swapPressureAt15) {
                throw new IllegalStateException("Controller swap 1937->1935 post-run check failed: tempK="
                        + postSwapTempK + " usable474=" + postSwapUsable474 + " cooling=" + postSwapCooling
                        + " pBefore=" + swapPressureAt15 + " pAfter=" + postSwapPa);
            }
            swapNoPromoteVerified = true;
            LOGGER.info("GTQT_PHASE2B_RIG2A_SWAP_NO_PROMOTE_OK stored373Hu=" + swapStored373HuAt15
                    + " postSwapTempK=" + postSwapTempK + " usableAbove473Hu=" + postSwapUsable474
                    + " uncooledCredit=" + String.format(Locale.ROOT, "%.1f", postSwapCooling));

            double chamberClosedPa = queryPressure(queryMtePressureContainer(flashChamber));
            double s1ClosedPa = queryPressure(queryMtePressureContainer(stage1Tank));
            double s2ClosedPa = queryPressure(queryMtePressureContainer(stage2Tank));
            if (Math.abs(chamberClosedPa - ATM_PA) > 1.0E-3D || Math.abs(s1ClosedPa - 1.0D) > 1.0E-3D
                    || Math.abs(s2ClosedPa - 1.0D) > 1.0E-3D) {
                throw new IllegalStateException("Closed IsolationValve leaked across 30 ticks (GasTank 20t bypass?): "
                        + "chamber=" + chamberClosedPa + " stage1=" + s1ClosedPa + " stage2=" + s2ClosedPa);
            }
            nBeforeStage1 = queryParticles(queryMtePressureContainer(stage1Tank))
                    + queryParticles(queryMtePressureContainer(flashChamber));
            setCoverWorkingEnabled(isoValve1, true);

            nSharedBefore = queryParticles(queryMtePressureContainer(sharedChamber))
                    + queryParticles(queryMtePressureContainer(sharedTankB))
                    + queryParticles(queryMtePressureContainer(sharedTankC));
            setCoverWorkingEnabled(sharedValveB, true);
            setCoverWorkingEnabled(sharedValveC, true);

            double checkHostPa = queryPressure(queryMtePressureContainer(checkHost));
            double checkDownPa = queryPressure(queryMtePressureContainer(checkDownstream));
            if (Math.abs(checkHostPa - ATM_PA) > 1.0E-2D || Math.abs(checkDownPa - 500_000.0D) > 1.0E-2D) {
                throw new IllegalStateException("Check valve failed to block reverse pressure: host="
                        + checkHostPa + " downstream=" + checkDownPa);
            }
            checkReverseBlockedVerified = true;
            seedPressurePa(queryMtePressureContainer(checkHost), 900_000.0D);
            nCheckForwardBefore = queryParticles(queryMtePressureContainer(checkHost))
                    + queryParticles(queryMtePressureContainer(checkDownstream));

            double nReliefAfter = queryParticles(queryMtePressureContainer(reliefHost))
                    + queryParticles(queryMtePressureContainer(reliefRecoveryTank));
            double reliefHostPa = queryPressure(queryMtePressureContainer(reliefHost));
            double reliefRecPa = queryPressure(queryMtePressureContainer(reliefRecoveryTank));
            if (Math.abs(nReliefAfter - nReliefBefore) > 1.0D || reliefHostPa > 310_000.0D || reliefRecPa < 250_000.0D) {
                throw new IllegalStateException("Relief valve buffer-first recovery failed: deltaN="
                        + (nReliefAfter - nReliefBefore) + " hostPa=" + reliefHostPa + " recPa=" + reliefRecPa);
            }
            reliefBufferRecoveryVerified = true;
            seedPressurePa(queryMtePressureContainer(reliefHost), 600_000.0D);
            seedPressurePa(queryMtePressureContainer(reliefRecoveryTank), 600_000.0D);
            nReliefSaturatedBefore = queryParticles(queryMtePressureContainer(reliefHost))
                    + queryParticles(queryMtePressureContainer(reliefRecoveryTank));
        }

        if (serverTicksAfterRig == 32) {
            Object pipeA = getTileEntity(world, prvPipePosA);
            Object pipeB = getTileEntity(world, prvPipePosB);
            Object netA = invokeNoArg(pipeA, "getPipeNet");
            Object netB = invokeNoArg(pipeB, "getPipeNet");
            double upPa = queryPressure(netA);
            double downPa = queryPressure(queryMtePressureContainer(prvDownstreamHatch));
            if (netA == netB || upPa < 4_500_000.0D || downPa < 1_940_000.0D || downPa > 2_000_010.0D) {
                throw new IllegalStateException("PRV regulation check failed: sameNet=" + (netA == netB)
                        + " upPa=" + upPa + " downPa=" + downPa);
            }
            prvRegulatedDownPa = downPa;
            prvRegulatedVerified = true;
            seedPressurePa(queryMtePressureContainer(prvUpstreamTank), 1_500_000.0D);
            seedPressurePa(netA, 1_500_000.0D);
            seedPressurePa(netB, 3_000_000.0D);
            seedPressurePa(queryMtePressureContainer(prvDownstreamHatch), 3_000_000.0D);
        }

        if (serverTicksAfterRig == 41) {
            atmTargetTempK = 620;
            pinMultiblockHeatTemperature(atmTower, atmTargetTempK);
        }

        if (serverTicksAfterRig == 46) {
            double nAfterStage1 = queryParticles(queryMtePressureContainer(stage1Tank))
                    + queryParticles(queryMtePressureContainer(flashChamber));
            stage1EqPa = queryPressure(queryMtePressureContainer(flashChamber));
            double s1TankPa = queryPressure(queryMtePressureContainer(stage1Tank));
            if (Math.abs(nAfterStage1 - nBeforeStage1) > 1.0E-2D
                    || Math.abs(stage1EqPa - 1662.04918D) > 1.0D
                    || Math.abs(s1TankPa - 1662.04918D) > 1.0D) {
                throw new IllegalStateException("Stage 1 flash-pumpdown conservation/equilibrium failed: nBefore="
                        + nBeforeStage1 + " nAfter=" + nAfterStage1 + " chamberPa=" + stage1EqPa
                        + " tank1Pa=" + s1TankPa);
            }
            setCoverWorkingEnabled(isoValve1, false);
            nBeforeStage2 = queryParticles(queryMtePressureContainer(stage2Tank))
                    + queryParticles(queryMtePressureContainer(flashChamber));
            setCoverWorkingEnabled(isoValve2, true);
        }

        if (serverTicksAfterRig == 47) {
            Object pipeA = getTileEntity(world, prvPipePosA);
            Object pipeB = getTileEntity(world, prvPipePosB);
            Object netA = invokeNoArg(pipeA, "getPipeNet");
            Object netB = invokeNoArg(pipeB, "getPipeNet");
            double upPa = queryPressure(netA);
            double downPa = queryPressure(queryMtePressureContainer(prvDownstreamHatch));
            if (netA == netB || Math.abs(upPa - 1_500_000.0D) > 2.0D || Math.abs(downPa - 3_000_000.0D) > 2.0D) {
                throw new IllegalStateException("PRV reverse-flow or re-merge detected: sameNet=" + (netA == netB)
                        + " upPa=" + upPa + " downPa=" + downPa);
            }
            prvNoBackflowVerified = true;
            LOGGER.info("GTQT_PHASE2B_RIG4_PRV_SPLIT_OK splitDistinct=true armConnected=true regulatedPa="
                    + String.format(Locale.ROOT, "%.1f", prvRegulatedDownPa) + " reverseFlow=0.0");
            seedPressurePa(queryMtePressureContainer(prvUpstreamTank), 5_000_000.0D);
            seedPressurePa(netA, 5_000_000.0D);
            seedPressurePa(netB, ATM_PA);
            seedPressurePa(queryMtePressureContainer(prvDownstreamHatch), ATM_PA);
        }

        if (serverTicksAfterRig == 49) {
            bareParticlesAt49 = queryDomainParticles(bareMvComp, bareMvHatch);
            deadEndParticlesAt49 = queryDomainParticles(deadEndMvComp, deadEndMvHatch);
            intercooledParticlesAt49 = queryDomainParticles(intercooledMvComp, intercooledMvHatch);
            axialParticlesAt49 = queryDomainParticles(axialPressureHatch, axialSinkTank);
        }

        if (serverTicksAfterRig == 50) {
            bareRateAt50 = queryDomainParticles(bareMvComp, bareMvHatch) - bareParticlesAt49;
            deadEndRateAt50 = queryDomainParticles(deadEndMvComp, deadEndMvHatch) - deadEndParticlesAt49;
            intercooledRateAt50 = queryDomainParticles(intercooledMvComp, intercooledMvHatch) - intercooledParticlesAt49;
            axialRateAt50 = queryDomainParticles(axialPressureHatch, axialSinkTank) - axialParticlesAt49;

            Object deadEndHeatCap = queryHeatCapability(deadEndMvComp, east);
            Object intercooledHeatCap = queryHeatCapability(intercooledMvComp, south);
            if (deadEndHeatCap == null || intercooledHeatCap == null) {
                throw new IllegalStateException("MV PressureCompressor missing sided CAPABILITY_HEAT_CONTAINER");
            }
            Class<?> heatableCls = Class.forName("gregtech.api.capability.IHeatable");
            deadEndResidualHuAt50 = (Long) heatableCls.getMethod("getHeatStored").invoke(deadEndHeatCap);
            intercooledResidualHuAt50 = (Long) heatableCls.getMethod("getHeatStored").invoke(intercooledHeatCap);
            rad2A3DissipatedAt50 = (Long) invokeNoArg(rad2A3, "getLastTickDissipatedHeat");
            rad2A4DissipatedAt50 = (Long) invokeNoArg(rad2A4, "getLastTickDissipatedHeat");

            if (Math.abs(bareRateAt50 - 360_000.0D) > 2.0D
                    || Math.abs(deadEndRateAt50 - 360_000.0D) > 2.0D
                    || Math.abs(intercooledRateAt50 - 400_000.0D) > 2.0D) {
                throw new IllegalStateException("MV compressor rates mismatch: bare=" + bareRateAt50
                        + " deadEnd=" + deadEndRateAt50 + " intercooled=" + intercooledRateAt50);
            }
            long intercooledEvacuatedHu = deadEndResidualHuAt50 - intercooledResidualHuAt50;
            if (deadEndResidualHuAt50 < 24L || intercooledEvacuatedHu != 24L
                    || rad2A3DissipatedAt50 < 22L || rad2A3DissipatedAt50 > 25L) {
                throw new IllegalStateException("MV waste-heat settlement mismatch: deadEndResidual="
                        + deadEndResidualHuAt50 + " intercooledResidual=" + intercooledResidualHuAt50
                        + " intercooledEvacuated=" + intercooledEvacuatedHu
                        + " rad2A3Dissipated=" + rad2A3DissipatedAt50);
            }
            if (Math.abs(axialRateAt50 - 4.0E9D) > 2.0E6D
                    || rad2A4DissipatedAt50 < 440L || rad2A4DissipatedAt50 > 480L) {
                throw new IllegalStateException("EV SubsonicAxialCompressor cooling/rate mismatch: axialRate="
                        + axialRateAt50 + " rad2A4Dissipated=" + rad2A4DissipatedAt50);
            }

            double nSharedAfter = queryParticles(queryMtePressureContainer(sharedChamber))
                    + queryParticles(queryMtePressureContainer(sharedTankB))
                    + queryParticles(queryMtePressureContainer(sharedTankC));
            double scPa = queryPressure(queryMtePressureContainer(sharedChamber));
            double sbPa = queryPressure(queryMtePressureContainer(sharedTankB));
            double stcPa = queryPressure(queryMtePressureContainer(sharedTankC));
            if (Math.abs(nSharedAfter - nSharedBefore) > 1.0E-2D
                    || scPa <= 0.0D
                    || Math.abs(scPa - 838.38843D) > 1.0D
                    || Math.abs(sbPa - 838.38843D) > 1.0D
                    || Math.abs(stcPa - 838.38843D) > 1.0D) {
                throw new IllegalStateException("Shared-source multi-valve conservation failed: nBefore="
                        + nSharedBefore + " nAfter=" + nSharedAfter + " chamberPa=" + scPa
                        + " tankBPa=" + sbPa + " tankCPa=" + stcPa);
            }

            double nCheckAfter = queryParticles(queryMtePressureContainer(checkHost))
                    + queryParticles(queryMtePressureContainer(checkDownstream));
            double checkFwdPa = queryPressure(queryMtePressureContainer(checkDownstream));
            if (Math.abs(nCheckAfter - nCheckForwardBefore) > 1.0D
                    || checkFwdPa < 690_000.0D || checkFwdPa > 710_000.0D) {
                throw new IllegalStateException("Check valve forward equalization failed: downPa=" + checkFwdPa);
            }

            double nReliefSatAfter = queryParticles(queryMtePressureContainer(reliefHost))
                    + queryParticles(queryMtePressureContainer(reliefRecoveryTank));
            if (Math.abs(nReliefSatAfter - nReliefSaturatedBefore) > 1.0E-2D) {
                throw new IllegalStateException("Relief valve vented to atmosphere despite allowAtmosphereVent=false: "
                        + "lostPaL=" + (nReliefSaturatedBefore - nReliefSatAfter));
            }
            sharedCheckReliefVerified = true;
            LOGGER.info("GTQT_PHASE2B_RIG4_SHARED_CHECK_RELIEF_OK sharedEqPa="
                    + String.format(Locale.ROOT, "%.2f", scPa)
                    + " checkReverseBlocked=" + checkReverseBlockedVerified
                    + " reliefBufferRecovered=" + reliefBufferRecoveryVerified
                    + " atmVentLoss=0.0");
        }

        if (serverTicksAfterRig == 65) {
            double nAfterStage2 = queryParticles(queryMtePressureContainer(stage2Tank))
                    + queryParticles(queryMtePressureContainer(flashChamber));
            stage2EqPa = queryPressure(queryMtePressureContainer(flashChamber));
            double s2TankPa = queryPressure(queryMtePressureContainer(stage2Tank));
            double s1IsolatedPa = queryPressure(queryMtePressureContainer(stage1Tank));
            if (Math.abs(nAfterStage2 - nBeforeStage2) > 1.0E-2D
                    || Math.abs(stage2EqPa - 28.23031D) > 0.5D
                    || Math.abs(s2TankPa - 28.23031D) > 0.5D
                    || Math.abs(s1IsolatedPa - stage1EqPa) > 0.5D) {
                throw new IllegalStateException("Stage 2 cascade failed: nBefore=" + nBeforeStage2
                        + " nAfter=" + nAfterStage2 + " chamberPa=" + stage2EqPa
                        + " tank2Pa=" + s2TankPa + " tank1Pa=" + s1IsolatedPa);
            }
            flashCascadeVerified = true;
            LOGGER.info("GTQT_PHASE2B_RIG4_FLASH_CASCADE_OK stage1Pa="
                    + String.format(Locale.ROOT, "%.2f", stage1EqPa)
                    + " stage2Pa=" + String.format(Locale.ROOT, "%.2f", stage2EqPa));

            Object atmWorkable = invokeNoArg(atmTower, "getRecipeMapWorkable");
            boolean atmActive = (Boolean) invokeNoArg(atmWorkable, "isActive");
            int atmProgress = (Integer) invokeNoArg(atmWorkable, "getProgress");
            if (!atmActive || atmProgress <= 0) {
                throw new IllegalStateException("0-PressureHatch HeatDistillationTower failed to run at 620K >= 598K: "
                        + "active=" + atmActive + " progress=" + atmProgress);
            }
            atmActiveAt620Verified = true;
        }

        if (serverTicksAfterRig == 180 && serverGuiStage == 0) {
            openMui2Gui(player, intercooledMvComp);
            serverGuiStage = 1;
            LOGGER.info("GTQT_PHASE2B_SERVER_GUI stage=1 target=mv_compressor_intercooled");
            return;
        }

        if (serverTicksAfterRig == 320 && serverGuiStage == 1) {
            Object vacWorkable = invokeNoArg(vacTower, "getRecipeMapWorkable");
            if (!(Boolean) invokeNoArg(vacWorkable, "isActive")) {
                throw new IllegalStateException("Vacuum HeatDistillationTower not active at GUI capture tick 320");
            }
            openMui2Gui(player, vacTower);
            serverGuiStage = 2;
            LOGGER.info("GTQT_PHASE2B_SERVER_GUI stage=2 target=heat_distillation_vacuum");
            return;
        }

        if (serverTicksAfterRig == 480 && serverGuiStage == 2) {
            if (intercooledReachedTick < 409 || intercooledReachedTick > 412
                    || bareReachedTick != 455 || deadEndReachedTick != 455) {
                throw new IllegalStateException("Rig 2A 82MPa charge tick mismatch: intercooled="
                        + intercooledReachedTick + " bare=" + bareReachedTick + " deadEnd=" + deadEndReachedTick);
            }
            LOGGER.info("GTQT_PHASE2B_RIG2A_COMPRESSORS_OK bareRate=" + String.format(Locale.ROOT, "%.0f", bareRateAt50)
                    + " bareTicks=" + bareReachedTick
                    + " deadEndRate=" + String.format(Locale.ROOT, "%.0f", deadEndRateAt50)
                    + " deadEndTicks=" + deadEndReachedTick
                    + " deadEndSettledHu=0"
                    + " intercooledRate=" + String.format(Locale.ROOT, "%.0f", intercooledRateAt50)
                    + " intercooledTicks=" + intercooledReachedTick
                    + " intercooledSettledHu=24"
                    + " rad2A3DissipatedHu=" + rad2A3DissipatedAt50);
            LOGGER.info("GTQT_PHASE2B_RIG2A_AXIAL_OK ratePaLPerTick="
                    + String.format(Locale.ROOT, "%.0f", axialRateAt50)
                    + " maxObservedOutTempK=" + maxObservedAxialOutTempK
                    + " rad2A4DissipatedHu=" + rad2A4DissipatedAt50);

            openCoverMui2Gui(player, prvCover);
            serverGuiStage = 3;
            LOGGER.info("GTQT_PHASE2B_SERVER_GUI stage=3 target=pressure_regulator_valve");
            return;
        }

        if (serverTicksAfterRig >= 805 && !serverSummaryPrinted) {
            Object vacWorkable = invokeNoArg(vacTower, "getRecipeMapWorkable");
            boolean stillActive = (Boolean) invokeNoArg(vacWorkable, "isActive");
            if (stillActive && serverTicksAfterRig < 835) {
                return;
            }
            if (stillActive) {
                throw new IllegalStateException("Vacuum HeatDistillationTower did not finish 800t batch by tick 835");
            }
            verifyFinalServerRig();
            serverSummaryPrinted = true;
            openCoverMui2Gui(player, isoValve2);
            serverGuiStage = 4;
            LOGGER.info("GTQT_PHASE2B_SERVER_GUI stage=4 target=pressure_isolation_flash");
        }
    }

    private void verifyFinalServerRig() throws Exception {
        if (!prvSplitVerified || !prvRegulatedVerified || !prvNoBackflowVerified
                || !flashCascadeVerified || !sharedCheckReliefVerified
                || !asymSharedVerified || !chainOrderVerified || !pipeBreakVerified || !swapNoPromoteVerified
                || !atmPausedAt540Verified || !atmActiveAt620Verified || !vacStartedAt540Verified) {
            throw new IllegalStateException("One or more earlier Phase 2B assertions were skipped");
        }
        int totalExportedMb = queryMultiblockExportedFluidAmount(vacTower);
        double vacEndPa = queryPressure(queryMtePressureContainer(vacTowerPressureHatch));
        double vacEndPaL = queryParticles(queryMtePressureContainer(vacTowerPressureHatch));
        if (totalExportedMb != 1000 || Math.abs(vacEndPa - 28_000.0D) > 2.0D
                || Math.abs(vacEndPaL - 28_000.0D) > 2.0D) {
            throw new IllegalStateException("Vacuum HeatDistillationTower completion check failed: exportedMb="
                    + totalExportedMb + " endPressurePa=" + vacEndPa + " endParticlesPaL=" + vacEndPaL);
        }
        LOGGER.info("GTQT_PHASE2B_RIG2B_DISTILLATION_OK atmPaused540=true atmRan620=true"
                + " vacDurationTicks=800 vacHeatHuPerTick=25 exportedMb=" + totalExportedMb
                + " startPa=20000.0 endPa=" + String.format(Locale.ROOT, "%.1f", vacEndPa)
                + " addedLoadPaL=" + String.format(Locale.ROOT, "%.1f", vacEndPaL - 20_000.0D));
        LOGGER.info("GTQT_PHASE2B_SERVER_RIG_OK tick=" + serverTicksAfterRig);
    }

    private void verifyValveMetaItemsAndDefinitions() throws Exception {
        Class<?> metaItemsCls = Class.forName("meowmel.gtqtcore.common.items.GTQTMetaItems");
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Class<?> coverDefCls = Class.forName("gregtech.api.cover.CoverDefinition");

        String[][] expected = {
                {"COVER_PRESSURE_REGULATOR", "609", "pressure.regulator"},
                {"COVER_PRESSURE_CHECK_VALVE", "610", "pressure.check"},
                {"COVER_PRESSURE_ISOLATION_VALVE", "611", "pressure.isolation"},
                {"COVER_PRESSURE_RELIEF_VALVE", "612", "pressure.relief"}
        };
        for (String[] entry : expected) {
            Object item = metaItemsCls.getField(entry[0]).get(null);
            if (item == null) {
                throw new IllegalStateException("GTQTMetaItems." + entry[0] + " is null");
            }
            int metaVal = (Integer) invokeNoArg(item, "getMetaValue");
            if (metaVal != Integer.parseInt(entry[1])) {
                throw new IllegalStateException(entry[0] + " expected meta " + entry[1] + ", got " + metaVal);
            }
            Object stack = invokeNoArg(item, "getStackForm");
            boolean empty = (Boolean) invokeNoArg(stack, "func_190926_b", "isEmpty");
            if (empty) {
                throw new IllegalStateException(entry[0] + " produced empty ItemStack");
            }
            Object rl = rlCls.getConstructor(String.class, String.class).newInstance("gtqtcore", entry[2]);
            Object def = coverDefCls.getMethod("getCoverById", rlCls).invoke(null, rl);
            if (def == null) {
                throw new IllegalStateException("Missing CoverDefinition for gtqtcore:" + entry[2]);
            }
        }
        LOGGER.info("GTQT_PHASE2B_RIG4_VALVE_ITEMS_OK ids=609,610,611,612");
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) throws Exception {
        if (!enabled || clientFinished || event.phase != TickEvent.Phase.END) {
            return;
        }
        Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
        Object mc = mcCls.getMethod("func_71410_x").invoke(null);
        Object gui = mcCls.getField("field_71462_r").get(mc);
        Object world = mcCls.getField("field_71441_e").get(mc);
        Object player = mcCls.getField("field_71439_g").get(mc);

        if (dismissGroovyWarningIfPresent(mcCls, mc, gui, world, player)) {
            return;
        }

        if (!clientConnectAttempted && loadComplete && !clientReturningToMenu && world == null && player == null) {
            if (!Class.forName("net.minecraft.client.gui.GuiMainMenu").isInstance(gui)) {
                clientMenuTicksBeforeConnect = 0;
                return;
            }
            String guiName = gui.getClass().getName();
            if (!guiName.equals("net.minecraft.client.multiplayer.GuiConnecting")
                    && !guiName.equals("net.minecraft.client.gui.GuiDisconnected")
                    && ++clientMenuTicksBeforeConnect >= 40) {
                clientConnectAttempted = true;
                LOGGER.info("GTQT_PACK_CLIENT_CONNECT screen=" + guiName);
                Class<?> serverDataCls = Class.forName("net.minecraft.client.multiplayer.ServerData");
                Object data = serverDataCls.getConstructor(String.class, String.class, boolean.class)
                        .newInstance("probe", "127.0.0.1:" + Integer.getInteger("gtqt.probe.port"), false);
                Class<?> connectingCls = Class.forName("net.minecraft.client.multiplayer.GuiConnecting");
                connectingCls.getConstructor(Class.forName("net.minecraft.client.gui.GuiScreen"), mcCls, serverDataCls)
                        .newInstance(null, mc, data);
                return;
            }
        }

        if (clientReturningToMenu) {
            handleClientDisconnectToMenu(mcCls, mc, gui);
            return;
        }

        if (gui != null && gui.getClass().getName().equals("net.minecraft.client.gui.GuiDisconnected")) {
            clientFinished = true;
            LOGGER.error("GTQT_PACK_CLIENT_FAILED reason=GuiDisconnected");
            mcCls.getMethod("func_71400_g").invoke(mc);
            return;
        }

        if (world == null || player == null || getField(player, "field_70173_aa", "ticksExisted").getInt(player) < 20) {
            return;
        }

        Object handler = mcCls.getMethod("func_147114_u").invoke(mc);
        Object network = handler.getClass().getMethod("func_147298_b").invoke(handler);
        InetSocketAddress peer = (InetSocketAddress) network.getClass().getMethod("func_74430_c").invoke(network);
        if (!peer.getAddress().isLoopbackAddress() || peer.getPort() != Integer.getInteger("gtqt.probe.port")) {
            throw new IllegalStateException("Unexpected peer: " + peer);
        }

        int cx = (int) Math.floor(getField(player, "field_70165_t", "posX").getDouble(player)) >> 4;
        int cz = (int) Math.floor(getField(player, "field_70161_v", "posZ").getDouble(player)) >> 4;
        Object provider = world.getClass().getMethod("func_72863_F").invoke(world);
        if (provider.getClass().getMethod("func_186026_b", int.class, int.class).invoke(provider, cx, cz) == null) {
            return;
        }
        clientValidChunkTicks++;

        Class<?> imuiScreenCls = Class.forName("com.cleanroommc.modularui.api.IMuiScreen");
        if (gui != null && imuiScreenCls.isInstance(gui) && pendingScreenshotName == null
                && clientGuiStageCompleted < SCREENSHOT_NAMES.length) {
            Object modularScreen = imuiScreenCls.getMethod("getScreen").invoke(gui);
            String verifiedTarget = resolveVerifiedGuiStageTarget(modularScreen, clientGuiStageCompleted);
            if (verifiedTarget == null) {
                clientStageTicks = 0;
                return;
            }
            clientStageTicks++;
            if (clientStageTicks == 10 && !clientStageCaptured) {
                pendingScreenshotName = SCREENSHOT_NAMES[clientGuiStageCompleted];
                pendingScreenshotStage = clientGuiStageCompleted;
                clientStageCaptured = true;
            } else if (clientStageCaptured && clientStageTicks >= 18) {
                modularScreen.getClass().getMethod("close").invoke(modularScreen);
                clientGuiStageCompleted++;
                clientStageTicks = 0;
                clientStageCaptured = false;
            }
            return;
        }

        if (clientValidChunkTicks >= 1300
                && (clientGuiStageCompleted < SCREENSHOT_NAMES.length || capturedScreenshots < SCREENSHOT_NAMES.length)) {
            clientFinished = true;
            LOGGER.error("GTQT_PACK_CLIENT_FAILED reason=guiStageTimeout stage=" + clientGuiStageCompleted
                    + " screenshots=" + capturedScreenshots + " validChunkTicks=" + clientValidChunkTicks);
            mcCls.getMethod("func_71400_g").invoke(mc);
            return;
        }

        if (clientGuiStageCompleted >= SCREENSHOT_NAMES.length && capturedScreenshots >= SCREENSHOT_NAMES.length) {
            UUID id = (UUID) player.getClass().getMethod("func_110124_au").invoke(player);
            if (!USER.equals(player.getClass().getMethod("func_70005_c_").invoke(player))
                    || !id.equals(UUID.nameUUIDFromBytes(("OfflinePlayer:" + USER).getBytes(StandardCharsets.UTF_8)))) {
                throw new IllegalStateException("Unexpected player identity " + id);
            }
            clientReturningToMenu = true;
            LOGGER.info("GTQT_PACK_CLIENT_OK phase=phase2b user=" + USER + " uuid=" + id
                    + " port=" + peer.getPort() + " screenshots=" + capturedScreenshots
                    + " validChunkTicks=" + clientValidChunkTicks);
            world.getClass().getMethod("func_72882_A").invoke(world);
            clientClosingNetwork = network;
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (!enabled || clientFinished || event.phase != TickEvent.Phase.END || pendingScreenshotName == null) {
            return;
        }
        String fileName = pendingScreenshotName;
        int stageIdx = pendingScreenshotStage;
        pendingScreenshotName = null;
        pendingScreenshotStage = -1;
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            Object gui = mcCls.getField("field_71462_r").get(mc);
            Class<?> imuiScreenCls = Class.forName("com.cleanroommc.modularui.api.IMuiScreen");
            if (gui == null || !imuiScreenCls.isInstance(gui)) {
                throw new IllegalStateException("Expected IMuiScreen open during FBO capture for " + fileName);
            }
            Object modularScreen = imuiScreenCls.getMethod("getScreen").invoke(gui);
            String verifiedTarget = resolveVerifiedGuiStageTarget(modularScreen, stageIdx);
            if (verifiedTarget == null) {
                throw new IllegalStateException("Active GUI did not match expected target for stage " + stageIdx
                        + " (" + fileName + ")");
            }
            int width = mcCls.getField("field_71443_c").getInt(mc);
            int height = mcCls.getField("field_71440_d").getInt(mc);
            Object fbo = mcCls.getMethod("func_147110_a").invoke(mc);
            Class<?> fboCls = Class.forName("net.minecraft.client.shader.Framebuffer");
            Class<?> helperCls = Class.forName("net.minecraft.util.ScreenShotHelper");
            BufferedImage img = (BufferedImage) helperCls
                    .getMethod("func_186719_a", int.class, int.class, fboCls)
                    .invoke(null, width, height, fbo);

            File dir = new File(System.getProperty("gtqt.phase2b.screenshots", "phase2b-screenshots"));
            if (!dir.isDirectory() && !dir.mkdirs()) {
                throw new IllegalStateException("Could not create screenshot directory: " + dir);
            }
            File out = new File(dir, fileName);
            ImageIO.write(img, "png", out);

            int distinctColors = sampleDistinctColors(img);
            if (!out.isFile() || out.length() < 1024L || distinctColors < 16) {
                throw new IllegalStateException("Invalid FBO screenshot " + out + " bytes=" + out.length()
                        + " distinctColors=" + distinctColors);
            }
            capturedScreenshots++;
            LOGGER.info("GTQT_PHASE2B_SCREENSHOT_OK file=" + fileName + " width=" + img.getWidth()
                    + " height=" + img.getHeight() + " bytes=" + out.length()
                    + " distinctColors=" + distinctColors + " target=" + verifiedTarget);
        } catch (Throwable t) {
            LOGGER.error("GTQT_PHASE2B_SCREENSHOT_FAILED file=" + fileName + " error=" + t, t);
        }
    }

    private static Field getField(Object target, String... names) throws Exception {
        Class<?> cls = target.getClass();
        for (String name : names) {
            Class<?> cur = cls;
            while (cur != null) {
                try {
                    Field f = cur.getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) {
                    cur = cur.getSuperclass();
                }
            }
        }
        throw new NoSuchFieldException(cls.getName() + " missing field");
    }

    private static Method resolvePublicMethod(Class<?> cls, String name, Class<?>... paramTypes)
            throws NoSuchMethodException {
        for (Class<?> iface : cls.getInterfaces()) {
            try {
                return resolvePublicMethod(iface, name, paramTypes);
            } catch (NoSuchMethodException ignored) {
            }
        }
        Class<?> sup = cls.getSuperclass();
        if (sup != null && Modifier.isPublic(sup.getModifiers())) {
            try {
                return sup.getMethod(name, paramTypes);
            } catch (NoSuchMethodException ignored) {
            }
        }
        Method m = cls.getMethod(name, paramTypes);
        m.setAccessible(true);
        return m;
    }

    private static Object invokeNoArg(Object target, String... methodNames) throws Exception {
        for (String name : methodNames) {
            try {
                return resolvePublicMethod(target.getClass(), name).invoke(target);
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodException(target.getClass().getName() + " missing method " + methodNames[0]);
    }

    private static Object newBlockPos(int x, int y, int z) throws Exception {
        return Class.forName("net.minecraft.util.math.BlockPos")
                .getConstructor(int.class, int.class, int.class)
                .newInstance(x, y, z);
    }

    private static Object getTileEntity(Object world, Object pos) throws Exception {
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        return world.getClass().getMethod("func_175625_s", blockPosCls).invoke(world, pos);
    }

    private static Object findProbePlayer(Object server) throws Exception {
        Object playerList = server.getClass().getMethod("func_184103_al").invoke(server);
        List<?> players = (List<?>) playerList.getClass().getMethod("func_181057_v").invoke(playerList);
        for (Object p : players) {
            if (USER.equals(p.getClass().getMethod("func_70005_c_").invoke(p))) {
                return p;
            }
        }
        return null;
    }

    private static Object placeMetaTileEntity(Object world, Object pos, Object sampleMte, Object frontFacing)
            throws Exception {
        Object machineBlock = sampleMte.getClass().getMethod("getBlock").invoke(sampleMte);
        Object defaultState = machineBlock.getClass().getMethod("func_176223_P").invoke(machineBlock);
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> blockStateCls = Class.forName("net.minecraft.block.state.IBlockState");
        world.getClass().getMethod("func_180501_a", blockPosCls, blockStateCls, int.class)
                .invoke(world, pos, defaultState, 3);
        Object holder = getTileEntity(world, pos);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object placed = holder.getClass().getMethod("setMetaTileEntity", mteCls).invoke(holder, sampleMte);
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        placed.getClass().getMethod("setFrontFacing", enumFacingCls).invoke(placed, frontFacing);
        return placed;
    }

    private static void setOutputFacing(Object mte, Object facing) throws Exception {
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        mte.getClass().getMethod("setOutputFacing", enumFacingCls).invoke(mte, facing);
    }

    private static void setCompressorTarget(Object boosterMte, double targetPa) throws Exception {
        boosterMte.getClass().getMethod("setTargetPressure", double.class).invoke(boosterMte, targetPa);
    }

    private static void topUpSingleblockEnergy(Object mte) throws Exception {
        if (mte == null) {
            return;
        }
        Object energy = getField(mte, "energyContainer").get(mte);
        topUpEnergyContainer(energy);
    }

    private static void topUpMultiblockEnergy(Object controller) throws Exception {
        if (controller == null) {
            return;
        }
        List<?> hatches = queryMultiblockAbilityList(controller, false, "INPUT_ENERGY");
        for (Object energy : hatches) {
            topUpEnergyContainer(energy);
        }
    }

    private static void topUpEnergyContainer(Object energy) throws Exception {
        if (energy == null) {
            return;
        }
        Class<?> iecCls = Class.forName("gregtech.api.capability.IEnergyContainer");
        long cap = (Long) iecCls.getMethod("getEnergyCapacity").invoke(energy);
        long stored = (Long) iecCls.getMethod("getEnergyStored").invoke(energy);
        if (cap > stored) {
            iecCls.getMethod("changeEnergy", long.class).invoke(energy, cap - stored);
        }
    }

    private static void placeHeatConductorSegment(Object world, Object pos, Object material, int ordinal,
                                                  Object sideA, Object sideB) throws Exception {
        Object heatConductorMap = Class.forName("gregtech.common.blocks.MetaBlocks")
                .getField("HEAT_CONDUCTOR").get(null);
        Object[] blocks = (Object[]) heatConductorMap.getClass().getMethod("get", Object.class)
                .invoke(heatConductorMap, "gregtech");
        Object pipeBlock = blocks[ordinal];
        Object defaultState = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Class<?> matCls = Class.forName("gregtech.api.unification.material.Material");
        Object pipeStack = pipeBlock.getClass().getMethod("getItem", matCls).invoke(pipeBlock, material);

        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> blockStateCls = Class.forName("net.minecraft.block.state.IBlockState");
        Class<?> tilePipeBaseCls = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");

        world.getClass().getMethod("func_180501_a", blockPosCls, blockStateCls, int.class)
                .invoke(world, pos, defaultState, 3);
        Object pipeTile = getTileEntity(world, pos);
        pipeBlock.getClass().getMethod("setTileEntityData", tilePipeBaseCls, pipeStack.getClass())
                .invoke(pipeBlock, pipeTile, pipeStack);
        if (sideA != null) {
            pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeTile, sideA, true, false);
        }
        if (sideB != null) {
            pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeTile, sideB, true, false);
        }
    }

    private static void connectHeatConductorPath(Object world, int x1, int y1, int z1, Object startExternalSide,
                                                 int x2, int y2, int z2, Object endExternalSide,
                                                 Object material, int ordinal) throws Exception {
        List<int[]> pts = new ArrayList<>();
        int cx = x1;
        int cy = y1;
        int cz = z1;
        pts.add(new int[]{cx, cy, cz});
        while (cx != x2) {
            cx += Integer.compare(x2, cx);
            pts.add(new int[]{cx, cy, cz});
        }
        while (cy != y2) {
            cy += Integer.compare(y2, cy);
            pts.add(new int[]{cx, cy, cz});
        }
        while (cz != z2) {
            cz += Integer.compare(z2, cz);
            pts.add(new int[]{cx, cy, cz});
        }
        for (int i = 0; i < pts.size(); i++) {
            int[] cur = pts.get(i);
            Object sidePrev = i == 0 ? startExternalSide : facingBetween(cur, pts.get(i - 1));
            Object sideNext = i == pts.size() - 1 ? endExternalSide : facingBetween(cur, pts.get(i + 1));
            placeHeatConductorSegment(world, newBlockPos(cur[0], cur[1], cur[2]), material, ordinal, sidePrev, sideNext);
        }
    }

    private static Object facingBetween(int[] from, int[] to) throws Exception {
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        if (to[0] > from[0]) return enumFacingCls.getField("EAST").get(null);
        if (to[0] < from[0]) return enumFacingCls.getField("WEST").get(null);
        if (to[1] > from[1]) return enumFacingCls.getField("UP").get(null);
        if (to[1] < from[1]) return enumFacingCls.getField("DOWN").get(null);
        if (to[2] > from[2]) return enumFacingCls.getField("SOUTH").get(null);
        return enumFacingCls.getField("NORTH").get(null);
    }

    private static void placePressurePipe(Object world, Object pos, int ordinal, Object sideA, Object sideB)
            throws Exception {
        Object[] pipes = (Object[]) Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks")
                .getField("PRESSURE_PIPES").get(null);
        Object pipeBlock = pipes[ordinal];
        Object defaultState = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Object stack = pipeBlock.getClass().getMethod("getStackForm", int.class).invoke(pipeBlock, 1);

        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> blockStateCls = Class.forName("net.minecraft.block.state.IBlockState");
        Class<?> tilePipeBaseCls = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");

        world.getClass().getMethod("func_180501_a", blockPosCls, blockStateCls, int.class)
                .invoke(world, pos, defaultState, 3);
        Object pipeTile = getTileEntity(world, pos);
        pipeBlock.getClass().getMethod("setTileEntityData", tilePipeBaseCls, stack.getClass())
                .invoke(pipeBlock, pipeTile, stack);
        if (sideA != null) {
            pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeTile, sideA, true, false);
        }
        if (sideB != null) {
            pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeTile, sideB, true, false);
        }
    }

    private static Object attachValveCover(Object world, Object player, Object pos, Object side,
                                           String metaItemField, String coverPath) throws Exception {
        Object metaItem = Class.forName("meowmel.gtqtcore.common.items.GTQTMetaItems")
                .getField(metaItemField).get(null);
        Object stack = invokeNoArg(metaItem, "getStackForm");

        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Class<?> coverDefCls = Class.forName("gregtech.api.cover.CoverDefinition");
        Object rl = rlCls.getConstructor(String.class, String.class).newInstance("gtqtcore", coverPath);
        Object coverDef = coverDefCls.getMethod("getCoverById", rlCls).invoke(null, rl);
        if (coverDef == null) {
            throw new IllegalStateException("CoverDefinition not registered: gtqtcore:" + coverPath);
        }

        Class<?> capCls = Class.forName("net.minecraftforge.common.capabilities.Capability");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object coverHolderCap = Class.forName("gregtech.api.capability.GregtechTileCapabilities")
                .getField("CAPABILITY_COVER_HOLDER").get(null);
        Object te = getTileEntity(world, pos);
        Object coverHolder = te.getClass().getMethod("getCapability", capCls, enumFacingCls)
                .invoke(te, coverHolderCap, null);
        if (coverHolder == null) {
            throw new IllegalStateException("Missing CAPABILITY_COVER_HOLDER at " + pos);
        }

        Class<?> coverHolderCls = Class.forName("gregtech.api.cover.CoverHolder");
        Class<?> coverableViewCls = Class.forName("gregtech.api.cover.CoverableView");
        Class<?> coverCls = Class.forName("gregtech.api.cover.Cover");
        Class<?> entityPlayerCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
        Class<?> itemStackCls = Class.forName("net.minecraft.item.ItemStack");

        Object cover = coverDefCls.getMethod("createCover", coverableViewCls, enumFacingCls)
                .invoke(coverDef, coverHolder, side);
        boolean canPlace = (Boolean) coverHolderCls.getMethod("canPlaceCoverOnSide", enumFacingCls)
                .invoke(coverHolder, side);
        boolean canAttach = (Boolean) coverCls.getMethod("canAttach", coverableViewCls, enumFacingCls)
                .invoke(cover, coverHolder, side);
        if (!canPlace || !canAttach) {
            throw new IllegalStateException("Cannot attach " + coverPath + " at " + pos + " side=" + side
                    + " canPlace=" + canPlace + " canAttach=" + canAttach);
        }
        coverCls.getMethod("onAttachment", coverableViewCls, enumFacingCls, entityPlayerCls, itemStackCls)
                .invoke(cover, coverHolder, side, player, stack);
        coverHolderCls.getMethod("addCover", enumFacingCls, coverCls).invoke(coverHolder, side, cover);

        Object liveTe = getTileEntity(world, pos);
        Object liveHolder = liveTe.getClass().getMethod("getCapability", capCls, enumFacingCls)
                .invoke(liveTe, coverHolderCap, null);
        Object liveCover = coverableViewCls.getMethod("getCoverAtSide", enumFacingCls).invoke(liveHolder, side);
        if (liveCover == null) {
            throw new IllegalStateException("Attached cover missing on live CoverHolder at " + pos);
        }
        return liveCover;
    }

    private static boolean isCoverWorkingEnabled(Object cover) throws Exception {
        return (Boolean) Class.forName("gregtech.api.capability.IControllable")
                .getMethod("isWorkingEnabled").invoke(cover);
    }

    private static void setCoverWorkingEnabled(Object cover, boolean enabled) throws Exception {
        Class.forName("gregtech.api.capability.IControllable")
                .getMethod("setWorkingEnabled", boolean.class).invoke(cover, enabled);
    }

    private static boolean queryAllowAtmosphereVent(Object cover) throws Exception {
        for (Method m : cover.getClass().getMethods()) {
            String lower = m.getName().toLowerCase(Locale.ROOT);
            if (m.getParameterCount() == 0 && m.getReturnType() == boolean.class
                    && lower.contains("atmosphere") && lower.contains("vent")) {
                return (Boolean) m.invoke(cover);
            }
        }
        Class<?> cur = cover.getClass();
        while (cur != null) {
            for (Field f : cur.getDeclaredFields()) {
                String lower = f.getName().toLowerCase(Locale.ROOT);
                if (f.getType() == boolean.class && lower.contains("atmosphere") && lower.contains("vent")) {
                    f.setAccessible(true);
                    return f.getBoolean(cover);
                }
            }
            cur = cur.getSuperclass();
        }
        return false;
    }

    private static void setAllowAtmosphereVent(Object cover, boolean allow) throws Exception {
        cover.getClass().getMethod("setAllowAtmosphereVent", boolean.class).invoke(cover, allow);
    }

    private static void configureValveMaxFlow(Object cover, double maxFlowPaLPerTick) throws Exception {
        cover.getClass().getMethod("setMaxFlowPaLPerTick", double.class).invoke(cover, maxFlowPaLPerTick);
    }

    private static void configureValveSetpointPa(Object cover, double targetPa) throws Exception {
        for (Method m : cover.getClass().getMethods()) {
            String name = m.getName().toLowerCase(Locale.ROOT);
            if (m.getParameterCount() == 1 && name.startsWith("set")
                    && (name.contains("setpoint") || name.contains("target") || name.contains("trip"))
                    && !name.contains("flow") && !name.contains("quota") && !name.contains("rate")) {
                Class<?> pt = m.getParameterTypes()[0];
                if (pt == double.class) {
                    m.invoke(cover, targetPa);
                    return;
                }
                if (pt == long.class) {
                    m.invoke(cover, Math.round(targetPa));
                    return;
                }
            }
        }
        Class<?> cur = cover.getClass();
        while (cur != null) {
            for (Field f : cur.getDeclaredFields()) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                if ((name.contains("setpoint") || name.contains("target") || name.contains("trip"))
                        && !name.contains("flow") && !name.contains("quota") && !name.contains("rate")) {
                    f.setAccessible(true);
                    if (f.getType() == double.class) {
                        f.setDouble(cover, targetPa);
                        invokeNoArg(cover, "markDirty");
                        return;
                    }
                    if (f.getType() == long.class) {
                        f.setLong(cover, Math.round(targetPa));
                        invokeNoArg(cover, "markDirty");
                        return;
                    }
                }
            }
            cur = cur.getSuperclass();
        }
        throw new IllegalStateException("Could not locate pressure setpoint setter/field on " + cover.getClass());
    }

    private static String queryStructureChannelName(String fieldName) throws Exception {
        Object channel = Class.forName("gregtech.api.pattern.casing.GTStructureChannels")
                .getField(fieldName).get(null);
        return (String) invokeNoArg(channel, "getName");
    }

    private static String queryAbilityChannelKey(boolean gtqtAbility, String abilityField) throws Exception {
        Class<?> holderCls = Class.forName(gtqtAbility
                ? "meowmel.gtqtcore.api.metatileentity.multiblock.GTQTMultiblockAbility"
                : "gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object ability = holderCls.getField(abilityField).get(null);
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        return (String) Class.forName("gregtech.api.pattern.AbilityPlacementTracker")
                .getMethod("channelKey", abilityCls).invoke(null, ability);
    }

    private static void creativeAutoBuildMultiblock(Object player, Object controller,
                                                    Map<String, Integer> channels) throws Exception {
        Class<?> multiCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> orientCls = Class.forName("gregtech.api.pattern.StructureOrientation");
        Object orientation = orientCls.getMethod("fromController", multiCls).invoke(null, controller);
        Class<?> reqCls = Class.forName("gregtech.api.pattern.StructureOperationRequest");
        Class<?> entityPlayerCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
        Object req = reqCls.getMethod("creativeBuild", entityPlayerCls, multiCls, orientCls, Map.class)
                .invoke(null, player, controller, orientation, channels);
        boolean handled = (Boolean) controller.getClass().getMethod("autoBuildStructure", reqCls)
                .invoke(controller, req);
        if (!handled) {
            Object runtime = multiCls.getMethod("getOrCreateStructureRuntime").invoke(controller);
            runtime.getClass().getMethod("buildAllPieces", reqCls).invoke(runtime, req);
        }
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
    }

    private static List<?> queryMultiblockAbilityList(Object controller, boolean gtqtAbility,
                                                      String abilityField) throws Exception {
        Class<?> holderCls = Class.forName(gtqtAbility
                ? "meowmel.gtqtcore.api.metatileentity.multiblock.GTQTMultiblockAbility"
                : "gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object ability = holderCls.getField(abilityField).get(null);
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Method getAbilities = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase")
                .getMethod("getAbilities", abilityCls);
        List<?> list = (List<?>) getAbilities.invoke(controller, ability);
        return list == null ? Collections.emptyList() : list;
    }

    private static Object replaceFirstInputHeatHatch(Object world, Object controller, Object replacementSample,
                                                     Object desiredFrontFacing) throws Exception {
        List<?> hatches = new ArrayList<>(queryMultiblockAbilityList(controller, false, "INPUT_HEAT"));
        if (hatches.isEmpty()) {
            throw new IllegalStateException("Controller missing INPUT_HEAT hatch: " + controller);
        }
        Object oldHatchMte = invokeNoArg(hatches.get(0), "getMetaTileEntity");
        Object pos = invokeNoArg(oldHatchMte, "getPos");
        return placeMetaTileEntity(world, pos, replacementSample, desiredFrontFacing);
    }

    private static void replaceAllInputHeatHatches(Object world, Object controller,
                                                   Object replacementSample) throws Exception {
        List<?> hatches = new ArrayList<>(queryMultiblockAbilityList(controller, false, "INPUT_HEAT"));
        if (hatches.isEmpty()) {
            throw new IllegalStateException("Controller missing INPUT_HEAT hatch: " + controller);
        }
        for (Object heatable : hatches) {
            Object oldHatchMte = invokeNoArg(heatable, "getMetaTileEntity");
            Object pos = invokeNoArg(oldHatchMte, "getPos");
            Object facing = invokeNoArg(oldHatchMte, "getFrontFacing");
            placeMetaTileEntity(world, pos, replacementSample, facing);
        }
    }

    private static void replaceAllInputEnergyHatches(Object world, Object controller,
                                                     Object replacementSample) throws Exception {
        List<?> hatches = new ArrayList<>(queryMultiblockAbilityList(controller, false, "INPUT_ENERGY"));
        if (hatches.isEmpty()) {
            throw new IllegalStateException("Controller missing INPUT_ENERGY hatch: " + controller);
        }
        for (Object energy : hatches) {
            Object oldHatchMte = invokeNoArg(energy, "getMetaTileEntity");
            Object pos = invokeNoArg(oldHatchMte, "getPos");
            Object facing = invokeNoArg(oldHatchMte, "getFrontFacing");
            placeMetaTileEntity(world, pos, replacementSample, facing);
        }
    }

    private static Object resolveOutwardAirFacing(Object world, Object pos, Object fallbackFacing) throws Exception {
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Method offsetM = blockPosCls.getMethod("func_177972_a", enumFacingCls);
        Method isAirM = world.getClass().getMethod("func_175623_d", blockPosCls);
        Object[] horizontals = (Object[]) enumFacingCls.getField("field_176754_o").get(null);
        if (fallbackFacing != null && (Boolean) isAirM.invoke(world, offsetM.invoke(pos, fallbackFacing))) {
            return fallbackFacing;
        }
        for (Object face : horizontals) {
            if ((Boolean) isAirM.invoke(world, offsetM.invoke(pos, face))) {
                return face;
            }
        }
        return fallbackFacing != null ? fallbackFacing : enumFacingCls.getField("NORTH").get(null);
    }

    private static Object installDistillationPressureHatch(Object world, Object tower, Object pressureHatchSample,
                                                           int centerX, int layerY, int centerZ) throws Exception {
        Object steelCasingState = Class.forName(
                "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatDistillationTower")
                .getMethod("getCasingState").invoke(null);
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                Object pos = newBlockPos(centerX + dx, layerY, centerZ + dz);
                Object state = world.getClass().getMethod("func_180495_p", blockPosCls).invoke(world, pos);
                if (steelCasingState.equals(state)) {
                    Object outward = resolveOutwardAirFacing(world, pos, null);
                    return placeMetaTileEntity(world, pos, pressureHatchSample, outward);
                }
            }
        }
        throw new IllegalStateException("No Solid Steel Casing slot available on HeatDistillationTower base ring");
    }

    private static void pinMultiblockHeatTemperature(Object controller, int targetTempK) throws Exception {
        if (controller == null) {
            return;
        }
        List<?> hatches = queryMultiblockAbilityList(controller, false, "INPUT_HEAT");
        Class<?> ledgerCls = Class.forName("gregtech.api.heat.SensibleHeatLedger");
        Class<?> specCls = Class.forName("gregtech.api.heat.HeatBodySpec");
        Method minHu = ledgerCls.getMethod("minimumHu", specCls, double.class);
        for (Object heatable : hatches) {
            Object ledger = invokeNoArg(heatable, "getSensibleHeatLedger");
            if (ledger != null) {
                Object spec = invokeNoArg(ledger, "spec");
                double hu = (Double) minHu.invoke(null, spec, targetTempK + 0.5D);
                heatable.getClass().getMethod("setHeatStored", long.class).invoke(heatable, (long) Math.ceil(hu));
            }
        }
    }

    private static void insertMultiblockInputFluid(Object controller, String fluidName, int amountMb)
            throws Exception {
        Class<?> fluidRegCls = Class.forName("net.minecraftforge.fluids.FluidRegistry");
        Object fluidStack = fluidRegCls.getMethod("getFluidStack", String.class, int.class)
                .invoke(null, fluidName, amountMb);
        if (fluidStack == null) {
            throw new IllegalStateException("Fluid not registered: " + fluidName);
        }
        List<?> tanks = queryMultiblockAbilityList(controller, false, "IMPORT_FLUIDS");
        if (tanks.isEmpty()) {
            throw new IllegalStateException("Controller missing IMPORT_FLUIDS hatch: " + controller);
        }
        Class<?> fluidStackCls = Class.forName("net.minecraftforge.fluids.FluidStack");
        int filled = (Integer) Class.forName("net.minecraftforge.fluids.IFluidTank")
                .getMethod("fill", fluidStackCls, boolean.class)
                .invoke(tanks.get(0), fluidStack, true);
        if (filled != amountMb) {
            throw new IllegalStateException("Failed to fill " + amountMb + " mB of " + fluidName + ", filled=" + filled);
        }
    }

    private static int queryMultiblockExportedFluidAmount(Object controller) throws Exception {
        List<?> tanks = queryMultiblockAbilityList(controller, false, "EXPORT_FLUIDS");
        Class<?> tankCls = Class.forName("net.minecraftforge.fluids.IFluidTank");
        int sum = 0;
        for (Object tank : tanks) {
            sum += (Integer) tankCls.getMethod("getFluidAmount").invoke(tank);
        }
        return sum;
    }

    private static Object queryHeatCapability(Object mte, Object side) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_HEAT_CONTAINER").get(null);
        Class<?> capCls = Class.forName("net.minecraftforge.common.capabilities.Capability");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        return mte.getClass().getMethod("getCapability", capCls, enumFacingCls).invoke(mte, cap, side);
    }

    private static Object resolveHeatable(Object hatchMte) throws Exception {
        Object front = invokeNoArg(hatchMte, "getFrontFacing");
        Object heatable = queryHeatCapability(hatchMte, front);
        if (heatable != null) {
            return heatable;
        }
        heatable = queryHeatCapability(hatchMte, null);
        if (heatable != null) {
            return heatable;
        }
        Method getTrait = Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getDeclaredMethod("getMTETrait", String.class);
        getTrait.setAccessible(true);
        Object trait = getTrait.invoke(hatchMte, "HeatContainerHandler");
        if (trait == null) {
            throw new IllegalStateException("Missing IHeatable on " + hatchMte);
        }
        return trait;
    }

    private static int queryTemperature(Object hatchMte) throws Exception {
        Object heatable = resolveHeatable(hatchMte);
        return (Integer) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getTemperature").invoke(heatable);
    }

    private static long queryHeatStored(Object hatchMte) throws Exception {
        Object heatable = resolveHeatable(hatchMte);
        return (Long) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getHeatStored").invoke(heatable);
    }

    private static long queryUsableHeat(Object hatchMte, int requiredTempK) throws Exception {
        Object heatable = resolveHeatable(hatchMte);
        return (Long) Class.forName("gregtech.api.heat.IThermalEndpoint")
                .getMethod("getUsableHeat", int.class).invoke(heatable, requiredTempK);
    }

    private static String resolveVerifiedGuiStageTarget(Object modularScreen, int stageIndex) throws Exception {
        if (modularScreen == null || stageIndex < 0 || stageIndex >= SCREENSHOT_NAMES.length) {
            return null;
        }
        Object container = modularScreen.getClass().getMethod("getContainer").invoke(modularScreen);
        if (container == null) {
            return null;
        }
        Object guiData = container.getClass().getMethod("getGuiData").invoke(container);
        if (guiData == null) {
            return null;
        }
        Class<?> posDataCls = Class.forName("com.cleanroommc.modularui.factory.PosGuiData");
        Class<?> sidedDataCls = Class.forName("com.cleanroommc.modularui.factory.SidedPosGuiData");
        if (!posDataCls.isInstance(guiData)) {
            return null;
        }
        Object te = posDataCls.getMethod("getTileEntity").invoke(guiData);
        if (te == null) {
            return null;
        }
        if (stageIndex == 0 || stageIndex == 1) {
            if (sidedDataCls.isInstance(guiData)) {
                return null;
            }
            Class<?> gtteCls = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity");
            if (!gtteCls.isInstance(te)) {
                return null;
            }
            Object mte = gtteCls.getMethod("getMetaTileEntity").invoke(te);
            if (mte == null) {
                return null;
            }
            if (stageIndex == 0) {
                Class<?> boosterCls = Class.forName(
                        "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityPressureBooster");
                if (boosterCls.isInstance(mte) && ((Integer) invokeNoArg(mte, "getTier")) == 2) {
                    return "MetaTileEntityPressureBooster[MV]";
                }
                return null;
            }
            Class<?> towerCls = Class.forName(
                    "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatDistillationTower");
            return towerCls.isInstance(mte) ? "MetaTileEntityHeatDistillationTower" : null;
        }
        if (!sidedDataCls.isInstance(guiData)) {
            return null;
        }
        Object side = sidedDataCls.getMethod("getSide").invoke(guiData);
        Object coverHolderCap = Class.forName("gregtech.api.capability.GregtechTileCapabilities")
                .getField("CAPABILITY_COVER_HOLDER").get(null);
        Class<?> capCls = Class.forName("net.minecraftforge.common.capabilities.Capability");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object coverHolder = te.getClass().getMethod("getCapability", capCls, enumFacingCls)
                .invoke(te, coverHolderCap, side);
        if (coverHolder == null) {
            coverHolder = te.getClass().getMethod("getCapability", capCls, enumFacingCls)
                    .invoke(te, coverHolderCap, null);
        }
        if (coverHolder == null) {
            return null;
        }
        Object cover = Class.forName("gregtech.api.cover.CoverableView")
                .getMethod("getCoverAtSide", enumFacingCls).invoke(coverHolder, side);
        Class<?> valveCls = Class.forName("meowmel.gtqtcore.common.covers.CoverPressureValve");
        if (cover == null || !valveCls.isInstance(cover)) {
            return null;
        }
        Object mode = invokeNoArg(cover, "getMode");
        String modeName = String.valueOf(mode);
        if (stageIndex == 2) {
            Class<?> pipeCls = Class.forName(
                    "meowmel.gtqtcore.common.pipelike.pressure.tile.TileEntityPressurePipe");
            return ("PRV".equals(modeName) && pipeCls.isInstance(te)) ? "CoverPressureValve[PRV,Pipe]" : null;
        }
        if (stageIndex == 3) {
            Class<?> gtteCls = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity");
            Object hostMte = gtteCls.isInstance(te) ? gtteCls.getMethod("getMetaTileEntity").invoke(te) : null;
            Class<?> gasTankCls = Class.forName("meowmel.gtqtcore.common.metatileentities.storage.MetaTileEntityGasTank");
            return ("ISOLATION".equals(modeName) && hostMte != null && gasTankCls.isInstance(hostMte))
                    ? "CoverPressureValve[ISOLATION,GasTank]" : null;
        }
        return null;
    }

    private static Object queryMtePressureContainer(Object mte) throws Exception {
        return invokeNoArg(mte, "getPressureContainer");
    }

    private static double queryPressure(Object container) throws Exception {
        return (Double) Class.forName("meowmel.gtqtcore.api.capability.IPressureContainer")
                .getMethod("getPressure").invoke(container);
    }

    private static double queryParticles(Object container) throws Exception {
        return (Double) Class.forName("meowmel.gtqtcore.api.capability.IPressureContainer")
                .getMethod("getParticles").invoke(container);
    }

    private static double queryVolume(Object container) throws Exception {
        return (Double) Class.forName("meowmel.gtqtcore.api.capability.IPressureContainer")
                .getMethod("getVolume").invoke(container);
    }

    private static void seedPressurePa(Object container, double pressurePa) throws Exception {
        double vol = queryVolume(container);
        Class.forName("meowmel.gtqtcore.api.capability.IPressureContainer")
                .getMethod("setParticles", double.class).invoke(container, pressurePa * vol);
    }

    private static double queryDomainParticles(Object mteA, Object mteB) throws Exception {
        return queryParticles(queryMtePressureContainer(mteA))
                + queryParticles(queryMtePressureContainer(mteB));
    }

    private static void openMui2Gui(Object player, Object mte) throws Exception {
        Class<?> factoryCls = Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory");
        Class<?> entityPlayerCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        factoryCls.getMethod("open", entityPlayerCls, mteCls).invoke(null, player, mte);
    }

    private static void openCoverMui2Gui(Object player, Object cover) throws Exception {
        Class<?> coverWithUiCls = Class.forName("gregtech.api.cover.CoverWithUI");
        Class<?> entityPlayerMpCls = Class.forName("net.minecraft.entity.player.EntityPlayerMP");
        coverWithUiCls.getMethod("openUI", entityPlayerMpCls).invoke(cover, player);
    }

    private static int sampleDistinctColors(BufferedImage img) {
        Set<Integer> colors = new HashSet<>();
        int stepX = Math.max(1, img.getWidth() / 64);
        int stepY = Math.max(1, img.getHeight() / 64);
        for (int y = 0; y < img.getHeight(); y += stepY) {
            for (int x = 0; x < img.getWidth(); x += stepX) {
                colors.add(img.getRGB(x, y) & 0xFFFFFF);
            }
        }
        return colors.size();
    }

    private boolean dismissGroovyWarningIfPresent(Class<?> mcCls, Object mc, Object gui, Object world, Object player)
            throws Exception {
        if (gui != null && gui.getClass().getName().equals("com.cleanroommc.groovyscript.compat.WarningScreen")
                && world == null && player == null && mcCls.getMethod("func_147114_u").invoke(mc) == null) {
            Field buttons = Class.forName("net.minecraft.client.gui.GuiScreen").getDeclaredField("field_146292_n");
            buttons.setAccessible(true);
            for (Object button : (List<?>) buttons.get(gui)) {
                if (button.getClass().getField("field_146127_k").getInt(button) == 0) {
                    gui.getClass().getMethod("func_146284_a", Class.forName("net.minecraft.client.gui.GuiButton"))
                            .invoke(gui, button);
                    return true;
                }
            }
        }
        return false;
    }

    private void handleClientDisconnectToMenu(Class<?> mcCls, Object mc, Object gui) throws Exception {
        if (clientClosingNetwork != null) {
            if ((Boolean) clientClosingNetwork.getClass().getMethod("func_150724_d").invoke(clientClosingNetwork)) {
                return;
            }
            if (++clientClosedTicks < 20) {
                return;
            }
            LOGGER.info("GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=" + clientClosedTicks);
            clientClosingNetwork = null;
            if (mcCls.getField("field_71441_e").get(mc) != null) {
                mcCls.getMethod("func_71403_a", Class.forName("net.minecraft.client.multiplayer.WorldClient"))
                        .invoke(mc, (Object) null);
            }
            Class<?> screenCls = Class.forName("net.minecraft.client.gui.GuiScreen");
            Object menu = Class.forName("net.minecraft.client.gui.GuiMainMenu").getConstructor().newInstance();
            mcCls.getMethod("func_147108_a", screenCls).invoke(mc, menu);
            return;
        }
        if (mcCls.getField("field_71441_e").get(mc) == null
                && Class.forName("net.minecraft.client.gui.GuiMainMenu").isInstance(gui)
                && ++clientMenuTicks >= 5) {
            clientFinished = true;
            LOGGER.info("GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=" + clientMenuTicks);
            mcCls.getMethod("func_71400_g").invoke(mc);
        }
    }
}
