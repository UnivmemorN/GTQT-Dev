package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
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

@Mod(modid = "gtqt_w13_14_probe", name = "GTQT Wave 13-14 Closure Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public final class Wave13_14ClosureProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_w13_14_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.w13_14.probe");
    private static final String[] HEI_SHOT_NAMES = {
            "01_hei_gt_mixer_legacy_layout.png",
            "02_hei_gt_ore_byproduct_basic.png",
            "03_hei_pollution_magic_assembler.png",
            "04_hei_core_beam_assembler.png",
            "05_hei_core_target_chamber.png"
    };

    private boolean loadComplete;
    private boolean serverRigFailed;

    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private boolean clientPreflightDone;
    private String[] heiCategoryUids;
    private boolean heiOpenedForStage;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_W13_14_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.error("GTQT_W13_14_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        Class.forName("meowmel.structurelib.integration.gregtech.GregTechBuildingAdapter");
        Class.forName("meowmel.structurelib.building.FluidBuildingAdapter");
        Class.forName("meowmel.structurelib.inventory.ResourceTransaction");
        Class.forName("meowmel.structurelib.inventory.OutputTransaction");
        Class.forName("gregtech.common.covers.CoverDigitalInterface");
        Class.forName("meowmel.gtqtcore.common.metatileentities.multi.electric.drill.VoidMinerFilter");
        LOGGER.info("GTQT_W13_14_PREFLIGHT_OK structureLib=ok digitalInterface=ok voidMinerFilter=ok");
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
                if (clientStage >= HEI_SHOT_NAMES.length) {
                    handleDisconnect(mcCls, mc, screen, world);
                }
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=w13_14 user=" + name);
                }
                return;
            }
            if (!clientPreflightDone) {
                verifyClientPreflight();
                clientPreflightDone = true;
            }

            File shotDir = new File(System.getProperty("gtqt.w13_14.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage < HEI_SHOT_NAMES.length) {
                if (!heiOpenedForStage) {
                    if (screen != null && stageTicks < 15) return;
                    openHeiCategory(heiCategoryUids[clientStage]);
                    heiOpenedForStage = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 120) {
                        throw new IllegalStateException("RecipesGui did not open for " + heiCategoryUids[clientStage]);
                    }
                    return;
                }
                if (++guiOpenTicks < 18) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_W13_14", new File(shotDir, HEI_SHOT_NAMES[clientStage]));
                closeGui(mc);
                clientStage++;
                heiOpenedForStage = false;
                stageTicks = 0;
                guiOpenTicks = 0;
                if (clientStage == HEI_SHOT_NAMES.length) {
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
            LOGGER.error("GTQT_W13_14_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientPreflight() throws Exception {
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        if (jeiRuntime == null) {
            throw new IllegalStateException("JustEnoughItemsModule.jeiRuntime is null");
        }
        Class.forName("gregtech.integration.jei.recipe.LegacyJeiRecipeLayout");
        Class.forName("gregtech.client.utils.RenderUtil");
        Class.forName("meowmel.gtqtcore.client.shader.CosmicShaderHelper");

        Class<?> gtMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        Class<?> pollMaps = Class.forName("meowmel.pollution.api.recipes.PORecipeMaps");
        Class<?> coreMaps = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps");
        String oreByProductUid = (String) Class.forName("gregtech.integration.jei.basic.OreByProductCategory")
                .getField("UID").get(null);

        heiCategoryUids = new String[] {
                categoryUid(gtMaps.getField("MIXER_RECIPES").get(null)),
                oreByProductUid,
                categoryUid(pollMaps.getField("MAGIC_ASSEMBLER_RECIPES").get(null)),
                categoryUid(coreMaps.getField("BEAM_ASSEMBLER").get(null)),
                categoryUid(coreMaps.getField("TARGET_CHAMBER").get(null))
        };
        LOGGER.info("GTQT_W13_14_CLIENT_PREFLIGHT_OK heiCategories=5 mixerUid=" + heiCategoryUids[0]
                + " oreByProductUid=" + heiCategoryUids[1]
                + " magicAsmUid=" + heiCategoryUids[2]
                + " beamAsmUid=" + heiCategoryUids[3]
                + " targetChamberUid=" + heiCategoryUids[4]);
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
        LOGGER.error("GTQT_W13_14_CLIENT_FAILED reason=" + reason);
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

    private static Object invokeNoArg(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }
}
