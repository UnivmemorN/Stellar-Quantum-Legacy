package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.content.Content;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.UlvMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Arrays;
import java.util.List;

/**
 * Pins the 1.9 ULV macerator output contract.
 *
 * <p>The 1.9 macerator was registered as {@code SimpleMachineMetaTileEntityResizable} with an
 * output amount of one, so it trimmed a recipe to its first deterministic output entry (and to
 * the first chanced entries only when no deterministic entry exists). It still had the recipe
 * type's physical output slots. This test runs the real modern GTM machine on the real loaded
 * {@code gtceu:macerator/macerate_graphene_single_cable} recipe: the old first entry is one
 * rubber dust, while the second small graphene dust entry must not be produced.</p>
 */
@GameTestHolder("stellar_quantum_steam")
@PrefixGameTestTemplate(false)
public final class UlvMaceratorOutputLimitTest {
    private static final int ULV_CAPACITY = 512;
    private static final int MACERATOR_OUTPUT_SLOTS = 4;
    private static final long GRAPHENE_CABLE_EUT = 2L;
    private static final int GRAPHENE_CABLE_DURATION = 11;
    private static final ResourceLocation GRAPHENE_CABLE_RECIPE =
            GTCEu.id("macerator/macerate_graphene_single_cable");

    private UlvMaceratorOutputLimitTest() {}

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void ulvMaceratorProducesOnlyFirstGrapheneCableOutput(GameTestHelper helper) {
        MachineDefinition definition = findUlv("ulv_macerator");
        helper.assertTrue(definition.getRecipeOutputLimits().getOrDefault(ItemRecipeCapability.CAP, -1) == 1,
                "The ULV macerator must trim item recipes to one output, found "
                        + definition.getRecipeOutputLimits());
        helper.assertTrue(definition.getRecipeOutputLimits().getOrDefault(FluidRecipeCapability.CAP, -1) == -1,
                "The ULV macerator must not trim fluid outputs, found "
                        + definition.getRecipeOutputLimits());

        GTRecipe original = (GTRecipe) helper.getLevel().getRecipeManager().byKey(GRAPHENE_CABLE_RECIPE)
                .orElseThrow(() -> new AssertionError("Missing loaded recipe " + GRAPHENE_CABLE_RECIPE));
        List<Content> originalOutputs = original.getOutputContents(ItemRecipeCapability.CAP);
        helper.assertTrue(originalOutputs.size() == 2,
                "The shared graphene cable recipe must keep both outputs, found " + originalOutputs.size());
        assertContent(helper, originalOutputs.get(0), item("rubber_dust"), 1,
                "The old first graphene cable output");
        assertContent(helper, originalOutputs.get(1), item("small_graphene_dust"), 2,
                "The old second graphene cable output");
        helper.assertTrue(original.duration == GRAPHENE_CABLE_DURATION,
                "The old graphene cable recipe must keep its " + GRAPHENE_CABLE_DURATION + "-tick duration, found "
                        + original.duration);
        helper.assertTrue(original.getInputEUt().getTotalEU() == GRAPHENE_CABLE_EUT,
                "The old graphene cable recipe must keep its " + GRAPHENE_CABLE_EUT + " EU/t, found "
                        + original.getInputEUt().getTotalEU());

        SimpleTieredMachine machine = place(helper, new BlockPos(0, 1, 0), definition);
        helper.assertTrue(machine.exportItems.getSlots() == MACERATOR_OUTPUT_SLOTS,
                "The logical trim must preserve the four physical output slots, found "
                        + machine.exportItems.getSlots());
        machine.energyContainer.setEnergyStored(ULV_CAPACITY);

        Item cable = item("graphene_single_cable");
        Item rubberDust = item("rubber_dust");
        Item grapheneDust = item("small_graphene_dust");
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(machine.importItems.insertItem(0,
                                new ItemStack(cable), false).isEmpty(),
                        "The real ULV macerator must accept " + itemId(cable)))
                .thenWaitUntil(() -> helper.assertTrue(machine.getRecipeLogic().isWorking(),
                        "Waiting for the real ULV macerator to start " + GRAPHENE_CABLE_RECIPE))
                .thenExecute(() -> {
                    GTRecipe working = machine.getRecipeLogic().getLastRecipe();
                    helper.assertTrue(working != null && GRAPHENE_CABLE_RECIPE.equals(working.getId()),
                            "The working recipe must be " + GRAPHENE_CABLE_RECIPE + ", found "
                                    + (working == null ? "none" : working.getId()));
                    List<Content> trimmed = working.getOutputContents(ItemRecipeCapability.CAP);
                    helper.assertTrue(trimmed.size() == 1,
                            "The running ULV recipe must expose one item output entry, found " + trimmed.size());
                    assertContent(helper, trimmed.get(0), rubberDust, 1,
                            "The running ULV recipe's first output");
                    helper.assertTrue(machine.getRecipeLogic().getDuration() == GRAPHENE_CABLE_DURATION,
                            "The running ULV recipe must keep its " + GRAPHENE_CABLE_DURATION
                                    + "-tick duration, found " + machine.getRecipeLogic().getDuration());
                    helper.assertTrue(count(machine.importItems, cable) == 0,
                            "The running ULV recipe must debit its cable input, found "
                                    + count(machine.importItems, cable) + " still in the bus");
                    helper.assertTrue(count(machine.exportItems, rubberDust) == 0,
                            "No product may be inserted before the batch completes, found "
                                    + count(machine.exportItems, rubberDust) + " rubber dust");
                })
                .thenWaitUntil(() -> helper.assertTrue(!machine.getRecipeLogic().isWorking(),
                        "Waiting for the real ULV macerator to finish " + GRAPHENE_CABLE_RECIPE))
                .thenExecute(() -> {
                    helper.assertTrue(count(machine.exportItems, rubberDust) == 1,
                            "The ULV macerator must produce exactly one rubber dust, found "
                                    + count(machine.exportItems, rubberDust));
                    helper.assertTrue(count(machine.exportItems, grapheneDust) == 0,
                            "The ULV macerator must not produce the second small graphene dust entry, found "
                                    + count(machine.exportItems, grapheneDust));
                    helper.assertTrue(count(machine.importItems, cable) == 0,
                            "The finished ULV batch must consume its cable, found "
                                    + count(machine.importItems, cable) + " still in the bus");
                    helper.assertTrue(machine.energyContainer.getEnergyStored() ==
                                    ULV_CAPACITY - GRAPHENE_CABLE_EUT * GRAPHENE_CABLE_DURATION,
                            "The ULV macerator must spend exactly " + GRAPHENE_CABLE_EUT * GRAPHENE_CABLE_DURATION
                                    + " EU on the batch, found "
                                    + (ULV_CAPACITY - machine.energyContainer.getEnergyStored()));
                    helper.assertTrue(original.getOutputContents(ItemRecipeCapability.CAP).size() == 2,
                            "The shared recipe definition must stay unmodified after trimming");
                    GTRecipe origin = machine.getRecipeLogic().getLastOriginRecipe();
                    helper.assertTrue(origin != null &&
                                    origin.getOutputContents(ItemRecipeCapability.CAP).size() == 2,
                            "The machine's origin recipe must keep both loaded outputs, found "
                                    + (origin == null ? "none"
                                            : origin.getOutputContents(ItemRecipeCapability.CAP).size()));
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void keepsFourOutputSlotsForExistingSavedContents(GameTestHelper helper) {
        MachineDefinition definition = findUlv("ulv_macerator");
        SimpleTieredMachine machine = place(helper, new BlockPos(0, 1, 0), definition);
        helper.assertTrue(machine.exportItems.getSlots() == MACERATOR_OUTPUT_SLOTS,
                "A saved four-slot holder must stay four slots wide, found "
                        + machine.exportItems.getSlots());
        helper.assertTrue(machine.exportItems.getSlots() ==
                        GTRecipeTypes.MACERATOR_RECIPES.getMaxOutputs(ItemRecipeCapability.CAP),
                "The physical output handler must still match the macerator recipe type, found "
                        + machine.exportItems.getSlots());

        List<Item> saved = List.of(Items.DIAMOND, Items.GOLD_INGOT, Items.IRON_INGOT, Items.COPPER_INGOT);
        for (int slot = 0; slot < saved.size(); slot++) {
            machine.exportItems.setStackInSlot(slot, new ItemStack(saved.get(slot), slot + 1));
        }
        for (int slot = 0; slot < saved.size(); slot++) {
            ItemStack retrieved = machine.exportItems.extractItem(slot, 64, false);
            helper.assertTrue(retrieved.is(saved.get(slot)) && retrieved.getCount() == slot + 1,
                    "The player must be able to retrieve saved slot " + slot + ", found " + retrieved);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void leavesEveryOtherUlvMachineUntrimmed(GameTestHelper helper) {
        for (MachineDefinition definition : UlvMachines.DEFINITIONS) {
            String path = definition.getId().getPath();
            int limit = definition.getRecipeOutputLimits().getOrDefault(ItemRecipeCapability.CAP, -1);
            if (path.equals("ulv_macerator")) {
                helper.assertTrue(limit == 1, "The ULV macerator must be the one-output machine, found " + limit);
            } else {
                helper.assertTrue(limit == -1 && definition.getRecipeOutputLimits().isEmpty(),
                        path + " must keep GTM's untrimmed output behavior, found "
                                + definition.getRecipeOutputLimits());
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void gtmHvMaceratorStillEmitsBothGrapheneCableOutputs(GameTestHelper helper) {
        MachineDefinition definition = GTRegistries.MACHINES.get(GTCEu.id("hv_macerator"));
        helper.assertTrue(definition != null, "Missing GTM's own gtceu:hv_macerator definition");
        helper.assertTrue(definition.getRecipeOutputLimits().getOrDefault(ItemRecipeCapability.CAP, -1) >= 2,
                "GTM's HV macerator must keep its own output limit, found "
                        + definition.getRecipeOutputLimits());

        SimpleTieredMachine machine = place(helper, new BlockPos(0, 1, 0), definition);
        machine.energyContainer.setEnergyStored(machine.energyContainer.getEnergyCapacity());

        Item cable = item("graphene_single_cable");
        Item rubberDust = item("rubber_dust");
        Item grapheneDust = item("small_graphene_dust");
        helper.startSequence()
                .thenExecute(() -> helper.assertTrue(machine.importItems.insertItem(0,
                                new ItemStack(cable), false).isEmpty(),
                        "GTM's HV macerator must accept " + itemId(cable)))
                .thenWaitUntil(() -> helper.assertTrue(machine.getRecipeLogic().isWorking(),
                        "Waiting for GTM's HV macerator to start the shared graphene cable recipe"))
                .thenExecute(() -> {
                    GTRecipe working = machine.getRecipeLogic().getLastRecipe();
                    helper.assertTrue(working != null && GRAPHENE_CABLE_RECIPE.equals(working.getId()),
                            "GTM's HV macerator must run the same shared recipe, found "
                                    + (working == null ? "none" : working.getId()));
                    helper.assertTrue(working.getOutputContents(ItemRecipeCapability.CAP).size() == 2,
                            "GTM's HV macerator must keep both shared recipe outputs, found "
                                    + working.getOutputContents(ItemRecipeCapability.CAP).size());
                })
                .thenWaitUntil(() -> helper.assertTrue(!machine.getRecipeLogic().isWorking(),
                        "Waiting for GTM's HV macerator to finish the shared graphene cable recipe"))
                .thenExecute(() -> {
                    helper.assertTrue(count(machine.exportItems, rubberDust) == 1,
                            "The unmodified GTM machine must still emit one rubber dust, found "
                                    + count(machine.exportItems, rubberDust));
                    helper.assertTrue(count(machine.exportItems, grapheneDust) == 2,
                            "The unmodified GTM machine must still emit two small graphene dust, found "
                                    + count(machine.exportItems, grapheneDust));
                })
                .thenSucceed();
    }

    private static MachineDefinition findUlv(String path) {
        return UlvMachines.DEFINITIONS.stream()
                .filter(definition -> definition.getId().getPath().equals(path))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing ULV machine " + path));
    }

    private static SimpleTieredMachine place(GameTestHelper helper, BlockPos pos, MachineDefinition definition) {
        helper.setBlock(pos, definition.getBlock());
        MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
        helper.assertTrue(machine instanceof SimpleTieredMachine,
                definition.getId() + " must be a SimpleTieredMachine, found " + machine);
        return (SimpleTieredMachine) machine;
    }

    private static void assertContent(GameTestHelper helper, Content content, Item item, int count, String label) {
        Ingredient ingredient = ItemRecipeCapability.CAP.of(content.getContent());
        helper.assertTrue(ingredient != null && !ingredient.isEmpty(), label + " has no item ingredient");
        ItemStack[] variants = ingredient.getItems();
        helper.assertTrue(variants.length == 1 && variants[0].is(item) && variants[0].getCount() == count,
                label + " must be " + itemId(item) + " x" + count + ", found "
                        + Arrays.stream(variants)
                                .map(stack -> itemId(stack.getItem()) + " x" + stack.getCount())
                                .toList());
    }

    private static Item item(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(GTCEu.id(path));
        if (item == null) {
            throw new IllegalStateException("Missing GT item gtceu:" + path);
        }
        return item;
    }

    private static String itemId(Item item) {
        return ForgeRegistries.ITEMS.getKey(item).toString();
    }

    private static int count(IItemHandler inventory, Item item) {
        int total = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.is(item)) total += stack.getCount();
        }
        return total;
    }
}
