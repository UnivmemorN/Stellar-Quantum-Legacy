package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.function.Consumer;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.bolt;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.cableGtSingle;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.dust;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.ring;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireFine;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireGtSingle;

/**
 * The native-HU recipe maps of the heat electronic processor, ported from GTSteam 1.9
 * {@code GTSRecipeMaps.ELECTRONIC_PROCESSOR_RECIPES} and the {@code ULVCircuitChain} entries.
 *
 * <p>{@link #ELECTRONIC_PROCESSOR_RECIPES} is the source map: at most six item inputs, one item
 * output, no fluid input and no fluid output. Every entry declares its own HU/t and required
 * temperature through {@link NativeHeatRecipes#heat} and carries no EU at all, not even the legacy
 * one-EU placeholder, so {@link NativeHeatProcessing} is the only recipe policy that applies.</p>
 *
 * <p>The map is registered from {@code GTSteamModern#registerRecipeTypes} inside GTM's recipe type
 * registration event, and the recipes are added from {@code GTSteamAddon#addRecipes}. Nothing here
 * changes an existing recipe type, an existing recipe, or a global modifier.</p>
 *
 * <p>Nine native entries are added (eight in {@link #ELECTRONIC_PROCESSOR_RECIPES} and the coated
 * board in {@link NativeHeatRecipes#HEAT_CHEMICAL_RECIPES}), plus two additive coated-board
 * crafting recipes that use sealed wood plates instead of GTM's wood plates. The two assembler
 * component recipes of {@link VacuumComponentRecipes} remain disabled: their inputs collide with
 * GTM's native vacuum tube recipes.</p>
 */
public final class ElectronicHeatRecipes {

    /**
     * The addon-owned electronic processor map. The source builder declares
     * {@code itemInput(1, 3)} and {@code itemOutput(1, 3)}; the native map keeps six input slots
     * so every one of the eight entries fits at once. Sound: the source processor has no dedicated
     * 1.9 sound, so the existing assembler sound of the circuit chain is used.
     */
    public static final GTRecipeType ELECTRONIC_PROCESSOR_RECIPES = register(
            new GTRecipeType(id("heat_electronic_processor"), GTRecipeTypes.MULTIBLOCK))
            .setMaxIOSize(6, 1, 0, 0)
            .setSound(GTSoundEntries.ASSEMBLER);

    private ElectronicHeatRecipes() {}

