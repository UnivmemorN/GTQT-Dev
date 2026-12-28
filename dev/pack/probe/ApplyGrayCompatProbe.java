package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_applygray_compat_probe", name = "GTQT ApplyGray Compat Probe", version = "1.0.0",
        acceptableRemoteVersions = "*")
public final class ApplyGrayCompatProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_applygray_compat_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.applygray_compat.probe");

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private boolean clientPreflightDone;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private Object shot1Pos;
    private boolean heiOpened;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private Object dualHatchMte;
    private Object patternProviderMte;
    private int serverTicks;
    private boolean gui1Opened;
    private boolean gui2Opened;
    private int gui1ClosedTicks;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_APPLYGRAY_COMPAT_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            LOGGER.error("GTQT_APPLYGRAY_COMPAT_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        if (!Loader.isModLoaded("applygray") || !Loader.isModLoaded("ae2")) {
            throw new IllegalStateException("Expected applygray and ae2 loaded");
        }
        assertAssignable("ae2.api.networking.IInWorldGridNodeHost", "gregtech.api.metatileentity.MetaTileEntityHolder");
        assertAssignable("applygray.api.IAEManagedMetaTileEntity", "gregtech.common.metatileentities.electric.MetaTileEntityHull");
        assertAssignable("ae2.api.util.IAEWrench", "gregtech.api.items.toolitem.IGTTool");
        assertAssignable("applygray.mixins.supergiant.AccessorExecutingCraftingJob", "ae2.crafting.execution.ExecutingCraftingJob");
        assertAssignable("applygray.mixins.supergiant.AccessorPatternAccessSupport", "ae2.container.me.patternaccess.PatternAccessSession");
        assertAssignable("applygray.mixins.supergiant.AccessorPatternAccessSupportContainerTracker", "ae2.container.me.patternaccess.PatternAccessSession$ContainerTracker");

        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Object mteManager = Class.forName("gregtech.api.GregTechAPI").getField("mteManager").get(null);
        Object agReg = mteManager.getClass().getMethod("getRegistry", String.class).invoke(mteManager, "applygray");
        Method getObj = Class.forName("net.minecraft.util.registry.RegistrySimple")
                .getMethod("func_82594_a", Object.class);
        for (String id : new String[]{
                "me_dual_hatch.import", "me_pattern_provider.hv", "eco.computer",
                "quantum_storage.chest", "matter_manipulator.quantum_uplink"
        }) {
            Object rl = rlCls.getConstructor(String.class, String.class).newInstance("applygray", id);
            if (getObj.invoke(agReg, rl) == null) {
                throw new IllegalStateException("Missing ApplyGray MTE: applygray:" + id);
            }
        }

        Class<?> profCls = Class.forName("applygray.integration.ae2.recipe.MachineCapabilityProfile");
        Object profile = profCls.getMethod("capture", String.class,
                        Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase"),
                        Class.forName("[Lgregtech.api.recipes.RecipeMap;"), int.class)
                .invoke(null, "probe", null, null, 0);
        if (profile == null) throw new IllegalStateException("MachineCapabilityProfile.capture returned null");

        LOGGER.info("GTQT_APPLYGRAY_COMPAT_PREFLIGHT_OK mods=applygray+ae2 mixins=4/4 mtes=5/5 profile=ok");
    }

    private static void assertAssignable(String ifaceName, String implName) throws Exception {
        Class<?> iface = Class.forName(ifaceName);
        Class<?> impl = Class.forName(implName);
        if (!iface.isAssignableFrom(impl)) {
            throw new IllegalStateException("Mixin interface missing: " + implName + " does not implement " + ifaceName);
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

            if (!serverRigBuilt) {
                Object world = Class.forName("net.minecraft.entity.Entity").getField("field_70170_p").get(player);
                buildShowcaseRig(world, player);
                serverRigBuilt = true;
                return;
            }

            serverTicks++;
            if (!gui1Opened && serverTicks >= 20) {
                openControllerGui(dualHatchMte, player);
                gui1Opened = true;
                return;
            }
            if (gui1Opened && !gui2Opened && serverTicks >= 45) {
                Class<?> epCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
                Object openC = epCls.getField("field_71070_bA").get(player);
                Object invC = epCls.getField("field_71069_bz").get(player);
                if (openC == invC && ++gui1ClosedTicks >= 10) {
                    openControllerGui(patternProviderMte, player);
                    gui2Opened = true;
                }
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_APPLYGRAY_COMPAT_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildShowcaseRig(Object world, Object player) throws Exception {
        Class<?> entCls = Class.forName("net.minecraft.entity.Entity");
        int px = (int) Math.floor(entCls.getField("field_70165_t").getDouble(player));
        int py = Math.max(4, (int) Math.floor(entCls.getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(entCls.getField("field_70161_v").getDouble(player));
        Class.forName("net.minecraft.world.World").getMethod("func_72877_b", long.class).invoke(world, 6000L);

        int cz = pz - 3;
        clearAirVolume(world, px - 3, py, cz - 2, px + 3, py + 3, cz + 2);
        Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");

        Class<?> agMtes = Class.forName("applygray.common.ApplyGrayMetaTileEntities");
        Object dualPos = ProbeCommon.newBlockPos(px - 1, py, cz);
        dualHatchMte = placeMetaTileEntity(world, dualPos, agMtes.getField("ME_DUAL_IMPORT_HATCH").get(null), north, player);

        Object holder = ProbeCommon.getTileEntity(world, dualPos);
        Object cap = Class.forName("ae2.api.AECapabilities").getField("IN_WORLD_GRID_NODE_HOST").get(null);
        boolean hasCap = (Boolean) Class.forName("net.minecraftforge.common.capabilities.ICapabilityProvider")
                .getMethod("hasCapability", Class.forName("net.minecraftforge.common.capabilities.Capability"),
                        Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(holder, cap, null);
        if (!hasCap) {
            throw new IllegalStateException("Placed ME_DUAL_IMPORT_HATCH missing IN_WORLD_GRID_NODE_HOST capability");
        }

        Object[] providers = (Object[]) agMtes.getField("ME_PATTERN_PROVIDER").get(null);
        Object ppPos = ProbeCommon.newBlockPos(px + 1, py, cz);
        patternProviderMte = placeMetaTileEntity(world, ppPos, providers[0], north, player);

        LOGGER.info("GTQT_APPLYGRAY_COMPAT_RIG_OK dualHatchCap=true patternProvider=hv");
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
                if (clientStage >= 3) handleDisconnect(mcCls, mc, screen, world);
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) Class.forName("net.minecraft.entity.Entity")
                            .getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=applygray_compat user=" + name);
                }
                return;
            }
            if (!clientPreflightDone) {
                verifyClientPreflight();
                clientPreflightDone = true;
            }

            File shotDir = new File(System.getProperty("gtqt.applygray_compat.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage == 0) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (stageTicks > 400) throw new IllegalStateException("Timeout waiting for Dual Input Hatch MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                shot1Pos = pos;
                saveScreenFramebuffer(mcCls, mc, "GTQT_APPLYGRAY_COMPAT",
                        new File(shotDir, "01_applygray_me_dual_input_hatch_gui.png"));
                closeGui(mc);
                clientStage = 1;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 1) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null || pos.equals(shot1Pos)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 400) throw new IllegalStateException("Timeout waiting for ME Pattern Provider MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_APPLYGRAY_COMPAT",
                        new File(shotDir, "02_applygray_me_pattern_provider_gui.png"));
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 2) {
                if (!heiOpened) {
                    if (screen != null && stageTicks < 15) return;
                    openEcoComputerHeiRecipe();
                    heiOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 160) throw new IllegalStateException("Timeout waiting for ECO Computer HEI recipe");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_APPLYGRAY_COMPAT",
                        new File(shotDir, "03_hei_applygray_eco_computer_recipe.png"));
                closeGui(mc);
                clientStage = 3;
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                Class.forName("net.minecraft.world.World").getMethod("func_72882_A").invoke(world);
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            handleDisconnect(mcCls, mc, screen, world);
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_APPLYGRAY_COMPAT_CLIENT_FAILED error=" + t, t);
        }
    }

    private void verifyClientPreflight() throws Exception {
        Object loader = Class.forName("meowmel.gtqtpackcompat.mixins.PackCompatLateMixinLoader")
                .getConstructor().newInstance();
        Method queue = loader.getClass().getMethod("shouldMixinConfigQueue", String.class);
        boolean ae2Tool = (Boolean) queue.invoke(loader, "mixins.gtqtpackcompat.ae2.json");
        boolean ae2Pattern = (Boolean) queue.invoke(loader, "mixins.gtqtpackcompat.ae2pattern.json");
        if (!ae2Tool || ae2Pattern) {
            throw new IllegalStateException("PackCompat AE2 split mismatch: ae2Tool=" + ae2Tool + " ae2Pattern=" + ae2Pattern);
        }

        Class<?> visCls = Class.forName("gregtech.api.util.PostUhvVisibility");
        if (!(Boolean) visCls.getMethod("isPostUhvHidden").invoke(null)) {
            throw new IllegalStateException("Expected PostUhvVisibility.isPostUhvHidden() == true");
        }
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method isStackHidden = visCls.getMethod("isStackHidden", stackCls);

        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        if (jeiRuntime == null) throw new IllegalStateException("jeiRuntime is null");

        Class<?> runtimeIf = Class.forName("mezz.jei.api.IJeiRuntime");
        Class<?> filterIf = Class.forName("mezz.jei.api.IIngredientFilter");
        Object filter = runtimeIf.getMethod("getIngredientFilter").invoke(jeiRuntime);
        filterIf.getMethod("setFilterText", String.class).invoke(filter, "");
        Collection<?> visibleIngredients = (Collection<?>) filterIf.getMethod("getFilteredIngredients").invoke(filter);
        Set<String> visibleKeys = new HashSet<>();
        for (Object st : visibleIngredients) {
            if (stackCls.isInstance(st)) {
                visibleKeys.add(stackKey(st));
            }
        }

        assertVisible(visibleKeys, isStackHidden, itemStack("applygray", "quantum_storage_unit", 0), "quantum_storage_unit@0");
        assertVisible(visibleKeys, isStackHidden, itemStack("applygray", "quantum_storage_unit", 3), "quantum_storage_unit@3");
        assertHidden(visibleKeys, isStackHidden, itemStack("applygray", "quantum_storage_unit", 4), "quantum_storage_unit@4");
        assertHidden(visibleKeys, isStackHidden, itemStack("applygray", "quantum_storage_unit", 8), "quantum_storage_unit@8");

        Class<?> agMtes = Class.forName("applygray.common.ApplyGrayMetaTileEntities");
        Object[] providers = (Object[]) agMtes.getField("ME_PATTERN_PROVIDER").get(null);
        assertVisible(visibleKeys, isStackHidden, mteStack(providers[6]), "ME_PATTERN_PROVIDER[UHV]");
        assertHidden(visibleKeys, isStackHidden, mteStack(providers[7]), "ME_PATTERN_PROVIDER[UEV]");
        assertVisible(visibleKeys, isStackHidden, mteStack(agMtes.getField("ECO_COMPUTER").get(null)), "ECO_COMPUTER");
        Object[] ecoMem = (Object[]) agMtes.getField("ECO_MEMORY").get(null);
        assertVisible(visibleKeys, isStackHidden, mteStack(ecoMem[4]), "ECO_MEMORY[T5]");

        LOGGER.info("GTQT_APPLYGRAY_COMPAT_CLIENT_PREFLIGHT_OK packCompatSplit=ok visibleHeiItems="
                + visibleKeys.size() + " quantumUnits=T1..T4_vis_T5..T9_hid ecoT5=vis");
    }

    private static void openEcoComputerHeiRecipe() throws Exception {
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        Class<?> runtimeIf = Class.forName("mezz.jei.api.IJeiRuntime");
        Class<?> guiIf = Class.forName("mezz.jei.api.IRecipesGui");
        Class<?> regIf = Class.forName("mezz.jei.api.IRecipeRegistry");
        Object recipesGui = runtimeIf.getMethod("getRecipesGui").invoke(jeiRuntime);
        Object recipeReg = runtimeIf.getMethod("getRecipeRegistry").invoke(jeiRuntime);
        Class<?> modeCls = Class.forName("mezz.jei.api.recipe.IFocus$Mode");
        Object outputMode = Enum.valueOf((Class<Enum>) modeCls, "OUTPUT");
        Object eco = Class.forName("applygray.common.ApplyGrayMetaTileEntities").getField("ECO_COMPUTER").get(null);
        Object focus = regIf.getMethod("createFocus", modeCls, Object.class).invoke(recipeReg, outputMode, mteStack(eco));
        guiIf.getMethod("show", Class.forName("mezz.jei.api.recipe.IFocus")).invoke(recipesGui, focus);
    }

    private static void assertVisible(Set<String> visibleKeys, Method isStackHidden, Object stack, String label) throws Exception {
        if ((Boolean) isStackHidden.invoke(null, stack)) {
            throw new IllegalStateException("Expected visible but hidden: " + label);
        }
        String key = stackKey(stack);
        if (!visibleKeys.contains(key)) {
            throw new IllegalStateException("Expected visible in live HEI but missing: " + label + " (" + key + ")");
        }
    }

    private static void assertHidden(Set<String> visibleKeys, Method isStackHidden, Object stack, String label) throws Exception {
        if (!(Boolean) isStackHidden.invoke(null, stack)) {
            throw new IllegalStateException("Expected hidden but kept visible: " + label);
        }
        String key = stackKey(stack);
        if (visibleKeys.contains(key)) {
            throw new IllegalStateException("Expected hidden in live HEI but still present: " + label + " (" + key + ")");
        }
    }

    private static Object mteStack(Object mte) throws Exception {
        return Class.forName("gregtech.api.metatileentity.MetaTileEntity").getMethod("getStackForm").invoke(mte);
    }

    private static Object itemStack(String mod, String name, int meta) throws Exception {
        Class<?> rlCls = Class.forName("net.minecraft.util.ResourceLocation");
        Object itemsReg = Class.forName("net.minecraftforge.fml.common.registry.ForgeRegistries").getField("ITEMS").get(null);
        Object rl = rlCls.getConstructor(String.class, String.class).newInstance(mod, name);
        Object item = Class.forName("net.minecraftforge.registries.IForgeRegistry").getMethod("getValue", rlCls).invoke(itemsReg, rl);
        if (item == null) throw new IllegalStateException("Missing item " + mod + ":" + name);
        return Class.forName("net.minecraft.item.ItemStack")
                .getConstructor(Class.forName("net.minecraft.item.Item"), int.class, int.class)
                .newInstance(item, 1, meta);
    }

    private static String stackKey(Object stack) throws Exception {
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object item = stackCls.getMethod("func_77973_b").invoke(stack);
        Object rn = Class.forName("net.minecraftforge.registries.IForgeRegistryEntry").getMethod("getRegistryName").invoke(item);
        int meta = (Integer) stackCls.getMethod("func_77960_j").invoke(stack);
        return rn + "@" + meta;
    }

    private static Object placeMetaTileEntity(Object world, Object pos, Object template, Object frontFacing, Object placer) throws Exception {
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object machineBlock = mteCls.getMethod("getBlock").invoke(template);
        Object machineState = Class.forName("net.minecraft.block.Block").getMethod("func_176223_P").invoke(machineBlock);
        setBlockState(world, pos, machineState);
        Object holder = ProbeCommon.getTileEntity(world, pos);
        if (holder == null) throw new IllegalStateException("Missing MetaTileEntityHolder at " + pos);
        Object placed = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls).invoke(holder, template);
        if (frontFacing != null) {
            mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, frontFacing);
        }
        if (placer != null) {
            mteCls.getMethod("onPlacement", Class.forName("net.minecraft.entity.EntityLivingBase")).invoke(placed, placer);
        }
        return placed;
    }

    private static void clearAirVolume(Object world, int x0, int y0, int z0, int x1, int y1, int z1) throws Exception {
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        Object airState = Class.forName("net.minecraft.block.Block").getMethod("func_176223_P").invoke(air);
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    setBlockState(world, ProbeCommon.newBlockPos(x, y, z), airState);
                }
            }
        }
    }

    private static void setBlockState(Object world, Object pos, Object state) throws Exception {
        Class.forName("net.minecraft.world.World").getMethod("func_180501_a",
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

    private static Object currentMuiBlockPos(Object screen) throws Exception {
        if (screen == null) return null;
        Class<?> mui = Class.forName("com.cleanroommc.modularui.api.IMuiScreen");
        if (!mui.isInstance(screen)) return null;
        Object ms = mui.getMethod("getScreen").invoke(screen);
        Object container = Class.forName("com.cleanroommc.modularui.screen.ModularScreen").getMethod("getContainer").invoke(ms);
        Object data = Class.forName("com.cleanroommc.modularui.screen.ModularContainer").getMethod("getGuiData").invoke(container);
        Class<?> posData = Class.forName("com.cleanroommc.modularui.factory.PosGuiData");
        if (!posData.isInstance(data)) return null;
        return posData.getMethod("getBlockPos").invoke(data);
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
        Class.forName("net.minecraft.client.Minecraft")
                .getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen"))
                .invoke(mc, (Object) null);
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
        if (world == null && Class.forName("net.minecraft.client.gui.GuiMainMenu").isInstance(screen) && ++menuTicks >= 5) {
            LOGGER.info("GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=" + menuTicks);
            clientDone = true;
            mcCls.getMethod("func_71400_g").invoke(mc);
        }
    }

    private void failClient(String reason) {
        clientFailed = true;
        LOGGER.error("GTQT_APPLYGRAY_COMPAT_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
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

    private static Object findPlayer(Object server) throws Exception {
        Object playerList = Class.forName("net.minecraft.server.MinecraftServer").getMethod("func_184103_al").invoke(server);
        List<?> players = (List<?>) Class.forName("net.minecraft.server.management.PlayerList")
                .getMethod("func_181057_v").invoke(playerList);
        return players.isEmpty() ? null : players.get(0);
    }

    private static Object facingByName(Object[] facings, String name) {
        for (Object f : facings) {
            if (((Enum<?>) f).name().equals(name)) return f;
        }
        throw new IllegalArgumentException("Unknown facing " + name);
    }
}
