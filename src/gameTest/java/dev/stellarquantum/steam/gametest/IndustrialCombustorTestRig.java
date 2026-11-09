package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.IndustrialCombustorMachine;
import dev.stellarquantum.steam.IndustrialCombustorProfile;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Programmatic fixtures of the six 1.9 industrial combustors.
 *
 * <p>The structures are the audited 1.9 {@code DeclarativePatternBuilder} patterns, kept in the
 * same row/aisle order as the already ported primitive combustor rig. GTM's
 * {@code FactoryBlockPattern.start()} basis makes the controller anchor the pattern at
 * {@code (centerChar, centerRow, centerAisle)} and maps a pattern cell
 * {@code (char, row, aisle)} to
 * {@code controller.offset(centerChar - char, row - centerRow, centerAisle - aisle)}. That is the
 * exact mapping {@code PrimitiveThermalRig} already uses for its source patterns.</p>
 *
 * <p>Nothing in this rig writes HU or temperature: the only fixture that ever touches a heat
 * container is {@link Rig#fixtureTemperature(int)} (and the explicit HU capacity guard in the
 * delivery test), and every caller labels the fixture in the failure message. Real fuels are
 * always read from the live recipe manager and loaded into the real hatch blocks.</p>
 */
final class IndustrialCombustorTestRig {

    static final String TEMPLATE = "coal_workshop_33";
    static final int ROOM_TEMPERATURE = 293;
    /** Output hatch used by the general fuel tests: big capacity, 1673 K ceiling. */
    static final int LEDGER_HATCH_TIER = GTValues.LuV;
    /** Input hatch tier with enough tank capacity for the exact {@code amount*100} fluid drains. */
    static final int FLUID_HATCH_TIER = GTValues.EV;
    /** Input bus tier with enough slots for the multi-coal warm-up cases. */
    static final int ITEM_BUS_TIER = GTValues.EV;
    /** Output hatch used by the delivery test: capped exactly at the BRONZE 1073 K profile. */
    static final int DELIVERY_OUTPUT_HATCH_TIER = GTValues.HV;
    /** Source UI throttle floor: the slider and text field clamp to 20 %. */
    static final int MIN_THROTTLE = 20;
    /** Source UI throttle ceiling. */
    static final int MAX_THROTTLE = 100;
    /** Source default throttle. */
    static final int DEFAULT_THROTTLE = 100;

    /**
     * 1.9 {@code MetaTileEntityLargeCombustor}: C casing (1..2 fluid, 1..2 item, 1..6 heat),
     * X firebox, P pipe, S controller at char 3 / row 1 / aisle 2 (the front slice). Because the
     * controller anchor is that {@code S}, a pattern cell {@code (char, row, aisle)} maps to
     * {@code controller.offset(3 - char, row - 1, 2 - aisle)}.
     */
    private static final String[][] LARGE_PATTERN = {
            { "XXXXX", "CCCCC", " CCC ", "   C ", "   C ", "   C " },
            { "XCCCX", "CPPPC", "P  &P", "PPC C", "  C C", "  C C" },
            { "XXXXX", "CCCSC", " CCC ", "   C ", "   C ", "   C " }
    };
    private static final BlockPos LARGE_CENTER = new BlockPos(3, 1, 2);

    /**
     * 1.9 {@code MetaTileEntityCombustionCombustor}: C casing, F firebox, P pipe, A engine
     * intake, I fluid input, O output heat, M muffler, S controller at char 1 / row 1 / aisle 2.
     * A pattern cell {@code (char, row, aisle)} maps to
     * {@code controller.offset(1 - char, row - 1, 2 - aisle)}. The M row is a muffler-only
     * predicate, so all five muffler cells are part of a valid shell.
     */
    private static final String[][] COMBUSTION_PATTERN = {
            { "CCCFFFFFC", "CCCOOOOOC", "CCCAAAAAC" },
            { "CCCCCCCCC", "CPPPPPPCC", "CCCMMMMMC" },
            { "CCCFFFFFC", "CSCIIIIIC", "CCCAAAAAC" }
    };
    private static final BlockPos COMBUSTION_CENTER = new BlockPos(1, 1, 2);

