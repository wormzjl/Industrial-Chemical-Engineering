package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3AbsorberRun;
import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3FeedSpec;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * One solve of an absorber on the network's own streams (plan A2 of batch 2026-12-25-amine-absorption): a gas under the last tray and
 * a solvent on the top one, an aqueous amine or an oil. The running column ({@link ColumnSolve}) and the process simulator's
 * column block solve through it alike.
 *
 * <p>There is no condenser and no reboiler, so the energy closes on the solvent that leaves: the treated gas is priced by the
 * network at its solved state, and the bottoms hold the rest of what both streams brought.</p>
 */
public final class AbsorberColumn {
    /** Why an absorber on oil is refused with water among what its trays would have to dissolve. */
    public static final String WET_OIL = "an absorber on an oil takes no stream whose compounds mix with water, for its trays hold one liquid: take them out of the gas and the solvent";

    /** Why an absorber in hydrocarbon service is refused with amine in its solvent, asked before what mixes with water. */
    public static final String UNSERVED = "the solvent holds amine, and a column in hydrocarbon service takes up no acid gas with it: set the column to amine service";

    private AbsorberColumn() {
    }

    /**
     * One of its two inlets, as rates.
     *
     * @param moles    mol/s on the model's list
     * @param enthalpy W, the network's basis
     * @param pressure where it enters, Pa
     * @param guess    its temperature, K, or near it
     */
    public record Inlet(double[] moles, double enthalpy, double pressure, double guess) {
        public double rate() {
            return Arrays.stream(moles).sum();
        }
    }

    /**
     * @param outcome  the column's own
     * @param next     what its next solve starts from; null for a failure
     * @param settled  whether that next solve of the same streams would give the same
     * @param table    the table on the world list, null for a failure
     * @param enthalpy each product's prices on the world list, J/mol
     * @param notice   what the solve says beside the column's own advisories, or null
     */
    public record Answer(V3ColumnOutcome outcome, V3AbsorberRun.@Nullable Lagged next, boolean settled, @Nullable SplitTable table, double @Nullable [][] enthalpy, @Nullable String notice) {
    }

