package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableFluidTank;
import com.gregtechceu.gtceu.api.machine.trait.NotifiableItemStackHandler;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import dev.stellarquantum.steam.BronzePressureMachines;
import dev.stellarquantum.steam.BronzeSteamEjectorMachine;
import dev.stellarquantum.steam.BronzeVacuumChamberMachine;
import dev.stellarquantum.steam.SteamItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.registries.ForgeRegistries;

import static com.gregtechceu.gtceu.api.data.tag.TagPrefix.rodLong;

/**
 * Real bronze pressure rig: crafted ejector/pipe/chamber with their native inventories and recipe
 * logic, plus a fixture-provided LV assembler. Every wait asserts until its condition holds.
 */
final class PressureLabFixture {

    private static final int GLUE_MB = 200, TUBE_TICKS = 400, LV_TICKS = 120;
    private static final int STEAM_TANK = 16_000, GLUE_STEAM = 9_600, TUBE_STEAM = 3_200;
    private static final int PUMP_STROKE = 160, PUMP_DEADLINE = 8_000;
    private static final double ATMOSPHERIC = 101_325.0D, PUMP_TARGET = 20_500.0D;
    private static final long LV_EU_BANK = 20_000L;
    private static final String GLUE_RECIPE = "vacuum_chamber/glue";
    private static final String TUBE_RECIPE = "vacuum_chamber/vacuum_tube";
    private static final String LV_RECIPE = "assembler/vacuum_tube_batch_copper";
    private static final BlockPos PUMP_POS = new BlockPos(2, 1, 2);
    private static final BlockPos PIPE_POS = new BlockPos(3, 1, 2);
    private static final BlockPos CHAMBER_POS = new BlockPos(4, 1, 2);
    private static final BlockPos LV_POS = new BlockPos(7, 1, 2);

    private final GameTestHelper h;
    private final CampaignStock stock;
    private final Item core = SteamItems.VACUUM_TUBE_COMPONENTS.get();
    private final Item tube = GTItems.VACUUM_TUBE.get();
    private final Item resin = GTItems.STICKY_RESIN.get();
    private final Item rod = ChemicalHelper.get(rodLong, GTMaterials.Iron).getItem();
    private final Item ring = ChemicalHelper.get(TagPrefix.ring, GTMaterials.Steel).getItem();
    private final Item wire = ChemicalHelper.get(TagPrefix.wireFine, GTMaterials.Copper).getItem();
    private BronzeSteamEjectorMachine pump;
    private BronzeVacuumChamberMachine chamber;
    private SimpleTieredMachine assembler;
    private int glueMade, pumpTicks, pumpSteam, pumpLeftover, tubeStart = -1, tubeMeasured;
    private int lvStart = -1, lvMeasured;
    private double prefinishPressure;
    private long lvEu;

    PressureLabFixture(GameTestHelper h, CampaignStock stock) {
        this.h = h;
        this.stock = stock;
    }

    void placeMachines() {
        h.assertTrue(h.getBlockState(PUMP_POS).isAir() && h.getBlockState(PIPE_POS).isAir()
                        && h.getBlockState(CHAMBER_POS).isAir() && h.getBlockState(PUMP_POS.west()).isAir(),
                "The rig needs empty pump/pipe/chamber blocks and an open WEST vent");
        pump = place(PressureLabContract.PUMP_ID, PUMP_POS, BronzePressureMachines.BRONZE_STEAM_EJECTOR,
                BronzeSteamEjectorMachine.class, "bronze steam ejector");
        pump.setFrontFacing(Direction.WEST);
        pump.setPressureFacing(Direction.EAST);
        h.assertTrue(pump.getFrontFacing() == Direction.WEST
                && pump.getPressureFacing() == Direction.EAST, "Ejector must vent WEST and connect EAST");
        place(PressureLabContract.PIPE_ID, PIPE_POS, BronzePressureMachines.BRONZE_PRESSURE_PIPE,
                MetaMachine.class, "bronze pressure pipe");
        chamber = place(PressureLabContract.CHAMBER_ID, CHAMBER_POS,
                BronzePressureMachines.BRONZE_VACUUM_CHAMBER, BronzeVacuumChamberMachine.class,
                "bronze vacuum chamber");
        chamber.setOutputFacing(Direction.SOUTH);
        chamber.setFrontFacing(Direction.NORTH);
        h.assertTrue(chamber.getFrontFacing() == Direction.NORTH
                && chamber.getVentingDirection() == Direction.SOUTH, "Chamber must face NORTH, vent SOUTH");
        h.assertTrue(h.getBlockState(CHAMBER_POS.west()).is(BronzePressureMachines
                .BRONZE_PRESSURE_PIPE.getBlock()) && h.getBlockState(CHAMBER_POS.south()).isAir(),
                "Crafted pipe WEST of the chamber, SOUTH vent clear");
        h.assertTrue(chamber.steamTank.getTankCapacity(0) == STEAM_TANK
                && pump.steamTank.getTankCapacity(0) == STEAM_TANK, "Both real tanks must hold 16000 mB");
        assertAtmospheric("placement");
    }