    /** Called from the GT recipe type event; static initialization registers the map once. */
    public static void init() {
        // Static initialization of ELECTRONIC_PROCESSOR_RECIPES registers the type while the
        // registry event is open.
    }

    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        addElectronicRecipes(provider);
        addBasicCircuitBoardRecipe(provider);
        addCoatedBoardCrafts(provider);
    }

    /**
     * The eight source electronic-processor entries. Exact source inputs, durations, HU/t and
     * temperatures; outputs use the modern GTM item ids of the 1.9 items. The builder paths carry no
     * {@code electronic/} segment: the full id is
     * {@code stellar_quantum_steam:heat_electronic_processor/<path>}.
     */
    private static void addElectronicRecipes(Consumer<FinishedRecipe> provider) {
        // 1. Glass tube + 2 steel bolts + red alloy foil + 2 copper wires -> 1 component.
        // 100 ticks, 15 HU/t, 473 K.
        NativeHeatRecipes.heat(ELECTRONIC_PROCESSOR_RECIPES.recipeBuilder(
                        id("vacuum_tube_components")), 100, 15L, 473)
                .inputItems(GTItems.GLASS_TUBE.asStack())
                .inputItems(bolt, GTMaterials.Steel, 2)
                .inputItems(foil, GTMaterials.RedAlloy)
                .inputItems(wireGtSingle, GTMaterials.Copper, 2)
                .outputItems(SteamItems.VACUUM_TUBE_COMPONENTS.asStack())
                .save(provider);

        // The bronze pressure trial skips only the two finished heat vacuum tube conversions (2, 3).
        if (!BronzePressureRecipes.enabled()) {
            // 2. Component + rubber ring + 2 copper fine wires -> 1 vacuum tube.
            // 200 ticks, 15 HU/t, 473 K.
            NativeHeatRecipes.heat(ELECTRONIC_PROCESSOR_RECIPES.recipeBuilder(
                            id("vacuum_tube_copper")), 200, 15L, 473)
                    .inputItems(SteamItems.VACUUM_TUBE_COMPONENTS.asStack())
                    .inputItems(ring, GTMaterials.Rubber)
                    .inputItems(wireFine, GTMaterials.Copper, 2)
                    .outputItems(GTItems.VACUUM_TUBE.asStack())
                    .save(provider);

            // 3. Same as 2 with annealed copper fine wire -> 2 vacuum tubes. 200 ticks, 15 HU/t,
            // 473 K.
            NativeHeatRecipes.heat(ELECTRONIC_PROCESSOR_RECIPES.recipeBuilder(
                            id("vacuum_tube_annealed_copper")), 200, 15L, 473)
                    .inputItems(SteamItems.VACUUM_TUBE_COMPONENTS.asStack())
                    .inputItems(ring, GTMaterials.Rubber)
                    .inputItems(wireFine, GTMaterials.AnnealedCopper, 2)
                    .outputItems(GTItems.VACUUM_TUBE.asStack(2))
                    .save(provider);
        }

        // 4. Basic circuit board + steel plate + 2 vacuum tubes + 2 resistors + 3 red alloy
        // single cables -> GT electronic circuit LV. 200 ticks, 30 HU/t, 573 K.
        NativeHeatRecipes.heat(ELECTRONIC_PROCESSOR_RECIPES.recipeBuilder(
                        id("electronic_circuit_lv")), 200, 30L, 573)
                .inputItems(GTItems.BASIC_CIRCUIT_BOARD.asStack())
                .inputItems(plate, GTMaterials.Steel)
                .inputItems(GTItems.VACUUM_TUBE.asStack(2))
                .inputItems(GTItems.RESISTOR.asStack(2))
                .inputItems(cableGtSingle, GTMaterials.RedAlloy, 3)
                .outputItems(GTItems.ELECTRONIC_CIRCUIT_LV.asStack())
                .save(provider);

        // 5. Good circuit board + steel plate + 3 LV electronic circuits + 2 diodes + 2 copper
        // single wires -> GT electronic circuit MV. 300 ticks, 120 HU/t, 773 K.
        NativeHeatRecipes.heat(ELECTRONIC_PROCESSOR_RECIPES.recipeBuilder(
                        id("electronic_circuit_mv")), 300, 120L, 773)
                .inputItems(GTItems.GOOD_CIRCUIT_BOARD.asStack())
                .inputItems(plate, GTMaterials.Steel)
                .inputItems(GTItems.ELECTRONIC_CIRCUIT_LV.asStack(3))
                .inputItems(GTItems.DIODE.asStack(2))
                .inputItems(wireGtSingle, GTMaterials.Copper, 2)
                .outputItems(GTItems.ELECTRONIC_CIRCUIT_MV.asStack())
                .save(provider);

        // 6-8. 2 paper + 2 sticky resin + one dust + 2 copper fine wires -> 2 resistors.
        // 240 ticks, 15 HU/t, 473 K for all three source variants.
        addResistorRecipe(provider, "resistor_coal", GTMaterials.Coal);
        addResistorRecipe(provider, "resistor_charcoal", GTMaterials.Charcoal);
        addResistorRecipe(provider, "resistor_carbon", GTMaterials.Carbon);
    }

    private static void addResistorRecipe(Consumer<FinishedRecipe> provider, String path,
                                          Material material) {
        NativeHeatRecipes.heat(ELECTRONIC_PROCESSOR_RECIPES.recipeBuilder(id(path)), 240, 15L, 473)
                .inputItems(new ItemStack(Items.PAPER, 2))
                .inputItems(GTItems.STICKY_RESIN.asStack(2))
                .inputItems(dust, material)
                .inputItems(wireFine, GTMaterials.Copper, 2)
                .outputItems(GTItems.RESISTOR.asStack(2))
                .save(provider);
    }

    /**
     * The source {@code ULVCircuitChain} basic circuit board entry, added to the existing native
     * heat chemical map: 4 copper foil + 1 coated board + 100 mB glue -> 1 basic circuit board.
     * 200 ticks, 20 HU/t, 498 K. The heat chemical map already allows two item inputs, so the
     * second item fits without changing that type's IO sizes.
     */
    private static void addBasicCircuitBoardRecipe(Consumer<FinishedRecipe> provider) {
        NativeHeatRecipes.heat(NativeHeatRecipes.HEAT_CHEMICAL_RECIPES.recipeBuilder(
                        id("circuit/basic_circuit_board")), 200, 20L, 498)
                .inputItems(foil, GTMaterials.Copper, 4)
                .inputItems(GTItems.COATED_BOARD.asStack())
                .inputFluids(GTMaterials.Glue.getFluid(100))
                .outputItems(GTItems.BASIC_CIRCUIT_BOARD.asStack())
                .save(provider);
    }

    /**
     * The two additive coated board crafts of the 1.9 chain, using the addon's sealed wood plates
     * instead of GTM's wood plates. The GTM defaults are deliberately not removed; these are
     * alternative ingredients, not replacements.
     */
    private static void addCoatedBoardCrafts(Consumer<FinishedRecipe> provider) {
        // 6 sticky resin + 3 sealed wood plates -> 3 coated boards.
        VanillaRecipeHelper.addShapedRecipe(provider, id("coated_board_from_sealed_wood"),
                GTItems.COATED_BOARD.asStack(3),
                "RRR", "PPP", "RRR",
                'R', GTItems.STICKY_RESIN.asStack(),
                'P', ChemicalHelper.get(plate, SteamBasicMaterials.SEALED_WOOD));

        // 1 sealed wood plate + 2 sticky resin -> 1 coated board.
        VanillaRecipeHelper.addShapelessRecipe(provider, id("coated_board_from_sealed_wood_single"),
                GTItems.COATED_BOARD.asStack(),
                ChemicalHelper.get(plate, SteamBasicMaterials.SEALED_WOOD),
                GTItems.STICKY_RESIN.asStack(), GTItems.STICKY_RESIN.asStack());
    }

    private static GTRecipeType register(GTRecipeType type) {
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, type.registryName, type);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, type.registryName, new GTRecipeSerializer());
        GTRegistries.RECIPE_TYPES.register(type.registryName, type);
        return type;
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
