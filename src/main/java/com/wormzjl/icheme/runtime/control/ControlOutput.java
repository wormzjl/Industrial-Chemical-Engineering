package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.control.Dimension;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;

/**
 * A handle: a value a controller may set on a host, the mirror of a {@link ControlInput} (batch 2026-12-01-control-system,
 * CONTROL_SYSTEM_PLAN.md section 4). Its identity derives from its host and kind, as an equipment channel's does; it is
 * never saved. A column's steam inlet, side draw or pumparound handle carries its {@code index}, from 1 (control system brief
 * 17); every other handle 0.
 */
public record ControlOutput(UUID id, long host, Kind kind, int index) {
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
        GENERATOR_POWER(Dimension.POWER),
        /** A heat unit side's effort, 0 to 1, held as a manual setting: the bypass, the fans (brief 9). */
        HEAT_EFFORT(Dimension.FRACTION),
        /** An in-line pump's or compressor's run: on (1) or off (0) (brief 9). */
        MOVER_RUN(Dimension.STATE),
        /** An in-line pump's or compressor's set volume flow, m3/s (brief 9). */
        MOVER_FLOW(Dimension.VOLUME_FLOW),
        /** A running column's condenser temperature, K (brief 17). */
        COLUMN_CONDENSER(Dimension.TEMPERATURE),
        /** A running column's reflux ratio. */
        COLUMN_REFLUX(Dimension.NUMBER),
        /** A running column's reboiler duty, J per mol of feed. */
        COLUMN_REBOILER(Dimension.NUMBER),
        /** A running column's steam inlet {@code index}: mol of steam per mol of feed. */
        COLUMN_STEAM(Dimension.NUMBER),
        /** A running column's side draw {@code index}: mol drawn per mol of feed. */
        COLUMN_DRAW(Dimension.NUMBER),
        /** A running column's pumparound {@code index}: J per mol of feed, negative cooling. */
        COLUMN_PUMPAROUND(Dimension.NUMBER),
        /** A fluid converter's run: its saved mode (1) or off (0). */
        CONVERTER_RUN(Dimension.STATE),
        /** A fluid converter's most rate, m3/s. */
        CONVERTER_RATE(Dimension.VOLUME_FLOW),
        /** A desalter's pressure control set, Pa absolute. */
        DESALTER_PRESSURE(Dimension.PRESSURE),
        /** A desalter's interface height, m over its body bottom. */
        DESALTER_INTERFACE(Dimension.LEVEL),
        /** A desalter's crude feed rate, kg/s. */
        DESALTER_FEED(Dimension.MASS_FLOW),
        /** A desalter's wash ratio, a share of the crude by mass. */
        DESALTER_RATIO(Dimension.FRACTION),
        /** A boiler's drum set, Pa absolute (steam generation batch, plan 3.9): a plan lowers it, never above the stored set. */
        BOILER_PRESSURE(Dimension.PRESSURE),
        /** A boiler's blowdown target, the dissolved salts its drum water holds, kg/kg (500 to 5000 mg/kg). */
        BOILER_TDS(Dimension.FRACTION),
        /** A cooling tower's blowdown target, the dissolved salts its basin holds, kg/kg. */
        TOWER_TDS(Dimension.FRACTION),
        /**
         * A trickle-bed reactor's quench distributor {@code index} (batch 2026-12-11-catalyst-trickle-bed, W4.1): its valve's
         * flow set, kg/s, numbered by the distributor's place from the top (the distributor under zone {@code index}), one
         * handle for each that injects. A plan in force replaces the stored set; the valve's capacity bounds it at the read.
         */
        REACTOR_QUENCH(Dimension.MASS_FLOW),
        /**
         * An adsorber set's sequencer (batch 2026-12-25-pressure-swing-adsorption, W3), a plan each over its stored setting, which a
         * bed cycle takes when it starts: a bed's time on feed, s (read where a time ends the step).
         */
        ADSORBER_STEP_TIME(Dimension.NUMBER),
        /** An adsorber set's feed of a step, bed volumes (read where the feed's volume ends the step). */
        ADSORBER_STEP_FEED(Dimension.NUMBER),
        /** An adsorber set's purge ratio, the purge gas's volume over the step's feed volume. */
        ADSORBER_PURGE(Dimension.NUMBER),
        /** An adsorber set's sequencer: runs (1) or stopped (0). */
        ADSORBER_RUN(Dimension.STATE);

