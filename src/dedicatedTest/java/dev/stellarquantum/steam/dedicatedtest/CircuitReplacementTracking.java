package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dedicated handshake observation of the isolated GTSteam 1.9 circuit replacement trial. Both JVMs
 * read their own effective {@link RecipeManager}; the server publishes one authoritative
 * {@code circuit-recipes} map, and the server writes PASS only when the client's independently
 * observed map is equal. Each side asserts baseline/trial visibility, the legal 2/4 component
 * outputs, retained hand/plain vacuum tubes, LV/MV hatch tiers plus a named tag item, and native HU
 * LV/MV. Precise golden ingredient amounts live in the GameTest contract.
 */
final class CircuitReplacementTracking {

    private static final String TRACKING_PROPERTY = "sq.test.circuitTracking";
    private static final String REPLACEMENT_PROPERTY = "stellar_quantum_steam.circuitReplacement";

    private static final List<ResourceLocation> REPLACED_WORKBENCH = List.of(
            gtceu("shaped/coated_board"), gtceu("shapeless/coated_board_1x"),
            gtceu("shaped/basic_circuit_board"), gtceu("shaped/electronic_circuit_lv"),
            gtceu("shaped/electronic_circuit_mv"), gtceu("shaped/resistor_wire"),
            gtceu("shaped/resistor_wire_fine"), gtceu("shaped/resistor_wire_charcoal"),
            gtceu("shaped/resistor_wire_fine_charcoal"), gtceu("shaped/resistor_wire_carbon"),
            gtceu("shaped/resistor_wire_fine_carbon"));
    private static final ResourceLocation HAND_TUBE = gtceu("shaped/vacuum_tube");
    private static final ResourceLocation PLAIN_TUBE = gtceu("assembler/vacuum_tube_plain");
    private static final String NATIVE_HU_LV = "heat_electronic_processor/electronic_circuit_lv";
    private static final String NATIVE_HU_MV = "heat_electronic_processor/electronic_circuit_mv";

    /** One assembler route and the exact output its manager copy must carry when visible. */
    private record Assembly(ResourceLocation id, Item result, int count, boolean trialOnly) {}

    private static final Item TUBE = GTItems.VACUUM_TUBE.asStack().getItem();
    private static final Item COMPONENTS = SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem();
    private static final List<Assembly> ASSEMBLERS = List.of(
            new Assembly(gtceu("assembler/vacuum_tube_red_alloy"), TUBE, 3, false),
            new Assembly(gtceu("assembler/vacuum_tube_red_alloy_annealed"), TUBE, 4, false),
            new Assembly(id("assembler/vacuum_tube_components_copper"), COMPONENTS, 2, true),
            new Assembly(id("assembler/vacuum_tube_components_annealed_copper"), COMPONENTS, 4, true));

    private CircuitReplacementTracking() {}

    /** The test expectation, deliberately independent of the production toggle. */
    static boolean trackingExpected() {
        return Boolean.getBoolean(TRACKING_PROPERTY);
    }

    /** The production switch as seen by this JVM. */
    static boolean localReplacementEnabled() {
        return Boolean.getBoolean(REPLACEMENT_PROPERTY);
    }

    /**
     * The server owns the trial switch; the client must never set it, even though the trial recipe
     * set reaches it through the normal server recipe sync.
     */
    static void requireLocalMode(boolean expected, String side) {
        boolean actual = localReplacementEnabled();
        require(actual == expected, side + " production circuitReplacement is " + actual
                + " but the " + (expected ? "trial" : "baseline") + " scenario expects "
                + expected + " (sq.test.circuitTracking is the separate expectation signal)");
    }

    /** Client readiness probe: false only while the synced manager is still incomplete. */
    static boolean isReady(Level level, boolean expectedTrial, boolean pressureTrial) {
        RecipeManager manager = level.getRecipeManager();
        return REPLACED_WORKBENCH.stream()
                .noneMatch(recipe -> manager.byKey(recipe).isPresent() == expectedTrial)
                && ASSEMBLERS.stream().noneMatch(route -> manager.byKey(route.id()).isPresent()
                != (expectedTrial == route.trialOnly()))
                && manager.byKey(HAND_TUBE).isPresent() == !pressureTrial
                && manager.byKey(PLAIN_TUBE).isPresent()
                && manager.byKey(id(NATIVE_HU_LV)).isPresent()
                && manager.byKey(id(NATIVE_HU_MV)).isPresent();
    }

