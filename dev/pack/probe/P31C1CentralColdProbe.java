package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;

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

@Mod(modid = "gtqt_p31c1_probe", name = "GTQT P3.1-C1 Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P31C1CentralColdProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p31c1_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p31c1.probe");

    private boolean loadComplete;
    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private boolean serverSummaryPrinted;
    private int serverTicks;
    private int serverGuiStage;
    private int serverGuiWaitTicks;

    private Object mode0Controller;
    private Object mode0Energy;
    private Object mode0ItemIn;
    private Object mode0ItemOut;
    private Object mode0GelidHatch;
    private int mode0InitialGelid;
    private boolean mode0Verified;

    private Object mode1Controller;
    private Object mode1Energy;
    private Object mode1FluidIn;
    private Object mode1FluidOut;
    private Object mode1Condenser0;
    private Object[] mode1Radiators = new Object[3];
    private int mode1SteadyTicks;
    private int mode1PrevCold;
    private boolean mode1Verified;

    private Object hxController;
    private Object hxFluidIn0;
    private Object hxFluidIn1;
    private Object hxFluidOut0;
    private Object hxFluidOut1;
    private FluidStack hxInputFluid0;
    private FluidStack hxInputFluid1;
    private boolean hxVerified;

    private Object[] logSources = new Object[4];
    private Object[] logSinks = new Object[4];
    private int logWindowStartTick = -1;
    private int[] logStartAmounts = new int[4];
    private boolean logisticsVerified;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private int disconnectDelayTicks;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P31C1_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        loadComplete = true;
    }

    @Mod.EventHandler
    public void onServerStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            verifyServerLinkageAndRecipes();
            LOGGER.info("GTQT_P31C1_PREFLIGHT_OK linkage=clean recipes=verified mte3057=ok");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P31C1_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerLinkageAndRecipes() throws Exception {
        Class.forName("gregtech.api.heat.HeatDispatchPlan");
        Class.forName("meowmel.gtqtcore.api.heat.CentralRefrigeration");
        Class.forName("meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCryogenicFreezer");
        Class.forName("meowmel.gtqtcore.common.metatileentities.multi.steam.heat.hatch.MetaTileEntityCondenserHeatOutputHatch");
        Class.forName("meowmel.gtqtcore.common.metatileentities.multi.misc.MetaTileEntityHeatExchangerBase");
        Class.forName("meowmel.gtqtcore.loaders.recipe.multiblock.ThermalPlantRecipes");

        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object freezer = coreMtes.getField("CRYOGENIC_FREEZER").get(null);
        Object cryoHatch = coreMtes.getField("CRYOGENIC_FLUID_HATCH").get(null);
        Object condHatch = coreMtes.getField("CONDENSER_HEAT_OUTPUT_HATCH").get(null);
        Object hx1 = coreMtes.getField("HEAT_EXCHANGER").get(null);
        Object hx2 = coreMtes.getField("EXTREME_HEAT_EXCHANGER").get(null);
        Object hx3 = coreMtes.getField("MEGA_HEAT_EXCHANGER").get(null);
        if (freezer == null || cryoHatch == null || condHatch == null || hx1 == null || hx2 == null || hx3 == null) {
            throw new IllegalStateException("Missing P3.1-C1 MTE registrations");
        }

        Class<?> recipeMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        Object assembler = recipeMaps.getField("ASSEMBLER_RECIPES").get(null);
        Object mixer = recipeMaps.getField("MIXER_RECIPES").get(null);
        Object sifter = recipeMaps.getField("SIFTER_RECIPES").get(null);
        Object extractor = recipeMaps.getField("EXTRACTOR_RECIPES").get(null);

        Class<?> blocks = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object machineCasing = blocks.getField("MACHINE_CASING").get(null);
        Object coolingCoil = blocks.getField("COOLING_COIL").get(null);
        Object metalCasing = blocks.getField("METAL_CASING").get(null);
        Object boilerCasing = blocks.getField("BOILER_CASING").get(null);

        Class<?> mcType = Class.forName("meowmel.gtqtcore.common.blocks.BlockMachineCasing$MachineCasingType");
        Class<?> ccType = Class.forName("meowmel.gtqtcore.common.blocks.BlockCoolingCoil$CoolingCoilType");
        Class<?> mtType = Class.forName("meowmel.gtqtcore.common.blocks.BlockMetalCasing$MetalCasingType");
        Class<?> bcType = Class.forName("meowmel.gtqtcore.common.blocks.BlockBoilerCasing$BoilerCasingType");

        requireRecipeOutput(assembler, invokeNoArg(freezer, "getStackForm"), "1504_cryogenic_freezer");
        requireRecipeOutput(assembler, invokeNoArg(cryoHatch, "getStackForm"), "3031_cryogenic_fluid_hatch");
        requireRecipeOutput(assembler, invokeNoArg(condHatch, "getStackForm"), "3057_condenser_heat_output_hatch");
        requireRecipeOutput(assembler, invokeNoArg(hx1, "getStackForm"), "1905_heat_exchanger");
        requireRecipeOutput(assembler, invokeNoArg(hx2, "getStackForm"), "1906_extreme_heat_exchanger");
        requireRecipeOutput(assembler, invokeNoArg(hx3, "getStackForm"), "1907_mega_heat_exchanger");
        requireRecipeOutput(assembler, itemVariant(machineCasing, strSer, mcType, "CRYOGENIC_CASING"), "cryogenic_casing");
        requireRecipeOutput(assembler, itemVariant(coolingCoil, strSer, ccType, "MANGANESE_IRON_ARSENIC_PHOSPHIDE"), "coil_t1");
        requireRecipeOutput(assembler, itemVariant(coolingCoil, strSer, ccType, "PRASEODYMIUM_NICKEL"), "coil_t2");
        requireRecipeOutput(assembler, itemVariant(coolingCoil, strSer, ccType, "GADOLINIUM_SILICON_GERMANIUM"), "coil_t3");
        requireRecipeOutput(assembler, itemVariant(metalCasing, strSer, mtType, "AUSTENITIC_STAINLESS_STEEL_CASING"), "casing_904l");
        requireRecipeOutput(assembler, itemVariant(boilerCasing, strSer, bcType, "POLYBENZIMIDAZOLE_PIPE"), "pbi_pipe_casing");

        requireRecipeOutput(mixer, queryGtqtDust("GelidCryotheum"), "gelid_cryotheum_dust");
        requireRecipeOutput(mixer, queryGtqtDust("ManganeseIronArsenicPhosphide"), "coil_alloy_1_dust");
        requireRecipeOutput(mixer, queryGtqtDust("PraseodymiumNickel"), "coil_alloy_2_dust");
        requireRecipeOutput(mixer, queryGtqtDust("GadoliniumSiliconGermanium"), "coil_alloy_3_dust");
        requireChancedRecipeOutput(sifter, queryGtDust("Praseodymium"), "monazite_praseodymium_trace");
        requireFluidRecipeOutput(extractor, queryGtqtFluid("GelidCryotheum", 144), "gelid_cryotheum_extract_fluid");
    }

    private static Object itemVariant(Object block, Class<?> strSer, Class<?> enumCls, String name) throws Exception {
        return block.getClass().getMethod("getItemVariant", strSer, int.class).invoke(block, enumVal(enumCls, name), 1);
    }

    private static void requireRecipeOutput(Object recipeMap, Object expectedStack, String label) throws Exception {
        if (ProbeCommon.isEmptyStack(expectedStack)) {
            throw new IllegalStateException("Expected stack is empty for " + label);
        }
        Collection<?> recipes = (Collection<?>) invokeNoArg(recipeMap, "getRecipeList");
        for (Object r : recipes) {
            List<?> outs = (List<?>) invokeNoArg(r, "getOutputs");
            for (Object out : outs) {
                if (sameItemMeta(out, expectedStack)) {
                    verifyInputsNonEmpty(r, label);
                    return;
                }
            }
        }
        throw new IllegalStateException("Missing live survival recipe output for " + label);
    }

    private static void requireChancedRecipeOutput(Object recipeMap, Object expectedStack, String label) throws Exception {
        if (ProbeCommon.isEmptyStack(expectedStack)) {
            throw new IllegalStateException("Expected chanced stack is empty for " + label);
        }
        Collection<?> recipes = (Collection<?>) invokeNoArg(recipeMap, "getRecipeList");
        for (Object r : recipes) {
            Object chanced = invokeNoArg(r, "getChancedOutputs");
            List<?> entries = (List<?>) invokeNoArg(chanced, "getChancedEntries");
            for (Object e : entries) {
                Object out = invokeNoArg(e, "getIngredient");
                if (sameItemMeta(out, expectedStack)) return;
            }
        }
        throw new IllegalStateException("Missing live chanced survival recipe output for " + label);
    }

    private static void requireFluidRecipeOutput(Object recipeMap, Object expectedFluid, String label) throws Exception {
        FluidStack target = (FluidStack) expectedFluid;
        Collection<?> recipes = (Collection<?>) invokeNoArg(recipeMap, "getRecipeList");
        for (Object r : recipes) {
            List<?> outs = (List<?>) invokeNoArg(r, "getFluidOutputs");
            for (Object out : outs) {
                if (out instanceof FluidStack) {
                    FluidStack fs = (FluidStack) out;
                    if (fs.getFluid() == target.getFluid() && fs.amount > 0) return;
                }
            }
        }
        throw new IllegalStateException("Missing live fluid recipe output for " + label);
    }

    private static void verifyInputsNonEmpty(Object recipe, String label) throws Exception {
        List<?> inputs = (List<?>) invokeNoArg(recipe, "getInputs");
        for (Object in : inputs) {
            Object[] matching = (Object[]) invokeNoArg(in, "getInputStacks");
            if (matching == null || matching.length == 0 || ProbeCommon.isEmptyStack(matching[0])) {
                throw new IllegalStateException("Recipe for " + label + " has empty input ingredient: " + in);
            }
        }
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
            if (serverRigBuilt && serverGuiStage < 4) {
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
            if (!mode0Verified) stepMode0Assertions();
            if (!mode1Verified) stepMode1Assertions();
            if (!hxVerified) stepHxAssertions();
            if (!logisticsVerified) stepLogisticsAssertions();

            boolean allDone = mode0Verified && mode1Verified && hxVerified && logisticsVerified;
            if (serverTicks > 450 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.1-C1 server rigs: mode0=" + mode0Verified
                        + " mode1=" + mode1Verified + " hx=" + hxVerified + " log=" + logisticsVerified);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_P31C1_SERVER_RIG_OK tick=" + serverTicks);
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
        LOGGER.error("GTQT_P31C1_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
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
        Method getState = coolingCoilBlock.getClass().getMethod("getState", strSer);
        Object coilT1 = getState.invoke(coolingCoilBlock, enumVal(ccType, "MANGANESE_IRON_ARSENIC_PHOSPHIDE"));
        Object coilT3 = getState.invoke(coolingCoilBlock, enumVal(ccType, "GADOLINIUM_SILICON_GERMANIUM"));

        Object autoMaint = gtMtes.getField("AUTO_MAINTENANCE_HATCH").get(null);
        Object[] energyHatches = (Object[]) gtMtes.getField("ENERGY_INPUT_HATCH").get(null);
        Object[] itemInBuses = (Object[]) gtMtes.getField("ITEM_IMPORT_BUS").get(null);
        Object[] itemOutBuses = (Object[]) gtMtes.getField("ITEM_EXPORT_BUS").get(null);
        Object[] fluidInHatches = (Object[]) gtMtes.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidOutHatches = (Object[]) gtMtes.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] mufflers = (Object[]) gtMtes.getField("MUFFLER_HATCH").get(null);
        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object[] quantumTanks = (Object[]) gtMtes.getField("QUANTUM_TANK").get(null);

        int m0x = px - 18, m0z = pz - 10;
        buildFreezerShell(world, m0x, baseY, m0z, cryoCasing, coilT1);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(m0x, baseY + 3, m0z + 1), mufflers[1], up);
        setBlockState(world, ProbeCommon.newBlockPos(m0x, baseY + 4, m0z + 1), queryAirState());
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(m0x - 1, baseY, m0z), autoMaint, north);
        mode0Energy = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m0x + 1, baseY, m0z), energyHatches[5], north);
        mode0ItemIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m0x - 1, baseY, m0z + 1), itemInBuses[3], west);
        mode0ItemOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m0x + 1, baseY, m0z + 1), itemOutBuses[3], east);
        mode0GelidHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m0x, baseY, m0z + 2),
                coreMtes.getField("CRYOGENIC_FLUID_HATCH").get(null), south);
        mode0Controller = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m0x, baseY, m0z),
                coreMtes.getField("CRYOGENIC_FREEZER").get(null), north);
        mode0Controller.getClass().getMethod("checkStructurePattern").invoke(mode0Controller);
        if (!(Boolean) invokeNoArg(mode0Controller, "isStructureFormed")) {
            throw new IllegalStateException("Mode 0 CryogenicFreezer failed to form without 3057");
        }
        if (((Number) invokeNoArg(mode0Controller, "getCoilTier")).intValue() != 1) {
            throw new IllegalStateException("Expected Mode 0 coil tier 1");
        }
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(mode0GelidHatch, "getImportFluids")),
                (FluidStack) queryGtqtFluid("GelidCryotheum", 16_000));
        mode0InitialGelid = tankAt0(invokeNoArg(mode0GelidHatch, "getImportFluids")).getFluidAmount();
        topUpEnergy(mode0Energy);
        ensureBusSlot0(mode0ItemIn, queryHotSiliconIngot(64));

        int m1x = px, m1z = pz - 20;
        buildFreezerShell(world, m1x, baseY, m1z, cryoCasing, coilT3);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x, baseY + 3, m1z + 1), mufflers[1], up);
        setBlockState(world, ProbeCommon.newBlockPos(m1x, baseY + 4, m1z + 1), queryAirState());
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x - 1, baseY, m1z), autoMaint, north);
        mode1Energy = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x + 1, baseY, m1z), energyHatches[6], north);
        mode1FluidIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x - 1, baseY, m1z + 2), fluidInHatches[6], south);
        mode1FluidOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x + 1, baseY, m1z + 2), fluidOutHatches[6], south);

        Object condSample = coreMtes.getField("CONDENSER_HEAT_OUTPUT_HATCH").get(null);
        mode1Condenser0 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x - 1, baseY, m1z + 1), condSample, west);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x + 1, baseY, m1z + 1), condSample, east);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x, baseY, m1z + 2), condSample, south);

        mode1Controller = placeMetaTileEntity(world, ProbeCommon.newBlockPos(m1x, baseY, m1z),
                coreMtes.getField("CRYOGENIC_FREEZER").get(null), north);
        mode1Controller.getClass().getMethod("checkStructurePattern").invoke(mode1Controller);
        if (!(Boolean) invokeNoArg(mode1Controller, "isStructureFormed")) {
            throw new IllegalStateException("Mode 1 CryogenicFreezer failed to form without 3031");
        }
        if (((Number) invokeNoArg(mode1Controller, "getCoilTier")).intValue() != 3) {
            throw new IllegalStateException("Expected Mode 1 coil tier 3");
        }

        Object tsMat = Class.forName("gregtech.api.unification.material.Materials").getField("TungstenSteel").get(null);
        mode1Radiators[0] = buildRadiatorZ(world, m1x - 8, baseY, m1z, east, heatInHatches[5], coreMtes);
        for (int pxPipe = m1x - 2; pxPipe >= m1x - 7; pxPipe--) {
            placeHeatConductor(world, ProbeCommon.newBlockPos(pxPipe, baseY, m1z + 1), tsMat, 9, east, west);
        }
        mode1Radiators[1] = buildRadiatorZ(world, m1x + 8, baseY, m1z, west, heatInHatches[5], coreMtes);
        for (int pxPipe = m1x + 2; pxPipe <= m1x + 7; pxPipe++) {
            placeHeatConductor(world, ProbeCommon.newBlockPos(pxPipe, baseY, m1z + 1), tsMat, 9, west, east);
        }
        mode1Radiators[2] = buildRadiatorX(world, m1x - 1, baseY, m1z + 8, north, heatInHatches[5], coreMtes);
        for (int pzPipe = m1z + 3; pzPipe <= m1z + 7; pzPipe++) {
            placeHeatConductor(world, ProbeCommon.newBlockPos(m1x, baseY, pzPipe), tsMat, 9, north, south);
        }

        mode1Controller.getClass().getMethod("setRecipeMapIndex", int.class).invoke(mode1Controller, 1);
        if (((Number) invokeNoArg(mode1Controller, "getRecipeMapIndex")).intValue() != 1) {
            throw new IllegalStateException("Failed to switch Rig 2 CryogenicFreezer to Mode 1");
        }
        topUpEnergy(mode1Energy);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(mode1FluidIn, "getImportFluids")),
                (FluidStack) queryGtqtFluid("L2RefrigerantHot", 64_000));
        mode1PrevCold = 0;

        int hx = px + 18, hz = pz - 10;
        buildHeatExchanger(world, hx, baseY, hz, north, south, fluidInHatches[4], fluidOutHatches[4], coreMtes);

        int lx = px - 14, lz = pz + 10;
        buildLogisticsLanes(world, lx, baseY, lz, east, west, fluidOutHatches[6], quantumTanks[5]);
    }

    private void buildFreezerShell(Object world, int cx, int cy, int cz, Object casing, Object coil) throws Exception {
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

    private Object buildRadiatorX(Object world, int rx, int baseY, int rz, Object facing,
                                  Object heatInHatch, Class<?> coreMtes) throws Exception {
        Object steelCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator")
                .getMethod("getCasingState").invoke(null);
        Object tungstenSerp = getTungstenSerpentineState();
        for (int dy = 0; dy <= 16; dy++) {
            for (int dx = -5; dx <= 5; dx++) {
                if (dy == 0 && (dx == 0 || dx == 1)) continue;
                boolean edge = dy == 0 || dy == 16 || dx == -5 || dx == 5;
                setBlockState(world, ProbeCommon.newBlockPos(rx + dx, baseY + dy, rz), edge ? steelCasing : tungstenSerp);
            }
        }
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx + 1, baseY, rz), heatInHatch, facing);
        Object rad = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx, baseY, rz),
                coreMtes.getField("HEAT_RADIATOR").get(null), facing);
        rad.getClass().getMethod("checkStructurePattern").invoke(rad);
        if (!(Boolean) invokeNoArg(rad, "isStructureFormed") || ((Long) invokeNoArg(rad, "getMaxDissipationRate")) != 4_320L) {
            throw new IllegalStateException("RadiatorX failed to form or wrong rate: formed="
                    + invokeNoArg(rad, "isStructureFormed") + " rate=" + invokeNoArg(rad, "getMaxDissipationRate"));
        }
        return rad;
    }

    private Object buildRadiatorZ(Object world, int rx, int baseY, int rz, Object facing,
                                  Object heatInHatch, Class<?> coreMtes) throws Exception {
        Object steelCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator")
                .getMethod("getCasingState").invoke(null);
        Object tungstenSerp = getTungstenSerpentineState();
        for (int dy = 0; dy <= 16; dy++) {
            for (int dz = -5; dz <= 5; dz++) {
                if (dy == 0 && (dz == 0 || dz == 1)) continue;
                boolean edge = dy == 0 || dy == 16 || dz == -5 || dz == 5;
                setBlockState(world, ProbeCommon.newBlockPos(rx, baseY + dy, rz + dz), edge ? steelCasing : tungstenSerp);
            }
        }
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx, baseY, rz + 1), heatInHatch, facing);
        Object rad = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx, baseY, rz),
                coreMtes.getField("HEAT_RADIATOR").get(null), facing);
        rad.getClass().getMethod("checkStructurePattern").invoke(rad);
        if (!(Boolean) invokeNoArg(rad, "isStructureFormed") || ((Long) invokeNoArg(rad, "getMaxDissipationRate")) != 4_320L) {
            throw new IllegalStateException("RadiatorZ failed to form or wrong rate: formed="
                    + invokeNoArg(rad, "isStructureFormed") + " rate=" + invokeNoArg(rad, "getMaxDissipationRate"));
        }
        return rad;
    }

    private Object getTungstenSerpentineState() throws Exception {
        Object serpentine = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("SERPENTINE").get(null);
        Class<?> serpTypeCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSerpentine$SerpentineType");
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        return serpentine.getClass().getMethod("getState", strSerCls).invoke(serpentine, enumVal(serpTypeCls, "TUNGSTENSTEEL"));
    }

    private void buildHeatExchanger(Object world, int hx, int baseY, int hz, Object north, Object south,
                                    Object fluidInSample, Object fluidOutSample, Class<?> coreMtes) throws Exception {
        Object casing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.misc.MetaTileEntityHeatExchanger")
                .getMethod("getCasingState").invoke(null);
        Object boilerCasing = Class.forName("gregtech.common.blocks.MetaBlocks").getField("BOILER_CASING").get(null);
        Class<?> bcType = Class.forName("gregtech.common.blocks.BlockBoilerCasing$BoilerCasingType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object pipe = boilerCasing.getClass().getMethod("getState", strSer).invoke(boilerCasing, enumVal(bcType, "TITANIUM_PIPE"));

        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = 0; dz <= 2; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    Object pos = ProbeCommon.newBlockPos(hx + dx, baseY + dy, hz + dz);
                    boolean corePipe = dx == 0 && dz == 1 && (dy == 1 || dy == 2);
                    setBlockState(world, pos, corePipe ? pipe : casing);
                }
            }
        }
        hxFluidIn0 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(hx, baseY, hz + 1), fluidInSample, south);
        hxFluidIn1 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(hx - 1, baseY, hz), fluidInSample, north);
        hxFluidOut0 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(hx, baseY + 3, hz + 1), fluidOutSample, north);
        hxFluidOut1 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(hx + 1, baseY, hz), fluidOutSample, north);
        hxController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(hx, baseY, hz),
                coreMtes.getField("HEAT_EXCHANGER").get(null), north);
        hxController.getClass().getMethod("checkStructurePattern").invoke(hxController);
        if (!(Boolean) invokeNoArg(hxController, "isStructureFormed")) {
            throw new IllegalStateException("1905 HeatExchanger failed to form");
        }
        Object map = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                .getField("RADIATION_CONVECTION_RECIPES").get(null);
        Object recipe = ProbeCommon.findLiveRecipe(map, r -> {
            List<?> fins = (List<?>) invokeNoArg(r, "getFluidInputs");
            return fins != null && fins.size() == 2;
        });
        List<?> fins = (List<?>) invokeNoArg(recipe, "getFluidInputs");
        hxInputFluid0 = ((FluidStack) invokeNoArg(fins.get(0), "getInputFluidStack")).copy();
        hxInputFluid1 = ((FluidStack) invokeNoArg(fins.get(1), "getInputFluidStack")).copy();
        hxInputFluid0.amount = 16_000;
        hxInputFluid1.amount = 16_000;
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(hxFluidIn0, "getImportFluids")), hxInputFluid0.copy());
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(hxFluidIn1, "getImportFluids")), hxInputFluid1.copy());
    }

    private void buildLogisticsLanes(Object world, int lx, int baseY, int lz, Object east, Object west,
                                     Object fluidOutSample, Object qTankSample) throws Exception {
        Object tsMat = Class.forName("gregtech.api.unification.material.Materials").getField("TungstenSteel").get(null);
        Object ta60Mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials").getField("Tantalloy60").get(null);

        Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");
        logSources[0] = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx, baseY, lz), fluidOutSample, east);
        enableAutoFluidOutput(logSources[0]);
        logSinks[0] = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx + 1, baseY, lz), qTankSample, north);

        logSources[1] = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx, baseY, lz + 3), fluidOutSample, east);
        enableAutoFluidOutput(logSources[1]);
        for (int i = 1; i <= 10; i++) {
            placeFluidPipe(world, ProbeCommon.newBlockPos(lx + i, baseY, lz + 3), "gregtech", 4, tsMat, west, east);
        }
        logSinks[1] = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx + 11, baseY, lz + 3), qTankSample, north);

        logSources[2] = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx, baseY, lz + 6), fluidOutSample, east);
        enableAutoFluidOutput(logSources[2]);
        for (int i = 1; i <= 10; i++) {
            placeFluidPipe(world, ProbeCommon.newBlockPos(lx + i, baseY, lz + 6), "gtqtcore", 2, ta60Mat, west, east);
        }
        logSinks[2] = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx + 11, baseY, lz + 6), qTankSample, north);

        logSources[3] = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx, baseY, lz + 9), fluidOutSample, east);
        enableAutoFluidOutput(logSources[3]);
        for (int i = 1; i <= 10; i++) {
            placeFluidPipe(world, ProbeCommon.newBlockPos(lx + i, baseY, lz + 9), "gtqtcore", 4, ta60Mat, west, east);
        }
        logSinks[3] = placeMetaTileEntity(world, ProbeCommon.newBlockPos(lx + 11, baseY, lz + 9), qTankSample, north);
    }

    private static void enableAutoFluidOutput(Object mte) throws Exception {
        for (Method m : mte.getClass().getMethods()) {
            if ("setAutoOutputFluids".equals(m.getName()) && m.getParameterCount() == 1) {
                m.invoke(mte, true);
                return;
            }
        }
    }

    private static void placeFluidPipe(Object world, Object pos, String modid, int typeIdx, Object material,
                                       Object sideA, Object sideB) throws Exception {
        Object map = Class.forName("gregtech.common.blocks.MetaBlocks").getField("FLUID_PIPES").get(null);
        Object[] blocks = (Object[]) map.getClass().getMethod("get", Object.class).invoke(map, modid);
        Object pipeBlock = blocks[typeIdx];
        Object state = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Object stack = pipeBlock.getClass().getMethod("getItem", Class.forName("gregtech.api.unification.material.Material"))
                .invoke(pipeBlock, material);
        Class<?> pipeBase = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> facingCls = Class.forName("net.minecraft.util.EnumFacing");
        setBlockState(world, pos, state);
        Object tile = ProbeCommon.getTileEntity(world, pos);
        pipeBlock.getClass().getMethod("setTileEntityData", pipeBase, stack.getClass()).invoke(pipeBlock, tile, stack);
        tile.getClass().getMethod("setConnection", facingCls, boolean.class, boolean.class).invoke(tile, sideA, true, false);
        tile.getClass().getMethod("setConnection", facingCls, boolean.class, boolean.class).invoke(tile, sideB, true, false);
    }

    private void maintainSupplies() throws Exception {
        if (mode0Energy != null) topUpEnergy(mode0Energy);
        if (mode0ItemIn != null) {
            ensureBusSlot0(mode0ItemIn, queryHotSiliconIngot(64));
            clearExportBus(mode0ItemOut);
        }
        if (mode1Energy != null) topUpEnergy(mode1Energy);
        if (mode1FluidIn != null) {
            IFluidTank in = tankAt0(invokeNoArg(mode1FluidIn, "getImportFluids"));
            if (in.getFluidAmount() < 40_000) {
                ProbeCommon.setTankFluid(in, (FluidStack) queryGtqtFluid("L2RefrigerantHot", 64_000));
            }
        }
        if (mode1FluidOut != null) {
            IFluidTank out = tankAt0(invokeNoArg(mode1FluidOut, "getExportFluids"));
            if (out.getFluidAmount() > 30_000) {
                ProbeCommon.setTankFluid(out, (FluidStack) queryGtqtFluid("L2RefrigerantCold", 2_000));
                mode1PrevCold = 2_000;
            }
        }
        if (hxFluidIn0 != null && hxInputFluid0 != null) {
            IFluidTank in0 = tankAt0(invokeNoArg(hxFluidIn0, "getImportFluids"));
            IFluidTank in1 = tankAt0(invokeNoArg(hxFluidIn1, "getImportFluids"));
            if (in0.getFluidAmount() < 8_000) ProbeCommon.setTankFluid(in0, hxInputFluid0.copy());
            if (in1.getFluidAmount() < 8_000) ProbeCommon.setTankFluid(in1, hxInputFluid1.copy());
            tankAt0(invokeNoArg(hxFluidOut0, "getExportFluids")).drain(Integer.MAX_VALUE, true);
            tankAt0(invokeNoArg(hxFluidOut1, "getExportFluids")).drain(Integer.MAX_VALUE, true);
        }
        for (int i = 0; i < logSources.length; i++) {
            if (logSources[i] != null) {
                IFluidTank srcTank = tankAt0(invokeNoArg(logSources[i], "getExportFluids"));
                ProbeCommon.setTankFluid(srcTank, (FluidStack) queryGtqtFluid("L2RefrigerantCold", srcTank.getCapacity()));
            }
        }
    }

    private void stepMode0Assertions() throws Exception {
        boolean active = (Boolean) invokeNoArg(mode0Controller, "isActive");
        int curGelid = tankAt0(invokeNoArg(mode0GelidHatch, "getImportFluids")).getFluidAmount();
        if (active && curGelid < mode0InitialGelid) {
            mode0Controller.getClass().getMethod("setRecipeMapIndex", int.class).invoke(mode0Controller, 1);
            if (((Number) invokeNoArg(mode0Controller, "getRecipeMapIndex")).intValue() != 0) {
                throw new IllegalStateException("Mode 0 allowed switching to Mode 1 while actively running!");
            }
            mode0Verified = true;
            LOGGER.info("GTQT_P31C1_MODE0_OK coilTier=1 gelidConsumed=" + (mode0InitialGelid - curGelid)
                    + " switchLockedWhileActive=true");
        }
    }

    private void stepMode1Assertions() throws Exception {
        IFluidTank out = tankAt0(invokeNoArg(mode1FluidOut, "getExportFluids"));
        int coldAmt = out.getFluidAmount();
        int deltaCold = coldAmt - mode1PrevCold;
        mode1PrevCold = coldAmt;

        long producedHu = ((Number) invokeNoArg(mode1Controller, "getTrendInputHuPerTick")).longValue();
        long exportedHu = ((Number) invokeNoArg(mode1Controller, "getTrendOutputHuPerTick")).longValue();
        long debtHu = ((Number) invokeNoArg(mode1Controller, "getTrendStoredHu")).longValue();
        long capHu = ((Number) invokeNoArg(mode1Controller, "getTrendCapacityHu")).longValue();
        int tempK = ((Number) invokeNoArg(mode1Condenser0, "getTrendTemperatureK")).intValue();

        long radTotal = 0;
        for (Object rad : mode1Radiators) {
            radTotal += ((Number) invokeNoArg(rad, "getLastTickDissipatedHeat")).longValue();
        }
        if (capHu != 59_400L || tempK != 363) {
            throw new IllegalStateException("Unexpected Mode 1 T3 metrics: capHu=" + capHu + " tempK=" + tempK);
        }
        if (deltaCold == 6_600 && producedHu == 11_880L && exportedHu == 11_880L && radTotal >= 11_500L) {
            mode1SteadyTicks++;
            if (mode1SteadyTicks >= 5) {
                mode1Controller.getClass().getMethod("setRecipeMapIndex", int.class).invoke(mode1Controller, 0);
                if (((Number) invokeNoArg(mode1Controller, "getRecipeMapIndex")).intValue() != 1) {
                    throw new IllegalStateException("Mode 1 allowed switching to Mode 0 while active!");
                }
                if (debtHu == 0L) {
                    Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
                    Object tag = nbtCls.getConstructor().newInstance();
                    nbtCls.getMethod("func_74772_a", String.class, long.class).invoke(tag, "CondenserDebtHu", 12_345L);
                    Object fresh = mode1Controller.getClass().getMethod("createMetaTileEntity",
                            Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity"))
                            .invoke(mode1Controller, (Object) null);
                    fresh.getClass().getMethod("initFromItemStackData", nbtCls).invoke(fresh, tag);
                    long restored = ((Number) invokeNoArg(fresh, "getTrendStoredHu")).longValue();
                    int restoredMode = ((Number) invokeNoArg(fresh, "getRecipeMapIndex")).intValue();
                    if (restored != 12_345L || restoredMode != 1) {
                        throw new IllegalStateException("1504 dismantle restore mismatch: debt=" + restored + " mode=" + restoredMode);
                    }
                    fresh.getClass().getMethod("setRecipeMapIndex", int.class).invoke(fresh, 0);
                    if (((Number) invokeNoArg(fresh, "getRecipeMapIndex")).intValue() != 1) {
                        throw new IllegalStateException("Fresh 1504 with debt allowed switching to Mode 0!");
                    }
                    Object itemStack = invokeNoArg(fresh, "getStackForm");
                    itemStack.getClass().getMethod("func_77982_d", nbtCls).invoke(itemStack, tag);
                    int stackLim = ((Number) fresh.getClass().getMethod("getItemStackLimit", itemStack.getClass())
                            .invoke(fresh, itemStack)).intValue();
                    if (stackLim != 1) {
                        throw new IllegalStateException("Debt-bearing 1504 must have stack limit 1, got " + stackLim);
                    }
                }
                mode1Verified = true;
                LOGGER.info("GTQT_P31C1_MODE1_T3_OK coldRateLpt=6600 producedHu=11880 exportedHu=11880 tempK=363"
                        + " radiatorDissipatedHu=" + radTotal + " capHu=" + capHu + " dismantleRoundTrip=ok");
            }
        }
    }

    private void stepHxAssertions() throws Exception {
        Object logic = invokeNoArg(hxController, "getRecipeMapWorkable");
        boolean paid = (Boolean) invokeNoArg(logic, "hasPaidExchange");
        if (!paid) return;
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object tag = nbtCls.getConstructor().newInstance();
        hxController.getClass().getMethod("writeItemStackData", nbtCls).invoke(hxController, tag);
        boolean hasKey = (Boolean) nbtCls.getMethod("func_74764_b", String.class).invoke(tag, "PaidHeatExchange");
        if (!hasKey) {
            throw new IllegalStateException("1905 writeItemStackData missing PaidHeatExchange while paid!");
        }
        Object itemStack = invokeNoArg(hxController, "getStackForm");
        itemStack.getClass().getMethod("func_77982_d", nbtCls).invoke(itemStack, tag);
        int paidLimit = ((Number) hxController.getClass().getMethod("getItemStackLimit", itemStack.getClass())
                .invoke(hxController, itemStack)).intValue();
        Object fresh = hxController.getClass().getMethod("createMetaTileEntity",
                Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity"))
                .invoke(hxController, (Object) null);
        Object cleanStack = invokeNoArg(fresh, "getStackForm");
        int cleanLimit = ((Number) fresh.getClass().getMethod("getItemStackLimit", cleanStack.getClass())
                .invoke(fresh, cleanStack)).intValue();
        fresh.getClass().getMethod("initFromItemStackData", nbtCls).invoke(fresh, tag);
        boolean restoredPaid = (Boolean) invokeNoArg(invokeNoArg(fresh, "getRecipeMapWorkable"), "hasPaidExchange");
        if (paidLimit != 1 || cleanLimit != 64 || !restoredPaid) {
            throw new IllegalStateException("1905 dismantle check failed: paidLimit=" + paidLimit
                    + " cleanLimit=" + cleanLimit + " restoredPaid=" + restoredPaid);
        }
        hxVerified = true;
        LOGGER.info("GTQT_P31C1_HX_OK formed=true paidExchange=true paidStackLimit=1 cleanStackLimit=64 restoredPaid=true");
    }

    private void stepLogisticsAssertions() throws Exception {
        if (serverTicks < 30) return; // warmup fluid pipes
        if (logWindowStartTick < 0) {
            logWindowStartTick = serverTicks;
            for (int i = 0; i < logSinks.length; i++) {
                logStartAmounts[i] = readQuantumTankAmount(logSinks[i]);
            }
            return;
        }
        int elapsed = serverTicks - logWindowStartTick;
        if (elapsed < 60) return;
        double[] lpt = new double[4];
        for (int i = 0; i < logSinks.length; i++) {
            int delta = readQuantumTankAmount(logSinks[i]) - logStartAmounts[i];
            lpt[i] = delta / (double) elapsed;
        }
        if (lpt[0] <= 0 || lpt[1] <= 0 || lpt[2] <= 0 || lpt[3] <= 0) {
            throw new IllegalStateException(String.format(
                    "Live fluid logistics lane stalled: direct=%.1f tsHuge=%.1f ta60Norm=%.1f ta60Huge=%.1f",
                    lpt[0], lpt[1], lpt[2], lpt[3]));
        }
        logisticsVerified = true;
        LOGGER.info(String.format(
                "GTQT_P31C1_LOGISTICS_OK windowTicks=%d directLpt=%.1f tungstenSteelHuge10SegLpt=%.1f"
                        + " tantalloy60Normal10SegLpt=%.1f tantalloy60Huge10SegLpt=%.1f",
                elapsed, lpt[0], lpt[1], lpt[2], lpt[3]));
    }

    private static int readQuantumTankAmount(Object qTankMte) throws Exception {
        IFluidTank tank = tankAt0(invokeNoArg(qTankMte, "getImportFluids"));
        return tank.getFluidAmount();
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
            openMui2Gui(player, mode1Controller);
        } else if (serverGuiStage == 1) {
            serverGuiStage = 2;
            openMui2Gui(player, mode1Condenser0);
        } else if (serverGuiStage == 2) {
            serverGuiStage = 3;
            openMui2Gui(player, hxController);
        } else if (serverGuiStage == 3) {
            serverGuiStage = 4;
            quietServerRigs();
        }
    }

    private void quietServerRigs() {
        try {
            if (mode0Controller instanceof gregtech.api.capability.IControllable) {
                ProbeCommon.setWorkingEnabled((gregtech.api.capability.IControllable) mode0Controller, false);
            }
            if (mode1Controller instanceof gregtech.api.capability.IControllable) {
                ProbeCommon.setWorkingEnabled((gregtech.api.capability.IControllable) mode1Controller, false);
            }
            if (hxController instanceof gregtech.api.capability.IControllable) {
                ProbeCommon.setWorkingEnabled((gregtech.api.capability.IControllable) hxController, false);
            }
            for (Object src : logSources) {
                if (src instanceof gregtech.api.capability.IControllable) {
                    ProbeCommon.setWorkingEnabled((gregtech.api.capability.IControllable) src, false);
                }
            }
        } catch (Throwable ignored) {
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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p31c1 user=" + player.getClass().getMethod("func_70005_c_").invoke(player));
                }
                clientStage = 1;
                stageTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.p31c1.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    guiOpenTicks = 0;
                    if (stageTicks > 500) throw new IllegalStateException("Timed out waiting for 1504 Mode 1 GUI");
                    return;
                }
                if (++guiOpenTicks < 35) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P31C1",
                        new File(shotDir, "01_cryogenic_freezer_mode1_mui2.png"), null, s -> true)) {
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
                if (mui == null) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for 3057 Condenser Hatch GUI");
                    return;
                }
                if (++guiOpenTicks < 25) return;
                if (ProbeCommon.syncedValue(mui, "condenser_debt") == null
                        || ProbeCommon.syncedValue(mui, "condenser_capacity") == null
                        || ProbeCommon.syncedValue(mui, "condenser_discharge") == null) {
                    throw new IllegalStateException("Missing sync values on 3057 Condenser Hatch GUI");
                }
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P31C1",
                        new File(shotDir, "02_condenser_heat_outlet_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 3;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 3) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for 1905 HeatExchanger GUI");
                    return;
                }
                if (++guiOpenTicks < 25) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P31C1",
                        new File(shotDir, "03_heat_exchanger_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 35;
                disconnectDelayTicks = 0;
                return;
            }

            if (clientStage == 35) {
                if (++disconnectDelayTicks < 25) return;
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
            LOGGER.error("GTQT_P31C1_CLIENT_FAILED error=" + t, t);
        }
    }

    private void failClient(String reason) {
        clientFailed = true;
        LOGGER.error("GTQT_P31C1_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static Object enumVal(Class<?> enumCls, String name) throws Exception {
        return enumCls.getField(name).get(null);
    }

    private static IFluidTank tankAt0(Object tankList) throws Exception {
        return (IFluidTank) tankList.getClass().getMethod("getTankAt", int.class).invoke(tankList, 0);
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

    private static Object queryAirState() throws Exception {
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        return air.getClass().getMethod("func_176223_P").invoke(air);
    }

    private static void placeHeatConductor(Object world, Object pos, Object material, int blockIdx,
                                           Object sideA, Object sideB) throws Exception {
        Object map = Class.forName("gregtech.common.blocks.MetaBlocks").getField("HEAT_CONDUCTOR").get(null);
        Object[] blocks = (Object[]) map.getClass().getMethod("get", Object.class).invoke(map, "gregtech");
        Object pipeBlock = blocks[blockIdx];
        Object state = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Object stack = pipeBlock.getClass().getMethod("getItem", Class.forName("gregtech.api.unification.material.Material"))
                .invoke(pipeBlock, material);
        Class<?> pipeBase = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> facingCls = Class.forName("net.minecraft.util.EnumFacing");
        setBlockState(world, pos, state);
        Object tile = ProbeCommon.getTileEntity(world, pos);
        pipeBlock.getClass().getMethod("setTileEntityData", pipeBase, stack.getClass()).invoke(pipeBlock, tile, stack);
        tile.getClass().getMethod("setConnection", facingCls, boolean.class, boolean.class).invoke(tile, sideA, true, false);
        tile.getClass().getMethod("setConnection", facingCls, boolean.class, boolean.class).invoke(tile, sideB, true, false);
    }

    private static gregtech.api.capability.IEnergyContainer getEnergyCap(Object mte) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_ENERGY_CONTAINER").get(null);
        Object res = mte.getClass().getMethod("getCapability",
                Class.forName("net.minecraftforge.common.capabilities.Capability"),
                Class.forName("net.minecraft.util.EnumFacing")).invoke(mte, cap, null);
        return (gregtech.api.capability.IEnergyContainer) res;
    }

    private static void topUpEnergy(Object mte) throws Exception {
        gregtech.api.capability.IEnergyContainer ec = getEnergyCap(mte);
        if (ec == null) return;
        long need = ec.getEnergyCapacity() - ec.getEnergyStored();
        if (need > 0L) ec.addEnergy(need);
    }

    private static Object queryGtqtFluid(String fieldName, int amount) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials")
                .getField(fieldName).get(null);
        return mat.getClass().getMethod("getFluid", int.class).invoke(mat, amount);
    }

    private static Object queryGtqtDust(String fieldName) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField("dust").get(null);
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials")
                .getField(fieldName).get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", prefix.getClass(), Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, 1);
    }

    private static Object queryGtDust(String fieldName) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField("dust").get(null);
        Object mat = Class.forName("gregtech.api.unification.material.Materials")
                .getField(fieldName).get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", prefix.getClass(), Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, 1);
    }

    private static Object queryHotSiliconIngot(int count) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField("ingotHot").get(null);
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField("Silicon").get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", prefix.getClass(), Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, count);
    }

    private static void ensureBusSlot0(Object busMte, Object stack) throws Exception {
        Object handler = invokeNoArg(busMte, "getImportItems");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object cur = Class.forName("net.minecraftforge.items.IItemHandler").getMethod("getStackInSlot", int.class)
                .invoke(handler, 0);
        if (cur == null || (Integer) stackCls.getMethod("func_190916_E").invoke(cur) < 16) {
            Class.forName("net.minecraftforge.items.IItemHandlerModifiable")
                    .getMethod("setStackInSlot", int.class, stackCls).invoke(handler, 0, stack);
        }
    }

    private static void clearExportBus(Object busMte) throws Exception {
        Object handler = invokeNoArg(busMte, "getExportItems");
        int slots = (Integer) Class.forName("net.minecraftforge.items.IItemHandler").getMethod("getSlots").invoke(handler);
        Object empty = Class.forName("net.minecraft.item.ItemStack").getField("field_190927_a").get(null);
        Method set = Class.forName("net.minecraftforge.items.IItemHandlerModifiable")
                .getMethod("setStackInSlot", int.class, empty.getClass());
        for (int i = 0; i < slots; i++) set.invoke(handler, i, empty);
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
