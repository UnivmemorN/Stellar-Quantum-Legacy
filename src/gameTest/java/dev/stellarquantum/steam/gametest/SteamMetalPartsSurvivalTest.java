package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.item.IntCircuitBehaviour;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.items.IItemHandler;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamMetalPartsSurvivalTest {
    @GameTest(template = "metal_workshop", timeoutTicks = 600)
    public static void lathesAndBendsRealPartsForTheUlvPiston(GameTestHelper helper) {
        // Leave two blocks between the 9-wide lathe and the 7-wide bender, inside the 24x4x5 fixture.
        var lathe = place(helper, "steam_lathe", new BlockPos(1, 1, 1), 4);
        var bender = place(helper, "steam_bender", new BlockPos(12, 1, 1), 5);
        var iron = GTMaterials.WroughtIron;
        var rod = ChemicalHelper.get(TagPrefix.rod, iron);
        var plate = ChemicalHelper.get(TagPrefix.plate, iron);
        var circuit = IntCircuitBehaviour.stack(1);

        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(lathe.controller.isFormed() && bender.controller.isFormed(),
                        "Waiting for both published blueprints to form in the workshop"))
                .thenExecute(() -> {
                    for (Station station : new Station[]{lathe, bender}) {
                        helper.assertTrue(station.steam.tank.fill(GTMaterials.Steam.getFluid(32000), FluidAction.EXECUTE) == 32000,
                                "Steam hatch must accept the test supply");
                    }
                    helper.assertTrue(lathe.input.insertItem(0, ChemicalHelper.get(TagPrefix.ingot, iron, 2), false).isEmpty(),
                            "Lathe must accept two wrought iron ingots");
                    helper.assertTrue(bender.input.insertItem(0, ChemicalHelper.get(TagPrefix.ingot, iron, 3), false).isEmpty(),
                            "Bender must accept three wrought iron ingots");
                    helper.assertTrue(bender.input.insertItem(1, circuit.copy(), false).isEmpty(), "Bender must accept circuit 1");
                })
                .thenWaitUntil(() -> helper.assertTrue(productSlot(lathe.output, rod, 2) >= 0 && productSlot(bender.output, plate, 3) >= 0,
                        "Waiting for two machine-made rods and three machine-made plates"))
                .thenExecute(() -> {
                    var rods = lathe.output.extractItem(productSlot(lathe.output, rod, 2), 2, false);
                    var plates = bender.output.extractItem(productSlot(bender.output, plate, 3), 3, false);
                    var pipe = ChemicalHelper.get(TagPrefix.pipeTinyFluid, GTMaterials.Bronze);
                    var gear = ChemicalHelper.get(TagPrefix.gearSmall, iron);
                    var grid = SteamCraftingTest.grid();
                    SteamCraftingTest.fill(grid, plates.split(1), plates.split(1), plates.split(1),
                            pipe, rods.split(1), rods.split(1), pipe, SteamItems.ULV_ELECTRIC_MOTOR.asStack(), gear);
                    SteamCraftingTest.assertCraft(helper, grid, "ulv_electric_piston", "ulv_electric_piston");
                    helper.assertTrue(ItemStack.matches(bender.input.getStackInSlot(1), circuit), "The bender must retain its circuit");
                }).thenSucceed();
    }

    private static Station place(GameTestHelper helper, String name, BlockPos relativeOrigin, int controllerX) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(relativeOrigin);
        var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, name);
        var template = level.getServer().getStructureManager().getOrCreate(id);
        helper.assertTrue(template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.random, 3),
                "Failed to place the published " + name + " blueprint");
        // All four parts face north on the second layer of each published structure.
        var controller = (SteamParallelMultiblockMachine) MetaMachine.getMachine(level, origin.offset(controllerX, 1, 0));
        var steam = (FluidHatchPartMachine) MetaMachine.getMachine(level, origin.offset(0, 1, 0));
        var input = (ItemBusPartMachine) MetaMachine.getMachine(level, origin.offset(1, 1, 0));
        var output = (ItemBusPartMachine) MetaMachine.getMachine(level, origin.offset(2, 1, 0));
        return new Station(controller, steam, input.getInventory(), output.getInventory());
    }

    private static int productSlot(IItemHandler inventory, ItemStack product, int requiredCount) {
        for (int i = 0; i < inventory.getSlots(); i++) {
            var stack = inventory.getStackInSlot(i);
            if (stack.is(product.getItem()) && stack.getCount() >= requiredCount) return i;
        }
        return -1;
    }

    private record Station(SteamParallelMultiblockMachine controller, FluidHatchPartMachine steam,
                           IItemHandler input, IItemHandler output) {}
}
