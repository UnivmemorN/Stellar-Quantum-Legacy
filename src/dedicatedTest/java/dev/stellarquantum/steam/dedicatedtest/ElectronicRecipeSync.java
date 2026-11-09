package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.EURecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.FluidProperty;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.fluids.FluidState;
import com.gregtechceu.gtceu.api.fluids.GTFluid;
import com.gregtechceu.gtceu.api.fluids.store.FluidStorageKeys;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.ElectronicHeatRecipes;
import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamThermalUtilityMaterials;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.bolt;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.cableGtSingle;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireFine;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireGtSingle;

/**
 * The nine new native HU recipes that the tracking acceptance verifies after the real
 * datapack/network round trip: the eight heat electronic processor entries and the one
 * basic-circuit-board entry on the existing heat chemical map.
 *
 * <p>The table is the exact source declaration of {@code ElectronicHeatRecipes}: every full
 * recipe id (no extra {@code electronic/} builder segment), the owning recipe type, duration,
 * HU/t, temperature, EU absence and the complete raw item/fluid input and output lists. Both the
 * dedicated server and the tracking client assert against this single independently declared
 * fixture: {@link #EXPECTED_COUNT} recipes in stock and old circuit modes, and
 * {@link #expectedCount()} in the pressure trial, where the two old heat vacuum-tube fallbacks
 * are filtered out by the shared expectation signal. The server additionally publishes a
 * canonical fingerprint of its own raw manager copy so the client can prove that it compares the
 * same recipe contents that were synced over the network.</p>
 *
 * <p>This class asserts raw recipe-manager data only. It never claims that a runtime machine was
 * exercised on both sides and it never places a world fixture. Material-backed items and fluids
 * are resolved only from {@link #specs()}, which is called at acceptance runtime after recipe and
 * material registration.</p>
 */
final class ElectronicRecipeSync {

    /** Namespace of the addon-owned recipe ids. */
    static final String NAMESPACE = "stellar_quantum_steam";

    /** Exactly eight processor recipes plus one heat-chemical board recipe. */
    static final int EXPECTED_COUNT = 9;
    static final int PROCESSOR_COUNT = 8;
    static final int CHEMICAL_COUNT = 1;

    /**
     * The two native heat vacuum-tube fallbacks the bronze pressure trial removes. Stock and old
     * circuit modes keep both, so this list is filtered only when the shared pressure expectation
     * signal is set; the server-only production property is never consulted here.
     */
    private static final List<ResourceLocation> PRESSURE_REMOVED = List.of(
            recipeId("heat_electronic_processor/vacuum_tube_copper"),
            recipeId("heat_electronic_processor/vacuum_tube_annealed_copper"));

    private static final int MAX_CHANCE = 10000;
    private static final int FULL_CHANCE = 10000;
    private static final int NO_TIER_BOOST = 0;
    private static final int STEAM_EXHAUST_TEMPERATURE = 353;

    /** One raw manager content expectation, including its exact declared chance policy. */
    record ItemContent(Item item, int amount, int chance, int maxChance, int tierChanceBoost) {}

    /** One raw manager content expectation, including its exact declared chance policy. */
    record FluidContent(Fluid fluid, int amount, int chance, int maxChance, int tierChanceBoost) {}

    /**
     * One source recipe: the owning recipe type, duration, HU/t, temperature and the complete raw
     * item/fluid input and output content lists.
     */
    record Spec(String path, GTRecipeType type, int duration, long heatPerTick, int temperature,
                List<ItemContent> itemInputs, List<FluidContent> fluidInputs,
                List<ItemContent> itemOutputs, List<FluidContent> fluidOutputs) {}

    private ElectronicRecipeSync() {}

    /**
     * Builds the exact source expectations. Called only at acceptance runtime, after the recipe
     * types, materials and registry entries exist. The pressure trial removes the two old heat
     * vacuum-tube fallbacks; every other mode keeps them.
     */
    static List<Spec> specs() {
        List<Spec> specs = allSpecs();
        if (PressureTrialTracking.expected()) {
            specs = new ArrayList<>(specs);
            specs.removeIf(spec -> PRESSURE_REMOVED.contains(id(spec)));
        }
        return specs;
    }

