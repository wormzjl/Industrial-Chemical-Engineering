package com.wormzjl.icheme.runtime.fluid;

import org.jetbrains.annotations.Nullable;

/**
 * An electrical substation's page as its store left it at the last cadence (batch 2026-12-01-control-system, brief 18,
 * step 6; read only), in SI: its rated power, W; its capacity and its content, J; its net power to the circuit over the
 * cadence, W (out less in, positive when it gives); and its three alarms as {@link ElectricStores#bufferAlarms} raises them.
 */
public record SubstationView(long unit, double ratedPower, double capacity, double stored, double power, boolean noPower, boolean levelLow, boolean overCapacity) {
    public SubstationView {
        if (unit <= 0 || !(ratedPower > 0) || !(capacity > 0) || !(stored >= 0) || !Double.isFinite(ratedPower + capacity + stored + power))
            throw new IllegalArgumentException("Invalid substation view");
    }

    /** The share of the capacity it holds, 0 to 1. */
    public double charge() {
        return Math.clamp(stored / capacity, 0, 1);
    }

    /** Buffer unit {@code unit}'s view from {@code stores}, or null where it has no store yet. A read. */
    public static @Nullable SubstationView of(ElectricStores stores, BufferUnit unit) {
        var store = stores.view(unit.id());
        if (store == null || store.kind() != ElectricStores.Kind.BUFFER || !(store.capacity() > 0)) return null;
        var alarms = stores.bufferAlarms(unit.id());
        return new SubstationView(unit.id(), unit.ratedPower(), store.capacity(), Math.max(0, store.joules()), store.power(),
                alarms.contains(EquipmentAlarm.NO_POWER), alarms.contains(EquipmentAlarm.LEVEL_LOW), alarms.contains(EquipmentAlarm.OVER_CAPACITY));
    }
}
