package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnSpecification;
import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.column.v3.V3FeedSpec;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.ArrayList;
import java.util.List;

/**
 * An absorber in a plant (package A2 of batch 2026-12-25-amine-absorption) on the network's own list: a diesel hydrotreater's loop gas of
 * 265 mol/s at 47 bar and 45 °C with 0.58 % of hydrogen sulfide, on 1.35 kg/s of 45 wt% methyldiethanolamine at a loading of 0.005 and
 * 50 °C, 15 trays of 1 m; and a lean oil against a light gas.
 */
public record AbsorberTestCase(V3ColumnInput design, double[] gas, double gasKelvin, double[] solvent, double solventKelvin, String amine) {
    public static final FluidThermodynamics WORLD = FluidThermodynamics.forNetwork(MaterialCatalog.bundled(), "icheme:refinery");
    public static final List<String> AXIS = WORLD.components();
    public static final String MDEA = "Methyldiethanolamine", H2S = "HydrogenSulfide";

    /** mol/s on the world list. */
    static double[] moles(Object... pairs) {
        double[] out = new double[AXIS.size()];
        for (int i = 0; i < pairs.length; i += 2) out[AXIS.indexOf((String) pairs[i])] += ((Number) pairs[i + 1]).doubleValue();
        return out;
    }

    /** {@code kilograms} per second of 45 wt% solvent at a loading of 0.005, as the network carries it at 50 °C. */
    static double[] lean(double kilograms) {
        double amine = .45 * kilograms / WORLD.molecularWeight(AXIS.indexOf(MDEA)), water = .55 * kilograms / WORLD.molecularWeight(AXIS.size() - 1);
        return WaterTrays.on(AXIS).network(moles("Water", water, MDEA, amine, H2S, .005 * amine), 323.15, com.wormzjl.icheme.science.column.v3.V3Chemistry.WATER);
    }

    /** The diesel unit's treating. */
    public static AbsorberTestCase treater() {
        double[] gas = moles("Hydrogen", 262.0, "Methane", 0.8, H2S, 1.528, "Water", 0.65), lean = lean(1.35);
        return new AbsorberTestCase(design(47e5, 15, 1, 700, MDEA, gas, 318.15, WaterTrays.on(AXIS).apparent(lean), 323.15), gas, 318.15, lean, 323.15, MDEA);
    }

    /** Methane 90 and propane 10 mol/s against 50 mol/s of an oil cut at 30 °C and 19 bar on 8 trays. */
    public static AbsorberTestCase oil() {
        double[] gas = moles("Methane", 90, "Propane", 10), oil = moles("crude_pc03", 50);
        return new AbsorberTestCase(design(19e5, 8, 1.2, 700, null, gas, 303.15, oil, 303.15), gas, 303.15, oil, 303.15, null);
    }

    static V3ColumnInput design(double top, int trays, double diameter, double drop, String amine, double[] gas, double gasKelvin, double[] apparent, double solventKelvin) {
        var ids = new ArrayList<String>();
        var up = new ArrayList<Double>();
        var down = new ArrayList<Double>();
        for (int i = 0; i < AXIS.size(); i++) if (gas[i] + apparent[i] > 0) {
            ids.add(AXIS.get(i));
            up.add(gas[i]);
            down.add(apparent[i]);
        }
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, "icheme:refinery", "icheme:absorber", new V3ComponentBasis(ids), down.stream().mapToDouble(Double::doubleValue).toArray(), solventKelvin, trays, 1,
                top, drop, List.of(new V3ColumnSpecification.Absorber()), List.of(), List.of(), List.of(), diameter, 0, amine == null ? null : V3Chemistry.WATER,
                List.of(new V3FeedSpec(trays + 1, gasKelvin, up)));
    }

    /** J/mol of {@code moles} at {@code kelvin} and {@code pascal}. */
    static double enthalpy(double[] moles, double kelvin, double pascal) {
        return WORLD.flashTP(kelvin, pascal, moles.clone(), () -> {}).enthalpy() / java.util.Arrays.stream(moles).sum();
    }

    public Setpoints setpoints() {
        double kilograms = 0;
        for (int i = 0; i < solvent.length; i++) kilograms += solvent[i] * WORLD.molecularWeight(i);
        return Setpoints.absorber(java.util.Arrays.stream(gas).sum(), kilograms);
    }

    /** The solve of this gas and solvent, {@code dirt} in the solvent, on what a solve before left. */
    public ColumnSolve.Outcome solve(SolventFoaming.Dirt dirt, com.wormzjl.icheme.science.column.v3.V3AbsorberRun.Lagged last) {
        double bottom = ColumnSolve.Job.stagePressure(design, design.stageCount() + 1);
        var taken = new ColumnSolve.Taken(gas, enthalpy(gas, gasKelvin, bottom), List.of(), 0, dirt, new ColumnSolve.Taken.Solvent(solvent, enthalpy(solvent, solventKelvin, design.topPressurePascal())));
        return ColumnSolve.run(ColumnSolve.Job.absorber(DriftBands.Trigger.START, design, setpoints(), taken, bottom, design.topPressurePascal(), last), WORLD.on(List.of("Hydrogen")), 1, () -> {});
    }

    public AbsorberTestCase with(double[] gas, double[] solvent) {
        return new AbsorberTestCase(design, gas, gasKelvin, solvent, solventKelvin, amine);
    }
}
