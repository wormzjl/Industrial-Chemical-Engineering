package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A vessel settles a compound's account (batch 2026-11-16-solute-reaction-system, WPK-2): at an interval's start the
 * account {@code a} (its tag's kg over every carrier over its molar mass) joins the compound {@code n}: at or above 0 the
 * compound becomes {@code n + a} and the account 0; below 0 the compound becomes 0 and the account keeps the debt. The
 * settlement changes no energy: the inventory keeps its internal energy and the vessel is closed again at its volume and
 * energy. One {@code SOLUTE} transfer with 0 J; a second pass books nothing.
 */
class AccountExchangeTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery")
            .on(List.of("Oxygen", "CarbonMonoxide", "CarbonDioxide", "Hydrogen", "Methane"));
    private final int o2 = MODEL.components().indexOf("Oxygen"), co = MODEL.components().indexOf("CarbonMonoxide"),
            co2 = MODEL.components().indexOf("CarbonDioxide"), h2 = MODEL.components().indexOf("Hydrogen"),
            ch4 = MODEL.components().indexOf("Methane"), water = MODEL.componentCount() - 1;
    private final double[] mw = MODEL.molecularWeights();
    private static final double T = 873.15, P = 3e5, V = 10;

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }
    private static void countFromHere() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; }

    private static int tag(FluidThermodynamics model, String id) {
        var tags = model.tagModel();
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    private int tag(String id) { return tag(MODEL, id); }
    private double molar(String id) { return MODEL.tagModel().tags().get(tag(id)).molarMass(); }

    /** 10 m3 of steam at 3 bar and 873.15 K holding {@code extra} moles of the other compounds (the steam the rest). */
    private double[] steam(double[] extra) {
        double total = P * V / (FluidThermodynamics.R * T);
        var n = extra.clone();
        double sum = 0;
        for (double v : extra) sum += v;
        n[water] = total - sum;
        return n;
    }
    /** A rigid vessel of {@code moles} at 873.15 K and 3 bar holding the tags {@code kg} (on the model's axis, debts allowed). */
    private static PassiveNetwork.Reservoir rigid(FluidThermodynamics model, double[] moles, double[][] kg) {
        var state = model.flashTP(T, P, moles, NOOP);
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        var inventory = plain.inventory().withRigid(true).withTags(model.tagModel().set(kg));
        return new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, inventory);
    }
    private PassiveNetwork.Reservoir rigid(double[] moles, double[][] kg) { return rigid(MODEL, moles, kg); }
    private static double[][] none(FluidThermodynamics model) { return new double[model.tagModel().tagCount()][model.componentCount()]; }
    private static PassiveNetwork graph(PassiveNetwork.Reservoir node) { return new PassiveNetwork(List.of(node), List.of()); }
    private double mass(PassiveNetwork.Reservoir node) {
        var n = node.inventory().moles(); double m = 0;
        for (int c = 0; c < n.length; c++) m += n[c] * mw[c];
        return m;
    }
    /** Compound {@code k}'s moles plus its account's (tag {@code id}) kg over its molar mass. */
    private double total(PassiveNetwork.Reservoir node, int k, String id) {
        return node.inventory().moles()[k] + node.inventory().tags().total(tag(id)) / molar(id);
    }
    private static ConservativeTransport.BoundaryTransfer solute(InventoryEquilibrium.Refreshed r) {
        var all = r.boundaries().stream().filter(b -> b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE).toList();
        assertEquals(1, all.size(), "one SOLUTE transfer");
        return all.getFirst();
    }

    // 1. A rigid vessel of steam with 4 mol of oxygen: its oxygen account owes 1 mol, its carbon dioxide account gives 1 mol.
    @Test void aRigidSteamVesselSettlesItsTwoAccountsAtItsEnergy() {
        assertEquals(mw[o2], molar("oxygen_account"), 0, "the tag's molar mass is the compound's dataset's");
        assertEquals(mw[co2], molar("carbon_dioxide_account"), 0);
        var n = new double[mw.length]; n[o2] = 4;
        var kg = none(MODEL); kg[tag("oxygen_account")][water] = -molar("oxygen_account"); kg[tag("carbon_dioxide_account")][water] = molar("carbon_dioxide_account");
        var start = rigid(steam(n), kg);
        assertTrue(MODEL.tagModel().accountAt(tag("oxygen_account")) && MODEL.tagModel().accountAt(tag("carbon_dioxide_account")), "two accounts");
        assertEquals(List.of(1L), SoluteExchange.pending(graph(start), MODEL).speciation(), "its account part is pending");
        double u = start.inventory().internalEnergy(), m = mass(start);
        countFromHere();
        var r = SoluteExchange.exchange(graph(start), MODEL, NOOP);
        long flashes = SolverDiagnostics.flashCalls.sum(), exchanges = SolverDiagnostics.accountExchanges.sum();
        SolverDiagnostics.ENABLED = false;
        assertTrue(r.converted());
        assertEquals(1, exchanges, "one vessel settled");
        var after = r.graph().reservoirs().getFirst();
        var moles = after.inventory().moles();
        assertEquals(3, moles[o2], 0, "oxygen: 4 - 1");
        assertEquals(1, moles[co2], 0, "carbon dioxide: 0 + 1");
        assertEquals(0, after.inventory().tags().total(tag("oxygen_account")), "the oxygen account settled");
        assertEquals(0, after.inventory().tags().total(tag("carbon_dioxide_account")), "the carbon dioxide account settled");
        assertEquals(mw[co2] - mw[o2], mass(after) - m, 1e-12 * m, "the fluid gains the accounts' mass");
        assertEquals(u, after.inventory().internalEnergy(), 0, "the inventory keeps its internal energy");
        assertEquals(u, after.state().internalEnergy(), 1e-9 * Math.abs(u), "the vessel closed at it");
        assertEquals(start.state().volume(), after.state().volume(), 1e-9 * V, "a rigid vessel keeps its volume");
        var b = solute(r);
        assertEquals(0, b.totalEnergyJoule(), "no energy crosses");
        assertTrue(b.solids().empty());
        assertEquals(-1, b.moles()[o2], 0); assertEquals(1, b.moles()[co2], 0);
        for (int c = 0; c < mw.length; c++) if (c != o2 && c != co2) assertEquals(0, b.moles()[c], "compound " + c);
        System.out.printf(Locale.ROOT, "WPK2_RIGID %.4f mol, U %.6e J; after: %.6f K (%+.6f K), %.2f Pa (%+.2f Pa), mass %+.9e kg; %d flash calls; accounts %.9e and %.9e kg%n",
                start.inventory().moles()[water] + 4, u, after.state().temperature(), after.state().temperature() - T, after.state().pressure(), after.state().pressure() - P,
                mass(after) - m, flashes, -molar("oxygen_account"), molar("carbon_dioxide_account"));
        assertTrue(after.state().temperature() < T, "the vessel is colder at the same energy");
        // The whole interval: the tag pass ends the accounts where the exchange set them.
        var result = new PassiveIntervalSolver(MODEL).solve(graph(start), 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        var end = result.graph().reservoirs().getFirst();
        assertEquals(3, end.inventory().moles()[o2], 1e-12); assertEquals(1, end.inventory().moles()[co2], 1e-12);
        assertEquals(0, end.inventory().tags().total(tag("oxygen_account"))); assertEquals(0, end.inventory().tags().total(tag("carbon_dioxide_account")));
        assertTrue(SoluteExchange.pending(result.graph(), MODEL).none(), "nothing left pending");
    }

    // 2. A debt larger than the compound: 6 mol owed against 4 held, then 3 mol of oxygen added.
    @Test void aDebtLargerThanTheCompoundStaysTheAccountsUntilTheCompoundComes() {
        double mo = molar("oxygen_account");
        var n = new double[mw.length]; n[o2] = 4;
        var kg = none(MODEL); kg[tag("oxygen_account")][water] = -6 * mo;
        var first = rigid(steam(n), kg);
        assertEquals(-2, total(first, o2, "oxygen_account"), 1e-12);
        var r1 = SoluteExchange.exchange(graph(first), MODEL, NOOP);
        var a1 = r1.graph().reservoirs().getFirst();
        assertEquals(0, a1.inventory().moles()[o2], "the compound is spent");
        assertEquals(-2 * mo, a1.inventory().tags().total(tag("oxygen_account")), 1e-15, "the account keeps the debt");
        assertEquals(-2, total(a1, o2, "oxygen_account"), 1e-12, "start 1: the total is exact");
        assertEquals(-4, solute(r1).moles()[o2], 0);
        // Start 2: a debt with no compound settles nothing.
        assertTrue(SoluteExchange.pending(r1.graph(), MODEL).none());
        var r2 = SoluteExchange.exchange(r1.graph(), MODEL, NOOP);
        assertFalse(r2.converted(), "start 2: nothing to settle");
        assertEquals(-2, total(r2.graph().reservoirs().getFirst(), o2, "oxygen_account"), 1e-12, "start 2: the total is exact");
        // 3 mol of oxygen come in: start 3 settles the debt and leaves 1 mol.
        var moles = a1.inventory().moles(); moles[o2] += 3;
        var fed = rigid(moles, a1.inventory().tags().kg());
        assertEquals(1, total(fed, o2, "oxygen_account"), 1e-12);
        var r3 = SoluteExchange.exchange(graph(fed), MODEL, NOOP);
        var a3 = r3.graph().reservoirs().getFirst();
        assertEquals(1, a3.inventory().moles()[o2], 1e-12, "start 3: 3 - 2");
        assertEquals(0, a3.inventory().tags().total(tag("oxygen_account")));
        assertEquals(1, total(a3, o2, "oxygen_account"), 1e-12, "start 3: the total is exact");
        System.out.printf(Locale.ROOT, "WPK2_DEBT totals -2 -> %.15f, %.15f; fed %.15f -> %.15f; account after start 1 %.15e kg (-2 mol %.15e)%n",
                total(a1, o2, "oxygen_account"), total(r2.graph().reservoirs().getFirst(), o2, "oxygen_account"), total(fed, o2, "oxygen_account"), total(a3, o2, "oxygen_account"),
                a1.inventory().tags().total(tag("oxygen_account")), -2 * mo);
    }

    // 3. A vessel already settled books nothing on the next pass.
    @Test void theSecondPassBooksNothing() {
        var n = new double[mw.length]; n[o2] = 4;
        var kg = none(MODEL); kg[tag("oxygen_account")][water] = -molar("oxygen_account");
        var settled = SoluteExchange.exchange(graph(rigid(steam(n), kg)), MODEL, NOOP).graph();
        countFromHere();
        var again = SoluteExchange.exchange(settled, MODEL, NOOP);
        assertFalse(again.converted());
        assertEquals(0, SolverDiagnostics.accountExchanges.sum());
        assertEquals(0, SolverDiagnostics.flashCalls.sum());
        assertTrue(SoluteExchange.pending(settled, MODEL).none());
    }

    // An account below its compound's roundoff (the drum island's vessel of 2026-11-23: 1e-22 mol of an account on 1.8e-4 mol
    // of its compound) settles nothing: no transfer, which would move no compound, and the account kept. On a vessel
    // without the compound the same account settles.
    @Test void anAccountBelowItsCompoundsRoundoffStaysAnAccount() {
        double held = 1.7521433885571563e-4, account = 3.1837402013731427e-24;
        assertEquals(held, held + account / molar("methane_account"), 0, "the case: the sum is the compound's amount");
        var n = new double[mw.length]; n[ch4] = held;
        var kg = none(MODEL); kg[tag("methane_account")][water] = account;
        var graph = graph(rigid(steam(n), kg));
        assertTrue(SoluteExchange.pending(graph, MODEL).none(), "nothing pending");
        countFromHere();
        var r = SoluteExchange.exchange(graph, MODEL, NOOP);
        assertSame(graph, r.graph(), "no exchange");
        assertTrue(r.boundaries().isEmpty(), "no transfer that moves nothing");
        assertEquals(0, SolverDiagnostics.accountExchanges.sum());
        assertEquals(account, r.graph().reservoirs().getFirst().inventory().tags().total(tag("methane_account")), 0, "the account stays");
        SolverDiagnostics.ENABLED = false;
        var settled = SoluteExchange.exchange(graph(rigid(steam(new double[mw.length]), kg)), MODEL, NOOP);
        assertEquals(account / molar("methane_account"), solute(settled).moles()[ch4], 0, "without the compound it becomes it");
        assertEquals(0, settled.graph().reservoirs().getFirst().inventory().tags().total(tag("methane_account")), 0);
    }

    // 4. All six accounts at once: each compound exact, and carbon, hydrogen and oxygen exact over compounds and accounts.
    @Test void allSixAccountsSettleAtOnceAndTheElementsClose() {
        var n = new double[mw.length]; n[o2] = 4; n[co] = 2; n[co2] = 1; n[h2] = 3; n[ch4] = 2;
        String[] ids = {"oxygen_account", "carbon_monoxide_account", "carbon_dioxide_account", "hydrogen_account", "methane_account", "water_account"};
        int[] compounds = {o2, co, co2, h2, ch4, water};
        double[] owed = {-1.5, -.5, 2, -1, .25, .75};
        var kg = none(MODEL);
        for (int i = 0; i < ids.length; i++) kg[tag(ids[i])][water] = owed[i] * molar(ids[i]);
        var start = rigid(steam(n), kg);
        var before = elements(start);
        var r = SoluteExchange.exchange(graph(start), MODEL, NOOP);
        var after = r.graph().reservoirs().getFirst();
        for (int i = 0; i < ids.length; i++) {
            double expected = start.inventory().moles()[compounds[i]] + owed[i];
            assertEquals(expected, after.inventory().moles()[compounds[i]], 1e-12 * Math.max(1, expected), ids[i]);
            assertEquals(0, after.inventory().tags().total(tag(ids[i])), ids[i]);
        }
        var now = elements(after);
        String[] names = {"C", "H", "O"};
        for (int e = 0; e < 3; e++) assertEquals(before[e], now[e], 1e-12 * before[e], names[e]);
        assertEquals(start.inventory().internalEnergy(), after.inventory().internalEnergy(), 0);
        System.out.printf(Locale.ROOT, "WPK2_SIX C %.15e -> %.15e, H %.15e -> %.15e, O %.15e -> %.15e mol; %.6f K%n", before[0], now[0], before[1], now[1], before[2], now[2], after.state().temperature());
    }
    /** Carbon, hydrogen and oxygen over the compounds and their accounts, mol. */
    private double[] elements(PassiveNetwork.Reservoir node) {
        double xo2 = total(node, o2, "oxygen_account"), xco = total(node, co, "carbon_monoxide_account"), xco2 = total(node, co2, "carbon_dioxide_account"),
                xh2 = total(node, h2, "hydrogen_account"), xch4 = total(node, ch4, "methane_account"), xh2o = total(node, water, "water_account");
        return new double[]{xco + xco2 + xch4, 2 * xh2 + 4 * xch4 + 2 * xh2o, 2 * xo2 + xco + 2 * xco2 + xh2o};
    }

    // 5. Water's account settles into the water component, the last index, which is also the water carrier.
    @Test void watersAccountSettlesIntoTheWaterComponent() {
        double mh = molar("water_account");
        assertEquals(mw[water], mh, 0);
        var plan = MODEL.tagModel().accountPlan();
        assertEquals(water, plan.entries().stream().filter(e -> e.tag() == tag("water_account")).findFirst().orElseThrow().compound(), "the last index");
        var n = new double[mw.length]; n[o2] = 1;
        var moles = steam(n);
        var kg = none(MODEL); kg[tag("water_account")][water] = 2 * mh;
        var r = SoluteExchange.exchange(graph(rigid(moles, kg)), MODEL, NOOP);
        var after = r.graph().reservoirs().getFirst();
        assertEquals(moles[water] + 2, after.inventory().moles()[water], 1e-12 * moles[water], "the water gains 2 mol");
        assertEquals(0, after.inventory().tags().total(tag("water_account")));
        assertEquals(2, solute(r).moles()[water], 1e-12 * moles[water]);
        // A debt of 1 mol, on the water carrier it settles into.
        var debt = after.inventory().tags().kg(); debt[tag("water_account")][water] = -mh;
        var owed = rigid(after.inventory().moles(), debt);
        var r2 = SoluteExchange.exchange(graph(owed), MODEL, NOOP);
        var a2 = r2.graph().reservoirs().getFirst();
        assertEquals(moles[water] + 1, a2.inventory().moles()[water], 1e-12 * moles[water], "the water gives 1 mol back");
        assertEquals(0, a2.inventory().tags().total(tag("water_account")));
        System.out.printf(Locale.ROOT, "WPK2_WATER %.9f mol -> %.9f -> %.9f mol%n", moles[water], after.inventory().moles()[water], a2.inventory().moles()[water]);
    }

    // 6. A model that does not list the compound: its record does nothing there and the account stays.
    @Test void aModelWithoutTheCompoundKeepsItsAccount() {
        var narrow = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Oxygen"));
        var plan = narrow.tagModel().accountPlan();
        assertNotNull(plan);
        assertEquals(-1, plan.entries().stream().filter(e -> e.tag() == tag(narrow, "methane_account")).findFirst().orElseThrow().compound(), "methane is not listed");
        double[] n = new double[narrow.componentCount()]; int w = narrow.componentCount() - 1;
        n[narrow.components().indexOf("Oxygen")] = 2; n[w] = P * V / (FluidThermodynamics.R * T) - 2;
        var kg = none(narrow); double held = narrow.tagModel().tags().get(tag(narrow, "methane_account")).molarMass();
        kg[tag(narrow, "methane_account")][w] = held;
        var start = rigid(narrow, n, kg);
        assertTrue(SoluteExchange.pending(graph(start), narrow).none());
        var r = SoluteExchange.exchange(graph(start), narrow, NOOP);
        assertFalse(r.converted(), "nothing settles");
        assertEquals(held, r.graph().reservoirs().getFirst().inventory().tags().total(tag(narrow, "methane_account")), 0, "the account stays");
    }
    // WPK-2b. 3: a vessel of dry air holding an oxygen debt of -0.010 kg on its oxygen and nitrogen settles it.
    private static final FluidThermodynamics AIR = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "Oxygen"));
    @Test void aDryAirVesselSettlesTheDebtItsGasesCarry() {
        var names = AIR.components(); int ao2 = names.indexOf("Oxygen"), an2 = names.indexOf("Nitrogen"), t = tag(AIR, "oxygen_account");
        var w = AIR.molecularWeights();
        var n = new double[AIR.componentCount()]; double total = 1e5 * V / (FluidThermodynamics.R * 300);
        n[ao2] = .21 * total; n[an2] = .79 * total;
        double mo = n[ao2] * w[ao2], mn = n[an2] * w[an2];
        var kg = none(AIR); kg[t][ao2] = -.010 * mo / (mo + mn); kg[t][an2] = -.010 * mn / (mo + mn);
        var state = AIR.flashTP(300, 1e5, n, NOOP);
        var plain = new PassiveNetwork.Reservoir(1, 0, state);
        var start = new PassiveNetwork.Reservoir(1, 0, state, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withRigid(true).withTags(AIR.tagModel().set(kg)));
        assertEquals(List.of(1L), SoluteExchange.pending(graph(start), AIR).speciation());
        var r = SoluteExchange.exchange(graph(start), AIR, NOOP);
        var after = r.graph().reservoirs().getFirst();
        double fell = n[ao2] - after.inventory().moles()[ao2], m = AIR.tagModel().tags().get(t).molarMass();
        System.out.printf(Locale.ROOT, "WPK2B_SETTLED oxygen %.9f -> %.9f mol: fell %.12e mol (0.010 kg / M = %.12e); %.6f K%n",
                n[ao2], after.inventory().moles()[ao2], fell, .010 / m, after.state().temperature());
        assertEquals(.010 / m, fell, 1e-12 * n[ao2], "oxygen falls by 0.010 kg over its molar mass");
        assertEquals(0, after.inventory().tags().total(t), "the account is settled");
        assertEquals(start.inventory().internalEnergy(), after.inventory().internalEnergy(), 0, "the energy is kept");
        assertEquals(0, solute(r).totalEnergyJoule());
    }

    // WPK-2b. 5: a vessel of steam and air holding the account on the water, the oxygen and the nitrogen settles the sum.
    @Test void anAccountOnTheWaterAndTwoGasesSettlesItsSum() {
        var model = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "Oxygen"));
        var names = model.components(); int ao2 = names.indexOf("Oxygen"), an2 = names.indexOf("Nitrogen"), w = model.componentCount() - 1, t = tag(model, "oxygen_account");
        double m = model.tagModel().tags().get(t).molarMass();
        var n = new double[model.componentCount()]; double total = P * V / (FluidThermodynamics.R * T);
        n[ao2] = 5; n[an2] = 20; n[w] = total - 25;
        var kg = none(model); kg[t][w] = -.5 * m; kg[t][ao2] = -.25 * m; kg[t][an2] = .125 * m;
        var start = rigid(model, n, kg);
        var r = SoluteExchange.exchange(graph(start), model, NOOP);
        var after = r.graph().reservoirs().getFirst();
        assertEquals(5 - .625, after.inventory().moles()[ao2], 1e-12 * 5, "oxygen settles the sum of the three rows, -0.625 mol");
        assertEquals(0, after.inventory().tags().total(t));
        for (int c = 0; c < model.componentCount(); c++) assertEquals(0, after.inventory().tags().get(t, c), "carrier " + c);
        assertEquals(n[w], after.inventory().moles()[w], 0, "the water carrier gives no water");
        assertEquals(start.inventory().internalEnergy(), after.inventory().internalEnergy(), 0);
    }
}
