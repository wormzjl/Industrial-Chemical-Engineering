package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.adsorption.Adsorbent;
import com.wormzjl.icheme.science.adsorption.CycleChart;
import com.wormzjl.icheme.science.adsorption.SwingBed;
import com.wormzjl.icheme.science.adsorption.SwingCycle;
import com.wormzjl.icheme.science.adsorption.SwingReadings;
import com.wormzjl.icheme.science.adsorption.SwingSequencer;
import com.wormzjl.icheme.science.adsorption.SwingSettings;
import com.wormzjl.icheme.science.adsorption.SwingSolid;
import com.wormzjl.icheme.science.adsorption.SwingSteady;
import com.wormzjl.icheme.science.equipment.AdsorberBeds;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.UnitDesign;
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
import com.wormzjl.icheme.science.fluid.network.NetworkReduction;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A pressure swing adsorber set on a sheet (batch 2026-12-25-pressure-swing-adsorption, S1): gas in, the gas its adsorbent holds
 * least out as the product, the rest as the tail gas at low pressure. It simulates the set the player made: the adsorbent, the
 * beds and the sequencer's settings are its door's, and the product is what the steady cycle of one bed gives
 * ({@link SwingSteady}). No purity, recovery or size is searched.
 *
 * <p>The bed's model runs on the feed's compounds that the adsorbent has data for. Every other compound leaves whole with the tail
 * gas, as do the feed's solids and contents. The tail is the feed less the product, by compound and in energy, so both close.
 *
 * <p>Settings ({@link Params}, SI): {@code adsorbent} an id of the adsorbent records (none refuses the unit); {@code beds} 2 to 4;
 * {@code diameter} m; {@code charge} the share of the full bed depth that is charged; {@code pressure_mode} and {@code pressure}
 * the product's ({@link #pressure}); {@code tail_pressure} Pa; {@code step_mode} what ends the adsorption step, {@code "time"} or
 * {@code "feed"}, with {@code adsorption_time} s or {@code feed_volumes} bed volumes; {@code purge} the purge ratio;
 * {@code equalizations}, by default the most the beds have.
 *
 * <p>A solve starts where the last one ended, in the run and from run to run ({@link Report.Bed}): in a loop only the first pass
 * runs a new bed to its steady cycle.
 */
public final class AdsorberUnit implements UnitModel {
    public static final String TYPE = "swing_adsorber", IN = "in", PRODUCT = "product", OFF_GAS = "off_gas";
    /** What a bed takes of the feed's pressure at most, Pa: the product leaves this far under the pressure the bed works at. */
    public static final double PRESSURE_DROP = 5e4;
    /** The gas's speed over a bed is best at most this share of the speed that lifts the pellets. */
    public static final double LIFTING_SHARE = .6;
    /** The settings' defaults: beds, bed diameter (m), tail pressure (Pa), adsorption time (s), feed a step (bed volumes), purge ratio. */
    public static final int BEDS = 2;
    public static final double DIAMETER = 1, TAIL_PRESSURE = 1.5e5, ADSORPTION_TIME = 150, STEP_VOLUMES = 1.4, PURGE = 1.2;
    /** The model bed's cells. */
    private static final int CELLS = 20;
    /** Gases without data over this share of the feed are named in a note. */
    private static final double NOT_HELD_SHARE = 1e-3;
    /** A product under this share of the feed is none. */
    private static final double NO_PRODUCT_SHARE = 1e-9;

    // ---- Readings ----
    /** The product's and the tail gas's temperature, K; the tail gas's pressure, Pa. */
    public static final String TEMPERATURE = "temperature", TAIL_TEMPERATURE = "tail_temperature", OFF_GAS_PRESSURE = "off_gas_pressure";
    /** The share of the product that is its largest compound; the share of the fed compound that leaves in it; the share of the feed that leaves as product. */
    public static final String PURITY = "purity", RECOVERY = "recovery", PRODUCT_SHARE = "product_share";
    /** A bed's whole cycle, s; the feed a bed takes in its adsorption step, bed volumes. */
    public static final String CYCLE_TIME = "cycle_time", FEED_VOLUMES = "feed_volumes";
    /** The gas's speed over a bed on feed and the speed that lifts the pellets, m/s; the drop over that bed, Pa; the bed's mean temperature, K. */
    public static final String GAS_SPEED = "gas_speed", LIFTING_SPEED = "lifting_speed", BED_DROP = "bed_drop", BED_TEMPERATURE = "bed_temperature";
    /** The cycles the solve took. */
    public static final String CYCLES = "cycles";
    /** The least diameter the constructor offers at which this feed stays under {@link #LIFTING_SHARE}, m; NaN where none does. Only a reading: the set keeps its door's. */
    public static final String LEAST_DIAMETER = "least_diameter";

