package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatFurnaceMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.LeadCoalCombustorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/**
 * Shared positions and probes for the heat GameTests.
 *
 * <p>The test-only {@code heat_test_space} template is a 10x8x10 void in which the source
 * 3x3x3 heat furnace is already built with the confirmed source orientation: F is the bottom
 * row, the heat input sits in the bottom-centre C, and the top row is {@code #C#}. GameTest
 * stores structure coordinates one block below the test-body position, so the stored furnace is
 * at NBT y 1..3 and the test body sees it at y 2..4. The coal combustor is stored directly below
 * the LV heat input hatch and is visible at {@link #COMBUSTOR}. Standalone parts for the
 * foundation checks live in the remaining empty area; they are separated by at least two blocks
 * so no unintended capability transfer happens.
 */
final class HeatTestRig {
    static final String TEMPLATE = "heat_test_space";

    // Test-body coordinates. These match the source FFF/CCC/#C# pattern, see the class comment.
    static final BlockPos CONTROLLER = new BlockPos(3, 3, 2);
    static final BlockPos HEAT_INPUT = new BlockPos(3, 2, 3);
    static final BlockPos ITEM_INPUT = new BlockPos(2, 3, 2);
    static final BlockPos ITEM_OUTPUT = new BlockPos(4, 3, 2);
    static final BlockPos COMBUSTOR = new BlockPos(3, 1, 3);
    /** A plain steel-solid casing that must break and restore a formed furnace. */
    static final BlockPos REMOVABLE_CASING = new BlockPos(2, 3, 4);

    static final BlockPos STANDALONE_A = new BlockPos(7, 2, 1);
    static final BlockPos STANDALONE_B = new BlockPos(7, 2, 4);
    static final BlockPos STANDALONE_C = new BlockPos(7, 2, 7);
    static final BlockPos FLOW_SOURCE = new BlockPos(1, 4, 7);
    static final BlockPos FLOW_RECEIVER = new BlockPos(1, 5, 7);

    static final long LV_HEAT_CAPACITY = 2048L;
    static final long LV_HEAT_FLOW = 640L;
    static final int LV_MAX_TEMPERATURE = 673;
    static final int ROOM_TEMPERATURE = 293;
    static final int COAL_BURN_TIME = 1600;

    private HeatTestRig() {}

    // ---------------------------------------------------------------------------------------------
    // Standalone parts
    // ---------------------------------------------------------------------------------------------

    static HeatHatchMachine placeHeatHatch(GameTestHelper helper, BlockPos pos, boolean export,
            Direction facing) {
        var definition = export ? ThermalMachines.LV_HEAT_OUTPUT_HATCH : ThermalMachines.LV_HEAT_INPUT_HATCH;
        helper.setBlock(pos, facingState(definition.getBlock(), facing));
        return heatHatch(helper, pos, export);
    }

