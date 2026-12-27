package gtqtprobe;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

@Mod(modid = "gtqt_ai_playtest_probe", name = "GTQT AI Playtest and Audit", version = "1.0.0",
        acceptableRemoteVersions = "*")
public final class AiPlaytestAndAuditProbe {
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.ai_playtest.probe");
    private static final Logger LOG = LogManager.getLogger("gtqt_ai_playtest_probe");
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String USER = "Pack19Probe";
    private static final String OPEN = "GTQT_AI_PLAYTEST_OPEN_";
    private static final String MTE = "gregtech.api.metatileentity.MetaTileEntity";
    private static final String HOLDER = "gregtech.api.metatileentity.interfaces.IGregTechTileEntity";
    private static final String STACK = "net.minecraft.item.ItemStack";
    private static final String PLAYER = "net.minecraft.entity.player.EntityPlayer";
    private static final String POS = "net.minecraft.util.math.BlockPos";
    private static final String FACING = "net.minecraft.util.EnumFacing";
    private static final String MC = "net.minecraft.client.Minecraft";
    private static final String GUI = "net.minecraft.client.gui.GuiScreen";
    private static final String MENU = "net.minecraft.client.gui.GuiMainMenu";
    private static final String GUIDE = "meowmel.guideqt.GuideQT";
    private static final String GUIDE_SCREEN = "meowmel.guideqt.gui.GuideScreen";
    private static final String MODULAR = "com.cleanroommc.modularui.screen.ModularScreen";
    private static final String MAP = "gregtech.api.recipes.RecipeMap";
    private static final String FLUID_STACK = "net.minecraftforge.fluids.FluidStack";
    private static final String CORE = "meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities";
    private static final String DR = "com.drppp.drtech.common.metaTileEntities.DrTechMetaTileEntities";
    private static final String[][] MACHINES = {
            {CORE, "EXTERNAL_HEAT_EXCHANGE_MODULE"},
            {CORE, "THERMAL_STORAGE"},
            {CORE, "L2_REFRIGERANT_REGENERATOR"},
            {CORE, "CRYOGENIC_FREEZER"},
            {"com.drppp.drtech.common.metaTileEntities.FoodMetaTileEntities", "LARGE_ELECTRIC_BAKING_OVEN"},
            {DR, "INDUSTRIAL_FARM"},
            {DR, "CROP_MANAGER"},
            {"meowmel.pollution.common.metatileentity.PollutionMetaTileEntities", "Muti_Dan_De_Life_On"},
            {DR, "ANNIHILATION_GENERATOR"},
            {"gregtech.common.metatileentities.MetaTileEntities", "LOCKED_SAFE"}
    };
    private static final int[] GUI_ORDER = {0, 1, 2, 5, 4, 6, 7, 8, 9};
    private static final String[] SHOTS = {
            "01_j1_guideqt_index.png", "02_j1_guideqt_thermal.png", "03_j1_thermalsim_window.png",
            "04_j1_external_thermal_exchange_gui.png", "05_j1_thermal_storage_gui.png",
            "06_j1_l2_regenerator_gui.png", "07_j2_industrial_farm_gui.png",
            "08_j2_electric_baking_oven_gui.png", "09_j2_crop_manager_gui.png",
            "10_j3_life_garden_gui.png", "11_j3_annihilation_generator_gui.png", "12_j3_locked_safe_gui.png"
    };
    private static final String[] PAGES = {"gtqt", "gtqt/thermal", "gtqt/pressure", "gtqt/exchange",
            "gtqt/refrigeration", "gtqt/regulator", "gtqt/simulator", "gtqt/troubleshooting"};

