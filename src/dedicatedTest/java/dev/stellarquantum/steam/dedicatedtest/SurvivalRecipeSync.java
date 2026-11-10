package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

/**
 * Shared observation of the survival-access workbench recipes for the dedicated tracking run.
 *
 * <p>The server and the client are independent JVMs. Each side reads its own <em>effective</em>
 * crafting {@link RecipeManager} - never a static registry guess - and reduces the observation to
 * canonical fingerprints. {@link #requireMatches} then proves the two processes see the same
 * recipe ids, output counts and shapes. The client waits with {@link #isReady} until its synced
 * copy of the server recipe list has arrived; once ready, any difference is a failure.</p>
 *
 * <p>The targets include the twenty-six formerly missing survival recipes (eighteen ULV-UV
 * input/output heat ports plus the heat steam boiler, radiator, fluid drill, normal serpentine,
 * steam water pump, scalable storage and the two combustion combustors), the four sourced large
 * combustors, the two steam hatches and nine ULV-UV electric heaters. Every target must resolve
 * through the loaded manager to exactly one shaped workbench recipe, so a data-driven
 * {@code crafting/} page and a Java {@code shaped/} page are both accepted: only the real output
 * item identifies the recipe.</p>
 *
 * <p>The two steam hatches are checked exactly, not only by fingerprint: the effective recipe must
 * carry the {@code crafting/steam_import_hatch} or {@code crafting/steam_export_hatch} id, be a
 * one-wide two-tall shape with one output, and hold exactly one stack per slot whose item id is
 * {@code gtceu:bronze_drum} or {@code gtceu:bronze_machine_casing} in the agreed vertical order
 * (the import hatch has the drum on top, the export hatch has it at the bottom). Both JVMs resolve
 * the hatches and the GTCEu parts through {@link ForgeRegistries}, so no source registration field
 * is referenced.</p>
 *
 * <p>Item G is verified on both sides: the two generated {@code gtceu:extractor} dust-to-fluid
 * recycling ids must be absent. The positive controls keep this from passing on an empty or
 * unrelated manager: the forward latex extraction page and the untouched neighbouring
 * polyethylene dust recycling page must both still load as extractor recipes.</p>
 */
final class SurvivalRecipeSync {

    private static final String MOD_ID = "stellar_quantum_steam";

    /** Nine ULV-UV tiers in the same lower-case spelling as {@code ThermalMachines}. */
    private static final String[] TIERS = {
            "ulv", "lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv"
    };

    private static final Map<String, String> HEATER_CABLES = Map.of(
            "ulv", "red_alloy", "lv", "tin", "mv", "copper", "hv", "gold", "ev", "aluminium",
            "iv", "platinum", "luv", "niobium_titanium", "zpm", "vanadium_gallium", "uv", "yttrium_barium_cuprate");

