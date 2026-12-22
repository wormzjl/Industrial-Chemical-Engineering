package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Wear;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.ReactorWorldClosureTest.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The catalyst's wear at the cycle's cadence: each converting cycle
 * steps every zone that holds the table's catalyst by {@link Wear#zoneStep} over its process hours times
 * {@code 8760 / yearProcessHours}; an oxide sulfides on the bed's own hydrogen sulfide, its gases booked with the cycle, and
 * the unit's totals close. A zone's mass is the oxide's: no wear and no burn moves it.
 */
class ReactorWearTest {
    private static double cycleHours(EventPathWorld w) {
        return w.model.time().seconds(ReactorOperation.CYCLE_TICKS) / 3600 * 8760 / ReactorOperation.YEAR_PROCESS_HOURS;
    }

    /** A presulfided bed on stream: each zone's hours on stream move by the catalyst clock, its coke and metals rise, its share stays sulfided. */
    @Test
    void aZoneWearsAtTheCadence() {
        var rig = rig(true, 150);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        assertTrue(op.shown(rig.id()).converting(), "the bed converts");
        var before = w.ledger.reactor(rig.id()).zones();
        long from = w.ledger.onlineTick();
        int converting = 0;
        for (int k = 0; k < 20; k++) {
            w.runTo(from + (k + 1L) * ReactorOperation.CYCLE_TICKS);
            if (op.shown(rig.id()).converting()) converting++;
        }
        var after = w.ledger.reactor(rig.id()).zones();
        for (int z = 0; z < after.size(); z++) {
            var a = before.get(z).state();
            var b = after.get(z).state();
            System.out.println("REACTOR_WEAR zone " + (z + 1) + " hours " + a.processHours() + " -> " + b.processHours() + " coke " + a.coke() + " -> " + b.coke()
                    + " nickel " + a.nickel() + " -> " + b.nickel() + " vanadium " + a.vanadium() + " -> " + b.vanadium() + " sulfided " + b.sulfided()
                    + " kg " + before.get(z).catalystKilograms() + " -> " + after.get(z).catalystKilograms() + " converting cycles " + converting);
            assertTrue(b.processHours() > a.processHours(), "zone " + (z + 1) + " is on stream");
            assertTrue(b.processHours() - a.processHours() <= 21 * cycleHours(w) * (1 + 1e-12), "at most one step a cycle");
            assertTrue(b.coke() >= a.coke() && b.coke() > 0, "coke laid: " + b);
            assertEquals(1, b.sulfided(), 1e-12, "a presulfided bed on sour gas stays sulfided");
            assertEquals(150, after.get(z).catalystKilograms(), 0, "its mass does not move");
        }
    }

