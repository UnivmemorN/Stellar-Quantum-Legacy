package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.GTValues.M;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.bolt;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dustTiny;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.frameGt;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.gear;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.gearSmall;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ingot;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rod;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rodLong;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rotor;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.round;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.screw;

/**
 * GTSteam 1.9 galvanized steel and sealed wood chains.
 * <p>
 * Every domestic part prefix of galvanized steel is produced by either a steam/electric alloy
 * smelter or a chemical bath, exactly like the 1.9 chain. Sealed wood re-uses the 1.9 chemical bath
 * parameters (seed oil 120 mB for a plate, 240 mB for a frame, 100 ticks at 8 EU/t). The ULV circuit
 * hot recipes and the removal of stock recipes are intentionally left to the second phase.
 */
final class GalvanizedSteelChain {
    private static final TagPrefix[] GALVANIZED_PREFIXES = {
            ingot, plate, rod, rodLong, bolt, screw, ring, gear, gearSmall, rotor, round
    };

    private GalvanizedSteelChain() {}

    static void addRecipes(Consumer<FinishedRecipe> provider) {
        addGalvanizedSteel(provider);
        addSealedWood(provider);
    }

    private static void addGalvanizedSteel(Consumer<FinishedRecipe> provider) {
        for (TagPrefix prefix : GALVANIZED_PREFIXES) {
            // The 1.9 chain doses zinc by part size: one tiny dust per 1/9 ingot plus one.
            int tinyQuantity = (int) (prefix.getMaterialAmount(GTMaterials.Steel) / M) + 1;

            GTRecipeTypes.ALLOY_SMELTER_RECIPES.recipeBuilder(id(
                            "galvanized_steel_" + prefix.name.toLowerCase(Locale.ROOT) + "_alloy_smelting"))
                    .inputItems(prefix, GTMaterials.Steel)
                    .inputItems(dustTiny, GTMaterials.Zinc, tinyQuantity)
                    .outputItems(prefix, SteamBasicMaterials.GALVANIZED_STEEL)
                    .duration(tinyQuantity * 320)
                    .EUt(8)
                    .save(provider);

            GTRecipeTypes.CHEMICAL_BATH_RECIPES.recipeBuilder(id(
                            "galvanized_steel_" + prefix.name.toLowerCase(Locale.ROOT) + "_chemical_bath"))
                    .inputItems(prefix, GTMaterials.Steel)
                    .inputFluids(GTMaterials.Zinc.getFluid(16))
                    .outputItems(prefix, SteamBasicMaterials.GALVANIZED_STEEL)
                    .duration(tinyQuantity * 80)
                    .EUt(32)
                    .save(provider);
        }
    }

    private static void addSealedWood(Consumer<FinishedRecipe> provider) {
        GTRecipeTypes.CHEMICAL_BATH_RECIPES.recipeBuilder(id("sealed_wood_plate"))
                .inputItems(plate, GTMaterials.Wood)
                .inputFluids(GTMaterials.SeedOil.getFluid(120))
                .outputItems(plate, SteamBasicMaterials.SEALED_WOOD)
                .duration(100)
                .EUt(8)
                .save(provider);
        GTRecipeTypes.CHEMICAL_BATH_RECIPES.recipeBuilder(id("sealed_wood_frame"))
                .inputItems(frameGt, GTMaterials.Wood)
                .inputFluids(GTMaterials.SeedOil.getFluid(240))
                .outputItems(frameGt, SteamBasicMaterials.SEALED_WOOD)
                .duration(100)
                .EUt(8)
                .save(provider);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
