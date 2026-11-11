package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.PhenolicTrial;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The focused, physically executed phenolic chain.
 *
 * <p>No output is written by the test. The real heat chemical reactor runs the formaldehyde,
 * resin and board batches through its real {@link com.gregtechceu.gtceu.api.machine.trait.RecipeLogic};
 * the real LV assembler produces the two impregnated substrates through its own recipe logic. The
 * first test starts at zero HU and runs every route at its exact threshold, including a 60-tick
 * gate in which the earned formaldehyde alone cannot form resin before any raw tar is supplied.
 * The second proves the 648 K inclusive threshold, a mid-recipe HU cut and the restore-to-one
 * completion. The third uses the real 873 K producer preheat chain instead of any fixture heat.</p>
 */
@GameTestHolder("stellar_quantum_phenolic_lab")
@PrefixGameTestTemplate(false)
public final class PhenolicChainGameTest {

    private PhenolicChainGameTest() {}

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_chain", timeoutTicks = 8_000)
    public static void thePhysicalChainProducesEveryIntermediateAndExactlyOneBoard(GameTestHelper h) {
        PhenolicContract.assertMaterialRegistered(h);
        PhenolicTestRig.Reactor[] reactor = new PhenolicTestRig.Reactor[1];
        PhenolicTestRig.Assembler[] assembler = new PhenolicTestRig.Assembler[1];
        GTRecipe[] substrateApplied = new GTRecipe[1];
        GTRecipe[] formaldehydeApplied = new GTRecipe[1];
        GTRecipe[] resinApplied = new GTRecipe[1];

        h.startSequence()
                .thenExecute(() -> {
                    reactor[0] = new PhenolicTestRig.Reactor(h, PhenolicTestRig.REACTOR);
                    assembler[0] = PhenolicTestRig.Assembler.place(h, PhenolicTestRig.ASSEMBLER);
                })
                .thenWaitUntil(() -> h.assertTrue(reactor[0].machine().isFormed(),
                        "Waiting for the real heat chemical reactor; " + reactor[0].describe()))
                .thenExecute(() -> {
                    reactor[0].assertZeroHeat("the start of the physical phenolic chain");
                    assembler[0].assertIdle("the start of the physical phenolic chain");
                })
                // 1. Real LV assembler: coated board + 8 copper foil + 4 red alloy + 4 tin -> 2 substrate.
                .thenExecute(() -> assembler[0].load(
                        PhenolicContract.requiredAssembler(h, PhenolicContract.SUBSTRATE_RECIPE), false))
                .thenWaitUntil(() -> {
                    assembler[0].topUp();
                    var last = assembler[0].logic().getLastRecipe();
                    if (last != null && last.getId().equals(PhenolicContract.SUBSTRATE_RECIPE)) {
                        substrateApplied[0] = last;
                    }
                    h.assertTrue(assembler[0].count(
                                    PhenolicContract.substrate().getItem()) == 2,
                            "Waiting for two real impregnated substrates; " + assembler[0].describe());
                })
                .thenExecute(() -> {
                    h.assertTrue(substrateApplied[0] != null &&
                                    substrateApplied[0].duration == 100 &&
                                    substrateApplied[0].getInputEUt().getTotalEU() == 30,
                            "The substrate route must run 100 ticks at 30 EU/t, applied " +
                                    substrateApplied[0]);
                    assembler[0].assertEuUsed(3_000L, "the substrate route");
                    h.assertTrue(assembler[0].countIn(
                                    PhenolicContract.coatedBoard().getItem()) == 0 &&
                                    assembler[0].countIn(
                                            PhenolicContract.copperFoil().getItem()) == 0 &&
                                    assembler[0].countIn(
                                            PhenolicContract.redAlloyIngot().getItem()) == 0 &&
                                    assembler[0].countIn(
                                            PhenolicContract.tinIngot().getItem()) == 0,
                            "The substrate route must consume the coated board, copper foil, red alloy " +
                                    "and tin; " + assembler[0].describe());
                    reactor[0].loadItem(assembler[0].collect(
                            PhenolicContract.substrate().getItem(), 1));
                    reactor[0].loadItem(PhenolicContract.silverDust().copyWithCount(16));
                    reactor[0].fillFluid(GTMaterials.Methanol.getFluid(1_000));
                    reactor[0].heat(PhenolicTestRig.REACTOR_BANK, 573);
                })
                // 2. 573 K formaldehyde: 16 non-consumed silver + 1000 methanol -> 100 + 200.
                .thenWaitUntil(() -> {
                    var last = reactor[0].logic().getLastRecipe();
                    if (last != null && last.getId().equals(PhenolicContract.FORMALDEHYDE_RECIPE)) {
                        formaldehydeApplied[0] = last;
                    }
                    h.assertTrue(reactor[0].fluidOut(PhenolicContract.formaldehyde()) == 100 &&
                                    reactor[0].fluidOut(PhenolicContract.hydrogen()) == 200,
                            "Waiting for 100 mB formaldehyde and 200 mB hydrogen; " +
                                    reactor[0].describe());
                })
                .thenExecute(() -> {
                    h.assertTrue(formaldehydeApplied[0] != null &&
                                    formaldehydeApplied[0].duration == 100 &&
                                    HeatTestRig.heatInputOf(formaldehydeApplied[0]) == 20,
                            "The formaldehyde route must run 100 ticks at 20 HU/t, applied " +
                                    formaldehydeApplied[0]);
                    h.assertTrue(reactor[0].heatStored() == PhenolicTestRig.REACTOR_BANK - 2_000L,
                            "The 100-tick formaldehyde route must consume exactly 2000 HU, found " +
                                    reactor[0].heatStored() + " left; " + reactor[0].describe());
                    h.assertTrue(reactor[0].fluidIn(PhenolicContract.methanol()) == 0,
                            "The formaldehyde route must consume all 1000 mB methanol; " +
                                    reactor[0].describe());
                    reactor[0].assertCatalystStillThere(
                            PhenolicContract.silverDust().getItem(), 16);
                    FluidStack formaldehyde = reactor[0].collectFluid(
                            PhenolicContract.formaldehyde(), 100);
                    reactor[0].fillFluid(formaldehyde);
                    reactor[0].heat(PhenolicTestRig.REACTOR_BANK, 623);
                })
                // 3. No-tower gate: the earned 100 mB formaldehyde alone, in the fully charged
                //    623 K real reactor with no raw coal tar and no resin, must idle 60 real ticks
                //    without resin, board, HU loss or any recipe progress.
                .thenIdle(60)
                .thenExecute(() -> {
                    h.assertFalse(reactor[0].logic().isActive(),
                            "The 623 K reactor must not work without raw coal tar; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].logic().getProgress() == 0,
                            "The no-tar gate must not accumulate recipe progress; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].fluidIn(PhenolicContract.rawCoalTar()) == 0,
                            "The no-tar gate must run with no raw coal tar supplied; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].fluidIn(PhenolicContract.formaldehyde()) == 100,
                            "The no-tar gate must keep all 100 mB earned formaldehyde, found " +
                                    reactor[0].fluidIn(PhenolicContract.formaldehyde()) + " mB; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].fluidIn(PhenolicContract.phenolicResin()) == 0 &&
                                    reactor[0].fluidOut(PhenolicContract.phenolicResin()) == 0,
                            "The no-tar gate must produce no downstream resin; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].countOut(GTItems.PHENOLIC_BOARD.get()) == 0,
                            "The no-tar gate must produce no phenolic board; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].heatStored() == PhenolicTestRig.REACTOR_BANK &&
                                    reactor[0].temperature() == 623,
                            "The no-tar gate must leave the fully charged " +
                                    PhenolicTestRig.REACTOR_BANK + " HU / 623 K bank unchanged, " +
                                    "found " + reactor[0].heatStored() + " HU / " +
                                    reactor[0].temperature() + " K; " + reactor[0].describe());
                    reactor[0].fillFluid(CoalChemistryMaterials.RAW_COAL_TAR.getFluid(1_000));
                })
                // 4. 623 K resin: raw coal tar + formaldehyde -> 250 mB phenolic resin.
                .thenWaitUntil(() -> {
                    var last = reactor[0].logic().getLastRecipe();
                    if (last != null && last.getId().equals(PhenolicContract.RESIN_RECIPE)) {
                        resinApplied[0] = last;
                    }
                    h.assertTrue(reactor[0].fluidOut(PhenolicContract.phenolicResin()) == 250,
                            "Waiting for 250 mB real phenolic resin; " + reactor[0].describe());
                })
                .thenExecute(() -> {
                    h.assertTrue(resinApplied[0] != null && resinApplied[0].duration == 300 &&
                                    HeatTestRig.heatInputOf(resinApplied[0]) == 25,
                            "The resin route must run 300 ticks at 25 HU/t, applied " + resinApplied[0]);
                    h.assertTrue(reactor[0].heatStored() == PhenolicTestRig.REACTOR_BANK - 7_500L,
                            "The 300-tick resin route must consume exactly 7500 HU, found " +
                                    reactor[0].heatStored() + " left; " + reactor[0].describe());
                    h.assertTrue(reactor[0].fluidIn(PhenolicContract.rawCoalTar()) == 0 &&
                                    reactor[0].fluidIn(PhenolicContract.formaldehyde()) == 0,
                            "The resin route must consume the raw tar and formaldehyde; " +
                                    reactor[0].describe());
                    reactor[0].fillFluid(reactor[0].collectFluid(
                            PhenolicContract.phenolicResin(), 250));
                })
                // 5. 648 K board cure: 647 K must be inert, 648 K consumes and outputs exactly one.
                .thenExecute(() -> {
                    h.assertTrue(reactor[0].countIn(
                                    PhenolicContract.substrate().getItem()) == 1,
                            "The board cure must start with the one earned substrate; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].fluidIn(PhenolicContract.phenolicResin()) == 250,
                            "The board cure must start with 250 mB earned resin; " +
                                    reactor[0].describe());
                    reactor[0].heat(PhenolicTestRig.REACTOR_BANK, 647);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertFalse(reactor[0].logic().isActive(),
                            "647 K (one kelvin below the contract) must not start the 648 K cure; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].countOut(GTItems.PHENOLIC_BOARD.get()) == 0,
                            "647 K must not produce a board; " + reactor[0].describe());
                    h.assertTrue(reactor[0].countIn(
                                    PhenolicContract.substrate().getItem()) == 1 &&
                                    reactor[0].fluidIn(PhenolicContract.phenolicResin()) == 250 &&
                                    reactor[0].heatStored() == PhenolicTestRig.REACTOR_BANK,
                            "647 K must not consume the substrate, the resin or any HU; " +
                                    reactor[0].describe());
                    reactor[0].heat(PhenolicTestRig.REACTOR_BANK, 648);
                })
                .thenWaitUntil(() -> h.assertTrue(
                        reactor[0].countOut(GTItems.PHENOLIC_BOARD.get()) == 1,
                        "Waiting for exactly one real 648 K phenolic board; " + reactor[0].describe()))
                .thenExecute(() -> {
                    h.assertTrue(reactor[0].countOut(GTItems.PHENOLIC_BOARD.get()) == 1,
                            "The 648 K cure must output exactly one board, no duplicate; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].heatStored() == PhenolicTestRig.REACTOR_BANK - 6_000L,
                            "The 200-tick board cure must consume exactly 6000 HU, found " +
                                    reactor[0].heatStored() + " left; " + reactor[0].describe());
                    h.assertTrue(reactor[0].countIn(
                                    PhenolicContract.substrate().getItem()) == 0 &&
                                    reactor[0].fluidIn(PhenolicContract.phenolicResin()) == 0,
                            "The board cure must consume its one substrate and 250 mB resin; " +
                                    reactor[0].describe());
                    reactor[0].assertCatalystStillThere(
                            PhenolicContract.silverDust().getItem(), 16);
                    h.assertTrue(assembler[0].count(
                                    PhenolicContract.substrate().getItem()) == 1,
                            "The second earned substrate must stay in the real assembler; " +
                                    assembler[0].describe());
                    h.assertTrue(reactor[0].machine().isFormed() &&
                                    assembler[0].isPlaced(),
                            "Both real machines must remain placed and formed; " +
                                    reactor[0].describe() + " / " + assembler[0].describe());
                    reactor[0].collectItem(GTItems.PHENOLIC_BOARD.get(), 1);
                })
                .thenSucceed();
    }

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_hu", timeoutTicks = 6_000)
    public static void theBoardCureRejects647KAndFinishesAfterAMidRecipeHuCut(GameTestHelper h) {
        PhenolicContract.assertMaterialRegistered(h);
        PhenolicTestRig.Reactor[] reactor = new PhenolicTestRig.Reactor[1];
        int[] cutProgress = new int[1];
        int[] restoreProgress = new int[1];

        h.startSequence()
                .thenExecute(() -> reactor[0] = new PhenolicTestRig.Reactor(h, PhenolicTestRig.REACTOR))
                .thenWaitUntil(() -> h.assertTrue(reactor[0].machine().isFormed(),
                        "Waiting for the real heat chemical reactor; " + reactor[0].describe()))
                .thenExecute(() -> {
                    reactor[0].assertZeroHeat("the board HU test start");
                    reactor[0].loadItem(PhenolicContract.substrate());
                    reactor[0].fillFluid(PhenolicTrial.PHENOLIC_RESIN.getFluid(250));
                    reactor[0].heat(PhenolicTestRig.REACTOR_BANK, 647);
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    h.assertFalse(reactor[0].logic().isActive(),
                            "647 K must not run the 648 K cure; " + reactor[0].describe());
                    h.assertTrue(reactor[0].countOut(GTItems.PHENOLIC_BOARD.get()) == 0 &&
                                    reactor[0].countIn(PhenolicContract.substrate().getItem()) == 1 &&
                                    reactor[0].fluidIn(PhenolicContract.phenolicResin()) == 250,
                            "647 K must not produce a board or consume the substrate/resin; " +
                                    reactor[0].describe());
                    reactor[0].heat(PhenolicTestRig.REACTOR_BANK, 648);
                })
                .thenWaitUntil(() -> h.assertTrue(reactor[0].logic().getProgress() >= 20,
                        "Waiting for the 648 K board cure to pass 20 working ticks; " +
                                reactor[0].describe()))
                .thenExecute(() -> {
                    cutProgress[0] = reactor[0].logic().getProgress();
                    reactor[0].heat(0L, 648);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    restoreProgress[0] = reactor[0].logic().getProgress();
                    h.assertTrue(restoreProgress[0] <= cutProgress[0],
                            "Cutting HU during the cure must not advance the recipe, was " +
                                    cutProgress[0] + " now " + restoreProgress[0] + "; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].countOut(GTItems.PHENOLIC_BOARD.get()) == 0,
                            "Cutting HU during the cure must not output a board; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].countIn(PhenolicContract.substrate().getItem()) == 0 &&
                                    reactor[0].fluidIn(PhenolicContract.phenolicResin()) == 0,
                            "The interrupted cure must have consumed its inputs exactly once; " +
                                    reactor[0].describe());
                    h.assertTrue(reactor[0].heatStored() == 0L,
                            "The cut cure must remain at exactly zero HU; " + reactor[0].describe());
                    reactor[0].heat(PhenolicTestRig.REACTOR_BANK, 648);
                })
                .thenWaitUntil(() -> h.assertTrue(
                        reactor[0].countOut(GTItems.PHENOLIC_BOARD.get()) == 1,
                        "Waiting for exactly one board after restoring HU; " + reactor[0].describe()))
                .thenIdle(20)
                .thenExecute(() -> {
                    h.assertTrue(reactor[0].countOut(GTItems.PHENOLIC_BOARD.get()) == 1,
                            "Restoring HU must finish exactly one board and never duplicate it; " +
                                    reactor[0].describe());
                    long stored = reactor[0].heatStored();
                    long expected = PhenolicTestRig.REACTOR_BANK -
                            (200L - restoreProgress[0]) * 30L;
                    h.assertTrue(Math.abs(stored - expected) <= 30L,
                            "After the restore the remaining " + (200 - restoreProgress[0]) +
                                    " working ticks must consume 30 HU/t (expected about " +
                                    expected + " HU, found " + stored + "); " + reactor[0].describe());
                    h.assertTrue(reactor[0].machine().isFormed(),
                            "The real reactor must stay formed after the cut and restore; " +
                                    reactor[0].describe());
                    reactor[0].collectItem(GTItems.PHENOLIC_BOARD.get(), 1);
                })
                .thenSucceed();
    }

