package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.flowsheet.Board;
import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.flowsheet.UnitModel;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reactor.BedCycle;
import com.wormzjl.icheme.science.reactor.BedLife;
import com.wormzjl.icheme.science.reactor.BedSolve;
import com.wormzjl.icheme.science.reactor.BedStream;
import com.wormzjl.icheme.science.reactor.BedTable;
import com.wormzjl.icheme.science.reactor.BedThermo;
import com.wormzjl.icheme.science.reactor.EngineBedThermo;
import com.wormzjl.icheme.science.reactor.Oxidation;
import com.wormzjl.icheme.science.reactor.Phases;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * A trickle-bed reactor on a sheet: oil in through {@link #FEED} and hydrogen through {@link #HYDROGEN}, both at the top; the cold quench through {@link #QUENCH}, of
 * which each injecting distributor takes its flow set, top first, as the built valve does (what is wired beyond the sets goes round the bed to the effluent, and the unit says so); the effluent out at the outlet's set pressure. The reactor
 * holds its own pressure: its effluent stands at the set, whatever its inlets bring, and an inlet below the set and the bed's
 * drop is noted.
 *
 * <p>It simulates the setup the player made: no temperature, flow or size is searched. The feed brings
 * its temperature. Each zone that names a catalyst of the sheet's library is filled with it to its height
 * ({@link ReactorDesign#capacityKilograms}). The bed is solved once ({@link BedSolve}) on fresh catalyst, or on catalyst worn
 * over {@code age_hours} of this feed and setup ({@link BedLife}), and its effluent is the cycle's arithmetic on the table
 * ({@link BedCycle#step}) over one second with no limit on the outlet, so everything taken leaves. Mass and each component close
 * by the cycle's balance; the energy out is the energy in plus the reactions' heat, which the property datum does not hold, so
 * the unit books it as entering ({@link Report#enters}); its duty is 0.
 *
 * <p>Settings ({@link Params}, SI): {@code diameter} m; {@code zones}, rows of {@code height} m and {@code catalyst} (a name in
 * the sheet's library, absent or blank for no catalyst); {@code quench}, a row a distributor from the top (absent rows are plain
 * distributors), {@code on} ({@code "on"} or {@code "off"}), the valve's {@code capacity} kg/s and its {@code flow} set kg/s;
 * {@code thermowells}, rows of {@code zone} (0 the top zone) and {@code depth} m below that zone's top; {@code pressure} the
 * outlet's set, Pa absolute; {@code age_hours} the process hours the catalyst has run (absent or 0: fresh).
 *
 * <p>Holds no state: one {@link EngineBedThermo} and one {@link BedSolve.Catalysts} are made for each solve, as neither may
 * be shared between threads.
 */
public final class TrickleBedUnit implements UnitModel {
    /** The tile's type. */
    public static final String TYPE = "trickle_bed";
    public static final String FEED = "feed", HYDROGEN = "hydrogen", QUENCH = "quench", EFFLUENT = "effluent";
    /** The catalyst a dropped reactor's zone names: the catalytic records' reference design, copied into the sheet's library. */
    public static final String REFERENCE_CATALYST = "nickel_molybdenum_1994";
    /** A dropped reactor's diameter (m), zone height (m) and outlet set (Pa absolute): a 1 m pilot-to-plant vessel at 60 bar. */
    public static final double DIAMETER = 1, ZONE_HEIGHT = 3, PRESSURE = 6e6;
    /**
     * The life's step, hours, and the most steps: an aged bed is worn over {@code age_hours} in steps of at least
     * {@link #AGE_STEP_HOURS} and at most {@link #MOST_AGE_STEPS} of them (each a whole bed solve). The coke's fast rise takes
     * the first 100 h or so (the coke law's FIT: activity to 60 to 80 % in 100 h); finer steps move a worn bed's sulfur by under
     * the life's own bands ({@code BedLifeSolveTest} runs the law check's steps).
     */
    public static final double AGE_STEP_HOURS = 100;
    public static final int MOST_AGE_STEPS = 40;
    /** The cut point of the conversion reading: the share of the cuts boiling at or above 370 °C that leaves lighter. */
    public static final double CONVERSION_CUT_KELVIN = 643.15;

    // ---- Readings ----
    /** The effluent oil's sulfur and nitrogen, kg per kg of its cuts (the door shows mg/kg). */
    public static final String SULFUR_OUT = "sulfur_out", NITROGEN_OUT = "nitrogen_out";
    /** The shares of the sulfur and nitrogen that entered which the bed removed. */
    public static final String SULFUR_REMOVED = "sulfur_removed", NITROGEN_REMOVED = "nitrogen_removed";
    /** The share of the cuts boiling at or above {@link #CONVERSION_CUT_KELVIN} that left lighter; absent where none entered. */
    public static final String CONVERSION = "conversion";
    /** The hydrogen gas the reactions took, kg/s. */
    public static final String HYDROGEN_CONSUMED = "hydrogen_consumed";
    /** The bed's whole pressure drop, Pa; the least wetting over the zones holding catalyst. */
    public static final String PRESSURE_DROP = "pressure_drop", LEAST_WETTING = "least_wetting";
    /** The feed's temperature (a reading only: the feed brings it), the mixed inlet's and the bed's mean, K. */
    public static final String INLET_TEMPERATURE = "inlet_temperature", MIXED_INLET_TEMPERATURE = "mixed_inlet_temperature", AVERAGE_TEMPERATURE = "average_temperature";
    /** The effluent's temperature (K) and pressure (Pa). */
    public static final String TEMPERATURE = "temperature", PRESSURE_OUT = "pressure";
    /** The reactions' heat, W: booked as entering the sheet. */
    public static final String REACTION_HEAT = "reaction_heat";
    /** The hydrogen's partial pressure at the top zone's inlet and in the effluent's gas, Pa. */
    public static final String HYDROGEN_INLET = "hydrogen_inlet_pressure", HYDROGEN_OUTLET = "hydrogen_outlet_pressure";
    /**
     * The top zone's inlet as its flash found it, for the sizing's rows: the liquid's and the gas's mass flux (kg/(m² s)), the
     * liquid's density (kg/m³) and viscosity (Pa s).
     */
    public static final String LIQUID_FLUX = "liquid_flux", GAS_FLUX = "gas_flux", LIQUID_DENSITY = "liquid_density", LIQUID_VISCOSITY = "liquid_viscosity";
    /**
     * A zone's reading's names, each {@code zone_<n>_<what>} with {@code n} from 1 at the top: its rise (K), mean, outlet, inlet
     * (under its distributor, after a quench) and half-way temperature (K, the bed table's flashes), its pressure drop (Pa) and
     * its wetting.
     */
    public static final String RISE = "rise", AVERAGE = "average", OUTLET = "outlet", INLET = "inlet", HALF = "half", DROP = "drop", WETTING = "wetting";

    /** Zone {@code zone}'s (0 at the top) reading {@code what}. */
    public static String zone(int zone, String what) {
        return "zone_" + (zone + 1) + "_" + what;
    }

    /** Thermowell {@code well}'s (0 the door's first) temperature reading, K: the bed table's at its depth. */
    public static String well(int well) {
        return "well_" + (well + 1);
    }

    /** Distributor {@code distributor}'s (0 under the top zone) quench flow taken, kg/s. */
    public static String quenchFlow(int distributor) {
        return "quench_" + (distributor + 1) + "_flow";
    }

    @Override public List<Port> ports(Params params) {
        return List.of(Port.in(FEED), Port.in(HYDROGEN), Port.optionalIn(QUENCH), Port.out(EFFLUENT));
    }

    // ---- The setup ----

    /**
     * The reactor {@code params} describe, each zone's catalyst looked up in {@code library} (null for a name it does not hold)
     * at 0 kg: the setup as Send to block carries it. Each distributor's valve capacity and flow set as the door has them. A
     * setting that does not read, or a value out of its range, refuses the unit with {@code unit.setting} and its field.
     */
    public static ReactorDesign design(Params params, Function<String, CatalystDesign> library) {
        double diameter = params.number("diameter"), pressure = params.number("pressure");
        var zones = new ArrayList<ReactorDesign.Zone>();
        for (var row : params.rows("zones")) {
            double height = row.number("height");
            String name = row.text("catalyst", "");
            Optional<CatalystDesign> catalyst = Optional.empty();
            if (!name.isBlank()) {
                var design = library.apply(name);
                if (design == null) throw new FlowsheetFailure("unit.setting", "catalyst");
                catalyst = Optional.of(design);
            }
            zones.add(new ReactorDesign.Zone(height, catalyst, 0));
        }
        int distributors = Math.max(0, zones.size() - 1);
        var rows = params.rows("quench");
        if (rows.size() > distributors) throw new FlowsheetFailure("unit.setting", "quench");
        var list = new ArrayList<ReactorDesign.Distributor>();
        double[] sets = new double[distributors];
        for (int d = 0; d < distributors; d++) {
            if (d >= rows.size()) {
                list.add(new ReactorDesign.Distributor(false, 0));
                continue;
            }
            var row = rows.get(d);
            switch (row.text("on", "")) {
                case "on" -> {
                    list.add(new ReactorDesign.Distributor(true, row.number("capacity")));
                    sets[d] = row.number("flow");
                }
                case "off" -> list.add(new ReactorDesign.Distributor(false, 0));
                default -> throw new FlowsheetFailure("unit.setting", "quench");
            }
        }
        var wells = new ArrayList<ReactorDesign.Thermowell>();
        for (var row : params.rows("thermowells")) {
            double zone = row.number("zone");
            if (zone != Math.rint(zone)) throw new FlowsheetFailure("unit.setting", "thermowells");
            wells.add(new ReactorDesign.Thermowell((int) zone, row.number("depth")));
        }
        var design = new ReactorDesign(diameter, zones, list, wells, new ReactorDesign.Sets(pressure, sets));
        try {
            return ReactorDesign.checked(design);
        } catch (IllegalArgumentException refused) {
            throw new FlowsheetFailure("unit.setting", field(refused.getMessage()));
        }
    }

    /** {@code design} with each zone that names a catalyst filled with it to its height, checked against {@code catalog}'s records. */
    public static ReactorDesign filled(ReactorDesign design, CatalystCatalog catalog) {
        var zones = new ArrayList<ReactorDesign.Zone>();
        for (var zone : design.zones()) {
            if (zone.catalyst().isEmpty()) {
                zones.add(zone);
                continue;
            }
            double bulk;
            try {
                bulk = Pellet.of(zone.catalyst().get(), catalog).bulkDensity();
            } catch (IllegalArgumentException refused) {
                // A design whose support or phase the records do not hold.
                throw new FlowsheetFailure("unit.setting", "catalyst");
            }
            zones.add(new ReactorDesign.Zone(zone.heightMetres(), zone.catalyst(), ReactorDesign.capacityKilograms(zone.heightMetres(), design.diameterMetres(), bulk)));
        }
        try {
            return ReactorDesign.checked(new ReactorDesign(design.diameterMetres(), zones, design.distributors(), design.thermowells(), design.sets()), catalog);
        } catch (IllegalArgumentException refused) {
            throw new FlowsheetFailure("unit.setting", field(refused.getMessage()));
        }
    }

    /** The door's field a refusal of {@link ReactorDesign#checked} names. */
    static String field(@Nullable String refusal) {
        if (refusal == null) return "zones";
        if (refusal.startsWith("diameter")) return "diameter";
        if (refusal.startsWith("zones[") && refusal.contains("].catalyst")) return "catalyst";
        if (refusal.startsWith("distributors") || refusal.startsWith("sets.quench")) return "quench";
        if (refusal.startsWith("thermowells")) return "thermowells";
        if (refusal.startsWith("sets.outlet")) return "pressure";
        return "zones";
    }

    /** The process hours the door's catalyst has run: 0 where absent. */
    public static double age(Params params) {
        double age = params.number("age_hours", 0);
        if (!(age >= 0)) throw new FlowsheetFailure("unit.setting", "age_hours");
        return age;
    }

    // ---- The run ----

    @Override public List<Calculation> calculations(WiredUnit u) {
        String quenched = u.wire(QUENCH);
        var reads = quenched == null ? List.of(u.wire(FEED), u.wire(HYDROGEN)) : List.of(u.wire(FEED), u.wire(HYDROGEN), quenched);
        return List.of(u.calculation(reads, List.of(u.out(EFFLUENT)), (board, report) -> run(u, quenched, board, report)));
    }

    private static void run(WiredUnit u, @Nullable String quenched, Board board, Report report) {
        var thermo = u.thermo();
        int n = thermo.axis().size();
        var feed = board.stream(u.wire(FEED));
        var gas = board.stream(u.wire(HYDROGEN));
        var quench = quenched == null ? FlowStream.empty(n) : board.stream(quenched);
        var door = design(u.params(), name -> {
            var entry = u.utilities().catalyst(name);
            return entry == null ? null : entry.design();
        });
        double age = age(u.params());
        double outlet = door.sets().outletPascal();
        report.duty(0);
        if (feed.empty() && gas.empty() && quench.empty()) {
            u.write(board, report, EFFLUENT, FlowStream.empty(n));
            return;
        }
        if (feed.empty()) {
            // No oil: the gas passes the bed unchanged, at the outlet's set.
            u.write(board, report, EFFLUENT, passed(thermo, outlet, List.of(gas, quench)));
            return;
        }
        var prepared = prepare(door, thermo, feed, gas, quench, (key, arguments) -> report.note(Note.warning(u.id(), key, arguments)));
        if (quenched == null)
            for (int d = 0; d < door.distributors().size(); d++)
                if (door.distributors().get(d).quench() && door.sets().quenchKilogramsPerSecond()[d] > 0) {
                    report.note(Note.warning(u.id(), "trickle_bed.quench_unwired"));
                    break;
                }
        var bedThermo = prepared.bedThermo();
        var bed = prepared.bed();
        var axis = bed.axis();
        var cuts = bed.cuts();
        var run = bed.design();
        var feedBed = bed.feed();
        var gasBed = bed.hydrogen();
        // the quench the distributors take, and what goes round the bed
        var quenchBed = prepared.quench();
        double[] mass = axis.molarMass();
        double held = quenchBed.mass(mass);
        var states = age > 0 ? aged(bed, thermo, age) : Collections.nCopies(run.zones().size(), CatalystState.fresh(1));
        var outcome = BedSolve.solve(bed.inputs(states, AGE_STEP_HOURS), bedThermo, thermo.checkpoint());
        if (outcome instanceof BedSolve.Refused refused) throw new FlowsheetFailure("unit.solve", refused.reason());
        var solved = (BedSolve.Solved) outcome;
        var table = solved.table();
        var result = BedCycle.step(table, new BedCycle.Taken(feedBed, gasBed, quenchBed, 1), Double.POSITIVE_INFINITY, run);
        if (result.scale() != 1 || Math.abs(result.quench().mass(mass) - held) > 1e-9 * held) throw new FlowsheetFailure("trickle_bed.held_back");

        // The effluent: the cycle's with the quench that went round the bed, at the outlet's set, its energy everything that
        // entered plus the reactions' heat.
        var effluent = prepared.fired().spare() ? prepared.fired().law().foot(result.effluent(), prepared.fired().conversion()) : result.effluent();
        double booked = effluent.enthalpy() - (feedBed.enthalpy() + gasBed.enthalpy() + quenchBed.enthalpy()) + prepared.fired().heat();
        effluent = effluent.plus(prepared.round());
        var solids = feed.solids().plus(gas.solids()).plus(quench.solids());
        double guess = table.zones().getLast().outletKelvin();
        var out = thermo.atEnthalpy(outlet, feed.enthalpy() + gas.enthalpy() + quench.enthalpy() + booked, effluent.moles().clone(), guess, solids, thermo.tagModel().set(effluent.tags()));
        report.enters(0, booked);
        u.write(board, report, EFFLUENT, out);

        readings(u, report, thermo, axis, cuts, run, table, result, effluent, feed, gas, quench, feedBed, quenchBed.plus(prepared.round()), out, booked, bedThermo);
    }

    /**
     * A calculation's bed made ready: the bed, the quench its distributors take and what of the wired quench goes round it, what
     * the oxygen in the intake burnt, and the thermo its first solve and its readings use.
     */
    private record Prepared(Bed bed, BedStream quench, BedStream round, Fired fired, EngineBedThermo bedThermo) {
    }

    /** What a bed's preparation tells its unit's report. */
    private interface Notes {
        void say(String key, String... arguments);
    }

    private static String kilograms(double perSecond) {
        return String.format(Locale.ROOT, "%.3f", perSecond);
    }

    /** The oxygen's burn in the intake ({@link Oxidation}): its heat, W, the share it converts, and whether the quench brings some to spare. */
    private record Fired(@Nullable Oxidation law, double conversion, double heat, boolean spare) {
        static final Fired NONE = new Fired(null, 0, 0, false);
    }

    /**
     * The bed {@code door} runs on {@code feed}, {@code gas} and {@code quench} (the feed not empty): each zone filled with its
     * catalyst; each injecting distributor taking its flow set of the quench, top first, as far as the wired stream goes; the oxygen
     * in them burnt on the catalyst, at the feed's temperature. {@code notes} hears each distributor whose set is above its
     * valve's capacity, and a wired quench that is not what the sets take.
     */
    private static Prepared prepare(ReactorDesign door, FlowThermo thermo, FlowStream feed, FlowStream gas, FlowStream quench, Notes notes) {
        int n = thermo.axis().size();
        double outlet = door.sets().outletPascal();
        var catalysts = thermo.catalog().catalysts();
        var filled = filled(door, catalysts);
        var bedThermo = new EngineBedThermo(thermo.model());
        // a sheet with a trickle bed holds the compounds it takes and makes (SheetCompounds)
        for (var id : BedTable.COMPOUNDS) if (!bedThermo.components().contains(id)) throw new FlowsheetFailure("trickle_bed.compound", id);
        var axis = bedThermo.axis(thermo.tagModel().tags());
        int tags = axis.tags().size();
        double[] mass = axis.molarMass();
        var feedBed = bed(thermo, feed, tags);
        var gasBed = bed(thermo, gas, tags);
        var wired = bed(thermo, quench, tags);

        int distributors = filled.distributors().size();
        double held = wired.mass(mass), left = held, asked = 0;
        double[] takes = new double[distributors];
        for (int d = 0; d < distributors; d++) {
            double set = filled.sets().quenchKilogramsPerSecond()[d];
            if (!filled.distributors().get(d).quench() || !(set > 0)) continue;
            asked += set;
            takes[d] = Math.min(set, left);
            left -= takes[d];
        }
        double taken = 0;
        for (double take : takes) taken += take;
        if (held > 0 && asked > held * (1 + BedCycle.QUENCH_TOLERANCE)) notes.say("trickle_bed.quench_short", kilograms(asked), kilograms(held));
        if (held > 0 && left > held * BedCycle.QUENCH_TOLERANCE) notes.say("trickle_bed.quench_round", kilograms(left), kilograms(held));
        var quenchBed = held > 0 ? wired.times(taken / held) : wired;
        var round = held > 0 && left > 0 ? wired.times(left / held) : BedStream.empty(n, tags);
        var fired = Fired.NONE;
        int oxygen = axis.components().indexOf("Oxygen");
        if (oxygen >= 0 && feedBed.moles()[oxygen] + gasBed.moles()[oxygen] + quenchBed.moles()[oxygen] > 0) {
            var law = Oxidation.of(thermo.model());
            double volume = 0;
            for (var zone : filled.zones()) if (zone.catalyst().isPresent()) volume += zone.catalystKilograms() / Pellet.of(zone.catalyst().get(), catalysts).bulkDensity();
            double conversion = law.conversion(feed.temperature(), volume, law.gas(feedBed.moles()) + law.gas(gasBed.moles()) + law.gas(quenchBed.moles()));
            var burnt = law.fire(feedBed, gasBed, quenchBed, conversion);
            if (burnt != null) {
                feedBed = burnt.feed();
                gasBed = burnt.hydrogen();
                quenchBed = burnt.quench();
                fired = new Fired(law, conversion, burnt.topHeat() + burnt.quenchHeat(), burnt.spare());
                // the takes on what the burn left of the quench: its mass, to the rounding of the molar masses
                double closed = taken > 0 ? quenchBed.mass(mass) / taken : 1;
                for (int d = 0; d < distributors; d++) takes[d] *= closed;
                taken *= closed;
            }
        }
        var valves = new ArrayList<ReactorDesign.Distributor>();
        for (int d = 0; d < distributors; d++) {
            var valve = filled.distributors().get(d);
            if (takes[d] > valve.valveCapacityKilogramsPerSecond()) notes.say("trickle_bed.quench_capacity", Integer.toString(d + 1));
            // Inside this run only, so the cycle takes what the set asks: the door's capacity is what the sizing rates
            // (REACTOR_QUENCH over its limit) and what Send to block carries, as the player set it.
            valves.add(valve.quench() ? new ReactorDesign.Distributor(true, Math.max(valve.valveCapacityKilogramsPerSecond(), takes[d])) : valve);
        }
        // The design the solve and the cycle run: the door's, each valve's set at its take and its capacity holding it.
        var run = new ReactorDesign(filled.diameterMetres(), filled.zones(), valves, filled.thermowells(), new ReactorDesign.Sets(outlet, takes));
        var quenches = new ArrayList<BedStream>();
        for (int d = 0; d < distributors; d++) quenches.add(takes[d] > 0 ? quenchBed.times(takes[d] / taken) : BedStream.empty(n, tags));

        var records = thermo.catalog().catalyticReactions();
        var cuts = BedSolve.Cuts.of(thermo.catalog(), thermo.packageId(), axis);
        return new Prepared(new Bed(run, catalysts, records, axis, cuts, feedBed, gasBed, quenches), quenchBed, round, fired, bedThermo);
    }

    // ---- The catalyst's life ----

    /**
     * A step of the life: the process hours (the catalyst's age included); the product's sulfur, kg per kg of the oil fed (the
     * sulfur the oil brought less the share removed: the oil's own change of mass is not counted); the bed's pressure drop, Pa;
     * the mean share of the sites working over the zones holding catalyst.
     */
    public record LifeStep(double hours, double sulfur, double pressureDrop, double activity) {
    }

    /**
     * A life at the setup as it stands: its steps; by zone (top first), the process hours at which its pore mouth first plugged
     * in service ({@link Regeneration#plugged}; NaN: not inside the span, or no catalyst); where a step's solve refused, its hours
     * and reason (NaN and empty where none did); why it has no steps, null where it has or where its first solve refused.
     */
    public record Life(List<LifeStep> steps, double[] pluggedHours, double stoppedHours, String stoppedWhy, @Nullable None none) {
        /** Why a bed has no life to work out: no feed reaches it, or no zone holds catalyst. */
        public enum None { NO_FEED, NO_CATALYST }

        public Life {
            steps = List.copyOf(steps);
        }
    }

    /**
     * The life of the bed {@code params} set up, on the solved inlets {@code feed}, {@code gas} and {@code quench} as they
     * stand: from the catalyst's age ({@code age_hours}) over {@link BedLife#SPAN_HOURS} in steps of {@link BedLife#STEP_HOURS}, each
     * step a bed solve ({@link BedLife#run}) on its own thermo and catalysts. Nothing is searched: the setup is held as it
     * stands. A zone's hour is the one its pore mouth plugs in service, where {@link Regeneration#plugged} says so ({@link #pluggedAt}); whether a burn opens it again is the shop's ({@link Regeneration#spent}). Pure; on the
     * simulator's run thread after a run, never on the tick or the render thread; {@code thermo}'s checkpoint may throw to stop.
     * A setup that does not read throws {@link FlowsheetFailure}; a refused step ends the life there.
     */
    public static Life life(Params params, Function<String, CatalystDesign> library, FlowThermo thermo, FlowStream feed, FlowStream gas, FlowStream quench) {
        var door = design(params, library);
        int zones = door.zones().size();
        double[] plugged = new double[zones];
        java.util.Arrays.fill(plugged, Double.NaN);
        if (door.zones().stream().allMatch(zone -> zone.catalyst().isEmpty())) return new Life(List.of(), plugged, Double.NaN, "", Life.None.NO_CATALYST);
        if (feed.empty()) return new Life(List.of(), plugged, Double.NaN, "", Life.None.NO_FEED);
        var prepared = prepare(door, thermo, feed, gas, quench, (key, arguments) -> {
        });
        var bed = prepared.bed();
        double age = age(params);
        var start = age > 0 ? aged(bed, thermo, age) : Collections.nCopies(zones, CatalystState.fresh(1));
        var filled = Filled.of(bed);
        // The sulfur the oil brings, kg per kg of its cuts (the feed's and the quench's).
        var axis = bed.axis();
        int sulfur = axis.tag("sulfur");
        double oil = 0, carried = 0;
        for (var s : List.of(bed.feed(), prepared.quench())) {
            for (int i = 0; i < axis.molarMass().length; i++) if (axis.cut()[i]) oil += s.moles()[i] * axis.molarMass()[i];
            if (sulfur >= 0) carried += s.tag(sulfur);
        }
        double sulfurIn = oil > 0 ? carried / oil : Double.NaN;
        var steps = new ArrayList<LifeStep>();
        double[] held = new double[filled.zones().size()];
        java.util.Arrays.fill(held, Double.NaN);
        double carrier = Regeneration.freeCarrier(bed.records());
        BedLife.Solve solve = (hours, states, mark) -> {
            pluggedAt(age + hours, filled.pellets(), states, carrier, held);
            var solved = step(bed, thermo, filled.into(start, states), BedLife.STEP_HOURS);
            double sites = 0;
            for (var pass : solved.passes()) sites += pass.activity().sites();
            var r = solved.readings();
            steps.add(new LifeStep(age + hours, sulfurIn * (1 - r.sulfur()), r.pressureDrop(), solved.passes().isEmpty() ? Double.NaN : sites / solved.passes().size()));
            return new BedLife.Solved(solved.passes(), solved.conditions(), solved.classes(), r);
        };
        double stopped = Double.NaN;
        String why = "";
        try {
            BedLife.run(filled.pellets(), filled.of(start), solve, BedLife.SPAN_HOURS, BedLife.STEP_HOURS, new double[0], carrier);
        } catch (FlowsheetFailure refused) {
            stopped = steps.isEmpty() ? age : steps.getLast().hours() + BedLife.STEP_HOURS;
            why = refused.arguments().isEmpty() ? refused.key() : String.join(", ", refused.arguments());
        }
        for (int k = 0; k < held.length; k++) plugged[filled.zones().get(k)] = held[k];
        return new Life(steps, plugged, stopped, why, null);
    }

    /**
     * Marks in {@code plugged} (one entry per state, NaN until marked) {@code hours} for each state whose pore mouth
     * {@link Regeneration#plugged} finds plugged to free carriers of {@code freeCarrier} m, and that no earlier call marked: the
     * catalyst's end in service is the catalyst's own rule, read here and nowhere else.
     */
    public static void pluggedAt(double hours, List<Pellet> pellets, List<CatalystState> states, double freeCarrier, double[] plugged) {
        for (int k = 0; k < states.size(); k++)
            if (Double.isNaN(plugged[k]) && Regeneration.plugged(pellets.get(k), states.get(k), freeCarrier)) plugged[k] = hours;
    }

    /** What every solve of one calculation works on but the states: the run's design, the records, the axis and the streams. */
    private record Bed(ReactorDesign design, CatalystCatalog catalog, List<Reaction> records, BedTable.Axis axis, BedSolve.Cuts cuts, BedStream feed, BedStream hydrogen,
                       List<BedStream> quench) {
        /** A solve's inputs on {@code states}, its deposit laid over {@code stepHours}; its own catalysts (they cache, and are not shared). */
        BedSolve.Inputs inputs(List<CatalystState> states, double stepHours) {
            return new BedSolve.Inputs(design, BedSolve.Catalysts.of(design, catalog), records, axis, cuts, states, feed, hydrogen, quench, stepHours);
        }
    }

    /** The zones of a bed that hold catalyst: each one's place from the top (from 0) and its pellet. A life runs over them alone. */
    private record Filled(List<Integer> zones, List<Pellet> pellets) {
        static Filled of(Bed bed) {
            var zones = new ArrayList<Integer>();
            var pellets = new ArrayList<Pellet>();
            for (int z = 0; z < bed.design().zones().size(); z++) {
                var zone = bed.design().zones().get(z);
                if (zone.catalyst().isEmpty() || zone.catalystKilograms() == 0) continue;
                zones.add(z);
                pellets.add(Pellet.of(zone.catalyst().get(), bed.catalog()));
            }
            return new Filled(zones, pellets);
        }

        /** Their states among {@code all}, one a zone of the bed. */
        List<CatalystState> of(List<CatalystState> all) {
            return zones.stream().map(all::get).toList();
        }

        /** {@code all} with theirs at {@code states}. */
        List<CatalystState> into(List<CatalystState> all, List<CatalystState> states) {
            var out = new ArrayList<>(all);
            for (int k = 0; k < zones.size(); k++) out.set(zones.get(k), states.get(k));
            return out;
        }
    }

    /** One step of a life: {@code bed} solved on {@code states}, its deposit laid over {@code hours}, on its own thermo and catalysts. A refusal refuses the unit. */
    private static BedSolve.Solved step(Bed bed, FlowThermo thermo, List<CatalystState> states, double hours) {
        var outcome = BedSolve.solve(bed.inputs(states, hours), new EngineBedThermo(thermo.model()), thermo.checkpoint());
        if (outcome instanceof BedSolve.Refused refused) throw new FlowsheetFailure("unit.solve", refused.reason());
        return (BedSolve.Solved) outcome;
    }

    /** {@code inlets} mixed at {@code pressure}: amounts, enthalpies, solids and tags added. */
    private static FlowStream passed(FlowThermo thermo, double pressure, List<FlowStream> inlets) {
        double[] amounts = new double[thermo.axis().size()];
        double enthalpy = 0, guess = 0, total = 0;
        var solids = com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        var flowing = new ArrayList<FlowStream>();
        for (var s : inlets) {
            if (s.empty()) continue;
            flowing.add(s);
            for (int k = 0; k < amounts.length; k++) amounts[k] += s.amountsView()[k];
            enthalpy += s.enthalpy();
            guess += s.temperature() * s.total();
            total += s.total();
            solids = solids.plus(s.solids());
        }
        return thermo.atEnthalpy(pressure, enthalpy, amounts, guess / total, solids, SheetTags.mix(thermo, flowing));
    }

    /** {@code stream} as the bed's: its moles, its tags (the default contents where it states none) and its fluid's enthalpy. */
    private static BedStream bed(FlowThermo thermo, FlowStream stream, int tags) {
        int n = stream.amountsView().length;
        if (stream.empty()) return BedStream.empty(n, tags);
        var held = thermo.tagsOrDefault(stream);
        double[][] kg = held == null ? new double[tags][n] : held.kg();
        return new BedStream(stream.amounts(), kg, stream.state() == null ? stream.enthalpy() : stream.state().fluidEnthalpy());
    }

    /**
     * The zones' states after {@code age} process hours at this feed and setup: {@link BedLife#run} over the zones that hold
     * catalyst, in at most {@link #MOST_AGE_STEPS} steps of at least {@link #AGE_STEP_HOURS} (each laying its own hours), each
     * step a bed solve on its own thermo and catalysts. A refused step refuses the unit.
     */
    private static List<CatalystState> aged(Bed bed, FlowThermo thermo, double age) {
        var fresh = Collections.nCopies(bed.design().zones().size(), CatalystState.fresh(1));
        var filled = Filled.of(bed);
        if (filled.zones().isEmpty()) return fresh;
        int steps = (int) Math.min(MOST_AGE_STEPS, Math.max(1, Math.ceil(age / AGE_STEP_HOURS)));
        double step = age / steps;
        BedLife.Solve solve = (hours, worn, mark) -> {
            var solved = step(bed, thermo, filled.into(fresh, worn), step);
            return new BedLife.Solved(solved.passes(), solved.conditions(), solved.classes(), solved.readings());
        };
        var life = BedLife.run(filled.pellets(), filled.of(fresh), solve, age - step, step, new double[0], Regeneration.freeCarrier(bed.records()));
        return filled.into(fresh, life.states());
    }

    private static void readings(WiredUnit u, Report report, FlowThermo thermo, BedTable.Axis axis, BedSolve.Cuts cuts, ReactorDesign run, BedTable table,
                                 BedCycle.CycleResult result, BedStream effluent, FlowStream feed, FlowStream gas, FlowStream quench, BedStream feedBed, BedStream quenchBed, FlowStream out,
                                 double booked, BedThermo bedThermo) {
        double[] mass = axis.molarMass();
        var cycle = result.readings();
        double oil = 0;
        for (int i = 0; i < mass.length; i++) if (axis.cut()[i]) oil += effluent.moles()[i] * mass[i];
        int sulfur = axis.tag("sulfur"), nitrogen = axis.tag("nitrogen");
        if (oil > 0 && sulfur >= 0) report.reading(SULFUR_OUT, effluent.tag(sulfur) / oil);
        if (oil > 0 && nitrogen >= 0) report.reading(NITROGEN_OUT, effluent.tag(nitrogen) / oil);
        report.reading(SULFUR_REMOVED, cycle.sulfurRemoved());
        report.reading(NITROGEN_REMOVED, cycle.nitrogenRemoved());
        // The conversion: the cuts at or above the cut point that entered (feed and quench) and that left.
        double heavyIn = 0, heavyOut = 0;
        for (int i = 0; i < mass.length; i++)
            if (axis.cut()[i] && cuts.boilingKelvin()[i] >= CONVERSION_CUT_KELVIN) {
                heavyIn += (feedBed.moles()[i] + quenchBed.moles()[i]) * mass[i];
                heavyOut += effluent.moles()[i] * mass[i];
            }
        if (heavyIn > 0) report.reading(CONVERSION, 1 - heavyOut / heavyIn);
        report.reading(HYDROGEN_CONSUMED, result.hydrogen().consumed() * mass[axis.hydrogen()]);
        report.reading(PRESSURE_DROP, cycle.pressureDrop());
        report.reading(INLET_TEMPERATURE, feed.temperature());
        report.reading(MIXED_INLET_TEMPERATURE, table.reference().inletKelvin());
        report.reading(AVERAGE_TEMPERATURE, cycle.averageKelvin());
        report.reading(TEMPERATURE, out.temperature());
        report.reading(PRESSURE_OUT, out.pressure());
        report.reading(REACTION_HEAT, booked);
        report.reading(HYDROGEN_INLET, table.reference().hydrogenPascal());
        var state = out.state();
        if (state != null && FluidThermodynamics.holdsPhase(state, FluidThermodynamics.GAS)) {
            double[] moles = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.GAS);
            double total = 0;
            for (double m : moles) total += m;
            if (total > 0) report.reading(HYDROGEN_OUTLET, moles[axis.hydrogen()] / total * out.pressure());
        }
        double least = Double.NaN;
        for (int z = 0; z < table.zones().size(); z++) {
            var zone = table.zones().get(z);
            report.reading(zone(z, RISE), cycle.zoneRise()[z]);
            report.reading(zone(z, AVERAGE), zone.meanKelvin());
            report.reading(zone(z, OUTLET), zone.outletKelvin());
            report.reading(zone(z, INLET), zone.inletKelvin());
            report.reading(zone(z, HALF), zone.halfKelvin());
            report.reading(zone(z, DROP), zone.pressureDrop());
            var held = run.zones().get(z);
            if (held.catalyst().isPresent() && held.catalystKilograms() > 0) {
                report.reading(zone(z, WETTING), zone.wetting());
                least = Double.isNaN(least) ? zone.wetting() : Math.min(least, zone.wetting());
            }
        }
        if (!Double.isNaN(least)) report.reading(LEAST_WETTING, least);
        // Each thermowell's temperature, in the door's order: the table holds a zone's wells in that order (BedSolve.wells).
        int[] taken = new int[table.zones().size()];
        for (int j = 0; j < run.thermowells().size(); j++) {
            int z = run.thermowells().get(j).zone();
            if (z < 0 || z >= taken.length) continue;
            double[] kelvin = table.zones().get(z).wellKelvin();
            if (taken[z] < kelvin.length) report.reading(well(j), kelvin[taken[z]++]);
        }
        for (int d = 0; d < cycle.quenchKilogramsPerSecond().length; d++) report.reading(quenchFlow(d), cycle.quenchKilogramsPerSecond()[d]);

        // The top zone's inlet as a flash finds it, at its own temperature: the sizing's regime and back-mixing rows read it.
        var top = feedBed.plus(bed(thermo, gas, axis.tags().size()));
        if (bedThermo.tp(table.zones().getFirst().inletKelvin(), run.sets().outletPascal(), top.moles(), thermo.checkpoint()) instanceof Phases phases) {
            double liquid = 0, vapour = 0;
            for (int i = 0; i < mass.length; i++) {
                liquid += phases.liquidMoles()[i] * mass[i];
                vapour += phases.gasMoles()[i] * mass[i];
            }
            report.reading(LIQUID_FLUX, liquid / run.area());
            report.reading(GAS_FLUX, vapour / run.area());
            if (liquid > 0) {
                report.reading(LIQUID_DENSITY, phases.liquidDensity());
                report.reading(LIQUID_VISCOSITY, phases.liquidViscosity());
            }
        }

        // What the bed met: the table's notices and the cycle's conditions (a quench shorter than its flow by rounding only: the
        // unit took it all above).
        for (var notice : table.notices()) report.note(Note.warning(u.id(), "trickle_bed." + notice.name().toLowerCase(Locale.ROOT)));
        for (var condition : result.conditions())
            if (condition != BedCycle.Condition.QUENCH_SHORT) report.note(Note.warning(u.id(), "trickle_bed." + condition.name().toLowerCase(Locale.ROOT)));
        // An inlet below what the bed needs: the set and the drop below the point it enters.
        double drop = cycle.pressureDrop(), outlet = run.sets().outletPascal();
        if (!feed.empty() && feed.pressure() < outlet + drop) report.note(Note.warning(u.id(), "trickle_bed.inlet_pressure", FEED));
        if (!gas.empty() && gas.pressure() < outlet + drop) report.note(Note.warning(u.id(), "trickle_bed.inlet_pressure", HYDROGEN));
        if (!quench.empty()) {
            int first = -1;
            for (int d = 0; d < run.distributors().size() && first < 0; d++) if (run.sets().quenchKilogramsPerSecond()[d] > 0) first = d;
            double below = first < 0 ? 0 : table.dropBelow(first);
            if (quench.pressure() < outlet + below) report.note(Note.warning(u.id(), "trickle_bed.inlet_pressure", QUENCH));
        }
    }
}
