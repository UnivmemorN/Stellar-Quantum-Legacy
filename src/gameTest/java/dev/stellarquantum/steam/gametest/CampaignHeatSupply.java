package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.CopperHeatPipeBlock;
import dev.stellarquantum.steam.CopperHeatPipes;
import dev.stellarquantum.steam.LavaCombustorMachine;
import dev.stellarquantum.steam.ThermalMachines;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.util.List;

/**
 * Paid ordinary lead lava heat supplement for the campaign heat stage.
 *
 * <p>The fixture places one ordinary lead lava source east of the primary source and joins the
 * two sources with two real single copper heat pipes. The primary source sits two blocks below
 * the heat input hatch, so the pipe above it is the only route into that hatch. Both machines
 * remain ordinary physical blocks; only their normal fuel tanks are filled, and no heat or
 * temperature value is written by this fixture.</p>
 */
final class CampaignHeatSupply {
    private static final int LAVA_CHARGE = 8000;
    private CampaignHeatSupply() {}

    static void install(CampaignStock s, BlockPos primary) {
        BlockPos secondary = primary.east();
        ItemStack source = s.make("stellar_quantum_steam:lava_combustor_lead", 1);
        ItemStack pipes = s.make("stellar_quantum_steam:copper_heat_conductor_single", 2);
        place(s, secondary, source);
        place(s, primary.above(), pipes.split(1));
        place(s, secondary.above(), pipes);
        FluidStack lava = s.takeFluid("minecraft:lava", LAVA_CHARGE);
        int filled = partner(s, primary).fuelTank.fillInternal(lava, FluidAction.EXECUTE);
        s.h.assertTrue(filled == LAVA_CHARGE, "Paid ordinary lead heat source accepted " + filled + " mB");
    }

    static LavaCombustorMachine partner(CampaignStock s, BlockPos primary) {
        return ordinaryLead(s, primary.east());
    }

    static void assertWarm(CampaignStock s, BlockPos primary, int minimum) {
        for (BlockPos pos : List.of(primary, primary.east())) {
            var heat = ordinaryLead(s, pos).getHeatContainer();
            s.h.assertTrue(heat.getTemperature() >= minimum && heat.getHeatStored() > 0,
                    "Waiting for ordinary lead source at " + pos + " to preheat to " + minimum
                            + " K, currently " + heat.getTemperature() + " K / " + heat.getHeatStored() + " HU");
        }
    }

    /** Retire both paid sources and the pipe pair before installing the MV batch heater. */
    static void remove(CampaignStock s, BlockPos primary) {
        for (BlockPos pos : List.of(primary, primary.east())) {
            LavaCombustorMachine machine = ordinaryLead(s, pos);
            s.putFluid(machine.fuelTank.drainInternal(Integer.MAX_VALUE, FluidAction.EXECUTE));
            Block pipe = CopperHeatPipes.get(false, 1);
            s.h.assertTrue(s.h.getBlockState(pos.above()).is(pipe), "Missing paid copper pipe at " + pos.above());
            s.h.setBlock(pos.above(), Blocks.AIR);
            s.put(new ItemStack(pipe));
            s.h.setBlock(pos, Blocks.AIR);
            s.put(ThermalMachines.LAVA_COMBUSTOR[0].asStack());
        }
    }

    private static LavaCombustorMachine ordinaryLead(CampaignStock s, BlockPos pos) {
        s.h.assertTrue(s.h.getBlockState(pos).is(ThermalMachines.LAVA_COMBUSTOR[0].getBlock()),
                "Expected the ordinary lead lava source at " + pos);
        return CoalTestRig.machine(s.h, pos, LavaCombustorMachine.class, "ordinary lead lava source");
    }

    private static void place(CampaignStock s, BlockPos pos, ItemStack stack) {
        GameTestHelper h = s.h;
        Block block = Block.byItem(stack.getItem());
        h.assertTrue(stack.getCount() == 1 && block != Blocks.AIR
                        && !(h.getBlockState(pos).getBlock() instanceof CopperHeatPipeBlock)
                        && MetaMachine.getMachine(h.getLevel(), h.absolutePos(pos)) == null,
                "Cannot place paid " + stack + " at " + pos);
        h.setBlock(pos, block);
    }
}
