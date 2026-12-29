package com.wormzjl.icheme.science.flowsheet.metallurgy;

import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.Wiring;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.integrity.ColumnParts;
import com.wormzjl.icheme.science.integrity.CorrosionDigest;
import com.wormzjl.icheme.science.integrity.CorrosionLaw;
import com.wormzjl.icheme.science.integrity.CorrosionStandard;
import com.wormzjl.icheme.science.integrity.CorrosionStandards;
import com.wormzjl.icheme.science.integrity.ErosionLaw;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import com.wormzjl.icheme.science.integrity.Mechanism;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.integrity.StockDigest;
import com.wormzjl.icheme.science.integrity.WallState;
import com.wormzjl.icheme.science.plant.column.ColumnPartsInput;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The process simulator's Materials tab (batch 2026-11-16-fouling-corrosion, WP6): each unit of a solved sheet rated for each
 * material of construction, from the streams on its ports, by the world's own laws ({@link CorrosionLaw}, {@link ErosionLaw}). A
 * structure has one material, so its worst stream governs. A control valve has no wall: its row is its trim's life. Mixers,
 * splitters and filters are pipe fittings with no wall and get no row. The corrosive air (M9) is not rated: a sheet has no place in
 * the world. Lives run on the server's default corrosion year ({@link WallState#DEFAULT_YEAR_PROCESS_HOURS}, 500 process hours): the
 * simulator is a client tool and reads no server setting. State, rebuilt with every rating, never saved: the player's choice is a sizing fact ({@code SizingFacts.UnitFacts#material}).
 * Pure; no Minecraft types.
 *
 * <p>A stream with tags (a sheet whose crude states its contents) is read as the world reads a stock ({@link StockDigest}, the
 * function {@code Integrity} calls): its sulfur and acid per kg, its ions and caustic, water's product for its pH; without tags,
 * the standard's static contents (batch 2026-11-16-solute-reaction-system, WP8d). A column is one wall (WP7g), rated as the
 * world's running column is: at its worst spot ({@link ColumnParts#rating}: its feed as it enters, its products and the V3
 * inspection's top through {@link ColumnPartsInput}), one row with that spot's mechanism, wet and pH.</p>
 */
public final class SheetMetallurgy {
    private SheetMetallurgy() {
    }

    /** The rates, mm/y, up to which a row's lamp is green and yellow (amber); above, red. */
    public static final double GREEN = .1, AMBER = .5;
    /** The sheet unit types that become a constructed structure with a fluid device, and so have a wall. */
    public static final Set<String> WALLED = Set.of("drum", "storage_tank", "exchanger", "kettle", "cooler", "fired_heater", "flare", "chimney",
            "batch_still", "column", "pump", "compressor", "ejector", "vacuum_pump", "combustion_engine", "gas_turbine", "steam_turbine");
    /** The types whose heat side erodes at its lines' speed where its streams carry solids. */
    public static final Set<String> HEAT_SIDES = Set.of("exchanger", "kettle", "cooler", "fired_heater");
    /** A control valve: a trim row, no wall. */
    public static final String VALVE = "valve";

    /**
     * What one stream on a unit's port brings to its wall.
     *
     * @param stream     its id on the run
     * @param digest     its digest ({@link CorrosionStandard#digest})
     * @param solidShare its inert solid mass share, 0 to 1 (crystals melt and do not count)
     * @param speed      its line's speed as the sizing has it, m/s; 0 for none
     */
    public record StreamService(String stream, CorrosionDigest digest, double solidShare, double speed) {
    }

    /**
     * One material on a unit.
     *
     * @param mechanism the governing mechanism, null where nothing acts
     * @param rate      mm/y
     * @param life      process hours until a new wall is through; infinite at rate 0
     * @param wet       whether the governing stream or spot is wet (WP7g), false where nothing acts
     * @param ph        its pH, NaN for none
     */
    public record Rated(Metallurgy material, @Nullable Mechanism mechanism, double rate, double life, Lamp lamp, boolean wet, double ph) {
        /** A rating with no attack's water named. */
        public Rated(Metallurgy material, @Nullable Mechanism mechanism, double rate, double life, Lamp lamp) {
            this(material, mechanism, rate, life, lamp, false, Double.NaN);
        }
    }

    /**
     * A control valve's trim.
     *
     * @param drop   Pa
     * @param speed  m/s, {@link ErosionLaw#trimSpeed}
     * @param life   process hours until its health is gone; infinite without solids
     */
    public record Trim(double drop, double density, double solidShare, double speed, double life) {
    }

