package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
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

@Mod(modid = "gtqt_virtual_circuit_card_probe", name = "GTQT Virtual Circuit Card Probe", version = "1.0.0",
        acceptableRemoteVersions = "*")
public final class VirtualCircuitCardProbe {
    private static final Logger LOGGER = LogManager.getLogger("gtqt_virtual_circuit_card_probe");
    private static final boolean ENABLED = Boolean.getBoolean("gtqt.virtual_circuit_card.probe");

    private boolean loadComplete;
    private boolean connectAttempted;
    private int menuWaitTicks;
    private int worldJoinTicks;
    private boolean joinLogged;
    private int clientStage;
    private int stageTicks;
    private int guiOpenTicks;
    private boolean heiOpened;
    private boolean guideOpened;
    private Object shot2Pos;
    private Object closingNetwork;
    private int closedTicks;
    private int menuTicks;
    private boolean clientDone;
    private boolean clientFailed;

    private int serverStage;
    private int serverTicks;
    private boolean serverFailed;
    private Object worldRef;
    private Object pp1Logic;
    private Object pp2Logic;
    private Object pp2Pos;
    private Object chestPos;
    private Object wiremill1;
    private Object wiremill2;
    private Object meProvider;
    private Object copperIngot;
    private Object wire1x;
    private Object wire2x;
    private Object patC1Stack;
    private Object patC2Stack;
    private Object patClearStack;
    private Object vp1;
    private Object vp2;
    private Object vpClear;
    private int waitCraftTicks;
    private boolean gui1Opened;
    private boolean gui2Opened;
    private int gui1ClosedTicks;

