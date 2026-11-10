package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.data.recipe.CustomTags;
import dev.stellarquantum.steam.BronzePressureMachines;
import dev.stellarquantum.steam.BronzeSteamEjectorMachine;
import dev.stellarquantum.steam.BronzeVacuumChamberMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamBatchMultiblockMachine;
import dev.stellarquantum.steam.SteamItems;
import dev.stellarquantum.steam.SteamMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.foil;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rodLong;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireFine;
import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.wireGtSingle;

/**
 * The circuit-free pressure-tube bootstrap of the isolated circuit campaign.
 *
 * <p>This stage runs immediately after {@link CampaignGlass}, which banked the smelted glass tubes.
 * It proves a zero-circuit start, deposits exactly one naturally mined diamond, and pays for the
 * bronze steam ejector, bronze vacuum chamber and bronze pressure pipe through the real loaded
 * workbench recipes. The chamber then runs its real ambient glue batches (four sticky resin and a
 * reusable long iron rod catalyst per 200 mB) and its real 20 kPa vacuum-tube batches; every tube is
 * drained from the placed chamber's export handler into the shared bank. No tube, core, machine or
 * recipe is injected or mocked.</p>
 *
 * <p><b>Why the bulk stays on the bronze chamber.</b> The cheaper LV assembler batch
 * ({@code stellar_quantum_steam:assembler/vacuum_tube_batch_copper}, four tubes from 100 mB glue)
 * needs a real LV assembler and turbine, which together cost five earned LV circuits, so it cannot
 * run before the first LV circuit this stage enables. The air-gated chamber batch (two tubes from
 * 200 mB glue) is therefore the only circuit-free bulk route, and 64 batches make 128 tubes: 96 for
 * the 48 LV circuits, two for the first LV heat hatches, two paid to the fine-wire bridge below and
 * 28 reserve for the ULV heat, chemical and electronic-processor parts, the sealed-wood setup, the
 * steam machines and the tower LV heat hatch.</p>
 *
 * <p><b>The fine-wire bridge.</b> The 48 LV circuits also need 96 fine copper wires for their
 * resistors and the later diode stage needs eight more, while the starting stock holds only 256.
 * The chamber route costs two fine wires per tube, so running all 64 batches would leave no fine
 * wire for those stages. This stage therefore also runs the mod's shipped
 * {@code steam_wire_mill} blueprint after the pressure batches (the same kind of real world
 * structure shell that {@link CampaignSteam} uses for its centrifuge). The blueprint controller is
 * discarded and replaced with a really crafted {@code steam_wire_mill} controller, paid by two of
 * the earned vacuum tubes plus its real workbench motor, casings and steel frames. The native
 * wiremill route turns one copper single wire into four fine copper wires, so twenty-eight real
 * batches turn twenty-eight copper single wires into 112 fine copper wires, leaving 112 fine
 * wires: 104 cover the later resistors and diodes and eight remain spare.</p>
 *
 * <p>Ledger, all paid from {@link CampaignStock}: 16 glass tubes, 32 tin foil and 48 lead single
 * wires become 64 real cores, 128 steel rods become 128 real steel rings, 256 sticky resin and
 * 64,000 mB water become 12,800 mB glue, 256
 * fine copper wires are consumed by the tubes, 28 copper single wires and real steam become 112
 * fine wires, 819,200 mB steam is metered into the chamber (plus the ejector and wiremill strokes)
 * and the single diamond is spent by the chamber craft. After the paid wiremill controller the bank
 * holds 126 real vacuum tubes and 112 fine wires; the water credit is spent exactly by the glue
 * batches.</p>
 */
public final class CampaignPressure {

    /**
     * 64 chamber batches, two tubes each: 96 tubes for the 48 LV circuits, two for the first LV
     * heat hatches, two paid to the fine-wire bridge and 28 spare for the ULV and steam-era
     * machines that also need real tubes.
     */
    private static final int TUBE_BATCHES = 64;
    private static final int TUBES_PER_BATCH = 2;
    private static final int TUBE_TARGET = TUBE_BATCHES * TUBES_PER_BATCH;

    /** Each tube batch consumes one core, two steel rings and four fine copper wires. */
    private static final int CORES_PER_TUBE_BATCH = 1;
    private static final int RINGS_PER_TUBE_BATCH = 2;
    private static final int FINE_WIRES_PER_TUBE_BATCH = 4;
    /**
     * One handcrafted core batch ({@code "FGF" / "WWW"}) turns one glass tube, two tin foil and
     * three lead single wires into four cores.
     */
    private static final int CORES_PER_GLASS_TUBE = 4;
    private static final int TIN_FOIL_PER_CORE_CRAFT = 2;
    private static final int LEAD_WIRES_PER_CORE_CRAFT = 3;
    private static final int CORE_COUNT = TUBE_BATCHES * CORES_PER_TUBE_BATCH;
    private static final int RING_COUNT = TUBE_BATCHES * RINGS_PER_TUBE_BATCH;
    private static final int CORE_CRAFTS = CORE_COUNT / CORES_PER_GLASS_TUBE;
    private static final int GLASS_TUBES_USED = CORE_CRAFTS;
    private static final int TIN_FOIL_USED = CORE_CRAFTS * TIN_FOIL_PER_CORE_CRAFT;
    private static final int LEAD_WIRES_USED = CORE_CRAFTS * LEAD_WIRES_PER_CORE_CRAFT;

    /**
     * The fine-wire bridge: the native steam wiremill route turns one copper single wire into four
     * fine copper wires, so twenty-eight batches both consume the twenty-eight paid single wires and
     * return the unchanged 112 later-stage fine-wire target.
     */
    private static final int FINE_WIRE_TARGET = 112;
    private static final int FINE_WIRES_PER_BATCH = 4;
    private static final int FINE_WIRE_BATCHES = FINE_WIRE_TARGET / FINE_WIRES_PER_BATCH;
    private static final int FINE_WIRES_PRODUCED = FINE_WIRE_BATCHES * FINE_WIRES_PER_BATCH;
    private static final String WIRE_MILL_ID = "stellar_quantum_steam:steam_wire_mill";
    /** Exact item positions in the shipped 8x3x3 steam_wire_mill blueprint. */
    private static final BlockPos MILL_ORIGIN = new BlockPos(12, 1, 2);
    private static final BlockPos MILL_CONTROLLER = MILL_ORIGIN.offset(6, 1, 0);
    private static final BlockPos MILL_STEAM_HATCH = MILL_ORIGIN.offset(2, 1, 0);
    private static final BlockPos MILL_INPUT_BUS = MILL_ORIGIN.offset(5, 1, 0);
    private static final BlockPos MILL_OUTPUT_BUS = MILL_ORIGIN.offset(7, 1, 0);
    private static final int MILL_WIRE_SLOT = 0;
    private static final int MILL_CIRCUIT_SLOT = 1;
    private static final int MILL_PROGRAMMED_CIRCUIT = 3;
    private static final int MILL_DEADLINE_TICKS = 10_000;
    /** One native wiremill batch on one copper single wire spends exactly 680 mB of real steam. */
    private static final int MILL_STEAM_PER_BATCH = 680;

    private static final int GLUE_MB = 200;
    private static final int GLUE_RESIN = 4;
    private static final int GLUE_WATER_MB = 1_000;
    /** Low-pressure steam machines spend eight mB of steam per real working tick. */
    private static final int STEAM_PER_WORK_TICK = 8;
    private static final int GLUE_STEAM =
            PressureLabContract.GLUE_WORK_TICKS * STEAM_PER_WORK_TICK;
    private static final int TUBE_STEAM =
            PressureLabContract.TUBE_WORK_TICKS * STEAM_PER_WORK_TICK;
    private static final double VACUUM_START_LIMIT = PressureLabContract.PRESSURE_REQUIRED_PA * 1.05D;
    private static final double PUMP_TARGET_PA = 20_500.0D;
    private static final int PUMP_TANK = BronzeSteamEjectorMachine.STEAM_CAPACITY;
    private static final int PUMP_STROKE = BronzeSteamEjectorMachine.STEAM_PER_PULSE;

    // x=6..8 / z=4 is outside every other campaign rig (glass z=25, steam y=8, heat z=25..34,
    // ore x=11+/z=42+, LV industry x=48+, blast x=39+, aluminium x=44+).
    private static final BlockPos PUMP_POS = new BlockPos(6, 1, 4);
    private static final BlockPos PIPE_POS = new BlockPos(7, 1, 4);
    private static final BlockPos CHAMBER_POS = new BlockPos(8, 1, 4);

    private static final int STAGE_DEADLINE_TICKS = 300_000;
    private static final int GLUE_DEADLINE_TICKS = 5_000;
    private static final int PUMP_DEADLINE_TICKS = 8_000;
    private static final int TUBE_DEADLINE_TICKS = 4_000;

    private CampaignPressure() {}