    /**
     * One row of the tab.
     *
     * @param temperature the hottest stream's, K
     * @param ratings     one per material, in {@link Metallurgy} order; empty for a valve. A column's: its worst spot's (WP7g)
     * @param trim        a valve's trim, null for a wall
     */
    public record Row(String unit, String type, double temperature, List<Rated> ratings, @Nullable Trim trim) {
        public Row {
            ratings = List.copyOf(ratings);
        }

        public boolean wall() {
            return trim == null;
        }

        public Rated rated(Metallurgy material) {
            return ratings.get(material.ordinal());
        }

        /** Auto's choice ({@link SheetMetallurgy#auto}); carbon steel for a valve. */
        public Metallurgy auto() {
            return ratings.isEmpty() ? Metallurgy.CARBON_STEEL : SheetMetallurgy.auto(ratings);
        }

        /** The material built: {@code manual} where the player chose one, else Auto's. */
        public Metallurgy chosen(@Nullable Metallurgy manual) {
            return manual != null ? manual : auto();
        }
    }

    /** A sheet's rows, by unit id in sheet order. Empty before a steady run. */
    public record Rows(Map<String, Row> rows) {
        public static final Rows NONE = new Rows(Map.of());

        public Rows {
            rows = Collections.unmodifiableMap(new LinkedHashMap<>(rows));
        }
    }

    // ---- The laws on a unit ----

    /** A wall's lamp at {@code rate}, mm/y. */
    public static Lamp lamp(double rate) {
        if (!(rate > GREEN)) return Lamp.GREEN;
        return rate <= AMBER ? Lamp.YELLOW : Lamp.RED;
    }

    /**
     * {@code material} on {@code streams}: the worst stream governs, as a structure has one material. A stream's rate is its inside
     * rate ({@link CorrosionLaw#inside}) plus, where {@code erodes} (a heat side) and it carries solids at a speed, its erosion
     * ({@link ErosionLaw#wall}); erosion governs where it is the larger part.
     */
    public static Rated rate(Metallurgy material, List<StreamService> streams, boolean erodes) {
        Mechanism governing = null;
        double worst = 0;
        CorrosionDigest at = null;
        for (var s : streams) {
            var inside = CorrosionLaw.inside(material, s.digest());
            double erosion = erodes ? ErosionLaw.wall(material, s.solidShare(), s.speed()) : 0;
            double rate = Math.min(CorrosionLaw.MAX_RATE, inside.rate() + erosion);
            if (rate > worst) {
                worst = rate;
                governing = erosion > inside.rate() ? Mechanism.EROSION : inside.mechanism();
                at = s.digest();
            }
        }
        return rated(material, governing, worst, at != null && at.wet(), at == null ? Double.NaN : at.ph());
    }

    /** A rating at {@code rate}, mm/y: its life and lamp. */
    private static Rated rated(Metallurgy material, @Nullable Mechanism mechanism, double rate, boolean wet, double ph) {
        double life = WallState.lifeProcessSeconds(0, material.allowance(), rate, WallState.DEFAULT_YEAR_PROCESS_HOURS) / 3600;
        return new Rated(material, mechanism, rate, life, lamp(rate), wet, ph);
    }

    /** Every material on {@code streams}, in {@link Metallurgy} order. */
    public static List<Rated> ratings(List<StreamService> streams, boolean erodes) {
        var out = new ArrayList<Rated>();
        for (var m : Metallurgy.values()) out.add(rate(m, streams, erodes));
        return out;
    }

    /** Auto: the cheapest material whose lamp is green; where none is, the lowest rate, the cheaper on a tie. */
    public static Metallurgy auto(List<Rated> ratings) {
        Rated best = null;
        for (var r : ratings)
            if (r.lamp() == Lamp.GREEN && (best == null || r.material().cost() < best.material().cost())) best = r;
        if (best != null) return best.material();
        for (var r : ratings)
            if (best == null || r.rate() < best.rate() || r.rate() == best.rate() && r.material().cost() < best.material().cost()) best = r;
        return best == null ? Metallurgy.CARBON_STEEL : best.material();
    }

