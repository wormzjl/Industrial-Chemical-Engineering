package com.wormzjl.icheme.mixin;

import com.mojang.blaze3d.platform.Window;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Keeps the window's GUI scale independent of the player's font choice: with Force Unicode Font on, vanilla's
 * {@code Window.calculateScale} rounds an odd scale up to the next even one (Auto 4 instead of 3 at 1280 by 720), on every
 * screen and in the Video Settings limit. The one exception to "nothing sets the GUI scale" (gui-creation rule 9): it sets no
 * scale, it removes the font's effect on the player's. Not required: if the method moves in a Minecraft or NeoForge update,
 * the injection is skipped and vanilla's rounding returns.
 */
@Mixin(Window.class)
public abstract class GuiScaleMixin {
    @ModifyVariable(method = "calculateScale(IZ)I", at = @At("HEAD"), argsOnly = true, require = 0)
    private boolean ichemeIgnoreUnicodeForGuiScale(boolean forceUnicode) {
        return false;
    }
}
