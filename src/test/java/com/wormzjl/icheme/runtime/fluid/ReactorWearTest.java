package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Wear;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.ReactorWorldClosureTest.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The catalyst's wear at the cycle's cadence (batch 2026-12-11-catalyst-trickle-bed, W3.4 and W3.6): each converting cycle
 * steps every zone that holds the table's catalyst by {@link Wear#zoneStep} over its process hours times
 * {@code 8760 / yearProcessHours}; an oxide sulfides on the bed's own hydrogen sulfide, its gases booked with the cycle and
 * its mass a fact, and the unit's totals close.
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
        }
    }

    /**
     * An oxide catalyst (sulfided share 0) sulfides on hydrogen sulfide spiked into its hydrogen, as a plant sulfides a fresh
     * bed (an oxide is inactive, so the bed makes none of its own): its share rises, its mass rises by the sulfur taken less the
     * oxygen given, the gases (hydrogen sulfide and hydrogen taken, water made) are booked with the cycle, and the unit's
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
        var held = Wear.sulfurByRole(design(), EventPathWorld.CATALOG.catalysts());
        for (int z = 0; z < after.size(); z++)
            System.out.println("REACTOR_SULFIDING zone " + (z + 1) + " share " + mid.get(z).state().sulfided() + " -> " + after.get(z).state().sulfided()
                    + " kg " + mid.get(z).catalystKilograms() + " -> " + after.get(z).catalystKilograms());
        // The gas's hydrogen sulfide is taken down the bed: the top zone sulfides first (a front), at the rate the gas brings.
        double s0 = mid.get(0).state().sulfided(), s1 = after.get(0).state().sulfided();
        double kg0 = mid.get(0).catalystKilograms(), kg1 = after.get(0).catalystKilograms();
        assertTrue(s1 > s0, "the top zone sulfides");
        assertTrue(kg1 > kg0, "its mass rises by the sulfur less the oxygen");
        assertTrue(kg1 - kg0 < held.total() * kg0 * (s1 - s0) * (1 + 1e-9), "by less than the sulfur alone");
        assertTrue(after.get(1).state().sulfided() <= after.get(0).state().sulfided(), "the share falls down the bed");
        double kinetic = 1 - Math.exp(-20 * cycleHours(w) / Wear.SULFIDING_HOURS);
        assertTrue(s1 - s0 < kinetic, "the gas, not the kinetics, sets the rate: " + (s1 - s0) + " < " + kinetic);
    }
}