    void craftCores() {
        h.assertTrue(stock.count(PressureLabContract.GLASS_TUBE_ID) == 4,
                "CampaignGlass must leave four real glass tubes, found "
                        + stock.count(PressureLabContract.GLASS_TUBE_ID));
        ItemStack cores = stock.make(PressureLabContract.CORE_ID, 4);
        h.assertTrue(cores.getCount() == 4 && cores.is(core), "Four glass tubes must craft four cores");
        stock.put(cores);
        h.assertTrue(stock.count(PressureLabContract.CORE_ID) == 4
                && stock.count(PressureLabContract.GLASS_TUBE_ID) == 0, "Four cores, no glass tube");
    }

    void beginGlueBatch() {
        h.assertTrue(glueMade < 2, "Exactly two glue batches are allowed");
        assertAtmospheric("glue batch");
        fillSteam(chamber.steamTank);
        h.assertTrue(steamAmount(chamber.steamTank) == STEAM_TANK, "Glue batch needs a full steam tank");
        insert(chamber.importItems, 0, stock.take(idOf(resin), 4));
        if (itemCount(chamber.importItems, rod) == 0) insert(chamber.importItems, 1, stock.take(idOf(rod), 1));
        else h.assertTrue(itemCount(chamber.importItems, rod) == 1, "The catalyst rod must stay singleton");
        fillFromBank(chamber.importFluids, GTMaterials.Water.getFluid(1_000), "glue water");
    }

    /** Until the 200 mB output appears this assert throws, and the sequence retries next tick. */
    void waitGlue() {
        RecipeLogic logic = chamber.getRecipeLogic();
        int glue = fluidAmount(chamber.exportFluids, GTMaterials.Glue.getFluid());
        h.assertTrue(glue == GLUE_MB, "Waiting for the " + GLUE_RECIPE + " batch at progress "
                + logic.getProgress() + ", found " + glue + " mB");
        h.assertTrue(stock.fluidCount(PressureLabContract.GLUE_ID) == glueMade * GLUE_MB
                        && itemCount(chamber.importItems, rod) == 1
                        && fluidAmount(chamber.importFluids, GTMaterials.Water.getFluid()) == 0
                        && itemCount(chamber.importItems, resin) == 0,
                "Glue batch must keep the rod and consume resin/water");
        h.assertTrue(steamAmount(chamber.steamTank) == STEAM_TANK - GLUE_STEAM,
                "The 1200-tick glue batch must cost 9600 mB steam");
        FluidStack drained = chamber.exportFluids.drainInternal(GLUE_MB, FluidAction.EXECUTE);
        h.assertTrue(drained.getAmount() == GLUE_MB, "The chamber must drain 200 mB real glue");
        stock.putFluid(drained);
        glueMade++;
    }

