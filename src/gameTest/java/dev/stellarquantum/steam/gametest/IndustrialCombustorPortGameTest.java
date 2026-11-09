package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMufflerMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.ingredient.FluidIngredient;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.data.GTRecipeTypes;
import dev.stellarquantum.steam.IndustrialCombustorMachine;
import dev.stellarquantum.steam.IndustrialCombustorProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Targeted regressions for the two port fixes that the broad suites did not pin:
 *
 * <ul>
 *     <li>The 1.9 {@code changeHeat} integer average over the real output hatches: every hatch
 *     receives {@code generated / count} once, so two hatches split equally and a saturated hatch
 *     loses its own share without any redistribution.</li>
 *     <li>The first registered engine muffler gates paid progress only: an obstructed idle engine
 *     still prepays exactly one real source batch, then freezes that paid burn and cools without
 *     recharging until the gate opens. Later mufflers never gate, and snow is passable like 1.9.</li>
 * </ul>
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialCombustorPortGameTest {

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void twoHeatHatchesShareTheIntegerAverageAndASaturatedHatchLosesItsShare(
            GameTestHelper helper) {
        IndustrialCombustorProfile profile = IndustrialCombustorProfile.BRONZE;
        BlockPos controller = new BlockPos(4, 3, 4);
        var rig = IndustrialCombustorTestRig.buildLarge(helper, profile, controller,
                List.of(IndustrialCombustorTestRig.LARGE_HEAT,
                        IndustrialCombustorTestRig.LARGE_HEAT_BACK),
                List.of(IndustrialCombustorTestRig.LARGE_FLUID_A),
                List.of(IndustrialCombustorTestRig.LARGE_ITEM_A));
        int expected = IndustrialCombustorTestRig.expectedHeatPerTick(profile, 100);
        int share = expected / 2;
        long[] beforeA = new long[1];
        long[] beforeB = new long[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed(),
                        "Waiting for the two-hatch bronze shell; " + rig.describe()))
                .thenExecute(() -> {
                    helper.assertTrue(rig.machine().getHazardStrengthPerOperation() == 0.01F,
                            "BRONZE must expose its source 0.01 pollution strength; " + rig.describe());
                    rig.loadItem(0, new ItemStack(Items.COAL, 3));
                })
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0,
                        "Waiting for the real coal ignition; " + rig.describe()))
                .thenExecute(() -> {
                    beforeA[0] = rig.heat(0).getHeatStored();
                    beforeB[0] = rig.heat(1).getHeatStored();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    long deltaA = rig.heat(0).getHeatStored() - beforeA[0];
                    long deltaB = rig.heat(1).getHeatStored() - beforeB[0];
                    helper.assertTrue(rig.machine().lastTickHeat() == expected,
                            "The controller must report the nominal generated " + expected +
                                    " HU/t even when it is shared; " + rig.describe());
                    helper.assertTrue(deltaA == share && deltaB == share,
                            "Each of two real hatches must receive the integer share " + share +
                                    " HU/t, found " + deltaA + " and " + deltaB + "; " + rig.describe());
                    // Explicit, labelled fixture: fill the second real hatch to capacity.
                    long space = rig.heat(1).getHeatCapacity() - rig.heat(1).getHeatStored();
                    helper.assertTrue(space > 0,
                            "The second hatch must start with free capacity; " + rig.describe());
                    rig.heat(1).changeHeat(space);
                    helper.assertTrue(rig.heat(1).getHeatStored() == rig.heat(1).getHeatCapacity(),
                            "The labelled saturation fixture must be at capacity; " + rig.describe());
                    beforeA[0] = rig.heat(0).getHeatStored();
                    beforeB[0] = rig.heat(1).getHeatStored();
                })
                .thenIdle(1)
                .thenExecute(() -> {
                    long deltaA = rig.heat(0).getHeatStored() - beforeA[0];
                    long deltaB = rig.heat(1).getHeatStored() - beforeB[0];
                    helper.assertTrue(rig.machine().lastTickHeat() == expected,
                            "The nominal readout must not shrink when a hatch is saturated; " +
                                    rig.describe());
                    helper.assertTrue(deltaA == share,
                            "A saturated neighbour must not redirect HU: the free hatch keeps only " +
                                    share + " HU/t, found " + deltaA + "; " + rig.describe());
                    helper.assertTrue(deltaB == 0,
                            "The saturated hatch must lose its whole share, found " + deltaB +
                                    "; " + rig.describe());
                })
                .thenSucceed();
    }

    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 500)
    public static void blockedFirstMufflerPausesProgressAndCoolsWithoutRechargingFuel(
            GameTestHelper helper) {
        IndustrialCombustorProfile profile = IndustrialCombustorProfile.COMBUSTION;
        BlockPos controller = new BlockPos(10, 3, 10);
        var rig = IndustrialCombustorTestRig.buildCombustion(helper, profile, controller,
                List.of(IndustrialCombustorTestRig.COMBUSTION_HEAT),
                List.of(IndustrialCombustorTestRig.COMBUSTION_FLUID_A),
                IndustrialCombustorTestRig.COMBUSTION_MUFFLERS, null);
        // Real native fuel: cetane-boosted diesel is the pinned 2 mB / 45 ticks / 32 EU/t
        // combustion-generator row, so |EU/t| * duration / 8 / 2 plus the x1.2 runtime boost makes
        // one prepaid 200 mB source batch exactly 108 paid engine ticks.
        CetaneFuel cetane = cetaneFuel(helper);
        int room = IndustrialCombustorTestRig.ROOM_TEMPERATURE;
        int charge = cetane.amount() * IndustrialCombustorMachine.FLUID_DRAIN_MULTIPLIER;
        int duration = IndustrialCombustorTestRig.expectedCombustionFuelDuration(profile,
                new IndustrialCombustorTestRig.Fuel(cetane.recipe(), cetane.stack().copy()));
        int stock = charge * 3;
        int paidFuel = stock - charge;
        helper.assertTrue(Math.abs(cetane.recipe().getOutputEUt().getTotalEU()) == 32 &&
                        cetane.recipe().duration == 45 && cetane.amount() == 2 &&
                        duration == 108 && charge == 200 && stock == 600,
                "The pinned 2 mB / 45 t / 32 EU/t cetane row must give 108 paid ticks per 200 mB " +
                        "batch and 600 mB for three, found " + duration + " t / " + charge + " mB");

        BlockPos[] first = new BlockPos[1];
        BlockPos[] other = new BlockPos[1];
        EngineSample[] last = new EngineSample[1];

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().isFormed() &&
                                rig.machine().isPartsReady() && rig.machine().getMufflerHatches().size() == 5,
                        "Waiting for the five-muffler engine; " + rig.describe()))
                .thenExecute(() -> {
                    IndustrialCombustorMachine machine = rig.machine();
                    helper.assertTrue(machine.getHazardStrengthPerOperation() == 0.02F,
                            "COMBUSTION must keep its 0.02 hazard; " + rig.describe());
                    IMufflerMachine firstMuffler = machine.getMufflerHatches().get(0);
                    first[0] = mufflerFront(firstMuffler);
                    other[0] = mufflerFront(machine.getMufflerHatches().get(1));
                    // before any fuel exists
                    helper.getLevel().setBlockAndUpdate(first[0], Blocks.STONE.defaultBlockState());
                    helper.assertTrue(helper.getLevel().getBlockState(first[0]).is(Blocks.STONE),
                            "The real block in front of the first muffler must be the placed stone; " +
                                    rig.describe());
                    helper.assertTrue(!firstMuffler.isFrontFaceFree(),
                            "The first muffler must see its own front face as blocked by that stone; " +
                                    rig.describe());
                })
                .thenIdle(48)
                .thenExecute(() -> {
                    EngineSample s = sample(rig);
                    helper.assertTrue(s.obstructed() && s.heat() == 0 && s.remaining() == 0 &&
                                    s.fuel() == 0 && s.storedHeat() == 0L && s.temperature() == room,
                            "48 idle ticks with a real stone must not ignite or charge; " + s + " " + rig.describe());
                    helper.assertTrue(rig.fillFluid(0,
                                    IndustrialCombustorTestRig.withAmount(cetane.stack(), stock)) == stock,
                            "The real cetane tank must take three source batches; " + rig.describe());
                })
                // The audited 1.9 gate pauses paid progress only; the idle ignition still prepays one batch.
                .thenWaitUntil(() -> helper.assertTrue(rig.fluidAmount(0) == paidFuel,
                        "The idle ignition must prepay one " + charge + " mB batch; " + rig.describe()))
                .thenExecute(() -> {
                    EngineSample s = sample(rig);
                    helper.assertTrue(s.obstructed() && s.duration() == duration && s.progress() == 1 &&
                                    s.remaining() == duration && s.heat() == 0 && s.fuel() == paidFuel,
                            "A blocked prepayment must latch the real " + duration + "-tick burn at " +
                                    "progress 1 with no heat; " + s + " " + rig.describe());
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    EngineSample s = sample(rig);
                    helper.assertTrue(s.duration() == duration && s.progress() == 1 &&
                                    s.remaining() == duration && s.heat() == 0 && s.fuel() == paidFuel,
                            "Blocked ticks must hold the paid burn frozen; " + s + " " + rig.describe());
                    helper.getLevel().setBlockAndUpdate(first[0], Blocks.AIR.defaultBlockState());
                })
                // The muffler face and the controller gate are independent 20-tick caches.
                .thenWaitUntil(() -> {
                    IndustrialCombustorMachine machine = rig.machine();
                    helper.assertTrue(machine.lastTickHeat() > 0 &&
                                    machine.remainingFuelTicks() < duration,
                            "Waiting for both 20-tick samplers to resume; " + rig.describe());
                })
                .thenExecute(() -> {
                    EngineSample s = sample(rig);
                    helper.assertTrue(s.duration() == duration && s.progress() > 1 &&
                                    s.remaining() > 0 && s.remaining() < duration && s.heat() > 0 &&
                                    s.storedHeat() > 0L && s.fuel() == paidFuel,
                            "Freeing the gate must resume the same " + duration + "-tick burn with " +
                                    "real HU and " + paidFuel + " mB left; " + s + " " + rig.describe());
                    last[0] = s;
                    helper.getLevel().setBlockAndUpdate(first[0], Blocks.STONE.defaultBlockState());
                })
                .thenWaitUntil(() -> {
                    IndustrialCombustorMachine machine = rig.machine();
                    helper.assertTrue(machine.isMufflerObstructed() && machine.lastTickHeat() == 0,
                            "Waiting for the reblocked gate to stop the burn; " + rig.describe());
                })
                .thenExecute(() -> {
                    EngineSample s = sample(rig);
                    helper.assertTrue(s.progress() >= last[0].progress() &&
                                    s.remaining() <= last[0].remaining() && s.remaining() > 0 &&
                                    s.fuel() == paidFuel,
                            "The reblocked gate must stop the same paid burn, not restart it; " + s + " " + rig.describe());
                    last[0] = s;
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    EngineSample s = sample(rig);
                    int elapsed = elapsedTicks(s.gameTime(), last[0].gameTime());
                    int ceiling = Math.max(room, last[0].temperature() - elapsed);
                    helper.assertTrue(s.duration() == duration && s.progress() == last[0].progress() &&
                                    s.remaining() == last[0].remaining() && s.heat() == 0 &&
                                    s.storedHeat() == last[0].storedHeat() && s.fuel() == paidFuel,
                            "The closed gate must hold the same burn frozen over " + elapsed +
                                    " tick(s); " + s + " " + rig.describe());
                    // The paid phase left the engine warm: a closed gate cools, never warms.
                    helper.assertTrue(s.temperature() <= ceiling && s.temperature() >= room,
                            "The closed gate must cool from " + last[0].temperature() + " K over " +
                                    elapsed + " tick(s) to at most " + ceiling + " K, found " +
                                    s.temperature() + " K; " + rig.describe());
                    last[0] = s;
                    helper.getLevel().setBlockAndUpdate(first[0], Blocks.AIR.defaultBlockState());
                    helper.getLevel().setBlockAndUpdate(other[0], Blocks.STONE.defaultBlockState());
                })
                .thenWaitUntil(() -> {
                    IndustrialCombustorMachine machine = rig.machine();
                    helper.assertTrue(!machine.isMufflerObstructed() && machine.lastTickHeat() > 0 &&
                                    machine.remainingFuelTicks() < last[0].remaining(),
                            "Waiting for the freed first gate to resume; " + rig.describe());
                })
                .thenExecute(() -> {
                    EngineSample s = sample(rig);
                    helper.assertTrue(s.progress() > last[0].progress() && s.remaining() > 0 &&
                                    s.remaining() < last[0].remaining() && s.heat() > 0 &&
                                    s.storedHeat() > last[0].storedHeat() && s.fuel() == paidFuel,
                            "Only the first real muffler may gate: a stone elsewhere must not stop " +
                                    "the burn; " + s + " " + rig.describe());
                    last[0] = s;
                    helper.getLevel().setBlockAndUpdate(other[0], Blocks.AIR.defaultBlockState());
                    // 1.9 snow is passable and an active engine breaks the layer.
                    helper.getLevel().setBlockAndUpdate(first[0], Blocks.SNOW.defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertTrue(helper.getLevel()
                                .getBlockState(first[0]).isAir() &&
                                rig.machine().lastTickHeat() > 0,
                        "Waiting for the active engine to break the snow layer; " + rig.describe()))
                .thenExecute(() -> {
                    EngineSample s = sample(rig);
                    helper.assertTrue(!s.obstructed() && s.progress() > last[0].progress() &&
                                    s.remaining() < last[0].remaining() && s.fuel() == paidFuel,
                            "A snow layer must stay passable like 1.9; " + s + " " + rig.describe());
                })
                .thenSucceed();
    }

    /**
     * A real heat-port-less engine: the source pattern chains casing or output hatch without a
     * minimum, so every {@code O} cell may stay plain casing and the shell must still form and
     * burn. The paid-energy gate therefore must never require an attached heat hatch.
     */
    @GameTest(template = IndustrialCombustorTestRig.TEMPLATE, timeoutTicks = 400)
    public static void heatPortLessEngineStillFormsAndBurnsAfterPartReattachment(GameTestHelper helper) {
        IndustrialCombustorProfile profile = IndustrialCombustorProfile.COMBUSTION;
        BlockPos controller = new BlockPos(10, 3, 10);
        var rig = IndustrialCombustorTestRig.buildCombustion(helper, profile, controller,
                List.of(), List.of(IndustrialCombustorTestRig.COMBUSTION_FLUID_A),
                IndustrialCombustorTestRig.COMBUSTION_MUFFLERS, null);
        CetaneFuel cetane = cetaneFuel(helper);
        int expectedCharge = cetane.amount() * IndustrialCombustorMachine.FLUID_DRAIN_MULTIPLIER;
        int duration = IndustrialCombustorTestRig.expectedCombustionFuelDuration(profile,
                new IndustrialCombustorTestRig.Fuel(cetane.recipe(), cetane.stack().copy()));

        helper.startSequence()
                .thenWaitUntil(() -> {
                    var machine = rig.machine();
                    helper.assertTrue(machine.isFormed() && machine.isPartsReady() &&
                                    !machine.hasHeatOutput(),
                            "Waiting for the heat-port-less engine to legitimately form and reattach " +
                                    "its real parts; " + rig.describe());
                })
                // The real muffler front and the controller sample on separate 20-tick clocks:
                // let the initially-empty muffler clock observe the open face before loading fuel.
                .thenIdle(45)
                .thenExecute(() -> helper.assertTrue(rig.fillFluid(0,
                                IndustrialCombustorTestRig.withAmount(cetane.stack(), expectedCharge)) ==
                                expectedCharge,
                        "The heat-port-less engine must take exactly one real source burn; " +
                                rig.describe()))
                .thenWaitUntil(() -> helper.assertTrue(rig.machine().remainingFuelTicks() > 0,
                        "The heat-port-less engine must still ignite real fuel; " + rig.describe()))
                .thenIdle(1)
                .thenExecute(() -> {
                    IndustrialCombustorMachine machine = rig.machine();
                    helper.assertTrue(machine.getBurnDuration() == duration,
                            "The heat-port-less engine must keep the real " + duration +
                                    "-tick cetane burn, found " + machine.getBurnDuration() + "; " +
                                    rig.describe());
                    helper.assertTrue(machine.lastTickHeat() ==
                                    IndustrialCombustorTestRig.expectedHeatPerTick(profile, 100),
                            "A heat-port-less engine must keep the nominal HU/t readout without a " +
                                    "store to deliver it to; " + rig.describe());
                    helper.assertTrue(machine.currentTemperature() ==
                                    IndustrialCombustorTestRig.ROOM_TEMPERATURE,
                            "A heat-port-less engine must not invent a temperature; " + rig.describe());
                    helper.assertTrue(rig.fluidAmount(0) == 0,
                            "The heat-port-less engine must charge exactly one source burn; " +
                                    rig.describe());
                })
                .thenSucceed();
    }

    /** The absolute world block in front of a real muffler part. */
    private static BlockPos mufflerFront(IMufflerMachine muffler) {
        var part = muffler.self();
        return part.getPos().relative(part.getFrontFacing());
    }

    /** Mechanics live in real level ticks, so progress deltas are always paired with this. */
    private static int elapsedTicks(long now, long since) {
        return (int) Math.max(0L, now - since);
    }

    /**
     * One live observation of the real engine: burn, fuel stock, stored HU, temperature and the
     * first-muffler gate at a game tick. Never assembled from expected values.
     */
    private record EngineSample(int duration, int progress, int remaining, int heat, boolean obstructed,
                                int fuel, long storedHeat, int temperature, long gameTime) {}

    private static EngineSample sample(IndustrialCombustorTestRig.Rig rig) {
        IndustrialCombustorMachine machine = rig.machine();
        return new EngineSample(machine.getBurnDuration(), machine.getBurnProgress(),
                machine.remainingFuelTicks(), machine.lastTickHeat(), machine.isMufflerObstructed(),
                rig.fluidAmount(0), rig.heat(0).getHeatStored(), machine.currentTemperature(),
                rig.helper().getLevel().getGameTime());
    }

    /** Pinned native cetane-boosted diesel row of the real combustion-generator fuel map. */
    private record CetaneFuel(FluidStack stack, GTRecipe recipe, int amount) {}

    private static CetaneFuel cetaneFuel(GameTestHelper helper) {
        FluidStack stack = GTMaterials.CetaneBoostedDiesel.getFluid(1000);
        GTRecipe recipe = IndustrialCombustorMachine.findFuelRecipe(
                GTRecipeTypes.COMBUSTION_GENERATOR_FUELS, stack);
        helper.assertTrue(recipe != null,
                "The loaded combustion-generator map must contain the real cetane-boosted diesel fuel");
        var contents = recipe.getInputContents(FluidRecipeCapability.CAP);
        helper.assertTrue(!contents.isEmpty() && contents.get(0).content instanceof FluidIngredient,
                "Cetane-boosted diesel must have a real fluid ingredient");
        int amount = ((FluidIngredient) contents.get(0).content).getStacks()[0].getAmount();
        return new CetaneFuel(stack, recipe, amount);
    }
}
