package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A storage tank's table (batch 2026-12-25-amine-absorption): its contents at the atmosphere over them and their own internal energy, after the exchange
 * a network's vessel makes at an interval's start.
 */
final class StorageTableTest {
    private static final Runnable NOOP = () -> { };
    private static final String CO2 = "CarbonDioxide", H2S = "HydrogenSulfide", NH3 = "Ammonia", OIL = "Toluene";
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").on(List.of("Nitrogen", OIL, CO2, H2S, NH3));
    private static final TagModel TAGS = MODEL.tagModel();
    private static final int WATER = MODEL.componentCount() - 1;
    /** A tank 4 m across, full at 3 m, its floor at block 64. */
    private static final VesselGeometry TANK = VesselGeometry.round(VesselGeometry.Form.CYLINDER, 4, 3, 0, 0);
    private static final double FLOOR = 64, SURFACE = StorageTable.surface(FLOOR, TANK.height());

    private static int at(String id) {
        int k = MODEL.components().indexOf(id);
        assertTrue(k >= 0, id);
        return k;
    }

    private static double[] moles(Object... held) {
        double[] n = new double[WATER + 1];
        for (int i = 0; i < held.length; i += 2) n[held[i].equals("Water") ? WATER : at((String) held[i])] = ((Number) held[i + 1]).doubleValue();
        return n;
    }

    private static StorageTable.Table solve(double[] n, double energy, TagSet tags) {
        var job = new StorageTable.Job(n, energy, SolidInventory.EMPTY, tags, 298.15, FLOOR, TANK.height(), TANK);
        return assertInstanceOf(StorageTable.Table.class, StorageTable.solve(MODEL, job, NOOP));
    }

    /** Oil, water and a gas mixed at two temperatures stand at the energy they brought, each compound's shares sum to 1, and the phases' prices and volumes are the state's. */
    @Test void aMixStandsAtItsEnergy() {
        double[] cold = moles("Water", 4e5, "Nitrogen", 10), hot = moles(OIL, 2e4), all = new double[cold.length];
        for (int i = 0; i < all.length; i++) all[i] = cold[i] + hot[i];
        double energy = MODEL.flashTP(290, SURFACE, cold.clone(), NOOP).internalEnergy() + MODEL.flashTP(330, SURFACE, hot.clone(), NOOP).internalEnergy();
        var table = solve(all, energy, null);
        System.out.printf(Locale.ROOT, "STORAGE_TABLE mix T=%.4f K change=%s water below=%s%n", table.temperature(), table.change(), table.waterBelow());
        double made = table.change() == null ? 0 : table.change().energy();
        assertEquals(energy + made, table.state().internalEnergy(), 1e-9 * Math.abs(energy), "the contents' internal energy, and what their exchange added");
        assertEquals(SURFACE, table.pressure(), "at the atmosphere over them");
        assertTrue(table.temperature() > 290 && table.temperature() < 330, "between the two: " + table.temperature());
        assertTrue(table.waterBelow(), "the water lies under the oil");
        double h = 0, v = 0;
        for (int i = 0; i < all.length; i++) {
            double n = table.moles()[i], shares = 0;
            if (!(n > 0)) continue;
            for (int p = 0; p < 3; p++) {
                double share = table.phases().share()[p][i];
                shares += share;
                h += n * share * table.phases().enthalpy()[p][i];
                v += n * share * table.phases().volume()[p][i];
            }
            assertEquals(1, shares, 1e-9, "component " + i + "'s shares");
        }
        assertEquals(table.state().enthalpy(), h, 1e-9 * Math.abs(table.state().enthalpy()), "the prices close on the state's enthalpy");
        assertEquals(table.state().volume(), v, 1e-9 * table.state().volume(), "the volumes on its volume");
    }

    /** Ammonia and both acid gases in one water: each table's change is what the same vessel of a network makes of the same contents, down to rest, and the two waters read one pH. */
    @Test void sourWaterSettlesAsAVesselDoes() {
        double[] n = moles("Water", 5e5, "Nitrogen", 5, NH3, 900, H2S, 500, CO2, 150);
        var state = MODEL.flashTP(310, SURFACE, n.clone(), NOOP);
        var none = TAGS.set(new double[TAGS.tagCount()][n.length]);
        var held = new PassiveNetwork.Inventory(TANK.capacity(), n, state.internalEnergy(), SolidInventory.EMPTY, TANK.height(), true, TANK).withTags(none);
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, FLOOR, state, PassiveNetwork.NodeKind.RESERVOIR, held)), List.of());
        double[] moles = n;
        double energy = state.internalEnergy();
        var tags = none;
        StorageTable.Table table = null;
        int moved = 0;
        for (int start = 0; start < 8; start++) {
            var vessel = SoluteExchange.exchange(graph, MODEL, NOOP);
            table = solve(moles, energy, tags);
            // At the edge of what an exchange still moves the two may differ, for each flashes its own state: then it is a trace.
            if (!vessel.converted() || table.change() == null) {
                double most = 0;
                if (table.change() != null) for (double x : table.change().moles()) most = Math.max(most, Math.abs(x));
                if (vessel.converted()) {
                    double[] was = moles, now = vessel.graph().reservoirs().getFirst().inventory().moles();
                    for (int k = 0; k < now.length; k++) most = Math.max(most, Math.abs(now[k] - was[k]));
                }
                System.out.println("STORAGE_TABLE sour water, the last move of one alone: " + most + " mol");
                assertTrue(most < 1e-5, "start " + start + ": one moves " + most + " mol where the other rests");
                break;
            }
            moved++;
            graph = vessel.graph();
            var inventory = graph.reservoirs().getFirst().inventory();
            assertArrayEquals(inventory.moles(), table.moles(), 1e-6, "start " + start + ": the compounds, mol");
            assertEquals(inventory.internalEnergy() - energy, table.change().energy(), 1e-6 * (1 + Math.abs(table.change().energy())), "start " + start + ": the energy");
            var kg = tags.kg();
            for (int t = 0; t < kg.length; t++) for (int c = 0; c < kg[t].length; c++) kg[t][c] += table.change().tags()[t][c];
            var after = inventory.tags().kg();
            for (int t = 0; t < kg.length; t++) assertArrayEquals(after[t], kg[t], 1e-6, "start " + start + ": tag " + TAGS.tags().get(t).id() + ", kg");
            for (int c = 0; c < moles.length; c++) assertEquals(table.moles()[c], moles[c] + table.change().moles()[c], 1e-9 * (1 + moles[c]), "the change is after less before");
            moles = table.moles();
            energy += table.change().energy();
            tags = inventory.tags();
        }
        assertNotNull(table);
        System.out.printf(Locale.ROOT, "STORAGE_TABLE sour water rests after %d starts, pH %.3f, bisulfide %.3f kg%n", moved, table.pH(), tags.total(TAGS.indexOf("bisulfide")));
        assertTrue(moved > 0 && moved < 8, "it comes to rest: " + moved);
        assertTrue(tags.total(TAGS.indexOf("bisulfide")) > 0, "the sulfide is held as ions");
        assertTrue(table.pH() > 7 && table.pH() < 11, "an ammonia water: " + table.pH());
    }
}
