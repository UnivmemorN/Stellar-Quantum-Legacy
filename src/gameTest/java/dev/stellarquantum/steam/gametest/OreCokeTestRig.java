package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatCokeOvenMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatThermalCentrifugeMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.List;

/**
 * Shared fixtures of the heat coke oven and heat thermal centrifuge GameTests.
 *
 * <p>The two consumers are placed from their shipped production blueprints through the real
 * structure manager; no test-only copy of either structure exists. The coordinates below are the
 * documented stored template coordinates (origin = minimum corner). The natural heat source is the
 * same real high pressure solid combustor used by {@link WoodTestRig}, with its MV output on the
 * east wall directly beside the consumer's west-wall heat input.</p>
 */
final class OreCokeTestRig {

    static final String COKE = "heat_coke_oven";
    static final String CENTRIFUGE = "heat_thermal_centrifuge";

    /** Workshop origins used by the structure tests (33x17x33 workbook template). */
    static final BlockPos COKE_ORIGIN = new BlockPos(6, 2, 6);
    static final BlockPos CENTRIFUGE_ORIGIN = new BlockPos(16, 2, 6);

    /** Stored production coordinates relative to the template minimum corner. */
    static final BlockPos COKE_CONTROLLER = new BlockPos(1, 1, 0);
    static final BlockPos COKE_HEAT = new BlockPos(0, 1, 3);
    static final BlockPos COKE_ITEM_IN = new BlockPos(0, 0, 0);
    static final BlockPos COKE_ITEM_OUT = new BlockPos(2, 0, 0);
    static final BlockPos COKE_FLUID_OUT = new BlockPos(1, 0, 0);
    /** A plain steel-solid casing cell of the coke blueprint, away from every hatch. */
    static final BlockPos COKE_SHELL = new BlockPos(2, 0, 3);
    /** A steel firebox cell and the steel pipe cell of the coke blueprint. */
    static final BlockPos COKE_FIREBOX = new BlockPos(2, 1, 2);
    static final BlockPos COKE_PIPE = new BlockPos(1, 1, 2);

    static final BlockPos CENTRIFUGE_CONTROLLER = new BlockPos(2, 0, 0);
    static final BlockPos CENTRIFUGE_HEAT = new BlockPos(0, 0, 2);
    static final BlockPos CENTRIFUGE_ITEM_IN = new BlockPos(1, 0, 0);
    static final BlockPos CENTRIFUGE_ITEM_OUT = new BlockPos(3, 0, 0);
    /** A plain steel-solid casing cell (not ANY) and a steel firebox cell. */
    static final BlockPos CENTRIFUGE_SHELL = new BlockPos(1, 0, 4);
    static final BlockPos CENTRIFUGE_FIREBOX = new BlockPos(4, 1, 3);

    /** EV hatch used for the high-HU recipe-law fixtures (131072 HU, 1273 K). */
    static final int FIXTURE_TIER = GTValues.EV;
    static final long FIXTURE_CAPACITY = 131072L;

    private OreCokeTestRig() {}

    static BlockPos cokeProducerOrigin(BlockPos cokeOrigin) {
        return cokeOrigin.offset(-3, 0, 2);
    }

    static BlockPos centrifugeProducerOrigin(BlockPos centrifugeOrigin) {
        return centrifugeOrigin.offset(-3, -1, 1);
    }

    // ---------------------------------------------------------------------------------------------
    // Production blueprints
    // ---------------------------------------------------------------------------------------------

    static CokeRig placeCoke(GameTestHelper helper, BlockPos origin, int heatTier) {
        place(helper, COKE, origin);
        installHeatInput(helper, origin.offset(COKE_HEAT), heatTier);
        return new CokeRig(helper, origin);
    }

    static CentrifugeRig placeCentrifuge(GameTestHelper helper, BlockPos origin, int heatTier) {
        place(helper, CENTRIFUGE, origin);
        installHeatInput(helper, origin.offset(CENTRIFUGE_HEAT), heatTier);
        return new CentrifugeRig(helper, origin);
    }

    private static void installHeatInput(GameTestHelper helper, BlockPos heat, int tier) {
        if (tier == GTValues.LV) return;
        helper.setBlock(heat, CoalTestRig.facing(
                ThermalMachines.HEAT_INPUT_HATCH[tier].getBlock(), Direction.WEST));
    }

