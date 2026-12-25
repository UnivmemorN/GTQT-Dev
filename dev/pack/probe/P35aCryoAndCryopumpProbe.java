package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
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

@Mod(modid = "gtqt_p35a_probe", name = "GTQT P3.5-A Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P35aCryoAndCryopumpProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p35a_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p35a.probe");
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

    private Object liqController;
    private Object liqEnergy;
    private Object liqIn0;
    private Object liqIn1;
    private Object liqOut0;
    private Object liqOut1;
    private Object liqSink;
    private int liqStage;
    private boolean liqVerified;

    private Object coolController;
    private Object coolEnergy;
    private Object coolItemIn;
    private Object coolItemOut;
    private Object coolFluidIn;
    private Object coolFluidOut;
    private Object coolGelidHatch;
    private boolean coolSawProgress;
    private boolean coolVerified;

    private Object evPump;
    private Object evPressure;
    private Object evFluidIn;
    private Object evFluidOut;
    private Object evMufflerFrontPos;
    private Object luvPump;
    private Object luvPressure;
    private Object luvFluidIn;
    private Object luvFluidOut;
    private int pumpStage;
    private int pumpStageTicks;
    private double evParticlesSnapshot;
    private double evTrappedSnapshot;
    private int evLn2Used;
    private boolean pumpVerified;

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
        LOGGER.info("GTQT_P35A_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_P35A_PREFLIGHT_OK l3Recipes=6 freezer=1504 evPump=1937 luvPump=1938");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P35A_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class.forName("meowmel.gtqtcore.api.heat.L3Cryogen");
        Class.forName("meowmel.gtqtcore.api.recipes.L3Operation");
        Class.forName("meowmel.gtqtcore.api.pressure.CryopumpSpec");
        Class.forName("meowmel.gtqtcore.api.pressure.CryopumpEngine");
        Class.forName("meowmel.gtqtcore.api.pressure.IsolatedChamberKernel");
        Class.forName("meowmel.gtqtcore.common.pressure.PressureDomainManager");

        Class<?> coreMaps = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps");
        Object l3Map = coreMaps.getField("L3_CRYOGENIC_RECIPES").get(null);
        Object l2Map = coreMaps.getField("L2_REFRIGERANT_REGENERATOR_RECIPES").get(null);
        Object vacMap = Class.forName("gregtech.api.recipes.RecipeMaps").getField("VACUUM_RECIPES").get(null);
        Collection<?> l3List = (Collection<?>) invokeNoArg(l3Map, "getRecipeList");
        Collection<?> l2List = (Collection<?>) invokeNoArg(l2Map, "getRecipeList");
        Collection<?> vacList = (Collection<?>) invokeNoArg(vacMap, "getRecipeList");
        if (l3List.size() != 6 || l2List.isEmpty() || vacList.isEmpty()) {
            throw new IllegalStateException("Unexpected map sizes: l3=" + l3List.size()
                    + " l2=" + l2List.size() + " vac=" + vacList.size());
        }
        Class<?> opCls = Class.forName("meowmel.gtqtcore.api.recipes.L3Operation");
        Method identify = opCls.getMethod("identify", Class.forName("gregtech.api.recipes.Recipe"));
        Set<Object> matched = new HashSet<>();
        for (Object r : l3List) {
            Object op = identify.invoke(null, r);
            if (op == null) throw new IllegalStateException("Unidentified L3 recipe: " + r);
            matched.add(op);
            List<?> inputs = (List<?>) invokeNoArg(r, "getInputs");
            for (Object in : inputs) {
                Object[] stacks = (Object[]) invokeNoArg(in, "getInputStacks");
                if (stacks == null || stacks.length == 0 || ProbeCommon.isEmptyStack(stacks[0])) {
                    throw new IllegalStateException("Empty item input in L3 recipe " + op);
                }
            }
            List<?> outputs = (List<?>) invokeNoArg(r, "getOutputs");
            for (Object out : outputs) {
                if (ProbeCommon.isEmptyStack(out)) {
                    throw new IllegalStateException("Empty item output in L3 recipe " + op);
                }
            }
        }
        if (matched.size() != 6) {
            throw new IllegalStateException("Expected 6 distinct L3Operation entries, matched " + matched.size());
        }
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        if (coreMtes.getField("CRYOGENIC_FREEZER").get(null) == null
                || coreMtes.getField("LOW_POWER_TURBOMOLECULAR_PUMP").get(null) == null
                || coreMtes.getField("HIGH_POWER_TURBOMOLECULAR_PUMP").get(null) == null) {
            throw new IllegalStateException("Missing P3.5-A MTE registrations");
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
            if (!liqVerified) stepLiquefactionAssertions();
            if (!coolVerified) stepDeepCoolingAssertions();
            if (!pumpVerified) stepCryopumpAssertions(world);

            boolean allDone = liqVerified && coolVerified && pumpVerified;
            if (serverTicks > 650 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.5-A server rigs: liq=" + liqVerified
                        + " liqStage=" + liqStage + " cool=" + coolVerified
                        + " pump=" + pumpVerified + " pumpStage=" + pumpStage);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                prepareGuiShowcase();
                LOGGER.info("GTQT_P35A_SERVER_RIG_OK tick=" + serverTicks);
            }
            if (serverSummaryPrinted) {
                maintainGuiShowcase();
                driveServerGuiStages(player);
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P35A_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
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

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object cryoCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCryogenicFreezer")
                .getMethod("getCasingState").invoke(null);
        Object coolingCoilBlock = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("COOLING_COIL").get(null);
        Class<?> ccType = Class.forName("meowmel.gtqtcore.common.blocks.BlockCoolingCoil$CoolingCoilType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object coilT3 = coolingCoilBlock.getClass().getMethod("getState", strSer)
                .invoke(coolingCoilBlock, enumVal(ccType, "GADOLINIUM_SILICON_GERMANIUM"));

        Object autoMaint = gtMtes.getField("AUTO_MAINTENANCE_HATCH").get(null);
        Object[] energyHatches = (Object[]) gtMtes.getField("ENERGY_INPUT_HATCH").get(null);
        Object[] itemInBuses = (Object[]) gtMtes.getField("ITEM_IMPORT_BUS").get(null);
        Object[] itemOutBuses = (Object[]) gtMtes.getField("ITEM_EXPORT_BUS").get(null);
        Object[] fluidInHatches = (Object[]) gtMtes.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidOutHatches = (Object[]) gtMtes.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] mufflers = (Object[]) gtMtes.getField("MUFFLER_HATCH").get(null);
        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object[] pressureHatches = (Object[]) coreMtes.getField("PRESSURE_HATCH").get(null);

        int rx1 = px - 18, rz1 = pz - 12;
        clearAirVolume(world, rx1 - 4, baseY, rz1 - 2, rx1 + 4, baseY + 6, rz1 + 5);
        buildFreezerShell(world, rx1, baseY, rz1, cryoCasing, coilT3);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY + 3, rz1 + 1), mufflers[1], up);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 1, baseY, rz1), autoMaint, north);
        liqEnergy = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 + 1, baseY, rz1), energyHatches[6], north);
        liqIn0 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 1, baseY, rz1 + 2), fluidInHatches[6], south);
        liqIn1 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY, rz1 + 2), fluidInHatches[6], south);
        liqOut0 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 + 1, baseY, rz1 + 2), fluidOutHatches[6], south);
        liqOut1 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 + 1, baseY, rz1 + 1), fluidOutHatches[6], east);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 1, baseY, rz1 + 1),
                coreMtes.getField("CONDENSER_HEAT_OUTPUT_HATCH").get(null), west);
        liqSink = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 2, baseY, rz1 + 1), heatInHatches[5], east);
        liqController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY, rz1),
                coreMtes.getField("CRYOGENIC_FREEZER").get(null), north);
        invokeNoArg(liqController, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(liqController, "isStructureFormed")
                || ((Number) invokeNoArg(liqController, "getCoilTier")).intValue() != 3) {
            throw new IllegalStateException("Rig 1 L3 Liquefaction CryogenicFreezer failed to form at T3");
        }
        liqController.getClass().getMethod("setRecipeMapIndex", int.class).invoke(liqController, 2);
        if (!(Boolean) invokeNoArg(liqController, "isL3Mode")) {
            throw new IllegalStateException("Rig 1 failed to switch to Mode 2");
        }
        topUpControllerEnergy(liqController);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(liqIn0, "getImportFluids")),
                queryGtFluid("Nitrogen", "GAS", 100));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(liqIn1, "getImportFluids")),
                queryGtqtFluid("L2RefrigerantCold", 100));

        int rx2 = px - 8, rz2 = pz - 12;
        clearAirVolume(world, rx2 - 3, baseY, rz2 - 2, rx2 + 3, baseY + 6, rz2 + 5);
        buildFreezerShell(world, rx2, baseY, rz2, cryoCasing, coilT3);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY + 3, rz2 + 1), mufflers[1], up);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2), autoMaint, north);
        coolEnergy = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2), energyHatches[6], north);
        coolItemIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2 + 1), itemInBuses[3], west);
        coolItemOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2 + 1), itemOutBuses[3], east);
        coolFluidIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2 + 2), fluidInHatches[6], south);
        coolFluidOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2 + 2), fluidOutHatches[6], south);
        coolGelidHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY, rz2 + 2),
                coreMtes.getField("CRYOGENIC_FLUID_HATCH").get(null), south);
        coolController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY, rz2),
                coreMtes.getField("CRYOGENIC_FREEZER").get(null), north);
        invokeNoArg(coolController, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(coolController, "isStructureFormed")) {
            throw new IllegalStateException("Rig 2 L3 Deep-Cooling CryogenicFreezer failed to form");
        }
        coolController.getClass().getMethod("setRecipeMapIndex", int.class).invoke(coolController, 2);
        topUpControllerEnergy(coolController);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(coolGelidHatch, "getImportFluids")),
                queryGtqtFluid("GelidCryotheum", 8_000));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(coolFluidIn, "getImportFluids")),
                queryGtFluid("Helium", "LIQUID", 500));
        setBusSlot0(coolItemIn, queryMaterialItem("ingotHot", "HSSE", 1));

        int rx3 = px + 6, rz3 = pz - 12;
        clearAirVolume(world, rx3 - 4, baseY, rz3 - 2, rx3 + 4, baseY + 6, rz3 + 8);
        evPump = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY + 1, rz3),
                coreMtes.getField("LOW_POWER_TURBOMOLECULAR_PUMP").get(null), north);
        creativeAutoBuild(player, evPump, "EV_TurbomolecularPump", Collections.emptyMap());
        upgradeAbilityHatches(world, evPump, "PRESSURE_CONTAINER", true, pressureHatches[8]);
        upgradeAbilityHatches(world, evPump, "INPUT_ENERGY", false, energyHatches[5]);
        upgradeAbilityHatches(world, evPump, "IMPORT_FLUIDS", false, fluidInHatches[6]);
        evFluidOut = placeExportFluidOnPumpShell(world, evPump, rx3 - 1, baseY, rz3, rx3 + 1, baseY + 2, rz3 + 5,
                fluidOutHatches[6], up);
        evPressure = firstAbility(evPump, "PRESSURE_CONTAINER", true);
        evFluidIn = firstAbilityOwner(evPump, "IMPORT_FLUIDS", false);
        Object evMuffler = firstAbilityOwner(evPump, "MUFFLER_HATCH", false);
        evMufflerFrontPos = ProbeCommon.offset(invokeNoArg(evMuffler, "getPos"), invokeNoArg(evMuffler, "getFrontFacing"));
        setBlockState(world, evMufflerFrontPos, queryAirState());
        if (!(Boolean) invokeNoArg(evPump, "toggleCryopumpMode") || !(Boolean) invokeNoArg(evPump, "isCryopumpMode")) {
            throw new IllegalStateException("EV TurbomolecularPump failed to enter Cryopump mode");
        }
        topUpControllerEnergy(evPump);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(evFluidIn, "getImportFluids")),
                queryGtFluid("Nitrogen", "LIQUID", 4_000));
        setPressureParticles(evPressure, 101_325.0 * ((Number) invokeNoArg(evPressure, "getVolume")).doubleValue());

        int rx4 = px + 18, rz4 = pz - 12;
        clearAirVolume(world, rx4 - 5, baseY, rz4 - 2, rx4 + 5, baseY + 10, rz4 + 10);
        luvPump = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx4, baseY + 3, rz4),
                coreMtes.getField("HIGH_POWER_TURBOMOLECULAR_PUMP").get(null), north);
        creativeAutoBuild(player, luvPump, "LuV_TurbomolecularPump", Collections.emptyMap());
        upgradeAbilityHatches(world, luvPump, "PRESSURE_CONTAINER", true, pressureHatches[9]);
        upgradeAbilityHatches(world, luvPump, "INPUT_ENERGY", false, energyHatches[6]);
        upgradeAbilityHatches(world, luvPump, "IMPORT_FLUIDS", false, fluidInHatches[6]);
        luvFluidOut = placeExportFluidOnPumpShell(world, luvPump, rx4 - 2, baseY, rz4, rx4 + 2, baseY + 6, rz4 + 7,
                fluidOutHatches[6], up);
        luvPressure = firstAbility(luvPump, "PRESSURE_CONTAINER", true);
        luvFluidIn = firstAbilityOwner(luvPump, "IMPORT_FLUIDS", false);
        if (!(Boolean) invokeNoArg(luvPump, "toggleCryopumpMode") || !(Boolean) invokeNoArg(luvPump, "isCryopumpMode")) {
            throw new IllegalStateException("LuV TurbomolecularPump failed to enter Cryopump mode");
        }
        topUpControllerEnergy(luvPump);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(luvFluidIn, "getImportFluids")),
                queryGtFluid("Helium", "LIQUID", 2_000));
        setPressureParticles(luvPressure, 500.0 * ((Number) invokeNoArg(luvPressure, "getVolume")).doubleValue());
    }

    private void stepLiquefactionAssertions() throws Exception {
        topUpControllerEnergy(liqController);
        long sinkHu = ((Number) invokeNoArg(liqSink, "getTrendStoredHu")).longValue();
        long debt = ((Number) invokeNoArg(liqController, "getCondenserDebtHu")).longValue();
        if (liqStage == 0) {
            int ln2 = amountOf(liqOut0, liqOut1, queryGtFluid("Nitrogen", "LIQUID", 1));
            int hotL2 = amountOf(liqOut0, liqOut1, queryGtqtFluid("L2RefrigerantHot", 1));
            if (ln2 == 100 && hotL2 == 100 && sinkHu == 780L && debt == 0L) {
                liqStage = 1;
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(liqIn0, "getImportFluids")),
                        queryGtFluid("Helium", "GAS", 100));
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(liqIn1, "getImportFluids")),
                        queryGtqtFluid("L2RefrigerantCold", 200));
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(liqOut0, "getExportFluids")), null);
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(liqOut1, "getExportFluids")), null);
            }
        } else if (liqStage == 1) {
            int lhe = amountOf(liqOut0, liqOut1, queryGtFluid("Helium", "LIQUID", 1));
            int hotL2 = amountOf(liqOut0, liqOut1, queryGtqtFluid("L2RefrigerantHot", 1));
            if (lhe == 100 && hotL2 == 200 && sinkHu == 3500L && debt == 0L) {
                liqVerified = true;
                LOGGER.info("GTQT_P35A_L3_LIQUEFY_OK ln2=100 lhe=100 hotL2=300 sinkHu=3500 debt=0");
            }
        }
    }

    private void stepDeepCoolingAssertions() throws Exception {
        topUpControllerEnergy(coolController);
        int prog = ((Number) invokeNoArg(coolController, "getL3ProgressTicks")).intValue();
        if (prog > 0) coolSawProgress = true;
        long debt = ((Number) invokeNoArg(coolController, "getCondenserDebtHu")).longValue();
        if (debt != 0L) {
            throw new IllegalStateException("Deep cooling must not accrue condenser debt, got " + debt);
        }
        Object outStack = getBusSlot0(coolItemOut);
        if (!ProbeCommon.isEmptyStack(outStack)) {
            if (!coolSawProgress) {
                throw new IllegalStateException("Deep cooling finished without observing active progress");
            }
            Object expected = queryMaterialItem("ingot", "HSSE", 1);
            if (!sameItemMeta(outStack, expected)
                    || ((Number) invokeNoArg(outStack, "func_190916_E")).intValue() != 1) {
                throw new IllegalStateException("Unexpected cooled output item: " + outStack);
            }
            int heGas = amountOf(coolFluidOut, null, queryGtFluid("Helium", "GAS", 1));
            int gelid = tankAt0(invokeNoArg(coolGelidHatch, "getImportFluids")).getFluidAmount();
            if (heGas != 500 || gelid != 8_000) {
                throw new IllegalStateException("Conservation failure in deep cooling: heGas=" + heGas + " gelid=" + gelid);
            }
            coolVerified = true;
            LOGGER.info("GTQT_P35A_L3_DEEP_COOL_OK ingot=hsse heGas=500 gelidIntact=8000 debt=0");
        }
    }

    private void stepCryopumpAssertions(Object world) throws Exception {
        topUpControllerEnergy(evPump);
        topUpControllerEnergy(luvPump);
        String evState = ((Enum<?>) invokeNoArg(evPump, "getCryopumpState")).name();
        double evTrapped = ((Number) invokeNoArg(evPump, "getTrappedPaL")).doubleValue();
        double evParticles = ((Number) invokeNoArg(evPressure, "getParticles")).doubleValue();
        int evLn2 = tankAt0(invokeNoArg(evFluidIn, "getImportFluids")).getFluidAmount();
        int evN2Gas = tankAt0(invokeNoArg(evFluidOut, "getExportFluids")).getFluidAmount();
        pumpStageTicks++;

        if (pumpStage == 0) {
            if (pumpStageTicks >= 3) {
                if (!"ROUGHING".equals(evState) || evTrapped != 0.0 || evLn2 != 4_000 || evN2Gas != 0) {
                    throw new IllegalStateException("EV roughing interlock failed: state=" + evState
                            + " trapped=" + evTrapped + " ln2=" + evLn2 + " gas=" + evN2Gas);
                }
                double luvTrapped = ((Number) invokeNoArg(luvPump, "getTrappedPaL")).doubleValue();
                int luvHeGas = tankAt0(invokeNoArg(luvFluidOut, "getExportFluids")).getFluidAmount();
                if (luvTrapped <= 0.0 || luvHeGas <= 0) {
                    throw new IllegalStateException("LuV LHe cryopump did not pump/return He gas: trapped="
                            + luvTrapped + " heGas=" + luvHeGas);
                }
                double vol = ((Number) invokeNoArg(evPressure, "getVolume")).doubleValue();
                evParticlesSnapshot = 1_000.0 * vol;
                setPressureParticles(evPressure, evParticlesSnapshot);
                pumpStage = 1;
                pumpStageTicks = 0;
            }
            return;
        }

        if (pumpStage == 1) {
            if (pumpStageTicks >= 5) {
                double removed = evParticlesSnapshot - evParticles;
                if (evTrapped <= 0.0 || Math.abs(evTrapped - removed) > 1.0E-7) {
                    throw new IllegalStateException("EV cryopump particle conservation failed: trapped=" + evTrapped
                            + " removed=" + removed + " state=" + evState);
                }
                evLn2Used = 4_000 - evLn2;
                if (evLn2Used <= 0 || evN2Gas != evLn2Used) {
                    throw new IllegalStateException("EV cryopump 1:1 LN2->N2 failed: used=" + evLn2Used + " gas=" + evN2Gas);
                }
                verifyPumpDismantleNbt(evPump);
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(evFluidIn, "getImportFluids")), null);
                double vol2 = ((Number) invokeNoArg(evPressure, "getVolume")).doubleValue();
                evParticlesSnapshot = 500.0 * vol2;
                setPressureParticles(evPressure, evParticlesSnapshot);
                evTrappedSnapshot = evTrapped;
                pumpStage = 2;
                pumpStageTicks = 0;
            }
            return;
        }

        if (pumpStage == 2) {
            if (pumpStageTicks >= 4) {
                double rate = ((Number) invokeNoArg(evPump, "getEffectiveRate")).doubleValue();
                if (!"NO_COOLANT".equals(evState) || rate != 0.0
                        || evParticles != evParticlesSnapshot || evTrapped != evTrappedSnapshot) {
                    throw new IllegalStateException("Coolant cutoff must halt at 0 speed: state=" + evState
                            + " rate=" + rate + " dp=" + (evParticles - evParticlesSnapshot));
                }
                setBlockState(world, evMufflerFrontPos, queryStoneState());
                if (!(Boolean) invokeNoArg(evPump, "triggerCryopumpRegen")) {
                    throw new IllegalStateException("triggerCryopumpRegen returned false");
                }
                pumpStage = 3;
                pumpStageTicks = 0;
            }
            return;
        }

        if (pumpStage == 3) {
            if (pumpStageTicks >= 4) {
                int regenTicks = ((Number) invokeNoArg(evPump, "getRegenProgressTicks")).intValue();
                if (!"EXHAUST_BLOCKED".equals(evState) || regenTicks != 0 || evTrapped != evTrappedSnapshot) {
                    throw new IllegalStateException("Blocked muffler must stall regen: state=" + evState
                            + " regenTicks=" + regenTicks + " trapped=" + evTrapped);
                }
                setBlockState(world, evMufflerFrontPos, queryAirState());
                pumpStage = 4;
                pumpStageTicks = 0;
            }
            return;
        }

        if (pumpStage == 4) {
            if (evTrapped == 0.0 && "IDLE".equals(evState)) {
                if (pumpStageTicks < 200) {
                    throw new IllegalStateException("Regen finished too early at tick " + pumpStageTicks);
                }
                pumpVerified = true;
                LOGGER.info("GTQT_P35A_CRYOPUMP_OK evLn2Returned=" + evLn2Used + " regenTicks=" + pumpStageTicks
                        + " luvLHeActive=true");
            } else if (pumpStageTicks > 220) {
                throw new IllegalStateException("Regen timed out: state=" + evState + " trapped=" + evTrapped
                        + " progress=" + invokeNoArg(evPump, "getRegenProgressTicks"));
            }
        }
    }

    private void verifyPumpDismantleNbt(Object pump) throws Exception {
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object tag = nbtCls.getConstructor().newInstance();
        pump.getClass().getMethod("writeItemStackData", nbtCls).invoke(pump, tag);
        if (!(Boolean) nbtCls.getMethod("func_74764_b", String.class).invoke(tag, "Cryopump")) {
            throw new IllegalStateException("Dismantle NBT missing Cryopump balance tag");
        }
        Object stack = invokeNoArg(pump, "getStackForm");
        stack.getClass().getMethod("func_77982_d", nbtCls).invoke(stack, tag);
        int limit = ((Number) pump.getClass().getMethod("getItemStackLimit",
                Class.forName("net.minecraft.item.ItemStack")).invoke(pump, stack)).intValue();
        if (limit != 1) {
            throw new IllegalStateException("Expected dismantled cryopump stack limit 1, got " + limit);
        }
    }

    private void prepareGuiShowcase() throws Exception {
        clearBusSlot0(coolItemOut);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(coolFluidOut, "getExportFluids")), null);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(coolFluidIn, "getImportFluids")),
                queryGtFluid("Helium", "LIQUID", 1_000));
        setBusSlot0(coolItemIn, queryMaterialItem("ingotHot", "HSSE", 2));
        topUpControllerEnergy(coolController);

        double vol = ((Number) invokeNoArg(evPressure, "getVolume")).doubleValue();
        setPressureParticles(evPressure, 900.0 * vol);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(evFluidIn, "getImportFluids")),
                queryGtFluid("Nitrogen", "LIQUID", 8_000));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(evFluidOut, "getExportFluids")), null);
        topUpControllerEnergy(evPump);
    }

    private void maintainGuiShowcase() throws Exception {
        topUpControllerEnergy(coolController);
        topUpControllerEnergy(evPump);
        double p = ((Number) invokeNoArg(evPressure, "getPressure")).doubleValue();
        if (p < 50.0) {
            double vol = ((Number) invokeNoArg(evPressure, "getVolume")).doubleValue();
            setPressureParticles(evPressure, 900.0 * vol);
        }
        IFluidTank evIn = tankAt0(invokeNoArg(evFluidIn, "getImportFluids"));
        if (evIn.getFluidAmount() < 2_000) {
            ProbeCommon.setTankFluid(evIn, queryGtFluid("Nitrogen", "LIQUID", 8_000));
        }
        IFluidTank evOut = tankAt0(invokeNoArg(evFluidOut, "getExportFluids"));
        if (evOut.getFluidAmount() > 30_000) {
            ProbeCommon.setTankFluid(evOut, null);
        }
    }

    private void driveServerGuiStages(Object player) throws Exception {
        Object open = player.getClass().getField("field_71070_bA").get(player);
        Object inv = player.getClass().getField("field_71069_bz").get(player);
        if (serverGuiStage == 0) {
            if (++serverGuiWaitTicks < 8) return;
            openMui2Gui(player, coolController);
            serverGuiStage = 1;
            serverGuiWaitTicks = 0;
        } else if (serverGuiStage == 1) {
            if (open == inv) {
                serverGuiStage = 2;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 2) {
            if (++serverGuiWaitTicks < 6) return;
            openMui2Gui(player, evPump);
            serverGuiStage = 3;
            serverGuiWaitTicks = 0;
        } else if (serverGuiStage == 3) {
            if (open == inv) {
                serverGuiStage = 4;
            }
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || clientDone || clientFailed || event.phase != TickEvent.Phase.END) return;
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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p35a user="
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
            File shotDir = new File(System.getProperty("gtqt.p35a.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityCryogenicFreezer");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 900) throw new IllegalStateException("Timed out waiting for CryogenicFreezer Shot 01 GUI");
                    return;
                }
                guiOpenTicks++;
                if (guiOpenTicks == 10 || guiOpenTicks == 15) scrollDisplayToBottom(mui);
                if (guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P35A",
                        new File(shotDir, "01_cryogenic_freezer_mode2_l3_mui2.png"), pos, s -> true)) {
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
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityTurbomolecularPump");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 250) throw new IllegalStateException("Timed out waiting for TurbomolecularPump Shot 02 GUI");
                    return;
                }
                guiOpenTicks++;
                if (guiOpenTicks == 10 || guiOpenTicks == 15) scrollDisplayToBottom(mui);
                if (guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P35A",
                        new File(shotDir, "02_turbomolecular_cryopump_mui2.png"), pos, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                closeGui(mc);
                verifyGuideQtAutoUpdateAndValidation();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/refrigeration");
                clientStage = 3;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 3) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 120) throw new IllegalStateException("GuideScreen(gtqt/refrigeration) did not open");
                    return;
                }
                if (++guiOpenTicks < 18) return;
                if (!captureAnyGuiScreenshot("GTQT_P35A",
                        new File(shotDir, "03_guideqt_p35a_refrigeration.png"), guideScreenCls)) {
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
            LOGGER.error("GTQT_P35A_CLIENT_FAILED error=" + t, t);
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
        LOGGER.info("GTQT_P35A_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length + " warnings=0");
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
        LOGGER.error("GTQT_P35A_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void buildFreezerShell(Object world, int cx, int cy, int cz, Object casing, Object coil) throws Exception {
        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = 0; dz <= 2; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    Object pos = ProbeCommon.newBlockPos(cx + dx, cy + dy, cz + dz);
                    if (dy == 0 || dy == 3) {
                        setBlockState(world, pos, casing);
                    } else if (dx == 0 && dz == 1) {
                        setBlockState(world, pos, queryAirState());
                    } else {
                        setBlockState(world, pos, coil);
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

    private static Object placeExportFluidOnPumpShell(Object world, Object pump, int x0, int y0, int z0,
                                                      int x1, int y1, int z1, Object exportSample, Object facing)
            throws Exception {
        Object casingState = invokeNoArg(pump, "getCasingBlock");
        Method getState = world.getClass().getMethod("func_180495_p", Class.forName("net.minecraft.util.math.BlockPos"));
        for (int y = y1; y >= y0; y--) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    Object pos = ProbeCommon.newBlockPos(x, y, z);
                    if (casingState.equals(getState.invoke(world, pos))) {
                        Object placed = placeMetaTileEntity(world, pos, exportSample, facing);
                        invokeNoArg(pump, "checkStructurePattern");
                        if (!(Boolean) invokeNoArg(pump, "isStructureFormed")) {
                            throw new IllegalStateException("Pump unformed after adding optional EXPORT_FLUIDS");
                        }
                        return placed;
                    }
                }
            }
        }
        throw new IllegalStateException("No casing slot found on pump shell for EXPORT_FLUIDS");
    }

    private static Object abilityKey(String fieldName, boolean gtqtAbility) throws Exception {
        String cls = gtqtAbility
                ? "meowmel.gtqtcore.api.metatileentity.multiblock.GTQTMultiblockAbility"
                : "gregtech.api.metatileentity.multiblock.MultiblockAbility";
        return Class.forName(cls).getField(fieldName).get(null);
    }

    private static Object firstAbility(Object controller, String fieldName, boolean gtqtAbility) throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Collection<?> list = (Collection<?>) base.getMethod("getAbilities", abilityCls)
                .invoke(controller, abilityKey(fieldName, gtqtAbility));
        if (list.isEmpty()) throw new IllegalStateException("Missing ability " + fieldName);
        return list.iterator().next();
    }

    private static Object firstAbilityOwner(Object controller, String fieldName, boolean gtqtAbility) throws Exception {
        Object entry = firstAbility(controller, fieldName, gtqtAbility);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        if (mteCls.isInstance(entry)) return entry;
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Object owner = base.getMethod("getAbilityOwner", Object.class).invoke(controller, entry);
        if (owner == null) throw new IllegalStateException("No owner for ability " + fieldName);
        return owner;
    }

    private static void upgradeAbilityHatches(Object world, Object controller, String fieldName, boolean gtqtAbility,
                                              Object replacementSample) throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls)
                .invoke(controller, abilityKey(fieldName, gtqtAbility));
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Method getOwner = base.getMethod("getAbilityOwner", Object.class);
        Method replace = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls);
        List<Object> owners = new ArrayList<>();
        for (Object h : hatches) {
            Object owner = mteCls.isInstance(h) ? h : getOwner.invoke(controller, h);
            if (owner != null && !owners.contains(owner)) owners.add(owner);
        }
        if (owners.isEmpty()) throw new IllegalStateException("No owners for ability " + fieldName);
        for (Object owner : owners) {
            Object pos = invokeNoArg(owner, "getPos");
            Object front = invokeNoArg(owner, "getFrontFacing");
            Object holder = ProbeCommon.getTileEntity(world, pos);
            Object placed = replace.invoke(holder, replacementSample);
            mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, front);
        }
        invokeNoArg(controller, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(controller, "isStructureFormed")) {
            throw new IllegalStateException("Controller unformed after upgrading " + fieldName);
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

    private static int amountOf(Object hatch0, Object hatch1, FluidStack target) throws Exception {
        int total = 0;
        if (hatch0 != null) total += amountInExportHatch(hatch0, target);
        if (hatch1 != null) total += amountInExportHatch(hatch1, target);
        return total;
    }

    private static int amountInExportHatch(Object hatch, FluidStack target) throws Exception {
        IFluidTank tank = tankAt0(invokeNoArg(hatch, "getExportFluids"));
        FluidStack cur = tank.getFluid();
        return (cur != null && cur.isFluidEqual(target)) ? cur.amount : 0;
    }

    private static IFluidTank tankAt0(Object tankList) throws Exception {
        return (IFluidTank) tankList.getClass().getMethod("getTankAt", int.class).invoke(tankList, 0);
    }

    private static FluidStack queryGtFluid(String matName, String keyName, int amount) throws Exception {
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        Object key = Class.forName("gregtech.api.fluids.store.FluidStorageKeys").getField(keyName).get(null);
        return (FluidStack) mat.getClass()
                .getMethod("getFluid", Class.forName("gregtech.api.fluids.store.FluidStorageKey"), int.class)
                .invoke(mat, key, amount);
    }

    private static FluidStack queryGtqtFluid(String matName, int amount) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials").getField(matName).get(null);
        return (FluidStack) mat.getClass().getMethod("getFluid", int.class).invoke(mat, amount);
    }

    private static Object queryMaterialItem(String prefixName, String matName, int count) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField(prefixName).get(null);
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", Class.forName("gregtech.api.unification.ore.OrePrefix"),
                        Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, count);
    }

    private static void setBusSlot0(Object bus, Object stack) throws Exception {
        Object inv = invokeNoArg(bus, "getImportItems");
        inv.getClass().getMethod("setStackInSlot", int.class, Class.forName("net.minecraft.item.ItemStack"))
                .invoke(inv, 0, stack);
    }

    private static Object getBusSlot0(Object bus) throws Exception {
        Object inv = invokeNoArg(bus, "getExportItems");
        return inv.getClass().getMethod("getStackInSlot", int.class).invoke(inv, 0);
    }

    private static void clearBusSlot0(Object bus) throws Exception {
        Object inv = invokeNoArg(bus, "getExportItems");
        Object empty = Class.forName("net.minecraft.item.ItemStack").getField("field_190927_a").get(null);
        inv.getClass().getMethod("setStackInSlot", int.class, Class.forName("net.minecraft.item.ItemStack"))
                .invoke(inv, 0, empty);
    }

    private static boolean sameItemMeta(Object a, Object b) throws Exception {
        if (ProbeCommon.isEmptyStack(a) || ProbeCommon.isEmptyStack(b)) return false;
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        return stackCls.getMethod("func_77973_b").invoke(a) == stackCls.getMethod("func_77973_b").invoke(b)
                && stackCls.getMethod("func_77960_j").invoke(a).equals(stackCls.getMethod("func_77960_j").invoke(b));
    }

    private static void setPressureParticles(Object pressureContainer, double particles) throws Exception {
        pressureContainer.getClass().getMethod("setParticles", double.class).invoke(pressureContainer, particles);
    }

    private static void topUpControllerEnergy(Object controller) throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls)
                .invoke(controller, abilityKey("INPUT_ENERGY", false));
        for (Object h : hatches) {
            IEnergyContainer energy = (IEnergyContainer) h;
            long missing = energy.getEnergyCapacity() - energy.getEnergyStored();
            if (missing > 0) energy.changeEnergy(missing);
        }
    }

    private static Object queryAirState() throws Exception {
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        return air.getClass().getMethod("func_176223_P").invoke(air);
    }

    private static Object queryStoneState() throws Exception {
        Object stone = Class.forName("net.minecraft.init.Blocks").getField("field_150348_b").get(null);
        return stone.getClass().getMethod("func_176223_P").invoke(stone);
    }

    private static Object enumVal(Class<?> cls, String name) throws Exception {
        return cls.getField(name).get(null);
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
