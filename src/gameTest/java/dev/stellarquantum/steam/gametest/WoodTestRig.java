package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatBrewingVatMachine;
import dev.stellarquantum.steam.HeatFermenterMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorBlocks;
import dev.stellarquantum.steam.PrimitiveCombustors;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UlvMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.ArrayList;
import java.util.List;

import static dev.stellarquantum.steam.gametest.CoalTestRig.id;

/**
 * Shared fixtures of the wood-chain GameTests.
 *
 * <p>Both new controllers are tested against their shipped production blueprints, placed through
 * the real structure manager: the template is the whole machine, so no test-only duplicate
 * structure NBT exists. The stored template coordinates are the ones documented on the machine
 * classes (origin = minimum corner, not a controller offset). The natural heat source is the real
 * high pressure solid combustor with a closed tank roof and its MV heat output on the east wall,
 * beside the consumer's west-wall heat input.</p>
 */
final class WoodTestRig {

    static final String BREWING = "heat_brewing_vat";
    static final String FERMENTER = "heat_fermenter";

    /** HV hatch fixture heat used by the recipe-law fixtures; 32768 HU. */
    static final long FIXTURE_HEAT = CoalTestRig.TOWER_FIXTURE_HEAT;
    static final int FIXTURE_TEMPERATURE = CoalTestRig.TOWER_FIXTURE_TEMPERATURE;

    /** Brewer production coordinates, relative to the template minimum corner. */
    static final BlockPos BREWING_CONTROLLER = new BlockPos(2, 3, 0);
    static final BlockPos BREWING_HEAT = new BlockPos(0, 3, 2);
    static final BlockPos BREWING_ITEM_IN = new BlockPos(1, 3, 0);
    static final BlockPos BREWING_ITEM_OUT = new BlockPos(3, 3, 0);
    static final BlockPos BREWING_FLUID_IN = new BlockPos(1, 2, 0);
    static final BlockPos BREWING_FLUID_OUT = new BlockPos(3, 2, 0);

    /** Fermenter production coordinates, relative to the template minimum corner. */
    static final BlockPos FERMENTER_CONTROLLER = new BlockPos(2, 0, 0);
    static final BlockPos FERMENTER_HEAT = new BlockPos(0, 0, 2);
    static final BlockPos FERMENTER_ITEM_IN = new BlockPos(0, 0, 0);
    static final BlockPos FERMENTER_ITEM_OUT = new BlockPos(4, 0, 0);
    static final BlockPos FERMENTER_FLUID_IN = new BlockPos(1, 0, 0);
    static final BlockPos FERMENTER_FLUID_OUT = new BlockPos(3, 0, 0);

    /** The side producer origin offsets of the two consumers. */
    static BlockPos brewingProducerOrigin(BlockPos consumerOrigin) {
        return consumerOrigin.offset(-3, 2, 1);
    }

    static BlockPos fermenterProducerOrigin(BlockPos consumerOrigin) {
        return consumerOrigin.offset(-3, -1, 1);
    }

    /** The MV heat output on the producer's east wall, adjacent to the consumer heat input. */
    static BlockPos sideProducerOutput(BlockPos producerOrigin) {
        return producerOrigin.offset(2, 1, 1);
    }

    private WoodTestRig() {}

    // ---------------------------------------------------------------------------------------------
    // Production blueprints
    // ---------------------------------------------------------------------------------------------

    static BrewingRig placeBrewing(GameTestHelper helper, BlockPos origin) {
        return placeBrewing(helper, origin, GTValues.HV);
    }

    static BrewingRig placeBrewing(GameTestHelper helper, BlockPos origin, int heatTier) {
        place(helper, BREWING, origin);
        installHeatInput(helper, origin.offset(BREWING_HEAT), heatTier);
        return new BrewingRig(helper, origin);
    }

    static FermenterRig placeFermenter(GameTestHelper helper, BlockPos origin) {
        return placeFermenter(helper, origin, GTValues.HV);
    }