    void loadVacuum() {
        ItemStack catalyst = chamber.importItems.extractItemInternal(1, 1, false);
        h.assertTrue(catalyst.is(rod) && catalyst.getCount() == 1, "The catalyst rod must be withdrawn");
        stock.put(catalyst);
        insert(chamber.importItems, 0, stock.take(PressureLabContract.CORE_ID, 1));
        insert(chamber.importItems, 1, stock.make(idOf(ring), 2));
        insert(chamber.importItems, 2, stock.take(idOf(wire), 4));
        fillFromBank(chamber.importFluids, GTMaterials.Glue.getFluid(GLUE_MB), "tube glue");
        fillSteam(chamber.steamTank);
        h.assertTrue(itemCount(chamber.importItems, core) == 1
                        && itemCount(chamber.importItems, ring) == 2
                        && itemCount(chamber.importItems, wire) == 4
                        && fluidAmount(chamber.importFluids, GTMaterials.Glue.getFluid()) == GLUE_MB
                        && stock.fluidCount(PressureLabContract.GLUE_ID) == GLUE_MB,
                "The atmospheric batch must hold one core, two rings, four wires and 200 mB glue");
        assertAtmospheric("vacuum batch load");
    }

    void assertAtmosphericInert() {
        RecipeLogic logic = chamber.getRecipeLogic();
        h.assertFalse(logic.isWorking(), "The 20 kPa recipe must not work at " + chamber.getPressurePa() + " Pa");
        h.assertTrue(logic.getProgress() == 0 && itemCount(chamber.exportItems, tube) == 0
                        && itemCount(chamber.importItems, core) == 1
                        && itemCount(chamber.importItems, ring) == 2
                        && itemCount(chamber.importItems, wire) == 4
                        && fluidAmount(chamber.importFluids, GTMaterials.Glue.getFluid()) == GLUE_MB,
                "Atmospheric pressure must not consume inputs, glue or produce a tube");
        assertAtmospheric("atmospheric rejection");
    }

    void preparePumpDown() {
        FluidStack glue = chamber.importFluids.drainInternal(GLUE_MB, FluidAction.EXECUTE);
        h.assertTrue(glue.getAmount() == GLUE_MB, "The tube glue must be withdrawn intact");
        stock.putFluid(glue);
        h.assertTrue(stock.fluidCount(PressureLabContract.GLUE_ID) == 2 * GLUE_MB
                && !chamber.getRecipeLogic().isWorking(), "Both glue batches must be banked before pumping");
        h.assertTrue(h.getBlockState(PIPE_POS).is(BronzePressureMachines
                .BRONZE_PRESSURE_PIPE.getBlock()), "Pumping must use the real crafted pipe");
        pumpTicks = 0;
        pumpSteam = fillSteam(pump.steamTank);
        h.assertTrue(steamAmount(pump.steamTank) == STEAM_TANK, "The ejector must start with a full tank");
    }

    void pumpDown() {
        h.assertTrue(++pumpTicks <= PUMP_DEADLINE, "Pump-down deadline at "
                + chamber.getPressurePa() + " Pa after " + pumpTicks + " ticks");
        h.assertFalse(chamber.getRecipeLogic().isWorking(), "The chamber must stay stopped while pumping");
        if (steamAmount(pump.steamTank) < PUMP_STROKE) pumpSteam += fillSteam(pump.steamTank);
        h.assertTrue(chamber.getPressurePa() < PUMP_TARGET, "Waiting for pressure below 20500 Pa, found "
                + chamber.getPressurePa() + " Pa after " + pumpTicks + " ticks");
    }

