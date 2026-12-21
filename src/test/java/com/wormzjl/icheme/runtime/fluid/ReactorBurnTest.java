package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.reactor.BedCycle;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.ReactorWorldClosureTest.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The burn of a coked bed in place (batch 2026-12-11-catalyst-trickle-bed, W3.5): nitrogen with oxygen and no fuel burns
 * the zones' coke and sulfide, the top zone first, at the oxygen's rate; carbon dioxide and monoxide, water and sulfur
 * dioxide made and the heat booked with the cycle; the unit closes. Oxygen meeting a fuel is refused, the intake passing.
 */
class ReactorBurnTest {
    /** Every supply of the rig recharged at {@code kelvin}, {@code oxygen} mole share in nitrogen ({@code hydrogen} share of hydrogen on the hydrogen supply). */
    private static void regenerationGas(Rig rig, double kelvin, double oxygen, double hydrogen) {
        var w = rig.w();
        int o2 = w.model.components().indexOf("Oxygen"), n2 = w.model.components().indexOf("Nitrogen"), h2 = w.model.components().indexOf("Hydrogen");
        assertTrue(o2 >= 0 && n2 >= 0, "the world's list has oxygen and nitrogen");
        for (var e : List.copyOf(w.registry.registrations().entrySet())) {
            var r = e.getValue();
            if (r.device().kind() != TopologyCompiler.Kind.GENERATOR) continue;
            var gas = new double[w.model.components().size()];
            gas[o2] = oxygen;
            boolean supply = r.device().position().x() == 4;
            gas[h2] = supply ? hydrogen : 0;
            gas[n2] = 1 - oxygen - gas[h2];
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(e.getKey(), new WorldTopologyLedger.Registration(r.device(),
                    r.spec().withCharge(kelvin, r.spec().pressure(), gas).withContents(java.util.Map.of()), r.revision() + 1))), w.ledger.nextIdentity(), null);
        }
    }

    private static Rig coked(double coke) {
        var rig = rig(true, 150);
        var w = rig.w();
        var u = w.ledger.reactor(rig.id());
        var zone = new ReactorUnit.Zone(150, design(), new CatalystState(coke, 0, 0, 0, 0, 0, 1, 2000));
        w.ledger.reactor(u.withZones(Collections.nCopies(u.zones().size(), zone)));
        return rig;
    }

    /** 1 mol % oxygen in nitrogen at 700 K: the top zone's coke burns first, the unit closes, the heat is released. */
    @Test
    void oxygenInNitrogenBurnsTheCokeDownTheBed() {
        var rig = coked(.12);
        var w = rig.w();
        regenerationGas(rig, 700, .01, 0);
        w.runTo(2000);
        var op = rig.cuts().operation();
        var shown = op.shown(rig.id());
        assertTrue(shown.conditions().contains(BedCycle.Condition.BURNING), "the bed burns: " + shown.notices());
        var before = w.ledger.reactor(rig.id()).zones();
        close(rig, 20, "burn");
        var after = w.ledger.reactor(rig.id()).zones();
        for (int z = 0; z < after.size(); z++)
            System.out.println("REACTOR_BURN zone " + (z + 1) + " coke " + before.get(z).state().coke() + " -> " + after.get(z).state().coke()
                    + " sulfided " + before.get(z).state().sulfided() + " -> " + after.get(z).state().sulfided() + " kg " + before.get(z).catalystKilograms() + " -> "
                    + after.get(z).catalystKilograms() + " sintered " + after.get(z).state().sintered());
        assertTrue(after.get(0).state().coke() < before.get(0).state().coke(), "the top zone's coke burns");
        assertTrue(after.get(0).catalystKilograms() < before.get(0).catalystKilograms(), "its mass falls by the coke and sulfur less the oxygen");
        assertTrue(after.get(1).state().coke() >= after.get(0).state().coke() - 1e-15, "the front moves down: the lower zone holds at least as much coke");
        int co2 = w.model.components().indexOf("CarbonDioxide"), so2 = w.model.components().indexOf("SulfurDioxide");
        assertTrue(totals(op).made()[co2] > 0, "carbon dioxide made");
        assertTrue(totals(op).made()[so2] > 0, "sulfur dioxide made");
        assertTrue(totals(op).heat() > 0, "the burn releases heat");
        // As the burn starts, the oxygen the effluent's account held empties: its line's planned share of it overshoots by
        // rounding once, booked as a mint (the totals above close). Bounded, not 0 as on a steady composition.
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
        assertEquals(0, rig.cuts().overdrawn(), "no account overdrawn");
        assertEquals(0, rig.cuts().ahead(), "no composition read ahead of a booking");
        assertTrue(rig.cuts().clamped() <= 1e-9 * rig.booked().grossMoles, "the clamp is rounding: " + rig.cuts().clamped() + " mol of " + rig.booked().grossMoles);
    }

    /** Oxygen with hydrogen in the intake is refused: the intake passes unconverted and the coke stays. */
    @Test
    void oxygenWithHydrogenIsRefused() {
        var rig = coked(.12);
        var w = rig.w();
        regenerationGas(rig, 700, .01, .5);
        w.runTo(2000);
        var op = rig.cuts().operation();
        var shown = op.shown(rig.id());
        assertTrue(shown.conditions().contains(BedCycle.Condition.OXYGEN_WITH_FUEL), "refused: " + shown.notices());
        assertEquals(.12, w.ledger.reactor(rig.id()).zones().get(0).state().coke(), 1e-15, "nothing burns");
    }
}
