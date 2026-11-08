package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorBlocks;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import dev.stellarquantum.steam.PrimitiveCombustors;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.ArrayList;
import java.util.List;

/**
 * Builders and probes for the four primitive combustors and the heat chemical reactor.
 *
 * <p>Both structures are ported from the audited 1.9 {@code DeclarativePatternBuilder} source with
 * native GTM {@code FactoryBlockPattern.start()} (LEFT / UP / FRONT). In that basis the first
 * string of an aisle is the bottom row, the first aisle is the back slice and the last aisle is
 * the controller (front) slice. A controller facing north therefore maps pattern cell
 * {@code (char, row, aisle)} to {@code controller.offset(1 - char, row - 1, 2 - aisle)}: the
 * controller sits at char 1 / row 1 / aisle 2, the structure extends one block west and east, one
 * block below and up to two blocks above the controller row, and two blocks south.</p>
 *
 * <p>The producer is 3x4x3: its bottom row is firebox casing (one cell is the fuel part), the
 * controller row and the two rows above are tank casing with the same two air cells in the middle
 * slice. The reactor is 3x3x3: steel firebox in the back centre, steel pipe in the middle centre,
 * the controller on the front centre, and steel solid casing everywhere else.</p>
 */
final class PrimitiveThermalRig {
    static final String TEMPLATE = "utility_void_17";

    /** Chain positions from the work order: producer controller ~1 block west of the reactor. */
    static final BlockPos PRODUCER = new BlockPos(4, 2, 2);
    static final BlockPos CHEM = new BlockPos(7, 2, 2);
    static final BlockPos CHAIN_OUTPUT = new BlockPos(5, 2, 3);
    static final BlockPos CHAIN_INPUT = new BlockPos(6, 2, 3);

    static final int HEAT_TIER_LOW = GTValues.LV;
    static final int HEAT_TIER_HIGH = GTValues.MV;
    /** Fixture-grade heat hatch: large enough for the 13000 HU acid route, temperature 1073 K. */
    static final int HEAT_TIER_CHEM = GTValues.HV;
    static final int TANK_CAPACITY_LOW = 2048;
    static final int TANK_CAPACITY_HIGH = (int) HeatHatchMachine.capacityForTier(GTValues.MV);

    private static final String[][] PRODUCER_PATTERN = {
            // aisle 0 = back slice (south)
            { "XXX", "CCC", "CCC", "CCC" },
            // aisle 1 = middle slice
            { "XXX", "C C", "C C", "CCC" },
            // aisle 2 = front slice (controller)
            { "XXX", "CSC", "CCC", "CCC" }
    };
    private static final String[][] CHEM_PATTERN = {
            { "CCC", "CFC", "CCC" },
            { "CCC", "CPC", "CCC" },
            { "CCC", "CSC", "CCC" }
    };

    private PrimitiveThermalRig() {}

    // ---------------------------------------------------------------------------------------------
    // Pattern mapping
    // ---------------------------------------------------------------------------------------------

    static BlockPos producerCell(BlockPos controller, int charIndex, int row, int aisle) {
        return controller.offset(1 - charIndex, row - 1, 2 - aisle);
    }

    static BlockPos chemCell(BlockPos controller, int charIndex, int row, int aisle) {
        return controller.offset(1 - charIndex, row - 1, 2 - aisle);
    }

    static MultiblockMachineDefinition definition(PrimitiveCombustorProfile profile) {
        return switch (profile) {
            case LOW_PRESSURE_SOLID -> PrimitiveCombustors.LOW_PRESSURE_SOLID;
            case LOW_PRESSURE_FLUID -> PrimitiveCombustors.LOW_PRESSURE_FLUID;
            case HIGH_PRESSURE_SOLID -> PrimitiveCombustors.HIGH_PRESSURE_SOLID;
            case HIGH_PRESSURE_FLUID -> PrimitiveCombustors.HIGH_PRESSURE_FLUID;
        };
    }

    static Block casing(PrimitiveCombustorProfile profile) {
        return profile.highPressure()
                ? PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.get()
                : PrimitiveCombustorBlocks.LOW_PRESSURE_TANK.get();
    }