    /**
     * An oxide catalyst (sulfided share 0) sulfides on hydrogen sulfide spiked into its hydrogen, as a plant sulfides a fresh
     * bed (an oxide is inactive, so the bed makes none of its own): its share rises, its mass stays the oxide's, the gases (hydrogen sulfide and hydrogen taken, water made) are booked with the cycle, and the unit's
     * components, energy and tags close to rounding. The 2 % spike is used up in the top zone: the share rises at the rate the
     * gas brings its sulfur, below the kinetic rate, and the zone below waits (a sulfiding front).
     */
    @Test
    void anOxideSulfidesOnHydrogenSulfideInItsHydrogen() {
        var rig = rig(true, 150);
        var w = rig.w();
        // 2 mol % hydrogen sulfide in the hydrogen supply (the generator east of the reactor)
        long supply = -1;
        for (var e : w.registry.registrations().entrySet())
            if (e.getValue().device().kind() == com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.GENERATOR && e.getValue().device().position().x() == 4) supply = e.getKey();
        assertTrue(supply > 0, "the hydrogen supply");
        var s = w.registry.registrations().get(supply);
        var gas = s.spec().composition().clone();
        int h2 = w.model.components().indexOf("Hydrogen"), h2s = w.model.components().indexOf("HydrogenSulfide");
        gas[h2] = .98;
        gas[h2s] = .02;
        w.registry.submit(java.util.List.of(new WorldTopologyLedger.Edit(supply, new WorldTopologyLedger.Registration(s.device(),
                s.spec().withCharge(s.spec().temperature(), s.spec().pressure(), gas), s.revision() + 1))), w.ledger.nextIdentity(), null);
        var u = w.ledger.reactor(rig.id());
        var oxide = new ReactorUnit.Zone(150, design(), CatalystState.fresh(0));
        w.ledger.reactor(u.withZones(Collections.nCopies(u.zones().size(), oxide)));
        w.runTo(3000);
        var op = rig.cuts().operation();
        assertTrue(op.shown(rig.id()).converting(), "the bed takes its intake on its table: " + op.shown(rig.id()).notices());
        var mid = w.ledger.reactor(rig.id()).zones();
        close(rig, 20, "sulfiding");
        var after = w.ledger.reactor(rig.id()).zones();
        for (int z = 0; z < after.size(); z++)
            System.out.println("REACTOR_SULFIDING zone " + (z + 1) + " share " + mid.get(z).state().sulfided() + " -> " + after.get(z).state().sulfided()
                    + " kg " + mid.get(z).catalystKilograms() + " -> " + after.get(z).catalystKilograms());
        // The gas's hydrogen sulfide is taken down the bed: the top zone sulfides first (a front), at the rate the gas brings.
        double s0 = mid.get(0).state().sulfided(), s1 = after.get(0).state().sulfided();
        double kg0 = mid.get(0).catalystKilograms(), kg1 = after.get(0).catalystKilograms();
        assertTrue(s1 > s0, "the top zone sulfides");
        assertEquals(kg0, kg1, 0, "its mass stays the oxide's");
        assertTrue(after.get(1).state().sulfided() <= after.get(0).state().sulfided(), "the share falls down the bed");
        double kinetic = 1 - Math.exp(-20 * cycleHours(w) / Wear.SULFIDING_HOURS);
        assertTrue(s1 - s0 < kinetic, "the gas, not the kinetics, sets the rate: " + (s1 - s0) + " < " + kinetic);

        // The feed shut: the hydrogen and its sulfide alone go on sulfiding the bed (a plant's gas-phase sulfiding).
        shut(rig, -2);
        w.runTo(w.ledger.onlineTick() + 10L * ReactorOperation.CYCLE_TICKS);
        var dry = w.ledger.reactor(rig.id()).zones();
        close(rig, 20, "gas sulfiding");
        var wet = w.ledger.reactor(rig.id()).zones();
        System.out.println("REACTOR_SULFIDING gas only: zone 1 share " + dry.get(0).state().sulfided() + " -> " + wet.get(0).state().sulfided()
                + " coke " + dry.get(0).state().coke() + " -> " + wet.get(0).state().coke() + " feed " + op.shown(rig.id()).feedKilogramsPerSecond());
        assertEquals(0, op.shown(rig.id()).feedKilogramsPerSecond(), 1e-9, "the feed is shut");
        var seen = op.shown(rig.id());
        assertTrue(wet.get(0).state().sulfided() > dry.get(0).state().sulfided(), "the gas alone sulfides: converting " + seen.converting() + ", hydrogen "
                + seen.hydrogenKilogramsPerSecond() + " kg/s, " + seen.notices() + " " + seen.conditions());
        assertEquals(dry.get(0).state().coke(), wet.get(0).state().coke(), 1e-15, "no oil: no coke laid");
    }

    /**
     * A fresh oxide bed that never took oil: hydrogen with hydrogen sulfide sulfides it from its first cycles, with no table asked
     * and none in force, at the temperature the gas comes in at; the books close.
     */
    @Test
    void aFreshBedSulfidesOnGasWithNoTable() {
        var rig = rig(facts(true, 2).withSets(SET, new double[]{0}), 2);
        var w = rig.w();
        var op = rig.cuts().operation();
        op.solves((unit, model, inputs, done) -> {
            throw new AssertionError("gas asks no table");
        });
        shut(rig, -2);
        supply(rig, 4, 0, 623.15, java.util.Map.of("Hydrogen", .98, "HydrogenSulfide", .02));
        w.ledger.reactor(w.ledger.reactor(rig.id()).withZones(Collections.nCopies(2, new ReactorUnit.Zone(2, design(), CatalystState.fresh(0)))));
        w.runTo(1000);
        close(rig, 20, "a fresh bed's gas");
        var shown = op.shown(rig.id());
        var state = w.ledger.reactor(rig.id()).zones().get(0).state();
        System.out.println("REACTOR_SULFIDING a fresh bed: zone 1 share " + state.sulfided() + " wells " + java.util.Arrays.toString(shown.readings().wellKelvin()) + " " + shown.notices());
        assertTrue(state.sulfided() > .05, "it sulfides: " + state);
        assertEquals(0, state.coke(), 0, "no oil: no coke");
        assertEquals(0, state.processHours(), 0, "and no hour on stream");
        assertNull(op.table(rig.id()), "no table");
        assertEquals(623.15, shown.readings().wellKelvin()[0], 5, "at the gas's temperature");
        assertTrue(shown.conditions().contains(com.wormzjl.icheme.science.reactor.BedCycle.Condition.NOT_SULFIDED) || state.sulfided() >= ReactorOperation.SULFIDED_LEVEL, shown.conditions().toString());
        sound(rig, "a fresh bed's gas");
    }

