package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.SteamHatchPartMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamBatchMultiblockMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

/**
 * Regression coverage for the GTSW-style native steam IO on the shipped {@code steam_mixer}.
 *
 * <p>GTSW's steam multiblocks accept ordinary GTM item buses next to the legacy steam item buses
 * (see its {@code steam_mixer} blueprint in {@code GTSWMultiMachines}). This test exercises that
 * path directly on the shipped {@code steam_mixer} NBT: the two original steam item buses are
 * replaced with genuine GTM ULV input/output buses while the required steam hatch stays in place.
 * The processing recipe is the real GTM {@code gtceu:mixer/red_alloy} (ULV, one copper dust plus
 * four redstone dust, programmed circuit 2), so the assertions cover the actual recipe, the actual
 * steam consumption and the actual output bus instead of a synthetic recipe.</p>
 *
 * <p>The circuit is selected through the same virtual storage that backs GTM's
 * {@code CircuitFancyConfigurator}/{@code GhostCircuitSlotWidget} on a normal input bus
 * ({@code ItemBusPartMachine#getCircuitInventory()}). No integrated circuit item is inserted into
 * the bus's regular slots and no GUI is opened. The output bus and the steam-only input hatch are
 * checked to remain outside that configuration path.</p>
 *
 * <p>The legacy steam buses themselves are still covered by {@link SteamMixerTest} and
 * {@link SteamProcessHatchCompatibilityTest}; this class only targets the newly shared native
 * ports, their shared per-direction item-port quota, the ghost-circuit persistence and this class's
 * own negative/positive recipe boundary.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GtswSteamBusGameTest {

    private static final ResourceLocation STEAM_MIXER_ID =
            ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "steam_mixer");
    private static final ResourceLocation RED_ALLOY_ID =
            ResourceLocation.fromNamespaceAndPath("gtceu", "mixer/red_alloy");

    private static final int STEAM_MB = 16000;
    /** The shipped steam modifier turns the 100-tick ULV recipe into 37 ticks at one parallel. */
    private static final int RED_ALLOY_TICKS = 37;
    /**
     * The real red_alloy batch is 7 EU/t at its ULV base; the steam batch modifier draws the single
     * parallel at ceil(7 * 1.33) = 10 EU/t, so 10 EU/t * 37 ticks * 2 mB/EU pays exactly 740 mB.
     */
    private static final int RED_ALLOY_STEAM_MB = 740;

    private static final BlockPos CONTROLLER = new BlockPos(2, 2, 0);
    /** Template position of the original steam item input bus. */
    private static final BlockPos COPPER_BUS = new BlockPos(1, 2, 0);
    /** Another casing position of the same pattern; hosts the second one-slot ULV input bus. */
    private static final BlockPos REDSTONE_BUS = new BlockPos(0, 2, 1);
    /** Template position of the original steam item output bus. */
    private static final BlockPos OUTPUT_BUS = new BlockPos(3, 2, 0);
    private static final BlockPos STEAM_HATCH = new BlockPos(2, 1, 0);

    private GtswSteamBusGameTest() {}

    @GameTest(template = "steam_mixer", timeoutTicks = 400)
    public static void nativeUlvBusesRunRealRedAlloyWithVirtualCircuit(GameTestHelper helper) {
        Rig rig = new Rig(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.mixer.isFormed(),
                        "Waiting for the shipped steam_mixer with its stock steam item buses"))
                .thenExecute(() -> {
                    rig.assertStockSteamPorts();
                    rig.installNativeBuses();
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.nativeBusesAttached(),
                        "Waiting for the steam_mixer to form with two genuine ULV input buses, one ULV " +
                                "output bus and its required steam hatch"))
                .thenExecute(() -> {
                    rig.assertNativePartsAndCapabilities();
                    rig.fillSteam(STEAM_MB);
                    rig.insert(COPPER_BUS, rig.copperDust(1), "one copper dust");
                    rig.insert(REDSTONE_BUS, rig.redstoneDust(4), "four redstone dust");
                    rig.assertNoCircuitSelected();
                    rig.assertNoPhysicalCircuitInRegularSlots();
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    rig.assertIdleWithIntactInputs("without a selected circuit");
                    helper.assertTrue(rig.steamAmount() == STEAM_MB,
                            "An unconfigured mixer must not consume steam, found " + rig.steamAmount() + " mB left");
                })
                .thenExecute(() -> rig.configureCircuit(1))
                .thenIdle(40)
                .thenExecute(() -> {
                    rig.assertIdleWithIntactInputs("with the wrong circuit 1");
                    helper.assertTrue(rig.circuitConfiguration() == 1,
                            "The wrong-number phase must leave circuit 1 selected, found "
                                    + rig.circuitConfiguration());
                    helper.assertTrue(rig.steamAmount() == STEAM_MB,
                            "A wrong circuit number must not consume steam, found " + rig.steamAmount() + " mB left");
                })
                .thenExecute(() -> rig.configureCircuit(2))
                .thenWaitUntil(() -> helper.assertTrue(rig.mixer.getRecipeLogic().isWorking(),
                        "Waiting for the real gtceu:mixer/red_alloy recipe to start through circuit 2"))
                .thenExecute(() -> {
                    rig.assertRedAlloyStarted();
                    rig.assertNoPhysicalCircuitInRegularSlots();
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.outputCount() >= 1,
                        "Waiting for the real red alloy dust on the ULV output bus"))
                .thenIdle(40)
                .thenExecute(() -> {
                    rig.assertRedAlloyCompleted();
                    rig.assertSteamHatchCarriesOnlySteam();
                    rig.assertOutputBusHasNoCircuitSlot();
                    rig.assertSteamHatchCircuitEmpty();
                    rig.assertNoPhysicalCircuitInRegularSlots();
                })
                .thenSucceed();
    }

    /**
     * The virtual circuit is persisted with the input bus itself. Saving and loading the bus's
     * managed data must restore the ghost number without turning it into a real item or duplicating
     * the stack into a regular slot.
     */
    @GameTest(template = "steam_mixer", timeoutTicks = 300)
    public static void nativeUlvGhostCircuitSurvivesManagedSaveLoad(GameTestHelper helper) {
        Rig rig = new Rig(helper);
        CompoundTag saved = new CompoundTag();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.mixer.isFormed(),
                        "Waiting for the shipped steam_mixer before replacing its item buses"))
                .thenExecute(rig::installNativeBuses)
                .thenWaitUntil(() -> helper.assertTrue(rig.nativeBusesAttached(),
                        "Waiting for the steam_mixer to form with the ULV item buses"))
                .thenExecute(() -> {
                    rig.configureCircuit(2);
                    rig.assertNoPhysicalCircuitInRegularSlots();
                    rig.copperBus().getHolder().saveManagedPersistentData(saved, false);
                    helper.assertFalse(saved.isEmpty(),
                            "The ULV input bus must persist its managed fields into NBT");
                    rig.copperBus().getCircuitInventory().setStackInSlot(0, ItemStack.EMPTY);
                    helper.assertTrue(rig.circuitConfiguration() == 0,
                            "The cleared virtual slot must read as no configuration");
                })
                .thenExecute(() -> {
                    rig.copperBus().getHolder().loadManagedPersistentData(saved);
                    rig.assertGhostCircuitRetained(2);
                    rig.assertNoPhysicalCircuitInRegularSlots();
                    rig.assertOutputBusHasNoCircuitSlot();
                    rig.assertSteamHatchCircuitEmpty();
                })
                .thenSucceed();
    }

    /**
     * The shared item-port quota of the shipped steam_mixer counts legacy steam buses and genuine GTM
     * buses together per direction: one steam bus plus three native ULV buses fit, while a fifth bus of
     * either kind must be rejected. A predicate that split the steam and native counts would wrongly
     * accept that fifth bus, so this test fails on it.
     *
     * <p>Each direction runs in its own method against a freshly instantiated {@code steam_mixer}
     * template. Swapping the same three coordinates a second time inside one world times out: the
     * previous direction's part machines are still detaching, so the replacement never registers as
     * attached parts.</p>
     */
    @GameTest(template = "steam_mixer", timeoutTicks = 400)
    public static void mixedSteamAndNativeBusQuotaIsSharedOnTheInputSide(GameTestHelper helper) {
        runMixedBusQuota(helper, true);
    }

    /** Output-side counterpart of {@link #mixedSteamAndNativeBusQuotaIsSharedOnTheInputSide}; see that method. */
    @GameTest(template = "steam_mixer", timeoutTicks = 400)
    public static void mixedSteamAndNativeBusQuotaIsSharedOnTheOutputSide(GameTestHelper helper) {
        runMixedBusQuota(helper, false);
    }

    /**
     * Probes exactly one bus direction on this structure: the {@link Rig} is constructed here, so the
     * wait for the new parts never races against parts of an earlier direction.
     */
    private static void runMixedBusQuota(GameTestHelper helper, boolean input) {
        String direction = input ? "input" : "output";
        Rig rig = new Rig(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.mixer.isFormed(),
                        "Waiting for the shipped steam_mixer before probing its shared " + direction + " quota"))
                .thenExecute(() -> {
                    rig.assertStockSteamPorts();
                    rig.installMixedBusQuota(input);
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.quotaPartsAttached(input),
                        "Waiting for the steam_mixer to attach one steam " + direction + " bus and three "
                                + "genuine ULV " + direction + " buses"))
                .thenExecute(() -> rig.finishMixedBusQuota(input))
                .thenSucceed();
    }

    private static final class Rig {
        private final GameTestHelper helper;
        private final SteamBatchMultiblockMachine mixer;
        private QuotaCell[] mixedQuotaCells;
        private final Item copper = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Copper).getItem();
        private final Item redstone = ChemicalHelper.get(TagPrefix.dust, GTMaterials.Redstone).getItem();
        private final Item redAlloy = ChemicalHelper.get(TagPrefix.dust, GTMaterials.RedAlloy).getItem();

        Rig(GameTestHelper helper) {
            this.helper = helper;
            MetaMachine machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(CONTROLLER));
            helper.assertTrue(machine instanceof SteamBatchMultiblockMachine,
                    "Expected the actual steam_mixer controller at " + CONTROLLER + ", found " + machine);
            this.mixer = (SteamBatchMultiblockMachine) machine;
        }

        void assertStockSteamPorts() {
            helper.assertTrue(helper.getBlockState(COPPER_BUS).is(GTMachines.STEAM_IMPORT_BUS.getBlock()),
                    "The steam_mixer template must start with its original steam input bus at " + COPPER_BUS
                            + ", found " + helper.getBlockState(COPPER_BUS));
            helper.assertTrue(helper.getBlockState(OUTPUT_BUS).is(GTMachines.STEAM_EXPORT_BUS.getBlock()),
                    "The steam_mixer template must start with its original steam output bus at " + OUTPUT_BUS
                            + ", found " + helper.getBlockState(OUTPUT_BUS));
            helper.assertTrue(helper.getBlockState(STEAM_HATCH).is(GTMachines.STEAM_HATCH.getBlock()),
                    "The steam_mixer template must keep its required steam hatch at " + STEAM_HATCH
                            + ", found " + helper.getBlockState(STEAM_HATCH));
        }

        void installNativeBuses() {
            // The same genuine ULV bus definitions the permanent CircuitReplacementTrial bootstrap
            // crafts (trial_ulv_item_import_bus / trial_ulv_item_export_bus), not a test-only item.
            helper.setBlock(COPPER_BUS, GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].defaultBlockState());
            helper.setBlock(REDSTONE_BUS, GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].defaultBlockState());
            helper.setBlock(OUTPUT_BUS, GTMachines.ITEM_EXPORT_BUS[GTValues.ULV].defaultBlockState());
            helper.assertTrue(mixer.checkPatternWithLock(),
                    "The steam_mixer pattern must accept genuine GTM ULV item input/output buses " +
                            "at its shared item-port quota");
        }

        boolean nativeBusesAttached() {
            return mixer.isFormed() &&
                    hasPart(helper, mixer, COPPER_BUS, GTMachines.ITEM_IMPORT_BUS[GTValues.ULV]) &&
                    hasPart(helper, mixer, REDSTONE_BUS, GTMachines.ITEM_IMPORT_BUS[GTValues.ULV]) &&
                    hasPart(helper, mixer, OUTPUT_BUS, GTMachines.ITEM_EXPORT_BUS[GTValues.ULV]) &&
                    hasPart(helper, mixer, STEAM_HATCH, GTMachines.STEAM_HATCH);
        }

        private static MachineDefinition nativeBus(boolean input) {
            return input ? GTMachines.ITEM_IMPORT_BUS[GTValues.ULV] : GTMachines.ITEM_EXPORT_BUS[GTValues.ULV];
        }

        private static MachineDefinition steamBus(boolean input) {
            return input ? GTMachines.STEAM_IMPORT_BUS : GTMachines.STEAM_EXPORT_BUS;
        }

        private static BlockPos stockSteamBus(boolean input) {
            return input ? COPPER_BUS : OUTPUT_BUS;
        }

        /**
         * Finds four otherwise plain bronze-brick casing cells in the local template box. Only the
         * controller, the stock steam buses, the required steam hatch and native parts are skipped.
         */
        QuotaCell[] quotaCells() {
            if (mixedQuotaCells != null) return mixedQuotaCells;
            QuotaCell[] found = new QuotaCell[4];
            int count = 0;
            scan:
            for (int x = 0; x <= 4; x++) {
                for (int y = 1; y <= 3; y++) {
                    for (int z = 0; z <= 4; z++) {
                        BlockPos pos = new BlockPos(x, y, z);
                        if (pos.equals(CONTROLLER) || pos.equals(STEAM_HATCH)
                                || pos.equals(COPPER_BUS) || pos.equals(OUTPUT_BUS)) {
                            continue;
                        }
                        BlockState state = helper.getBlockState(pos);
                        if (!state.is(GTBlocks.CASING_BRONZE_BRICKS.get())) continue;
                        found[count++] = new QuotaCell(pos, state);
                        if (count == found.length) break scan;
                    }
                }
            }
            helper.assertTrue(count == found.length,
                    "The shipped steam_mixer must expose four plain bronze-brick casing cells in its local "
                            + "x=0..4,y=1..3,z=0..4 scan, found " + count);
            mixedQuotaCells = found;
            return found;
        }

        void installMixedBusQuota(boolean input) {
            String direction = input ? "input" : "output";
            MachineDefinition nativeDefinition = nativeBus(input);
            MachineDefinition steamDefinition = steamBus(input);
            helper.assertTrue(helper.getBlockState(stockSteamBus(input)).is(steamDefinition.getBlock()),
                    "The stock steam " + direction + " bus must still sit at " + stockSteamBus(input));
            QuotaCell[] cells = quotaCells();
            for (int i = 0; i < 3; i++) {
                helper.setBlock(cells[i].pos, nativeDefinition.defaultBlockState());
                helper.assertTrue(helper.getBlockState(cells[i].pos).is(nativeDefinition.getBlock()),
                        "Expected the genuine ULV " + direction + " bus block at " + cells[i].pos + ", found "
                                + helper.getBlockState(cells[i].pos));
            }
            helper.assertTrue(mixer.checkPatternWithLock(),
                    "The steam_mixer must accept one stock steam " + direction + " bus plus three genuine "
                            + "ULV " + direction + " buses inside the shared four-bus " + direction + " quota");
        }

        /**
         * The one stock steam bus plus the three freshly installed native buses must all be registered
         * parts of the formed controller.
         */
        boolean quotaPartsAttached(boolean input) {
            if (!mixer.isFormed()) return false;
            if (!hasPart(helper, mixer, stockSteamBus(input), steamBus(input))) return false;
            MachineDefinition nativeDefinition = nativeBus(input);
            QuotaCell[] cells = quotaCells();
            for (int i = 0; i < 3; i++) {
                if (!hasPart(helper, mixer, cells[i].pos, nativeDefinition)) return false;
            }
            return true;
        }

        void finishMixedBusQuota(boolean input) {
            String direction = input ? "input" : "output";
            MachineDefinition nativeDefinition = nativeBus(input);
            MachineDefinition steamDefinition = steamBus(input);
            QuotaCell fifth = quotaCells()[3];

            helper.setBlock(fifth.pos, steamDefinition.defaultBlockState());
            helper.assertFalse(mixer.checkPatternWithLock(),
                    "A fifth stock steam " + direction + " bus must exceed the shared four-bus "
                            + direction + " quota");
            helper.setBlock(fifth.pos, nativeDefinition.defaultBlockState());
            helper.assertFalse(mixer.checkPatternWithLock(),
                    "A fifth genuine ULV " + direction + " bus must exceed the shared four-bus "
                            + direction + " quota");
            helper.setBlock(fifth.pos, fifth.initial);
            helper.assertTrue(helper.getBlockState(fifth.pos).is(GTBlocks.CASING_BRONZE_BRICKS.get()),
                    "The fifth " + direction + " probe cell must be restored to its exact bronze-brick casing");
            helper.assertTrue(mixer.checkPatternWithLock(),
                    "Restoring the fifth " + direction + " cell must leave exactly four buses and a valid pattern");

            QuotaCell[] cells = quotaCells();
            for (int i = 0; i < 3; i++) {
                helper.setBlock(cells[i].pos, cells[i].initial);
                helper.assertTrue(helper.getBlockState(cells[i].pos).is(GTBlocks.CASING_BRONZE_BRICKS.get()),
                        "The " + direction + " probe cell at " + cells[i].pos
                                + " must be restored to its exact bronze-brick casing");
            }
            helper.assertTrue(helper.getBlockState(stockSteamBus(input)).is(steamDefinition.getBlock()),
                    "The stock steam " + direction + " bus must survive the quota probe");
            helper.assertTrue(helper.getBlockState(STEAM_HATCH).is(GTMachines.STEAM_HATCH.getBlock()),
                    "The required steam hatch must survive the " + direction + " quota probe");
            helper.assertTrue(mixer.checkPatternWithLock(),
                    "The stock steam_mixer must form again after its " + direction + " quota probe");
        }

        void assertNativePartsAndCapabilities() {
            helper.assertTrue(mixer.getDefinition().getId().equals(STEAM_MIXER_ID),
                    "Expected the actual steam_mixer controller definition, found " + mixer.getDefinition().getId());
            assertUlvBus(copperBus(), GTMachines.ITEM_IMPORT_BUS[GTValues.ULV], "copper input");
            assertUlvBus(redstoneBus(), GTMachines.ITEM_IMPORT_BUS[GTValues.ULV], "redstone input");
            assertUlvBus(outputBus(), GTMachines.ITEM_EXPORT_BUS[GTValues.ULV], "red alloy output");
            helper.assertTrue(copperBus().getCircuitInventory().getSlots() == 1 &&
                            copperBus().isCircuitSlotEnabled(),
                    "A normal ULV input bus must expose its one-slot virtual circuit storage");
            assertOutputBusHasNoCircuitSlot();
        }

        void assertUlvBus(ItemBusPartMachine bus, MachineDefinition expected, String label) {
            helper.assertTrue(bus.getDefinition() == expected,
                    "Expected the genuine " + label + " definition " + expected + ", found " + bus.getDefinition());
            helper.assertTrue(bus.getTier() == GTValues.ULV,
                    "The " + label + " must be a genuine ULV part, found tier " + bus.getTier());
        }

        void fillSteam(int amount) {
            helper.assertTrue(steamHatch().tank.fill(GTMaterials.Steam.getFluid(amount), FluidAction.EXECUTE) == amount,
                    "The required steam hatch must accept " + amount + " mB of actual steam");
        }

        ItemStack copperDust(int count) {
            return new ItemStack(copper, count);
        }

        ItemStack redstoneDust(int count) {
            return new ItemStack(redstone, count);
        }

        void insert(BlockPos relative, ItemStack stack, String label) {
            ItemBusPartMachine bus = itemBus(relative, GTMachines.ITEM_IMPORT_BUS[GTValues.ULV], label);
            helper.assertTrue(bus.getInventory().insertItem(0, stack, false).isEmpty(),
                    "The ULV input bus at " + relative + " must accept " + label + ", found remainder "
                            + bus.getInventory().getStackInSlot(0));
        }

        void assertNoCircuitSelected() {
            helper.assertTrue(isEmpty(copperBus().getCircuitInventory()) &&
                            isEmpty(redstoneBus().getCircuitInventory()),
                    "No input bus may hold a virtual circuit before the negative check");
            helper.assertFalse(mixer.getRecipeLogic().isWorking(),
                    "The mixer must not start without a selected circuit");
            helper.assertTrue(outputCount() == 0,
                    "The mixer must not output without a selected circuit");
        }

        void assertIdleWithIntactInputs(String context) {
            helper.assertFalse(mixer.getRecipeLogic().isWorking(),
                    "The mixer must stay idle " + context);
            assertOnly(copperBus().getInventory(), copper, 1, "the copper bus " + context);
            assertOnly(redstoneBus().getInventory(), redstone, 4, "the redstone bus " + context);
            helper.assertTrue(outputCount() == 0,
                    "The mixer must not output anything " + context);
        }

        void configureCircuit(int configuration) {
            ItemBusPartMachine bus = copperBus();
            helper.assertTrue(bus.isCircuitSlotEnabled(),
                    "The normal ULV input bus must keep its virtual circuit slot enabled when formed");
            helper.assertTrue(bus.getCircuitInventory().getSlots() == 1,
                    "The normal ULV input bus must expose exactly one virtual circuit slot");
            // This is the same storage ItemBusPartMachine.attachConfigurators() hands to
            // CircuitFancyConfigurator; the ghost slot widget writes here too, with no GUI opened.
            bus.getCircuitInventory().setStackInSlot(0, IntCircuitBehaviour.stack(configuration));
            helper.assertTrue(IntCircuitBehaviour.getCircuitConfiguration(
                            bus.getCircuitInventory().getStackInSlot(0)) == configuration,
                    "The virtual selector must read back configuration " + configuration);
            helper.assertTrue(isEmpty(redstoneBus().getCircuitInventory()),
                    "The second input bus must not gain a phantom circuit copy");
            ItemStack circuit = bus.getCircuitInventory().getStackInSlot(0);
            helper.assertTrue(circuit.is(GTItems.PROGRAMMED_CIRCUIT.get()),
                    "The selector must be GTM's programmed circuit item, found " + circuit);
            helper.assertFalse(circuit.is(GTItems.INTEGRATED_CIRCUIT_LV.get()) ||
                            circuit.is(GTItems.INTEGRATED_CIRCUIT_MV.get()),
                    "The selector must be the integrated-circuit configuration, not an LV/MV circuit item");
        }

        int circuitConfiguration() {
            return IntCircuitBehaviour.getCircuitConfiguration(
                    copperBus().getCircuitInventory().getStackInSlot(0));
        }

        void assertGhostCircuitRetained(int expected) {
            ItemStack circuit = copperBus().getCircuitInventory().getStackInSlot(0);
            helper.assertTrue(IntCircuitBehaviour.isIntegratedCircuit(circuit),
                    "The ULV input bus virtual slot must still hold an integrated circuit, found " + circuit);
            helper.assertTrue(IntCircuitBehaviour.getCircuitConfiguration(circuit) == expected,
                    "The ghost circuit must remain " + expected + ", found "
                            + IntCircuitBehaviour.getCircuitConfiguration(circuit));
            helper.assertTrue(circuit.getCount() == 1,
                    "The ghost circuit must stay a single virtual stack, found " + circuit);
            helper.assertTrue(circuit.is(GTItems.PROGRAMMED_CIRCUIT.get()),
                    "The retained selector must be GTM's programmed circuit, found " + circuit);
            helper.assertTrue(isEmpty(redstoneBus().getCircuitInventory()),
                    "The ghost circuit must stay in one selected input bus; the other bus must remain empty");
        }

        void assertRedAlloyStarted() {
            GTRecipe recipe = mixer.getRecipeLogic().getLastRecipe();
            helper.assertTrue(recipe != null && RED_ALLOY_ID.equals(recipe.id),
                    "Expected the real " + RED_ALLOY_ID + " recipe, found "
                            + (recipe == null ? "no recipe" : recipe.id));
            helper.assertTrue(recipe.parallels == 1,
                    "One copper dust and four redstone dust must run exactly one red_alloy parallel, found "
                            + recipe.parallels);
            helper.assertTrue(recipe.ocLevel == 0,
                    "The ULV red_alloy batch must not overclock, found overclock " + recipe.ocLevel);
            helper.assertTrue(mixer.getRecipeLogic().getProgress() == 0 &&
                            mixer.getRecipeLogic().getDuration() == RED_ALLOY_TICKS,
                    "The batch must start at progress 0 over the steam modifier's " + RED_ALLOY_TICKS
                            + " ticks, found " + mixer.getRecipeLogic().getProgress() + "/"
                            + mixer.getRecipeLogic().getDuration());
        }

        void assertRedAlloyCompleted() {
            helper.assertFalse(mixer.getRecipeLogic().isWorking(),
                    "The single red_alloy batch must finish without a second batch");
            helper.assertTrue(outputCount() == 1,
                    "The real recipe must produce exactly one red alloy dust, found " + outputCount());
            assertOnly(copperBus().getInventory(), copper, 0, "the copper bus after processing");
            assertOnly(redstoneBus().getInventory(), redstone, 0, "the redstone bus after processing");
            helper.assertTrue(steamAmount() == STEAM_MB - RED_ALLOY_STEAM_MB,
                    "The ULV batch must consume exactly " + RED_ALLOY_STEAM_MB + " mB of steam, found "
                            + (STEAM_MB - steamAmount()) + " mB consumed");
            assertGhostCircuitRetained(2);
            helper.assertTrue(outputCount() == 1,
                    "No second batch may inject another red alloy dust, found " + outputCount());
        }

        void assertSteamHatchCarriesOnlySteam() {
            FluidStack stored = steamHatch().tank.getFluidInTank(0);
            helper.assertTrue(stored.getFluid() == GTMaterials.Steam.getFluid(1).getFluid(),
                    "The steam hatch must only carry steam, found " + stored);
            helper.assertTrue(stored.getAmount() == STEAM_MB - RED_ALLOY_STEAM_MB,
                    "The steam hatch must retain the unspent steam, found " + stored.getAmount() + " mB");
        }

        void assertOutputBusHasNoCircuitSlot() {
            ItemBusPartMachine output = outputBus();
            helper.assertTrue(output.getCircuitInventory().getSlots() == 0,
                    "An output bus must not expose a virtual circuit slot, found "
                            + output.getCircuitInventory().getSlots());
            helper.assertFalse(output.isCircuitSlotEnabled(),
                    "An output bus must not advertise an enabled circuit slot");
            helper.assertTrue(isEmpty(output.getCircuitInventory()),
                    "An output bus must not hold a virtual circuit");
        }

        void assertSteamHatchCircuitEmpty() {
            helper.assertTrue(isEmpty(steamHatch().getCircuitInventory()),
                    "The pure steam input hatch must not carry the selected ghost circuit");
        }

        void assertNoPhysicalCircuitInRegularSlots() {
            for (ItemBusPartMachine bus : new ItemBusPartMachine[] { copperBus(), redstoneBus(), outputBus() }) {
                IItemHandler inventory = bus.getInventory();
                for (int slot = 0; slot < inventory.getSlots(); slot++) {
                    helper.assertFalse(IntCircuitBehaviour.isIntegratedCircuit(inventory.getStackInSlot(slot)),
                            "No physical integrated circuit may sit in a regular slot of "
                                    + bus.getDefinition().getId() + " slot " + slot);
                }
            }
        }

        int outputCount() {
            IItemHandler output = outputBus().getInventory();
            int total = 0;
            for (int slot = 0; slot < output.getSlots(); slot++) {
                ItemStack stack = output.getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                helper.assertTrue(stack.is(redAlloy),
                        "The output bus may only contain the real red alloy product, found " + stack);
                total += stack.getCount();
            }
            return total;
        }

        int steamAmount() {
            return steamHatch().tank.getFluidInTank(0).getAmount();
        }

        ItemBusPartMachine copperBus() {
            return itemBus(COPPER_BUS, GTMachines.ITEM_IMPORT_BUS[GTValues.ULV], "copper input");
        }

        ItemBusPartMachine redstoneBus() {
            return itemBus(REDSTONE_BUS, GTMachines.ITEM_IMPORT_BUS[GTValues.ULV], "redstone input");
        }

        ItemBusPartMachine outputBus() {
            return itemBus(OUTPUT_BUS, GTMachines.ITEM_EXPORT_BUS[GTValues.ULV], "red alloy output");
        }

        SteamHatchPartMachine steamHatch() {
            MetaMachine machine = machineAt(STEAM_HATCH);
            helper.assertTrue(machine instanceof SteamHatchPartMachine,
                    "Expected the actual steam hatch at " + STEAM_HATCH + ", found " + machine);
            SteamHatchPartMachine hatch = (SteamHatchPartMachine) machine;
            helper.assertTrue(hatch.getDefinition() == GTMachines.STEAM_HATCH,
                    "Expected the actual steam hatch definition, found " + hatch.getDefinition());
            return hatch;
        }

        private ItemBusPartMachine itemBus(BlockPos relative, MachineDefinition expected, String label) {
            MetaMachine machine = machineAt(relative);
            helper.assertTrue(machine instanceof ItemBusPartMachine,
                    "Expected the actual " + label + " at " + relative + ", found " + machine);
            ItemBusPartMachine bus = (ItemBusPartMachine) machine;
            helper.assertTrue(bus.getDefinition() == expected,
                    "Expected the " + label + " at " + relative + " to be " + expected + ", found "
                            + bus.getDefinition());
            return bus;
        }

        private MetaMachine machineAt(BlockPos relative) {
            return MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(relative));
        }

        private void assertOnly(IItemHandler inventory, Item item, int expectedCount, String label) {
            int total = 0;
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                ItemStack stack = inventory.getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                helper.assertTrue(stack.is(item),
                        "Unexpected item in " + label + " slot " + slot + ": " + stack);
                total += stack.getCount();
            }
            helper.assertTrue(total == expectedCount,
                    "Expected " + expectedCount + " " + item + " in " + label + ", found " + total);
        }

        private static final class QuotaCell {
            final BlockPos pos;
            final BlockState initial;

            QuotaCell(BlockPos pos, BlockState initial) {
                this.pos = pos;
                this.initial = initial;
            }
        }

        private static boolean isEmpty(IItemHandler inventory) {
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                if (!inventory.getStackInSlot(slot).isEmpty()) return false;
            }
            return true;
        }
    }

    private static boolean hasPart(GameTestHelper helper, MultiblockControllerMachine machine,
                                   BlockPos relative, MachineDefinition definition) {
        BlockPos absolute = helper.absolutePos(relative);
        return machine.getParts().stream().anyMatch(part ->
                part.self().getPos().equals(absolute) && part.self().getDefinition() == definition);
    }
}
