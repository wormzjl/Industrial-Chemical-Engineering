package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3NeuralSeed;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A steady column whose trays hold water on a network's stream, for the process simulator (step b3 of batch
 * 2026-12-25-amine-absorption): the feed's reading, the request, the products on the network's basis and their prices are the
 * running column's ({@link SolventFeed}), so a sheet's regenerator is the one a plant runs. It solves from the simulator's start
 * and closes at the rates of its feed.
 */
public final class SolventColumn {
    private SolventColumn() {
    }

    /**
     * A product on the network's list, mol/s, at its solved temperature and pressure: the enthalpy it takes, W, and its state at
     * that enthalpy; null where no one state at that temperature holds it (oil beside the solvent, or a condenser that idles).
     */
    public record Product(Port port, double[] moles, double temperature, double pressure, double enthalpy, FluidThermodynamics.@Nullable State state) {
    }

    /**
     * @param outcome  the column's own, a success or a failure, which leaves no products; null for water without a gas, which no tray splits
     * @param kelvin   the feed's temperature as the column's flash reads it
     * @param notice   what the solve says of bound gas its law did not settle, or null
     * @param table    how the column split its feed, with what each liquid product holds as ions; null for a failure and where none did. The products hold an ion as its gas
     * @param salting  an off gas that is so cold that its salt falls out, or null
     */
    public record Answer(@Nullable V3ColumnOutcome outcome, List<Product> products, double kelvin, @Nullable String notice, @Nullable SplitTable table, @Nullable Salting salting) {
    }

    /** An off gas of {@code kelvin} K, colder than the {@code point} at which its salt falls out of it. */
    public record Salting(double kelvin, double point) {
    }

    /**
     * @param model    the network's model, water last on its list, with all that its amines bind on it
     * @param catalog  the column's package on the same list, water on it
     * @param design   the column: its trays, pressures, specifications, pumparounds and the live steam into its sump; its feed is not read
     * @param steam    the enthalpy of that steam, W
     * @param feed     mol/s on {@code model}'s list, its ions as their gases
     * @param enthalpy the feed's, W
     * @param anion    mol/s of a strong acid's anion in the feed
     * @param cation   mol/s of caustic's
     * @param dirt     what else foams it, kg/s
     * @param pressure the feed tray's, Pa
     * @param kelvin   the network's temperature of the feed there
     * @throws IllegalArgumentException the refusal a player reads
     */
    public static Answer solve(FluidThermodynamics model, MaterialCatalog catalog, V3ColumnInput design, double[] feed, double enthalpy, double steam, double anion, double cation, SolventFoaming.Dirt dirt, double pressure, double kelvin,
                               @Nullable V3NeuralSeed seed, double screen, Runnable checkpoint) {
        String packageId = design.packageId();
        return MaterialRuntime.with(catalog, packageId, () -> run(model, catalog, design, feed, enthalpy, steam, anion, cation, dirt, pressure, kelvin, seed, screen, checkpoint));
    }

