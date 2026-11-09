package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.feature.multiblock.IMufflerMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.IndustrialCombustorMachine;
import dev.stellarquantum.steam.IndustrialCombustorProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/**
 * Regression acceptance of the six shipped industrial-combustor production blueprints.
 *
 * <p>Each test loads its real NBT through the structure manager; no shell is rebuilt or corrected
 * on the test side. The historical defects were an unqualified controller id (loaded as air) and
 * wrong muffler ids, so a formed controller of the exact shipped id inside the actual 5x6x3 or
 * 9x3x3 template bounds, with its real port and muffler counts, is the anchor. Native pattern,
 * registered id and real ports are accepted; solid/fluid working behaviour is covered by the
 * programmatic tests.</p>
 */
@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IndustrialCombustorBlueprintTest {

    /** Shipped large-combustor template bounds: 5 wide, 6 tall, 3 deep. */
    private static final BlockPos LARGE_SIZE = new BlockPos(5, 6, 3);
    /** Shipped fuel-engine template bounds: 9 wide, 3 tall, 3 deep. */
    private static final BlockPos COMBUSTION_SIZE = new BlockPos(9, 3, 3);

    @GameTest(template = "large_bronze_combustor", timeoutTicks = 400)
    public static void largeBronzeBlueprintForms(GameTestHelper helper) { assertBlueprint(helper, IndustrialCombustorProfile.BRONZE); }

    @GameTest(template = "large_steel_combustor", timeoutTicks = 400)
    public static void largeSteelBlueprintForms(GameTestHelper helper) { assertBlueprint(helper, IndustrialCombustorProfile.STEEL); }

    @GameTest(template = "large_titanium_combustor", timeoutTicks = 400)
    public static void largeTitaniumBlueprintForms(GameTestHelper helper) { assertBlueprint(helper, IndustrialCombustorProfile.TITANIUM); }

    @GameTest(template = "large_tungstensteel_combustor", timeoutTicks = 400)
    public static void largeTungstensteelBlueprintForms(GameTestHelper helper) { assertBlueprint(helper, IndustrialCombustorProfile.TUNGSTENSTEEL); }

    @GameTest(template = "combustion_combustor", timeoutTicks = 400)
    public static void combustionBlueprintForms(GameTestHelper helper) { assertBlueprint(helper, IndustrialCombustorProfile.COMBUSTION); }

    @GameTest(template = "extreme_combustion_combustor", timeoutTicks = 400)
    public static void extremeCombustionBlueprintForms(GameTestHelper helper) { assertBlueprint(helper, IndustrialCombustorProfile.EXTREME_COMBUSTION); }

    /**
     * Scans the real template bounds, waits for the native pattern and checks the shipped
     * controller id, size and attached ports.
     */
    private static void assertBlueprint(GameTestHelper helper, IndustrialCombustorProfile profile) {
        var definition = IndustrialCombustorTestRig.definition(helper, profile);
        ResourceLocation blueprintId = definition.getId();
        BlockPos expectedSize = profile.fuelEngine() ? COMBUSTION_SIZE : LARGE_SIZE;
        BlockPos size = CoalTestRig.templateSize(helper, blueprintId.getPath());
        helper.assertTrue(size.equals(expectedSize),
                "The shipped " + blueprintId + " blueprint must stay " + expectedSize.getX() + "x" +
                        expectedSize.getY() + "x" + expectedSize.getZ() + ", found " + size.getX() + "x" +
                        size.getY() + "x" + size.getZ());
        IndustrialCombustorMachine[] found = new IndustrialCombustorMachine[1];
        helper.startSequence()
                .thenWaitUntil(() -> {
                    found[0] = CoalTestRig.findMachine(helper, IndustrialCombustorMachine.class, size);
                    helper.assertTrue(found[0] != null && found[0].isFormed(),
                            "The shipped " + blueprintId + " blueprint must place and form its controller; " +
                                    IndustrialCombustorTestRig.describe(found[0]));
                })
                .thenExecute(() -> {
                    var machine = found[0];
                    helper.assertTrue(machine.getDefinition() == definition &&
                                    machine.getProfile() == profile,
                            "The blueprint must be the registered " + profile + " controller with its own " +
                                    "profile, found definition=" + machine.getDefinition() + " profile=" +
                                    machine.getProfile());
                    helper.assertTrue(machine.checkPatternWithLock(),
                            "The shipped " + blueprintId + " blueprint must match the production pattern; " +
                                    IndustrialCombustorTestRig.describe(machine));
                    int controllers = 0;
                    for (int y = 1; y <= size.getY(); y++)
                        for (int z = 0; z < size.getZ(); z++)
                            for (int x = 0; x < size.getX(); x++)
                                if (MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(
                                        new BlockPos(x, y, z))) instanceof IndustrialCombustorMachine combustor &&
                                        combustor.getDefinition() != null &&
                                        blueprintId.equals(combustor.getDefinition().getId()))
                                    controllers++;
                    helper.assertTrue(controllers == 1,
                            "The actual template bounds must hold exactly one " + blueprintId +
                                    " controller, found " + controllers + "; " +
                                    IndustrialCombustorTestRig.describe(machine));
                    int heat = 0, fluids = 0, items = 0, mufflers = 0;
                    for (var part : machine.getParts()) {
                        if (part instanceof HeatHatchMachine hatch && hatch.isExport) heat++;
                        else if (part instanceof FluidHatchPartMachine hatch &&
                                hatch.tank.getHandlerIO().support(IO.IN)) fluids++;
                        else if (part instanceof ItemBusPartMachine bus &&
                                bus.getInventory().getHandlerIO().support(IO.IN)) items++;
                        else if (part instanceof IMufflerMachine) mufflers++;
                    }
                    // Shipped layout: large = 4 heat + 1 fluid + 1 item; engine = 5 heat + 1 fluid
                    // + 5 mufflers.
                    int expectedHeat = profile.fuelEngine() ? 5 : 4;
                    int expectedItems = profile.fuelEngine() ? 0 : 1;
                    int expectedMufflers = profile.fuelEngine() ? 5 : 0;
                    helper.assertTrue(heat == expectedHeat && fluids == 1 && items == expectedItems &&
                                    mufflers == expectedMufflers,
                            "The shipped " + blueprintId + " blueprint must attach " + expectedHeat +
                                    " heat outputs, one fluid input, " + expectedItems + " item input(s) and " +
                                    expectedMufflers + " muffler(s); found heat=" + heat + " fluids=" + fluids +
                                    " items=" + items + " mufflers=" + mufflers + "; " +
                                    IndustrialCombustorTestRig.describe(machine));
                })
                .thenSucceed();
    }
}
