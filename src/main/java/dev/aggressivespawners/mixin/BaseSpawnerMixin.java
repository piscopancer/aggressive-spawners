package dev.aggressivespawners.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.aggressivespawners.AggressiveSpawners;
import dev.aggressivespawners.SpawnRules;
import dev.aggressivespawners.Hazards;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.SpawnData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BaseSpawner;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import static dev.aggressivespawners.AggressiveSpawners.Option.*;

@Mixin(BaseSpawner.class)
abstract class BaseSpawnerMixin {
    @Shadow private int requiredPlayerRange;
    @Unique private int aggressive_spawners$spawned;

    @Unique
    private boolean aggressive_spawners$ordinary() {
        var owner = ((BaseSpawner)(Object)this).getOwner();
        return owner != null && owner.left().orElse(null) instanceof SpawnerBlockEntity block
            && block.getBlockState().is(Blocks.SPAWNER);
    }

    @Inject(method = "serverTick", at = @At("HEAD"))
    private void aggressive_spawners$reset(ServerLevel level, BlockPos pos, CallbackInfo ci) {
        aggressive_spawners$spawned = 0;
    }

    @WrapOperation(method = "serverTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/SpawnPlacements;checkSpawnRules(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/ServerLevelAccessor;Lnet/minecraft/world/entity/MobSpawnType;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)Z"))
    private boolean aggressive_spawners$placement(EntityType<?> type, ServerLevelAccessor level,
            MobSpawnType reason, BlockPos pos, RandomSource random, Operation<Boolean> original) {
        return SpawnRules.check(level, pos, aggressive_spawners$ordinary() && AggressiveSpawners.ignoreLight(),
            () -> original.call(type, level, reason, pos, random));
    }

    @WrapOperation(method = "serverTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/SpawnData$CustomSpawnRules;isValidPosition(Lnet/minecraft/core/BlockPos;Lnet/minecraft/server/level/ServerLevel;)Z"))
    private boolean aggressive_spawners$custom(SpawnData.CustomSpawnRules rules, BlockPos pos,
            ServerLevel level, Operation<Boolean> original) {
        return (aggressive_spawners$ordinary() && AggressiveSpawners.ignoreLight())
            || original.call(rules, pos, level);
    }

    @WrapOperation(method = "serverTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;tryAddFreshEntityWithPassengers(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean aggressive_spawners$count(ServerLevel level, Entity entity, Operation<Boolean> original) {
        boolean added = aggressive_spawners$ordinary()
            ? SpawnRules.add(level, entity, () -> original.call(level, entity))
            : original.call(level, entity);
        if (added) {
            aggressive_spawners$spawned++;
            if (aggressive_spawners$ordinary()) {
                var block = ((BaseSpawner)(Object)this).getOwner().left().orElseThrow();
                Hazards.alert(level, entity, block.getBlockPos(), ACTIVATION.resolve(requiredPlayerRange));
            }
        }
        return added;
    }

    // The vanilla loop re-reads spawnCount before every attempt.
    @ModifyExpressionValue(method = "serverTick", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/BaseSpawner;spawnCount:I"))
    private int aggressive_spawners$attempts(int original) {
        if (!aggressive_spawners$ordinary()) return original;
        return aggressive_spawners$spawned >= LIMIT.resolve(Integer.MAX_VALUE)
            ? 0 : ATTEMPTS.resolve(original);
    }

    @Redirect(method = "serverTick", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerLevel;noCollision(Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean aggressive_spawners$checkLight(ServerLevel level, AABB box) {
        int max = LIGHT.resolve(-1);
        if (max >= 0 && aggressive_spawners$ordinary()) {
            BlockPos feet = BlockPos.containing(box.getCenter().x, box.minY, box.getCenter().z);
            if (level.getBrightness(LightLayer.BLOCK, feet) > max) return false;
        }
        return level.noCollision(box);
    }

    @ModifyExpressionValue(method = "isNearPlayer", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/BaseSpawner;requiredPlayerRange:I"))
    private int aggressive_spawners$requiredPlayerRange(int original) {
        return aggressive_spawners$ordinary() ? ACTIVATION.resolve(original) : original;
    }

    @ModifyExpressionValue(method = "serverTick", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/BaseSpawner;spawnRange:I"))
    private int aggressive_spawners$spawnRange(int original) {
        return aggressive_spawners$ordinary() ? RANGE.resolve(original) : original;
    }

    @ModifyExpressionValue(method = "serverTick", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/BaseSpawner;maxNearbyEntities:I"))
    private int aggressive_spawners$maxNearbyEntities(int original) {
        return aggressive_spawners$ordinary() ? NEARBY.resolve(original) : original;
    }

    @ModifyExpressionValue(method = "delay", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/BaseSpawner;minSpawnDelay:I"))
    private int aggressive_spawners$minSpawnDelay(int original) {
        return aggressive_spawners$ordinary() ? MIN_DELAY.resolve(original) : original;
    }

    @ModifyExpressionValue(method = "delay", at = @At(value = "FIELD",
        target = "Lnet/minecraft/world/level/BaseSpawner;maxSpawnDelay:I"))
    private int aggressive_spawners$maxSpawnDelay(int original) {
        return aggressive_spawners$ordinary() ? MAX_DELAY.resolve(original) : original;
    }
}
