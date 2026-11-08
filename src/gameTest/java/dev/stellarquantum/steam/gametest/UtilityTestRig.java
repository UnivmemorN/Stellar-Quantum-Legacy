package dev.stellarquantum.steam.gametest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.SteamHatchPartMachine;
import dev.stellarquantum.steam.LargeFluidTankMachine;
import dev.stellarquantum.steam.ScalableStorageMachine;
import dev.stellarquantum.steam.SteamSolarBoilerMachine;
import dev.stellarquantum.steam.SteamUtilities;
import dev.stellarquantum.steam.SteamWaterPumpMachine;
import dev.stellarquantum.steam.StorageUpgrades;
import dev.stellarquantum.steam.UtilityBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

/**
 * Shared builders for the utility multiblock tests. Structures are built relative to a fixed
 * {@link #BASE} so the same 17x18x17 empty template can host min, intermediate and max sizes.
 */
final class UtilityTestRig {
    static final BlockPos BASE = new BlockPos(8, 1, 1);

    private UtilityTestRig() {}

    static BlockPos base() {
        return BASE;
    }

    static void set(GameTestHelper helper, BlockPos relative, BlockState state) {
        helper.getLevel().setBlock(helper.absolutePos(relative), state, 2);
    }

    static void air(GameTestHelper helper, BlockPos relative) {
        set(helper, relative, Blocks.AIR.defaultBlockState());
    }