    @Mod.EventHandler
    public void onInit(FMLInitializationEvent event) {
        if (!ENABLED) return;
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("GTQT_VCC_PROBE_INIT side=" + FMLCommonHandler.instance().getSide());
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
            serverFailed = true;
            LOGGER.error("GTQT_VCC_PREFLIGHT_FAILED error=" + t, t);
        }
    }

    private void verifyServerPreflight() throws Exception {
        for (String mod : new String[]{"gregtech", "gtqtcore", "ae2", "applygray", "gtqtpackcompat"}) {
            if (!Loader.isModLoaded(mod)) {
                throw new IllegalStateException("Expected loaded mod: " + mod);
            }
        }
        assertAssignable("meowmel.structurelib.integration.ae2.PatternDetailsAcceptor",
                "ae2.helpers.patternprovider.PatternProviderLogic");
        assertAssignable("applygray.integration.ae2.circuit.CircuitPatternRoutes$Tunnel",
                "ae2.parts.p2p.PatternProviderP2PTunnelPart");
        assertAssignable("gregtech.api.capability.ICircuitRecipeInput",
                "gregtech.api.metatileentity.SimpleMachineMetaTileEntity");
        assertAssignable("gregtech.api.capability.ICircuitRecipeInput",
                "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityHugeDualHatch");
        assertAssignable("gregtech.api.capability.ICircuitRecipeInput",
                "gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityComplexDualHatch");

        Object circuitCard = Class.forName("applygray.common.items.ApplyGrayAeItems").getField("CIRCUIT_CARD").get(null);
        Object aeBlocks = Class.forName("ae2.core.definitions.AEBlocks");
        Object aeParts = Class.forName("ae2.core.definitions.AEParts");
        Class<?> itemCls = Class.forName("net.minecraft.item.Item");
        Object ppBlockItem = ((Class<?>) aeBlocks).getField("PATTERN_PROVIDER").get(null);
        ppBlockItem = ppBlockItem.getClass().getMethod("item").invoke(ppBlockItem);
        Object ppPartItem = ((Class<?>) aeParts).getField("PATTERN_PROVIDER").get(null);
        ppPartItem = ppPartItem.getClass().getMethod("item").invoke(ppPartItem);
        Method getMaxUp = Class.forName("ae2.api.upgrades.Upgrades").getMethod("getMaxInstallable", itemCls, itemCls);
        int maxBlock = (Integer) getMaxUp.invoke(null, circuitCard, ppBlockItem);
        int maxPart = (Integer) getMaxUp.invoke(null, circuitCard, ppPartItem);
        if (maxBlock < 1 || maxPart < 1) {
            throw new IllegalStateException("CIRCUIT_CARD upgrade associations missing: block=" + maxBlock + " part=" + maxPart);
        }

        Object asmMap = Class.forName("gregtech.api.recipes.RecipeMaps").getField("ASSEMBLER_RECIPES").get(null);
        Collection<?> recipes = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(asmMap);
        Class<?> recipeCls = Class.forName("gregtech.api.recipes.Recipe");
        Method getOutputs = recipeCls.getMethod("getOutputs");
        Method getInputs = recipeCls.getMethod("getInputs");
        Method getFluidInputs = recipeCls.getMethod("getFluidInputs");
        Method getEUt = recipeCls.getMethod("getEUt");
        Method getDuration = recipeCls.getMethod("getDuration");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method getItem = stackCls.getMethod("func_77973_b");
        Class<?> intCircuitCls = Class.forName("gregtech.api.recipes.ingredients.IntCircuitIngredient");
        Method isIntCircuit = intCircuitCls.getMethod("isIntegratedCircuit", stackCls);
        Class<?> gtInputCls = Class.forName("gregtech.api.recipes.ingredients.GTRecipeInput");
        Method getInputStacks = gtInputCls.getMethod("getInputStacks");
        int[] va = (int[]) Class.forName("gregtech.api.GTValues").getField("VA").get(null);
        int ev = Class.forName("gregtech.api.GTValues").getField("EV").getInt(null);

        int cardRecipeCount = 0;
        boolean foundSolderingAlloy = false;
        for (Object r : recipes) {
            List<?> outs = (List<?>) getOutputs.invoke(r);
            boolean outputsCard = false;
            for (Object out : outs) {
                if (getItem.invoke(out) == circuitCard) {
                    outputsCard = true;
                    break;
                }
            }
            if (!outputsCard) continue;
            cardRecipeCount++;
            long eut = (Long) getEUt.invoke(r);
            int dur = (Integer) getDuration.invoke(r);
            if (eut != va[ev] || dur != 200) {
                throw new IllegalStateException("Unexpected circuit_card recipe stats: eut=" + eut + " dur=" + dur);
            }
            List<?> ins = (List<?>) getInputs.invoke(r);
            for (Object in : ins) {
                Object[] stacks = (Object[]) getInputStacks.invoke(in);
                for (Object st : stacks) {
                    if ((Boolean) isIntCircuit.invoke(null, st)) {
                        throw new IllegalStateException("circuit_card recipe must NOT require physical integrated circuit");
                    }
                }
            }
            List<?> fins = (List<?>) getFluidInputs.invoke(r);
            if (!fins.isEmpty()) {
                foundSolderingAlloy = true;
            }
        }
        if (cardRecipeCount < 1 || !foundSolderingAlloy) {
            throw new IllegalStateException("Missing EV Assembler recipe for circuit_card: count=" + cardRecipeCount);
        }

        Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
        Object overworld = Class.forName("net.minecraft.server.MinecraftServer")
                .getMethod("func_71218_a", int.class).invoke(server, 0);
        Object copper = oreStack("ingot", "Copper", 1);
        Object wire2 = oreStack("wireGtDouble", "Copper", 1);
        Object encoded = encodePattern(Arrays.asList(copper, integratedCircuit(2)), Collections.singletonList(wire2));
        Object raw = Class.forName("ae2.api.crafting.PatternDetailsHelper")
                .getMethod("decodePattern", stackCls, Class.forName("net.minecraft.world.World"))
                .invoke(null, encoded, overworld);
        if (raw == null) {
            throw new IllegalStateException("PatternDetailsHelper.decodePattern returned null with overworld");
        }
        Class<?> gtPatCls = Class.forName("applygray.integration.ae2.circuit.GregTechCircuitPatternDetails");
        Object virtual = gtPatCls.getMethod("virtualize", Class.forName("ae2.api.crafting.IPatternDetails"))
                .invoke(null, raw);
        if (!gtPatCls.isInstance(virtual)) {
            throw new IllegalStateException("Expected GregTechCircuitPatternDetails from virtualize(), got " + virtual);
        }
        Object[] filteredInputs = (Object[]) gtPatCls.getDeclaredMethod("getInputs").invoke(virtual);
        if (filteredInputs.length != 1) {
            throw new IllegalStateException("Expected 1 filtered input (0 physical circuits), got " + filteredInputs.length);
        }
        Class<?> ctpCls = Class.forName("ae2.api.crafting.CraftingTaskPatterns");
        Object nbt = ctpCls.getMethod("write", Class.forName("ae2.api.crafting.CraftingTaskPatterns$Persistent"))
                .invoke(null, virtual);
        Object restored = ctpCls.getMethod("read", Class.forName("net.minecraft.nbt.NBTTagCompound")).invoke(null, nbt);
        if (!virtual.equals(restored)) {
            throw new IllegalStateException("CraftingTaskPatterns round-trip mismatch: " + restored);
        }
        boolean takeOverCpu = Class.forName("applygray.common.metatileentities.multiblock.eco.EcoConfig")
                .getField("takeOverAeCraftingCpus").getBoolean(null);
        if (takeOverCpu) {
            throw new IllegalStateException("Expected applygray-eco.cfg takeOverAeCraftingCpus=false");
        }

        LOGGER.info("GTQT_VCC_PREFLIGHT_OK mods=5/5 mixins=ok cardRecipes=" + cardRecipeCount
                + " upgrades=" + maxBlock + "/" + maxPart + " persist=ok");
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || serverFailed || event.phase != TickEvent.Phase.END) return;
        try {
            Object server = FMLCommonHandler.instance().getMinecraftServerInstance();
            if (server == null) return;
            Object player = findPlayer(server);
            if (player == null) return;

            if (serverStage == 0) {
                worldRef = Class.forName("net.minecraft.entity.Entity").getField("field_70170_p").get(player);
                buildRig(worldRef, player);
                serverStage = 1;
                serverTicks = 0;
                return;
            }

            serverTicks++;
            topUpEnergy(wiremill1);
            topUpEnergy(wiremill2);

            if (serverStage == 1) {
                if (serverTicks < 10) return;
                if (!isLogicActive(pp1Logic) || !isLogicActive(pp2Logic) || !isMeProviderActive(meProvider)) {
                    if (serverTicks > 200) {
                        throw new IllegalStateException("Timeout waiting for AE2 nodes to boot: pp1="
                                + isLogicActive(pp1Logic) + " pp2=" + isLogicActive(pp2Logic)
                                + " me=" + isMeProviderActive(meProvider));
                    }
                    return;
                }
                installPatternsAndCard();
                serverStage = 2;
                serverTicks = 0;
                return;
            }

            if (serverStage == 2) {
                if (serverTicks < 4) return;
                startWiremillCircuit1Test();
                serverStage = 3;
                waitCraftTicks = 0;
                return;
            }

            if (serverStage == 3) {
                waitCraftTicks++;
                if (countExportMatching(wiremill1, wire1x) < 2) {
                    if (waitCraftTicks > 240) {
                        throw new IllegalStateException("Timeout waiting for Wiremill circuit-1 output (2x 1x Copper Wire)");
                    }
                    return;
                }
                if (countExportMatching(wiremill1, wire2x) != 0) {
                    throw new IllegalStateException("Circuit-1 misproduced 2x Copper Wire!");
                }
                clearExportItems(wiremill1);
                boolean pushed2 = pushProviderPattern(pp1Logic, vp2, copperIngot, 1);
                if (!pushed2) {
                    throw new IllegalStateException("Failed to push Circuit-2 pattern after Circuit-1 finished");
                }
                int cfg2 = getGhostCircuit(wiremill1);
                if (cfg2 != 2) {
                    throw new IllegalStateException("Expected ghost circuit 2 after Circuit-2 push, got " + cfg2);
                }
                serverStage = 4;
                waitCraftTicks = 0;
                return;
            }

            if (serverStage == 4) {
                waitCraftTicks++;
                if (countExportMatching(wiremill1, wire2x) < 1) {
                    if (waitCraftTicks > 240) {
                        throw new IllegalStateException("Timeout waiting for Wiremill circuit-2 output (1x 2x Copper Wire)");
                    }
                    return;
                }
                if (countExportMatching(wiremill1, wire1x) != 0) {
                    throw new IllegalStateException("Circuit-2 misproduced 1x Copper Wire!");
                }
                assertNoPhysicalCircuitInMachine(wiremill1);
                LOGGER.info("GTQT_VCC_WIREMILL_EXEC_OK c1_out=2x_wire1x c2_out=1x_wire2x ghost="
                        + getGhostCircuit(wiremill1) + " physicalCircuits=0");

                runSidedCoverMixedClearAndMergeTests();
                runMePatternProviderBuiltinVirtualCircuitTest();
                LOGGER.info("GTQT_VCC_SERVER_RIG_OK allCases=passed");
                serverStage = 5;
                serverTicks = 0;
                return;
            }

            if (serverStage == 5) {
                if (!gui1Opened && serverTicks >= 25) {
                    openMteGui(meProvider, player);
                    gui1Opened = true;
                    return;
                }
                if (gui1Opened && !gui2Opened && serverTicks >= 55) {
                    Class<?> epCls = Class.forName("net.minecraft.entity.player.EntityPlayer");
                    Object openC = epCls.getField("field_71070_bA").get(player);
                    Object invC = epCls.getField("field_71069_bz").get(player);
                    if (openC == invC && ++gui1ClosedTicks >= 10) {
                        openMteGui(wiremill1, player);
                        gui2Opened = true;
                    }
                }
            }
        } catch (Throwable t) {
            serverFailed = true;
            LOGGER.error("GTQT_VCC_SERVER_RIG_FAILED error=" + t, t);
        }
    }

    private void buildRig(Object world, Object player) throws Exception {
        Class<?> entCls = Class.forName("net.minecraft.entity.Entity");
        int px = (int) Math.floor(entCls.getField("field_70165_t").getDouble(player));
        int py = Math.max(4, (int) Math.floor(entCls.getField("field_70163_u").getDouble(player)));
        int pz = (int) Math.floor(entCls.getField("field_70161_v").getDouble(player));
        Class.forName("net.minecraft.world.World").getMethod("func_72877_b", long.class).invoke(world, 6000L);

        int cz = pz - 4;
        clearAirVolume(world, px - 4, py, cz - 3, px + 4, py + 3, cz + 2);

        Object north = facingByName(ProbeCommon.enumFacings(), "NORTH");
        Object west = facingByName(ProbeCommon.enumFacings(), "WEST");
        Object south = facingByName(ProbeCommon.enumFacings(), "SOUTH");

        Class<?> aeBlocks = Class.forName("ae2.core.definitions.AEBlocks");
        Object energyCellBlock = aeBlocks.getField("CREATIVE_ENERGY_CELL").get(null);
        energyCellBlock = energyCellBlock.getClass().getMethod("block").invoke(energyCellBlock);
        setBlockState(world, ProbeCommon.newBlockPos(px, py, cz), defaultState(energyCellBlock));

        Object ppBlock = aeBlocks.getField("PATTERN_PROVIDER").get(null);
        ppBlock = ppBlock.getClass().getMethod("block").invoke(ppBlock);
        Object pp1Pos = ProbeCommon.newBlockPos(px - 1, py, cz);
        setBlockState(world, pp1Pos, defaultState(ppBlock));
        pp1Logic = getPatternProviderLogic(world, pp1Pos);

        Object[] wiremills = (Object[]) Class.forName("gregtech.common.metatileentities.MetaTileEntities")
                .getField("WIREMILL").get(null);
        int hv = Class.forName("gregtech.api.GTValues").getField("HV").getInt(null);
        Object wm1Pos = ProbeCommon.newBlockPos(px - 2, py, cz);
        wiremill1 = placeMetaTileEntity(world, wm1Pos, wiremills[hv], north, player);
        Class.forName("gregtech.api.metatileentity.SimpleMachineMetaTileEntity")
                .getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(wiremill1, west);
        Class.forName("gregtech.api.metatileentity.MetaTileEntity").getMethod("toggleMuffled").invoke(wiremill1);

        pp2Pos = ProbeCommon.newBlockPos(px + 1, py, cz);
        setBlockState(world, pp2Pos, defaultState(ppBlock));
        pp2Logic = getPatternProviderLogic(world, pp2Pos);
        chestPos = ProbeCommon.newBlockPos(px + 2, py, cz);

        Object wm2Pos = ProbeCommon.newBlockPos(px + 1, py, cz - 1);
        wiremill2 = placeMetaTileEntity(world, wm2Pos, wiremills[hv], north, player);
        Class.forName("gregtech.api.metatileentity.SimpleMachineMetaTileEntity")
                .getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(wiremill2, south);
        Class.forName("gregtech.api.metatileentity.MetaTileEntity").getMethod("toggleMuffled").invoke(wiremill2);

        Object[] meProviders = (Object[]) Class.forName("applygray.common.ApplyGrayMetaTileEntities")
                .getField("ME_PATTERN_PROVIDER").get(null);
        Object mePos = ProbeCommon.newBlockPos(px, py, cz - 1);
        meProvider = placeMetaTileEntity(world, mePos, meProviders[0], south, player);

        copperIngot = oreStack("ingot", "Copper", 1);
        wire1x = oreStack("wireGtSingle", "Copper", 1);
        wire2x = oreStack("wireGtDouble", "Copper", 1);
        patC1Stack = encodePattern(Arrays.asList(copperIngot, integratedCircuit(1)),
                Collections.singletonList(oreStack("wireGtSingle", "Copper", 2)));
        patC2Stack = encodePattern(Arrays.asList(copperIngot, integratedCircuit(2)),
                Collections.singletonList(oreStack("wireGtDouble", "Copper", 1)));
        patClearStack = encodePattern(Collections.singletonList(copperIngot), Collections.singletonList(copperIngot));
    }

    private void installPatternsAndCard() throws Exception {
        Object cardItem = Class.forName("applygray.common.items.ApplyGrayAeItems").getField("CIRCUIT_CARD").get(null);
        Object cardStack = newItemStack(cardItem, 1, 0);
        installCardAndPatterns(pp1Logic, cardStack, patC1Stack, patC2Stack, patClearStack);
        installCardAndPatterns(pp2Logic, cardStack, patC1Stack, patClearStack);

        Object slotHandler = Class.forName("applygray.common.metatileentities.multiblock.multiblockpart.MetaTileEntityMEPatternProvider")
                .getMethod("getPatternSlot").invoke(meProvider);
        Method insert = Class.forName("net.minecraftforge.items.IItemHandler")
                .getMethod("insertItem", int.class, Class.forName("net.minecraft.item.ItemStack"), boolean.class);
        insert.invoke(slotHandler, 0, copyStack(patC1Stack), false);
        insert.invoke(slotHandler, 1, copyStack(patC2Stack), false);
    }

    private void startWiremillCircuit1Test() throws Exception {
        List<?> avail = (List<?>) Class.forName("ae2.helpers.patternprovider.PatternProviderLogic")
                .getMethod("getAvailablePatterns").invoke(pp1Logic);
        Class<?> gtPatCls = Class.forName("applygray.integration.ae2.circuit.GregTechCircuitPatternDetails");
        Method getIntent = gtPatCls.getMethod("getIntent");
        Method getCfg = Class.forName("gregtech.api.capability.CircuitIntent").getMethod("getConfiguration");
        Method getInputs = gtPatCls.getDeclaredMethod("getInputs");
        for (Object p : avail) {
            if (!gtPatCls.isInstance(p)) {
                throw new IllegalStateException("Expected GregTechCircuitPatternDetails in PP1, got " + p);
            }
            Object[] inputs = (Object[]) getInputs.invoke(p);
            if (inputs.length != 1) {
                throw new IllegalStateException("Expected 1 virtualized input (0 physical circuits), got " + inputs.length);
            }
            int cfg = (Integer) getCfg.invoke(getIntent.invoke(p));
            if (cfg == 1) vp1 = p;
            else if (cfg == 2) vp2 = p;
            else if (cfg == -1) vpClear = p;
        }
        if (vp1 == null || vp2 == null || vpClear == null) {
            throw new IllegalStateException("Missing virtual patterns in PP1: vp1=" + vp1 + " vp2=" + vp2 + " vpClear=" + vpClear);
        }

        setMachineWorking(wiremill1, false);
        if (!pushProviderPattern(pp1Logic, vp1, copperIngot, 1)) {
            throw new IllegalStateException("PP1 failed to push Circuit-1 pattern into idle Wiremill #1");
        }
        if (getGhostCircuit(wiremill1) != 1) {
            throw new IllegalStateException("Expected ghost circuit 1 after Circuit-1 push, got " + getGhostCircuit(wiremill1));
        }
        if (pushProviderPattern(pp1Logic, vp2, copperIngot, 1)) {
            throw new IllegalStateException("Double-order race failed: Circuit-2 overwrote unconsumed Circuit-1!");
        }
        if (getGhostCircuit(wiremill1) != 1) {
            throw new IllegalStateException("Ghost circuit mutated on rejected double-order: " + getGhostCircuit(wiremill1));
        }
        assertNoPhysicalCircuitInMachine(wiremill1);
        setMachineWorking(wiremill1, true);
    }

    private void runSidedCoverMixedClearAndMergeTests() throws Exception {
        List<?> avail2 = (List<?>) Class.forName("ae2.helpers.patternprovider.PatternProviderLogic")
                .getMethod("getAvailablePatterns").invoke(pp2Logic);
        Class<?> gtPatCls = Class.forName("applygray.integration.ae2.circuit.GregTechCircuitPatternDetails");
        Method getIntent = gtPatCls.getMethod("getIntent");
        Method getCfg = Class.forName("gregtech.api.capability.CircuitIntent").getMethod("getConfiguration");
        Object p2C1 = null;
        Object p2Clear = null;
        for (Object p : avail2) {
            int cfg = (Integer) getCfg.invoke(getIntent.invoke(p));
            if (cfg == 1) p2C1 = p;
            else if (cfg == -1) p2Clear = p;
        }
        if (p2C1 == null || p2Clear == null) {
            throw new IllegalStateException("Missing PP2 virtual patterns");
        }

        if (pushProviderPattern(pp2Logic, p2C1, copperIngot, 1)) {
            throw new IllegalStateException("P1-3 regression: PP2 pushed through Wiremill #2 output-only face!");
        }
        if (getGhostCircuit(wiremill2) != -1) {
            throw new IllegalStateException("Wiremill #2 ghost circuit mutated through output-only face");
        }

        Object west = facingByName(ProbeCommon.enumFacings(), "WEST");
        Object south = facingByName(ProbeCommon.enumFacings(), "SOUTH");
        Class.forName("gregtech.api.metatileentity.SimpleMachineMetaTileEntity")
                .getMethod("setOutputFacing", Class.forName("net.minecraft.util.EnumFacing")).invoke(wiremill2, west);
        Object rl = Class.forName("net.minecraft.util.ResourceLocation")
                .getConstructor(String.class, String.class).newInstance("gregtech", "shutter");
        Object coverDef = Class.forName("gregtech.api.cover.CoverDefinition")
                .getMethod("getCoverById", Class.forName("net.minecraft.util.ResourceLocation")).invoke(null, rl);
        Object shutter = coverDef.getClass().getMethod("createCover",
                Class.forName("gregtech.api.cover.CoverableView"), Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(coverDef, wiremill2, south);
        Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("addCover", Class.forName("net.minecraft.util.EnumFacing"), Class.forName("gregtech.api.cover.Cover"))
                .invoke(wiremill2, south, shutter);

        if (pushProviderPattern(pp2Logic, p2C1, copperIngot, 1)) {
            throw new IllegalStateException("P1-3 regression: PP2 pushed through closed CoverShutter!");
        }
        if (getGhostCircuit(wiremill2) != -1) {
            throw new IllegalStateException("Wiremill #2 ghost circuit mutated through closed CoverShutter");
        }

        Object chestBlock = Class.forName("net.minecraft.init.Blocks").getField("field_150486_ae").get(null);
        setBlockState(worldRef, chestPos, defaultState(chestBlock));
        if (!pushProviderPattern(pp2Logic, p2C1, copperIngot, 1)) {
            throw new IllegalStateException("P2-4 regression: shutter-blocked digital Wiremill starved slotless Chest!");
        }
        Object chestTe = ProbeCommon.getTileEntity(worldRef, chestPos);
        Object chestCap = Class.forName("net.minecraftforge.items.CapabilityItemHandler")
                .getField("ITEM_HANDLER_CAPABILITY").get(null);
        Object chestInv = Class.forName("net.minecraftforge.common.capabilities.ICapabilityProvider")
                .getMethod("getCapability", Class.forName("net.minecraftforge.common.capabilities.Capability"),
                        Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(chestTe, chestCap, null);
        if (countHandlerMatching(chestInv, copperIngot) != 1 || countHandlerPhysicalCircuits(chestInv) != 0) {
            throw new IllegalStateException("Slotless Chest received wrong items or leaked physical circuit");
        }
        if (getGhostCircuit(wiremill2) != -1) {
            throw new IllegalStateException("Shutter-blocked Wiremill #2 mutated during slotless Chest push");
        }

        int quoted = (Integer) Class.forName("ae2.helpers.patternprovider.PatternProviderLogic")
                .getMethod("getMaxPatternPushMultiplier", Class.forName("ae2.api.crafting.IPatternDetails"), int.class)
                .invoke(pp2Logic, p2C1, 4);
        if (quoted < 1) {
            throw new IllegalStateException("Expected positive slotless Chest merge quote, got " + quoted);
        }
        Object upgrades = Class.forName("ae2.helpers.patternprovider.PatternProviderLogic")
                .getMethod("getUpgrades").invoke(pp2Logic);
        Class<?> invCls = Class.forName("ae2.api.inventories.InternalInventory");
        Object emptyStack = Class.forName("net.minecraft.item.ItemStack").getField("field_190927_a").get(null);
        invCls.getMethod("setItemDirect", int.class, Class.forName("net.minecraft.item.ItemStack"))
                .invoke(upgrades, 0, emptyStack);
        Object rawPat = Class.forName("applygray.integration.ae2.circuit.GregTechCircuitPatternDetails")
                .getMethod("unwrap", Class.forName("ae2.api.crafting.IPatternDetails")).invoke(null, p2C1);
        Object[] rawInputs = buildKeyCounters(copperIngot, integratedCircuit(1));
        boolean rawPushed = (Boolean) Class.forName("ae2.helpers.patternprovider.PatternProviderLogic")
                .getMethod("pushPattern", Class.forName("ae2.api.crafting.IPatternDetails"), rawInputs.getClass(), int.class)
                .invoke(pp2Logic, rawPat, rawInputs, 1);
        if (!rawPushed || countHandlerPhysicalCircuits(chestInv) != 1) {
            throw new IllegalStateException("P0-1 regression: removing CIRCUIT_CARD voided physical circuit or failed raw push! pushed="
                    + rawPushed + " circuitsInChest=" + countHandlerPhysicalCircuits(chestInv));
        }

        Object airBlock = Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null);
        setBlockState(worldRef, chestPos, defaultState(airBlock));
        Object cardItem = Class.forName("applygray.common.items.ApplyGrayAeItems").getField("CIRCUIT_CARD").get(null);
        invCls.getMethod("setItemDirect", int.class, Class.forName("net.minecraft.item.ItemStack"))
                .invoke(upgrades, 0, newItemStack(cardItem, 1, 0));
        Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("removeCover", Class.forName("net.minecraft.util.EnumFacing")).invoke(wiremill2, south);
        Object voidRl = Class.forName("net.minecraft.util.ResourceLocation")
                .getConstructor(String.class, String.class).newInstance("gregtech", "item_voiding");
        Object voidDef = Class.forName("gregtech.api.cover.CoverDefinition")
                .getMethod("getCoverById", Class.forName("net.minecraft.util.ResourceLocation")).invoke(null, voidRl);
        Object voidCover = voidDef.getClass().getMethod("createCover",
                Class.forName("gregtech.api.cover.CoverableView"), Class.forName("net.minecraft.util.EnumFacing"))
                .invoke(voidDef, wiremill2, south);
        Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("addCover", Class.forName("net.minecraft.util.EnumFacing"), Class.forName("gregtech.api.cover.Cover"))
                .invoke(wiremill2, south, voidCover);
        if (pushProviderPattern(pp2Logic, p2C1, copperIngot, 1) || getGhostCircuit(wiremill2) != -1) {
            throw new IllegalStateException("P1 replacement-cover regression: PP2 pushed through CoverItemVoiding!");
        }

        Class.forName("gregtech.api.metatileentity.MetaTileEntity")
                .getMethod("removeCover", Class.forName("net.minecraft.util.EnumFacing")).invoke(wiremill2, south);
        setMachineWorking(wiremill2, false);
        if (!pushProviderPattern(pp2Logic, p2C1, copperIngot, 1) || getGhostCircuit(wiremill2) != 1) {
            throw new IllegalStateException("Wiremill #2 failed to accept Circuit 1 after removing covers");
        }
        clearImportItems(wiremill2);
        if (getGhostCircuit(wiremill2) != 1) {
            throw new IllegalStateException("Clearing importItems accidentally cleared ghost circuit: " + getGhostCircuit(wiremill2));
        }
        if (!pushProviderPattern(pp2Logic, p2Clear, copperIngot, 1) || getGhostCircuit(wiremill2) != -1) {
            throw new IllegalStateException("Explicit CLEAR failed: expected ghost=-1, got " + getGhostCircuit(wiremill2));
        }
        LOGGER.info("GTQT_VCC_SIDED_COVER_MIXED_CLEAR_OK outputBlocked=ok shutterBlocked=ok voidCoverBlocked=ok mixedChest=ok cardSwapMerge=ok clear=-1");
    }

    private void runMePatternProviderBuiltinVirtualCircuitTest() throws Exception {
        Class<?> meCls = Class.forName("applygray.common.metatileentities.multiblock.multiblockpart.MetaTileEntityMEPatternProvider");
        List<?> avail = (List<?>) meCls.getMethod("getAvailablePatterns").invoke(meProvider);
        Class<?> gtPatCls = Class.forName("applygray.integration.ae2.circuit.GregTechCircuitPatternDetails");
        Method getIntent = gtPatCls.getMethod("getIntent");
        Method getCfg = Class.forName("gregtech.api.capability.CircuitIntent").getMethod("getConfiguration");
        Object m1 = null;
        Object m2 = null;
        for (Object p : avail) {
            if (!gtPatCls.isInstance(p)) {
                throw new IllegalStateException("Expected built-in GregTechCircuitPatternDetails on MEPatternProvider, got " + p);
            }
            int cfg = (Integer) getCfg.invoke(getIntent.invoke(p));
            if (cfg == 1) m1 = p;
            else if (cfg == 2) m2 = p;
        }
        if (m1 == null || m2 == null) {
            throw new IllegalStateException("Missing virtualized patterns on MEPatternProvider");
        }
        Object[] in1 = buildKeyCounters(copperIngot);
        Object[] in2 = buildKeyCounters(copperIngot);
        Method push = meCls.getMethod("pushPattern", Class.forName("ae2.api.crafting.IPatternDetails"), in1.getClass(), int.class);
        if (!(Boolean) push.invoke(meProvider, m1, in1, 1) || !(Boolean) push.invoke(meProvider, m2, in2, 1)) {
            throw new IllegalStateException("MEPatternProvider failed to push isolated virtual circuit patterns 1 and 2");
        }
        List<?> pool = (List<?>) meCls.getMethod("getBufferPool").invoke(meProvider);
        int activeBuffers = 0;
        Set<Integer> circuitsSeen = new HashSet<>();
        Class<?> bufCls = Class.forName("applygray.common.metatileentities.multiblock.multiblockpart.MetaTileEntityMEPatternProvider$PatternBuffer");
        Method isEmpty = bufCls.getMethod("isEmpty");
        Method getItemHandler = bufCls.getMethod("getItemHandler");
        Method getDualHandler = bufCls.getMethod("getDualHandler");
        Method getCircuitIntent = Class.forName("applygray.integration.ae2.IRecipeBoundInput").getMethod("getCircuitIntent");
        for (Object buf : pool) {
            if ((Boolean) isEmpty.invoke(buf)) continue;
            activeBuffers++;
            Object itemH = getItemHandler.invoke(buf);
            if (countHandlerPhysicalCircuits(itemH) != 0) {
                throw new IllegalStateException("MEPatternProvider buffer leaked physical integrated circuit!");
            }
            Object dual = getDualHandler.invoke(buf);
            Object intent = getCircuitIntent.invoke(dual);
            circuitsSeen.add((Integer) getCfg.invoke(intent));
        }
        if (activeBuffers != 2 || !circuitsSeen.contains(1) || !circuitsSeen.contains(2)) {
            throw new IllegalStateException("Expected 2 isolated buffers with virtual circuits {1, 2}, got count="
                    + activeBuffers + " circuits=" + circuitsSeen);
        }
        LOGGER.info("GTQT_VCC_ME_PATTERN_PROVIDER_OK builtinVirtual=true isolatedBuffers=2 circuits=1,2 physicalCircuits=0");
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
                if (clientStage >= 4) handleDisconnect(mcCls, mc, screen, world);
                return;
            }
            if (!joinLogged) {
                if (++worldJoinTicks >= 20) {
                    joinLogged = true;
                    String name = (String) Class.forName("net.minecraft.entity.Entity")
                            .getMethod("func_70005_c_").invoke(player);
                    LOGGER.info("GTQT_PACK_CLIENT_OK phase=virtual_circuit_card user=" + name);
                }
                return;
            }

            File shotDir = new File(System.getProperty("gtqt.virtual_circuit_card.screenshots", "screenshots"));
            shotDir.mkdirs();
            stageTicks++;

            if (clientStage == 0) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null) {
                    guiOpenTicks = 0;
                    if (stageTicks > 600) throw new IllegalStateException("Timeout waiting for ME Pattern Provider MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                shot2Pos = pos;
                saveScreenFramebuffer(mcCls, mc, "GTQT_VCC", new File(shotDir, "01_vcc_me_pattern_provider_buffers_gui.png"));
                closeGui(mc);
                clientStage = 1;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 1) {
                Object pos = currentMuiBlockPos(screen);
                if (pos == null || pos.equals(shot2Pos)) {
                    guiOpenTicks = 0;
                    if (stageTicks > 400) throw new IllegalStateException("Timeout waiting for HV Wiremill MUI2");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_VCC", new File(shotDir, "02_vcc_wiremill_virtual_circuit_gui.png"));
                closeGui(mc);
                clientStage = 2;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 2) {
                if (!heiOpened) {
                    if (screen != null && stageTicks < 15) return;
                    openCircuitCardHeiRecipe();
                    heiOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("RecipesGui")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timeout waiting for circuit_card HEI recipe");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_VCC", new File(shotDir, "03_vcc_hei_circuit_card_recipe.png"));
                closeGui(mc);
                clientStage = 3;
                stageTicks = 0;
                guiOpenTicks = 0;
                return;
            }

            if (clientStage == 3) {
                if (!guideOpened) {
                    if (screen != null && stageTicks < 15) return;
                    verifyGuideQtAndAe2Config();
                    Class.forName("meowmel.guideqt.GuideQT").getMethod("open", String.class)
                            .invoke(null, "gtqt/virtual_circuit");
                    guideOpened = true;
                    guiOpenTicks = 0;
                    stageTicks = 0;
                    return;
                }
                if (screen == null || !screen.getClass().getName().contains("GuideScreen")) {
                    guiOpenTicks = 0;
                    if (stageTicks > 200) throw new IllegalStateException("Timeout waiting for GuideQT virtual_circuit screen");
                    return;
                }
                if (++guiOpenTicks < 20) return;
                saveScreenFramebuffer(mcCls, mc, "GTQT_VCC", new File(shotDir, "04_vcc_guideqt_virtual_circuit.png"));
                closeGui(mc);
                clientStage = 4;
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
            LOGGER.error("GTQT_VCC_CLIENT_FAILED error=" + t, t);
        }
    }

    private static void openCircuitCardHeiRecipe() throws Exception {
        Object jeiRuntime = Class.forName("gregtech.integration.jei.JustEnoughItemsModule")
                .getField("jeiRuntime").get(null);
        Class<?> runtimeIf = Class.forName("mezz.jei.api.IJeiRuntime");
        Class<?> guiIf = Class.forName("mezz.jei.api.IRecipesGui");
        Class<?> regIf = Class.forName("mezz.jei.api.IRecipeRegistry");
        Object recipesGui = runtimeIf.getMethod("getRecipesGui").invoke(jeiRuntime);
        Object recipeReg = runtimeIf.getMethod("getRecipeRegistry").invoke(jeiRuntime);
        Class<?> modeCls = Class.forName("mezz.jei.api.recipe.IFocus$Mode");
        Object outputMode = Enum.valueOf((Class<Enum>) modeCls, "OUTPUT");
        Object cardItem = Class.forName("applygray.common.items.ApplyGrayAeItems").getField("CIRCUIT_CARD").get(null);
        Object focus = regIf.getMethod("createFocus", modeCls, Object.class)
                .invoke(recipeReg, outputMode, newItemStack(cardItem, 1, 0));
        guiIf.getMethod("show", Class.forName("mezz.jei.api.recipe.IFocus")).invoke(recipesGui, focus);
    }

    private static void verifyGuideQtAndAe2Config() throws Exception {
        Class<?> aeCfgCls = Class.forName("ae2.core.AEConfig");
        Object aeCfg = aeCfgCls.getMethod("instance").invoke(null);
        String powerUnit = ((Enum<?>) aeCfgCls.getMethod("getSelectedEnergyUnit").invoke(aeCfg)).name();
        String termStyle = ((Enum<?>) aeCfgCls.getMethod("getTerminalStyle").invoke(aeCfg)).name();
        if (!"EU".equals(powerUnit) || !"TALL".equals(termStyle)) {
            throw new IllegalStateException("Unexpected ae2.cfg runtime values: powerUnit=" + powerUnit
                    + " terminalStyle=" + termStyle);
        }
        boolean takeOverCpu = Class.forName("applygray.common.metatileentities.multiblock.eco.EcoConfig")
                .getField("takeOverAeCraftingCpus").getBoolean(null);
        if (takeOverCpu) {
            throw new IllegalStateException("Expected client applygray-eco.cfg takeOverAeCraftingCpus=false");
        }
        File guideDir = (File) Class.forName("meowmel.guideqt.GuideQTConfig").getMethod("guideDir").invoke(null);
        File[] pages = new File(guideDir, "pages/gtqt").listFiles((d, n) -> n.endsWith(".md"));
        int pageCount = pages == null ? 0 : pages.length;
        if (pageCount != 9) {
            throw new IllegalStateException("Expected 9 GuideQT pages under pages/gtqt, found " + pageCount);
        }
        Object book = Class.forName("meowmel.guideqt.GuideQT").getMethod("reload").invoke(null);
        List<?> warnings = (List<?>) Class.forName("meowmel.guideqt.content.GuideLoader")
                .getMethod("validate", book.getClass()).invoke(null, book);
        if (!warnings.isEmpty()) {
            throw new IllegalStateException("GuideLoader.validate returned warnings: " + warnings);
        }
        if (book.getClass().getMethod("page", String.class).invoke(book, "gtqt/virtual_circuit") == null) {
            throw new IllegalStateException("GuideBook missing gtqt/virtual_circuit");
        }
        LOGGER.info("GTQT_VCC_GUIDEQT_AND_CONFIG_OK pages=" + pageCount + " warnings=0 powerUnit="
                + powerUnit + " terminalStyle=" + termStyle + " takeOverCpu=" + takeOverCpu);
    }

    private static void installCardAndPatterns(Object logic, Object cardStack, Object... patterns) throws Exception {
        Class<?> logicCls = Class.forName("ae2.helpers.patternprovider.PatternProviderLogic");
        Class<?> invCls = Class.forName("ae2.api.inventories.InternalInventory");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object upgrades = logicCls.getMethod("getUpgrades").invoke(logic);
        invCls.getMethod("setItemDirect", int.class, stackCls).invoke(upgrades, 0, copyStack(cardStack));
        Object patInv = logicCls.getMethod("getPatternInv").invoke(logic);
        for (int i = 0; i < patterns.length; i++) {
            invCls.getMethod("setItemDirect", int.class, stackCls).invoke(patInv, i, copyStack(patterns[i]));
        }
        logicCls.getMethod("updatePatterns").invoke(logic);
    }

    private static boolean pushProviderPattern(Object logic, Object pattern, Object itemStack, int mult) throws Exception {
        Object[] counters = buildKeyCounters(itemStack);
        return (Boolean) Class.forName("ae2.helpers.patternprovider.PatternProviderLogic")
                .getMethod("pushPattern", Class.forName("ae2.api.crafting.IPatternDetails"), counters.getClass(), int.class)
                .invoke(logic, pattern, counters, mult);
    }

    private static Object[] buildKeyCounters(Object... stacks) throws Exception {
        Class<?> kcCls = Class.forName("ae2.api.stacks.KeyCounter");
        Class<?> itemKeyCls = Class.forName("ae2.api.stacks.AEItemKey");
        Class<?> aeKeyCls = Class.forName("ae2.api.stacks.AEKey");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method ofStack = itemKeyCls.getMethod("of", stackCls);
        Method add = kcCls.getMethod("add", aeKeyCls, long.class);
        Method getCount = stackCls.getMethod("func_190916_E");
        Object[] arr = (Object[]) Array.newInstance(kcCls, stacks.length);
        for (int i = 0; i < stacks.length; i++) {
            Object kc = kcCls.getConstructor().newInstance();
            Object key = ofStack.invoke(null, stacks[i]);
            long cnt = ((Integer) getCount.invoke(stacks[i])).longValue();
            add.invoke(kc, key, cnt);
            arr[i] = kc;
        }
        return arr;
    }

    private static Object encodePattern(List<Object> inStacks, List<Object> outStacks) throws Exception {
        Class<?> gsCls = Class.forName("ae2.api.stacks.GenericStack");
        Class<?> aeKeyCls = Class.forName("ae2.api.stacks.AEKey");
        Class<?> itemKeyCls = Class.forName("ae2.api.stacks.AEItemKey");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Method ofStack = itemKeyCls.getMethod("of", stackCls);
        Method getCount = stackCls.getMethod("func_190916_E");
        java.util.ArrayList<Object> ins = new java.util.ArrayList<>();
        for (Object st : inStacks) {
            ins.add(gsCls.getConstructor(aeKeyCls, long.class)
                    .newInstance(ofStack.invoke(null, st), ((Integer) getCount.invoke(st)).longValue()));
        }
        java.util.ArrayList<Object> outs = new java.util.ArrayList<>();
        for (Object st : outStacks) {
            outs.add(gsCls.getConstructor(aeKeyCls, long.class)
                    .newInstance(ofStack.invoke(null, st), ((Integer) getCount.invoke(st)).longValue()));
        }
        return Class.forName("ae2.api.crafting.PatternDetailsHelper")
                .getMethod("encodeProcessingPattern", List.class, List.class)
                .invoke(null, ins, outs);
    }

    private static Object oreStack(String prefixName, String matName, int count) throws Exception {
        Object prefix = Class.forName("gregtech.api.unification.ore.OrePrefix").getField(prefixName).get(null);
        Object mat = Class.forName("gregtech.api.unification.material.Materials").getField(matName).get(null);
        Object stack = Class.forName("gregtech.api.unification.OreDictUnifier")
                .getMethod("get", Class.forName("gregtech.api.unification.ore.OrePrefix"),
                        Class.forName("gregtech.api.unification.material.Material"), int.class)
                .invoke(null, prefix, mat, count);
        if ((Boolean) Class.forName("net.minecraft.item.ItemStack").getMethod("func_190926_b").invoke(stack)) {
            throw new IllegalStateException("Empty oreStack for " + prefixName + ":" + matName);
        }
        return stack;
    }

    private static Object integratedCircuit(int config) throws Exception {
        return Class.forName("gregtech.api.recipes.ingredients.IntCircuitIngredient")
                .getMethod("getIntegratedCircuit", int.class).invoke(null, config);
    }

    private static Object getPatternProviderLogic(Object world, Object pos) throws Exception {
        Object te = ProbeCommon.getTileEntity(world, pos);
        if (te == null) throw new IllegalStateException("Missing PatternProvider TileEntity at " + pos);
        return Class.forName("ae2.helpers.patternprovider.PatternProviderLogicHost").getMethod("getLogic").invoke(te);
    }

    private static boolean isLogicActive(Object logic) throws Exception {
        Field f = Class.forName("ae2.helpers.patternprovider.PatternProviderLogic").getDeclaredField("mainNode");
        f.setAccessible(true);
        Object node = f.get(logic);
        return (Boolean) Class.forName("ae2.api.networking.IManagedGridNode").getMethod("isActive").invoke(node);
    }

    private static boolean isMeProviderActive(Object meMte) throws Exception {
        return (Boolean) Class.forName("applygray.common.metatileentities.multiblock.multiblockpart.MetaTileEntityAEHostablePart")
                .getMethod("isActive").invoke(meMte);
    }

    private static void topUpEnergy(Object mte) throws Exception {
        if (mte == null) return;
        Field f = Class.forName("gregtech.api.metatileentity.TieredMetaTileEntity").getDeclaredField("energyContainer");
        f.setAccessible(true);
        Object ec = f.get(mte);
        long cap = (Long) Class.forName("gregtech.api.capability.IEnergyContainer").getMethod("getEnergyCapacity").invoke(ec);
        Class.forName("gregtech.api.capability.impl.EnergyContainerHandler").getMethod("setEnergyStored", long.class)
                .invoke(ec, cap);
    }

    private static void setMachineWorking(Object mte, boolean enabled) throws Exception {
        Object logic = Class.forName("gregtech.api.metatileentity.MetaTileEntity").getMethod("getRecipeLogic").invoke(mte);
        Class.forName("gregtech.api.capability.impl.AbstractRecipeLogic").getMethod("setWorkingEnabled", boolean.class)
                .invoke(logic, enabled);
    }

    private static int getGhostCircuit(Object mte) throws Exception {
        return (Integer) Class.forName("gregtech.api.metatileentity.SimpleMachineMetaTileEntity")
                .getMethod("getGhostCircuitConfig").invoke(mte);
    }

    private static void clearExportItems(Object mte) throws Exception {
        Object inv = Class.forName("gregtech.api.metatileentity.MetaTileEntity").getMethod("getExportItems").invoke(mte);
        Class<?> ihCls = Class.forName("net.minecraftforge.items.IItemHandler");
        int slots = (Integer) ihCls.getMethod("getSlots").invoke(inv);
        Method extract = ihCls.getMethod("extractItem", int.class, int.class, boolean.class);
        for (int i = 0; i < slots; i++) {
            extract.invoke(inv, i, 64, false);
        }
    }

    private static void clearImportItems(Object mte) throws Exception {
        Field impField = Class.forName("gregtech.api.metatileentity.MetaTileEntity").getDeclaredField("importItems");
        impField.setAccessible(true);
        Object inv = impField.get(mte);
        Class<?> ihCls = Class.forName("net.minecraftforge.items.IItemHandler");
        int slots = (Integer) ihCls.getMethod("getSlots").invoke(inv);
        Method extract = ihCls.getMethod("extractItem", int.class, int.class, boolean.class);
        for (int i = 0; i < slots; i++) {
            extract.invoke(inv, i, 64, false);
        }
    }

    private static int countExportMatching(Object mte, Object needle) throws Exception {
        Object exp = Class.forName("gregtech.api.metatileentity.MetaTileEntity").getMethod("getExportItems").invoke(mte);
        return countHandlerMatching(exp, needle);
    }

    private static int countHandlerMatching(Object handler, Object needle) throws Exception {
        Class<?> ihCls = Class.forName("net.minecraftforge.items.IItemHandler");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        int slots = (Integer) ihCls.getMethod("getSlots").invoke(handler);
        Method getSlot = ihCls.getMethod("getStackInSlot", int.class);
        Method isEmpty = stackCls.getMethod("func_190926_b");
        Method getCount = stackCls.getMethod("func_190916_E");
        String needleKey = stackKey(needle);
        int total = 0;
        for (int i = 0; i < slots; i++) {
            Object st = getSlot.invoke(handler, i);
            if (!(Boolean) isEmpty.invoke(st) && needleKey.equals(stackKey(st))) {
                total += (Integer) getCount.invoke(st);
            }
        }
        return total;
    }

    private static int countHandlerPhysicalCircuits(Object handler) throws Exception {
        Class<?> ihCls = Class.forName("net.minecraftforge.items.IItemHandler");
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        int slots = (Integer) ihCls.getMethod("getSlots").invoke(handler);
        Method getSlot = ihCls.getMethod("getStackInSlot", int.class);
        Method isEmpty = stackCls.getMethod("func_190926_b");
        Method getCount = stackCls.getMethod("func_190916_E");
        Method isCirc = Class.forName("gregtech.api.recipes.ingredients.IntCircuitIngredient")
                .getMethod("isIntegratedCircuit", stackCls);
        int total = 0;
        for (int i = 0; i < slots; i++) {
            Object st = getSlot.invoke(handler, i);
            if (!(Boolean) isEmpty.invoke(st) && (Boolean) isCirc.invoke(null, st)) {
                total += (Integer) getCount.invoke(st);
            }
        }
        return total;
    }

    private static void assertNoPhysicalCircuitInMachine(Object mte) throws Exception {
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object imp = mteCls.getDeclaredField("importItems");
        ((Field) imp).setAccessible(true);
        Object impVal = ((Field) imp).get(mte);
        Object expVal = mteCls.getMethod("getExportItems").invoke(mte);
        if (countHandlerPhysicalCircuits(impVal) != 0 || countHandlerPhysicalCircuits(expVal) != 0) {
            throw new IllegalStateException("Physical integrated circuit leaked into machine inventory!");
        }
    }

    private static void assertAssignable(String ifaceName, String implName) throws Exception {
        if (!Class.forName(ifaceName).isAssignableFrom(Class.forName(implName))) {
            throw new IllegalStateException(implName + " does not implement " + ifaceName);
        }
    }

    private static Object newItemStack(Object item, int count, int meta) throws Exception {
        return Class.forName("net.minecraft.item.ItemStack")
                .getConstructor(Class.forName("net.minecraft.item.Item"), int.class, int.class)
                .newInstance(item, count, meta);
    }

    private static Object copyStack(Object stack) throws Exception {
        return Class.forName("net.minecraft.item.ItemStack").getMethod("func_77946_l").invoke(stack);
    }

    private static String stackKey(Object stack) throws Exception {
        Class<?> stackCls = Class.forName("net.minecraft.item.ItemStack");
        Object item = stackCls.getMethod("func_77973_b").invoke(stack);
        Object rn = Class.forName("net.minecraftforge.registries.IForgeRegistryEntry").getMethod("getRegistryName").invoke(item);
        int meta = (Integer) stackCls.getMethod("func_77960_j").invoke(stack);
        return rn + "@" + meta;
    }

    private static Object defaultState(Object block) throws Exception {
        return Class.forName("net.minecraft.block.Block").getMethod("func_176223_P").invoke(block);
    }

    private static Object placeMetaTileEntity(Object world, Object pos, Object template, Object frontFacing, Object placer) throws Exception {
        Class<?> mteCls = Class.forName("gregtech.api.metatileentity.MetaTileEntity");
        Object machineBlock = mteCls.getMethod("getBlock").invoke(template);
        setBlockState(world, pos, defaultState(machineBlock));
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
        Object airState = defaultState(Class.forName("net.minecraft.init.Blocks").getField("field_150350_a").get(null));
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

    private static void openMteGui(Object mte, Object player) throws Exception {
        Class.forName("gregtech.api.mui.factory.MetaTileEntityGuiFactory")
                .getMethod("open", Class.forName("net.minecraft.entity.player.EntityPlayer"),
                        Class.forName("gregtech.api.metatileentity.MetaTileEntity"))
                .invoke(null, player, mte);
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
        LOGGER.error("GTQT_VCC_CLIENT_FAILED reason=" + reason);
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
