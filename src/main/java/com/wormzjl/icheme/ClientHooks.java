package com.wormzjl.icheme;

import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * The client's hooks for common code. A common class that must reach a client-only class calls {@link #client()} behind its
 * own {@code level.isClientSide()} guard; the hooks are no-ops until the client's setup ({@code IChemEClient.setup}) installs
 * the client's calls ({@code client.ClientHookCalls}), so a dedicated server never loads a client class through them.
 */
public final class ClientHooks {
    private ClientHooks() {
    }

    /** What common code asks of the client. Each default does nothing (a dedicated server, or before the client's setup). */
    public interface Calls {
        /** A data socket host loaded or changed on the client: its socket is drawn and aimed at. */
        default <T extends BlockEntity & DataPort.Owner> void socketLoaded(T host) {
        }

        /** A data socket host left the client's level. */
        default void socketUnloaded(BlockEntity host) {
        }

        /** A level's socket hosts changed: the sockets are gathered again on the next draw. */
        default void socketsChanged(Level level) {
        }

        /** An alarm beacon loaded or changed on the client: its horn may sound. */
        default void beaconTracked(AlarmBeaconBlockEntity beacon) {
        }

        /** An alarm beacon left the client's level. */
        default void beaconForgotten(AlarmBeaconBlockEntity beacon) {
        }

        /** A right-click on the display wall panel at {@code pos}, {@code settings} when sneaking; false: the click passes. */
        default boolean wallUsed(BlockPos pos, boolean settings) {
            return false;
        }

        /** Whether a key press ({@code keyCode}, {@code scanCode}) is the bound Field Guide key. */
        default boolean guideKey(int keyCode, int scanCode) {
            return false;
        }

        /** Whether a mouse button is the bound Field Guide key. */
        default boolean guideMouse(int button) {
            return false;
        }

        /** The Field Guide key's name as the player bound it; null while it is unbound. */
        default @Nullable Component guideKeyName() {
            return null;
        }

        /** Opens the Field Guide's Items view on {@code itemId} over the open screen, returning to it. */
        default void openItemGuide(String itemId) {
        }
    }

    private static volatile Calls client = new Calls() {
    };

    /** The client's calls; no-ops where none are installed. */
    public static Calls client() {
        return client;
    }

    /** Installs the client's calls, once, from the client's setup. */
    public static void install(Calls calls) {
        client = Objects.requireNonNull(calls);
    }
}
