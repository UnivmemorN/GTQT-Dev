package gtqtdev.phase2c2probe;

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

@Mod(modid = "gtqtphase2c2thermalpressureprobe", version = "1", acceptableRemoteVersions = "*")
public final class Phase2C2ThermalPressureProbe {

    private static final Logger LOGGER = LogManager.getLogger("gtqtphase2c2thermalpressureprobe");
    private static final String USER = "Pack19Probe";

    private static final String[] SCREENSHOT_NAMES = {
            "01_heat_radiator_refrigerant_mui2.png",
            "02_l2_refrigerant_regenerator_mui2.png",
            "03_heat_steam_boiler_supercritical_mui2.png"
    };

    private boolean enabled;
    private boolean loadComplete;

    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private int serverTicksAfterRig;
    private int serverGuiStage;
    private boolean serverSummaryPrinted;

    private Object zeroFluidAirRadiator;
    private Object zeroFluidAirHeatHatch;
    private boolean zeroFluidAirVerified;

    private Object modeRadiator;
    private Object modeRadiatorHeatHatch;
    private int radiatorStage;
    private int radiatorSubTicks;
    private long radiatorInitialHu;
    private long radiatorTopUpHu;
    private boolean radiatorModesVerified;

    private Object regenerator;
    private Object condenserSinkRadiator;
    private long regeneratorInitialEnergy;
    private boolean regeneratorLoopVerified;