    static Block firebox(PrimitiveCombustorProfile profile) {
        return profile.fluidFuel()
                ? PrimitiveCombustorBlocks.FLUID_FIREBOX.get()
                : PrimitiveCombustorBlocks.ITEM_FIREBOX.get();
    }

    static int heatTier(PrimitiveCombustorProfile profile) {
        return profile.highPressure() ? HEAT_TIER_HIGH : HEAT_TIER_LOW;
    }

    // ---------------------------------------------------------------------------------------------
    // Building
    // ---------------------------------------------------------------------------------------------

    /**
     * Casing cells of a producer that may host the 1..6 output heat hatches, in the order the
     * work-order chain uses first ({@code CHAIN_OUTPUT} is entry 0 for the default controller).
     */
    static List<BlockPos> producerHeatCells(BlockPos controller) {
        List<BlockPos> cells = new ArrayList<>();
        cells.add(producerCell(controller, 0, 1, 1));
        cells.add(producerCell(controller, 0, 2, 1));
        cells.add(producerCell(controller, 2, 2, 1));
        cells.add(producerCell(controller, 2, 1, 1));
        cells.add(producerCell(controller, 0, 1, 0));
        cells.add(producerCell(controller, 2, 1, 0));
        cells.add(producerCell(controller, 0, 2, 0));
        cells.add(producerCell(controller, 2, 2, 0));
        return cells;
    }

    /** Cell of the single fuel part: bottom row, front slice, west side. */
    static BlockPos producerInputCell(BlockPos controller) {
        return producerCell(controller, 2, 0, 2);
    }

    static ProducerRig buildProducer(GameTestHelper helper, PrimitiveCombustorProfile profile,
                                     BlockPos controller, int outputHatches) {
        return buildProducer(helper, profile, controller,
                producerHeatCells(controller).subList(0, outputHatches), null, null);
    }

    static ProducerRig buildProducer(GameTestHelper helper, PrimitiveCombustorProfile profile,
                                     BlockPos controller, List<BlockPos> heatHatches) {
        return buildProducer(helper, profile, controller, heatHatches, null, null);
    }

