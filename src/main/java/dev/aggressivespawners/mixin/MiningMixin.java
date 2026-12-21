package dev.aggressivespawners.mixin;

import dev.aggressivespawners.Hazards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerGameMode.class)
abstract class MiningMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    // Wait until removal succeeds, so cancelled breaks never trigger the blast.
    @Inject(method = "removeBlock", at = @At("RETURN"))
    private void aggressive_spawners$afterBreak(BlockPos pos, BlockState state, boolean harvest,
            CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && state.is(Blocks.SPAWNER) && !player.isCreative()) {
            Hazards.detonate(level, pos);
        }
    }
}