    void detachPipe() {
        prefinishPressure = chamber.getPressurePa();
        h.assertTrue(prefinishPressure < PUMP_TARGET, "Vacuum target not reached before detaching");
        h.setBlock(PIPE_POS, Blocks.AIR);
        h.assertTrue(h.getBlockState(PIPE_POS).isAir(), "The real pipe must be detached and left detached");
        FluidStack leftover = pump.steamTank.drainInternal(Integer.MAX_VALUE, FluidAction.EXECUTE);
        pumpLeftover = leftover.getAmount();
        stock.putFluid(leftover);
        h.assertTrue(steamAmount(pump.steamTank) == 0, "Draining the ejector must stop it pumping");
        int net = pumpSteam - pumpLeftover;
        h.assertTrue(net > 0 && net % PUMP_STROKE == 0, "Each stroke must cost 160 mB, measured " + net);
        fillFromBank(chamber.importFluids, GTMaterials.Glue.getFluid(GLUE_MB), "restored tube glue");
        h.assertTrue(fluidAmount(chamber.importFluids, GTMaterials.Glue.getFluid()) == GLUE_MB
                        && stock.fluidCount(PressureLabContract.GLUE_ID) == GLUE_MB,
                "Restoring 200 mB glue must leave one glue batch banked");
        h.assertTrue(chamber.getPressurePa() == prefinishPressure,
                "The sealed chamber must keep its pressure after detachment");
    }

    void waitTube() {
        RecipeLogic logic = chamber.getRecipeLogic();
        int progress = logic.getProgress();
        if (progress > 0 && tubeStart < 0) {
            assertRecipe(logic, TUBE_RECIPE, TUBE_TICKS);
            tubeStart = now() - progress;
            h.assertTrue(chamber.getPressurePa() == prefinishPressure
                            && itemCount(chamber.importItems, core) == 0
                            && itemCount(chamber.importItems, ring) == 0
                            && itemCount(chamber.importItems, wire) == 0
                            && fluidAmount(chamber.importFluids, GTMaterials.Glue.getFluid()) == 0,
                    "The tube batch must consume one core, two rings, four wires and 200 mB glue");
        }
        int tubes = itemCount(chamber.exportItems, tube);
        h.assertTrue(tubes >= 2, "Waiting for the 400-tick tube batch: progress=" + progress
                + " tubes=" + tubes + " pressure=" + chamber.getPressurePa() + " Pa");
        h.assertTrue(tubes == 2, "The vacuum batch must output exactly two tubes");
        tubeMeasured = workTicks(now() - tubeStart, TUBE_TICKS);
        h.assertTrue(h.getBlockState(PIPE_POS).isAir(), "The chamber must complete unconnected");
        h.assertTrue(steamAmount(chamber.steamTank) == STEAM_TANK - TUBE_STEAM,
                "The measured tube batch must cost 3200 mB steam");
        double expected = prefinishPressure * 1.2D;
        h.assertTrue(Math.abs(chamber.getPressurePa() - expected) <= 1.0D,
                "Completion must raise the sealed pressure 20% to " + expected + " Pa, found "
                        + chamber.getPressurePa());
        extractTubes(chamber.exportItems, 2);
        h.assertTrue(stock.count(PressureLabContract.VACUUM_TUBE_ID) == 2
                && itemCount(chamber.exportItems, tube) == 0, "The two real tubes must be banked");
    }

    void placeLvAssembler() {
        h.assertTrue(stock.count(PressureLabContract.VACUUM_TUBE_ID) == 2,
                "The LV comparison may start only after the two pressure tubes");
        h.assertTrue(h.getBlockState(LV_POS).isAir(), "The LV comparison needs air at " + LV_POS);
        h.setBlock(LV_POS, GTMachines.ASSEMBLER[GTValues.LV].getBlock());
        MetaMachine placed = MetaMachine.getMachine(h.getLevel(), h.absolutePos(LV_POS));
        h.assertTrue(placed instanceof SimpleTieredMachine, "Expected a real GTM LV assembler, found " + placed);
        assembler = (SimpleTieredMachine) placed;
        h.assertTrue(assembler.energyContainer.getInputVoltage() == 32, "The comparison must run at 32 V");
        lvEu += assembler.energyContainer.addEnergy(
                Math.min(LV_EU_BANK, assembler.energyContainer.getEnergyCapacity()));
        insert(assembler.importItems, 0, stock.take(PressureLabContract.CORE_ID, 1));
        insert(assembler.importItems, 1, stock.make(idOf(ring), 2));
        insert(assembler.importItems, 2, stock.take(idOf(wire), 4));
        FluidStack glue = stock.takeFluid(PressureLabContract.GLUE_ID, 100);
        h.assertTrue(glue.getAmount() == 100
                        && assembler.importFluids.fill(glue, FluidAction.EXECUTE) == 100
                        && stock.fluidCount(PressureLabContract.GLUE_ID) == 100,
                "The LV batch must load exactly 100 mB real glue and bank the other 100 mB");
    }

