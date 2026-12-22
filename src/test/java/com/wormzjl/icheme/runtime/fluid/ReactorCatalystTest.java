package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.reactor.BedCycle;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A reactor zone's catalyst (batch 2026-12-11-catalyst-trickle-bed, W3.1; work plan 9.2) on the facts of a reactor in an
 * {@link EventPathWorld}: whole items to the zone's capacity, one design a zone, the mass-weighted mean on a load, unload
 * and load again to the bit, and every move refused while the reactor runs, is hot or holds pressure. The items through the
 * handler are the GameTest's ({@code ReactorCatalystGameTests}).
 */
class ReactorCatalystTest {
    static final int Y = 64;

    /** A reactor 2 m across of two zones, 3 m and 1 m, its outlet set {@code outletSet} Pa. */
    static FluidDeviceSpec.Reactor facts(double outletSet) {
        return new FluidDeviceSpec.Reactor(2, new double[]{3, 1}, new double[]{0, 0}, 0, new double[]{0}, new int[]{0, 1}, new double[]{.5, .5},
                false, outletSet, new double[]{0}, 0, 0);
    }

    record Rig(EventPathWorld w, long id, ReactorCatalyst catalyst, Map<Long, ReactorOperation.Shown> shown, List<Long> saved) {
        ReactorUnit.Zone zone(int z) {
            return w.ledger.reactor(id).zones().get(z);
        }
    }

    static Rig rig(double outletSet) {
        var w = new EventPathWorld();
        w.reactors();
        w.runTo(100);
        var node = ReactorWorldClosureTest.at(0, Y, 0);
        var faces = Map.of(ReactorCut.Nozzle.FEED, PhysicalFluidTopology.Direction.WEST, ReactorCut.Nozzle.HYDROGEN, PhysicalFluidTopology.Direction.EAST,
                ReactorCut.Nozzle.QUENCH, PhysicalFluidTopology.Direction.SOUTH, ReactorCut.Nozzle.EFFLUENT, PhysicalFluidTopology.Direction.NORTH);
        var ports = new ArrayList<PhysicalFluidTopology.Port>();
        for (var n : ReactorCut.Nozzle.values()) ports.add(new PhysicalFluidTopology.Port(node, faces.get(n), n.port));
        var x = facts(outletSet);
        long id = w.placeReactor(node, ports, ReactorWorldClosureTest.SHELL, x);
        w.runTo(w.ledger.onlineTick() + 20);
        var shown = new HashMap<Long, ReactorOperation.Shown>();
        var saved = new ArrayList<Long>();
        return new Rig(w, id, new ReactorCatalyst(() -> w.ledger, w.reactors::unit, shown::get, saved::add), shown, saved);
    }

    static CatalystDesign design(String id) {
        return EventPathWorld.CATALOG.catalysts().designs().get(id).design();
    }

    static ReactorOperation.Shown shown(double feed, double hydrogen, double... wells) {
        var readings = new BedCycle.Readings(wells, new double[2], 600, 0, new double[0], 0, 0, new double[2]);
        return new ReactorOperation.Shown(0, readings, Set.of(), Set.of(), List.of(), feed, hydrogen, false);
    }

