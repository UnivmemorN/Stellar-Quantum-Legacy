package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.event.MaterialEvent;
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.data.recipe.CustomTags;

import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ingot;

/**
 * Opt-in phenolic trial. The JVM property {@code stellar_quantum_steam.phenolicTrial} gates three heat
 * routes, two assembler routes and exact-id removal of GTM's native wood/glue board
 * ({@code gtceu:assembler/phenolic_board}); the item and fluid material stay registered on both sides
 * so multiplayer registries remain symmetric. Original CPULine: 1000 mB methanol -> 100 mB
 * formaldehyde + 200 mB hydrogen with 16 non-consumed silver dust, 100t/30 EU/t. The 573 K/20 HU/t
 * form, coal-tar resin, substrate, native heat cure and MV shortcut are port designs.
 */
@Mod.EventBusSubscriber(modid = GTSteamModern.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PhenolicTrial {

    /** Server-side JVM switch of the phenolic trial. */
    public static final String PROPERTY = "stellar_quantum_steam.phenolicTrial";

    /**
     * The exact GTM assembler entry superseded by the new routes. Its datagen id is the recipe type
     * path plus the source builder name ({@code CircuitRecipes.java:794}).
     */
    private static final ResourceLocation GTCEU_PHENOLIC_BOARD_ASSEMBLER =
            ResourceLocation.fromNamespaceAndPath("gtceu", "assembler/phenolic_board");

    /**
     * The addon's phenolic resin, fluid only. Registered unconditionally for client/server registry
     * symmetry; only the recipes that produce it are gated by {@link #enabled()}. No dust form and
     * {@link MaterialFlags#DISABLE_DECOMPOSITION} keep GTM's generated decomposition and
     * recycling pages away from it.
     */
    public static Material PHENOLIC_RESIN;

    private PhenolicTrial() {}

    /** {@code true} only when the phenolic trial property is set to {@code true} on this JVM. */
    public static boolean enabled() {
        return Boolean.getBoolean(PROPERTY);
    }

    @SubscribeEvent
    public static void registerMaterials(MaterialEvent event) {
        PHENOLIC_RESIN = new Material.Builder(id("phenolic_resin"))
                .fluid().color(0x7B3F00)
                .flags(MaterialFlags.DISABLE_DECOMPOSITION)
                .buildAndRegister();
    }

    /**
     * Registers every phenolic-trial recipe. Nothing is added unless {@link #enabled()} is true.
     * Each entry is written to exactly one recipe map.
     *
     * @param provider the recipe data provider
     */
    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        if (!enabled()) return;
        addHeatRecipes(provider);
        addAssemblerRecipes(provider);
    }

    /** The three native HU entries of the heat chemical reactor. */
    private static void addHeatRecipes(Consumer<FinishedRecipe> provider) {
        // CPULine.java:781: 16 full silver dust is the non-consumed catalyst; the recipe requires
        // the full 16 but never consumes them.
        NativeHeatRecipes.heat(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.recipeBuilder(
                        id("phenolic/formaldehyde")), 100, 20L, 573)
                .notConsumable(dust, GTMaterials.Silver, 16)
                .inputFluids(GTMaterials.Methanol.getFluid(1000))
                .outputFluids(GTMaterials.Formaldehyde.getFluid(100))
                .outputFluids(GTMaterials.Hydrogen.getFluid(200))
                .save(provider);

        // Native thermal port design: 1000 mB raw coal tar plus 100 mB formaldehyde -> 250 mB
        // addon phenolic resin. 623 K, 25 HU/t, 300 ticks.
        NativeHeatRecipes.heat(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.recipeBuilder(
                        id("phenolic/resin")), 300, 25L, 623)
                .inputFluids(CoalChemistryMaterials.RAW_COAL_TAR.getFluid(1000))
                .inputFluids(GTMaterials.Formaldehyde.getFluid(100))
                .outputFluids(PHENOLIC_RESIN.getFluid(250))
                .save(provider);

        // Native thermal board press: one impregnated substrate plus 250 mB phenolic resin -> one
        // phenolic circuit board. 648 K, 30 HU/t, 200 ticks. This port-designed cure differs from
        // the superseded GTM route, which uses wood dust, glue and programmed circuit 1.
        NativeHeatRecipes.heat(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.recipeBuilder(
                        id("phenolic/board")), 200, 30L, 648)
                .inputItems(SteamItems.IMPREGNATED_SUBSTRATE.asStack())
                .inputFluids(PHENOLIC_RESIN.getFluid(250))
                .outputItems(GTItems.PHENOLIC_BOARD.asStack())
                .save(provider);
    }

    /** The impregnating assembly and the post-first-MV board shortcut. */
    private static void addAssemblerRecipes(Consumer<FinishedRecipe> provider) {
        // The item solids replace the source's 576 mB molten batches: one coated board, eight
        // copper foils, four red-alloy ingots and four tin ingots -> two impregnated substrates.
        // 100 ticks at 30 EU/t.
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("phenolic/impregnated_substrate"))
                .inputItems(GTItems.COATED_BOARD.asStack())
                .inputItems(foil, GTMaterials.Copper, 8)
                .inputItems(ingot, GTMaterials.RedAlloy, 4)
                .inputItems(ingot, GTMaterials.Tin, 4)
                .outputItems(SteamItems.IMPREGNATED_SUBSTRATE.asStack(2))
                .duration(100).EUt(30)
                .save(provider);

        // Post-first-MV shortcut: one wood dust and 50 mB glue with a non-consumed MV circuit
        // (any item in the MV circuit tag) -> one phenolic board. 60 ticks at 30 EU/t; no
        // programmed circuit. GTM 7.5.3 has no notConsumable(TagKey) overload, so the tag is
        // wrapped in the Ingredient overload of notConsumable.
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("phenolic/board_from_wood"))
                .inputItems(dust, GTMaterials.Wood)
                .inputFluids(GTMaterials.Glue.getFluid(50))
                .notConsumable(Ingredient.of(CustomTags.MV_CIRCUITS))
                .outputItems(GTItems.PHENOLIC_BOARD.asStack())
                .duration(60).EUt(30)
                .save(provider);
    }

    /**
     * Removes the exact native routes the trial supersedes. Nothing is removed unless
     * {@link #enabled()} is true.
     *
     * @param consumer the exact recipe id consumer
     */
    public static void removeRecipes(Consumer<ResourceLocation> consumer) {
        if (!enabled()) return;
        consumer.accept(GTCEU_PHENOLIC_BOARD_ASSEMBLER);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
