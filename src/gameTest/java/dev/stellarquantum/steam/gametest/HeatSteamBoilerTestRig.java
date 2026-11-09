package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMultiPart;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSteamBoilerMachine;
import dev.stellarquantum.steam.SteamThermalUtilityMaterials;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UtilityBlocks;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared fixture of the heat steam boiler GameTests.
 *
 * <p>Every positive structure is one of the two shipped production blueprints placed verbatim
 * through the real structure manager:</p>
 * <ul>
 *     <li>{@code heat_steam_boiler.nbt}: 3x3x3, north-facing controller at {@code (1,0,0)}, LV heat
 *     input at {@code (0,1,1)} west, LV water input at {@code (1,1,0)} north, LV steam exhaust
 *     output at {@code (2,1,1)} east and LV steam output at {@code (1,1,2)} south. Interior
 *     volume is {@code (3-2)^3 = 1};</li>
 *     <li>{@code heat_steam_boiler_5x4x3.nbt}: NBT size {@code [5,3,4]} (length 5, height 3,
 *     width 4), north-facing controller at {@code (2,0,0)}, heat at {@code (0,1,1)} west, water at
 *     {@code (2,1,0)} north and outputs at {@code (4,1,1)} east and {@code (2,1,3)} south. Interior
 *     volume is {@code 3 * 1 * 2 = 6}.</li>
 * </ul>
 *
 * <p>The fixture never edits the shipped NBT files. Heat is always written into the real heat
 * hatch container after formation, exactly like the other thermal rigs. The controlled internal
 * boiler temperature has no public setter on purpose; the test reaches its private persisted field
 * through reflection and then asserts the public getter. This is a test-side fixture only.</p>
 *
 * <p>Fluid I/O is always enumerated from the formed controller's real parts, never from a guessed
 * tank capacity. The output hatch capacity is whatever GTM actually created (16,000 mB per LV
 * hatch in this pack), and a test that wants a full output fills all of the real tanks.</p>
 */
final class HeatSteamBoilerTestRig {

    static final String BLUEPRINT = "heat_steam_boiler";
    static final String RECTANGULAR_BLUEPRINT = "heat_steam_boiler_5x4x3";

    static final BlockPos DEFAULT_SIZE = new BlockPos(3, 3, 3);
    static final BlockPos RECTANGULAR_SIZE = new BlockPos(5, 3, 4);

    static final BlockPos DEFAULT_CONTROLLER = new BlockPos(1, 0, 0);
    static final BlockPos DEFAULT_HEAT = new BlockPos(0, 1, 1);
    static final BlockPos DEFAULT_WATER = new BlockPos(1, 1, 0);
    static final BlockPos DEFAULT_OUTPUT_EAST = new BlockPos(2, 1, 1);
    static final BlockPos DEFAULT_OUTPUT_SOUTH = new BlockPos(1, 1, 2);
    /** A real edge cell of the default cube (bottom/front row): tank wall only. */
    static final BlockPos DEFAULT_EDGE = new BlockPos(0, 0, 0);
    /** Another real edge cell of the default cube (bottom/front row). */
    static final BlockPos DEFAULT_EDGE_FOR_HATCH = new BlockPos(0, 0, 1);
    /** The single interior cell of the default cube. */
    static final BlockPos DEFAULT_INTERIOR = new BlockPos(1, 1, 1);
    /** Top face centre accepted as an additional heat port (up to {@code 2 * minSize}). */
    static final BlockPos DEFAULT_SECOND_HEAT = new BlockPos(1, 2, 1);

    static final BlockPos RECTANGULAR_CONTROLLER = new BlockPos(2, 0, 0);
    static final BlockPos RECTANGULAR_HEAT = new BlockPos(0, 1, 1);
    static final BlockPos RECTANGULAR_WATER = new BlockPos(2, 1, 0);
    static final BlockPos RECTANGULAR_OUTPUT_EAST = new BlockPos(4, 1, 1);
    static final BlockPos RECTANGULAR_OUTPUT_SOUTH = new BlockPos(2, 1, 3);
    static final BlockPos RECTANGULAR_EDGE = new BlockPos(0, 0, 0);
    static final BlockPos RECTANGULAR_INTERIOR = new BlockPos(2, 1, 1);

