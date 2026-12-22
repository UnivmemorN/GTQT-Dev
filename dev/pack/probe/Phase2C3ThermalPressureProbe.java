package gtqtdev.phase2c3probe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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

@Mod(modid = "gtqtphase2c3thermalpressureprobe", version = "1", acceptableRemoteVersions = "*")
public final class Phase2C3ThermalPressureProbe {

    private static final Logger LOGGER = LogManager.getLogger("gtqtphase2c3thermalpressureprobe");
    private static final String USER = "Pack19Probe";
    private static final String MEDIUM_CHANNEL = "gtqtcore_thermal_storage_medium";

    private static final String[] SCREENSHOT_NAMES = {
            "01_thermal_storage_copper_auto_discharge_mui2.png",
            "02_thermal_storage_water_mismatch_warning_mui2.png",
            "03_thermal_storage_output_hatch_mui2.png"
    };

    private boolean enabled;
    private boolean loadComplete;

    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private int serverTicksAfterRig;
    private int serverGuiStage;
    private boolean serverSummaryPrinted;

    private Object waterStorage;
    private Object waterInputHatch;
    private Object waterHeater;
    private int waterStage;
    private int waterSubTicks;
    private double waterPreMismatchHu;
    private boolean homogeneousAndMismatchVerified;

    private Object priorityStorage;
    private Object priorityHeater;
    private Object priorityMachineHatch;
    private int priorityStage;
    private int prioritySubTicks;
    private long priorityMachineGainFirst;
    private double priorityStorageGainFirst;
    private boolean priorityYieldVerified;

    private Object loopStorage;
    private Object loopHeater;
    private int loopStage;
    private int loopSubTicks;
    private double loopBaseStoredHu;
    private boolean sameNetAntiloopVerified;

