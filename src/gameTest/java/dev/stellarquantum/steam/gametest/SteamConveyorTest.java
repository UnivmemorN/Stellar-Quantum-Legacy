package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.cover.ConveyorCover;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.item.CoverPlaceBehavior;
import com.gregtechceu.gtceu.common.machine.storage.BufferMachine;
import dev.stellarquantum.steam.GTSteamModern;
import dev.stellarquantum.steam.SteamItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(GTSteamModern.MOD_ID)
@PrefixGameTestTemplate(false)
public class SteamConveyorTest {
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void exportsEightItemsPerSecond(GameTestHelper helper) {
        var sourcePos = new BlockPos(0, 1, 0);
        var targetPos = sourcePos.above();
        helper.setBlock(sourcePos, GTMachines.BUFFER[GTValues.LV].getBlock());
        helper.setBlock(targetPos, Blocks.BARREL);
        var source = (BufferMachine) MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(sourcePos));
        var target = (BarrelBlockEntity) helper.getBlockEntity(targetPos);
        var module = SteamItems.ULV_CONVEYOR_MODULE.asStack();
        var id = ResourceLocation.fromNamespaceAndPath(GTSteamModern.MOD_ID, "conveyor.ulv");
        var definition = GTRegistries.COVERS.get(id);
        helper.assertTrue(definition != null && CoverPlaceBehavior.isCoverBehaviorItem(module, null,
                cover -> cover == definition), "Module must place the registered ULV conveyor");
        var covers = source.getCoverContainer();
        helper.assertTrue(covers.placeCoverOnSide(Direction.UP, module, definition, null),
                "ULV conveyor must attach to an item buffer");
        var conveyor = (ConveyorCover) covers.getCoverAtSide(Direction.UP);
        helper.assertTrue(conveyor.tier == GTValues.ULV && conveyor.maxItemTransferRate == 8,
                "Expected ULV cover with an 8 items/s limit");
        source.getInventory().setStackInSlot(0, new ItemStack(Items.FLINT, 25));
        long[] secondBatchTime = new long[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(target.getItem(0).getCount() == 8, "Waiting for first eight"))
                .thenWaitUntil(() -> helper.assertTrue(target.getItem(0).getCount() == 16, "Waiting for next eight"))
                .thenExecute(() -> secondBatchTime[0] = helper.getLevel().getGameTime())
                .thenWaitUntil(() -> helper.assertTrue(target.getItem(0).getCount() == 24, "Waiting for third eight"))
                .thenExecute(() -> helper.assertTrue(helper.getLevel().getGameTime() - secondBatchTime[0] == 20,
                        "Full transfer windows must span 20 ticks"))
                .thenWaitUntil(() -> helper.assertTrue(target.getItem(0).is(Items.FLINT)
                        && target.getItem(0).getCount() == 25 && source.getInventory().getStackInSlot(0).isEmpty(),
                        "Final partial transfer must preserve all items"))
                .thenSucceed();
    }
}