    @Override public List<Port> ports(Params params) {
        return List.of(Port.in(IN), Port.out(PRODUCT), Port.out(OFF_GAS));
    }

    /** The product's pressure, Pa: the feed's less the drop, or the door's set. */
    public static double pressure(Params params, double feed) {
        return params.text("pressure_mode", "inlet").equals("set") ? params.number("pressure") : feed - PRESSURE_DROP;
    }

    /** The beds in the set. One bed cannot swing. */
    public static int beds(Params params) {
        double beds = params.number("beds", BEDS);
        if (beds != Math.rint(beds) || beds < 2 || beds > 4) throw new FlowsheetFailure("purifier.beds");
        return (int) beds;
    }

    /** Each bed's diameter, m. */
    public static double diameter(Params params) {
        double diameter = params.number("diameter", DIAMETER);
        if (!(diameter > 0)) throw new FlowsheetFailure("purifier.diameter");
        return diameter;
    }

    /** The number under {@code key}; one outside {@code least} to {@code most} refuses the unit with a key that names it. */
    private static double within(Params params, String key, double fallback, double least, double most) {
        double value = params.number(key, fallback);
        if (!(value >= least && value <= most)) throw new FlowsheetFailure("purifier." + key);
        return value;
    }

    /**
     * The set as its door has it.
     *
     * @param volumes the feed that ends an adsorption step, bed volumes; NaN where {@code seconds} end it
     */
    private record Setup(Adsorbent adsorbent, int beds, double diameter, double depth, double low, double seconds, double volumes, double purge, int equalizations) {
        /** {@code params}' set with a product at {@code pressure} Pa; a setting outside its limits refuses the unit. */
        static Setup of(Params params, FlowThermo thermo, double pressure) {
            var adsorbent = thermo.catalog().adsorbents().adsorbents().get(params.text("adsorbent", ""));
            if (adsorbent == null) throw new FlowsheetFailure("purifier.adsorbent");
            int beds = AdsorberUnit.beds(params);
            double diameter = AdsorberUnit.diameter(params), charge = within(params, "charge", 1, Double.MIN_VALUE, 1);
            double low = within(params, "tail_pressure", TAIL_PRESSURE, 5e3, pressure / 2);
            double seconds = Double.NaN, volumes = Double.NaN;
            switch (params.text("step_mode", "time")) {
                case "time" -> seconds = within(params, "adsorption_time", ADSORPTION_TIME, 10, 3600);
                case "feed" -> volumes = within(params, "feed_volumes", STEP_VOLUMES, .2, 20);
                default -> throw new FlowsheetFailure("unit.setting", "step_mode");
            }
            int most = CycleChart.mostEqualizations(beds);
            double equalizations = within(params, "equalizations", most, 0, most);
            if (equalizations != Math.rint(equalizations)) throw new FlowsheetFailure("purifier.equalizations");
            return new Setup(adsorbent, beds, diameter, charge * AdsorberBeds.depth(diameter), low, seconds, volumes, within(params, "purge", PURGE, 0, 3), (int) equalizations);
        }

        SwingSettings settings(double high, double bedVolume, SwingCycle.Feed feed) {
            double time = Double.isNaN(volumes) ? seconds : SwingSequencer.adsorptionSeconds(beds, equalizations, volumes, high, bedVolume, feed.flow(), feed.kelvin());
            try {
                return new SwingSettings(beds, equalizations, time, purge, high, low);
            } catch (IllegalArgumentException refused) {
                throw new FlowsheetFailure("purifier.settings");
            }
        }
    }

