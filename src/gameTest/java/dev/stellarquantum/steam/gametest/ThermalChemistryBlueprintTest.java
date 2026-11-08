package dev.stellarquantum.steam.gametest;

import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.PrimitiveCombustorProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.items.IItemHandlerModifiable;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Formation coverage of the shipped production blueprints: the five new structure resources are
 * the sole template source and are used here verbatim (no duplicate test NBT, no programmatic
 * layout). The controller and its fuel bus are discovered by scanning the template, so this test
 * also proves the production blueprint's own orientation and part placement.
 */
@GameTestHolder(dev.stellarquantum.steam.GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ThermalChemistryBlueprintTest {

    /**
     * Production template bounds. The four combustor NBTs are 3x5x3 and the reactor NBT is
     * 3x3x3; a scan must never leave them because the GameTest framework parks other tests
     * immediately next to each structure.
     */
    private static final int COMBUSTOR_MAX_X = 2;
    /** The 3x5x3 template, plus the one-block GameTest placement offset on Y. */
    private static final int COMBUSTOR_MAX_Y = 5;
    private static final int COMBUSTOR_MAX_Z = 2;
    private static final int REACTOR_MAX_X = 2;
    /** The 3x3x3 template, plus the one-block GameTest placement offset on Y. */
    private static final int REACTOR_MAX_Y = 3;
    private static final int REACTOR_MAX_Z = 2;

    @GameTest(template = "low_pressure_solid_combustor", timeoutTicks = 400)
    public static void lowPressureSolidBlueprintFormsAndBurns(GameTestHelper helper) {
        assertSolidBlueprint(helper, PrimitiveCombustorProfile.LOW_PRESSURE_SOLID);
    }

    @GameTest(template = "high_pressure_solid_combustor", timeoutTicks = 400)
    public static void highPressureSolidBlueprintFormsAndBurns(GameTestHelper helper) {
        assertSolidBlueprint(helper, PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID);
    }

    @GameTest(template = "low_pressure_fluid_combustor", timeoutTicks = 300)
    public static void lowPressureFluidBlueprintForms(GameTestHelper helper) {
        assertFluidBlueprint(helper, PrimitiveCombustorProfile.LOW_PRESSURE_FLUID);
    }

    @GameTest(template = "high_pressure_fluid_combustor", timeoutTicks = 300)
    public static void highPressureFluidBlueprintForms(GameTestHelper helper) {
        assertFluidBlueprint(helper, PrimitiveCombustorProfile.HIGH_PRESSURE_FLUID);
    }

    private static void assertSolidBlueprint(GameTestHelper helper,
                                             PrimitiveCombustorProfile profile) {
        PrimitiveCombustorMachine[] found = new PrimitiveCombustorMachine[1];
        int expectedDuration = profile == PrimitiveCombustorProfile.HIGH_PRESSURE_SOLID ? 600 : 800;
        helper.startSequence()
                .thenWaitUntil(() -> {
                    found[0] = findMachine(helper, PrimitiveCombustorMachine.class,
                            COMBUSTOR_MAX_X, COMBUSTOR_MAX_Y, COMBUSTOR_MAX_Z);
                    helper.assertTrue(found[0] != null && found[0].isFormed(),
                            "The production " + profile + " blueprint must place and form its controller; " +
                                    describe(found[0]));
                })
                .thenExecute(() -> {
                    var combustor = found[0];
                    helper.assertTrue(combustor.getProfile() == profile,
                            "The production blueprint must use the " + profile + " profile, found " +
                                    combustor.getProfile());
                    helper.assertTrue(combustor.getHeatBank().getContainers().size() >= 1,
                            "The production blueprint must attach a real heat output hatch; " +
                                    PrimitiveThermalRig.describe(combustor));
                    IItemHandlerModifiable input = findItemInput(helper,
                            COMBUSTOR_MAX_X, COMBUSTOR_MAX_Y, COMBUSTOR_MAX_Z);
                    helper.assertTrue(input != null, "The solid production blueprint must include a fuel bus");
                    var remainder = input.insertItem(0, new ItemStack(Items.COAL), false);
                    helper.assertTrue(remainder.isEmpty(),
                            "The production blueprint fuel bus must accept the coal test fuel");
                })
                .thenWaitUntil(() -> helper.assertTrue(found[0].isBurning(),
                        "The production blueprint must ignite real coal; " +
                                PrimitiveThermalRig.describe(found[0])))
                .thenExecute(() -> {
                    var combustor = found[0];
                    helper.assertTrue(combustor.getBurnDuration() == expectedDuration,
                            "The production blueprint coal burn must be " + expectedDuration + " ticks; " +
                                    PrimitiveThermalRig.describe(combustor));
                    helper.assertTrue(combustor.getBurnProgress() >= 1 &&
                                    combustor.getBurnProgress() < expectedDuration,
                            "The production blueprint must expose live burn progress; " +
                                    PrimitiveThermalRig.describe(combustor));
                })
                .thenSucceed();
    }

    private static void assertFluidBlueprint(GameTestHelper helper,
                                             PrimitiveCombustorProfile profile) {
        PrimitiveCombustorMachine[] found = new PrimitiveCombustorMachine[1];
        helper.startSequence().thenWaitUntil(() -> {
            found[0] = findMachine(helper, PrimitiveCombustorMachine.class,
                    COMBUSTOR_MAX_X, COMBUSTOR_MAX_Y, COMBUSTOR_MAX_Z);
            helper.assertTrue(found[0] != null && found[0].isFormed(),
                    "The production " + profile + " blueprint must place and form its controller; " +
                            describe(found[0]));
        }).thenExecute(() -> {
            var combustor = found[0];
            helper.assertTrue(combustor.getProfile() == profile,
                    "The production blueprint must use the " + profile + " profile, found " +
                            combustor.getProfile());
            helper.assertTrue(combustor.getHeatBank().getContainers().size() >= 1,
                    "The production fluid blueprint must attach a real heat output hatch; " +
                            describe(combustor));
        }).thenSucceed();
    }

    private static String describe(PrimitiveCombustorMachine machine) {
        return machine == null ? "no controller found in the template" :
                PrimitiveThermalRig.describe(machine);
    }

    @GameTest(template = "heat_chemical_reactor", timeoutTicks = 300)
    public static void heatChemicalReactorBlueprintFormsWithItsRealHeatBank(GameTestHelper helper) {
        HeatChemicalReactorMachine[] found = new HeatChemicalReactorMachine[1];
        helper.startSequence().thenWaitUntil(() -> {
            found[0] = findMachine(helper, HeatChemicalReactorMachine.class,
                    REACTOR_MAX_X, REACTOR_MAX_Y, REACTOR_MAX_Z);
            helper.assertTrue(found[0] != null && found[0].isFormed(),
                    "The production reactor blueprint must form with its real heat input hatch");
        }).thenExecute(() -> {
            var reactor = found[0];
            helper.assertTrue(reactor.getHeatBank().getContainers().size() >= 1,
                    "The production reactor blueprint must attach at least one real heat input hatch");
            helper.assertTrue(reactor.getHeatCapacity() > 0,
                    "The production reactor blueprint must expose the real hatch capacity");
            helper.assertTrue(reactor.getTemperature() == 293 && reactor.getHeatStored() == 0,
                    "The shipped reactor blueprint must contain no HU/T fixture, found " +
                            reactor.getHeatStored() + " HU / " + reactor.getTemperature() + " K");
        }).thenSucceed();
    }

    private static <T> T findMachine(GameTestHelper helper, Class<T> type,
                                     int maxX, int maxY, int maxZ) {
        for (int y = 0; y <= maxY; y++) {
            for (int z = 0; z <= maxZ; z++) {
                for (int x = 0; x <= maxX; x++) {
                    var machine = com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(
                            helper.getLevel(), helper.absolutePos(new BlockPos(x, y, z)));
                    if (type.isInstance(machine)) return type.cast(machine);
                }
            }
        }
        return null;
    }

    private static IItemHandlerModifiable findItemInput(GameTestHelper helper,
                                                       int maxX, int maxY, int maxZ) {
        for (int y = 0; y <= maxY; y++) {
            for (int z = 0; z <= maxZ; z++) {
                for (int x = 0; x <= maxX; x++) {
                    var blockEntity = helper.getLevel().getBlockEntity(
                            helper.absolutePos(new BlockPos(x, y, z)));
                    if (blockEntity instanceof com.gregtechceu.gtceu.api.machine.IMachineBlockEntity holder) {
                        var machine = holder.getMetaMachine();
                        if (machine instanceof com.gregtechceu.gtceu.common.machine.multiblock.part
                                .ItemBusPartMachine bus) {
                            var inventory = bus.getInventory();
                            if (inventory.getHandlerIO().support(
                                    com.gregtechceu.gtceu.api.capability.recipe.IO.IN)) return inventory;
                        }
                    }
                }
            }
        }
        return null;
    }
}
