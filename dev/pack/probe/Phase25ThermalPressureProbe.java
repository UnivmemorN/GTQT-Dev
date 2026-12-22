package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;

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

@Mod(modid = "gtqt_phase25_probe", name = "GTQT Phase 2.5 Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class Phase25ThermalPressureProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_phase25_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.phase25.probe");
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

    private Object regenMte;
    private long regenInitialEnergy;
    private boolean regenVerified;

    private Object vfController;
    private Object vfEnergyHatch;
    private Object vfImportBus;
    private Object vfExportBus;
    private Object vfColdModule;
    private int vfStage;
    private int vfSubTicks;
    private boolean vfVerified;

    private Object regEmitter;
    private Object regReceiver;
    private Object regCover;
    private Object regRedstonePos;
    private int regStage;
    private int regSubTicks;
    private long regBaselineHu;
    private boolean regVerified;

    private Object liveChamber;
    private Object livePump;
    private Object chamberPos;
    private Object vfColdPos;
    private Object regReceiverPos;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;
    private boolean trendPanelOpened;
    private boolean pressureDetailsOpened;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_PHASE25_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            auditPhase3ReuseCraftability();
            LOGGER.info("GTQT_PHASE25_PREFLIGHT_OK linkage=clean l2Regen=80EU/180HU mixer200L=true");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_PHASE25_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerLinkageAndRecipes() throws Exception {
        Class.forName("meowmel.gtqtcore.api.heat.ExternalThermalExchangeEngine");
        Class.forName("meowmel.gtqtcore.api.thermal.ThermalSimSnapshot");
        Class.forName("meowmel.gtqtcore.api.thermal.ThermalSimDiagnosis");
        Class.forName("meowmel.gtqtcore.api.thermal.ThermalPresets");
        Class.forName("gregtech.api.heat.HeatTrendBuffer");
        Class.forName("gregtech.common.covers.CoverHeatRegulator");

        Object regenMap = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                .getField("L2_REFRIGERANT_REGENERATOR_RECIPES").get(null);
        Collection<?> regenRecipes = (Collection<?>) invokeNoArg(regenMap, "getRecipeList");
        if (regenRecipes.size() != 1) {
            throw new IllegalStateException("Expected 1 L2 regenerator recipe, got " + regenRecipes.size());
        }
        Object regenRecipe = regenRecipes.iterator().next();
        long regenEut = ((Number) invokeNoArg(regenRecipe, "getEUt")).longValue();
        int regenDur = ((Number) invokeNoArg(regenRecipe, "getDuration")).intValue();
        if (regenEut != 80L || regenDur != 1) {
            throw new IllegalStateException("Expected L2 regenerator 80 EU/t x 1t, got " + regenEut + " x " + regenDur);
        }

        Object mixerMap = Class.forName("gregtech.api.recipes.RecipeMaps").getField("MIXER_RECIPES").get(null);
        Collection<?> mixerRecipes = (Collection<?>) invokeNoArg(mixerMap, "getRecipeList");
        Object coldFluid = queryGtqtFluid("L2RefrigerantCold", 1);
        boolean found200 = false;
        boolean found1000 = false;
        for (Object r : mixerRecipes) {
            List<?> fluidOuts = (List<?>) invokeNoArg(r, "getFluidOutputs");
            if (fluidOuts == null || fluidOuts.size() != 1) continue;
            Object out = fluidOuts.get(0);
            if (!(Boolean) out.getClass().getMethod("isFluidEqual", out.getClass()).invoke(out, coldFluid)) continue;
            int amt = out.getClass().getField("amount").getInt(out);
            long eut = ((Number) invokeNoArg(r, "getEUt")).longValue();
            int dur = ((Number) invokeNoArg(r, "getDuration")).intValue();
            if (amt == 200 && eut == 480L && dur == 80) found200 = true;
            if (amt == 1000 && eut == 480L && dur == 400) found1000 = true;
        }
        if (!found200 || !found1000) {
            throw new IllegalStateException("Missing Cold L2 mixer recipes: found200=" + found200 + " found1000=" + found1000);
        }
    }

    private void auditPhase3ReuseCraftability() throws Exception {
        Class<?> mtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        String c1504 = checkCraftability(mtes.getField("CRYOGENIC_FREEZER").get(null));
        String hx1905 = checkCraftability(mtes.getField("HEAT_EXCHANGER").get(null));
        String hx1906 = checkCraftability(mtes.getField("EXTREME_HEAT_EXCHANGER").get(null));
        String hx1907 = checkCraftability(mtes.getField("MEGA_HEAT_EXCHANGER").get(null));
        LOGGER.info("GTQT_PHASE25_PHASE3_CRAFTABILITY_AUDIT cryogenic1504=" + c1504
                + " hx1905=" + hx1905 + " hx1906=" + hx1906 + " hx1907=" + hx1907);
    }

    private static String checkCraftability(Object sampleMte) throws Exception {
        if (sampleMte == null) return "MISSING_MTE";
        Object target = invokeNoArg(sampleMte, "getStackForm");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method stacksEqual = stackCls.getMethod("func_77989_b", stackCls, stackCls);
        Method isEmpty = stackCls.getMethod("func_190926_b");

        Object craftingRegistry = Class.forName("net.minecraft.item.crafting.CraftingManager")
                .getField("field_193380_a").get(null);
        for (Object irecipe : (Iterable<?>) craftingRegistry) {
            Object out = irecipe.getClass().getMethod("func_77571_b").invoke(irecipe);
            if (out != null && !(Boolean) isEmpty.invoke(out) && (Boolean) stacksEqual.invoke(null, target, out)) {
                return "CRAFTING_TABLE";
            }
        }
        Collection<?> maps = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeMaps").invoke(null);
        for (Object map : maps) {
            Collection<?> list = (Collection<?>) invokeNoArg(map, "getRecipeList");
            for (Object r : list) {
                List<?> outs = (List<?>) invokeNoArg(r, "getOutputs");
                for (Object out : outs) {
                    if (out != null && !(Boolean) isEmpty.invoke(out) && sameItemAndMeta(target, out)) {
                        return "MAP:" + invokeNoArg(map, "getUnlocalizedName");
                    }
                }
            }
        }
        return "NONE";
    }

    private static boolean sameItemAndMeta(Object a, Object b) throws Exception {
        Method getItem = a.getClass().getMethod("func_77973_b");
        Method getMeta = a.getClass().getMethod("func_77960_j");
        return getItem.invoke(a) == getItem.invoke(b) && getMeta.invoke(a).equals(getMeta.invoke(b));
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
            if (!regenVerified) stepRegenAssertions();
            if (!vfVerified) stepVfAssertions();
            if (!regVerified) stepRegulatorAssertions(world);

            boolean allDone = regenVerified && vfVerified && regVerified;
            if (serverTicks > 450 && !allDone) {
                throw new IllegalStateException("Timeout waiting for server rigs: regen=" + regenVerified
                        + " vf=" + vfVerified + " reg=" + regVerified
                        + " vfStage=" + vfStage + " regStage=" + regStage);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_PHASE25_SERVER_RIG_OK tick=" + serverTicks);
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
        LOGGER.error("GTQT_PHASE25_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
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

        Object regenSample = coreMtes.getField("L2_REFRIGERANT_REGENERATOR").get(null);
        regenMte = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 6, baseY, pz - 8), regenSample, north);
        setEnergyExact(regenMte, 2_000L);
        regenInitialEnergy = getEnergyStored(regenMte);
        Object regenInTank = invokeNoArg(regenMte, "getImportFluids").getClass().getMethod("getTankAt", int.class)
                .invoke(invokeNoArg(regenMte, "getImportFluids"), 0);
        ProbeCommon.setTankFluid((net.minecraftforge.fluids.IFluidTank) regenInTank,
                (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantHot", 400));

        int vx = px - 18;
        int vz = pz - 12;
        Object vfSample = gtMtes.getField("VACUUM_FREEZER").get(null);
        Object autoMaintSample = gtMtes.getField("AUTO_MAINTENANCE_HATCH").get(null);
        Object[] energyHatches = (Object[]) gtMtes.getField("ENERGY_INPUT_HATCH").get(null);
        Object[] importBuses = (Object[]) gtMtes.getField("ITEM_IMPORT_BUS").get(null);
        Object[] exportBuses = (Object[]) gtMtes.getField("ITEM_EXPORT_BUS").get(null);
        Object[] mufflers = (Object[]) gtMtes.getField("MUFFLER_HATCH").get(null);

        vfController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx, baseY + 1, vz), vfSample, north);
        creativeAutoBuildMultiblock(player, vfController);
        Object frostState = Class.forName("gregtech.common.metatileentities.multi.electric.MetaTileEntityVacuumFreezer")
                .getMethod("getCasingState").invoke(null);
        resetCubeShellToCasing(world, vx, baseY + 1, vz, frostState);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx - 1, baseY, vz + 2), autoMaintSample, south);
        vfEnergyHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx + 1, baseY, vz + 2), energyHatches[3], south);
        vfImportBus = placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx - 1, baseY + 1, vz + 1), importBuses[3], west);
        vfExportBus = placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx + 1, baseY + 1, vz + 1), exportBuses[3], east);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx, baseY + 2, vz + 1), mufflers[1], up);
        setBlockState(world, ProbeCommon.newBlockPos(vx, baseY + 3, vz + 1), queryAirState());
        vfController.getClass().getMethod("checkStructurePattern").invoke(vfController);
        if (!(Boolean) invokeNoArg(vfController, "isStructureFormed")) {
            throw new IllegalStateException("VacuumFreezer rig failed to form");
        }
        vfColdPos = ProbeCommon.newBlockPos(vx, baseY + 1, vz - 1);
        vfColdModule = placeMetaTileEntity(world, vfColdPos, coreMtes.getField("EXTERNAL_COLD_EXCHANGE_MODULE").get(null), north);

        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object[] heatOutHatches = (Object[]) gtMtes.getField("HEAT_OUTPUT_HATCH").get(null);
        int rx = px + 6;
        int rz = pz - 10;
        regEmitter = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx, baseY, rz), heatOutHatches[3], east);
        regReceiverPos = ProbeCommon.newBlockPos(rx + 4, baseY, rz);
        regReceiver = placeMetaTileEntity(world, regReceiverPos, heatInHatches[3], west);
        Object invar = Class.forName("gregtech.api.unification.material.Materials").getField("Invar").get(null);
        placeHeatConductorRun(world, rx + 1, baseY, rz, 3, invar, true, west, east);
        seedHatchHeat(regEmitter, 40_000L, 1273);
        regCover = attachHeatRegulatorCover(regReceiver, west, 80L, 1000);
        regRedstonePos = ProbeCommon.newBlockPos(rx + 4, baseY, rz - 1); // NORTH face of regReceiver
        setBlockState(world, regRedstonePos, queryAirState());
        setRegulatorRedstoneMode(regCover, "HIGH");

        chamberPos = ProbeCommon.newBlockPos(px, baseY, pz - 6);
        liveChamber = placeMetaTileEntity(world, chamberPos, Array.get(coreMtes.getField("VACUUM_CHAMBER").get(null), 0), north);
        livePump = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 1, baseY, pz - 6),
                Array.get(coreMtes.getField("PRESSURE_PUMP").get(null), 0), north);
        livePump.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(livePump, west);
        topUpEnergy(liveChamber);
        topUpEnergy(livePump);
    }

    private void maintainSupplies() throws Exception {
        if (vfEnergyHatch != null) topUpEnergy(vfEnergyHatch);
        if (vfImportBus != null) {
            ensureBusSlot0(vfImportBus, queryHotSiliconIngot(64));
            clearExportBus(vfExportBus);
        }
        if (vfVerified && vfColdModule != null) {
            net.minecraftforge.fluids.IFluidTank cold = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getColdTank");
            net.minecraftforge.fluids.IFluidTank hot = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getHotTank");
            if (cold.getFluidAmount() < 3_000 || hot.getFluidAmount() > 10_000) {
                ProbeCommon.setTankFluid(cold, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantCold", 4_000));
                ProbeCommon.setTankFluid(hot, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantHot", 2_000));
            }
        }
        if (regEmitter != null) {
            if (queryHeatStored(regEmitter) < 30_000L) seedHatchHeat(regEmitter, 40_000L, 1273);
        }
        if (regVerified && regReceiver != null) {
            if (queryHeatStored(regReceiver) > 12_000L) seedHatchHeat(regReceiver, 4_000L, 600);
        }
        if (liveChamber != null) topUpEnergy(liveChamber);
        if (livePump != null) topUpEnergy(livePump);
    }

    private void stepRegenAssertions() throws Exception {
        Object exportFluids = invokeNoArg(regenMte, "getExportFluids");
        net.minecraftforge.fluids.IFluidTank outTank = (net.minecraftforge.fluids.IFluidTank)
                exportFluids.getClass().getMethod("getTankAt", int.class).invoke(exportFluids, 0);
        int coldOut = outTank.getFluidAmount();
        if (coldOut < 100) return;
        int batches = coldOut / 100;
        long energySpent = regenInitialEnergy - getEnergyStored(regenMte);
        Object condenser = invokeNoArg(regenMte, "getCondenser");
        long producedHu = (Long) invokeNoArg(condenser, "getCumulativeProducedHu");
        long storedDebt = (Long) invokeNoArg(condenser, "getHeatStored");
        int tempK = (Integer) invokeNoArg(condenser, "getTemperature");
        if (coldOut % 100 != 0 || energySpent != 80L * batches || producedHu != 180L * batches
                || tempK != 363 || storedDebt <= 0L) {
            throw new IllegalStateException("L2 regenerator math mismatch: coldOut=" + coldOut + " energySpent="
                    + energySpent + " producedHu=" + producedHu + " tempK=" + tempK + " debt=" + storedDebt);
        }
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object tag = nbtCls.getConstructor().newInstance();
        regenMte.getClass().getMethod("writeItemStackData", nbtCls).invoke(regenMte, tag);
        long savedDebt = (Long) nbtCls.getMethod("func_74763_f", String.class).invoke(tag, "CondenserHeatHu");
        if (savedDebt != storedDebt) {
            throw new IllegalStateException("Expected CondenserHeatHu=" + storedDebt + ", got " + savedDebt);
        }
        Object fresh = regenMte.getClass().getMethod("createMetaTileEntity",
                Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")).invoke(regenMte, (Object) null);
        fresh.getClass().getMethod("initFromItemStackData", nbtCls).invoke(fresh, tag);
        Object freshCondenser = invokeNoArg(fresh, "getCondenser");
        long restoredDebt = (Long) invokeNoArg(freshCondenser, "getHeatStored");
        long restoredProduced = (Long) invokeNoArg(freshCondenser, "getCumulativeProducedHu");
        if (restoredDebt != storedDebt || restoredProduced != storedDebt) {
            throw new IllegalStateException("Break/replace condenser heat debt not preserved: debt=" + restoredDebt
                    + " produced=" + restoredProduced + " expected=" + storedDebt);
        }
        regenVerified = true;
        LOGGER.info("GTQT_PHASE25_L2_REGEN_OK batches=" + batches + " energyPerBatch=80 heatPerBatch=180 debt=" + storedDebt);
    }

    private void stepVfAssertions() throws Exception {
        vfSubTicks++;
        if (vfStage == 0) {
            if (!(Boolean) invokeNoArg(vfController, "isActive")) return;
            net.minecraftforge.fluids.IFluidTank cold = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getColdTank");
            net.minecraftforge.fluids.IFluidTank hot = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getHotTank");
            ProbeCommon.setTankFluid(cold, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantCold", 4_000));
            ProbeCommon.setTankFluid(hot, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantHot", 15_976));
            ProbeCommon.setWorkingEnabled((gregtech.api.capability.IControllable) vfColdModule, true);
            vfStage = 1;
            vfSubTicks = 0;
        } else if (vfStage == 1) {
            net.minecraftforge.fluids.IFluidTank cold = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getColdTank");
            net.minecraftforge.fluids.IFluidTank hot = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getHotTank");
            long credit = (Long) invokeNoArg(vfColdModule, "getLastCreditEu");
            if (hot.getFluidAmount() == 16_000) {
                if (cold.getFluidAmount() != 3_976 || credit != 24L) {
                    throw new IllegalStateException("Partial cold settlement mismatch: cold=" + cold.getFluidAmount()
                            + " hot=" + hot.getFluidAmount() + " credit=" + credit);
                }
                vfStage = 2;
                vfSubTicks = 0;
            } else if (vfSubTicks > 20) {
                throw new IllegalStateException("Partial cold settlement never settled: cold=" + cold.getFluidAmount()
                        + " hot=" + hot.getFluidAmount() + " status=" + invokeNoArg(vfColdModule, "getStatus"));
            }
        } else if (vfStage == 2 && vfSubTicks >= 3) {
            String status = String.valueOf(invokeNoArg(vfColdModule, "getStatus"));
            long credit = (Long) invokeNoArg(vfColdModule, "getLastCreditEu");
            boolean hostActive = (Boolean) invokeNoArg(vfController, "isActive");
            if (!"HOT_OUTPUT_FULL".equals(status) || credit != 0L || !hostActive) {
                throw new IllegalStateException("HOT_OUTPUT_FULL after partial fill failed: status=" + status
                        + " credit=" + credit + " hostActive=" + hostActive);
            }
            net.minecraftforge.fluids.IFluidTank cold = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getColdTank");
            net.minecraftforge.fluids.IFluidTank hot = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getHotTank");
            ProbeCommon.setTankFluid(cold, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantCold", 4_000));
            ProbeCommon.setTankFluid(hot, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantHot", 2_000));
            vfStage = 3;
            vfSubTicks = 0;
        } else if (vfStage == 3 && vfSubTicks >= 3) {
            String status = String.valueOf(invokeNoArg(vfColdModule, "getStatus"));
            long credit = (Long) invokeNoArg(vfColdModule, "getLastCreditEu");
            if (!"ACTIVE".equals(status) || credit <= 0L) {
                throw new IllegalStateException("842 did not recover to ACTIVE after tank refill: status=" + status
                        + " credit=" + credit);
            }
            vfVerified = true;
            LOGGER.info("GTQT_PHASE25_COLD_PARTIAL_OK partialCreditEu=24 hotFullCutoff=true recoveredCreditEu=" + credit);
        }
    }

    private void stepRegulatorAssertions(Object world) throws Exception {
        regSubTicks++;
        long worldTick = ((Number) invokeNoArg(world, "func_82737_E")).longValue();
        if (regStage == 0 && regSubTicks >= 5) {
            boolean allowed = (Boolean) invokeNoArg(regCover, "isPassAllowed");
            String status = String.valueOf(regCover.getClass().getMethod("getThermalStatus", long.class).invoke(regCover, worldTick));
            long recvHu = queryHeatStored(regReceiver);
            if (allowed || !"REDSTONE_OFF".equals(status) || recvHu != 0L) {
                throw new IllegalStateException("Regulator HIGH without redstone leaked heat: allowed=" + allowed
                        + " status=" + status + " recvHu=" + recvHu);
            }
            setBlockState(world, regRedstonePos, queryRedstoneBlockState());
            regStage = 1;
            regSubTicks = 0;
        } else if (regStage == 1 && regSubTicks >= 6) {
            boolean allowed = (Boolean) invokeNoArg(regCover, "isPassAllowed");
            String status = String.valueOf(regCover.getClass().getMethod("getThermalStatus", long.class).invoke(regCover, worldTick));
            double passed = ((Number) regCover.getClass().getMethod("getLastPassedHu", long.class).invoke(regCover, worldTick)).doubleValue();
            long recvHu = queryHeatStored(regReceiver);
            if (!allowed || recvHu <= 0L || passed <= 0.0 || passed > 80.01
                    || (!"PASSING".equals(status) && !"FLUX_CAPPED".equals(status))) {
                throw new IllegalStateException("Regulator HIGH with adjacent redstone failed: allowed=" + allowed
                        + " status=" + status + " passed=" + passed + " recvHu=" + recvHu);
            }
            setRegulatorRedstoneMode(regCover, "LOW");
            regStage = 2;
            regSubTicks = 0;
        } else if (regStage == 2 && regSubTicks == 2) {
            regBaselineHu = queryHeatStored(regReceiver);
        } else if (regStage == 2 && regSubTicks >= 6) {
            boolean allowed = (Boolean) invokeNoArg(regCover, "isPassAllowed");
            String status = String.valueOf(regCover.getClass().getMethod("getThermalStatus", long.class).invoke(regCover, worldTick));
            long recvHu = queryHeatStored(regReceiver);
            if (allowed || !"REDSTONE_OFF".equals(status) || recvHu != regBaselineHu) {
                throw new IllegalStateException("Regulator LOW with redstone failed to block: allowed=" + allowed
                        + " status=" + status + " baseline=" + regBaselineHu + " recvHu=" + recvHu);
            }
            setBlockState(world, regRedstonePos, queryAirState());
            regStage = 3;
            regSubTicks = 0;
        } else if (regStage == 3 && regSubTicks >= 6) {
            boolean allowed = (Boolean) invokeNoArg(regCover, "isPassAllowed");
            String status = String.valueOf(regCover.getClass().getMethod("getThermalStatus", long.class).invoke(regCover, worldTick));
            double passed = ((Number) regCover.getClass().getMethod("getLastPassedHu", long.class).invoke(regCover, worldTick)).doubleValue();
            long recvHu = queryHeatStored(regReceiver);
            if (!allowed || recvHu <= regBaselineHu || passed <= 0.0) {
                throw new IllegalStateException("Regulator LOW after removing redstone failed to resume: allowed=" + allowed
                        + " status=" + status + " passed=" + passed + " recvHu=" + recvHu);
            }
            regVerified = true;
            LOGGER.info("GTQT_PHASE25_REGULATOR_REDSTONE_OK mode=LOW status=" + status + " passedHu=" + passed);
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
            openMui2Gui(player, vfColdModule);
        } else if (serverGuiStage == 1) {
            serverGuiStage = 2;
            regCover.getClass().getMethod("openUI", Class.forName("net.minecraft.entity.player.EntityPlayerMP"))
                    .invoke(regCover, player);
        } else if (serverGuiStage == 2) {
            serverGuiStage = 3;
            openMui2Gui(player, regReceiver);
        } else if (serverGuiStage == 3) {
            serverGuiStage = 4;
            openMui2Gui(player, liveChamber);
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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=phase25 user=" + player.getClass().getMethod("func_70005_c_").invoke(player));
                }
                clientStage = 1;
                stageTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.phase25.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 500) throw new IllegalStateException("Timed out waiting for 842 GUI");
                    return;
                }
                if (stageTicks < 25) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_PHASE25",
                        new File(shotDir, "01_external_cold_exchange_bottleneck_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 01 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                return;
            }

            if (clientStage == 2) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for CoverHeatRegulator GUI");
                    return;
                }
                if (stageTicks < 20) return;
                Object statusVal = ProbeCommon.syncedValue(mui, "heat_reg_status");
                Object redstoneVal = ProbeCommon.syncedValue(mui, "heat_reg_redstone");
                if (statusVal == null || redstoneVal == null) {
                    throw new IllegalStateException("Missing CoverHeatRegulator synced values");
                }
                if (!ProbeCommon.captureGuiScreenshot("GTQT_PHASE25",
                        new File(shotDir, "02_heat_regulator_redstone_telemetry_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 3;
                stageTicks = 0;
                trendPanelOpened = false;
                return;
            }

            if (clientStage == 3) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for Heat Input Hatch GUI");
                    return;
                }
                if (!trendPanelOpened && stageTicks >= 10) {
                    openSyncedPanel(mui, "gregtech_heat_trend");
                    trendPanelOpened = true;
                    return;
                }
                Object trendPopup = findOpenPanel("gregtech_heat_trend_popup");
                if (trendPopup == null) {
                    if (stageTicks > 200) throw new IllegalStateException("HeatTrendPanel popup never opened");
                    return;
                }
                if (stageTicks < 45) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_PHASE25",
                        new File(shotDir, "03_heat_trend_3state_margin_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 4;
                stageTicks = 0;
                pressureDetailsOpened = false;
                return;
            }

            if (clientStage == 4) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for Vacuum Chamber GUI");
                    return;
                }
                Object details = findOpenPanel("gtqtcore_pressure_details");
                if (details == null) {
                    if (!pressureDetailsOpened && stageTicks >= 10) {
                        openSyncedPanel(mui, "gtqtcore_pressure_details");
                        pressureDetailsOpened = true;
                    }
                    if (stageTicks > 200) throw new IllegalStateException("gtqtcore_pressure_details never opened");
                    return;
                }
                if (stageTicks < 35) return;
                clickNamedWidget(details, "sim_open");
                clientStage = 5;
                stageTicks = 0;
                return;
            }

            if (clientStage == 5) {
                Object simPanel = findOpenPanel("thermal_sim");
                if (simPanel == null) {
                    if (stageTicks > 80) throw new IllegalStateException("thermal_sim subpanel did not open");
                    return;
                }
                if (stageTicks == 5) {
                    clickNamedWidget(simPanel, "import_current");
                    clickNamedWidget(simPanel, "copy_a_to_b");
                    clickNamedWidget(simPanel, "b_tank_volume");
                    clickNamedWidget(simPanel, "differences");
                    Object diagWidget = findWidgetByName(simPanel, "sim_diagnosis");
                    if (diagWidget == null) throw new IllegalStateException("Missing sim_diagnosis widget");
                    return;
                }
                if (stageTicks < 12) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_PHASE25",
                        new File(shotDir, "04_thermal_sim_guided_ab_import_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 04 failed");
                    return;
                }
                clickNamedWidget(simPanel, "preset_pipe_insulation");
                if (!"pipe_insulation".equals(String.valueOf(invokeNoArg(simPanel, "getPresetId")))) {
                    throw new IllegalStateException("Failed to switch to preset_pipe_insulation");
                }
                clickNamedWidget(simPanel, "preset_thermal_storage");
                if (!"thermal_storage".equals(String.valueOf(invokeNoArg(simPanel, "getPresetId")))) {
                    throw new IllegalStateException("Failed to switch to preset_thermal_storage");
                }
                LOGGER.info("GTQT_PHASE25_SIM_GUIDED_OK presets=4 importAndCopyAndDiff=true");
                clickNamedWidget(simPanel, "guide_help_simulator");
                clientStage = 6;
                stageTicks = 0;
                return;
            }

            if (clientStage == 6) {
                Object help = findOpenPanel("gtqtcore_guide_help_simulator");
                if (help == null) {
                    if (stageTicks > 60) throw new IllegalStateException("GuideQuickHelpPanel did not open");
                    return;
                }
                if (stageTicks < 8) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_PHASE25",
                        new File(shotDir, "05_guide_quick_help_popup_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 05 failed");
                    return;
                }
                clickNamedWidget(help, "guide_open");
                clientStage = 7;
                stageTicks = 0;
                return;
            }

            if (clientStage == 7) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen)) {
                    if (stageTicks > 80) {
                        throw new IllegalStateException("guide_open did not open GuideScreen, current="
                                + (screen == null ? "null" : screen.getClass().getName()));
                    }
                    return;
                }
                verifyGuideQtAutoUpdateAndValidation();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/refrigeration");
                clientStage = 8;
                stageTicks = 0;
                return;
            }

            if (clientStage == 8) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen) || stageTicks < 20) {
                    if (stageTicks > 100) throw new IllegalStateException("GuideScreen(gtqt/refrigeration) did not open");
                    return;
                }
                Class<?> latexCls = Class.forName("meowmel.guideqt.latex.LatexRenderer");
                boolean failedLatex = (Boolean) latexCls.getMethod("hasFailed", String.class)
                        .invoke(null, "Q_{\\text{reject}} = Q_{\\text{cold}} + W_{\\text{elec}} = 100 + 80 = 180\\ \\text{HU}");
                if (failedLatex) {
                    throw new IllegalStateException("LatexRenderer failed on refrigeration formula");
                }
                if (!captureAnyGuiScreenshot("GTQT_PHASE25",
                        new File(shotDir, "06_guideqt_refrigeration_chart.png"), guideScreenCls)) {
                    failClient("Screenshot 06 failed");
                    return;
                }
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientStage = 9;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage == 9) {
                if (closingNetwork != null) {
                    if ((Boolean) closingNetwork.getClass().getMethod("func_150724_d").invoke(closingNetwork)) {
                        return;
                    }
                    if (++closedTicks < 20) {
                        return;
                    }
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
            LOGGER.error("GTQT_PHASE25_CLIENT_FAILED error=" + t, t);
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
        // Simulate 2nd launch with autoUpdate=true
        cfgCls.getMethod("updateDefaults", File.class).invoke(null, guideDir);
        Map<String, String> after = hashMarkdownDir(gtqtPagesDir);
        if (!before.equals(after)) {
            throw new IllegalStateException("GuideQTConfig.updateDefaults modified GTQT pages! before="
                    + before + " after=" + after);
        }
        if (!new File(guideDir, "book.json").isFile() || !new File(guideDir, "pages/index.md").isFile()) {
            throw new IllegalStateException("StructureLib bundled book.json or pages/index.md missing after updateDefaults");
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
        LOGGER.info("GTQT_PHASE25_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length
                + " warnings=0 autoUpdatePreserved=true");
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
        LOGGER.error("GTQT_PHASE25_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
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

    private static Object queryRedstoneBlockState() throws Exception {
        Object rb = Class.forName("net.minecraft.init.Blocks").getField("field_150451_bX").get(null);
        return rb.getClass().getMethod("func_176223_P").invoke(rb);
    }

    private static void creativeAutoBuildMultiblock(Object player, Object controller) throws Exception {
        Class<?> multiCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> orientCls = Class.forName("gregtech.api.pattern.StructureOrientation");
        Object orientation = orientCls.getMethod("fromController", multiCls).invoke(null, controller);
        Class<?> reqCls = Class.forName("gregtech.api.pattern.StructureOperationRequest");
        Object req = reqCls.getMethod("creativeBuild", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                multiCls, orientCls, Map.class).invoke(null, player, controller, orientation, Collections.emptyMap());
        controller.getClass().getMethod("autoBuildStructure", reqCls).invoke(controller, req);
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
    }

    private static void resetCubeShellToCasing(Object world, int cx, int cy, int cz, Object casingState) throws Exception {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = 0; dz <= 2; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    if (dx == 0 && dy == 0 && dz == 1) continue;
                    setBlockState(world, ProbeCommon.newBlockPos(cx + dx, cy + dy, cz + dz), casingState);
                }
            }
        }
    }

    private static void placeHeatConductorRun(Object world, int startX, int y, int z, int length,
                                              Object material, boolean insulated, Object west, Object east) throws Exception {
        Object map = Class.forName("gregtech.common.blocks.MetaBlocks").getField("HEAT_CONDUCTOR").get(null);
        Object[] blocks = (Object[]) map.getClass().getMethod("get", Object.class).invoke(map, "gregtech");
        Object pipeBlock = blocks[insulated ? 5 : 0];
        Object state = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Object stack = pipeBlock.getClass().getMethod("getItem", Class.forName("gregtech.api.unification.material.Material"))
                .invoke(pipeBlock, material);
        Class<?> pipeBase = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> facingCls = Class.forName("net.minecraft.util.EnumFacing");
        for (int i = 0; i < length; i++) {
            Object pos = ProbeCommon.newBlockPos(startX + i, y, z);
            setBlockState(world, pos, state);
            Object tile = ProbeCommon.getTileEntity(world, pos);
            pipeBlock.getClass().getMethod("setTileEntityData", pipeBase, stack.getClass()).invoke(pipeBlock, tile, stack);
            tile.getClass().getMethod("setConnection", facingCls, boolean.class, boolean.class).invoke(tile, west, true, false);
            tile.getClass().getMethod("setConnection", facingCls, boolean.class, boolean.class).invoke(tile, east, true, false);
        }
    }

    private static Object attachHeatRegulatorCover(Object mte, Object side, long flux, int tempK) throws Exception {
        Object rl = Class.forName("net.minecraft.util.ResourceLocation").getConstructor(String.class, String.class)
                .newInstance("gregtech", "heat.regulator");
        Class<?> defCls = Class.forName("gregtech.api.cover.CoverDefinition");
        Object def = defCls.getMethod("getCoverById", rl.getClass()).invoke(null, rl);
        Object cover = defCls.getMethod("createCover", Class.forName("gregtech.api.cover.CoverableView"),
                Class.forName("net.minecraft.util.EnumFacing")).invoke(def, mte, side);
        mte.getClass().getMethod("addCover", Class.forName("net.minecraft.util.EnumFacing"),
                Class.forName("gregtech.api.cover.Cover")).invoke(mte, side, cover);
        cover.getClass().getMethod("setMaxFluxHuPerTick", long.class).invoke(cover, flux);
        cover.getClass().getMethod("setMaxAllowedTargetTempK", int.class).invoke(cover, tempK);
        return cover;
    }

    private static void setRegulatorRedstoneMode(Object cover, String modeName) throws Exception {
        Class<?> modeCls = Class.forName("gregtech.common.covers.CoverHeatRegulator$RedstoneMode");
        Object mode = Enum.valueOf(modeCls.asSubclass(Enum.class), modeName);
        cover.getClass().getMethod("setRedstoneMode", modeCls).invoke(cover, mode);
    }

    private static Object findHeatContainer(Object mte) throws Exception {
        Method getTrait = Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getDeclaredMethod("getMTETrait", String.class);
        getTrait.setAccessible(true);
        return getTrait.invoke(mte, "HeatContainerHandler");
    }

    private static void seedHatchHeat(Object hatchMte, long heatHu, int tempK) throws Exception {
        Object c = findHeatContainer(hatchMte);
        Class<?> cls = Class.forName("gregtech.api.capability.impl.HeatContainerHandler");
        cls.getMethod("setHeatStored", long.class).invoke(c, heatHu);
        cls.getMethod("setTemperature", int.class).invoke(c, tempK);
    }

    private static long queryHeatStored(Object hatchMte) throws Exception {
        return (Long) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getHeatStored").invoke(findHeatContainer(hatchMte));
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

    private static void setEnergyExact(Object mte, long target) throws Exception {
        gregtech.api.capability.IEnergyContainer ec = getEnergyCap(mte);
        long delta = target - ec.getEnergyStored();
        if (delta > 0) ec.addEnergy(delta);
        else if (delta < 0) ec.removeEnergy(-delta);
    }

    private static long getEnergyStored(Object mte) throws Exception {
        return getEnergyCap(mte).getEnergyStored();
    }

    private static Object queryGtqtFluid(String fieldName, int amount) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials")
                .getField(fieldName).get(null);
        return mat.getClass().getMethod("getFluid", int.class).invoke(mat, amount);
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

    private static Object findOpenPanel(String name) throws Exception {
        Object screen = currentModularScreen();
        if (screen == null) return null;
        Object pm = screen.getClass().getMethod("getPanelManager").invoke(screen);
        return pm.getClass().getMethod("getOpenPanel", String.class).invoke(pm, name);
    }

    private static Object findWidgetByName(Object root, String target) throws Exception {
        Deque<Object> queue = new ArrayDeque<>();
        queue.add(root);
        Method getName = Class.forName("com.cleanroommc.modularui.api.widget.IWidget").getMethod("getName");
        Method getChildren = Class.forName("com.cleanroommc.modularui.api.widget.IWidget").getMethod("getChildren");
        while (!queue.isEmpty()) {
            Object w = queue.poll();
            if (target.equals(getName.invoke(w))) return w;
            Collection<?> children = (Collection<?>) getChildren.invoke(w);
            if (children != null) queue.addAll(children);
        }
        return null;
    }

    private static void clickNamedWidget(Object panel, String name) throws Exception {
        Object w = findWidgetByName(panel, name);
        if (w == null) throw new IllegalStateException("Missing widget " + name);
        w.getClass().getMethod("onMousePressed", int.class).invoke(w, 0);
    }

    private static void openSyncedPanel(Object screen, String panelKey) throws Exception {
        Object sm = screen.getClass().getMethod("getSyncManager").invoke(screen);
        Object psm = sm.getClass().getMethod("getMainPSM").invoke(sm);
        Object handler = psm.getClass().getMethod("findPanelHandlerNullable", String.class).invoke(psm, panelKey);
        if (handler == null) {
            handler = sm.getClass().getMethod("findPanelHandlerNullable", String.class).invoke(sm, panelKey);
        }
        if (handler == null) throw new IllegalStateException("Missing panel handler " + panelKey);
        handler.getClass().getMethod("openPanel").invoke(handler);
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
