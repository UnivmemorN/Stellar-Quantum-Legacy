package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.tag.TagPrefix;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.primitive.PrimitiveWorkableMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.PrimitiveHatches;
import dev.stellarquantum.steam.SteamCeramics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class PrimitiveHatchTest {
    @GameTest(template = "primitive_hatch_transfer", timeoutTicks = 450)
    public static void movesItemsBetweenBarrelsThroughTheFormedKiln(GameTestHelper helper) {
        var inlet = new BlockPos(1, 3, 0);
        var outlet = new BlockPos(1, 3, 2);
        helper.setBlock(inlet, PrimitiveHatches.IMPORT_HATCH.getBlock().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        helper.setBlock(outlet, PrimitiveHatches.EXPORT_HATCH.getBlock().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP));
        helper.setBlock(inlet.above(), Blocks.BARREL);
        helper.setBlock(outlet.above(), Blocks.BARREL);
        var source = (BarrelBlockEntity) helper.getBlockEntity(inlet.above());
        var dest = (BarrelBlockEntity) helper.getBlockEntity(outlet.above());
        source.clearContent();
        dest.clearContent();
        var kiln = (PrimitiveWorkableMachine) MetaMachine.getMachine(helper.getLevel(),
                helper.absolutePos(new BlockPos(1, 2, 0)));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(kiln.isFormed(), "Waiting for the kiln with two primitive hatches"))
                .thenExecute(() -> {
                    source.setItem(0, SteamCeramics.UNBURNED_CERAMIC_TILES.asStack());
                    source.setItem(1, ChemicalHelper.get(TagPrefix.dustTiny, GTMaterials.QuartzSand));
                })
                .thenWaitUntil(() -> helper.assertTrue(source.isEmpty() && !kiln.importItems.isEmpty(),
                        "The input hatch must pull both ingredients from its adjacent barrel"))
                .thenExecute(() -> {
                    var fluid = helper.getBlockEntity(inlet).getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP)
                            .orElseThrow(() -> new AssertionError("Missing fluid inlet capability"));
                    helper.assertTrue(fluid.fill(new FluidStack(Fluids.LAVA, 1), FluidAction.EXECUTE) == 1,
                            "The input hatch must accept lava for the controller");
                })
                .thenWaitUntil(() -> helper.assertTrue(dest.getItem(0).is(SteamCeramics.BURNED_CERAMIC_TILES.get())
                        && dest.getItem(0).getCount() == 1, "The export hatch must deliver one fired tile, got " +
                        dest.getItem(0) + "; formed=" + kiln.isFormed() +
                        "; status=" + kiln.getRecipeLogic().getStatus() +
                        "; progress=" + kiln.getRecipeLogic().getProgress()))
                .thenExecute(() -> helper.setBlock(new BlockPos(0, 1, 0), Blocks.AIR))
                .thenWaitUntil(() -> helper.assertFalse(kiln.isFormed(), "Removing a wall must disconnect the hatches"))
                .thenExecute(() -> source.setItem(0, SteamCeramics.UNBURNED_CERAMIC_TILES.asStack()))
                .thenIdle(20)
                .thenExecute(() -> helper.assertTrue(source.getItem(0).getCount() == 1 && kiln.importItems.isEmpty(),
                        "An unformed kiln cannot pull from its neighbor"))
                .thenSucceed();
    }
}