    /**
     * Appends the whole circuit-free pressure stage. The caller must have run
     * {@link CampaignGlass} first; the stage exits with the shared bank holding {@code TUBE_TARGET}
     * real vacuum tubes and the placed pressure rig still in the world.
     */
    public static void append(GameTestSequence q, CampaignStock stock) {
        Rig[] rig = new Rig[1];
        q.thenExecute(() -> {
            try {
                rig[0] = Rig.build(stock);
            } catch (RuntimeException failure) {
                GTCEu.LOGGER.error("CampaignPressure could not build the pressure rig", failure);
                throw new IllegalStateException(
                        "CampaignPressure setup: " + failure.getMessage(), failure);
            }
        });
        for (int batch = 0; batch < TUBE_BATCHES; batch++) {
            final boolean proof = batch == 0;
            final String gluePhase = "glue batch " + (batch + 1);
            final String pumpPhase = "pump-down for tube batch " + (batch + 1);
            final String tubePhase = "vacuum tube batch " + (batch + 1);
            q.thenExecute(() -> rig[0].loadGlueBatch())
                    .thenWaitUntil(() -> rig[0].waitGlueBatch())
                    .thenExecute(() -> rig[0].failIfTimedOut(gluePhase))
                    .thenIdle(1)
                    .thenExecute(() -> rig[0].finishGlueBatch())
                    // A real cleanup failure must stay terminal: the glue finish gets its own tick
                    // so the following tube load cannot overwrite the first captured exception.
                    .thenIdle(1)
                    .thenExecute(() -> rig[0].loadTubeBatch());
            if (proof) {
                // Prove the 20 kPa recipe is genuinely gated before any pumping starts.
                q.thenIdle(40).thenExecute(() -> rig[0].assertAtmosphericInert());
            }
            q.thenExecute(() -> rig[0].beginPumpDown())
                    .thenWaitUntil(() -> rig[0].waitPumpDown())
                    .thenExecute(() -> rig[0].failIfTimedOut(pumpPhase))
                    .thenIdle(1)
                    .thenExecute(() -> rig[0].finishPumpDown())
                    .thenWaitUntil(() -> rig[0].waitTubeBatch())
                    .thenExecute(() -> rig[0].failIfTimedOut(tubePhase))
                    .thenIdle(1)
                    .thenExecute(() -> rig[0].finishTubeBatch())
                    // Same terminal-failure guard for the tube cleanup: the next batch's glue load
                    // may not mask this finish's exception in the same tick.
                    .thenIdle(1);
        }
        // The earned tubes now pay for the auxiliary wiremill that returns the later-stage fine
        // wire budget; the pressure chamber itself has already paid every tube batch.
        q.thenExecute(() -> {
                    try {
                        rig[0].buildWireMill();
                    } catch (RuntimeException failure) {
                        GTCEu.LOGGER.error(
                                "CampaignPressure could not build the wiremill bridge", failure);
                        throw new IllegalStateException(
                                "CampaignPressure wiremill setup: " + failure.getMessage(),
                                failure);
                    }
                })
                .thenWaitUntil(() -> rig[0].waitWireMillFormed())
                .thenExecute(() -> rig[0].failIfTimedOut("steam wiremill formation"))
                .thenIdle(1)
                .thenExecute(() -> rig[0].programWireMill());
        for (int batch = 0; batch < FINE_WIRE_BATCHES; batch++) {
            final String millPhase = "steam wiremill fine-wire batch " + (batch + 1);
            q.thenExecute(() -> rig[0].loadMillBatch())
                    .thenWaitUntil(() -> rig[0].waitMillBatch())
                    .thenExecute(() -> rig[0].failIfTimedOut(millPhase))
                    .thenIdle(1)
                    .thenExecute(() -> rig[0].finishMillBatch());
        }
        q.thenExecute(() -> rig[0].finishWireMill());
        q.thenExecute(() -> rig[0].verifyFinal());
    }

    private static final class Rig {

        private final GameTestHelper h;
        private final CampaignStock stock;
        private final Item resinItem;
        private final Item rodItem;
        private final Item ringItem;
        private final Item fineWireItem;
        private final Item tinFoilItem;
        private final Item leadWireItem;
        private final Item steelRodItem;
        private final Item copperWireItem;
        private final Item copperIngotItem;
        private final Item coreItem;
        private final Item tubeItem;
        private final Fluid glueFluid;

        private BronzeSteamEjectorMachine pump;
        private BronzeVacuumChamberMachine chamber;
        private SteamBatchMultiblockMachine mill;
        private ItemBusPartMachine millInput;
        private ItemBusPartMachine millOutput;
        private FluidHatchPartMachine millSteam;
        private long millDeadline;
        private boolean millBuilt;
        private int fineWireBatches;
        private int millFineWires;
        private long millSteamWithdrawn;
        private long millSteamReturned;
        private int millControllerTubesUsed;
        private int millControllerLeadUsed;
        private int millControllerSteelRodUsed;
        private int copperWireBefore;
        private int copperIngotBefore;
        private ResourceLocation millRecipeId;
        /** Terminal deadline miss, recorded by a wait predicate and failed by the next step. */
        private String timeout;

        private long stageStart;
        private long gluePhaseDeadline;
        private long pumpPhaseDeadline;
        private long tubePhaseDeadline;
        private boolean pumpNeeded;
        private boolean tubeStartCaptured;
        private double tubeStartPressure;
        /**
         * Exact glue recipe captured while the glue batch was genuinely working. The idle recipe
         * logic resets its last recipe after the pre-finish idle tick, so the finish audit must read
         * this per-batch snapshot and never re-read {@code getLastRecipe()} at idle.
         */
        private GTRecipe glueActive;
        /** Exact tube recipe captured while the tube batch was genuinely working. */
        private GTRecipe tubeActive;

        private int glueBatches;
        private int tubeBatches;
        private int glueProduced;
        private int tubesMade;
        private long chamberSteamWithdrawn;
        private long pumpWithdrawn;
        private long pumpReturned;

        private int glassBefore;
        private int tinFoilBefore;
        private int leadWireBefore;
        private int steelRodBefore;
        private int fineWireBefore;
        private int resinBefore;
        private int waterBefore;
        private int steamBefore;
        private int pipeCraftExtra;

        private Rig(GameTestHelper h, CampaignStock stock) {
            this.h = h;
            this.stock = stock;
            this.resinItem = GTItems.STICKY_RESIN.get();
            this.rodItem = ChemicalHelper.get(rodLong, GTMaterials.Iron).getItem();
            this.ringItem = ChemicalHelper.get(TagPrefix.ring, GTMaterials.Steel).getItem();
            this.fineWireItem = ChemicalHelper.get(wireFine, GTMaterials.Copper).getItem();
            this.tinFoilItem = ChemicalHelper.get(foil, GTMaterials.Tin).getItem();
            this.leadWireItem = ChemicalHelper.get(wireGtSingle, GTMaterials.Lead).getItem();
            this.steelRodItem = ChemicalHelper.get(TagPrefix.rod, GTMaterials.Steel).getItem();
            this.copperWireItem = ChemicalHelper.get(wireGtSingle, GTMaterials.Copper).getItem();
            this.copperIngotItem = ChemicalHelper.get(TagPrefix.ingot, GTMaterials.Copper).getItem();
            this.coreItem = SteamItems.VACUUM_TUBE_COMPONENTS.get();
            this.tubeItem = GTItems.VACUUM_TUBE.get();
            this.glueFluid = GTMaterials.Glue.getFluid(1).getFluid();
        }

        private static Rig build(CampaignStock stock) {
            GameTestHelper h = stock.h;
            // The full campaign must run the pressure epoch, not the removed hand-tube route.
            PressureLabContract.assertEnabled(h);
            PressureLabContract.assertRecipeEpoch(h);

            Rig rig = new Rig(h, stock);
            rig.stageStart = h.getTick();
            rig.assertCircuitFreeStart();
            rig.assertWorkbenchRoutes();
            // The one mined diamond and the machine parts are the pressure contract's own
            // provisioning, so this stage reuses it instead of re-implementing it.
            PressureLabContract.seedOneMinedDiamond(stock);
            rig.placePressureLine();
            rig.captureRawLedger();
            rig.craftConsumables();

            GTCEu.LOGGER.info("CampaignPressure placed the real bronze ejector/chamber/pipe at "
                    + "{}/{}/{} and paid the one mined diamond through the chamber craft",
                    PUMP_POS, PIPE_POS, CHAMBER_POS);
            return rig;
        }

        // -----------------------------------------------------------------------------------------
        // Circuit-free contract and workbench provenance
        // -----------------------------------------------------------------------------------------

        /**
         * The pre-glass contract cannot call {@link PressureLabContract#assertZeroCircuitStart}:
         * that check requires a zero-glass bank, while this stage runs after CampaignGlass and must
         * hold the full core allocation. The zero-circuit, diamond and machine floor is re-asserted
         * here only because of that glass precondition.
         */
        private void assertCircuitFreeStart() {
            List<Item> circuits = taggedCircuits();
            h.assertFalse(circuits.isEmpty(),
                    "GTCEu's circuit item tags must be bound before the zero-circuit check");
            for (Item circuit : circuits) {
                h.assertTrue(stock.count(itemId(circuit)) == 0,
                        "The pressure stage must start with zero " + itemId(circuit));
            }
            h.assertTrue(stock.count(PressureLabContract.CORE_ID) == 0,
                    "The pressure stage must start with zero vacuum-tube cores");
            h.assertTrue(stock.count(PressureLabContract.VACUUM_TUBE_ID) == 0,
                    "The pressure stage must start with zero vacuum tubes");
            h.assertTrue(stock.fluidCount(PressureLabContract.GLUE_ID) == 0,
                    "The pressure stage must start with zero glue");
            h.assertTrue(stock.count("minecraft:diamond") == 0,
                    "The pressure stage must start with zero diamonds");
            for (String machine : List.of(PressureLabContract.PUMP_ID,
                    PressureLabContract.CHAMBER_ID, PressureLabContract.PIPE_ID)) {
                h.assertTrue(stock.count(machine) == 0,
                        "The pressure stage must start with zero " + machine);
            }
            int glass = stock.count(PressureLabContract.GLASS_TUBE_ID);
            h.assertTrue(glass >= GLASS_TUBES_USED,
                    "CampaignGlass must bank at least " + GLASS_TUBES_USED
                            + " smelted glass tubes for the " + TUBE_TARGET
                            + "-tube pressure run, found " + glass);
        }

        private void assertWorkbenchRoutes() {
            for (String path : List.of("shaped/bronze_steam_ejector",
                    "shaped/bronze_vacuum_chamber", "shaped/bronze_pressure_pipe",
                    PressureLabContract.CORE_HANDCRAFT_RECIPE)) {
                PressureLabContract.requiredRecipe(h, path);
            }
        }

        private List<Item> taggedCircuits() {
            List<Item> circuits = new ArrayList<>();
            for (TagKey<Item> tag : CustomTags.CIRCUITS_ARRAY) {
                for (Item item : ForgeRegistries.ITEMS.tags().getTag(tag)) {
                    if (!circuits.contains(item)) circuits.add(item);
                }
            }
            return circuits;
        }

