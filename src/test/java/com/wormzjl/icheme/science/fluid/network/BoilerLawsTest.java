package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.runtime.control.InventoryControl;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A boiler unit's laws (steam generation batch, plan section 3.3, WP3 step 5): the release reaches the floor and a floor at
 * the set releases nothing (the first row of the plan's table); the blowdown on the dissolved salts held settles at
 * {@code S f/(b − f)}; the scale never takes more hardness than the drum holds; the mid-wall metal of section 3.3's example.
 */
final class BoilerLawsTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics WATER = FluidThermodynamics.forNetwork(CATALOG, CATALOG.presets().network().packageId()).on(List.of());
    private static final BoilerTable TABLE = BoilerTable.of(WATER);
    /** One cycle, s: 100 ticks at the default time factor. */
    private static final double C = 20;

    /**
     * The level and the low-low trip (batch 2026-12-09-boiler-revision, plan 2.1, the owner's decision D): the low-low
     * {@code max(0.03 D, 50 mm)} over the internals' top, the level {@code max(0.05 D, 100 mm)} over the low-low. The 2.4 m by
     * 6 m shell boiler, on the shares, stands at 0.83 D with 12.7 m³ of water, 0.467 of its cylinder, its steam space 19 % of
     * its flooded 15.7 m³, its low-low at 0.78 D. The 1.2 m shell boiler (top 0.9 m) and the 1.5 m steam kettle (bundle 1 m,
     * tubes 5 m, top 0.675 Ds) stand on the minimums: 50 mm and 100 mm. LEVEL_LOW stands at the larger of 0.9 of the level's volume
     * and the halfway point to the low-low (D2, D10). A drum
     * without internals keeps 0.65 of its height and half that volume, bit for bit.
     */
    @Test
    void theLevelAndTheLowLowStandOverTheInternals() {
        var boiler = com.wormzjl.icheme.science.equipment.EquipmentShape.shellBoilerDrum(2.4, 6);
        double cylinder = Math.PI * 2.4 * 2.4 / 4 * 6, level = BoilerLaws.level(boiler), lowLow = BoilerLaws.lowLow(boiler);
        assertEquals(.83 * 2.4, boiler.heightAt(level), 1e-9);
        assertEquals(.78 * 2.4, boiler.heightAt(lowLow), 1e-9);
        assertEquals(12.7, level, .05, "water at the level, m³");
        assertEquals(15.7, boiler.capacity(), .05, "flooded, m³");
        assertEquals(.467, level / cylinder, 1e-3, "water at the level, of the cylinder");
        assertEquals(.19, (boiler.capacity() - level) / boiler.capacity(), 5e-3, "steam space, of the flooded volume");
        assertEquals(Math.max(.9 * level, (level + lowLow) / 2), BoilerLaws.levelLow(boiler));
        var kettle = com.wormzjl.icheme.science.equipment.HeatSides.kettleDrum(1, 5);
        assertEquals(1.5, kettle.diameter());
        assertEquals(.675 * 1.5 + .05 + .10, kettle.heightAt(BoilerLaws.level(kettle)), 1e-9);
        assertEquals(.675 * 1.5 + .05, kettle.heightAt(BoilerLaws.lowLow(kettle)), 1e-9);
        var small = com.wormzjl.icheme.science.equipment.EquipmentShape.shellBoilerDrum(1.2, 4);
        assertEquals(.9 + .05, small.heightAt(BoilerLaws.lowLow(small)), 1e-9, "the low-low at least 50 mm over the tubes");
        assertEquals(.9 + .05 + .10, small.heightAt(BoilerLaws.level(small)), 1e-9, "the level at least 100 mm over the low-low");
        for (var plain : List.of(VesselGeometry.prism(1, 1), VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM, 2.4, 6, 0, 0))) {
            assertEquals(plain.volumeAt(.65 * plain.height()), BoilerLaws.level(plain), "without internals, 0.65 of the height");
            assertEquals(.5 * plain.volumeAt(.65 * plain.height()), BoilerLaws.lowLow(plain), "and half its volume");
        }
        System.out.printf(Locale.ROOT, "BOILER_HOLDUP level=%.3f lowLow=%.3f capacity=%.3f kettle level=%.4f capacity=%.4f%n",
                level, lowLow, boiler.capacity(), BoilerLaws.level(kettle), kettle.capacity());
    }

    /**
     * LEVEL_LOW over the low-low at every size (the owner's decision D10, batch 2026-12-10-test-world-utilities): on every shell
     * boiler and steam kettle of {@code UnitDesign}, at its least and most length, the level-low volume is the larger of 0.9 of
     * the level's and the halfway point to the low-low, and stands over the low-low, so LEVEL_LOW comes before BOIL_DRY. On a
     * kettle from a 1.25 m bundle up 0.9 of the level alone falls under the low-low (1.25 m: 7.579 against 7.605 m³).
     */
    @Test
    void levelLowStandsOverTheLowLowAtEverySize() {
        int drums = 0, underShare = 0;
        for (var kind : List.of(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.SHELL_BOILER,
                com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.KETTLE)) {
            var design = com.wormzjl.icheme.science.equipment.UnitDesign.of(kind);
            for (double d : design.sizes())
                for (int l : new int[]{design.minLength(d), design.maxLength(d)}) {
                    var g = kind == com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.KETTLE
                            ? com.wormzjl.icheme.science.equipment.HeatSides.kettleDrum(d, l)
                            : com.wormzjl.icheme.science.equipment.EquipmentShape.shellBoilerDrum(d, l);
                    double level = BoilerLaws.level(g), lowLow = BoilerLaws.lowLow(g), low = BoilerLaws.levelLow(g);
                    String at = kind + " " + d + " m by " + l + " m";
                    assertEquals(Math.max(.9 * level, (level + lowLow) / 2), low, at);
                    assertTrue(low > lowLow && low < level, at + ": LEVEL_LOW between the low-low and the level");
                    if (.9 * level <= lowLow) underShare++;
                    drums++;
                }
        }
        assertTrue(drums >= 8, "every size of both kinds");
        assertTrue(underShare > 0, "0.9 of the level alone falls under the low-low on the large kettles");
        System.out.printf(Locale.ROOT, "LEVEL_LOW_SIZES drums=%d underShare=%d%n", drums, underShare);
    }

    /** A drum above its floor releases down to it, within the account's room; a floor at the set releases nothing, and its firing stays 0. */
    @Test
    void theReleaseReachesTheFloorAndAFloorAtTheSetReleasesNothing() {
        double volume = 10, water = 6000, set = 10.2e5, outlet = BoilerLaws.outlet(set);
        double h = TABLE.vapourEnthalpy(TABLE.saturationTemperature(outlet));
        double cap = BoilerLaws.capacity(3.26e6, h, TABLE.liquidEnthalpy(BoilerLaws.FEED_TEMPERATURE));
        double u = TABLE.energyAt(water, volume, set);
        double d = BoilerLaws.release(TABLE, water, u, volume, outlet, h, 0, C, cap);
        assertTrue(d > 0 && d <= 2 * C * cap, "a drum at its set over a floor at the outlet releases steam within 2 C S_cap");
        double full = BoilerLaws.release(TABLE, water, u, volume, outlet, h, 2 * C * cap, C, cap);
        assertEquals(0, full, "a full account takes no release");
        // The first row: the floor at the set. The drum at its set releases nothing, and the firing holds it there with nothing out.
        assertEquals(0, BoilerLaws.release(TABLE, water, u, volume, set, h, 0, C, cap), 1e-9, "a floor at the set releases nothing");
        assertEquals(0, BoilerLaws.firing(0, 0, u, u, 2 * C, 3.26e6), "nothing out, at the set: no firing");
        System.out.printf(Locale.ROOT, "BOILER_LAWS S_cap=%.4f kg/s release=%.3f kg (one cycle %.1f kg at S_cap)%n", cap, d, C * cap);
    }

    /** The blowdown law on the salts held settles at {@code S f/(b − f)} to 1 %: 3.8 % of the steam on 110 mg/kg feed at 3000 mg/kg. */
    @Test
    void theBlowdownSettlesAtItsSteadyState() {
        double steam = 5000 / 3600., f = 110e-6, b = BoilerLaws.TDS_DEFAULT, liquid = 6000, cap = 1.5;
        double salts = .9 * b * liquid, previous = Double.NaN, mean = 0, blow = 0;
        for (int k = 0; k < 4000; k++) {
            double c = salts / liquid;
            double flow = InventoryControl.target(salts, b * liquid, mean, previous, C, InventoryControl.horizon(C, C, 2 * C), true);
            blow = BoilerLaws.blowdown(flow, c, cap);
            previous = salts;
            double out = blow * c * C;
            salts += (steam + blow) * f * C - out;
            mean = out / C;
        }
        double expected = steam * f / (b - f);
        assertEquals(1, blow / expected, .01, "the blowdown's steady state is S f/(b − f)");
        assertEquals(b, salts / liquid, .01 * b, "the drum stands at its target");
        System.out.printf(Locale.ROOT, "BOILER_BLOWDOWN B=%.5f kg/s = %.2f %% of the steam (S f/(b-f) = %.5f)%n", blow, 100 * blow / steam, expected);
        assertEquals(0, BoilerLaws.blowdown(0, 1e-3, cap), "below the target the blowdown is 0");
        assertEquals(BoilerLaws.BLOWDOWN_BOUND * cap, BoilerLaws.blowdown(1, 1e-6, cap), "at most B_max");
    }

    /**
     * The feed is the level decision times the density, from 0 up, with no bound of its own (batch
     * 2026-12-10-test-world-utilities, WP1): an empty 40 m³ drum's first decision over the law's 40 s horizon asks about
     * 950 kg/s and gets it as its plan; the line then sets what arrives. A decision below 0 or not finite asks nothing.
     */
    @Test
    void theFeedIsTheDecisionWithNoBound() {
        assertEquals(950, BoilerLaws.feed(1, 950), 1e-12, "an empty 40 t drum's first plan, whole");
        assertEquals(9.5e6, BoilerLaws.feed(1e4, 950), 1e-3, "no bound however large the decision");
        assertEquals(0, BoilerLaws.feed(-1, 950), "an overfull drum asks nothing");
        assertEquals(0, BoilerLaws.feed(Double.NaN, 950));
        assertEquals(0, BoilerLaws.feed(Double.POSITIVE_INFINITY, 950));
    }

    /** The scale is κ of the hardness the steam leaves behind, never more than the drum holds. */
    @Test
    void theScaleNeverExceedsTheHardnessHeld() {
        assertEquals(BoilerLaws.KAPPA * 29 * 110e-6, BoilerLaws.scale(29, 110e-6 * 1000, 1000), 1e-15);
        assertEquals(1e-3, BoilerLaws.scale(1e9, 1e-3, 1), "never more than the hardness held");
        assertEquals(0, BoilerLaws.scale(29, 0, 1000));
        assertEquals(0, BoilerLaws.resistance(0, 10));
        assertEquals(5e-4, BoilerLaws.resistance(5e-4 * 2000 * 10 + 1e-9, 10), 1e-12, "R = load/(ρ_s k_s) in its steps");
        assertEquals(BoilerLaws.RESISTANCE_CAP, BoilerLaws.resistance(1e9, 1), "at most the cap");
    }

    /** A furnace tube at 10 bar: 253 °C clean, 353 °C at R 0.0005 (plan section 3.3), with the model's saturation temperature. */
    @Test
    void theMidWallMetalOfTheExample() {
        double sat = TABLE.saturationTemperature(10e5);
        double clean = BoilerLaws.midWall(sat, BoilerLaws.TUBE_FLUX, 0, BoilerLaws.TUBE_WALL, BoilerLaws.TUBE_CONDUCTIVITY);
        double scaled = BoilerLaws.midWall(sat, BoilerLaws.TUBE_FLUX, 5e-4, BoilerLaws.TUBE_WALL, BoilerLaws.TUBE_CONDUCTIVITY);
        assertEquals(253, clean - 273.15, 1.5);
        assertEquals(353, scaled - 273.15, 1.5);
        assertEquals(100, scaled - clean, 1e-9);
    }

    /** A fuel burner's plan (batch 2026-12-23-boiler-rest): within a hundredth of its buffer what the firing asks, past it the whole difference over the refill. */
    @Test
    void aFuelPlanLeavesItsBufferAloneWithinAHundredth() {
        assertEquals(.1, BoilerLaws.fuel(.1, 5.95, 6, 60), "under by less than a hundredth");
        assertEquals(.1, BoilerLaws.fuel(.1, 6.05, 6, 60), "over by less");
        assertEquals(.1 + .5 / 60, BoilerLaws.fuel(.1, 5.5, 6, 60), 1e-15, "under by more");
        assertEquals(0, BoilerLaws.fuel(0, 6.5, 6, 60), "over by more, no firing: none, never below");
        assertEquals(6. / 60, BoilerLaws.fuel(0, 0, 6, 60), 1e-15, "an empty account fills with no firing");
    }
}