    /**
     * Strict canonical observation of this process's effective managers. Every expectation is
     * asserted here, so a wrong mode is a failure, never a retry. The returned map is the single
     * synchronized evidence contract used for the handshake's PASS decision. The pressure trial
     * alone removes the native hand tube; the plain assembler tube stays retained everywhere.
     */
    static Map<String, String> observe(Level level, boolean trial, boolean pressureTrial,
                                       String side) {
        RecipeManager manager = level.getRecipeManager();
        RegistryAccess registries = level.registryAccess();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("mode", trial ? "trial" : "baseline");

        for (ResourceLocation recipe : REPLACED_WORKBENCH) {
            if (trial) {
                require(manager.byKey(recipe).isEmpty(),
                        side + " trial still contains the replaced route " + recipe);
                values.put("workbench." + recipe, "absent");
            } else {
                values.put("workbench." + recipe, SurvivalRecipeSync.fingerprint(
                        crafting(manager, recipe, side), registries));
            }
        }
        for (Assembly route : ASSEMBLERS) observeAssembly(values, manager, route, trial, side);

        if (pressureTrial) {
            require(manager.byKey(HAND_TUBE).isEmpty(),
                    side + " pressure trial still contains the native hand tube " + HAND_TUBE);
            values.put("retained." + HAND_TUBE, "absent");
        } else {
            CraftingRecipe hand = crafting(manager, HAND_TUBE, side);
            ItemStack handResult = hand.getResultItem(registries);
            require(handResult.is(TUBE) && handResult.getCount() == 1,
                    side + " " + HAND_TUBE + " must retain one native vacuum tube, found " + handResult);
            values.put("retained." + HAND_TUBE, SurvivalRecipeSync.fingerprint(hand, registries));
        }

        GTRecipe plain = requireGt(manager, PLAIN_TUBE, side);
        requireOutput(plain, TUBE, 2, side);
        values.put("retained." + PLAIN_TUBE, assemblyFingerprint(plain));

        values.put("native." + NATIVE_HU_LV, nativeHu(manager, NATIVE_HU_LV, side));
        values.put("native." + NATIVE_HU_MV, nativeHu(manager, NATIVE_HU_MV, side));

        values.put("heat-input.lv", hatch(manager, registries, "lv",
                ThermalMachines.LV_HEAT_INPUT_HATCH.asStack().getItem(),
                trial ? CustomTags.ULV_CIRCUITS : CustomTags.LV_CIRCUITS,
                trial ? GTItems.VACUUM_TUBE.get() : GTItems.ELECTRONIC_CIRCUIT_LV.get(), side));
        values.put("heat-input.mv", hatch(manager, registries, "mv",
                ThermalMachines.HEAT_INPUT_HATCH[GTValues.MV].asStack().getItem(),
                trial ? CustomTags.LV_CIRCUITS : CustomTags.MV_CIRCUITS,
                trial ? GTItems.ELECTRONIC_CIRCUIT_LV.get() : GTItems.ELECTRONIC_CIRCUIT_MV.get(),
                side));
        return values;
    }

    /** The client and server compare the one authoritative evidence map key by key. */
    static void requireMatches(Map<String, String> server, Map<String, String> client) {
        SurvivalRecipeSync.requireMatches("the circuit replacement targets", server, client);
    }

    private static void observeAssembly(Map<String, String> values, RecipeManager manager,
                                        Assembly route, boolean trial, String side) {
        boolean visible = trial == route.trialOnly();
        if (!visible) {
            require(manager.byKey(route.id()).isEmpty(), side + " " + route.id()
                    + " must be absent in the " + (trial ? "trial" : "baseline") + " profile");
            values.put("assembler." + route.id(), "absent");
            return;
        }
        GTRecipe recipe = requireGt(manager, route.id(), side);
        require(recipe.getType() == GTRecipeTypes.ASSEMBLER_RECIPES,
                side + " " + route.id() + " has type " + recipe.getType().registryName);
        requireOutput(recipe, route.result(), route.count(), side);
        values.put("assembler." + route.id(), assemblyFingerprint(recipe));
    }