        // -----------------------------------------------------------------------------------------
        // The real machine crafts and placement
        // -----------------------------------------------------------------------------------------

        private void placePressureLine() {
            for (BlockPos pos : List.of(PUMP_POS, PIPE_POS, CHAMBER_POS, PUMP_POS.west(),
                    CHAMBER_POS.south(), CHAMBER_POS.north())) {
                h.assertTrue(h.getBlockState(pos).isAir(),
                        "The pressure rig needs empty space at " + pos + ", found "
                                + h.getBlockState(pos));
            }

            // The chamber is crafted first so the single mined diamond is provably its price.
            ItemStack chamberStack = stock.make(PressureLabContract.CHAMBER_ID, 1);
            PressureLabContract.assertCraftedDefinition(h, chamberStack,
                    BronzePressureMachines.BRONZE_VACUUM_CHAMBER, "bronze vacuum chamber");
            h.assertTrue(stock.count("minecraft:diamond") == 0,
                    "The real chamber craft must spend the one mined diamond, found "
                            + stock.count("minecraft:diamond"));

            ItemStack pumpStack = stock.make(PressureLabContract.PUMP_ID, 1);
            PressureLabContract.assertCraftedDefinition(h, pumpStack,
                    BronzePressureMachines.BRONZE_STEAM_EJECTOR, "bronze steam ejector");
            ItemStack pipeStack = stock.make(PressureLabContract.PIPE_ID, 1);
            PressureLabContract.assertCraftedDefinition(h, pipeStack,
                    BronzePressureMachines.BRONZE_PRESSURE_PIPE, "bronze pressure pipe");
            // The workbench pipe recipe yields two; one connects the rig, the other is real stock.
            pipeCraftExtra = stock.count(PressureLabContract.PIPE_ID);
            h.assertTrue(pipeCraftExtra == 1,
                    "The workbench pipe craft must yield one spare pipe, found " + pipeCraftExtra);

            pump = place(pumpStack, PUMP_POS, BronzeSteamEjectorMachine.class,
                    "bronze steam ejector");
            pump.setFrontFacing(Direction.WEST);
            pump.setPressureFacing(Direction.EAST);
            h.assertTrue(pump.getFrontFacing() == Direction.WEST
                            && pump.getPressureFacing() == Direction.EAST,
                    "The ejector must vent WEST and connect EAST, found "
                            + pump.getFrontFacing() + " / " + pump.getPressureFacing());

            place(pipeStack, PIPE_POS, MetaMachine.class, "bronze pressure pipe");
            chamber = place(chamberStack, CHAMBER_POS, BronzeVacuumChamberMachine.class,
                    "bronze vacuum chamber");
            chamber.setOutputFacing(Direction.SOUTH);
            chamber.setFrontFacing(Direction.NORTH);
            h.assertTrue(chamber.getFrontFacing() == Direction.NORTH
                            && chamber.getVentingDirection() == Direction.SOUTH,
                    "The chamber must face NORTH and vent SOUTH, found "
                            + chamber.getFrontFacing() + " / " + chamber.getVentingDirection());

            h.assertTrue(h.getBlockState(PIPE_POS.west()).is(
                            BronzePressureMachines.BRONZE_STEAM_EJECTOR.getBlock())
                            && h.getBlockState(PIPE_POS.east()).is(
                            BronzePressureMachines.BRONZE_VACUUM_CHAMBER.getBlock()),
                    "The crafted pipe must sit between the ejector and the chamber");
            h.assertTrue(h.getBlockState(PUMP_POS.west()).isAir(),
                    "The ejector's WEST vent must stay open, found "
                            + h.getBlockState(PUMP_POS.west()));
            h.assertTrue(h.getBlockState(CHAMBER_POS.south()).isAir(),
                    "The chamber's SOUTH vent must stay open, found "
                            + h.getBlockState(CHAMBER_POS.south()));
            h.assertTrue(chamber.steamTank.getTankCapacity(0) == PUMP_TANK
                            && pump.steamTank.getTankCapacity(0) == PUMP_TANK,
                    "Both real pressure tanks must hold " + PUMP_TANK + " mB, found "
                            + chamber.steamTank.getTankCapacity(0) + " / "
                            + pump.steamTank.getTankCapacity(0));
            assertAtmospheric("placement");
        }

        private <T extends MetaMachine> T place(ItemStack crafted, BlockPos pos, Class<T> type,
                String label) {
            h.assertTrue(crafted != null && !crafted.isEmpty() && crafted.getCount() == 1,
                    "Missing the crafted " + label + ", found " + crafted);
            h.assertTrue(crafted.getItem() instanceof BlockItem,
                    "The crafted " + label + " must be a placeable block item");
            Block block = ((BlockItem) crafted.getItem()).getBlock();
            h.setBlock(pos, block);
            crafted.shrink(1);
            h.assertTrue(crafted.isEmpty(),
                    "Placing the real " + label + " must spend the crafted item");
            MetaMachine placed = MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
            h.assertTrue(type.isInstance(placed),
                    "Expected the real " + label + " at " + pos + ", found " + placed);
            return type.cast(placed);
        }

        private void assertAtmospheric(String phase) {
            h.assertTrue(Math.abs(chamber.getPressurePa()
                            - BronzePressureMachines.EARTH_PRESSURE) <= 5_000.0D,
                    "The " + phase + " must be at atmospheric pressure, found "
                            + chamber.getPressurePa() + " Pa");
        }

        // -----------------------------------------------------------------------------------------
        // Real consumables: cores and steel rings from the loaded workbench
        // -----------------------------------------------------------------------------------------

        private void captureRawLedger() {
            glassBefore = stock.count(PressureLabContract.GLASS_TUBE_ID);
            tinFoilBefore = stock.count(itemId(tinFoilItem));
            leadWireBefore = stock.count(itemId(leadWireItem));
            steelRodBefore = stock.count(itemId(steelRodItem));
            fineWireBefore = stock.count(itemId(fineWireItem));
            resinBefore = stock.count(itemId(resinItem));
            waterBefore = stock.fluidCount("minecraft:water");
            steamBefore = stock.fluidCount(PressureLabContract.STEAM_ID);
            copperWireBefore = stock.count(itemId(copperWireItem));
            copperIngotBefore = stock.count(itemId(copperIngotItem));

            // Pressure alone uses the stock's 64,000 mB water and 256 fine copper wires; the
            // wiremill bridge below returns 112 fine wires from 28 copper single wires (four fine
            // wires per native wiremill batch) for the later 96 resistor and 8 diode fine wires.
            int waterNeeded = TUBE_BATCHES * GLUE_WATER_MB;
            int wiresNeeded = TUBE_BATCHES * FINE_WIRES_PER_TUBE_BATCH;
            h.assertTrue(waterBefore >= waterNeeded,
                    "The " + TUBE_TARGET + "-tube pressure run needs " + waterNeeded
                            + " mB of banked water, found " + waterBefore);
            h.assertTrue(fineWireBefore >= wiresNeeded,
                    "The " + TUBE_TARGET + "-tube pressure run needs " + wiresNeeded
                            + " fine copper wires, found " + fineWireBefore);
            h.assertTrue(copperWireBefore >= FINE_WIRE_BATCHES,
                    "The wiremill bridge needs " + FINE_WIRE_BATCHES
                            + " copper single wires, found " + copperWireBefore);
        }

        private void craftConsumables() {
            h.assertTrue(stock.count(PressureLabContract.CORE_ID) == 0
                            && stock.count(itemId(ringItem)) == 0,
                    "The core and ring batches must start empty");

            craftInStackChunks(PressureLabContract.CORE_ID, coreItem, CORE_COUNT, "vacuum-tube cores");
            h.assertTrue(stock.count(PressureLabContract.GLASS_TUBE_ID)
                            == glassBefore - GLASS_TUBES_USED,
                    "The core craft must spend exactly " + GLASS_TUBES_USED
                            + " smelted glass tubes, " + glassBefore + " -> "
                            + stock.count(PressureLabContract.GLASS_TUBE_ID));
            h.assertTrue(stock.count(itemId(tinFoilItem)) == tinFoilBefore - TIN_FOIL_USED,
                    "The " + CORE_CRAFTS + " core crafts must spend exactly " + TIN_FOIL_USED
                            + " tin foil, " + tinFoilBefore + " -> "
                            + stock.count(itemId(tinFoilItem)));
            h.assertTrue(stock.count(itemId(leadWireItem)) == leadWireBefore - LEAD_WIRES_USED,
                    "The " + CORE_CRAFTS + " core crafts must spend exactly " + LEAD_WIRES_USED
                            + " lead single wire, " + leadWireBefore + " -> "
                            + stock.count(itemId(leadWireItem)));

            // One shaped ring craft yields one real steel ring from one steel rod and tool wear.
            craftInStackChunks(itemId(ringItem), ringItem, RING_COUNT, "steel rings");
            h.assertTrue(stock.count(itemId(steelRodItem)) == steelRodBefore - RING_COUNT,
                    "The ring craft must spend exactly " + RING_COUNT + " steel rods, "
                            + steelRodBefore + " -> " + stock.count(itemId(steelRodItem)));
        }

        /**
         * CampaignStock.make caps at one stack, so a larger order is crafted in stack chunks. It
         * also starts by withdrawing existing stock of the requested item, so every chunk is held
         * locally and banked only after the last craft: banking a chunk between crafts would let
         * the next make withdraw that chunk instead of crafting it, under-spending the inputs.
         */
        private void craftInStackChunks(String id, Item item, int count, String label) {
            List<ItemStack> craftedChunks = new ArrayList<>();
            for (int made = 0; made < count; ) {
                int chunk = Math.min(count - made, item.getMaxStackSize());
                ItemStack crafted = stock.make(id, chunk);
                h.assertTrue(crafted.getCount() == chunk && crafted.is(item),
                        "CampaignStock.make must craft " + chunk + " real " + label + ", found "
                                + crafted);
                craftedChunks.add(crafted);
                made += chunk;
            }
            for (ItemStack crafted : craftedChunks) stock.put(crafted);
            h.assertTrue(stock.count(id) == count,
                    "The bank must hold " + count + " crafted " + label + ", found "
                            + stock.count(id));
        }

