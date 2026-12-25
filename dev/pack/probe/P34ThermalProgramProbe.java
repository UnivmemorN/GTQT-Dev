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

@Mod(modid = "gtqt_p34_probe", name = "GTQT P3.4 Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P34ThermalProgramProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p34_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p34.probe");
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

    private Object tsHotRecipe;
    private Object hssgColdRecipe;

    private Object sharedBed;
    private Object hipHot;
    private Object hipHotPressure;
    private boolean hipHotSawStage2;
    private boolean hipHotSawStage3;
    private boolean hipHotSawStage4;
    private boolean hipHotVerified;

    private Object hipDeliver;
    private Object hipDeliverPressure;
    private int hipDeliverHoldTicks;
    private boolean hipDeliverUnblocked;
    private boolean hipDeliverVerified;

    private Object hipRework;
    private Object hipReworkPressure;
    private Object reworkBed;
    private int hipReworkStage;
    private int hipReworkTicks;
    private boolean hipReworkVerified;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private Object shot1Pos;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P34_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_P34_PREFLIGHT_OK programs=4 hip=1525 legacyMapsIntact=true");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P34_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class<?> progCls = Class.forName("meowmel.gtqtcore.api.heat.ThermalProgram");
        progCls.getMethod("resolve", String.class, int.class);
        Class.forName("meowmel.gtqtcore.api.heat.ThermalProgramEngine").getMethod("phase");
        Object prop = Class.forName("meowmel.gtqtcore.api.recipes.properties.ThermalProgramProperty")
                .getMethod("getInstance").invoke(null);
        Class.forName("meowmel.gtqtcore.common.nbt.ThermalProgramCodec");

        Class<?> coreMaps = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps");
        Object treatMap = coreMaps.getField("HIP_HEAT_TREATMENT_RECIPES").get(null);
        Object hipMap = coreMaps.getField("HIP_COMPRESSOR_RECIPES").get(null);
        Collection<?> treatRecipes = (Collection<?>) invokeNoArg(treatMap, "getRecipeList");
        if (treatRecipes.size() != 4) {
            throw new IllegalStateException("Expected 4 HIP_HEAT_TREATMENT_RECIPES, got " + treatRecipes.size());
        }
        ProbeCommon.findLiveRecipe(treatMap, r -> "gtqtcore:tungsten_steel_gear".equals(programIdOf(r, prop)));
        tsHotRecipe = ProbeCommon.findLiveRecipe(treatMap,
                r -> "gtqtcore:tungsten_steel_hot_gear".equals(programIdOf(r, prop)));
        hssgColdRecipe = ProbeCommon.findLiveRecipe(treatMap,
                r -> "gtqtcore:hssg_gear".equals(programIdOf(r, prop)));
        ProbeCommon.findLiveRecipe(treatMap, r -> "gtqtcore:hssg_hot_gear".equals(programIdOf(r, prop)));

        if (((Collection<?>) invokeNoArg(hipMap, "getRecipeList")).isEmpty()) {
            throw new IllegalStateException("HIP_COMPRESSOR_RECIPES unexpectedly empty");
        }
        Class<?> gtMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        if (((Collection<?>) invokeNoArg(gtMaps.getField("VACUUM_RECIPES").get(null), "getRecipeList")).isEmpty()) {
            throw new IllegalStateException("VACUUM_RECIPES unexpectedly empty");
        }
        if (((Collection<?>) invokeNoArg(gtMaps.getField("BATH_CONDENSER_RECIPES").get(null), "getRecipeList")).isEmpty()) {
            throw new IllegalStateException("BATH_CONDENSER_RECIPES unexpectedly empty");
        }
    }

    private static String programIdOf(Object recipe, Object prop) throws Exception {
        Object program = getRecipeProperty(recipe, prop, null);
        return program == null ? null : String.valueOf(program.getClass().getField("id").get(program));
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
            if (!hipHotVerified) stepHipHotAssertions();
            if (!hipDeliverVerified) stepHipDeliverAssertions();
            if (!hipReworkVerified) stepHipReworkAssertions();

            boolean allDone = hipHotVerified && hipDeliverVerified && hipReworkVerified;
            if (serverTicks > 850 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.4 rigs: hot=" + hipHotVerified
                        + "(phase=" + invokeNoArg(hipHot, "getThermalProgramPhase")
                        + ",stage=" + invokeNoArg(hipHot, "getThermalProgramStage")
                        + ",temp=" + invokeNoArg(hipHot, "getWorkpieceTempK")
                        + ",cold=" + invokeNoArg(hipHot, "getPrepaidColdHu")
                        + ",p=" + invokeNoArg(hipHot, "getChamberPressurePa") + ")"
                        + " deliver=" + hipDeliverVerified
                        + "(phase=" + invokeNoArg(hipDeliver, "getThermalProgramPhase")
                        + ",stage=" + invokeNoArg(hipDeliver, "getThermalProgramStage")
                        + ",cold=" + invokeNoArg(hipDeliver, "getPrepaidColdHu") + ")"
                        + " rework=" + hipReworkVerified
                        + "(stage=" + hipReworkStage
                        + ",phase=" + invokeNoArg(hipRework, "getThermalProgramPhase")
                        + ",reworks=" + invokeNoArg(hipRework, "getReworkCount") + ")");
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_P34_SERVER_RIG_OK tick=" + serverTicks);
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
        LOGGER.error("GTQT_P34_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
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
        Object hipSample = coreMtes.getField("HOT_ISOSTATIC_PRESSURIZATION_UNIT").get(null);
        Object storageSample = coreMtes.getField("THERMAL_STORAGE").get(null);
        Object hipCasingState = getHipCasingState("COMPRESSOR_CASING");
        Object ductState = getHipCasingState("COOLANT_DUCT_CASING");
        Object steelState = getSolidSteelState();
        Object coldCoreState = getSteamCasingState("COLD_STORAGE_CORE");
        long worldTick = ((Number) invokeNoArg(world, "func_82737_E")).longValue();

        int h1x = px - 4, h1y = baseY + 2, h1z = pz - 20;
        clearAirVolume(world, px - 48, h1y - 1, pz - 36, px + 48, h1y + 12, pz);
        hipHot = buildHip(world, player, "hipHot", h1x, h1y, h1z, north, hipSample, hipCasingState,
                itemInBuses[3], itemOutBuses[3], energyHatches[4], pressureHatches[0], west, east);
        Object duct1 = findOutermostBlock(world, h1x - 10, h1y, h1z - 10, h1x + 10, h1y + 8, h1z + 10, ductState);
        int dx = (Integer) invokeNoArg(duct1, "func_177958_n");
        int dy = (Integer) invokeNoArg(duct1, "func_177956_o");
        int dz = (Integer) invokeNoArg(duct1, "func_177952_p");
        int stepX = dx < h1x ? -1 : 1;
        int stepZ = dz < h1z ? -1 : 1;

        int h2x = dx + 12 * stepX, h2y = h1y, h2z = dz + 3 * stepZ;
        hipDeliver = buildHip(world, player, "hipDeliver", h2x, h2y, h2z, south, hipSample, hipCasingState,
                itemInBuses[3], itemOutBuses[3], energyHatches[5], pressureHatches[0], west, east);
        Method getState = world.getClass().getMethod("func_180495_p", Class.forName("net.minecraft.util.math.BlockPos"));
        if (!ductState.equals(getState.invoke(world, ProbeCommon.newBlockPos(dx + 6 * stepX, dy, dz)))) {
            throw new IllegalStateException("hipDeliver COOLANT_DUCT_CASING not aligned against shared Cold Buffer");
        }

        // Shared AUTO Cold Buffer placed between both HIPs' outward C ducts after both form.
        int bx = dx + 3 * stepX, by = dy + 1, bz = dz;
        buildThermalStorageBox(world, bx, by, bz, steelState, coldCoreState);
        sharedBed = placeMetaTileEntity(world, ProbeCommon.newBlockPos(bx, by, bz - 2), storageSample, north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(dx + stepX, dy, dz), heatInHatches[1],
                stepX < 0 ? east : west);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(dx + 5 * stepX, dy, dz), heatInHatches[1],
                stepX < 0 ? west : east);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(bx - 1, by, bz + 2), fluidInHatches[1], south);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(bx + 1, by, bz + 2), fluidOutHatches[1], south);
        seedStorageNbt(sharedBed, 7, -120_000.0, "AUTO", Math.max(0L, worldTick - 1L));
        invokeNoArg(sharedBed, "checkStructurePattern");
        invokeNoArg(hipHot, "checkStructurePattern");
        invokeNoArg(hipDeliver, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(sharedBed, "isStructureFormed") || !(Boolean) invokeNoArg(sharedBed, "isColdBuffer")) {
            throw new IllegalStateException("Shared Cold Buffer failed to form");
        }
        if (!(Boolean) invokeNoArg(hipHot, "isStructureFormed") || !(Boolean) invokeNoArg(hipDeliver, "isStructureFormed")) {
            throw new IllegalStateException("Shared-bed HIP rigs unformed");
        }

        setMode2(hipHot);
        hipHotPressure = invokeNoArg(hipHot, "getPressureContainer");
        setPressureParticles(hipHotPressure, 1.0e7);
        topUpControllerEnergy(hipHot);
        loadRecipeItemsIntoController(hipHot, tsHotRecipe, 2);

        setMode2(hipDeliver);
        hipDeliverPressure = invokeNoArg(hipDeliver, "getPressureContainer");
        setPressureParticles(hipDeliverPressure, 1.0e7);
        topUpControllerEnergy(hipDeliver);
        fillOutputInventoryWithStone(hipDeliver);
        loadRecipeItemsIntoController(hipDeliver, hssgColdRecipe, 1);

        int h3x = h1x - 24 * stepX, h3y = baseY + 2, h3z = h1z;
        hipRework = buildHip(world, player, "hipRework", h3x, h3y, h3z, north, hipSample, hipCasingState,
                itemInBuses[3], itemOutBuses[3], energyHatches[4], pressureHatches[0], west, east);
        Object duct3 = findOutermostBlock(world, h3x - 10, h3y, h3z - 10, h3x + 10, h3y + 8, h3z + 10, ductState);
        int d3x = (Integer) invokeNoArg(duct3, "func_177958_n");
        int d3y = (Integer) invokeNoArg(duct3, "func_177956_o");
        int d3z = (Integer) invokeNoArg(duct3, "func_177952_p");
        int step3X = d3x < h3x ? -1 : 1;
        int b3x = d3x + 3 * step3X, b3y = d3y + 1, b3z = d3z;
        buildThermalStorageBox(world, b3x, b3y, b3z, steelState, coldCoreState);
        reworkBed = placeMetaTileEntity(world, ProbeCommon.newBlockPos(b3x, b3y, b3z - 2), storageSample, north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(d3x + step3X, d3y, d3z), heatInHatches[1],
                step3X < 0 ? east : west);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(b3x - 1, b3y, b3z + 2), fluidInHatches[1], south);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(b3x + 1, b3y, b3z + 2), fluidOutHatches[1], south);
        seedStorageNbt(reworkBed, 7, -120_000.0, "AUTO", Math.max(0L, worldTick - 1L));
        invokeNoArg(reworkBed, "checkStructurePattern");
        invokeNoArg(hipRework, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(reworkBed, "isStructureFormed") || !(Boolean) invokeNoArg(hipRework, "isStructureFormed")) {
            throw new IllegalStateException("Rework rig failed to form");
        }
        setMode2(hipRework);
        hipReworkPressure = invokeNoArg(hipRework, "getPressureContainer");
        setPressureParticles(hipReworkPressure, 1.0e7);
        topUpControllerEnergy(hipRework);
        loadRecipeItemsIntoController(hipRework, tsHotRecipe, 1);
    }

    private static void clearAirVolume(Object world, int x0, int y0, int z0, int x1, int y1, int z1) throws Exception {
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        Object airState = invokeNoArg(air, "func_176223_P");
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    setBlockState(world, ProbeCommon.newBlockPos(x, y, z), airState);
                }
            }
        }
    }

    private Object buildHip(Object world, Object player, String label, int x, int y, int z, Object facing, Object hipSample,
                            Object hipCasingState, Object itemIn, Object itemOut, Object energySample,
                            Object pressureSample, Object west, Object east) throws Exception {
        Object hip = placeMetaTileEntity(world, ProbeCommon.newBlockPos(x, y, z), hipSample, facing);
        creativeAutoBuild(player, hip, label, Collections.singletonMap("heating_coil", 1));
        ProbeCommon.replaceWithAutoMaintenance(world, hip);
        Class<?> ab = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        upgradeAbilityHatches(world, hip, ab.getField("IMPORT_ITEMS").get(null), itemIn);
        upgradeAbilityHatches(world, hip, ab.getField("EXPORT_ITEMS").get(null), itemOut);
        ensureEnergyHatch(world, hip, ProbeCommon.newBlockPos(x - 1, y, z), facing, energySample);
        ensureHipPressureHatch(world, hip, x, y, z, hipCasingState, pressureSample, west, east);
        invokeNoArg(hip, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(hip, "isStructureFormed")) {
            throw new IllegalStateException("HIP failed to form at " + x + "," + y + "," + z);
        }
        return hip;
    }

    private static void setMode2(Object hip) throws Exception {
        hip.getClass().getMethod("setRecipeMapIndex", int.class).invoke(hip, 2);
        if (!(Boolean) invokeNoArg(hip, "isThermalProgramMode")) {
            throw new IllegalStateException("Failed to switch HIP to mode 2");
        }
    }

    private void maintainSupplies() throws Exception {
        if (hipHot != null) {
            topUpControllerEnergy(hipHot);
            setPressureParticles(hipHotPressure, 1.0e7);
        }
        if (hipDeliver != null) {
            topUpControllerEnergy(hipDeliver);
            setPressureParticles(hipDeliverPressure, 1.0e7);
        }
        if (hipRework != null) {
            setPressureParticles(hipReworkPressure, 1.0e7);
            if (hipReworkStage != 1) {
                topUpControllerEnergy(hipRework);
            } else {
                drainControllerEnergy(hipRework);
            }
        }
    }

    private void stepHipHotAssertions() throws Exception {
        String phase = String.valueOf(invokeNoArg(hipHot, "getThermalProgramPhase"));
        int stage = (Integer) invokeNoArg(hipHot, "getThermalProgramStage");
        if ("RUNNING".equals(phase)) {
            if (stage == 2) {
                if (!hipHotSawStage2) {
                    hipHot.getClass().getMethod("setRecipeMapIndex", int.class).invoke(hipHot, 0);
                    if (!(Boolean) invokeNoArg(hipHot, "isThermalProgramMode")) {
                        throw new IllegalStateException("Mode switch succeeded while hipHot was running");
                    }
                    if (!(Boolean) invokeNoArg(hipHot, "isThermalProgramHotCharged")) {
                        throw new IllegalStateException("Expected hotCharged=true on tungsten_steel_hot");
                    }
                }
                hipHotSawStage2 = true;
            } else if (stage == 3) {
                hipHotSawStage3 = true;
            } else if (stage == 4) {
                hipHotSawStage4 = true;
            }
        }
        int gears = countItemOutputs(hipHot);
        if (gears >= 1) {
            if (!hipHotSawStage2 || !hipHotSawStage3 || !hipHotSawStage4) {
                throw new IllegalStateException("hipHot skipped stages: s2=" + hipHotSawStage2
                        + " s3=" + hipHotSawStage3 + " s4=" + hipHotSawStage4);
            }
            double supplyP = (Double) invokeNoArg(hipHotPressure, "getPressure");
            double bedHu = (Double) invokeNoArg(sharedBed, "getStoredHeatHu");
            hipHotVerified = true;
            LOGGER.info(String.format(Locale.ROOT,
                    "GTQT_P34_HIP_HOT_COMPLETE_OK gears=%d supplyMPa=%.2f sharedBedHu=%.1f",
                    gears, supplyP / 1e6, bedHu));
        }
    }

    private void stepHipDeliverAssertions() throws Exception {
        String phase = String.valueOf(invokeNoArg(hipDeliver, "getThermalProgramPhase"));
        boolean pending = (Boolean) invokeNoArg(hipDeliver, "hasPendingProgramOutputs");
        if (!hipDeliverUnblocked) {
            if ("DELIVERING".equals(phase) && pending) {
                if (hipDeliverHoldTicks == 0) {
                    hipDeliver.getClass().getMethod("setRecipeMapIndex", int.class).invoke(hipDeliver, 0);
                    if (!(Boolean) invokeNoArg(hipDeliver, "isThermalProgramMode")) {
                        throw new IllegalStateException("Mode switch succeeded during DELIVERING");
                    }
                }
                if (++hipDeliverHoldTicks >= 12) {
                    clearOutputSlot0(hipDeliver);
                    hipDeliverUnblocked = true;
                }
            }
            return;
        }
        if ("IDLE".equals(phase) && !pending) {
            Object slot0 = getOutputSlot0(hipDeliver);
            if (ProbeCommon.isEmptyStack(slot0) || ((Number) invokeNoArg(slot0, "func_190916_E")).intValue() != 1) {
                throw new IllegalStateException("Expected 1 delivered HSSG gear in slot 0 after unblocking, got " + slot0);
            }
            hipDeliverVerified = true;
            LOGGER.info("GTQT_P34_HIP_DELIVERING_OK holdTicks=" + hipDeliverHoldTicks + " delivered=1 modeLocked=true");
        }
    }

    private void stepHipReworkAssertions() throws Exception {
        hipReworkTicks++;
        String phase = String.valueOf(invokeNoArg(hipRework, "getThermalProgramPhase"));
        int stage = (Integer) invokeNoArg(hipRework, "getThermalProgramStage");
        if (hipReworkStage == 0) {
            int hold = (Integer) invokeNoArg(hipRework, "getThermalHoldTicks");
            double cold = (Double) invokeNoArg(hipRework, "getPrepaidColdHu");
            if ("RUNNING".equals(phase) && stage == 2 && hold >= 5 && cold >= 14_960.0) {
                hipReworkStage = 1;
                hipReworkTicks = 0;
                drainControllerEnergy(hipRework);
            }
        } else if (hipReworkStage == 1) {
            if ("REWORK_WAIT".equals(phase)) {
                hipRework.getClass().getMethod("setRecipeMapIndex", int.class).invoke(hipRework, 0);
                if (!(Boolean) invokeNoArg(hipRework, "isThermalProgramMode")) {
                    throw new IllegalStateException("Mode switch succeeded during REWORK_WAIT");
                }
                hipReworkStage = 2;
                hipReworkTicks = 0;
                topUpControllerEnergy(hipRework);
            }
        } else if (hipReworkStage == 2) {
            int reworks = (Integer) invokeNoArg(hipRework, "getReworkCount");
            boolean hot = (Boolean) invokeNoArg(hipRework, "isThermalProgramHotCharged");
            if ("RUNNING".equals(phase) && reworks == 1) {
                if (hot) {
                    throw new IllegalStateException("Hot-charge discount must not repeat on rework");
                }
                verifyDismantleRecoveryPayload(hipRework);
                hipReworkVerified = true;
                LOGGER.info("GTQT_P34_HIP_REWORK_DISMANTLE_OK reworks=1 hotCharged=false dismantleRecovered=true");
            }
        }
    }

    private static void verifyDismantleRecoveryPayload(Object liveHip) throws Exception {
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object payload = nbtCls.getConstructor().newInstance();
        liveHip.getClass().getMethod("writeItemStackData", nbtCls).invoke(liveHip, payload);
        Object stack = invokeNoArg(liveHip, "getStackForm");
        stack.getClass().getMethod("func_77982_d", nbtCls).invoke(stack, payload);
        int limit = (Integer) liveHip.getClass()
                .getMethod("getItemStackLimit", Class.forName("net.minecraft.item.ItemStack"))
                .invoke(liveHip, stack);
        if (limit != 1) {
            throw new IllegalStateException("Expected unstackable recovery controller limit=1, got " + limit);
        }
        Object fresh = liveHip.getClass()
                .getMethod("createMetaTileEntity", Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity"))
                .invoke(liveHip, (Object) null);
        fresh.getClass().getMethod("initFromItemStackData", nbtCls).invoke(fresh, payload);
        if (!(Boolean) invokeNoArg(fresh, "isThermalProgramMode")) {
            throw new IllegalStateException("Restored controller not in thermal program mode");
        }
        String restoredPhase = String.valueOf(invokeNoArg(fresh, "getThermalProgramPhase"));
        double restoredCold = (Double) invokeNoArg(fresh, "getPrepaidColdHu");
        int restoredReworks = (Integer) invokeNoArg(fresh, "getReworkCount");
        if (!"REWORK_WAIT".equals(restoredPhase) || restoredCold != 0.0 || restoredReworks != 1) {
            throw new IllegalStateException("Unexpected dismantle restoration: phase=" + restoredPhase
                    + " cold=" + restoredCold + " reworks=" + restoredReworks);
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
            openMui2Gui(player, hipHot);
        } else if (serverGuiStage == 1) {
            serverGuiStage = 2;
            openMui2Gui(player, hipRework);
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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p34 user="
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
            File shotDir = new File(System.getProperty("gtqt.p34.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityHotIsostaticPressurizationUnit");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 900) throw new IllegalStateException("Timed out waiting for HIP Shot 01 GUI");
                    return;
                }
                guiOpenTicks++;
                if (guiOpenTicks == 10 || guiOpenTicks == 15) scrollDisplayToBottom(mui);
                if (guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P34",
                        new File(shotDir, "01_hip_thermal_program_hot_charge_mui2.png"), pos, s -> true)) {
                    failClient("Screenshot 01 failed");
                    return;
                }
                shot1Pos = pos;
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 2) {
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityHotIsostaticPressurizationUnit");
                if (pos == null || pos.equals(shot1Pos)) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 250) throw new IllegalStateException("Timed out waiting for HIP Shot 02 GUI");
                    return;
                }
                guiOpenTicks++;
                if (guiOpenTicks == 10 || guiOpenTicks == 15) scrollDisplayToBottom(mui);
                if (guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P34",
                        new File(shotDir, "02_hip_thermal_program_rework_mui2.png"), pos, s -> true)) {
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
                if (!captureAnyGuiScreenshot("GTQT_P34",
                        new File(shotDir, "03_guideqt_p34_thermal_program.png"), guideScreenCls)) {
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
            LOGGER.error("GTQT_P34_CLIENT_FAILED error=" + t, t);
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
        LOGGER.info("GTQT_P34_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length + " warnings=0");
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
        LOGGER.error("GTQT_P34_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void creativeAutoBuild(Object player, Object controller, String label, Map<String, Integer> channels) throws Exception {
        Class<?> multiCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> orientCls = Class.forName("gregtech.api.pattern.StructureOrientation");
        Object orientation = orientCls.getMethod("fromController", multiCls).invoke(null, controller);
        Class<?> reqCls = Class.forName("gregtech.api.pattern.StructureOperationRequest");
        Object req = reqCls.getMethod("creativeBuild", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                multiCls, orientCls, Map.class).invoke(null, player, controller, orientation, channels);
        boolean built = (Boolean) controller.getClass().getMethod("autoBuildStructure", reqCls).invoke(controller, req);
        if (!built) {
            Object runtime = invokeNoArg(controller, "getStructureRuntime");
            if (runtime == null) throw new IllegalStateException("Null StructureRuntime for " + label);
            runtime.getClass().getMethod("creativeBuildAllPieces", reqCls).invoke(runtime, req);
        }
        invokeNoArg(controller, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(controller, "isStructureFormed")) {
            throw new IllegalStateException("Creative auto-build did not form " + label);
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
        for (int dz = -4; dz <= 4; dz++) {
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

    private static void setPressureParticles(Object pressureContainer, double particles) throws Exception {
        pressureContainer.getClass().getMethod("setParticles", double.class).invoke(pressureContainer, particles);
    }

    private static void topUpControllerEnergy(Object controller) throws Exception {
        IEnergyContainer energy = (IEnergyContainer) invokeNoArg(controller, "getEnergyContainer");
        long missing = energy.getEnergyCapacity() - energy.getEnergyStored();
        if (missing > 0) energy.changeEnergy(missing);
    }

    private static void drainControllerEnergy(Object controller) throws Exception {
        IEnergyContainer energy = (IEnergyContainer) invokeNoArg(controller, "getEnergyContainer");
        long stored = energy.getEnergyStored();
        if (stored > 0) energy.changeEnergy(-stored);
    }

    private static void loadRecipeItemsIntoController(Object controller, Object recipe, int batches) throws Exception {
        Object inv = invokeNoArg(controller, "getInputInventory");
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

    private static int countItemOutputs(Object controller) throws Exception {
        Object inv = invokeNoArg(controller, "getOutputInventory");
        int slots = ((Number) invokeNoArg(inv, "getSlots")).intValue();
        Method getStack = inv.getClass().getMethod("getStackInSlot", int.class);
        int total = 0;
        for (int i = 0; i < slots; i++) {
            Object stack = getStack.invoke(inv, i);
            if (!ProbeCommon.isEmptyStack(stack)) {
                total += ((Number) invokeNoArg(stack, "func_190916_E")).intValue();
            }
        }
        return total;
    }

    private static void fillOutputInventoryWithStone(Object controller) throws Exception {
        Object inv = invokeNoArg(controller, "getOutputInventory");
        int slots = ((Number) invokeNoArg(inv, "getSlots")).intValue();
        Object stone = Class.forName("net.minecraft.init.Blocks").getField("field_150348_b").get(null);
        Object stack = Class.forName("net.minecraft.item.ItemStack")
                .getConstructor(Class.forName("net.minecraft.block.Block"), int.class)
                .newInstance(stone, 64);
        Method setStack = inv.getClass().getMethod("setStackInSlot", int.class, Class.forName("net.minecraft.item.ItemStack"));
        for (int i = 0; i < slots; i++) {
            setStack.invoke(inv, i, ProbeCommon.copyItemStack(stack, 64));
        }
    }

    private static void clearOutputSlot0(Object controller) throws Exception {
        Object inv = invokeNoArg(controller, "getOutputInventory");
        Object empty = Class.forName("net.minecraft.item.ItemStack").getField("field_190927_a").get(null);
        inv.getClass().getMethod("setStackInSlot", int.class, Class.forName("net.minecraft.item.ItemStack"))
                .invoke(inv, 0, empty);
    }

    private static Object getOutputSlot0(Object controller) throws Exception {
        Object inv = invokeNoArg(controller, "getOutputInventory");
        return inv.getClass().getMethod("getStackInSlot", int.class).invoke(inv, 0);
    }

    private static Object getRecipeProperty(Object recipe, Object property, Object defaultVal) throws Exception {
        return recipe.getClass().getMethod("getProperty",
                Class.forName("gregtech.api.recipes.properties.RecipeProperty"), Object.class)
                .invoke(recipe, property, defaultVal);
    }

    private static Object getHipCasingState(String variantName) throws Exception {
        Object block = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("HIP_CASING").get(null);
        Class<?> enumCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockHIPCasing$CasingType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object variant = Enum.valueOf((Class<? extends Enum>) enumCls, variantName);
        return block.getClass().getMethod("getState", strSer).invoke(block, variant);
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