    /** A control valve's trim at drop {@code dropPa} on a liquid of {@code density} with inert solid share {@code solidShare}. */
    public static Trim trim(double dropPa, double density, double solidShare) {
        double speed = ErosionLaw.trimSpeed(dropPa, density);
        double perSecond = ErosionLaw.trim(solidShare, speed, WallState.DEFAULT_YEAR_PROCESS_HOURS);
        return new Trim(dropPa, density, solidShare, speed, perSecond > 0 ? 1 / perSecond / 3600 : Double.POSITIVE_INFINITY);
    }

    // ---- A solved sheet ----

    /**
     * Every row of {@code sheet} on {@code run}, whose streams stand on {@code thermo}'s axis (the network package's); a run that is not
     * steady has none. {@code sized}, the sizing on show, gives a heat side's line speeds; null for none (no erosion term).
     */
    public static Rows rate(Flowsheet drawn, FlowsheetRun run, FlowThermo thermo, SheetSizing.@Nullable Sized sized) {
        if (run.status() != FlowsheetRun.Status.STEADY) return Rows.NONE;
        // A passage's ends read as the roles they play, as the run and the sizing read them: a valve's in and out.
        var sheet = Wiring.roles(drawn);
        var standard = standard(thermo);
        var contents = Contents.of(thermo, standard);
        var rows = new LinkedHashMap<String, Row>();
        for (var unit : sheet.units()) {
            thermo.checkpoint().run();
            boolean valve = unit.type().equals(VALVE);
            if (!valve && !WALLED.contains(unit.type())) continue;
            if (valve) {
                var in = stream(sheet, run, unit.id(), "in");
                var out = stream(sheet, run, unit.id(), "out");
                if (in == null || in.state() == null || in.empty()) continue;
                double drop = out == null ? 0 : in.pressure() - out.pressure();
                rows.put(unit.id(), new Row(unit.id(), unit.type(), in.temperature(), List.of(), trim(drop, density(in.state()), solidShare(in.state()))));
                continue;
            }
            var streams = new ArrayList<StreamService>();
            double hottest = 0;
            for (var id : streamsOn(sheet, run, unit.id())) {
                var s = run.streams().get(id);
                if (s == null || s.empty() || s.state() == null) continue;
                var state = s.state();
                if (standard == null || standard.size() != state.componentCount()) continue;
                streams.add(new StreamService(id, contents.digest(standard, s), solidShare(state), speed(sized, id)));
                hottest = Math.max(hottest, state.temperature());
            }
            if (streams.isEmpty()) continue;
            var spots = unit.type().equals("column") ? spots(sheet, run, unit, thermo, standard) : List.<ColumnParts.Read>of();
            if (!spots.isEmpty()) {
                // The column is one wall (WP7g, the owner's decision of 2026-11-18): each material at its worst spot's rate.
                var worst = new ArrayList<Rated>();
                for (var m : Metallurgy.values()) {
                    var r = ColumnParts.rating(spots, m);
                    worst.add(rated(m, r.mechanism(), Math.min(CorrosionLaw.MAX_RATE, r.rate()), r.part() != null && r.wet(), r.part() == null ? Double.NaN : r.ph()));
                }
                rows.put(unit.id(), new Row(unit.id(), unit.type(), hottest, worst, null));
                continue;
            }
            rows.put(unit.id(), new Row(unit.id(), unit.type(), hottest, ratings(streams, HEAT_SIDES.contains(unit.type())), null));
        }
        return new Rows(rows);
    }

