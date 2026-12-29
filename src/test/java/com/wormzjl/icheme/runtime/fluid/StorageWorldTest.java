package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.network.OpenVessel;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A storage tank between its lines in a world (batch 2026-12-25-amine-absorption, {@code STORAGE_CUT_PLAN.md} section 8): what it takes, gives, overflows, spills and vents, and what a save keeps. */
final class StorageWorldTest {
    private static final double SECONDS = 5;

    /** Filled by one line and drawn by another, then drawn alone: each compound, tag and joule closes, and the level follows the two flows. */
    @Test void aFillingAndAnEmptyingTankClose() {
        var rig = new StorageRig(100_000);
        rig.feed(StorageRig.water(1e-3), 4);
        rig.draw(1);
        rig.cycles(6);
        double[] mass = {rig.mass(), 0, 0};
        rig.closes(() -> {
            rig.cycles(60);
            mass[1] = rig.mass();
            rig.edit(StorageRig.at(-4, StorageRig.Y, 0), r -> new WorldTopologyLedger.Registration(r.device().withGeneratorEnabled(false), r.spec(), r.revision() + 1));
            double from = rig.mass();
            rig.cycles(60);
            mass[2] = from - rig.mass();
        }, "filling and emptying");
        assertEquals(3 * 60 * SECONDS, mass[1] - mass[0], .03 * 900, "it fills by what comes less what goes");
        assertEquals(60 * SECONDS, mass[2], .03 * 300, "it empties by its draw");
        rig.sound("filling and emptying");
    }

    /** Too full, it overflows what comes; where nothing takes the overflow it rises to its shell's top and spills. Its inlet runs on, and nothing holds. */
    @Test void aFullTankOverflowsThenSpills() {
        double full = 6.1 * 997 / .018015;
        var over = new StorageRig(full);
        over.feed(StorageRig.water(0), 5);
        over.overflow();
        over.closes(() -> over.cycles(80), "overflowing");
        double held = over.liquid(), was = over.mass();
        assertTrue(held > .99 * StorageRig.TANK.capacity() && held < 1.1 * StorageRig.TANK.capacity(), "it stands at its overflow: " + held);
        assertEquals(0, over.unit().state().spilled(), "and spills nothing");
        double through = over.booked.grossMoles;
        over.cycles(20);
        assertEquals(was, over.mass(), 100, "as much goes as comes");
        assertEquals(2 * 5 * 20 * SECONDS / .018015, over.booked.grossMoles - through, .05 * 2 * 500 / .018015, "through the overflow's line");
        over.sound("overflowing");

        var spill = new StorageRig(full);
        spill.feed(StorageRig.water(0), 5);
        double top = StorageRig.FOOTPRINT * (StorageRig.TANK.height() + OpenVessel.FREEBOARD);
        spill.closes(() -> spill.cycles(180), "spilling");
        System.out.println("STORAGE_SPILL holds " + spill.liquid() + " m3 of " + top + ", spills " + spill.unit().state().spilled() / SECONDS + " kg/s");
        assertEquals(top, spill.liquid(), .01 * top, "it stands at its shell's top");
        assertEquals(5, spill.unit().state().spilled() / SECONDS, .1, "and spills what comes");
        assertTrue(spill.operation().shown(spill.id, StorageRig.TANK.capacity()).spilled() > 0, "its page says so");
        spill.sound("spilling");
    }

    /** A dry tank gives nothing: the pump behind it stands with no hold, and draws again by itself when liquid comes. */
    @Test void aDryTankGivesNothing() {
        var rig = new StorageRig(20_000);
        rig.pump(false);
        rig.cycles(40);
        double dry = rig.mass(), drawn = rig.booked.grossMoles;
        rig.cycles(10);
        assertTrue(dry < 20, "pumped dry: " + dry + " kg");
        assertEquals(drawn, rig.booked.grossMoles, 60, "and no more is drawn");
        rig.sound("dry");
        rig.feed(StorageRig.water(0), 2);
        rig.cycles(30);
        double again = rig.booked.grossMoles;
        rig.cycles(20);
        // Each kilogram passes twice: in and out.
        assertEquals(2 * 2 * 20 * SECONDS / .018015, rig.booked.grossMoles - again, .1 * 400 / .018015, "it runs again on what comes");
        rig.sound("wet again");
    }

