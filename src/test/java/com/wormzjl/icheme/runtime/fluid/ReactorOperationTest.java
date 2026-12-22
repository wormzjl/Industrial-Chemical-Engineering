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
     * Feed and hydrogen shut (review FR-03): the first cycle that takes neither reads no thermowell and no bed temperature, so the
     * stopped bed is cold and its loading waits on the outlet set alone.
     */
    @Test
    void aStoppedBedReadsNoTemperature() {
        var rig = rig(true, 150);
        var w = rig.w();
        var op = rig.cuts().operation();
        w.runTo(3000);
        assertTrue(op.shown(rig.id()).readings().wellKelvin()[0] > 600, "the bed runs hot");
        shut(rig, -2);
        shut(rig, 2);
        int cycles = 0;
        while (op.shown(rig.id()).feedKilogramsPerSecond() + op.shown(rig.id()).hydrogenKilogramsPerSecond() > 0 && cycles++ < 100)
            w.runTo(w.ledger.onlineTick() + ReactorOperation.CYCLE_TICKS);
        var shown = op.shown(rig.id());
        System.out.println("REACTOR_STOP cycles " + cycles + " quench " + shown.quenchKilogramsPerSecond()[0] + " " + shown.notices());
        assertEquals(0, shown.feedKilogramsPerSecond() + shown.hydrogenKilogramsPerSecond(), "nothing enters the bed's top");
        assertNull(shown.readings(), "a bed with nothing through it reads no temperature");
        assertTrue(shown.quenchKilogramsPerSecond()[0] > 0 && shown.intake(), "the quench left open still runs, and is shown");
        var catalyst = new ReactorCatalyst(() -> w.ledger, w.reactors::unit, op::shown, id -> { });
        assertNotEquals(ReactorCatalyst.Refusal.HOT, catalyst.refusal(rig.id()), "no thermowell keeps it hot");
        var x = w.registry.registrations().get(rig.id()).spec().reactor();
        edit(rig, x.withSets(1.5e5, new double[]{0}));
        w.runTo(w.ledger.onlineTick() + 2L * ReactorOperation.CYCLE_TICKS);
        assertFalse(op.shown(rig.id()).intake(), "the quench is shut too");
        assertNull(catalyst.refusal(rig.id()), "a stopped reactor at low pressure loads");
    }

    /**
     * Loading against the outlet set: under the loading pressure a reactor still refuses while its cycles take feed or hydrogen;
     * with a set of 0 its cycle takes nothing from its accounts, so it is stopped at once and loads.
     */
    @Test
    void aReactorThatTakesIntakeRefusesLoadingAtAnyOutletSet() {
        var rig = rig(true, 150);
        var w = rig.w();
        var op = rig.cuts().operation();
        var catalyst = new ReactorCatalyst(() -> w.ledger, w.reactors::unit, op::shown, id -> { });
        w.runTo(3000);
        var x = w.registry.registrations().get(rig.id()).spec().reactor();
        edit(rig, x.withSets(1.5e5, x.quenchSets()));
        int taking = 0;
        for (int k = 0; k < 6; k++) {
            w.runTo(w.ledger.onlineTick() + ReactorOperation.CYCLE_TICKS);
            var shown = op.shown(rig.id());
            if (shown.feedKilogramsPerSecond() + shown.hydrogenKilogramsPerSecond() <= 0) continue;
            taking++;
            assertEquals(ReactorCatalyst.Refusal.RUNNING, catalyst.refusal(rig.id()), "it takes intake at 1.5 bar");
        }
        assertTrue(taking > 0, "the reactor takes intake at 1.5 bar");
        edit(rig, x.withSets(0, x.quenchSets()));
        w.runTo(w.ledger.onlineTick() + 2L * ReactorOperation.CYCLE_TICKS);
        double[] made = totals(op).made();
        var before = w.ledger.reactor(rig.id()).held(ReactorCut.Nozzle.EFFLUENT).account().moles();
        w.runTo(w.ledger.onlineTick() + 5L * ReactorOperation.CYCLE_TICKS);
        assertFalse(op.shown(rig.id()).intake(), "no outlet set: the cycle takes nothing");
        assertArrayEquals(made, totals(op).made(), "and makes nothing");
        var after = w.ledger.reactor(rig.id()).held(ReactorCut.Nozzle.EFFLUENT).account().moles();
        for (int i = 0; i < after.length; i++) assertTrue(after[i] <= before[i], "and gives the effluent nothing");
        assertNull(catalyst.refusal(rig.id()), "a stopped reactor loads");
    }

    /**
     * A rebuilt reactor's zones follow its drawing (review FR-04). Two zones to three: an empty third zone. Three to two, the top
     * one shorter: the lost zone's catalyst and what the shortened one has no room for leave as whole items, once they can be
     * dropped. One table is asked for each layout, and a load asks the saved one again.
     */
    @Test
    void aRebuiltReactorsZonesFollowItsDrawing() {
        var f = facts(true, 400);
        var rig = rig(new FluidDeviceSpec.Reactor(.9, f.zoneHeights(), f.zoneCapacities(), f.quenchMask(), f.valveCapacities(), f.wellZones(), f.wellDepths(), true, f.outletSet(),
                f.quenchSets(), 0, 0), 400);
        var w = rig.w();
        w.runTo(3000);
        var op = rig.cuts().operation();
        var dropped = new java.util.ArrayList<ReactorUnit.Zone>();
        boolean[] loaded = {false};
        op.catalystDrop((id, zones) -> loaded[0] && dropped.addAll(zones));
        var counting = new Counting();
        op.solves(counting);
        var x = w.registry.registrations().get(rig.id()).spec().reactor();
        edit(rig, new FluidDeviceSpec.Reactor(x.diameter(), new double[]{1, 1, 1}, new double[]{400, 400, 0}, 1, new double[]{.02, 0}, new int[]{0, 1, 2}, new double[]{.5, .5, .5},
                true, x.outletSet(), new double[]{QUENCH_SET, 0}, x.inletStep(), x.quenchStep()));
        w.runTo(w.ledger.onlineTick() + 6L * ReactorOperation.CYCLE_TICKS);
        var zones = w.ledger.reactor(rig.id()).zones();
        assertEquals(3, zones.size(), "the drawing's third zone");
        assertFalse(zones.get(2).holds(), "empty");
        assertEquals(1, counting.asked, "one table for the layout");
        assertTrue(op.shown(rig.id()).converting(), "the bed converts on it: " + op.shown(rig.id()).notices());

        var full = new ReactorUnit.Zone(400, design(), zones.get(0).state());
        w.ledger.reactor(w.ledger.reactor(rig.id()).withZones(List.of(zones.get(0), zones.get(1), full)));
        edit(rig, new FluidDeviceSpec.Reactor(x.diameter(), new double[]{.5, 1}, new double[]{200, 400}, 1, new double[]{.02}, new int[]{0, 1}, new double[]{.25, .5},
                true, x.outletSet(), new double[]{QUENCH_SET}, x.inletStep(), x.quenchStep()));
        w.runTo(w.ledger.onlineTick() + 3L * ReactorOperation.CYCLE_TICKS);
        assertEquals(3, w.ledger.reactor(rig.id()).zones().size(), "the catalyst stays while it cannot be dropped");
        loaded[0] = true;
        int asked = counting.asked;
        w.runTo(w.ledger.onlineTick() + 6L * ReactorOperation.CYCLE_TICKS);
        zones = w.ledger.reactor(rig.id()).zones();
        assertEquals(2, zones.size(), "the lost zone is gone");
        int kept = ReactorCatalyst.capacity(w.registry.registrations().get(rig.id()).spec().reactor(), 0, design());
        assertEquals(kept * 100.0, zones.get(0).catalystKilograms(), "the shortened zone holds what it has room for");
        assertTrue(kept > 0 && kept < 4, "the shortened zone's room: " + kept);
        assertEquals(400, zones.get(1).catalystKilograms(), "the other keeps its own");
        assertEquals(1200, zones.stream().mapToDouble(ReactorUnit.Zone::catalystKilograms).sum() + dropped.stream().mapToDouble(ReactorUnit.Zone::catalystKilograms).sum(), 0, "no catalyst is lost");
        for (var zone : dropped) assertEquals(0, zone.catalystKilograms() % 100, "whole items");
        assertTrue(counting.asked - asked <= 1, "at most one table for what was dropped: " + (counting.asked - asked));
        assertTrue(op.shown(rig.id()).converting(), "the bed converts on the new layout: " + op.shown(rig.id()).notices());
        op.forget(rig.id());
        op.cycledThrough(rig.id(), w.ledger.onlineTick());
        assertEquals(1, op.pending(rig.id()), "a load asks the saved table again, not a new one");
        sound(rig, "zones");
    }

    /** A refresh onto another zone count keeps the design, the outlet set and what each distributor and zone had by its place. */
    @Test
    void aRefreshKeepsTheSetsByTheirPlace() {
        var shape = com.wormzjl.icheme.science.equipment.EquipmentShape.unit(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.TRICKLE_BED_REACTOR, 3, 3,
                com.wormzjl.icheme.science.equipment.EquipmentShape.Heading.NORTH,
                com.wormzjl.icheme.science.equipment.UnitDesign.of(com.wormzjl.icheme.science.equipment.EquipmentShape.Kind.TRICKLE_BED_REACTOR).defaultSupport(3, 3)).withZones(List.of(3.5, 4.5, 6.0)).withQuench(0b111);
        var held = new FluidDeviceSpec.Reactor(3, new double[]{4, 4}, new double[]{20000, 21000}, 1, new double[]{2}, new int[]{0}, new double[]{1}, true, 50e5, new double[]{1.5}, 1e5, 2e5);
        var x = ShellReactors.reactor(held, shape);
        assertEquals(3, x.zones());
        assertTrue(x.designed());
        assertEquals(50e5, x.outletSet());
        assertArrayEquals(new double[]{20000, 21000, 0}, x.zoneCapacities());
        assertArrayEquals(new double[]{2, 0}, x.valveCapacities());
        assertArrayEquals(new double[]{1.5, 0}, x.quenchSets());
    }

    /** A plugged zone's notice (review FR-24): coke in the pores, "burn it or change it"; metals, which a burn does not open, "change it". */
    @Test
    void aPluggedZoneSaysWhetherABurnOpensIt() {
        var pellet = com.wormzjl.icheme.science.catalyst.Pellet.of(design(), EventPathWorld.CATALOG.catalysts());
        double metal = pellet.poreVolume() / com.wormzjl.icheme.science.catalyst.Wear.SULFIDE_VOLUME, coke = pellet.poreVolume() * com.wormzjl.icheme.science.catalyst.Wear.COKE_DENSITY;
        var rig = rig(true, 150);
        var w = rig.w();
        w.runTo(3000);
        for (boolean metals : new boolean[]{false, true}) {
            var u = w.ledger.reactor(rig.id());
            var plugged = new ReactorUnit.Zone(150, design(), new com.wormzjl.icheme.science.catalyst.CatalystState(metals ? 0 : coke, 0, metals ? metal : 0, 0, 0, 0, 1, 2000));
            w.ledger.reactor(u.withZones(List.of(plugged, u.zones().get(1))));
            w.runTo(w.ledger.onlineTick() + ReactorOperation.CYCLE_TICKS);
            var notices = rig.cuts().operation().shown(rig.id()).notices();
            var plug = notices.stream().filter(n -> n.startsWith("CATALYST PLUGGED")).findFirst().orElse("");
            assertTrue(metals ? plug.endsWith("does not open them: change it") : plug.endsWith("burn it or change it"), (metals ? "metals: " : "coke: ") + notices);
        }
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
