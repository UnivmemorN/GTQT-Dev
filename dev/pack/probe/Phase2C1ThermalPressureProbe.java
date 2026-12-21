package gtqtdev.phase2c1probe;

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

@Mod(modid = "gtqtphase2c1thermalpressureprobe", version = "1", acceptableRemoteVersions = "*")
public final class Phase2C1ThermalPressureProbe {

    private static final Logger LOGGER = LogManager.getLogger("gtqtphase2c1thermalpressureprobe");
    private static final String USER = "Pack19Probe";

    private static final String[] SCREENSHOT_NAMES = {
            "01_mega_steam_turbine_capped_mui2.png",
            "02_heat_exchanger_solar_salt_mui2.png",
            "03_heat_chemical_solar_salt_charge_mui2.png"
    };

    private boolean enabled;
    private boolean loadComplete;

    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private int serverTicksAfterRig;
    private int serverGuiStage;
    private boolean serverSummaryPrinted;

    private Object largeTurbine;
    private int largeTurbineInitialSteamLiters;
    private long largeTurbineDeliveredEu;
    private int largeTurbineHolderRawEff;
    private int largeTurbineDisplayedEff;
    private boolean largeTurbineCapVerified;

    private Object megaTurbine;
    private int megaTurbineInitialSteamLiters;
    private long megaTurbineDeliveredEu;
    private int megaTurbineHolderRawEff;
    private int megaTurbineDisplayedEff;
    private boolean megaTurbineCapVerified;

    private Object saltExchanger;
    private boolean exchangerColdLowVerified;
    private boolean exchangerWarmHighSeeded;
    private boolean exchangerWarmHighVerified;

    private Object coolantExchanger;
    private boolean exchangerCoolantVerified;

    private Object chemReactor;
    private Object chemHeatHatch;
    private int chemStage;
    private long chemInitialHu;
    private long chemTopUpHu;
    private boolean saltChargeVerified;

