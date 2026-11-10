package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dedicated handshake observation of the bronze pressure profile, which is installed permanently
 * in the shipped product and needs no JVM property.
 *
 * <p>Both JVMs read their own effective {@link RecipeManager}; the server publishes one
 * authoritative {@code pressure-recipes} map, and the server writes PASS only when the unflagged
 * client's independently observed map is equal. The old
 * {@code stellar_quantum_steam.bronzePressureTrial} switch must not be present on either process:
 * the profile is verified as an always-on product feature, not as a trial mode.</p>
 *
 * <p>Pressure mode removes the native hand vacuum-tube page and the two old heat-tube fallbacks,
 * adds the three machine pages plus the vacuum-tube core page, and adds the vacuum-chamber and
 * assembler LV routes listed in {@link PressureTrialCatalog}. The client must observe exactly that
 * installed set after the normal recipe sync.</p>
 */
final class PressureTrialTracking {

    private static final String PRESSURE_PROPERTY = "stellar_quantum_steam.bronzePressureTrial";
    /** A wrong state must fail with its failed conditions instead of waiting for the suite timeout. */
    private static final int MAX_READINESS_CHECKS = 6_000;
    private static int readinessChecks;

    /**
     * Client readiness: true only when every installed pressure expectation is present/absent as
     * required. {@code checks} is the number of conditions evaluated and {@code failed} the number
     * that did not hold on this attempt; both are reported in the diagnostic and failure message.
     */
    record Readiness(boolean ready, String diagnostic, int checks, int failed) {}

    private PressureTrialTracking() {}

    /** The retired production switch as seen by this JVM; it must stay unset everywhere. */
    static boolean localPressureEnabled() {
        return "true".equals(System.getProperty(PRESSURE_PROPERTY));
    }

    /**
     * The installed profile needs no switch. Both the dedicated server and the tracking client
     * must prove that this launch did not rely on the retired property.
     */
    static void requireLocalMode(String side) {
        require(System.getProperty(PRESSURE_PROPERTY) == null, side
                + " must not set the retired production switch -D" + PRESSURE_PROPERTY
                + "; the bronze pressure profile is permanently installed. Found '"
                + System.getProperty(PRESSURE_PROPERTY) + "'");
    }

    /**
     * Client readiness probe: false only while the synced manager still holds a mixed state. Every
     * expectation is asserted strictly afterwards, so a wrong state is a failure, never a retry.
     */
    static Readiness readiness(Level level) {
        RecipeManager manager = level.getRecipeManager();
        int checks = PressureTrialCatalog.CRAFTING_PAGES.size()
                + PressureTrialCatalog.RECIPES.size() + 1
                + ElectronicRecipeSync.pressureRemovedIds().size();
        List<String> waiting = new ArrayList<>();
        for (PressureTrialCatalog.CraftingPage page : PressureTrialCatalog.CRAFTING_PAGES) {
            ResourceLocation id = PressureTrialCatalog.id(page.path());
            if (manager.byKey(id).isEmpty()) {
                waiting.add(id + " missing");
            }
        }
        for (PressureTrialCatalog.GtRecipe spec : PressureTrialCatalog.RECIPES) {
            ResourceLocation id = PressureTrialCatalog.id(spec.path());
            if (manager.byKey(id).isEmpty()) {
                waiting.add(id + " missing");
            }
        }
        if (manager.byKey(PressureTrialCatalog.HAND_TUBE).isPresent()) {
            waiting.add(PressureTrialCatalog.HAND_TUBE + " unexpectedly present");
        }
        for (ResourceLocation id : ElectronicRecipeSync.pressureRemovedIds()) {
            if (manager.byKey(id).isPresent()) {
                waiting.add(id + " unexpectedly present");
            }
        }
        if (waiting.isEmpty()) {
            readinessChecks = 0;
            return new Readiness(true, "installed pressure recipe set ready", checks, 0);
        }
        if (++readinessChecks > MAX_READINESS_CHECKS) {
            throw new AssertionError("The client recipe manager did not settle on the installed "
                    + "pressure recipe set after " + MAX_READINESS_CHECKS + " checks ("
                    + waiting.size() + " of " + checks + " failed conditions): " + waiting);
        }
        return new Readiness(false, "waiting on " + waiting + " (" + waiting.size() + " of "
                + checks + " failed conditions, checks=" + readinessChecks + ")", checks,
                waiting.size());
    }

