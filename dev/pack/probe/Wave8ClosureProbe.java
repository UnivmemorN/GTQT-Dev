package gtqtprobe;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_w8_probe", name = "GTQT Wave 8 Closure Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class Wave8ClosureProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_w8_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.w8.probe");
    private static final String[] GUI_SHOT_NAMES = {
            "01_gt_steam_import_bus_mui2.png",
            "02_gt_steam_import_hatch_mui2.png",
            "03_core_iron_bath_tap_mui2.png"
    };

    private boolean loadComplete;
    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private Object[] serverGuiMachines;
    private int serverGuiIndex;
    private int serverGuiCooldown;
    private boolean serverGuiPendingClose;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private Object lastCapturedPos;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_W8_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_W8_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object[] mui2Machines = {
                gtMtes.getField("STEAM_IMPORT_BUS").get(null),
                gtMtes.getField("STEAM_IMPORT_HATCH").get(null),
                coreMtes.getField("IRON_BATH_TAP").get(null)
        };
        for (Object m : mui2Machines) {
            if (m == null || !((Boolean) invokeNoArg(m, "usesMui2"))) {
                throw new IllegalStateException("Expected usesMui2()=true on " + m);
            }
        }

        // Verify all 10 Wave 8 #83-B3 BQ targets resolve cleanly in live registries
        Object stearin = Class.forName("net.minecraftforge.fluids.FluidRegistry")
                .getMethod("getFluid", String.class).invoke(null, "stearin");
        if (stearin == null) {
            throw new IllegalStateException("Live FluidRegistry missing stearin");
        }

        Class<?> itemCls = Class.forName("net.minecraft.item.Item");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object mteItem = itemCls.getMethod("func_111206_d", String.class).invoke(null, "gregtech:mte");
        Object dustItem = itemCls.getMethod("func_111206_d", String.class).invoke(null, "gregtech:meta_dust");
        Object gasCentrifugeCasing = itemCls.getMethod("func_111206_d", String.class)
                .invoke(null, "gregtech:gas_centrifuge_casing");
        Object nuclearCasing = itemCls.getMethod("func_111206_d", String.class)
                .invoke(null, "gregtech:nuclear_casing");
        if (mteItem == null || dustItem == null || gasCentrifugeCasing == null || nuclearCasing == null) {
            throw new IllegalStateException("Missing required GregTech item for #83-B3 targets");
        }

        Class<?> gtApi = Class.forName("gregtech.api.GregTechAPI");
        Object mteMgr = gtApi.getField("mteManager").get(null);
        Object mteReg = mteMgr.getClass().getMethod("getRegistry", String.class).invoke(mteMgr, "gregtech");
        int[] targetMteIds = { 699, 977, 1110, 1274, 1275, 1276 };
        for (int id : targetMteIds) {
            Object entry = mteReg.getClass().getMethod("func_148754_a", int.class).invoke(mteReg, id);
            if (entry == null) {
                throw new IllegalStateException("GregTech MTERegistry missing id=" + id);
            }
        }

        int[] targetDustMetas = { 459, 2089 };
        for (int meta : targetDustMetas) {
            Object stack = stackCls.getConstructor(itemCls, int.class, int.class).newInstance(dustItem, 1, meta);
            if ((Boolean) stackCls.getMethod("func_190926_b").invoke(stack)) {
                throw new IllegalStateException("Empty ItemStack for gregtech:meta_dust@" + meta);
            }
            Object unloc = stackCls.getMethod("func_77977_a").invoke(stack);
            if (unloc == null || String.valueOf(unloc).isEmpty()) {
                throw new IllegalStateException("Missing unlocalized name for gregtech:meta_dust@" + meta);
            }
        }

        Object gasStack = stackCls.getConstructor(itemCls, int.class, int.class)
                .newInstance(gasCentrifugeCasing, 1, 0);
        Object nucStack = stackCls.getConstructor(itemCls, int.class, int.class)
                .newInstance(nuclearCasing, 1, 1);
        if ((Boolean) stackCls.getMethod("func_190926_b").invoke(gasStack)
                || (Boolean) stackCls.getMethod("func_190926_b").invoke(nucStack)) {
            throw new IllegalStateException("Empty casing ItemStack for #83-B3");
        }

        File bqFile = new File("config/betterquesting/DefaultQuests.json");
        if (!bqFile.isFile()) {
            throw new IllegalStateException("Missing staged DefaultQuests.json: " + bqFile.getAbsolutePath());
        }
        String bqText = new String(Files.readAllBytes(bqFile.toPath()), StandardCharsets.UTF_8);
        if (bqText.contains("\"gtfo_stearin\"") || bqText.contains("\"supercritical:gas_centrifuge_casing\"")) {
            throw new IllegalStateException("Staged DefaultQuests.json still contains retired #83-B3 tokens");
        }

        LOGGER.info("GTQT_W8_PREFLIGHT_OK mui2Machines=3 bqTargetsVerified=10 bqStagedClean=true");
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
                buildShowcaseRig(world, player);
                serverRigBuilt = true;
                LOGGER.info("GTQT_W8_SERVER_RIG_OK machines=3");
                return;
            }
            Object invContainer = player.getClass().getField("field_71069_bz").get(player);
            Object openContainer = player.getClass().getField("field_71070_bA").get(player);
            if (serverGuiPendingClose) {
                if (openContainer == invContainer) {
                    serverGuiPendingClose = false;
                    serverGuiIndex++;
                    serverGuiCooldown = 10;
                }
                return;
            }
            if (serverGuiCooldown > 0) {
                serverGuiCooldown--;
                return;
            }
            if (serverGuiIndex < serverGuiMachines.length) {
                openControllerGui(serverGuiMachines[serverGuiIndex], player);
                serverGuiPendingClose = true;
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_W8_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildShowcaseRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(player.getClass().getField("field_70165_t").getDouble(player));
        int py = Math.max(4, (int) Math.floor(player.getClass().getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(player.getClass().getField("field_70161_v").getDouble(player));
        world.getClass().getMethod("func_72877_b", long.class).invoke(world, 6000L);

        int cz = pz - 4;
        clearAirVolume(world, px - 4, py, cz - 2, px + 4, py + 4, cz + 2);
        Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");

        Object steamBus = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 2, py, cz),
                gtMtes.getField("STEAM_IMPORT_BUS").get(null), north, player);
        Object steamHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px, py, cz),
                gtMtes.getField("STEAM_IMPORT_HATCH").get(null), north, player);
        Object ironTap = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 2, py, cz),
                coreMtes.getField("IRON_BATH_TAP").get(null), north, player);

        serverGuiMachines = new Object[] { steamBus, steamHatch, ironTap };
        serverGuiIndex = 0;
        serverGuiCooldown = 12;
        serverGuiPendingClose = false;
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

            if (!connectAttempted) {
                connectIfAtMainMenu(mc, screen);
                return;
            }
            if (world == null || player == null) {
                if (clientStage >= GUI_SHOT_NAMES.length) {
                    handleDisconnect(mcCls, mc, screen, world);
                }
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=w8 user=" + name);
                }
                return;
            }

            File shotDir = new File(System.getProperty("gtqt.w8.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage < GUI_SHOT_NAMES.length) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null || pos.equals(lastCapturedPos)) {
                    guiOpenTicks = 0;
                    if (screen != null && pos == null) closeGui(mc);
                    if (stageTicks > 600) {
                        throw new IllegalStateException("Timeout waiting for GUI shot " + GUI_SHOT_NAMES[clientStage]);
                    }
                    return;
                }
                if (++guiOpenTicks < 18) return;
                lastCapturedPos = pos;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_W8",
                        new File(shotDir, GUI_SHOT_NAMES[clientStage]), pos, null)) {
                    failClient("GUI screenshot failed: " + GUI_SHOT_NAMES[clientStage]);
                    return;
                }
                closeGui(mc);
                clientStage++;
                stageTicks = 0;
                guiOpenTicks = 0;
                if (clientStage == GUI_SHOT_NAMES.length) {
                    Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                    closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                    world.getClass().getMethod("func_72882_A").invoke(world);
                    closedTicks = 0;
                    menuTicks = 0;
                }
                return;
            }

            handleDisconnect(mcCls, mc, screen, world);
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_W8_CLIENT_FAILED error=" + t, t);
        }
    }

    private void handleDisconnect(Class<?> mcCls, Object mc, Object screen, Object world) throws Exception {
        if (closingNetwork != null) {
            if ((Boolean) closingNetwork.getClass().getMethod("func_150724_d").invoke(closingNetwork)) return;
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
        LOGGER.error("GTQT_W8_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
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

    private static Object invokeNoArg(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }
}
