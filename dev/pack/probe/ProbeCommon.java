package gtqtprobe;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import javax.imageio.ImageIO;

import gregtech.api.capability.IControllable;
import gregtech.api.capability.IEnergyContainer;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidTank;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class ProbeCommon {
    private static final Logger LOGGER = LogManager.getLogger("gtqtprobe");
    private static final String FACING = "net.minecraft.util.EnumFacing";
    private static final String POS = "net.minecraft.util.math.BlockPos";
    private static final String STACK = "net.minecraft.item.ItemStack";
    private static final String HOLDER = "gregtech.api.metatileentity.interfaces.IGregTechTileEntity";
    private static final String MTE = "gregtech.api.metatileentity.MetaTileEntity";

    private ProbeCommon() {}

    public static FluidStack readFluid(IFluidTank tank) {
        FluidStack fluid = tank.getFluid();
        return fluid == null ? null : fluid.copy();
    }

    public static void setTankFluid(IFluidTank tank, FluidStack fluid) {
        if (fluid != null && (fluid.amount <= 0 || fluid.amount > tank.getCapacity())) {
            throw new IllegalArgumentException("Invalid tank amount " + fluid.amount);
        }
        // The supplied stack can be the tank's own live stack, which drain may mutate.
        FluidStack expected = fluid == null ? null : fluid.copy();
        tank.drain(Integer.MAX_VALUE, true);
        if (tank.getFluidAmount() != 0) {
            throw new IllegalStateException("Fixture tank refused to drain");
        }
        if (expected != null && (tank.fill(expected.copy(), true) != expected.amount
                || !expected.isFluidStackIdentical(tank.getFluid()))) {
            throw new IllegalStateException("Fixture tank did not accept " + expected.amount + " mB");
        }
    }

    public static void setWorkingEnabled(IControllable target, boolean enabled) {
        target.setWorkingEnabled(enabled);
    }

    public static long getEnergyStored(IEnergyContainer container) {
        return container.getEnergyStored();
    }

    public static Object[] enumFacings() throws ClassNotFoundException {
        return Class.forName(FACING).getEnumConstants();
    }

    public static Object newBlockPos(int x, int y, int z) throws ReflectiveOperationException {
        return Class.forName(POS).getConstructor(int.class, int.class, int.class).newInstance(x, y, z);
    }

    public static Object offset(Object pos, Object facing) throws ReflectiveOperationException {
        return Class.forName(POS).getMethod("func_177972_a", Class.forName(FACING)).invoke(pos, facing);
    }

    public static Object getTileEntity(Object world, Object pos) throws ReflectiveOperationException {
        return Class.forName("net.minecraft.world.World").getMethod("func_175625_s", Class.forName(POS))
                .invoke(world, pos);
    }

    public static Object getMetaTileEntity(Object holder) throws ReflectiveOperationException {
        return Class.forName(HOLDER).getMethod("getMetaTileEntity").invoke(holder);
    }

    public static boolean isEmptyStack(Object stack) throws ReflectiveOperationException {
        return stack == null || (Boolean) Class.forName(STACK).getMethod("func_190926_b").invoke(stack);
    }

    public static Object copyItemStack(Object stack, int count) throws ReflectiveOperationException {
        Class<?> type = Class.forName(STACK);
        if (isEmptyStack(stack) || count <= 0 || count > (Integer) type.getMethod("func_77976_d").invoke(stack)) {
            throw new IllegalArgumentException("Invalid fixture stack or count " + count);
        }
        Object copy = type.getMethod("func_77946_l").invoke(stack);
        type.getMethod("func_190920_e", int.class).invoke(copy, count);
        return copy;
    }

    public static void replaceWithAutoMaintenance(Object world, Object controller) throws ReflectiveOperationException {
        Class<?> base = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockControllerBase");
        Class<?> ability = Class.forName("gregtech.api.metatileentity.multiblock.MultiblockAbility");
        Object key = ability.getField("MAINTENANCE_HATCH").get(null);
        Method getAbilities = base.getMethod("getAbilities", ability);
        Collection<?> hatches = (Collection<?>) getAbilities.invoke(controller, key);
        Object auto = Class.forName("gregtech.common.metatileentities.MetaTileEntities")
                .getField("AUTO_MAINTENANCE_HATCH").get(null);
        Class<?> mte = Class.forName(MTE);
        Method replace = Class.forName(HOLDER).getMethod("setMetaTileEntity", mte);
        // Replacing the first part invalidates the controller and clears its ability owner map.
        List<Object> owners = new ArrayList<>();
        for (Object hatch : hatches) {
            Object owner = mte.isInstance(hatch) ? hatch : base.getMethod("getAbilityOwner", Object.class)
                    .invoke(controller, hatch);
            if (owner == null) throw new IllegalStateException("Maintenance ability has no owner");
            owners.add(owner);
        }
        for (Object owner : owners) {
            if (auto.getClass().isInstance(owner)) continue;
            Object pos = mte.getMethod("getPos").invoke(owner);
            Object holder = getTileEntity(world, pos);
            if (holder == null || getMetaTileEntity(holder) != owner) {
                throw new IllegalStateException("Stale maintenance owner at " + pos);
            }
            Object front = mte.getMethod("getFrontFacing").invoke(owner);
            Object replacement = replace.invoke(holder, auto);
            mte.getMethod("setFrontFacing", Class.forName(FACING)).invoke(replacement, front);
        }
        base.getMethod("checkStructurePattern").invoke(controller);
        if (!(Boolean) base.getMethod("isStructureFormed").invoke(controller)) {
            throw new IllegalStateException("Structure unformed after auto-maintenance replacement");
        }
        Collection<?> updated = (Collection<?>) getAbilities.invoke(controller, key);
        if (updated.size() != owners.size() || !updated.stream().allMatch(auto.getClass()::isInstance)) {
            throw new IllegalStateException("Maintenance abilities did not refresh after replacement");
        }
    }

    @FunctionalInterface
    public interface ProbePredicate {
        boolean test(Object value) throws Exception;
    }

    public static Object findLiveRecipe(Object recipeMap, ProbePredicate accepts) throws Exception {
        Collection<?> recipes = (Collection<?>) Class.forName("gregtech.api.recipes.RecipeMap")
                .getMethod("getRecipeList").invoke(recipeMap);
        for (Object recipe : recipes) {
            if (accepts.test(recipe)) return recipe;
        }
        throw new IllegalStateException("No suitable live recipe in " + recipeMap + " (" + recipes.size() + " entries)");
    }

    public static void setMultiblockOverclockTier(Object controller, int tier) throws ReflectiveOperationException {
        Object logic = Class.forName("gregtech.api.metatileentity.multiblock.RecipeMapMultiblockController")
                .getMethod("getRecipeMapWorkable").invoke(controller);
        Class<?> type = Class.forName("gregtech.api.capability.impl.MultiblockRecipeLogic");
        type.getMethod("setUserOverclockTier", int.class).invoke(logic, tier);
        int effective = (Integer) type.getMethod("getEffectiveOverclockTier").invoke(logic);
        if (effective != tier) {
            throw new IllegalStateException("Expected OC tier " + tier + ", effective tier " + effective);
        }
    }

    public static boolean pollCondition(String label, int elapsedTicks, int timeoutTicks, Callable<Boolean> condition)
            throws Exception {
        if (elapsedTicks < 0 || timeoutTicks < 0) throw new IllegalArgumentException("Negative tick count");
        if (elapsedTicks <= timeoutTicks && condition.call()) return true;
        if (elapsedTicks >= timeoutTicks) {
            throw new IllegalStateException(label + " timed out after " + timeoutTicks + " ticks");
        }
        return false;
    }

    @FunctionalInterface
    public interface RigCheck {
        void run() throws Exception;
    }

    public static final class RigFailureCollector {
        private final Map<String, Throwable> failures = new LinkedHashMap<>();

        public boolean run(String rig, RigCheck check) {
            if (failures.containsKey(rig)) return false;
            try {
                check.run();
                return true;
            } catch (Exception | AssertionError failure) {
                failures.put(rig, failure);
                LOGGER.error("Rig failed: " + rig, failure);
                return false;
            }
        }

        public boolean failed(String rig) {
            return failures.containsKey(rig);
        }

        public void throwIfFailed() {
            if (failures.isEmpty()) return;
            IllegalStateException combined = new IllegalStateException("Failed rigs: " + failures);
            for (Throwable failure : failures.values()) combined.addSuppressed(failure);
            throw combined;
        }
    }

    // Client MTE fields can be stale, so read the synchronized panel value.
    public static Object syncedValue(Object screen, String key) throws ReflectiveOperationException {
        Object manager = Class.forName("com.cleanroommc.modularui.screen.ModularScreen")
                .getMethod("getSyncManager").invoke(screen);
        Object panel = Class.forName("com.cleanroommc.modularui.value.sync.ModularSyncManager")
                .getMethod("getMainPSM").invoke(manager);
        Object handler = Class.forName("com.cleanroommc.modularui.value.sync.PanelSyncManager")
                .getMethod("findSyncHandlerNullable", String.class, int.class)
                .invoke(panel, key, 0);
        if (handler == null) throw new IllegalStateException("Missing panel sync value " + key);
        return Class.forName("com.cleanroommc.modularui.api.value.IValue").getMethod("getValue").invoke(handler);
    }

    public static boolean captureGuiScreenshot(String prefix, File file, Object expectedPos, ProbePredicate check) {
        try {
            Class<?> minecraft = Class.forName("net.minecraft.client.Minecraft");
            Object mc = minecraft.getMethod("func_71410_x").invoke(null);
            Object gui = minecraft.getField("field_71462_r").get(mc);
            Class<?> mui = Class.forName("com.cleanroommc.modularui.api.IMuiScreen");
            if (!mui.isInstance(gui)) throw new IllegalStateException("Expected an open MUI screen");
            Object screen = mui.getMethod("getScreen").invoke(gui);
            Object actualPos = null;
            if (expectedPos != null) {
                Object container = Class.forName("com.cleanroommc.modularui.screen.ModularScreen")
                        .getMethod("getContainer").invoke(screen);
                Object data = Class.forName("com.cleanroommc.modularui.screen.ModularContainer")
                        .getMethod("getGuiData").invoke(container);
                actualPos = Class.forName("com.cleanroommc.modularui.factory.PosGuiData")
                        .getMethod("getBlockPos").invoke(data);
                if (!Class.forName(POS).isInstance(expectedPos) || !expectedPos.equals(actualPos)) {
                    throw new IllegalStateException("Expected GUI at " + expectedPos + ", got " + actualPos);
                }
            }
            if (check != null && !check.test(screen)) {
                throw new IllegalStateException("GUI state mismatch at " + actualPos);
            }
            int width = minecraft.getField("field_71443_c").getInt(mc);
            int height = minecraft.getField("field_71440_d").getInt(mc);
            Object fbo = minecraft.getMethod("func_147110_a").invoke(mc);
            BufferedImage image = (BufferedImage) Class.forName("net.minecraft.util.ScreenShotHelper")
                    .getMethod("func_186719_a", int.class, int.class, Class.forName("net.minecraft.client.shader.Framebuffer"))
                    .invoke(null, width, height, fbo);
            Set<Integer> colors = new HashSet<>();
            for (int y = 0; y < height; y += Math.max(1, height / 64)) {
                for (int x = 0; x < width; x += Math.max(1, width / 64)) {
                    colors.add(image.getRGB(x, y) & 0xffffff);
                }
            }
            if (colors.size() < 16) throw new IllegalStateException("Blank framebuffer at " + actualPos);
            if (!ImageIO.write(image, "png", file) || file.length() < 1024L) {
                throw new IOException("Invalid screenshot " + file);
            }
            LOGGER.info(prefix + "_SCREENSHOT_OK file=" + file.getName() + " width=" + width
                    + " height=" + height + " pos=" + actualPos);
            return true;
        } catch (Exception | AssertionError | LinkageError failure) {
            LOGGER.error(prefix + "_SCREENSHOT_FAILED file=" + file + " error=" + failure, failure);
            return false;
        }
    }
}
