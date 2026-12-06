package com.wormzjl.icheme;

import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.ModelledBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.PollutionMonitorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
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

        /** Opens the Field Guide where the player left it. */
        default void openGuide() {
        }

        /** Opens the Field Guide at the page {@code id}. */
        default void openGuidePage(String id) {
        }

        /** Opens the equipment constructor's screen for the block at {@code position}. */
        default void openConstructor(BlockPos position) {
        }

        /** A pollution monitor loaded or changed on the client: its socket is drawn and aimed at. */
        default void monitorLoaded(PollutionMonitorBlockEntity monitor) {
        }

        /** A pollution monitor left the client's level. */
        default void monitorUnloaded(PollutionMonitorBlockEntity monitor) {
        }

        /** A display wall panel loaded or changed on the client: its wall is gathered again. */
        default void wallPanelLoaded(DisplayPanelBlockEntity panel) {
        }

        /** A display wall panel left the client's level. */
        default void wallPanelUnloaded(DisplayPanelBlockEntity panel) {
        }

        /** A shaft source loaded at {@code position} on the client: its spinning line is found. */
        default void rotationDiscovered(BlockPos position) {
        }

        /** A cell whose moving parts may sound loaded or changed on the client. */
        default void moverTracked(BlockEntity cell) {
        }

        /** A cell whose moving parts may sound left the client's level. */
        default void moverForgotten(BlockEntity cell) {
        }

        /** An equipment cell loaded or changed on the client: its driver sound and process effects follow it. */
        default void shellTracked(EquipmentShellBlockEntity cell) {
        }

        /** An equipment cell left the client's level: its driver sound and process effects stop. */
        default void shellForgotten(EquipmentShellBlockEntity cell) {
        }

        /** An equipment cell's wall started weeping on the client. */
        default void weepsTracked(EquipmentShellBlockEntity cell) {
        }

        /** An equipment cell's wall stopped weeping, or the cell left the client's level. */
        default void weepsForgotten(EquipmentShellBlockEntity cell) {
        }

        /** The instruments drawn at {@code position} are dropped, with their cached readings. */
        default void instrumentsForgotten(BlockPos position) {
        }

        /** The sight glass drawn at {@code position} is dropped. */
        default void sightGlassForgotten(BlockPos position) {
        }

        /** Whether a click on the valve at {@code position} hit its lever or wheel and started a turn there. */
        default boolean valveClicked(Level level, BlockPos position, BlockState state) {
            return false;
        }

        /** The valve at {@code position} turns towards {@code target} in every client in range. */
        default void valveTurned(Level level, BlockPos position, BlockState state, int target) {
        }

        /** Whether a hand is turning the valve at {@code position}, so its lever is drawn apart from the chunk mesh. */
        default boolean valveApart(BlockPos position) {
            return false;
        }

        /** A pipe or fitting that reflects light loaded or changed on the client. */
        default void reflectionUpdated(ModelledBlockEntity entity) {
        }

        /** A pipe or fitting that reflects light left the client's level. */
        default void reflectionRemoved(ModelledBlockEntity entity) {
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