    static HeatHatchMachine heatHatch(GameTestHelper helper, BlockPos pos, boolean export) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof HeatHatchMachine,
                "Expected a heat hatch at " + pos + " but found " + machine);
        var hatch = (HeatHatchMachine) machine;
        helper.assertTrue(hatch.isExport == export,
                "Heat hatch at " + pos + " must be " + (export ? "export" : "import") + " but reports "
                        + (hatch.isExport ? "export" : "import"));
        return hatch;
    }

    static LeadCoalCombustorMachine placeCombustor(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, facingState(ThermalMachines.LEAD_COAL_COMBUSTOR.getBlock(), Direction.NORTH));
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof LeadCoalCombustorMachine,
                "Expected the lead coal combustor at " + pos + " but found " + machine);
        return (LeadCoalCombustorMachine) machine;
    }

    private static BlockState facingState(Block block, Direction facing) {
        var state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            return state.setValue(BlockStateProperties.FACING, facing);
        }
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    facing.getAxis().isHorizontal() ? facing : Direction.NORTH);
        }
        return state;
    }

    // ---------------------------------------------------------------------------------------------
    // The prebuilt furnace in heat_test_space
    // ---------------------------------------------------------------------------------------------

    static FurnaceRig furnaceRig(GameTestHelper helper) {
        var controller = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        var expectedId = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "heat_furnace");
        helper.assertTrue(controller instanceof HeatFurnaceMachine && controller.getDefinition() != null &&
                        expectedId.equals(controller.getDefinition().getId()),
                "Expected " + expectedId + " at " + CONTROLLER + " but found " + controller +
                        (controller == null || controller.getDefinition() == null ? "" :
                                " (" + controller.getDefinition().getId() + ")"));
        var input = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(ITEM_INPUT));
        var output = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(ITEM_OUTPUT));
        helper.assertTrue(input instanceof ItemBusPartMachine,
                "Expected the furnace item input bus at " + ITEM_INPUT + " but found " + input);
        helper.assertTrue(output instanceof ItemBusPartMachine,
                "Expected the furnace item output bus at " + ITEM_OUTPUT + " but found " + output);
        var heatHatch = heatHatch(helper, HEAT_INPUT, false);
        var combustor = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(COMBUSTOR));
        helper.assertTrue(combustor instanceof LeadCoalCombustorMachine,
                "Expected the prebuilt coal combustor at " + COMBUSTOR + " but found " + combustor);
        return new FurnaceRig((HeatFurnaceMachine) controller, heatHatch,
                (ItemBusPartMachine) input, (ItemBusPartMachine) output,
                (LeadCoalCombustorMachine) combustor);
    }

    record FurnaceRig(HeatFurnaceMachine machine, HeatHatchMachine heatInput,
            ItemBusPartMachine inputBus, ItemBusPartMachine outputBus,
            LeadCoalCombustorMachine combustor) {

        HeatContainer heat() {
            return heatInput.getHeatContainer();
        }

        HeatBank bank() {
            return machine.getHeatBank();
        }

        IItemHandlerModifiable input() {
            return inputBus.getInventory();
        }

        IItemHandlerModifiable output() {
            return outputBus.getInventory();
        }

        RecipeLogic logic() {
            return machine.getRecipeLogic();
        }

        GameTestSequence awaitFormed(GameTestHelper helper) {
            return helper.startSequence().thenWaitUntil(() -> helper.assertTrue(machine.isFormed(),
                    "Waiting for the heat furnace; " + HeatTestRig.describe(helper, this)));
        }

        /** Fixture heat for furnace-only cases. The real combustor->hatch chain never calls this. */
        void setFixtureHeat(long heat, int kelvin) {
            var container = heat();
            container.changeHeat(heat - container.getHeatStored());
            container.setTemperature(kelvin);
        }

        void drainFixtureHeat() {
            var container = heat();
            if (container.getHeatStored() != 0) container.changeHeat(-container.getHeatStored());
            container.setTemperature(ROOM_TEMPERATURE);
        }

        void topUpFixtureHeat() {
            if (bank().getHeatStored() < LV_HEAT_CAPACITY / 2) {
                setFixtureHeat(LV_HEAT_CAPACITY, LV_MAX_TEMPERATURE);
            }
        }

        void load(ItemStack stack) {
            var remainder = input().insertItem(0, stack, false);
            if (!remainder.isEmpty()) {
                throw new AssertionError("Furnace input bus did not accept " + stack + ", remainder " + remainder);
            }
        }

        String describe(GameTestHelper helper) {
            return HeatTestRig.describe(helper, this);
        }
    }

    static String describe(GameTestHelper helper, FurnaceRig rig) {
        var logic = rig.logic();
        var last = logic.getLastRecipe();
        var origin = logic.getLastOriginRecipe();
        return "furnace=" + (rig.machine().isFormed() ? "formed" : "invalid") +
                " patternError=" + rig.machine().getMultiblockState().error +
                " bankHU=" + rig.bank().getHeatStored() + "/" + rig.bank().getHeatCapacity() +
                " bankT=" + rig.bank().getTemperature() + "K" +
                " hatchHU=" + rig.heat().getHeatStored() + " hatchT=" + rig.heat().getTemperature() + "K" +
                " logic=" + logic.getStatus() + " progress=" + logic.getProgress() +
                "/" + logic.getDuration() +
                " recipe=" + (last == null ? "none" : last.id) +
                " parallels=" + (last == null ? "-" : last.parallels) +
                " origin=" + (origin == null ? "none" : origin.id) +
                " input=" + summary(rig.input()) + " output=" + summary(rig.output()) +
                " gameTime=" + helper.getLevel().getGameTime();
    }

    static String describe(LeadCoalCombustorMachine machine) {
        return describe((dev.stellarquantum.steam.HeatSourceMachine) machine);
    }

    /** Generic source diagnostics; added for the six expanded source families. */
    static String describe(dev.stellarquantum.steam.HeatSourceMachine machine) {
        var heat = machine.getHeatContainer();
        var profile = machine.getProfile();
        String fuel = "";
        if (machine instanceof dev.stellarquantum.steam.CoalCombustorMachine coal) {
            fuel = " input=" + summary(coal.importItems) + " ash=" + summary(coal.exportItems);
        } else if (machine instanceof dev.stellarquantum.steam.LavaCombustorMachine lava) {
            fuel = " tank=" + lava.fuelTank.getFluidInTank(0).getAmount() + "/" +
                    lava.fuelTank.getTankCapacity(0) + " input=" + summary(lava.importItems) +
                    " out=" + summary(lava.exportItems);
        }
        return "source=" + profile.kind() + "/" + profile.tier() + (profile.dense() ? "/dense" : "/ordinary") +
                " sourceHU=" + heat.getHeatStored() + "/" + heat.getHeatCapacity() +
                " sourceT=" + heat.getTemperature() + "K" +
                " burning=" + machine.isBurning() +
                " fuelLeft=" + machine.getFuelBurnTimeLeft() + "/" + machine.getFuelMaxBurnTime() +
                " cooldown=" + machine.getCooldownTicks() + fuel;
    }

    static String describe(HeatHatchMachine hatch) {
        var heat = hatch.getHeatContainer();
        return (hatch.isExport ? "export" : "import") + " hatchHU=" + heat.getHeatStored() +
                "/" + heat.getHeatCapacity() + " hatchT=" + heat.getTemperature() + "K" +
                " in=" + heat.getMaxInputHeatFlow() + " out=" + heat.getMaxOutputHeatFlow();
    }

    // ---------------------------------------------------------------------------------------------
    // Item helpers
    // ---------------------------------------------------------------------------------------------

    static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    static int totalCount(IItemHandler inventory) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) total += inventory.getStackInSlot(slot).getCount();
        return total;
    }

    static void fillOutputBacking(IItemHandlerModifiable output, Item item) {
        // Output buses reject external insertion by design; fill their backing slots directly.
        for (int slot = 0; slot < output.getSlots(); slot++) {
            output.setStackInSlot(slot, new ItemStack(item, output.getSlotLimit(slot)));
        }
    }

    static void clearOutput(IItemHandlerModifiable output) {
        for (int slot = 0; slot < output.getSlots(); slot++) output.setStackInSlot(slot, ItemStack.EMPTY);
    }

    static ItemStack takeOutput(IItemHandlerModifiable output, Item item, int amount) {
        var result = ItemStack.EMPTY;
        for (int slot = 0; slot < output.getSlots() && result.getCount() < amount; slot++) {
            var stack = output.getStackInSlot(slot).copy();
            if (!stack.is(item)) continue;
            int take = Math.min(amount - result.getCount(), stack.getCount());
            result = result.isEmpty() ? stack.copyWithCount(take) : grow(result, stack, take);
            output.setStackInSlot(slot, stack.copyWithCount(stack.getCount() - take));
        }
        return result;
    }

    private static ItemStack grow(ItemStack result, ItemStack source, int amount) {
        result.grow(amount);
        return result;
    }

    static String summary(IItemHandler inventory) {
        var builder = new StringBuilder("[");
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            if (builder.length() > 1) builder.append(", ");
            builder.append(stack.getCount()).append('x').append(stack.getItem());
        }
        return builder.append(']').toString();
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe helpers
    // ---------------------------------------------------------------------------------------------

    /** GTM's loaded furnace recipe as seen by the machine before the thermal modifier ran. */
    static GTRecipe loadedRecipe(GameTestHelper helper, FurnaceRig rig) {
        var origin = rig.logic().getLastOriginRecipe();
        helper.assertTrue(origin != null, "The furnace did not expose a loaded origin recipe; " +
                rig.describe(helper));
        return origin;
    }

    static long heatInputOf(GTRecipe recipe) {
        long total = 0;
        for (Content content : recipe.getTickInputContents(dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP)) {
            total += dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP.of(content.content);
        }
        return total;
    }

    static TemperatureCondition temperatureCondition(GTRecipe recipe) {
        for (var condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition heat) return heat;
        }
        return null;
    }

    static void assertThermalRecipe(GameTestHelper helper, FurnaceRig rig, GTRecipe origin, GTRecipe modified) {
        helper.assertTrue(origin != null, "Missing loaded native furnace recipe; " + rig.describe(helper));
        helper.assertTrue(origin.getInputEUt().getTotalEU() > 0 ||
                        origin.tickInputs.containsKey(EURecipeCapability.CAP),
                "The loaded native furnace recipe must still consume EU before the modifier; " +
                        rig.describe(helper));
        helper.assertFalse(modified.tickInputs.containsKey(EURecipeCapability.CAP),
                "The applied thermal recipe must not contain an EU tick input; " + rig.describe(helper));
        helper.assertTrue(modified.getInputEUt().isEmpty(),
                "The applied thermal recipe must report no input EU; " + rig.describe(helper));
        long heat = heatInputOf(modified);
        helper.assertTrue(heat > 0, "The applied thermal recipe must consume HU per tick, found " + heat +
                "; " + rig.describe(helper));
        var condition = temperatureCondition(modified);
        helper.assertTrue(condition != null,
                "The applied thermal recipe must carry a TemperatureCondition; " + rig.describe(helper));
        helper.assertTrue(condition.getMinKelvin() > 0,
                "The TemperatureCondition must require a positive kelvin value, found " +
                        condition.getMinKelvin() + "; " + rig.describe(helper));
        helper.assertTrue(modified.data != origin.data,
                "The thermal modifier must copy the recipe data instead of aliasing the native recipe; " +
                        rig.describe(helper));
        // The native recipe object must stay untouched for the recipe manager and other consumers.
        helper.assertTrue(origin.tickInputs.containsKey(EURecipeCapability.CAP),
                "The native furnace recipe must keep its EU tick input after the modifier; " +
                        rig.describe(helper));
        helper.assertTrue(RecipeHelper.getInputContents(origin, ItemRecipeCapability.CAP).stream()
                        .anyMatch(content -> content.test(new ItemStack(net.minecraft.world.item.Items.COBBLESTONE))),
                "The native furnace recipe must still consume cobblestone; " + rig.describe(helper));
        helper.assertTrue(RecipeHelper.getOutputContents(origin, ItemRecipeCapability.CAP).stream()
                        .anyMatch(content -> content.test(new ItemStack(net.minecraft.world.item.Items.STONE))),
                "The native furnace recipe must still produce stone; " + rig.describe(helper));
    }

}