    private static Answer run(FluidThermodynamics model, MaterialCatalog catalog, V3ColumnInput design, double[] feed, double enthalpy, double steam, double anion, double cation, SolventFoaming.Dirt dirt, double pressure,
                                double kelvin, @Nullable V3NeuralSeed seed, double screen, Runnable checkpoint) {
        String packageId = design.packageId();
        var axis = model.components();
        double rate = Arrays.stream(feed).sum(), h = enthalpy / rate;
        var solvent = new SolventFeed(model, packageId, design, WaterTrays.on(axis), feed, anion, cation, pressure, kelvin, checkpoint);
        double live = 0;
        for (var s : design.steamFeeds()) live += s.molarFlowMolPerSecond();
        for (var s : design.steamFeeds()) solvent.steam(s.molarFlowMolPerSecond(), s.temperatureKelvin(), steam * (s.molarFlowMolPerSecond() / live));
        double t = ColumnSolve.temperature(solvent::specific, h, kelvin);
        if (Double.isNaN(t)) throw new IllegalArgumentException("the feed's enthalpy has no temperature: bring it nearer its design temperature");
        if (solvent.gasless()) {
            // Clean water, as a stripper gets before its sour water comes (S52): all that rises condenses and comes back, so the feed is what leaves, with the
            // heat it takes up to its boiling point. The condenser takes the rest, which goes round in the steam.
            double[] all = feed.clone();
            all[axis.indexOf(SplitTable.WATER)] += live;
            double given = enthalpy + (live > 0 ? steam : 0) + design.pumparounds().stream().mapToDouble(p -> p.dutyWatts()).sum(), boiling = solvent.boiling(packageId, t, h) * (rate + live);
            for (var s : design.specifications()) if (s instanceof V3ColumnSpecification.ReboilerDuty d) given += d.watts();
            double out = given > boiling ? boiling : given, slope = solvent.specific(t + .5) - solvent.specific(t - .5);
            return new Answer(null, List.of(new Product(Port.BOTTOMS, all, t + Math.max(0, out / (rate + live) - h) / slope, ColumnSolve.Job.stagePressure(design, design.stageCount()), out, null)), t, WaterTrays.NO_GAS, null, null);
        }
        var input = new V3ColumnInput(design.schemaVersion(), packageId, design.assayId(), solvent.basis(), solvent.flows(), t, design.stageCount(), design.feedStageNumber(),
                design.topPressurePascal(), design.stagePressureDropPascal(), design.specifications(), List.of(), design.steamFeeds(), design.pumparounds(), design.columnDiameterMetres()).withChemistry(solvent.chemistry()).withSteamOnAxis()
                .withFoaming(design.columnDiameterMetres() > 0 ? solvent.foaming(packageId, dirt).request() : null);
        var outcome = ColumnSolve.calculate(input, seed, catalog, screen, ColumnSolve.ColdStart.LEARNED, checkpoint);
        if (!(outcome instanceof V3ColumnOutcome.Success success)) return new Answer(outcome, List.of(), t, null, null, null);
        double watts = 0, receiver = 0, reflux = 0;
        for (var s : design.specifications()) {
            if (s instanceof V3ColumnSpecification.ReboilerDuty d) watts = d.watts();
            if (s instanceof V3ColumnSpecification.CondenserOutletTemperature c) receiver = c.kelvin();
            if (s instanceof V3ColumnSpecification.OrganicRefluxRatio r) reflux = r.ratio();
        }
        double[] z = Arrays.stream(feed).map(n -> n / rate).toArray(), cooling = design.pumparounds().stream().mapToDouble(p -> p.dutyWatts() / rate).toArray();
        var set = new Setpoints(rate, rate, receiver, reflux, watts / rate, new double[0], new double[0], cooling);
        var reference = new SplitTable.Reference(z, h, solvent.specific(t + .5) - solvent.specific(t - .5), new double[0], 1, set, t, new double[0], cooling);
        int[] at = new int[axis.size()];
        for (int i = 0; i < at.length; i++) at[i] = i;
        var table = solvent.table(SplitTable.of(axis, ColumnSolve.boilingPoints(catalog, packageId, axis), input, success.result(), reference), at, Double.NaN, t);
        double[] pooled = feed.clone();
        pooled[axis.indexOf(SplitTable.WATER)] += live;
        double[][] split = table.split(pooled);
        var products = new ArrayList<Product>();
        double out = 0;
        for (int k = 0; k < split.length; k++) {
            var product = table.products().get(k);
            if (!(Arrays.stream(split[k]).sum() > 0)) continue;
            var priced = solvent.price(product, split[k], t);
            out += priced.enthalpy();
            products.add(new Product(product.port(), split[k], product.temperature(), product.pressure(), priced.enthalpy(), priced.state()));
        }
        double condenser = ColumnSolve.closure(out, enthalpy + (live > 0 ? steam : 0), watts, design.pumparounds().stream().mapToDouble(p -> p.dutyWatts()).sum());
        // A condenser that condenses nothing takes no duty: what the two property packages differ by goes to the bottoms, as in the running column.
        if (table.condenserPerFeed() == 0 || condenser >= 0) products.replaceAll(p -> p.port() != Port.BOTTOMS ? p
                : new Product(p.port(), p.moles(), p.temperature(), p.pressure(), p.enthalpy() - condenser, null));
        return new Answer(outcome, products, t, solvent.notice(), table, solvent.salting());
    }
}
