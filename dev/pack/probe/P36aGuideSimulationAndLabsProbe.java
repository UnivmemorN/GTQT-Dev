package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

@Mod(modid = "gtqt_p36a_probe", name = "GTQT P3.6-A Probe", version = "1.0.0", acceptableRemoteVersions = "*")
public class P36aGuideSimulationAndLabsProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p36a_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p36a.probe");

    private static final String[] EXPECTED_GUIDEQT_PAGES = {
            "gtqt",
            "gtqt/thermal",
            "gtqt/pressure",
            "gtqt/exchange",
            "gtqt/refrigeration",
            "gtqt/regulator",
            "gtqt/simulator",
            "gtqt/troubleshooting"
    };

    private static final String[] EXPECTED_SCENES = {
            "gtqtcore:process_window",
            "gtqtcore:network_compare",
            "gtqtcore:failure_lab"
    };

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private boolean scrolledCurrentGuide;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_P36A_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        loadComplete = true;
    }

    @Mod.EventHandler
    public void onServerStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            verifyServerPureKernels();
        } catch (Throwable t) {
            LOGGER.error("GTQT_P36A_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPureKernels() throws Exception {
        Class<?> programCls = Class.forName("meowmel.gtqtcore.api.heat.ThermalProgram");
        Class<?> windowLabCls = Class.forName("meowmel.gtqtcore.api.thermal.ProcessWindowLab");
        Class<?> failureLabCls = Class.forName("meowmel.gtqtcore.api.thermal.FailureReproLab");
        Class<?> scenarioCls = Class.forName("meowmel.gtqtcore.api.thermal.FailureReproLab$Scenario");
        Class<?> requestCls = Class.forName("meowmel.gtqtcore.api.thermal.ThermalSimRequest");

        Method windowMethod = windowLabCls.getMethod("window", programCls, double.class, double.class, double.class);
        Method trajMethod = windowLabCls.getMethod("trajectory", programCls, double.class, boolean.class, double.class);
        Object[] programs = programCls.getEnumConstants();
        if (programs.length != 4) {
            throw new IllegalStateException("Expected 4 ThermalProgram values, got " + programs.length);
        }
        int delivered = 0;
        for (Object prog : programs) {
            int targetK = programCls.getField("targetK").getInt(prog);
            int maxTransit = programCls.getField("maxTransitTicks").getInt(prog);
            Object win = windowMethod.invoke(null, prog, (double) targetK, 8_100_000.0, 343.0);
            if (!win.getClass().getField("inSoak").getBoolean(win)) {
                throw new IllegalStateException("Expected inSoak=true for " + prog);
            }
            Object okTraj = trajMethod.invoke(null, prog, 8_100_000.0, false, 100.0);
            String okPhase = String.valueOf(okTraj.getClass().getField("phase").get(okTraj));
            double transit = okTraj.getClass().getField("transitTicks").getDouble(okTraj);
            if (!"DELIVERING".equals(okPhase) || !(transit > 0.0 && transit <= maxTransit)) {
                throw new IllegalStateException("Trajectory failed for " + prog + ": phase=" + okPhase + " transit=" + transit);
            }
            delivered++;
        }
        Object failTraj = trajMethod.invoke(null, programs[0], 8_100_000.0, false, 0.0);
        String failPhase = String.valueOf(failTraj.getClass().getField("phase").get(failTraj));
        if (!"REWORK_WAIT".equals(failPhase)) {
            throw new IllegalStateException("Expected REWORK_WAIT on 0% quench reserve, got " + failPhase);
        }

        Method evalMethod = failureLabCls.getMethod("evaluate", scenarioCls, double.class, double.class);
        Object[] scenarios = scenarioCls.getEnumConstants();
        if (scenarios.length != 6) {
            throw new IllegalStateException("Expected 6 FailureReproLab scenarios, got " + scenarios.length);
        }
        for (Object sc : scenarios) {
            Object ctrlA = scenarioCls.getField("a").get(sc);
            Object ctrlB = scenarioCls.getField("b").get(sc);
            double initA = ctrlA.getClass().getField("initial").getDouble(ctrlA);
            double initB = ctrlB.getClass().getField("initial").getDouble(ctrlB);
            double fixA = ctrlA.getClass().getField("fix").getDouble(ctrlA);
            double fixB = ctrlB.getClass().getField("fix").getDouble(ctrlB);
            Object faulty = evalMethod.invoke(null, sc, initA, initB);
            Object fixed = evalMethod.invoke(null, sc, fixA, fixB);
            if (faulty.getClass().getField("green").getBoolean(faulty)) {
                throw new IllegalStateException("Scenario " + sc + " should start faulty");
            }
            if (!fixed.getClass().getField("green").getBoolean(fixed)) {
                throw new IllegalStateException("Scenario " + sc + " should recover to green");
            }
        }

        Method parseReq = requestCls.getMethod("parse", String[].class);
        Object reqDefault = parseReq.invoke(null, (Object) new String[0]);
        Object reqWindow = parseReq.invoke(null, (Object) new String[]{"window", "gtqtcore:hssg_gear"});
        Object reqLab = parseReq.invoke(null, (Object) new String[]{"lab", "pipe_overheat"});
        if (!"compare".equals(requestCls.getField("tab").get(reqDefault))
                || !"window".equals(requestCls.getField("tab").get(reqWindow))
                || !"lab".equals(requestCls.getField("tab").get(reqLab))) {
            throw new IllegalStateException("ThermalSimRequest.parse mismatch");
        }
        LOGGER.info("GTQT_P36A_PREFLIGHT_OK programs=" + delivered + " scenarios=" + scenarios.length + " reworkVerified=true");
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
                if (clientStage >= 8) {
                    handleDisconnect(mcCls, mc, screen, world);
                } else {
                    connectIfAtMainMenu(mc, screen);
                }
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p36a user=" + name);
                }
                return;
            }

            File shotDir = new File(System.getProperty("gtqt.p36a.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            // Stage 0: Verify SimulationBlockRegistry + GuideQT 8 pages + 0 warnings, then open gtqt/pressure
            if (clientStage == 0) {
                verifyGuideQtAndScenes();
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class).invoke(null, "gtqt/pressure");
                clientStage = 1;
                stageTicks = 0;
                guiOpenTicks = 0;
                scrolledCurrentGuide = false;
                return;
            }

            // Stage 1: GuideQT gtqt/pressure scrolled to gtqtcore:process_window SimulationBlock -> Shot 01
            if (clientStage == 1) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 120) throw new IllegalStateException("GuideScreen(gtqt/pressure) did not open");
                    return;
                }
                if (++guiOpenTicks < 10) return;
                if (!scrolledCurrentGuide) {
                    scrollGuideToSimulation(screen, "gtqtcore:process_window");
                    scrolledCurrentGuide = true;
                    guiOpenTicks = 0;
                    return;
                }
                if (guiOpenTicks < 15) return;
                verifySimulationBlockHealthy(screen, "gtqtcore:process_window");
                if (!captureAnyGuiScreenshot("GTQT_P36A",
                        new File(shotDir, "01_guideqt_pressure_process_window.png"), guideScreenCls)) {
                    failClient("Screenshot 01 failed");
                    return;
                }
                Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                        .invoke(null, "gtqt/troubleshooting");
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                scrolledCurrentGuide = false;
                return;
            }

            // Stage 2: GuideQT gtqt/troubleshooting scrolled to gtqtcore:failure_lab SimulationBlock -> Shot 02, then click open button
            if (clientStage == 2) {
                Class<?> guideScreenCls = Class.forName("meowmel.guideqt.gui.GuideScreen");
                if (!guideScreenCls.isInstance(screen)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 120) throw new IllegalStateException("GuideScreen(gtqt/troubleshooting) did not open");
                    return;
                }
                if (++guiOpenTicks < 10) return;
                if (!scrolledCurrentGuide) {
                    scrollGuideToSimulation(screen, "gtqtcore:failure_lab");
                    scrolledCurrentGuide = true;
                    guiOpenTicks = 0;
                    return;
                }
                if (guiOpenTicks < 15) return;
                Object simBlock = verifySimulationBlockHealthy(screen, "gtqtcore:failure_lab");
                if (!captureAnyGuiScreenshot("GTQT_P36A",
                        new File(shotDir, "02_guideqt_troubleshooting_failure_lab.png"), guideScreenCls)) {
                    failClient("Screenshot 02 failed");
                    return;
                }
                // Click the embedded SimulationBlock's Open button -> verifies trusted Runnable -> CommandThermalSim -> ThermalSimScreen(lab)
                clickSimulationOpenButton(simBlock);
                clientStage = 3;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            // Stage 3: Verify GuideQT open button launched standalone ThermalSimScreen(lab, boiler_starve) -> Shot 03
            if (clientStage == 3) {
                Object panel = findOpenPanel("thermal_sim");
                if (panel == null) {
                    if (stageTicks > 120) throw new IllegalStateException("GuideQT open action did not launch ThermalSimScreen(lab)");
                    return;
                }
                if (++guiOpenTicks < 18) return;
                Object curScreen = currentModularScreen();
                boolean clientOnly = (Boolean) curScreen.getClass().getMethod("isClientOnly").invoke(curScreen);
                String exp = String.valueOf(panel.getClass().getMethod("getExperimentId").invoke(panel));
                String preset = String.valueOf(panel.getClass().getMethod("getPresetId").invoke(panel));
                if (!clientOnly || !"lab".equals(exp) || !"boiler_starve".equals(preset)) {
                    throw new IllegalStateException("Expected clientOnly lab/boiler_starve, got clientOnly="
                            + clientOnly + " exp=" + exp + " preset=" + preset);
                }
                if (!captureCurrentModularScreenshot("GTQT_P36A",
                        new File(shotDir, "03_thermalsim_failure_lab_mui2.png"))) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                LOGGER.info("GTQT_P36A_GUIDE_OPEN_BRIDGE_OK experiment=" + exp + " preset=" + preset);
                // Switch to Process Window tab
                clickNamedWidget(panel, "experiment_window");
                clientStage = 4;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            // Stage 4: ThermalSimPanel Process Window TP view -> Shot 04, then toggle to TT trajectory view
            if (clientStage == 4) {
                Object panel = findOpenPanel("thermal_sim");
                if (panel == null) throw new IllegalStateException("thermal_sim closed during tab switch to window");
                if (++guiOpenTicks < 12) return;
                String exp = String.valueOf(panel.getClass().getMethod("getExperimentId").invoke(panel));
                if (!"window".equals(exp)) {
                    throw new IllegalStateException("Expected experiment=window, got " + exp);
                }
                if (!captureCurrentModularScreenshot("GTQT_P36A",
                        new File(shotDir, "04_thermalsim_process_window_tp_mui2.png"))) {
                    failClient("Screenshot 04 failed");
                    return;
                }
                clickNamedWidget(panel, "window_choice_1");
                clientStage = 5;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            // Stage 5: ThermalSimPanel Process Window T(t) Trajectory view -> Shot 05, then verify compare tab
            if (clientStage == 5) {
                Object panel = findOpenPanel("thermal_sim");
                if (panel == null) throw new IllegalStateException("thermal_sim closed during TP->TT toggle");
                if (++guiOpenTicks < 12) return;
                if (!captureCurrentModularScreenshot("GTQT_P36A",
                        new File(shotDir, "05_thermalsim_trajectory_tt_mui2.png"))) {
                    failClient("Screenshot 05 failed");
                    return;
                }
                clickNamedWidget(panel, "experiment_compare");
                clientStage = 6;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            // Stage 6: Verify Compare tab still runs A/B simulation cleanly, then close & test /thermalsim window command path
            if (clientStage == 6) {
                Object panel = findOpenPanel("thermal_sim");
                if (panel == null) throw new IllegalStateException("thermal_sim closed during switch to compare");
                if (++guiOpenTicks < 8) return;
                String exp = String.valueOf(panel.getClass().getMethod("getExperimentId").invoke(panel));
                Object resA = panel.getClass().getMethod("getResultA").invoke(panel);
                Object resB = panel.getClass().getMethod("getResultB").invoke(panel);
                if (!"compare".equals(exp) || resA == null || resB == null) {
                    throw new IllegalStateException("Compare tab invalid: exp=" + exp + " resA=" + resA + " resB=" + resB);
                }
                mcCls.getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen")).invoke(mc, (Object) null);
                Class<?> cmdCls = Class.forName("meowmel.gtqtcore.client.command.CommandThermalSim");
                Class<?> reqCls = Class.forName("meowmel.gtqtcore.api.thermal.ThermalSimRequest");
                Object req = reqCls.getMethod("parse", String[].class)
                        .invoke(null, (Object) new String[]{"window", "gtqtcore:hssg_gear"});
                cmdCls.getMethod("requestOpen", reqCls).invoke(null, req);
                clientStage = 7;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            // Stage 7: Verify CommandThermalSim -> ClientEventHandler opened window/gtqtcore:hssg_gear, then disconnect
            if (clientStage == 7) {
                Object panel = findOpenPanel("thermal_sim");
                if (panel == null) {
                    if (stageTicks > 80) throw new IllegalStateException("CommandThermalSim failed to open window/hssg_gear");
                    return;
                }
                String exp = String.valueOf(panel.getClass().getMethod("getExperimentId").invoke(panel));
                String preset = String.valueOf(panel.getClass().getMethod("getPresetId").invoke(panel));
                if (!"window".equals(exp) || !"gtqtcore:hssg_gear".equals(preset)) {
                    throw new IllegalStateException("Command handoff mismatch: exp=" + exp + " preset=" + preset);
                }
                LOGGER.info("GTQT_P36A_THERMALSIM_TABS_OK compare=ok window=ok lab=ok commandPreset=" + preset);
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                world.getClass().getMethod("func_72882_A").invoke(world);
                clientStage = 8;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage == 8) {
                handleDisconnect(mcCls, mc, screen, world);
            }
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_P36A_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyGuideQtAndScenes() throws Exception {
        Class<?> regCls = Class.forName("meowmel.guideqt.sim.SimulationBlockRegistry");
        Method isRegistered = regCls.getMethod("isRegistered", String.class);
        for (String scene : EXPECTED_SCENES) {
            if (!(Boolean) isRegistered.invoke(null, scene)) {
                throw new IllegalStateException("SimulationBlockRegistry missing scene: " + scene);
            }
        }
        Class<?> cfgCls = Class.forName("meowmel.guideqt.GuideQTConfig");
        File guideDir = (File) cfgCls.getMethod("guideDir").invoke(null);
        File gtqtPagesDir = new File(guideDir, "pages/gtqt");
        Map<String, String> before = hashMarkdownDir(gtqtPagesDir);
        if (before.size() != EXPECTED_GUIDEQT_PAGES.length) {
            throw new IllegalStateException("Expected " + EXPECTED_GUIDEQT_PAGES.length
                    + " pages under " + gtqtPagesDir + ", found " + before.keySet());
        }
        cfgCls.getMethod("updateDefaults", File.class).invoke(null, guideDir);
        Map<String, String> after = hashMarkdownDir(gtqtPagesDir);
        if (!before.equals(after)) {
            throw new IllegalStateException("GuideQTConfig.updateDefaults modified GTQT pages!");
        }
        Object book = Class.forName("meowmel.guideqt.GuideQT").getMethod("reload").invoke(null);
        List<?> warnings = (List<?>) Class.forName("meowmel.guideqt.content.GuideLoader")
                .getMethod("validate", book.getClass()).invoke(null, book);
        if (!warnings.isEmpty()) {
            throw new IllegalStateException("GuideLoader.validate returned warnings: " + warnings);
        }
        Method pageMethod = book.getClass().getMethod("page", String.class);
        for (String id : EXPECTED_GUIDEQT_PAGES) {
            if (pageMethod.invoke(book, id) == null) {
                throw new IllegalStateException("GuideBook missing expected page: " + id);
            }
        }
        LOGGER.info("GTQT_P36A_GUIDEQT_VALIDATE_OK pages=" + EXPECTED_GUIDEQT_PAGES.length
                + " scenes=" + EXPECTED_SCENES.length + " warnings=0");
    }

    private void scrollGuideToSimulation(Object guideScreen, String expectedScene) throws Exception {
        Field pageField = guideScreen.getClass().getDeclaredField("page");
        pageField.setAccessible(true);
        Object page = pageField.get(guideScreen);
        if (page == null) throw new IllegalStateException("GuideScreen.page is null");
        List<?> blocks = (List<?>) page.getClass().getMethod("blocks").invoke(page);
        Class<?> simCls = Class.forName("meowmel.guideqt.block.SimulationBlock");
        int y = 0;
        int targetY = -1;
        for (Object block : blocks) {
            int mt = ((Number) block.getClass().getMethod("marginTop").invoke(block)).intValue();
            int h = ((Number) block.getClass().getMethod("height").invoke(block)).intValue();
            int mb = ((Number) block.getClass().getMethod("marginBottom").invoke(block)).intValue();
            y += mt;
            if (simCls.isInstance(block)) {
                String id = String.valueOf(simCls.getMethod("sceneId").invoke(block));
                if (expectedScene.equals(id)) {
                    targetY = Math.max(0, y - 16);
                    break;
                }
            }
            y += h + mb;
        }
        if (targetY < 0) {
            throw new IllegalStateException("SimulationBlock(" + expectedScene + ") not found in GuidePage");
        }
        Field scrollField = guideScreen.getClass().getDeclaredField("contentScroll");
        scrollField.setAccessible(true);
        Object scroll = scrollField.get(guideScreen);
        Method setTarget = scroll.getClass().getDeclaredMethod("setTarget", int.class);
        setTarget.setAccessible(true);
        setTarget.invoke(scroll, targetY);
        Method snapToTarget = scroll.getClass().getDeclaredMethod("snapToTarget");
        snapToTarget.setAccessible(true);
        snapToTarget.invoke(scroll);
    }

    private Object verifySimulationBlockHealthy(Object guideScreen, String expectedScene) throws Exception {
        Field visibleField = guideScreen.getClass().getDeclaredField("visibleBlocks");
        visibleField.setAccessible(true);
        List<?> visible = (List<?>) visibleField.get(guideScreen);
        Class<?> simCls = Class.forName("meowmel.guideqt.block.SimulationBlock");
        for (Object block : visible) {
            if (!simCls.isInstance(block)) continue;
            String id = String.valueOf(simCls.getMethod("sceneId").invoke(block));
            if (!expectedScene.equals(id)) continue;
            Field errField = simCls.getDeclaredField("error");
            errField.setAccessible(true);
            Object err = errField.get(block);
            Field frameField = simCls.getDeclaredField("frame");
            frameField.setAccessible(true);
            Object frame = frameField.get(block);
            if (err != null || frame == null) {
                throw new IllegalStateException("SimulationBlock(" + expectedScene + ") unhealthy: error=" + err + " frame=" + frame);
            }
            return block;
        }
        throw new IllegalStateException("SimulationBlock(" + expectedScene + ") not visible on GuideScreen");
    }

    private void clickSimulationOpenButton(Object simBlock) throws Exception {
        Class<?> simCls = simBlock.getClass();
        int bx = ((Number) simCls.getMethod("blockX").invoke(simBlock)).intValue();
        int by = ((Number) simCls.getMethod("blockY").invoke(simBlock)).intValue();
        int bw = ((Number) simCls.getMethod("blockWidth").invoke(simBlock)).intValue();
        boolean clicked = (Boolean) simCls.getMethod("mouseClicked", int.class, int.class, int.class)
                .invoke(simBlock, bx + bw - 20, by + 8, 0);
        if (!clicked) {
            throw new IllegalStateException("Failed to click SimulationBlock open button at (" + (bx + bw - 20) + "," + (by + 8) + ")");
        }
    }

    private static Map<String, String> hashMarkdownDir(File dir) throws Exception {
        Map<String, String> hashes = new LinkedHashMap<>();
        File[] files = dir.listFiles((d, name) -> name.endsWith(".md"));
        if (files == null) return hashes;
        Arrays.sort(files);
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (File f : files) {
            byte[] digest = md.digest(Files.readAllBytes(f.toPath()));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            hashes.put(f.getName(), sb.toString());
        }
        return hashes;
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

    private static boolean captureCurrentModularScreenshot(String prefix, File file) {
        return ProbeCommon.captureGuiScreenshot(prefix, file, null, s -> true);
    }

    private static boolean captureAnyGuiScreenshot(String prefix, File file, Class<?> expectedScreenCls) {
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            Object gui = mcCls.getField("field_71462_r").get(mc);
            if (!expectedScreenCls.isInstance(gui)) {
                throw new IllegalStateException("Expected screen " + expectedScreenCls.getName() + ", got " + gui);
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
            return true;
        } catch (Throwable t) {
            LOGGER.error(prefix + "_SCREENSHOT_FAILED file=" + file + " error=" + t, t);
            return false;
        }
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
        LOGGER.error("GTQT_P36A_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }
}
