package com.wormzjl.icheme.runtime.fluid;

/**
 * Who may move what through a solid fire's slots (batch 2026-12-09-boiler-revision, D7 and D8): {@link ItemSlots#FUEL} fuel
 * slots, then {@link ItemSlots#ASH} ash slots. Fuel goes in from the feeder's inlet or the player's feeder screen, fuel items
 * only; the player takes fuel back out. Ash leaves at the ash outlet or by the player's hand; nothing is put into an ash slot,
 * as a real ash pit fills only from the grate (main thread, 2026-12-09). No Minecraft class: the item ports, the feeder menu
 * and the tests read the same rules.
 */
public final class FeederRules {
    private FeederRules() {
    }

    /** The player at the feeder screen, or automation at the item ports (a hopper, a chute, a pipe of another mod). */
    public enum Who {PLAYER, AUTOMATION}

    /** Whether {@code who} may put an item into slot {@code slot}: a fuel slot and a {@code fuel} item, for either. */
    public static boolean mayInsert(int slot, boolean fuel, Who who) {
        return fuel && slot >= 0 && slot < ItemSlots.FUEL;
    }

    /** Whether {@code who} may take from slot {@code slot}: an ash slot for either, a fuel slot for the player only. */
    public static boolean mayExtract(int slot, Who who) {
        if (slot < 0 || slot >= ItemSlots.FUEL + ItemSlots.ASH) return false;
        return slot >= ItemSlots.FUEL || who == Who.PLAYER;
    }
}