        final Dimension dimension;

        Kind(Dimension dimension) {
            this.dimension = dimension;
        }

        /** The dimension of the value its write takes. */
        public Dimension dimension() {
            return dimension;
        }

        /** Whether it is a shaft unit's handle, a drive's or a generator's (brief 8): its write is an order, not a law. */
        public boolean shaft() {
            return switch (this) {
                case DRIVE_RUN, DRIVE_SPEED, DRIVE_FLOW, DRIVE_PRESSURE, GENERATOR_RUN, GENERATOR_POWER -> true;
                default -> false;
            };
        }

        /** Whether it is a heat side's handle (brief 9): its outlet or its effort, one claim a side. */
        public boolean heat() {
            return this == HEAT_OUTLET || this == HEAT_EFFORT;
        }

        /** Whether it is a running column's set point (brief 17): a plan over the column's saved set points, with a band. */
        public boolean column() {
            return switch (this) {
                case COLUMN_CONDENSER, COLUMN_REFLUX, COLUMN_REBOILER, COLUMN_STEAM, COLUMN_DRAW, COLUMN_PUMPAROUND -> true;
                default -> false;
            };
        }

        /**
         * Whether it is one of several of its kind on a host, numbered from 1: a steam inlet, a side draw, a pumparound, a
         * reactor's quench distributor.
         */
        public boolean indexed() {
            return this == COLUMN_STEAM || this == COLUMN_DRAW || this == COLUMN_PUMPAROUND || this == REACTOR_QUENCH;
        }

        /**
         * Whether it is a set point the engine reads as a plan over its saved fact (brief 17): a column's, a converter's, a
         * desalter's, a boiler's, a tower's, a reactor's, an adsorber set's.
         */
        public boolean setpoint() {
            return column() || switch (this) {
                case CONVERTER_RUN, CONVERTER_RATE, DESALTER_PRESSURE, DESALTER_INTERFACE, DESALTER_FEED, DESALTER_RATIO,
                     BOILER_PRESSURE, BOILER_TDS, TOWER_TDS, REACTOR_QUENCH,
                     ADSORBER_STEP_TIME, ADSORBER_STEP_FEED, ADSORBER_PURGE, ADSORBER_RUN -> true;
                default -> false;
            };
        }

        /** Whether it is an in-line mover's handle (brief 9): its run or its set flow, an order. */
        public boolean mover() {
            return this == MOVER_RUN || this == MOVER_FLOW;
        }
    }

    public ControlOutput {
        Objects.requireNonNull(id);
        Objects.requireNonNull(kind);
        if (host <= 0 || (kind.indexed() ? index < 1 : index != 0)) throw new IllegalArgumentException("Invalid control output");
    }

    /** Host {@code host}'s handle of kind {@code kind}, with no index. */
    /**
     * Kinds a saved link may still name that no longer exist (batch 2026-12-09-boiler-revision: a boiler's firing limit, replaced
     * by its burners' on/off switch). A saved program's handle or a controller's hand value of one is dropped on load, logged
     * with its equipment; it never refuses the store.
     */
    public static final Set<String> RETIRED = Set.of("BOILER_LIMIT");

    public static ControlOutput of(long host, Kind kind) {
        return of(host, kind, 0);
    }

    /** Host {@code host}'s handle of kind {@code kind} number {@code index} (0 for none): the index follows the kind in its name. */
    public static ControlOutput of(long host, Kind kind, int index) {
        var name = "icheme:equipment-output:" + host + ":" + kind.name().toLowerCase(Locale.ROOT) + (index == 0 ? "" : ":" + index);
        return new ControlOutput(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), host, kind, index);
    }

    public Dimension dimension() {
        return kind.dimension;
    }
}
