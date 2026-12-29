package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import org.junit.jupiter.api.Test;

/**
 * The line side of a storage tank (batch 2026-12-25-amine-absorption): its contents are the account of every nozzle, its cycle shares them between the
 * outlets, and its lines rest while its level moves a little.
 */
final class StorageCutTest {
    /** The slots by the shape's ports: a port's class and its place among the class name one nozzle, and its node names the tank. */
    @Test void aPortNamesItsNozzle() {
        for (int i = 0; i < 4; i++) {
            assertEquals(StorageCut.Nozzle.values()[i], StorageCut.Nozzle.of(PassiveNetwork.PhasePort.BULK, i));
            assertEquals(StorageCut.Nozzle.values()[4 + i], StorageCut.Nozzle.of(PassiveNetwork.PhasePort.LIQUID, i));
        }
        assertEquals(StorageCut.Nozzle.OVERFLOW, StorageCut.Nozzle.of(PassiveNetwork.PhasePort.OVERFLOW, 0));
        for (var nozzle : StorageCut.Nozzle.values()) {
            var port = StorageCut.KIND.port(StorageCut.identity(7, nozzle, true));
            assertEquals(7, port.unit());
            assertEquals(nozzle, port.nozzle());
            assertEquals(nozzle.inlet(), !port.generator(), nozzle + ": an inlet takes, an outlet gives");
        }
    }

    /** Tick by tick, what the nozzles book is what the contents gain: nothing stands between the tank and its lines. */
    @Test void theHoldingIsTheAccountOfEveryNozzle() {
        var rig = new StorageRig(100_000);
        rig.feed(StorageRig.water(0), 2);
        rig.second(StorageRig.water(0), 1);
        rig.draw(1.5);
        rig.drawNorth(2);
        rig.cycles(10);
        double was = rig.mass(), passed = rig.net(), gross = rig.booked.grossMoles;
        for (int k = 0; k < 20 * StorageRig.CYCLE; k++) {
            rig.w.runTo(rig.w.ledger.onlineTick() + 1);
            assertEquals(rig.net() - passed, rig.mass() - was, 1e-6, "at tick " + rig.w.ledger.onlineTick());
        }
        assertTrue(rig.booked.grossMoles > gross, "the lines ran");
        rig.sound("four lines");
    }

    /** Two pumps on a tank that runs dry: at every tick the outlets together may give no more than it holds, and neither ever takes what the other did. */
    @Test void twoOutletsNeverTakeMoreThanStands() {
        var rig = new StorageRig(40_000);
        rig.pump(false);
        rig.pump(true);
        double least = Double.POSITIVE_INFINITY, most = 0;
        for (int k = 0; k < 40 * StorageRig.CYCLE; k++) {
            rig.w.runTo(rig.w.ledger.onlineTick() + 1);
            var state = rig.unit().state();
            if (state == null) continue;
            double may = 0, holds = rig.mass();
            for (var held : state.allotted()) may += rig.mass(held);
            assertTrue(may <= holds * (1 + 1e-9) + 1e-9, "at tick " + rig.w.ledger.onlineTick() + ": " + may + " of " + holds + " kg");
            least = Math.min(least, holds);
            most = Math.max(most, may);
        }
        System.out.println("STORAGE_TWO_PUMPS most allotted " + most + " kg, least held " + least + " kg");
        assertTrue(most > 0 && least < .1 * 40_000 * .018, "they drew it down: " + least);
        rig.sound("two pumps");
    }

    /**
     * An outlet drawn at 0.5 kg/s moves the level by 0.8 mm a cycle, 7.8 Pa of head: its line's network rests on its certificate, and is solved again only
     * where the head has moved by {@link UnitCut#HEAD_STEP}, every 25 cycles or so.
     */
    @Test void aLineRestsWhileTheLevelMovesALittle() {
        var rig = new StorageRig(200_000);
        rig.draw(.5);
        rig.cycles(60);
        long island = rig.island(StorageCut.Nozzle.OUTLET_1), asked = rig.w.requests;
        double was = rig.mass();
        int steady = 0;
        for (int k = 0; k < 100; k++) {
            rig.cycles(1);
            if (rig.w.coordinator.observe(island).status().startsWith("STEADY")) steady++;
        }
        long solves = rig.w.requests - asked;
        System.out.println("STORAGE_REST solves=" + solves + " in 100 cycles, steady in " + steady + ", head " + rig.unit().state().head() + " Pa");
        assertTrue(steady >= 85, "the line rests: " + steady + " of 100 cycles");
        assertTrue(solves <= 25, "and is not solved each cycle: " + solves);
        assertEquals(.5 * 100 * 5, was - rig.mass(), .06 * 250, "it gives what its line draws while it rests");
        assertNotNull(rig.unit().state());
        rig.sound("a resting line");
    }
}
