package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;

import gregtech.api.capability.IEnergyContainer;
import gregtech.api.capability.IHeatable;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_p4wave_probe", name = "GTQT Phase 4 + Wave Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class P4ThermalRelayAndWaveProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p4wave_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p4wave.probe");

    private static final String[] EXPECTED_CORE27_KEYS = {
            "assembly_matrix_tier",
            "catalyst",
            "circuit_calibration",
            "circuit",
            "electron_bath_tier",
            "fiber_light",
            "flow_rate",
            "focus",
            "gtqtcore_fog_multistep",
            "gtqtcore_fog_plasma_tier",
            "gtqtcore_fog_upgrade_name",
            "force_field_coil_tier",
            "glass",
            "grindball_tier",
            "inputParticle",
            "kinetic",
            "max_rate",
            "nanochip_bath",
            "nanochip_display",
            "nano_forge_tier",
            "outputParticle",
            "pcb_factory_bio_upgrade",
            "pcb_factory_swarm",
            "pcb_factory_tier",
            "ph_change",
            "ph_error_range",
            "ph",
            "gtqtcore:pressure_load",
            "pressure",
            "gtqtcore_blocks",
            "purification_base_chance",
            "purification_fake",
            "radiation",
            "space_project_location",
            "space_mining_data",
            "space_mining_distance",
            "space_mining_size",
            "space_mining_computation",
            "space_mining_weight",
            "space_elevator_module_tier",
            "space_project",
            "gtqtcore:steam_vacuum_profile",
            "gtqtcore:thermal_program",
            "tired",
            "gtqtcore:vacuum_distillation"
    };

    private static final String[] EXPECTED_QH_SPLASH_MIXINS = {
            "meowmel.quantumhue.modernsplash.mixin.SplashProgressMixin",
            "meowmel.quantumhue.modernsplash.mixin.FMLClientHandlerMixin",
            "meowmel.quantumhue.modernsplash.mixin.MinecraftMixin",
            "meowmel.quantumhue.modernsplash.mixin.FontRendererHookMixin"
    };

    private boolean loadComplete;
    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private boolean serverSummaryPrinted;
    private int serverTicks;
    private int serverGuiStage;
    private int serverGuiWaitTicks;

    private int rigOriginX;
    private int rigOriginY;
    private int rigOriginZ;

    private Object regen844;
    private Object regenHeatSink;
    private Object relaySrc7;
    private Object srcReturnTank7;
    private Object relayDst7;
    private Object dstSupplyTank7;
    private long ch7ColdDelivered;
    private long ch7HotReturned;
    private int ch7PeakBudget;
    private int ch7PeakForward;
    private int ch7PeakReturned;
    private boolean ch7Verified;

    private Object relaySrc9;
    private Object relayDst9;
    private Object dstSupplyTank9;
    private boolean ch9Seeded;
    private boolean ch9Settling;
    private boolean ch9Verified;

    private boolean persistenceVerified;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private boolean clientPreflightDone;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private Object shot1Pos;
    private Object shot2Pos;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P4WAVE_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_P4WAVE_PREFLIGHT_OK p40=public core27Keys=" + EXPECTED_CORE27_KEYS.length
                    + " relayTier=6 recipe=gtqtcore:thermal_relay.luv drtech32=ok");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P4WAVE_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class<?> storeCls = Class.forName("gregtech.common.wireless.WirelessSavedDataStore");
        Method loadM = storeCls.getMethod("load", Path.class);
        Method saveM = storeCls.getMethod("saveAtomic", Path.class, Class.forName("net.minecraft.nbt.NBTTagCompound"));
        Method backupM = storeCls.getMethod("backupPath", Path.class);
        if (!Modifier.isPublic(loadM.getModifiers()) || !Modifier.isPublic(saveM.getModifiers())
                || !Modifier.isPublic(backupM.getModifiers())) {
            throw new IllegalStateException("WirelessSavedDataStore load/saveAtomic/backupPath not public");
        }
        Class<?> outcomeCls = Class.forName("gregtech.common.wireless.WirelessSavedDataStore$LoadOutcome");
        for (String getter : new String[]{"getStatus", "getData", "getPrimaryError", "getBackupError"}) {
            if (!Modifier.isPublic(outcomeCls.getMethod(getter).getModifiers())) {
                throw new IllegalStateException("LoadOutcome." + getter + " not public");
            }
        }

        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object relayTemplate = coreMtes.getField("THERMAL_RELAY").get(null);
        if (relayTemplate == null) throw new IllegalStateException("GTQTMetaTileEntities.THERMAL_RELAY is null");
        int tier = ((Number) invokeNoArg(relayTemplate, "getTier")).intValue();
        if (tier != 6) throw new IllegalStateException("Expected THERMAL_RELAY tier 6 (LuV), got " + tier);

        Object service = Class.forName("meowmel.gtqtcore.common.event.ThermalRelayEvents")
                .getMethod("getService").invoke(null);
        if (service == null) throw new IllegalStateException("ThermalRelayEvents.getService() is null on server");

        Class<?> mediumCls = Class.forName("meowmel.gtqtcore.api.heat.ThermalMedium");
        Class<?> engineCls = Class.forName("meowmel.gtqtcore.api.heat.ThermalRelayEngine");
        Method rateLimitM = engineCls.getMethod("rateLimit", mediumCls);
        int l2Rate = ((Number) rateLimitM.invoke(null, enumVal(mediumCls, "L2_REFRIGERANT"))).intValue();
        int saltRate = ((Number) rateLimitM.invoke(null, enumVal(mediumCls, "SOLAR_SALT"))).intValue();
        if (l2Rate != 2000 || saltRate != 20) {
            throw new IllegalStateException("Unexpected relay rate limits: l2=" + l2Rate + " salt=" + saltRate);
        }
        if (registryGet(ForgeRegistries.RECIPES, "gtqtcore", "thermal_relay.luv") == null) {
            throw new IllegalStateException("Missing crafting recipe gtqtcore:thermal_relay.luv");
        }

        Object propReg = Class.forName("gregtech.api.GregTechAPI").getField("RECIPE_PROPERTIES").get(null);
        Method getProp = propReg.getClass().getMethod("get", String.class);
        for (String key : EXPECTED_CORE27_KEYS) {
            if (getProp.invoke(propReg, key) == null) {
                throw new IllegalStateException("Core #27 missing RecipeProperty registration: " + key);
            }
        }

        Class<?> drMtes = Class.forName("com.drppp.drtech.common.metaTileEntities.DrTechMetaTileEntities");
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Field hiveField = drMtes.getDeclaredField("LARGE_BEE_HIVE");
        Field apiaryField = drMtes.getDeclaredField("INDUSTRIAL_APIARY");
        if (hiveField.getType() != mteCls || apiaryField.getType() != mteCls) {
            throw new IllegalStateException("DrTech-32B Forestry fields still concrete: "
                    + hiveField.getType().getName() + ", " + apiaryField.getType().getName());
        }
        Class.forName("com.drppp.drtech.common.event.FoodLegacyMappings");
        if (registryGet(ForgeRegistries.BLOCKS, "drtech", "food_leaves_0") == null) {
            throw new IllegalStateException("Missing drtech:food_leaves_0 block");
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
            maintainRegenerator844();
            stepChannel7Loop();
            if (!ch9Verified) stepChannel9Settling(player);
            if (ch7Verified && ch9Verified && !persistenceVerified) {
                verifyOverworldPersistence(world);
            }

            boolean allDone = ch7Verified && ch9Verified && persistenceVerified;
            if (serverTicks > 350 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P4Wave rigs: ch7=" + ch7Verified
                        + " cold=" + ch7ColdDelivered + " hot=" + ch7HotReturned
                        + " budget=" + ch7PeakBudget + " ch9=" + ch9Verified
                        + " persist=" + persistenceVerified);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_P4WAVE_SERVER_RIG_OK tick=" + serverTicks
                        + " coldDelivered=" + ch7ColdDelivered + " hotReturned=" + ch7HotReturned
                        + " peakBudget=" + ch7PeakBudget);
            }
            if (serverSummaryPrinted) {
                driveServerGuiStages(player);
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P4WAVE_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
        }
    }

    private void buildRigs(Object world, Object player) throws Exception {
        rigOriginX = (int) Math.floor(player.getClass().getField("field_70165_t").getDouble(player));
        rigOriginY = Math.max(4, (int) Math.floor(player.getClass().getField("field_70163_u").getDouble(player)));
        rigOriginZ = (int) Math.floor(player.getClass().getField("field_70161_v").getDouble(player));
        world.getClass().getMethod("func_72877_b", long.class).invoke(world, 6000L);

        int cx = rigOriginX;
        int cy = rigOriginY;
        int cz = rigOriginZ - 4;
        clearAirVolume(world, cx - 7, cy, cz - 6, cx + 6, cy + 5, cz + 3);

        Object[] facings = ProbeCommon.enumFacings();
        Object north = facingByName(facings, "NORTH");
        Object east = facingByName(facings, "EAST");

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object[] fluidInHatches = (Object[]) gtMtes.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] heatInHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object regenTemplate = coreMtes.getField("L2_REFRIGERANT_REGENERATOR_IV").get(null);
        Object relayTemplate = coreMtes.getField("THERMAL_RELAY").get(null);

        regenHeatSink = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx - 5, cy, cz), heatInHatches[4], east, player);
        regen844 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx - 4, cy, cz), regenTemplate, north, player);
        muffle(regen844);
        maintainRegenerator844();

        relaySrc7 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx - 2, cy, cz), relayTemplate, north, player);
        srcReturnTank7 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx - 2, cy, cz + 1), fluidInHatches[5], north, player);
        relayDst7 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx, cy, cz), relayTemplate, north, player);
        dstSupplyTank7 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx, cy, cz + 1), fluidInHatches[5], north, player);

        Object leafBlock = registryGet(ForgeRegistries.BLOCKS, "drtech", "food_leaves_0");
        Object leafState = leafBlock.getClass().getMethod("func_176223_P").invoke(leafBlock);
        setBlockState(world, ProbeCommon.newBlockPos(cx - 1, cy, cz), leafState);

        configureRelay(relaySrc7, player, "CHANNEL", 7);
        configureRelay(relayDst7, player, "CHANNEL", 7);
        configureRelay(relayDst7, player, "ROLE", 7);
        configureRelay(relaySrc7, player, "PAIR", 7);
        configureRelay(relayDst7, player, "PAIR", 7);

        Object genSrc = invokeNoArg(relaySrc7, "relayGeneration");
        Object genDst = invokeNoArg(relayDst7, "relayGeneration");
        if (genSrc == null || !genSrc.equals(genDst)) {
            throw new IllegalStateException("Channel 7 failed to pair: src=" + genSrc + " dst=" + genDst);
        }

        relaySrc9 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx + 2, cy, cz), relayTemplate, north, player);
        relayDst9 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx + 4, cy, cz), relayTemplate, north, player);
        dstSupplyTank9 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(cx + 4, cy, cz + 1), fluidInHatches[5], north, player);

        configureRelay(relaySrc9, player, "CHANNEL", 9);
        configureRelay(relayDst9, player, "CHANNEL", 9);
        configureRelay(relayDst9, player, "ROLE", 9);
        configureRelay(relaySrc9, player, "PAIR", 9);
        configureRelay(relayDst9, player, "PAIR", 9);
        Object gen9 = invokeNoArg(relaySrc9, "relayGeneration");
        if (gen9 == null || !gen9.equals(invokeNoArg(relayDst9, "relayGeneration"))) {
            throw new IllegalStateException("Channel 9 failed to pair");
        }
    }

    private void maintainRegenerator844() throws Exception {
        IEnergyContainer energy = getEnergyCap(regen844);
        long missingEu = energy.getEnergyCapacity() - energy.getEnergyStored();
        if (missingEu > 0) energy.changeEnergy(missingEu);
        IFluidTank inTank = tankAt0(invokeNoArg(regen844, "getImportFluids"));
        if (inTank.getFluidAmount() < 4000) {
            ProbeCommon.setTankFluid(inTank, queryCoreFluid("L2RefrigerantHot", 8000));
        }
        IFluidTank outTank = tankAt0(invokeNoArg(regen844, "getExportFluids"));
        if (outTank.getFluidAmount() > 4000) {
            outTank.drain(outTank.getFluidAmount(), true);
        }
        IHeatable sink = getHeatCap(regenHeatSink);
        long stored = sink.getHeatStored();
        if (stored > 0) sink.changeHeat(-stored);
        Object condenser = invokeNoArg(regen844, "getCondenser");
        long cHeat = ((Number) invokeNoArg(condenser, "getHeatStored")).longValue();
        if (cHeat > 0) {
            condenser.getClass().getMethod("setHeatStored", long.class).invoke(condenser, 0L);
        }
    }

    private void stepChannel7Loop() throws Exception {
        Object east = facingByName(ProbeCommon.enumFacings(), "EAST");
        // 800 L/t leaves 400 L/t IV budget headroom for Channel 9.
        IFluidHandler srcIn = getFluidCap(relaySrc7, east);
        srcIn.fill(queryCoreFluid("L2RefrigerantCold", 800), true);

        IFluidTank dstTank = tankAt0(invokeNoArg(dstSupplyTank7, "getImportFluids"));
        FluidStack delivered = dstTank.drain(2000, true);
        if (delivered != null && delivered.amount > 0) {
            if (!delivered.isFluidEqual(queryCoreFluid("L2RefrigerantCold", 1))) {
                throw new IllegalStateException("Receiver rear pushed wrong fluid: " + delivered.getUnlocalizedName());
            }
            ch7ColdDelivered += delivered.amount;
            IFluidHandler dstReturnIn = getFluidCap(relayDst7, east);
            dstReturnIn.fill(queryCoreFluid("L2RefrigerantHot", delivered.amount), true);
        }

        IFluidTank srcRetTank = tankAt0(invokeNoArg(srcReturnTank7, "getImportFluids"));
        FluidStack returned = srcRetTank.drain(2000, true);
        if (returned != null && returned.amount > 0) {
            if (!returned.isFluidEqual(queryCoreFluid("L2RefrigerantHot", 1))) {
                throw new IllegalStateException("Source rear pushed wrong return fluid: " + returned.getUnlocalizedName());
            }
            ch7HotReturned += returned.amount;
        }

        Object view = invokeNoArg(relaySrc7, "relayView");
        if (view != null) {
            int budget = view.getClass().getField("budget").getInt(view);
            int forward = view.getClass().getField("forward").getInt(view);
            int ret = view.getClass().getField("returned").getInt(view);
            boolean peerLoaded = view.getClass().getField("peerLoaded").getBoolean(view);
            String statusName = ((Enum<?>) view.getClass().getField("status").get(view)).name();
            ch7PeakBudget = Math.max(ch7PeakBudget, budget);
            ch7PeakForward = Math.max(ch7PeakForward, forward);
            ch7PeakReturned = Math.max(ch7PeakReturned, ret);
            if (!ch7Verified && peerLoaded && "ACTIVE".equals(statusName)
                    && ch7PeakBudget > 0 && ch7ColdDelivered >= 4000L && ch7HotReturned >= 2000L) {
                ch7Verified = true;
                LOGGER.info("GTQT_P4WAVE_CHANNEL7_OK coldDelivered=" + ch7ColdDelivered
                        + " hotReturned=" + ch7HotReturned + " peakBudget=" + ch7PeakBudget
                        + " peakForward=" + ch7PeakForward + " peakReturned=" + ch7PeakReturned);
            }
        }
    }

    private void stepChannel9Settling(Object player) throws Exception {
        if (!ch9Seeded) {
            Object east = facingByName(ProbeCommon.enumFacings(), "EAST");
            int accepted = getFluidCap(relaySrc9, east).fill(queryCoreFluid("L2RefrigerantCold", 1500), true);
            if (accepted > 0) ch9Seeded = true;
            return;
        }
        IFluidTank dst9Tank = tankAt0(invokeNoArg(dstSupplyTank9, "getImportFluids"));
        if (!ch9Settling) {
            if (dst9Tank.getFluidAmount() <= 0) return;
            configureRelay(relayDst9, player, "UNBIND", 9);
            Object view = invokeNoArg(relaySrc9, "relayView");
            String statusName = view == null ? "null" : ((Enum<?>) view.getClass().getField("status").get(view)).name();
            if (!"SETTLING".equals(statusName)) {
                throw new IllegalStateException("Channel 9 did not enter SETTLING after unbind: " + statusName);
            }
            configureRelay(relaySrc9, player, "RECLAIM", 9);
            boolean reclaiming = (Boolean) invokeNoArg(relaySrc9, "reclaiming");
            if (!reclaiming) {
                throw new IllegalStateException("Channel 9 SOURCE did not enter reclaiming mode");
            }
            int outstanding = view.getClass().getField("outstanding").getInt(view);
            ch9Settling = true;
            ch9Verified = true;
            LOGGER.info("GTQT_P4WAVE_SETTLING_OK status=SETTLING reclaiming=true outstanding=" + outstanding
                    + " deliveredBeforeUnbind=" + dst9Tank.getFluidAmount());
        }
    }

    private void verifyOverworldPersistence(Object world) throws Exception {
        Object service = Class.forName("meowmel.gtqtcore.common.event.ThermalRelayEvents")
                .getMethod("getService").invoke(null);
        service.getClass().getMethod("save", Class.forName("net.minecraft.world.WorldServer"))
                .invoke(service, world);
        Object saveHandler = world.getClass().getMethod("func_72860_G").invoke(world);
        File datFile = (File) saveHandler.getClass().getMethod("func_75758_b", String.class)
                .invoke(saveHandler, "GTQTCore_ThermalRelays");
        if (datFile == null || !datFile.isFile() || datFile.length() <= 0L) {
            throw new IllegalStateException("Expected non-empty GTQTCore_ThermalRelays.dat, got " + datFile);
        }
        persistenceVerified = true;
        LOGGER.info("GTQT_P4WAVE_PERSISTENCE_OK file=" + datFile.getName() + " bytes=" + datFile.length());
    }

    private void driveServerGuiStages(Object player) throws Exception {
        Object openContainer = player.getClass().getField("field_71070_bA").get(player);
        Object inventoryContainer = player.getClass().getField("field_71069_bz").get(player);
        boolean guiOpen = openContainer != inventoryContainer;
        if (serverGuiStage == 0) {
            if (++serverGuiWaitTicks >= 12) {
                openControllerGui(relaySrc7, player);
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
                openControllerGui(relayDst7, player);
                serverGuiStage = 3;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 3) {
            if (!guiOpen) {
                serverGuiStage = 4;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 4) {
            if (++serverGuiWaitTicks >= 10) {
                openControllerGui(relaySrc9, player);
                serverGuiStage = 5;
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

            if (!clientPreflightDone) {
                verifyClientPreflight();
                clientPreflightDone = true;
            }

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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p4wave user=" + name);
                }
                return;
            }

            File shotDir = new File(System.getProperty("gtqt.p4wave.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage == 0) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null) closeGui(mc);
                    if (stageTicks > 1000) throw new IllegalStateException("Timeout waiting for Shot 01 SOURCE MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                shot1Pos = pos;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P4WAVE",
                        new File(shotDir, "01_thermal_relay_source_mui2.png"), pos, null)) {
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
                    if (stageTicks > 240) throw new IllegalStateException("Timeout waiting for Shot 02 RECEIVER MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                shot2Pos = pos;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P4WAVE",
                        new File(shotDir, "02_thermal_relay_receiver_mui2.png"), pos, null)) {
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
                Object pos = currentMuiBlockPos(screen);
                if (pos == null || pos.equals(shot1Pos) || pos.equals(shot2Pos)) {
                    guiOpenTicks = 0;
                    if (screen != null && pos == null) closeGui(mc);
                    if (stageTicks > 240) throw new IllegalStateException("Timeout waiting for Shot 03 SETTLING MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P4WAVE",
                        new File(shotDir, "03_thermal_relay_settling_mui2.png"), pos, null)) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 3;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 3) {
                if (screen != null) {
                    closeGui(mc);
                    return;
                }
                double px = ((Number) shot1Pos.getClass().getMethod("func_177958_n").invoke(shot1Pos)).doubleValue() + 2.0;
                double py = ((Number) shot1Pos.getClass().getMethod("func_177956_o").invoke(shot1Pos)).doubleValue();
                double pz = ((Number) shot1Pos.getClass().getMethod("func_177952_p").invoke(shot1Pos)).doubleValue();
                moveAndAimClient(player, px, py + 1.8, pz - 4.8, px - 0.5, py + 0.6, pz + 0.5);
                if (stageTicks < 25) return;
                saveWorldScreenshot(mcCls, mc, "GTQT_P4WAVE", new File(shotDir, "04_thermal_relay_world_3d.png"));
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientStage = 4;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage >= 4) {
                handleDisconnect(mcCls, mc, screen, world);
            }
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_P4WAVE_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientPreflight() throws Exception {
        Class<?> pluginCls = Class.forName("meowmel.quantumhue.modernsplash.MSMixinConfigPlugin");
        Object plugin = pluginCls.getConstructor().newInstance();
        Method shouldApply = pluginCls.getMethod("shouldApplyMixin", String.class, String.class);
        int applied = 0;
        for (String mixin : EXPECTED_QH_SPLASH_MIXINS) {
            if ((Boolean) shouldApply.invoke(plugin, "net.minecraft.client.Minecraft", mixin)) applied++;
        }
        if (applied != EXPECTED_QH_SPLASH_MIXINS.length) {
            throw new IllegalStateException("QH-12A expected 4/4 built-in Splash mixins enabled on Cleanroom, got " + applied);
        }
        Object vacuumTex = Class.forName("meowmel.gtqtcore.client.textures.GTQTTextures")
                .getField("VACUUM_CASING_SIDE").get(null);
        if (vacuumTex == null) throw new IllegalStateException("GTQTTextures.VACUUM_CASING_SIDE is null");

        LOGGER.info("GTQT_P4WAVE_CLIENT_PREFLIGHT_OK qhSplashMixins=" + applied + "/4 vacuumCasingSide=nonnull");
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

    private void failClient(String reason) {
        clientFailed = true;
        LOGGER.error("GTQT_P4WAVE_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void moveAndAimClient(Object player, double px, double py, double pz,
                                         double tx, double ty, double tz) throws Exception {
        player.getClass().getMethod("func_70107_b", double.class, double.class, double.class).invoke(player, px, py, pz);
        float eye = ((Number) player.getClass().getMethod("func_70047_e").invoke(player)).floatValue();
        double dx = tx - px;
        double dy = ty - (py + eye);
        double dz = tz - pz;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));
        Class<?> entCls = Class.forName("net.minecraft.entity.Entity");
        entCls.getField("field_70159_w").setDouble(player, 0.0);
        entCls.getField("field_70181_x").setDouble(player, 0.0);
        entCls.getField("field_70179_y").setDouble(player, 0.0);
        entCls.getField("field_70177_z").setFloat(player, yaw);
        entCls.getField("field_70126_B").setFloat(player, yaw);
        entCls.getField("field_70125_A").setFloat(player, pitch);
        entCls.getField("field_70127_C").setFloat(player, pitch);
        Class<?> livingCls = Class.forName("net.minecraft.entity.EntityLivingBase");
        livingCls.getField("field_70759_as").setFloat(player, yaw);
        livingCls.getField("field_70758_at").setFloat(player, yaw);
    }

    private static void saveWorldScreenshot(Class<?> mcCls, Object mc, String prefix, File file) throws Exception {
        Object gui = mcCls.getField("field_71462_r").get(mc);
        if (gui != null) {
            throw new IllegalStateException("Unexpected blocking screen during world capture " + file.getName() + ": " + gui);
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
    }

    private static void configureRelay(Object relay, Object player, String actionName, int channel) throws Exception {
        Class<?> actionCls = Class.forName("meowmel.gtqtcore.common.metatileentities.electric.ThermalRelayGUI$Action");
        relay.getClass().getMethod("configure",
                        Class.forName("net.minecraft.entity.player.EntityPlayer"), actionCls, int.class)
                .invoke(relay, player, enumVal(actionCls, actionName), channel);
    }

    private static void muffle(Object mte) throws Exception {
        Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("setMuffled", boolean.class).invoke(mte, true);
    }

    private static Object placeMetaTileEntity(Object world, Object pos, Object template, Object frontFacing,
                                              Object placer) throws Exception {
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
        if (placer != null) {
            mteCls.getMethod("onPlacement", Class.forName("net.minecraft.entity.EntityLivingBase"))
                    .invoke(placed, placer);
        }
        return placed;
    }

    private static IFluidHandler getFluidCap(Object mte, Object side) throws Exception {
        Object cap = Class.forName("net.minecraftforge.fluids.capability.CapabilityFluidHandler")
                .getField("FLUID_HANDLER_CAPABILITY").get(null);
        IFluidHandler handler = (IFluidHandler) mte.getClass()
                .getMethod("getCapability", Class.forName("net.minecraftforge.common.capabilities.Capability"),
                        Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(mte, cap, side);
        if (handler == null) throw new IllegalStateException("Missing fluid capability on " + mte + " side=" + side);
        return handler;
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

    private static IFluidTank tankAt0(Object tankList) throws Exception {
        return (IFluidTank) tankList.getClass().getMethod("getTankAt", int.class).invoke(tankList, 0);
    }

    private static FluidStack queryCoreFluid(String matName, int amount) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials").getField(matName).get(null);
        return (FluidStack) mat.getClass().getMethod("getFluid", int.class).invoke(mat, amount);
    }

    private static void clearAirVolume(Object world, int x0, int y0, int z0, int x1, int y1, int z1) throws Exception {
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        Object airState = air.getClass().getMethod("func_176223_P").invoke(air);
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    setBlockState(world, ProbeCommon.newBlockPos(x, y, z), airState);
                }
            }
        }
    }

    private static void setBlockState(Object world, Object pos, Object state) throws Exception {
        world.getClass().getMethod("func_180501_a",
                        Class.forName("net.minecraft.util.math.BlockPos"),
                        Class.forName("net.minecraft.block.state.IBlockState"), int.class)
                .invoke(world, pos, state, 3);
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

    private static Object registryGet(Object registry, String domain, String path) throws Exception {
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Object rl = rlCls.getConstructor(String.class, String.class).newInstance(domain, path);
        return registry.getClass().getMethod("getValue", rlCls).invoke(registry, rl);
    }

    private static Object invokeNoArg(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }
}
