package dev.aggressivespawners;

import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.ServerLevelAccessor;

public final class SpawnRules {
    private record Attempt(ServerLevelAccessor level, BlockPos pos) {}
    private static final ThreadLocal<Attempt> ACTIVE = new ThreadLocal<>();

    public static boolean check(ServerLevelAccessor level, BlockPos pos, boolean bypass, BooleanSupplier test) {
        Attempt previous = ACTIVE.get();
        ACTIVE.set(bypass ? new Attempt(level, pos.immutable()) : null);
        try {
            return test.getAsBoolean();
        } finally {
            if (previous == null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
    }

    public static boolean bypassDarkness(ServerLevelAccessor level, BlockPos pos) {
        Attempt attempt = ACTIVE.get();
        return attempt != null && attempt.level == level && attempt.pos.equals(pos);
    }

    // One snapshot per dimension. Track additions since the natural spawner counted mobs.
    private static final Map<NaturalSpawner.SpawnState, EnumMap<MobCategory, Integer>> EXTRA =
        new WeakHashMap<>();

    public static boolean add(ServerLevel level, Entity entity, BooleanSupplier spawn) {
        if (AggressiveSpawners.ignoreCap()) return spawn.getAsBoolean();
        var state = level.getChunkSource().getLastSpawnState();
        var category = entity.getClassification(true);
        if (state == null || category == MobCategory.MISC) return spawn.getAsBoolean();
        var counts = EXTRA.computeIfAbsent(state, s -> new EnumMap<>(MobCategory.class));
        int extra = counts.getOrDefault(category, 0);
        int cap = category.getMaxInstancesPerChunk() * state.getSpawnableChunkCount() / (17 * 17);
        if (state.getMobCategoryCounts().getInt(category) + extra >= cap) return false;
        counts.put(category, extra + 1);
        boolean added = false;
        try {
            added = spawn.getAsBoolean();
            return added;
        } finally {
            if (!added) counts.merge(category, -1, Integer::sum);
        }
    }
}
