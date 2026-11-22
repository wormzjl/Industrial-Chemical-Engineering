package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.runtime.fluid.FluidPresetCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The salt law at entry in the engine (batch 2026-11-16-solute-reaction-system, WP6 P3b): the built desalter (3.5 by 16 m)
 * at 393.15 K holding the medium crude over its wash water, fed the medium crude with its preset's contents and 5 % wash
 * water, its oil drawn from the top and its brine from the bottom. Each interval the plan's entry is
 * {@link SaltEntry#plan} on the last committed interval with the field's drops ({@link Separation#FIELD}), or without it;
 * the tag pass moves its share of the salt and the hydrolysable chloride on the oil cuts the feed link carried onto the
 * vessel's water. The salt and the chlorine over oil and water close to 1e-12 of the mass moved.
 */
class SaltEntryTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final EquipmentShape DESALTER = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, EquipmentShape.Heading.NORTH, 0);
    private static final long VESSEL = 1, FEED = 2, OIL_OUT = 3, BRINE_OUT = 4;
    private static final int OIL = 10, BRINE = 11, IN = 12;
    private static final double T = 393.15;

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    private static double[] crude() { return FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow().moleFractions().clone(); }
    private static double mass(double[] n) { var mw = MODEL.molecularWeights(); double m = 0; for (int c = 0; c < n.length; c++) m += n[c] * mw[c]; return m; }
    /** The crude with {@code wash} kg of free water per kg of oil, scaled to {@code volume} m³ of liquid at T and {@code p}. */
    private static FluidThermodynamics.State charge(double wash, double volume, double p) {
        var n = crude(); int water = n.length - 1; var mw = MODEL.molecularWeights();
        n[water] = 0; n[water] = wash * mass(n) / mw[water];
        var state = MODEL.flashTP(T, p, n, NOOP);
        for (int k = 0; k < 4; k++) {
            double liquid = FluidThermodynamics.phaseVolume(state, FluidThermodynamics.OIL) + (FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS) ? FluidThermodynamics.phaseVolume(state, FluidThermodynamics.AQUEOUS) : 0);
            for (int c = 0; c < n.length; c++) n[c] *= volume / liquid;
            state = MODEL.flashTP(T, p, n, NOOP);
        }
        return state;
    }
    /** The default contents, with the medium crude preset's stated contents (its salt among them) per kg of each compound. */
    private static PassiveNetwork.Inventory tagged(PassiveNetwork.Inventory plain) {
        var axis = MODEL.tagModel(); var moles = plain.moles(); var mw = MODEL.molecularWeights();
        var kg = axis.defaults(moles).kg();
        var preset = FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        for (var e : preset.contents().entrySet()) {
            int t = axis.indexOf(e.getKey()); if (t < 0) continue;
            Arrays.fill(kg[t], 0);
            for (var per : e.getValue().entrySet()) { int c = MODEL.components().indexOf(per.getKey()); if (c >= 0) kg[t][c] = per.getValue() * moles[c] * mw[c]; }
        }
        var accounts = new boolean[axis.tagCount()];
        for (int t = 0; t < accounts.length; t++) accounts[t] = axis.accountAt(t);
        return plain.withTags(TagSet.of(kg, mw.length, accounts));
    }
    private static PassiveNetwork graph(double wash) {
        var g = DESALTER.fluidGeometry();
        var held = charge(.12, .8 * g.capacity(), 15e5);
        var inventory = tagged(new PassiveNetwork.Inventory(g.capacity(), PhaseLayout.totalAmounts(held), held.internalEnergy(), held.solids(), g.height(), false, g));
        var vessel = new PassiveNetwork.Reservoir(VESSEL, 0, held, PassiveNetwork.NodeKind.RESERVOIR, inventory);
        var fed = charge(wash, 1, 16e5);
        var feed = new PassiveNetwork.Reservoir(FEED, 0, fed, PassiveNetwork.NodeKind.GENERATOR);
        feed = new PassiveNetwork.Reservoir(FEED, 0, fed, PassiveNetwork.NodeKind.GENERATOR, tagged(feed.inventory()));
        var sink = charge(.01, 1, 13e5);
        var oil = new PassiveNetwork.Reservoir(OIL_OUT, 0, sink, PassiveNetwork.NodeKind.VOID);
        var brine = new PassiveNetwork.Reservoir(BRINE_OUT, 0, sink, PassiveNetwork.NodeKind.VOID);
        var line = new PipeResistance.Geometry(10, .15, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var pipes = List.of(new PassiveNetwork.Pipe(OIL, 0, 2, line).withPorts(PassiveNetwork.PhasePort.BOOT_HC, PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(BRINE, 0, 3, new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0)).withPorts(PassiveNetwork.PhasePort.BOOT_WATER, PassiveNetwork.PhasePort.BULK),
                new PassiveNetwork.Pipe(IN, 1, 0, line));
        return new PassiveNetwork(List.of(vessel, feed, oil, brine), pipes);
    }
    private static PassiveIntervalSolver.Result solve(PassiveNetwork graph, TagPlan plan) {
        var settings = PassiveIntervalSolver.Settings.defaults();
        return new PassiveIntervalSolver(MODEL).solve(graph, 5, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), plan);
    }
    /** A tag's kg held by the vessel, on the oil carriers or the water. */
    private static double held(PassiveIntervalSolver.Result r, int t, boolean water) {
        var tags = r.graph().reservoirs().get(0).inventory().tags(); int w = MODEL.molecularWeights().length - 1; double kg = 0;
        for (int c = 0; c < tags.carriers(); c++) if ((c == w) == water) kg += tags.get(t, c);
        return kg;
    }
    /** A tag's kg the interval booked at node {@code id} in direction {@code direction} (EXCHANGE: a fixed node's supply +1 or receipt -1). */
    private static double booked(PassiveIntervalSolver.Result r, long id, int t, int direction) {
        double kg = 0;
        for (var b : r.tagBoundaries()) if (b.nodeId() == id && b.kind() == BoundaryTransfer.Kind.EXCHANGE && b.direction() == direction) kg += b.kg().total(t);
        return kg;
    }

    private record Run(List<SaltEntry.Reading> readings, List<TagPlan.Entry> entries, PassiveIntervalSolver.Result last) {}
    private static Run run(double wash, Separation.Drops drops, int intervals) {
        var committed = solve(graph(wash), TagPlan.EMPTY);
        var axis = MODEL.tagModel(); int salt = axis.indexOf("salt"), hyd = axis.indexOf("hydrolysable_chloride");
        var readings = new ArrayList<SaltEntry.Reading>(); var entries = new ArrayList<TagPlan.Entry>();
        for (int k = 0; k < intervals; k++) {
            var removal = SaltEntry.plan(MODEL, committed, 0, mu -> drops);
            var plan = removal == null || !(removal.salt() > 0) ? TagPlan.EMPTY : TagPlan.EMPTY.withEntries(Map.of(VESSEL, new TagPlan.Entry(removal.salt(), removal.hydrolysable(), removal.number(), removal.wash())));
            var result = solve(committed.graph(), plan);
            // The salt and the chlorine over oil and water: start + fed = end + left, to 1e-12 of the mass moved.
            for (int t : new int[]{salt, hyd}) {
                double start = held(committed, t, false) + held(committed, t, true), end = held(result, t, false) + held(result, t, true);
                double fed = booked(result, FEED, t, 1), left = booked(result, OIL_OUT, t, -1) + booked(result, BRINE_OUT, t, -1);
                assertEquals(start + fed, end + left, 1e-12 * Math.max(1, start + fed), axis.tags().get(t).id() + " closes, interval " + k);
            }
            var reading = SaltEntry.reading(MODEL, result, plan, VESSEL);
            readings.add(reading); entries.add(plan.entry(VESSEL));
            committed = result;
        }
        return new Run(readings, entries, committed);
    }

    /** The field on, 5 % wash: the oil leaves the share X_salt of its salt on the water as it enters; the brine takes it. */
    @Test void aPoweredDesalterTakesTheSaltOffTheOilAsItEnters() {
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        var run = run(.05, Separation.FIELD, 3);
        var axis = MODEL.tagModel(); int salt = axis.indexOf("salt");
        for (int k = 0; k < run.readings().size(); k++) {
            var r = run.readings().get(k); var e = run.entries().get(k);
            assertNotNull(e, "interval " + k + ": an entry");
            System.out.printf(Locale.ROOT, "P3B_DESALTER field interval %d: N %.4f, W %.4f, X_salt %.4f %%, X_hyd %.4f %%; salt in %.6e kg, off the oil %.6e kg; hydrolysable in %.6e, off %.6e kg; oil out keeps %.4f %% of the salt%n",
                    k, e.number(), e.wash(), 100 * e.salt(), 100 * e.hydrolysable(), r.saltIn(), r.saltRemoved(), r.hydrolysableIn(), r.hydrolysableRemoved(), 100 * (1 - e.salt()));
            assertEquals(.05, e.wash(), .002, "W");
            assertTrue(r.saltIn() > 0 && r.saltRemoved() > 0, "the feed brings salt and the law takes it");
            assertEquals(e.salt() * r.saltIn(), r.saltRemoved(), 1e-12 * r.saltIn());
        }
        assertTrue(held(run.last(), salt, true) > 0, "the vessel's water holds salt");
        assertTrue(SolverDiagnostics.saltEntryTerms.sum() >= 3, "the counter: " + SolverDiagnostics.saltEntryTerms.sum());
        SolverDiagnostics.ENABLED = false;
    }

    /** The field off (0.1 mm brine): its own small share; a dry feed: no entry at all. */
    @Test void withoutTheFieldLittleLeavesAndADryFeedLosesNone() {
        var off = run(.05, Separation.NO_FIELD, 2);
        var e = off.entries().getLast();
        System.out.printf(Locale.ROOT, "P3B_DESALTER no field: N %.4f, X_salt %.4f %%%n", e.number(), 100 * e.salt());
        assertTrue(e.salt() > 0 && e.salt() < .2, "a small share: " + e.salt());
        var dry = run(0, Separation.FIELD, 2);
        for (var entry : dry.entries()) assertNull(entry, "a dry feed has no entry");
        for (var r : dry.readings()) assertEquals(SaltEntry.Reading.NONE, r);
    }
}