    @GameTest(template = PhenolicTestRig.TEMPLATE, batch = "phenolic_preheat", timeoutTicks = 6_000)
    public static void theRealPreheatedProducerDrivesTheFormaldehydeRoute(GameTestHelper h) {
        PhenolicContract.assertMaterialRegistered(h);
        PrimitiveThermalRig.ProducerRig[] producer = new PrimitiveThermalRig.ProducerRig[1];
        PhenolicTestRig.Reactor[] reactor = new PhenolicTestRig.Reactor[1];
        GTRecipe[] applied = new GTRecipe[1];

        h.startSequence()
                .thenExecute(() -> producer[0] = PrimitiveThermalRig.buildProducer(h,
                        PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID, new BlockPos(4, 2, 2),
                        List.of(new BlockPos(5, 2, 3))))
                .thenWaitUntil(() -> h.assertTrue(producer[0].machine().isFormed(),
                        "Waiting for the real high-pressure producer; " + producer[0].describe()))
                .thenExecute(() -> producer[0].load(new ItemStack(Items.COAL, 8)))
                .thenWaitUntil(() -> h.assertTrue(
                        producer[0].machine().getTemperature() >= 873,
                        "Preheating the real producer before the reactor is installed; " +
                                producer[0].describe()))
                .thenExecute(() -> {
                    h.assertTrue(producer[0].bank().getHeatStored() > 0 &&
                                    producer[0].bank().getTemperature() == 873,
                            "The preheated producer must hold real HU at 873 K; " +
                                    producer[0].describe());
                    // Preheat-before-connect: only now install the consumer.
                    reactor[0] = new PhenolicTestRig.Reactor(h, PhenolicTestRig.REACTOR);
                })
                .thenWaitUntil(() -> h.assertTrue(reactor[0].machine().isFormed(),
                        "Waiting for the reactor after the real preheat; " + reactor[0].describe()))
                .thenWaitUntil(() -> h.assertTrue(
                        reactor[0].machine().getTemperature() >= 800 &&
                                reactor[0].heatStored() > 0,
                        "The reactor must receive the real preheated HU/temperature; " +
                                reactor[0].describe()))
                .thenExecute(() -> {
                    h.assertTrue(reactor[0].temperature() == 873,
                            "The reactor bank must adopt the 873 K source temperature, found " +
                                    reactor[0].temperature() + " K; " + reactor[0].describe());
                    reactor[0].loadItem(PhenolicContract.silverDust().copyWithCount(16));
                    reactor[0].fillFluid(GTMaterials.Methanol.getFluid(1_000));
                })
                .thenWaitUntil(() -> {
                    var last = reactor[0].logic().getLastRecipe();
                    if (last != null && last.getId().equals(PhenolicContract.FORMALDEHYDE_RECIPE)) {
                        applied[0] = last;
                    }
                    h.assertTrue(reactor[0].fluidOut(PhenolicContract.formaldehyde()) == 100 &&
                                    reactor[0].fluidOut(PhenolicContract.hydrogen()) == 200,
                            "Waiting for the real 873 K formaldehyde batch; " +
                                    reactor[0].describe());
                })
                .thenExecute(() -> {
                    h.assertTrue(applied[0] != null,
                            "The preheated reactor must actually run the formaldehyde recipe; " +
                                    reactor[0].describe());
                    h.assertTrue(applied[0].duration == 90,
                            "At 873 K the 573 K / 100-tick formaldehyde recipe must take 90 ticks " +
                                    "through the real 200 K speed bonus, applied duration " +
                                    applied[0].duration);
                    h.assertTrue(HeatTestRig.heatInputOf(applied[0]) == 20,
                            "The 873 K batch must still declare 20 HU/t, found " +
                                    HeatTestRig.heatInputOf(applied[0]));
                    reactor[0].assertCatalystStillThere(
                            PhenolicContract.silverDust().getItem(), 16);
                    h.assertTrue(reactor[0].fluidIn(PhenolicContract.methanol()) == 0,
                            "The preheated batch must consume the 1000 mB methanol; " +
                                    reactor[0].describe());
                    h.assertTrue(producer[0].bank().getHeatStored() > 0 ||
                                    producer[0].machine().isBurning(),
                            "The real producer must still be burning or holding heat after the batch; " +
                                    producer[0].describe());
                })
                .thenSucceed();
    }
}
