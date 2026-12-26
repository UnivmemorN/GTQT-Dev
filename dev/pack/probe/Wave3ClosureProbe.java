package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Array;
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
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_w3_probe", name = "GTQT Wave 3 Closure Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class Wave3ClosureProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_w3_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.w3.probe");
    private static final String[] GUI_SHOT_NAMES = {
            "01_gt_charger_mui2.png",
            "02_drtech_energy_sink_mui2.png",
            "03_drtech_mob_age_sorter_mui2.png",
            "04_pollution_mana_plate_mui2.png"
    };

    private boolean loadComplete;
    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private Object[] serverGuiMachines;
    private int serverGuiIndex;
    private int serverGuiCooldown;
    private boolean serverGuiPendingClose;
    private Object serverSlabPos;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private boolean clientPreflightDone;
    private int clientGuiStage;
    private int stageTicks;
    private int guiOpenTicks;
    private Object anchorPos;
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
        LOGGER.info("GTQT_W3_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.error("GTQT_W3_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class<?> woodSlabModel = Class.forName("gregtech.common.blocks.wood.WoodSlabModel");
        String v0 = (String) woodSlabModel.getMethod("variant", int.class).invoke(null, 0);
        String v1 = (String) woodSlabModel.getMethod("variant", int.class).invoke(null, 1);
        if (!"half=bottom,variant=rubber".equals(v0) || !"half=bottom,variant=treated".equals(v1)) {
            throw new IllegalStateException("Unexpected WoodSlabModel variants: v0=" + v0 + " v1=" + v1);
        }
        if (registryGet(ForgeRegistries.BLOCKS, "gregtech", "wood_slab") == null
                || registryGet(ForgeRegistries.BLOCKS, "gregtech", "double_wood_slab") == null) {
            throw new IllegalStateException("Missing gregtech wood_slab blocks");
        }
        String[] ae2Items = {
                "cell_component_1k", "cell_component_4k", "cell_component_16k",
                "cell_component_64k", "interface", "quantum_bridge_card"
        };
        for (String item : ae2Items) {
            if (registryGet(ForgeRegistries.ITEMS, "ae2", item) == null) {
                throw new IllegalStateException("Missing AE2 Supergiant item ae2:" + item);
            }
        }
        Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
        Object[] worlds = (Object[]) server.getClass().getField("field_71305_c").get(server);
        Object world = worlds[0];
        Object gameRules = world.getClass().getMethod("func_82736_K").invoke(world);
        boolean doFireTick = (Boolean) gameRules.getClass().getMethod("func_82766_b", String.class)
                .invoke(gameRules, "doFireTick");
        int tickSpeed = ((Number) gameRules.getClass().getMethod("func_180263_c", String.class)
                .invoke(gameRules, "randomTickSpeed")).intValue();
        LOGGER.info("GTQT_W3_PREFLIGHT_OK woodSlab=ok ae2Items=6 doFireTick=" + doFireTick
                + " randomTickSpeed=" + tickSpeed);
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
                LOGGER.info("GTQT_W3_SERVER_RIG_OK machines=9 slabs=2");
                return;
            }
            if (serverGuiIndex >= serverGuiMachines.length) return;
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
            openControllerGui(serverGuiMachines[serverGuiIndex], player);
            serverGuiPendingClose = true;
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_W3_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildShowcaseRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(player.getClass().getField("field_70165_t").getDouble(player));
        int py = Math.max(4, (int) Math.floor(player.getClass().getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(player.getClass().getField("field_70161_v").getDouble(player));
        world.getClass().getMethod("func_72877_b", long.class).invoke(world, 6000L);

        int cz = pz - 4;
        clearAirVolume(world, px - 6, py, cz - 5, px + 6, py + 4, cz + 2);
        Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> drMtes = Class.forName("com.drppp.drtech.common.metaTileEntities.DrTechMetaTileEntities");
        Class<?> foodMtes = Class.forName("com.drppp.drtech.common.metaTileEntities.FoodMetaTileEntities");
        Class<?> polMtes = Class.forName("meowmel.pollution.common.metatileentity.PollutionMetaTileEntities");

        Object charger = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 4, py, cz),
                Array.get(gtMtes.getField("CHARGER").get(null), 1), north, player);
        Object dataAccess = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 3, py, cz),
                Array.get(gtMtes.getField("DATA_ACCESS_HATCH").get(null), 0), north, player);
        Object coolantIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 2, py, cz),
                gtMtes.getField("COOLANT_INPUT").get(null), north, player);
        Object energySink = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 1, py, cz),
                drMtes.getField("ENERGY_SINK").get(null), north, player);
        Object ageSorter = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px, py, cz),
                Array.get(foodMtes.getField("MOB_AGE_SORTER").get(null), 0), north, player);
        Object exterminator = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 1, py, cz),
                Array.get(foodMtes.getField("MOB_EXTERMINATOR").get(null), 0), north, player);
        Object magicBattery = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 2, py, cz),
                polMtes.getField("MAGIC_BATTERY").get(null), north, player);
        Object manaPlate = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 3, py, cz),
                polMtes.getField("Mana_PLATE").get(null), north, player);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 4, py, cz),
                Array.get(polMtes.getField("QUANTUM_ASPECT_TANKS").get(null), 0), north, player);

        Object[] mui2Machines = {
                charger, dataAccess, coolantIn, energySink, ageSorter, exterminator, magicBattery, manaPlate
        };
        for (Object m : mui2Machines) {
            boolean mui2 = (Boolean) m.getClass().getMethod("usesMui2").invoke(m);
            if (!mui2) {
                throw new IllegalStateException("Expected usesMui2()=true on " + m.getClass().getName());
            }
        }

        Object slabBlock = registryGet(ForgeRegistries.BLOCKS, "gregtech", "wood_slab");
        Object rubberSlab = slabBlock.getClass().getMethod("func_176203_a", int.class).invoke(slabBlock, 0);
        Object treatedSlab = slabBlock.getClass().getMethod("func_176203_a", int.class).invoke(slabBlock, 1);
        serverSlabPos = ProbeCommon.newBlockPos(px + 3, py, cz - 1);
        setBlockState(world, serverSlabPos, rubberSlab);
        setBlockState(world, ProbeCommon.newBlockPos(px + 4, py, cz - 1), treatedSlab);

        serverGuiMachines = new Object[] { charger, energySink, ageSorter, manaPlate };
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
                if (clientGuiStage > GUI_SHOT_NAMES.length) handleDisconnect(mcCls, mc, screen, world);
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=w3 user=" + name);
                }
                return;
            }
            if (!clientPreflightDone) {
                verifyClientPreflight(world);
                clientPreflightDone = true;
            }

            File shotDir = new File(System.getProperty("gtqt.w3.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientGuiStage < GUI_SHOT_NAMES.length) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null || pos.equals(lastCapturedPos)) {
                    guiOpenTicks = 0;
                    if (screen != null && pos == null) closeGui(mc);
                    if (stageTicks > 600) {
                        throw new IllegalStateException("Timeout waiting for GUI shot " + GUI_SHOT_NAMES[clientGuiStage]);
                    }
                    return;
                }
                if (++guiOpenTicks < 18) return;
                if (clientGuiStage == 0) anchorPos = pos;
                lastCapturedPos = pos;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_W3",
                        new File(shotDir, GUI_SHOT_NAMES[clientGuiStage]), pos, null)) {
                    failClient("GUI screenshot failed: " + GUI_SHOT_NAMES[clientGuiStage]);
                    return;
                }
                closeGui(mc);
                clientGuiStage++;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientGuiStage == GUI_SHOT_NAMES.length) {
                if (screen != null) {
                    closeGui(mc);
                    return;
                }
                double ax = ((Number) anchorPos.getClass().getMethod("func_177958_n").invoke(anchorPos)).doubleValue();
                double ay = ((Number) anchorPos.getClass().getMethod("func_177956_o").invoke(anchorPos)).doubleValue();
                double az = ((Number) anchorPos.getClass().getMethod("func_177952_p").invoke(anchorPos)).doubleValue();
                moveAndAimClient(player, ax + 7.5, ay + 1.8, az - 4.0, ax + 7.5, ay + 0.4, az - 0.2);
                if (stageTicks < 25) return;
                saveWorldScreenshot(mcCls, mc, "GTQT_W3", new File(shotDir, "05_wood_slab_and_aspect_tank_3d.png"));
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientGuiStage++;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            handleDisconnect(mcCls, mc, screen, world);
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_W3_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientPreflight(Object world) throws Exception {
        Class<?> creeperCls = Class.forName("net.minecraft.entity.monster.EntityCreeper");
        Object creeper = creeperCls.getConstructor(Class.forName("net.minecraft.world.World")).newInstance(world);
        Class<?> mobHelper = Class.forName("com.drppp.drtech.intergations.jei.MobEntityHelper");
        Class<?> entityLivingCls = Class.forName("net.minecraft.entity.EntityLiving");
        int creeperXp = ((Number) mobHelper.getMethod("getXp", entityLivingCls).invoke(null, creeper)).intValue();
        if (creeperXp != 5) {
            throw new IllegalStateException("Expected creeper XP 5 from MobEntityHelper.getXp, got " + creeperXp);
        }
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Object creeperRl = rlCls.getConstructor(String.class, String.class).newInstance("minecraft", "creeper");
        Object loot = mobHelper.getMethod("getLootTable", entityLivingCls, rlCls).invoke(null, creeper, creeperRl);
        if (loot == null) {
            throw new IllegalStateException("MobEntityHelper.getLootTable returned null for creeper");
        }
        LOGGER.info("GTQT_W3_CLIENT_PREFLIGHT_OK creeperXp=" + creeperXp + " creeperLoot=" + loot);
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
        LOGGER.error("GTQT_W3_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void saveWorldScreenshot(Class<?> mcCls, Object mc, String prefix, File file) throws Exception {
        Object gui = mcCls.getField("field_71462_r").get(mc);
        if (gui != null) throw new IllegalStateException("Unexpected screen during world capture: " + gui);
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
}
