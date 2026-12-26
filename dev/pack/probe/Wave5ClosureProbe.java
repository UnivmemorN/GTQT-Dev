package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.BitSet;
import java.util.Collection;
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

@Mod(modid = "gtqt_w5_probe", name = "GTQT Wave 5 Closure Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class Wave5ClosureProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_w5_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.w5.probe");
    private static final String[] GUI_SHOT_NAMES = {
            "01_gt_item_bus_mui2.png",
            "02_gt_fluid_hatch_mui2.png",
            "03_core_combustor_mui2.png",
            "04_drtech_baking_oven_mui2.png",
            "05_drtech_greenhouse_mui2.png"
    };
    private static final String[] HEI_SHOT_NAMES = {
            "06_hei_gt_coke_oven.png",
            "07_hei_gt_assembly_line.png"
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
        LOGGER.info("GTQT_W5_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.error("GTQT_W5_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class<?> providerCls = Class.forName("gregtech.api.recipes.ui.JeiRecipeLayout$Provider");
        Method createLayoutM = providerCls.getMethod("createJeiLayout");

        Class<?> gtMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        String[] mapNames = { "COKE_OVEN_RECIPES", "ASSEMBLY_LINE_RECIPES" };
        int providers = 0;
        for (String name : mapNames) {
            Object rm = gtMaps.getField(name).get(null);
            Object ui = invokeNoArg(rm, "getRecipeMapUI");
            if (!providerCls.isInstance(ui) || createLayoutM.invoke(ui) == null) {
                throw new IllegalStateException("GT map not using JeiRecipeLayout.Provider: " + name);
            }
            providers++;
        }

        Class<?> combustorCls = Class.forName("meowmel.gtqtcore.common.metatileentities.steam.combustor.Combustor");
        assertFieldAbsent(combustorCls, "bronzeSlotBackgroundTexture");
        assertFieldAbsent(combustorCls, "slotFurnaceBackground");
        assertMethodAbsent(combustorCls, "getGuiTexture");

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Object itemBus = Array.get(gtMtes.getField("ITEM_IMPORT_BUS").get(null), 1);
        Object fluidHatch = Array.get(gtMtes.getField("FLUID_IMPORT_HATCH").get(null), 1);
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object combustor = Array.get(coreMtes.getField("COAL_COMBUSTOR").get(null), 1);
        Class<?> foodMtes = Class.forName("com.drppp.drtech.common.metaTileEntities.FoodMetaTileEntities");
        Object oven = foodMtes.getField("LARGE_ELECTRIC_BAKING_OVEN").get(null);
        Object greenhouse = foodMtes.getField("GREENHOUSE").get(null);
        Object[] mui2Machines = { itemBus, fluidHatch, combustor, oven, greenhouse };
        for (Object m : mui2Machines) {
            if (m == null || !((Boolean) invokeNoArg(m, "usesMui2"))) {
                throw new IllegalStateException("Expected usesMui2()=true on " + m);
            }
        }

        String packVer = (String) Class.forName("meowmel.quantumhue.notice.PackVersion")
                .getMethod("current").invoke(null);
        if (!"2.0.0pre".equals(packVer)) {
            throw new IllegalStateException("Expected PackVersion.current()=2.0.0pre, got " + packVer);
        }

        String[] retiredCfgs = {
                "config/AEWirelessChannel.cfg",
                "config/neenergistics/neenergistics.cfg",
                "config/thaumicenergistics.cfg",
                "config/thaumicenergistics.properties"
        };
        for (String rel : retiredCfgs) {
            if (new File(rel).exists()) {
                throw new IllegalStateException("Retired AE2-UEL config still present: " + rel);
            }
        }

        LOGGER.info("GTQT_W5_PREFLIGHT_OK providers=" + providers
                + " combustorClean=true mui2Machines=5 packVersion=" + packVer + " retiredCfgsAbsent=4");
    }

    private static void assertFieldAbsent(Class<?> cls, String name) {
        try {
            cls.getDeclaredField(name);
            throw new IllegalStateException("Dead field still present: " + cls.getName() + "." + name);
        } catch (NoSuchFieldException expected) {
            return;
        }
    }

    private static void assertMethodAbsent(Class<?> cls, String name) {
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                throw new IllegalStateException("Dead method still present: " + cls.getName() + "." + name);
            }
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
                LOGGER.info("GTQT_W5_SERVER_RIG_OK machines=5");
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
            LOGGER.error("GTQT_W5_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildShowcaseRig(Object world, Object player) throws Exception {
        int px = (int) Math.floor(player.getClass().getField("field_70165_t").getDouble(player));
        int py = Math.max(4, (int) Math.floor(player.getClass().getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(player.getClass().getField("field_70161_v").getDouble(player));
        world.getClass().getMethod("func_72877_b", long.class).invoke(world, 6000L);

        int cz = pz - 4;
        clearAirVolume(world, px - 5, py, cz - 2, px + 5, py + 4, cz + 2);
        Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Class<?> foodMtes = Class.forName("com.drppp.drtech.common.metaTileEntities.FoodMetaTileEntities");

        Object itemBus = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 4, py, cz),
                Array.get(gtMtes.getField("ITEM_IMPORT_BUS").get(null), 1), north, player);
        Object fluidHatch = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px - 2, py, cz),
                Array.get(gtMtes.getField("FLUID_IMPORT_HATCH").get(null), 1), north, player);
        Object combustor = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px, py, cz),
                Array.get(coreMtes.getField("COAL_COMBUSTOR").get(null), 1), north, player);
        Object oven = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 2, py, cz),
                foodMtes.getField("LARGE_ELECTRIC_BAKING_OVEN").get(null), north, player);
        Object greenhouse = placeMetaTileEntity(world, ProbeCommon.newBlockPos(px + 4, py, cz),
                foodMtes.getField("GREENHOUSE").get(null), north, player);

        serverGuiMachines = new Object[] { itemBus, fluidHatch, combustor, oven, greenhouse };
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
                if (clientStage >= GUI_SHOT_NAMES.length + HEI_SHOT_NAMES.length) {
                    handleDisconnect(mcCls, mc, screen, world);
                }
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=w5 user=" + name);
                }
                return;
            }
            if (!clientPreflightDone) {
                verifyClientPreflight();
                clientPreflightDone = true;
            }

            File shotDir = new File(System.getProperty("gtqt.w5.screenshots", "screenshots"));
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
                if (!ProbeCommon.captureGuiScreenshot("GTQT_W5",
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

            int heiIdx = clientStage - GUI_SHOT_NAMES.length;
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
                saveScreenFramebuffer(mcCls, mc, "GTQT_W5", new File(shotDir, HEI_SHOT_NAMES[heiIdx]));
                closeGui(mc);
                clientStage++;
                heiOpenedForStage = false;
                stageTicks = 0;
                guiOpenTicks = 0;
                if (clientStage == GUI_SHOT_NAMES.length + HEI_SHOT_NAMES.length) {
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
            LOGGER.error("GTQT_W5_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientPreflight() throws Exception {
        String packVer = (String) Class.forName("meowmel.quantumhue.notice.PackVersion")
                .getMethod("current").invoke(null);
        if (!"2.0.0pre".equals(packVer)) {
            throw new IllegalStateException("Client PackVersion.current() expected 2.0.0pre, got " + packVer);
        }
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        if (jeiRuntime == null) {
            throw new IllegalStateException("JustEnoughItemsModule.jeiRuntime is null");
        }
        Class<?> gtMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        heiCategoryUids = new String[] {
                categoryUid(gtMaps.getField("COKE_OVEN_RECIPES").get(null)),
                categoryUid(gtMaps.getField("ASSEMBLY_LINE_RECIPES").get(null))
        };

        Class<?> filterCls = Class.forName("meowmel.gtqtpackcompat.client.Ae2PatternCircuitFilter");
        Method circuitSlotsM = filterCls.getDeclaredMethod("circuitSlots", List.class);
        circuitSlotsM.setAccessible(true);
        Object mixerMap = gtMaps.getField("MIXER_RECIPES").get(null);
        Collection<?> recipes = (Collection<?>) invokeNoArg(mixerMap, "getRecipeList");
        int mixerCircuitRecipes = 0;
        for (Object recipe : recipes) {
            List<?> inputs = (List<?>) invokeNoArg(recipe, "getInputs");
            BitSet excluded = (BitSet) circuitSlotsM.invoke(null, inputs);
            if (!excluded.isEmpty()) {
                mixerCircuitRecipes++;
            }
        }
        if (mixerCircuitRecipes < 4) {
            throw new IllegalStateException("Expected >=4 MIXER_RECIPES with IntCircuitIngredient, got " + mixerCircuitRecipes);
        }
        LOGGER.info("GTQT_W5_CLIENT_PREFLIGHT_OK heiCategories=2 packVersion=" + packVer
                + " mixerCircuitRecipes=" + mixerCircuitRecipes
                + " cokeUid=" + heiCategoryUids[0] + " assLineUid=" + heiCategoryUids[1]);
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
        LOGGER.error("GTQT_W5_CLIENT_FAILED reason=" + reason);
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
