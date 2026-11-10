package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.data.recipe.CustomTags;

import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.CoalHeatRecipes;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.NativeHeatRecipes;
import dev.stellarquantum.steam.PhenolicTrial;
import dev.stellarquantum.steam.SteamItems;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * The explicit phenolic-progression contract and the recipe-manager audit helpers.
 *
 * <p>Every id, amount, temperature, HU/t, EU/t and duration written here is the contract of the
 * opt-in phenolic trial. The helpers deliberately read the live recipe manager instead of any
 * cached constants: a missing or over-broad removal fails the tests instead of silently passing on
 * a stale production value.</p>
 */
final class PhenolicContract {

    static final String NAMESPACE = GTSteamModern.MOD_ID;

    static final ResourceLocation FORMALDEHYDE_RECIPE = id("heat_chemical/phenolic/formaldehyde");
    static final ResourceLocation RESIN_RECIPE = id("heat_chemical/phenolic/resin");
    static final ResourceLocation BOARD_RECIPE = id("heat_chemical/phenolic/board");
    static final ResourceLocation SUBSTRATE_RECIPE = id("assembler/phenolic/impregnated_substrate");
    static final ResourceLocation BOARD_FROM_WOOD_RECIPE = id("assembler/phenolic/board_from_wood");

    /** The superseded GTM route: one wood dust, programmed circuit 1 and 50 mB glue. */
    static final ResourceLocation NATIVE_WOOD_BOARD_RECIPE = gtceu("assembler/phenolic_board");

    static final ResourceLocation COAL_DRY_DISTILLATION_RECIPE =
            id("heat_distillation/coal_dry_distillation");
    static final ResourceLocation LIGNITE_DRY_DISTILLATION_RECIPE =
            id("heat_distillation/lignite_dry_distillation");

    static final ResourceLocation GOOD_BOARD_PERSULFATE =
            gtceu("chemical_reactor/good_circuit_board_persulfate");
    static final ResourceLocation GOOD_BOARD_IRON3 = gtceu("chemical_reactor/good_circuit_board_iron3");
    static final ResourceLocation LARGE_GOOD_BOARD_PERSULFATE =
            gtceu("large_chemical_reactor/good_circuit_board_persulfate");
    static final ResourceLocation LARGE_GOOD_BOARD_IRON3 =
            gtceu("large_chemical_reactor/good_circuit_board_iron3");
    static final ResourceLocation MV_CIRCUIT_ASSEMBLER = gtceu("circuit_assembler/electronic_circuit_mv");
    static final ResourceLocation MV_INTEGRATED_ASSEMBLER = gtceu("circuit_assembler/integrated_circuit_mv");
    static final ResourceLocation MV_PROCESSOR_ASSEMBLER = gtceu("circuit_assembler/processor_mv");
    static final ResourceLocation MV_PROCESSOR_SOC_ASSEMBLER = gtceu("circuit_assembler/processor_mv_soc");
    static final ResourceLocation HEAT_MV_RECIPE =
            id("heat_electronic_processor/electronic_circuit_mv");
    static final ResourceLocation HV_INTEGRATED_ASSEMBLER = gtceu("circuit_assembler/integrated_circuit_hv");
    static final ResourceLocation BASIC_BOARD = gtceu("assembler/basic_circuit_board");
    static final ResourceLocation TOWER_CRAFT = id("shaped/heat_distillation_tower");

