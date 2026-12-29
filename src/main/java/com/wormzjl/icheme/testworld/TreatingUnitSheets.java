package com.wormzjl.icheme.testworld;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.column.WaterTrays;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The process simulator's sheet of U-600, the reaction test world's amine regeneration unit (batch 2026-12-25-amine-absorption, T1.1): its tags,
 * streams and set points in {@link TreatingUnit}. The rich solvent of the three absorbers comes as one feed, and the lean solvent leaves in three
 * streams, one to each of them, so the sheet has no recycle but the heat of the lean solvent.
 */
public final class TreatingUnitSheets {
    private TreatingUnitSheets() {}

    /** kg/mol of the amine, of water. */
    private static final double AMINE_MASS = .119163, WATER_MASS = .0180153;

    /**
     * U-600: the rich solvent is flashed in D-601, heated by the lean solvent in E-601 and stripped in T-601; the lean solvent gives its heat back, is
     * cooled by air in A-601 and collects in D-602 with the water the acid gas took, and three pumps lift it to the absorbers.
     */
    public static Flowsheet treating(MaterialCatalog catalog) {
        var s = new HydroUnitSheets.Sheet();
        s.feed(TreatingUnit.RICH, TreatingUnit.FLASH_DRUM, "in", rich(catalog));
        s.unit(TreatingUnit.FLASH_DRUM, "drum", 60, 60, HydroUnitSheets.drum(TreatingUnit.FLASH_PRESSURE));
        s.stream(TreatingUnit.FLASH_GAS, TreatingUnit.FLASH_DRUM, "gas", null, null);
        s.stream(TreatingUnit.SKIMMED_OIL, TreatingUnit.FLASH_DRUM, "oil", null, null);

        s.unit(TreatingUnit.EXCHANGER, "exchanger", 190, 130, HydroUnitSheets.exchanger(TreatingUnit.FEED_PREHEAT, .3e5, .5e5));
        s.unit(TreatingUnit.REGENERATOR, "column", 340, 40, column(1));
        s.stream("rich 1", TreatingUnit.FLASH_DRUM, "water", TreatingUnit.EXCHANGER, "tube_a");
        s.stream(TreatingUnit.COLUMN_FEED, TreatingUnit.EXCHANGER, "tube_b", TreatingUnit.REGENERATOR, ColumnUnit.FEED);
        s.stream(TreatingUnit.ACID_GAS, TreatingUnit.REGENERATOR, ColumnUnit.OVERHEAD, null, null);
        s.feed(TreatingUnit.STEAM, TreatingUnit.REGENERATOR, "reboiler_a", water(TreatingUnit.STEAM_TEMPERATURE, TreatingUnit.STEAM_PRESSURE, TreatingUnit.STEAM_FLOW / WATER_MASS));
        s.stream(TreatingUnit.CONDENSATE, TreatingUnit.REGENERATOR, "reboiler_b", null, null);

        s.unit(TreatingUnit.LEAN_COOLER, "cooler", 100, 260, HydroUnitSheets.cooler(TreatingUnit.LEAN_TEMPERATURE, .2e5));
        s.unit(TreatingUnit.MAKEUP_MIXER, "mixer", 190, 300, "{\"inlets\":2}");
        s.unit(TreatingUnit.SURGE_DRUM, "drum", 260, 290, HydroUnitSheets.drum(TreatingUnit.SURGE_PRESSURE));
        s.guess("lean 1", TreatingUnit.REGENERATOR, ColumnUnit.BOTTOMS, TreatingUnit.EXCHANGER, "shell_a",
                solvent(catalog, TreatingUnit.SOLVENT_FLOW, TreatingUnit.LEAN_LOADING, 0, 0, TreatingUnit.LEAN_BOILS, TreatingUnit.COLUMN_PRESSURE + TreatingUnit.TRAYS * HydroUnit.TRAY_DROP));
        s.stream("lean 2", TreatingUnit.EXCHANGER, "shell_b", TreatingUnit.LEAN_COOLER, "a");
        s.stream("lean 3", TreatingUnit.LEAN_COOLER, "b", TreatingUnit.MAKEUP_MIXER, "in/1");
        s.feed(TreatingUnit.WATER_MAKEUP, TreatingUnit.MAKEUP_MIXER, "in/2", water(HydroUnit.SUPPLY_TEMPERATURE, TreatingUnit.SUPPLY_PRESSURE, TreatingUnit.WATER_LOST));
        s.stream("lean 4", TreatingUnit.MAKEUP_MIXER, "out", TreatingUnit.SURGE_DRUM, "in");

        // The splitter is the sheet's: in the plant the three pumps' suctions leave one line.
        var shares = new StringBuilder();
        for (var pump : TreatingUnit.LEAN_PUMPS) {
            shares.append(shares.isEmpty() ? "" : ",").append("{\"id\":\"").append(pump.tag()).append('"');
            // A splitter's last outlet takes the rest.
            if (pump != TreatingUnit.LEAN_PUMPS.getLast()) shares.append(",\"share\":").append(pump.flow() / TreatingUnit.SOLVENT_FLOW);
            shares.append('}');
        }
        s.unit(TreatingUnit.LEAN_SPLIT, "splitter", 360, 320, "{\"outlets\":[" + shares + "]}");
        s.stream(TreatingUnit.LEAN, TreatingUnit.SURGE_DRUM, "water", TreatingUnit.LEAN_SPLIT, "in");
        int y = 260;
        for (var pump : TreatingUnit.LEAN_PUMPS) {
            s.unit(pump.tag(), "pump", 440, y, HydroUnitSheets.outlet(pump.discharge()));
            s.stream(pump.suction(), TreatingUnit.LEAN_SPLIT, "out/" + pump.tag(), pump.tag(), "in");
            s.stream(pump.lean(), pump.tag(), "out", null, null);
            y += 60;
        }
        // Size all proposes a drum without a boot where no oil comes, and a standing receiver: the boot parts the oil that may come, and the rig's receiver lies.
        return s.build(catalog, List.of(), FlowsheetSolver.Settings.DEFAULT, SizingFacts.NONE.with(TreatingUnit.FLASH_DRUM, chosen(TreatingUnit.FLASH_DRUM_SIZE)).with(TreatingUnit.RECEIVER, chosen(TreatingUnit.RECEIVER_SIZE))
                .with(TreatingUnit.KETTLE, HydroUnitSheets.kept(null, TreatingUnit.KETTLE_SIZE)).with(TreatingUnit.LEAN_COOLER, HydroUnitSheets.kept(UnitType.AIR_COOLER, TreatingUnit.COOLER_SIZE)));
    }

