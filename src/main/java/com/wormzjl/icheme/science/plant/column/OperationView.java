package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint.DesignHydraulics;
import com.wormzjl.icheme.science.equipment.Condensate;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * What a column's Operation tab shows (batch 2026-10-28-column-operation, C7, plan section 13): a snapshot of cached engine
 * data, read on the presentation bucket, never a solve. Minecraft-free; quantities in SI.
 *
 * @param phase      the column's state, said once on the message display: the highest rank of {@code conditions}
 * @param conditions what the last cycle and the solves found (W1): {@link #binding} cuts the throughput where {@code phase}
 *                   is {@link Phase#LIMITED}; a STEAM_SHORT with text is rule A; a SOLVE_REFUSED or SETPOINT_REFUSED a
 *                   refused solve, its table kept
 * @param alpha      the share of the set feed the last cycle took, 0 to 1
 * @param resolving  the trigger of the solve in flight, or null
 * @param engine     the engine's own status line, for the hover
 * @param running   the run switch's position
 * @param editable  whether set points can be applied: every column that can run, before its first run too (W7)
 * @param setpoints the set points the player requested (the design's where the column never ran)
 * @param accepted  the set points the table in force was solved at, where they differ from {@code setpoints} (W2), or null
 * @param streams   the ports, in the table's order: inlets, then products
 * @param duties    the duties the last cycle booked against the last solve's
 * @param solve     the table in force, or null before the first
 * @param wear      the trays' fouling and the wall (WP8 of batch 2026-11-16-fouling-corrosion), or null where the column has no unit
 * @param compositions the fluid compositions of the column's streams, with empty fractions where no fluid was sampled
 * @param airCondenser the air section's booked thermal duty, or null for a column without an air condenser
 * @param ejector the ejector's network readings, or null for a column without a steam ejector
 * @param sourPh    the sour water's pH at the last cycle (WP7c of batch 2026-11-16-solute-reaction-system), NaN where none was solved
 * @param bottom    the bottom's reaction site at the last cycle (WP7d), or null where none ran
 * @param contents  the streams' contents where they state tags (batch 2026-11-16-solute-reaction-system, the owner's 2026-11-22
 *                  "show the whole stream content below the composition"): the feed's held stock and each product's last
 *                  cycle, whole and per carrier; empty where none states tags
 * @param held      the set points a data-network controller holds (control system brief 17): each plan in force, SI, by its
 *                  entry's key ({@code condenser}, {@code reflux}, {@code reboiler}, {@code steam:j}, {@code draw:j},
 *                  {@code pumparound:j}, j from 0); empty for none. The saved set points stay in {@code setpoints}.
 * @param condensate where the condensate goes (batch 2026-12-25-amine-absorption): a column that returns all of it has no reflux ratio to show
 * @param water     whether its trays hold water by the table in force; false without one
 */
public record OperationView(Phase phase, List<Condition.Active> conditions, double alpha, @Nullable DriftBands.Trigger resolving, String engine,
                            boolean running, boolean editable, Setpoints setpoints, @Nullable Setpoints accepted, List<Stream> streams, List<Duty> duties, @Nullable Solve solve,
                            Trays trays, @Nullable Wear wear, List<Composition> compositions, @Nullable AirCondenser airCondenser,
                            @Nullable Ejector ejector, double sourPh, @Nullable Bottom bottom, List<Tagged> contents, Map<String, Double> held, Condensate condensate, boolean water) {
    /** The most streams, carriers per stream and tags per carrier a view lists. */
    public static final int MAX_TAGGED = 32, MAX_CARRIERS = 512, MAX_TAGS = 64;
    /** The most held set points a view lists (brief 17: the condenser, the reflux, the reboiler, and the steams, draws and pumparounds). */
    public static final int MAX_HELD = 64;

    /** A view without held set points (before control system brief 17). */
    public OperationView(Phase phase, List<Condition.Active> conditions, double alpha, @Nullable DriftBands.Trigger resolving, String engine,
                         boolean running, boolean editable, Setpoints setpoints, @Nullable Setpoints accepted, List<Stream> streams, List<Duty> duties, @Nullable Solve solve,
                         Trays trays, @Nullable Wear wear, List<Composition> compositions, @Nullable AirCondenser airCondenser,
                         @Nullable Ejector ejector, double sourPh, @Nullable Bottom bottom, List<Tagged> contents) {
        this(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear, compositions, airCondenser, ejector, sourPh, bottom, contents, Map.of(), Condensate.PARTED, false);
    }

    /** This view with {@code value} as the set points a controller holds (brief 17). */
    public OperationView withHeld(Map<String, Double> value) {
        return new OperationView(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear, compositions, airCondenser, ejector, sourPh, bottom, contents, value, condensate, water);
    }

    /** This view of a column whose condensate goes where {@code value} says. */
    public OperationView withCondensate(Condensate value) {
        return new OperationView(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear, compositions, airCondenser, ejector, sourPh, bottom, contents, held, value, water);
    }

    /** This view of a column whose trays hold water, or an oil. */
    public OperationView withWater(boolean value) {
        return new OperationView(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear, compositions, airCondenser, ejector, sourPh, bottom, contents, held, condensate, value);
    }

    /**
     * A stream's contents: its composition's kind and index, the whole stream's readings ({@code StockContents.of}) and each
     * carrier's own tags.
     */
    public record Tagged(CompositionKind kind, int index, com.wormzjl.icheme.science.solute.StockContents.Reading reading, List<Carrier> carriers) {
        public Tagged {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(reading, "reading");
            if (index < 0) throw new IllegalArgumentException("A stream's index is 0 or more");
            carriers = List.copyOf(carriers);
            if (carriers.size() > MAX_CARRIERS) throw new IllegalArgumentException("Too many carriers");
        }
    }

    /** One carrier's own tags: its component id, kg of each tag per kg of it, and whether it is the water. */
    public record Carrier(String component, List<Share> tags, boolean water) {
        public Carrier {
            Objects.requireNonNull(component, "component");
            tags = List.copyOf(tags);
            if (tags.size() > MAX_TAGS) throw new IllegalArgumentException("Too many tags on a carrier");
        }
    }

    /** A tag's kg per kg of its carrier, above 0. */
    public record Share(String id, double kgPerKg) {
        public Share {
            Objects.requireNonNull(id, "id");
            if (!(kgPerKg > 0) || !Double.isFinite(kgPerKg)) throw new IllegalArgumentException("A tag's share is above 0");
        }
    }

    /** A view without the streams' contents. */
    public OperationView(Phase phase, List<Condition.Active> conditions, double alpha, @Nullable DriftBands.Trigger resolving, String engine,
                         boolean running, boolean editable, Setpoints setpoints, @Nullable Setpoints accepted, List<Stream> streams, List<Duty> duties, @Nullable Solve solve,
                         Trays trays, @Nullable Wear wear, List<Composition> compositions, @Nullable AirCondenser airCondenser,
                         @Nullable Ejector ejector, double sourPh, @Nullable Bottom bottom) {
        this(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear, compositions, airCondenser, ejector, sourPh, bottom, List.of());
    }

    /** This view with {@code value} as its streams' contents. */
    public OperationView withContents(List<Tagged> value) {
        return new OperationView(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear, compositions, airCondenser, ejector, sourPh, bottom, value, held, condensate, water);
    }

    /** The contents of the stream of {@code kind} and {@code index}, or null. */
    public @Nullable Tagged contents(CompositionKind kind, int index) {
        for (var c : contents) if (c.kind() == kind && c.index() == index) return c;
        return null;
    }

    /**
     * The bottom's reaction site at the last cycle (WP9 P3): the bottoms' residence time in the sump, s (above 0), and each
     * bottom record's share converted in its passage, 0 to 1, in the catalog's order of the bottom records.
     */
    public record Bottom(double residence, List<Conversion> conversions) {
        /** The most records a bottom lists. */
        public static final int MAX_RECORDS = 16;

        public Bottom {
            if (!(residence > 0) || !Double.isFinite(residence)) throw new IllegalArgumentException("A sump's residence time is above 0");
            conversions = List.copyOf(conversions);
            if (conversions.size() > MAX_RECORDS) throw new IllegalArgumentException("Too many bottom records");
        }
    }

    /** A record's share converted, 0 to 1, by its id. */
    public record Conversion(String id, double share) {
        public Conversion {
            Objects.requireNonNull(id, "id");
            if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("A share converted is 0 to 1");
        }
    }

    /** A view without the reactions (before WP9 P3). */
    public OperationView(Phase phase, List<Condition.Active> conditions, double alpha, @Nullable DriftBands.Trigger resolving, String engine, boolean running, boolean editable,
                         Setpoints setpoints, @Nullable Setpoints accepted, List<Stream> streams, List<Duty> duties, @Nullable Solve solve, Trays trays, @Nullable Wear wear,
                         List<Composition> compositions, @Nullable AirCondenser airCondenser, @Nullable Ejector ejector) {
        this(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear, compositions, airCondenser, ejector, Double.NaN, null);
    }

    /** This view with the sour water's pH and the bottom's site of the last cycle (WP9 P3). */
    public OperationView withReactions(double sourPh, @Nullable Bottom bottom) {
        return new OperationView(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear, compositions, airCondenser, ejector, sourPh, bottom, contents, held, condensate, water);
    }
    /** The statuses of plan section 13; a solve in flight is said beside them ({@link #resolving}). */
    public enum Phase {
        NOT_READY, STOPPED, STARTING, RUNNING, LIMITED, UPSET
    }

    /**
     * A port: the last cycle's rates and the comparison rates, mol/s and kg/s; its temperature, K; its port pressure,
     * Pa; and its buffer fill as a fraction of its aim. NaN represents an unavailable reading. Feed mass target uses
     * the design feed composition, steam uses water, and side draw mass targets use the accepted product composition.
     */
    public record Stream(Port port, int index, double rate, double massRate, double targetRate, double targetMassRate,
                         double temperature, double pressure, double held) {
        public Stream {
            Objects.requireNonNull(port, "port");
            if (index < 0) throw new IllegalArgumentException("A port's index is 0 or more");
        }

        /** Whether the comparison rate is an expectation from the accepted split, rather than a requested setpoint. */
        public boolean targetExpected() {
            return !port.inlet() && port != Port.DRAW;
        }
    }

    public enum DutyKind {
        CONDENSER, REBOILER, PUMPAROUND,
        /** An air condenser's fans, W of electric power (U2): at the last cycle's feed, and at the set feed on the table in force. */
        FANS
    }

    public enum CompositionKind {
        FEED, OFF_GAS, SOUR_WATER, DISTILLATE, DRAW, BOTTOMS, PUMPAROUND_DRAW,
        CONDENSER_WATER_IN, CONDENSER_WATER_OUT, STRIPPING_STEAM, EJECTOR_MOTIVE, PUMPAROUND_RETURN,
        /** An absorber's solvent as it enters; its {@link #FEED} is the gas (batch 2026-12-25-amine-absorption). */
        SOLVENT;

        public static CompositionKind of(Port port) {
            return switch (port) {
                case FEED -> FEED;
                case STEAM -> STRIPPING_STEAM;
                case OFF_GAS -> OFF_GAS;
                case SOUR_WATER -> SOUR_WATER;
                case DISTILLATE -> DISTILLATE;
                case DRAW -> DRAW;
                case BOTTOMS -> BOTTOMS;
                case MOTIVE -> EJECTOR_MOTIVE;
                case SOLVENT -> SOLVENT;
            };
        }
    }

    /** The fluid across all its phases, on a zero-based stream index. Empty fractions or a null state mean unavailable. */
    public record Composition(CompositionKind kind, int index, List<Fraction> fractions, @Nullable StreamState state) {
        public Composition(CompositionKind kind, int index, List<Fraction> fractions) {
            this(kind, index, fractions, null);
        }

        public Composition {
            Objects.requireNonNull(kind, "kind");
            if (index < 0) throw new IllegalArgumentException("A stream's index is 0 or more");
            fractions = List.copyOf(fractions);
        }
    }

    /** The accepted data behind the composition and intensive readings. */
    public enum ReadingSource { COLUMN_CYCLE, SOLVED, NOZZLE, COOLER_MODEL }

    public enum FluidPhase { VAPOR, ORGANIC, AQUEOUS }

    /** Temperature in K, absolute pressure in Pa and fluid flow in mol/s and kg/s. NaN and empty phases mean unavailable. */
    public record StreamState(double temperature, double pressure, ReadingSource source, List<PhaseShare> phases,
                              double molarFlow, double massFlow) {
        public StreamState(double temperature, double pressure, ReadingSource source, List<PhaseShare> phases) {
            this(temperature, pressure, source, phases, Double.NaN, Double.NaN);
        }

        public StreamState {
            Objects.requireNonNull(source, "source");
            if (!validReading(temperature) || !validReading(pressure))
                throw new IllegalArgumentException("Invalid stream temperature or pressure");
            if (!validFlow(molarFlow) || !validFlow(massFlow))
                throw new IllegalArgumentException("Invalid stream flow");
            phases = List.copyOf(phases);
            var seen = EnumSet.noneOf(FluidPhase.class);
            double moles = 0, mass = 0;
            for (var phase : phases) {
                if (!seen.add(phase.phase())) throw new IllegalArgumentException("Duplicate stream phase");
                moles += phase.moleFraction();
                mass += phase.massFraction();
            }
            if (!phases.isEmpty() && (Math.abs(moles - 1) > 1e-8 || Math.abs(mass - 1) > 1e-8))
                throw new IllegalArgumentException("Stream phase fractions must sum to one");
        }

        private static boolean validReading(double value) {
            return Double.isNaN(value) || value > 0 && Double.isFinite(value);
        }

        private static boolean validFlow(double value) {
            return Double.isNaN(value) || value >= 0 && Double.isFinite(value);
        }
    }

    /** The phase's shares of the whole stream and its component fractions, normalized within the phase when available. */
    public record PhaseShare(FluidPhase phase, double moleFraction, double massFraction, List<Fraction> fractions) {
        public PhaseShare(FluidPhase phase, double moleFraction, double massFraction) {
            this(phase, moleFraction, massFraction, List.of());
        }

        public PhaseShare {
            Objects.requireNonNull(phase, "phase");
            if (!(moleFraction >= 0 && moleFraction <= 1) || !(massFraction >= 0 && massFraction <= 1))
                throw new IllegalArgumentException("Invalid stream phase fraction");
            fractions = List.copyOf(fractions);
            if (!fractions.isEmpty()) {
                var seen = new HashSet<String>();
                double moles = 0, mass = 0;
                for (var fraction : fractions) {
                    if (!seen.add(fraction.component())) throw new IllegalArgumentException("Duplicate phase component");
                    moles += fraction.moleFraction();
                    mass += fraction.massFraction();
                }
                if (Math.abs(moles - 1) > 1e-8 || Math.abs(mass - 1) > 1e-8)
                    throw new IllegalArgumentException("Phase component fractions must sum to one");
            }
        }
    }

    /** A canonical component ID and its mole and mass shares of the sampled stream or phase, each between zero and one. */
    public record Fraction(String component, double moleFraction, double massFraction) {
        public Fraction {
            Objects.requireNonNull(component, "component");
            if (component.isBlank() || !(moleFraction >= 0 && moleFraction <= 1)
                    || !(massFraction >= 0 && massFraction <= 1))
                throw new IllegalArgumentException("Invalid fluid composition fraction");
        }
    }

    /** The last column cycle's air condenser duty, W (negative for cooling, NaN when unavailable). */
    public record AirCondenser(double dutyWatts) {
        public static final AirCondenser UNKNOWN = new AirCondenser(Double.NaN);
    }

    /**
     * The ejector's readings, Pa, kg/s and mol/s (NaN when unavailable): its lines' last accepted interval while the column is
     * stopped, what the column's last cycle took and holds while it runs.
     */
    public record Ejector(double suctionPressure, double dischargePressure, double motivePressure,
                          double motiveMassRate, double motiveMolarRate) {
        public static final Ejector UNKNOWN = new Ejector(Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
    }

    /**
     * A duty, W (negative: heat removed): what the last cycle booked at its throughput, and what is asked at the set feed:
     * the table's, a pumparound's set point (L2 of batch 2026-11-17-column-cold-feed: its cooler may take less).
     */
    public record Duty(DutyKind kind, int index, double booked, double solved) {
        public Duty {
            Objects.requireNonNull(kind, "kind");
        }
    }

    /** The table in force: its trigger, route and age in seconds of online play since acceptance. */
    public record Solve(@Nullable DriftBands.Trigger trigger, Route route, double age) {
        public enum Route { WARM, COLD, RESTORED }

        public Solve {
            Objects.requireNonNull(route, "route");
        }

    }

    /**
     * Total drop over the tray stack, Pa, and peak tray flooding as a fraction of capacity, at the last cycle's load
     * and from the accepted clean design. Each limiting tray is numbered as displayed. NaN and tray 0 mean unavailable.
     */
    public record Trays(double drop, double flood, double designDrop, double designFlood, int tray, int designTray) {
        public static final Trays NONE = new Trays(Double.NaN, Double.NaN, Double.NaN, Double.NaN, 0, 0);

        public Trays {
            if (tray < 0 || designTray < 0) throw new IllegalArgumentException("A tray number is 0 (none) or more");
        }

        public static Trays design(@Nullable DesignHydraulics design) {
            return design == null ? NONE : new Trays(Double.NaN, Double.NaN, design.totalPressureDropPascal(),
                    design.maximumFloodFraction(), 0, design.maximumFloodTray());
        }

        public Trays withActual(double actualDrop, double actualFlood, int actualTray) {
            return new Trays(actualDrop, actualFlood, designDrop, designFlood, actualTray, designTray);
        }

        public boolean known() {
            return Double.isFinite(drop) || Double.isFinite(flood) || Double.isFinite(designDrop) || Double.isFinite(designFlood);
        }
    }

    /**
     * A column's trays and wall (WP8, plan section 13.1), read from its unit's facts: the trays' fouling, 0 to 1 (their capacity
     * left is {@code ColumnWear.capacity}); the wall left, a share of its corrosion allowance, 0 to 1; the rate it is lost at by
     * the last cycle, mm per corrosion year (0 while stopped), its worst spot's (WP7g of batch
     * 2026-11-16-solute-reaction-system: the column is one wall); the material of construction; and that spot's attack: what
     * governs it ({@code mechanism}, null for none), whether it is wet and its pH (NaN for none). No spot is named.
     */
    public record Wear(double fouling, double wallLeft, double rate, com.wormzjl.icheme.science.integrity.Metallurgy material,
                       com.wormzjl.icheme.science.integrity.@org.jetbrains.annotations.Nullable Mechanism mechanism, boolean wet, double ph) {
        /** A wall with no attack named. */
        public Wear(double fouling, double wallLeft, double rate, com.wormzjl.icheme.science.integrity.Metallurgy material) {
            this(fouling, wallLeft, rate, material, null, false, Double.NaN);
        }

        public Wear {
            Objects.requireNonNull(material, "material");
            if (!(fouling >= 0 && fouling <= 1) || !(wallLeft >= 0 && wallLeft <= 1) || !(rate >= 0) || !Double.isFinite(rate))
                throw new IllegalArgumentException("Invalid column wear");
        }

        /** The trays' capacity left, 0.6 to 1. */
        public double capacity() {
            return com.wormzjl.icheme.science.integrity.ColumnWear.capacity(fouling);
        }
    }

    /** A view before stream compositions or auxiliary readings are attached. */
    public OperationView(Phase phase, List<Condition.Active> conditions, double alpha, @Nullable DriftBands.Trigger resolving, String engine, boolean running, boolean editable,
                         Setpoints setpoints, @Nullable Setpoints accepted, List<Stream> streams, List<Duty> duties, @Nullable Solve solve,
                         Trays trays, @Nullable Wear wear) {
        this(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, wear,
                List.of(), null, null);
    }

    /** A view without the wear (a column with no unit). */
    public OperationView(Phase phase, List<Condition.Active> conditions, double alpha, @Nullable DriftBands.Trigger resolving, String engine, boolean running, boolean editable,
                         Setpoints setpoints, @Nullable Setpoints accepted, List<Stream> streams, List<Duty> duties, @Nullable Solve solve, Trays trays) {
        this(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, trays, null);
    }

    /** A view without tray readings. */
    public OperationView(Phase phase, List<Condition.Active> conditions, double alpha, @Nullable DriftBands.Trigger resolving, String engine, boolean running, boolean editable,
                         Setpoints setpoints, @Nullable Setpoints accepted, List<Stream> streams, List<Duty> duties, @Nullable Solve solve) {
        this(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties, solve, Trays.NONE);
    }

    public OperationView {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(trays, "trays");
        conditions = List.copyOf(conditions);
        Objects.requireNonNull(engine, "engine");
        Objects.requireNonNull(setpoints, "setpoints");
        streams = List.copyOf(streams);
        duties = List.copyOf(duties);
        compositions = List.copyOf(compositions);
        contents = List.copyOf(contents);
        held = Map.copyOf(held);
        if (held.size() > MAX_HELD) throw new IllegalArgumentException("Too many held set points");
        if (contents.size() > MAX_TAGGED) throw new IllegalArgumentException("Too many streams' contents");
    }

    public OperationView withReadings(List<Composition> fluids, @Nullable AirCondenser air, @Nullable Ejector steamEjector) {
        return new OperationView(phase, conditions, alpha, resolving, engine, running, editable, setpoints, accepted, streams, duties,
                solve, trays, wear, fluids, air, steamEjector, sourPh, bottom, contents, held, condensate, water);
    }

    /** A column with no unit yet: stopped or not ready, on its design's set points, which a column that can run takes (W7). */
    public static OperationView idle(Phase phase, String engine, Setpoints setpoints, boolean editable) {
        return new OperationView(phase, List.of(), 0, null, engine, false, editable, setpoints, null, List.of(), List.of(), null);
    }

    /** {@link #idle(Phase, String, Setpoints, boolean)} that takes no set points. */
    public static OperationView idle(Phase phase, String engine, Setpoints setpoints) {
        return idle(phase, engine, setpoints, false);
    }

    /** The condition that binds: the TRIP, else the LIMIT with the lowest share, or null. */
    public @Nullable Condition.Active binding() {
        return Condition.binding(conditions);
    }

    /** Whether rule A is in force: a steam short cuts every input together. */
    public boolean ruleA() {
        var steam = Condition.find(conditions, Condition.STEAM_SHORT);
        return steam != null && !steam.text().isEmpty();
    }

    /** Whether the last solve was refused and its table kept (a drift state or the applied set points). */
    public boolean refused() {
        return Condition.find(conditions, Condition.SOLVE_REFUSED) != null || Condition.find(conditions, Condition.SETPOINT_REFUSED) != null;
    }
}
