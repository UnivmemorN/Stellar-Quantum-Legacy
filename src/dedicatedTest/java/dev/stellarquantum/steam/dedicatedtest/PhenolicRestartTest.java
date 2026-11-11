package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.common.data.GTItems;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import dev.stellarquantum.steam.CoalChemistryMaterials;
import dev.stellarquantum.steam.HeatChemicalReactorMachine;
import dev.stellarquantum.steam.PhenolicTrial;
import dev.stellarquantum.steam.SteamItems;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fml.common.Mod;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static dev.stellarquantum.steam.dedicatedtest.ThermalChemistryRig.require;

/** Save a naturally heated board cure in flight, then finish it in a second dedicated JVM. */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class PhenolicRestartTest {
    private static final String SCENARIO = System.getProperty("sq.test.scenario", "");
    private static final boolean SAVE = SCENARIO.equals("phenolic-board-restart-save");
    private static final boolean RESUME = SCENARIO.equals("phenolic-board-restart-resume");
    private static final String BOARD_ID = "stellar_quantum_steam:heat_chemical/phenolic/board";
    private static final BlockPos ORIGIN = new BlockPos(0, 100, 0);
    private static final String EXCHANGE = "phenolic-board-restart";
    private static final StringBuilder LOG = new StringBuilder();
    private static ThermalChemistryRig.Producer producer;
    private static ThermalChemistryRig.Reactor reactor;
    private static boolean coalFed, resinInputsLoaded, boardInputsLoaded, finished;
    private static BlockPos restoredOutput;
    private static int ticks, stableTicks;

    private PhenolicRestartTest() {}

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || !(SAVE || RESUME)) return;
        MinecraftServer server = event.getServer();
        try {
            require(server.isDedicatedServer(), "Expected a dedicated Forge server");
            ServerLevel level = server.overworld();
            if (event.phase == TickEvent.Phase.START) {
                if (RESUME && restoredOutput == null) resumeStart(level);
                return;
            }
            require(++ticks < 6000, "Timed out in " + SCENARIO + " after " + ticks + " ticks");
            if (SAVE) saveTick(server, level);
            else resumeEnd(server, level);
        } catch (Throwable failure) {
            StringWriter trace = new StringWriter();
            failure.printStackTrace(new PrintWriter(trace));
            complete(server, false, trace.toString());
        }
    }

    private static void saveTick(MinecraftServer server, ServerLevel level) throws Exception {
        if (producer == null) {
            level.setChunkForced(0, 0, true);
            level.getChunk(0, 0);
            producer = ThermalChemistryRig.placeProducer(level, ORIGIN);
            return;
        }
        if (!producer.machine().isFormed()) return;
        if (!coalFed) {
            ItemStack remainder = producer.fuelBus().getInventory().insertItemInternal(
                    0, new ItemStack(Items.COAL, 4), false);
            require(remainder.isEmpty(), "Fuel hatch rejected coal");
            coalFed = true;
            return;
        }
        if (reactor == null) {
            if (producer.machine().getTemperature() < 873
                    || producer.machine().getHeatStored() != producer.machine().getHeatBank().getHeatCapacity()) return;
            reactor = ThermalChemistryRig.placeReactor(level, ORIGIN.above(4));
            require(reactor.heatInput().getPos().equals(producer.outputHatch().getPos().above()),
                    "Expected adjacent heat hatches after preheating");
            LOG.append("Preheated to 873 K then attached the heat chemical reactor\n");
            return;
        }
        if (!reactor.machine().isFormed()) return;
        if (!resinInputsLoaded) {
            require(reactor.fluidInputs().get(0).tank.fill(CoalChemistryMaterials.RAW_COAL_TAR.getFluid(1000),
                    FluidAction.EXECUTE) == 1000, "Tar inlet rejected 1000 mB");
            require(reactor.fluidInputs().get(1).tank.fill(GTMaterials.Formaldehyde.getFluid(100),
                    FluidAction.EXECUTE) == 100, "Formaldehyde inlet rejected 100 mB");
            resinInputsLoaded = true;
            return;
        }
        if (!boardInputsLoaded) {
            var resin = PhenolicTrial.PHENOLIC_RESIN.getFluid(250);
            if (ThermalChemistryRig.fluidAmount(reactor.fluidOutputs(), resin) == 0) return;
            require(ThermalChemistryRig.totalFluid(reactor.fluidInputs()) == 0
                    && ThermalChemistryRig.totalFluid(reactor.fluidOutputs()) == 250,
                    "The resin batch must consume both fluids and produce exactly 250 mB");
            var outlet = reactor.fluidOutputs().stream()
                    .filter(hatch -> !hatch.tank.drain(resin, FluidAction.SIMULATE).isEmpty())
                    .findFirst().orElseThrow();
            FluidStack actualResin = outlet.tank.drain(resin, FluidAction.EXECUTE);
            require(actualResin.getAmount() == 250 && reactor.fluidInputs().get(0).tank.fill(actualResin,
                    FluidAction.EXECUTE) == 250, "Could not transfer the resin made by the previous batch");
            require(reactor.itemInput().getInventory().insertItemInternal(0,
                    SteamItems.IMPREGNATED_SUBSTRATE.asStack(), false).isEmpty(), "Substrate rejected");
            boardInputsLoaded = true;
            LOG.append("1000 mB raw coal tar + 100 mB formaldehyde yielded 250 mB resin\n");
            return;
        }
        RecipeLogic logic = reactor.machine().getRecipeLogic();
        if (!logic.isWorking() || logic.getProgress() < 15) return;
        require(logic.getLastRecipe() != null && BOARD_ID.equals(logic.getLastRecipe().id.toString()),
                "Expected board cure, found " + logic.getLastRecipe());
        require(logic.getProgress() < logic.getDuration(), "Board cure already complete");
        require(ThermalChemistryRig.totalFluid(reactor.fluidInputs()) == 0
                && ThermalChemistryRig.countAllItems(reactor.itemInput()) == 0
                && ThermalChemistryRig.countAllItems(reactor.itemOutput()) == 0,
                "Board inputs must have been consumed and output must still be empty");
        TrackingProtocol.writeProperties(EXCHANGE, Map.of(
                "controller", Long.toString(reactor.controller().asLong()),
                "output", Long.toString(reactor.itemOutput().getPos().asLong()),
                "progress", Integer.toString(logic.getProgress()), "duration", Integer.toString(logic.getDuration())));
        complete(server, true, "Normal halt during board cure at " + logic.getProgress() + "/" + logic.getDuration());
    }

    private static void resumeStart(ServerLevel level) throws Exception {
        level.setChunkForced(0, 0, true);
        level.getChunk(0, 0);
        var before = TrackingProtocol.readProperties(EXCHANGE);
        BlockPos controller = BlockPos.of(Long.parseLong(before.get("controller")));
        var machine = ThermalChemistryRig.machine(level, controller, HeatChemicalReactorMachine.class);
        RecipeLogic logic = machine.getRecipeLogic();
        require(logic.isWorking() && logic.getLastRecipe() != null && BOARD_ID.equals(logic.getLastRecipe().id.toString()),
                "Board cure was not restored as active");
        require(logic.getProgress() == Integer.parseInt(before.get("progress"))
                && logic.getDuration() == Integer.parseInt(before.get("duration")),
                "Restored progress/duration " + logic.getProgress() + "/" + logic.getDuration() + " disagrees with " + before);
        restoredOutput = BlockPos.of(Long.parseLong(before.get("output")));
        require(ThermalChemistryRig.countAllItems(ThermalChemistryRig.machine(level, restoredOutput,
                ItemBusPartMachine.class)) == 0, "Output must still be empty on restart");
        LOG.append("Restored board cure before first tick at ").append(logic.getProgress()).append('/')
                .append(logic.getDuration()).append('\n');
    }

    private static void resumeEnd(MinecraftServer server, ServerLevel level) {
        var output = ThermalChemistryRig.machine(level, restoredOutput, ItemBusPartMachine.class);
        if (stableTicks == 0 && ThermalChemistryRig.countAllItems(output) == 0) return;
        require(ThermalChemistryRig.countAllItems(output) == 1
                && ThermalChemistryRig.countItems(output, GTItems.PHENOLIC_BOARD.asStack()) == 1,
                "Expected exactly one finished phenolic board after restart");
        if (++stableTicks >= 20) complete(server, true, "Exactly one board after restart and 20 stable ticks");
    }

    private static void complete(MinecraftServer server, boolean pass, String message) {
        if (finished) return;
        finished = true;
        LOG.append(message).append('\n').append(pass ? "PASS\n" : "FAIL\n");
        try {
            Files.writeString(Path.of(System.getProperty("sq.test.result")), LOG);
        } catch (Exception failure) {
            throw new RuntimeException("Could not write phenolic restart result", failure);
        } finally {
            if (server != null) server.halt(false);
        }
    }
}
