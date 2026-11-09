package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The four new native HU recipes that the tracking acceptance verifies after the real
 * datapack/network round trip: one evaporation-pond entry and the three heat-lava-furnace entries.
 *
 * <p>The table is the exact source declaration of {@code EvaporationLavaRecipes}. The single pond
 * entry keeps its four independent salt chance contents (1 salt dust each at 5000/10000 plus 500
 * tier boost), never one flattened count-4 output. Both the dedicated server and the tracking
 * client assert against this one table, and the server additionally publishes a fingerprint of its
 * own raw manager copy so the client can prove that it compares the same recipe contents that were
 * synced over the network. No converted runtime parallel or HU value is ever expected here.</p>
 *
 * <p>Material-backed items and fluids are resolved only from {@link #specs()}, which is called at
 * acceptance runtime after recipe registration. This helper is therefore never initialized from a
 * static field of either event subscriber.</p>
 */
final class EvaporationLavaRecipeSync {

    /** Namespace of the addon-owned recipe ids. */
    static final String NAMESPACE = "stellar_quantum_steam";

    private static final int MAX_CHANCE = 10000;
    private static final int FULL_CHANCE = 10000;
    private static final int NO_TIER_BOOST = 0;
    private static final int SALT_CHANCE = 5000;
    private static final int SALT_TIER_BOOST = 500;

    /** One raw manager content expectation, including its exact declared chance policy. */
    record ItemContent(Item item, int amount, int chance, int maxChance, int tierChanceBoost) {}

    /** One raw manager content expectation, including its exact declared chance policy. */
    record FluidContent(Fluid fluid, int amount, int chance, int maxChance, int tierChanceBoost) {}

    /**
     * One source recipe: duration, HU/t, temperature and the complete raw item/fluid input and
     * output content lists. Each output entry is kept separate so the four salt chances cannot be
     * accepted after being flattened into one content.
     */
    record Spec(String path, int duration, long heatPerTick, int temperature,
                List<ItemContent> itemInputs, List<FluidContent> fluidInputs,
                List<ItemContent> itemOutputs, List<FluidContent> fluidOutputs) {}

    private EvaporationLavaRecipeSync() {}

    /**
     * Builds the exact source expectations. Called only at acceptance runtime, after the recipe
     * materials and registry entries exist.
     */
    static List<Spec> specs() {
        Item stoneDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone).getItem();
        Item saltDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt).getItem();
        Fluid saltWater = GTMaterials.SaltWater.getFluid(1).getFluid();
        Fluid lava = GTMaterials.Lava.getFluid(1).getFluid();

        ItemContent salt = new ItemContent(saltDust, 1, SALT_CHANCE, MAX_CHANCE,
                SALT_TIER_BOOST);
        return List.of(
                // 2000 mB salt water -> four independent chanced salt dust outputs. No EU.
                new Spec("heat_evaporation/salt_water_to_salt", 200, 30L, 573,
                        List.of(),
                        List.of(new FluidContent(saltWater, 2000, FULL_CHANCE, MAX_CHANCE,
                                NO_TIER_BOOST)),
                        List.of(salt, salt, salt, salt),
                        List.of()),
                // 1 stone dust -> 1000 mB lava, 1000 ticks, 10 HU/t at 473 K. No EU.
                new Spec("heat_lava_furnace/stone_dust_to_lava", 1000, 10L, 473,
                        List.of(new ItemContent(stoneDust, 1, FULL_CHANCE, MAX_CHANCE,
                                NO_TIER_BOOST)),
                        List.of(),
                        List.of(),
                        List.of(new FluidContent(lava, 1000, FULL_CHANCE, MAX_CHANCE,
                                NO_TIER_BOOST))),
                // 1 cobblestone -> 1000 mB lava, 1200 ticks, 10 HU/t at 473 K. No EU.
                new Spec("heat_lava_furnace/cobblestone_to_lava", 1200, 10L, 473,
                        List.of(new ItemContent(net.minecraft.world.item.Items.COBBLESTONE, 1,
                                FULL_CHANCE, MAX_CHANCE, NO_TIER_BOOST)),
                        List.of(),
                        List.of(),
                        List.of(new FluidContent(lava, 1000, FULL_CHANCE, MAX_CHANCE,
                                NO_TIER_BOOST))),
                // 1 stone -> 1000 mB lava, 1200 ticks, 10 HU/t at 473 K. No EU.
                new Spec("heat_lava_furnace/stone_to_lava", 1200, 10L, 473,
                        List.of(new ItemContent(net.minecraft.world.item.Items.STONE, 1,
                                FULL_CHANCE, MAX_CHANCE, NO_TIER_BOOST)),
                        List.of(),
                        List.of(),
                        List.of(new FluidContent(lava, 1000, FULL_CHANCE, MAX_CHANCE,
                                NO_TIER_BOOST))));
    }

    static ResourceLocation id(Spec spec) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, spec.path());
    }

    /**
     * Asserts that one raw manager {@link GTRecipe} is exactly the source declaration: id,
     * duration, HU/t tick input, temperature condition, no EU content at all, and the complete raw
     * item and fluid input/output lists. Every content is matched with its quantity, chance,
     * chance maximum and tier chance boost; the four salt outputs must remain four separate
     * contents. Runtime parallel/HU conversions are deliberately not part of this table.
     */
    static void requireMatches(GTRecipe recipe, Spec spec, String side) {
        String context = side + " evaporation/lava recipe " + spec.path();
        require(recipe != null, context + " is missing");
        require(recipe.id.equals(id(spec)),
                context + " has id " + recipe.id + " instead of " + id(spec));
        require(recipe.duration == spec.duration(),
                context + " has duration " + recipe.duration + ", expected " + spec.duration());
        long heat = heatOf(recipe);
        require(heat == spec.heatPerTick(),
                context + " declares " + heat + " HU/t, expected " + spec.heatPerTick());
        int temperature = temperatureOf(recipe);
        require(temperature == spec.temperature(),
                context + " requires " + temperature + " K, expected " + spec.temperature() + " K");
        require(recipe.getInputContents(EURecipeCapability.CAP).isEmpty()
                        && recipe.getTickInputContents(EURecipeCapability.CAP).isEmpty()
                        && recipe.getInputEUt().getTotalEU() == 0L,
                context + " must declare no EU content at all but reports "
                        + recipe.getInputEUt().getTotalEU() + " EU");

        requireItemContents(recipe.getInputContents(ItemRecipeCapability.CAP),
                spec.itemInputs(), context + " item inputs");
        requireFluidContents(recipe.getInputContents(FluidRecipeCapability.CAP),
                spec.fluidInputs(), context + " fluid inputs");
        requireItemContents(recipe.getOutputContents(ItemRecipeCapability.CAP),
                spec.itemOutputs(), context + " item outputs");
        requireFluidContents(recipe.getOutputContents(FluidRecipeCapability.CAP),
                spec.fluidOutputs(), context + " fluid outputs");
    }

    /**
     * Canonical fingerprint of the raw manager copy: identity, duration, HU/t, temperature, EU and
     * every item/fluid input and output content with quantity, chance, chance maximum and tier
     * chance boost. Entries are sorted canonically, so the client compares a stable string while
     * still distinguishing all four identical-looking salt chance contents.
     */
    static String fingerprint(GTRecipe recipe) {
        return recipe.id + "|duration=" + recipe.duration
                + "|heat=" + heatOf(recipe)
                + "|temperature=" + temperatureOf(recipe)
                + "|eu=" + recipe.getInputEUt().getTotalEU()
                + "|itemInputs=" + itemContentSignatures(
                        recipe.getInputContents(ItemRecipeCapability.CAP))
                + "|fluidInputs=" + fluidContentSignatures(
                        recipe.getInputContents(FluidRecipeCapability.CAP))
                + "|itemOutputs=" + itemContentSignatures(
                        recipe.getOutputContents(ItemRecipeCapability.CAP))
                + "|fluidOutputs=" + fluidContentSignatures(
                        recipe.getOutputContents(FluidRecipeCapability.CAP));
    }

    private static void requireItemContents(List<Content> actual, List<ItemContent> expected,
                                            String context) {
        require(actual.size() == expected.size(),
                context + " declares " + actual.size() + " contents, expected exactly "
                        + expected.size() + ": " + itemContentSignatures(actual));
        List<String> expectedSignatures = new ArrayList<>();
        for (ItemContent content : expected) {
            expectedSignatures.add(itemContentSignature(content));
        }
        Collections.sort(expectedSignatures);
        List<String> actualSignatures = itemContentSignatures(actual);
        require(actualSignatures.equals(expectedSignatures),
                context + " are " + actualSignatures + ", expected raw contents "
                        + expectedSignatures + " (quantity/chance/maxChance/tierChanceBoost exact)");
    }

    private static void requireFluidContents(List<Content> actual, List<FluidContent> expected,
                                             String context) {
        require(actual.size() == expected.size(),
                context + " declares " + actual.size() + " contents, expected exactly "
                        + expected.size() + ": " + fluidContentSignatures(actual));
        List<String> expectedSignatures = new ArrayList<>();
        for (FluidContent content : expected) {
            expectedSignatures.add(fluidContentSignature(content));
        }
        Collections.sort(expectedSignatures);
        List<String> actualSignatures = fluidContentSignatures(actual);
        require(actualSignatures.equals(expectedSignatures),
                context + " are " + actualSignatures + ", expected raw contents "
                        + expectedSignatures + " (quantity/chance/maxChance/tierChanceBoost exact)");
    }

    private static String itemContentSignature(ItemContent expected) {
        return "[" + itemName(expected.item()) + "x" + expected.amount() + "]@"
                + expected.chance() + "/" + expected.maxChance() + "+"
                + expected.tierChanceBoost();
    }

    private static String fluidContentSignature(FluidContent expected) {
        return "[" + fluidName(expected.fluid()) + "x" + expected.amount() + "]@"
                + expected.chance() + "/" + expected.maxChance() + "+"
                + expected.tierChanceBoost();
    }

    /**
     * Canonical, sorted signature of every real item content. The quantity is the effective
     * ingredient amount, so a sized ingredient's count is respected rather than hidden behind its
     * single exemplar stack.
     */
    private static List<String> itemContentSignatures(List<Content> contents) {
        List<String> parts = new ArrayList<>();
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            List<String> stacks = new ArrayList<>();
            for (ItemStack stack : ingredient.getItems()) {
                int amount = ingredient instanceof SizedIngredient sized
                        ? sized.getAmount() : stack.getCount();
                stacks.add(itemName(stack.getItem()) + "x" + amount);
            }
            Collections.sort(stacks);
            parts.add("[" + String.join(",", stacks) + "]@" + content.chance + "/"
                    + content.maxChance + "+" + content.tierChanceBoost);
        }
        Collections.sort(parts);
        return parts;
    }

    /** Canonical, sorted signature of every real fluid content, with per-entry chance policy. */
    private static List<String> fluidContentSignatures(List<Content> contents) {
        List<String> parts = new ArrayList<>();
        for (Content content : contents) {
            if (content == null || content.getContent() == null) continue;
            var ingredient = FluidRecipeCapability.CAP.of(content.getContent());
            List<String> stacks = new ArrayList<>();
            for (FluidStack stack : ingredient.getStacks()) {
                stacks.add(fluidName(stack.getFluid()) + "x" + stack.getAmount());
            }
            Collections.sort(stacks);
            parts.add("[" + String.join(",", stacks) + "]@" + content.chance + "/"
                    + content.maxChance + "+" + content.tierChanceBoost);
        }
        Collections.sort(parts);
        return parts;
    }

    private static String itemName(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    private static String fluidName(Fluid fluid) {
        return BuiltInRegistries.FLUID.getKey(fluid).toString();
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

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
