package com.wormzjl.icheme.mixin;

import com.wormzjl.icheme.world.level.block.PipeRackBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** An exposed grid rack face can be climbed from the neighbouring block while the player pushes into it ({@link PipeRackBlock#ladderBeside}). */
@Mixin(LivingEntity.class)
public abstract class LivingEntityClimbMixin {
    @Shadow private Optional<BlockPos> lastClimbablePos;

    @Inject(method = "onClimbable", at = @At("RETURN"), cancellable = true)
    private void ichemeClimbRack(CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() || !((Object) this instanceof Player player) || player.isSpectator()) return;
        var rack = PipeRackBlock.ladderBeside(player);
        if (rack == null) return;
        lastClimbablePos = Optional.of(rack);
        result.setReturnValue(true);
    }
}