    /**
     * The spots of column {@code unit} (WP8d; WP7g) as the world's running column reads them ({@code ColumnOperation.spots}): the
     * stream on its feed port as it enters (its own flash: the liquid oil and free water wet the wall), then its products by port (overhead the off gas, water the sour water, the draws in
     * the door's order), each with its tags; the top at the V3 inspection's top tray with the reflux in moles over the
     * distillate's oil; the bottom at its bottom pressure. Empty without a standard or products.
     */
    public static List<ColumnParts.Read> spots(Flowsheet sheet, FlowsheetRun run, Flowsheet.Unit unit, FlowThermo thermo, @Nullable CorrosionStandard standard) {
        if (standard == null) return List.of();
        int n = standard.size(), water = standard.water();
        var tags = thermo.tagModel();
        var at = ColumnPartsInput.Tags.of(tags, standard);
        var list = new ArrayList<ColumnParts.Product>();
        double[] distillate = null;
        var ports = new ArrayList<>(List.of(new Outlet(ColumnUnit.FEED, ColumnParts.Stream.FEED, 0), new Outlet(ColumnUnit.OVERHEAD, ColumnParts.Stream.OFF_GAS, 0), new Outlet(ColumnUnit.DISTILLATE, ColumnParts.Stream.DISTILLATE, 0),
                new Outlet(ColumnUnit.WATER, ColumnParts.Stream.SOUR_WATER, 0), new Outlet(ColumnUnit.BOTTOMS, ColumnParts.Stream.BOTTOMS, 0)));
        var draws = ColumnDoor.of(unit.params()).draws();
        for (int j = 0; j < draws.size(); j++) ports.add(new Outlet(ColumnUnit.drawPort(draws.get(j)), ColumnParts.Stream.DRAW, j));
        for (var port : ports) {
            var s = stream(sheet, run, unit.id(), port.port());
            if (s == null || s.empty() || s.amountsView().length != n) continue;
            var moles = s.amounts();
            if (port.stream() == ColumnParts.Stream.DISTILLATE) distillate = moles;
            if (port.stream() == ColumnParts.Stream.FEED) {
                // The feed as it enters (WP7g, B): the stream's own flash, its liquid oil and free water; all vapour without one.
                var state = s.state();
                list.add(ColumnPartsInput.feed(tags, at, 0, moles, s.temperature(), s.pressure(), state == null ? null : state.liquidAmountsView().clone(),
                        state == null ? null : state.aqueousAmountsView().clone(), s.tags() == null ? null : s.tags().kg()));
                continue;
            }
            list.add(ColumnPartsInput.product(tags, at, port.stream(), port.index(), moles, s.temperature(), s.pressure(), s.tags() == null ? null : s.tags().kg()));
        }
        if (list.stream().noneMatch(p -> p.port() != ColumnParts.Stream.FEED)) return List.of();
        var report = run.reports().get(unit.id());
        var display = report == null ? null : report.display();
        var inspection = display == null ? null : display.inspection().orElse(null);
        var weights = thermo.model().molecularWeights();
        var read = inspection == null ? null : ColumnPartsInput.inspected(inspection, thermo.axis(), weights, water >= 0 ? thermo.axis().get(water) : "");
        var top = read == null || ColumnDoor.of(unit.params()).absorber() ? null : ColumnPartsInput.top(read.topTemperature(), read.topPressure(), read.refluxMass(), distillate, water, weights);
        if (top != null && inspection.input().chemistry() != null) top = ColumnPartsInput.wet(top, ColumnPartsInput.overhead(standard.chemistry(), list, read.topTemperature(), read.topPressure(),
                read.refluxTemperature(), read.refluxPressure(), read.refluxMass(), weights), list);
        return ColumnParts.read(standard, list, weights, top, read == null ? Double.NaN : read.bottomPressure(), ColumnPartsInput.dew());
    }

    /** A column's port and the stream and index its spot reads it as. */
    private record Outlet(String port, ColumnParts.Stream stream, int index) {}

    /**
     * What a sheet's streams are read on (WP8d): {@code thermo}'s tag axis and the indices {@link StockDigest} reads there.
     */
    private record Contents(com.wormzjl.icheme.science.solute.TagModel tags, StockDigest.Indices indices) {
        static Contents of(FlowThermo thermo, @Nullable CorrosionStandard standard) {
            return new Contents(thermo.tagModel(), standard == null ? null : StockDigest.Indices.of(thermo.tagModel(), standard.chemistry()));
        }

        CorrosionDigest digest(CorrosionStandard standard, FlowStream stream) {
            var state = java.util.Objects.requireNonNull(stream.state());
            if (stream.tags() == null) return SheetMetallurgy.digest(standard, state, stream.pH());
            return StockDigest.of(standard, new StockDigest.Phases(state.vaporAmountsView(), state.liquidAmountsView(), state.aqueousAmountsView(), state.temperature(), state.pressure()), tags, stream.tags(), stream.amountsView(), indices, stream.pH());
        }
    }

    /**
     * {@code stream}'s digest (WP8d): with tags, as the world reads a stock of them ({@link StockDigest}); with none,
     * {@link #digest(CorrosionStandard, FluidThermodynamics.State, double)} of its state. Its pH is the stream's own.
     */
    public static CorrosionDigest digest(CorrosionStandard standard, FlowStream stream, FlowThermo thermo) {
        return Contents.of(thermo, standard).digest(standard, stream);
    }

