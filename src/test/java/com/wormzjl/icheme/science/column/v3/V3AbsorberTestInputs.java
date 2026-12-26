package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.List;

/** Absorbers on the bundled refinery package (package A1 of batch 2026-12-25-amine-absorption): a solvent on tray one, a gas under the last. */
final class V3AbsorberTestInputs {
    static final String MEA = "Monoethanolamine", DEA = "Diethanolamine", MDEA = "Methyldiethanolamine";
    static final String CO2 = "CarbonDioxide", H2S = "HydrogenSulfide";
    /** Pa per tray. */
    static final double DROP = 700;

    private V3AbsorberTestInputs() {}

    /** Amounts in mol/s of water, amine, carbon dioxide, hydrogen sulfide, methane, hydrogen and nitrogen; the axis holds those above zero. */
    static double[] flows(double water, double amine, double carbonDioxide, double hydrogenSulfide, double methane, double hydrogen, double nitrogen) {
        return new double[] {water, amine, carbonDioxide, hydrogenSulfide, methane, hydrogen, nitrogen};
    }

    static V3ColumnInput amine(String amine, double[] lean, double leanCelsius, double[] gas, double gasCelsius, int trays, double bar) {
        var axis = List.of("Water", amine, CO2, H2S, "Methane", "Hydrogen", "Nitrogen");
        var held = new ArrayList<Integer>();
        for (int c = 0; c < axis.size(); c++) if (lean[c] + gas[c] > 0) held.add(c);
        return absorber(new V3ComponentBasis(held.stream().map(axis::get).toList()), held.stream().mapToDouble(c -> lean[c]).toArray(), leanCelsius,
                held.stream().mapToDouble(c -> gas[c]).toArray(), gasCelsius, trays, bar, DROP, new V3Chemistry(amine, 0));
    }

    /** The recycle gas of a hydrotreater, 1000 mol/s at 50 bar with 3 % of hydrogen sulfide, on 27 kg/s of 45 wt% MDEA; 10 trays. */
    static V3ColumnInput recycleGas(double carbonDioxide) {
        return amine(MDEA, flows(824, 102, 0, 0.51, 0, 0, 0), 50, flows(0, 0, carbonDioxide, 30, 100, 870, 0), 45, 10, 50);
    }

    /** Nitrogen with 10 % of carbon dioxide, 100 mol/s at 2 bar, on 30 wt% MEA at a loading of 0.20; 20 trays. */
    static V3ColumnInput flueGas() {
        return amine(MEA, flows(312.6, 39.5, 7.9, 0, 0, 0, 0), 45, flows(0, 0, 10, 0, 0, 0, 90), 40, 20, 2);
    }

    /** Methane 90 and propane 10 mol/s against 50 mol/s of an oil cut of 132 g/mol at 30 °C and 20 bar on 8 trays, no chemistry. */
    static V3ColumnInput oil() {
        var axis = MaterialRuntime.current().requirePackage(V3AmineTestInputs.PACKAGE_ID).components();
        double[] oil = new double[axis.size()], gas = new double[axis.size()];
        oil[axis.indexOf("crude_pc03")] = 50;
        gas[axis.indexOf("Methane")] = 90;
        gas[axis.indexOf("Propane")] = 10;
        // The cubic package's own limit is 20 bar, so the trays take no drop.
        return absorber(new V3ComponentBasis(axis), oil, 30, gas, 30, 8, 20, 0, null);
    }

    static V3ColumnInput absorber(V3ComponentBasis basis, double[] solvent, double solventCelsius, double[] gas, double gasCelsius, int trays, double bar,
            double dropPascal, V3Chemistry chemistry) {
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, V3AmineTestInputs.PACKAGE_ID, "icheme:absorber", basis, solvent, 273.15 + solventCelsius,
                trays, 1, bar * 1e5, dropPascal, List.of(new V3ColumnSpecification.Absorber()), List.of(), List.of(), List.of(),
                V3ColumnInput.PRESCRIBED_DROP_DIAMETER, 0, chemistry, List.of(new V3FeedSpec(trays + 1, 273.15 + gasCelsius, gas)));
    }

    /** These efficiencies of carbon dioxide and hydrogen sulfide on every tray, for the gases the request holds. */
    static V3ColumnInput with(V3ColumnInput input, double carbonDioxide, double hydrogenSulfide) {
        var ids = new ArrayList<>(List.of(CO2, H2S));
        ids.retainAll(input.componentBasis().componentIds());
        double[] values = ids.stream().mapToDouble(id -> id.equals(CO2) ? carbonDioxide : hydrogenSulfide).toArray();
        return input.withTrayEfficiencies(V3TrayEfficiencies.uniform(ids, input.stageCount(), values));
    }
}
