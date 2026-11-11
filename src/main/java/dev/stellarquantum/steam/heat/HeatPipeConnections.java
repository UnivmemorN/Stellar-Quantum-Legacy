package dev.stellarquantum.steam.heat;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Per-dimension wire-cutter edits. Untouched pipe faces follow their neighbours automatically. */
public final class HeatPipeConnections extends SavedData {
    private static final String DATA_NAME = "stellar_quantum_steam_heat_pipe_faces";

    private final Long2IntOpenHashMap masks = new Long2IntOpenHashMap();

    private HeatPipeConnections() {}

    public static HeatPipeConnections get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                HeatPipeConnections::load,
                HeatPipeConnections::new,
                DATA_NAME);
    }

    public boolean isClosed(BlockPos pos, Direction face) {
        return (masks.get(pos.asLong()) & (1 << face.get3DDataValue())) != 0;
    }

    public boolean isForcedOpen(BlockPos pos, Direction face) {
        return (masks.get(pos.asLong()) & (64 << face.get3DDataValue())) != 0;
    }

    public void setFace(BlockPos pos, Direction face, boolean closed, boolean forceOpen) {
        long key = pos.asLong();
        int bit = face.get3DDataValue();
        int closedMask = 1 << bit;
        int forcedMask = 64 << bit;
        int oldValue = masks.get(key);
        int newValue = oldValue & ~(closedMask | forcedMask);
        if (closed) {
            newValue |= closedMask;
        } else if (forceOpen) {
            newValue |= forcedMask;
        }
        if (newValue == oldValue) {
            return;
        }
        if (newValue == 0) {
            masks.remove(key);
        } else {
            masks.put(key, newValue);
        }
        setDirty();
    }

    public void remove(BlockPos pos) {
        if (masks.remove(pos.asLong()) != 0) {
            setDirty();
        }
    }

    private static HeatPipeConnections load(CompoundTag tag) {
        HeatPipeConnections data = new HeatPipeConnections();
        ListTag list = tag.getList("Pipes", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            long pos = entry.getLong("Pos");
            int faces = entry.getShort("Faces") & 0xfff;
            if (faces != 0) {
                data.masks.put(pos, faces);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (var faceMasks : masks.long2IntEntrySet()) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Pos", faceMasks.getLongKey());
            entry.putShort("Faces", (short) faceMasks.getIntValue());
            list.add(entry);
        }
        tag.put("Pipes", list);
        return tag;
    }
}