    static FermenterRig placeFermenter(GameTestHelper helper, BlockPos origin, int heatTier) {
        place(helper, FERMENTER, origin);
        installHeatInput(helper, origin.offset(FERMENTER_HEAT), heatTier);
        return new FermenterRig(helper, origin);
    }

    /**
     * Upgrades the production blueprint's heat input hatch to the requested tier. The recipe-law
     * fixtures need more than the shipped hatch's HU capacity. The pure-blueprint check asks for
     * the shipped LV hatch and therefore leaves the placed NBT untouched.
     */
    private static void installHeatInput(GameTestHelper helper, BlockPos heat, int heatTier) {
        if (heatTier == GTValues.LV) return;
        helper.setBlock(heat, CoalTestRig.facing(
                ThermalMachines.HEAT_INPUT_HATCH[heatTier].getBlock(), Direction.WEST));
    }

    private static void place(GameTestHelper helper, String name, BlockPos origin) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(id(name));
        var absolute = helper.absolutePos(origin);
        helper.assertTrue(template.placeInWorld(helper.getLevel(), absolute, absolute,
                        new StructurePlaceSettings(), helper.getLevel().random, 3),
                "Failed to place the published " + name + " blueprint at " + origin);
    }

    record BrewingRig(GameTestHelper helper, BlockPos origin) {

        HeatBrewingVatMachine machine() {
            return UtilityTestRig.machine(helper, origin.offset(BREWING_CONTROLLER),
                    HeatBrewingVatMachine.class, "heat brewing vat");
        }

        HeatHatchMachine heatHatchMachine() {
            return CoalTestRig.machine(helper, origin.offset(BREWING_HEAT), HeatHatchMachine.class,
                    "brewing heat input hatch");
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        ItemBusPartMachine itemIn() {
            return CoalTestRig.itemBus(helper, origin.offset(BREWING_ITEM_IN));
        }

        ItemBusPartMachine itemOut() {
            return CoalTestRig.itemBus(helper, origin.offset(BREWING_ITEM_OUT));
        }

        FluidHatchPartMachine fluidIn() {
            return CoalTestRig.fluidHatch(helper, origin.offset(BREWING_FLUID_IN));
        }

        FluidHatchPartMachine fluidOut() {
            return CoalTestRig.fluidHatch(helper, origin.offset(BREWING_FLUID_OUT));
        }

        void fixtureHeat(long hu, int kelvin) {
            fixture(helper, heat(), hu, kelvin, "brewing vat");
        }

        void loadItem(ItemStack stack) {
            load(helper, itemIn(), stack, describe());
        }

        int fillFluid(FluidStack stack) {
            int filled = fluidIn().tank.fillInternal(stack.copy(), FluidAction.EXECUTE);
            helper.assertTrue(filled == stack.getAmount(),
                    "The brewing fluid input must accept " + stack.getAmount() + " mB " +
                            stack.getFluid() + ", took " + filled + "; " + describe());
            return filled;
        }

        int inputFluidAmount(FluidStack stack) {
            return CoalTestRig.fluidAmount(List.of(fluidIn()), stack);
        }

        int outputFluidAmount(FluidStack stack) {
            return CoalTestRig.fluidAmount(List.of(fluidOut()), stack);
        }

        void drainOutput() {
            drain(fluidOut());
        }

        int itemCount(Item item) {
            return HeatTestRig.count(itemOut().getInventory(), item);
        }

        int inputItemCount(Item item) {
            return HeatTestRig.count(itemIn().getInventory(), item);
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        String describe() {
            var machine = machine();
            return "brewing formed=" + machine.isFormed() +
                    " bankHU=" + machine.getHeatStored() + "/" + machine.getHeatCapacity() +
                    " bankT=" + machine.getTemperature() + "K logic=" +
                    machine.getRecipeLogic().getStatus() +
                    " progress=" + machine.getRecipeLogic().getProgress() + "/" +
                    machine.getRecipeLogic().getDuration();
        }
    }

    record FermenterRig(GameTestHelper helper, BlockPos origin) {

        HeatFermenterMachine machine() {
            return UtilityTestRig.machine(helper, origin.offset(FERMENTER_CONTROLLER),
                    HeatFermenterMachine.class, "heat fermenter");
        }

        HeatHatchMachine heatHatchMachine() {
            return CoalTestRig.machine(helper, origin.offset(FERMENTER_HEAT), HeatHatchMachine.class,
                    "fermenter heat input hatch");
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        ItemBusPartMachine itemIn() {
            return CoalTestRig.itemBus(helper, origin.offset(FERMENTER_ITEM_IN));
        }

        ItemBusPartMachine itemOut() {
            return CoalTestRig.itemBus(helper, origin.offset(FERMENTER_ITEM_OUT));
        }

        FluidHatchPartMachine fluidIn() {
            return CoalTestRig.fluidHatch(helper, origin.offset(FERMENTER_FLUID_IN));
        }

        FluidHatchPartMachine fluidOut() {
            return CoalTestRig.fluidHatch(helper, origin.offset(FERMENTER_FLUID_OUT));
        }

        void fixtureHeat(long hu, int kelvin) {
            fixture(helper, heat(), hu, kelvin, "fermenter");
        }

        void loadItem(ItemStack stack) {
            load(helper, itemIn(), stack, describe());
        }

        int fillFluid(FluidStack stack) {
            int filled = fluidIn().tank.fillInternal(stack.copy(), FluidAction.EXECUTE);
            helper.assertTrue(filled == stack.getAmount(),
                    "The fermenter fluid input must accept " + stack.getAmount() + " mB " +
                            stack.getFluid() + ", took " + filled + "; " + describe());
            return filled;
        }

        int inputFluidAmount(FluidStack stack) {
            return CoalTestRig.fluidAmount(List.of(fluidIn()), stack);
        }

        int outputFluidAmount(FluidStack stack) {
            return CoalTestRig.fluidAmount(List.of(fluidOut()), stack);
        }

        void drainOutput() {
            drain(fluidOut());
        }

        int itemCount(Item item) {
            return HeatTestRig.count(itemOut().getInventory(), item);
        }

        int inputItemCount(Item item) {
            return HeatTestRig.count(itemIn().getInventory(), item);
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        String describe() {
            var machine = machine();
            return "fermenter formed=" + machine.isFormed() +
                    " bankHU=" + machine.getHeatStored() + "/" + machine.getHeatCapacity() +
                    " bankT=" + machine.getTemperature() + "K logic=" +
                    machine.getRecipeLogic().getStatus() +
                    " progress=" + machine.getRecipeLogic().getProgress() + "/" +
                    machine.getRecipeLogic().getDuration();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Real high pressure solid producer, side-mounted east output
    // ---------------------------------------------------------------------------------------------

    /**
     * Places the real high pressure solid combustor with its closed roof kept as tank wall and its
     * MV heat output installed on the east wall at {@code origin + (2,1,1)}, facing east. This is
     * the documented side geometry: the producer is entirely west of the consumer, and the output
     * is adjacent to the consumer's west-wall heat input.
     */
    static SideProducerRig buildSideProducer(GameTestHelper helper, BlockPos origin) {
        String[][] aisles = {
                { "XXX", "CCC", "CCC", "CCC" },
                { "XXX", "C C", "C C", "CCC" },
                { "XXX", "CSC", "CCC", "CCC" }
        };
        Block tank = PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.get();
        Block firebox = PrimitiveCombustorBlocks.ITEM_FIREBOX.get();
        Block controllerBlock = PrimitiveCombustors.HIGH_PRESSURE_SOLID.getBlock();
        for (int z = 0; z < 3; z++) {
            for (int y = 0; y < 4; y++) {
                String row = aisles[z][y];
                for (int x = 0; x < 3; x++) {
                    BlockPos pos = origin.offset(x, y, z);
                    switch (row.charAt(x)) {
                        case 'X' -> helper.setBlock(pos, firebox.defaultBlockState());
                        case 'C' -> helper.setBlock(pos, tank.defaultBlockState());
                        case 'S' -> helper.setBlock(pos, CoalTestRig.facing(controllerBlock,
                                Direction.SOUTH));
                        default -> helper.setBlock(pos, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        BlockPos fuelBus = origin.offset(0, 0, 0);
        helper.setBlock(fuelBus, CoalTestRig.facing(GTMachines.ITEM_IMPORT_BUS[GTValues.MV].getBlock(),
                Direction.NORTH));
        BlockPos output = sideProducerOutput(origin);
        helper.setBlock(output, CoalTestRig.facing(
                ThermalMachines.HEAT_OUTPUT_HATCH[GTValues.MV].getBlock(), Direction.EAST));
        // The closed-roof centre stays a high pressure tank: never an MV output fixture there.
        helper.setBlock(origin.offset(1, 3, 1), tank.defaultBlockState());
        return new SideProducerRig(helper, origin, origin.offset(1, 1, 2), fuelBus, output);
    }

    record SideProducerRig(GameTestHelper helper, BlockPos origin, BlockPos controller,
                           BlockPos fuelBus, BlockPos output) {

        dev.stellarquantum.steam.PrimitiveCombustorMachine machine() {
            return CoalTestRig.machine(helper, controller,
                    dev.stellarquantum.steam.PrimitiveCombustorMachine.class,
                    "high pressure side producer");
        }

        HeatHatchMachine heatHatchMachine() {
            return CoalTestRig.machine(helper, output, HeatHatchMachine.class,
                    "producer east MV output hatch");
        }

        ItemBusPartMachine itemInput() {
            return CoalTestRig.itemBus(helper, fuelBus);
        }

        void loadCoal(int count) {
            var remainder = itemInput().getInventory().insertItem(0,
                    new ItemStack(net.minecraft.world.item.Items.COAL, count), false);
            helper.assertTrue(remainder.isEmpty(),
                    "The producer fuel bus must accept " + count + " coal, remainder " + remainder);
        }

        String describe() {
            var machine = machine();
            return "producer formed=" + machine.isFormed() + " T=" + machine.getTemperature() +
                    "K burning=" + machine.isBurning() + " burn=" + machine.getBurnProgress() + "/" +
                    machine.getBurnDuration() + " excessFuel=" + machine.getExcessFuel();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Shared probes
    // ---------------------------------------------------------------------------------------------

    static void fixture(GameTestHelper helper, HeatContainer heat, long hu, int kelvin, String label) {
        helper.assertTrue(hu >= 0 && hu <= heat.getHeatCapacity(),
                "The " + label + " fixture asks " + hu + " HU but the hatch holds " +
                        heat.getHeatCapacity());
        heat.changeHeat(hu - heat.getHeatStored());
        heat.setTemperature(kelvin);
        helper.assertTrue(heat.getHeatStored() == hu && heat.getTemperature() == kelvin,
                "The " + label + " heat fixture must be exact, wanted " + hu + " HU / " + kelvin +
                        " K, got " + heat.getHeatStored() + " HU / " + heat.getTemperature() + " K");
    }

    static void load(GameTestHelper helper, ItemBusPartMachine bus, ItemStack stack, String label) {
        ItemStack remaining = stack.copy();
        var inventory = bus.getInventory();
        for (int slot = 0; slot < inventory.getSlots() && !remaining.isEmpty(); slot++) {
            remaining = inventory.insertItem(slot, remaining, false);
        }
        helper.assertTrue(remaining.isEmpty(),
                "The " + label + " item input must accept " + stack + ", remainder " + remaining);
    }

    static void drain(FluidHatchPartMachine hatch) {
        for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
            FluidStack stored = hatch.tank.getFluidInTank(tank);
            if (!stored.isEmpty()) hatch.tank.drainInternal(stored, FluidAction.EXECUTE);
        }
    }

    static int tankCapacity(FluidHatchPartMachine hatch) {
        int capacity = 0;
        for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
            capacity += hatch.tank.getTankCapacity(tank);
        }
        return capacity;
    }

    static void fillToCapacity(GameTestHelper helper, FluidHatchPartMachine hatch, FluidStack stack) {
        for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
            int capacity = hatch.tank.getTankCapacity(tank);
            FluidStack request = stack.copy();
            request.setAmount(capacity);
            int put = hatch.tank.fillInternal(request, FluidAction.EXECUTE);
            helper.assertTrue(put == capacity,
                    "The output hatch must be saturated with " + capacity + " mB, took " + put);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Recipes
    // ---------------------------------------------------------------------------------------------

    static GTRecipe gtRecipe(GameTestHelper helper, String path) {
        var loaded = helper.getLevel().getRecipeManager().byKey(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("gtceu", path)).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe,
                "Missing loaded GT recipe gtceu:" + path + ", found " + loaded);
        return (GTRecipe) loaded;
    }

    static GTRecipe brewingPotato(GameTestHelper helper) {
        return gtRecipe(helper, "brewery/biomass_from_potato");
    }

    static GTRecipe brewingSapling(GameTestHelper helper) {
        return gtRecipe(helper, "brewery/biomass_from_sapling");
    }

    static GTRecipe fermentingBiomass(GameTestHelper helper) {
        return gtRecipe(helper, "fermenter/fermented_biomass");
    }

    static ItemStack ulvMachine(String path) {
        MachineDefinition definition = UlvMachines.DEFINITIONS.stream()
                .filter(candidate -> candidate.getId().getPath().equals(path))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing ULV machine definition: " + path));
        return definition.asStack();
    }

    static Item quicklimeDust() {
        return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem();
    }

    static List<String> allOwnIds() {
        List<String> ids = new ArrayList<>();
        for (CoalTestRig.RecipeLaw law : woodLaws()) ids.add(law.id());
        return List.copyOf(ids);
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe laws (GTSteam 1.9 WoodChain.java verbatim)
    // ---------------------------------------------------------------------------------------------

    private static CoalTestRig.FluidSpec fluid(
            com.gregtechceu.gtceu.api.data.chemical.material.Material material, int amount) {
        return CoalTestRig.fluid(material, amount);
    }

    static List<CoalTestRig.RecipeLaw> woodLaws() {
        return List.of(
                new CoalTestRig.RecipeLaw("heat_distillation/biomass_dry_distillation", 400, 15L, 573,
                        List.of(),
                        List.of(new CoalTestRig.ItemSpec(net.minecraft.world.item.Items.CHARCOAL, 8)),
                        List.of(fluid(GTMaterials.Biomass, 2000)),
                        List.of(fluid(dev.stellarquantum.steam.WoodChemistryMaterials.RAW_WOOD_GAS, 800),
                                fluid(dev.stellarquantum.steam.WoodChemistryMaterials.RAW_WOOD_VINEGAR, 800),
                                fluid(GTMaterials.WoodTar, 400))),
                new CoalTestRig.RecipeLaw("heat_distillation/wood_vinegar_fractionation", 800, 25L, 598,
                        List.of(), List.of(),
                        List.of(fluid(GTMaterials.WoodVinegar, 1000)),
                        List.of(fluid(GTMaterials.WoodTar, 100),
                                fluid(GTMaterials.AceticAcid, 350),
                                fluid(GTMaterials.Methanol, 300),
                                fluid(GTMaterials.Water, 250))),
                new CoalTestRig.RecipeLaw("heat_distillation/wood_gas_fractionation", 300, 10L, 573,
                        List.of(), List.of(),
                        List.of(fluid(GTMaterials.WoodGas, 1000)),
                        List.of(fluid(dev.stellarquantum.steam.CoalChemistryMaterials.METHANE_RICH_GAS, 500),
                                fluid(dev.stellarquantum.steam.CoalChemistryMaterials.ETHYLENE_RICH_GAS, 300),
                                fluid(dev.stellarquantum.steam.CoalChemistryMaterials.SYNTHESIS_GAS, 200))),
                new CoalTestRig.RecipeLaw("heat_distillation/fermented_biomass_fractionation", 300, 10L, 573,
                        List.of(), List.of(),
                        List.of(fluid(GTMaterials.FermentedBiomass, 1000)),
                        List.of(fluid(GTMaterials.Ethanol, 120),
                                fluid(GTMaterials.AceticAcid, 200),
                                fluid(GTMaterials.Creosote, 50),
                                fluid(dev.stellarquantum.steam.SteamFermentationMaterials.STILLAGE, 600))),
                new CoalTestRig.RecipeLaw("heat_distillation/wood_tar_to_creosote", 100, 20L, 598,
                        List.of(),
                        List.of(new CoalTestRig.ItemSpec(
                                ChemicalHelper.get(TagPrefix.dust,
                                        dev.stellarquantum.steam.CoalChemistryMaterials.ASPHALT).getItem(), 8)),
                        List.of(fluid(GTMaterials.WoodTar, 1000)),
                        List.of(fluid(GTMaterials.Creosote, 200))),
                new CoalTestRig.RecipeLaw("heat_distillation/calcium_acetate_slurry_recovery", 250, 15L, 573,
                        List.of(),
                        List.of(new CoalTestRig.ItemSpec(quicklimeDust(), 1)),
                        List.of(fluid(dev.stellarquantum.steam.WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY,
                                2500)),
                        List.of(fluid(GTMaterials.Acetone, 1000),
                                fluid(GTMaterials.Water, 1000),
                                fluid(GTMaterials.Methane, 1000),
                                fluid(GTMaterials.CarbonMonoxide, 1000))),
                new CoalTestRig.RecipeLaw("heat_cracking/wood_tar_steam_cracking", 80, 30L, 598,
                        List.of(), List.of(),
                        List.of(fluid(GTMaterials.WoodTar, 1000), fluid(GTMaterials.Steam, 1000)),
                        List.of(fluid(dev.stellarquantum.steam.CoalChemistryMaterials.SYNTHESIS_GAS, 1000))),
                new CoalTestRig.RecipeLaw("heat_cracking/wood_tar_hydrogen_cracking", 60, 30L, 598,
                        List.of(), List.of(),
                        List.of(fluid(GTMaterials.WoodTar, 1000), fluid(GTMaterials.Hydrogen, 100)),
                        List.of(fluid(dev.stellarquantum.steam.CoalChemistryMaterials.METHANE_RICH_GAS,
                                1000))),
                new CoalTestRig.RecipeLaw("heat_chemical/raw_wood_vinegar_purification", 400, 10L, 573,
                        List.of(), List.of(),
                        List.of(fluid(dev.stellarquantum.steam.WoodChemistryMaterials.RAW_WOOD_VINEGAR,
                                        1000),
                                fluid(dev.stellarquantum.steam.CoalChemistryMaterials.CALCIMINE, 100)),
                        List.of(fluid(GTMaterials.WoodVinegar, 850),
                                fluid(dev.stellarquantum.steam.WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY,
                                        250))),
                new CoalTestRig.RecipeLaw("heat_chemical/raw_wood_gas_purification", 400, 10L, 573,
                        List.of(), List.of(),
                        List.of(fluid(dev.stellarquantum.steam.WoodChemistryMaterials.RAW_WOOD_GAS, 1000),
                                fluid(dev.stellarquantum.steam.CoalChemistryMaterials.CALCIMINE, 100)),
                        List.of(fluid(GTMaterials.WoodGas, 850),
                                fluid(dev.stellarquantum.steam.WoodChemistryMaterials.CALCIUM_ACETATE_SLURRY,
                                        250))));
    }
}
