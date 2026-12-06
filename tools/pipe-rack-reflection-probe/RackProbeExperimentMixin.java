package com.wormzjl.icheme.mcpcompat.mixin;

import com.wormzjl.icheme.client.EquipmentReflectionRenderer;
import com.wormzjl.icheme.mcpcompat.RackProbeExperiment;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EquipmentReflectionRenderer.class, remap = false)
abstract class RackProbeExperimentMixin {
    @Inject(method = "setUp", at = @At("HEAD"))
    private static void bindProbe(ShaderInstance shader, RenderLevelStageEvent event, ClientLevel level, int range, CallbackInfo callback) {
        RackProbeExperiment.bind(shader, event.getCamera().getPosition());
    }
}