    /**
     * A recycled hydrogen that carries a trace of cut (8e-5 of it by mass, more than {@link ReactorCut#TRACE_KG} a cycle, under
     * {@link ReactorOperation#OIL_SHARE}) sulfides a fresh bed as clean gas does: no table is asked or waited for, the bed stands at
     * the gas's temperature, the cut passes as it came, and the books close.
     */
    @Test
    void aTraceOfCutInTheHydrogenIsNoOil() {
        double share = 8e-5;
        var rig = rig(facts(true, 2).withSets(SET, new double[]{0}), 2);
        var w = rig.w();
        var op = rig.cuts().operation();
        op.solves((unit, model, inputs, done) -> {
            throw new AssertionError("a trace of cut asks no table");
        });
        shut(rig, -2);
        flow(rig, 2, .01);
        // hydrogen with hydrogen sulfide and nitrogen, and the lightest cut at its share by mass
        var ids = w.model.components();
        var weights = w.model.molecularWeights();
        int cut = -1;
        for (int i = 0; i < ids.size(); i++)
            if ("petroleum_fraction".equals(EventPathWorld.CATALOG.name(ids.get(i)).kind()) && (cut < 0 || weights[i] < weights[cut])) cut = i;
        double gas = .8 * weights[ids.indexOf("Hydrogen")] + .02 * weights[ids.indexOf("HydrogenSulfide")] + .18 * weights[ids.indexOf("Nitrogen")];
        supply(rig, 4, 0, 623.15, java.util.Map.of("Hydrogen", .8, "HydrogenSulfide", .02, ids.get(cut), share * gas / weights[cut]));
        w.ledger.reactor(w.ledger.reactor(rig.id()).withZones(Collections.nCopies(2, new ReactorUnit.Zone(2, design(), CatalystState.fresh(0)))));
        w.runTo(1000);
        close(rig, 20, "a trace of cut");
        var shown = op.shown(rig.id());
        double held = 0, oil = 0;
        for (var h : w.ledger.reactor(rig.id()).holdings()) {
            held += com.wormzjl.icheme.science.plant.port.PortAccounts.mass(weights, h.account().moles());
            oil += h.account().moles()[cut] * weights[cut];
        }
        double taken = shown.hydrogenKilogramsPerSecond() * w.model.time().seconds(ReactorOperation.CYCLE_TICKS);
        var state = w.ledger.reactor(rig.id()).zones().get(0).state();
        System.out.println("REACTOR_TRACE_OIL share " + oil / held + " of " + taken + " kg a cycle, zone 1 sulfided " + state.sulfided() + " " + shown.conditions());
        assertTrue(oil / held > .5 * share && oil / held < ReactorOperation.OIL_SHARE, "the gas carries its trace: " + oil / held);
        assertTrue(taken * oil / held > ReactorCut.TRACE_KG, "more of it a cycle than a booking's trace");
        assertNull(op.table(rig.id()), "no table");
        assertFalse(shown.conditions().contains(com.wormzjl.icheme.science.reactor.BedCycle.Condition.TABLE_WAITING), "and none waited for: " + shown.notices());
        assertTrue(state.sulfided() > .05, "it sulfides: " + state);
        assertEquals(0, state.coke(), 0, "a trace lays no coke");
        assertEquals(623.15, shown.readings().wellKelvin()[0], 5, "at the gas's temperature");
        sound(rig, "a trace of cut");
    }

    /**
     * 15,000 kg of nickel-molybdenum catalyst sulfided from 0 to 1 in 10,000 steps and burnt back to 0
     * gives back the sulfur it took, on its one mass (before, 14.2 kg more: the mass had grown with the sulfur).
     */
    @Test
    void aSulfideAndABurnBalanceTheirSulfurOnOneMass() {
        var catalog = EventPathWorld.CATALOG.catalysts();
        var design = catalog.designs().get("nickel_molybdenum_1994").design();
        var pellet = com.wormzjl.icheme.science.catalyst.Pellet.of(design, catalog);
        var held = Wear.sulfurByRole(design, catalog);
        double kg = 15000, taken = 0;
        int steps = 10000;
        for (int k = 0; k < steps; k++) taken -= Wear.sulfiding(held, k / (double) steps, (k + 1) / (double) steps, kg).made().get("HydrogenSulfide") * Wear.SULFUR;
        var burnt = com.wormzjl.icheme.science.catalyst.Regeneration.burnStep(pellet, CatalystState.fresh(1), kg, 0, 0, 723.15, 1, held, id -> 0,
                com.wormzjl.icheme.science.catalyst.Regeneration.solidHeats(design, catalog));
        double given = burnt.conversion().made().get("SulfurDioxide") * Wear.SULFUR;
        System.out.println("REACTOR_SULFUR taken " + taken + " kg, given " + given + " kg on " + kg + " kg");
        assertEquals(taken, given, 1e-9 * taken, "the sulfur given is the sulfur taken");
        assertEquals(0, burnt.state().sulfided(), "burnt back to the oxide");
    }