    @Override public List<Calculation> calculations(WiredUnit u) {
        // Where the last solve left the bed: a pass's before this one, and before the first pass the last run's.
        var kept = new Report.Bed[]{u.last() == null ? null : u.last().bed()};
        return List.of(u.calculation(List.of(u.wire(IN)), List.of(u.out(PRODUCT), u.out(OFF_GAS)), (board, report) -> {
            var in = board.stream(u.wire(IN));
            if (in.empty()) {
                u.write(board, report, PRODUCT, in);
                u.write(board, report, OFF_GAS, in);
                return;
            }
            var thermo = u.thermo();
            double pressure = pressure(u.params(), in.pressure()), high = pressure + PRESSURE_DROP;
            if (!(pressure > 0)) throw new FlowsheetFailure("unit.pressure");
            var setup = Setup.of(u.params(), thermo, pressure);
            if (in.pressure() < pressure + PRESSURE_DROP * (1 - 1e-9)) report.note(Note.warning(u.id(), "purifier.pressure"));
            double vent = Math.min(setup.low(), in.pressure());
            report.reading(OFF_GAS_PRESSURE, vent);

            var fed = in.amountsView();
            int[] held = held(fed, thermo.axis(), setup.adsorbent());
            double flow = Arrays.stream(held).mapToDouble(c -> fed[c]).sum();
            if (in.total() - flow > NOT_HELD_SHARE * in.total()) report.note(Note.warning(u.id(), "purifier.not_held"));
            var cycle = held.length == 0 ? null : cycle(u, report, setup, in, high, held, flow, kept);
            double[] product = new double[fed.length], tail = in.amounts();
            double made = 0;
            if (cycle != null && !Double.isNaN(cycle.productKelvin())) {
                double scale = flow / Arrays.stream(cycle.fed()).sum();
                for (int i = 0; i < held.length; i++) {
                    int c = held[i];
                    tail[c] = fed[c] - Math.clamp(cycle.product()[i] * scale, 0, fed[c]);
                    product[c] = fed[c] - tail[c]; // so the two add up to the feed to the bit
                    made += product[c];
                }
            }
            if (!(made > NO_PRODUCT_SHARE * in.total())) {
                report.note(Note.warning(u.id(), "purifier.no_product"));
                var off = thermo.atEnthalpy(vent, in.enthalpy(), fed, in.temperature(), in.solids(), in.tags());
                report.reading(PRODUCT_SHARE, 0);
                report.reading(TAIL_TEMPERATURE, off.temperature());
                u.write(board, report, PRODUCT, FlowStream.empty(fed.length));
                u.write(board, report, OFF_GAS, off);
                return;
            }
            var gas = thermo.atTemperature(cycle.productKelvin(), pressure, product, SolidInventory.EMPTY, SheetTags.share(thermo, in.tags(), 0));
            var off = thermo.atEnthalpy(vent, in.enthalpy() - gas.enthalpy(), tail, Double.isNaN(cycle.tailKelvin()) ? in.temperature() : cycle.tailKelvin(), in.solids(), in.tags());
            int light = 0;
            for (int c = 1; c < product.length; c++) if (product[c] > product[light]) light = c;
            report.reading(TEMPERATURE, gas.temperature());
            report.reading(TAIL_TEMPERATURE, off.temperature());
            report.reading(PURITY, product[light] / made);
            report.reading(RECOVERY, product[light] / fed[light]);
            report.reading(PRODUCT_SHARE, made / in.total());
            u.write(board, report, PRODUCT, gas);
            u.write(board, report, OFF_GAS, off);
        }));
    }

