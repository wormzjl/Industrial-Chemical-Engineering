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
        return coked(coke, coke);
    }

    /** The rig with its top zone at {@code top} coke and the others at {@code below}, every zone sulfided. */
    private static Rig coked(double top, double below) {
        var rig = rig(true, 150);
        var w = rig.w();
        var u = w.ledger.reactor(rig.id());
        var zones = new java.util.ArrayList<ReactorUnit.Zone>();
        for (int z = 0; z < u.zones().size(); z++)
            zones.add(new ReactorUnit.Zone(150, design(), new CatalystState(z == 0 ? top : below, 0, 0, 0, 0, 0, 1, 2000)));
        w.ledger.reactor(u.withZones(zones));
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
        // the burn's temperature is the gas arriving, as the inlet islands planned it
        assertEquals(700, rig.cuts().inletKelvin(rig.id(), ReactorCut.Nozzle.FEED), 5, "the feed nozzle's gas");
        assertEquals(700, rig.cuts().inletKelvin(rig.id(), ReactorCut.Nozzle.HYDROGEN), 5, "the hydrogen nozzle's gas");
        var before = w.ledger.reactor(rig.id()).zones();
        double[] coke0 = totals(rig.cuts().operation()).coke();
        close(rig, 20, "burn");
        // The burnt coke's products are minted, one MINT record a burn cycle: the holdings and the ledger close with it, and
        // without it they do not.
        double[] coke1 = totals(rig.cuts().operation()).coke();
        int co2i = w.model.components().indexOf("CarbonDioxide");
        System.out.println("REACTOR_BURN mint CO2 " + (coke1[co2i] - coke0[co2i]) + " mol, residue without the mint " + LAST_UNMINTED);
        assertTrue(coke1[co2i] > coke0[co2i], "the coke's carbon is minted as carbon dioxide");
        assertTrue(LAST_UNMINTED > 1e-6, "without the MINT record the unit does not close: " + LAST_UNMINTED);
        var after = w.ledger.reactor(rig.id()).zones();
        for (int z = 0; z < after.size(); z++)
            System.out.println("REACTOR_BURN zone " + (z + 1) + " coke " + before.get(z).state().coke() + " -> " + after.get(z).state().coke()
                    + " sulfided " + before.get(z).state().sulfided() + " -> " + after.get(z).state().sulfided() + " kg " + before.get(z).catalystKilograms() + " -> "
                    + after.get(z).catalystKilograms() + " sintered " + after.get(z).state().sintered());
        assertTrue(after.get(0).state().coke() < before.get(0).state().coke(), "the top zone's coke burns");
        // the coke is the state's (laid with no mass): the mass moves by the sulfide's sulfur less the oxide's oxygen alone
        var held = com.wormzjl.icheme.science.catalyst.Wear.sulfurByRole(design(), EventPathWorld.CATALOG.catalysts());
        double lost = before.get(0).catalystKilograms() - after.get(0).catalystKilograms(), burnt = before.get(0).state().sulfided() - after.get(0).state().sulfided();
        assertTrue(lost > 0 && lost < held.total() * 150 * burnt * (1 + 1e-9), "its mass falls by less than the sulfur burnt: " + lost);
        assertTrue(after.get(1).state().coke() >= after.get(0).state().coke() - 1e-15, "the front moves down: the lower zone holds at least as much coke");
        int co2 = w.model.components().indexOf("CarbonDioxide"), so2 = w.model.components().indexOf("SulfurDioxide");
        assertEquals(0, totals(op).made()[co2], 0, "the coke's carbon dioxide is minted, not made");
        assertTrue(totals(op).made()[so2] > 0, "sulfur dioxide made");
        assertTrue(totals(op).heat() > 0, "the burn releases heat");
        // As the burn starts, the oxygen the effluent's account held empties: its line's planned share of it overshoots by
        // rounding once, booked as a mint (the totals above close). Bounded, not 0 as on a steady composition.
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
        assertEquals(0, rig.cuts().overdrawn(), "no account overdrawn");
        assertEquals(0, rig.cuts().ahead(), "no composition read ahead of a booking");
        assertTrue(rig.cuts().clamped() <= 1e-9 * rig.booked().grossMoles, "the clamp is rounding: " + rig.cuts().clamped() + " mol of " + rig.booked().grossMoles);
    }

    /** A cold bed does not light off: at 450 K the carbon's surface steps are 1e-13 of their rate at 700 K, and the coke stays. */
    @Test
    void aColdBedDoesNotLightOff() {
        var rig = coked(.12);
        var w = rig.w();
        regenerationGas(rig, 450, .01, 0);
        w.runTo(2000);
        long from = w.ledger.onlineTick();
        w.runTo(from + 10L * ReactorOperation.CYCLE_TICKS);
        var zones = w.ledger.reactor(rig.id()).zones();
        // the surface steps' tail: 4.6e-18 of their prefactor at 450 K, a few micromoles of carbon of the zone's 1,275 mol
        for (var z : zones) assertEquals(.12, z.state().coke(), 1e-7, "no coke burns cold");
        assertFalse(rig.cuts().operation().shown(rig.id()).conditions().contains(BedCycle.Condition.BURNING), "nothing burns");
    }

    /**
     * A sulfided zone holding no coke above a coked one: its sulfide takes the oxygen first (a sulfide burns at once, as
     * spent sulfided catalyst self-heats in air), the share the oxygen reaches, and the zone below waits for what is left.
     */
    @Test
    void aSulfideWithNoCokeTakesTheOxygenFirst() {
        var rig = coked(0, .12);
        var w = rig.w();
        regenerationGas(rig, 700, .01, 0);
        w.runTo(2000);
        var before = w.ledger.reactor(rig.id()).zones();
        close(rig, 10, "sulfide burn");
        var after = w.ledger.reactor(rig.id()).zones();
        System.out.println("REACTOR_BURN sulfide top " + before.get(0).state().sulfided() + " -> " + after.get(0).state().sulfided()
                + " below coke " + before.get(1).state().coke() + " -> " + after.get(1).state().coke());
        assertTrue(after.get(0).state().sulfided() < before.get(0).state().sulfided(), "the top zone's sulfide burns");
        assertTrue(after.get(0).state().sulfided() > 0 || after.get(1).state().coke() <= before.get(1).state().coke(), "the zone below gets what is left");
        int so2 = w.model.components().indexOf("SulfurDioxide");
        assertTrue(totals(rig.cuts().operation()).made()[so2] > 0, "sulfur dioxide made");
    }

    /**
     * A top zone burnt to its end (a trace of coke and sulfide) over a coked one: the top zone reaches coke 0 and sulfided 0
     * and is the burnt catalyst (a standard preparation); the oxygen it leaves burns the zone below; no effluent component is
     * clamped (the cycle that ends a zone's coke takes no more oxygen than the gas holds).
     */
    @Test
    void aZoneBurnsToItsEnd() {
        var rig = rig(true, 150);
        var w = rig.w();
        var u = w.ledger.reactor(rig.id());
        var zones = new java.util.ArrayList<ReactorUnit.Zone>();
        for (int z = 0; z < u.zones().size(); z++)
            zones.add(new ReactorUnit.Zone(150, design(), z == 0 ? new CatalystState(5e-5, 0, 0, 0, 0, 0, 1e-3, 2000) : new CatalystState(.12, 0, 0, 0, 0, 0, 1, 2000)));
        w.ledger.reactor(u.withZones(zones));
        regenerationGas(rig, 700, .01, 0);
        w.runTo(2000);
        var before = w.ledger.reactor(rig.id()).zones();
        close(rig, 20, "to its end");
        var after = w.ledger.reactor(rig.id()).zones();
        System.out.println("REACTOR_BURN end top coke " + after.get(0).state().coke() + " sulfided " + after.get(0).state().sulfided() + " preparation "
                + after.get(0).design().preparation() + " below coke " + before.get(1).state().coke() + " -> " + after.get(1).state().coke());
        assertEquals(0, after.get(0).state().coke(), "the top zone's coke is gone");
        assertEquals(0, after.get(0).state().sulfided(), "its sulfide is gone");
        assertEquals(com.wormzjl.icheme.science.catalyst.CatalystDesign.Preparation.STANDARD, after.get(0).design().preparation(), "the burnt catalyst is standard");
        assertTrue(after.get(1).state().coke() < before.get(1).state().coke(), "the oxygen left burns the zone below");
        assertEquals(0, totals(rig.cuts().operation()).negative(), "no effluent component clamped at 0");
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