    /**
     * The same round on the engine path: an oxide bed sulfides on the gas alone, then burns to its end; over the round the cycles
     * made no sulfur (what the bed took as hydrogen sulfide it gave as sulfur dioxide), and its mass fact never moved. The
     * catalyst's year is short here, so the gas and not the clock sets the pace.
     */
    @Test
    void aBedSulfidedAndBurntGivesBackItsSulfur() {
        var rig = rig(facts(true, 2), 2);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        op.catalystYear(() -> 5);
        shut(rig, -2);
        supply(rig, 4, 0, 623.15, java.util.Map.of("Hydrogen", .8, "HydrogenSulfide", .2));
        w.runTo(w.ledger.onlineTick() + 20L * ReactorOperation.CYCLE_TICKS);
        assertEquals(0, op.shown(rig.id()).feedKilogramsPerSecond(), 1e-9, "the feed is shut");
        w.ledger.reactor(w.ledger.reactor(rig.id()).withZones(Collections.nCopies(2, new ReactorUnit.Zone(2, design(), CatalystState.fresh(0)))));
        int h2s = w.model.components().indexOf("HydrogenSulfide"), so2 = w.model.components().indexOf("SulfurDioxide");
        double[] made0 = totals(op).made();
        w.runTo(w.ledger.onlineTick() + 100L * ReactorOperation.CYCLE_TICKS);
        double reached = w.ledger.reactor(rig.id()).zones().get(0).state().sulfided(), taken = made0[h2s] - totals(op).made()[h2s];
        assertTrue(reached > .9 && taken > 0, "the bed sulfides: " + reached + ", " + taken + " mol");
        for (var zone : w.ledger.reactor(rig.id()).zones()) assertEquals(2, zone.catalystKilograms(), 0, "its mass stays the oxide's");
        for (int[] at : new int[][]{{-4, 0}, {4, 0}, {0, 2}}) supply(rig, at[0], at[1], 700, java.util.Map.of("Oxygen", .1));
        w.runTo(w.ledger.onlineTick() + 300L * ReactorOperation.CYCLE_TICKS);
        double[] made1 = totals(op).made();
        double left = 0;
        for (var zone : w.ledger.reactor(rig.id()).zones()) {
            assertEquals(2, zone.catalystKilograms(), 0, "its mass stays the oxide's");
            left += zone.state().sulfided();
        }
        double given = made1[so2] - made0[so2], net = made1[h2s] - made0[h2s] + given;
        System.out.println("REACTOR_SULFUR engine: took " + taken + " mol, gave " + given + " mol as sulfur dioxide, net " + net + ", sulfided left " + left
                + " " + op.shown(rig.id()).notices());
        assertEquals(0, left, 0, "burnt to the oxide");
        assertEquals(0, net, 1e-9 * given, "the round makes no sulfur");
    }

