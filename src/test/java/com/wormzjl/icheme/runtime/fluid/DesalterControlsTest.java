package com.wormzjl.icheme.runtime.fluid;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A desalter's controls on its unit (batch 2026-11-24-test-world-desalter, D2 and D7, DESALTER_CONTROLS_PLAN.md "Gates";
 * on the unit since batch 2026-11-26-desalter-unit): the small desalter of {@link DesalterOperationTest}.
 *
 * <ul>
 * <li>The interface does not oscillate (owner: "the level control should not be actual PID controlling system, try
 * something cheaper and do not oscillate"): from an empty layer through the fill, and after a step in the wash water, the
 * layer overshoots its set volume by at most 1 % and its error keeps its sign once it reaches it ({@link Track}).
 * <li>The crude valve holds its feed rate and the wash valve its ratio of the crude, before and after the step.
 * </ul>
 * The vessel at its set and the layer at its set volume at steady state are {@link DesalterOperationTest}'s gate 2.
 */
class DesalterControlsTest {
    /**
     * The layer's error at each cycle, {@code (V_w - V_set) / V_set}, and what the gate reads of it: the first cycle it
     * reaches its set ({@link #BAND} below it or above), the most it stands above its set after that, the error's sign
     * changes after that outside the band, and the cycle from which it stays within 1 %.
     */
    record Track(List<Double> errors) {
        /** The band around the set inside which the error has no sign, a share of the set volume (0.01 %). */
        static final double BAND = 1e-4;

        int reached() {
            for (int k = 0; k < errors.size(); k++) if (errors.get(k) >= -BAND) return k;
            return -1;
        }

        double overshoot() {
            double most = Double.NEGATIVE_INFINITY;
            for (int k = Math.max(0, reached()); k < errors.size(); k++) most = Math.max(most, errors.get(k));
            return most;
        }

        int signChanges() {
            int changes = 0, sign = 0;
            for (int k = Math.max(0, reached()); k < errors.size(); k++) {
                double e = errors.get(k);
                if (Math.abs(e) <= BAND) continue;
                int now = e > 0 ? 1 : -1;
                if (sign != 0 && now != sign) changes++;
                sign = now;
            }
            return changes;
        }

        int settled() {
            int k = errors.size();
            while (k > 0 && Math.abs(errors.get(k - 1)) <= .01) k--;
            return k;
        }

        @Override
        public String toString() {
            return "cycles=" + errors.size() + " reached=" + reached() + " overshoot=" + overshoot() + " signChanges=" + signChanges() + " settled=" + settled();
        }
    }

    /** The free water's error at each cycle of unit {@code id} with a table, until online tick {@code until}. */
    static Track track(EventPathWorld w, long id, long until) {
        var errors = new ArrayList<Double>();
        var spec = w.registry.registrations().get(id).spec();
        double set = spec.geometry().volumeAt(spec.interfaceSet());
        long cycle = w.cut.operation().nextCycle(id);
        while (w.ledger.onlineTick() < until) {
            w.tick();
            long next = w.cut.operation().nextCycle(id);
            if (next == cycle) continue;
            cycle = next;
            var reading = w.cut.operation().reading(id);
            if (reading != null && reading.volumes() != null) errors.add((reading.volumes()[2] - set) / set);
        }
        return new Track(errors);
    }

    /** The mass flows of unit {@code id}'s crude and wash port valves, kg/s, over their islands' last slices. */
    static double[] feeds(EventPathWorld w, long id) {
        return new double[]{DesalterOperationTest.flow(w, id, DesalterCut.Nozzle.CRUDE), DesalterOperationTest.flow(w, id, DesalterCut.Nozzle.WASH)};
    }

    /**
     * From an empty layer the brine fills it to its set volume without overshoot or oscillation: the unit fills on crude with
     * 5 % water by moles and 5 % wash water, its free water building from the first table.
     */
    @Test
    void theLayerFillsFromEmptyWithoutOvershootOrOscillation() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, .05, 14e5, 20, .05, 14e5);
        var track = track(w, id, 20000);
        System.out.println("DESALTER_FILL " + track + " first=" + (track.errors().isEmpty() ? null : track.errors().getFirst()));
        assertTrue(track.errors().getFirst() < -.5, "the layer starts empty: " + track.errors().getFirst());
        assertTrue(track.reached() >= 0, "the layer reaches its set: " + track);
        assertTrue(track.overshoot() <= .01, "at most 1 % over its set: " + track);
        assertEquals(0, track.signChanges(), "its error keeps its sign once it reaches its set: " + track);
        assertTrue(track.settled() < track.errors().size(), "it settles within 1 %: " + track);
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
    }

    /**
     * D7: the crude valve holds its feed rate and the wash valve its ratio of it (owner "S1 two ports", "Crude flow + wash
     * ratio"): fed pentane at 14 bar through a crude valve set to 20 kg/s and water at 14 bar through a wash valve at 5 %.
     * Then the wash ratio steps to 10 %: the layer takes the doubled water without overshooting its set by more than 1 % or
     * oscillating ({@link Track}).
     */
    @Test
    void theCrudeValveHoldsItsFeedRateAndTheWashValveItsRatio() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, 0, 14e5, 20, .05, 14e5);
        w.runTo(20000);
        var fed = feeds(w, id);
        System.out.println("DESALTER_FEED crude=" + fed[0] + " wash=" + fed[1] + " ratio=" + fed[1] / fed[0]);
        assertEquals(20, fed[0], 20 * 1e-3, "the crude valve holds its feed rate");
        assertEquals(.05, fed[1] / fed[0], .05 * 1e-2, "the wash valve holds its ratio of the crude");
        // The step: the player sets the wash ratio to 10 % (the set crosses as a registry edit, as the screen's does).
        var record = w.registry.registrations().get(id);
        var spec = record.spec();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(record.device(),
                spec.withDesalterFeed(spec.designFeed(), spec.designRatio(), spec.feedRate(), .10), record.revision() + 1))), w.ledger.nextIdentity(), null);
        var track = track(w, id, w.ledger.onlineTick() + 8000);
        var after = feeds(w, id);
        System.out.println("DESALTER_WASH_STEP " + track + " ratio=" + after[1] / after[0] + " errors=" + track.errors().subList(0, Math.min(12, track.errors().size())));
        assertEquals(.10, after[1] / after[0], .10 * 1e-2, "the wash valve holds its new ratio");
        assertTrue(track.overshoot() <= .01, "at most 1 % over its set: " + track);
        assertEquals(0, track.signChanges(), "its error keeps its sign: " + track);
        DesalterCutTest.keptUp(w, "a desalter after a step in wash water");
    }

    /**
     * Set points as handles (control system brief 17, step 4): a control loop's plans stand in a desalter's four sets inside
     * the ranges its page admits, and its saved spec does not change. On the unit at 20 kg/s and 5 % wash, plans of 10 kg/s
     * and 10 % move the crude and wash valves, a planned interface height moves the brine valve's set volume and a planned
     * pressure the vessel's; the accounts stay exact.
     */
    @Test
    void aControlLoopsPlansMoveTheDesaltersSetsAndItsSpecStays() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, .05, 14e5, 20, .05, 14e5);
        var spec = w.registry.registrations().get(id).spec();
        double[] plan = {Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        w.cut.controlPlans(new DesalterCut.Plans() {
            public double pressure(long x) { return plan[0]; }
            public double interfaceHeight(long x) { return plan[1]; }
            public double feed(long x) { return plan[2]; }
            public double ratio(long x) { return plan[3]; }
        });
        // No plan: the spec's sets. A plan outside a range: its bound. A pressure plan a fitted safety valve refuses: the spec's set.
        assertEquals(spec.controlPressure(), w.cut.pressureSet(id, spec));
        assertEquals(spec.interfaceSet(), w.cut.interfaceSet(id, spec));
        assertEquals(spec.feedSet(), w.cut.feedSet(id, spec));
        assertEquals(spec.ratioSet(), w.cut.ratioSet(id, spec));
        plan[0] = 1;
        assertEquals(FluidDeviceSpec.MIN_RELIEF, w.cut.pressureSet(id, spec), "the pressure valve's least");
        plan[0] = 2e6;
        assertEquals(spec.controlPressure(), w.cut.pressureSet(id, spec.withRelief(1.2e6, null)), "above a fitted safety valve's set: refused");
        plan[1] = spec.geometry().height();
        assertEquals(Math.nextDown(.9 * spec.geometry().height()), w.cut.interfaceSet(id, spec), "inside the vessel's range");
        assertTrue(spec.interfaceTakes(w.cut.interfaceSet(id, spec)));
        plan[2] = 1e5;
        assertEquals(com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_FEED_RATE, w.cut.feedSet(id, spec), "the crude valve's most");
        plan[3] = .5;
        assertEquals(com.wormzjl.icheme.science.equipment.EquipmentShape.MAX_WASH_RATIO, w.cut.ratioSet(id, spec), "the wash valve's most");
        java.util.Arrays.fill(plan, Double.NaN);
        w.runTo(20000);
        assertEquals(DesalterOperationTest.SET, w.cut.operation().reading(id).pressure(), DesalterOperationTest.SET * 1e-9);
        plan[0] = .8 * DesalterOperationTest.SET;
        plan[1] = .8 * spec.interfaceSet();
        plan[2] = 10;
        plan[3] = .10;
        w.runTo(w.ledger.onlineTick() + 8000);
        var fed = feeds(w, id);
        var reading = w.cut.operation().reading(id);
        System.out.println("DESALTER_PLANS crude=" + fed[0] + " ratio=" + fed[1] / fed[0] + " pressure=" + reading.pressure() + " water=" + reading.volumes()[2]
                + " set=" + spec.geometry().volumeAt(plan[1]));
        assertEquals(10, fed[0], 10 * 1e-3, "the crude valve holds the planned feed");
        assertEquals(.10, fed[1] / fed[0], .10 * 1e-2, "the wash valve holds the planned ratio");
        assertEquals(plan[0], reading.pressure(), plan[0] * 1e-9, "the vessel at the planned pressure");
        assertEquals(spec.geometry().volumeAt(plan[1]), reading.volumes()[2], .01 * spec.geometry().volumeAt(plan[1]), "the layer at the planned height's volume");
        var saved = w.registry.registrations().get(id).spec();
        assertEquals(spec.controlPressure(), saved.controlPressure(), "the saved sets do not change");
        assertEquals(spec.interfaceSet(), saved.interfaceSet());
        assertEquals(spec.feedSet(), saved.feedSet());
        assertEquals(spec.ratioSet(), saved.ratioSet());
        DesalterCutTest.keptUp(w, "a desalter on a control loop's plans");
    }

    /**
     * D1: a desalter's pressure safety valve stands above its pressure control's set, so it never lifts in normal running.
     * A valve fitted on the unit starts at 1.1 times the control pressure, rounded up to 1 kPa, where that is above
     * {@link FluidDeviceSpec#DEFAULT_RELIEF}; a set at or below the control pressure is refused, one above it taken.
     */
    @Test
    void aFittedSafetyValveStandsAboveThePressureControlsSet() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, 0, 14e5, 20, .05, 14e5);
        var spec = w.registry.registrations().get(id).spec();
        double control = spec.controlPressure();
        assertEquals(DesalterOperationTest.SET, control, "the control stands at the unit's operating pressure");
        double fitted = Placement.fittedRelief(spec);
        assertEquals(Math.ceil(control * 1.1 / 1000) * 1000, fitted, "a fitted valve starts at 1.1 times the control, rounded up to 1 kPa");
        assertTrue(fitted > FluidDeviceSpec.DEFAULT_RELIEF, "above the default here: " + fitted);
        var fit = spec.withRelief(fitted, null);
        assertTrue(fit.reliefTakes(fitted), "the fitted set is one the valve takes");
        assertFalse(fit.reliefTakes(control), "an edit down to the control set is refused");
        assertFalse(fit.reliefTakes(control - 1000), "and one below it");
        assertTrue(fit.reliefTakes(control + 1000), "an edit above it is taken");
    }

    /**
     * A safety valve's set reaches 20 MPa over the ambient (batch 2026-12-12-pressure-limit-20-mpa): 190 bar is taken,
     * 201.5 bar refused, on the static range and on a valve fitted on a device.
     */
    @Test
    void aSafetyValveTakesASetUpTo20MegapascalsOverTheAmbient() {
        assertTrue(FluidDeviceSpec.reliefTakes(190e5, 0), "190 bar");
        assertFalse(FluidDeviceSpec.reliefTakes(201.5e5, 0), "201.5 bar");
        var spec = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}).withRelief(FluidDeviceSpec.DEFAULT_RELIEF, null);
        assertTrue(spec.reliefTakes(190e5), "an edit to 190 bar");
        assertEquals(190e5, spec.withRelief(190e5, null).relief(), "the valve stores it");
        assertFalse(spec.reliefTakes(201.5e5), "an edit to 201.5 bar");
        assertThrows(IllegalArgumentException.class, () -> spec.withRelief(201.5e5, null));
    }

    /**
     * D7 A of the Codex GUI/runtime review: a controller's pressure plan at or above a fitted safety valve's set is refused
     * at its read, as a column's refused plan is. The vessel keeps its own set, the page holds no pressure, the unit's status
     * names the refusal and the stored set stays. A plan below the valve's set then acts and the notice goes.
     */
    @Test
    void aPressurePlanAtOrAboveTheSafetyValvesSetIsRefusedAndTheStoredSetStays() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, .05, 14e5, 20, .05, 14e5);
        var record = w.registry.registrations().get(id);
        double relief = Placement.fittedRelief(record.spec());
        assertTrue(relief > DesalterOperationTest.SET, "the valve's set stands above the unit's: " + relief);
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(record.device(),
                record.spec().withRelief(relief, null), record.revision() + 1))), w.ledger.nextIdentity(), null);
        double[] plan = {relief};
        w.cut.controlPlans(new DesalterCut.Plans() {
            public double pressure(long x) { return plan[0]; }
            public double interfaceHeight(long x) { return Double.NaN; }
            public double feed(long x) { return Double.NaN; }
            public double ratio(long x) { return Double.NaN; }
        });
        w.runTo(20000);
        var spec = w.registry.registrations().get(id).spec();
        assertEquals(relief, spec.relief(), 0, "the valve stays fitted");
        assertEquals(DesalterOperationTest.SET, w.cut.pressureSet(id, spec), "a plan at the valve's set is refused: the vessel's own set acts");
        assertNull(w.cut.held(id, spec), "a refused plan holds nothing");
        var reading = w.cut.operation().reading(id);
        assertEquals(DesalterOperationTest.SET, reading.pressure(), DesalterOperationTest.SET * 1e-9, "the vessel at its own set");
        assertTrue(reading.notices().stream().anyMatch(n -> n.startsWith(DesalterOperation.SET_REFUSED)), "the refusal is named: " + reading.notices());
        assertEquals(DesalterOperationTest.SET, spec.controlPressure(), "the stored set stays");
        plan[0] = .5 * (DesalterOperationTest.SET + relief);
        w.runTo(w.ledger.onlineTick() + 8000);
        reading = w.cut.operation().reading(id);
        assertEquals(plan[0], reading.pressure(), plan[0] * 1e-9, "a plan below the valve's set acts");
        assertTrue(reading.notices().stream().noneMatch(n -> n.startsWith(DesalterOperation.SET_REFUSED)), "the notice goes: " + reading.notices());
        assertEquals(plan[0], w.cut.held(id, spec).pressure().doubleValue(), "the page holds the plan");
        assertEquals(DesalterOperationTest.SET, w.registry.registrations().get(id).spec().controlPressure(), "the stored set still stays");
        DesalterCutTest.keptUp(w, "a desalter with a refused pressure plan");
    }

    /**
     * D7 B of the Codex GUI/runtime review, at the source: a structure's re-registration onto a rebuilt shape
     * ({@code StructureRegistration.refresh}) keeps the fitted safety valve and takes the shape's operating pressure, which is
     * the set in force where the player set none. A design can put it at or above the kept valve: a valve fitted on the
     * default 1.2 MPa starts at 1.32 MPa, and a sheet's or the constructor's shape may run at 1.5 MPa. That operating pressure
     * is refused and the former one stays, so the stored set lies below the valve's; one below the valve's is taken, as is any
     * where the valve is not kept or the player's set stands.
     */
    @Test
    void aRebuiltDesalterNeverStoresASetAtOrAboveTheSafetyValveItKeeps() {
        double design = com.wormzjl.icheme.science.equipment.EquipmentShape.DEFAULT_OPERATING_PRESSURE;
        var former = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).withGridArea(20).withDesalter(design, 0, 0);
        double relief = Placement.fittedRelief(former);
        assertEquals(1.32e6, relief, 1e-6, "fitted at 1.1 times the default 1.2 MPa");
        var fitted = former.withRelief(relief, null);
        double refreshed = FluidDeviceSpec.refreshedOperatingPressure(fitted, 1.5e6, relief);
        assertEquals(design, refreshed, "a rebuilt shape at 1.5 MPa, above the kept valve: refused, the former stays");
        var stored = fitted.withDesalter(refreshed, fitted.desalterPressure(), 0);
        assertTrue(stored.controlPressure() < stored.relief(), "the stored set lies below the valve's: " + stored.controlPressure());
        assertEquals(stored.controlPressure(), DesalterCut.storedSet(stored), "and is in force");
        assertEquals(design, FluidDeviceSpec.refreshedOperatingPressure(fitted, relief, relief), "one at the valve's set: refused");
        assertEquals(1.25e6, FluidDeviceSpec.refreshedOperatingPressure(fitted, 1.25e6, relief), "one below it: taken");
        assertEquals(1.5e6, FluidDeviceSpec.refreshedOperatingPressure(fitted, 1.5e6, 0), "the valve not kept (no room on the new layout): taken");
        var set = fitted.withDesalter(design, 1.1e6, 0);
        assertEquals(1.5e6, FluidDeviceSpec.refreshedOperatingPressure(set, 1.5e6, relief), "the player's set stands: the design pressure is taken");
        assertEquals(1.1e6, set.withDesalter(1.5e6, 1.1e6, 0).controlPressure(), "and the player's set stays in force");
    }

    /**
     * D7 B of the Codex GUI/runtime review: a stored set at or above a fitted safety valve's set that still reaches the cycle
     * (written here past the edits' checks, as a save from before the rule holds it) is refused as a controller's plan is,
     * and the boundary's clamp is gone. No set is in force: the unit takes nothing, its status names the refusal (not NO SET
     * PRESSURE), its contents stand still and its accounts clamp nothing. The valve's outlet, piped to a void at the ambient,
     * is in an island with the safety outlet's boundary, whose pressure lies below the valve's set, and its run passes
     * nothing: the boundary gives no mass and the void takes none.
     */
    @Test
    void aStoredSetAtOrAboveTheSafetyValvesSetIsRefusedAndTheOutletPassesNothing() {
        var w = new EventPathWorld();
        w.runTo(100);
        long id = DesalterOperationTest.desalter(w, .05, 14e5, 20, .05, 14e5);
        var place = com.wormzjl.icheme.science.equipment.ReliefValveGeometry.of(DesalterOperationTest.SMALL);
        assertNotNull(place, "the desalter's flange takes a safety valve");
        int[] c = place.cell(), f = place.face();
        var face = java.util.Arrays.stream(PhysicalFluidTopology.Direction.values()).filter(d -> d.x == f[0] && d.y == f[1] && d.z == f[2]).findFirst().orElseThrow();
        var record = w.registry.registrations().get(id);
        var ports = new ArrayList<>(record.device().ports());
        ports.add(new PhysicalFluidTopology.Port(DesalterOperationTest.at(c[0], c[1], c[2]), face, com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort.VAPOR,
                PhysicalFluidTopology.ConnectionRole.RELIEF));
        double relief = .9 * DesalterOperationTest.SET;
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(id, new WorldTopologyLedger.Registration(
                record.device().withPlacement(record.device().position(), ports), record.spec().withRelief(relief, null), record.revision() + 1))), w.ledger.nextIdentity(), null);
        long pipe = w.place(c[0] + f[0], c[1] + f[1], c[2] + f[2], com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, .05);
        w.place(c[0] + 2 * f[0], c[1] + 2 * f[1], c[2] + 2 * f[2], com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.VOID, PhysicalFluidTopology.Direction.NORTH,
                new FluidDeviceSpec(1, 298.15, 101325, FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition()), .05);
        w.runTo(10000);
        var before = w.cut.unit(id).contents().account().moles().clone();
        w.runTo(20000);
        var spec = w.registry.registrations().get(id).spec();
        assertEquals(relief, spec.relief(), 0, "the valve stays fitted");
        assertEquals(DesalterOperationTest.SET, spec.controlPressure(), "the stored set stays as saved");
        assertEquals(0, DesalterCut.storedSet(spec), "the stored set is refused");
        assertEquals(0, w.cut.pressureSet(id, spec), "no set is in force");
        var reading = w.cut.operation().reading(id);
        assertTrue(reading.notices().stream().anyMatch(n -> n.startsWith(DesalterOperation.SET_REFUSED)), "the refusal is named: " + reading.notices());
        assertTrue(reading.notices().stream().noneMatch(n -> n.startsWith(DesalterOperation.NO_SET)), "as the refusal, not as no set: " + reading.notices());
        assertArrayEquals(before, w.cut.unit(id).contents().account().moles(), 0, "the unit takes and credits nothing");
        for (var nozzle : List.of(DesalterCut.Nozzle.CRUDE, DesalterCut.Nozzle.WASH)) {
            double fed = DesalterOperationTest.flow(w, id, nozzle);
            assertTrue(Double.isNaN(fed) || Math.abs(fed) <= 1e-9, nozzle + " takes nothing: " + fed);
        }
        Long line = w.registry.owner(pipe);
        assertNotNull(line, "the valve's outlet line is in an island");
        var island = w.coordinator.snapshots().stream().filter(x -> x.id() == line).findFirst().orElseThrow();
        long outlet = DesalterCut.reliefPort(id);
        var boundary = island.graph().reservoirs().stream().filter(n -> n.id() == outlet).findFirst().orElseThrow(() -> new AssertionError("the safety outlet's boundary is in the line's island"));
        assertEquals(DesalterCut.NO_SET, boundary.state().pressure(), 1e-6, "the boundary at the ambient, below the valve's set (no clamp to just under it)");
        assertTrue(island.lastResult().isPresent(), "the outlet line's island solves: " + island.status());
        double carried = 0;
        for (double m : island.lastResult().get().averageMassFlows()) carried = Math.max(carried, Math.abs(m));
        System.out.println("DESALTER_STORED_REFUSED relief=" + relief + " boundary=" + boundary.state().pressure() + " carried=" + carried + " status=" + island.status() + " notices=" + reading.notices());
        assertEquals(0, carried, 1e-9, "the valve's run passes nothing: no mass given, none taken");
        assertTrue(w.held.isEmpty(), "no hold: " + w.held);
        assertEquals(0, w.cut.overdrawn(), "no account overdrawn");
        DesalterCutTest.keptUp(w, "a desalter whose stored set the safety valve refuses");
    }
}
