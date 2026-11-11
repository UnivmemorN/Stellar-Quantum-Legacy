package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.GTCEu;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.ElectricHeaterMachine;
import dev.stellarquantum.steam.ThermalMachines;
import dev.stellarquantum.steam.CopperHeatPipes;
import dev.stellarquantum.steam.heat.HeatContainer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;

final class HeatDiagnosticsFixture {

    private static final int PIPE_ARMS_TIMEOUT_TICKS = 20 * 45;

    private static int pipeArmsStage;
    private static int pipeArmsTicks;
    private static int cutStage;
    private static ItemStack wireCutterStack;

    private HeatDiagnosticsFixture() {}

    static BlockPos hatch(BlockPos center) {
        return center.north(2).east(2);
    }

    static BlockPos heater(BlockPos center) {
        return center.north(2).west(2);
    }

    static BlockPos pipe(BlockPos center) {
        return center.north(4);
    }

    static void place(ServerLevel level, BlockPos center) {
        level.setBlockAndUpdate(hatch(center),
                ThermalMachines.HEAT_INPUT_HATCH[GTValues.LV].getBlock().defaultBlockState());
        level.setBlockAndUpdate(heater(center),
                ThermalMachines.ELECTRIC_HEATER[GTValues.LV].getBlock().defaultBlockState());
        level.setBlockAndUpdate(pipe(center).west(),
                CopperHeatPipes.get(false, 2).defaultBlockState());
        level.setBlockAndUpdate(pipe(center),
                CopperHeatPipes.get(true, 2).defaultBlockState());

        HeatContainer heat = heat(level, center);
        heat.changeHeat(2048);
        heat.setTemperature(500);

        ElectricHeaterMachine heater = (ElectricHeaterMachine) MetaMachine.getMachine(level, heater(center));
        heater.energyContainer.changeEnergy(64);
        heater.getHeatContainer().setTemperature(673);
    }

    static void tick(ServerLevel level, BlockPos center) {
        HeatContainer h = heat(level, center);
        h.changeHeat(-7);
        h.changeHeat(7);
    }

    static void change(ServerLevel level, BlockPos center) {
        HeatContainer h = heat(level, center);
        h.changeHeat(-48);
        h.setTemperature(450);
    }

    static void tickPipeCut(ServerLevel level, BlockPos center, ServerPlayer player) throws IOException {
        if (cutStage == 0 && TrackingProtocol.has("pipe-connected")) {
            clickPipe(level, center, player, "cut", false);
            cutStage++;
        } else if (cutStage == 1 && TrackingProtocol.has("pipe-cut")) {
            clickPipe(level, center, player, "restore", true);
            cutStage++;
        }
    }

    private static void clickPipe(ServerLevel level, BlockPos center, ServerPlayer player, String label,
                                  boolean after) throws IOException {
        BlockPos barePos = pipe(center).west();
        if (!pipeFaces(level, center, !after)) {
            throw new AssertionError("Pipe " + label + " precondition failed: " + describe(level, center));
        }
        GameType previousType = player.gameMode.getGameModeForPlayer();
        ItemStack previousStack = player.getMainHandItem();
        try {
            player.setGameMode(GameType.SURVIVAL);
            ItemStack stack = wireCutter();
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(barePos).add(0.5D, 0.0D, 0.0D),
                    Direction.EAST, barePos, false);
            InteractionResult result = player.gameMode.useItemOn(player, level, stack,
                    InteractionHand.MAIN_HAND, hit);
            if (!result.consumesAction()) {
                throw new AssertionError("Pipe " + label + " wire cutter interaction failed: " + result);
            }
        } finally {
            player.setItemInHand(InteractionHand.MAIN_HAND, previousStack);
            player.setGameMode(previousType);
        }
        if (!pipeFaces(level, center, after)) {
            throw new AssertionError("Pipe " + label + " postcondition failed: " + describe(level, center));
        }
        TrackingProtocol.log("ASSERT pipe " + label + " " + describe(level, center));
    }

    private static ItemStack wireCutter() {
        if (wireCutterStack == null) {
            wireCutterStack = new ItemStack(ForgeRegistries.ITEMS.getValue(GTCEu.id("steel_wire_cutter")));
        }
        return wireCutterStack;
    }

    static boolean observePipeArms(Level level, BlockPos center) throws IOException {
        if (pipeArmsStage >= 3) return true;
        if (++pipeArmsTicks > PIPE_ARMS_TIMEOUT_TICKS) {
            throw new AssertionError("Pipe updates timed out at stage " + pipeArmsStage + ": " + describe(level, center));
        }
        if (!pipeFaces(level, center, pipeArmsStage != 1)) return false;
        String marker = switch (pipeArmsStage) {
            case 0 -> "pipe-connected";
            case 1 -> "pipe-cut";
            default -> "pipe-restored";
        };
        TrackingProtocol.log("ASSERT ClientLevel " + marker + " " + describe(level, center));
        if (pipeArmsStage < 2) TrackingProtocol.write(marker, "observed");
        pipeArmsStage++;
        return pipeArmsStage == 3;
    }

    private static boolean pipeFaces(Level level, BlockPos center, boolean connected) {
        var insulated = level.getBlockState(pipe(center));
        var bare = level.getBlockState(pipe(center).west());
        return bare.is(CopperHeatPipes.get(false, 2)) && insulated.is(CopperHeatPipes.get(true, 2))
                && bare.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(Direction.EAST)) == connected
                && insulated.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(Direction.WEST)) == connected;
    }

    private static String describe(Level level, BlockPos center) {
        return "bare=" + level.getBlockState(pipe(center).west()) + ", insulated=" + level.getBlockState(pipe(center));
    }

    private static HeatContainer heat(ServerLevel level, BlockPos center) {
        return ((HeatHatchMachine) MetaMachine.getMachine(level, hatch(center))).getHeatContainer();
    }
}
