package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.config.ConfigHolder;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamMetalworkingTest {
    // Both published templates put their north-facing ports left to right at y=1.
    // Coordinates relative to the GameTest structure block include an extra block of height.
    private static final BlockPos STEAM = new BlockPos(0, 2, 0);
    private static final BlockPos INPUT = new BlockPos(1, 2, 0);
    private static final BlockPos OUTPUT = new BlockPos(2, 2, 0);
    private static final BlockPos LATHE = new BlockPos(4, 2, 0);
    private static final BlockPos BENDER = new BlockPos(5, 2, 0);
    private static final int STEAM_SUPPLY = 32000;

    @GameTest(template = "steam_lathe", timeoutTicks = 600)
    public static void turnsWroughtIronWithAllRodOutputs(GameTestHelper helper) {
        var iron = GTMaterials.WroughtIron;
        ItemStack[] products = ConfigHolder.INSTANCE.recipes.harderRods ?
                new ItemStack[]{ChemicalHelper.get(TagPrefix.rod, iron), ChemicalHelper.get(TagPrefix.dustSmall, iron, 2)} :
                new ItemStack[]{ChemicalHelper.get(TagPrefix.rod, iron, 2)};
        runBatches(helper, LATHE, "lathe/lathe_wrought_iron_to_rod", 16, 2,
                ChemicalHelper.get(TagPrefix.ingot, iron), false, products);
    }

    @GameTest(template = "steam_lathe", timeoutTicks = 600)
    public static void turnsFourBoltsThenOne(GameTestHelper helper) {
        runBatches(helper, LATHE, "lathe/lathe_wrought_iron_bolt_to_screw", 4, 4,
                ChemicalHelper.get(TagPrefix.bolt, GTMaterials.WroughtIron), false,
                ChemicalHelper.get(TagPrefix.screw, GTMaterials.WroughtIron));
    }

    @GameTest(template = "steam_bender", timeoutTicks = 600)
    public static void bendsWroughtIronAtOneParallel(GameTestHelper helper) {
        runBatches(helper, BENDER, "bender/bend_wrought_iron_to_plate", 24, 1,
                ChemicalHelper.get(TagPrefix.ingot, GTMaterials.WroughtIron), true,
                ChemicalHelper.get(TagPrefix.plate, GTMaterials.WroughtIron));
    }

    @GameTest(template = "steam_bender", timeoutTicks = 600)
    public static void bendsFourTinRodsThenOne(GameTestHelper helper) {
        runBatches(helper, BENDER, "bender/bend_tin_rod_to_small_spring", 7, 4,
                ChemicalHelper.get(TagPrefix.rod, GTMaterials.Tin), true,
                ChemicalHelper.get(TagPrefix.springSmall, GTMaterials.Tin, 2));
    }

    @GameTest(template = "steam_lathe", timeoutTicks = 400)
    public static void latheRequiresFrames(GameTestHelper helper) {
        checkFrame(helper, LATHE);
    }

    @GameTest(template = "steam_bender", timeoutTicks = 400)
    public static void benderRequiresFrames(GameTestHelper helper) {
        checkFrame(helper, BENDER);
    }

    private static void checkFrame(GameTestHelper helper, BlockPos controller) {
        var machine = (SteamParallelMultiblockMachine) at(helper, controller);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for the published blueprint to form"))
                .thenExecute(() -> helper.setBlock(new BlockPos(0, 1, 0), Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(machine.isFormed(), "Removing the front bronze frame must break the structure"))
                .thenSucceed();
    }

    private static void runBatches(GameTestHelper helper, BlockPos controller, String recipePath, int baseEUt,
                                   int firstBatch, ItemStack inputItem, boolean needsCircuit, ItemStack... products) {
        var id = GTCEu.id(recipePath);
        var loaded = helper.getLevel().getRecipeManager().byKey(id).orElse(null);
        helper.assertTrue(loaded instanceof GTRecipe, "Missing native GTM recipe " + id);
        var nativeRecipe = (GTRecipe) loaded;
        helper.assertTrue(nativeRecipe.getInputEUt().getTotalEU() == baseEUt, "Unexpected native power for " + id);
        int expectedTicks = Math.max(1, (nativeRecipe.duration / 4) * 3 / 2);
        var machine = (SteamParallelMultiblockMachine) at(helper, controller);
        var logic = machine.getRecipeLogic();
        var input = ((ItemBusPartMachine) at(helper, INPUT)).getInventory();
        var output = ((ItemBusPartMachine) at(helper, OUTPUT)).getInventory();
        var steam = ((FluidHatchPartMachine) at(helper, STEAM)).tank;
        var circuit = IntCircuitBehaviour.stack(1);
        long[] start = new long[1];
        int total = firstBatch + 1;
        var sequence = helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for " + id + " machine to form"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(STEAM_SUPPLY), FluidAction.EXECUTE) == STEAM_SUPPLY,
                            "Steam hatch must accept the entire test supply");
                    ItemStack feed = inputItem.copyWithCount(total);
                    helper.assertFalse(feed.isEmpty(), "Missing feed for " + id);
                    helper.assertTrue(input.insertItem(0, feed, false).isEmpty(), "Input bus rejected " + feed);
                    if (needsCircuit) {
                        helper.assertTrue(input.insertItem(1, circuit.copy(), false).isEmpty(), "Input bus rejected circuit 1");
                    }
                });
        int processed = 0;
        for (int batch : new int[]{firstBatch, 1}) {
            processed += batch;
            int completed = processed;
            sequence.thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for " + id + " to start"))
                    .thenExecute(() -> {
                        var running = logic.getLastRecipe();
                        helper.assertTrue(running != null && id.equals(running.id), "Unexpected recipe at start of " + id);
                        helper.assertTrue(running.parallels == batch && running.ocLevel == 0 && logic.getProgress() == 0,
                                "Expected " + batch + " parallels without overclock for " + id + ", got " +
                                        running.parallels + " at overclock " + running.ocLevel + ", progress " + logic.getProgress());
                        helper.assertTrue(input.getStackInSlot(0).getCount() == total - completed, "Incorrect input consumption for " + id);
                        helper.assertTrue(logic.getDuration() == expectedTicks, "Unexpected working duration for " + id);
                        start[0] = helper.getLevel().getGameTime();
                    })
                    .thenWaitUntil(() -> helper.assertTrue(count(output, products[0]) >= completed * products[0].getCount(),
                            "Waiting for " + completed + " servings of " + id))
                    .thenExecute(() -> {
                        long elapsed = helper.getLevel().getGameTime() - start[0];
                        helper.assertTrue(elapsed == expectedTicks, batch + " parallels of " + id +
                                " took " + elapsed + " server ticks, expected " + expectedTicks);
                        GTCEu.LOGGER.info("Steam metalworking measured {} at {} parallels in {} server ticks", id, batch, elapsed);
                        int expectedItems = 0;
                        for (ItemStack product : products) {
                            helper.assertFalse(product.isEmpty(), "Unregistered output for " + id);
                            int expected = completed * product.getCount();
                            helper.assertTrue(count(output, product) == expected, "Expected " + expected + " of " + product + " for " + id);
                            expectedItems += expected;
                        }
                        int actualItems = 0;
                        for (int slot = 0; slot < output.getSlots(); slot++) {
                            actualItems += output.getStackInSlot(slot).getCount();
                        }
                        helper.assertTrue(actualItems == expectedItems, "Unexpected additional outputs for " + id);
                    });
        }
        sequence.thenExecute(() -> {
            if (needsCircuit) {
                helper.assertTrue(ItemStack.matches(input.getStackInSlot(1), circuit), "Circuit 1 must be retained");
            }
            helper.assertTrue(steam.getFluidInTank(0).getAmount() < STEAM_SUPPLY, "Processing must consume steam");
        }).thenSucceed();
    }

    private static int count(IItemHandler inventory, ItemStack expected) {
        int amount = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.is(expected.getItem())) {
                amount += stack.getCount();
            }
        }
        return amount;
    }

    private static MetaMachine at(GameTestHelper helper, BlockPos pos) {
        return MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }
}