        // -----------------------------------------------------------------------------------------
        // Glue batch: 4 resin + rod catalyst + 1000 mB water -> 200 mB real glue
        // -----------------------------------------------------------------------------------------

        private void loadGlueBatch() {
            // A new physical glue batch invalidates the previous working snapshot; waitGlueBatch
            // captures the exact recipe again while it is genuinely running.
            glueActive = null;
            h.assertTrue(glueBatches < TUBE_BATCHES,
                    "The pressure stage cannot run more than " + TUBE_BATCHES + " glue batches");
            assertChamberEmpty("glue batch " + (glueBatches + 1));
            h.assertTrue(fluidAmount(chamber.exportFluids, glueFluid) == 0,
                    "The chamber must have exported every previous glue batch, found "
                            + fluidAmount(chamber.exportFluids, glueFluid) + " mB");
            h.assertTrue(steamAmount(chamber.steamTank) == 0,
                    "The chamber steam tank must be empty before a metered batch, found "
                            + steamAmount(chamber.steamTank) + " mB");

            chargeChamberSteam(GLUE_STEAM);
            insert(chamber.importItems, 0, stock.take(itemId(resinItem), GLUE_RESIN));
            if (itemCount(chamber.importItems, rodItem) == 0) {
                insert(chamber.importItems, 1, stock.take(itemId(rodItem), 1));
            }
            h.assertTrue(itemCount(chamber.importItems, rodItem) == 1,
                    "The long iron catalyst rod must be present exactly once");
            fillChamberFluid("minecraft:water", GLUE_WATER_MB, "glue water");
            gluePhaseDeadline = h.getTick() + GLUE_DEADLINE_TICKS;
        }

        private void waitGlueBatch() {
            if (timedOut("glue batch " + (glueBatches + 1), gluePhaseDeadline)) return;
            RecipeLogic logic = chamber.getRecipeLogic();
            // The chamber is an already placed single block, so while its real recipe is working
            // there is no asynchronous multiblock formation to starve: this GameTestServer tick may
            // skip the test-only wall pause. The clock keeps the ordinary profile at production 20
            // TPS and only the isolated lab launches take the request.
            if (logic.isWorking()) {
                GameTestServerClock.allowFastCurrentTick(h.getLevel().getServer());
                // Capture the exact recipe while it is genuinely running, before waiting for the
                // exported glue. The idle recipe logic resets its last recipe, so the finish audit
                // reads this snapshot instead of re-reading getLastRecipe() at idle.
                GTRecipe active = logic.getLastRecipe();
                if (active != null) glueActive = active;
            }
            int glue = fluidAmount(chamber.exportFluids, glueFluid);
            h.assertTrue(glue == GLUE_MB, "Waiting for the " + PressureLabContract.GLUE_RECIPE
                            + " batch (" + glue + " / " + GLUE_MB + " mB); " + diagnose());
            h.assertTrue(glueActive != null
                            && PressureLabContract.GLUE_RECIPE.equals(glueActive.getId().getPath())
                            && glueActive.duration == PressureLabContract.GLUE_WORK_TICKS,
                    "The chamber must run the real " + PressureLabContract.GLUE_RECIPE + " for "
                            + PressureLabContract.GLUE_WORK_TICKS + " actual working ticks, captured "
                            + describe(glueActive));
            h.assertTrue(itemCount(chamber.importItems, resinItem) == 0
                            && itemCount(chamber.importItems, rodItem) == 1
                            && fluidAmount(chamber.importFluids,
                            GTMaterials.Water.getFluid(1).getFluid()) == 0,
                    "The glue batch must consume four resin and all water while keeping the rod; "
                            + diagnose());
            h.assertTrue(steamAmount(chamber.steamTank) == 0,
                    "The " + GLUE_STEAM + " mB glue charge must be spent exactly, found "
                            + steamAmount(chamber.steamTank) + " mB left; " + diagnose());
        }

        private void finishGlueBatch() {
            // Audit the snapshot captured while the batch was working. Re-reading the idle last
            // recipe here would throw before the real 200 mB glue and the reusable rod were
            // withdrawn, leaving them stranded in the chamber and input slot.
            h.assertTrue(glueActive != null
                            && PressureLabContract.GLUE_RECIPE.equals(glueActive.getId().getPath())
                            && glueActive.duration == PressureLabContract.GLUE_WORK_TICKS,
                    "The glue batch must have run " + PressureLabContract.GLUE_RECIPE + " for "
                            + PressureLabContract.GLUE_WORK_TICKS + " actual working ticks, captured "
                            + describe(glueActive));
            FluidStack glue = chamber.exportFluids.drainInternal(GLUE_MB, FluidAction.EXECUTE);
            h.assertTrue(glue.getAmount() == GLUE_MB && glue.isFluidEqual(
                            GTMaterials.Glue.getFluid(1)),
                    "The chamber must release exactly " + GLUE_MB + " mB of real glue, found "
                            + glue);
            stock.putFluid(glue);
            glueProduced += glue.getAmount();

            ItemStack rod = chamber.importItems.extractItemInternal(1, 1, false);
            h.assertTrue(rod.getCount() == 1 && rod.is(rodItem),
                    "The reusable long iron rod must survive the glue batch, found " + rod);
            stock.put(rod);
            assertChamberEmpty("finished glue batch " + (glueBatches + 1));
            h.assertTrue(stock.fluidCount(PressureLabContract.GLUE_ID) == GLUE_MB,
                    "The bank must hold the freshly produced " + GLUE_MB + " mB of glue, found "
                            + stock.fluidCount(PressureLabContract.GLUE_ID));
            glueBatches++;
        }

        // -----------------------------------------------------------------------------------------
        // Tube batch: one core + two rings + four fine wires + 200 mB glue under 20 kPa
        // -----------------------------------------------------------------------------------------

        private void loadTubeBatch() {
            // A new physical tube batch invalidates the previous working snapshot.
            tubeActive = null;
            h.assertTrue(tubeBatches < TUBE_BATCHES,
                    "The pressure stage cannot run more than " + TUBE_BATCHES + " tube batches");
            assertChamberEmpty("tube batch " + (tubeBatches + 1));
            h.assertTrue(steamAmount(chamber.steamTank) == 0,
                    "The chamber steam tank must be empty before the tube charge, found "
                            + steamAmount(chamber.steamTank) + " mB");
            h.assertTrue(stock.fluidCount(PressureLabContract.GLUE_ID) == GLUE_MB,
                    "Each tube batch must be paid by one fresh 200 mB glue batch, found "
                            + stock.fluidCount(PressureLabContract.GLUE_ID) + " mB");

            chargeChamberSteam(TUBE_STEAM);
            insert(chamber.importItems, 0, stock.take(PressureLabContract.CORE_ID,
                    CORES_PER_TUBE_BATCH));
            insert(chamber.importItems, 1, stock.take(itemId(ringItem), RINGS_PER_TUBE_BATCH));
            insert(chamber.importItems, 2, stock.take(itemId(fineWireItem),
                    FINE_WIRES_PER_TUBE_BATCH));
            fillChamberFluid(PressureLabContract.GLUE_ID, GLUE_MB, "tube glue");

            h.assertTrue(itemCount(chamber.importItems, coreItem) == CORES_PER_TUBE_BATCH
                            && itemCount(chamber.importItems, ringItem) == RINGS_PER_TUBE_BATCH
                            && itemCount(chamber.importItems, fineWireItem)
                            == FINE_WIRES_PER_TUBE_BATCH
                            && fluidAmount(chamber.importFluids, glueFluid) == GLUE_MB,
                    "The vacuum batch must hold one core, two rings, four wires and 200 mB glue; "
                            + diagnose());
            tubeStartCaptured = false;
            tubeStartPressure = 0.0D;
        }

        private void assertAtmosphericInert() {
            RecipeLogic logic = chamber.getRecipeLogic();
            assertAtmospheric("atmospheric tube load");
            h.assertFalse(logic.isWorking(),
                    "The 20 kPa batch must not work at " + chamber.getPressurePa() + " Pa");
            h.assertTrue(logic.getProgress() == 0
                            && itemCount(chamber.exportItems, tubeItem) == 0
                            && itemCount(chamber.importItems, coreItem) == CORES_PER_TUBE_BATCH
                            && itemCount(chamber.importItems, ringItem) == RINGS_PER_TUBE_BATCH
                            && itemCount(chamber.importItems, fineWireItem)
                            == FINE_WIRES_PER_TUBE_BATCH
                            && fluidAmount(chamber.importFluids, glueFluid) == GLUE_MB,
                    "Atmospheric pressure must not consume inputs, glue or produce a tube; "
                            + diagnose());
        }

        private void beginPumpDown() {
            pumpNeeded = chamber.getPressurePa() >= PUMP_TARGET_PA;
            if (!pumpNeeded) {
                h.assertTrue(chamber.getPressurePa() < PUMP_TARGET_PA,
                        "The sealed chamber is already below the pump target");
                return;
            }
            h.assertTrue(pump.steamTank.getFluidInTank(0).isEmpty(),
                    "The ejector tank must be empty before a metered pump run, found "
                            + steamAmount(pump.steamTank) + " mB");
            refillPump();
            pumpPhaseDeadline = h.getTick() + PUMP_DEADLINE_TICKS;
        }

