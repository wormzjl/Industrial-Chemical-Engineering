package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.Activity;
import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.CatalystSupport;
import com.wormzjl.icheme.science.catalyst.CokeLaw;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Wear;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.math.StiffMarch;
import com.wormzjl.icheme.science.reaction.Cracking;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Function;

/**
 * The bed solve: the reactor as the player set it up, zone by zone from the top, on the streams that reach it,
 * giving the table the cycle applies ({@link BedTable}) and each zone's pass for the wear ({@link BedLife}). A zone's catalyst is one bulk with one state. It solves for
 * nothing: no temperature, flow or size is searched. Pure; on a worker, never on the tick.
 *
 * <p>Per zone:
 * <ol>
 * <li>the inlet: the zone above's outlet with the distributor's quench (the top zone: the feed with the hydrogen), by a {@code ph}
 * flash at the outlet pressure set (the bed's pressure drop, a few tenths of a bar against tens of bars, does not move the
 * flash);</li>
 * <li>a zone with no catalyst item has no bed: its stream passes unchanged;</li>
 * <li>the hydraulics at the inlet's phases (pressure drop over the filled height, liquid saturation, wetting);</li>
 * <li>the march ({@link StiffMarch}) from the zone's top to its bottom over the catalyst's mass, in two halves around the
 * half-way flash, on the zone's one wear ({@link Activity}): the states are each sulfur, nitrogen and acid class's extent {@code u} ({@code -ln} of its share left),
 * marched as {@code ln(1 + u)} (smooth, and a fixed tolerance on it is a relative one on a large extent), each cut's
 * saturation (its share of the capacity held) and each cut's mass cracked over the zone's cut flow (the products crack too); the gas's hydrogen, hydrogen sulfide and ammonia and the temperature's rise follow from them. The rise is
 * the heat over the stream's heat capacity, the slope taken from the last flash: the zone above's for the first half (the
 * top zone: the thermo's heat capacity, or the stated estimate), the half-way {@code ph} flash's for the second;</li>
 * <li>the metals and asphaltenes by one {@link Wear#pass} at the zone's mean temperature over the catalyst (each half's
 * integral of the march's temperature, trapezoids between accepted steps, scaled so the half's ends meet its flashes); a
 * thermowell reads the march's own temperature at its depth, scaled the same way;</li>
 * <li>the oil's thermal cracking ({@link Thermal}) by the time the bed holds it, in the pellets' pores and round them, at the
 * march's temperatures: every cut's rate has one activation energy, so one integral a half gives every cut's extent. The march
 * leaves out its heat and hydrogen, which the half-way and outlet flashes take in;</li>
 * <li>the outlet by the cycle's own arithmetic ({@link BedCycle#apply}) at the zone's extents and a {@code ph} flash at the
 * inlet's enthalpy plus the heat, so the zone's energy closes exactly and the march's rise serves the kinetics only.</li>
 * </ol>
 * Three flashes a zone. A zone with no liquid has no rates ({@link BedTable.Notice#DRY_ZONE}: the bed has no law for
 * vapour-phase hydrotreating). A refused flash or a march that did not complete refuses the solve.
 */
public final class BedSolve {
    private BedSolve() {
    }

    /** The march's tolerance on the states: on {@code ln(1 + u)}, so a class's share left to a relative {@code 1e-4 (1 + u)}. */
    public static final double TOLERANCE = 1e-4;
    /** The coke law's reference hydrogen pressure, Pa (the law check's {@code COKE_REF.pH2}; its temperature is {@link CokeLaw#REFERENCE_KELVIN}). */
    public static final double COKE_REFERENCE_PASCAL = 12e6;
    /** The stated heat capacity estimate: hydrogen J/(mol K), every other component J/(kg K) (stated, no source; see {@link BedThermo#heatCapacity}). */
    public static final double HYDROGEN_HEAT_CAPACITY = 29.3, OTHER_HEAT_CAPACITY = 2800;
    /** A wetting below this is noted. */
    public static final double LOW_WETTING = .8;
    private static final double SECONDS_PER_HOUR = 3600;

    /**
     * The cuts' data the bed reads: the kernel's cuts (the axis's leading cut components, top to bottom of the boiling range),
     * each component's hydrogen mass share of its formula, its saturable hydrogen (kg/kg), its standard density (kg/m³, 0 for a
     * compound) and its normal boiling point (K); and the oil's thermal cracking (null: the catalog has no such record for a bed).
     */
    public record Cuts(List<StangelandKernel.Cut> kernel, double[] hydrogenShare, double[] saturable, double[] standardDensity, double[] boilingKelvin, Thermal thermal) {
        public Cuts {
            kernel = List.copyOf(kernel);
        }

        /** The cuts of {@code axis} from {@code catalog}'s package {@code packageId}: the kernel's by {@link BedTable.Axis#cutIndices}. */
        public static Cuts of(MaterialCatalog catalog, String packageId, BedTable.Axis axis) {
            var pack = catalog.requirePackage(packageId);
            var species = catalog.crackingSpecies(packageId);
            var conserved = catalog.conservedComponents(packageId);
            double[] saturableAll = catalog.saturableHydrogen(packageId);
            int n = axis.components().size();
            int[] cutIndex = axis.cutIndices();
            int cuts = cutIndex.length;
            double[] share = new double[n], saturable = new double[n], density = new double[n], boiling = new double[cuts], boilingAll = new double[n];
            Double[] lower = new Double[cuts], upper = new Double[cuts];
            for (int i = 0; i < n; i++) {
                String id = axis.components().get(i);
                var s = species.stream().filter(x -> x.id().equals(id)).findFirst();
                if (s.isPresent()) {
                    double h = s.get().hydrogen() * 1.008, c = s.get().carbon() * 12.011;
                    share[i] = c + h > 0 ? h / (c + h) : 0;
                }
                int k = conserved.indexOf(id);
                if (k >= 0) saturable[i] = saturableAll[k];
                int kernel = axis.kernelIndex(i);
                if (kernel >= 0) {
                    var property = pack.properties().get(pack.components().indexOf(id));
                    density[i] = property.density();
                    boilingAll[i] = boiling[kernel] = property.normalBoilingPoint();
                    lower[kernel] = catalog.name(id).lowerKelvin();
                    upper[kernel] = catalog.name(id).upperKelvin();
                }
            }
            var thermal = catalog.bedReactions().stream().filter(r -> r.law() instanceof Reaction.Cracking).findFirst().map(r -> Thermal.of(r, axis, species, share)).orElse(null);
            return new Cuts(StangelandKernel.cuts(boiling, lower, upper), share, saturable, density, boilingAll, thermal);
        }
    }

    /**
     * The thermal cracking of a bed's oil: {@code reaction}'s law ({@link Reaction.Cracking}, the drums' and coils' own) on the
     * axis's cuts, under hydrogen on a sulfided catalyst: {@code rows}, each cut's products with every broken bond saturated, one
     * mole of hydrogen a molecule made (ethylene's share leaves as ethane, propylene's as propane), and {@code rate}, each cut's rate at the law's reference temperature, 1/s (0: it does not crack).
     */
    public record Thermal(Reaction reaction, BedTable.CrackRows rows, double[] rate) {
        static Thermal of(Reaction reaction, BedTable.Axis axis, List<Cracking.Species> species, double[] hydrogenShare) {
            var stated = (Reaction.Cracking) reaction.law();
            // the law's table on what the axis holds, each gas compound's share as its saturated compound's: an axis need not hold the olefins
            var law = new Reaction.Cracking(stated.linear(), stated.offset(), stated.referenceKelvin(), stated.activationKelvin(), stated.scale(), stated.gasShare(), stated.sizeExponent(),
                    stated.gas().stream().map(g -> new Reaction.Cracking.Gas(g.saturated(), g.share())).toList(), stated.lightestLiquid(), stated.heatJoulePerMoleMade(), stated.heatJoulePerMoleHydrogen());
            var held = species.stream().filter(s -> axis.components().contains(s.id())).toList();
            var table = Cracking.of(law, held);
            int[] cuts = axis.cutIndices();
            var rate = new double[cuts.length];
            for (int k = 0; k < cuts.length; k++) {
                int c = table.reactantOf(axis.components().get(cuts[k]));
                if (c >= 0) rate[k] = law.scale() * table.kRef(c) * table.kept(c);
            }
            return new Thermal(reaction, BedShared.thermal(axis, law, held, () -> rows(law, table, axis, hydrogenShare)), rate);
        }

        private static BedTable.CrackRows rows(Reaction.Cracking law, Cracking.Table table, BedTable.Axis axis, double[] hydrogenShare) {
            var names = new java.util.LinkedHashSet<String>();
            for (var g : law.gas()) names.add(g.compound());
            names.add(law.lightestLiquid());
            var light = List.copyOf(names);
            int[] at = light.stream().mapToInt(axis.components()::indexOf).toArray(), cuts = axis.cutIndices();
            var rows = new CrackRow[cuts.length];
            double[] hydrogen = new double[cuts.length], given = new double[cuts.length];
            for (int k = 0; k < cuts.length; k++) {
                hydrogen[k] = Double.NaN;
                int c = table.reactantOf(axis.components().get(cuts[k]));
                if (c < 0 || !(table.kept(c) > 0)) continue;
                double[] gases = new double[light.size()], liquids = new double[cuts.length];
                double made = -1 / axis.molarMass(cuts[k]);
                for (int s = 0; s < table.species().size(); s++) {
                    double y = table.yield(c, s);
                    if (y == 0) continue;
                    var from = table.species().get(s);
                    int cut = axis.kernelIndex(axis.components().indexOf(from.id()));
                    if (cut >= 0) liquids[cut] += y;
                    else gases[light.indexOf(from.id())] += y;
                    made += y / from.molarMass();
                }
                rows[k] = CrackRow.closed(gases, liquids, 0);
                double[] lightHydrogen = java.util.Arrays.stream(at).mapToDouble(i -> i < 0 ? 0 : hydrogenShare[i]).toArray(), cutHydrogen = java.util.Arrays.stream(cuts).mapToDouble(i -> hydrogenShare[i]).toArray();
                hydrogen[k] = made * axis.molarMass(axis.hydrogen());
                given[k] = rows[k].productsHydrogen(lightHydrogen, cutHydrogen) * (1 + hydrogen[k]) - cutHydrogen[k] - hydrogen[k];
            }
            return new BedTable.CrackRows(rows, hydrogen, given, at);
        }

