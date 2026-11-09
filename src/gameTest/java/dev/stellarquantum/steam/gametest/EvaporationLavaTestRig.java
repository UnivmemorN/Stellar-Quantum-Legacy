package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import dev.stellarquantum.steam.PrimitiveCombustors;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared fixtures of the evaporation pond, heat lava furnace and steam lava furnace GameTests.
 *
 * <p>Every positive fixture is a shipped production blueprint, placed verbatim inside the shared
 * {@link CoalTestRig#WORKSHOP} void. The pure-blueprint formation cases keep both original LV
 * hatches; fixture cases replace only the documented adapter hatches before formation: an EV heat
 * hatch when a case needs 873 K, and the HV fluid input hatch that can hold the 32000 mB salt-water
 * charge (an LV input hatch is one 8000 mB tank). The blueprint geometry, bed cells, firebox and
 * casing layout are never rebuilt in a test template.</p>
 */
final class EvaporationLavaTestRig {

    static final String WORKSHOP = CoalTestRig.WORKSHOP;
    static final int EV = GTValues.EV;
    static final int HV = GTValues.HV;
    static final long EV_HEAT_CAPACITY = HeatHatchMachine.capacityForTier(EV);
    static final long HV_HEAT_CAPACITY = HeatHatchMachine.capacityForTier(HV);

    static final Item SALT = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt).getItem();
    static final Item STONE_DUST = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone).getItem();
    static final Fluid SALT_WATER = GTMaterials.SaltWater.getFluid();
    static final Fluid LAVA = GTMaterials.Lava.getFluid();
    static final Fluid STEAM = GTMaterials.Steam.getFluid();

    private EvaporationLavaTestRig() {}

    // ---------------------------------------------------------------------------------------------
    // Blueprint placement and controller discovery
    // ---------------------------------------------------------------------------------------------

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(dev.stellarquantum.steam.GTSteamModern.MOD_ID, path);
    }

    static void placeBlueprint(GameTestHelper helper, String blueprint, BlockPos origin) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(id(blueprint));
        var absolute = helper.absolutePos(origin);
        helper.assertTrue(template.getSize().getX() > 0 && template.placeInWorld(helper.getLevel(),
                        absolute, absolute, new StructurePlaceSettings(), helper.getLevel().random, 3),
                "Failed to place the shipped blueprint " + blueprint + " at " + origin);
    }

    static BlockPos blueprintSize(GameTestHelper helper, String blueprint) {
        return CoalTestRig.templateSize(helper, blueprint);
    }

    /** One shipped blueprint placed at a test-body origin. */
    record Placed(GameTestHelper helper, String blueprint, String definition, BlockPos origin, BlockPos size) {

        BlockPos pos(int x, int y, int z) {
            return origin.offset(x, y, z);
        }

        WorkableMultiblockMachine machine() {
            ResourceLocation expected = id(definition);
            for (int y = 0; y <= size.getY(); y++) {
                for (int z = 0; z < size.getZ(); z++) {
                    for (int x = 0; x < size.getX(); x++) {
                        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos(x, y, z)));
                        if (machine instanceof WorkableMultiblockMachine workable && workable.getDefinition() != null
                                && expected.equals(workable.getDefinition().getId())) {
                            return workable;
                        }
                    }
                }
            }
            throw new AssertionError("The shipped " + blueprint + " blueprint has no " + definition +
                    " controller inside " + size);
        }

        void assertFormed(String label) {
            helper.assertTrue(machine().isFormed(), "The shipped " + label + " blueprint must form at " + origin);
        }

        String describe() {
            WorkableMultiblockMachine machine = machine();
            var logic = machine.getRecipeLogic();
            String bank = machine instanceof IHeatConsumer consumer
                    ? " bankHU=" + consumer.getHeatBank().getHeatStored() + "/" +
                            consumer.getHeatBank().getHeatCapacity() + " bankT=" +
                            consumer.getHeatBank().getTemperature() + "K"
                    : "";
            return blueprint + " formed=" + machine.isFormed() + bank + " logic=" + logic.getStatus() +
                    " progress=" + logic.getProgress() + "/" + logic.getDuration();
        }
    }

    static Placed place(GameTestHelper helper, String blueprint, String definition, BlockPos origin) {
        BlockPos size = blueprintSize(helper, blueprint);
        placeBlueprint(helper, blueprint, origin);
        return new Placed(helper, blueprint, definition, origin, size);
    }

    // ---------------------------------------------------------------------------------------------
    // Pond
    // ---------------------------------------------------------------------------------------------

    record PondRig(Placed placed, int tier, int size, boolean fixtureHeat) {

        GameTestHelper helper() {
            return placed.helper();
        }

        WorkableMultiblockMachine machine() {
            return placed.machine();
        }

        HeatContainer heat() {
            return heatHatch(helper(), placed.pos(1, 0, 1), false).getHeatContainer();
        }

        FluidHatchPartMachine fluidIn() {
            return fluidHatch(helper(), placed.pos(size - 2, 1, 1));
        }

        ItemBusPartMachine itemOut() {
            return itemBus(helper(), placed.pos(1, 1, 1));
        }

        HeatBank bank() {
            return EvaporationLavaTestRig.bank(machine());
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        /** Fixture heat for recipe-law cases; the natural test never calls this. */
        void setFixtureHeat(long hu, int kelvin) {
            EvaporationLavaTestRig.fixtureHeat(helper(), heat(), hu, kelvin);
        }

        void fillSaltWater(int amount) {
            fill(helper(), fluidIn(), SALT_WATER, amount);
        }

        int saltWater() {
            return fluidAmount(List.of(fluidIn()), SALT_WATER);
        }

        int salt() {
            return HeatTestRig.count(itemOut().getInventory(), SALT);
        }

        void fillOutput() {
            HeatTestRig.fillOutputBacking(itemOut().getInventory(), SALT);
        }

        String describe() {
            return "pond tier=" + tier + " " + placed.describe() + " saltWater=" + saltWater() +
                    " salt=" + salt();
        }
    }

    /**
     * Places a shipped pond blueprint. The default upgrades both documented adapter hatches for
     * fixture cases: an EV heat input hatch (873 K fixtures and the 96000 HU charge) and an HV
     * fluid input hatch (32000 mB salt water). A caller that only needs the large fluid charge
     * passes {@code largeFluidInput = true} with {@code heatFixture = false}, keeping the shipped
     * LV heat hatch; the pure-blueprint formations pass false/false and keep both original hatches.
     */
    static PondRig placePond(GameTestHelper helper, BlockPos origin, int tier, boolean heatFixture) {
        return placePond(helper, origin, tier, heatFixture, heatFixture);
    }

    static PondRig placePond(GameTestHelper helper, BlockPos origin, int tier, boolean heatFixture,
                             boolean largeFluidInput) {
        int size = 2 * tier + 3;
        String blueprint = tier == 1 ? "heat_evaporation_pond" : "heat_evaporation_pond_tier_" + tier;
        Placed placed = place(helper, blueprint, "heat_evaporation_pond", origin);
        if (largeFluidInput) {
            helper.setBlock(origin.offset(size - 2, 1, 1), CoalTestRig.facing(
                    GTMachines.FLUID_IMPORT_HATCH[HV].getBlock(), Direction.NORTH));
        }
        if (heatFixture) {
            helper.setBlock(origin.offset(1, 0, 1), CoalTestRig.facing(
                    ThermalMachines.HEAT_INPUT_HATCH[EV].getBlock(), Direction.DOWN));
        }
        return new PondRig(placed, tier, size, heatFixture);
    }

    // ---------------------------------------------------------------------------------------------
    // Heat lava furnace
    // ---------------------------------------------------------------------------------------------

    record LavaRig(Placed placed) {

        GameTestHelper helper() {
            return placed.helper();
        }

        WorkableMultiblockMachine machine() {
            return placed.machine();
        }

        HeatContainer heat() {
            return heatHatch(helper(), placed.pos(0, 1, 1), false).getHeatContainer();
        }

        ItemBusPartMachine itemIn() {
            return itemBus(helper(), placed.pos(0, 1, 0));
        }

        FluidHatchPartMachine fluidOut() {
            return fluidHatch(helper(), placed.pos(2, 1, 0));
        }

        HeatBank bank() {
            return EvaporationLavaTestRig.bank(machine());
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        void setFixtureHeat(long hu, int kelvin) {
            EvaporationLavaTestRig.fixtureHeat(helper(), heat(), hu, kelvin);
        }

        void load(ItemStack stack) {
            loadItems(helper(), itemIn(), stack);
        }

        int lava() {
            return fluidAmount(List.of(fluidOut()), LAVA);
        }

        void fillOutput() {
            var hatch = fluidOut();
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                int capacity = hatch.tank.getTankCapacity(tank);
                var stack = new FluidStack(LAVA, capacity);
                helper().assertTrue(hatch.tank.fillInternal(stack, FluidAction.EXECUTE) == capacity,
                        "The heat lava fluid output must be saturable");
            }
        }

        String describe() {
            return "heat_lava " + placed.describe() + " lava=" + lava();
        }
    }

    static LavaRig placeHeatLava(GameTestHelper helper, BlockPos origin, int heatTier) {
        Placed placed = place(helper, "heat_lava_furnace", "heat_lava_furnace", origin);
        helper.setBlock(origin.offset(0, 1, 1), CoalTestRig.facing(
                ThermalMachines.HEAT_INPUT_HATCH[heatTier].getBlock(), Direction.WEST));
        return new LavaRig(placed);
    }

    // ---------------------------------------------------------------------------------------------
    // Steam lava furnace
    // ---------------------------------------------------------------------------------------------

    record SteamLavaRig(Placed placed) {

        GameTestHelper helper() {
            return placed.helper();
        }

        WorkableMultiblockMachine machine() {
            return placed.machine();
        }

        FluidHatchPartMachine steam() {
            return fluidHatch(helper(), placed.pos(0, 0, 0));
        }

        ItemBusPartMachine itemIn() {
            return itemBus(helper(), placed.pos(0, 1, 0));
        }

        FluidHatchPartMachine fluidOut() {
            return fluidHatch(helper(), placed.pos(2, 1, 2));
        }

        RecipeLogic logic() {
            return machine().getRecipeLogic();
        }

        void fillSteam(int amount) {
            steam().tank.fill(new FluidStack(STEAM, amount), FluidAction.EXECUTE);
        }

        int steamAmount() {
            return steam().tank.getFluidInTank(0).getAmount();
        }

        void load(ItemStack stack) {
            loadItems(helper(), itemIn(), stack);
        }

        int lava() {
            return fluidAmount(List.of(fluidOut()), LAVA);
        }

        String describe() {
            return "steam_lava " + placed.describe() + " lava=" + lava() + " steam=" + steamAmount();
        }
    }

    static SteamLavaRig placeSteamLava(GameTestHelper helper, BlockPos origin) {
        return new SteamLavaRig(place(helper, "steam_lava_furnace", "steam_lava_furnace", origin));
    }

    // ---------------------------------------------------------------------------------------------
    // Producers (real heat sources, never a fuel or HU fixture in the natural cases)
    // ---------------------------------------------------------------------------------------------

    /**
     * High pressure solid producer whose closed-roof LV output is the pond's bottom heat input.
     *
     * <p>The high pressure profile's declared 873 K ceiling is naturally clipped to the LV output
     * hatch's 673 K limit by the combustor's own {@code min(T + 2, maxOutputTemperature)} warm-up,
     * while every tick still burns at the full 1200 HU/t. The builder always installs the profile's
     * MV heat hatch facing east, so the top cell is replaced by an upward-facing LV output hatch
     * immediately after building and before any formation wait. That cell sits at pond
     * origin + (1, -1, 1), directly below the pond's fresh downward heat input.</p>
     */
    static PrimitiveThermalRig.ProducerRig buildPondProducer(GameTestHelper helper, BlockPos origin) {
        BlockPos controller = origin.offset(1, 1, 0);
        BlockPos topCell = PrimitiveThermalRig.producerCell(controller, 1, 3, 1);
        var rig = PrimitiveThermalRig.buildProducer(helper,
                PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID, controller, List.of(topCell));
        helper.setBlock(topCell, CoalTestRig.facing(
                ThermalMachines.HEAT_OUTPUT_HATCH[GTValues.LV].getBlock(), Direction.UP));
        return rig;
    }

    /** High pressure solid producer with an east-facing side output hatch for the lava furnace. */
    static PrimitiveThermalRig.ProducerRig buildLavaProducer(GameTestHelper helper, BlockPos origin) {
        BlockPos controller = origin.offset(1, 1, 0);
        return PrimitiveThermalRig.buildProducer(helper, PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID,
                controller, List.of(PrimitiveThermalRig.producerCell(controller, 0, 1, 1)));
    }

    // ---------------------------------------------------------------------------------------------
    // Probes
    // ---------------------------------------------------------------------------------------------

    static HeatHatchMachine heatHatch(GameTestHelper helper, BlockPos pos, boolean export) {
        return PrimitiveThermalRig.heatHatch(helper, pos, export);
    }

    static ItemBusPartMachine itemBus(GameTestHelper helper, BlockPos pos) {
        return CoalTestRig.itemBus(helper, pos);
    }

    static FluidHatchPartMachine fluidHatch(GameTestHelper helper, BlockPos pos) {
        return CoalTestRig.fluidHatch(helper, pos);
    }

    static HeatBank bank(WorkableMultiblockMachine machine) {
        if (!(machine instanceof IHeatConsumer consumer)) {
            throw new AssertionError("The native HU controller " +
                    (machine.getDefinition() == null ? "?" : machine.getDefinition().getId()) +
                    " must be a heat consumer");
        }
        return consumer.getHeatBank();
    }

    static void fixtureHeat(GameTestHelper helper, HeatContainer heat, long hu, int kelvin) {
        helper.assertTrue(hu >= 0 && hu <= heat.getHeatCapacity(),
                "The fixture asks " + hu + " HU but the hatch holds " + heat.getHeatCapacity());
        heat.changeHeat(hu - heat.getHeatStored());
        heat.setTemperature(kelvin);
        helper.assertTrue(heat.getHeatStored() == hu && heat.getTemperature() == kelvin,
                "The fixture must be exact, wanted " + hu + " HU / " + kelvin + " K, got " +
                        heat.getHeatStored() + " HU / " + heat.getTemperature() + " K");
    }

    static void loadItems(GameTestHelper helper, ItemBusPartMachine bus, ItemStack stack) {
        ItemStack remaining = stack.copy();
        var inventory = bus.getInventory();
        for (int slot = 0; slot < inventory.getSlots() && !remaining.isEmpty(); slot++) {
            remaining = inventory.insertItem(slot, remaining, false);
        }
        helper.assertTrue(remaining.isEmpty(), "The item bus must accept " + stack + ", remainder " + remaining);
    }

    static void fill(GameTestHelper helper, FluidHatchPartMachine hatch, Fluid fluid, int amount) {
        int filled = hatch.tank.fillInternal(new FluidStack(fluid, amount), FluidAction.EXECUTE);
        helper.assertTrue(filled == amount, "The fluid hatch must accept " + amount + " mB of " + fluid +
                ", took " + filled);
    }

    static int fluidAmount(List<FluidHatchPartMachine> hatches, Fluid fluid) {
        int total = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                FluidStack stored = hatch.tank.getFluidInTank(tank);
                if (stored.getFluid() == fluid) total += stored.getAmount();
            }
        }
        return total;
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe probes
    // ---------------------------------------------------------------------------------------------

    static GTRecipe recipe(GameTestHelper helper, String path) {
        return CoalTestRig.recipe(helper, path);
    }

    static List<GTRecipe> recipesOf(GameTestHelper helper,
                                    com.gregtechceu.gtceu.api.recipe.GTRecipeType type) {
        return CoalTestRig.recipesOf(helper, type);
    }

    static long heatInput(GTRecipe recipe) {
        return CoalTestRig.heatInputOf(recipe);
    }

    static int temperature(GTRecipe recipe) {
        var condition = CoalTestRig.temperatureCondition(recipe);
        return condition == null ? -1 : condition.getMinKelvin();
    }

    static void assertLaw(GameTestHelper helper, GTRecipe recipe, String id, int duration, long heat,
                          int kelvin) {
        helper.assertTrue(id.equals(recipe.getId().toString()),
                "Expected recipe id " + id + ", found " + recipe.getId());
        helper.assertTrue(recipe.duration == duration,
                id + " must run " + duration + " ticks, found " + recipe.duration);
        helper.assertTrue(heatInput(recipe) == heat,
                id + " must consume " + heat + " HU/t, found " + heatInput(recipe));
        helper.assertTrue(temperature(recipe) == kelvin,
                id + " must require " + kelvin + " K, found " + temperature(recipe) + " K");
        assertNoEu(helper, recipe, id);
    }

    static void assertNoEu(GameTestHelper helper, GTRecipe recipe, String label) {
        helper.assertTrue(recipe.getInputEUt().isEmpty() && recipe.getOutputEUt().isEmpty() &&
                        recipe.getInputContents(EURecipeCapability.CAP).isEmpty() &&
                        recipe.getTickInputContents(EURecipeCapability.CAP).isEmpty(),
                label + " must declare no EU at all");
    }

    static List<Content> contents(GTRecipe recipe, Item item) {
        List<Content> found = new ArrayList<>();
        for (Content content : recipe.getOutputContents(
                com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP)) {
            var ingredient = com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP
                    .of(content.content);
            ItemStack[] stacks = ingredient.getItems();
            if (stacks.length == 1 && stacks[0].is(item)) found.add(content);
        }
        return found;
    }

    static String describe(Content content) {
        return content == null ? "null" :
                content.chance + "/" + content.maxChance + " boost " + content.tierChanceBoost;
    }

    static Block block(String path) {
        Block block = ForgeRegistries.BLOCKS.getValue(id(path));
        return block == null ? Blocks.AIR : block;
    }

    static BlockPos findBlock(GameTestHelper helper, Placed placed, Block wanted) {
        for (int y = 0; y < placed.size().getY(); y++) {
            for (int z = 0; z < placed.size().getZ(); z++) {
                for (int x = 0; x < placed.size().getX(); x++) {
                    BlockPos pos = placed.pos(x, y, z);
                    if (helper.getBlockState(pos).is(wanted)) return pos;
                }
            }
        }
        return null;
    }

    static Block casing() {
        return GTBlocks.CASING_STEEL_SOLID.get();
    }

    static Block firebox() {
        return GTBlocks.FIREBOX_STEEL.get();
    }

    static Block bronzeCasing() {
        return GTBlocks.CASING_BRONZE_BRICKS.get();
    }

    static Block controllerBlock(String definitionPath) {
        return switch (definitionPath) {
            case "heat_evaporation_pond" -> ThermalMachines.HEAT_EVAPORATION_POND.getBlock();
            case "heat_lava_furnace" -> ThermalMachines.HEAT_LAVA_FURNACE.getBlock();
            case "steam_lava_furnace" ->
                    dev.stellarquantum.steam.SteamMachines.STEAM_LAVA_FURNACE.getBlock();
            default -> throw new IllegalArgumentException(definitionPath);
        };
    }

    static boolean isFormed(WorkableMultiblockMachine machine) {
        return machine.isFormed();
    }
}