        private void waitPumpDown() {
            if (!pumpNeeded) return;
            if (timedOut("pump-down for tube batch " + (tubeBatches + 1), pumpPhaseDeadline)) {
                return;
            }
            h.assertTrue(h.getBlockState(PIPE_POS).is(
                            BronzePressureMachines.BRONZE_PRESSURE_PIPE.getBlock()),
                    "Pumping must use the real crafted pressure pipe at " + PIPE_POS);
            // The ejector and chamber are already placed single blocks with no asynchronous
            // formation in flight, so every real pumping tick may skip the test-only pacing.
            GameTestServerClock.allowFastCurrentTick(h.getLevel().getServer());
            if (steamAmount(pump.steamTank) < PUMP_STROKE) refillPump();
            h.assertTrue(chamber.getPressurePa() < PUMP_TARGET_PA,
                    "Waiting for the sealed chamber below " + PUMP_TARGET_PA + " Pa, found "
                            + chamber.getPressurePa() + " Pa; " + diagnose());
        }

        private void finishPumpDown() {
            tubePhaseDeadline = h.getTick() + TUBE_DEADLINE_TICKS;
            if (!pumpNeeded) return;
            FluidStack leftover = pump.steamTank.drainInternal(Integer.MAX_VALUE,
                    FluidAction.EXECUTE);
            if (!leftover.isEmpty()) {
                pumpReturned += leftover.getAmount();
                stock.putFluid(leftover);
            }
            h.assertTrue(pump.steamTank.getFluidInTank(0).isEmpty(),
                    "The ejector tank must be drained after pumping, found "
                            + steamAmount(pump.steamTank) + " mB");
            h.assertTrue(chamber.getPressurePa() < PUMP_TARGET_PA,
                    "The chamber must be below " + PUMP_TARGET_PA + " Pa before the vacuum batch, "
                            + "found " + chamber.getPressurePa() + " Pa");
            pumpNeeded = false;
        }

        private void waitTubeBatch() {
            if (timedOut("vacuum tube batch " + (tubeBatches + 1), tubePhaseDeadline)) return;
            RecipeLogic logic = chamber.getRecipeLogic();
            int progress = logic.getProgress();
            if (logic.isWorking()) {
                GameTestServerClock.allowFastCurrentTick(h.getLevel().getServer());
                // Capture the exact recipe while it is genuinely running, before waiting for the
                // exported tubes. The finish audit reads this snapshot, never the idle last recipe.
                GTRecipe active = logic.getLastRecipe();
                if (active != null) tubeActive = active;
                if (progress > 0 && !tubeStartCaptured) {
                    h.assertTrue(tubeActive != null
                                    && PressureLabContract.TUBE_RECIPE.equals(
                                    tubeActive.getId().getPath())
                                    && tubeActive.duration
                                    == PressureLabContract.TUBE_WORK_TICKS,
                            "The chamber must run the real " + PressureLabContract.TUBE_RECIPE
                                    + " for " + PressureLabContract.TUBE_WORK_TICKS
                                    + " actual working ticks, captured " + describe(tubeActive));
                    h.assertTrue(chamber.getPressurePa() <= VACUUM_START_LIMIT,
                            "The 20 kPa recipe must start at or below " + VACUUM_START_LIMIT
                                    + " Pa, found " + chamber.getPressurePa() + " Pa");
                    h.assertTrue(itemCount(chamber.importItems, coreItem) == 0
                                    && itemCount(chamber.importItems, ringItem) == 0
                                    && itemCount(chamber.importItems, fineWireItem) == 0
                                    && fluidAmount(chamber.importFluids, glueFluid) == 0,
                            "The vacuum batch must consume one core, two rings, four wires and 200 mB "
                                    + "glue at start; " + diagnose());
                    tubeStartPressure = chamber.getPressurePa();
                    tubeStartCaptured = true;
                }
            }
            int tubes = itemCount(chamber.exportItems, tubeItem);
            h.assertTrue(tubes <= TUBES_PER_BATCH,
                    "The vacuum batch must never produce more than " + TUBES_PER_BATCH
                            + " tubes, found " + tubes);
            h.assertTrue(tubes == TUBES_PER_BATCH,
                    "Waiting for the " + PressureLabContract.TUBE_WORK_TICKS
                            + "-tick vacuum batch: progress=" + progress
                            + " tubes=" + tubes + "; " + diagnose());
            h.assertTrue(tubeStartCaptured,
                    "The batch must have been observed while its recipe was running");
            h.assertTrue(steamAmount(chamber.steamTank) == 0,
                    "The " + TUBE_STEAM + " mB tube charge must be spent exactly, found "
                            + steamAmount(chamber.steamTank) + " mB left; " + diagnose());
            // The output is present and the inputs/steam are paid: audit the snapshot taken while
            // the recipe was working, never the idle last-recipe value.
            h.assertTrue(tubeActive != null
                            && PressureLabContract.TUBE_RECIPE.equals(tubeActive.getId().getPath())
                            && tubeActive.duration == PressureLabContract.TUBE_WORK_TICKS,
                    "The chamber must have run the real " + PressureLabContract.TUBE_RECIPE
                            + " for " + PressureLabContract.TUBE_WORK_TICKS
                            + " actual working ticks, captured " + describe(tubeActive));
            double completed = chamber.getPressurePa();
            h.assertTrue(completed >= tubeStartPressure * 1.05D
                            && completed <= tubeStartPressure * 1.30D,
                    "A completed vacuum batch must raise the sealed pressure by about 20%, "
                            + tubeStartPressure + " Pa -> " + completed + " Pa");
        }

        private void finishTubeBatch() {
            // Audit the per-batch snapshot; the idle recipe logic may already have reset its last
            // recipe, which would otherwise strand the two physically produced tubes.
            h.assertTrue(tubeActive != null
                            && PressureLabContract.TUBE_RECIPE.equals(tubeActive.getId().getPath())
                            && tubeActive.duration == PressureLabContract.TUBE_WORK_TICKS,
                    "The tube batch must have run " + PressureLabContract.TUBE_RECIPE + " for "
                            + PressureLabContract.TUBE_WORK_TICKS + " actual working ticks, captured "
                            + describe(tubeActive));
            int taken = 0;
            for (int slot = 0; slot < chamber.exportItems.getSlots()
                    && taken < TUBES_PER_BATCH; slot++) {
                ItemStack stack = chamber.exportItems.getStackInSlot(slot);
                if (stack.isEmpty() || !stack.is(tubeItem)) continue;
                int amount = Math.min(stack.getCount(), TUBES_PER_BATCH - taken);
                ItemStack extracted = chamber.exportItems.extractItem(slot, amount, false);
                taken += extracted.getCount();
                stock.put(extracted);
            }
            h.assertTrue(taken == TUBES_PER_BATCH,
                    "The chamber must release exactly " + TUBES_PER_BATCH + " real tubes, drained "
                            + taken);
            tubesMade += taken;
            tubeBatches++;
            assertChamberEmpty("finished tube batch " + tubeBatches);
            h.assertTrue(fluidAmount(chamber.exportFluids, glueFluid) == 0,
                    "The chamber may not keep export glue after the tube batch, found "
                            + fluidAmount(chamber.exportFluids, glueFluid) + " mB");
            if (tubeBatches % 16 == 0) {
                GTCEu.LOGGER.info("CampaignPressure completed {} glue and {} tube batches: {} real "
                                + "tubes made ({} banked), {} mB glue produced, {} fine-wire batches "
                                + "committed; bank holds {} cores / {} rings / {} fine wires / "
                                + "{} mB steam",
                        glueBatches, tubeBatches, tubesMade,
                        stock.count(PressureLabContract.VACUUM_TUBE_ID), glueProduced,
                        fineWireBatches, stock.count(PressureLabContract.CORE_ID),
                        stock.count(itemId(ringItem)), stock.count(itemId(fineWireItem)),
                        stock.fluidCount(PressureLabContract.STEAM_ID));
            }
        }

        // -----------------------------------------------------------------------------------------
        // Fine-wire bridge: the real steam wiremill in the shipped blueprint
        // -----------------------------------------------------------------------------------------

        /**
         * Loads the mod's shipped {@code steam_wire_mill} world structure, discards its blueprint
         * controller and pays for a really crafted controller at the same position. The shell and
         * its real steam hatch/input/output buses are the same kind of real world blueprint that
         * {@link CampaignSteam} loads for the centrifuge; no item, controller or recipe is invented.
         */
        private void buildWireMill() {
            h.assertTrue(!millBuilt, "The steam wiremill must be built exactly once");
            for (int x = 0; x < 8; x++) {
                for (int y = 0; y < 3; y++) {
                    for (int z = 0; z < 3; z++) {
                        BlockPos pos = MILL_ORIGIN.offset(x, y, z);
                        h.assertTrue(h.getBlockState(pos).isAir(),
                                "The steam wiremill blueprint needs empty space at " + pos
                                        + ", found " + h.getBlockState(pos));
                    }
                }
            }

            var template = h.getLevel().getServer().getStructureManager().getOrCreate(
                    ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "steam_wire_mill"));
            var size = template.getSize();
            h.assertTrue(size.getX() == 8 && size.getY() == 3 && size.getZ() == 3,
                    "The shipped steam_wire_mill blueprint must be 8x3x3, found " + size);
            BlockPos absolute = h.absolutePos(MILL_ORIGIN);
            h.assertTrue(template.placeInWorld(h.getLevel(), absolute, absolute,
                            new StructurePlaceSettings(), h.getLevel().random, 3),
                    "Could not load the shipped steam_wire_mill blueprint at " + MILL_ORIGIN);

            h.assertTrue(h.getBlockState(MILL_CONTROLLER).is(
                            SteamMachines.STEAM_WIRE_MILL.getBlock()),
                    "The blueprint must contain its real steam wiremill controller at "
                            + MILL_CONTROLLER);
            BlockState blueprintController = h.getBlockState(MILL_CONTROLLER);
            // The blueprint controller is deliberately not banked: the world controller must be paid.
            h.setBlock(MILL_CONTROLLER, Blocks.AIR);

