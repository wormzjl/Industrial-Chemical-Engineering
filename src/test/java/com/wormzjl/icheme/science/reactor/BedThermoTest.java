package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The two forms of {@link BedThermo} (K3.2). {@link EngineBedThermo} on the bundled refinery package: a diesel under hydrogen
 * at a hydrotreater's state flashes into its two phases, its PH flash at that enthalpy returns the temperature, an out-of-box
 * state is refused with its reason, and the standard density is the cuts' alone, mixed by volume. {@link FixedBedThermo}, the
 * tests' form: its PH flash returns its TP flash's state and enthalpy.
 */
class BedThermoTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final List<String> COMPOUNDS = List.of("Hydrogen", "HydrogenSulfide", "crude_pc05", "crude_pc06");
    private static final EngineBedThermo THERMO = new EngineBedThermo(FluidTestSupport.model(CATALOG, "icheme:refinery").on(COMPOUNDS, false));

    private static double[] feed() {
        var moles = new double[THERMO.components().size()];
        moles[THERMO.components().indexOf("Hydrogen")] = 30;
        moles[THERMO.components().indexOf("HydrogenSulfide")] = .05;
        moles[THERMO.components().indexOf("crude_pc05")] = 3;
        moles[THERMO.components().indexOf("crude_pc06")] = 2;
        return moles;
    }

    @Test void aDieselUnderHydrogenSplitsAndItsPhFlashReturnsTheTemperature() {
        var tp = assertInstanceOf(Phases.class, THERMO.tp(618.15, 6e6, feed(), NOOP));
        assertTrue(tp.holdsLiquid() && tp.holdsGas(), "two phases at 345 C and 60 bar");
        assertTrue(tp.liquidDensity() > 400 && tp.liquidDensity() < 900, "the oil's density " + tp.liquidDensity());
        assertTrue(tp.gasDensity() > 1 && tp.gasDensity() < 100, "the gas's density " + tp.gasDensity());
        assertTrue(tp.liquidViscosity() > 0 && tp.gasViscosity() > 0, "both viscosities");
        double[] sum = tp.moles(), in = feed();
        for (int i = 0; i < in.length; i++) assertEquals(in[i], sum[i], 1e-12 * in[i] + 1e-15, "component " + i + " in the two phases");
        int h2 = THERMO.components().indexOf("Hydrogen");
        assertTrue(tp.partialPressure(h2) > 4e6, "the gas is mostly hydrogen: " + tp.partialPressure(h2) + " Pa");
        var ph = assertInstanceOf(Phases.class, THERMO.ph(6e6, tp.enthalpy(), feed(), 600, NOOP));
        assertEquals(618.15, ph.kelvin(), .01, "the PH flash at the TP flash's enthalpy");
    }

    @Test void anOutOfBoxStateIsRefusedWithItsReason() {
        var refused = assertInstanceOf(BedThermo.Refused.class, THERMO.tp(618.15, 2e9, feed(), NOOP));
        assertTrue(refused.reason().contains("TP flash"), refused.reason());
    }

    @Test void theStandardDensityIsTheCutsMixedByVolume() {
        var pack = CATALOG.requirePackage("icheme:refinery");
        double m5 = 3 * CATALOG.crackingSpecies("icheme:refinery").stream().filter(s -> s.id().equals("crude_pc05")).findFirst().orElseThrow().molarMass();
        double m6 = 2 * CATALOG.crackingSpecies("icheme:refinery").stream().filter(s -> s.id().equals("crude_pc06")).findFirst().orElseThrow().molarMass();
        double r5 = pack.properties().stream().filter(p -> p.component().equals("crude_pc05")).findFirst().orElseThrow().density();
        double r6 = pack.properties().stream().filter(p -> p.component().equals("crude_pc06")).findFirst().orElseThrow().density();
        assertEquals((m5 + m6) / (m5 / r5 + m6 / r6), THERMO.standardDensity(feed()), 1e-9, "hydrogen and hydrogen sulfide are no cut");
        assertEquals(0, THERMO.standardDensity(new double[THERMO.components().size()]), "no cut: 0");
    }

    @Test void theFixedFormsPhFlashReturnsItsTpFlash() {
        var fixed = FixedBedThermo.diesel();
        var moles = new double[fixed.components().size()];
        for (int i = 0; i < moles.length; i++) moles[i] = 1 + i;
        var tp = assertInstanceOf(Phases.class, fixed.tp(640, 6e6, moles, NOOP));
        var ph = assertInstanceOf(Phases.class, fixed.ph(6e6, tp.enthalpy(), moles, 500, NOOP));
        assertEquals(640, ph.kelvin(), 1e-9);
        assertEquals(tp.enthalpy(), ph.enthalpy(), "the enthalpy asked is the state's");
        assertTrue(tp.holdsGas() && tp.holdsLiquid());
    }
}