        /** The rate's factor at {@code kelvin} against the law's reference temperature: 0 below the record's window. */
        double factor(double kelvin) {
            return kelvin >= reaction.window().minimumKelvin() ? ((Reaction.Cracking) reaction.law()).arrhenius(kelvin) : 0;
        }
    }

    /**
     * The catalysts: each zone's pellet and its support's kernel (empty with no catalyst), and the pellet of a record's reference
     * catalyst by its design id.
     */
    public record Catalysts(List<Optional<Pellet>> pellets, List<Optional<CatalystSupport.Kernel>> kernels, List<Double> crackingActivity, Function<String, Pellet> reference) {
        public Catalysts {
            pellets = List.copyOf(pellets);
            kernels = List.copyOf(kernels);
            crackingActivity = List.copyOf(crackingActivity);
            Objects.requireNonNull(reference);
        }

        /**
         * {@code design}'s zones' catalysts from {@code catalog}, and every catalog design's pellet resolved now into an immutable
         * map the reference reads (no catalog is kept); a design that does not resolve is left out, and a record
         * naming it is refused by the solve.
         */
        public static Catalysts of(ReactorDesign design, CatalystCatalog catalog) {
            var pellets = new ArrayList<Optional<Pellet>>();
            var kernels = new ArrayList<Optional<CatalystSupport.Kernel>>();
            var activities = new ArrayList<Double>();
            for (var zone : design.zones()) {
                pellets.add(zone.catalyst().map(c -> Pellet.of(c, catalog)));
                var support = zone.catalyst().flatMap(c -> c.support()).map(catalog.supports()::get);
                kernels.add(support.flatMap(CatalystSupport::kernel));
                activities.add(support.isPresent() ? support.get().crackingActivity(zone.catalyst().get()) : 0.0);
            }
            var references = new java.util.HashMap<String, Pellet>();
            for (var e : catalog.designs().entrySet()) {
                try {
                    references.put(e.getKey(), Pellet.of(e.getValue().design(), catalog));
                } catch (IllegalArgumentException | NullPointerException unresolved) {
                    // left out: a record naming it is refused
                }
            }
            return new Catalysts(pellets, kernels, activities, Map.copyOf(references)::get);
        }
    }

    /**
     * What a solve works on: the setup, its catalysts, the catalytic records, the axis and its cuts, each zone's catalyst state
     * (top to bottom, one per zone; a zone without catalyst's is not read), the feed and the hydrogen (flows: mol/s, kg/s, W),
     * each distributor's quench at its set (a flow; empty with none), and the hours a zone's deposit is laid over
     * ({@link Wear.Conditions#hours}).
     */
    public record Inputs(ReactorDesign design, Catalysts catalysts, List<Reaction> records, BedTable.Axis axis, Cuts cuts, List<CatalystState> states,
                         BedStream feed, BedStream hydrogen, List<BedStream> quench, double stepHours) {
        public Inputs {
            records = List.copyOf(records);
            states = List.copyOf(states);
            if (states.size() != design.zones().size()) throw new IllegalArgumentException("one catalyst state per zone: " + states.size() + " for " + design.zones().size());
            quench = List.copyOf(quench);
        }
    }

    /** A solve's answer. */
    public sealed interface Outcome permits Solved, Refused {
    }

    /** A solve refused, with the reason a player reads. */
    public record Refused(String reason) implements Outcome {
    }

    /**
     * A solved bed: the table, each zone's pass and the conditions it met (the zones holding catalyst, top to bottom; a dry
     * zone's pass lays nothing), the metal classes the passes are by, and the readings (shares removed of the inlet's).
     */
    public record Solved(BedTable table, List<Wear.Pass> passes, List<Wear.Conditions> conditions, List<Wear.MetalClass> classes, BedLife.Readings readings)
            implements Outcome {
    }

    /** The stated estimate of a stream's heat capacity, J/K: {@link #HYDROGEN_HEAT_CAPACITY} per mole of hydrogen, {@link #OTHER_HEAT_CAPACITY} per kg of the rest. */
    public static double estimatedHeatCapacity(BedTable.Axis axis, double[] moles) {
        double c = 0;
        for (int i = 0; i < moles.length; i++) c += i == axis.hydrogen() ? moles[i] * HYDROGEN_HEAT_CAPACITY : moles[i] * axis.molarMass(i) * OTHER_HEAT_CAPACITY;
        return c;
    }

    // ---------------------------------------------------------------------------------------------------------------------

    /** A sulfur, nitrogen or acid class on a carrier: its record, carrier, amount at the zone's inlet (kg/s), rate row and molecule. */
    private record Klass(int record, Reaction.Catalytic law, int carrier, double amount, BedKinetics.Row row, double diameter, int product, double atomMass) {
    }

    /** A cut's saturation: its record, the cut, the cut's mass (kg/s), its capacity (kg of hydrogen /s), the share held at the inlet and its molecule. */
    private record Saturable(int record, Reaction.Catalytic law, int cut, double mass, double capacity, double held, double diameter) {
    }

    /**
     * A cut's cracking: its record, the cut, its mass at the zone's inlet (kg/s), the kernel row, the hydrogen per kg cracked,
     * its rate relative to the record's (the cut's eq. 4 rate over the reference cut's, times the support's cracking activity),
     * the zone's cut flow (kg/s), and what a kilogram of it cracked gives each lighter crackable cut (kg). Its march state is
     * the mass cracked over the zone's cut flow: products made in the zone crack in it (series cracking, as the law check's).
     */
    private record Crackable(int record, Reaction.Catalytic law, int cut, double mass, CrackRow row, double hydrogen, double relative, double zoneCut,
                             double[] toward) {
    }

    /**
     * The tests' factor split reads this: a zone's state at its half-way flash, as the march reads it there. Never made in the game.
     */
    record HalfProbe(int zone, double kelvin, double pascal, double hydrogenPascal, double hydrogen, double hydrogenSulfide, double viscosity, double wetting,
                     double liquidDensity, double liquidVolumeFlow, double liquidMass, Pellet pellet, BedKinetics.Pores pores, List<ProbeClass> classes) {
    }

    /** A class at the probe: its record, carrier, amount at the zone's inlet (kg/s), row, diameter, share in the liquid and rate. */
    record ProbeClass(int record, int carrier, double amount, BedKinetics.Row row, double diameter, double liquidShare, BedKinetics.Rate rate) {
    }

    /**
     * The tests' observers, passed to the package-private {@link #solve(Inputs, BedThermo, Runnable, Probes)}; the game passes none.
     * {@code half} sees each zone's state at its half-way flash. {@code quarters}, when not null, makes each half of a zone's march
     * run as two quarters and receives the reference flash at each quarter as {zone, fraction, K}.
     */
    record Probes(java.util.function.Consumer<HalfProbe> half, List<double[]> quarters) {
    }

    private static HalfProbe probe(Inputs in, BedTable.Axis axis, int z, Pellet pellet, BedKinetics.Pores pores, List<Klass> klasses, March march, Half h, double[] y,
                                   double liquidMass, double wetting) {
        var d = march.derive(y);
        double kelvin = march.kelvin(d);
        double[] c = dissolved(axis, h, d, kelvin);
        var liquid = new BedKinetics.Liquid(kelvin, h.viscosity, c[0], c[1], wetting);
        var classes = new ArrayList<ProbeClass>();
        for (var kl : klasses) {
            var rate = BedKinetics.first(kl.row(), pellet, in.catalysts().reference().apply(kl.law().referenceCatalyst()), pores, liquid, kl.diameter());
            classes.add(new ProbeClass(kl.record(), kl.carrier(), kl.amount(), kl.row(), kl.diameter(), liquidShare(h, kl.carrier()), rate));
        }
        double hydrogenPascal = h.hasGas && h.gasTotal > 0 ? h.gas[axis.hydrogen()] / h.gasTotal * h.pascal : 0;
        return new HalfProbe(z, kelvin, h.pascal, hydrogenPascal, c[0], c[1], h.viscosity, wetting, h.liquidDensity, liquidMass / h.liquidDensity, liquidMass, pellet, pores,
                List.copyOf(classes));
    }

    /** The share of component {@code i} in the liquid at the half's flash; 1 where the flash holds none of it. */
    private static double liquidShare(Half h, int i) {
        double total = h.liquid[i] + h.gas[i];
        return total > 0 ? h.liquid[i] / total : 1;
    }

    /** What the march reads on a half: the last flash's state and the march's start in it. */
    private static final class Half {
        double startKelvin, slope, heatAtStart, pascal, liquidDensity, viscosity, gravity, liquidVolume, gasTotal;
        double[] gas, liquid;
        double hydrogenAtStart, sulfideAtStart, ammoniaAtStart, waterAtStart;
        boolean hasGas;
    }

    /** The derived amounts of a march state, all from the zone's inlet: hydrogen consumed and compounds made (mol/s), heat (W), nitrogen removed (kg/s). */
    private static final class Derived {
        double hydrogen, sulfide, ammonia, water, heat, nitrogen;
    }