    static BlockState facing(BlockState state, Direction front) {
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING) ?
                state.setValue(BlockStateProperties.HORIZONTAL_FACING, front) : state;
    }

    static SteamSolarBoilerMachine solar(GameTestHelper helper) {
        return machine(helper, BASE, SteamSolarBoilerMachine.class, "solar boiler");
    }

    static LargeFluidTankMachine tank(GameTestHelper helper) {
        return machine(helper, BASE, LargeFluidTankMachine.class, "large fluid tank");
    }

    static LargeFluidTankMachine tank(GameTestHelper helper, BlockPos controller) {
        return machine(helper, controller, LargeFluidTankMachine.class, "large fluid tank");
    }

    static SteamWaterPumpMachine pump(GameTestHelper helper) {
        return machine(helper, new BlockPos(2, 4, 1), SteamWaterPumpMachine.class, "steam water pump");
    }

    static ScalableStorageMachine storage(GameTestHelper helper) {
        return machine(helper, new BlockPos(1, 2, 0), ScalableStorageMachine.class, "scalable storage");
    }

    static FluidHatchPartMachine fluidHatch(GameTestHelper helper, BlockPos relative) {
        return machine(helper, relative, FluidHatchPartMachine.class, "fluid hatch");
    }

    static SteamHatchPartMachine steamHatch(GameTestHelper helper, BlockPos relative) {
        return machine(helper, relative, SteamHatchPartMachine.class, "steam hatch");
    }

    static ItemBusPartMachine itemBus(GameTestHelper helper, BlockPos relative) {
        return machine(helper, relative, ItemBusPartMachine.class, "item bus");
    }

    static <T> T machine(GameTestHelper helper, BlockPos relative, Class<T> type, String name) {
        var machine = MetaMachine.getMachine(helper.getLevel(), helper.absolutePos(relative));
        helper.assertTrue(type.isInstance(machine),
                "Expected " + name + " at " + relative + ", found " + machine);
        return type.cast(machine);
    }

    static int fill(GameTestHelper helper, FluidHatchPartMachine hatch, int amount) {
        return hatch.tank.fill(new FluidStack(Fluids.WATER, amount), FluidAction.EXECUTE);
    }

    static int fillSteam(GameTestHelper helper, SteamHatchPartMachine hatch, int amount) {
        return hatch.tank.fill(new FluidStack(
                com.gregtechceu.gtceu.common.data.GTMaterials.Steam.getFluid(), amount),
                FluidAction.EXECUTE);
    }

    static void buildSolar(GameTestHelper helper, Direction front, int length, int width,
                           boolean withHatches) {
        int center = length / 2;
        Direction left = front.getCounterClockWise();
        Direction back = front.getOpposite();
        for (int depth = 0; depth < width; depth++) {
            for (int lateral = -center; lateral <= center; lateral++) {
                BlockPos relative = BASE.relative(left, lateral).relative(back, depth);
                boolean frame = depth == 0 || depth == width - 1 || lateral == -center ||
                        lateral == center;
                BlockState state;
                if (depth == 0 && lateral == 0) {
                    state = facing(SteamUtilities.STEAM_SOLAR_BOILER.getBlock().defaultBlockState(), front);
                } else if (frame) {
                    if (withHatches && depth == 0 && lateral == -1) {
                        state = facing(GTMachines.FLUID_IMPORT_HATCH[0].getBlock().defaultBlockState(), front);
                    } else if (withHatches && depth == 0 && lateral == 1) {
                        state = facing(GTMachines.FLUID_EXPORT_HATCH[0].getBlock().defaultBlockState(), front);
                    } else {
                        state = GTBlocks.MACHINE_CASING_ULV.get().defaultBlockState();
                    }
                } else {
                    state = UtilityBlocks.SOLAR_COLLECTOR.get().defaultBlockState();
                }
                set(helper, relative, state);
            }
        }
    }

    static void buildTank(GameTestHelper helper, Direction front, int length, int width, int height,
                          boolean withHatches) {
        int center = length / 2;
        Direction left = front.getCounterClockWise();
        Direction back = front.getOpposite();
        int hatchDepth = width / 2;
        for (int vertical = 0; vertical < height; vertical++) {
            for (int depth = 0; depth < width; depth++) {
                for (int lateral = -center; lateral <= center; lateral++) {
                    BlockPos relative = BASE.relative(left, lateral).relative(back, depth)
                            .relative(Direction.UP, vertical);
                    int boundaries = 0;
                    if (depth == 0 || depth == width - 1) boundaries++;
                    if (vertical == 0 || vertical == height - 1) boundaries++;
                    if (lateral == -center || lateral == center) boundaries++;
                    if (depth == 0 && vertical == 0 && lateral == 0) {
                        set(helper, relative,
                                facing(SteamUtilities.LARGE_FLUID_TANK.getBlock().defaultBlockState(), front));
                    } else if (withHatches && depth == 0 && vertical == 1 && lateral == 0) {
                        set(helper, relative,
                                facing(GTMachines.FLUID_IMPORT_HATCH[0].getBlock().defaultBlockState(), front));
                    } else if (withHatches && depth == hatchDepth && vertical == height - 1 &&
                            lateral == 0) {
                        set(helper, relative,
                                facing(GTMachines.FLUID_EXPORT_HATCH[0].getBlock().defaultBlockState(), front));
                    } else if (boundaries >= 1) {
                        set(helper, relative, UtilityBlocks.TANK_WALL.get().defaultBlockState());
                    } else {
                        air(helper, relative);
                    }
                }
            }
        }
    }

    static void clear(GameTestHelper helper) {
        for (int y = 0; y < 18; y++) {
            for (int z = 0; z < 17; z++) {
                for (int x = 0; x < 17; x++) {
                    air(helper, new BlockPos(x, y, z));
                }
            }
        }
    }

    static ItemStack taggedDiamond(int count, int rank) {
        ItemStack stack = new ItemStack(net.minecraft.world.item.Items.DIAMOND, count);
        stack.getOrCreateTag().putInt("rank", rank);
        return stack;
    }

    static ItemStack upgrade(int tier) {
        return switch (tier) {
            case 1 -> new ItemStack(StorageUpgrades.STORAGE_UPGRADE_TIER_1.get());
            case 2 -> new ItemStack(StorageUpgrades.STORAGE_UPGRADE_TIER_2.get());
            default -> new ItemStack(StorageUpgrades.STORAGE_UPGRADE_TIER_3.get());
        };
    }
}
