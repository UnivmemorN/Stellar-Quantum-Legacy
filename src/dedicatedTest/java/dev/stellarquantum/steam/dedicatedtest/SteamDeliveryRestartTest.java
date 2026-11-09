package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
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
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.fml.common.Mod;

import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Real two-JVM dedicated-server restart acceptance for the steam processing delivery path ("F").
 *
 * <p>This probe is intentionally independent of both the GameTest suite and production tests. It
 * starts the shipped {@code steam_centrifuge} blueprint in a fresh flat world, waits for the real
 * GTM formation and accepts the real four-parallel butane recipe: 1,280 mB butane is committed by
 * the first working tick and 378 mB steam powers the seven-tick batch. Once progress is exactly
 * 1/7, the only process-fluid output is filled to capacity with incompatible water. The paid
 * batch must then finish without losing its pending 1,480 mB LPG, without starting another batch,
 * and with the fifth 320 mB butane portion untouched.</p>
 *
 * <p>The save JVM waits thirty further ticks (well beyond the expected end at seven ticks), proves
 * the water still blocks the outlet, steam is exhausted, no LPG has appeared and no extra input was
 * deducted, then records the observable block-entity NBT and halts through the established
 * {@code server.halt(false)} harness. The resume JVM inspects the restored controller, hatches and
 * recipe state before its first machine tick, waits for the real asynchronous port reattachment,
 * keeps the outlet blocked for twenty further formed ticks, drains the water exactly once, and
 * requires the entire 1,480 mB LPG to arrive with the input still at 320 mB and steam still at zero.
 * Forty final ticks prove there is no duplicate delivery.</p>
 *
 * <p>The oracle is the real final conservation state. The only pending-state observation is the
 * public recipe status/progress/duration/recipe identity plus the actual persisted block-entity NBT;
 * no implementation-private delivery field is read or constructed by this test.</p>
 */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam")
public final class SteamDeliveryRestartTest {
    private static final String MOD_ID = "stellar_quantum_steam";
    private static final String SCENARIO = System.getProperty("sq.test.scenario", "");
    private static final boolean SAVE = SCENARIO.equals("steam-delivery-restart-save");
    private static final boolean RESUME = SCENARIO.equals("steam-delivery-restart-resume");
    private static final String MARKER = "[SQ steam-delivery]";

    private static final BlockPos ORIGIN = new BlockPos(0, 100, 0);
    private static final BlockPos CONTROLLER = ORIGIN.offset(2, 1, 0);
    private static final BlockPos STEAM = ORIGIN.offset(2, 0, 0);
    private static final BlockPos INPUT = ORIGIN.offset(1, 0, 0);
    private static final BlockPos OUTPUT = ORIGIN.offset(3, 0, 0);
    private static final ResourceLocation BUTANE_RECIPE = ResourceLocation.fromNamespaceAndPath(
            "gtceu", "centrifuge/butane_separation");

    private static final int INITIAL_BUTANE = 1600;
    private static final int COMMITTED_INPUT = 320;
    private static final int INITIAL_STEAM = 378;
    private static final int LPG_OUTPUT = 1480;
    private static final int WORK_TICKS = 7;
    private static final int BLOCK_PROGRESS = 1;
    private static final int STEAM_AT_BLOCK = 324;
    private static final int BLOCKED_AFTER_END_TICKS = 30;
    private static final int RESUME_FORMED_BLOCKED_TICKS = 20;
    private static final int FINAL_HOLD_TICKS = 40;
    private static final int MAX_TICKS = 2400;

    private static final Properties BEFORE = new Properties();
    private static final StringBuilder LOG = new StringBuilder();

