package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.RevisionNotice;
import com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy;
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
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
        return run(sheet, null);
    }

    /** {@code sheet} run from {@code last}'s streams, the sheet's own first estimates where null. */
    private static FlowsheetRun run(Flowsheet sheet, @Nullable FlowsheetRun last) {
        return on(() -> FlowsheetEngine.run(sheet, CATALOG, () -> {
        }, last, FlowsheetSolver.Progress.NONE));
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
        return sizedAll(sheet, null);
    }

    /** {@link #sizedAll(Flowsheet)} from {@code last}'s streams: an aged reactor's every pass is ten steps of its life. */
    static Case sizedAll(Flowsheet sheet, @Nullable FlowsheetRun last) {
        return on(() -> {
            var all = Proposal.sizeAll(sheet, CrudeUnitPlant.steady(run(sheet, last), "hydroprocessing sheet"), thermo(), FlowsheetSolver.Progress.NONE);
            return new Case(all.sheet(), CrudeUnitPlant.steady(all.run(), "hydroprocessing sheet's sized run"), all.sized());
        });
    }

    /** {@code sheet} holding {@code sized}'s sizes, which Size all may still change: its facts, and its columns at their diameters: the unit's only one is {@code column}, several are by their tags. */
    static Flowsheet holding(Flowsheet sheet, @Nullable String column, HydroUnit.Sized sized) {
        var units = new LinkedHashMap<String, SheetSizing.SizedUnit>();
        sized.units().forEach((id, size) -> units.put(id, new SheetSizing.SizedUnit(size, Rating.NONE)));
        var lines = new LinkedHashMap<String, SheetSizing.SizedLine>();
        sized.lines().forEach((id, size) -> lines.put(id, new SheetSizing.SizedLine(null, size, Rating.NONE)));
        var built = sheet;
        for (var tag : column == null ? sized.columns().keySet() : Set.of(column))
            built = HydroUnitSheets.with(built, tag, door -> {
                door.addProperty("diameter", sized.column(tag).diameter());
                return door;
            });
        return RevisionNotice.stamped(Proposal.applied(built, new SheetSizing.Sized(lines, units, List.of())), CATALOG);
    }

    /**
     * What a unit's sizing asks beside its two runs.
     *
     * @param chargeHeater the heater whose hardest case may be the cold start, or null
     * @param coldCharge   the sheet of that case: the pump and the heater alone on {@link HydroUnit#START_SHARE} of the feed; null without one
     * @param columns      the stream that feeds each of its columns
     */
    record Plant(@Nullable String chargeHeater, @Nullable Flowsheet coldCharge, Map<String, String> columns) {
        Plant(@Nullable String chargeHeater, @Nullable Flowsheet coldCharge, String column, String columnFeed) {
            this(chargeHeater, coldCharge, Map.of(column, columnFeed));
        }

        static final Plant DIESEL = new Plant(HydroUnit.HEATER, HydroUnitSheets.dieselCharge(CATALOG, HydroUnitSheets.DIESEL.times(HydroUnit.START_SHARE)), HydroUnit.STRIPPER, HydroUnit.STRIPPER_FEED);
        static final Plant RESIDUE = new Plant(HydroResidueUnit.HEATER, HydroUnitSheets.residueCharge(CATALOG, HydroUnitSheets.RESIDUE.times(HydroResidueUnit.FEED_SHARE * HydroUnit.START_SHARE)),
                Map.of(HydroResidueUnit.STRIPPER, HydroResidueUnit.STRIPPER_FEED, HydroResidueUnit.FRACTIONATOR, HydroResidueUnit.FRACTIONATOR_FEED));
        static final Plant CRACKER = new Plant(HydroCrackerUnit.HEATER, HydroCrackerSheet.charge(CATALOG, HydroUnitSheets.GAS_OIL.times(HydroUnit.START_SHARE)), HydroCrackerUnit.COLUMN,
                HydroCrackerUnit.COLUMN_FEED);
        /** U-600 fires nothing and has no catalyst that ages. */
        static final Plant TREATING = new Plant(null, null, TreatingUnit.REGENERATOR, TreatingUnit.COLUMN_FEED);
        /** U-800 has no heater and no column. */
        static final Plant HYDROGEN = new Plant(null, null, Map.of());
        /** Nor has U-700. */
        static final Plant SOUR_WATER = new Plant(null, null, SourWaterUnit.STRIPPER, SourWaterUnit.COLUMN_FEED);
    }

    /** A unit as Size all gives it on fresh and on aged catalyst: each item the larger of the two, the charge heater on its hardest case. */
    static HydroUnit.Sized sized(Plant plant, Case fresh, Case coked) {
        var units = new LinkedHashMap<String, UnitSize>();
        var pumps = new LinkedHashMap<String, HydroUnit.Pump>();
        var fires = new LinkedHashMap<String, HydroUnit.Fire>();
        fresh.sized().units().forEach((id, unit) -> {
            // A column's diameter is its door's: the unit's own is read beside, an absorber's stands on its sheet (HydroChecks.absorber).
            if (unit.size() == null || unit.size() instanceof ColumnSizing.Size) return;
            var other = coked.sized().units().get(id);
            units.put(id, larger(unit, other));
            if (unit.size() instanceof PumpSizing.Size) {
                var a = PumpSizing.Duty.of(unit.rating());
                var b = PumpSizing.Duty.of(other.rating());
                pumps.put(id, new HydroUnit.Pump(Math.max(a.flow(), b.flow()), Math.max(a.head(), b.head())));
            }
            if (!(unit.size() instanceof HeaterSizing.Size)) return;
            double running = Math.max(fresh.reading(id, "duty"), coked.reading(id, "duty")), duty = running;
            if (id.equals(plant.chargeHeater())) {
                double cold = rated(plant.coldCharge()).reading(id, "duty");
                // Auto adds its 20 % spare to either load; the cold start's flow is what the operator sets, so it takes no design flow factor.
                units.put(id, HeaterSizing.auto(new HeaterSizing.Load(Math.max(running * DesignBasis.DEFAULT.designFlow(), cold) / 1e6, null), null).size());
                duty = Math.max(running, cold);
            }
            fires.put(id, new HydroUnit.Fire(duty, CrudeUnitPlant.fuel(duty / units.get(id).count())));
        });
        var lines = new LinkedHashMap<String, LineSizing.Size>();
        fresh.sized().lines().forEach((id, line) -> {
            if (line.size() == null) return;
            var other = coked.sized().lines().get(id).size();
            lines.put(id, other != null && area(other) > area(line.size()) ? other : line.size());
        });
        var columns = new TreeMap<String, HydroUnit.Column>();
        plant.columns().forEach((tag, feed) -> columns.put(tag, column(tag, feed, fresh, coked)));
        return new HydroUnit.Sized(units, pumps, lines, fires, columns, products(fresh), products(coked));
    }

    private static HydroUnit.Column column(String column, String stream, Case fresh, Case coked) {
        double water = Math.max(fresh.reading(column, "condenser_water"), coked.reading(column, "condenser_water"));
        var feed = new LinkedHashMap<String, Double>();
        // An amine column's water is its solvent and a sour water column's is its feed, whose ions count as their gases; any other's is the trace a drum leaves in the oil, as its amine, free or bound, is what the
        // absorber's gas carries.
        boolean sour = column.equals(SourWaterUnit.STRIPPER), solvent = sour || com.wormzjl.icheme.science.plant.column.WaterTrays.holdsAmine(MODEL.components(), fresh.stream(stream).amounts());
        for (String id : MODEL.components()) {
            double n = (id.equals("Water") || id.startsWith(TreatingUnit.AMINE)) && !solvent ? 0 : fresh.moles(stream, id);
            if (sour && id.equals(SourWaterUnit.AMMONIA)) n += fresh.tag(stream, "ammonium") / SourWaterUnitSheets.NITROGEN;
            if (sour && id.equals(SourWaterUnit.SULFIDE)) n += fresh.tag(stream, "bisulfide") / SourWaterUnitSheets.SULFUR;
            if (n > 0) feed.put(id, n);
        }
        return new HydroUnit.Column(Math.max(diameter(column, fresh), diameter(column, coked)), fresh.reading(column, "feed_temperature"), feed, water(water));
    }

    /**
     * The share of {@code hot} that goes round the shell of an exchanger of {@code size} when that surface brings {@code in} to {@code out}, clean or behind
     * both sides' design deposits; NaN where the whole of it is not enough.
     */
    static double bypass(Case at, ExchangerSizing.Size size, String hot, String in, String out, boolean fouled) {
        return on(() -> {
            var effluent = at.stream(hot);
            var oil = at.stream(in);
            double duty = at.stream(out).enthalpy() - oil.enthalpy();
            var thermo = thermo();
            var shell = ExchangerRating.side(thermo, effluent, oil.temperature(), effluent.temperature());
            var tube = ExchangerRating.side(thermo, oil, oil.temperature(), effluent.temperature());
            if (fouled) {
                var standard = SheetMetallurgy.standard(thermo);
                double hardness = DesignBasis.DEFAULT.waterHardness();
                shell = shell.fouled(SheetMetallurgy.designFouling(standard, effluent, effluent, thermo, hardness));
                tube = tube.fouled(SheetMetallurgy.designFouling(standard, oil, at.stream(out), thermo, hardness));
            }
            double low = 0, high = 1;
            if (!(ExchangerRating.required(size.type(), tube, shell, duty).area() <= size.surface())) return Double.NaN;
            for (int step = 0; step < 40; step++) {
                double through = (low + high) / 2;
                if (ExchangerRating.required(size.type(), tube, shell.at(through), duty).area() <= size.surface()) high = through;
                else low = through;
            }
            return 1 - high;
        });
    }

    static Map<String, HydroUnit.Product> products(Case at) {
        var out = new LinkedHashMap<String, HydroUnit.Product>();
        for (var stream : at.sheet().streams()) {
            var s = at.stream(stream.id());
            if (stream.to() == null && !s.empty()) out.put(stream.id(), new HydroUnit.Product(s.mass(), s.temperature(), s.pressure(), at.tag(stream.id(), "sulfur") / s.mass()));
        }
        return out;
    }

    static double diameter(String column, Case at) {
        return ((ColumnSizing.Size) at.sized().units().get(column).size()).diameter();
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
            case ValveSizing.Size v -> new double[]{v.bore()};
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
