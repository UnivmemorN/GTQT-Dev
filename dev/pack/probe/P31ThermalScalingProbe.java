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

@Mod(modid = "gtqt_p31_probe", name = "GTQT P3.1 Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P31ThermalScalingProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p31_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p31.probe");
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

    private Object ivRegenMte;
    private Object evRegenMte;
    private long evInitialEnergy;
    private Object radiatorMte;
    private int ivRadiatorActiveTicks;
    private boolean ivRadiatorVerified;
    private boolean evRegenVerified;

    private Object vfController;
    private Object vfEnergyHatch;
    private Object vfImportBus;
    private Object vfExportBus;
    private Object vfColdModule;
    private int vfStage;
    private int vfSubTicks;
    private boolean sawBatchedLedger;
    private int batchTicksChecked;
    private boolean vfVerified;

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

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P31_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_P31_PREFLIGHT_OK linkage=clean tiers=HV/EV/IV coldTank=64000 serpentineTiers=3");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P31_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerLinkageAndRecipes() throws Exception {
        Class.forName("meowmel.gtqtcore.api.heat.PrepaidColdLedger");
        Class.forName("meowmel.gtqtcore.api.heat.ThermalExchangeSnapshot");
        Class.forName("meowmel.gtqtcore.api.heat.L2Regeneration");
        Class.forName("meowmel.gtqtcore.api.heat.ExternalThermalExchangeEngine");
        Class.forName("meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityL2RefrigerantRegenerator");
        Class.forName("meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityExternalThermalExchange");
        Class.forName("meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator");
        Class.forName("meowmel.gtqtcore.common.blocks.BlockSerpentine");

        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object hv = coreMtes.getField("L2_REFRIGERANT_REGENERATOR").get(null);
        Object ev = coreMtes.getField("L2_REFRIGERANT_REGENERATOR_EV").get(null);
        Object iv = coreMtes.getField("L2_REFRIGERANT_REGENERATOR_IV").get(null);
        Object coldMod = coreMtes.getField("EXTERNAL_COLD_EXCHANGE_MODULE").get(null);
        if (hv == null || ev == null || iv == null || coldMod == null) {
            throw new IllegalStateException("Missing P3.1 MTE registrations");
        }
        net.minecraftforge.fluids.IFluidTank coldTank = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(coldMod, "getColdTank");
        net.minecraftforge.fluids.IFluidTank hotTank = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(coldMod, "getHotTank");
        if (coldTank.getCapacity() != 64_000 || hotTank.getCapacity() != 64_000) {
            throw new IllegalStateException("Expected 64,000 L dual tanks on 842, got "
                    + coldTank.getCapacity() + "/" + hotTank.getCapacity());
        }

        Object regenMap = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                .getField("L2_REFRIGERANT_REGENERATOR_RECIPES").get(null);
        Collection<?> regenRecipes = (Collection<?>) invokeNoArg(regenMap, "getRecipeList");
        if (regenRecipes.size() != 1) {
            throw new IllegalStateException("Expected 1 canonical L2 regenerator recipe, got " + regenRecipes.size());
        }
        Object r = regenRecipes.iterator().next();
        if (((Number) invokeNoArg(r, "getEUt")).longValue() != 80L || ((Number) invokeNoArg(r, "getDuration")).intValue() != 1) {
            throw new IllegalStateException("Unexpected L2 regenerator recipe EUt/duration");
        }

        requireCraftingRecipe(invokeNoArg(ev, "getStackForm"), "l2_refrigerant_regenerator.ev");
        requireCraftingRecipe(invokeNoArg(iv, "getStackForm"), "l2_refrigerant_regenerator.iv");
        Object serpentine = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("SERPENTINE").get(null);
        Class<?> serpTypeCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSerpentine$SerpentineType");
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        Method getItemVariant = serpentine.getClass().getMethod("getItemVariant", strSerCls, int.class);
        requireCraftingRecipe(getItemVariant.invoke(serpentine, enumVal(serpTypeCls, "TITANIUM"), 1), "titanium_serpentine");
        requireCraftingRecipe(getItemVariant.invoke(serpentine, enumVal(serpTypeCls, "TUNGSTENSTEEL"), 1), "tungstensteel_serpentine");
    }

    private static void requireCraftingRecipe(Object targetStack, String label) throws Exception {
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method isEmpty = stackCls.getMethod("func_190926_b");
        Method getItem = stackCls.getMethod("func_77973_b");
        Method getMeta = stackCls.getMethod("func_77960_j");
        Object reg = Class.forName("net.minecraft.item.crafting.CraftingManager").getField("field_193380_a").get(null);
        for (Object irecipe : (Iterable<?>) reg) {
            Object out = irecipe.getClass().getMethod("func_77571_b").invoke(irecipe);
            if (out != null && !(Boolean) isEmpty.invoke(out)
                    && getItem.invoke(out) == getItem.invoke(targetStack)
                    && getMeta.invoke(out).equals(getMeta.invoke(targetStack))) {
                return;
            }
        }
        throw new IllegalStateException("Missing survival crafting recipe for " + label);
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
            if (!evRegenVerified) stepEvRegenAssertions();
            if (!ivRadiatorVerified) stepIvRegenAndRadiatorAssertions();
            if (!vfVerified) stepVfColdLedgerAssertions();

            boolean allDone = evRegenVerified && ivRadiatorVerified && vfVerified;
            if (serverTicks > 450 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.1 server rigs: ev=" + evRegenVerified
                        + " ivRad=" + ivRadiatorVerified + " vf=" + vfVerified + " vfStage=" + vfStage);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_P31_SERVER_RIG_OK tick=" + serverTicks);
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
        LOGGER.error("GTQT_P31_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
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

        evRegenMte = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 10, baseY, pz - 10),
                coreMtes.getField("L2_REFRIGERANT_REGENERATOR_EV").get(null), north);
        setEnergyExact(evRegenMte, 10_000L);
        evInitialEnergy = getEnergyStored(evRegenMte);
        setTank0(invokeNoArg(evRegenMte, "getImportFluids"), queryGtqtFluid("L2RefrigerantHot", 2_000));

        int rx = px + 4;
        int rz = pz - 12;
        Object steelCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.steam.heat.MetaTileEntityHeatRadiator")
                .getMethod("getCasingState").invoke(null);
        Object serpentine = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("SERPENTINE").get(null);
        Class<?> serpTypeCls = Class.forName("meowmel.gtqtcore.common.blocks.BlockSerpentine$SerpentineType");
        Class<?> strSerCls = Class.forName("net.minecraft.util.IStringSerializable");
        Method getState = serpentine.getClass().getMethod("getState", strSerCls);
        Object tungstenSerp = getState.invoke(serpentine, enumVal(serpTypeCls, "TUNGSTENSTEEL"));
        Object basicSerp = getState.invoke(serpentine, enumVal(serpTypeCls, "BASIC"));

        for (int dy = 0; dy <= 16; dy++) {
            for (int dx = -5; dx <= 5; dx++) {
                Object pos = ProbeCommon.newBlockPos(rx + dx, baseY + dy, rz);
                if (dy == 0 && dx == 0) continue;
                boolean edge = dy == 0 || dy == 16 || dx == -5 || dx == 5;
                setBlockState(world, pos, edge ? steelCasing : tungstenSerp);
            }
        }
        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx + 1, baseY, rz), heatInHatches[5], north);
        radiatorMte = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx, baseY, rz),
                coreMtes.getField("HEAT_RADIATOR").get(null), north);
        radiatorMte.getClass().getMethod("checkStructurePattern").invoke(radiatorMte);
        if (!(Boolean) invokeNoArg(radiatorMte, "isStructureFormed")) {
            throw new IllegalStateException("11x17 TungstenSteel HeatRadiator failed to form");
        }
        int radTier = (Integer) invokeNoArg(radiatorMte, "getRadiatorTier");
        int radArea = (Integer) invokeNoArg(radiatorMte, "getArea");
        long radMax = (Long) invokeNoArg(radiatorMte, "getMaxDissipationRate");
        if (radTier != 3 || radArea != 135 || radMax != 4_320L) {
            throw new IllegalStateException("Unexpected TungstenSteel radiator metrics: tier=" + radTier
                    + " area=" + radArea + " max=" + radMax);
        }

        Object mixPos = ProbeCommon.newBlockPos(rx, baseY + 1, rz);
        setBlockState(world, mixPos, basicSerp);
        radiatorMte.getClass().getMethod("checkStructurePattern").invoke(radiatorMte);
        if ((Boolean) invokeNoArg(radiatorMte, "isStructureFormed")) {
            throw new IllegalStateException("Mixed-tier serpentine HeatRadiator must not form");
        }
        setBlockState(world, mixPos, tungstenSerp);
        radiatorMte.getClass().getMethod("checkStructurePattern").invoke(radiatorMte);
        if (!(Boolean) invokeNoArg(radiatorMte, "isStructureFormed")) {
            throw new IllegalStateException("Restored TungstenSteel HeatRadiator failed to reform");
        }

        Object tsMat = Class.forName("gregtech.api.unification.material.Materials").getField("TungstenSteel").get(null);
        placeHeatConductor(world, ProbeCommon.newBlockPos(rx + 1, baseY, rz - 1), tsMat, 9, north, south);
        ivRegenMte = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx + 1, baseY, rz - 2),
                coreMtes.getField("L2_REFRIGERANT_REGENERATOR_IV").get(null), west);
        ivRegenMte.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(ivRegenMte, east);
        topUpEnergy(ivRegenMte);
        setTank0(invokeNoArg(ivRegenMte, "getImportFluids"), queryGtqtFluid("L2RefrigerantHot", 64_000));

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
        vfEnergyHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx + 1, baseY, vz + 2), energyHatches[4], south);
        vfImportBus = placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx - 1, baseY + 1, vz + 1), importBuses[3], west);
        vfExportBus = placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx + 1, baseY + 1, vz + 1), exportBuses[3], east);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx, baseY + 2, vz + 1), mufflers[1], up);
        setBlockState(world, ProbeCommon.newBlockPos(vx, baseY + 3, vz + 1), queryAirState());
        vfController.getClass().getMethod("checkStructurePattern").invoke(vfController);
        if (!(Boolean) invokeNoArg(vfController, "isStructureFormed")) {
            throw new IllegalStateException("VacuumFreezer rig failed to form");
        }
        vfColdModule = placeMetaTileEntity(world, ProbeCommon.newBlockPos(vx, baseY + 1, vz - 1),
                coreMtes.getField("EXTERNAL_COLD_EXCHANGE_MODULE").get(null), north);
        verifyFreshColdModuleStackable(vfColdModule);
    }

    private static void verifyFreshColdModuleStackable(Object coldMod) throws Exception {
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object tag = nbtCls.getConstructor().newInstance();
        coldMod.getClass().getMethod("writeItemStackData", nbtCls).invoke(coldMod, tag);
        Object ledgerTag = nbtCls.getMethod("func_74781_a", String.class).invoke(tag, "ColdLedger");
        if (ledgerTag != null) {
            throw new IllegalStateException("Fresh unused 842 should omit ColdLedger item tag for stackability");
        }
    }

    private void maintainSupplies() throws Exception {
        if (ivRegenMte != null) {
            topUpEnergy(ivRegenMte);
            net.minecraftforge.fluids.IFluidTank inTank = tankAt0(invokeNoArg(ivRegenMte, "getImportFluids"));
            net.minecraftforge.fluids.IFluidTank outTank = tankAt0(invokeNoArg(ivRegenMte, "getExportFluids"));
            if (inTank.getFluidAmount() < 20_000) {
                ProbeCommon.setTankFluid(inTank, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantHot", 60_000));
            }
            if (outTank.getFluidAmount() > 40_000) {
                ProbeCommon.setTankFluid(outTank, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantCold", 4_000));
            }
        }
        if (vfEnergyHatch != null) topUpEnergy(vfEnergyHatch);
        if (vfImportBus != null) {
            ensureBusSlot0(vfImportBus, queryHotSiliconIngot(64));
            clearExportBus(vfExportBus);
        }
        if (vfVerified && vfColdModule != null) {
            net.minecraftforge.fluids.IFluidTank cold = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getColdTank");
            net.minecraftforge.fluids.IFluidTank hot = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getHotTank");
            if (cold.getFluidAmount() < 6_000) {
                ProbeCommon.setTankFluid(cold, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantCold", 24_000));
            }
            if (hot.getFluidAmount() > 30_000) {
                ProbeCommon.setTankFluid(hot, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantHot", 4_000));
            }
        }
    }

    private void stepEvRegenAssertions() throws Exception {
        net.minecraftforge.fluids.IFluidTank outTank = tankAt0(invokeNoArg(evRegenMte, "getExportFluids"));
        int coldOut = outTank.getFluidAmount();
        if (coldOut < 500) return;
        int batches = coldOut / 500;
        long spent = evInitialEnergy - getEnergyStored(evRegenMte);
        Object condenser = invokeNoArg(evRegenMte, "getCondenser");
        long produced = (Long) invokeNoArg(condenser, "getCumulativeProducedHu");
        long debt = (Long) invokeNoArg(condenser, "getHeatStored");
        long cap = (Long) invokeNoArg(condenser, "getHeatCapacity");
        int tempK = (Integer) invokeNoArg(condenser, "getTemperature");
        if (coldOut % 500 != 0 || spent != 400L * batches || produced != 900L * batches
                || cap != 5_000L || tempK != 363 || debt <= 0L) {
            throw new IllegalStateException("EV regenerator mismatch: coldOut=" + coldOut + " spent=" + spent
                    + " produced=" + produced + " cap=" + cap + " tempK=" + tempK + " debt=" + debt);
        }
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object tag = nbtCls.getConstructor().newInstance();
        evRegenMte.getClass().getMethod("writeItemStackData", nbtCls).invoke(evRegenMte, tag);
        long savedDebt = (Long) nbtCls.getMethod("func_74763_f", String.class).invoke(tag, "CondenserHeatHu");
        if (savedDebt != debt) {
            throw new IllegalStateException("EV CondenserHeatHu mismatch: saved=" + savedDebt + " expected=" + debt);
        }
        Object fresh = evRegenMte.getClass().getMethod("createMetaTileEntity",
                Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")).invoke(evRegenMte, (Object) null);
        fresh.getClass().getMethod("initFromItemStackData", nbtCls).invoke(fresh, tag);
        long restoredDebt = (Long) invokeNoArg(invokeNoArg(fresh, "getCondenser"), "getHeatStored");
        if (restoredDebt != debt) {
            throw new IllegalStateException("EV break/replace heat debt mismatch: " + restoredDebt + " != " + debt);
        }
        evRegenVerified = true;
        LOGGER.info("GTQT_P31_EV_REGEN_OK batches=" + batches + " workPerBatch=400 heatPerBatch=900 cap=5000 debt=" + debt);
    }

    private void stepIvRegenAndRadiatorAssertions() throws Exception {
        Object condenser = invokeNoArg(ivRegenMte, "getCondenser");
        long batches = (Long) invokeNoArg(condenser, "getCumulativeCompletedBatches");
        long exported = (Long) invokeNoArg(condenser, "getLastExportedHu");
        long cap = (Long) invokeNoArg(condenser, "getHeatCapacity");
        long dissipated = (Long) invokeNoArg(radiatorMte, "getLastTickDissipatedHeat");
        if (cap != 20_000L) {
            throw new IllegalStateException("Expected IV condenser capacity 20000 HU, got " + cap);
        }
        if (batches >= 5 && exported == 3_600L && dissipated >= 3_550L) {
            ivRadiatorActiveTicks++;
            if (ivRadiatorActiveTicks >= 5) {
                long stored = (Long) invokeNoArg(condenser, "getHeatStored");
                if (stored != 0L) {
                    throw new IllegalStateException("IV condenser should stay drained at 3600 HU/t, stored=" + stored);
                }
                ivRadiatorVerified = true;
                LOGGER.info("GTQT_P31_IV_REGEN_RADIATOR_OK batches=" + batches + " exportedHu=" + exported
                        + " radiatorDissipatedHu=" + dissipated + " maxRate=4320 tier=3");
            }
        }
    }

    private void stepVfColdLedgerAssertions() throws Exception {
        vfSubTicks++;
        net.minecraftforge.fluids.IFluidTank cold = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getColdTank");
        net.minecraftforge.fluids.IFluidTank hot = (net.minecraftforge.fluids.IFluidTank) invokeNoArg(vfColdModule, "getHotTank");
        if (vfStage == 0) {
            if (!(Boolean) invokeNoArg(vfController, "isActive")) return;
            ProbeCommon.setTankFluid(cold, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantCold", 4_000));
            ProbeCommon.setTankFluid(hot, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantHot", 63_976));
            ProbeCommon.setWorkingEnabled((gregtech.api.capability.IControllable) vfColdModule, true);
            vfStage = 1;
            vfSubTicks = 0;
        } else if (vfStage == 1) {
            long credit = (Long) invokeNoArg(vfColdModule, "getLastCreditEu");
            int prepaid = (Integer) invokeNoArg(vfColdModule, "getPrepaidColdLiters");
            int pending = (Integer) invokeNoArg(vfColdModule, "getPendingHotReturnLiters");
            if (hot.getFluidAmount() == 64_000) {
                if (cold.getFluidAmount() != 3_976 || credit != 24L || prepaid != 0 || pending != 0) {
                    throw new IllegalStateException("64kL partial settlement mismatch: cold=" + cold.getFluidAmount()
                            + " hot=" + hot.getFluidAmount() + " credit=" + credit
                            + " prepaid=" + prepaid + " pending=" + pending);
                }
                vfStage = 2;
                vfSubTicks = 0;
            } else if (vfSubTicks > 20) {
                throw new IllegalStateException("64kL partial settlement never settled: hot=" + hot.getFluidAmount()
                        + " status=" + invokeNoArg(vfColdModule, "getStatus"));
            }
        } else if (vfStage == 2 && vfSubTicks >= 3) {
            String status = String.valueOf(invokeNoArg(vfColdModule, "getStatus"));
            long credit = (Long) invokeNoArg(vfColdModule, "getLastCreditEu");
            if (!"HOT_OUTPUT_FULL".equals(status) || credit != 0L) {
                throw new IllegalStateException("Expected HOT_OUTPUT_FULL at 64,000 L, got status=" + status + " credit=" + credit);
            }
            ProbeCommon.setTankFluid(cold, (net.minecraftforge.fluids.FluidStack) queryGtqtFluid("L2RefrigerantCold", 24_000));
            ProbeCommon.setTankFluid(hot, null);
            vfStage = 3;
            vfSubTicks = 0;
            batchTicksChecked = 0;
            sawBatchedLedger = false;
        } else if (vfStage == 3) {
            int coldAmt = cold.getFluidAmount();
            int hotAmt = hot.getFluidAmount();
            int prepaid = (Integer) invokeNoArg(vfColdModule, "getPrepaidColdLiters");
            int pending = (Integer) invokeNoArg(vfColdModule, "getPendingHotReturnLiters");
            int total = coldAmt + prepaid + pending + hotAmt;
            if (total != 24_000) {
                throw new IllegalStateException("Prepaid ledger mass conservation broken: cold=" + coldAmt
                        + " prepaid=" + prepaid + " pending=" + pending + " hot=" + hotAmt + " total=" + total);
            }
            if (prepaid > 0 || pending > 0) {
                sawBatchedLedger = true;
                Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
                Object tag = nbtCls.getConstructor().newInstance();
                vfColdModule.getClass().getMethod("writeItemStackData", nbtCls).invoke(vfColdModule, tag);
                if ((Integer) invokeNoArg(vfColdModule, "getPrepaidColdLiters") != prepaid
                        || (Integer) invokeNoArg(vfColdModule, "getPendingHotReturnLiters") != pending) {
                    throw new IllegalStateException("writeItemStackData mutated live prepaid ledger");
                }
            }
            batchTicksChecked++;
            if (batchTicksChecked >= 12 && hotAmt > 0 && sawBatchedLedger) {
                long credit = (Long) invokeNoArg(vfColdModule, "getLastCreditEu");
                String status = String.valueOf(invokeNoArg(vfColdModule, "getStatus"));
                if (!"ACTIVE".equals(status) || credit <= 0L) {
                    throw new IllegalStateException("842 not ACTIVE after batched cycle: status=" + status + " credit=" + credit);
                }
                vfVerified = true;
                LOGGER.info("GTQT_P31_COLD_LEDGER_OK capacity=64000 partialCredit=24 batchedSeen=true totalConserved=24000 hotReturned="
                        + hotAmt + " creditEu=" + credit);
            } else if (batchTicksChecked > 40) {
                throw new IllegalStateException("Timed out verifying 5-tick batching: sawBatched=" + sawBatchedLedger
                        + " hotAmt=" + hotAmt + " prepaid=" + prepaid + " pending=" + pending);
            }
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
            openMui2Gui(player, ivRegenMte);
        } else if (serverGuiStage == 1) {
            serverGuiStage = 2;
            openMui2Gui(player, radiatorMte);
        } else if (serverGuiStage == 2) {
            serverGuiStage = 3;
            openMui2Gui(player, vfColdModule);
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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p31 user=" + player.getClass().getMethod("func_70005_c_").invoke(player));
                }
                clientStage = 1;
                stageTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.p31.screenshots", "screenshots"));

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 500) throw new IllegalStateException("Timed out waiting for IV Regenerator GUI");
                    return;
                }
                if (stageTicks < 25) return;
                if (ProbeCommon.syncedValue(mui, "networkHeat") == null) {
                    throw new IllegalStateException("Missing networkHeat sync value on IV Regenerator GUI");
                }
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P31",
                        new File(shotDir, "01_l2_regenerator_iv_mui2.png"), null, s -> true)) {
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
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for HeatRadiator GUI");
                    return;
                }
                if (stageTicks < 25) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P31",
                        new File(shotDir, "02_heat_radiator_tungstensteel_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 3;
                stageTicks = 0;
                return;
            }

            if (clientStage == 3) {
                Object mui = currentModularScreen();
                if (mui == null) {
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for 842 GUI");
                    return;
                }
                if (stageTicks < 25) return;
                if (ProbeCommon.syncedValue(mui, "exchange_credit") == null
                        || ProbeCommon.syncedValue(mui, "exchange_prepaid") == null
                        || ProbeCommon.syncedValue(mui, "exchange_pending") == null) {
                    throw new IllegalStateException("Missing P3.1 sync values on 842 GUI");
                }
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P31",
                        new File(shotDir, "03_external_cold_exchange_64kl_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                closeGui(mc);
                verifyGuideQtAutoUpdateAndValidation();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/refrigeration");
                clientStage = 4;
                stageTicks = 0;
                return;
            }

            if (clientStage == 4) {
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
                if (!captureAnyGuiScreenshot("GTQT_P31",
                        new File(shotDir, "04_guideqt_p31_refrigeration.png"), guideScreenCls)) {
                    failClient("Screenshot 04 failed");
                    return;
                }
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientStage = 5;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage == 5) {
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
            LOGGER.error("GTQT_P31_CLIENT_FAILED error=" + t, t);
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
        LOGGER.info("GTQT_P31_GUIDEQT_OK pages=" + EXPECTED_GUIDEQT_PAGES.length + " warnings=0 autoUpdatePreserved=true");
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
        LOGGER.error("GTQT_P31_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Enum<?> enumVal(Class<?> enumCls, String name) {
        return Enum.valueOf((Class<Enum>) enumCls, name);
    }

    private static net.minecraftforge.fluids.IFluidTank tankAt0(Object tankList) throws Exception {
        return (net.minecraftforge.fluids.IFluidTank) tankList.getClass().getMethod("getTankAt", int.class).invoke(tankList, 0);
    }

    private static void setTank0(Object tankList, Object fluidStack) throws Exception {
        ProbeCommon.setTankFluid(tankAt0(tankList), (net.minecraftforge.fluids.FluidStack) fluidStack);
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
