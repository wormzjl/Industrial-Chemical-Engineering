package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.plant.column.Condition;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * An equipment alarm (batches 2026-11-09-furnace-fuel-power and 2026-11-09-flare-stack): a fired heater's, a flare's, a batch still's or a
 * powered unit's or a running column's, by name; the control system lists the active ones and reads each as a built-in input channel
 * ({@code alarm_<name>}, 1 active, 0 clear). Its text is the status word, kept in English.
 */
public enum EquipmentAlarm {
    NO_POWER("NO POWER"), NO_FUEL("NO FUEL"), LOW_FUEL("LOW FUEL"), NOT_COMBUSTIBLE("FUEL NOT COMBUSTIBLE"),
    FLAME_OUT("FLAME OUT"), OVER_CAPACITY("OVER CAPACITY"), BLOCKED("BLOCKED"),
    // A batch still's (batch 2026-11-09-batch-distiller, W3).
    OVERHEAT("OVERHEAT"), BOIL_DRY("BOIL DRY"), FLOODING("FLOODING"), COOLING_LIMITED("COOLING LIMITED"),
    // A chimney's (batch 2026-11-10-chimney): nothing drawn while gas stands at its inlet.
    NO_DRAFT("NO DRAFT"),
    // A running column's (batch 2026-11-10-column-failure-modes, W6.1).
    LOW_FEED("LOW FEED"), LOW_STEAM("LOW STEAM"), HEATING_LIMITED("HEATING LIMITED"), OFF_TABLE("OFF TABLE"), UPSET("UPSET"),
    // A fluid converter's (batch 2026-11-12-fluid-conversion, W4): its status's four, and its tanks' level thresholds.
    NO_RULE("NO RULE"), OFF_SPEC("OFF SPEC"), SOURCE_EMPTY("SOURCE EMPTY"), DESTINATION_FULL("DESTINATION FULL"), LEVEL_HIGH("LEVEL HIGH"), LEVEL_LOW("LEVEL LOW"),
    // A flare's (batch 2026-11-28-engine-equipment-tweaks): hydrocarbon liquid reaches its tip.
    LIQUID_CARRYOVER("LIQUID CARRYOVER"),
    // A boiler unit's (steam generation batch, WP3): the blowdown at its most with the drum's dissolved salts over the target,
    // the blowdown line taking nothing, the drum above P_high.
    HIGH_TDS("HIGH DISSOLVED SOLIDS"), BLOWDOWN_HELD("BLOWDOWN HELD"), DRUM_PRESSURE_HIGH("DRUM PRESSURE HIGH"),
    // A solid fire's (batch 2026-12-09-boiler-revision, D7): its ash pit cannot take the next item's ash, so the fire takes none.
    ASH_FULL("ASH FULL"),
    // A trickle-bed reactor's (batch 2026-12-11-catalyst-trickle-bed, W4.3): its table's EXCURSION and PRESSURE_DROP_HIGH, its
    // cycle's HYDROGEN_SHORT, a zone's catalyst plugged in service, a zone's catalyst not sulfided.
    EXCURSION("TEMPERATURE EXCURSION"), PRESSURE_DROP_HIGH("PRESSURE DROP HIGH"), HYDROGEN_SHORT("HYDROGEN SHORT"),
    CATALYST_PLUGGED("CATALYST PLUGGED"), NOT_SULFIDED("CATALYST NOT SULFIDED"),
    // An adsorber set's (batch 2026-12-25-pressure-swing-adsorption, W3), each PurifierOperation.Notice of its name.
    NO_ADSORBENT("NO ADSORBENT"), LOW_CHARGE("LOW CHARGE"), ONE_BED("ONE BED"), SEQUENCER_STOPPED("SEQUENCER STOPPED"),
    TAIL_PRESSURE("TAIL PRESSURE HIGH"), CYCLE_REFUSED("CYCLE REFUSED"), NOT_HELD("GAS NOT HELD"), BED_LIFTING("BED LIFTING"),
    NO_NET_PRODUCT("NO NET PRODUCT"), LONGEST_STEP("LONGEST STEP"), SHORTEST_STEP("SHORTEST STEP");

    public final String text;

    EquipmentAlarm(String text) {
        this.text = text;
    }