    private boolean loaded, failed, serverReady, rigBuilt;
    private final Object[] machines = new Object[MACHINES.length];
    private int nextGui;
    private volatile boolean requested;
    private boolean connecting, joined, opened, done;
    private int menuTicks, joinTicks, stage, stageTicks, guiTicks, closedTicks;
    private Object closingNetwork;
    private JsonArray guidePages;

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name);
    }

    private static Object field(String owner, String name) throws Exception {
        return type(owner).getField(name).get(null);
    }

    private static Object call(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }

    private static Object template(int index) throws Exception {
        Object value = field(MACHINES[index][0], MACHINES[index][1]);
        if (index == 6) value = ((Object[]) value)[0];
        if (value == null) throw new IllegalStateException("Unregistered " + MACHINES[index][1]);
        return value;
    }

    private static String id(Object mte) throws Exception {
        return type(MTE).getField("metaTileEntityId").get(mte).toString();
    }

    private static File screenshots() {
        return new File(System.getProperty("gtqt.ai_playtest.screenshots", "screenshots")).getAbsoluteFile();
    }

    private static Path output(String name) throws IOException {
        String override = System.getProperty("gtqt.playtest.out");
        File dir = override == null ? screenshots().getParentFile() : new File(override);
        return Files.createDirectories(dir.toPath()).resolve(name);
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        if (ENABLED) MinecraftForge.EVENT_BUS.register(this);
    }

    @Mod.EventHandler
    public void loaded(FMLLoadCompleteEvent event) {
        loaded = ENABLED;
    }

    @Mod.EventHandler
    public void serverStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            for (int i = 0; i < MACHINES.length; i++) {
                if (!((Boolean) call(template(i), "usesMui2"))) {
                    throw new IllegalStateException("Not MUI2: " + MACHINES[i][1]);
                }
            }
            Snapshot snapshot = new Snapshot();
            snapshot.write(output("tier2_registry_snapshot.json"));
            serverReady = true;
            LOG.info("GTQT_AI_PLAYTEST_PREFLIGHT_OK maps=" + snapshot.maps.size() + " recipes=" + snapshot.total
                    + " items=" + snapshot.items.size() + " fluids=" + snapshot.fluids.size() + " snapshot=ok");
        } catch (Throwable t) {
            failed = true;
            LOG.error("GTQT_AI_PLAYTEST_PREFLIGHT_FAILED", t);
        }
    }

    private static final class Snapshot {
        private final Class<?> recipe = type("gregtech.api.recipes.Recipe");
        private final Class<?> input = type("gregtech.api.recipes.ingredients.GTRecipeInput");
        private final Method empty = type(STACK).getMethod("func_190926_b");
        private final Method item = type(STACK).getMethod("func_77973_b");
        private final Method meta = type(STACK).getMethod("func_77960_j");
        private final Method registryName = type("net.minecraftforge.registries.IForgeRegistryEntry")
                .getMethod("getRegistryName");
        private final Method getFluid = type(FLUID_STACK).getMethod("getFluid");
        private final Method fluidName = type("net.minecraftforge.fluids.Fluid").getMethod("getName");
        private final Method stacks = input.getMethod("getInputStacks");
        private final Method fluid = input.getMethod("getInputFluidStack");
        private final Method inputs = recipe.getMethod("getInputs");
        private final Method outputs = recipe.getMethod("getAllItemOutputs");
        private final Method fluidInputs = recipe.getMethod("getFluidInputs");
        private final Method fluidOutputs = recipe.getMethod("getAllFluidOutputs");
        private final Method eut = recipe.getMethod("getEUt");
        private final Method duration = recipe.getMethod("getDuration");
        private final Method tier = type("gregtech.api.util.GTUtility").getMethod("getTierByVoltage", long.class);
        private final String[] tiers = (String[]) field("gregtech.api.GTValues", "VN");
        private final Set<String> items = new TreeSet<>();
        private final Set<String> fluids = new TreeSet<>();
        private final JsonArray maps = new JsonArray();
        private int total;

        Snapshot() throws Exception {
            Object registry = field("net.minecraftforge.fml.common.registry.ForgeRegistries", "ITEMS");
            Method keys = type("net.minecraftforge.registries.IForgeRegistry").getMethod("getKeys");
            for (Object key : (Set<?>) keys.invoke(registry)) items.add(key.toString());
            Object byName = type("net.minecraftforge.fluids.FluidRegistry").getMethod("getRegisteredFluids").invoke(null);
            for (Object key : ((java.util.Map<?, ?>) byName).keySet()) fluids.add(key.toString());
            if (items.isEmpty() || fluids.isEmpty()) throw new IllegalStateException("Empty Forge registry");
        }

        private String itemId(Object stack) throws Exception {
            if (stack == null || (Boolean) empty.invoke(stack)) return null;
            Object key = registryName.invoke(item.invoke(stack));
            return key == null ? null : key + "@" + meta.invoke(stack);
        }

        private String fluidId(Object stack) throws Exception {
            if (stack == null) return null;
            Object value = getFluid.invoke(stack);
            return value == null ? null : (String) fluidName.invoke(value);
        }

        private JsonObject machines() throws Exception {
            Object manager = field("gregtech.api.GregTechAPI", "mteManager");
            JsonArray entries = new JsonArray();
            for (Object registry : (Collection<?>) call(manager, "getRegistries")) {
                for (Object mte : (Iterable<?>) registry) {
                    JsonObject entry = new JsonObject();
                    entry.addProperty("id", id(mte));
                    entry.addProperty("item", itemId(call(mte, "getStackForm")));
                    entries.add(entry);
                }
            }
            if (entries.size() == 0) throw new IllegalStateException("Empty MTE registry");
            JsonObject result = new JsonObject();
            result.addProperty("count", entries.size());
            result.add("entries", entries);
            return result;
        }

        private final class Edge {
            final JsonObject json = new JsonObject();
            final JsonArray inItems = new JsonArray();
            final JsonArray choices = new JsonArray();
            boolean alternatives;
            int unresolved;

            void ingredient(Object[] matches) throws Exception {
                Set<String> ids = new LinkedHashSet<>();
                if (matches != null) {
                    for (Object stack : matches) {
                        String key = itemId(stack);
                        if (key != null) ids.add(key);
                    }
                }
                if (ids.isEmpty()) {
                    unresolved++;
                    return;
                }
                inItems.add(ids.iterator().next());
                alternatives |= ids.size() > 1;
                choices.add(GSON.toJsonTree(ids));
            }

            JsonObject finish() {
                json.add("inItems", inItems);
                if (alternatives) json.add("itemAlternatives", choices);
                if (unresolved > 0) json.addProperty("unresolvedInputs", unresolved);
                return json;
            }
        }

        private JsonObject edge(Object r, String name, long voltage) throws Exception {
            Edge edge = new Edge();
            edge.json.addProperty("map", name);
            edge.json.addProperty("eut", voltage);
            edge.json.addProperty("duration", (Number) duration.invoke(r));
            for (Object slot : (List<?>) inputs.invoke(r)) edge.ingredient((Object[]) stacks.invoke(slot));
            JsonArray inFluids = new JsonArray(), outItems = new JsonArray(), outFluids = new JsonArray();
            for (Object slot : (List<?>) fluidInputs.invoke(r)) {
                String key = fluidId(fluid.invoke(slot));
                if (key == null) edge.unresolved++;
                else inFluids.add(key);
            }
            for (Object stack : (List<?>) outputs.invoke(r)) {
                String key = itemId(stack);
                if (key != null) outItems.add(key);
            }
            for (Object stack : (List<?>) fluidOutputs.invoke(r)) {
                String key = fluidId(stack);
                if (key != null) outFluids.add(key);
            }
            edge.json.add("inFluids", inFluids);
            edge.json.add("outItems", outItems);
            edge.json.add("outFluids", outFluids);
            return edge.finish();
        }

        private void recipeMaps(JsonWriter writer) throws Exception {
            writer.name("recipeEdges").beginArray();
            for (Object map : (List<?>) type(MAP).getMethod("getRecipeMaps").invoke(null)) {
                String name = (String) type(MAP).getField("unlocalizedName").get(map);
                JsonObject info = new JsonObject();
                info.addProperty("unlocalizedName", name);
                info.addProperty("maxInputs", (Number) call(map, "getMaxInputs"));
                info.addProperty("maxOutputs", (Number) call(map, "getMaxOutputs"));
                info.addProperty("maxFluidInputs", (Number) call(map, "getMaxFluidInputs"));
                info.addProperty("maxFluidOutputs", (Number) call(map, "getMaxFluidOutputs"));
                Collection<?> recipes = (Collection<?>) call(map, "getRecipeList");
                info.addProperty("recipeCount", recipes.size());
                int[] counts = new int[tiers.length];
                JsonArray samples = new JsonArray();
                for (Object r : recipes) {
                    long voltage = (Long) eut.invoke(r);
                    long magnitude = voltage == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(voltage);
                    int band = ((Number) tier.invoke(null, magnitude)).intValue();
                    counts[band]++;
                    JsonObject record = edge(r, name, voltage);
                    GSON.toJson(record, writer);
                    if (samples.size() < 2) samples.add(record);
                    total++;
                }
                JsonObject distribution = new JsonObject();
                for (int i = 0; i < tiers.length; i++) distribution.addProperty(tiers[i], counts[i]);
                info.add("voltageTierCounts", distribution);
                info.add("samples", samples);
                maps.add(info);
            }
            if (total == 0) throw new IllegalStateException("No GT recipe edges");
            writer.endArray().name("recipeMaps");
            GSON.toJson(maps, writer);
        }

        private void crafting(JsonWriter writer) throws Exception {
            Object registry = field("net.minecraftforge.fml.common.registry.ForgeRegistries", "RECIPES");
            Class<?> crafting = type("net.minecraft.item.crafting.IRecipe");
            Class<?> ingredient = type("net.minecraft.item.crafting.Ingredient");
            Method output = crafting.getMethod("func_77571_b");
            Method ingredients = crafting.getMethod("func_192400_c");
            Method matches = ingredient.getMethod("func_193365_a");
            Object blank = ingredient.getField("field_193370_a").get(null);
            int count = 0, dynamic = 0, errors = 0;
            JsonArray failures = new JsonArray();
            writer.name("craftingRecipes").beginObject().name("recipes").beginArray();
            for (Object r : (Iterable<?>) registry) {
                count++;
                try {
                    String key = itemId(output.invoke(r));
                    if (key == null) {
                        dynamic++;
                        continue;
                    }
                    Edge edge = new Edge();
                    edge.json.addProperty("outItem", key);
                    for (Object slot : (List<?>) ingredients.invoke(r)) {
                        if (slot != blank) edge.ingredient((Object[]) matches.invoke(slot));
                    }
                    GSON.toJson(edge.finish(), writer);
                } catch (InvocationTargetException ex) {
                    if (!(ex.getCause() instanceof RuntimeException)) throw ex;
                    errors++;
                    if (failures.size() < 12) failures.add(registryName.invoke(r) + ": " + ex.getCause());
                }
            }
            if (count == 0 || count == errors + dynamic) throw new IllegalStateException("No static crafting outputs");
            writer.endArray().name("count").value(count).name("dynamicOutputs").value(dynamic)
                    .name("errors").value(errors).name("errorSamples");
            GSON.toJson(failures, writer);
            writer.endObject();
        }

        void write(Path path) throws Exception {
            Path tmp = Files.createTempFile(path.getParent(), "snapshot-", ".tmp");
            try {
                try (JsonWriter writer = new JsonWriter(Files.newBufferedWriter(tmp, StandardCharsets.UTF_8))) {
                    writer.beginObject().name("registeredItems");
                    GSON.toJson(GSON.toJsonTree(items), writer);
                    writer.name("registeredFluids");
                    GSON.toJson(GSON.toJsonTree(fluids), writer);
                    writer.name("registeredMtes");
                    GSON.toJson(machines(), writer);
                    recipeMaps(writer);
                    crafting(writer);
                    writer.endObject();
                }
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
        }
    }

    @SubscribeEvent
    public void requestGui(ServerChatEvent event) {
        if (!ENABLED || !serverReady || failed || !USER.equals(event.getUsername())
                || !event.getMessage().startsWith(OPEN)) return;
        event.setCanceled(true);
        if (nextGui < GUI_ORDER.length && event.getMessage().equals(OPEN + nextGui)) requested = true;
    }

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || !serverReady || failed || event.phase != TickEvent.Phase.END || (rigBuilt && !requested)) return;
        try {
            Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
            Object players = call(server, "func_184103_al");
            for (Object player : (List<?>) call(players, "func_181057_v")) {
                if (!USER.equals(call(player, "func_70005_c_"))) continue;
                Class<?> entity = player.getClass();
                if (entity.getField("field_70173_aa").getInt(player) < 25) return;
                if (!rigBuilt) {
                    buildRow(entity.getField("field_70170_p").get(player), player);
                    rigBuilt = true;
                    LOG.info("GTQT_AI_PLAYTEST_SERVER_RIG_OK machines=" + machines.length);
                    return;
                }
                if (entity.getField("field_71069_bz").get(player) != entity.getField("field_71070_bA").get(player)) return;
                Object machine = machines[GUI_ORDER[nextGui]];
                if ("LOCKED_SAFE".equals(MACHINES[GUI_ORDER[nextGui]][1])) {
                    Method generate = machine.getClass().getDeclaredMethod("generateUnlockComponents");
                    generate.setAccessible(true);
                    generate.invoke(machine);
                }
                type("gregtech.api.mui.factory.MetaTileEntityGuiFactory")
                        .getMethod("open", type(PLAYER), type(MTE)).invoke(null, player, machine);
                LOG.info("GTQT_AI_PLAYTEST_GUI_OPEN index=" + nextGui + " mte=" + id(machine));
                nextGui++;
                requested = false;
                return;
            }
        } catch (Throwable t) {
            failed = true;
            LOG.error("GTQT_AI_PLAYTEST_SERVER_RIG_FAILED", t);
        }
    }

    private static Object pos(int x, int y, int z) throws Exception {
        return type(POS).getConstructor(int.class, int.class, int.class).newInstance(x, y, z);
    }

    private static Object tile(Object world, Object position) throws Exception {
        return type("net.minecraft.world.World").getMethod("func_175625_s", type(POS)).invoke(world, position);
    }

    private void buildRow(Object world, Object player) throws Exception {
        Class<?> entity = player.getClass();
        int x = (int) Math.floor(entity.getField("field_70165_t").getDouble(player)) - 5;
        int y = Math.max(4, (int) Math.floor(entity.getField("field_70163_u").getDouble(player)));
        int z = (int) Math.floor(entity.getField("field_70161_v").getDouble(player)) - 3;
        world.getClass().getMethod("func_72877_b", long.class).invoke(world, 6000L);
        Method set = world.getClass().getMethod("func_180501_a", type(POS),
                type("net.minecraft.block.state.IBlockState"), int.class);
        Object air = call(field("net.minecraft.init.Blocks", "field_150350_a"), "func_176223_P");
        for (int dx = -1; dx <= machines.length; dx++) {
            for (int dy = 0; dy < 3; dy++) {
                for (int dz = -1; dz <= 1; dz++) set.invoke(world, pos(x + dx, y + dy, z + dz), air, 3);
            }
        }
        Object front = null;
        for (Object face : type(FACING).getEnumConstants()) {
            if ("NORTH".equals(((Enum<?>) face).name())) front = face;
        }
        if (front == null) throw new IllegalStateException("No north facing");
        Class<?> mte = type(MTE);
        for (int i = 0; i < machines.length; i++) {
            Object prototype = template(i);
            Object position = pos(x + i, y, z);
            Object block = mte.getMethod("getBlock").invoke(prototype);
            set.invoke(world, position, call(block, "func_176223_P"), 3);
            Object holder = tile(world, position);
            if (!type(HOLDER).isInstance(holder)) throw new IllegalStateException("Missing holder at " + position);
            Object placed = type(HOLDER).getMethod("setMetaTileEntity", mte).invoke(holder, prototype);
            mte.getMethod("setFrontFacing", type(FACING)).invoke(placed, front);
            mte.getMethod("onPlacement", type("net.minecraft.entity.EntityLivingBase")).invoke(placed, player);
            if (!(Boolean) call(placed, "isMuffled")) call(placed, "toggleMuffled");
            if (!id(placed).equals(id(prototype))) throw new IllegalStateException("Wrong MTE at " + position);
            machines[i] = placed;
        }
    }

    @SubscribeEvent
    public void clientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || !loaded || failed || done || event.phase != TickEvent.Phase.END) return;
        try {
            Class<?> minecraft = type(MC);
            Object mc = minecraft.getMethod("func_71410_x").invoke(null);
            Object screen = minecraft.getField("field_71462_r").get(mc);
            Object world = minecraft.getField("field_71441_e").get(mc);
            Object player = minecraft.getField("field_71439_g").get(mc);
            if (!connecting) {
                if (type(MENU).isInstance(screen) && ++menuTicks >= 40) connect(mc);
                return;
            }
            if (stage == SHOTS.length) {
                disconnect(mc, world, screen);
                return;
            }
            if (world == null || player == null) {
                if (joined || type("net.minecraft.client.gui.GuiDisconnected").isInstance(screen)) {
                    throw new IllegalStateException("Disconnected before stage " + stage);
                }
                return;
            }
            if (!joined) {
                if (screen != null) show(mc, null);
                if (++joinTicks < 45) return;
                String user = (String) call(player, "func_70005_c_");
                if (!USER.equals(user)) throw new IllegalStateException("Unexpected player " + user);
                joined = true;
                LOG.info("GTQT_PACK_CLIENT_OK phase=ai_playtest user=" + user);
                return;
            }
            if (++stageTicks > 500) throw new IllegalStateException("Timeout: " + SHOTS[stage] + " screen=" + screen);
            if (!opened) {
                if (screen != null) {
                    show(mc, null);
                    return;
                }
                if (stageTicks < 12) return;
                openStage(player);
                opened = true;
                return;
            }
            if (!matchesStage(screen, world)) {
                guiTicks = 0;
                return;
            }
            if (++guiTicks < 20) return;
            capture(mc, SHOTS[stage]);
            if (stage == 0) guidePages = readGuides(screen);
            show(mc, null);
            opened = false;
            stageTicks = 0;
            guiTicks = 0;
            if (++stage == SHOTS.length) {
                transcript(player);
                closingNetwork = call(call(mc, "func_147114_u"), "func_147298_b");
                call(world, "func_72882_A");
                menuTicks = 0;
            }
        } catch (Throwable t) {
            failed = true;
            LOG.error("GTQT_AI_PLAYTEST_CLIENT_FAILED stage=" + stage, t);
        }
    }

    private void connect(Object mc) throws Exception {
        connecting = true;
        Class<?> serverData = type("net.minecraft.client.multiplayer.ServerData");
        int port = Integer.getInteger("gtqt.probe.port", 25565);
        Object data = serverData.getConstructor(String.class, String.class, boolean.class)
                .newInstance("probe", "127.0.0.1:" + port, false);
        type("net.minecraft.client.multiplayer.GuiConnecting").getConstructor(type(GUI), type(MC), serverData)
                .newInstance(null, mc, data);
    }

    private static void show(Object mc, Object screen) throws Exception {
        type(MC).getMethod("func_147108_a", type(GUI)).invoke(mc, screen);
    }

    private void openStage(Object player) throws Exception {
        if (stage < 2) {
            type(GUIDE).getMethod("open", String.class).invoke(null, PAGES[stage]);
        } else if (stage == 2) {
            Class<?> request = type("meowmel.gtqtcore.api.thermal.ThermalSimRequest");
            Object window = request.getMethod("parse", String[].class)
                    .invoke(null, (Object) new String[] {"window", "gtqtcore:hssg_gear"});
            type("meowmel.gtqtcore.client.command.CommandThermalSim")
                    .getMethod("requestOpen", request).invoke(null, window);
        } else {
            player.getClass().getMethod("func_71165_d", String.class).invoke(player, OPEN + (stage - 3));
        }
    }

    private static Object guideField(Object screen, String name) throws Exception {
        Field f = type(GUIDE_SCREEN).getDeclaredField(name);
        f.setAccessible(true);
        return f.get(screen);
    }

    private boolean matchesStage(Object screen, Object world) throws Exception {
        if (screen == null) return false;
        if (stage < 2) {
            if (!type(GUIDE_SCREEN).isInstance(screen)) return false;
            Object page = guideField(screen, "page");
            return page != null && PAGES[stage].equals(call(page, "id"));
        }
        if (stage == 2) {
            Object current = type(MODULAR).getMethod("getCurrent").invoke(null);
            if (current == null) return false;
            Object manager = call(current, "getPanelManager");
            Object panel = manager.getClass().getMethod("getOpenPanel", String.class).invoke(manager, "thermal_sim");
            return panel != null && "window".equals(call(panel, "getExperimentId"))
                    && "gtqtcore:hssg_gear".equals(call(panel, "getPresetId"));
        }
        Class<?> mui = type("com.cleanroommc.modularui.api.IMuiScreen");
        if (!mui.isInstance(screen)) return false;
        Object modular = mui.getMethod("getScreen").invoke(screen);
        Object container = type(MODULAR).getMethod("getContainer").invoke(modular);
        if (container == null) return false;
        Object data = type("com.cleanroommc.modularui.screen.ModularContainer").getMethod("getGuiData").invoke(container);
        Class<?> posData = type("com.cleanroommc.modularui.factory.PosGuiData");
        if (!posData.isInstance(data)) return false;
        Object position = posData.getMethod("getBlockPos").invoke(data);
        Object holder = tile(world, position);
        if (!type(HOLDER).isInstance(holder)) return false;
        Object actual = type(HOLDER).getMethod("getMetaTileEntity").invoke(holder);
        String expected = id(template(GUI_ORDER[stage - 3]));
        if (actual == null) return false;
        if (!expected.equals(id(actual))) throw new IllegalStateException("Expected " + expected + " at " + position);
        return true;
    }

    private static void capture(Object mc, String name) throws Exception {
        int width = type(MC).getField("field_71443_c").getInt(mc);
        int height = type(MC).getField("field_71440_d").getInt(mc);
        if (width != 1280 || height != 720) throw new IllegalStateException("Unexpected FBO " + width + "x" + height);
        Object fbo = call(mc, "func_147110_a");
        BufferedImage image = (BufferedImage) type("net.minecraft.util.ScreenShotHelper")
                .getMethod("func_186719_a", int.class, int.class, type("net.minecraft.client.shader.Framebuffer"))
                .invoke(null, width, height, fbo);
        Set<Integer> colors = new HashSet<>();
        for (int y = 0; y < height; y += 11) {
            for (int x = 0; x < width; x += 20) colors.add(image.getRGB(x, y) & 0xffffff);
        }
        File file = new File(screenshots(), name);
        if (colors.size() < 16 || !ImageIO.write(image, "png", file) || file.length() < 1024L) {
            throw new IOException("Invalid framebuffer: " + file);
        }
        LOG.info("GTQT_AI_PLAYTEST_SCREENSHOT_OK file=" + name + " width=" + width + " height=" + height);
    }

    private void disconnect(Object mc, Object world, Object screen) throws Exception {
        if (closingNetwork != null) {
            if ((Boolean) call(closingNetwork, "func_150724_d") || ++closedTicks < 20) return;
            LOG.info("GTQT_PACK_CLIENT_CHANNEL_CLOSED ticks=" + closedTicks);
            closingNetwork = null;
            if (world != null) {
                type(MC).getMethod("func_71403_a", type("net.minecraft.client.multiplayer.WorldClient"))
                        .invoke(mc, (Object) null);
            }
            show(mc, type(MENU).getConstructor().newInstance());
        } else if (world == null && type(MENU).isInstance(screen) && ++menuTicks >= 5) {
            done = true;
            LOG.info("GTQT_PACK_CLIENT_EXIT_OK unloadedWorld=true menuTicks=" + menuTicks);
            call(mc, "func_71400_g");
        }
    }


    private static JsonArray readGuides(Object screen) throws Exception {
        Object book = type(GUIDE).getMethod("book").invoke(null);
        Method lookup = type("meowmel.guideqt.content.GuideBook").getMethod("page", String.class);
        Object context = guideField(screen, "context");
        int width = (Integer) guideField(screen, "layoutWidth");
        if (context == null || width <= 0) throw new IllegalStateException("Guide layout not ready");
        Class<?> rc = type("meowmel.guideqt.render.RenderContext");
        Class<?> blockType = type("meowmel.guideqt.doc.DocBlock");
        Method layout = blockType.getMethod("layout", rc, int.class);
        Method draw = blockType.getMethod("draw", rc, int.class, int.class, int.class, int.class);
        JsonArray pages = new JsonArray();
        for (String key : PAGES) {
            Object page = lookup.invoke(book, key);
            if (page == null || !key.equals(call(page, "id"))) throw new IllegalStateException("Missing guide " + key);
            StringBuilder body = new StringBuilder();
            int[] lastY = {Integer.MIN_VALUE};
            Object recorder = Proxy.newProxyInstance(rc.getClassLoader(), new Class<?>[] {rc}, (proxy, method, args) -> {
                String name = method.getName();
                if ("drawText".equals(name) || "drawLatex".equals(name)) {
                    int y = (Integer) args[2];
                    if (body.length() > 0 && lastY[0] != y) body.append('\n');
                    body.append((String) args[0]);
                    lastY[0] = y;
                }
                if (method.getReturnType() == void.class) return null;
                if ("drawImage".equals(name)) return true;
                return method.invoke(context, args);
            });
            int top = 0;
            for (Object block : (List<?>) call(page, "blocks")) {
                int height = (Integer) layout.invoke(block, recorder, width);
                draw.invoke(block, recorder, 0, top, -1000, -1000);
                top += height;
            }
            if (body.length() == 0) throw new IllegalStateException("No guide text for " + key);
            JsonObject entry = new JsonObject();
            entry.addProperty("id", key);
            entry.addProperty("title", (String) call(page, "title"));
            entry.addProperty("body", body.toString());
            pages.add(entry);
        }
        return pages;
    }

    private static JsonArray visibleStacks(Object ingredients, String method, String kind) throws Exception {
        Object ingredientType = field("mezz.jei.api.ingredients.VanillaTypes", kind);
        Method get = ingredients.getClass().getMethod(method, type("mezz.jei.api.recipe.IIngredientType"));
        JsonArray slots = new JsonArray();
        for (Object options : (List<?>) get.invoke(ingredients, ingredientType)) {
            JsonArray choices = new JsonArray();
            for (Object stack : (List<?>) options) {
                if (stack == null) continue;
                JsonObject value = new JsonObject();
                if ("ITEM".equals(kind)) {
                    if ((Boolean) call(stack, "func_190926_b")) continue;
                    value.addProperty("name", (String) call(stack, "func_82833_r"));
                    value.addProperty("count", (Number) call(stack, "func_190916_E"));
                } else {
                    value.addProperty("name", (String) call(stack, "getLocalizedName"));
                    value.addProperty("mB", type(FLUID_STACK).getField("amount").getInt(stack));
                }
                choices.add(value);
                if (choices.size() == 3) break;
            }
            slots.add(choices);
        }
        return slots;
    }

    private static JsonObject sample(Object wrapper) throws Exception {
        Object ingredients = type("mezz.jei.ingredients.Ingredients").getConstructor().newInstance();
        type("mezz.jei.api.recipe.IRecipeWrapper").getMethod("getIngredients",
                type("mezz.jei.api.ingredients.IIngredients")).invoke(wrapper, ingredients);
        JsonObject result = new JsonObject();
        result.add("inItems", visibleStacks(ingredients, "getInputs", "ITEM"));
        result.add("inFluids", visibleStacks(ingredients, "getInputs", "FLUID"));
        result.add("outItems", visibleStacks(ingredients, "getOutputs", "ITEM"));
        result.add("outFluids", visibleStacks(ingredients, "getOutputs", "FLUID"));
        return result;
    }

    private static JsonObject hei() throws Exception {
        Object runtime = field("gregtech.integration.jei.JustEnoughItemsModule", "jeiRuntime");
        Object registry = type("mezz.jei.api.IJeiRuntime").getMethod("getRecipeRegistry").invoke(runtime);
        Class<?> api = type("mezz.jei.api.IRecipeRegistry");
        Class<?> category = type("mezz.jei.api.recipe.IRecipeCategory");
        List<?> categories = (List<?>) api.getMethod("getRecipeCategories").invoke(registry);
        Method uid = category.getMethod("getUid");
        Method wrappers = api.getMethod("getRecipeWrappers", category);
        JsonObject result = new JsonObject();
        result.addProperty("categoryCount", categories.size());
        List<?> maps = (List<?>) type(MAP).getMethod("getRecipeMaps").invoke(null);
        for (String name : new String[] {"neutron_activator", "planetary_gas_siphon", "mixer",
                "magic_assembler", "cuisine_assembler"}) {
            JsonObject summary = new JsonObject();
            summary.addProperty("present", false);
            result.add(name, summary);
            for (Object map : maps) {
                if (!name.equals(type(MAP).getField("unlocalizedName").get(map))) continue;
                String key = (String) call(call(map, "getPrimaryRecipeCategory"), "getUniqueID");
                summary.addProperty("uid", key);
                for (Object entry : categories) {
                    if (!key.equals(uid.invoke(entry))) continue;
                    List<?> recipes = (List<?>) wrappers.invoke(registry, entry);
                    summary.addProperty("present", true);
                    summary.addProperty("title", (String) category.getMethod("getTitle").invoke(entry));
                    summary.addProperty("recipeCount", recipes.size());
                    JsonArray samples = new JsonArray();
                    for (int i = 0; i < Math.min(recipes.size(), 2); i++) samples.add(sample(recipes.get(i)));
                    summary.add("samples", samples);
                    break;
                }
                break;
            }
        }
        return result;
    }

    private void transcript(Object player) throws Exception {
        Method tooltip = type(STACK).getMethod("func_82840_a", type(PLAYER), type("net.minecraft.client.util.ITooltipFlag"));
        Object normal = field("net.minecraft.client.util.ITooltipFlag$TooltipFlags", "NORMAL");
        JsonObject transcript = new JsonObject();
        JsonArray entries = new JsonArray();
        for (int i = 0; i < MACHINES.length; i++) {
            Object machine = template(i);
            Object stack = call(machine, "getStackForm");
            JsonObject entry = new JsonObject();
            entry.addProperty("id", id(machine));
            entry.addProperty("displayName", (String) call(stack, "func_82833_r"));
            entry.add("tooltip", GSON.toJsonTree(tooltip.invoke(stack, player, normal)));
            entries.add(entry);
        }
        transcript.add("machines", entries);
        transcript.add("guidePages", guidePages);
        transcript.add("hei", hei());
        Files.write(output("tier1_player_transcript.json"), GSON.toJson(transcript).getBytes(StandardCharsets.UTF_8));
        LOG.info("GTQT_AI_PLAYTEST_TRANSCRIPT_OK machines=" + entries.size() + " guidePages=" + guidePages.size());
    }
}