    private Object lavaFurnace;
    private Object lavaHeatHatch;
    private long lavaInitialHu;
    private long lavaTopUpHu;
    private boolean lavaFloorVerified;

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
        this.enabled = Boolean.getBoolean("gtqt.phase2c1.probe");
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
                verifyRegistryAndElectricSteamFloor();
                buildServerTestRig(world, player);
                serverRigBuilt = true;
                maintainRigSupplies();
                return;
            }

            serverTicksAfterRig++;
            drainDynamoAndCountDeliveredEu();
            stepServerAssertions(world, player);
        } catch (Throwable t) {
            failServerRig(t);
        }
    }

    private void failServerRig(Throwable t) {
        serverRigFailed = true;
        LOGGER.error("GTQT_PHASE2C1_SERVER_RIG_FAILED tick=" + serverTicksAfterRig + " error="
                + t.getClass().getName() + ":" + t.getMessage(), t);
    }

    private void verifyRegistryAndElectricSteamFloor() throws Exception {
        Class<?> fluidRegCls = Class.forName("net.minecraftforge.fluids.FluidRegistry");
        Method getFluid = fluidRegCls.getMethod("getFluid", String.class);
        String[] mediaNames = {
                "solar_salt_cold", "solar_salt_hot",
                "l_2_refrigerant_cold", "l_2_refrigerant_hot",
                "hot_water"
        };
        int[] expectedTemps = { 1023, 1073, 180, 280, 333 };
        for (int i = 0; i < mediaNames.length; i++) {
            Object fluid = getFluid.invoke(null, mediaNames[i]);
            if (fluid == null) {
                throw new IllegalStateException("Missing registered thermal carrier fluid: " + mediaNames[i]);
            }
            int temp = (Integer) fluid.getClass().getMethod("getTemperature").invoke(fluid);
            if (temp != expectedTemps[i]) {
                throw new IllegalStateException("Fluid " + mediaNames[i] + " temperature=" + temp
                        + " != expected " + expectedTemps[i]);
            }
        }

        Object heaterMap = Class.forName("gregtech.api.recipes.RecipeMaps")
                .getField("FLUID_HEATER_RECIPES").get(null);
        Collection<?> recipes = (Collection<?>) heaterMap.getClass().getMethod("getRecipeList").invoke(heaterMap);
        Class<?> steamEnergyCls = Class.forName("gregtech.api.recipes.SteamEnergy");
        Class<?> fluidCls = Class.forName("net.minecraftforge.fluids.Fluid");
        Method forFluid = steamEnergyCls.getMethod("forFluid", fluidCls);
        Method heatingCost = steamEnergyCls.getMethod("heatingCost", long.class);

        int checkedSteamHeaterRecipes = 0;
        for (Object recipe : recipes) {
            List<?> outs = (List<?>) invokeNoArg(recipe, "getFluidOutputs");
            long eut = Math.abs(((Number) invokeNoArg(recipe, "getEUt")).longValue());
            int duration = ((Number) invokeNoArg(recipe, "getDuration")).intValue();
            long paid = eut * (long) duration;
            for (Object out : outs) {
                Object outFluid = invokeNoArg(out, "getFluid");
                Object se = forFluid.invoke(null, outFluid);
                if (se != null) {
                    int amount = out.getClass().getField("amount").getInt(out);
                    long floor = (Long) heatingCost.invoke(se, (long) amount);
                    if (paid < floor) {
                        throw new IllegalStateException("Electric FLUID_HEATER steam recipe below floor: fluid="
                                + invokeNoArg(outFluid, "getName") + " amount=" + amount
                                + " paid=" + paid + " < floor=" + floor);
                    }
                    checkedSteamHeaterRecipes++;
                }
            }
        }
        if (checkedSteamHeaterRecipes < 8) {
            throw new IllegalStateException("Expected >= 8 steam recipes in FLUID_HEATER_RECIPES, found "
                    + checkedSteamHeaterRecipes);
        }
        LOGGER.info("GTQT_PHASE2C1_REGISTRY_RECIPES_OK media=5 steamHeaterRecipes=" + checkedSteamHeaterRecipes);
    }

    private void drainDynamoAndCountDeliveredEu() throws Exception {
        if (largeTurbine != null && !largeTurbineCapVerified) {
            largeTurbineDeliveredEu += drainMultiblockOutputEnergy(largeTurbine);
        } else if (largeTurbine != null) {
            drainMultiblockOutputEnergy(largeTurbine);
        }
        if (megaTurbine != null && !megaTurbineCapVerified) {
            megaTurbineDeliveredEu += drainMultiblockOutputEnergy(megaTurbine);
        } else if (megaTurbine != null) {
            drainMultiblockOutputEnergy(megaTurbine);
        }
    }

    private void maintainRigSupplies() throws Exception {
        drainDynamoAndCountDeliveredEu();
        keepRotorsAtMaxSpeed(largeTurbine, false);
        keepRotorsAtMaxSpeed(megaTurbine, true);
        if (chemHeatHatch != null && chemStage == 1 && !saltChargeVerified) {
            chemTopUpHu += topUpHeatHatchToTemp(chemHeatHatch, 1250);
        } else if (chemHeatHatch != null && saltChargeVerified) {
            topUpHeatHatchToTemp(chemHeatHatch, 1250);
        }
        if (lavaHeatHatch != null && !lavaFloorVerified) {
            lavaTopUpHu += topUpHeatHatchToTemp(lavaHeatHatch, 1420);
        }
        if (serverGuiStage >= 1 && serverGuiStage <= SCREENSHOT_NAMES.length && megaTurbineCapVerified && megaTurbine != null) {
            drainAllMultiblockExportFluids(megaTurbine);
            ensureMinMultiblockFluid(megaTurbine, "high_pressure_steam", 700_000, 1_500_000);
        }
        if (serverGuiStage >= 1 && serverGuiStage <= SCREENSHOT_NAMES.length && exchangerWarmHighVerified && saltExchanger != null) {
            drainAllMultiblockExportFluids(saltExchanger);
            ensureDistinctTwoInputFluids(saltExchanger, "distilled_water", 2_000, "solar_salt_hot", 20_000);
        }
        if (serverGuiStage >= 1 && serverGuiStage <= SCREENSHOT_NAMES.length && saltChargeVerified && chemReactor != null) {
            drainAllMultiblockExportFluids(chemReactor);
            ensureMinMultiblockFluid(chemReactor, "solar_salt_cold", 1_000, 4_000);
        }
    }

    private void buildServerTestRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(getField(player, "field_70165_t", "posX").getDouble(player));
        int baseY = Math.max(8, (int) Math.floor(getField(player, "field_70163_u", "posY").getDouble(player)));
        int pz = (int) Math.floor(getField(player, "field_70161_v", "posZ").getDouble(player));

        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object north = enumFacingCls.getField("NORTH").get(null);
        Class<?> gtMteHolder = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMteHolder = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");

        Object[] fluidImports = (Object[]) gtMteHolder.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidExports = (Object[]) gtMteHolder.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] energyOutputs16A = (Object[]) gtMteHolder.getField("ENERGY_OUTPUT_HATCH_16A").get(null);
        Object[] rotorHolders = (Object[]) gtMteHolder.getField("ROTOR_HOLDER").get(null);
        Object[] heatInputHatches = (Object[]) gtMteHolder.getField("HEAT_INPUT_HATCH").get(null);
        Object[] itemImports = (Object[]) gtMteHolder.getField("ITEM_IMPORT_BUS").get(null);
        Object[] reinforcedHolders = (Object[]) coreMteHolder.getField("REINFORCE_ROTOR_HOLDER").get(null);
        Object autoMaint = gtMteHolder.getField("AUTO_MAINTENANCE_HATCH").get(null);

        Object neutroniumRotor = createNeutroniumRotorStack();

        Object largeTurbineSample = gtMteHolder.getField("LARGE_STEAM_TURBINE").get(null);
        largeTurbine = placeMetaTileEntity(world, newBlockPos(px - 22, baseY + 1, pz - 14), largeTurbineSample, north);
        creativeAutoBuildMultiblock(player, largeTurbine, Collections.emptyMap());
        replaceAllAbilityParts(world, largeTurbine, false, "ROTOR_HOLDER", rotorHolders[1], true);
        replaceAllAbilityParts(world, largeTurbine, false, "OUTPUT_ENERGY", energyOutputs16A[8], false);
        replaceAllAbilityParts(world, largeTurbine, false, "IMPORT_FLUIDS", fluidImports[8], false);
        replaceAllAbilityParts(world, largeTurbine, false, "EXPORT_FLUIDS", fluidExports[8], false);
        replaceAllAbilityParts(world, largeTurbine, false, "MAINTENANCE_HATCH", autoMaint, false);
        largeTurbine.getClass().getMethod("checkStructurePattern").invoke(largeTurbine);
        assertStructureFormed(largeTurbine, "LARGE_STEAM_TURBINE");
        installAndSpinRotors(world, largeTurbine, false, neutroniumRotor);
        Object largeHolder = invokeNoArg(largeTurbine, "getRotorHolder");
        largeTurbineHolderRawEff = (Integer) invokeNoArg(largeHolder, "getTotalEfficiency");
        Object largeLogic = invokeNoArg(largeTurbine, "getRecipeMapWorkable");
        Method largeDispEffM = largeLogic.getClass().getDeclaredMethod("displayedEfficiency",
                Class.forName("gregtech.api.capability.IRotorHolder"));
        largeDispEffM.setAccessible(true);
        largeTurbineDisplayedEff = (Integer) largeDispEffM.invoke(largeLogic, largeHolder);
        if (largeTurbineHolderRawEff <= 250 || largeTurbineDisplayedEff != 250) {
            throw new IllegalStateException("Unexpected Large Steam Turbine efficiencies: raw="
                    + largeTurbineHolderRawEff + " displayed=" + largeTurbineDisplayedEff);
        }
        drainMultiblockOutputEnergy(largeTurbine);
        largeTurbineInitialSteamLiters = 200_000;
        insertMultiblockInputFluid(largeTurbine, "steam", largeTurbineInitialSteamLiters);

        Object megaTurbineSample = coreMteHolder.getField("MEGA_HIGH_PRESSURE_STEAM_TURBINE").get(null);
        megaTurbine = placeMetaTileEntity(world, newBlockPos(px - 8, baseY + 4, pz - 14), megaTurbineSample, north);
        creativeAutoBuildMultiblock(player, megaTurbine, Collections.emptyMap());
        Object megaCasing = invokeNoArg(megaTurbine, "getCasingBlock");
        replaceAllAbilityParts(world, megaTurbine, true, "REINFORCED_ROTOR_HOLDER", reinforcedHolders[1], true);
        if (queryMultiblockAbilityList(megaTurbine, false, "OUTPUT_ENERGY").isEmpty()) {
            addExtraHatchOnFrontWall(world, px - 8, baseY + 4, pz - 14, 2, 2, megaCasing, energyOutputs16A[8]);
        } else {
            replaceAllAbilityParts(world, megaTurbine, false, "OUTPUT_ENERGY", energyOutputs16A[8], false);
        }
        replaceAllAbilityParts(world, megaTurbine, false, "IMPORT_FLUIDS", fluidImports[8], false);
        replaceAllAbilityParts(world, megaTurbine, false, "EXPORT_FLUIDS", fluidExports[8], false);
        replaceAllAbilityParts(world, megaTurbine, false, "MAINTENANCE_HATCH", autoMaint, false);
        megaTurbine.getClass().getMethod("checkStructurePattern").invoke(megaTurbine);
        assertStructureFormed(megaTurbine, "MEGA_HIGH_PRESSURE_STEAM_TURBINE");
        Class<?> rotorModeCls = Class.forName("meowmel.gtqtcore.api.capability.RotorMode");
        Object highSpeedMode = rotorModeCls.getField("HIGH_SPEED").get(null);
        megaTurbine.getClass().getMethod("setMode", rotorModeCls).invoke(megaTurbine, highSpeedMode);
        installAndSpinRotors(world, megaTurbine, true, neutroniumRotor);
        List<?> megaHolders = queryMultiblockAbilityList(megaTurbine, true, "REINFORCED_ROTOR_HOLDER");
        megaTurbineHolderRawEff = (Integer) invokeNoArg(megaHolders.get(0), "getTotalEfficiency");
        Object megaLogic = invokeNoArg(megaTurbine, "getRecipeMapWorkable");
        Method megaDispEffM = megaLogic.getClass().getDeclaredMethod("displayedEfficiency",
                Class.forName("gregtech.api.capability.IRotorHolder"));
        megaDispEffM.setAccessible(true);
        megaTurbineDisplayedEff = (Integer) megaDispEffM.invoke(megaLogic, megaHolders.get(0));
        if (megaTurbineHolderRawEff <= 250 || megaTurbineDisplayedEff != 250) {
            throw new IllegalStateException("Unexpected Mega Steam Turbine efficiencies: raw="
                    + megaTurbineHolderRawEff + " displayed=" + megaTurbineDisplayedEff);
        }
        drainMultiblockOutputEnergy(megaTurbine);
        megaTurbineInitialSteamLiters = 1_000_000;
        insertMultiblockInputFluid(megaTurbine, "high_pressure_steam", megaTurbineInitialSteamLiters);

        Object exchangerSample = coreMteHolder.getField("HEAT_EXCHANGER").get(null);
        Object tiCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.misc.MetaTileEntityHeatExchanger")
                .getMethod("getCasingState").invoke(null);
        saltExchanger = placeMetaTileEntity(world, newBlockPos(px + 8, baseY + 1, pz - 14), exchangerSample, north);
        creativeAutoBuildMultiblock(player, saltExchanger, Collections.emptyMap());
        replaceAllAbilityParts(world, saltExchanger, false, "IMPORT_FLUIDS", fluidImports[6], false);
        replaceAllAbilityParts(world, saltExchanger, false, "EXPORT_FLUIDS", fluidExports[6], false);
        addExtraHatchOnCasing(world, px + 8, baseY + 1, pz - 14, 1, 3, 2, tiCasing, fluidImports[6]);
        addExtraHatchOnCasing(world, px + 8, baseY + 1, pz - 14, 1, 3, 2, tiCasing, fluidExports[6]);
        saltExchanger.getClass().getMethod("checkStructurePattern").invoke(saltExchanger);
        assertStructureFormed(saltExchanger, "HEAT_EXCHANGER_SALT");
        fillDistinctTwoInputFluids(saltExchanger, "distilled_water", 2, "solar_salt_hot", 125);

        coolantExchanger = placeMetaTileEntity(world, newBlockPos(px + 16, baseY + 1, pz - 14), exchangerSample, north);
        creativeAutoBuildMultiblock(player, coolantExchanger, Collections.emptyMap());
        replaceAllAbilityParts(world, coolantExchanger, false, "IMPORT_FLUIDS", fluidImports[6], false);
        replaceAllAbilityParts(world, coolantExchanger, false, "EXPORT_FLUIDS", fluidExports[6], false);
        addExtraHatchOnCasing(world, px + 16, baseY + 1, pz - 14, 1, 3, 2, tiCasing, fluidImports[6]);
        addExtraHatchOnCasing(world, px + 16, baseY + 1, pz - 14, 1, 3, 2, tiCasing, fluidExports[6]);
        coolantExchanger.getClass().getMethod("checkStructurePattern").invoke(coolantExchanger);
        assertStructureFormed(coolantExchanger, "HEAT_EXCHANGER_COOLANT");
        setExchangerWarmHeat(coolantExchanger, 3000);
        fillDistinctTwoInputFluids(coolantExchanger, "distilled_water", 200, "hot_water_coolant", 1000);

        Object chemSample = coreMteHolder.getField("HEAT_CHEMICAL_REACTOR").get(null);
        Object steelCasing = Class.forName(
                "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatChemicalReactor")
                .getMethod("getCasingState").invoke(null);
        chemReactor = placeMetaTileEntity(world, newBlockPos(px + 8, baseY + 2, pz + 8), chemSample, north);
        creativeAutoBuildMultiblock(player, chemReactor, Collections.emptyMap());
        chemHeatHatch = replaceFirstInputHeatHatch(world, chemReactor, heatInputHatches[4]);
        ensureFluidHatchAbility(world, chemReactor, px + 8, baseY + 1, pz + 8, 1, 2, 2, steelCasing,
                "IMPORT_FLUIDS", fluidImports[5]);
        ensureFluidHatchAbility(world, chemReactor, px + 8, baseY + 1, pz + 8, 1, 2, 2, steelCasing,
                "EXPORT_FLUIDS", fluidExports[5]);
        chemReactor.getClass().getMethod("checkStructurePattern").invoke(chemReactor);
        assertStructureFormed(chemReactor, "HEAT_CHEMICAL_REACTOR");
        topUpHeatHatchToTemp(chemHeatHatch, 1050);
        insertMultiblockInputFluid(chemReactor, "solar_salt_cold", 50);
        chemStage = 0;

        Object lavaSample = coreMteHolder.getField("HEAT_LAVA_FURNACE").get(null);
        lavaFurnace = placeMetaTileEntity(world, newBlockPos(px + 16, baseY + 2, pz + 8), lavaSample, north);
        creativeAutoBuildMultiblock(player, lavaFurnace, Collections.emptyMap());
        lavaHeatHatch = replaceFirstInputHeatHatch(world, lavaFurnace, heatInputHatches[5]);
        replaceAllAbilityParts(world, lavaFurnace, false, "IMPORT_ITEMS", itemImports[3], false);
        replaceAllAbilityParts(world, lavaFurnace, false, "EXPORT_FLUIDS", fluidExports[5], false);
        lavaFurnace.getClass().getMethod("checkStructurePattern").invoke(lavaFurnace);
        assertStructureFormed(lavaFurnace, "HEAT_LAVA_FURNACE");
        topUpHeatHatchToTemp(lavaHeatHatch, 1420);
        lavaInitialHu = queryHeatStored(lavaHeatHatch);
        lavaTopUpHu = 0L;
        insertMultiblockCobblestone(lavaFurnace, 1);

        LOGGER.info("GTQT_PHASE2C1_RIG_BUILT largeRawEff=" + largeTurbineHolderRawEff
                + " megaRawEff=" + megaTurbineHolderRawEff);
    }

    private void stepServerAssertions(Object world, Object player) throws Exception {
        if (!largeTurbineCapVerified && serverTicksAfterRig >= 60) {
            Object logic = invokeNoArg(largeTurbine, "getRecipeMapWorkable");
            int progress = (Integer) invokeNoArg(logic, "getProgress");
            int remainingSteam = queryMultiblockFluidAmount(largeTurbine, "IMPORT_FLUIDS", "steam");
            int consumed = largeTurbineInitialSteamLiters - remainingSteam;
            if (consumed > 0 && progress == 0) {
                long maxAllowed = (consumed * 5L) / 4L;
                if (largeTurbineDeliveredEu <= consumed || largeTurbineDeliveredEu > maxAllowed) {
                    throw new IllegalStateException("Large Steam Turbine violated 250% cap: consumed=" + consumed
                            + " deliveredEu=" + largeTurbineDeliveredEu + " maxAllowed=" + maxAllowed);
                }
                largeTurbineCapVerified = true;
                LOGGER.info("GTQT_PHASE2C1_LARGE_TURBINE_CAP_OK consumedL=" + consumed
                        + " deliveredEu=" + largeTurbineDeliveredEu + " maxAllowedEu=" + maxAllowed
                        + " rawEff=" + largeTurbineHolderRawEff + " displayedEff=" + largeTurbineDisplayedEff);
            }
        }

        if (!megaTurbineCapVerified && serverTicksAfterRig >= 60) {
            Object logic = invokeNoArg(megaTurbine, "getRecipeMapWorkable");
            int progress = (Integer) invokeNoArg(logic, "getProgress");
            int remainingSteam = queryMultiblockFluidAmount(megaTurbine, "IMPORT_FLUIDS", "high_pressure_steam");
            int consumed = megaTurbineInitialSteamLiters - remainingSteam;
            if (consumed > 0 && progress == 0) {
                long minExpected = consumed * 128L;
                long maxAllowed = consumed * 160L;
                if (megaTurbineDeliveredEu <= minExpected || megaTurbineDeliveredEu > maxAllowed) {
                    throw new IllegalStateException("Mega HP Steam Turbine violated 250% cap: consumed=" + consumed
                            + " deliveredEu=" + megaTurbineDeliveredEu + " maxAllowed=" + maxAllowed);
                }
                megaTurbineCapVerified = true;
                LOGGER.info("GTQT_PHASE2C1_MEGA_TURBINE_CAP_OK consumedHpSteamL=" + consumed
                        + " deliveredEu=" + megaTurbineDeliveredEu + " maxAllowedEu=" + maxAllowed
                        + " rawEff=" + megaTurbineHolderRawEff + " displayedEff=" + megaTurbineDisplayedEff);
            }
        }

        if (!exchangerColdLowVerified) {
            assertStructureFormed(saltExchanger, "HEAT_EXCHANGER_SALT_COLD_CHECK");
            Object logic = invokeNoArg(saltExchanger, "getRecipeMapWorkable");
            int progress = (Integer) invokeNoArg(logic, "getProgress");
            int steamOut = queryMultiblockFluidAmount(saltExchanger, "EXPORT_FLUIDS", "steam");
            int hpOut = queryMultiblockFluidAmount(saltExchanger, "EXPORT_FLUIDS", "high_pressure_steam");
            int coldSaltOut = queryMultiblockFluidAmount(saltExchanger, "EXPORT_FLUIDS", "solar_salt_cold");
            if (progress == 0 && (steamOut > 0 || coldSaltOut > 0)) {
                double heatEff = (Double) invokeNoArg(logic, "getHeatEfficiency");
                if (steamOut != 320 || hpOut != 0 || coldSaltOut != 125 || heatEff <= 0.0D) {
                    throw new IllegalStateException("Cold-start low-grade salt exchange mismatch: steam=" + steamOut
                            + " hpSteam=" + hpOut + " coldSalt=" + coldSaltOut + " heatEff=" + heatEff);
                }
                exchangerColdLowVerified = true;
                LOGGER.info("GTQT_PHASE2C1_EXCHANGER_COLD_LOW_OK steamL=" + steamOut
                        + " coldSaltL=" + coldSaltOut + " heatEff=" + String.format("%.4f", heatEff));
                drainAllMultiblockExportFluids(saltExchanger);
                setExchangerWarmHeat(saltExchanger, 3000);
                fillDistinctTwoInputFluids(saltExchanger, "distilled_water", 16, "solar_salt_hot", 1000);
                exchangerWarmHighSeeded = true;
            }
        } else if (exchangerWarmHighSeeded && !exchangerWarmHighVerified) {
            Object logic = invokeNoArg(saltExchanger, "getRecipeMapWorkable");
            int progress = (Integer) invokeNoArg(logic, "getProgress");
            int steamOut = queryMultiblockFluidAmount(saltExchanger, "EXPORT_FLUIDS", "steam");
            int hpOut = queryMultiblockFluidAmount(saltExchanger, "EXPORT_FLUIDS", "high_pressure_steam");
            int coldSaltOut = queryMultiblockFluidAmount(saltExchanger, "EXPORT_FLUIDS", "solar_salt_cold");
            if (progress == 0 && (hpOut > 0 || coldSaltOut > 0)) {
                if (steamOut != 0 || hpOut != 1280 || coldSaltOut != 1000) {
                    throw new IllegalStateException("Warmed high-grade salt exchange mismatch: steam=" + steamOut
                            + " hpSteam=" + hpOut + " coldSalt=" + coldSaltOut);
                }
                exchangerWarmHighVerified = true;
                LOGGER.info("GTQT_PHASE2C1_EXCHANGER_WARM_HIGH_OK hpSteamL=" + hpOut
                        + " coldSaltL=" + coldSaltOut);
            }
        }

        if (!exchangerCoolantVerified) {
            Object logic = invokeNoArg(coolantExchanger, "getRecipeMapWorkable");
            int progress = (Integer) invokeNoArg(logic, "getProgress");
            int steamOut = queryMultiblockFluidAmount(coolantExchanger, "EXPORT_FLUIDS", "steam");
            int hpOut = queryMultiblockFluidAmount(coolantExchanger, "EXPORT_FLUIDS", "high_pressure_steam");
            int coolantOut = queryMultiblockFluidAmount(coolantExchanger, "EXPORT_FLUIDS", "water_coolant");
            if (progress == 0 && (hpOut > 0 || coolantOut > 0)) {
                if (steamOut != 0 || hpOut != 100 || coolantOut != 1000) {
                    throw new IllegalStateException("HotWaterCoolant exchange mismatch: steam=" + steamOut
                            + " hpSteam=" + hpOut + " waterCoolant=" + coolantOut);
                }
                exchangerCoolantVerified = true;
                LOGGER.info("GTQT_PHASE2C1_EXCHANGER_COOLANT_OK hpSteamL=" + hpOut
                        + " waterCoolantL=" + coolantOut);
            }
        }

        if (!saltChargeVerified) {
            if (chemStage == 0 && serverTicksAfterRig >= 12) {
                int hotOut = queryMultiblockFluidAmount(chemReactor, "EXPORT_FLUIDS", "solar_salt_hot");
                int coldIn = queryMultiblockFluidAmount(chemReactor, "IMPORT_FLUIDS", "solar_salt_cold");
                if (hotOut != 0 || coldIn != 50) {
                    throw new IllegalStateException("SolarSalt charged below 1123 K! hotOut=" + hotOut
                            + " coldIn=" + coldIn);
                }
                topUpHeatHatchToTemp(chemHeatHatch, 1250);
                chemInitialHu = queryHeatStored(chemHeatHatch);
                chemTopUpHu = 0L;
                chemStage = 1;
            } else if (chemStage == 1) {
                Object logic = invokeNoArg(chemReactor, "getRecipeMapWorkable");
                int progress = (Integer) invokeNoArg(logic, "getProgress");
                int hotOut = queryMultiblockFluidAmount(chemReactor, "EXPORT_FLUIDS", "solar_salt_hot");
                int coldIn = queryMultiblockFluidAmount(chemReactor, "IMPORT_FLUIDS", "solar_salt_cold");
                if (hotOut >= 50 && coldIn == 0 && progress == 0) {
                    long paidHu = chemInitialHu + chemTopUpHu - queryHeatStored(chemHeatHatch);
                    long minRequiredHu = 256L * hotOut;
                    if (paidHu < minRequiredHu) {
                        throw new IllegalStateException("SolarSalt charging underpaid HU: hotOut=" + hotOut
                                + " paidHu=" + paidHu + " < minRequired=" + minRequiredHu);
                    }
                    saltChargeVerified = true;
                    LOGGER.info("GTQT_PHASE2C1_SALT_CHARGE_OK hotSaltL=" + hotOut
                            + " paidHu=" + paidHu + " minRequiredHu=" + minRequiredHu);
                }
            }
        }

        if (!lavaFloorVerified) {
            Object logic = invokeNoArg(lavaFurnace, "getRecipeMapWorkable");
            int progress = (Integer) invokeNoArg(logic, "getProgress");
            int lavaOut = queryMultiblockFluidAmount(lavaFurnace, "EXPORT_FLUIDS", "lava");
            if (lavaOut >= 1000 && progress == 0) {
                long paidHu = lavaInitialHu + lavaTopUpHu - queryHeatStored(lavaHeatHatch);
                if (paidHu < 10_000L) {
                    throw new IllegalStateException("Heat Lava Furnace underpaid HU floor: lavaOut=" + lavaOut
                            + " paidHu=" + paidHu + " < 10000");
                }
                lavaFloorVerified = true;
                LOGGER.info("GTQT_PHASE2C1_LAVA_FLOOR_OK lavaL=" + lavaOut + " paidHu=" + paidHu);
            }
        }

        boolean allLedgersDone = largeTurbineCapVerified && megaTurbineCapVerified
                && exchangerColdLowVerified && exchangerWarmHighVerified && exchangerCoolantVerified
                && saltChargeVerified && lavaFloorVerified;

        if (serverTicksAfterRig > 500 && !allLedgersDone) {
            throw new IllegalStateException("Timed out waiting for 2C-1 server ledgers: large="
                    + largeTurbineCapVerified + " mega=" + megaTurbineCapVerified
                    + " coldLow=" + exchangerColdLowVerified + " warmHigh=" + exchangerWarmHighVerified
                    + " coolant=" + exchangerCoolantVerified + " saltCharge=" + saltChargeVerified
                    + " lavaFloor=" + lavaFloorVerified);
        }

        if (allLedgersDone && !serverSummaryPrinted) {
            serverSummaryPrinted = true;
            LOGGER.info("GTQT_PHASE2C1_SERVER_RIG_OK tick=" + serverTicksAfterRig);
        }

        if (serverSummaryPrinted) {
            Object container = getField(player, "field_71070_bA", "openContainer").get(player);
            Object inventoryContainer = getField(player, "field_71069_bz", "inventoryContainer").get(player);
            boolean playerAtBaseContainer = container == null || container == inventoryContainer;
            if (playerAtBaseContainer && serverGuiStage < SCREENSHOT_NAMES.length) {
                serverGuiStage++;
                maintainRigSupplies();
                if (serverGuiStage == 1) {
                    openMui2Gui(player, megaTurbine);
                } else if (serverGuiStage == 2) {
                    openMui2Gui(player, saltExchanger);
                } else if (serverGuiStage == 3) {
                    openMui2Gui(player, chemReactor);
                }
            } else if (playerAtBaseContainer && serverGuiStage == SCREENSHOT_NAMES.length) {
                serverGuiStage = SCREENSHOT_NAMES.length + 1;
                pauseControllerWorking(megaTurbine);
                pauseControllerWorking(saltExchanger);
                pauseControllerWorking(chemReactor);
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
                LOGGER.info("GTQT_PACK_CLIENT_OK phase=phase2c1 user=" + USER + " uuid=" + id
                        + " port=" + peer.getPort() + " screenshots=" + capturedScreenshots
                        + " validChunkTicks=" + clientValidChunkTicks);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientClosingNetwork = network;
            }
        } catch (Throwable t) {
            clientFinished = true;
            LOGGER.error("GTQT_PHASE2C1_SCREENSHOT_FAILED error=" + t, t);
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

            File dir = new File(System.getProperty("gtqt.phase2c1.screenshots", "phase2c1-screenshots"));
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
            LOGGER.info("GTQT_PHASE2C1_SCREENSHOT_OK file=" + fileName + " width=" + img.getWidth()
                    + " height=" + img.getHeight() + " bytes=" + out.length()
                    + " distinctColors=" + distinctColors + " target=" + verifiedTarget);
        } catch (Throwable t) {
            LOGGER.error("GTQT_PHASE2C1_SCREENSHOT_FAILED file=" + fileName + " error=" + t, t);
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
                    "meowmel.gtqtcore.common.metatileentities.multi.electric.generator.MetaTileEntityMegaTurbine");
            return cls.isInstance(mte) ? "MetaTileEntityMegaTurbine" : null;
        }
        if (stageIndex == 1) {
            Class<?> cls = Class.forName(
                    "meowmel.gtqtcore.common.metatileentities.multi.misc.MetaTileEntityHeatExchanger");
            return cls.isInstance(mte) ? "MetaTileEntityHeatExchanger" : null;
        }
        if (stageIndex == 2) {
            Class<?> cls = Class.forName(
                    "meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatChemicalReactor");
            return cls.isInstance(mte) ? "MetaTileEntityHeatChemicalReactor" : null;
        }
        return null;
    }

    private static Object createNeutroniumRotorStack() throws Exception {
        Object rotorItem = Class.forName("gregtech.common.items.MetaItems")
                .getField("TURBINE_ROTOR").get(null);
        Object stack = invokeNoArg(rotorItem, "getStackForm");
        Object neutronium = Class.forName("gregtech.api.unification.material.Materials")
                .getField("Neutronium").get(null);
        Class<?> matCls = Class.forName("gregtech.api.unification.material.Material");
        Class.forName("gregtech.common.items.behaviors.AbstractMaterialPartBehavior")
                .getMethod("setPartMaterial", stack.getClass(), matCls)
                .invoke(null, stack, neutronium);
        return stack;
    }

    private static void installAndSpinRotors(Object world, Object turbine, boolean mega, Object rotorStack)
            throws Exception {
        List<?> holders = queryMultiblockAbilityList(turbine, mega,
                mega ? "REINFORCED_ROTOR_HOLDER" : "ROTOR_HOLDER");
        if (holders.isEmpty()) {
            throw new IllegalStateException("Turbine missing rotor holders: " + turbine);
        }
        Class<?> itemStackCls = Class.forName("net.minecraft.item.ItemStack");
        for (Object holder : holders) {
            Object copy = itemStackCls.getMethod("func_77946_l").invoke(rotorStack);
            holder.getClass().getMethod("setRotor", itemStackCls).invoke(holder, copy);
            int maxSpeed = (Integer) invokeNoArg(holder, "getMaxRotorHolderSpeed");
            getField(holder, "currentSpeed").setInt(holder, maxSpeed);
            getField(holder, "frontFaceFree").setBoolean(holder, true);
        }
    }

    private static void keepRotorsAtMaxSpeed(Object turbine, boolean mega) throws Exception {
        if (turbine == null) return;
        List<?> holders = queryMultiblockAbilityList(turbine, mega,
                mega ? "REINFORCED_ROTOR_HOLDER" : "ROTOR_HOLDER");
        for (Object holder : holders) {
            int maxSpeed = (Integer) invokeNoArg(holder, "getMaxRotorHolderSpeed");
            getField(holder, "currentSpeed").setInt(holder, maxSpeed);
            getField(holder, "frontFaceFree").setBoolean(holder, true);
        }
    }

    private static long drainMultiblockOutputEnergy(Object controller) throws Exception {
        List<?> hatches = queryMultiblockAbilityList(controller, false, "OUTPUT_ENERGY");
        Class<?> iecCls = Class.forName("gregtech.api.capability.IEnergyContainer");
        long drained = 0L;
        for (Object energy : hatches) {
            long stored = (Long) iecCls.getMethod("getEnergyStored").invoke(energy);
            if (stored > 0L) {
                iecCls.getMethod("changeEnergy", long.class).invoke(energy, -stored);
                drained += stored;
            }
        }
        return drained;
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

    private static void addExtraHatchOnFrontWall(Object world, int cx, int cy, int cz,
                                                 int rx, int ry,
                                                 Object casingState, Object hatchSample) throws Exception {
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Object north = Class.forName("net.minecraft.util.EnumFacing").getField("NORTH").get(null);
        for (int dy = -ry; dy <= ry; dy++) {
            for (int dx = -rx; dx <= rx; dx++) {
                if (dx == 0 && dy == 0) continue;
                Object pos = newBlockPos(cx + dx, cy + dy, cz);
                Object state = world.getClass().getMethod("func_180495_p", blockPosCls).invoke(world, pos);
                if (casingState.equals(state)) {
                    placeMetaTileEntity(world, pos, hatchSample, north);
                    return;
                }
            }
        }
        throw new IllegalStateException("No available front-wall casing found near " + cx + "," + cy + "," + cz);
    }

    private static Object resolvePartMte(Object abilityInstance) throws Exception {
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        if (mteCls.isInstance(abilityInstance)) {
            return abilityInstance;
        }
        return invokeNoArg(abilityInstance, "getMetaTileEntity");
    }

    private static void addExtraHatchOnCasing(Object world, int cx, int cy, int cz,
                                              int rx, int ry, int rz,
                                              Object casingState, Object hatchSample) throws Exception {
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        for (int dy = 0; dy <= ry; dy++) {
            for (int dz = 0; dz <= rz + 1; dz++) {
                for (int dx = -rx; dx <= rx; dx++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    Object pos = newBlockPos(cx + dx, cy + dy, cz + dz);
                    Object state = world.getClass().getMethod("func_180495_p", blockPosCls).invoke(world, pos);
                    if (casingState.equals(state)) {
                        Object outward = resolveOutwardAirFacing(world, pos, null);
                        placeMetaTileEntity(world, pos, hatchSample, outward);
                        return;
                    }
                }
            }
        }
        throw new IllegalStateException("No available casing block found to place extra hatch near " + cx + "," + cy + "," + cz);
    }

    private static void ensureFluidHatchAbility(Object world, Object controller,
                                                int cx, int cy, int cz, int rx, int ry, int rz,
                                                Object casingState, String abilityField,
                                                Object hatchSample) throws Exception {
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
        List<?> existing = queryMultiblockAbilityList(controller, false, abilityField);
        if (!existing.isEmpty()) {
            replaceAllAbilityParts(world, controller, false, abilityField, hatchSample, false);
        } else {
            addExtraHatchOnCasing(world, cx, cy, cz, rx, ry, rz, casingState, hatchSample);
            controller.getClass().getMethod("checkStructurePattern").invoke(controller);
        }
    }

    private static void setExchangerWarmHeat(Object exchanger, int warmTicks) throws Exception {
        Object logic = invokeNoArg(exchanger, "getRecipeMapWorkable");
        getField(logic, "currentHeat").setInt(logic, warmTicks);
    }

    private static void fillDistinctTwoInputFluids(Object controller, String fluidA, int amountA,
                                                   String fluidB, int amountB) throws Exception {
        List<?> tanks = queryMultiblockAbilityList(controller, false, "IMPORT_FLUIDS");
        if (tanks.size() < 2) {
            throw new IllegalStateException("Expected >= 2 IMPORT_FLUIDS tanks on " + controller + ", got " + tanks.size());
        }
        fillSpecificTank(tanks.get(0), fluidA, amountA);
        fillSpecificTank(tanks.get(1), fluidB, amountB);
    }

    private static void ensureDistinctTwoInputFluids(Object controller, String fluidA, int minA,
                                                     String fluidB, int minB) throws Exception {
        List<?> tanks = queryMultiblockAbilityList(controller, false, "IMPORT_FLUIDS");
        if (tanks.size() < 2) return;
        Class<?> tankCls = Class.forName("net.minecraftforge.fluids.IFluidTank");
        int curA = (Integer) tankCls.getMethod("getFluidAmount").invoke(tanks.get(0));
        if (curA < minA) fillSpecificTank(tanks.get(0), fluidA, minA);
        int curB = (Integer) tankCls.getMethod("getFluidAmount").invoke(tanks.get(1));
        if (curB < minB) fillSpecificTank(tanks.get(1), fluidB, minB);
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

    private static void insertMultiblockCobblestone(Object controller, int count) throws Exception {
        Object cobbleBlock = Class.forName("net.minecraft.init.Blocks").getField("field_150347_e").get(null);
        Class<?> blockCls = Class.forName("net.minecraft.block.Block");
        Object stack = Class.forName("net.minecraft.item.ItemStack")
                .getConstructor(blockCls, int.class).newInstance(cobbleBlock, count);
        List<?> buses = queryMultiblockAbilityList(controller, false, "IMPORT_ITEMS");
        if (buses.isEmpty()) {
            throw new IllegalStateException("Controller missing IMPORT_ITEMS bus: " + controller);
        }
        Class<?> handlerCls = Class.forName("net.minecraftforge.items.IItemHandler");
        Object rem = handlerCls.getMethod("insertItem", int.class, stack.getClass(), boolean.class)
                .invoke(buses.get(0), 0, stack, false);
        boolean empty = (Boolean) rem.getClass().getMethod("func_190926_b").invoke(rem);
        if (!empty) {
            throw new IllegalStateException("Failed to insert cobblestone into " + controller);
        }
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

    private static void pauseControllerWorking(Object controller) throws Exception {
        if (controller == null) return;
        Object logic = invokeNoArg(controller, "getRecipeMapWorkable");
        Class.forName("gregtech.api.capability.IControllable")
                .getMethod("setWorkingEnabled", boolean.class).invoke(logic, false);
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