    private static SizingFacts.UnitFacts chosen(DrumSizing.Size size) {
        return new SizingFacts.UnitFacts(SizingFacts.Mode.FIXED, size.type(), size, null, new JsonObject(), new JsonObject());
    }

    /** T-601's settings at {@code share} of the sheet's reboiler duty, which a running column holds per mole of its feed; its diameter still to size. */
    static String column(double share) {
        return "{\"assay\":\"\",\"condensate\":\"RETURNED\",\"stages\":" + TreatingUnit.TRAYS + ",\"feed_stage\":" + TreatingUnit.FEED_TRAY + ",\"top_pressure\":" + TreatingUnit.COLUMN_PRESSURE + ",\"stage_drop\":" + HydroUnit.TRAY_DROP
                + ",\"diameter\":2.5,\"condenser\":\"EXCHANGER\",\"condenser_temperature\":" + TreatingUnit.CONDENSER_TEMPERATURE + ",\"reboiler_duty\":" + share * TreatingUnit.REBOILER_DUTY
                + ",\"reboiler_drop\":0.1e5,\"draws\":[],\"steam\":[],\"pumparounds\":[]}";
    }

    /**
     * What the three absorbers send, as one stream: their solvent with the hydrogen sulfide, the hydrogen and the water it took, the sulfide bound to its
     * amine as the network carries it.
     */
    static Flowsheet.Feed rich(MaterialCatalog catalog) {
        double amine = TreatingUnit.SOLVENT_FLOW * TreatingUnit.AMINE_SHARE / AMINE_MASS;
        return solvent(catalog, TreatingUnit.SOLVENT_FLOW, TreatingUnit.LEAN_LOADING + TreatingUnit.SULFIDE_TAKEN / amine, TreatingUnit.WATER_TAKEN, TreatingUnit.HYDROGEN_TAKEN, TreatingUnit.RICH_TEMPERATURE, TreatingUnit.RICH_PRESSURE);
    }

    /** The lean solvent of the absorber {@code pump} feeds, as the pump sends it. */
    static Flowsheet.Feed lean(MaterialCatalog catalog, TreatingUnit.LeanPump pump) {
        return solvent(catalog, pump.flow(), TreatingUnit.LEAN_LOADING, 0, 0, TreatingUnit.LEAN_TEMPERATURE, pump.discharge());
    }

    /** {@code flow} kg/s of solvent at {@code loading}, mol of hydrogen sulfide per mol of amine, with {@code water} and {@code hydrogen} beside its own, mol/s. */
    private static Flowsheet.Feed solvent(MaterialCatalog catalog, double flow, double loading, double water, double hydrogen, double temperature, double pressure) {
        var axis = FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog)).components();
        double[] apparent = new double[axis.size()];
        double amine = flow * TreatingUnit.AMINE_SHARE / AMINE_MASS;
        apparent[axis.indexOf(TreatingUnit.AMINE)] = amine;
        apparent[axis.indexOf("Water")] = flow * (1 - TreatingUnit.AMINE_SHARE) / WATER_MASS + water;
        apparent[axis.indexOf("HydrogenSulfide")] = loading * amine;
        double[] moles = WaterTrays.on(catalog, axis).network(apparent, temperature, com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
        moles[axis.indexOf("Hydrogen")] = hydrogen;
        var out = new LinkedHashMap<String, Double>();
        for (int c = 0; c < moles.length; c++) if (moles[c] > 0) out.put(axis.get(c), moles[c]);
        return new Flowsheet.Feed(temperature, pressure, out, List.of(), new JsonObject(), null);
    }

    /** Fresh solution, mol per mole, as its supply holds it: {@link TreatingUnit#AMINE_SHARE} of amine by mass in water. */
    static Map<String, Double> solution() {
        double amine = TreatingUnit.AMINE_SHARE / AMINE_MASS, water = (1 - TreatingUnit.AMINE_SHARE) / WATER_MASS;
        return Map.of(TreatingUnit.AMINE, amine / (amine + water), "Water", water / (amine + water));
    }

    private static Flowsheet.Feed water(double temperature, double pressure, double flow) {
        return new Flowsheet.Feed(temperature, pressure, Map.of("Water", flow), List.of());
    }
}
