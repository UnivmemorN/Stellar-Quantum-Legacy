package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatElectronicProcessorMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared fixture of the heat electronic processor GameTests.
 *
 * <p>The structure is always the shipped production blueprint
 * {@code data/stellar_quantum_steam/structures/heat_electronic_processor.nbt}, placed verbatim
 * through the real structure manager. The stored template coordinates are the ones documented by
 * the ported 1.9 structure:</p>
 * <ul>
 *     <li>template size 6x3x3, north-facing controller at {@code (1,1,0)};</li>
 *     <li>LV heat input hatch at {@code (0,1,1)} facing west: the {@code FCF} centre cell of the
 *     middle aisle whose bottom/west neighbour can be fed by a side-mounted producer;</li>
 *     <li>LV item input buses at {@code (0,1,0)} and {@code (3,1,0)} and LV item output bus at
 *     {@code (2,1,0)}, all on the north (controller) wall.</li>
 * </ul>
 *
 * <p>Fixture cases upgrade the heat hatch (EV, 131072 HU) and the first input bus (MV, nine slots
 * for the five-ingredient LV/MV circuit recipes) <em>after placement and before formation</em>, so
 * the controller pools the real upgraded parts. The second input bus remains LV; every load spans
 * all enumerated in-bounds input buses. As in the other thermal rigs, all item buses are
 * enumerated only inside the exact production template bounds; no neighbouring fixture can leak
 * into a test.</p>
 */
final class ElectronicHeatTestRig {

    static final String BLUEPRINT = "heat_electronic_processor";
    static final BlockPos SIZE = new BlockPos(6, 3, 3);

    static final BlockPos CONTROLLER = new BlockPos(1, 1, 0);
    static final BlockPos HEAT = new BlockPos(0, 1, 1);
    static final BlockPos ITEM_IN = new BlockPos(0, 1, 0);
    static final BlockPos ITEM_OUT = new BlockPos(2, 1, 0);

    /** EV fixture hatch: 131072 HU, enough for every single declared recipe. */
    static final int FIXTURE_TIER = GTValues.EV;
    static final long FIXTURE_CAPACITY = HeatHatchMachine.capacityForTier(FIXTURE_TIER);
    /** The temperature used by the natural-chain case; the recipe-law cases use the declared T. */
    static final int CHAIN_TEMPERATURE = 873;

    private ElectronicHeatTestRig() {}

    static ResourceLocation id(String path) {
        return CoalTestRig.id(path);
    }

    static Block steelFrameBlock() {
        return ChemicalHelper.getBlock(TagPrefix.frameGt, GTMaterials.Steel);
    }

    // ---------------------------------------------------------------------------------------------
    // Blueprint placement
    // ---------------------------------------------------------------------------------------------

    static ElectronicsRig place(GameTestHelper helper, BlockPos origin, int heatTier, boolean mvInput) {
        BlockPos size = CoalTestRig.templateSize(helper, BLUEPRINT);
        helper.assertTrue(size.equals(SIZE),
                "The shipped electronic processor blueprint must stay 6x3x3, found " + size);
        placeBlueprint(helper, BLUEPRINT, origin);
        if (heatTier != GTValues.LV) {
            helper.setBlock(origin.offset(HEAT), CoalTestRig.facing(
                    ThermalMachines.HEAT_INPUT_HATCH[heatTier].getBlock(), Direction.WEST));
        }
        if (mvInput) {
            helper.setBlock(origin.offset(ITEM_IN), CoalTestRig.facing(
                    GTMachines.ITEM_IMPORT_BUS[GTValues.MV].getBlock(), Direction.NORTH));
        }
        return new ElectronicsRig(helper, origin, size);
    }

    static ElectronicsRig placeFixture(GameTestHelper helper, BlockPos origin) {
        return place(helper, origin, FIXTURE_TIER, true);
    }

