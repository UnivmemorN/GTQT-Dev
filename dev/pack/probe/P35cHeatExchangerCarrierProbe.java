package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

import gregtech.api.capability.IEnergyContainer;
import gregtech.api.capability.IHeatable;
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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_p35c_probe", name = "GTQT P3.5-C Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P35cHeatExchangerCarrierProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p35c_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p35c.probe");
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

    // Rig 1: Legacy steam mode with optional OUTPUT_HEAT installed (mutual exclusion)
    private Object steamController;
    private Object steamInWater;
    private Object steamInSalt;
    private Object steamOutMain;
    private Object steamOutSalt;
    private Object steamHeatOut;
    private boolean steamVerified;

    // Rig 2: Mode 1 SolarSalt -> HeatNet direct discharge
    private Object saltController;
    private Object saltIn;
    private Object saltOut;
    private Object saltHeatOut;
    private Object saltSink;
    private boolean saltSawActive;
    private boolean saltVerified;

    // Rig 3: Mode 2 LN2 one-way vaporization pressurization
    private Object ln2Controller;
    private Object ln2In;
    private Object ln2Out;
    private Object ln2EnergyHatch;
    private Object ln2HeatIn;
    private Object ln2PressureHatch;
    private Object ln2PeerHatch;
    private long ln2InitialEnergy;
    private long ln2InitialHeat;
    private boolean ln2SawActive;
    private boolean ln2Verified;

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
        LOGGER.info("GTQT_P35C_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_P35C_PREFLIGHT_OK exchangers=3 steamRecipes=5 saltHuPerL=256 ln2PaL=101325");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P35C_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class<?> planCls = Class.forName("meowmel.gtqtcore.api.heat.HeatExchangerCarrierPlan");
        int huPerL = planCls.getField("HU_PER_LITER").getInt(null);
        int minHeatK = planCls.getField("MIN_HEAT_K").getInt(null);
        int euPerL = planCls.getField("EU_PER_LITER").getInt(null);
        int paL = planCls.getField("PA_L_PER_LITER").getInt(null);
        if (huPerL != 4 || minHeatK != 323 || euPerL != 120 || paL != 101_325) {
            throw new IllegalStateException("Unexpected LN2 constants: hu=" + huPerL + " minK=" + minHeatK
                    + " eu=" + euPerL + " paL=" + paL);
        }
        Method ceiling = planCls.getMethod("ceiling", int.class);
        double c1 = ((Number) ceiling.invoke(null, 1)).doubleValue();
        double c32 = ((Number) ceiling.invoke(null, 32)).doubleValue();
        double c64 = ((Number) ceiling.invoke(null, 64)).doubleValue();
        if (c1 != 1.0E8 || c32 != 1.0E9 || c64 != 1.0E10) {
            throw new IllegalStateException("Unexpected exchanger pressure ceilings: " + c1 + "/" + c32 + "/" + c64);
        }
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        if (coreMtes.getField("HEAT_EXCHANGER").get(null) == null
                || coreMtes.getField("EXTREME_HEAT_EXCHANGER").get(null) == null
                || coreMtes.getField("MEGA_HEAT_EXCHANGER").get(null) == null) {
            throw new IllegalStateException("Missing HeatExchanger MTE registrations");
        }
        Object recipeMap = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                .getField("RADIATION_CONVECTION_RECIPES").get(null);
        Collection<?> recipes = (Collection<?>) invokeNoArg(recipeMap, "getRecipeList");
        if (recipes.size() != 5) {
            throw new IllegalStateException("Expected 5 RADIATION_CONVECTION_RECIPES, found " + recipes.size());
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || serverRigFailed || event.phase != TickEvent.Phase.END) return;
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
                return;
            }
            serverTicks++;
            if (!steamVerified) stepSteamRig();
            if (!saltVerified) stepSaltRig();
            if (!ln2Verified) stepLn2Rig();

            boolean allDone = steamVerified && saltVerified && ln2Verified;
            if (serverTicks > 450 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.5-C rigs: steam=" + steamVerified
                        + " salt=" + saltVerified + " ln2=" + ln2Verified
                        + " ln2Warn=" + invokeNoArg(ln2Controller, "getCarrierWarning")
                        + " ln2Rem=" + tankAt0(invokeNoArg(ln2In, "getImportFluids")).getFluidAmount()
                        + " ln2Eu=" + getEnergyCap(ln2EnergyHatch).getEnergyStored()
                        + " ln2Hu=" + getHeatCap(ln2HeatIn).getHeatStored());
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                prepareGuiShowcase();
                LOGGER.info("GTQT_P35C_SERVER_RIG_OK tick=" + serverTicks);
            }
            if (serverSummaryPrinted) {
                maintainGuiShowcase();
                driveServerGuiStages(player);
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P35C_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
        }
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
        Object up = facingByName(facings, "UP");
        Object down = facingByName(facings, "DOWN");

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object casing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.misc.MetaTileEntityHeatExchanger")
                .getMethod("getCasingState").invoke(null);
        Object boilerBlock = Class.forName("gregtech.common.blocks.MetaBlocks").getField("BOILER_CASING").get(null);
        Class<?> boilerTypeCls = Class.forName("gregtech.common.blocks.BlockBoilerCasing$BoilerCasingType");
        Object pipeState = boilerBlock.getClass().getMethod("getState", Class.forName("net.minecraft.util.IStringSerializable"))
                .invoke(boilerBlock, enumVal(boilerTypeCls, "TITANIUM_PIPE"));

        Object[] energyHatches = (Object[]) gtMtes.getField("ENERGY_INPUT_HATCH").get(null);
        Object[] fluidInHatches = (Object[]) gtMtes.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidOutHatches = (Object[]) gtMtes.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object[] heatOutHatches = (Object[]) gtMtes.getField("HEAT_OUTPUT_HATCH").get(null);
        Object[] pressureHatches = (Object[]) coreMtes.getField("PRESSURE_HATCH").get(null);
        Object exchangerTemplate = coreMtes.getField("HEAT_EXCHANGER").get(null);

        // Rig 1: Legacy Mode 0 Steam + optional HV OUTPUT_HEAT installed
        int rx1 = px - 16, rz1 = pz - 10;
        clearAirVolume(world, rx1 - 3, baseY, rz1 - 2, rx1 + 3, baseY + 5, rz1 + 4);
        buildExchangerShell(world, rx1, baseY, rz1, casing, pipeState);
        steamInWater = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY, rz1 + 1), fluidInHatches[5], down);
        steamInSalt = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 1, baseY, rz1 + 2), fluidInHatches[5], south);
        steamOutMain = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY + 3, rz1 + 1), fluidOutHatches[5], up);
        steamOutSalt = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 + 1, baseY, rz1 + 2), fluidOutHatches[5], south);
        steamHeatOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 1, baseY + 1, rz1 + 1), heatOutHatches[3], west);
        steamController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY, rz1), exchangerTemplate, north);
        invokeNoArg(steamController, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(steamController, "isStructureFormed")
                || ((Number) invokeNoArg(steamController, "getCarrierMode")).intValue() != 0) {
            throw new IllegalStateException("Rig 1 Steam HeatExchanger failed to form in Mode 0");
        }
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(steamInWater, "getImportFluids")),
                queryGtFluid("DistilledWater", 2));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(steamInSalt, "getImportFluids")),
                queryCoreFluid("SolarSaltHot", 125));

        // Rig 2: Mode 1 SolarSalt direct HeatNet discharge (HV OUTPUT_HEAT -> adjacent EV INPUT_HEAT sink)
        int rx2 = px - 6, rz2 = pz - 10;
        clearAirVolume(world, rx2 - 4, baseY, rz2 - 2, rx2 + 3, baseY + 5, rz2 + 4);
        buildExchangerShell(world, rx2, baseY, rz2, casing, pipeState);
        saltIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY, rz2 + 1), fluidInHatches[5], down);
        saltOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY + 3, rz2 + 1), fluidOutHatches[5], up);
        saltHeatOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY + 1, rz2 + 1), heatOutHatches[3], west);
        saltSink = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 2, baseY + 1, rz2 + 1), heatInHatches[4], east);
        saltController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY, rz2), exchangerTemplate, north);
        invokeNoArg(saltController, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(saltController, "isStructureFormed")) {
            throw new IllegalStateException("Rig 2 SolarSalt HeatExchanger failed to form");
        }
        if (!(Boolean) invokeNoArg(saltController, "cycleCarrierMode")
                || ((Number) invokeNoArg(saltController, "getCarrierMode")).intValue() != 1) {
            throw new IllegalStateException("Rig 2 failed to enter Mode 1 (SOLAR_SALT_HEAT)");
        }
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(saltIn, "getImportFluids")),
                queryCoreFluid("SolarSaltHot", 200));

        // Rig 3: Mode 2 LN2 one-way vaporization pressurization (2 L live 2-node MV pressure domain)
        int rx3 = px + 6, rz3 = pz - 10;
        clearAirVolume(world, rx3 - 3, baseY, rz3 - 2, rx3 + 4, baseY + 5, rz3 + 4);
        buildExchangerShell(world, rx3, baseY, rz3, casing, pipeState);
        ln2In = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY, rz3 + 1), fluidInHatches[5], down);
        ln2Out = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY + 3, rz3 + 1), fluidOutHatches[5], up);
        ln2EnergyHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 - 1, baseY + 1, rz3 + 1), energyHatches[2], west);
        ln2HeatIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY + 1, rz3 + 2), heatInHatches[3], south);
        ln2PressureHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 + 1, baseY + 1, rz3 + 1), pressureHatches[1], east);
        ln2PeerHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 + 2, baseY + 1, rz3 + 1), pressureHatches[1], west);
        ln2Controller = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY, rz3), exchangerTemplate, north);
        invokeNoArg(ln2Controller, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(ln2Controller, "isStructureFormed")) {
            throw new IllegalStateException("Rig 3 LN2 HeatExchanger failed to form");
        }
        if (!(Boolean) invokeNoArg(ln2Controller, "cycleCarrierMode")
                || !(Boolean) invokeNoArg(ln2Controller, "cycleCarrierMode")
                || ((Number) invokeNoArg(ln2Controller, "getCarrierMode")).intValue() != 2) {
            throw new IllegalStateException("Rig 3 failed to enter Mode 2 (LN2_PRESSURIZE)");
        }
        ln2Controller.getClass().getMethod("setTargetPressure", double.class).invoke(ln2Controller, 1_500_000.0);

        IEnergyContainer energy = getEnergyCap(ln2EnergyHatch);
        long missingEu = energy.getEnergyCapacity() - energy.getEnergyStored();
        if (missingEu > 0) energy.changeEnergy(missingEu);
        ln2InitialEnergy = energy.getEnergyStored();

        IHeatable heat = getHeatCap(ln2HeatIn);
        heat.changeHeat(20_000L);
        if (heat.getTemperature() < 323) {
            throw new IllegalStateException("Rig 3 heat hatch too cold after precharge: " + heat.getTemperature());
        }
        ln2InitialHeat = heat.getHeatStored();

        setPressureParticles(invokeNoArg(ln2PressureHatch, "getPressureContainer"), 101_325.0);
        setPressureParticles(invokeNoArg(ln2PeerHatch, "getPressureContainer"), 101_325.0);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(ln2In, "getImportFluids")),
                queryGtFluidKey("Nitrogen", "LIQUID", 200));
    }

    private void stepSteamRig() throws Exception {
        int steam = amountInExportHatch(steamOutMain, queryGtFluid("Steam", 1))
                + amountInExportHatch(steamOutSalt, queryGtFluid("Steam", 1));
        int coldSalt = amountInExportHatch(steamOutMain, queryCoreFluid("SolarSaltCold", 1))
                + amountInExportHatch(steamOutSalt, queryCoreFluid("SolarSaltCold", 1));
        long leakedHu = getHeatCap(steamHeatOut).getHeatStored();
        if (leakedHu != 0L) {
            throw new IllegalStateException("Mode 0 Steam leaked heat into optional OUTPUT_HEAT: " + leakedHu);
        }
        if (steam == 320 && coldSalt == 125) {
            steamVerified = true;
            LOGGER.info("GTQT_P35C_LEGACY_STEAM_OK steam=320 coldSalt=125 outputHeatHu=0");
        }
    }

    private void stepSaltRig() throws Exception {
        int rate = ((Number) invokeNoArg(saltController, "getEffectiveRate")).intValue();
        long hu = ((Number) invokeNoArg(saltController, "getLastDeliveredHu")).longValue();
        if (rate > 0) {
            if (hu != rate * 256L) {
                throw new IllegalStateException("Salt HU mismatch: rate=" + rate + " hu=" + hu);
            }
            if ((Boolean) invokeNoArg(saltController, "cycleCarrierMode")) {
                throw new IllegalStateException("Mode switch succeeded while Mode 1 was active!");
            }
            saltSawActive = true;
        }
        int remainingHot = tankAt0(invokeNoArg(saltIn, "getImportFluids")).getFluidAmount();
        int coldSalt = amountInExportHatch(saltOut, queryCoreFluid("SolarSaltCold", 1));
        long outStored = getHeatCap(saltHeatOut).getHeatStored();
        long sinkHu = getHeatCap(saltSink).getHeatStored();
        int outTemp = getHeatCap(saltHeatOut).getTemperature();
        if (remainingHot == 0 && coldSalt == 200 && outStored == 0 && sinkHu == 51_200L) {
            if (!saltSawActive) {
                throw new IllegalStateException("Rig 2 finished without observing active discharge");
            }
            saltVerified = true;
            LOGGER.info("GTQT_P35C_SALT_HEATNET_OK hotConsumed=200 coldReturned=200 sinkHu=51200 outletTempK=" + outTemp);
        }
    }

    private void stepLn2Rig() throws Exception {
        int rate = ((Number) invokeNoArg(ln2Controller, "getEffectiveRate")).intValue();
        if (rate > 0) ln2SawActive = true;
        int leakedGas = tankAt0(invokeNoArg(ln2Out, "getExportFluids")).getFluidAmount();
        if (leakedGas != 0) {
            throw new IllegalStateException("Mode 2 LN2 minted fluid output: " + leakedGas);
        }
        String warn = (String) invokeNoArg(ln2Controller, "getCarrierWarning");
        if ("headroom".equals(warn)) {
            if (!ln2SawActive) {
                throw new IllegalStateException("Rig 3 reached headroom without pressurizing");
            }
            int remainingLn2 = tankAt0(invokeNoArg(ln2In, "getImportFluids")).getFluidAmount();
            int consumedLn2 = 200 - remainingLn2;
            long spentEu = ln2InitialEnergy - getEnergyCap(ln2EnergyHatch).getEnergyStored();
            long spentHu = ln2InitialHeat - getHeatCap(ln2HeatIn).getHeatStored();
            double p0 = ((Number) invokeNoArg(invokeNoArg(ln2PressureHatch, "getPressureContainer"), "getPressure")).doubleValue();
            double p1 = ((Number) invokeNoArg(invokeNoArg(ln2PeerHatch, "getPressureContainer"), "getPressure")).doubleValue();
            if (consumedLn2 != 27 || spentEu != 27L * 120L || spentHu != 27L * 4L
                    || p0 > 1_500_000.0 || p1 > 1_500_000.0
                    || Math.abs(p0 - 1_469_212.5) > 1.0 || Math.abs(p1 - 1_469_212.5) > 1.0) {
                throw new IllegalStateException("Mode 2 LN2 conservation mismatch: ln2=" + consumedLn2
                        + " eu=" + spentEu + " hu=" + spentHu + " p0=" + p0 + " p1=" + p1);
            }
            ln2Verified = true;
            LOGGER.info("GTQT_P35C_LN2_PRESSURIZE_OK ln2Consumed=27 gasOut=0 euSpent=" + spentEu
                    + " huSpent=" + spentHu + " finalPa=" + Math.round(p0) + " warning=headroom");
        }
    }

    private void prepareGuiShowcase() throws Exception {
        ln2Controller.getClass().getMethod("setTargetPressure", double.class).invoke(ln2Controller, 50_000_000.0);
        setPressureParticles(invokeNoArg(ln2PressureHatch, "getPressureContainer"), 10_000_000.0);
        setPressureParticles(invokeNoArg(ln2PeerHatch, "getPressureContainer"), 10_000_000.0);
        maintainGuiShowcase();
    }

    private void maintainGuiShowcase() throws Exception {
        // Keep Rig 2 continuously discharging 20 L/t = 5,120 HU/t at 1073 K
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(saltIn, "getImportFluids")),
                queryCoreFluid("SolarSaltHot", 2_000));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(saltOut, "getExportFluids")), null);
        IHeatable sink = getHeatCap(saltSink);
        long sinkStored = sink.getHeatStored();
        if (sinkStored > 0) sink.changeHeat(-sinkStored);

        // Keep Rig 3 continuously pressurizing at 1 L/t toward 50 MPa
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(ln2In, "getImportFluids")),
                queryGtFluidKey("Nitrogen", "LIQUID", 2_000));
        IEnergyContainer energy = getEnergyCap(ln2EnergyHatch);
        long missingEu = energy.getEnergyCapacity() - energy.getEnergyStored();
        if (missingEu > 0) energy.changeEnergy(missingEu);
        IHeatable heat = getHeatCap(ln2HeatIn);
        long missingHu = 20_000L - heat.getHeatStored();
        if (missingHu > 0) heat.changeHeat(missingHu);
        double curP = ((Number) invokeNoArg(invokeNoArg(ln2PressureHatch, "getPressureContainer"), "getPressure")).doubleValue();
        if (curP > 20_000_000.0) {
            setPressureParticles(invokeNoArg(ln2PressureHatch, "getPressureContainer"), 10_000_000.0);
            setPressureParticles(invokeNoArg(ln2PeerHatch, "getPressureContainer"), 10_000_000.0);
        }
    }

    private void driveServerGuiStages(Object player) throws Exception {
        Object openContainer = player.getClass().getField("field_71070_bA").get(player);
        Object inventoryContainer = player.getClass().getField("field_71069_bz").get(player);
        boolean guiOpen = openContainer != inventoryContainer;
        if (serverGuiStage == 0) {
            if (++serverGuiWaitTicks >= 15) {
                openControllerGui(saltController, player);
                serverGuiStage = 1;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 1) {
            if (!guiOpen) {
                serverGuiStage = 2;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 2) {
            if (++serverGuiWaitTicks >= 10) {
                openControllerGui(ln2Controller, player);
                serverGuiStage = 3;
                serverGuiWaitTicks = 0;
            }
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
                if (clientStage >= 4) handleDisconnect(mcCls, mc, screen, world);
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p35c user=" + name);
                }
                return;
            }

            File shotDir = new File(System.getProperty("gtqt.p35c.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage == 0) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null) closeGui(mc);
                    if (stageTicks > 1200) throw new IllegalStateException("Timeout waiting for Shot 01 Mode 1 MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                shot1Pos = pos;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P35C",
                        new File(shotDir, "01_heat_exchanger_mode1_salt_heat_mui2.png"), pos, null)) {
                    failClient("Screenshot 01 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 1;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 1) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null || pos.equals(shot1Pos)) {
                    guiOpenTicks = 0;
                    if (screen != null && pos == null) closeGui(mc);
                    if (stageTicks > 240) throw new IllegalStateException("Timeout waiting for Shot 02 Mode 2 MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P35C",
                        new File(shotDir, "02_heat_exchanger_mode2_ln2_pressure_mui2.png"), pos, null)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 2) {
                if (screen != null && stageTicks < 20) return;
                verifyGuideQtAutoUpdateAndValidation();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/thermal");
                clientStage = 3;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 3) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 120) throw new IllegalStateException("GuideScreen(gtqt/thermal) did not open");
                    return;
                }
                if (++guiOpenTicks < 18) return;
                if (!captureAnyGuiScreenshot("GTQT_P35C",
                        new File(shotDir, "03_guideqt_p35c_thermal.png"), guideScreenCls)) {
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
                handleDisconnect(mcCls, mc, screen, world);
            }
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_P35C_CLIENT_FAILED error=" + t, t);
        }
    }

    private void handleDisconnect(Class<?> mcCls, Object mc, Object screen, Object world) throws Exception {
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
        LOGGER.info("GTQT_P35C_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length + " warnings=0");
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
        LOGGER.error("GTQT_P35C_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void buildExchangerShell(Object world, int cx, int cy, int cz, Object casing, Object pipeState)
            throws Exception {
        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = 0; dz <= 2; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    Object pos = ProbeCommon.newBlockPos(cx + dx, cy + dy, cz + dz);
                    if (dx == 0 && dz == 1 && (dy == 1 || dy == 2)) {
                        setBlockState(world, pos, pipeState);
                    } else {
                        setBlockState(world, pos, casing);
                    }
                }
            }
        }
    }

    private static void clearAirVolume(Object world, int x0, int y0, int z0, int x1, int y1, int z1) throws Exception {
        Object air = queryAirState();
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    setBlockState(world, ProbeCommon.newBlockPos(x, y, z), air);
                }
            }
        }
    }

    private static int amountInExportHatch(Object hatch, FluidStack target) throws Exception {
        IFluidTank tank = tankAt0(invokeNoArg(hatch, "getExportFluids"));
        FluidStack cur = tank.getFluid();
        return (cur != null && cur.isFluidEqual(target)) ? cur.amount : 0;
    }

    private static IFluidTank tankAt0(Object tankList) throws Exception {
        return (IFluidTank) tankList.getClass().getMethod("getTankAt", int.class).invoke(tankList, 0);
    }

    private static FluidStack queryGtFluid(String matName, int amount) throws Exception {
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        return (FluidStack) mat.getClass().getMethod("getFluid", int.class).invoke(mat, amount);
    }

    private static FluidStack queryGtFluidKey(String matName, String keyName, int amount) throws Exception {
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        Object key = Class.forName("gregtech.api.fluids.store.FluidStorageKeys").getField(keyName).get(null);
        return (FluidStack) mat.getClass()
                .getMethod("getFluid", Class.forName("gregtech.api.fluids.store.FluidStorageKey"), int.class)
                .invoke(mat, key, amount);
    }

    private static FluidStack queryCoreFluid(String matName, int amount) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials").getField(matName).get(null);
        return (FluidStack) mat.getClass().getMethod("getFluid", int.class).invoke(mat, amount);
    }

    private static IEnergyContainer getEnergyCap(Object mte) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_ENERGY_CONTAINER").get(null);
        IEnergyContainer energy = (IEnergyContainer) mte.getClass()
                .getMethod("getCapability", Class.forName("net.minecraftforge.common.capabilities.Capability"),
                        Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(mte, cap, null);
        if (energy == null) throw new IllegalStateException("Missing energy capability on " + mte);
        return energy;
    }

    private static IHeatable getHeatCap(Object mte) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_HEAT_CONTAINER").get(null);
        IHeatable heat = (IHeatable) mte.getClass()
                .getMethod("getCapability", Class.forName("net.minecraftforge.common.capabilities.Capability"),
                        Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(mte, cap, null);
        if (heat == null) throw new IllegalStateException("Missing heat capability on " + mte);
        return heat;
    }

    private static void setPressureParticles(Object pressureContainer, double particles) throws Exception {
        pressureContainer.getClass().getMethod("setParticles", double.class).invoke(pressureContainer, particles);
    }

    private static Object queryAirState() throws Exception {
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        return air.getClass().getMethod("func_176223_P").invoke(air);
    }

    private static void setBlockState(Object world, Object pos, Object state) throws Exception {
        world.getClass().getMethod("func_180501_a",
                Class.forName("net.minecraft.util.math.BlockPos"),
                Class.forName("net.minecraft.block.state.IBlockState"), int.class)
                .invoke(world, pos, state, 3);
    }

    private static Object placeMetaTileEntity(Object world, Object pos, Object template, Object frontFacing)
            throws Exception {
        Object machineBlock = template.getClass().getMethod("getBlock").invoke(template);
        Object machineState = machineBlock.getClass().getMethod("func_176223_P").invoke(machineBlock);
        setBlockState(world, pos, machineState);
        Object holder = ProbeCommon.getTileEntity(world, pos);
        if (holder == null) throw new IllegalStateException("Missing MetaTileEntityHolder at " + pos);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object placed = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls).invoke(holder, template);
        if (frontFacing != null) {
            mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing"))
                    .invoke(placed, frontFacing);
        }
        return placed;
    }

    private static void openControllerGui(Object controller, Object player) throws Exception {
        Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory")
                .getMethod("open", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                        Class.forName("gregtech.api.metatileentity.MetaTileEntity"))
                .invoke(null, player, controller);
    }

    private static void closeGui(Object mc) throws Exception {
        mc.getClass().getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen"))
                .invoke(mc, (Object) null);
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

    private static Object currentMuiBlockPos(Object screen) throws Exception {
        if (screen == null) return null;
        Class<?> mui = Class.forName("com.cleanroommc.modularui.api.IMuiScreen");
        if (!mui.isInstance(screen)) return null;
        Object ms = mui.getMethod("getScreen").invoke(screen);
        Object container = Class.forName("com.cleanroommc.modularui.screen.ModularScreen")
                .getMethod("getContainer").invoke(ms);
        Object data = Class.forName("com.cleanroommc.modularui.screen.ModularContainer")
                .getMethod("getGuiData").invoke(container);
        Class<?> posData = Class.forName("com.cleanroommc.modularui.factory.PosGuiData");
        if (!posData.isInstance(data)) return null;
        return posData.getMethod("getBlockPos").invoke(data);
    }

    private static Object findPlayer(Object server) throws Exception {
        Object playerList = server.getClass().getMethod("func_184103_al").invoke(server);
        List<?> players = (List<?>) playerList.getClass().getMethod("func_181057_v").invoke(playerList);
        return players.isEmpty() ? null : players.get(0);
    }

    private static Object facingByName(Object[] facings, String name) {
        for (Object f : facings) {
            if (((Enum<?>) f).name().equals(name)) return f;
        }
        throw new IllegalArgumentException("Unknown facing " + name);
    }

    private static Object enumVal(Class<?> enumCls, String name) {
        for (Object c : enumCls.getEnumConstants()) {
            if (((Enum<?>) c).name().equals(name)) return c;
        }
        throw new IllegalArgumentException("Unknown enum " + enumCls.getName() + "." + name);
    }

    private static Object invokeNoArg(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }
}
