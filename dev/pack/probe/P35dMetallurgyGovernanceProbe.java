package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.imageio.ImageIO;

import gregtech.api.capability.IEnergyContainer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLLoadCompleteEvent;
import net.minecraftforge.fml.common.event.FMLServerStartedEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = "gtqt_p35d_metallurgy_probe", name = "GTQT P3.5-D Metallurgy Governance Probe",
        version = "1.0.0", acceptableRemoteVersions = "*")
public final class P35dMetallurgyGovernanceProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_p35d_metallurgy_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.p35d.probe");
    private static final int VA_EV = 1920;
    private static final int VA_IV = 7680;

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private boolean heiOpened;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    private boolean serverRigBuilt;
    private boolean serverRigFailed;
    private boolean serverSummaryPrinted;
    private int serverTicks;
    private int serverGuiStage;
    private int serverGuiWaitTicks;

    private Object absController;
    private Object absModule849;
    private Object absItemIn;
    private Object absFluidIn;
    private Object absFluidOut;
    private Object absRecipe;
    private int absInitialTemp;
    private int absStage;
    private int absWindowTicks;
    private int absStartProgress;
    private long absHeatBefore;
    private double absPressureAtPause;
    private int absBareDelta;
    private int absBoundDelta;
    private boolean absVerified;

    private Object vfController;
    private Object vfModule842;
    private Object vfItemIn;
    private Object vfItemOut;
    private Object vfFluidIn;
    private int vfStage;
    private long vfMaxHssgCredit;
    private long vfMaxTsCredit;
    private boolean vfSawTsActive;
    private boolean vfVerified;

    private Object castController;
    private Object castModule850;
    private Object castItemIn;
    private Object castItemOut;
    private Object castFluidIn0;
    private Object castFluidIn1;
    private Object castFluidOut0;
    private Object castFluidOut1;
    private Object castMeHatch;
    private Object castMeBus;
    private int castRx;
    private int castBaseY;
    private int castRz;
    private Object castCryoCasing;
    private Object castWorld;
    private Object clientCastPos;
    private int meWaitTicks;
    private boolean hoverMeBusArmed;
    private boolean hoverMeBusCaptured;
    private String hoverMeBusError;
    private File hoverShotDir;
    private int castStage;
    private int castStageTicks;
    private boolean castSawParallel4;
    private boolean castSawPrecision1;
    private boolean castSawReworkWait;
    private int castReworkStartTick;
    private int castReworkHotL2;
    private boolean l3GateVerified;
    private boolean castingVerified;

    private Object arcFurnace;
    private boolean remeltVerified;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        if (FMLCommonHandler.instance().getSide().isClient()) {
            registerClientDrawHook();
        }
        LOGGER.info("GTQT_P35D_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
    }

    @SideOnly(Side.CLIENT)
    private void registerClientDrawHook() {
        MinecraftForge.EVENT_BUS.register(new ClientDrawHook(this));
    }

    @Mod.EventHandler
    public void onLoadComplete(FMLLoadCompleteEvent event) {
        loadComplete = true;
    }

    @Mod.EventHandler
    public void onServerStarted(FMLServerStartedEvent event) {
        if (!ENABLED) return;
        try {
            verifyPreflight();
            LOGGER.info("GTQT_P35D_PREFLIGHT_OK alloys=21 gtScrap=15 gtqtScrap=6 castingRecipes=42 l3Recipes=6 l3Pressure=3 heiProps=true remeltRecipes=21 vacuumFallbacks=42 bootstrapSafe=true");
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P35D_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyPreflight() throws Exception {
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");
        Object mod849 = coreMtes.getField("ABS_ATMOSPHERE_PREHEAT_MODULE").get(null);
        Object mod850 = coreMtes.getField("CASTING_PRESSURE_MODULE").get(null);
        Object freezer1504 = coreMtes.getField("CRYOGENIC_FREEZER").get(null);
        Object mod842 = coreMtes.getField("EXTERNAL_COLD_EXCHANGE_MODULE").get(null);
        if (mod849 == null || mod850 == null || freezer1504 == null || mod842 == null) {
            throw new IllegalStateException("Missing P3.5 MTE registration");
        }

        Class<?> chargeCls = Class.forName("meowmel.gtqtcore.api.recipes.CastingCharge");
        Object[] charges = (Object[]) chargeCls.getMethod("values").invoke(null);
        if (charges.length != 21) {
            throw new IllegalStateException("Expected 21 CastingCharge alloys (Batch 1 + 2 + 3), got " + charges.length);
        }
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method getMaxStackSize = stackCls.getMethod("func_77976_d");
        Method getItem = stackCls.getMethod("func_77973_b");
        Method getRegName = Class.forName("net.minecraftforge.registries.IForgeRegistryEntry").getMethod("getRegistryName");
        Class<?> oreDictCls = Class.forName("net.minecraftforge.oredict.OreDictionary");
        Method getOreIds = oreDictCls.getMethod("getOreIDs", stackCls);
        Method getOreName = oreDictCls.getMethod("getOreName", int.class);
        Method scrapMethod = chargeCls.getMethod("scrap", int.class);
        Class<?> mapsCls = Class.forName("gregtech.api.recipes.RecipeMaps");
        Class<?> recipeCls = Class.forName("gregtech.api.recipes.Recipe");
        Method getInputsForLeak = recipeCls.getMethod("getInputs");
        Method acceptsLeak = Class.forName("gregtech.api.recipes.ingredients.GTRecipeInput")
                .getMethod("acceptsStack", stackCls);
        Collection<?> maceratorList = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(mapsCls.getField("MACERATOR_RECIPES").get(null));
        Collection<?> extractorList = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(mapsCls.getField("EXTRACTOR_RECIPES").get(null));
        Class<?> metaPrefixItemCls = Class.forName("gregtech.api.items.materialitem.MetaPrefixItem");
        int gtScrapCount = 0;
        int gtqtScrapCount = 0;
        for (Object charge : charges) {
            Object mat = chargeCls.getMethod("material").invoke(charge);
            String matModid = String.valueOf(mat.getClass().getMethod("getModid").invoke(mat));
            Object scrapStack = scrapMethod.invoke(charge, 1);
            if (ProbeCommon.isEmptyStack(scrapStack) || ((Number) getMaxStackSize.invoke(scrapStack)).intValue() != 64) {
                throw new IllegalStateException("Invalid scrap billet stack for " + charge);
            }
            Object scrapItem = getItem.invoke(scrapStack);
            if (!metaPrefixItemCls.isInstance(scrapItem)) {
                throw new IllegalStateException("Scrap billet must be MetaPrefixItem for " + charge + ", got " + scrapItem);
            }
            String scrapReg = String.valueOf(getRegName.invoke(scrapItem));
            String expectedReg = matModid + ":meta_scrap_billet";
            if (!expectedReg.equals(scrapReg)) {
                throw new IllegalStateException("Scrap billet registry mismatch for " + charge
                        + ": expected " + expectedReg + ", got " + scrapReg);
            }
            if ("gregtech".equals(matModid)) gtScrapCount++;
            else if ("gtqtcore".equals(matModid)) gtqtScrapCount++;
            else throw new IllegalStateException("Unexpected alloy namespace " + matModid + " for " + charge);
            int[] oreIds = (int[]) getOreIds.invoke(null, scrapStack);
            String expectedOre = "scrapBillet" + mat.getClass().getMethod("toCamelCaseString").invoke(mat);
            if (oreIds.length != 1 || !expectedOre.equals(getOreName.invoke(null, oreIds[0]))) {
                throw new IllegalStateException("Scrap billet must have sole OreDict tag " + expectedOre
                        + " for " + charge + ", got count=" + oreIds.length);
            }
            for (Object r : maceratorList) {
                for (Object in : (List<?>) getInputsForLeak.invoke(r)) {
                    if ((Boolean) acceptsLeak.invoke(in, scrapStack)) {
                        throw new IllegalStateException("Scrap billet leaked into MACERATOR_RECIPES for " + charge + ": " + r);
                    }
                }
            }
            for (Object r : extractorList) {
                for (Object in : (List<?>) getInputsForLeak.invoke(r)) {
                    if ((Boolean) acceptsLeak.invoke(in, scrapStack)) {
                        throw new IllegalStateException("Scrap billet leaked into EXTRACTOR_RECIPES for " + charge + ": " + r);
                    }
                }
            }
        }
        if (gtScrapCount != 15 || gtqtScrapCount != 6) {
            throw new IllegalStateException("Expected 15 gregtech + 6 gtqtcore scrap billets, got "
                    + gtScrapCount + " + " + gtqtScrapCount);
        }

        Object castingMap = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                .getField("CONTROLLED_CASTING_RECIPES").get(null);
        Collection<?> castingList = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(castingMap);
        if (castingList.size() != 42) {
            throw new IllegalStateException("Expected 42 CONTROLLED_CASTING_RECIPES, got " + castingList.size());
        }
        Method getProp = recipeCls.getMethod("getProperty",
                Class.forName("gregtech.api.recipes.properties.RecipeProperty"), Object.class);
        Object pressureProp = Class.forName("meowmel.gtqtcore.api.recipes.properties.CastingPressureProperty")
                .getMethod("getInstance").invoke(null);
        Object coolingProp = Class.forName("meowmel.gtqtcore.api.recipes.properties.CastingCoolingProperty")
                .getMethod("getInstance").invoke(null);
        Method identify = chargeCls.getMethod("identify", recipeCls);
        Set<Object> seenCharges = new HashSet<>();
        for (Object recipe : castingList) {
            Object c = identify.invoke(null, recipe);
            if (c == null) throw new IllegalStateException("Unidentified controlled_casting recipe: " + recipe);
            Object alloy = chargeCls.getField("alloy").get(c);
            if (getProp.invoke(recipe, pressureProp, null) != alloy
                    || getProp.invoke(recipe, coolingProp, null) != alloy) {
                throw new IllegalStateException("Missing HEI casting properties on " + c + ": " + recipe);
            }
            seenCharges.add(c);
        }
        if (seenCharges.size() != 21) {
            throw new IllegalStateException("Expected 21 distinct alloys in CONTROLLED_CASTING_RECIPES, got " + seenCharges.size());
        }
        Object l3Map = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                .getField("L3_CRYOGENIC_RECIPES").get(null);
        Collection<?> l3List = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(l3Map);
        if (l3List.size() != 6) {
            throw new IllegalStateException("Expected 6 L3_CRYOGENIC_RECIPES, got " + l3List.size());
        }
        Class<?> l3OpCls = Class.forName("meowmel.gtqtcore.api.recipes.L3Operation");
        Method identifyL3 = l3OpCls.getMethod("identify", recipeCls);
        Class<?> alloyCls = Class.forName("meowmel.gtqtcore.api.metallurgy.MetallurgyAlloy");
        Object l3Hssg = l3OpCls.getField("HSSG").get(null);
        Object l3Hsse = l3OpCls.getField("HSSE").get(null);
        Object l3Naq = l3OpCls.getField("NAQUADAH_ALLOY").get(null);
        Object alloyHssg = alloyCls.getField("HSSG").get(null);
        Object alloyHsse = alloyCls.getField("HSSE").get(null);
        Object alloyNaq = alloyCls.getField("NAQUADAH_ALLOY").get(null);
        int l3PressureCount = 0;
        for (Object recipe : l3List) {
            Object op = identifyL3.invoke(null, recipe);
            if (op == null) throw new IllegalStateException("Unidentified L3 recipe: " + recipe);
            Object pVal = getProp.invoke(recipe, pressureProp, null);
            Object cVal = getProp.invoke(recipe, coolingProp, null);
            if (cVal != null) throw new IllegalStateException("Unexpected cooling property on L3 recipe " + op);
            if (op == l3Hssg) {
                if (pVal != alloyHssg) throw new IllegalStateException("Missing HSSG pressure property on L3 HSSG");
                l3PressureCount++;
            } else if (op == l3Hsse) {
                if (pVal != alloyHsse) throw new IllegalStateException("Missing HSSE pressure property on L3 HSSE");
                l3PressureCount++;
            } else if (op == l3Naq) {
                if (pVal != alloyNaq) throw new IllegalStateException("Missing NAQUADAH_ALLOY pressure property on L3 NAQUADAH_ALLOY");
                l3PressureCount++;
            } else if (pVal != null) {
                throw new IllegalStateException("Unexpected pressure property on exempt L3 recipe " + op);
            }
        }
        if (l3PressureCount != 3) {
            throw new IllegalStateException("Expected exactly 3 L3 pressure-gated recipes, got " + l3PressureCount);
        }
        Object castingUi = Class.forName("gregtech.api.recipes.RecipeMap").getMethod("getRecipeMapUI").invoke(castingMap);
        Object layout = Class.forName("gregtech.api.recipes.ui.JeiRecipeLayout")
                .getMethod("resolve", Object.class, int.class, int.class, int.class, int.class)
                .invoke(null, castingUi, 2, 2, 2, 1);
        if (layout == null) {
            throw new IllegalStateException("CONTROLLED_CASTING_RECIPES missing native MUI2 JeiRecipeLayout");
        }

        Object vacuumMap = mapsCls.getField("VACUUM_RECIPES").get(null);
        Object lookup = Class.forName("gregtech.api.recipes.RecipeMap").getMethod("getLookup").invoke(vacuumMap);
        Set<Object> allVacuum = Collections.newSetFromMap(new IdentityHashMap<>());
        ((Stream<?>) lookup.getClass().getMethod("getRecipes", boolean.class).invoke(lookup, false))
                .forEach(allVacuum::add);
        Method getOutputs = recipeCls.getMethod("getOutputs");
        Method getFluidInputs = recipeCls.getMethod("getFluidInputs");
        Method getFluidOutputs = recipeCls.getMethod("getFluidOutputs");
        Method getInputs = recipeCls.getMethod("getInputs");
        Method getEUt = recipeCls.getMethod("getEUt");
        Method getDuration = recipeCls.getMethod("getDuration");
        Object moltenKey = Class.forName("gregtech.api.fluids.store.FluidStorageKeys").getField("MOLTEN").get(null);
        Object liquidKey = Class.forName("gregtech.api.fluids.store.FluidStorageKeys").getField("LIQUID").get(null);
        Class<?> matCls = Class.forName("gregtech.api.unification.material.Material");
        Method getFluidByKey = matCls.getMethod("getFluid", Class.forName("gregtech.api.fluids.store.FluidStorageKey"));
        Class<?> recipeInCls = Class.forName("gregtech.api.recipes.ingredients.GTRecipeInput");
        Method acceptsStack = recipeInCls.getMethod("acceptsStack", stackCls);
        Method getInputFluidStack = recipeInCls.getMethod("getInputFluidStack");

        int totalFallbacks = 0;
        Method fallbackEuMethod = alloyCls.getMethod("fallbackEu");
        for (Object charge : charges) {
            Object alloy = chargeCls.getField("alloy").get(charge);
            int expectedFallbackEu = ((Number) fallbackEuMethod.invoke(alloy)).intValue();
            Object mat = chargeCls.getMethod("material").invoke(charge);
            Object ingot2 = chargeCls.getMethod("ingots", int.class).invoke(charge, 2);
            Object scrap2 = scrapMethod.invoke(charge, 2);
            Object hot1 = queryMaterialItemObj("ingotHot", mat, 1);
            Object ingot1 = chargeCls.getMethod("ingots", int.class).invoke(charge, 1);
            Object moltenFluid = getFluidByKey.invoke(mat, moltenKey);
            Object liquidFluid = getFluidByKey.invoke(mat, liquidKey);
            int fallbackCount = 0;
            for (Object r : allVacuum) {
                boolean targets = false;
                for (Object in : (List<?>) getInputs.invoke(r)) {
                    if ((Boolean) acceptsStack.invoke(in, hot1)) targets = true;
                }
                for (Object fin : (List<?>) getFluidInputs.invoke(r)) {
                    FluidStack fs = (FluidStack) getInputFluidStack.invoke(fin);
                    if (fs != null && fs.getFluid() == moltenFluid) targets = true;
                }
                if (!targets) continue;
                List<?> outs = (List<?>) getOutputs.invoke(r);
                List<?> flOuts = (List<?>) getFluidOutputs.invoke(r);
                boolean outputsIngot = false;
                for (Object o : outs) {
                    if (sameItemMeta(o, ingot1)) outputsIngot = true;
                }
                boolean outputsLiquid = false;
                for (Object fo : flOuts) {
                    if (liquidFluid != null && ((FluidStack) fo).getFluid() == liquidFluid) outputsLiquid = true;
                }
                if (!outputsIngot && !outputsLiquid) continue;
                if (outs.size() == 2 && sameStackExact(outs.get(0), ingot2) && sameStackExact(outs.get(1), scrap2)
                        && flOuts.isEmpty()
                        && ((Number) getEUt.invoke(r)).intValue() == expectedFallbackEu
                        && ((Number) getDuration.invoke(r)).intValue() == 100) {
                    fallbackCount++;
                } else {
                    throw new IllegalStateException("Uncontrolled VACUUM_RECIPES bypass for " + charge + ": " + r);
                }
            }
            if (fallbackCount != 2) {
                throw new IllegalStateException("Expected 2 bare fallbacks in VACUUM_RECIPES for " + charge + ", got " + fallbackCount);
            }
            totalFallbacks += fallbackCount;
        }
        if (totalFallbacks != 42) {
            throw new IllegalStateException("Expected 42 total bare fallbacks, got " + totalFallbacks);
        }

        Object tsHot = queryMaterialItem("ingotHot", "TungstenSteel", 1);
        Object tsIngot = queryMaterialItem("ingot", "TungstenSteel", 1);
        boolean foundTsDirect = false;
        for (Object r : allVacuum) {
            List<?> ins = (List<?>) getInputs.invoke(r);
            List<?> outs = (List<?>) getOutputs.invoke(r);
            if (ins.size() == 1 && (Boolean) acceptsStack.invoke(ins.get(0), tsHot)
                    && outs.size() == 1 && sameStackExact(outs.get(0), tsIngot)) {
                foundTsDirect = true;
                break;
            }
        }
        if (!foundTsDirect) {
            throw new IllegalStateException("Exempt TungstenSteel lost direct VACUUM_RECIPES cooling!");
        }

        Object arcMap = mapsCls.getField("ARC_FURNACE_RECIPES").get(null);
        Collection<?> arcList = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(arcMap);
        Object quicklime = queryMaterialItem("dustSmall", "Quicklime", 1);
        FluidStack o2 = queryGtFluid("Oxygen", "GAS", 100);
        for (Object charge : charges) {
            Object scrap1 = scrapMethod.invoke(charge, 1);
            FluidStack expectedMolten = (FluidStack) chargeCls.getMethod("molten", int.class).invoke(charge, 144);
            boolean matched = false;
            for (Object r : arcList) {
                List<?> ins = (List<?>) getInputs.invoke(r);
                List<?> fins = (List<?>) getFluidInputs.invoke(r);
                List<?> fouts = (List<?>) getFluidOutputs.invoke(r);
                if (ins.size() == 2 && fins.size() == 1 && fouts.size() == 1) {
                    boolean hasScrap = (Boolean) acceptsStack.invoke(ins.get(0), scrap1)
                            || (Boolean) acceptsStack.invoke(ins.get(1), scrap1);
                    boolean hasLime = (Boolean) acceptsStack.invoke(ins.get(0), quicklime)
                            || (Boolean) acceptsStack.invoke(ins.get(1), quicklime);
                    FluidStack finFs = (FluidStack) getInputFluidStack.invoke(fins.get(0));
                    FluidStack foutFs = (FluidStack) fouts.get(0);
                    if (hasScrap && hasLime && o2.isFluidStackIdentical(finFs) && expectedMolten.isFluidStackIdentical(foutFs)) {
                        matched = true;
                        break;
                    }
                }
            }
            if (!matched) {
                throw new IllegalStateException("Missing ArcFurnace remelt recipe for " + charge);
            }
        }

        Object asmMap = mapsCls.getField("ASSEMBLER_RECIPES").get(null);
        Collection<?> asmList = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(asmMap);
        Object stack849 = invokeNoArg(mod849, "getStackForm");
        Object stack850 = invokeNoArg(mod850, "getStackForm");
        Method getUnif = Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("getUnificationEntry", stackCls);
        Class<?> unifCls = Class.forName("gregtech.api.unification.stack.UnificationEntry");
        Method matchesAlloy = alloyCls.getMethod("matches", String.class, String.class);
        boolean found849 = false, found850 = false;
        for (Object r : asmList) {
            List<?> outs = (List<?>) getOutputs.invoke(r);
            boolean is849 = outs.size() == 1 && sameItemMeta(outs.get(0), stack849);
            boolean is850 = outs.size() == 1 && sameItemMeta(outs.get(0), stack850);
            if (!is849 && !is850) continue;
            for (Object in : (List<?>) getInputs.invoke(r)) {
                Object[] choices = (Object[]) recipeInCls.getMethod("getInputStacks").invoke(in);
                if (choices == null) continue;
                for (Object s : choices) {
                    Object entry = getUnif.invoke(null, s);
                    if (entry != null) {
                        Object mat = unifCls.getField("material").get(entry);
                        if (mat != null) {
                            String modid = String.valueOf(mat.getClass().getMethod("getModid").invoke(mat));
                            String name = String.valueOf(mat.getClass().getMethod("getName").invoke(mat));
                            if ((Boolean) matchesAlloy.invoke(null, modid, name)) {
                                throw new IllegalStateException("Bootstrap violation: 849/850 recipe uses governed alloy " + modid + ":" + name);
                            }
                        }
                    }
                }
            }
            if (is849) found849 = true;
            if (is850) found850 = true;
        }
        if (!found849 || !found850) {
            throw new IllegalStateException("Missing survival Assembler recipe: found849=" + found849 + " found850=" + found850);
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
            int ticksExisted = Class.forName("net.minecraft.entity.Entity").getField("field_70173_aa").getInt(player);
            if (ticksExisted < 25) return;
            Object world = Class.forName("net.minecraft.entity.Entity").getField("field_70170_p").get(player);

            if (!serverRigBuilt) {
                buildRigs(world, player);
                serverRigBuilt = true;
                return;
            }
            serverTicks++;
            if (!absVerified) stepAbsRig();
            if (!vfVerified) stepVacuumRig();
            if (!castingVerified) stepCastingRig();
            if (!remeltVerified) stepRemeltRig();

            boolean allDone = absVerified && vfVerified && l3GateVerified && castingVerified && remeltVerified;
            if (serverTicks > 1100 && !allDone) {
                throw new IllegalStateException("Timeout waiting for P3.5-D rigs: abs=" + absVerified
                        + "(stage=" + absStage + ") vf=" + vfVerified + "(stage=" + vfStage
                        + ") l3Gate=" + l3GateVerified + " cast=" + castingVerified
                        + "(stage=" + castStage + ",status=" + invokeNoArg(castController, "getCastingStatus")
                        + ",l3Status=" + invokeNoArg(castController, "getL3Status")
                        + ") remelt=" + remeltVerified);
            }
            if (allDone && !serverSummaryPrinted) {
                serverSummaryPrinted = true;
                prepareGuiShowcase();
                LOGGER.info("GTQT_P35D_SERVER_RIG_OK tick=" + serverTicks);
            }
            if (serverSummaryPrinted) {
                maintainGuiShowcase();
                driveServerGuiStages(player);
            }
        } catch (Throwable t) {
            serverRigFailed = true;
            LOGGER.error("GTQT_P35D_SERVER_RIG_FAILED tick=" + serverTicks + " error=" + t, t);
        }
    }

    private void buildRigs(Object world, Object player) throws Exception {
        Class<?> entityCls = Class.forName("net.minecraft.entity.Entity");
        int px = (int) Math.floor(entityCls.getField("field_70165_t").getDouble(player));
        int baseY = Math.max(12, (int) Math.floor(entityCls.getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(entityCls.getField("field_70161_v").getDouble(player));

        Object[] facings = ProbeCommon.enumFacings();
        Object north = facingByName(facings, "NORTH");
        Object south = facingByName(facings, "SOUTH");
        Object east = facingByName(facings, "EAST");
        Object west = facingByName(facings, "WEST");
        Object up = facingByName(facings, "UP");

        Class<?> gtMtes = Class.forName("gregtech.common.metatileentities.MetaTileEntities");
        Class<?> coreMtes = Class.forName("meowmel.gtqtcore.common.metatileentities.GTQTMetaTileEntities");

        Object autoMaint = gtMtes.getField("AUTO_MAINTENANCE_HATCH").get(null);
        Object[] energyHatches = (Object[]) gtMtes.getField("ENERGY_INPUT_HATCH").get(null);
        Object[] itemInBuses = (Object[]) gtMtes.getField("ITEM_IMPORT_BUS").get(null);
        Object[] itemOutBuses = (Object[]) gtMtes.getField("ITEM_EXPORT_BUS").get(null);
        Object[] fluidInHatches = (Object[]) gtMtes.getField("FLUID_IMPORT_HATCH").get(null);
        Object[] fluidOutHatches = (Object[]) gtMtes.getField("FLUID_EXPORT_HATCH").get(null);
        Object[] mufflers = (Object[]) gtMtes.getField("MUFFLER_HATCH").get(null);

        int rx1 = px - 18, rz1 = pz - 14;
        clearAirVolume(world, rx1 - 4, baseY, rz1 - 3, rx1 + 4, baseY + 8, rz1 + 6);
        absController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY, rz1),
                gtMtes.getField("ALLOY_BLAST_SMELTER").get(null), north);
        creativeAutoBuild(player, absController, "ABS", Collections.singletonMap("heating_coil", 6));
        ProbeCommon.replaceWithAutoMaintenance(world, absController);
        Object absCasing = Class.forName("gregtech.common.metatileentities.multi.electric.MetaTileEntityAlloyBlastSmelter")
                .getMethod("getCasingState").invoke(null);
        ensureOrUpgradeAbility(world, absController, absCasing, rx1 - 2, baseY, rz1, rx1 + 2, baseY, rz1 + 4,
                "INPUT_ENERGY", energyHatches[5], north);
        absItemIn = ensureOrUpgradeAbility(world, absController, absCasing, rx1 - 2, baseY, rz1, rx1 + 2, baseY, rz1 + 4,
                "IMPORT_ITEMS", itemInBuses[4], west);
        absFluidIn = ensureOrUpgradeAbility(world, absController, absCasing, rx1 - 2, baseY, rz1, rx1 + 2, baseY, rz1 + 4,
                "IMPORT_FLUIDS", fluidInHatches[6], east);
        absFluidOut = ensureOrUpgradeAbility(world, absController, absCasing, rx1 - 2, baseY, rz1, rx1 + 2, baseY, rz1 + 4,
                "EXPORT_FLUIDS", fluidOutHatches[6], south);
        muffle(absController);
        absInitialTemp = ((Number) invokeNoArg(absController, "getCurrentTemperature")).intValue();
        absModule849 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx1, baseY, rz1 - 1),
                coreMtes.getField("ABS_ATMOSPHERE_PREHEAT_MODULE").get(null), north);
        setWorkingEnabled(absModule849, false);
        absRecipe = findAbsGovernedRecipe(absInitialTemp);
        int absEut = ((Number) invokeNoArg(absRecipe, "getEUt")).intValue();
        int absTier = absEut <= 120 ? 2 : absEut <= 480 ? 3 : absEut <= 1920 ? 4 : 5;
        ProbeCommon.setMultiblockOverclockTier(absController, absTier);
        feedAbsRecipe();
        topUpControllerEnergy(absController);

        int rx2 = px - 6, rz2 = pz - 14;
        clearAirVolume(world, rx2 - 3, baseY, rz2 - 3, rx2 + 3, baseY + 6, rz2 + 5);
        Object vfCasing = Class.forName("gregtech.common.metatileentities.multi.electric.MetaTileEntityVacuumFreezer")
                .getMethod("getCasingState").invoke(null);
        buildCubeShell(world, rx2, baseY, rz2, vfCasing);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY + 2, rz2 + 1), mufflers[1], up);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2), autoMaint, north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2), energyHatches[4], north);
        vfItemIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2 + 1), itemInBuses[3], west);
        vfItemOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2 + 1), itemOutBuses[3], east);
        vfFluidIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 - 1, baseY, rz2 + 2), fluidInHatches[6], south);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2 + 1, baseY, rz2 + 2), fluidOutHatches[6], south);
        vfController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY + 1, rz2),
                gtMtes.getField("VACUUM_FREEZER").get(null), north);
        invokeNoArg(vfController, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(vfController, "isStructureFormed")) {
            throw new IllegalStateException("Rig 2 VacuumFreezer failed to form");
        }
        muffle(vfController);
        vfModule842 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx2, baseY + 1, rz2 - 1),
                coreMtes.getField("EXTERNAL_COLD_EXCHANGE_MODULE").get(null), north);
        setWorkingEnabled(vfModule842, true);
        ProbeCommon.setTankFluid((IFluidTank) invokeNoArg(vfModule842, "getColdTank"),
                queryGtqtFluid("L2RefrigerantCold", 32_000));
        ProbeCommon.setTankFluid((IFluidTank) invokeNoArg(vfModule842, "getHotTank"), null);
        ProbeCommon.setMultiblockOverclockTier(vfController, 4);
        topUpControllerEnergy(vfController);
        setBusSlot(vfItemIn, 0, getShapeMoldIngot());
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(vfFluidIn, "getImportFluids")),
                queryGtFluid("HSSG", "MOLTEN", 576));

        int rx3 = px + 6, rz3 = pz - 14;
        castRx = rx3;
        castBaseY = baseY;
        castRz = rz3;
        castWorld = world;
        clearAirVolume(world, rx3 - 3, baseY, rz3 - 3, rx3 + 3, baseY + 9, rz3 + 5);
        Object cryoCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCryogenicFreezer")
                .getMethod("getCasingState").invoke(null);
        castCryoCasing = cryoCasing;
        Object coolingCoilBlock = Class.forName("meowmel.gtqtcore.common.blocks.GTQTMetaBlocks").getField("COOLING_COIL").get(null);
        Class<?> ccType = Class.forName("meowmel.gtqtcore.common.blocks.BlockCoolingCoil$CoolingCoilType");
        Object coilT3 = coolingCoilBlock.getClass().getMethod("getState", Class.forName("net.minecraft.util.IStringSerializable"))
                .invoke(coolingCoilBlock, enumVal(ccType, "GADOLINIUM_SILICON_GERMANIUM"));
        buildFreezerShell(world, rx3, baseY, rz3, cryoCasing, coilT3);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY + 3, rz3 + 1), mufflers[1], up);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 - 1, baseY, rz3), autoMaint, north);
        placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 + 1, baseY, rz3), energyHatches[8], north);
        castItemIn = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 - 1, baseY, rz3 + 1), itemInBuses[3], west);
        castItemOut = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 + 1, baseY, rz3 + 1), itemOutBuses[3], east);
        castFluidIn0 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 - 1, baseY, rz3 + 2), fluidInHatches[7], south);
        castFluidIn1 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY, rz3 + 2), fluidInHatches[7], south);
        castFluidOut0 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 + 1, baseY, rz3 + 2), fluidOutHatches[7], south);
        castFluidOut1 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3 + 1, baseY + 3, rz3 + 2), fluidOutHatches[7], up);
        castController = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY, rz3),
                coreMtes.getField("CRYOGENIC_FREEZER").get(null), north);
        invokeNoArg(castController, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(castController, "isStructureFormed")
                || ((Number) invokeNoArg(castController, "getCoilTier")).intValue() != 3) {
            throw new IllegalStateException("Rig 3 CryogenicFreezer failed to form at T3");
        }
        muffle(castController);
        castController.getClass().getMethod("setRecipeMapIndex", int.class).invoke(castController, 2);
        castModule850 = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx3, baseY, rz3 - 1),
                coreMtes.getField("CASTING_PRESSURE_MODULE").get(null), north);
        setWorkingEnabled(castModule850, true);
        setAttachmentPressure(castModule850, 3_000_000.0);
        topUpControllerEnergy(castController);
        setBusSlot(castItemIn, 0, queryMaterialItem("ingotHot", "NaquadahAlloy", 1));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn0, "getImportFluids")),
                queryGtFluid("Helium", "LIQUID", 500));

        int rx4 = px + 14, rz4 = pz - 14;
        clearAirVolume(world, rx4 - 1, baseY, rz4 - 1, rx4 + 1, baseY + 2, rz4 + 1);
        Object[] arcArr = (Object[]) gtMtes.getField("ARC_FURNACE").get(null);
        Object uvArcSample = findTieredSample(arcArr, 8);
        arcFurnace = placeMetaTileEntity(world, ProbeCommon.newBlockPos(rx4, baseY, rz4), uvArcSample, north);
        muffle(arcFurnace);
        topUpSingleBlockEnergy(arcFurnace);
        Object arcInItems = invokeNoArg(arcFurnace, "getImportItems");
        setHandlerSlot(arcInItems, 0, queryScrapBillet("ENRICHED_NAQUADAH_ALLOY", 1));
        setHandlerSlot(arcInItems, 1, queryMaterialItem("dustSmall", "Quicklime", 1));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(arcFurnace, "getImportFluids")),
                queryGtFluid("Oxygen", "GAS", 100));
    }

    private void stepAbsRig() throws Exception {
        topUpControllerEnergy(absController);
        Object logic = invokeNoArg(absController, "getRecipeMapWorkable");
        boolean active = (Boolean) invokeNoArg(logic, "isActive");
        int progress = ((Number) invokeNoArg(logic, "getProgress")).intValue();

        if (absStage == 0) {
            if (!active || progress <= 0) return;
            absStartProgress = progress;
            absWindowTicks = 0;
            absStage = 1;
            return;
        }
        if (absStage == 1) {
            absWindowTicks++;
            if (absWindowTicks == 20) {
                absBareDelta = progress - absStartProgress;
                if (absBareDelta != 18) {
                    throw new IllegalStateException("Expected bare ABS 90% delta=18 over 20t, got " + absBareDelta);
                }
                setWorkingEnabled(absModule849, true);
                setAttachmentPressure(absModule849, 350_000.0);
                Object heatRecv = invokeNoArg(absModule849, "getHeatReceiver");
                heatRecv.getClass().getMethod("changeHeat", long.class).invoke(heatRecv, 32_768L);
                String status = ((Enum<?>) invokeNoArg(absModule849, "getBindingStatus")).name();
                if (!"BOUND".equals(status)) {
                    throw new IllegalStateException("Expected 849 BOUND to ABS, got " + status);
                }
                absStartProgress = progress;
                absHeatBefore = ((Number) invokeNoArg(absModule849, "availablePreheatHu")).longValue();
                absWindowTicks = 0;
                absStage = 2;
            }
            return;
        }
        if (absStage == 2) {
            absWindowTicks++;
            if (absWindowTicks == 20) {
                absBoundDelta = progress - absStartProgress;
                int speed = ((Number) invokeNoArg(absModule849, "getSpeedPercent")).intValue();
                long heatAfter = ((Number) invokeNoArg(absModule849, "availablePreheatHu")).longValue();
                double pressureAfter = ((Number) invokeNoArg(absModule849, "getLivePressurePa")).doubleValue();
                int tempNow = ((Number) invokeNoArg(absController, "getCurrentTemperature")).intValue();
                if (absBoundDelta != 20 || speed != 100) {
                    throw new IllegalStateException("Expected bound 849 100% delta=20 speed=100, got delta="
                            + absBoundDelta + " speed=" + speed);
                }
                if (absHeatBefore - heatAfter != 2_000L) {
                    throw new IllegalStateException("Expected 849 preheat consumption 2000 HU over 20t, got "
                            + (absHeatBefore - heatAfter));
                }
                if (pressureAfter >= 350_000.0 || pressureAfter < 300_000.0) {
                    throw new IllegalStateException("Expected 849 Option A pressure drop from 350kPa over 20t, got " + pressureAfter);
                }
                if (tempNow != absInitialTemp) {
                    throw new IllegalStateException("849 must not alter ABS coil temperature: " + absInitialTemp + " -> " + tempNow);
                }
                absModule849.getClass().getMethod("setRefining", boolean.class).invoke(absModule849, true);
                if (heatAfter > 20L) {
                    absModule849.getClass().getMethod("consumePreheatHu", long.class).invoke(absModule849, heatAfter - 20L);
                }
                absStartProgress = progress;
                absHeatBefore = ((Number) invokeNoArg(absModule849, "availablePreheatHu")).longValue();
                absPressureAtPause = pressureAfter;
                absWindowTicks = 0;
                absStage = 3;
            }
            return;
        }
        if (absStage == 3) {
            absWindowTicks++;
            if (absWindowTicks == 4) {
                int pauseDelta = progress - absStartProgress;
                int speed = ((Number) invokeNoArg(absModule849, "getSpeedPercent")).intValue();
                long heatAfter = ((Number) invokeNoArg(absModule849, "availablePreheatHu")).longValue();
                double pressureAfterPause = ((Number) invokeNoArg(absModule849, "getLivePressurePa")).doubleValue();
                if (pauseDelta != 0 || speed != 0 || heatAfter != 0L) {
                    throw new IllegalStateException("Expected refining <40% pause: delta=" + pauseDelta
                            + " speed=" + speed + " heatAfter=" + heatAfter + " heatBefore=" + absHeatBefore);
                }
                if (Math.abs(pressureAfterPause - absPressureAtPause) > 1.0) {
                    throw new IllegalStateException("Paused 849 must not leak pressure: before=" + absPressureAtPause
                            + " after=" + pressureAfterPause);
                }
                absModule849.getClass().getMethod("setRefining", boolean.class).invoke(absModule849, false);
                Object heatRecv = invokeNoArg(absModule849, "getHeatReceiver");
                heatRecv.getClass().getMethod("changeHeat", long.class).invoke(heatRecv, 32_768L);
                absVerified = true;
                LOGGER.info("GTQT_P35D_ABS_849_OK bareDelta20=" + absBareDelta + " boundDelta20=" + absBoundDelta
                        + " refiningPauseDelta=0 holdLossHu=" + absHeatBefore + " pressureDropPa="
                        + Math.round(350_000.0 - absPressureAtPause) + " coilTemp=" + absInitialTemp);
            }
        }
    }

    private void stepVacuumRig() throws Exception {
        topUpControllerEnergy(vfController);
        long credit = ((Number) invokeNoArg(vfModule842, "getLastCreditEu")).longValue();
        String status = ((Enum<?>) invokeNoArg(vfModule842, "getStatus")).name();
        if (vfStage == 0) {
            vfMaxHssgCredit = Math.max(vfMaxHssgCredit, credit);
            int ingots = countItemInExportBus(vfItemOut, queryMaterialItem("ingot", "HSSG", 1));
            int scraps = countItemInExportBus(vfItemOut, queryScrapBillet("HSSG", 1));
            if (ingots + scraps >= 4) {
                int hotL2 = ((IFluidTank) invokeNoArg(vfModule842, "getHotTank")).getFluidAmount();
                if (ingots != 2 || scraps != 2 || vfMaxHssgCredit != 0L || hotL2 != 0) {
                    throw new IllegalStateException("Bare VacuumFreezer HSSG governance mismatch: ingots=" + ingots
                            + " scraps=" + scraps + " 842credit=" + vfMaxHssgCredit + " 842hotL2=" + hotL2);
                }
                clearExportBus(vfItemOut);
                clearImportBus(vfItemIn);
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(vfFluidIn, "getImportFluids")), null);
                ProbeCommon.setMultiblockOverclockTier(vfController, 3);
                setBusSlot(vfItemIn, 0, queryMaterialItem("ingotHot", "TungstenSteel", 1));
                vfStage = 1;
            }
            return;
        }
        if (vfStage == 1) {
            vfMaxTsCredit = Math.max(vfMaxTsCredit, credit);
            if ("ACTIVE".equals(status)) vfSawTsActive = true;
            int tsIngots = countItemInExportBus(vfItemOut, queryMaterialItem("ingot", "TungstenSteel", 1));
            if (tsIngots >= 1) {
                if (!vfSawTsActive || vfMaxTsCredit <= 0L) {
                    throw new IllegalStateException("Exempt TungstenSteel failed to receive 842 discount: sawActive="
                            + vfSawTsActive + " credit=" + vfMaxTsCredit);
                }
                vfVerified = true;
                LOGGER.info("GTQT_P35D_BARE_VF_OK hssgIngot=2 hssgScrap=2 hssg842Credit=0 ts842Credit=" + vfMaxTsCredit);
            }
        }
    }

    private void stepCastingRig() throws Exception {
        topUpControllerEnergy(castController);
        castStageTicks++;

        if (castStage == 0) {
            String l3Status = String.valueOf(invokeNoArg(castController, "getL3Status"));
            int l3Prog = ((Number) invokeNoArg(castController, "getL3ProgressTicks")).intValue();
            if ("OBSTRUCTED".equals(l3Status) && castStageTicks < 30) return;
            if (castStageTicks >= 25) {
                double pBlocked = ((Number) invokeNoArg(castModule850, "getLivePressurePa")).doubleValue();
                if (!"PRESSURE".equals(l3Status) || l3Prog != 0 || Math.abs(pBlocked - 3_000_000.0) > 1.0) {
                    throw new IllegalStateException("Expected L3 NaquadahAlloy blocked by PRESSURE at 3.0 MPa without leak, got status="
                            + l3Status + " prog=" + l3Prog + " p=" + pBlocked);
                }
                setAttachmentPressure(castModule850, 6_000_000.0);
                castStage = 1;
                castStageTicks = 0;
            }
            return;
        }

        if (castStage == 1) {
            int ingots = countItemInExportBus(castItemOut, queryMaterialItem("ingot", "NaquadahAlloy", 1));
            if (ingots >= 1 && !isControllerActive(castController)) {
                int heGas = amountOf(castFluidOut0, castFluidOut1, queryGtFluid("Helium", "GAS", 1));
                double pAfterL3 = ((Number) invokeNoArg(castModule850, "getLivePressurePa")).doubleValue();
                if (ingots != 1 || heGas != 500 || pAfterL3 >= 5_000_000.0 || pAfterL3 < 4_800_000.0) {
                    throw new IllegalStateException("L3 NaquadahAlloy conservation/pressure mismatch: ingots=" + ingots
                            + " heGas=" + heGas + " pAfterL3=" + pAfterL3);
                }
                l3GateVerified = true;
                LOGGER.info("GTQT_P35D_L3_GATE_OK alloy=naquadah_alloy blockedAt3MPa=PRESSURE completedAt6MPa=true heGas=500 l3EndPa="
                        + Math.round(pAfterL3));
                clearCastingIo();
                castController.getClass().getMethod("setRecipeMapIndex", int.class).invoke(castController, 3);
                if (!(Boolean) invokeNoArg(castController, "isCastingMode")
                        || (Boolean) invokeNoArg(castController, "isPrecisionCasting")) {
                    throw new IllegalStateException("Failed to enter Mode 3 Continuous casting");
                }
                String bindStatus = ((Enum<?>) invokeNoArg(castModule850, "getBindingStatus")).name();
                if (!"BOUND".equals(bindStatus)) {
                    throw new IllegalStateException("Expected 850 BOUND to 1504 Mode 3, got " + bindStatus);
                }
                setAttachmentPressure(castModule850, 450_000.0);
                setBusSlot(castItemIn, 0, getShapeMoldIngot());
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn0, "getImportFluids")),
                        queryGtFluid("WatertightSteel", "MOLTEN", 2_304));
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn1, "getImportFluids")),
                        queryGtqtFluid("L2RefrigerantCold", 64_000));
                castSawParallel4 = false;
                castStage = 2;
                castStageTicks = 0;
            }
            return;
        }

        if (castStage == 2) {
            setAttachmentPressure(castModule850, 450_000.0);
            int prog = ((Number) invokeNoArg(castController, "getCastingProgressTicks")).intValue();
            if (!castSawParallel4 && isControllerActive(castController) && prog > 0) {
                int parallel = ((Number) invokeNoArg(castController, "getCastingParallel")).intValue();
                int maxParallel = ((Number) invokeNoArg(castController, "getMaxCastingParallel")).intValue();
                int ratedPerTick = ((Number) invokeNoArg(castController, "getCastingRatedPerTick")).intValue();
                if (parallel != 4 || maxParallel != 4 || ratedPerTick != 640) {
                    throw new IllegalStateException("Expected T3 Continuous 4x WatertightSteel (640 L/t), got parallel="
                            + parallel + "/" + maxParallel + " rated=" + ratedPerTick);
                }
                castSawParallel4 = true;
            }
            int ingots = countItemInExportBus(castItemOut, queryMaterialItem("ingot", "WatertightSteel", 1));
            int scraps = countItemInExportBus(castItemOut, queryScrapBillet("WATERTIGHT_STEEL", 1));
            int pendingHot = ((Number) invokeNoArg(castController, "getPendingHotL2")).intValue();
            if (ingots + scraps >= 16 && !isControllerActive(castController) && pendingHot == 0) {
                int hotL2 = amountOf(castFluidOut0, castFluidOut1, queryGtqtFluid("L2RefrigerantHot", 1));
                if (!castSawParallel4 || ingots != 16 || scraps != 0 || hotL2 != 64_000) {
                    throw new IllegalStateException("Mode 3 T3 Continuous 4x mismatch: saw4=" + castSawParallel4
                            + " ingots=" + ingots + " scraps=" + scraps + " hotL2=" + hotL2);
                }
                clearCastingIo();
                setAttachmentPressure(castModule850, 8_500_000.0);
                setBusSlot(castItemIn, 0, getShapeMoldIngot());
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn0, "getImportFluids")),
                        queryGtqtFluidByKey("EnrichedNaquadahAlloy", "MOLTEN", 576));
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn1, "getImportFluids")),
                        queryGtqtFluid("L2RefrigerantCold", 126_000));
                castStage = 3;
                castStageTicks = 0;
            }
            return;
        }

        if (castStage == 3) {
            setAttachmentPressure(castModule850, 8_500_000.0);
            int ingots = countItemInExportBus(castItemOut, queryGtqtMaterialItem("ingot", "EnrichedNaquadahAlloy", 1));
            int scraps = countItemInExportBus(castItemOut, queryScrapBillet("ENRICHED_NAQUADAH_ALLOY", 1));
            int pendingHot = ((Number) invokeNoArg(castController, "getPendingHotL2")).intValue();
            if (ingots + scraps >= 4 && !isControllerActive(castController) && pendingHot == 0) {
                int hotL2 = amountOf(castFluidOut0, castFluidOut1, queryGtqtFluid("L2RefrigerantHot", 1));
                if (ingots != 3 || scraps != 1 || hotL2 != 126_000) {
                    throw new IllegalStateException("Mode 3 Continuous UV EnrichedNaquadahAlloy 3+1 mismatch: ingots=" + ingots
                            + " scraps=" + scraps + " hotL2=" + hotL2);
                }
                clearCastingIo();
                setAttachmentPressure(castModule850, 2_000_000.0);
                setBusSlot(castItemIn, 0, queryMaterialItem("ingotHot", "HSSG", 4));
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn1, "getImportFluids")),
                        queryGtqtFluid("L2RefrigerantCold", 48_000));
                castStage = 4;
                castStageTicks = 0;
            }
            return;
        }

        if (castStage == 4) {
            int ingots = countItemInExportBus(castItemOut, queryMaterialItem("ingot", "HSSG", 1));
            int scraps = countItemInExportBus(castItemOut, queryScrapBillet("HSSG", 1));
            int pendingHot = ((Number) invokeNoArg(castController, "getPendingHotL2")).intValue();
            if (ingots + scraps >= 4 && !isControllerActive(castController) && pendingHot == 0) {
                int hotL2 = amountOf(castFluidOut0, castFluidOut1, queryGtqtFluid("L2RefrigerantHot", 1));
                double endPa = ((Number) invokeNoArg(castModule850, "getLivePressurePa")).doubleValue();
                if (ingots != 0 || scraps != 4 || hotL2 != 48_000 || endPa > 550_000.0 || endPa < 450_000.0) {
                    throw new IllegalStateException("Mode 3 Option A pump-stop 0+4 mismatch: ingots=" + ingots
                            + " scraps=" + scraps + " hotL2=" + hotL2 + " endPa=" + endPa);
                }
                clearCastingIo();
                if (!(Boolean) invokeNoArg(castController, "toggleCastingMode")
                        || !(Boolean) invokeNoArg(castController, "isPrecisionCasting")) {
                    throw new IllegalStateException("Failed to toggle Mode 3 into Precision On-Demand");
                }
                setAttachmentPressure(castModule850, 4_650_000.0);
                setBusSlot(castItemIn, 0, queryMaterialItem("ingotHot", "NaquadahAlloy", 8));
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn1, "getImportFluids")),
                        queryGtqtFluid("L2RefrigerantCold", 140_000));
                castSawReworkWait = false;
                castSawPrecision1 = false;
                castReworkStartTick = 0;
                castStage = 5;
                castStageTicks = 0;
            }
            return;
        }

        if (castStage == 5) {
            int prog = ((Number) invokeNoArg(castController, "getCastingProgressTicks")).intValue();
            String st = String.valueOf(invokeNoArg(castController, "getCastingStatus"));
            if (!castSawPrecision1 && isControllerActive(castController) && prog > 0) {
                int parallel = ((Number) invokeNoArg(castController, "getCastingParallel")).intValue();
                int maxParallel = ((Number) invokeNoArg(castController, "getMaxCastingParallel")).intValue();
                int ratedPerTick = ((Number) invokeNoArg(castController, "getCastingRatedPerTick")).intValue();
                if (parallel != 1 || maxParallel != 1 || ratedPerTick != 640) {
                    throw new IllegalStateException("Expected Precision 1x NaquadahAlloy (640 L/t), got parallel="
                            + parallel + "/" + maxParallel + " rated=" + ratedPerTick);
                }
                castSawPrecision1 = true;
            }
            if (!castSawReworkWait) {
                if ("REWORK_WAIT".equals(st)) {
                    double pDrop = ((Number) invokeNoArg(castModule850, "getLivePressurePa")).doubleValue();
                    if (pDrop >= 4_500_000.0) {
                        throw new IllegalStateException("Expected Option A pump-stop pressure drop below 4.5MPa on REWORK_WAIT, got " + pDrop);
                    }
                    verifyCastingDismantleNbt(castController);
                    castSawReworkWait = true;
                    castReworkStartTick = castStageTicks;
                    setAttachmentPressure(castModule850, 5_500_000.0);
                }
                return;
            }
            setAttachmentPressure(castModule850, 5_500_000.0);
            int ingots = countItemInExportBus(castItemOut, queryMaterialItem("ingot", "NaquadahAlloy", 1));
            int scraps = countItemInExportBus(castItemOut, queryScrapBillet("NAQUADAH_ALLOY", 1));
            int pendingHot = ((Number) invokeNoArg(castController, "getPendingHotL2")).intValue();
            if (ingots + scraps >= 4 && !isControllerActive(castController) && pendingHot == 0) {
                int remainingCold = tankAt0(invokeNoArg(castFluidIn1, "getImportFluids")).getFluidAmount();
                int returnedHot = amountOf(castFluidOut0, castFluidOut1, queryGtqtFluid("L2RefrigerantHot", 1));
                int expectedHot = 140_000 - remainingCold;
                int leftoverHot = countItemInImportBus(castItemIn, queryMaterialItem("ingotHot", "NaquadahAlloy", 1));
                int precisionTicks = castStageTicks - castReworkStartTick;
                if (!castSawPrecision1 || ingots != 4 || scraps != 0 || leftoverHot != 4 || precisionTicks < 149
                        || returnedHot != expectedHot || returnedHot <= 96_000) {
                    throw new IllegalStateException("Precision NaquadahAlloy rework conservation mismatch: saw1=" + castSawPrecision1
                            + " ingots=" + ingots + " scraps=" + scraps + " leftoverHot=" + leftoverHot
                            + " ticks=" + precisionTicks + " returnedHot=" + returnedHot + " expectedHot=" + expectedHot);
                }
                castReworkHotL2 = returnedHot;
                castingVerified = true;
                LOGGER.info("GTQT_P35D_CASTING_OK continuous4x=16+0 enrichedNaqUv3plus1=3+1 pumpStopSevere=0+4 precisionNaquadahRework=4+0 precisionTicks="
                        + precisionTicks + " leftoverHot=4 reworkHotL2=" + castReworkHotL2 + " dismantleLimit=1");
            }
        }
    }

    private void stepRemeltRig() throws Exception {
        topUpSingleBlockEnergy(arcFurnace);
        IFluidTank outTank = tankAt0(invokeNoArg(arcFurnace, "getExportFluids"));
        FluidStack out = outTank.getFluid();
        if (out != null && out.amount > 0) {
            FluidStack expected = queryGtqtFluidByKey("EnrichedNaquadahAlloy", "MOLTEN", 144);
            if (!expected.isFluidStackIdentical(out)) {
                throw new IllegalStateException("ArcFurnace remelt output mismatch: expected 144 mB molten.enriched_naquadah_alloy, got " + out);
            }
            Object inItems = invokeNoArg(arcFurnace, "getImportItems");
            Object slot0 = inItems.getClass().getMethod("getStackInSlot", int.class).invoke(inItems, 0);
            Object slot1 = inItems.getClass().getMethod("getStackInSlot", int.class).invoke(inItems, 1);
            int o2Left = tankAt0(invokeNoArg(arcFurnace, "getImportFluids")).getFluidAmount();
            if (!ProbeCommon.isEmptyStack(slot0) || !ProbeCommon.isEmptyStack(slot1) || o2Left != 0) {
                throw new IllegalStateException("ArcFurnace remelt did not consume exact inputs: slot0=" + slot0
                        + " slot1=" + slot1 + " o2Left=" + o2Left);
            }
            remeltVerified = true;
            LOGGER.info("GTQT_P35D_REMELT_OK scrap=gtqtcore:enriched_naquadah_alloy moltenOut=144 o2Used=100");
        }
    }

    private void prepareGuiShowcase() throws Exception {
        castWorld.getClass().getMethod("func_72877_b", long.class).invoke(castWorld, 6000L);
        setBlockState(castWorld, ProbeCommon.newBlockPos(castRx + 1, castBaseY + 3, castRz + 2), castCryoCasing);
        castFluidOut1 = null;
        Object up = facingByName(ProbeCommon.enumFacings(), "UP");
        Object meExportSample = Class.forName("applygray.common.ApplyGrayMetaTileEntities")
                .getField("FLUID_EXPORT_HATCH_ME").get(null);
        Object meBusSample = Class.forName("applygray.common.ApplyGrayMetaTileEntities")
                .getField("ITEM_EXPORT_BUS_ME").get(null);
        castMeHatch = placeMetaTileEntity(castWorld, ProbeCommon.newBlockPos(castRx - 1, castBaseY + 3, castRz + 1),
                meExportSample, up);
        castMeBus = placeMetaTileEntity(castWorld, ProbeCommon.newBlockPos(castRx + 1, castBaseY + 3, castRz + 1),
                meBusSample, up);
        invokeNoArg(castController, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(castController, "isStructureFormed")) {
            throw new IllegalStateException("CryogenicFreezer unformed after installing MEOutputHatch/MEOutputBus");
        }
        Object meCtrl = invokeNoArg(castMeHatch, "getController");
        boolean attached = (Boolean) invokeNoArg(castMeHatch, "isAttachedToMultiBlock");
        if (meCtrl != castController || !attached) {
            throw new IllegalStateException("MEOutputHatch failed to retain controller on commit: ctrl="
                    + meCtrl + " attached=" + attached);
        }
        Object exportItemsKey = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility")
                .getField("EXPORT_ITEMS").get(null);
        Object abilityInst = Class.forName("gregtech.api.metatileentity.multiblock.AbilityInstances")
                .getConstructor(Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility"))
                .newInstance(exportItemsKey);
        castMeBus.getClass().getMethod("registerAbilities",
                Class.forName("gregtech.api.metatileentity.multiblock.AbilityInstances"))
                .invoke(castMeBus, abilityInst);
        List<?> handlers = (List<?>) abilityInst.getClass().getMethod("cast").invoke(abilityInst);
        Object meBusHandler = handlers.get(0);
        Method insertItem = Class.forName("net.minecraftforge.items.IItemHandler").getMethod("insertItem", int.class,
                Class.forName("net.minecraft.item.ItemStack"), boolean.class);
        insertItem.invoke(meBusHandler, 0, queryMaterialItem("ingot", "WatertightSteel", 64), false);
        insertItem.invoke(meBusHandler, 0, queryMaterialItem("ingot", "WatertightSteel", 12), false);
        insertItem.invoke(meBusHandler, 0, queryScrapBillet("ENRICHED_NAQUADAH_ALLOY", 16), false);
        LOGGER.info("GTQT_P35D_ME_HATCH_SERVER_OK controllerRetained=true attached=true");

        setWorkingEnabled(absModule849, true);
        absModule849.getClass().getMethod("setRefining", boolean.class).invoke(absModule849, false);
        setAttachmentPressure(absModule849, 350_000.0);
        Object heatRecv = invokeNoArg(absModule849, "getHeatReceiver");
        heatRecv.getClass().getMethod("changeHeat", long.class).invoke(heatRecv, 32_768L);
        feedAbsRecipe();
        topUpControllerEnergy(absController);

        clearCastingIo();
        setAttachmentPressure(castModule850, 2_000_000.0);
        setBusSlot(castItemIn, 0, queryMaterialItem("ingotHot", "HSSG", 4));
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn1, "getImportFluids")),
                queryGtqtFluid("L2RefrigerantCold", 64_000));
        topUpControllerEnergy(castController);
    }

    private void maintainGuiShowcase() throws Exception {
        topUpControllerEnergy(absController);
        setAttachmentPressure(absModule849, 350_000.0);
        Object heatRecv = invokeNoArg(absModule849, "getHeatReceiver");
        long avail = ((Number) invokeNoArg(absModule849, "availablePreheatHu")).longValue();
        if (avail < 10_000L) {
            heatRecv.getClass().getMethod("changeHeat", long.class).invoke(heatRecv, 32_768L);
        }
        Object absLogic = invokeNoArg(absController, "getRecipeMapWorkable");
        if (!(Boolean) invokeNoArg(absLogic, "isActive")) {
            ProbeCommon.setTankFluid(tankAt0(invokeNoArg(absFluidOut, "getExportFluids")), null);
            feedAbsRecipe();
        }

        topUpControllerEnergy(castController);
        setAttachmentPressure(castModule850, 2_000_000.0);
        String st = String.valueOf(invokeNoArg(castController, "getCastingStatus"));
        if ("IDLE".equals(st) || "INPUT".equals(st) || "COLD".equals(st) || "OUTPUT".equals(st)) {
            clearCastingIo();
            setAttachmentPressure(castModule850, 2_000_000.0);
            setBusSlot(castItemIn, 0, queryMaterialItem("ingotHot", "HSSG", 4));
            ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn1, "getImportFluids")),
                    queryGtqtFluid("L2RefrigerantCold", 64_000));
        }
    }

    private void driveServerGuiStages(Object player) throws Exception {
        Class<?> playerCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
        Object open = playerCls.getField("field_71070_bA").get(player);
        Object inv = playerCls.getField("field_71069_bz").get(player);
        if (serverGuiStage == 0) {
            int spd = ((Number) invokeNoArg(absModule849, "getSpeedPercent")).intValue();
            if (++serverGuiWaitTicks < 10 || spd != 100) return;
            openMui2Gui(player, absModule849);
            serverGuiStage = 1;
            serverGuiWaitTicks = 0;
        } else if (serverGuiStage == 1) {
            if (open == inv) {
                serverGuiStage = 2;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 2) {
            if (++serverGuiWaitTicks < 6) return;
            openMui2Gui(player, castModule850);
            serverGuiStage = 3;
            serverGuiWaitTicks = 0;
        } else if (serverGuiStage == 3) {
            if (open == inv) {
                serverGuiStage = 4;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 4) {
            if (++serverGuiWaitTicks < 6) return;
            openMui2Gui(player, castController);
            serverGuiStage = 5;
            serverGuiWaitTicks = 0;
        } else if (serverGuiStage == 5) {
            if (open == inv) {
                serverGuiStage = 6;
                serverGuiWaitTicks = 0;
            }
        } else if (serverGuiStage == 6) {
            if (++serverGuiWaitTicks < 6) return;
            openMui2Gui(player, castMeBus);
            serverGuiStage = 7;
            serverGuiWaitTicks = 0;
        } else if (serverGuiStage == 7) {
            if (open == inv) {
                Object stone = Class.forName("net.minecraft.init.Blocks").getField("field_150348_b").get(null);
                Object stoneState = Class.forName("net.minecraft.block.Block").getMethod("func_176223_P").invoke(stone);
                setBlockState(castWorld, ProbeCommon.newBlockPos(castRx - 1, castBaseY + 5, castRz - 2), stoneState);
                Class.forName("net.minecraft.entity.EntityLivingBase")
                        .getMethod("func_70634_a", double.class, double.class, double.class)
                        .invoke(player, castRx - 0.5, castBaseY + 6.0, castRz - 1.5);
                serverGuiStage = 8;
            }
        }
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ENABLED || clientDone || clientFailed || event.phase != TickEvent.Phase.END) return;
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            Object world = mcCls.getField("field_71441_e").get(mc);
            Object player = mcCls.getField("field_71439_g").get(mc);
            Object screen = mcCls.getField("field_71462_r").get(mc);

            if (clientStage == 0) {
                if (world == null || player == null) {
                    connectIfAtMainMenu(mc, screen);
                    return;
                }
                worldJoinTicks++;
                if (worldJoinTicks < 30) return;
                if (!joinLogged) {
                    joinLogged = true;
                    String user = (String) Class.forName("net.minecraft.entity.Entity")
                            .getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=p35d user=" + user);
                }
                if (screen != null) {
                    closeGui(mc);
                    return;
                }
                clientStage = 1;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            stageTicks++;
            File shotDir = new File(System.getProperty("gtqt.p35d.screenshots", "screenshots"));
            shotDir.mkdirs();

            if (clientStage == 1) {
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityAbsAtmospherePreheatModule");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 1200) throw new IllegalStateException("Timed out waiting for 849 Shot 01 GUI");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                boolean ok = ProbeCommon.captureGuiScreenshot("GTQT_P35D",
                        new File(shotDir, "01_abs_849_preheat_mui2.png"), pos, s -> {
                            Object en = ProbeCommon.syncedValue(s, "metallurgy_enabled");
                            Object spd = ProbeCommon.syncedValue(s, "metallurgy_speed_percent");
                            long p = ((Number) ProbeCommon.syncedValue(s, "metallurgy_pressure_pa")).longValue();
                            return Boolean.TRUE.equals(en)
                                    && ((Number) spd).intValue() == 100
                                    && p >= 340_000L && p <= 350_000L;
                        });
                if (!ok) {
                    failClient("Screenshot 01 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 2) {
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityCastingPressureModule");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 300) throw new IllegalStateException("Timed out waiting for 850 Shot 02 GUI");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                boolean ok = ProbeCommon.captureGuiScreenshot("GTQT_P35D",
                        new File(shotDir, "02_casting_850_pressure_mui2.png"), pos, s -> {
                            Object en = ProbeCommon.syncedValue(s, "metallurgy_enabled");
                            long p = ((Number) ProbeCommon.syncedValue(s, "metallurgy_pressure_pa")).longValue();
                            Object st = ProbeCommon.syncedValue(s, "metallurgy_status");
                            return Boolean.TRUE.equals(en)
                                    && p >= 1_950_000L && p <= 2_000_000L
                                    && "gtqtcore.machine.metallurgy.status.bound".equals(st);
                        });
                if (!ok) {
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
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityCryogenicFreezer");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 300) throw new IllegalStateException("Timed out waiting for 1504 Mode 3 Shot 03 GUI");
                    return;
                }
                clientCastPos = pos;
                guiOpenTicks++;
                if (guiOpenTicks == 10 || guiOpenTicks == 15) scrollDisplayToBottom(mui);
                if (guiOpenTicks < 20) return;
                if (!ProbeCommon.captureGuiScreenshot("GTQT_P35D",
                        new File(shotDir, "03_cryogenic_freezer_mode3_casting_mui2.png"), pos, s -> true)) {
                    failClient("Screenshot 03 failed");
                    return;
                }
                Object wtIngot = queryMaterialItem("ingot", "WatertightSteel", 1);
                List<?> tipLines = (List<?>) Class.forName("com.cleanroommc.modularui.api.MCHelper")
                        .getMethod("getItemToolTip", Class.forName("net.minecraft.item.ItemStack"))
                        .invoke(null, wtIngot);
                Method stripFmt = Class.forName("net.minecraft.util.text.TextFormatting")
                        .getMethod("func_110646_a", String.class);
                int gtModLines = 0;
                for (int i = 1; i < tipLines.size(); i++) {
                    String plain = (String) stripFmt.invoke(null, String.valueOf(tipLines.get(i)));
                    if ("GregTech".equals(plain == null ? "" : plain.trim())) gtModLines++;
                }
                if (gtModLines != 1) {
                    throw new IllegalStateException("Expected 1 GregTech mod-name line in MCHelper.getItemToolTip, got "
                            + gtModLines + " in " + tipLines);
                }
                LOGGER.info("GTQT_P35D_MUI_TOOLTIP_MODNAME_OK lines=" + tipLines.size() + " gtModLines=" + gtModLines);
                closeGui(mc);
                clientStage = 35;
                stageTicks = 0;
                guiOpenTicks = 0;
                hoverMeBusArmed = false;
                hoverMeBusCaptured = false;
                hoverMeBusError = null;
                hoverShotDir = shotDir;
                return;
            }

            if (clientStage == 35) {
                if (hoverMeBusError != null) {
                    failClient(hoverMeBusError);
                    return;
                }
                if (hoverMeBusCaptured) {
                    hoverMeBusArmed = false;
                    closeGui(mc);
                    clientStage = 4;
                    stageTicks = 0;
                    guiOpenTicks = 0;
                    heiOpened = false;
                    return;
                }
                Object mui = currentModularScreen();
                Object pos = findOpenControllerPos(world, screen, mui, "MetaTileEntityMEOutputBus");
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (screen != null && !isPosMuiScreen(screen, mui)) closeGui(mc);
                    if (stageTicks > 300) throw new IllegalStateException("Timed out waiting for MEOutputBus Shot 08 GUI");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                hoverMeBusArmed = true;
                if (stageTicks > 300) {
                    throw new IllegalStateException("Timed out capturing MEOutputBus hover tooltip");
                }
                return;
            }

            if (clientStage == 4) {
                if (!heiOpened) {
                    if (screen != null && stageTicks < 15) return;
                    openItemFocus(queryGtqtMaterialItem("ingotHot", "EnrichedNaquadahAlloy", 1), "INPUT");
                    heiOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for Controlled Casting HEI");
                    return;
                }
                if (guiOpenTicks == 0) {
                    Object castingMap = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                            .getField("CONTROLLED_CASTING_RECIPES").get(null);
                    Object cat = Class.forName("gregtech.api.recipes.RecipeMap")
                            .getMethod("getPrimaryRecipeCategory").invoke(castingMap);
                    String castUid = String.valueOf(cat.getClass().getMethod("getUniqueID").invoke(cat));
                    selectHeiCategory(screen, castUid);
                }
                if (++guiOpenTicks < 20) return;
                if (!captureScreenFramebuffer(mcCls, mc, "GTQT_P35D", new File(shotDir, "04_controlled_casting_hei.png"))) {
                    failClient("Screenshot 04 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 5;
                stageTicks = 0;
                guiOpenTicks = 0;
                heiOpened = false;
                return;
            }

            if (clientStage == 5) {
                if (!heiOpened) {
                    if (screen != null && stageTicks < 15) return;
                    openItemFocus(queryScrapBillet("ENRICHED_NAQUADAH_ALLOY", 1), "INPUT");
                    heiOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for Scrap Billet Arc Remelt HEI");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                if (!captureScreenFramebuffer(mcCls, mc, "GTQT_P35D", new File(shotDir, "05_scrap_billet_arc_remelt_hei.png"))) {
                    failClient("Screenshot 05 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 6;
                stageTicks = 0;
                guiOpenTicks = 0;
                heiOpened = false;
                return;
            }

            if (clientStage == 6) {
                if (!heiOpened) {
                    if (screen != null && stageTicks < 15) return;
                    openItemFocus(queryMaterialItem("ingotHot", "NaquadahAlloy", 1), "INPUT");
                    heiOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for L3 HSSG HEI");
                    return;
                }
                if (guiOpenTicks == 0) {
                    Object l3Map = Class.forName("meowmel.gtqtcore.api.recipes.GTQTRecipeMaps")
                            .getField("L3_CRYOGENIC_RECIPES").get(null);
                    Object cat = Class.forName("gregtech.api.recipes.RecipeMap")
                            .getMethod("getPrimaryRecipeCategory").invoke(l3Map);
                    String l3Uid = String.valueOf(cat.getClass().getMethod("getUniqueID").invoke(cat));
                    selectHeiCategory(screen, l3Uid);
                }
                if (++guiOpenTicks < 20) return;
                if (!captureScreenFramebuffer(mcCls, mc, "GTQT_P35D", new File(shotDir, "06_l3_cryogenic_hssg_hei.png"))) {
                    failClient("Screenshot 06 failed");
                    return;
                }
                closeGui(mc);
                clientStage = 7;
                stageTicks = 0;
                meWaitTicks = 0;
                return;
            }

            if (clientStage == 7) {
                if (screen != null) {
                    closeGui(mc);
                    return;
                }
                if (clientCastPos == null) throw new IllegalStateException("Missing CryogenicFreezer pos for Shot 07");
                Class<?> vecCls = Class.forName("net.minecraft.util.math.Vec3i");
                int cx = ((Number) vecCls.getMethod("func_177958_n").invoke(clientCastPos)).intValue();
                int cy = ((Number) vecCls.getMethod("func_177956_o").invoke(clientCastPos)).intValue();
                int cz = ((Number) vecCls.getMethod("func_177952_p").invoke(clientCastPos)).intValue();
                moveAndAimClient(player, cx - 0.5, cy + 6.0, cz - 1.5, cx + 0.0, cy + 3.6, cz + 1.5);
                Object mePos = ProbeCommon.newBlockPos(cx - 1, cy + 3, cz + 1);
                Object te = ProbeCommon.getTileEntity(world, mePos);
                Object meMte = te != null && Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity").isInstance(te)
                        ? ProbeCommon.getMetaTileEntity(te) : null;
                if (meMte == null || !"MetaTileEntityMEOutputHatch".equals(meMte.getClass().getSimpleName())) {
                    if (stageTicks > 200) throw new IllegalStateException("Timed out waiting for client MEOutputHatch at " + mePos);
                    return;
                }
                Object clientCtrl = invokeNoArg(meMte, "getController");
                if (clientCtrl == null) {
                    if (stageTicks > 200) throw new IllegalStateException("Client MEOutputHatch controllerPos never synced");
                    return;
                }
                if (++meWaitTicks < 20) return;
                Object expectedCasing = Class.forName("meowmel.gtqtcore.common.metatileentities.multi.electric.MetaTileEntityCryogenicFreezer")
                        .getMethod("getCasingState").invoke(null);
                Object actualCasing = invokeNoArg(meMte, "getCasingBlock");
                Object baseTex = invokeNoArg(meMte, "getBaseTexture");
                boolean isVisualState = Class.forName("gregtech.client.renderer.texture.cube.VisualStateRenderer").isInstance(baseTex);
                if (!expectedCasing.equals(actualCasing) || !isVisualState) {
                    throw new IllegalStateException("Client MEOutputHatch texture mismatch: casing=" + actualCasing
                            + " expected=" + expectedCasing + " baseTex=" + baseTex);
                }
                LOGGER.info("GTQT_P35D_ME_HATCH_CLIENT_OK controllerSynced=true casingMatched=true visualStateRenderer=true");
                if (!captureScreenFramebuffer(mcCls, mc, "GTQT_P35D", new File(shotDir, "07_cryogenic_freezer_me_hatch_ctm_3d.png"))) {
                    failClient("Screenshot 07 failed");
                    return;
                }
                Object conn = mcCls.getMethod("func_147114_u").invoke(mc);
                closingNetwork = conn == null ? null : conn.getClass().getMethod("func_147298_b").invoke(conn);
                Class.forName("net.minecraft.world.World").getMethod("func_72882_A").invoke(world);
                clientStage = 8;
                closedTicks = 0;
                menuTicks = 0;
                return;
            }

            if (clientStage == 8) {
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
        } catch (Throwable t) {
            failClient(String.valueOf(t));
            LOGGER.error("GTQT_P35D_CLIENT_FAILED error=" + t, t);
        }
    }

    private Object findAbsGovernedRecipe(int maxTemp) throws Exception {
        Object absMap = Class.forName("gregtech.api.recipes.GCYMRecipeMaps").getField("ALLOY_BLAST_RECIPES").get(null);
        Collection<?> list = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(absMap);
        Object tempProp = Class.forName("gregtech.api.recipes.properties.impl.TemperatureProperty")
                .getMethod("getInstance").invoke(null);
        Class<?> recipeCls = Class.forName("gregtech.api.recipes.Recipe");
        Method getProp = recipeCls.getMethod("getProperty",
                Class.forName("gregtech.api.recipes.properties.RecipeProperty"), Object.class);
        FluidStack wtMolten = queryGtFluid("WatertightSteel", "MOLTEN", 1);
        FluidStack hssgMolten = queryGtFluid("HSSG", "MOLTEN", 1);
        Object fallback = null;
        for (Object r : list) {
            int temp = ((Number) getProp.invoke(r, tempProp, 0)).intValue();
            int eut = ((Number) invokeNoArg(r, "getEUt")).intValue();
            int dur = ((Number) invokeNoArg(r, "getDuration")).intValue();
            List<?> fins = (List<?>) invokeNoArg(r, "getFluidInputs");
            List<?> fouts = (List<?>) invokeNoArg(r, "getFluidOutputs");
            if (temp > maxTemp || eut > VA_IV || dur < 120 || fins.size() > 1 || fouts.isEmpty()) continue;
            FluidStack out0 = (FluidStack) fouts.get(0);
            if (out0.isFluidEqual(wtMolten)) return r;
            if (out0.isFluidEqual(hssgMolten)) fallback = r;
        }
        if (fallback != null) return fallback;
        throw new IllegalStateException("No suitable WatertightSteel/HSSG ABS recipe found for temp<=" + maxTemp);
    }

    private void feedAbsRecipe() throws Exception {
        clearImportBus(absItemIn);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(absFluidIn, "getImportFluids")), null);
        List<?> ins = (List<?>) invokeNoArg(absRecipe, "getInputs");
        Class<?> inCls = Class.forName("gregtech.api.recipes.ingredients.GTRecipeInput");
        Method getStacks = inCls.getMethod("getInputStacks");
        Method getAmt = inCls.getMethod("getAmount");
        int slot = 0;
        for (Object in : ins) {
            Object[] choices = (Object[]) getStacks.invoke(in);
            int amt = Math.max(1, ((Number) getAmt.invoke(in)).intValue());
            setBusSlot(absItemIn, slot++, ProbeCommon.copyItemStack(choices[0], amt));
        }
        List<?> fins = (List<?>) invokeNoArg(absRecipe, "getFluidInputs");
        if (!fins.isEmpty()) {
            FluidStack fs = (FluidStack) inCls.getMethod("getInputFluidStack").invoke(fins.get(0));
            if (fs != null) {
                ProbeCommon.setTankFluid(tankAt0(invokeNoArg(absFluidIn, "getImportFluids")), fs.copy());
            }
        }
    }

    private void clearCastingIo() throws Exception {
        clearImportBus(castItemIn);
        clearExportBus(castItemOut);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn0, "getImportFluids")), null);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidIn1, "getImportFluids")), null);
        ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidOut0, "getExportFluids")), null);
        if (castFluidOut1 != null) {
            ProbeCommon.setTankFluid(tankAt0(invokeNoArg(castFluidOut1, "getExportFluids")), null);
        }
    }

    private static void moveAndAimClient(Object player, double px, double py, double pz,
                                         double tx, double ty, double tz) throws Exception {
        Class<?> entCls = Class.forName("net.minecraft.entity.Entity");
        entCls.getMethod("func_70107_b", double.class, double.class, double.class).invoke(player, px, py, pz);
        float eye = ((Number) entCls.getMethod("func_70047_e").invoke(player)).floatValue();
        double dx = tx - px;
        double dy = ty - (py + eye);
        double dz = tz - pz;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) (-Math.toDegrees(Math.atan2(dy, horiz)));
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

    private void verifyCastingDismantleNbt(Object freezer) throws Exception {
        Class<?> nbtCls = Class.forName("net.minecraft.nbt.NBTTagCompound");
        Object tag = nbtCls.getConstructor().newInstance();
        freezer.getClass().getMethod("writeItemStackData", nbtCls).invoke(freezer, tag);
        if (!(Boolean) nbtCls.getMethod("func_74764_b", String.class).invoke(tag, "ControlledCastingCycle")) {
            throw new IllegalStateException("Dismantle NBT missing ControlledCastingCycle");
        }
        Object stack = invokeNoArg(freezer, "getStackForm");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        stackCls.getMethod("func_77982_d", nbtCls).invoke(stack, tag);
        int limit = ((Number) freezer.getClass().getMethod("getItemStackLimit", stackCls).invoke(freezer, stack)).intValue();
        if (limit != 1) {
            throw new IllegalStateException("Expected dismantled active casting freezer stack limit 1, got " + limit);
        }
    }

    private static void openHeiCategory(String categoryUid) throws Exception {
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        Object recipesGui = Class.forName("mezz.jei.api.IJeiRuntime").getMethod("getRecipesGui").invoke(jeiRuntime);
        Class.forName("mezz.jei.api.IRecipesGui").getMethod("showCategories", List.class)
                .invoke(recipesGui, Collections.singletonList(categoryUid));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void openItemFocus(Object stack, String modeName) throws Exception {
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        Class<?> runtimeIf = Class.forName("mezz.jei.api.IJeiRuntime");
        Object recipesGui = runtimeIf.getMethod("getRecipesGui").invoke(jeiRuntime);
        Object recipeReg = runtimeIf.getMethod("getRecipeRegistry").invoke(jeiRuntime);
        Class<?> modeCls = Class.forName("mezz.jei.api.recipe.IFocus$Mode");
        Object mode = Enum.valueOf((Class<Enum>) modeCls, modeName);
        Object focus = Class.forName("mezz.jei.api.IRecipeRegistry")
                .getMethod("createFocus", modeCls, Object.class).invoke(recipeReg, mode, stack);
        Class.forName("mezz.jei.api.IRecipesGui")
                .getMethod("show", Class.forName("mezz.jei.api.recipe.IFocus")).invoke(recipesGui, focus);
    }

    private static void selectHeiCategory(Object recipesGui, String categoryUid) throws Exception {
        java.lang.reflect.Field logicField = Class.forName("mezz.jei.gui.recipes.RecipesGui").getDeclaredField("logic");
        logicField.setAccessible(true);
        Object logic = logicField.get(recipesGui);
        Class<?> logicIf = Class.forName("mezz.jei.gui.recipes.IRecipeGuiLogic");
        Class<?> catIf = Class.forName("mezz.jei.api.recipe.IRecipeCategory");
        Method getUid = catIf.getMethod("getUid");
        List<?> cats = (List<?>) logicIf.getMethod("getRecipeCategories").invoke(logic);
        for (Object cat : cats) {
            if (categoryUid.equals(getUid.invoke(cat))) {
                logicIf.getMethod("setRecipeCategory", catIf).invoke(logic, cat);
                return;
            }
        }
        throw new IllegalStateException("HEI focus missing category " + categoryUid);
    }

    private static boolean captureScreenFramebuffer(Class<?> mcCls, Object mc, String prefix, File file) {
        try {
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

    private void failClient(String reason) {
        clientFailed = true;
        LOGGER.error("GTQT_P35D_CLIENT_FAILED reason=" + reason);
        try {
            Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
            Object mc = mcCls.getMethod("func_71410_x").invoke(null);
            mcCls.getMethod("func_71400_g").invoke(mc);
        } catch (Throwable ignored) {
        }
    }

    private static void buildCubeShell(Object world, int cx, int cy, int cz, Object casing) throws Exception {
        for (int dy = 0; dy <= 2; dy++) {
            for (int dz = 0; dz <= 2; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    Object pos = ProbeCommon.newBlockPos(cx + dx, cy + dy, cz + dz);
                    if (dy == 1 && dx == 0 && dz == 1) setBlockState(world, pos, queryAirState());
                    else setBlockState(world, pos, casing);
                }
            }
        }
    }

    private static void buildFreezerShell(Object world, int cx, int cy, int cz, Object casing, Object coil) throws Exception {
        for (int dy = 0; dy <= 3; dy++) {
            for (int dz = 0; dz <= 2; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    Object pos = ProbeCommon.newBlockPos(cx + dx, cy + dy, cz + dz);
                    if (dy == 0 || dy == 3) setBlockState(world, pos, casing);
                    else if (dx == 0 && dz == 1) setBlockState(world, pos, queryAirState());
                    else setBlockState(world, pos, coil);
                }
            }
        }
    }

    private static void clearAirVolume(Object world, int x0, int y0, int z0, int x1, int y1, int z1) throws Exception {
        Object air = queryAirState();
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    setBlockState(world, ProbeCommon.newBlockPos(x, y, z), air);
                }
            }
        }
    }

    private static Object ensureOrUpgradeAbility(Object world, Object controller, Object casingState,
                                                 int x0, int y0, int z0, int x1, int y1, int z1,
                                                 String abilityField, Object replacementSample, Object facing)
            throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object key = abilityCls.getField(abilityField).get(null);
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls).invoke(controller, key);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        if (!hatches.isEmpty()) {
            Method getOwner = base.getMethod("getAbilityOwner", Object.class);
            Method replace = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                    .getMethod("setMetaTileEntity", mteCls);
            List<Object> owners = new ArrayList<>();
            for (Object h : hatches) {
                Object owner = mteCls.isInstance(h) ? h : getOwner.invoke(controller, h);
                if (owner != null && !owners.contains(owner)) owners.add(owner);
            }
            Object firstPlaced = null;
            for (Object owner : owners) {
                Object pos = invokeNoArg(owner, "getPos");
                Object front = invokeNoArg(owner, "getFrontFacing");
                Object holder = ProbeCommon.getTileEntity(world, pos);
                Object placed = replace.invoke(holder, replacementSample);
                mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, front);
                if (firstPlaced == null) firstPlaced = placed;
            }
            invokeNoArg(controller, "checkStructurePattern");
            if (!(Boolean) invokeNoArg(controller, "isStructureFormed")) {
                throw new IllegalStateException("Controller unformed after upgrading " + abilityField);
            }
            return firstPlaced;
        }
        Method getState = Class.forName("net.minecraft.world.World")
                .getMethod("func_180495_p", Class.forName("net.minecraft.util.math.BlockPos"));
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    Object pos = ProbeCommon.newBlockPos(x, y, z);
                    if (casingState.equals(getState.invoke(world, pos))) {
                        Object placed = placeMetaTileEntity(world, pos, replacementSample, facing);
                        invokeNoArg(controller, "checkStructurePattern");
                        if (!(Boolean) invokeNoArg(controller, "isStructureFormed")) {
                            throw new IllegalStateException("Controller unformed after placing " + abilityField);
                        }
                        return placed;
                    }
                }
            }
        }
        throw new IllegalStateException("No casing slot found for " + abilityField);
    }

    private static void creativeAutoBuild(Object player, Object controller, String label, Map<String, Integer> channels)
            throws Exception {
        Class<?> multiCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> orientCls = Class.forName("gregtech.api.pattern.StructureOrientation");
        Object orientation = orientCls.getMethod("fromController", multiCls).invoke(null, controller);
        Class<?> reqCls = Class.forName("gregtech.api.pattern.StructureOperationRequest");
        Object req = reqCls.getMethod("creativeBuild", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                multiCls, orientCls, Map.class).invoke(null, player, controller, orientation, channels);
        boolean built = (Boolean) controller.getClass().getMethod("autoBuildStructure", reqCls).invoke(controller, req);
        if (!built) {
            Object runtime = invokeNoArg(controller, "getStructureRuntime");
            if (runtime == null) throw new IllegalStateException("Null StructureRuntime for " + label);
            runtime.getClass().getMethod("creativeBuildAllPieces", reqCls).invoke(runtime, req);
        }
        invokeNoArg(controller, "checkStructurePattern");
        if (!(Boolean) invokeNoArg(controller, "isStructureFormed")) {
            throw new IllegalStateException("Creative auto-build did not form " + label);
        }
    }

    private static boolean isControllerActive(Object controller) throws Exception {
        Object logic = invokeNoArg(controller, "getRecipeMapWorkable");
        return (Boolean) invokeNoArg(logic, "isActive");
    }

    private static void muffle(Object mte) throws Exception {
        Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("setMuffled", boolean.class).invoke(mte, true);
    }

    private static void setWorkingEnabled(Object mte, boolean enabled) throws Exception {
        mte.getClass().getMethod("setWorkingEnabled", boolean.class).invoke(mte, enabled);
    }

    private static void setAttachmentPressure(Object attachment, double pa) throws Exception {
        Object pc = invokeNoArg(attachment, "getPressureContainer");
        double vol = ((Number) invokeNoArg(pc, "getVolume")).doubleValue();
        pc.getClass().getMethod("setParticles", double.class).invoke(pc, pa * vol);
    }

    private static Object findTieredSample(Object[] arr, int tier) throws Exception {
        Class<?> tieredCls = Class.forName("gregtech.api.metatileentity.TieredMetaTileEntity");
        Method getTier = tieredCls.getMethod("getTier");
        for (Object o : arr) {
            if (o != null && ((Number) getTier.invoke(o)).intValue() == tier) return o;
        }
        throw new IllegalStateException("Missing tiered sample for tier " + tier);
    }

    private static void topUpSingleBlockEnergy(Object mte) throws Exception {
        Object cap = Class.forName("gregtech.api.capability.GregtechCapabilities")
                .getField("CAPABILITY_ENERGY_CONTAINER").get(null);
        IEnergyContainer energy = (IEnergyContainer) Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("getCapability", Class.forName("net.minecraftforge.common.capabilities.Capability"),
                        Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(mte, cap, null);
        if (energy == null) throw new IllegalStateException("Missing singleblock energy container on " + mte);
        long missing = energy.getEnergyCapacity() - energy.getEnergyStored();
        if (missing > 0) energy.changeEnergy(missing);
    }

    private static void topUpControllerEnergy(Object controller) throws Exception {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> abilityCls = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Collection<?> hatches = (Collection<?>) base.getMethod("getAbilities", abilityCls)
                .invoke(controller, abilityCls.getField("INPUT_ENERGY").get(null));
        for (Object h : hatches) {
            IEnergyContainer energy = (IEnergyContainer) h;
            long missing = energy.getEnergyCapacity() - energy.getEnergyStored();
            if (missing > 0) energy.changeEnergy(missing);
        }
    }

    private static int amountOf(Object hatch0, Object hatch1, FluidStack target) throws Exception {
        int total = 0;
        if (hatch0 != null) total += amountInExportHatch(hatch0, target);
        if (hatch1 != null) total += amountInExportHatch(hatch1, target);
        return total;
    }

    private static int amountInExportHatch(Object hatch, FluidStack target) throws Exception {
        IFluidTank tank = tankAt0(invokeNoArg(hatch, "getExportFluids"));
        FluidStack cur = tank.getFluid();
        return (cur != null && cur.isFluidEqual(target)) ? cur.amount : 0;
    }

    private static IFluidTank tankAt0(Object tankList) throws Exception {
        return (IFluidTank) tankList.getClass().getMethod("getTankAt", int.class).invoke(tankList, 0);
    }

    private static FluidStack queryGtFluid(String matName, String keyName, int amount) throws Exception {
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        Object key = Class.forName("gregtech.api.fluids.store.FluidStorageKeys").getField(keyName).get(null);
        return (FluidStack) mat.getClass()
                .getMethod("getFluid", Class.forName("gregtech.api.fluids.store.FluidStorageKey"), int.class)
                .invoke(mat, key, amount);
    }

    private static FluidStack queryGtqtFluid(String matName, int amount) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials").getField(matName).get(null);
        return (FluidStack) mat.getClass().getMethod("getFluid", int.class).invoke(mat, amount);
    }

    private static FluidStack queryGtqtFluidByKey(String matName, String keyName, int amount) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials").getField(matName).get(null);
        Object key = Class.forName("gregtech.api.fluids.store.FluidStorageKeys").getField(keyName).get(null);
        return (FluidStack) mat.getClass()
                .getMethod("getFluid", Class.forName("gregtech.api.fluids.store.FluidStorageKey"), int.class)
                .invoke(mat, key, amount);
    }

    private static Object queryMaterialItem(String prefixName, String matName, int count) throws Exception {
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        return queryMaterialItemObj(prefixName, mat, count);
    }

    private static Object queryGtqtMaterialItem(String prefixName, String matName, int count) throws Exception {
        Object mat = Class.forName("meowmel.gtqtcore.api.unification.material.GTQTMaterials").getField(matName).get(null);
        return queryMaterialItemObj(prefixName, mat, count);
    }

    private static Object queryMaterialItemObj(String prefixName, Object mat, int count) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField(prefixName).get(null);
        return Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", Class.forName("gregtech.api.unification.ore.OrePrefix"),
                        Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, count);
    }

    private static Object queryScrapBillet(String alloyName, int count) throws Exception {
        Class<?> alloyCls = Class.forName("meowmel.gtqtcore.api.metallurgy.MetallurgyAlloy");
        Object alloy = alloyCls.getField(alloyName).get(null);
        Class<?> chargeCls = Class.forName("meowmel.gtqtcore.api.recipes.CastingCharge");
        Object charge = chargeCls.getMethod("of", alloyCls).invoke(null, alloy);
        return chargeCls.getMethod("scrap", int.class).invoke(charge, count);
    }

    private static Object getShapeMoldIngot() throws Exception {
        Object mold = Class.forName("gregtech.common.items.MetaItems").getField("SHAPE_MOLD_INGOT").get(null);
        return mold.getClass().getMethod("getStackForm").invoke(mold);
    }

    private static void setBusSlot(Object bus, int slot, Object stack) throws Exception {
        setHandlerSlot(invokeNoArg(bus, "getImportItems"), slot, stack);
    }

    private static void setHandlerSlot(Object handler, int slot, Object stack) throws Exception {
        handler.getClass().getMethod("setStackInSlot", int.class, Class.forName("net.minecraft.item.ItemStack"))
                .invoke(handler, slot, stack);
    }

    private static void clearImportBus(Object bus) throws Exception {
        clearHandler(invokeNoArg(bus, "getImportItems"));
    }

    private static void clearExportBus(Object bus) throws Exception {
        clearHandler(invokeNoArg(bus, "getExportItems"));
    }

    private static void clearHandler(Object inv) throws Exception {
        int slots = ((Number) inv.getClass().getMethod("getSlots").invoke(inv)).intValue();
        Object empty = Class.forName("net.minecraft.item.ItemStack").getField("field_190927_a").get(null);
        Method set = inv.getClass().getMethod("setStackInSlot", int.class, Class.forName("net.minecraft.item.ItemStack"));
        for (int i = 0; i < slots; i++) set.invoke(inv, i, empty);
    }

    private static int countItemInExportBus(Object bus, Object sample) throws Exception {
        return countItemInHandler(invokeNoArg(bus, "getExportItems"), sample);
    }

    private static int countItemInImportBus(Object bus, Object sample) throws Exception {
        return countItemInHandler(invokeNoArg(bus, "getImportItems"), sample);
    }

    private static int countItemInHandler(Object inv, Object sample) throws Exception {
        int slots = ((Number) inv.getClass().getMethod("getSlots").invoke(inv)).intValue();
        Method get = inv.getClass().getMethod("getStackInSlot", int.class);
        Method getCount = Class.forName("net.minecraft.item.ItemStack").getMethod("func_190916_E");
        int total = 0;
        for (int i = 0; i < slots; i++) {
            Object st = get.invoke(inv, i);
            if (sameItemMeta(st, sample)) {
                total += ((Number) getCount.invoke(st)).intValue();
            }
        }
        return total;
    }

    private static boolean sameItemMeta(Object a, Object b) throws Exception {
        if (ProbeCommon.isEmptyStack(a) || ProbeCommon.isEmptyStack(b)) return false;
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        return stackCls.getMethod("func_77973_b").invoke(a) == stackCls.getMethod("func_77973_b").invoke(b)
                && stackCls.getMethod("func_77960_j").invoke(a).equals(stackCls.getMethod("func_77960_j").invoke(b));
    }

    private static boolean sameStackExact(Object a, Object b) throws Exception {
        if (!sameItemMeta(a, b)) return false;
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        return stackCls.getMethod("func_190916_E").invoke(a).equals(stackCls.getMethod("func_190916_E").invoke(b));
    }

    private static Object queryAirState() throws Exception {
        Object air = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        return Class.forName("net.minecraft.block.Block").getMethod("func_176223_P").invoke(air);
    }

    private static Object enumVal(Class<?> cls, String name) throws Exception {
        return cls.getField(name).get(null);
    }

    private static Object findPlayer(Object server) throws Exception {
        Object playerList = Class.forName("net.minecraft.server.MinecraftServer").getMethod("func_184103_al").invoke(server);
        List<?> players = (List<?>) playerList.getClass().getMethod("func_181057_v").invoke(playerList);
        return players.isEmpty() ? null : players.get(0);
    }

    private static Object invokeNoArg(Object obj, String name) throws Exception {
        return obj.getClass().getMethod(name).invoke(obj);
    }

    private static Object facingByName(Object[] facings, String name) {
        for (Object f : facings) {
            if (name.equals(((Enum<?>) f).name())) return f;
        }
        throw new IllegalStateException("Missing EnumFacing " + name);
    }

    private static Object placeMetaTileEntity(Object world, Object pos, Object sample, Object facing) throws Exception {
        Object machineBlock = Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("getBlock").invoke(sample);
        Object state = Class.forName("net.minecraft.block.Block").getMethod("func_176223_P").invoke(machineBlock);
        setBlockState(world, pos, state);
        Object holder = ProbeCommon.getTileEntity(world, pos);
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object placed = Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity")
                .getMethod("setMetaTileEntity", mteCls).invoke(holder, sample);
        mteCls.getMethod("setFrontFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(placed, facing);
        return placed;
    }

    private static void setBlockState(Object world, Object pos, Object state) throws Exception {
        Class.forName("net.minecraft.world.World").getMethod("func_180501_a",
                Class.forName("net.minecraft.util.math.BlockPos"),
                Class.forName("net.minecraft.block.state.IBlockState"), int.class)
                .invoke(world, pos, state, 3);
    }

    private static void openMui2Gui(Object player, Object mte) throws Exception {
        Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory")
                .getMethod("open", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                        Class.forName("gregtech.api.metatileentity.MetaTileEntity"))
                .invoke(null, player, mte);
    }

    private static void closeGui(Object mc) throws Exception {
        Class.forName("net.minecraft.client.Minecraft")
                .getMethod("func_147108_a", Class.forName("net.minecraft.client.gui.GuiScreen"))
                .invoke(mc, (Object) null);
    }

    private static Object currentModularScreen() throws Exception {
        return Class.forName("com.cleanroommc.modularui.screen.ModularScreen").getMethod("getCurrent").invoke(null);
    }

    private static boolean isPosMuiScreen(Object screen, Object mui) throws Exception {
        if (screen == null || mui == null) return false;
        if (!Class.forName("com.cleanroommc.modularui.api.IMuiScreen").isInstance(screen)) return false;
        Object container = mui.getClass().getMethod("getContainer").invoke(mui);
        if (container == null) return false;
        Object data = container.getClass().getMethod("getGuiData").invoke(container);
        return Class.forName("com.cleanroommc.modularui.factory.PosGuiData").isInstance(data);
    }

    private static Object findOpenControllerPos(Object world, Object screen, Object mui, String expectedSimpleName)
            throws Exception {
        if (!isPosMuiScreen(screen, mui)) return null;
        Object container = mui.getClass().getMethod("getContainer").invoke(mui);
        Object data = container.getClass().getMethod("getGuiData").invoke(container);
        Object pos = Class.forName("com.cleanroommc.modularui.factory.PosGuiData").getMethod("getBlockPos").invoke(data);
        if (pos == null) return null;
        Object te = ProbeCommon.getTileEntity(world, pos);
        if (te == null || !Class.forName("gregtech.api.metatileentity.interfaces.IGregTechTileEntity").isInstance(te)) {
            return null;
        }
        Object mte = ProbeCommon.getMetaTileEntity(te);
        if (mte == null || !expectedSimpleName.equals(mte.getClass().getSimpleName())) return null;
        return pos;
    }

    private static void scrollDisplayToBottom(Object mui) throws Exception {
        Object panel = mui.getClass().getMethod("getMainPanel").invoke(mui);
        if (panel == null) return;
        Class<?> scrollTextCls = Class.forName("gregtech.common.mui.widget.ScrollableTextWidget");
        Class<?> scrollAreaCls = Class.forName("com.cleanroommc.modularui.widget.scroll.ScrollArea");
        scrollWidgetRecursive(panel, scrollTextCls, scrollAreaCls);
    }

    private static void scrollWidgetRecursive(Object widget, Class<?> scrollTextCls, Class<?> scrollAreaCls)
            throws Exception {
        if (scrollTextCls.isInstance(widget)) {
            Object area = widget.getClass().getMethod("getScrollArea").invoke(widget);
            Object scrollY = area.getClass().getMethod("getScrollY").invoke(area);
            if (scrollY != null) {
                scrollY.getClass().getMethod("scrollTo", scrollAreaCls, int.class).invoke(scrollY, area, 10_000);
                scrollY.getClass().getMethod("clamp", scrollAreaCls).invoke(scrollY, area);
            }
        }
        List<?> children = (List<?>) widget.getClass().getMethod("getChildren").invoke(widget);
        if (children == null) return;
        for (Object child : children) {
            if (child != null) scrollWidgetRecursive(child, scrollTextCls, scrollAreaCls);
        }
    }

    private static Object findFirstScrollableText(Object widget, Class<?> scrollTextCls) throws Exception {
        if (scrollTextCls.isInstance(widget)) return widget;
        List<?> children = (List<?>) Class.forName("com.cleanroommc.modularui.api.widget.IWidget")
                .getMethod("getChildren").invoke(widget);
        if (children == null) return null;
        for (Object child : children) {
            if (child != null) {
                Object found = findFirstScrollableText(child, scrollTextCls);
                if (found != null) return found;
            }
        }
        return null;
    }

    @SideOnly(Side.CLIENT)
    public static final class ClientDrawHook {
        private final P35dMetallurgyGovernanceProbe probe;

        ClientDrawHook(P35dMetallurgyGovernanceProbe probe) {
            this.probe = probe;
        }

        @SubscribeEvent(priority = EventPriority.HIGH)
        public void onDrawScreenPre(net.minecraftforge.client.event.GuiScreenEvent.DrawScreenEvent.Pre event) {
            if (!probe.hoverMeBusArmed || probe.hoverMeBusCaptured) return;
            try {
                Object mui = currentModularScreen();
                if (mui == null) return;
                Object panel = mui.getClass().getMethod("getMainPanel").invoke(mui);
                if (panel == null) return;
                Class<?> scrollTextCls = Class.forName("gregtech.common.mui.widget.ScrollableTextWidget");
                Object scrollWidget = findFirstScrollableText(panel, scrollTextCls);
                if (scrollWidget == null) {
                    probe.hoverMeBusError = "Missing ScrollableTextWidget in MEOutputBus panel";
                    return;
                }
                Object area = scrollWidget.getClass().getMethod("getArea").invoke(scrollWidget);
                int ax = ((Number) area.getClass().getMethod("x").invoke(area)).intValue();
                int ay = ((Number) area.getClass().getMethod("y").invoke(area)).intValue();
                int mx = ax + 9;
                int my = ay + 9;
                Object ctx = mui.getClass().getMethod("getContext").invoke(mui);
                float pt = event.getRenderPartialTicks();
                ctx.getClass().getMethod("updateState", int.class, int.class, float.class).invoke(ctx, mx, my, pt);
                mui.getClass().getMethod("onFrameUpdate").invoke(mui);
                Class.forName("com.cleanroommc.modularui.screen.ClientScreenHandler")
                        .getMethod("drawScreen",
                                Class.forName("com.cleanroommc.modularui.screen.ModularScreen"),
                                Class.forName("net.minecraft.client.gui.GuiScreen"),
                                int.class, int.class, float.class)
                        .invoke(null, mui, event.getGui(), mx, my, pt);
                event.setCanceled(true);
                Object richText = scrollWidget.getClass().getMethod("getRichText").invoke(scrollWidget);
                Object fr = ctx.getClass().getMethod("getFontRenderer").invoke(ctx);
                int scrollY = ((Number) scrollWidget.getClass().getMethod("getScrollY").invoke(scrollWidget)).intValue();
                Object hovered = richText.getClass().getMethod("getHoveringElement",
                        Class.forName("net.minecraft.client.gui.FontRenderer"), int.class, int.class)
                        .invoke(richText, fr, mx - ax, my - ay + scrollY);
                if (hovered == null) {
                    probe.hoverMeBusError = "MEOutputBus hover missed WatertightSteel icon at (" + mx + "," + my + ")";
                    return;
                }
                Class<?> mcCls = Class.forName("net.minecraft.client.Minecraft");
                Object mc = mcCls.getMethod("func_71410_x").invoke(null);
                if (!captureScreenFramebuffer(mcCls, mc, "GTQT_P35D",
                        new File(probe.hoverShotDir, "08_me_output_bus_tooltip_mui2.png"))) {
                    probe.hoverMeBusError = "Screenshot 08 failed";
                    return;
                }
                LOGGER.info("GTQT_P35D_ME_BUS_HOVER_OK mx=" + mx + " my=" + my);
                probe.hoverMeBusCaptured = true;
            } catch (Throwable t) {
                probe.hoverMeBusError = "MEOutputBus hover capture error: " + t;
                LOGGER.error("GTQT_P35D_ME_BUS_HOVER_FAILED error=" + t, t);
            }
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
}
