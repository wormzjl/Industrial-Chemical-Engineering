package com.wormzjl.icheme.runtime.fluid;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.NetworkReduction;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagSet;
import com.wormzjl.icheme.science.thermo.phase.CubicPhaseEvaluator;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * An oil liquid's viscosity reads its vessel's own contents (batch 2026-11-16-solute-reaction-system, WP5v, form A): the
 * particle factor on the excess of its asphaltenes and cores over its cuts' default contents. A default stock is bit for
 * bit; the heavy crude and the dilbit move as the crude tool says; two vessels of one island read their own vectors and
 * their blend the mean the tag pass gives; a package without the block, water and gas take no factor; a vessel whose
 * asphaltenes became coke fines thins and wakes its certified island.
 */
class ContentViscosityTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    /** All liquid: the crude tool's whole-liquid factor is the oil slot's. */
    private static final double PRESSURE = 100e5;
    private static final double[] KELVIN = {288.15, 393.15, 623.15};
    /** The crude tool's whole-liquid factor at 15, 120 and 350 C (tools/crude-grades/grades.mjs, mooney_excess_v1). */
    private static final double[] HEAVY = {.6974, .8690, .9665}, DILBIT = {1.4799, 1.1603, 1.0337};

    private static FluidPresetCatalog.Preset preset(String id) {
        return FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow();
    }
    private static FluidThermodynamics.State state(FluidThermodynamics model, double[] moles, double kelvin) {
        return model.flashTP(kelvin, PRESSURE, moles.clone(), () -> {});
    }
    private static double[] moles(String id) { return preset(id).moleFractions().clone(); }
    private static double[] whole(FluidThermodynamics.State s) { return new PassiveNetwork.Reservoir(0, 0, s).inventory().moles(); }
    /** The tags of a stock of {@code moles} with preset {@code id}'s contents, as a generator's spec states them (FluidDeviceSpec.stated). */
    private static TagSet stated(FluidThermodynamics model, String id, double[] moles) {
        var axis = model.tagModel(); var kg = axis.defaults(moles).kg(); var contents = preset(id).contents();
        var ids = new ArrayList<>(model.compounds()); ids.add(CubicPhaseEvaluator.WATER);
        for (int t = 0; t < axis.tagCount(); t++) {
            var row = contents.get(axis.tags().get(t).id()); if (row == null) continue;
            for (int c = 0; c < moles.length; c++) kg[t][c] = row.getOrDefault(ids.get(c), 0.0) * moles[c] * axis.molarMassAt(c);
        }
        return TagSet.of(kg, moles.length);
    }
    private static double oil(FluidThermodynamics model, FluidThermodynamics.State s, double[] particles) {
        return model.slotViscosity(s, s.slot(FluidThermodynamics.OIL), null, null, particles);
    }
    private static double factor(FluidThermodynamics.State s, double[] particles) {
        return oil(MODEL, s, particles) / oil(MODEL, s, MODEL.defaultParticles());
    }

    @Test void aCrudeWithDefaultContentsIsBitForBitTaggedOrNot() {
        for (double t : KELVIN) {
            var s = state(MODEL, moles("icheme:medium_crude"), t); var n = whole(s);
            double today = MODEL.viscosity.liquid(t, s.amountsView(s.slot(FluidThermodynamics.OIL)), null).pascalSeconds();
            assertEquals(today, oil(MODEL, s, MODEL.defaultParticles()), 0, "untagged at " + t);
            assertEquals(today, oil(MODEL, s, MODEL.particles(MODEL.tagModel().defaults(n), n)), 0, "tagged with the default contents at " + t);
            assertEquals(today, oil(MODEL, s, MODEL.particles(stated(MODEL, "icheme:medium_crude", n), n)), 0, "the medium crude's assay contents are the default at " + t);
            assertEquals(today, oil(MODEL, s, MODEL.particles(null, n)), 0, "no contents at " + t);
        }
    }

    @Test void theHeavyCrudeAndTheDilbitMoveAsTheToolSays() {
        var failures = new ArrayList<String>();
        for (var c : List.of(Map.entry("icheme:heavy_crude", HEAVY), Map.entry("icheme:oil_sand_dilbit", DILBIT)))
            for (int k = 0; k < KELVIN.length; k++) {
                var s = state(MODEL, moles(c.getKey()), KELVIN[k]); var n = whole(s);
                double f = factor(s, MODEL.particles(stated(MODEL, c.getKey(), n), n));
                int slot = s.slot(FluidThermodynamics.OIL);
                System.out.println("WP5V_FACTOR " + c.getKey() + " " + KELVIN[k] + " K: " + f + " (tool " + c.getValue()[k] + "), oil " + oil(MODEL, s, MODEL.defaultParticles()) + " -> " + oil(MODEL, s, MODEL.particles(stated(MODEL, c.getKey(), n), n))
                        + " Pa s, oil density " + MODEL.slotMass(s, slot) / s.slotVolume(slot) + " kg/m3, vapour " + s.vaporVolume());
                // The factor reads the liquid's own density at its state; the tool reads the cuts' Rackett mix. They agree at 15 C
                // (heavy 928 against 924 kg/m3), not hotter (895 against 844 at 120 C, 779 against 591 at 350 C): 0.5 % at 15 C, 2 % above.
                double bound = (k == 0 ? .005 : .02) * c.getValue()[k];
                if (Math.abs(f - c.getValue()[k]) > bound) failures.add(c.getKey() + " " + KELVIN[k] + ": " + f + " against " + c.getValue()[k]);
            }
        assertEquals(List.of(), failures, "the tool's whole-liquid factor within 0.5 % at 15 C and 2 % hotter");
    }

    @Test void twoVesselsReadTheirOwnContentsAndTheirBlendTheMean() {
        // The crude tool at 15 C: medium 1, dilbit 1.4799, half and half by mass (8.5 wt% against its cut mix's) 1.1924.
        double t = 288.15;
        var medium = state(MODEL, perKilogram(moles("icheme:medium_crude")), t); var dilbit = state(MODEL, perKilogram(moles("icheme:oil_sand_dilbit")), t);
        var nm = whole(medium); var nd = whole(dilbit);
        var tm = stated(MODEL, "icheme:medium_crude", nm); var td = stated(MODEL, "icheme:oil_sand_dilbit", nd);
        var graph = new PassiveNetwork(List.of(node(1, medium, tm), node(2, dilbit, td)), List.of());
        var particles = NetworkReduction.particles(MODEL, graph);
        double ratio = oil(MODEL, dilbit, particles[1]) / oil(MODEL, medium, particles[0]), cuts = oil(MODEL, dilbit, MODEL.defaultParticles()) / oil(MODEL, medium, MODEL.defaultParticles());
        assertEquals(1, factor(medium, particles[0]), 0, "the medium crude's vessel reads its own vector: the default");
        assertEquals(1.4799, ratio / cuts, .01 * 1.4799, "the two pipes' viscosities over their cuts' are the tool's dilbit factor");
        // The blend: what the tag pass gives a third vessel, the moles and the tags added.
        var n = new double[nm.length]; var kg = new double[tm.tags()][nm.length];
        for (int c = 0; c < n.length; c++) { n[c] = nm[c] + nd[c]; for (int k = 0; k < kg.length; k++) kg[k][c] = tm.get(k, c) + td.get(k, c); }
        var blend = state(MODEL, n, t); var held = TagSet.of(kg, n.length);
        double f = factor(blend, MODEL.particles(held, whole(blend)));
        System.out.println("WP5V_BLEND dilbit over medium " + ratio / cuts + " (tool 1.4799), blend " + f + " (tool 1.1924), blend oil " + oil(MODEL, blend, MODEL.particles(held, whole(blend))) + " Pa s");
        assertEquals(1.1924, f, .01 * 1.1924, "the blend's factor is the tool's within 1 %");
    }

    @Test void aPackageWithoutTheBlockIsBitForBit() {
        var resources = new HashMap<>(CATALOG.resources());
        String method = "data/icheme/materials/methods/crude_pr78.json";
        JsonObject record = JsonParser.parseString(resources.get(method)).getAsJsonObject();
        record.remove("liquid_particles"); record.addProperty("revision", "crude-pr78-r4");
        resources.put(method, record.toString());
        var plain = MaterialCatalog.parse(resources);
        var model = FluidThermodynamics.forNetwork(plain, FluidMaterialCatalog.networkPackage(plain));
        assertNull(plain.liquidParticles(FluidMaterialCatalog.networkPackage(plain)));
        for (double t : KELVIN) {
            var s = state(model, moles("icheme:oil_sand_dilbit"), t); var n = whole(s);
            var vector = model.particles(stated(model, "icheme:oil_sand_dilbit", n), n);
            assertSame(model.defaultParticles(), vector, "no factor: every stock reads the default");
            double today = model.viscosity.liquid(t, s.amountsView(s.slot(FluidThermodynamics.OIL)), null).pascalSeconds();
            assertEquals(today, oil(model, s, vector), 0);
            assertEquals(oil(MODEL, state(MODEL, moles("icheme:oil_sand_dilbit"), t), MODEL.defaultParticles()), oil(model, s, vector), 0, "the same as the bundled package's default stock");
        }
    }

    @Test void aVesselWhoseAsphaltenesCokedThinsAndWakesItsCertifiedIsland() {
        double t = 623.15;
        var s = state(MODEL, moles("icheme:heavy_crude"), t); var n = whole(s);
        var held = stated(MODEL, "icheme:heavy_crude", n);
        var coked = coked(held, .5); var little = coked(held, .002);
        double before = factor(s, MODEL.particles(held, n)), after = factor(s, MODEL.particles(coked, n));
        assertTrue(after < before, "half its asphaltenes as coke fines: " + before + " to " + after);
        var coordinator = coordinator();
        var graph = new PassiveNetwork(List.of(node(1, s, held)), List.of());
        coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), MODEL);
        coordinator.toWake.clear();
        coordinator.particlesMoved(1, new PassiveNetwork(List.of(node(1, s, little)), List.of()));
        assertFalse(coordinator.toWake.contains(1L), "0.2 % of its asphaltenes: under 1 %, the certificate holds");
        coordinator.particlesMoved(1, new PassiveNetwork(List.of(node(1, s, coked)), List.of()));
        assertTrue(coordinator.toWake.contains(1L), "half its asphaltenes: the island wakes");
        coordinator.toWake.clear();
        var plain = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, s)), List.of());
        coordinator.particlesMoved(1, plain);
        assertTrue(coordinator.toWake.contains(1L), "its contents gone: the default, moved");
    }

    @Test void waterAndGasTakeNoFactor() {
        var dilbit = state(MODEL, moles("icheme:oil_sand_dilbit"), 288.15); var n = whole(dilbit);
        var vector = MODEL.particles(stated(MODEL, "icheme:oil_sand_dilbit", n), n);
        int count = MODEL.componentCount();
        var water = new double[count]; water[count - 1] = 1;
        var gas = new double[count]; gas[0] = 1;
        boolean was = SolverDiagnostics.ENABLED;
        SolverDiagnostics.ENABLED = true;
        try {
            SolverDiagnostics.reset();
            var w = state(MODEL, water, 300); var g = MODEL.flashTP(300, 1e5, gas, () -> {});
            for (int slot : new int[]{FluidThermodynamics.State.LIQUID, FluidThermodynamics.State.AQUEOUS, FluidThermodynamics.State.VAPOR}) {
                if (w.slotVolume(slot) > 0) assertEquals(MODEL.slotViscosity(w, slot, null, null, MODEL.defaultParticles()), MODEL.slotViscosity(w, slot, null, null, vector), 0, "water, slot " + slot);
                if (g.slotVolume(slot) > 0) assertEquals(MODEL.slotViscosity(g, slot, null, null, MODEL.defaultParticles()), MODEL.slotViscosity(g, slot, null, null, vector), 0, "gas, slot " + slot);
            }
            assertEquals(0, SolverDiagnostics.particleFactors.sum(), "no exp for water or gas");
            oil(MODEL, dilbit, vector);
            assertEquals(1, SolverDiagnostics.particleFactors.sum(), "one exp for the dilbit's oil");
        } finally {
            SolverDiagnostics.ENABLED = was;
        }
    }

    @Test void theSolverReadsTheDonorsContents() {
        // A heavy crude at 300 K from a 3 bar supply through 20 m of 25 mm pipe to a 1 bar drain, 5 s: with its assay
        // contents the stream reads its supply's vector (the factor about 0.75 at 300 K) and flows more; without, as before.
        var supplyMoles = moles("icheme:heavy_crude");
        var supply = MODEL.flashTP(300, 3e5, supplyMoles.clone(), () -> {}); var drain = MODEL.flashTP(300, 1e5, supplyMoles.clone(), () -> {});
        var pipe = new PassiveNetwork.Pipe(9, 0, 1, new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(20, .025, com.wormzjl.icheme.science.fluid.network.PipeResistance.DEFAULT_ROUGHNESS_METRES, 0, 1));
        var n = whole(supply);
        double[] flows = new double[2]; long[][] counters = new long[2][];
        boolean was = SolverDiagnostics.ENABLED;
        SolverDiagnostics.ENABLED = true;
        try {
            for (int k = 0; k < 2; k++) {
                var plainSupply = new PassiveNetwork.Reservoir(1, 0, supply, PassiveNetwork.NodeKind.GENERATOR);
                var source = k == 0 ? plainSupply : new PassiveNetwork.Reservoir(1, 0, supply, PassiveNetwork.NodeKind.GENERATOR, plainSupply.inventory().withTags(stated(MODEL, "icheme:heavy_crude", n)));
                var graph = new PassiveNetwork(List.of(source, new PassiveNetwork.Reservoir(2, 0, drain, PassiveNetwork.NodeKind.VOID)), List.of(pipe));
                SolverDiagnostics.reset();
                var result = new com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver(MODEL).solve(graph, 5, com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Settings.defaults(), () -> {});
                flows[k] = result.averageMassFlows()[0];
                counters[k] = new long[]{SolverDiagnostics.residualEvaluations.sum(), SolverDiagnostics.newtonIterations.sum(), result.acceptedSubsteps(), SolverDiagnostics.particleFactors.sum()};
            }
        } finally {
            SolverDiagnostics.ENABLED = was;
        }
        System.out.println("WP5V_SOLVE flow " + flows[0] + " -> " + flows[1] + " kg/s; residual evaluations, Newton iterations, accepted steps, particle factors: "
                + Arrays.toString(counters[0]) + " -> " + Arrays.toString(counters[1]));
        assertEquals(0, counters[0][3], "no contents: no factor");
        assertTrue(counters[1][3] > 0 && flows[1] > flows[0], "the supply's contents thin the stream it sends");
    }

    @Test void anExchangersPartnerReadsItsDonorsContentsOnBothIslands() {
        // Dilbit at 120 C on a coupled side (WP5v-2): the other island reads the side's stream (ExchangerCoupling.stream) on the
        // donor's own vector, so its liquid film resistance is the side's own island's, bit for bit; against the default
        // stock's the film factor phi = 1 / (1 + 5000 R) moves by mu^-0.4 (the factor 1.1765: phi x 0.937).
        double kelvin = 393.15; var s = state(MODEL, moles("icheme:oil_sand_dilbit"), kelvin);
        var donor = node(1, s, stated(MODEL, "icheme:oil_sand_dilbit", whole(s)));
        var own = curve(MODEL, donor.state(), NetworkReduction.particles(MODEL, donor), kelvin);
        var partner = ExchangerCoupling.stream(coupled(donor), new double[]{.5}, 7, MODEL);
        var read = curve(partner.model(), partner.donor(), partner.particlesOn(partner.model()), kelvin);
        var plain = curve(MODEL, donor.state(), MODEL.defaultParticles(), kelvin);
        assertTrue(own.knots() > 1 && own.knots() == read.knots());
        for (int k = 0; k < own.knots(); k++) assertEquals(own.liquidResistance(k), read.liquidResistance(k), 0, "knot " + k + ": both islands rate one film");
        int k = 0; for (int i = 1; i < own.knots(); i++) if (Math.abs(own.temperature(i) - kelvin) < Math.abs(own.temperature(k) - kelvin)) k = i;
        var at = state(MODEL, moles("icheme:oil_sand_dilbit"), own.temperature(k));
        double factor = factor(at, NetworkReduction.particles(MODEL, node(1, at, stated(MODEL, "icheme:oil_sand_dilbit", whole(at))))),
                phi = (1 + 5000 * plain.liquidResistance(k)) / (1 + 5000 * read.liquidResistance(k)), expected = Math.pow(factor, -.4);
        System.out.println("WP5V2_PARTNER at " + own.temperature(k) + " K: R own " + own.liquidResistance(k) + ", read " + read.liquidResistance(k)
                + ", default " + plain.liquidResistance(k) + " m2K/W; phi ratio " + phi + " against mu^-0.4 " + expected + " (mu x " + factor + ")");
        assertEquals(expected, phi, .01 * expected, "the film factor moves by mu^-0.4: phi ratio " + phi + " against " + expected);
        assertTrue(Math.abs(phi - 1) > .03, "dilbit's partner film moved: " + phi);
    }

    @Test void anExchangersPartnerOnDefaultContentsIsBitForBit() {
        // The medium crude stated with its assay contents and the same stock untagged: the partner's curve is the default one,
        // bit for bit, and no factor is taken.
        double kelvin = 393.15; var s = state(MODEL, moles("icheme:medium_crude"), kelvin);
        var plain = curve(MODEL, s, MODEL.defaultParticles(), kelvin);
        boolean was = SolverDiagnostics.ENABLED;
        SolverDiagnostics.ENABLED = true;
        try {
            SolverDiagnostics.reset();
            for (var donor : List.of(new PassiveNetwork.Reservoir(1, 0, s), node(1, s, stated(MODEL, "icheme:medium_crude", whole(s))))) {
                var partner = ExchangerCoupling.stream(coupled(donor), new double[]{.5}, 7, MODEL);
                var read = curve(partner.model(), partner.donor(), partner.particlesOn(partner.model()), kelvin);
                assertEquals(plain.knots(), read.knots());
                for (int k = 0; k < read.knots(); k++) {
                    assertEquals(plain.temperature(k), read.temperature(k), 0); assertEquals(plain.enthalpy(k), read.enthalpy(k), 0);
                    assertEquals(plain.film(k), read.film(k), 0); assertEquals(plain.liquidResistance(k), read.liquidResistance(k), 0);
                }
            }
            assertEquals(0, SolverDiagnostics.particleFactors.sum(), "a default stock takes no factor");
        } finally {
            SolverDiagnostics.ENABLED = was;
        }
    }

    @Test void aPartnerBuiltWithoutAVectorReadsTheDefault() {
        var s = state(MODEL, moles("icheme:oil_sand_dilbit"), 393.15);
        var law = new com.wormzjl.icheme.science.fluid.network.HeatSide(10, com.wormzjl.icheme.science.fluid.network.HeatCurve.Films.DEFAULT, wall(), 0, 0, 8, 1);
        var partner = new com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Partner(s, com.wormzjl.icheme.science.fluid.network.PortEnd.bulk(.01), .5, law);
        assertNull(partner.particles());
        assertSame(MODEL.defaultParticles(), partner.particlesOn(MODEL));
        assertSame(MODEL.defaultParticles(), partner.withModel(MODEL).particlesOn(MODEL), "a model alone carries no vector");
        var pool = new com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Partner(s, com.wormzjl.icheme.science.fluid.network.PortEnd.bulk(0), 0, null, new com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Bath(393.15, 1000));
        assertSame(MODEL.defaultParticles(), pool.particlesOn(MODEL));
    }

    // ---------------- fixtures ----------------

    private static double[] wall() { var w = new double[8]; Arrays.fill(w, 300); return w; }
    /** A coupled side, connection 7 (partner 8), from {@code donor} (node 0) into a drain. */
    private static PassiveNetwork coupled(PassiveNetwork.Reservoir donor) {
        var law = new com.wormzjl.icheme.science.fluid.network.HeatSide(10, com.wormzjl.icheme.science.fluid.network.HeatCurve.Films.DEFAULT, wall(), 0, 0, 8, 1);
        var drain = new PassiveNetwork.Reservoir(2, 0, donor.state(), PassiveNetwork.NodeKind.VOID);
        var pipe = new PassiveNetwork.Pipe(7, 0, 1, new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(5, .05, com.wormzjl.icheme.science.fluid.network.PipeResistance.DEFAULT_ROUGHNESS_METRES, 0)).withHeat(law);
        return new PassiveNetwork(List.of(donor, drain), List.of(pipe));
    }
    /** The heat curve of all of {@code s} over 20 K around {@code kelvin} on vector {@code particles}, as a coupled side samples it. */
    private static com.wormzjl.icheme.science.fluid.network.HeatCurve curve(FluidThermodynamics model, FluidThermodynamics.State s, double[] particles, double kelvin) {
        return com.wormzjl.icheme.science.fluid.network.HeatCurve.sample(model, whole(s), s.pressure(), kelvin - 10, kelvin + 10,
                com.wormzjl.icheme.science.fluid.network.HeatCurve.Films.DEFAULT, particles, () -> {});
    }

    /** {@code moles} scaled to one kilogram. */
    private static double[] perKilogram(double[] moles) {
        var mw = MODEL.molecularWeights(); double m = 0;
        for (int c = 0; c < moles.length; c++) m += moles[c] * mw[c];
        var out = moles.clone(); for (int c = 0; c < out.length; c++) out[c] /= m;
        return out;
    }
    private static PassiveNetwork.Reservoir node(long id, FluidThermodynamics.State s, TagSet held) {
        var plain = new PassiveNetwork.Reservoir(id, 0, s);
        return new PassiveNetwork.Reservoir(id, 0, s, plain.kind(), plain.inventory().withTags(held));
    }
    /** {@code held} with share {@code share} of its asphaltenes moved to coke fines on the same carriers (the WP4r plan's mass). */
    private static TagSet coked(TagSet held, double share) {
        var axis = MODEL.tagModel(); int a = -1, f = -1;
        for (int t = 0; t < axis.tagCount(); t++) { if (axis.tags().get(t).id().equals("asphaltenes")) a = t; if (axis.tags().get(t).id().equals("coke_fines")) f = t; }
        assertTrue(a >= 0 && f >= 0);
        var kg = held.kg();
        for (int c = 0; c < kg[a].length; c++) { double moved = kg[a][c] * share; kg[a][c] -= moved; kg[f][c] += moved; }
        return TagSet.of(kg, held.carriers());
    }
    private static IslandCoordinator coordinator() {
        long[] epoch = {0};
        return new IslandCoordinator(new IslandCoordinator.Dispatcher() {
            public int availableWorkers() { return 0; }
            public long nextRequestId() { return 1; }
            public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) { throw new AssertionError("nothing dispatches here"); }
            public void cancel(long request) { throw new AssertionError("nothing dispatches here"); }
        }, changed -> {}, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()).withTime(SimulationTime.of(1)), () -> epoch[0]);
    }
}
