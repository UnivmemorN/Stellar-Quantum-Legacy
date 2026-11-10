package dev.stellarquantum.steam;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTSoundEntries;
import com.gregtechceu.gtceu.data.recipe.VanillaRecipeHelper;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.Tags;

import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The permanent bronze pressure/vacuum line of the GTSteam 1.9 port.
 *
 * <p>The line is part of the shipped progression on every server instead of an opt-in trial. It is
 * always active: the former {@code stellar_quantum_steam.bronzePressureTrial} property is retired,
 * no JVM switch can disable it, and {@link #enabled()} always returns {@code true}. The Gradle
 * selector {@code -PbronzePressureTrial=true} only chooses the isolated pressure GameTest namespace
 * and world; it sets no JVM product property.</p>
 *
 * <p>The recipes themselves come from GTQT-Core {@code 7ab5b236}
 * {@code loaders/recipes/circuits/PrimitiveCircuits.java:52-120},
 * {@code loaders/recipes/MetaTileEntityLoader.java:1489-1500} and
 * {@code loaders/recipes/handlers/PressurePipeHandler.java}. Recipe metadata is written with
 * {@link com.gregtechceu.gtceu.data.recipe.builder.GTRecipeBuilder#addData(String,
 * net.minecraft.nbt.Tag)}: that {@link CompoundTag} is serialized by GTM's
 * {@link GTRecipeSerializer} and synced to clients, so the bronze vacuum chamber reads
 * {@code recipe.data.getDouble("pressure")} without any local flag. The two chamber pressures are
 * the source values {@code GCYSValues.decreaseRecipesPressure[0] = 2.0E4} for vacuum tubes and
 * {@code GCYSValues.EARTH_PRESSURE = 101325} for the ordinary glue route.</p>
 *
 * <p>Everything here is additive except the permanent removal of
 * {@code gtceu:shaped/vacuum_tube}. The two heat vacuum tube conversions of
 * {@link ElectronicHeatRecipes} are never registered; their component recipe is kept, and no other
 * route is changed. The finished vacuum tube therefore comes from the pressure chamber or the
 * assembler batch, never from a workbench handcraft.</p>
 */
public final class BronzePressureRecipes {

    /**
     * Retired JVM switch of the bronze pressure trial, kept only as a deprecated source
     * compatibility alias for downstream code that still references the old constant. Nothing
     * reads it and it never changes player behavior: the pressure line is always active.
     */
    @Deprecated
    public static final String PRESSURE_TRIAL_PROPERTY = "stellar_quantum_steam.bronzePressureTrial";

    /** NBT key of the recipe pressure in pascal, read by the bronze vacuum chamber. */
    public static final String PRESSURE_DATA_KEY = "pressure";

    /** Source {@code GCYSValues.EARTH_PRESSURE}: sea-level atmospheric pressure in pascal. */
    public static final double EARTH_PRESSURE = 101_325.0;

    /** Source {@code GCYSValues.decreaseRecipesPressure[0]}: ULV vacuum tube pressure in pascal. */
    public static final double VACUUM_TUBE_PRESSURE = 20_000.0;

    /**
     * The bronze vacuum chamber recipe map. Three item inputs, one item output, one fluid input and
     * one fluid output cover both source recipes: glue (resin + water) and vacuum tubes
     * (components + rings + fine wire + glue).
     */
    public static final GTRecipeType VACUUM_CHAMBER_RECIPES = register(
            new GTRecipeType(id("vacuum_chamber"), GTRecipeTypes.ELECTRIC))
            .setMaxIOSize(3, 1, 1, 1)
            .setEUIO(IO.IN)
            .setSound(GTSoundEntries.CENTRIFUGE)
            .setIconSupplier(() -> BronzePressureMachines.BRONZE_VACUUM_CHAMBER.asStack())
            .addDataInfo(BronzePressureRecipes::emiPressureLine);

    /**
     * The native hand-tube craft superseded by the vacuum chamber route. It is always removed:
     * the finished tube has no workbench handcraft in the shipped progression.
     */
    public static final List<ResourceLocation> REPLACED_NATIVE_RECIPES =
            List.of(gtceu("shaped/vacuum_tube"));

    private BronzePressureRecipes() {}

    /**
     * The permanent pressure epoch is always active. Retained as a stable query for callers; there
     * is no property or configuration value that can make it return {@code false}. Recipes are
     * generated on the logical server and then synced, so a client never needed a flag: it receives
     * the recipe definitions themselves.
     */
    public static boolean enabled() {
        return true;
    }

    /** Called from the GT recipe type registry event; static initialization registers the map. */
    public static void init() {
        // Static initialization of VACUUM_CHAMBER_RECIPES registers the type while the registry
        // event is open.
    }

    /**
     * Registers every permanent pressure recipe.
     *
     * @param provider the recipe data provider
     */
    public static void addRecipes(Consumer<FinishedRecipe> provider) {
        addVacuumChamberRecipes(provider);
        addAssemblerRecipes(provider);
        addCraftingRecipes(provider);
    }