    /** The two old heat vacuum-tube fallbacks removed only by the pressure trial. */
    static List<ResourceLocation> pressureRemovedIds() {
        return PRESSURE_REMOVED;
    }

    /** Number of old heat vacuum-tube fallbacks filtered out by the pressure trial. */
    static int removedCount() {
        return PRESSURE_REMOVED.size();
    }

    /**
     * Asserts the missing failed condition for the two old heat vacuum-tube fallbacks: they must
     * be absent exactly when the shared pressure expectation is set and present in the stock and
     * old circuit modes. Both JVMs call this on their own effective recipe manager, so the
     * unmodified client independently proves the wire-visible removal instead of trusting the
     * server response. The server-only production property is never read here.
     */
    static int requirePressureRemovalVisible(RecipeManager manager, boolean pressure, String side) {
        for (ResourceLocation id : PRESSURE_REMOVED) {
            boolean present = manager.byKey(id).isPresent();
            require(present != pressure, side + " " + (pressure ? "pressure" : "stock")
                    + " mode " + (pressure ? "must not load" : "must load")
                    + " the old heat vacuum-tube fallback " + id + ", but the effective recipe "
                    + "manager " + (present ? "contains" : "lacks") + " it (removed ids="
                    + PRESSURE_REMOVED.size() + ", expectation=" + pressure + ")");
        }
        return PRESSURE_REMOVED.size();
    }

    /** Effective expected recipe count for this JVM's shared pressure expectation. */
    static int expectedCount() {
        return PressureTrialTracking.expected() ? EXPECTED_COUNT - PRESSURE_REMOVED.size()
                : EXPECTED_COUNT;
    }

    /** Effective processor recipe count for this JVM's shared pressure expectation. */
    static int processorCount() {
        return PressureTrialTracking.expected() ? PROCESSOR_COUNT - PRESSURE_REMOVED.size()
                : PROCESSOR_COUNT;
    }

    private static List<Spec> allSpecs() {
        GTRecipeType processor = ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES;
        GTRecipeType chemical = NativeHeatRecipes.HEAT_CHEMICAL_RECIPES;

        Item component = SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem();
        Item vacuumTube = GTItems.VACUUM_TUBE.asStack().getItem();
        Item resistor = GTItems.RESISTOR.asStack().getItem();
        Fluid glue = GTMaterials.Glue.getFluid();

        return List.of(
                // 1. Glass tube + 2 steel bolts + red alloy foil + 2 copper wires -> 1 component.
                new Spec("heat_electronic_processor/vacuum_tube_components", processor, 100, 15L, 473,
                        List.of(item(GTItems.GLASS_TUBE.asStack()),
                                item(bolt, GTMaterials.Steel, 2),
                                item(foil, GTMaterials.RedAlloy, 1),
                                item(wireGtSingle, GTMaterials.Copper, 2)),
                        List.of(),
                        List.of(item(component, 1)),
                        List.of()),
                // 2. Component + rubber ring + 2 copper fine wires -> 1 vacuum tube.
                new Spec("heat_electronic_processor/vacuum_tube_copper", processor, 200, 15L, 473,
                        List.of(item(component, 1),
                                item(ring, GTMaterials.Rubber, 1),
                                item(wireFine, GTMaterials.Copper, 2)),
                        List.of(),
                        List.of(item(vacuumTube, 1)),
                        List.of()),
                // 3. Component + rubber ring + 2 annealed copper fine wires -> 2 vacuum tubes.
                new Spec("heat_electronic_processor/vacuum_tube_annealed_copper", processor, 200,
                        15L, 473,
                        List.of(item(component, 1),
                                item(ring, GTMaterials.Rubber, 1),
                                item(wireFine, GTMaterials.AnnealedCopper, 2)),
                        List.of(),
                        List.of(item(vacuumTube, 2)),
                        List.of()),
                // 4. Basic circuit board + steel plate + 2 vacuum tubes + 2 resistors + 3 red
                // alloy single cables -> 1 GT electronic circuit LV.
                new Spec("heat_electronic_processor/electronic_circuit_lv", processor, 200, 30L, 573,
                        List.of(item(GTItems.BASIC_CIRCUIT_BOARD.asStack()),
                                item(plate, GTMaterials.Steel, 1),
                                item(GTItems.VACUUM_TUBE.asStack(2)),
                                item(resistor, 2),
                                item(cableGtSingle, GTMaterials.RedAlloy, 3)),
                        List.of(),
                        List.of(item(GTItems.ELECTRONIC_CIRCUIT_LV.asStack())),
                        List.of()),
                // 5. Good circuit board + steel plate + 3 LV electronic circuits + 2 diodes + 2
                // copper single wires -> 1 GT electronic circuit MV.
                new Spec("heat_electronic_processor/electronic_circuit_mv", processor, 300, 120L, 773,
                        List.of(item(GTItems.GOOD_CIRCUIT_BOARD.asStack()),
                                item(plate, GTMaterials.Steel, 1),
                                item(GTItems.ELECTRONIC_CIRCUIT_LV.asStack(3)),
                                item(GTItems.DIODE.asStack(2)),
                                item(wireGtSingle, GTMaterials.Copper, 2)),
                        List.of(),
                        List.of(item(GTItems.ELECTRONIC_CIRCUIT_MV.asStack())),
                        List.of()),
                // 6. 2 paper + 2 sticky resin + 1 coal dust + 2 copper fine wires -> 2 resistors.
                resistorSpec(processor, "resistor_coal", GTMaterials.Coal, resistor),
                // 7. 2 paper + 2 sticky resin + 1 charcoal dust + 2 copper fine wires -> 2.
                resistorSpec(processor, "resistor_charcoal", GTMaterials.Charcoal, resistor),
                // 8. 2 paper + 2 sticky resin + 1 carbon dust + 2 copper fine wires -> 2.
                resistorSpec(processor, "resistor_carbon", GTMaterials.Carbon, resistor),
                // 9. 4 copper foil + 1 coated board + 100 mB glue -> 1 basic circuit board on the
                // existing heat chemical map; the builder keeps its circuit/ segment.
                new Spec("heat_chemical/circuit/basic_circuit_board", chemical, 200, 20L, 498,
                        List.of(item(foil, GTMaterials.Copper, 4),
                                item(GTItems.COATED_BOARD.asStack())),
                        List.of(fluid(glue, 100)),
                        List.of(item(GTItems.BASIC_CIRCUIT_BOARD.asStack())),
                        List.of()));
    }

