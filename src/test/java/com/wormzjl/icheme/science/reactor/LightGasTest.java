package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.science.reactor.FixedPlug.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The light gas a bed makes (batch 2026-12-25-hydroprocessing-light-gas), on the engine's thermo held at one temperature: the
 * oil's thermal cracking for the time the bed holds it, by the drums' own law, its olefins saturated; and the acid path's light
 * end. No methane or ethane comes from the acid path, and none at all below the thermal law's window.
 */
class LightGasTest {
    private static final EngineBedThermo THERMO = new EngineBedThermo(FluidTestSupport.model(CATALOG, PACKAGE).island(BedSolvePlugTest.AXIS.components()));
    private static final BedTable.Axis AXIS = THERMO.axis(CATALOG.tags());
    private static final List<String> LIGHT = List.of("Methane", "Ethane", "Propane", "Isobutane", "N-butane");
    private static final String HEAVY = "crude_pc12";
    private static final double HEIGHT = 7, DIAMETER = 1;

    /** A bed's cycle over a second and its solve. */
    private record Run(BedSolve.Solved solved, BedCycle.CycleResult cycle, double oil) {
        double made(String id) {
            int i = AXIS.components().indexOf(id);
            return cycle.made()[i] * AXIS.molarMass(i);
        }

        /** The methane to butanes made, share of the oil. */
        double gas() {
            return LIGHT.stream().mapToDouble(this::made).sum() / oil;
        }

        double left(String cut) {
            int i = AXIS.components().indexOf(cut);
            return cycle.effluent().moles()[i] / cycle.intake().moles()[i];
        }
    }

