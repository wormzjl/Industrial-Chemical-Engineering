package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Wear;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The catalyst shop's test (batch 2026-12-12-catalyst-item-shop, C1.6; CATALYST_WORK_PLAN.md 8.1 and 8.2, C2.3): a design on
 * three standard feeds, each through one reference bed at its own fixed conditions, the bed held at the feed's temperature
 * along its length as a pilot reactor in its furnace is ({@link Held}): one adiabatic zone without quench ran the gas oil and
 * the residue away (outlets 464 and 518 °C, every design near full removal), so the test could not tell designs apart. Nothing is solved for: the conditions
 * are the test's, the bed only simulates (the owner, 2026-12-12). Per feed: one {@link BedSolve} on the fresh catalyst,
 * sulfided, and its life ({@link BedLife}) over {@link #SPAN_HOURS} in steps of {@link #STEP_HOURS}, ending early where the
 * bed is spent (its pore mouths closed). Pure, on the shop's own thread ({@code CatalystTestRunner}), never on the tick;
 * {@code checkpoint} is called in every flash and march step and may throw to stop.
 *
 * <p>The feeds are made from the catalog's cut components by boiling range ({@link Feed}), never from a named crude: each
 * cut whose boiling range lies inside the feed's range counts whole, a cut across one of its ends by the share of its range
 * inside, every counted cut one unit of mass (no assay is read). Each cut carries its own record's contents
 * ({@link MaterialCatalog#contentProfile}: sulfur, its hindered and refractory parts, nitrogen, metals, asphaltenes, resins).
 * The hydrogen is pure, at the feed's ratio of normal cubic metres per cubic metre of oil at standard conditions.
 */
public final class CatalystTrial {
    private CatalystTrial() {
    }

    /** The test's span and step, h. */
    public static final double SPAN_HOURS = 20_000, STEP_HOURS = 500;
    /** The hour at which the life's sulfur removal is read. */
    public static final double READ_HOURS = 2000;
    /**
     * The reference bed: one zone in a vessel of this diameter, m, set this high, m, filled with the design's catalyst. The
     * height sets the liquid's flux (space velocity times height times density; the diameter cancels): the largest zone,
     * 7 m, gives 0.57 to 2.5 kg/m²s over the three feeds, where a 2 m bed left the residue's pellets a third wetted.
     */
    public static final double DIAMETER = 1, HEIGHT = 7;
    /** A normal cubic metre of gas, mol: 0.022414 m³/mol at 273.15 K and 101.325 kPa. */
    public static final double NORMAL_CUBIC_METRE = .022414;
    /** The light compounds the bed's axis carries beside the cuts: the hydrogen, its products and the cracking's light ends. */
    public static final List<String> COMPOUNDS = List.of("Hydrogen", "HydrogenSulfide", "Ammonia", "N-butane", "N-pentane");

    /**
     * A standard feed: its key under {@code gui.icheme.catalyst_shop.feed.}, its boiling range (K; the upper end infinite for
     * a residue), and the test's conditions on it: the inlet temperature (K), the outlet pressure (Pa), the liquid space velocity
     * (/h, of oil at standard conditions over the bed's volume) and the hydrogen to oil ratio (Nm³/m³).
     */
    public enum Feed {
        /** A straight-run diesel, 250 to 370 °C, at 340 °C, 6 MPa, 1.5 /h and 250 Nm³/m³. */
        DIESEL("diesel", 523.15, 643.15, 613.15, 6e6, 1.5, 250),
        /** A vacuum gas oil, 370 to 550 °C, at 370 °C, 10 MPa, 1.0 /h and 500 Nm³/m³. */
        VACUUM_GAS_OIL("vacuum_gas_oil", 643.15, 823.15, 643.15, 10e6, 1.0, 500),
        /** An atmospheric residue, all above 370 °C, at 380 °C, 15 MPa, 0.3 /h and 800 Nm³/m³. */
        ATMOSPHERIC_RESIDUE("atmospheric_residue", 643.15, Double.POSITIVE_INFINITY, 653.15, 15e6, .3, 800);

        public final String key;
        public final double fromKelvin, toKelvin, kelvin, pascal, spaceVelocity, gasToOil;

        Feed(String key, double fromKelvin, double toKelvin, double kelvin, double pascal, double spaceVelocity, double gasToOil) {
            this.key = key;
            this.fromKelvin = fromKelvin;
            this.toKelvin = toKelvin;
            this.kelvin = kelvin;
            this.pascal = pascal;
            this.spaceVelocity = spaceVelocity;
            this.gasToOil = gasToOil;
        }
    }

    /** A feed's test: done, or refused with the reason a player reads. */
    public sealed interface Outcome permits Tested, Refused {
    }

    /** A test refused: the bed solve or the design refused, with its reason. */
    public record Refused(String reason) implements Outcome {
    }

    /**
     * A feed tested: the shares of its sulfur, nitrogen and metals the fresh bed removed ({@code metals} NaN where the feed
     * carries none); the free metal's effectiveness in the fresh pellet (the 1.5 nm class, {@link Wear.Pass#effectiveness});
     * the sulfur removed after {@link #READ_HOURS} (NaN where the life ended before); the hours after which the bed was spent,
     * its pore mouths closed (NaN where it was not); and where a later step's solve refused, its hours and reason (NaN and
     * empty where none did).
     */
    public record Tested(double sulfur, double nitrogen, double metals, double effectiveness, double sulfurAfter, double spentHours, double stoppedHours,
                         String stoppedWhy) implements Outcome {
    }

    /** The bed's fixed parts on one thermo: its axis, cuts and catalytic records. */
    public record Bed(BedThermo thermo, BedTable.Axis axis, BedSolve.Cuts cuts, List<Reaction> records, MaterialCatalog catalog, String packageId) {
    }

    /**
     * The bed of {@code catalog}'s network package: the engine's thermo on its cuts (its components of kind
     * {@code petroleum_fraction}) and {@link #COMPOUNDS}, without water; the axis on the thermo's order with the catalog's tags;
     * the cuts; the catalytic records. Call inside {@code MaterialRuntime.with} on the same catalog and package.
     */
    public static Bed bed(MaterialCatalog catalog, String packageId) {
        var components = new ArrayList<String>();
        for (String id : catalog.requirePackage(packageId).components()) if (catalog.name(id).kind().equals("petroleum_fraction")) components.add(id);
        components.addAll(COMPOUNDS);
        var thermo = new EngineBedThermo(com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.forNetwork(catalog, packageId).on(components, false));
        var axis = thermo.axis(catalog.tags());
        var records = catalog.reactions().stream().filter(r -> r.law() instanceof Reaction.Catalytic).toList();
        return new Bed(thermo, axis, BedSolve.Cuts.of(catalog, packageId, axis), records, catalog, packageId);
    }

    /** The reference bed of {@code design}: one zone of {@link #HEIGHT} m in a vessel of {@link #DIAMETER} m, full of its catalyst. */
    public static ReactorDesign reference(CatalystDesign design, Pellet pellet, double pascal) {
        double kilograms = ReactorDesign.capacityKilograms(HEIGHT, DIAMETER, pellet.bulkDensity());
        return new ReactorDesign(DIAMETER, List.of(new ReactorDesign.Zone(HEIGHT, Optional.of(design), kilograms)), List.of(), List.of(), new ReactorDesign.Sets(pascal, new double[0]));
    }

    /**
     * Each component's mass share of {@code feed}, on {@code axis}: the cuts by the share of their boiling range inside the
     * feed's, normalised; 0 for every other component.
     */
    public static double[] shares(Feed feed, BedTable.Axis axis, MaterialCatalog catalog) {
        int n = axis.components().size();
        double[] w = new double[n];
        double total = 0;
        for (int i = 0; i < n; i++) {
            if (!axis.cut()[i]) continue;
            var name = catalog.name(axis.components().get(i));
            Double lower = name.lowerKelvin(), upper = name.upperKelvin();
            double a = lower == null ? 0 : lower, b = upper == null ? Double.POSITIVE_INFINITY : upper;
            double inside = Math.max(0, Math.min(b, feed.toKelvin) - Math.max(a, feed.fromKelvin));
            double share;
            if (Double.isInfinite(b)) share = Double.isInfinite(feed.toKelvin) || a < feed.toKelvin ? (a >= feed.fromKelvin ? 1 : 0) : 0;
            else share = inside / (b - a);
            w[i] = share;
            total += share;
        }
        if (!(total > 0)) throw new IllegalStateException("no cut of the catalog boils inside the feed " + feed.key);
        for (int i = 0; i < n; i++) w[i] /= total;
        return w;
    }

    /**
     * {@code kilograms} per second of {@code feed} on {@code bed}'s axis: each cut's moles and its record's contents
     * ({@link MaterialCatalog#contentProfile}, kg of tag per kg of cut). The enthalpy is 0: the inlet's is set by its flash.
     */
    public static BedStream oil(Feed feed, Bed bed, double kilograms) {
        var axis = bed.axis();
        var stream = BedStream.empty(axis.components().size(), axis.tags().size());
        double[] w = shares(feed, axis, bed.catalog());
        double[][] profile = bed.catalog().contentProfile(bed.packageId());
        var conserved = bed.catalog().conservedComponents(bed.packageId());
        for (int i = 0; i < w.length; i++) {
            if (!(w[i] > 0)) continue;
            double kg = w[i] * kilograms;
            stream.moles()[i] = kg / axis.molarMass()[i];
            int k = conserved.indexOf(axis.components().get(i));
            if (k < 0) continue;
            for (int t = 0; t < axis.tags().size() && t < profile.length; t++) stream.tags()[t][i] = kg * profile[t][k];
        }
        return stream;
    }

    /** The standard density of {@code feed}'s oil on {@code bed}, kg/m³. */
    public static double standardDensity(Feed feed, Bed bed) {
        double[] w = shares(feed, bed.axis(), bed.catalog());
        double[] moles = new double[w.length];
        for (int i = 0; i < w.length; i++) moles[i] = w[i] / bed.axis().molarMass()[i];
        return bed.thermo().standardDensity(moles);
    }

    /** {@code design} tested on {@code feed} in {@code bed}; a refusal of the design or of the bed solve is a {@link Refused}. */
    public static Outcome test(CatalystDesign design, Feed feed, Bed bed, Runnable checkpoint) {
        return test(design, feed, bed, checkpoint, (hours, solved) -> {});
    }

    /** {@link #test}, each step's solve shown to {@code watch} with its hour (the test's readings). */
    public static Outcome test(CatalystDesign design, Feed feed, Bed bed, Runnable checkpoint, java.util.function.BiConsumer<Double, BedSolve.Solved> watch) {
        Pellet pellet;
        ReactorDesign reactor;
        try {
            pellet = Pellet.of(CatalystDesign.checked(design), bed.catalog().catalysts());
            reactor = ReactorDesign.checked(reference(design, pellet, feed.pascal), bed.catalog().catalysts());
        } catch (IllegalArgumentException refused) {
            return new Refused(refused.getMessage());
        }
        var axis = bed.axis();
        double density = standardDensity(feed, bed);
        double volume = reactor.zones().getFirst().catalystKilograms() / pellet.bulkDensity();
        double oilVolume = feed.spaceVelocity * volume / 3600; // m³/s at standard conditions
        double oil = oilVolume * density;
        var stream = oil(feed, bed, oil);
        var gas = BedStream.empty(axis.components().size(), axis.tags().size());
        gas.moles()[axis.hydrogen()] = feed.gasToOil * oilVolume / NORMAL_CUBIC_METRE;
        var held = new Held(bed.thermo(), feed.kelvin);
        var flash = bed.thermo().tp(feed.kelvin, feed.pascal, stream.plus(gas).moles(), checkpoint);
        if (flash instanceof BedThermo.Refused r) return new Refused(r.reason());
        var inlet = new BedStream(stream.moles(), stream.tags(), ((Phases) flash).enthalpy());
        var hydrogen = new BedStream(gas.moles(), gas.tags(), 0);
        var catalysts = BedSolve.Catalysts.of(reactor, bed.catalog().catalysts());
        boolean metals = false;
        for (String m : List.of("nickel", "vanadium")) {
            int t = axis.tag(m);
            if (t >= 0 && stream.tag(t) > 0) metals = true;
        }
        var first = new BedSolve.Solved[1];
        double[] after = {Double.NaN};
        BedLife.Solve solve = (hours, states, mark) -> {
            if (com.wormzjl.icheme.science.catalyst.Regeneration.spent(pellet, states.getFirst())) throw new Spent(hours);
            var inputs = new BedSolve.Inputs(reactor, catalysts, bed.records(), axis, bed.cuts(), states, inlet, hydrogen, List.of(), STEP_HOURS);
            var outcome = BedSolve.solve(inputs, held, checkpoint);
            if (outcome instanceof BedSolve.Refused r) throw new Refusal(hours, r.reason());
            var s = (BedSolve.Solved) outcome;
            if (first[0] == null) first[0] = s;
            watch.accept(hours, s);
            if (Double.isNaN(after[0]) && hours >= READ_HOURS - 1e-9) after[0] = s.readings().sulfur();
            return new BedLife.Solved(s.passes(), s.conditions(), s.classes(), s.readings());
        };
        double spent = Double.NaN, stopped = Double.NaN;
        String why = "";
        try {
            BedLife.run(List.of(pellet), List.of(CatalystState.fresh(1)), solve, SPAN_HOURS, STEP_HOURS, new double[0]);
        } catch (Spent end) {
            spent = end.hours;
        } catch (Refusal refused) {
            if (first[0] == null) return new Refused(refused.getMessage());
            // A step later in the life refused: the fresh bed stands, and the life is read to where it stopped.
            stopped = refused.hours;
            why = refused.getMessage();
        }
        var fresh = first[0];
        if (fresh == null) return new Refused("the bed solve gave nothing");
        var r = fresh.readings();
        double effectiveness = fresh.passes().isEmpty() ? Double.NaN : fresh.passes().getFirst().effectiveness()[0];
        return new Tested(r.sulfur(), r.nitrogen(), metals ? r.metals() : Double.NaN, effectiveness, after[0], spent, stopped, why);
    }

    /**
     * A thermo holding the bed at {@code kelvin}: its phase flash at the held temperature, and no heat capacity to rise with
     * (a pilot reactor's furnace takes the reactions' heat). The engine's phases, densities and viscosities stand.
     */
    record Held(BedThermo engine, double kelvin) implements BedThermo {
        @Override public List<String> components() {
            return engine.components();
        }

        @Override public Flash tp(double k, double pascal, double[] moles, Runnable checkpoint) {
            return engine.tp(k, pascal, moles, checkpoint);
        }

        @Override public Flash ph(double pascal, double joule, double[] moles, double guessKelvin, Runnable checkpoint) {
            return engine.tp(kelvin, pascal, moles, checkpoint);
        }

        @Override public double standardDensity(double[] moles) {
            return engine.standardDensity(moles);
        }

        @Override public double heatCapacity(Phases phases) {
            return Double.POSITIVE_INFINITY;
        }
    }

    /** The bed spent before a step: the life ends there. */
    private static final class Spent extends RuntimeException {
        final double hours;

        Spent(double hours) {
            super(null, null, false, false);
            this.hours = hours;
        }
    }

    /** The bed solve refused the step at {@code hours}. */
    private static final class Refusal extends RuntimeException {
        final double hours;

        Refusal(double hours, String reason) {
            super(reason, null, false, false);
            this.hours = hours;
        }
    }
}