    // Casing cells that may legally host the source hatches (all are C in the pattern rows).
    // Large basis: cell(char, row, aisle) = controller.offset(3 - char, row - 1, 2 - aisle).
    static final BlockPos LARGE_HEAT = new BlockPos(3, 0, 1); // char0 row1 aisle1
    static final BlockPos LARGE_HEAT_BACK = new BlockPos(3, 0, 2); // char0 row1 aisle0
    static final BlockPos LARGE_HEAT_FRONT = new BlockPos(3, 0, 0); // char0 row1 aisle2
    static final BlockPos LARGE_FLUID_A = new BlockPos(-1, 0, 1); // char4 row1 aisle1
    static final BlockPos LARGE_FLUID_B = new BlockPos(-1, 2, 1); // char4 row3 aisle1
    static final BlockPos LARGE_ITEM_A = new BlockPos(-1, 0, 2); // char4 row1 aisle0
    static final BlockPos LARGE_ITEM_B = new BlockPos(-1, 0, 0); // char4 row1 aisle2

    // Fuel-engine basis: cell(char, row, aisle) = controller.offset(1 - char, row - 1, 2 - aisle).
    // The O heat cells are on pattern row 1, i.e. offset y = 0 from the row-1 controller.
    static final BlockPos COMBUSTION_HEAT = new BlockPos(-2, 0, 2); // O char3 row1 aisle0
    static final BlockPos COMBUSTION_HEAT_2 = new BlockPos(-3, 0, 2); // O char4 row1 aisle0
    static final BlockPos COMBUSTION_FLUID_A = new BlockPos(-2, 0, 0); // I char3 row1 aisle2
    static final BlockPos COMBUSTION_FLUID_B = new BlockPos(-3, 0, 0); // I char4 row1 aisle2
    // The M predicate is muffler-only, so a valid fuel engine must build all five muffler cells.
    // A deliberately failing fixture may pass an explicit subset to the override build method.
    static final BlockPos COMBUSTION_MUFFLER = new BlockPos(-2, 1, 1); // M char3 row2 aisle1
    static final BlockPos COMBUSTION_MUFFLER_2 = new BlockPos(-3, 1, 1); // M char4 row2 aisle1
    static final BlockPos COMBUSTION_MUFFLER_3 = new BlockPos(-4, 1, 1); // M char5 row2 aisle1
    static final BlockPos COMBUSTION_MUFFLER_4 = new BlockPos(-5, 1, 1); // M char6 row2 aisle1
    static final BlockPos COMBUSTION_MUFFLER_5 = new BlockPos(-6, 1, 1); // M char7 row2 aisle1
    static final List<BlockPos> COMBUSTION_MUFFLERS = List.of(
            COMBUSTION_MUFFLER, COMBUSTION_MUFFLER_2, COMBUSTION_MUFFLER_3,
            COMBUSTION_MUFFLER_4, COMBUSTION_MUFFLER_5);

    private IndustrialCombustorTestRig() {}

    // ---------------------------------------------------------------------------------------------
    // Ids / definitions
    // ---------------------------------------------------------------------------------------------

    static String registryPath(IndustrialCombustorProfile profile) {
        return switch (profile) {
            case BRONZE -> "large_bronze_combustor";
            case STEEL -> "large_steel_combustor";
            case TITANIUM -> "large_titanium_combustor";
            case TUNGSTENSTEEL -> "large_tungstensteel_combustor";
            case COMBUSTION -> "combustion_combustor";
            case EXTREME_COMBUSTION -> "extreme_combustion_combustor";
        };
    }