    /** Solves the bed of {@code in} on {@code thermo}; {@code checkpoint} is called in every flash and march step. */
    public static Outcome solve(Inputs in, BedThermo thermo, Runnable checkpoint) {
        return solve(in, thermo, checkpoint, null);
    }

    /**
     * The checkpoints a solve may pass before it is refused: its own bound, counted, the same on every machine (no
     * wall clock). About 20 times the most the anchors pass (the hottest runaway, 4 zones' worth).
     */
    public static final long BUDGET = 2_000_000;

    /** Over its budget: thrown through the thermo and the march by the counting checkpoint, caught by the budgeted solve only. */
    private static final class OverBudget extends RuntimeException {
        OverBudget() {
            super("over budget", null, false, false);
        }
    }

    /** {@link #solve(Inputs, BedThermo, Runnable)} bounded at {@code budget} checkpoints: past it, refused with its reason. */
    public static Outcome solve(Inputs in, BedThermo thermo, Runnable checkpoint, long budget) {
        long[] count = {0};
        try {
            return solve(in, thermo, () -> {
                checkpoint.run();
                if (++count[0] > budget) throw new OverBudget();
            }, null);
        } catch (OverBudget over) {
            return new Refused("the solve passed its budget of " + budget + " steps");
        }
    }

    /** {@link #solve(Inputs, BedThermo, Runnable)} with the tests' {@code probes} (null: none). */
    static Outcome solve(Inputs in, BedThermo thermo, Runnable checkpoint, Probes probes) {
        if (SolverDiagnostics.ENABLED) SolverDiagnostics.bedSolves.increment();
        var axis = in.axis();
        if (!thermo.components().equals(axis.components())) return new Refused("the property package's components are not the bed's axis");
        // the table's birth: a record that needs a compound or tag the axis lacks refuses the solve, so no cycle reads index -1
        var laws = BedCycle.Laws.of(axis, in.records());
        if (laws.refusal() != null) return new Refused(laws.refusal());
        for (var r : in.records())
            if (r.law() instanceof Reaction.Catalytic law && in.catalysts().reference().apply(law.referenceCatalyst()) == null)
                return new Refused("record " + r.id() + "'s reference catalyst " + law.referenceCatalyst() + " is not in the catalog");
        var design = in.design();
        int zones = design.zones().size();
        double pascal = design.sets().outletPascal();
        double[] mass = axis.molarMass();
        var notices = EnumSet.noneOf(BedTable.Notice.class);
        var zoneRows = new ArrayList<BedTable.Zone>();
        var passes = new ArrayList<Wear.Pass>();
        var conditions = new ArrayList<Wear.Conditions>();
        List<Wear.MetalClass> classes = List.of();

        BedStream stream = in.feed().plus(in.hydrogen());
        BedStream inlet = stream;
        double slope = Double.NaN, inletKelvin0 = 0, hydrogenPascal0 = 0, guess = 600;
        double[] zoneActivity = new double[zones];
        double[] zoneDrop = new double[zones];
        double feedMass = BedCycle.oil(mass, axis.cutIndices(), in.feed(), in.hydrogen());
        double cumulativeDrop = 0;
        for (int z = 0; z < zones; z++) {
            var zone = design.zones().get(z);
            if (z > 0 && z - 1 < in.quench().size()) {
                var q = in.quench().get(z - 1);
                double moles = 0;
                for (double m : q.moles()) moles += m;
                if (moles > 0) stream = stream.plus(q);
            }
            var flash = flash(thermo, pascal, stream, guess, checkpoint);
            if (!(flash instanceof Phases phases)) return new Refused("zone " + (z + 1) + "'s inlet: " + ((BedThermo.Refused) flash).reason());
            guess = phases.kelvin();
            if (z == 0) {
                inletKelvin0 = phases.kelvin();
                hydrogenPascal0 = phases.holdsGas() ? phases.partialPressure(axis.hydrogen()) : 0;
                if (Double.isNaN(slope)) {
                    double c = thermo.heatCapacity(phases);
                    if (Double.isNaN(c)) c = estimatedHeatCapacity(axis, stream.moles());
                    slope = c > 0 ? 1 / c : 0;
                }
            }
            var pellet = in.catalysts().pellets().get(z);
            int wellCount = wells(design, z).size();
            // the zone's inlet as the cycle compares it, per kg of the bed's feed: its enthalpy and hydrogen, pure hydrogen's molar
            // enthalpy at its temperature (a one-component flash, not counted with the bed's), and its heat capacity (its slope)
            double perFeed = feedMass > 0 ? 1 / feedMass : 0, zoneEnthalpy = stream.enthalpy() * perFeed, zoneHydrogen = stream.moles()[axis.hydrogen()] * perFeed;
            var unit = new double[mass.length];
            unit[axis.hydrogen()] = 1;
            double hydrogenEnthalpy = thermo.tp(phases.kelvin(), pascal, unit, checkpoint) instanceof Phases h ? h.enthalpy() : Double.NaN;
            if (pellet.isEmpty() || zone.catalystKilograms() == 0) {
                zoneActivity[z] = 1;
                double t = phases.kelvin();
                double[] wellKelvin = new double[wellCount];
                java.util.Arrays.fill(wellKelvin, t);
                zoneRows.add(new BedTable.Zone(BedTable.Entries.none(in.records().size(), mass.length), t, t, t, t, 0, wellKelvin, 0, 1,
                        zoneEnthalpy, zoneHydrogen, hydrogenEnthalpy, slope > 0 ? perFeed / slope : 0, null));
                continue;
            }
            var solvedZone = zone(in, laws, thermo, checkpoint, probes, z, pellet.get(), stream, phases, slope, notices);
            if (solvedZone instanceof RefusedZone refused) return new Refused(refused.reason());
            var done = (ZoneDone) solvedZone;
            slope = done.slope;
            guess = done.outletKelvin;
            classes = done.classes;
            passes.add(done.pass);
            conditions.add(done.condition);
            zoneActivity[z] = done.activity;
            zoneDrop[z] = done.drop;
            zoneRows.add(new BedTable.Zone(done.entries, phases.kelvin(), done.halfKelvin, done.outletKelvin, done.meanKelvin, feedMass > 0 ? done.heat / feedMass : 0,
                    done.wellKelvin, done.drop, done.wetting, zoneEnthalpy, zoneHydrogen, hydrogenEnthalpy, done.slope > 0 ? perFeed / done.slope : 0, done.friction.kept()));
            if (done.pellet.limitKelvin() < done.hottest) notices.add(BedTable.Notice.EXCURSION);
            stream = done.outlet;
        }
        // the pressure drop at each zone's bottom against its catalyst's crush strength
        for (int z = 0; z < zones; z++) {
            cumulativeDrop += zoneDrop[z];
            var pellet = in.catalysts().pellets().get(z);
            if (pellet.isPresent() && design.zones().get(z).catalystKilograms() > 0 && cumulativeDrop > pellet.get().crushStrength()) notices.add(BedTable.Notice.PRESSURE_DROP_HIGH);
        }
        double dropTotal = cumulativeDrop;

        long[] componentsIn = new long[BedTable.words(mass.length)];
        for (int i = 0; i < mass.length; i++) if (inlet.moles()[i] > 0) BedTable.set(componentsIn, 0, componentsIn.length, i);
        double[] shares = new double[mass.length];
        double fed = in.feed().mass(mass);
        for (int i = 0; i < mass.length; i++) shares[i] = fed > 0 ? in.feed().moles()[i] * mass[i] / fed : 0;
        double[] quenchFlows = new double[in.quench().size()];
        for (int d = 0; d < quenchFlows.length; d++) quenchFlows[d] = in.quench().get(d).mass(mass);
        var reference = new BedTable.Reference(feedMass, inlet.moles()[axis.hydrogen()], inletKelvin0, hydrogenPascal0, shares, quenchFlows, zoneActivity, axis.components(),
                componentsIn);
        var table = new BedTable(axis, in.records(), reference, zoneRows, notices, laws);
        var readings = new BedLife.Readings(removed(axis, "sulfur", inlet, stream), removed(axis, "nitrogen", inlet, stream),
                metalsRemoved(axis, inlet, stream, "nickel", "vanadium"), metalsRemoved(axis, inlet, stream, "nickel"), metalsRemoved(axis, inlet, stream, "vanadium"),
                removed(axis, "asphaltenes", inlet, stream), dropTotal);
        return new Solved(table, passes, conditions, classes, readings);
    }

    private static double removed(BedTable.Axis axis, String tag, BedStream in, BedStream out) {
        int t = axis.tag(tag);
        if (t < 0) return 0;
        double a = in.tag(t);
        return a > 0 ? 1 - out.tag(t) / a : 0;
    }

    private static double metalsRemoved(BedTable.Axis axis, BedStream in, BedStream out, String... metals) {
        double a = 0, b = 0;
        for (String m : metals) { int t = axis.tag(m); if (t >= 0) { a += in.tag(t); b += out.tag(t); } }
        return a > 0 ? 1 - b / a : 0;
    }

    /** The design's thermowells in zone {@code z}, in the design's order. */
    private static List<ReactorDesign.Thermowell> wells(ReactorDesign design, int z) {
        return design.thermowells().stream().filter(w -> w.zone() == z).toList();
    }

    private static BedThermo.Flash flash(BedThermo thermo, double pascal, BedStream s, double guess, Runnable checkpoint) {
        if (SolverDiagnostics.ENABLED) SolverDiagnostics.bedFlashes.increment();
        return thermo.ph(pascal, s.enthalpy(), s.moles(), guess, checkpoint);
    }

    private sealed interface ZoneOutcome permits ZoneDone, RefusedZone {
    }