            int tubesBefore = stock.count(PressureLabContract.VACUUM_TUBE_ID);
            int leadBefore = stock.count(itemId(leadWireItem));
            int rodsBefore = stock.count(itemId(steelRodItem));
            ItemStack crafted = stock.make(WIRE_MILL_ID, 1);
            PressureLabContract.assertCraftedDefinition(h, crafted,
                    SteamMachines.STEAM_WIRE_MILL, "steam wire mill");
            crafted.shrink(1);
            h.assertTrue(crafted.isEmpty(),
                    "Placing the paid steam wiremill controller must spend its crafted item");
            millControllerTubesUsed = tubesBefore
                    - stock.count(PressureLabContract.VACUUM_TUBE_ID);
            millControllerLeadUsed = leadBefore - stock.count(itemId(leadWireItem));
            millControllerSteelRodUsed = rodsBefore - stock.count(itemId(steelRodItem));
            h.assertTrue(millControllerTubesUsed == 2,
                    "The real wiremill controller craft must consume two earned vacuum tubes as "
                            + "its ULV circuit tag, consumed " + millControllerTubesUsed);
            h.setBlock(MILL_CONTROLLER, blueprintController);

            mill = CoalTestRig.machine(h, MILL_CONTROLLER, SteamBatchMultiblockMachine.class,
                    "steam wire mill");
            millInput = CoalTestRig.itemBus(h, MILL_INPUT_BUS);
            millOutput = CoalTestRig.itemBus(h, MILL_OUTPUT_BUS);
            millSteam = CoalTestRig.fluidHatch(h, MILL_STEAM_HATCH);
            h.assertTrue(millInput.getInventory().getSlots() > MILL_CIRCUIT_SLOT,
                    "The real steam input bus must expose a physical circuit slot");
            h.assertTrue(inventoryEmpty(millInput.getInventory())
                            && inventoryEmpty(millOutput.getInventory()),
                    "The shipped wiremill buses must start empty");
            h.assertTrue(millSteam.tank.getTankCapacity(0) > 0,
                    "The shipped wiremill steam hatch must expose a positive tank");
            millBuilt = true;
            millDeadline = h.getTick() + MILL_DEADLINE_TICKS;
        }

        private void waitWireMillFormed() {
            if (timedOut("steam wiremill formation", millDeadline)) return;
            h.assertTrue(mill.isFormed(),
                    "Waiting for the shipped steam wiremill to form at " + MILL_ORIGIN + "; "
                            + millDiag());
        }

        /**
         * Installs the retained program-3 circuit only after the paid controller has formed.
         * <p>
         * Program 3 is a harmless fixture kept in its slot for this urgent patch: the exact native
         * recipe {@code gtceu:wiremill/mill_copper_wire_to_fine_wire} declares no selector, so this
         * circuit is NOT a recipe requirement.
         */
        private void programWireMill() {
            h.assertTrue(mill.isFormed(),
                    "The steam wiremill must be formed before programming; " + millDiag());
            h.assertTrue(millInput.getInventory().insertItem(MILL_CIRCUIT_SLOT,
                            IntCircuitBehaviour.stack(MILL_PROGRAMMED_CIRCUIT), false).isEmpty(),
                    "The real steam input bus rejected programmed circuit 3");
            h.assertTrue(millInputReady(),
                    "The wiremill input bus must hold programmed circuit 3 in slot "
                            + MILL_CIRCUIT_SLOT + "; " + millDiag());
        }

        private void loadMillBatch() {
            // Reset the per-batch recipe id here so no stale snapshot can leak across batches; the
            // remaining batch-count check stays unchanged.
            millRecipeId = null;
            h.assertTrue(fineWireBatches < FINE_WIRE_BATCHES,
                    "The wiremill bridge cannot run more than " + FINE_WIRE_BATCHES + " batches");
            h.assertTrue(mill.isFormed(), "The steam wiremill must be formed; " + millDiag());
            h.assertTrue(!mill.getRecipeLogic().isWorking() && !mill.hasPendingOutput(),
                    "The steam wiremill must be idle before a batch; " + millDiag());
            h.assertTrue(millInputReady() && inventoryEmpty(millOutput.getInventory()),
                    "The wiremill must keep its programmed circuit 3 and an empty output bus; "
                            + millDiag());
            chargeMillSteam();
            ItemStack copper = stock.take(itemId(copperWireItem), 1);
            h.assertTrue(copper.getCount() == 1 && copper.is(copperWireItem),
                    "The native wiremill route must be paid by one copper single wire, found "
                            + copper);
            h.assertTrue(millInput.getInventory().insertItem(MILL_WIRE_SLOT, copper, false).isEmpty(),
                    "The real steam input bus rejected one copper single wire");
            ItemStack loaded = millInput.getInventory().getStackInSlot(MILL_WIRE_SLOT);
            h.assertTrue(loaded.getCount() == 1 && loaded.is(copperWireItem),
                    "The wiremill input must hold exactly one copper single wire, never an ingot, "
                            + "found " + loaded + "; " + millDiag());
            h.assertTrue(inventoryCount(millInput.getInventory(), copperIngotItem) == 0,
                    "The wiremill input must never hold a copper ingot; " + millDiag());
            millDeadline = h.getTick() + MILL_DEADLINE_TICKS;
        }

        private void waitMillBatch() {
            if (timedOut("steam wiremill fine-wire batch " + (fineWireBatches + 1), millDeadline)) {
                return;
            }
            // Formation is the asynchronous step, so only an already formed and working multiblock
            // may skip the test-only pacing.
            if (mill.isFormed() && mill.getRecipeLogic().isWorking()) {
                GameTestServerClock.allowFastCurrentTick(h.getLevel().getServer());
            }
            // While the logic is actually working, capture the exact recipe it started. This is the
            // only snapshot used for the batch assertion; the idle lastRecipe is never inspected.
            if (mill.getRecipeLogic().isWorking()) {
                GTRecipe actual = mill.getRecipeLogic().getLastRecipe();
                if (actual != null) millRecipeId = actual.getId();
            }
            if (steamAmount(millSteam.tank) < 1_000) chargeMillSteam();
            int wires = inventoryCount(millOutput.getInventory(), fineWireItem);
            h.assertTrue(!mill.getRecipeLogic().isWorking() && !mill.hasPendingOutput(),
                    "Waiting for the steam wiremill batch; " + millDiag());
            h.assertTrue(wires == FINE_WIRES_PER_BATCH,
                    "Waiting for the complete " + FINE_WIRES_PER_BATCH + " fine copper wires from "
                            + "one copper single wire, found " + wires + "; " + millDiag());
            // The four outputs are present and the logic is idle: the captured per-batch id must be
            // the exact known GTCEu 7.5.3 recipe, with no generic path matching.
            ResourceLocation expectedMillRecipe =
                    new ResourceLocation("gtceu", "wiremill/mill_copper_wire_to_fine_wire");
            h.assertTrue(millRecipeId != null && expectedMillRecipe.equals(millRecipeId),
                    "The steam wiremill must run GTCEu's native single-wire to fine-wire recipe "
                            + "gtceu:wiremill/mill_copper_wire_to_fine_wire (one copper wire, four "
                            + "fine wires), captured " + millRecipeId + "; " + millDiag());
            h.assertTrue(millWireSlotEmpty()
                            && inventoryCount(millInput.getInventory(), copperIngotItem) == 0
                            && millInputReady(),
                    "The wiremill must consume the copper single wire, never an ingot, and keep "
                            + "circuit 3; " + millDiag());
        }

        private void finishMillBatch() {
            int taken = 0;
            for (int slot = 0; slot < millOutput.getInventory().getSlots()
                    && taken < FINE_WIRES_PER_BATCH; slot++) {
                ItemStack stack = millOutput.getInventory().getStackInSlot(slot);
                if (stack.isEmpty() || !stack.is(fineWireItem)) continue;
                int amount = Math.min(stack.getCount(), FINE_WIRES_PER_BATCH - taken);
                ItemStack extracted = millOutput.getInventory().extractItem(slot, amount, false);
                taken += extracted.getCount();
                stock.put(extracted);
            }
            h.assertTrue(taken == FINE_WIRES_PER_BATCH,
                    "The wiremill output bus must release exactly " + FINE_WIRES_PER_BATCH
                            + " fine copper wires, drained " + taken);
            millFineWires += taken;
            fineWireBatches++;
            h.assertTrue(millWireSlotEmpty() && millInputReady()
                            && inventoryEmpty(millOutput.getInventory()),
                    "The wiremill wires must be consumed and its buses clean after the batch; "
                            + millDiag());
        }

        private void finishWireMill() {
            FluidStack leftover = millSteam.tank.drainInternal(Integer.MAX_VALUE,
                    FluidAction.EXECUTE);
            if (!leftover.isEmpty()) {
                millSteamReturned += leftover.getAmount();
                stock.putFluid(leftover);
            }
            h.assertTrue(millSteam.tank.getFluidInTank(0).isEmpty(),
                    "The wiremill steam hatch must be drained exactly, found "
                            + steamAmount(millSteam.tank) + " mB");
            h.assertTrue(millFineWires == FINE_WIRES_PRODUCED,
                    "Expected " + FINE_WIRES_PRODUCED + " fine wires from the wiremill, made "
                            + millFineWires);
            h.assertTrue(mill.isFormed(), "The paid steam wiremill must remain formed; " + millDiag());
            h.assertTrue(stock.count(itemId(fineWireItem))
                            == fineWireBefore - TUBE_BATCHES * FINE_WIRES_PER_TUBE_BATCH
                            + FINE_WIRES_PRODUCED,
                    "The fine-wire bridge must restore the later-stage fine-wire budget");
            GTCEu.LOGGER.info("CampaignPressure completed the wiremill bridge: {} fine copper wires "
                            + "from {} native one-wire batches ({} copper single wires paid), net "
                            + "{} mB wiremill steam; the bank now holds {} fine wires",
                    millFineWires, fineWireBatches, FINE_WIRE_BATCHES,
                    millSteamWithdrawn - millSteamReturned, stock.count(itemId(fineWireItem)));
        }

