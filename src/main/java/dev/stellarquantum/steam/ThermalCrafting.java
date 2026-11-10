package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.machines.GTMultiMachines;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.GTCraftingComponents;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.Consumer;

/**
 * Workbench recipes for the thermal series. The combustion sources use GTSteam 1.9
 * {@code ULVAge}; the electric heater pattern comes from GTQT-Core 1.8.7.
 *
 * <p>All 36 heat sources use the same 3x3 pattern:</p>
 * <pre>
 * P C P
 * P w P
 * P H P
 * </pre>
 * <p>where {@code P} is the source material plate (ordinary sources) or double plate (dense
 * sources), {@code C} is the copper plate / double plate, {@code w} is the wrench tool and
 * {@code H} is the matching native bronze (ordinary) or steel (dense) small boiler: solid fuel for
 * coal, liquid fuel for lava and solar for the solar source. Recipe ids equal the machine ids
 * ({@code coal_combustor_lead}, {@code dense_lava_combustor_titanium}, ...), which is what the
 * generated advancement files unlock.</p>
 *
 * <p>The heat furnace recipe is unchanged. The heat alloy furnace is {@code CGC / FMF / CGC} with
 * steel solid casing, steel firebox, our ULV alloy smelter controller and the LV circuit tag. The
 * heat chemical reactor is the source {@code CRC / PMP / CHC} recipe: four ULV circuits, a steel
 * rotor, two large steel fluid pipes, the ULV electric pump and steel solid casing.</p>
 *
 * <p>The heat brewing vat and heat fermenter are the source {@code CGC / FMF / CGC} recipes:
 * four steel solid casings, the LV circuit tag on both top corners, two tin parts on the middle
 * row (rotors for the vat, screws for the fermenter) and the matching ULV brewery/fermenter
 * controller.</p>
 *
 * <p>The eighteen heat hatch tiers are not registered here: the survival-access batch supplies
 * their separate workbench recipes, while this class keeps the 1.9 source-verified machine crafts.</p>
 */
final class ThermalCrafting {

    private static final Material[] MATERIALS = { GTMaterials.Lead, GTMaterials.Bronze, GTMaterials.Steel,
            GTMaterials.Invar, GTMaterials.Chromium, GTMaterials.Titanium };
    private static final String[] MATERIAL_SUFFIXES = { "lead", "bronze", "steel", "invar", "chrome", "titanium" };

    private ThermalCrafting() {}

    static void addRecipes(Consumer<FinishedRecipe> provider) {
        // GTQT-Core 1.8.7 supplies LV through IV. This port extends the pattern to ULV, LuV, ZPM and UV.
        for (int tier = GTValues.ULV; tier <= GTValues.UV; tier++) {
            MachineDefinition heater = ThermalMachines.ELECTRIC_HEATER[tier];
            VanillaRecipeHelper.addShapedRecipe(provider, true, heater.getId(), heater.asStack(),
                    "TPT", "PHP", "TPT",
                    'T', GTCraftingComponents.CABLE_HEX.get(tier),
                    'P', GTCraftingComponents.VOLTAGE_COIL.get(tier),
                    'H', GTMachines.HULL[tier].asStack());
        }

        for (int i = 0; i < MATERIALS.length; i++) {
            Material material = MATERIALS[i];
            String suffix = MATERIAL_SUFFIXES[i];

            addSourceRecipes(provider, "coal_combustor_" + suffix,
                    ThermalMachines.COAL_COMBUSTOR[i], ThermalMachines.DENSE_COAL_COMBUSTOR[i],
                    material, GTMachines.STEAM_SOLID_BOILER);
            addSourceRecipes(provider, "lava_combustor_" + suffix,
                    ThermalMachines.LAVA_COMBUSTOR[i], ThermalMachines.DENSE_LAVA_COMBUSTOR[i],
                    material, GTMachines.STEAM_LIQUID_BOILER);
            addSourceRecipes(provider, "solar_combustor_" + suffix,
                    ThermalMachines.SOLAR_COMBUSTOR[i], ThermalMachines.DENSE_SOLAR_COMBUSTOR[i],
                    material, GTMachines.STEAM_SOLAR_BOILER);
        }

        // Source: CGC / FMF / CGC with steel solid casing, steel firebox, an invar gear and our
        // ULV electric furnace as the controller donor.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_furnace"),
                ThermalMachines.HEAT_FURNACE.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'G', material(TagPrefix.gear, GTMaterials.Invar),
                'F', new ItemStack(GTBlocks.FIREBOX_STEEL.get()),
                'M', ulvMachine("ulv_electric_furnace"));

