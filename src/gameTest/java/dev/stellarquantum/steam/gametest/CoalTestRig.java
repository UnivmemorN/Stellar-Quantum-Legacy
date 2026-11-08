package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.mojang.serialization.JsonOps;
import com.google.gson.JsonElement;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.CoalHeatRecipes;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.HeatCrackingUnitMachine;
import dev.stellarquantum.steam.HeatDistillationTowerMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.PrimitiveLignite;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.UtilityBlocks;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.stellarquantum.steam.GTSteamModern.MOD_ID;

/**
 * Shared fixtures of the coal chemistry GameTests.
 *
 * <p>Geometry. The 1.9 heat distillation tower is a vertical variety of the GTM pattern: its
 * aisles are the stacked horizontal layers, so the modern port builds it with
 * {@code FactoryBlockPattern.start(RIGHT, BACK, UP)}. With a north-facing controller at
 * {@code C} that basis maps a pattern cell {@code (char, row, aisle)} to</p>
 * <pre>
 * x = C.x + char - 1
 * z = C.z + row
 * y = C.y - 1 + aisle
 * </pre>
 * <p>The floor is aisle 0 ({@code FFF/FCF/FFF}, the centre block is C casing), the controller
 * layer is aisle 1 ({@code CSC/C#C/CCC}), the 1..8 body layers are {@code XXX/X#X/XXX} and the
 * roof is a solid {@code XXX} layer. The shipped 3x6x3 production blueprint uses template cell
 * {@code (1,1,0)} as the controller, {@code (1,0,1)} as the bottom-centre heat input and
 * {@code (0,2..5,1)} as the four single-tank fraction hatches.</p>
 *
 * <p>The heat cracking unit keeps the plain GTM basis ({@code LEFT/UP/FRONT}, aisles are depth
 * slices): a north-facing controller {@code K} maps {@code (char, row, aisle)} to
 * {@code x = K.x + 2 - char}, {@code y = K.y - 1 + row}, {@code z = K.z + 2 - aisle}. It is five
 * wide, three tall and three deep with exactly two fluid inputs in the middle slice
 * ({@code I} cells) and one fluid output on the opposite wall ({@code O}), plus the bottom-centre
 * {@code C} heat input.</p>
 *
 * <p>Every position below is derived from the source patterns; only port placement is a
 * documented adapter (the source omitted item buses on the tower, which the item-bearing dry
 * distillation recipes need).</p>
 */
final class CoalTestRig {

    /** 33x17x33 void workshop of the coal chain tests (test-owned NBT, bounded usage). */
    static final String WORKSHOP = "coal_workshop_33";
    /** The shared 1x1x1 GameTest template used by recipe-manager-only tests. */
    static final String EMPTY = "empty";

    static final int HEAT_TIER_TOWER = GTValues.HV;
    static final long TOWER_FIXTURE_HEAT = 32768L;
    static final int TOWER_FIXTURE_TEMPERATURE = 1073;
    static final int MV_HEAT_TEMPERATURE = 873;

    /**
     * Workshop origins of the three real-source consumer pairs. The producer of a pair sits four
     * blocks below the consumer origin, so its closed-roof MV output at producer origin
     * {@code (1,3,1)} is directly below the consumer's bottom-centre heat input.
     */
    static final BlockPos TOWER_ORIGIN = new BlockPos(2, 5, 2);
    static final BlockPos CRACKER_ORIGIN = new BlockPos(10, 5, 2);
    static final BlockPos CHEM_ORIGIN = new BlockPos(20, 5, 2);

    /** Producer origin of a consumer origin ({@code (0,-4,0)} for the tower). */
    static BlockPos towerProducerOrigin(BlockPos towerOrigin) {
        return towerOrigin.offset(0, -4, 0);
    }

    /** Producer origin of a cracker origin ({@code (1,-4,0)}: the cracker bottom C sits one east). */
    static BlockPos crackerProducerOrigin(BlockPos crackerOrigin) {
        return crackerOrigin.offset(1, -4, 0);
    }

    /** The closed-roof MV heat output of a producer, directly below the consumer heat input. */
    static BlockPos producerRoofOutput(BlockPos producerOrigin) {
        return producerOrigin.offset(1, 3, 1);
    }

    private CoalTestRig() {}

    // ---------------------------------------------------------------------------------------------
    // Recipe laws (1.9 CoalChain.java verbatim)
    // ---------------------------------------------------------------------------------------------

    record ItemSpec(Item item, int amount) {}

    record FluidSpec(Fluid fluid, int amount) {}

    record RecipeLaw(String id, int duration, long heatPerTick, int kelvin,
                     List<ItemSpec> itemInputs, List<ItemSpec> itemOutputs,
                     List<FluidSpec> fluidInputs, List<FluidSpec> fluidOutputs) {}

