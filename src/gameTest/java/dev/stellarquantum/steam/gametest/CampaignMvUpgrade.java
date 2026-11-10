package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.PhenolicTrial;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/**
 * Post-first-MV phenolic upgrade of the isolated circuit campaign.
 *
 * <p>This stage reuses the two real blocks {@link CampaignMvParts} left in the world: the existing
 * steam-powered LV assembler at {@code (56,3,49)} and its adjacent real LV steam turbine at
 * {@code (56,3,48)}. It proves the addon shortcut
 * {@code assembler/phenolic/board_from_wood} is a genuine gate: powered by real banked steam and
 * holding the board's full 1,800 EU, with one wood dust and 50 mB glue loaded but no real MV circuit
 * the machine stays blocked; after the earned first
 * {@code ELECTRONIC_CIRCUIT_MV} is placed in a real item input slot the same machine runs 60 ticks
 * at 30 EU/t, consumes only the wood dust and glue, and retains the circuit untouched.</p>
 *
 * <p>The turbine is refilled only with the steam it actually burns, withdrawn from the finite
 * campaign ledger. No energy, fluid, item or output is created or set directly.</p>
 */
public final class CampaignMvUpgrade {

    /** The real LV assembler CampaignMvParts placed and used for its own diode batch. */
    private static final BlockPos ASSEMBLER = new BlockPos(56, 3, 49);
    /** The real LV steam turbine directly north of that assembler, facing it. */
    private static final BlockPos TURBINE = new BlockPos(56, 3, 48);

    private static final int WOOD_DUST = 1;
    private static final int GLUE_MB = 50;
    private static final int BOARD_DURATION = 60;
    private static final long BOARD_EU = 30L;
    /** The full energy the board recipe draws: 60 ticks at 30 EU/t. */
    private static final long BOARD_TOTAL_EU = BOARD_DURATION * BOARD_EU;
    /** Twenty ticks is long enough for GT to prove it will never start the gated recipe. */
    private static final int BLOCKED_PROBE_TICKS = 20;

    private CampaignMvUpgrade() {}

    public static void append(GameTestSequence q, CampaignStock s) {
        Stage[] stage = new Stage[1];
        CampaignPhenolicSupport.Steps c = new CampaignPhenolicSupport.Steps(q, s.h);
        c.exec(() -> {
            try {
                stage[0] = Stage.build(s);
            } catch (RuntimeException failure) {
                GTCEu.LOGGER.error("CampaignMvUpgrade could not inspect the existing LV assembler", failure);
                throw new IllegalStateException("CampaignMvUpgrade setup: " + failure.getMessage(), failure);
            }
        });
        c.exec(() -> stage[0].startBlockedProbe());
        c.waitFor("the existing LV assembler to bank the board's " + BOARD_TOTAL_EU
                        + " EU from real banked steam",
                () -> stage[0].awaitBlockedPower());
        c.exec(() -> stage[0].loadBlockedProbeInputs());
        c.waitFor("the same LV assembler to reject the board shortcut without a real MV circuit",
                () -> stage[0].blockedProbe());
        c.exec(() -> stage[0].startWithCircuit());
        c.waitFor("one real phenolic board from the existing LV assembler", () -> stage[0].boardDone());
        c.exec(() -> stage[0].finish());
    }

    private static final class Stage {

        private final CampaignStock s;
        private final GameTestHelper h;
        private final SimpleGeneratorMachine turbine;
        private final SimpleTieredMachine assembler;

        private final int woodDustBefore;
        private final int glueBefore;
        private final int mvBefore;
        private final int boardBefore;
        private final int steamBefore;

        private String phase = "";
        private int phaseTicks;
        private int steamDrawn;
        private int turbineLevel = -1;
        private long blockedStart;
        private boolean blockedPassed;
        private boolean circuitTaken;
        /**
         * The recipe the board phase actually applied to the existing assembler, captured while the
         * machine still worked. GTM clears {@code getLastRecipe()} at idle, so the finish audit
         * reads this local snapshot; it is cleared before every phase load so the blocked probe or
         * an earlier batch can never be reused.
         */
        private GTRecipe applied;