    private static boolean initialized, fueled, finished;
    private static int ticks, waterCapacity, formedBlockedTicks, stableTicks;
    private static long blockedAtGameTime = -1L;
    private static boolean drained, delivered;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (finished || !(SAVE || RESUME)) return;
        MinecraftServer server = event.getServer();
        try {
            if (server == null) return;
            require(server.isDedicatedServer(), "Steam delivery restart requires a dedicated server");
            ServerLevel level = server.overworld();
            if (SAVE) {
                // END observes the machine after its real server tick. halt(false) then saves the world.
                if (event.phase != TickEvent.Phase.END) return;
                saveTick(server, level);
            } else {
                // START inspects the restored state before the first machine tick of this JVM.
                if (event.phase == TickEvent.Phase.START) {
                    if (!initialized) resumeStart(level);
                } else {
                    resumeEnd(server, level);
                }
            }
        } catch (Throwable failure) {
            complete(server, false, failure + "\n" + stackTrace(failure));
        }
    }

    // ------------------------------------------------------------------ first JVM (save)

    private static void saveTick(MinecraftServer server, ServerLevel level) throws Exception {
        timeout("while delivering the blocked steam batch to the save point");
        if (!initialized) {
            initializeSave(server, level);
            initialized = true;
            return;
        }

        SteamParallelMultiblockMachine machine = machine(level);
        require(machine != null, "Steam centrifuge controller disappeared before save: "
                + snapshot(level));
        if (!machine.isFormed()) return;

        if (!fueled) {
            require(hatch(level, STEAM).tank.fill(GTMaterials.Steam.getFluid(INITIAL_STEAM),
                    FluidAction.EXECUTE) == INITIAL_STEAM, "Steam hatch did not accept 378 mB");
            require(hatch(level, INPUT).tank.fill(GTMaterials.Butane.getFluid(INITIAL_BUTANE),
                    FluidAction.EXECUTE) == INITIAL_BUTANE, "Input hatch did not accept 1600 mB butane");
            require(amount(level, STEAM) == INITIAL_STEAM, "Steam fixture must be exactly 378 mB");
            require(amount(level, INPUT) == INITIAL_BUTANE, "Input fixture must be exactly 1600 mB");
            fueled = true;
            log("SAVE", "formed=true loaded steam=" + INITIAL_STEAM + " butane=" + INITIAL_BUTANE);
            return;
        }

        RecipeLogic logic = machine.getRecipeLogic();
        if (blockedAtGameTime < 0L) {
            if (!logic.isWorking() || logic.getProgress() != BLOCK_PROGRESS
                    || logic.getDuration() != WORK_TICKS) {
                return;
            }
            verifyPaidRecipe(logic);
            require(amount(level, INPUT) == COMMITTED_INPUT,
                    "One four-parallel batch must leave exactly 320 mB butane: " + snapshot(level));
            require(amount(level, STEAM) == STEAM_AT_BLOCK,
                    "Progress 1/7 must have consumed exactly 54 mB steam: " + snapshot(level));
            require(outputAmount(level) == 0, "No LPG may exist before the outlet is blocked");

            waterCapacity = hatch(level, OUTPUT).tank.getTankCapacity(0);
            require(waterCapacity > LPG_OUTPUT,
                    "Output hatch capacity " + waterCapacity + " cannot hold the 1480 mB product");
            int filled = hatch(level, OUTPUT).tank.fillInternal(
                    GTMaterials.Water.getFluid(waterCapacity), FluidAction.EXECUTE);
            require(filled == waterCapacity,
                    "Could not fill the only fluid output with incompatible water: " + filled
                            + "/" + waterCapacity);
            require(isFullWater(level), "The output must really be full of water: " + snapshot(level));
            blockedAtGameTime = level.getGameTime();
            log("SAVE", "blocked at progress=" + logic.getProgress() + "/" + logic.getDuration()
                    + " gameTime=" + blockedAtGameTime + " water=" + waterCapacity + " steam="
                    + amount(level, STEAM) + " butane=" + amount(level, INPUT));
            return;
        }

        verifyBlocked(level, false);
        long elapsed = level.getGameTime() - blockedAtGameTime;
        if (elapsed < BLOCKED_AFTER_END_TICKS) return;

        verifyBlocked(level, true);
        require(amount(level, STEAM) == 0,
                "All 378 mB steam must be paid before the save: " + snapshot(level));
        require(amount(level, INPUT) == COMMITTED_INPUT,
                "A blocked batch must not deduct any extra butane: " + snapshot(level));
        captureSave(server, level, elapsed);
    }

    private static void initializeSave(MinecraftServer server, ServerLevel level) {
        level.setChunkForced(0, 0, true);
        level.getChunk(0, 0);
        var template = server.getStructureManager().getOrCreate(
                ResourceLocation.fromNamespaceAndPath(MOD_ID, "steam_centrifuge"));
        var size = template.getSize();
        require(size.getX() == 5 && size.getY() == 5 && size.getZ() == 5,
                "Real steam_centrifuge template is missing or not 5x5x5: " + size);
        require(template.placeInWorld(level, ORIGIN, ORIGIN, new StructurePlaceSettings(),
                        level.random, 3), "Could not place the real steam_centrifuge template");

        require(machine(level) != null, "Steam centrifuge controller did not materialize at "
                + CONTROLLER);
        hatch(level, STEAM);
        hatch(level, INPUT);
        hatch(level, OUTPUT);
        log("SAVE", "placed production blueprint at " + ORIGIN + " controller=" + CONTROLLER
                + " steam=" + STEAM + " input=" + INPUT + " output=" + OUTPUT);
    }

    private static void captureSave(MinecraftServer server, ServerLevel level, long elapsed)
            throws Exception {
        RecipeLogic logic = machine(level).getRecipeLogic();
        String controllerNbt = nbt(level, CONTROLLER);
        String outputNbt = nbt(level, OUTPUT);
        String inputNbt = nbt(level, INPUT);
        String steamNbt = nbt(level, STEAM);
        require(hasPendingReference(controllerNbt),
                "The blocked completed batch left no persisted pending recipe/product in the controller NBT");

        BEFORE.clear();
        BEFORE.setProperty("case", "STEAM_DELIVERY");
        BEFORE.setProperty("scenario", SCENARIO);
        BEFORE.setProperty("gameTime", Long.toString(level.getGameTime()));
        BEFORE.setProperty("ticks", Integer.toString(ticks));
        BEFORE.setProperty("blockedElapsed", Long.toString(elapsed));
        BEFORE.setProperty("controller", encode(CONTROLLER));
        BEFORE.setProperty("steamHatch", encode(STEAM));
        BEFORE.setProperty("inputHatch", encode(INPUT));
        BEFORE.setProperty("outputHatch", encode(OUTPUT));
        BEFORE.setProperty("waterCapacity", Integer.toString(waterCapacity));
        BEFORE.setProperty("water", Integer.toString(amount(level, OUTPUT)));
        BEFORE.setProperty("butane", Integer.toString(amount(level, INPUT)));
        BEFORE.setProperty("steam", Integer.toString(amount(level, STEAM)));
        BEFORE.setProperty("lpg", Integer.toString(outputAmount(level)));
        BEFORE.setProperty("status", logic.getStatus().name());
        BEFORE.setProperty("progress", Integer.toString(logic.getProgress()));
        BEFORE.setProperty("duration", Integer.toString(logic.getDuration()));
        BEFORE.setProperty("lastRecipe", logic.getLastRecipe() == null ? "none"
                : logic.getLastRecipe().id.toString());
        BEFORE.setProperty("pendingReference", "true");
        BEFORE.setProperty("controllerNbt", controllerNbt);
        BEFORE.setProperty("outputNbt", outputNbt);
        BEFORE.setProperty("inputNbt", inputNbt);
        BEFORE.setProperty("steamNbt", steamNbt);

        writeState();
        log("SAVE", "normal halt with outlet still blocked after " + elapsed
                + " ticks beyond the saved progress; water=" + amount(level, OUTPUT)
                + " steam=" + amount(level, STEAM) + " butane=" + amount(level, INPUT)
                + " status=" + logic.getStatus() + " progress=" + logic.getProgress()
                + "/" + logic.getDuration() + " lastRecipe="
                + (logic.getLastRecipe() == null ? "none" : logic.getLastRecipe().id));
        complete(server, true, "Normal halt of the paid steam batch with the outlet blocked; "
                + "launcher must verify the saved world and the fresh resume JVM");
    }

    // ------------------------------------------------------------------ second JVM (resume)

    private static void resumeStart(ServerLevel level) throws Exception {
        BEFORE.load(new StringReader(Files.readString(statePath(), StandardCharsets.UTF_8)));
        require("STEAM_DELIVERY".equals(BEFORE.getProperty("case")),
                "The shared restart state does not belong to the steam delivery scenario");
        level.setChunkForced(0, 0, true);
        level.getChunk(0, 0);

        waterCapacity = integer("waterCapacity");
        require(level.getGameTime() == longProperty("gameTime"),
                "World gameTime changed across save/load: " + level.getGameTime() + " != "
                        + BEFORE.getProperty("gameTime"));
        require(amount(level, INPUT) == integer("butane"),
                "Butane changed across save/load: " + amount(level, INPUT));
        require(amount(level, STEAM) == integer("steam"),
                "Steam changed across save/load: " + amount(level, STEAM));
        require(amount(level, OUTPUT) == integer("water"),
                "Blocking water changed across save/load: " + amount(level, OUTPUT));
        require(isFullWater(level), "The restored output is not the saved full water block: "
                + snapshot(level));
        require(outputAmount(level) == 0, "LPG appeared before the first resumed machine tick");

        require(machine(level) != null, "Restored steam centrifuge controller is missing at "
                + CONTROLLER);
        RecipeLogic logic = machine(level).getRecipeLogic();
        require(logic.getStatus().name().equals(BEFORE.getProperty("status")),
                "Recipe status changed across save/load: " + logic.getStatus() + " != "
                        + BEFORE.getProperty("status"));
        require(logic.getProgress() == integer("progress"),
                "Recipe progress changed across save/load: " + logic.getProgress() + " != "
                        + BEFORE.getProperty("progress"));
        require(logic.getDuration() == integer("duration"),
                "Recipe duration changed across save/load: " + logic.getDuration() + " != "
                        + BEFORE.getProperty("duration"));
        String restoredRecipe = logic.getLastRecipe() == null ? "none"
                : logic.getLastRecipe().id.toString();
        require(restoredRecipe.equals(BEFORE.getProperty("lastRecipe")),
                "Pending recipe identity changed across save/load: " + restoredRecipe + " != "
                        + BEFORE.getProperty("lastRecipe"));
        String controllerNbt = nbt(level, CONTROLLER);
        require(hasPendingReference(controllerNbt),
                "The restored controller NBT no longer contains the pending recipe/product");

        log("RESUME", "restored before first machine tick gameTime=" + level.getGameTime()
                + " formedAtStart=" + machine(level).isFormed()
                + " water=" + amount(level, OUTPUT) + " steam=" + amount(level, STEAM)
                + " butane=" + amount(level, INPUT) + " status=" + logic.getStatus()
                + " progress=" + logic.getProgress() + "/" + logic.getDuration()
                + " lastRecipe=" + restoredRecipe + " pendingNbt=true");
        initialized = true;
        formedBlockedTicks = 0;
        stableTicks = 0;
    }

    private static void resumeEnd(MinecraftServer server, ServerLevel level) {
        timeout("while delivering the restored pending steam batch");
        SteamParallelMultiblockMachine machine = machine(level);
        require(machine != null, "Restored steam centrifuge disappeared during the resumed job");

        if (!drained) {
            if (!portsReattached(level)) {
                formedBlockedTicks = 0;
                return;
            }
            verifyBlocked(level, true);
            formedBlockedTicks++;
            if (formedBlockedTicks < RESUME_FORMED_BLOCKED_TICKS) return;

            FluidStack removed = hatch(level, OUTPUT).tank.drain(Integer.MAX_VALUE, FluidAction.EXECUTE);
            require(removed.getAmount() == waterCapacity,
                    "One drain must remove all " + waterCapacity + " mB blocking water, removed "
                            + removed.getAmount());
            require(GTMaterials.Water.getFluid(1).isFluidEqual(removed),
                    "The removed blocker was not water: " + removed);
            require(amount(level, OUTPUT) == 0,
                    "Output must be empty immediately after the single unblock: " + snapshot(level));
            require(amount(level, INPUT) == COMMITTED_INPUT && amount(level, STEAM) == 0,
                    "Unblocking must not touch input or steam: " + snapshot(level));
            drained = true;
            stableTicks = 0;
            log("RESUME", "unblocked once after " + formedBlockedTicks + " formed blocked ticks; water="
                    + removed.getAmount() + " steam=" + amount(level, STEAM) + " butane="
                    + amount(level, INPUT));
            return;
        }

        if (!machine.isFormed()) return;
        require(amount(level, INPUT) == COMMITTED_INPUT,
                "The pending delivery must not start another batch or deduct input: " + snapshot(level));
        require(amount(level, STEAM) == 0,
                "The pending delivery must not consume or invent steam: " + snapshot(level));

        FluidStack output = hatch(level, OUTPUT).tank.getFluidInTank(0);
        if (!output.isEmpty()) {
            require(GTMaterials.LPG.getFluid(1).isFluidEqual(output),
                    "Only pending LPG may occupy the unblocked output, found " + output);
            require(output.getAmount() <= LPG_OUTPUT,
                    "The pending delivery duplicated LPG: " + output);
        }
        int lpg = outputAmount(level);
        if (!delivered) {
            if (lpg < LPG_OUTPUT) {
                if (lpg > 0) log("RESUME", "partial pending delivery " + lpg + "/" + LPG_OUTPUT);
                return;
            }
            require(lpg == LPG_OUTPUT, "Pending delivery overshot the expected LPG amount: " + lpg);
            delivered = true;
            stableTicks = 0;
            log("RESUME", "delivered exactly " + LPG_OUTPUT + " mB LPG after the single unblock; steam="
                    + amount(level, STEAM) + " butane=" + amount(level, INPUT));
            return;
        }

        require(lpg == LPG_OUTPUT, "LPG changed during the final freeze: " + snapshot(level));
        require(isExactLpg(level), "Output must be exactly 1480 mB LPG: " + snapshot(level));
        if (++stableTicks >= FINAL_HOLD_TICKS) {
            log("RESUME", "held exactly " + LPG_OUTPUT + " mB LPG for " + FINAL_HOLD_TICKS
                    + " ticks with steam=0 butane=320");
            complete(server, true, "Pending LPG arrived exactly once after the fresh-JVM unblock "
                    + "and stayed exact for " + FINAL_HOLD_TICKS + " ticks: " + snapshot(level));
        }
    }

    // ------------------------------------------------------------------ real recipe/state checks

    private static void verifyPaidRecipe(RecipeLogic logic) {
        GTRecipe recipe = logic.getLastRecipe();
        require(recipe != null && BUTANE_RECIPE.equals(recipe.id),
                "Expected the real gtceu centrifuge butane recipe, found "
                        + (recipe == null ? "none" : recipe.id));
        require(recipe.parallels == 4 && recipe.duration == WORK_TICKS,
                "Expected the real four-parallel seven-tick steam batch, found parallels="
                        + recipe.parallels + " duration=" + recipe.duration);
        var inputs = recipe.getInputContents(FluidRecipeCapability.CAP);
        var outputs = recipe.getOutputContents(FluidRecipeCapability.CAP);
        require(inputs.size() == 1 && outputs.size() == 1,
                "Expected one fluid input and output in the accepted recipe");
        var input = FluidRecipeCapability.CAP.of(inputs.get(0).content).getStacks();
        var output = FluidRecipeCapability.CAP.of(outputs.get(0).content).getStacks();
        require(input.length == 1 && input[0].isFluidStackIdentical(GTMaterials.Butane.getFluid(1280)),
                "Accepted recipe input is not the actual 1280 mB butane batch");
        require(output.length == 1 && output[0].isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_OUTPUT)),
                "Accepted recipe output is not the actual 1480 mB LPG batch");
    }

    private static void verifyBlocked(ServerLevel level, boolean requireSteamGone) {
        require(amount(level, INPUT) == COMMITTED_INPUT,
                "Blocked outlet must preserve exactly the fifth 320 mB butane portion: "
                        + snapshot(level));
        require(isFullWater(level),
                "Blocked outlet must stay full of incompatible water: " + snapshot(level));
        require(outputAmount(level) == 0, "No LPG may be emitted while the outlet is blocked: "
                + snapshot(level));
        int steam = amount(level, STEAM);
        require(steam >= 0 && steam <= STEAM_AT_BLOCK,
                "Steam changed outside the paid batch range: " + snapshot(level));
        if (requireSteamGone) {
            require(steam == 0, "All paid steam must be exhausted behind the blocked outlet: "
                    + snapshot(level));
        }
    }

    private static boolean isFullWater(ServerLevel level) {
        FluidStack stack = hatch(level, OUTPUT).tank.getFluidInTank(0);
        return waterCapacity > 0 && stack.getAmount() == waterCapacity
                && GTMaterials.Water.getFluid(1).isFluidEqual(stack);
    }

    private static boolean isExactLpg(ServerLevel level) {
        FluidStack stack = hatch(level, OUTPUT).tank.getFluidInTank(0);
        return stack.isFluidStackIdentical(GTMaterials.LPG.getFluid(LPG_OUTPUT));
    }

    private static boolean portsReattached(ServerLevel level) {
        SteamParallelMultiblockMachine machine = machine(level);
        if (machine == null || !machine.isFormed()) return false;
        boolean input = false, steam = false, output = false;
        for (var part : machine.getParts()) {
            BlockPos pos = part.self().getPos();
            if (pos.equals(INPUT)) input = true;
            if (pos.equals(STEAM)) steam = true;
            if (pos.equals(OUTPUT)) output = true;
        }
        return input && steam && output;
    }

    /**
     * The persisted controller is the observable pending-state carrier. Requiring the real LPG
     * fluid id keeps the probe independent of the delivery implementation's private field names
     * while proving that the completed batch's product itself survived the blocked finish.
     */
    private static boolean hasPendingReference(String controllerNbt) {
        return controllerNbt.contains("gtceu:lpg");
    }

    // ------------------------------------------------------------------ fixture/access helpers

    private static SteamParallelMultiblockMachine machine(ServerLevel level) {
        MetaMachine machine = MetaMachine.getMachine(level, CONTROLLER);
        return machine instanceof SteamParallelMultiblockMachine steam ? steam : null;
    }

    private static FluidHatchPartMachine hatch(ServerLevel level, BlockPos position) {
        MetaMachine machine = MetaMachine.getMachine(level, position);
        require(machine instanceof FluidHatchPartMachine, "Expected a fluid hatch at " + position
                + ", found " + machine);
        return (FluidHatchPartMachine) machine;
    }

    private static int amount(ServerLevel level, BlockPos position) {
        return hatch(level, position).tank.getFluidInTank(0).getAmount();
    }

    private static int outputAmount(ServerLevel level) {
        FluidStack stack = hatch(level, OUTPUT).tank.getFluidInTank(0);
        return !stack.isEmpty() && GTMaterials.LPG.getFluid(1).isFluidEqual(stack)
                ? stack.getAmount() : 0;
    }

    private static String nbt(ServerLevel level, BlockPos position) {
        var entity = level.getBlockEntity(position);
        require(entity != null, "No block entity at " + position);
        return entity.saveWithoutMetadata().toString();
    }

    private static String snapshot(ServerLevel level) {
        SteamParallelMultiblockMachine machine = machine(level);
        if (machine == null) return "controller=absent";
        RecipeLogic logic = machine.getRecipeLogic();
        return "formed=" + machine.isFormed() + " status=" + logic.getStatus()
                + " progress=" + logic.getProgress() + "/" + logic.getDuration()
                + " steam=" + amount(level, STEAM) + " butane=" + amount(level, INPUT)
                + " output=" + hatch(level, OUTPUT).tank.getFluidInTank(0)
                + " waterFull=" + isFullWater(level);
    }

    private static String encode(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static Path statePath() {
        return Path.of(System.getProperty("sq.test.state")).toAbsolutePath();
    }

    private static void writeState() throws Exception {
        StringWriter writer = new StringWriter();
        BEFORE.store(writer, "Steam delivery dedicated restart measured pre-state");
        Files.writeString(statePath(), writer.toString(), StandardCharsets.UTF_8);
    }

    private static int integer(String key) {
        return Integer.parseInt(BEFORE.getProperty(key));
    }

    private static long longProperty(String key) {
        return Long.parseLong(BEFORE.getProperty(key));
    }

    private static void timeout(String phase) {
        if (++ticks > MAX_TICKS) {
            throw new AssertionError("Timed out after " + MAX_TICKS + " ticks " + phase);
        }
    }

    private static void log(String side, String message) {
        String line = MARKER + " " + SCENARIO + " [" + side + "] " + message;
        LOG.append(line).append('\n');
        System.out.println(line);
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
        LOG.append(MARKER).append(' ').append(SCENARIO).append(' ')
                .append(pass ? "PASS " : "FAIL ").append(message).append('\n');
        LOG.append(pass ? "PASS\n" : "FAIL\n");
        try {
            Files.writeString(Path.of(System.getProperty("sq.test.result")), LOG,
                    StandardCharsets.UTF_8);
        } catch (Exception failure) {
            throw new RuntimeException("Could not write steam delivery restart result", failure);
        } finally {
            if (server != null) server.halt(false);
        }
    }
}
