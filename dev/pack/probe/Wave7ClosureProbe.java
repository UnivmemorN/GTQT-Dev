package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Collections;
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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_w7_probe", name = "GTQT Wave 7 Closure Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class Wave7ClosureProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_w7_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.w7.probe");
    private static final String[] GUI_SHOT_NAMES = {
            "01_drtech_kitchen_mui2.png",
            "02_gt_research_station_mui2.png",
            "03_gt_cracking_unit_mui2.png"
    };
    private static final String CARD_SHOT_NAME = "04_drtech_kitchen_card_mui2.png";
    private static final String[] HEI_SHOT_NAMES = {
            "05_hei_gt_research_station.png",
            "06_hei_gt_cracking_unit.png",
            "07_hei_core_heat_cracker.png"
    };

    private boolean loadComplete;
    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private Object[] serverGuiMachines;
    private int serverGuiIndex;
    private int serverGuiCooldown;
    private boolean serverGuiPendingClose;
    private boolean serverCardOpened;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private boolean clientPreflightDone;
    private String[] heiCategoryUids;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private boolean heiOpenedForStage;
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
        LOGGER.info("GTQT_W7_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.error("GTQT_W7_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class<?> providerCls = Class.forName("gregtech.api.recipes.ui.JeiRecipeLayout$Provider");
        Method createLayoutM = providerCls.getMethod("createJeiLayout");

        Class<?> gtMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        Class<?> coreMaps = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps");
        Object[] maps = {
                gtMaps.getField("RESEARCH_STATION_RECIPES").get(null),
                gtMaps.getField("CRACKING_RECIPES").get(null),
                coreMaps.getField("HEAT_CRACKING_RECIPES").get(null)
        };
        int providers = 0;
        for (Object rm : maps) {
            Object ui = invokeNoArg(rm, "getRecipeMapUI");
            if (!providerCls.isInstance(ui) || createLayoutM.invoke(ui) == null) {
                throw new IllegalStateException("Map not using JeiRecipeLayout.Provider: " + rm);
            }
            providers++;
        }

        Class<?> foodMtes = Class.forName("com.drppp.drtech.common.metaTileEntities.FoodMetaTileEntities");
        Object kitchen = foodMtes.getField("KITCHEN").get(null);
        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Object research = gtMtes.getField("RESEARCH_STATION").get(null);
        Object cracker = gtMtes.getField("CRACKER").get(null);
        Object[] mui2Machines = { kitchen, research, cracker };
        for (Object m : mui2Machines) {
            if (m == null || !((Boolean) invokeNoArg(m, "usesMui2"))) {
                throw new IllegalStateException("Expected usesMui2()=true on " + m);
            }
        }

        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Object dummyRl = rlCls.getConstructor(String.class, String.class).newInstance("gtqtcore", "probe_dummy");
        Class<?> mmCls = Class.forName("meowmel.gtqtcore.api.capability.GTQTModelManager");
        Object mm = mmCls.getConstructor(rlCls).newInstance(dummyRl);
        boolean init = (Boolean) invokeNoArg(mm, "isInitialized");
        boolean ready = (Boolean) invokeNoArg(mm, "isUnifiedModelReady");
        if (init || !ready) {
            throw new IllegalStateException("GTQTModelManager fresh state violated: init=" + init + " ready=" + ready);
        }

        Class.forName("com.drppp.drtech.common.items.behaviors.KitchenCardGuiFactory");
        LOGGER.info("GTQT_W7_PREFLIGHT_OK providers=" + providers + " mui2Machines=3 modelManagerFresh=true cardFactoryReady=true");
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
                LOGGER.info("GTQT_W7_SERVER_RIG_OK machines=3");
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
                return;
            }
            if (!serverCardOpened) {
                openKitchenCardGui(player);
                serverCardOpened = true;
                serverGuiPendingClose = true;
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_W7_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void openKitchenCardGui(Object player) throws Exception {
        Class<?> drItems = Class.forName("com.drppp.drtech.common.items.metaItems.DrMetaItems");
        Object recipeItem = drItems.getField("KITCHEN_RECIPE").get(null);
        Object stack = invokeNoArg(recipeItem, "getStackForm");
        Class<?> handCls = Class.forName("net.minecraft.util.EnumHand");
        Object mainHand = Enum.valueOf(handCls.asSubclass(Enum.class), "MAIN_HAND");
        Class<?> itemStackCls = Class.forName("net.minecraft.item.ItemStack");
        player.getClass().getMethod("func_184611_a", handCls, itemStackCls).invoke(player, mainHand, stack);
        Class.forName("com.drppp.drtech.common.items.behaviors.KitchenCardGuiFactory")
                .getMethod("open", Class.forName("net.minecraft.entity.player.EntityPlayerMP"), handCls)
                .invoke(null, player, mainHand);
    }

    private void buildShowcaseRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(player.getClass().getField("field_70165_t").getDouble(player));
        int py = Math.max(4, (int) Math.floor(player.getClass().getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(player.getClass().getField("field_70161_v").getDouble(player));
        world.getClass().getMethod("func_72877_b", long.class).invoke(world, 6000L);

        int cz = pz - 4;
        clearAirVolume(world, px - 4, py, cz - 2, px + 4, py + 4, cz + 2);
        Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");

        Class<?> foodMtes = Class.forName("com.drppp.drtech.common.metaTileEntities.FoodMetaTileEntities");
        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");

        Object kitchen = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 2, py, cz),
                foodMtes.getField("KITCHEN").get(null), north, player);
        Object research = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px, py, cz),
                gtMtes.getField("RESEARCH_STATION").get(null), north, player);
        Object cracker = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 2, py, cz),
                gtMtes.getField("CRACKER").get(null), north, player);

        serverGuiMachines = new Object[] { kitchen, research, cracker };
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

            int totalStages = GUI_SHOT_NAMES.length + 1 + HEI_SHOT_NAMES.length;
            if (!connectAttempted) {
                connectIfAtMainMenu(mc, screen);
                return;
            }
            if (world == null || player == null) {
                if (clientStage >= totalStages) {
                    handleDisconnect(mcCls, mc, screen, world);
                }
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=w7 user=" + name);
                }
                return;
            }
            if (!clientPreflightDone) {
                verifyClientPreflight();
                clientPreflightDone = true;
            }

            File shotDir = new File(System.getProperty("gtqt.w7.screenshots", "screenshots"));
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
                if (!ProbeCommon.captureGuiScreenshot("GTQT_W7",
                        new File(shotDir, GUI_SHOT_NAMES[clientStage]), pos, null)) {
                    failClient("GUI screenshot failed: " + GUI_SHOT_NAMES[clientStage]);
                    return;
                }
                closeGui(mc);
                clientStage++;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == GUI_SHOT_NAMES.length) {
                if (!isHandGuiScreen(screen)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 600) {
                        throw new IllegalStateException("Timeout waiting for Kitchen Card HandGuiData screen");
                    }
                    return;
                }
                if (++guiOpenTicks < 18) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_W7", new File(shotDir, CARD_SHOT_NAME));
                closeGui(mc);
                clientStage++;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            int heiIdx = clientStage - (GUI_SHOT_NAMES.length + 1);
            if (heiIdx < HEI_SHOT_NAMES.length) {
                if (!heiOpenedForStage) {
                    if (screen != null && stageTicks < 15) return;
                    openHeiCategory(heiCategoryUids[heiIdx]);
                    heiOpenedForStage = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 120) {
                        throw new IllegalStateException("RecipesGui did not open for " + heiCategoryUids[heiIdx]);
                    }
                    return;
                }
                if (++guiOpenTicks < 18) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_W7", new File(shotDir, HEI_SHOT_NAMES[heiIdx]));
                closeGui(mc);
                clientStage++;
                heiOpenedForStage = false;
                stageTicks = 0;
                guiOpenTicks = 0;
                if (clientStage == totalStages) {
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
            LOGGER.error("GTQT_W7_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientPreflight() throws Exception {
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        if (jeiRuntime == null) {
            throw new IllegalStateException("JustEnoughItemsModule.jeiRuntime is null");
        }
        Class<?> gtMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        Class<?> coreMaps = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps");
        heiCategoryUids = new String[] {
                categoryUid(gtMaps.getField("RESEARCH_STATION_RECIPES").get(null)),
                categoryUid(gtMaps.getField("CRACKING_RECIPES").get(null)),
                categoryUid(coreMaps.getField("HEAT_CRACKING_RECIPES").get(null))
        };
        LOGGER.info("GTQT_W7_CLIENT_PREFLIGHT_OK heiCategories=3 researchUid=" + heiCategoryUids[0]
                + " crackerUid=" + heiCategoryUids[1] + " heatCrackerUid=" + heiCategoryUids[2]);
    }

    private static String categoryUid(Object recipeMap) throws Exception {
        Object cat = invokeNoArg(recipeMap, "getPrimaryRecipeCategory");
        return (String) invokeNoArg(cat, "getUniqueID");
    }

    private static void openHeiCategory(String uid) throws Exception {
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        Object recipesGui = invokeNoArg(jeiRuntime, "getRecipesGui");
        recipesGui.getClass().getMethod("showCategories", List.class)
                .invoke(recipesGui, Collections.singletonList(uid));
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
        LOGGER.error("GTQT_W7_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void saveScreenFramebuffer(Class<?> mcCls, Object mc, String prefix, File file) throws Exception {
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

    private static boolean isHandGuiScreen(Object screen) throws Exception {
        if (screen == null) return false;
        Class<?> mui = Class.forName("com.cleanroommc.modularui.api.IMuiScreen");
        if (!mui.isInstance(screen)) return false;
        Object ms = mui.getMethod("getScreen").invoke(screen);
        if (!"com.drppp.drtech.client.gui.KitchenCardScreen".equals(ms.getClass().getName())) return false;
        Object container = Class.forName("com.cleanroommc.modularui.screen.ModularScreen")
                .getMethod("getContainer").invoke(ms);
        Object data = Class.forName("com.cleanroommc.modularui.screen.ModularContainer")
                .getMethod("getGuiData").invoke(container);
        return Class.forName("com.cleanroommc.modularui.factory.HandGuiData").isInstance(data);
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