    /**
     * Strict canonical observation of this process's effective managers. Every installed
     * expectation is asserted here. The returned map is the single synchronized evidence contract
     * used for the handshake's PASS decision.
     */
    static Map<String, String> observe(Level level, String side) {
        RecipeManager manager = level.getRecipeManager();
        RegistryAccess registries = level.registryAccess();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("mode", "installed");
        // Explicit counters so a reduced catalogue cannot pass by observing nothing.
        values.put("count.crafting", Integer.toString(PressureTrialCatalog.CRAFTING_PAGES.size()));
        values.put("count.machinePages",
                Integer.toString(PressureTrialCatalog.MACHINE_PAGES.size()));
        values.put("count.recipes", Integer.toString(PressureTrialCatalog.RECIPES.size()));
        values.put("count.removed", Integer.toString(ElectronicRecipeSync.removedCount()));

        // The two old heat vacuum-tube fallbacks are an explicit failed condition, not only a
        // filtered expectation list: both JVMs assert their wire-visible absence.
        ElectronicRecipeSync.requirePressureRemovalVisible(manager, side);
        values.put("removed.heatTubes", "absent");

        require(manager.byKey(PressureTrialCatalog.HAND_TUBE).isEmpty(),
                side + " installed pressure profile still contains the native hand route "
                        + PressureTrialCatalog.HAND_TUBE);
        values.put("hand-tube", "absent");

        for (PressureTrialCatalog.CraftingPage page : PressureTrialCatalog.CRAFTING_PAGES) {
            ResourceLocation id = PressureTrialCatalog.id(page.path());
            var loaded = manager.byKey(id);
            require(loaded.isPresent() && loaded.get() instanceof ShapedRecipe,
                    side + " effective crafting manager is missing shaped " + id);
            CraftingRecipe recipe = (CraftingRecipe) loaded.get();
            ItemStack result = recipe.getResultItem(registries);
            Item expected = PressureTrialCatalog.item(page.result());
            require(result.is(expected) && result.getCount() == page.count(),
                    side + " " + id + " outputs " + result + ", expected "
                            + page.result() + " x" + page.count());
            values.put("craft." + page.path(),
                    SurvivalRecipeSync.fingerprint(recipe, registries));
        }

        for (PressureTrialCatalog.GtRecipe spec : PressureTrialCatalog.RECIPES) {
            ResourceLocation id = PressureTrialCatalog.id(spec.path());
            GTRecipe recipe = requireGt(manager, id, side);
            requireMatches(recipe, spec, side);
            values.put("recipe." + spec.path(), fingerprint(recipe));
        }
        return values;
    }

    /** The client and server compare the one authoritative evidence map key by key. */
    static void requireMatches(Map<String, String> server, Map<String, String> client) {
        SurvivalRecipeSync.requireMatches("the installed bronze pressure recipes", server, client);
    }

