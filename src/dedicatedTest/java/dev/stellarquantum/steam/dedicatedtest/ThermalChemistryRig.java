package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorBlocks;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustors;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

import java.util.ArrayList;
import java.util.List;

/**
 * Programmatic fixtures for the native HU chemistry acceptance.
 *
 * <p>This is a dedicated-test helper, not a GameTest helper: the GameTest source set is not on
 * this source set's classpath, so the rig rebuilds only the pieces it needs. The two structures
 * are the exact production patterns:</p>
 * <ul>
 *     <li>high pressure solid combustor: the production 3x3x4 shell (firebox floor with one item
 *     input bus, pressure tank walls, one MV heat output hatch in the closed roof, controller in
 *     the middle of the front wall);</li>
 *     <li>heat chemical reactor: the shipped {@code heat_chemical_reactor.nbt} production
 *     blueprint. Its LV heat input hatch is replaced by a fresh MV hatch so the 873 K producer
 *     can actually feed it (an LV hatch clamps at 673 K).</li>
 * </ul>
 *
 * <p>No fixture ever writes HU or temperature into the producer: the heat is produced by real
 * coal burn. The only heat fixture writes in this suite are the explicit save/restore
 * measurements.</p>
 */
public final class ThermalChemistryRig {

    private ThermalChemistryRig() {}

    /**
     * The production high pressure solid combustor. The heat output hatch is the middle casing
     * of the closed roof, facing up, so a receiver placed directly above it receives heat.
     */
    public static Producer placeProducer(ServerLevel level, BlockPos origin) {
        return buildProducer(level, origin, false);
    }

    /**
     * The same production high pressure solid combustor, but the middle of the closed roof stays a
     * real high pressure tank and the single MV heat output hatch is installed in the middle of
     * the east casing wall ({@code origin + (2,1,1)}), facing east.
     *
     * <p>This is the documented side-fed geometry of the wood-chain thermal vat and fermenter:
     * their support feet forbid a 3x3 producer below the floor, so the producer stands beside the
     * consumer with its output hatch adjacent to the consumer's west-facing heat input hatch at
     * consumer x=0. The producer footprint is entirely west of the consumer origin, so neither
     * multiblock shares a block.</p>
     */
    public static Producer placeSideProducer(ServerLevel level, BlockPos origin) {
        return buildProducer(level, origin, true);
    }

