package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.masstransfer.FoamingLaw;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3SumpBoiling;
import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * The feed of a column on water trays as its solve reads it, and that solve's products on the network's basis (package C6 of
 * batch 2026-12-25-amine-absorption). On the solve's model list, water last, inside the runtime of the solve's catalog.
 *
 * <p><b>The feed's temperature.</b> The network carries bound gas as compounds that never leave the liquid; the column's feed
 * flash releases it. The feed is therefore read at the temperature where the network's enthalpy of the column's own flashed
 * phases is the enthalpy taken: this is where the gas a flashing feed releases takes its heat. A feed that does not flash
 * stands at the network's own temperature.</p>
 *
 * <p><b>Oil</b> (plan D10). The liquid hydrocarbon the network's flash finds in the feed never meets a tray: it leaves the feed
 * at the nozzle and joins the bottoms at the feed's temperature. A compound that is partly oil has its row moved by that
 * share, so the cycle needs no rule of its own.</p>
 *
 * <p><b>An absorber's solvent.</b> The same on its top tray, beside the gas under its last one: the column's compounds are both
 * streams', and its rows, bound shares and priced products are of the two together. The liquid hydrocarbon that comes with the gas
 * falls into the sump at the gas's own nozzle and leaves with the bottoms in the same way.</p>
 *
 * <p><b>Ions.</b> They are their gases before they reach this class ({@link WaterTrays#freed}). At each liquid product the network's law gives its bound gas
 * and its ions together ({@link WaterTrays#homes}), and the table keeps those shares.</p>
 */
final class SolventFeed {
    /** A compound's least share of the feed's moles, outside its oil, that stands on the column's axis: below it takes a neighbour's row, as {@link DriftBands#NEW_COMPONENT} allows. */
    private static final double LEAST = DriftBands.NEW_COMPONENT;

    private final FluidThermodynamics model;
    /** What the trays read, on the model's list. */
    private final WaterTrays trays;
    /** The feed's strong ions, and those the trays solve with: live steam's water leaves the sump with the feed's and thins them. */
    private final V3Chemistry strong;
    private V3Chemistry chemistry;
    /** Mol/s of strong charge in the feed. */
    private final double pressure, rate, anion, cation;
    /** The share of each bond's gas that arrived bound: what a liquid keeps where the law does not settle. */
    private final double[] arrived;
    /** The off gas's temperature, K, and the one under which its salt falls out of it ({@link WaterTrays#salt}). */
    private double offGas = Double.NaN, salt = Double.NaN;
    /** The products that kept them. */
    private final List<String> unsettled = new ArrayList<>();
    /** On the model's list, mol/s: the feed's apparent moles, its oil, the rest, and the oil of both streams, which goes round the trays. */
    private final double[] apparent, oil, solvent, nozzles;
    /** Live steam into the sump, mol/s of water, its temperature, K, and its enthalpy, W, on the network's basis: 0 without. */
    private double steam, steamKelvin, steamEnthalpy;
    /** An absorber's gas, apparent; null for a column with one feed. */
    private final double @Nullable [] gas;
    private final V3ComponentBasis basis;
    private final double[] flows;
    /** The model's place of each axis component. */
    private final int[] place;
    private final V3ColumnProperties properties;
    private final V3ThermoWorkspace workspace;
    private final V3ColumnInput design;

    /**
     * @param trays   what water trays read of {@code model}'s list
     * @param feed    mol/s on it, as the network carries it, its ions as their gases
     * @param anion   mol/s of a strong acid's anion in the feed, and {@code cation} of caustic's
     * @param kelvin  the network's temperature of the feed at {@code pressure} Pa, where its oil is read
     */
    SolventFeed(FluidThermodynamics model, String packageId, V3ColumnInput design, WaterTrays trays, double[] feed, double anion, double cation, double pressure, double kelvin, Runnable checkpoint) {
        this(model, packageId, design, trays, feed, null, Double.NaN, Double.NaN, anion, cation, pressure, kelvin, checkpoint);
    }

    /** The same, of an absorber's solvent {@code feed} beside its {@code gas}, mol/s on {@code model}'s list at {@code gasPressure} Pa and {@code gasKelvin}. */
    SolventFeed(FluidThermodynamics model, String packageId, V3ColumnInput design, WaterTrays trays, double[] feed, double @Nullable [] gas, double gasPressure, double gasKelvin,
                double anion, double cation, double pressure, double kelvin, Runnable checkpoint) {
        this.model = model;
        List<String> axis = model.components();
        this.trays = trays;
        this.gas = gas == null ? null : trays.apparent(gas);
        double gasRate = gas == null ? 0 : Arrays.stream(gas).sum();
        this.design = design;
        this.pressure = pressure;
        this.anion = anion;
        this.cation = cation;
        rate = Arrays.stream(feed).sum();
        apparent = trays.apparent(feed);
        arrived = trays.arrived(feed);
        chemistry = strong = trays.strong(anion, cation, apparent);
        oil = oil(feed, apparent, kelvin, pressure, checkpoint);
        nozzles = oil.clone();
        if (gas != null) {
            double[] dropped = oil(gas, this.gas, gasKelvin, gasPressure, checkpoint);
            for (int i = 0; i < nozzles.length; i++) nozzles[i] += dropped[i];
        }
        solvent = new double[feed.length];
        var ids = new ArrayList<String>();
        var places = new ArrayList<Integer>();
        for (int i = 0; i < feed.length; i++) {
            solvent[i] = Math.max(0, apparent[i] - oil[i]);
            if ((solvent[i] > LEAST * rate || this.gas != null && vapour(i) > LEAST * gasRate)) {
                ids.add(axis.get(i));
                places.add(i);
            }
        }
        basis = new V3ComponentBasis(ids);
        place = places.stream().mapToInt(Integer::intValue).toArray();
        flows = Arrays.stream(place).mapToDouble(i -> solvent[i]).toArray();
        properties = V3ColumnProperties.of(request(packageId, kelvin, 0));
        workspace = properties.newWorkspace();
    }

    /** The liquid hydrocarbon of {@code feed}, mol/s, whose apparent moles are {@code whole}: the network's oil phase at {@code kelvin} and {@code pascal}, its dissolved water, and amine, left to the solvent. */
    private double[] oil(double[] feed, double[] whole, double kelvin, double pascal, Runnable checkpoint) {
        var state = model.flashTP(kelvin, pascal, feed.clone(), checkpoint);
        double[] out = new double[feed.length];
        if (!FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL)) return out;
        double[] held = state.labelAmountsView(FluidThermodynamics.OIL);
        for (int i = 0; i < out.length; i++) if (!trays.solvent(i)) out[i] = Math.min(whole[i], Math.max(0, held[i]));
        return out;
    }

    /** Whether the feed is water with nothing a column could strip out of it. */
    boolean gasless() {
        return basis.componentIds().stream().allMatch(id -> trays.solvent(model.components().indexOf(id)));
    }

    V3ComponentBasis basis() {
        return basis;
    }

    double[] flows() {
        return flows.clone();
    }

    /** An absorber's gas without the oil it dropped at its nozzle, mol/s of the compound at {@code i}. */
    private double vapour(int i) {
        return Math.max(0, gas[i] - (nozzles[i] - oil[i]));
    }

    /** The gas that rises, on the column's compounds, mol/s. */
    double[] gasFlows() {
        return Arrays.stream(place).mapToDouble(this::vapour).toArray();
    }

    /** What the feed of a column with a condenser foams by, with {@code dirt}, kg/s. */
    SolventFoaming foaming(String packageId, SolventFoaming.Dirt dirt) {
        return foaming(packageId, dirt, FoamingLaw.stripper(trays.amines(apparent) / Arrays.stream(apparent).sum()));
    }

    /** What the solvent foams by, with {@code dirt}, kg/s, in a column of clean factor {@code clean}. */
    SolventFoaming foaming(String packageId, SolventFoaming.Dirt dirt, double clean) {
        double[] molar = model.molecularWeights(), weights = com.wormzjl.icheme.science.column.v3.V3Foaming.oilWeights(model.catalog(), packageId, model.components());
        double own = SolventFoaming.weighted(oil, weights, molar);
        return SolventFoaming.of(SolventFoaming.mass(apparent, molar), own, Math.max(0, SolventFoaming.weighted(nozzles, weights, molar) - own), dirt, clean);
    }

    /** What the column takes of the compound at {@code i}, mol/s: the feed's, and an absorber's gas's or the live steam's water. */
    private double taken(int i) {
        if (steam > 0 && i == trays.water) return apparent[i] + steam;
        return gas == null ? apparent[i] : apparent[i] + gas[i];
    }

    /** The temperature of a sump that live steam and {@code duty} J per mole of feed do not boil: the feed's, {@code t} K at {@code h}, by {@code slope} J/(mol K). */
    double warmed(double boiling, double h, double duty, double t, double slope) {
        return t + Math.max(0, Math.min(boiling, ((h + duty) * rate + steamEnthalpy) / (rate + steam)) - h) / slope;
    }

    /** Live steam into the sump: {@code rate} mol/s more of water at {@code kelvin}, which bring {@code watts}. */
    void steam(double rate, double kelvin, double watts) {
        if (!(rate > 0)) return;
        steamKelvin = (steam * steamKelvin + rate * kelvin) / (steam + rate);
        steam += rate;
        steamEnthalpy += watts;
        double[] water = apparent.clone();
        water[trays.water] += steam;
        chemistry = trays.strong(anion, cation, water);
    }

    V3Chemistry chemistry() {
        return chemistry;
    }

    /** The feed's own strong ions, without live steam's water. */
    V3Chemistry strong() {
        return strong;
    }

    /** The feed's network temperature is where its oil was read; {@code request} is the design's column on this feed at {@code kelvin} with a reboiler of {@code watts}. */
    private V3ColumnInput request(String packageId, double kelvin, double watts) {
        return new V3ColumnInput(design.schemaVersion(), packageId, design.assayId(), basis, flows, kelvin, design.stageCount(), design.feedStageNumber(),
                design.topPressurePascal(), design.stagePressureDropPascal(),
                List.of(new V3ColumnSpecification.CondenserOutletTemperature(323.15), new V3ColumnSpecification.TotalReflux(), new V3ColumnSpecification.ReboilerDuty(watts)),
                List.of()).withChemistry(chemistry);
    }

    /** The network's specific enthalpy, J per mole of feed taken, of the phases the column's flash gives the feed at {@code kelvin} (the class note). */
    double specific(double kelvin) {
        V3FlashResult flash = properties.flashTP(kelvin, pressure, flows, workspace);
        double total = Arrays.stream(flows).sum(), share = flash.vaporFraction();
        double[] vapour = new double[solvent.length], liquid = solvent.clone(), y = flash.vaporComposition();
        for (int c = 0; c < place.length && y.length > 0; c++) {
            vapour[place[c]] = Math.min(solvent[place[c]], total * share * y[c]);
            liquid[place[c]] = solvent[place[c]] - vapour[place[c]];
        }
        return model.state(kelvin, pressure, vapour, oil, trays.network(liquid, kelvin, strong, arrived)).enthalpy() / rate;
    }

    /** Per ion of {@code on}, the trays of a table's axis that {@code at} maps the model's list onto: J/mol of its molecule dissolved in the feed's liquid at {@code kelvin}. */
    double[] arriving(double kelvin, WaterTrays on, int[] at) {
        return ions(trays.dissolved(model, trays.network(solvent, kelvin, strong, arrived), kelvin, pressure), on, at);
    }

    /** {@code values}, one per ion of the model's list, as {@code on} orders its own; 0 for one that list lacks. */
    private double[] ions(double[] values, WaterTrays on, int[] at) {
        double[] out = new double[on.ions().length];
        int[] own = trays.ions();
        for (int k = 0; k < own.length; k++) out[on.ion(at[own[k]])] = values[k];
        return out;
    }

    /**
     * The enthalpy, J per mole of all the sump takes, the feed and any live steam, of a feed that boils there: {@code enthalpy}, the feed's at {@code kelvin}, and
     * the heat the column's own admission asks of its reboiler. So a cycle on the solved feed and the solve give one answer to
     * whether a reboiler boils it, whatever the two property packages differ by. The steam that condenses into a boiling sump counts as one
     * more mole of it: exact at the solved state, and off by its share of gas, about 1 %, past it. NaN where the properties give none.
     */
    double boiling(String packageId, double kelvin, double enthalpy) {
        try {
            var column = request(packageId, kelvin, 0);
            if (!(steam > 0)) return enthalpy + V3SumpBoiling.of(column).watts() / rate;
            double[] water = new double[flows.length];
            water[basis.componentIds().indexOf(SplitTable.WATER)] = steam;
            double needed = V3SumpBoiling.of(column.withFurtherFeeds(List.of(new com.wormzjl.icheme.science.column.v3.V3FeedSpec(design.stageCount() + 1, steamKelvin, water)))).watts();
            return (enthalpy * rate + steamEnthalpy + needed) / (rate + steam);
        } catch (com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException | IllegalArgumentException none) {
            return Double.NaN;
        }
    }

    /**
     * {@code solved}, the table of the column's own streams on the world list, as the network's: the oil's rows, the bound shares
     * of each product, and the compounds the solve answers for. {@code at} maps the model's list onto the world's, {@code kelvin} is the feed's.
     */
    SplitTable table(SplitTable solved, int[] at, double boiling, double kelvin) {
        var world = WaterTrays.on(model.whole().catalog(), solved.axis());
        int m = solved.axis().size(), bottoms = solved.product(Port.BOTTOMS, 0);
        double[] oilShare = new double[m];
        double oilMass = 0, solventMass = 0;
        boolean[] held = solved.held();
        for (int i = 0; i < at.length; i++) {
            if (nozzles[i] > 0) {
                oilShare[at[i]] = nozzles[i] / taken(i);
                held[at[i]] = true;
            }
            oilMass += nozzles[i] * model.molecularWeight(i);
            solventMass += solvent[i] * model.molecularWeight(i);
        }
        for (int i = 0; i < m; i++) if (world.partsHeld(i, held)) held[i] = true;
        var products = new ArrayList<SplitTable.Product>();
        double[][] rows = new double[solved.products().size()][];
        for (int k = 0; k < rows.length; k++) {
            rows[k] = solved.products().get(k).recovery();
            // An amine too little to stand on the trays leaves where the others do.
            for (int i = 0; i < m; i++) if (world.amine(i) && !held[i]) rows[k][i] = k == bottoms ? 1 : 0;
            for (int i = 0; i < m; i++) if (oilShare[i] > 0) rows[k][i] = (k == bottoms ? oilShare[i] : 0) + (1 - oilShare[i]) * rows[k][i];
        }
        SplitTable.close(rows);
        var bonds = world.bonds();
        int[] ions = trays.ions(), bond = bonds.stream().mapToInt(b -> bond(b, at)).toArray();
        double[][] bound = new double[rows.length][bonds.size()], ionised = new double[rows.length][world.ions().length], leaving = new double[rows.length][world.ions().length];
        for (int k = 0; k < rows.length; k++) {
            var p = solved.products().get(k);
            products.add(new SplitTable.Product(p.port(), p.index(), rows[k], p.temperature(), p.pressure()));
            double[] whole = new double[apparent.length];
            for (int i = 0; i < whole.length; i++) whole[i] = rows[k][at[i]] * taken(i);
            if (p.port() == Port.OFF_GAS) {
                offGas = p.temperature();
                salt = trays.salt(whole, p.pressure());
                continue;
            }
            double[] liquid = new double[apparent.length];
            for (int i = 0; i < liquid.length; i++) liquid[i] = Math.max(0, whole[i] - (k == bottoms ? nozzles[i] : 0));
            // The strong ions do not distil: they stand in the bottoms.
            double acid = k == bottoms ? anion : 0, caustic = k == bottoms ? cation : 0;
            var homes = trays.homes(model, liquid, acid, caustic, p.temperature(), p.pressure());
            if (homes == null) {
                homes = new WaterTrays.Homes(arrived, new double[ions.length]);
                unsettled.add(p.port().name().toLowerCase(Locale.ROOT).replace('_', ' '));
            }
            // Of all the product's gas, its oil's included.
            for (int b = 0; b < bond.length; b++) if (bond[b] >= 0) bound[k][b] = share(homes.bound()[bond[b]], trays.bonds().get(bond[b]).gas(), liquid, whole);
            double[] ion = homes.ionised().clone();
            for (int i = 0; i < ion.length; i++) ion[i] = share(ion[i], ions[i], liquid, whole);
            ionised[k] = ions(ion, world, at);
            leaving[k] = ions(trays.dissolved(model, trays.network(liquid, p.temperature(), trays.strong(acid, caustic, liquid), arrived), p.temperature(), p.pressure()), world, at);
        }
        var record = new SplitTable.Solvent(world, bound, ionised, arriving(kelvin, world, at), leaving, strong, oilMass / solventMass, false, boiling, false, null);
        return new SplitTable(solved.axis(), products, solved.reboilerPerFeed() * Arrays.stream(flows).sum() / rate, scaled(solved.pumparoundPerFeed(), Arrays.stream(flows).sum() / rate),
                solved.condenserPerFeed() * Arrays.stream(flows).sum() / rate, solved.reference(), held).withSolvent(record);
    }

    /** Of the {@code whole} of a product's gas at {@code i}, what {@code share} of that in its {@code liquid} is. */
    private static double share(double share, int i, double[] liquid, double[] whole) {
        return whole[i] > 0 ? Math.min(1, share * liquid[i] / whole[i]) : 0;
    }

    /** The model's bond that {@code other}, of the table's axis, is; -1 where the model's list lacks it. */
    private int bond(WaterTrays.Bond other, int[] at) {
        var own = trays.bonds();
        for (int b = 0; b < own.size(); b++) if (at[own.get(b).compound()] == other.compound()) return b;
        return -1;
    }

    /** The off gas where its salt falls out of it, or null. */
    SolventColumn.@Nullable Salting salting() {
        return offGas < salt ? new SolventColumn.Salting(offGas, salt) : null;
    }

    /** What a solve says of the products whose bound gas the law did not settle, or of an off gas that salts; null of neither. */
    @Nullable String notice() {
        if (offGas < salt) return String.format(Locale.ROOT, "Warning: the %s gas leaves at %.1f °C; under about %.0f °C its ammonia and hydrogen sulfide fall out of it as solid ammonium bisulfide; %s", gas == null ? "off" : "treated", offGas - 273.15, salt - 273.15,
                gas == null ? "set a warmer condenser" : "bring more solvent, or a warmer one");
        return unsettled.isEmpty() ? null : "Warning: the bound gas of the " + String.join(", ", unsettled) + " did not settle; it keeps the feed's share";
    }

    private static double[] scaled(double[] values, double by) {
        double[] out = values.clone();
        for (int i = 0; i < out.length; i++) out[i] *= by;
        return out;
    }

    /** A product's enthalpy, W, its liquid's volume, m³/s, and its state; null where its oil leaves at another temperature. */
    record Priced(double enthalpy, double liquidVolume, FluidThermodynamics.@Nullable State state) {
    }

    /**
     * Product {@code product} of moles {@code own}, mol/s on the model's list, as the phase the column gave it: the off gas a
     * vapour, every other a liquid at its bubble point, which a flash could call a little vapour; the bottoms' oil, an absorber's gas's
     * too, at the feed's temperature {@code feedKelvin}, which no tray changed.
     */
    Priced price(SplitTable.Product product, double[] own, double feedKelvin) {
        double[] none = new double[own.length];
        double t = product.temperature(), p = product.pressure();
        if (product.port() == Port.OFF_GAS) {
            var gas = model.state(t, p, own, none, none);
            return new Priced(gas.enthalpy(), 0, gas);
        }
        double[] liquid = own.clone(), round = new double[own.length];
        double carried = 0;
        if (product.port() == Port.BOTTOMS) for (int i = 0; i < own.length; i++) {
            round[i] = Math.min(own[i], nozzles[i]);
            liquid[i] = own[i] - round[i];
            carried += round[i];
        }
        var state = model.state(t, p, none, none, liquid);
        double enthalpy = state.enthalpy(), volume = FluidThermodynamics.liquidStreamVolume(state);
        if (carried > 0) {
            var beside = model.state(feedKelvin, p, none, round, none);
            enthalpy += beside.enthalpy();
            volume += FluidThermodynamics.liquidStreamVolume(beside);
        }
        return new Priced(enthalpy, volume, carried > 0 ? null : state);
    }
}