    /**
     * Asserts one raw manager recipe against the catalogue: full id, owning type, duration, EU/t,
     * the double pressure metadata from {@code recipe.data}, every declared item/fluid amount and
     * at least one output. Null content lists are not asserted.
     */
    static void requireMatches(GTRecipe recipe, PressureTrialCatalog.GtRecipe spec, String side) {
        String context = side + " pressure recipe " + PressureTrialCatalog.id(spec.path());
        require(recipe.id.equals(PressureTrialCatalog.id(spec.path())),
                context + " has id " + recipe.id);
        require(recipe.getType().registryName.toString().equals(spec.type()),
                context + " has type " + recipe.getType().registryName + ", expected " + spec.type());
        if (spec.duration() >= 0) {
            require(recipe.duration == spec.duration(), context + " has duration "
                    + recipe.duration + ", expected " + spec.duration());
        }
        if (spec.eu() >= 0L) {
            long eu = recipe.getInputEUt().getTotalEU();
            require(eu == spec.eu(), context + " declares " + eu + " EU/t, expected " + spec.eu());
        }
        if (!Double.isNaN(spec.pressure())) {
            require(recipe.data.contains(PressureTrialCatalog.PRESSURE_KEY),
                    context + " lost recipe.data." + PressureTrialCatalog.PRESSURE_KEY);
            double pressure = recipe.data.getDouble(PressureTrialCatalog.PRESSURE_KEY);
            require(pressure == spec.pressure(), context + " stores pressure " + pressure
                    + " Pa, expected " + spec.pressure() + " Pa");
        } else {
            // Assembler routes are pressure-agnostic; a stray chamber pressure would mean the
            // route was registered with the wrong metadata and must fail, not be skipped.
            require(!recipe.data.contains(PressureTrialCatalog.PRESSURE_KEY),
                    context + " must not carry recipe.data." + PressureTrialCatalog.PRESSURE_KEY
                            + " but stores "
                            + recipe.data.getDouble(PressureTrialCatalog.PRESSURE_KEY) + " Pa");
        }
        if (spec.itemInputs() != null) {
            for (PressureTrialCatalog.ItemAmount expected : spec.itemInputs()) {
                Item item = PressureTrialCatalog.item(expected.item());
                int actual = PressureTrialCatalog.inputItemAmount(recipe, item);
                require(actual == expected.amount(), context + " consumes " + actual + "x"
                        + expected.item() + ", expected " + expected.amount());
            }
        }
        if (spec.fluidInputs() != null) {
            for (PressureTrialCatalog.FluidAmount expected : spec.fluidInputs()) {
                Fluid fluid = PressureTrialCatalog.fluid(expected.fluid());
                int actual = PressureTrialCatalog.fluidAmount(
                        recipe.getInputContents(FluidRecipeCapability.CAP), fluid);
                require(actual == expected.amount(), context + " consumes " + actual + " mB "
                        + expected.fluid() + ", expected " + expected.amount());
            }
        }
        if (spec.itemOutputs() != null) {
            for (PressureTrialCatalog.ItemAmount expected : spec.itemOutputs()) {
                Item item = PressureTrialCatalog.item(expected.item());
                int actual = PressureTrialCatalog.outputItemAmount(recipe, item);
                require(actual == expected.amount(), context + " outputs " + actual + "x"
                        + expected.item() + ", expected " + expected.amount());
            }
        }
        if (spec.fluidOutputs() != null) {
            for (PressureTrialCatalog.FluidAmount expected : spec.fluidOutputs()) {
                Fluid fluid = PressureTrialCatalog.fluid(expected.fluid());
                int actual = PressureTrialCatalog.fluidAmount(
                        recipe.getOutputContents(FluidRecipeCapability.CAP), fluid);
                require(actual == expected.amount(), context + " outputs " + actual + " mB "
                        + expected.fluid() + ", expected " + expected.amount());
            }
        }
        if (spec.fluidAnywhere() != null) {
            for (PressureTrialCatalog.FluidAmount expected : spec.fluidAnywhere()) {
                Fluid fluid = PressureTrialCatalog.fluid(expected.fluid());
                int actual = PressureTrialCatalog.fluidAmount(
                        recipe.getInputContents(FluidRecipeCapability.CAP), fluid)
                        + PressureTrialCatalog.fluidAmount(
                        recipe.getOutputContents(FluidRecipeCapability.CAP), fluid);
                require(actual == expected.amount(), context + " declares " + actual + " mB "
                        + expected.fluid() + " across input/output, expected " + expected.amount());
            }
        }
        require(!recipe.getOutputContents(ItemRecipeCapability.CAP).isEmpty()
                        || !recipe.getOutputContents(FluidRecipeCapability.CAP).isEmpty(),
                context + " declares no output at all: item="
                        + recipe.getOutputContents(ItemRecipeCapability.CAP) + " fluid="
                        + recipe.getOutputContents(FluidRecipeCapability.CAP));
    }

    /**
     * Canonical fingerprint of the raw manager copy: identity, type, duration, EU/t, pressure
     * metadata and every item/fluid input/output content. The client compares this string with the
     * server observation, so a missing or altered amount/pressure/content is a failure.
     */
    static String fingerprint(GTRecipe recipe) {
        return recipe.id + "|type=" + recipe.getType().registryName
                + "|duration=" + recipe.duration
                + "|eu=" + recipe.getInputEUt().getTotalEU()
                + "|pressure=" + (recipe.data.contains(PressureTrialCatalog.PRESSURE_KEY)
                ? Double.toString(recipe.data.getDouble(PressureTrialCatalog.PRESSURE_KEY))
                : "absent")
                + "|itemInputs=" + ElectronicRecipeSync.itemContentSignatures(
                recipe.getInputContents(ItemRecipeCapability.CAP))
                + "|fluidInputs=" + ElectronicRecipeSync.fluidContentSignatures(
                recipe.getInputContents(FluidRecipeCapability.CAP))
                + "|itemOutputs=" + ElectronicRecipeSync.itemContentSignatures(
                recipe.getOutputContents(ItemRecipeCapability.CAP))
                + "|fluidOutputs=" + ElectronicRecipeSync.fluidContentSignatures(
                recipe.getOutputContents(FluidRecipeCapability.CAP));
    }

    private static GTRecipe requireGt(RecipeManager manager, ResourceLocation id, String side) {
        var loaded = manager.byKey(id);
        require(loaded.isPresent() && loaded.get() instanceof GTRecipe,
                side + " effective recipe manager is missing GT recipe " + id);
        return (GTRecipe) loaded.get();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