    /** The compounds of the feed that {@code adsorbent} has data for, by their places on the sheet's axis. */
    private static int[] held(double[] fed, List<String> axis, Adsorbent adsorbent) {
        var held = new ArrayList<Integer>();
        for (int c = 0; c < fed.length; c++) if (fed[c] > 0 && adsorbent.gases().containsKey(axis.get(c))) held.add(c);
        return held.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * The set's steady cycle on the feed's compounds {@code held}, {@code flow} mol/s together, whose temperature is the feed's at
     * the pressure the beds work at. Reads the bed on {@code report} and leaves its state there and in {@code kept}.
     */
    private static SwingCycle.Result cycle(WiredUnit u, Report report, Setup setup, FlowStream in, double high, int[] held, double flow, Report.@Nullable Bed[] kept) {
        var thermo = u.thermo();
        var model = thermo.model();
        var gas = Math.abs(in.pressure() - high) <= 1e-9 * high ? in : thermo.atEnthalpy(high, in.enthalpy(), in.amountsView(), in.temperature(), in.solids());
        double kelvin = gas.temperature();
        int n = held.length;
        var compounds = new ArrayList<String>();
        double[] shares = new double[n], capacity = new double[n], molarMass = new double[n], viscosity = new double[n];
        // One viscosity for every compound, the whole feed's: only the drop and the lifting speed read it.
        Arrays.fill(viscosity, NetworkReduction.viscosity(model, gas.state(), new MixtureViscosity.Workspace(), model.defaultParticles()));
        for (int i = 0; i < n; i++) {
            String id = thermo.axis().get(held[i]);
            compounds.add(id);
            shares[i] = in.amountsView()[held[i]] / flow;
            capacity[i] = model.hydrocarbon.evaluator().idealGas(model.hydrocarbon.species().indexOf(id)).heatCapacity(kelvin);
            molarMass[i] = thermo.molarMass(held[i]);
        }
        var solid = SwingSolid.of(setup.adsorbent(), compounds);
        var bed = new SwingBed(setup.diameter(), setup.depth(), CELLS, solid, capacity);
        var feed = new SwingCycle.Feed(flow, shares, kelvin);
        var settings = setup.settings(high, bed.volume(), feed);
        String key = setup.adsorbent().id() + " " + setup.adsorbent().revision() + " " + compounds + " " + setup.diameter() + " " + setup.depth() + " " + CELLS;
        double[] clean = new double[n];
        clean[solid.light(shares, high, kelvin, settings.adsorptionSeconds())] = 1;

        var from = kept[0] != null && kept[0].key().equals(key) ? kept[0] : null;
        kept[0] = null; // a solve that ends in a refusal leaves no state
        var solver = new SwingCycle(n);
        SwingSteady.Outcome outcome = null;
        if (from != null) {
            bed.restore(from.pressure(), from.g(), from.q(), from.kelvin());
            try {
                outcome = SwingSteady.solve(solver, bed, settings, feed, from.eq().length == settings.equalizations() ? from.eq() : null, thermo.checkpoint());
            } catch (SwingBed.StepRefused startsClean) {
                // The state it left does not carry these settings: a new bed may.
            }
        }
        if (outcome == null) {
            bed.fill(clean, settings.low(), kelvin);
            try {
                outcome = SwingSteady.solve(solver, bed, settings, feed, null, thermo.checkpoint());
            } catch (SwingBed.StepRefused refused) {
                throw new FlowsheetFailure("purifier.step");
            }
        }
        var result = outcome.result();
        double[] g = new double[CELLS * n], q = new double[CELLS * n], profile = new double[CELLS];
        bed.state(g, q, profile);
        kept[0] = new Report.Bed(key, bed.pressure(), g, q, profile, result.eq());
        report.bed(kept[0]);

        if (!outcome.settled()) report.note(Note.warning(u.id(), "purifier.unsettled"));
        var read = SwingReadings.of(bed, solid, settings, feed, result, 0, molarMass, viscosity);
        report.reading(CYCLE_TIME, result.cycleSeconds());
        report.reading(FEED_VOLUMES, read.volumes());
        report.reading(GAS_SPEED, read.speed());
        report.reading(LIFTING_SPEED, read.lift());
        report.reading(BED_DROP, read.drop());
        report.reading(BED_TEMPERATURE, result.bedKelvin());
        report.reading(CYCLES, outcome.cycles());
        report.reading(LEAST_DIAMETER, UnitDesign.of(EquipmentShape.Kind.ADSORBER).sizes().stream().mapToDouble(Double::doubleValue)
                .filter(d -> read.speed() * (setup.diameter() / d) * (setup.diameter() / d) <= LIFTING_SHARE * read.lift()).min().orElse(Double.NaN));
        return result;
    }
}