    private record RefusedZone(String reason) implements ZoneOutcome {
    }

    private static final class ZoneDone implements ZoneOutcome {
        Pellet pellet;
        BedTable.Entries entries;
        Wear.Pass pass;
        Wear.Conditions condition;
        List<Wear.MetalClass> classes = List.of();
        double activity, halfKelvin, outletKelvin, meanKelvin, heat, drop, wetting, slope, hottest, filled;
        BedTable.Friction friction;
        double[] wellKelvin = new double[0];
        BedStream outlet;
    }

    /**
     * A half's march as it is accepted: the integrals over the catalyst (kg) of the march's temperature and dissolved hydrogen
     * (trapezoids between accepted steps) and of the thermal cracking's factor ({@link Thermal#factor}; {@code thermal} null: 0), the hottest temperature, and each thermowell's temperature between the two steps
     * that bracket it ({@code wellAt}: kg of catalyst above it, from the zone's top; the half starts at {@code top}).
     */
    private static final class Track {
        final double[] wellAt, wellRaw;
        final double top;
        final Thermal thermal;
        double x, t, h, f, integralT, integralH, integralF, hottest;

        Track(double[] wellAt, double[] wellRaw, double top, double kelvin, double hydrogen, Thermal thermal) {
            this.thermal = thermal;
            f = factor(kelvin);
            this.wellAt = wellAt;
            this.wellRaw = wellRaw;
            this.top = top;
            t = hottest = kelvin;
            h = hydrogen;
            if (top == 0) for (int w = 0; w < wellAt.length; w++) if (wellAt[w] == 0) wellRaw[w] = kelvin;
        }

        private double factor(double kelvin) {
            return thermal == null ? 0 : thermal.factor(kelvin);
        }

        void step(double to, double kelvin, double hydrogen) {
            double factor = factor(kelvin);
            integralF += (to - x) * (f + factor) / 2;
            f = factor;
            for (int w = 0; w < wellAt.length; w++) {
                double at = wellAt[w] - top;
                if (at > x && at <= to) wellRaw[w] = t + (kelvin - t) * (at - x) / (to - x);
            }
            integralT += (to - x) * (t + kelvin) / 2;
            integralH += (to - x) * (h + hydrogen) / 2;
            hottest = Math.max(hottest, kelvin);
            x = to;
            t = kelvin;
            h = hydrogen;
        }

        /** The half's rest past where the march ended (a stop, or a last step an ulp short), at its last state. */
        void finish(double mass) {
            for (int w = 0; w < wellAt.length; w++) {
                double at = wellAt[w] - top;
                if (Double.isNaN(wellRaw[w]) && at > x && at <= mass) wellRaw[w] = t;
            }
            if (x < mass) {
                integralT += (mass - x) * t;
                integralH += (mass - x) * h;
                integralF += (mass - x) * f;
                x = mass;
            }
        }
    }

    /** A march temperature of half {@code p} scaled so the half's ends meet its flashes: {@code start + (t - start) (flash end - start) / (march end - start)}. */
    private static double scaled(double[] start, double[] marchEnd, double[] flashEnd, int p, double t) {
        double rise = marchEnd[p] - start[p];
        return rise != 0 ? start[p] + (t - start[p]) * (flashEnd[p] - start[p]) / rise : t;
    }