    private static void place(GameTestHelper helper, String name, BlockPos origin) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(
                CoalTestRig.id(name));
        var absolute = helper.absolutePos(origin);
        helper.assertTrue(template.placeInWorld(helper.getLevel(), absolute, absolute,
                        new StructurePlaceSettings(), helper.getLevel().random, 3),
                "Failed to place the published " + name + " blueprint at " + origin);
    }

    record CokeRig(GameTestHelper helper, BlockPos origin) {

        HeatCokeOvenMachine machine() {
            return CoalTestRig.machine(helper, origin.offset(COKE_CONTROLLER),
                    HeatCokeOvenMachine.class, "heat coke oven");
        }

        HeatHatchMachine heatHatchMachine() {
            return CoalTestRig.machine(helper, origin.offset(COKE_HEAT), HeatHatchMachine.class,
                    "coke heat input hatch");
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        ItemBusPartMachine itemIn() {
            return CoalTestRig.itemBus(helper, origin.offset(COKE_ITEM_IN));
        }

        ItemBusPartMachine itemOut() {
            return CoalTestRig.itemBus(helper, origin.offset(COKE_ITEM_OUT));
        }

        FluidHatchPartMachine fluidOut() {
            return CoalTestRig.fluidHatch(helper, origin.offset(COKE_FLUID_OUT));
        }

        void fixtureHeat(long hu, int kelvin) {
            WoodTestRig.fixture(helper, heat(), hu, kelvin, "coke oven");
        }

        void loadItem(ItemStack stack) {
            WoodTestRig.load(helper, itemIn(), stack, describe());
        }

        void clearItems() {
            var inventory = itemIn().getInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                inventory.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }

        int itemCount(Item item) {
            return HeatTestRig.count(itemOut().getInventory(), item);
        }

        int inputItemCount(Item item) {
            return HeatTestRig.count(itemIn().getInventory(), item);
        }

        int outputFluidAmount(com.gregtechceu.gtceu.api.data.chemical.material.Material material) {
            return CoalTestRig.fluidAmount(List.of(fluidOut()), material.getFluid(1));
        }

        void drainOutput() {
            WoodTestRig.drain(fluidOut());
        }

        void fillOutputToCapacity() {
            WoodTestRig.fillToCapacity(helper, fluidOut(), GTMaterials.Creosote.getFluid(1));
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        String describe() {
            var machine = machine();
            return "coke formed=" + machine.isFormed() + " bankHU=" + machine.getHeatStored() +
                    "/" + machine.getHeatCapacity() + " bankT=" + machine.getTemperature() +
                    "K logic=" + machine.getRecipeLogic().getStatus() +
                    " progress=" + machine.getRecipeLogic().getProgress() + "/" +
                    machine.getRecipeLogic().getDuration();
        }
    }

    record CentrifugeRig(GameTestHelper helper, BlockPos origin) {

        HeatThermalCentrifugeMachine machine() {
            return CoalTestRig.machine(helper, origin.offset(CENTRIFUGE_CONTROLLER),
                    HeatThermalCentrifugeMachine.class, "heat thermal centrifuge");
        }

        HeatHatchMachine heatHatchMachine() {
            return CoalTestRig.machine(helper, origin.offset(CENTRIFUGE_HEAT), HeatHatchMachine.class,
                    "centrifuge heat input hatch");
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        ItemBusPartMachine itemIn() {
            return CoalTestRig.itemBus(helper, origin.offset(CENTRIFUGE_ITEM_IN));
        }

        ItemBusPartMachine itemOut() {
            return CoalTestRig.itemBus(helper, origin.offset(CENTRIFUGE_ITEM_OUT));
        }

        void fixtureHeat(long hu, int kelvin) {
            WoodTestRig.fixture(helper, heat(), hu, kelvin, "thermal centrifuge");
        }

        void loadItem(ItemStack stack) {
            WoodTestRig.load(helper, itemIn(), stack, describe());
        }

        void clearItems() {
            var inventory = itemIn().getInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                inventory.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }

        int itemCount(Item item) {
            return HeatTestRig.count(itemOut().getInventory(), item);
        }

        int inputItemCount(Item item) {
            return HeatTestRig.count(itemIn().getInventory(), item);
        }

        void drainOutput() {
            // The centrifuge has no fluid output; the item output bus is the only sink.
            var inventory = itemOut().getInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                inventory.setStackInSlot(slot, ItemStack.EMPTY);
            }
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        String describe() {
            var machine = machine();
            return "centrifuge formed=" + machine.isFormed() + " bankHU=" + machine.getHeatStored() +
                    "/" + machine.getHeatCapacity() + " bankT=" + machine.getTemperature() +
                    "K logic=" + machine.getRecipeLogic().getStatus() +
                    " progress=" + machine.getRecipeLogic().getProgress() + "/" +
                    machine.getRecipeLogic().getDuration();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe helpers
    // ---------------------------------------------------------------------------------------------

    static GTRecipe addonRecipe(GameTestHelper helper, String path) {
        return CoalTestRig.recipe(helper, path);
    }

    static GTRecipe gtRecipe(GameTestHelper helper, String path) {
        var loaded = helper.getLevel().getRecipeManager().byKey(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("gtceu", path)).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe,
                "Missing loaded GT recipe gtceu:" + path + ", found " + loaded);
        return (GTRecipe) loaded;
    }

    static Item refinedIronOre() {
        return com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(
                com.gregtechceu.gtceu.api.data.tag.TagPrefix.crushedRefined, GTMaterials.Iron).getItem();
    }

    static Item crushedIronOre() {
        return com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(
                com.gregtechceu.gtceu.api.data.tag.TagPrefix.crushed, GTMaterials.Iron).getItem();
    }

    static Item stoneDust() {
        return com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper.get(
                com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust, GTMaterials.Stone).getItem();
    }

    static void drain(FluidHatchPartMachine hatch) {
        for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
            FluidStack stored = hatch.tank.getFluidInTank(tank);
            if (!stored.isEmpty()) hatch.tank.drainInternal(stored, FluidAction.EXECUTE);
        }
    }
}
