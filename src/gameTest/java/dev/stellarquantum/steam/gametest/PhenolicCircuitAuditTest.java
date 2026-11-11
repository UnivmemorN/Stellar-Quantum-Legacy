package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.config.ConfigHolder;
import com.gregtechceu.gtceu.data.recipe.CustomTags;

import dev.stellarquantum.steam.ElectronicHeatRecipes;
import dev.stellarquantum.steam.GTSteamModern;

import net.minecraft.core.RegistryAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.bolt;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.plate;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireFine;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireGtSingle;

/**
 * Output contract of the isolated phenolic lab after the resin gate.
 *
 * <p>Owned here: the live contents of {@code #gtceu:circuits/mv} and every loaded recipe that really
 * produces one of its items, read from the recipe manager instead of resource ids; the eight GTM
 * circuit-assembler MV routes plus the single heat processor route, with their real typed inputs,
 * yields and one-shot solder; the printed phenolic PCB producers, each of which must consume one
 * required phenolic board; and the LV circuit assembler craft of two pure MV tag slots together
 * with the craft and executor graph of the tiered machines.</p>
 */
@GameTestHolder("stellar_quantum_phenolic_lab")
@PrefixGameTestTemplate(false)
public final class PhenolicCircuitAuditTest {

    private static final String NAMESPACE = GTSteamModern.MOD_ID;
    /** Molten tin volume of every original circuit-assembler MV route: {@code GTM GTValues.L}. */
    private static final int TIN_MB = GTValues.L;
    /** Soldering-alloy volume of every {@code _soldering_alloy} copy: {@code GTM GTValues.L / 2}. */
    private static final int SOLDER_MB = GTValues.L / 2;

    private static final ResourceLocation HEAT_MV_RECIPE =
            ResourceLocation.fromNamespaceAndPath(NAMESPACE,
                    "heat_electronic_processor/electronic_circuit_mv");

    /** The four GTM circuits whose MV circuit-assembler routes exist in two solder variants. */
    private static final List<String> CAS_BASES = List.of(
            "electronic_circuit_mv", "integrated_circuit_mv", "processor_mv", "processor_mv_soc");

    private static final List<ResourceLocation> DOCUMENTED_MV_PRODUCERS = documentedMvProducers();

    private PhenolicCircuitAuditTest() {}