    /** One catalyst zone from its inlet {@code stream} flashed to {@code phases}. */
    private static ZoneOutcome zone(Inputs in, BedCycle.Laws laws, BedThermo thermo, Runnable checkpoint, Probes probes, int z, Pellet pellet, BedStream stream, Phases phases,
                                    double slope, Set<BedTable.Notice> notices) {
        var axis = in.axis();
        var cuts = in.cuts();
        double[] mass = axis.molarMass();
        var design = in.design();
        var zone = design.zones().get(z);
        var state = in.states().get(z);
        var done = new ZoneDone();
        done.pellet = pellet;
        double catalyst = zone.catalystKilograms();
        done.filled = ReactorDesign.filledHeight(catalyst, design.diameterMetres(), pellet.bulkDensity());
        double area = design.area();

        // the hydraulics at the inlet's phases
        double liquidMass = 0, gasMass = 0, cutMass = 0;
        for (int i = 0; i < mass.length; i++) {
            liquidMass += phases.liquidMoles()[i] * mass[i];
            gasMass += phases.gasMoles()[i] * mass[i];
            if (axis.cut(i)) cutMass += phases.liquidMoles()[i] * mass[i];
        }
        done.friction = new BedTable.Friction(liquidMass / area, gasMass / area, phases.liquidDensity(), phases.liquidViscosity(), phases.gasDensity(), phases.gasViscosity(),
                BedHydraulics.equivalentDiameter(pellet.length()), pellet.bedVoid(), done.filled, area);
        var flow = done.friction.solved();
        done.drop = flow.pressureGradient() * done.filled;
        done.wetting = flow.wetting();
        double standard = thermo.standardDensity(phases.liquidMoles());
        var reference = referencePellet(in);
        if (reference == null) return new RefusedZone("zone " + (z + 1) + " holds catalyst and the bed has no catalytic record");
        // the coke's precursors in the oil at the zone's inlet
        int asphalteneTag = axis.tag("asphaltenes"), resinTag = axis.tag("resins");
        double asphaltenesShare = asphalteneTag < 0 || cutMass <= 0 ? 0 : stream.tag(asphalteneTag) / cutMass;
        double resinsShare = resinTag < 0 || cutMass <= 0 ? 0 : stream.tag(resinTag) / cutMass;
        var activity = Activity.of(pellet, state);
        done.activity = activity.sites();

        boolean wet = phases.holdsLiquid() && liquidMass > 0 && cutMass > 0 && standard > 0;
        if (!wet) {
            notices.add(BedTable.Notice.DRY_ZONE);
            var none = new Wear.Rate(0, 0, CokeLaw.REFERENCE_KELVIN);
            var dryClasses = List.of(new Wear.MetalClass(Wear.Metal.VANADIUM, 0, 1.5e-9, false), new Wear.MetalClass(Wear.Metal.NICKEL, 0, 1.5e-9, false),
                    new Wear.MetalClass(Wear.Metal.VANADIUM, 0, 5e-9, true), new Wear.MetalClass(Wear.Metal.NICKEL, 0, 5e-9, true));
            done.classes = dryClasses;
            // no oil: no metal and no coke laid (the coke's level is the zone's own), and none hardens
            var c = new Wear.Conditions(phases.kelvin(), Math.max(phases.gasViscosity(), 1e-6), 1, 0, 0, in.stepHours(), state.coke(), 0, none, none, none, 5e-9);
            done.pass = Wear.pass(pellet, state, dryClasses, new double[BedTable.METAL_CLASSES], c);
            done.condition = c;
            done.slope = slope;
            done.entries = BedTable.Entries.none(in.records().size(), mass.length);
            done.halfKelvin = done.outletKelvin = done.meanKelvin = done.hottest = phases.kelvin();
            done.wellKelvin = new double[wells(design, z).size()];
            java.util.Arrays.fill(done.wellKelvin, phases.kelvin());
            done.outlet = stream;
            return done;
        }
        if (done.wetting < LOW_WETTING) notices.add(BedTable.Notice.LOW_WETTING);

        // the classes at the zone's inlet
        var klasses = new ArrayList<Klass>();
        var saturables = new ArrayList<Saturable>();
        var crackables = new ArrayList<Crackable>();
        Reaction.Catalytic vanadium = null, nickel = null, asphaltenes = null;
        int vanadiumRecord = -1, nickelRecord = -1, asphalteneRecord = -1;
        int[] cutIndex = axis.cutIndices();
        int nCuts = cutIndex.length;
        BedTable.CrackRows kernelRows = null;
        double[] cutHydrogen = new double[nCuts];
        for (int k = 0; k < nCuts; k++) cutHydrogen[k] = cuts.hydrogenShare()[cutIndex[k]];
        for (int r = 0; r < in.records().size(); r++) {
            if (!(in.records().get(r).law() instanceof Reaction.Catalytic law)) continue;
            switch (law.family()) {
                case DESULFURISATION, DENITROGENATION, DEOXYGENATION -> {
                    var row = BedKinetics.Row.of(law);
                    int parent = axis.tag(law.consumes().orElseThrow());
                    int product = law.makes().map(axis.components()::indexOf).orElse(-1);
                    if (parent < 0 || product < 0) continue;
                    for (int c = 0; c < mass.length; c++) {
                        double amount = BedCycle.classAmount(laws, r, c, stream.tags());
                        if (!(amount > 0)) continue;
                        double d = BedKinetics.diameter(row, mass[c], cuts.standardDensity()[c] > 0 ? cuts.standardDensity()[c] : standard);
                        klasses.add(new Klass(r, law, c, amount, row, d, product, axis.tagMolarMass(parent)));
                    }
                }
                case SATURATION -> {
                    var saturation = law.saturation().orElseThrow();
                    var row = BedKinetics.Row.of(law);
                    int taken = axis.tag(saturation.taken()), given = axis.tag(law.consumes().orElseThrow());
                    for (int c = 0; c < mass.length; c++) {
                        double m = stream.moles()[c] * mass[c], cap = cuts.saturable()[c] * m;
                        if (!(cap > 0)) continue;
                        double held = (taken < 0 ? 0 : stream.tags()[taken][c]) - (given < 0 ? 0 : stream.tags()[given][c]);
                        double d = BedKinetics.diameter(row, mass[c], cuts.standardDensity()[c] > 0 ? cuts.standardDensity()[c] : standard);
                        saturables.add(new Saturable(r, law, c, m, cap, Math.max(0, held) / cap, d));
                    }
                }
                case HYDROCRACKING -> {
                    var kernel = in.catalysts().kernels().get(z);
                    double cracking = in.catalysts().crackingActivity().get(z);
                    if (kernel.isEmpty() || !(cracking > 0)) continue;
                    var k = kernel.get();
                    var lightEnd = law.kernel().orElseThrow().lightEnd();
                    kernelRows = BedShared.kernel(axis, cuts.kernel(), k.b(), k.c(), lightEnd, cuts.hydrogenShare(), () -> {
                        // the kernel's butanes as the record's light end, then its pentanes
                        int[] light = java.util.stream.Stream.concat(lightEnd.stream().map(Reaction.Cracking.Gas::compound), java.util.stream.Stream.of(StangelandKernel.PENTANES))
                                .mapToInt(axis.components()::indexOf).toArray();
                        double[] shares = lightEnd.stream().mapToDouble(Reaction.Cracking.Gas::share).toArray(), lightHydrogen = java.util.Arrays.stream(light).mapToDouble(i -> cuts.hydrogenShare()[i]).toArray();
                        var rows = new CrackRow[nCuts];
                        double[] g = new double[nCuts];
                        for (int ck = 0; ck < nCuts; ck++) {
                            rows[ck] = StangelandKernel.row(cuts.kernel(), ck, k.b(), k.c(), StangelandKernel.Form.STANGELAND).map(row -> row.spread(shares)).orElse(null);
                            g[ck] = rows[ck] == null ? Double.NaN : rows[ck].hydrogenPerKilogram(cutHydrogen[ck], lightHydrogen, cutHydrogen);
                        }
                        return new BedTable.CrackRows(rows, g, new double[nCuts], light);
                    });
                    double referenceRate = StangelandKernel.stangelandRate(k.a(), law.kernel().orElseThrow().referenceBoilingKelvin());
                    if (!(referenceRate > 0)) continue;
                    for (int ck = 0; ck < nCuts; ck++) {
                        int c = cutIndex[ck];
                        double m = BedCycle.crackable(laws, r, c, stream.moles()[c] * mass[c], stream.tags());
                        // a zone with no liquid cuts cracks nothing; a cut absent at the inlet (m 0) still cracks what the heavier cuts make of it
                        if (!(cutMass > 0)) continue;
                        double rate = StangelandKernel.stangelandRate(k.a(), cuts.boilingKelvin()[c]);
                        if (!(rate > 0)) continue;
                        var row = kernelRows.row(ck);
                        if (row == null) continue;
                        crackables.add(new Crackable(r, law, c, m, row, kernelRows.hydrogenPerKilogram(ck), rate / referenceRate * cracking, cutMass, new double[0]));
                    }
                }
                case DEMETALLATION -> {
                    String metal = law.consumes().orElseThrow();
                    if (metal.equals("vanadium")) { vanadium = law; vanadiumRecord = r; } else if (metal.equals("nickel")) { nickel = law; nickelRecord = r; }
                }
                case ASPHALTENE_CONVERSION -> { asphaltenes = law; asphalteneRecord = r; }
            }
        }
        // what a kilogram cracked of each cut gives each lighter crackable cut, kg (its products, the hydrogen taken with them)
        for (int i = 0; i < crackables.size(); i++) {
            var ci = crackables.get(i);
            int own = axis.kernelIndex(ci.cut());
            double share = 1 - ci.row().kept();
            double[] toward = new double[crackables.size()];
            for (int j = 0; j < crackables.size(); j++) {
                int kj = axis.kernelIndex(crackables.get(j).cut());
                if (kj < own && share > 0) toward[j] = (1 + ci.hydrogen()) * ci.row().entry(ci.row().lights() + kj) / share;
            }
            crackables.set(i, new Crackable(ci.record(), ci.law(), ci.cut(), ci.mass(), ci.row(), ci.hydrogen(), ci.relative(), ci.zoneCut(), toward));
        }
        int nk = klasses.size(), ns = saturables.size(), nc = crackables.size(), m = nk + ns + nc;
        double[] y = new double[m];
        for (int k = 0; k < ns; k++) y[nk + k] = saturables.get(k).held();
        double[] rateHydrogen = new double[nk];
        double[] removedHydrogen = new double[nk];

        // the hydrogen each class's unit takes (constant on a pellet: the routes' common term cancels)
        var fresh = new BedKinetics.Liquid(phases.kelvin(), phases.liquidViscosity(), 1, 0, 1);
        for (int k = 0; k < nk; k++) {
            var kl = klasses.get(k);
            rateHydrogen[k] = BedKinetics.first(kl.row(), pellet, in.catalysts().reference().apply(kl.law().referenceCatalyst()), BedKinetics.pores(pellet, activity), fresh, kl.diameter()).hydrogen();
        }

        int nitrogenTag = axis.tag("nitrogen");
        double nitrogenIn = nitrogenTag < 0 ? 0 : stream.tag(nitrogenTag);
        var half = half(axis, phases, thermo, slope, 0, standard);
        double ammoniaIn = axis.ammonia() >= 0 ? stream.moles()[axis.ammonia()] : 0;
        double nitrogenAtom = nitrogenTag >= 0 ? axis.tagMolarMass(nitrogenTag) : .014007;

        // the metals' classes, whole oil
        double[] metalIn = new double[BedTable.METAL_CLASSES];
        int v = axis.tag("vanadium"), ni = axis.tag("nickel"), av = axis.tag("asphaltene_vanadium"), an = axis.tag("asphaltene_nickel");
        double vAll = v < 0 ? 0 : stream.tag(v), niAll = ni < 0 ? 0 : stream.tag(ni), vA = av < 0 ? 0 : Math.min(vAll, stream.tag(av)), niA = an < 0 ? 0 : Math.min(niAll, stream.tag(an));
        metalIn[0] = vAll - vA; metalIn[1] = niAll - niA; metalIn[2] = vA; metalIn[3] = niA;
        double metalTotal = metalIn[0] + metalIn[1] + metalIn[2] + metalIn[3];
        double cluster = asphaltenes != null && !asphaltenes.size().ownMolecule() ? asphaltenes.size().diameterMetres() : 5e-9;
        double vd = vanadium != null && !vanadium.size().ownMolecule() ? vanadium.size().diameterMetres() : 1.5e-9;
        double nd = nickel != null && !nickel.size().ownMolecule() ? nickel.size().diameterMetres() : 1.5e-9;
        var metalClasses = List.of(new Wear.MetalClass(Wear.Metal.VANADIUM, metalTotal > 0 ? metalIn[0] / metalTotal : 0, vd, false),
                new Wear.MetalClass(Wear.Metal.NICKEL, metalTotal > 0 ? metalIn[1] / metalTotal : 0, nd, false),
                new Wear.MetalClass(Wear.Metal.VANADIUM, metalTotal > 0 ? metalIn[2] / metalTotal : 0, cluster, true),
                new Wear.MetalClass(Wear.Metal.NICKEL, metalTotal > 0 ? metalIn[3] / metalTotal : 0, cluster, true));
        done.classes = metalClasses;
        var zeroRate = new Wear.Rate(0, 0, CokeLaw.REFERENCE_KELVIN);
        var vRate = vanadium == null ? zeroRate : new Wear.Rate(vanadium.constant(), vanadium.activationJoulePerMole(), vanadium.referenceKelvin());
        var nRate = nickel == null ? zeroRate : new Wear.Rate(nickel.constant(), nickel.activationJoulePerMole(), nickel.referenceKelvin());
        var aRate = asphaltenes == null ? zeroRate : new Wear.Rate(asphaltenes.constant(), asphaltenes.activationJoulePerMole(), asphaltenes.referenceKelvin());
        double[] metal = new double[BedTable.METAL_CLASSES];
        for (int q = 0; q < metal.length; q++) metal[q] = cutMass > 0 ? metalIn[q] / cutMass : 0;
        double asphaltenesLeft = 1;
        double hydrogenReference = Solubility.referenceHydrogen(COKE_REFERENCE_PASCAL, CokeLaw.REFERENCE_KELVIN, standard);

        // the march from the zone's top to its bottom on the zone's one state, in two halves around the half-way flash. During each
        // half: the integral over the catalyst of the march's temperature and dissolved hydrogen, and each thermowell's march
        // temperature between the two accepted steps that bracket its depth. The march gives the shape, the flashes the level:
        // a half's readings are scaled so that its ends meet the flashes (the flash carries the vaporisation the march leaves out).
        var pores = BedKinetics.pores(pellet, activity);
        // the march runs the whole zone: a zone past its catalyst's limit is marked EXCURSION and the wear reads
        // its temperature; a march that cannot complete refuses the solve, and the unit keeps its last table
        double halfMass = catalyst / 2;
        // thermal cracking: the oil a kilogram of catalyst holds, m³, in its pores and round the pellets, and each cut's extent so far
        int thermalRecord = -1;
        for (int r = 0; r < in.records().size(); r++) if (cuts.thermal() != null && in.records().get(r).equals(cuts.thermal().reaction())) thermalRecord = r;
        var thermal = thermalRecord < 0 ? null : cuts.thermal();
        double oilHeld = pellet.poreVolume() + pellet.bedVoid() * flow.liquidSaturation() / pellet.bulkDensity();
        double[] thermalExtent = new double[nCuts];
        var march = new March(in, pellet, pores, checkpoint, klasses, saturables, crackables, rateHydrogen, liquidMass, cutMass, done.wetting, nitrogenIn, ammoniaIn, nitrogenAtom, standard);
        march.on(half);
        var zoneWells = wells(design, z);
        int nw = zoneWells.size();
        double[] wellAt = new double[nw], wellRaw = new double[nw];
        for (int w = 0; w < nw; w++) {
            double depth = zoneWells.get(w).depthMetres();
            wellAt[w] = done.filled > 0 && depth < done.filled ? depth / done.filled * catalyst : Double.NaN; // kg of catalyst above it; NaN below the bed
            wellRaw[w] = Double.NaN;
        }
        double[] start = {phases.kelvin(), phases.kelvin()}, marchEnd = start.clone(), flashEnd = start.clone(), meanT = start.clone(), meanH = new double[2];
        boolean[] marched = new boolean[2];
        done.hottest = phases.kelvin();
        done.halfKelvin = phases.kelvin();
        double endKelvin = phases.kelvin(), endHydrogen = 0;
        int steps = 0;
        for (int part = 0; part < 2; part++) {
            if (part == 1) {
                // the half-way flash: the first half's extents by the cycle's arithmetic, at the inlet's enthalpy plus their heat
                var at = extents(in, laws, klasses, saturables, crackables, rateHydrogen, y, meanT[0], metalIn, metal, asphaltenesLeft,
                        vanadiumRecord, nickelRecord, asphalteneRecord, stream, standard, kernelRows, cutMass, thermalRecord, thermalExtent);
                var applied = BedCycle.apply(laws, at, stream);
                var mid = flash(thermo, design.sets().outletPascal(), applied.outlet(), half.startKelvin, checkpoint);
                if (!(mid instanceof Phases midPhases)) return new RefusedZone("zone " + (z + 1) + " half-way: " + ((BedThermo.Refused) mid).reason());
                done.halfKelvin = flashEnd[0] = midPhases.kelvin();
                start[1] = marchEnd[1] = meanT[1] = midPhases.kelvin();
                meanH[1] = endHydrogen;
                if (!midPhases.holdsLiquid()) { notices.add(BedTable.Notice.DRY_ZONE); break; }
                double heatHalf = applied.heat();
                double measured = heatHalf > 0 ? (midPhases.kelvin() - phases.kelvin()) / heatHalf : Double.NaN;
                double newSlope = Double.isFinite(measured) && measured >= 0 ? measured : half.slope;
                var derived = march.derive(y);
                half = half(axis, midPhases, thermo, newSlope, derived.heat, thermo.standardDensity(midPhases.liquidMoles()));
                half.hydrogenAtStart = derived.hydrogen; half.sulfideAtStart = derived.sulfide; half.ammoniaAtStart = derived.ammonia; half.waterAtStart = derived.water;
                march.on(half);
                if (probes != null && probes.half() != null) probes.half().accept(probe(in, axis, z, pellet, pores, klasses, march, half, y, liquidMass, done.wetting));
            }
            var d0 = march.derive(y);
            double t0 = march.kelvin(d0);
            var track = new Track(wellAt, wellRaw, part * halfMass, t0, march.hydrogen(d0, t0), thermal);
            var quarters = probes != null ? probes.quarters() : null;
            int pieces = quarters != null ? 2 : 1;
            StiffMarch.Outcome outcome = null;
            for (int piece = 0; piece < pieces; piece++) {
                final double offset = piece * halfMass / pieces;
                StiffMarch.Observer observer = (x, st) -> {
                    var d = march.derive(st);
                    double t = march.kelvin(d);
                    track.step(offset + x, t, march.hydrogen(d, t));
                };
                outcome = StiffMarch.march(march, y, halfMass / pieces, TOLERANCE, 1, null, observer);
                steps += outcome.steps();
                if (SolverDiagnostics.ENABLED) SolverDiagnostics.bedMarchSteps.add(outcome.steps());
                if (!outcome.complete()) return new RefusedZone("zone " + (z + 1) + "'s march did not complete in its " + (part == 0 ? "first" : "second") + " half (" + outcome.steps() + " steps)");
                y = outcome.y();
                if (quarters != null && piece == 0) {
                    // the probe's reference at the quarter: the extents so far by the cycle's arithmetic and a flash, as at half-way
                    var at = extents(in, laws, klasses, saturables, crackables, rateHydrogen, y, track.t, metalIn, metal, asphaltenesLeft,
                            vanadiumRecord, nickelRecord, asphalteneRecord, stream, standard, kernelRows, cutMass, thermalRecord,
                            thermal(thermalExtent, thermal, track.integralF, oilHeld, liquidMass, half, cutIndex));
                    var q = flash(thermo, design.sets().outletPascal(), BedCycle.apply(laws, at, stream).outlet(), track.t, checkpoint);
                    quarters.add(new double[]{z, part * .5 + .25, q instanceof Phases qp ? qp.kelvin() : Double.NaN});
                }
            }
            endKelvin = track.t;
            endHydrogen = track.h;
            track.finish(halfMass);
            meanT[part] = track.integralT / halfMass;
            meanH[part] = track.integralH / halfMass;
            thermalExtent = thermal(thermalExtent, thermal, track.integralF, oilHeld, liquidMass, half, cutIndex);
            marchEnd[part] = endKelvin;
            if (part == 0) { done.halfKelvin = flashEnd[0] = start[1] = marchEnd[1] = meanT[1] = endKelvin; meanH[1] = endHydrogen; }
            marched[part] = true;
            done.hottest = Math.max(done.hottest, track.hottest);
        }
        for (int w = 0; w < nw; w++) if (Double.isNaN(wellRaw[w]) && !Double.isNaN(wellAt[w])) wellRaw[w] = wellAt[w] <= halfMass ? marchEnd[0] : marchEnd[1];

        // the metals and asphaltenes: one pass for the zone at its mean temperature over the catalyst (the first half's scaled to
        // the half-way flash; the second half's as marched, its end flash not yet made) and at its mean dissolved hydrogen
        double mean = (scaled(start, marchEnd, flashEnd, 0, meanT[0]) + meanT[1]) / 2;
        double hydrogenMean = (meanH[0] + meanH[1]) / 2;
        if (Solubility.outside(Math.max(mean, done.hottest), half.gravity)) notices.add(BedTable.Notice.SOLUBILITY_EXTRAPOLATED);
        var level = CokeLaw.level(pellet, reference, asphaltenesShare, resinsShare, hydrogenReference > 0 ? hydrogenMean / hydrogenReference : 1, mean);
        double residence = catalyst / (liquidMass / half.liquidDensity);
        double oil = cutMass * in.stepHours() * SECONDS_PER_HOUR / catalyst;
        var c = new Wear.Conditions(mean, half.viscosity, done.wetting, residence, oil, in.stepHours(), level.level(), level.hardening(), vRate, nRate, aRate, cluster);
        var pass = Wear.pass(pellet, state, metalClasses, metal, c);
        for (int q = 0; q < metal.length; q++) metal[q] -= pass.removed()[q];
        asphaltenesLeft *= pass.asphaltenesLeft();
        done.pass = pass;
        done.condition = c;

        // the zone's extents, and the outlet by the cycle's arithmetic and a flash at the inlet's enthalpy plus the heat
        var at = extents(in, laws, klasses, saturables, crackables, rateHydrogen, y, mean, metalIn, metal, asphaltenesLeft, vanadiumRecord, nickelRecord,
                asphalteneRecord, stream, standard, kernelRows, cutMass, thermalRecord, thermalExtent);
        done.entries = at;
        var applied = BedCycle.apply(laws, at, stream);
        var outlet = flash(thermo, design.sets().outletPascal(), applied.outlet(), endKelvin, checkpoint);
        if (!(outlet instanceof Phases outPhases)) return new RefusedZone("zone " + (z + 1) + "'s outlet: " + ((BedThermo.Refused) outlet).reason());
        done.outlet = applied.outlet();
        done.heat = applied.heat();
        done.outletKelvin = outPhases.kelvin();
        done.hottest = Math.max(done.hottest, done.outletKelvin);
        if (marched[1]) flashEnd[1] = outPhases.kelvin();
        done.meanKelvin = (scaled(start, marchEnd, flashEnd, 0, meanT[0]) + scaled(start, marchEnd, flashEnd, 1, meanT[1])) / 2;
        done.wellKelvin = new double[nw];
        for (int w = 0; w < nw; w++)
            done.wellKelvin[w] = Double.isNaN(wellAt[w]) ? done.outletKelvin : scaled(start, marchEnd, flashEnd, wellAt[w] <= halfMass ? 0 : 1, wellRaw[w]);
        double rise = done.outletKelvin - phases.kelvin();
        done.slope = done.heat > 0 && rise >= 0 ? rise / done.heat : half.slope;
        return done;
    }

