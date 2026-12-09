package com.destan.trafficengine.client.compat;

import com.destan.trafficengine.block.data.RoadBlock;
import com.destan.trafficengine.block.entity.ColoredBlockEntity;
import com.destan.trafficengine.util.LoadedRoadData;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import java.lang.reflect.Method;
import java.util.Optional;

/** Optional JourneyMap accessor. Cache API lookup, never construct entities on its map worker. */
public final class JourneyMapRoadData {
    private static final ClassValue<Optional<Method>> GET_CHUNK = accessor("getChunk");
    private static final ClassValue<Optional<Method>> HAS_LEVEL_CHUNK = accessor("hasLevelChunk");
    private static final ClassValue<Optional<Method>> GET_WORLD = accessor("getWorld");
    private static final ClassValue<Optional<Method>> GET_STATE = accessor("getBlockState");

    private JourneyMapRoadData() {}

    private static ClassValue<Optional<Method>> accessor(String name) {
        return new ClassValue<>() {
            @Override protected Optional<Method> computeValue(Class<?> type) {
                try { return Optional.of(type.getMethod(name)); }
                catch (NoSuchMethodException ignored) { return Optional.empty(); }
            }
        };
    }

    private static Object read(ClassValue<Optional<Method>> lookup, Object source) {
        if (source == null) return null;
        Method method = lookup.get(source.getClass()).orElse(null);
        if (method == null) return null;
        try {
            return method.invoke(source);
        } catch (ReflectiveOperationException ignored) {
            return null; // JourneyMap's weak chunk reference may have been discarded.
        }
    }

    public static ColoredBlockEntity road(Object chunkMetadata, Object blockMetadata, BlockPos pos) {
        if (!(read(GET_STATE, blockMetadata) instanceof BlockState state) || !(state.getBlock() instanceof RoadBlock)) return null;
        if (!Boolean.FALSE.equals(read(HAS_LEVEL_CHUNK, chunkMetadata))
                && read(GET_CHUNK, chunkMetadata) instanceof LevelChunk chunk) {
            ColoredBlockEntity entity = roadInChunk(chunk, state, pos);
            if (entity != null) return entity;
        }
        // JourneyMap's render snapshots don't contain block entities. Use the live
        // client data only for the same road state in the current, already-loaded chunk.
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && read(GET_WORLD, chunkMetadata) == level) {
            LevelChunk chunk = LoadedRoadData.chunk(level, pos);
            if (chunk != null) return roadInChunk(chunk, state, pos);
        }
        return null;
    }

    private static ColoredBlockEntity roadInChunk(LevelChunk chunk, BlockState state, BlockPos pos) {
        return chunk.getBlockState(pos) == state
                && LoadedRoadData.blockEntity(chunk, pos) instanceof ColoredBlockEntity entity ? entity : null;
    }

    public static void roadUpdated(Minecraft client, BlockPos pos) {
        ClientLevel level = client.level;
        if (level == null || Updates.BRIDGE == null
                || !(LoadedRoadData.blockState(level, pos).getBlock() instanceof RoadBlock)) return;
        if (Updates.level != level) {
            Updates.chunks.clear();
            Updates.level = level;
        }
        Updates.recordChunk(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
        if (!Updates.queued) {
            Updates.queued = true;
            client.tell(() -> {
                Updates.queued = false;
                if (Updates.level == client.level) Updates.invalidateChunks();
                else Updates.chunks.clear();
                Updates.level = null;
            });
        }
    }

    /** Client thread only. JourneyMap deduplicates its own render requests after this hand-off. */
    private static final class Updates {
        private static final int MAX_CHUNKS = 256;
        private static final RenderQueue BRIDGE = RenderQueue.find();
        private static final LongOpenHashSet chunks = new LongOpenHashSet();
        private static ClientLevel level;
        private static boolean queued;

        private static void recordChunk(long chunk) {
            if (!chunks.add(chunk)) return;
            if (chunks.size() >= MAX_CHUNKS) invalidateChunks();
        }

        private static void invalidateChunks() {
            if (chunks.isEmpty()) return;
            try {
                var pending = chunks.iterator();
                while (pending.hasNext()) BRIDGE.schedule.invoke(BRIDGE.monitor, pending.nextLong());
            } catch (ReflectiveOperationException ignored) {
                // The optional map mod can still refresh through normal block updates.
            } finally {
                chunks.clear();
            }
        }
    }

    private record RenderQueue(Object monitor, Method schedule) {
        private static RenderQueue find() {
            try {
                var type = Class.forName("journeymap.client.event.handlers.ChunkMonitorHandler", false,
                        JourneyMapRoadData.class.getClassLoader());
                Method schedule = type.getMethod("scheduleResetRenderTimes", long.class);
                return new RenderQueue(type.getMethod("getInstance").invoke(null), schedule);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }
    }
}