    private Object copperAutoStorage;
    private Object copperAutoOutputHatch;
    private Object copperAutoHeater;
    private Object copperAutoSinkHatch;
    private int autoStage;
    private int autoSubTicks;
    private double autoPeakStoredHu;
    private boolean autoCycleVerified;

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
        this.enabled = Boolean.getBoolean("gtqt.phase2c3.probe");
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
                verifyRegistryAndRecipes();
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
        LOGGER.error("GTQT_PHASE2C3_SERVER_RIG_FAILED tick=" + serverTicksAfterRig + " error="
                + t.getClass().getName() + ":" + t.getMessage(), t);
    }

    private void verifyRegistryAndRecipes() throws Exception {
        Class<?> coreMteHolder = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object storageSample = coreMteHolder.getField("THERMAL_STORAGE").get(null);
        Object inHatchSample = coreMteHolder.getField("THERMAL_STORAGE_INPUT_HATCH").get(null);
        Object outHatchSample = coreMteHolder.getField("THERMAL_STORAGE_OUTPUT_HATCH").get(null);
        if (storageSample == null || inHatchSample == null || outHatchSample == null) {
            throw new IllegalStateException("Phase 2C-3 MTE fields are null");
        }
        Object storageStack = invokeNoArg(storageSample, "getStackForm");
        Object inHatchStack = invokeNoArg(inHatchSample, "getStackForm");
        Object outHatchStack = invokeNoArg(outHatchSample, "getStackForm");
        int storageId = (Integer) storageStack.getClass().getMethod("func_77960_j").invoke(storageStack);
        int inId = (Integer) inHatchStack.getClass().getMethod("func_77960_j").invoke(inHatchStack);
        int outId = (Integer) outHatchStack.getClass().getMethod("func_77960_j").invoke(outHatchStack);
        if (storageId != 1433 || inId != 3055 || outId != 3056) {
            throw new IllegalStateException("Unexpected Phase 2C-3 MTE IDs: storage=" + storageId
                    + " in=" + inId + " out=" + outId);
        }

        Object mteManager = Class.forName("gregtech.api.GregTechAPI").getField("mteManager").get(null);
        Object mteRegistry = mteManager.getClass().getMethod("getRegistry", String.class)
                .invoke(mteManager, "gtqtcore");
        Method getById;
        try {
            getById = mteRegistry.getClass().getMethod("func_148754_a", int.class);
        } catch (NoSuchMethodException ignored) {
            getById = mteRegistry.getClass().getMethod("getObjectById", int.class);
        }
        if (getById.invoke(mteRegistry, 1434) != null || getById.invoke(mteRegistry, 3057) != null) {
            throw new IllegalStateException("Adjacent MTE IDs 1434/3057 should remain free");
        }

        Object steamCasing = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks")
                .getField("STEAM_CASING").get(null);
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        Class<?> casingEnumCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSteamCasing$CasingType");
        Object waterCellEnum = casingEnumCls.getField("SEALED_WATER_CELL").get(null);
        Object waterCellStack = steamCasing.getClass().getMethod("getItemVariant", strSerCls)
                .invoke(steamCasing, waterCellEnum);

        assertCraftingRecipeExists(storageStack, "THERMAL_STORAGE");
        assertCraftingRecipeExists(inHatchStack, "THERMAL_STORAGE_INPUT_HATCH");
        assertCraftingRecipeExists(outHatchStack, "THERMAL_STORAGE_OUTPUT_HATCH");
        assertCraftingRecipeExists(waterCellStack, "SEALED_WATER_CELL");

        Object assemblerMap = Class.forName("gregtech.api.recipes.RecipeMaps")
                .getField("ASSEMBLER_RECIPES").get(null);
        Collection<?> assemblerRecipes = (Collection<?>) invokeNoArg(assemblerMap, "getRecipeList");
        Class<?> itemStackCls = Class.forName("net.minecraft.item.ItemStack");
        Method stacksEqual = itemStackCls.getMethod("func_77989_b", itemStackCls, itemStackCls);
        boolean foundAssemblerCell = false;
        for (Object recipe : assemblerRecipes) {
            List<?> outputs = (List<?>) invokeNoArg(recipe, "getOutputs");
            for (Object out : outputs) {
                if (out != null && (Boolean) stacksEqual.invoke(null, waterCellStack, out)) {
                    foundAssemblerCell = true;
                    break;
                }
            }
            if (foundAssemblerCell) break;
        }
        if (!foundAssemblerCell) {
            throw new IllegalStateException("Missing LV Assembler recipe for SEALED_WATER_CELL");
        }

        LOGGER.info("GTQT_PHASE2C3_REGISTRY_RECIPES_OK controllerId=" + storageId + " inputHatchId=" + inId
                + " outputHatchId=" + outId + " assemblerWaterCell=true");
    }

    private static void assertCraftingRecipeExists(Object targetStack, String label) throws Exception {
        Object craftingRegistry = Class.forName("net.minecraft.item.crafting.CraftingManager")
                .getField("field_193380_a").get(null);
        Class<?> itemStackCls = Class.forName("net.minecraft.item.ItemStack");
        Method stacksEqual = itemStackCls.getMethod("func_77989_b", itemStackCls, itemStackCls);
        for (Object irecipe : (Iterable<?>) craftingRegistry) {
            Object out = irecipe.getClass().getMethod("func_77571_b").invoke(irecipe);
            if (out != null && (Boolean) stacksEqual.invoke(null, targetStack, out)) {
                return;
            }
        }
        throw new IllegalStateException("Missing survival shaped crafting recipe for " + label);
    }

    private void maintainRigSupplies() throws Exception {
        if (waterHeater != null && waterStage == 0) {
            topUpSingleblockEnergy(waterHeater, 8_000L);
            setHeatHatchStored(waterHeater, 450L);
        } else if (waterHeater != null && waterStage == 1) {
            topUpSingleblockEnergy(waterHeater, 8_000L);
            setHeatHatchStored(waterHeater, 150L);
        }
        if (priorityHeater != null && !priorityYieldVerified) {
            long budget = priorityStage == 0 ? 32L : 120L;
            setNonLedgerEmitter(priorityHeater, budget, 500);
        }
        if (loopHeater != null && loopStage == 0) {
            topUpSingleblockEnergy(loopHeater, 20_000L);
        }
        if (copperAutoHeater != null && autoStage == 0) {
            topUpSingleblockEnergy(copperAutoHeater, 80_000L);
        }
        if (copperAutoSinkHatch != null && serverGuiStage >= 1 && serverGuiStage <= SCREENSHOT_NAMES.length) {
            long sinkStored = queryHeatStored(copperAutoSinkHatch);
            if (sinkStored > 16_000L) {
                setHeatHatchStored(copperAutoSinkHatch, 2_000L);
            }
        }
    }

    private void buildServerTestRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(getField(player, "field_70165_t", "posX").getDouble(player));
        int baseY = Math.max(8, (int) Math.floor(getField(player, "field_70163_u", "posY").getDouble(player)));
        int pz = (int) Math.floor(getField(player, "field_70161_v", "posZ").getDouble(player));

        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object north = enumFacingCls.getField("NORTH").get(null);
        Object south = enumFacingCls.getField("SOUTH").get(null);
        Object east = enumFacingCls.getField("EAST").get(null);
        Object west = enumFacingCls.getField("WEST").get(null);

        Class<?> gtMteHolder = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMteHolder = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");

        Object[] electricHeaters = (Object[]) gtMteHolder.getField("ELECTRIC_HEATER").get(null);
        Object[] heatInputHatches = (Object[]) gtMteHolder.getField("HEAT_INPUT_HATCH").get(null);
        Object[] heatOutputHatches = (Object[]) gtMteHolder.getField("HEAT_OUTPUT_HATCH").get(null);
        Object storageSample = coreMteHolder.getField("THERMAL_STORAGE").get(null);

        Object materialsCls = Class.forName("gregtech.api.unification.material.Materials");
        Object copperMat = ((Class<?>) materialsCls).getField("Copper").get(null);
        Object steelMat = ((Class<?>) materialsCls).getField("Steel").get(null);

        int wx = px - 24;
        int wz = pz - 10;
        waterStorage = buildStorageWithChannel(world, player, storageSample, wx, baseY, wz, north, 1);
        assertStorageSpecs(waterStorage, "WATER", 373, 216_000.0);
        Object brickState = queryPrimitiveBrickState();
        Object waterCellState = querySealedWaterCellState();
        setWorldBlockState(world, newBlockPos(wx, baseY, wz + 2), brickState);
        waterStorage.getClass().getMethod("checkStructurePattern").invoke(waterStorage);
        if ((Boolean) invokeNoArg(waterStorage, "isStructureFormed")) {
            throw new IllegalStateException("Heterogeneous 3x3x3 WATER/FIREBRICK core must NOT form");
        }
        setWorldBlockState(world, newBlockPos(wx, baseY, wz + 2), waterCellState);
        waterStorage.getClass().getMethod("checkStructurePattern").invoke(waterStorage);
        assertStructureFormed(waterStorage, "RESTORED_WATER_STORAGE");
        setStorageControlMode(waterStorage, "AUTO");
        waterInputHatch = firstStoragePortMte(waterStorage, "THERMAL_STORAGE_INPUT");
        waterHeater = wireAdjacentHeaterToPort(world, waterInputHatch, electricHeaters[0], copperMat, 1);
        topUpSingleblockEnergy(waterHeater, 8_000L);
        setHeatHatchStored(waterHeater, 450L);
        waterStage = 0;
        waterSubTicks = 0;

        int lx = px - 10;
        int lz = pz - 10;
        loopStorage = buildStorageWithChannel(world, player, storageSample, lx, baseY, lz, north, 2);
        assertStorageSpecs(loopStorage, "FIREBRICK", 1273, 1_058_400.0);
        relocateStoragePortsToFrontRow(world, loopStorage, lx, baseY, lz, north);
        assertStructureFormed(loopStorage, "LOOP_FIREBRICK_STORAGE");
        setStorageControlMode(loopStorage, "CHARGE_ONLY");
        placeHeatConductorSegment(world, newBlockPos(lx - 1, baseY, lz - 1), steelMat, 2, south, east);
        placeHeatConductorSegment(world, newBlockPos(lx, baseY, lz - 1), steelMat, 2, west, east);
        placeHeatConductorSegment(world, newBlockPos(lx + 1, baseY, lz - 1), steelMat, 2, west, south);
        placeHeatConductorSegment(world, newBlockPos(lx - 2, baseY, lz - 1), steelMat, 2, west, east);
        loopHeater = placeMetaTileEntity(world, newBlockPos(lx - 3, baseY, lz - 1), electricHeaters[2], east);
        topUpSingleblockEnergy(loopHeater, 20_000L);
        setHeatHatchStored(loopHeater, 8_000L);
        loopStage = 0;
        loopSubTicks = 0;

        int prx = px + 4;
        int prz = pz - 10;
        priorityStorage = buildStorageWithChannel(world, player, storageSample, prx, baseY, prz, north, 3);
        assertStorageSpecs(priorityStorage, "COPPER", 1073, 421_200.0);
        relocateStoragePortsToFrontRow(world, priorityStorage, prx, baseY, prz, north);
        assertStructureFormed(priorityStorage, "PRIORITY_COPPER_STORAGE");
        setStorageControlMode(priorityStorage, "CHARGE_ONLY");
        placeHeatConductorSegment(world, newBlockPos(prx - 1, baseY, prz - 1), copperMat, 1, south, west);
        placeHeatConductorSegment(world, newBlockPos(prx - 2, baseY, prz - 1), copperMat, 1, east, north);
        setPipeConnection(world, newBlockPos(prx - 2, baseY, prz - 1), west, true);
        priorityHeater = placeMetaTileEntity(world, newBlockPos(prx - 3, baseY, prz - 1), heatOutputHatches[1], east);
        priorityMachineHatch = placeMetaTileEntity(world, newBlockPos(prx - 2, baseY, prz - 2), heatInputHatches[1], south);
        setNonLedgerEmitter(priorityHeater, 32L, 500);
        setHeatHatchStored(priorityMachineHatch, 0L);
        priorityStage = 0;
        prioritySubTicks = 0;

        int ax = px + 18;
        int az = pz - 10;
        copperAutoStorage = buildStorageWithChannel(world, player, storageSample, ax, baseY, az, north, 3);
        assertStorageSpecs(copperAutoStorage, "COPPER", 1073, 421_200.0);
        relocateStoragePortsToFrontRow(world, copperAutoStorage, ax, baseY, az, north);
        assertStructureFormed(copperAutoStorage, "AUTO_COPPER_STORAGE");
        setStorageControlMode(copperAutoStorage, "AUTO");
        copperAutoOutputHatch = firstStoragePortMte(copperAutoStorage, "THERMAL_STORAGE_OUTPUT");
        placeHeatConductorSegment(world, newBlockPos(ax - 1, baseY, az - 1), steelMat, 3, south, west);
        copperAutoHeater = placeMetaTileEntity(world, newBlockPos(ax - 2, baseY, az - 1), electricHeaters[3], east);
        topUpSingleblockEnergy(copperAutoHeater, 80_000L);
        setHeatHatchStored(copperAutoHeater, 32_768L);
        placeHeatConductorSegment(world, newBlockPos(ax + 1, baseY, az - 1), steelMat, 3, south, east);
        copperAutoSinkHatch = placeMetaTileEntity(world, newBlockPos(ax + 2, baseY, az - 1), heatInputHatches[3], west);
        setHeatHatchStored(copperAutoSinkHatch, 0L);
        autoStage = 0;
        autoSubTicks = 0;

        LOGGER.info("GTQT_PHASE2C3_RIG_BUILT waterId=1433 firebrickId=1433 copperId=1433");
    }

    private void stepServerAssertions(Object world, Object player) throws Exception {
        assertSingleDirectionProductZero(waterStorage, "WATER");
        assertSingleDirectionProductZero(loopStorage, "LOOP_FIREBRICK");
        assertSingleDirectionProductZero(priorityStorage, "PRIORITY_COPPER");
        assertSingleDirectionProductZero(copperAutoStorage, "AUTO_COPPER");

        if (!homogeneousAndMismatchVerified) {
            waterSubTicks++;
            double curHu = (Double) invokeNoArg(waterStorage, "getStoredHeatHu");
            if (waterStage == 0 && waterSubTicks >= 2) {
                int overheatAttemptK = (Integer) invokeNoArg(waterStorage, "getTrendOverheatAttemptK");
                if (curHu != 0.0 || overheatAttemptK < 470) {
                    throw new IllegalStateException("Expected AUTO overheat rejection on 373K WATER from 473K ULV heater, got curHu="
                            + curHu + " overheatAttemptK=" + overheatAttemptK);
                }
                setHeatHatchStored(waterHeater, 150L);
                setStorageControlMode(waterStorage, "CHARGE_ONLY");
                waterStage = 1;
                waterSubTicks = 0;
            } else if (waterStage == 1 && curHu >= 250.0) {
                pauseControllable(waterHeater);
                setHeatHatchStored(waterHeater, 0L);
                waterPreMismatchHu = curHu;
                int wx = (Integer) invokeNoArg(invokeNoArg(waterStorage, "getPos"), "func_177958_n", "getX");
                int wy = (Integer) invokeNoArg(invokeNoArg(waterStorage, "getPos"), "func_177956_o", "getY");
                int wz = (Integer) invokeNoArg(invokeNoArg(waterStorage, "getPos"), "func_177952_p", "getZ");
                fillInterior3x3x3(world, wx, wy, wz, queryPrimitiveBrickState());
                waterStorage.getClass().getMethod("checkStructurePattern").invoke(waterStorage);
                assertStructureFormed(waterStorage, "MISMATCHED_WATER_TO_BRICK_STORAGE");
                waterStage = 2;
                waterSubTicks = 0;
            } else if (waterStage == 2 && waterSubTicks >= 3) {
                boolean mismatch = (Boolean) invokeNoArg(waterStorage, "isMediumMismatch");
                String stateName = invokeNoArg(waterStorage, "getOperatingState").toString();
                String boundName = invokeNoArg(waterStorage, "getBoundMedium").toString();
                String activeName = invokeNoArg(waterStorage, "getActiveMedium").toString();
                double postHu = (Double) invokeNoArg(waterStorage, "getStoredHeatHu");
                if (!mismatch || !"HOLD".equals(stateName) || !"WATER".equals(boundName)
                        || !"FIREBRICK".equals(activeName) || postHu > waterPreMismatchHu + 1e-6) {
                    throw new IllegalStateException("Medium mismatch lock violated: mismatch=" + mismatch
                            + " state=" + stateName + " bound=" + boundName + " active=" + activeName
                            + " preHu=" + waterPreMismatchHu + " postHu=" + postHu);
                }
                homogeneousAndMismatchVerified = true;
                LOGGER.info("GTQT_PHASE2C3_HOMOGENEOUS_MEDIA_OK bound=" + boundName + " active=" + activeName
                        + " mismatch=" + mismatch + " state=" + stateName + " preservedHu=" + postHu
                        + " autoOverheatRejected=true");
            }
        }

        if (!priorityYieldVerified) {
            prioritySubTicks++;
            long machineHu = queryHeatStored(priorityMachineHatch);
            double storageHu = (Double) invokeNoArg(priorityStorage, "getStoredHeatHu");
            String prioState = invokeNoArg(priorityStorage, "getOperatingState").toString();
            if (priorityStage == 0 && prioritySubTicks >= 5 && "CHARGE".equals(prioState) && machineHu >= 100L) {
                priorityMachineGainFirst = machineHu;
                priorityStorageGainFirst = storageHu;
                if (priorityStorageGainFirst > 1e-6) {
                    throw new IllegalStateException("THERMAL_STORAGE_CHARGE failed to yield to PREHEAT_READY! machineHu="
                            + priorityMachineGainFirst + " storageHu=" + priorityStorageGainFirst);
                }
                setHeatHatchStored(priorityMachineHatch, 2_048L);
                priorityStage = 1;
                prioritySubTicks = 0;
            } else if (priorityStage == 1 && storageHu >= 100.0) {
                setNonLedgerEmitter(priorityHeater, 0L, 293);
                priorityYieldVerified = true;
                LOGGER.info("GTQT_PHASE2C3_PRIORITY_YIELD_OK preheatMachineHu=" + priorityMachineGainFirst
                        + " yieldedStorageHu=" + priorityStorageGainFirst + " spilloverStorageHu=" + storageHu);
            }
        }

        if (!sameNetAntiloopVerified) {
            loopSubTicks++;
            double curHu = (Double) invokeNoArg(loopStorage, "getStoredHeatHu");
            if (loopStage == 0 && curHu >= 400.0) {
                pauseControllable(loopHeater);
                setHeatHatchStored(loopHeater, 0L);
                setStorageControlMode(loopStorage, "DISCHARGE_ONLY");
                loopBaseStoredHu = (Double) invokeNoArg(loopStorage, "getStoredHeatHu");
                loopStage = 1;
                loopSubTicks = 0;
            } else if (loopStage == 1 && loopSubTicks >= 30) {
                double accepted = (Double) invokeNoArg(loopStorage, "getLastAcceptedHu");
                double discharged = (Double) invokeNoArg(loopStorage, "getLastDischargedHu");
                double afterHu = (Double) invokeNoArg(loopStorage, "getStoredHeatHu");
                if (accepted != 0.0 || discharged != 0.0 || afterHu > loopBaseStoredHu + 1e-6) {
                    throw new IllegalStateException("Same-HeatNet 3056->3055 loop was NOT vetoed! accepted="
                            + accepted + " discharged=" + discharged + " before=" + loopBaseStoredHu
                            + " after=" + afterHu);
                }
                sameNetAntiloopVerified = true;
                LOGGER.info("GTQT_PHASE2C3_SAME_NET_ANTILOOP_OK accepted=" + accepted + " discharged=" + discharged
                        + " storedHu=" + afterHu);
            }
        }

        if (!autoCycleVerified) {
            autoSubTicks++;
            String stateName = invokeNoArg(copperAutoStorage, "getOperatingState").toString();
            double curHu = (Double) invokeNoArg(copperAutoStorage, "getStoredHeatHu");
            if (autoStage == 0) {
                if ("CHARGE".equals(stateName) && curHu >= 12_000.0) {
                    autoPeakStoredHu = curHu;
                    pauseControllable(copperAutoHeater);
                    setHeatHatchStored(copperAutoHeater, 0L);
                    autoStage = 1;
                    autoSubTicks = 0;
                }
            } else if (autoStage == 1) {
                long sinkHu = queryHeatStored(copperAutoSinkHatch);
                double lastDischarged = (Double) invokeNoArg(copperAutoStorage, "getLastDischargedHu");
                if ("DISCHARGE".equals(stateName) && sinkHu >= 200L && lastDischarged > 0.0) {
                    autoCycleVerified = true;
                    LOGGER.info("GTQT_PHASE2C3_AUTO_CYCLE_OK peakStoredHu=" + autoPeakStoredHu
                            + " state=" + stateName + " sinkReceivedHu=" + sinkHu
                            + " lastDischargedHu=" + lastDischarged);
                }
            }
        }

        boolean allLedgersDone = homogeneousAndMismatchVerified && priorityYieldVerified
                && sameNetAntiloopVerified && autoCycleVerified;

        if (serverTicksAfterRig > 500 && !allLedgersDone) {
            throw new IllegalStateException("Timed out waiting for 2C-3 server ledgers: homogeneous="
                    + homogeneousAndMismatchVerified + " priority=" + priorityYieldVerified
                    + " sameNetLoop=" + sameNetAntiloopVerified + " autoCycle=" + autoCycleVerified);
        }

        if (allLedgersDone && !serverSummaryPrinted) {
            serverSummaryPrinted = true;
            LOGGER.info("GTQT_PHASE2C3_SERVER_RIG_OK tick=" + serverTicksAfterRig);
        }

        if (serverSummaryPrinted) {
            Object container = getField(player, "field_71070_bA", "openContainer").get(player);
            Object inventoryContainer = getField(player, "field_71069_bz", "inventoryContainer").get(player);
            boolean playerAtBaseContainer = container == null || container == inventoryContainer;
            if (playerAtBaseContainer && serverGuiStage < SCREENSHOT_NAMES.length) {
                serverGuiStage++;
                maintainRigSupplies();
                if (serverGuiStage == 1) {
                    openMui2Gui(player, copperAutoStorage);
                } else if (serverGuiStage == 2) {
                    openMui2Gui(player, waterStorage);
                } else if (serverGuiStage == 3) {
                    openMui2Gui(player, copperAutoOutputHatch);
                }
            } else if (playerAtBaseContainer && serverGuiStage == SCREENSHOT_NAMES.length) {
                serverGuiStage = SCREENSHOT_NAMES.length + 1;
                pauseControllable(waterStorage);
                pauseControllable(loopStorage);
                pauseControllable(priorityStorage);
                pauseControllable(copperAutoStorage);
            }
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (!enabled || clientFinished || event.phase != TickEvent.Phase.END) {
            return;
        }
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            Object world = mcCls.getField("field_71441_e").get(mc);
            Object player = mcCls.getField("field_71439_g").get(mc);
            Object gui = mcCls.getField("field_71462_r").get(mc);

            if (dismissGroovyWarningIfPresent(mcCls, mc, gui, world, player)) {
                return;
            }
            if (clientReturningToMenu) {
                handleClientDisconnectToMenu(mcCls, mc, gui);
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
            if (gui != null && gui.getClass().getName().equals("net.minecraft.client.gui.GuiDisconnected")) {
                clientFinished = true;
                LOGGER.error("GTQT_PACK_CLIENT_FAILED reason=GuiDisconnected");
                mcCls.getMethod("func_71400_g").invoke(mc);
                return;
            }
            if (world == null || player == null
                    || getField(player, "field_70173_aa", "ticksExisted").getInt(player) < 20) {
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
                if (clientStageTicks == 12 && !clientStageCaptured) {
                    pendingScreenshotName = SCREENSHOT_NAMES[clientGuiStageCompleted];
                    pendingScreenshotStage = clientGuiStageCompleted;
                    clientStageCaptured = true;
                } else if (clientStageCaptured && clientStageTicks >= 20) {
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
                if (++clientStageTicks < 10) {
                    return;
                }
                UUID id = (UUID) player.getClass().getMethod("func_110124_au").invoke(player);
                if (!USER.equals(player.getClass().getMethod("func_70005_c_").invoke(player))
                        || !id.equals(UUID.nameUUIDFromBytes(("OfflinePlayer:" + USER).getBytes(StandardCharsets.UTF_8)))) {
                    throw new IllegalStateException("Unexpected player identity " + id);
                }
                clientReturningToMenu = true;
                LOGGER.info("GTQT_PACK_CLIENT_OK phase=phase2c3 user=" + USER + " uuid=" + id
                        + " port=" + peer.getPort() + " screenshots=" + capturedScreenshots
                        + " validChunkTicks=" + clientValidChunkTicks);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientClosingNetwork = network;
            }
        } catch (Throwable t) {
            clientFinished = true;
            LOGGER.error("GTQT_PHASE2C3_SCREENSHOT_FAILED error=" + t, t);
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

            File dir = new File(System.getProperty("gtqt.phase2c3.screenshots", "phase2c3-screenshots"));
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
            LOGGER.info("GTQT_PHASE2C3_SCREENSHOT_OK file=" + fileName + " width=" + img.getWidth()
                    + " height=" + img.getHeight() + " bytes=" + out.length()
                    + " distinctColors=" + distinctColors + " target=" + verifiedTarget);
        } catch (Throwable t) {
            LOGGER.error("GTQT_PHASE2C3_SCREENSHOT_FAILED file=" + fileName + " error=" + t, t);
        }
    }

    private static String resolveVerifiedGuiStageTarget(Object modularScreen, int stageIndex) throws Exception {
        if (modularScreen == null || stageIndex < 0 || stageIndex >= SCREENSHOT_NAMES.length) {
            return null;
        }
        Object container = modularScreen.getClass().getMethod("getContainer").invoke(modularScreen);
        if (container == null) return null;
        Object guiData = container.getClass().getMethod("getGuiData").invoke(container);
        Class<?> posDataCls = Class.forName("com.cleanroommc.modularui.factory.PosGuiData");
        if (guiData == null || !posDataCls.isInstance(guiData)) return null;
        Object te = posDataCls.getMethod("getTileEntity").invoke(guiData);
        Class<?> gtteCls = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity");
        if (te == null || !gtteCls.isInstance(te)) return null;
        Object mte = gtteCls.getMethod("getMetaTileEntity").invoke(te);
        if (mte == null) return null;

        if (stageIndex == 0 || stageIndex == 1) {
            Class<?> cls = Class.forName(
                    "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityThermalStorage");
            return cls.isInstance(mte) ? "MetaTileEntityThermalStorage" : null;
        }
        if (stageIndex == 2) {
            Class<?> cls = Class.forName(
                    "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.hatch.MetaTileEntityThermalStorageHatch");
            return cls.isInstance(mte) ? "MetaTileEntityThermalStorageHatch" : null;
        }
        return null;
    }

    private static Object buildStorageWithChannel(Object world, Object player, Object storageSample,
                                                  int x, int y, int z, Object facing, int tier) throws Exception {
        Object controller = placeMetaTileEntity(world, newBlockPos(x, y, z), storageSample, facing);
        Map<String, Integer> channels = new HashMap<>();
        channels.put(MEDIUM_CHANNEL, tier);
        creativeAutoBuildMultiblock(player, controller, channels);
        assertStructureFormed(controller, "STORAGE_TIER_" + tier);
        int inputs = ((List<?>) invokeNoArg(controller, "getStorageInputHatches")).size();
        int outputs = ((List<?>) invokeNoArg(controller, "getStorageOutputHatches")).size();
        if (inputs != 1 || outputs != 1) {
            throw new IllegalStateException("Expected 1 input and 1 output hatch after autoBuild, got in="
                    + inputs + " out=" + outputs);
        }
        return controller;
    }

    private static void assertStorageSpecs(Object storage, String expectedMedium, int expectedMaxK,
                                           double expectedCapHu) throws Exception {
        Object active = invokeNoArg(storage, "getActiveMedium");
        int maxK = (Integer) invokeNoArg(storage, "getMaxTemperatureK");
        double capHu = (Double) invokeNoArg(storage, "getMaxHeatCapacityHu");
        if (active == null || !expectedMedium.equals(active.toString()) || maxK != expectedMaxK
                || Math.abs(capHu - expectedCapHu) > 1e-3) {
            throw new IllegalStateException("Storage spec mismatch: active=" + active + " maxK=" + maxK
                    + " capHu=" + capHu + " expected=" + expectedMedium + "/" + expectedMaxK + "/" + expectedCapHu);
        }
    }

    private static void assertSingleDirectionProductZero(Object storage, String label) throws Exception {
        if (storage == null) return;
        double accepted = (Double) invokeNoArg(storage, "getLastAcceptedHu");
        double discharged = (Double) invokeNoArg(storage, "getLastDischargedHu");
        if (accepted > 0.0 && discharged > 0.0) {
            throw new IllegalStateException("Single-direction invariant violated on " + label
                    + ": accepted=" + accepted + " discharged=" + discharged);
        }
    }

    private static void setStorageControlMode(Object storage, String modeName) throws Exception {
        Class<?> modeCls = Class.forName("meowmel.gtqtcore.api.heat.ThermalStorageEngine$ControlMode");
        Object mode = modeCls.getField(modeName).get(null);
        storage.getClass().getMethod("setControlMode", modeCls).invoke(storage, mode);
    }

    private static void relocateStoragePortsToFrontRow(Object world, Object storage, int cx, int cy, int cz,
                                                       Object frontFacing) throws Exception {
        Object steelState = querySolidSteelState();
        Class<?> coreMteHolder = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object inSample = coreMteHolder.getField("THERMAL_STORAGE_INPUT_HATCH").get(null);
        Object outSample = coreMteHolder.getField("THERMAL_STORAGE_OUTPUT_HATCH").get(null);
        List<Object> oldPositions = new ArrayList<>();
        for (Object port : (List<?>) invokeNoArg(storage, "getStorageInputHatches")) {
            oldPositions.add(invokeNoArg(resolvePartMte(port), "getPos"));
        }
        for (Object port : (List<?>) invokeNoArg(storage, "getStorageOutputHatches")) {
            oldPositions.add(invokeNoArg(resolvePartMte(port), "getPos"));
        }
        for (Object pos : oldPositions) {
            setWorldBlockState(world, pos, steelState);
        }
        placeMetaTileEntity(world, newBlockPos(cx - 1, cy, cz), inSample, frontFacing);
        placeMetaTileEntity(world, newBlockPos(cx + 1, cy, cz), outSample, frontFacing);
        storage.getClass().getMethod("checkStructurePattern").invoke(storage);
        if (((List<?>) invokeNoArg(storage, "getStorageInputHatches")).size() != 1
                || ((List<?>) invokeNoArg(storage, "getStorageOutputHatches")).size() != 1) {
            throw new IllegalStateException("Expected 1+1 ports after front-row relocation");
        }
    }

    private static Object firstStoragePortMte(Object storage, String abilityField) throws Exception {
        List<?> list = "THERMAL_STORAGE_INPUT".equals(abilityField)
                ? (List<?>) invokeNoArg(storage, "getStorageInputHatches")
                : (List<?>) invokeNoArg(storage, "getStorageOutputHatches");
        if (list.isEmpty()) {
            throw new IllegalStateException("Missing storage port ability " + abilityField);
        }
        return resolvePartMte(list.get(0));
    }

    private static Object wireAdjacentHeaterToPort(Object world, Object portMte, Object heaterSample,
                                                   Object pipeMat, int pipeOrdinal) throws Exception {
        Object portPos = invokeNoArg(portMte, "getPos");
        Object front = invokeNoArg(portMte, "getFrontFacing");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Method offsetM = blockPosCls.getMethod("func_177972_a", enumFacingCls);
        Method oppositeM = enumFacingCls.getMethod("func_176734_d");
        Object pipePos = offsetM.invoke(portPos, front);
        Object heaterPos = offsetM.invoke(pipePos, front);
        Object towardPort = oppositeM.invoke(front);
        placeHeatConductorSegment(world, pipePos, pipeMat, pipeOrdinal, towardPort, front);
        return placeMetaTileEntity(world, heaterPos, heaterSample, towardPort);
    }

    private static void fillInterior3x3x3(Object world, int cx, int cy, int cz, Object state) throws Exception {
        for (int dz = 1; dz <= 3; dz++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    setWorldBlockState(world, newBlockPos(cx + dx, cy + dy, cz + dz), state);
                }
            }
        }
    }

    private static Object querySolidSteelState() throws Exception {
        Object metalCasing = Class.forName("gregtech.common.blocks.MetaBlocks")
                .getField("METAL_CASING").get(null);
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        Class<?> typeCls = Class.forName("gregtech.common.blocks.BlockMetalCasing$MetalCasingType");
        Object steelEnum = typeCls.getField("STEEL_SOLID").get(null);
        return metalCasing.getClass().getMethod("getState", strSerCls).invoke(metalCasing, steelEnum);
    }

    private static Object queryPrimitiveBrickState() throws Exception {
        Object metalCasing = Class.forName("gregtech.common.blocks.MetaBlocks")
                .getField("METAL_CASING").get(null);
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        Class<?> typeCls = Class.forName("gregtech.common.blocks.BlockMetalCasing$MetalCasingType");
        Object brickEnum = typeCls.getField("PRIMITIVE_BRICKS").get(null);
        return metalCasing.getClass().getMethod("getState", strSerCls).invoke(metalCasing, brickEnum);
    }

    private static Object querySealedWaterCellState() throws Exception {
        Object steamCasing = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks")
                .getField("STEAM_CASING").get(null);
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        Class<?> typeCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSteamCasing$CasingType");
        Object cellEnum = typeCls.getField("SEALED_WATER_CELL").get(null);
        return steamCasing.getClass().getMethod("getState", strSerCls).invoke(steamCasing, cellEnum);
    }

    private static void setWorldBlockState(Object world, Object pos, Object state) throws Exception {
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> blockStateCls = Class.forName("net.minecraft.block.state.IBlockState");
        world.getClass().getMethod("func_180501_a", blockPosCls, blockStateCls, int.class)
                .invoke(world, pos, state, 3);
    }

    private static void setPipeConnection(Object world, Object pos, Object side, boolean connected) throws Exception {
        Object pipeTile = getTileEntity(world, pos);
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                .invoke(pipeTile, side, connected, false);
    }

    private static Object resolveSingleblockEnergyContainer(Object mte) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_ENERGY_CONTAINER").get(null);
        Class<?> capCls = Class.forName("net.minecraftforge.common.capabilities.Capability");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object energy = mte.getClass().getMethod("getCapability", capCls, enumFacingCls).invoke(mte, cap, null);
        if (energy != null) return energy;
        return getField(mte, "energyContainer").get(mte);
    }

    private static void topUpSingleblockEnergy(Object mte, long targetMinEu) throws Exception {
        Object energy = resolveSingleblockEnergyContainer(mte);
        Class<?> iecCls = Class.forName("gregtech.api.capability.IEnergyContainer");
        long cur = (Long) iecCls.getMethod("getEnergyStored").invoke(energy);
        if (cur < targetMinEu) {
            iecCls.getMethod("changeEnergy", long.class).invoke(energy, targetMinEu - cur);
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

    private static Object resolvePartMte(Object abilityInstance) throws Exception {
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        if (mteCls.isInstance(abilityInstance)) {
            return abilityInstance;
        }
        return invokeNoArg(abilityInstance, "getMetaTileEntity");
    }

    private static void setHeatHatchStored(Object hatchOrHeaterMte, long targetHu) throws Exception {
        Object heatable = resolveHeatable(hatchOrHeaterMte);
        heatable.getClass().getMethod("setHeatStored", long.class).invoke(heatable, targetHu);
    }

    private static void setNonLedgerEmitter(Object emitterHatchMte, long targetHu, int tempK) throws Exception {
        Object heatable = resolveHeatable(emitterHatchMte);
        heatable.getClass().getMethod("setHeatStored", long.class).invoke(heatable, targetHu);
        heatable.getClass().getMethod("setTemperature", int.class).invoke(heatable, tempK);
    }

    private static void assertStructureFormed(Object controller, String label) throws Exception {
        boolean formed = (Boolean) invokeNoArg(controller, "isStructureFormed");
        if (!formed) {
            throw new IllegalStateException("Multiblock structure failed to form: " + label);
        }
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
        if (heatable != null) return heatable;
        heatable = queryHeatCapability(hatchMte, null);
        if (heatable != null) return heatable;
        Method getTrait = Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getDeclaredMethod("getMTETrait", String.class);
        getTrait.setAccessible(true);
        Object trait = getTrait.invoke(hatchMte, "HeatContainerHandler");
        if (trait == null) {
            throw new IllegalStateException("Missing IHeatable on " + hatchMte);
        }
        return trait;
    }

    private static long queryHeatStored(Object hatchMte) throws Exception {
        Object heatable = resolveHeatable(hatchMte);
        return (Long) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getHeatStored").invoke(heatable);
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

    private static void pauseControllable(Object mte) throws Exception {
        if (mte == null) return;
        Class.forName("gregtech.api.capability.IControllable")
                .getMethod("setWorkingEnabled", boolean.class).invoke(mte, false);
    }

    private static void openMui2Gui(Object player, Object mte) throws Exception {
        Class<?> factoryCls = Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory");
        Class<?> entityPlayerCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        factoryCls.getMethod("open", entityPlayerCls, mteCls).invoke(null, player, mte);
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