    private PhenolicContract() {}

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(NAMESPACE, path);
    }

    static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }

    /** Fails clearly when the isolated phenolic profile is missing instead of testing stock data. */
    static void assertEnabled(GameTestHelper h) {
        h.assertTrue(PhenolicTrial.enabled(),
                "The isolated phenolic lab must be launched with -D" + PhenolicTrial.PROPERTY +
                        "=true (the -PphenolicTrial=true GameTest profile does this)");
        h.assertTrue(PhenolicTrial.PHENOLIC_RESIN != null,
                "PhenolicTrial.PHENOLIC_RESIN must be registered on both sides");
    }

    static GTRecipe required(GameTestHelper h, ResourceLocation id, GTRecipeType type) {
        Recipe<?> raw = requiredAny(h, id);
        h.assertTrue(raw instanceof GTRecipe, "Recipe " + id + " must be a GTRecipe, found " + raw);
        GTRecipe recipe = (GTRecipe) raw;
        h.assertTrue(recipe.recipeType == type, "Recipe " + id + " must use " +
                type.registryName + ", found " + recipe.recipeType.registryName);
        return recipe;
    }

    static GTRecipe requiredHeat(GameTestHelper h, ResourceLocation id) {
        return required(h, id, NativeHeatRecipes.HEAT_CHEMICAL_RECIPES);
    }

    static GTRecipe requiredAssembler(GameTestHelper h, ResourceLocation id) {
        return required(h, id, GTRecipeTypes.ASSEMBLER_RECIPES);
    }

    static Recipe<?> requiredAny(GameTestHelper h, ResourceLocation id) {
        var optional = h.getLevel().getRecipeManager().byKey(id);
        h.assertTrue(optional.isPresent(), "Missing loaded recipe " + id);
        return optional.get();
    }

    static boolean absent(GameTestHelper h, ResourceLocation id) {
        return h.getLevel().getRecipeManager().byKey(id).isEmpty();
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe laws
    // ---------------------------------------------------------------------------------------------

    static void assertHeatLaw(GameTestHelper h, GTRecipe recipe, String id, int duration, long heat,
                              int kelvin) {
        h.assertTrue(recipe.duration == duration,
                id + " must take " + duration + " ticks, found " + recipe.duration);
        h.assertTrue(HeatTestRig.heatInputOf(recipe) == heat,
                id + " must consume " + heat + " HU/t, found " + HeatTestRig.heatInputOf(recipe));
        var condition = HeatTestRig.temperatureCondition(recipe);
        h.assertTrue(condition != null && condition.getMinKelvin() == kelvin,
                id + " must require " + kelvin + " K, found " + condition);
        h.assertTrue(recipe.getInputEUt().isEmpty(),
                id + " is a native HU recipe and must declare no EU energy, found " + recipe.getInputEUt());
        h.assertTrue(recipe.parallels == 0 || recipe.parallels == 1,
                id + " must be a single-batch recipe, found parallels " + recipe.parallels);
    }

    static void assertEuLaw(GameTestHelper h, GTRecipe recipe, String id, int duration, long eut) {
        h.assertTrue(recipe.duration == duration,
                id + " must take " + duration + " ticks, found " + recipe.duration);
        h.assertTrue(!recipe.getInputEUt().isEmpty() && recipe.getInputEUt().getTotalEU() == eut,
                id + " must consume " + eut + " EU/t, found " + recipe.getInputEUt());
        h.assertTrue(HeatTestRig.heatInputOf(recipe) == 0,
                id + " is an electric recipe and must declare no HU/t");
    }

    // ---------------------------------------------------------------------------------------------
    // Declared-content readers
    // ---------------------------------------------------------------------------------------------

    record DeclaredItem(ItemStack stack, int amount, int chance) {}

    static List<DeclaredItem> declaredItemInputs(GTRecipe recipe) {
        List<DeclaredItem> declared = new ArrayList<>();
        for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null) continue;
            int amount = ingredient instanceof SizedIngredient sized ? sized.getAmount() : 1;
            for (ItemStack stack : ingredient.getItems()) {
                declared.add(new DeclaredItem(stack.copy(), amount, content.chance));
            }
        }
        return declared;
    }

    static int itemInputAmount(GTRecipe recipe, Predicate<ItemStack> matcher) {
        int total = 0;
        for (DeclaredItem declared : declaredItemInputs(recipe)) {
            if (matcher.test(declared.stack())) total += declared.amount();
        }
        return total;
    }

    /** A zero-chance (= non-consumed) catalyst matching the predicate. */
    static boolean hasNonConsumed(GTRecipe recipe, Predicate<ItemStack> matcher) {
        for (DeclaredItem declared : declaredItemInputs(recipe)) {
            if (declared.chance() == 0 && matcher.test(declared.stack())) return true;
        }
        return false;
    }

    /** A consumed ingredient matching the predicate. */
    static boolean hasConsumed(GTRecipe recipe, Predicate<ItemStack> matcher) {
        for (DeclaredItem declared : declaredItemInputs(recipe)) {
            if (declared.chance() != 0 && matcher.test(declared.stack())) return true;
        }
        return false;
    }

    /**
     * A non-consumed tag input. The primary check resolves the bound tag contents; the fallback
     * reads the ingredient JSON so a datapack-loaded tag that is temporarily empty still reports
     * its actual tag key instead of being mistaken for a missing gate.
     */
    static boolean hasNonConsumedTag(GTRecipe recipe, TagKey<Item> tag) {
        for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            if (content.chance != 0) continue;
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null) continue;
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(tag)) return true;
            }
            if (ingredient.toJson().toString().contains(tag.location().toString())) return true;
        }
        return false;
    }

    static int fluidInput(GTRecipe recipe, Fluid fluid) {
        for (Content content : recipe.getInputContents(FluidRecipeCapability.CAP)) {
            if (content.getContent() instanceof FluidIngredient ingredient) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty() && stack.getFluid() == fluid) return ingredient.getAmount();
                }
            }
        }
        return 0;
    }

    static int fluidOutput(GTRecipe recipe, Fluid fluid) {
        for (Content content : recipe.getOutputContents(FluidRecipeCapability.CAP)) {
            if (content.getContent() instanceof FluidIngredient ingredient) {
                for (FluidStack stack : ingredient.getStacks()) {
                    if (!stack.isEmpty() && stack.getFluid() == fluid) return ingredient.getAmount();
                }
            }
        }
        return 0;
    }

    static int itemOutput(GTRecipe recipe, Item item) {
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null) continue;
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(item)) return stack.getCount();
            }
        }
        return 0;
    }

    static boolean outputsItem(GTRecipe recipe, Item item) {
        return itemOutput(recipe, item) > 0;
    }

    static boolean outputsFluid(GTRecipe recipe, Fluid fluid) {
        return fluidOutput(recipe, fluid) > 0;
    }

    static boolean outputsTag(GTRecipe recipe, TagKey<Item> tag) {
        for (Content content : recipe.getOutputContents(ItemRecipeCapability.CAP)) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null) continue;
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(tag)) return true;
            }
        }
        return false;
    }

    static ItemStack silverDust() {
        return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Silver);
    }

    static ItemStack woodDust() {
        return ChemicalHelper.get(TagPrefix.dust, GTMaterials.Wood);
    }

    static ItemStack coatedBoard() {
        return com.gregtechceu.gtceu.common.data.GTItems.COATED_BOARD.asStack();
    }

    static ItemStack copperFoil() {
        return ChemicalHelper.get(TagPrefix.foil, GTMaterials.Copper);
    }

    static ItemStack redAlloyIngot() {
        return ChemicalHelper.get(TagPrefix.ingot, GTMaterials.RedAlloy);
    }

    static ItemStack tinIngot() {
        return ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Tin);
    }

    static ItemStack substrate() {
        return SteamItems.IMPREGNATED_SUBSTRATE.asStack();
    }

    // ---------------------------------------------------------------------------------------------
    // Audit
    // ---------------------------------------------------------------------------------------------

    record Route(ResourceLocation id, GTRecipeType type) {}

    static List<Route> producers(GameTestHelper h, Predicate<GTRecipe> produces) {
        List<Route> routes = new ArrayList<>();
        for (Recipe<?> recipe : h.getLevel().getRecipeManager().getRecipes()) {
            if (!(recipe instanceof GTRecipe gt)) continue;
            if (produces.test(gt)) routes.add(new Route(gt.getId(), gt.recipeType));
        }
        routes.sort(Comparator.comparing(route -> route.id().toString()));
        return routes;
    }

    /**
     * Vanilla-shaped producers matching one output predicate. GTM registers its workbench recipes
     * through a helper whose id is the bare builder name, so the audit discovers these routes by
     * their real output instead of assuming a "shaped/" id prefix.
     */
    static List<ShapedRecipe> shapedProducers(GameTestHelper h, Predicate<ItemStack> result) {
        List<ShapedRecipe> routes = new ArrayList<>();
        for (Recipe<?> recipe : h.getLevel().getRecipeManager().getRecipes()) {
            if (!(recipe instanceof ShapedRecipe shaped)) continue;
            if (result.test(shaped.getResultItem(h.getLevel().registryAccess()))) routes.add(shaped);
        }
        return routes;
    }

    static List<String> ids(List<Route> routes) {
        List<String> ids = new ArrayList<>(routes.size());
        for (Route route : routes) ids.add(route.id().toString());
        return ids;
    }

    static String describe(List<Route> routes) {
        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < routes.size(); i++) {
            if (i > 0) text.append(", ");
            Route route = routes.get(i);
            text.append(route.id()).append(" (").append(route.type().registryName).append(')');
        }
        return text.append(']').toString();
    }

    /**
     * The tower is the only raw-coal-tar source: its shaped controller needs four LV circuits and
     * two ULV pumps, so a player who never builds it cannot reach the tar, resin, board or MV token.
     */
    static void assertTowerCraftNeedsTheCircuitEpoch(GameTestHelper h) {
        Recipe<?> raw = requiredAny(h, TOWER_CRAFT);
        h.assertTrue(raw instanceof ShapedRecipe,
                "The heat distillation tower controller must be a shaped workbench recipe, found " + raw);
        int circuits = 0;
        int pumps = 0;
        for (Ingredient ingredient : ((ShapedRecipe) raw).getIngredients()) {
            if (ingredient.isEmpty()) continue;
            boolean circuit = false;
            boolean pump = false;
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(CustomTags.LV_CIRCUITS)) circuit = true;
                if (stack.is(SteamItems.ULV_ELECTRIC_PUMP.get())) pump = true;
            }
            if (circuit) circuits++;
            if (pump) pumps++;
        }
        h.assertTrue(circuits >= 4 && pumps >= 2,
                "The tower craft must require four LV circuits and two ULV pumps, found " +
                        circuits + " circuit slots and " + pumps + " pump slots");
    }

    /**
     * The minimum circuit-assembler machine craft needs two MV circuit tokens. Every
     * circuit-assembler route is therefore post-first-MV; the heat processor is the only first-MV
     * path and it consumes the printed phenolic board.
     */
    static void assertCircuitAssemblerCraftNeedsTwoMvTokens(GameTestHelper h) {
        ItemStack assembler = com.gregtechceu.gtceu.common.data.GTMachines
                .CIRCUIT_ASSEMBLER[com.gregtechceu.gtceu.api.GTValues.LV].asStack();
        List<ShapedRecipe> crafts = shapedProducers(h, stack -> stack.is(assembler.getItem()));
        h.assertFalse(crafts.isEmpty(),
                "The minimum LV circuit assembler must have a real workbench craft");
        for (ShapedRecipe craft : crafts) {
            int mvSlots = 0;
            for (Ingredient ingredient : craft.getIngredients()) {
                if (ingredient.test(com.gregtechceu.gtceu.common.data.GTItems.ELECTRONIC_CIRCUIT_MV
                        .asStack())) {
                    mvSlots++;
                }
            }
            h.assertTrue(mvSlots >= 2,
                    "The minimum circuit assembler craft " + craft.getId() +
                            " must require at least two MV circuit slots, found " + mvSlots);
        }
    }

    static Fluid rawCoalTar() {
        return CoalChemistryMaterials.RAW_COAL_TAR.getFluid(1).getFluid();
    }

    static Fluid phenolicResin() {
        return PhenolicTrial.PHENOLIC_RESIN.getFluid(1).getFluid();
    }

    static Fluid formaldehyde() {
        return GTMaterials.Formaldehyde.getFluid(1).getFluid();
    }

    static Fluid hydrogen() {
        return GTMaterials.Hydrogen.getFluid(1).getFluid();
    }

    static Fluid methanol() {
        return GTMaterials.Methanol.getFluid(1).getFluid();
    }

    static Fluid glue() {
        return GTMaterials.Glue.getFluid(1).getFluid();
    }

    static List<GTRecipeType> earlyElectricTypes() {
        return List.of(
                GTRecipeTypes.ASSEMBLER_RECIPES,
                GTRecipeTypes.CHEMICAL_RECIPES,
                GTRecipeTypes.MIXER_RECIPES,
                GTRecipeTypes.EXTRACTOR_RECIPES,
                GTRecipeTypes.CENTRIFUGE_RECIPES,
                GTRecipeTypes.DISTILLERY_RECIPES);
    }

    static boolean isTowerType(GTRecipeType type) {
        return type == CoalHeatRecipes.HEAT_DISTILLATION_RECIPES;
    }
}
