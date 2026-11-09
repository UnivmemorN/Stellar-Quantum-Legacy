package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.GTCEu;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;

final class CampaignBlastStone {
    private static final BlockPos KILN = new BlockPos(44, 4, 18);
    private static final int STONE_COUNT = 9;
    private static final int FUEL_COUNT = 3;

    static void append(GameTestSequence q, CampaignStock s) {
        FurnaceBlockEntity[] furnace = {null};
        long[] start = {0};

        q.thenExecute(() -> {
            start[0] = s.h.getLevel().getGameTime();
            s.take("minecraft:furnace", 1);
            s.h.setBlock(KILN, Blocks.FURNACE.defaultBlockState());

            BlockEntity be = s.h.getBlockEntity(KILN);
            s.h.assertTrue(be instanceof FurnaceBlockEntity, "Expected furnace at " + KILN);
            furnace[0] = (FurnaceBlockEntity) be;

            ItemStack cobble = s.take("minecraft:cobblestone", STONE_COUNT);
            ItemStack coal = s.take("minecraft:coal", FUEL_COUNT);
            furnace[0].setItem(0, cobble);
            furnace[0].setItem(1, coal);
        });
        q.thenIdle(1);

        q.thenWaitUntil(() -> s.h.assertTrue(
                furnace[0].getItem(2).is(Items.STONE) && furnace[0].getItem(2).getCount() == STONE_COUNT,
                "Expected nine stone"));

        q.thenExecute(() -> {
            ItemStack stone = furnace[0].removeItem(2, STONE_COUNT);
            s.h.assertTrue(stone.is(Items.STONE) && stone.getCount() == STONE_COUNT,
                    "Expected exact nine stone");
            furnace[0].setItem(0, stone);
        });
        q.thenIdle(1);

        q.thenWaitUntil(() -> s.h.assertTrue(
                furnace[0].getItem(2).is(Items.SMOOTH_STONE) && furnace[0].getItem(2).getCount() == STONE_COUNT,
                "Expected nine smooth stone"));

        q.thenExecute(() -> {
            ItemStack smooth = furnace[0].removeItem(2, STONE_COUNT);
            s.h.assertTrue(smooth.is(Items.SMOOTH_STONE) && smooth.getCount() == STONE_COUNT,
                    "Expected exact nine smooth stone");
            s.put(smooth);
            s.h.assertTrue(furnace[0].getItem(0).isEmpty(), "Furnace input not empty");
            s.h.assertTrue(furnace[0].getItem(2).isEmpty(), "Furnace output not empty");

            ItemStack leftover = furnace[0].getItem(1);
            int spent = FUEL_COUNT - leftover.getCount();
            if (!leftover.isEmpty()) {
                s.put(furnace[0].removeItem(1, leftover.getCount()));
            }
            long last = s.h.getLevel().getGameTime();
            GTCEu.LOGGER.info(
                    "CampaignBlastStone: 18 operations (9 stone + 9 smooth stone), game time {}..{}, coal spent {}",
                    start[0], last, spent);
        });
    }
}