    /** The corrosion standard of {@code thermo}'s compound list, or null where it cannot be built. */
    public static @Nullable CorrosionStandard standard(FlowThermo thermo) {
        return CorrosionStandards.of(thermo.catalog(), thermo.packageId(), thermo.axis(), thermo.model().molecularWeights()).apply(thermo.axis());
    }

    /**
     * The design fouling deposit of a heat side whose stream enters as {@code in} and leaves as {@code out}, m²K/W (batch
     * 2026-11-16-fouling-corrosion, WP5, plan section 12): the deposit the walls grow towards on it,
     * {@link FoulingLaw#asymptote} of the hotter end's digest and solid share, as the walls read a side by the hotter end of
     * its passage, with the hardness of the water arriving (the colder end's, {@link #hardness}) and the row keyed on the
     * hotter end's temperature (a sheet solves no wall; no side boils dry here). 0 for a clean service (gas, steam, a light clean liquid), and where no standard can be built. An oil side
     * the surface coking law fouls (WP4s, S5) is sized on {@link FoulingLaw#FOULED} plus its particulate part, capped: its
     * hotter end at or above the record's window with an oil liquid whose factor {@code p} (from the cuts' default contents,
     * the static path) is above 0; {@code model} is the stream's model (its tag axis), {@code records} the catalog's.
     */
    public static double designFouling(@Nullable CorrosionStandard standard, FlowStream in, @Nullable FlowStream out, FluidThermodynamics model,
                                       java.util.List<com.wormzjl.icheme.science.reaction.Reaction> records) {
        return designFouling(standard, in, out, model, records, FoulingLaw.INTAKE_HARDNESS);
    }

    /**
     * {@link #designFouling(CorrosionStandard,FlowStream,FlowStream,FluidThermodynamics,java.util.List)} on a sheet whose water
     * holds {@code waterHardness} (kg per kg, the design basis's, batch 2026-12-04-steam-generation WP9): a water stream that
     * states no contents carries it.
     */
    public static double designFouling(@Nullable CorrosionStandard standard, FlowStream in, @Nullable FlowStream out, FluidThermodynamics model,
                                       java.util.List<com.wormzjl.icheme.science.reaction.Reaction> records, double waterHardness) {
        var end = out == null || out.empty() || out.state() == null || in.state() != null && !in.empty() && in.temperature() >= out.temperature() ? in : out;
        if (standard == null || end.empty() || end.state() == null || standard.size() != end.state().componentCount()) return 0;
        var digest = digest(standard, end.state(), end.pH());
        var arriving = end == in ? out == null || out.empty() || out.state() == null ? in : out : in;
        double asymptote = FoulingLaw.asymptote(digest, solidShare(end.state()), hardness(arriving, model, waterHardness), false, digest.temperature());
        return cokes(end.state(), model, records) ? Math.min(FoulingLaw.CAP, FoulingLaw.FOULED + asymptote) : asymptote;
    }

    /**
     * The hardness of {@code stream}'s free water, kg per kg (batch 2026-12-04-steam-generation, plan 3.7): its tags' where it
     * states them, {@link FoulingLaw#INTAKE_HARDNESS} (the intake's 110 mg/kg) where it states none, so a sheet without water
     * tags sizes water exchangers as before.
     */
    static double hardness(FlowStream stream, FluidThermodynamics model) {
        return hardness(stream, model, FoulingLaw.INTAKE_HARDNESS);
    }

    /** {@link #hardness(FlowStream,FluidThermodynamics)} with {@code waterHardness} (the sheet's, kg per kg) where the stream states no tags. */
    public static double hardness(FlowStream stream, FluidThermodynamics model, double waterHardness) {
        if (stream.tags() == null || stream.state() == null) return waterHardness;
        var state = stream.state();
        var tags = model.tagModel();
        return StockDigest.hardness(new StockDigest.Phases(state.vaporAmountsView(), state.liquidAmountsView(), state.aqueousAmountsView(), state.temperature(), state.pressure()),
                tags, stream.tags(), stream.amountsView(), tags.indexOf("hardness"));
    }

    /** {@link #designFouling(CorrosionStandard,FlowStream,FlowStream,FluidThermodynamics,java.util.List)} on {@code thermo}'s model and catalog. */
    public static double designFouling(@Nullable CorrosionStandard standard, FlowStream in, @Nullable FlowStream out, FlowThermo thermo) {
        return designFouling(standard, in, out, thermo.model(), thermo.catalog().reactions());
    }

