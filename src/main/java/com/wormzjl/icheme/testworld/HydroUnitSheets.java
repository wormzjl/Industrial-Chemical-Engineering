package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * The process simulator's sheets of the reaction test world's units (batch 2026-12-23-test-world-hydroprocessing, P2), written from
 * {@code HYDROPROCESSING_SHEETS.md}: one method a unit, its tags, streams and set points in the unit's own class ({@link HydroUnit}).
 * The feeds are data: nothing reads the column test world.
 *
 * <p>Every stream the solver may tear a recycle at carries a first estimate that holds the loop's whole gas ({@code FlowGraph} picks
 * the tear by the units' order). A loop that starts empty gains only its purge each pass, and its splitter, set to a flow, has too
 * little to pass on.
 */
public final class HydroUnitSheets {
    private HydroUnitSheets() {}

    /** An oil as its unit's generator holds it: K, and mol/s by component. Its sulfur and nitrogen are its cuts' default contents ({@link #CONTENTS}). */
    public record Oil(double temperature, Map<String, Double> amounts) {
        public Oil {
            amounts = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(amounts));
        }

        /** This oil at {@code share} of its flow. */
        public Oil times(double share) {
            var out = new LinkedHashMap<String, Double>();
            amounts.forEach((id, n) -> out.put(id, share * n));
            return new Oil(temperature, out);
        }
    }

    /**
     * The crude unit's diesel, 22.7 kg/s: the stream DIESEL of the column test world's sized sheet ({@link CrudeUnitPlant#sized}) on
     * main 0.44.8, 2026-12-23. With its cuts' default contents it holds 3,683 ppm sulfur and 62.7 ppm nitrogen, as that stream does.
     */
    public static final Oil DIESEL = new Oil(503.8, inOrder(
            Map.entry("Methane", 0.002261925428963256),
            Map.entry("Ethane", 0.009859474102427617),
            Map.entry("Propane", 0.044081606389197184),
            Map.entry("Isobutane", 0.03262433817819605),
            Map.entry("N-butane", 0.08243666401889199),
            Map.entry("Isopentane", 0.09437493212869459),
            Map.entry("N-pentane", 0.13328929620086893),
            Map.entry("crude_pc01", 0.6155998091016112),
            Map.entry("crude_pc02", 2.740711834768133),
            Map.entry("crude_pc03", 8.579366017476907),
            Map.entry("crude_pc04", 68.86728028767594),
            Map.entry("crude_pc05", 51.14824586508984),
            Map.entry("crude_pc06", 0.005924949623345123)));

    /**
     * The crude unit's atmospheric residue, 95.9 kg/s, as {@link #DIESEL} is its diesel. U-400 takes the third of it that the column test
     * world's vacuum unit does not ({@link HydroResidueUnit#FEED_SHARE}).
     */
    public static final Oil RESIDUE = new Oil(473.15, inOrder(
            Map.entry("Propane", 8.967608980463106e-09),
            Map.entry("Isobutane", 1.763143440474363e-08),
            Map.entry("N-butane", 6.307871659761226e-08),
            Map.entry("Isopentane", 1.9730978432229272e-07),
            Map.entry("N-pentane", 3.400715622195427e-07),
            Map.entry("crude_pc01", 4.2475444825525355e-06),
            Map.entry("crude_pc02", 0.00013678552989029348),
            Map.entry("crude_pc03", 0.0026567261297843),
            Map.entry("crude_pc04", 0.057525277759027785),
            Map.entry("crude_pc05", 1.317796111151767),
            Map.entry("crude_pc06", 42.61303467473884),
            Map.entry("crude_pc07", 56.34406862285229),
            Map.entry("crude_pc08", 50.996797845281534),
            Map.entry("crude_pc09", 39.58886821824636),
            Map.entry("crude_pc10", 20.963195892552566),
            Map.entry("crude_pc11", 10.203146953245707),
            Map.entry("crude_pc12", 5.730042221556173)));

    /** The vacuum unit's two gas oils together, 26.4 kg/s, at the temperature their mix leaves at: the streams LVGO and HVGO of {@link VacuumUnitPlant#sized}'s sheet. */
    public static final Oil GAS_OIL = new Oil(528.15, inOrder(
            Map.entry("Propane", 3.643658814108769e-12),
            Map.entry("Isobutane", 1.0459223860052283e-11),
            Map.entry("N-butane", 4.280406753043245e-11),
            Map.entry("Isopentane", 1.9817740594819034e-10),
            Map.entry("N-pentane", 3.7390423463151173e-10),
            Map.entry("crude_pc01", 6.676828367142987e-09),
            Map.entry("crude_pc02", 4.874098272144416e-07),
            Map.entry("crude_pc03", 2.237667901495083e-05),
            Map.entry("crude_pc04", 0.0013239060060483113),
            Map.entry("crude_pc05", 0.12049586427104995),
            Map.entry("crude_pc06", 20.68598178311057),
            Map.entry("crude_pc07", 37.372406539520995),
            Map.entry("crude_pc08", 29.73193639235294),
            Map.entry("crude_pc09", 0.17717662023795744),
            Map.entry("crude_pc10", 2.048516167062417e-06)));

    @SafeVarargs
    static Map<String, Double> inOrder(Map.Entry<String, Double>... entries) {
        var out = new LinkedHashMap<String, Double>();
        for (var entry : entries) out.put(entry.getKey(), entry.getValue());
        return out;
    }

    /** The contents of an oil: each cut's default ones, no factor and no target. */
    private static final Flowsheet.Crude CONTENTS = new Flowsheet.Crude("crude unit product", Map.of());

    /**
     * U-300 on {@code oil}, its catalyst {@code hours} process hours old, with {@code makeup} mol/s of make-up hydrogen. The diesel goes through the charge pump, the
     * feed-effluent exchanger and the fired heater to the reactor. The effluent heats the feed, the hydrogen and the stripper's
     * feed, takes its wash water and is cooled into the cold high-pressure separator; its gas goes back through the absorber
     * and the compressor with the make-up, less the purge; its oil through the low-pressure drum to the steam stripper.
     */
    public static Flowsheet diesel(MaterialCatalog catalog, Oil oil, double hours, double makeup) {
        var s = new Sheet();
        s.feed(HydroUnit.FEED, HydroUnit.CHARGE_PUMP, "in", new Flowsheet.Feed(oil.temperature(), HydroUnit.FEED_PRESSURE, oil.amounts(), List.of(), new JsonObject(), CONTENTS));
        charge(s);
        s.unit(HydroUnit.FEED_EXCHANGER, "exchanger", 140, 60, exchanger(HydroUnit.FEED_PREHEAT, .5e5, 1e5));
        s.unit(HydroUnit.REACTOR, TrickleBedUnit.TYPE, 350, 40, reactor(hours));
        s.stream("feed 1", HydroUnit.CHARGE_PUMP, "out", HydroUnit.FEED_EXCHANGER, "tube_a");
        s.stream("feed 2", HydroUnit.FEED_EXCHANGER, "tube_b", HydroUnit.HEATER, "a");
        s.stream(HydroUnit.CHARGE, HydroUnit.HEATER, "b", HydroUnit.REACTOR, TrickleBedUnit.FEED);

        s.unit(HydroUnit.HYDROGEN_EXCHANGER, "exchanger", 240, 170, exchanger(HydroUnit.HYDROGEN_PREHEAT, .5e5, .5e5));
        s.unit(HydroUnit.STRIPPER_EXCHANGER, "exchanger", 140, 290, exchanger(HydroUnit.STRIPPER_PREHEAT, .5e5, .3e5));
        s.unit(HydroUnit.WASH_MIXER, "mixer", 240, 300, "{\"inlets\":2}");
        s.unit(HydroUnit.EFFLUENT_COOLER, "cooler", 310, 290, "{\"temperature\":" + HydroUnit.SEPARATOR_TEMPERATURE + ",\"drop\":0.5e5}");
        s.unit(HydroUnit.HP_SEPARATOR, "drum", 410, 280, "{\"pressure_mode\":\"set\",\"pressure\":" + HydroUnit.SEPARATOR_PRESSURE + "}");
        s.stream(HydroUnit.EFFLUENT, HydroUnit.REACTOR, TrickleBedUnit.EFFLUENT, HydroUnit.FEED_EXCHANGER, "shell_a");
        s.stream("effluent 2", HydroUnit.FEED_EXCHANGER, "shell_b", HydroUnit.HYDROGEN_EXCHANGER, "shell_a");
        s.guess("effluent 3", HydroUnit.HYDROGEN_EXCHANGER, "shell_b", HydroUnit.STRIPPER_EXCHANGER, "shell_a", effluent(oil, 0));
        s.guess("effluent 4", HydroUnit.STRIPPER_EXCHANGER, "shell_b", HydroUnit.WASH_MIXER, "in/1", effluent(oil, 0));
        washed(s, HydroUnit.WASH_WATER, HydroUnit.WASH_PUMP, 170, 390, HydroUnit.WASH_PRESSURE, HydroUnit.WASHED, HydroUnit.WASH_MIXER, HydroUnit.WASH_FLOW);
        s.guess("effluent 5", HydroUnit.WASH_MIXER, "out", HydroUnit.EFFLUENT_COOLER, "a", effluent(oil, HydroUnit.WASH_FLOW));
        s.guess("effluent 6", HydroUnit.EFFLUENT_COOLER, "b", HydroUnit.HP_SEPARATOR, "in", effluent(oil, HydroUnit.WASH_FLOW));
        s.stream(HydroUnit.SOUR_WATER, HydroUnit.HP_SEPARATOR, "water", null, null);

        // The gas loop. The splitters are the sheet's: in the plant a flow valve takes the purge off the treated gas.
        s.unit(HydroUnit.COMPRESSOR, "compressor", 620, 120, outlet(HydroUnit.LOOP_PRESSURE));
        s.unit(HydroUnit.MAKEUP_MIXER, "mixer", 500, 40, "{\"inlets\":2}");
        s.unit(HydroUnit.QUENCH_SPLIT, "splitter", 430, 120, "{\"outlets\":[{\"id\":\"quench\",\"share\":" + HydroUnit.QUENCH_SHARE + "},{\"id\":\"top\"}]}");
        HydroUnit.ABSORBER.on(s, catalog, HydroUnit.HP_SEPARATOR, HydroUnit.SEPARATOR_TEMPERATURE, HydroUnit.SEPARATOR_PRESSURE, HydroUnit.PURGE_SPLIT, HydroUnit.RECYCLE_FLOW, inOrder(Map.entry("Hydrogen", 261.0), Map.entry("HydrogenSulfide", 1.5), Map.entry("CarbonMonoxide", .34)), 560, -160);
        s.stream(HydroUnit.RECYCLE, HydroUnit.PURGE_SPLIT, "out/recycle", HydroUnit.COMPRESSOR, "in");
        s.stream("recycle 2", HydroUnit.COMPRESSOR, "out", HydroUnit.MAKEUP_MIXER, "in/1");
        s.train(HydroUnit.TRAIN, HydrogenUnit.makeup(makeup), HydroUnit.MAKEUP_MIXER, "in/2", 200, -70);
        s.stream(HydroUnit.TREAT_GAS, HydroUnit.MAKEUP_MIXER, "out", HydroUnit.QUENCH_SPLIT, "in");
        s.stream(HydroUnit.QUENCH, HydroUnit.QUENCH_SPLIT, "out/quench", HydroUnit.REACTOR, TrickleBedUnit.QUENCH);
        s.stream("hydrogen 1", HydroUnit.QUENCH_SPLIT, "out/top", HydroUnit.HYDROGEN_EXCHANGER, "tube_a");
        s.stream(HydroUnit.HYDROGEN, HydroUnit.HYDROGEN_EXCHANGER, "tube_b", HydroUnit.REACTOR, TrickleBedUnit.HYDROGEN);

        s.unit(HydroUnit.LETDOWN, "valve", 500, 330, outlet(HydroUnit.FLASH_PRESSURE));
        s.unit(HydroUnit.LP_SEPARATOR, "drum", 580, 310, "{}");
        s.unit(HydroUnit.STRIPPER, "column", 700, 60, stripper());
        s.stream("separator oil", HydroUnit.HP_SEPARATOR, "oil", HydroUnit.LETDOWN, "a");
        s.stream("flashing oil", HydroUnit.LETDOWN, "b", HydroUnit.LP_SEPARATOR, "in");
        s.stream(HydroUnit.FLASH_GAS, HydroUnit.LP_SEPARATOR, "gas", null, null);
        s.stream(HydroUnit.FLASH_WATER, HydroUnit.LP_SEPARATOR, "water", null, null);
        s.stream("flashed oil", HydroUnit.LP_SEPARATOR, "oil", HydroUnit.STRIPPER_EXCHANGER, "tube_a");
        s.stream(HydroUnit.STRIPPER_FEED, HydroUnit.STRIPPER_EXCHANGER, "tube_b", HydroUnit.STRIPPER, ColumnUnit.FEED);
        s.stream(HydroUnit.OFF_GAS, HydroUnit.STRIPPER, ColumnUnit.OVERHEAD, null, null);
        s.stream(HydroUnit.NAPHTHA, HydroUnit.STRIPPER, ColumnUnit.DISTILLATE, null, null);
        s.stream(HydroUnit.STRIPPER_WATER, HydroUnit.STRIPPER, ColumnUnit.WATER, null, null);
        s.stream(HydroUnit.PRODUCT, HydroUnit.STRIPPER, ColumnUnit.BOTTOMS, null, null);
        return s.build(catalog, HydroCatalysts.library(HydroCatalysts.COMO), FlowsheetSolver.Settings.DEFAULT, LoopAbsorber.kept(HydroUnit.SIZED));
    }

    /** U-300's charge pump and heater alone on {@code oil}: what the heater fires while no hot effluent warms the feed. */
    public static Flowsheet dieselCharge(MaterialCatalog catalog, Oil oil) {
        var s = new Sheet();
        s.feed(HydroUnit.FEED, HydroUnit.CHARGE_PUMP, "in", new Flowsheet.Feed(oil.temperature(), HydroUnit.FEED_PRESSURE, oil.amounts(), List.of(), new JsonObject(), CONTENTS));
        charge(s);
        s.stream("feed 1", HydroUnit.CHARGE_PUMP, "out", HydroUnit.HEATER, "a");
        s.stream(HydroUnit.CHARGE, HydroUnit.HEATER, "b", null, null);
        return s.build(catalog, List.of());
    }

    private static void charge(Sheet s) {
        s.unit(HydroUnit.CHARGE_PUMP, "pump", 40, 60, outlet(HydroUnit.CHARGE_PRESSURE));
        s.unit(HydroUnit.HEATER, "fired_heater", 240, 40, "{\"coils\":\"series\",\"target\":\"outlet\",\"temperature\":" + HydroUnit.REACTOR_INLET
                + ",\"radiant_drop\":1e5,\"convection_drop\":0.5e5}");
    }

    /** The solver's settings where the reactors make light gas, which only a 1 % purge takes out: twice the passes, since it settles over many rounds of the loop. */
    static final FlowsheetSolver.Settings SLOW_LOOP = new FlowsheetSolver.Settings(FlowsheetSolver.Settings.DEFAULT.flowTolerance(), FlowsheetSolver.Settings.DEFAULT.temperatureTolerance(),
            2 * FlowsheetSolver.Settings.DEFAULT.maxPasses(), FlowsheetSolver.Settings.DEFAULT.lowestFactor(), FlowsheetSolver.Settings.DEFAULT.highestFactor());

    /** The reactor's first estimate of its effluent: the oil fed, the loop's hydrogen, the sulfide its sulfur makes and {@code water}. */
    private static Flowsheet.Feed effluent(Oil oil, double water) {
        var out = new LinkedHashMap<>(oil.amounts());
        out.merge("Hydrogen", 290.0, Double::sum);
        out.merge("HydrogenSulfide", 3.0, Double::sum);
        // It builds up over tens of passes: the purge takes 1 % of it a round.
        out.merge("CarbonMonoxide", .34, Double::sum);
        if (water > 0) out.merge("Water", water, Double::sum);
        return new Flowsheet.Feed(495, 4.9e6, out, List.of(), new JsonObject(), CONTENTS);
    }

    private static String reactor(double hours) {
        var zones = new StringBuilder();
        for (double height : HydroUnit.BEDS)
            zones.append(zones.isEmpty() ? "" : ",").append("{\"height\":").append(height).append(",\"catalyst\":\"").append(HydroCatalysts.COMO).append("\"}");
        return "{\"diameter\":" + HydroUnit.REACTOR_DIAMETER + ",\"pressure\":" + HydroUnit.REACTOR_PRESSURE + (hours > 0 ? ",\"age_hours\":" + hours : "") + ",\"zones\":[" + zones
                + "],\"quench\":[{\"on\":\"on\",\"flow\":" + HydroUnit.QUENCH_FLOW + ",\"capacity\":" + HydroUnit.QUENCH_CAPACITY + "}],\"thermowells\":[]}";
    }

    /** T-301's settings on the sheet, its diameter still to size. */
    static String stripper() {
        return "{\"assay\":\"\",\"stages\":" + HydroUnit.TRAYS + ",\"feed_stage\":" + HydroUnit.FEED_TRAY + ",\"top_pressure\":" + HydroUnit.STRIPPER_PRESSURE + ",\"stage_drop\":" + HydroUnit.TRAY_DROP
                + ",\"diameter\":1.5,\"condenser\":\"EXCHANGER\",\"condenser_temperature\":" + HydroUnit.CONDENSER_TEMPERATURE + ",\"reflux\":" + HydroUnit.REFLUX
                + ",\"reboiler_duty\":0,\"draws\":[],\"steam\":[{\"id\":\"1\",\"stage\":" + (HydroUnit.TRAYS + 1) + ",\"flow\":" + HydroUnit.STEAM_FLOW + ",\"temperature\":" + HydroUnit.STEAM_TEMPERATURE
                + "}],\"pumparounds\":[]}";
    }

    /**
     * U-400 on {@code oil}, its catalysts {@code hours} process hours old the oil at {@code inlet} K into the reactor, with {@code makeup} mol/s of make-up hydrogen. The residue
     * goes through the charge pump, the feed-effluent exchanger and the fired heater to the reactor. The effluent heats the
     * feed, part of it round the exchanger, then the hydrogen, and parts hot; the hot gas takes its wash water and is cooled
     * into the cold separator, whose gas goes back through the absorber and the compressor with the make-up, less the purge. Both oils are let down
     * apart and flashed together with steam.
     */
    public static Flowsheet residue(MaterialCatalog catalog, Oil oil, double hours, double inlet, double makeup) {
        var s = new Sheet();
        residueCharge(s, oil, inlet);
        s.stream("feed 1", HydroResidueUnit.CHARGE_PUMP, "out", HydroResidueUnit.FEED_EXCHANGER, "tube_a");
        s.stream("feed 2", HydroResidueUnit.FEED_EXCHANGER, "tube_b", HydroResidueUnit.HEATER, "a");
        s.stream(HydroResidueUnit.CHARGE, HydroResidueUnit.HEATER, "b", HydroResidueUnit.REACTOR, TrickleBedUnit.FEED);
        s.unit(HydroResidueUnit.REACTOR, TrickleBedUnit.TYPE, 400, 40, reactor(HydroResidueUnit.REACTOR_DIAMETER, HydroResidueUnit.REACTOR_PRESSURE, HydroResidueUnit.BEDS,
                HydroResidueUnit.QUENCH_FLOWS, HydroResidueUnit.QUENCH_CAPACITY, hours));
        s.unit(HydroResidueUnit.SECOND_REACTOR, TrickleBedUnit.TYPE, 500, 40, reactor(HydroResidueUnit.REACTOR_DIAMETER, HydroResidueUnit.SECOND_PRESSURE, HydroResidueUnit.SECOND_BEDS,
                HydroResidueUnit.SECOND_QUENCH_FLOWS, HydroResidueUnit.QUENCH_CAPACITY, hours));

        // The gas that goes round, near its rest: what the purge alone takes out builds up over tens of passes.
        var gas = HydroResidueUnit.LOOP_GAS;
        var hot = stream(oil, 665, HydroResidueUnit.SECOND_PRESSURE, gas, 0);
        var washed = new LinkedHashMap<>(gas);
        washed.put("Water", HydroResidueUnit.WASH_FLOW);
        s.unit(HydroResidueUnit.HYDROGEN_EXCHANGER, "exchanger", 240, 190, exchanger(HydroResidueUnit.HYDROGEN_PREHEAT, .5e5, .5e5));
        s.unit(HydroResidueUnit.HOT_SEPARATOR, "drum", 340, 200, drum(HydroResidueUnit.HOT_PRESSURE));
        // The hydrogen, which has the hotter set, meets the effluent first, then the oil.
        s.guess(HydroResidueUnit.BETWEEN, HydroResidueUnit.REACTOR, TrickleBedUnit.EFFLUENT, HydroResidueUnit.SECOND_REACTOR, TrickleBedUnit.FEED, stream(oil, 658, HydroResidueUnit.REACTOR_PRESSURE, gas, 0));
        s.guess(HydroResidueUnit.EFFLUENT, HydroResidueUnit.SECOND_REACTOR, TrickleBedUnit.EFFLUENT, HydroResidueUnit.HYDROGEN_EXCHANGER, "shell_a", hot);
        s.guess("effluent 2", HydroResidueUnit.HYDROGEN_EXCHANGER, "shell_b", HydroResidueUnit.BYPASS_SPLIT, "in", hot);
        bypassed(s, HydroResidueUnit.FEED_EXCHANGER, 140, 70, exchanger(HydroResidueUnit.FEED_PREHEAT, 1e5, 2e5), HydroResidueUnit.BYPASS_SPLIT, HydroResidueUnit.BYPASS_MIXER, HydroResidueUnit.BYPASS_SHARE,
                HydroResidueUnit.BYPASS, "effluent 3", "effluent 4");
        s.guess("effluent 5", HydroResidueUnit.BYPASS_MIXER, "out", HydroResidueUnit.HOT_SEPARATOR, "in", hot);
        s.unit(HydroResidueUnit.WASH_MIXER, "mixer", 430, 190, "{\"inlets\":2}");
        s.unit(HydroResidueUnit.GAS_COOLER, "cooler", 500, 180, cooler(HydroResidueUnit.COLD_TEMPERATURE, .5e5));
        s.unit(HydroResidueUnit.COLD_SEPARATOR, "drum", 590, 180, drum(HydroResidueUnit.COLD_PRESSURE));
        s.guess("hot gas 1", HydroResidueUnit.HOT_SEPARATOR, "gas", HydroResidueUnit.WASH_MIXER, "in/1", new Flowsheet.Feed(600, HydroResidueUnit.HOT_PRESSURE, gas, List.of()));
        s.stream(HydroResidueUnit.HOT_WATER, HydroResidueUnit.HOT_SEPARATOR, "water", null, null);
        washed(s, HydroResidueUnit.WASH_WATER, HydroResidueUnit.WASH_PUMP, 430, 110, HydroResidueUnit.HOT_PRESSURE, HydroResidueUnit.WASHED, HydroResidueUnit.WASH_MIXER, HydroResidueUnit.WASH_FLOW);
        s.guess("hot gas 2", HydroResidueUnit.WASH_MIXER, "out", HydroResidueUnit.GAS_COOLER, "a", new Flowsheet.Feed(480, HydroResidueUnit.HOT_PRESSURE, washed, List.of()));
        s.guess("hot gas 3", HydroResidueUnit.GAS_COOLER, "b", HydroResidueUnit.COLD_SEPARATOR, "in", new Flowsheet.Feed(HydroResidueUnit.COLD_TEMPERATURE, HydroResidueUnit.HOT_PRESSURE - .5e5, washed, List.of()));
        s.stream(HydroResidueUnit.SOUR_WATER, HydroResidueUnit.COLD_SEPARATOR, "water", null, null);

        // The gas loop. The splitters are the sheet's: in the plant a flow valve takes the purge off the treated gas.
        s.unit(HydroResidueUnit.COMPRESSOR, "compressor", 800, 60, outlet(HydroResidueUnit.LOOP_PRESSURE));
        s.unit(HydroResidueUnit.MAKEUP_MIXER, "mixer", 670, 0, "{\"inlets\":2}");
        s.unit(HydroResidueUnit.QUENCH_SPLIT, "splitter", 560, 60, "{\"mode\":\"flows\",\"outlets\":[{\"id\":\"quench1\",\"flow\":" + HydroResidueUnit.QUENCH_GAS + "},{\"id\":\"between\",\"flow\":"
                + HydroResidueUnit.INTERSTAGE_GAS + "},{\"id\":\"quench2\",\"flow\":" + HydroResidueUnit.SECOND_QUENCH_GAS + "},{\"id\":\"top\"}]}");
        HydroResidueUnit.ABSORBER.on(s, catalog, HydroResidueUnit.COLD_SEPARATOR, HydroResidueUnit.COLD_TEMPERATURE, HydroResidueUnit.COLD_PRESSURE, HydroResidueUnit.PURGE_SPLIT, HydroResidueUnit.RECYCLE_FLOW,
                gas, 740, -190);
        s.stream(HydroResidueUnit.RECYCLE, HydroResidueUnit.PURGE_SPLIT, "out/recycle", HydroResidueUnit.COMPRESSOR, "in");
        s.stream("recycle 2", HydroResidueUnit.COMPRESSOR, "out", HydroResidueUnit.MAKEUP_MIXER, "in/1");
        s.train(HydroResidueUnit.TRAIN, HydrogenUnit.makeup(makeup), HydroResidueUnit.MAKEUP_MIXER, "in/2", 250, -110);
        s.stream(HydroResidueUnit.TREAT_GAS, HydroResidueUnit.MAKEUP_MIXER, "out", HydroResidueUnit.QUENCH_SPLIT, "in");
        s.stream(HydroResidueUnit.QUENCH, HydroResidueUnit.QUENCH_SPLIT, "out/quench1", HydroResidueUnit.REACTOR, TrickleBedUnit.QUENCH);
        s.stream(HydroResidueUnit.INTERSTAGE, HydroResidueUnit.QUENCH_SPLIT, "out/between", HydroResidueUnit.SECOND_REACTOR, TrickleBedUnit.HYDROGEN);
        s.stream(HydroResidueUnit.QUENCH_2, HydroResidueUnit.QUENCH_SPLIT, "out/quench2", HydroResidueUnit.SECOND_REACTOR, TrickleBedUnit.QUENCH);
        s.stream("hydrogen 1", HydroResidueUnit.QUENCH_SPLIT, "out/top", HydroResidueUnit.HYDROGEN_EXCHANGER, "tube_a");
        s.stream(HydroResidueUnit.HYDROGEN, HydroResidueUnit.HYDROGEN_EXCHANGER, "tube_b", HydroResidueUnit.REACTOR, TrickleBedUnit.HYDROGEN);

        // The two oils' let-downs and the steam flash.
        s.unit(HydroResidueUnit.HOT_LETDOWN, "valve", 340, 310, outlet(HydroResidueUnit.FLASH_PRESSURE));
        s.unit(HydroResidueUnit.HOT_FLASH, "drum", 410, 300, "{}");
        s.unit(HydroResidueUnit.HOT_OIL_VALVE, "valve", 490, 360, outlet(HydroResidueUnit.STEAM_FLASH_PRESSURE));
        s.unit(HydroResidueUnit.COLD_LETDOWN, "valve", 590, 280, outlet(HydroResidueUnit.FLASH_PRESSURE));
        s.unit(HydroResidueUnit.COLD_FLASH, "drum", 660, 270, "{}");
        s.unit(HydroResidueUnit.COLD_OIL_VALVE, "valve", 660, 360, outlet(HydroResidueUnit.STEAM_FLASH_PRESSURE));
        s.unit(HydroResidueUnit.STEAM_MIXER, "mixer", 570, 400, "{\"inlets\":3}");
        s.unit(HydroResidueUnit.STEAM_FLASH, "drum", 650, 430, "{}");
        s.stream("hot oil 1", HydroResidueUnit.HOT_SEPARATOR, "oil", HydroResidueUnit.HOT_LETDOWN, "a");
        s.stream("hot oil 2", HydroResidueUnit.HOT_LETDOWN, "b", HydroResidueUnit.HOT_FLASH, "in");
        s.stream("hot oil 3", HydroResidueUnit.HOT_FLASH, "oil", HydroResidueUnit.HOT_OIL_VALVE, "a");
        s.stream(HydroResidueUnit.HOT_FLASH_WATER, HydroResidueUnit.HOT_FLASH, "water", null, null);
        s.stream("hot oil 4", HydroResidueUnit.HOT_OIL_VALVE, "b", HydroResidueUnit.STEAM_MIXER, "in/1");
        s.stream("cold oil 1", HydroResidueUnit.COLD_SEPARATOR, "oil", HydroResidueUnit.COLD_LETDOWN, "a");
        s.stream("cold oil 2", HydroResidueUnit.COLD_LETDOWN, "b", HydroResidueUnit.COLD_FLASH, "in");
        s.stream(HydroResidueUnit.FLASH_GAS, HydroResidueUnit.COLD_FLASH, "gas", null, null);
        s.stream(HydroResidueUnit.COLD_FLASH_WATER, HydroResidueUnit.COLD_FLASH, "water", null, null);
        s.stream("cold oil 3", HydroResidueUnit.COLD_FLASH, "oil", HydroResidueUnit.COLD_OIL_VALVE, "a");
        s.stream("cold oil 4", HydroResidueUnit.COLD_OIL_VALVE, "b", HydroResidueUnit.STEAM_MIXER, "in/3");
        s.feed(HydroResidueUnit.STEAM, HydroResidueUnit.STEAM_MIXER, "in/2", new Flowsheet.Feed(HydroResidueUnit.STEAM_TEMPERATURE, HydroResidueUnit.STEAM_FLASH_PRESSURE,
                Map.of("Water", HydroResidueUnit.STEAM_FLOW), List.of()));
        s.stream("flash feed", HydroResidueUnit.STEAM_MIXER, "out", HydroResidueUnit.STEAM_FLASH, "in");
        s.stream(HydroResidueUnit.STEAM_FLASH_WATER, HydroResidueUnit.STEAM_FLASH, "water", null, null);
        s.stream(HydroResidueUnit.FUEL_OIL, HydroResidueUnit.STEAM_FLASH, "oil", null, null);

        // What flashes off the hot oil and off the steam flash, condensed together.
        s.unit(HydroResidueUnit.FLASH_GAS_VALVE, "valve", 490, 300, outlet(HydroResidueUnit.STEAM_FLASH_PRESSURE));
        s.unit(HydroResidueUnit.OVERHEAD_MIXER, "mixer", 740, 380, "{\"inlets\":2}");
        s.unit(HydroResidueUnit.OVERHEAD_COOLER, "cooler", 800, 370, cooler(HydroResidueUnit.OVERHEAD_TEMPERATURE, .2e5));
        s.unit(HydroResidueUnit.OVERHEAD_DRUM, "drum", 890, 370, drum(HydroResidueUnit.OVERHEAD_PRESSURE));
        s.unit(HydroResidueUnit.DISTILLATE_PUMP, "pump", 890, 460, outlet(HydroResidueUnit.DISTILLATE_PRESSURE));
        s.stream("hot flash gas 1", HydroResidueUnit.HOT_FLASH, "gas", HydroResidueUnit.FLASH_GAS_VALVE, "a");
        s.stream("hot flash gas 2", HydroResidueUnit.FLASH_GAS_VALVE, "b", HydroResidueUnit.OVERHEAD_MIXER, "in/2");
        s.stream("steam flash vapour", HydroResidueUnit.STEAM_FLASH, "gas", HydroResidueUnit.OVERHEAD_MIXER, "in/1");
        s.stream("overhead 1", HydroResidueUnit.OVERHEAD_MIXER, "out", HydroResidueUnit.OVERHEAD_COOLER, "a");
        s.stream("overhead 2", HydroResidueUnit.OVERHEAD_COOLER, "b", HydroResidueUnit.OVERHEAD_DRUM, "in");
        s.stream(HydroResidueUnit.OFF_GAS, HydroResidueUnit.OVERHEAD_DRUM, "gas", null, null);
        s.unit(HydroResidueUnit.WATER_PUMP, "pump", 960, 440, outlet(HydroResidueUnit.OVERHEAD_WATER_PRESSURE));
        s.stream(HydroResidueUnit.WATER_SUCTION, HydroResidueUnit.OVERHEAD_DRUM, "water", HydroResidueUnit.WATER_PUMP, "in");
        s.stream(HydroResidueUnit.OVERHEAD_WATER, HydroResidueUnit.WATER_PUMP, "out", null, null);
        s.stream("distillate 1", HydroResidueUnit.OVERHEAD_DRUM, "oil", HydroResidueUnit.DISTILLATE_PUMP, "in");
        s.stream(HydroResidueUnit.DISTILLATE, HydroResidueUnit.DISTILLATE_PUMP, "out", null, null);
        return s.build(catalog, library(catalog, HydroResidueUnit.BEDS, HydroResidueUnit.SECOND_BEDS), SLOW_LOOP, HydroResidueUnit.kept());
    }

    /** U-400's charge pump and heater alone on {@code oil}: what the heater fires while no hot effluent warms the feed. */
    public static Flowsheet residueCharge(MaterialCatalog catalog, Oil oil) {
        var s = new Sheet();
        residueCharge(s, oil, HydroResidueUnit.REACTOR_INLET);
        s.stream("feed 1", HydroResidueUnit.CHARGE_PUMP, "out", HydroResidueUnit.HEATER, "a");
        s.stream(HydroResidueUnit.CHARGE, HydroResidueUnit.HEATER, "b", null, null);
        return s.build(catalog, List.of());
    }

    private static void residueCharge(Sheet s, Oil oil, double inlet) {
        s.feed(HydroResidueUnit.FEED, HydroResidueUnit.CHARGE_PUMP, "in", oil(oil, HydroResidueUnit.FEED_PRESSURE));
        s.unit(HydroResidueUnit.CHARGE_PUMP, "pump", 40, 70, outlet(HydroResidueUnit.CHARGE_PRESSURE));
        s.unit(HydroResidueUnit.HEATER, "fired_heater", 290, 40, heater(inlet, 2e5, 1e5));
    }

    /**
     * U-500 on {@code oil}, its catalysts {@code hours} process hours old, the oil at {@code inlet} K into R-501 R-502's hydrogen at {@code gasInlet} K, with {@code makeup} mol/s of make-up hydrogen. The treating stage is
     * U-300's with a bypass round its feed exchanger, its oil let down and warmed for D-502, where the ammonia leaves. The clean oil is
     * pumped to R-502 with the second loop's gas, which a fired heater brings to the bed's heat; what that loop's separator does
     * not recycle feeds the treating loop. The cracked oil goes through a low-pressure drum and a fired heater to the fractionator.
     */
    public static Flowsheet cracker(MaterialCatalog catalog, Oil oil, double hours, double inlet, double gasInlet, double makeup) {
        var s = new Sheet();
        crackerCharge(s, oil, inlet);
        s.stream("feed 1", HydroCrackerUnit.CHARGE_PUMP, "out", HydroCrackerUnit.FEED_EXCHANGER, "tube_a");
        s.stream("feed 2", HydroCrackerUnit.FEED_EXCHANGER, "tube_b", HydroCrackerUnit.HEATER, "a");
        s.stream(HydroCrackerUnit.CHARGE, HydroCrackerUnit.HEATER, "b", HydroCrackerUnit.TREATER, TrickleBedUnit.FEED);
        s.unit(HydroCrackerUnit.TREATER, TrickleBedUnit.TYPE, 400, 40, reactor(HydroCrackerUnit.TREATER_DIAMETER, HydroCrackerUnit.TREATER_PRESSURE, HydroCrackerUnit.TREATER_BEDS,
                HydroCrackerUnit.TREATER_QUENCH_FLOWS, HydroCrackerUnit.QUENCH_CAPACITY, hours));

        // The treating stage's effluent, each stream of its loop with a first estimate that holds the whole gas.
        var loop = HydroCrackerUnit.LOOP_GAS;
        var treated = stream(oil, 640, 135e5, loop, 0);
        var warm = stream(oil, 465, 133e5, loop, 0);
        var washed = stream(oil, 460, 133e5, loop, HydroCrackerUnit.WASH_FLOW);
        s.guess(HydroCrackerUnit.TREATED, HydroCrackerUnit.TREATER, TrickleBedUnit.EFFLUENT, HydroCrackerUnit.FEED_BYPASS_SPLIT, "in", treated);
        bypassed(s, HydroCrackerUnit.FEED_EXCHANGER, 140, 70, exchanger(HydroCrackerUnit.FEED_PREHEAT, 1e5, 2e5), HydroCrackerUnit.FEED_BYPASS_SPLIT, HydroCrackerUnit.FEED_BYPASS_MIXER,
                HydroCrackerUnit.FEED_BYPASS_SHARE, "treated bypass 1", "treated 2", "treated 3");
        s.unit(HydroCrackerUnit.TREAT_GAS_EXCHANGER, "exchanger", 240, 190, exchanger(HydroCrackerUnit.TREATER_HYDROGEN_PREHEAT, .5e5, .5e5));
        s.guess("treated 4", HydroCrackerUnit.FEED_BYPASS_MIXER, "out", HydroCrackerUnit.TREAT_GAS_EXCHANGER, "shell_a", treated);
        s.guess("treated 5", HydroCrackerUnit.TREAT_GAS_EXCHANGER, "shell_b", HydroCrackerUnit.LETDOWN_BYPASS_SPLIT, "in", treated);
        bypassed(s, HydroCrackerUnit.LETDOWN_EXCHANGER, 340, 230, exchanger(HydroCrackerUnit.GAS_DRUM_TEMPERATURE, .5e5, .2e5), HydroCrackerUnit.LETDOWN_BYPASS_SPLIT, HydroCrackerUnit.LETDOWN_BYPASS_MIXER,
                HydroCrackerUnit.LETDOWN_BYPASS_SHARE, "treated bypass 2", "treated 6", "treated 7");
        s.unit(HydroCrackerUnit.WASH_MIXER, "mixer", 450, 190, "{\"inlets\":2}");
        s.unit(HydroCrackerUnit.TREATER_COOLER, "cooler", 510, 180, cooler(HydroCrackerUnit.SEPARATOR_TEMPERATURE, .5e5));
        s.unit(HydroCrackerUnit.TREATER_SEPARATOR, "drum", 600, 180, drum(HydroCrackerUnit.TREATER_SEPARATOR_PRESSURE));
        s.guess("treated 8", HydroCrackerUnit.LETDOWN_BYPASS_MIXER, "out", HydroCrackerUnit.WASH_MIXER, "in/1", warm);
        washed(s, HydroCrackerUnit.WASH_WATER, HydroCrackerUnit.WASH_PUMP, 450, 110, HydroCrackerUnit.WASH_PRESSURE, HydroCrackerUnit.WASHED, HydroCrackerUnit.WASH_MIXER, HydroCrackerUnit.WASH_FLOW);
        s.guess("treated 9", HydroCrackerUnit.WASH_MIXER, "out", HydroCrackerUnit.TREATER_COOLER, "a", washed);
        s.guess("treated 10", HydroCrackerUnit.TREATER_COOLER, "b", HydroCrackerUnit.TREATER_SEPARATOR, "in", washed);
        s.stream(HydroCrackerUnit.SOUR_WATER, HydroCrackerUnit.TREATER_SEPARATOR, "water", null, null);

        // The treating loop. What the splitters part, valves part in the plant.
        s.unit(HydroCrackerUnit.SUCTION_MIXER, "mixer", 800, 100, "{\"inlets\":2}");
        s.unit(HydroCrackerUnit.TREATER_COMPRESSOR, "compressor", 740, 30, outlet(HydroCrackerUnit.TREATER_LOOP_PRESSURE));
        s.unit(HydroCrackerUnit.QUENCH_SPLIT, "splitter", 560, 60, share("quench", HydroCrackerUnit.TREATER_QUENCH_SHARE, "top"));
        HydroCrackerUnit.ABSORBER.on(s, catalog, HydroCrackerUnit.TREATER_SEPARATOR, HydroCrackerUnit.SEPARATOR_TEMPERATURE, HydroCrackerUnit.TREATER_SEPARATOR_PRESSURE, HydroCrackerUnit.PURGE_SPLIT,
                HydroCrackerUnit.RECYCLE_FLOW, loop, 740, -190);
        s.stream(HydroCrackerUnit.RECYCLE, HydroCrackerUnit.PURGE_SPLIT, "out/recycle", HydroCrackerUnit.SUCTION_MIXER, "in/1");
        s.stream("suction gas", HydroCrackerUnit.SUCTION_MIXER, "out", HydroCrackerUnit.TREATER_COMPRESSOR, "in");
        s.stream(HydroCrackerUnit.TREAT_GAS, HydroCrackerUnit.TREATER_COMPRESSOR, "out", HydroCrackerUnit.QUENCH_SPLIT, "in");
        s.stream(HydroCrackerUnit.TREATER_QUENCH, HydroCrackerUnit.QUENCH_SPLIT, "out/quench", HydroCrackerUnit.TREATER, TrickleBedUnit.QUENCH);
        s.stream("hydrogen 1", HydroCrackerUnit.QUENCH_SPLIT, "out/top", HydroCrackerUnit.TREAT_GAS_EXCHANGER, "tube_a");
        s.stream(HydroCrackerUnit.TREATER_HYDROGEN, HydroCrackerUnit.TREAT_GAS_EXCHANGER, "tube_b", HydroCrackerUnit.TREATER, TrickleBedUnit.HYDROGEN);

        // The treated oil, let down and warmed, gives up its ammonia and hydrogen sulfide.
        s.unit(HydroCrackerUnit.TREATER_LETDOWN, "valve", 600, 290, outlet(HydroCrackerUnit.LETDOWN_PRESSURE));
        s.unit(HydroCrackerUnit.GAS_DRUM, "drum", 430, 320, drum(HydroCrackerUnit.GAS_DRUM_PRESSURE));
        s.unit(HydroCrackerUnit.OIL_PUMP, "pump", 430, 420, outlet(HydroCrackerUnit.OIL_PRESSURE));
        s.stream("separator oil 1", HydroCrackerUnit.TREATER_SEPARATOR, "oil", HydroCrackerUnit.TREATER_LETDOWN, "a");
        s.stream("flashing oil 1", HydroCrackerUnit.TREATER_LETDOWN, "b", HydroCrackerUnit.LETDOWN_EXCHANGER, "tube_a");
        s.stream(HydroCrackerUnit.DRUM_FEED, HydroCrackerUnit.LETDOWN_EXCHANGER, "tube_b", HydroCrackerUnit.GAS_DRUM, "in");
        s.stream(HydroCrackerUnit.DRUM_GAS, HydroCrackerUnit.GAS_DRUM, "gas", null, null);
        s.stream(HydroCrackerUnit.DRUM_WATER, HydroCrackerUnit.GAS_DRUM, "water", null, null);
        s.stream(HydroCrackerUnit.CLEAN_OIL, HydroCrackerUnit.GAS_DRUM, "oil", HydroCrackerUnit.OIL_PUMP, "in");

        // The cracking stage.
        var loop2 = HydroCrackerUnit.LOOP_GAS_2;
        var cracked = stream(oil, 650, 145e5, loop2, 0);
        var crackedCool = stream(oil, 460, 143e5, loop2, 0);
        var crackedWashed = stream(oil, 440, 143e5, loop2, HydroCrackerUnit.WASH_FLOW_2);
        s.unit(HydroCrackerUnit.CRACKER, TrickleBedUnit.TYPE, 700, 440, reactor(HydroCrackerUnit.CRACKER_DIAMETER, HydroCrackerUnit.CRACKER_PRESSURE, HydroCrackerUnit.CRACKER_BEDS,
                HydroCrackerUnit.CRACKER_QUENCH_FLOWS, HydroCrackerUnit.QUENCH_CAPACITY, hours));
        s.stream("clean oil 2", HydroCrackerUnit.OIL_PUMP, "out", HydroCrackerUnit.OIL_EXCHANGER, "tube_a");
        s.stream(HydroCrackerUnit.CLEAN_CHARGE, HydroCrackerUnit.OIL_EXCHANGER, "tube_b", HydroCrackerUnit.CRACKER, TrickleBedUnit.FEED);
        s.guess(HydroCrackerUnit.CRACKED, HydroCrackerUnit.CRACKER, TrickleBedUnit.EFFLUENT, HydroCrackerUnit.OIL_BYPASS_SPLIT, "in", cracked);
        bypassed(s, HydroCrackerUnit.OIL_EXCHANGER, 540, 450, exchanger(HydroCrackerUnit.OIL_INLET, 1e5, 2e5), HydroCrackerUnit.OIL_BYPASS_SPLIT, HydroCrackerUnit.OIL_BYPASS_MIXER,
                HydroCrackerUnit.OIL_BYPASS_SHARE, "cracked bypass", "cracked 2", "cracked 3");
        s.unit(HydroCrackerUnit.CRACKER_GAS_EXCHANGER, "exchanger", 660, 590, exchanger(HydroCrackerUnit.CRACKER_HYDROGEN_PREHEAT, .5e5, .5e5));
        s.unit(HydroCrackerUnit.PRODUCT_EXCHANGER, "exchanger", 760, 620, exchanger(HydroCrackerUnit.PRODUCT_PREHEAT, .5e5, .5e5));
        s.unit(HydroCrackerUnit.WASH_MIXER_2, "mixer", 850, 600, "{\"inlets\":2}");
        s.unit(HydroCrackerUnit.CRACKER_COOLER, "cooler", 910, 590, cooler(HydroCrackerUnit.SEPARATOR_TEMPERATURE, .5e5));
        s.unit(HydroCrackerUnit.CRACKER_SEPARATOR, "drum", 1000, 590, drum(HydroCrackerUnit.CRACKER_SEPARATOR_PRESSURE));
        s.guess("cracked 4", HydroCrackerUnit.OIL_BYPASS_MIXER, "out", HydroCrackerUnit.CRACKER_GAS_EXCHANGER, "shell_a", cracked);
        s.guess("cracked 5", HydroCrackerUnit.CRACKER_GAS_EXCHANGER, "shell_b", HydroCrackerUnit.PRODUCT_EXCHANGER, "shell_a", crackedCool);
        s.guess("cracked 6", HydroCrackerUnit.PRODUCT_EXCHANGER, "shell_b", HydroCrackerUnit.WASH_MIXER_2, "in/1", crackedCool);
        washed(s, HydroCrackerUnit.WASH_WATER_2, HydroCrackerUnit.WASH_PUMP_2, 850, 690, HydroCrackerUnit.WASH_PRESSURE_2, HydroCrackerUnit.WASHED_2, HydroCrackerUnit.WASH_MIXER_2, HydroCrackerUnit.WASH_FLOW_2);
        s.guess("cracked 7", HydroCrackerUnit.WASH_MIXER_2, "out", HydroCrackerUnit.CRACKER_COOLER, "a", crackedWashed);
        s.guess("cracked 8", HydroCrackerUnit.CRACKER_COOLER, "b", HydroCrackerUnit.CRACKER_SEPARATOR, "in", crackedWashed);
        s.stream(HydroCrackerUnit.SOUR_WATER_2, HydroCrackerUnit.CRACKER_SEPARATOR, "water", null, null);

        // The cracking loop, whose surplus feeds the treating loop.
        s.unit(HydroCrackerUnit.BLEED_SPLIT, "splitter", 1080, 530, flows("recycle", HydroCrackerUnit.RECYCLE_FLOW_2, "bleed"));
        s.unit(HydroCrackerUnit.BLEED_VALVE, "valve", 880, 120, outlet(HydroCrackerUnit.ABSORBER.pressure()));
        s.unit(HydroCrackerUnit.CRACKER_COMPRESSOR, "compressor", 1080, 450, outlet(HydroCrackerUnit.CRACKER_LOOP_PRESSURE));
        s.unit(HydroCrackerUnit.MAKEUP_MIXER, "mixer", 1080, 390, "{\"inlets\":2}");
        s.unit(HydroCrackerUnit.QUENCH_SPLIT_2, "splitter", 950, 400, share("quench", HydroCrackerUnit.CRACKER_QUENCH_SHARE, "top"));
        s.unit(HydroCrackerUnit.GAS_HEATER, "fired_heater", 860, 420, heater(gasInlet, 1e5, .5e5));
        s.guess("separator gas 2", HydroCrackerUnit.CRACKER_SEPARATOR, "gas", HydroCrackerUnit.BLEED_SPLIT, "in", new Flowsheet.Feed(HydroCrackerUnit.SEPARATOR_TEMPERATURE,
                HydroCrackerUnit.CRACKER_SEPARATOR_PRESSURE, loop2, List.of()));
        s.stream(HydroCrackerUnit.RECYCLE_2, HydroCrackerUnit.BLEED_SPLIT, "out/recycle", HydroCrackerUnit.CRACKER_COMPRESSOR, "in");
        s.stream(HydroCrackerUnit.BLEED, HydroCrackerUnit.BLEED_SPLIT, "out/bleed", HydroCrackerUnit.BLEED_VALVE, "a");
        s.stream("bleed 2", HydroCrackerUnit.BLEED_VALVE, "b", HydroCrackerUnit.SUCTION_MIXER, "in/2");
        s.stream("recycle 3", HydroCrackerUnit.CRACKER_COMPRESSOR, "out", HydroCrackerUnit.MAKEUP_MIXER, "in/1");
        s.train(HydroCrackerUnit.TRAIN, HydrogenUnit.makeup(makeup), HydroCrackerUnit.MAKEUP_MIXER, "in/2", 700, 330);
        s.stream(HydroCrackerUnit.TREAT_GAS_2, HydroCrackerUnit.MAKEUP_MIXER, "out", HydroCrackerUnit.QUENCH_SPLIT_2, "in");
        s.stream(HydroCrackerUnit.CRACKER_QUENCH, HydroCrackerUnit.QUENCH_SPLIT_2, "out/quench", HydroCrackerUnit.CRACKER, TrickleBedUnit.QUENCH);
        s.stream("hydrogen 3", HydroCrackerUnit.QUENCH_SPLIT_2, "out/top", HydroCrackerUnit.CRACKER_GAS_EXCHANGER, "tube_a");
        s.stream("hydrogen 4", HydroCrackerUnit.CRACKER_GAS_EXCHANGER, "tube_b", HydroCrackerUnit.GAS_HEATER, "a");
        s.stream(HydroCrackerUnit.CRACKER_HYDROGEN, HydroCrackerUnit.GAS_HEATER, "b", HydroCrackerUnit.CRACKER, TrickleBedUnit.HYDROGEN);

        // The cracked oil to the fractionator.
        s.unit(HydroCrackerUnit.CRACKER_LETDOWN, "valve", 1000, 700, outlet(HydroCrackerUnit.FLASH_PRESSURE));
        s.unit(HydroCrackerUnit.FLASH_DRUM, "drum", 1070, 690, "{}");
        s.unit(HydroCrackerUnit.COLUMN_HEATER, "fired_heater", 1160, 620, heater(HydroCrackerUnit.COLUMN_INLET, 1.5e5, 1e5));
        s.unit(HydroCrackerUnit.COLUMN, "column", 1290, 420, column(1));
        s.stream("separator oil 2", HydroCrackerUnit.CRACKER_SEPARATOR, "oil", HydroCrackerUnit.CRACKER_LETDOWN, "a");
        s.stream("flashing oil 3", HydroCrackerUnit.CRACKER_LETDOWN, "b", HydroCrackerUnit.FLASH_DRUM, "in");
        s.stream(HydroCrackerUnit.FLASH_GAS, HydroCrackerUnit.FLASH_DRUM, "gas", null, null);
        s.stream(HydroCrackerUnit.FLASH_WATER, HydroCrackerUnit.FLASH_DRUM, "water", null, null);
        s.stream("product oil 1", HydroCrackerUnit.FLASH_DRUM, "oil", HydroCrackerUnit.PRODUCT_EXCHANGER, "tube_a");
        s.stream("product oil 2", HydroCrackerUnit.PRODUCT_EXCHANGER, "tube_b", HydroCrackerUnit.COLUMN_HEATER, "a");
        s.stream(HydroCrackerUnit.COLUMN_FEED, HydroCrackerUnit.COLUMN_HEATER, "b", HydroCrackerUnit.COLUMN, ColumnUnit.FEED);
        s.stream(HydroCrackerUnit.OFF_GAS, HydroCrackerUnit.COLUMN, ColumnUnit.OVERHEAD, null, null);
        s.stream(HydroCrackerUnit.NAPHTHA, HydroCrackerUnit.COLUMN, ColumnUnit.DISTILLATE, null, null);
        s.stream(HydroCrackerUnit.COLUMN_WATER, HydroCrackerUnit.COLUMN, ColumnUnit.WATER, null, null);
        s.stream(HydroCrackerUnit.JET, HydroCrackerUnit.COLUMN, "draw/1", null, null);
        s.stream(HydroCrackerUnit.DIESEL, HydroCrackerUnit.COLUMN, "draw/2", null, null);
        s.stream(HydroCrackerUnit.UNCONVERTED, HydroCrackerUnit.COLUMN, ColumnUnit.BOTTOMS, null, null);
        return s.build(catalog, library(catalog, HydroCrackerUnit.TREATER_BEDS, HydroCrackerUnit.CRACKER_BEDS), SLOW_LOOP, LoopAbsorber.kept(HydroCrackerUnit.SIZED));
    }

    /** U-500's charge pump and heater alone on {@code oil}: what the heater fires while no hot effluent warms the feed. */
    public static Flowsheet crackerCharge(MaterialCatalog catalog, Oil oil) {
        var s = new Sheet();
        crackerCharge(s, oil, HydroCrackerUnit.TREATER_INLET);
        s.stream("feed 1", HydroCrackerUnit.CHARGE_PUMP, "out", HydroCrackerUnit.HEATER, "a");
        s.stream(HydroCrackerUnit.CHARGE, HydroCrackerUnit.HEATER, "b", null, null);
        return s.build(catalog, List.of());
    }

    private static void crackerCharge(Sheet s, Oil oil, double inlet) {
        s.feed(HydroCrackerUnit.FEED, HydroCrackerUnit.CHARGE_PUMP, "in", oil(oil, HydroCrackerUnit.FEED_PRESSURE));
        s.unit(HydroCrackerUnit.CHARGE_PUMP, "pump", 40, 70, outlet(HydroCrackerUnit.CHARGE_PRESSURE));
        s.unit(HydroCrackerUnit.HEATER, "fired_heater", 290, 40, heater(inlet, 2e5, 1e5));
    }

    /** T-501's settings at {@code share} of the sheet's side draws, its diameter still to size. */
    static String column(double share) {
        return "{\"assay\":\"\",\"stages\":" + HydroCrackerUnit.TRAYS + ",\"feed_stage\":" + HydroCrackerUnit.FEED_TRAY + ",\"top_pressure\":" + HydroCrackerUnit.COLUMN_PRESSURE + ",\"stage_drop\":"
                + HydroCrackerUnit.TRAY_DROP + ",\"diameter\":2.5,\"condenser\":\"EXCHANGER\",\"condenser_temperature\":" + HydroCrackerUnit.CONDENSER_TEMPERATURE + ",\"reflux\":" + HydroCrackerUnit.REFLUX
                + ",\"reboiler_duty\":0,\"draws\":[{\"id\":\"1\",\"tray\":" + HydroCrackerUnit.JET_TRAY + ",\"flow\":" + share * HydroCrackerUnit.JET_FLOW + "},{\"id\":\"2\",\"tray\":" + HydroCrackerUnit.DIESEL_TRAY
                + ",\"flow\":" + share * HydroCrackerUnit.DIESEL_FLOW + "}],\"steam\":[{\"id\":\"1\",\"stage\":" + (HydroCrackerUnit.TRAYS + 1) + ",\"flow\":" + HydroCrackerUnit.STEAM_FLOW + ",\"temperature\":"
                + HydroCrackerUnit.STEAM_TEMPERATURE + "}],\"pumparounds\":[]}";
    }

    /** A reactor's bed on a sheet: its height, m, and its catalyst's library name. */
    public record Bed(double height, String catalyst) {
    }

    /** A reactor as it is ordered, its catalysts not loaded, a quench valve under each bed but the last. {@code catalysts} gives a name's design. */
    static ReactorDesign reactor(double diameter, double pressure, List<Bed> beds, List<Double> quench, double capacity, Function<String, CatalystDesign> catalysts) {
        var zones = beds.stream().map(bed -> new ReactorDesign.Zone(bed.height(), Optional.of(catalysts.apply(bed.catalyst())), 0)).toList();
        var valves = java.util.Collections.nCopies(quench.size(), new ReactorDesign.Distributor(true, capacity));
        return ReactorDesign.checked(new ReactorDesign(diameter, zones, valves, List.of(), new ReactorDesign.Sets(pressure, quench.stream().mapToDouble(q -> q).toArray())));
    }

    /** A reactor's settings on the sheet, as {@link #reactor(double, double, List, List, double, Function)} orders it. */
    static String reactor(double diameter, double pressure, List<Bed> beds, List<Double> quench, double capacity, double hours) {
        var zones = new StringJoiner(",");
        for (var bed : beds) zones.add("{\"height\":" + bed.height() + ",\"catalyst\":\"" + bed.catalyst() + "\"}");
        var valves = new StringJoiner(",");
        for (double flow : quench) valves.add("{\"on\":\"on\",\"flow\":" + flow + ",\"capacity\":" + capacity + "}");
        return "{\"diameter\":" + diameter + ",\"pressure\":" + pressure + (hours > 0 ? ",\"age_hours\":" + hours : "") + ",\"zones\":[" + zones + "],\"quench\":[" + valves + "],\"thermowells\":[]}";
    }

    /** The catalysts {@code beds} name, each once: the test world's own ({@link HydroCatalysts}), else the catalog's. */
    @SafeVarargs
    static List<Flowsheet.Catalyst> library(MaterialCatalog catalog, List<Bed>... beds) {
        var out = new LinkedHashMap<String, Flowsheet.Catalyst>();
        for (var reactor : beds) for (var bed : reactor) out.computeIfAbsent(bed.catalyst(), name -> new Flowsheet.Catalyst(name, design(catalog, name)));
        return List.copyOf(out.values());
    }

    /** The design {@code name} stands for on these sheets: the test world's own, else the catalog's. */
    public static CatalystDesign design(MaterialCatalog catalog, String name) {
        return HydroCatalysts.DESIGNS.containsKey(name) ? HydroCatalysts.design(name) : catalog.catalysts().designs().get(name).design();
    }

    /** An exchanger with a bypass round its shell: {@code share} of what reaches {@code split} goes round, and {@code mixer} joins both. The streams are the bypass, the shell's inlet and its outlet. */
    private static void bypassed(Sheet s, String exchanger, int x, int y, String settings, String split, String mixer, double share, String round, String in, String out) {
        s.unit(split, "splitter", x + 60, y + 60, share("bypass", share, "through"));
        s.unit(exchanger, "exchanger", x, y, settings);
        s.unit(mixer, "mixer", x - 60, y + 60, "{\"inlets\":2}");
        s.stream(round, split, "out/bypass", mixer, "in/2");
        s.stream(in, split, "out/through", exchanger, "shell_a");
        s.stream(out, exchanger, "shell_b", mixer, "in/1");
    }

    /** A splitter that gives {@code id} a flow of {@code flow} mol/s and {@code rest} what is left. */
    static String flows(String id, double flow, String rest) {
        return "{\"mode\":\"flows\",\"outlets\":[{\"id\":\"" + id + "\",\"flow\":" + flow + "},{\"id\":\"" + rest + "\"}]}";
    }

    /** A splitter that gives {@code id} the share {@code share} and {@code rest} what is left. */
    private static String share(String id, double share, String rest) {
        return "{\"outlets\":[{\"id\":\"" + id + "\",\"share\":" + share + "},{\"id\":\"" + rest + "\"}]}";
    }

    static String heater(double temperature, double radiant, double convection) {
        return "{\"coils\":\"series\",\"target\":\"outlet\",\"temperature\":" + temperature + ",\"radiant_drop\":" + radiant + ",\"convection_drop\":" + convection + "}";
    }

    static String cooler(double temperature, double drop) {
        return "{\"temperature\":" + temperature + ",\"drop\":" + drop + "}";
    }

    /** A drum its valve holds at {@code pressure}. */
    static String drum(double pressure) {
        return "{\"pressure_mode\":\"set\",\"pressure\":" + pressure + "}";
    }

    static Flowsheet.Feed oil(Oil oil, double pressure) {
        return new Flowsheet.Feed(oil.temperature(), pressure, oil.amounts(), List.of(), new JsonObject(), CONTENTS);
    }

    /** A first estimate of an effluent: the oil fed with the gas {@code gas} and {@code water}, mol/s. */
    private static Flowsheet.Feed stream(Oil oil, double temperature, double pressure, Map<String, Double> gas, double water) {
        var out = new LinkedHashMap<>(oil.amounts());
        gas.forEach((id, n) -> out.merge(id, n, Double::sum));
        if (water > 0) out.merge("Water", water, Double::sum);
        return new Flowsheet.Feed(temperature, pressure, out, List.of(), new JsonObject(), CONTENTS);
    }

    /** An exchanger that brings its tube side to {@code temperature}, K; typed drops, Pa, which Size all replaces with the built sides'. */
    static String exchanger(double temperature, double shell, double tube) {
        return "{\"target\":\"outlet\",\"side\":\"tube\",\"temperature\":" + temperature + ",\"tube_drop\":" + tube + ",\"shell_drop\":" + shell + "}";
    }

    static String outlet(double pressure) {
        return "{\"target\":\"outlet\",\"pressure\":" + pressure + "}";
    }

    /** The wash water {@code stream}, {@code flow} mol/s from U-700's header, by its pump {@code pump} at ({@code x}, {@code y}) as the stream {@code washed} at {@code pressure} into the effluent at {@code mixer}. */
    private static void washed(Sheet s, String stream, String pump, int x, int y, double pressure, String washed, String mixer, double flow) {
        s.unit(pump, "pump", x, y, outlet(pressure));
        s.feed(stream, pump, "in", pure(SourWaterUnit.WASH_HEADER, "Water", flow));
        s.stream(washed, pump, "out", mixer, "in/2");
    }

    private static Flowsheet.Feed pure(double pressure, String component, double flow) {
        return new Flowsheet.Feed(HydroUnit.SUPPLY_TEMPERATURE, pressure, Map.of(component, flow), List.of());
    }

    /** {@code sheet} with the settings of its unit {@code unit} changed. */
    static Flowsheet with(Flowsheet sheet, String unit, UnaryOperator<JsonObject> change) {
        var units = new ArrayList<Flowsheet.Unit>();
        for (var u : sheet.units())
            units.add(!u.id().equals(unit) ? u : new Flowsheet.Unit(u.id(), u.type(), u.name(), u.x(), u.y(), new com.wormzjl.icheme.science.flowsheet.Params(change.apply(u.params().json().deepCopy())),
                    u.unknown()));
        return new Flowsheet(sheet.basis(), units, sheet.streams(), sheet.settings(), sheet.sizing(), sheet.unknown(), sheet.catalysts());
    }

    /** An item of size {@code size}, of {@code type} where its tile has more than one, which Size all keeps. */
    static SizingFacts.UnitFacts kept(@Nullable UnitType type, UnitSize size) {
        return new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, type, size, null, new JsonObject(), new JsonObject());
    }

    /** A sheet while it is drawn. A stream's id is its name. */
    static final class Sheet {
        private final List<Flowsheet.Unit> units = new ArrayList<>();
        private final List<Flowsheet.Stream> streams = new ArrayList<>();

        void unit(String tag, String type, int x, int y, String settings) {
            units.add(new Flowsheet.Unit(tag, type, tag, x, y, CrudeUnitPlant.json(settings)));
        }

        void feed(String name, String to, String port, Flowsheet.Feed feed) {
            streams.add(new Flowsheet.Stream(name, name, null, new Flowsheet.End(to, port), feed));
        }

        void stream(String name, String from, String port, @Nullable String to, @Nullable String into) {
            streams.add(new Flowsheet.Stream(name, name, new Flowsheet.End(from, port), to == null ? null : new Flowsheet.End(to, into), null));
        }

        /** The make-up compression {@code train} from {@code header} to {@code mixer}'s inlet {@code into}, its first frame at ({@code x}, {@code y}). */
        void train(MakeupTrain train, Flowsheet.Feed header, String mixer, String into, int x, int y) {
            int n = train.frames().size();
            for (int k = 0; k < n; k++) {
                String frame = train.frames().get(k), cooler = train.coolers().get(k);
                // Over the cooler's tubes: what stands behind it stands at the stage's pressure.
                unit(frame, "compressor", x + 140 * k, y, outlet(train.stages().get(k) + MakeupTrain.COOLER_DROP));
                unit(cooler, "cooler", x + 140 * k + 70, y, cooler(MakeupTrain.COOLED, MakeupTrain.COOLER_DROP));
                if (k == 0) feed(MakeupTrain.into(0), frame, "in", header);
                stream(MakeupTrain.outOf(k), frame, "out", cooler, "a");
                boolean last = k == n - 1;
                stream(MakeupTrain.into(k + 1), cooler, "b", last ? mixer : train.frames().get(k + 1), last ? into : "in");
            }
        }

        /** A stream of a recycle with its first estimate. */
        void guess(String name, String from, String port, String to, String into, Flowsheet.Feed estimate) {
            streams.add(new Flowsheet.Stream(name, name, new Flowsheet.End(from, port), new Flowsheet.End(to, into), estimate));
        }

        Flowsheet build(MaterialCatalog catalog, List<Flowsheet.Catalyst> catalysts) {
            return build(catalog, catalysts, FlowsheetSolver.Settings.DEFAULT);
        }

        Flowsheet build(MaterialCatalog catalog, List<Flowsheet.Catalyst> catalysts, FlowsheetSolver.Settings settings) {
            return build(catalog, catalysts, settings, SizingFacts.NONE);
        }

        /** {@code sizing}: the sizes the sheet's player chose, which Size all keeps. */
        Flowsheet build(MaterialCatalog catalog, List<Flowsheet.Catalyst> catalysts, FlowsheetSolver.Settings settings, SizingFacts sizing) {
            String network = FluidMaterialCatalog.networkPackage(catalog);
            var basis = new Flowsheet.Basis(network, catalog.requirePackage(network).revision(), FluidThermodynamics.forNetwork(catalog, network).components());
            return new Flowsheet(basis, units, streams, settings, sizing, new JsonObject(), catalysts);
        }
    }
}
