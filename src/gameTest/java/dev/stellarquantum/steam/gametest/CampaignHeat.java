package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalCombustorMachine;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.HeatElectronicProcessorMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.HeatSourceProfile;
import dev.stellarquantum.steam.LavaCombustorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.heat.HeatBank;
import dev.stellarquantum.steam.heat.IHeatConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * LV bootstrap and the single MV batch of the isolated circuit campaign.
 *
 * <p>One heat electronic processor and one heat chemical reactor stand inside x=2..27 / z=25..34 with
 * ULV item/fluid parts and exactly one upgraded LV item input (four slots). Both LV heat hatches are
 * crafted from the vacuum tubes CampaignPressure physically produced. Each is installed after
 * its pair of ordinary lead lava combustors reaches 673 K.
 * The MV hatch uses one earned LV circuit and is installed above a naturally cooled Invar coal
 * combustor while the source is within the safe 773 to 873 K operating window.</p>
 *
 * <p>Every board, resistor, LV circuit and the MV circuit is a serial native-HU batch loaded only once
 * the pooled hatch+source store covers it, because GTM regresses a starved recipe to progress 1.</p>
 */
public final class CampaignHeat {
    private static final int LV = GTValues.LV, MV = GTValues.MV;
    private static final int TARGET = 48;
    /** Two ordinary lead lava sources at 673 K each generate 80 HU per ten ticks. */
    private static final long LEAD_RATE = 16L;
    private static final int LEAD_TEMP = 673;
    private record Law(int ticks, long heat) {}
    private static final Law BOARD = new Law(200, 20), RESISTOR = new Law(216, 15), CIRCUIT = new Law(200, 30),
            MV_CIRCUIT = new Law(300, 120);
    private static final BlockPos PROCESSOR = new BlockPos(5, 2, 26);
    private static final BlockPos REACTOR = new BlockPos(14, 3, 30);
    private static final String[][] PROCESSOR_PATTERN = {
            { "FFFGGG", "CCCCCC", "CCCCCC" }, { "FCF###", "CPPPPC", "CCCCCC" }, { "FFFGGG", "CSCCCC", "CCCCCC" } };
    private static final String[][] REACTOR_PATTERN = {
            { "CCC", "CFC", "CCC" }, { "CCC", "CPC", "CCC" }, { "CCC", "CSC", "CCC" } };
    private CampaignHeat() {}
    public static void appendLv(GameTestSequence q, CampaignStock s) {
        Rig rig = new Rig(s);
        Steps c = new Steps(q, rig.h);
        c.exec(rig::craftLvHatches);
        c.exec(rig::build);
        c.exec(rig::placeLeadSources);
        c.waitFor("the lead sources preheat to 673 K", rig::leadSourcesHot);
        c.exec(rig::installLvHatches);
        c.waitFor("the processor and reactor form and pool 673 K", rig::machinesHot);
        // The ULV machine crafts above also spend vacuum tubes through the circuits/ulv tag
        // (heat processor: two slots plus four robot arms; heat reactor: four slots). Only now,
        // with those paid, can the 48 circuit batches prove the bank still covers 96 tubes.
        c.exec(() -> {
            String tube = rig.id(GTItems.VACUUM_TUBE.get());
            int left = s.count(tube);
            rig.h.assertTrue(left >= TARGET * 2, "The " + TARGET + " LV circuit batches need "
                    + (TARGET * 2) + " earned vacuum tubes after the heat processor and reactor, found "
                    + left + "; CampaignPressure must bank the tubes for the ULV-circuit machine "
                    + "crafts as well as the 48 circuits");
        });
        for (int i = 0; i < TARGET; i++) {
            rig.batch(c, BOARD, true, false, "one 498 K basic circuit board",
                    GTItems.BASIC_CIRCUIT_BOARD.get(), 1, rig::loadBoard);
        }
        for (int i = 0; i < TARGET; i++) {
            rig.batch(c, RESISTOR, false, false, "two 473 K coal resistors", GTItems.RESISTOR.get(), 2,
                    rig::loadResistor);
        }
        for (int i = 0; i < TARGET; i++) {
            rig.batch(c, CIRCUIT, false, false, "one 573 K LV electronic circuit",
                    GTItems.ELECTRONIC_CIRCUIT_LV.get(), 1, rig::loadCircuit);
        }
        c.exec(rig::assertLv);
    }
    public static void appendMv(GameTestSequence q, CampaignStock s) {
        Rig rig = new Rig(s);
        Steps c = new Steps(q, rig.h);
        c.exec(rig::craftMvHatch);
        CampaignMvHeatSource.append(q, s, processorSource(), processorHeat(), rig::installMvHatch);
        c.waitFor("the processor to receive naturally stored heat", rig::mvHot);
        rig.batch(c, MV_CIRCUIT, false, true, "one real 773 K MV electronic circuit",
                GTItems.ELECTRONIC_CIRCUIT_MV.get(), 1, rig::loadMvCircuit);
        c.exec(rig::assertMv);
    }
    // PROCESSOR_PATTERN cell (char,row,aisle) is origin+(char,row,2-aisle); the reactor reuses the
    // shipped chemical-reactor mapping of PrimitiveThermalRig.
    private static BlockPos pCell(int c, int row, int aisle) { return PROCESSOR.offset(c, row, 2 - aisle); }
    private static BlockPos rCell(int c, int row, int aisle) { return PrimitiveThermalRig.chemCell(REACTOR, c, row, aisle); }
    private static BlockPos processorHeat() { return pCell(1, 0, 1); }
    private static BlockPos reactorHeat() { return rCell(1, 0, 1); }
    private static BlockPos processorSource() { return processorHeat().below(2); }
    private static BlockPos reactorSource() { return reactorHeat().below(2); }
    /** Real machines looked up on demand; the crafted parts and the batch driver live here. */
    private static final class Rig {
        private final CampaignStock s;
        private final GameTestHelper h;
        private ItemStack processorHatch, reactorHatch, mvHatch;
        private int lvAtMvHatch;
        private Rig(CampaignStock s) { this.s = s; this.h = s.h; }
        /** The first LV hatch is the lower-tier gate: one earned vacuum tube, never an LV circuit. */
        private void craftLvHatches() {
            String tube = id(GTItems.VACUUM_TUBE.get());
            int tubes = s.count(tube);
            h.assertTrue(tubes >= 2, "CampaignPressure must bank at least two earned vacuum tubes"
                    + " before the LV heat hatches, found " + tubes);
            h.assertTrue(s.count(lvCircuit()) == 0, "No LV circuit may exist at the LV hatch craft");
            processorHatch = craft(ThermalMachines.HEAT_INPUT_HATCH[LV].asStack(), "LV heat input hatch");
            h.assertTrue(s.count(tube) == tubes - 1 && s.count(lvCircuit()) == 0, "The LV hatch craft must spend one"
                    + " earned vacuum tube and no LV circuit, tubes " + tubes + " -> " + s.count(tube)
                    + ", LV=" + s.count(lvCircuit()));
            reactorHatch = craft(ThermalMachines.HEAT_INPUT_HATCH[LV].asStack(), "LV heat input hatch");
            h.assertTrue(s.count(tube) == tubes - 2, "Both LV heat hatches must spend exactly one earned"
                    + " vacuum tube each, tubes " + tubes + " -> " + s.count(tube));
        }
        /** The MV hatch is the next gate: exactly one earned LV circuit and no MV circuit. */
        private void craftMvHatch() {
            int lvBefore = s.count(lvCircuit());
            lvAtMvHatch = lvBefore;
            h.assertTrue(s.count(mvCircuit()) == 0, "No MV circuit may exist at the MV hatch craft");
            h.assertTrue(lvBefore >= 1, "The MV hatch needs one earned LV circuit, found " + lvBefore);
            mvHatch = craft(ThermalMachines.HEAT_INPUT_HATCH[MV].asStack(), "MV heat input hatch");
            h.assertTrue(s.count(mvCircuit()) == 0 && s.count(lvCircuit()) == lvBefore - 1,
                    "The MV hatch craft must spend exactly one earned LV circuit and no MV circuit, LV " + lvBefore
                            + " -> " + s.count(lvCircuit()) + ", MV=" + s.count(mvCircuit()));
        }
        private void build() {
            clear(PROCESSOR, PROCESSOR.offset(5, 2, 2), "processor");
            clear(REACTOR.offset(-1, -1, 0), REACTOR.offset(1, 1, 2), "reactor");
            clear(processorSource(), processorSource(), "processor lead source");
            clear(reactorSource(), reactorSource(), "reactor lead source");
            shell(PROCESSOR_PATTERN, 6, false, ThermalMachines.HEAT_ELECTRONIC_PROCESSOR.asStack());
            shell(REACTOR_PATTERN, 3, true, ThermalMachines.HEAT_CHEMICAL_REACTOR.asStack());
            place(pCell(0, 1, 2), craft(GTMachines.ITEM_IMPORT_BUS[LV].asStack(), "LV item input bus"), Direction.NORTH);
            place(pCell(3, 1, 2), craft(GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].asStack(), "ULV item input bus"), Direction.NORTH);
            place(pCell(2, 1, 2), craft(GTMachines.ITEM_EXPORT_BUS[GTValues.ULV].asStack(), "ULV item output bus"), Direction.NORTH);
            place(rCell(2, 1, 2), craft(GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].asStack(), "reactor first ULV item input bus"), Direction.NORTH);
            place(rCell(2, 1, 1), craft(GTMachines.ITEM_IMPORT_BUS[GTValues.ULV].asStack(), "reactor second ULV item input bus"), Direction.NORTH);
            place(rCell(0, 1, 2), craft(GTMachines.ITEM_EXPORT_BUS[GTValues.ULV].asStack(), "reactor ULV item output bus"), Direction.NORTH);
            place(rCell(2, 0, 1), craft(GTMachines.FLUID_IMPORT_HATCH[GTValues.ULV].asStack(),
                    "reactor ULV fluid input hatch"), Direction.WEST);
            place(rCell(0, 1, 1), craft(GTMachines.FLUID_EXPORT_HATCH[GTValues.ULV].asStack(),
                    "reactor ULV fluid output hatch"), Direction.EAST);
        }
        /** Clears and then proves empty only cells of the reserved heat zone. */
        private void clear(BlockPos min, BlockPos max, String label) {
            for (int x = min.getX(); x <= max.getX(); x++) {
                for (int y = min.getY(); y <= max.getY(); y++) {
                    for (int z = min.getZ(); z <= max.getZ(); z++) {
                        h.assertTrue(x >= 2 && x <= 27 && z >= 25 && z <= 34,
                                "Refusing to touch " + label + " outside x=2..27 / z=25..34");
                        BlockPos pos = new BlockPos(x, y, z);
                        h.setBlock(pos, Blocks.AIR.defaultBlockState());
                        h.assertTrue(h.getBlockState(pos).isAir(), "The " + label + " footprint is occupied at " + pos);
                    }
                }
            }
        }
        private void shell(String[][] pattern, int width, boolean reactor, ItemStack controller) {
            for (int aisle = 0; aisle < 3; aisle++) {
                for (int row = 0; row < 3; row++) {
                    for (int c = 0; c < width; c++) {
                        BlockPos pos = reactor ? rCell(c, row, aisle) : pCell(c, row, aisle);
                        switch (pattern[aisle][row].charAt(c)) {
                            case 'C' -> h.setBlock(pos, ElectronicHeatTestRig.casing().defaultBlockState());
                            case 'F' -> h.setBlock(pos, ElectronicHeatTestRig.firebox().defaultBlockState());
                            case 'G' -> h.setBlock(pos, ElectronicHeatTestRig.steelFrameBlock().defaultBlockState());
                            case 'P' -> h.setBlock(pos, ElectronicHeatTestRig.pipe().defaultBlockState());
                            case 'S' -> place(pos, craft(controller, "controller"), Direction.NORTH);
                            default -> h.setBlock(pos, Blocks.AIR.defaultBlockState());
                        }
                    }
                }
            }
        }
        private void placeLeadSources() {
            for (BlockPos pos : List.of(processorSource(), reactorSource())) {
                place(pos, craft(ThermalMachines.LAVA_COMBUSTOR[0].asStack(), "ordinary lead lava source"),
                        Direction.NORTH);
                CampaignHeatSupply.install(s, pos);
                LavaCombustorMachine source = source(pos);
                HeatSourceProfile profile = source.getProfile();
                h.assertTrue(profile.kind() == HeatSourceProfile.Kind.LAVA && !profile.dense()
                        && profile.maxTemperature() == LEAD_TEMP, "Not the ordinary lead lava source: " + profile);
                FluidStack lava = s.takeFluid("minecraft:lava", 8_000);
                h.assertTrue(source.fuelTank.fillInternal(lava, FluidAction.EXECUTE) == 8_000,
                        "The lead source rejected 8000 mB of lava");
            }
        }
        private void leadSourcesHot() {
            for (BlockPos pos : List.of(processorSource(), reactorSource())) {
                CampaignHeatSupply.assertWarm(s, pos, LEAD_TEMP);
                h.assertTrue(source(pos).getHeatContainer().getTemperature() >= LEAD_TEMP
                                && source(pos).getHeatContainer().getHeatStored() > 0,
                        "Waiting for the lead source at " + pos + "; " + HeatTestRig.describe(source(pos)));
            }
        }
        private void installLvHatches() {
            place(processorHeat(), processorHatch, Direction.UP);
            place(reactorHeat(), reactorHatch, Direction.UP);
        }
        private void machinesHot() {
            h.assertTrue(processor().isFormed() && chem().isFormed(), "Waiting for both machines; " + diag());
            for (WorkableMultiblockMachine machine : List.of(processor(), chem())) {
                HeatBank bank = bank(machine);
                h.assertTrue(bank.getTemperature() >= LEAD_TEMP && bank.getHeatStored() > 0
                        && bank.getContainers().size() == 1, "Waiting for the 673 K lead bank; " + diag());
            }
            h.assertTrue(itemBus(pCell(0, 1, 2)).getInventory().getSlots() == 4
                            && itemBus(pCell(3, 1, 2)).getInventory().getSlots() == 1
                            && itemBus(rCell(2, 1, 2)).getInventory().getSlots() == 1
                            && itemBus(rCell(2, 1, 1)).getInventory().getSlots() == 1
                            && PartAbility.IMPORT_ITEMS.isApplicable(itemBus(pCell(0, 1, 2)).getDefinition().getBlock()),
                    "The campaign needs exactly one four-slot LV item input and ULV item inputs only");
            h.assertTrue(PartAbility.EXPORT_ITEMS.isApplicable(itemBus(pCell(2, 1, 2)).getDefinition().getBlock())
                            && PartAbility.EXPORT_ITEMS.isApplicable(itemBus(rCell(0, 1, 2)).getDefinition().getBlock())
                            && PartAbility.IMPORT_FLUIDS.isApplicable(fluidHatch(rCell(2, 0, 1)).getDefinition().getBlock())
                            && PartAbility.EXPORT_FLUIDS.isApplicable(fluidHatch(rCell(0, 1, 1)).getDefinition().getBlock()),
                    "The campaign needs ULV item outputs and ULV fluid ports only");
            for (BlockPos pos : List.of(processorHeat(), reactorHeat())) {
                h.assertTrue(heatHatch(pos).getTier() == LV && !heatHatch(pos).isExport,
                        "The lead-stage heat port at " + pos + " must be one LV input hatch");
            }
        }
        /** One serial batch: wait for the store, load it, wait for the exact output, then bank it. */
        private void batch(Steps c, Law law, boolean reactor, boolean mv, String label, Item output,
                           int count, Runnable load) {
            java.util.function.Supplier<WorkableMultiblockMachine> machine = () -> reactor ? chem() : processor();
            java.util.function.Supplier<ItemBusPartMachine> out = () -> reactor ? reactorOut() : processorOut();
            long rate = mv ? 0L : LEAD_RATE;
            // Generation arrives in ten-tick pulses. Starting at the exact average deficit can
            // starve just before the following pulse, resetting the partially finished recipe.
            long need = mv ? law.ticks() * law.heat()
                    : Math.max(0L, law.ticks() * (law.heat() - rate)) + 2 * 10 * LEAD_RATE;
            c.waitFor("the store for " + label, () -> h.assertTrue(!machine.get().getRecipeLogic().isWorking()
                            && store(reactor, machine.get(), mv) >= need,
                    "Waiting for the hatch+source store to cover " + label + "; " + diag()));
            c.exec(load);
            c.waitFor(label, () -> {
                // The processor or reactor is the real machine behind this batch: only while its
                // recipe logic is actually working may this GameTestServer tick skip the test-only
                // wall pause. The clock keeps the ordinary profile at the production 20 TPS
                // interval and only the isolated lab launches take the request.
                boolean working = machine.get().getRecipeLogic().isWorking();
                if (working) {
                    GameTestServerClock.allowFastCurrentTick(h.getLevel().getServer());
                }
                h.assertTrue(HeatTestRig.count(out.get().getInventory(), output) == count && !working,
                        "Waiting for " + label + "; " + diag());
            });
            c.exec(() -> {
                ItemStack stack = HeatTestRig.takeOutput(out.get().getInventory(), output, count);
                h.assertTrue(stack.getCount() == count, "The machine did not release " + count + " x " + label);
                s.put(stack);
                inputsEmpty(reactor, label);
            });
        }
        private void inputsEmpty(boolean reactor, String label) {
            for (ItemBusPartMachine bus : reactor ? reactorInputs() : processorInputs()) {
                var inventory = bus.getInventory();
                for (int slot = 0; slot < inventory.getSlots(); slot++) {
                    ItemStack stack = inventory.getStackInSlot(slot);
                    h.assertTrue(stack.isEmpty(),
                            "The " + label + " batch left " + stack.getCount() + " x " + stack
                                    + " in the input bus at " + bus.getPos() + " slot " + slot
                                    + "; " + diag());
                }
            }
        }
        private long store(boolean reactor, WorkableMultiblockMachine machine, boolean mv) {
            long hatchStore = bank(machine).getHeatStored();
            if (mv) {
                var invar = CoalTestRig.machine(h, processorHeat().below(), CoalCombustorMachine.class,
                        "invar heat source");
                return hatchStore + invar.getHeatContainer().getHeatStored();
            }
            BlockPos primary = reactor ? reactorSource() : processorSource();
            return hatchStore + source(primary).getHeatContainer().getHeatStored()
                    + CampaignHeatSupply.partner(s, primary).getHeatContainer().getHeatStored();
        }
        private void loadBoard() {
            load(reactorInputs(), obtain(ChemicalHelper.get(TagPrefix.foil, GTMaterials.Copper, 4), "copper foil"));
            load(reactorInputs(), obtain(new ItemStack(GTItems.COATED_BOARD.get()), "coated board"));
            FluidStack glue = s.takeFluid("gtceu:glue", 100);
            h.assertTrue(fluidHatch(rCell(2, 0, 1)).tank.fillInternal(glue, FluidAction.EXECUTE) == 100,
                    "The reactor ULV fluid input hatch rejected 100 mB of glue");
        }
        private void loadResistor() {
            List<ItemBusPartMachine> buses = processorInputs();
            load(buses, obtain(new ItemStack(Items.PAPER, 2), "resistor paper"));
            load(buses, obtain(GTItems.STICKY_RESIN.asStack(2), "resistor sticky resin"));
            load(buses, obtain(ChemicalHelper.get(TagPrefix.dust, GTMaterials.Coal, 1), "resistor coal dust"));
            load(buses, obtain(ChemicalHelper.get(TagPrefix.wireFine, GTMaterials.Copper, 2), "resistor fine wire"));
        }
        private void loadCircuit() {
            List<ItemBusPartMachine> buses = processorInputs();
            load(buses, obtain(new ItemStack(GTItems.BASIC_CIRCUIT_BOARD.get()), "basic circuit board"));
            load(buses, obtain(ChemicalHelper.get(TagPrefix.plate, GTMaterials.Steel, 1), "circuit steel plate"));
            load(buses, take(GTItems.VACUUM_TUBE.get(), 2, "earned vacuum tubes"));
            load(buses, obtain(new ItemStack(GTItems.RESISTOR.get(), 2), "coal resistors"));
            load(buses, obtain(ChemicalHelper.get(TagPrefix.cableGtSingle, GTMaterials.RedAlloy, 3), "red alloy cables"));
        }
        private void assertLv() {
            h.assertTrue(s.count(lvCircuit()) == TARGET,
                    "The serial LV stage must earn exactly " + TARGET + " circuits, stock " + s.count(lvCircuit()));
            GTCEu.LOGGER.info("CampaignHeat produced {} LV circuits after crafting its first LV heat hatch", TARGET);
        }
        private void installMvHatch() {
            place(processorHeat(), mvHatch, Direction.UP);
        }

        private void mvHot() {
            h.assertTrue(processor().isFormed() && heatHatch(processorHeat()).getTier() == MV,
                    "Waiting for the real MV input hatch to form");
            var bank = bank(processor());
            h.assertTrue(bank.getTemperature() >= 773 && bank.getTemperature() <= 873
                            && bank.getHeatStored() > 0, "Waiting for a safe charged MV hatch");
        }

        private void loadMvCircuit() {
            List<ItemBusPartMachine> buses = processorInputs();
            load(buses, obtain(new ItemStack(GTItems.GOOD_CIRCUIT_BOARD.get()), "good circuit board"));
            load(buses, obtain(ChemicalHelper.get(TagPrefix.plate, GTMaterials.Steel, 1), "MV steel plate"));
            load(buses, obtain(new ItemStack(GTItems.ELECTRONIC_CIRCUIT_LV.get(), 3), "earned LV circuits"));
            load(buses, obtain(new ItemStack(GTItems.DIODE.get(), 2), "diodes"));
            load(buses, obtain(ChemicalHelper.get(TagPrefix.wireGtSingle, GTMaterials.Copper, 2), "MV copper wires"));
        }
        private void assertMv() {
            h.assertTrue(s.count(mvCircuit()) == 1,
                    "The MV batch must leave exactly one MV circuit, stock " + s.count(mvCircuit()));
            h.assertTrue(s.count(lvCircuit()) == lvAtMvHatch - 4,
                    "The MV hatch and circuit must consume one and three earned LV circuits respectively");
            GTCEu.LOGGER.info("CampaignHeat produced the first MV circuit from its crafted MV heat hatch");
        }
        // Real machines, ports, item I/O and diagnostics.
        private HeatElectronicProcessorMachine processor() {
            return CoalTestRig.machine(h, pCell(1, 1, 2), HeatElectronicProcessorMachine.class, "processor");
        }
        private HeatChemicalReactorMachine chem() {
            return CoalTestRig.machine(h, REACTOR, HeatChemicalReactorMachine.class, "reactor");
        }
        private LavaCombustorMachine source(BlockPos pos) {
            return CoalTestRig.machine(h, pos, LavaCombustorMachine.class, "lead source");
        }
        private HeatHatchMachine heatHatch(BlockPos pos) {
            return CoalTestRig.machine(h, pos, HeatHatchMachine.class, "heat hatch");
        }
        private ItemBusPartMachine itemBus(BlockPos pos) { return CoalTestRig.itemBus(h, pos); }
        private FluidHatchPartMachine fluidHatch(BlockPos pos) { return CoalTestRig.fluidHatch(h, pos); }
        private ItemBusPartMachine processorInLv() { return itemBus(pCell(0, 1, 2)); }
        private ItemBusPartMachine processorInUlv() { return itemBus(pCell(3, 1, 2)); }
        private ItemBusPartMachine processorOut() { return itemBus(pCell(2, 1, 2)); }
        private ItemBusPartMachine reactorIn() { return itemBus(rCell(2, 1, 2)); }
        private ItemBusPartMachine reactorIn2() { return itemBus(rCell(2, 1, 1)); }
        private ItemBusPartMachine reactorOut() { return itemBus(rCell(0, 1, 2)); }
        private List<ItemBusPartMachine> reactorInputs() { return List.of(reactorIn(), reactorIn2()); }
        private List<ItemBusPartMachine> processorInputs() { return List.of(processorInLv(), processorInUlv()); }
        private void load(List<ItemBusPartMachine> buses, ItemStack stack) {
            ItemStack rest = stack.copy();
            for (ItemBusPartMachine bus : buses) {
                var inventory = bus.getInventory();
                for (int slot = 0; slot < inventory.getSlots() && !rest.isEmpty(); slot++) {
                    rest = inventory.insertItem(slot, rest, false);
                }
            }
            h.assertTrue(rest.isEmpty(), "The input buses rejected " + stack + ", remainder " + rest + "; " + diag());
        }
        private ItemStack craft(ItemStack wanted, String label) {
            return craft(id(wanted.getItem()), label);
        }
        private ItemStack craft(String id, String label) {
            ItemStack stack = s.make(id, 1);
            h.assertTrue(stack != null && stack.getCount() == 1, "Cannot craft " + label + ", got " + stack);
            return stack;
        }
        private ItemStack obtain(ItemStack wanted, String label) {
            String id = id(wanted.getItem());
            int count = wanted.getCount();
            ItemStack stack = s.count(id) >= count ? s.take(id, count) : s.make(id, count);
            h.assertTrue(stack != null && stack.getCount() == count && stack.is(wanted.getItem()),
                    "Cannot obtain " + count + " x " + label + " (" + id + "), got " + stack);
            return stack;
        }
        /** Withdraws a required earned product; this stage never manufactures vacuum tubes. */
        private ItemStack take(Item item, int count, String label) {
            String stackId = id(item);
            ItemStack stack = s.take(stackId, count);
            h.assertTrue(stack != null && stack.getCount() == count && stack.is(item),
                    "The bank must hold " + count + " x " + label + " (" + stackId + "), got " + stack);
            return stack;
        }
        private void place(BlockPos pos, ItemStack stack, Direction facing) {
            h.assertTrue(stack != null && !stack.isEmpty(), "Missing crafted part at " + pos);
            Block block = Block.byItem(stack.getItem());
            h.assertTrue(block != Blocks.AIR, stack + " is not a placeable block");
            h.setBlock(pos, CoalTestRig.facing(block, facing));
        }
        private static HeatBank bank(WorkableMultiblockMachine machine) {
            return ((IHeatConsumer) machine).getHeatBank();
        }
        private String diag() {
            StringBuilder text = new StringBuilder();
            for (WorkableMultiblockMachine machine : List.of(processor(), chem())) {
                HeatBank bank = bank(machine);
                var logic = machine.getRecipeLogic();
                if (text.length() > 0) text.append("; ");
                text.append(machine.isFormed() ? "formed" : "INVALID").append(" err=")
                        .append(machine.getMultiblockState().error).append(" HU=").append(bank.getHeatStored())
                        .append(" T=").append(bank.getTemperature()).append(' ').append(logic.getStatus()).append(' ')
                        .append(logic.getProgress()).append('/').append(logic.getDuration());
            }
            return text.toString();
        }
        private String lvCircuit() { return id(GTItems.ELECTRONIC_CIRCUIT_LV.get()); }
        private String mvCircuit() { return id(GTItems.ELECTRONIC_CIRCUIT_MV.get()); }
        private String id(Item item) {
            ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
            h.assertTrue(key != null, "Unregistered campaign item " + item);
            return key.toString();
        }
    }
    /** Sequence helper; every wait is bounded so a stuck stage reports instead of burning the timeout. */
    private static final class Steps {
        private final GameTestHelper h;
        private final GameTestSequence q;
        private Steps(GameTestSequence q, GameTestHelper h) { this.q = q; this.h = h; }
        private void exec(Runnable step) {
            // Vanilla records a failed action but continues its queue within that same tick.
            // Waiting for the next tick preserves the first failure and its item/heat diagnostics.
            q.thenExecute(step).thenIdle(1);
        }
        private void waitFor(String label, Runnable check) {
            long[] start = new long[1];
            String[] timeout = new String[1];
            q.thenExecute(() -> start[0] = h.getTick());
            q.thenWaitUntil(() -> {
                try {
                    check.run();
                } catch (net.minecraft.gametest.framework.GameTestAssertException pending) {
                    if (h.getTick() - start[0] < 12000) throw pending;
                    timeout[0] = pending.getMessage();
                }
            });
            exec(() -> h.assertTrue(timeout[0] == null, label + ": " + timeout[0]));
        }
    }
}
