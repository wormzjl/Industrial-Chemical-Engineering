package com.wormzjl.icheme.science.plant.column;

import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * What a running column's cycle found (batch 2026-11-10-column-failure-modes, plan sections 1 and 2, W1): one constant per
 * failure, each in one {@link Rank} with one consequence. The status line, the Operation tab and the column's alarm
 * channels all read the list a cycle gives. Engine state: saved nowhere.
 */
public enum Condition {
    /** The feed account holds less than the set rate. */
    FEED_SHORT(Rank.LIMIT, "feed"),
    /** A steam account holds less than its ratio to the feed (rule B: as it comes; rule A: every input cut together). */
    STEAM_SHORT(Rank.LIMIT, "steam"),
    /** A product's buffer has less room than its make. */
    PRODUCT_FULL(Rank.LIMIT, "outlet"),
    /** The condenser's cooling water or its air face holds less than the duty. */
    COOLING_SHORT(Rank.LIMIT, "condenser"),
    /** The reboiler's utility holds less than its duty. */
    HEATING_SHORT(Rank.LIMIT, "reboiler"),
    /**
     * A pumparound cooler's sides take less than its duty: the cycle books what they take and the feed goes on (L2 of batch
     * 2026-11-17-column-cold-feed; a LIMIT before it). The index is the pumparound's, the value the share of its duty taken.
     */
    PUMPAROUND_SHORT(Rank.NOTICE, "pumparound"),
    /** The worst tray would pass its flood limit at the set feed. */
    FLOODING(Rank.LIMIT, "flooding"),
    /** A member's electric store is empty; the index is the member's. */
    NO_POWER(Rank.LIMIT, "power"),
    /** The state taken left a drift band: a solve is pending. The text is its trigger. */
    OFF_TABLE(Rank.OFF_TABLE, "off table"),
    /** The solve of the state taken failed; the old table runs. */
    SOLVE_REFUSED(Rank.OFF_TABLE, "solve refused"),
    /** The closure departs from the solved one, or the condenser would heat: the cycle takes nothing. */
    CLOSURE(Rank.TRIP, "upset"),
    /**
     * The cycle passes its feed to the bottoms at the feed's own energy (L1 of batch 2026-11-17-column-cold-feed): the
     * closed condenser would heat the overhead, or the state's solve stands refused. No steam is taken and no duty owed.
     * The text is the trip's.
     */
    PASSING(Rank.NOTICE, "passing"),
    /** The solve of the applied set points failed; the accepted ones stay. */
    SETPOINT_REFUSED(Rank.NOTICE, "set points refused"),
    /** What the accepted solve advised (V3's bounded texts). */
    ADVISORY(Rank.NOTICE, "advisory"),
    /** The feed's water did not enter as steam and follows the distillate. */
    FEED_WATER_ROUTED(Rank.NOTICE, "feed water"),
    /** An inlet has no molar mass to meter by and takes nothing. */
    UNMETERED(Rank.NOTICE, "unmetered"),
    /**
     * The worst tray stands at {@link #HIGH_LOAD_FRACTION} of its flood limit or more at the feed taken (W3.2); the value is
     * that fraction, the index the tray. A sign before {@link #FLOODING} binds, with no alarm.
     */
    HIGH_LOAD(Rank.NOTICE, "high load"),
    /**
     * The solve of the state taken found a product holding a crystal: a compound solidifies inside the column (owner D6 of
     * batch 2026-11-16-fouling-corrosion). The cycle takes nothing until a solve of the state taken shows none. The text names
     * the compound and the product.
     */
    FROZEN(Rank.TRIP, "frozen"),
    /**
     * The trays are fouled by the particles the column carries (plan section 13.1, WP8): fouling at
     * {@code ColumnWear.FOULED_FROM} or more. The value is the trays' capacity left, 0 to 1; the text says it.
     */
    TRAYS_FOULED(Rank.NOTICE, "trays fouled"),
    /** The wall has used half its corrosion allowance or more ({@code WallState.Stage.THIN}); the value is the share used. */
    THIN_WALL(Rank.NOTICE, "thin wall"),
    /** The wall has used nine tenths of its allowance or more ({@code WallState.Stage.WEEPING}); the value is the share used. */
    WEEPING(Rank.NOTICE, "weeping"),
    /**
     * The wall is through ({@code WallState.Stage.THROUGH}, plan section 13.1): the cycle takes nothing until the Equipment
     * Constructor repairs the stopped column. Derived from the saved wall loss at every cycle.
     */
    LEAKING(Rank.TRIP, "leaking"),
    /**
     * The steam ejector of a vacuum column gets less motive steam than it draws (batch 2026-12-22-test-world-vacuum-unit): it
     * holds that share of its vacuum, so the column takes that share of its feed. The text says what steam it needs.
     */
    MOTIVE_SHORT(Rank.LIMIT, "motive steam"),
    /**
     * An absorber's gas leaves as it came (batch 2026-12-25-amine-absorption): there is no solvent, or no solve stands yet and the
     * two pass each other. The text says which.
     */
    UNTREATED(Rank.NOTICE, "untreated"),
    /** An absorber has no gas to treat: its solvent, where there is one, runs down as it came. */
    IDLE(Rank.NOTICE, "idle"),
    /** An absorber's solvent account holds less than its set flow; the value is the share it holds. It takes what there is. */
    SOLVENT_SHORT(Rank.NOTICE, "solvent"),
    /** The solvent foams: its trays keep a share of their capacity, the value, 0 to 1; the text says what foams it. */
    FOAMING(Rank.NOTICE, "foaming"),
    /**
     * The gas line in front of an absorber stands under the column's own pressure there, so no gas enters: the text names both
     * pressures. The column's pressure is its design's.
     */
    LOW_LINE(Rank.NOTICE, "gas line");