    static final int ROOM_TEMPERATURE = 293;
    static final int FIXTURE_TIER = GTValues.EV;
    static final long FIXTURE_CAPACITY = HeatHatchMachine.capacityForTier(FIXTURE_TIER);
    /** Source steam-exhaust split point; fixed by {@code SteamBoilerMath}. */
    static final int STEAM_EXHAUST_POINT = 573;

    private HeatSteamBoilerTestRig() {}

    // ---------------------------------------------------------------------------------------------
    // Real blueprint placement
    // ---------------------------------------------------------------------------------------------

    static BoilerRig placeDefault(GameTestHelper helper, BlockPos origin) {
        return placeDefault(helper, origin, GTValues.LV);
    }

    static BoilerRig placeDefault(GameTestHelper helper, BlockPos origin, int heatTier) {
        return place(helper, BLUEPRINT, DEFAULT_SIZE, origin, DEFAULT_CONTROLLER, DEFAULT_HEAT,
                DEFAULT_WATER, DEFAULT_OUTPUT_EAST, DEFAULT_OUTPUT_SOUTH, heatTier, false);
    }

    /** Default cube with the south steam output replaced by plain tank wall (one output remains). */
    static BoilerRig placeOneOutput(GameTestHelper helper, BlockPos origin, int heatTier) {
        return place(helper, BLUEPRINT, DEFAULT_SIZE, origin, DEFAULT_CONTROLLER, DEFAULT_HEAT,
                DEFAULT_WATER, DEFAULT_OUTPUT_EAST, DEFAULT_OUTPUT_SOUTH, heatTier, true);
    }

    static BoilerRig placeRectangular(GameTestHelper helper, BlockPos origin, int heatTier) {
        return place(helper, RECTANGULAR_BLUEPRINT, RECTANGULAR_SIZE, origin, RECTANGULAR_CONTROLLER,
                RECTANGULAR_HEAT, RECTANGULAR_WATER, RECTANGULAR_OUTPUT_EAST,
                RECTANGULAR_OUTPUT_SOUTH, heatTier, false);
    }

