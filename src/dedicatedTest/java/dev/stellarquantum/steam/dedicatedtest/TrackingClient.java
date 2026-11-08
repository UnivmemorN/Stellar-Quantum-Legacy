package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.integration.jade.provider.MultiblockStructureProvider;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.heat.HeatContainer;
import java.net.InetSocketAddress;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import snownee.jade.api.BlockAccessor;
import snownee.jade.impl.BlockAccessorClientHandler;
import snownee.jade.impl.ObjectDataCenter;
import snownee.jade.impl.Tooltip;
import snownee.jade.impl.WailaClientRegistration;
import snownee.jade.impl.config.PluginConfig;

/** Uses Jade's normal C2S request and S2C receiver; never writes response NBT. */
@Mod.EventBusSubscriber(modid = "stellar_quantum_steam", value = Dist.CLIENT)
public final class TrackingClient {
    private enum Phase {
        OBSERVE_INITIAL_STATE, WAIT_FOR_CHUNK_UNLOAD, OBSERVE_RELOADED_STATE,
        WAIT_FOR_SERVER_RESULT, FINISHED
    }

    private static final long STARTED_AT = System.nanoTime();

    /** Quiescent server fixture observed at initial formation. */
    private static final long INITIAL_INPUT_HU = 1234L;
    private static final int INITIAL_INPUT_TEMPERATURE = 456;
    private static final long INITIAL_OUTPUT_HU = 345L;
    private static final int INITIAL_OUTPUT_TEMPERATURE = 600;
    /** Changed server fixture after the client-acknowledged chunk unload. */
    private static final long CHANGED_INPUT_HU = 1000L;
    private static final int CHANGED_INPUT_TEMPERATURE = 500;
    private static final long CHANGED_OUTPUT_HU = 512L;
    private static final int CHANGED_OUTPUT_TEMPERATURE = 610;
    private static final long HATCH_CAPACITY = 2048L;
    private static final int HATCH_MAX_TEMPERATURE = 673;

