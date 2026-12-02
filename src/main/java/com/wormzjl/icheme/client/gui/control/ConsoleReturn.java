package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.IChemE;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The console a page was opened from (batch 2026-12-01-control-system, brief 14, 6.3; no saved state): remembered at the press on
 * Open page; while it holds one, the device page, the machine page and a built-in controller's page show Back to console. Kept
 * while one of these screens follows another, or the console's own waits for its answer; dropped on the client tick when the player
 * is left with any other screen, or with none for longer than a menu change takes.
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class ConsoleReturn {
    /** A screen that keeps the console to return to. */
    public interface Keeps {
        boolean keepsConsoleReturn();
    }

    /** Ticks with no screen within which a menu change is still under way. */
    static final int GRACE = 20;

    private static @Nullable BlockPos console;
    private static @Nullable UUID panel;
    private static int bare;

    private ConsoleReturn() {}

    public static void remember(BlockPos pos, UUID id) {
        console = pos.immutable();
        panel = id;
        bare = 0;
    }

    /** The console's position to return to, or null. */
    public static @Nullable BlockPos console() {
        return console;
    }

    public static @Nullable UUID panel() {
        return panel;
    }

    public static void forget() {
        console = null;
        panel = null;
        bare = 0;
    }

    /** One client tick with {@code screen} shown: kept by a screen that keeps it, for {@link #GRACE} ticks with none, else dropped. */
    static void follow(@Nullable Object screen) {
        if (console == null) return;
        if (screen instanceof Keeps k && k.keepsConsoleReturn()) bare = 0;
        else if (screen == null && ++bare <= GRACE) return;
        else forget();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        follow(Minecraft.getInstance().screen);
    }
}