        private void chargeMillSteam() {
            int capacity = millSteam.tank.getTankCapacity(0);
            int space = capacity - millSteam.tank.getFluidInTank(0).getAmount();
            if (space <= 0) return;
            int accepted = millSteam.tank.fill(GTMaterials.Steam.getFluid(space),
                    FluidAction.SIMULATE);
            h.assertTrue(accepted > 0, "The real wiremill steam hatch accepted no simulated steam");
            FluidStack steam = stock.takeFluid(PressureLabContract.STEAM_ID, accepted);
            h.assertTrue(steam.getAmount() == accepted && steam.isFluidEqual(
                            GTMaterials.Steam.getFluid(1)),
                    "The bank returned " + steam + " for " + accepted + " mB of steam");
            h.assertTrue(millSteam.tank.fill(steam, FluidAction.EXECUTE) == accepted,
                    "The real wiremill steam hatch rejected " + accepted + " mB, found "
                            + steamAmount(millSteam.tank));
            millSteamWithdrawn += accepted;
        }

        private boolean millInputReady() {
            IItemHandler input = millInput.getInventory();
            if (input.getSlots() <= MILL_CIRCUIT_SLOT) return false;
            if (!input.getStackInSlot(MILL_CIRCUIT_SLOT).is(GTItems.PROGRAMMED_CIRCUIT.get())) {
                return false;
            }
            for (int slot = 0; slot < input.getSlots(); slot++) {
                if (slot != MILL_CIRCUIT_SLOT && !input.getStackInSlot(slot).isEmpty()) return false;
            }
            return true;
        }

        private boolean millWireSlotEmpty() {
            return millInput.getInventory().getStackInSlot(MILL_WIRE_SLOT).isEmpty();
        }

