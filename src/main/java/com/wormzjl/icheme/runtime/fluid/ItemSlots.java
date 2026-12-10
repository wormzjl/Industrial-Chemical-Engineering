package com.wormzjl.icheme.runtime.fluid;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A solid fire's item slots (batch 2026-12-09-boiler-revision, D7), a fact of its still or boiler unit: its {@link #FUEL}
 * fuel slots and its {@link #ASH} ash slots, each an item stack as SNBT ("" for an empty slot), and the pit's ash under one
 * item, kg ({@link AshPit}). The first fuel slot is the unit's saved {@code fuelStack}; the rest were appended in facts
 * schema 37.
 */
public record ItemSlots(List<String> fuel, List<String> ash, double ashKg) {
    public static final int FUEL = 3, ASH = 2;
    /** Empty slots and an empty pit. */
    public static final ItemSlots EMPTY = new ItemSlots(List.of("", "", ""), List.of("", ""), 0);

    public ItemSlots {
        fuel = List.copyOf(fuel);ash = List.copyOf(ash);
        if (fuel.size() != FUEL || ash.size() != ASH) throw new IllegalArgumentException("A solid fire has " + FUEL + " fuel slots and " + ASH + " ash slots");
        if (!(ashKg >= 0 && ashKg < AshPit.ITEM_KG)) throw new IllegalArgumentException("A pit's ash under one item: 0 to under " + AshPit.ITEM_KG + " kg");
    }

    /** Slots holding {@code first} in the first fuel slot and nothing else; null for a null stack (a unit with no slots). */
    static ItemSlots of(String first) {
        return first == null ? null : EMPTY.withFuel(0, first);
    }

    /** The first fuel slot: the unit's saved {@code fuelStack}. */
    public String first() {
        return fuel.getFirst();
    }

    /** Slot {@code slot} of {@link #FUEL} fuel slots then {@link #ASH} ash slots. */
    public String stack(int slot) {
        return slot < FUEL ? fuel.get(slot) : ash.get(slot - FUEL);
    }

    public ItemSlots withStack(int slot, String stack) {
        return slot < FUEL ? withFuel(slot, stack) : withAsh(slot - FUEL, stack);
    }

    public ItemSlots withFuel(int slot, String stack) {
        var list = new ArrayList<>(fuel);list.set(slot, Objects.requireNonNull(stack));
        return new ItemSlots(list, ash, ashKg);
    }

    public ItemSlots withAsh(int slot, String stack) {
        var list = new ArrayList<>(ash);list.set(slot, Objects.requireNonNull(stack));
        return new ItemSlots(fuel, list, ashKg);
    }

    public ItemSlots withAshKg(double value) {
        return new ItemSlots(fuel, ash, value);
    }
}
