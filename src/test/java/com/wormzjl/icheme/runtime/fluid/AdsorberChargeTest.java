package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

/**
 * An adsorber set's charge (batch 2026-12-25-pressure-swing-adsorption, W1; plan section 8) on the facts of a purifier in an
 * {@link EventPathWorld}: whole items to what the beds hold, one adsorbent a set, no move while the set takes feed and only then,
 * every move written to the facts at once. The items through the handler are the GameTest's ({@code AdsorberGameTests}).
 */
class AdsorberChargeTest {
    private static final String CARBON = "activated_carbon", ZEOLITE = "zeolite_13x";
    /** The plan's set: four beds 3.4 m across, 6.8 m deep. */
    private static final AdsorberCharge.Size BEDS = new AdsorberCharge.Size(3.4, 4);

    record Rig(EventPathWorld w, long id, AdsorberCharge charge, Map<Long, PurifierOperation.Shown> shown, List<Long> saved, List<Long> changed) {
        PurifierUnit.Charge held() {
            var u = w.ledger.purifier(id);
            return u == null ? PurifierUnit.Charge.NONE : u.charge();
        }
    }

    static Rig rig(AdsorberCharge.Size size) {
        var w = new EventPathWorld();
        w.purifiers();
        w.runTo(100);
        var node = ReactorWorldClosureTest.at(0, 64, 0);
        var faces = List.of(PhysicalFluidTopology.Direction.SOUTH, PhysicalFluidTopology.Direction.NORTH, PhysicalFluidTopology.Direction.EAST);
        var ports = new ArrayList<PhysicalFluidTopology.Port>();
        for (var n : PurifierCut.Nozzle.values()) ports.add(new PhysicalFluidTopology.Port(node, faces.get(n.ordinal()), n.port()));
        long id = w.placePurifier(node, ports, ReactorWorldClosureTest.SHELL, 20e5);
        w.runTo(w.ledger.onlineTick() + 20);
        var shown = new HashMap<Long, PurifierOperation.Shown>();
        var saved = new ArrayList<Long>();
        var changed = new ArrayList<Long>();
        var charge = new AdsorberCharge(() -> w.ledger, w.purifiers::unit, shown::get, set -> size, saved::add);
        charge.changed(changed::add);
        return new Rig(w, id, charge, shown, saved, changed);
    }

    private static PurifierOperation.Shown shown(double feed) {
        return new PurifierOperation.Shown(feed, 0, 0, Double.NaN, 0, 0, 0, 0, List.of(), null);
    }

    @Test void theBedsHoldTheirVolumeAtTheBulkDensity() {
        assertEquals(1190, AdsorberCharge.capacityItems(BEDS, CARBON), "4 beds of 61.74 m³ at 482 kg/m³, 100 kg an item");
        assertEquals(0, AdsorberCharge.capacityItems(BEDS, "no_such_adsorbent"));
        assertEquals(0, AdsorberCharge.capacityItems(null, CARBON), "a set whose beds are not known");
        var rig = rig(BEDS);
        assertEquals(1190, rig.charge().capacityItems(rig.id(), CARBON));
        assertEquals(0, rig.charge().capacityItems(rig.id()), "an uncharged set");
        assertEquals(0, rig.charge().capacityItems(rig.id() + 1000, CARBON), "no set");
        assertNull(rig.charge().handler(rig.id() + 1000));
        var unknown = rig(null);
        assertEquals(0, unknown.charge().load(unknown.id(), CARBON, 5, false));
    }