    /**
     * @param model   the network's model, water last on its list; for an amine with its service's compounds on it
     * @param catalog the column's package on the same list; without water for an oil
     * @param world   the list the table is on, and {@code at} each model compound's place there
     * @param design  the column: its trays, pressures and diameter; its feeds are not read
     * @param amine   the solvent's amine, null for an oil
     * @param anion   mol/s of a strong acid's anion in the solvent
     * @param dirt    what else foams it, kg/s
     * @param last    what the solve before left, or null
     * @throws IllegalArgumentException the refusal a player reads
     */
    public static Answer solve(FluidThermodynamics model, MaterialCatalog catalog, List<String> world, int[] at, V3ColumnInput design, Setpoints set, Inlet gas, Inlet solvent,
                               @Nullable String amine, double anion, SolventFoaming.Dirt dirt, V3AbsorberRun.@Nullable Lagged last, Runnable checkpoint) {
        String packageId = design.packageId();
        double gasRate = gas.rate(), rate = solvent.rate();
        if (!(gasRate > 0)) throw new IllegalArgumentException("no gas");
        if (!(rate > 0)) throw new IllegalArgumentException("no solvent");
        if (amine == null && SolventService.holdsAmine(model.components(), solvent.moles)) throw new IllegalArgumentException(UNSERVED);
        double tg = kelvin(model, gas, checkpoint), ts = kelvin(model, solvent, checkpoint);
        var axis = model.components();
        SolventFeed feed = null;
        V3ComponentBasis basis;
        double[] flows, gasFlows;
        V3Chemistry chemistry = null;
        SolventFoaming foaming = null;
        double slope;
        if (amine != null) {
            feed = new SolventFeed(model, packageId, design, new SolventService(amine, axis), solvent.moles, gas.moles, gas.pressure, tg, anion, 0, solvent.pressure, ts, checkpoint);
            ts = ColumnSolve.temperature(feed::specific, solvent.enthalpy / rate, ts);
            if (Double.isNaN(ts)) throw new IllegalArgumentException("the solvent's enthalpy has no temperature: bring it nearer its design temperature");
            slope = feed.specific(ts + .5) - feed.specific(ts - .5);
            basis = feed.basis();
            flows = feed.flows();
            gasFlows = feed.gasFlows();
            chemistry = feed.chemistry();
            foaming = feed.foaming(packageId, dirt, FoamingLaw.ABSORBER);
        } else {
            double[] both = solvent.moles.clone();
            for (int i = 0; i < both.length; i++) both[i] += gas.moles[i];
            if (ColumnWater.onAxis(model.catalog(), packageId, axis, both)) throw new IllegalArgumentException(WET_OIL);
            slope = slope(model, solvent, ts, checkpoint);
            basis = MaterialRuntime.with(catalog, packageId, () -> V3PengRobinsonThermo.fromRegisteredPackage(packageId).componentBasis());
            flows = on(basis, axis, solvent.moles);
            gasFlows = on(basis, axis, gas.moles);
        }
        var asked = new V3ColumnInput(design.schemaVersion(), packageId, design.assayId(), basis, flows, ts, design.stageCount(), 1, design.topPressurePascal(), design.stagePressureDropPascal(),
                List.of(new V3ColumnSpecification.Absorber()), List.of(), List.of(), List.of(), design.columnDiameterMetres(), 0, chemistry,
                List.of(new V3FeedSpec(design.stageCount() + 1, tg, Arrays.stream(gasFlows).boxed().toList())));
        var input = foaming == null || !(design.columnDiameterMetres() > 0) ? asked : asked.withFoaming(foaming.request());
        var answer = MaterialRuntime.with(catalog, packageId, () -> V3AbsorberRun.solve(input, last, checkpoint::run));
        if (!(answer.outcome() instanceof V3ColumnOutcome.Success success)) return new Answer(answer.outcome(), null, false, null, null, null);

        int n = world.size(), water = axis.indexOf(SplitTable.WATER);
        double[] z = new double[n], lean = new double[n];
        for (int i = 0; i < at.length; i++) {
            z[at[i]] = gas.moles[i] / gasRate;
            lean[at[i]] = solvent.moles[i] / rate;
        }
        var entering = new SplitTable.Reference.Entering(rate / gasRate, lean, solvent.enthalpy / rate, slope, ts, amine == null ? null : new SolventService(amine, world));
        var reference = new SplitTable.Reference(z, gas.enthalpy / gasRate, slope(model, gas, tg, checkpoint), new double[0], gasRate / set.designFeedRate(), set, tg, new double[0], new double[0], entering);
        var table = SplitTable.of(world, ColumnSolve.boilingPoints(model.whole().catalog(), packageId, world), input, success.result(), reference);
        if (feed != null) {
            table = feed.table(table, at, Double.NaN, ts);
            if (input.foaming() != null) table = table.withSolvent(table.solvent().withFoaming(foaming.withCondensing(condensing(answer.next()))));
        } else if (water >= 0 && gas.moles[water] + solvent.moles[water] > 0) table = table.bypassed(at[water], gas.moles[water] / (gas.moles[water] + solvent.moles[water]));

        double[] gasWorld = new double[n], solventWorld = new double[n];
        for (int i = 0; i < at.length; i++) {
            gasWorld[at[i]] = gas.moles[i];
            solventWorld[at[i]] = solvent.moles[i];
        }
        var met = table.meet(gasWorld, solventWorld);
        int top = table.product(Port.OFF_GAS, 0), bottoms = table.product(Port.BOTTOMS, 0);
        double[][] enthalpy = new double[2][];
        var treated = table.products().get(top);
        double[] up = at(met.top(), at), down = at(met.bottom(), at);
        double above = treated(model, treated, up, checkpoint).enthalpy();
        enthalpy[top] = prices(model, up, above, at, n);
        enthalpy[bottoms] = prices(model, down, gas.enthalpy + solvent.enthalpy - above, at, n);
        // The sump (WP7d): the bottoms' liquid volume per mole at their solved state, as every column's.
        if (design.columnDiameterMetres() > 0) {
            var rich = table.products().get(bottoms);
            double volume = feed != null ? feed.price(rich, down, ts).liquidVolume()
                    : FluidThermodynamics.liquidStreamVolume(model.flashTP(rich.temperature(), rich.pressure(), down.clone(), checkpoint));
            if (volume > 0) table = table.withSump(new SplitTable.Sump(ColumnTrays.sumpVolume(design.columnDiameterMetres()), volume / Arrays.stream(down).sum()));
        }
        if (amine != null) {
            var service = table.reference().solvent().service();
            double most = service.limit(solventWorld, gasWorld, table.products().get(bottoms).temperature(), table.products().get(bottoms).pressure(), anion > 0 ? anion / service.apparent(solventWorld)[service.amine()] : 0);
            // The trays come near that equilibrium, not to it: fresh solves on more and more gas level off 3 % under it.
            table = table.withLimit(Math.max((1 - SplitTable.CONTACT_MARGIN) * most, service.loading(met.bottom())));
        }
        var hydraulics = success.result().trayHydraulics().orElse(null);
        if (hydraulics != null) table = table.withFlood(new SplitTable.Flood(hydraulics.maximumFloodFraction() / gasRate, hydraulics.maximumFloodTray(), hydraulics.vaporLimited(),
                hydraulics.totalDryPascal(), hydraulics.totalLiquidPascal()));
        return new Answer(success, answer.next(), answer.settled(), table, enthalpy, feed != null ? feed.notice() : null);
    }

