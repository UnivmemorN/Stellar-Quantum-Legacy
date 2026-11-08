package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialEntry;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.gui.GuiTextures;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;
import com.lowdragmc.lowdraglib.gui.texture.ProgressTexture.FillDirection;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The vulcanizing press recipe type and the GTSteam 1.9 rubber vulcanizing table.
 *
 * <p>The 1.9 core owned a dedicated {@code VULCANIZING_PRESS_RECIPES} map that GTM 7.5.3 does
 * not ship.  This type mirrors the source steam entity: four item inputs, one item output and
 * no process fluid, so the {@link com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine}
 * item handlers line up exactly with it.  Each rubber form keeps the source 200 tick base
 * duration at {@code VA[0]} = 7 EU/t, and GTM's own {@code SimpleSteamMachine.recipeModifier}
 * turns that into 400 ticks on the bronze (low pressure) machine and 200 ticks on the steel
 * (high pressure) machine.</p>
 */
public final class VulcanizingRecipes {
    /** Base duration of every 1.9 rubber vulcanizing recipe. */
    public static final int BASE_DURATION = 200;
    /** Base EU/t of every 1.9 rubber vulcanizing recipe: {@code GTValues.VA[0]}. */
    public static final long BASE_EUT = GTValues.VA[GTValues.ULV];

    public static final GTRecipeType VULCANIZING_RECIPES = register(
            new GTRecipeType(id("vulcanizing_press"), GTRecipeTypes.STEAM))
            .setMaxIOSize(4, 1, 0, 0)
            .setEUIO(IO.IN)
            .setProgressBar(GuiTextures.PROGRESS_BAR_COMPRESS, FillDirection.LEFT_TO_RIGHT)
            .setSteamProgressBar(GuiTextures.PROGRESS_BAR_COMPRESS_STEAM, FillDirection.LEFT_TO_RIGHT)
            .setIconSupplier(() -> VulcanizingPresses.BRONZE.asStack())
            .setSound(GTSoundEntries.COMPRESSOR);

    /** One source {@code .output(prefix, Rubber, count)} row. */
    public enum Form {
        INGOT(TagPrefix.ingot, 4),
        PLATE(TagPrefix.plate, 4),
        ROD(TagPrefix.rod, 8),
        RING(TagPrefix.ring, 16),
        FOIL(TagPrefix.foil, 16),
        GEAR(TagPrefix.gear, 1);

        public final TagPrefix prefix;
        public final int amount;

        Form(TagPrefix prefix, int amount) {
            this.prefix = prefix;
            this.amount = amount;
        }

        /** The lower case id segment used in the recipe id. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** The 1.9 {@code SHAPE_EXTRUDER_*} mold for this output form. */
        public ItemStack mold() {
            return switch (this) {
                case INGOT -> GTItems.SHAPE_EXTRUDER_INGOT.asStack();
                case PLATE -> GTItems.SHAPE_EXTRUDER_PLATE.asStack();
                case ROD -> GTItems.SHAPE_EXTRUDER_ROD.asStack();
                case RING -> GTItems.SHAPE_EXTRUDER_RING.asStack();
                case FOIL -> GTItems.SHAPE_EXTRUDER_FOIL.asStack();
                case GEAR -> GTItems.SHAPE_EXTRUDER_GEAR.asStack();
            };
        }
    }

    private VulcanizingRecipes() {}

    /** The two 1.9 catalyst variants, both native GTM materials. */
    public static List<Material> catalysts() {
        return List.of(GTMaterials.Zincite, GTMaterials.Magnesia);
    }

    /**
     * Called from the recipe type registry event so the type is registered while GTM still
     * allows new recipe types.
     */
    public static void init() {
        // Static initialisation registers the vulcanizing press type.
    }

