package dev.stellarquantum.steam.dedicatedtest;

import java.io.IOException;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.impl.BlockAccessorClientHandler;
import snownee.jade.impl.ObjectDataCenter;
import snownee.jade.impl.Tooltip;
import snownee.jade.impl.WailaClientRegistration;
import snownee.jade.impl.config.PluginConfig;

final class HeatDiagnosticsTracking {
    private static final String UID = "stellar_quantum_steam:heat_diagnostics";
    private static final String PREFIX = "stellar_quantum_steam.jade.heat.";
    private static final double EYE_MAX_SQ = 25.0D;
    private static final int REQUEST_INTERVAL = 5;
    private static final int STALL_LIMIT = 400;

    private enum Target { HATCH, HEATER, PIPE, DONE }

    private static Target target = Target.HATCH;
    private static boolean afterReturn;
    private static int ticks;
    private static final BlockAccessorClientHandler HANDLER = new BlockAccessorClientHandler();

    private HeatDiagnosticsTracking() {}

    static boolean ready(Minecraft mc, BlockPos center, boolean reloaded) throws IOException {
        if (afterReturn != reloaded) {
            afterReturn = reloaded;
            target = Target.HATCH;
            ticks = 0;
        }
        if (target == Target.DONE) return true;
        BlockPos pos = switch (target) {
            case HATCH -> HeatDiagnosticsFixture.hatch(center);
            case HEATER -> HeatDiagnosticsFixture.heater(center);
            case PIPE -> HeatDiagnosticsFixture.pipe(center);
            default -> throw new AssertionError(target);
        };
        TrackingClient.aimAtController(mc, pos);
        var hitResult = mc.player.pick(5.0D, 1.0F, false);
        if (++ticks > STALL_LIMIT) {
            throw new AssertionError("Heat diagnostic target=" + target + " pos=" + pos + " hit=" + hitResult
                    + " eye=" + mc.player.getEyePosition() + " response=" + ObjectDataCenter.getServerData());
        }
        if (mc.player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > EYE_MAX_SQ
                || !(hitResult instanceof BlockHitResult hit) || !pos.equals(hit.getBlockPos())
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return false;
        BlockEntity be = mc.level.getBlockEntity(pos);
        if (be == null && target != Target.PIPE) return false;
        var accessor = WailaClientRegistration.INSTANCE.blockAccessor()
                .level(mc.level).player(mc.player).hit(hit).blockState(mc.level.getBlockState(pos))
                .blockEntity(be).serverConnected(true).requireVerification().build();
        ObjectDataCenter.set(accessor);
        if (target == Target.PIPE) {
            if (be != null || HANDLER.shouldRequestData(accessor)) {
                throw new AssertionError("Expected a stateless copper pipe at " + pos);
            }
            String text = renderTooltip(accessor);
            checkLine(text, "pipe_rating", true, 200, "0.05", 1000);
            checkLine(text, "rate_in", false, 0L);
            checkLine(text, "rate_out", false, 0L);
            TrackingProtocol.log("ASSERT real Jade pipe " + pos + " " + text);
            target = Target.DONE;
            return true;
        }
        if (!HANDLER.shouldRequestData(accessor)) throw new AssertionError("No Jade server provider at " + pos);
        CompoundTag data = ObjectDataCenter.getServerData();
        Expected expected = target == Target.HEATER ? new Expected(32, 673, 0, 0, 0, 640, false, true)
                : (afterReturn ? new Expected(2000, 450, 0, 0, 640, 0, false, false)
                        : new Expected(2048, 500, 140, 140, 640, 0, true, false));
        if (!matchesResponse(data, pos, be) || !accessor.verifyData(data)
                || !expected.matches(data.getCompound(UID))) {
            if (ticks % REQUEST_INTERVAL == 0) HANDLER.requestData(accessor);
            return false;
        }
        var snapshot = WailaClientRegistration.INSTANCE.blockAccessor()
                .from(accessor).serverData(data.copy()).build();
        String text = renderTooltip(snapshot);
        expected.assertTooltip(text);
        TrackingProtocol.log("ASSERT real Jade " + target + " reloaded=" + afterReturn + " " + pos + " " + text);
        target = target == Target.HATCH ? Target.HEATER : Target.PIPE;
        ticks = 0;
        return false;
    }

    private static boolean matchesResponse(CompoundTag response, BlockPos pos, BlockEntity be) {
        if (response == null || response.isEmpty()) {
            return false;
        }
        if (!response.contains("x", Tag.TAG_INT) || !response.contains("y", Tag.TAG_INT)
                || !response.contains("z", Tag.TAG_INT)) {
            return false;
        }
        int x = response.getInt("x");
        int y = response.getInt("y");
        int z = response.getInt("z");
        if (x != pos.getX() || y != pos.getY() || z != pos.getZ()) {
            return false;
        }
        String expectedId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).toString();
        if (!response.contains("id") || !response.getString("id").equals(expectedId)) {
            return false;
        }
        return response.contains(UID, Tag.TAG_COMPOUND);
    }

