package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.CoalCombustorMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

public final class CampaignMvHeatSource {
    private CampaignMvHeatSource() {}

    public static void append(GameTestSequence q, CampaignStock s, BlockPos sourcePos, BlockPos hatchPos,
            Runnable installMvHatch) {
        var h = s.h;
        CoalCombustorMachine[] source = new CoalCombustorMachine[1];

        q.thenExecute(() -> {
            h.assertTrue(hatchPos.equals(sourcePos.above(2)), "hatch must be above source");
            Block oldHatch = h.getBlockState(hatchPos).getBlock();
            h.assertTrue(oldHatch.equals(ThermalMachines.LV_HEAT_INPUT_HATCH.getBlock()), "expected old LV hatch");
            h.assertTrue(MetaMachine.getMachine(h.getLevel(), h.absolutePos(hatchPos)) instanceof HeatHatchMachine,
                    "old LV hatch machine missing");
            Block oldSource = h.getBlockState(sourcePos).getBlock();
            h.assertTrue(oldSource.equals(ThermalMachines.LAVA_COMBUSTOR[0].getBlock()),
                    "the processor must be disconnecting its ordinary lead lava source");
            h.setBlock(hatchPos, Blocks.AIR);
            CampaignHeatSupply.remove(s, sourcePos);
            s.put(ThermalMachines.LV_HEAT_INPUT_HATCH.asStack());
        }).thenIdle(1);

        q.thenExecute(() -> {
            var controller = s.make("stellar_quantum_steam:coal_combustor_invar", 1);
            h.assertTrue(controller.is(ThermalMachines.COAL_COMBUSTOR[3].asStack().getItem()), "not the Invar controller");
            h.setBlock(hatchPos.below(), Block.byItem(controller.getItem()));
            var machine = MetaMachine.getMachine(h.getLevel(), h.absolutePos(hatchPos.below()));
            h.assertTrue(machine instanceof CoalCombustorMachine, "Invar coal combustor did not form");
            source[0] = (CoalCombustorMachine) machine;
            h.assertTrue(source[0].getHeatContainer().getTemperature() == 293, "fresh source must start at 293K");
            h.assertTrue(source[0].getHeatContainer().getHeatStored() == 0, "fresh source must hold 0 HU");
        }).thenIdle(1);

        q.thenExecute(() -> {
            var stick = s.make("minecraft:stick", 1);
            h.assertTrue(stick.is(Items.STICK), "fuel item is not a stick");
            h.assertTrue(source[0].importItems.insertItem(0, stick, false).isEmpty(), "stick fuel was rejected");
        }).thenIdle(1);

        q.thenWaitUntil(() -> h.assertTrue(source[0].isBurning(), "fuel never ignited"));
        q.thenWaitUntil(() -> h.assertTrue(!source[0].isBurning() && source[0].getFuelBurnTimeLeft() == 0
                && source[0].getHeatContainer().getTemperature() > 873, "burn never finished above 873K"));
        q.thenExecute(() -> h.assertTrue(source[0].getHeatContainer().getHeatStored() >= 36_000,
                "expected at least 36000 HU")).thenIdle(1);
        q.thenWaitUntil(() -> h.assertTrue(source[0].getHeatContainer().getTemperature() <= 873, "never cooled to 873K"));
        q.thenExecute(() -> {
            var heat = source[0].getHeatContainer();
            h.assertTrue(heat.getTemperature() >= 840 && heat.getTemperature() <= 873, "cooldown outside 840-873K");
            h.assertTrue(heat.getHeatStored() >= 36_000, "stored heat was lost while cooling");
            h.assertTrue(!source[0].isBurning(), "still burning after cooldown");
        }).thenIdle(1);

        q.thenExecute(() -> {
            installMvHatch.run();
            h.assertTrue(h.getBlockState(hatchPos).is(ThermalMachines.HEAT_INPUT_HATCH[2].getBlock()), "MV heat input hatch missing");
        }).thenIdle(1);
    }
}
