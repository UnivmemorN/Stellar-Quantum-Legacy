package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.addon.GTAddon;
import com.gregtechceu.gtceu.api.addon.IGTAddon;
import com.gregtechceu.gtceu.api.registry.registrate.GTRegistrate;
import dev.stellarquantum.steam.heat.ThermalRecipeRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.function.Consumer;

@GTAddon
public final class GTSteamAddon implements IGTAddon {
    /**
     * GTM 7.5.3 refuses a second recipe with the same inputs in a recipe type. These exact
     * vanilla GTCEu recipes are replaced by the GTSteam 1.9 rubber entries registered below.
     */
    private static final List<ResourceLocation> REPLACED_NATIVE_RUBBER_RECIPES = List.of(
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/raw_rubber_from_resin"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/raw_rubber_from_leaves"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/raw_rubber_from_log"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/raw_rubber_from_sapling"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/raw_rubber_from_slime"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "centrifuge/sticky_resin_separation"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "centrifuge/rubber_log_separation"));

    /**
     * GTM's generated recycling pass adds an extractor "dust to fluid" page for every material
     * that has both a dust and a fluid. Latex and resin are such materials, but the 1.9 chain
     * only goes fluid to dust (coagulation) and dust to the rubber products; letting the
     * reverse page exist would let a player skip latex/resin production entirely.
     *
     * <p>GTM 7.5.3's {@code RecyclingRecipeHandler} and {@code RecyclingRecipes} only test for
     * the dust property when they build this page, so neither the material's existing
     * {@code DISABLE_DECOMPOSITION} flag (added by {@code polymer()}) nor {@code NO_SMELTING}
     * suppresses it. The material-level alternative, {@code NO_UNIFICATION} or
     * {@code DISABLE_MATERIAL_RECIPES}, would also drop every generated material recipe for
     * latex/resin. The addon's exact-id removal hook is therefore the surgical mechanism; GTM
     * itself and the forward rubber recipes stay untouched.</p>
     */
    private static final List<ResourceLocation> SUPPRESSED_NATIVE_RUBBER_RECYCLING_RECIPES = List.of(
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/extract_latex_dust"),
            ResourceLocation.fromNamespaceAndPath("gtceu", "extractor/extract_resin_dust"));

    @Override
    public GTRegistrate getRegistrate() {
        return GTSteamModern.REGISTRATE;
    }

    @Override
    public String addonModId() {
        return GTSteamModern.MOD_ID;
    }

    @Override
    public void initializeAddon() {}

    @Override
    public void registerRecipeCapabilities() {
        ThermalRecipeRegistries.registerCapabilities();
    }

    @Override
    public void registerCovers() {
        SteamConveyor.register();
        SteamPump.register();
        SteamRobotArm.register();
    }

    @Override
    public void addRecipes(Consumer<FinishedRecipe> provider) {
        SteamCeramics.addRecipes(provider);
        KilnRecipes.addRecipes(provider);
        PrimitiveFuels.addRecipes(provider);
        LigniteChainRecipes.addRecipes(provider);
        WoodChainRecipes.addRecipes(provider);
        UlvRecipeTypes.addRecipes(provider);
        IndustrialCombustorFuels.addRecipes(provider);
        UlvAgeRecipes.addRecipes(provider);
        GalvanizedSteelChain.addRecipes(provider);
        // The additive native HU circuit recipes are available now. The assembler component
        // entries stay default-off because GTM's input lookup ignores quantities and collides
        // with its red-alloy vacuum tube routes, so the circuit replacement trial adds them
        // together with the exact-id removal of those routes.
        if (CircuitReplacementTrial.enabled()) {
            VacuumComponentRecipes.addRecipes(provider,
                    SteamItems.VACUUM_TUBE_COMPONENTS.asStack().getItem());
            CircuitReplacementTrial.addBootstrapCrafting(provider);
        }
        SteamRubberRecipes.addRecipes(provider);
        StorageUpgrades.addRecipes(provider);
        VulcanizingRecipes.addCraftingRecipes(provider);
        VulcanizingRecipes.addLatexRecipes(provider, SteamRubberMaterials.LATEX);
        ThermalCrafting.addRecipes(provider);
        PrimitiveCombustorCrafting.addRecipes(provider);
        IndustrialCombustorCrafting.addRecipes(provider);
        NativeHeatRecipes.addRecipes(provider);
        // The electronic processor adds eight native entries plus the coated-board heat-chemical
        // entry and two additive coated-board crafts. The native wood-plate coated-board routes
        // stay in place unless the circuit replacement trial removes them.
        ElectronicHeatRecipes.addRecipes(provider);
        // The bronze pressure line adds its vacuum chamber and assembler routes only when both
        // server-side trial flags are on; the default and circuit-only runs add nothing here.
        BronzePressureRecipes.addRecipes(provider);
        // The lava and evaporation chain shares the native HU model and adds a separate electrical
        // steam lava map; it extends the existing maps without touching them.
        EvaporationLavaRecipes.addRecipes(provider);
        // The coal chain adds twelve native HU entries, including two chemical entries that
        // extend the same map as the seven rubber entries above.
        CoalHeatRecipes.addRecipes(provider);
        // The wood chain adds ten more native HU entries to the same three maps, after the coal
        // entries and without touching them.
        WoodHeatRecipes.addRecipes(provider);
    }

    @Override
    public void removeRecipes(Consumer<ResourceLocation> consumer) {
        REPLACED_NATIVE_RUBBER_RECIPES.forEach(consumer);
        SUPPRESSED_NATIVE_RUBBER_RECYCLING_RECIPES.forEach(consumer);
        // The circuit trial owns the native routes its component recipes supersede; the default
        // run removes nothing from the circuit chain.
        if (CircuitReplacementTrial.enabled()) {
            CircuitReplacementTrial.REPLACED_NATIVE_RECIPES.forEach(consumer);
        }
        // The pressure trial supersedes the native hand-crafted vacuum tube with its vacuum
        // chamber route; this exact-id removal is a no-op outside pressure mode.
        BronzePressureRecipes.removeRecipes(consumer);
    }

    @Override
    public void registerOreVeins() {
        PrimitiveLignite.registerOreVeins();
    }
}
