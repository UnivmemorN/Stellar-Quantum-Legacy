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
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;

import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Dedicated handshake observation of the optional phenolic trial.
 *
 * <p>Both JVMs read their own effective {@link RecipeManager}. The dedicated server publishes one
 * authoritative {@code phenolic-recipes} map containing the mode, the removal state of the stock
 * wood+glue route, and the canonical fingerprint of every fixed phenolic recipe; the server writes
 * PASS only when the unflagged client's independently observed map is equal. The client never
 * receives the production switch, so it proves the state arrived through the normal recipe sync like
 * any other player.</p>
 *
 * <p>The stock route is GTM's {@code gtceu:assembler/phenolic_board}: one wood dust plus 50 mB of
 * glue for one phenolic board. The baseline managers must keep exactly that route and load none of
 * the fixed phenolic recipes. The trial removes the stock route and loads exactly the five fixed
 * recipes listed in {@link #TRIAL_RECIPES}, so a missing, extra or altered page fails instead of
 * passing on a partial set. On both sides the three native HU pages are asserted at their declared
 * duration, HU/t and temperature with no EU input, the two assembler pages at their declared
 * duration and EU/t, the formaldehyde silver catalyst at exactly 16 unconsumed dust, and the MV
 * circuit shortcut gate at exactly one non-consumed ingredient that accepts every registered
 * {@link CustomTags#MV_CIRCUITS} member and rejects LV electronic circuits. Contents are read
 * through the real item/fluid capabilities, respecting sized ingredients and per-content chance, and
 * the unchanged canonical fingerprint of the full inputs and outputs is published by both sides.</p>
 */
final class PhenolicTrialTracking {

    private static final String TRACKING_PROPERTY = "sq.test.phenolicTracking";
    private static final String TRIAL_PROPERTY = "stellar_quantum_steam.phenolicTrial";
    private static final String MOD_NAMESPACE = "stellar_quantum_steam";

    private static final int STOCK_WOOD_DUST = 1;
    private static final int STOCK_GLUE_MB = 50;
    private static final int STOCK_BOARD_OUTPUT = 1;

    /** The formaldehyde catalyst: 16 silver dust the route requires but never consumes. */
    private static final int FORMALDEHYDE_SILVER_DUST = 16;
    /** The post-first-MV shortcut consumes one wood dust and 50 mB glue per board. */
    private static final int SHORTCUT_WOOD_DUST = 1;
    private static final int SHORTCUT_GLUE_MB = 50;

    /** A wrong mode must fail with its failed conditions instead of waiting for the suite timeout. */
    private static final int MAX_READINESS_CHECKS = 6_000;
    private static int readinessChecks;

    /** The stock GTM wood dust + glue route the phenolic trial replaces (GTM 7.5.3 id). */
    static final ResourceLocation STOCK_WOOD_GLUE = gtceu("assembler/phenolic_board");

    static final ResourceLocation SUBSTRATE_RECIPE = addon("assembler/phenolic/impregnated_substrate");
    static final ResourceLocation BOARD_FROM_WOOD_RECIPE =
            addon("assembler/phenolic/board_from_wood");
    static final ResourceLocation FORMALDEHYDE_RECIPE =
            addon("heat_chemical/phenolic/formaldehyde");
    static final ResourceLocation RESIN_RECIPE = addon("heat_chemical/phenolic/resin");
    static final ResourceLocation BOARD_RECIPE = addon("heat_chemical/phenolic/board");

    /**
     * The five fixed trial recipes: the impregnating assembly, the post-first-MV wood shortcut, and
     * the three native heat chemical pages. The registered phenolic family must equal exactly this
     * set; a missing or extra page is a failure, never a silent skip.
     */
    static final List<ResourceLocation> TRIAL_RECIPES = List.of(
            SUBSTRATE_RECIPE,
            BOARD_FROM_WOOD_RECIPE,
            FORMALDEHYDE_RECIPE,
            RESIN_RECIPE,
            BOARD_RECIPE);

    /** One fixed native HU page: duration, HU/t, required kelvin and no EU input at all. */
    private record HeatExpectation(ResourceLocation id, int duration, long heatPerTick, int kelvin) {}

    /** One fixed electric page: duration and EU/t. */
    private record ElectricExpectation(ResourceLocation id, int duration, long eut) {}

    private static final List<HeatExpectation> HEAT_EXPECTATIONS = List.of(
            new HeatExpectation(FORMALDEHYDE_RECIPE, 100, 20L, 573),
            new HeatExpectation(RESIN_RECIPE, 300, 25L, 623),
            new HeatExpectation(BOARD_RECIPE, 200, 30L, 648));

    private static final List<ElectricExpectation> ELECTRIC_EXPECTATIONS = List.of(
            new ElectricExpectation(SUBSTRATE_RECIPE, 100, 30L),
            new ElectricExpectation(BOARD_FROM_WOOD_RECIPE, 60, 30L));

    private PhenolicTrialTracking() {}

    /** The test expectation, deliberately independent of the production switch. */
    static boolean expected() {
        return Boolean.getBoolean(TRACKING_PROPERTY);
    }

    /** The production switch as seen by this JVM; only the dedicated server ever sets it. */
    static boolean localTrialEnabled() {
        return "true".equals(System.getProperty(TRIAL_PROPERTY));
    }

    /**
     * Asserts the product-switch contract of one side: the phenolic server must match the suite's
     * expectation and the tracking client must stay completely unflagged. The expectation signal
     * itself is a test property and never a product property.
     */
    static void requireLocalMode(boolean expectedProduction, String side) {
        if ("server".equals(side)) {
            String actual = System.getProperty(TRIAL_PROPERTY);
            boolean matched = expectedProduction ? "true".equals(actual) : actual == null;
            require(matched, "server production phenolicTrial is '" + actual + "' but the "
                    + (expectedProduction ? "phenolic" : "baseline") + " tracking scenario expects "
                    + (expectedProduction ? "-D" + TRIAL_PROPERTY + "=true"
                            : "the property to be absent")
                    + " (sq.test.phenolicTracking is the separate expectation signal)");
            return;
        }
        require(System.getProperty(TRIAL_PROPERTY) == null,
                "The tracking client must stay unflagged, but it carries -D" + TRIAL_PROPERTY
                        + "=" + System.getProperty(TRIAL_PROPERTY)
                        + "; the phenolic state must arrive through the recipe sync");
    }

    /**
     * Client readiness probe: false only while the synced manager still holds a mixed state or has
     * not delivered the trial recipes yet. Every expectation is asserted strictly afterwards, so a
     * wrong mode is a failure, never a retry.
     */
    static PressureTrialTracking.Readiness readiness(Level level, boolean trial) {
        RecipeManager manager = level.getRecipeManager();
        List<String> waiting = new ArrayList<>();
        for (ResourceLocation id : TRIAL_RECIPES) {
            if (manager.byKey(id).isPresent() != trial) {
                waiting.add(id + (trial ? " missing" : " unexpectedly present"));
            }
        }
        boolean stockPresent = manager.byKey(STOCK_WOOD_GLUE).isPresent();
        if (stockPresent == trial) {
            waiting.add(STOCK_WOOD_GLUE + (trial ? " unexpectedly present" : " missing"));
        }
        int checks = TRIAL_RECIPES.size() + 1;
        if (waiting.isEmpty()) {
            readinessChecks = 0;
            return new PressureTrialTracking.Readiness(true, (trial ? "phenolic recipe set ready"
                    : "baseline recipe set ready"), checks, 0);
        }
        if (++readinessChecks > MAX_READINESS_CHECKS) {
            throw new AssertionError("The " + (trial ? "phenolic" : "baseline")
                    + " client recipe manager did not settle after " + MAX_READINESS_CHECKS
                    + " checks (" + waiting.size() + " of " + checks
                    + " failed conditions): " + waiting);
        }
        return new PressureTrialTracking.Readiness(false, "waiting on " + waiting + " ("
                + waiting.size() + " of " + checks + " failed conditions, checks="
                + readinessChecks + ")", checks, waiting.size());
    }

    /**
     * Strict canonical observation of this process's effective manager. Every fixed expectation is
     * asserted here on both sides; the unchanged canonical fingerprint of every fixed recipe's full
     * inputs and outputs is returned so the other JVM can compare its network-synced copy. The
     * removal state of the stock route is part of the evidence map.
     */
    static Map<String, String> observe(Level level, boolean trial, String side) {
        RecipeManager manager = level.getRecipeManager();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("mode", trial ? "phenolic" : "baseline");

        boolean stockPresent = manager.byKey(STOCK_WOOD_GLUE).isPresent();
        if (trial) {
            require(!stockPresent, side + " phenolic trial still loads the stock wood+glue route "
                    + STOCK_WOOD_GLUE + "; the trial owns its replacement");
            values.put("stock." + STOCK_WOOD_GLUE, "absent");
        } else {
            GTRecipe stock = requireGt(manager, STOCK_WOOD_GLUE, side);
            requireStockWoodGlue(stock, side);
            values.put("stock." + STOCK_WOOD_GLUE,
                    "present|" + ElectronicRecipeSync.fingerprint(stock));
        }

        Set<ResourceLocation> family = new TreeSet<ResourceLocation>(
                Comparator.comparing(ResourceLocation::toString));
        for (Recipe<?> recipe : manager.getRecipes()) {
            if (isOptional(recipe.getId())) {
                family.add(recipe.getId());
            }
        }
        Set<ResourceLocation> expected = new LinkedHashSet<>(TRIAL_RECIPES);
        Set<ResourceLocation> actual = new LinkedHashSet<>(family);
        values.put("count.optional", Integer.toString(family.size()));
        values.put("count.contract", Integer.toString(TRIAL_RECIPES.size()));
        values.put("count.removed", Integer.toString(trial ? 1 : 0));

        if (trial) {
            List<ResourceLocation> missing = new ArrayList<>(expected);
            missing.removeAll(actual);
            List<ResourceLocation> extra = new ArrayList<>(actual);
            extra.removeAll(expected);
            require(missing.isEmpty() && extra.isEmpty(), side
                    + " phenolic trial recipe family must equal exactly the fixed five "
                    + expected + ", but loaded=" + actual + " missing=" + missing
                    + " unexpected=" + extra);
            for (ResourceLocation id : TRIAL_RECIPES) {
                GTRecipe recipe = requireGt(manager, id, side);
                requirePhenolicRecipe(recipe, side);
                values.put("recipe." + id, ElectronicRecipeSync.fingerprint(recipe));
            }
        } else {
            require(family.isEmpty(), side + " baseline must load none of the fixed phenolic "
                    + "recipes, but loads " + actual + "; only the stock wood+glue route "
                    + STOCK_WOOD_GLUE + " may remain");
        }
        return values;
    }

    /** The client and server compare the one authoritative evidence map key by key. */
    static void requireMatches(Map<String, String> server, Map<String, String> client) {
        SurvivalRecipeSync.requireMatches("the phenolic trial recipes", server, client);
    }

    /** The stock GTM route must really be the one wood dust + 50 mB glue -> one board page. */
    private static void requireStockWoodGlue(GTRecipe recipe, String side) {
        require(recipe.getType() == GTRecipeTypes.ASSEMBLER_RECIPES, side + " " + recipe.id
                + " must stay an assembler recipe, found " + recipe.getType().registryName);
        Item woodDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Wood).getItem();
        int wood = PressureTrialCatalog.inputItemAmount(recipe, woodDust);
        require(wood == STOCK_WOOD_DUST, side + " " + recipe.id + " consumes " + wood + " wood dust, "
                + "expected exactly " + STOCK_WOOD_DUST);
        int glue = PressureTrialCatalog.fluidAmount(
                recipe.getInputContents(FluidRecipeCapability.CAP), GTMaterials.Glue.getFluid());
        require(glue == STOCK_GLUE_MB, side + " " + recipe.id + " consumes " + glue + " mB glue, "
                + "expected exactly " + STOCK_GLUE_MB);
        Item board = GTItems.PHENOLIC_BOARD.asStack().getItem();
        int output = PressureTrialCatalog.outputItemAmount(recipe, board);
        require(output == STOCK_BOARD_OUTPUT, side + " " + recipe.id + " outputs " + output
                + " phenolic boards, expected exactly " + STOCK_BOARD_OUTPUT);
    }

    /** Asserts one fixed trial recipe: its map, timing/heat data and its exact declared gates. */
    private static void requirePhenolicRecipe(GTRecipe recipe, String side) {
        String context = side + " phenolic recipe " + recipe.id;
        HeatExpectation heat = heatExpectation(recipe.id);
        if (heat != null) {
            requireHeatRecipe(recipe, heat, context);
        } else {
            ElectricExpectation electric = electricExpectation(recipe.id);
            require(electric != null, context + " is not one of the fixed phenolic contract recipes "
                    + TRIAL_RECIPES);
            requireElectricRecipe(recipe, electric, context);
        }
        if (recipe.id.equals(FORMALDEHYDE_RECIPE)) {
            requireSilverCatalyst(recipe, context);
        }
        if (recipe.id.equals(BOARD_FROM_WOOD_RECIPE)) {
            requireMvCircuitShortcut(recipe, context);
        }
    }

    /** A native HU page: duration, HU/t and kelvin exact, and no EU input at all. */
    private static void requireHeatRecipe(GTRecipe recipe, HeatExpectation spec, String context) {
        require(recipe.getType() == NativeHeatRecipes.HEAT_CHEMICAL_RECIPES, context
                + " must stay on the native heat chemical map "
                + NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.registryName + ", found "
                + recipe.getType().registryName);
        require(recipe.duration == spec.duration(), context + " takes " + recipe.duration
                + " ticks, expected exactly " + spec.duration());
        long heat = heatOf(recipe);
        require(heat == spec.heatPerTick(), context + " consumes " + heat
                + " HU/t, expected exactly " + spec.heatPerTick());
        int temperature = temperatureOf(recipe);
        require(temperature == spec.kelvin(), context + " requires " + temperature
                + " K, expected exactly " + spec.kelvin() + " K");
        require(recipe.getInputContents(EURecipeCapability.CAP).isEmpty()
                        && recipe.getTickInputContents(EURecipeCapability.CAP).isEmpty()
                        && recipe.getInputEUt().getTotalEU() == 0L,
                context + " is a native HU recipe and must declare no EU input, but declares "
                        + recipe.getInputEUt().getTotalEU() + " EU/t");
    }

    /** An electric page: duration and EU/t exact. */
    private static void requireElectricRecipe(GTRecipe recipe, ElectricExpectation spec,
                                              String context) {
        require(recipe.getType() == GTRecipeTypes.ASSEMBLER_RECIPES, context
                + " must stay on the assembler map " + GTRecipeTypes.ASSEMBLER_RECIPES.registryName
                + ", found " + recipe.getType().registryName);
        require(recipe.duration == spec.duration(), context + " takes " + recipe.duration
                + " ticks, expected exactly " + spec.duration());
        long eu = recipe.getInputEUt().getTotalEU();
        require(eu == spec.eut(), context + " consumes " + eu + " EU/t, expected exactly "
                + spec.eut());
    }

    /**
     * The formaldehyde page must require the full 16 silver dust as one non-consumed (chance 0)
     * catalyst, never as a consumed input. Sized ingredients carry the count; the raw content
     * signature keeps the failure specific.
     */
    private static void requireSilverCatalyst(GTRecipe recipe, String context) {
        Item silverDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Silver).getItem();
        List<Content> inputs = recipe.getInputContents(ItemRecipeCapability.CAP);
        List<String> signatures = ElectronicRecipeSync.itemContentSignatures(inputs);
        int catalysts = 0;
        int silver = 0;
        for (Content content : inputs) {
            if (content == null || content.getContent() == null) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null || !contains(ingredient, silverDust)) continue;
            if (content.chance != 0) {
                throw new AssertionError(context + " declares " + amountOf(ingredient, silverDust)
                        + "x " + itemName(silverDust) + " as a consumed input (chance="
                        + content.chance + "); the formaldehyde catalyst must be unconsumed "
                        + "(chance 0). Raw item inputs=" + signatures);
            }
            catalysts++;
            silver = amountOf(ingredient, silverDust);
        }
        require(catalysts == 1, context + " must declare exactly one unconsumed "
                + itemName(silverDust) + " catalyst, found " + catalysts
                + " silver input content(s); raw item inputs=" + signatures);
        require(silver == FORMALDEHYDE_SILVER_DUST, context + " requires " + silver + "x "
                + itemName(silverDust) + " as its catalyst, expected exactly "
                + FORMALDEHYDE_SILVER_DUST + "; raw item inputs=" + signatures);
    }

    /**
     * The post-first-MV shortcut must consume exactly one wood dust and 50 mB glue and declare
     * exactly one non-consumed circuit gate: an ingredient that accepts every registered
     * {@link CustomTags#MV_CIRCUITS} member and rejects an LV electronic circuit.
     */
    private static void requireMvCircuitShortcut(GTRecipe recipe, String context) {
        Item woodDust = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Wood).getItem();
        int wood = PressureTrialCatalog.inputItemAmount(recipe, woodDust);
        require(wood == SHORTCUT_WOOD_DUST, context + " consumes " + wood + "x "
                + itemName(woodDust) + ", expected exactly " + SHORTCUT_WOOD_DUST);
        int glue = PressureTrialCatalog.fluidAmount(
                recipe.getInputContents(FluidRecipeCapability.CAP), GTMaterials.Glue.getFluid());
        require(glue == SHORTCUT_GLUE_MB, context + " consumes " + glue
                + " mB glue, expected exactly " + SHORTCUT_GLUE_MB);

        List<Content> inputs = recipe.getInputContents(ItemRecipeCapability.CAP);
        List<String> signatures = ElectronicRecipeSync.itemContentSignatures(inputs);
        List<Ingredient> catalysts = new ArrayList<>();
        for (Content content : inputs) {
            if (content == null || content.getContent() == null || content.chance != 0) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient != null) catalysts.add(ingredient);
        }
        require(catalysts.size() == 1, context + " must declare exactly one non-consumed circuit "
                + "catalyst, found " + catalysts.size() + " (chance 0 item contents); raw item "
                + "inputs=" + signatures);
        Ingredient catalyst = catalysts.get(0);

        ItemStack[] members = Ingredient.of(CustomTags.MV_CIRCUITS).getItems();
        require(members.length > 0, context + " gate tag " + CustomTags.MV_CIRCUITS.location()
                + " resolves to no registered item, so its MV circuit membership cannot be proven");
        for (ItemStack member : members) {
            require(catalyst.test(member), context + " non-consumed catalyst rejects the registered "
                    + "MV circuit " + itemName(member.getItem()) + " of "
                    + CustomTags.MV_CIRCUITS.location() + "; raw item inputs=" + signatures);
        }
        ItemStack lvCircuit = GTItems.ELECTRONIC_CIRCUIT_LV.asStack();
        require(!catalyst.test(lvCircuit), context + " non-consumed catalyst accepts the LV circuit "
                + itemName(lvCircuit.getItem())
                + ", but the shortcut gate must reject LV electronic circuits; raw item inputs="
                + signatures);
    }

    /** Every addon recipe whose path names the phenolic chain belongs to the optional trial. */
    private static boolean isOptional(ResourceLocation id) {
        return MOD_NAMESPACE.equals(id.getNamespace())
                && id.getPath().toLowerCase(Locale.ROOT).contains("phenolic");
    }

    private static HeatExpectation heatExpectation(ResourceLocation id) {
        for (HeatExpectation spec : HEAT_EXPECTATIONS) {
            if (spec.id().equals(id)) return spec;
        }
        return null;
    }

    private static ElectricExpectation electricExpectation(ResourceLocation id) {
        for (ElectricExpectation spec : ELECTRIC_EXPECTATIONS) {
            if (spec.id().equals(id)) return spec;
        }
        return null;
    }

    /** The effective amount of one item inside an ingredient, respecting sized ingredients. */
    private static int amountOf(Ingredient ingredient, Item item) {
        if (ingredient instanceof SizedIngredient sized && contains(sized, item)) {
            return sized.getAmount();
        }
        for (ItemStack stack : ingredient.getItems()) {
            if (stack.is(item)) return stack.getCount();
        }
        return 0;
    }

    private static boolean contains(Ingredient ingredient, Item item) {
        for (ItemStack stack : ingredient.getItems()) {
            if (stack.is(item)) return true;
        }
        return false;
    }

    /** The full declared HU/t tick input, read from the same capability payload the fingerprint uses. */
    private static long heatOf(GTRecipe recipe) {
        long total = 0L;
        for (Content content : recipe.getTickInputContents(HeatRecipeCapability.CAP)) {
            if (content == null || content.getContent() == null) continue;
            Long amount = HeatRecipeCapability.CAP.of(content.getContent());
            if (amount != null) total += amount;
        }
        return total;
    }

    /** The strictest declared temperature condition in kelvin, or -1 when the page declares none. */
    private static int temperatureOf(GTRecipe recipe) {
        int required = -1;
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperature) {
                required = Math.max(required, temperature.getMinKelvin());
            }
        }
        return required;
    }

    private static GTRecipe requireGt(RecipeManager manager, ResourceLocation id, String side) {
        var loaded = manager.byKey(id);
        require(loaded.isPresent() && loaded.get() instanceof GTRecipe,
                side + " effective recipe manager is missing GT recipe " + id);
        return (GTRecipe) loaded.get();
    }

    private static String itemName(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    private static ResourceLocation addon(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_NAMESPACE, path);
    }

    private static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
