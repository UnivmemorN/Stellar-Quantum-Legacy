package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.mojang.serialization.JsonOps;
import com.google.gson.JsonElement;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.IndustrialCombustorFuels;
import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import dev.stellarquantum.steam.SteamRubberMaterials;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The heat chemical reactor: real structure, the seven audited native-HU recipes, exact HU and
 * duration laws, catalyst retention, blocked outputs and the real high-pressure preheat chain.
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HeatChemicalReactorTest {

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 300)
    public static void theReactorFormsFromTheAuditedPatternAndPoolsItsRealHeatHatch(GameTestHelper helper) {
        BlockPos controller = new BlockPos(7, 2, 2);
        var rig = PrimitiveThermalRig.buildChem(helper, controller, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                "Waiting for the heat chemical reactor; " + rig.describe())).thenExecute(() -> {
            helper.assertTrue(rig.machine().getHeatCapacity() ==
                            dev.stellarquantum.steam.HeatHatchMachine.capacityForTier(
                                    PrimitiveThermalRig.HEAT_TIER_CHEM),
                    "The reactor bank capacity must be the real fixture hatch capacity, found " +
                            rig.machine().getHeatCapacity());
            helper.assertTrue(rig.machine().getHeatBank().getContainers().size() == 1,
                    "The reactor must pool the real heat input hatch container");
            helper.assertTrue(rig.machine().getHeatBank().getContainers().contains(rig.heat()),
                    "The bank must point at the actual hatch HeatContainer");
            rig.fixtureHeat(1000, 600);
            helper.assertTrue(rig.machine().getHeatStored() == 1000 && rig.machine().getTemperature() == 600,
                    "The controller readouts must follow the real hatch, found HU=" +
                            rig.machine().getHeatStored() + " T=" + rig.machine().getTemperature() + "K");
            rig.fixtureHeat(0, 293);
        }).thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE)
    public static void theSevenNativeRecipesCarryTheirExactRawHuKelvinAndDurationData(GameTestHelper helper) {
        List<GTRecipe> recipes = nativeRecipes(helper);
        helper.assertTrue(recipes.size() == 7,
                "The native heat chemical map must hold exactly the seven audited recipes, found " +
                        recipes.size());
        Map<Integer, List<GTRecipe>> byDuration = new HashMap<>();
        for (GTRecipe recipe : recipes) {
            byDuration.computeIfAbsent(recipe.duration, key -> new ArrayList<>()).add(recipe);
            // No EU may survive the native port: no input, output or tick EU capability at all.
            helper.assertTrue(recipe.getInputEUt().isEmpty() && recipe.getOutputEUt().isEmpty(),
                    "A native HU recipe must have no EU energy: " + recipe.getId() + " in=" +
                            recipe.getInputEUt() + " out=" + recipe.getOutputEUt());
            for (var map : List.of(recipe.inputs, recipe.outputs, recipe.tickInputs, recipe.tickOutputs)) {
                helper.assertFalse(map.containsKey(EURecipeCapability.CAP),
                        "A native HU recipe must not use the EU capability: " + recipe.getId());
            }
            var condition = HeatTestRig.temperatureCondition(recipe);
            helper.assertTrue(condition != null,
                    "Every native HU recipe must carry a TemperatureCondition: " + recipe.getId());
            helper.assertTrue(HeatTestRig.heatInputOf(recipe) == 14 || HeatTestRig.heatInputOf(recipe) == 30,
                    "Native HU is 14 or 30 per tick, found " + HeatTestRig.heatInputOf(recipe) +
                            " in " + recipe.getId());
            helper.assertTrue(condition.getMinKelvin() == 573 || condition.getMinKelvin() == 673,
                    "Native temperature is 573 or 673 K, found " + condition.getMinKelvin() +
                            " in " + recipe.getId());
        }
        helper.assertTrue(byDuration.getOrDefault(100, List.of()).size() == 1 &&
                        byDuration.getOrDefault(200, List.of()).size() == 1 &&
                        byDuration.getOrDefault(400, List.of()).size() == 1 &&
                        byDuration.getOrDefault(20, List.of()).size() == 2 &&
                        byDuration.getOrDefault(5, List.of()).size() == 2,
                "The audited durations are 100/200/400 once and 20/5 twice, found " +
                        byDuration.keySet());

        GTRecipe pulp = byDuration.get(100).get(0);
        assertRaw(helper, pulp, 100, 14, 573);
        helper.assertTrue(inputFluid(pulp, fluid(GTMaterials.Water)) == 3000,
                "Rubber pulp needs 3000 mB water, found " + inputFluid(pulp, fluid(GTMaterials.Water)));
        helper.assertTrue(outputFluid(pulp, fluid(SteamRubberMaterials.RUBBER_PULP)) == 3000,
                "Rubber pulp must output 3000 mB");
        helper.assertTrue(inputItem(pulp, GTItems.STICKY_RESIN.asStack().getItem()) == 3,
                "Rubber pulp needs three sticky resin");
        helper.assertTrue(inputItem(pulp, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona).getItem()) == 1,
                "Rubber pulp needs one trona dust");

        GTRecipe whey = byDuration.get(200).get(0);
        assertRaw(helper, whey, 200, 14, 573);
        helper.assertTrue(inputFluid(whey, fluid(SteamRubberMaterials.RUBBER_PULP)) == 1000,
                "The whey route needs 1000 mB raw rubber pulp");
        helper.assertTrue(inputItem(whey, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt).getItem()) == 2,
                "The whey route needs two salt dust");
        helper.assertTrue(inputItem(whey, ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron).getItem()) == 1,
                "The whey route keeps one iron rod catalyst");
        helper.assertTrue(outputFluid(whey, fluid(SteamRubberMaterials.RAW_RUBBER_WHEY)) == 1000,
                "The whey route outputs 1000 mB whey");
        helper.assertTrue(outputItem(whey,
                ChemicalHelper.get(TagPrefix.ingot, SteamRubberMaterials.RAW_RUBBER_PRECIPITATE).getItem()) == 2,
                "The whey route outputs two precipitate ingots");

        GTRecipe acid = byDuration.get(400).get(0);
        assertRaw(helper, acid, 400, 30, 673);
        helper.assertTrue(inputFluid(acid, fluid(GTMaterials.AceticAcid)) == 2002,
                "The acid route keeps 2002 mB acetic acid as a non-consumed catalyst");
        helper.assertTrue(inputFluid(acid, fluid(GTMaterials.Water)) == 1000,
                "The acid route needs 1000 mB water");
        helper.assertTrue(inputItem(acid, GTItems.STICKY_RESIN.asStack().getItem()) == 3 &&
                        inputItem(acid, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt).getItem()) == 2,
                "The acid route needs three resin and two salt");

        for (GTRecipe recipe : byDuration.get(20)) {
            assertRaw(helper, recipe, 20, 30, 673);
            if (inputFluid(recipe, fluid(SteamRubberMaterials.LATEX)) == 1000) {
                helper.assertTrue(outputItem(recipe,
                                ChemicalHelper.get(TagPrefix.dust, SteamRubberMaterials.LATEX).getItem()) == 1,
                        "The hot latex route outputs one latex dust");
                helper.assertTrue(inputFluid(recipe, fluid(GTMaterials.SulfuricAcid)) == 200,
                        "The hot latex route keeps 200 mB sulfuric acid");
            } else {
                helper.assertTrue(inputFluid(recipe, fluid(SteamRubberMaterials.RESIN)) == 1000 &&
                                outputItem(recipe,
                                        ChemicalHelper.get(TagPrefix.dust, SteamRubberMaterials.RESIN).getItem()) == 1,
                        "The hot resin route outputs one resin dust");
            }
        }
        for (GTRecipe recipe : byDuration.get(5)) {
            assertRaw(helper, recipe, 5, 30, 673);
            helper.assertTrue(inputFluid(recipe, fluid(GTMaterials.AceticAcid)) == 200,
                    "The fast acid route keeps 200 mB acetic acid");
        }
        assertRoundTrips(helper, recipes);
        helper.succeed();
    }

    /**
     * The modifier rejection is exercised on a formed reactor with a valid heat consumer and real
     * inputs, never by passing {@code null} (which the first type guard would already reject and
     * which would prove nothing about the missing HU/t and temperature guards). A real native
     * recipe on the very same machine is the positive control: if the consumer, temperature or
     * inputs were the problem it would also be rejected.
     */
    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 400)
    public static void aRecipeWithoutNativeHuOrTemperatureIsRejectedOnAFormedReactorWithValidInputs(
            GameTestHelper helper) {
        BlockPos controller = new BlockPos(7, 2, 2);
        var rig = PrimitiveThermalRig.buildChem(helper, controller, true);
        GTRecipe plain = syntheticRecipe("gametest_plain_recipe", 0L, 0);
        GTRecipe heatOnly = syntheticRecipe("gametest_heat_without_temperature", 14L, 0);
        GTRecipe temperatureOnly = syntheticRecipe("gametest_temperature_without_heat", 0L, 573);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                "Waiting for the heat chemical reactor")).thenExecute(() -> {
                    rig.fixtureHeat(2000, 573);
                    rig.loadItem(new ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 8));
                    rig.loadItem(GTItems.STICKY_RESIN.asStack(3));
                    rig.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona));
                    helper.assertTrue(rig.fillFluid(new FluidStack(
                                    fluid(GTMaterials.Water), 3000)) == 3000,
                            "The formed reactor must take the real recipe inputs; " + rig.describe());
                    var modifier = dev.stellarquantum.steam.NativeHeatProcessing.recipeModifier(1);
                    // GTRecipeType prefixes every registered path with the recipe type path.
                    // Report a missing fixture through helper.assertTrue: a raw AssertionError
                    // escaping the callback aborts the whole GameTest server instead of failing
                    // only this test.
                    var realOptional = nativeRecipes(helper).stream()
                            .filter(recipe -> recipe.getId().getPath()
                                    .equals("heat_chemical/sticky_resin_to_pulp"))
                            .findFirst();
                    helper.assertTrue(realOptional.isPresent(),
                            "The loaded native recipe heat_chemical/sticky_resin_to_pulp must exist");
                    var real = realOptional.get();
                    helper.assertTrue(modifier.applyModifier(rig.machine(), real) != null,
                            "Positive control: the formed reactor with its inputs must accept a real " +
                                    "native HU recipe; " + rig.describe());
                    helper.assertTrue(modifier.applyModifier(rig.machine(), plain) == null,
                            "A recipe without native HU/t and temperature must be rejected instead of " +
                                    "running for free");
                    helper.assertTrue(modifier.applyModifier(rig.machine(), heatOnly) == null,
                            "A recipe with HU/t but no TemperatureCondition must be rejected");
                    helper.assertTrue(modifier.applyModifier(rig.machine(), temperatureOnly) == null,
                            "A recipe with a TemperatureCondition but no native HU/t must be rejected");
                }).thenSucceed();
    }

    /** Raw recipe with the requested native HU/t and/or temperature declaration. */
    private static GTRecipe syntheticRecipe(String path, long heatPerTick, int kelvin) {
        var builder = com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder.of(
                        ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", path),
                        GTRecipeTypes.FURNACE_RECIPES)
                .duration(20)
                .inputItems(new ItemStack(net.minecraft.world.item.Items.COBBLESTONE))
                .outputItems(new ItemStack(net.minecraft.world.item.Items.STONE));
        if (heatPerTick > 0L) {
            builder.tickInput.put(dev.stellarquantum.steam.heat.HeatRecipeCapability.CAP,
                    dev.stellarquantum.steam.heat.HeatRecipeCapability.makeHeatContent(heatPerTick));
        }
        if (kelvin > 0) {
            builder.addCondition(new dev.stellarquantum.steam.heat.TemperatureCondition(kelvin));
        }
        return builder.buildRawRecipe();
    }

    private static void assertRaw(GameTestHelper helper, GTRecipe recipe, int duration, long hu, int kelvin) {
        helper.assertTrue(recipe.duration == duration,
                "Expected duration " + duration + ", found " + recipe.duration + " in " + recipe.getId());
        helper.assertTrue(HeatTestRig.heatInputOf(recipe) == hu,
                "Expected " + hu + " HU/t, found " + HeatTestRig.heatInputOf(recipe) + " in " + recipe.getId());
        var condition = HeatTestRig.temperatureCondition(recipe);
        helper.assertTrue(condition != null && condition.getMinKelvin() == kelvin,
                "Expected " + kelvin + " K, found " + condition + " in " + recipe.getId());
    }

    /** Declared input amount of a fluid, including chance-0 non-consumed catalysts. */
    private static int inputFluid(GTRecipe recipe, Fluid fluid) {
        for (Content content : recipe.getInputContents(FluidRecipeCapability.CAP)) {
            if (content.getContent() instanceof FluidIngredient ingredient) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty() && stack.getFluid() == fluid) return ingredient.getAmount();
                }
            }
        }
        return 0;
    }

    private static int outputFluid(GTRecipe recipe, Fluid fluid) {
        for (Content content : recipe.getOutputContents(FluidRecipeCapability.CAP)) {
            if (content.getContent() instanceof FluidIngredient ingredient) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty() && stack.getFluid() == fluid) return ingredient.getAmount();
                }
            }
        }
        return 0;
    }

    /** Declared input amount of an item, including chance-0 non-consumed catalysts. */
    private static int inputItem(GTRecipe recipe, Item item) {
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

    private static int outputItem(GTRecipe recipe, Item item) {
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            for (ItemStack stack : ItemRecipeCapability.CAP.of(content.getContent()).getItems()) {
                if (stack.is(item)) return stack.getCount();
            }
        }
        return 0;
    }

    private static void assertRoundTrips(GameTestHelper helper, List<GTRecipe> recipes) {
        for (GTRecipe recipe : recipes) {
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
    }

    private static void assertSerialized(GameTestHelper helper, GTRecipe original, GTRecipe restored,
                                         String route) {
        helper.assertTrue(restored.duration == original.duration &&
                        HeatTestRig.heatInputOf(restored) == HeatTestRig.heatInputOf(original),
                route + " must keep duration and HU for " + original.getId() + ", got " +
                        restored.duration + "t/" + HeatTestRig.heatInputOf(restored) + " HU");
        var before = HeatTestRig.temperatureCondition(original);
        var after = HeatTestRig.temperatureCondition(restored);
        helper.assertTrue(before != null && after != null &&
                        before.getMinKelvin() == after.getMinKelvin() && before.isReverse() == after.isReverse(),
                route + " must keep the TemperatureCondition for " + original.getId() + ", got " + after);
        helper.assertTrue(recipeFluids(restored).equals(recipeFluids(original)),
                route + " must keep every fluid input/output for " + original.getId());
    }

    private static List<String> recipeFluids(GTRecipe recipe) {
        List<String> fluids = new ArrayList<>();
        for (FluidIngredient ingredient : RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP)) {
            for (FluidStack stack : ingredient.getStacks()) {
                fluids.add("in:" + stack.getFluid().getFluidType().toString() + "x" + stack.getAmount());
            }
        }
        for (FluidIngredient ingredient : RecipeHelper.getOutputContents(recipe, FluidRecipeCapability.CAP)) {
            for (FluidStack stack : ingredient.getStacks()) {
                fluids.add("out:" + stack.getFluid().getFluidType().toString() + "x" + stack.getAmount());
            }
        }
        return fluids;
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 400)
    public static void theReactorConsumesExactHuForTheExactDurationAtTheRequiredTemperature(
            GameTestHelper helper) {
        BlockPos controller = new BlockPos(7, 2, 2);
        var rig = PrimitiveThermalRig.buildChem(helper, controller, true);
        // GTM clears lastRecipe during idle, so snapshot the applied recipe while still working.
        GTRecipe[] applied = new GTRecipe[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                "Waiting for the heat chemical reactor")).thenExecute(() -> {
                    rig.fixtureHeat(2000, 573);
                    rig.loadItem(GTItems.STICKY_RESIN.asStack(3));
                    rig.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona));
                    helper.assertTrue(rig.fillFluid(new FluidStack(fluid(GTMaterials.Water), 3000)) == 3000,
                            "The fluid input hatch must take 3000 mB water; " + rig.describe());
                }).thenWaitUntil(() -> {
                    var last = rig.logic().getLastRecipe();
                    helper.assertTrue(rig.logic().isActive() && last != null,
                            "Waiting for the native recipe while it is still active; " + rig.describe());
                    applied[0] = last;
                }).thenWaitUntil(() -> helper.assertTrue(
                        rig.outputFluid().getFluid() == fluid(SteamRubberMaterials.RUBBER_PULP) &&
                                rig.outputFluid().getAmount() == 3000,
                        "Waiting for 3000 mB raw rubber pulp; " + rig.describe())).thenExecute(() -> {
            var last = applied[0];
            helper.assertTrue(last != null && last.duration == 100,
                    "The applied recipe must run exactly 100 ticks at the required temperature, got " +
                            (last == null ? "none" : last.duration) + "; " + rig.describe());
            helper.assertTrue(HeatTestRig.heatInputOf(last) == 14,
                    "The applied recipe must consume exactly 14 HU/t; " + rig.describe());
            helper.assertTrue(last.parallels == 1,
                    "The reactor parallel limit is one, found " + last.parallels + "; " + rig.describe());
            var managerRecipe = helper.getLevel().getRecipeManager().byKey(
                    ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam",
                            "heat_chemical/sticky_resin_to_pulp"))
                    .orElse(null);
            helper.assertTrue(managerRecipe instanceof GTRecipe original && original.duration == 100 &&
                            HeatTestRig.heatInputOf(original) == 14 &&
                            HeatTestRig.temperatureCondition(original) != null &&
                            HeatTestRig.temperatureCondition(original).getMinKelvin() == 573,
                    "The recipe manager's native recipe must stay unmodified after a run; found " +
                            managerRecipe);
            helper.assertTrue(rig.machine().getHeatStored() == 2000 - 100L * 14L,
                    "100 working ticks must consume exactly 1400 HU, stored " +
                            rig.machine().getHeatStored() + "; " + rig.describe());
            helper.assertTrue(HeatTestRig.count(rig.itemIn().getInventory(), GTItems.STICKY_RESIN.asStack()
                            .getItem()) == 0 &&
                            HeatTestRig.count(rig.itemIn().getInventory(),
                                    ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona).getItem()) == 0,
                    "All three sticky resin and the trona must be consumed; " + rig.describe());
            helper.assertTrue(rig.fluidAmount(new FluidStack(fluid(GTMaterials.Water), 1)) == 0,
                    "All 3000 mB water must be consumed; " + rig.describe());
            helper.assertTrue(rig.machine().getTemperature() == 573,
                    "The fixture temperature must stay 573 K; " + rig.describe());
        }).thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 700)
    public static void theTemperatureConditionIsInclusiveAndHigherTemperatureAppliesThePointNineBonus(
            GameTestHelper helper) {
        BlockPos coldController = new BlockPos(3, 2, 2);
        BlockPos hotController = new BlockPos(11, 2, 2);
        var cold = PrimitiveThermalRig.buildChem(helper, coldController, true);
        var hot = PrimitiveThermalRig.buildChem(helper, hotController, true);
        // GTM clears lastRecipe during idle, so capture the applied recipe while it still works.
        GTRecipe[] hotApplied = new GTRecipe[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(cold.machine().isFormed() &&
                hot.machine().isFormed(), "Waiting for both reactors")).thenExecute(() -> {
                    cold.fixtureHeat(2000, 572);
                    cold.loadItem(GTItems.STICKY_RESIN.asStack(3));
                    cold.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona));
                    cold.fillFluid(new FluidStack(fluid(GTMaterials.Water), 3000));
                    hot.fixtureHeat(2000, 873);
                    hot.fillFluid(new FluidStack(fluid(SteamRubberMaterials.LATEX), 1000));
                    hot.fillFluid(new FluidStack(fluid(GTMaterials.SulfuricAcid), 200));
                }).thenWaitUntil(() -> {
                    var last = hot.logic().getLastRecipe();
                    helper.assertTrue(hot.logic().isActive() && last != null,
                            "Waiting for the 873 K bonus recipe while it is still active; " +
                                    hot.describe());
                    hotApplied[0] = last;
                }).thenIdle(40).thenExecute(() -> {
                    helper.assertFalse(cold.logic().isActive(),
                            "572 K must not start the 573 K recipe; " + cold.describe());
                    helper.assertTrue(cold.machine().getHeatStored() == 2000,
                            "A failed temperature startup must not consume HU; " + cold.describe());
                    helper.assertTrue(HeatTestRig.count(cold.itemIn().getInventory(),
                                    GTItems.STICKY_RESIN.asStack().getItem()) == 3 &&
                                    HeatTestRig.count(cold.itemIn().getInventory(),
                                            ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona).getItem()) == 1,
                            "A failed temperature startup must not consume items; " + cold.describe());
                    cold.fixtureHeat(2000, 573);
                }).thenWaitUntil(() -> helper.assertTrue(
                        cold.outputFluid().getFluid() == fluid(SteamRubberMaterials.RUBBER_PULP) &&
                                cold.outputFluid().getAmount() == 3000,
                        "573 K must start the inclusive recipe; " + cold.describe()))
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(hot.itemOut().getInventory(),
                        ChemicalHelper.get(TagPrefix.dust, SteamRubberMaterials.LATEX).getItem()) == 1,
                        "The 873 K bonus recipe must complete; " + hot.describe()))
                .thenExecute(() -> {
                    var last = hotApplied[0];
                    helper.assertTrue(last != null && last.duration == 18,
                            "At 873 K a 673 K / 20-tick recipe must be 20*0.9 = 18 ticks, got " +
                                    (last == null ? "none" : last.duration) + "; " + hot.describe());
                    helper.assertTrue(hot.machine().getHeatStored() == 2000 - 18L * 30L,
                            "18 working ticks must consume exactly 540 HU, stored " +
                                    hot.machine().getHeatStored() + "; " + hot.describe());
                    helper.assertTrue(hot.fluidAmount(new FluidStack(fluid(GTMaterials.SulfuricAcid), 1)) == 200,
                            "The 200 mB sulfuric acid catalyst must stay untouched; " + hot.describe());
                }).thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 900)
    public static void catalystAmountsAreExactAndAPartialAcidChargeMustNotStartTheRoute(
            GameTestHelper helper) {
        BlockPos rodController = new BlockPos(5, 2, 2);
        BlockPos acidController = new BlockPos(10, 2, 7);
        var rod = PrimitiveThermalRig.buildChem(helper, rodController, true);
        var acid = PrimitiveThermalRig.buildChem(helper, acidController, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(rod.machine().isFormed() &&
                acid.machine().isFormed(), "Waiting for both reactors")).thenExecute(() -> {
                    rod.fixtureHeat(3000, 573);
                    rod.fillFluid(new FluidStack(fluid(SteamRubberMaterials.RUBBER_PULP), 1000));
                    rod.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt, 2));
                    rod.loadItem(ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron));
                    acid.fixtureHeat(15000, 673);
                    acid.fillFluid(new FluidStack(fluid(GTMaterials.Water), 1000));
                    acid.fillFluid(new FluidStack(fluid(GTMaterials.AceticAcid), 2001));
                    acid.loadItem(GTItems.STICKY_RESIN.asStack(3));
                    acid.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt, 2));
                }).thenIdle(40).thenExecute(() -> {
                    helper.assertFalse(acid.logic().isActive(),
                            "2001 mB acetic acid must not satisfy the 2002 mB catalyst; " + acid.describe());
                    helper.assertTrue(acid.fluidAmount(new FluidStack(fluid(GTMaterials.Water), 1)) == 1000,
                            "A failed catalyst check must not consume water; " + acid.describe());
                    helper.assertTrue(acid.machine().getHeatStored() == 15000,
                            "A failed catalyst check must not consume HU; " + acid.describe());
                    helper.assertTrue(HeatTestRig.count(acid.itemIn().getInventory(),
                            GTItems.STICKY_RESIN.asStack().getItem()) == 3,
                            "A failed catalyst check must not consume resin; " + acid.describe());
                    helper.assertTrue(acid.fillFluid(new FluidStack(fluid(GTMaterials.AceticAcid), 1)) == 1,
                            "The last missing mB must be accepted");
                }).thenWaitUntil(() -> helper.assertTrue(
                        HeatTestRig.count(rod.itemOut().getInventory(), ChemicalHelper.get(TagPrefix.ingot,
                                SteamRubberMaterials.RAW_RUBBER_PRECIPITATE).getItem()) == 2 &&
                                HeatTestRig.count(rod.itemIn().getInventory(), ChemicalHelper.get(TagPrefix.rod,
                                        GTMaterials.Iron).getItem()) == 1,
                        "The iron rod catalyst must stay exactly one while the whey route completes; " +
                                rod.describe())).thenWaitUntil(() -> helper.assertTrue(
                        acid.outputFluid().getFluid() == fluid(SteamRubberMaterials.RAW_RUBBER_WHEY) &&
                                acid.outputFluid().getAmount() == 1000,
                        "The 2002 mB acid route must complete; " + acid.describe())).thenExecute(() -> {
                    int acidKept = acid.fluidAmount(new FluidStack(fluid(GTMaterials.AceticAcid), 1));
                    helper.assertTrue(acidKept == 2002,
                            "The 2002 mB acetic acid catalyst must stay untouched, found " +
                                    acidKept + " mB; " + acid.describe());
                    helper.assertTrue(rod.fluidAmount(new FluidStack(
                                    fluid(SteamRubberMaterials.RUBBER_PULP), 1)) == 0,
                            "The whey route must consume its 1000 mB pulp; " + rod.describe());
                    helper.assertTrue(acid.machine().getHeatStored() == 15000 - 400L * 30L,
                            "The 400-tick acid route must consume exactly 12000 HU, stored " +
                                    acid.machine().getHeatStored() + "; " + acid.describe());
                }).thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 900)
    public static void saturatedItemOrFluidOutputsConsumeNothingAndResumeAfterDraining(
            GameTestHelper helper) {
        BlockPos itemController = new BlockPos(3, 2, 2);
        BlockPos fluidController = new BlockPos(10, 2, 2);
        var item = PrimitiveThermalRig.buildChem(helper, itemController, true);
        var fluid = PrimitiveThermalRig.buildChem(helper, fluidController, true);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(item.machine().isFormed() &&
                fluid.machine().isFormed(), "Waiting for both reactors")).thenExecute(() -> {
                    item.fixtureHeat(2000, 673);
                    for (int slot = 0; slot < item.itemOut().getInventory().getSlots(); slot++) {
                        item.itemOut().getInventory().setStackInSlot(slot, new ItemStack(
                                net.minecraft.world.item.Items.IRON_NUGGET, 64));
                    }
                    item.fillFluid(new FluidStack(fluid(SteamRubberMaterials.LATEX), 1000));
                    item.fillFluid(new FluidStack(fluid(GTMaterials.SulfuricAcid), 200));
                    fluid.fixtureHeat(2000, 573);
                    fluid.fillFluidOutputsToCapacity(new FluidStack(fluid(GTMaterials.Water), 1));
                    fluid.loadItem(GTItems.STICKY_RESIN.asStack(3));
                    fluid.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona));
                    fluid.fillFluid(new FluidStack(fluid(GTMaterials.Water), 3000));
                }).thenIdle(60).thenExecute(() -> {
                    helper.assertTrue(HeatTestRig.count(item.itemOut().getInventory(),
                            net.minecraft.world.item.Items.IRON_NUGGET) == 64 *
                            item.itemOut().getInventory().getSlots(),
                            "A saturated item output must keep its contents, no voiding; " + item.describe());
                    helper.assertTrue(item.fluidAmount(new FluidStack(
                                    fluid(SteamRubberMaterials.LATEX), 1)) == 1000,
                            "A saturated item output must not consume latex; " + item.describe());
                    helper.assertTrue(item.machine().getHeatStored() == 2000,
                            "A saturated item output must not consume HU; " + item.describe());
                    helper.assertTrue(fluid.machine().getHeatStored() == 2000 &&
                                    fluid.fluidAmount(new FluidStack(fluid(GTMaterials.Water), 1)) == 3000,
                            "A saturated fluid output must not consume water or HU; " + fluid.describe());
                    helper.assertTrue(HeatTestRig.count(fluid.itemIn().getInventory(),
                            GTItems.STICKY_RESIN.asStack().getItem()) == 3,
                            "A saturated fluid output must not consume the resin; " + fluid.describe());
                    for (int slot = 0; slot < item.itemOut().getInventory().getSlots(); slot++) {
                        item.itemOut().getInventory().setStackInSlot(slot, ItemStack.EMPTY);
                    }
                    fluid.drainFluidOutputs();
                }).thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(item.itemOut().getInventory(),
                        ChemicalHelper.get(TagPrefix.dust, SteamRubberMaterials.LATEX).getItem()) == 1,
                        "The item-output recipe must resume after draining; " + item.describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        fluid.outputFluid().getFluid() == fluid(SteamRubberMaterials.RUBBER_PULP) &&
                                fluid.outputFluid().getAmount() == 3000,
                        "The fluid-output recipe must resume after draining; " + fluid.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(item.fluidAmount(new FluidStack(
                                    fluid(GTMaterials.SulfuricAcid), 1)) == 200,
                            "After draining, only the 200 mB acid catalyst may remain; " + item.describe());
                    helper.assertTrue(HeatTestRig.count(fluid.itemIn().getInventory(),
                                    GTItems.STICKY_RESIN.asStack().getItem()) == 0,
                            "The resumed fluid route must consume its resin and trona; " + fluid.describe());
                }).thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 2500)
    public static void theRealHighPressureChainPreheatsTo873AndRunsThreeContinuousCycles(
            GameTestHelper helper) {
        BlockPos producerController = new BlockPos(4, 2, 2);
        BlockPos chemController = new BlockPos(7, 2, 2);
        var producer = PrimitiveThermalRig.buildProducer(helper,
                PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID, producerController,
                List.of(new BlockPos(5, 2, 3)));
        final PrimitiveThermalRig.ChemRig[] chemRig = new PrimitiveThermalRig.ChemRig[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "Waiting for the producer before the reactor is installed; " + producer.describe()))
                .thenExecute(() -> producer.load(new ItemStack(net.minecraft.world.item.Items.COAL, 8)))
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().getTemperature() >= 873,
                        "Preheating the producer before the reactor input is installed; " +
                                producer.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(producer.bank().getHeatStored() > 0,
                            "The preheated output hatch must hold HU; " + producer.describe());
                    helper.assertTrue(producer.bank().getTemperature() == 873,
                            "The high pressure source must preheat to 873 K; " + producer.describe());
                })
                .thenExecute(() -> {
                    // Only now install the consumer: the work order rule is preheat before connect.
                    chemRig[0] = PrimitiveThermalRig.buildChem(helper, chemController, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(chemRig[0].machine().isFormed(),
                        "Waiting for the reactor after the preheated source; " + chemRig[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(
                        chemRig[0].machine().getTemperature() >= 800 &&
                                chemRig[0].machine().getHeatStored() > 0,
                        "The reactor must receive the preheated HU/T from the attached output hatch; " +
                                chemRig[0].describe()))
                .thenExecute(() -> {
                    var chem = chemRig[0];
                    helper.assertTrue(chem.fillFluid(new FluidStack(
                                    fluid(SteamRubberMaterials.LATEX), 3000)) == 3000,
                            "The reactor fluid input must take three cycles of latex");
                    helper.assertTrue(chem.fillFluid(new FluidStack(
                                    fluid(GTMaterials.SulfuricAcid), 200)) == 200,
                            "The reactor fluid input must keep the 200 mB acid catalyst");
                })
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(
                        chemRig[0].itemOut().getInventory(), ChemicalHelper.get(TagPrefix.dust,
                                SteamRubberMaterials.LATEX).getItem()) == 3,
                        "Three continuous real-heat cycles must produce three latex dust; " +
                                chemRig[0].describe()))
                .thenExecute(() -> {
                    var chem = chemRig[0];
                    var producerMachine = producer.machine();
                    int latexLeft = chem.fluidAmount(new FluidStack(
                            fluid(SteamRubberMaterials.LATEX), 1));
                    helper.assertTrue(latexLeft == 0,
                            "Three cycles must consume all 3000 mB latex, found " + latexLeft + " mB; " +
                                    chem.describe());
                    helper.assertTrue(chem.fluidAmount(new FluidStack(
                                    fluid(GTMaterials.SulfuricAcid), 1)) == 200,
                            "Only the 200 mB acid catalyst may remain after three cycles; " +
                                    chem.describe());
                    helper.assertTrue(producerMachine.getBurnProgress() > 0 ||
                                    HeatTestRig.count(producer.itemInput().getInventory(),
                                            net.minecraft.world.item.Items.COAL) > 0,
                            "The source must still have fuel or an active burn after three cycles; " +
                                    producer.describe());
                    helper.assertTrue(producerMachine.getTemperature() >= 800 &&
                                    chem.machine().getTemperature() >= 800,
                            "The real chain must stay hot without fixture writes; producer " +
                                    producer.describe() + " reactor " + chem.describe());
                    helper.assertTrue(chem.machine().getHeatStored() > 0 &&
                                    chem.machine().getHeatStored() <= chem.machine().getHeatCapacity(),
                            "The reactor bank must stay within its real hatch capacity; " + chem.describe());
                })
                .thenSucceed();
    }

    /**
     * The same three-cycle chain, but fed by a real HIGH_PRESSURE_FLUID producer instead of the
     * natural solid fuel source. The fluid fuel is the long-burning 1.9 semi-fluid heavy fuel row,
     * provisioned as a finite deterministic supply large enough for the whole bounded run, so the
     * real warm-up to 873 K happens without any fixture write.
     */
    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 2500)
    public static void theRealHighPressureFluidChainPreheatsTo873AndRunsThreeContinuousCycles(
            GameTestHelper helper) {
        BlockPos producerController = new BlockPos(4, 2, 2);
        BlockPos chemController = new BlockPos(7, 2, 2);
        var producer = PrimitiveThermalRig.buildProducer(helper,
                PrimitiveCombustorProfile.HIGH_PRESSURE_FLUID, producerController,
                List.of(new BlockPos(5, 2, 3)));
        var fuel = semiFluidFuel(helper);
        final PrimitiveThermalRig.ChemRig[] chemRig = new PrimitiveThermalRig.ChemRig[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed(),
                        "Waiting for the fluid producer before the reactor is installed; " +
                                producer.describe()))
                .thenExecute(() -> helper.assertTrue(producer.fillFuel(fuel) == fuel.getAmount(),
                        "The fluid producer must take its real " + fuel.getAmount() +
                                " mB semi-fluid fuel; " + producer.describe()))
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isBurning(),
                        "Waiting for the real fluid fuel to ignite; " + producer.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(producer.machine().getCurrentHeatPerTick() == 1200,
                            "HIGH pressure fluid nominal heat must be 1200 HU/t; " + producer.describe());
                    helper.assertTrue(producer.machine().getBurnDuration() > 0,
                            "A real fluid ignition must expose a burn duration; " + producer.describe());
                })
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().getTemperature() >= 873,
                        "Preheating the fluid producer before the reactor input is installed; " +
                                producer.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(producer.bank().getHeatStored() > 0 &&
                                    producer.bank().getTemperature() == 873,
                            "The high pressure fluid source must preheat to 873 K; " + producer.describe());
                    // Only now install the consumer: the work order rule is preheat before connect.
                    chemRig[0] = PrimitiveThermalRig.buildChem(helper, chemController, true);
                })
                .thenWaitUntil(() -> helper.assertTrue(chemRig[0].machine().isFormed(),
                        "Waiting for the reactor after the preheated fluid source; " +
                                chemRig[0].describe()))
                .thenWaitUntil(() -> helper.assertTrue(chemRig[0].machine().getTemperature() >= 800 &&
                                chemRig[0].machine().getHeatStored() > 0,
                        "The reactor must receive the preheated fluid HU/T; " + chemRig[0].describe()))
                .thenExecute(() -> {
                    var chem = chemRig[0];
                    helper.assertTrue(chem.fillFluid(new FluidStack(
                                    fluid(SteamRubberMaterials.LATEX), 3000)) == 3000,
                            "The reactor fluid input must take three cycles of latex");
                    helper.assertTrue(chem.fillFluid(new FluidStack(
                                    fluid(GTMaterials.SulfuricAcid), 200)) == 200,
                            "The reactor fluid input must keep the 200 mB acid catalyst");
                })
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(
                        chemRig[0].itemOut().getInventory(), ChemicalHelper.get(TagPrefix.dust,
                                SteamRubberMaterials.LATEX).getItem()) == 3,
                        "Three continuous real fluid-heat cycles must produce three latex dust; " +
                                chemRig[0].describe()))
                // The third product only proves the recipes finished, not that the source is on a
                // steady burning tick: a heavy-fuel batch can end and reignite exactly on the
                // sampled tick, leaving the legitimate 872 K ignition gap before the next +2 K
                // warm-up. Snapshot the finished products without asserting the transient burn.
                .thenExecute(() -> {
                    var chem = chemRig[0];
                    helper.assertTrue(chem.fluidAmount(new FluidStack(
                                    fluid(SteamRubberMaterials.LATEX), 1)) == 0,
                            "Three cycles must consume all 3000 mB latex; " + chem.describe());
                    helper.assertTrue(chem.fluidAmount(new FluidStack(
                                    fluid(GTMaterials.SulfuricAcid), 1)) == 200,
                            "Only the 200 mB acid catalyst may remain after three fluid-heat cycles; " +
                                    chem.describe());
                    helper.assertTrue(producer.fuelAmount() > 0,
                            "The finite paid heavy-fuel supply must still hold fuel after three cycles; " +
                                    producer.describe());
                    helper.assertTrue(chem.machine().getTemperature() >= 800,
                            "The reactor must stay at or above 800 K without fixture writes; " +
                                    chem.describe());
                    helper.assertTrue(chem.machine().getHeatStored() > 0 &&
                                    chem.machine().getHeatStored() <= chem.machine().getHeatCapacity(),
                            "The reactor bank must stay within its real hatch capacity; " + chem.describe());
                })
                // Then let the legitimate next burn heat up in the real world: wait, without any
                // write or refill, for a running 1200 HU/t burn to reach the exact 873 K source
                // ceiling while paid fuel still covers the next batch and the reactor keeps its
                // 800 K working floor. The burning +2 K/t high-pressure warm-up resolves this
                // within a tick; the 2500-tick GameTest timeout bounds the wait.
                .thenWaitUntil(() -> {
                    var producerMachine = producer.machine();
                    var chemMachine = chemRig[0].machine();
                    helper.assertTrue(producerMachine.isBurning() &&
                                    producerMachine.getCurrentHeatPerTick() == 1200 &&
                                    producerMachine.getTemperature() == 873 &&
                                    producerMachine.getBurnProgress() < producerMachine.getBurnDuration() &&
                                    producer.fuelAmount() > 0 &&
                                    chemMachine.getTemperature() >= 800,
                            "Waiting for a real running 1200 HU/t burn to warm the fluid source " +
                                    "back to 873 K with residual paid fuel and the reactor still at " +
                                    "or above 800 K; producer " + producer.describe() +
                                    " reactor " + chemRig[0].describe());
                })
                .thenSucceed();
    }

    /**
     * One paid heavy-fuel batch is 800 mB and burns 360 real ticks at the high-pressure 1200 HU/t
     * rate. The whole chain is bounded by the 2500-tick test timeout, so eight batches (2880 burn
     * ticks) cover the entire run: asynchronous multiblock formation can never exhaust the finite
     * supply before the three continuous recipes finish.
     */
    private static final int FLUID_CHAIN_HEAVY_FUEL_BATCHES = 8;

    /** A real long-burning 1.9 semi-fluid fuel (finite paid heavy-fuel batches) for the high pressure producer. */
    private static FluidStack semiFluidFuel(GameTestHelper helper) {
        FluidStack found = null;
        for (GTRecipe recipe : helper.getLevel().getRecipeManager()
                .getAllRecipesFor(IndustrialCombustorFuels.SEMI_FLUID_FUELS)) {
            if (found != null) break;
            for (FluidIngredient ingredient : RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP)) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty() && stack.getFluid() == fluid(GTMaterials.HeavyFuel)) {
                        found = stack.copy();
                        found.setAmount(stack.getAmount() * PrimitiveCombustorMachine.FLUID_DRAIN_MULTIPLIER *
                                FLUID_CHAIN_HEAVY_FUEL_BATCHES);
                        break;
                    }
                }
                if (found != null) break;
            }
        }
        helper.assertTrue(found != null,
                "The addon semi-fluid map must contain the heavy fuel row");
        return found;
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 2500)
    public static void aColdFullReceiverKeepsItsLowTemperatureAndAFreshInputAfterPreheatWorks(
            GameTestHelper helper) {
        BlockPos producerController = new BlockPos(4, 2, 2);
        BlockPos chemController = new BlockPos(7, 2, 2);
        var producer = PrimitiveThermalRig.buildProducer(helper,
                PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID, producerController,
                List.of(new BlockPos(5, 2, 3)));
        var chem = PrimitiveThermalRig.buildChem(helper, chemController, true);
        final int[] lowTemperature = new int[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().isFormed() &&
                        chem.machine().isFormed(), "Waiting for the cold connected pair; " +
                        producer.describe() + " " + chem.describe()))
                .thenExecute(() -> producer.load(new ItemStack(net.minecraft.world.item.Items.COAL, 8)))
                .thenWaitUntil(() -> helper.assertTrue(chem.machine().getHeatStored() ==
                                chem.machine().getHeatCapacity(),
                        "Waiting for the cold receiver to fill; " + chem.describe()))
                .thenExecute(() -> lowTemperature[0] = chem.machine().getTemperature())
                .thenWaitUntil(() -> helper.assertTrue(producer.machine().getTemperature() == 873,
                        "Waiting for the source preheat after the receiver filled; " + producer.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(chem.machine().getHeatStored() == chem.machine().getHeatCapacity(),
                            "A full receiver must stay full; " + chem.describe());
                    helper.assertTrue(chem.machine().getTemperature() == lowTemperature[0],
                            "A full receiver must reject further temperature updates, expected " +
                                    lowTemperature[0] + " K, found " + chem.machine().getTemperature() +
                                    " K; " + chem.describe());
                    helper.assertTrue(lowTemperature[0] < 873,
                            "The connected cold receiver must still show its low fill temperature, found " +
                                    lowTemperature[0] + " K");
                    PrimitiveThermalRig.air(helper, new BlockPos(6, 2, 3));
                }).thenWaitUntil(() -> helper.assertTrue(!chem.machine().isFormed(),
                        "Removing the full input hatch must invalidate the reactor; " + chem.describe()))
                .thenIdle(2)
                .thenExecute(() -> helper.setBlock(new BlockPos(6, 2, 3), PrimitiveThermalRig.facing(
                        dev.stellarquantum.steam.ThermalMachines.HEAT_INPUT_HATCH[
                                PrimitiveThermalRig.HEAT_TIER_HIGH].getBlock(),
                        net.minecraft.core.Direction.WEST)))
                .thenWaitUntil(() -> helper.assertTrue(chem.machine().isFormed(),
                        "A fresh input hatch must reform the reactor; " + chem.describe()))
                .thenWaitUntil(() -> helper.assertTrue(chem.machine().getTemperature() == 873 &&
                                chem.machine().getHeatStored() > 0,
                        "The fresh preheated input must take the real 873 K source; " + chem.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(chem.fillFluid(new FluidStack(
                                    fluid(SteamRubberMaterials.LATEX), 1000)) == 1000 &&
                                    chem.fillFluid(new FluidStack(
                                            fluid(GTMaterials.SulfuricAcid), 200)) == 200,
                            "The fresh input must be able to run a real recipe");
                })
                .thenWaitUntil(() -> helper.assertTrue(HeatTestRig.count(chem.itemOut().getInventory(),
                        ChemicalHelper.get(TagPrefix.dust, SteamRubberMaterials.LATEX).getItem()) == 1,
                        "The fresh preheated input must complete a real recipe; " + chem.describe()))
                .thenSucceed();
    }

    @GameTest(template = PrimitiveThermalRig.TEMPLATE, timeoutTicks = 1000)
    public static void allSevenNativeRecipesRunOnRealReactorsAndAnEmptyHuBankConsumesNothing(
            GameTestHelper helper) {
        // Seven independent 3x3x3 shells: four in the first row and three plus the empty-bank
        // negative case in the second row.
        var a = PrimitiveThermalRig.buildChem(helper, new BlockPos(2, 2, 2), true);
        var b = PrimitiveThermalRig.buildChem(helper, new BlockPos(6, 2, 2), true);
        var c = PrimitiveThermalRig.buildChem(helper, new BlockPos(10, 2, 2), true);
        var d = PrimitiveThermalRig.buildChem(helper, new BlockPos(14, 2, 2), true);
        var e = PrimitiveThermalRig.buildChem(helper, new BlockPos(2, 2, 7), true);
        var f = PrimitiveThermalRig.buildChem(helper, new BlockPos(6, 2, 7), true);
        var g = PrimitiveThermalRig.buildChem(helper, new BlockPos(10, 2, 7), true);
        var empty = PrimitiveThermalRig.buildChem(helper, new BlockPos(14, 2, 7), true);
        java.util.List<PrimitiveThermalRig.ChemRig> rigs = java.util.List.of(a, b, c, d, e, f, g, empty);
        // GTM clears lastRecipe during idle, and the fast routes finish long before the 400-tick
        // acid route. Snapshot each applied recipe while it still works, before any output assert
        // can throw, then assert the snapshots plus the independent HU/material ledgers afterwards.
        Map<PrimitiveThermalRig.ChemRig, GTRecipe> applied = new HashMap<>();
        helper.startSequence().thenWaitUntil(() -> {
            for (var rig : rigs) {
                helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the real reactor formations; " + rig.describe());
            }
        }).thenExecute(() -> {
                    a.fixtureHeat(2000, 573);
                    a.loadItem(GTItems.STICKY_RESIN.asStack(3));
                    a.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona));
                    a.fillFluid(new FluidStack(fluid(GTMaterials.Water), 3000));
                    b.fixtureHeat(3500, 573);
                    b.fillFluid(new FluidStack(fluid(SteamRubberMaterials.RUBBER_PULP), 1000));
                    b.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt, 2));
                    b.loadItem(ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron));
                    helper.assertTrue(c.machine().getHeatCapacity() ==
                                    dev.stellarquantum.steam.HeatHatchMachine.capacityForTier(
                                            PrimitiveThermalRig.HEAT_TIER_CHEM) &&
                                    c.machine().getHeatCapacity() >= 13000L,
                            "The 400-tick acid route must use the real HV heat input hatch " +
                                    "(13000 HU fixture, production capacity untouched), found capacity " +
                                    c.machine().getHeatCapacity());
                    c.fixtureHeat(13000, 673);
                    c.loadItem(GTItems.STICKY_RESIN.asStack(3));
                    c.loadItem(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt, 2));
                    c.fillFluid(new FluidStack(fluid(GTMaterials.Water), 1000));
                    c.fillFluid(new FluidStack(fluid(GTMaterials.AceticAcid), 2002));
                    d.fixtureHeat(1200, 673);
                    d.fillFluid(new FluidStack(fluid(SteamRubberMaterials.LATEX), 1000));
                    d.fillFluid(new FluidStack(fluid(GTMaterials.SulfuricAcid), 200));
                    e.fixtureHeat(800, 673);
                    e.fillFluid(new FluidStack(fluid(SteamRubberMaterials.LATEX), 1000));
                    e.fillFluid(new FluidStack(fluid(GTMaterials.AceticAcid), 200));
                    f.fixtureHeat(1200, 673);
                    f.fillFluid(new FluidStack(fluid(SteamRubberMaterials.RESIN), 1000));
                    f.fillFluid(new FluidStack(fluid(GTMaterials.SulfuricAcid), 200));
                    g.fixtureHeat(800, 673);
                    g.fillFluid(new FluidStack(fluid(SteamRubberMaterials.RESIN), 1000));
                    g.fillFluid(new FluidStack(fluid(GTMaterials.AceticAcid), 200));
                    empty.fixtureHeat(0, 673);
                    empty.fillFluid(new FluidStack(fluid(SteamRubberMaterials.LATEX), 1000));
                    empty.fillFluid(new FluidStack(fluid(GTMaterials.SulfuricAcid), 200));
                }).thenWaitUntil(() -> {
                    // Capture while working first: this runs every poll tick and spans all rigs, so
                    // a fast 5-tick route is snapshotted even when a slower output assert throws.
                    for (var rig : rigs) {
                        var last = rig.logic().getLastRecipe();
                        if (last != null) applied.put(rig, last);
                    }
                    helper.assertTrue(a.outputFluid().getFluid() == fluid(
                            SteamRubberMaterials.RUBBER_PULP) && a.outputFluid().getAmount() == 3000,
                            "1/7 rubber pulp; " + a.describe());
                    helper.assertTrue(b.outputFluid().getFluid() == fluid(
                                    SteamRubberMaterials.RAW_RUBBER_WHEY) && b.outputFluid().getAmount() == 1000 &&
                                    b.itemCount(ChemicalHelper.get(TagPrefix.ingot,
                                            SteamRubberMaterials.RAW_RUBBER_PRECIPITATE).getItem()) == 2,
                            "2/7 whey and two precipitate; " + b.describe());
                    helper.assertTrue(c.outputFluid().getFluid() == fluid(
                                    SteamRubberMaterials.RAW_RUBBER_WHEY) && c.outputFluid().getAmount() == 1000 &&
                                    c.itemCount(ChemicalHelper.get(TagPrefix.ingot,
                                            SteamRubberMaterials.RAW_RUBBER_PRECIPITATE).getItem()) == 2,
                            "3/7 acid whey and two precipitate; " + c.describe());
                    helper.assertTrue(d.itemCount(ChemicalHelper.get(TagPrefix.dust,
                                    SteamRubberMaterials.LATEX).getItem()) == 1,
                            "4/7 latex dust sulfuric; " + d.describe());
                    helper.assertTrue(e.itemCount(ChemicalHelper.get(TagPrefix.dust,
                                    SteamRubberMaterials.LATEX).getItem()) == 1,
                            "5/7 latex dust acetic; " + e.describe());
                    helper.assertTrue(f.itemCount(ChemicalHelper.get(TagPrefix.dust,
                                    SteamRubberMaterials.RESIN).getItem()) == 1,
                            "6/7 resin dust sulfuric; " + f.describe());
                    helper.assertTrue(g.itemCount(ChemicalHelper.get(TagPrefix.dust,
                                    SteamRubberMaterials.RESIN).getItem()) == 1,
                            "7/7 resin dust acetic; " + g.describe());
                }).thenIdle(40).thenExecute(() -> {
                    assertCycle(helper, a, applied.get(a), 100, 14, 2000);
                    assertCycle(helper, b, applied.get(b), 200, 14, 3500);
                    assertCycle(helper, c, applied.get(c), 400, 30, 13000);
                    assertCycle(helper, d, applied.get(d), 20, 30, 1200);
                    assertCycle(helper, e, applied.get(e), 5, 30, 800);
                    assertCycle(helper, f, applied.get(f), 20, 30, 1200);
                    assertCycle(helper, g, applied.get(g), 5, 30, 800);
                    helper.assertTrue(HeatTestRig.count(c.itemIn().getInventory(),
                                    GTItems.STICKY_RESIN.asStack().getItem()) == 0 &&
                                    c.fluidAmount(new FluidStack(fluid(GTMaterials.AceticAcid), 1)) == 2002,
                            "The acid route must keep only its 2002 mB catalyst; " + c.describe());
                    helper.assertTrue(HeatTestRig.count(b.itemIn().getInventory(),
                                    ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron).getItem()) == 1,
                            "The iron rod catalyst must stay exactly one; " + b.describe());
                    helper.assertTrue(empty.logic().getProgress() <= 1,
                            "A zero-HU bank must not advance the native recipe; " + empty.describe());
                    helper.assertTrue(empty.fluidAmount(new FluidStack(
                                    fluid(SteamRubberMaterials.LATEX), 1)) == 1000 &&
                                    empty.fluidAmount(new FluidStack(fluid(GTMaterials.SulfuricAcid), 1)) == 200,
                            "A zero-HU startup failure must not consume the inputs; " + empty.describe());
                    helper.assertTrue(empty.outputFluid().isEmpty(),
                            "A zero-HU startup failure must not produce output; " + empty.describe());
                }).thenSucceed();
    }

    private static void assertCycle(GameTestHelper helper, PrimitiveThermalRig.ChemRig rig,
                                    GTRecipe applied, int duration, long huPerTick, long fixtureHu) {
        helper.assertTrue(applied != null,
                "The real native recipe must be captured while it works; GTM clears the last recipe " +
                        "during idle; " + rig.describe());
        helper.assertTrue(applied.duration == duration,
                "The real native recipe must run " + duration + " ticks at the required temperature, got " +
                        applied.duration + "; " + rig.describe());
        helper.assertTrue(HeatTestRig.heatInputOf(applied) == huPerTick,
                "The real native recipe must consume " + huPerTick + " HU/t; " + rig.describe());
        helper.assertTrue(applied.parallels == 1,
                "The reactor parallel limit must stay one, found " + applied.parallels + "; " +
                        rig.describe());
        helper.assertTrue(rig.machine().getHeatStored() == fixtureHu - duration * huPerTick,
                "The independent HU ledger expects " + (fixtureHu - duration * huPerTick) +
                        " HU left, found " + rig.machine().getHeatStored() + "; " + rig.describe());
    }

    /**
     * The seven audited rubber/resin native ids. The coal chain extends the same heat_chemical map
     * with two more entries, so these law tests must select the exact old ids instead of assuming
     * the map holds only them.
     */
    private static final List<String> OLD_NATIVE_IDS = List.of(
            "heat_chemical/sticky_resin_to_pulp",
            "heat_chemical/pulp_to_whey",
            "heat_chemical/sticky_resin_acid_to_whey",
            "heat_chemical/latex_to_dust_sulfuric",
            "heat_chemical/latex_to_dust_acetic",
            "heat_chemical/resin_to_dust_sulfuric",
            "heat_chemical/resin_to_dust_acetic");

    private static List<GTRecipe> nativeRecipes(GameTestHelper helper) {
        List<GTRecipe> recipes = new ArrayList<>();
        for (GTRecipe recipe : helper.getLevel().getRecipeManager()
                .getAllRecipesFor(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES)) {
            if (OLD_NATIVE_IDS.contains(recipe.getId().getPath())) recipes.add(recipe);
        }
        helper.assertTrue(recipes.size() == OLD_NATIVE_IDS.size(),
                "The seven audited native rubber/resin recipes must stay loaded under their exact " +
                        "ids, found " + recipes.size() + " of " + OLD_NATIVE_IDS.size() + ": " +
                        recipes.stream().map(recipe -> recipe.getId().toString()).toList());
        return recipes;
    }

    private static Fluid fluid(com.gregtechceu.gtceu.api.data.chemical.material.Material material) {
        return material.getFluid(1).getFluid();
    }
}
