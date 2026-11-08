package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.Consumer;

/**
 * Workbench recipes of the first thermal batch. Only the two source recipes are added: the lead
 * coal combustor and the heat furnace. There is deliberately no heat hatch recipe, because the 1.9
 * source has no crafting entry for either hatch.
 *
 * <p>{@link VanillaRecipeHelper} wraps the given id as {@code stellar_quantum_steam:shaped/<path>},
 * so the advancement files unlock exactly that id.</p>
 */
final class ThermalCrafting {

    private ThermalCrafting() {}

    static void addRecipes(Consumer<FinishedRecipe> provider) {
        // Source: PCP / PwP / PHP with lead plates, copper plates, a wrench and the bronze
        // solid-fuel boiler as the firebox donor.
        VanillaRecipeHelper.addShapedRecipe(provider, id("coal_combustor_lead"),
                ThermalMachines.LEAD_COAL_COMBUSTOR.asStack(),
                "PCP", "PwP", "PHP",
                'P', material(TagPrefix.plate, GTMaterials.Lead),
                'C', material(TagPrefix.plate, GTMaterials.Copper),
                'w', wrench(),
                'H', GTMachines.STEAM_SOLID_BOILER.left().asStack());

        // Source: CGC / FMF / CGC with steel solid casing, steel firebox, an invar gear and our
        // ULV electric furnace as the controller donor.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_furnace"),
                ThermalMachines.HEAT_FURNACE.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'G', material(TagPrefix.gear, GTMaterials.Invar),
                'F', new ItemStack(GTBlocks.FIREBOX_STEEL.get()),
                'M', ulvElectricFurnace());
    }

    private static ItemStack ulvElectricFurnace() {
        MachineDefinition definition = UlvMachines.DEFINITIONS.stream()
                .filter(candidate -> candidate.getId().getPath().equals("ulv_electric_furnace"))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing ULV electric furnace definition"));
        return definition.asStack();
    }

    private static Ingredient wrench() {
        return Ingredient.of(TagKey.create(Registries.ITEM, GTCEu.id("tools/crafting_wrenches")));
    }

    /** Creates an ingredient from a material form tag, or the material item when no tag exists. */
    private static Ingredient material(TagPrefix prefix, Material material) {
        TagKey<Item> tag = ChemicalHelper.getTag(prefix, material);
        return tag != null ? Ingredient.of(tag) : Ingredient.of(ChemicalHelper.get(prefix, material));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
