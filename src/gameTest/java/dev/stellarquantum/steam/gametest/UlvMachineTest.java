package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.UlvGenerators;
import dev.stellarquantum.steam.UlvMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public class UlvMachineTest {
    private static final int ULV_VOLTAGE = 8;
    private static final int ULV_CAPACITY = 512;

    @GameTest(template = "lignite_stone_sample")
    public static void registersAllUlvSingleBlocks(GameTestHelper helper) {
        List<MachineDefinition> definitions = new ArrayList<>(UlvMachines.DEFINITIONS);
        definitions.addAll(UlvGenerators.DEFINITIONS);
        helper.assertTrue(definitions.size() == 23, "Expected 19 processing and 4 generator machines");
        for (int index = 0; index < definitions.size(); index++) {
            MachineDefinition definition = definitions.get(index);
            ResourceLocation id = definition.getId();
            helper.assertTrue(id.getNamespace().equals("stellar_quantum_steam") && id.getPath().startsWith("ulv_"),
                    "Unexpected ULV machine id " + id);
            helper.assertTrue(GTRegistries.MACHINES.get(id) == definition, "Machine is not in GTM's registry: " + id);
            helper.assertTrue(definition.getTier() == GTValues.ULV, id + " must be tier 0 (ULV)");
            helper.assertTrue(!definition.asStack().isEmpty(), id + " has no item form");

            BlockPos pos = new BlockPos(index % 8, 1, index / 8 + 1);
            helper.setBlock(pos, definition.getBlock());
            MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
            helper.assertTrue(machine != null && machine.getDefinition() == definition,
                    "Could not place " + id);
            if (machine instanceof SimpleGeneratorMachine generator) {
                helper.assertTrue(generator.energyContainer.getOutputVoltage() == ULV_VOLTAGE,
                        id + " must emit 8 V, found " + generator.energyContainer.getOutputVoltage());
                helper.assertTrue(generator.energyContainer.getEnergyCapacity() == ULV_CAPACITY,
                        id + " must buffer 512 EU, found " + generator.energyContainer.getEnergyCapacity());
            } else {
                SimpleTieredMachine processing = (SimpleTieredMachine) machine;
                helper.assertTrue(processing.energyContainer.getInputVoltage() == ULV_VOLTAGE,
                        id + " must accept 8 V, found " + processing.energyContainer.getInputVoltage());
                helper.assertTrue(processing.energyContainer.getEnergyCapacity() == ULV_CAPACITY,
                        id + " must buffer 512 EU, found " + processing.energyContainer.getEnergyCapacity());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void craftsEveryUlvSingleBlockWithBothUlvCircuits(GameTestHelper helper) {
        List<MachineDefinition> definitions = new ArrayList<>(UlvMachines.DEFINITIONS);
        definitions.addAll(UlvGenerators.DEFINITIONS);
        List<ItemStack> circuits = List.of(vacuumTube(), nandChip());
        for (MachineDefinition definition : definitions) {
            ResourceLocation recipeId = dev.stellarquantum.steam.UlvAgeRecipes.shapedId(
                    definition.getId().getPath());
            var holder = helper.getLevel().getRecipeManager().byKey(recipeId);
            helper.assertTrue(holder.isPresent(), "Missing crafting recipe " + recipeId);
            helper.assertTrue(holder.orElseThrow().getType() == RecipeType.CRAFTING,
                    recipeId + " must be a crafting table recipe");
            helper.assertTrue(holder.orElseThrow() instanceof ShapedRecipe,
                    recipeId + " must be a shaped recipe");
            ShapedRecipe recipe = (ShapedRecipe) holder.orElseThrow();
            assertTwoUlvCircuits(helper, recipe, recipeId);
            for (ItemStack circuit : circuits) {
                craftWithCircuit(helper, recipe, circuit, definition.asStack());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "lignite_stone_sample")
    public static void rejectsRecipesAboveUlvVoltage(GameTestHelper helper) {
        BlockPos pos = new BlockPos(0, 1, 0);
        helper.setBlock(pos, find(UlvMachines.DEFINITIONS, "ulv_centrifuge").getBlock());
        SimpleTieredMachine machine = (SimpleTieredMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(pos));
        GTRecipe high = (GTRecipe) helper.getLevel().getRecipeManager().byKey(gt("centrifuge/ruby_slurry_centrifuging"))
                .orElseThrow();
        helper.assertTrue(high.getInputEUt().getTotalEU() > ULV_VOLTAGE,
                "Expected an above-ULV centrifuge recipe, found " + high.getInputEUt().getTotalEU());
        helper.assertTrue(machine.getDefinition().getRecipeModifier().applyModifier(machine, high) == null,
                "The ULV centrifuge must reject a " + high.getInputEUt().getTotalEU() + " EU/t recipe");

        machine.energyContainer.setEnergyStored(ULV_CAPACITY);
        helper.assertTrue(machine.importFluids.fill(new FluidStack(GTMaterials.RubySlurry.getFluid(), 3000),
                FluidAction.EXECUTE) == 3000, "The centrifuge must accept the test slurry");
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(machine.importFluids.getFluidInTank(0).getAmount() == 3000,
                        "Slurry fill failed"))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertFalse(machine.getRecipeLogic().isWorking(),
                            "An above-ULV recipe must never start in a ULV machine");
                    helper.assertTrue(machine.importFluids.getFluidInTank(0).getAmount() == 3000,
                            "A rejected recipe must not consume its fluid input");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void processesItemsInUlvCompressor(GameTestHelper helper) {
        BlockPos pos = new BlockPos(0, 1, 0);
        helper.setBlock(pos, find(UlvMachines.DEFINITIONS, "ulv_compressor").getBlock());
        SimpleTieredMachine machine = (SimpleTieredMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(pos));
        GTRecipe recipe = (GTRecipe) helper.getLevel().getRecipeManager().byKey(gt("compressor/snowballs_to_snow"))
                .orElseThrow();
        helper.assertTrue(recipe.getInputEUt().getTotalEU() == 2, "Unexpected compressor EUt");
        machine.energyContainer.setEnergyStored(ULV_CAPACITY);
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(machine.importItems.insertItem(0,
                        new ItemStack(Items.SNOWBALL, 4), false).isEmpty(), "Compressor must accept snowballs"))
                .thenWaitUntil(() -> helper.assertTrue(machine.getRecipeLogic().isWorking(),
                        "Waiting for the compressor to start"))
                .thenExecute(() -> helper.assertTrue(machine.getRecipeLogic().getLastRecipe().id.equals(recipe.id),
                        "Unexpected compressor recipe"))
                .thenWaitUntil(() -> helper.assertTrue(count(machine.exportItems, Items.SNOW_BLOCK) == 1,
                        "Waiting for the snow block"))
                .thenExecute(() -> {
                    helper.assertTrue(count(machine.importItems, Items.SNOWBALL) == 0,
                            "The compressor must consume four snowballs");
                    helper.assertTrue(machine.energyContainer.getEnergyStored() ==
                                    ULV_CAPACITY - (long) recipe.getInputEUt().getTotalEU() * recipe.duration,
                            "The compressor must spend EUt * duration EU, stored "
                                    + machine.energyContainer.getEnergyStored());
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void processesFluidsInUlvOreWasher(GameTestHelper helper) {
        BlockPos pos = new BlockPos(0, 1, 0);
        helper.setBlock(pos, find(UlvMachines.DEFINITIONS, "ulv_ore_washer").getBlock());
        SimpleTieredMachine machine = (SimpleTieredMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(pos));
        GTRecipe recipe = (GTRecipe) helper.getLevel().getRecipeManager()
                .byKey(gt("ore_washer/wash_iron_crushed_ore_to_purified_ore_fast")).orElseThrow();
        helper.assertTrue(recipe.getInputEUt().getTotalEU() <= ULV_VOLTAGE,
                "The fast ore washing recipe must fit ULV");
        ItemStack crushed = ChemicalHelper.get(TagPrefix.crushed, GTMaterials.Iron);
        ItemStack purified = ChemicalHelper.get(TagPrefix.crushedPurified, GTMaterials.Iron);
        helper.assertFalse(crushed.isEmpty() || purified.isEmpty(), "Iron crushed ore forms are missing");
        machine.energyContainer.setEnergyStored(ULV_CAPACITY);
        machine.getCircuitInventory().setStackInSlot(0, IntCircuitBehaviour.stack(2));
        helper.assertTrue(machine.importFluids.fill(new FluidStack(GTMaterials.Water.getFluid(), 100),
                FluidAction.EXECUTE) == 100, "The ore washer must accept water");
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(machine.importItems.insertItem(0, crushed.copy(), false).isEmpty(),
                        "Ore washer must accept the crushed ore"))
                .thenWaitUntil(() -> helper.assertTrue(machine.getRecipeLogic().isWorking(),
                        "Waiting for the ore washer to start"))
                .thenWaitUntil(() -> helper.assertTrue(count(machine.exportItems, purified.getItem()) >= 1,
                        "Waiting for the purified ore"))
                .thenExecute(() -> {
                    helper.assertTrue(machine.importFluids.getFluidInTank(0).getAmount() == 0,
                            "The ore washer must consume 100 mB of water");
                    helper.assertTrue(count(machine.importItems, crushed.getItem()) == 0,
                            "The ore washer must consume the crushed ore");
                })
                .thenSucceed();
    }

    private static void assertTwoUlvCircuits(GameTestHelper helper, ShapedRecipe recipe, ResourceLocation recipeId) {
        boolean found = false;
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty() || !ingredient.test(vacuumTube())) continue;
            helper.assertTrue(ingredient.test(nandChip()),
                    recipeId + " must accept at least two ULV circuits through its tag");
            helper.assertTrue(ingredient.getItems().length >= 2,
                    recipeId + " must expose both ULV circuits to the crafting table");
            found = true;
        }
        helper.assertTrue(found, recipeId + " has no ULV circuit ingredient");
    }

    private static void craftWithCircuit(GameTestHelper helper, ShapedRecipe recipe, ItemStack circuit,
                                         ItemStack expected) {
        TransientCraftingContainer grid = grid();
        var ingredients = recipe.getIngredients();
        for (int slot = 0; slot < ingredients.size(); slot++) {
            Ingredient ingredient = ingredients.get(slot);
            if (ingredient.isEmpty()) continue;
            ItemStack picked;
            if (ingredient.test(circuit)) {
                picked = circuit.copy();
            } else {
                picked = Arrays.stream(ingredient.getItems()).filter(stack -> !stack.isEmpty())
                        .findFirst().orElseThrow().copy();
                picked.setCount(1);
            }
            grid.setItem(slot, picked);
        }
        var found = helper.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, helper.getLevel());
        helper.assertTrue(found.isPresent(), "The workbench must find " + recipe.getId() + " for " + circuit);
        helper.assertTrue(found.orElseThrow().getId().equals(recipe.getId()),
                "Unexpected recipe for " + recipe.getId() + ": " + found.orElseThrow().getId());
        ItemStack result = found.orElseThrow().assemble(grid, helper.getLevel().registryAccess());
        helper.assertTrue(result.is(expected.getItem()) && result.getCount() == expected.getCount(),
                "Unexpected result for " + recipe.getId() + ": " + result);
    }

    private static ItemStack vacuumTube() {
        return gtItem("vacuum_tube");
    }

    private static ItemStack nandChip() {
        return gtItem("nand_chip");
    }

    private static ItemStack gtItem(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath("gtceu", path));
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    static MachineDefinition find(List<MachineDefinition> definitions, String path) {
        return definitions.stream().filter(definition -> definition.getId().getPath().equals(path))
                .findFirst().orElseThrow(() -> new IllegalStateException("Missing machine " + path));
    }

    private static ResourceLocation gt(String path) {
        return ResourceLocation.fromNamespaceAndPath("gtceu", path);
    }

    private static int count(net.minecraftforge.items.IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }

    static TransientCraftingContainer grid() {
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
}
