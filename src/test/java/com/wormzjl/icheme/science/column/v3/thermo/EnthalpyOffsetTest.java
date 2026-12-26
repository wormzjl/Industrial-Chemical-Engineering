package com.wormzjl.icheme.science.column.v3.thermo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.material.CoefficientIdealGas;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A property record's {@code enthalpy_offset_j_per_mol} (batch 2026-12-25-amine-absorption, K1): a constant on the
 * ideal-gas enthalpy at the two sites that price a stream, the network's {@link CoefficientIdealGas} and the column's
 * {@link V3PropertyComponent}, and nothing else. A record without one keeps its bits.
 */
final class EnthalpyOffsetTest {
    private static final String PACKAGE = "icheme:refinery";
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final double OFFSET = -30_000;

    private record Bits(String id, double temperature, long network, long column) {}

    /** J/mol, as raw bits, taken on the commit before the field existed (98238351a). */
    private static final List<Bits> BEFORE = List.of(
            new Bits("Methane", 250.0, 0xc09abad94cd5bce6L, 0xc09a46f3af590940L),
            new Bits("Methane", 373.15, 0x40a5df482900deacL, 0x40a5df482900deabL),
            new Bits("Methane", 650.0, 0x40cf0009ee4e55abL, 0x40cf0009ee4e55acL),
            new Bits("crude_pc06", 250.0, 0xc0d06c96928db445L, 0xc0ceefbc5c34d112L),
            new Bits("crude_pc06", 373.15, 0x40dcb31517aaa5feL, 0x40dcb31517aaa5feL),
            new Bits("crude_pc06", 650.0, 0x41060e5625a2ba85L, 0x41060e5625a2ba85L),
            new Bits("HydrogenSulfide", 250.0, 0xc09989af757857c4L, 0xc09989af757857c4L),
            new Bits("HydrogenSulfide", 373.15, 0x40a4512fd7588f6bL, 0x40a4512fd7588f6aL),
            new Bits("HydrogenSulfide", 650.0, 0x40c9563d991e76e5L, 0x40c9563d991e76e4L),
            new Bits("CarbonDioxide", 250.0, 0xc09b01fa6e9ed2fbL, 0xc09b01fa6e9ed2faL),
            new Bits("CarbonDioxide", 373.15, 0x40a69b144707ab9fL, 0x40a69b144707ab9eL),
            new Bits("CarbonDioxide", 650.0, 0x40cdd397ab806c0fL, 0x40cdd397ab806c0eL),
            new Bits("Ethanol", 250.0, 0xc0a72ff51c3aad71L, 0xc0a72ff51c3aad71L),
            new Bits("Ethanol", 373.15, 0x40b4d23d87bff974L, 0x40b4d23d87bff974L),
            new Bits("Ethanol", 650.0, 0x40df441b26f39275L, 0x40df441b26f39274L));

    @Test void aRecordWithoutTheFieldKeepsItsEnthalpyToTheBit() {
        var column = new V3CatalogPropertyPackage(CATALOG, PACKAGE);
        var pack = CATALOG.requirePackage(PACKAGE);
        for (var b : BEFORE) {
            int i = pack.components().indexOf(b.id);
            assertNull(pack.properties().get(i).enthalpyOffset(), b.id);
            assertEquals(b.network, Double.doubleToRawLongBits(CoefficientIdealGas.of(CATALOG, PACKAGE, b.id).enthalpy(b.temperature)), "network " + b);
            assertEquals(b.column, Double.doubleToRawLongBits(column.component(i).idealGasEnthalpy(b.temperature)), "column " + b);
        }
    }

    /** Ethanol with the field: that much less at every temperature, past the fit's ends too; Cp and entropy are the same bits. */
    @Test void theOffsetShiftsTheEnthalpyAtBothSitesAndNoOtherIdealGasFunction() {
        var shifted = shifted(OFFSET);
        var before = CoefficientIdealGas.of(CATALOG, PACKAGE, "Ethanol");
        var after = CoefficientIdealGas.of(shifted, PACKAGE, "Ethanol");
        int i = CATALOG.requirePackage(PACKAGE).components().indexOf("Ethanol");
        var columnBefore = new V3CatalogPropertyPackage(CATALOG, PACKAGE).component(i);
        var columnAfter = new V3CatalogPropertyPackage(shifted, PACKAGE).component(i);
        for (double t : new double[] {150, 298.15, 393.15, 1000}) {
            assertEquals(before.enthalpy(t) + OFFSET, after.enthalpy(t), 0, "network at " + t);
            assertEquals(columnBefore.idealGasEnthalpy(t) + OFFSET, columnAfter.idealGasEnthalpy(t), 0, "column at " + t);
            assertEquals(before.heatCapacity(t), after.heatCapacity(t), 0);
            assertEquals(before.entropy(t, 2e5), after.entropy(t, 2e5), 0);
            assertEquals(columnBefore.idealGasHeatCapacity(t), columnAfter.idealGasHeatCapacity(t), 0);
        }
    }

    /** A liquid mixture on the column's model: the enthalpy falls by the mole fraction times the offset, the fugacities stay. The network's half is in {@code AmineRecordsTest}: this task's classpath has no network model. */
    @Test void aMixturesFugacitiesDoNotReadIt() {
        var plain = CATALOG.restrict(PACKAGE, List.of("N-hexane", "Ethanol"));
        var shifted = shifted(OFFSET).restrict(PACKAGE, List.of("N-hexane", "Ethanol"));
        double t = 330, p = 3e5;
        double[] z = {0.4, 0.6};
        var columnBefore = column(plain, t, p, z);
        var columnAfter = column(shifted, t, p, z);
        for (int i = 0; i < 2; i++) assertEquals(columnBefore.logFugacityCoefficient(i), columnAfter.logFugacityCoefficient(i), 0);
        assertEquals(columnBefore.molarEnthalpyJoulesPerMol() + 0.6 * OFFSET, columnAfter.molarEnthalpyJoulesPerMol(), 1e-7);
    }

    @Test void theFieldNeedsAFiniteNumberAndAFit() {
        assertThrows(IllegalArgumentException.class, () -> edited(r -> r.addProperty("enthalpy_offset_j_per_mol", "low")));
        assertThrows(IllegalArgumentException.class, () -> edited(r -> { r.addProperty("enthalpy_offset_j_per_mol", OFFSET); r.remove("ideal_gas_cp"); }));
    }

    private static V3FugacityResult column(MaterialCatalog catalog, double t, double p, double[] z) {
        return MaterialRuntime.with(catalog, PACKAGE, () -> {
            var thermo = V3PengRobinsonThermo.fromRegisteredPackage(PACKAGE);
            return thermo.fugacity(t, p, z, Root.LIQUID, thermo.newWorkspace());
        });
    }

    private static MaterialCatalog shifted(double offset) { return edited(r -> r.addProperty("enthalpy_offset_j_per_mol", offset)); }

    private static MaterialCatalog edited(java.util.function.Consumer<com.google.gson.JsonObject> edit) {
        var resources = new LinkedHashMap<>(CATALOG.resources());
        String path = "data/icheme/materials/properties/chemsep_ethanol.json";
        var record = JsonParser.parseString(resources.get(path)).getAsJsonObject();
        edit.accept(record);
        resources.put(path, record.toString());
        return MaterialCatalog.parse(resources);
    }
}
