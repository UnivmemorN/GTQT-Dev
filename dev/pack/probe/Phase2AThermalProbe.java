package gtqtdev.phase2aprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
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

/** Non-shipped Cleanroom L3 acceptance probe compiled via raw javac without direct MC/mod imports. */
@Mod(modid = "gtqtphase2athermalprobe", version = "1", acceptableRemoteVersions = "*")
public final class Phase2AThermalProbe {

    private static final Logger LOGGER = LogManager.getLogger("gtqtphase2athermalprobe");
    private static final String USER = "Pack19Probe";
    private static final String HEAT_TREND_PANEL = "gregtech_heat_trend";

    private boolean enabled;
    private boolean loadComplete;

    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private int serverTicksAfterRig;
    private int serverGuiStage;
    private Object serverLeadCombustor;
    private Object serverLvHatch;
    private Object serverBronzeCombustor;
    private Object serverMvHatch;
    private Object serverPipeEmitterHatch;
    private Object serverPipeReceiverHatch;
    private Object serverRegulatorCover;
    private Object serverBoiler;
    private Object serverRadiator;
    private long serverPipeSourceInitialHu;
    private long serverPipeReceiverHuAt95 = -1L;
    private int serverPipeReceiverTempAt95 = -1;
    private boolean serverSummaryPrinted;

    private boolean clientFinished;
    private boolean clientConnectAttempted;
    private int clientMenuTicksBeforeConnect;
    private boolean clientReturningToMenu;
    private Object clientClosingNetwork;
    private int clientClosedTicks;
    private int clientMenuTicks;
    private int clientValidChunkTicks;

    private int clientGuiStageCompleted;
    private int clientStageTicks;
    private boolean clientTrendPanelOpened;
    private boolean clientPopupCaptured;
    private int clientPopupCaptureTick;
    private String pendingScreenshotName;
    private int capturedScreenshots;

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        this.enabled = Boolean.getBoolean("gtqt.phase2a.probe");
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
        if (!enabled || serverRigFailed || event.phase != TickEvent.Phase.END) {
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
                buildServerTestRig(world, player);
                serverRigBuilt = true;
                return;
            }

            serverTicksAfterRig++;

            if (serverTicksAfterRig == 95) {
                serverPipeReceiverHuAt95 = queryHeatStored(serverPipeReceiverHatch);
                serverPipeReceiverTempAt95 = queryTemperature(serverPipeReceiverHatch);
            }

            if (serverTicksAfterRig == 125 && !serverSummaryPrinted) {
                verifyAndLogServerRig();
                serverSummaryPrinted = true;
            }

            if (serverTicksAfterRig == 130 && serverGuiStage == 0) {
                openMui2Gui(player, serverLeadCombustor);
                serverGuiStage = 1;
                LOGGER.info("GTQT_PHASE2A_SERVER_GUI stage=1 target=lead_coal_combustor");
                return;
            }