    private static void requireOutput(GTRecipe recipe, Item result, int count, String side) {
        List<Content> outputs = recipe.getOutputContents(ItemRecipeCapability.CAP);
        require(outputs.size() == 1,
                side + " " + recipe.id + " has " + outputs.size() + " item outputs");
        ItemStack stack = ItemRecipeCapability.CAP.of(outputs.get(0).getContent()).getItems()[0];
        require(stack.is(result) && stack.getCount() == count, side + " " + recipe.id
                + " outputs " + itemName(stack.getItem()) + " x" + stack.getCount()
                + ", expected " + itemName(result) + " x" + count);
    }

    /** Reuses the electronic fixture's general item/fluid signatures; assemblers carry no HU. */
    private static String assemblyFingerprint(GTRecipe recipe) {
        return recipe.id + "|type=" + recipe.getType().registryName
                + "|duration=" + recipe.duration
                + "|eu=" + recipe.getInputEUt().getTotalEU()
                + "|inputs=" + ElectronicRecipeSync.itemContentSignatures(
                        recipe.getInputContents(ItemRecipeCapability.CAP))
                + ElectronicRecipeSync.fluidContentSignatures(
                        recipe.getInputContents(FluidRecipeCapability.CAP))
                + "|outputs=" + ElectronicRecipeSync.itemContentSignatures(
                        recipe.getOutputContents(ItemRecipeCapability.CAP))
                + ElectronicRecipeSync.fluidContentSignatures(
                        recipe.getOutputContents(FluidRecipeCapability.CAP));
    }

    private static CraftingRecipe crafting(RecipeManager manager, ResourceLocation id, String side) {
        var loaded = manager.byKey(id);
        require(loaded.isPresent() && loaded.get() instanceof CraftingRecipe,
                side + " effective crafting manager is missing " + id);
        return (CraftingRecipe) loaded.get();
    }

    private static String nativeHu(RecipeManager manager, String path, String side) {
        var spec = ElectronicRecipeSync.specs().stream()
                .filter(candidate -> candidate.path().equals(path))
                .findFirst()
                .orElseThrow(() -> new AssertionError("The electronic fixture is missing native HU "
                        + path));
        GTRecipe recipe = requireGt(manager, id(path), side);
        ElectronicRecipeSync.requireMatches(recipe, spec, side);
        return ElectronicRecipeSync.fingerprint(recipe);
    }

    /**
     * Fingerprints one heat input hatch craft and proves its center accepts a named item from the
     * expected tier tag. The default keeps LV/MV; the trial moves the hatches to ULV/LV.
     */
    private static String hatch(RecipeManager manager, RegistryAccess registries, String tier,
                                Item hatch, TagKey<Item> tag, Item known, String side) {
        CraftingRecipe loaded = crafting(manager, id("crafting/" + tier + "_heat_input_hatch"), side);
        require(loaded instanceof ShapedRecipe, side + " " + loaded.getId() + " must stay shaped");
        ShapedRecipe recipe = (ShapedRecipe) loaded;
        ItemStack result = recipe.getResultItem(registries);
        require(result.is(hatch) && result.getCount() == 1, side + " " + recipe.getId()
                + " must output one " + itemName(hatch) + ", found " + result);
        List<Ingredient> grid = recipe.getIngredients();
        require(grid.size() == 9 && grid.get(4).test(new ItemStack(known)),
                side + " " + recipe.getId() + " center slot must accept " + itemName(known));
        require(Ingredient.of(tag).test(new ItemStack(known)),
                side + " tag " + tag.location() + " must contain the named " + itemName(known));
        return SurvivalRecipeSync.fingerprint(recipe, registries)
                + "|slot=4|tag=" + tag.location() + "|known=" + itemName(known);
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

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", path);
    }

    private static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
