package gtqtdev.phase2d1probe;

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

@Mod(modid = "gtqtphase2d1thermalpressureprobe", version = "1", acceptableRemoteVersions = "*")
public final class Phase2D1ThermalPressureProbe {

    private static final Logger LOGGER = LogManager.getLogger("gtqtphase2d1thermalpressureprobe");
    private static final String USER = "Pack19Probe";
    private static final int GUI_TIMEOUT_TICKS = 1300;

    private static final String[] SCREENSHOT_NAMES = {
            "01_external_heat_exchange_ebf_active_mui2.png",
            "02_external_cold_exchange_mega_vf_active_mui2.png",
            "03_external_cold_exchange_hot_full_mui2.png"
    };

    private boolean enabled;
    private boolean loadComplete;

    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private int serverTicksAfterRig;
    private int serverGuiStage;
    private boolean serverSummaryPrinted;

    private Object ebfController;
    private Object ebfEnergyHatch;
    private Object ebfImportBus;
    private Object ebfExportBus;
    private List<Object> ebfTargetInputs;
    private int ebfTargetCircuit = -1;
    private Object ebfMufflerPosAbove;
    private Object ebfHeatModulePrimary;
    private Object ebfHeatModuleCompeting;
    private int ebfInitialBlastTemp;
    private int ebfStage;
    private int ebfSubTicks;
    private long ebfRecordedCredit;
    private long ebfRecordedPaid;
    private boolean ebfVerified;

    private Object vfController;
    private Object vfEnergyHatch;
    private Object vfImportBus;
    private Object vfExportBus;
    private Object vfColdModule;
    private int vfStage;
    private int vfSubTicks;
    private int vfColdBeforeFull;
    private long vfRecordedCredit;
    private boolean vfVerified;

    private Object megaVfController;
    private Object megaVfLaserHatch;
    private Object megaVfImportBus;
    private Object megaVfExportBus;
    private Object megaVfFluidImportHatch;
    private Object megaVfFluidExportHatch;
    private Object megaVfColdModule;
    private Object megaVfMapCheckController;
    private Object megaVfMapCheckModule;
    private int megaStage;
    private int megaSubTicks;
    private long megaRecordedCredit;
    private boolean megaVerified;

    private boolean clientFinished;
    private boolean clientConnectAttempted;
    private int clientMenuTicksBeforeConnect;
    private boolean clientReturningToMenu;
    private Object clientClosingNetwork;
    private int clientClosedTicks;
    private int clientMenuTicks;
    private int clientValidChunkTicks;