    /**
     * Adds all twelve 1.9 {@code RubberRecipes.registerRecipes(latex, Rubber, 0)} entries:
     * six extruder forms times the zincite and magnesia catalyst variants.
     *
     * @param provider the recipe data provider
     * @param latex    the latex dust material, supplied by the caller so this class does not
     *                 own or register any material
     */
    public static void addLatexRecipes(Consumer<FinishedRecipe> provider, Material latex) {
        for (Material catalyst : catalysts()) {
            for (Form form : Form.values()) {
                if (ChemicalHelper.get(form.prefix, GTMaterials.Rubber).isEmpty()) {
                    throw new IllegalStateException("Rubber has no " + form.id()
                            + " item, so the 1.9 vulcanizing recipe cannot be registered");
                }
                VULCANIZING_RECIPES.recipeBuilder(recipePath(latex, form, catalyst))
                        .notConsumable(TagPrefix.dust, catalyst)
                        .notConsumable(form.mold())
                        .inputItems(TagPrefix.dust, latex, 4)
                        .inputItems(TagPrefix.dust, GTMaterials.Sulfur)
                        .outputItems(form.prefix, GTMaterials.Rubber, form.amount)
                        .duration(BASE_DURATION)
                        .EUt(BASE_EUT)
                        .save(provider);
            }
        }
    }

    /**
     * Adds the two 1.9 workbench recipes that build the presses themselves.
     *
     * <p>Both keep the source patterns and materials: the bronze press is
     * {@code DSG/QHQ/PPP} and the steel press {@code SXS/PVP/QQQ}.  {@code BRONZE_BRICKS_HULL}
     * maps to GTM's own {@link GTBlocks#BRONZE_BRICKS_HULL} steam brick casing, the 1.12
     * {@code stick} prefix to {@code rod} and {@code pipeNormalFluid} is unchanged.</p>
     */
    public static void addCraftingRecipes(Consumer<FinishedRecipe> provider) {
        VanillaRecipeHelper.addShapedRecipe(provider, true, id("bronze_vulcanizing_press"),
                VulcanizingPresses.BRONZE.asStack(),
                "DSG", "QHQ", "PPP",
                'D', new MaterialEntry(TagPrefix.rod, GTMaterials.Iron),
                'S', new MaterialEntry(TagPrefix.springSmall, GTMaterials.Iron),
                'G', new ItemStack(Blocks.GLASS),
                'Q', new ItemStack(Blocks.PISTON),
                'H', GTBlocks.BRONZE_BRICKS_HULL.asStack(),
                'P', new MaterialEntry(TagPrefix.pipeNormalFluid, GTMaterials.Bronze));

        VanillaRecipeHelper.addShapedRecipe(provider, true, id("steel_vulcanizing_press"),
                VulcanizingPresses.STEEL.asStack(),
                "SXS", "PVP", "QQQ",
                'S', new MaterialEntry(TagPrefix.springSmall, GTMaterials.WroughtIron),
                'X', new MaterialEntry(TagPrefix.gearSmall, GTMaterials.Steel),
                'P', new MaterialEntry(TagPrefix.plate, GTMaterials.Steel),
                'V', VulcanizingPresses.BRONZE.asStack(),
                'Q', new MaterialEntry(TagPrefix.pipeNormalFluid, GTMaterials.TinAlloy));
    }

    /**
     * The stable recipe id of one latex vulcanizing entry, as loaded by the recipe manager.
     *
     * <p>{@link com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder#save} prefixes the
     * builder id with the recipe type's registry path, so the registered entry is
     * {@code stellar_quantum_steam:vulcanizing_press/<latex>_<form>_<catalyst>}.</p>
     */
    public static ResourceLocation latexRecipeId(Material latex, Form form, Material catalyst) {
        return id(VULCANIZING_RECIPES.registryName.getPath() + "/" + entryPath(latex, form, catalyst));
    }

    /** The builder id; GTM adds the {@code vulcanizing_press/} prefix when it saves the entry. */
    private static ResourceLocation recipePath(Material latex, Form form, Material catalyst) {
        return id(entryPath(latex, form, catalyst));
    }

    private static String entryPath(Material latex, Form form, Material catalyst) {
        return latex.getName() + "_" + form.id() + "_" + catalyst.getName();
    }

    private static GTRecipeType register(GTRecipeType type) {
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, type.registryName, type);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, type.registryName, new GTRecipeSerializer());
        GTRegistries.RECIPE_TYPES.register(type.registryName, type);
        return type;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
