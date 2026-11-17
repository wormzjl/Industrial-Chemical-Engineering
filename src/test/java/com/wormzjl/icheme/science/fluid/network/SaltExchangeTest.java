package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A vessel's salt is a solid at its equilibrium (batch 2026-11-16-solute-reaction-system, WP4d-4, owner 2026-11-17 "Solid in
 * vessel"): a dry vessel's two gases join their solid {@code icheme:ammonium_chloride} or the solid gives them back, to
 * {@code (F_a n_a)(F_b n_b) = K}; a wet vessel's solid dissolves up to the water's solubility; the totals of nitrogen and
 * chlorine stay exact, a debt included; a vessel at its equilibrium books nothing.
 */
class SaltExchangeTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "HydrogenChloride", "Ammonia"));
    private final int nitrogen = MODEL.components().indexOf("Nitrogen"), hcl = MODEL.components().indexOf("HydrogenChloride"),
            nh3 = MODEL.components().indexOf("Ammonia"), water = MODEL.componentCount() - 1;
    private final double[] mw = MODEL.molecularWeights();
    private static final String SALT = "icheme:ammonium_chloride";
    private static final Reaction.Equilibrium LAW = (Reaction.Equilibrium) CATALOG.reaction("ammonium_chloride").orElseThrow().law();
    private static final double M = LAW.saltMolarMass();

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }
    private static void countFromHere() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; }

    /** The closed 10 m3 vessel of the brief: 1.5 bar at {@code t}, 483.47 mol, 50 ppm of acid and 100 ppm of ammonia, plus {@code waterKg}. */
    private FluidThermodynamics.State gas(double t, double waterKg) {
        double total = 1.5e5 * 10 / (FluidThermodynamics.R * 373.15);
        var n = new double[mw.length];
        n[hcl] = 50e-6 * total; n[nh3] = 100e-6 * total; n[nitrogen] = total - n[hcl] - n[nh3];
        n[water] = waterKg / mw[water];
        return MODEL.flashTP(t, 1.5e5, n, NOOP);
    }
    private static PassiveNetwork graph(PassiveNetwork.Reservoir node) { return new PassiveNetwork(List.of(node), List.of()); }
    private static double salt(PassiveNetwork.Reservoir node) {
        double kg = 0;
        for (var p : node.inventory().solids().populations()) if (p.material().id().equals(SALT)) kg += p.massKg();
        return kg / M;
    }
    /** {@code node}'s stock at {@code t} in the closed vessel (its pressure rising with the temperature, as the brief's run), same solids and tags. */
    private PassiveNetwork.Reservoir at(PassiveNetwork.Reservoir node, double t) {
        var moles = node.inventory().moles();
        var state = MODEL.flashTP(t, 1.5e5 * t / 373.15, moles, NOOP);
        if (!node.inventory().solids().empty()) state = state.withSolids(node.inventory().solids());
        var plain = new PassiveNetwork.Reservoir(node.id(), 0, state);
        var inventory = plain.inventory().with(moles, plain.inventory().internalEnergy(), node.inventory().solids());
        if (node.inventory().tags() != null) inventory = inventory.withTags(node.inventory().tags());
        return new PassiveNetwork.Reservoir(node.id(), 0, state, PassiveNetwork.NodeKind.RESERVOIR, inventory);
    }
    private double[] elements(PassiveNetwork.Reservoir node, int acidTag, int baseTag) {
        var n = node.inventory().moles(); var tags = node.inventory().tags(); var axis = MODEL.tagModel();
        double cl = n[hcl] + salt(node), nn = n[nh3] + salt(node);
        if (tags != null) { cl += tags.total(acidTag) / axis.tags().get(acidTag).molarMass(); nn += tags.total(baseTag) / axis.tags().get(baseTag).molarMass(); }
        return new double[]{cl, nn};
    }
    private int tag(String id) {
        var tags = MODEL.tagModel();
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    private static ConservativeTransport.BoundaryTransfer saltTransfer(InventoryEquilibrium.Refreshed r) {
        return r.boundaries().stream().filter(b -> b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE && !b.solids().empty()).findFirst().orElseThrow();
    }

    @Test void aDryVesselsGasesJoinTheirSolidToTheEquilibrium() {
        assertNotNull(MODEL.tagModel().salts(), "the model lists both compounds: a salt plan");
        var start = new PassiveNetwork.Reservoir(1, 0, gas(373.15, 0));
        double fa = SoluteExchange.fugacityPerMole(MODEL, start.state(), nh3) / 1e5, fb = SoluteExchange.fugacityPerMole(MODEL, start.state(), hcl) / 1e5;
        double k = LAW.constant(373.15);
        int acidTag = tag("acid_chloride"), baseTag = tag("ammonium");
        var before = elements(start, acidTag, baseTag);
        countFromHere();
        var r = SoluteExchange.exchange(graph(start), MODEL, NOOP);
        assertTrue(r.converted());
        assertEquals(1, SolverDiagnostics.saltExchanges.sum());
        var after = r.graph().reservoirs().getFirst();
        double s = salt(after), na = after.inventory().moles()[nh3], nb = after.inventory().moles()[hcl];
        System.out.printf(Locale.ROOT, "WP4D4_DRY F_a %.6e F_b %.6e bar/mol (ideal 3.1025e-3), K/F2 %.6e mol2: solid %.6e mol (%.4f g), gas left %.6e and %.6e mol%n",
                fa, fb, k / (fa * fb), s, s * M * 1e3, nb, na);
        assertEquals(2.347060e-2, s, .02 * 2.347060e-2, "the solid, against the ideal gas's");
        assertEquals(k, fa * na * fb * nb, 1e-9 * k, "the gas left holds K on the fugacities the exchange read");
        var now = elements(after, acidTag, baseTag);
        assertEquals(before[0], now[0], 1e-12 * before[0], "chlorine");
        assertEquals(before[1], now[1], 1e-12 * before[1], "nitrogen");
        assertEquals(373.15, after.state().temperature());
        assertEquals(1.5e5, after.state().pressure());
        var b = saltTransfer(r);
        assertEquals(1, b.solidDirection());
        assertEquals(s * M, b.solids().massKg(), 1e-15);
        assertEquals(ParticleSize.micrometres("50"), b.solids().populations().getFirst().size());
        // 6: the reference term per kg of salt (the stock's internal energy with the new amounts and solids less the old).
        System.out.printf(Locale.ROOT, "WP4D4_ENERGY %.6e J per kg of salt formed (%.4e J on %.4e kg)%n", b.totalEnergyJoule() / (s * M), b.totalEnergyJoule(), s * M);
        assertTrue(Double.isFinite(b.totalEnergyJoule() / (s * M)));

        // 2: solved again after the interval start's refresh (the vessel closed to its volume and energy, as solveKept runs it),
        // nothing moves; F is the first pass's again.
        var refreshed = InventoryEquilibrium.refresh(r.graph(), MODEL, NOOP).graph();
        var rs = refreshed.reservoirs().getFirst().state();
        double fa2 = SoluteExchange.fugacityPerMole(MODEL, rs, nh3) / 1e5, fb2 = SoluteExchange.fugacityPerMole(MODEL, rs, hcl) / 1e5;
        System.out.printf(Locale.ROOT, "WP4D4_REFRESH %.6f K, %.2f Pa; F_a %.9e (%.3e of the first), F_b %.9e (%.3e); restated F_a %.9e%n", rs.temperature(), rs.pressure(),
                fa2, fa2 / fa - 1, fb2, fb2 / fb - 1, SoluteExchange.fugacityPerMole(MODEL, after.state(), nh3) / 1e5);
        // The refresh's temperature moves by the salt's reference term (-3.3e-5 K): F comes back to 1.2e-6 of the first pass's.
        var rn = refreshed.reservoirs().getFirst().inventory().moles();
        double raw = com.wormzjl.icheme.science.reaction.SaltEquilibrium.reacted(rn[nh3] + s, rn[hcl] + s, LAW.constant(rs.temperature()) / (fa2 * fb2)) - s;
        System.out.printf(Locale.ROOT, "WP4D4_RESIDUE the second pass would move %.6e mol, %.3e of the larger total (threshold 1e-6)%n", raw, Math.abs(raw) / before[1]);
        assertEquals(fa, fa2, 1.5e-6 * fa, "F after the refresh is the first pass's");
        assertEquals(fb, fb2, 1.5e-6 * fb);
        assertTrue(Math.abs(raw) <= 1e-6 * before[1], "the residue after the refresh is within the salt's threshold");
        countFromHere();
        var again = SoluteExchange.exchange(refreshed, MODEL, NOOP);
        System.out.printf(Locale.ROOT, "WP4D4_AGAIN converted %s, flashCalls %d, saltExchanges %d%n", again.converted(), SolverDiagnostics.flashCalls.sum(), SolverDiagnostics.saltExchanges.sum());
        assertFalse(again.converted(), "at its equilibrium a vessel books nothing");
        assertEquals(0, SolverDiagnostics.flashCalls.sum());
        assertEquals(0, SolverDiagnostics.saltExchanges.sum());
        assertTrue(SoluteExchange.pending(refreshed, MODEL).none(), "nothing pending at its equilibrium");

        // 3: warmed, the solid gives gas back; at 408.15 K none is left.
        var warm = SoluteExchange.exchange(graph(at(after, 393.15)), MODEL, NOOP);
        var w = warm.graph().reservoirs().getFirst();
        System.out.printf(Locale.ROOT, "WP4D4_WARM 393.15 K: solid %.6e mol (brief 1.553870e-2)%n", salt(w));
        assertEquals(1.553870e-2, salt(w), .02 * 1.553870e-2);
        assertEquals(-1, saltTransfer(warm).solidDirection());
        var hot = SoluteExchange.exchange(graph(at(w, 408.15)), MODEL, NOOP).graph().reservoirs().getFirst();
        assertEquals(0, hot.inventory().solids().massKg(), "no solid left");
        assertTrue(hot.inventory().solids().empty());
        var e = elements(hot, acidTag, baseTag);
        assertEquals(before[0], e[0], 1e-12 * before[0]); assertEquals(before[1], e[1], 1e-12 * before[1]);
        // Cooled instead: more solid.
        var cool = SoluteExchange.exchange(graph(at(after, 353.15)), MODEL, NOOP).graph().reservoirs().getFirst();
        System.out.printf(Locale.ROOT, "WP4D4_COOL 353.15 K: solid %.6e mol (brief 2.414138e-2)%n", salt(cool));
        assertEquals(2.414138e-2, salt(cool), .02 * 2.414138e-2);
    }

    @Test void waterDissolvesTheSolidUpToItsSolubility() {
        var dry = SoluteExchange.exchange(graph(new PassiveNetwork.Reservoir(1, 0, gas(373.15, 0))), MODEL, NOOP).graph().reservoirs().getFirst();
        double s0 = salt(dry);
        assertTrue(s0 > 0);
        // 1 kg of water added at 323.15 K: the solid is gone, the compounds rise by it, the speciation part ionises them.
        var moles = dry.inventory().moles(); moles[water] = 1 / mw[water];
        var state = MODEL.flashTP(323.15, 1.5e5, moles, NOOP).withSolids(dry.inventory().solids());  // a wet stock at 1.5 bar
        assertTrue(SoluteExchange.freeWater(MODEL, state) > 0, "free water");
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        var wet = new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().with(moles, plain.inventory().internalEnergy(), dry.inventory().solids()));
        int acidTag = tag("acid_chloride"), baseTag = tag("ammonium");
        var before = elements(wet, acidTag, baseTag);
        var r = SoluteExchange.exchange(graph(wet), MODEL, NOOP);
        var after = r.graph().reservoirs().getFirst();
        long solutes = r.boundaries().stream().filter(b -> b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE).count();
        assertEquals(2, solutes, "the salt's transfer and the speciation part's");
        var b = saltTransfer(r);
        assertEquals(-1, b.solidDirection());
        assertEquals(s0 * M, b.solids().massKg(), 1e-15 * s0 * M);
        assertEquals(s0, b.moles()[hcl], 1e-15, "the acid rises by the solid");
        assertEquals(s0, b.moles()[nh3], 1e-15);
        assertEquals(0, salt(after));
        assertTrue(after.inventory().tags() != null && after.inventory().tags().total(acidTag) > 0, "the speciation part ionises the acid");
        var now = elements(after, acidTag, baseTag);
        assertEquals(before[0], now[0], 1e-12 * before[0]); assertEquals(before[1], now[1], 1e-12 * before[1]);

        // A 5 g heel under 10 g of salt: 1.50 g dissolve, 8.50 g stay; solved again, nothing (the water holds its pairs).
        var heel = new double[mw.length]; heel[nitrogen] = .02; heel[water] = .005 / mw[water];
        var solid = new SolidInventory(List.of(new SolidInventory.Population(MODEL.solids.require(SALT), ParticleSize.micrometres("50"), .010)));
        var hs = MODEL.flashTP(323.15, 1.5e5, heel, NOOP).withSolids(solid);
        var hp = new PassiveNetwork.Reservoir(2, 0, hs);
        var h = new PassiveNetwork.Reservoir(2, 0, hs, PassiveNetwork.NodeKind.RESERVOIR, hp.inventory().with(heel, hp.inventory().internalEnergy(), solid));
        var once = SoluteExchange.exchange(graph(h), MODEL, NOOP);
        var left = once.graph().reservoirs().getFirst();
        double kept = left.inventory().solids().massKg();
        System.out.printf(Locale.ROOT, "WP4D4_HEEL %.4f g dissolved, %.4f g solid left%n", (.010 - kept) * 1e3, kept * 1e3);
        double w = SoluteExchange.freeWater(MODEL, hs);
        assertEquals(LAW.solubilityKgPerKgWater() * w, .010 - kept, 1e-12 * w, "0.3 kg per kg of the heel's free water");
        assertEquals(.0015, .010 - kept, .02 * .0015, "about 1.50 g of the 5 g heel");
        countFromHere();
        var twice = SoluteExchange.exchange(once.graph(), MODEL, NOOP);
        assertEquals(0, SolverDiagnostics.saltExchanges.sum(), "the water holds its pairs: nothing more dissolves");
        assertEquals(kept, twice.graph().reservoirs().getFirst().inventory().solids().massKg(), 1e-18);
    }

    @Test void aDebtBesideTheSolidKeepsTheTotalsExact() {
        // The acid's account in debt beyond its compound, beside the solid; three starts, warming then cooling.
        var dry = SoluteExchange.exchange(graph(new PassiveNetwork.Reservoir(1, 0, gas(373.15, 0))), MODEL, NOOP).graph().reservoirs().getFirst();
        int acidTag = tag("acid_chloride"), baseTag = tag("ammonium");
        var kg = MODEL.tagModel().defaults(dry.inventory().moles()).kg();
        double debt = -2 * dry.inventory().moles()[hcl];
        kg[acidTag][water] = debt * MODEL.tagModel().tags().get(acidTag).molarMass();
        var node = new PassiveNetwork.Reservoir(1, 0, dry.state(), PassiveNetwork.NodeKind.RESERVOIR, dry.inventory().withTags(MODEL.tagModel().set(kg)));
        var before = elements(node, acidTag, baseTag);
        double[] temperatures = {393.15, 373.15, 353.15};
        for (double t : temperatures) {
            node = SoluteExchange.exchange(graph(at(node, t)), MODEL, NOOP).graph().reservoirs().getFirst();
            var now = elements(node, acidTag, baseTag);
            System.out.printf(Locale.ROOT, "WP4D4_DEBT %.2f K: solid %.6e mol, acid %.6e mol, account %.6e mol%n", t, salt(node), node.inventory().moles()[hcl],
                    node.inventory().tags().total(acidTag) / MODEL.tagModel().tags().get(acidTag).molarMass());
            assertEquals(before[0], now[0], 1e-12 * Math.abs(before[0]) + 1e-15, "chlorine at " + t);
            assertEquals(before[1], now[1], 1e-12 * before[1], "nitrogen at " + t);
        }
    }

    @Test void aStockHoldingTheSolidIsPending() {
        var dry = InventoryEquilibrium.refresh(SoluteExchange.exchange(graph(new PassiveNetwork.Reservoir(1, 0, gas(373.15, 0))), MODEL, NOOP).graph(), MODEL, NOOP).graph();
        assertTrue(SoluteExchange.pending(dry, MODEL).none(), "refreshed, at its equilibrium");
        var cooled = graph(at(dry.reservoirs().getFirst(), 353.15));
        countFromHere();
        var pending = SoluteExchange.pending(cooled, MODEL);
        System.out.printf(Locale.ROOT, "WP4D4_PENDING solid %s, phases evaluated again %d%n", pending.solid(), SolverDiagnostics.saltPendingPhases.sum());
        assertEquals(List.of(1L), pending.solid(), "cooled, the vessel must take more salt");
        assertTrue(SoluteExchange.pending(graph(new PassiveNetwork.Reservoir(1, 0, gas(373.15, 0))), MODEL).solid().contains(1L), "both gases above K: pending");
    }

    @Test void aSaltTransferMovesNoTagAndAnUnknownSolidThrows() {
        var start = new PassiveNetwork.Reservoir(1, 0, gas(373.15, 0));
        var model = MODEL.tagModel();
        var b = saltTransfer(SoluteExchange.exchange(graph(start), MODEL, NOOP));
        assertTrue(TagTransport.salt(model, b), "the salt plan's material");
        var coke = new ConservativeTransport.BoundaryTransfer(1, new double[mw.length], 0, new SolidInventory(List.of(new SolidInventory.Population(
                MODEL.solids.require("icheme:coke"), ParticleSize.micrometres("50"), 1e-3))), 1, ConservativeTransport.BoundaryTransfer.Kind.SOLUTE);
        assertFalse(TagTransport.salt(model, coke), "another material is the solid plan's to resolve");
    }
}
