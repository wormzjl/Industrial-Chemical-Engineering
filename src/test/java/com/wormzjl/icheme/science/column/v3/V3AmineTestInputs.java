package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.material.AmineTestCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.List;
import java.util.function.Supplier;

/** Aqueous amine columns on {@link AmineTestCatalog} (packages C2 and C4 of batch 2026-12-25-amine-absorption). */
public final class V3AmineTestInputs {
    static final List<String> GASES = List.of("CarbonDioxide", "HydrogenSulfide", "Methane");

    /** An amine solution by its strength; {@code grams} is the amine's molar mass. */
    public record Solvent(String amine, double massFraction, double grams) {
        /** The apparent amounts on {@link #basis} of a kilogram with these loadings, mol per mol of amine. */
        public double[] moles(double carbonDioxide, double hydrogenSulfide, double methane) {
            double molesOfAmine = 1000.0 * massFraction / grams;
            return new double[] {1000.0 * (1.0 - massFraction) / 18.0153, molesOfAmine, molesOfAmine * carbonDioxide,
                    molesOfAmine * hydrogenSulfide, molesOfAmine * methane};
        }

        public V3ComponentBasis basis() {
            return new V3ComponentBasis(java.util.stream.Stream.concat(java.util.stream.Stream.of("Water", amine), GASES.stream()).toList());
        }
    }

    public static final Solvent MEA = new Solvent("Monoethanolamine", 0.30, 61.083);
    public static final Solvent DEA = new Solvent("Diethanolamine", 0.30, 105.136);

    private V3AmineTestInputs() {}

    /**
     * The regenerator of the plan's check M5 at total reflux: {@code kilograms} per second of loaded solvent with these
     * loadings, a condenser at 50 °C.
     */
    public static V3ColumnInput regenerator(Solvent solvent, double kilograms, double carbonDioxide, double hydrogenSulfide,
            double feedKelvin, int trays, int feedTray, double topPascal, double dutyWatts) {
        double[] flows = solvent.moles(carbonDioxide, hydrogenSulfide, 0.0);
        for (int component = 0; component < flows.length; component++) flows[component] *= kilograms;
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, AmineTestCatalog.PACKAGE_ID, "icheme:amine_solution", solvent.basis(),
                flows, feedKelvin, trays, feedTray, topPascal, 700.0, List.of(
                        new V3ColumnSpecification.CondenserOutletTemperature(323.15), new V3ColumnSpecification.TotalReflux(),
                        new V3ColumnSpecification.ReboilerDuty(dutyWatts)), List.of(), List.of(), List.of(),
                V3ColumnInput.PRESCRIBED_DROP_DIAMETER, 0.0, new V3Chemistry(solvent.amine(), 0.0));
    }

    /** {@code body} inside the test catalog, as a column's calculation is. */
    public static <T> T in(Supplier<T> body) {
        return MaterialRuntime.with(AmineTestCatalog.catalog(), AmineTestCatalog.PACKAGE_ID, body);
    }
}