    /** The most weighted oil a tray's gas drops at the solved state behind {@code next}, mg per kg of solvent; 0 where none was read. */
    private static double condensing(V3AbsorberRun.@Nullable Lagged next) {
        double most = 0;
        if (next != null && next.foaming() != null) for (double load : next.foaming().condensingOil()) most = Math.max(most, load);
        return most;
    }

    /** The treated gas {@code moles}, mol/s on the model's list, at its solved state: the network's flash of it, for it takes drops of solvent along; a gas where that does not answer. */
    public static FluidThermodynamics.State treated(FluidThermodynamics model, SplitTable.Product product, double[] moles, Runnable checkpoint) {
        try {
            return model.flashTP(product.temperature(), product.pressure(), moles.clone(), checkpoint);
        } catch (IllegalArgumentException | IllegalStateException none) {
            return model.state(product.temperature(), product.pressure(), moles, new double[moles.length], new double[moles.length]);
        }
    }

    private static double[] prices(FluidThermodynamics model, double[] own, double watts, int[] at, int size) {
        double moles = Arrays.stream(own).sum(), mass = SolventFoaming.mass(own, model.molecularWeights());
        double[] out = new double[size];
        Arrays.fill(out, watts / moles);
        for (int i = 0; i < own.length; i++) out[at[i]] = watts / mass * model.molecularWeight(i);
        return out;
    }

    private static double[] at(double[] world, int[] at) {
        return Arrays.stream(at).mapToDouble(i -> world[i]).toArray();
    }

    private static double[] on(V3ComponentBasis basis, List<String> axis, double[] moles) {
        double[] out = new double[basis.componentCount()];
        for (int c = 0; c < out.length; c++) {
            int i = axis.indexOf(basis.componentId(c));
            if (i >= 0 && !SplitTable.WATER.equals(axis.get(i))) out[c] = moles[i];
        }
        return out;
    }

    private static double kelvin(FluidThermodynamics model, Inlet inlet, Runnable checkpoint) {
        double t = ColumnSolve.temperature(model, inlet.moles, inlet.pressure, inlet.enthalpy / inlet.rate(), inlet.guess, checkpoint);
        if (Double.isNaN(t)) throw new IllegalArgumentException("a feed's enthalpy has no temperature: bring it nearer its design temperature");
        return t;
    }

    private static double slope(FluidThermodynamics model, Inlet inlet, double kelvin, Runnable checkpoint) {
        return (model.flashTP(kelvin + .5, inlet.pressure, inlet.moles.clone(), checkpoint).enthalpy() - model.flashTP(kelvin - .5, inlet.pressure, inlet.moles.clone(), checkpoint).enthalpy()) / inlet.rate();
    }
}
