package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * W3 part A (batch 2026-12-11-catalyst-trickle-bed, work plan 9.2): a zone's mixed state ({@link CatalystState#mean}), the
 * burn's bookkeeping ({@link Regeneration#burnStep}), sulfiding's ({@link Wear#sulfiding}) and the one-zone step
 * ({@link Wear#zoneStep}). Carbon, hydrogen, sulfur, oxygen and mass close apart to 1e-12.
 */
class CatalystBookkeepingTest {
    private static final CatalystCatalog CATALOG = MaterialCatalog.bundled().catalysts();
    private static final double C = Wear.CARBON_ATOM, H = Wear.HYDROGEN_ATOM, O = Wear.OXYGEN_ATOM, S = Wear.SULFUR;
    /** Atoms of each gas: carbon, hydrogen, oxygen, sulfur. */
    private static final Map<String, int[]> ATOMS = Map.of("CarbonDioxide", new int[]{1, 0, 2, 0}, "CarbonMonoxide", new int[]{1, 0, 1, 0}, "Water", new int[]{0, 2, 1, 0},
            "SulfurDioxide", new int[]{0, 0, 2, 1}, "Oxygen", new int[]{0, 0, 2, 0}, "Hydrogen", new int[]{0, 2, 0, 0}, "HydrogenSulfide", new int[]{0, 2, 0, 1});
    /** Standard formation enthalpies, J/mol (the test's own: the bookkeeping only sums them). */
    private static final Map<String, Double> FORMATION = Map.of("CarbonDioxide", -393.5e3, "CarbonMonoxide", -110.5e3, "Water", -241.8e3, "SulfurDioxide", -296.8e3,
            "Oxygen", 0.0, "Hydrogen", 0.0, "HydrogenSulfide", -20.6e3);
    private static final Regeneration.SolidHeats SOLIDS = Regeneration.solidHeats(CATALOG.designs().get("nickel_molybdenum_1994").design(), CATALOG);

    private static Pellet reference() {
        return Pellet.of(CATALOG.designs().get("nickel_molybdenum_1994").design(), CATALOG);
    }

    private static Wear.SulfurHeld held() {
        return Wear.sulfurByRole(CATALOG.designs().get("nickel_molybdenum_1994").design(), CATALOG);
    }

    /** The gases' element sums (carbon, hydrogen, oxygen, sulfur moles, signed) and their mass, kg. */
    private static double[] elements(Wear.Conversion c) {
        double[] e = new double[5];
        for (var g : c.made().entrySet()) {
            int[] a = ATOMS.get(g.getKey());
            assertNotNull(a, g.getKey());
            for (int k = 0; k < 4; k++) e[k] += a[k] * g.getValue();
            e[4] += g.getValue() * (a[0] * C + a[1] * H + a[2] * O + a[3] * S);
        }
        return e;
    }

    private static void near(double expected, double actual, String what) {
        assertEquals(expected, actual, 1e-12 * Math.max(1, Math.abs(expected)), what);
    }

    @Test void aMixIsWeightedByMassAndAPartOfNoMassChangesNothing() {
        var worn = new CatalystState(.17, .08, .24, .03, .21, .1, .9, 8000);
        var other = new CatalystState(.05, .01, .02, 0, 0, 0, .4, 1200);
        assertSame(worn, CatalystState.mean(List.of(worn), new double[]{700}));
        assertEquals(worn, CatalystState.mean(List.of(worn, worn), new double[]{300, 700}), "a state with itself is itself");
        var mixed = CatalystState.mean(List.of(worn, other), new double[]{300, 700});
        double[] a = {worn.coke(), worn.nickel(), worn.vanadium(), worn.mouthMetal()}, b = {other.coke(), other.nickel(), other.vanadium(), other.mouthMetal()};
        double[] m = {mixed.coke(), mixed.nickel(), mixed.vanadium(), mixed.mouthMetal()};
        for (int k = 0; k < 4; k++) near(300 * a[k] + 700 * b[k], 1000 * m[k], "deposit " + k + " closes by mass");
        near(worn.mouthShare(), mixed.mouthShare(), "the mouth share over the parts where it is set");
        near(300 * 8000 + 700 * 1200, 1000 * mixed.processHours(), "hours by mass");
        assertEquals(mixed, CatalystState.mean(List.of(worn, other, CatalystState.fresh(1)), new double[]{300, 700, 0}), "a part of mass 0 changes nothing");
        assertThrows(IllegalArgumentException.class, () -> CatalystState.mean(List.of(worn), new double[]{0}));
        // the reduced share by mass, inside what is not sulfided
        var stripped = CatalystState.mean(List.of(CatalystState.fresh(1).sulfidedTo(.6), CatalystState.fresh(1)), new double[]{300, 700});
        near(.12, stripped.reduced(), "the reduced share by mass");
        near(.88, stripped.sulfided(), "the sulfided share by mass");
        assertThrows(IllegalArgumentException.class, () -> new CatalystState(0, 0, 0, 0, 0, 0, .8, 0, .3, 0), "more reduced than is not sulfided");
        // the hardened share by mass
        near(.12, CatalystState.mean(List.of(new CatalystState(.1, 0, 0, 0, 0, 0, 1, 0, 0, .4), CatalystState.fresh(1)), new double[]{300, 700}).hardened(), "the hardened share by mass");
    }

    @Test void aBurnStepClosesEachElementAndTheMass() {
        var pellet = reference();
        var held = held();
        var random = new Random(20261222);
        for (int run = 0; run < 200; run++) {
            var state = new CatalystState(.3 * random.nextDouble(), .05 * random.nextDouble(), .2 * random.nextDouble(), .02 * random.nextDouble(), .2, 0, random.nextDouble(), 5000);
            double kg = 100 + 4900 * random.nextDouble();
            double carbonHeld = state.coke() * kg * Regeneration.COKE_CARBON / C;
            double burn = carbonHeld * 1.2 * random.nextDouble();
            double dioxide = burn * random.nextDouble();
            var step = Regeneration.burnStep(pellet, state, kg, dioxide, burn - dioxide, 723.15, 1, held, FORMATION::get, SOLIDS);
            var e = elements(step.conversion());
            double cokeGone = (state.coke() - step.state().coke()) * kg;
            double sulfurGone = (held.total()) * (state.sulfided() - step.state().sulfided()) * kg;
            near(cokeGone * Regeneration.COKE_CARBON / C, e[0], "carbon, run " + run);
            near(cokeGone * Regeneration.COKE_HYDROGEN / H, e[1], "hydrogen, run " + run);
            near((sulfurGone + cokeGone * Regeneration.COKE_SULFUR) / S, e[3], "sulfur: the sulfide's and the coke's, run " + run);
            double base = held.base() * (state.sulfided() - step.state().sulfided()) * kg / S, promoter = held.promoter() * (state.sulfided() - step.state().sulfided()) * kg / S;
            near(1.5 * base + promoter, -e[2], "oxygen: the gases give the oxide its oxygen, run " + run);
            near(0, e[4] + step.conversion().solid(), "mass, run " + run);
            assertTrue(step.heat() > 0, "a burn gives heat");
        }
    }

    /** Coke's composition and the solid heats: H/C 1 and S/C 0.0347 atomic; about 37 MJ a kg of coke burnt; the reference's heats are molybdenum's and nickel's. */
    @Test void cokesCompositionAndTheSolidHeats() {
        near(1, Regeneration.COKE_CARBON + Regeneration.COKE_HYDROGEN + Regeneration.COKE_SULFUR, "coke's mass");
        assertEquals(1, Regeneration.COKE_HYDROGEN / H / (Regeneration.COKE_CARBON / C), 1e-12);
        assertEquals(.0347, Regeneration.COKE_SULFUR / S / (Regeneration.COKE_CARBON / C), 5e-4);
        var fresh = new CatalystState(.2, 0, 0, 0, 0, 0, 0, 0);
        double carbon = .2 * Regeneration.COKE_CARBON / C;
        var step = Regeneration.burnStep(reference(), fresh, 1, carbon, 0, 723.15, 1, held(), FORMATION::get, SOLIDS);
        assertEquals(37e6, step.heat() / .2, .5e6, "the heat of a kg of coke");
        assertEquals(-255e3, SOLIDS.base(), 1e-6);
        assertEquals(-158e3, SOLIDS.promoter(), 1e-6);
        for (var phase : CATALOG.phases().values())
            if (phase.role() != CatalystPhase.Role.NOBLE) assertTrue(Regeneration.SOLID_HEAT.containsKey(phase.id()), phase.id() + " has a solid heat");
    }

    @Test void aBurnToItsEndIsTheShopsBurn() {
        var pellet = reference();
        var state = new CatalystState(.18, .03, .09, .02, .2, .1, .95, 9000);
        double kg = 1000, carbon = state.coke() * kg * Regeneration.COKE_CARBON / C;
        for (double kelvin : new double[]{723.15, 900}) {
            var step = Regeneration.burnStep(pellet, state, kg, carbon * 2, carbon, kelvin, 12, held(), FORMATION::get, SOLIDS);
            assertEquals(Regeneration.burn(pellet, state, kelvin, 12).state(), step.state(), "at " + kelvin + " K");
            near(carbon, elements(step.conversion())[0], "the carbon burnt is what the coke held");
        }
        // in steps: the same state, sintering compounded
        var s = state;
        for (int k = 0; k < 4; k++) s = Regeneration.burnStep(pellet, s, kg, carbon / 4 * (k == 3 ? 2 : 1), 0, 900, 3, held(), FORMATION::get, SOLIDS).state();
        var whole = Regeneration.burn(pellet, state, 900, 12).state();
        assertEquals(0, s.coke());
        assertEquals(0, s.sulfided());
        near(whole.sintered(), s.sintered(), "sintering in steps");
    }

    @Test void sulfidingClosesSulfurHydrogenAndOxygen() {
        var held = held();
        for (double[] move : new double[][]{{0, .6}, {.2, 1}, {.9, .7}, {1, 0}}) {
            var c = Wear.sulfiding(held, move[0], move[1], 2500);
            var e = elements(c);
            double sulfur = held.total() * (move[1] - move[0]) * 2500 / S;
            near(-sulfur, e[3], "the gas gives the sulfur the solid takes " + move[0] + " to " + move[1]);
            near(0, e[1], "hydrogen stays in the gas");
            double base = held.base() * (move[1] - move[0]) * 2500 / S, promoter = held.promoter() * (move[1] - move[0]) * 2500 / S;
            near(move[1] > move[0] ? 1.5 * base + promoter : 0, e[2], "the oxide's oxygen leaves as water");
            near(0, e[4] + c.solid(), "mass");
        }
        assertTrue(Wear.sulfiding(held, .5, .5, 2500).made().isEmpty());
    }

    /**
     * Final review FR-15: a 15,000 kg nickel-molybdenum zone stripped from 1.0 to 0.9 and sulfided back takes and gives the
     * same gases: no water on the rise, no oxygen from the solid, its mass and heat back where they were. The oxide part
     * still gives its water, after the reduced metal.
     */
    @Test void aStrippedZoneSulfidesBackWithNoWater() {
        var held = held();
        var full = CatalystState.fresh(1);
        var stripped = full.sulfidedTo(.9);
        assertEquals(1 - .9, stripped.reduced(), 1e-15);
        var strip = Wear.sulfiding(held, full, .9, 15000);
        var rise = Wear.sulfiding(held, stripped, 1, 15000);
        var back = stripped.sulfidedTo(1);
        assertEquals(full, back, "the state is back, no metal left reduced");
        assertFalse(rise.made().containsKey("Water"), "no water: " + rise.made());
        near(0, elements(strip)[2] + elements(rise)[2], "the oxygen the solid gave over the round");
        for (var id : strip.made().keySet()) near(0, strip.made().get(id) + rise.made().get(id), id + " over the round");
        near(0, strip.solid() + rise.solid(), "the solid's mass over the round");
        near(0, elements(rise)[4] + rise.solid(), "the rise's mass");
        double down = Regeneration.sulfidingHeat(held, full, .9, 15000, FORMATION::get, SOLIDS), up = Regeneration.sulfidingHeat(held, stripped, 1, 15000, FORMATION::get, SOLIDS);
        assertTrue(up > 0 && down < 0, "a strip takes the heat the rise gives: " + down + ", " + up);
        near(0, (down + up) / up, "the heat over the round");
        // half oxide, a tenth reduced: a rise of 0.3 takes the reduced tenth first, then two tenths of oxide with their water
        var mixed = CatalystState.fresh(.4).withMetals(.4, .1);
        var part = Wear.sulfiding(held, mixed, .7, 2500);
        assertEquals(0, mixed.sulfidedTo(.7).reduced(), 1e-15);
        double base = held.base() * 2500 / S, promoter = held.promoter() * 2500 / S;
        near(.2 * (1.5 * base + promoter), elements(part)[2], "the oxide part's oxygen only");
        near(-.3 * (base + promoter), elements(part)[3], "the sulfur of the whole rise");
        near(0, elements(part)[1] , "hydrogen stays in the gas");
        near(0, elements(part)[4] + part.solid(), "mass");
        // the step's own wear: strips and rises through zoneStep never make water while only stripped metal rises
        var s = full;
        double water = 0;
        for (int k = 0; k < 40; k++) {
            s = Wear.sulfide(s, held.total(), false, 623.15, 105).state();
            var next = Wear.sulfide(s, held.total(), true, 623.15, 5).state();
            water += Wear.sulfiding(held, s, next.sulfided(), 15000).made().getOrDefault("Water", 0.0);
            s = next;
        }
        assertEquals(0, water, 1e-9, "forty rounds, mol of water");
        near(1, s.sulfided() + s.reduced(), "the metal is sulfide or reduced");
    }

    /** A burn returns the reduced metal to its oxide and takes exactly its oxygen: MoO3 and NiO, 1.5 and 1 atoms a sulfur atom. */
    @Test void aBurnTakesTheReducedMetalsOxygen() {
        var held = held();
        var state = CatalystState.fresh(0).withMetals(0, .25);
        var step = Regeneration.burnStep(reference(), state, 1000, 0, 0, 723.15, 1, held, FORMATION::get, SOLIDS);
        double base = held.base() * .25 * 1000 / S, promoter = held.promoter() * .25 * 1000 / S;
        assertEquals(java.util.Set.of("Oxygen"), step.conversion().made().keySet());
        near(-(.75 * base + .5 * promoter), step.conversion().made().get("Oxygen"), "the oxide's oxygen");
        near((1.5 * base + promoter) * O, step.conversion().solid(), "the solid gains it");
        near(372.5e3 * base + 240e3 * promoter, step.heat(), "the oxides' formation enthalpy");
        assertEquals(CatalystState.fresh(0), step.state(), "an oxide again");
        assertEquals(0, Regeneration.burn(reference(), state, 723.15, 12).state().reduced());
        // with coke and sulfide beside it, in the coke's proportion, every element closed
        var worn = new CatalystState(.1, 0, 0, 0, 0, 0, .5, 100, .3, .4);
        var half = Regeneration.burnStep(reference(), worn, 1000, 50 * Regeneration.COKE_CARBON / C, 0, 723.15, 1, held, FORMATION::get, SOLIDS);
        near(.15, half.state().reduced(), "half the reduced share with half the coke");
        near(.2, half.state().hardened(), "half the hardened share with half the coke");
        near(0, elements(half.conversion())[4] + half.conversion().solid(), "mass");
        near(-(1.5 * held.base() + held.promoter()) * (.25 + .15) * 1000 / S, elements(half.conversion())[2], "the solid's oxygen");
    }

    /**
     * Final review FR-17: a caller cuts the carbon to what the zone holds and lands an ulp to either side of it. The review's
     * draws (coke to 0.2, 1 to 501 kg, a rate 1 to 4 times what the zone holds): every one is the last step, none throws.
     */
    @Test void aCarbonCutToWhatIsHeldIsTheLastStep() {
        var pellet = reference();
        var held = held();
        var random = new Random(17);
        for (int run = 0; run < 200_000; run++) {
            var state = new CatalystState(.2 * random.nextDouble(), 0, 0, 0, 0, 0, 1, 0);
            double kg = 1 + 500 * random.nextDouble();
            double held0 = state.coke() * kg * Regeneration.COKE_CARBON / C;
            double asked = held0 * (1 + 3 * random.nextDouble()), monoxide = asked * random.nextDouble(), dioxide = asked - monoxide;
            asked = monoxide + dioxide;
            if (asked > held0) { monoxide *= held0 / asked; dioxide *= held0 / asked; }
            var step = Regeneration.burnStep(pellet, state, kg, dioxide, monoxide, 723.15, 1, held, FORMATION::get, SOLIDS);
            if (step.state().coke() != 0 || step.state().sulfided() != 0) fail("run " + run + " left " + step.state());
        }
    }

    /**
     * Final review FR-22: near the end of life a step of 17.52 times the solve's oil, on a pass made for the solve's own and
     * an earlier state, lays no more than the open pores hold.
     */
    @Test void aStepLaysNoMoreThanTheOpenPoresHold() {
        var pellet = reference();
        var classes = List.of(new Wear.MetalClass(Wear.Metal.VANADIUM, .6, 1.5e-9, false), new Wear.MetalClass(Wear.Metal.NICKEL, .4, 1.5e-9, false));
        var rate = new Wear.Rate(3.4e-5, 125520, 653.15);
        var c = new Wear.Conditions(653.15, 8e-4, .8, 2e4, 50, 500, .05, 1e-5, rate, rate, rate, 5e-9);
        var early = new CatalystState(.05, .01, .02, .003, .2, 0, 1, 1000);
        var pass = Wear.pass(pellet, early, classes, new double[]{1e-4, 5e-5}, c);
        double wanted = 0;
        for (double r : pass.removed()) wanted += r * c.oil() * 17.52;
        double room = wanted * Wear.SULFIDE_VOLUME / 10, metal = (pellet.poreVolume() - .05 / Wear.COKE_DENSITY - room) / Wear.SULFIDE_VOLUME;
        var late = new CatalystState(.05, metal / 3, metal * 2 / 3, .003, .2, 0, 1, 9000);
        assertEquals(room, Wear.open(pellet, late), 1e-9 * pellet.poreVolume(), "a tenth of what the step asks is open");
        var next = Wear.zoneStep(pellet, late, classes, pass, c, 500 * 17.52, true, held(), 2000).state();
        assertEquals(wanted / 10, next.metal() - late.metal(), 1e-6 * wanted, "the open room is laid");
        assertTrue(Wear.open(pellet, next) >= -1e-15 * pellet.poreVolume(), "the pores hold it: " + Wear.open(pellet, next));
        // in room, the step is as it was: the whole deposit
        near(wanted, Wear.zoneStep(pellet, early, classes, pass, c, 500 * 17.52, true, held(), 2000).state().metal() - early.metal(), "an early step lays all of it");
    }

    @Test void aZoneStepIsLaySinterAndSulfide() {
        var pellet = reference();
        var classes = List.of(new Wear.MetalClass(Wear.Metal.VANADIUM, .6, 1.5e-9, false), new Wear.MetalClass(Wear.Metal.NICKEL, .4, 1.5e-9, false));
        var rate = new Wear.Rate(3.4e-5, 125520, 653.15);
        var c = new Wear.Conditions(653.15, 8e-4, .8, 2e4, 50, 500, .1, 1e-5, rate, rate, rate, 5e-9);
        var state = new CatalystState(.05, .01, .02, .003, .2, 0, .5, 1000);
        var pass = Wear.pass(pellet, state, classes, new double[]{1e-4, 5e-5}, c);
        var held = held();
        var step = Wear.zoneStep(pellet, state, classes, pass, c, 500, true, held, 2000);
        var laid = Wear.sinter(pellet, Wear.lay(pellet, state, classes, pass, c), 653.15, 500);
        var expected = Wear.sulfide(laid, held.total(), true, 653.15, 500).state();
        assertEquals(expected, step.state());
        near(held.total() * (expected.sulfided() - laid.sulfided()) * 2000 / S, -elements(step.sulfiding())[3], "the sulfur taken");
        // a step of a fifth of the solve's hours lays a fifth of its metal
        var fifth = Wear.zoneStep(pellet, state, classes, pass, c, 100, true, held, 2000);
        near((step.state().metal() - state.metal()) / 5, fifth.state().metal() - state.metal(), "the oil scaled to the step");
        near(state.processHours() + 100, fifth.state().processHours(), "the hours");
        near(1 - Math.exp(-1e-3), fifth.state().hardened(), "the hardening over the step's own hours");
    }
}