    /**
     * Removes the exact native routes the pressure line replaces.
     *
     * @param consumer the exact recipe id consumer
     */
    public static void removeRecipes(Consumer<ResourceLocation> consumer) {
        REPLACED_NATIVE_RECIPES.forEach(consumer);
    }

    /**
     * The two source vacuum chamber entries. Both are registered exactly once: the old source
     * helper registered the glue route twice, which GTM 7.5.3 would reject as a duplicate.
     */
    private static void addVacuumChamberRecipes(Consumer<FinishedRecipe> provider) {
        // PrimitiveCircuits.java: the ULV glue route. 4 sticky resin + a non-consumed long iron
        // rod + 1000 mB water -> 200 mB glue at ambient pressure. 600 ticks, 8 EU/t.
        VACUUM_CHAMBER_RECIPES.recipeBuilder(id("glue"))
                .inputItems(GTItems.STICKY_RESIN.asStack(4))
                .notConsumable(TagPrefix.rodLong, GTMaterials.Iron)
                .inputFluids(GTMaterials.Water.getFluid(1000))
                .outputFluids(GTMaterials.Glue.getFluid(200))
                .addData(PRESSURE_DATA_KEY, DoubleTag.valueOf(EARTH_PRESSURE))
                .duration(600).EUt(8).save(provider);

        // PrimitiveCircuits.java: component + 2 steel rings + 4 copper fine wires + 200 mB glue
        // -> 2 vacuum tubes under a 20000 Pa vacuum. 200 ticks, 8 EU/t.
        VACUUM_CHAMBER_RECIPES.recipeBuilder(id("vacuum_tube"))
                .inputItems(SteamItems.VACUUM_TUBE_COMPONENTS.asStack())
                .inputItems(TagPrefix.ring, GTMaterials.Steel, 2)
                .inputItems(TagPrefix.wireFine, GTMaterials.Copper, 4)
                .inputFluids(GTMaterials.Glue.getFluid(200))
                .outputItems(GTItems.VACUUM_TUBE.asStack(2))
                .addData(PRESSURE_DATA_KEY, DoubleTag.valueOf(VACUUM_TUBE_PRESSURE))
                .duration(200).EUt(8).save(provider);
    }

    /** The four source assembler entries, including the first-tier vacuum pipe. */
    private static void addAssemblerRecipes(Consumer<FinishedRecipe> provider) {
        // PrimitiveCircuits.java: component + 2 steel rings + 4 copper fine wires + 100 mB glue ->
        // 4 vacuum tubes. 120 ticks, 30 EU/t.
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("vacuum_tube_batch_copper"))
                .inputItems(SteamItems.VACUUM_TUBE_COMPONENTS.asStack())
                .inputItems(TagPrefix.ring, GTMaterials.Steel, 2)
                .inputItems(TagPrefix.wireFine, GTMaterials.Copper, 4)
                .inputFluids(GTMaterials.Glue.getFluid(100))
                .outputItems(GTItems.VACUUM_TUBE.asStack(4))
                .duration(120).EUt(30).save(provider);

