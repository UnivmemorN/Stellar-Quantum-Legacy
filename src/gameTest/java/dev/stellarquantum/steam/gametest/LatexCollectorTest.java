package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.LatexCollectorMachine;
import dev.stellarquantum.steam.LatexCollectorMachines;
import dev.stellarquantum.steam.SteamRubberMaterials;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LatexCollectorTest {
    private static final BlockPos MACHINE = new BlockPos(1, 1, 1);
    private static final BlockPos TARGET = new BlockPos(1, 1, 2);
    private static final BlockPos SIDE = new BlockPos(2, 1, 1);
    private static final ResourceLocation LATEX_RECIPE =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "sap_collector/latex_collector/latex");
    private static final ResourceLocation RESIN_WATER_RECIPE =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "sap_collector/latex_collector/resin_water");
    private static final ResourceLocation RESIN_LUBRICANT_RECIPE =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "sap_collector/latex_collector/resin_lubricant");

    @GameTest(template = "latex_collector_test", timeoutTicks = 1200)
    public static void requiresMatchingLogBehindTheMachine(GameTestHelper helper) {
        var machine = place(helper);
        var logic = machine.getRecipeLogic();
        helper.startSequence()
                .thenExecute(() -> {
                    fill(helper, machine, GTMaterials.Water.getFluid(10));
                    recharge(machine);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    helper.assertFalse(logic.isWorking(), "An empty back side must not start collection");
                    assertWater(helper, machine, GTMaterials.Water.getFluid(10));
                    helper.assertTrue(machine.exportFluids.isEmpty(), "A failed attempt must not produce fluid");
                })
                .thenExecute(() -> setBlock(helper, TARGET, Blocks.COBBLESTONE))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(logic.isWorking(), "A non-log block must not start collection");
                    assertWater(helper, machine, GTMaterials.Water.getFluid(10));
                })
                .thenExecute(() -> setBlock(helper, SIDE, GTBlocks.RUBBER_LOG.get()))
                .thenIdle(40)
                .thenExecute(() -> {
                    helper.assertFalse(logic.isWorking(),
                            "A log on a side face must not replace the original back-face condition");
                    assertWater(helper, machine, GTMaterials.Water.getFluid(10));
                })
                .thenExecute(() -> {
                    setBlock(helper, SIDE, Blocks.AIR);
                    setBlock(helper, TARGET, GTBlocks.RUBBER_LOG.get());
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for latex collection"))
                .thenExecute(() -> {
                    var recipe = logic.getLastRecipe();
                    helper.assertTrue(recipe != null && LATEX_RECIPE.equals(recipe.id),
                            "Expected the latex collector recipe");
                    helper.assertTrue(recipe.duration == 400, "Latex collection must keep its 400 ticks");
                    helper.assertTrue(recipe.getInputEUt().getTotalEU() == 30, "Expected the original 30 EU/t");
                    helper.assertTrue(machine.importFluids.getFluidInTank(0).isEmpty(),
                            "The 10 mB water must be consumed at start");
                })
                .thenWaitUntil(() -> {
                    recharge(machine);
                    helper.assertTrue(machine.exportFluids.getFluidInTank(0).isFluidEqual(
                                    SteamRubberMaterials.LATEX.getFluid(1)),
                            "Waiting for latex: status=" + logic.getStatus() + " progress=" + logic.getProgress()
                                    + "/" + logic.getDuration() + " waiting=" + logic.getWaitingReason()
                                    + " energy=" + machine.energyContainer.getEnergyStored()
                                    + " output=" + machine.exportFluids.getFluidInTank(0)
                                    + " target=" + helper.getLevel().getBlockState(helper.absolutePos(TARGET)));
                })
                .thenExecute(() -> helper.assertTrue(machine.exportFluids.getFluidInTank(0).getAmount() == 100,
                        "Expected exactly 100 mB latex"))
                .thenSucceed();
    }

    @GameTest(template = "latex_collector_test", timeoutTicks = 1200)
    public static void restoresWorkingStateAcrossBlockEntityReload(GameTestHelper helper) {
        var machine = place(helper);
        var logic = machine.getRecipeLogic();
        setBlock(helper, TARGET, GTBlocks.RUBBER_LOG.get());
        int[] savedProgress = new int[1];
        helper.startSequence()
                .thenExecute(() -> {
                    fill(helper, machine, GTMaterials.Water.getFluid(10));
                    recharge(machine);
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking() && logic.getProgress() >= 2,
                        "Waiting for persisted progress"))
                .thenExecute(() -> {
                    savedProgress[0] = logic.getProgress();
                    var level = helper.getLevel();
                    var absolute = helper.absolutePos(MACHINE);
                    CompoundTag tag = level.getBlockEntity(absolute).saveWithoutMetadata().copy();
                    BlockState state = level.getBlockState(absolute);
                    level.removeBlock(absolute, false);
                    level.setBlockAndUpdate(absolute, state);
                    var restoredEntity = level.getBlockEntity(absolute);
                    restoredEntity.load(tag);
                    var restored = (LatexCollectorMachine) MetaMachine.getMachine(level, absolute);
                    restored.onLoad();
                    helper.assertTrue(restored.getRecipeLogic().getProgress() == savedProgress[0],
                            "Progress must survive a save/load cycle");
                    helper.assertTrue(restored.getRecipeLogic().isWorking(), "Working status must survive a reload");
                    helper.assertTrue(restored.getRecipeLogic().getLastRecipe() != null &&
                                    LATEX_RECIPE.equals(restored.getRecipeLogic().getLastRecipe().id),
                            "Recipe identity must survive a reload: expected " + LATEX_RECIPE + " but got "
                                    + (restored.getRecipeLogic().getLastRecipe() == null ? "null" :
                                            restored.getRecipeLogic().getLastRecipe().id));
                })
                .thenWaitUntil(() -> {
                    var restored = (LatexCollectorMachine) MetaMachine.getMachine(helper.getLevel(),
                            helper.absolutePos(MACHINE));
                    recharge(restored);
                    helper.assertTrue(restored.exportFluids.getFluidInTank(0).getAmount() == 100,
                            "The restored machine must finish the batch: status="
                                    + restored.getRecipeLogic().getStatus() + " progress="
                                    + restored.getRecipeLogic().getProgress() + "/"
                                    + restored.getRecipeLogic().getDuration() + " energy="
                                    + restored.energyContainer.getEnergyStored());
                })
                .thenExecute(() -> {
                    var restored = (LatexCollectorMachine) MetaMachine.getMachine(helper.getLevel(),
                            helper.absolutePos(MACHINE));
                    helper.assertTrue(restored.importFluids.getFluidInTank(0).isEmpty(),
                            "A reload must not restore or re-debit the already consumed water feed");
                    helper.assertTrue(restored.exportFluids.getFluidInTank(0).getAmount() == 100,
                            "Exactly one 100 mB latex batch must survive the reload");
                })
                .thenSucceed();
    }

    @GameTest(template = "latex_collector_test", timeoutTicks = 1600)
    public static void collectsResinFromEachOriginalTreeGroup(GameTestHelper helper) {
        var machine = place(helper);
        var logic = machine.getRecipeLogic();
        helper.startSequence()
                .thenExecute(() -> {
                    setBlock(helper, TARGET, Blocks.OAK_LOG);
                    fill(helper, machine, GTMaterials.DistilledWater.getFluid(10));
                    recharge(machine);
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for distilled-water resin"))
                .thenExecute(() -> helper.assertTrue(logic.getLastRecipe() != null &&
                                RESIN_WATER_RECIPE.equals(logic.getLastRecipe().id),
                        "Expected the distilled-water resin recipe"))
                .thenWaitUntil(() -> {
                    recharge(machine);
                    helper.assertTrue(machine.exportFluids.getFluidInTank(0).getAmount() == 100,
                            "Waiting for the first resin batch: status=" + logic.getStatus() + " progress="
                                    + logic.getProgress() + "/" + logic.getDuration() + " waiting="
                                    + logic.getWaitingReason() + " energy="
                                    + machine.energyContainer.getEnergyStored() + " output="
                                    + machine.exportFluids.getFluidInTank(0));
                })
                .thenExecute(() -> {
                    setBlock(helper, TARGET, Blocks.ACACIA_LOG);
                    fill(helper, machine, GTMaterials.Lubricant.getFluid(10));
                })
                .thenWaitUntil(() -> helper.assertTrue(logic.isWorking(), "Waiting for lubricant resin"))
                .thenExecute(() -> helper.assertTrue(logic.getLastRecipe() != null &&
                                RESIN_LUBRICANT_RECIPE.equals(logic.getLastRecipe().id),
                        "Expected the lubricant resin recipe"))
                .thenWaitUntil(() -> {
                    recharge(machine);
                    helper.assertTrue(machine.exportFluids.getFluidInTank(0).getAmount() == 200,
                            "Waiting for the second resin batch: status=" + logic.getStatus() + " progress="
                                    + logic.getProgress() + "/" + logic.getDuration() + " waiting="
                                    + logic.getWaitingReason() + " energy="
                                    + machine.energyContainer.getEnergyStored() + " output="
                                    + machine.exportFluids.getFluidInTank(0) + " input="
                                    + machine.importFluids.getFluidInTank(0) + " target="
                                    + helper.getLevel().getBlockState(helper.absolutePos(TARGET)));
                })
                .thenSucceed();
    }

    @GameTest(template = "latex_collector_test")
    public static void publishesFiveRealTiers(GameTestHelper helper) {
        helper.assertTrue(LatexCollectorMachines.ALL.size() == 5, "Expected five latex collector tiers");
        for (int index = 0; index < LatexCollectorMachines.ALL.size(); index++) {
            var definition = LatexCollectorMachines.ALL.get(index);
            helper.assertTrue(definition.getTier() == index + 1,
                    definition.getId() + " must use real tier " + (index + 1));
            String nameKey = "block.stellar_quantum_steam." + definition.getId().getPath();
            helper.assertFalse(nameKey.equals(Component.translatable(nameKey).getString()),
                    "Missing translation " + nameKey);
        }
        String tooltipKey = "stellar_quantum_steam.machine.latex_collector.tooltip";
        helper.assertFalse(tooltipKey.equals(Component.translatable(tooltipKey).getString()),
                "Missing translation " + tooltipKey);
        helper.succeed();
    }

    private static LatexCollectorMachine place(GameTestHelper helper) {
        var definition = LatexCollectorMachines.ALL.get(0);
        BlockState state = definition.getBlock().defaultBlockState();
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        } else if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, Direction.NORTH);
        }
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(MACHINE), state);
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(MACHINE));
        helper.assertTrue(machine instanceof LatexCollectorMachine,
                "Latex collector block entity missing at " + MACHINE);
        return (LatexCollectorMachine) machine;
    }

    private static void setBlock(GameTestHelper helper, BlockPos pos, Block block) {
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(pos), block.defaultBlockState());
    }

    private static void fill(GameTestHelper helper, LatexCollectorMachine machine,
                             net.minecraftforge.fluids.FluidStack fluid) {
        helper.assertTrue(machine.importFluids.fill(fluid, FluidAction.EXECUTE) == fluid.getAmount(),
                "Latex collector must accept " + fluid);
    }

    private static void recharge(LatexCollectorMachine machine) {
        machine.energyContainer.setEnergyStored(machine.energyContainer.getEnergyCapacity());
    }

    private static void assertWater(GameTestHelper helper, LatexCollectorMachine machine,
                                    net.minecraftforge.fluids.FluidStack expected) {
        helper.assertTrue(machine.importFluids.getFluidInTank(0).isFluidStackIdentical(expected),
                "The failed attempt must leave its water feed untouched");
    }
}