    /** A fired heater's alarms, and a flare's. */
    public static final List<EquipmentAlarm> HEATER = List.of(NO_POWER, NO_FUEL, LOW_FUEL, NOT_COMBUSTIBLE), FLARE = List.of(FLAME_OUT, OVER_CAPACITY, BLOCKED, LIQUID_CARRYOVER);
    /** A batch still's alarms (batch 2026-11-09-batch-distiller): NO POWER for an electric one, NO FUEL for a fired one, ASH FULL for a solid one (D7). */
    public static final List<EquipmentAlarm> STILL = List.of(NO_POWER, NO_FUEL, OVERHEAT, BOIL_DRY, FLOODING, COOLING_LIMITED, ASH_FULL);
    /** A chimney's alarms (batch 2026-11-10-chimney): ABOVE RATING reads as OVER CAPACITY. */
    public static final List<EquipmentAlarm> CHIMNEY = List.of(OVER_CAPACITY, NO_DRAFT);
    /** A running column's alarms (batch 2026-11-10-column-failure-modes, W6.1). */
    public static final List<EquipmentAlarm> COLUMN = List.of(UPSET, OFF_TABLE, LOW_FEED, LOW_STEAM, BLOCKED, COOLING_LIMITED, HEATING_LIMITED, FLOODING, NO_POWER);
    /** A fluid converter's alarms (batch 2026-11-12-fluid-conversion, W4). */
    public static final List<EquipmentAlarm> CONVERTER = List.of(NO_RULE, OFF_SPEC, SOURCE_EMPTY, DESTINATION_FULL, LEVEL_HIGH, LEVEL_LOW);
    /**
     * A substation's alarms (batch 2026-12-01-control-system, brief 18): NO POWER when its store holds less than one tick of
     * its rated power, LEVEL LOW under {@link #LOW_BUFFER} of its capacity, OVER CAPACITY when its rated power cut a pass in
     * the last cadence ({@link ElectricStores#bufferAlarms}).
     */
    public static final List<EquipmentAlarm> BUFFER = List.of(NO_POWER, LEVEL_LOW, OVER_CAPACITY);
    /**
     * A boiler unit's alarms (steam generation batch, plan section 3.3): its own three, then those it reuses; a fuel burner's
     * NOT_COMBUSTIBLE is the fired heater's, for the same state (fuel arrives and gives no heat).
     */
    public static final List<EquipmentAlarm> BOILER = List.of(HIGH_TDS, BLOWDOWN_HELD, DRUM_PRESSURE_HIGH, LEVEL_LOW, BOIL_DRY, NO_FUEL, NO_POWER, NOT_COMBUSTIBLE, ASH_FULL, LOW_FUEL);
    /**
     * A trickle-bed reactor unit's alarms (W4.3), each raised while its page's conditions or its table's notices name it
     * ({@code FluidView.Reactor}).
     */
    public static final List<EquipmentAlarm> REACTOR = List.of(EXCURSION, PRESSURE_DROP_HIGH, HYDROGEN_SHORT, CATALYST_PLUGGED, NOT_SULFIDED);
    /** An adsorber set's alarms (batch 2026-12-25-pressure-swing-adsorption, W3), each raised while its page's list names it ({@code FluidView.Purifier.alarms}). */
    public static final List<EquipmentAlarm> ADSORBER = List.of(NO_ADSORBENT, LOW_CHARGE, ONE_BED, SEQUENCER_STOPPED, TAIL_PRESSURE, CYCLE_REFUSED, NOT_HELD, BED_LIFTING, NO_NET_PRODUCT, LONGEST_STEP, SHORTEST_STEP);
    /** The charge, a share of its capacity, under which a substation raises LEVEL LOW. */
    public static final double LOW_BUFFER = .2;

    /** The alarm a converter's status raises, or null: off, idle, balanced and converting raise none. */
    public static EquipmentAlarm of(Converters.Status status) {
        return switch (status) {
            case NO_RULE -> NO_RULE;
            case OFF_SPEC -> OFF_SPEC;
            case SOURCE_EMPTY -> SOURCE_EMPTY;
            case DESTINATION_FULL -> DESTINATION_FULL;
            case OFF, IDLE, BALANCED, CONVERTING -> null;
        };
    }

    /** The alarm a column's condition raises, or null: a pending solve, a refused set point and the notices raise none. */
    public static EquipmentAlarm of(Condition condition) {
        return switch (condition) {
            // An absorber's solvent under its set (batch 2026-12-25-amine-absorption).
            case FEED_SHORT, SOLVENT_SHORT -> LOW_FEED;
            case STEAM_SHORT, MOTIVE_SHORT -> LOW_STEAM;
            case PRODUCT_FULL -> BLOCKED;
            case COOLING_SHORT, PUMPAROUND_SHORT -> COOLING_LIMITED;
            case HEATING_SHORT -> HEATING_LIMITED;
            case FLOODING -> FLOODING;
            case NO_POWER -> NO_POWER;
            case SOLVE_REFUSED -> OFF_TABLE;
            // A passing column (L1 of batch 2026-11-17-column-cold-feed) makes no products: an upset.
            case CLOSURE, FROZEN, LEAKING, PASSING, UNTREATED -> UPSET;
            case OFF_TABLE, SETPOINT_REFUSED, ADVISORY, FEED_WATER_ROUTED, UNMETERED, HIGH_LOAD, TRAYS_FOULED, THIN_WALL, WEEPING, IDLE, FOAMING -> null;
        };
    }

    /** The alarms a column's conditions raise. */
    public static Set<EquipmentAlarm> column(List<Condition.Active> conditions) {
        var out = EnumSet.noneOf(EquipmentAlarm.class);
        for (var c : conditions) {
            // An absorber's trays flood and cut nothing: the notice of its load, over its limit.
            var alarm = c.condition() == Condition.HIGH_LOAD && c.value() > 1 ? FLOODING : of(c.condition());
            if (alarm != null) out.add(alarm);
        }
        return out;
    }
}
