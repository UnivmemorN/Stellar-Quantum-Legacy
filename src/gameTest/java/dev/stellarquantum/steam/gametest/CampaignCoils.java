package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * The smallest runnable aluminium-stage sub-test: one real LV extractor recovers molten tin alloy
 * from solid tin alloy ingots and one real LV assembler turns it, with cupronickel double wire and
 * bronze foil, into 16 primary cupronickel coil blocks at 200 t / 30 EU per batch.
 *
 * <p>The same placed LV assembler then runs the native {@code gtceu:assembler/voltage_coil_lv}
 * recipe twice, with its own LV steam turbine still attached, and banks 2 LV voltage coils: one
 * magnetised iron rod plus 16 steel fine wires per batch, gated on the player-programmable
 * integrated circuit 1, at the loaded recipe's own 200 t / 30 EU. The circuit is written through
 * the real machine's circuit configuration slot (the same player path the LV bender uses) and is
 * never spent.</p>
 *
 * <p>Every machine is crafted through the real workbench by {@link CampaignStock#make}, every
 * machine input is taken from the finite bank, every product is drained from a placed machine's
 * real export handler, and steam is taken from {@code s.takeFluid} with any remainder returned via
 * {@code s.putFluid}. No energy, recipe, progress or output is injected or mutated.</p>
 */
public final class CampaignCoils {

    private static final String STEAM_ID = "gtceu:steam";

    // Separated LV rigs, each machine backed by its own LV steam turbine.
    private static final BlockPos EXTRACTOR = new BlockPos(48, 4, 16);
    private static final BlockPos EXTRACTOR_TURBINE = new BlockPos(48, 4, 17);
    private static final BlockPos ASSEMBLER = new BlockPos(59, 4, 16);
    private static final BlockPos ASSEMBLER_TURBINE = new BlockPos(59, 4, 17);

    private static final int INGOTS = 16;
    private static final int MB_PER_INGOT = 144;
    private static final int MOLTEN_MB = INGOTS * MB_PER_INGOT;
    private static final int BATCHES = 16;
    private static final int WIRES = 8;
    private static final int FOILS = 8;
    private static final int COIL_TICKS = 200;
    private static final int COIL_EUT = 30;
    /**
     * Native {@code gtceu:assembler/voltage_coil_lv} output per run, and how many runs the stage
     * performs on the already-installed LV assembler.
     */
    private static final int VOLTAGE_COILS = 2;
    private static final int MAGNETIC_RODS_PER_COIL = 1;
    private static final int FINE_WIRES_PER_COIL = 16;
    private static final int VOLTAGE_COIL_TICKS = 200;
    private static final int VOLTAGE_COIL_EUT = 30;
    /** The player-facing ghost circuit program the native voltage coil recipe is gated on. */
    private static final int VOLTAGE_COIL_CIRCUIT = 1;
    /** Bound on each wait phase. */
    private static final int PHASE_DEADLINE_TICKS = 6_000;

    private CampaignCoils() {}

    /**
     * Appends the whole coil stage: extract all tin alloy, run 16 real assembler cupronickel
     * batches, then 2 real assembler LV voltage coil batches on the same machine. On return the
     * shared bank holds exactly 16 primary cupronickel coil blocks and 2 LV voltage coils.
     */
    public static void append(GameTestSequence q, CampaignStock s) {
        Stage[] stage = new Stage[1];
        q.thenExecute(() -> {
            try {
                stage[0] = Stage.build(s);
            } catch (RuntimeException failure) {
                GTCEu.LOGGER.error("CampaignCoils could not build the LV coil rig", failure);
                s.h.fail("CampaignCoils LV setup: " + failure.getMessage());
            }
        });
        q.thenWaitUntil(() -> stage[0].waitExtraction());
        q.thenExecute(() -> stage[0].finishExtraction());
        for (int batch = 0; batch < BATCHES; batch++) {
            q.thenExecute(() -> stage[0].beginBatch());
            q.thenWaitUntil(() -> stage[0].waitBatch());
            q.thenExecute(() -> stage[0].finishBatch());
        }
        q.thenExecute(() -> stage[0].beginVoltageCoils());
        for (int coil = 0; coil < VOLTAGE_COILS; coil++) {
            q.thenExecute(() -> stage[0].beginVoltageBatch());
            q.thenWaitUntil(() -> stage[0].waitVoltageBatch());
            q.thenExecute(() -> stage[0].finishVoltageBatch());
        }
        q.thenExecute(() -> stage[0].finish());
    }

    private static final class Stage {

        private final CampaignStock s;
        private final GameTestHelper h;
        private final SimpleGeneratorMachine extractorTurbine;
        private final SimpleGeneratorMachine assemblerTurbine;
        private final SimpleTieredMachine extractor;
        private final SimpleTieredMachine assembler;
        private final String ingotId;
        private final String wireId;
        private final String foilId;
        private final String moltenId;
        private final String coilId;
        private final String magneticRodId;
        private final String steelFineWireId;
        private final String voltageCoilId;
        private final int ingotBefore;
        private final int wireBefore;
        private final int foilBefore;
        private final int magneticRodBefore;
        private final int steelFineWireBefore;
        private final int steamBefore;

        private String phase = "";
        private int phaseTicks;
        private int moltenRecovered;
        private int steamDrawn;
        private int batch;
        private int coils;
        private int voltageBatch;
        private int voltageCoils;

        private Stage(CampaignStock s, SimpleGeneratorMachine extractorTurbine,
                SimpleGeneratorMachine assemblerTurbine, SimpleTieredMachine extractor,
                SimpleTieredMachine assembler, String ingotId, String wireId, String foilId,
                String moltenId, String coilId, String magneticRodId, String steelFineWireId,
                String voltageCoilId) {
            this.s = s;
            this.h = s.h;
            this.extractorTurbine = extractorTurbine;
            this.assemblerTurbine = assemblerTurbine;
            this.extractor = extractor;
            this.assembler = assembler;
            this.ingotId = ingotId;
            this.wireId = wireId;
            this.foilId = foilId;
            this.moltenId = moltenId;
            this.coilId = coilId;
            this.magneticRodId = magneticRodId;
            this.steelFineWireId = steelFineWireId;
            this.voltageCoilId = voltageCoilId;
            this.ingotBefore = s.count(ingotId);
            this.wireBefore = s.count(wireId);
            this.foilBefore = s.count(foilId);
            this.magneticRodBefore = s.count(magneticRodId);
            this.steelFineWireBefore = s.count(steelFineWireId);
            this.steamBefore = s.fluidCount(STEAM_ID);
        }

        private static Stage build(CampaignStock s) {
            GameTestHelper h = s.h;
            String ingotId = itemId(ChemicalHelper.get(TagPrefix.ingot, GTMaterials.TinAlloy));
            String wireId = itemId(
                    ChemicalHelper.get(TagPrefix.wireGtDouble, GTMaterials.Cupronickel));
            String foilId = itemId(ChemicalHelper.get(TagPrefix.foil, GTMaterials.Bronze));
            String moltenId = fluidId(GTMaterials.TinAlloy.getFluid(1).getFluid());
            String coilId = itemId(GTBlocks.COIL_CUPRONICKEL.asItem());
            // Every item is resolved from the loaded registry, never a guessed literal: the
            // magnetised iron rod and steel fine wire are the native voltage_coil_lv inputs and
            // GTItems owns the LV voltage coil output item.
            String magneticRodId = itemId(ChemicalHelper.get(TagPrefix.rod, GTMaterials.IronMagnetic));
            String steelFineWireId = itemId(
                    ChemicalHelper.get(TagPrefix.wireFine, GTMaterials.Steel));
            String voltageCoilId = itemId(GTItems.VOLTAGE_COIL_LV.asStack());

            h.assertTrue(s.count(coilId) == 0,
                    "The coil stage must start with zero cupronickel coils, found "
                            + s.count(coilId));
            h.assertTrue(s.fluidCount(moltenId) == 0,
                    "The coil stage must start with zero molten tin alloy, found "
                            + s.fluidCount(moltenId) + " mB");
            h.assertTrue(s.count(ingotId) >= INGOTS,
                    "The bank must hold " + INGOTS + " solid tin alloy ingots, found "
                            + s.count(ingotId));
            h.assertTrue(s.count(wireId) >= BATCHES * WIRES,
                    "The bank must hold " + BATCHES * WIRES + " cupronickel double wires, found "
                            + s.count(wireId));
            h.assertTrue(s.count(foilId) >= BATCHES * FOILS,
                    "The bank must hold " + BATCHES * FOILS + " bronze foils, found "
                            + s.count(foilId));
            h.assertTrue(s.count(voltageCoilId) == 0,
                    "The coil stage must start with zero LV voltage coils, found "
                            + s.count(voltageCoilId));
            h.assertTrue(s.count(magneticRodId) >= VOLTAGE_COILS * MAGNETIC_RODS_PER_COIL,
                    "The bank must hold " + VOLTAGE_COILS * MAGNETIC_RODS_PER_COIL + " "
                            + magneticRodId + ", found " + s.count(magneticRodId));
            h.assertTrue(s.count(steelFineWireId) >= VOLTAGE_COILS * FINE_WIRES_PER_COIL,
                    "The bank must hold " + VOLTAGE_COILS * FINE_WIRES_PER_COIL + " "
                            + steelFineWireId + ", found " + s.count(steelFineWireId));

            SimpleGeneratorMachine extractorTurbine = placeGenerator(s, EXTRACTOR_TURBINE,
                    machineId(GTMachines.STEAM_TURBINE[GTValues.LV]));
            SimpleTieredMachine extractor = placeProcessor(s, EXTRACTOR,
                    machineId(GTMachines.EXTRACTOR[GTValues.LV]));
            SimpleGeneratorMachine assemblerTurbine = placeGenerator(s, ASSEMBLER_TURBINE,
                    machineId(GTMachines.STEAM_TURBINE[GTValues.LV]));
            SimpleTieredMachine assembler = placeProcessor(s, ASSEMBLER,
                    machineId(GTMachines.ASSEMBLER[GTValues.LV]));

            h.assertTrue(extractor.energyContainer.getInputVoltage() == 32
                            && assembler.energyContainer.getInputVoltage() == 32
                            && extractorTurbine.energyContainer.getOutputVoltage() == 32
                            && assemblerTurbine.energyContainer.getOutputVoltage() == 32,
                    "The coil rig must run at real LV 32 V, found extractor="
                            + extractor.energyContainer.getInputVoltage() + ", assembler="
                            + assembler.energyContainer.getInputVoltage() + ", turbines="
                            + extractorTurbine.energyContainer.getOutputVoltage() + "/"
                            + assemblerTurbine.energyContainer.getOutputVoltage());

            Stage stage = new Stage(s, extractorTurbine, assemblerTurbine, extractor, assembler,
                    ingotId, wireId, foilId, moltenId, coilId, magneticRodId, steelFineWireId,
                    voltageCoilId);
            stage.faceTurbine(extractorTurbine, extractor, "LV extractor");
            stage.faceTurbine(assemblerTurbine, assembler, "LV assembler");
            h.assertTrue(assembler.getCircuitInventory().getStackInSlot(0).isEmpty(),
                    "The coil batch must run without a programmed circuit, found "
                            + assembler.getCircuitInventory().getStackInSlot(0));

            stage.beginPhase("tin alloy extraction");
            ItemStack ingots = s.take(ingotId, INGOTS);
            h.assertTrue(ingots.getCount() == INGOTS && ingotId.equals(itemId(ingots)),
                    "The bank must supply " + INGOTS + " tin alloy ingots, found " + ingots);
            h.assertTrue(extractor.importItems.insertItem(0, ingots, false).isEmpty(),
                    "The LV extractor rejected the solid tin alloy ingots");
            GTCEu.LOGGER.info("CampaignCoils placed two separated real LV rigs and started "
                    + "extracting {} tin alloy ingots into {} mB", INGOTS, MOLTEN_MB);
            return stage;
        }

        // -------------------------------------------------------------------------------------
        // Real wait callbacks: every tick refills both real turbines and drains real outputs.
        // -------------------------------------------------------------------------------------

        private void waitExtraction() {
            tick();
            drainIntoBank(extractor.exportFluids);
            waitFor(moltenRecovered >= MOLTEN_MB, "Waiting for " + MOLTEN_MB
                    + " mB of recovered molten tin alloy, found " + moltenRecovered + " mB");
        }

        private void beginBatch() {
            beginPhase("coil batch " + (batch + 1) + "/" + BATCHES);
            ItemStack wires = s.take(wireId, WIRES);
            h.assertTrue(wires.getCount() == WIRES && wireId.equals(itemId(wires)),
                    "The bank must supply " + WIRES + " cupronickel double wires, found " + wires);
            h.assertTrue(assembler.importItems.insertItem(0, wires, false).isEmpty(),
                    "The LV assembler rejected the cupronickel double wire");
            ItemStack foils = s.take(foilId, FOILS);
            h.assertTrue(foils.getCount() == FOILS && foilId.equals(itemId(foils)),
                    "The bank must supply " + FOILS + " bronze foils, found " + foils);
            h.assertTrue(assembler.importItems.insertItem(1, foils, false).isEmpty(),
                    "The LV assembler rejected the bronze foil");
            FluidStack molten = s.takeFluid(moltenId, MB_PER_INGOT);
            h.assertTrue(molten != null && molten.getAmount() == MB_PER_INGOT,
                    "The bank must supply " + MB_PER_INGOT + " mB of recovered molten tin alloy, "
                            + "found " + molten);
            FluidStack toFill = molten.copy();
            int filled = assembler.importFluids.fill(toFill, FluidAction.EXECUTE);
            if (filled < molten.getAmount()) {
                FluidStack back = molten.copy();
                back.setAmount(molten.getAmount() - filled);
                s.putFluid(back);
            }
            h.assertTrue(filled == MB_PER_INGOT,
                    "The LV assembler accepted only " + filled + " mB of molten tin alloy");
        }

        private void waitBatch() {
            tick();
            int made = count(assembler, coilId);
            waitFor(made >= 1, "Waiting for one primary cupronickel coil from batch " + (batch + 1)
                    + ", found " + made);
        }

        private void finishBatch() {
            int made = collect(assembler, coilId);
            h.assertTrue(made == 1, "Batch " + (batch + 1)
                    + " must produce exactly one primary cupronickel coil, drained " + made);
            requireRecipe();
            h.assertTrue(assembler.importItems.getStackInSlot(0).isEmpty()
                            && assembler.importItems.getStackInSlot(1).isEmpty(),
                    "Batch " + (batch + 1) + " must consume all 8 wires and 8 foils, found "
                            + assembler.importItems.getStackInSlot(0) + " / "
                            + assembler.importItems.getStackInSlot(1));
            h.assertTrue(fluidAmount(assembler.importFluids, moltenId) == 0,
                    "Batch " + (batch + 1) + " must consume all " + MB_PER_INGOT
                            + " mB of molten tin alloy, found "
                            + fluidAmount(assembler.importFluids, moltenId) + " mB");
            coils += made;
            batch++;
        }

        // -------------------------------------------------------------------------------------
        // LV voltage coil batches on the same installed assembler and its own LV steam turbine.
        // -------------------------------------------------------------------------------------

        /**
         * Writes integrated circuit 1 into the real assembler's player-facing circuit
         * configuration slot, exactly the path the LV bender uses, and proves the ghost circuit is
         * present before any voltage coil input is handed over. The circuit is configuration, not
         * a consumable: it stays in the slot.
         */
        private void beginVoltageCoils() {
            beginPhase("LV voltage coil setup");
            h.assertTrue(assembler.getCircuitInventory().getSlots() == 1,
                    "The LV assembler must expose one player circuit configuration slot, found "
                            + assembler.getCircuitInventory().getSlots());
            assembler.getCircuitInventory().setStackInSlot(0,
                    IntCircuitBehaviour.stack(VOLTAGE_COIL_CIRCUIT));
            h.assertTrue(ItemStack.isSameItemSameTags(
                            assembler.getCircuitInventory().getStackInSlot(0),
                            IntCircuitBehaviour.stack(VOLTAGE_COIL_CIRCUIT)),
                    "The LV assembler must be configured with the player-usable integrated circuit "
                            + VOLTAGE_COIL_CIRCUIT + ", found "
                            + assembler.getCircuitInventory().getStackInSlot(0));
            h.assertTrue(assembler.importItems.getStackInSlot(0).isEmpty()
                            && assembler.importItems.getStackInSlot(1).isEmpty(),
                    "The voltage coil batches must start with an empty assembler, found "
                            + assembler.importItems.getStackInSlot(0) + " / "
                            + assembler.importItems.getStackInSlot(1));
            GTCEu.LOGGER.info("CampaignCoils programmed integrated circuit {} into the real LV "
                    + "assembler at {} for the native gtceu:assembler/voltage_coil_lv recipe",
                    VOLTAGE_COIL_CIRCUIT, ASSEMBLER);
        }

        private void beginVoltageBatch() {
            beginPhase("LV voltage coil batch " + (voltageBatch + 1) + "/" + VOLTAGE_COILS);
            ItemStack rods = s.take(magneticRodId, MAGNETIC_RODS_PER_COIL);
            h.assertTrue(rods.getCount() == MAGNETIC_RODS_PER_COIL
                            && magneticRodId.equals(itemId(rods)),
                    "The bank must supply " + MAGNETIC_RODS_PER_COIL + " " + magneticRodId
                            + ", found " + rods);
            h.assertTrue(assembler.importItems.insertItem(0, rods, false).isEmpty(),
                    "The LV assembler rejected the magnetised iron rod");
            ItemStack fineWires = s.take(steelFineWireId, FINE_WIRES_PER_COIL);
            h.assertTrue(fineWires.getCount() == FINE_WIRES_PER_COIL
                            && steelFineWireId.equals(itemId(fineWires)),
                    "The bank must supply " + FINE_WIRES_PER_COIL + " " + steelFineWireId
                            + ", found " + fineWires);
            h.assertTrue(assembler.importItems.insertItem(1, fineWires, false).isEmpty(),
                    "The LV assembler rejected the steel fine wire");
        }

        private void waitVoltageBatch() {
            tick();
            int made = count(assembler, voltageCoilId);
            waitFor(made >= 1, "Waiting for one LV voltage coil from batch "
                    + (voltageBatch + 1) + ", found " + made);
        }

        private void finishVoltageBatch() {
            int made = collect(assembler, voltageCoilId);
            h.assertTrue(made == 1, "Voltage coil batch " + (voltageBatch + 1)
                    + " must produce exactly one LV voltage coil, drained " + made);
            requireVoltageRecipe();
            h.assertTrue(assembler.importItems.getStackInSlot(0).isEmpty()
                            && assembler.importItems.getStackInSlot(1).isEmpty(),
                    "Voltage coil batch " + (voltageBatch + 1) + " must consume all "
                            + MAGNETIC_RODS_PER_COIL + " magnetised iron rod and "
                            + FINE_WIRES_PER_COIL + " steel fine wires, found "
                            + assembler.importItems.getStackInSlot(0) + " / "
                            + assembler.importItems.getStackInSlot(1));
            voltageCoils += made;
            voltageBatch++;
        }

        private void finishExtraction() {
            drainIntoBank(extractor.exportFluids);
            GTRecipe applied = extractor.getRecipeLogic().getLastRecipe();
            h.assertTrue(applied != null,
                    "The real LV extractor must run a tin alloy extraction recipe, last was null");
            h.assertTrue(extractor.importItems.getStackInSlot(0).isEmpty(),
                    "The extractor must consume all " + INGOTS + " tin alloy ingots, found "
                            + extractor.importItems.getStackInSlot(0));
            h.assertTrue(moltenRecovered == MOLTEN_MB,
                    "The extractor must recover exactly " + MOLTEN_MB + " mB of molten tin alloy, "
                            + "recovered " + moltenRecovered + " mB");
            h.assertTrue(s.fluidCount(moltenId) == MOLTEN_MB,
                    "The bank must hold exactly " + MOLTEN_MB + " mB of recovered molten tin alloy, "
                            + "found " + s.fluidCount(moltenId) + " mB");
            h.assertTrue(fluidAmount(extractor.exportFluids, moltenId) == 0,
                    "The extractor must be drained, found "
                            + fluidAmount(extractor.exportFluids, moltenId) + " mB");
            GTCEu.LOGGER.info("CampaignCoils extracted {} mB of real molten tin alloy from {} "
                    + "solid tin alloy ingots via gtceu:{}", MOLTEN_MB, INGOTS,
                    applied.getId().getPath());
        }

        private void finish() {
            h.assertTrue(coils == BATCHES,
                    "The stage must produce exactly " + BATCHES + " primary cupronickel coils, "
                            + "made " + coils);
            h.assertTrue(s.count(coilId) == BATCHES,
                    "The bank must hold exactly " + BATCHES + " primary cupronickel coils, found "
                            + s.count(coilId));
            h.assertTrue(count(assembler, coilId) == 0 && count(extractor, coilId) == 0,
                    "No cupronickel coil may be left inside a machine");
            h.assertTrue(s.count(ingotId) == ingotBefore - INGOTS,
                    "The tin alloy ingot ledger must close: " + ingotBefore + " -> "
                            + s.count(ingotId));
            h.assertTrue(s.count(wireId) == wireBefore - BATCHES * WIRES,
                    "The cupronickel wire ledger must close: " + wireBefore + " -> "
                            + s.count(wireId));
            h.assertTrue(s.count(foilId) == foilBefore - BATCHES * FOILS,
                    "The bronze foil ledger must close: " + foilBefore + " -> "
                            + s.count(foilId));
            h.assertTrue(s.fluidCount(moltenId) == 0,
                    "The molten tin alloy ledger must close, found "
                            + s.fluidCount(moltenId) + " mB");
            h.assertTrue(voltageCoils == VOLTAGE_COILS,
                    "The stage must produce exactly " + VOLTAGE_COILS + " LV voltage coils, made "
                            + voltageCoils);
            h.assertTrue(s.count(voltageCoilId) == VOLTAGE_COILS,
                    "The bank must hold exactly " + VOLTAGE_COILS + " LV voltage coils, found "
                            + s.count(voltageCoilId));
            h.assertTrue(count(assembler, voltageCoilId) == 0
                            && count(extractor, voltageCoilId) == 0,
                    "No LV voltage coil may be left inside a machine");
            h.assertTrue(s.count(magneticRodId) == magneticRodBefore
                            - VOLTAGE_COILS * MAGNETIC_RODS_PER_COIL,
                    "The magnetised iron rod ledger must close: " + magneticRodBefore + " -> "
                            + s.count(magneticRodId));
            h.assertTrue(s.count(steelFineWireId) == steelFineWireBefore
                            - VOLTAGE_COILS * FINE_WIRES_PER_COIL,
                    "The steel fine wire ledger must close: " + steelFineWireBefore + " -> "
                            + s.count(steelFineWireId));
            h.assertTrue(ItemStack.isSameItemSameTags(
                            assembler.getCircuitInventory().getStackInSlot(0),
                            IntCircuitBehaviour.stack(VOLTAGE_COIL_CIRCUIT)),
                    "The voltage coil program must stay on integrated circuit "
                            + VOLTAGE_COIL_CIRCUIT + ", found "
                            + assembler.getCircuitInventory().getStackInSlot(0));
            h.assertTrue(steamDrawn > 0 && steamBefore - s.fluidCount(STEAM_ID) == steamDrawn,
                    "The steam ledger must close: " + steamBefore + " -> "
                            + s.fluidCount(STEAM_ID) + " with " + steamDrawn + " mB drawn");
            GTCEu.LOGGER.info("CampaignCoils banked {} primary cupronickel coils from {} mB of "
                            + "recovered tin alloy and {} LV voltage coils from the same real LV "
                            + "assembler, at 30 EU/t for 200 t per batch (steam {} mB)",
                    BATCHES, MOLTEN_MB, VOLTAGE_COILS, steamDrawn);
        }

        // -------------------------------------------------------------------------------------
        // Real rig plumbing
        // -------------------------------------------------------------------------------------

        private void faceTurbine(SimpleGeneratorMachine turbine, SimpleTieredMachine machine,
                String label) {
            turbine.setFrontFacing(Direction.NORTH);
            h.assertTrue(turbine.getFrontFacing() == Direction.NORTH,
                    "The " + label + " turbine must face NORTH, found "
                            + turbine.getFrontFacing());
            h.assertTrue(turbine.getPos().relative(Direction.NORTH).equals(machine.getPos()),
                    "The " + label + " turbine at " + turbine.getPos()
                            + " must sit directly behind " + machine.getPos());
            h.assertTrue(turbine.energyContainer.outputsEnergy(Direction.NORTH)
                            && machine.energyContainer.inputsEnergy(Direction.SOUTH),
                    "The " + label + " turbine must exchange GTM energy directly with the machine");
        }

        /** Bounded per-tick wait body: refill both real turbines, then fail the deadline. */
        private void tick() {
            if (++phaseTicks > PHASE_DEADLINE_TICKS) {
                throw new IllegalStateException("CampaignCoils exceeded "
                        + PHASE_DEADLINE_TICKS + " ticks waiting for " + phase + ": " + diagnose());
            }
            refill(extractorTurbine);
            refill(assemblerTurbine);
        }

        private void waitFor(boolean condition, String message) {
            if (!condition) throw new GameTestAssertException(message + " (" + diagnose() + ")");
        }

        private void beginPhase(String name) {
            phase = name;
            phaseTicks = 0;
        }

        /** Fills a real turbine with exactly the steam its tank still accepts. */
        private void refill(SimpleGeneratorMachine turbine) {
            int capacity = turbine.importFluids.getTankCapacity(0);
            require(capacity > 0, "The real LV steam turbine must expose a positive tank");
            int space = capacity - turbine.importFluids.getFluidInTank(0).getAmount();
            if (space <= 0) return;
            int accepted = turbine.importFluids.fill(GTMaterials.Steam.getFluid(space),
                    FluidAction.SIMULATE);
            if (accepted <= 0) return;
            FluidStack taken = s.takeFluid(STEAM_ID, accepted);
            require(taken != null && taken.getAmount() == accepted,
                    "The bank returned " + taken + " for " + accepted + " mB of steam");
            FluidStack toFill = taken.copy();
            int filled = turbine.importFluids.fill(toFill, FluidAction.EXECUTE);
            steamDrawn += filled;
            if (filled < accepted) {
                FluidStack back = taken.copy();
                back.setAmount(accepted - filled);
                s.putFluid(back);
            }
            require(filled == accepted, "The real LV steam turbine rejected " + accepted
                    + " mB of steam, accepted " + filled);
        }

        /** Drains a real export tank through a copy, so the tank's own stack is never mutated. */
        private void drainIntoBank(NotifiableFluidTank tank) {
            for (int i = 0; i < tank.getTanks(); i++) {
                FluidStack held = tank.getFluidInTank(i);
                if (held.isEmpty() || !moltenId.equals(fluidId(held.getFluid()))) continue;
                FluidStack drained = tank.drain(held.copy(), FluidAction.EXECUTE);
                if (drained.isEmpty()) continue;
                moltenRecovered += drained.getAmount();
                s.putFluid(drained.copy());
            }
        }

        private void requireRecipe() {
            GTRecipe applied = assembler.getRecipeLogic().getLastRecipe();
            h.assertTrue(applied != null,
                    "The real LV assembler must run the cupronickel coil recipe, last was null");
            h.assertTrue("assembler/coil_cupronickel".equals(applied.getId().getPath()),
                    "The LV assembler must run gtceu:assembler/coil_cupronickel, last was "
                            + applied.getId());
            h.assertTrue(applied.duration == COIL_TICKS,
                    "gtceu:coil_cupronickel must take " + COIL_TICKS + " ticks, last was "
                            + applied.duration);
            h.assertTrue(applied.getInputEUt().getTotalEU() == COIL_EUT,
                    "gtceu:coil_cupronickel must draw " + COIL_EUT + " EU/t, last was "
                            + applied.getInputEUt().getTotalEU() + " EU/t");
        }

        /** Verifies the applied recipe really is the loaded native LV voltage coil recipe. */
        private void requireVoltageRecipe() {
            GTRecipe applied = assembler.getRecipeLogic().getLastRecipe();
            h.assertTrue(applied != null,
                    "The real LV assembler must run the LV voltage coil recipe, last was null");
            h.assertTrue(GTCEu.id("assembler/voltage_coil_lv").equals(applied.getId()),
                    "The LV assembler must run gtceu:assembler/voltage_coil_lv, last was "
                            + applied.getId());
            h.assertTrue(applied.duration == VOLTAGE_COIL_TICKS,
                    "gtceu:voltage_coil_lv must take " + VOLTAGE_COIL_TICKS + " ticks, last was "
                            + applied.duration);
            h.assertTrue(applied.getInputEUt().getTotalEU() == VOLTAGE_COIL_EUT,
                    "gtceu:voltage_coil_lv must draw " + VOLTAGE_COIL_EUT + " EU/t, last was "
                            + applied.getInputEUt().getTotalEU() + " EU/t");
            int outputs = 0;
            for (var output : applied.getOutputContents(ItemRecipeCapability.CAP)) {
                for (ItemStack stack : ItemRecipeCapability.CAP.of(output.content).getItems()) {
                    if (!stack.isEmpty() && voltageCoilId.equals(itemId(stack.getItem()))) {
                        outputs += stack.getCount();
                    }
                }
            }
            h.assertTrue(outputs == 1,
                    "gtceu:voltage_coil_lv must emit exactly one " + voltageCoilId
                            + " per run, the applied recipe emits " + outputs);
        }

        private int count(SimpleTieredMachine machine, String id) {
            int total = 0;
            for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
                ItemStack stack = machine.exportItems.getStackInSlot(slot);
                if (!stack.isEmpty() && id.equals(itemId(stack.getItem()))) {
                    total += stack.getCount();
                }
            }
            return total;
        }

        private int collect(SimpleTieredMachine machine, String id) {
            int total = 0;
            for (int slot = 0; slot < machine.exportItems.getSlots(); slot++) {
                ItemStack stack = machine.exportItems.getStackInSlot(slot);
                if (stack.isEmpty() || !id.equals(itemId(stack.getItem()))) continue;
                ItemStack extracted = machine.exportItems.extractItem(slot, stack.getCount(),
                        false);
                if (!extracted.isEmpty()) {
                    total += extracted.getCount();
                    s.put(extracted);
                }
            }
            return total;
        }

        private String diagnose() {
            return "phase=" + phase + ", ticks=" + phaseTicks + ", batch=" + (batch + 1)
                    + ", moltenRecovered=" + moltenRecovered + " mB"
                    + ", bankMolten=" + s.fluidCount(moltenId) + " mB"
                    + ", extractor=" + describe(extractor)
                    + ", assembler=" + describe(assembler)
                    + ", extractorSteam=" + fluidAmount(extractorTurbine.importFluids, STEAM_ID)
                    + " mB, assemblerSteam=" + fluidAmount(assemblerTurbine.importFluids, STEAM_ID)
                    + " mB, coils=" + coils
                    + ", voltageBatch=" + (voltageBatch + 1) + "/" + VOLTAGE_COILS
                    + ", voltageCoils=" + voltageCoils
                    + ", voltageExports=" + count(assembler, voltageCoilId)
                    + ", assemblerInput=" + assembler.importItems.getStackInSlot(0) + " / "
                    + assembler.importItems.getStackInSlot(1)
                    + ", circuit=" + assembler.getCircuitInventory().getStackInSlot(0)
                    + ", bank[rods=" + s.count(magneticRodId)
                    + ", fineWires=" + s.count(steelFineWireId) + "]";
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Rig helpers
    // ---------------------------------------------------------------------------------------------

    private static SimpleGeneratorMachine placeGenerator(CampaignStock s, BlockPos pos,
            String id) {
        ItemStack crafted = craft(s, id, 1);
        place(s, pos, crafted, id);
        MetaMachine machine = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(machine instanceof SimpleGeneratorMachine,
                id + " must place a simple generator, found " + machine);
        return (SimpleGeneratorMachine) machine;
    }

    private static SimpleTieredMachine placeProcessor(CampaignStock s, BlockPos pos, String id) {
        ItemStack crafted = craft(s, id, 1);
        place(s, pos, crafted, id);
        MetaMachine machine = MetaMachine.getMachine(s.h.getLevel(), s.h.absolutePos(pos));
        s.h.assertTrue(machine instanceof SimpleTieredMachine,
                id + " must place a single-block processor, found " + machine);
        return (SimpleTieredMachine) machine;
    }

    private static void place(CampaignStock s, BlockPos pos, ItemStack crafted, String id) {
        s.h.assertTrue(s.h.getBlockState(pos).isAir(),
                "The coil rig needs empty space at " + pos + ", found "
                        + s.h.getBlockState(pos));
        Block block = Block.byItem(crafted.getItem());
        s.h.assertTrue(block != Blocks.AIR, "Crafted " + id + " has no placeable block form");
        s.h.setBlock(pos, block);
    }

    private static ItemStack craft(CampaignStock s, String id, int count) {
        ItemStack crafted = s.make(id, count);
        s.h.assertTrue(crafted != null && !crafted.isEmpty() && crafted.getCount() == count,
                "CampaignStock.make(" + id + ", " + count + ") returned " + crafted);
        return crafted;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static String describe(SimpleTieredMachine machine) {
        var logic = machine.getRecipeLogic();
        GTRecipe last = logic.getLastRecipe();
        return logic.getStatus() + (last == null ? "" : " " + last.getId().getPath()) + " "
                + logic.getProgress() + "/" + logic.getMaxProgress();
    }

    private static int fluidAmount(NotifiableFluidTank tank, String id) {
        int total = 0;
        for (int i = 0; i < tank.getTanks(); i++) {
            FluidStack stack = tank.getFluidInTank(i);
            if (!stack.isEmpty() && id.equals(fluidId(stack.getFluid()))) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    private static String machineId(MachineDefinition definition) {
        return itemId(definition.asStack());
    }

    private static String itemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            throw new IllegalStateException("Empty item has no id");
        }
        return itemId(stack.getItem());
    }

    private static String itemId(Item item) {
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        if (key == null) throw new IllegalStateException("Unregistered item " + item);
        return key.toString();
    }

    private static String fluidId(Fluid fluid) {
        ResourceLocation key = ForgeRegistries.FLUIDS.getKey(fluid);
        if (key == null) throw new IllegalStateException("Unregistered fluid " + fluid);
        return key.toString();
    }
}
