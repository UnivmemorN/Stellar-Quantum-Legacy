package dev.stellarquantum.steam.dedicatedtest;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.steam.SteamParallelMultiblockMachine;
import com.gregtechceu.gtceu.integration.jade.provider.MultiblockStructureProvider;
import java.net.InetSocketAddress;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
    private static Phase phase = Phase.OBSERVE_INITIAL_STATE;
    private static BlockEntity initialEntity;
    private static BlockAccessor accessor;
    private static int requestTicks;
    private static boolean configuredWindow;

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
                throw new AssertionError(TrackingProtocol.read("server-fail"));
            }
            if (System.nanoTime() - STARTED_AT > 600_000_000_000L) {
                throw new AssertionError("Client timeout in " + phase + "; screen=" + minecraft.screen);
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
        if (minecraft.level.getBlockEntity(position) != null) {
            throw new AssertionError("Block entity survived chunk unload");
        }
        accessor = null;
        TrackingProtocol.log("ASSERT client chunk absent; target BE absent; oldReferenceRemoved="
                + initialEntity.isRemoved() + "; player="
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