    private Object boiler;
    private Object boilerHeatHatch;
    private Object boilerPressureHatch;
    private int boilerStage;
    private int boilerSubTicks;
    private long boilerInitialHu;
    private long boilerTopUpHu;
    private boolean boilerGradesVerified;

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
        this.enabled = Boolean.getBoolean("gtqt.phase2c2.probe");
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
            stepServerAssertions(player);
        } catch (Throwable t) {
            failServerRig(t);
        }
    }

    private void failServerRig(Throwable t) {
        serverRigFailed = true;
        LOGGER.error("GTQT_PHASE2C2_SERVER_RIG_FAILED tick=" + serverTicksAfterRig + " error="
                + t.getClass().getName() + ":" + t.getMessage(), t);
    }

    private void verifyRegistryAndRecipes() throws Exception {
        Class<?> coreMteHolder = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object regenSample = coreMteHolder.getField("L2_REFRIGERANT_REGENERATOR").get(null);
        if (regenSample == null) {
            throw new IllegalStateException("GTQTMetaTileEntities.L2_REFRIGERANT_REGENERATOR is null");
        }
        Object regenStack = invokeNoArg(regenSample, "getStackForm");
        int metaId = (Integer) regenStack.getClass().getMethod("func_77960_j").invoke(regenStack);
        if (metaId != 840) {
            throw new IllegalStateException("Expected L2_REFRIGERANT_REGENERATOR MTE ID 840, got " + metaId);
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
        if (getById.invoke(mteRegistry, 841) != null || getById.invoke(mteRegistry, 842) != null) {
            throw new IllegalStateException("MTE IDs 841/842 must remain free for Phase 2D-1");
        }

        Object regenMap = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                .getField("L2_REFRIGERANT_REGENERATOR_RECIPES").get(null);
        Collection<?> recipes = (Collection<?>) regenMap.getClass().getMethod("getRecipeList").invoke(regenMap);
        if (recipes.size() != 1) {
            throw new IllegalStateException("Expected 1 recipe in L2_REFRIGERANT_REGENERATOR_RECIPES, got "
                    + recipes.size());
        }
        Object recipe = recipes.iterator().next();
        long eut = ((Number) invokeNoArg(recipe, "getEUt")).longValue();
        int duration = ((Number) invokeNoArg(recipe, "getDuration")).intValue();
        if (eut != 150L || duration != 1) {
            throw new IllegalStateException("Unexpected L2 regenerator recipe params: EUt=" + eut
                    + " duration=" + duration);
        }

        Object craftingRegistry = Class.forName("net.minecraft.item.crafting.CraftingManager")
                .getField("field_193380_a").get(null);
        Class<?> itemStackCls = Class.forName("net.minecraft.item.ItemStack");
        Method stacksEqual = itemStackCls.getMethod("func_77989_b", itemStackCls, itemStackCls);
        boolean foundCrafting = false;
        for (Object irecipe : (Iterable<?>) craftingRegistry) {
            Object out = irecipe.getClass().getMethod("func_77571_b").invoke(irecipe);
            if (out != null && (Boolean) stacksEqual.invoke(null, regenStack, out)) {
                foundCrafting = true;
                break;
            }
        }
        if (!foundCrafting) {
            throw new IllegalStateException("Missing survival shaped crafting recipe for L2_REFRIGERANT_REGENERATOR");
        }
        LOGGER.info("GTQT_PHASE2C2_REGISTRY_RECIPES_OK mteId=" + metaId + " recipeEUt=" + eut + " duration=" + duration);
    }

    private void maintainRigSupplies() throws Exception {
        if (zeroFluidAirHeatHatch != null && !zeroFluidAirVerified) {
            topUpHeatHatchToTemp(zeroFluidAirHeatHatch, 500);
        }
        if (modeRadiatorHeatHatch != null && !radiatorModesVerified) {
            if (radiatorStage == 0) {
                topUpHeatHatchToTemp(modeRadiatorHeatHatch, 500);
            } else if (radiatorStage == 2 || radiatorStage == 3) {
                radiatorTopUpHu += topUpHeatHatchToTemp(modeRadiatorHeatHatch, 550);
            }
        } else if (modeRadiatorHeatHatch != null && serverGuiStage >= 1 && serverGuiStage <= SCREENSHOT_NAMES.length) {
            topUpHeatHatchToTemp(modeRadiatorHeatHatch, 550);
            drainAllMultiblockExportFluids(modeRadiator);
            ensureMinMultiblockFluid(modeRadiator, "l_2_refrigerant_cold", 500, 2_000);
        }

        if (regenerator != null && serverGuiStage >= 1 && serverGuiStage <= SCREENSHOT_NAMES.length
                && regeneratorLoopVerified) {
            topUpSingleblockEnergy(regenerator, 10_000L);
            Object importTanks = invokeNoArg(regenerator, "getImportFluids");
            Object inTank = importTanks.getClass().getMethod("getTankAt", int.class).invoke(importTanks, 0);
            Object exportTanks = invokeNoArg(regenerator, "getExportFluids");
            Object outTank = exportTanks.getClass().getMethod("getTankAt", int.class).invoke(exportTanks, 0);
            Class<?> tankCls = Class.forName("net.minecraftforge.fluids.IFluidTank");
            int curOut = (Integer) tankCls.getMethod("getFluidAmount").invoke(outTank);
            if (curOut > 8_000) {
                tankCls.getMethod("drain", int.class, boolean.class).invoke(outTank, 4_000, true);
            }
            int curIn = (Integer) tankCls.getMethod("getFluidAmount").invoke(inTank);
            if (curIn < 1_000) {
                fillSpecificTank(inTank, "l_2_refrigerant_hot", 4_000);
            }
        }

        if (boilerHeatHatch != null && !boilerGradesVerified) {
            if (boilerStage == 1) {
                boilerTopUpHu += topUpHeatHatchToTemp(boilerHeatHatch, 780);
            } else if (boilerStage == 3) {
                boilerTopUpHu += topUpHeatHatchToTemp(boilerHeatHatch, 1280);
            }
        } else if (boilerHeatHatch != null && serverGuiStage >= 1 && serverGuiStage <= SCREENSHOT_NAMES.length
                && boilerGradesVerified) {
            topUpHeatHatchToTemp(boilerHeatHatch, 1280);
            setPressureHatchPressure(boilerPressureHatch, 28_000_000.0D);
            drainAllMultiblockExportFluids(boiler);
            ensureMinMultiblockFluid(boiler, "water", 200, 1_000);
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

        Object[] fluidImports = (Object[]) gtMteHolder.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidExports = (Object[]) gtMteHolder.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] heatInputHatches = (Object[]) gtMteHolder.getField("HEAT_INPUT_HATCH").get(null);
        Object[] pressureHatches = (Object[]) coreMteHolder.getField("PRESSURE_HATCH").get(null);

        Object radiatorSample = coreMteHolder.getField("HEAT_RADIATOR").get(null);
        Class<?> radiatorCls = Class.forName(
                "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator");
        Object steelCasing = radiatorCls.getMethod("getCasingState").invoke(null);
        Object serpentine = radiatorCls.getMethod("getRadiatorElementState").invoke(radiatorSample);

        int zrx = px - 22;
        int zrz = pz - 12;
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> blockStateCls = Class.forName("net.minecraft.block.state.IBlockState");
        Method setBlockState = world.getClass().getMethod("func_180501_a", blockPosCls, blockStateCls, int.class);
        setBlockState.invoke(world, newBlockPos(zrx - 1, baseY, zrz), steelCasing, 3);
        zeroFluidAirRadiator = placeMetaTileEntity(world, newBlockPos(zrx, baseY, zrz), radiatorSample, north);
        zeroFluidAirHeatHatch = placeMetaTileEntity(world, newBlockPos(zrx + 1, baseY, zrz), heatInputHatches[1], north);
        setBlockState.invoke(world, newBlockPos(zrx - 1, baseY + 1, zrz), steelCasing, 3);
        setBlockState.invoke(world, newBlockPos(zrx, baseY + 1, zrz), serpentine, 3);
        setBlockState.invoke(world, newBlockPos(zrx + 1, baseY + 1, zrz), steelCasing, 3);
        setBlockState.invoke(world, newBlockPos(zrx - 1, baseY + 2, zrz), steelCasing, 3);
        setBlockState.invoke(world, newBlockPos(zrx, baseY + 2, zrz), steelCasing, 3);
        setBlockState.invoke(world, newBlockPos(zrx + 1, baseY + 2, zrz), steelCasing, 3);
        zeroFluidAirRadiator.getClass().getMethod("checkStructurePattern").invoke(zeroFluidAirRadiator);
        assertStructureFormed(zeroFluidAirRadiator, "ZERO_FLUID_AIR_RADIATOR");
        if (!queryMultiblockAbilityList(zeroFluidAirRadiator, false, "IMPORT_FLUIDS").isEmpty()
                || !queryMultiblockAbilityList(zeroFluidAirRadiator, false, "EXPORT_FLUIDS").isEmpty()) {
            throw new IllegalStateException("Zero-fluid bare AIR radiator unexpectedly reported fluid hatches");
        }
        topUpHeatHatchToTemp(zeroFluidAirHeatHatch, 500);

        modeRadiator = placeMetaTileEntity(world, newBlockPos(px - 12, baseY, pz - 12), radiatorSample, north);
        creativeAutoBuildMultiblock(player, modeRadiator, Collections.emptyMap());
        assertStructureFormed(modeRadiator, "AUTO_BUILD_MODE_RADIATOR");
        int autoImports = queryMultiblockAbilityList(modeRadiator, false, "IMPORT_FLUIDS").size();
        int autoExports = queryMultiblockAbilityList(modeRadiator, false, "EXPORT_FLUIDS").size();
        if (autoImports != 1 || autoExports != 1) {
            throw new IllegalStateException("Default HeatRadiator autoBuild must place 1+1 fluid hatches, got import="
                    + autoImports + " export=" + autoExports);
        }
        modeRadiatorHeatHatch = replaceFirstInputHeatHatch(world, modeRadiator, heatInputHatches[2]);
        replaceAllAbilityParts(world, modeRadiator, false, "IMPORT_FLUIDS", fluidImports[5], true);
        replaceAllAbilityParts(world, modeRadiator, false, "EXPORT_FLUIDS", fluidExports[5], true);
        modeRadiator.getClass().getMethod("checkStructurePattern").invoke(modeRadiator);
        assertStructureFormed(modeRadiator, "UPGRADED_MODE_RADIATOR");
        topUpHeatHatchToTemp(modeRadiatorHeatHatch, 500);
        radiatorStage = 0;
        radiatorSubTicks = 0;

        Map<String, Integer> sinkChannels = new HashMap<>();
        sinkChannels.put(queryStructureChannelName("STRUCTURE_WIDTH"), 7);
        sinkChannels.put(queryStructureChannelName("STRUCTURE_HEIGHT"), 9);
        condenserSinkRadiator = placeMetaTileEntity(world, newBlockPos(px, baseY, pz - 12), radiatorSample, north);
        creativeAutoBuildMultiblock(player, condenserSinkRadiator, sinkChannels);
        Object sinkInHatch = replaceFirstInputHeatHatch(world, condenserSinkRadiator, heatInputHatches[4]);
        condenserSinkRadiator.getClass().getMethod("checkStructurePattern").invoke(condenserSinkRadiator);
        assertStructureFormed(condenserSinkRadiator, "CONDENSER_SINK_RADIATOR");
        Object sinkHatchPos = invokeNoArg(sinkInHatch, "getPos");
        int shx = (Integer) invokeNoArg(sinkHatchPos, "func_177958_n", "getX");
        int shy = (Integer) invokeNoArg(sinkHatchPos, "func_177956_o", "getY");
        int shz = (Integer) invokeNoArg(sinkHatchPos, "func_177952_p", "getZ");
        Object copper = Class.forName("gregtech.api.unification.material.Materials").getField("Copper").get(null);
        Object regenSample = coreMteHolder.getField("L2_REFRIGERANT_REGENERATOR").get(null);
        regenerator = placeMetaTileEntity(world, newBlockPos(shx - 1, shy, shz - 1), regenSample, north);
        regenerator.getClass().getMethod("setOutputFacing", enumFacingCls).invoke(regenerator, south);
        placeHeatConductorSegment(world, newBlockPos(shx, shy, shz - 1), copper, 2, south, west);
        Object regenEnergy = resolveSingleblockEnergyContainer(regenerator);
        Class<?> iecCls = Class.forName("gregtech.api.capability.IEnergyContainer");
        long curEnergy = (Long) iecCls.getMethod("getEnergyStored").invoke(regenEnergy);
        if (curEnergy > 0L) {
            iecCls.getMethod("changeEnergy", long.class).invoke(regenEnergy, -curEnergy);
        }
        iecCls.getMethod("changeEnergy", long.class).invoke(regenEnergy, 20_000L);
        regeneratorInitialEnergy = (Long) iecCls.getMethod("getEnergyStored").invoke(regenEnergy);
        Object regenImports = invokeNoArg(regenerator, "getImportFluids");
        Object regenInTank = regenImports.getClass().getMethod("getTankAt", int.class).invoke(regenImports, 0);
        fillSpecificTank(regenInTank, "l_2_refrigerant_hot", 1_000);
        if (east == null) {
            throw new IllegalStateException("Unexpected null facing");
        }

        Object boilerSample = coreMteHolder.getField("HEAT_STEAM_BOILER").get(null);
        int bx = px + 16;
        int bz = pz - 12;
        Map<String, Integer> boilerChannels = new HashMap<>();
        boilerChannels.put(queryStructureChannelName("STRUCTURE_WIDTH"), 5);
        boilerChannels.put(queryStructureChannelName("STRUCTURE_HEIGHT"), 5);
        boilerChannels.put(queryStructureChannelName("STRUCTURE_LENGTH"), 5);
        boiler = placeMetaTileEntity(world, newBlockPos(bx, baseY, bz), boilerSample, north);
        creativeAutoBuildMultiblock(player, boiler, boilerChannels);
        assertStructureFormed(boiler, "DEFAULT_AUTO_BUILD_BOILER");
        if (!queryMultiblockAbilityList(boiler, true, "PRESSURE_CONTAINER").isEmpty()) {
            throw new IllegalStateException("Default HeatSteamBoiler autoBuild must place 0 pressure hatches");
        }
        boilerHeatHatch = replaceFirstInputHeatHatch(world, boiler, heatInputHatches[6]);
        replaceAllAbilityParts(world, boiler, false, "IMPORT_FLUIDS", fluidImports[6], false);
        replaceAllAbilityParts(world, boiler, false, "EXPORT_FLUIDS", fluidExports[6], false);
        Object boilerWallState = Class.forName(
                "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatSteamBoiler")
                .getMethod("getCasingState").invoke(null);
        boilerPressureHatch = placePressureHatchOnBoilerFace(world, boiler, bx, baseY, bz, boilerWallState,
                pressureHatches[3]);
        boiler.getClass().getMethod("checkStructurePattern").invoke(boiler);
        assertStructureFormed(boiler, "PRESSURE_EQUIPPED_BOILER");
        Object pContainer = invokeNoArg(boiler, "getPressureContainer");
        if (!(Boolean) invokeNoArg(pContainer, "isWritable")) {
            throw new IllegalStateException("Boiler pressure container is not writable after structure formation");
        }
        setBoilerMode(boiler, "HIGH_PRESSURE_STEAM");
        Object boilerLogic = getField(boiler, "recipeLogic").get(boiler);
        boilerLogic.getClass().getMethod("setHeat", int.class).invoke(boilerLogic, 650);
        topUpHeatHatchToTemp(boilerHeatHatch, 780);
        setPressureHatchPressure(boilerPressureHatch, 101_325.0D);
        insertMultiblockInputFluid(boiler, "water", 4);
        boilerStage = 0;
        boilerSubTicks = 0;

        LOGGER.info("GTQT_PHASE2C2_RIG_BUILT autoRadiatorImports=" + autoImports + " autoRadiatorExports=" + autoExports);
    }

    private void stepServerAssertions(Object player) throws Exception {
        if (!zeroFluidAirVerified && serverTicksAfterRig >= 6) {
            long dissipated = (Long) invokeNoArg(zeroFluidAirRadiator, "getLastTickDissipatedHeat");
            int area = (Integer) invokeNoArg(zeroFluidAirRadiator, "getArea");
            if (area == 1 && dissipated == 8L) {
                zeroFluidAirVerified = true;
                LOGGER.info("GTQT_PHASE2C2_ZERO_FLUID_AIR_RADIATOR_OK area=" + area + " dissipatedHuPerTick=" + dissipated);
            }
        }

        if (!radiatorModesVerified) {
            radiatorSubTicks++;
            if (radiatorStage == 0 && radiatorSubTicks >= 4) {
                long airDiss = (Long) invokeNoArg(modeRadiator, "getLastTickDissipatedHeat");
                int airLiters = (Integer) invokeNoArg(modeRadiator, "getLastTickConvertedFluidLiters");
                if (airDiss != 8L || airLiters != 0) {
                    throw new IllegalStateException("Radiator AIR mode mismatch: dissipated=" + airDiss
                            + " liters=" + airLiters);
                }
                setRadiatorMode(modeRadiator, "WATER");
                setHeatHatchExactTemp(modeRadiatorHeatHatch, 320);
                insertMultiblockInputFluid(modeRadiator, "water", 20);
                radiatorStage = 1;
                radiatorSubTicks = 0;
            } else if (radiatorStage == 1 && radiatorSubTicks >= 5) {
                int hotWaterOut = queryMultiblockFluidAmount(modeRadiator, "EXPORT_FLUIDS", "hot_water");
                int waterIn = queryMultiblockFluidAmount(modeRadiator, "IMPORT_FLUIDS", "water");
                if (hotWaterOut != 0 || waterIn != 20) {
                    throw new IllegalStateException("Radiator WATER mode converted below 333 K! hotWater="
                            + hotWaterOut + " water=" + waterIn);
                }
                topUpHeatHatchToTemp(modeRadiatorHeatHatch, 550);
                radiatorInitialHu = queryHeatStored(modeRadiatorHeatHatch);
                radiatorTopUpHu = 0L;
                radiatorStage = 2;
                radiatorSubTicks = 0;
            } else if (radiatorStage == 2) {
                int waterIn = queryMultiblockFluidAmount(modeRadiator, "IMPORT_FLUIDS", "water");
                int hotWaterOut = queryMultiblockFluidAmount(modeRadiator, "EXPORT_FLUIDS", "hot_water");
                if (waterIn == 0 && hotWaterOut == 20) {
                    long paidHu = radiatorInitialHu + radiatorTopUpHu - queryHeatStored(modeRadiatorHeatHatch);
                    if (paidHu != 80L) {
                        throw new IllegalStateException("Radiator WATER mode HU mismatch: expected 80, got " + paidHu);
                    }
                    drainAllMultiblockExportFluids(modeRadiator);
                    if (!setRadiatorMode(modeRadiator, "REFRIGERANT")) {
                        throw new IllegalStateException("Radiator rejected switch to REFRIGERANT after flushing");
                    }
                    topUpHeatHatchToTemp(modeRadiatorHeatHatch, 550);
                    radiatorInitialHu = queryHeatStored(modeRadiatorHeatHatch);
                    radiatorTopUpHu = 0L;
                    insertMultiblockInputFluid(modeRadiator, "l_2_refrigerant_cold", 64);
                    radiatorStage = 3;
                    radiatorSubTicks = 0;
                }
            } else if (radiatorStage == 3) {
                int coldIn = queryMultiblockFluidAmount(modeRadiator, "IMPORT_FLUIDS", "l_2_refrigerant_cold");
                int hotOut = queryMultiblockFluidAmount(modeRadiator, "EXPORT_FLUIDS", "l_2_refrigerant_hot");
                if (coldIn == 0 && hotOut == 64) {
                    long paidHu = radiatorInitialHu + radiatorTopUpHu - queryHeatStored(modeRadiatorHeatHatch);
                    if (paidHu != 64L) {
                        throw new IllegalStateException("Radiator REFRIGERANT mode HU mismatch: expected 64, got "
                                + paidHu);
                    }
                    radiatorModesVerified = true;
                    LOGGER.info("GTQT_PHASE2C2_RADIATOR_MODES_OK waterHotL=20 waterPaidHu=80 refrigHotL=" + hotOut
                            + " refrigPaidHu=" + paidHu);
                }
            }
        }

        if (!regeneratorLoopVerified) {
            Object importTanks = invokeNoArg(regenerator, "getImportFluids");
            Object inTank = importTanks.getClass().getMethod("getTankAt", int.class).invoke(importTanks, 0);
            Object exportTanks = invokeNoArg(regenerator, "getExportFluids");
            Object outTank = exportTanks.getClass().getMethod("getTankAt", int.class).invoke(exportTanks, 0);
            Class<?> tankCls = Class.forName("net.minecraftforge.fluids.IFluidTank");
            int hotRemaining = (Integer) tankCls.getMethod("getFluidAmount").invoke(inTank);
            int coldProduced = (Integer) tankCls.getMethod("getFluidAmount").invoke(outTank);
            Object workable = getField(regenerator, "workable").get(regenerator);
            int progress = (Integer) invokeNoArg(workable, "getProgress");
            if (hotRemaining == 0 && coldProduced == 1_000 && progress == 0 && serverTicksAfterRig >= 15) {
                Object regenEnergy = resolveSingleblockEnergyContainer(regenerator);
                long remainingEnergy = (Long) Class.forName("gregtech.api.capability.IEnergyContainer")
                        .getMethod("getEnergyStored").invoke(regenEnergy);
                long paidEu = regeneratorInitialEnergy - remainingEnergy;
                Object condenser = invokeNoArg(regenerator, "getCondenser");
                long batches = (Long) invokeNoArg(condenser, "getCumulativeCompletedBatches");
                long exportedHu = (Long) invokeNoArg(condenser, "getCumulativeExportedHu");
                long ambientHu = (Long) invokeNoArg(condenser, "getCumulativeAmbientDissipatedHu");
                long storedHu = (Long) invokeNoArg(condenser, "getHeatStored");
                long totalAccountedHu = exportedHu + ambientHu + storedHu;
                if (paidEu != 1_500L || batches != 10L || totalAccountedHu != 2_500L || exportedHu <= 0L) {
                    throw new IllegalStateException("L2 Regenerator balance mismatch: paidEu=" + paidEu
                            + " batches=" + batches + " exportedHu=" + exportedHu
                            + " ambientHu=" + ambientHu + " storedHu=" + storedHu);
                }
                regeneratorLoopVerified = true;
                LOGGER.info("GTQT_PHASE2C2_REGENERATOR_LOOP_OK coldOutL=" + coldProduced + " paidEu=" + paidEu
                        + " batches=" + batches + " exportedHu=" + exportedHu + " ambientHu=" + ambientHu
                        + " storedHu=" + storedHu);
            }
        }

        if (!boilerGradesVerified) {
            boilerSubTicks++;
            Object boilerLogic = getField(boiler, "recipeLogic").get(boiler);
            if (boilerStage == 0 && boilerSubTicks >= 8) {
                int hpOut = queryMultiblockFluidAmount(boiler, "EXPORT_FLUIDS", "high_pressure_steam");
                int waterIn = queryMultiblockFluidAmount(boiler, "IMPORT_FLUIDS", "water");
                if (hpOut != 0 || waterIn != 4) {
                    throw new IllegalStateException("Boiler produced HP steam below 1 MPa! hpOut=" + hpOut
                            + " waterIn=" + waterIn);
                }
                topUpHeatHatchToTemp(boilerHeatHatch, 780);
                boilerInitialHu = queryHeatStored(boilerHeatHatch);
                boilerTopUpHu = 0L;
                setPressureHatchPressure(boilerPressureHatch, 1_500_000.0D);
                boilerStage = 1;
                boilerSubTicks = 0;
            } else if (boilerStage == 1) {
                int waterIn = queryMultiblockFluidAmount(boiler, "IMPORT_FLUIDS", "water");
                int hpOut = queryMultiblockFluidAmount(boiler, "EXPORT_FLUIDS", "high_pressure_steam");
                Object nbt = invokeNoArg(boilerLogic, "serializeNBT");
                int excessWater = (Integer) nbt.getClass().getMethod("func_74762_e", String.class)
                        .invoke(nbt, "ExcessWater");
                int pendingSteam = (Integer) nbt.getClass().getMethod("func_74762_e", String.class)
                        .invoke(nbt, "PendingSteam");
                if (waterIn == 0 && excessWater == 0 && pendingSteam == 0 && hpOut > 0) {
                    long paidHu = boilerInitialHu + boilerTopUpHu - queryHeatStored(boilerHeatHatch);
                    if (hpOut != 320 || paidHu < 64_000L) {
                        throw new IllegalStateException("Boiler HP steam mismatch: hpOut=" + hpOut
                                + " (expected 320) paidHu=" + paidHu + " (min 64000)");
                    }
                    drainAllMultiblockExportFluids(boiler);
                    if (!setBoilerMode(boiler, "SUPERCRITICAL_STEAM")) {
                        throw new IllegalStateException("Boiler rejected switch to SUPERCRITICAL_STEAM");
                    }
                    boilerLogic.getClass().getMethod("setHeat", int.class).invoke(boilerLogic, 1000);
                    topUpHeatHatchToTemp(boilerHeatHatch, 1280);
                    insertMultiblockInputFluid(boiler, "water", 2);
                    boilerStage = 2;
                    boilerSubTicks = 0;
                }
            } else if (boilerStage == 2 && boilerSubTicks >= 8) {
                int scOut = queryMultiblockFluidAmount(boiler, "EXPORT_FLUIDS", "supercritical_steam");
                int waterIn = queryMultiblockFluidAmount(boiler, "IMPORT_FLUIDS", "water");
                if (scOut != 0 || waterIn != 2) {
                    throw new IllegalStateException("Boiler produced SC steam below 25 MPa! scOut=" + scOut
                            + " waterIn=" + waterIn);
                }
                topUpHeatHatchToTemp(boilerHeatHatch, 1280);
                boilerInitialHu = queryHeatStored(boilerHeatHatch);
                boilerTopUpHu = 0L;
                setPressureHatchPressure(boilerPressureHatch, 28_000_000.0D);
                boilerStage = 3;
                boilerSubTicks = 0;
            } else if (boilerStage == 3) {
                int waterIn = queryMultiblockFluidAmount(boiler, "IMPORT_FLUIDS", "water");
                int scOut = queryMultiblockFluidAmount(boiler, "EXPORT_FLUIDS", "supercritical_steam");
                Object nbt = invokeNoArg(boilerLogic, "serializeNBT");
                int excessWater = (Integer) nbt.getClass().getMethod("func_74762_e", String.class)
                        .invoke(nbt, "ExcessWater");
                int pendingSteam = (Integer) nbt.getClass().getMethod("func_74762_e", String.class)
                        .invoke(nbt, "PendingSteam");
                if (waterIn == 0 && excessWater == 0 && pendingSteam == 0 && scOut > 0) {
                    long paidHu = boilerInitialHu + boilerTopUpHu - queryHeatStored(boilerHeatHatch);
                    if (scOut != 80 || paidHu < 512_000L) {
                        throw new IllegalStateException("Boiler SC steam mismatch: scOut=" + scOut
                                + " (expected 80) paidHu=" + paidHu + " (min 512000)");
                    }
                    boilerGradesVerified = true;
                    LOGGER.info("GTQT_PHASE2C2_BOILER_GRADES_OK hpSteamL=320 scSteamL=" + scOut + " scPaidHu=" + paidHu);
                }
            }
        }

        boolean allLedgersDone = zeroFluidAirVerified && radiatorModesVerified
                && regeneratorLoopVerified && boilerGradesVerified;

        if (serverTicksAfterRig > 500 && !allLedgersDone) {
            throw new IllegalStateException("Timed out waiting for 2C-2 server ledgers: zeroFluidAir="
                    + zeroFluidAirVerified + " radiatorModes=" + radiatorModesVerified
                    + " regeneratorLoop=" + regeneratorLoopVerified + " boilerGrades=" + boilerGradesVerified);
        }

        if (allLedgersDone && !serverSummaryPrinted) {
            serverSummaryPrinted = true;
            LOGGER.info("GTQT_PHASE2C2_SERVER_RIG_OK tick=" + serverTicksAfterRig);
        }

        if (serverSummaryPrinted) {
            Object container = getField(player, "field_71070_bA", "openContainer").get(player);
            Object inventoryContainer = getField(player, "field_71069_bz", "inventoryContainer").get(player);
            boolean playerAtBaseContainer = container == null || container == inventoryContainer;
            if (playerAtBaseContainer && serverGuiStage < SCREENSHOT_NAMES.length) {
                serverGuiStage++;
                maintainRigSupplies();
                if (serverGuiStage == 1) {
                    openMui2Gui(player, modeRadiator);
                } else if (serverGuiStage == 2) {
                    openMui2Gui(player, regenerator);
                } else if (serverGuiStage == 3) {
                    openMui2Gui(player, boiler);
                }
            } else if (playerAtBaseContainer && serverGuiStage == SCREENSHOT_NAMES.length) {
                serverGuiStage = SCREENSHOT_NAMES.length + 1;
                pauseControllable(modeRadiator);
                pauseSingleblockRegenerator(regenerator);
                pauseControllable(boiler);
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
                LOGGER.info("GTQT_PACK_CLIENT_OK phase=phase2c2 user=" + USER + " uuid=" + id
                        + " port=" + peer.getPort() + " screenshots=" + capturedScreenshots
                        + " validChunkTicks=" + clientValidChunkTicks);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientClosingNetwork = network;
            }
        } catch (Throwable t) {
            clientFinished = true;
            LOGGER.error("GTQT_PHASE2C2_SCREENSHOT_FAILED error=" + t, t);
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

            File dir = new File(System.getProperty("gtqt.phase2c2.screenshots", "phase2c2-screenshots"));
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
            LOGGER.info("GTQT_PHASE2C2_SCREENSHOT_OK file=" + fileName + " width=" + img.getWidth()
                    + " height=" + img.getHeight() + " bytes=" + out.length()
                    + " distinctColors=" + distinctColors + " target=" + verifiedTarget);
        } catch (Throwable t) {
            LOGGER.error("GTQT_PHASE2C2_SCREENSHOT_FAILED file=" + fileName + " error=" + t, t);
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

        if (stageIndex == 0) {
            Class<?> cls = Class.forName(
                    "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator");
            return cls.isInstance(mte) ? "MetaTileEntityHeatRadiator" : null;
        }
        if (stageIndex == 1) {
            Class<?> cls = Class.forName(
                    "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityL2RefrigerantRegenerator");
            return cls.isInstance(mte) ? "MetaTileEntityL2RefrigerantRegenerator" : null;
        }
        if (stageIndex == 2) {
            Class<?> cls = Class.forName(
                    "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatSteamBoiler");
            return cls.isInstance(mte) ? "MetaTileEntityHeatSteamBoiler" : null;
        }
        return null;
    }

    private static boolean setRadiatorMode(Object radiator, String modeName) throws Exception {
        Class<?> modeCls = Class.forName(
                "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator$CoolingMode");
        Object mode = modeCls.getField(modeName).get(null);
        return (Boolean) radiator.getClass().getMethod("setCoolingMode", modeCls).invoke(radiator, mode);
    }

    private static boolean setBoilerMode(Object boiler, String modeName) throws Exception {
        Class<?> modeCls = Class.forName(
                "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatSteamBoiler$BoilerSteamMode");
        Object mode = modeCls.getField(modeName).get(null);
        return (Boolean) boiler.getClass().getMethod("setSteamMode", modeCls).invoke(boiler, mode);
    }

    private static Object placePressureHatchOnBoilerFace(Object world, Object boiler, int bx, int by, int bz,
                                                         Object boilerWallState, Object pressureHatchSample)
            throws Exception {
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> blockStateCls = Class.forName("net.minecraft.block.state.IBlockState");
        Object glassBlock = Class.forName("net.minecraft.init.Blocks").getField("field_150359_w").get(null);
        Object glassState = glassBlock.getClass().getMethod("func_176223_P").invoke(glassBlock);
        Method getState = world.getClass().getMethod("func_180495_p", blockPosCls);
        Method setState = world.getClass().getMethod("func_180501_a", blockPosCls, blockStateCls, int.class);
        for (int dy = 1; dy <= 3; dy++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int dx = -2; dx <= 2; dx++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    Object pos = newBlockPos(bx + dx, by + dy, bz + dz);
                    Object state = getState.invoke(world, pos);
                    if (!boilerWallState.equals(state) && !glassState.equals(state)) {
                        continue;
                    }
                    Object facing = resolveOutwardAirFacing(world, pos, null);
                    Object placed = placeMetaTileEntity(world, pos, pressureHatchSample, facing);
                    boiler.getClass().getMethod("checkStructurePattern").invoke(boiler);
                    if ((Boolean) invokeNoArg(boiler, "isStructureFormed")
                            && !queryMultiblockAbilityList(boiler, true, "PRESSURE_CONTAINER").isEmpty()) {
                        return placed;
                    }
                    setState.invoke(world, pos, state, 3);
                    boiler.getClass().getMethod("checkStructurePattern").invoke(boiler);
                }
            }
        }
        throw new IllegalStateException("No valid FACE position accepted PRESSURE_HATCH on HeatSteamBoiler");
    }

    private static void setPressureHatchPressure(Object hatchMte, double targetPressurePa) throws Exception {
        Object cap = Class.forName("meowmel.gtqtcore.api.capability.GTQTTileCapabilities")
                .getField("CAPABILITY_PRESSURE_CONTAINER").get(null);
        Class<?> capCls = Class.forName("net.minecraftforge.common.capabilities.Capability");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object pContainer = hatchMte.getClass().getMethod("getCapability", capCls, enumFacingCls)
                .invoke(hatchMte, cap, null);
        if (pContainer == null) {
            throw new IllegalStateException("Missing CAPABILITY_PRESSURE_CONTAINER on " + hatchMte);
        }
        Class<?> pcCls = Class.forName("meowmel.gtqtcore.api.capability.IPressureContainer");
        double volume = (Double) pcCls.getMethod("getVolume").invoke(pContainer);
        double curParticles = (Double) pcCls.getMethod("getParticles").invoke(pContainer);
        double targetParticles = targetPressurePa * volume;
        double delta = targetParticles - curParticles;
        if (Math.abs(delta) > 0.5D) {
            pcCls.getMethod("changeParticles", double.class, boolean.class).invoke(pContainer, delta, false);
        }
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

    private static String queryStructureChannelName(String fieldName) throws Exception {
        Object channel = Class.forName("gregtech.api.pattern.casing.GTStructureChannels")
                .getField(fieldName).get(null);
        return (String) invokeNoArg(channel, "getName");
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

    private static void replaceAllAbilityParts(Object world, Object controller, boolean gtqtAbility,
                                               String abilityField, Object replacementSample,
                                               boolean outwardSideWallFacing) throws Exception {
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
        Class<?> holderCls = Class.forName(gtqtAbility
                ? "meowmel.gtqtcore.api.metatileentity.multiblock.GTQTMultiblockAbility"
                : "gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object targetAbility = holderCls.getField(abilityField).get(null);
        Class<?> abilityPartCls = Class.forName("gregtech.api.metatileentity.multiblock.IMultiblockAbilityPart");
        Collection<?> rawParts = (Collection<?>) invokeNoArg(controller, "getMultiblockParts");
        List<Object> matchingParts = new ArrayList<>();
        for (Object part : rawParts) {
            if (abilityPartCls.isInstance(part)) {
                List<?> abilities = (List<?>) invokeNoArg(part, "getAbilities");
                if (abilities != null && abilities.contains(targetAbility)) {
                    matchingParts.add(part);
                }
            }
        }
        Object ctrlPos = invokeNoArg(controller, "getPos");
        int ctrlX = (Integer) ctrlPos.getClass().getMethod("func_177958_n").invoke(ctrlPos);
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object west = enumFacingCls.getField("WEST").get(null);
        Object east = enumFacingCls.getField("EAST").get(null);
        for (Object partMte : matchingParts) {
            Object pos = invokeNoArg(partMte, "getPos");
            Object facing = invokeNoArg(partMte, "getFrontFacing");
            if (outwardSideWallFacing) {
                int partX = (Integer) pos.getClass().getMethod("func_177958_n").invoke(pos);
                if (partX < ctrlX) {
                    facing = west;
                } else if (partX > ctrlX) {
                    facing = east;
                } else {
                    facing = resolveOutwardAirFacing(world, pos, facing);
                }
            }
            placeMetaTileEntity(world, pos, replacementSample, facing);
        }
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
    }

    private static Object resolvePartMte(Object abilityInstance) throws Exception {
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        if (mteCls.isInstance(abilityInstance)) {
            return abilityInstance;
        }
        return invokeNoArg(abilityInstance, "getMetaTileEntity");
    }

    private static void fillSpecificTank(Object tank, String fluidName, int amountMb) throws Exception {
        Class<?> fluidRegCls = Class.forName("net.minecraftforge.fluids.FluidRegistry");
        Object fluidStack = fluidRegCls.getMethod("getFluidStack", String.class, int.class)
                .invoke(null, fluidName, amountMb);
        if (fluidStack == null) {
            throw new IllegalStateException("Fluid not registered: " + fluidName);
        }
        Class<?> fluidStackCls = Class.forName("net.minecraftforge.fluids.FluidStack");
        Class.forName("net.minecraftforge.fluids.IFluidTank")
                .getMethod("fill", fluidStackCls, boolean.class)
                .invoke(tank, fluidStack, true);
    }

    private static void ensureMinMultiblockFluid(Object controller, String fluidName,
                                                 int minAmount, int targetAmount) throws Exception {
        int current = queryMultiblockFluidAmount(controller, "IMPORT_FLUIDS", fluidName);
        if (current < minAmount && targetAmount > current) {
            insertMultiblockInputFluid(controller, fluidName, targetAmount - current);
        }
    }

    private static int queryMultiblockFluidAmount(Object controller, String abilityField, String fluidName)
            throws Exception {
        List<?> tanks = queryMultiblockAbilityList(controller, false, abilityField);
        Class<?> tankCls = Class.forName("net.minecraftforge.fluids.IFluidTank");
        int sum = 0;
        for (Object tank : tanks) {
            Object fs = tankCls.getMethod("getFluid").invoke(tank);
            if (fs != null) {
                Object fluid = invokeNoArg(fs, "getFluid");
                if (fluidName.equals(invokeNoArg(fluid, "getName"))) {
                    sum += fs.getClass().getField("amount").getInt(fs);
                }
            }
        }
        return sum;
    }

    private static void drainAllMultiblockExportFluids(Object controller) throws Exception {
        List<?> tanks = queryMultiblockAbilityList(controller, false, "EXPORT_FLUIDS");
        Class<?> tankCls = Class.forName("net.minecraftforge.fluids.IFluidTank");
        for (Object tank : tanks) {
            tankCls.getMethod("drain", int.class, boolean.class).invoke(tank, Integer.MAX_VALUE, true);
        }
    }

    private static void setHeatHatchExactTemp(Object hatchMte, int targetTempK) throws Exception {
        Object heatable = resolveHeatable(hatchMte);
        Object ledger = invokeNoArg(heatable, "getSensibleHeatLedger");
        Object spec = invokeNoArg(ledger, "spec");
        Class<?> ledgerCls = Class.forName("gregtech.api.heat.SensibleHeatLedger");
        Class<?> specCls = Class.forName("gregtech.api.heat.HeatBodySpec");
        double minHu = (Double) ledgerCls.getMethod("minimumHu", specCls, double.class)
                .invoke(null, spec, (double) targetTempK);
        long targetHu = Math.max(1L, (long) Math.floor(minHu));
        heatable.getClass().getMethod("setHeatStored", long.class).invoke(heatable, targetHu);
    }

    private static long topUpHeatHatchToTemp(Object hatchMte, int targetTempK) throws Exception {
        Object heatable = resolveHeatable(hatchMte);
        Object ledger = invokeNoArg(heatable, "getSensibleHeatLedger");
        Object spec = invokeNoArg(ledger, "spec");
        Class<?> ledgerCls = Class.forName("gregtech.api.heat.SensibleHeatLedger");
        Class<?> specCls = Class.forName("gregtech.api.heat.HeatBodySpec");
        double minHu = (Double) ledgerCls.getMethod("minimumHu", specCls, double.class)
                .invoke(null, spec, targetTempK + 0.5D);
        long targetHu = (long) Math.ceil(minHu);
        long cap = (Long) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getHeatCapacity").invoke(heatable);
        targetHu = Math.min(cap, targetHu);
        long current = (Long) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getHeatStored").invoke(heatable);
        if (targetHu <= current) {
            if (targetHu < current && current > 0) {
                heatable.getClass().getMethod("setHeatStored", long.class).invoke(heatable, targetHu);
            }
            return 0L;
        }
        long delta = targetHu - current;
        heatable.getClass().getMethod("setHeatStored", long.class).invoke(heatable, targetHu);
        return delta;
    }

    private static void assertStructureFormed(Object controller, String label) throws Exception {
        boolean formed = (Boolean) invokeNoArg(controller, "isStructureFormed");
        if (!formed) {
            throw new IllegalStateException("Multiblock structure failed to form: " + label);
        }
    }

    private static Object replaceFirstInputHeatHatch(Object world, Object controller, Object replacementSample)
            throws Exception {
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
        List<?> hatches = new ArrayList<>(queryMultiblockAbilityList(controller, false, "INPUT_HEAT"));
        if (hatches.isEmpty()) {
            throw new IllegalStateException("Controller missing INPUT_HEAT hatch: " + controller);
        }
        Object oldHatchMte = resolvePartMte(hatches.get(0));
        Object pos = invokeNoArg(oldHatchMte, "getPos");
        Object facing = resolveOutwardAirFacing(world, pos, invokeNoArg(oldHatchMte, "getFrontFacing"));
        Object placed = placeMetaTileEntity(world, pos, replacementSample, facing);
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
        return placed;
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
        int remaining = amountMb;
        for (Object tank : tanks) {
            if (remaining <= 0) break;
            Object chunk = fluidRegCls.getMethod("getFluidStack", String.class, int.class)
                    .invoke(null, fluidName, remaining);
            int filled = (Integer) Class.forName("net.minecraftforge.fluids.IFluidTank")
                    .getMethod("fill", fluidStackCls, boolean.class)
                    .invoke(tank, chunk, true);
            remaining -= filled;
        }
        if (remaining > 0) {
            throw new IllegalStateException("Failed to fill " + amountMb + " mB of " + fluidName
                    + ", remaining=" + remaining);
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

    private static void pauseSingleblockRegenerator(Object mte) throws Exception {
        if (mte == null) return;
        Object workable = getField(mte, "workable").get(mte);
        Class.forName("gregtech.api.capability.IControllable")
                .getMethod("setWorkingEnabled", boolean.class).invoke(workable, false);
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
