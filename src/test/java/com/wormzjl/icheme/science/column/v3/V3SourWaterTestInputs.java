package com.wormzjl.icheme.science.column.v3;

import java.util.List;

/** Sour water strippers on the bundled refinery package (package C2b of batch 2026-12-25-amine-absorption). */
public final class V3SourWaterTestInputs {
    static final int WATER = 0, AMMONIA = 1, HYDROGEN_SULFIDE = 2, CARBON_DIOXIDE = 3, METHANE = 4;
    static final V3ComponentBasis BASIS = new V3ComponentBasis(List.of("Water", "Ammonia", "HydrogenSulfide", "CarbonDioxide", "Methane"));
    static final double WATER_KG_PER_MOL = 0.0180153;

    private V3SourWaterTestInputs() {}

    /** Amounts on {@link #BASIS} of a kilogram of water with these totals, mol. */
    public static double[] moles(double ammonia, double hydrogenSulfide, double carbonDioxide, double methane) {
        return new double[] {1 / WATER_KG_PER_MOL, ammonia, hydrogenSulfide, carbonDioxide, methane};
    }

    /** The reference: 10 kg/s of water with 0.30 mol/kg of ammonia and 0.20 of hydrogen sulfide at 95 °C onto tray 2 of 10. */
    public static V3ColumnInput reference(double megawatts) {
        return stripper(moles(0.30, 0.20, 0, 0), 95, 10, 1.6, megawatts, V3Chemistry.sourWater(0, 0));
    }

    /** 10 kg/s of water with {@code perKilogram} onto tray 2, a condenser at 85 °C that returns all it condenses. */
    /** The reference at 3 MW with its condenser at {@code kelvin}. */
    public static V3ColumnInput condensedAt(double kelvin) {
        return reference(3).copy().specification(new V3ColumnSpecification.CondenserOutletTemperature(kelvin)).build();
    }

    public static V3ColumnInput stripper(double[] perKilogram, double feedCelsius, int trays, double bar, double megawatts, V3Chemistry chemistry) {
        double[] flows = perKilogram.clone();
        for (int c = 0; c < flows.length; c++) flows[c] *= 10;
        return new V3ColumnInput(V3ColumnInput.SCHEMA_VERSION, V3AmineTestInputs.PACKAGE_ID, "icheme:sour_water", BASIS, flows, 273.15 + feedCelsius,
                trays, 2, bar * 1e5, 700, List.of(new V3ColumnSpecification.CondenserOutletTemperature(358.15), new V3ColumnSpecification.TotalReflux(),
                        new V3ColumnSpecification.ReboilerDuty(megawatts * 1e6)), List.of(), List.of(), List.of(),
                V3ColumnInput.PRESCRIBED_DROP_DIAMETER, 0, chemistry);
    }
}
