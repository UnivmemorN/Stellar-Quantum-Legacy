package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import com.gregtechceu.gtceu.common.machine.multiblock.part.FluidHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;

import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Real dedicated-server restart probe; intentionally absent from production source sets. */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class RestartProcessingTest {
    private static final BlockPos ORIGIN = new BlockPos(0, 100, 0);
    private static final BlockPos CONTROLLER = ORIGIN.offset(2, 1, 0);
    private static final BlockPos STEAM = ORIGIN.offset(2, 0, 0);
    private static final BlockPos INPUT = ORIGIN.offset(1, 0, 0);
    private static final BlockPos OUTPUT = ORIGIN.offset(3, 0, 0);
    private static final ResourceLocation BUTANE_RECIPE = ResourceLocation.fromNamespaceAndPath(
            "gtceu", "centrifuge/butane_separation");
    private static final String SCENARIO = System.getProperty("sq.test.scenario", "");
    private static final boolean SAVE = SCENARIO.equals("restart-save");
    private static final Properties BEFORE = new Properties();
    private static final StringBuilder LOG = new StringBuilder();
    private static boolean initialized, fueled, finished;
    private static int ticks, stable;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || !(SAVE || SCENARIO.equals("restart-resume"))) return;
        // END stops after machine ticks; START inspects restoration before the first machine tick.
        if (event.phase != (SAVE ? TickEvent.Phase.END : TickEvent.Phase.START)) return;
        MinecraftServer server = event.getServer();
        try {
            require(server.isDedicatedServer(), "Restart regression requires a dedicated server");
            ServerLevel level = server.overworld();
            if (++ticks > 1200) throw new AssertionError("Timed out: " + snapshot(level));
            if (!initialized) {
                level.setChunkForced(0, 0, true);
                level.getChunk(0, 0);
                if (SAVE) placeTemplate(server, level);
                else verifyRestoredState(level);
                initialized = true;
            }
            if (SAVE) processUntilShutdown(server, level);
            else verifyCompletion(server, level);
        } catch (Throwable failure) {
            complete(server, false, failure + "\n" + stackTrace(failure));
        }
    }

    private static void placeTemplate(MinecraftServer server, ServerLevel level) {
        var template = server.getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath("stellar_quantum_steam", "steam_centrifuge"));
        require(template.getSize().getX() == 5, "Real structure template missing");
        require(template.placeInWorld(level, ORIGIN, ORIGIN, new StructurePlaceSettings(), level.random, 3),
                "Could not place real structure");
    }

    private static void processUntilShutdown(MinecraftServer server, ServerLevel level) throws Exception {
        var machine = machine(level);
        if (!machine.isFormed()) return;
        if (!fueled) {
            require(hatch(level, STEAM).tank.fill(GTMaterials.Steam.getFluid(378), FluidAction.EXECUTE) == 378,
                    "Steam fill");
            require(hatch(level, INPUT).tank.fill(GTMaterials.Butane.getFluid(1600), FluidAction.EXECUTE) == 1600,
                    "Butane fill");
            fueled = true;
        }
        var logic = machine.getRecipeLogic();
        if (logic.getProgress() < 3) return;
        require(logic.isWorking() && logic.getProgress() == 3 && logic.getDuration() == 7,
                "Shutdown must occur while WORKING at exactly 3/7 ticks");
        verifyRecipes(level);
        require(amount(level, INPUT) == 320 && amount(level, OUTPUT) == 0,
                "Inputs deducted once; no premature output");
        require(amount(level, STEAM) == 216, "Three processing ticks must consume 162 mB steam");
        BEFORE.setProperty("progress", "" + logic.getProgress());
        BEFORE.setProperty("duration", "" + logic.getDuration());
        BEFORE.setProperty("steam", "" + amount(level, STEAM));
        BEFORE.setProperty("input", "" + amount(level, INPUT));
        BEFORE.setProperty("recipe", logic.getLastRecipe().id.toString());
        StringWriter writer = new StringWriter();
        BEFORE.store(writer, "Dedicated restart measured pre-state");
        Files.writeString(statePath(), writer.toString(), StandardCharsets.UTF_8);
        LOG.append("Normal shutdown while WORKING: ").append(snapshot(level)).append('\n');
        complete(server, true, "Save requested via server.halt(false); launcher must verify normal process exit");
    }

    private static void verifyRestoredState(ServerLevel level) throws Exception {
        BEFORE.load(new StringReader(Files.readString(statePath(), StandardCharsets.UTF_8)));
        var logic = machine(level).getRecipeLogic();
        require(integer("progress") == 3 && logic.getProgress() == 3,
                "Persisted progress must be exactly three ticks: " + snapshot(level));
        require(integer("duration") == 7 && logic.getDuration() == 7, "Persisted duration must be seven ticks");
        require(logic.isWorking(), "Saved working status was not restored");
        require(amount(level, STEAM) == integer("steam"), "Steam changed across save/load");
        require(amount(level, INPUT) == integer("input"), "Input changed across save/load");
        require(amount(level, OUTPUT) == 0, "Output appeared before resume");
        verifyRecipes(level);
        require(logic.getLastRecipe().id.toString().equals(BEFORE.getProperty("recipe")),
                "Recipe identity changed across save/load");
        LOG.append("Restored before first machine tick: ").append(snapshot(level)).append('\n');
    }

    private static void verifyRecipes(ServerLevel level) {
        var logic = machine(level).getRecipeLogic();
        verifyRecipe(logic.getLastRecipe(), 4, 7, 27, 1280, 1480);
        verifyRecipe(logic.getLastOriginRecipe(), 1, 20, 5, 320, 370);
    }

    private static void verifyRecipe(GTRecipe recipe, int parallels, int duration, int eut,
                                     int butane, int lpg) {
        require(recipe != null && BUTANE_RECIPE.equals(recipe.id), "Expected stock butane recipe identity");
        require(recipe.parallels == parallels && recipe.duration == duration
                        && recipe.getInputEUt().getTotalEU() == eut,
                "Recipe processing parameters changed");
        var inputs = recipe.getInputContents(FluidRecipeCapability.CAP);
        var outputs = recipe.getOutputContents(FluidRecipeCapability.CAP);
        require(inputs.size() == 1 && outputs.size() == 1, "Expected one fluid input and output");
        var input = FluidRecipeCapability.CAP.of(inputs.get(0).content).getStacks();
        var output = FluidRecipeCapability.CAP.of(outputs.get(0).content).getStacks();
        require(input.length == 1 && input[0].isFluidStackIdentical(GTMaterials.Butane.getFluid(butane)),
                "Recipe butane input changed");
        require(output.length == 1 && output[0].isFluidStackIdentical(GTMaterials.LPG.getFluid(lpg)),
                "Recipe LPG output changed");
        require(!inputs.get(0).isChanced() && !outputs.get(0).isChanced(), "Expected deterministic fluids");
    }

    private static void verifyCompletion(MinecraftServer server, ServerLevel level) {
        if (amount(level, OUTPUT) == 0) return;
        require(hatch(level, OUTPUT).tank.getFluidInTank(0).isFluidStackIdentical(GTMaterials.LPG.getFluid(1480)),
                "Output must be exactly 1480 mB LPG");
        require(hatch(level, INPUT).tank.getFluidInTank(0).isFluidStackIdentical(GTMaterials.Butane.getFluid(320)),
                "Fifth input batch must remain");
        require(amount(level, STEAM) == 0, "Exactly 378 mB steam must be consumed over both JVMs");
        if (++stable >= 40) {
            complete(server, true, "Completed and held exact balances for 40 ticks: " + snapshot(level));
        }
    }

    private static Path statePath() { return Path.of(System.getProperty("sq.test.state")).toAbsolutePath(); }
    private static int integer(String key) { return Integer.parseInt(BEFORE.getProperty(key)); }
    private static SteamParallelMultiblockMachine machine(ServerLevel level) {
        return (SteamParallelMultiblockMachine) MetaMachine.getMachine(level, CONTROLLER);
    }
    private static FluidHatchPartMachine hatch(ServerLevel level, BlockPos position) {
        return (FluidHatchPartMachine) MetaMachine.getMachine(level, position);
    }
    private static int amount(ServerLevel level, BlockPos position) {
        return hatch(level, position).tank.getFluidInTank(0).getAmount();
    }
    private static String snapshot(ServerLevel level) {
        var logic = machine(level).getRecipeLogic();
        return "progress=" + logic.getProgress() + "/" + logic.getDuration() + " status=" + logic.getStatus()
                + " steam=" + amount(level, STEAM) + " butane=" + amount(level, INPUT)
                + " LPG=" + amount(level, OUTPUT);
    }
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    /** Full stack trace so a future FAIL names the exact assertion/fixture callsite. */
    private static String stackTrace(Throwable failure) {
        StringWriter writer = new StringWriter();
        failure.printStackTrace(new PrintWriter(writer));
        return writer.toString();
    }
    private static void complete(MinecraftServer server, boolean pass, String message) {
        finished = true;
        LOG.append(message).append('\n').append(pass ? "PASS\n" : "FAIL\n");
        try {
            Files.writeString(Path.of(System.getProperty("sq.test.result")), LOG, StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new RuntimeException("Could not write restart test result", failure);
        } finally {
            server.halt(false);
        }
    }
}
