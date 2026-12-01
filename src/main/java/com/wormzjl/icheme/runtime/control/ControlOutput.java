package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.control.Dimension;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * A handle: a value a controller may set on a host, the mirror of a {@link ControlInput} (batch 2026-12-01-control-system,
 * CONTROL_SYSTEM_PLAN.md section 4). Its identity derives from its host and kind, as an equipment channel's does; it is
 * never saved.
 */
public record ControlOutput(UUID id, long host, Kind kind) {
    /** What a handle sets, with its dimension. */
    public enum Kind {
        /** A control valve's mass flow target. */
        VALVE_MASS_FLOW(Dimension.MASS_FLOW),
        /** A control valve's volume flow target. */
        VALVE_VOLUME_FLOW(Dimension.VOLUME_FLOW),
        /** A control valve's upstream pressure target. */
        VALVE_PRESSURE(Dimension.PRESSURE),
        /** An automated shutoff valve: open or closed. */
        VALVE_SWITCH(Dimension.STATE),
        /** A diverter valve: its straight outlet (off) or its first side (on). */
        DIVERTER_OUTLET(Dimension.STATE),
        /** A heat unit side's outlet temperature. */
        HEAT_OUTLET(Dimension.TEMPERATURE),
        /** A batch still's firing, 0 to 1. */
        STILL_FIRING(Dimension.FRACTION),
        /** A batch still's reflux ratio (+Infinity closed). */
        STILL_REFLUX(Dimension.NUMBER),
        /** A running column's feed rate, mol/s. */
        COLUMN_FEED(Dimension.NUMBER),
        /** A driver's run: armed to run (1) or stopped (0) (brief 8). */
        DRIVE_RUN(Dimension.STATE),
        /** A driver's set speed, rpm at its own shaft. */
        DRIVE_SPEED(Dimension.SPEED),
        /** A motor's or a creative motor's regulated casing's flow, m3/s: mode REGULATE_FLOW with this target. */
        DRIVE_FLOW(Dimension.VOLUME_FLOW),
        /** A motor's or a creative motor's regulated casing's discharge pressure, Pa: mode REGULATE_PRESSURE with this target. */
        DRIVE_PRESSURE(Dimension.PRESSURE),
        /** A generator's run: takes load (1) or none (0). */
        GENERATOR_RUN(Dimension.STATE),
        /** The most electric power a generator gives, W. */
        GENERATOR_POWER(Dimension.POWER);

        final Dimension dimension;

        Kind(Dimension dimension) {
            this.dimension = dimension;
        }

        /** Whether it is a shaft unit's handle, a drive's or a generator's (brief 8): its write is an order, not a law. */
        public boolean shaft() {
            return ordinal() >= DRIVE_RUN.ordinal();
        }
    }

    public ControlOutput {
        Objects.requireNonNull(id);
        Objects.requireNonNull(kind);
        if (host <= 0) throw new IllegalArgumentException("Invalid control output");
    }

    /** Host {@code host}'s handle of kind {@code kind}. */
    public static ControlOutput of(long host, Kind kind) {
        var id = UUID.nameUUIDFromBytes(("icheme:equipment-output:" + host + ":" + kind.name().toLowerCase(Locale.ROOT))
                .getBytes(StandardCharsets.UTF_8));
        return new ControlOutput(id, host, kind);
    }

    public Dimension dimension() {
        return kind.dimension;
    }
}