    private static Phase phase = Phase.OBSERVE_INITIAL_STATE;
    private static BlockEntity initialEntity;
    private static BlockEntity initialInputEntity;
    private static BlockEntity initialOutputEntity;
    private static HeatContainer firstInputContainer;
    private static HeatContainer firstOutputContainer;
    private static BlockAccessor accessor;
    private static int requestTicks;
    private static int connectionWaitTicks;
    private static int titleReadyTicks;
    private static boolean connectionStarted;
    private static boolean configuredWindow;
    /** Last materialized heat-hatch state, reported by the bounded timeout. */
    private static String heatHatchDiagnostic = "heat hatch state not sampled yet";

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (!TrackingProtocol.enabled("client") || event.phase != TickEvent.Phase.END
                || phase == Phase.FINISHED) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        try {
            configureTestWindow(minecraft);
            if (TrackingProtocol.has("server-fail")) {
                throw new AssertionError(TrackingProtocol.read("server-fail") + "; " + heatHatchDiagnostic);
            }
            if (System.nanoTime() - STARTED_AT > 600_000_000_000L) {
                throw new AssertionError("Client timeout in " + phase + "; screen=" + minecraft.screen
                        + "; epoch=" + (minecraft.level == null ? "no-level" : minecraft.level.getGameTime())
                        + "; " + heatHatchDiagnostic);
            }
            // A dedicated server may disconnect before the next client tick. This barrier
            // must be handled before any ClientLevel-dependent early return.
            if (phase == Phase.WAIT_FOR_SERVER_RESULT) {
                if (TrackingProtocol.has("server-pass")) {
                    TrackingProtocol.log("PASS");
                    TrackingProtocol.write("client-ack", "server result received");
                    phase = Phase.FINISHED;
                    minecraft.stop();
                }
                return;
            }
            if (minecraft.level == null || minecraft.player == null || minecraft.getConnection() == null) {
                if (!connectionStarted && minecraft.getOverlay() == null &&
                        minecraft.screen instanceof net.minecraft.client.gui.screens.TitleScreen) {
                    if (++titleReadyTicks >= 20) {
                        String address = "127.0.0.1:" + System.getProperty("sq.test.port");
                        TrackingProtocol.log("Connecting after initialized title screen: " + address);
                        connectionStarted = true;
                        net.minecraft.client.gui.screens.ConnectScreen.startConnecting(minecraft.screen, minecraft,
                                net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address),
                                new net.minecraft.client.multiplayer.ServerData("SQ test", address, false), false);
                    }
                } else {
                    titleReadyTicks = 0;
                }
                if (++connectionWaitTicks % 100 == 0) {
                    TrackingProtocol.log("Waiting for remote ClientLevel; screen=" +
                            (minecraft.screen == null ? "none" : minecraft.screen.getClass().getName() + ": " +
                                    minecraft.screen.getTitle().getString()));
                }
                if (minecraft.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen) {
                    throw new AssertionError("Disconnected before tracking acceptance: " +
                            minecraft.screen.getTitle().getString());
                }
                return;
            }
            verifyConnection(minecraft);
            BlockPos position = TrackingProtocol.position();
            if (phase == Phase.WAIT_FOR_CHUNK_UNLOAD) {
                observeUnload(minecraft, position);
                return;
            }
            if (phase == Phase.OBSERVE_RELOADED_STATE && !TrackingProtocol.has("server-return")) {
                return;
            }
            observeMachineAndJade(minecraft, position);
        } catch (Throwable failure) {
            phase = Phase.FINISHED;
            TrackingProtocol.reportFailure("client", failure);
            minecraft.stop();
        }
    }

    private static void configureTestWindow(Minecraft minecraft) {
        if (!configuredWindow) {
            minecraft.options.pauseOnLostFocus = false;
            configuredWindow = true;
        }
        long window = minecraft.getWindow().getWindow();
        if (GLFW.glfwGetWindowAttrib(window, GLFW.GLFW_VISIBLE) == GLFW.GLFW_TRUE) {
            GLFW.glfwHideWindow(window);
        }
    }

    private static void verifyConnection(Minecraft minecraft) {
        if (minecraft.hasSingleplayerServer()) {
            throw new AssertionError("Integrated server is forbidden");
        }
        var connection = minecraft.getConnection().getConnection();
        if (connection.isMemoryConnection()
                || !(connection.getRemoteAddress() instanceof InetSocketAddress remote)
                || !remote.getAddress().isLoopbackAddress()
                || remote.getPort() != Integer.getInteger("sq.test.port", 25576)) {
            throw new AssertionError("Expected loopback TCP: " + connection.getRemoteAddress());
        }
        if (!minecraft.player.getGameProfile().getName().equals("SQDedicatedTest")) {
            throw new AssertionError("Wrong test player");
        }
    }

    private static void observeUnload(Minecraft minecraft, BlockPos position) throws Exception {
        if (!TrackingProtocol.has("server-away") || hasTargetChunk(minecraft, position)) {
            return;
        }
        BlockPos inputPos = TrackingProtocol.heatInputPosition(position);
        BlockPos outputPos = TrackingProtocol.heatOutputPosition(position);
        if (!new ChunkPos(inputPos).equals(new ChunkPos(position))
                || !new ChunkPos(outputPos).equals(new ChunkPos(position))) {
            throw new AssertionError("Heat hatches are outside the target chunk: controller=" + position
                    + " input=" + inputPos + " output=" + outputPos + " phase=" + phase
                    + " epoch=" + minecraft.level.getGameTime());
        }
        if (minecraft.level.getBlockEntity(position) != null
                || minecraft.level.getBlockEntity(inputPos) != null
                || minecraft.level.getBlockEntity(outputPos) != null) {
            throw new AssertionError("Block entity survived chunk unload: controller="
                    + minecraft.level.getBlockEntity(position) + " input="
                    + minecraft.level.getBlockEntity(inputPos) + " output="
                    + minecraft.level.getBlockEntity(outputPos) + " phase=" + phase
                    + " epoch=" + minecraft.level.getGameTime());
        }
        accessor = null;
        TrackingProtocol.log("ASSERT client chunk absent; target BE absent; heat hatch BEs absent="
                + "input=" + inputPos + ",output=" + outputPos + "; oldReferenceRemoved="
                + initialEntity.isRemoved() + " oldInputRemoved="
                + (initialInputEntity != null && initialInputEntity.isRemoved()) + " oldOutputRemoved="
                + (initialOutputEntity != null && initialOutputEntity.isRemoved()) + "; player="
                + minecraft.player.position());
        TrackingProtocol.write("client-unloaded", "actual ClientChunkCache unload");
        phase = Phase.OBSERVE_RELOADED_STATE;
    }

    private static void observeMachineAndJade(Minecraft minecraft, BlockPos position) throws Exception {
        if (!hasTargetChunk(minecraft, position)) {
            return;
        }
        BlockEntity entity = minecraft.level.getBlockEntity(position);
        var raw = MetaMachine.getMachine(minecraft.level, position);
        if (!(raw instanceof SteamParallelMultiblockMachine machine)) {
            return;
        }
        boolean expectedError = phase == Phase.OBSERVE_RELOADED_STATE;
        if (machine.isFormed() == expectedError) {
            return;
        }
        if (expectedError && entity == initialEntity) {
            throw new AssertionError("Return reused old block entity");
        }
        if (minecraft.player.distanceToSqr(Vec3.atCenterOf(position)) > 36) {
            return;
        }
        aimAtController(minecraft, position);
        if (accessor == null) {
            accessor = WailaClientRegistration.INSTANCE.blockAccessor()
                    .level(minecraft.level)
                    .player(minecraft.player)
                    .hit(new BlockHitResult(Vec3.atCenterOf(position), Direction.NORTH, position, false))
                    .blockState(minecraft.level.getBlockState(position))
                    .blockEntity(entity)
                    .serverConnected(true)
                    .requireVerification()
                    .build();
        }
        ObjectDataCenter.set(accessor);
        CompoundTag response = ObjectDataCenter.getServerData();
        if (!matchesExpectedResponse(response, position, expectedError)) {
            requestServerData();
            return;
        }
        if (accessor.getBlockEntity() != entity || !accessor.verifyData(response)) {
            throw new AssertionError("Jade target mismatch");
        }
        String expectedEntityType = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(entity.getType()).toString();
        if (!response.contains("id") || !response.getString("id").equals(expectedEntityType)) {
            throw new AssertionError("Jade block entity type mismatch: expected " + expectedEntityType
                    + ", received " + response.getString("id"));
        }
        // Receiver data is copied once for the actual provider, since Jade can replace
        // its active accessor between ticks. No response fields are synthesized.
        var snapshotAccessor = WailaClientRegistration.INSTANCE.blockAccessor()
                .from(accessor).serverData(response.copy()).build();
        Tooltip tooltip = new Tooltip();
        new MultiblockStructureProvider().appendTooltip(tooltip, snapshotAccessor, PluginConfig.INSTANCE);
        String translationKey = expectedError ? "gtceu.top.invalid_structure" : "gtceu.top.valid_structure";
        String expectedText = Component.translatable(translationKey).getString();
        if (!tooltip.getMessage().contains(expectedText)) {
            throw new AssertionError("Actual provider tooltip missing " + expectedText + ": " + tooltip.getMessage());
        }
        // Chunk/block-entity sync packets can materialize in a different order than the Jade
        // response. Keep waiting (bounded by the existing deadline) until BOTH live ClientLevel
        // heat hatches carry the exact server fixture and, after the unload, new identities.
        // A mismatch is never accepted; the timeout reports the last actual state.
        if (!heatHatchesReady(minecraft, position, expectedError)) {
            return;
        }
        TrackingProtocol.log("ASSERT remote ClientLevel formed=" + machine.isFormed()
                + " Jade hasError=" + expectedError + " target=" + position
                + " actualProviderTooltip=" + tooltip.getMessage());
        if (phase == Phase.OBSERVE_INITIAL_STATE) {
            initialEntity = entity;
            TrackingProtocol.write("client-initial", "formed=true; real Jade hasError=false");
            phase = Phase.WAIT_FOR_CHUNK_UNLOAD;
        } else {
            TrackingProtocol.write("client-pass", "new BE; formed=false; real Jade hasError=true; actual invalid tooltip");
            phase = Phase.WAIT_FOR_SERVER_RESULT;
        }
    }

    /**
     * Readiness probe for the two standalone heat hatches in the real remote {@code ClientLevel}.
     *
     * <p>It reads the client-side {@link HeatHatchMachine#getHeatContainer()} — never the Jade
     * response, a marker or a test-formulated value. Partial materialization is reported through
     * {@link #heatHatchDiagnostic} and retried; only a complete, exact match is accepted.</p>
     */
    private static boolean heatHatchesReady(Minecraft minecraft, BlockPos controller, boolean reloaded)
            throws Exception {
        BlockPos inputPos = TrackingProtocol.heatInputPosition(controller);
        BlockPos outputPos = TrackingProtocol.heatOutputPosition(controller);
        if (!new ChunkPos(inputPos).equals(new ChunkPos(controller))
                || !new ChunkPos(outputPos).equals(new ChunkPos(controller))) {
            throw new AssertionError("Heat hatches are outside the target chunk: controller=" + controller
                    + " input=" + inputPos + " output=" + outputPos + " phase=" + phase
                    + " epoch=" + minecraft.level.getGameTime());
        }
        long expectedInputHu = reloaded ? CHANGED_INPUT_HU : INITIAL_INPUT_HU;
        int expectedInputTemperature = reloaded ? CHANGED_INPUT_TEMPERATURE : INITIAL_INPUT_TEMPERATURE;
        long expectedOutputHu = reloaded ? CHANGED_OUTPUT_HU : INITIAL_OUTPUT_HU;
        int expectedOutputTemperature = reloaded ? CHANGED_OUTPUT_TEMPERATURE : INITIAL_OUTPUT_TEMPERATURE;
        StringBuilder diagnostic = new StringBuilder("heat hatch wait expected input=")
                .append(expectedInputHu).append("HU/").append(expectedInputTemperature)
                .append("K output=").append(expectedOutputHu).append("HU/")
                .append(expectedOutputTemperature).append("K capacity=").append(HATCH_CAPACITY)
                .append(" maxTemperature=").append(HATCH_MAX_TEMPERATURE).append("; ");
        HeatHatchMachine input = readyHatch(minecraft, inputPos, false, diagnostic);
        HeatHatchMachine output = readyHatch(minecraft, outputPos, true, diagnostic);
        if (input == null || output == null) {
            heatHatchDiagnostic = diagnostic.toString();
            return false;
        }
        boolean containersDistinct = input.getHeatContainer() != output.getHeatContainer();
        boolean inputLive = input.getHeatContainer().getMachine() == input;
        boolean outputLive = output.getHeatContainer().getMachine() == output;
        boolean inputValues = hasExactState(input, expectedInputHu, expectedInputTemperature);
        boolean outputValues = hasExactState(output, expectedOutputHu, expectedOutputTemperature);
        BlockEntity inputEntity = minecraft.level.getBlockEntity(inputPos);
        BlockEntity outputEntity = minecraft.level.getBlockEntity(outputPos);
        boolean newIdentity = true;
        String identity = "";
        if (reloaded) {
            boolean oldInputRemoved = initialInputEntity != null && initialInputEntity.isRemoved();
            boolean oldOutputRemoved = initialOutputEntity != null && initialOutputEntity.isRemoved();
            boolean inputIdentityNew = initialInputEntity != null && inputEntity != initialInputEntity;
            boolean outputIdentityNew = initialOutputEntity != null && outputEntity != initialOutputEntity;
            boolean inputContainerNew = firstInputContainer != null
                    && input.getHeatContainer() != firstInputContainer;
            boolean outputContainerNew = firstOutputContainer != null
                    && output.getHeatContainer() != firstOutputContainer;
            newIdentity = oldInputRemoved && oldOutputRemoved && inputIdentityNew && outputIdentityNew
                    && inputContainerNew && outputContainerNew;
            identity = " oldInputRemoved=" + oldInputRemoved + " oldOutputRemoved=" + oldOutputRemoved
                    + " inputIdentityNew=" + inputIdentityNew + " outputIdentityNew=" + outputIdentityNew
                    + " inputContainerNew=" + inputContainerNew + " outputContainerNew=" + outputContainerNew;
        }
        diagnostic.append("containersDistinct=").append(containersDistinct)
                .append(" inputLive=").append(inputLive).append(" outputLive=").append(outputLive)
                .append(" newIdentity=").append(newIdentity).append(identity)
                .append(" sameChunk=").append(new ChunkPos(controller))
                .append(" phase=").append(phase).append(" epoch=")
                .append(minecraft.level.getGameTime());
        heatHatchDiagnostic = diagnostic.toString();
        if (!containersDistinct || !inputLive || !outputLive
                || !inputValues || !outputValues || !newIdentity) {
            return false;
        }
        if (!reloaded) {
            initialInputEntity = inputEntity;
            initialOutputEntity = outputEntity;
            firstInputContainer = input.getHeatContainer();
            firstOutputContainer = output.getHeatContainer();
            TrackingProtocol.log("ASSERT initial heat hatches " + heatHatchDiagnostic);
        } else {
            TrackingProtocol.log("ASSERT reloaded heat hatches " + heatHatchDiagnostic);
        }
        return true;
    }

    private static HeatHatchMachine readyHatch(Minecraft minecraft, BlockPos position, boolean export,
            StringBuilder diagnostic) {
        BlockEntity entity = minecraft.level.getBlockEntity(position);
        MetaMachine machine = entity == null ? null : MetaMachine.getMachine(minecraft.level, position);
        if (!(machine instanceof HeatHatchMachine hatch) || hatch.isExport != export) {
            String actualExport = machine instanceof HeatHatchMachine actual
                    ? Boolean.toString(actual.isExport) : "n/a";
            diagnostic.append(position).append(" expectedExport=").append(export)
                    .append(" block=").append(minecraft.level.getBlockState(position))
                    .append(" entityClass=").append(entity == null ? "null" : entity.getClass().getName())
                    .append(" machineClass=").append(machine == null ? "null" : machine.getClass().getName())
                    .append(" actualExport=").append(actualExport).append("; ");
            return null;
        }
        diagnostic.append("observed ").append(position).append(" ").append(describe(hatch)).append("; ");
        return hatch;
    }

    private static boolean hasExactState(HeatHatchMachine hatch, long expectedHu, int expectedTemperature) {
        HeatContainer container = hatch.getHeatContainer();
        return container.getHeatStored() == expectedHu
                && container.getTemperature() == expectedTemperature
                && container.getHeatCapacity() == HATCH_CAPACITY
                && container.getMaxTemperature() == HATCH_MAX_TEMPERATURE;
    }

    private static String describe(HeatHatchMachine hatch) {
        HeatContainer container = hatch.getHeatContainer();
        return "machine=" + hatch.getClass().getName() + " isExport=" + hatch.isExport
                + " stored=" + container.getHeatStored() + "HU temperature=" + container.getTemperature()
                + "K capacity=" + container.getHeatCapacity() + " maxTemperature="
                + container.getMaxTemperature();
    }

    private static boolean matchesExpectedResponse(CompoundTag response, BlockPos position, boolean expectedError) {
        return response != null
                && response.contains("hasError")
                && response.getBoolean("hasError") == expectedError
                && response.contains("x") && response.contains("y") && response.contains("z")
                && response.getInt("x") == position.getX()
                && response.getInt("y") == position.getY()
                && response.getInt("z") == position.getZ();
    }

    private static void requestServerData() {
        if (++requestTicks % 10 != 0) {
            return;
        }
        BlockAccessorClientHandler handler = new BlockAccessorClientHandler();
        if (handler.shouldRequestData(accessor)) {
            handler.requestData(accessor);
        }
    }

    private static boolean hasTargetChunk(Minecraft minecraft, BlockPos position) {
        return minecraft.level.getChunkSource().getChunk(
                position.getX() >> 4, position.getZ() >> 4, ChunkStatus.FULL, false) != null;
    }

    private static void aimAtController(Minecraft minecraft, BlockPos position) {
        Vec3 delta = Vec3.atCenterOf(position).subtract(minecraft.player.getEyePosition());
        minecraft.player.setYRot((float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90));
        minecraft.player.setXRot((float) -Math.toDegrees(
                Math.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z))));
        minecraft.setCameraEntity(minecraft.player);
    }
}