    /** {@code feed} at its own space velocity and pressure over a new bed of {@code catalyst}, held at {@code kelvin}, on {@code records}. */
    private static Run run(CatalystDesign catalyst, CatalystTrial.Feed feed, double kelvin, List<Reaction> records) {
        var bed = new CatalystTrial.Bed(THERMO, AXIS, BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS), records, CATALOG, PACKAGE);
        double bulk = Pellet.of(catalyst, CATALYSTS).bulkDensity(), kilograms = ReactorDesign.capacityKilograms(HEIGHT, DIAMETER, bulk);
        var reactor = new ReactorDesign(DIAMETER, List.of(new ReactorDesign.Zone(HEIGHT, Optional.of(catalyst), kilograms)), List.of(), List.of(), new ReactorDesign.Sets(feed.pascal, new double[0]));
        double volume = feed.spaceVelocity * kilograms / bulk / 3600, oil = volume * CatalystTrial.standardDensity(feed, bed);
        var stream = CatalystTrial.oil(feed, bed, oil);
        var gas = BedStream.empty(AXIS.components().size(), AXIS.tags().size());
        gas.moles()[AXIS.hydrogen()] = feed.gasToOil * volume / NORMAL_CUBIC_METRE;
        var outcome = BedSolve.solve(new BedSolve.Inputs(reactor, BedSolve.Catalysts.of(reactor, CATALYSTS), records, AXIS, bed.cuts(), List.of(CatalystState.fresh(1)), stream, gas, List.of(), 20),
                new BedSolveAnchorsTest.Isothermal(THERMO, kelvin), () -> { });
        if (outcome instanceof BedSolve.Refused r) fail("refused at " + kelvin + " K: " + r.reason());
        var solved = (BedSolve.Solved) outcome;
        var cycle = BedCycle.step(solved.table(), new BedCycle.Taken(stream, gas, BedStream.empty(AXIS.components().size(), AXIS.tags().size()), 1), 1e12, reactor);
        BedCycleConservationTest.closes(AXIS, cycle, catalyst.name() + " on " + feed.key + " at " + kelvin + " K");
        return new Run(solved, cycle, oil);
    }

    private static CatalystDesign bundled(String id) {
        return CATALYSTS.designs().get(id).design();
    }

    private static Reaction.Cracking law() {
        return (Reaction.Cracking) CATALOG.reaction("thermal_cracking").orElseThrow().law();
    }

    /** The share of the heaviest cut's oil (what is neither its asphaltenes nor its resins) that {@code run} cracked and {@code without}, the same bed without the law, kept. */
    private static double cracked(Run run, Run without) {
        int j = AXIS.components().indexOf(HEAVY);
        double mass = run.cycle().intake().moles()[j] * AXIS.molarMass(j), spent = 0;
        for (String tag : List.of("asphaltenes", "resins")) spent += without.cycle().effluent().tags()[AXIS.tag(tag)][j];
        return (without.left(HEAVY) - run.left(HEAVY)) * mass / (mass - spent);
    }

    /** A residue cracks by the drums' rate over the minutes the bed holds its oil. */
    @Test void aResidueCracksByHeatForTheTimeTheBedHoldsIt() {
        double kelvin = 633.15;
        var run = run(bundled("residue_desulfurisation"), CatalystTrial.Feed.ATMOSPHERIC_RESIDUE, kelvin, CATALOG.bedReactions());
        var without = run(bundled("residue_desulfurisation"), CatalystTrial.Feed.ATMOSPHERIC_RESIDUE, kelvin, CATALOG.catalyticReactions());
        assertEquals(0, without.gas(), "the sulfur, nitrogen and metal laws make no light gas");
        var pellet = Pellet.of(bundled("residue_desulfurisation"), CATALYSTS);
        var c = run.solved().conditions().getFirst();
        // the residence is catalyst over the oil's volume flow (kg s/m³); each kilogram holds its pores and a share of the void
        double atLeast = c.residence() * pellet.poreVolume(), atMost = c.residence() * (pellet.poreVolume() + pellet.bedVoid() / pellet.bulkDensity());
        var table = CATALOG.crackingTable(PACKAGE).orElseThrow();
        double seconds = -Math.log(1 - cracked(run, without)) / table.rate(table.reactantOf(HEAVY), kelvin);
        System.out.printf(Locale.ROOT, "BAND residue at 360 C: %.1f min of oil (%.1f in the pores, %.1f with the void full), %.1f %% of the heaviest cut's oil cracked%n", seconds / 60, atLeast / 60, atMost / 60,
                cracked(run, without) * 100);
        assertTrue(seconds > atLeast && seconds < atMost, "the oil's time in the bed: " + seconds + " s of " + atLeast + " to " + atMost);
    }

    /** The gas: the law's shares, ethylene's as ethane and propylene's as propane, near what a residue's fixed bed makes; the metals and resins stay on the heavy oil. */
    @Test void aResiduesGasIsTheLawsWithItsOlefinsSaturated() {
        double kelvin = 663.15;
        var run = run(bundled("residue_desulfurisation"), CatalystTrial.Feed.ATMOSPHERIC_RESIDUE, kelvin, CATALOG.bedReactions());
        var without = run(bundled("residue_desulfurisation"), CatalystTrial.Feed.ATMOSPHERIC_RESIDUE, kelvin, CATALOG.catalyticReactions());
        System.out.printf(Locale.ROOT, "BAND residue at 390 C: %.1f %% of the heaviest cut's oil cracked; gas %.2f wt%% of the feed (methane %.2f, ethane %.2f, propane %.2f, n-butane %.2f); hydrogen %.2f wt%%, %.2f without%n",
                cracked(run, without) * 100, run.gas() * 100, run.made("Methane") / run.oil() * 100, run.made("Ethane") / run.oil() * 100, run.made("Propane") / run.oil() * 100,
                run.made("N-butane") / run.oil() * 100, run.cycle().hydrogen().consumed() * .2016 / run.oil(), without.cycle().hydrogen().consumed() * .2016 / without.oil());
        double methane = run.made("Methane");
        var gas = law().gas();
        assertEquals(gas.get(1).share() / gas.get(0).share(), run.made("Ethane") / methane, 1e-9);
        assertEquals(gas.get(2).share() / gas.get(0).share(), run.made("Propane") / methane, 1e-9);
        assertEquals(gas.get(3).share() / gas.get(0).share(), run.made("N-butane") / methane, 1e-9);
        assertEquals(0, run.made("Isobutane"));
        // read, US 10,597,591, Table 4: 1.61 and 1.86 wt% at 390 and 394 C, at 0.18 and 0.23 volumes an hour (0.3 here); within a factor 1.5
        assertTrue(run.gas() > .0161 / 1.5 && run.gas() < .0186 * 1.5, "light gas " + run.gas());
        for (String tag : List.of("resins", "vanadium")) for (String cut : List.of("crude_pc04", "crude_pc06")) {
            int t = AXIS.tag(tag), i = AXIS.components().indexOf(cut);
            assertEquals(without.cycle().effluent().tags()[t][i], run.cycle().effluent().tags()[t][i], tag + " on " + cut);
        }
    }

    /** A process simulator's sheet holds the bed's compounds alone, no olefin: its beds make the same gas. */
    @Test void aSheetsShortListOfCompoundsMakesTheSameGas() {
        var view = CATALOG.restrict(PACKAGE, CATALOG.requirePackage(PACKAGE).components().stream()
                .filter(id -> BedTable.COMPOUNDS.contains(id) || CATALOG.name(id).kind().equals("petroleum_fraction")).toList());
        var whole = BedSolve.Cuts.of(CATALOG, PACKAGE, AXIS).thermal();
        var sheet = BedSolve.Cuts.of(view, PACKAGE, AXIS).thermal();
        assertFalse(view.crackingSpecies(PACKAGE).stream().anyMatch(s -> s.id().equals("Ethylene")));
        assertArrayEquals(whole.rate(), sheet.rate(), 1e-15);
        for (int k = 0; k < whole.rate().length; k++) if (whole.rows().row(k) != null) for (int e = 0; e < whole.rows().row(k).entries(); e++)
            assertEquals(whole.rows().row(k).entry(e), sheet.rows().row(k).entry(e), 1e-12, "cut " + k + " entry " + e);
    }

    /** A diesel under the law's window makes no light gas at all: not one bit of its bed moves. */
    @Test void aDieselBelowTheWindowMakesNone() {
        double kelvin = CATALOG.reaction("thermal_cracking").orElseThrow().window().minimumKelvin() - 10;
        var with = run(bundled("residue_desulfurisation"), CatalystTrial.Feed.DIESEL, kelvin, CATALOG.bedReactions());
        var without = run(bundled("residue_desulfurisation"), CatalystTrial.Feed.DIESEL, kelvin, CATALOG.catalyticReactions());
        assertEquals(0, with.gas());
        assertArrayEquals(without.cycle().effluent().moles(), with.cycle().effluent().moles());
    }

    /** The acid path: propane and butanes in the read shares (US 10,183,282, Table 14), no methane and no ethane. */
    @Test void theAcidPathMakesPropaneAndMostlyIsobutane() {
        var run = run(BedSolveAnchorsTest.withSupport(bundled("nickel_molybdenum_1994"), "silica_alumina"), CatalystTrial.Feed.VACUUM_GAS_OIL, 643.15, CATALOG.catalyticReactions());
        assertTrue(run.gas() > 0, "it cracks");
        assertEquals(0, run.made("Methane"));
        assertEquals(0, run.made("Ethane"));
        assertEquals(.137, run.made("Propane") / run.oil() / run.gas(), 1e-9);
        assertEquals(.640, run.made("Isobutane") / run.oil() / run.gas(), 1e-9);
        assertEquals(.223, run.made("N-butane") / run.oil() / run.gas(), 1e-9);
    }
}
