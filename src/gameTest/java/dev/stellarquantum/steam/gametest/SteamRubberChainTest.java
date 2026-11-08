package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.CoagulationTankMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamRubberMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SteamRubberChainTest {
    private static final ResourceLocation PULP_RECIPE =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "coagulation/rubber/sticky_resin_to_pulp");
    private static final ResourceLocation WHEY_RECIPE =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "coagulation/rubber/pulp_to_whey");
    private static final ResourceLocation WHEY_CENTRIFUGE =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "centrifuge/rubber/whey_centrifugation");

    @GameTest(template = "coagulation_tank_l1", timeoutTicks = 1400)
    public static void coagulatesResinIntoWheyAndPrecipitate(GameTestHelper helper) {
        var machine = (CoagulationTankMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(new BlockPos(1, 2, 0)));
        var input = bus(helper, new BlockPos(0, 2, 0));
        var output = bus(helper, new BlockPos(2, 2, 0));
        var fluidIn = hatch(helper, new BlockPos(0, 3, 0)).tank;
        var fluidOut = hatch(helper, new BlockPos(2, 3, 0)).tank;
        var logic = machine.getRecipeLogic();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for coagulation tank"))
                .thenExecute(() -> {
                    insert(helper, input, 0, com.gregtechceu.gtceu.common.data.GTItems.STICKY_RESIN.asStack());
                    insert(helper, input, 1, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Trona));
                    helper.assertTrue(fluidIn.fill(GTMaterials.Water.getFluid(1000), FluidAction.EXECUTE) == 1000,
                            "Water input must be accepted");
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the pulp reaction"))
                .thenExecute(() -> {
                    helper.assertTrue(logic.getLastRecipe() != null && PULP_RECIPE.equals(logic.getLastRecipe().id),
                            "Expected the sticky resin to pulp recipe");
                    helper.assertTrue(logic.getDuration() == 200, "Pulp reaction must keep its 200 ticks");
                })
                .thenWaitUntil(() -> helper.assertTrue(fluidOut.getFluidInTank(0).getAmount() == 1000,
                        "Waiting for 1000 mB rubber pulp"))
                .thenExecute(() -> {
                    FluidStack pulp = fluidOut.drain(1000, FluidAction.EXECUTE);
                    helper.assertTrue(pulp.getAmount() == 1000 &&
                                    pulp.isFluidEqual(SteamRubberMaterials.RUBBER_PULP.getFluid(1)),
                            "Wrong rubber pulp output");
                    helper.assertTrue(fluidIn.fill(pulp, FluidAction.EXECUTE) == 1000,
                            "Pulp must be feedable to the next coagulation step");
                    insert(helper, input, 0, ChemicalHelper.get(TagPrefix.dust, GTMaterials.Salt, 2));
                    insert(helper, input, 1, ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for the whey reaction"))
                .thenExecute(() -> {
                    helper.assertTrue(logic.getLastRecipe() != null && WHEY_RECIPE.equals(logic.getLastRecipe().id),
                            "Expected the pulp to whey recipe");
                    helper.assertTrue(logic.getDuration() == 400, "Whey reaction must keep its 400 ticks");
                })
                .thenWaitUntil(() -> helper.assertTrue(fluidOut.getFluidInTank(0).getAmount() == 1000,
                        "Waiting for 1000 mB raw rubber whey"))
                .thenExecute(() -> {
                    helper.assertTrue(fluidOut.getFluidInTank(0).isFluidEqual(
                                    SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1)),
                            "Wrong whey output");
                    helper.assertTrue(count(output.getInventory(),
                                    ChemicalHelper.get(TagPrefix.ingot,
                                            SteamRubberMaterials.RAW_RUBBER_PRECIPITATE).getItem()) == 1,
                            "Expected one raw rubber precipitate");
                    helper.assertTrue(count(input.getInventory(),
                                    ChemicalHelper.get(TagPrefix.rod, GTMaterials.Iron).getItem()) == 1,
                            "The iron rod catalyst must remain in the input bus");
                })
                .thenSucceed();
    }

    @GameTest(template = "steam_centrifuge_two_outputs", timeoutTicks = 900)
    public static void centrifugesWheyIntoGlueAndSaltWater(GameTestHelper helper) {
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(new BlockPos(2, 2, 0)));
        var steam = hatch(helper, new BlockPos(2, 1, 0)).tank;
        var input = hatch(helper, new BlockPos(1, 1, 0)).tank;
        var first = hatch(helper, new BlockPos(3, 1, 0)).tank;
        var second = hatch(helper, new BlockPos(0, 3, 2)).tank;
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for steam centrifuge"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(16_000), FluidAction.EXECUTE) == 16_000,
                            "Steam hatch must accept the supply");
                    helper.assertTrue(input.fill(SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000),
                            FluidAction.EXECUTE) == 1000, "Whey must be accepted");
                })
                .thenWaitUntil(() -> helper.assertTrue(machine.getRecipeLogic().isWorking(),
                        "Waiting for whey centrifugation"))
                .thenExecute(() -> helper.assertTrue(machine.getRecipeLogic().getLastRecipe() != null &&
                                WHEY_CENTRIFUGE.equals(machine.getRecipeLogic().getLastRecipe().id),
                        "Expected the whey centrifugation recipe"))
                .thenWaitUntil(() -> helper.assertTrue(hasFluid(first, GTMaterials.Glue.getFluid(200)) ||
                                hasFluid(second, GTMaterials.Glue.getFluid(200)),
                        "Waiting for 200 mB glue"))
                .thenWaitUntil(() -> helper.assertTrue(hasFluid(first, GTMaterials.SaltWater.getFluid(1000)) ||
                                hasFluid(second, GTMaterials.SaltWater.getFluid(1000)),
                        "Waiting for 1000 mB salt water"))
                .thenExecute(() -> {
                    helper.assertTrue(input.getFluidInTank(0).isEmpty(), "All whey must be consumed");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() < 16_000,
                            "Centrifugation must consume steam");
                })
                .thenSucceed();
    }

    private static boolean hasFluid(com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank tank,
                                    FluidStack expected) {
        return tank.getFluidInTank(0).isFluidStackIdentical(expected);
    }

    private static ItemBusPartMachine bus(GameTestHelper helper, BlockPos pos) {
        return (ItemBusPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }

    private static FluidHatchPartMachine hatch(GameTestHelper helper, BlockPos pos) {
        return (FluidHatchPartMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(pos));
    }

    private static void insert(GameTestHelper helper, ItemBusPartMachine bus, int slot, ItemStack stack) {
        helper.assertTrue(bus.getInventory().insertItem(slot, stack, false).isEmpty(),
                "Could not insert " + stack);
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