    /** The gas a feed brings leaves by the roof: told once for the air, and booked once as gone from the world. */
    @Test void gasLeavesByTheRoof() {
        var rig = new StorageRig(100_000);
        int nitrogen = rig.w.model.components().indexOf("Nitrogen");
        double[] told = new double[2];
        rig.operation().losses((tank, spill, out, kilograms) -> {
            assertFalse(spill, "nothing spills");
            assertEquals(rig.id, tank.device().id());
            told[0] += out.moles()[nitrogen];
            told[1] += kilograms;
        });
        rig.feed(StorageRig.water(1e-2), 2);
        double held = rig.unit().contents().account().moles()[nitrogen], gone = rig.w.ledger.snapshot().destroyed().moles()[nitrogen];
        rig.closes(() -> rig.cycles(60), "venting");
        double came = rig.booked.moles[nitrogen], stays = rig.unit().contents().account().moles()[nitrogen] - held;
        System.out.println("STORAGE_VENT nitrogen came " + came + ", stays " + stays + ", told " + told[0] + " mol; " + told[1] + " kg in all");
        assertTrue(came > 0 && told[0] > .8 * came, "the nitrogen leaves by the roof: " + told[0] + " of " + came);
        assertEquals(came - stays, told[0], 1e-9 * came, "what does not stay is told");
        assertEquals(told[0], rig.w.ledger.snapshot().destroyed().moles()[nitrogen] - gone, 1e-9 * came, "and booked once");
        assertTrue(rig.operation().vent(rig.id)[0] > 0, "the roof is heard");
        rig.sound("venting");
    }

