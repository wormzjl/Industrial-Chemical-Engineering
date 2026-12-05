package com.wormzjl.icheme.mixin;

import com.mojang.blaze3d.platform.Window;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keeps the window's GUI scale independent of the player's font choice. */
@Mixin(Window.class)
public abstract class GuiScaleMixin {
    @ModifyVariable(method = "calculateScale(IZ)I", at = @At("HEAD"), argsOnly = true)
    private boolean ichemeIgnoreUnicodeForGuiScale(boolean forceUnicode) {
        return false;
    }
}