    /** The flood fraction from which a cycle reports {@link #HIGH_LOAD}. */
    public static final double HIGH_LOAD_FRACTION = .85;

    /** The classes, in rising order: the phase is the highest present. */
    public enum Rank {
        NOT_READY, NOTICE, LIMIT, OFF_TABLE, TRIP
    }

    /** A free text's most characters. */
    public static final int MAX_TEXT = 256;
    /** A STEAM_SHORT's text under rule A: the steam cuts every input together. */
    public static final String RULE_A = "inputs cut together (rule A)";

    public final Rank rank;
    /** The status word, in English: a LIMIT's is the one the status line names ({@code LIMITED: <word>, N %}). */
    public final String word;

    Condition(Rank rank, String word) {
        this.rank = rank;
        this.word = word;
    }

    /**
     * A condition that holds.
     *
     * @param value a LIMIT's share of the set feed it allows (0 to 1), a TRIP's departure; 0 where none
     * @param index the port's or member's index, -1 for none
     * @param text  a bounded free text, empty where the constant says it all
     * @param outlet the product's physical port and draw index for {@link #PRODUCT_FULL}, distinct from its table index
     */
    public record Active(Condition condition, double value, int index, String text, @Nullable SplitTable.PortIndex outlet) {
        public Active {
            Objects.requireNonNull(condition, "condition");
            Objects.requireNonNull(text, "text");
            if (index < -1) throw new IllegalArgumentException("An index of -1 or more");
            if (outlet != null && (condition != PRODUCT_FULL || index < 0 || outlet.port().inlet() || outlet.index() < 0))
                throw new IllegalArgumentException("Invalid product outlet condition");
            if (text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT);
        }

        public Active(Condition condition, double value, int index, String text) {
            this(condition, value, index, text, null);
        }

        public Active(Condition condition, double value) {
            this(condition, value, -1, "");
        }

        public Active(Condition condition, String text) {
            this(condition, 0, -1, text);
        }
    }

    /**
     * The condition that binds in {@code conditions}: a TRIP, else the LIMIT with the lowest share, the first of equal ones
     * (the cycle lists them in the order it weighs them); null where neither holds.
     */
    public static @Nullable Active binding(List<Active> conditions) {
        Active out = null;
        for (var a : conditions) {
            if (a.condition().rank == Rank.TRIP) return a;
            if (a.condition().rank == Rank.LIMIT && (out == null || a.value() < out.value())) out = a;
        }
        return out;
    }

    /** The first condition {@code c} in {@code conditions}, or null. */
    public static @Nullable Active find(List<Active> conditions, Condition c) {
        for (var a : conditions) if (a.condition() == c) return a;
        return null;
    }
}
