package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.RevisionNotice;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.CompressorSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Proposal;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Rating;
import com.wormzjl.icheme.science.flowsheet.sizing.Service;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Runs and sizes the reaction test world's sheets for their tests (batch 2026-12-23-test-world-hydroprocessing, P2): the game holds
 * the results as constants ({@link HydroUnit#SIZED}), so none of this is in the mod.
 */
final class HydroSizing {
    static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    static final String NETWORK = FluidMaterialCatalog.networkPackage(CATALOG);
    static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);

    private HydroSizing() {}

    /** A sheet's run and every item rated at the sheet's sizes. */
    record Case(Flowsheet sheet, FlowsheetRun run, SheetSizing.Sized sized) {
        FlowStream stream(String name) {
            return run.streams().get(name);
        }

        double reading(String unit, String reading) {
            return run.reports().get(unit).readings().getOrDefault(reading, Double.NaN);
        }

        /** mol/s of {@code component} in stream {@code name}. */
        double moles(String name, String component) {
            var stream = stream(name);
            return stream.empty() ? 0 : stream.amounts()[component.equals("Water") ? stream.amounts().length - 1 : MODEL.components().indexOf(component)];
        }

        /** kg/s of tag {@code id} in stream {@code name}. */
        double tag(String name, String id) {
            var stream = stream(name);
            return stream.empty() || stream.tags() == null ? 0 : stream.tags().total(MODEL.tagModel().indexOf(id));
        }

        /** Every item whose lamp is not green, with what is off green. */
        Map<String, List<String>> offGreen() {
            var out = new TreeMap<String, List<String>>();
            sized.units().forEach((id, unit) -> {
                if (unit.rating().lamp() != Lamp.GREEN && unit.rating().lamp() != Lamp.NONE) out.put(id, CrudeUnitPlant.offGreen(unit.rating()));
            });
            sized.lines().forEach((id, line) -> {
                if (line.rating().lamp() != Lamp.GREEN && line.rating().lamp() != Lamp.NONE) out.put(id, CrudeUnitPlant.offGreen(line.rating()));
            });
            return out;
        }
    }

    static FlowThermo thermo() {
        return new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
        });
    }

    static <T> T on(Supplier<T> work) {
        return MaterialRuntime.with(CATALOG, NETWORK, work);
    }

    static FlowsheetRun run(Flowsheet sheet) {
        return on(() -> FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, null, FlowsheetSolver.Progress.NONE));
    }

    /** {@code sheet} run at the sizes it holds, each rated. */
    static Case rated(Flowsheet sheet) {
        return on(() -> {
            var run = CrudeUnitPlant.steady(run(sheet), "hydroprocessing sheet");
            return new Case(sheet, run, SheetSizing.rate(sheet, run, thermo()));
        });
    }

    /** {@code sheet} run and sized by Size all. */
    static Case sizedAll(Flowsheet sheet) {
        return on(() -> {
            var all = Proposal.sizeAll(sheet, CrudeUnitPlant.steady(run(sheet), "hydroprocessing sheet"), thermo(), FlowsheetSolver.Progress.NONE);
            return new Case(all.sheet(), CrudeUnitPlant.steady(all.run(), "hydroprocessing sheet's sized run"), all.sized());
        });
    }

    /** {@code sheet} holding {@code sized}'s sizes, which Size all may still change: its facts, and its column at its diameter. */
    static Flowsheet holding(Flowsheet sheet, String column, HydroUnit.Sized sized) {
        var units = new LinkedHashMap<String, SheetSizing.SizedUnit>();
        sized.units().forEach((id, size) -> units.put(id, new SheetSizing.SizedUnit(size, Rating.NONE)));
        var lines = new LinkedHashMap<String, SheetSizing.SizedLine>();
        sized.lines().forEach((id, size) -> lines.put(id, new SheetSizing.SizedLine(null, size, Rating.NONE)));
        return RevisionNotice.stamped(Proposal.applied(HydroUnitSheets.with(sheet, column, door -> {
            door.addProperty("diameter", sized.column().diameter());
            return door;
        }), new SheetSizing.Sized(lines, units, List.of())), CATALOG);
    }

    /** U-300 as Size all gives it on fresh and on 1,000 h old catalyst: each item the larger of the two, the heater on its hardest case. */
    static HydroUnit.Sized diesel(Case fresh, Case coked) {
        var units = new LinkedHashMap<String, UnitSize>();
        fresh.sized().units().forEach((id, unit) -> {
            if (unit.size() != null && !id.equals(HydroUnit.STRIPPER)) units.put(id, larger(unit, coked.sized().units().get(id)));
        });
        double running = Math.max(fresh.reading(HydroUnit.HEATER, "duty"), coked.reading(HydroUnit.HEATER, "duty"));
        double cold = rated(HydroUnitSheets.dieselCharge(CATALOG, HydroUnitSheets.DIESEL.times(HydroUnit.START_SHARE))).reading(HydroUnit.HEATER, "duty");
        // Auto adds its 20 % spare to either load; the cold start's flow is what the operator sets, so it takes no design flow factor.
        units.put(HydroUnit.HEATER, HeaterSizing.auto(new HeaterSizing.Load(Math.max(running * DesignBasis.DEFAULT.designFlow(), cold) / 1e6, null), null).size());
        double duty = Math.max(running, cold);

        var lines = new LinkedHashMap<String, LineSizing.Size>();
        fresh.sized().lines().forEach((id, line) -> {
            if (line.size() == null) return;
            var other = coked.sized().lines().get(id).size();
            lines.put(id, other != null && area(other) > area(line.size()) ? other : line.size());
        });
        var pumps = new LinkedHashMap<String, HydroUnit.Pump>();
        for (String id : List.of(HydroUnit.CHARGE_PUMP, HydroUnit.REFLUX_PUMP)) {
            var a = PumpSizing.Duty.of(fresh.sized().units().get(id).rating());
            var b = PumpSizing.Duty.of(coked.sized().units().get(id).rating());
            pumps.put(id, new HydroUnit.Pump(Math.max(a.flow(), b.flow()), Math.max(a.head(), b.head())));
        }
        double water = Math.max(fresh.reading(HydroUnit.STRIPPER, "condenser_water"), coked.reading(HydroUnit.STRIPPER, "condenser_water"));
        var feed = new LinkedHashMap<String, Double>();
        for (String id : MODEL.components()) {
            double n = id.equals("Water") ? 0 : fresh.moles(HydroUnit.STRIPPER_FEED, id);
            if (n > 0) feed.put(id, n);
        }
        double diameter = Math.max(diameter(fresh), diameter(coked));
        return new HydroUnit.Sized(units, pumps, lines, Map.of(HydroUnit.HEATER, new HydroUnit.Fire(duty, CrudeUnitPlant.fuel(duty / units.get(HydroUnit.HEATER).count()))),
                new HydroUnit.Column(diameter, fresh.reading(HydroUnit.STRIPPER, "feed_temperature"), feed, water(water)), products(fresh), products(coked));
    }

    static Map<String, HydroUnit.Product> products(Case at) {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        for (var stream : at.sheet().streams()) {
            var s = at.stream(stream.id());
            if (stream.to() == null && !s.empty()) out.put(stream.id(), new HydroUnit.Product(s.mass(), s.temperature(), s.pressure(), at.tag(stream.id(), "sulfur") / s.mass()));
        }
        return out;
    }

    private static double diameter(Case at) {
        return ((ColumnSizing.Size) at.sized().units().get(HydroUnit.STRIPPER).size()).diameter();
    }

    private static double area(LineSizing.Size size) {
        return size.runs() * size.bore() * size.bore();
    }

    /** The one of two sizes that holds more: surface, displacement, else the shape's diameter, then its length. */
    private static UnitSize larger(SheetSizing.SizedUnit a, SheetSizing.SizedUnit b) {
        if (a.size().equals(b.size())) return a.size();
        double[] x = capacity(a), y = capacity(b);
        for (int i = 0; i < x.length; i++) if (x[i] != y[i]) return x[i] > y[i] ? a.size() : b.size();
        return a.size();
    }

    private static double[] capacity(SheetSizing.SizedUnit unit) {
        return switch (unit.size()) {
            case ExchangerSizing.Size e -> new double[]{unit.rating().reading(Limit.EXCHANGER_SURFACE).value()};
            case AirCoolerSizing.Size a -> new double[]{a.surface()};
            case CompressorSizing.Size c -> new double[]{unit.rating().reading(Limit.COMPRESSOR_DISPLACEMENT).value()};
            case HeaterSizing.Size h -> new double[]{h.held()};
            default -> {
                var shape = UnitSize.built(unit.size());
                yield shape == null ? new double[0] : new double[]{shape.diameter(), shape.tangentLength()};
            }
        };
    }

    /** The condenser's cooling water line on Auto, m: {@code duty} W over the 10 K the sheet's condenser warms it. */
    private static double water(double duty) {
        double mass = duty / (4186 * 10) * DesignBasis.DEFAULT.designFlow();
        var line = new LineSizing.Line(Service.WATER, mass, mass / CrudeUnitPlant.WATER_DENSITY, CrudeUnitPlant.WATER_DENSITY, CrudeUnitPlant.WATER_VISCOSITY,
                CrudeUnitPlant.WATER, DesignBasis.DEFAULT.length(null), PipeSizes.MAX_BORE, CrudeUnitPlant.WATER_SPEED_LIMIT, null);
        return CrudeUnitPlant.bore(LineSizing.auto(line).size());
    }
}
