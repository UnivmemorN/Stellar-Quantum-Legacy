package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.steam.SimpleSteamMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.VulcanizingPresses;
import dev.stellarquantum.steam.VulcanizingRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Acceptance tests for the two ported GTSteam 1.9 steam vulcanizing presses.
 *
 * <p>The latex material arrives with the rubber work order as {@code
 * stellar_quantum_steam:latex_dust}; the recipe and machine tests read it through the item
 * registry so this class does not depend on that work order's Java types.  Run them after the
 * latex work order is merged.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VulcanizingPressTest {
    private static final int STEAM_SUPPLY = 8000;
    /** 200 base ticks at 7 EU/t: 400*7 on low pressure or 200*14 on high pressure. */
    private static final int STEAM_PER_RECIPE = 2800;

    private VulcanizingPressTest() {}

    @GameTest(template = "lignite_stone_sample")
    public static void registersBothSteamVulcanizingPresses(GameTestHelper helper) {
        helper.assertTrue(VulcanizingPresses.DEFINITIONS.size() == 2,
                "Expected exactly two steam vulcanizing presses");
        String[] paths = {"bronze_vulcanizing_press", "steel_vulcanizing_press"};
        for (int index = 0; index < paths.length; index++) {
            boolean highPressure = index == 1;
            MachineDefinition definition = VulcanizingPresses.DEFINITIONS.get(index);
            ResourceLocation definitionId = id(paths[index]);
            helper.assertTrue(definition.getId().equals(definitionId),
                    "Unexpected definition id " + definition.getId());
            helper.assertTrue(GTRegistries.MACHINES.get(definitionId) == definition,
                    definitionId + " must be in GTM's machine registry");
            helper.assertTrue(!definition.asStack().isEmpty(), definitionId + " has no item form");
            helper.assertTrue(definition.getTier() == (highPressure ? GTValues.LV : GTValues.ULV),
                    definitionId + " has tier " + definition.getTier());

            BlockPos pos = new BlockPos(index * 2, 1, 0);
            helper.setBlock(pos, definition.getBlock());
            MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
            helper.assertTrue(machine instanceof SimpleSteamMachine,
                    definitionId + " must be a GTM SimpleSteamMachine");
            SimpleSteamMachine press = (SimpleSteamMachine) machine;
            helper.assertTrue(press.getDefinition() == definition, "Unexpected machine at " + pos);
            helper.assertTrue(press.isHighPressure == highPressure,
                    definitionId + " high pressure flag is " + press.isHighPressure);
            helper.assertTrue(press.getTier() == (highPressure ? 1 : 0),
                    definitionId + " steam tier is " + press.getTier());
            helper.assertTrue(press.getRecipeType() == VulcanizingRecipes.VULCANIZING_RECIPES,
                    definitionId + " must use the vulcanizing press recipe type");
            helper.assertTrue(press.importItems.getSlots() == 4,
                    definitionId + " must have four input slots, found " + press.importItems.getSlots());
            helper.assertTrue(press.exportItems.getSlots() == 1,
                    definitionId + " must have one output slot, found " + press.exportItems.getSlots());
            helper.assertTrue(press.steamTank.getTankCapacity(0) == 16000,
                    definitionId + " steam tank is " + press.steamTank.getTankCapacity(0));
        }

        helper.assertTrue(VulcanizingRecipes.VULCANIZING_RECIPES.getMaxInputs(ItemRecipeCapability.CAP) == 4 &&
                        VulcanizingRecipes.VULCANIZING_RECIPES.getMaxOutputs(ItemRecipeCapability.CAP) == 1 &&
                        VulcanizingRecipes.VULCANIZING_RECIPES.getMaxInputs(FluidRecipeCapability.CAP) == 0 &&
                        VulcanizingRecipes.VULCANIZING_RECIPES.getMaxOutputs(FluidRecipeCapability.CAP) == 0,
                "The source press is four item inputs, one item output and no process fluid");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void showsEachPressDescriptionOnce(GameTestHelper helper) {
        for (MachineDefinition definition : VulcanizingPresses.DEFINITIONS) {
            String key = "stellar_quantum_steam.machine." + definition.getId().getPath() + ".tooltip";
            String description = Component.translatable(key).getString();
            helper.assertFalse(description.equals(key), "Missing translation " + key);
            for (TooltipFlag flag : new TooltipFlag[] {TooltipFlag.NORMAL, TooltipFlag.ADVANCED}) {
                long count = definition.asStack().getTooltipLines(null, flag).stream()
                        .map(Component::getString)
                        .filter(description::equals)
                        .count();
                helper.assertTrue(count == 1, "Expected one " + definition.getId() + " description with " + flag
                        + ", found " + count);
            }
            String blockKey = "block.stellar_quantum_steam." + definition.getId().getPath();
            helper.assertFalse(Component.translatable(blockKey).getString().equals(blockKey),
                    "Missing translation " + blockKey);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsBothSteamVulcanizingPresses(GameTestHelper helper) {
        ItemStack bronzePress = VulcanizingPresses.BRONZE.asStack();

        var bronze = grid();
        fill(bronze,
                ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron),
                ChemicalHelper.get(TagPrefix.springSmall, GTMaterials.Iron),
                new ItemStack(Blocks.GLASS),
                new ItemStack(Blocks.PISTON),
                GTBlocks.BRONZE_BRICKS_HULL.asStack(),
                new ItemStack(Blocks.PISTON),
                ChemicalHelper.get(TagPrefix.pipeNormalFluid, GTMaterials.Bronze),
                ChemicalHelper.get(TagPrefix.pipeNormalFluid, GTMaterials.Bronze),
                ChemicalHelper.get(TagPrefix.pipeNormalFluid, GTMaterials.Bronze));
        assertCraft(helper, bronze, "bronze_vulcanizing_press", bronzePress);

        var steel = grid();
        fill(steel,
                ChemicalHelper.get(TagPrefix.springSmall, GTMaterials.WroughtIron),
                ChemicalHelper.get(TagPrefix.gearSmall, GTMaterials.Steel),
                ChemicalHelper.get(TagPrefix.springSmall, GTMaterials.WroughtIron),
                ChemicalHelper.get(TagPrefix.plate, GTMaterials.Steel),
                bronzePress,
                ChemicalHelper.get(TagPrefix.plate, GTMaterials.Steel),
                ChemicalHelper.get(TagPrefix.pipeNormalFluid, GTMaterials.TinAlloy),
                ChemicalHelper.get(TagPrefix.pipeNormalFluid, GTMaterials.TinAlloy),
                ChemicalHelper.get(TagPrefix.pipeNormalFluid, GTMaterials.TinAlloy));
        assertCraft(helper, steel, "steel_vulcanizing_press", VulcanizingPresses.STEEL.asStack());
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void loadsTwelveLatexVulcanizingRecipes(GameTestHelper helper) {
        Material latex = latexMaterial(helper);
        Item latexDust = latexItem(helper);
        Item sulfurDust = gtItem("sulfur_dust");
        List<ResourceLocation> seen = new ArrayList<>();
        for (Material catalyst : VulcanizingRecipes.catalysts()) {
            for (VulcanizingRecipes.Form form : VulcanizingRecipes.Form.values()) {
                ResourceLocation recipeId = VulcanizingRecipes.latexRecipeId(latex, form, catalyst);
                var loaded = helper.getLevel().getRecipeManager().byKey(recipeId).orElse(null);
                helper.assertTrue(loaded instanceof GTRecipe recipe &&
                                recipe.getType() == VulcanizingRecipes.VULCANIZING_RECIPES,
                        "Missing native vulcanizing recipe " + recipeId);
                assertLatexRecipe(helper, (GTRecipe) loaded, recipeId, catalyst, form, latexDust, sulfurDust);
                seen.add(recipeId);
            }
        }
        helper.assertTrue(seen.size() == 12, "Expected twelve source latex recipes, built " + seen.size());
        helper.assertTrue(helper.getLevel().getRecipeManager()
                        .getAllRecipesFor(VulcanizingRecipes.VULCANIZING_RECIPES).size() == 12,
                "The vulcanizing press type must load exactly the twelve latex recipes");
        helper.succeed();
    }

    @GameTest(template = "lignite_stone_sample", timeoutTicks = 900)
    public static void bronzePressVulcanizesLatexDustIntoRubberIngots(GameTestHelper helper) {
        Material latex = latexMaterial(helper);
        SimpleSteamMachine press = place(helper, new BlockPos(0, 1, 0), VulcanizingPresses.BRONZE);
        ItemStack latexDust = new ItemStack(latexItem(helper), 4);
        ItemStack sulfur = new ItemStack(gtItem("sulfur_dust"));
        ItemStack catalyst = new ItemStack(gtItem("zincite_dust"));
        ItemStack mold = VulcanizingRecipes.Form.INGOT.mold();
        Item ingot = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Rubber).getItem();
        ResourceLocation recipeId = VulcanizingRecipes.latexRecipeId(latex,
                VulcanizingRecipes.Form.INGOT, GTMaterials.Zincite);

        var logic = press.getRecipeLogic();
        long[] start = new long[1];
        helper.startSequence()
                .thenExecute(() -> load(helper, press, latexDust, sulfur, catalyst, mold))
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the bronze press to start"))
                .thenExecute(() -> {
                    GTRecipe recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && recipe.id.equals(recipeId),
                            "Unexpected bronze press recipe " + (recipe == null ? null : recipe.id));
                    helper.assertTrue(logic.getProgress() == 0, "Expected the first working tick");
                    start[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(count(press.exportItems, ingot) == 4,
                        "Waiting for four vulcanized rubber ingots"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 400,
                            "The low pressure press must take 400 ticks, found "
                                    + (helper.getLevel().getGameTime() - start[0]));
                    assertOneRecipeConsumed(helper, press, latexDust, sulfur, catalyst, mold);
                    helper.assertTrue(press.steamTank.getFluidInTank(0).getAmount() ==
                                    STEAM_SUPPLY - STEAM_PER_RECIPE,
                            "Expected " + STEAM_PER_RECIPE + " mB steam, stored "
                                    + press.steamTank.getFluidInTank(0).getAmount());
                })
                .thenSucceed();
    }

    @GameTest(template = "lignite_stone_sample", timeoutTicks = 600)
    public static void steelPressVulcanizesLatexDustIntoRubberRings(GameTestHelper helper) {
        Material latex = latexMaterial(helper);
        SimpleSteamMachine press = place(helper, new BlockPos(0, 1, 0), VulcanizingPresses.STEEL);
        ItemStack latexDust = new ItemStack(latexItem(helper), 4);
        ItemStack sulfur = new ItemStack(gtItem("sulfur_dust"));
        ItemStack catalyst = new ItemStack(gtItem("magnesia_dust"));
        ItemStack mold = VulcanizingRecipes.Form.RING.mold();
        Item ring = ChemicalHelper.get(TagPrefix.ring, GTMaterials.Rubber).getItem();
        ResourceLocation recipeId = VulcanizingRecipes.latexRecipeId(latex,
                VulcanizingRecipes.Form.RING, GTMaterials.Magnesia);

        var logic = press.getRecipeLogic();
        long[] start = new long[1];
        helper.startSequence()
                .thenExecute(() -> load(helper, press, latexDust, sulfur, catalyst, mold))
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the steel press to start"))
                .thenExecute(() -> {
                    GTRecipe recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && recipe.id.equals(recipeId),
                            "Unexpected steel press recipe " + (recipe == null ? null : recipe.id));
                    helper.assertTrue(logic.getProgress() == 0, "Expected the first working tick");
                    start[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(count(press.exportItems, ring) == 16,
                        "Waiting for sixteen vulcanized rubber rings"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == 200,
                            "The high pressure press must take 200 ticks, found "
                                    + (helper.getLevel().getGameTime() - start[0]));
                    assertOneRecipeConsumed(helper, press, latexDust, sulfur, catalyst, mold);
                    helper.assertTrue(press.steamTank.getFluidInTank(0).getAmount() ==
                                    STEAM_SUPPLY - STEAM_PER_RECIPE,
                            "Expected " + STEAM_PER_RECIPE + " mB steam, stored "
                                    + press.steamTank.getFluidInTank(0).getAmount());
                })
                .thenSucceed();
    }

    @GameTest(template = "lignite_stone_sample", timeoutTicks = 400)
    public static void refusesIncompleteInputsWithoutConsumingAnything(GameTestHelper helper) {
        ItemStack latexDust = new ItemStack(latexItem(helper), 4);
        ItemStack sulfur = new ItemStack(gtItem("sulfur_dust"));
        ItemStack catalyst = new ItemStack(gtItem("zincite_dust"));
        ItemStack mold = VulcanizingRecipes.Form.INGOT.mold();

        // One machine per missing ingredient, so no machine can fall back to another recipe.
        SimpleSteamMachine missingSulfur = place(helper, new BlockPos(0, 1, 0), VulcanizingPresses.BRONZE);
        SimpleSteamMachine missingCatalyst = place(helper, new BlockPos(2, 1, 0), VulcanizingPresses.BRONZE);
        SimpleSteamMachine missingMold = place(helper, new BlockPos(4, 1, 0), VulcanizingPresses.BRONZE);
        List<ItemStack> withoutSulfur = new ArrayList<>();
        List<ItemStack> withoutCatalyst = new ArrayList<>();
        List<ItemStack> withoutMold = new ArrayList<>();

        helper.startSequence()
                .thenExecute(() -> {
                    withoutSulfur.addAll(insert(helper, missingSulfur, latexDust, catalyst, mold));
                    withoutCatalyst.addAll(insert(helper, missingCatalyst, latexDust, sulfur, mold));
                    withoutMold.addAll(insert(helper, missingMold, latexDust, sulfur, catalyst));
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    assertIdle(helper, missingSulfur, withoutSulfur);
                    assertIdle(helper, missingCatalyst, withoutCatalyst);
                    assertIdle(helper, missingMold, withoutMold);
                })
                .thenSucceed();
    }

    private static void assertLatexRecipe(GameTestHelper helper, GTRecipe recipe, ResourceLocation recipeId,
                                          Material catalyst, VulcanizingRecipes.Form form, Item latexDust,
                                          Item sulfurDust) {
        helper.assertTrue(recipe.duration == VulcanizingRecipes.BASE_DURATION,
                recipeId + " must save the 200 tick base duration, found " + recipe.duration);
        helper.assertTrue(recipe.getInputEUt().getTotalEU() == VulcanizingRecipes.BASE_EUT,
                recipeId + " must save " + VulcanizingRecipes.BASE_EUT + " EU/t, found "
                        + recipe.getInputEUt().getTotalEU());
        helper.assertTrue(RecipeHelper.getInputContents(recipe, FluidRecipeCapability.CAP).isEmpty() &&
                        RecipeHelper.getOutputContents(recipe, FluidRecipeCapability.CAP).isEmpty(),
                recipeId + " must not use a process fluid");

        var inputs = recipe.getInputContents(ItemRecipeCapability.CAP);
        helper.assertTrue(inputs.size() == 4, recipeId + " must have four item inputs, found " + inputs.size());
        ItemStack catalystDust = ChemicalHelper.get(TagPrefix.dust, catalyst);
        ItemStack mold = form.mold();
        boolean latexSeen = false;
        boolean sulfurSeen = false;
        boolean catalystSeen = false;
        boolean moldSeen = false;
        for (var content : inputs) {
            Ingredient ingredient = ItemRecipeCapability.CAP.of(content.content);
            ItemStack first = firstStack(ingredient);
            helper.assertFalse(first.isEmpty(), recipeId + " has an empty item input");
            if (content.chance == 0) {
                if (ingredient.test(catalystDust)) {
                    helper.assertFalse(catalystSeen, recipeId + " repeats its catalyst");
                    catalystSeen = true;
                } else if (ingredient.test(mold)) {
                    helper.assertFalse(moldSeen, recipeId + " repeats its extruder mold");
                    moldSeen = true;
                } else {
                    helper.assertTrue(false, recipeId + " has an unexpected not-consumed input " + first);
                }
                helper.assertTrue(first.getCount() == 1,
                        recipeId + " not-consumed inputs keep the source count of one, found " + first);
            } else if (ingredient.test(new ItemStack(latexDust))) {
                helper.assertFalse(latexSeen, recipeId + " repeats its latex dust input");
                latexSeen = true;
                helper.assertTrue(first.getCount() == 4,
                        recipeId + " must consume four latex dust, found " + first.getCount());
            } else if (ingredient.test(new ItemStack(sulfurDust))) {
                helper.assertFalse(sulfurSeen, recipeId + " repeats its sulfur input");
                sulfurSeen = true;
                helper.assertTrue(first.getCount() == 1,
                        recipeId + " must consume one sulfur dust, found " + first.getCount());
            } else {
                helper.assertTrue(false, recipeId + " has an unexpected consumed input " + first);
            }
        }
        helper.assertTrue(latexSeen && sulfurSeen && catalystSeen && moldSeen,
                recipeId + " must consume latex dust and sulfur and keep the catalyst and extruder mold");

        var outputs = recipe.getOutputContents(ItemRecipeCapability.CAP);
        helper.assertTrue(outputs.size() == 1, recipeId + " must have one item output, found " + outputs.size());
        ItemStack product = firstStack(ItemRecipeCapability.CAP.of(outputs.get(0).content));
        ItemStack expected = ChemicalHelper.get(form.prefix, GTMaterials.Rubber, form.amount);
        helper.assertTrue(product.is(expected.getItem()) && product.getCount() == form.amount,
                recipeId + " must produce " + expected + ", found " + product);
    }

    private static void assertOneRecipeConsumed(GameTestHelper helper, SimpleSteamMachine press,
                                                ItemStack latexDust, ItemStack sulfur,
                                                ItemStack catalyst, ItemStack mold) {
        helper.assertTrue(count(press.importItems, latexDust.getItem()) == 0,
                "The press must consume its four latex dust");
        helper.assertTrue(count(press.importItems, sulfur.getItem()) == 0,
                "The press must consume its sulfur dust");
        helper.assertTrue(count(press.importItems, catalyst.getItem()) == 1,
                "The press must not consume its catalyst");
        helper.assertTrue(count(press.importItems, mold.getItem()) == 1,
                "The press must not consume its extruder mold");
    }

    private static void assertIdle(GameTestHelper helper, SimpleSteamMachine press, List<ItemStack> loaded) {
        helper.assertFalse(press.getRecipeLogic().isWorking(),
                "The press must not work without every source input");
        helper.assertTrue(press.getRecipeLogic().getLastRecipe() == null, "No recipe must be selected");
        helper.assertTrue(press.steamTank.getFluidInTank(0).getAmount() == STEAM_SUPPLY,
                "Missing inputs must not consume steam, stored " + press.steamTank.getFluidInTank(0).getAmount());
        for (ItemStack feed : loaded) {
            helper.assertTrue(count(press.importItems, feed.getItem()) == feed.getCount(),
                    "Missing inputs must not consume " + feed);
        }
        for (int slot = 0; slot < press.exportItems.getSlots(); slot++) {
            helper.assertTrue(press.exportItems.getStackInSlot(slot).isEmpty(),
                    "A refused recipe must not produce " + press.exportItems.getStackInSlot(slot));
        }
    }

    private static void load(GameTestHelper helper, SimpleSteamMachine press, ItemStack latexDust,
                             ItemStack sulfur, ItemStack catalyst, ItemStack mold) {
        insert(helper, press, latexDust, sulfur, catalyst, mold);
    }

    private static List<ItemStack> insert(GameTestHelper helper, SimpleSteamMachine press, ItemStack... feeds) {
        helper.assertTrue(press.steamTank.fill(GTMaterials.Steam.getFluid(STEAM_SUPPLY), FluidAction.EXECUTE) ==
                        STEAM_SUPPLY,
                "The press must accept its steam supply");
        List<ItemStack> loaded = new ArrayList<>();
        for (int slot = 0; slot < feeds.length; slot++) {
            ItemStack feed = feeds[slot].copy();
            helper.assertTrue(press.importItems.insertItem(slot, feed.copy(), false).isEmpty(),
                    "The press must accept " + feed);
            loaded.add(feed);
        }
        return loaded;
    }

    private static SimpleSteamMachine place(GameTestHelper helper, BlockPos pos, MachineDefinition definition) {
        helper.setBlock(pos, definition.getBlock());
        MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof SimpleSteamMachine,
                definition.getId() + " must be a SimpleSteamMachine");
        return (SimpleSteamMachine) machine;
    }

    /**
     * Reads the latex dust that the rubber work order owns.  Failing here means the latex work
     * order has not been merged yet, so the twelve recipes cannot exist either.
     */
    private static Item latexItem(GameTestHelper helper) {
        Item latexDust = ForgeRegistries.ITEMS.getValue(id("latex_dust"));
        helper.assertTrue(latexDust != null,
                "stellar_quantum_steam:latex_dust is missing; merge the latex work order before running this test");
        return latexDust;
    }

    private static Material latexMaterial(GameTestHelper helper) {
        Material latex = ChemicalHelper.getMaterialStack(new ItemStack(latexItem(helper))).material();
        helper.assertTrue(latex != null && !latex.isNull(),
                "stellar_quantum_steam:latex_dust must belong to a GT material");
        return latex;
    }

    private static void assertCraft(GameTestHelper helper, TransientCraftingContainer grid, String path,
                                    ItemStack expected) {
        var found = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "The workbench must find the " + path + " recipe");
        var recipe = found.orElseThrow();
        helper.assertTrue(recipe.getId().equals(id("shaped/" + path)),
                "Expected stellar_quantum_steam:shaped/" + path + ", found " + recipe.getId());
        ItemStack result = recipe.assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expected.getItem()) && result.getCount() == expected.getCount(),
                "Unexpected " + path + " result " + result);
        for (ItemStack remaining : recipe.getRemainingItems(grid)) {
            helper.assertTrue(remaining.isEmpty(), path + " must not leave tools or containers");
        }
    }

    private static void fill(TransientCraftingContainer grid, ItemStack... ingredients) {
        for (int slot = 0; slot < ingredients.length; slot++) {
            if (ingredients[slot].isEmpty()) {
                throw new IllegalStateException("Missing test ingredient at slot " + slot);
            }
            grid.setItem(slot, ingredients[slot].copy());
        }
    }

    private static ItemStack firstStack(Ingredient ingredient) {
        for (ItemStack stack : ingredient.getItems()) {
            if (!stack.isEmpty()) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    private static Item gtItem(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gtceu", path));
        if (item == null) {
            throw new IllegalStateException("Missing gtceu:" + path);
        }
        return item;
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

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, path);
    }
}
