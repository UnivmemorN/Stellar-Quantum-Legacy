package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.fluids.FluidStack;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The twelve new coal-chain native HU recipes that the tracking acceptance verifies after the real
 * datapack/network round trip.
 *
 * <p>The table is the exact 1.9 source declaration of {@code CoalChain.java}, as registered by
 * {@code CoalHeatRecipes}: eight heat-distillation, two heat-cracking and two heat-chemical
 * entries, each with its source duration, HU/t, temperature and complete output list. Both the
 * dedicated server and the tracking client assert against this single table, and the server
 * additionally publishes a fingerprint of its own manager copy so the client can prove it is
 * comparing the same recipes that were synced over the network. EU is asserted absent on both
 * sides, never merely "not required".</p>
 */
final class CoalRecipeSync {

    /** One declared item output: the real GT item plus the exact source amount. */
    record ItemOutput(Item item, int amount) {}

    /**
     * One source recipe. Only the fields the acceptance pins are stored: duration, HU/t,
     * temperature and the complete fluid plus item output list. Inputs are not relaxed or
     * synthesized here; HU/T/EU0 and the complete outputs are exactly what both sides assert.
     */
    record Spec(String path, int duration, long heatPerTick, int temperature,
                List<FluidStack> fluidOutputs, List<ItemOutput> itemOutputs) {}

    /** Namespace of the addon-owned recipe ids. */
    static final String NAMESPACE = "stellar_quantum_steam";

    static final List<Spec> SPECS = List.of(
            // 1. 8 coal -> raw coal gas, raw coal tar, creosote, 2 coke. 15 HU/t at 573 K.
            new Spec("heat_distillation/coal_dry_distillation", 1000, 15L, 573,
                    List.of(CoalChemistryMaterials.RAW_COAL_GAS.getFluid(4000),
                            CoalChemistryMaterials.RAW_COAL_TAR.getFluid(4000),
                            GTMaterials.Creosote.getFluid(4000)),
                    List.of(item(TagPrefix.gem, GTMaterials.Coke, 2))),
            // 2. 8 lignite -> the same products with the source lignite ratios. 15 HU/t, 573 K.
            new Spec("heat_distillation/lignite_dry_distillation", 1200, 15L, 573,
                    List.of(CoalChemistryMaterials.RAW_COAL_GAS.getFluid(6000),
                            CoalChemistryMaterials.RAW_COAL_TAR.getFluid(6000),
                            GTMaterials.Creosote.getFluid(3200)),
                    List.of(item(TagPrefix.gem, GTMaterials.Coke, 2))),
            // 3. Sulfuric waste liquid recovery: sulfur dust, hydrogen sulfide, calcimine, water.
            new Spec("heat_distillation/sulfuric_waste_recovery", 800, 20L, 623,
                    List.of(GTMaterials.HydrogenSulfide.getFluid(2000),
                            CoalChemistryMaterials.CALCIMINE.getFluid(1000),
                            GTMaterials.Water.getFluid(1000)),
                    List.of(item(TagPrefix.dust, GTMaterials.Sulfur, 4))),
            // 4. Coal tar deasphalting: creosote plus asphalt dust.
            new Spec("heat_distillation/coal_tar_to_creosote", 100, 20L, 598,
                    List.of(GTMaterials.Creosote.getFluid(200)),
                    List.of(item(TagPrefix.dust, CoalChemistryMaterials.ASPHALT, 8))),
            // 5. Coal gas fractionation.
            new Spec("heat_distillation/coal_gas_fractionation", 300, 10L, 573,
                    List.of(CoalChemistryMaterials.METHANE_RICH_GAS.getFluid(500),
                            CoalChemistryMaterials.ETHYLENE_RICH_GAS.getFluid(300),
                            CoalChemistryMaterials.SYNTHESIS_GAS.getFluid(200)),
                    List.of()),
            // 6. Synthesis gas fractionation.
            new Spec("heat_distillation/synthesis_gas_fractionation", 60, 20L, 573,
                    List.of(GTMaterials.Hydrogen.getFluid(600),
                            GTMaterials.CarbonMonoxide.getFluid(300),
                            GTMaterials.Methane.getFluid(100)),
                    List.of()),
            // 7. Methane rich gas fractionation.
            new Spec("heat_distillation/methane_rich_gas_fractionation", 40, 25L, 598,
                    List.of(GTMaterials.Methane.getFluid(700),
                            GTMaterials.LPG.getFluid(300)),
                    List.of()),
            // 8. Ethylene rich gas fractionation.
            new Spec("heat_distillation/ethylene_rich_gas_fractionation", 800, 25L, 598,
                    List.of(GTMaterials.Ethylene.getFluid(2000),
                            GTMaterials.Methane.getFluid(800),
                            GTMaterials.Hydrogen.getFluid(800),
                            GTMaterials.CarbonMonoxide.getFluid(400)),
                    List.of()),
            // 9. Coal tar steam cracking into synthesis gas. 30 HU/t at 598 K.
            new Spec("heat_cracking/coal_tar_steam_cracking", 80, 30L, 598,
                    List.of(CoalChemistryMaterials.SYNTHESIS_GAS.getFluid(1000)),
                    List.of()),
            // 10. Coal tar hydrogen cracking into methane rich gas. 30 HU/t at 598 K.
            new Spec("heat_cracking/coal_tar_hydrogen_cracking", 60, 30L, 598,
                    List.of(CoalChemistryMaterials.METHANE_RICH_GAS.getFluid(1000)),
                    List.of()),
            // 11. Raw coal gas desulfurization with the lime wash. 10 HU/t at 573 K.
            new Spec("heat_chemical/raw_coal_gas_desulfurization", 400, 10L, 573,
                    List.of(CoalChemistryMaterials.COAL_GAS.getFluid(850),
                            CoalChemistryMaterials.SULFURIC_WASTE_FLUID.getFluid(150)),
                    List.of()),
            // 12. Raw coal tar purification with the lime wash. 10 HU/t at 573 K.
            new Spec("heat_chemical/raw_coal_tar_purification", 500, 10L, 573,
                    List.of(CoalChemistryMaterials.COAL_TAR.getFluid(800),
                            CoalChemistryMaterials.SULFURIC_WASTE_FLUID.getFluid(50)),
                    List.of(item(TagPrefix.dust, CoalChemistryMaterials.ASPHALT, 4))));

