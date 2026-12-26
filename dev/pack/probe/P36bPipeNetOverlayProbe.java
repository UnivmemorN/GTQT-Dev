package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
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

@Mod(modid = "gtqt_p36b_probe", name = "GTQT P3.6-B Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public class P36bPipeNetOverlayProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p36b_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p36b.probe");

    private static final int BASE_X = 24;
    private static final int BASE_Y = 5;
    private static final int BASE_Z = 24;

    private static final int HEAT_ANCHOR_X = BASE_X;
    private static final int HEAT_ANCHOR_Y = BASE_Y + 1;
    private static final int HEAT_ANCHOR_Z = BASE_Z;

    private static final int PRES_ANCHOR_X = BASE_X + 7;
    private static final int PRES_ANCHOR_Y = BASE_Y + 1;
    private static final int PRES_ANCHOR_Z = BASE_Z;

    private static final double HEAT_VIEW_X = HEAT_ANCHOR_X + 0.8;
    private static final double HEAT_VIEW_Y = 4.0;
    private static final double HEAT_VIEW_Z = BASE_Z + 7.0;

    private static final double PRES_VIEW_X = PRES_ANCHOR_X + 1.0;
    private static final double PRES_VIEW_Y = 4.0;
    private static final double PRES_VIEW_Z = BASE_Z + 7.5;

    private boolean serverRigDone;
    private boolean serverRigFailed;
    private int serverTicks;
    private Object heatSourceHatch;
    private Object heatSinkHatch;
    private Object pressurePump;
    private Object pressureChamber;

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private boolean hudEnabled;
    private int presReadyTicks;
    private int clientStage;
    private int stageTicks;
    private BufferedImage heatOffBaseline;
    private BufferedImage heatFlowImage;
    private BufferedImage heatTempImage;
    private BufferedImage heatBottleImage;
    private BufferedImage presOffBaseline;
    private BufferedImage presLayerImage;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P36B_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        loadComplete = true;
    }

    @Mod.EventHandler
    public void onServerStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            verifyDedicatedServerPreflight();
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P36B_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyDedicatedServerPreflight() throws Exception {
        Class<?> condCls = Class.forName("gregtech.common.pipelike.heat.tile.TileEntityHeatConductor");
        condCls.getMethod("getHeatTelemetry");
        Class<?> telCls = Class.forName("gregtech.common.pipelike.heat.net.HeatNetHandler$Telemetry");
        telCls.getMethod("getTransferredHu", long.class);
        telCls.getMethod("getOutMask", long.class);
        telCls.getMethod("isThrottled", long.class);
        telCls.getMethod("isOverheated", long.class);

        Class<?> qhApiCls = Class.forName("meowmel.quantumhue.api.QuantumHuePageApi");
        Boolean openedOnServer = (Boolean) qhApiCls.getMethod("openClientPage", String.class)
                .invoke(null, "gtqtcore:pipenet_monitor");
        if (Boolean.TRUE.equals(openedOnServer)) {
            throw new IllegalStateException("QuantumHuePageApi.openClientPage must return false on dedicated server");
        }

        Class<?> snapCls = Class.forName("meowmel.gtqtcore.api.pipenet.PipeNetSnapshot");
        Class<?> planCls = Class.forName("meowmel.gtqtcore.api.pipenet.PipeNetPlanner");
        Class<?> codecCls = Class.forName("meowmel.gtqtcore.api.pipenet.PipeNetDeltaCodec");
        int maxSegs = planCls.getField("MAX_SEGMENTS").getInt(null);
        int radius = planCls.getField("RADIUS").getInt(null);
        if (maxSegs != 128 || radius != 32) {
            throw new IllegalStateException("Unexpected PipeNetPlanner budget: maxSegs=" + maxSegs + " radius=" + radius);
        }
        Class.forName("meowmel.gtqtcore.common.pipenet.PipeNetSubscriptions");
        Class.forName("meowmel.gtqtcore.common.pipenet.PipeNetSampler");
        Class.forName("meowmel.gtqtcore.common.pipenet.PressureExchangeTracker");

        int[] xs = new int[129];
        int[] ys = new int[129];
        int[] zs = new int[129];
        for (int i = 0; i < 129; i++) {
            xs[i] = i % 16;
            ys[i] = i / 16;
            zs[i] = 0;
        }
        snapCls.getField("OVERHEATED");
        codecCls.getMethod("encode", snapCls, snapCls);
        LOGGER.info("GTQT_P36B_PREFLIGHT_OK maxSegments=" + maxSegs + " radius=" + radius + " qhServerSafe=true");
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.phase != TickEvent.Phase.END || serverRigFailed) return;
        try {
            Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) return;
            Object playerList = server.getClass().getMethod("func_184103_al").invoke(server);
            List<?> players = (List<?>) playerList.getClass().getMethod("func_181057_v").invoke(playerList);
            if (players.isEmpty()) return;

            if (serverRigDone) {
                maintainServerRigs();
                return;
            }
            if (++serverTicks < 10) return;

            Object player = players.get(0);
            Object world = player.getClass().getField("field_70170_p").get(player);
            world.getClass().getMethod("func_72877_b", long.class).invoke(world, 6000L);
            buildHeatRig(world);
            buildPressureRig(world, player);
            player.getClass().getMethod("func_70634_a", double.class, double.class, double.class)
                    .invoke(player, HEAT_VIEW_X, HEAT_VIEW_Y, HEAT_VIEW_Z);
            serverRigDone = true;
            LOGGER.info("GTQT_P36B_SERVER_RIG_OK heatAnchor=" + HEAT_ANCHOR_X + "," + HEAT_ANCHOR_Y + "," + HEAT_ANCHOR_Z
                    + " presAnchor=" + PRES_ANCHOR_X + "," + PRES_ANCHOR_Y + "," + PRES_ANCHOR_Z);
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P36B_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildHeatRig(Object world) throws Exception {
        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> mats = Class.forName("gregtech.api.unification.material.Materials");
        Object[] facings = ProbeCommon.enumFacings();
        Object north = facingByName(facings, "NORTH");
        Object south = facingByName(facings, "SOUTH");
        Object east = facingByName(facings, "EAST");
        Object west = facingByName(facings, "WEST");
        Object up = facingByName(facings, "UP");
        Object down = facingByName(facings, "DOWN");

        Object steel = mats.getField("Steel").get(null);
        Object invar = mats.getField("Invar").get(null);
        Object copper = mats.getField("Copper").get(null);

        clearAir(world, BASE_X - 4, BASE_Y, BASE_Z - 3, BASE_X + 14, BASE_Y + 5, BASE_Z + 9);

        Object outHeatTemplate = Array.get(gtMtes.getField("HEAT_OUTPUT_HATCH").get(null), 3);
        Object inHeatTemplate = Array.get(gtMtes.getField("HEAT_INPUT_HATCH").get(null), 3);
        heatSourceHatch = placeMte(world, HEAT_ANCHOR_X - 1, HEAT_ANCHOR_Y, HEAT_ANCHOR_Z, outHeatTemplate, east);

        placeHeatConductor(world, ProbeCommon.newBlockPos(HEAT_ANCHOR_X, HEAT_ANCHOR_Y, HEAT_ANCHOR_Z), steel, 0, west, east, up);
        placeHeatConductor(world, ProbeCommon.newBlockPos(HEAT_ANCHOR_X, HEAT_ANCHOR_Y + 1, HEAT_ANCHOR_Z), copper, 0, down, up, null);
        placeMte(world, HEAT_ANCHOR_X, HEAT_ANCHOR_Y + 2, HEAT_ANCHOR_Z, inHeatTemplate, down);
        placeHeatConductor(world, ProbeCommon.newBlockPos(HEAT_ANCHOR_X + 1, HEAT_ANCHOR_Y, HEAT_ANCHOR_Z), steel, 0, west, east, null);
        placeHeatConductor(world, ProbeCommon.newBlockPos(HEAT_ANCHOR_X + 2, HEAT_ANCHOR_Y, HEAT_ANCHOR_Z), invar, 5, west, south, null);
        heatSinkHatch = placeMte(world, HEAT_ANCHOR_X + 2, HEAT_ANCHOR_Y, HEAT_ANCHOR_Z + 1, inHeatTemplate, north);

        maintainHeatRig();
    }

    private void buildPressureRig(Object world, Object player) throws Exception {
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object[] facings = ProbeCommon.enumFacings();
        Object north = facingByName(facings, "NORTH");
        Object south = facingByName(facings, "SOUTH");
        Object east = facingByName(facings, "EAST");
        Object west = facingByName(facings, "WEST");

        placePressurePipe(world, ProbeCommon.newBlockPos(PRES_ANCHOR_X, PRES_ANCHOR_Y, PRES_ANCHOR_Z), 0, east, south, north);
        placePressurePipe(world, ProbeCommon.newBlockPos(PRES_ANCHOR_X + 1, PRES_ANCHOR_Y, PRES_ANCHOR_Z), 0, west, south, east);
        placePressurePipe(world, ProbeCommon.newBlockPos(PRES_ANCHOR_X, PRES_ANCHOR_Y, PRES_ANCHOR_Z + 1), 0, north, east, null);
        placePressurePipe(world, ProbeCommon.newBlockPos(PRES_ANCHOR_X + 1, PRES_ANCHOR_Y, PRES_ANCHOR_Z + 1), 0, north, west, south);
        placePressurePipe(world, ProbeCommon.newBlockPos(PRES_ANCHOR_X + 2, PRES_ANCHOR_Y, PRES_ANCHOR_Z), 0, west, null, null);

        attachValveCover(world, player, ProbeCommon.newBlockPos(PRES_ANCHOR_X + 1, PRES_ANCHOR_Y, PRES_ANCHOR_Z),
                east, "COVER_PRESSURE_ISOLATION_VALVE", "pressure.isolation");

        Object pumpTemplate = Array.get(coreMtes.getField("PRESSURE_PUMP").get(null), 0);
        pressurePump = placeMte(world, PRES_ANCHOR_X, PRES_ANCHOR_Y, PRES_ANCHOR_Z - 1, pumpTemplate, north);
        pressurePump.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(pressurePump, south);
        pressurePump.getClass().getMethod("toggleMuffled").invoke(pressurePump);

        Object tankTemplate = Array.get(coreMtes.getField("GAS_TANK").get(null), 1);
        pressureChamber = placeMte(world, PRES_ANCHOR_X + 1, PRES_ANCHOR_Y, PRES_ANCHOR_Z + 2, tankTemplate, south);
        pressureChamber.getClass().getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(pressureChamber, north);

        topUpEnergy(pressurePump);
    }

    private void maintainServerRigs() throws Exception {
        maintainHeatRig();
        topUpEnergy(pressurePump);
        if (pressureChamber != null) {
            Object pCap = pressureChamber.getClass().getMethod("getPressureContainer").invoke(pressureChamber);
            double pressure = ((Number) pCap.getClass().getMethod("getPressure").invoke(pCap)).doubleValue();
            double volume = ((Number) pCap.getClass().getMethod("getVolume").invoke(pCap)).doubleValue();
            if (pressure < 80000.0) {
                pCap.getClass().getMethod("setParticles", double.class).invoke(pCap, volume * 95000.0);
            }
        }
    }

    private void maintainHeatRig() throws Exception {
        if (heatSourceHatch != null) {
            Object cap = getHeatCap(heatSourceHatch);
            if (cap != null) {
                long capMax = ((Number) cap.getClass().getMethod("getHeatCapacity").invoke(cap)).longValue();
                long stored = ((Number) cap.getClass().getMethod("getHeatStored").invoke(cap)).longValue();
                long target = (capMax * 9L) / 10L;
                if (stored < target) {
                    cap.getClass().getMethod("changeHeat", long.class).invoke(cap, target - stored);
                }
                int maxTemp = ((Number) cap.getClass().getMethod("getMaxTemperature").invoke(cap)).intValue();
                int curTemp = ((Number) cap.getClass().getMethod("getTemperature").invoke(cap)).intValue();
                if (curTemp < maxTemp) {
                    cap.getClass().getMethod("setTemperature", int.class).invoke(cap, maxTemp);
                }
            }
        }
        if (heatSinkHatch != null) {
            Object cap = getHeatCap(heatSinkHatch);
            if (cap != null) {
                long stored = ((Number) cap.getClass().getMethod("getHeatStored").invoke(cap)).longValue();
                if (stored > 1000L) {
                    cap.getClass().getMethod("changeHeat", long.class).invoke(cap, -(stored - 500L));
                }
            }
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

            if (world == null || player == null) {
                if (clientStage >= 10) {
                    handleDisconnect(mcCls, mc, screen, world);
                } else {
                    connectIfAtMainMenu(mc, screen);
                }
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 30) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p36b user=" + name);
                }
                return;
            }

            File shotDir = new File(System.getProperty("gtqt.p36b.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            Class<?> clientCls = Class.forName("meowmel.gtqtcore.client.pipenet.PipeNetClient");

            if (clientStage <= 5 && screen != null) {
                mcCls.getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen"))
                        .invoke(mc, (Object) null);
                stageTicks = 0;
                return;
            }

            if (clientStage == 0) {
                Object anchorPos = ProbeCommon.newBlockPos(HEAT_ANCHOR_X, HEAT_ANCHOR_Y, HEAT_ANCHOR_Z);
                if (ProbeCommon.getTileEntity(world, anchorPos) == null) {
                    if (stageTicks > 300) throw new IllegalStateException("Heat rig never synced to client");
                    return;
                }
                moveAndAimClient(player, HEAT_VIEW_X, HEAT_VIEW_Y, HEAT_VIEW_Z,
                        HEAT_ANCHOR_X + 0.5, HEAT_ANCHOR_Y + 0.5, HEAT_ANCHOR_Z + 0.5);
                if (stageTicks < 25) return;
                heatOffBaseline = grabWorldFramebuffer(mcCls, mc);
                clientCls.getMethod("select", int.class).invoke(null, 1);
                clientStage = 1;
                stageTicks = 0;
                return;
            }

            if (clientStage == 1) {
                moveAndAimClient(player, HEAT_VIEW_X, HEAT_VIEW_Y, HEAT_VIEW_Z,
                        HEAT_ANCHOR_X + 0.5, HEAT_ANCHOR_Y + 0.5, HEAT_ANCHOR_Z + 0.5);
                Object snap = clientCls.getMethod("snapshot").invoke(null);
                if (snap == null || !hasActiveHeatTelemetry(snap)) {
                    if (stageTicks > 200) {
                        throw new IllegalStateException("Timed out waiting for active heat snapshot: " + describeSnapshot(snap));
                    }
                    return;
                }
                if (!hudEnabled) {
                    hudEnabled = true;
                    clientCls.getMethod("toggleHud").invoke(null);
                    stageTicks = 0;
                    return;
                }
                if (stageTicks < 15) return;
                heatFlowImage = saveWorldScreenshot(mcCls, mc, "GTQT_P36B",
                        new File(shotDir, "01_pipenet_heat_flow_3d_hud.png"));
                int diffOffFlow = diffPixels(heatOffBaseline, heatFlowImage);
                if (diffOffFlow < 150) {
                    throw new IllegalStateException("HEAT_FLOW overlay did not visibly render over OFF baseline (diff=" + diffOffFlow + ")");
                }
                LOGGER.info("GTQT_P36B_HEAT_TELEMETRY_OK diffVsOff=" + diffOffFlow);
                clientCls.getMethod("select", int.class).invoke(null, 2);
                clientStage = 2;
                stageTicks = 0;
                return;
            }

            if (clientStage == 2) {
                moveAndAimClient(player, HEAT_VIEW_X, HEAT_VIEW_Y, HEAT_VIEW_Z,
                        HEAT_ANCHOR_X + 0.5, HEAT_ANCHOR_Y + 0.5, HEAT_ANCHOR_Z + 0.5);
                if (stageTicks < 10) return;
                heatTempImage = saveWorldScreenshot(mcCls, mc, "GTQT_P36B",
                        new File(shotDir, "02_pipenet_temperature_3d.png"));
                int diffFlowTemp = diffPixels(heatFlowImage, heatTempImage);
                if (diffFlowTemp < 100) {
                    throw new IllegalStateException("TEMPERATURE layer did not visibly differ from HEAT_FLOW (diff=" + diffFlowTemp + ")");
                }
                clientCls.getMethod("select", int.class).invoke(null, 8);
                clientStage = 3;
                stageTicks = 0;
                return;
            }

            if (clientStage == 3) {
                moveAndAimClient(player, HEAT_VIEW_X, HEAT_VIEW_Y, HEAT_VIEW_Z,
                        HEAT_ANCHOR_X + 0.5, HEAT_ANCHOR_Y + 0.5, HEAT_ANCHOR_Z + 0.5);
                if (stageTicks < 10) return;
                heatBottleImage = saveWorldScreenshot(mcCls, mc, "GTQT_P36B",
                        new File(shotDir, "03_pipenet_bottleneck_3d.png"));
                int diffTempBottle = diffPixels(heatTempImage, heatBottleImage);
                if (diffTempBottle < 80) {
                    throw new IllegalStateException("BOTTLENECK layer did not visibly differ from TEMPERATURE (diff=" + diffTempBottle + ")");
                }
                clientCls.getMethod("off").invoke(null);
                clientStage = 4;
                stageTicks = 0;
                return;
            }

            if (clientStage == 4) {
                moveAndAimClient(player, PRES_VIEW_X, PRES_VIEW_Y, PRES_VIEW_Z,
                        PRES_ANCHOR_X + 0.5, PRES_ANCHOR_Y + 0.5, PRES_ANCHOR_Z + 1.5);
                if (stageTicks < 15) return;
                if (clientCls.getMethod("snapshot").invoke(null) != null) {
                    throw new IllegalStateException("PipeNetClient.off() did not clear snapshot");
                }
                presOffBaseline = grabWorldFramebuffer(mcCls, mc);
                clientCls.getMethod("select", int.class).invoke(null, 4);
                clientStage = 5;
                stageTicks = 0;
                return;
            }

            if (clientStage == 5) {
                moveAndAimClient(player, PRES_VIEW_X, PRES_VIEW_Y, PRES_VIEW_Z,
                        PRES_ANCHOR_X + 0.5, PRES_ANCHOR_Y + 0.5, PRES_ANCHOR_Z + 1.5);
                Object snap = clientCls.getMethod("snapshot").invoke(null);
                if (snap == null || !hasActivePressureTelemetry(snap)) {
                    presReadyTicks = 0;
                    if (stageTicks > 200) {
                        throw new IllegalStateException("Timed out waiting for active pressure snapshot: " + describeSnapshot(snap));
                    }
                    return;
                }
                if (++presReadyTicks < 25) return;
                presLayerImage = saveWorldScreenshot(mcCls, mc, "GTQT_P36B",
                        new File(shotDir, "04_pipenet_pressure_3d_hud.png"));
                int diffPres = diffPixels(presOffBaseline, presLayerImage);
                if (diffPres < 150) {
                    throw new IllegalStateException("PRESSURE overlay did not visibly render over OFF baseline (diff=" + diffPres + ")");
                }
                LOGGER.info("GTQT_P36B_PRESSURE_TELEMETRY_OK diffVsOff=" + diffPres);
                clientCls.getMethod("openPage").invoke(null);
                clientStage = 6;
                stageTicks = 0;
                return;
            }

            if (clientStage == 6) {
                Class<?> extScreenCls = Class.forName("meowmel.quantumhue.page.ExtensionPageScreen");
                if (!extScreenCls.isInstance(screen)) {
                    if (stageTicks > 100) throw new IllegalStateException("QuantumHue ExtensionPageScreen did not open: " + screen);
                    return;
                }
                if (stageTicks < 15) return;
                if (!captureScreenScreenshot(mcCls, mc, "GTQT_P36B",
                        new File(shotDir, "05_quantumhue_pipenet_monitor_page.png"), extScreenCls)) {
                    failClient("Screenshot 05 failed");
                    return;
                }
                LOGGER.info("GTQT_P36B_QUANTUMHUE_PAGE_OK screen=" + extScreenCls.getSimpleName());
                mcCls.getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen")).invoke(mc, (Object) null);
                clientCls.getMethod("off").invoke(null);
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientStage = 10;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage >= 10) {
                handleDisconnect(mcCls, mc, screen, world);
            }
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_P36B_CLIENT_FAILED error=" + t, t);
        }
    }

    private boolean hasActiveHeatTelemetry(Object snap) throws Exception {
        boolean isPressure = snap.getClass().getField("pressure").getBoolean(snap);
        if (isPressure) return false;
        List<?> nodes = (List<?>) snap.getClass().getField("nodes").get(snap);
        boolean sawFlow = false;
        boolean sawOverheat = false;
        int overheatBit = Class.forName("meowmel.gtqtcore.api.pipenet.PipeNetSnapshot").getField("OVERHEATED").getInt(null);
        for (Object n : nodes) {
            Class<?> nc = n.getClass();
            double flow = nc.getField("hu").getDouble(n);
            int outMask = nc.getField("outMask").getInt(n);
            int flags = nc.getField("flags").getInt(n);
            if (flow > 0.0 && outMask != 0) sawFlow = true;
            if ((flags & overheatBit) != 0) sawOverheat = true;
        }
        return sawFlow && sawOverheat;
    }

    private boolean hasActivePressureTelemetry(Object snap) throws Exception {
        boolean isPressure = snap.getClass().getField("pressure").getBoolean(snap);
        if (!isPressure) return false;
        List<?> nodes = (List<?>) snap.getClass().getField("nodes").get(snap);
        int endpointBit = Class.forName("meowmel.gtqtcore.api.pipenet.PipeNetSnapshot").getField("ENDPOINT").getInt(null);
        boolean sawValve = false;
        boolean sawEndpointExchange = false;
        int pipeCount = 0;
        for (Object n : nodes) {
            Class<?> nc = n.getClass();
            int flags = nc.getField("flags").getInt(n);
            int valves = nc.getField("valves").getInt(n);
            double exchange = nc.getField("exchange").getDouble(n);
            boolean isEndpoint = (flags & endpointBit) != 0;
            if (!isEndpoint) {
                pipeCount++;
                if (exchange != 0.0 || nc.getField("outMask").getInt(n) != 0) {
                    throw new IllegalStateException("Physical honesty violated: internal pressure pipe had directional flow!");
                }
            } else if (exchange != 0.0) {
                sawEndpointExchange = true;
            }
            if (valves != 0) sawValve = true;
        }
        return pipeCount >= 4 && sawValve && sawEndpointExchange;
    }

    private static String describeSnapshot(Object snap) {
        if (snap == null) return "null";
        try {
            boolean isPressure = snap.getClass().getField("pressure").getBoolean(snap);
            List<?> nodes = (List<?>) snap.getClass().getField("nodes").get(snap);
            StringBuilder sb = new StringBuilder();
            sb.append("pressure=").append(isPressure).append(" nodes=").append(nodes.size()).append("[");
            for (int i = 0; i < Math.min(nodes.size(), 12); i++) {
                Object n = nodes.get(i);
                Class<?> nc = n.getClass();
                if (i > 0) sb.append("; ");
                sb.append("(").append(nc.getField("x").getInt(n)).append(",").append(nc.getField("y").getInt(n))
                        .append(",").append(nc.getField("z").getInt(n)).append(") flags=").append(nc.getField("flags").getInt(n))
                        .append(" hu=").append(nc.getField("hu").getDouble(n))
                        .append(" out=").append(nc.getField("outMask").getInt(n))
                        .append(" T=").append(nc.getField("temperature").getDouble(n))
                        .append(" P=").append(nc.getField("pressurePa").getDouble(n))
                        .append(" ex=").append(nc.getField("exchange").getDouble(n))
                        .append(" v=").append(nc.getField("valves").getInt(n));
            }
            sb.append("]");
            return sb.toString();
        } catch (Throwable t) {
            return snap + " (" + t + ")";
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

    private static BufferedImage grabWorldFramebuffer(Class<?> mcCls, Object mc) throws Exception {
        int width = mcCls.getField("field_71443_c").getInt(mc);
        int height = mcCls.getField("field_71440_d").getInt(mc);
        Object fbo = mcCls.getMethod("func_147110_a").invoke(mc);
        return (BufferedImage) Class.forName("net.minecraft.util.ScreenShotHelper")
                .getMethod("func_186719_a", int.class, int.class, Class.forName("net.minecraft.client.shader.Framebuffer"))
                .invoke(null, width, height, fbo);
    }

    private static BufferedImage saveWorldScreenshot(Class<?> mcCls, Object mc, String prefix, File file)
            throws Exception {
        Object gui = mcCls.getField("field_71462_r").get(mc);
        if (gui != null) {
            throw new IllegalStateException("Unexpected blocking screen during world capture " + file.getName() + ": " + gui);
        }
        BufferedImage image = grabWorldFramebuffer(mcCls, mc);
        verifyNonBlankAndWrite(image, prefix, file);
        return image;
    }

    private static boolean captureScreenScreenshot(Class<?> mcCls, Object mc, String prefix, File file,
                                                   Class<?> expectedScreenCls) {
        try {
            Object gui = mcCls.getField("field_71462_r").get(mc);
            if (!expectedScreenCls.isInstance(gui)) {
                throw new IllegalStateException("Expected screen " + expectedScreenCls.getName() + ", got " + gui);
            }
            BufferedImage image = grabWorldFramebuffer(mcCls, mc);
            verifyNonBlankAndWrite(image, prefix, file);
            return true;
        } catch (Throwable t) {
            LOGGER.error(prefix + "_SCREENSHOT_FAILED file=" + file + " error=" + t, t);
            return false;
        }
    }

    private static void verifyNonBlankAndWrite(BufferedImage image, String prefix, File file) throws IOException {
        int width = image.getWidth();
        int height = image.getHeight();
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

    private static int diffPixels(BufferedImage a, BufferedImage b) {
        int w = Math.min(a.getWidth(), b.getWidth());
        int h = Math.min(a.getHeight(), b.getHeight());
        int diff = 0;
        for (int y = 0; y < h; y += 2) {
            for (int x = 0; x < w; x += 2) {
                int ca = a.getRGB(x, y);
                int cb = b.getRGB(x, y);
                int dr = Math.abs(((ca >> 16) & 255) - ((cb >> 16) & 255));
                int dg = Math.abs(((ca >> 8) & 255) - ((cb >> 8) & 255));
                int db = Math.abs((ca & 255) - (cb & 255));
                if (dr + dg + db > 24) diff++;
            }
        }
        return diff;
    }

    private static void clearAir(Object world, int x0, int y0, int z0, int x1, int y1, int z1) throws Exception {
        Object airBlock = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        Object airState = airBlock.getClass().getMethod("func_176223_P").invoke(airBlock);
        Method setBlock = world.getClass().getMethod("func_180501_a",
                Class.forName("net.minecraft.util.math.BlockPos"),
                Class.forName("net.minecraft.block.state.IBlockState"), int.class);
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    setBlock.invoke(world, ProbeCommon.newBlockPos(x, y, z), airState, 3);
                }
            }
        }
    }

    private static Object placeMte(Object world, int x, int y, int z, Object blueprint, Object facing) throws Exception {
        Object machineBlock = Class.forName("gregtech.common.blocks.MetaBlocks").getField("MACHINE").get(null);
        Object state = machineBlock.getClass().getMethod("func_176223_P").invoke(machineBlock);
        Object pos = ProbeCommon.newBlockPos(x, y, z);
        world.getClass().getMethod("func_180501_a", pos.getClass(),
                Class.forName("net.minecraft.block.state.IBlockState"), int.class).invoke(world, pos, state, 3);
        Object holder = ProbeCommon.getTileEntity(world, pos);
        if (holder == null) throw new IllegalStateException("Missing MetaTileEntityHolder at " + pos);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object placed = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls).invoke(holder, blueprint);
        mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, facing);
        return placed;
    }

    private static void placeHeatConductor(Object world, Object pos, Object material, int ordinal,
                                           Object sideA, Object sideB, Object sideC) throws Exception {
        Object map = Class.forName("gregtech.common.blocks.MetaBlocks").getField("HEAT_CONDUCTOR").get(null);
        Object[] blocks = (Object[]) map.getClass().getMethod("get", Object.class).invoke(map, "gregtech");
        Object pipeBlock = blocks[ordinal];
        Object defaultState = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Class<?> matCls = Class.forName("gregtech.api.unification.material.Material");
        Object pipeStack = pipeBlock.getClass().getMethod("getItem", matCls).invoke(pipeBlock, material);
        Class<?> tilePipeBaseCls = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        world.getClass().getMethod("func_180501_a", pos.getClass(),
                Class.forName("net.minecraft.block.state.IBlockState"), int.class).invoke(world, pos, defaultState, 3);
        Object pipeTile = ProbeCommon.getTileEntity(world, pos);
        pipeBlock.getClass().getMethod("setTileEntityData", tilePipeBaseCls, pipeStack.getClass())
                .invoke(pipeBlock, pipeTile, pipeStack);
        Method setConn = pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class);
        if (sideA != null) setConn.invoke(pipeTile, sideA, true, false);
        if (sideB != null) setConn.invoke(pipeTile, sideB, true, false);
        if (sideC != null) setConn.invoke(pipeTile, sideC, true, false);
    }

    private static void placePressurePipe(Object world, Object pos, int ordinal,
                                          Object sideA, Object sideB, Object sideC) throws Exception {
        Object[] pipes = (Object[]) Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks")
                .getField("PRESSURE_PIPES").get(null);
        Object pipeBlock = pipes[ordinal];
        Object defaultState = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Object stack = pipeBlock.getClass().getMethod("getStackForm", int.class).invoke(pipeBlock, 1);
        Class<?> tilePipeBaseCls = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        world.getClass().getMethod("func_180501_a", pos.getClass(),
                Class.forName("net.minecraft.block.state.IBlockState"), int.class).invoke(world, pos, defaultState, 3);
        Object pipeTile = ProbeCommon.getTileEntity(world, pos);
        pipeBlock.getClass().getMethod("setTileEntityData", tilePipeBaseCls, stack.getClass())
                .invoke(pipeBlock, pipeTile, stack);
        Method setConn = pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class);
        if (sideA != null) setConn.invoke(pipeTile, sideA, true, false);
        if (sideB != null) setConn.invoke(pipeTile, sideB, true, false);
        if (sideC != null) setConn.invoke(pipeTile, sideC, true, false);
    }

    private static void attachValveCover(Object world, Object player, Object pos, Object side,
                                         String metaItemField, String coverPath) throws Exception {
        Object metaItem = Class.forName("meowmel.gtqtcore.common.items.GTQTMetaItems")
                .getField(metaItemField).get(null);
        Object stack = metaItem.getClass().getMethod("getStackForm").invoke(metaItem);
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Class<?> coverDefCls = Class.forName("gregtech.api.cover.CoverDefinition");
        Object rl = rlCls.getConstructor(String.class, String.class).newInstance("gtqtcore", coverPath);
        Object coverDef = coverDefCls.getMethod("getCoverById", rlCls).invoke(null, rl);
        Class<?> capCls = Class.forName("net.minecraftforge.common.capabilities.Capability");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object coverHolderCap = Class.forName("gregtech.api.capability.GregtechTileCapabilities")
                .getField("CAPABILITY_COVER_HOLDER").get(null);
        Object te = ProbeCommon.getTileEntity(world, pos);
        Object coverHolder = te.getClass().getMethod("getCapability", capCls, enumFacingCls)
                .invoke(te, coverHolderCap, null);
        Class<?> coverHolderCls = Class.forName("gregtech.api.cover.CoverHolder");
        Class<?> coverableViewCls = Class.forName("gregtech.api.cover.CoverableView");
        Class<?> coverCls = Class.forName("gregtech.api.cover.Cover");
        Object cover = coverDefCls.getMethod("createCover", coverableViewCls, enumFacingCls)
                .invoke(coverDef, coverHolder, side);
        coverCls.getMethod("onAttachment", coverableViewCls, enumFacingCls,
                Class.forName("net.minecraft.entity.player.EntityPlayer"),
                Class.forName("net.minecraft.item.ItemStack"))
                .invoke(cover, coverHolder, side, player, stack);
        coverHolderCls.getMethod("addCover", enumFacingCls, coverCls).invoke(coverHolder, side, cover);
    }

    private static Object getHeatCap(Object mte) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_HEAT_CONTAINER").get(null);
        return mte.getClass().getMethod("getCapability",
                Class.forName("net.minecraftforge.common.capabilities.Capability"),
                Class.forName("net.minecraft.util.EnumFacing")).invoke(mte, cap, null);
    }

    private static void topUpEnergy(Object mte) throws Exception {
        if (mte == null) return;
        Object energyCap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_ENERGY_CONTAINER").get(null);
        Object container = mte.getClass().getMethod("getCapability",
                Class.forName("net.minecraftforge.common.capabilities.Capability"),
                Class.forName("net.minecraft.util.EnumFacing")).invoke(mte, energyCap, null);
        if (container != null) {
            long cap = ((Number) container.getClass().getMethod("getEnergyCapacity").invoke(container)).longValue();
            long stored = ((Number) container.getClass().getMethod("getEnergyStored").invoke(container)).longValue();
            if (cap > stored) {
                container.getClass().getMethod("addEnergy", long.class).invoke(container, cap - stored);
            }
        }
    }

    private static Object facingByName(Object[] facings, String name) {
        for (Object f : facings) {
            if (name.equals(((Enum<?>) f).name())) return f;
        }
        throw new IllegalStateException("Missing EnumFacing " + name);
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
        LOGGER.error("GTQT_P36B_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }
}
