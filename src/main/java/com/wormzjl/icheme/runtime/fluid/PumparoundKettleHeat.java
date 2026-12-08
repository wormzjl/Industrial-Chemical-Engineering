package com.wormzjl.icheme.runtime.fluid;

import java.util.Objects;

/**
 * The heat source of a boiler unit a column's pumparound heats (steam generation batch, plan section 3.5, WP6): a kettle in
 * steam service whose shell a running column holds as a pumparound's side ({@link ColumnOperation#serves}), or a drum heated
 * by {@link FluidDeviceSpec.Heater#COLUMN}. Its tube side is the column's, so no process island books into it. At its cycle
 * the unit asks the column what the pumparound owes it ({@link ColumnOperation#owed}) and takes the least of that, one cycle
 * at the duty's rate, and what the pumparound's stream gives cooled on its curve down to T_sat plus 5 K; nothing while T_sat
 * plus 5 K reaches the draw tray ({@link ColumnOperation#kettleTakes}). The take is booked on the column's debt
 * ({@link ColumnOperation#taken}). What it leaves stays owed in the pair's transit: the column's room fills and its cycle
 * books what the kettle takes (PUMPAROUND_SHORT), with no hold.
 *
 * <p>The T_sat read is the drum's at the unit's last cycle ({@link BoilerOperation#reading}). A unit with no reading yet (its first
 * cycle, the first after a load) takes nothing that cycle, and the heat stays owed for the next. A drum that boiled dry
 * (BOIL_DRY) or stands above {@code P_high} (DRUM_PRESSURE_HIGH, Q2) at its last cycle takes nothing either.
 *
 * <p>The order: the unit's cycle at {@code tau} waits for the column's cycle through {@code tau} ({@link #through},
 * {@link ColumnOperation#cycledThrough}); the column's cycle at {@code t} waits for the unit's takes dated before {@code t}
 * ({@link ColumnOperation.Kettles}). So a take depends on ticks only.
 */
public final class PumparoundKettleHeat implements BoilerOperation.Heat {
    private final ColumnOperation columns;
    private final BoilerOperation boilers;

    public PumparoundKettleHeat(ColumnOperation columns,BoilerOperation boilers) {
        this.columns=Objects.requireNonNull(columns);this.boilers=Objects.requireNonNull(boilers);
    }

    /** Whether a column's pumparound heats unit {@code unit} (the units {@link BoilerOperation#columns} hands this source). */
    public boolean serves(long unit){return columns.serves(unit);}

    @Override public double give(long unit,FluidDeviceSpec.Heater heater,double wanted,long tick) {
        var reading=boilers.reading(unit);
        boolean stopped=reading==null||reading.alarms().contains(EquipmentAlarm.BOIL_DRY)||reading.alarms().contains(EquipmentAlarm.DRUM_PRESSURE_HIGH);
        double take=stopped?0:Math.min(Math.max(0,wanted),ColumnOperation.kettleTakes(columns.owed(unit,tick),reading.temperature()));
        columns.taken(unit,tick,take);
        return take;
    }
    /** Whether the column that owes unit {@code unit} has cycled through {@code tick}, so the unit's cycle there reads its due. */
    @Override public boolean through(long unit,FluidDeviceSpec.Heater heater,long tick){return columns.cycledThrough(unit,tick);}
}