    @Test void aSetTakesWholeItemsOfOneAdsorbentUntilItIsFull() {
        var rig = rig(BEDS);
        var c = rig.charge();
        assertEquals(10, c.load(rig.id(), CARBON, 10, true));
        assertEquals(PurifierUnit.Charge.NONE, rig.held(), "a simulated load writes nothing");
        assertEquals(10, c.load(rig.id(), CARBON, 10, false));
        assertEquals(new PurifierUnit.Charge(CARBON, 1000), rig.held(), "a part charge");
        assertEquals(10, c.items(rig.id()));
        assertEquals(1190, c.capacityItems(rig.id()));
        assertFalse(c.accepts(rig.id(), ZEOLITE));
        assertEquals(0, c.load(rig.id(), ZEOLITE, 5, false), "another adsorbent, refused");
        assertEquals(0, c.load(rig.id(), "no_such_adsorbent", 5, false));
        assertEquals(1180, c.load(rig.id(), CARBON, 2000, false), "the room left");
        assertEquals(0, c.load(rig.id(), CARBON, 1, false), "full");
        assertEquals(new PurifierUnit.Charge(CARBON, 119000), rig.held());
        // Out in stacks of at most 64, to nothing; then another adsorbent goes in.
        int given = 0;
        for (int n; (n = c.unload(rig.id(), 100, false)) > 0; given += n) assertTrue(n <= 64);
        assertEquals(1190, given);
        assertEquals(PurifierUnit.Charge.NONE, rig.held());
        assertTrue(c.accepts(rig.id(), ZEOLITE));
        assertEquals(5, c.load(rig.id(), ZEOLITE, 5, false));
    }

    @Test void nothingMovesWhileTheSetTakesFeedAndOnlyThen() {
        var rig = rig(BEDS);
        var c = rig.charge();
        assertFalse(c.running(rig.id()), "no cycle yet: it has taken nothing");
        c.load(rig.id(), CARBON, 10, false);
        rig.shown().put(rig.id(), shown(.5));
        assertTrue(c.running(rig.id()));
        assertEquals(0, c.load(rig.id(), CARBON, 1, false));
        assertEquals(0, c.unload(rig.id(), 1, false));
        rig.shown().put(rig.id(), shown(0));
        assertEquals(1, c.unload(rig.id(), 1, false), "its last cycle took nothing");
        // Loaded from a save, its next cycle not run yet.
        rig.shown().remove(rig.id());
        rig.w().ledger.purifier(rig.w().ledger.purifier(rig.id()).withState(new PurifierUnit.State(500, null, List.of())));
        assertTrue(c.running(rig.id()));
        assertEquals(0, c.unload(rig.id(), 1, false));
    }

    @Test void eachMoveWritesTheFactAtOnceAndKeepsTheRestOfTheUnit() {
        var rig = rig(BEDS);
        var c = rig.charge();
        var list = rig.w().model.components();
        double[] held = new double[list.size()];
        held[list.indexOf("Hydrogen")] = 40;
        var before = PurifierUnit.empty(rig.id(), list.size()).withHoldup(new PurifierUnit.Holdup(held, -3e4));
        rig.w().ledger.purifier(before);
        c.load(rig.id(), CARBON, 3, false);
        c.unload(rig.id(), 1, false);
        assertEquals(List.of(rig.id(), rig.id()), rig.saved());
        assertEquals(rig.saved(), rig.changed());
        var after = rig.w().ledger.purifier(rig.id());
        assertEquals(new PurifierUnit.Charge(CARBON, 200), after.charge());
        assertEquals(before.holdup(), after.holdup());
        assertEquals(before.accounts(), after.accounts());
        // What a cycle writes keeps the charge.
        assertEquals(after.charge(), after.withState(new PurifierUnit.State(500, null, List.of())).with(PurifierCut.Nozzle.FEED, DesalterUnit.Held.empty(list.size())).charge());
    }

    @Test void aSetWhoseRemovalIsQueuedTakesNothing() {
        var rig = rig(BEDS);
        assertEquals(5, rig.charge().load(rig.id(), CARBON, 5, true));
        rig.w().registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id(), null)), rig.w().ledger.nextIdentity(), null);
        assertTrue(rig.w().ledger.active().containsKey(rig.id()), "the removal is queued, not applied");
        assertEquals(0, rig.charge().load(rig.id(), CARBON, 5, false));
    }
}
