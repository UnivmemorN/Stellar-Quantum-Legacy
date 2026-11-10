package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.capability.recipe.FluidRecipeCapability;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import com.gregtechceu.gtceu.api.recipe.RecipeCondition;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.integration.jade.provider.MultiblockStructureProvider;
import com.lowdragmc.lowdraglib.gui.widget.LabelWidget;
import com.lowdragmc.lowdraglib.gui.widget.WidgetGroup;
import dev.stellarquantum.steam.HeatHatchMachine;
import dev.stellarquantum.steam.PrimitiveCombustorMachine;
import dev.stellarquantum.steam.SteamRubberMaterials;
import dev.stellarquantum.steam.heat.HeatContainer;
import dev.stellarquantum.steam.heat.HeatRecipeCapability;
import dev.stellarquantum.steam.heat.TemperatureCondition;
import java.net.InetSocketAddress;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.commons.lang3.mutable.MutableInt;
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
    private static boolean nativeRecipeChecked;
    private static boolean coalChainRecipesChecked;
    private static boolean woodChainRecipesChecked;
    private static boolean evaporationLavaRecipesChecked;
    private static boolean electronicRecipesChecked;
    private static boolean survivalRecipesChecked;
    private static boolean circuitRecipesChecked;
    private static boolean pressureRecipesChecked;
    private static boolean phenolicRecipesChecked;
    private static BlockEntity initialProducerEntity;
    /** Last materialized heat-hatch state, reported by the bounded timeout. */
    private static String heatHatchDiagnostic = "heat hatch state not sampled yet";
    /** Last materialized producer state, reported by the bounded timeout. */
    private static String producerDiagnostic = "producer state not sampled yet";
    /** Last pressure-recipe readiness/diagnostic, reported by the bounded timeout. */
    private static String pressureDiagnostic = "pressure recipe state not sampled yet";
    /** Last phenolic-recipe readiness/diagnostic, reported by the bounded timeout. */
    private static String phenolicDiagnostic = "phenolic recipe state not sampled yet";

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
                throw new AssertionError(TrackingProtocol.read("server-fail") + "; " + heatHatchDiagnostic
                        + "; " + producerDiagnostic + "; " + pressureDiagnostic + "; "
                        + phenolicDiagnostic);
            }
            if (System.nanoTime() - STARTED_AT > 600_000_000_000L) {
                throw new AssertionError("Client timeout in " + phase + "; screen=" + minecraft.screen
                        + "; epoch=" + (minecraft.level == null ? "no-level" : minecraft.level.getGameTime())
                        + "; " + heatHatchDiagnostic + "; " + producerDiagnostic + "; "
                        + pressureDiagnostic + "; " + phenolicDiagnostic);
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
            if (HeatDiagnosticsTracking.ready(minecraft, position, phase == Phase.OBSERVE_RELOADED_STATE)) {
                observeMachineAndJade(minecraft, position);
            }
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
        BlockPos producerPos = TrackingProtocol.producerController(position);
        BlockPos producerOutputPos = TrackingProtocol.producerOutputHatch(position);
        BlockPos producerFuelPos = TrackingProtocol.producerFuelBus(position);
        if (!new ChunkPos(inputPos).equals(new ChunkPos(position))
                || !new ChunkPos(outputPos).equals(new ChunkPos(position))
                || !new ChunkPos(producerPos).equals(new ChunkPos(position))) {
            throw new AssertionError("Tracked fixtures are outside the target chunk: controller=" + position
                    + " input=" + inputPos + " output=" + outputPos + " producer=" + producerPos
                    + " phase=" + phase + " epoch=" + minecraft.level.getGameTime());
        }
        if (minecraft.level.getBlockEntity(position) != null
                || minecraft.level.getBlockEntity(inputPos) != null
                || minecraft.level.getBlockEntity(outputPos) != null
                || minecraft.level.getBlockEntity(producerPos) != null
                || minecraft.level.getBlockEntity(producerOutputPos) != null
                || minecraft.level.getBlockEntity(producerFuelPos) != null) {
            throw new AssertionError("Block entity survived chunk unload: controller="
                    + minecraft.level.getBlockEntity(position) + " input="
                    + minecraft.level.getBlockEntity(inputPos) + " output="
                    + minecraft.level.getBlockEntity(outputPos) + " producer="
                    + minecraft.level.getBlockEntity(producerPos) + " producerOutput="
                    + minecraft.level.getBlockEntity(producerOutputPos) + " producerFuel="
                    + minecraft.level.getBlockEntity(producerFuelPos) + " phase=" + phase
                    + " epoch=" + minecraft.level.getGameTime());
        }
        accessor = null;
        TrackingProtocol.log("ASSERT client chunk absent; target BE absent; heat hatch BEs absent="
                + "input=" + inputPos + ",output=" + outputPos + "; producer BE absent=" + producerPos
                + ",output=" + producerOutputPos + ",fuel=" + producerFuelPos + "; oldReferenceRemoved="
                + initialEntity.isRemoved() + " oldInputRemoved="
                + (initialInputEntity != null && initialInputEntity.isRemoved()) + " oldOutputRemoved="
                + (initialOutputEntity != null && initialOutputEntity.isRemoved()) + " oldProducerRemoved="
                + (initialProducerEntity != null && initialProducerEntity.isRemoved()) + "; player="
                + minecraft.player.position());
        TrackingProtocol.write("client-unloaded", "actual ClientChunkCache unload");
        phase = Phase.OBSERVE_RELOADED_STATE;
    }

    private static void assertElectricHeaterTexture(Minecraft minecraft, BlockPos pos, boolean disconnected) {
        var state = minecraft.level.getBlockState(pos);
        var model = minecraft.getBlockRenderer().getBlockModel(state);
        var data = model.getModelData(minecraft.level, pos, state, net.minecraftforge.client.model.data.ModelData.EMPTY);
        var sprites = new java.util.HashSet<String>();
        var random = net.minecraft.util.RandomSource.create(1234L);
        var heater = MetaMachine.getMachine(minecraft.level, pos);
        for (Direction face : new Direction[] { null, heater.getFrontFacing() }) {
            for (var quad : model.getQuads(state, face, random, data, null)) {
                sprites.add(quad.getSprite().contents().name().toString());
            }
        }
        String front = "stellar_quantum_steam:block/machines/electric_heater/overlay_front";
        String expected = disconnected ? front : front + "_active";
        String other = disconnected ? front + "_active" : front;
        if (!sprites.contains(expected) || !sprites.contains(expected + "_emissive")
                || sprites.contains(other) || sprites.contains(other + "_emissive")) {
            throw new AssertionError("Remote electric heater did not render " + expected + " at " + pos + ": " + sprites);
        }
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
        if (response.contains("stellar_quantum_steam:heat_diagnostics")) {
            throw new AssertionError("Non-thermal centrifuge returned heat diagnostics at " + position);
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
        if (!producerReady(minecraft, position, expectedError)) {
            return;
        }
        if (!ElectricHeaterTracking.matches(minecraft.level, position, expectedError)) return;
        assertElectricHeaterTexture(minecraft, ElectricHeaterTracking.position(position), expectedError);
        TrackingProtocol.log("ASSERT remote electric heater EU=" + (expectedError ? 0 : 32)
                + " HU=32 T=673 active=true powered=" + !expectedError
                + " front=" + (expectedError ? "normal" : "active"));
        TrackingProtocol.log("ASSERT remote ClientLevel formed=" + machine.isFormed()
                + " Jade hasError=" + expectedError + " target=" + position
                + " actualProviderTooltip=" + tooltip.getMessage()
                + " producerFrozen=" + producerDiagnostic);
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

    /**
     * Compares the real tracked producer machine against the explicit frozen server snapshot.
     *
     * <p>The server froze the combustor by unforming it, so burn progress, temperature, heat and
     * the throttle are stable and must be delivered by the normal chunk/block-entity sync path.
     * The heat/temperature readouts come from the machine's {@code @DescSynced} mirror, not from a
     * test-computed value: a client that always reports 293 K / 0 HU fails here.</p>
     */
    private static boolean producerReady(Minecraft minecraft, BlockPos controller, boolean reloaded)
            throws Exception {
        BlockPos pos = TrackingProtocol.producerController(controller);
        if (!hasTargetChunk(minecraft, pos)) {
            producerDiagnostic = "producer chunk not tracked yet at " + pos;
            return false;
        }
        BlockEntity entity = minecraft.level.getBlockEntity(pos);
        if (entity == null) {
            producerDiagnostic = "producer block entity not materialized at " + pos;
            return false;
        }
        MetaMachine raw = MetaMachine.getMachine(minecraft.level, pos);
        if (!(raw instanceof PrimitiveCombustorMachine machine)) {
            producerDiagnostic = "no PrimitiveCombustorMachine at " + pos + ": " + raw;
            return false;
        }
        String snapshotName = reloaded ? "producer-changed" : "producer-initial";
        if (!TrackingProtocol.has(snapshotName)) {
            producerDiagnostic = "frozen producer snapshot not written yet: " + snapshotName;
            return false;
        }
        Map<String, String> snapshot = TrackingProtocol.readProperties(snapshotName);
        long temperature = machine.getTemperature();
        long heat = machine.getHeatStored();
        long capacity = machine.getHeatCapacity();
        producerDiagnostic = "producer pos=" + pos + " formed=" + machine.isFormed()
                + " throttle=" + machine.getThrottle()
                + " workingEnabled=" + machine.isWorkingEnabled()
                + " burnProgress=" + machine.getBurnProgress()
                + " burnDuration=" + machine.getBurnDuration()
                + " burning=" + machine.isBurning()
                + " temperature=" + temperature + "K heat=" + heat + "/" + capacity
                + " excessFuel=" + machine.getExcessFuel()
                + " excessProjectedHeat=" + machine.getExcessProjectedHeat()
                + " currentHeatPerTick=" + machine.getCurrentHeatPerTick()
                + " snapshot=" + snapshotName;

        if (reloaded) {
            boolean oldRemoved = initialProducerEntity != null && initialProducerEntity.isRemoved();
            boolean newIdentity = initialProducerEntity != null && entity != initialProducerEntity;
            if (!oldRemoved || !newIdentity) {
                throw new AssertionError("Retracked producer did not get a fresh block entity: oldRemoved="
                        + oldRemoved + " newIdentity=" + newIdentity + "; " + producerDiagnostic);
            }
        } else {
            initialProducerEntity = entity;
        }

        requireSnapshot(snapshot, "formed", Boolean.toString(machine.isFormed()));
        requireSnapshot(snapshot, "throttle", Integer.toString(machine.getThrottle()));
        requireSnapshot(snapshot, "workingEnabled", Boolean.toString(machine.isWorkingEnabled()));
        requireSnapshot(snapshot, "burnProgress", Integer.toString(machine.getBurnProgress()));
        requireSnapshot(snapshot, "burnDuration", Integer.toString(machine.getBurnDuration()));
        requireSnapshot(snapshot, "burning", Boolean.toString(machine.isBurning()));
        requireSnapshot(snapshot, "temperature", Long.toString(temperature));
        requireSnapshot(snapshot, "heatStored", Long.toString(heat));
        requireSnapshot(snapshot, "heatCapacity", Long.toString(capacity));
        requireSnapshot(snapshot, "excessFuel", Integer.toString(machine.getExcessFuel()));
        requireSnapshot(snapshot, "excessProjectedHeat", Integer.toString(machine.getExcessProjectedHeat()));
        requireSnapshot(snapshot, "currentHeatPerTick", Integer.toString(machine.getCurrentHeatPerTick()));

        if (machine.isFormed()) {
            throw new AssertionError("Frozen producer must be unformed on the client: " + producerDiagnostic);
        }
        if (temperature <= PrimitiveCombustorMachine.ROOM_TEMPERATURE || heat <= 0L) {
            throw new AssertionError("Tracking client reads no real producer heat (temperature="
                    + temperature + "K heat=" + heat + " HU); the machine needs DescSynced heat/temperature "
                    + "readouts; " + producerDiagnostic);
        }
        if (machine.getBurnProgress() <= 0) {
            throw new AssertionError("Tracking client reads no real burn progress: " + producerDiagnostic);
        }
        if (!nativeRecipeChecked) {
            if (!nativeRecipeReady(minecraft)) {
                return false;
            }
            nativeRecipeChecked = true;
        }
        if (!coalChainRecipesChecked) {
            if (!coalChainRecipesReady(minecraft)) {
                return false;
            }
            coalChainRecipesChecked = true;
        }
        if (!woodChainRecipesChecked) {
            if (!woodChainRecipesReady(minecraft)) {
                return false;
            }
            woodChainRecipesChecked = true;
        }
        if (!evaporationLavaRecipesChecked) {
            if (!evaporationLavaRecipesReady(minecraft)) {
                return false;
            }
            evaporationLavaRecipesChecked = true;
        }
        if (!electronicRecipesChecked) {
            if (!electronicRecipesReady(minecraft)) {
                return false;
            }
            electronicRecipesChecked = true;
        }
        if (!survivalRecipesChecked) {
            if (!survivalRecipesReady(minecraft)) {
                return false;
            }
            survivalRecipesChecked = true;
        }
        if (!circuitRecipesChecked) {
            if (!circuitRecipesReady(minecraft)) {
                return false;
            }
            circuitRecipesChecked = true;
        }
        if (!pressureRecipesChecked) {
            if (!pressureRecipesReady(minecraft)) {
                return false;
            }
            pressureRecipesChecked = true;
        }
        if (!phenolicRecipesChecked) {
            if (!phenolicRecipesReady(minecraft)) {
                return false;
            }
            phenolicRecipesChecked = true;
        }
        TrackingProtocol.log("ASSERT " + (reloaded ? "reloaded" : "initial") + " producer "
                + producerDiagnostic);
        return true;
    }

    private static void requireSnapshot(Map<String, String> snapshot, String key, String actual) {
        String expected = snapshot.get(key);
        if (expected == null) {
            throw new AssertionError("Frozen producer snapshot is missing '" + key + "'");
        }
        if (!expected.equals(actual)) {
            throw new AssertionError("Client producer '" + key + "' is " + actual
                    + " but the frozen server snapshot is " + expected + "; " + producerDiagnostic);
        }
    }

    /**
     * Inspects the client-side copy of the real manager recipe and exercises the HU display hook.
     * The recipe must survive the datapack network round trip with its Long heat capability and
     * its TemperatureCondition, which also proves the client serializer found the capability.
     */
    private static boolean nativeRecipeReady(Minecraft minecraft) throws Exception {
        if (!TrackingProtocol.has("native-recipe-id")) {
            producerDiagnostic = "native HU recipe id not published yet";
            return false;
        }
        ResourceLocation id = ResourceLocation.parse(TrackingProtocol.read("native-recipe-id").trim());
        var raw = minecraft.level.getRecipeManager().byKey(id);
        if (raw.isEmpty()) {
            producerDiagnostic = "client recipe manager has not received " + id + " yet";
            return false;
        }
        if (!(raw.get() instanceof GTRecipe recipe)) {
            throw new AssertionError("Client stores native recipe " + id + " as "
                    + raw.get().getClass().getName() + " instead of a GTRecipe");
        }
        if (recipe.duration != 400) {
            throw new AssertionError("Client native recipe duration is " + recipe.duration + " instead of 400");
        }
        long heat = heatOf(recipe);
        if (heat != 30L) {
            throw new AssertionError("Client native recipe heat is " + heat
                    + " HU/t but the acid route declares 30 (the 573 K routes declare 14; 7 is the legacy "
                    + "placeholder), so the Long capability did not round-trip");
        }
        int temperature = temperatureOf(recipe);
        if (temperature != 673) {
            throw new AssertionError("Client native recipe temperature is " + temperature
                    + " K instead of the declared 673 K");
        }
        if (recipe.getInputEUt().getTotalEU() != 0L) {
            throw new AssertionError("Client native recipe still declares EU: "
                    + recipe.getInputEUt().getTotalEU());
        }
        if (!fluidOutput(recipe, SteamRubberMaterials.RAW_RUBBER_WHEY.getFluid(1000))) {
            throw new AssertionError("Client native recipe lost its 1000 mB whey output");
        }
        // Read the actual HU widget text, not just the recipe existence: the hook must add the
        // translated per-tick HU line, and its shared layout cursor must advance to that line so
        // a capability rendered later lays out below HU instead of on top of it.
        WidgetGroup group = new WidgetGroup(0, 0, 160, 80);
        MutableInt yOffset = new MutableInt(0);
        HeatRecipeCapability.CAP.addXEIInfo(group, 0, recipe,
                recipe.getTickInputContents(HeatRecipeCapability.CAP), true, true, yOffset);
        java.util.List<LabelWidget> labels = group.getWidgetsByType(LabelWidget.class);
        LabelWidget heatLabel = null;
        for (LabelWidget label : labels) {
            String text = labelText(label);
            if (text.contains("HU/t") && containsNumber(text, heat)) {
                heatLabel = label;
                break;
            }
        }
        if (heatLabel == null) {
            throw new AssertionError("The native HU recipe page added no LabelWidget with the localized '"
                    + heat + " HU/t' text (widgets=" + group.widgets.size() + ", labels="
                    + labelTexts(labels) + "); HeatRecipeCapability.addXEIInfo must emit the "
                    + "translated HU line");
        }
        if (yOffset.getValue() <= 0) {
            throw new AssertionError("HeatRecipeCapability.addXEIInfo did not advance the shared "
                    + "yOffset cursor (yOffset=" + yOffset.getValue() + "); a later capability would "
                    + "overlap the HU label at y=" + heatLabel.getPositionY());
        }
        if (yOffset.getValue() != heatLabel.getPositionY()) {
            throw new AssertionError("HeatRecipeCapability.addXEIInfo left the shared yOffset cursor at "
                    + yOffset.getValue() + " but drew the HU label at y=" + heatLabel.getPositionY()
                    + "; the cursor must be set to the actual drawn label position");
        }
        TrackingProtocol.log("ASSERT client native HU recipe id=" + id + " duration=" + recipe.duration
                + " heat=" + heat + "HU/t temperature=" + temperature + "K EU=0 whey=1000mB"
                + " huLabels=" + labels.size() + " heatLabelY=" + heatLabel.getPositionY()
                + " yOffset=" + yOffset.getValue());
        return true;
    }

    /**
     * Verifies the twelve new coal-chain native HU recipes in the recipe manager copy that the real
     * network round trip delivered to this client. The server has already asserted every entry
     * against the exact source declaration and published a canonical fingerprint; the client
     * requires each synced copy to match that fingerprint AND the shared exact declaration:
     * duration, HU/t, temperature, no EU at all and the complete fluid plus item output list.
     */
    private static boolean coalChainRecipesReady(Minecraft minecraft) throws Exception {
        if (!TrackingProtocol.has("coal-recipes")) {
            producerDiagnostic = "server coal-chain recipe fingerprints are not published yet";
            return false;
        }
        Map<String, String> serverFingerprints = TrackingProtocol.readProperties("coal-recipes");
        for (CoalRecipeSync.Spec spec : CoalRecipeSync.SPECS) {
            ResourceLocation id = CoalRecipeSync.id(spec);
            var raw = minecraft.level.getRecipeManager().byKey(id);
            if (raw.isEmpty()) {
                producerDiagnostic = "client recipe manager has not received " + id + " yet";
                return false;
            }
            if (!(raw.get() instanceof GTRecipe recipe)) {
                throw new AssertionError("Client stores coal-chain recipe " + id + " as "
                        + raw.get().getClass().getName() + " instead of a GTRecipe");
            }
            String expected = serverFingerprints.get("recipe." + spec.path());
            if (expected == null) {
                throw new AssertionError("Server coal-chain observation is missing 'recipe."
                        + spec.path() + "'");
            }
            String actual = CoalRecipeSync.fingerprint(recipe);
            if (!actual.equals(expected)) {
                throw new AssertionError("Synced coal-chain recipe " + id
                        + " differs from the server copy: client='" + actual
                        + "' server='" + expected + "'");
            }
            CoalRecipeSync.requireMatches(recipe, spec, "synced");
        }
        TrackingProtocol.log("ASSERT synced " + CoalRecipeSync.SPECS.size()
                + " new coal-chain native HU recipes: duration/HU/t/temperature/EU0 and complete "
                + "fluid+item outputs exact, server fingerprints identical");
        return true;
    }

    /**
     * Verifies the ten new wood-chain native HU recipes in the recipe manager copy that the real
     * network round trip delivered to this client. The server has already asserted every entry
     * against the exact source declaration and published a canonical fingerprint; the client
     * requires each synced copy to match that fingerprint AND the shared exact declaration:
     * duration, HU/t, temperature, no EU at all and the complete fluid plus item output list.
     */
    private static boolean woodChainRecipesReady(Minecraft minecraft) throws Exception {
        if (!TrackingProtocol.has("wood-recipes")) {
            producerDiagnostic = "server wood-chain recipe fingerprints are not published yet";
            return false;
        }
        Map<String, String> serverFingerprints = TrackingProtocol.readProperties("wood-recipes");
        for (WoodRecipeSync.Spec spec : WoodRecipeSync.SPECS) {
            ResourceLocation id = WoodRecipeSync.id(spec);
            var raw = minecraft.level.getRecipeManager().byKey(id);
            if (raw.isEmpty()) {
                producerDiagnostic = "client recipe manager has not received " + id + " yet";
                return false;
            }
            if (!(raw.get() instanceof GTRecipe recipe)) {
                throw new AssertionError("Client stores wood-chain recipe " + id + " as "
                        + raw.get().getClass().getName() + " instead of a GTRecipe");
            }
            String expected = serverFingerprints.get("recipe." + spec.path());
            if (expected == null) {
                throw new AssertionError("Server wood-chain observation is missing 'recipe."
                        + spec.path() + "'");
            }
            String actual = WoodRecipeSync.fingerprint(recipe);
            if (!actual.equals(expected)) {
                throw new AssertionError("Synced wood-chain recipe " + id
                        + " differs from the server copy: client='" + actual
                        + "' server='" + expected + "'");
            }
            WoodRecipeSync.requireMatches(recipe, spec, "synced");
        }
        TrackingProtocol.log("ASSERT synced " + WoodRecipeSync.SPECS.size()
                + " new wood-chain native HU recipes: duration/HU/t/temperature/EU0 and complete "
                + "fluid+item outputs exact, server fingerprints identical");
        return true;
    }

    /**
     * Verifies the four new evaporation/lava native HU recipes in the recipe manager copy that the
     * real network round trip delivered to this client. Each synced raw copy must match the
     * server's canonical fingerprint AND the shared exact declaration: duration, HU/t,
     * temperature, no EU, the complete raw item/fluid inputs and outputs, every content quantity,
     * chance, chance maximum and tier chance boost. The four salt entries remain four independent
     * 1-dust 5000/10000+500 contents; no converted runtime parallel/HU value is expected.
     */
    private static boolean evaporationLavaRecipesReady(Minecraft minecraft) throws Exception {
        if (!TrackingProtocol.has("evaporation-lava-recipes")) {
            producerDiagnostic = "server evaporation/lava recipe fingerprints are not published yet";
            return false;
        }
        Map<String, String> serverFingerprints =
                TrackingProtocol.readProperties("evaporation-lava-recipes");
        for (EvaporationLavaRecipeSync.Spec spec : EvaporationLavaRecipeSync.specs()) {
            ResourceLocation id = EvaporationLavaRecipeSync.id(spec);
            var raw = minecraft.level.getRecipeManager().byKey(id);
            if (raw.isEmpty()) {
                producerDiagnostic = "client recipe manager has not received " + id + " yet";
                return false;
            }
            if (!(raw.get() instanceof GTRecipe recipe)) {
                throw new AssertionError("Client stores evaporation/lava recipe " + id + " as "
                        + raw.get().getClass().getName() + " instead of a GTRecipe");
            }
            String expected = serverFingerprints.get("recipe." + spec.path());
            if (expected == null) {
                throw new AssertionError("Server evaporation/lava observation is missing 'recipe."
                        + spec.path() + "'");
            }
            String actual = EvaporationLavaRecipeSync.fingerprint(recipe);
            if (!actual.equals(expected)) {
                throw new AssertionError("Synced evaporation/lava recipe " + id
                        + " differs from the server copy: client='" + actual
                        + "' server='" + expected + "'");
            }
            EvaporationLavaRecipeSync.requireMatches(recipe, spec, "synced");
        }
        TrackingProtocol.log("ASSERT synced " + EvaporationLavaRecipeSync.specs().size()
                + " new evaporation/lava native HU recipes: raw input/output quantities, four "
                + "independent salt entries at 5000/10000+500, duration/HU/t/temperature/EU0 "
                + "exact, server fingerprints identical");
        return true;
    }

    /**
     * Verifies the nine new electronic-chain native HU recipes in the recipe manager copy that the
     * real network round trip delivered to this client: eight heat_electronic_processor recipes
     * plus the heat_chemical circuit-board recipe. Each synced raw copy must match the server's
     * canonical fingerprint AND the shared independent fixture: full id (no extra electronic/
     * segment), owning recipe type, duration, HU/t, temperature, no EU, and the complete raw item
     * and fluid input/output lists. The registered steam exhaust material is compared against the
     * server observation as well. Only raw recipe-manager data is asserted here; no runtime
     * client/server machine behavior is claimed.
     */
    private static boolean electronicRecipesReady(Minecraft minecraft) throws Exception {
        if (!TrackingProtocol.has("electronic-recipes") || !TrackingProtocol.has("steam-exhaust")) {
            producerDiagnostic = "server electronic recipe/material observations are not published yet";
            return false;
        }
        ElectronicRecipeSync.requireExpectedFixtureCount();
        Map<String, String> serverFingerprints =
                TrackingProtocol.readProperties("electronic-recipes");
        if (serverFingerprints.size() != ElectronicRecipeSync.expectedCount()) {
            throw new AssertionError("Server electronic observation publishes "
                    + serverFingerprints.size() + " fingerprints instead of "
                    + ElectronicRecipeSync.expectedCount());
        }
        Map<String, String> serverExhaust = TrackingProtocol.readProperties("steam-exhaust");
        for (ElectronicRecipeSync.Spec spec : ElectronicRecipeSync.specs()) {
            ResourceLocation id = ElectronicRecipeSync.id(spec);
            var raw = minecraft.level.getRecipeManager().byKey(id);
            if (raw.isEmpty()) {
                producerDiagnostic = "client recipe manager has not received " + id + " yet";
                return false;
            }
            if (!(raw.get() instanceof GTRecipe recipe)) {
                throw new AssertionError("Client stores electronic recipe " + id + " as "
                        + raw.get().getClass().getName() + " instead of a GTRecipe");
            }
            String expected = serverFingerprints.get("recipe." + spec.path());
            if (expected == null) {
                throw new AssertionError("Server electronic observation is missing 'recipe."
                        + spec.path() + "'");
            }
            String actual = ElectronicRecipeSync.fingerprint(recipe);
            if (!actual.equals(expected)) {
                throw new AssertionError("Synced electronic recipe " + id
                        + " differs from the server copy: client='" + actual
                        + "' server='" + expected + "'");
            }
            ElectronicRecipeSync.requireMatches(recipe, spec, "synced");
        }
        // After the visible set has fully arrived, the two old heat vacuum-tube fallbacks are an
        // explicit failed condition on this client's own manager: the permanently installed
        // pressure profile removes them in every launch. Checking it here (not before the loop)
        // keeps a partially delivered recipe list a retry instead of a premature failure.
        ElectronicRecipeSync.requirePressureRemovalVisible(minecraft.level.getRecipeManager(),
                "client");
        Map<String, String> localExhaust = ElectronicRecipeSync.steamExhaustObservation();
        if (!localExhaust.equals(serverExhaust)) {
            throw new AssertionError("Client STEAM_EXHAUST observation " + localExhaust
                    + " differs from the server observation " + serverExhaust);
        }
        TrackingProtocol.log("ASSERT synced " + ElectronicRecipeSync.expectedCount()
                + " new raw electronic native HU recipes (" + ElectronicRecipeSync.processorCount()
                + " heat_electronic_processor + " + ElectronicRecipeSync.CHEMICAL_COUNT
                + " heat_chemical, filtered pressure fallbacks="
                + ElectronicRecipeSync.removedCount()
                + "): full ids/types, duration, HU/t, temperature, EU0 and complete "
                + "raw item+fluid inputs/outputs exact, server fingerprints identical; "
                + "STEAM_EXHAUST gas 353 K identical " + localExhaust
                + "; raw recipe network sync only, no runtime client/server machine behavior claimed");
        return true;
    }

    /**
     * Verifies the survival-access workbench recipes in the recipe manager copy that the real
     * network round trip delivered to this client, and compares that observation with the
     * canonical server observation written by the other JVM.
     *
     * <p>{@link SurvivalRecipeSync#isReady} makes the check wait for the full synced recipe list
     * instead of failing on a partially delivered manager; once ready, the client requires each
     * of the thirty-two targets (18 heat ports + 8 controls/items + 4 large combustors + 2 steam
     * hatches) to resolve to exactly one shaped workbench recipe, item G's two suppressed dust
     * recycling ids to be absent, and the forward latex plus neighbouring polyethylene extractor
     * controls to remain loaded. The two steam hatches are additionally held to their exact
     * crafting ids, one-wide two-tall shape, single output and drum/casing vertical order on this
     * process's own manager. A fingerprint difference between the two distinct processes is a
     * failure, never a retry.</p>
     */
    private static boolean survivalRecipesReady(Minecraft minecraft) throws Exception {
        if (!TrackingProtocol.has("survival-recipes")) {
            producerDiagnostic = "server survival crafting observation is not published yet";
            return false;
        }
        if (!SurvivalRecipeSync.isReady(minecraft.level.getRecipeManager(),
                minecraft.level.registryAccess())) {
            producerDiagnostic = "client crafting recipe manager has not received all "
                    + SurvivalRecipeSync.EXPECTED_PATHS.size() + " survival crafts yet";
            return false;
        }
        Map<String, String> server = TrackingProtocol.readProperties("survival-recipes");
        Map<String, String> client = SurvivalRecipeSync.observe(
                minecraft.level.getRecipeManager(), minecraft.level.registryAccess());
        SurvivalRecipeSync.requireMatches(server, client);
        TrackingProtocol.log("ASSERT client and server effective crafting RecipeManagers agree on "
                + SurvivalRecipeSync.EXPECTED_PATHS.size() + " survival crafts (18 heat ports + 8 "
                + "controls/items + 4 large combustors + 2 steam hatches + 9 electric heaters): one shaped recipe each, "
                + "each heater has its own tier's four hex cables, four voltage coils and hull; "
                + "identical ids/counts/shapes; the two steam hatches carry exact ids, a one-wide "
                + "two-tall shape, single output and drum/casing vertical order; G "
                + "extractor/extract_latex_dust and extract_resin_dust absent on both sides; "
                + "forward latex and neighbouring polyethylene extractor controls present on both "
                + "sides");
        return true;
    }

    /**
     * Verifies the permanently installed circuit replacement on the recipe manager copy that the
     * real network round trip delivered to this client. The client is unflagged: the installed
     * recipe set must arrive from the dedicated server through the normal sync. The independent
     * client map is compared with the server's authoritative evidence map and persisted for the
     * server's PASS decision.
     */
    private static boolean circuitRecipesReady(Minecraft minecraft) throws Exception {
        if (!PressureTracking.clientReady(minecraft.level)) return false;
        if (!TrackingProtocol.has("circuit-recipes")) {
            producerDiagnostic = "server circuit recipe observation is not published yet";
            return false;
        }
        CircuitReplacementTracking.requireLocalMode("client");
        if (!CircuitReplacementTracking.isReady(minecraft.level)) {
            producerDiagnostic = "client effective recipe manager has not received the installed "
                    + "circuit recipe set yet";
            return false;
        }
        Map<String, String> server = TrackingProtocol.readProperties("circuit-recipes");
        Map<String, String> client = CircuitReplacementTracking.observe(minecraft.level, "client");
        CircuitReplacementTracking.requireMatches(server, client);
        TrackingProtocol.writeProperties("client-circuit-recipes", client);
        TrackingProtocol.log("ASSERT connected client circuit recipe manager matches the server "
                + "evidence map (" + client.size() + " entries); localReplacement="
                + CircuitReplacementTracking.localReplacementEnabled()
                + " mode=" + client.get("mode"));
        return true;
    }

    /**
     * Verifies the permanently installed bronze pressure profile on the recipe manager copy that
     * the real network round trip delivered to this client. The client is unflagged, so the
     * installed set must arrive from the dedicated server through the normal sync. The independent
     * client map is compared with the server's authoritative evidence map and persisted for the
     * server's PASS decision.
     */
    private static boolean pressureRecipesReady(Minecraft minecraft) throws Exception {
        if (!TrackingProtocol.has("pressure-recipes")) {
            pressureDiagnostic = "server pressure recipe observation is not published yet";
            return false;
        }
        PressureTrialTracking.requireLocalMode("client");
        PressureTrialTracking.Readiness readiness =
                PressureTrialTracking.readiness(minecraft.level);
        if (!readiness.ready()) {
            pressureDiagnostic = readiness.diagnostic();
            return false;
        }
        Map<String, String> server = TrackingProtocol.readProperties("pressure-recipes");
        Map<String, String> client = PressureTrialTracking.observe(minecraft.level, "client");
        PressureTrialTracking.requireMatches(server, client);
        TrackingProtocol.writeProperties("client-pressure-recipes", client);
        TrackingProtocol.log("ASSERT connected client pressure recipe manager matches the server "
                + "evidence map (" + client.size() + " entries, checks=" + readiness.checks()
                + ", failed=" + readiness.failed() + "); localPressure="
                + PressureTrialTracking.localPressureEnabled() + " mode=" + client.get("mode")
                + " handTube=" + client.get("hand-tube") + " removedHeatTubes="
                + client.get("removed.heatTubes") + " counts=" + client.get("count.crafting")
                + "/" + client.get("count.recipes") + "/" + client.get("count.removed"));
        return true;
    }

    /**
     * Verifies the optional phenolic trial on the recipe manager copy that the real network round
     * trip delivered to this unflagged client. The baseline manager must keep exactly the stock
     * wood+glue route and none of the new phenolic recipes; the trial manager must load every new
     * phenolic recipe and drop the stock route. The independent client map, including every
     * transmitted parameter fingerprint and removal state, is compared with the server's
     * authoritative evidence map and persisted for the server's PASS decision.
     */
    private static boolean phenolicRecipesReady(Minecraft minecraft) throws Exception {
        if (!TrackingProtocol.has("phenolic-recipes")) {
            phenolicDiagnostic = "server phenolic recipe observation is not published yet";
            return false;
        }
        boolean phenolic = PhenolicTrialTracking.expected();
        PhenolicTrialTracking.requireLocalMode(phenolic, "client");
        PressureTrialTracking.Readiness readiness =
                PhenolicTrialTracking.readiness(minecraft.level, phenolic);
        if (!readiness.ready()) {
            phenolicDiagnostic = readiness.diagnostic();
            return false;
        }
        Map<String, String> server = TrackingProtocol.readProperties("phenolic-recipes");
        Map<String, String> client =
                PhenolicTrialTracking.observe(minecraft.level, phenolic, "client");
        PhenolicTrialTracking.requireMatches(server, client);
        TrackingProtocol.writeProperties("client-phenolic-recipes", client);
        TrackingProtocol.log("ASSERT connected client phenolic recipe manager matches the server "
                + "evidence map (" + client.size() + " entries, checks=" + readiness.checks()
                + ", failed=" + readiness.failed() + "); localPhenolic="
                + PhenolicTrialTracking.localTrialEnabled() + " mode=" + client.get("mode")
                + " optional=" + client.get("count.optional") + " contract="
                + client.get("count.contract") + " removed=" + client.get("count.removed")
                + " stockWoodGlue=" + client.get("stock."
                + PhenolicTrialTracking.STOCK_WOOD_GLUE));
        return true;
    }

    /**
     * Localized texts of the labels actually added to the recipe page, for failure diagnostics.
     */
    private static String labelTexts(java.util.List<LabelWidget> labels) {
        StringBuilder text = new StringBuilder("[");
        for (int index = 0; index < labels.size(); index++) {
            if (index > 0) text.append(", ");
            text.append('\'').append(labelText(labels.get(index))).append('\'');
        }
        return text.append(']').toString();
    }

    private static boolean containsNumber(String text, long value) {
        return java.util.regex.Pattern.compile("(?<!\\d)" + value + "(?!\\d)").matcher(text).find();
    }

    /**
     * Reads the localized text of a {@link LabelWidget}. LDLib exposes no text getter: the text is
     * either a Component or a String supplier, both declared on LabelWidget itself (the same two
     * verified fields {@code EmiClientTest.labelText} reflects). No unrelated object graph is
     * walked.
     */
    private static String labelText(LabelWidget label) {
        try {
            java.lang.reflect.Field componentField = LabelWidget.class.getDeclaredField("component");
            componentField.setAccessible(true);
            Object component = componentField.get(label);
            if (component instanceof Component text) {
                return text.getString();
            }
            java.lang.reflect.Field supplierField = LabelWidget.class.getDeclaredField("textSupplier");
            supplierField.setAccessible(true);
            Object supplier = supplierField.get(label);
            if (supplier instanceof java.util.function.Supplier<?> textSupplier) {
                Object value = textSupplier.get();
                return value == null ? "" : value.toString();
            }
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Could not read a LabelWidget text field", failure);
        }
        return "";
    }

    private static long heatOf(GTRecipe recipe) {
        long total = 0L;
        for (var content : recipe.getTickInputContents(HeatRecipeCapability.CAP)) {
            Long amount = HeatRecipeCapability.CAP.of(content.content);
            if (amount != null) total += amount;
        }
        return total;
    }

    private static int temperatureOf(GTRecipe recipe) {
        int required = -1;
        for (RecipeCondition<?> condition : recipe.conditions) {
            if (condition instanceof TemperatureCondition temperature) {
                required = Math.max(required, temperature.getMinKelvin());
            }
        }
        return required;
    }

    private static boolean fluidOutput(GTRecipe recipe, net.minecraftforge.fluids.FluidStack wanted) {
        for (var content : recipe.getOutputContents(FluidRecipeCapability.CAP)) {
            var ingredient = FluidRecipeCapability.CAP.of(content.content);
            for (var stack : ingredient.getStacks()) {
                if (stack.isFluidStackIdentical(wanted)) return true;
            }
        }
        return false;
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

    static void aimAtController(Minecraft minecraft, BlockPos position) {
        Vec3 delta = Vec3.atCenterOf(position).subtract(minecraft.player.getEyePosition());
        minecraft.player.setYRot((float) (Math.toDegrees(Math.atan2(delta.z, delta.x)) - 90));
        minecraft.player.setXRot((float) -Math.toDegrees(
                Math.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z))));
        minecraft.setCameraEntity(minecraft.player);
    }
}