    static MultiblockMachineDefinition definition(GameTestHelper helper, IndustrialCombustorProfile profile) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID,
                registryPath(profile));
        var definition = GTRegistries.MACHINES.get(id);
        helper.assertTrue(definition instanceof MultiblockMachineDefinition,
                "The industrial combustor must be registered as a multiblock at " + id +
                        ", found " + definition);
        return (MultiblockMachineDefinition) definition;
    }

    static IndustrialCombustorMachine machine(GameTestHelper helper, BlockPos controller) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(controller));
        helper.assertTrue(machine instanceof IndustrialCombustorMachine,
                "Expected an industrial combustor at " + controller + ", found " + machine);
        return (IndustrialCombustorMachine) machine;
    }

    // ---------------------------------------------------------------------------------------------
    // Building
    // ---------------------------------------------------------------------------------------------

    static Rig buildLarge(GameTestHelper helper, IndustrialCombustorProfile profile, BlockPos controller) {
        return buildLarge(helper, profile, controller,
                List.of(LARGE_HEAT), List.of(LARGE_FLUID_A, LARGE_FLUID_B),
                List.of(LARGE_ITEM_A, LARGE_ITEM_B), null);
    }

    static Rig buildLarge(GameTestHelper helper, IndustrialCombustorProfile profile, BlockPos controller,
                          List<BlockPos> heatPorts, List<BlockPos> fluidPorts, List<BlockPos> itemPorts) {
        return buildLarge(helper, profile, controller, heatPorts, fluidPorts, itemPorts, null);
    }

    /**
     * @param fireboxOverride when non-null every firebox cell is replaced by this block; used for
     *                        the deliberately invalid structure case.
     */
    static Rig buildLarge(GameTestHelper helper, IndustrialCombustorProfile profile, BlockPos controller,
                          List<BlockPos> heatPorts, List<BlockPos> fluidPorts, List<BlockPos> itemPorts,
                          Block fireboxOverride) {
        Block casing = profile.casing();
        Block firebox = fireboxOverride != null ? fireboxOverride : profile.firebox();
        Block pipe = profile.pipe();
        Block controllerBlock = definition(helper, profile).getBlock();
        for (int aisle = 0; aisle < LARGE_PATTERN.length; aisle++) {
            for (int row = 0; row < LARGE_PATTERN[aisle].length; row++) {
                for (int character = 0; character < LARGE_PATTERN[aisle][row].length(); character++) {
                    char symbol = LARGE_PATTERN[aisle][row].charAt(character);
                    BlockPos pos = cell(controller, LARGE_CENTER, character, row, aisle);
                    switch (symbol) {
                        case 'S' -> helper.setBlock(pos, facing(controllerBlock, Direction.NORTH));
                        case 'C' -> helper.setBlock(pos, casing.defaultBlockState());
                        case 'X' -> helper.setBlock(pos, firebox.defaultBlockState());
                        case 'P' -> helper.setBlock(pos, pipe.defaultBlockState());
                        case ' ', '&' -> helper.setBlock(pos, Blocks.AIR.defaultBlockState());
                        default -> throw new IllegalStateException("Unknown large-combustor symbol " + symbol);
                    }
                }
            }
        }
        for (BlockPos port : heatPorts) {
            helper.setBlock(controller.offset(port), facing(
                    ThermalMachines.HEAT_OUTPUT_HATCH[LEDGER_HATCH_TIER].getBlock(), Direction.EAST));
        }
        for (BlockPos port : fluidPorts) {
            helper.setBlock(controller.offset(port), facing(
                    GTMachines.FLUID_IMPORT_HATCH[FLUID_HATCH_TIER].getBlock(), Direction.WEST));
        }
        for (BlockPos port : itemPorts) {
            helper.setBlock(controller.offset(port), facing(
                    GTMachines.ITEM_IMPORT_BUS[ITEM_BUS_TIER].getBlock(), Direction.WEST));
        }
        return new Rig(helper, profile, controller, heatPorts, fluidPorts, itemPorts, List.of());
    }

    static Rig buildCombustion(GameTestHelper helper, IndustrialCombustorProfile profile,
                               BlockPos controller) {
        return buildCombustion(helper, profile, controller,
                List.of(COMBUSTION_HEAT), List.of(COMBUSTION_FLUID_A, COMBUSTION_FLUID_B),
                COMBUSTION_MUFFLERS, null);
    }

    static Rig buildCombustion(GameTestHelper helper, IndustrialCombustorProfile profile,
                               BlockPos controller, List<BlockPos> heatPorts,
                               List<BlockPos> fluidPorts, List<BlockPos> mufflerPorts,
                               Block casingOverride) {
        Block casing = casingOverride != null ? casingOverride : profile.casing();
        Block firebox = profile.firebox();
        Block pipe = profile.pipe();
        Block intake = profile.intake();
        Block controllerBlock = definition(helper, profile).getBlock();
        for (int aisle = 0; aisle < COMBUSTION_PATTERN.length; aisle++) {
            for (int row = 0; row < COMBUSTION_PATTERN[aisle].length; row++) {
                for (int character = 0; character < COMBUSTION_PATTERN[aisle][row].length(); character++) {
                    char symbol = COMBUSTION_PATTERN[aisle][row].charAt(character);
                    BlockPos pos = cell(controller, COMBUSTION_CENTER, character, row, aisle);
                    switch (symbol) {
                        case 'S' -> helper.setBlock(pos, facing(controllerBlock, Direction.NORTH));
                        case 'C' -> helper.setBlock(pos, casing.defaultBlockState());
                        case 'F' -> helper.setBlock(pos, firebox.defaultBlockState());
                        case 'P' -> helper.setBlock(pos, pipe.defaultBlockState());
                        case 'A' -> helper.setBlock(pos, intake.defaultBlockState());
                        case 'I', 'O', 'M' -> helper.setBlock(pos, casing.defaultBlockState());
                        default -> throw new IllegalStateException("Unknown combustion symbol " + symbol);
                    }
                }
            }
        }
        for (BlockPos port : heatPorts) {
            helper.setBlock(controller.offset(port), facing(
                    ThermalMachines.HEAT_OUTPUT_HATCH[LEDGER_HATCH_TIER].getBlock(), Direction.SOUTH));
        }
        for (BlockPos port : fluidPorts) {
            helper.setBlock(controller.offset(port), facing(
                    GTMachines.FLUID_IMPORT_HATCH[FLUID_HATCH_TIER].getBlock(), Direction.NORTH));
        }
        for (BlockPos port : mufflerPorts) {
            helper.setBlock(controller.offset(port), facing(
                    GTMachines.MUFFLER_HATCH[GTValues.LV].getBlock(), Direction.UP));
        }
        return new Rig(helper, profile, controller, heatPorts, fluidPorts, List.of(), mufflerPorts);
    }

    private static BlockPos cell(BlockPos controller, BlockPos center, int character, int row, int aisle) {
        return controller.offset(center.getX() - character, row - center.getY(),
                center.getZ() - aisle);
    }

    static BlockState facing(Block block, Direction front) {
        BlockState state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            return state.setValue(BlockStateProperties.FACING, front);
        }
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    front.getAxis().isHorizontal() ? front : Direction.NORTH);
        }
        return state;
    }

    // ---------------------------------------------------------------------------------------------
    // Fuel helpers
    // ---------------------------------------------------------------------------------------------

    record Fuel(GTRecipe recipe, FluidStack input) {}

    /** First real fuel recipe with a non-empty fluid input and a positive EU output. */
    static Fuel findFuel(GameTestHelper helper, GTRecipeType type) {
        for (GTRecipe recipe : helper.getLevel().getRecipeManager().getAllRecipesFor(type)) {
            if (recipe.getOutputEUt().getTotalEU() <= 0L) continue;
            for (FluidIngredient ingredient : RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP)) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty()) return new Fuel(recipe, stack.copy());
                }
            }
        }
        return null;
    }

    static FluidStack withAmount(FluidStack stack, int amount) {
        FluidStack copy = stack.copy();
        copy.setAmount(amount);
        return copy;
    }

    static int solidRawDuration(ItemStack fuel) {
        return ForgeHooks.getBurnTime(fuel, RecipeType.SMELTING) / 8;
    }

    static int expectedSolidDuration(IndustrialCombustorProfile profile, ItemStack fuel) {
        return profile.runtimeBoost(solidRawDuration(fuel));
    }

    /**
     * Source gas-turbine and fuel-engine burn-time base:
     * {@code |EU/t| * duration / 8 / 2}, before {@code runtimeBoost}.
     */
    static long engineFuelRawDuration(Fuel fuel) {
        return Math.abs(fuel.recipe().getOutputEUt().getTotalEU()) *
                (long) fuel.recipe().duration / 8L / 2L;
    }

    /**
     * Source large-family fallback (the addon industrial semi-fluid map burned by the four large
     * combustors only) base: {@code |EU/t| * duration / 8 * 2}, before {@code runtimeBoost}.
     */
    static long denseFuelRawDuration(Fuel fuel) {
        return Math.abs(fuel.recipe().getOutputEUt().getTotalEU()) *
                (long) fuel.recipe().duration / 8L * 2L;
    }

    /** Gas-turbine fuel burn: {@code runtimeBoost(|EU/t| * duration / 8 / 2)}. */
    static int expectedGasFuelDuration(IndustrialCombustorProfile profile, Fuel fuel) {
        return profile.runtimeBoost(saturate(engineFuelRawDuration(fuel)));
    }

    /**
     * Fuel-engine (combustion combustor) burn: the same {@code /8/2} conversion as the gas
     * turbine, then {@code runtimeBoost}. Only the large-family addon semi-fluid map uses {@code *2}.
     */
    static int expectedCombustionFuelDuration(IndustrialCombustorProfile profile, Fuel fuel) {
        return profile.runtimeBoost(saturate(engineFuelRawDuration(fuel)));
    }

    /** Large-family addon semi-fluid burn: {@code runtimeBoost(|EU/t| * duration / 8 * 2)}. */
    static int expectedDenseFuelDuration(IndustrialCombustorProfile profile, Fuel fuel) {
        return profile.runtimeBoost(saturate(denseFuelRawDuration(fuel)));
    }

    private static int saturate(long ticks) {
        return (int) Math.max(0L, Math.min(Integer.MAX_VALUE, ticks));
    }

    /** Source UI throttle clamp: a requested throttle is clamped to the exact 20..100 range. */
    static int clampThrottle(int throttle) {
        return Math.max(MIN_THROTTLE, Math.min(MAX_THROTTLE, throttle));
    }

    /**
     * Source throttle law: {@code max(25, nominal * clamp(throttle) / 100)} HU/t, using the exact
     * 20..100 throttle limits and integer division like the controller.
     */
    static int expectedHeatPerTick(IndustrialCombustorProfile profile, int throttle) {
        long raw = (long) profile.heatPerTick() * clampThrottle(throttle) / MAX_THROTTLE;
        return (int) Math.max(25L, raw);
    }

    static int warmingStep(IndustrialCombustorProfile profile) {
        return profile.fuelEngine() && profile.extreme() ? 6 : 4;
    }

    // ---------------------------------------------------------------------------------------------
    // Rig
    // ---------------------------------------------------------------------------------------------

    record Rig(GameTestHelper helper, IndustrialCombustorProfile profile, BlockPos controller,
               List<BlockPos> heatPorts, List<BlockPos> fluidPorts, List<BlockPos> itemPorts,
               List<BlockPos> mufflerPorts) {

        IndustrialCombustorMachine machine() {
            return IndustrialCombustorTestRig.machine(helper, controller);
        }

        HeatHatchMachine heatHatch(int index) {
            var machine = MetaMachine.getMachine(helper.getLevel(),
                    helper.absolutePos(controller.offset(heatPorts.get(index))));
            helper.assertTrue(machine instanceof HeatHatchMachine hatch && hatch.isExport,
                    "Expected an export heat hatch at " + heatPorts.get(index) + ", found " + machine +
                            "; " + describe());
            return (HeatHatchMachine) machine;
        }

        HeatContainer heat(int index) {
            return heatHatch(index).getHeatContainer();
        }

        FluidHatchPartMachine fluidHatch(int index) {
            var machine = MetaMachine.getMachine(helper.getLevel(),
                    helper.absolutePos(controller.offset(fluidPorts.get(index))));
            helper.assertTrue(machine instanceof FluidHatchPartMachine,
                    "Expected a fluid input hatch at " + fluidPorts.get(index) + ", found " + machine +
                            "; " + describe());
            return (FluidHatchPartMachine) machine;
        }

        ItemBusPartMachine itemHatch(int index) {
            var machine = MetaMachine.getMachine(helper.getLevel(),
                    helper.absolutePos(controller.offset(itemPorts.get(index))));
            helper.assertTrue(machine instanceof ItemBusPartMachine,
                    "Expected an item input bus at " + itemPorts.get(index) + ", found " + machine +
                            "; " + describe());
            return (ItemBusPartMachine) machine;
        }

        int fillFluid(int index, FluidStack stack) {
            return fluidHatch(index).tank.fillInternal(stack.copy(), FluidAction.EXECUTE);
        }

        int fluidAmount(int index, net.minecraft.world.level.material.Fluid fluid) {
            var tank = fluidHatch(index).tank;
            int total = 0;
            for (int slot = 0; slot < tank.getTanks(); slot++) {
                FluidStack stored = tank.getFluidInTank(slot);
                if (stored.getFluid() == fluid) total += stored.getAmount();
            }
            return total;
        }

        int fluidAmount(int index) {
            var tank = fluidHatch(index).tank;
            int total = 0;
            for (int slot = 0; slot < tank.getTanks(); slot++) total += tank.getFluidInTank(slot).getAmount();
            return total;
        }

        List<FluidStack> fluids(int index) {
            var tank = fluidHatch(index).tank;
            List<FluidStack> fluids = new ArrayList<>();
            for (int slot = 0; slot < tank.getTanks(); slot++) {
                FluidStack stored = tank.getFluidInTank(slot);
                if (!stored.isEmpty()) fluids.add(stored.copy());
            }
            return fluids;
        }

        void loadItem(int index, ItemStack stack) {
            var remainder = itemHatch(index).getInventory().insertItem(0, stack.copy(), false);
            helper.assertTrue(remainder.isEmpty(),
                    "The item input bus must accept " + stack + ", remainder " + remainder + "; " + describe());
        }

        void loadItem(ItemStack stack) {
            ItemStack remainder = stack.copy();
            for (int index = 0; index < itemPorts.size() && !remainder.isEmpty(); index++) {
                var inventory = itemHatch(index).getInventory();
                for (int slot = 0; slot < inventory.getSlots() && !remainder.isEmpty(); slot++) {
                    remainder = inventory.insertItem(slot, remainder, false);
                }
            }
            helper.assertTrue(remainder.isEmpty(),
                    "The item input buses must accept " + stack + ", remainder " + remainder + "; " + describe());
        }

        int itemCount(Item item) {
            int total = 0;
            for (int index = 0; index < itemPorts.size(); index++) {
                total += HeatTestRig.count(itemHatch(index).getInventory(), item);
            }
            return total;
        }

        void fixtureTemperature(int kelvin) {
            for (int index = 0; index < heatPorts.size(); index++) {
                heat(index).setTemperature(kelvin);
            }
            helper.assertTrue(machine().currentTemperature() == kelvin,
                    "The explicitly labelled temperature fixture must be visible through the controller; " +
                            describe());
        }

        long totalHeatStored() {
            long total = 0L;
            for (int index = 0; index < heatPorts.size(); index++) total += heat(index).getHeatStored();
            return total;
        }

        long totalHeatCapacity() {
            long total = 0L;
            for (int index = 0; index < heatPorts.size(); index++) total += heat(index).getHeatCapacity();
            return total;
        }

        String describe() {
            var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(controller));
            StringBuilder ports = new StringBuilder();
            for (int index = 0; index < heatPorts.size(); index++) {
                var hatch = MetaMachine.getMachine(helper.getLevel(),
                        helper.absolutePos(controller.offset(heatPorts.get(index))));
                if (hatch instanceof HeatHatchMachine heatHatch) {
                    ports.append(" heat[").append(index).append("]=")
                            .append(heatHatch.getHeatContainer().getHeatStored()).append('/')
                            .append(heatHatch.getHeatContainer().getHeatCapacity()).append("HU@")
                            .append(heatHatch.getHeatContainer().getTemperature()).append('K');
                }
            }
            for (int index = 0; index < fluidPorts.size(); index++) {
                var hatch = MetaMachine.getMachine(helper.getLevel(),
                        helper.absolutePos(controller.offset(fluidPorts.get(index))));
                if (hatch instanceof FluidHatchPartMachine fluidHatch) {
                    ports.append(" fluid[").append(index).append("]=");
                    for (int slot = 0; slot < fluidHatch.tank.getTanks(); slot++) {
                        FluidStack stored = fluidHatch.tank.getFluidInTank(slot);
                        if (!stored.isEmpty()) ports.append(stored.getAmount()).append('x')
                                .append(stored.getDisplayName().getString());
                    }
                }
            }
            if (machine instanceof IndustrialCombustorMachine combustor) {
                return "profile=" + profile + " formed=" + combustor.isFormed() +
                        " T=" + combustor.currentTemperature() + "K lastHeat=" + combustor.lastTickHeat() +
                        " remaining=" + combustor.remainingFuelTicks() + " throttle=" + combustor.throttle() +
                        ports;
            }
            return "controller=" + machine + ports;
        }
    }

    static String describe(IndustrialCombustorMachine machine) {
        if (machine == null) return "controller=null";
        return "formed=" + machine.isFormed() + " T=" + machine.currentTemperature() + "K lastHeat=" +
                machine.lastTickHeat() + " remaining=" + machine.remainingFuelTicks() + " throttle=" +
                machine.throttle();
    }

    /** Convenience for tests that only need the raw fluid map names. */
    static Map<String, GTRecipeType> fuelTypes() {
        return Map.of("gas", com.gregtechceu.gtceu.common.data.GTRecipeTypes.GAS_TURBINE_FUELS,
                "semiFluid", dev.stellarquantum.steam.IndustrialCombustorFuels.SEMI_FLUID_FUELS,
                "combustion", com.gregtechceu.gtceu.common.data.GTRecipeTypes.COMBUSTION_GENERATOR_FUELS);
    }
}
