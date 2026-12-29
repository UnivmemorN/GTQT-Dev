package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_bio_postuhv_l2_probe", name = "GTQT Bio PostUHV L2 Probe", version = "1.0.0",
        acceptableRemoteVersions = "*")
public final class BioPostUhvL2Probe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_bio_postuhv_l2_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.bio_postuhv_l2.probe");
    private static final String[] SHOTS = {
            "01_guideqt_refrigeration_12pct.png",
            "02_hei_max_circuit_uses.png",
            "03_hei_multiblock_power_substation.png",
            "04_hei_mixer_algae_decoupled.png"
    };

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private boolean clientPreflightDone;
    private boolean screenOpened;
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
        LOGGER.info("GTQT_BIO_POSTUHV_L2_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.error("GTQT_BIO_POSTUHV_L2_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private static void assertPostUhvVisibilityAbsent() {
        try {
            Class.forName("gregtech.api.util.PostUhvVisibility", false, BioPostUhvL2Probe.class.getClassLoader());
        } catch (ClassNotFoundException expected) {
            return;
        }
        throw new IllegalStateException("Obsolete gregtech.api.util.PostUhvVisibility is still present");
    }

    private void verifyServerPreflight() throws Exception {
        assertPostUhvVisibilityAbsent();
        Class<?> rmCls = Class.forName("gregtech.api.recipes.RecipeMap");
        Collection<?> maps = (Collection<?>) rmCls.getMethod("getRecipeMaps").invoke(null);
        for (Object m : maps) {
            String name = String.valueOf(rmCls.getField("unlocalizedName").get(m));
            if ("enzymatic_reactor".equals(name) || name.startsWith("biology_")) {
                throw new IllegalStateException("Legacy biology RecipeMap still registered: " + name);
            }
        }

        Class<?> coreMats = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials");
        assertMatId(coreMats, "SolarSaltCold", 6348);
        assertMatId(coreMats, "SolarSaltHot", 6349);
        assertMatId(coreMats, "L2RefrigerantCold", 6350);
        assertMatId(coreMats, "L2RefrigerantHot", 6351);
        assertMatId(coreMats, "HotWater", 6352);

        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Object blocksReg = Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries")
                .getField("BLOCKS").get(null);
        Method containsKey = blocksReg.getClass().getMethod("containsKey", rlCls);
        for (String b : new String[]{"bioreactor_casing", "bioreactor_core", "mutagenesis_casing"}) {
            Object rl = rlCls.getConstructor(String.class, String.class).newInstance("gtqtcore", b);
            if ((Boolean) containsKey.invoke(blocksReg, rl)) {
                throw new IllegalStateException("Legacy biology block still registered: gtqtcore:" + b);
            }
        }
        Object mteManager = Class.forName("gregtech.api.GregTechAPI").getField("mteManager").get(null);
        Object coreReg = mteManager.getClass().getMethod("getRegistry", String.class).invoke(mteManager, "gtqtcore");
        Method getObj = Class.forName("net.minecraft.util.registry.RegistrySimple")
                .getMethod("func_82594_a", Object.class);
        for (String id : new String[]{"algae_farm", "industrial_bio_reactor", "mutagenesis_chamber", "enzymatic_reactor", "culture.lv"}) {
            Object rl = rlCls.getConstructor(String.class, String.class).newInstance("gtqtcore", id);
            if (getObj.invoke(coreReg, rl) != null) {
                throw new IllegalStateException("Legacy biology MTE still registered: gtqtcore:" + id);
            }
        }

        Class<?> gtMaps = Class.forName("gregtech.api.recipes.RecipeMaps");
        Object mixer = gtMaps.getField("MIXER_RECIPES").get(null);
        Object fluidHeater = gtMaps.getField("FLUID_HEATER_RECIPES").get(null);
        Object lcr = gtMaps.getField("LARGE_CHEMICAL_RECIPES").get(null);
        Class<?> coreItems = Class.forName("meowmel.gtqtcore.common.items.GTQTMetaItems");
        assertRecipeProducesItem(mixer, metaStack(coreItems, "ORDINARY_ALGAE"), "ORDINARY_ALGAE");
        assertRecipeProducesItem(lcr, metaStack(coreItems, "BIOCELL"), "BIOCELL");
        assertRecipeProducesFluid(fluidHeater, "sterilized_bio_catalyst_medium");

        Class<?> engine = Class.forName("meowmel.gtqtcore.api.heat.ExternalThermalExchangeEngine");
        int euPerL = engine.getField("CREDIT_EU_PER_LITER").getInt(null);
        int denom = engine.getField("CREDIT_DENOMINATOR").getInt(null);
        Method coldLiters = engine.getMethod("coldLiters", long.class);
        int l1 = (Integer) coldLiters.invoke(null, 1L);
        int l2 = (Integer) coldLiters.invoke(null, 2L);
        int l3 = (Integer) coldLiters.invoke(null, 3L);
        int l96 = (Integer) coldLiters.invoke(null, 96L);
        int baseEu = Class.forName("meowmel.gtqtcore.api.heat.L2Regeneration").getField("BASE_EU").getInt(null);
        if (euPerL != 2 || denom != 5 || l1 != 1 || l2 != 1 || l3 != 2 || l96 != 48 || baseEu != 80) {
            throw new IllegalStateException("L2 math mismatch: euPerL=" + euPerL + " denom=" + denom
                    + " l1=" + l1 + " l2=" + l2 + " l3=" + l3 + " l96=" + l96 + " baseEu=" + baseEu);
        }

        LOGGER.info("GTQT_BIO_POSTUHV_L2_PREFLIGHT_OK bioMaps=0 thermalIds=6348..6352 decoupledRecipes=ok l2EuPerL="
                + euPerL + " coldLiters96=" + l96 + " visibilityClass=absent");
    }

    private static void assertMatId(Class<?> matsCls, String fieldName, int expected) throws Exception {
        Object mat = matsCls.getField(fieldName).get(null);
        int id = (Integer) mat.getClass().getMethod("getId").invoke(mat);
        if (id != expected) {
            throw new IllegalStateException("Material " + fieldName + " ID drift: got=" + id + " expected=" + expected);
        }
    }

    private static Object metaStack(Class<?> itemsCls, String fieldName) throws Exception {
        Object mv = itemsCls.getField(fieldName).get(null);
        return mv.getClass().getMethod("getStackForm").invoke(mv);
    }

    private static void assertRecipeProducesItem(Object recipeMap, Object expectedStack, String label) throws Exception {
        Collection<?> recipes = (Collection<?>) recipeMap.getClass().getMethod("getRecipeList").invoke(recipeMap);
        Object expectedItem = expectedStack.getClass().getMethod("func_77973_b").invoke(expectedStack);
        int expectedMeta = (Integer) expectedStack.getClass().getMethod("func_77960_j").invoke(expectedStack);
        for (Object r : recipes) {
            List<?> outs = (List<?>) r.getClass().getMethod("getOutputs").invoke(r);
            for (Object o : outs) {
                Object it = o.getClass().getMethod("func_77973_b").invoke(o);
                int mt = (Integer) o.getClass().getMethod("func_77960_j").invoke(o);
                if (it == expectedItem && mt == expectedMeta) return;
            }
        }
        throw new IllegalStateException("Missing decoupled producer recipe for item " + label);
    }

    private static void assertRecipeProducesFluid(Object recipeMap, String fluidName) throws Exception {
        Collection<?> recipes = (Collection<?>) recipeMap.getClass().getMethod("getRecipeList").invoke(recipeMap);
        for (Object r : recipes) {
            List<?> outs = (List<?>) r.getClass().getMethod("getFluidOutputs").invoke(r);
            for (Object fs : outs) {
                Object fl = fs.getClass().getMethod("getFluid").invoke(fs);
                String name = String.valueOf(fl.getClass().getMethod("getName").invoke(fl));
                if (fluidName.equals(name)) return;
            }
        }
        throw new IllegalStateException("Missing decoupled producer recipe for fluid " + fluidName);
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
                if (clientStage >= SHOTS.length) {
                    handleDisconnect(mcCls, mc, screen, world);
                }
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) player.getClass().getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=bio_postuhv_l2 user=" + name);
                }
                return;
            }
            if (!clientPreflightDone) {
                verifyClientHei();
                clientPreflightDone = true;
            }

            File shotDir = new File(System.getProperty("gtqt.bio_postuhv_l2.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage < SHOTS.length) {
                if (!screenOpened) {
                    if (screen != null && stageTicks < 15) return;
                    openStageScreen(clientStage);
                    screenOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (!isExpectedScreen(clientStage, screen)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 140) {
                        throw new IllegalStateException("Expected screen did not open for stage " + clientStage
                                + " current=" + (screen == null ? "null" : screen.getClass().getName()));
                    }
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_BIO_POSTUHV_L2", new File(shotDir, SHOTS[clientStage]));
                closeGui(mc);
                clientStage++;
                screenOpened = false;
                stageTicks = 0;
                guiOpenTicks = 0;
                if (clientStage == SHOTS.length) {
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
            LOGGER.error("GTQT_BIO_POSTUHV_L2_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientHei() throws Exception {
        assertPostUhvVisibilityAbsent();
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");

        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        if (jeiRuntime == null) throw new IllegalStateException("jeiRuntime is null");

        Class<?> runtimeIf = Class.forName("mezz.jei.api.IJeiRuntime");
        Class<?> filterIf = Class.forName("mezz.jei.api.IIngredientFilter");
        Class<?> regIf = Class.forName("mezz.jei.api.IRecipeRegistry");
        Class<?> catIf = Class.forName("mezz.jei.api.recipe.IRecipeCategory");

        Object filter = runtimeIf.getMethod("getIngredientFilter").invoke(jeiRuntime);
        filterIf.getMethod("setFilterText", String.class).invoke(filter, "");
        Collection<?> visibleIngredients = (Collection<?>) filterIf.getMethod("getFilteredIngredients").invoke(filter);
        Set<String> visibleKeys = new HashSet<>();
        for (Object st : visibleIngredients) {
            if (stackCls.isInstance(st)) {
                visibleKeys.add(stackKey(st));
            }
        }

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        for (String name : new String[]{"CREATIVE_ENERGY", "CREATIVE_CHEST", "CREATIVE_TANK"}) {
            assertVisible(visibleKeys, mteStack(gtMtes.getField(name).get(null)), name);
        }

        Object[] hulls = (Object[]) gtMtes.getField("HULL").get(null);
        for (int tier = 9; tier <= 14; tier++) {
            assertVisible(visibleKeys, mteStack(hulls[tier]), "HULL[" + tier + "]");
        }

        Class<?> coreItems = Class.forName("meowmel.gtqtcore.common.items.GTQTMetaItems");
        for (String name : new String[]{"SPINTRONIC_PROCESSOR_UHV", "GOOWARE_MAINFRAME_UEV",
                "OPTICAL_MAINFRAME_UIV", "SPINTRONIC_MAINFRAME_UXV", "COSMIC_MAINFRAME_OpV"}) {
            assertVisible(visibleKeys, metaStack(coreItems, name), name);
        }

        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        for (String name : new String[]{"EXO_FOUNDRY", "NANOCHIP_ASSEMBLY_COMPLEX", "GODFORGE_SMELTING_MODULE"}) {
            assertVisible(visibleKeys, mteStack(coreMtes.getField(name).get(null)), name);
        }

        assertVisible(visibleKeys, itemStack("drtech", "seed_bed", 7), "drtech:seed_bed@7");
        assertVisible(visibleKeys, itemStack("drtech", "seed_bed", 8), "drtech:seed_bed@8");
        assertVisible(visibleKeys, itemStack("pollution", "pollution_meta_item_1", 507), "pollution:causality_catalyst");

        Class<?> tabsCls = Class.forName("meowmel.gtqtcore.common.creativetab.GTQTCreativeTabs");
        Method createIcon = Class.forName("net.minecraft.creativetab.CreativeTabs").getMethod("func_78016_d");
        Object circuitIcon = createIcon.invoke(tabsCls.getField("GTQTCore_CIRCUIT").get(null));
        Object spaceIcon = createIcon.invoke(tabsCls.getField("GTQTCore_SPACE").get(null));
        if (!stackKey(circuitIcon).equals(stackKey(metaStack(coreItems, "SUPRACAUSAL_MAINFRAME_MAX"))) ||
                !stackKey(spaceIcon).equals(stackKey(metaStack(coreItems, "MINING_DRONE_MAX")))) {
            throw new IllegalStateException("Expected MAX circuit and space icons, got "
                    + stackKey(circuitIcon) + " and " + stackKey(spaceIcon));
        }
        assertVisible(visibleKeys, circuitIcon, "SUPRACAUSAL_MAINFRAME_MAX");
        assertVisible(visibleKeys, spaceIcon, "MINING_DRONE_MAX");

        Object recipeReg = runtimeIf.getMethod("getRecipeRegistry").invoke(jeiRuntime);
        List<?> categories = (List<?>) regIf.getMethod("getRecipeCategories").invoke(recipeReg);
        Method getUid = catIf.getMethod("getUid");
        Set<String> catUids = new HashSet<>();
        for (Object c : categories) {
            catUids.add(String.valueOf(getUid.invoke(c)));
        }
        Class<?> coreMapsCls = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps");
        Object gfMap = coreMapsCls.getField("GODFORGE_SMELTING_RECIPES").get(null);
        Object ncMap = coreMapsCls.getField("NANOCHIP_ASSEMBLY_MATRIX_RECIPES").get(null);
        Class<?> mapCls = Class.forName("gregtech.api.recipes.RecipeMap");
        Method primary = mapCls.getMethod("getPrimaryRecipeCategory");
        Method uniqueId = Class.forName("gregtech.api.recipes.category.GTRecipeCategory").getMethod("getUniqueID");
        Object gfCategory = primary.invoke(gfMap);
        String gfUid = (String) uniqueId.invoke(gfCategory);
        String ncUid = (String) uniqueId.invoke(primary.invoke(ncMap));
        Map<?, ?> gfRecipes = (Map<?, ?>) mapCls.getMethod("getRecipesByCategory").invoke(gfMap);
        List<?> smelting = (List<?>) gfRecipes.get(gfCategory);
        boolean populated = smelting != null && !smelting.isEmpty();
        if (populated && !catUids.contains(gfUid)) {
            throw new IllegalStateException("Missing populated Godforge HEI category: " + gfUid);
        }
        for (String uid : new String[]{"gtqtcore:exo_foundry_modules", ncUid, "gtqtcore:circuit", "gregtech.multiblock_info"}) {
            if (!catUids.contains(uid)) {
                throw new IllegalStateException("Missing HEI category: " + uid);
            }
        }
        Object circuits = regIf.getMethod("getRecipeCategory", String.class).invoke(recipeReg, "gtqtcore:circuit");
        Object focus = createFocus(recipeReg, "INPUT", circuitIcon);
        List<?> wrappers = (List<?>) regIf.getMethod("getRecipeWrappers", catIf, Class.forName("mezz.jei.api.recipe.IFocus"))
                .invoke(recipeReg, circuits, focus);
        if (wrappers.isEmpty()) {
            throw new IllegalStateException("Missing MAX mainframe input in HEI gtqtcore:circuit");
        }

        LOGGER.info("GTQT_BIO_POSTUHV_L2_CLIENT_PREFLIGHT_OK visibilityClass=absent hulls=UHV..MAX circuits=UHV..MAX tabs=MAX "
                + "godforgeSmelting=" + (populated ? "visible" : "empty") + " visibleHeiItems=" + visibleKeys.size()
                + " categories=" + catUids.size());
    }

    private static void assertVisible(Set<String> visibleKeys, Object stack, String label) throws Exception {
        String key = stackKey(stack);
        if (!visibleKeys.contains(key)) {
            throw new IllegalStateException("Expected visible in live HEI but missing: " + label + " (" + key + ")");
        }
    }

    private static Object mteStack(Object mte) throws Exception {
        return Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("getStackForm").invoke(mte);
    }

    private static Object itemStack(String mod, String name, int meta) throws Exception {
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Object itemsReg = Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries")
                .getField("ITEMS").get(null);
        Object rl = rlCls.getConstructor(String.class, String.class).newInstance(mod, name);
        Object item = Class.forName("net.minecraftforge.registries.IForgeRegistry")
                .getMethod("getValue", rlCls).invoke(itemsReg, rl);
        if (item == null) throw new IllegalStateException("Missing item " + mod + ":" + name);
        return Class.forName("net.minecraft.item.ItemStack")
                .getConstructor(Class.forName("net.minecraft.item.Item"), int.class, int.class)
                .newInstance(item, 1, meta);
    }

    private static String stackKey(Object stack) throws Exception {
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object item = stackCls.getMethod("func_77973_b").invoke(stack);
        Object rn = Class.forName("net.minecraftforge.registries.IForgeRegistryEntry")
                .getMethod("getRegistryName").invoke(item);
        int meta = (Integer) stackCls.getMethod("func_77960_j").invoke(stack);
        return rn + "@" + meta;
    }

    private static Object createFocus(Object recipeReg, String mode, Object stack) throws Exception {
        Class<?> modeCls = Class.forName("mezz.jei.api.recipe.IFocus$Mode");
        return Class.forName("mezz.jei.api.IRecipeRegistry").getMethod("createFocus", modeCls, Object.class)
                .invoke(recipeReg, modeCls.getField(mode).get(null), stack);
    }

    private static void openStageScreen(int stage) throws Exception {
        if (stage == 0) {
            Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                    .invoke(null, "gtqt/refrigeration");
            return;
        }
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        Class<?> runtimeIf = Class.forName("mezz.jei.api.IJeiRuntime");
        Class<?> guiIf = Class.forName("mezz.jei.api.IRecipesGui");
        Object recipesGui = runtimeIf.getMethod("getRecipesGui").invoke(jeiRuntime);
        Object recipeReg = runtimeIf.getMethod("getRecipeRegistry").invoke(jeiRuntime);
        Object focus;
        if (stage == 1) {
            Class<?> coreItems = Class.forName("meowmel.gtqtcore.common.items.GTQTMetaItems");
            focus = createFocus(recipeReg, "INPUT", metaStack(coreItems, "SUPRACAUSAL_MAINFRAME_MAX"));
        } else if (stage == 2) {
            Object ps = Class.forName("gregtech.common.metatileentities.MetaTileEntities")
                    .getField("POWER_SUBSTATION").get(null);
            focus = createFocus(recipeReg, "INPUT", mteStack(ps));
        } else {
            Class<?> coreItems = Class.forName("meowmel.gtqtcore.common.items.GTQTMetaItems");
            focus = createFocus(recipeReg, "OUTPUT", metaStack(coreItems, "ORDINARY_ALGAE"));
        }
        guiIf.getMethod("show", Class.forName("mezz.jei.api.recipe.IFocus"))
                .invoke(recipesGui, focus);
    }

    private static boolean isExpectedScreen(int stage, Object screen) {
        if (screen == null) return false;
        String name = screen.getClass().getName();
        return stage == 0 ? name.contains("GuideScreen") : name.contains("RecipesGui");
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
        LOGGER.error("GTQT_BIO_POSTUHV_L2_CLIENT_FAILED reason=" + reason);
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
}