        private static boolean inventoryEmpty(IItemHandler handler) {
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (!handler.getStackInSlot(slot).isEmpty()) return false;
            }
            return true;
        }

        private static int inventoryCount(IItemHandler handler, Item item) {
            int total = 0;
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (stack.is(item)) total += stack.getCount();
            }
            return total;
        }

        private String millDiag() {
            RecipeLogic logic = mill.getRecipeLogic();
            return "formed=" + mill.isFormed() + ", progress=" + logic.getProgress() + "/"
                    + logic.getMaxProgress() + ", status=" + logic.getStatus() + ", recipe="
                    + describe(logic.getLastRecipe()) + ", steam="
                    + steamAmount(millSteam.tank) + " mB, input="
                    + inventoryCount(millInput.getInventory(), copperWireItem)
                    + " copper wire, output=" + inventoryCount(millOutput.getInventory(),
                    fineWireItem) + " fine wire, pending=" + mill.hasPendingOutput();
        }

        // -----------------------------------------------------------------------------------------
        // Real steam and fluid metering
        // -----------------------------------------------------------------------------------------

        private void chargeChamberSteam(int amount) {
            h.assertTrue(amount > 0 && amount <= chamber.steamTank.getTankCapacity(0),
                    "Refusing an impossible " + amount + " mB chamber charge");
            FluidStack steam = stock.takeFluid(PressureLabContract.STEAM_ID, amount);
            h.assertTrue(steam.getAmount() == amount && steam.isFluidEqual(
                            GTMaterials.Steam.getFluid(1)),
                    "The bank returned " + steam + " for " + amount + " mB of steam");
            h.assertTrue(chamber.steamTank.fill(steam, FluidAction.EXECUTE) == amount,
                    "The real chamber tank rejected " + amount + " mB, found "
                            + steamAmount(chamber.steamTank));
            chamberSteamWithdrawn += amount;
        }

        /** Tops the real ejector tank up to its full capacity from the finite steam bank. */
        private void refillPump() {
            int capacity = pump.steamTank.getTankCapacity(0);
            int space = capacity - pump.steamTank.getFluidInTank(0).getAmount();
            h.assertTrue(space > 0,
                    "The ejector tank is already full, found " + capacity + " mB");
            int accepted = pump.steamTank.fill(GTMaterials.Steam.getFluid(space),
                    FluidAction.SIMULATE);
            h.assertTrue(accepted > 0, "The real ejector tank accepted no simulated steam");
            FluidStack steam = stock.takeFluid(PressureLabContract.STEAM_ID, accepted);
            h.assertTrue(steam.getAmount() == accepted && steam.isFluidEqual(
                            GTMaterials.Steam.getFluid(1)),
                    "The bank returned " + steam + " for " + accepted + " mB of steam");
            h.assertTrue(pump.steamTank.fill(steam, FluidAction.EXECUTE) == accepted,
                    "The real ejector tank rejected " + accepted + " mB, found "
                            + steamAmount(pump.steamTank));
            pumpWithdrawn += accepted;
        }

        private void fillChamberFluid(String fluidId, int amount, String label) {
            FluidStack wanted = stock.takeFluid(fluidId, amount);
            h.assertTrue(wanted.getAmount() == amount,
                    "The bank returned " + wanted + " for " + amount + " mB of " + label);
            h.assertTrue(chamber.importFluids.fill(wanted, FluidAction.EXECUTE) == amount,
                    "The real chamber fluid input rejected " + amount + " mB of " + label);
        }

        // -----------------------------------------------------------------------------------------
        // Final ledger
        // -----------------------------------------------------------------------------------------

        private void verifyFinal() {
            h.assertTrue(h.getBlockState(PUMP_POS).is(
                            BronzePressureMachines.BRONZE_STEAM_EJECTOR.getBlock()),
                    "The real bronze steam ejector must remain at " + PUMP_POS);
            h.assertTrue(h.getBlockState(PIPE_POS).is(
                            BronzePressureMachines.BRONZE_PRESSURE_PIPE.getBlock()),
                    "The real bronze pressure pipe must remain at " + PIPE_POS);
            h.assertTrue(h.getBlockState(CHAMBER_POS).is(
                            BronzePressureMachines.BRONZE_VACUUM_CHAMBER.getBlock()),
                    "The real bronze vacuum chamber must remain at " + CHAMBER_POS);
            h.assertTrue(chamber.steamTank.getFluidInTank(0).isEmpty()
                            && pump.steamTank.getFluidInTank(0).isEmpty(),
                    "Both real pressure tanks must end empty");

            h.assertTrue(tubesMade == TUBE_TARGET,
                    "The pressure run must have made " + TUBE_TARGET + " tubes, made " + tubesMade);
            h.assertTrue(tubeBatches == TUBE_BATCHES && glueBatches == TUBE_BATCHES,
                    "Expected " + TUBE_BATCHES + " glue and tube batches, got " + glueBatches
                            + " / " + tubeBatches);
            h.assertTrue(glueProduced == TUBE_BATCHES * GLUE_MB,
                    "Expected " + (TUBE_BATCHES * GLUE_MB) + " mB of real glue, made "
                            + glueProduced);
            h.assertTrue(millControllerTubesUsed == 2 && millFineWires == FINE_WIRES_PRODUCED,
                    "The wiremill bridge must cost two earned tubes and make "
                            + FINE_WIRES_PRODUCED + " fine wires, found "
                            + millControllerTubesUsed + " tubes / " + millFineWires + " wires");
            long bankedTubes = TUBE_TARGET - millControllerTubesUsed;
            h.assertTrue(stock.count(PressureLabContract.VACUUM_TUBE_ID) == bankedTubes,
                    "The shared bank must hold exactly " + bankedTubes + " physically produced "
                            + "vacuum tubes after the paid wiremill controller, found "
                            + stock.count(PressureLabContract.VACUUM_TUBE_ID));
            h.assertTrue(stock.count(PressureLabContract.CORE_ID)
                            == CORE_COUNT - TUBE_BATCHES * CORES_PER_TUBE_BATCH,
                    "The core ledger must close: " + CORE_COUNT + " made - "
                            + (TUBE_BATCHES * CORES_PER_TUBE_BATCH) + " used, found "
                            + stock.count(PressureLabContract.CORE_ID));
            h.assertTrue(stock.count(itemId(ringItem))
                            == RING_COUNT - TUBE_BATCHES * RINGS_PER_TUBE_BATCH,
                    "The ring ledger must close: " + RING_COUNT + " made - "
                            + (TUBE_BATCHES * RINGS_PER_TUBE_BATCH) + " used, found "
                            + stock.count(itemId(ringItem)));
            h.assertTrue(stock.count(PressureLabContract.GLASS_TUBE_ID)
                            == glassBefore - GLASS_TUBES_USED,
                    "The glass-tube ledger must close, " + glassBefore + " -> "
                            + stock.count(PressureLabContract.GLASS_TUBE_ID));
            h.assertTrue(stock.count(itemId(tinFoilItem)) == tinFoilBefore - TIN_FOIL_USED,
                    "The tin-foil ledger must close: " + TIN_FOIL_USED + " spent by the "
                            + CORE_CRAFTS + " core crafts, " + tinFoilBefore + " -> "
                            + stock.count(itemId(tinFoilItem)));
            h.assertTrue(stock.count(itemId(leadWireItem))
                            == leadWireBefore - LEAD_WIRES_USED - millControllerLeadUsed,
                    "The lead-wire ledger must close: " + LEAD_WIRES_USED + " spent by the "
                            + CORE_CRAFTS + " core crafts plus " + millControllerLeadUsed
                            + " by the wiremill controller, " + leadWireBefore + " -> "
                            + stock.count(itemId(leadWireItem)));
            h.assertTrue(stock.count(itemId(steelRodItem))
                            == steelRodBefore - RING_COUNT - millControllerSteelRodUsed,
                    "The steel-rod ledger must close, including the wiremill steel frames");
            h.assertTrue(stock.count(itemId(fineWireItem))
                            == fineWireBefore - TUBE_BATCHES * FINE_WIRES_PER_TUBE_BATCH
                            + FINE_WIRES_PRODUCED,
                    "The fine-copper-wire ledger must close with the wiremill bridge, "
                            + fineWireBefore + " -> " + stock.count(itemId(fineWireItem)));
            h.assertTrue(stock.count(itemId(copperWireItem))
                            == copperWireBefore - FINE_WIRE_BATCHES,
                    "The copper-single-wire ledger must close, " + copperWireBefore + " -> "
                            + stock.count(itemId(copperWireItem)));
            h.assertTrue(stock.count(itemId(copperIngotItem)) == copperIngotBefore,
                    "The wiremill bridge must consume copper single wires, never copper ingots, "
                            + copperIngotBefore + " -> " + stock.count(itemId(copperIngotItem)));
            h.assertTrue(stock.count(itemId(resinItem))
                            == resinBefore - TUBE_BATCHES * GLUE_RESIN,
                    "The sticky-resin ledger must close, " + resinBefore + " -> "
                            + stock.count(itemId(resinItem)));
            h.assertTrue(stock.fluidCount("minecraft:water")
                            == waterBefore - TUBE_BATCHES * GLUE_WATER_MB,
                    "The water ledger must close, " + waterBefore + " -> "
                            + stock.fluidCount("minecraft:water"));
            h.assertTrue(stock.fluidCount(PressureLabContract.GLUE_ID) == 0,
                    "All glue must be consumed by the tube batches, found "
                            + stock.fluidCount(PressureLabContract.GLUE_ID) + " mB");
            h.assertTrue(stock.count("minecraft:diamond") == 0,
                    "The one mined diamond must be spent by the chamber craft");

            long chamberExpected = (long) TUBE_BATCHES * (GLUE_STEAM + TUBE_STEAM);
            h.assertTrue(chamberSteamWithdrawn == chamberExpected,
                    "The chamber must withdraw exactly " + chamberExpected + " mB, found "
                            + chamberSteamWithdrawn);
            long pumpNet = pumpWithdrawn - pumpReturned;
            h.assertTrue(pumpNet > 0 && pumpNet % PUMP_STROKE == 0,
                    "Every ejector stroke must cost exactly " + PUMP_STROKE + " mB, net "
                            + pumpNet + " mB");
            long millNet = millSteamWithdrawn - millSteamReturned;
            long millSteamExpected = (long) FINE_WIRE_BATCHES * MILL_STEAM_PER_BATCH;
            h.assertTrue(millNet == millSteamExpected,
                    "The wiremill steam ledger must close: " + FINE_WIRE_BATCHES + " native batches "
                            + "x " + MILL_STEAM_PER_BATCH + " mB = " + millSteamExpected
                            + " mB, net " + millNet + " mB");
            h.assertTrue(millSteam.tank.getFluidInTank(0).isEmpty(),
                    "The wiremill steam hatch must end empty");
            long expectedSteam = chamberExpected + pumpNet + millNet;
            h.assertTrue((long) stock.fluidCount(PressureLabContract.STEAM_ID)
                            == steamBefore - expectedSteam,
                    "The steam ledger must close: " + steamBefore + " -> "
                            + stock.fluidCount(PressureLabContract.STEAM_ID) + " mB, expected net "
                            + expectedSteam + " mB (chamber " + chamberSteamWithdrawn
                            + " mB, pump " + pumpNet + " mB, wiremill " + millNet + " mB)");
            h.assertTrue(stock.count(PressureLabContract.PIPE_ID) == pipeCraftExtra,
                    "The spare workbench pressure pipe must stay banked, found "
                            + stock.count(PressureLabContract.PIPE_ID));
            h.assertTrue(h.getBlockState(MILL_CONTROLLER).is(
                            SteamMachines.STEAM_WIRE_MILL.getBlock()) && mill.isFormed(),
                    "The paid steam wiremill must remain formed at " + MILL_ORIGIN);
            for (Item circuit : taggedCircuits()) {
                // The vacuum tube is itself in the gtceu:circuits/ulv tag, so the stage
                // legitimately ends holding the earned tubes less the two spent on the paid
                // wiremill controller; every other tagged circuit must still be untouched.
                long expected = circuit == tubeItem ? bankedTubes : 0;
                h.assertTrue(stock.count(itemId(circuit)) == expected,
                        "The pressure stage must end with " + expected + " " + itemId(circuit)
                                + ", found " + stock.count(itemId(circuit)));
            }
            // The audit reads the snapshot captured while the final tube batch was working; the
            // idle recipe logic is never consulted for the last recipe.
            h.assertTrue(tubeActive != null
                            && PressureLabContract.TUBE_RECIPE.equals(tubeActive.getId().getPath())
                            && tubeActive.duration == PressureLabContract.TUBE_WORK_TICKS,
                    "The final chamber recipe must be the real vacuum-tube batch, captured "
                            + describe(tubeActive));

            GTCEu.LOGGER.info("CampaignPressure produced {} real vacuum tubes from {} chamber "
                            + "batches and {} glue batches (bank {} after the paid wiremill "
                            + "controller) using {} mB chamber, {} mB pump and {} mB wiremill steam; "
                            + "the wiremill added {} fine copper wires; {} cores and {} rings remain",
                    TUBE_TARGET, tubeBatches, glueBatches, bankedTubes, chamberSteamWithdrawn,
                    pumpNet, millNet, millFineWires, stock.count(PressureLabContract.CORE_ID),
                    stock.count(itemId(ringItem)));
        }

        // -----------------------------------------------------------------------------------------
        // Small helpers
        // -----------------------------------------------------------------------------------------

        private void assertChamberEmpty(String label) {
            h.assertTrue(chamber.importItems.getStackInSlot(0).isEmpty()
                            && chamber.importItems.getStackInSlot(1).isEmpty()
                            && chamber.importItems.getStackInSlot(2).isEmpty(),
                    "The chamber item inputs must be empty before " + label + "; " + diagnose());
            h.assertTrue(fluidAmount(chamber.importFluids,
                            GTMaterials.Glue.getFluid(1).getFluid()) == 0
                            && fluidAmount(chamber.importFluids,
                            GTMaterials.Water.getFluid(1).getFluid()) == 0,
                    "The chamber fluid inputs must be empty before " + label + "; " + diagnose());
            h.assertTrue(itemCount(chamber.exportItems, tubeItem) == 0,
                    "The chamber export must be drained before " + label + "; " + diagnose());
        }

        /**
         * Recognises a missed local deadline or the global stage budget inside a
         * {@code thenWaitUntil} predicate. The predicate must not throw there: a
         * GameTestAssertException is retried until the global 800000-tick timeout. It records the
         * terminal failure instead and returns normally, so retrying stops; the paired
         * {@link #failIfTimedOut(String)} thenExecute step fails the test outside the predicate.
         * No recipe scheduling, work or quantity is changed.
         */
        private boolean timedOut(String phase, long deadline) {
            if (timeout != null) return true;
            long now = h.getTick();
            if (now <= deadline && now - stageStart <= STAGE_DEADLINE_TICKS) return false;
            StringBuilder message = new StringBuilder("CampaignPressure timed out during ")
                    .append(phase).append(" at tick ").append(now).append(" (local deadline ")
                    .append(deadline).append(", stage ").append(now - stageStart).append(" / ")
                    .append(STAGE_DEADLINE_TICKS).append(" ticks)");
            if (millBuilt) message.append("; ").append(millDiag());
            message.append("; ").append(diagnose());
            timeout = message.toString();
            return true;
        }

        private void failIfTimedOut(String phase) {
            h.assertTrue(timeout == null,
                    "CampaignPressure missed the deadline during " + phase + ": " + timeout);
        }

        private void insert(NotifiableItemStackHandler handler, int slot, ItemStack stack) {
            h.assertTrue(stack != null && !stack.isEmpty(),
                    "Refusing to insert an empty stack into slot " + slot);
            h.assertTrue(handler.insertItem(slot, stack, false).isEmpty(),
                    "The real pressure item input slot " + slot + " rejected " + stack);
        }

        private int steamAmount(NotifiableFluidTank tank) {
            return fluidAmount(tank, GTMaterials.Steam.getFluid(1).getFluid());
        }

        private static int fluidAmount(NotifiableFluidTank tank, Fluid fluid) {
            int total = 0;
            for (int index = 0; index < tank.getTanks(); index++) {
                FluidStack stack = tank.getFluidInTank(index);
                if (!stack.isEmpty() && stack.getFluid() == fluid) total += stack.getAmount();
            }
            return total;
        }

        private static int itemCount(NotifiableItemStackHandler handler, Item item) {
            int total = 0;
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack stack = handler.getStackInSlot(slot);
                if (stack.is(item)) total += stack.getCount();
            }
            return total;
        }

        private String diagnose() {
            RecipeLogic logic = chamber.getRecipeLogic();
            GTRecipe last = logic.getLastRecipe();
            return "pressure=" + chamber.getPressurePa() + " Pa, pump=" + pump.getPressurePa()
                    + " Pa, progress=" + logic.getProgress() + "/" + logic.getMaxProgress()
                    + ", status=" + logic.getStatus() + ", recipe=" + describe(last)
                    + ", chamberSteam=" + steamAmount(chamber.steamTank) + " mB, pumpSteam="
                    + steamAmount(pump.steamTank) + " mB, exportGlue="
                    + fluidAmount(chamber.exportFluids, glueFluid) + " mB, exportTubes="
                    + itemCount(chamber.exportItems, tubeItem) + ", bank[tubes="
                    + stock.count(PressureLabContract.VACUUM_TUBE_ID) + ", cores="
                    + stock.count(PressureLabContract.CORE_ID) + ", rings="
                    + stock.count(itemId(ringItem)) + ", resin="
                    + stock.count(itemId(resinItem)) + ", steam="
                    + stock.fluidCount(PressureLabContract.STEAM_ID) + " mB]";
        }

        private static String describe(GTRecipe recipe) {
            return recipe == null ? "none" : recipe.getId() + " (" + recipe.duration + " ticks)";
        }

        private static String itemId(ItemStack stack) {
            if (stack == null || stack.isEmpty()) throw new IllegalStateException("Empty item");
            return itemId(stack.getItem());
        }

        private static String itemId(Item item) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
            if (key == null) throw new IllegalStateException("Unregistered pressure item " + item);
            return key.toString();
        }
    }
}