    private static String renderTooltip(BlockAccessor accessor) {
        List<IBlockComponentProvider> providers = WailaClientRegistration.INSTANCE
                .getBlockProviders(accessor.getBlock(), PluginConfig.INSTANCE::get).stream()
                .filter(p -> p.getUid().toString().equals(UID))
                .toList();
        if (providers.size() != 1) {
            throw new AssertionError("expected exactly one provider " + UID + ", found " + providers.size());
        }
        Tooltip tooltip = new Tooltip();
        providers.get(0).appendTooltip(tooltip, accessor, PluginConfig.INSTANCE);
        return tooltip.getMessage();
    }

    private record Expected(long stored, int temperature, long input, long output, long ratedIn, long ratedOut,
                            boolean full, boolean heater) {
        private static boolean number(CompoundTag tag, String key, int type, long value) {
            return tag.contains(key, type) && tag.getLong(key) == value;
        }

        boolean matches(CompoundTag root) {
            return number(root, "stored", Tag.TAG_LONG, stored) && number(root, "capacity", Tag.TAG_LONG, 2048)
                    && number(root, "temperature", Tag.TAG_INT, temperature) && number(root, "maxTemperature", Tag.TAG_INT, 673)
                    && number(root, "inputPerSecond", Tag.TAG_LONG, input) && number(root, "outputPerSecond", Tag.TAG_LONG, output)
                    && number(root, "ratedInput", Tag.TAG_LONG, ratedIn) && number(root, "ratedOutput", Tag.TAG_LONG, ratedOut)
                    && number(root, "fullInputHatch", Tag.TAG_BYTE, full ? 1 : 0)
                    && (heater ? number(root, "minimumExclusiveEu", Tag.TAG_LONG, 32) : !root.contains("minimumExclusiveEu"));
        }

        void assertTooltip(String text) {
            checkLine(text, "temperature", true, temperature, 673);
            checkLine(text, "stored", true, stored, 2048L);
            checkLine(text, "rate_in", true, input);
            checkLine(text, "rate_out", true, output);
            checkLine(text, "rated", true, ratedIn, ratedOut);
            checkLine(text, "full_input_hatch", full);
            checkLine(text, "heater_eu", heater, 32L);
        }
    }

    private static void checkLine(String text, String suffix, boolean present, Object... args) {
        String key = PREFIX + suffix;
        boolean exists = Language.getInstance().has(key);
        if (!exists) {
            throw new AssertionError("missing translation key " + key);
        }
        String expected = Component.translatable(key, args).getString();
        boolean found = text.contains(expected);
        if (found != present) {
            throw new AssertionError("line " + key + " present=" + found
                    + " expected=" + present + " in: " + text);
        }
    }
}