    static void placeBlueprint(GameTestHelper helper, String blueprint, BlockPos origin) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(
                CoalTestRig.id(blueprint));
        helper.assertTrue(template.getSize().getX() > 0 && template.getSize().getY() > 0 &&
                        template.getSize().getZ() > 0,
                "Missing shipped boiler blueprint " + blueprint);
        var absolute = helper.absolutePos(origin);
        helper.assertTrue(template.placeInWorld(helper.getLevel(), absolute, absolute,
                        new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(),
                        helper.getLevel().random, 3),
                "Failed to place the shipped " + blueprint + " blueprint at " + origin);
    }

    static BlockPos templateSize(GameTestHelper helper, String blueprint) {
        return CoalTestRig.templateSize(helper, blueprint);
    }

    private static BoilerRig place(GameTestHelper helper, String blueprint, BlockPos expectedSize,
                                   BlockPos origin, BlockPos controller, BlockPos heatPos,
                                   BlockPos water, BlockPos outputEast, BlockPos outputSouth,
                                   int heatTier, boolean singleOutput) {
        BlockPos size = templateSize(helper, blueprint);
        helper.assertTrue(size.equals(expectedSize),
                "The shipped " + blueprint + " blueprint must stay " + expectedSize + ", found " + size);
        placeBlueprint(helper, blueprint, origin);
        if (heatTier != GTValues.LV) {
            helper.setBlock(origin.offset(heatPos), facing(
                    ThermalMachines.HEAT_INPUT_HATCH[heatTier].getBlock(), Direction.WEST));
        }
        if (singleOutput) {
            helper.setBlock(origin.offset(outputSouth), UtilityBlocks.TANK_WALL.get().defaultBlockState());
        }
        return new BoilerRig(helper, origin, size, controller, heatPos, water, outputEast, outputSouth);
    }

    static BlockState facing(Block block, Direction front) {
        return CoalTestRig.facing(block, front);
    }

    // ---------------------------------------------------------------------------------------------
    // Real probes
    // ---------------------------------------------------------------------------------------------

    static void setContainer(HeatContainer container, long heat, int kelvin) {
        container.changeHeat(heat - container.getHeatStored());
        container.setTemperature(kelvin);
    }

    static Fluid steamFluid() {
        return GTMaterials.Steam.getFluid();
    }

    static Fluid exhaustFluid() {
        return SteamThermalUtilityMaterials.STEAM_EXHAUST.getFluid();
    }

    /**
     * Writes the private persisted internal boiler temperature. This is a test-side fixture and is
     * only used by the controlled constant-law cases; the natural-chain case never calls it.
     */
    static void setBoilerTemperature(GameTestHelper helper, HeatSteamBoilerMachine machine,
                                     int kelvin) {
        try {
            Field field = HeatSteamBoilerMachine.class.getDeclaredField("boilerTemperature");
            field.setAccessible(true);
            field.setInt(machine, kelvin);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("The heat steam boiler runtime no longer exposes the private " +
                    "boilerTemperature field; update the test fixture instead of silently skipping " +
                    "the internal-temperature assertion", exception);
        }
        helper.assertTrue(machine.getBoilerTemperature() == kelvin,
                "The controlled internal boiler temperature must be exactly " + kelvin +
                        " K, found " + machine.getBoilerTemperature() + " K");
    }

    // ---------------------------------------------------------------------------------------------
    // Rig
    // ---------------------------------------------------------------------------------------------

    /**
     * The record component is {@code heatPos}, not {@code heat}, because the record also exposes a
     * {@link #heat()} probe returning the real {@link HeatContainer}. A component named {@code heat}
     * would make that probe the (incompatible) component accessor. Every accessor stays public, and
     * callers outside this record use the accessor methods (for example {@code origin()}), never the
     * private component fields.
     */
    record BoilerRig(GameTestHelper helper, BlockPos origin, BlockPos size, BlockPos controller,
                     BlockPos heatPos, BlockPos water, BlockPos outputEast, BlockPos outputSouth) {

        HeatSteamBoilerMachine machine() {
            return CoalTestRig.machine(helper, origin.offset(controller),
                    HeatSteamBoilerMachine.class, "heat steam boiler");
        }

        HeatHatchMachine heatHatchMachine() {
            HeatHatchMachine hatch = CoalTestRig.machine(helper, origin.offset(heatPos),
                    HeatHatchMachine.class, "boiler heat input hatch");
            helper.assertFalse(hatch.isExport, "The boiler heat port must be an input hatch");
            return hatch;
        }

        public HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        List<HeatContainer> containers() {
            return bank().getContainers();
        }

        List<FluidHatchPartMachine> inputHatches() {
            List<FluidHatchPartMachine> found = new ArrayList<>();
            for (IMultiPart part : machine().getParts()) {
                if (part instanceof FluidHatchPartMachine hatch &&
                        hatch.tank.getHandlerIO().support(IO.IN)) {
                    found.add(hatch);
                }
            }
            return found;
        }

        List<FluidHatchPartMachine> outputHatches() {
            List<FluidHatchPartMachine> found = new ArrayList<>();
            for (IMultiPart part : machine().getParts()) {
                if (part instanceof FluidHatchPartMachine hatch &&
                        hatch.tank.getHandlerIO().support(IO.OUT)) {
                    found.add(hatch);
                }
            }
            return found;
        }

        int waterAmount() {
            int total = 0;
            for (FluidHatchPartMachine hatch : inputHatches()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (!stored.isEmpty() && (stored.getFluid() == Fluids.WATER ||
                            stored.getFluid() == GTMaterials.DistilledWater.getFluid())) {
                        total += stored.getAmount();
                    }
                }
            }
            return total;
        }

        int fillWater(int amount) {
            int remaining = amount;
            int filled = 0;
            for (FluidHatchPartMachine hatch : inputHatches()) {
                if (remaining <= 0) break;
                int accepted = hatch.tank.fillInternal(new FluidStack(Fluids.WATER, remaining),
                        FluidAction.EXECUTE);
                filled += accepted;
                remaining -= accepted;
            }
            helper.assertTrue(remaining == 0,
                    "The boiler input hatches must accept " + amount + " mB water, missing " +
                            remaining + " mB; " + describe());
            return filled;
        }

        int outputAmount(Fluid fluid) {
            int total = 0;
            for (FluidHatchPartMachine hatch : outputHatches()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (!stored.isEmpty() && stored.getFluid() == fluid) {
                        total += stored.getAmount();
                    }
                }
            }
            return total;
        }

        int outputStockTotal() {
            int total = 0;
            for (FluidHatchPartMachine hatch : outputHatches()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    total += hatch.tank.getFluidInTank(tank).getAmount();
                }
            }
            return total;
        }

        int outputCapacityTotal() {
            int total = 0;
            for (FluidHatchPartMachine hatch : outputHatches()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    total += hatch.tank.getTankCapacity(tank);
                }
            }
            return total;
        }

        void fillOutputsToCapacity(Fluid fluid) {
            for (FluidHatchPartMachine hatch : outputHatches()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    int capacity = hatch.tank.getTankCapacity(tank);
                    int accepted = hatch.tank.fillInternal(new FluidStack(fluid, capacity),
                            FluidAction.EXECUTE);
                    helper.assertTrue(accepted == capacity,
                            "The boiler output hatch must accept its full " + capacity + " mB, took " +
                                    accepted + "; " + describe());
                }
            }
        }

        void fixtureHeat(long hu, int kelvin) {
            List<HeatContainer> containers = containers();
            helper.assertTrue(containers.size() == 1,
                    "This boiler fixture expects exactly one heat container, found " +
                            containers.size() + "; " + describe());
            fixtureContainer(containers.get(0), hu, kelvin);
        }

        void fixtureContainer(HeatContainer container, long hu, int kelvin) {
            helper.assertTrue(hu >= 0 && hu <= container.getHeatCapacity(),
                    "The boiler fixture asks " + hu + " HU but the hatch holds " +
                            container.getHeatCapacity() + " HU; " + describe());
            setContainer(container, hu, kelvin);
            helper.assertTrue(container.getHeatStored() == hu && container.getTemperature() == kelvin,
                    "The boiler heat fixture must be exact, wanted " + hu + " HU / " + kelvin +
                            " K, got " + container.getHeatStored() + " HU / " +
                            container.getTemperature() + " K; " + describe());
        }

        void setInternalTemperature(int kelvin) {
            setBoilerTemperature(helper, machine(), kelvin);
        }

        boolean patternValid() {
            return machine().checkPatternWithLock();
        }

        int countHeatPorts() {
            int count = 0;
            for (IMultiPart part : machine().getParts()) {
                if (ThermalMachines.INPUT_HEAT.isApplicable(part.self().getDefinition().getBlock())) {
                    count++;
                }
            }
            return count;
        }

        int countEnergyPorts() {
            int count = 0;
            for (IMultiPart part : machine().getParts()) {
                Block block = part.self().getDefinition().getBlock();
                if (PartAbility.INPUT_ENERGY.isApplicable(block) ||
                        PartAbility.OUTPUT_ENERGY.isApplicable(block) ||
                        PartAbility.INPUT_LASER.isApplicable(block) ||
                        PartAbility.OUTPUT_LASER.isApplicable(block)) {
                    count++;
                }
            }
            return count;
        }

        CompoundTag saveFullNbt() {
            var blockEntity = helper.getLevel().getBlockEntity(
                    helper.absolutePos(origin.offset(controller)));
            helper.assertTrue(blockEntity != null,
                    "The boiler controller block entity must exist before saving its NBT");
            return blockEntity.saveWithFullMetadata();
        }

        /**
         * Full-NBT save/load round trip at the same block position. {@link #saveFullNbt()} writes the
         * whole block-entity tag, so it must be restored through the matching plain
         * {@link net.minecraft.world.level.block.entity.BlockEntity#load(CompoundTag)} path; the
         * managed-persistent-data loader expects a different, smaller tag shape and must not be
         * mixed in here. Returns the fresh controller with the saved NBT loaded; callers must read
         * the restored state before any further tick.
         */
        HeatSteamBoilerMachine reloadFromFullNbt(CompoundTag tag) {
            var level = helper.getLevel();
            BlockPos absolute = helper.absolutePos(origin.offset(controller));
            BlockState state = level.getBlockState(absolute);
            CompoundTag copy = tag.copy();
            level.removeBlock(absolute, false);
            level.setBlockAndUpdate(absolute, state);
            var blockEntity = level.getBlockEntity(absolute);
            helper.assertTrue(blockEntity != null,
                    "The reloaded boiler controller block entity must exist at " + absolute);
            blockEntity.load(copy);
            var machine = (HeatSteamBoilerMachine) MetaMachine.getMachine(level, absolute);
            helper.assertTrue(machine != null,
                    "The reloaded heat steam boiler controller must exist at " + absolute);
            machine.onLoad();
            return machine;
        }

        String describe() {
            HeatSteamBoilerMachine machine = machine();
            boolean formed = machine.isFormed();
            return "boiler formed=" + formed + " volume=" + machine.getInteriorVolume() +
                    " bankHU=" + machine.getHeatStored() + "/" + machine.getHeatCapacity() +
                    " bankT=" + machine.getTemperature() + "K boilerT=" +
                    machine.getBoilerTemperature() + "K progress=" + machine.getProgressTime() +
                    "/" + machine.getMaxProgress() + " rated=" + machine.getRatedSteam() +
                    " steam=" + machine.getLastTickSteamOutput() + " vented=" +
                    machine.getLastTickVentedSteam() + " waterCredit=" +
                    machine.getWaterCredit() + " heatCredit=" + machine.getHeatCredit() +
                    (formed ? " water=" + waterAmount() : "");
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Every-tick ledger
    // ---------------------------------------------------------------------------------------------

    /** Every-tick sample of all boiler counters; used for the independent mass/heat ledgers. */
    static final class BoilerLedger {

        final List<Integer> progress = new ArrayList<>();
        final List<Integer> boilerTemperature = new ArrayList<>();
        final List<Long> bank = new ArrayList<>();
        final List<Integer> heatCredit = new ArrayList<>();
        final List<Integer> waterCredit = new ArrayList<>();
        final List<Integer> lastSteam = new ArrayList<>();
        final List<Integer> lastVented = new ArrayList<>();
        final List<Long> totalGenerated = new ArrayList<>();
        final List<Long> totalStored = new ArrayList<>();
        final List<Long> totalVented = new ArrayList<>();
        final List<Long> totalHeatConsumed = new ArrayList<>();
        final List<Integer> water = new ArrayList<>();

        void sample(BoilerRig rig) {
            HeatSteamBoilerMachine machine = rig.machine();
            progress.add(machine.getProgressTime());
            boilerTemperature.add(machine.getBoilerTemperature());
            bank.add(machine.getHeatStored());
            heatCredit.add(machine.getHeatCredit());
            waterCredit.add(machine.getWaterCredit());
            lastSteam.add(machine.getLastTickSteamOutput());
            lastVented.add(machine.getLastTickVentedSteam());
            totalGenerated.add(machine.getTotalSteamGenerated());
            totalStored.add(machine.getTotalSteamStored());
            totalVented.add(machine.getTotalSteamVented());
            totalHeatConsumed.add(machine.getTotalHeatConsumed());
            water.add(rig.waterAmount());
        }

        int samples() {
            return progress.size();
        }

        long bankDrop(int sample) {
            return bank.get(sample - 1) - bank.get(sample);
        }

        long generatedDelta(int sample) {
            return totalGenerated.get(sample) - totalGenerated.get(sample - 1);
        }

        long heatDelta(int sample) {
            return totalHeatConsumed.get(sample) - totalHeatConsumed.get(sample - 1);
        }

        int productiveTicks() {
            int count = 0;
            for (int sample = 1; sample < samples(); sample++) {
                if (generatedDelta(sample) > 0L) count++;
            }
            return count;
        }
    }
}