    /** The same on a sheet whose water holds {@code waterHardness}, kg per kg (WP9). */
    public static double designFouling(@Nullable CorrosionStandard standard, FlowStream in, @Nullable FlowStream out, FlowThermo thermo, double waterHardness) {
        return designFouling(standard, in, out, thermo.model(), thermo.catalog().reactions(), waterHardness);
    }

    /** Whether the surface coking record fouls an oil side whose hotter end is {@code state} (S5): in its window, with a factor above 0. */
    static boolean cokes(FluidThermodynamics.State state, FluidThermodynamics model, java.util.List<com.wormzjl.icheme.science.reaction.Reaction> records) {
        var record = com.wormzjl.icheme.science.fluid.network.SurfaceCoking.record(records);
        if (record == null || !(record.law() instanceof com.wormzjl.icheme.science.reaction.Reaction.ThresholdDeposit law)) return false;
        if (state.temperature() < record.window().minimumKelvin() || !FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL)) return false;
        var oil = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.OIL);
        var mw = model.molecularWeights();
        double mass = 0;
        for (int c = 0; c < oil.length; c++) mass += oil[c] * mw[c];
        var v = state.vaporAmountsView(); var l = state.liquidAmountsView(); var a = state.aqueousAmountsView();
        var total = new double[v.length];
        for (int c = 0; c < total.length; c++) total[c] = v[c] + l[c] + a[c];
        var p = com.wormzjl.icheme.science.fluid.network.SurfaceCoking.precursors(model.tagModel(), null, total, state, mass);
        return law.factor(p[0], p[1], p[2]) > 0;
    }

    /** {@code state}'s digest: its oil liquid and aqueous liquid as the walls read them (WP2), its water's {@code pH} as read (NaN: none). */
    public static CorrosionDigest digest(CorrosionStandard standard, FluidThermodynamics.State state, double pH) {
        var v = state.vaporAmountsView();
        var l = state.liquidAmountsView();
        var a = state.aqueousAmountsView();
        var total = new double[v.length];
        for (int c = 0; c < total.length; c++) total[c] = v[c] + l[c] + a[c];
        return standard.digest(total, state.temperature(), state.pressure(), l, a, null, null, com.wormzjl.icheme.science.aqueous.WaterReader.Ions.NONE, pH);
    }

    /** The inert solids' share of {@code state}'s mass, 0 to 1. */
    static double solidShare(FluidThermodynamics.State state) {
        double solids = state.solids().withoutCrystals().massKg(), mass = state.mass();
        if (!(solids > 0) || !(mass > 0)) return 0;
        double share = solids / mass;
        return Double.isFinite(share) ? Math.min(share, 1) : 0;
    }

    private static double density(FluidThermodynamics.State state) {
        double v = state.volume();
        return v > 0 ? state.mass() / v : 0;
    }

    /** A line's speed as {@code sized} has it, m/s: its volume flow over its runs' bore; 0 with no size. */
    private static double speed(SheetSizing.@Nullable Sized sized, String stream) {
        var line = sized == null ? null : sized.lines().get(stream);
        if (line == null || line.size() == null || !line.line().flows()) return 0;
        double bore = line.size().bore();
        double v = line.line().volume() / (line.size().runs() * Math.PI * bore * bore / 4);
        return Double.isFinite(v) && v > 0 ? v : 0;
    }

    /** The streams on {@code unit}'s ports: those wired to it, and its free outlets ({@code unit:port}), in sheet order. */
    static List<String> streamsOn(Flowsheet sheet, FlowsheetRun run, String unit) {
        var ids = new LinkedHashSet<String>();
        for (var stream : sheet.streams())
            if (stream.from() != null && stream.from().unit().equals(unit) || stream.to() != null && stream.to().unit().equals(unit)) ids.add(stream.id());
        String free = unit + ":";
        for (var id : run.streams().keySet()) if (id.startsWith(free)) ids.add(id);
        return List.copyOf(ids);
    }

    /** What is on {@code unit}'s {@code port}: its wired stream, or its free outlet's own. */
    private static @Nullable FlowStream stream(Flowsheet sheet, FlowsheetRun run, String unit, String port) {
        for (var stream : sheet.streams()) {
            if (stream.from() != null && stream.from().unit().equals(unit) && stream.from().port().equals(port)) return run.streams().get(stream.id());
            if (stream.to() != null && stream.to().unit().equals(unit) && stream.to().port().equals(port)) return run.streams().get(stream.id());
        }
        return run.streams().get(unit + ":" + port);
    }
}