    /** Two nozzles are two networks: an edit on one's line leaves the other's network as it is. */
    @Test void twoNozzlesAreTwoNetworks() {
        var rig = new StorageRig(200_000);
        rig.draw(1);
        rig.drawNorth(1);
        rig.feed(StorageRig.water(0), 1);
        rig.cycles(10);
        long east = rig.island(StorageCut.Nozzle.OUTLET_1), north = rig.island(StorageCut.Nozzle.OUTLET_2), feed = rig.island(StorageCut.Nozzle.INLET_1);
        assertNotEquals(east, north);
        assertNotEquals(east, feed);
        assertNull(rig.island(StorageCut.Nozzle.INLET_2), "a nozzle with no line has no network");
        for (var s : rig.w.coordinator.snapshots()) assertTrue(s.graph().reservoirs().stream().noneMatch(n -> n.id() == rig.id), "the tank is a node of none");
        rig.w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.w.registry.at(StorageRig.at(0, StorageRig.Y, -3)).orElseThrow().device().id(), null)), rig.w.ledger.nextIdentity(), null);
        rig.cycles(4);
        assertEquals(east, rig.island(StorageCut.Nozzle.OUTLET_1), "the east line's network stands");
        assertEquals(feed, rig.island(StorageCut.Nozzle.INLET_1), "and the feed's");
        rig.sound("two networks");
    }

    /** One outlet's network is held: the tank's cycles and its other lines run on, what the held one may still give stays set aside, and once it recovers nothing was taken twice. */
    @Test void aHeldLineLeavesTheOthersRunning() {
        var rig = new StorageRig(200_000);
        rig.feed(StorageRig.water(0), 2);
        rig.draw(3);
        rig.drawNorth(1);
        rig.cycles(10);
        rig.closes(() -> {
            // A line at rest solves nothing, so nothing of it fails: its valve is set to another flow, and whatever network the edit makes of it fails.
            rig.w.beforeSolves = () -> rig.w.failing.add(rig.island(StorageCut.Nozzle.OUTLET_2));
            rig.w.registry.submit(List.of(changed(rig, 1.5)), rig.w.ledger.nextIdentity(), null);
            rig.cycles(20);
            long held = rig.island(StorageCut.Nozzle.OUTLET_2);
            assertTrue(rig.w.coordinator.held(held), "the north line is held: " + rig.w.coordinator.observe(held).status());
            double through = rig.booked.grossMoles;
            long next = rig.operation().nextCycle(rig.id);
            rig.cycles(20);
            assertTrue(rig.operation().nextCycle(rig.id) >= next + 18L * StorageRig.CYCLE, "the tank's cycles run on");
            assertEquals(5 * 20 * SECONDS / .018015, rig.booked.grossMoles - through, .05 * 500 / .018015, "and so do the feed and the east line");
            rig.unhurt("while it is held");
            rig.w.beforeSolves = () -> { };
            rig.w.failing.clear();
            // A held network is asked again at most 64 cycles after its last failure.
            rig.cycles(90);
        }, "a held line");
        long again = rig.island(StorageCut.Nozzle.OUTLET_2);
        assertFalse(rig.w.coordinator.held(again), "it recovers: " + rig.w.coordinator.observe(again).status());
        rig.unhurt("after it");
    }

    private static WorldTopologyLedger.Edit changed(StorageRig rig, double kg) {
        var was = rig.w.registry.at(StorageRig.at(0, StorageRig.Y, -2)).orElseThrow();
        var control = new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW, kg, new java.util.UUID(8, 4), 2);
        return new WorldTopologyLedger.Edit(was.device().id(), new WorldTopologyLedger.Registration(was.device().withControl(control), was.spec(), was.revision() + 1));
    }

    /** A save in a cycle and one between two keep the contents to the bit, by state and by facts alone; loaded, both run on to the same level. */
    @Test void aSaveKeepsEveryMole() {
        for (int off : new int[] {0, 37}) {
            var rig = new StorageRig(100_000);
            rig.feed(StorageRig.water(1e-3), 3);
            rig.draw(1);
            rig.cycles(20);
            while (rig.w.ledger.onlineTick() % StorageRig.CYCLE != off) rig.w.runTo(rig.w.ledger.onlineTick() + 1);
            var was = rig.unit();
            var exact = rig.loaded();
            var facts = rig.onFacts();
            assertEquals(was.state().nextCycle(), exact.ledger.storage(rig.id).state().nextCycle(), "the state is read");
            assertNull(facts.ledger.storage(rig.id).state(), "and dropped where it is another format's");
            for (var w : List.of(exact, facts)) {
                var h = w.ledger.storage(rig.id).contents();
                assertArrayEquals(was.contents().account().moles(), h.account().moles(), "every mole");
                assertEquals(was.contents().account().energy(), h.account().energy(), "every joule");
                assertEquals(was.contents().tags(), h.tags(), "every tag");
            }
            rig.cycles(40);
            for (var w : List.of(exact, facts)) {
                w.runTo(rig.w.ledger.onlineTick());
                assertTrue(w.held.isEmpty(), "no hold after the load: " + w.held);
                assertEquals(0, w.storages.overdrawn());
                // The lines start their slices again, and on the facts alone the outlet waits for a first table: some cycles' flow apart.
                assertEquals(rig.mass(), rig.mass(w.ledger.storage(rig.id).contents()), 80, "it runs on at offset " + off);
            }
        }
    }

    /** A tank taken away takes its contents out of the world. */
    @Test void aRemovedTankIsBooked() {
        var rig = new StorageRig(100_000);
        rig.cycles(5);
        var held = rig.unit().contents();
        var before = rig.w.ledger.snapshot().destroyed();
        rig.w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id, null)), rig.w.ledger.nextIdentity(), null);
        rig.cycles(2);
        var after = rig.w.ledger.snapshot().destroyed();
        assertNull(rig.w.ledger.storage(rig.id), "its unit is gone");
        for (int i = 0; i < held.account().moles().length; i++) assertEquals(held.account().moles()[i], after.moles()[i] - before.moles()[i], 1e-9 * (1 + held.account().moles()[i]), "component " + i);
        assertEquals(held.account().energy(), after.totalEnergy() - before.totalEnergy(), 1e-9 * Math.abs(held.account().energy()), "and its energy");
    }

    /** A tank placed with a charge holds exactly it, booked once as made; no load gives it again, and one its shell cannot hold is refused. */
    @Test void aStartingChargeIsBookedOnce() {
        var made = new EventPathWorld().ledger.snapshot().constructed();
        var rig = new StorageRig(100_000);
        int water = rig.w.model.components().indexOf("Water");
        assertEquals(100_000, rig.unit().contents().account().moles()[water], "it holds what its placing names");
        var now = rig.w.ledger.snapshot().constructed();
        assertEquals(100_000, now.moles()[water] - made.moles()[water], 1e-6, "made once");
        assertEquals(rig.unit().contents().account().energy(), now.totalEnergy() - made.totalEnergy(), 1e-6 * Math.abs(now.totalEnergy()), "with its energy");
        assertNull(rig.w.ledger.active().get(rig.id).charge(), "its registration names it no more");
        for (var w : List.of(rig.loaded(), rig.onFacts())) {
            w.runTo(w.ledger.onlineTick() + 200);
            assertArrayEquals(rig.unit().contents().account().moles(), w.ledger.storage(rig.id).contents().account().moles(), 1e-6, "no load gives it again");
            assertEquals(100_000, w.ledger.snapshot().constructed().moles()[water] - made.moles()[water], 1e-6);
        }
        var w = new EventPathWorld();
        w.storages();
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> w.placeStorage(StorageRig.at(0, StorageRig.Y, 0), StorageRig.PORTS, StorageRig.TANK, new StartingCharge(Map.of("Water", 1e6), 298.15)), "18 m3 in a tank of 6");
    }
}