    /**
     * A sulfided bed stripped in hot hydrogen and sulfided back: the strip leaves the metal reduced with no oxygen, so
     * the rise makes no water, and what the strip absorbed the rise releases: over the round the heat sums to 0. The unit and the
     * ledger close through both.
     */
    @Test
    void aStripAndARiseBackMakeNoWaterAndNoHeat() {
        // no quench: with no oil through the bed it chills the lower zone below the sulfiding temperature
        var rig = rig(facts(true, 2).withSets(SET, new double[]{0}), 2);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        op.catalystYear(() -> 5);
        shut(rig, -2);
        w.runTo(w.ledger.onlineTick() + 20L * ReactorOperation.CYCLE_TICKS);
        assertEquals(0, op.shown(rig.id()).feedKilogramsPerSecond(), 1e-9, "the feed is shut");
        w.ledger.reactor(w.ledger.reactor(rig.id()).withZones(Collections.nCopies(2, new ReactorUnit.Zone(2, design(), CatalystState.fresh(1)))));
        int water = w.model.components().indexOf("Water"), h2s = w.model.components().indexOf("HydrogenSulfide");
        var made0 = totals(op).made();
        double heat0 = totals(op).heat();
        close(rig, 45, "strip");
        var stripped = w.ledger.reactor(rig.id()).zones().get(0).state();
        var made1 = totals(op).made();
        double absorbed = totals(op).heat() - heat0;
        assertEquals(.9, stripped.sulfided(), .02, "stripped by a tenth: " + stripped);
        assertEquals(1, stripped.sulfided() + stripped.reduced(), 1e-12, "the metal it left is reduced");
        assertTrue(made1[h2s] > made0[h2s] && absorbed < 0, "sulfur given as hydrogen sulfide, heat absorbed: " + absorbed);
        supply(rig, 4, 0, 623.15, java.util.Map.of("Hydrogen", .8, "HydrogenSulfide", .2));
        close(rig, 100, "rise");
        var back = w.ledger.reactor(rig.id()).zones().get(1).state();
        var made2 = totals(op).made();
        double net = totals(op).heat() - heat0;
        System.out.println("REACTOR_STRIP to " + stripped.sulfided() + ", back to " + back.sulfided() + "; hydrogen sulfide " + (made1[h2s] - made0[h2s]) + " mol given, net "
                + (made2[h2s] - made0[h2s]) + ", water " + (made2[water] - made0[water]) + " mol, heat " + absorbed + " J, net " + net);
        assertEquals(1, back.sulfided(), 1e-9, "sulfided back");
        assertEquals(0, made2[water] - made0[water], 1e-9 * (made1[h2s] - made0[h2s]), "no water on the rise");
        assertEquals(0, made2[h2s] - made0[h2s], 1e-9 * (made1[h2s] - made0[h2s]), "the sulfur taken back is the sulfur given");
        assertEquals(0, net, 1e-9 * -absorbed, "the round's heat sums to 0");
    }

    /**
     * Metals on the engine path: a feed carrying nickel and vanadium. The oil loses its metals
     * at the cycle's rate (consumed tags, booked); the zones lay them at the catalyst clock ({@code 8760 / 500} = 17.5 times
     * the gas's hours), so the catalyst gains more than the oil lost: the plan's catalyst year, not a balance.
     */
    @Test
    void aFeedsMetalsAreLaidAtTheCatalystClock() {
        var rig = rig(facts(true, 150), 150, 20e-6, 60e-6);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        assertTrue(op.shown(rig.id()).converting(), "the bed converts: " + op.shown(rig.id()).notices());
        var before = w.ledger.reactor(rig.id()).zones();
        var consumed0 = totals(op).consumed();
        close(rig, 20, "metals");
        var after = w.ledger.reactor(rig.id()).zones();
        var consumed1 = totals(op).consumed();
        double lost = 0, laid = 0;
        for (String m : java.util.List.of("nickel", "vanadium")) lost += consumed1.getOrDefault(m, 0.0) - consumed0.getOrDefault(m, 0.0);
        for (int z = 0; z < after.size(); z++) {
            var a = before.get(z);
            var b = after.get(z);
            laid += (b.state().nickel() + b.state().vanadium() - a.state().nickel() - a.state().vanadium()) * a.catalystKilograms();
        }
        System.out.println("REACTOR_METALS the oil lost " + lost + " kg, the zones laid " + laid + " kg, ratio " + laid / lost + " (the clock 8760/500 = "
                + 8760.0 / ReactorOperation.YEAR_PROCESS_HOURS + ")");
        assertTrue(lost > 0, "the oil loses its metals at the cycle's rate");
        assertTrue(laid > lost, "the zones lay them at the catalyst clock: " + laid + " kg against " + lost);
    }

    /** The coke is the oil's: what the oil lost of its mass over a run is the coke its zones hold, and its cuts' tags went with it. */
    @Test
    void theCokesMassComesFromTheOil() {
        var rig = rig(true, 150);
        var w = rig.w();
        var op = rig.cuts().operation();
        w.runTo(3000);
        close(rig, 20, "coke from the oil");
        double[] made = totals(op).made(), weights = w.model.molecularWeights();
        double mass = 0, coke = 0;
        for (int i = 0; i < made.length; i++) mass += made[i] * weights[i];
        for (var zone : w.ledger.reactor(rig.id()).zones()) coke += zone.state().coke() * zone.catalystKilograms();
        System.out.println("REACTOR_COKE laid " + coke + " kg, the oil's mass moved " + mass + " kg");
        assertTrue(coke > .1, "coke is laid: " + coke);
        assertEquals(-coke, mass, 1e-6 * coke, "of the oil");
        sound(rig, "coke from the oil");
    }
}
