package com.wormzjl.icheme.runtime.fluid;

import java.util.List;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.ReactorWorldClosureTest.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The reactor unit's cycle on its failure paths (the W2 code review): a result that is not finite passes the intake unconverted
 * and books nothing else (W2R-01); a layout edit asks one table, and a table on another zone count never reaches the bed
 * (W2R-03, W2R-08); a saved job on a layout that changed is dropped, not thrown (W2R-03).
 */
class ReactorOperationTest {
    /** Counts the tables asked, solving each at once. */
    static final class Counting implements ReactorOperation.Solves {
        int asked;

        @Override public boolean submit(long unit, com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model, com.wormzjl.icheme.science.reactor.BedSolve.Inputs inputs,
                                        java.util.function.Consumer<ReactorOperation.Answer> done) {
            asked++;
            return ReactorOperation.INLINE.submit(unit, model, inputs, done);
        }
    }

    private static void edit(Rig rig, FluidDeviceSpec.Reactor moved) {
        var w = rig.w();
        var r = w.registry.registrations().get(rig.id());
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.id(), new WorldTopologyLedger.Registration(r.device(), r.spec().withReactor(moved), r.revision() + 1))),
                w.ledger.nextIdentity(), null);
    }

    private static FluidDeviceSpec.Reactor withHeights(FluidDeviceSpec.Reactor x, double[] heights, double[] capacities, double[] valves, double[] sets, int[] wellZones, double[] wellDepths) {
        return new FluidDeviceSpec.Reactor(x.diameter(), heights, capacities, heights.length > 1 ? x.quenchMask() : 0, valves, wellZones, wellDepths, x.designed(), x.outletSet(),
                sets, x.inletStep(), x.quenchStep());
    }

    @Test
    void aResultThatIsNotFinitePassesTheIntakeUnconverted() {
        var rig = rig(true, 150);
        var op = rig.cuts().operation();
        // Every table the worker returns has its entries' values cut short of their mask: the bed's arithmetic cannot apply it.
        // (Entries that are not numbers convert nothing: the cycle reads no extent above 0 from them; the cycle's finite check
        // is the backstop behind the bounded shift.)
        op.solves((unit, model, inputs, done) -> ReactorOperation.INLINE.submit(unit, model, inputs, answer -> {
            var outcome = answer.outcome();
            if (outcome instanceof com.wormzjl.icheme.science.reactor.BedSolve.Solved s) {
                var t = s.table();
                var zones = new java.util.ArrayList<com.wormzjl.icheme.science.reactor.BedTable.Zone>();
                for (var z : t.zones())
                    zones.add(new com.wormzjl.icheme.science.reactor.BedTable.Zone(new com.wormzjl.icheme.science.reactor.BedTable.Entries(z.entries().mask(), new double[0],
                            z.entries().kelvin(), z.entries().kernel()), z.inletKelvin(), z.halfKelvin(), z.outletKelvin(), z.meanKelvin(), z.heatPerKilogram(), z.wellKelvin(),
                            z.pressureDrop(), z.wetting(), z.inletEnthalpyPerFeed(), z.inletHydrogenPerFeed(), z.hydrogenMolarEnthalpy(), z.inletCapacityPerFeed()));
                var broken = new com.wormzjl.icheme.science.reactor.BedTable(t.axis(), t.records(), t.reference(), zones, t.notices(), t.laws());
                outcome = new com.wormzjl.icheme.science.reactor.BedSolve.Solved(broken, s.passes(), s.conditions(), s.classes(), s.readings());
            }
            done.accept(new ReactorOperation.Answer(outcome, answer.wall()));
        }));
        rig.w().runTo(3000);
        assertNotNull(op.table(rig.id()), "the first table is in force");
        long failed = op.failed(), next = op.nextCycle(rig.id());
        assertDoesNotThrow(() -> close(rig, 10, "not finite"));
        assertTrue(op.failed() > failed, "the cycles that could not convert are counted: " + failed + " then " + op.failed() + "; " + op.shown(rig.id()));
        assertTrue(op.nextCycle(rig.id()) > next, "the cycles go on");
        var shown = op.shown(rig.id());
        assertFalse(shown.converting(), "the intake passes unconverted: " + shown);
        assertTrue(shown.notices().stream().anyMatch(n -> n.startsWith(ReactorOperation.CYCLE_FAILED)), shown.notices().toString());
        sound(rig, "not finite");
    }

    /**
     * What a converting cycle allocates on the server thread (review W2R-04), counted by the thread's allocated bytes, not
     * timed: the whole cycle and, inside it, the bed's arithmetic. Printed as REACTOR_ALLOC.
     */
    @Test
    void aCycleAllocatesItsWorkOnly() {
        var rig = rig(true, 150);
        var w = rig.w();
        w.runTo(3000);
        var d = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.class;
        boolean enabled = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED;
        com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = true;
        long c0 = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorCycles.sum(), b0 = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorCycleBytes.sum(),
                bed0 = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorBedBytes.sum();
        try {
            w.runTo(w.ledger.onlineTick() + 20L * ReactorOperation.CYCLE_TICKS);
        } finally {
            com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.ENABLED = enabled;
        }
        long cycles = com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorCycles.sum() - c0;
        long bytes = (com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorCycleBytes.sum() - b0) / Math.max(1, cycles);
        long bed = (com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.reactorBedBytes.sum() - bed0) / Math.max(1, cycles);
        System.out.println("REACTOR_ALLOC cycles=" + cycles + " bytes a cycle=" + bytes + " of which the bed's=" + bed + " components=" + w.model.components().size()
                + " tags=" + w.model.tagModel().tagCount() + " log entries=" + rig.cuts().logs(rig.id()).size());
        assertTrue(cycles >= 19, "the cycles ran: " + cycles);
        assertTrue(rig.cuts().operation().shown(rig.id()).converting());
    }

    /**
     * The wall reads the bed (W2.11, review W2R-14): the table in force carries the reference effluent's state at the last
     * zone's outlet temperature and the outlet pressure set, holding the hydrogen sulfide the bed made.
     */
    @Test
    void theTableCarriesTheWallsOutletState() {
        var rig = rig(true, 150);
        rig.w().runTo(3000);
        var op = rig.cuts().operation();
        var table = op.table(rig.id());
        assertNotNull(table, "a table is in force");
        var wall = op.wall(rig.id());
        assertNotNull(wall, "its wall node");
        var x = rig.w().registry.registrations().get(rig.id()).spec().reactor();
        assertEquals(table.zones().get(table.zones().size() - 1).outletKelvin(), wall.state().temperature(), 1e-9);
        assertEquals(x.outletSet(), wall.state().pressure(), 1e-6 * x.outletSet());
        int h2s = table.axis().components().indexOf("HydrogenSulfide");
        assertTrue(h2s >= 0 && wall.inventory().moles()[h2s] > 0, "the wall sees the hydrogen sulfide made");
    }

    /**
     * The wall reads the reactor (W2.11): an {@link Integrity} as the world installs it finds the reactor's shell a vessel and,
     * at its cadence, rates its wall on the outlet state the cycles hand it. Printed as REACTOR_WALL.
     */
    @Test
    void theWallRatesOnTheReactorsContents() {
        var rig = rig(true, 150);
        var w = rig.w();
        var health = new MachineHealth(w.ledger, w.registry::owner, w.coordinator, id -> false, id -> null, () -> new com.wormzjl.icheme.science.machine.Wear.Settings(true, 1, 1));
        var standards = FluidWorldAuthority.corrosionStandards(EventPathWorld.CATALOG, w.model);
        var integrity = new Integrity(w.ledger, w.registry::owner, w.coordinator, health, () -> Integrity.Settings.DEFAULT, new Integrity.Host() {
            public boolean close(long id) { return true; }
            public boolean open(long id) { return true; }
            public void release(long id) {}
            public double corrosiveAir(PhysicalFluidTopology.Position p) { return 0; }
            public com.wormzjl.icheme.science.integrity.CorrosionStandard standard(List<String> compounds) { return standards.apply(compounds); }
        });
        rig.cuts().operation().integrity(integrity);
        for (long t = 200; t <= 3000; t += ReactorOperation.CYCLE_TICKS) {
            w.runTo(t);
            integrity.cadence();
        }
        assertEquals(Integrity.Kind.VESSEL, integrity.kindOf(rig.id()), "the reactor's shell is a vessel");
        var wall = integrity.wall(rig.id());
        assertNotNull(wall, "its wall");
        System.out.println("REACTOR_WALL mechanism=" + wall.mechanism() + " rate=" + wall.rate() + " mm/y");
        assertTrue(wall.rate() > 0, "the wall corrodes on the bed's hot hydrogen sulfide: " + wall);
        assertNotEquals(com.wormzjl.icheme.science.integrity.Mechanism.HYDROGEN_ATTACK, wall.mechanism(), "a chrome steel wall stands the bed's hydrogen");
    }

    /**
     * Free water carried in the feed (review W2R-10, a desalter's): at the bed's 350 °C and 50 to 60 bar water boils at about
     * 270 °C, so it is vapour at any load. The feed source carries 5 mol % water; the bed converts, carries the water and
     * refuses no table.
     */
    @Test
    void aFeedCarryingWaterConverts() {
        var rig = rig(true, 150);
        var w = rig.w();
        var r = w.registry.registrations().get(rig.feedSource());
        var wet = r.spec().composition().clone();
        int water = w.model.components().indexOf("Water");
        for (int i = 0; i < wet.length; i++) wet[i] *= .95;
        wet[water] += .05;
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(rig.feedSource(), new WorldTopologyLedger.Registration(r.device(),
                r.spec().withCharge(r.spec().temperature(), r.spec().pressure(), wet), r.revision() + 1))), w.ledger.nextIdentity(), null);
        w.runTo(4000);
        var op = rig.cuts().operation();
        var shown = op.shown(rig.id());
        assertTrue(shown.converting(), "the wet feed converts: " + shown.notices());
        assertTrue(shown.notices().stream().noneMatch(n -> n.startsWith(ReactorOperation.TABLE_REFUSED)), "no table refused: " + shown.notices());
        assertTrue(op.table(rig.id()).axis().components().contains("Water"), "the water came in and is on the table's axis");
    }

    /** A drawing without its nozzles (review W2R-13): the reactor registers no ports and its unit never cycles or throws. */
    @Test
    void aReactorWithNoPortsStandsIdle() {
        var w = new EventPathWorld();
        w.reactors();
        w.runTo(100);
        long id = w.placeReactor(at(0, Y, 0), List.of(), SHELL, facts(true, 150));
        assertDoesNotThrow(() -> w.runTo(2000));
        assertNull(w.reactors.operation().table(id), "no table: it takes nothing");
    }

    @Test
    void aLayoutEditAsksOneTable() {
        var rig = rig(true, 150);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        var counting = new Counting();
        op.solves(counting);
        var x = w.registry.registrations().get(rig.id()).spec().reactor();
        edit(rig, withHeights(x, new double[]{1.2, 1}, x.zoneCapacities(), x.valveCapacities(), x.quenchSets(), x.wellZones(), x.wellDepths()));
        w.runTo(w.ledger.onlineTick() + 6L * ReactorOperation.CYCLE_TICKS);
        assertEquals(1, counting.asked, "one table for one layout edit");
        assertTrue(op.shown(rig.id()).converting(), "the bed converts on the new table");
        sound(rig, "layout edit");
    }

    @Test
    void aTableOnAnotherZoneCountNeverReachesTheBed() {
        var rig = rig(true, 150);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        var x = w.registry.registrations().get(rig.id()).spec().reactor();
        edit(rig, withHeights(x, new double[]{2}, new double[]{x.zoneCapacities()[0]}, new double[0], new double[0], new int[]{0}, new double[]{.5}));
        w.runTo(w.ledger.onlineTick() + ReactorOperation.CYCLE_TICKS + 10);
        var shown = op.shown(rig.id());
        assertNotNull(shown);
        assertEquals(0, op.failed(), "no cycle failed: the old table is not applied");
        sound(rig, "zone count");
        // A saved job on the old layout, restored on the new one, is dropped and nothing escapes.
        op.forget(rig.id());
        assertDoesNotThrow(() -> op.cycledThrough(rig.id(), w.ledger.onlineTick()));
    }

    /**
     * A control loop's planned quench set (W4.3, {@link ReactorCut#controlPlans}) replaces the stored set: the quench valve
     * passes the plan, the facts keep the stored set, and a plan of NaN hands the valve back to it.
     */
    @Test
    void aQuenchPlanDrivesTheValve() {
        var rig = rig(true, 150);
        var w = rig.w();
        var op = rig.cuts().operation();
        w.runTo(3000);
        double stored = op.shown(rig.id()).readings().quenchKilogramsPerSecond()[0];
        double[] plan = {2 * QUENCH_SET};
        rig.cuts().controlPlans((id, k) -> k == 0 ? plan[0] : Double.NaN);
        w.runTo(w.ledger.onlineTick() + 20L * ReactorOperation.CYCLE_TICKS);
        double planned = op.shown(rig.id()).readings().quenchKilogramsPerSecond()[0];
        System.out.println("REACTOR_QUENCH_PLAN stored " + stored + " planned " + planned + " kg/s");
        assertEquals(QUENCH_SET, stored, .1 * QUENCH_SET, "the stored set");
        assertEquals(2 * QUENCH_SET, planned, .1 * QUENCH_SET, "the plan in force");
        assertEquals(QUENCH_SET, w.registry.registrations().get(rig.id()).spec().reactor().quenchSets()[0], 0, "the facts keep the stored set");
        plan[0] = Double.NaN;
        w.runTo(w.ledger.onlineTick() + 20L * ReactorOperation.CYCLE_TICKS);
        assertEquals(QUENCH_SET, op.shown(rig.id()).readings().quenchKilogramsPerSecond()[0], .1 * QUENCH_SET, "no plan: the stored set again");
        sound(rig, "quench plan");
    }
}