    // ---------------------------------------------------------------------------------------------
    // Board sources and the live MV circuit tag
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "phenolic_workshop")
    public static void onlyTheCureAndTheMvShortcutProduceBlankBoards(GameTestHelper h) {
        Set<String> producers = new TreeSet<>(producerIds(h, GTItems.PHENOLIC_BOARD.get()));
        Set<String> expected = Set.of(PhenolicContract.BOARD_RECIPE.toString(),
                PhenolicContract.BOARD_FROM_WOOD_RECIPE.toString());
        h.assertTrue(producers.equals(expected),
                "Expected blank-board producers " + expected + ", found " + producers);
        h.succeed();
    }

    @GameTest(template = "phenolic_workshop")
    public static void theMvCircuitTagIsExactlyTheThreeNativeCircuits(GameTestHelper h) {
        Set<String> actual = new TreeSet<>();
        for (Item item : ForgeRegistries.ITEMS.tags().getTag(CustomTags.MV_CIRCUITS)) {
            actual.add(itemId(item));
        }
        Set<String> expected = new TreeSet<>(List.of(
                "gtceu:good_electronic_circuit", "gtceu:good_integrated_circuit",
                "gtceu:micro_processor"));
        h.assertTrue(actual.equals(expected),
                "gtceu:circuits/mv must contain exactly the three native MV circuits, found " + actual
                        + "; expected " + expected);
        ItemStack programmed = IntCircuitBehaviour.stack(1);
        h.assertTrue(IntCircuitBehaviour.isIntegratedCircuit(programmed),
                "IntCircuitBehaviour.stack(1) must be the configurable integrated-circuit selector");
        h.assertFalse(programmed.is(CustomTags.MV_CIRCUITS),
                "The configurable integrated-circuit selector must not be in #gtceu:circuits/mv");
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // 2. Every loaded MV circuit producer
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "phenolic_workshop")
    public static void everyMvCircuitProducerIsDocumentedAndReal(GameTestHelper h) {
        List<String> found = mvProducerIds(h);
        Set<String> expected = new TreeSet<>();
        for (ResourceLocation id : DOCUMENTED_MV_PRODUCERS) expected.add(id.toString());
        h.assertTrue(new TreeSet<>(found).equals(expected),
                "The only loaded MV circuit producers must be the eight soldered circuit-assembler"
                        + " routes plus the heat processor route; expected " + expected + ", found "
                        + found);

        for (ResourceLocation id : DOCUMENTED_MV_PRODUCERS) {
            GTRecipeType type = id.equals(HEAT_MV_RECIPE)
                    ? ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES
                    : GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES;
            GTRecipe recipe = requireGt(h, id, type);
            h.assertTrue(mvOutput(recipe, h.getLevel().registryAccess()) != null,
                    id + " must really output a member of #gtceu:circuits/mv");
        }
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // 3. The eight circuit-assembler MV routes
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "phenolic_workshop")
    public static void theEightCircuitAssemblerRoutesKeepTheirContract(GameTestHelper h) {
        int outputAmount = ConfigHolder.INSTANCE.recipes.harderCircuitRecipes ? 1 : 2;
        assertCasRoute(h, "electronic_circuit_mv", GTItems.ELECTRONIC_CIRCUIT_MV.asStack(), 1,
                30, 300,
                claim(GTItems.GOOD_CIRCUIT_BOARD.get(), 1),
                claim(GTItems.ELECTRONIC_CIRCUIT_LV.get(), 2),
                claim(CustomTags.DIODES, 2),
                claim(wireGtSingle, GTMaterials.Copper, 2));
        assertCasRoute(h, "integrated_circuit_mv", GTItems.INTEGRATED_CIRCUIT_MV.asStack(),
                outputAmount, 24, 400,
                claim(GTItems.GOOD_CIRCUIT_BOARD.get(), 1),
                claim(GTItems.INTEGRATED_CIRCUIT_LV.get(), 2),
                claim(CustomTags.RESISTORS, 2),
                claim(CustomTags.DIODES, 2),
                claim(wireFine, GTMaterials.Gold, 4),
                claim(bolt, GTMaterials.Silver, 4));
        assertCasRoute(h, "processor_mv", GTItems.PROCESSOR_MV.asStack(), outputAmount, 60, 200,
                claim(GTItems.PLASTIC_CIRCUIT_BOARD.get(), 1),
                claim(GTItems.CENTRAL_PROCESSING_UNIT.get(), 1),
                claim(CustomTags.RESISTORS, 4),
                claim(CustomTags.CAPACITORS, 4),
                claim(CustomTags.TRANSISTORS, 4),
                claim(wireFine, GTMaterials.RedAlloy, 4));
        assertCasRoute(h, "processor_mv_soc", GTItems.PROCESSOR_MV.asStack(), outputAmount * 2,
                2400, 50,
                claim(GTItems.PLASTIC_CIRCUIT_BOARD.get(), 1),
                claim(GTItems.SYSTEM_ON_CHIP.get(), 1),
                claim(wireFine, GTMaterials.RedAlloy, 4),
                claim(bolt, GTMaterials.AnnealedCopper, 4));

        GTRecipe soc = requireGt(h, gtceu("circuit_assembler/processor_mv_soc"),
                GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES);
        h.assertTrue(hasCleanroomCondition(soc),
                "circuit_assembler/processor_mv_soc must keep its cleanroom condition, found "
                        + soc.conditions);
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // 4. The heat processor as the only first-MV path
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "phenolic_workshop")
    public static void theHeatProcessorIsTheOnlyFirstMvPath(GameTestHelper h) {
        GTRecipe heat = requireGt(h, HEAT_MV_RECIPE,
                ElectronicHeatRecipes.ELECTRONIC_PROCESSOR_RECIPES);
        assertInputs(h, heat,
                claim(GTItems.GOOD_CIRCUIT_BOARD.get(), 1),
                claim(plate, GTMaterials.Steel, 1),
                claim(GTItems.ELECTRONIC_CIRCUIT_LV.get(), 3),
                claim(GTItems.DIODE.get(), 2),
                claim(wireGtSingle, GTMaterials.Copper, 2));
        h.assertTrue(CoalTestRig.outputItem(heat, GTItems.ELECTRONIC_CIRCUIT_MV.get()) == 1,
                "the heat first-MV route must output exactly one good electronic circuit, found "
                        + CoalTestRig.outputItem(heat, GTItems.ELECTRONIC_CIRCUIT_MV.get()));
        h.assertTrue(heat.getInputContents(FluidRecipeCapability.CAP).isEmpty(),
                "the heat first-MV route must not consume a fluid");
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // 5. Printed phenolic PCB producers
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "phenolic_workshop")
    public static void everyPrintedPhenolicPcbProducerConsumesAPhenolicBoard(GameTestHelper h) {
        RegistryAccess access = h.getLevel().registryAccess();
        List<String> found = new ArrayList<>();
        for (Recipe<?> recipe : h.getLevel().getRecipeManager().getRecipes()) {
            if (!producesItem(recipe, GTItems.GOOD_CIRCUIT_BOARD.get(), access)) continue;
            found.add(recipe.getId().toString());
            assertConsumesPhenolicBoard(h, recipe);
        }
        Set<String> expected = new TreeSet<>(List.of(
                gtceu("shaped/good_circuit_board").toString(),
                gtceu("chemical_reactor/good_circuit_board_persulfate").toString(),
                gtceu("chemical_reactor/good_circuit_board_iron3").toString(),
                gtceu("large_chemical_reactor/good_circuit_board_persulfate").toString(),
                gtceu("large_chemical_reactor/good_circuit_board_iron3").toString()));
        h.assertTrue(new TreeSet<>(found).equals(expected),
                "The only loaded printed-phenolic-PCB producers must be the shaped craft and the"
                        + " native chemical/large-chemical etches; expected " + expected + ", found "
                        + found);

        Recipe<?> raw = loaded(h, gtceu("shaped/good_circuit_board"));
        h.assertTrue(raw instanceof ShapedRecipe,
                "gtceu:shaped/good_circuit_board must be a shaped craft, found " + raw);
        ShapedRecipe shaped = (ShapedRecipe) raw;
        ItemStack shapedResult = shaped.getResultItem(access);
        h.assertTrue(shapedResult.is(GTItems.GOOD_CIRCUIT_BOARD.get())
                        && shapedResult.getCount() == 1,
                "gtceu:shaped/good_circuit_board must output one printed phenolic PCB, found "
                        + shapedResult);
        ItemStack silverWire = ChemicalHelper.get(wireGtSingle, GTMaterials.Silver);
        int boardSlots = 0;
        int wireSlots = 0;
        for (Ingredient ingredient : shaped.getIngredients()) {
            if (ingredient.test(GTItems.PHENOLIC_BOARD.asStack())) boardSlots++;
            if (ingredient.test(silverWire)) wireSlots++;
        }
        h.assertTrue(boardSlots == 1 && wireSlots == 8,
                "The shaped printed-PCB craft must be eight silver wires around exactly one"
                        + " phenolic board, found " + boardSlots + " board slot(s) and "
                        + wireSlots + " wire slot(s)");

        assertEtch(h, GTRecipeTypes.CHEMICAL_RECIPES, "good_circuit_board_persulfate",
                GTMaterials.SodiumPersulfate.getFluid(), 200);
        assertEtch(h, GTRecipeTypes.CHEMICAL_RECIPES, "good_circuit_board_iron3",
                GTMaterials.Iron3Chloride.getFluid(), 100);
        assertEtch(h, GTRecipeTypes.LARGE_CHEMICAL_RECIPES, "good_circuit_board_persulfate",
                GTMaterials.SodiumPersulfate.getFluid(), 200);
        assertEtch(h, GTRecipeTypes.LARGE_CHEMICAL_RECIPES, "good_circuit_board_iron3",
                GTMaterials.Iron3Chloride.getFluid(), 100);
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // 6. The LV circuit assembler craft gate
    // ---------------------------------------------------------------------------------------------

    @GameTest(template = "phenolic_workshop")
    public static void theLvCircuitAssemblerCraftNeedsTwoMvCircuits(GameTestHelper h) {
        ItemStack lvAssembler = GTMachines.CIRCUIT_ASSEMBLER[GTValues.LV].asStack();
        h.assertTrue(GTMachines.CIRCUIT_ASSEMBLER[GTValues.ULV] == null,
                "GTM must not register a ULV circuit assembler; the circuit assembler map starts at LV");
        int lowest = -1;
        for (int tier = 0; tier < GTMachines.CIRCUIT_ASSEMBLER.length; tier++) {
            if (GTMachines.CIRCUIT_ASSEMBLER[tier] != null) {
                lowest = tier;
                break;
            }
        }
        h.assertTrue(lowest == GTValues.LV,
                "The registered GTM circuit assembler must start at LV, lowest tier found " + lowest);

        MachineDefinition gcym = GTRegistries.MACHINES.get(gtceu("large_circuit_assembler"));
        assertLargeCircuitAssembler(h, gcym);
        assertCircuitAssemblerExecutors(h, gcym);

        List<String> producers = producerIds(h, lvAssembler.getItem());
        h.assertTrue(producers.equals(List.of(gtceu("shaped/lv_circuit_assembler").toString())),
                "gtceu:shaped/lv_circuit_assembler must be the only loaded LV circuit assembler"
                        + " producer, found " + producers);

        RegistryAccess access = h.getLevel().registryAccess();
        Recipe<?> raw = loaded(h, gtceu("shaped/lv_circuit_assembler"));
        h.assertTrue(raw instanceof ShapedRecipe,
                "gtceu:shaped/lv_circuit_assembler must be a shaped craft, found " + raw);
        ShapedRecipe shaped = (ShapedRecipe) raw;
        ItemStack result = shaped.getResultItem(access);
        h.assertTrue(result.is(lvAssembler.getItem()) && result.getCount() == 1,
                "gtceu:shaped/lv_circuit_assembler must output one LV circuit assembler, found "
                        + result);

        Set<Item> mv = tagItems(CustomTags.MV_CIRCUITS);
        h.assertTrue(mv.size() == 3,
                "The LV circuit assembler MV slots need the bound three-item MV tag, found "
                        + describe(mv));
        List<Integer> mvSlots = pureMvSlots(shaped, mv);
        h.assertTrue(mvSlots.size() == 2,
                "The LV circuit assembler craft must require exactly two pure MV circuit slots,"
                        + " found " + mvSlots + " in " + describeIngredients(shaped));
        List<ItemStack> circuits = List.of(GTItems.ELECTRONIC_CIRCUIT_MV.asStack(),
                GTItems.INTEGRATED_CIRCUIT_MV.asStack(), GTItems.PROCESSOR_MV.asStack());
        for (int slot : mvSlots) {
            Ingredient ingredient = shaped.getIngredients().get(slot);
            for (ItemStack circuit : circuits) {
                h.assertTrue(ingredient.test(circuit),
                        "MV slot " + slot + " must accept " + itemId(circuit.getItem()));
            }
            h.assertFalse(ingredient.test(GTItems.ELECTRONIC_CIRCUIT_LV.asStack()),
                    "MV slot " + slot + " must reject an LV circuit");
            h.assertFalse(ingredient.test(GTItems.INTEGRATED_CIRCUIT_HV.asStack()),
                    "MV slot " + slot + " must reject an HV circuit");
        }

        TransientCraftingContainer grid = grid();
        for (int slot = 0; slot < shaped.getIngredients().size(); slot++) {
            if (mvSlots.contains(slot)) continue;
            ItemStack[] candidates = shaped.getIngredients().get(slot).getItems();
            h.assertFalse(candidates.length == 0,
                    "Non-circuit slot " + slot + " of the LV circuit assembler craft has no candidate");
            grid.setItem(slot, candidates[0].copyWithCount(1));
        }
        assertLvCraft(h, shaped, grid, mvSlots, circuits.get(0), circuits.get(1));
        assertLvCraft(h, shaped, grid, mvSlots, circuits.get(2), circuits.get(0));
        assertLvCraftRejected(h, shaped, grid, mvSlots, 0,
                GTItems.ELECTRONIC_CIRCUIT_LV.asStack(), circuits.get(1));
        assertLvCraftRejected(h, shaped, grid, mvSlots, 1,
                GTItems.ELECTRONIC_CIRCUIT_LV.asStack(), circuits.get(0));
        assertLvCraftRejected(h, shaped, grid, mvSlots, 0,
                GTItems.INTEGRATED_CIRCUIT_HV.asStack(), circuits.get(2));

        for (CraftingRecipe crafting : h.getLevel().getRecipeManager()
                .getAllRecipesFor(RecipeType.CRAFTING)) {
            if (!crafting.getResultItem(access).is(lvAssembler.getItem())) continue;
            h.assertTrue(crafting instanceof ShapedRecipe,
                    "A non-shaped LV circuit assembler producer is not allowed: " + crafting.getId());
            List<Integer> slots = pureMvSlots((ShapedRecipe) crafting, mv);
            h.assertTrue(slots.size() >= 2,
                    "Every LV circuit assembler craft must require at least two independent pure"
                            + " MV tag slots, found " + slots + " in " + crafting.getId());
        }
        h.succeed();
    }

    // ---------------------------------------------------------------------------------------------
    // Shared contract helpers
    // ---------------------------------------------------------------------------------------------

    private static void assertCasRoute(GameTestHelper h, String base, ItemStack output,
                                       int outputCount, int eut, int duration, Claim... inputs) {
        h.assertTrue(output.is(CustomTags.MV_CIRCUITS),
                "The expected output of " + base + " must be in #gtceu:circuits/mv");
        for (boolean soldered : new boolean[] { false, true }) {
            ResourceLocation id = gtceu("circuit_assembler/" + base
                    + (soldered ? "_soldering_alloy" : ""));
            String label = id.toString();
            GTRecipe recipe = requireGt(h, id, GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES);
            assertInputs(h, recipe, inputs);
            h.assertTrue(recipe.duration == duration
                            && recipe.getInputEUt().getTotalEU() == eut,
                    label + " must declare " + duration + " ticks at " + eut + " EU/t, found "
                            + recipe.duration + " ticks at " + recipe.getInputEUt().getTotalEU());
            h.assertTrue(CoalTestRig.outputItem(recipe, output.getItem()) == outputCount,
                    label + " must output " + outputCount + " x " + itemId(output.getItem())
                            + ", found " + CoalTestRig.outputItem(recipe, output.getItem()));

            List<Content> fluids = recipe.getInputContents(FluidRecipeCapability.CAP);
            h.assertTrue(fluids.size() == 1,
                    label + " must declare exactly one one-shot solder fluid, found " + fluids);
            int tin = CoalTestRig.inputFluid(recipe, GTMaterials.Tin.getFluid());
            int solder = CoalTestRig.inputFluid(recipe, GTMaterials.SolderingAlloy.getFluid());
            if (soldered) {
                h.assertTrue(solder == SOLDER_MB && tin == 0,
                        label + " must use " + SOLDER_MB + " mB soldering alloy and no tin, found "
                                + solder + " mB solder and " + tin + " mB tin");
            } else {
                h.assertTrue(tin == TIN_MB && solder == 0,
                        label + " must use " + TIN_MB + " mB molten tin and no soldering alloy,"
                                + " found " + tin + " mB tin and " + solder + " mB solder");
            }
        }
    }

    private static void assertEtch(GameTestHelper h, GTRecipeType type, String base, Fluid etchant,
                                   int etchantMb) {
        ResourceLocation id = gtceu(type.registryName.getPath() + "/" + base);
        GTRecipe recipe = requireGt(h, id, type);
        assertInputs(h, recipe,
                claim(GTItems.PHENOLIC_BOARD.get(), 1),
                claim(foil, GTMaterials.Silver, 4));
        h.assertTrue(CoalTestRig.inputFluid(recipe, etchant) == etchantMb,
                id + " must consume " + etchantMb + " mB " + etchant + ", found "
                        + CoalTestRig.inputFluid(recipe, etchant));
        h.assertTrue(CoalTestRig.outputItem(recipe, GTItems.GOOD_CIRCUIT_BOARD.get()) == 1,
                id + " must output one printed phenolic PCB");
        h.assertTrue(recipe.duration == 300 && recipe.getInputEUt().getTotalEU() == 30,
                id + " must run 300 ticks at 30 EU/t");
    }

    /**
     * A printed-PCB producer must carry one required phenolic board: the only candidate is
     * {@code GTItems.PHENOLIC_BOARD}, at least one is counted, and a GT input must be consumed
     * (chance above zero; zero is a non-consumed catalyst). Optional alternatives and catalysts
     * never satisfy the gate.
     */
    private static void assertConsumesPhenolicBoard(GameTestHelper h, Recipe<?> recipe) {
        Set<Item> board = Set.of(GTItems.PHENOLIC_BOARD.get());
        boolean required = false;
        if (recipe instanceof GTRecipe gt) {
            for (Content content : gt.getInputContents(ItemRecipeCapability.CAP)) {
                Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
                if (ingredient != null && candidateItems(ingredient).equals(board)
                        && amountOf(ingredient) >= 1 && content.chance > 0) {
                    required = true;
                }
            }
        } else {
            for (Ingredient ingredient : recipe.getIngredients()) {
                if (!ingredient.isEmpty() && candidateItems(ingredient).equals(board)
                        && amountOf(ingredient) >= 1) {
                    required = true;
                }
            }
        }
        h.assertTrue(required, recipe.getId() + " must consume a required, single-candidate"
                + " GTItems.PHENOLIC_BOARD input; optional alternatives and zero-chance catalysts"
                + " do not prove the board gate");
    }

    private static void assertLvCraft(GameTestHelper h, ShapedRecipe shaped,
                                      TransientCraftingContainer grid, List<Integer> mvSlots,
                                      ItemStack first, ItemStack second) {
        grid.setItem(mvSlots.get(0), first.copy());
        grid.setItem(mvSlots.get(1), second.copy());
        h.assertTrue(shaped.matches(grid, h.getLevel()),
                "The laid-out LV circuit assembler grid must match with MV slot "
                        + mvSlots.get(0) + "=" + itemId(first.getItem()) + " and slot "
                        + mvSlots.get(1) + "=" + itemId(second.getItem()));
        ItemStack assembled = shaped.assemble(grid, h.getLevel().registryAccess());
        ItemStack expected = GTMachines.CIRCUIT_ASSEMBLER[GTValues.LV].asStack();
        h.assertTrue(assembled.is(expected.getItem()) && assembled.getCount() == 1,
                "The matched LV circuit assembler craft must assemble one "
                        + itemId(expected.getItem()) + ", found " + assembled);
    }

    private static void assertLvCraftRejected(GameTestHelper h, ShapedRecipe shaped,
                                              TransientCraftingContainer grid, List<Integer> mvSlots,
                                              int index, ItemStack replacement, ItemStack other) {
        grid.setItem(mvSlots.get(1 - index), other.copy());
        grid.setItem(mvSlots.get(index), replacement.copy());
        h.assertFalse(shaped.matches(grid, h.getLevel()),
                "MV slot " + mvSlots.get(index) + " must reject "
                        + itemId(replacement.getItem()) + " instead of an MV circuit");
    }

    /** Slots whose complete candidate set is exactly the MV circuit tag, never a superset. */
    private static List<Integer> pureMvSlots(ShapedRecipe shaped, Set<Item> mv) {
        List<Integer> slots = new ArrayList<>();
        for (int slot = 0; slot < shaped.getIngredients().size(); slot++) {
            if (candidateItems(shaped.getIngredients().get(slot)).equals(mv)) slots.add(slot);
        }
        return slots;
    }

    /**
     * The optional GCYM large circuit assembler is keyed off its registered controller: when the
     * controller exists its real shaped craft must be loaded and must demand the IV circuit
     * assembler and two IV circuit slots. When it is absent no orphan craft may stay loaded.
     */
    private static void assertLargeCircuitAssembler(GameTestHelper h, MachineDefinition gcym) {
        ResourceLocation craftId = gtceu("shaped/large_circuit_assembler");
        Recipe<?> raw = loaded(h, craftId);
        if (gcym == null) {
            h.assertTrue(raw == null, "An unregistered GCYM controller must not leave a loaded"
                    + " craft " + craftId + ", found " + raw);
            return;
        }
        h.assertTrue(raw instanceof ShapedRecipe,
                "The registered GCYM large circuit assembler needs its real shaped craft " + craftId
                        + ", found " + raw);
        ShapedRecipe shaped = (ShapedRecipe) raw;
        RegistryAccess access = h.getLevel().registryAccess();
        ItemStack result = shaped.getResultItem(access);
        h.assertTrue(result.is(gcym.asStack().getItem()) && result.getCount() == 1,
                craftId + " must output one registered GCYM large circuit assembler, found " + result);
        List<String> producers = producerIds(h, gcym.asStack().getItem());
        h.assertTrue(producers.equals(List.of(craftId.toString())),
                "The GCYM large circuit assembler must have no unexplained producer, found "
                        + producers);

        ItemStack ivAssembler = GTMachines.CIRCUIT_ASSEMBLER[GTValues.IV].asStack();
        Set<Item> ivCircuits = tagItems(CustomTags.IV_CIRCUITS);
        h.assertFalse(ivCircuits.isEmpty(), "The IV circuit tag must be bound");
        int machineSlots = 0;
        int ivSlots = 0;
        for (int slot = 0; slot < shaped.getIngredients().size(); slot++) {
            Ingredient ingredient = shaped.getIngredients().get(slot);
            Set<Item> candidates = candidateItems(ingredient);
            if (candidates.equals(Set.of(ivAssembler.getItem()))) machineSlots++;
            if (candidates.equals(ivCircuits)) ivSlots++;
            for (int tier = 0; tier < GTValues.IV; tier++) {
                MachineDefinition lower = GTMachines.CIRCUIT_ASSEMBLER[tier];
                h.assertFalse(lower != null && candidates.contains(lower.getItem()),
                        "The GCYM large circuit assembler craft must not accept the cheaper tier-"
                                + tier + " circuit assembler core in slot " + slot);
            }
        }
        h.assertTrue(machineSlots == 1, "The GCYM large circuit assembler craft must need exactly"
                + " the GTM IV circuit assembler, found " + machineSlots + " pure IV machine slots");
        h.assertTrue(ivSlots == 2, "The GCYM large circuit assembler craft must need two IV circuit"
                + " slots, found " + ivSlots);
    }

    /**
     * Every registered executor of the circuit assembler recipe map must be an audited native GTM
     * circuit assembler of its own tier, or the validated GCYM large circuit assembler. Anything
     * else fails instead of being skipped as a multiblock or approved by tier alone.
     */
    private static void assertCircuitAssemblerExecutors(GameTestHelper h, MachineDefinition gcym) {
        for (MachineDefinition definition : GTRegistries.MACHINES) {
            GTRecipeType[] types = definition.getRecipeTypes();
            if (types == null
                    || !Arrays.asList(types).contains(GTRecipeTypes.CIRCUIT_ASSEMBLER_RECIPES)) {
                continue;
            }
            if (definition == gcym) continue;
            int tier = definition.getTier();
            h.assertTrue(tier >= 0 && tier < GTMachines.CIRCUIT_ASSEMBLER.length
                            && GTMachines.CIRCUIT_ASSEMBLER[tier] == definition,
                    "Unexpected executor of the circuit assembler recipe map: " + definition.getId()
                            + " (tier " + tier + "); only the audited GTMachines.CIRCUIT_ASSEMBLER"
                            + " tiers and the validated GCYM large circuit assembler may run it");
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Recipe-manager readers
    // ---------------------------------------------------------------------------------------------

    /** Every loaded crafting or GT recipe that outputs the item, read from the recipe manager. */
    private static List<String> producerIds(GameTestHelper h, Item item) {
        RegistryAccess access = h.getLevel().registryAccess();
        List<String> producers = new ArrayList<>();
        for (Recipe<?> recipe : h.getLevel().getRecipeManager().getRecipes()) {
            if (producesItem(recipe, item, access)) producers.add(recipe.getId().toString());
        }
        producers.sort(String::compareTo);
        return producers;
    }

    private static List<String> mvProducerIds(GameTestHelper h) {
        List<String> producers = new ArrayList<>();
        RegistryAccess access = h.getLevel().registryAccess();
        for (Recipe<?> recipe : h.getLevel().getRecipeManager().getRecipes()) {
            if (mvOutput(recipe, access) != null) producers.add(recipe.getId().toString());
        }
        producers.sort(String::compareTo);
        return producers;
    }

    /**
     * The first MV circuit item this loaded recipe can produce. GT recipes are read from their
     * item-capability contents so chanced and alternative outputs are both visible; every other
     * recipe goes through the real {@code getResultItem} registry lookup.
     */
    private static ItemStack mvOutput(Recipe<?> recipe, RegistryAccess access) {
        if (recipe instanceof GTRecipe gt) {
            ItemStack output = firstMv(gt.getOutputContents(ItemRecipeCapability.CAP));
            return output != null ? output
                    : firstMv(gt.getTickOutputContents(ItemRecipeCapability.CAP));
        }
        ItemStack result = recipe.getResultItem(access);
        return result.is(CustomTags.MV_CIRCUITS) ? result : null;
    }

    private static ItemStack firstMv(List<Content> contents) {
        for (Content content : contents) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null) continue;
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(CustomTags.MV_CIRCUITS)) return stack;
            }
        }
        return null;
    }

    private static boolean producesItem(Recipe<?> recipe, Item item, RegistryAccess access) {
        if (recipe instanceof GTRecipe gt) {
            return outputsItem(gt.getOutputContents(ItemRecipeCapability.CAP), item)
                    || outputsItem(gt.getTickOutputContents(ItemRecipeCapability.CAP), item);
        }
        return recipe.getResultItem(access).is(item);
    }

    private static boolean outputsItem(List<Content> contents, Item item) {
        for (Content content : contents) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null) continue;
            for (ItemStack stack : ingredient.getItems()) {
                if (stack.is(item)) return true;
            }
        }
        return false;
    }

    private static boolean hasCleanroomCondition(GTRecipe recipe) {
        return recipe.conditions.stream()
                .anyMatch(condition -> condition.getClass().getSimpleName().contains("Cleanroom"));
    }

    private static GTRecipe requireGt(GameTestHelper h, ResourceLocation id, GTRecipeType type) {
        Recipe<?> raw = loaded(h, id);
        h.assertTrue(raw instanceof GTRecipe, "Missing loaded GT recipe " + id + ", found " + raw);
        GTRecipe recipe = (GTRecipe) raw;
        h.assertTrue(recipe.getType() == type, id + " must use " + type.registryName + ", found "
                + recipe.getType().registryName);
        return recipe;
    }

    private static Recipe<?> loaded(GameTestHelper h, ResourceLocation id) {
        return h.getLevel().getRecipeManager().byKey(id).orElse(null);
    }

    // ---------------------------------------------------------------------------------------------
    // Typed input claims
    // ---------------------------------------------------------------------------------------------

    private record Claim(Set<Item> candidates, int amount) {

        @Override
        public String toString() {
            return amount + " x " + describe(candidates);
        }
    }

    private static Claim claim(Item item, int amount) {
        return new Claim(Set.of(item), amount);
    }

    private static Claim claim(TagKey<Item> tag, int amount) {
        return new Claim(tagItems(tag), amount);
    }

    private static Claim claim(TagPrefix prefix, Material material, int amount) {
        TagKey<Item> tag = ChemicalHelper.getTag(prefix, material);
        if (tag != null) return new Claim(tagItems(tag), amount);
        ItemStack stack = ChemicalHelper.get(prefix, material);
        if (stack.isEmpty()) {
            throw new IllegalStateException("GTM does not register " + prefix + " x "
                    + material.getName());
        }
        return new Claim(Set.of(stack.getItem()), amount);
    }

    /**
     * Matches every claim against a distinct item input whose complete candidate set and declared
     * amount equal the claim, so an item id alone never proves an ingredient.
     */
    private static void assertInputs(GameTestHelper h, GTRecipe recipe, Claim... claims) {
        List<Content> contents = recipe.getInputContents(ItemRecipeCapability.CAP);
        h.assertTrue(contents.size() == claims.length,
                recipe.getId() + " must declare exactly " + claims.length + " item inputs, found "
                        + describeInputs(recipe));
        boolean[] matched = new boolean[contents.size()];
        for (Claim claim : claims) {
            h.assertFalse(claim.candidates().isEmpty(),
                    recipe.getId() + " claim " + claim + " resolved to an empty candidate set");
            int index = -1;
            for (int i = 0; i < contents.size() && index < 0; i++) {
                if (matched[i]) continue;
                Ingredient ingredient = ItemRecipeCapability.CAP.of(contents.get(i).getContent());
                if (ingredient == null
                        || !candidateItems(ingredient).equals(claim.candidates())) {
                    continue;
                }
                int amount = amountOf(ingredient);
                h.assertTrue(amount == claim.amount(),
                        recipe.getId() + " must declare " + claim.amount() + " x "
                                + describe(claim.candidates()) + ", found " + amount);
                index = i;
            }
            h.assertTrue(index >= 0, recipe.getId() + " is missing the typed input " + claim
                    + ", found " + describeInputs(recipe));
            matched[index] = true;
        }
    }

    private static Set<Item> candidateItems(Ingredient ingredient) {
        Set<Item> items = new HashSet<>();
        for (ItemStack stack : ingredient.getItems()) {
            if (!stack.isEmpty()) items.add(stack.getItem());
        }
        return items;
    }

    private static int amountOf(Ingredient ingredient) {
        if (ingredient instanceof SizedIngredient sized) return sized.getAmount();
        ItemStack[] stacks = ingredient.getItems();
        return stacks.length == 0 ? 0 : stacks[0].getCount();
    }

    private static String describeInputs(GTRecipe recipe) {
        List<String> inputs = new ArrayList<>();
        for (Content content : recipe.getInputContents(ItemRecipeCapability.CAP)) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
            if (ingredient == null) {
                inputs.add(String.valueOf(content.getContent()));
            } else {
                inputs.add(amountOf(ingredient) + " x " + describe(candidateItems(ingredient)));
            }
        }
        return inputs.toString();
    }

    private static String describeIngredients(ShapedRecipe recipe) {
        List<String> slots = new ArrayList<>();
        for (int slot = 0; slot < recipe.getIngredients().size(); slot++) {
            slots.add(slot + ":" + describe(candidateItems(recipe.getIngredients().get(slot))));
        }
        return slots.toString();
    }

    private static String describe(Set<Item> items) {
        List<String> ids = new ArrayList<>();
        for (Item item : items) ids.add(itemId(item));
        ids.sort(String::compareTo);
        return ids.toString();
    }

    // ---------------------------------------------------------------------------------------------
    // Small utilities
    // ---------------------------------------------------------------------------------------------

    private static List<ResourceLocation> documentedMvProducers() {
        List<ResourceLocation> ids = new ArrayList<>();
        for (String base : CAS_BASES) {
            ids.add(gtceu("circuit_assembler/" + base));
            ids.add(gtceu("circuit_assembler/" + base + "_soldering_alloy"));
        }
        ids.add(HEAT_MV_RECIPE);
        return List.copyOf(ids);
    }

    private static Set<Item> tagItems(TagKey<Item> tag) {
        Set<Item> items = new HashSet<>();
        for (Item item : ForgeRegistries.ITEMS.tags().getTag(tag)) items.add(item);
        return Set.copyOf(items);
    }

    private static String itemId(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null) throw new IllegalArgumentException("Unregistered item " + item);
        return id.toString();
    }

    private static TransientCraftingContainer grid() {
        return new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(Player player, int slot) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player player) {
                return true;
            }
        }, 3, 3);
    }

    private static ResourceLocation gtceu(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }
}
