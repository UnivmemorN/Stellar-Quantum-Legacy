package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamCeramics;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamMixerTest {
    private static final int WORK_TICKS = 37;

    @GameTest(template = "steam_mixer", timeoutTicks = 300)
    public static void bonePowderLimitsMixerToOneParallel(GameTestHelper helper) {
        assertIngredientLimitsBatch(helper, 8, 8, 1, 2, 1, 814);
    }

    @GameTest(template = "steam_mixer", timeoutTicks = 300)
    public static void stoneDustLimitsMixerToTwoParallels(GameTestHelper helper) {
        assertIngredientLimitsBatch(helper, 5, 8, 4, 0, 2, 1628);
    }

    @GameTest(template = "steam_mixer", timeoutTicks = 300)
    public static void clayDustLimitsMixerToThreeParallels(GameTestHelper helper) {
        assertIngredientLimitsBatch(helper, 8, 7, 4, 1, 3, 2368);
    }

    private static void assertIngredientLimitsBatch(GameTestHelper helper, int stone, int clay, int bone,
                                                   int limitingSlot, int parallels, int steamUsed) {
        var mixer = new Mixer(helper);
        int[] initial = {stone, clay, bone};
        int offered = initial[limitingSlot];
        initial[limitingSlot] = 0;
        helper.startSequence()
                .thenWaitUntil(mixer::awaitFormation)
                .thenExecute(() -> {
                    mixer.fillSteam();
                    mixer.load(initial[0], initial[1], initial[2]);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    mixer.assertInputs(initial[0], initial[1], initial[2]);
                    helper.assertTrue(!mixer.machine.getRecipeLogic().isWorking() && mixer.productCount() == 0 &&
                            mixer.steam.getFluidInTank(0).getAmount() == 16000,
                            "A batch must not start with ingredient " + limitingSlot + " missing");
                    mixer.insert(limitingSlot, offered);
                })
                .thenWaitUntil(mixer::awaitWork)
                .thenExecute(() -> {
                    mixer.assertBatch(parallels);
                    mixer.assertInputs(stone - 2 * parallels, clay - 2 * parallels, bone - parallels);
                })
                .thenWaitUntil(() -> helper.assertTrue(mixer.productCount() == 5 * parallels, "Waiting for ceramic dust"))
                .thenIdle(40)
                .thenExecute(() -> {
                    mixer.assertInputs(stone - 2 * parallels, clay - 2 * parallels, bone - parallels);
                    helper.assertTrue(!mixer.machine.getRecipeLogic().isWorking() && mixer.productCount() == 5 * parallels &&
                            mixer.steam.getFluidInTank(0).getAmount() == 16000 - steamUsed,
                            "The short supply in slot " + limitingSlot + " must limit production to " + parallels);
                }).thenSucceed();
    }

    @GameTest(template = "steam_mixer", timeoutTicks = 400)
    public static void mixesFourPortionsThenOneInTheSameActualTime(GameTestHelper helper) {
        var mixer = new Mixer(helper);
        long[] starts = new long[2];
        helper.startSequence()
                .thenWaitUntil(mixer::awaitFormation)
                .thenExecute(() -> {
                    mixer.fillSteam();
                    mixer.load(10, 10, 5);
                })
                .thenWaitUntil(mixer::awaitWork)
                .thenExecute(() -> {
                    starts[0] = mixer.assertBatch(4);
                    mixer.assertInputs(2, 2, 1);
                })
                .thenWaitUntil(() -> helper.assertTrue(mixer.productCount() >= 20, "Waiting for the full batch"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - starts[0] == WORK_TICKS &&
                            mixer.productCount() == 20, "Four parallels must deliver 20 dust after 37 server ticks");
                    helper.assertTrue(mixer.steam.getFluidInTank(0).getAmount() == 16000 - 2368,
                            "The full batch must consume 2368 mB");
                })
                .thenWaitUntil(mixer::awaitWork)
                .thenExecute(() -> {
                    starts[1] = mixer.assertBatch(1);
                    mixer.assertInputs(0, 0, 0);
                })
                .thenWaitUntil(() -> helper.assertTrue(mixer.productCount() >= 25, "Waiting for the last five dust"))
                .thenExecute(() -> helper.assertTrue(helper.getLevel().getGameTime() - starts[1] == WORK_TICKS,
                        "The single parallel must deliver its product after the same 37 server ticks"))
                .thenIdle(40)
                .thenExecute(() -> {
                    mixer.assertInputs(0, 0, 0);
                    helper.assertTrue(mixer.productCount() == 25 && !mixer.machine.getRecipeLogic().isWorking() &&
                            mixer.steam.getFluidInTank(0).getAmount() == 16000 - 2368 - 814,
                            "Five portions must yield 25 ceramic dust and consume exactly 3182 mB");
                }).thenSucceed();
    }

    @GameTest(template = "steam_mixer", timeoutTicks = 400)
    public static void calcimineSurvivesTheRealMixerWithExactProductAndLeftovers(GameTestHelper helper) {
        var mixer = new Mixer(helper);
        var quicklime = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem();
        var water = GTMaterials.Water.getFluid(1).getFluid();
        var calcimine = CoalChemistryMaterials.CALCIMINE.getFluid(1).getFluid();
        long[] start = new long[1];
        helper.startSequence()
                .thenWaitUntil(mixer::awaitFormation)
                .thenExecute(() -> {
                    mixer.fillSteam();
                    // The declared wash is 2 quicklime + 1000 water -> exactly 1000 calcimine.
                    // One extra quicklime and 200 mB water must survive the batch untouched.
                    mixer.fillWater(1200);
                    mixer.insertQuicklime(3);
                })
                .thenWaitUntil(mixer::awaitWork)
                .thenExecute(() -> {
                    var logic = mixer.machine.getRecipeLogic();
                    var recipe = logic.getLastRecipe();
                    var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "mixer/calcimine");
                    helper.assertTrue(recipe != null && recipe.id.equals(id) && recipe.parallels == 1 &&
                                    logic.getProgress() == 0 && logic.getDuration() == 37,
                            "Expected one " + id + " batch over 37 ticks, observed " +
                                    (recipe == null ? "no recipe" : recipe.id + " x" + recipe.parallels) +
                                    " at " + logic.getProgress() + "/" + logic.getDuration());
                    start[0] = helper.getLevel().getGameTime();
                })
                .thenWaitUntil(() -> helper.assertTrue(mixer.fluidOutputAmount(calcimine) >= 1000,
                        "Waiting for the real calcimine batch"))
                .thenExecute(() -> {
                    helper.assertTrue(helper.getLevel().getGameTime() - start[0] == WORK_TICKS,
                            "The calcimine batch must finish after the actual 37 server ticks");
                    helper.assertTrue(mixer.fluidOutputAmount(calcimine) == 1000,
                            "Two quicklime and 1000 water must yield exactly 1000 mB calcimine, found " +
                                    mixer.fluidOutputAmount(calcimine));
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertTrue(!mixer.machine.getRecipeLogic().isWorking() &&
                                    mixer.fluidOutputAmount(calcimine) == 1000,
                            "The calcimine must stay in the output tank without a second batch");
                    helper.assertTrue(mixer.quicklimeCount() == 1,
                            "The extra quicklime must stay untouched, found " + mixer.quicklimeCount());
                    helper.assertTrue(mixer.fluidInputAmount(water) == 200,
                            "The extra 200 mB water must stay untouched, found " +
                                    mixer.fluidInputAmount(water));
                    helper.assertTrue(mixer.steamAmount() == 16000 - 740,
                            "One calcimine batch must consume exactly 740 mB steam, found " +
                                    mixer.steamAmount() + " mB left");
                }).thenSucceed();
    }

    static final class Mixer {
        private final GameTestHelper helper;
        final SteamParallelMultiblockMachine machine;
        final IItemHandler input;
        final IItemHandler output;
        final NotifiableFluidTank steam;
        private final FluidHatchPartMachine fluidInput;
        private final FluidHatchPartMachine fluidOutput;
        private final Item quicklime = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Quicklime).getItem();
        private final ItemStack[] ingredients = {
                ChemicalHelper.get(TagPrefix.dust, GTMaterials.Stone), ChemicalHelper.get(TagPrefix.dust, GTMaterials.Clay),
                ChemicalHelper.get(TagPrefix.dust, GTMaterials.Bone)
        };

        Mixer(GameTestHelper helper) {
            this.helper = helper;
            machine = (SteamParallelMultiblockMachine) machineAt(2, 2, 0);
            input = ((ItemBusPartMachine) machineAt(1, 2, 0)).getInventory();
            output = ((ItemBusPartMachine) machineAt(3, 2, 0)).getInventory();
            steam = ((FluidHatchPartMachine) machineAt(2, 1, 0)).tank;
            fluidInput = (FluidHatchPartMachine) machineAt(1, 1, 0);
            fluidOutput = (FluidHatchPartMachine) machineAt(3, 1, 0);
        }

        private MetaMachine machineAt(int x, int y, int z) {
            return MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(new BlockPos(x, y, z)));
        }

        void awaitFormation() {
            helper.assertTrue(machine.isFormed(), "Waiting for mixer formation");
        }

        void awaitWork() {
            helper.assertTrue(machine.getRecipeLogic().isWorking(), "Waiting for mixer recipe");
        }

        void fillSteam() {
            helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(16000), FluidAction.EXECUTE) == 16000,
                    "The steam hatch must accept 16000 mB");
        }

        void fillWater(int amount) {
            helper.assertTrue(fluidInput.tank.fillInternal(
                            new FluidStack(GTMaterials.Water.getFluid(1).getFluid(), amount), FluidAction.EXECUTE) ==
                            amount,
                    "The mixer fluid input must accept " + amount + " mB water");
        }

        void insertQuicklime(int count) {
            helper.assertTrue(input.insertItem(0, new ItemStack(quicklime, count), false).isEmpty(),
                    "The mixer item input must accept " + count + " quicklime");
        }

        int quicklimeCount() {
            int count = 0;
            for (int slot = 0; slot < input.getSlots(); slot++) {
                var stack = input.getStackInSlot(slot);
                if (stack.is(quicklime)) count += stack.getCount();
            }
            return count;
        }

        int fluidInputAmount(Fluid fluid) {
            return storedAmount(fluidInput, fluid);
        }

        int fluidOutputAmount(Fluid fluid) {
            return storedAmount(fluidOutput, fluid);
        }

        private static int storedAmount(FluidHatchPartMachine hatch, Fluid fluid) {
            int amount = 0;
            for (int tank = 0; tank < hatch.tank.getTanks(); tank++) {
                FluidStack stored = hatch.tank.getFluidInTank(tank);
                if (stored.getFluid() == fluid) amount += stored.getAmount();
            }
            return amount;
        }

        int steamAmount() {
            return steam.getFluidInTank(0).getAmount();
        }

        void load(int stone, int clay, int bone) {
            int[] counts = {stone, clay, bone};
            for (int slot = 0; slot < counts.length; slot++) {
                if (counts[slot] > 0) insert(slot, counts[slot]);
            }
        }

        private void insert(int slot, int count) {
            helper.assertTrue(input.insertItem(slot, ingredients[slot].copyWithCount(count), false).isEmpty(),
                    "Mixer rejected ingredient in slot " + slot);
        }

        private void assertInputs(int stone, int clay, int bone) {
            int[] counts = {stone, clay, bone};
            for (int slot = 0; slot < input.getSlots(); slot++) {
                var stack = input.getStackInSlot(slot);
                if (slot >= counts.length || counts[slot] == 0) {
                    helper.assertTrue(stack.isEmpty(), "Expected empty mixer input slot " + slot + ", found " + stack);
                } else {
                    helper.assertTrue(stack.is(ingredients[slot].getItem()) && stack.getCount() == counts[slot],
                            "Wrong remaining mixer input in slot " + slot + ": " + stack);
                }
            }
        }

        int productCount() {
            var dust = ChemicalHelper.get(TagPrefix.dust, SteamCeramics.BONE_CERAMIC_CLAY).getItem();
            int total = 0;
            for (int slot = 0; slot < output.getSlots(); slot++) {
                var stack = output.getStackInSlot(slot);
                helper.assertTrue(stack.isEmpty() || stack.is(dust), "Unexpected mixer output " + stack);
                total += stack.getCount();
            }
            return total;
        }

        private long assertBatch(int parallels) {
            var logic = machine.getRecipeLogic();
            var recipe = logic.getLastRecipe();
            var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "mixer/bone_ceramic_clay");
            helper.assertTrue(recipe.id.equals(id) && recipe.parallels == parallels && logic.getProgress() == 0 &&
                            logic.getDuration() == WORK_TICKS,
                    "Expected " + parallels + " parallels of " + id + " over 37 ticks, observed " +
                            recipe.id + " x" + recipe.parallels + " at " + logic.getProgress() + "/" + logic.getDuration());
            return helper.getLevel().getGameTime();
        }
    }
}