        // Same route with annealed copper fine wire.
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("vacuum_tube_batch_annealed_copper"))
                .inputItems(SteamItems.VACUUM_TUBE_COMPONENTS.asStack())
                .inputItems(TagPrefix.ring, GTMaterials.Steel, 2)
                .inputItems(TagPrefix.wireFine, GTMaterials.AnnealedCopper, 4)
                .inputFluids(GTMaterials.Glue.getFluid(100))
                .outputItems(GTItems.VACUUM_TUBE.asStack(4))
                .duration(120).EUt(30).save(provider);

        // PrimitiveCircuits.java: glass tube + 2 lead fine wires + 1 tin foil -> 2 components.
        // 60 ticks, 7 EU/t (VA[ULV]).
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("vacuum_tube_core_lead"))
                .inputItems(GTItems.GLASS_TUBE.asStack())
                .inputItems(TagPrefix.wireFine, GTMaterials.Lead, 2)
                .inputItems(TagPrefix.foil, GTMaterials.Tin)
                .outputItems(SteamItems.VACUUM_TUBE_COMPONENTS.asStack(2))
                .duration(60).EUt(7).save(provider);

        // PressurePipeHandler.java, first tier (index 0). The source helper tables resolve to
        // gtqt.api.util.MaterialHelper Pipe[0] = Bronze, Plate[0] = WroughtIron and
        // Plastic[0] = Glue, so the route is 1 normal bronze fluid pipe + 4 wrought iron screws +
        // circuit 15 + 576 mB (L * 4) glue -> 2 first-tier vacuum pipes. 200 ticks, 7 EU/t
        // (VA[ULV]). The block is the post-handcraft low-side suction pipe, not a high-pressure
        // pipe.
        GTRecipeTypes.ASSEMBLER_RECIPES.recipeBuilder(id("bronze_pressure_pipe"))
                .inputItems(TagPrefix.pipeNormalFluid, GTMaterials.Bronze)
                .inputItems(TagPrefix.screw, GTMaterials.WroughtIron, 4)
                .circuitMeta(15)
                .inputFluids(GTMaterials.Glue.getFluid(576))
                .outputItems(BronzePressureMachines.BRONZE_PRESSURE_PIPE.asStack(2))
                .duration(200).EUt(7).save(provider);
    }

    /**
     * The five source workbench crafts plus the pressure-pipe handcraft. The three machine crafts
     * are the source arrangements: both machine shapes carry no circuit, exactly like the old
     * bronze tier.
     */
    private static void addCraftingRecipes(Consumer<FinishedRecipe> provider) {
        // GTQT 1.8.7 (e3a0f86), PrimitiveCircuits.java: 2 tin foil + glass tube + 3 lead wires; port output adjusted to 1 component.
        VanillaRecipeHelper.addShapedRecipe(provider, id("vacuum_tube_core"),
                SteamItems.VACUUM_TUBE_COMPONENTS.asStack(),
                "FGF", "WWW",
                'F', material(TagPrefix.foil, GTMaterials.Tin),
                'G', GTItems.GLASS_TUBE.asStack(),
                'W', material(TagPrefix.wireGtSingle, GTMaterials.Lead));

        // MetaTileEntityLoader.java: bronze steam ejector, MGM / LHL / MEM with normal and large
        // tin alloy fluid pipes, a glass block, the steel steam hull and an iron gear.
        VanillaRecipeHelper.addShapedRecipe(provider, id("bronze_steam_ejector"),
                BronzePressureMachines.BRONZE_STEAM_EJECTOR.asStack(),
                "MGM", "LHL", "MEM",
                'M', material(TagPrefix.pipeNormalFluid, GTMaterials.TinAlloy),
                'G', Tags.Items.GLASS,
                'L', material(TagPrefix.pipeLargeFluid, GTMaterials.TinAlloy),
                'H', new ItemStack(GTBlocks.STEEL_HULL.get()),
                'E', material(TagPrefix.gear, GTMaterials.Iron));

        // MetaTileEntityLoader.java: bronze steam vacuum chamber, GCG / PHP / GWG with a diamond,
        // a piston, the bronze steam hull and a tiny bronze fluid pipe. No circuit.
        VanillaRecipeHelper.addShapedRecipe(provider, id("bronze_vacuum_chamber"),
                BronzePressureMachines.BRONZE_VACUUM_CHAMBER.asStack(),
                "GCG", "PHP", "GWG",
                'G', Tags.Items.GLASS,
                'C', material(TagPrefix.gem, GTMaterials.Diamond),
                'P', new ItemStack(Blocks.PISTON),
                'H', new ItemStack(GTBlocks.BRONZE_HULL.get()),
                'W', material(TagPrefix.pipeTinyFluid, GTMaterials.Bronze));

        // PressurePipeHandler.java: ShS / PPP / SfS with three normal bronze fluid pipes and four
        // wrought iron screws; the hard hammer and file are the GT tool placeholders. Two pipes
        // per craft.
        VanillaRecipeHelper.addShapedRecipe(provider, id("bronze_pressure_pipe"),
                BronzePressureMachines.BRONZE_PRESSURE_PIPE.asStack(2),
                "ShS", "PPP", "SfS",
                'P', material(TagPrefix.pipeNormalFluid, GTMaterials.Bronze),
                'S', material(TagPrefix.screw, GTMaterials.WroughtIron));
    }

    /**
     * Creates a material ingredient from the material form tag, or the plain material item when
     * the form has no tag, mirroring the addon's other workbench recipes.
     */
    private static Ingredient material(TagPrefix prefix, Material material) {
        TagKey<Item> tag = ChemicalHelper.getTag(prefix, material);
        return tag != null ? Ingredient.of(tag) : Ingredient.of(ChemicalHelper.get(prefix, material));
    }

    /**
     * The EMI/XEI pressure line of the vacuum chamber map. GTM hands recipe data to this hook on
     * the client, where the label is created, so the translatable line is resolved here; a recipe
     * without pressure data (there is none) renders no extra line.
     */
    private static String emiPressureLine(CompoundTag data) {
        if (!data.contains(PRESSURE_DATA_KEY)) return "";
        return Component.translatable("stellar_quantum_steam.pressure.emi",
                formatPressure(data.getDouble(PRESSURE_DATA_KEY))).getString();
    }

    /** Renders a pascal value with grouped thousands for the tooltip-style pressure lines. */
    public static String formatPressure(double pascals) {
        if (pascals >= 100) return String.format(Locale.ROOT, "%,.0f", pascals);
        return String.format(Locale.ROOT, "%.3f", pascals);
    }

    private static GTRecipeType register(GTRecipeType type) {
        GTRegistries.register(BuiltInRegistries.RECIPE_TYPE, type.registryName, type);
        GTRegistries.register(BuiltInRegistries.RECIPE_SERIALIZER, type.registryName,
                new GTRecipeSerializer());
        GTRegistries.RECIPE_TYPES.register(type.registryName, type);
        return type;
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }

    private static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }
}