    @Test void aZoneTakesWholeItemsToItsCapacityOfOneDesign() {
        var rig = rig(0);
        var c = rig.catalyst();
        var design = design("nickel_molybdenum_1994");
        double bulk = Pellet.of(design, MaterialRuntime.active().catalysts()).bulkDensity();
        int top = (int) Math.floor(Math.PI / 4 * 2 * 2 * 3 * bulk / 100), bottom = (int) Math.floor(Math.PI / 4 * 2 * 2 * 1 * bulk / 100);
        assertEquals(top, c.capacity(rig.id(), 0, design), "the top zone's volume at the design's bulk density over 100 kg");
        assertEquals(bottom, c.capacity(rig.id(), 1, design));
        var fresh = CatalystState.fresh(1);
        assertEquals(10, c.load(rig.id(), 0, design, fresh, 10, false));
        assertEquals(1000, rig.zone(0).catalystKilograms());
        assertEquals(fresh, rig.zone(0).state());
        assertSame(CatalystDesigns.intern(design), rig.zone(0).design(), "the zone holds the shared design");
        assertEquals(List.of(rig.id()), rig.saved(), "a load writes the facts and marks the save");
        // More than the room: the zone takes what it has room for.
        assertEquals(top - 10, c.load(rig.id(), 0, design, fresh, 1000, false));
        assertEquals(top * 100.0, rig.zone(0).catalystKilograms());
        assertEquals(0, c.load(rig.id(), 0, design, fresh, 1, false), "a full zone takes nothing");
        // Another design: refused while the zone holds this one; an empty zone takes it.
        var other = design("cobalt_molybdenum_1994");
        assertFalse(c.accepts(rig.id(), 0, other));
        assertEquals(0, c.load(rig.id(), 0, other, fresh, 5, false));
        assertEquals(5, c.load(rig.id(), 1, other, fresh, 5, false));
        assertEquals(0, c.load(rig.id(), 1, other, fresh, 5, true) - 5, "a simulated load takes as a real one would");
        assertEquals(500, rig.zone(1).catalystKilograms(), "a simulated load writes nothing");
    }

    @Test void aLoadMixesByMassAndAnUnloadAndReloadKeepsTheStateToTheBit() {
        var rig = rig(0);
        var c = rig.catalyst();
        var design = design("nickel_molybdenum_1994");
        var fresh = CatalystState.fresh(1);
        var worn = new CatalystState(.18, .02, .06, .01, .2, .05, .9, 6000);
        c.load(rig.id(), 0, design, fresh, 20, false);
        c.load(rig.id(), 0, design, worn, 5, false);
        var mixed = rig.zone(0).state();
        assertEquals(CatalystState.mean(List.of(fresh, worn), new double[]{2000, 500}), mixed);
        assertEquals((20 * fresh.coke() + 5 * worn.coke()) * 100, 2500 * mixed.coke(), 1e-12, "the coke closes by mass");
        assertEquals((20 * fresh.metal() + 5 * worn.metal()) * 100, 2500 * mixed.metal(), 1e-12, "the metals close by mass");
        // Unload all in stacks of at most 64, then load the items back: the same state, to the bit.
        int given = 0;
        for (int n; (n = c.unload(rig.id(), 0, 64, false)) > 0; ) given += n;
        assertEquals(25, given);
        assertEquals(ReactorUnit.Zone.EMPTY, rig.zone(0));
        assertEquals(25, c.load(rig.id(), 0, design, mixed, 25, false));
        assertEquals(mixed, rig.zone(0).state());
        assertEquals(2500, rig.zone(0).catalystKilograms());
        assertEquals(10, c.unload(rig.id(), 0, 10, false));
        assertEquals(mixed, rig.zone(0).state(), "an unload keeps the zone's state");
        assertEquals(1500, rig.zone(0).catalystKilograms());
    }

    /** Final review FR-02: items leave exactly their mass, never one the zone does not hold; what is under an item stays, unrounded. */
    @Test void anUnloadTakesExactlyTheItemsMass() {
        var rig = rig(0);
        var c = rig.catalyst();
        var design = design("nickel_molybdenum_1994");
        for (double kg : new double[]{1064, 1066, 1000}) {
            var zones = new ArrayList<>(rig.w().ledger.reactor(rig.id()) == null ? rig.w().reactors.unit(rig.id()).zones() : rig.w().ledger.reactor(rig.id()).zones());
            zones.set(0, new ReactorUnit.Zone(kg, design, CatalystState.fresh(1)));
            rig.w().ledger.reactor(rig.w().reactors.unit(rig.id()).withZones(zones));
            assertEquals(10, c.items(rig.id(), 0), kg + " kg");
            assertEquals(1, c.unload(rig.id(), 0, 1, false));
            assertEquals(kg - 100, rig.zone(0).catalystKilograms(), "one item, 100 kg");
            assertEquals(9, c.unload(rig.id(), 0, 64, false));
            assertEquals(0, c.unload(rig.id(), 0, 64, false), "no item left");
            if (kg > 1000) assertEquals(kg - 1000, rig.zone(0).catalystKilograms(), "the remainder stays");
            else assertEquals(ReactorUnit.Zone.EMPTY, rig.zone(0));
        }
    }

