package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    @SafeVarargs
    private static Map<String, Double> inOrder(Map.Entry<String, Double>... entries) {
        var out = new LinkedHashMap<String, Double>();
        for (var entry : entries) out.put(entry.getKey(), entry.getValue());
        return out;
    }

    /** The contents of an oil: each cut's default ones, no factor and no target. */
    private static final Flowsheet.Crude CONTENTS = new Flowsheet.Crude("crude unit product", Map.of());

    /**
     * U-300 on {@code oil}, its catalyst {@code hours} process hours old. The diesel goes through the charge pump, the
     * feed-effluent exchanger and the fired heater to the reactor. The effluent heats the feed, the hydrogen and the stripper's
     * feed, takes its wash water and is cooled into the cold high-pressure separator; its gas goes back through the compressor
     * with the make-up, less the purge; its oil through the low-pressure drum to the steam stripper.
     */
    public static Flowsheet diesel(MaterialCatalog catalog, Oil oil, double hours) {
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
        s.feed(HydroUnit.WASH_WATER, HydroUnit.WASH_MIXER, "in/2", pure(HydroUnit.WASH_PRESSURE, "Water", HydroUnit.WASH_FLOW));
        s.guess("effluent 5", HydroUnit.WASH_MIXER, "out", HydroUnit.EFFLUENT_COOLER, "a", effluent(oil, HydroUnit.WASH_FLOW));
        s.guess("effluent 6", HydroUnit.EFFLUENT_COOLER, "b", HydroUnit.HP_SEPARATOR, "in", effluent(oil, HydroUnit.WASH_FLOW));
        s.stream(HydroUnit.SOUR_WATER, HydroUnit.HP_SEPARATOR, "water", null, null);

        // The gas loop. The splitters are the sheet's: in the plant what the compressor leaves goes out through the purge valve.
        s.unit(HydroUnit.PURGE_SPLIT, "splitter", 490, 200, "{\"mode\":\"flows\",\"outlets\":[{\"id\":\"recycle\",\"flow\":" + HydroUnit.RECYCLE_FLOW + "},{\"id\":\"purge\"}]}");
        s.unit(HydroUnit.COMPRESSOR, "compressor", 560, 120, outlet(HydroUnit.LOOP_PRESSURE));
        s.unit(HydroUnit.MAKEUP_MIXER, "mixer", 500, 40, "{\"inlets\":2}");
        s.unit(HydroUnit.QUENCH_SPLIT, "splitter", 430, 120, "{\"outlets\":[{\"id\":\"quench\",\"share\":" + HydroUnit.QUENCH_SHARE + "},{\"id\":\"top\"}]}");
        var gas = new LinkedHashMap<String, Double>();
        gas.put("Hydrogen", 275.0);
        gas.put("HydrogenSulfide", 3.5);
        s.guess("separator gas", HydroUnit.HP_SEPARATOR, "gas", HydroUnit.PURGE_SPLIT, "in", new Flowsheet.Feed(HydroUnit.SEPARATOR_TEMPERATURE, HydroUnit.SEPARATOR_PRESSURE, gas, List.of()));
        s.stream(HydroUnit.PURGE, HydroUnit.PURGE_SPLIT, "out/purge", null, null);
        s.stream(HydroUnit.RECYCLE, HydroUnit.PURGE_SPLIT, "out/recycle", HydroUnit.COMPRESSOR, "in");
        s.stream("recycle 2", HydroUnit.COMPRESSOR, "out", HydroUnit.MAKEUP_MIXER, "in/1");
        s.feed(HydroUnit.MAKEUP, HydroUnit.MAKEUP_MIXER, "in/2", pure(HydroUnit.LOOP_PRESSURE, "Hydrogen", HydroUnit.MAKEUP_FLOW));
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
        return s.build(catalog, HydroCatalysts.library(HydroCatalysts.COMO));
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

    /** The reactor's first estimate of its effluent: the oil fed, the loop's hydrogen, the sulfide its sulfur makes and {@code water}. */
    private static Flowsheet.Feed effluent(Oil oil, double water) {
        var out = new LinkedHashMap<>(oil.amounts());
        out.merge("Hydrogen", 275.0, Double::sum);
        out.merge("HydrogenSulfide", 5.0, Double::sum);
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

    /** An exchanger that brings its tube side to {@code temperature}, K; typed drops, Pa, which Size all replaces with the built sides'. */
    private static String exchanger(double temperature, double shell, double tube) {
        return "{\"target\":\"outlet\",\"side\":\"tube\",\"temperature\":" + temperature + ",\"tube_drop\":" + tube + ",\"shell_drop\":" + shell + "}";
    }

    private static String outlet(double pressure) {
        return "{\"target\":\"outlet\",\"pressure\":" + pressure + "}";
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

    /** A sheet while it is drawn. A stream's id is its name. */
    private static final class Sheet {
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

        /** A stream of a recycle with its first estimate. */
        void guess(String name, String from, String port, String to, String into, Flowsheet.Feed estimate) {
            streams.add(new Flowsheet.Stream(name, name, new Flowsheet.End(from, port), new Flowsheet.End(to, into), estimate));
        }

        Flowsheet build(MaterialCatalog catalog, List<Flowsheet.Catalyst> catalysts) {
            String network = FluidMaterialCatalog.networkPackage(catalog);
            var basis = new Flowsheet.Basis(network, catalog.requirePackage(network).revision(), FluidThermodynamics.forNetwork(catalog, network).components());
            return new Flowsheet(basis, units, streams, FlowsheetSolver.Settings.DEFAULT, SizingFacts.NONE, new JsonObject(), catalysts);
        }
    }
}
