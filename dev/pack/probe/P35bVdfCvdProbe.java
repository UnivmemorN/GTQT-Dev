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

@Mod(modid = "gtqt_p35b_probe", name = "GTQT P3.5-B Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P35bVdfCvdProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p35b_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p35b.probe");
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

    private Object srVdf;
    private Object srItemIn;
    private Object srItemOut;
    private Object srFluidIn;
    private Object srFluidOut;
    private boolean srVerified;

    private Object tiVdf;
    private Object tiItemIn;
    private Object tiItemOut;
    private Object tiFluidOut;
    private Object tiPump;
    private Object tiHatch;
    private int tiStage;
    private boolean tiSawIsolated;
    private boolean tiVerified;

    private Object zrVdf;
    private Object zrItemIn;
    private Object zrItemOut;
    private Object zrFluidIn;
    private Object zrPump;
    private Object zrHatch;
    private boolean zrSawCooling;
    private boolean zrVerified;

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
        LOGGER.info("GTQT_P35B_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_P35B_PREFLIGHT_OK cvdRecipes=3 krollFinish=ok tii4NoDecomp=true vdfRecipes=ok");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P35B_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class.forName("meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityVacuumDryingFurnace");
        Class.forName("meowmel.gtqtcore.api.pressure.ChamberSafety");
        Class.forName("meowmel.gtqtcore.api.pressure.WallPressureEnvelope");
        Class.forName("meowmel.gtqtcore.common.nbt.IsolatedChamberCodec");

        Object tiIodide = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials")
                .getField("TitaniumIodide").get(null);
        Object disableDecomp = Class.forName("gregtech.api.unification.material.info.MaterialFlags")
                .getField("DISABLE_DECOMPOSITION").get(null);
        boolean hasDisable = (Boolean) tiIodide.getClass()
                .getMethod("hasFlag", Class.forName("gregtech.api.unification.material.info.MaterialFlag"))
                .invoke(tiIodide, disableDecomp);
        if (!hasDisable) throw new IllegalStateException("TitaniumIodide missing DISABLE_DECOMPOSITION");

        Object tiIodideDust = queryCoreItem("dust", "TitaniumIodide", 1);
        Class<?> gtMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        assertNoRecipeInput(gtMaps.getField("CENTRIFUGE_RECIPES").get(null), tiIodideDust, "centrifuge_tii4");
        assertNoRecipeInput(gtMaps.getField("ELECTROLYZER_RECIPES").get(null), tiIodideDust, "electrolyzer_tii4");

        Object blastMap = gtMaps.getField("BLAST_RECIPES").get(null);
        Object tempProp = Class.forName("gregtech.api.recipes.properties.impl.TemperatureProperty")
                .getMethod("getInstance").invoke(null);
        Object pressProp = Class.forName("meowmel.gtqtcore.api.recipes.properties.PressureProperty")
                .getMethod("getInstance").invoke(null);
        Object spongeDust = queryCoreItem("dust", "TitaniumSponge", 1);
        Object hotTi = queryGtItem("ingotHot", "Titanium", 1);
        Object krollRecipe = ProbeCommon.findLiveRecipe(blastMap, r -> hasItemInput(r, spongeDust) && hasItemOutput(r, hotTi));
        int krollTemp = ((Number) getRecipeProperty(krollRecipe, tempProp, 0)).intValue();
        int krollEut = ((Number) invokeNoArg(krollRecipe, "getEUt")).intValue();
        int krollDur = ((Number) invokeNoArg(krollRecipe, "getDuration")).intValue();
        if (krollTemp != 1941 || krollEut != 480 || krollDur != 1500) {
            throw new IllegalStateException("Unexpected Kroll finish stats: T=" + krollTemp + " eu=" + krollEut + " dur=" + krollDur);
        }

        Object cvdMap = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps").getField("CVD_UNIT_RECIPES").get(null);
        Collection<?> cvdList = (Collection<?>) invokeNoArg(cvdMap, "getRecipeList");
        if (cvdList.size() != 3) {
            throw new IllegalStateException("Expected 3 CVD_UNIT_RECIPES, found " + cvdList.size());
        }
        Object tiIngot = queryGtItem("ingot", "Titanium", 1);
        Object tiCvd = ProbeCommon.findLiveRecipe(cvdMap, r -> hasItemInput(r, tiIodideDust) && hasItemOutput(r, tiIngot));
        int tiTemp = ((Number) getRecipeProperty(tiCvd, tempProp, 0)).intValue();
        double tiPress = ((Number) getRecipeProperty(tiCvd, pressProp, 101325.0)).doubleValue();
        if (tiTemp != 1400 || Math.abs(tiPress - 17.0) > 1e-6) {
            throw new IllegalStateException("Unexpected Ti CVD stats: T=" + tiTemp + " P=" + tiPress);
        }

        Object zrGem = queryCoreItem("gem", "CubicZirconia", 1);
        Object zrCvd = ProbeCommon.findLiveRecipe(cvdMap, r -> hasItemOutput(r, zrGem));
        int zrTemp = ((Number) getRecipeProperty(zrCvd, tempProp, 0)).intValue();
        double zrPress = ((Number) getRecipeProperty(zrCvd, pressProp, 101325.0)).doubleValue();
        if (zrTemp != 1132 || Math.abs(zrPress - 180.0) > 1e-6) {
            throw new IllegalStateException("Unexpected Zr CVD stats: T=" + zrTemp + " P=" + zrPress);
        }

        Object celestite = queryCoreItem("dust", "Celestite", 1);
        Object srCvd = ProbeCommon.findLiveRecipe(cvdMap, r -> hasItemOutput(r, celestite));
        double srPress = ((Number) getRecipeProperty(srCvd, pressProp, 101325.0)).doubleValue();
        if (Math.abs(srPress - 101325.0) > 1e-6) {
            throw new IllegalStateException("Expected Sr CVD ambient pressure, got " + srPress);
        }

        Class<?> blocks = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks");
        Object machineCasing = blocks.getField("MACHINE_CASING").get(null);
        Class<?> mcType = Class.forName("meowmel.gtqtcore.common.blocks.BlockMachineCasing$MachineCasingType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Object vacCasingItem = machineCasing.getClass().getMethod("getItemVariant", strSer, int.class)
                .invoke(machineCasing, enumVal(mcType, "VACUUM_CASING"), 2);
        Object assembler = gtMaps.getField("ASSEMBLER_RECIPES").get(null);
        ProbeCommon.findLiveRecipe(assembler, r -> hasItemOutput(r, vacCasingItem));

        Object vdfMte = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities")
                .getField("VACUUM_DRYING_FURNACE").get(null);
        Object vdfStack = invokeNoArg(vdfMte, "getStackForm");
        Object forgeRecipes = Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries")
                .getField("RECIPES").get(null);
        Collection<?> crafting = (Collection<?>) invokeNoArg(forgeRecipes, "getValuesCollection");
        boolean foundVdfCraft = false;
        for (Object recipe : crafting) {
            Object out = invokeNoArg(recipe, "func_77571_b");
            if (sameItemMeta(out, vdfStack)) {
                foundVdfCraft = true;
                break;
            }
        }
        if (!foundVdfCraft) throw new IllegalStateException("Missing crafting recipe for VACUUM_DRYING_FURNACE");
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
            if (!srVerified) stepSrAssertions();
            if (!tiVerified) stepTiAssertions();
            if (!zrVerified) stepZrAssertions();

            boolean allDone = srVerified && tiVerified && zrVerified;
            if (serverTicks > 900 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.5-B server rigs: sr=" + srVerified
                        + " ti=" + tiVerified + " tiStage=" + tiStage
                        + " zr=" + zrVerified + " zrSawCooling=" + zrSawCooling);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                prepareGuiShowcase();
                LOGGER.info("GTQT_P35B_SERVER_RIG_OK tick=" + serverTicks);
            }
            if (serverSummaryPrinted) {
                maintainGuiShowcase();
                driveServerGuiStages(player);
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P35B_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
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
        Object vdfCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityVacuumDryingFurnace")
                .getMethod("getCasingState").invoke(null);
        Object wireCoilBlock = Class.forName("gregtech.common.blocks.MetaBlocks").getField("WIRE_COIL").get(null);
        Class<?> wcType = Class.forName("gregtech.common.blocks.BlockWireCoil$CoilType");
        Class<?> strSer = Class.forName("net.minecraft.util.IStringSerializable");
        Method coilState = wireCoilBlock.getClass().getMethod("getState", strSer);
        Object coilCuNi = coilState.invoke(wireCoilBlock, enumVal(wcType, "CUPRONICKEL"));
        Object coilKanthal = coilState.invoke(wireCoilBlock, enumVal(wcType, "KANTHAL"));
        Object coilNichrome = coilState.invoke(wireCoilBlock, enumVal(wcType, "NICHROME"));

        Object autoMaint = gtMtes.getField("AUTO_MAINTENANCE_HATCH").get(null);
        Object[] energyHatches = (Object[]) gtMtes.getField("ENERGY_INPUT_HATCH").get(null);
        Object[] itemInBuses = (Object[]) gtMtes.getField("ITEM_IMPORT_BUS").get(null);
        Object[] itemOutBuses = (Object[]) gtMtes.getField("ITEM_EXPORT_BUS").get(null);
        Object[] fluidInHatches = (Object[]) gtMtes.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidOutHatches = (Object[]) gtMtes.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] mufflers = (Object[]) gtMtes.getField("MUFFLER_HATCH").get(null);
        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object[] pressureHatches = (Object[]) coreMtes.getField("PRESSURE_HATCH").get(null);
        Object[] pressurePumps = (Object[]) coreMtes.getField("PRESSURE_PUMP").get(null);
        Object vdfSample = coreMtes.getField("VACUUM_DRYING_FURNACE").get(null);

        int rx1 = px - 18, rz1 = pz - 12;
        clearAirVolume(world, rx1 - 3, baseY, rz1 - 2, rx1 + 3, baseY + 7, rz1 + 5);
        buildVdfShell(world, rx1, baseY, rz1, vdfCasing, coilCuNi);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY + 4, rz1 + 1), mufflers[1], up);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 1, baseY, rz1), autoMaint, north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 + 1, baseY, rz1), energyHatches[6], north);
        srItemIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 1, baseY, rz1 + 1), itemInBuses[3], west);
        srItemOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 + 1, baseY, rz1 + 1), itemOutBuses[3], east);
        srFluidIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 - 1, baseY, rz1 + 2), fluidInHatches[6], south);
        srFluidOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1 + 1, baseY, rz1 + 2), fluidOutHatches[6], south);
        srVdf = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY, rz1), vdfSample, north);
        invokeNoArg(srVdf, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(srVdf, "isStructureFormed")) {
            throw new IllegalStateException("Rig 1 legacy VDF failed to form without pressure hatch");
        }
        Object srLogic = invokeNoArg(srVdf, "getRecipeMapWorkable");
        Method getParallel = Class.forName("gregtech.api.capability.impl.AbstractRecipeLogic").getMethod("getParallelLimit");
        if (((Number) getParallel.invoke(srLogic)).intValue() != 4) {
            throw new IllegalStateException("Expected Mode 0 VDF parallel limit 4");
        }
        srVdf.getClass().getMethod("setRecipeMapIndex", int.class).invoke(srVdf, 2);
        if (!(Boolean) invokeNoArg(srVdf, "isCvdMode")
                || ((Number) getParallel.invoke(srLogic)).intValue() != 1) {
            throw new IllegalStateException("Rig 1 failed to enter Mode 2 with parallel limit 1");
        }
        topUpControllerEnergy(srVdf);
        setBusSlot(srItemIn, 0, queryCoreItem("dust", "StrontiumDichloride", 3));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(srFluidIn, "getImportFluids")),
                queryGtFluid("SulfuricAcid", 1_000));

        int rx2 = px - 4, rz2 = pz - 12;
        clearAirVolume(world, rx2 - 4, baseY, rz2 - 2, rx2 + 3, baseY + 7, rz2 + 5);
        buildVdfShell(world, rx2, baseY, rz2, vdfCasing, coilKanthal);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY + 4, rz2 + 1), mufflers[1], up);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2), autoMaint, north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2), energyHatches[3], north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY, rz2 + 2), energyHatches[3], south);
        tiHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2 + 1), pressureHatches[2], west);
        tiPump = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 2, baseY, rz2 + 1), pressurePumps[2], north);
        tiPump.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(tiPump, east);
        tiItemIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2 + 1), itemInBuses[3], east);
        tiItemOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2 + 2), itemOutBuses[3], south);
        tiFluidOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2 + 2), fluidOutHatches[6], south);
        tiVdf = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY, rz2), vdfSample, north);
        invokeNoArg(tiVdf, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(tiVdf, "isStructureFormed")
                || ((Number) invokeNoArg(tiVdf, "getCurrentTemperature")).intValue() != 2900) {
            throw new IllegalStateException("Rig 2 Ti VDF failed to form at 2900 K: formed="
                    + invokeNoArg(tiVdf, "isStructureFormed") + " T=" + invokeNoArg(tiVdf, "getCurrentTemperature"));
        }
        tiVdf.getClass().getMethod("setRecipeMapIndex", int.class).invoke(tiVdf, 2);
        setPressureParticles(invokeNoArg(tiHatch, "getPressureContainer"), 10.0);
        setPressureParticles(invokeNoArg(tiPump, "getPressureContainer"), 10.0);
        topUpControllerEnergy(tiVdf);
        topUpSingleblockEnergy(tiPump);
        setBusSlot(tiItemIn, 0, queryCoreItem("dust", "TitaniumIodide", 5));

        int rx3 = px + 10, rz3 = pz - 12;
        clearAirVolume(world, rx3 - 4, baseY, rz3 - 6, rx3 + 5, baseY + 18, rz3 + 8);
        buildVdfShell(world, rx3, baseY, rz3, vdfCasing, coilNichrome);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY + 4, rz3 + 1), mufflers[1], up);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 - 1, baseY, rz3), autoMaint, north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 + 1, baseY, rz3), energyHatches[5], north);
        zrHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 - 1, baseY, rz3 + 1), pressureHatches[2], west);
        zrPump = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 - 2, baseY, rz3 + 1), pressurePumps[2], north);
        zrPump.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(zrPump, east);
        zrItemIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 - 1, baseY, rz3 + 2), itemInBuses[3], south);
        zrItemOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY, rz3 + 2), itemOutBuses[3], south);
        zrFluidIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 + 1, baseY, rz3 + 2), fluidInHatches[6], south);
        buildRadiatorZ(world, rx3 + 2, baseY, rz3, west, heatInHatches[4], coreMtes);
        zrVdf = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY, rz3), vdfSample, north);
        invokeNoArg(zrVdf, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(zrVdf, "isStructureFormed")
                || ((Number) invokeNoArg(zrVdf, "getCurrentTemperature")).intValue() != 3900) {
            throw new IllegalStateException("Rig 3 Zr VDF failed to form at 3900 K: formed="
                    + invokeNoArg(zrVdf, "isStructureFormed") + " T=" + invokeNoArg(zrVdf, "getCurrentTemperature"));
        }
        zrVdf.getClass().getMethod("setRecipeMapIndex", int.class).invoke(zrVdf, 2);
        setPressureParticles(invokeNoArg(zrHatch, "getPressureContainer"), 100.0);
        setPressureParticles(invokeNoArg(zrPump, "getPressureContainer"), 100.0);
        topUpControllerEnergy(zrVdf);
        topUpSingleblockEnergy(zrPump);
        setBusSlot(zrItemIn, 0, queryGtItem("dust", "Yttrium", 1));
        setBusSlot(zrItemIn, 1, queryGtItem("dust", "Zirconium", 1));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(zrFluidIn, "getImportFluids")),
                queryGtFluid("Oxygen", 2_000));
    }

    private void stepSrAssertions() throws Exception {
        topUpControllerEnergy(srVdf);
        Object outStack = getBusSlot0(srItemOut);
        if (!ProbeCommon.isEmptyStack(outStack)) {
            Object expected = queryCoreItem("dust", "Celestite", 6);
            int count = ((Number) invokeNoArg(outStack, "func_190916_E")).intValue();
            int hcl = amountInExportHatch(srFluidOut, queryGtFluid("HydrochloricAcid", 1));
            if (!sameItemMeta(outStack, expected) || count != 6 || hcl != 2_000) {
                throw new IllegalStateException("Sr CVD output mismatch: count=" + count + " hcl=" + hcl);
            }
            srVerified = true;
            LOGGER.info("GTQT_P35B_VDF_LEGACY_AND_SR_OK legacyParallel=4 cvdParallel=1 celestite=6 hcl=2000");
        }
    }

    private void stepTiAssertions() throws Exception {
        topUpControllerEnergy(tiVdf);
        topUpSingleblockEnergy(tiPump);
        boolean isolated = (Boolean) invokeNoArg(tiVdf, "isChamberIsolated");
        boolean recovering = (Boolean) invokeNoArg(tiVdf, "isChamberRecovering");
        double wallK = ((Number) invokeNoArg(tiVdf, "getChamberWallTempK")).doubleValue();
        double pPa = ((Number) invokeNoArg(tiVdf, "getChamberPressurePa")).doubleValue();
        if (wallK > 353.0) {
            throw new IllegalStateException("Kanthal Ti VDF exceeded 353 K wall limit: " + wallK);
        }
        if (isolated && pPa <= 17.85) tiSawIsolated = true;
        if (tiStage == 0) {
            Object outStack = getBusSlot0(tiItemOut);
            if (!ProbeCommon.isEmptyStack(outStack)) {
                if (!tiSawIsolated) throw new IllegalStateException("Ti CVD completed without vacuum seal");
                Object expected = queryGtItem("ingot", "Titanium", 1);
                int count = ((Number) invokeNoArg(outStack, "func_190916_E")).intValue();
                int iodine = amountInExportHatch(tiFluidOut, queryGtFluid("Iodine", 1));
                if (!sameItemMeta(outStack, expected) || count != 1 || iodine != 576) {
                    throw new IllegalStateException("Ti CVD output mismatch: count=" + count + " iodine=" + iodine);
                }
                tiStage = 1;
            }
        } else if (tiStage == 1) {
            if (!recovering && Math.abs(pPa - 101325.0) < 1.0) {
                tiVdf.getClass().getMethod("setRecipeMapIndex", int.class).invoke(tiVdf, 0);
                if ((Boolean) invokeNoArg(tiVdf, "isCvdMode")) {
                    throw new IllegalStateException("Ti VDF mode lock did not release after atmospheric recovery");
                }
                tiVdf.getClass().getMethod("setRecipeMapIndex", int.class).invoke(tiVdf, 2);
                tiVerified = true;
                LOGGER.info("GTQT_P35B_VDF_TI_CVD_OK ingot=titanium iodine=576 maxWallK=" + String.format("%.2f", wallK)
                        + " recoveredPa=" + String.format("%.1f", pPa));
            }
        }
    }

    private void stepZrAssertions() throws Exception {
        topUpControllerEnergy(zrVdf);
        topUpSingleblockEnergy(zrPump);
        double cooling = ((Number) invokeNoArg(zrVdf, "getLastAcceptedCoolingHu")).doubleValue();
        double wallK = ((Number) invokeNoArg(zrVdf, "getChamberWallTempK")).doubleValue();
        String state = ((Enum<?>) invokeNoArg(zrVdf, "getChamberSafetyState")).name();
        if (cooling > 0.0) zrSawCooling = true;
        if (wallK > 353.0 || "LIMIT".equals(state)) {
            throw new IllegalStateException("Cooled Nichrome Zr VDF derated: wallK=" + wallK + " state=" + state);
        }
        Object outStack = getBusSlot0(zrItemOut);
        if (!ProbeCommon.isEmptyStack(outStack)) {
            if (!zrSawCooling) throw new IllegalStateException("Cooled Nichrome Zr VDF recorded 0 cooling HU");
            Object expected = queryCoreItem("gem", "CubicZirconia", 1);
            if (!sameItemMeta(outStack, expected)) {
                throw new IllegalStateException("Unexpected Zr CVD output: " + outStack);
            }
            zrVerified = true;
            LOGGER.info("GTQT_P35B_VDF_ZR_COOLED_OK gem=cubic_zirconia wallK=" + String.format("%.2f", wallK)
                    + " coolingHu=" + String.format("%.2f", cooling));
        }
    }

    private void prepareGuiShowcase() throws Exception {
        clearBusSlot0(tiItemOut);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(tiFluidOut, "getExportFluids")), null);
        setBusSlot(tiItemIn, 0, queryCoreItem("dust", "TitaniumIodide", 15));
        topUpControllerEnergy(tiVdf);
        topUpSingleblockEnergy(tiPump);

        clearBusSlot0(zrItemOut);
        setBusSlot(zrItemIn, 0, queryGtItem("dust", "Yttrium", 1));
        setBusSlot(zrItemIn, 1, queryGtItem("dust", "Zirconium", 3));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(zrFluidIn, "getImportFluids")),
                queryGtFluid("Oxygen", 6_000));
        topUpControllerEnergy(zrVdf);
        topUpSingleblockEnergy(zrPump);
    }

    private void maintainGuiShowcase() throws Exception {
        topUpControllerEnergy(tiVdf);
        topUpSingleblockEnergy(tiPump);
        topUpControllerEnergy(zrVdf);
        topUpSingleblockEnergy(zrPump);
    }

    private void driveServerGuiStages(Object player) throws Exception {
        Object open = player.getClass().getField("field_71070_bA").get(player);
        Object inv = player.getClass().getField("field_71069_bz").get(player);
        if (serverGuiStage == 0) {
            boolean tiReady = (Boolean) invokeNoArg(tiVdf, "isChamberIsolated");
            if (!tiReady && ++serverGuiWaitTicks < 90) return;
            openMui2Gui(player, tiVdf);
            serverGuiStage = 1;
            serverGuiWaitTicks = 0;
        } else if (serverGuiStage == 1) {
            if (open == inv) {
                serverGuiStage = 2;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 2) {
            boolean zrReady = (Boolean) invokeNoArg(zrVdf, "isChamberIsolated");
            if (!zrReady && ++serverGuiWaitTicks < 90) return;
            openMui2Gui(player, zrVdf);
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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p35b user="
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
            File shotDir = new File(System.getProperty("gtqt.p35b.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityVacuumDryingFurnace");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 1200) throw new IllegalStateException("Timed out waiting for VDF Shot 01 GUI");
                    return;
                }
                guiOpenTicks++;
                if (guiOpenTicks == 10 || guiOpenTicks == 15) scrollDisplayToBottom(mui);
                if (guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P35B",
                        new File(shotDir, "01_vdf_mode2_ti_cvd_mui2.png"), pos, s -> true)) {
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
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityVacuumDryingFurnace");
                if (pos == null || pos.equals(shot1Pos)) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 300) throw new IllegalStateException("Timed out waiting for VDF Shot 02 GUI");
                    return;
                }
                guiOpenTicks++;
                if (guiOpenTicks == 10 || guiOpenTicks == 15) scrollDisplayToBottom(mui);
                if (guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P35B",
                        new File(shotDir, "02_vdf_mode2_zr_cooled_mui2.png"), pos, s -> true)) {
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
                if (!captureAnyGuiScreenshot("GTQT_P35B",
                        new File(shotDir, "03_guideqt_p35b_pressure.png"), guideScreenCls)) {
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
            LOGGER.error("GTQT_P35B_CLIENT_FAILED error=" + t, t);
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
        LOGGER.info("GTQT_P35B_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length + " warnings=0");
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
        LOGGER.error("GTQT_P35B_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void buildVdfShell(Object world, int cx, int cy, int cz, Object casing, Object coil) throws Exception {
        for (int dy = 0; dy <= 4; dy++) {
            for (int dz = 0; dz <= 2; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    Object pos = ProbeCommon.newBlockPos(cx + dx, cy + dy, cz + dz);
                    if (dy == 0 || dy == 4) {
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

    private static Object buildRadiatorZ(Object world, int rx, int baseY, int rz, Object facing,
                                         Object heatInHatch, Class<?> coreMtes) throws Exception {
        Object steelCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator")
                .getMethod("getCasingState").invoke(null);
        Object serpentine = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("SERPENTINE").get(null);
        Class<?> serpTypeCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSerpentine$SerpentineType");
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        Object tungstenSerp = serpentine.getClass().getMethod("getState", strSerCls)
                .invoke(serpentine, enumVal(serpTypeCls, "TUNGSTENSTEEL"));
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
        invokeNoArg(rad, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(rad, "isStructureFormed")) {
            throw new IllegalStateException("HeatRadiator for Rig 3 VDF failed to form");
        }
        return rad;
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

    private static void assertNoRecipeInput(Object recipeMap, Object stack, String label) throws Exception {
        Collection<?> recipes = (Collection<?>) invokeNoArg(recipeMap, "getRecipeList");
        for (Object r : recipes) {
            if (hasItemInput(r, stack)) {
                throw new IllegalStateException("Unexpected bypass recipe in " + label + ": " + r);
            }
        }
    }

    private static boolean hasItemInput(Object recipe, Object target) throws Exception {
        List<?> inputs = (List<?>) invokeNoArg(recipe, "getInputs");
        for (Object in : inputs) {
            Object[] stacks = (Object[]) invokeNoArg(in, "getInputStacks");
            if (stacks == null) continue;
            for (Object s : stacks) {
                if (sameItemMeta(s, target)) return true;
            }
        }
        return false;
    }

    private static boolean hasItemOutput(Object recipe, Object target) throws Exception {
        List<?> outs = (List<?>) invokeNoArg(recipe, "getOutputs");
        for (Object out : outs) {
            if (sameItemMeta(out, target)) return true;
        }
        return false;
    }

    private static Object getRecipeProperty(Object recipe, Object property, Object defaultVal) throws Exception {
        return recipe.getClass().getMethod("getProperty",
                Class.forName("gregtech.api.recipes.properties.RecipeProperty"), Object.class)
                .invoke(recipe, property, defaultVal);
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

    private static Object queryGtItem(String prefixName, String matName, int count) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField(prefixName).get(null);
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", Class.forName("gregtech.api.unification.ore.OrePrefix"),
                        Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, count);
    }

    private static Object queryCoreItem(String prefixName, String matName, int count) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField(prefixName).get(null);
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials").getField(matName).get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", Class.forName("gregtech.api.unification.ore.OrePrefix"),
                        Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, count);
    }

    private static void setBusSlot(Object bus, int slot, Object stack) throws Exception {
        Object inv = invokeNoArg(bus, "getImportItems");
        inv.getClass().getMethod("setStackInSlot", int.class, Class.forName("net.minecraft.item.ItemStack"))
                .invoke(inv, slot, stack);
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
        Object key = abilityCls.getField("INPUT_ENERGY").get(null);
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls).invoke(controller, key);
        for (Object h : hatches) {
            IEnergyContainer energy = (IEnergyContainer) h;
            long missing = energy.getEnergyCapacity() - energy.getEnergyStored();
            if (missing > 0) energy.changeEnergy(missing);
        }
    }

    private static void topUpSingleblockEnergy(Object mte) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_ENERGY_CONTAINER").get(null);
        IEnergyContainer energy = (IEnergyContainer) mte.getClass()
                .getMethod("getCapability", Class.forName("net.minecraftforge.common.capabilities.Capability"),
                        Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(mte, cap, null);
        if (energy == null) throw new IllegalStateException("Missing energy capability on " + mte);
        long missing = energy.getEnergyCapacity() - energy.getEnergyStored();
        if (missing > 0) energy.changeEnergy(missing);
    }

    private static Object queryAirState() throws Exception {
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        return air.getClass().getMethod("func_176223_P").invoke(air);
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
