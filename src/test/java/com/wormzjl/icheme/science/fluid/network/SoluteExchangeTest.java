package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.Speciation;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The speciation exchange of a vessel at an interval's start (batch 2026-11-16-solute-reaction-system, plan 7.4, WP4b-2
 * steps 1 and 2): a reflux drum's hydrogen chloride split into its ions on the water, a dry vessel giving its ions back, an
 * acid account on a cut, ammonia over the acid, caustic, a model without the volatile, an island of today, and the energy.
 */
class SoluteExchangeTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc05", "HydrogenChloride", "Ammonia"));
    private static final FluidThermodynamics TODAY = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc05", "crude_pc11"));
    private final TagModel tags = MODEL.tagModel();
    private final int nitrogen = MODEL.components().indexOf("Nitrogen"), oil = MODEL.components().indexOf("crude_pc05"),
            acid = MODEL.components().indexOf("HydrogenChloride"), ammonia = MODEL.components().indexOf("Ammonia"), water = MODEL.componentCount() - 1;
    private final double[] mw = MODEL.molecularWeights();

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }
    private static void countFromHere() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; }

    // ---------------- fixtures ----------------

    /** 1 m3 at {@code t} and {@code p}: {@code free} m3 of water, {@code liquid} m3 of the light cut, the rest nitrogen, and {@code hcl} mol of hydrogen chloride per mol of water. */
    private FluidThermodynamics.State drum(FluidThermodynamics model, double t, double p, double free, double liquid, double hcl) {
        var w = model.molecularWeights(); var names = model.components();
        var n = new double[w.length]; int h2o = w.length - 1;
        n[h2o] = free * 990 / w[h2o]; n[names.indexOf("crude_pc05")] = liquid * 700 / w[names.indexOf("crude_pc05")];
        n[names.indexOf("Nitrogen")] = p * Math.max(.05, 1 - free - liquid) / (FluidThermodynamics.R * t);
        if (hcl > 0) n[names.indexOf("HydrogenChloride")] = hcl * n[h2o];
        var once = model.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return model.flashTP(t, p, n, NOOP);
    }
    /** {@code kg} of water liquid-full at 298.15 K and 5 bar with {@code acidMolal} mol/kg of hydrogen chloride and {@code baseMolal} of ammonia. */
    private FluidThermodynamics.State water(double kg, double acidMolal, double baseMolal) {
        var n = new double[mw.length];
        n[water] = kg / mw[water]; n[acid] = acidMolal * kg; n[ammonia] = baseMolal * kg;
        return MODEL.flashTP(298.15, 5e5, n, NOOP);
    }
    private int tag(String id) {
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    /** A vessel of {@code state} holding its default tags with {@code amounts} (tag id, carrier, kg) set. */
    private PassiveNetwork.Reservoir vessel(FluidThermodynamics.State state, Object... amounts) {
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        if (amounts.length == 0) return plain;
        var kg = tags.defaults(plain.inventory().moles()).kg();
        for (int k = 0; k < amounts.length; k += 3) kg[tag((String) amounts[k])][(Integer) amounts[k + 1]] = (Double) amounts[k + 2];
        return new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(tags.set(kg)));
    }
    private static PassiveNetwork graph(PassiveNetwork.Reservoir node) { return new PassiveNetwork(List.of(node), List.of()); }
    private static PassiveNetwork.Reservoir only(InventoryEquilibrium.Refreshed r) { return r.graph().reservoirs().getFirst(); }
    private double ions(PassiveNetwork.Reservoir node, String id, int carrier) {
        var held = node.inventory().tags();
        return held == null ? 0 : held.get(tag(id), carrier) / tags.tags().get(tag(id)).molarMass();
    }
    private double ionsEverywhere(PassiveNetwork.Reservoir node, String id) {
        double sum = 0; for (int c = 0; c < mw.length; c++) sum += ions(node, id, c); return sum;
    }
    private static Speciation.Result solved(PassiveNetwork.Reservoir node) {
        var plan = MODEL.tagModel().speciation();
        var done = SoluteExchange.vessel(node, MODEL, MODEL.tagModel(), plan, NOOP);
        assertNotNull(done, "the vessel is set");
        return done.solved();
    }

    // ---------------- 1: the reflux drum ----------------

    @Test void aRefluxDrumsHydrogenChlorideGoesToItsWaterAsIons() {
        var state = drum(MODEL, 313.15, 2e5, .3, .2, 1e-4);
        var node = vessel(state);
        double before = node.inventory().moles()[acid], kgWater = SoluteExchange.freeWater(MODEL, state);
        countFromHere();
        var r = SoluteExchange.exchange(graph(node), MODEL, NOOP);
        assertTrue(r.converted());
        long solves = SolverDiagnostics.speciations.sum(), exchanges = SolverDiagnostics.speciationExchanges.sum(), flashes = SolverDiagnostics.flashCalls.sum();
        System.out.printf(Locale.ROOT, "WP4B2_STEADY first start: speciations %d, exchanges %d, flashCalls %d%n", solves, exchanges, flashes);
        var after = only(r); double molecular = after.inventory().moles()[acid], ion = ions(after, "acid_chloride", water);
        var result = solved(node);
        double molality = before / kgWater, f = SoluteExchange.fugacityPerMole(MODEL, after.state(), acid);
        System.out.printf(Locale.ROOT, "WP4B2_DRUM %.6f mol/kg in %.1f kg of water at 313.15 K: pH %.3f, molecular share %.3e, F %.4e Pa/mol (stand-in 0.3 atm over the water's %.0f mol: %.4e), ions on water %.6e mol, counters speciations %d exchanges %d%n",
                molality, kgWater, result.pH(), molecular / before, f, kgWater / mw[water], .3 * Speciation.ATMOSPHERE / (kgWater / mw[water]), ion, solves, exchanges);
        assertEquals(before, molecular + ion, 1e-12 * before, "chlorine exact");
        assertEquals(0, ionsEverywhere(after, "acid_chloride") - ion, 0, "every ion on the water carrier");
        assertTrue(molecular / before < 1e-3 && molecular / before > 1e-7, "a strong acid: the molecular share " + molecular / before);
        assertEquals(-Math.log10(molality), result.pH(), .05, "pH on molality, all ionised");
        // The law's own molecular share at the drum's F, h and gamma: 1/(1 + K F W / (gamma^2 h)).
        var law = MODEL.tagModel().speciation().entries().stream().filter(e -> e.compound() == acid).findFirst().orElseThrow().law();
        double h = Math.pow(10, -result.pH()), g = Speciation.gamma(law.bromley().getAsDouble(), result.ionicStrength());
        double a = law.constant(313.15) * f / Speciation.ATMOSPHERE * kgWater / (g * g * h);
        assertEquals(1 / (1 + a), molecular / before, .02 / (1 + a), "the share the law gives at the restated state's F");
        assertEquals(2, solves, "the first solve and the one again on the restated state (the share moved by nearly all of N)");
        assertEquals(1, exchanges);
        // A second interval's start: the same split, nothing booked, and no TP flash (SolverDiagnostics.flashCalls).
        countFromHere();
        var again = SoluteExchange.exchange(r.graph(), MODEL, NOOP);
        System.out.printf(Locale.ROOT, "WP4B2_STEADY second start: speciations %d, exchanges %d, flashCalls %d%n",
                SolverDiagnostics.speciations.sum(), SolverDiagnostics.speciationExchanges.sum(), SolverDiagnostics.flashCalls.sum());
        assertFalse(again.converted(), "a steady vessel books nothing");
        assertSame(r.graph(), again.graph());
        assertEquals(1, SolverDiagnostics.speciations.sum(), "one solve");
        assertEquals(0, SolverDiagnostics.speciationExchanges.sum(), "no vessel set");
        assertEquals(0, SolverDiagnostics.flashCalls.sum(), "a steady vessel costs no flash");
        var b = r.boundaries().getFirst();
        assertEquals(ConservativeTransport.BoundaryTransfer.Kind.SOLUTE, b.kind());
        assertEquals(molecular - before, b.moles()[acid], 0);
    }

    // ---------------- 2: dry ----------------

    @Test void aDryVesselGivesEveryIonBack() {
        var state = drum(MODEL, 450, 2e5, 0, .2, 0);
        var w = SoluteExchange.freeWater(MODEL, state);
        assertEquals(0, w, "no aqueous slot");
        double ion = 2e-3;
        var node = vessel(state, "acid_chloride", water, ion * .035453, "acid_chloride", oil, ion * .035453);
        var after = only(SoluteExchange.exchange(graph(node), MODEL, NOOP));
        assertEquals(node.inventory().moles()[acid] + 2 * ion, after.inventory().moles()[acid], 1e-15);
        for (int c = 0; c < mw.length; c++) assertEquals(0, after.inventory().tags().get(tag("acid_chloride"), c), "carrier " + c);
        assertEquals(450, after.state().temperature()); assertEquals(2e5, after.state().pressure());
    }

    // ---------------- 3: an acid account on the light cut ----------------

    @Test void anAccountOnTheLightCutBecomesTheCompoundOrTheWatersIons() {
        double ion = 1e-3, kg = ion * .035453;
        var dry = only(SoluteExchange.exchange(graph(vessel(drum(MODEL, 450, 2e5, 0, .2, 0), "acid_chloride", oil, kg)), MODEL, NOOP));
        assertEquals(ion, dry.inventory().moles()[acid], 1e-15, "dry: the compound");
        assertEquals(0, dry.inventory().tags().total(tag("acid_chloride")));
        var wet = only(SoluteExchange.exchange(graph(vessel(drum(MODEL, 313.15, 2e5, .3, .2, 0), "acid_chloride", oil, kg)), MODEL, NOOP));
        assertEquals(0, wet.inventory().tags().get(tag("acid_chloride"), oil), "off the cut");
        assertTrue(ions(wet, "acid_chloride", water) > .999 * ion, "on the water, ions: " + ions(wet, "acid_chloride", water) / ion);
        assertEquals(ion, ions(wet, "acid_chloride", water) + wet.inventory().moles()[acid], 1e-12 * ion, "chlorine exact");
    }

    // ---------------- 4 and 5: ammonia, caustic ----------------

    @Test void ammoniaOverTheAcidTwoToOne() {
        var node = vessel(water(1, .00274, .00548));
        var result = solved(node);
        var after = only(SoluteExchange.exchange(graph(node), MODEL, NOOP));
        double total = node.inventory().moles()[ammonia], ammonium = ions(after, "ammonium", water);
        double f = SoluteExchange.fugacityPerMole(MODEL, node.state(), ammonia);
        var base = MODEL.tagModel().speciation().entries().stream().filter(e -> e.compound() == ammonia).findFirst().orElseThrow().law();
        // At ammonium = the free ammonia (b = 1): h = 1 / (K W F). The plan's 9.24 is at the record's stand-in solubility of
        // 59.8 mol/(kg atm); the package's ammonia/water pair dissolves 1.43 times more (85 mol/(kg atm)), so 0.155 lower.
        double expected = Math.log10(base.constant(298.15) * 1 * f / Speciation.ATMOSPHERE * (total - ammonium) / ammonium);
        System.out.printf(Locale.ROOT, "WP4B2_AMMONIA pH %.3f (the law at the model's F %.3f; plan 9.24 at the stand-in), ammonium %.4f of the ammonia, F %.4e Pa/mol (stand-in %.4e), solubility %.1f mol/(kg atm)%n",
                result.pH(), expected, ammonium / total, f, Speciation.ATMOSPHERE / 59.8, Speciation.ATMOSPHERE / f);
        assertEquals(.5, ammonium / total, .005, "ammonium half the ammonia");
        assertEquals(total, ammonium + after.inventory().moles()[ammonia], 1e-12 * total, "nitrogen exact");
        assertEquals(expected, result.pH(), .02, "pH: the law at the model's F");
        assertEquals(9.24 - Math.log10(Speciation.ATMOSPHERE / 59.8 / f), result.pH(), .02, "the plan's 9.24 moved by the pair's solubility");
    }

    @Test void causticEqualToTheAcid() {
        double kgWater = 1, acidMol = .00274;
        var node = vessel(water(kgWater, acidMol, 0), "caustic", water, acidMol * .039997);
        var result = solved(node);
        var after = only(SoluteExchange.exchange(graph(node), MODEL, NOOP));
        System.out.printf(Locale.ROOT, "WP4B2_CAUSTIC pH %.3f (plan 7.00), molecular %.3e mol%n", result.pH(), after.inventory().moles()[acid]);
        assertEquals(7.00, result.pH(), .02, "pH");
        assertTrue(after.inventory().moles()[acid] <= SoluteExchange.THRESHOLD * acidMol, "the compound 0 within the threshold");
        assertEquals(acidMol * .039997, after.inventory().tags().get(tag("caustic"), water), 0, "the caustic is the at-once records'");
    }

    // ---------------- 6 and 7: no volatile, an island of today ----------------

    @Test void aModelWithoutTheVolatileKeepsEveryBit() {
        var model = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc05"));
        assertNull(model.tagModel().speciation(), "no acid or base listed: no plan");
        var state = drum(model, 313.15, 2e5, .3, .2, 0);
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        var mt = model.tagModel(); int t = -1;
        for (int k = 0; k < mt.tagCount(); k++) if (mt.tags().get(k).id().equals("acid_chloride")) t = k;
        var kg = mt.defaults(plain.inventory().moles()).kg(); kg[t][mt.water()] = 1e-3;
        var node = new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(TagSet.of(kg, mt.carrierCount())));
        var g = graph(node);
        var r = SoluteExchange.exchange(g, model, NOOP);
        assertSame(g, r.graph()); assertFalse(r.converted()); assertTrue(r.boundaries().isEmpty());
    }

    /** WP4c fix-up: nothing is pending on an island without tags, nor on a wet drum whose ions sit on its water. */
    @Test void nothingIsPendingWithoutTagsOrWithTheIonsOnTheWater() {
        var plain = graph(vessel(drum(MODEL, 313.15, 2e5, .3, .2, 1e-4)));
        assertTrue(SoluteExchange.pending(plain, MODEL).none(), "a stock without tags (its defaults hold no account)");
        var today = graph(new PassiveNetwork.Reservoir(1, 0, drum(TODAY, 313.15, 2e5, .3, .2, 0)));
        assertTrue(SoluteExchange.pending(today, TODAY).none(), "an island without either plan");
        var exchanged = SoluteExchange.exchange(plain, MODEL, NOOP).graph();
        assertTrue(ionsEverywhere(only(new InventoryEquilibrium.Refreshed(exchanged, List.of(), true)), "acid_chloride") > 0);
        assertTrue(SoluteExchange.pending(exchanged, MODEL).none(), "a wet drum with its ions on the water");
        var onCut = graph(vessel(drum(MODEL, 313.15, 2e5, .3, .2, 0), "acid_chloride", oil, 1e-6));
        assertEquals(List.of(1L), SoluteExchange.pending(onCut, MODEL).speciation(), "an account on a cut of a wet drum is pending");
    }

    @Test void anIslandOfTodayHasNoPlan() {
        assertNull(TODAY.tagModel().speciation());
        var g = graph(new PassiveNetwork.Reservoir(1, 0, drum(TODAY, 313.15, 2e5, .3, .2, 0)));
        countFromHere();
        var r = SoluteExchange.exchange(g, TODAY, NOOP);
        assertSame(g, r.graph()); assertFalse(r.converted());
        System.out.printf(Locale.ROOT, "WP4B2_TODAY counters speciations %d exchanges %d%n", SolverDiagnostics.speciations.sum(), SolverDiagnostics.speciationExchanges.sum());
        assertEquals(0, SolverDiagnostics.speciations.sum());
    }

    // ---------------- 9 to 11: accounts with a sign (WP4d-1) ----------------

    private static final double CHLORINE = .035453;
    /** Chlorine of {@code node}, mol: the compound and the account on every carrier. */
    private double chlorine(PassiveNetwork.Reservoir node) { return node.inventory().moles()[acid] + ionsEverywhere(node, "acid_chloride"); }
    /** {@code state}'s moles with the compound set to {@code mol}, at its temperature and pressure. */
    private FluidThermodynamics.State withAcid(FluidThermodynamics.State state, double mol) {
        var n = new PassiveNetwork.Reservoir(1, 0, state).inventory().moles(); n[acid] = mol;
        return MODEL.flashTP(state.temperature(), state.pressure(), n, NOOP);
    }

    @Test void aWetDrumSettlesADebtSmallerThanItsCompoundAndSplitsTheRest() {
        double compound = 1e-3, debt = 4e-4;
        var node = vessel(withAcid(drum(MODEL, 313.15, 2e5, .3, .2, 0), compound), "acid_chloride", oil, -debt * CHLORINE);
        var r = SoluteExchange.exchange(graph(node), MODEL, NOOP);
        assertTrue(r.converted());
        var after = only(r); double molecular = after.inventory().moles()[acid], ion = ions(after, "acid_chloride", water);
        System.out.printf(Locale.ROOT, "WP4D1_SETTLE wet drum: compound %.6e mol, debt %.6e mol: molecular %.6e, ions on water %.6e, chlorine %.12e -> %.12e%n",
                compound, debt, molecular, ion, chlorine(node), chlorine(after));
        assertEquals(compound - debt, molecular + ion, 1e-12 * compound, "the total 6e-4 mol, split by the law");
        assertTrue(ion > 0 && molecular < 1e-3 * ion, "a strong acid: nearly all ions");
        assertEquals(chlorine(node), chlorine(after), 1e-12 * compound, "chlorine exact");
        assertEquals(0, ionsEverywhere(after, "acid_chloride") - ion, 0, "the debt gone from the cut");
    }

    @Test void aDebtLargerThanTheCompoundWaitsOnTheWater() {
        double compound = 1e-3, debt = 2e-3;
        var drum = drum(MODEL, 313.15, 2e5, .3, .2, 0);
        var node = vessel(withAcid(drum, compound), "acid_chloride", oil, -debt * CHLORINE);
        countFromHere();
        var r = SoluteExchange.exchange(graph(node), MODEL, NOOP);
        var after = only(r);
        System.out.printf(Locale.ROOT, "WP4D1_WAITS first start: compound %.6e, account on water %.6e mol, elsewhere %.6e, speciations %d%n",
                after.inventory().moles()[acid], ions(after, "acid_chloride", water), ionsEverywhere(after, "acid_chloride") - ions(after, "acid_chloride", water), SolverDiagnostics.speciations.sum());
        assertEquals(0, after.inventory().moles()[acid], "the compound 0");
        assertEquals(compound - debt, ions(after, "acid_chloride", water), 1e-12 * debt, "the account -1e-3 mol on the water");
        assertEquals(0, ionsEverywhere(after, "acid_chloride") - ions(after, "acid_chloride", water), 1e-18, "nothing elsewhere");
        assertEquals(chlorine(node), chlorine(after), 1e-12 * debt, "chlorine exact");
        // A second start with 5e-4 mol more of the compound arrived.
        var arrived = new PassiveNetwork.Reservoir(1, 0, withAcid(after.state(), 5e-4));
        var again = new PassiveNetwork.Reservoir(1, 0, arrived.state(), PassiveNetwork.NodeKind.RESERVOIR, arrived.inventory().withTags(after.inventory().tags()));
        var second = only(SoluteExchange.exchange(graph(again), MODEL, NOOP));
        assertEquals(0, second.inventory().moles()[acid], "the compound 0 again");
        assertEquals(compound - debt + 5e-4, ions(second, "acid_chloride", water), 1e-12 * debt, "the account -5e-4 mol");
        assertEquals(chlorine(again), chlorine(second), 1e-12 * debt);
    }

    @Test void aDryVesselsDebtSmallerThanItsCompoundLowersTheCompound() {
        double compound = 1e-3, debt = 4e-4;
        var node = vessel(withAcid(drum(MODEL, 450, 2e5, 0, .2, 0), compound), "acid_chloride", oil, -debt * CHLORINE);
        assertEquals(0, SoluteExchange.freeWater(MODEL, node.state()));
        var after = only(SoluteExchange.exchange(graph(node), MODEL, NOOP));
        assertEquals(compound - debt, after.inventory().moles()[acid], 1e-15, "the compound falls by the debt");
        for (int c = 0; c < mw.length; c++) assertEquals(0, after.inventory().tags().get(tag("acid_chloride"), c), "carrier " + c);
        assertEquals(chlorine(node), chlorine(after), 1e-12 * compound);
    }

    // ---------------- 8: energy ----------------

    @Test void theBoundarysEnergyIsTheVesselsChange() {
        var node = vessel(drum(MODEL, 313.15, 2e5, .3, .2, 1e-4));
        var r = SoluteExchange.exchange(graph(node), MODEL, NOOP);
        var after = only(r); var b = r.boundaries().getFirst();
        System.out.printf(Locale.ROOT, "WP4B2_ENERGY dU %.6e J over %.3e mol ionised%n", b.totalEnergyJoule(), -b.moles()[acid]);
        assertEquals(after.inventory().internalEnergy() - node.inventory().internalEnergy(), b.totalEnergyJoule(), 1e-9 * Math.abs(node.inventory().internalEnergy()));
        assertTrue(b.totalEnergyJoule() != 0);
        assertEquals(node.state().temperature(), after.state().temperature());
        assertEquals(node.state().pressure(), after.state().pressure());
        for (int c = 0; c < mw.length; c++) if (c != acid) assertEquals(0, b.moles()[c], "only the acid moves");
    }
}
