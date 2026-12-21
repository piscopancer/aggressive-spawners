package dev.aggressivespawners;

import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import static dev.aggressivespawners.AggressiveSpawners.*;

public final class Hazards {
    private Hazards() {}

    public static void alert(ServerLevel level, Entity root, BlockPos center, int radius) {
        if (!SPEC.isLoaded() || !ALERT.get()) return;
        Vec3 origin = Vec3.atCenterOf(center);
        root.getSelfAndPassengers().forEach(entity -> {
            if (!(entity instanceof Mob mob) || !(mob instanceof Enemy) || mob.isNoAi()) return;
            level.players().stream()
                .filter(p -> p.isAlive() && !p.isCreative() && !p.isSpectator())
                .filter(p -> p.distanceToSqr(origin) <= (double)radius * radius && mob.canAttack(p))
                .min(Comparator.comparingDouble(p -> mob.distanceToSqr(p)))
                .ifPresent(mob::setTarget);
        });
    }

    private static boolean suitable(Player player) {
        return player.getMainHandItem().isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState());
    }

    static void miningSpeed(PlayerEvent.BreakSpeed event) {
        if (!event.getState().is(Blocks.SPAWNER) || !SPEC.isLoaded() || !HARD.get()
                || event.getEntity().isCreative()) return;
        // Vanilla spawner hardness 5, obsidian 50. Effective hardness here is 75.
        event.setNewSpeed(suitable(event.getEntity()) ? event.getNewSpeed() / 15f : 0f);
    }

    static void validateBreak(BlockEvent.BreakEvent event) {
        if (event.getState().is(Blocks.SPAWNER) && SPEC.isLoaded() && HARD.get()
                && !event.getPlayer().isCreative() && !suitable(event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    private static final class Blast extends DamageSource {
        Blast(ServerLevel level, Vec3 origin) {
            super(level.registryAccess().holderOrThrow(DamageTypes.EXPLOSION), origin);
        }

        @Override
        public Component getLocalizedDeathMessage(LivingEntity victim) {
            return Component.translatable("death.attack.aggressive_spawners.blast", victim.getDisplayName());
        }
    }

    public static void detonate(ServerLevel level, BlockPos pos) {
        if (!SPEC.isLoaded() || !EXPLODE.get()) return;
        Vec3 origin = Vec3.atCenterOf(pos);
        level.playSound(null, pos, SoundEvents.TOTEM_USE, SoundSource.BLOCKS, 4f, 0.75f);
        level.explode(null, new Blast(level, origin), null, origin, 10f, true, Level.ExplosionInteraction.TNT);
    }

    static void afterDamage(LivingDamageEvent.Post event) {
        if (!(event.getSource() instanceof Blast) || event.getEntity().level().isClientSide()) return;
        LivingEntity victim = event.getEntity();
        if (victim.isAlive()) {
            victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 160));
            victim.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 160));
        }
    }
}