        private Stage(CampaignStock s, SimpleGeneratorMachine turbine, SimpleTieredMachine assembler,
                      int woodDustBefore, int glueBefore, int mvBefore, int boardBefore, int steamBefore) {
            this.s = s;
            this.h = s.h;
            this.turbine = turbine;
            this.assembler = assembler;
            this.woodDustBefore = woodDustBefore;
            this.glueBefore = glueBefore;
            this.mvBefore = mvBefore;
            this.boardBefore = boardBefore;
            this.steamBefore = steamBefore;
        }

        private static Stage build(CampaignStock s) {
            GameTestHelper h = s.h;
            h.assertTrue(PhenolicTrial.enabled(),
                    "The MV phenolic upgrade needs -D" + PhenolicTrial.PROPERTY + "=true");
            assertRecipe(h);

            SimpleGeneratorMachine turbine = CampaignPhenolicSupport.machine(h, TURBINE,
                    SimpleGeneratorMachine.class, "existing LV steam turbine");
            SimpleTieredMachine assembler = CampaignPhenolicSupport.machine(h, ASSEMBLER,
                    SimpleTieredMachine.class, "existing LV assembler");
            h.assertTrue(assembler.energyContainer.getInputVoltage() == 32
                            && turbine.energyContainer.getOutputVoltage() == 32,
                    "The existing rig must run at real LV 32 V, assembler="
                            + assembler.energyContainer.getInputVoltage() + " V, turbine="
                            + turbine.energyContainer.getOutputVoltage() + " V");
            CampaignPhenolicSupport.aim(s, turbine, assembler, Direction.SOUTH, "LV assembler");

            h.assertTrue(assembler.getCircuitInventory().getStackInSlot(0).isEmpty(),
                    "The assembler program must be empty so only the real earned MV circuit gates the "
                            + "shortcut, found " + assembler.getCircuitInventory().getStackInSlot(0));
            for (int slot = 0; slot < assembler.importItems.getSlots(); slot++) {
                h.assertTrue(assembler.importItems.getStackInSlot(slot).isEmpty(),
                        "The existing LV assembler input slot " + slot + " must be empty, found "
                                + assembler.importItems.getStackInSlot(slot));
            }
            h.assertTrue(CampaignPhenolicSupport.itemAmount(assembler,
                            CampaignPhenolicSupport.phenolicBoardId()) == 0,
                    "The existing LV assembler must start with no phenolic board in its output");
            h.assertTrue(CampaignPhenolicSupport.fluidAmount(assembler.importFluids,
                            CampaignPhenolicSupport.glueId()) == 0,
                    "The existing LV assembler glue tank must be empty");

            int mv = s.count(CampaignPhenolicSupport.mvCircuitId());
            h.assertTrue(mv == 1,
                    "CampaignHeat.appendMv must leave exactly one earned MV circuit for this upgrade, found " + mv);
            h.assertTrue(s.count(CampaignPhenolicSupport.woodDustId()) >= WOOD_DUST,
                    "The bank must hold one wood dust, found " + s.count(CampaignPhenolicSupport.woodDustId()));
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.glueId()) >= GLUE_MB,
                    "The bank must hold " + GLUE_MB + " mB of real glue, found "
                            + s.fluidCount(CampaignPhenolicSupport.glueId()));