    static ProducerRig buildProducer(GameTestHelper helper, PrimitiveCombustorProfile profile,
                                     BlockPos controller, List<BlockPos> heatHatches,
                                     Block casingOverride, Block fireboxOverride) {
        Block casing = casingOverride != null ? casingOverride : casing(profile);
        Block firebox = fireboxOverride != null ? fireboxOverride : firebox(profile);
        Block controllerBlock = definition(profile).getBlock();
        for (int aisle = 0; aisle < 3; aisle++) {
            for (int row = 0; row < 4; row++) {
                for (int character = 0; character < 3; character++) {
                    char symbol = PRODUCER_PATTERN[aisle][row].charAt(character);
                    BlockPos pos = producerCell(controller, character, row, aisle);
                    switch (symbol) {
                        case 'X' -> helper.setBlock(pos, firebox.defaultBlockState());
                        case 'C' -> helper.setBlock(pos, casing.defaultBlockState());
                        case 'S' -> helper.setBlock(pos, facing(controllerBlock, Direction.NORTH));
                        default -> helper.setBlock(pos, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        BlockPos input = producerInputCell(controller);
        Block inputBlock = profile.fluidFuel()
                ? GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock()
                : GTMachines.ITEM_IMPORT_BUS[GTValues.LV].getBlock();
        helper.setBlock(input, facing(inputBlock, Direction.NORTH));
        Block hatchBlock = (profile.highPressure() ? ThermalMachines.HEAT_OUTPUT_HATCH[HEAT_TIER_HIGH]
                : ThermalMachines.HEAT_OUTPUT_HATCH[HEAT_TIER_LOW]).getBlock();
        for (BlockPos hatch : heatHatches) {
            helper.setBlock(hatch, facing(hatchBlock, Direction.EAST));
        }
        return new ProducerRig(helper, controller, input, List.copyOf(heatHatches));
    }

    static ChemRig buildChem(GameTestHelper helper, BlockPos controller, boolean withFluidPorts) {
        Block casing = GTBlocks.CASING_STEEL_SOLID.get();
        Block controllerBlock = ThermalMachines.HEAT_CHEMICAL_REACTOR.getBlock();
        for (int aisle = 0; aisle < 3; aisle++) {
            for (int row = 0; row < 3; row++) {
                for (int character = 0; character < 3; character++) {
                    char symbol = CHEM_PATTERN[aisle][row].charAt(character);
                    BlockPos pos = chemCell(controller, character, row, aisle);
                    switch (symbol) {
                        case 'C' -> helper.setBlock(pos, casing.defaultBlockState());
                        case 'F' -> helper.setBlock(pos, GTBlocks.FIREBOX_STEEL.get().defaultBlockState());
                        case 'P' -> helper.setBlock(pos, GTBlocks.CASING_STEEL_PIPE.get().defaultBlockState());
                        case 'S' -> helper.setBlock(pos, facing(controllerBlock, Direction.NORTH));
                        default -> helper.setBlock(pos, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        BlockPos heatInput = chemCell(controller, 2, 1, 1);
        BlockPos itemInput = chemCell(controller, 2, 2, 2);
        BlockPos itemOutput = chemCell(controller, 0, 2, 2);
        // One ordinary tank per hatch: the acid/water and latex/acid mixtures need two or three
        // separate input hatches, matching the source structure's 1..3 allowances.
        List<BlockPos> fluidInputs = List.of(
                chemCell(controller, 2, 1, 2),
                chemCell(controller, 2, 0, 2),
                chemCell(controller, 2, 0, 1));
        List<BlockPos> fluidOutputs = List.of(
                chemCell(controller, 0, 1, 2),
                chemCell(controller, 0, 0, 2),
                chemCell(controller, 0, 0, 1));
        helper.setBlock(heatInput, facing(
                ThermalMachines.HEAT_INPUT_HATCH[HEAT_TIER_CHEM].getBlock(), Direction.WEST));
        helper.setBlock(itemInput, facing(
                GTMachines.ITEM_IMPORT_BUS[GTValues.MV].getBlock(), Direction.WEST));
        helper.setBlock(itemOutput, facing(
                GTMachines.ITEM_EXPORT_BUS[GTValues.MV].getBlock(), Direction.EAST));
        if (withFluidPorts) {
            for (BlockPos pos : fluidInputs) {
                helper.setBlock(pos, facing(
                        GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock(), Direction.WEST));
            }
            for (BlockPos pos : fluidOutputs) {
                helper.setBlock(pos, facing(
                        GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(), Direction.EAST));
            }
        } else {
            for (BlockPos pos : fluidInputs) helper.setBlock(pos, casing.defaultBlockState());
            for (BlockPos pos : fluidOutputs) helper.setBlock(pos, casing.defaultBlockState());
        }
        return new ChemRig(helper, controller, heatInput, itemInput, itemOutput,
                List.copyOf(fluidInputs), List.copyOf(fluidOutputs), withFluidPorts);
    }

    static void air(GameTestHelper helper, BlockPos relative) {
        helper.setBlock(relative, Blocks.AIR.defaultBlockState());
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
    // Probes
    // ---------------------------------------------------------------------------------------------

    static HeatHatchMachine heatHatch(GameTestHelper helper, BlockPos pos, boolean export) {
        var machine = com.gregtechceu.gtceu.api.machine.MetaMachine
                .getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof HeatHatchMachine,
                "Expected a heat hatch at " + pos + ", found " + machine);
        HeatHatchMachine hatch = (HeatHatchMachine) machine;
        helper.assertTrue(hatch.isExport == export,
                "Heat hatch at " + pos + " must be " + (export ? "export" : "import"));
        return hatch;
    }

    static ItemBusPartMachine itemBus(GameTestHelper helper, BlockPos pos) {
        return UtilityTestRig.machine(helper, pos, ItemBusPartMachine.class, "item bus");
    }

    static FluidHatchPartMachine fluidHatch(GameTestHelper helper, BlockPos pos) {
        return UtilityTestRig.machine(helper, pos, FluidHatchPartMachine.class, "fluid hatch");
    }

    static String describe(PrimitiveCombustorMachine machine) {
        HeatBank bank = machine.getHeatBank();
        return "profile=" + machine.getProfile() + " formed=" + machine.isFormed() +
                " bankHU=" + bank.getHeatStored() + "/" + bank.getHeatCapacity() +
                " bankT=" + bank.getTemperature() + "K" + " readT=" + machine.getTemperature() + "K" +
                " burning=" + machine.isBurning() +
                " progress=" + machine.getBurnProgress() + "/" + machine.getBurnDuration() +
                " heatPerTick=" + machine.getCurrentHeatPerTick() +
                " throttle=" + machine.getThrottle() +
                " excessFuel=" + machine.getExcessFuel() +
                " excessProjected=" + machine.getExcessProjectedHeat();
    }

    static String describe(HeatChemicalReactorMachine machine) {
        var logic = machine.getRecipeLogic();
        return "formed=" + machine.isFormed() + " bankHU=" + machine.getHeatStored() + "/" +
                machine.getHeatCapacity() + " bankT=" + machine.getTemperature() + "K" +
                " logic=" + logic.getStatus() + " progress=" + logic.getProgress() + "/" +
                logic.getDuration();
    }

    // ---------------------------------------------------------------------------------------------
    // Rigs
    // ---------------------------------------------------------------------------------------------

    record ProducerRig(GameTestHelper helper, BlockPos controller, BlockPos inputPos,
                       List<BlockPos> heatHatches) {

        PrimitiveCombustorMachine machine() {
            return UtilityTestRig.machine(helper, controller, PrimitiveCombustorMachine.class,
                    "primitive combustor");
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        HeatContainer outputHeat(int index) {
            return heatHatch(helper, heatHatches.get(index), true).getHeatContainer();
        }

        List<HeatHatchMachine> outputHatches() {
            List<HeatHatchMachine> hatches = new ArrayList<>();
            for (BlockPos pos : heatHatches) hatches.add(heatHatch(helper, pos, true));
            return hatches;
        }

        ItemBusPartMachine itemInput() {
            return itemBus(helper, inputPos);
        }

        FluidHatchPartMachine fluidInput() {
            return fluidHatch(helper, inputPos);
        }

        void load(ItemStack stack) {
            var remainder = itemInput().getInventory().insertItem(0, stack.copy(), false);
            helper.assertTrue(remainder.isEmpty(), "The producer input bus must accept " + stack +
                    ", remainder " + remainder + "; " + PrimitiveThermalRig.describe(machine()));
        }

        int fillFuel(FluidStack stack) {
            return fluidInput().tank.fillInternal(stack.copy(), FluidAction.EXECUTE);
        }

        long fuelAmount() {
            return fluidInput().tank.getFluidInTank(0).getAmount();
        }

        String describe() {
            return PrimitiveThermalRig.describe(machine());
        }
    }

    record ChemRig(GameTestHelper helper, BlockPos controller, BlockPos heatInput, BlockPos itemInput,
                   BlockPos itemOutput, List<BlockPos> fluidInputs, List<BlockPos> fluidOutputs,
                   boolean withFluidPorts) {

        HeatChemicalReactorMachine machine() {
            return UtilityTestRig.machine(helper, controller, HeatChemicalReactorMachine.class,
                    "heat chemical reactor");
        }

        HeatHatchMachine heatHatchMachine() {
            return heatHatch(helper, heatInput, false);
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        ItemBusPartMachine itemIn() {
            return itemBus(helper, itemInput);
        }

        ItemBusPartMachine itemOut() {
            return itemBus(helper, itemOutput);
        }

        List<FluidHatchPartMachine> fluidIns() {
            List<FluidHatchPartMachine> hatches = new ArrayList<>();
            for (BlockPos pos : fluidInputs) hatches.add(fluidHatch(helper, pos));
            return hatches;
        }

        List<FluidHatchPartMachine> fluidOuts() {
            List<FluidHatchPartMachine> hatches = new ArrayList<>();
            for (BlockPos pos : fluidOutputs) hatches.add(fluidHatch(helper, pos));
            return hatches;
        }

        /** Fixture heat for recipe-law cases; never used by the real preheat chain. */
        void fixtureHeat(long hu, int kelvin) {
            HeatContainer heat = heat();
            helper.assertTrue(hu >= 0 && hu <= heat.getHeatCapacity(),
                    "The heat fixture asks " + hu + " HU but the hatch only holds " +
                            heat.getHeatCapacity() + "; " + PrimitiveThermalRig.describe(machine()));
            heat.changeHeat(hu - heat.getHeatStored());
            heat.setTemperature(kelvin);
            helper.assertTrue(heat.getHeatStored() == hu && heat.getTemperature() == kelvin,
                    "The heat fixture must be exact, wanted " + hu + " HU / " + kelvin + " K, stored " +
                            heat.getHeatStored() + " HU / " + heat.getTemperature() + " K; " +
                            PrimitiveThermalRig.describe(machine()));
        }

        void loadItem(ItemStack stack) {
            ItemStack remaining = stack.copy();
            var inventory = itemIn().getInventory();
            for (int slot = 0; slot < inventory.getSlots() && !remaining.isEmpty(); slot++) {
                remaining = inventory.insertItem(slot, remaining, false);
            }
            helper.assertTrue(remaining.isEmpty(), "The reactor input bus must accept " + stack +
                    ", remainder " + remaining + "; " + PrimitiveThermalRig.describe(machine()));
        }

        /** Fills across every real input hatch; a single hatch only owns one tank. */
        int fillFluid(FluidStack stack) {
            int remaining = stack.getAmount();
            int filled = 0;
            for (FluidHatchPartMachine hatch : fluidIns()) {
                if (remaining <= 0) break;
                FluidStack request = stack.copy();
                request.setAmount(remaining);
                int put = hatch.tank.fillInternal(request, FluidAction.EXECUTE);
                filled += put;
                remaining -= put;
            }
            helper.assertTrue(remaining == 0, "The reactor fluid inputs must accept the whole " + stack +
                    ", missing " + remaining + " mB; " + PrimitiveThermalRig.describe(machine()));
            return filled;
        }

        int fluidAmount(FluidStack stack) {
            int amount = 0;
            for (FluidHatchPartMachine hatch : fluidIns()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (stored.getFluid() == stack.getFluid()) amount += stored.getAmount();
                }
            }
            return amount;
        }

        int outputAmount(FluidStack stack) {
            int amount = 0;
            for (FluidHatchPartMachine hatch : fluidOuts()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (stored.getFluid() == stack.getFluid()) amount += stored.getAmount();
                }
            }
            return amount;
        }

        /** The first non-empty output fluid; recipe tests never produce two fluid outputs. */
        FluidStack outputFluid() {
            for (FluidHatchPartMachine hatch : fluidOuts()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (!stored.isEmpty()) return stored;
                }
            }
            return FluidStack.EMPTY;
        }

        void fillFluidOutputsToCapacity(FluidStack stack) {
            for (FluidHatchPartMachine hatch : fluidOuts()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    int capacity = hatch.tank.getTankCapacity(tank);
                    FluidStack request = stack.copy();
                    request.setAmount(capacity);
                    int put = hatch.tank.fillInternal(request, FluidAction.EXECUTE);
                    helper.assertTrue(put == capacity,
                            "The output hatch must be saturated with " + capacity + " mB, took " + put);
                }
            }
        }

        void drainFluidOutputs() {
            for (FluidHatchPartMachine hatch : fluidOuts()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (!stored.isEmpty()) {
                        hatch.tank.drainInternal(stored, FluidAction.EXECUTE);
                    }
                }
            }
        }

        int inputItemCount(net.minecraft.world.item.Item item) {
            return HeatTestRig.count(itemIn().getInventory(), item);
        }

        int itemCount(net.minecraft.world.item.Item item) {
            return HeatTestRig.count(itemOut().getInventory(), item);
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        String describe() {
            return PrimitiveThermalRig.describe(machine());
        }
    }
}
