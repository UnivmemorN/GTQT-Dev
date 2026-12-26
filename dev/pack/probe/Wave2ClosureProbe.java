package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.ModContainer;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_w2_probe", name = "GTQT Wave 2 Closure Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class Wave2ClosureProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_w2_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.w2.probe");

    private boolean loadComplete;
    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private boolean serverSummaryPrinted;
    private int serverGuiWaitTicks;
    private boolean guiOpened;
    private Object relay848;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private boolean clientPreflightDone;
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
        LOGGER.info("GTQT_W2_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.info("GTQT_W2_PREFLIGHT_OK pollution=1.9.0 drtechFactoryRetired=true leavesModels=ok");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_W2_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        ModContainer polMod = Loader.instance().getIndexedModList().get("pollution");
        if (polMod == null || !"1.9.0".equals(polMod.getVersion())) {
            throw new IllegalStateException("Expected pollution version 1.9.0, got "
                    + (polMod == null ? "null" : polMod.getVersion()));
        }
        assertClassAbsent("com.drppp.drtech.api.ItemHandler.TileEntityUIFactory");
        assertClassAbsent("com.drppp.drtech.api.ItemHandler.TileEntityWithUI");
        Class<?> pailCls = Class.forName("com.drppp.drtech.common.tile.TileEntityStoragePail");
        if (!"net.minecraft.tileentity.TileEntity".equals(pailCls.getSuperclass().getName())) {
            throw new IllegalStateException("TileEntityStoragePail unexpected superclass: " + pailCls.getSuperclass());
        }
        Class<?> rubberModel = Class.forName("gregtech.common.blocks.wood.RubberLeavesModel");
        String rv0 = (String) rubberModel.getMethod("variant", int.class).invoke(null, 0);
        if (!"check_decay=false,decayable=true".equals(rv0)) {
            throw new IllegalStateException("Unexpected RubberLeavesModel.variant(0): " + rv0);
        }
        Class.forName("meowmel.gtqtcore.client.model.PineLeavesModel");
        if (registryGet(ForgeRegistries.BLOCKS, "gregtech", "rubber_leaves") == null
                || registryGet(ForgeRegistries.BLOCKS, "gtqtcore", "pine_leaves") == null
                || registryGet(ForgeRegistries.BLOCKS, "drtech", "food_leaves_0") == null) {
            throw new IllegalStateException("Missing expected leaves block");
        }
    }

    private static void assertClassAbsent(String name) {
        try {
            Class.forName(name);
            throw new IllegalStateException("Retired class still present on classpath: " + name);
        } catch (ClassNotFoundException expected) {
            return;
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
                buildShowcaseRig(world, player);
                serverRigBuilt = true;
                return;
            }
            if (!serverSummaryPrinted) {
                serverSummaryPrinted = true;
                LOGGER.info("GTQT_W2_SERVER_RIG_OK relay848=placed leaves=3");
            }
            if (!guiOpened && ++serverGuiWaitTicks >= 12) {
                openControllerGui(relay848, player);
                guiOpened = true;
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_W2_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildShowcaseRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(player.getClass().getField("field_70165_t").getDouble(player));
        int py = Math.max(4, (int) Math.floor(player.getClass().getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(player.getClass().getField("field_70161_v").getDouble(player));
        world.getClass().getMethod("func_72877_b", long.class).invoke(world, 6000L);

        int cz = pz - 4;
        clearAirVolume(world, px - 5, py, cz - 5, px + 5, py + 4, cz + 2);
        Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");
        Object relayTemplate = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities")
                .getField("THERMAL_RELAY").get(null);
        relay848 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 2, py, cz), relayTemplate, north, player);

        placeBlock(world, ProbeCommon.newBlockPos(px, py, cz), "gregtech", "rubber_leaves");
        placeBlock(world, ProbeCommon.newBlockPos(px + 1, py, cz), "gtqtcore", "pine_leaves");
        placeBlock(world, ProbeCommon.newBlockPos(px + 2, py, cz), "drtech", "food_leaves_0");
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
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=w2 user=" + name);
                }
                return;
            }

            File shotDir = new File(System.getProperty("gtqt.w2.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage == 0) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null) closeGui(mc);
                    if (stageTicks > 600) throw new IllegalStateException("Timeout waiting for Shot 01 848 MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                shot1Pos = pos;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_W2",
                        new File(shotDir, "01_thermal_relay_848_guide_button_mui2.png"), pos, null)) {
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
                if (screen != null && stageTicks < 20) return;
                verifyGuideQtPhase4();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/refrigeration");
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 2) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 120) throw new IllegalStateException("GuideScreen(gtqt/refrigeration) did not open");
                    return;
                }
                if (++guiOpenTicks < 18) return;
                if (!captureAnyGuiScreenshot(mcCls, mc, "GTQT_W2",
                        new File(shotDir, "02_guideqt_phase4_relay.png"), guideScreenCls)) {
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
                if (screen != null) {
                    closeGui(mc);
                    return;
                }
                double px = ((Number) shot1Pos.getClass().getMethod("func_177958_n").invoke(shot1Pos)).doubleValue() + 2.0;
                double py = ((Number) shot1Pos.getClass().getMethod("func_177956_o").invoke(shot1Pos)).doubleValue();
                double pz = ((Number) shot1Pos.getClass().getMethod("func_177952_p").invoke(shot1Pos)).doubleValue();
                moveAndAimClient(player, px, py + 1.6, pz - 4.0, px, py + 0.5, pz + 0.5);
                if (stageTicks < 25) return;
                saveWorldScreenshot(mcCls, mc, "GTQT_W2", new File(shotDir, "03_leaves_world_3d.png"));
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
            LOGGER.error("GTQT_W2_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientPreflight() throws Exception {
        Class.forName("ae2.integration.modules.hei.PatternEncodingRecipeTransferHandler");
        Class<?> filterCls = Class.forName("meowmel.gtqtpackcompat.client.Ae2PatternCircuitFilter");
        Method circuitSlotsM = filterCls.getDeclaredMethod("circuitSlots", List.class);
        circuitSlotsM.setAccessible(true);

        Object assemblerMap = Class.forName("gregtech.api.recipes.RecipeMaps")
                .getField("ASSEMBLER_RECIPES").get(null);
        Collection<?> recipes = (Collection<?>) invokeNoArg(assemblerMap, "getRecipeList");
        int circuitRecipesMatched = 0;
        for (Object recipe : recipes) {
            List<?> inputs = (List<?>) invokeNoArg(recipe, "getInputs");
            BitSet excluded = (BitSet) circuitSlotsM.invoke(null, inputs);
            if (!excluded.isEmpty()) {
                circuitRecipesMatched++;
                if (circuitRecipesMatched >= 5) break;
            }
        }
        if (circuitRecipesMatched == 0) {
            throw new IllegalStateException("Ae2PatternCircuitFilter matched 0 circuit recipes in ASSEMBLER_RECIPES");
        }
        LOGGER.info("GTQT_W2_CLIENT_PREFLIGHT_OK ae2MixinLoaded=true circuitRecipesSampled=" + circuitRecipesMatched);
    }

    private void verifyGuideQtPhase4() throws Exception {
        Object book = Class.forName("meowmel.guideqt.GuideQT").getMethod("reload").invoke(null);
        List<?> warnings = (List<?>) Class.forName("meowmel.guideqt.content.GuideLoader")
                .getMethod("validate", book.getClass()).invoke(null, book);
        if (!warnings.isEmpty()) {
            throw new IllegalStateException("GuideLoader.validate returned warnings: " + warnings);
        }
        Object page = book.getClass().getMethod("page", String.class).invoke(book, "gtqt/refrigeration");
        if (page == null) throw new IllegalStateException("Missing gtqt/refrigeration GuideQT page");
        LOGGER.info("GTQT_W2_GUIDEQT_OK warnings=0 page=gtqt/refrigeration");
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
        LOGGER.error("GTQT_W2_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static boolean captureAnyGuiScreenshot(Class<?> mcCls, Object mc, String prefix, File file,
                                                   Class<?> expectedScreenCls) {
        try {
            Object gui = mcCls.getField("field_71462_r").get(mc);
            if (!expectedScreenCls.isInstance(gui)) {
                throw new IllegalStateException("Expected screen " + expectedScreenCls.getName() + ", got " + gui);
            }
            saveFramebuffer(mcCls, mc, prefix, file);
            return true;
        } catch (Throwable t) {
            LOGGER.error(prefix + "_SCREENSHOT_FAILED file=" + file + " error=" + t, t);
            return false;
        }
    }

    private static void saveWorldScreenshot(Class<?> mcCls, Object mc, String prefix, File file) throws Exception {
        Object gui = mcCls.getField("field_71462_r").get(mc);
        if (gui != null) throw new IllegalStateException("Unexpected screen during world capture: " + gui);
        saveFramebuffer(mcCls, mc, prefix, file);
    }

    private static void saveFramebuffer(Class<?> mcCls, Object mc, String prefix, File file) throws Exception {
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

    private static void placeBlock(Object world, Object pos, String domain, String path) throws Exception {
        Object blk = registryGet(ForgeRegistries.BLOCKS, domain, path);
        Object state = blk.getClass().getMethod("func_176223_P").invoke(blk);
        setBlockState(world, pos, state);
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

    private static Object registryGet(Object registry, String domain, String path) throws Exception {
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Object rl = rlCls.getConstructor(String.class, String.class).newInstance(domain, path);
        return registry.getClass().getMethod("getValue", rlCls).invoke(registry, rl);
    }

    private static Object invokeNoArg(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }
}
