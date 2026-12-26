package com.wormzjl.icheme.science.flowsheet;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.adsorption.SwingBed;
import com.wormzjl.icheme.science.adsorption.SwingCycle;
import com.wormzjl.icheme.science.adsorption.SwingReadings;
import com.wormzjl.icheme.science.adsorption.SwingSettings;
import com.wormzjl.icheme.science.adsorption.SwingSolid;
import com.wormzjl.icheme.science.adsorption.SwingSteady;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.flowsheet.sizing.AdsorberSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.unit.AdsorberUnit;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The adsorber set on a sheet (batch 2026-12-25-pressure-swing-adsorption, S1): the law check's hydrogen case {@code h2_carbon},
 * 226 mol/s at 22 bar and 310 K over four 2.6 m beds of activated carbon.
 */
final class AdsorberUnitTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final FluidThermodynamics MODEL = FluidThermodynamics.forNetwork(CATALOG, NETWORK);
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, NETWORK, () -> {
    });
    private static final double PRESSURE = 22e5, TEMPERATURE = 310, FLOW = 226;
    /** The feed's compounds in the axis's order are the test's to find; these are its shares. */
    private static final Map<String, Double> GAS = Map.of("Hydrogen", .755 * FLOW, "CarbonDioxide", .175 * FLOW, "Methane", .04 * FLOW, "CarbonMonoxide", .025 * FLOW, "Nitrogen", .005 * FLOW);
    private static final String DOOR = "{\"adsorbent\":\"activated_carbon\",\"beds\":4,\"diameter\":2.6,\"charge\":1,\"tail_pressure\":150000,\"step_mode\":\"time\",\"adsorption_time\":150,\"purge\":1.2,\"equalizations\":2}";
    private static final FlowsheetRun HYDROGEN = run(sheet(DOOR, GAS));

    private static Params door(String settings) {
        return new Params(JsonParser.parseString(settings).getAsJsonObject());
    }

    private static String with(String key, Object value) {
        var json = JsonParser.parseString(DOOR).getAsJsonObject();
        if (value instanceof Number number) json.addProperty(key, number);
        else json.addProperty(key, (String) value);
        return json.toString();
    }

    private static Flowsheet.Stream stream(String id, @Nullable String from, @Nullable String to, Flowsheet.@Nullable Feed feed) {
        return new Flowsheet.Stream(id, id, end(from), end(to), feed);
    }

    private static Flowsheet.@Nullable End end(@Nullable String at) {
        return at == null ? null : new Flowsheet.End(at.substring(0, 1), at.substring(2));
    }

    private static Flowsheet.Feed feed(Map<String, Double> gas) {
        return new Flowsheet.Feed(TEMPERATURE, PRESSURE, gas, List.of(), new JsonObject(), null);
    }

    private static Flowsheet sheet(List<Flowsheet.Unit> units, List<Flowsheet.Stream> streams) {
        return new Flowsheet(new Flowsheet.Basis(NETWORK, "test", MODEL.components()), units, streams, FlowsheetSolver.Settings.DEFAULT);
    }

    private static Flowsheet sheet(String settings, Map<String, Double> gas) {
        return sheet(List.of(new Flowsheet.Unit("X", AdsorberUnit.TYPE, "X-101", 0, 0, door(settings))),
                List.of(stream("gas", null, "X:in", feed(gas)), stream("product", "X:product", null, null), stream("off", "X:off_gas", null, null)));
    }

    private static FlowsheetRun solved(Flowsheet sheet, @Nullable FlowsheetRun last) {
        return FlowsheetRuns.run(sheet, CATALOG, () -> {
        }, last);
    }

    private static FlowsheetRun run(Flowsheet sheet) {
        return run(sheet, null);
    }

    private static FlowsheetRun run(Flowsheet sheet, @Nullable FlowsheetRun last) {
        var run = solved(sheet, last);
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    private static double read(FlowsheetRun run, String key) {
        return run.reports().get("X").readings().get(key);
    }

    private static List<String> notes(FlowsheetRun run) {
        return run.reports().get("X").notes().stream().map(Note::key).toList();
    }

    /** What leaves is what came in, by compound to the bit and in energy. */
    private static void closes(FlowsheetRun run) {
        var gas = run.streams().get("gas");
        var product = run.streams().get("product");
        var off = run.streams().get("off");
        for (int c = 0; c < gas.amountsView().length; c++) assertEquals(gas.amountsView()[c], product.amountsView()[c] + off.amountsView()[c], MODEL.components().get(c));
        energyCloses(gas, product, off);
    }

    /** The tail gas takes what the product leaves of the feed's enthalpy, as close as a sheet's stream comes to its enthalpy: 1e-7 of its n R T. */
    private static void energyCloses(FlowStream gas, FlowStream product, FlowStream off) {
        assertEquals(gas.enthalpy(), product.enthalpy() + off.enthalpy(), 1.1e-7 * off.total() * 8.314462618 * off.temperature());
    }

    /** The bed, its feed and its settings as the tile builds them. */
    @Test
    void theTileIsTheSteadyCycleOfItsBed() {
        var gas = HYDROGEN.streams().get("gas");
        var ids = new ArrayList<String>();
        var at = new ArrayList<Integer>();
        for (int c = 0; c < MODEL.components().size(); c++) if (gas.amountsView()[c] > 0) {
            ids.add(MODEL.components().get(c));
            at.add(c);
        }
        int n = ids.size();
        assertEquals(GAS.keySet(), new java.util.HashSet<>(ids));
        double[] shares = new double[n], capacity = new double[n], molarMass = new double[n], viscosity = new double[n], light = new double[n];
        double flow = at.stream().mapToDouble(c -> gas.amountsView()[c]).sum();
        for (int i = 0; i < n; i++) {
            shares[i] = gas.amountsView()[at.get(i)] / flow;
            capacity[i] = MODEL.hydrocarbon.evaluator().idealGas(MODEL.hydrocarbon.species().indexOf(ids.get(i))).heatCapacity(TEMPERATURE);
            molarMass[i] = MODEL.molecularWeight(at.get(i));
            viscosity[i] = Map.of("Hydrogen", 8.9e-6, "CarbonDioxide", 15e-6, "Methane", 11.1e-6, "CarbonMonoxide", 17.8e-6, "Nitrogen", 17.9e-6).get(ids.get(i));
        }
        light[ids.indexOf("Hydrogen")] = 1;
        var solid = SwingSolid.of(CATALOG.adsorbents().adsorbents().get("activated_carbon"), ids);
        var bed = new SwingBed(2.6, 5.2, 20, solid, capacity);
        bed.fill(light, 1.5e5, TEMPERATURE);
        var set = new SwingSettings(4, 2, 150, 1.2, PRESSURE, 1.5e5);
        var feed = new SwingCycle.Feed(flow, shares, TEMPERATURE);
        var direct = SwingSteady.solve(new SwingCycle(n), bed, set, feed);
        assertTrue(direct.settled());
        assertEquals(direct.cycles(), read(HYDROGEN, AdsorberUnit.CYCLES));
        var product = HYDROGEN.streams().get("product");
        for (int i = 0; i < n; i++) assertEquals(direct.result().product()[i], product.amountsView()[at.get(i)], 1e-12 * gas.amountsView()[at.get(i)], ids.get(i));
        assertEquals(direct.result().productKelvin(), product.temperature());
        assertEquals(PRESSURE - AdsorberUnit.PRESSURE_DROP, product.pressure());
        assertEquals(1.5e5, HYDROGEN.streams().get("off").pressure());

        // The law check's own case: its heat capacities are constants, the tile's the records' at 310 K. Three times the differences read (3e-8 and 3e-6).
        double purity = read(HYDROGEN, AdsorberUnit.PURITY), recovery = read(HYDROGEN, AdsorberUnit.RECOVERY);
        assertEquals(.9999885338110736, purity, 9e-8);
        assertEquals(.7614060208928053, recovery, 9e-6);
        // One viscosity for the mixture against one by compound, on the drop and the lifting speed.
        var by = SwingReadings.of(bed, solid, set, feed, direct.result(), ids.indexOf("Hydrogen"), molarMass, viscosity);
        assertEquals(by.speed(), read(HYDROGEN, AdsorberUnit.GAS_SPEED), 1e-12);
        assertEquals(by.volumes(), read(HYDROGEN, AdsorberUnit.FEED_VOLUMES), 1e-12);
        assertEquals(by.purity(), purity, 1e-12);
        assertEquals(by.recovery(), recovery, 1e-12);
        assertTrue(notes(HYDROGEN).isEmpty());
    }

    @Test
    void everyCompoundAndTheEnergyClose() {
        closes(HYDROGEN);
    }

    @Test
    void aGasWithoutDataLeavesWithTheTailGas() {
        for (double share : new double[]{.02, .0005}) {
            var gas = new HashMap<>(GAS);
            gas.put("Propane", share * FLOW / (1 - share));
            var run = run(sheet(DOOR, gas));
            int propane = MODEL.components().indexOf("Propane");
            assertEquals(0, run.streams().get("product").amountsView()[propane]);
            assertEquals(run.streams().get("gas").amountsView()[propane], run.streams().get("off").amountsView()[propane]);
            assertEquals(share > .001 ? List.of("purifier.not_held") : List.of(), notes(run));
            closes(run);
        }
        // Nothing the carbon has data for: all of it is tail gas.
        var none = run(sheet(DOOR, Map.of("Propane", 10.0)));
        assertTrue(none.streams().get("product").empty());
        assertEquals(List.of("purifier.not_held", "purifier.no_product"), notes(none));
        energyCloses(none.streams().get("gas"), none.streams().get("product"), none.streams().get("off"));
    }

    /** A door that cannot run refuses its unit with a key that names why. */
    @Test
    void aDoorOutsideItsLimitsIsRefused() {
        refused("{}", "purifier.adsorbent");
        refused(with("adsorbent", "sand"), "purifier.adsorbent");
        refused(with("beds", 1), "purifier.beds");
        refused(with("beds", 5), "purifier.beds");
        refused(with("tail_pressure", 11e5), "purifier.tail_pressure");
        refused(with("charge", 0), "purifier.charge");
        refused(with("adsorption_time", 5), "purifier.adsorption_time");
        refused(with("step_mode", "pressure"), "unit.setting", "step_mode");
        refused(with("purge", 4), "purifier.purge");
        refused(with("equalizations", 3), "purifier.equalizations");
        refused(with("diameter", 0), "purifier.diameter");
        var one = sheet(with("beds", 1), GAS);
        assertNull(MaterialRuntime.with(CATALOG, NETWORK, () -> SheetSizing.rate(one, solved(one, null), THERMO)).units().get("X").size(), "a refused door sizes nothing");
    }

    private static void refused(String settings, String key, String... arguments) {
        var run = solved(sheet(settings, GAS), null);
        assertEquals(FlowsheetRun.Status.FAILED, run.status(), settings);
        assertEquals(List.of(key + List.of(arguments)), run.log().stream().filter(note -> note.subject().equals("X")).map(note -> note.key() + note.arguments()).toList(), settings);
    }

    /** The feed that a step of 150 s takes ends it as the 150 s do. */
    @Test
    void aStepEndsOnItsFeedAsOnItsTime() {
        var json = JsonParser.parseString(with("step_mode", "feed")).getAsJsonObject();
        json.addProperty("feed_volumes", 1.4385765455892146);
        var run = run(sheet(json.toString(), GAS));
        for (int c = 0; c < MODEL.components().size(); c++)
            assertEquals(HYDROGEN.streams().get("product").amountsView()[c], run.streams().get("product").amountsView()[c], 1e-9 * FLOW, MODEL.components().get(c));
        assertEquals(read(HYDROGEN, AdsorberUnit.CYCLE_TIME), read(run, AdsorberUnit.CYCLE_TIME), 1e-9 * 600);
    }

    @Test
    void theNextRunStartsWhereTheLastEnded() {
        double cold = read(HYDROGEN, AdsorberUnit.CYCLES);
        var again = run(sheet(DOOR, GAS), HYDROGEN);
        assertTrue(read(again, AdsorberUnit.CYCLES) < 10);
        for (int c = 0; c < MODEL.components().size(); c++)
            assertEquals(HYDROGEN.streams().get("product").amountsView()[c], again.streams().get("product").amountsView()[c], 1e-4 * FLOW, MODEL.components().get(c));
        // Another bed's state is no start, and a stopped run's is dropped.
        var wider = sheet(with("diameter", 2.8), GAS);
        assertEquals(read(run(wider), AdsorberUnit.CYCLES), read(run(wider, HYDROGEN), AdsorberUnit.CYCLES));
        assertNotNull(HYDROGEN.reports().get("X").bed());
        assertNull(HYDROGEN.cold().reports().get("X").bed());
        assertEquals(cold, read(run(sheet(DOOR, GAS), HYDROGEN.cold()), AdsorberUnit.CYCLES));
    }

    /**
     * Three tenths of the tail gas are compressed and cooled back into the feed. The second pass gets the first recycle, near a fifth
     * more feed, so its bed has far to go; each pass after it starts nearer its steady cycle.
     */
    @Test
    void aRecycleOfTailGasCloses() {
        var share = door("{\"outlets\":[{\"id\":\"1\",\"share\":0.3},{\"id\":\"2\"}]}");
        var sheet = sheet(List.of(new Flowsheet.Unit("X", AdsorberUnit.TYPE, "X-101", 0, 0, door(DOOR)), new Flowsheet.Unit("M", "mixer", "M-1", 0, 0, Params.none()), new Flowsheet.Unit("S", "splitter", "S-1", 0, 0, share),
                        new Flowsheet.Unit("K", "compressor", "K-101", 0, 0, door("{\"pressure\":2200000}")), new Flowsheet.Unit("C", "cooler", "A-101", 0, 0, door("{\"temperature\":310}"))),
                List.of(stream("feed", null, "M:in/1", feed(GAS)), stream("gas", "M:out", "X:in", null), stream("product", "X:product", null, null), stream("off", "X:off_gas", "S:in", null),
                        stream("back", "S:out/1", "K:in", null), stream("purge", "S:out/2", null, null), stream("hot", "K:out", "C:a", null), stream("recycle", "C:b", "M:in/2", null)));
        var cycles = new ArrayList<Double>();
        var run = MaterialRuntime.with(CATALOG, NETWORK, () -> {
            var calculations = FlowsheetCompiler.compile(sheet, THERMO, null).stream().map(c -> !c.unit().equals("X") ? c
                    : new Calculation(c.id(), c.unit(), c.reads(), c.writes(), c.needs(), c.gives(), c.kind(), (board, report) -> {
                c.law().solve(board, report);
                cycles.add(report.readings().get(AdsorberUnit.CYCLES));
            })).toList();
            return FlowsheetSolver.run(calculations, THERMO.axis(), THERMO, sheet.settings(), () -> {
            }, FlowsheetCompiler.estimates(sheet, THERMO, null), FlowsheetSolver.Progress.NONE, Map.of());
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        assertTrue(cycles.size() > 2);
        for (int pass = 1; pass < cycles.size(); pass++) assertTrue(cycles.get(pass) < cycles.get(pass - 1), () -> "cycles " + cycles);
        assertTrue(cycles.getLast() < 20, () -> "cycles " + cycles);
        closes(run);
    }

    @Test
    void aSetPressureTheGasCannotReachIsNamed() {
        var set = JsonParser.parseString(with("pressure_mode", "set")).getAsJsonObject();
        set.addProperty("pressure", 21e5);
        var held = run(sheet(set.toString(), GAS));
        assertEquals(21e5, held.streams().get("product").pressure());
        assertTrue(notes(held).isEmpty());
        set.addProperty("pressure", 23e5);
        assertEquals(List.of("purifier.pressure"), notes(run(sheet(set.toString(), GAS))));
    }

    /** The set is its door's: rated on the speed that lifts its pellets, never sized. */
    @Test
    void theSetIsRatedAsItsDoorHasIt() throws Exception {
        var sheet = sheet(DOOR, GAS);
        var all = FlowsheetRuns.sizeAll(sheet, HYDROGEN, THERMO);
        var unit = all.sized().units().get("X");
        assertEquals(new AdsorberSizing.Size(2.6, 4, false), unit.size());
        assertEquals(EquipmentShape.Kind.ADSORBER, unit.size().shape().kind());
        assertEquals(Lamp.GREEN, unit.rating().lamp());
        double lifted = read(HYDROGEN, AdsorberUnit.GAS_SPEED) / read(HYDROGEN, AdsorberUnit.LIFTING_SPEED);
        var reading = unit.rating().readings().stream().filter(r -> r.limit() == Limit.ADSORBER_LIFT).findFirst().orElseThrow();
        assertEquals(lifted, reading.value());
        assertEquals(AdsorberUnit.LIFTING_SHARE, reading.high());
        assertFalse(unit.size().fact());
        assertEquals(sheet.units().getFirst().params(), all.sheet().units().getFirst().params());
        assertNull(all.sheet().sizing().unit("X").size(), "the sheet holds no size of its own for the set");
        var again = FlowsheetFile.read(FlowsheetFile.write(all.sheet()));
        assertEquals(sheet.units().getFirst().params(), again.units().getFirst().params());
        // The least diameter carries this gas at 60 % of the lifting speed, and the next one down does not.
        double least = read(HYDROGEN, AdsorberUnit.LEAST_DIAMETER);
        double[] grid = com.wormzjl.icheme.science.flowsheet.sizing.UnitSize.grid(EquipmentShape.Kind.ADSORBER);
        assertTrue(lifted * 2.6 * 2.6 / (least * least) <= .6);
        for (double d : grid) if (d < least) assertTrue(lifted * 2.6 * 2.6 / (d * d) > .6);
    }

    /** A sheet stored before the tile ran the swing laws reads as it was, and its set asks for an adsorbent. */
    @Test
    void anOlderSheetReadsAndAsksForAnAdsorbent() throws Exception {
        var old = FlowsheetFile.read(FlowsheetFile.write(sheet("{\"pressure_mode\":\"set\",\"pressure\":2000000}", GAS)));
        assertEquals("set", old.units().getFirst().params().text("pressure_mode", ""));
        refused(old.units().getFirst().params().json().toString(), "purifier.adsorbent");
    }
}