    /**
     * Each cut's thermal cracking extent {@code k τ}: {@code before} and what a march adds whose integral of the rate's factor over
     * the catalyst is {@code integral} (kg), each kilogram holding {@code oilHeld} m³ of the oil that flows at {@code half}'s
     * density. Only a cut's share in the liquid stays that long.
     */
    private static double[] thermal(double[] before, Thermal thermal, double integral, double oilHeld, double liquidMass, Half half, int[] cutIndex) {
        if (thermal == null) return before;
        double seconds = integral * oilHeld * half.liquidDensity / liquidMass;
        var out = before.clone();
        for (int k = 0; k < out.length; k++) out[k] += thermal.rate()[k] * seconds * liquidShare(half, cutIndex[k]);
        return out;
    }

    /** The reference catalyst the coke law counts against: the first catalytic record's; null with none. */
    private static Pellet referencePellet(Inputs in) {
        for (var r : in.records()) if (r.law() instanceof Reaction.Catalytic law) return in.catalysts().reference().apply(law.referenceCatalyst());
        return null;
    }

    /** A half's start: the flash's phases and the slope. */
    private static Half half(BedTable.Axis axis, Phases phases, BedThermo thermo, double slope, double heatAtStart, double standard) {
        var h = new Half();
        h.startKelvin = phases.kelvin();
        h.slope = slope;
        h.heatAtStart = heatAtStart;
        h.pascal = phases.pascal();
        h.liquidDensity = phases.liquidDensity();
        h.viscosity = phases.liquidViscosity();
        h.gravity = Solubility.gravity(standard);
        h.gas = phases.gasMoles().clone();
        h.liquid = phases.liquidMoles().clone();
        h.hasGas = phases.holdsGas();
        double gas = 0, liquid = 0;
        for (int i = 0; i < h.gas.length; i++) { gas += h.gas[i]; liquid += h.liquid[i] * axis.molarMass(i); }
        h.gasTotal = gas;
        h.liquidVolume = liquid / h.liquidDensity;
        return h;
    }