    /** Final review FR-05: between the drop and the queued removal the reactor still stands, and takes nothing. */
    @Test void aReactorWhoseRemovalIsQueuedTakesNothing() {
        var rig = rig(0);
        var c = rig.catalyst();
        var design = design("nickel_molybdenum_1994");
        assertEquals(5, c.load(rig.id(), 0, design, CatalystState.fresh(1), 5, true));
        rig.w().registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id(), null)), rig.w().ledger.nextIdentity(), null);
        assertTrue(rig.w().ledger.active().containsKey(rig.id()), "the removal is queued, not applied");
        assertEquals(0, c.load(rig.id(), 0, design, CatalystState.fresh(1), 5, false));
        assertEquals(0, c.items(rig.id(), 0));
    }

    @Test void everyMoveIsRefusedWhileTheReactorRunsIsHotOrHoldsPressure() {
        var rig = rig(0);
        var c = rig.catalyst();
        var design = design("nickel_molybdenum_1994");
        var fresh = CatalystState.fresh(1);
        assertNull(c.refusal(rig.id()), "a reactor with no cycle yet may be loaded");
        c.load(rig.id(), 0, design, fresh, 10, false);
        rig.shown().put(rig.id(), shown(.2, 0, 320, 320));
        assertEquals(ReactorCatalyst.Refusal.RUNNING, c.refusal(rig.id()));
        assertEquals(0, c.load(rig.id(), 0, design, fresh, 1, false));
        assertEquals(0, c.unload(rig.id(), 0, 1, false));
        rig.shown().put(rig.id(), shown(0, 0, 320, 333.15));
        assertEquals(ReactorCatalyst.Refusal.HOT, c.refusal(rig.id()), "a thermowell at 60 °C");
        assertEquals(0, c.unload(rig.id(), 0, 1, false));
        rig.shown().put(rig.id(), shown(0, 0, 320, 333.14));
        assertNull(c.refusal(rig.id()));
        assertEquals(1, c.unload(rig.id(), 0, 1, false));
        assertEquals(900, rig.zone(0).catalystKilograms());
        // FR-10: loaded from a save, its first cycle not run yet: no reading says it is stopped.
        rig.shown().remove(rig.id());
        rig.w().ledger.reactor(rig.w().ledger.reactor(rig.id()).withState(new ReactorUnit.State(500, null, List.of(), 400, List.of())));
        assertEquals(ReactorCatalyst.Refusal.RUNNING, c.refusal(rig.id()), "no cycle since the load");
        assertEquals(0, c.unload(rig.id(), 0, 1, false));
        rig.shown().put(rig.id(), shown(0, 0));
        assertNull(c.refusal(rig.id()), "its first cycle took nothing");
        var held = rig(ReactorCatalyst.LOW_PASCAL);
        assertEquals(ReactorCatalyst.Refusal.PRESSURE, held.catalyst().refusal(held.id()), "an outlet set of 2 bar");
        assertEquals(0, held.catalyst().load(held.id(), 0, design, fresh, 1, false));
    }

    /** A cycle that took feed, hydrogen or quench alone refuses as running, whatever the outlet set. */
    @Test void aReactorTakingAnyIntakeIsRunningWhateverItsOutletSet() {
        var design = design("nickel_molybdenum_1994");
        for (double outlet : new double[]{0, ReactorCatalyst.LOW_PASCAL - 1, ReactorCatalyst.LOW_PASCAL, 10e6}) {
            var rig = rig(outlet);
            for (double[] intake : new double[][]{{.2, 0, 0}, {0, .1, 0}, {0, 0, .05}}) {
                rig.shown().put(rig.id(), new ReactorOperation.Shown(0, null, Set.of(), Set.of(), List.of(), intake[0], intake[1], false,
                        new double[0], new double[0], Double.NaN, new double[]{0, intake[2]}));
                assertEquals(ReactorCatalyst.Refusal.RUNNING, rig.catalyst().refusal(rig.id()), "outlet set " + outlet + ", intake " + java.util.Arrays.toString(intake));
                assertEquals(0, rig.catalyst().load(rig.id(), 0, design, CatalystState.fresh(1), 1, false));
            }
        }
    }
}