    void waitLv() {
        long room = assembler.energyContainer.getEnergyCapacity()
                - assembler.energyContainer.getEnergyStored();
        if (room > 0) {
            long supply = Math.min(room, LV_EU_BANK - lvEu);
            h.assertTrue(supply > 0, "The fixture's finite LV EU bank is exhausted");
            lvEu += assembler.energyContainer.addEnergy(supply);
        }
        RecipeLogic logic = assembler.getRecipeLogic();
        int progress = logic.getProgress();
        if (progress > 0 && lvStart < 0) {
            assertRecipe(logic, LV_RECIPE, LV_TICKS);
            lvStart = now() - progress;
            h.assertTrue(fluidAmount(assembler.importFluids, GTMaterials.Glue.getFluid()) == 0
                            && assembler.importItems.getStackInSlot(0).isEmpty()
                            && assembler.importItems.getStackInSlot(1).isEmpty()
                            && assembler.importItems.getStackInSlot(2).isEmpty(),
                    "The LV batch must consume one core, two rings, four wires and 100 mB glue");
        }
        int tubes = itemCount(assembler.exportItems, tube);
        h.assertTrue(tubes >= 4, "Waiting for the 120-tick LV batch: progress=" + progress
                + " tubes=" + tubes + " energy=" + assembler.energyContainer.getEnergyStored());
        h.assertTrue(tubes == 4, "The LV assembler must output exactly four tubes");
        lvMeasured = workTicks(now() - lvStart, LV_TICKS);
        extractTubes(assembler.exportItems, 4);
        long euUsed = lvEu - assembler.energyContainer.getEnergyStored();
        h.assertTrue(euUsed == 30L * LV_TICKS, "The LV batch must consume 3600 EU, found " + euUsed);
        h.assertTrue(stock.count(PressureLabContract.VACUUM_TUBE_ID) == 6
                        && fluidAmount(assembler.importFluids, GTMaterials.Glue.getFluid()) == 0,
                "The bank must hold six tubes and the LV glue must be consumed");
        double pressureGlue = (double) GLUE_MB / 2.0D;
        h.assertTrue(100.0D / 4.0D < pressureGlue && (double) lvMeasured / 4.0D
                        < (double) tubeMeasured / 2.0D,
                "The measured LV route must save both glue and time per tube");
        GTCEu.LOGGER.info("Pressure lab: pressure {} t / 200 mB for 2 tubes; LV {} t / 100 mB for 4",
                tubeMeasured, lvMeasured);
    }

    void verifyFinal() {
        h.assertTrue(stock.count(PressureLabContract.VACUUM_TUBE_ID) == 6
                        && stock.count(PressureLabContract.CORE_ID) == 2
                        && stock.fluidCount(PressureLabContract.GLUE_ID) == 100,
                "Final ledger must be six tubes, two spare cores and 100 mB glue");
        h.assertTrue(stock.count("minecraft:diamond") == 0
                        && stock.count(PressureLabContract.GLASS_TUBE_ID) == 0
                        && stock.count(idOf(rod)) >= 1 && glueMade == 2,
                "The mined diamond and glass tube must be spent, the rod returned, two batches made");
        h.assertTrue(h.getBlockState(PIPE_POS).isAir()
                        && h.getBlockState(PUMP_POS).is(BronzePressureMachines.BRONZE_STEAM_EJECTOR.getBlock())
                        && h.getBlockState(CHAMBER_POS).is(BronzePressureMachines.BRONZE_VACUUM_CHAMBER.getBlock()),
                "The real ejector and chamber must remain with the pipe detached");
        GTCEu.LOGGER.info("Pressure lab final: 6 tubes, 100 mB glue, 2 cores; pump {} ticks", pumpTicks);
    }

