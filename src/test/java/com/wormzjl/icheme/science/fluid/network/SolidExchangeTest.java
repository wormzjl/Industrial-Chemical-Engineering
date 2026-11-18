package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.SolidMobility;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Coke fines become a solid in a vessel (batch 2026-11-16-solute-reaction-system, plan 5.5, WP4c step 2): a closed residue's
 * fines become a 50 um population of icheme:coke at the interval's start, with no coking heat since T2 (D-r11, X4); below the flag nothing
 * moves; the reference term of the liquid's and the solid's energies; a vessel with both an acid and fines; and the existing
 * solids machinery on the population (a still drum keeps it, a filter catches it).
 */
class SolidExchangeTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc05", "crude_pc11", "HydrogenChloride"));
    private final int nitrogen = MODEL.components().indexOf("Nitrogen"), pc05 = MODEL.components().indexOf("crude_pc05"), pc11 = MODEL.components().indexOf("crude_pc11"),
            acid = MODEL.components().indexOf("HydrogenChloride"), water = MODEL.componentCount() - 1;
    private final double[] mw = MODEL.molecularWeights();
    private final int fines = tag("coke_fines");
    /** The coking heat: none since T2 (core_coking r3, X4: the cracking law carries the heat). */
    private static final double HEAT = 0;

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }
    private static void countFromHere() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; }

    private int tag(String id) {
        var tags = MODEL.tagModel();
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    /** 1 m3 at {@code t} and {@code p}: {@code liquid} m3 of the heavy cut (900 kg/m3), {@code free} m3 of water, the rest nitrogen, {@code hcl} mol of hydrogen chloride per mol of water. */
    private FluidThermodynamics.State vessel(double t, double p, double liquid, double free, double hcl) {
        var n = new double[mw.length];
        n[pc11] = liquid * 900 / mw[pc11]; n[water] = free * 990 / mw[water];
        n[nitrogen] = p * Math.max(.05, 1 - liquid - free) / (FluidThermodynamics.R * t);
        if (hcl > 0) n[acid] = hcl * n[water];
        var once = MODEL.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return MODEL.flashTP(t, p, n, NOOP);
    }
    /** A vessel of {@code state} at its default tags with {@code kg} of coke fines on the heavy cut. */
    private PassiveNetwork.Reservoir withFines(FluidThermodynamics.State state, double kg) {
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        var held = MODEL.tagModel().defaults(plain.inventory().moles()).kg(); held[fines][pc11] = kg;
        return new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(TagSet.of(held, mw.length)));
    }
    private static PassiveNetwork graph(PassiveNetwork.Reservoir node) { return new PassiveNetwork(List.of(node), List.of()); }
    /** The vessel's heat capacity at its temperature and pressure, J/K, from a 1 K difference of its TP restate. */
    private double heatCapacity(PassiveNetwork.Reservoir node) {
        var s = node.state(); var n = node.inventory().moles(); var solids = node.inventory().solids();
        double t = s.temperature(), p = s.pressure();
        return MODEL.flashTP(t + .5, p, n, NOOP).withSolids(solids).internalEnergy() - MODEL.flashTP(t - .5, p, n, NOOP).withSolids(solids).internalEnergy();
    }
    private static ConservativeTransport.BoundaryTransfer solute(InventoryEquilibrium.Refreshed r, boolean solids) {
        return r.boundaries().stream().filter(b -> b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE && b.solids().empty() != solids).findFirst().orElseThrow();
    }

    // ---------------- 1 and 3: a closed residue at 673.15 K ----------------

    @Test void aClosedResiduesFinesBecomeCokeLessTheCokingHeat() {
        var state = vessel(673.15, 10e5, .6, 0, 0);
        double cut = new PassiveNetwork.Reservoir(1, 0, state).inventory().moles()[pc11] * mw[pc11], kg = .02 * cut;
        var node = withFines(state, kg);
        countFromHere();
        var r = SoluteExchange.exchange(graph(node), MODEL, NOOP);
        assertTrue(r.converted());
        assertEquals(1, SolverDiagnostics.solidExchanges.sum());
        var after = r.graph().reservoirs().getFirst(); var b = solute(r, true);
        // The population: one, of icheme:coke at 50 um, of the fines' mass.
        var populations = after.inventory().solids().populations();
        assertEquals(1, populations.size());
        assertEquals("icheme:coke", populations.getFirst().material().id());
        assertEquals(ParticleSize.micrometres("50"), populations.getFirst().size());
        assertEquals(kg, populations.getFirst().massKg(), 1e-12 * kg);
        assertEquals(0, after.inventory().tags().total(fines), "the tag 0");
        // Mass exact: the cut gives what the solid gains.
        double lost = (node.inventory().moles()[pc11] - after.inventory().moles()[pc11]) * mw[pc11];
        assertEquals(kg, lost, 1e-12 * kg, "the cut lower by kg / M");
        assertEquals(-kg / mw[pc11], b.moles()[pc11], 1e-12 * kg / mw[pc11]);
        assertEquals(1, b.solidDirection()); assertEquals(kg, b.solids().massKg(), 1e-12 * kg);
        // Energy: the boundary is the inventory's change; the restate keeps T and P.
        assertEquals(after.inventory().internalEnergy() - node.inventory().internalEnergy(), b.totalEnergyJoule(), 1e-9 * Math.abs(node.inventory().internalEnergy()));
        assertEquals(673.15, after.state().temperature()); assertEquals(node.state().pressure(), after.state().pressure());
        // 3: the reference term, the boundary's energy less the stated heat, per kg of coke.
        double reference = (b.totalEnergyJoule() + kg * HEAT) / kg;
        assertTrue(Double.isFinite(reference) && Math.abs(reference) < 1e6, "reference " + reference);
        // After the interval start's refresh the vessel keeps its temperature: no coking heat (T2).
        var refreshed = InventoryEquilibrium.refresh(r.graph(), MODEL, NOOP).graph().reservoirs().getFirst();
        double c = heatCapacity(after), drop = 673.15 - refreshed.state().temperature(), expected = kg * HEAT / c;
        System.out.printf(Locale.ROOT, "WP4C_RESIDUE %.3f kg of fines on %.1f kg of cut at 673.15 K: reference term %.1f kJ per kg of coke, boundary %.4e J, heat %.4e J; C %.4e J/K, drop %.4f K, stated heat over C %.4f K%n",
                kg, cut, reference / 1e3, b.totalEnergyJoule(), -kg * HEAT, c, drop, expected);
        // What is left is the closure at the wall when the coke takes the place of its oil: 1.8e-5 K for 11.7 kg (3.3 K at 0.5 MJ/kg before T2).
        assertEquals(expected, drop, 1e-4, "no coking heat: the refresh keeps the temperature");
    }

    // ---------------- 2: below the flag ----------------

    @Test void finesBelowTheFlagKeepEveryBitAndCostNoFlash() {
        var state = vessel(673.15, 10e5, .6, 0, 0);
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        double liquid = state.mass() - state.vaporAmountsView()[nitrogen] * mw[nitrogen];
        for (int c = 0; c < mw.length; c++) if (c != nitrogen) liquid -= state.vaporAmountsView()[c] * mw[c];
        var node = withFines(state, .5e-6 * liquid);
        var g = graph(node);
        countFromHere();
        var r = SoluteExchange.exchange(g, MODEL, NOOP);
        System.out.printf(Locale.ROOT, "WP4C_FLAG %.4e kg of fines in %.1f kg of liquid: flashCalls %d, solidExchanges %d%n", .5e-6 * liquid, liquid,
                SolverDiagnostics.flashCalls.sum(), SolverDiagnostics.solidExchanges.sum());
        assertSame(g, r.graph()); assertFalse(r.converted());
        assertTrue(SoluteExchange.pending(g, MODEL).none(), "below the flag nothing is pending");
        assertEquals(List.of(1L), SoluteExchange.pending(graph(withFines(state, 2e-6 * liquid)), MODEL).solid(), "above it the solid part is");
        assertEquals(0, SolverDiagnostics.flashCalls.sum()); assertEquals(0, SolverDiagnostics.solidExchanges.sum());
        assertNull(plain.inventory().tags());
    }

    // ---------------- 4: an acid and fines ----------------

    @Test void aVesselWithAnAcidAndFinesBooksTwoTransfersEachExact() {
        var state = vessel(313.15, 2e5, .3, .3, 1e-4);
        double cut = new PassiveNetwork.Reservoir(1, 0, state).inventory().moles()[pc11] * mw[pc11], kg = 1e-3 * cut;
        var node = withFines(state, kg);
        var r = SoluteExchange.exchange(graph(node), MODEL, NOOP);
        assertEquals(2, r.boundaries().size());
        var first = r.boundaries().get(0); var second = r.boundaries().get(1);
        assertTrue(first.solids().empty(), "the speciation's first"); assertFalse(second.solids().empty());
        var after = r.graph().reservoirs().getFirst();
        double m = MODEL.tagModel().tags().get(tag("acid_chloride")).molarMass();
        assertEquals(node.inventory().moles()[acid], after.inventory().moles()[acid] + after.inventory().tags().total(tag("acid_chloride")) / m, 1e-12 * node.inventory().moles()[acid], "chlorine exact");
        assertEquals(kg, after.inventory().solids().massKg(), 1e-12 * kg, "carbon exact");
        assertEquals(-kg / mw[pc11], second.moles()[pc11], 1e-12 * kg / mw[pc11]);
        assertEquals(0, first.moles()[pc11]); assertEquals(0, second.moles()[acid]);
        assertEquals(after.inventory().internalEnergy() - node.inventory().internalEnergy(), first.totalEnergyJoule() + second.totalEnergyJoule(), 1e-9 * Math.abs(node.inventory().internalEnergy()));
    }

    // ---------------- 6: the existing solids machinery ----------------

    /** 1 m3 of the light cut at {@code t} and {@code p}, liquid-full, holding {@code kg} of the 50 um coke. */
    private FluidThermodynamics.State oil(double t, double p, double kg) { return oil(t, p, kg, "icheme:coke"); }
    /** As {@link #oil(double, double, double)} with {@code kg} of the 50 um {@code material} (WP4d-4: the salt's solid too). */
    private FluidThermodynamics.State oil(double t, double p, double kg, String material) {
        var n = new double[mw.length]; n[pc05] = 1;
        var once = MODEL.flashTP(t, p, n, NOOP); n[pc05] /= once.volume();
        var state = MODEL.flashTP(t, p, n, NOOP);
        return kg > 0 ? state.withSolids(new SolidInventory(List.of(new SolidInventory.Population(MODEL.solids.require(material), ParticleSize.micrometres("50"), kg)))) : state;
    }

    @Test void aStillDrumKeepsTheCokeAndAFilterCatchesIt() { stillDrumAndFilter("icheme:coke"); }

    /** WP4d-4: the salt's solid on the same machinery (a 50 um population of icheme:ammonium_chloride). */
    @Test void aStillDrumKeepsTheSaltAndAFilterCatchesIt() { stillDrumAndFilter("icheme:ammonium_chloride"); }

    private void stillDrumAndFilter(String material) {
        var pipe = new PassiveNetwork.Pipe(3, 0, 1, new PipeResistance.Geometry(100, .05, .000045, 0));
        var drum = oil(450, 3e5, 10, material);
        var check = SolidMobility.check(SolidMobility.donor(MODEL, drum, MODEL.defaultParticles()), drum, pipe, 0, SolidMobility.Outlet.MIXED, drum.mass());
        assertEquals(SolidMobility.Reason.DEPOSITION, check.reason(), "a still drum: the coke settles, no outlet carries it");
        // Through a filter: a generator of oil with the coke into a drum; the filter holds every particle.
        var source = oil(450, 3.2e5, 10, material); var sink = oil(450, 3e5, 0);
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, sink), new PassiveNetwork.Reservoir(2, 0, source, PassiveNetwork.NodeKind.GENERATOR)),
                List.of(pipe.withFilter(InlineFilter.empty())));
        var result = new PassiveStepSolver(MODEL).solve(graph, .001, NOOP);
        assertTrue(result.massFlows()[0] < 0, "the oil flows from the generator");
        assertTrue(result.inventories().getFirst().solids().empty(), "no coke reaches the drum");
        var captured = result.filters().get(3L);
        assertEquals(1, captured.captured().populations().size());
        assertEquals(material, captured.captured().populations().getFirst().material().id());
        double mass = result.boundaries().stream().mapToDouble(b -> b.solids().massKg() * b.solidDirection()).sum();
        assertEquals(mass, captured.captured().massKg(), 1e-9, "the cake is what the generator gave");
        assertTrue(captured.captured().massKg() > 0);
    }
}
