package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

import gregtech.api.capability.IEnergyContainer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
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

@Mod(modid = "gtqt_p33b_probe", name = "GTQT P3.3-B Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P33bChamberSafetyProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p33b_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p33b.probe");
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

    private Object hipCooled;
    private Object hipCooledPressure;
    private Object hipCooledBed;
    private Object hipRecipe;
    private double hipRecipePressure;
    private double hipHatchMaxPa;
    private int hipPressureTier;
    private int hipEnergyTier;
    private boolean hipCooledVerified;
    private int hipCooledTicks;

    private Object hipOverdrive;
    private Object hipOverdrivePressure;
    private int hipOverdriveStage;
    private int hipOverdriveTicks;
    private int hipOverdriveProgressBeforeLock;
    private boolean hipOverdriveVerified;

    private Object czMv;
    private Object czMvPressure;
    private boolean czMvVerified;
    private int czMvTicks;

    private Object czHv;
    private Object czHvPressure;
    private boolean czHvVerified;
    private int czHvTicks;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P33B_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_P33B_PREFLIGHT_OK kernel=IsolatedChamberKernel hip=1525 cz=1524");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P33B_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class.forName("meowmel.gtqtcore.api.pressure.IsolatedChamberKernel")
                .getMethod("pressure", double.class, double.class, double.class);
        Class.forName("meowmel.gtqtcore.api.pressure.WallPressureEnvelope")
                .getMethod("haveCommonRange", Class.forName("[Lmeowmel.gtqtcore.api.pressure.WallPressureEnvelope;"));
        Class.forName("meowmel.gtqtcore.api.pressure.ChamberSafety").getMethod("damageLocked");
        Class.forName("meowmel.gtqtcore.common.nbt.IsolatedChamberCodec");

        Class<?> maps = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps");
        Object hipMap = maps.getField("HIP_COMPRESSOR_RECIPES").get(null);
        Object czMap = maps.getField("CZPULLER_RECIPES").get(null);
        Object pressProp = Class.forName("meowmel.gtqtcore.api.recipes.properties.PressureProperty")
                .getMethod("getInstance").invoke(null);
        Object tempProp = Class.forName("gregtech.api.recipes.properties.impl.TemperatureProperty")
                .getMethod("getInstance").invoke(null);
        double[] incP = (double[]) Class.forName("meowmel.gtqtcore.api.GTQTValues")
                .getField("IncreaseRecipesPressure").get(null);
        double[] detailP = (double[]) Class.forName("meowmel.gtqtcore.api.GTQTValues")
                .getField("increaseDetailP").get(null);
        long[] volts = (long[]) Class.forName("gregtech.api.GTValues").getField("V").get(null);
        double mvP = incP[2];
        double hvP = incP[3];

        hipRecipe = ProbeCommon.findLiveRecipe(hipMap, r -> {
            double p = ((Number) getRecipeProperty(r, pressProp, 101_325.0)).doubleValue();
            int dur = ((Number) invokeNoArg(r, "getDuration")).intValue();
            long eut = ((Number) invokeNoArg(r, "getEUt")).longValue();
            List<?> ins = (List<?>) invokeNoArg(r, "getInputs");
            List<?> fins = (List<?>) invokeNoArg(r, "getFluidInputs");
            return p >= incP[0] * 0.99 && p <= incP[4] * 1.01 && dur >= 400 && eut > 0 && eut <= volts[9]
                    && !ins.isEmpty() && fins.isEmpty();
        });
        hipRecipePressure = ((Number) getRecipeProperty(hipRecipe, pressProp, 101_325.0)).doubleValue();
        long hipEut = ((Number) invokeNoArg(hipRecipe, "getEUt")).longValue();
        hipPressureTier = -1;
        for (int t = 0; t < detailP.length; t++) {
            if (detailP[t] >= hipRecipePressure * 1.15) {
                hipPressureTier = t;
                hipHatchMaxPa = detailP[t];
                break;
            }
        }
        hipEnergyTier = -1;
        for (int t = 0; t < volts.length; t++) {
            if (volts[t] >= hipEut) {
                hipEnergyTier = t;
                break;
            }
        }
        if (hipPressureTier < 0 || hipEnergyTier < 0) {
            throw new IllegalStateException("Cannot match hatch tiers for HIP recipe p=" + hipRecipePressure + " eut=" + hipEut);
        }
        LOGGER.info(String.format(Locale.ROOT,
                "GTQT_P33B_HIP_RECIPE pMPa=%.2f hatchMaxMPa=%.2f pTier=%d eTier=%d eut=%d",
                hipRecipePressure / 1e6, hipHatchMaxPa / 1e6, hipPressureTier, hipEnergyTier, hipEut));
        ProbeCommon.findLiveRecipe(czMap, r -> {
            double p = ((Number) getRecipeProperty(r, pressProp, 101_325.0)).doubleValue();
            int t = ((Number) getRecipeProperty(r, tempProp, 0)).intValue();
            return t == 1784 && Math.abs(p - mvP) <= mvP * 0.01;
        });
        ProbeCommon.findLiveRecipe(czMap, r -> {
            double p = ((Number) getRecipeProperty(r, pressProp, 101_325.0)).doubleValue();
            int t = ((Number) getRecipeProperty(r, tempProp, 0)).intValue();
            return t == 2484 && Math.abs(p - hvP) <= hvP * 0.01;
        });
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
            if (!hipCooledVerified) stepHipCooledAssertions();
            if (!hipOverdriveVerified) stepHipOverdriveAssertions(world);
            if (!czMvVerified) stepCzMvAssertions();
            if (!czHvVerified) stepCzHvAssertions();

            boolean allDone = hipCooledVerified && hipOverdriveVerified && czMvVerified && czHvVerified;
            if (serverTicks > 650 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.3-B rigs: hipCooled=" + hipCooledVerified
                        + " hipOverdrive=" + hipOverdriveVerified + "(stage=" + hipOverdriveStage + ")"
                        + " czMv=" + czMvVerified + "(active=" + invokeNoArg(czMv, "isActive")
                        + ",muff=" + invokeNoArg(czMv, "isMufflerFaceFree")
                        + ",prog=" + invokeNoArg(invokeNoArg(czMv, "getRecipeMapWorkable"), "getProgress") + ")"
                        + " czHv=" + czHvVerified + "(active=" + invokeNoArg(czHv, "isActive")
                        + ",muff=" + invokeNoArg(czHv, "isMufflerFaceFree")
                        + ",iso=" + invokeNoArg(czHv, "isChamberIsolated")
                        + ",prog=" + invokeNoArg(invokeNoArg(czHv, "getRecipeMapWorkable"), "getProgress") + ")");
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_P33B_SERVER_RIG_OK tick=" + serverTicks);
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
        LOGGER.error("GTQT_P33B_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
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
        Object[] energyHatches = (Object[]) gtMtes.getField("ENERGY_INPUT_HATCH").get(null);
        Object[] itemInBuses = (Object[]) gtMtes.getField("ITEM_IMPORT_BUS").get(null);
        Object[] itemOutBuses = (Object[]) gtMtes.getField("ITEM_EXPORT_BUS").get(null);
        Object[] pressureHatches = (Object[]) coreMtes.getField("PRESSURE_HATCH").get(null);
        Object[] fluidInHatches = (Object[]) gtMtes.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidOutHatches = (Object[]) gtMtes.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object hipCasingState = getHipCasingState("COMPRESSOR_CASING");
        Object eglinState = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCZPuller")
                .getMethod("getCasingState").invoke(null);
        long worldTick = ((Number) invokeNoArg(world, "func_82737_E")).longValue();

        // --- Rig 1A: HIP + Horizontal Cold Buffer via INPUT_HEAT hatch touching COOLANT_DUCT_CASING ---
        int h1x = px - 20, h1y = baseY + 2, h1z = pz - 20;
        hipCooled = placeMetaTileEntity(world, ProbeCommon.newBlockPos(h1x, h1y, h1z),
                coreMtes.getField("HOT_ISOSTATIC_PRESSURIZATION_UNIT").get(null), north);
        creativeAutoBuild(player, hipCooled, Collections.singletonMap("heating_coil", 1));
        ProbeCommon.replaceWithAutoMaintenance(world, hipCooled);
        upgradeAbilityHatches(world, hipCooled,
                Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility").getField("IMPORT_ITEMS").get(null),
                itemInBuses[3]);
        upgradeAbilityHatches(world, hipCooled,
                Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility").getField("EXPORT_ITEMS").get(null),
                itemOutBuses[3]);
        ensureEnergyHatch(world, hipCooled, ProbeCommon.newBlockPos(h1x - 1, h1y, h1z), north, energyHatches[hipEnergyTier]);
        ensureHipPressureHatch(world, hipCooled, h1x, h1y, h1z, hipCasingState,
                pressureHatches[Math.max(0, hipPressureTier - 1)], west, east);
        invokeNoArg(hipCooled, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(hipCooled, "isStructureFormed")) {
            throw new IllegalStateException("Rig 1A HIP failed to form after hatch upgrade");
        }
        hipCooledPressure = invokeNoArg(hipCooled, "getPressureContainer");
        setPressureParticles(hipCooledPressure, hipHatchMaxPa);
        topUpControllerEnergy(hipCooled);
        loadRecipeItemsIntoController(hipCooled, hipRecipe, 4);

        // Locate outermost COOLANT_DUCT_CASING on Rig 1A HIP and build horizontal 5x5x5 Cold Buffer at by=dy+1 (y=4..8, clearing HIP y=3 shoulder)
        Object ductState = getHipCasingState("COOLANT_DUCT_CASING");
        Object outerDuct = findOutermostBlock(world, h1x - 10, h1y, h1z - 10, h1x + 10, h1y + 8, h1z + 10, ductState);
        int dx = (Integer) invokeNoArg(outerDuct, "func_177958_n");
        int dy = (Integer) invokeNoArg(outerDuct, "func_177956_o");
        int dz = (Integer) invokeNoArg(outerDuct, "func_177952_p");
        int stepX = dx < h1x ? -1 : 1;
        Object hatchFacing = stepX < 0 ? east : west;
        int bx = dx + 3 * stepX;
        int by = dy + 1;
        int bz = dz;
        Object steelState = getSolidSteelState();
        Object coldCoreState = getSteamCasingState("COLD_STORAGE_CORE");
        buildThermalStorageBox(world, bx, by, bz, steelState, coldCoreState);
        // Controller on north face center (bx, by, bz - 2) facing NORTH; warm INPUT_HEAT hatch at (dx + stepX, dy, dz) facing outerDuct!
        hipCooledBed = placeMetaTileEntity(world, ProbeCommon.newBlockPos(bx, by, bz - 2),
                coreMtes.getField("THERMAL_STORAGE").get(null), north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(dx + stepX, dy, dz), heatInHatches[2], hatchFacing);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(bx, by, bz + 2), fluidInHatches[1], south);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(bx + 2 * stepX, by, bz), fluidOutHatches[1],
                stepX < 0 ? west : east);
        seedStorageNbt(hipCooledBed, 7, -60_000.0, "DISCHARGE_ONLY", Math.max(0L, worldTick - 1L));
        invokeNoArg(hipCooledBed, "checkStructurePattern");
        invokeNoArg(hipCooled, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(hipCooledBed, "isStructureFormed") || !(Boolean) invokeNoArg(hipCooledBed, "isColdBuffer")) {
            throw new IllegalStateException("Rig 1A horizontal Cold Buffer failed to form next to HIP duct");
        }
        if (!(Boolean) invokeNoArg(hipCooled, "isStructureFormed")) {
            throw new IllegalStateException("Rig 1A HIP unformed after placing Cold Buffer");
        }

        // --- Rig 1B: HIP C-Grade Overdrive Lockout & Repairable Recovery ---
        int h2x = px + 18, h2y = baseY + 2, h2z = pz - 20;
        hipOverdrive = placeMetaTileEntity(world, ProbeCommon.newBlockPos(h2x, h2y, h2z),
                coreMtes.getField("HOT_ISOSTATIC_PRESSURIZATION_UNIT").get(null), north);
        creativeAutoBuild(player, hipOverdrive, Collections.singletonMap("heating_coil", 1));
        ProbeCommon.replaceWithAutoMaintenance(world, hipOverdrive);
        upgradeAbilityHatches(world, hipOverdrive,
                Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility").getField("IMPORT_ITEMS").get(null),
                itemInBuses[3]);
        upgradeAbilityHatches(world, hipOverdrive,
                Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility").getField("EXPORT_ITEMS").get(null),
                itemOutBuses[3]);
        ensureEnergyHatch(world, hipOverdrive, ProbeCommon.newBlockPos(h2x - 1, h2y, h2z), north, energyHatches[hipEnergyTier]);
        ensureHipPressureHatch(world, hipOverdrive, h2x, h2y, h2z, hipCasingState,
                pressureHatches[Math.max(0, hipPressureTier - 1)], west, east);
        invokeNoArg(hipOverdrive, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(hipOverdrive, "isStructureFormed")) {
            throw new IllegalStateException("Rig 1B HIP failed to form");
        }
        hipOverdrivePressure = invokeNoArg(hipOverdrive, "getPressureContainer");
        setPressureParticles(hipOverdrivePressure, hipHatchMaxPa);
        topUpControllerEnergy(hipOverdrive);
        loadRecipeItemsIntoController(hipOverdrive, hipRecipe, 4);

        // --- Rig 2A: CZ-MV (Legacy MV Silicon Boule 1784 K / 82 MPa -> isothermal Grade A) ---
        int c1x = px - 12, c1y = baseY + 2, c1z = pz + 10;
        czMv = placeMetaTileEntity(world, ProbeCommon.newBlockPos(c1x, c1y, c1z),
                coreMtes.getField("CZ_PULLER").get(null), north);
        creativeAutoBuild(player, czMv, Collections.singletonMap("heating_coil", 1));
        ProbeCommon.replaceWithAutoMaintenance(world, czMv);
        clearAboveMuffler(world, czMv);
        Object czMvBus = placeInOpenCzYSlot(world, czMv, c1x, c1y, c1z, eglinState, itemInBuses[3], west, east);
        upgradeAbilityHatches(world, czMv,
                Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility").getField("INPUT_ENERGY").get(null),
                energyHatches[2]);
        ensureCzPressureHatch(world, czMv, c1x, c1y, c1z, eglinState, pressureHatches[1], west, east);
        invokeNoArg(czMv, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(czMv, "isStructureFormed")) {
            throw new IllegalStateException("Rig 2A CZ-MV failed to form");
        }
        czMvPressure = invokeNoArg(czMv, "getPressureContainer");
        setPressureParticles(czMvPressure, 8.5e7);
        topUpControllerEnergy(czMv);
        Object czMap = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps").getField("CZPULLER_RECIPES").get(null);
        Object tempProp = Class.forName("gregtech.api.recipes.properties.impl.TemperatureProperty")
                .getMethod("getInstance").invoke(null);
        Object mvBouleRecipe = ProbeCommon.findLiveRecipe(czMap,
                r -> ((Number) getRecipeProperty(r, tempProp, 0)).intValue() == 1784);
        loadRecipeItemsIntoHandler(invokeNoArg(czMvBus, "getImportItems"), mvBouleRecipe, 1);

        // --- Rig 2B: CZ-HV (Coupled HV Phosphorus Boule 2484 K / 830 MPa -> isolated 0.25 L Grade B) ---
        int c2x = px + 10, c2y = baseY + 2, c2z = pz + 10;
        czHv = placeMetaTileEntity(world, ProbeCommon.newBlockPos(c2x, c2y, c2z),
                coreMtes.getField("CZ_PULLER").get(null), north);
        creativeAutoBuild(player, czHv, Collections.singletonMap("heating_coil", 2));
        ProbeCommon.replaceWithAutoMaintenance(world, czHv);
        clearAboveMuffler(world, czHv);
        Object czHvBus = placeInOpenCzYSlot(world, czHv, c2x, c2y, c2z, eglinState, itemInBuses[3], west, east);
        Object czHvFluid = placeInOpenCzYSlot(world, czHv, c2x, c2y, c2z, eglinState, fluidInHatches[3], west, east);
        upgradeAbilityHatches(world, czHv,
                Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility").getField("INPUT_ENERGY").get(null),
                energyHatches[3]);
        ensureCzPressureHatch(world, czHv, c2x, c2y, c2z, eglinState, pressureHatches[2], west, east);
        invokeNoArg(czHv, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(czHv, "isStructureFormed")) {
            throw new IllegalStateException("Rig 2B CZ-HV failed to form");
        }
        czHvPressure = invokeNoArg(czHv, "getPressureContainer");
        setPressureParticles(czHvPressure, 1.0e9);
        topUpControllerEnergy(czHv);
        Object hvBouleRecipe = ProbeCommon.findLiveRecipe(czMap,
                r -> ((Number) getRecipeProperty(r, tempProp, 0)).intValue() == 2484);
        loadRecipeItemsIntoHandler(invokeNoArg(czHvBus, "getImportItems"), hvBouleRecipe, 1);
        loadRecipeFluidsIntoTankList(invokeNoArg(czHvFluid, "getImportFluids"), hvBouleRecipe, 2);
    }

    private void maintainSupplies() throws Exception {
        if (hipCooled != null) topUpControllerEnergy(hipCooled);
        if (hipOverdrive != null) topUpControllerEnergy(hipOverdrive);
        if (czMv != null) topUpControllerEnergy(czMv);
        if (czHv != null) topUpControllerEnergy(czHv);
    }

    private void stepHipCooledAssertions() throws Exception {
        hipCooledTicks++;
        if (hipCooledTicks < 22) return;
        boolean active = (Boolean) invokeNoArg(hipCooled, "isActive");
        boolean isolated = (Boolean) invokeNoArg(hipCooled, "isChamberIsolated");
        double chamberP = (Double) invokeNoArg(hipCooled, "getChamberPressurePa");
        double gasK = (Double) invokeNoArg(hipCooled, "getChamberGasTempK");
        double wallK = (Double) invokeNoArg(hipCooled, "getChamberWallTempK");
        double coolHu = (Double) invokeNoArg(hipCooled, "getLastAcceptedCoolingHu");
        double hatchP = (Double) invokeNoArg(hipCooledPressure, "getPressure");
        if (active && isolated && chamberP >= hipRecipePressure * 0.94 && chamberP <= hipHatchMaxPa * 0.96
                && coolHu > 0.0 && coolHu <= 5.0001 && hatchP <= hipHatchMaxPa) {
            hipCooledVerified = true;
            LOGGER.info(String.format(Locale.ROOT,
                    "GTQT_P33B_HIP_COOLED_OK chamberMPa=%.2f gasK=%.2f wallK=%.2f coolHu=%.2f hatchMPa=%.2f",
                    chamberP / 1e6, gasK, wallK, coolHu, hatchP / 1e6));
        }
    }

    private void stepHipOverdriveAssertions(Object world) throws Exception {
        hipOverdriveTicks++;
        if (hipOverdriveStage == 0) {
            boolean active = (Boolean) invokeNoArg(hipOverdrive, "isActive");
            boolean isolated = (Boolean) invokeNoArg(hipOverdrive, "isChamberIsolated");
            if (!active || !isolated || hipOverdriveTicks < 25) return;
            Object workable = invokeNoArg(hipOverdrive, "getRecipeMapWorkable");
            hipOverdriveProgressBeforeLock = ((Number) invokeNoArg(workable, "getProgress")).intValue();
            if (hipOverdriveProgressBeforeLock < 10) return;
            setPressureParticles(hipOverdrivePressure, hipHatchMaxPa);
            seedChamberOverheat(hipOverdrive, 195.0, true);
            hipOverdriveStage = 1;
            hipOverdriveTicks = 0;
        } else if (hipOverdriveStage == 1) {
            setPressureParticles(hipOverdrivePressure, hipHatchMaxPa);
            boolean locked = (Boolean) invokeNoArg(hipOverdrive, "isSafetyLocked");
            int stress = ((Number) invokeNoArg(hipOverdrive, "getSafetyStressTicks")).intValue();
            if (!locked) {
                if (hipOverdriveTicks > 240) {
                    double wallK = (Double) invokeNoArg(hipOverdrive, "getChamberWallTempK");
                    double p = (Double) invokeNoArg(hipOverdrive, "getChamberPressurePa");
                    double maxP = (Double) invokeNoArg(hipOverdrive, "getChamberMaxPressurePa");
                    throw new IllegalStateException("Rig 1B HIP overdrive did not reach 200-tick lockout: stress="
                            + stress + " wallK=" + wallK + " P=" + p + " maxP=" + maxP);
                }
                return;
            }
            if (stress != 200) {
                throw new IllegalStateException("Expected stress==200 on lockout, got " + stress);
            }
            Object workable = invokeNoArg(hipOverdrive, "getRecipeMapWorkable");
            int progNow = ((Number) invokeNoArg(workable, "getProgress")).intValue();
            if (progNow < hipOverdriveProgressBeforeLock) {
                throw new IllegalStateException("Lockout lost recipe progress: before="
                        + hipOverdriveProgressBeforeLock + " now=" + progNow);
            }
            boolean prematureRepair = (Boolean) invokeNoArg(hipOverdrive, "repairSafetyLockout");
            if (prematureRepair) {
                throw new IllegalStateException("repairSafetyLockout succeeded while chamber was still unsafe");
            }
            setPressureParticles(hipOverdrivePressure, hipHatchMaxPa * 0.10);
            seedChamberWallCool(hipOverdrive, 50.0);
            hipOverdriveStage = 2;
            hipOverdriveTicks = 0;
        } else if (hipOverdriveStage == 2) {
            if (hipOverdriveTicks < 10) return;
            boolean repaired = (Boolean) invokeNoArg(hipOverdrive, "repairSafetyLockout");
            if (!repaired) {
                if (hipOverdriveTicks > 80) {
                    throw new IllegalStateException("HIP lockout did not become repairable after cooling & venting");
                }
                return;
            }
            boolean stillLocked = (Boolean) invokeNoArg(hipOverdrive, "isSafetyLocked");
            int stressAfter = (Integer) invokeNoArg(hipOverdrive, "getSafetyStressTicks");
            if (stillLocked || stressAfter != 0) {
                throw new IllegalStateException("HIP remained locked after repair: locked=" + stillLocked
                        + " stress=" + stressAfter);
            }
            hipOverdriveVerified = true;
            LOGGER.info("GTQT_P33B_HIP_OVERDRIVE_OK lockoutTicks=200 progressPreserved=true repaired=true");
        }
    }

    private void stepCzMvAssertions() throws Exception {
        czMvTicks++;
        if (czMvTicks < 30) return;
        boolean active = (Boolean) invokeNoArg(czMv, "isActive");
        boolean isolated = (Boolean) invokeNoArg(czMv, "isChamberIsolated");
        String grade = String.valueOf(invokeNoArg(czMv, "getChamberSafetyGrade"));
        Object workable = invokeNoArg(czMv, "getRecipeMapWorkable");
        int progress = (Integer) invokeNoArg(workable, "getProgress");
        double hatchP = (Double) invokeNoArg(czMvPressure, "getPressure");
        if (czMvTicks == 60 && !active) {
            LOGGER.warn("GTQT_P33B_CZ_MV_DIAG formed=" + invokeNoArg(czMv, "isStructureFormed")
                    + " temp=" + invokeNoArg(czMv, "getCurrentTemperature")
                    + " hatchP=" + hatchP
                    + " failure=" + invokeNoArg(workable, "getRecipeFailure"));
        }
        if (active && progress >= 10) {
            if (isolated || !"A".equals(grade) || hatchP > 1.0e8) {
                throw new IllegalStateException("CZ-MV silicon boule broke legacy isothermal path: isolated="
                        + isolated + " grade=" + grade + " hatchP=" + hatchP);
            }
            czMvVerified = true;
            LOGGER.info(String.format(Locale.ROOT,
                    "GTQT_P33B_CZ_MV_OK isolated=%s grade=%s progress=%d hatchMPa=%.2f",
                    isolated, grade, progress, hatchP / 1e6));
        }
    }

    private void stepCzHvAssertions() throws Exception {
        czHvTicks++;
        if (czHvTicks < 45) return;
        boolean active = (Boolean) invokeNoArg(czHv, "isActive");
        boolean isolated = (Boolean) invokeNoArg(czHv, "isChamberIsolated");
        String grade = String.valueOf(invokeNoArg(czHv, "getChamberSafetyGrade"));
        double chamberP = (Double) invokeNoArg(czHv, "getChamberPressurePa");
        double gasK = (Double) invokeNoArg(czHv, "getChamberGasTempK");
        double wallK = (Double) invokeNoArg(czHv, "getChamberWallTempK");
        int coilK = (Integer) invokeNoArg(czHv, "getCurrentTemperature");
        Object workable = invokeNoArg(czHv, "getRecipeMapWorkable");
        int progress = (Integer) invokeNoArg(workable, "getProgress");
        if (czHvTicks == 60 && !active) {
            LOGGER.warn("GTQT_P33B_CZ_HV_DIAG formed=" + invokeNoArg(czHv, "isStructureFormed")
                    + " temp=" + coilK
                    + " chamberP=" + chamberP
                    + " hatchP=" + invokeNoArg(czHvPressure, "getPressure")
                    + " failure=" + invokeNoArg(workable, "getRecipeFailure"));
        }
        if (active && isolated && progress >= 15) {
            if (!"B".equals(grade) || chamberP < 7.88e8 || chamberP > 9.0e8 || gasK >= 320.0 || wallK > 375.0
                    || coilK < 2484) {
                throw new IllegalStateException("CZ-HV coupled invariants failed: grade=" + grade
                        + " chamberP=" + chamberP + " gasK=" + gasK + " wallK=" + wallK + " coilK=" + coilK);
            }
            czHvVerified = true;
            LOGGER.info(String.format(Locale.ROOT,
                    "GTQT_P33B_CZ_HV_OK isolated=true grade=%s coilK=%d chamberMPa=%.2f gasK=%.2f wallK=%.2f",
                    grade, coilK, chamberP / 1e6, gasK, wallK));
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
            openMui2Gui(player, hipCooled);
        } else if (serverGuiStage == 1) {
            serverGuiStage = 2;
            openMui2Gui(player, czHv);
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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p33b user="
                            + player.getClass().getMethod("func_70005_c_").invoke(player));
                }
                if (screen != null) {
                    closeGui(mc);
                    return;
                }
                clientStage = 1;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.p33b.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityHotIsostaticPressurizationUnit");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) {
                        closeGui(mc);
                    }
                    if (stageTicks > 650) throw new IllegalStateException("Timed out waiting for HIP MUI2 GUI");
                    return;
                }
                guiOpenTicks++;
                if (guiOpenTicks == 10) {
                    scrollDisplayToBottom(mui);
                }
                if (guiOpenTicks < 18) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P33B",
                        new File(shotDir, "01_hip_coupled_cooled_mui2.png"), pos, s -> true)) {
                    failClient("Screenshot 01 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 2) {
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityCZPuller");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) {
                        closeGui(mc);
                    }
                    if (stageTicks > 250) throw new IllegalStateException("Timed out waiting for CZ-HV MUI2 GUI");
                    return;
                }
                guiOpenTicks++;
                if (guiOpenTicks == 10) {
                    scrollDisplayToBottom(mui);
                }
                if (guiOpenTicks < 18) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P33B",
                        new File(shotDir, "02_cz_hv_coupled_chamber_mui2.png"), pos, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                closeGui(mc);
                verifyGuideQtAutoUpdateAndValidation();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/pressure");
                clientStage = 3;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 3) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 120) throw new IllegalStateException("GuideScreen(gtqt/pressure) did not open");
                    return;
                }
                if (++guiOpenTicks < 18) return;
                if (!captureAnyGuiScreenshot("GTQT_P33B",
                        new File(shotDir, "03_guideqt_p33b_pressure.png"), guideScreenCls)) {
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
            LOGGER.error("GTQT_P33B_CLIENT_FAILED error=" + t, t);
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
        LOGGER.info("GTQT_P33B_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length + " warnings=0");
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
        LOGGER.error("GTQT_P33B_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void creativeAutoBuild(Object player, Object controller, Map<String, Integer> channels) throws Exception {
        Class<?> multiCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> orientCls = Class.forName("gregtech.api.pattern.StructureOrientation");
        Object orientation = orientCls.getMethod("fromController", multiCls).invoke(null, controller);
        Class<?> reqCls = Class.forName("gregtech.api.pattern.StructureOperationRequest");
        Object req = reqCls.getMethod("creativeBuild", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                multiCls, orientCls, Map.class).invoke(null, player, controller, orientation, channels);
        boolean built = (Boolean) controller.getClass().getMethod("autoBuildStructure", reqCls).invoke(controller, req);
        if (!built) {
            Object runtime = invokeNoArg(controller, "getStructureRuntime");
            if (runtime == null) throw new IllegalStateException("Null StructureRuntime for " + controller);
            runtime.getClass().getMethod("creativeBuildAllPieces", reqCls).invoke(runtime, req);
        }
        invokeNoArg(controller, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(controller, "isStructureFormed")) {
            throw new IllegalStateException("Creative auto-build did not form " + controller);
        }
    }

    private static void ensureHipPressureHatch(Object world, Object controller, int cx, int cy, int cz,
                                               Object casingState, Object hatchSample, Object west, Object east) throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object pKey = Class.forName("meowmel.gtqtcore.api.metatileentity.multiblock.GTQTMultiblockAbility")
                .getField("PRESSURE_CONTAINER").get(null);
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls).invoke(controller, pKey);
        if (!hatches.isEmpty()) {
            upgradeAbilityHatches(world, controller, pKey, hatchSample);
            return;
        }
        Method getState = world.getClass().getMethod("func_180495_p", Class.forName("net.minecraft.util.math.BlockPos"));
        for (int dz = 2; dz <= 4; dz++) {
            for (int dy = 2; dy <= 4; dy++) {
                for (int side : new int[] { -3, 3 }) {
                    Object pos = ProbeCommon.newBlockPos(cx + side, cy + dy, cz + dz);
                    if (casingState.equals(getState.invoke(world, pos))) {
                        placeMetaTileEntity(world, pos, hatchSample, side < 0 ? west : east);
                        invokeNoArg(controller, "checkStructurePattern");
                        return;
                    }
                }
            }
        }
        throw new IllegalStateException("No open HIP G-casing slot for pressure hatch");
    }

    private static Object placeInOpenCzYSlot(Object world, Object controller, int cx, int cy, int cz,
                                             Object casingState, Object hatchSample, Object west, Object east) throws Exception {
        Method getState = world.getClass().getMethod("func_180495_p", Class.forName("net.minecraft.util.math.BlockPos"));
        for (int dz = 1; dz <= 5; dz++) {
            for (int side : new int[] { -3, 3 }) {
                Object pos = ProbeCommon.newBlockPos(cx + side, cy, cz + dz);
                if (casingState.equals(getState.invoke(world, pos))) {
                    Object placed = placeMetaTileEntity(world, pos, hatchSample, side < 0 ? west : east);
                    invokeNoArg(controller, "checkStructurePattern");
                    return placed;
                }
            }
        }
        for (int dz = 0; dz <= 6; dz++) {
            for (int dx = -2; dx <= 2; dx++) {
                Object pos = ProbeCommon.newBlockPos(cx + dx, cy - 1, cz + dz);
                if (casingState.equals(getState.invoke(world, pos))) {
                    Object placed = placeMetaTileEntity(world, pos, hatchSample, west);
                    invokeNoArg(controller, "checkStructurePattern");
                    return placed;
                }
            }
        }
        throw new IllegalStateException("No open CZ Y-casing slot for hatch " + hatchSample);
    }

    private static void ensureCzPressureHatch(Object world, Object controller, int cx, int cy, int cz,
                                              Object casingState, Object hatchSample, Object west, Object east) throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object pKey = Class.forName("meowmel.gtqtcore.api.metatileentity.multiblock.GTQTMultiblockAbility")
                .getField("PRESSURE_CONTAINER").get(null);
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls).invoke(controller, pKey);
        if (!hatches.isEmpty()) {
            upgradeAbilityHatches(world, controller, pKey, hatchSample);
            return;
        }
        placeInOpenCzYSlot(world, controller, cx, cy, cz, casingState, hatchSample, west, east);
    }

    private static void ensureEnergyHatch(Object world, Object controller, Object fallbackPos, Object fallbackFacing,
                                          Object energySample) throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object energyKey = abilityCls.getField("INPUT_ENERGY").get(null);
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls).invoke(controller, energyKey);
        if (hatches.isEmpty()) {
            placeMetaTileEntity(world, fallbackPos, energySample, fallbackFacing);
            invokeNoArg(controller, "checkStructurePattern");
        } else {
            upgradeAbilityHatches(world, controller, energyKey, energySample);
        }
    }

    private static Object getHipCasingState(String variantName) throws Exception {
        Object block = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("HIP_CASING").get(null);
        Class<?> enumCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockHIPCasing$CasingType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object variant = Enum.valueOf((Class<? extends Enum>) enumCls, variantName);
        return block.getClass().getMethod("getState", strSer).invoke(block, variant);
    }

    private static void upgradeAbilityHatches(Object world, Object controller, Object abilityKey, Object replacementSample)
            throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls).invoke(controller, abilityKey);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Method getOwner = base.getMethod("getAbilityOwner", Object.class);
        Method replace = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls);
        List<Object> owners = new java.util.ArrayList<>();
        for (Object h : hatches) {
            Object owner = mteCls.isInstance(h) ? h : getOwner.invoke(controller, h);
            if (owner != null && !owners.contains(owner)) owners.add(owner);
        }
        if (owners.isEmpty()) throw new IllegalStateException("No owners for ability " + abilityKey);
        for (Object owner : owners) {
            Object pos = invokeNoArg(owner, "getPos");
            Object front = invokeNoArg(owner, "getFrontFacing");
            Object holder = ProbeCommon.getTileEntity(world, pos);
            Object placed = replace.invoke(holder, replacementSample);
            mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, front);
        }
        invokeNoArg(controller, "checkStructurePattern");
    }

    private static void clearAboveMuffler(Object world, Object controller) throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object muffKey = abilityCls.getField("MUFFLER_HATCH").get(null);
        Collection<?> muffs = (Collection<?>) base.getMethod("getAbilities", abilityCls).invoke(controller, muffKey);
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        Object airState = invokeNoArg(air, "func_176223_P");
        Object up = facingByName(ProbeCommon.enumFacings(), "UP");
        for (Object m : muffs) {
            mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(m, up);
            Object pos = invokeNoArg(m, "getPos");
            setBlockState(world, ProbeCommon.offset(pos, up), airState);
        }
    }

    private static Object findOutermostBlock(Object world, int x0, int y0, int z0, int x1, int y1, int z1,
                                             Object targetState) throws Exception {
        Method getState = world.getClass().getMethod("func_180495_p", Class.forName("net.minecraft.util.math.BlockPos"));
        Object best = null;
        int bestY = -1;
        int bestDist = -1;
        int midX = (x0 + x1) / 2;
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    Object pos = ProbeCommon.newBlockPos(x, y, z);
                    if (targetState.equals(getState.invoke(world, pos))) {
                        int dist = Math.abs(x - midX);
                        if (y > bestY || (y == bestY && dist > bestDist)) {
                            best = pos;
                            bestY = y;
                            bestDist = dist;
                        }
                    }
                }
            }
        }
        if (best == null) throw new IllegalStateException("Could not find COOLANT_DUCT_CASING around HIP");
        return best;
    }

    private static void buildThermalStorageBox(Object world, int cx, int cy, int cz, Object steelState, Object coreState)
            throws Exception {
        for (int z = -2; z <= 2; z++) {
            for (int y = -2; y <= 2; y++) {
                for (int x = -2; x <= 2; x++) {
                    if (x == 0 && y == 0 && z == -2) continue;
                    boolean interior = Math.abs(x) <= 1 && Math.abs(y) <= 1 && Math.abs(z) <= 1;
                    setBlockState(world, ProbeCommon.newBlockPos(cx + x, cy + y, cz + z),
                            interior ? coreState : steelState);
                }
            }
        }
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

    private static void seedChamberOverheat(Object hip, double wallRiseK, boolean overdrive) throws Exception {
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object root = hip.getClass().getMethod("writeToNBT", nbtCls)
                .invoke(hip, nbtCls.getConstructor().newInstance());
        Object chamber = nbtCls.getMethod("func_74775_l", String.class).invoke(root, "IsolatedChamber");
        nbtCls.getMethod("func_74780_a", String.class, double.class).invoke(chamber, "WallRiseK", wallRiseK);
        nbtCls.getMethod("func_74757_a", String.class, boolean.class).invoke(chamber, "Overdrive", overdrive);
        hip.getClass().getMethod("readFromNBT", nbtCls).invoke(hip, root);
    }

    private static void seedChamberWallCool(Object hip, double wallRiseK) throws Exception {
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object root = hip.getClass().getMethod("writeToNBT", nbtCls)
                .invoke(hip, nbtCls.getConstructor().newInstance());
        Object chamber = nbtCls.getMethod("func_74775_l", String.class).invoke(root, "IsolatedChamber");
        nbtCls.getMethod("func_74780_a", String.class, double.class).invoke(chamber, "WallRiseK", wallRiseK);
        nbtCls.getMethod("func_74757_a", String.class, boolean.class).invoke(chamber, "Overdrive", false);
        hip.getClass().getMethod("readFromNBT", nbtCls).invoke(hip, root);
    }

    private static void setPressureParticles(Object pressureContainer, double particles) throws Exception {
        pressureContainer.getClass().getMethod("setParticles", double.class).invoke(pressureContainer, particles);
    }

    private static void topUpControllerEnergy(Object controller) throws Exception {
        IEnergyContainer energy = (IEnergyContainer) invokeNoArg(controller, "getEnergyContainer");
        long missing = energy.getEnergyCapacity() - energy.getEnergyStored();
        if (missing > 0) energy.changeEnergy(missing);
    }

    private static void loadRecipeItemsIntoController(Object controller, Object recipe, int batches) throws Exception {
        loadRecipeItemsIntoHandler(invokeNoArg(controller, "getInputInventory"), recipe, batches);
    }

    private static void loadRecipeItemsIntoHandler(Object inv, Object recipe, int batches) throws Exception {
        int slots = ((Number) invokeNoArg(inv, "getSlots")).intValue();
        Method setStack = inv.getClass().getMethod("setStackInSlot", int.class, Class.forName("net.minecraft.item.ItemStack"));
        List<?> inputs = (List<?>) invokeNoArg(recipe, "getInputs");
        int slot = 0;
        for (Object in : inputs) {
            Object[] choices = (Object[]) invokeNoArg(in, "getInputStacks");
            if (choices == null || choices.length == 0) continue;
            int amount = ((Number) invokeNoArg(in, "getAmount")).intValue();
            boolean nonConsumable = (Boolean) invokeNoArg(in, "isNonConsumable");
            int need = nonConsumable ? Math.max(1, amount) : amount * batches;
            int maxStack = ((Number) invokeNoArg(choices[0], "func_77976_d")).intValue();
            while (need > 0 && slot < slots) {
                int take = Math.min(need, maxStack);
                setStack.invoke(inv, slot++, ProbeCommon.copyItemStack(choices[0], take));
                need -= take;
            }
        }
    }

    private static void loadRecipeFluidsIntoTankList(Object fluids, Object recipe, int batches) throws Exception {
        int tankCount = ((Number) invokeNoArg(fluids, "getTanks")).intValue();
        List<?> finputs = (List<?>) invokeNoArg(recipe, "getFluidInputs");
        Method getTankAt = fluids.getClass().getMethod("getTankAt", int.class);
        for (Object fin : finputs) {
            FluidStack fs = (FluidStack) invokeNoArg(fin, "getInputFluidStack");
            if (fs == null) continue;
            IFluidTank best = null;
            for (int i = 0; i < tankCount; i++) {
                IFluidTank t = (IFluidTank) getTankAt.invoke(fluids, i);
                if (t.getFluidAmount() == 0 && (best == null || t.getCapacity() > best.getCapacity())) {
                    best = t;
                }
            }
            if (best == null) throw new IllegalStateException("No empty fluid tank for " + fs);
            int want = Math.min(best.getCapacity(), fs.amount * batches);
            ProbeCommon.setTankFluid(best, new FluidStack(fs, want));
        }
    }

    private static Object getRecipeProperty(Object recipe, Object property, Object defaultVal) throws Exception {
        return recipe.getClass().getMethod("getProperty",
                Class.forName("gregtech.api.recipes.properties.RecipeProperty"), Object.class)
                .invoke(recipe, property, defaultVal);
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

    private static boolean isPosMuiScreen(Object screen, Object mui) throws Exception {
        if (screen == null || mui == null) return false;
        if (!Class.forName("com.cleanroommc.modularui.api.IMuiScreen").isInstance(screen)) return false;
        Object container = mui.getClass().getMethod("getContainer").invoke(mui);
        if (container == null) return false;
        Object data = container.getClass().getMethod("getGuiData").invoke(container);
        return Class.forName("com.cleanroommc.modularui.factory.PosGuiData").isInstance(data);
    }

    private static Object findOpenControllerPos(Object world, Object screen, Object mui, String expectedSimpleName)
            throws Exception {
        if (!isPosMuiScreen(screen, mui)) return null;
        Object container = mui.getClass().getMethod("getContainer").invoke(mui);
        Object data = container.getClass().getMethod("getGuiData").invoke(container);
        Object pos = Class.forName("com.cleanroommc.modularui.factory.PosGuiData").getMethod("getBlockPos").invoke(data);
        if (pos == null) return null;
        Object te = ProbeCommon.getTileEntity(world, pos);
        if (te == null || !Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity").isInstance(te)) {
            return null;
        }
        Object mte = ProbeCommon.getMetaTileEntity(te);
        if (mte == null || !expectedSimpleName.equals(mte.getClass().getSimpleName())) return null;
        return pos;
    }

    private static void scrollDisplayToBottom(Object mui) throws Exception {
        Object panel = mui.getClass().getMethod("getMainPanel").invoke(mui);
        if (panel == null) return;
        Class<?> scrollTextCls = Class.forName("gregtech.common.mui.widget.ScrollableTextWidget");
        Class<?> scrollAreaCls = Class.forName("com.cleanroommc.modularui.widget.scroll.ScrollArea");
        scrollWidgetRecursive(panel, scrollTextCls, scrollAreaCls);
    }

    private static void scrollWidgetRecursive(Object widget, Class<?> scrollTextCls, Class<?> scrollAreaCls)
            throws Exception {
        if (scrollTextCls.isInstance(widget)) {
            Object area = widget.getClass().getMethod("getScrollArea").invoke(widget);
            Object scrollY = area.getClass().getMethod("getScrollY").invoke(area);
            if (scrollY != null) {
                scrollY.getClass().getMethod("scrollTo", scrollAreaCls, int.class).invoke(scrollY, area, 10_000);
                scrollY.getClass().getMethod("clamp", scrollAreaCls).invoke(scrollY, area);
            }
        }
        List<?> children = (List<?>) widget.getClass().getMethod("getChildren").invoke(widget);
        if (children == null) return;
        for (Object child : children) {
            if (child != null) scrollWidgetRecursive(child, scrollTextCls, scrollAreaCls);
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
}