    /** GTM's generated rubber recycling and conflicting precipitate grinding pages. */
    private static final List<ResourceLocation> REMOVED_RUBBER_RECIPES = List.of(
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/extract_latex_dust"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/extract_resin_dust"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "macerator/macerate_raw_rubber_precipitate_ingot"));

    /** Positive forward control: the real sticky-resin-to-latex extractor page stays loaded. */
    private static final ResourceLocation FORWARD_LATEX =
            ResourceLocation.fromNamespaceAndPath(MOD_ID, "extractor/rubber/sticky_resin_to_latex");

    /** Positive neighbour control: an untouched GTM dust recycling page of the same shape. */
    private static final ResourceLocation ANALOGOUS_DUST =
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/extract_polyethylene_dust");

    /** The two steam hatches added after the original thirty independently observed targets. */
    private static final String STEAM_IMPORT_HATCH = "steam_import_hatch";
    private static final String STEAM_EXPORT_HATCH = "steam_export_hatch";

    /** GTCEu parts of the two steam hatches, resolved by id instead of a source field. */
    private static final ResourceLocation BRONZE_DRUM =
            ResourceLocation.fromNamespaceAndPath("gtceu", "bronze_drum");
    private static final ResourceLocation BRONZE_MACHINE_CASING =
            ResourceLocation.fromNamespaceAndPath("gtceu", "bronze_machine_casing");

    /** Every item that must have a real survival workbench recipe, in tab order. */
    static final List<String> EXPECTED_PATHS = expectedPaths();

    private SurvivalRecipeSync() {}

    private static List<String> expectedPaths() {
        List<String> paths = new ArrayList<>();
        for (String tier : TIERS) {
            paths.add(tier + "_heat_input_hatch");
            paths.add(tier + "_heat_output_hatch");
            paths.add(tier + "_electric_heater");
        }
        paths.addAll(List.of(
                "heat_steam_boiler", "heat_radiator", "heat_fluid_drill", "basic_serpentine",
                "steam_water_pump", "scalable_storage",
                "combustion_combustor", "extreme_combustion_combustor"));
        paths.addAll(List.of(
                "large_bronze_combustor", "large_steel_combustor",
                "large_titanium_combustor", "large_tungstensteel_combustor"));
        paths.add(STEAM_IMPORT_HATCH);
        paths.add(STEAM_EXPORT_HATCH);
        return List.copyOf(paths);
    }

    /**
     * Readiness probe for the client: false only while the synced crafting list has not delivered
     * a target yet. A duplicate match or a missing registered item is a real failure and throws.
     */
    static boolean isReady(RecipeManager manager, RegistryAccess registries) {
        for (String path : EXPECTED_PATHS) {
            Item item = requireItem(path);
            List<CraftingRecipe> matches = craftingMatches(manager, registries, item);
            if (matches.isEmpty()) return false;
            requireSingle(path, matches);
        }
        return true;
    }

    /**
     * Strict canonical observation of this process's effective crafting manager. The returned map
     * is serialized with {@link TrackingProtocol#writeProperties}.
     */
    static Map<String, String> observe(RecipeManager manager, RegistryAccess registries) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String path : EXPECTED_PATHS) {
            Item item = requireItem(path);
            List<CraftingRecipe> matches = craftingMatches(manager, registries, item);
            if (matches.isEmpty()) {
                throw new AssertionError("No effective crafting recipe outputs the survival target "
                        + MOD_ID + ":" + path);
            }
            ShapedRecipe recipe = requireSingle(path, matches);
            requireSteamHatch(path, recipe, registries);
            String observation = fingerprint(recipe, registries);
            if (path.endsWith("_electric_heater")) {
                observation += heaterGrid(path, recipe, registries);
            }
            values.put("recipe." + path, observation);
        }

        for (ResourceLocation removed : REMOVED_RUBBER_RECIPES) {
            var loaded = manager.byKey(removed);
            if (loaded.isPresent()) {
                throw new AssertionError("Removed native rubber recipe is still in the "
                        + "effective crafting recipe manager: " + removed + " -> " + loaded.get());
            }
            values.put("removed." + removed, "absent");
        }

        var grindingId = ResourceLocation.fromNamespaceAndPath(MOD_ID, "macerator/rubber/precipitate_maceration");
        if (!(manager.byKey(grindingId).orElse(null) instanceof GTRecipe grinding)
                || grinding.getType() != GTRecipeTypes.MACERATOR_RECIPES) {
            throw new AssertionError("Missing precipitate macerator recipe: " + grindingId);
        }
        var products = ElectronicRecipeSync.itemContentSignatures(grinding.getOutputContents(ItemRecipeCapability.CAP));
        if (!products.equals(List.of("[gtceu:raw_rubber_dustx3]@10000/10000+0"))) {
            throw new AssertionError(grindingId + " must output three raw rubber dust, found " + products);
        }
        values.put("control." + grindingId, products.get(0));

        GTRecipe forward = requireExtractor(manager, FORWARD_LATEX);
        GTRecipe analogous = requireExtractor(manager, ANALOGOUS_DUST);
        values.put("control.forward", forward.getId().toString());
        values.put("control.analogous", analogous.getId().toString());
        return values;
    }

    /** Compares the client's independent observation with the canonical server observation. */
    static void requireMatches(Map<String, String> server, Map<String, String> client) {
        requireMatches("the survival-access workbench targets", server, client);
    }

    /** Shared map comparison for every dedicated handshake that publishes recipe observations. */
    static void requireMatches(String subject, Map<String, String> server,
                               Map<String, String> client) {
        if (server.equals(client)) return;
        StringBuilder difference = new StringBuilder();
        TreeSet<String> keys = new TreeSet<>(server.keySet());
        keys.addAll(client.keySet());
        for (String key : keys) {
            String expected = server.get(key);
            String actual = client.get(key);
            if (!Objects.equals(expected, actual)) {
                difference.append("\n  ").append(key).append(": server=").append(expected)
                        .append(" client=").append(actual);
            }
        }
        throw new AssertionError("The server and client effective recipe managers differ on "
                + subject + ":" + difference);
    }

    static String fingerprint(CraftingRecipe recipe, RegistryAccess registries) {
        ItemStack result = recipe.getResultItem(registries);
        String shape = recipe instanceof ShapedRecipe shaped
                ? shaped.getWidth() + "x" + shaped.getHeight()
                : "not-shaped:" + recipe.getClass().getName();
        return recipe.getId() + "|" + result.getCount() + "|" + shape;
    }

    private static Item requireItem(String path) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
        Item item = ForgeRegistries.ITEMS.getValue(id);
        if (item == null) {
            throw new AssertionError("The survival target item is not registered: " + id);
        }
        return item;
    }

    private static List<CraftingRecipe> craftingMatches(RecipeManager manager,
                                                        RegistryAccess registries, Item target) {
        List<CraftingRecipe> matches = new ArrayList<>();
        for (CraftingRecipe recipe : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
            if (recipe.getResultItem(registries).is(target)) matches.add(recipe);
        }
        return matches;
    }

    private static ShapedRecipe requireSingle(String path, List<CraftingRecipe> matches) {
        if (matches.size() != 1) {
            throw new AssertionError("Expected exactly one effective workbench recipe for "
                    + MOD_ID + ":" + path + ", found " + matches.size() + ": "
                    + matches.stream().map(recipe -> recipe.getId().toString()).toList());
        }
        CraftingRecipe recipe = matches.get(0);
        if (!(recipe instanceof ShapedRecipe shaped)) {
            throw new AssertionError("The survival recipe for " + MOD_ID + ":" + path
                    + " must be shaped, found " + recipe.getClass().getName() + " ("
                    + recipe.getId() + ")");
        }
        return shaped;
    }

    /** Checks the exact recipe id, 1x2 shape, one output and the exact drum/casing id in each of
     * the two slots for the two steam hatches; a no-op for the original thirty. */
    private static void requireSteamHatch(String path, ShapedRecipe recipe,
                                          RegistryAccess registries) {
        final boolean importHatch = STEAM_IMPORT_HATCH.equals(path);
        if (!importHatch && !STEAM_EXPORT_HATCH.equals(path)) return;
        ResourceLocation expectedId =
                ResourceLocation.fromNamespaceAndPath(MOD_ID, "crafting/" + path);
        if (!expectedId.equals(recipe.getId()) || recipe.getWidth() != 1
                || recipe.getHeight() != 2 || recipe.getResultItem(registries).getCount() != 1) {
            throw new AssertionError("The steam hatch " + MOD_ID + ":" + path + " must load as "
                    + expectedId + ", 1x2, one output, found " + fingerprint(recipe, registries));
        }
        ResourceLocation drum = requireGtceuItem(BRONZE_DRUM);
        ResourceLocation casing = requireGtceuItem(BRONZE_MACHINE_CASING);
        requireIngredient(path, recipe, 0, "top", importHatch ? drum : casing);
        requireIngredient(path, recipe, 1, "bottom", importHatch ? casing : drum);
    }

    private static String heaterGrid(String path, ShapedRecipe recipe, RegistryAccess registries) {
        String tier = path.substring(0, path.length() - "_electric_heater".length());
        ResourceLocation cable = ResourceLocation.fromNamespaceAndPath("gtceu", HEATER_CABLES.get(tier) + "_hex_cable");
        ResourceLocation coil = ResourceLocation.fromNamespaceAndPath("gtceu", tier + "_voltage_coil");
        ResourceLocation hull = ResourceLocation.fromNamespaceAndPath("gtceu", tier + "_machine_hull");
        ItemStack output = recipe.getResultItem(registries);
        if (!recipe.getId().equals(ResourceLocation.fromNamespaceAndPath(MOD_ID, "shaped/" + path))
                || !output.is(requireItem(path)) || output.getCount() != 1
                || recipe.getWidth() != 3 || recipe.getHeight() != 3) {
            throw new AssertionError("Incorrect electric heater craft for " + path + ": " + fingerprint(recipe, registries));
        }
        List<ResourceLocation> expectedGrid = List.of(cable, coil, cable, coil, hull, coil, cable, coil, cable);
        for (int slot = 0; slot < expectedGrid.size(); slot++) {
            requireIngredient(path, recipe, slot, "3x3 heater grid", expectedGrid.get(slot));
        }
        return "|output=" + ForgeRegistries.ITEMS.getKey(output.getItem()) + "|grid=" + expectedGrid;
    }

    private static ResourceLocation requireGtceuItem(ResourceLocation id) {
        if (ForgeRegistries.ITEMS.getValue(id) == null) {
            throw new AssertionError("The steam hatch GTCEu item is not registered: " + id);
        }
        return id;
    }

    private static void requireIngredient(String path, ShapedRecipe recipe, int slot, String where,
                                          ResourceLocation expected) {
        List<Ingredient> grid = recipe.getIngredients();
        ItemStack[] stacks = slot < grid.size() ? grid.get(slot).getItems() : new ItemStack[0];
        List<ResourceLocation> actual = Arrays.stream(stacks)
                .map(stack -> ForgeRegistries.ITEMS.getKey(stack.getItem())).toList();
        if (stacks.length != 1 || !List.of(expected).equals(actual)) {
            throw new AssertionError("Craft " + MOD_ID + ":" + path + " " + where
                    + " ingredient (slot " + slot + ") must be exactly " + expected
                    + ", found " + actual);
        }
    }

    private static GTRecipe requireExtractor(RecipeManager manager, ResourceLocation id) {
        var loaded = manager.byKey(id);
        if (loaded.isEmpty()) {
            throw new AssertionError("Positive forward control recipe is missing: " + id);
        }
        if (!(loaded.get() instanceof GTRecipe recipe)) {
            throw new AssertionError("Positive forward control " + id + " is not a GTRecipe, found "
                    + loaded.get().getClass().getName());
        }
        if (recipe.getType() != GTRecipeTypes.EXTRACTOR_RECIPES) {
            throw new AssertionError("Positive forward control " + id
                    + " is not an extractor recipe, found " + recipe.getType());
        }
        return recipe;
    }
}
