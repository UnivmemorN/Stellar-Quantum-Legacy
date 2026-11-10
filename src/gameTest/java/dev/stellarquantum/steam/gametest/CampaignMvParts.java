package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleGeneratorMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import dev.stellarquantum.steam.PhenolicTrial;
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
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * LV industry stage of the single circuit campaign: exactly two real diodes and one real good
 * circuit board.
 *
 * <p>This stage owns only the post-ore LV work. It first appends {@link CampaignOres} so the bank
 * holds exactly one earned gallium and one earned arsenic dust, then brings a real LV extractor, a
 * real LV assembler and a real LV mixer together around one shared LV steam turbine. The turbine is
 * physically rotated (its real front face) toward whichever processor is active; it is refilled
 * only from inside the bounded {@code thenWaitUntil} callback of that active processor, never from a
 * persistent per-tick hook. Every output is drained from a placed machine's real export handler, and
 * the only hand-crafted goods are the machine parts this stage actually crafts, the small GaAs dust
 * and the good circuit board, all through the real loaded workbench recipes in
 * {@link CampaignStock#make(String, int)}. No machine is re-created and no energy, time or output is
 * fabricated; a relocated block's stored EU is exhausted and logged rather than carried as phantom
 * watts.</p>
 *
 * <p>Ordinary mode crafts all four machines, which spend the legacy nine banked LV circuits. With
 * {@code stellar_quantum_steam.phenolicTrial} the three already-paid phenolic parts are reused
 * instead: the real LV mixer at {@code (3,3,40)} from {@link CampaignMethanol}, the real LV
 * assembler at {@code (58,3,56)} and the real LV steam turbine at {@code (58,3,55)} from
 * {@code CampaignPhenolicChemistry} are physically salvaged, drained and moved to this stage's rig.
 * Their origins become air, so rebuilding them would double-craft and spend seven extra LV circuits
 * that the 48-earned-circuit stock needs for the first MV upgrade. Only the extractor is crafted, and
 * it still pays its real workbench cost; the reused assembler and turbine stay at
 * {@code (56,3,49)} and {@code (56,3,48)} for the unlocked MV recipe.</p>
 *
 * <p>In phenolic mode the quick GTM {@code assembler/phenolic_board} substage is skipped because
 * that route is superseded: the stage starts from the exactly one phenolic board
 * {@code CampaignPhenolicChemistry} earned and proceeds from the extracted glass directly to mixing
 * and the unchanged diode batch. The legacy mode still runs the real LV assembler recipe and proves
 * its wood-dust and glue ledger. A standalone probe of
 * {@code CampaignIndustry.appendMvComponents} must therefore run with the phenolic flag off, or run
 * the phenolic chemistry stage first so exactly one earned board is banked.</p>
 */
public final class CampaignMvParts {

    private static final String STEAM_ID = "gtceu:steam";

    // LV rig, one shared LV steam turbine at (56,3,48); disjoint from the ore zone.
    private static final BlockPos LV_TURBINE = new BlockPos(56, 3, 48);
    private static final BlockPos LV_EXTRACTOR = new BlockPos(56, 3, 47);
    private static final BlockPos LV_ASSEMBLER = new BlockPos(56, 3, 49);
    private static final BlockPos LV_MIXER = new BlockPos(55, 3, 48);

    // Physical origins of the three parts the phenolic epoch already paid for. The mixer belongs to
    // CampaignMethanol's rig; the assembler and turbine are CampaignPhenolicChemistry's rig.
    private static final BlockPos PAID_MIXER = new BlockPos(3, 3, 40);
    private static final BlockPos PAID_ASSEMBLER = new BlockPos(58, 3, 56);
    private static final BlockPos PAID_TURBINE = new BlockPos(58, 3, 55);

    private static final int DIODES = 2;
    private static final int GLASS_DUST = 2;
    /** One glass dust extracts to 144 mB: the two diode crafts consume 288 mB in total. */
    private static final int GLASS_PER_DUST = 144;
    private static final int GLASS_NEEDED = GLASS_DUST * GLASS_PER_DUST;
    private static final int PHENOLIC_GLUE = 50;
    private static final int SILVER_WIRES = 8;
    private static final int COPPER_FINE_WIRES = 4 * DIODES;
    private static final int SMALL_GAAS = DIODES;

    /** Bound on each wait phase; the probe fixture allows 30,000 ticks for the whole route. */
    private static final int PHASE_DEADLINE_TICKS = 6_000;
    private static final int NO_DURATION_CHECK = -1;

    private CampaignMvParts() {}

    /**
     * Appends the real ore stage, then the LV extractor/phenolic/mixer/diode stage. On return the
     * shared bank holds exactly two real diodes and one real good circuit board.
     */
    public static void append(GameTestSequence q, CampaignStock s) {
        CampaignOres.append(q, s);

        boolean phenolic = PhenolicTrial.enabled();
        Stage[] stage = new Stage[1];
        // One-shot setup: surface the first useful cause instead of letting the framework replace it
        // with a null dereference in the following stage.
        GameTestSequence chain = q.thenExecute(() -> {
            try {
                stage[0] = Stage.build(s, phenolic);
            } catch (RuntimeException failure) {
                GTCEu.LOGGER.error("CampaignMvParts could not build LV processors", failure);
                throw new IllegalStateException(
                        "CampaignMvParts LV setup: " + failure.getMessage(), failure);
            }
        })
                .thenWaitUntil(() -> stage[0].waitGlass())
                .thenExecute(() -> stage[0].finishGlass());
        if (!phenolic) {
            chain = chain.thenWaitUntil(() -> stage[0].waitPhenolicBoard())
                    .thenExecute(() -> stage[0].finishPhenolicBoard());
        }
        chain.thenWaitUntil(() -> stage[0].waitGalliumArsenide())
                .thenExecute(() -> stage[0].finishGalliumArsenide())
                .thenWaitUntil(() -> stage[0].waitDiodes())
                .thenExecute(() -> stage[0].finish());
    }

    private static final class Stage {

        private final CampaignStock s;
        private final GameTestHelper h;
        private final boolean phenolic;
        private final SimpleGeneratorMachine turbine;
        private final SimpleTieredMachine extractor;
        private final SimpleTieredMachine assembler;
        private final SimpleTieredMachine mixer;
        private final String glassDustId;
        private final String glassFluidId;
        private final String woodDustId;
        private final String glueFluidId;
        private final String phenolicId;
        private final String galliumId;
        private final String arsenicId;
        private final String gaasId;
        private final String smallGaasId;
        private final String copperFineWireId;
        private final String diodeId;
        private final String silverWireId;
        private final String goodBoardId;
        private final int glassDustBefore;
        private final int woodDustBefore;
        private final int copperWireBefore;
        private final int silverWireBefore;
        private final int galliumBefore;
        private final int arsenicBefore;
        private final int glueBefore;
        private final int steamBefore;

        private String phase = "";
        private int phaseTicks;
        private int steamDrawn;

        private Stage(CampaignStock s, boolean phenolic, SimpleGeneratorMachine turbine,
                SimpleTieredMachine extractor, SimpleTieredMachine assembler,
                SimpleTieredMachine mixer, String glassDustId, String glassFluidId,
                String woodDustId, String glueFluidId, String phenolicId, String galliumId,
                String arsenicId, String gaasId, String smallGaasId, String copperFineWireId,
                String diodeId, String silverWireId, String goodBoardId) {
            this.s = s;
            this.h = s.h;
            this.phenolic = phenolic;
            this.turbine = turbine;
            this.extractor = extractor;
            this.assembler = assembler;
            this.mixer = mixer;
            this.glassDustId = glassDustId;
            this.glassFluidId = glassFluidId;
            this.woodDustId = woodDustId;
            this.glueFluidId = glueFluidId;
            this.phenolicId = phenolicId;
            this.galliumId = galliumId;
            this.arsenicId = arsenicId;
            this.gaasId = gaasId;
            this.smallGaasId = smallGaasId;
            this.copperFineWireId = copperFineWireId;
            this.diodeId = diodeId;
            this.silverWireId = silverWireId;
            this.goodBoardId = goodBoardId;
            this.glassDustBefore = s.count(glassDustId);
            this.woodDustBefore = s.count(woodDustId);
            this.copperWireBefore = s.count(copperFineWireId);
            this.silverWireBefore = s.count(silverWireId);
            this.galliumBefore = s.count(galliumId);
            this.arsenicBefore = s.count(arsenicId);
            this.glueBefore = s.fluidCount(glueFluidId);
            this.steamBefore = s.fluidCount(STEAM_ID);
        }

        private static Stage build(CampaignStock s, boolean phenolic) {
            GameTestHelper h = s.h;

            String glassDustId = itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Glass));
            String glassFluidId = fluidId(GTMaterials.Glass.getFluid(1).getFluid());
            String woodDustId = itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Wood));
            String glueFluidId = fluidId(GTMaterials.Glue.getFluid(1).getFluid());
            String phenolicId = itemId(GTItems.PHENOLIC_BOARD.asStack());
            String galliumId = itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Gallium));
            String arsenicId = itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Arsenic));
            String gaasId = itemId(ChemicalHelper.get(TagPrefix.dust, GTMaterials.GalliumArsenide));
            String smallGaasId = itemId(
                    ChemicalHelper.get(TagPrefix.dustSmall, GTMaterials.GalliumArsenide));
            String copperFineWireId = itemId(
                    ChemicalHelper.get(TagPrefix.wireFine, GTMaterials.Copper));
            String diodeId = itemId(GTItems.DIODE.asStack());
            String silverWireId = itemId(
                    ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.Silver));
            String goodBoardId = itemId(GTItems.GOOD_CIRCUIT_BOARD.asStack());

            // The stage must earn every product downstream; fail before placing anything.
            h.assertTrue(s.count(diodeId) == 0,
                    "The LV industry stage must start with zero diodes, found " + s.count(diodeId));
            h.assertTrue(s.count(goodBoardId) == 0,
                    "The LV industry stage must start with zero good circuit boards, found "
                            + s.count(goodBoardId));
            h.assertTrue(s.count(phenolicId) == (phenolic ? 1 : 0),
                    phenolic
                            ? "CampaignPhenolicChemistry must bank exactly one earned phenolic board "
                                    + "before the good-board craft, found " + s.count(phenolicId)
                            : "The LV industry stage must start with zero phenolic boards, found "
                                    + s.count(phenolicId));
            h.assertTrue(s.count(gaasId) == 0 && s.count(smallGaasId) == 0,
                    "The LV industry stage must start with zero gallium arsenide, found "
                            + s.count(gaasId) + " dust and " + s.count(smallGaasId) + " small dust");
            h.assertTrue(s.count(galliumId) >= 1 && s.count(arsenicId) >= 1,
                    "CampaignOres must bank gallium and arsenic before the mixer, found "
                            + s.count(galliumId) + " gallium and " + s.count(arsenicId) + " arsenic");
            if (!phenolic) {
                h.assertTrue(s.fluidCount(glueFluidId) >= PHENOLIC_GLUE,
                        "An earlier stage must earn " + PHENOLIC_GLUE + " mB of glue, found "
                                + s.fluidCount(glueFluidId) + " mB");
                h.assertTrue(s.count(woodDustId) >= 1,
                        "The bank must hold at least one wood dust, found " + s.count(woodDustId));
            }
            h.assertTrue(s.count(glassDustId) >= GLASS_DUST,
                    "The bank must hold at least " + GLASS_DUST + " glass dust, found "
                            + s.count(glassDustId));
            h.assertTrue(s.count(copperFineWireId) >= COPPER_FINE_WIRES,
                    "The bank must hold " + COPPER_FINE_WIRES + " fine copper wire, found "
                            + s.count(copperFineWireId));
            h.assertTrue(s.count(silverWireId) >= SILVER_WIRES,
                    "The bank must hold " + SILVER_WIRES + " silver single wire, found "
                            + s.count(silverWireId));

            assertRecipeLoaded(h, "extractor/extract_glass_dust");
            if (phenolic) {
                // The trial permanently removes the wood-dust/glue route; this stage must never
                // schedule or assert it, and the one earned board already sits in the bank.
                h.assertTrue(h.getLevel().getRecipeManager()
                                .byKey(GTCEu.id("assembler/phenolic_board")).isEmpty(),
                        "The phenolic trial must remove gtceu:assembler/phenolic_board");
            } else {
                assertRecipeLoaded(h, "assembler/phenolic_board");
            }
            assertRecipeLoaded(h, "mixer/gallium_arsenide");
            assertRecipeLoaded(h, "assembler/diode_glass");
            assertRecipeLoaded(h, "shaped/small_dust_disassembling_gallium_arsenide");
            assertRecipeLoaded(h, "shaped/good_circuit_board");

            String lvCircuitId = itemId(GTItems.ELECTRONIC_CIRCUIT_LV.asStack());
            SimpleGeneratorMachine turbine;
            SimpleTieredMachine extractor;
            SimpleTieredMachine assembler;
            SimpleTieredMachine mixer;
            if (phenolic) {
                // The 48-earned-circuit stock has just enough for the first MV upgrade: crafting the
                // three machines the phenolic epoch already placed would spend seven extra LV
                // circuits and strand it. Move the paid blocks instead; only the extractor is paid.
                int lvBefore = s.count(lvCircuitId);
                mixer = salvage(s, PAID_MIXER, LV_MIXER,
                        machineId(GTMachines.MIXER[GTValues.LV]), SimpleTieredMachine.class,
                        "paid LV mixer");
                assembler = salvage(s, PAID_ASSEMBLER, LV_ASSEMBLER,
                        machineId(GTMachines.ASSEMBLER[GTValues.LV]), SimpleTieredMachine.class,
                        "paid LV assembler");
                turbine = salvage(s, PAID_TURBINE, LV_TURBINE,
                        machineId(GTMachines.STEAM_TURBINE[GTValues.LV]),
                        SimpleGeneratorMachine.class, "paid LV steam turbine");
                h.assertTrue(s.count(lvCircuitId) == lvBefore,
                        "Reusing the three paid phenolic LV parts must keep the banked LV circuit "
                                + "count unchanged: " + lvBefore + " -> " + s.count(lvCircuitId));
                int extractorCircuits = s.count(lvCircuitId);
                extractor = placeProcessor(s, LV_EXTRACTOR,
                        machineId(GTMachines.EXTRACTOR[GTValues.LV]));
                int extractorCost = extractorCircuits - s.count(lvCircuitId);
                h.assertTrue(extractorCost > 0,
                        "The new LV extractor must still pay its real LV-circuit cost, spent "
                                + extractorCost);
                GTCEu.LOGGER.info("CampaignMvParts reused the paid phenolic LV parts: mixer {} -> "
                                + "{}, assembler {} -> {}, steam turbine {} -> {}; banked LV "
                                + "circuits {} -> {} (three salvaged parts spent none, extractor "
                                + "paid {})", PAID_MIXER, LV_MIXER, PAID_ASSEMBLER, LV_ASSEMBLER,
                        PAID_TURBINE, LV_TURBINE, lvBefore, s.count(lvCircuitId), extractorCost);
            } else {
                // Ordinary mode keeps the original four real workbench crafts.
                turbine = placeGenerator(s, LV_TURBINE,
                        machineId(GTMachines.STEAM_TURBINE[GTValues.LV]));
                extractor = placeProcessor(s, LV_EXTRACTOR,
                        machineId(GTMachines.EXTRACTOR[GTValues.LV]));
                assembler = placeProcessor(s, LV_ASSEMBLER,
                        machineId(GTMachines.ASSEMBLER[GTValues.LV]));
                mixer = placeProcessor(s, LV_MIXER,
                        machineId(GTMachines.MIXER[GTValues.LV]));
            }

            h.assertTrue(extractor.energyContainer.getInputVoltage() == 32
                            && assembler.energyContainer.getInputVoltage() == 32
                            && mixer.energyContainer.getInputVoltage() == 32
                            && turbine.energyContainer.getOutputVoltage() == 32,
                    "The LV rig must run at real LV 32 V, found extractor="
                            + extractor.energyContainer.getInputVoltage() + ", assembler="
                            + assembler.energyContainer.getInputVoltage() + ", mixer="
                            + mixer.energyContainer.getInputVoltage() + ", turbine="
                            + turbine.energyContainer.getOutputVoltage());

            Stage stage = new Stage(s, phenolic, turbine, extractor, assembler, mixer, glassDustId,
                    glassFluidId, woodDustId, glueFluidId, phenolicId, galliumId, arsenicId,
                    gaasId, smallGaasId, copperFineWireId, diodeId, silverWireId, goodBoardId);

            stage.faceTurbine(Direction.NORTH, extractor, "LV extractor");
            stage.beginPhase("glass extraction");
            ItemStack glassDust = s.take(glassDustId, GLASS_DUST);
            h.assertTrue(glassDust != null && glassDust.getCount() == GLASS_DUST
                            && glassDustId.equals(itemId(glassDust.getItem())),
                    "The bank must supply " + GLASS_DUST + " glass dust, found " + glassDust);
            h.assertTrue(extractor.importItems.insertItem(0, glassDust, false).isEmpty(),
                    "The LV extractor rejected the glass dust");
            GTCEu.LOGGER.info(phenolic
                    ? "CampaignMvParts placed a real LV extractor and moved the paid LV assembler, "
                            + "mixer and steam turbine into the final rig; starting from real ore "
                            + "products and the earned phenolic board"
                    : "CampaignMvParts placed a real LV extractor, assembler and mixer sharing one "
                            + "crafted LV steam turbine; starting from real ore products and the "
                            + "banked wood dust and glue");
            return stage;
        }

        // ---------------------------------------------------------------------------------------
        // Real wait callbacks: each one refills the shared turbine and waits for its processor.
        // ---------------------------------------------------------------------------------------

        private void waitGlass() {
            waitTick();
            int held = fluidAmount(extractor.exportFluids, glassFluidId);
            waitFor(held >= GLASS_NEEDED, "Waiting for " + GLASS_NEEDED
                    + " mB of molten glass from " + GLASS_DUST + " glass dust, found " + held);
        }

        private void waitPhenolicBoard() {
            waitTick();
            int made = count(assembler, phenolicId);
            waitFor(made >= 1, "Waiting for the LV assembler's phenolic board, found " + made);
        }

        private void waitGalliumArsenide() {
            waitTick();
            int made = count(mixer, gaasId);
            waitFor(made >= 2, "Waiting for two gallium arsenide dust from the LV mixer, found "
                    + made);
        }

        private void waitDiodes() {
            waitTick();
            int made = count(assembler, diodeId);
            waitFor(made >= DIODES, "Waiting for two real diodes from the LV assembler, found "
                    + made);
        }

        /** Bounded per-tick wait body: refill the active real turbine, then fail the deadline. */
        private void waitTick() {
            if (++phaseTicks > PHASE_DEADLINE_TICKS) {
                throw new IllegalStateException("CampaignMvParts exceeded "
                        + PHASE_DEADLINE_TICKS + " ticks waiting for " + phase + ": " + diagnose());
            }
            refill();
        }

        private void waitFor(boolean condition, String message) {
            if (!condition) throw new GameTestAssertException(message + " (" + diagnose() + ")");
        }

        private void beginPhase(String name) {
            phase = name;
            phaseTicks = 0;
        }

        // ---------------------------------------------------------------------------------------
        // Stage transitions
        // ---------------------------------------------------------------------------------------

        private void finishGlass() {
            FluidStack glass = extractor.exportFluids.drain(
                    GTMaterials.Glass.getFluid(GLASS_NEEDED), FluidAction.EXECUTE);
            h.assertTrue(glass.getAmount() == GLASS_NEEDED
                            && glass.isFluidEqual(GTMaterials.Glass.getFluid(1)),
                    "The LV extractor must deliver exactly " + GLASS_NEEDED
                            + " mB of glass, found " + glass);
            s.putFluid(glass);
            h.assertTrue(s.fluidCount(glassFluidId) == GLASS_NEEDED,
                    "The bank must hold exactly " + GLASS_NEEDED + " mB of earned glass, found "
                            + s.fluidCount(glassFluidId));
            requireRecipe(extractor, "extractor/extract_glass_dust", NO_DURATION_CHECK, 30,
                    "The LV extractor");
            h.assertTrue(extractor.importItems.getStackInSlot(0).isEmpty(),
                    "The extractor must consume both glass dust, found "
                            + extractor.importItems.getStackInSlot(0));
            GTCEu.LOGGER.info("CampaignMvParts extracted {} mB of real molten glass from {} glass "
                    + "dust at 30 EU/t", GLASS_NEEDED, GLASS_DUST);

            if (phenolic) {
                // The superseded quick route is skipped in phenolic mode: the one earned board is
                // already banked, so continue with the unchanged GaAs and diode work.
                beginGalliumArsenide();
                return;
            }
            beginPhenolicBoard();
        }

        private void beginPhenolicBoard() {
            beginPhase("phenolic board assembly");
            faceTurbine(Direction.SOUTH, assembler, "LV assembler");
            assembler.getCircuitInventory().setStackInSlot(0, IntCircuitBehaviour.stack(1));
            ItemStack woodDust = s.take(woodDustId, 1);
            h.assertTrue(woodDust != null && woodDust.getCount() == 1,
                    "The bank must supply one wood dust, found " + woodDust);
            h.assertTrue(assembler.importItems.insertItem(0, woodDust, false).isEmpty(),
                    "The LV assembler rejected the wood dust");
            FluidStack glue = s.takeFluid(glueFluidId, PHENOLIC_GLUE);
            h.assertTrue(glue != null && glue.getAmount() == PHENOLIC_GLUE,
                    "The bank must supply " + PHENOLIC_GLUE + " mB of earned glue, found "
                            + glue);
            h.assertTrue(assembler.importFluids.fill(glue, FluidAction.EXECUTE) == PHENOLIC_GLUE,
                    "The LV assembler rejected the glue");
        }

        private void finishPhenolicBoard() {
            requireRecipe(assembler, "assembler/phenolic_board", 150, 30,
                    "The LV assembler");
            int made = collect(assembler, phenolicId);
            h.assertTrue(made == 1,
                    "The LV assembler must produce exactly one phenolic board, drained " + made);
            h.assertTrue(s.count(phenolicId) == 1,
                    "The bank must hold exactly one earned phenolic board, found "
                            + s.count(phenolicId));
            h.assertTrue(assembler.importItems.getStackInSlot(0).isEmpty(),
                    "The phenolic recipe must consume the wood dust, found "
                            + assembler.importItems.getStackInSlot(0));
            h.assertTrue(fluidAmount(assembler.importFluids, glueFluidId) == 0,
                    "The phenolic recipe must consume all " + PHENOLIC_GLUE + " mB of glue, found "
                            + fluidAmount(assembler.importFluids, glueFluidId));
            GTCEu.LOGGER.info("CampaignMvParts assembled one real phenolic board from one wood "
                    + "dust and {} mB of earned glue at 30 EU/t", PHENOLIC_GLUE);

            beginGalliumArsenide();
        }

        private void beginGalliumArsenide() {
            beginPhase("gallium arsenide mixing");
            faceTurbine(Direction.WEST, mixer, "LV mixer");
            mixer.getCircuitInventory().setStackInSlot(0, IntCircuitBehaviour.stack(1));
            ItemStack gallium = s.take(galliumId, 1);
            h.assertTrue(gallium != null && gallium.getCount() == 1,
                    "The bank must supply one earned gallium dust, found " + gallium);
            h.assertTrue(mixer.importItems.insertItem(0, gallium, false).isEmpty(),
                    "The LV mixer rejected the gallium dust");
            ItemStack arsenic = s.take(arsenicId, 1);
            h.assertTrue(arsenic != null && arsenic.getCount() == 1,
                    "The bank must supply one earned arsenic dust, found " + arsenic);
            h.assertTrue(mixer.importItems.insertItem(1, arsenic, false).isEmpty(),
                    "The LV mixer rejected the arsenic dust");
        }

        private void finishGalliumArsenide() {
            requireRecipe(mixer, "mixer/gallium_arsenide", 200, 7, "The LV mixer");
            int made = collect(mixer, gaasId);
            h.assertTrue(made == 2,
                    "The LV mixer must produce exactly two gallium arsenide dust, drained " + made);
            h.assertTrue(s.count(gaasId) == 2,
                    "The bank must hold exactly two earned gallium arsenide dust, found "
                            + s.count(gaasId));
            h.assertTrue(mixer.importItems.getStackInSlot(0).isEmpty()
                            && mixer.importItems.getStackInSlot(1).isEmpty(),
                    "The mixer recipe must consume the gallium and arsenic dust, found "
                            + mixer.importItems.getStackInSlot(0) + " / "
                            + mixer.importItems.getStackInSlot(1));

            // gtceu:shaped/small_dust_disassembling_gallium_arsenide via the real workbench.
            int gaasBeforeBreak = s.count(gaasId);
            int smallBeforeBreak = s.count(smallGaasId);
            ItemStack small = s.make(smallGaasId, SMALL_GAAS);
            h.assertTrue(small != null && small.getCount() == SMALL_GAAS
                            && smallGaasId.equals(itemId(small.getItem())),
                    "CampaignStock.make must return " + SMALL_GAAS
                            + " small gallium arsenide dust, found " + small);
            h.assertTrue(s.count(gaasId) == gaasBeforeBreak - 1,
                    "The hand-craft must break exactly one GaAs dust, found " + gaasBeforeBreak
                            + " -> " + s.count(gaasId));
            h.assertTrue(s.count(smallGaasId) == smallBeforeBreak + SMALL_GAAS,
                    "The hand-craft must bank exactly " + SMALL_GAAS
                            + " small GaAs dust, found " + smallBeforeBreak + " -> "
                            + s.count(smallGaasId));
            GTCEu.LOGGER.info("CampaignMvParts mixed two real GaAs dust at 7 EU/t and hand-crafted "
                    + "the two small GaAs dust for the diodes");

            beginPhase("diode assembly");
            faceTurbine(Direction.SOUTH, assembler, "LV assembler");
            assembler.getCircuitInventory().setStackInSlot(0, ItemStack.EMPTY);
            h.assertTrue(assembler.getCircuitInventory().getStackInSlot(0).isEmpty(),
                    "The assembler program must be cleared before the diode recipe, found "
                            + assembler.getCircuitInventory().getStackInSlot(0));
            h.assertTrue(assembler.importItems.insertItem(1, small, false).isEmpty(),
                    "The LV assembler rejected the small GaAs dust");
            ItemStack copper = s.take(copperFineWireId, COPPER_FINE_WIRES);
            h.assertTrue(copper != null && copper.getCount() == COPPER_FINE_WIRES,
                    "The bank must supply " + COPPER_FINE_WIRES + " fine copper wire, found "
                            + copper);
            h.assertTrue(assembler.importItems.insertItem(0, copper, false).isEmpty(),
                    "The LV assembler rejected the fine copper wire");
            FluidStack glass = s.takeFluid(glassFluidId, GLASS_NEEDED);
            h.assertTrue(glass != null && glass.getAmount() == GLASS_NEEDED,
                    "The bank must supply " + GLASS_NEEDED + " mB of earned glass, found "
                            + glass);
            h.assertTrue(assembler.importFluids.fill(glass, FluidAction.EXECUTE) == GLASS_NEEDED,
                    "The LV assembler rejected the glass");
        }

        private void finish() {
            requireRecipe(assembler, "assembler/diode_glass", 400, 30, "The LV assembler");
            int made = collect(assembler, diodeId);
            h.assertTrue(made == DIODES,
                    "The LV assembler must produce exactly " + DIODES + " real diodes, drained "
                            + made);
            h.assertTrue(s.count(diodeId) == DIODES,
                    "The bank must hold exactly " + DIODES + " real diodes, found "
                            + s.count(diodeId));
            h.assertTrue(assembler.importItems.getStackInSlot(0).isEmpty()
                            && assembler.importItems.getStackInSlot(1).isEmpty(),
                    "The diode recipe must consume every wire and small GaAs dust, found "
                            + assembler.importItems.getStackInSlot(0) + " / "
                            + assembler.importItems.getStackInSlot(1));
            h.assertTrue(fluidAmount(assembler.importFluids, glassFluidId) == 0,
                    "The diode recipe must consume all " + GLASS_NEEDED + " mB of glass, found "
                            + fluidAmount(assembler.importFluids, glassFluidId));
            h.assertTrue(fluidAmount(extractor.exportFluids, glassFluidId) == 0,
                    "The extractor must be drained, found "
                            + fluidAmount(extractor.exportFluids, glassFluidId) + " mB");
            h.assertTrue(assembler.getCircuitInventory().getStackInSlot(0).isEmpty(),
                    "The assembler program must stay cleared, found "
                            + assembler.getCircuitInventory().getStackInSlot(0));

            // gtceu:shaped/good_circuit_board: 8 silver single wires + 1 phenolic board.
            int silverBefore = s.count(silverWireId);
            int boardBefore = s.count(phenolicId);
            h.assertTrue(silverBefore == silverWireBefore,
                    "No stage may spend silver wire before the good-board craft: " + silverWireBefore
                            + " -> " + silverBefore);
            h.assertTrue(silverBefore >= SILVER_WIRES && boardBefore == 1,
                    "The good-board craft needs " + SILVER_WIRES + " silver wires and one "
                            + "phenolic board, found " + silverBefore + " wires and "
                            + boardBefore + " boards");
            ItemStack good = s.make(goodBoardId, 1);
            h.assertTrue(good != null && good.getCount() == 1
                            && good.is(GTItems.GOOD_CIRCUIT_BOARD.get()),
                    "The loaded good_circuit_board recipe must return one good circuit board, "
                            + "found " + good);
            h.assertTrue(s.count(silverWireId) == silverBefore - SILVER_WIRES,
                    "The good-board craft must consume exactly " + SILVER_WIRES
                            + " silver wires, " + silverBefore + " -> " + s.count(silverWireId));
            h.assertTrue(s.count(phenolicId) == boardBefore - 1,
                    "The good-board craft must consume exactly one phenolic board, "
                            + boardBefore + " -> " + s.count(phenolicId));
            s.put(good);
            h.assertTrue(s.count(goodBoardId) == 1,
                    "The bank must hold exactly one good circuit board, found "
                            + s.count(goodBoardId));

            // Exact ledger: every input this stage took left the bank by the stated amount.
            h.assertTrue(s.count(glassDustId) == glassDustBefore - GLASS_DUST,
                    "The glass-dust ledger must close: " + glassDustBefore + " -> "
                            + s.count(glassDustId));
            if (!phenolic) {
                h.assertTrue(s.count(woodDustId) == woodDustBefore - 1,
                        "The wood-dust ledger must close: " + woodDustBefore + " -> "
                                + s.count(woodDustId));
            }
            h.assertTrue(s.count(copperFineWireId) == copperWireBefore - COPPER_FINE_WIRES,
                    "The fine copper wire ledger must close: " + copperWireBefore + " -> "
                            + s.count(copperFineWireId));
            h.assertTrue(s.count(galliumId) == galliumBefore - 1,
                    "The gallium ledger must close: " + galliumBefore + " -> "
                            + s.count(galliumId));
            h.assertTrue(s.count(arsenicId) == arsenicBefore - 1,
                    "The arsenic ledger must close: " + arsenicBefore + " -> "
                            + s.count(arsenicId));
            if (!phenolic) {
                h.assertTrue(s.fluidCount(glueFluidId) == glueBefore - PHENOLIC_GLUE,
                        "The glue ledger must close: " + glueBefore + " -> "
                                + s.fluidCount(glueFluidId));
            }
            h.assertTrue(s.fluidCount(glassFluidId) == 0,
                    "The glass ledger must close, found " + s.fluidCount(glassFluidId) + " mB");
            h.assertTrue(s.count(phenolicId) == 0,
                    "The only phenolic board must be spent on the good board, found "
                            + s.count(phenolicId));
            h.assertTrue(s.count(gaasId) == 1,
                    "Exactly one of the two earned GaAs dust remains after the hand-craft, found "
                            + s.count(gaasId));
            h.assertTrue(s.count(smallGaasId) == SMALL_GAAS,
                    "The two unused small GaAs dust from the hand-craft must stay banked, found "
                            + s.count(smallGaasId));
            h.assertTrue(steamDrawn > 0 && steamBefore - s.fluidCount(STEAM_ID) == steamDrawn,
                    "The steam ledger must close: " + steamBefore + " -> "
                            + s.fluidCount(STEAM_ID) + " with " + steamDrawn + " mB drawn");

            // The stage must leave its own two real blocks in place for the unlocked MV recipe.
            h.assertTrue(MetaMachine.getMachine(h.getLevel(), h.absolutePos(LV_ASSEMBLER))
                            instanceof SimpleTieredMachine,
                    "The real LV assembler must stay at " + LV_ASSEMBLER + " for the MV upgrade");
            h.assertTrue(MetaMachine.getMachine(h.getLevel(), h.absolutePos(LV_TURBINE))
                            instanceof SimpleGeneratorMachine,
                    "The real LV steam turbine must stay at " + LV_TURBINE + " for the MV upgrade");
            if (phenolic) {
                h.assertTrue(h.getBlockState(PAID_MIXER).isAir()
                                && h.getBlockState(PAID_ASSEMBLER).isAir()
                                && h.getBlockState(PAID_TURBINE).isAir(),
                        "The salvaged phenolic origins " + PAID_MIXER + " / " + PAID_ASSEMBLER
                                + " / " + PAID_TURBINE + " must stay air");
            }

            GTCEu.LOGGER.info("CampaignMvParts banked {} real diodes and one real good circuit "
                            + "board from {} mB of glass and {} mB of steam",
                    DIODES, GLASS_NEEDED, steamDrawn);
        }

        // ---------------------------------------------------------------------------------------
        // Real rig plumbing
        // ---------------------------------------------------------------------------------------

        private void faceTurbine(Direction facing, SimpleTieredMachine machine, String label) {
            turbine.setFrontFacing(facing);
            h.assertTrue(turbine.getFrontFacing() == facing,
                    "The LV steam turbine must face the " + label + " (" + facing + "), found "
                            + turbine.getFrontFacing());
            h.assertTrue(turbine.getPos().relative(facing).equals(machine.getPos()),
                    "The LV steam turbine at " + turbine.getPos() + " must sit directly on the "
                            + facing + " face of " + machine.getPos());
            h.assertTrue(turbine.energyContainer.outputsEnergy(facing)
                            && machine.energyContainer.inputsEnergy(facing.getOpposite()),
                    "The turbine and " + label + " must exchange GTM energy directly on "
                            + facing);
        }

        /** Fills the real turbine tank with exactly the steam the campaign ledger can still supply. */
        private void refill() {
            int capacity = turbine.importFluids.getTankCapacity(0);
            require(capacity > 0, "The real LV steam turbine must expose a positive tank");
            int space = capacity - turbine.importFluids.getFluidInTank(0).getAmount();
            if (space <= 0) return;
            int accepted = turbine.importFluids.fill(GTMaterials.Steam.getFluid(space),
                    FluidAction.SIMULATE);
            if (accepted <= 0) return;
            FluidStack steam = s.takeFluid(STEAM_ID, accepted);
            require(steam != null && steam.getAmount() == accepted
                            && steam.isFluidEqual(GTMaterials.Steam.getFluid(1)),
                    "The bank returned " + steam + " for " + accepted + " mB of steam");
            int filled = turbine.importFluids.fill(steam, FluidAction.EXECUTE);
            require(filled == accepted,
                    "The real LV steam turbine rejected " + accepted + " mB of steam, accepted "
                            + filled);
            steamDrawn += filled;
        }

        private void requireRecipe(SimpleTieredMachine machine, String path, int duration, long eut,
                String what) {
            GTRecipe applied = machine.getRecipeLogic().getLastRecipe();
            h.assertTrue(applied != null, what + " must run gtceu:" + path + ", last recipe was "
                    + "null");
            h.assertTrue(path.equals(applied.getId().getPath()),
                    what + " must run gtceu:" + path + ", last was " + applied.getId());
            if (duration != NO_DURATION_CHECK) {
                h.assertTrue(applied.duration == duration,
                        what + " must take " + duration + " ticks for gtceu:" + path + ", last "
                                + "was " + applied.duration);
            }
            h.assertTrue(applied.getInputEUt().getTotalEU() == eut,
                    what + " must draw " + eut + " EU/t for gtceu:" + path + ", last was "
                            + applied.getInputEUt().getTotalEU() + " EU/t");
        }

        private String diagnose() {
            return "phase=" + phase + ", ticks=" + phaseTicks
                    + ", turbineSteam=" + fluidAmount(turbine.importFluids, STEAM_ID) + " mB"
                    + ", extractor=" + describe(extractor)
                    + ", assembler=" + describe(assembler)
                    + ", mixer=" + describe(mixer)
                    + ", assemblerCircuit=" + assembler.getCircuitInventory().getStackInSlot(0)
                    + ", bank[glassDust=" + s.count(glassDustId)
                    + ", glue=" + s.fluidCount(glueFluidId) + " mB"
                    + ", glass=" + s.fluidCount(glassFluidId) + " mB"
                    + ", gallium=" + s.count(galliumId)
                    + ", arsenic=" + s.count(arsenicId)
                    + ", phenolic=" + s.count(phenolicId)
                    + ", gaas=" + s.count(gaasId)
                    + ", smallGaas=" + s.count(smallGaasId)
                    + ", diodes=" + s.count(diodeId)
                    + ", goodBoards=" + s.count(goodBoardId) + "]";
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
                "The LV industry rig needs empty space at " + pos + ", found "
                        + s.h.getBlockState(pos));
        Block block = Block.byItem(crafted.getItem());
        s.h.assertTrue(block != Blocks.AIR, "Crafted " + id + " has no placeable block form");
        s.h.setBlock(pos, block);
    }

    /**
     * Physically moves one already-paid machine block from its real origin to {@code to}. Contents
     * held by the machine (items, fluids, program circuits) are drained into the shared bank first;
     * the block is removed, the origin is proven air with no registered machine, and the same
     * registry item is placed at the destination. Nothing is crafted, spawned or credited, so reuse
     * spends no banked input.
     */
    private static <T extends WorkableTieredMachine> T salvage(CampaignStock s,
            BlockPos from, BlockPos to, String expectedId, Class<T> type, String label) {
        GameTestHelper h = s.h;
        MetaMachine found = MetaMachine.getMachine(h.getLevel(), h.absolutePos(from));
        h.assertTrue(found != null, "The paid " + label + " must still exist at " + from);
        h.assertTrue(type.isInstance(found), "The paid " + label + " at " + from + " must be a "
                + type.getSimpleName() + ", found " + found);
        T source = type.cast(found);
        String actualId = itemId(source.getDefinition().asStack());
        h.assertTrue(expectedId.equals(actualId), "The paid " + label + " at " + from
                + " must be the real registry machine " + expectedId + ", found " + actualId);
        h.assertTrue(!source.getRecipeLogic().isWorking(), "The paid " + label + " at " + from
                + " must be idle before salvage, found " + source.getRecipeLogic().getStatus());

        Direction facing = source.getFrontFacing();
        // Stored EU was really earned, but a dismantled block cannot carry it; exhaust it honestly
        // and prove the relocated block does not inherit a phantom buffer.
        long exhaustedEu = source.energyContainer.getEnergyStored();
        int items = bankItems(s, source.importItems) + bankItems(s, source.exportItems);
        int fluids = bankFluids(s, source.importFluids) + bankFluids(s, source.exportFluids);
        int programs = source instanceof SimpleTieredMachine processor
                ? bankItems(s, processor.getCircuitInventory()) : 0;

        Block block = h.getBlockState(from).getBlock();
        h.assertTrue(block != Blocks.AIR, "The paid " + label + " at " + from
                + " must be a real placed block, found " + block);
        ItemStack moved = new ItemStack(block.asItem());
        h.assertTrue(expectedId.equals(itemId(moved.getItem())), "The paid " + label + " at " + from
                + " must be the real registry item " + expectedId + ", found " + moved);

        h.setBlock(from, Blocks.AIR.defaultBlockState());
        h.assertTrue(h.getBlockState(from).isAir(), "The salvaged origin " + from + " must become "
                + "air, found " + h.getBlockState(from));
        h.assertTrue(MetaMachine.getMachine(h.getLevel(), h.absolutePos(from)) == null,
                "No machine may stay registered at the salvaged origin " + from);

        place(s, to, moved, label);
        h.assertTrue(expectedId.equals(itemId(h.getBlockState(to).getBlock().asItem())),
                "The relocated " + label + " at " + to + " must still be the real registry item "
                        + expectedId + ", found " + h.getBlockState(to).getBlock());
        MetaMachine placed = MetaMachine.getMachine(h.getLevel(), h.absolutePos(to));
        h.assertTrue(type.isInstance(placed), "The relocated " + label + " at " + to + " must be a "
                + type.getSimpleName() + ", found " + placed);
        T result = type.cast(placed);
        result.setFrontFacing(facing);
        h.assertTrue(result.getFrontFacing() == facing, "The relocated " + label
                + " must keep its real front face " + facing + ", found " + result.getFrontFacing());
        h.assertTrue(!result.getRecipeLogic().isWorking(), "The relocated " + label
                + " must start idle, found " + result.getRecipeLogic().getStatus());
        h.assertTrue(result.energyContainer.getEnergyStored() == 0,
                "The relocated " + label + " must not carry phantom EU, found "
                        + result.energyContainer.getEnergyStored() + " EU");
        GTCEu.LOGGER.info("CampaignMvParts salvaged the {}: origin {} -> {}, real {}; banked {} "
                        + "item(s), {} mB of fluid and {} program circuit(s); exhausted {} EU with "
                        + "the dismantled block", label, from, to, expectedId, items, fluids,
                programs, exhaustedEu);
        return result;
    }

    /** Moves every real item held by {@code handler} into the shared bank. */
    private static int bankItems(CampaignStock s, IItemHandler handler) {
        int total = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            ItemStack extracted = handler.extractItem(slot, stack.getCount(), false);
            if (!extracted.isEmpty()) {
                total += extracted.getCount();
                s.put(extracted);
            }
        }
        return total;
    }

    /** Moves every real fluid held by {@code tank} into the shared bank. */
    private static int bankFluids(CampaignStock s, NotifiableFluidTank tank) {
        int total = 0;
        for (int index = 0; index < tank.getTanks(); index++) {
            // getFluidInTank hands back the live internal stack; drainInternal shrinks that same
            // stack in place, so the expectation is copied before the drain and never read again
            // afterwards.
            FluidStack stored = tank.getFluidInTank(index).copy();
            if (stored.isEmpty()) continue;
            String expectedId = fluidId(stored.getFluid());
            int expectedMb = stored.getAmount();
            FluidStack drained = tank.drainInternal(stored, FluidAction.EXECUTE);
            require(drained.getAmount() == expectedMb
                            && drained.getFluid() == stored.getFluid(),
                    "Tank " + index + " of the salvaged machine must drain exactly the "
                            + expectedId + " x " + expectedMb
                            + " mB sampled before the drain, paid " + drained.getAmount()
                            + " mB");
            total += drained.getAmount();
            s.putFluid(drained);
        }
        return total;
    }

    private static ItemStack craft(CampaignStock s, String id, int count) {
        String lvCircuitId = itemId(GTItems.ELECTRONIC_CIRCUIT_LV.asStack());
        int lvCircuitBefore = s.count(lvCircuitId);
        GTCEu.LOGGER.info("CampaignMvParts is crafting {} x {} through the real workbench "
                + "(banked LV circuits: {})", count, id, lvCircuitBefore);
        ItemStack crafted = s.make(id, count);
        s.h.assertTrue(crafted != null && !crafted.isEmpty() && crafted.getCount() == count,
                "CampaignStock.make(" + id + ", " + count + ") returned " + crafted);
        GTCEu.LOGGER.info("CampaignMvParts crafted {} x {} (banked LV circuits: {} -> {})",
                count, id, lvCircuitBefore, s.count(lvCircuitId));
        return crafted;
    }

    private static void assertRecipeLoaded(GameTestHelper h, String path) {
        var loaded = h.getLevel().getRecipeManager().byKey(GTCEu.id(path)).orElse(null);
        h.assertTrue(loaded != null,
                "The loaded recipe manager must contain gtceu:" + path + ", found " + loaded);
    }

    /** Permanently fails instead of letting a real-plumbing fault look like a transient wait. */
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