    private int clientGuiStageCompleted;
    private Object clientMegaVfColdPos;
    private Object clientVfColdPos;
    private int clientStageTicks;
    private boolean clientStageCaptured;
    private String pendingScreenshotName;
    private int pendingScreenshotStage = -1;
    private int capturedScreenshots;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        this.enabled = Boolean.getBoolean("gtqt.phase2d1.probe");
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
        LOGGER.error("GTQT_PHASE2D1_SERVER_RIG_FAILED tick=" + serverTicksAfterRig + " error="
                + t.getClass().getName() + ":" + t.getMessage(), t);
    }

    private void verifyRegistryAndRecipes() throws Exception {
        Class<?> coreMteHolder = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object heatSample = coreMteHolder.getField("EXTERNAL_HEAT_EXCHANGE_MODULE").get(null);
        Object coldSample = coreMteHolder.getField("EXTERNAL_COLD_EXCHANGE_MODULE").get(null);
        if (heatSample == null || coldSample == null) {
            throw new IllegalStateException("Phase 2D-1 MTE fields are null");
        }
        Object heatStack = invokeNoArg(heatSample, "getStackForm");
        Object coldStack = invokeNoArg(coldSample, "getStackForm");
        int heatId = (Integer) heatStack.getClass().getMethod("func_77960_j").invoke(heatStack);
        int coldId = (Integer) coldStack.getClass().getMethod("func_77960_j").invoke(coldStack);
        if (heatId != 841 || coldId != 842) {
            throw new IllegalStateException("Unexpected Phase 2D-1 MTE IDs: heat=" + heatId + " cold=" + coldId);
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
        if (getById.invoke(mteRegistry, 843) != null) {
            throw new IllegalStateException("Adjacent MTE ID 843 should remain free");
        }

        assertCraftingRecipeExists(heatStack, "EXTERNAL_HEAT_EXCHANGE_MODULE");
        assertCraftingRecipeExists(coldStack, "EXTERNAL_COLD_EXCHANGE_MODULE");
        assertNonCoverableInset(heatSample, "EXTERNAL_HEAT_EXCHANGE_MODULE");
        assertNonCoverableInset(coldSample, "EXTERNAL_COLD_EXCHANGE_MODULE");

        LOGGER.info("GTQT_PHASE2D1_REGISTRY_RECIPES_OK heatId=" + heatId + " coldId=" + coldId
                + " nonCoverableInset=true");
    }

    private static void assertNonCoverableInset(Object sampleMte, String label) throws Exception {
        boolean opaque = (Boolean) invokeNoArg(sampleMte, "isOpaqueCube");
        boolean acceptsCovers = (Boolean) invokeNoArg(sampleMte, "acceptsCovers");
        if (opaque || acceptsCovers) {
            throw new IllegalStateException(label + " must be non-opaque and reject covers");
        }
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object[] facings = enumFacingCls.getEnumConstants();
        Method canPlaceCover = sampleMte.getClass().getMethod("canPlaceCoverOnSide", enumFacingCls);
        for (Object face : facings) {
            if ((Boolean) canPlaceCover.invoke(sampleMte, face)) {
                throw new IllegalStateException(label + " unexpectedly allowed cover on " + face);
            }
        }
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
        if (ebfEnergyHatch != null) {
            topUpSingleblockEnergy(ebfEnergyHatch, 32_768L);
        }
        if (ebfImportBus != null && ebfTargetInputs != null) {
            ensureBusInputList(ebfImportBus, ebfTargetInputs, ebfTargetCircuit);
            clearExportBus(ebfExportBus);
        }
        if (ebfHeatModulePrimary != null) {
            Object receiver = invokeNoArg(ebfHeatModulePrimary, "getHeatReceiver");
            long stored = (Long) invokeNoArg(receiver, "getHeatStored");
            if (stored < 24_000L) {
                receiver.getClass().getMethod("setHeatStored", long.class).invoke(receiver, 24_000L);
            }
        }
        if (ebfHeatModuleCompeting != null && (Boolean) invokeNoArg(ebfHeatModuleCompeting, "isValid")) {
            Object receiver = invokeNoArg(ebfHeatModuleCompeting, "getHeatReceiver");
            long stored = (Long) invokeNoArg(receiver, "getHeatStored");
            if (stored < 24_000L) {
                receiver.getClass().getMethod("setHeatStored", long.class).invoke(receiver, 24_000L);
            }
        }

        if (vfEnergyHatch != null) {
            topUpSingleblockEnergy(vfEnergyHatch, 32_768L);
        }
        if (vfImportBus != null) {
            ensureBusInputs(vfImportBus, queryHotIngotStack("Silicon", 64), null);
            clearExportBus(vfExportBus);
        }

        if (megaVfLaserHatch != null) {
            topUpLaserHatch(megaVfLaserHatch, 16_000_000L);
        }
        if (megaVfImportBus != null) {
            ensureBusInputs(megaVfImportBus, queryHotIngotStack("Silicon", 64), null);
            if (megaStage < 2) {
                clearExportBus(megaVfExportBus);
            }
        }
        if (megaVfColdModule != null && serverGuiStage >= 1) {
            Object coldTank = invokeNoArg(megaVfColdModule, "getColdTank");
            Object hotTank = invokeNoArg(megaVfColdModule, "getHotTank");
            int coldAmt = (Integer) invokeNoArg(coldTank, "getFluidAmount");
            int hotAmt = (Integer) invokeNoArg(hotTank, "getFluidAmount");
            if (coldAmt < 6_000 || hotAmt > 10_000) {
                setTankFluid(coldTank, queryGtqtFluid("L2RefrigerantCold", 8_000));
                setTankFluid(hotTank, queryGtqtFluid("L2RefrigerantHot", 2_000));
            }
        }
    }

    private void buildServerTestRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(getField(player, "field_70165_t", "posX").getDouble(player));
        int baseY = Math.max(12, (int) Math.floor(getField(player, "field_70163_u", "posY").getDouble(player)));
        int pz = (int) Math.floor(getField(player, "field_70161_v", "posZ").getDouble(player));

        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object north = enumFacingCls.getField("NORTH").get(null);
        Object south = enumFacingCls.getField("SOUTH").get(null);
        Object east = enumFacingCls.getField("EAST").get(null);
        Object west = enumFacingCls.getField("WEST").get(null);
        Object up = enumFacingCls.getField("UP").get(null);

        Class<?> gtMteHolder = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMteHolder = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");

        Object ebfSample = gtMteHolder.getField("ELECTRIC_BLAST_FURNACE").get(null);
        Object vfSample = gtMteHolder.getField("VACUUM_FREEZER").get(null);
        Object megaVfSample = gtMteHolder.getField("MEGA_VACUUM_FREEZER").get(null);
        Object autoMaintSample = gtMteHolder.getField("AUTO_MAINTENANCE_HATCH").get(null);
        Object[] energyHatches = (Object[]) gtMteHolder.getField("ENERGY_INPUT_HATCH").get(null);
        Object[] laserHatches256 = (Object[]) gtMteHolder.getField("LASER_INPUT_HATCH_256").get(null);
        Object[] itemImportBuses = (Object[]) gtMteHolder.getField("ITEM_IMPORT_BUS").get(null);
        Object[] itemExportBuses = (Object[]) gtMteHolder.getField("ITEM_EXPORT_BUS").get(null);
        Object[] fluidImportHatches = (Object[]) gtMteHolder.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidExportHatches = (Object[]) gtMteHolder.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] mufflerHatches = (Object[]) gtMteHolder.getField("MUFFLER_HATCH").get(null);
        Object[] parallelHatches = (Object[]) gtMteHolder.getField("PARALLEL_HATCH").get(null);

        Object heatModSample = coreMteHolder.getField("EXTERNAL_HEAT_EXCHANGE_MODULE").get(null);
        Object coldModSample = coreMteHolder.getField("EXTERNAL_COLD_EXCHANGE_MODULE").get(null);

        // Rig 1: EBF + primary 841 (front) + competing 841 (below)
        int ex = px - 24;
        int ez = pz - 12;
        ebfController = placeMetaTileEntity(world, newBlockPos(ex, baseY, ez), ebfSample, north);
        creativeAutoBuildMultiblock(player, ebfController, Collections.emptyMap());
        Object invarState = Class.forName("gregtech.common.metatileentities.multi.electric.MetaTileEntityElectricBlastFurnace")
                .getMethod("getCasingState").invoke(null);
        resetRingToCasing(world, ex, baseY, ez, invarState, true);
        resetRingToCasing(world, ex, baseY + 3, ez, invarState, false);
        placeMetaTileEntity(world, newBlockPos(ex - 1, baseY, ez + 2), autoMaintSample, south);
        ebfEnergyHatch = placeMetaTileEntity(world, newBlockPos(ex + 1, baseY, ez + 2), energyHatches[3], south);
        ebfImportBus = placeMetaTileEntity(world, newBlockPos(ex - 1, baseY, ez + 1), itemImportBuses[3], west);
        ebfExportBus = placeMetaTileEntity(world, newBlockPos(ex + 1, baseY, ez + 1), itemExportBuses[3], east);
        placeMetaTileEntity(world, newBlockPos(ex, baseY + 3, ez + 1), mufflerHatches[1], up);
        ebfMufflerPosAbove = newBlockPos(ex, baseY + 4, ez + 1);
        setWorldBlockState(world, ebfMufflerPosAbove, queryAirState());
        ebfController.getClass().getMethod("checkStructurePattern").invoke(ebfController);
        assertStructureFormed(ebfController, "EBF_RIG");
        ebfInitialBlastTemp = (Integer) invokeNoArg(ebfController, "getCurrentTemperature");
        if (ebfInitialBlastTemp < 1700) {
            throw new IllegalStateException("Expected EBF temperature >= 1700 K, got " + ebfInitialBlastTemp);
        }
        selectLiveBlastRecipeInputs(ebfInitialBlastTemp);
        ensureBusInputList(ebfImportBus, ebfTargetInputs, ebfTargetCircuit);
        invokeNoArg(invokeNoArg(ebfController, "getRecipeMapWorkable"), "forceRecipeRecheck");
        ebfHeatModulePrimary = placeMetaTileEntity(world, newBlockPos(ex, baseY, ez - 1), heatModSample, north);
        if ((Boolean) invokeNoArg(ebfHeatModulePrimary, "isWorkingEnabled")
                || !"OFF".equals(invokeNoArg(ebfHeatModulePrimary, "getStatus").toString())) {
            throw new IllegalStateException("Newly placed 841 must default to disabled (Status.OFF)");
        }

        // Rig 2: VacuumFreezer + 842 (front)
        int vx = px - 14;
        int vz = pz - 12;
        vfController = placeMetaTileEntity(world, newBlockPos(vx, baseY + 1, vz), vfSample, north);
        creativeAutoBuildMultiblock(player, vfController, Collections.emptyMap());
        Object frostState = Class.forName("gregtech.common.metatileentities.multi.electric.MetaTileEntityVacuumFreezer")
                .getMethod("getCasingState").invoke(null);
        resetCubeShellToCasing(world, vx, baseY + 1, vz, frostState);
        placeMetaTileEntity(world, newBlockPos(vx - 1, baseY, vz + 2), autoMaintSample, south);
        vfEnergyHatch = placeMetaTileEntity(world, newBlockPos(vx + 1, baseY, vz + 2), energyHatches[3], south);
        vfImportBus = placeMetaTileEntity(world, newBlockPos(vx - 1, baseY + 1, vz + 1), itemImportBuses[3], west);
        vfExportBus = placeMetaTileEntity(world, newBlockPos(vx + 1, baseY + 1, vz + 1), itemExportBuses[3], east);
        placeMetaTileEntity(world, newBlockPos(vx, baseY + 2, vz + 1), mufflerHatches[1], up);
        setWorldBlockState(world, newBlockPos(vx, baseY + 3, vz + 1), queryAirState());
        vfController.getClass().getMethod("checkStructurePattern").invoke(vfController);
        assertStructureFormed(vfController, "VACUUM_FREEZER_RIG");
        vfColdModule = placeMetaTileEntity(world, newBlockPos(vx, baseY + 1, vz - 1), coldModSample, north);
        if ((Boolean) invokeNoArg(vfColdModule, "isWorkingEnabled")
                || !"OFF".equals(invokeNoArg(vfColdModule, "getStatus").toString())) {
            throw new IllegalStateException("Newly placed 842 must default to disabled (Status.OFF)");
        }
        setTankFluid(invokeNoArg(vfColdModule, "getColdTank"), queryGtqtFluid("L2RefrigerantCold", 4_000));
        setTankFluid(invokeNoArg(vfColdModule, "getHotTank"), null);

        // Rig 3: Laser-powered MegaVacuumFreezer + 842 + VOID_FLUIDS test
        int mx = px + 2;
        int mz = pz - 12;
        megaVfController = placeMetaTileEntity(world, newBlockPos(mx, baseY + 1, mz), megaVfSample, north);
        creativeAutoBuildMultiblock(player, megaVfController, Collections.emptyMap());
        upgradeAutoBuiltMegaVf(world, megaVfController, mx, baseY + 1, mz, north,
                laserHatches256[0], parallelHatches[0], itemImportBuses[3], itemExportBuses[3],
                fluidImportHatches[3], fluidExportHatches[1]);
        assertStructureFormed(megaVfController, "MEGA_VACUUM_FREEZER_LASER_RIG");
        Object megaWorkable = invokeNoArg(megaVfController, "getRecipeMapWorkable");
        megaWorkable.getClass().getMethod("setUserOverclockTier", int.class).invoke(megaWorkable, 3);
        if (!(Boolean) invokeNoArg(megaWorkable, "usesParallelScheduler")) {
            throw new IllegalStateException("Expected MegaVacuumFreezer with PARALLEL_HATCH[0] to use parallel scheduler");
        }
        megaVfColdModule = placeMetaTileEntity(world, newBlockPos(mx, baseY + 1, mz - 1), coldModSample, north);
        setTankFluid(invokeNoArg(megaVfColdModule, "getColdTank"), queryGtqtFluid("L2RefrigerantCold", 8_000));
        setTankFluid(invokeNoArg(megaVfColdModule, "getHotTank"), null);

        // Rig 4: Secondary MegaVacuumFreezer switched to non-vacuum RecipeMap (WRONG_MAP verification)
        int mx2 = px + 20;
        int mz2 = pz - 12;
        megaVfMapCheckController = placeMetaTileEntity(world, newBlockPos(mx2, baseY + 1, mz2), megaVfSample, north);
        creativeAutoBuildMultiblock(player, megaVfMapCheckController, Collections.emptyMap());
        replaceMaintenanceWithAuto(world, megaVfMapCheckController);
        megaVfMapCheckController.getClass().getMethod("setRecipeMapIndex", int.class)
                .invoke(megaVfMapCheckController, 2);
        megaVfMapCheckModule = placeMetaTileEntity(world, newBlockPos(mx2, baseY + 1, mz2 - 1), coldModSample, north);
        setControllableEnabled(megaVfMapCheckModule, true);
        String wrongMapStatus = invokeNoArg(megaVfMapCheckModule, "getStatus").toString();
        if (!"WRONG_MAP".equals(wrongMapStatus)) {
            throw new IllegalStateException("Expected Status.WRONG_MAP on MegaVacuumFreezer map index 2, got "
                    + wrongMapStatus);
        }

        LOGGER.info("GTQT_PHASE2D1_RIG_BUILT ebfTemp=" + ebfInitialBlastTemp + " wrongMapCheck=" + wrongMapStatus);
    }

    private void upgradeAutoBuiltMegaVf(Object world, Object controller, int cx, int cy, int cz, Object front,
                                        Object laserSample, Object parallelSample,
                                        Object importBusSample, Object exportBusSample,
                                        Object fluidInSample, Object fluidOutSample) throws Exception {
        assertStructureFormed(controller, "MEGA_VF_INITIAL_AUTOBUILD");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Method getAbilities = controller.getClass().getMethod("getAbilities", abilityCls);

        Object frostCasingState = Class.forName(
                "gregtech.common.metatileentities.multi.electric.MetaTileEntityMegaVacuumFreezer")
                .getMethod("getCasingState").invoke(null);

        Set<Object> protectedPartMtes = new HashSet<>();
        for (Object maint : (List<?>) getAbilities.invoke(controller, abilityCls.getField("MAINTENANCE_HATCH").get(null))) {
            protectedPartMtes.add(resolveAbilityOwnerMte(controller, maint));
        }
        for (Object muffler : (List<?>) getAbilities.invoke(controller, abilityCls.getField("MUFFLER_HATCH").get(null))) {
            protectedPartMtes.add(resolveAbilityOwnerMte(controller, muffler));
        }

        List<Object> reusablePositions = new ArrayList<>();
        List<Object> reusableFacings = new ArrayList<>();
        Collection<?> currentParts = (Collection<?>) invokeNoArg(controller, "getMultiblockParts");
        for (Object part : new ArrayList<Object>(currentParts)) {
            Object partMte = resolveAbilityOwnerMte(controller, part);
            if (partMte == null || partMte == controller || protectedPartMtes.contains(partMte)) {
                continue;
            }
            reusablePositions.add(invokeNoArg(partMte, "getPos"));
            reusableFacings.add(invokeNoArg(partMte, "getFrontFacing"));
        }
        for (Object pos : reusablePositions) {
            setWorldBlockState(world, pos, frostCasingState);
        }

        if (reusablePositions.size() < 6) {
            Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
            Method getBlockState = world.getClass().getMethod("func_180495_p", blockPosCls);
            for (int dx = -2; dx <= 2 && reusablePositions.size() < 6; dx++) {
                for (int dy = -1; dy <= 0 && reusablePositions.size() < 6; dy++) {
                    if (dx == 0 && dy == 0) continue;
                    Object pos = newBlockPos(cx + dx, cy + dy, cz);
                    if (frostCasingState.equals(getBlockState.invoke(world, pos))) {
                        reusablePositions.add(pos);
                        reusableFacings.add(front);
                    }
                }
            }
        }
        if (reusablePositions.size() < 6) {
            throw new IllegalStateException("Expected >= 6 reusable hatch slots on MegaVF, got "
                    + reusablePositions.size());
        }

        megaVfLaserHatch = placeMetaTileEntity(world, reusablePositions.get(0), laserSample, reusableFacings.get(0));
        placeMetaTileEntity(world, reusablePositions.get(1), parallelSample, reusableFacings.get(1));
        megaVfImportBus = placeMetaTileEntity(world, reusablePositions.get(2), importBusSample, reusableFacings.get(2));
        megaVfExportBus = placeMetaTileEntity(world, reusablePositions.get(3), exportBusSample, reusableFacings.get(3));
        megaVfFluidImportHatch = placeMetaTileEntity(world, reusablePositions.get(4), fluidInSample, reusableFacings.get(4));
        megaVfFluidExportHatch = placeMetaTileEntity(world, reusablePositions.get(5), fluidOutSample, reusableFacings.get(5));

        for (Object muffler : (List<?>) getAbilities.invoke(controller, abilityCls.getField("MUFFLER_HATCH").get(null))) {
            Object mufflerMte = resolveAbilityOwnerMte(controller, muffler);
            Object mPos = invokeNoArg(mufflerMte, "getPos");
            Object airFace = findOpenAirFacing(world, mPos, null);
            if (airFace != null) {
                Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
                mufflerMte.getClass().getMethod("setFrontFacing", enumFacingCls).invoke(mufflerMte, airFace);
            }
        }

        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
        replaceMaintenanceWithAuto(world, controller);
    }

    private static Object placeExteriorHatch(Object world, Object pos, Object sample, Object fallbackFront)
            throws Exception {
        Object airFace = findOpenAirFacing(world, pos, fallbackFront);
        return placeMetaTileEntity(world, pos, sample, airFace != null ? airFace : fallbackFront);
    }

    private static Object findOpenAirFacing(Object world, Object pos, Object preferred) throws Exception {
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Method offset = blockPosCls.getMethod("func_177972_a", enumFacingCls);
        Method isAir = world.getClass().getMethod("func_175623_d", blockPosCls);
        if (preferred != null && (Boolean) isAir.invoke(world, offset.invoke(pos, preferred))) {
            return preferred;
        }
        for (Object face : enumFacingCls.getEnumConstants()) {
            if ((Boolean) isAir.invoke(world, offset.invoke(pos, face))) {
                return face;
            }
        }
        return null;
    }

    private static void replaceMaintenanceWithAuto(Object world, Object controller) throws Exception {
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object autoMaintSample = Class.forName("gregtech.common.metatileentities.MetaTileEntities")
                .getField("AUTO_MAINTENANCE_HATCH").get(null);
        List<?> maintList = (List<?>) controller.getClass().getMethod("getAbilities", abilityCls)
                .invoke(controller, abilityCls.getField("MAINTENANCE_HATCH").get(null));
        for (Object maint : new ArrayList<Object>(maintList)) {
            Object maintMte = resolveAbilityOwnerMte(controller, maint);
            Object pos = invokeNoArg(maintMte, "getPos");
            Object face = invokeNoArg(maintMte, "getFrontFacing");
            placeMetaTileEntity(world, pos, autoMaintSample, face);
        }
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
    }

    private static Object resolveAbilityOwnerMte(Object controller, Object ability) throws Exception {
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        if (mteCls.isInstance(ability)) {
            return ability;
        }
        for (Method m : controller.getClass().getMethods()) {
            if ("getAbilityOwner".equals(m.getName()) && m.getParameterCount() == 1) {
                Object owner = m.invoke(controller, ability);
                if (owner != null) return owner;
            }
        }
        return invokeNoArg(ability, "getMetaTileEntity");
    }

    private void stepServerAssertions(Object world, Object player) throws Exception {
        if (!ebfVerified) {
            stepEbfAssertions(world);
        }
        if (!vfVerified) {
            stepVfAssertions();
        }
        if (!megaVerified) {
            stepMegaVfAssertions();
        }

        boolean allDone = ebfVerified && vfVerified && megaVerified;
        if (serverTicksAfterRig > 450 && !allDone) {
            throw new IllegalStateException("Timed out waiting for Phase 2D-1 ledgers: ebf=" + ebfVerified
                    + " vf=" + vfVerified + " megaVf=" + megaVerified
                    + " ebfStage=" + ebfStage + " vfStage=" + vfStage + " megaStage=" + megaStage);
        }

        if (allDone && !serverSummaryPrinted) {
            serverSummaryPrinted = true;
            LOGGER.info("GTQT_PHASE2D1_SERVER_RIG_OK tick=" + serverTicksAfterRig);
        }

        if (serverSummaryPrinted) {
            Object container = getField(player, "field_71070_bA", "openContainer").get(player);
            Object inventoryContainer = getField(player, "field_71069_bz", "inventoryContainer").get(player);
            boolean playerAtBaseContainer = container == null || container == inventoryContainer;
            if (playerAtBaseContainer && serverGuiStage < SCREENSHOT_NAMES.length) {
                serverGuiStage++;
                maintainRigSupplies();
                if (serverGuiStage == 1) {
                    openMui2Gui(player, ebfHeatModulePrimary);
                } else if (serverGuiStage == 2) {
                    openMui2Gui(player, megaVfColdModule);
                } else if (serverGuiStage == 3) {
                    openMui2Gui(player, vfColdModule);
                }
            } else if (playerAtBaseContainer && serverGuiStage == SCREENSHOT_NAMES.length) {
                serverGuiStage = SCREENSHOT_NAMES.length + 1;
                setControllableEnabled(ebfHeatModulePrimary, false);
                setControllableEnabled(vfColdModule, false);
                setControllableEnabled(megaVfColdModule, false);
            }
        }
    }

    private void stepEbfAssertions(Object world) throws Exception {
        ebfSubTicks++;
        int currentBlastTemp = (Integer) invokeNoArg(ebfController, "getCurrentTemperature");
        if (currentBlastTemp != ebfInitialBlastTemp) {
            throw new IllegalStateException("841 modified EBF coil temperature! expected=" + ebfInitialBlastTemp
                    + " actual=" + currentBlastTemp);
        }

        if (ebfStage == 0 && ebfSubTicks >= 25) {
            boolean hostActive = (Boolean) invokeNoArg(ebfController, "isActive");
            long creditWhileOff = (Long) invokeNoArg(ebfHeatModulePrimary, "getLastCreditEu");
            if (!hostActive || creditWhileOff != 0L) {
                throw new IllegalStateException("Baseline EBF with disabled 841 failed: hostActive=" + hostActive
                        + " creditWhileOff=" + creditWhileOff);
            }
            Object pos = invokeNoArg(ebfController, "getPos");
            int ex = (Integer) invokeNoArg(pos, "func_177958_n", "getX");
            int ey = (Integer) invokeNoArg(pos, "func_177956_o", "getY");
            int ez = (Integer) invokeNoArg(pos, "func_177952_p", "getZ");
            Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
            Object north = enumFacingCls.getField("NORTH").get(null);
            Object up = enumFacingCls.getField("UP").get(null);
            Object heatModSample = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities")
                    .getField("EXTERNAL_HEAT_EXCHANGE_MODULE").get(null);
            ebfHeatModuleCompeting = placeMetaTileEntity(world, newBlockPos(ex, ey - 1, ez), heatModSample, north);
            ebfHeatModuleCompeting.getClass().getMethod("setBindingFacing", enumFacingCls)
                    .invoke(ebfHeatModuleCompeting, up);
            Object compReceiver = invokeNoArg(ebfHeatModuleCompeting, "getHeatReceiver");
            compReceiver.getClass().getMethod("setHeatStored", long.class).invoke(compReceiver, 24_000L);
            setControllableEnabled(ebfHeatModuleCompeting, true);
            setControllableEnabled(ebfHeatModulePrimary, true);
            ebfStage = 1;
            ebfSubTicks = 0;
        } else if (ebfStage == 1 && ebfSubTicks >= 4) {
            String primaryStatus = invokeNoArg(ebfHeatModulePrimary, "getStatus").toString();
            String winnerStatus = invokeNoArg(ebfHeatModuleCompeting, "getStatus").toString();
            long primaryCredit = (Long) invokeNoArg(ebfHeatModulePrimary, "getLastCreditEu");
            long winnerCredit = (Long) invokeNoArg(ebfHeatModuleCompeting, "getLastCreditEu");
            if (!"CONFLICT".equals(primaryStatus) || primaryCredit != 0L
                    || !"ACTIVE".equals(winnerStatus) || winnerCredit <= 0L) {
                throw new IllegalStateException("Exclusive 1:1 lease failed: primary=" + primaryStatus + "/"
                        + primaryCredit + " winner=" + winnerStatus + "/" + winnerCredit);
            }
            Object compPos = invokeNoArg(ebfHeatModuleCompeting, "getPos");
            setWorldBlockState(world, compPos, queryAirState());
            ebfHeatModuleCompeting = null;
            ebfStage = 2;
            ebfSubTicks = 0;
        } else if (ebfStage == 2 && ebfSubTicks >= 4) {
            String status = invokeNoArg(ebfHeatModulePrimary, "getStatus").toString();
            long paid = (Long) invokeNoArg(ebfHeatModulePrimary, "getLastPaidEu");
            long credit = (Long) invokeNoArg(ebfHeatModulePrimary, "getLastCreditEu");
            if (!"ACTIVE".equals(status) || paid <= 0L || credit <= 0L || credit > paid / 5L) {
                throw new IllegalStateException("Primary 841 active exchange invalid: status=" + status
                        + " paid=" + paid + " credit=" + credit);
            }
            ebfRecordedPaid = paid;
            ebfRecordedCredit = credit;
            setWorldBlockState(world, ebfMufflerPosAbove, queryStoneState());
            ebfStage = 3;
            ebfSubTicks = 0;
        } else if (ebfStage == 3 && ebfSubTicks >= 25) {
            long creditBlocked = (Long) invokeNoArg(ebfHeatModulePrimary, "getLastCreditEu");
            if (creditBlocked != 0L) {
                throw new IllegalStateException("Obstructed EBF muffler must immediately yield 0 credit, got "
                        + creditBlocked);
            }
            setWorldBlockState(world, ebfMufflerPosAbove, queryAirState());
            ebfStage = 4;
            ebfSubTicks = 0;
        } else if (ebfStage == 4 && ebfSubTicks >= 25) {
            String status = invokeNoArg(ebfHeatModulePrimary, "getStatus").toString();
            long credit = (Long) invokeNoArg(ebfHeatModulePrimary, "getLastCreditEu");
            if (!"ACTIVE".equals(status) || credit <= 0L) {
                throw new IllegalStateException("841 did not resume after clearing muffler: status=" + status
                        + " credit=" + credit);
            }
            setControllableEnabled(ebfHeatModulePrimary, false);
            if (!"OFF".equals(invokeNoArg(ebfHeatModulePrimary, "getStatus").toString())
                    || (Long) invokeNoArg(ebfHeatModulePrimary, "getLastCreditEu") != 0L) {
                throw new IllegalStateException("Mid-batch disable did not immediately cancel 841 credit");
            }
            setControllableEnabled(ebfHeatModulePrimary, true);
            ebfStage = 5;
            ebfSubTicks = 0;
        } else if (ebfStage == 5 && ebfSubTicks >= 3) {
            String status = invokeNoArg(ebfHeatModulePrimary, "getStatus").toString();
            long credit = (Long) invokeNoArg(ebfHeatModulePrimary, "getLastCreditEu");
            if (!"ACTIVE".equals(status) || credit <= 0L) {
                throw new IllegalStateException("841 final active state not ready: status=" + status
                        + " credit=" + credit);
            }
            ebfVerified = true;
            LOGGER.info("GTQT_PHASE2D1_EBF_HEAT_EXCHANGE_OK paidEu=" + ebfRecordedPaid + " creditEu="
                    + ebfRecordedCredit + " blastTemp=" + currentBlastTemp + " mufflerAndLeaseGuarded=true");
        }
    }

    private void stepVfAssertions() throws Exception {
        vfSubTicks++;
        if (vfStage == 0 && vfSubTicks >= 25) {
            boolean hostActive = (Boolean) invokeNoArg(vfController, "isActive");
            if (!hostActive || (Long) invokeNoArg(vfColdModule, "getLastCreditEu") != 0L) {
                throw new IllegalStateException("Baseline VacuumFreezer with disabled 842 failed");
            }
            setControllableEnabled(vfColdModule, true);
            vfStage = 1;
            vfSubTicks = 0;
        } else if (vfStage == 1 && vfSubTicks >= 5) {
            String status = invokeNoArg(vfColdModule, "getStatus").toString();
            long paid = (Long) invokeNoArg(vfColdModule, "getLastPaidEu");
            long credit = (Long) invokeNoArg(vfColdModule, "getLastCreditEu");
            int coldAmt = (Integer) invokeNoArg(invokeNoArg(vfColdModule, "getColdTank"), "getFluidAmount");
            int hotAmt = (Integer) invokeNoArg(invokeNoArg(vfColdModule, "getHotTank"), "getFluidAmount");
            if (!"ACTIVE".equals(status) || credit <= 0L || credit > paid / 5L || coldAmt + hotAmt != 4_000
                    || hotAmt == 0) {
                throw new IllegalStateException("842 1:1 conservation failed on VacuumFreezer: status=" + status
                        + " paid=" + paid + " credit=" + credit + " cold=" + coldAmt + " hot=" + hotAmt);
            }
            vfRecordedCredit = credit;
            setTankFluid(invokeNoArg(vfColdModule, "getHotTank"), queryGtqtFluid("L2RefrigerantHot", 16_000));
            vfColdBeforeFull = (Integer) invokeNoArg(invokeNoArg(vfColdModule, "getColdTank"), "getFluidAmount");
            vfStage = 2;
            vfSubTicks = 0;
        } else if (vfStage == 2 && vfSubTicks >= 4) {
            String status = invokeNoArg(vfColdModule, "getStatus").toString();
            long credit = (Long) invokeNoArg(vfColdModule, "getLastCreditEu");
            int coldAfter = (Integer) invokeNoArg(invokeNoArg(vfColdModule, "getColdTank"), "getFluidAmount");
            boolean hostStillActive = (Boolean) invokeNoArg(vfController, "isActive");
            if (!"HOT_OUTPUT_FULL".equals(status) || credit != 0L || coldAfter != vfColdBeforeFull
                    || !hostStillActive) {
                throw new IllegalStateException("842 HOT_OUTPUT_FULL cutoff failed: status=" + status
                        + " credit=" + credit + " coldBefore=" + vfColdBeforeFull + " coldAfter=" + coldAfter
                        + " hostActive=" + hostStillActive);
            }
            vfVerified = true;
            LOGGER.info("GTQT_PHASE2D1_VF_COLD_EXCHANGE_OK creditEu=" + vfRecordedCredit
                    + " conservedTotalL=4000 hotOutputFullCutoff=true");
        }
    }

    private void stepMegaVfAssertions() throws Exception {
        megaSubTicks++;
        if (megaStage == 0 && megaSubTicks >= 25) {
            setControllableEnabled(megaVfColdModule, true);
            megaStage = 1;
            megaSubTicks = 0;
        } else if (megaStage == 1 && megaSubTicks >= 5) {
            String status = invokeNoArg(megaVfColdModule, "getStatus").toString();
            long paid = (Long) invokeNoArg(megaVfColdModule, "getLastPaidEu");
            long credit = (Long) invokeNoArg(megaVfColdModule, "getLastCreditEu");
            int coldAmt = (Integer) invokeNoArg(invokeNoArg(megaVfColdModule, "getColdTank"), "getFluidAmount");
            int hotAmt = (Integer) invokeNoArg(invokeNoArg(megaVfColdModule, "getHotTank"), "getFluidAmount");
            if (!"ACTIVE".equals(status) || credit <= 0L || credit > paid / 5L || coldAmt + hotAmt != 8_000) {
                throw new IllegalStateException("Laser MegaVacuumFreezer + 842 failed: status=" + status
                        + " paid=" + paid + " credit=" + credit + " cold=" + coldAmt + " hot=" + hotAmt);
            }
            megaRecordedCredit = credit;
            // Block item export bus with Stone while VOID_NONE (0) -> must report OUTPUT_BLOCKED
            fillExportBusWithStone(megaVfExportBus);
            megaStage = 2;
            megaSubTicks = 0;
        } else if (megaStage == 2 && megaSubTicks >= 3) {
            String blockedStatus = invokeNoArg(megaVfColdModule, "getStatus").toString();
            long blockedCredit = (Long) invokeNoArg(megaVfColdModule, "getLastCreditEu");
            if (!"OUTPUT_BLOCKED".equals(blockedStatus) || blockedCredit != 0L) {
                throw new IllegalStateException("Expected Status.OUTPUT_BLOCKED before VOID_ITEMS, got "
                        + blockedStatus + " credit=" + blockedCredit);
            }
            // Enable VOID_ITEMS (mode 1) while export bus stays full -> must recover immediately to Status.ACTIVE!
            megaVfController.getClass().getMethod("setVoidingMode", int.class).invoke(megaVfController, 1);
            megaStage = 3;
            megaSubTicks = 0;
        } else if (megaStage == 3 && megaSubTicks >= 3) {
            String recoveredStatus = invokeNoArg(megaVfColdModule, "getStatus").toString();
            long recoveredCredit = (Long) invokeNoArg(megaVfColdModule, "getLastCreditEu");
            if (!"ACTIVE".equals(recoveredStatus) || recoveredCredit <= 0L) {
                throw new IllegalStateException("VOID_ITEMS recovery failed on MegaVacuumFreezer: status="
                        + recoveredStatus + " credit=" + recoveredCredit);
            }
            megaVerified = true;
            LOGGER.info("GTQT_PHASE2D1_MEGA_VF_LASER_EXCHANGE_OK laserCreditEu=" + megaRecordedCredit
                    + " voidItemsRecoveredCreditEu=" + recoveredCredit + " wrongMapVetoed=true");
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
            if (clientValidChunkTicks < GUI_TIMEOUT_TICKS && gui != null && imuiScreenCls.isInstance(gui)
                    && pendingScreenshotName == null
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

            if (clientValidChunkTicks >= GUI_TIMEOUT_TICKS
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
                LOGGER.info("GTQT_PACK_CLIENT_OK phase=phase2d1 user=" + USER + " uuid=" + id
                        + " port=" + peer.getPort() + " screenshots=" + capturedScreenshots
                        + " validChunkTicks=" + clientValidChunkTicks);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientClosingNetwork = network;
            }
        } catch (Throwable t) {
            clientFinished = true;
            LOGGER.error("GTQT_PHASE2D1_SCREENSHOT_FAILED error=" + t, t);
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

            File dir = new File(System.getProperty("gtqt.phase2d1.screenshots", "phase2d1-screenshots"));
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
            LOGGER.info("GTQT_PHASE2D1_SCREENSHOT_OK file=" + fileName + " width=" + img.getWidth()
                    + " height=" + img.getHeight() + " bytes=" + out.length()
                    + " distinctColors=" + distinctColors + " target=" + verifiedTarget);
        } catch (Throwable t) {
            LOGGER.error("GTQT_PHASE2D1_SCREENSHOT_FAILED file=" + fileName + " error=" + t, t);
        }
    }

    private String resolveVerifiedGuiStageTarget(Object modularScreen, int stageIndex) throws Exception {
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

        Class<?> cls = Class.forName(
                "meowmel.gtqtcore.common.metatileentities.electric.MetaTileEntityExternalThermalExchange");
        if (!cls.isInstance(mte)) return null;
        String kind = invokeNoArg(mte, "getKind").toString();
        if (stageIndex == 0) {
            if (!"HEAT".equals(kind)) return null;
            // Use the EBF module as the fixed origin of buildServerTestRig, independent of player movement.
            if (clientMegaVfColdPos == null) {
                int x = (Integer) invokeNoArg(guiData, "getX");
                int y = (Integer) invokeNoArg(guiData, "getY");
                int z = (Integer) invokeNoArg(guiData, "getZ");
                clientMegaVfColdPos = newBlockPos(x + 26, y + 1, z);
                clientVfColdPos = newBlockPos(x + 10, y + 1, z);
            }
            return "MetaTileEntityExternalThermalExchange:HEAT";
        }
        Object expected = stageIndex == 1 ? clientMegaVfColdPos : clientVfColdPos;
        if (!"COLD".equals(kind) || !invokeNoArg(guiData, "getBlockPos").equals(expected)) return null;
        return "MetaTileEntityExternalThermalExchange:COLD@" + expected;
    }

    private static void resetRingToCasing(Object world, int cx, int y, int cz, Object state, boolean skipFrontCenter)
            throws Exception {
        for (int dz = 0; dz <= 2; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                if (skipFrontCenter && dx == 0 && dz == 0) continue;
                if (!skipFrontCenter && dx == 0 && dz == 1) continue;
                setWorldBlockState(world, newBlockPos(cx + dx, y, cz + dz), state);
            }
        }
    }

    private static void resetCubeShellToCasing(Object world, int cx, int cy, int cz, Object state) throws Exception {
        for (int dz = 0; dz <= 2; dz++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    if (dx == 0 && dy == 0 && dz == 1) continue;
                    setWorldBlockState(world, newBlockPos(cx + dx, cy + dy, cz + dz), state);
                }
            }
        }
    }

    private static Object queryAirState() throws Exception {
        Object airBlock = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        return airBlock.getClass().getMethod("func_176223_P").invoke(airBlock);
    }

    private static Object queryStoneState() throws Exception {
        Object stoneBlock = Class.forName("net.minecraft.init.Blocks").getField("field_150348_b").get(null);
        return stoneBlock.getClass().getMethod("func_176223_P").invoke(stoneBlock);
    }

    private static Object queryDustStack(String matField, int count) throws Exception {
        Class<?> orePrefixCls = Class.forName("gregtech.api.unification.ore.OrePrefix");
        Class<?> matCls = Class.forName("gregtech.api.unification.material.Material");
        Object dust = orePrefixCls.getField("dust").get(null);
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matField).get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", orePrefixCls, matCls, int.class).invoke(null, dust, mat, count);
    }

    private static Object queryHotIngotStack(String matField, int count) throws Exception {
        Class<?> orePrefixCls = Class.forName("gregtech.api.unification.ore.OrePrefix");
        Class<?> matCls = Class.forName("gregtech.api.unification.material.Material");
        Object ingotHot = orePrefixCls.getField("ingotHot").get(null);
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matField).get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", orePrefixCls, matCls, int.class).invoke(null, ingotHot, mat, count);
    }

    private static Object queryCircuitStack(int cfg) throws Exception {
        return Class.forName("gregtech.api.recipes.ingredients.IntCircuitIngredient")
                .getMethod("getIntegratedCircuit", int.class).invoke(null, cfg);
    }

    private static Object queryGtqtFluid(String fieldName, int liters) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials")
                .getField(fieldName).get(null);
        return mat.getClass().getMethod("getFluid", int.class).invoke(mat, liters);
    }

    private static Object queryLiquidHelium(int liters) throws Exception {
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField("Helium").get(null);
        Class<?> keyCls = Class.forName("gregtech.api.fluids.store.FluidStorageKey");
        Object liquidKey = Class.forName("gregtech.api.fluids.store.FluidStorageKeys").getField("LIQUID").get(null);
        return mat.getClass().getMethod("getFluid", keyCls, int.class).invoke(mat, liquidKey, liters);
    }

    private static Object queryWater(int liters) throws Exception {
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField("Water").get(null);
        return mat.getClass().getMethod("getFluid", int.class).invoke(mat, liters);
    }

    private void selectLiveBlastRecipeInputs(int maxTempK) throws Exception {
        Object blastMap = Class.forName("gregtech.api.recipes.RecipeMaps").getField("BLAST_RECIPES").get(null);
        Collection<?> recipes = (Collection<?>) invokeNoArg(blastMap, "getRecipeList");
        Class<?> propCls = Class.forName("gregtech.api.recipes.properties.RecipeProperty");
        Object tempProp = Class.forName("gregtech.api.recipes.properties.impl.TemperatureProperty")
                .getMethod("getInstance").invoke(null);
        Class<?> circuitCls = Class.forName("gregtech.api.recipes.ingredients.IntCircuitIngredient");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method isIntegrated = circuitCls.getMethod("isIntegratedCircuit", stackCls);
        Method getCircuitCfg = circuitCls.getMethod("getCircuitConfiguration", stackCls);
        Method isEmpty = stackCls.getMethod("func_190926_b");
        Method copy = stackCls.getMethod("func_77946_l");
        Method getMaxStack = stackCls.getMethod("func_77976_d");
        Method setCount = stackCls.getMethod("func_190920_e", int.class);

        for (int minTemp : new int[]{1200, 600}) {
            for (Object recipe : recipes) {
                long eut = ((Number) invokeNoArg(recipe, "getEUt")).longValue();
                int duration = (Integer) invokeNoArg(recipe, "getDuration");
                if (eut <= 0L || eut > 128L || duration < 40) continue;
                List<?> fluidIn = (List<?>) invokeNoArg(recipe, "getFluidInputs");
                List<?> itemOut = (List<?>) invokeNoArg(recipe, "getOutputs");
                if (!fluidIn.isEmpty() || itemOut.isEmpty()) continue;
                int tempK = (Integer) recipe.getClass().getMethod("getProperty", propCls, Object.class)
                        .invoke(recipe, tempProp, 0);
                if (tempK < minTemp || tempK > maxTempK) continue;

                List<?> inputs = (List<?>) invokeNoArg(recipe, "getInputs");
                if (inputs.isEmpty() || inputs.size() > 4) continue;
                List<Object> chosen = new ArrayList<>();
                int circuit = -1;
                boolean ok = true;
                for (Object in : inputs) {
                    Object[] alts = (Object[]) invokeNoArg(in, "getInputStacks");
                    if (alts == null || alts.length == 0 || alts[0] == null || (Boolean) isEmpty.invoke(alts[0])) {
                        ok = false;
                        break;
                    }
                    if ((Boolean) isIntegrated.invoke(null, alts[0])) {
                        circuit = (Integer) getCircuitCfg.invoke(null, alts[0]);
                    } else {
                        int amt = Math.max(1, (Integer) invokeNoArg(in, "getAmount"));
                        boolean nonCons = (Boolean) invokeNoArg(in, "isNonConsumable");
                        Object st = copy.invoke(alts[0]);
                        int maxSt = (Integer) getMaxStack.invoke(st);
                        int targetCnt = nonCons ? amt : Math.min(maxSt, Math.max(amt * 8, Math.min(maxSt, 32)));
                        if (targetCnt < amt) {
                            ok = false;
                            break;
                        }
                        setCount.invoke(st, targetCnt);
                        chosen.add(st);
                    }
                }
                if (ok && !chosen.isEmpty()) {
                    this.ebfTargetInputs = chosen;
                    this.ebfTargetCircuit = circuit;
                    LOGGER.info("GTQT_PHASE2D1_SELECTED_BLAST_RECIPE tempK=" + tempK + " eut=" + eut
                            + " duration=" + duration + " items=" + chosen.size() + " circuit=" + circuit);
                    return;
                }
            }
        }
        throw new IllegalStateException("Could not find any dry BLAST_RECIPES recipe <= " + maxTempK + " K");
    }

    private static void ensureBusInputList(Object importBusMte, List<Object> targetStacks, int circuitCfg)
            throws Exception {
        if (circuitCfg >= 0) {
            importBusMte.getClass().getMethod("setGhostCircuitConfig", int.class).invoke(importBusMte, circuitCfg);
        }
        Object handler = invokeNoArg(importBusMte, "getImportItems");
        Class<?> itemHandlerCls = Class.forName("net.minecraftforge.items.IItemHandler");
        Class<?> modCls = Class.forName("net.minecraftforge.items.IItemHandlerModifiable");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method getStack = itemHandlerCls.getMethod("getStackInSlot", int.class);
        Method setStack = modCls.getMethod("setStackInSlot", int.class, stackCls);
        Method getCount = stackCls.getMethod("func_190916_E");
        Method copy = stackCls.getMethod("func_77946_l");
        for (int i = 0; i < targetStacks.size(); i++) {
            Object target = targetStacks.get(i);
            int targetCnt = (Integer) getCount.invoke(target);
            Object cur = getStack.invoke(handler, i);
            if (cur == null || (Integer) getCount.invoke(cur) <= Math.max(1, targetCnt / 2)) {
                setStack.invoke(handler, i, copy.invoke(target));
            }
        }
    }

    private static void ensureBusInputs(Object importBusMte, Object slot0Stack, Object slot1Stack) throws Exception {
        Object handler = invokeNoArg(importBusMte, "getImportItems");
        Class<?> itemHandlerCls = Class.forName("net.minecraftforge.items.IItemHandler");
        Class<?> modCls = Class.forName("net.minecraftforge.items.IItemHandlerModifiable");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method getStack = itemHandlerCls.getMethod("getStackInSlot", int.class);
        Method setStack = modCls.getMethod("setStackInSlot", int.class, stackCls);
        Method getCount = stackCls.getMethod("func_190916_E");
        if (slot0Stack != null) {
            Object cur0 = getStack.invoke(handler, 0);
            if (cur0 == null || (Integer) getCount.invoke(cur0) < 16) {
                setStack.invoke(handler, 0, stackCls.getMethod("func_77946_l").invoke(slot0Stack));
            }
        }
        if (slot1Stack != null) {
            Object cur1 = getStack.invoke(handler, 1);
            if (cur1 == null || (Integer) getCount.invoke(cur1) < 1) {
                setStack.invoke(handler, 1, stackCls.getMethod("func_77946_l").invoke(slot1Stack));
            }
        }
    }

    private static void fillExportBusWithStone(Object exportBusMte) throws Exception {
        Object handler = invokeNoArg(exportBusMte, "getExportItems");
        Class<?> itemHandlerCls = Class.forName("net.minecraftforge.items.IItemHandler");
        Class<?> modCls = Class.forName("net.minecraftforge.items.IItemHandlerModifiable");
        Class<?> blockCls = Class.forName("net.minecraft.block.Block");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object stoneBlock = Class.forName("net.minecraft.init.Blocks").getField("field_150348_b").get(null);
        Object stoneStack = stackCls.getConstructor(blockCls, int.class).newInstance(stoneBlock, 64);
        int slots = (Integer) itemHandlerCls.getMethod("getSlots").invoke(handler);
        Method setStack = modCls.getMethod("setStackInSlot", int.class, stackCls);
        Method copy = stackCls.getMethod("func_77946_l");
        for (int i = 0; i < slots; i++) {
            setStack.invoke(handler, i, copy.invoke(stoneStack));
        }
    }

    private static void clearExportBus(Object exportBusMte) throws Exception {
        if (exportBusMte == null) return;
        Object handler = invokeNoArg(exportBusMte, "getExportItems");
        Class<?> itemHandlerCls = Class.forName("net.minecraftforge.items.IItemHandler");
        Class<?> modCls = Class.forName("net.minecraftforge.items.IItemHandlerModifiable");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object empty = stackCls.getField("field_190927_a").get(null);
        Method isEmpty = stackCls.getMethod("func_190926_b");
        Method getStack = itemHandlerCls.getMethod("getStackInSlot", int.class);
        int slots = (Integer) itemHandlerCls.getMethod("getSlots").invoke(handler);
        Method setStack = modCls.getMethod("setStackInSlot", int.class, stackCls);
        for (int i = 0; i < slots; i++) {
            Object cur = getStack.invoke(handler, i);
            if (cur != null && !(Boolean) isEmpty.invoke(cur)) {
                setStack.invoke(handler, i, empty);
            }
        }
    }

    private static void ensureFluidHatchAmount(Object fluidHatchMte, Object fluidStack) throws Exception {
        Object tankList = invokeNoArg(fluidHatchMte, "getImportFluids");
        List<?> tanks = (List<?>) invokeNoArg(tankList, "getFluidTanks");
        if (tanks.isEmpty()) {
            tankList = invokeNoArg(fluidHatchMte, "getExportFluids");
            tanks = (List<?>) invokeNoArg(tankList, "getFluidTanks");
        }
        Object tank = tanks.get(0);
        Class<?> ifluidTankCls = Class.forName("net.minecraftforge.fluids.IFluidTank");
        int curAmt = (Integer) ifluidTankCls.getMethod("getFluidAmount").invoke(tank);
        int targetAmt = fluidStack.getClass().getField("amount").getInt(fluidStack);
        if (curAmt < targetAmt / 2) {
            setTankFluid(tank, fluidStack);
        }
    }

    private static void setTankFluid(Object tank, Object fluidStack) throws Exception {
        Class<?> ifluidTankCls = Class.forName("net.minecraftforge.fluids.IFluidTank");
        Class<?> fluidStackCls = Class.forName("net.minecraftforge.fluids.FluidStack");
        ifluidTankCls.getMethod("drain", int.class, boolean.class).invoke(tank, Integer.MAX_VALUE, true);
        if (fluidStack != null) {
            Object copy = fluidStackCls.getMethod("copy").invoke(fluidStack);
            ifluidTankCls.getMethod("fill", fluidStackCls, boolean.class).invoke(tank, copy, true);
        }
    }

    private static void topUpLaserHatch(Object laserHatchMte, long targetMinEu) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechTileCapabilities")
                .getField("CAPABILITY_LASER").get(null);
        Class<?> capCls = Class.forName("net.minecraftforge.common.capabilities.Capability");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object front = invokeNoArg(laserHatchMte, "getFrontFacing");
        Object container = laserHatchMte.getClass().getMethod("getCapability", capCls, enumFacingCls)
                .invoke(laserHatchMte, cap, front);
        if (container == null) {
            container = getField(laserHatchMte, "buffer").get(laserHatchMte);
        }
        Class<?> iecCls = Class.forName("gregtech.api.capability.IEnergyContainer");
        long cur = (Long) iecCls.getMethod("getEnergyStored").invoke(container);
        if (cur < targetMinEu) {
            iecCls.getMethod("changeEnergy", long.class).invoke(container, targetMinEu - cur);
        }
    }

    private static void setControllableEnabled(Object mte, boolean enabled) throws Exception {
        Class.forName("gregtech.api.capability.IControllable")
                .getMethod("setWorkingEnabled", boolean.class).invoke(mte, enabled);
    }

    private static void setWorldBlockState(Object world, Object pos, Object state) throws Exception {
        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> blockStateCls = Class.forName("net.minecraft.block.state.IBlockState");
        world.getClass().getMethod("func_180501_a", blockPosCls, blockStateCls, int.class)
                .invoke(world, pos, state, 3);
    }

    private static Object resolveSingleblockEnergyContainer(Object mte) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_ENERGY_CONTAINER").get(null);
        Class<?> capCls = Class.forName("net.minecraftforge.common.capabilities.Capability");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object front = invokeNoArg(mte, "getFrontFacing");
        Object energy = mte.getClass().getMethod("getCapability", capCls, enumFacingCls).invoke(mte, cap, front);
        if (energy != null) return energy;
        energy = mte.getClass().getMethod("getCapability", capCls, enumFacingCls).invoke(mte, cap, null);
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

    private static void assertStructureFormed(Object controller, String label) throws Exception {
        boolean formed = (Boolean) invokeNoArg(controller, "isStructureFormed");
        if (!formed) {
            throw new IllegalStateException("Multiblock structure failed to form: " + label);
        }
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
