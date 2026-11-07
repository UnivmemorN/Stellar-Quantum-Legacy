package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamOreWasherTest {
    private static final BlockPos CONTROLLER = new BlockPos(7, 2, 1);
    private static final BlockPos BASIN = new BlockPos(3, 2, 3);

    @GameTest(template = "empty")
    public static void wroughtIronPumpRotorHasSurvivalRecipe(GameTestHelper helper) {
        var level = helper.getLevel();
        var rotor = ChemicalHelper.get(TagPrefix.rotor, GTMaterials.WroughtIron);
        helper.assertFalse(rotor.isEmpty(), "The ULV pump requires a registered wrought iron rotor");
        boolean craftable = level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(recipe -> ItemStack.matches(recipe.getResultItem(level.registryAccess()), rotor))
                .anyMatch(recipe -> recipe.getIngredients().size() == 9 && recipe.getIngredients().stream()
                        .allMatch(ingredient -> ingredient.getItems().length > 0));
        helper.assertTrue(craftable, "GTM must generate a workbench rotor recipe with nine obtainable ingredients");
        helper.succeed();
    }

    @GameTest(template = "steam_ore_washer")
    public static void checksWasherBasinAndGlass(GameTestHelper helper) {
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
        helper.assertTrue(machine.checkPatternWithLock(), "Washer blueprint must form with a filled basin");
        helper.setBlock(BASIN, Blocks.STONE);
        helper.assertFalse(machine.checkPatternWithLock(), "A solid obstruction in the basin must invalidate the washer");
        helper.setBlock(BASIN, Blocks.AIR);
        helper.assertTrue(machine.checkPatternWithLock(), "The original basin also accepts empty water cells");
        helper.setBlock(new BlockPos(2, 2, 4), Blocks.AIR);
        helper.assertFalse(machine.checkPatternWithLock(), "A missing glass wall must invalidate the washer");
        helper.succeed();
    }

    @GameTest(template = "steam_ore_washer", timeoutTicks = 500)
    public static void washesEightOreWithWaterAndSteam(GameTestHelper helper) {
        var level = helper.getLevel();
        var machine = (SteamParallelMultiblockMachine) MetaMachine.getMachine(level, helper.absolutePos(CONTROLLER));
        var steam = ((FluidHatchPartMachine) MetaMachine.getMachine(level, helper.absolutePos(new BlockPos(7, 1, 1)))).tank;
        var water = ((FluidHatchPartMachine) MetaMachine.getMachine(level, helper.absolutePos(new BlockPos(8, 1, 1)))).tank;
        var input = ((ItemBusPartMachine) MetaMachine.getMachine(level, helper.absolutePos(new BlockPos(8, 2, 1)))).getInventory();
        var output = ((ItemBusPartMachine) MetaMachine.getMachine(level, helper.absolutePos(new BlockPos(6, 2, 1)))).getInventory();
        var purified = ChemicalHelper.get(TagPrefix.crushedPurified, GTMaterials.Iron, 8);
        var circuit = IntCircuitBehaviour.stack(2);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(machine.isFormed(), "Waiting for the steam ore washer"))
                .thenExecute(() -> {
                    helper.assertTrue(steam.fill(GTMaterials.Steam.getFluid(1000), FluidAction.EXECUTE) == 1000,
                            "Steam hatch must accept the energy supply");
                    helper.assertTrue(input.insertItem(0, ChemicalHelper.get(TagPrefix.crushed, GTMaterials.Iron, 8), false).isEmpty(),
                            "Input bus must accept eight crushed iron ore");
                    helper.assertTrue(input.insertItem(1, circuit.copy(), false).isEmpty(), "Input bus must accept circuit 2");
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertTrue(input.getStackInSlot(0).getCount() == 8 && output.getStackInSlot(0).isEmpty(),
                            "The structural water in the basin must not substitute for process water");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == 1000,
                            "The idle washer must preserve steam until process water arrives");
                    helper.assertTrue(water.fill(GTMaterials.Water.getFluid(800), FluidAction.EXECUTE) == 800,
                            "Process hatch must accept 100 mB of water per ore");
                })
                .thenWaitUntil(() -> helper.assertTrue(ItemStack.matches(output.getStackInSlot(0), purified),
                        "Expected eight purified crushed iron ore from the programmed fast wash"))
                .thenIdle(20)
                .thenExecute(() -> {
                    helper.assertTrue(input.getStackInSlot(0).isEmpty(), "Eight portions of ore must be consumed");
                    helper.assertTrue(ItemStack.matches(input.getStackInSlot(1), circuit), "Circuit 2 must be retained");
                    helper.assertTrue(water.getFluidInTank(0).isEmpty(), "Exactly 800 mB of process water must be consumed");
                    helper.assertTrue(steam.getFluidInTank(0).getAmount() == 936, "One eight-way tick must consume 64 mB steam");
                    helper.assertTrue(ItemStack.matches(output.getStackInSlot(0), purified), "The batch must output exactly once");
                    helper.assertTrue(helper.getBlockState(BASIN).is(Blocks.WATER), "Washing must preserve the basin water");
                })
                .thenSucceed();
    }
}
