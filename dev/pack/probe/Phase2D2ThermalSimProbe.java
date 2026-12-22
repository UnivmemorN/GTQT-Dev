package gtqtprobe;

import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.List;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_phase2d2_probe", name = "GTQT Phase 2D-2 Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public class Phase2D2ThermalSimProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_phase2d2_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.phase2d2.probe");

    private static final int RIG_X = 24;
    private static final int RIG_Y = 5;
    private static final int RIG_Z = 24;

    private boolean serverRigDone;
    private boolean serverRigFailed;
    private int serverTicks;
    private Object livePump;
    private Object liveChamber;

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int clientStage;
    private int stageTicks;
    private int worldJoinTicks;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;
    private boolean joinLogged;
    private Object chamberPos;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_PHASE2D2_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
    }

    @Mod.EventHandler
    public void onLoadComplete(net.minecraftforge.fml.common.event.FMLLoadCompleteEvent event) {
        loadComplete = true;
    }

    @Mod.EventHandler
    public void onServerStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            Class<?> mtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
            Object chamber = Array.get(mtes.getField("VACUUM_CHAMBER").get(null), 0);
            Object pump = Array.get(mtes.getField("PRESSURE_PUMP").get(null), 0);
            Object storage = mtes.getField("THERMAL_STORAGE").get(null);
            Object extHeat = mtes.getField("EXTERNAL_HEAT_EXCHANGE_MODULE").get(null);
            if (chamber == null || pump == null || storage == null || extHeat == null) {
                throw new IllegalStateException("Missing required Phase 2D-2 server MTE registrations");
            }
            Class.forName("meowmel.gtqtcore.api.thermal.ThermalSimulator");
            Class.forName("meowmel.gtqtcore.api.thermal.ThermalPresets");
            Class.forName("meowmel.gtqtcore.api.pressure.ProcessTrendBuffer");
            LOGGER.info("GTQT_PHASE2D2_PREFLIGHT_OK chamber=" + chamber + " pump=" + pump);
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_PHASE2D2_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || serverRigFailed) return;
        try {
            if (serverRigDone) {
                topUpEnergy(livePump);
                topUpEnergy(liveChamber);
                return;
            }
            Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) return;
            Object playerList = server.getClass().getMethod("func_184103_al").invoke(server);
            List<?> players = (List<?>) playerList.getClass().getMethod("func_181057_v").invoke(playerList);
            if (players.isEmpty()) return;
            serverTicks++;
            if (serverTicks < 10) return;

            Object player = players.get(0);
            Object world = player.getClass().getField("field_70170_p").get(player);
            buildLiveVacuumRig(world, player);
            serverRigDone = true;
            LOGGER.info("GTQT_PHASE2D2_SERVER_RIG_OK pos=" + RIG_X + "," + RIG_Y + "," + RIG_Z);
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_PHASE2D2_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildLiveVacuumRig(Object world, Object player) throws Exception {
        Class<?> mtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object[] facings = ProbeCommon.enumFacings();
        Object north = facingByName(facings, "NORTH");
        Object west = facingByName(facings, "WEST");

        liveChamber = placeMte(world, RIG_X, RIG_Y, RIG_Z, Array.get(mtes.getField("VACUUM_CHAMBER").get(null), 0), north);
        livePump = placeMte(world, RIG_X + 1, RIG_Y, RIG_Z, Array.get(mtes.getField("PRESSURE_PUMP").get(null), 0), north);
        livePump.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(livePump, west);
        topUpEnergy(livePump);
        topUpEnergy(liveChamber);
        player.getClass().getMethod("func_70634_a", double.class, double.class, double.class)
                .invoke(player, RIG_X + 0.5D, RIG_Y + 0.1D, RIG_Z - 2.0D);
        Object holder = ProbeCommon.getTileEntity(world, ProbeCommon.newBlockPos(RIG_X, RIG_Y, RIG_Z));
        if (holder == null || ProbeCommon.getMetaTileEntity(holder) != liveChamber) {
            throw new IllegalStateException("Vacuum chamber tile verification failed");
        }
    }

    private static void topUpEnergy(Object mte) throws Exception {
        if (mte == null) return;
        Class<?> capCls = Class.forName("gregtech.api.capability.GregtechCapabilities");
        Object energyCap = capCls.getField("CAPABILITY_ENERGY_CONTAINER").get(null);
        Object container = mte.getClass().getMethod("getCapability",
                Class.forName("net.minecraftforge.common.capabilities.Capability"),
                Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(mte, energyCap, null);
        if (container instanceof gregtech.api.capability.IEnergyContainer) {
            gregtech.api.capability.IEnergyContainer ec = (gregtech.api.capability.IEnergyContainer) container;
            long need = ec.getEnergyCapacity() - ec.getEnergyStored();
            if (need > 0L) ec.addEnergy(need);
        }
    }

    private Object placeMte(Object world, int x, int y, int z, Object blueprint, Object facing) throws Exception {
        Class<?> gtBlocks = Class.forName("gregtech.common.blocks.MetaBlocks");
        Object machineBlock = gtBlocks.getField("MACHINE").get(null);
        Object state = machineBlock.getClass().getMethod("func_176223_P").invoke(machineBlock);
        Object pos = ProbeCommon.newBlockPos(x, y, z);
        world.getClass().getMethod("func_180501_a", pos.getClass(), Class.forName("net.minecraft.block.state.IBlockState"), int.class)
                .invoke(world, pos, state, 3);
        Object holder = ProbeCommon.getTileEntity(world, pos);
        if (holder == null) throw new IllegalStateException("Missing MetaTileEntityHolder at " + pos);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object placed = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls).invoke(holder, blueprint);
        mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, facing);
        return placed;
    }

    private static Object facingByName(Object[] facings, String name) {
        for (Object f : facings) {
            if (name.equals(((Enum<?>) f).name())) return f;
        }
        throw new IllegalStateException("Missing EnumFacing " + name);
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
                if (worldJoinTicks < 40) return;
                if (!joinLogged) {
                    joinLogged = true;
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=phase2d2 user=" + player.getClass().getMethod("func_70005_c_").invoke(player));
                }
                chamberPos = ProbeCommon.newBlockPos(RIG_X, RIG_Y, RIG_Z);
                if (ProbeCommon.getTileEntity(world, chamberPos) == null) {
                    if (worldJoinTicks > 400) throw new IllegalStateException("Chamber tile never synced to client");
                    return;
                }
                Class.forName("meowmel.gtqtcore.client.gui.thermal.ThermalSimScreen").getMethod("open").invoke(null);
                clientStage = 1;
                stageTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.phase2d2.screenshots", "screenshots"));
            if (clientStage == 1) {
                Object panel = findOpenPanel("thermal_sim");
                if (panel == null) {
                    if (stageTicks > 120) throw new IllegalStateException("thermal_sim standalone screen failed to open");
                    return;
                }
                if (stageTicks < 20) return;
                Object curScreen = currentModularScreen();
                boolean clientOnly = (Boolean) curScreen.getClass().getMethod("isClientOnly").invoke(curScreen);
                if (!clientOnly) throw new IllegalStateException("Standalone thermal_sim must be client-only");
                verifyVacuumOracle(panel);
                if (!ProbeCommon.captureGuiScreenshot("GTQT_PHASE2D2",
                        new File(shotDir, "01_thermal_sim_vacuum_ab_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 01 failed");
                    return;
                }
                LOGGER.info("GTQT_PHASE2D2_SIM_STANDALONE_OK preset=" + panel.getClass().getMethod("getPresetId").invoke(panel));
                clickNamedWidget(panel, "preset_thermal_storage");
                clientStage = 2;
                stageTicks = 0;
                return;
            }

            if (clientStage == 2) {
                Object panel = findOpenPanel("thermal_sim");
                if (panel == null) throw new IllegalStateException("thermal_sim closed unexpectedly");
                if (stageTicks < 8) return;
                String preset = String.valueOf(panel.getClass().getMethod("getPresetId").invoke(panel));
                if (!"thermal_storage".equals(preset)) {
                    throw new IllegalStateException("Expected preset thermal_storage, got " + preset);
                }
                if (!ProbeCommon.captureGuiScreenshot("GTQT_PHASE2D2",
                        new File(shotDir, "02_thermal_sim_thermal_storage_ab_mui2.png"), null, s -> true)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                clickNamedWidget(panel, "preset_valve_isolation");
                String valvePreset = String.valueOf(panel.getClass().getMethod("getPresetId").invoke(panel));
                if (!"valve_isolation".equals(valvePreset)) {
                    throw new IllegalStateException("Expected preset valve_isolation, got " + valvePreset);
                }
                Object beforeB = panel.getClass().getMethod("getResultB").invoke(panel);
                clickNamedWidget(panel, "b_tank_volume");
                Object afterB = panel.getClass().getMethod("getResultB").invoke(panel);
                if (beforeB == null || afterB == null) {
                    throw new IllegalStateException("Null simulator result after interaction");
                }
                LOGGER.info("GTQT_PHASE2D2_SIM_INTERACTION_OK preset=" + valvePreset);
                mcCls.getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen")).invoke(mc, (Object) null);
                clientStage = 3;
                stageTicks = 0;
                return;
            }

            if (clientStage == 3) {
                if (stageTicks < 5) return;
                rightClickBlock(mc, world, player, chamberPos);
                clientStage = 4;
                stageTicks = 0;
                return;
            }

            if (clientStage == 4) {
                Object curScreen = currentModularScreen();
                if (curScreen == null) {
                    if (stageTicks > 160) throw new IllegalStateException("Vacuum chamber GUI never opened");
                    return;
                }
                Object details = findOpenPanel("gtqtcore_pressure_details");
                if (details == null) {
                    if (stageTicks == 5 || stageTicks == 20) {
                        openSyncedPanel(curScreen, "gtqtcore_pressure_details");
                    }
                    if (stageTicks > 160) throw new IllegalStateException("gtqtcore_pressure_details never opened");
                    return;
                }
                if (stageTicks < 45) return;
                Object chart = findWidgetByName(details, "pressure_chart");
                if (chart == null) throw new IllegalStateException("Missing pressure_chart widget");
                Object history = chart.getClass().getMethod("getHistory").invoke(chart);
                int samples = (Integer) history.getClass().getMethod("size").invoke(history);
                if (samples < 2) throw new IllegalStateException("Expected >=2 trend samples, got " + samples);
                clickNamedWidget(details, "trace_gas");
                clickNamedWidget(details, "trend_pause");
                boolean paused = (Boolean) chart.getClass().getMethod("isPaused").invoke(chart);
                if (!paused) throw new IllegalStateException("trend_pause did not pause chart");
                clickNamedWidget(details, "trend_pause");
                if (!ProbeCommon.captureGuiScreenshot("GTQT_PHASE2D2",
                        new File(shotDir, "03_pressure_trend_and_subpanel_mui2.png"), chamberPos, s -> true)) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                clickNamedWidget(details, "sim_open");
                Object subSim = findOpenPanel("thermal_sim");
                if (subSim == null) throw new IllegalStateException("sim_open did not open local thermal_sim subpanel");
                Object container = curScreen.getClass().getMethod("getContainer").invoke(curScreen);
                if (container == null) throw new IllegalStateException("Machine container lost when opening subpanel");
                LOGGER.info("GTQT_PHASE2D2_TREND_AND_SUBPANEL_OK samples=" + samples + " subpanel=thermal_sim");
                disconnectToMenu(mc, world);
                clientStage = 5;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage == 5) {
                if (world != null) {
                    if (++closedTicks > 200) throw new IllegalStateException("Client failed to unload world");
                    return;
                }
                if (++closedTicks == 20) {
                    LOGGER.info("GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=20");
                }
                if (closedTicks >= 20 && ++menuTicks >= 5) {
                    LOGGER.info("GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=5");
                    clientDone = true;
                    mcCls.getMethod("func_71400_g").invoke(mc);
                }
            }
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_PHASE2D2_CLIENT_FAILED error=" + t, t);
        }
    }

    private void failClient(String reason) {
        clientFailed = true;
        LOGGER.error("GTQT_PHASE2D2_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
            // Shutdown attempted; host abort_check will also terminate immediately.
        }
    }

    private void verifyVacuumOracle(Object panel) throws Exception {
        Object resA = panel.getClass().getMethod("getResultA").invoke(panel);
        Object resB = panel.getClass().getMethod("getResultB").invoke(panel);
        double pumpA = readDoubleFieldOrGetter(resA, "firstPumpdownSeconds");
        double pumpB = readDoubleFieldOrGetter(resB, "firstPumpdownSeconds");
        if (!(pumpA > 1.0D && pumpB > pumpA)) {
            throw new IllegalStateException("Vacuum buffer oracle violated: pumpA=" + pumpA + " pumpB=" + pumpB);
        }
    }

    private static double readDoubleFieldOrGetter(Object obj, String name) throws Exception {
        try {
            return obj.getClass().getField(name).getDouble(obj);
        } catch (NoSuchFieldException ignored) {
            String cap = Character.toUpperCase(name.charAt(0)) + name.substring(1);
            try {
                return ((Number) obj.getClass().getMethod("get" + cap).invoke(obj)).doubleValue();
            } catch (NoSuchMethodException ignored2) {
                return ((Number) obj.getClass().getMethod(name).invoke(obj)).doubleValue();
            }
        }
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

    private static Object getMainPanel(Object screen) throws Exception {
        Object pm = screen.getClass().getMethod("getPanelManager").invoke(screen);
        return pm.getClass().getMethod("getMainPanel").invoke(pm);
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

    private static void rightClickBlock(Object mc, Object world, Object player, Object pos) throws Exception {
        Object controller = mc.getClass().getField("field_71442_b").get(mc);
        Object facing = facingByName(ProbeCommon.enumFacings(), "NORTH");
        Object vec = Class.forName("net.minecraft.util.math.Vec3d")
                .getConstructor(double.class, double.class, double.class)
                .newInstance(RIG_X + 0.5D, RIG_Y + 0.5D, RIG_Z);
        Object hand = Class.forName("net.minecraft.util.EnumHand").getEnumConstants()[0];
        controller.getClass().getMethod("func_187099_a",
                Class.forName("net.minecraft.client.entity.EntityPlayerSP"),
                Class.forName("net.minecraft.client.multiplayer.WorldClient"),
                pos.getClass(), facing.getClass(), vec.getClass(), hand.getClass())
                .invoke(controller, player, world, pos, facing, vec, hand);
    }

    private static void disconnectToMenu(Object mc, Object world) throws Exception {
        world.getClass().getMethod("func_72882_A").invoke(world);
        mc.getClass().getMethod("func_71403_a", Class.forName("net.minecraft.client.multiplayer.WorldClient"))
                .invoke(mc, (Object) null);
        Object menu = Class.forName("net.minecraft.client.gui.GuiMainMenu").getConstructor().newInstance();
        mc.getClass().getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen")).invoke(mc, menu);
    }
}