            return new Stage(s, turbine, assembler,
                    s.count(CampaignPhenolicSupport.woodDustId()),
                    s.fluidCount(CampaignPhenolicSupport.glueId()), mv,
                    s.count(CampaignPhenolicSupport.phenolicBoardId()),
                    s.fluidCount(CampaignPhenolicSupport.STEAM));
        }

        // ---------------------------------------------------------------------------------------
        // Blocked probe, then the same real machine with the earned circuit
        // ---------------------------------------------------------------------------------------

        private void startBlockedProbe() {
            beginPhase("blocked power");
            applied = null;
            h.assertTrue(!assembler.getRecipeLogic().isWorking(),
                    "The existing LV assembler must be idle before the blocked probe");
            h.assertTrue(assembler.energyContainer.getInputVoltage() == 32
                            && turbine.energyContainer.getOutputVoltage() == 32,
                    "The blocked probe must reuse the existing real LV 32 V rig, assembler="
                            + assembler.energyContainer.getInputVoltage() + " V, turbine="
                            + turbine.energyContainer.getOutputVoltage() + " V");
            long capacity = assembler.energyContainer.getEnergyCapacity();
            h.assertTrue(capacity >= BOARD_TOTAL_EU,
                    "The existing LV assembler buffer must hold the board's full " + BOARD_TOTAL_EU
                            + " EU, capacity " + capacity + " EU");
        }

        /**
         * Banks the board's full 1,800 EU in the existing assembler before any input is loaded, using
         * only the steam the real turbine burns from the finite campaign ledger. A machine that
         * cannot even afford the recipe must never be used to prove the MV circuit is the gate.
         */
        private void awaitBlockedPower() {
            tick();
            tickTurbine();
            long stored = assembler.energyContainer.getEnergyStored();
            h.assertTrue(turbine.importFluids.getFluidInTank(0).getAmount() > 0,
                    "The existing LV turbine must be fed real banked steam before the blocked input");
            waitFor(stored >= BOARD_TOTAL_EU,
                    "Waiting for the existing LV turbine to bank " + BOARD_TOTAL_EU
                            + " EU in the existing LV assembler, found " + stored + " EU");
        }

        private void loadBlockedProbeInputs() {
            beginPhase("blocked without circuit");
            long stored = assembler.energyContainer.getEnergyStored();
            h.assertTrue(stored >= BOARD_TOTAL_EU,
                    "The existing LV assembler must hold the board's full " + BOARD_TOTAL_EU
                            + " EU before the blocked input, found " + stored + " EU");
            h.assertTrue(!assembler.getRecipeLogic().isWorking(),
                    "The existing LV assembler must be idle before the blocked input");
            ItemStack woodDust = s.take(CampaignPhenolicSupport.woodDustId(), WOOD_DUST);
            h.assertTrue(woodDust != null && woodDust.getCount() == WOOD_DUST
                            && woodDust.is(CampaignPhenolicSupport.woodDustItem()),
                    "The bank must supply one wood dust, found " + woodDust);
            h.assertTrue(assembler.importItems.insertItem(0, woodDust, false).isEmpty(),
                    "The existing LV assembler rejected the wood dust");
            FluidStack glue = s.takeFluid(CampaignPhenolicSupport.glueId(), GLUE_MB);
            h.assertTrue(glue != null && glue.getAmount() == GLUE_MB,
                    "The bank must supply " + GLUE_MB + " mB of real glue, found " + glue);
            h.assertTrue(assembler.importFluids.fill(glue, FluidAction.EXECUTE) == GLUE_MB,
                    "The existing LV assembler rejected the glue");
            for (int slot = 0; slot < assembler.importItems.getSlots(); slot++) {
                h.assertFalse(assembler.importItems.getStackInSlot(slot)
                                .is(CampaignPhenolicSupport.mvCircuitItem()),
                        "No real MV circuit may be loaded during the blocked probe, found slot " + slot);
            }
            blockedStart = h.getTick();
        }

        private void blockedProbe() {
            tick();
            tickTurbine();
            int elapsed = (int) (h.getTick() - blockedStart);
            long stored = assembler.energyContainer.getEnergyStored();
            h.assertTrue(stored >= BOARD_TOTAL_EU,
                    "The powered blocked probe must keep the board's full " + BOARD_TOTAL_EU
                            + " EU available, found " + stored + " EU: " + describeAssembler());
            h.assertTrue(!assembler.getRecipeLogic().isWorking(),
                    "The board shortcut must not start without the earned MV circuit: "
                            + describeAssembler());
            h.assertTrue(assembler.getRecipeLogic().getProgress() == 0,
                    "The rejected board shortcut must leave zero progress, found "
                            + assembler.getRecipeLogic().getProgress() + ": " + describeAssembler());
            h.assertTrue(CampaignPhenolicSupport.itemAmount(assembler,
                            CampaignPhenolicSupport.phenolicBoardId()) == 0,
                    "The powered blocked probe must produce no phenolic board: "
                            + describeAssembler());
            int woodDust = importedItemAmount(CampaignPhenolicSupport.woodDustId());
            h.assertTrue(woodDust == WOOD_DUST,
                    "The powered blocked probe must keep exactly " + WOOD_DUST
                            + " wood dust in the existing assembler, found " + woodDust + ": "
                            + describeAssembler());
            int glue = CampaignPhenolicSupport.fluidAmount(assembler.importFluids,
                    CampaignPhenolicSupport.glueId());
            h.assertTrue(glue == GLUE_MB,
                    "The powered blocked probe must keep exactly " + GLUE_MB
                            + " mB of real glue in the existing assembler, found " + glue + " mB: "
                            + describeAssembler());
            int mv = importedItemAmount(CampaignPhenolicSupport.mvCircuitId());
            h.assertTrue(mv == 0,
                    "No authentic MV circuit may enter the blocked probe, found " + mv + ": "
                            + describeAssembler());
            if (elapsed >= BLOCKED_PROBE_TICKS) blockedPassed = true;
            waitFor(blockedPassed, "Waiting " + BLOCKED_PROBE_TICKS
                    + " ticks with wood dust and glue but no MV circuit, elapsed " + elapsed);
        }

        private void startWithCircuit() {
            beginPhase("board with the first MV circuit");
            applied = null;
            h.assertTrue(blockedPassed,
                    "The blocked-without-circuit probe must complete before the real circuit is inserted");
            h.assertTrue(CampaignPhenolicSupport.machine(h, ASSEMBLER, SimpleTieredMachine.class,
                            "existing LV assembler") == assembler
                            && CampaignPhenolicSupport.machine(h, TURBINE, SimpleGeneratorMachine.class,
                                    "existing LV steam turbine") == turbine
                            && assembler.energyContainer.getInputVoltage() == 32
                            && turbine.energyContainer.getOutputVoltage() == 32,
                    "The earned-circuit phase must reuse the same real LV 32 V assembler and turbine");
            h.assertTrue(assembler.getCircuitInventory().getStackInSlot(0).isEmpty(),
                    "The assembler program must stay empty; the gate is the real MV circuit item");
            ItemStack circuit = s.take(CampaignPhenolicSupport.mvCircuitId(), 1);
            h.assertTrue(circuit != null && circuit.getCount() == 1
                            && circuit.is(CampaignPhenolicSupport.mvCircuitItem()),
                    "The bank must supply the one earned MV circuit, found " + circuit);
            h.assertTrue(assembler.importItems.insertItem(1, circuit, false).isEmpty(),
                    "The existing LV assembler rejected the earned MV circuit");
            circuitTaken = true;
            GTCEu.LOGGER.info("CampaignMvUpgrade inserted the first earned MV circuit into the existing LV "
                    + "assembler at {}; the same machine was blocked without it", ASSEMBLER);
        }

        private void boardDone() {
            tick();
            applied = CampaignPhenolicSupport.captureApplied(applied, assembler.getRecipeLogic());
            tickTurbine();
            int made = CampaignPhenolicSupport.itemAmount(assembler, CampaignPhenolicSupport.phenolicBoardId());
            waitFor(!assembler.getRecipeLogic().isWorking() && made == 1,
                    "Waiting for one real phenolic board from the existing LV assembler, found " + made
                            + " (" + describeAssembler() + ")");
        }

        private void finish() {
            CampaignPhenolicSupport.assertAppliedAssembler(h, applied,
                    "assembler/phenolic/board_from_wood", BOARD_DURATION, BOARD_EU);
            int made = CampaignPhenolicSupport.drainToBank(s, assembler,
                    CampaignPhenolicSupport.phenolicBoardId());
            h.assertTrue(made == 1,
                    "The addon board shortcut must release exactly one phenolic board, drained " + made);
            h.assertTrue(s.count(CampaignPhenolicSupport.phenolicBoardId()) == boardBefore + 1,
                    "The bank must hold exactly one new native board: " + boardBefore + " -> "
                            + s.count(CampaignPhenolicSupport.phenolicBoardId()));

            h.assertTrue(s.count(CampaignPhenolicSupport.woodDustId()) == woodDustBefore - WOOD_DUST,
                    "The wood-dust ledger must close: " + woodDustBefore + " -> "
                            + s.count(CampaignPhenolicSupport.woodDustId()));
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.glueId()) == glueBefore - GLUE_MB,
                    "The glue ledger must close: " + glueBefore + " -> "
                            + s.fluidCount(CampaignPhenolicSupport.glueId()));
            h.assertTrue(CampaignPhenolicSupport.fluidAmount(assembler.importFluids,
                            CampaignPhenolicSupport.glueId()) == 0,
                    "The shortcut must consume all " + GLUE_MB + " mB of glue");

            // The earned circuit is a chance-zero catalyst: it must still be in the real bus and
            // then return to the bank so the campaign still ends with its one first MV circuit.
            h.assertTrue(circuitTaken, "The earned MV circuit must have been loaded");
            ItemStack retained = assembler.importItems.getStackInSlot(1);
            h.assertTrue(retained.getCount() == 1 && retained.is(CampaignPhenolicSupport.mvCircuitItem()),
                    "The earned MV circuit must be retained by the shortcut, found " + retained);
            // The assembler's input handler is IO.IN, so its public extractItem enforces the
            // automation OUT route and refuses this read. extractItemInternal is GTM's real
            // input-menu/player extraction path into the same slot storage.
            ItemStack extracted = assembler.importItems.extractItemInternal(1, 1, false);
            h.assertTrue(extracted.getCount() == 1 && extracted.is(CampaignPhenolicSupport.mvCircuitItem()),
                    "The retained earned MV circuit must be extractable, found " + extracted);
            s.put(extracted);
            h.assertTrue(s.count(CampaignPhenolicSupport.mvCircuitId()) == mvBefore,
                    "The bank must keep exactly its one earned MV circuit, " + mvBefore + " -> "
                            + s.count(CampaignPhenolicSupport.mvCircuitId()));
            h.assertTrue(assembler.importItems.getStackInSlot(1).isEmpty(),
                    "The real input-menu extraction must leave the assembler input slot empty, found "
                            + assembler.importItems.getStackInSlot(1));
            h.assertTrue(assembler.getCircuitInventory().getStackInSlot(0).isEmpty(),
                    "The assembler program must remain empty, found "
                            + assembler.getCircuitInventory().getStackInSlot(0));
            h.assertTrue(assembler.importItems.getStackInSlot(0).isEmpty(),
                    "The shortcut must consume the wood dust, found "
                            + assembler.importItems.getStackInSlot(0));

            h.assertTrue(steamDrawn > 0, "The real LV steam turbine must burn bank steam");
            h.assertTrue(s.fluidCount(CampaignPhenolicSupport.STEAM) == steamBefore - steamDrawn,
                    "The steam ledger must close: " + steamBefore + " -> "
                            + s.fluidCount(CampaignPhenolicSupport.STEAM) + " with " + steamDrawn + " mB drawn");
            h.assertTrue(CampaignPhenolicSupport.machine(h, ASSEMBLER, SimpleTieredMachine.class,
                            "existing LV assembler") == assembler,
                    "The same real LV assembler must remain in the world at " + ASSEMBLER);
            GTCEu.LOGGER.info("CampaignMvUpgrade ran the addon board shortcut at 30 EU/t on the existing "
                            + "LV assembler, consumed one wood dust and {} mB of glue, and retained the "
                            + "first earned MV circuit", GLUE_MB);
        }

        // ---------------------------------------------------------------------------------------
        // Probes
        // ---------------------------------------------------------------------------------------

        private void tickTurbine() {
            steamDrawn += CampaignPhenolicSupport.refill(s, turbine, turbineLevel);
            turbineLevel = turbine.importFluids.getFluidInTank(0).getAmount();
        }

        /** Counts one item id physically inside the existing assembler's input handler. */
        private int importedItemAmount(String id) {
            int total = 0;
            for (int slot = 0; slot < assembler.importItems.getSlots(); slot++) {
                ItemStack stack = assembler.importItems.getStackInSlot(slot);
                if (!stack.isEmpty() && id.equals(CampaignPhenolicSupport.itemId(stack.getItem()))) {
                    total += stack.getCount();
                }
            }
            return total;
        }

        private void tick() {
            if (++phaseTicks > 20_000) {
                throw new IllegalStateException("CampaignMvUpgrade exceeded 20,000 ticks in phase '"
                        + phase + "': " + describeAssembler());
            }
        }

        private void waitFor(boolean condition, String message) {
            if (!condition) throw new GameTestAssertException(message + " (" + describeAssembler() + ")");
        }

        private void beginPhase(String name) {
            phase = name;
            phaseTicks = 0;
        }

        private String describeAssembler() {
            var logic = assembler.getRecipeLogic();
            GTRecipe last = logic.getLastRecipe();
            return "phase=" + phase + " ticks=" + phaseTicks
                    + " assembler=" + logic.getStatus()
                    + (last == null ? "" : " " + last.getId().getPath()) + " "
                    + logic.getProgress() + "/" + logic.getMaxProgress()
                    + " turbineSteam=" + turbine.importFluids.getFluidInTank(0).getAmount() + " mB"
                    + " slots=[" + assembler.importItems.getStackInSlot(0) + ", "
                    + assembler.importItems.getStackInSlot(1) + "]"
                    + " circuitInventory=" + assembler.getCircuitInventory().getStackInSlot(0)
                    + " bank[mv=" + s.count(CampaignPhenolicSupport.mvCircuitId())
                    + ", board=" + s.count(CampaignPhenolicSupport.phenolicBoardId())
                    + ", woodDust=" + s.count(CampaignPhenolicSupport.woodDustId())
                    + ", glue=" + s.fluidCount(CampaignPhenolicSupport.glueId()) + " mB"
                    + ", steam=" + s.fluidCount(CampaignPhenolicSupport.STEAM) + " mB]";
        }

        // ---------------------------------------------------------------------------------------
        // Loaded shortcut law
        // ---------------------------------------------------------------------------------------

        private static void assertRecipe(GameTestHelper h) {
            GTRecipe recipe = CoalTestRig.recipe(h, "assembler/phenolic/board_from_wood");
            h.assertTrue(recipe.getType() == GTRecipeTypes.ASSEMBLER_RECIPES,
                    "assembler/phenolic/board_from_wood must be an assembler recipe, found "
                            + recipe.getType());
            h.assertTrue(recipe.duration == BOARD_DURATION
                            && recipe.getInputEUt().getTotalEU() == BOARD_EU,
                    "The board shortcut must run " + BOARD_DURATION + " ticks at " + BOARD_EU
                            + " EU/t, found " + recipe.duration + "t at "
                            + recipe.getInputEUt().getTotalEU() + " EU/t");
            h.assertTrue(CoalTestRig.inputItem(recipe, CampaignPhenolicSupport.woodDustItem()) == WOOD_DUST,
                    "The shortcut must consume one wood dust, found "
                            + CoalTestRig.inputItem(recipe, CampaignPhenolicSupport.woodDustItem()));
            h.assertTrue(CoalTestRig.inputFluid(recipe, GTMaterials.Glue.getFluid(1).getFluid()) == GLUE_MB,
                    "The shortcut must consume " + GLUE_MB + " mB of glue, found "
                            + CoalTestRig.inputFluid(recipe, GTMaterials.Glue.getFluid(1).getFluid()));
            h.assertTrue(CoalTestRig.outputItem(recipe, GTItems.PHENOLIC_BOARD.get()) == 1,
                    "The shortcut must output one phenolic board, found "
                            + CoalTestRig.outputItem(recipe, GTItems.PHENOLIC_BOARD.get()));
            h.assertTrue(CampaignPhenolicSupport.hasRetainedCatalyst(recipe, GTItems.ELECTRONIC_CIRCUIT_MV.get()),
                    "The shortcut must declare the earned electronic MV circuit as a non-consumed catalyst");
        }
    }
}