    private static Producer buildProducer(ServerLevel level, BlockPos origin, boolean sideOutput) {
        // Source rows, first string = bottom row, first aisle = back slice.
        String[][] aisles = {
                { "XXX", "CCC", "CCC", "CCC" },
                { "XXX", "C C", "C C", "CCC" },
                { "XXX", "CSC", "CCC", "CCC" }
        };
        Block tank = PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.get();
        Block firebox = PrimitiveCombustorBlocks.ITEM_FIREBOX.get();
        for (int z = 0; z < aisles.length; z++) {
            for (int y = 0; y < 4; y++) {
                String row = aisles[z][y];
                for (int x = 0; x < 3; x++) {
                    BlockPos pos = origin.offset(x, y, z);
                    switch (row.charAt(x)) {
                        case 'X' -> level.setBlockAndUpdate(pos, firebox.defaultBlockState());
                        case 'C' -> level.setBlockAndUpdate(pos, tank.defaultBlockState());
                        case 'S' -> level.setBlockAndUpdate(pos,
                                facing(PrimitiveCombustors.HIGH_PRESSURE_SOLID.getBlock(), Direction.SOUTH));
                        default -> level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        // One native item input bus replaces a firebox floor block.
        BlockPos fuelBus = origin.offset(0, 0, 0);
        level.setBlockAndUpdate(fuelBus,
                facing(GTMachines.ITEM_IMPORT_BUS[GTValues.MV].getBlock(), Direction.NORTH));
        // Either one real MV output heat hatch in the closed roof (facing the receiver above) or,
        // for the side-fed wood-chain consumers, the same hatch in the east wall facing east.
        BlockPos output = sideOutput ? origin.offset(2, 1, 1) : origin.offset(1, 3, 1);
        level.setBlockAndUpdate(output, facing(ThermalMachines.HEAT_OUTPUT_HATCH[GTValues.MV].getBlock(),
                sideOutput ? Direction.EAST : Direction.UP));

        BlockPos controller = origin.offset(1, 1, 2);
        PrimitiveCombustorMachine machine = machine(level, controller, PrimitiveCombustorMachine.class);
        HeatHatchMachine hatch = machine(level, output, HeatHatchMachine.class);
        ItemBusPartMachine bus = machine(level, fuelBus, ItemBusPartMachine.class);
        if (!hatch.isExport) {
            throw new AssertionError("Producer heat hatch must be an export hatch");
        }
        return new Producer(origin, controller, machine, hatch, bus);
    }

    /**
     * Places the shipped reactor blueprint and replaces its LV input hatch with a fresh MV one.
     * The returned positions are the real materialized machines, including the freshly replaced
     * heat input hatch.
     *
     * <p>Ordinary GTM fluid hatches have one tank each, so the water and the non-consumed acetic
     * acid need at least two separate fluid input hatches. The production pattern allows one to
     * three; the acceptance requires that adapter to be present instead of assuming one hatch can
     * hold both fluids.</p>
     */
    public static Reactor placeReactor(ServerLevel level, BlockPos origin) {
        var template = level.getServer().getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", "heat_chemical_reactor"));
        var size = template.getSize();
        if (size.getX() != 3 || size.getY() != 3 || size.getZ() != 3) {
            throw new AssertionError("Real heat_chemical_reactor template is missing or not 3x3x3: " + size);
        }
        if (!template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.random, 3)) {
            throw new AssertionError("Could not place the real heat_chemical_reactor template at " + origin);
        }

        BlockPos controller = null;
        BlockPos heatInput = null;
        BlockPos itemInput = null;
        BlockPos itemOutput = null;
        List<FluidHatchPartMachine> fluidInputs = new ArrayList<>();
        List<FluidHatchPartMachine> fluidOutputs = new ArrayList<>();
        for (BlockPos position : BlockPos.betweenClosed(origin, origin.offset(2, 2, 2))) {
            BlockPos pos = position.immutable();
            MetaMachine meta = MetaMachine.getMachine(level, pos);
            if (meta instanceof HeatChemicalReactorMachine) {
                controller = pos;
            } else if (meta instanceof HeatHatchMachine hatch && !hatch.isExport) {
                heatInput = pos;
            } else if (meta instanceof ItemBusPartMachine bus) {
                IO io = bus.getInventory().getHandlerIO();
                if (io.support(IO.IN)) itemInput = pos;
                if (io.support(IO.OUT)) itemOutput = pos;
            } else if (meta instanceof FluidHatchPartMachine hatch) {
                IO io = hatch.tank.getHandlerIO();
                if (io.support(IO.IN)) fluidInputs.add(hatch);
                if (io.support(IO.OUT)) fluidOutputs.add(hatch);
            }
        }
        require(controller != null, "Reactor blueprint is missing the controller");
        require(heatInput != null, "Reactor blueprint is missing the heat input hatch");
        require(itemInput != null && itemOutput != null,
                "Reactor blueprint must contain ordinary item input and output buses");
        require(fluidInputs.size() >= 2,
                "The reactor blueprint must expose at least two single-tank fluid input hatches "
                        + "(water + 2002 mB non-consumed acetic acid), found " + fluidInputs.size());
        require(!fluidOutputs.isEmpty(), "Reactor blueprint must contain an ordinary fluid output hatch");

        // The blueprint ships an LV hatch; the 873 K producer would be clamped to 673 K by it.
        Direction facing = level.getBlockState(heatInput).hasProperty(BlockStateProperties.FACING)
                ? level.getBlockState(heatInput).getValue(BlockStateProperties.FACING)
                : Direction.UP;
        level.setBlockAndUpdate(heatInput,
                facing(ThermalMachines.HEAT_INPUT_HATCH[GTValues.MV].getBlock(), facing));

        HeatHatchMachine input = machine(level, heatInput, HeatHatchMachine.class);
        require(!input.isExport, "Replaced reactor heat hatch must be an input hatch");
        require(input.getHeatContainer().getMaxTemperature() == 873,
                "MV heat input hatch must accept 873 K, found "
                        + input.getHeatContainer().getMaxTemperature() + " K");
        return new Reactor(origin, controller, machine(level, controller, HeatChemicalReactorMachine.class),
                input, machine(level, itemInput, ItemBusPartMachine.class),
                machine(level, itemOutput, ItemBusPartMachine.class), List.copyOf(fluidInputs),
                List.copyOf(fluidOutputs));
    }

    public record Producer(BlockPos origin, BlockPos controller, PrimitiveCombustorMachine machine,
                           HeatHatchMachine outputHatch, ItemBusPartMachine fuelBus) {}

    public record Reactor(BlockPos origin, BlockPos controller, HeatChemicalReactorMachine machine,
                          HeatHatchMachine heatInput, ItemBusPartMachine itemInput,
                          ItemBusPartMachine itemOutput, List<FluidHatchPartMachine> fluidInputs,
                          List<FluidHatchPartMachine> fluidOutputs) {}

    /**
     * A production coal-chain consumer placed from its shipped structure template: the heat
     * distillation tower or the heat cracking unit. The LV heat input hatch of the template is
     * replaced by a fresh MV hatch (same position and facing) after the preheat, because the 873 K
     * producer would be clamped to 673 K by the shipped LV hatch. Nothing else is changed: every
     * other port is the real template part.
     */
    public record CoalConsumer(BlockPos origin, WorkableMultiblockMachine machine, HeatHatchMachine heatInput,
                               ItemBusPartMachine itemInput, ItemBusPartMachine itemOutput,
                               List<FluidHatchPartMachine> fluidInputs,
                               List<FluidHatchPartMachine> fluidOutputs) {}

    /**
     * Places a shipped coal-chain production template and returns its real materialized parts.
     * The caller must place the real producer first and preheat it; this helper only installs the
     * consumer, exactly like {@link #placeReactor(ServerLevel, BlockPos)}.
     */
    public static CoalConsumer placeCoalConsumer(ServerLevel level, String structurePath, BlockPos origin,
                                                 int sizeX, int sizeY, int sizeZ) {
        var template = level.getServer().getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", structurePath));
        var size = template.getSize();
        if (size.getX() != sizeX || size.getY() != sizeY || size.getZ() != sizeZ) {
            throw new AssertionError("Real " + structurePath + " template is missing or not " + sizeX + "x"
                    + sizeY + "x" + sizeZ + ": " + size);
        }
        if (!template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.random, 3)) {
            throw new AssertionError("Could not place the real " + structurePath + " template at " + origin);
        }

        BlockPos controller = null;
        BlockPos heatInputPosition = null;
        BlockPos itemInput = null;
        BlockPos itemOutput = null;
        List<FluidHatchPartMachine> fluidInputs = new ArrayList<>();
        List<FluidHatchPartMachine> fluidOutputs = new ArrayList<>();
        for (BlockPos position : BlockPos.betweenClosed(origin,
                origin.offset(sizeX - 1, sizeY - 1, sizeZ - 1))) {
            BlockPos pos = position.immutable();
            MetaMachine meta = MetaMachine.getMachine(level, pos);
            if (meta instanceof WorkableMultiblockMachine workable) {
                controller = pos;
            } else if (meta instanceof HeatHatchMachine hatch && !hatch.isExport) {
                heatInputPosition = pos;
            } else if (meta instanceof ItemBusPartMachine bus) {
                IO io = bus.getInventory().getHandlerIO();
                if (io.support(IO.IN)) itemInput = pos;
                if (io.support(IO.OUT)) itemOutput = pos;
            } else if (meta instanceof FluidHatchPartMachine hatch) {
                IO io = hatch.tank.getHandlerIO();
                if (io.support(IO.IN)) fluidInputs.add(hatch);
                if (io.support(IO.OUT)) fluidOutputs.add(hatch);
            }
        }
        require(controller != null, structurePath + " blueprint is missing its controller");
        require(heatInputPosition != null, structurePath + " blueprint is missing its heat input hatch");

        // The shipped template always carries the LV hatch; the 873 K producer needs MV. Preserve
        // the authored facing (up for both machines) so the adjacent producer face still matches.
        Direction facing = level.getBlockState(heatInputPosition).hasProperty(BlockStateProperties.FACING)
                ? level.getBlockState(heatInputPosition).getValue(BlockStateProperties.FACING)
                : Direction.UP;
        level.setBlockAndUpdate(heatInputPosition,
                facing(ThermalMachines.HEAT_INPUT_HATCH[GTValues.MV].getBlock(), facing));
        HeatHatchMachine heatInput = machine(level, heatInputPosition, HeatHatchMachine.class);
        require(!heatInput.isExport, "Replaced " + structurePath + " heat hatch must be an input hatch");
        require(heatInput.getHeatContainer().getMaxTemperature() == 873,
                "MV heat input hatch must accept 873 K, found "
                        + heatInput.getHeatContainer().getMaxTemperature() + " K");

        return new CoalConsumer(origin, machine(level, controller, WorkableMultiblockMachine.class), heatInput,
                itemInput == null ? null : machine(level, itemInput, ItemBusPartMachine.class),
                itemOutput == null ? null : machine(level, itemOutput, ItemBusPartMachine.class),
                List.copyOf(fluidInputs), List.copyOf(fluidOutputs));
    }

    /**
     * A wood-chain thermal consumer placed from its shipped structure template: the heat brewing
     * vat or the heat fermenter. The template's LV heat input hatch is replaced by a fresh MV
     * hatch (same position and facing) only after the producer has been preheated to its 873 K
     * ceiling, because the shipped LV hatch would clamp the bank at 673 K.
     */
    public record WoodConsumer(BlockPos origin, WorkableMultiblockMachine machine, HeatHatchMachine heatInput,
                               ItemBusPartMachine itemInput, ItemBusPartMachine itemOutput,
                               List<FluidHatchPartMachine> fluidInputs,
                               List<FluidHatchPartMachine> fluidOutputs) {}

    /**
     * Places the shipped wood-chain production template and returns its real materialized parts.
     * The caller must preheat the real side producer first; this helper only installs the
     * consumer, exactly like {@link #placeCoalConsumer(ServerLevel, String, BlockPos, int, int,
     * int)}.
     */
    public static WoodConsumer placeWoodConsumer(ServerLevel level, String structurePath, BlockPos origin,
                                                 int sizeX, int sizeY, int sizeZ) {
        var template = level.getServer().getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", structurePath));
        var size = template.getSize();
        if (size.getX() != sizeX || size.getY() != sizeY || size.getZ() != sizeZ) {
            throw new AssertionError("Real " + structurePath + " template is missing or not " + sizeX + "x"
                    + sizeY + "x" + sizeZ + ": " + size);
        }
        if (!template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.random, 3)) {
            throw new AssertionError("Could not place the real " + structurePath + " template at " + origin);
        }

        BlockPos controller = null;
        BlockPos heatInputPosition = null;
        BlockPos itemInput = null;
        BlockPos itemOutput = null;
        List<FluidHatchPartMachine> fluidInputs = new ArrayList<>();
        List<FluidHatchPartMachine> fluidOutputs = new ArrayList<>();
        for (BlockPos position : BlockPos.betweenClosed(origin,
                origin.offset(sizeX - 1, sizeY - 1, sizeZ - 1))) {
            BlockPos pos = position.immutable();
            MetaMachine meta = MetaMachine.getMachine(level, pos);
            if (meta instanceof WorkableMultiblockMachine workable) {
                controller = pos;
            } else if (meta instanceof HeatHatchMachine hatch && !hatch.isExport) {
                heatInputPosition = pos;
            } else if (meta instanceof ItemBusPartMachine bus) {
                IO io = bus.getInventory().getHandlerIO();
                if (io.support(IO.IN)) itemInput = pos;
                if (io.support(IO.OUT)) itemOutput = pos;
            } else if (meta instanceof FluidHatchPartMachine hatch) {
                IO io = hatch.tank.getHandlerIO();
                if (io.support(IO.IN)) fluidInputs.add(hatch);
                if (io.support(IO.OUT)) fluidOutputs.add(hatch);
            }
        }
        require(controller != null, structurePath + " blueprint is missing its controller");
        require(heatInputPosition != null, structurePath + " blueprint is missing its heat input hatch");
        require(!fluidInputs.isEmpty(), structurePath + " blueprint is missing its fluid input hatch");
        require(!fluidOutputs.isEmpty(), structurePath + " blueprint is missing its fluid output hatch");

        // The shipped template always carries the LV hatch; the 873 K producer needs MV. Preserve
        // the authored west facing so the adjacent side producer face still matches.
        Direction facing = level.getBlockState(heatInputPosition).hasProperty(BlockStateProperties.FACING)
                ? level.getBlockState(heatInputPosition).getValue(BlockStateProperties.FACING)
                : Direction.UP;
        level.setBlockAndUpdate(heatInputPosition,
                facing(ThermalMachines.HEAT_INPUT_HATCH[GTValues.MV].getBlock(), facing));
        HeatHatchMachine heatInput = machine(level, heatInputPosition, HeatHatchMachine.class);
        require(!heatInput.isExport, "Replaced " + structurePath + " heat hatch must be an input hatch");
        require(heatInput.getHeatContainer().getMaxTemperature() == 873,
                "MV heat input hatch must accept 873 K, found "
                        + heatInput.getHeatContainer().getMaxTemperature() + " K");

        return new WoodConsumer(origin, machine(level, controller, WorkableMultiblockMachine.class), heatInput,
                itemInput == null ? null : machine(level, itemInput, ItemBusPartMachine.class),
                itemOutput == null ? null : machine(level, itemOutput, ItemBusPartMachine.class),
                List.copyOf(fluidInputs), List.copyOf(fluidOutputs));
    }

    // ------------------------------------------------------------------ block/machine access

    public static BlockState facing(Block block, Direction direction) {
        BlockState state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            return state.setValue(BlockStateProperties.FACING, direction);
        }
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.setValue(BlockStateProperties.HORIZONTAL_FACING,
                    direction.getAxis().isHorizontal() ? direction : Direction.NORTH);
        }
        return state;
    }

    public static <T> T machine(ServerLevel level, BlockPos pos, Class<T> type) {
        require(pos != null, "Missing fixture position");
        MetaMachine machine = MetaMachine.getMachine(level, pos);
        require(machine != null, "No machine at " + pos);
        require(type.isInstance(machine), "Expected " + type.getSimpleName() + " at " + pos
                + ", found " + machine.getClass().getSimpleName());
        return type.cast(machine);
    }

    public static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    // ------------------------------------------------------------------ item/fluid probes

    public static int countItems(ItemBusPartMachine bus, ItemStack wanted) {
        int total = 0;
        for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
            ItemStack stack = bus.getInventory().getStackInSlot(slot);
            if (!stack.isEmpty() && ItemStack.isSameItemSameTags(stack, wanted)) total += stack.getCount();
        }
        return total;
    }

    public static int countAllItems(ItemBusPartMachine bus) {
        int total = 0;
        for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
            total += bus.getInventory().getStackInSlot(slot).getCount();
        }
        return total;
    }

    public static String inventory(ItemBusPartMachine bus) {
        List<String> parts = new ArrayList<>();
        for (int slot = 0; slot < bus.getInventory().getSlots(); slot++) {
            ItemStack stack = bus.getInventory().getStackInSlot(slot);
            if (!stack.isEmpty()) parts.add(slot + "=" + stack.getCount() + "x" + stack.getItem());
        }
        return parts.isEmpty() ? "empty" : String.join(",", parts);
    }

    public static int totalFluid(List<FluidHatchPartMachine> hatches) {
        int total = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                total += hatch.tank.getFluidInTank(tank).getAmount();
            }
        }
        return total;
    }

    public static int fluidAmount(List<FluidHatchPartMachine> hatches, net.minecraftforge.fluids.FluidStack wanted) {
        int total = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                var stack = hatch.tank.getFluidInTank(tank);
                if (stack.isFluidStackIdentical(wanted)) total += stack.getAmount();
            }
        }
        return total;
    }

    public static String fluids(List<FluidHatchPartMachine> hatches) {
        List<String> parts = new ArrayList<>();
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                var stack = hatch.tank.getFluidInTank(tank);
                if (!stack.isEmpty()) {
                    parts.add(encode(hatch.getPos()) + "#" + tank + "=" + stack.getAmount()
                            + "x" + stack.getFluid());
                }
            }
        }
        return parts.isEmpty() ? "empty" : String.join(",", parts);
    }

    // ------------------------------------------------------------------ NBT capture

    /** The actual persisted block entity tag, without the id/position metadata. */
    public static CompoundTag nbtTag(ServerLevel level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        require(entity != null, "No block entity at " + pos);
        return entity.saveWithoutMetadata();
    }

    /**
     * Collects every scalar/list value stored under {@code key} anywhere in {@code tag}, in a
     * stable order. This compares the persisted block entity state itself, not a reformulated
     * test value.
     */
    public static List<String> values(CompoundTag tag, String key) {
        List<String> values = new ArrayList<>();
        collect(tag, key, values);
        return values;
    }

    private static void collect(Tag tag, String key, List<String> values) {
        if (tag instanceof CompoundTag compound) {
            for (String child : compound.getAllKeys()) {
                if (child.equals(key)) {
                    Tag value = compound.get(child);
                    if (value != null) values.add(value.getAsString());
                }
                collect(compound.get(child), key, values);
            }
        } else if (tag instanceof ListTag list) {
            for (Tag child : list) collect(child, key, values);
        }
    }

    public static Long findLong(CompoundTag tag, String key) {
        if (tag.contains(key)) return tag.getLong(key);
        for (String child : tag.getAllKeys()) {
            Tag value = tag.get(child);
            if (value instanceof CompoundTag compound) {
                Long found = findLong(compound, key);
                if (found != null) return found;
            } else if (value instanceof ListTag list) {
                for (Tag element : list) {
                    if (element instanceof CompoundTag compound) {
                        Long found = findLong(compound, key);
                        if (found != null) return found;
                    }
                }
            }
        }
        return null;
    }

    public static String encode(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }
}