    private CoalRecipeSync() {}

    static ResourceLocation id(Spec spec) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, spec.path());
    }

    /**
     * Asserts that one real {@link GTRecipe} is exactly the source declaration: duration, HU/t
     * tick input, temperature condition, no EU content at all, and the complete fluid plus item
     * output list with no missing and no extra entry.
     */
    static void requireMatches(GTRecipe recipe, Spec spec, String side) {
        String context = side + " coal-chain recipe " + spec.path();
        require(recipe != null, context + " is missing");
        require(recipe.id.equals(id(spec)),
                context + " has id " + recipe.id + " instead of " + id(spec));
        require(recipe.duration == spec.duration,
                context + " has duration " + recipe.duration + ", expected " + spec.duration);
        long heat = heatOf(recipe);
        require(heat == spec.heatPerTick,
                context + " declares " + heat + " HU/t, expected " + spec.heatPerTick);
        int temperature = temperatureOf(recipe);
        require(temperature == spec.temperature,
                context + " requires " + temperature + " K, expected " + spec.temperature + " K");
        require(recipe.getInputContents(EURecipeCapability.CAP).isEmpty()
                        && recipe.getTickInputContents(EURecipeCapability.CAP).isEmpty()
                        && recipe.getInputEUt().getTotalEU() == 0L,
                context + " must declare no EU content at all but reports "
                        + recipe.getInputEUt().getTotalEU() + " EU");

        List<Content> fluidOutputs = recipe.getOutputContents(FluidRecipeCapability.CAP);
        require(fluidOutputs.size() == spec.fluidOutputs().size(),
                context + " declares " + fluidOutputs.size() + " fluid outputs, expected exactly "
                        + spec.fluidOutputs().size() + ": " + fluidOutputsOf(fluidOutputs));
        for (FluidStack expected : spec.fluidOutputs()) {
            int actual = fluidAmount(fluidOutputs, expected);
            require(actual == expected.getAmount(),
                    context + " outputs " + actual + " mB " + expected.getFluid()
                            + ", expected " + expected.getAmount() + " mB: "
                            + fluidOutputsOf(fluidOutputs));
        }

        List<Content> itemOutputs = recipe.getOutputContents(ItemRecipeCapability.CAP);
        require(itemOutputs.size() == spec.itemOutputs().size(),
                context + " declares " + itemOutputs.size() + " item outputs, expected exactly "
                        + spec.itemOutputs().size() + ": " + itemOutputsOf(itemOutputs));
        for (ItemOutput expected : spec.itemOutputs()) {
            int actual = itemAmount(itemOutputs, expected.item());
            require(actual == expected.amount(),
                    context + " outputs " + actual + " " + expected.item()
                            + ", expected " + expected.amount() + ": " + itemOutputsOf(itemOutputs));
        }
    }

    /**
     * Canonical fingerprint of everything the tracking client must receive unchanged: identity,
     * duration, HU/t, temperature, EU and the complete output list. Fluid/item ids and amounts are
     * sorted so the client compares a stable string rather than a live object.
     */
    static String fingerprint(GTRecipe recipe) {
        return recipe.id + "|duration=" + recipe.duration
                + "|heat=" + heatOf(recipe)
                + "|temperature=" + temperatureOf(recipe)
                + "|eu=" + recipe.getInputEUt().getTotalEU()
                + "|fluidOutputs=" + fluidOutputsOf(
                        recipe.getOutputContents(FluidRecipeCapability.CAP))
                + "|itemOutputs=" + itemOutputsOf(
                        recipe.getOutputContents(ItemRecipeCapability.CAP));
    }

    private static long heatOf(GTRecipe recipe) {
        long total = 0L;
        for (Content content : recipe.getTickInputContents(HeatRecipeCapability.CAP)) {
            if (content == null || content.getContent() == null) continue;
            Long amount = HeatRecipeCapability.CAP.of(content.getContent());
            if (amount != null) total += amount;
        }
        return total;
    }

    private static int temperatureOf(GTRecipe recipe) {
        int required = -1;
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperature) {
                required = Math.max(required, temperature.getMinKelvin());
            }
        }
        return required;
    }

    private static int fluidAmount(List<Content> contents, FluidStack wanted) {
        int total = 0;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
            for (FluidStack stack : ingredient.getStacks()) {
                if (stack.isFluidStackIdentical(wanted)) total += stack.getAmount();
            }
        }
        return total;
    }

    private static int itemAmount(List<Content> contents, Item wanted) {
        int total = 0;
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(wanted)) {
                    total += ingredient instanceof SizedIngredient sized
                            ? sized.getAmount() : stack.getCount();
                    break;
                }
            }
        }
        return total;
    }

    private static String fluidOutputsOf(List<Content> contents) {
        Map<String, Integer> totals = new TreeMap<>();
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
            for (FluidStack stack : ingredient.getStacks()) {
                totals.merge(BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString(),
                        stack.getAmount(), Integer::sum);
            }
        }
        return totals.toString();
    }

    private static String itemOutputsOf(List<Content> contents) {
        Map<String, Integer> totals = new TreeMap<>();
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            for (ItemStack stack : ingredient.getItems()) {
                int amount = ingredient instanceof SizedIngredient sized
                        ? sized.getAmount() : stack.getCount();
                totals.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                        amount, Integer::sum);
            }
        }
        return totals.toString();
    }

    private static ItemOutput item(TagPrefix prefix, Material material, int amount) {
        return new ItemOutput(ChemicalHelper.get(prefix, material).getItem(), amount);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
