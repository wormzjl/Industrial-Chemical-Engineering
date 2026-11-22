package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.SurfaceCoking;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The threshold law of {@code surface_coking} (batch 2026-11-16-solute-reaction-system, WP4s, owner's S1 to S7): the
 * benchmark threshold of plan 8.4, the calibration on the game's own properties of the medium crude, the crude's factor, and
 * the window.
 */
class SurfaceCokingTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final Reaction RECORD = CATALOG.reactions().stream().filter(r -> r.id().equals("surface_coking")).findFirst().orElseThrow();
    private static final Reaction.ThresholdDeposit LAW = (Reaction.ThresholdDeposit) RECORD.law();
    /** The reference state of the calibration (S2): the medium crude's oil liquid at 623.15 K and 20 bar, at 1 m/s. */
    private static final double KELVIN = 623.15, PRESSURE = 20e5, SPEED = 1;

    /** The medium crude's oil liquid at the reference state, on the network model. */
    static SurfaceCoking.OilLiquid mediumCrude() {
        var model = FluidTestSupport.networkModel();
        var preset = FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        var state = model.flashTP(KELVIN, PRESSURE, preset.moleFractions().clone(), () -> {});
        var oil = SurfaceCoking.oilLiquid(model, state,model.defaultParticles());
        assertNotNull(oil, "the medium crude holds an oil liquid at 623.15 K and 20 bar");
        return oil;
    }

    @Test void theBenchmarkOilsThresholdIsThreeMetresASecondAt230C() {
        // Plan 8.4's benchmark oil at 3 m/s: Re 25 650, Pr 10, tau_w 14.64 Pa; the ratio R / F of the plan's constants stays.
        double formation = LAW.formation(25650, 10, 503.15), removal = LAW.removal(14.64);
        assertEquals(removal, formation, .005 * formation, "F = R at 3 m/s and 503.15 K");
        assertEquals(2.7652e-9, LAW.removalPerPascal() / LAW.deposition(), 1e-4 * 2.7652e-9, "c / a is the plan's 1.59e-10 / 0.0575");
    }

    @Test void theMediumCrudeReachesFouledInTheFittedTime() {
        var oil = mediumCrude();
        var terms = LAW.terms(oil.density(), SPEED, oil.viscosity(), oil.heatCapacity(), oil.conductivity(), KELVIN);
        double target = FoulingLaw.FOULED / (500 * 3600.0);
        double fitted = target / (Math.pow(terms.reynolds(), -.66) * Math.pow(terms.prandtl(), -.33) * Math.exp(-4811 / KELVIN) - 2.7652e-9 * terms.wallShear());
        System.out.println("WP4S_CALIBRATION density " + oil.density() + " kg/m3, viscosity " + oil.viscosity() + " Pa s, cp " + oil.heatCapacity() + " J/kgK, k " + oil.conductivity()
                + " W/mK; Re " + terms.reynolds() + ", Pr " + terms.prandtl() + ", tau_w " + terms.wallShear() + " Pa; fitted a " + fitted + ", c " + 2.7652e-9 * fitted
                + "; the record's a " + LAW.deposition());
        double hours = FoulingLaw.FOULED / LAW.rate(LAW.scale(500), 1, terms) / 3600;
        assertEquals(500, hours, 5, "FOULED in 500 process hours at the default setting");
        assertEquals(100, FoulingLaw.FOULED / LAW.rate(LAW.scale(100), 1, terms) / 3600, 1, "and in 100 at a setting of 100");
        assertEquals(LAW.deposition(), fitted, 5e-4 * fitted, "the record's constant is the fit to four digits");
    }

    @Test void theFactorFollowsTheAsphaltenesAndCores() {
        assertEquals(.2, LAW.factor(.01, .001, 0), 1e-15, "a light crude: the floor");
        assertEquals(1, LAW.factor(.1, .04, 0), 1e-15, "the medium crude: 1");
        assertEquals(3, LAW.factor(.1, .1, .02), 1e-15, "asphaltenes plus cores 0.12: 3");
        assertEquals(4, LAW.factor(.1, .2, 0), 1e-15, "0.2: the cap");
        assertEquals(0, LAW.factor(0, 0, 0), "a distillate with none of the three: 0");
        assertEquals(.2, LAW.factor(.05, 0, 0), 1e-15, "resins alone: the floor");
    }

    @Test void theWindowAndTheRecordsFields() {
        assertEquals(new Reaction.Window(473, true, false, false), RECORD.window());
        assertEquals("surface_coking-r2", RECORD.revision());
        assertEquals(.02, LAW.referenceBoreMetres()); assertEquals(500, LAW.fittedProcessHours());
        assertEquals(.04, LAW.factorReference()); assertEquals(.2, LAW.factorMinimum()); assertEquals(4, LAW.factorMaximum());
    }
}