    static final List<RecipeLaw> DISTILLATION_LAWS = List.of(
            new RecipeLaw("heat_distillation/coal_dry_distillation", 1000, 15L, 573,
                    List.of(item(TagPrefix.gem, GTMaterials.Coal, 8)),
                    List.of(item(TagPrefix.gem, GTMaterials.Coke, 2)),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.RAW_COAL_GAS, 4000),
                            fluid(CoalChemistryMaterials.RAW_COAL_TAR, 4000),
                            fluid(GTMaterials.Creosote, 4000))),
            new RecipeLaw("heat_distillation/lignite_dry_distillation", 1200, 15L, 573,
                    List.of(item(TagPrefix.gem, PrimitiveLignite.LIGNITE, 8)),
                    List.of(item(TagPrefix.gem, GTMaterials.Coke, 2)),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.RAW_COAL_GAS, 6000),
                            fluid(CoalChemistryMaterials.RAW_COAL_TAR, 6000),
                            fluid(GTMaterials.Creosote, 3200))),
            new RecipeLaw("heat_distillation/sulfuric_waste_recovery", 800, 20L, 623,
                    List.of(),
                    List.of(item(TagPrefix.dust, GTMaterials.Sulfur, 4)),
                    List.of(fluid(CoalChemistryMaterials.SULFURIC_WASTE_FLUID, 4000)),
                    List.of(fluid(GTMaterials.HydrogenSulfide, 2000),
                            fluid(CoalChemistryMaterials.CALCIMINE, 1000),
                            fluid(GTMaterials.Water, 1000))),
            new RecipeLaw("heat_distillation/coal_tar_to_creosote", 100, 20L, 598,
                    List.of(),
                    List.of(item(TagPrefix.dust, CoalChemistryMaterials.ASPHALT, 8)),
                    List.of(fluid(CoalChemistryMaterials.COAL_TAR, 1000)),
                    List.of(fluid(GTMaterials.Creosote, 200))),
            new RecipeLaw("heat_distillation/coal_gas_fractionation", 300, 10L, 573,
                    List.of(),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.COAL_GAS, 1000)),
                    List.of(fluid(CoalChemistryMaterials.METHANE_RICH_GAS, 500),
                            fluid(CoalChemistryMaterials.ETHYLENE_RICH_GAS, 300),
                            fluid(CoalChemistryMaterials.SYNTHESIS_GAS, 200))),
            new RecipeLaw("heat_distillation/synthesis_gas_fractionation", 60, 20L, 573,
                    List.of(),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.SYNTHESIS_GAS, 1000)),
                    List.of(fluid(GTMaterials.Hydrogen, 600),
                            fluid(GTMaterials.CarbonMonoxide, 300),
                            fluid(GTMaterials.Methane, 100))),
            new RecipeLaw("heat_distillation/methane_rich_gas_fractionation", 40, 25L, 598,
                    List.of(),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.METHANE_RICH_GAS, 1000)),
                    List.of(fluid(GTMaterials.Methane, 700),
                            fluid(GTMaterials.LPG, 300))),
            new RecipeLaw("heat_distillation/ethylene_rich_gas_fractionation", 800, 25L, 598,
                    List.of(),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.ETHYLENE_RICH_GAS, 4000)),
                    List.of(fluid(GTMaterials.Ethylene, 2000),
                            fluid(GTMaterials.Methane, 800),
                            fluid(GTMaterials.Hydrogen, 800),
                            fluid(GTMaterials.CarbonMonoxide, 400))));

    static final List<RecipeLaw> CRACKING_LAWS = List.of(
            new RecipeLaw("heat_cracking/coal_tar_steam_cracking", 80, 30L, 598,
                    List.of(),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.COAL_TAR, 1000),
                            fluid(GTMaterials.Steam, 1000)),
                    List.of(fluid(CoalChemistryMaterials.SYNTHESIS_GAS, 1000))),
            new RecipeLaw("heat_cracking/coal_tar_hydrogen_cracking", 60, 30L, 598,
                    List.of(),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.COAL_TAR, 1000),
                            fluid(GTMaterials.Hydrogen, 100)),
                    List.of(fluid(CoalChemistryMaterials.METHANE_RICH_GAS, 1000))));

    static final List<RecipeLaw> CHEMICAL_LAWS = List.of(
            new RecipeLaw("heat_chemical/raw_coal_gas_desulfurization", 400, 10L, 573,
                    List.of(),
                    List.of(),
                    List.of(fluid(CoalChemistryMaterials.RAW_COAL_GAS, 1000),
                            fluid(CoalChemistryMaterials.CALCIMINE, 100)),
                    List.of(fluid(CoalChemistryMaterials.COAL_GAS, 850),
                            fluid(CoalChemistryMaterials.SULFURIC_WASTE_FLUID, 150))),
            new RecipeLaw("heat_chemical/raw_coal_tar_purification", 500, 10L, 573,
                    List.of(),
                    List.of(item(TagPrefix.dust, CoalChemistryMaterials.ASPHALT, 4)),
                    List.of(fluid(CoalChemistryMaterials.RAW_COAL_TAR, 1000),
                            fluid(CoalChemistryMaterials.CALCIMINE, 250)),
                    List.of(fluid(CoalChemistryMaterials.COAL_TAR, 800),
                            fluid(CoalChemistryMaterials.SULFURIC_WASTE_FLUID, 50))));

    static List<RecipeLaw> allNativeLaws() {
        List<RecipeLaw> laws = new ArrayList<>();
        laws.addAll(DISTILLATION_LAWS);
        laws.addAll(CRACKING_LAWS);
        laws.addAll(CHEMICAL_LAWS);
        return List.copyOf(laws);
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe facts and law assertions
    // ---------------------------------------------------------------------------------------------

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    static GTRecipe recipe(GameTestHelper helper, String path) {
        var loaded = helper.getLevel().getRecipeManager().byKey(id(path)).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe, "Missing loaded GT recipe " + id(path) + ", found " + loaded);
        return (GTRecipe) loaded;
    }

    static List<GTRecipe> recipesOf(GameTestHelper helper, com.gregtechceu.gtceu.api.recipe.GTRecipeType type) {
        return new ArrayList<>(helper.getLevel().getRecipeManager().getAllRecipesFor(type));
    }

    static void assertLaw(GameTestHelper helper, RecipeLaw law, GTRecipe recipe) {
        helper.assertTrue(id(law.id()).equals(recipe.getId()),
                "Expected recipe id " + id(law.id()) + ", found " + recipe.getId());
        helper.assertTrue(recipe.duration == law.duration(),
                law.id() + " must run " + law.duration() + " ticks, found " + recipe.duration);
        helper.assertTrue(heatInputOf(recipe) == law.heatPerTick(),
                law.id() + " must declare " + law.heatPerTick() + " HU/t, found " + heatInputOf(recipe));
        var condition = temperatureCondition(recipe);
        helper.assertTrue(condition != null && condition.getMinKelvin() == law.kelvin(),
                law.id() + " must declare " + law.kelvin() + " K, found " + condition);
        // No EU may survive the native port at all: no energy capability anywhere.
        helper.assertTrue(recipe.getInputEUt().isEmpty() && recipe.getOutputEUt().isEmpty(),
                law.id() + " must have no EU energy, in=" + recipe.getInputEUt() +
                        " out=" + recipe.getOutputEUt());
        for (var map : List.of(recipe.inputs, recipe.outputs, recipe.tickInputs, recipe.tickOutputs)) {
            helper.assertFalse(map.containsKey(EURecipeCapability.CAP),
                    law.id() + " must not use the EU capability");
        }
        assertItemContents(helper, law, recipe);
        assertFluidContents(helper, law, recipe);
    }

    private static void assertItemContents(GameTestHelper helper, RecipeLaw law, GTRecipe recipe) {
        helper.assertTrue(recipe.getInputContents(ItemRecipeCapability.CAP).size() == law.itemInputs().size(),
                law.id() + " must declare " + law.itemInputs().size() + " item inputs, found " +
                        summary(recipe.getInputContents(ItemRecipeCapability.CAP)));
        helper.assertTrue(recipe.getOutputContents(ItemRecipeCapability.CAP).size() == law.itemOutputs().size(),
                law.id() + " must declare " + law.itemOutputs().size() + " item outputs, found " +
                        summary(recipe.getOutputContents(ItemRecipeCapability.CAP)));
        for (ItemSpec spec : law.itemInputs()) {
            int found = inputItem(recipe, spec.item());
            helper.assertTrue(found == spec.amount(),
                    law.id() + " needs " + spec.amount() + "x " + spec.item() + " as input, found " + found);
        }
        for (ItemSpec spec : law.itemOutputs()) {
            int found = outputItem(recipe, spec.item());
            helper.assertTrue(found == spec.amount(),
                    law.id() + " must output " + spec.amount() + "x " + spec.item() + ", found " + found);
        }
    }

    private static void assertFluidContents(GameTestHelper helper, RecipeLaw law, GTRecipe recipe) {
        helper.assertTrue(recipe.getInputContents(FluidRecipeCapability.CAP).size() == law.fluidInputs().size(),
                law.id() + " must declare " + law.fluidInputs().size() + " fluid inputs, found " +
                        summary(recipe.getInputContents(FluidRecipeCapability.CAP)));
        helper.assertTrue(recipe.getOutputContents(FluidRecipeCapability.CAP).size() == law.fluidOutputs().size(),
                law.id() + " must declare " + law.fluidOutputs().size() + " fluid outputs, found " +
                        summary(recipe.getOutputContents(FluidRecipeCapability.CAP)));
        for (FluidSpec spec : law.fluidInputs()) {
            int found = inputFluid(recipe, spec.fluid());
            helper.assertTrue(found == spec.amount(),
                    law.id() + " needs " + spec.amount() + " mB " + spec.fluid() + " as input, found " + found);
        }
        for (FluidSpec spec : law.fluidOutputs()) {
            int found = outputFluid(recipe, spec.fluid());
            helper.assertTrue(found == spec.amount(),
                    law.id() + " must output " + spec.amount() + " mB " + spec.fluid() + ", found " + found);
        }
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

    /** Declared input amount of a fluid, including non-consumed catalysts. */
    static int inputFluid(GTRecipe recipe, Fluid fluid) {
        for (Content content : recipe.getInputContents(FluidRecipeCapability.CAP)) {
            if (content.getContent() instanceof FluidIngredient ingredient) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty() && stack.getFluid() == fluid) return ingredient.getAmount();
                }
            }
        }
        return 0;
    }

    static int outputFluid(GTRecipe recipe, Fluid fluid) {
        for (Content content : recipe.getOutputContents(FluidRecipeCapability.CAP)) {
            if (content.getContent() instanceof FluidIngredient ingredient) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty() && stack.getFluid() == fluid) return ingredient.getAmount();
                }
            }
        }
        return 0;
    }

    static int inputItem(GTRecipe recipe, Item item) {
        for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            if (content.getContent() instanceof SizedIngredient ingredient) {
                for (ItemStack stack : ingredient.getItems()) {
                    if (stack.is(item)) return ingredient.getAmount();
                }
            } else if (content.getContent() instanceof Ingredient ingredient) {
                for (ItemStack stack : ingredient.getItems()) {
                    if (stack.is(item)) return stack.getCount();
                }
            }
        }
        return 0;
    }

    static int outputItem(GTRecipe recipe, Item item) {
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            for (ItemStack stack : ItemRecipeCapability.CAP.of(content.getContent()).getItems()) {
                if (stack.is(item)) return stack.getCount();
            }
        }
        return 0;
    }

    private static String summary(List<Content> contents) {
        StringBuilder builder = new StringBuilder("[");
        for (Content content : contents) {
            if (builder.length() > 1) builder.append(", ");
            builder.append(content.getContent());
        }
        return builder.append(']').toString();
    }

    /** JSON and network round trip of one loaded native recipe, keeping every law value. */
    static void assertRoundTrip(GameTestHelper helper, GTRecipe recipe) {
        var jsonResult = GTRecipeSerializer.CODEC.encodeStart(JsonOps.INSTANCE, recipe);
        helper.assertTrue(jsonResult.result().isPresent(),
                "The native recipe JSON form must encode: " + recipe.getId() + ", error " +
                        jsonResult.error());
        JsonElement json = jsonResult.result().get();
        GTRecipe fromJson = GTRecipeSerializer.SERIALIZER.fromJson(recipe.getId(), json.getAsJsonObject());
        assertSerialized(helper, recipe, fromJson, "JSON");

        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        GTRecipeSerializer.SERIALIZER.toNetwork(buffer, recipe);
        GTRecipe fromNetwork = GTRecipeSerializer.SERIALIZER.fromNetwork(recipe.getId(), buffer);
        helper.assertTrue(buffer.readableBytes() == 0,
                "The native recipe network form must be fully consumed: " + recipe.getId());
        assertSerialized(helper, recipe, fromNetwork, "network");
    }

    private static void assertSerialized(GameTestHelper helper, GTRecipe original, GTRecipe restored,
                                         String route) {
        helper.assertTrue(restored.duration == original.duration &&
                        heatInputOf(restored) == heatInputOf(original),
                route + " must keep duration and HU for " + original.getId() + ", got " +
                        restored.duration + "t/" + heatInputOf(restored) + " HU");
        var before = temperatureCondition(original);
        var after = temperatureCondition(restored);
        helper.assertTrue(before != null && after != null &&
                        before.getMinKelvin() == after.getMinKelvin() && before.isReverse() == after.isReverse(),
                route + " must keep the TemperatureCondition for " + original.getId() + ", got " + after);
        helper.assertTrue(recipeFluids(restored).equals(recipeFluids(original)),
                route + " must keep every fluid input/output for " + original.getId());
        helper.assertTrue(recipeItems(restored).equals(recipeItems(original)),
                route + " must keep every item input/output for " + original.getId());
    }

    private static List<String> recipeFluids(GTRecipe recipe) {
        List<String> fluids = new ArrayList<>();
        for (FluidIngredient ingredient : RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP)) {
            for (FluidStack stack : ingredient.getStacks()) {
                fluids.add("in:" + stack.getFluid().getFluidType() + "x" + stack.getAmount());
            }
        }
        for (FluidIngredient ingredient : RecipeHelper.getOutputContents(recipe, FluidRecipeCapability.CAP)) {
            for (FluidStack stack : ingredient.getStacks()) {
                fluids.add("out:" + stack.getFluid().getFluidType() + "x" + stack.getAmount());
            }
        }
        return fluids;
    }

    private static List<String> recipeItems(GTRecipe recipe) {
        Map<String, Integer> items = new LinkedHashMap<>();
        for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            for (ItemStack stack : ItemRecipeCapability.CAP.of(content.getContent()).getItems()) {
                items.merge("in:" + stack.getItem() + "x" + stack.getCount(), 1, Integer::sum);
            }
        }
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            for (ItemStack stack : ItemRecipeCapability.CAP.of(content.getContent()).getItems()) {
                items.merge("out:" + stack.getItem() + "x" + stack.getCount(), 1, Integer::sum);
            }
        }
        return new ArrayList<>(items.keySet());
    }

    // ---------------------------------------------------------------------------------------------
    // Material / item helpers
    // ---------------------------------------------------------------------------------------------

    static ItemSpec item(TagPrefix prefix, com.gregtechceu.gtceu.api.data.chemical.material.Material material,
                         int amount) {
        ItemStack stack = ChemicalHelper.get(prefix, material);
        return new ItemSpec(stack.getItem(), amount);
    }

    static FluidSpec fluid(com.gregtechceu.gtceu.api.data.chemical.material.Material material, int amount) {
        FluidStack stack = material.getFluid(amount);
        return new FluidSpec(stack.getFluid(), amount);
    }

    static Fluid fluid(com.gregtechceu.gtceu.api.data.chemical.material.Material material) {
        return material.getFluid(1).getFluid();
    }

    static FluidStack stack(com.gregtechceu.gtceu.api.data.chemical.material.Material material, int amount) {
        return new FluidStack(fluid(material), amount);
    }

    // ---------------------------------------------------------------------------------------------
    // Heat distillation tower
    // ---------------------------------------------------------------------------------------------

    /**
     * Builds one 1.9 heat distillation tower. {@code origin} is the template's minimum corner,
     * i.e. pattern cell {@code (0,0,0)} with the north-facing controller at
     * {@code origin + (1,1,0)}; {@code bodyLayers} is the number of repeatable body aisles (1..8).
     */
    static TowerRig buildTower(GameTestHelper helper, BlockPos origin, int bodyLayers,
                               int heatTier, int fluidOutputs) {
        Block casing = GTBlocks.CASING_STEEL_SOLID.get();
        Block tankWall = UtilityBlocks.TANK_WALL.get();
        Block firebox = GTBlocks.FIREBOX_STEEL.get();
        Block controllerBlock = ThermalMachines.HEAT_DISTILLATION_TOWER.getBlock();
        BlockPos controller = origin.offset(1, 1, 0);

        // Floor (aisle 0, y = origin.y): rows z=0 FFF, z=1 FCF, z=2 FFF; the centre is C casing.
        for (int z = 0; z < 3; z++) {
            for (int x = 0; x < 3; x++) {
                BlockPos pos = towerCell(origin, x, z, 0);
                boolean centre = z == 1 && x == 1;
                helper.setBlock(pos, centre ? casing.defaultBlockState() : firebox.defaultBlockState());
            }
        }
        // Controller layer (aisle 1): rows z=0 CSC, z=1 C#C, z=2 CCC.
        for (int z = 0; z < 3; z++) {
            String pattern = switch (z) {
                case 0 -> "CSC";
                case 1 -> "C#C";
                default -> "CCC";
            };
            for (int x = 0; x < 3; x++) {
                BlockPos pos = towerCell(origin, x, z, 1);
                switch (pattern.charAt(x)) {
                    case 'C' -> helper.setBlock(pos, casing.defaultBlockState());
                    case 'S' -> helper.setBlock(pos, facing(controllerBlock, Direction.NORTH));
                    default -> helper.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
            }
        }
        // Body aisles: rows z=0 XXX, z=1 X#X, z=2 XXX.
        for (int body = 0; body < bodyLayers; body++) {
            int aisle = 2 + body;
            for (int z = 0; z < 3; z++) {
                String pattern = z == 1 ? "X#X" : "XXX";
                for (int x = 0; x < 3; x++) {
                    BlockPos pos = towerCell(origin, x, z, aisle);
                    if (pattern.charAt(x) == 'X') {
                        helper.setBlock(pos, tankWall.defaultBlockState());
                    } else {
                        helper.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        // Roof: solid XXX at aisle bodyLayers + 2.
        for (int z = 0; z < 3; z++) {
            for (int x = 0; x < 3; x++) {
                helper.setBlock(towerCell(origin, x, z, bodyLayers + 2), tankWall.defaultBlockState());
            }
        }

        // The bottom-centre C is the real lower heat input: a producer's closed roof directly
        // below it feeds the tower before any other consumer is connected. The C layer carries the
        // one fluid import and the two item buses the item-bearing dry distillation needs.
        BlockPos heatInput = origin.offset(1, 0, 1);
        BlockPos fluidInput = origin.offset(0, 1, 1);
        BlockPos itemInput = origin.offset(0, 1, 0);
        BlockPos itemOutput = origin.offset(2, 1, 0);
        helper.setBlock(heatInput, facing(
                ThermalMachines.HEAT_INPUT_HATCH[heatTier].getBlock(), Direction.UP));
        helper.setBlock(fluidInput, facing(
                GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock(), Direction.WEST));
        helper.setBlock(itemInput, facing(GTMachines.ITEM_IMPORT_BUS[GTValues.MV].getBlock(), Direction.NORTH));
        helper.setBlock(itemOutput, facing(GTMachines.ITEM_EXPORT_BUS[GTValues.MV].getBlock(), Direction.NORTH));

        // One single-tank fluid output hatch per body aisle, then one on the roof: the west edge of
        // the z=1 column is X on every body and roof layer.
        List<BlockPos> outputPositions = new ArrayList<>();
        for (int layer = 0; layer < bodyLayers + 1 && outputPositions.size() < fluidOutputs; layer++) {
            outputPositions.add(origin.offset(0, 2 + layer, 1));
        }
        for (BlockPos pos : outputPositions) {
            helper.setBlock(pos, facing(GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(), Direction.WEST));
        }
        return new TowerRig(helper, origin, controller, heatInput, fluidInput, itemInput, itemOutput,
                List.copyOf(outputPositions), heatTier, bodyLayers);
    }

    static BlockPos towerCell(BlockPos origin, int character, int row, int aisle) {
        return origin.offset(character, aisle, row);
    }

    record TowerRig(GameTestHelper helper, BlockPos origin, BlockPos controller, BlockPos heatInput,
                    BlockPos fluidInput, BlockPos itemInput, BlockPos itemOutput,
                    List<BlockPos> fluidOutputs, int heatTier, int bodyLayers) {

        HeatDistillationTowerMachine machine() {
            return CoalTestRig.machine(helper, controller, HeatDistillationTowerMachine.class,
                    "heat distillation tower");
        }

        HeatHatchMachine heatHatchMachine() {
            var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(heatInput));
            helper.assertTrue(machine instanceof HeatHatchMachine,
                    "Expected the tower heat input hatch at " + heatInput + ", found " + machine);
            HeatHatchMachine hatch = (HeatHatchMachine) machine;
            helper.assertFalse(hatch.isExport, "The tower heat part must be an input hatch");
            return hatch;
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        ItemBusPartMachine itemIn() {
            return CoalTestRig.itemBus(helper, itemInput);
        }

        ItemBusPartMachine itemOut() {
            return CoalTestRig.itemBus(helper, itemOutput);
        }

        FluidHatchPartMachine fluidIn() {
            return CoalTestRig.fluidHatch(helper, fluidInput);
        }

        List<FluidHatchPartMachine> fluidOuts() {
            List<FluidHatchPartMachine> hatches = new ArrayList<>();
            for (BlockPos pos : fluidOutputs) hatches.add(CoalTestRig.fluidHatch(helper, pos));
            return hatches;
        }

        /**
         * The real fluid export hatches of the currently formed controller, including a hatch added
         * to an extended roof. The fixed {@link #fluidOutputs} list stays valid for the shipped
         * geometry; this view follows the actual formed parts without scanning the world.
         */
        List<FluidHatchPartMachine> formedFluidOutputs() {
            List<FluidHatchPartMachine> hatches = new ArrayList<>();
            for (var part : machine().getParts()) {
                if (part instanceof FluidHatchPartMachine hatch &&
                        PartAbility.EXPORT_FLUIDS.isApplicable(part.self().getDefinition().getBlock())) {
                    hatches.add(hatch);
                }
            }
            return hatches;
        }

        void fixtureHeat(long hu, int kelvin) {
            HeatContainer heat = heat();
            helper.assertTrue(hu >= 0 && hu <= heat.getHeatCapacity(),
                    "The tower fixture asks " + hu + " HU but the hatch holds " + heat.getHeatCapacity());
            heat.changeHeat(hu - heat.getHeatStored());
            heat.setTemperature(kelvin);
            helper.assertTrue(heat.getHeatStored() == hu && heat.getTemperature() == kelvin,
                    "The tower heat fixture must be exact, wanted " + hu + " HU / " + kelvin + " K, got " +
                            heat.getHeatStored() + " HU / " + heat.getTemperature() + " K");
        }

        void loadItem(ItemStack stack) {
            ItemStack remaining = stack.copy();
            var inventory = itemIn().getInventory();
            for (int slot = 0; slot < inventory.getSlots() && !remaining.isEmpty(); slot++) {
                remaining = inventory.insertItem(slot, remaining, false);
            }
            helper.assertTrue(remaining.isEmpty(),
                    "The tower item input bus must accept " + stack + ", remainder " + remaining);
        }

        /** Fills the single real fluid input hatch; asserts the whole amount was accepted. */
        int fillFluid(FluidStack stack) {
            int filled = fluidIn().tank.fillInternal(stack.copy(), FluidAction.EXECUTE);
            helper.assertTrue(filled == stack.getAmount(),
                    "The tower fluid input must accept " + stack.getAmount() + " mB " +
                            stack.getFluid() + ", took " + filled);
            return filled;
        }

        int inputFluidAmount(FluidStack stack) {
            int amount = 0;
            for (int tank = 0; tank < fluidIn().tank.getTanks(); tank++) {
                FluidStack stored = fluidIn().tank.getFluidInTank(tank);
                if (stored.getFluid() == stack.getFluid()) amount += stored.getAmount();
            }
            return amount;
        }

        int outputFluidAmount(FluidStack stack) {
            int amount = 0;
            for (FluidHatchPartMachine hatch : fluidOuts()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (stored.getFluid() == stack.getFluid()) amount += stored.getAmount();
                }
            }
            return amount;
        }

        int itemCount(Item item) {
            return HeatTestRig.count(itemOut().getInventory(), item);
        }

        int inputItemCount(Item item) {
            return HeatTestRig.count(itemIn().getInventory(), item);
        }

        RecipeLogic logic() {
            return ((WorkableMultiblockMachine) machine()).getRecipeLogic();
        }

        String describe() {
            var machine = machine();
            return "tower formed=" + machine.isFormed() + " body=" + bodyLayers +
                    " bankHU=" + machine.getHeatStored() + "/" + machine.getHeatCapacity() +
                    " bankT=" + machine.getTemperature() + "K logic=" + machine.getRecipeLogic().getStatus() +
                    " progress=" + machine.getRecipeLogic().getProgress() + "/" +
                    machine.getRecipeLogic().getDuration();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Heat cracking unit
    // ---------------------------------------------------------------------------------------------

    /**
     * Builds one 1.9 heat cracking unit around its north-facing controller. {@code origin} is the
     * minimum corner of the 5x3x3 footprint ({@code char 4 / row 0 / aisle 2}); the controller is
     * {@code origin + (2,1,0)} and the bottom-centre C at {@code origin + (2,0,1)} is the real
     * lower heat input, directly above a producer's closed-roof MV output.
     */
    static CrackerRig buildCracker(GameTestHelper helper, BlockPos origin, int heatTier) {
        Block casing = GTBlocks.CASING_STEEL_SOLID.get();
        Block firebox = GTBlocks.FIREBOX_STEEL.get();
        Block pipe = GTBlocks.CASING_STEEL_PIPE.get();
        Block controllerBlock = ThermalMachines.HEAT_CRACKING_UNIT.getBlock();
        BlockPos controller = origin.offset(2, 1, 0);

        String[][] pattern = {
                // aisle 0 (back, z = origin.z + 2)
                { "CFCFC", "CFCFC", "CFCFC" },
                // aisle 1 (middle, z = origin.z + 1)
                { "CCCCC", "IPPPO", "CCICC" },
                // aisle 2 (front/controller, z = origin.z)
                { "CFCFC", "CFSFC", "CFCFC" }
        };
        for (int aisle = 0; aisle < 3; aisle++) {
            for (int row = 0; row < 3; row++) {
                for (int character = 0; character < 5; character++) {
                    BlockPos pos = crackerCell(origin, character, row, aisle);
                    switch (pattern[aisle][row].charAt(character)) {
                        case 'C' -> helper.setBlock(pos, casing.defaultBlockState());
                        case 'F' -> helper.setBlock(pos, firebox.defaultBlockState());
                        case 'P' -> helper.setBlock(pos, pipe.defaultBlockState());
                        case 'S' -> helper.setBlock(pos, facing(controllerBlock, Direction.NORTH));
                        default -> helper.setBlock(pos,
                                net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }

        // The pattern's two I cells are the two distinct single-tank fluid inputs; the O cell is
        // the single fluid output; the bottom-centre C is the real lower heat input.
        List<BlockPos> fluidInputs = List.of(
                origin.offset(4, 1, 1),
                origin.offset(2, 2, 1));
        BlockPos fluidOutput = origin.offset(0, 1, 1);
        BlockPos heatInput = origin.offset(2, 0, 1);
        for (BlockPos pos : fluidInputs) {
            helper.setBlock(pos, facing(GTMachines.FLUID_IMPORT_HATCH[GTValues.LV].getBlock(), Direction.NORTH));
        }
        helper.setBlock(fluidOutput, facing(GTMachines.FLUID_EXPORT_HATCH[GTValues.LV].getBlock(), Direction.SOUTH));
        helper.setBlock(heatInput, facing(ThermalMachines.HEAT_INPUT_HATCH[heatTier].getBlock(), Direction.UP));
        return new CrackerRig(helper, origin, controller, heatInput, fluidInputs, fluidOutput, heatTier);
    }

    static BlockPos crackerCell(BlockPos origin, int character, int row, int aisle) {
        return origin.offset(4 - character, row, 2 - aisle);
    }

    record CrackerRig(GameTestHelper helper, BlockPos origin, BlockPos controller, BlockPos heatInput,
                      List<BlockPos> fluidInputs, BlockPos fluidOutput, int heatTier) {

        HeatCrackingUnitMachine machine() {
            return CoalTestRig.machine(helper, controller, HeatCrackingUnitMachine.class, "heat cracking unit");
        }

        HeatHatchMachine heatHatchMachine() {
            var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(heatInput));
            helper.assertTrue(machine instanceof HeatHatchMachine,
                    "Expected the cracker heat input hatch at " + heatInput + ", found " + machine);
            return (HeatHatchMachine) machine;
        }

        HeatContainer heat() {
            return heatHatchMachine().getHeatContainer();
        }

        HeatBank bank() {
            return machine().getHeatBank();
        }

        List<FluidHatchPartMachine> fluidIns() {
            List<FluidHatchPartMachine> hatches = new ArrayList<>();
            for (BlockPos pos : fluidInputs) hatches.add(CoalTestRig.fluidHatch(helper, pos));
            return hatches;
        }

        FluidHatchPartMachine fluidOut() {
            return CoalTestRig.fluidHatch(helper, fluidOutput);
        }

        void fixtureHeat(long hu, int kelvin) {
            HeatContainer heat = heat();
            helper.assertTrue(hu >= 0 && hu <= heat.getHeatCapacity(),
                    "The cracker fixture asks " + hu + " HU but the hatch holds " + heat.getHeatCapacity());
            heat.changeHeat(hu - heat.getHeatStored());
            heat.setTemperature(kelvin);
            helper.assertTrue(heat.getHeatStored() == hu && heat.getTemperature() == kelvin,
                    "The cracker heat fixture must be exact, wanted " + hu + " HU / " + kelvin + " K, got " +
                            heat.getHeatStored() + " HU / " + heat.getTemperature() + " K");
        }

        /** Fills the two distinct single-tank input hatches; asserts each transfer. */
        void fillFluids(FluidStack first, FluidStack second) {
            var ins = fluidIns();
            helper.assertTrue(ins.size() == 2, "The cracker must have exactly two fluid input hatches");
            int firstFilled = ins.get(0).tank.fillInternal(first.copy(), FluidAction.EXECUTE);
            int secondFilled = ins.get(1).tank.fillInternal(second.copy(), FluidAction.EXECUTE);
            helper.assertTrue(firstFilled == first.getAmount() && secondFilled == second.getAmount(),
                    "The cracker fluid inputs must accept both charges, took " + firstFilled + " and " +
                            secondFilled);
        }

        int inputFluidAmount(FluidStack stack) {
            int amount = 0;
            for (FluidHatchPartMachine hatch : fluidIns()) {
                for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                    FluidStack stored = hatch.tank.getFluidInTank(tank);
                    if (stored.getFluid() == stack.getFluid()) amount += stored.getAmount();
                }
            }
            return amount;
        }

        int outputFluidAmount(FluidStack stack) {
            int amount = 0;
            for (int tank = 0; tank < fluidOut().tank.getTanks(); tank++) {
                FluidStack stored = fluidOut().tank.getFluidInTank(tank);
                if (stored.getFluid() == stack.getFluid()) amount += stored.getAmount();
            }
            return amount;
        }

        RecipeLogic logic() {
            return ((WorkableMultiblockMachine) machine()).getRecipeLogic();
        }

        String describe() {
            var machine = machine();
            return "cracker formed=" + machine.isFormed() +
                    " bankHU=" + machine.getHeatStored() + "/" + machine.getHeatCapacity() +
                    " bankT=" + machine.getTemperature() + "K logic=" + machine.getRecipeLogic().getStatus() +
                    " progress=" + machine.getRecipeLogic().getProgress() + "/" +
                    machine.getRecipeLogic().getDuration();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Steam mixer (shipped 5x3x5 production blueprint)
    // ---------------------------------------------------------------------------------------------

    /**
     * Places the shipped 5x3x5 steam mixer blueprint. {@code origin} is the minimum block corner
     * (template cell {@code (0,0,0)}): controller {@code (2,1,0)}, steam hatch {@code (2,0,0)},
     * item bus {@code (1,1,0)}, fluid input {@code (1,0,0)} and fluid output {@code (3,0,0)}.
     */
    static SteamMixerRig placeSteamMixer(GameTestHelper helper, BlockPos origin) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(id("steam_mixer"));
        var absolute = helper.absolutePos(origin);
        helper.assertTrue(template.placeInWorld(helper.getLevel(), absolute, absolute,
                        new StructurePlaceSettings(), helper.getLevel().random, 3),
                "Failed to place the published steam_mixer blueprint at " + origin);
        return new SteamMixerRig(helper, origin, origin.offset(2, 1, 0), origin.offset(2, 0, 0),
                origin.offset(1, 1, 0), origin.offset(3, 1, 0), origin.offset(1, 0, 0),
                origin.offset(3, 0, 0));
    }

    record SteamMixerRig(GameTestHelper helper, BlockPos origin, BlockPos controller, BlockPos steam,
                         BlockPos itemInput, BlockPos itemOutput, BlockPos fluidInput,
                         BlockPos fluidOutput) {

        /** Actual steam-mixer duration of the 100-tick calcimine mixer recipe: (100/4)*3/2. */
        static final int CALCIMINE_DURATION_TICKS = (100 / 4) * 3 / 2;
        /** One calcimine parallel: ceil(7 EU/t * 1.33) = 10 EU/t * 37 ticks * 2 mB/EU. */
        static final int CALCIMINE_STEAM = 740;

        SteamParallelMultiblockMachine machine() {
            return CoalTestRig.machine(helper, controller, SteamParallelMultiblockMachine.class,
                    "steam mixer");
        }

        FluidHatchPartMachine steamHatch() {
            return CoalTestRig.fluidHatch(helper, steam);
        }

        ItemBusPartMachine itemIn() {
            return CoalTestRig.itemBus(helper, itemInput);
        }

        FluidHatchPartMachine fluidIn() {
            return CoalTestRig.fluidHatch(helper, fluidInput);
        }

        FluidHatchPartMachine fluidOut() {
            return CoalTestRig.fluidHatch(helper, fluidOutput);
        }

        void fillSteam(int amount) {
            int filled = steamHatch().tank.fill(new FluidStack(GTMaterials.Steam.getFluid(1)
                    .getFluid(), amount), FluidAction.EXECUTE);
            helper.assertTrue(filled == amount,
                    "The steam mixer hatch must accept " + amount + " mB steam, took " + filled);
        }

        void fillWater(int amount) {
            int filled = fluidIn().tank.fillInternal(new FluidStack(GTMaterials.Water.getFluid(1)
                    .getFluid(), amount), FluidAction.EXECUTE);
            helper.assertTrue(filled == amount,
                    "The steam mixer fluid input must accept " + amount + " mB water, took " + filled);
        }

        void loadItem(ItemStack stack) {
            ItemStack remainder = itemIn().getInventory().insertItem(0, stack.copy(), false);
            helper.assertTrue(remainder.isEmpty(),
                    "The steam mixer item bus must accept " + stack + ", remainder " + remainder);
        }

        int itemAmount(Item item) {
            return HeatTestRig.count(itemIn().getInventory(), item);
        }

        int inputAmount(Fluid fluid) {
            return CoalTestRig.fluidAmount(List.of(fluidIn()), new FluidStack(fluid, 1));
        }

        int outputAmount(Fluid fluid) {
            return CoalTestRig.fluidAmount(List.of(fluidOut()), new FluidStack(fluid, 1));
        }

        int steamAmount() {
            return steamHatch().tank.getFluidInTank(0).getAmount();
        }

        String describe() {
            var machine = machine();
            return "steam mixer formed=" + machine.isFormed() +
                    " logic=" + machine.getRecipeLogic().getStatus() +
                    " progress=" + machine.getRecipeLogic().getProgress() + "/" +
                    machine.getRecipeLogic().getDuration() + " steam=" + steamAmount();
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Shared probes
    // ---------------------------------------------------------------------------------------------

    static ItemBusPartMachine itemBus(GameTestHelper helper, BlockPos pos) {
        return machine(helper, pos, ItemBusPartMachine.class, "item bus");
    }

    static FluidHatchPartMachine fluidHatch(GameTestHelper helper, BlockPos pos) {
        return machine(helper, pos, FluidHatchPartMachine.class, "fluid hatch");
    }

    static <T> T machine(GameTestHelper helper, BlockPos pos, Class<T> type, String label) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(type.isInstance(machine),
                "Expected the " + label + " at " + pos + ", found " + machine);
        return type.cast(machine);
    }

    /** Exact production template bounds; GameTest templates resolve through the structure manager. */
    static BlockPos templateSize(GameTestHelper helper, String name) {
        var template = helper.getLevel().getServer().getStructureManager().getOrCreate(id(name));
        var size = template.getSize();
        helper.assertTrue(size.getX() > 0 && size.getY() > 0 && size.getZ() > 0,
                "Missing production structure " + name);
        return new BlockPos(size.getX(), size.getY(), size.getZ());
    }

    /**
     * Finds the first multiblock controller inside the actual template bounds. GameTest stores a
     * template cell {@code (x,y,z)} at test-body {@code (x,y+1,z)}, so the scan covers exactly the
     * template and never a neighbouring fixture.
     */
    static <T> T findMachine(GameTestHelper helper, Class<T> type, BlockPos size) {
        for (int y = 1; y <= size.getY(); y++) {
            for (int z = 0; z < size.getZ(); z++) {
                for (int x = 0; x < size.getX(); x++) {
                    var machine = MetaMachine.getMachine(helper.getLevel(),
                            helper.absolutePos(new BlockPos(x, y, z)));
                    if (type.isInstance(machine)) return type.cast(machine);
                }
            }
        }
        return null;
    }

    /** Number of formed particles of a type attached to a multiblock controller. */
    static int partCount(WorkableMultiblockMachine machine, Class<?> type) {
        int count = 0;
        for (var part : machine.getParts()) {
            if (type.isInstance(part)) count++;
        }
        return count;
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

    static FluidHatchPartMachine exportHatch(GameTestHelper helper, BlockPos pos) {
        return fluidHatch(helper, pos);
    }

    /** Drains the whole content of a single-tank output hatch and returns it. */
    static FluidStack drain(FluidHatchPartMachine hatch) {
        FluidStack stored = hatch.tank.getFluidInTank(0);
        if (stored.isEmpty()) return FluidStack.EMPTY;
        return hatch.tank.drainInternal(stored.copy(), FluidAction.EXECUTE);
    }

    static int fill(FluidHatchPartMachine hatch, FluidStack stack) {
        return hatch.tank.fillInternal(stack.copy(), FluidAction.EXECUTE);
    }

    /** Drains exactly {@code amount} mB of {@code fluid} from one real single-tank hatch. */
    static FluidStack drain(FluidHatchPartMachine hatch, Fluid fluid, int amount) {
        FluidStack stored = hatch.tank.getFluidInTank(0);
        if (stored.isEmpty() || stored.getFluid() != fluid) return FluidStack.EMPTY;
        return hatch.tank.drainInternal(new FluidStack(fluid, amount), FluidAction.EXECUTE);
    }

    /** Total amount of {@code stack}'s fluid across a fixed list of real single-tank hatches. */
    static int fluidAmount(List<FluidHatchPartMachine> hatches, FluidStack stack) {
        int amount = 0;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                FluidStack stored = hatch.tank.getFluidInTank(tank);
                if (stored.getFluid() == stack.getFluid()) amount += stored.getAmount();
            }
        }
        return amount;
    }

    /** Drains exactly {@code amount} mB of {@code fluid} from the first hatches that hold it. */
    static int drainFluid(List<FluidHatchPartMachine> hatches, Fluid fluid, int amount) {
        int left = amount;
        for (FluidHatchPartMachine hatch : hatches) {
            for (int tank = 0; tank < hatch.tank.getTanks() && left > 0; tank++) {
                FluidStack stored = hatch.tank.getFluidInTank(tank);
                if (stored.getFluid() != fluid) continue;
                FluidStack request = new FluidStack(fluid, Math.min(left, stored.getAmount()));
                left -= hatch.tank.drainInternal(request, FluidAction.EXECUTE).getAmount();
            }
        }
        return amount - left;
    }

    /** Fills exactly {@code amount} mB into one real single-tank hatch with an amount assert. */
    static void fillHatch(GameTestHelper helper, FluidHatchPartMachine hatch, Fluid fluid, int amount) {
        fillHatch(helper, hatch, new FluidStack(fluid, amount));
    }

    /** Fills a whole {@link FluidStack} into one real single-tank hatch with an amount assert. */
    static void fillHatch(GameTestHelper helper, FluidHatchPartMachine hatch, FluidStack stack) {
        int filled = hatch.tank.fillInternal(stack.copy(), FluidAction.EXECUTE);
        helper.assertTrue(filled == stack.getAmount(),
                "The real fluid hatch must accept " + stack.getAmount() + " mB " + stack.getFluid() +
                        ", took " + filled);
    }

    // ---------------------------------------------------------------------------------------------
    // Real high pressure solid producer (three-column firebox floor, closed tank roof)
    // ---------------------------------------------------------------------------------------------

    /**
     * Places the production high pressure solid combustor with an MV output hatch in the middle of
     * its closed roof. {@code origin} is the 3x4x3 minimum corner; a separate item fuel bus sits
     * on the firebox floor and the controller is the middle of the front wall.
     */
    static ProducerRig buildHighPressureProducer(GameTestHelper helper, BlockPos origin) {
        String[][] aisles = {
                { "XXX", "CCC", "CCC", "CCC" },
                { "XXX", "C C", "C C", "CCC" },
                { "XXX", "CSC", "CCC", "CCC" }
        };
        Block tank = dev.stellarquantum.steam.PrimitiveCombustorBlocks.HIGH_PRESSURE_TANK.get();
        Block firebox = dev.stellarquantum.steam.PrimitiveCombustorBlocks.ITEM_FIREBOX.get();
        Block controllerBlock = dev.stellarquantum.steam.PrimitiveCombustors.HIGH_PRESSURE_SOLID.getBlock();
        for (int z = 0; z < 3; z++) {
            for (int y = 0; y < 4; y++) {
                String row = aisles[z][y];
                for (int x = 0; x < 3; x++) {
                    BlockPos pos = origin.offset(x, y, z);
                    switch (row.charAt(x)) {
                        case 'X' -> helper.setBlock(pos, firebox.defaultBlockState());
                        case 'C' -> helper.setBlock(pos, tank.defaultBlockState());
                        case 'S' -> helper.setBlock(pos, facing(controllerBlock, Direction.SOUTH));
                        default -> helper.setBlock(pos,
                                net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        BlockPos fuelBus = origin.offset(0, 0, 0);
        BlockPos output = origin.offset(1, 3, 1);
        BlockPos controller = origin.offset(1, 1, 2);
        helper.setBlock(fuelBus, facing(GTMachines.ITEM_IMPORT_BUS[GTValues.MV].getBlock(), Direction.NORTH));
        helper.setBlock(output, facing(ThermalMachines.HEAT_OUTPUT_HATCH[GTValues.MV].getBlock(),
                Direction.UP));
        return new ProducerRig(helper, origin, controller, fuelBus, output);
    }

    record ProducerRig(GameTestHelper helper, BlockPos origin, BlockPos controller, BlockPos fuelBus,
                       BlockPos output) {

        dev.stellarquantum.steam.PrimitiveCombustorMachine machine() {
            return CoalTestRig.machine(helper, controller,
                    dev.stellarquantum.steam.PrimitiveCombustorMachine.class, "high pressure producer");
        }

        HeatHatchMachine heatHatchMachine() {
            return CoalTestRig.machine(helper, output, HeatHatchMachine.class, "producer output hatch");
        }

        ItemBusPartMachine itemInput() {
            return CoalTestRig.itemBus(helper, fuelBus);
        }

        void loadCoal(int count) {
            ItemStack remainder = itemInput().getInventory().insertItem(0,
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

    static String materialPath(com.gregtechceu.gtceu.api.data.chemical.material.Material material) {
        return material.getResourceLocation().getPath();
    }
}
