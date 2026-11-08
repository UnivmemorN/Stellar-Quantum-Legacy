package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;

import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The non-thermal part of GTSteam 1.9 {@code ULVAge}: the ULV component and machine
 * shaped recipes.
 *
 * <p>The recipes are the original 1.12 patterns with their GTCE ingredients mapped to
 * GTM 7.5.3 item forms and the {@code gtceu:circuits/ulv} tag.  {@link VanillaRecipeHelper}
 * stores them under {@code stellar_quantum_steam:shaped/<id>}, which is also what the
 * advancements unlock. Heat-source combustors are registered separately by {@link ThermalCrafting}.</p>
 */
public final class UlvAgeRecipes {
    private UlvAgeRecipes() {}

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        ulvParts(provider);
        ulvMachines(provider);
        ulvGenerators(provider);
    }

    private static void ulvParts(Consumer<FinishedRecipe> provider) {
        VanillaRecipeHelper.addShapedRecipe(provider, id("ulv_emitter"), SteamItems.ULV_EMITTER.asStack(),
                "CRX", "RGR", "XRC",
                'C', material(TagPrefix.pipeTinyFluid, GTMaterials.Bronze),
                'R', material(TagPrefix.rod, GTMaterials.TinAlloy),
                'X', CustomTags.ULV_CIRCUITS,
                'G', material(TagPrefix.gem, GTMaterials.Sapphire));

        VanillaRecipeHelper.addShapedRecipe(provider, id("ulv_sensor"), SteamItems.ULV_SENSOR.asStack(),
                "P G", "PR ", "XPP",
                'P', material(TagPrefix.plate, GTMaterials.WroughtIron),
                'G', material(TagPrefix.gem, GTMaterials.Sapphire),
                'R', material(TagPrefix.rod, GTMaterials.TinAlloy),
                'X', CustomTags.ULV_CIRCUITS);

        VanillaRecipeHelper.addShapedRecipe(provider, id("ulv_field_generator"),
                SteamItems.ULV_FIELD_GENERATOR.asStack(),
                "WPW", "XGX", "WPW",
                'W', material(TagPrefix.pipeLargeFluid, GTMaterials.Lead),
                'P', material(TagPrefix.plate, GTMaterials.WroughtIron),
                'X', CustomTags.ULV_CIRCUITS,
                'G', material(TagPrefix.gem, GTMaterials.Ruby));
    }

    private static void ulvMachines(Consumer<FinishedRecipe> provider) {
        ItemStack hull = GTMachines.HULL[0].asStack();
        ItemStack glass = new ItemStack(Blocks.GLASS);

        machine(provider, "ulv_alloy_smelter", "ECE", "CMC", "WCW",
                'E', CustomTags.ULV_CIRCUITS,
                'C', material(TagPrefix.wireGtQuadruple, GTMaterials.Copper),
                'M', hull, 'W', cable());
        machine(provider, "ulv_bender", "PWP", "CMC", "EBE",
                'P', SteamItems.ULV_ELECTRIC_PISTON.asStack(), 'W', cable(),
                'C', CustomTags.ULV_CIRCUITS, 'M', hull, 'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(),
                'B', material(TagPrefix.plate, GTMaterials.WroughtIron));
        machine(provider, "ulv_compressor", " C ", "PMP", "WCW",
                'C', CustomTags.ULV_CIRCUITS, 'P', SteamItems.ULV_ELECTRIC_PISTON.asStack(),
                'M', hull, 'W', cable());
        machine(provider, "ulv_cutter", "WCG", "VMB", "CWE",
                'W', cable(), 'C', CustomTags.ULV_CIRCUITS, 'G', glass,
                'V', SteamItems.ULV_CONVEYOR_MODULE.asStack(), 'M', hull,
                'B', material(TagPrefix.toolHeadBuzzSaw, GTMaterials.Bronze),
                'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack());
        machine(provider, "ulv_electric_furnace", "ECE", "CMC", "WCW",
                'E', CustomTags.ULV_CIRCUITS, 'C', material(TagPrefix.wireGtDouble, GTMaterials.Copper),
                'M', hull, 'W', cable());
        machine(provider, "ulv_extractor", "GCG", "EMP", "WCW",
                'G', glass, 'C', CustomTags.ULV_CIRCUITS,
                'E', SteamItems.ULV_ELECTRIC_PISTON.asStack(), 'M', hull,
                'P', SteamItems.ULV_ELECTRIC_PUMP.asStack(), 'W', cable());
        machine(provider, "ulv_lathe", "WCW", "EMD", "CWP",
                'W', cable(), 'C', CustomTags.ULV_CIRCUITS,
                'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(), 'M', hull,
                'D', material(TagPrefix.gem, GTMaterials.Diamond),
                'P', SteamItems.ULV_ELECTRIC_PISTON.asStack());
        machine(provider, "ulv_macerator", "PEG", "WWM", "CCW",
                'P', SteamItems.ULV_ELECTRIC_PISTON.asStack(), 'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(),
                'G', material(TagPrefix.gem, GTMaterials.Diamond), 'W', cable(),
                'M', hull, 'C', CustomTags.ULV_CIRCUITS);
        machine(provider, "ulv_wiremill", "EWE", "CMC", "EWE",
                'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(), 'W', cable(), 'C', CustomTags.ULV_CIRCUITS,
                'M', hull);
        machine(provider, "ulv_centrifuge", "CEC", "WMW", "CEC",
                'C', CustomTags.ULV_CIRCUITS, 'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(),
                'W', cable(), 'M', hull);
        machine(provider, "ulv_ore_washer", "RGR", "CEC", "WMW",
                'R', material(TagPrefix.rotor, GTMaterials.Tin), 'G', glass,
                'C', CustomTags.ULV_CIRCUITS, 'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(),
                'W', cable(), 'M', hull);
        machine(provider, "ulv_packer", "BCB", "RMV", "WCW",
                'B', new ItemStack(Blocks.CHEST), 'C', CustomTags.ULV_CIRCUITS,
                'R', SteamItems.ULV_ROBOT_ARM.asStack(), 'M', hull,
                'V', SteamItems.ULV_CONVEYOR_MODULE.asStack(), 'W', cable());
        machine(provider, "ulv_brewery", "GPG", "WMW", "CBC",
                'G', glass, 'P', SteamItems.ULV_ELECTRIC_PUMP.asStack(), 'W', cable(),
                'M', hull, 'C', CustomTags.ULV_CIRCUITS, 'B', new ItemStack(Items.BLAZE_ROD));
        machine(provider, "ulv_fermenter", "WPW", "GMG", "WCW",
                'W', cable(), 'P', SteamItems.ULV_ELECTRIC_PUMP.asStack(), 'G', glass,
                'M', hull, 'C', CustomTags.ULV_CIRCUITS);
        machine(provider, "ulv_chemical_bath", "VGW", "PGV", "CMC",
                'V', SteamItems.ULV_CONVEYOR_MODULE.asStack(), 'G', glass, 'W', cable(),
                'P', SteamItems.ULV_ELECTRIC_PUMP.asStack(), 'C', CustomTags.ULV_CIRCUITS, 'M', hull);
        machine(provider, "ulv_mixer", "GRG", "GEG", "CMC",
                'G', glass, 'R', material(TagPrefix.rotor, GTMaterials.Tin),
                'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(), 'C', CustomTags.ULV_CIRCUITS, 'M', hull);
        machine(provider, "ulv_forge_hammer", "WPW", "CMC", "WAW",
                'W', cable(), 'P', SteamItems.ULV_ELECTRIC_PISTON.asStack(), 'C', CustomTags.ULV_CIRCUITS,
                'M', hull, 'A', new ItemStack(Items.ANVIL));
        machine(provider, "ulv_sifter", "WFW", "PMP", "CFC",
                'W', cable(), 'F', GTItems.ITEM_FILTER.asStack(),
                'P', SteamItems.ULV_ELECTRIC_PISTON.asStack(), 'M', hull, 'C', CustomTags.ULV_CIRCUITS);
        machine(provider, "ulv_thermal_centrifuge", "CEC", "OMO", "WEW",
                'C', CustomTags.ULV_CIRCUITS, 'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(),
                'O', material(TagPrefix.wireGtQuadruple, GTMaterials.Copper),
                'W', cable(), 'M', hull);
    }

    private static void ulvGenerators(Consumer<FinishedRecipe> provider) {
        ItemStack hull = GTMachines.HULL[0].asStack();
        machine(provider, "ulv_steam_turbine", "PCP", "RMR", "EWE",
                'P', material(TagPrefix.pipeNormalFluid, GTMaterials.Copper),
                'C', CustomTags.ULV_CIRCUITS, 'R', material(TagPrefix.rotor, GTMaterials.Tin),
                'M', hull, 'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(), 'W', cable());
        machine(provider, "ulv_gas_turbine", "CRC", "RMR", "EWE",
                'C', CustomTags.ULV_CIRCUITS, 'R', material(TagPrefix.rotor, GTMaterials.Tin),
                'M', hull, 'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(), 'W', cable());
        machine(provider, "ulv_combustion_generator", "PCP", "EME", "GWG",
                'P', SteamItems.ULV_ELECTRIC_PISTON.asStack(), 'C', CustomTags.ULV_CIRCUITS,
                'E', SteamItems.ULV_ELECTRIC_MOTOR.asStack(), 'M', hull,
                'G', material(TagPrefix.gear, GTMaterials.WroughtIron), 'W', cable());
        machine(provider, "ulv_semi_fluid_generator", "PCP", "EME", "GWG",
                'P', SteamItems.ULV_ELECTRIC_PISTON.asStack(), 'C', CustomTags.ULV_CIRCUITS,
                'E', SteamItems.ULV_ELECTRIC_PUMP.asStack(), 'M', hull,
                'G', material(TagPrefix.gear, GTMaterials.WroughtIron), 'W', cable());
    }

    private static Ingredient cable() {
        return material(TagPrefix.cableGtSingle, GTMaterials.RedAlloy);
    }

    /** Creates an ingredient from a material form tag, or the material item when no tag exists. */
    private static Ingredient material(TagPrefix prefix, Material material) {
        TagKey<Item> tag = ChemicalHelper.getTag(prefix, material);
        return tag != null ? Ingredient.of(tag) : Ingredient.of(ChemicalHelper.get(prefix, material));
    }

    private static void machine(Consumer<FinishedRecipe> provider, String path, Object... recipe) {
        MachineDefinition definition = Stream.concat(UlvMachines.DEFINITIONS.stream(),
                        UlvGenerators.DEFINITIONS.stream())
                .filter(candidate -> candidate.getId().getPath().equals(path))
                .findFirst().orElseThrow(() -> new IllegalStateException("Missing ULV machine " + path));
        VanillaRecipeHelper.addShapedRecipe(provider, id(path), definition.asStack(), recipe);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }

    /** Recipe ids are wrapped by GT's shaped builder, so lookups use this prefix. */
    public static ResourceLocation shapedId(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "shaped/" + path);
    }
}