    /** The dissolved hydrogen and hydrogen sulfide, mol/m³: the gas's partial pressures over the Henry constants, or with no gas the liquid's amounts over its volume. */
    private static double[] dissolved(BedTable.Axis axis, Half h, Derived d, double kelvin) {
        int H = axis.hydrogen(), S = axis.hydrogenSulfide(), N = axis.ammonia();
        double dH = -(d.hydrogen - h.hydrogenAtStart), dS = d.sulfide - h.sulfideAtStart, dN = d.ammonia - h.ammoniaAtStart, dW = d.water - h.waterAtStart;
        if (h.hasGas) {
            double gH = Math.max(0, h.gas[H] + dH), gS = S < 0 ? 0 : Math.max(0, h.gas[S] + dS), gN = N < 0 ? 0 : Math.max(0, h.gas[N] + dN);
            double total = h.gasTotal + (gH - h.gas[H]) + (S < 0 ? 0 : gS - h.gas[S]) + (N < 0 ? 0 : gN - h.gas[N]) + dW;
            if (!(total > 0)) return new double[]{0, 0};
            double pH = h.pascal * gH / total, pS = h.pascal * gS / total;
            double hH = Solubility.henry(Solubility.hydrogenLambda(kelvin, h.gravity), h.liquidDensity), hS = Solubility.henry(Solubility.hydrogenSulfideLambda(kelvin), h.liquidDensity);
            return new double[]{pH / hH, pS / hS};
        }
        double lH = Math.max(0, h.liquid[H] + dH), lS = S < 0 ? 0 : Math.max(0, h.liquid[S] + dS);
        return new double[]{lH / h.liquidVolume, lS / h.liquidVolume};
    }

    /**
     * A zone's march: its field, and what the march reads of a state. Everything a state cannot change is taken once: a class's pores and
     * share in the liquid, a record's row and reference catalyst. The two last values of each state keep their exponentials,
     * because a Newton round moves one state at a time and sets it back.
     */
    private static final class March implements StiffMarch.Field {
        /** A record the zone's classes or cuts react by: what its rate reads that no march state changes. */
        private record Law(Reaction.Catalytic law, BedKinetics.Row row, Pellet reference) {
        }

        private final BedTable.Axis axis;
        private final Pellet pellet;
        private final BedKinetics.Pores pores;
        private final Runnable checkpoint;
        private final List<Klass> klasses;
        private final List<Saturable> saturables;
        private final List<Crackable> crackables;
        private final double[] rateHydrogen;
        private final double cutMass, wetting, nitrogenIn, ammoniaIn, nitrogenAtom, standard, liquidMass, spaceTime, saturableShare;
        /** The records of the classes and of the saturations, and each one's of them. */
        private final List<Law> classLaws = new ArrayList<>(), saturationLaws = new ArrayList<>();
        private final int[] classLaw, saturationLaw;
        private final DoubleUnaryOperator[] diffusivity, saturationDiffusivity;
        private final double[] intrinsic, saturationRate, saturationShare, saturationReference, liquidShare, ammoniaWeight;
        /** For the two last values of a class's state ({@code latest}: which of them it was asked for last): the share gone and {@code exp(-y)}. */
        private final long[] seen;
        private final double[] gone, decay;
        private final int[] latest;
        private Half h;
        private double liquidVolumeFlow;

        March(Inputs in, Pellet pellet, BedKinetics.Pores pores, Runnable checkpoint, List<Klass> klasses, List<Saturable> saturables, List<Crackable> crackables, double[] rateHydrogen,
              double liquidMass, double cutMass, double wetting, double nitrogenIn, double ammoniaIn, double nitrogenAtom, double standard) {
            axis = in.axis();
            this.pellet = pellet;
            this.pores = pores;
            this.checkpoint = checkpoint;
            this.klasses = klasses;
            this.saturables = saturables;
            this.crackables = crackables;
            this.rateHydrogen = rateHydrogen;
            this.liquidMass = liquidMass;
            this.cutMass = cutMass;
            this.wetting = wetting;
            this.nitrogenIn = nitrogenIn;
            this.ammoniaIn = ammoniaIn;
            this.nitrogenAtom = nitrogenAtom;
            this.standard = standard;
            int nk = klasses.size(), ns = saturables.size();
            classLaw = new int[nk];
            diffusivity = new DoubleUnaryOperator[nk];
            for (int k = 0; k < nk; k++) {
                classLaw[k] = law(classLaws, in, klasses.get(k).law());
                diffusivity[k] = pores.effective(klasses.get(k).diameter());
            }
            saturationLaw = new int[ns];
            saturationDiffusivity = new DoubleUnaryOperator[ns];
            double saturable = 0;
            for (int k = 0; k < ns; k++) {
                saturationLaw[k] = law(saturationLaws, in, saturables.get(k).law());
                saturationDiffusivity[k] = pores.effective(saturables.get(k).diameter());
                saturable += saturables.get(k).capacity();
            }
            saturableShare = cutMass > 0 ? saturable / cutMass : 0;
            intrinsic = new double[classLaws.size()];
            saturationRate = new double[saturationLaws.size()];
            saturationShare = new double[saturationLaws.size()];
            saturationReference = new double[saturationLaws.size()];
            for (int l = 0; l < saturationReference.length; l++) {
                var law = saturationLaws.get(l).law();
                saturationReference[l] = Solubility.referenceHydrogen(law.saturation().orElseThrow().referenceHydrogenPascal(), law.referenceKelvin(), standard);
            }
            liquidShare = new double[nk + ns + crackables.size()];
            ammoniaWeight = new double[crackables.size()];
            for (int k = 0; k < ammoniaWeight.length; k++) ammoniaWeight[k] = RateTerms.ammoniaWeight(crackables.get(k).law());
            spaceTime = standard > 0 && cutMass > 0 ? standard / (pellet.bulkDensity() * cutMass) : 0; // s of space time per kg of catalyst
            seen = new long[2 * nk];
            gone = new double[2 * nk];
            decay = new double[2 * nk];
            latest = new int[nk];
            java.util.Arrays.fill(seen, Double.doubleToRawLongBits(Double.NaN));
            java.util.Arrays.fill(gone, Double.NaN);
            java.util.Arrays.fill(decay, Double.NaN);
        }

        /** {@code law}'s place in {@code laws}, taken in when it is new. */
        private static int law(List<Law> laws, Inputs in, Reaction.Catalytic law) {
            for (int l = 0; l < laws.size(); l++) if (laws.get(l).law() == law) return l;
            laws.add(new Law(law, BedKinetics.Row.of(law), in.catalysts().reference().apply(law.referenceCatalyst())));
            return laws.size() - 1;
        }

        /** The march goes on from {@code half}'s flash. */
        void on(Half half) {
            h = half;
            liquidVolumeFlow = liquidMass / half.liquidDensity;
            int at = 0;
            for (var k : klasses) liquidShare[at++] = liquidShare(half, k.carrier());
            for (var s : saturables) liquidShare[at++] = liquidShare(half, s.cut());
            for (var c : crackables) liquidShare[at++] = liquidShare(half, c.cut());
        }

        /** Where class {@code k}'s exponentials at {@code y} stand. */
        private int exponentials(int k, double y) {
            long bits = Double.doubleToRawLongBits(y);
            int at = 2 * k + latest[k];
            if (seen[at] == bits) return at;
            at ^= 1;
            latest[k] ^= 1;
            if (seen[at] == bits) return at;
            seen[at] = bits;
            gone[at] = -DeterministicMath.expm1(-DeterministicMath.expm1(y));
            decay[at] = DeterministicMath.exp(-y);
            return at;
        }

        /** The amounts a march state stands for, from the zone's inlet. */
        Derived derive(double[] y) {
            var d = new Derived();
            int nk = klasses.size(), ns = saturables.size();
            double hydrogenMass = axis.molarMass(axis.hydrogen());
            for (int k = 0; k < nk; k++) {
                var kl = klasses.get(k);
                double gone = this.gone[exponentials(k, y[k])];
                double atoms = kl.amount() * gone / kl.atomMass();
                double h = atoms * rateHydrogen[k];
                d.hydrogen += h;
                d.heat += h * kl.law().heatJoulePerMoleHydrogen();
                if (kl.product() == axis.hydrogenSulfide()) d.sulfide += atoms;
                else if (kl.product() == axis.ammonia()) { d.ammonia += atoms; d.nitrogen += kl.amount() * gone; }
                else d.water += atoms * kl.law().family().products;
            }
            for (int k = 0; k < ns; k++) {
                var s = saturables.get(k);
                double moles = Math.max(0, y[nk + k] - s.held()) * s.capacity() / hydrogenMass;
                d.hydrogen += moles;
                d.heat += moles * s.law().heatJoulePerMoleHydrogen();
            }
            for (int k = 0; k < crackables.size(); k++) {
                var c = crackables.get(k);
                double moles = y[nk + ns + k] * c.zoneCut() * c.hydrogen() / hydrogenMass;
                d.hydrogen += moles;
                d.heat += moles * c.law().heatJoulePerMoleHydrogen();
            }
            return d;
        }