    private void assertRecipe(RecipeLogic logic, String path, int ticks) {
        GTRecipe recipe = logic.getLastRecipe();
        h.assertTrue(recipe != null && path.equals(recipe.getId().getPath()),
                "Expected active recipe " + path + ", found " + (recipe == null ? "null" : recipe.getId()));
        h.assertTrue(recipe.duration == ticks, path + " must take " + ticks + " ticks");
    }

    /** Only scheduling allowance: an output observed one server tick after production. */
    private int workTicks(int observed, int declared) {
        int ticks = observed == declared + 1 ? declared : observed;
        h.assertTrue(ticks == declared, "Expected exactly " + declared + " working ticks, observed " + observed);
        return ticks;
    }

    private int fillSteam(NotifiableFluidTank tank) {
        int space = tank.getTankCapacity(0) - tank.getFluidInTank(0).getAmount();
        if (space <= 0) return 0;
        int accepted = tank.fill(GTMaterials.Steam.getFluid(space), FluidAction.SIMULATE);
        h.assertTrue(accepted > 0, "The real steam tank accepted no simulated fill");
        FluidStack steam = stock.takeFluid(PressureLabContract.STEAM_ID, accepted);
        h.assertTrue(steam.getAmount() == accepted && tank.fill(steam, FluidAction.EXECUTE) == accepted,
                "The real steam tank rejected " + accepted + " mB from the bank");
        return accepted;
    }

    private void fillFromBank(NotifiableFluidTank tank, FluidStack wanted, String label) {
        ResourceLocation id = ForgeRegistries.FLUIDS.getKey(wanted.getFluid());
        h.assertTrue(id != null, "The " + label + " fluid is not registered");
        FluidStack taken = stock.takeFluid(id.toString(), wanted.getAmount());
        h.assertTrue(taken.getAmount() == wanted.getAmount()
                        && tank.fill(taken, FluidAction.EXECUTE) == wanted.getAmount(),
                "The " + label + " must accept " + wanted.getAmount() + " mB");
    }

    private void insert(NotifiableItemStackHandler handler, int slot, ItemStack stack) {
        h.assertTrue(handler.insertItem(slot, stack, false).isEmpty(),
                "The real item input slot " + slot + " rejected " + stack);
    }

    private void extractTubes(NotifiableItemStackHandler output, int expected) {
        int taken = 0;
        for (int slot = 0; slot < output.getSlots() && taken < expected; slot++) {
            ItemStack stack = output.getStackInSlot(slot);
            if (!stack.is(tube)) continue;
            ItemStack extracted = output.extractItem(slot, Math.min(stack.getCount(), expected - taken), false);
            taken += extracted.getCount();
            stock.put(extracted);
        }
        h.assertTrue(taken == expected, "The real output must yield exactly " + expected + " tubes");
    }

    private <T extends MetaMachine> T place(String id, BlockPos pos, MachineDefinition definition,
            Class<T> type, String label) {
        ItemStack stack = stock.make(id, 1);
        PressureLabContract.assertCraftedDefinition(h, stack, definition, label);
        h.assertTrue(stack.getItem() instanceof BlockItem, "The crafted " + label + " must be placeable");
        h.setBlock(pos, ((BlockItem) stack.getItem()).getBlock());
        stack.shrink(1);
        MetaMachine placed = MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos));
        h.assertTrue(type.isInstance(placed), "Expected the real " + label + " at " + pos);
        return type.cast(placed);
    }

    private void assertAtmospheric(String label) {
        h.assertTrue(Math.abs(chamber.getPressurePa() - ATMOSPHERIC) <= 5_000.0D,
                "The " + label + " must run at atmospheric pressure, found " + chamber.getPressurePa());
    }

    private int now() {
        return (int) h.getLevel().getGameTime();
    }

    private static int steamAmount(NotifiableFluidTank tank) {
        return fluidAmount(tank, GTMaterials.Steam.getFluid());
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

    private static String idOf(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null) throw new IllegalStateException("Unregistered fixture item " + item);
        return id.toString();
    }
}