    private static Spec resistorSpec(GTRecipeType processor, String path, Material dustMaterial,
                                     Item resistor) {
        return new Spec("heat_electronic_processor/" + path, processor, 240, 15L, 473,
                List.of(item(new ItemStack(Items.PAPER, 2)),
                        item(GTItems.STICKY_RESIN.asStack(2)),
                        item(dust, dustMaterial, 1),
                        item(wireFine, GTMaterials.Copper, 2)),
                List.of(),
                List.of(item(resistor, 2)),
                List.of());
    }

    static ResourceLocation id(Spec spec) {
        return recipeId(spec.path());
    }

    private static ResourceLocation recipeId(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    static boolean isProcessor(GTRecipe recipe) {
        return recipe.getType() == ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES;
    }

    /**
     * Asserts the independent fixture itself: the effective unique ids split into the expected
     * processor and heat-chemical groups. This count is never derived from the live manager.
     */
    static void requireExpectedFixtureCount() {
        List<Spec> specs = specs();
        int expected = expectedCount();
        require(specs.size() == expected,
                "The electronic fixture declares " + specs.size() + " recipes, expected " + expected);
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        int processor = 0;
        int chemical = 0;
        for (Spec spec : specs) {
            require(ids.add(id(spec)),
                    "The electronic fixture declares duplicate recipe id " + id(spec));
            if (spec.type() == ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES) {
                processor++;
            } else if (spec.type() == NativeHeatRecipes.HEAT_CHEMICAL_RECIPES) {
                chemical++;
            } else {
                throw new AssertionError("The electronic fixture entry " + spec.path()
                        + " has an unexpected recipe type " + spec.type().registryName);
            }
        }
        int expectedProcessor = processorCount();
        require(processor == expectedProcessor && chemical == CHEMICAL_COUNT,
                "The electronic fixture is " + processor + " processor + " + chemical
                        + " chemical recipes, expected " + expectedProcessor + " + " + CHEMICAL_COUNT);
    }

    /**
     * Asserts that one raw manager {@link GTRecipe} is exactly the source declaration: full id,
     * owning recipe type, duration, HU/t tick input, temperature condition, no EU content at all,
     * and the complete raw item and fluid input/output lists. Every content is matched with its
     * quantity, chance, chance maximum and tier chance boost.
     */
    static void requireMatches(GTRecipe recipe, Spec spec, String side) {
        String context = side + " electronic recipe " + spec.path();
        require(recipe != null, context + " is missing");
        require(recipe.id.equals(id(spec)),
                context + " has id " + recipe.id + " instead of " + id(spec));
        require(recipe.getType() == spec.type(),
                context + " has type " + recipe.getType().registryName + " instead of "
                        + spec.type().registryName);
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
     * Canonical fingerprint of the raw manager copy: identity, owning recipe type, duration, HU/t,
     * temperature, EU and every item/fluid input and output content with quantity, chance, chance
     * maximum and tier chance boost. Entries are sorted canonically so the client compares a stable
     * string.
     */
    static String fingerprint(GTRecipe recipe) {
        return recipe.id + "|type=" + recipe.getType().registryName
                + "|duration=" + recipe.duration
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

    /**
     * Asserts the registered steam exhaust material is the source gas at 353 K. GTM exposes the
     * primary fluid storage key and Forge exposes the fluid type temperature, so both the gas state
     * and the temperature are checked against the real registered fluid. The returned observation
     * fields let both sides prove they see the same registration.
     */
    static Map<String, String> steamExhaustObservation() {
        Material material = SteamThermalUtilityMaterials.STEAM_EXHAUST;
        require(material != null, "SteamThermalUtilityMaterials.STEAM_EXHAUST is not registered");
        ResourceLocation expectedId =
                ResourceLocation.fromNamespaceAndPath(NAMESPACE, "steam_exhaust");
        require(expectedId.equals(material.getResourceLocation()),
                "STEAM_EXHAUST has id " + material.getResourceLocation() + " instead of "
                        + expectedId);
        require(material.hasFluid(), "STEAM_EXHAUST has no registered fluid");
        FluidProperty property = material.getProperty(PropertyKey.FLUID);
        require(property != null, "STEAM_EXHAUST has no fluid property");
        require(property.getPrimaryKey() == FluidStorageKeys.GAS,
                "STEAM_EXHAUST is stored as " + property.getPrimaryKey() + " instead of a gas");
        Fluid gas = material.getFluid(FluidStorageKeys.GAS);
        Fluid primary = material.getFluid();
        require(gas != null && gas == primary,
                "STEAM_EXHAUST has no primary gas fluid (gas=" + gas + ", primary=" + primary + ")");
        require(primary instanceof GTFluid gtFluid && gtFluid.getState() == FluidState.GAS,
                "STEAM_EXHAUST fluid is not a GTM gas");
        int temperature = primary.getFluidType().getTemperature();
        require(temperature == STEAM_EXHAUST_TEMPERATURE,
                "STEAM_EXHAUST is " + temperature + " K instead of "
                        + STEAM_EXHAUST_TEMPERATURE + " K");
        Map<String, String> values = new LinkedHashMap<>();
        values.put("material", material.getResourceLocation().toString());
        values.put("state", "GAS");
        values.put("fluid", BuiltInRegistries.FLUID.getKey(primary).toString());
        values.put("temperature", Integer.toString(temperature));
        return values;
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
    static List<String> itemContentSignatures(List<Content> contents) {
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
    static List<String> fluidContentSignatures(List<Content> contents) {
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

    private static ItemContent item(ItemStack stack) {
        return item(stack.getItem(), stack.getCount());
    }

    private static ItemContent item(TagPrefix prefix, Material material, int amount) {
        return item(ChemicalHelper.get(prefix, material).getItem(), amount);
    }

    private static ItemContent item(Item item, int amount) {
        return new ItemContent(item, amount, FULL_CHANCE, MAX_CHANCE, NO_TIER_BOOST);
    }

    private static FluidContent fluid(Fluid fluid, int amount) {
        return new FluidContent(fluid, amount, FULL_CHANCE, MAX_CHANCE, NO_TIER_BOOST);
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