        /** The march's temperature at {@code d}: the half's start plus the slope times the heat since. */
        double kelvin(Derived d) {
            return h.startKelvin + h.slope * Math.max(0, d.heat - h.heatAtStart);
        }

        /** The dissolved hydrogen at {@code d} and {@code kelvin}, mol/m³. */
        double hydrogen(Derived d, double kelvin) {
            return dissolved(axis, h, d, kelvin)[0];
        }

        /** Each state's rate per kg of catalyst. */
        @Override public void apply(double[] y, double[] out) {
            checkpoint.run();
            var d = derive(y);
            double kelvin = kelvin(d);
            double[] c = dissolved(axis, h, d, kelvin);
            var liquid = new BedKinetics.Liquid(kelvin, h.viscosity, c[0], c[1], wetting);
            int nk = klasses.size(), ns = saturables.size();
            for (int l = 0; l < intrinsic.length; l++) {
                var law = classLaws.get(l);
                intrinsic[l] = BedKinetics.intrinsic(law.row(), pellet, law.reference(), pores, liquid);
            }
            for (int k = 0; k < nk; k++) {
                double constant = BedKinetics.constant(intrinsic[classLaw[k]], pellet, diffusivity[k], liquid, klasses.get(k).diameter());
                // only the class's share in the liquid meets the catalyst (vapour-phase hydrotreating is not in the model)
                out[k] = constant * liquidShare[k] / liquidVolumeFlow * decay[2 * k + latest[k]]; // derive has just read y[k]
            }
            for (int l = 0; l < saturationRate.length; l++) {
                var law = saturationLaws.get(l);
                var steps = law.law().saturation().orElseThrow();
                double term = saturationReference[l] > 0 ? DeterministicMath.pow(c[0] / saturationReference[l], law.law().hydrogenOrder()) : 0;
                saturationRate[l] = RateTerms.classRate(law.row(), kelvin, pellet.sites() / law.reference().sites(), pellet.direct(), pellet.hydrogenation(), term, term) * pores.sites()
                        * RateTerms.nitrogenInhibition(law.law().nitrogenConstant(), steps.ammoniaWeight(), nitrogenIn - d.nitrogen, ammoniaIn + d.ammonia, nitrogenAtom, cutMass, steps.aromaticsConstant() * saturableShare);
                double fugacity = h.hasGas ? c[0] * Solubility.henry(Solubility.hydrogenLambda(kelvin, h.gravity), h.liquidDensity) : 0;
                saturationShare[l] = RateTerms.saturationShare(steps, kelvin, fugacity);
            }
            // the record's constant is on the oil's standard volume and the bed's; the pores see it on the liquid's volume and the catalyst's mass
            double volume = standard / (pellet.bulkDensity() * h.liquidDensity);
            for (int k = 0; k < ns; k++) {
                int l = saturationLaw[k];
                var s = saturables.get(k);
                out[nk + k] = !(volume > 0) ? 0 : BedKinetics.saturation(saturationLaws.get(l).law().saturation().orElseThrow(), saturationRate[l], volume, saturationShare[l], y[nk + k], pellet,
                        saturationDiffusivity[k], liquid, s.diameter()) * spaceTime * liquidShare[nk + k];
            }
            if (crackables.isEmpty()) return;
            Reaction.Catalytic law = null;
            double arrhenius = 0, inhibition = 0;
            for (int k = 0; k < crackables.size(); k++) {
                var cr = crackables.get(k);
                if (cr.law() != law) {
                    law = cr.law();
                    inhibition = RateTerms.nitrogenInhibition(law.nitrogenConstant(), ammoniaWeight[k], nitrogenIn - d.nitrogen, ammoniaIn + d.ammonia, nitrogenAtom, cutMass, 0);
                    arrhenius = RateTerms.arrhenius(law.activationJoulePerMole(), law.referenceKelvin(), kelvin);
                }
                double rate = law.constant() * cr.relative() * arrhenius * inhibition * pores.sites() * wetting;
                out[nk + ns + k] = cutMass > 0 ? rate / cutMass * Math.max(0, available(crackables, nk + ns, k, y)) * liquidShare[nk + ns + k] : 0;
            }
        }
    }

    /** The mass of crackable {@code k}'s cut present at march state {@code y}, over the zone's cut flow: its inlet's, less what cracked, plus what heavier cuts gave it. */
    private static double available(List<Crackable> crackables, int offset, int k, double[] y) {
        var c = crackables.get(k);
        return (c.zoneCut() > 0 ? c.mass() / c.zoneCut() : 0) - y[offset + k] + given(crackables, offset, k, y);
    }

    /** What heavier cuts gave crackable {@code k}'s cut at march state {@code y}, over the zone's cut flow. */
    private static double given(List<Crackable> crackables, int offset, int k, double[] y) {
        double sum = 0;
        for (int i = 0; i < crackables.size(); i++) sum += y[offset + i] * crackables.get(i).toward()[k];
        return sum;
    }

    /**
     * The table's conversions and cracks at a march state, solved at {@code kelvin}, in the columns' order ({@link BedTable.Entries}).
     * The metals' extents are on {@code cutMass}, the zone inlet's liquid cuts (kg/s), the basis the march carries them on: the cycle then lays exactly the march's deposit.
     */
    private static BedTable.Entries extents(Inputs in, BedCycle.Laws laws, List<Klass> klasses, List<Saturable> saturables, List<Crackable> crackables, double[] rateHydrogen, double[] y,
                                   double kelvin, double[] metalIn, double[] metalLeft, double asphaltenesLeft, int vanadiumRecord, int nickelRecord,
                                   int asphalteneRecord, BedStream stream, double standard, BedTable.CrackRows kernelRows, double cutMass,
                                   int thermalRecord, double[] thermalExtent) {
        var axis = in.axis();
        int n = axis.components().size(), words = BedTable.words(n);
        long[] mask = new long[in.records().size() * words];
        int nk = klasses.size(), ns = saturables.size();
        double[] values = new double[2 * nk + ns + 3 + crackables.size() + thermalExtent.length];
        int at = 0;
        for (int k = 0; k < nk; k++) {
            var kl = klasses.get(k);
            double extent = DeterministicMath.expm1(y[k]);
            if (!(extent > 0)) continue;
            BedTable.set(mask, kl.record(), words, kl.carrier());
            values[at++] = extent;
            values[at++] = rateHydrogen[k];
        }
        for (int k = 0; k < ns; k++) {
            var s = saturables.get(k);
            double gained = (y[nk + k] - s.held()) * s.capacity();
            if (!(gained > 0)) continue;
            // the cycle takes (target × cut − held) × x; with x = 1 − e^(−1) the target that gives the march's gain
            double x = -DeterministicMath.expm1(-1), held = s.held() * s.capacity();
            BedTable.set(mask, s.record(), words, s.cut());
            values[at++] = (gained / x + held) / s.mass();
        }
        // the metals: each class's extent on the liquid cuts' basis, laid on every carrier that holds it
        double[] extent = new double[BedTable.METAL_CLASSES];
        for (int q = 0; q < extent.length; q++) {
            double in0 = cutMass > 0 ? metalIn[q] / cutMass : 0;
            extent[q] = in0 > 0 && metalLeft[q] < in0 ? -DeterministicMath.log(Math.max(Double.MIN_NORMAL, metalLeft[q] / in0)) : 0;
        }
        double asphaltenesExtent = asphaltenesLeft < 1 ? -DeterministicMath.log(Math.max(Double.MIN_NORMAL, asphaltenesLeft)) : 0;
        int[] metals = {vanadiumRecord, nickelRecord, asphalteneRecord};
        double[] metalExtent = {extent[0], extent[1], asphaltenesExtent};
        for (int q = 0; q < metals.length; q++) if (metals[q] >= 0) values[at++] = metalExtent[q];
        for (int c = 0; c < n; c++) {
            for (int q = 0; q < metals.length; q++) {
                if (metals[q] < 0 || !(metalExtent[q] > 0)) continue;
                if (BedCycle.classAmount(laws, metals[q], c, stream.tags()) > 0) BedTable.set(mask, metals[q], words, c);
            }
        }
        // the cracks in the records' order: the crackables stand in it, and the thermal record's cuts take their place among them
        int[] cutIndex = axis.cutIndices();
        for (int k = 0; k <= crackables.size(); k++) {
            if (thermalRecord >= 0 && (k == crackables.size() ? k == 0 || crackables.get(k - 1).record() < thermalRecord
                    : crackables.get(k).record() > thermalRecord && (k == 0 || crackables.get(k - 1).record() < thermalRecord))) {
                for (int c = 0; c < cutIndex.length; c++) {
                    if (!(thermalExtent[c] > 0)) continue;
                    BedTable.set(mask, thermalRecord, words, cutIndex[c]);
                    values[at++] = thermalExtent[c];
                }
            }
            if (k == crackables.size()) break;
            var cr = crackables.get(k);
            // the share cracked of what reached the cut (its inlet's and what heavier cuts gave it): the cycle cracks the heaviest
            // cut first, so this extent on what is there when the cut's turn comes gives the march's mass at the table's inlet
            double reached = (cr.zoneCut() > 0 ? cr.mass() / cr.zoneCut() : 0) + given(crackables, nk + ns, k, y);
            double fraction = reached > 0 ? Math.min(y[nk + ns + k] / reached, 1 - 1e-15) : 0;
            double cracked = -DeterministicMath.log1p(-fraction);
            if (!(cracked > 0)) continue;
            BedTable.set(mask, cr.record(), words, cr.cut());
            values[at++] = cracked;
        }
        return new BedTable.Entries(mask, java.util.Arrays.copyOf(values, at), kelvin, kernelRows, thermalRecord < 0 ? null : in.cuts().thermal().rows());
    }
}