        // Source: CGC / FMF / CGC with steel solid casing, steel firebox, our ULV alloy smelter
        // controller and the LV circuit tag.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_alloy_furnace"),
                ThermalMachines.HEAT_ALLOY_FURNACE.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'F', new ItemStack(GTBlocks.FIREBOX_STEEL.get()),
                'M', ulvMachine("ulv_alloy_smelter"),
                'G', CustomTags.LV_CIRCUITS);

        // Source MachineRecipes verbatim: CRC / PMP / CHC with four ULV circuits, one steel
        // rotor, two large steel fluid pipes, the ULV electric pump and steel solid casing.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_chemical_reactor"),
                ThermalMachines.HEAT_CHEMICAL_REACTOR.asStack(),
                "CRC", "PMP", "CHC",
                'C', CustomTags.ULV_CIRCUITS,
                'R', material(TagPrefix.rotor, GTMaterials.Steel),
                'P', material(TagPrefix.pipeLargeFluid, GTMaterials.Steel),
                'M', SteamItems.ULV_ELECTRIC_PUMP.asStack(),
                'H', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()));

        // Source heat distillation tower: CBC / FMF / CBC with the LV circuit tag in each corner,
        // a large steel fluid pipe at the top and bottom middle, the ULV electric pump and steel
        // solid casing.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_distillation_tower"),
                ThermalMachines.HEAT_DISTILLATION_TOWER.asStack(),
                "CBC", "FMF", "CBC",
                'C', CustomTags.LV_CIRCUITS,
                'B', material(TagPrefix.pipeLargeFluid, GTMaterials.Steel),
                'F', SteamItems.ULV_ELECTRIC_PUMP.asStack(),
                'M', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()));

        // Source heat cracking unit: CEC / PHP / CEC with a copper spring on each corner (the
        // source uses the spring, not a coil), the LV circuit tag, the ULV electric pump and
        // steel solid casing.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_cracking_unit"),
                ThermalMachines.HEAT_CRACKING_UNIT.asStack(),
                "CEC", "PHP", "CEC",
                'C', material(TagPrefix.spring, GTMaterials.Copper),
                'E', SteamItems.ULV_ELECTRIC_PUMP.asStack(),
                'P', CustomTags.LV_CIRCUITS,
                'H', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()));

        // Source heat brewing vat: CGC / FMF / CGC with steel solid casing, the LV circuit tag on
        // both top corners, two tin rotors and our ULV brewery controller.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_brewing_vat"),
                ThermalMachines.HEAT_BREWING_VAT.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'G', CustomTags.LV_CIRCUITS,
                'M', ulvMachine("ulv_brewery"),
                'F', material(TagPrefix.rotor, GTMaterials.Tin));

        // Source heat fermenter: CGC / FMF / CGC with steel solid casing, the LV circuit tag on
        // both top corners, two tin screws and our ULV fermenter controller.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_fermenter"),
                ThermalMachines.HEAT_FERMENTER.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'G', CustomTags.LV_CIRCUITS,
                'M', ulvMachine("ulv_fermenter"),
                'F', material(TagPrefix.screw, GTMaterials.Tin));

        // Source heat coke oven: CGC / FMF / CGC with steel solid casing, the LV circuit tag in
        // the top and bottom middle, steel firebox on the middle sides and the native coke oven
        // controller.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_coke_oven"),
                ThermalMachines.HEAT_COKE_OVEN.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'G', CustomTags.LV_CIRCUITS,
                'F', new ItemStack(GTBlocks.FIREBOX_STEEL.get()),
                'M', GTMultiMachines.COKE_OVEN.asStack());

        // Source heat thermal centrifuge: CGC / FMF / CGC with steel solid casing, the LV circuit
        // tag in the top and bottom middle, steel screws and our ULV thermal centrifuge
        // controller.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_thermal_centrifuge"),
                ThermalMachines.HEAT_THERMAL_CENTRIFUGE.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'G', CustomTags.LV_CIRCUITS,
                'F', material(TagPrefix.screw, GTMaterials.Steel),
                'M', ulvMachine("ulv_thermal_centrifuge"));

        // Source heat lava furnace: CGC / FMF / CGC with steel solid casing, the LV circuit tag in
        // the top and bottom middle, copper springs and our steam lava furnace as the donor.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_lava_furnace"),
                ThermalMachines.HEAT_LAVA_FURNACE.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'G', CustomTags.LV_CIRCUITS,
                'F', material(TagPrefix.spring, GTMaterials.Copper),
                'M', SteamMachines.STEAM_LAVA_FURNACE.asStack());

        // Source steam lava furnace: GPG / CFC / GPG with four ULV electric pistons, two ULV
        // electric motors, the native steel steam furnace and two bronze plated brick casings.
        VanillaRecipeHelper.addShapedRecipe(provider, id("steam_lava_furnace"),
                SteamMachines.STEAM_LAVA_FURNACE.asStack(),
                "GPG", "CFC", "GPG",
                'G', SteamItems.ULV_ELECTRIC_PISTON.asStack(),
                'P', SteamItems.ULV_ELECTRIC_MOTOR.asStack(),
                'F', GTMachines.STEAM_FURNACE.right().asStack(),
                'C', new ItemStack(GTBlocks.CASING_BRONZE_BRICKS.get()));

        // Source heat evaporation pond: CGC / FMF / CGC with steel solid casing, the LV circuit
        // tag in the top and bottom middle, two steel frames and a quadruple copper wire as the
        // controller donor.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_evaporation_pond"),
                ThermalMachines.HEAT_EVAPORATION_POND.asStack(),
                "CGC", "FMF", "CGC",
                'C', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()),
                'G', CustomTags.LV_CIRCUITS,
                'F', material(TagPrefix.frameGt, GTMaterials.Steel),
                'M', material(TagPrefix.wireGtQuadruple, GTMaterials.Copper));

        // Source MachineRecipes verbatim: CEC / PHP / CEC with four ULV robot arms, two ULV
        // conveyors, two ULV circuits and steel solid casing.
        VanillaRecipeHelper.addShapedRecipe(provider, id("heat_electronic_processor"),
                ThermalMachines.HEAT_ELECTRONIC_PROCESSOR.asStack(),
                "CEC", "PHP", "CEC",
                'C', SteamItems.ULV_ROBOT_ARM.asStack(),
                'E', SteamItems.ULV_CONVEYOR_MODULE.asStack(),
                'P', CustomTags.ULV_CIRCUITS,
                'H', new ItemStack(GTBlocks.CASING_STEEL_SOLID.get()));
    }

    private static void addSourceRecipes(Consumer<FinishedRecipe> provider, String baseId,
                                        MachineDefinition source, MachineDefinition dense,
                                        Material material, Pair<MachineDefinition, MachineDefinition> boiler) {
        VanillaRecipeHelper.addShapedRecipe(provider, id(baseId),
                source.asStack(),
                "PCP", "PwP", "PHP",
                'P', material(TagPrefix.plate, material),
                'C', material(TagPrefix.plate, GTMaterials.Copper),
                'w', wrench(),
                'H', boiler.left().asStack());

        VanillaRecipeHelper.addShapedRecipe(provider, id("dense_" + baseId),
                dense.asStack(),
                "PCP", "PwP", "PHP",
                'P', material(TagPrefix.plateDouble, material),
                'C', material(TagPrefix.plateDouble, GTMaterials.Copper),
                'w', wrench(),
                'H', boiler.right().asStack());
    }

    private static ItemStack ulvMachine(String path) {
        MachineDefinition definition = UlvMachines.DEFINITIONS.stream()
                .filter(candidate -> candidate.getId().getPath().equals(path))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing ULV machine definition: " + path));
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
