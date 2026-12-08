package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.equipment.ExchangerType;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.integrity.FoulingLaw;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A heat side's fouling deposit in its laws (batch 2026-11-16-fouling-corrosion, WP5, plan section 3.2): the films behind the
 * deposit in series, {@code h' = h/(1 + h Rf)}, the passage narrowed by twice its thickness, each against the plan's table; a
 * clean side's laws the same instances or equal values, bit for bit.
 */
class FoulingEffectTest {
    /** The plan's table: Rf, then the liquid (the reference liquid's since D15), two-phase and gas films behind it, the thickness (m) and the drop's ratio on a 20 mm passage. */
    private static final double[][] TABLE = {
            {0, 5000, 5000, 100, 0, 1.00},
            {.0002, 2500, 2500, 98, .0002, 1.11},
            {.0005, 1429, 1429, 95, .0005, 1.29},
            {.001, 833, 833, 91, .001, 1.69},
            {.002, 455, 455, 83, .002, 3.05}};

    @Test
    void filmsBehindTheDepositFollowThePlansTable() {
        var clean = HeatCurve.Films.DEFAULT;
        assertSame(clean, clean.fouled(0), "a clean side keeps its films, the same instance");
        for (var row : TABLE) {
            var fouled = clean.fouled(row[0]);
            assertEquals(row[1], fouled.liquid(), .005 * row[1], "liquid at " + row[0]);
            assertEquals(row[2], fouled.twoPhase(), .005 * row[2], "two-phase at " + row[0]);
            assertEquals(row[3], fouled.gas(), .005 * row[3], "gas at " + row[0]);
        }
        assertThrows(IllegalArgumentException.class, () -> clean.fouled(-1e-4));
        assertThrows(IllegalArgumentException.class, () -> clean.fouled(Double.NaN));
    }

    @Test
    void theDepositNarrowsThePassageAndRaisesItsDrop() {
        var clean = new PipeResistance.Geometry(6, .02, HeatSides.TUBE_ROUGHNESS, 1.5, 100);
        assertSame(clean, clean.narrowed(0));
        for (var row : TABLE) {
            var fouled = clean.narrowed(FoulingLaw.thickness(row[0]));
            assertEquals(row[4], FoulingLaw.thickness(row[0]), 1e-15);
            assertEquals(.02 - 2 * row[4], fouled.diameter(), 1e-15);
            assertEquals(clean.length(), fouled.length());
            assertEquals(clean.channels(), fouled.channels());
            // At the same flow, a fully rough turbulent drop scales as d^-5.
            assertEquals(row[5], Math.pow(clean.diameter() / fouled.diameter(), 5), .01, "drop ratio at " + row[0]);
        }
        // Never below half the clean bore: a thin shell-side passage keeps a channel.
        var thin = new PipeResistance.Geometry(1, .003, 0, 0);
        assertEquals(.0015, thin.narrowed(FoulingLaw.thickness(FoulingLaw.CAP)).diameter(), 1e-15);
    }

    @Test
    void eachHeatLawReadsTheDepositOnItsProcessSide() {
        // 0.0005 m²K/W: 10 steps of 5e-5 since D14 (5 of 1e-4 before).
        double area = 450, rf = 10 * FoulingLaw.STEP;
        // An exchanger's side: its films behind the deposit.
        var clean = (HeatSide) HeatSides.heatSide(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, area, 0, 0, 7, null, ExchangerType.STANDARD);
        var atZero = (HeatSide) HeatSides.heatSide(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, area, 0, 0, 7, null, ExchangerType.STANDARD, 0);
        assertEquals(clean, atZero);
        assertSame(HeatCurve.Films.DEFAULT, atZero.films());
        var fouled = (HeatSide) HeatSides.heatSide(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, area, 0, 0, 7, null, ExchangerType.STANDARD, rf);
        assertEquals(HeatCurve.Films.DEFAULT.fouled(rf), fouled.films());
        assertNotEquals(clean.shape(), fouled.shape(), "a new level is a new shape: its island compiles again");
        // An air cooler: the tubes' process films behind the deposit, in series with the air.
        var air = (AirCooled) HeatSides.heatSide(HeatSides.Unit.AIR_COOLER, HeatSides.Side.PROCESS, area, 1, 0, 0, null, ExchangerType.STANDARD, 0);
        assertSame(HeatSides.AIR, air.air());
        var dirty = (AirCooled) HeatSides.heatSide(HeatSides.Unit.AIR_COOLER, HeatSides.Side.PROCESS, area, 1, 0, 0, null, ExchangerType.STANDARD, rf);
        assertEquals(1428.57, dirty.air().process().liquid(), .01);
        assertEquals(air.draught(), dirty.draught());
        assertTrue(dirty.films().wallLiquid() < air.films().wallLiquid());
        assertEquals(HeatSides.airFilms(1, rf), dirty.films());
        assertEquals(HeatSides.airFilms(1), HeatSides.airFilms(1, 0));
        // A convection coil: 1/U' = 1/U + Rf on its overall coefficient (54.9 W/m²K: 53.4 at 5 steps).
        var coil = (ConvectionCoil) HeatSides.heatSide(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.CONVECTION, area, 1, 600, 3, null, ExchangerType.STANDARD, 0);
        var sooted = (ConvectionCoil) HeatSides.heatSide(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.CONVECTION, area, 1, 600, 3, null, ExchangerType.STANDARD, rf);
        assertEquals(coil.conductance() / (1 + coil.conductance() / area * rf), sooted.conductance(), 1e-9 * coil.conductance());
        assertEquals(53.44, sooted.conductance() / area, .01);
        // A radiant coil's heat is its burners': the deposit moves no heat there (it acts on the passage alone).
        assertEquals(HeatSides.heatSide(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.RADIANT, area, 1, 600, 3, null, ExchangerType.STANDARD, 0),
                HeatSides.heatSide(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.RADIANT, area, 1, 600, 3, null, ExchangerType.STANDARD, rf));
    }

    @Test
    void aFouledAirCoolerRoundTripsItsAirAndItsFilmsMarchLessHeat() {
        var air = HeatSides.AIR.fouled(.001);
        assertSame(HeatSides.AIR, HeatSides.AIR.fouled(0));
        assertEquals(new AirCooled.Air(air.temperature(), air.barePerFace(), air.film(), air.capacity(), air.natural(), HeatCurve.Films.DEFAULT.fouled(.001)), air);
        // A liquid film of 5000 behind 1 m²K/kW leaves 833: less conductance per face at every draught.
        for (double draught : new double[]{.25, .6, 1}) assertTrue(air.films(draught).liquid() < HeatSides.AIR.films(draught).liquid());
    }

    /**
     * Scale by hardness (batch 2026-12-04-steam-generation, plan 3.7 table): condensate, intake water once through, tower water at
     * 2.5 and 5 cycles, end values on the cool and the warm row; FOULED is 0.0005. The key is the temperature given (S5): 30 °C
     * water on a 70 °C wall lays the warm row; a side that boils dry ends at the cap times its hardness share (S3).
     */
    @Test
    void hardnessScalesTheWaterRowsOfThePlansTable() {
        var water = new com.wormzjl.icheme.science.integrity.CorrosionDigest(303.15, true, false, 0, 0, 0, 0, 0, 0, 0, 0);
        double cool = 303.15, warm = 343.15;
        // mg/kg, cool row's end value, warm row's.
        double[][] rows = {{0, 0, 0}, {110, .000175, .00035}, {275, .0004375, .000875}, {550, .000875, .00175}};
        for (var row : rows) {
            double hardness = row[0] * 1e-6;
            assertEquals(row[1], FoulingLaw.asymptote(water, 0, hardness, false, cool), 1e-15, row[0] + " mg/kg, cool row");
            assertEquals(row[2], FoulingLaw.asymptote(water, 0, hardness, false, warm), 1e-15, row[0] + " mg/kg, warm row");
        }
        assertTrue(FoulingLaw.asymptote(water, 0, 275e-6, false, cool) < FoulingLaw.FOULED, "tower water at 2.5 cycles: cool walls under FOULED");
        assertTrue(FoulingLaw.asymptote(water, 0, 275e-6, false, warm) > FoulingLaw.FOULED, "and warm walls over");
        assertEquals(FoulingLaw.CAP, FoulingLaw.asymptote(water, 0, 1, false, warm), "never above the cap");
        var dry = new com.wormzjl.icheme.science.integrity.CorrosionDigest(450, false, false, 0, 0, 0, 0, 0, 0, 0, 0);
        assertEquals(0, FoulingLaw.asymptote(dry, 0, 110e-6, false, 450), "steam lays nothing");
        assertEquals(FoulingLaw.CAP, FoulingLaw.asymptote(dry, 0, 110e-6, true, 450), 1e-18, "boiled dry on intake water: the cap");
        assertEquals(FoulingLaw.CAP / 2, FoulingLaw.asymptote(dry, 0, 55e-6, true, 450), 1e-18, "on half its hardness: half");
        assertEquals(FoulingLaw.CAP, FoulingLaw.asymptote(dry, 0, 550e-6, true, 450), "never above the cap");
        assertEquals(0, FoulingLaw.asymptote(dry, 0, 0, true, 450), "condensate boiled dry: none");
        double hours = -500 * Math.log(1 - FoulingLaw.FOULED / FoulingLaw.CAP);
        assertEquals(144, hours, .5, "FOULED after 144 h of the default 500 h on intake water");
    }
}