            if (serverTicksAfterRig == 290 && serverGuiStage == 1) {
                openMui2Gui(player, serverBoiler);
                serverGuiStage = 2;
                LOGGER.info("GTQT_PHASE2A_SERVER_GUI stage=2 target=heat_steam_boiler");
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_PHASE2A_SERVER_RIG_FAILED error=" + t.getClass().getName() + ":" + t.getMessage(), t);
        }
    }

    private void buildServerTestRig(Object world, Object player) throws Exception {
        int baseX = (int) Math.floor(getField(player, "field_70165_t", "posX").getDouble(player)) + 5;
        int baseY = Math.max(5, (int) Math.floor(getField(player, "field_70163_u", "posY").getDouble(player)));
        int baseZ = (int) Math.floor(getField(player, "field_70161_v", "posZ").getDouble(player)) + 5;

        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Object north = enumFacingCls.getField("NORTH").get(null);
        Object south = enumFacingCls.getField("SOUTH").get(null);
        Object east = enumFacingCls.getField("EAST").get(null);
        Object west = enumFacingCls.getField("WEST").get(null);
        Object down = enumFacingCls.getField("DOWN").get(null);

        Class<?> gtqtMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");

        Object[] coalCombustors = (Object[]) gtqtMtes.getField("COAL_COMBUSTOR").get(null);
        Object[] heatInputHatches = (Object[]) gtMtes.getField("HEAT_INPUT_HATCH").get(null);
        Object[] heatOutputHatches = (Object[]) gtMtes.getField("HEAT_OUTPUT_HATCH").get(null);

        Object leadPos = newBlockPos(baseX, baseY, baseZ);
        Object lvHatchPos = newBlockPos(baseX, baseY + 1, baseZ);
        serverLeadCombustor = placeMetaTileEntity(world, leadPos, coalCombustors[0], north);
        serverLvHatch = placeMetaTileEntity(world, lvHatchPos, heatInputHatches[1], down);
        insertCoalFuel(serverLeadCombustor, 16);

        Object bronzePos = newBlockPos(baseX, baseY, baseZ + 2);
        Object mvHatchPos = newBlockPos(baseX, baseY + 1, baseZ + 2);
        serverBronzeCombustor = placeMetaTileEntity(world, bronzePos, coalCombustors[1], north);
        serverMvHatch = placeMetaTileEntity(world, mvHatchPos, heatInputHatches[2], down);
        insertCoalFuel(serverBronzeCombustor, 16);

        verifyFourConductorMaterials();
        Object emitterPos = newBlockPos(baseX, baseY, baseZ + 5);
        Object receiverPos = newBlockPos(baseX + 11, baseY, baseZ + 5);
        serverPipeEmitterHatch = placeMetaTileEntity(world, emitterPos, heatOutputHatches[3], east);
        serverPipeReceiverHatch = placeMetaTileEntity(world, receiverPos, heatInputHatches[3], west);

        Object invar = Class.forName("gregtech.api.unification.material.Materials").getField("Invar").get(null);
        placeHeatConductorRun(world, baseX + 1, baseY, baseZ + 5, 10, invar, true, west, east);

        seedHatchHeat(serverPipeEmitterHatch, 25_000L, 1273);
        serverPipeSourceInitialHu = queryHeatStored(serverPipeEmitterHatch);
        serverRegulatorCover = tryAttachHeatRegulatorCover(serverPipeReceiverHatch, west, 80L, 500);
        if (serverRegulatorCover == null) {
            throw new IllegalStateException("Failed to attach CoverHeatRegulator on receiver WEST face");
        }
        int configuredCapK = (Integer) invokeNoArg(serverRegulatorCover, "getMaxAllowedTargetTempK");
        long configuredFlux = (Long) invokeNoArg(serverRegulatorCover, "getMaxFluxHuPerTick");
        if (configuredCapK != 500 || configuredFlux != 80L) {
            throw new IllegalStateException("Unexpected CoverHeatRegulator setpoints: flux=" + configuredFlux
                    + " tempCapK=" + configuredCapK);
        }

        Object boilerSample = gtqtMtes.getField("HEAT_STEAM_BOILER").get(null);
        Object boilerPos = newBlockPos(baseX + 8, baseY, baseZ + 12);
        serverBoiler = placeMetaTileEntity(world, boilerPos, boilerSample, north);
        creativeAutoBuildMultiblock(player, serverBoiler);
        seedMultiblockInputHatches(serverBoiler, 4_000L, 673);

        Object radiatorSample = gtqtMtes.getField("HEAT_RADIATOR").get(null);
        Object radiatorPos = newBlockPos(baseX + 18, baseY, baseZ + 12);
        serverRadiator = placeMetaTileEntity(world, radiatorPos, radiatorSample, south);
        creativeAutoBuildMultiblock(player, serverRadiator);
        seedMultiblockInputHatches(serverRadiator, 1_000L, 673);

        LOGGER.info("GTQT_PHASE2A_RIG_BUILT origin=" + baseX + "," + baseY + "," + baseZ
                + " boilerFormed=" + invokeNoArg(serverBoiler, "isStructureFormed")
                + " radiatorFormed=" + invokeNoArg(serverRadiator, "isStructureFormed")
                + " regulatorAttached=" + (serverRegulatorCover != null));
    }

    private void verifyAndLogServerRig() throws Exception {
        int leadTemp = (Integer) invokeNoArg(serverLeadCombustor, "getCurrentTemperature");
        boolean leadReady = (Boolean) invokeNoArg(serverLeadCombustor, "isReadyToOutputHeat");
        long lvStored = queryHeatStored(serverLvHatch);
        int lvTemp = queryTemperature(serverLvHatch);

        int bronzeTemp = (Integer) invokeNoArg(serverBronzeCombustor, "getCurrentTemperature");
        boolean bronzeReady = (Boolean) invokeNoArg(serverBronzeCombustor, "isReadyToOutputHeat");
        long mvStored = queryHeatStored(serverMvHatch);
        int mvTemp = queryTemperature(serverMvHatch);

        long emitterNow = queryHeatStored(serverPipeEmitterHatch);
        int emitterTempNow = queryTemperature(serverPipeEmitterHatch);
        long receiverNow = queryHeatStored(serverPipeReceiverHatch);
        int receiverTemp = queryTemperature(serverPipeReceiverHatch);
        long pipeSpent = serverPipeSourceInitialHu - emitterNow;
        long postCapDeltaHu = receiverNow - serverPipeReceiverHuAt95;

        boolean defaultBoilerMain = (Boolean) invokeNoArg(serverBoiler, "isMainLoadPriority");
        String priorityBefore = queryThermalPriorityName(serverBoiler);
        serverBoiler.getClass().getMethod("setMainLoadPriority", boolean.class).invoke(serverBoiler, true);
        boolean toggledBoilerMain = (Boolean) invokeNoArg(serverBoiler, "isMainLoadPriority");
        String priorityAfter = queryThermalPriorityName(serverBoiler);

        long radiatorDissipated = (Long) invokeNoArg(serverRadiator, "getLastTickDissipatedHeat");
        String radiatorPriority = queryThermalPriorityName(serverRadiator);

        if (!leadReady || lvStored <= 0L || !bronzeReady || mvStored <= 0L) {
            throw new IllegalStateException("Direct bare-play combustor transfer failed: leadReady=" + leadReady
                    + " lvStored=" + lvStored + " bronzeReady=" + bronzeReady + " mvStored=" + mvStored);
        }
        if (pipeSpent <= 0L || receiverNow <= 0L || receiverNow > pipeSpent) {
            throw new IllegalStateException("10-block Invar pipe transfer conservation check failed: spent="
                    + pipeSpent + " received=" + receiverNow);
        }
        if (serverRegulatorCover == null || emitterTempNow < 1000) {
            throw new IllegalStateException("CoverHeatRegulator test source invalid: cover=" + serverRegulatorCover
                    + " emitterTempNow=" + emitterTempNow);
        }
        if (receiverTemp < 490 || receiverTemp > 500) {
            throw new IllegalStateException("CoverHeatRegulator 500K cap check failed: expected receiverTemp in [490..500]K, got "
                    + receiverTemp + "K (receivedHu=" + receiverNow + ")");
        }
        if (serverPipeReceiverHuAt95 <= 0L || postCapDeltaHu != 0L) {
            throw new IllegalStateException("CoverHeatRegulator continued drawing heat past 500K cap: huAt95="
                    + serverPipeReceiverHuAt95 + " huAt125=" + receiverNow + " postCapDeltaHu=" + postCapDeltaHu);
        }
        if (defaultBoilerMain || !toggledBoilerMain) {
            throw new IllegalStateException("Boiler MainLoadPriority toggle check failed");
        }

        LOGGER.info("GTQT_PHASE2A_DIRECT_OK leadTemp=" + leadTemp + " lvStored=" + lvStored + " lvTemp=" + lvTemp
                + " bronzeTemp=" + bronzeTemp + " mvStored=" + mvStored + " mvTemp=" + mvTemp);
        LOGGER.info("GTQT_PHASE2A_PIPE_COVER_OK material=invar length=10 insulated=true spentHu=" + pipeSpent
                + " receivedHu=" + receiverNow + " lossHu=" + (pipeSpent - receiverNow)
                + " emitterTemp=" + emitterTempNow + " receiverTemp=" + receiverTemp
                + " tempCapK=500 tempAt95K=" + serverPipeReceiverTempAt95
                + " clampedAt95Hu=" + serverPipeReceiverHuAt95 + " postCapDeltaHu=" + postCapDeltaHu
                + " coverActive=true");
        LOGGER.info("GTQT_PHASE2A_PRIORITY_OK boilerPriorityBefore=" + priorityBefore
                + " boilerPriorityAfter=" + priorityAfter + " radiatorPriority=" + radiatorPriority
                + " radiatorLastDissipated=" + radiatorDissipated);
        LOGGER.info("GTQT_PHASE2A_SERVER_RIG_OK ticks=125");
    }

    private void verifyFourConductorMaterials() throws Exception {
        Class<?> materialsCls = Class.forName("gregtech.api.unification.material.Materials");
        Class<?> propKeyCls = Class.forName("gregtech.api.unification.material.properties.PropertyKey");
        Object heatConductorKey = propKeyCls.getField("HEAT_CONDUCTOR").get(null);
        String[] required = {"Copper", "Steel", "Invar", "TungstenSteel"};
        for (String fieldName : required) {
            Object mat = materialsCls.getField(fieldName).get(null);
            boolean hasProp = (Boolean) mat.getClass().getMethod("hasProperty", propKeyCls).invoke(mat, heatConductorKey);
            if (!hasProp) {
                throw new IllegalStateException("Material missing PropertyKey.HEAT_CONDUCTOR: " + fieldName);
            }
        }
        Object[] types = (Object[]) Class.forName("gregtech.common.pipelike.heat.HeatConductorType")
                .getField("VALUES").get(null);
        if (types.length != 10) {
            throw new IllegalStateException("Expected 10 HeatConductorType ordinals, got " + types.length);
        }
        LOGGER.info("GTQT_PHASE2A_CONDUCTORS_OK materials=4 variants=" + types.length);
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) throws Exception {
        if (!enabled || clientFinished || event.phase != TickEvent.Phase.END) {
            return;
        }
        Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
        Object mc = mcCls.getMethod("func_71410_x").invoke(null);
        Object gui = mcCls.getField("field_71462_r").get(mc);
        Object world = mcCls.getField("field_71441_e").get(mc);
        Object player = mcCls.getField("field_71439_g").get(mc);

        if (dismissGroovyWarningIfPresent(mcCls, mc, gui, world, player)) {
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

        if (clientReturningToMenu) {
            handleClientDisconnectToMenu(mcCls, mc, gui);
            return;
        }

        if (gui != null && gui.getClass().getName().equals("net.minecraft.client.gui.GuiDisconnected")) {
            clientFinished = true;
            LOGGER.error("GTQT_PACK_CLIENT_FAILED reason=GuiDisconnected");
            mcCls.getMethod("func_71400_g").invoke(mc);
            return;
        }

        if (world == null || player == null || getField(player, "field_70173_aa", "ticksExisted").getInt(player) < 20) {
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
        if (gui != null && imuiScreenCls.isInstance(gui) && pendingScreenshotName == null) {
            Object modularScreen = imuiScreenCls.getMethod("getScreen").invoke(gui);
            clientStageTicks++;
            String stagePrefix = clientGuiStageCompleted == 0 ? "01_combustor" : "02_heat_boiler";
            if (clientStageTicks == 8) {
                pendingScreenshotName = stagePrefix + "_main_mui2.png";
            } else if (clientStageTicks == 14 && !clientTrendPanelOpened) {
                clientTrendPanelOpened = openHeatTrendPopup(modularScreen);
                LOGGER.info("GTQT_PHASE2A_CLIENT_TREND_PANEL stage=" + (clientGuiStageCompleted + 1)
                        + " opened=" + clientTrendPanelOpened);
            } else if (clientStageTicks >= 24 && clientStageTicks < 48 && clientTrendPanelOpened
                    && !isHeatTrendPopupOpen(modularScreen) && clientStageTicks % 10 == 0) {
                openHeatTrendPopup(modularScreen);
            } else if (clientStageTicks >= 48 && !clientPopupCaptured) {
                if (isHeatTrendPopupOpen(modularScreen)) {
                    pendingScreenshotName = stagePrefix + "_heat_trend_popup.png";
                    clientPopupCaptured = true;
                    clientPopupCaptureTick = clientStageTicks;
                } else if (clientStageTicks % 10 == 0) {
                    openHeatTrendPopup(modularScreen);
                }
            } else if (clientPopupCaptured && clientStageTicks >= clientPopupCaptureTick + 6) {
                modularScreen.getClass().getMethod("close").invoke(modularScreen);
                clientGuiStageCompleted++;
                clientStageTicks = 0;
                clientTrendPanelOpened = false;
                clientPopupCaptured = false;
                clientPopupCaptureTick = 0;
            }
            return;
        }

        if (clientValidChunkTicks >= 600 && (clientGuiStageCompleted < 2 || capturedScreenshots < 4)) {
            clientFinished = true;
            LOGGER.error("GTQT_PACK_CLIENT_FAILED reason=guiStageTimeout stage=" + clientGuiStageCompleted
                    + " screenshots=" + capturedScreenshots);
            mcCls.getMethod("func_71400_g").invoke(mc);
            return;
        }

        if (clientGuiStageCompleted >= 2 && capturedScreenshots >= 4 && clientValidChunkTicks >= 240) {
            UUID id = (UUID) player.getClass().getMethod("func_110124_au").invoke(player);
            if (!USER.equals(player.getClass().getMethod("func_70005_c_").invoke(player))
                    || !id.equals(UUID.nameUUIDFromBytes(("OfflinePlayer:" + USER).getBytes(StandardCharsets.UTF_8)))) {
                throw new IllegalStateException("Unexpected player identity " + id);
            }
            clientReturningToMenu = true;
            LOGGER.info("GTQT_PACK_CLIENT_OK phase=phase2a user=" + USER + " uuid=" + id
                    + " port=" + peer.getPort() + " screenshots=" + capturedScreenshots
                    + " validChunkTicks=" + clientValidChunkTicks);
            world.getClass().getMethod("func_72882_A").invoke(world);
            clientClosingNetwork = network;
        }
    }

    @SubscribeEvent
    public void onRenderTick(TickEvent.RenderTickEvent event) {
        if (!enabled || clientFinished || event.phase != TickEvent.Phase.END || pendingScreenshotName == null) {
            return;
        }
        String fileName = pendingScreenshotName;
        pendingScreenshotName = null;
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            int width = mcCls.getField("field_71443_c").getInt(mc);
            int height = mcCls.getField("field_71440_d").getInt(mc);
            Object fbo = mcCls.getMethod("func_147110_a").invoke(mc);
            Class<?> fboCls = Class.forName("net.minecraft.client.shader.Framebuffer");
            Class<?> helperCls = Class.forName("net.minecraft.util.ScreenShotHelper");
            BufferedImage img = (BufferedImage) helperCls
                    .getMethod("func_186719_a", int.class, int.class, fboCls)
                    .invoke(null, width, height, fbo);

            File dir = new File(System.getProperty("gtqt.phase2a.screenshots", "phase2a-screenshots"));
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
            LOGGER.info("GTQT_PHASE2A_SCREENSHOT_OK file=" + fileName + " width=" + img.getWidth()
                    + " height=" + img.getHeight() + " bytes=" + out.length()
                    + " distinctColors=" + distinctColors);
        } catch (Throwable t) {
            LOGGER.error("GTQT_PHASE2A_SCREENSHOT_FAILED file=" + fileName + " error=" + t, t);
        }
    }

    private static Field getField(Object target, String srgName, String mcpName) throws Exception {
        Class<?> cls = target.getClass();
        for (String name : new String[]{srgName, mcpName}) {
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
        throw new NoSuchFieldException(cls.getName() + " missing " + srgName + "/" + mcpName);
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
        if (sup != null && java.lang.reflect.Modifier.isPublic(sup.getModifiers())) {
            try {
                return sup.getMethod(name, paramTypes);
            } catch (NoSuchMethodException ignored) {
            }
        }
        Method m = cls.getMethod(name, paramTypes);
        m.setAccessible(true);
        return m;
    }

    private static Object invokeNoArg(Object target, String methodName) throws Exception {
        return resolvePublicMethod(target.getClass(), methodName).invoke(target);
    }

    private static Object newBlockPos(int x, int y, int z) throws Exception {
        return Class.forName("net.minecraft.util.math.BlockPos")
                .getConstructor(int.class, int.class, int.class)
                .newInstance(x, y, z);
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
        Object holder = world.getClass().getMethod("func_175625_s", blockPosCls).invoke(world, pos);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object placed = holder.getClass().getMethod("setMetaTileEntity", mteCls).invoke(holder, sampleMte);
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        placed.getClass().getMethod("setFrontFacing", enumFacingCls).invoke(placed, frontFacing);
        return placed;
    }

    private static void insertCoalFuel(Object combustor, int count) throws Exception {
        Object coalItem = Class.forName("net.minecraft.item.Item")
                .getMethod("func_111206_d", String.class)
                .invoke(null, "minecraft:coal");
        Class<?> itemCls = Class.forName("net.minecraft.item.Item");
        Class<?> itemStackCls = Class.forName("net.minecraft.item.ItemStack");
        Object stack = itemStackCls.getConstructor(itemCls, int.class).newInstance(coalItem, count);
        Object importItems = Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("getImportItems").invoke(combustor);
        Class.forName("net.minecraftforge.items.IItemHandler")
                .getMethod("insertItem", int.class, itemStackCls, boolean.class)
                .invoke(importItems, 0, stack, false);
    }

    private static void placeHeatConductorRun(Object world, int startX, int y, int z, int length,
                                              Object material, boolean insulated,
                                              Object west, Object east) throws Exception {
        Object heatConductorMap = Class.forName("gregtech.common.blocks.MetaBlocks")
                .getField("HEAT_CONDUCTOR").get(null);
        Object[] blocks = (Object[]) heatConductorMap.getClass().getMethod("get", Object.class)
                .invoke(heatConductorMap, "gregtech");
        int ordinal = insulated ? 5 : 0; // INSULATED_HEAT_CONDUCTOR_SINGLE (5) vs HEAT_CONDUCTOR_SINGLE (0)
        Object pipeBlock = blocks[ordinal];
        Object defaultState = pipeBlock.getClass().getMethod("func_176223_P").invoke(pipeBlock);
        Class<?> matCls = Class.forName("gregtech.api.unification.material.Material");
        Object pipeStack = pipeBlock.getClass().getMethod("getItem", matCls).invoke(pipeBlock, material);

        Class<?> blockPosCls = Class.forName("net.minecraft.util.math.BlockPos");
        Class<?> blockStateCls = Class.forName("net.minecraft.block.state.IBlockState");
        Class<?> tilePipeBaseCls = Class.forName("gregtech.api.pipenet.tile.TileEntityPipeBase");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");

        for (int i = 0; i < length; i++) {
            Object pos = newBlockPos(startX + i, y, z);
            world.getClass().getMethod("func_180501_a", blockPosCls, blockStateCls, int.class)
                    .invoke(world, pos, defaultState, 3);
            Object pipeTile = world.getClass().getMethod("func_175625_s", blockPosCls).invoke(world, pos);
            pipeBlock.getClass().getMethod("setTileEntityData", tilePipeBaseCls, pipeStack.getClass())
                    .invoke(pipeBlock, pipeTile, pipeStack);
            pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeTile, west, true, false);
            pipeTile.getClass().getMethod("setConnection", enumFacingCls, boolean.class, boolean.class)
                    .invoke(pipeTile, east, true, false);
        }
    }

    private static Object findHeatContainer(Object mte) throws Exception {
        Method getTrait = Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getDeclaredMethod("getMTETrait", String.class);
        getTrait.setAccessible(true);
        return getTrait.invoke(mte, "HeatContainerHandler");
    }

    private static void seedHatchHeat(Object hatchMte, long heatHu, int tempK) throws Exception {
        Object container = findHeatContainer(hatchMte);
        Class<?> handlerCls = Class.forName("gregtech.api.capability.impl.HeatContainerHandler");
        handlerCls.getMethod("setHeatStored", long.class).invoke(container, heatHu);
        handlerCls.getMethod("setTemperature", int.class).invoke(container, tempK);
    }

    private static long queryHeatStored(Object hatchMte) throws Exception {
        Object container = findHeatContainer(hatchMte);
        return (Long) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getHeatStored").invoke(container);
    }

    private static int queryTemperature(Object hatchMte) throws Exception {
        Object container = findHeatContainer(hatchMte);
        return (Integer) Class.forName("gregtech.api.capability.IHeatable")
                .getMethod("getTemperature").invoke(container);
    }

    private static Object tryAttachHeatRegulatorCover(Object targetMte, Object side,
                                                      long maxHuPerTick, int maxTempK) throws Exception {
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Class<?> coverDefCls = Class.forName("gregtech.api.cover.CoverDefinition");
        Object coverDef = null;
        for (String path : new String[]{"heat.regulator", "heat_regulator", "thermal.regulator", "thermal_regulator"}) {
            Object rl = rlCls.getConstructor(String.class, String.class).newInstance("gregtech", path);
            coverDef = coverDefCls.getMethod("getCoverById", rlCls).invoke(null, rl);
            if (coverDef != null) {
                break;
            }
        }
        if (coverDef == null) {
            return null;
        }
        Class<?> coverableViewCls = Class.forName("gregtech.api.cover.CoverableView");
        Class<?> enumFacingCls = Class.forName("net.minecraft.util.EnumFacing");
        Class<?> coverCls = Class.forName("gregtech.api.cover.Cover");
        Object cover = coverDefCls.getMethod("createCover", coverableViewCls, enumFacingCls)
                .invoke(coverDef, targetMte, side);
        targetMte.getClass().getMethod("addCover", enumFacingCls, coverCls).invoke(targetMte, side, cover);

        for (Method m : cover.getClass().getMethods()) {
            if ((m.getName().equals("setMaxFluxHuPerTick") || m.getName().equals("setMaxHeatRate")
                    || m.getName().equals("setTransferRate") || m.getName().equals("setHeatRateLimit"))
                    && m.getParameterCount() == 1) {
                if (m.getParameterTypes()[0] == long.class) {
                    m.invoke(cover, maxHuPerTick);
                } else if (m.getParameterTypes()[0] == int.class) {
                    m.invoke(cover, (int) maxHuPerTick);
                }
            } else if ((m.getName().equals("setMaxAllowedTargetTempK") || m.getName().equals("setMaxTemperature")
                    || m.getName().equals("setTargetTemperatureLimit"))
                    && m.getParameterCount() == 1 && m.getParameterTypes()[0] == int.class) {
                m.invoke(cover, maxTempK);
            }
        }
        return cover;
    }

    private static void creativeAutoBuildMultiblock(Object player, Object controller) throws Exception {
        Class<?> multiCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> orientCls = Class.forName("gregtech.api.pattern.StructureOrientation");
        Object orientation = orientCls.getMethod("fromController", multiCls).invoke(null, controller);
        Class<?> reqCls = Class.forName("gregtech.api.pattern.StructureOperationRequest");
        Class<?> entityPlayerCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
        Object req = reqCls.getMethod("creativeBuild", entityPlayerCls, multiCls, orientCls, java.util.Map.class)
                .invoke(null, player, controller, orientation, null);
        controller.getClass().getMethod("autoBuildStructure", reqCls).invoke(controller, req);
        controller.getClass().getMethod("checkStructurePattern").invoke(controller);
    }

    private static void seedMultiblockInputHatches(Object controller, long heatHu, int tempK) throws Exception {
        Object ability = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility")
                .getField("INPUT_HEAT").get(null);
        Method getAbilities = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase")
                .getMethod("getAbilities", ability.getClass());
        Class<?> heatableCls = Class.forName("gregtech.api.capability.IHeatable");
        List<?> hatches = (List<?>) getAbilities.invoke(controller, ability);
        for (Object heatable : hatches) {
            heatableCls.getMethod("changeHeat", long.class).invoke(heatable, heatHu);
            heatableCls.getMethod("setTemperature", int.class).invoke(heatable, tempK);
        }
    }

    private static String queryThermalPriorityName(Object controller) {
        try {
            Object p = resolvePublicMethod(controller.getClass(), "getThermalPriority").invoke(controller);
            return String.valueOf(p);
        } catch (Throwable ignored) {
        }
        try {
            Object ability = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility")
                    .getField("INPUT_HEAT").get(null);
            Method getAbilities = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase")
                    .getMethod("getAbilities", ability.getClass());
            List<?> hatches = (List<?>) getAbilities.invoke(controller, ability);
            if (!hatches.isEmpty()) {
                Object p = resolvePublicMethod(hatches.get(0).getClass(), "getThermalPriority").invoke(hatches.get(0));
                return String.valueOf(p);
            }
        } catch (Throwable ignored) {
        }
        return "DEFAULT";
    }

    private static void openMui2Gui(Object player, Object mte) throws Exception {
        Class<?> factoryCls = Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory");
        Class<?> entityPlayerCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        factoryCls.getMethod("open", entityPlayerCls, mteCls).invoke(null, player, mte);
    }

    private static Object findHeatTrendPanelHandler(Object modularScreen) throws Exception {
        Object syncManager = modularScreen.getClass().getMethod("getSyncManager").invoke(modularScreen);
        Object mainPsm = syncManager.getClass().getMethod("getMainPSM").invoke(syncManager);
        Object panelHandler = mainPsm.getClass()
                .getMethod("findPanelHandlerNullable", String.class)
                .invoke(mainPsm, HEAT_TREND_PANEL);
        if (panelHandler == null) {
            panelHandler = syncManager.getClass()
                    .getMethod("findPanelHandlerNullable", String.class)
                    .invoke(syncManager, HEAT_TREND_PANEL);
        }
        return panelHandler;
    }

    private static boolean isHeatTrendPopupOpen(Object modularScreen) throws Exception {
        Object panelHandler = findHeatTrendPanelHandler(modularScreen);
        return panelHandler != null
                && (Boolean) panelHandler.getClass().getMethod("isPanelOpen").invoke(panelHandler);
    }

    private static boolean openHeatTrendPopup(Object modularScreen) throws Exception {
        Object panelHandler = findHeatTrendPanelHandler(modularScreen);
        if (panelHandler == null) {
            return false;
        }
        boolean alreadyOpen = (Boolean) panelHandler.getClass().getMethod("isPanelOpen").invoke(panelHandler);
        if (!alreadyOpen) {
            panelHandler.getClass().getMethod("openPanel").invoke(panelHandler);
        }
        return true;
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