    static void placeBlueprint(GameTestHelper helper, String blueprint, BlockPos origin) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(id(blueprint));
        var absolute = helper.absolutePos(origin);
        helper.assertTrue(template.getSize().getX() > 0 && template.getSize().getY() > 0 &&
                        template.getSize().getZ() > 0,
                "Missing shipped blueprint " + blueprint);
        helper.assertTrue(template.placeInWorld(helper.getLevel(), absolute, absolute,
                        new StructurePlaceSettings(), helper.getLevel().random, 3),
                "Failed to place the shipped " + blueprint + " blueprint at " + origin);
    }

    // ---------------------------------------------------------------------------------------------
    // Rig record
    // ---------------------------------------------------------------------------------------------

    record ElectronicsRig(GameTestHelper helper, BlockPos origin, BlockPos size) {

        HeatElectronicProcessorMachine machine() {
            return CoalTestRig.machine(helper, origin.offset(CONTROLLER),
                    HeatElectronicProcessorMachine.class, "heat electronic processor");
        }

        WorkableMultiblockMachine workable() {
            return machine();
        }

        HeatHatchMachine heatHatchMachine() {
            return CoalTestRig.machine(helper, origin.offset(HEAT), HeatHatchMachine.class,
                    "electronic processor heat input hatch");
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        void fixtureHeat(long hu, int kelvin) {
            WoodTestRig.fixture(helper, heat(), hu, kelvin, "electronic processor");
        }

        // -----------------------------------------------------------------------------------------
        // Buses, enumerated only inside the exact production template bounds
        // -----------------------------------------------------------------------------------------

        List<ItemBusPartMachine> itemBuses() {
            List<ItemBusPartMachine> found = new ArrayList<>();
            for (int y = 0; y < size.getY(); y++) {
                for (int z = 0; z < size.getZ(); z++) {
                    for (int x = 0; x < size.getX(); x++) {
                        var machine = MetaMachine.getMachine(helper.getLevel(),
                                helper.absolutePos(origin.offset(x, y, z)));
                        if (machine instanceof ItemBusPartMachine bus) found.add(bus);
                    }
                }
            }
            return found;
        }

        List<ItemBusPartMachine> itemIns() {
            List<ItemBusPartMachine> found = new ArrayList<>();
            for (ItemBusPartMachine bus : itemBuses()) {
                if (PartAbility.IMPORT_ITEMS.isApplicable(bus.getDefinition().getBlock())) found.add(bus);
            }
            return found;
        }

        List<ItemBusPartMachine> itemOuts() {
            List<ItemBusPartMachine> found = new ArrayList<>();
            for (ItemBusPartMachine bus : itemBuses()) {
                if (PartAbility.EXPORT_ITEMS.isApplicable(bus.getDefinition().getBlock())) found.add(bus);
            }
            return found;
        }

        /** First enumerated input bus; callers that need the whole rig must use {@link #itemIns()}. */
        ItemBusPartMachine itemIn() {
            var buses = itemIns();
            helper.assertTrue(!buses.isEmpty(),
                    "The shipped processor must expose at least one item input bus; " + describe());
            return buses.get(0);
        }

        ItemBusPartMachine itemOut() {
            var buses = itemOuts();
            helper.assertTrue(buses.size() == 1,
                    "The shipped processor must expose exactly one item output bus, found " +
                            buses.size() + "; " + describe());
            return buses.get(0);
        }

        int inputSlots() {
            int slots = 0;
            for (ItemBusPartMachine bus : itemIns()) slots += bus.getInventory().getSlots();
            return slots;
        }

        int outputSlots() {
            int slots = 0;
            for (ItemBusPartMachine bus : itemOuts()) slots += bus.getInventory().getSlots();
            return slots;
        }

        // -----------------------------------------------------------------------------------------
        // Item I/O
        // -----------------------------------------------------------------------------------------

        void load(ItemStack stack) {
            ItemStack remaining = stack.copy();
            for (ItemBusPartMachine bus : itemIns()) {
                var inventory = bus.getInventory();
                for (int slot = 0; slot < inventory.getSlots() && !remaining.isEmpty(); slot++) {
                    remaining = inventory.insertItem(slot, remaining, false);
                }
            }
            helper.assertTrue(remaining.isEmpty(),
                    "The processor input buses must accept " + stack + ", remainder " + remaining +
                            "; " + describe());
        }

        void loadAll(List<ItemStack> stacks) {
            for (ItemStack stack : stacks) load(stack);
        }

        int inputCount(Item item) {
            int total = 0;
            for (ItemBusPartMachine bus : itemIns()) total += HeatTestRig.count(bus.getInventory(), item);
            return total;
        }

        int outputCount(Item item) {
            int total = 0;
            for (ItemBusPartMachine bus : itemOuts()) total += HeatTestRig.count(bus.getInventory(), item);
            return total;
        }

        int inputTotalCount() {
            int total = 0;
            for (ItemBusPartMachine bus : itemIns()) total += HeatTestRig.totalCount(bus.getInventory());
            return total;
        }

        int outputTotalCount() {
            int total = 0;
            for (ItemBusPartMachine bus : itemOuts()) total += HeatTestRig.totalCount(bus.getInventory());
            return total;
        }

        void clearInputs() {
            for (ItemBusPartMachine bus : itemIns()) {
                var inventory = bus.getInventory();
                for (int slot = 0; slot < inventory.getSlots(); slot++) {
                    inventory.setStackInSlot(slot, ItemStack.EMPTY);
                }
            }
        }

        void clearOutputs() {
            for (ItemBusPartMachine bus : itemOuts()) {
                var inventory = bus.getInventory();
                for (int slot = 0; slot < inventory.getSlots(); slot++) {
                    inventory.setStackInSlot(slot, ItemStack.EMPTY);
                }
            }
        }

        ItemStack extractOutput(Item item, int amount) {
            ItemStack result = ItemStack.EMPTY;
            for (ItemBusPartMachine bus : itemOuts()) {
                for (int slot = 0; slot < bus.getInventory().getSlots() && result.getCount() < amount; slot++) {
                    var inventory = bus.getInventory();
                    ItemStack stack = inventory.getStackInSlot(slot);
                    if (!stack.is(item)) continue;
                    int take = Math.min(amount - result.getCount(), stack.getCount());
                    result = result.isEmpty() ? stack.copyWithCount(take) : result.copyWithCount(result.getCount() + take);
                    inventory.setStackInSlot(slot, stack.copyWithCount(stack.getCount() - take));
                }
            }
            return result;
        }

        /** Saturates every actual output slot with a filler; returns the number of items written. */
        int fillOutputsToCapacity(Item filler) {
            int written = 0;
            for (ItemBusPartMachine bus : itemOuts()) {
                var inventory = bus.getInventory();
                for (int slot = 0; slot < inventory.getSlots(); slot++) {
                    int limit = inventory.getSlotLimit(slot);
                    inventory.setStackInSlot(slot, new ItemStack(filler, limit));
                    written += limit;
                }
            }
            return written;
        }

        BlockPos findBlock(Block block) {
            for (int y = 0; y < size.getY(); y++) {
                for (int z = 0; z < size.getZ(); z++) {
                    for (int x = 0; x < size.getX(); x++) {
                        BlockPos pos = origin.offset(x, y, z);
                        if (helper.getBlockState(pos).is(block)) return pos;
                    }
                }
            }
            return null;
        }

        BlockPos findAir() {
            for (int y = 0; y < size.getY(); y++) {
                for (int z = 0; z < size.getZ(); z++) {
                    for (int x = 0; x < size.getX(); x++) {
                        BlockPos pos = origin.offset(x, y, z);
                        if (helper.getBlockState(pos).isAir()) return pos;
                    }
                }
            }
            return null;
        }

        String describe() {
            var machine = machine();
            var logic = machine.getRecipeLogic();
            var last = logic.getLastRecipe();
            var inputs = itemIns();
            var outputs = itemOuts();
            return "processor formed=" + machine.isFormed() +
                    " patternError=" + machine.getMultiblockState().error +
                    " bankHU=" + machine.getHeatStored() + "/" + machine.getHeatCapacity() +
                    " bankT=" + machine.getTemperature() + "K logic=" + logic.getStatus() +
                    " progress=" + logic.getProgress() + "/" + logic.getDuration() +
                    " recipe=" + (last == null ? "none" : last.id) +
                    " input=" + (inputs.isEmpty() ? "[]" : HeatTestRig.summary(inputs.get(0).getInventory())) +
                    " output=" + (outputs.isEmpty() ? "[]" : HeatTestRig.summary(outputs.get(0).getInventory()));
        }
    }

    static String describe(GameTestHelper helper, WorkableMultiblockMachine machine) {
        return "formed=" + machine.isFormed() + " bankHU=" +
                (machine instanceof dev.stellarquantum.steam.heat.IHeatConsumer consumer
                        ? consumer.getHeatBank().getHeatStored() + "/" +
                        consumer.getHeatBank().getHeatCapacity() + " bankT=" +
                        consumer.getHeatBank().getTemperature() + "K"
                        : "n/a") +
                " logic=" + machine.getRecipeLogic().getStatus() +
                " progress=" + machine.getRecipeLogic().getProgress() + "/" +
                machine.getRecipeLogic().getDuration();
    }

    static Block casing() {
        return GTBlocks.CASING_STEEL_SOLID.get();
    }

    static Block firebox() {
        return GTBlocks.FIREBOX_STEEL.get();
    }

    static Block pipe() {
        return GTBlocks.CASING_STEEL_PIPE.get();
    }
}
