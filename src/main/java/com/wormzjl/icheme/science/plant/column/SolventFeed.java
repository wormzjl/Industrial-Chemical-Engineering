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
 * The feed of a column in amine or sour water service as its solve reads it, and that solve's products on the network's basis (package C6 of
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
 * <p><b>Sour water.</b> Its ions are its gases before they reach this class ({@link SourWaterService#freed}); what the bottoms hold is ionised
 * again by the network's law, and the table keeps those shares.</p>
 */
final class SolventFeed {
    /** A compound's least share of the feed's moles, outside its oil, that stands on the column's axis: below it takes a neighbour's row, as {@link DriftBands#NEW_COMPONENT} allows. */
    private static final double LEAST = DriftBands.NEW_COMPONENT;

    private final FluidThermodynamics model;
    private final AqueousService service;
    /** What the trays solve with. Its strong ions stand in all the water that leaves the sump, live steam's with it. */
    private V3Chemistry chemistry;
    /** The strong ions are per the service's basis in the feed: a mole of amine, or a kg of a sour water. */
    private final double pressure, rate, strongAnion, strongCation;
    /** The shares of the feed's two gases that arrived bound: what a liquid keeps where the law does not settle. */
    private final double[] arrived;
    /** The off gas's temperature, K, and the one under which its salt falls out of it ({@link AqueousService#salt}). */
    private double offGas = Double.NaN, salt = Double.NaN;
    /** The products that kept them. */
    private final List<String> unsettled = new ArrayList<>();
    /** On the model's list, mol/s: the feed's apparent moles, its oil, the rest, and the oil of both streams, which goes round the trays. */
    private final double[] apparent, oil, solvent, nozzles;
    /** Live steam into the sump of a sour water column, mol/s of water, its temperature, K, and its enthalpy, W, on the network's basis: 0 without. */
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
     * @param service the feed's amine, or sour water, on {@code model}'s list
     * @param feed    mol/s on {@code model}'s list, as the network carries it, a sour water's ions as their gases
     * @param anion   mol/s of a strong acid's anion in the feed, and {@code cation} of caustic's
     * @param kelvin  the network's temperature of the feed at {@code pressure} Pa, where its oil is read
     */
    SolventFeed(FluidThermodynamics model, String packageId, V3ColumnInput design, AqueousService service, double[] feed, double anion, double cation, double pressure, double kelvin, Runnable checkpoint) {
        this(model, packageId, design, service, feed, null, Double.NaN, Double.NaN, anion, cation, pressure, kelvin, checkpoint);
    }

    /** The same, of an absorber's solvent {@code feed} beside its {@code gas}, mol/s on {@code model}'s list at {@code gasPressure} Pa and {@code gasKelvin}. */
    SolventFeed(FluidThermodynamics model, String packageId, V3ColumnInput design, AqueousService service, double[] feed, double @Nullable [] gas, double gasPressure, double gasKelvin,
                double anion, double cation, double pressure, double kelvin, Runnable checkpoint) {
        this.model = model;
        this.gas = gas == null ? null : service.apparent(gas);
        double gasRate = gas == null ? 0 : Arrays.stream(gas).sum();
        this.design = design;
        this.pressure = pressure;
        List<String> axis = model.components();
        this.service = service;
        rate = Arrays.stream(feed).sum();
        apparent = service.apparent(feed);
        arrived = service.arrived(feed);
        double per = service.basis(feed);
        strongAnion = anion / per;
        strongCation = cation / per;
        chemistry = service.chemistry(strongAnion, strongCation);
        oil = oil(feed, apparent, kelvin, pressure, checkpoint);
        nozzles = oil.clone();
        if (gas != null) {
            double[] dropped = oil(gas, this.gas, gasKelvin, gasPressure, checkpoint);
            for (int i = 0; i < nozzles.length; i++) nozzles[i] += dropped[i];
        }
        solvent = new double[feed.length];
        var ids = new ArrayList<String>();
        var places = new ArrayList<Integer>();
        boolean[] others = service.others(axis);
        for (int i = 0; i < feed.length; i++) {
            solvent[i] = Math.max(0, apparent[i] - oil[i]);
            if ((solvent[i] > LEAST * rate || this.gas != null && vapour(i) > LEAST * gasRate) && !others[i]) {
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
        for (int i = 0; i < out.length; i++) if (!service.solvent(i)) out[i] = Math.min(whole[i], Math.max(0, held[i]));
        return out;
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
        boolean[] amine = V3Chemistry.amines(model.components());
        double amines = 0;
        for (int i = 0; i < apparent.length; i++) if (amine[i]) amines += apparent[i];
        return foaming(packageId, dirt, FoamingLaw.stripper(amines / Arrays.stream(apparent).sum()));
    }

    /** What the solvent foams by, with {@code dirt}, kg/s, in a column of clean factor {@code clean}. */
    SolventFoaming foaming(String packageId, SolventFoaming.Dirt dirt, double clean) {
        double[] molar = model.molecularWeights(), weights = com.wormzjl.icheme.science.column.v3.V3Foaming.oilWeights(model.catalog(), packageId, model.components());
        double own = SolventFoaming.weighted(oil, weights, molar);
        return SolventFoaming.of(SolventFoaming.mass(apparent, molar), own, Math.max(0, SolventFoaming.weighted(nozzles, weights, molar) - own), dirt, clean);
    }

    /** What the column takes of the compound at {@code i}, mol/s: the feed's, and an absorber's gas's or the live steam's water. */
    private double taken(int i) {
        if (steam > 0 && i == service.follows()) return apparent[i] + steam;
        return gas == null ? apparent[i] : apparent[i] + gas[i];
    }

    /** The temperature of a sump that live steam and {@code duty} J per mole of feed do not boil: the feed's, {@code t} K at {@code h}, by {@code slope} J/(mol K). */
    double warmed(double boiling, double h, double duty, double t, double slope) {
        return t + Math.max(0, Math.min(boiling, ((h + duty) * rate + steamEnthalpy) / (rate + steam)) - h) / slope;
    }

    /** Live steam into the sump: {@code rate} mol/s of water at {@code kelvin}, which bring {@code watts}. */
    void steam(double rate, double kelvin, double watts) {
        steam = rate;
        steamKelvin = kelvin;
        steamEnthalpy = watts;
        double[] water = apparent.clone();
        water[service.follows()] += rate;
        double thinner = service.basis(apparent) / service.basis(water);
        chemistry = service.chemistry(strongAnion * thinner, strongCation * thinner);
    }

    V3Chemistry chemistry() {
        return chemistry;
    }

    /** Mol of a strong acid's anion per the service's basis. */
    double strongAnion() {
        return strongAnion;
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
        return model.state(kelvin, pressure, vapour, oil, service.network(liquid, kelvin, strongAnion, arrived)).enthalpy() / rate;
    }

    /** The ions as the table of a column that does not boil keeps them, the feed at {@code kelvin}: its bottoms hold what came. Null for a service whose gases are no ions. */
    SplitTable.Solvent.@Nullable Ions ions(double kelvin, int[] at) {
        if (!service.ionises()) return null;
        double[] arriving = SourWaterService.dissolved(model, solvent, kelvin, pressure);
        var each = new ArrayList<SplitTable.Solvent.Ions.Ion>();
        for (int i : ionising()) each.add(new SplitTable.Solvent.Ions.Ion(at[i], 0, arriving[i], arriving[i]));
        return new SplitTable.Solvent.Ions(strongCation, each);
    }

    /**
     * The same of a solved column, whose {@code bottoms} keep {@code liquid}, mol/s on the model's list, which {@code at} maps onto the table's
     * {@code axis}. They ionise by the law of a model whose list that is: it names a strong acid the column's own may lack.
     */
    private SplitTable.Solvent.@Nullable Ions ions(double kelvin, List<String> axis, int[] at, double[] liquid, SplitTable.Product bottoms) {
        if (!service.ionises()) return null;
        var reader = axis.equals(model.components()) ? model : model.whole();
        double[] whole = new double[axis.size()];
        for (int i = 0; i < at.length; i++) whole[at[i]] = liquid[i];
        double per = service.basis(apparent);
        double[] share = SourWaterService.ionised(reader, whole, strongAnion * per, strongCation * per, bottoms.temperature(), bottoms.pressure()),
                arriving = SourWaterService.dissolved(model, solvent, kelvin, pressure), leaving = SourWaterService.dissolved(model, liquid, bottoms.temperature(), bottoms.pressure());
        var each = new ArrayList<SplitTable.Solvent.Ions.Ion>();
        for (int i : ionising()) each.add(new SplitTable.Solvent.Ions.Ion(at[i], share[at[i]], arriving[i], leaving[i]));
        return new SplitTable.Solvent.Ions(strongCation, each);
    }

    /** The compounds of the model's list a weak acid's or base's record ionises. */
    private int[] ionising() {
        var plan = model.tagModel().aqueous();
        return plan == null ? new int[0] : Arrays.stream(plan.tagged()).filter(m -> !plan.strong(m)).map(plan::compound).toArray();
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
        var world = service.on(solved.axis());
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
        boolean[] others = world.others(solved.axis());
        for (int i = 0; i < m; i++) if (world.partsHeld(i, held) || others[i]) held[i] = true;
        var products = new ArrayList<SplitTable.Product>();
        double[][] rows = new double[solved.products().size()][];
        for (int k = 0; k < rows.length; k++) {
            rows[k] = solved.products().get(k).recovery();
            for (int i = 0; i < m; i++) if (others[i]) rows[k][i] = rows[k][world.follows()];
            for (int i = 0; i < m; i++) if (oilShare[i] > 0) rows[k][i] = (k == bottoms ? oilShare[i] : 0) + (1 - oilShare[i]) * rows[k][i];
        }
        SplitTable.close(rows);
        double[] carbon = new double[rows.length], sulfur = new double[rows.length];
        SplitTable.Solvent.Ions ions = null;
        int c = solved.axis().indexOf(SolventService.CARBON_DIOXIDE), s = solved.axis().indexOf(SolventService.HYDROGEN_SULFIDE);
        // The strong ions do not distil: they stand in the bottoms.
        for (int k = 0; k < rows.length; k++) {
            var p = solved.products().get(k);
            products.add(new SplitTable.Product(p.port(), p.index(), rows[k], p.temperature(), p.pressure()));
            if (p.port() == Port.OFF_GAS) {
                double[] gas = new double[m];
                for (int i = 0; i < at.length; i++) gas[at[i]] = rows[k][at[i]] * taken(i);
                offGas = p.temperature();
                salt = service.salt(solved.axis(), gas, p.pressure());
                continue;
            }
            double[] liquid = new double[apparent.length];
            for (int i = 0; i < liquid.length; i++) liquid[i] = Math.max(0, rows[k][at[i]] * taken(i) - (k == bottoms ? nozzles[i] : 0));
            double per = service.basis(liquid), anion = k == bottoms && per > 0 ? strongAnion * service.basis(apparent) / per : 0;
            if (k == bottoms) ions = ions(kelvin, solved.axis(), at, liquid, p);
            double[] share = service.shares(liquid, p.temperature(), anion);
            if (share == null) {
                share = arrived;
                unsettled.add(p.port().name().toLowerCase(Locale.ROOT).replace('_', ' '));
            }
            // Of all the product's gas, its oil's included.
            for (int i = 0; i < at.length; i++) {
                double whole = rows[k][at[i]] * taken(i);
                if (!(whole > 0)) continue;
                if (at[i] == c) carbon[k] = share[0] * liquid[i] / whole;
                if (at[i] == s) sulfur[k] = share[1] * liquid[i] / whole;
            }
        }
        var record = new SplitTable.Solvent(world, carbon, sulfur, oilMass / solventMass, strongAnion, false, boiling, false, null, ions);
        return new SplitTable(solved.axis(), products, solved.reboilerPerFeed() * Arrays.stream(flows).sum() / rate, scaled(solved.pumparoundPerFeed(), Arrays.stream(flows).sum() / rate),
                solved.condenserPerFeed() * Arrays.stream(flows).sum() / rate, solved.reference(), held).withSolvent(record);
    }

    /** The off gas where its salt falls out of it, or null. */
    SolventColumn.@Nullable Salting salting() {
        return offGas < salt ? new SolventColumn.Salting(offGas, salt) : null;
    }

    /** What a solve says of the products whose bound gas the law did not settle, or of an off gas that salts; null of neither. */
    @Nullable String notice() {
        if (offGas < salt) return String.format(Locale.ROOT, "Warning: the off gas leaves at %.1f °C; under about %.0f °C its ammonia and hydrogen sulfide fall out of it as solid ammonium bisulfide; set a warmer condenser", offGas - 273.15, salt - 273.15);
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
