package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.Proposal;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A cooling tower's basin on a sheet (batch 2026-12-10-test-world-utilities, D7): a closed loop of cooling water through an
 * exchanger whose shell takes 50 kg/s of hot water from 360 to 320 K (about 8.4 MW) into its tubes. Two 10 m cells, 2 m fill:
 * 200 m² and 400 kg/s of reference water. The tower sets its makeup feed so its basin sends on its circulation, and the loop
 * closes from an empty tear; mass and energy close on the sheet's boundary.
 */
final class CoolingTowerBasinTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final List<String> AXIS = MODEL.components();
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
    });
    private static final String TOWER = "{\"cell_width\": 10, \"fill_depth\": 2, \"columns\": 2, \"rows\": 1, \"temperature\": 298.15";

    private static Flowsheet.Feed water(double kgPerSecond, double temperature, double pressure) {
        return new Flowsheet.Feed(temperature, pressure, Map.of("Water", kgPerSecond / THERMO.waterMass()), List.of());
    }

    private static Params params(String json) {
        return new Params(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
    }

    /** The loop, the tower's door closed by {@code more} (its circulation, or nothing). */
    private static Flowsheet loop(String more) {
        var units = List.of(new Flowsheet.Unit("CT", CoolingTowerUnit.INDUCED, "CT-101", 0, 0, params(TOWER + more + "}")),
                new Flowsheet.Unit("E", "exchanger", "E-101", 0, 0, params("{\"target\":\"outlet\",\"side\":\"shell\",\"temperature\":320}")));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("cold", "cold", new Flowsheet.End("CT", "out"), new Flowsheet.End("E", "tube_a"), null));
        streams.add(new Flowsheet.Stream("warm", "warm", new Flowsheet.End("E", "tube_b"), new Flowsheet.End("CT", "in"), null));
        streams.add(new Flowsheet.Stream("MAKEUP", "MAKEUP", null, new Flowsheet.End("CT", CoolingTowerUnit.MAKEUP_IN), water(1, 298.15, 4e5)));
        streams.add(new Flowsheet.Stream("BLOWDOWN", "BLOWDOWN", new Flowsheet.End("CT", CoolingTowerUnit.BLOWDOWN_OUT), null, null));
        streams.add(new Flowsheet.Stream("HOT", "HOT", null, new Flowsheet.End("E", "shell_a"), water(50, 360, 3e5)));
        streams.add(new Flowsheet.Stream("HOT OUT", "HOT OUT", new Flowsheet.End("E", "shell_b"), null, null));
        return new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT).with(SizingFacts.NONE.with(DesignBasis.DEFAULT));
    }

    private static FlowsheetRun run(Flowsheet sheet) {
        var run = FlowsheetRuns.run(sheet, CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    /** What 50 kg/s of water gives up from 360 to 320 K at 3 bar, W: the heat the loop carries to the tower. */
    private static double duty() {
        double kg = 50 / THERMO.waterMass();
        return THERMO.atTemperature(360, 3e5, THERMO.waterAlone(kg), SolidInventory.EMPTY).enthalpy() - THERMO.atTemperature(320, 3e5, THERMO.waterAlone(kg), SolidInventory.EMPTY).enthalpy();
    }

    /**
     * The loop fills from an empty tear: the first pass sends the whole circulation out of the makeup, the next the evaporation
     * and the blowdown alone. It closes in a few passes; the basin sends on its 200 kg/s; the makeup is the evaporation and the
     * blowdown; the blowdown leaves at the treatment's rate; mass and energy close on the boundary.
     */
    @Test void aClosedLoopFillsFromAnEmptyTearAndCarriesItsCirculation() {
        var run = run(loop(", \"flow\": 200"));
        assertEquals(1, run.loops().size(), () -> "loops " + run.loops());
        var loop = run.loops().getFirst();
        assertTrue(loop.closed(), () -> "loop " + loop);
        assertTrue(loop.passes() <= 8, () -> "loop " + loop);
        assertEquals(200, run.streams().get("cold").mass(), 200 * 1e-6, "the circulation");
        var r = run.reports().get("CT").readings();
        double makeup = run.streams().get("MAKEUP").mass(), blowdown = run.streams().get("BLOWDOWN").mass();
        assertTrue(r.get(CoolingTowerUnit.EVAPORATION) > 0);
        assertEquals(r.get(CoolingTowerUnit.BLOWDOWN), blowdown, 1e-9 * makeup, "the blowdown at the treatment's rate");
        assertEquals(makeup, r.get(CoolingTowerUnit.MAKEUP), 1e-12, "the makeup reading is what the basin took");
        // The loop holds its water: the makeup replaces the evaporation and the blowdown, to the loop's closing tolerance.
        assertEquals(r.get(CoolingTowerUnit.EVAPORATION) + blowdown, makeup, 200 * FlowsheetSolver.Settings.DEFAULT.flowTolerance());
        assertEquals(0, run.massGap(), FlowsheetSolver.Settings.DEFAULT.flowTolerance() * (run.massIn() + 200), "mass on the boundary");
        assertEquals(0, run.heatGap(), 1e-3 * duty(), "energy on the boundary");
        assertTrue(run.reports().get("CT/makeup utility").notes().stream().anyMatch(n -> n.key().equals("flow.set_by")), "the tower sets its makeup");
    }

    /** A door that states no circulation sends on the tower's reference water: 2 kg/s per m² of fill, 400 kg/s. */
    @Test void withoutAFlowTheBasinSendsOnItsReferenceWater() {
        var run = run(loop(""));
        double reference = CoolingTower.induced(10, 2, 2, 1).referenceWater();
        assertEquals(400, reference, 1e-9);
        assertEquals(reference, run.streams().get("cold").mass(), reference * 1e-6);
    }

    /**
     * Size all sets the circulation from the heat the tower took, at the cooling water's 10 K range, before it sizes anything:
     * about 8.4 MW over 41.8 kJ/kg, near 200 kg/s; the sheet runs on it, and the water comes back about 10 K warmer.
     */
    @Test void sizeAllSetsTheCirculationAtTheCoolingWatersRange() {
        var sheet = loop("");
        var run = run(sheet);
        var all = MaterialRuntime.with(CATALOG, NETWORK, () -> Proposal.sizeAll(sheet, run, THERMO, FlowsheetSolver.Progress.NONE));
        assertEquals(FlowsheetRun.Status.STEADY, all.run().status(), () -> "log " + all.run().log());
        double flow = all.sheet().units().getFirst().params().number(CoolingTowerUnit.FLOW, Double.NaN);
        double cold = run.reports().get("CT").readings().get(CoolingTowerUnit.OUTLET_TEMPERATURE);
        double kg = 1 / THERMO.waterMass();
        double range = THERMO.atTemperature(cold + 10, CoolingTower.PRESSURE, THERMO.waterAlone(kg), SolidInventory.EMPTY).enthalpy()
                - THERMO.atTemperature(cold, CoolingTower.PRESSURE, THERMO.waterAlone(kg), SolidInventory.EMPTY).enthalpy();
        assertEquals(Math.abs(run.reports().get("CT").readings().get(CoolingTowerUnit.DUTY)) / range, flow, 1e-9 * flow, "the circulation Size all set");
        assertEquals(duty() / range, flow, .05 * flow, "near the exchanger's duty over the range");
        assertEquals(flow, all.run().streams().get("cold").mass(), flow * 1e-6, "the sheet runs on it");
        assertEquals(10, all.run().streams().get("warm").temperature() - all.run().streams().get("cold").temperature(), 1, "the water comes back about 10 K warmer");
    }

    /** With neither basin port wired the tower has one calculation, as before D7: no makeup, no blowdown stream, the loss to the air alone. */
    @Test void aTowerWithoutItsBasinPortsRunsAsBefore() {
        var units = List.of(new Flowsheet.Unit("CT", CoolingTowerUnit.INDUCED, "CT-101", 0, 0, params(TOWER + "}")));
        var streams = new ArrayList<Flowsheet.Stream>();
        streams.add(new Flowsheet.Stream("in", "in", null, new Flowsheet.End("CT", "in"), water(300, 308.15, 1.5e5)));
        streams.add(new Flowsheet.Stream("out", "out", new Flowsheet.End("CT", "out"), null, null));
        var sheet = new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT).with(SizingFacts.NONE.with(DesignBasis.DEFAULT));
        var run = run(sheet);
        assertFalse(run.reports().containsKey("CT/makeup utility"));
        var r = run.reports().get("CT").readings();
        // The evaporation is the water the air took; the water also takes up some of the air's gases, so only its water is compared.
        double water = 300 / THERMO.waterMass();
        assertEquals(water - r.get(CoolingTowerUnit.EVAPORATION) / THERMO.waterMass(), run.streams().get("out").amountsView()[THERMO.water()], 1e-9 * water,
                "the water less what the air took");
        assertEquals(0, run.massGap(), 1e-9 * 300);
    }
}
