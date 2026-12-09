package com.wormzjl.icheme.science.flowsheet.sizing;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.column.v3.V3TestInputs;
import com.wormzjl.icheme.science.column.v3.V3TrayHydraulicsSummary;
import com.wormzjl.icheme.science.column.v3.thermo.V3PengRobinsonThermo;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnDesignSpecs.Value;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerType;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.NozzleBore;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating;
import com.wormzjl.icheme.science.fluid.network.AirCooled;
import com.wormzjl.icheme.science.fluid.network.ExchangerRelay;
import com.wormzjl.icheme.science.fluid.network.HeatCurve;
import com.wormzjl.icheme.science.fluid.network.HeatControl;
import com.wormzjl.icheme.science.fluid.network.HeatSide;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import org.junit.jupiter.api.Test;

import com.wormzjl.icheme.science.machine.CentrifugalCompressor;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.machine.VacuumPump;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * S2's gate on real runs (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} sections 3.5 and 3.11): the door's surface against
 * the world's kernels at one duty, the loads a stream gives, and the one entry point's order on small sheets. S4a's (section 3.11
 * item 3, D19): a sized unit's drop in the run, facts no passage reads, a type key's fact, and Size all's one edit.
 */
final class SheetSizingTest {
    private static final String PACKAGE = FluidMaterialCatalog.NETWORK_PACKAGE;
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = MaterialRuntime.with(CATALOG, PACKAGE, () -> FluidThermodynamics.forNetwork(CATALOG, PACKAGE));
    private static final FlowThermo THERMO = new FlowThermo(MODEL, CATALOG, PACKAGE, () -> {
    });
    private static final List<String> AXIS = MODEL.components();
    private static final int WATER = AXIS.size() - 1, NITROGEN = AXIS.indexOf(FluidMaterialCatalog.NITROGEN);
    private static final double[] DRY_CRUDE = dryCrude();

    @Test
    void columnDesignUsesTheKnownCleanResultAtTheSelectedDiameter() {
        var accepted = V3TestInputs.methaneCduInput().withColumnDiameter(8);
        var layout = ColumnDesign.layout(accepted, ColumnComponents.Choices.DEFAULT);
        var summary = new V3TrayHydraulicsSummary(8, 23_000, 575, .72, 13, true, 0, 240, 460);
        var load = new ColumnSizing.Load(accepted, layout, 8, summary, 0, 0, 1.2);
        var trials = new ColumnSizing.Trials(load, CATALOG, () -> fail("saving the design does not solve"), null);

        var known = trials.withDesignHydraulics(load.size(8));
        var reference = known.layout().operating().hydraulicsAt(8);
        assertNotNull(reference);
        assertEquals(23_000, reference.totalPressureDropPascal());
        assertEquals(.72, reference.maximumFloodFraction(), "the clean result keeps the original feed, without sizing spare");
        assertEquals(14, reference.maximumFloodTray());
        var resized = trials.withDesignHydraulics(new ColumnSizing.Size(7.5, known.layout()));
        assertNull(resized.layout().operating().hydraulics());
        assertEquals(0, trials.solves());
    }

    /** WP6: Send to block sends a pumparound's kettle in steam service (its shell a boiler unit); the reboiler's kettle stays a reboiler. */
    @Test
    void sendToBlockSendsAPumparoundKettleInSteamService() {
        var choices = new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD,
                List.of(ColumnComponents.Pump.STANDARD), true, true, ColumnComponents.Units.ONE).withCoolerKinds(List.of(ColumnComponents.CoolerKind.KETTLE));
        var layout = new ColumnTrays(20, 10, List.of(), List.of(), List.of(new ColumnTrays.Pumparound(8, 6)), choices);
        var params = new Params(JsonParser.parseString("""
                {"stages":20,"feed_stage":10,"top_pressure":150000,"stage_drop":500,"condenser_temperature":330,"reflux":1.2,"reboiler_duty":2000000,
                 "pumparounds":[{"id":"upper","draw_tray":8,"return_tray":6,"duty":-180000,"cooler":"kettle","steam_pressure":1000000}]}
                """).getAsJsonObject());
        var sheet = new Flowsheet(new Flowsheet.Basis(PACKAGE, "test", AXIS),
                List.of(new Flowsheet.Unit("tower", "column", "T-201", 0, 0, params)), List.of(), FlowsheetSolver.Settings.DEFAULT);
        var units = new LinkedHashMap<String, SheetSizing.SizedUnit>();
        units.put("tower", new SheetSizing.SizedUnit(new ColumnSizing.Size(3, layout), Rating.NONE));
        String cooler = SheetSizing.PumparoundMember.name("upper", SheetSizing.PumparoundMember.COOLER);
        units.put("tower/" + cooler, new SheetSizing.SizedUnit(new ExchangerSizing.Size(true, 1, 1, 3), Rating.NONE));
        units.put("tower/reboiler", new SheetSizing.SizedUnit(new ExchangerSizing.Size(true, 1, 2, 6), Rating.NONE));
        var sent = SheetSizing.designs(sheet, new SheetSizing.Sized(Map.of(), units, List.of()));
        var kettle = sent.stream().filter(d -> d.member().equals(cooler)).findFirst().orElseThrow();
        var reboiler = sent.stream().filter(d -> d.member().equals("reboiler")).findFirst().orElseThrow();
        assertEquals(EquipmentShape.Kind.KETTLE, kettle.shape().kind());
        assertEquals(EquipmentShape.Service.STEAM_GENERATOR, kettle.shape().service(), "the pumparound's kettle in steam service");
        assertEquals(EquipmentShape.Service.REBOILER, reboiler.shape().service(), "the reboiler's kettle stays a reboiler");
    }

    @Test
    void sendToBlockKeepsTheDesignSpecificationsByAssemblySlot() {
        var choices = new ColumnComponents(ColumnComponents.Condenser.AIR_THEN_WATER, ColumnComponents.Pump.STANDARD,
                List.of(ColumnComponents.Pump.STANDARD, ColumnComponents.Pump.STANDARD), true, true,
                new ColumnComponents.Units(2, 1, List.of(1, 1), 3)).withVacuum(ColumnComponents.Vacuum.DRY_SCREW);
        var layout = new ColumnTrays(20, 10, List.of(), List.of(), List.of(
                new ColumnTrays.Pumparound(8, 6), new ColumnTrays.Pumparound(14, 11)), choices);
        var params = new Params(JsonParser.parseString("""
                {"stages":20,"feed_stage":10,"top_pressure":70000,"stage_drop":500,"condenser_temperature":330,"reflux":1.2,"reboiler_duty":2000000,
                 "pumparounds":[{"id":"upper","draw_tray":8,"return_tray":6,"duty":-180000},
                                {"id":"lower","draw_tray":14,"return_tray":11,"duty":-350000}]}
                """).getAsJsonObject());
        var sheet = new Flowsheet(new Flowsheet.Basis(PACKAGE, "test", AXIS),
                List.of(new Flowsheet.Unit("tower", "column", "T-201", 0, 0, params)), List.of(), FlowsheetSolver.Settings.DEFAULT);
        var units = new LinkedHashMap<String, SheetSizing.SizedUnit>();
        units.put("tower", new SheetSizing.SizedUnit(new ColumnSizing.Size(6, layout), Rating.NONE));
        units.put("tower/condenser", new SheetSizing.SizedUnit(new AirCoolerSizing.Size(3, 6, ProcessUnit.Bank.ONE, 2), Rating.NONE));
        units.put("tower/trim", new SheetSizing.SizedUnit(new ExchangerSizing.Size(false, 3, 2, 6, ExchangerType.CROSSFLOW), Rating.NONE));
        units.put("tower/receiver", new SheetSizing.SizedUnit(new DrumSizing.Size(UnitType.LYING_DRUM, 3, 6, true, true), Rating.NONE));
        units.put("tower/reboiler", new SheetSizing.SizedUnit(new ExchangerSizing.Size(true, 1, 2, 6), Rating.NONE));
        var vacuum = new VacuumPumpSizing.Size(VacuumPump.Type.DRY_SCREW, 1);
        units.put("tower/vacuum_pump", new SheetSizing.SizedUnit(vacuum, Rating.NONE));
        var pump = new PumpSizing.Size(.15);
        // The physical duties are independent of the names and ordinal positions of the two loops.
        units.put("tower/pa lower pump", new SheetSizing.SizedUnit(pump, new PumpSizing.Duty(152.4, 42.1, 21800, 2.8, 30000).on(Rating.NONE)));
        units.put("tower/pa upper pump", new SheetSizing.SizedUnit(pump, new PumpSizing.Duty(71.2, 30.3, 8120, 2.1, 11000).on(Rating.NONE)));

        var sent = SheetSizing.designs(sheet, new SheetSizing.Sized(Map.of(), units, List.of())).getFirst();
        var specs = sent.column().trays().designSpecs();
        assertEquals(specs, sent.shape().trays().designSpecs());
        var parts = specs.parts();
        assertEquals(6, parts.get(ColumnBlueprint.COLUMN).values().get(Value.DIAMETER), 1e-12);
        assertEquals(2, parts.get(ColumnBlueprint.CONDENSER).values().get(Value.COUNT), 1e-12);
        assertEquals(ExchangerType.CROSSFLOW, parts.get(ColumnBlueprint.TRIM_CONDENSER).exchangerType());
        assertEquals(3, parts.get(ColumnBlueprint.TRIM_CONDENSER).values().get(Value.COUNT), 1e-12);
        assertEquals(1, parts.get(ColumnBlueprint.RECEIVER).values().get(Value.DEMISTER), 1e-12);
        assertEquals(2, parts.get(ColumnBlueprint.REBOILER).values().get(Value.BUNDLE_DIAMETER), 1e-12);
        assertEquals(11000, parts.get(ColumnBlueprint.pumparoundPump(1)).values().get(Value.MOTOR_RATING), 1e-12);
        var lower = parts.get(ColumnBlueprint.pumparoundPump(2)).values();
        assertEquals(152.4, lower.get(Value.DESIGN_FLOW), 1e-12);
        assertEquals(21800, lower.get(Value.SHAFT_POWER), 1e-12);
        assertEquals(30000, lower.get(Value.MOTOR_RATING), 1e-12);
        double vacuumMotor = Motor.ratingFor(UnitDesign.vacuumPump(vacuum.shape()).maximumShaftPower());
        assertEquals(vacuumMotor, parts.get(ColumnBlueprint.VACUUM_PUMP).values().get(Value.MOTOR_RATING), 1e-12);
        assertFalse(parts.containsKey(ColumnBlueprint.WATER_PUMP), "the designer supplied no duty for that pump");
        assertFalse(parts.containsKey(ColumnBlueprint.FEED_VALVE), "a fitting with no designer sizing");
    }

    /**
     * A cooling tower is sized at its tile's own geometry, the tower the run cooled on: an induced bank of 12 m cells, 3 m of fill,
     * 3 columns by 2 rows, and a 70 m natural shell 91 m high (1.3 times). Send to block stores that tower, and Size all writes no
     * fact for it; a geometry the world refuses sizes nothing.
     */
    @Test
    void aCoolingTowerIsSizedAtItsTilesGeometry() {
        var inducedParams = new Params(JsonParser.parseString("{\"cell_width\":12,\"fill_depth\":3,\"columns\":3,\"rows\":2,\"temperature\":300}").getAsJsonObject());
        var naturalParams = new Params(JsonParser.parseString("{\"diameter\":70}").getAsJsonObject());
        var induced = SheetSizing.Sizing.tower(true, inducedParams);
        var natural = SheetSizing.Sizing.tower(false, naturalParams);
        assertEquals(new CoolingTowerSizing.Size(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, 12, 3, new com.wormzjl.icheme.science.equipment.TowerBank(3, 2)), induced.size());
        assertEquals(new CoolingTowerSizing.Size(EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER, 70, 91, com.wormzjl.icheme.science.equipment.TowerBank.ONE), natural.size());
        assertEquals(Lamp.GREEN, induced.rating().lamp(), "the constructor builds it");
        assertNull(SheetSizing.Sizing.tower(true, new Params(JsonParser.parseString("{\"cell_width\":9}").getAsJsonObject())), "an odd cell width is refused");

        var sheet = new Flowsheet(new Flowsheet.Basis(PACKAGE, "test", AXIS), List.of(
                new Flowsheet.Unit("fan", com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.INDUCED, "CT-101", 0, 0, inducedParams),
                new Flowsheet.Unit("shell", com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.NATURAL, "CT-102", 0, 0, naturalParams)), List.of(), FlowsheetSolver.Settings.DEFAULT);
        var units = new LinkedHashMap<String, SheetSizing.SizedUnit>();
        units.put("fan", induced);
        units.put("shell", natural);
        var proposal = new SheetSizing.Sized(Map.of(), units, List.of());
        var sent = SheetSizing.designs(sheet, proposal);
        assertEquals(2, sent.size());
        var fan = sent.get(0).shape();
        assertEquals(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, fan.kind());
        assertEquals(com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.geometry(true, inducedParams), fan.coolingTower(), "the tower the run cooled on");
        assertEquals(new com.wormzjl.icheme.science.equipment.TowerBank(3, 2), fan.towerBank());
        assertEquals(com.wormzjl.icheme.science.flowsheet.unit.CoolingTowerUnit.geometry(false, naturalParams), sent.get(1).shape().coolingTower());
        var applied = Proposal.applied(sheet, proposal).sizing();
        assertNull(applied.unit("fan").size(), "a tower's size is no fact");
        assertNull(applied.unit("shell").size(), "a tower's size is no fact");
    }

    /**
     * WP6 (plan section 3.5): a pumparound kettle is sized on the pumparound's curve against its drum's T_sat. A crude pumparound
     * cooled from 280 to 220 °C raises 10 bar steam with its return 40 K over T_sat (179.9 °C [tab]) and 17 bar steam with it
     * 16 K over (204.3 °C [tab]): the load's cold end is the return over the pool (read 0.5 K under T_sat), its approach no more,
     * and both are positive, so the world's counterflow rows pass; the steam boiled carries the duty at the latent heat, and the
     * kettle's flux row is read. Its draw over T_sat (100 and 76 K) passes the world's 20 K; its return over T_sat passes the
     * plan's 20 K at 10 bar and misses it at 17 bar.
     */
    @Test
    void aPumparoundKettleIsSizedOnItsCurveAgainstItsDrumsSaturation() {
        on(() -> {
            var oil = scaled(DRY_CRUDE, 1);
            var hot = at(553.15, 40e5, oil);var cooled = at(493.15, 40e5, oil);
            double[] ends = new double[2];int k = 0;
            for (double pressure : new double[]{10e5, 17e5}) {
                double saturation = MODEL.saturationTemperature(pressure);
                var load = BlockSizing.kettle(THERMO, DesignBasis.DEFAULT, new MixtureViscosity.Workspace(), hot, cooled, pressure);
                assertNotNull(load, "a kettle at " + pressure + " Pa");
                assertTrue(load.kettle(), "a kettle's load");
                assertEquals(493.15 - saturation + BlockSizing.POOL_BAND, load.coldEnd(), 1e-6, "the cold end is the return over the pool");
                assertTrue(load.approach() > 0 && load.approach() <= load.coldEnd() + 1e-9, "the approach: " + load.approach());
                assertEquals((hot.enthalpy() - cooled.enthalpy()) * DesignBasis.DEFAULT.designFlow(), load.duty(), 1e-9 * load.duty(), "the duty is the pumparound's");
                assertTrue(Double.isFinite(load.needed()) && load.needed() > 0, "a surface: " + load.needed());
                var rating = ExchangerSizing.rate(load, ExchangerSizing.auto(load).size());
                assertTrue(rating.readings().stream().anyMatch(r -> r.limit() == Limit.KETTLE_FLUX), "the flux row is read");
                // The kettle's two rows: the draw over T_sat, where the world's kettle takes any heat, and the return over it.
                var rows = BlockSizing.kettleRows(new SheetSizing.SizedUnit(ExchangerSizing.auto(load).size(), rating), hot, cooled, saturation).rating();
                var draw = rows.reading(Limit.KETTLE_DRAW_APPROACH);var back = rows.reading(Limit.KETTLE_RETURN_APPROACH);
                assertEquals(553.15 - saturation, draw.value(), 1e-9);
                assertTrue(draw.met(), "the draw stands more than the world's 5 K over T_sat");
                assertEquals(493.15 - saturation, back.value(), 1e-9);
                assertEquals(pressure < 15e5, back.met(), "the return over T_sat against the 20 K design approach: met at 10 bar, not at 17 bar (the world's kettle still takes part of it there)");
                System.out.printf(java.util.Locale.ROOT, "WP6_KETTLE_SIZING p=%.0f Pa tsat=%.2f K cold_end=%.2f K approach=%.2f K needed=%.1f m2%n", pressure, saturation, load.coldEnd(), load.approach(), load.needed());
                ends[k++] = load.coldEnd();
            }
            assertEquals(40.7, ends[0], 1.5, "10 bar: the return 40 K over T_sat");
            assertEquals(16.3, ends[1], 1.5, "17 bar: the return 16 K over T_sat");
            return null;
        });
    }

    private static double[] dryCrude() {
        var crude = com.wormzjl.icheme.science.material.TiaJuanaTestCatalog.worldCrude();
        crude[WATER] = 0;
        return crude;
    }

    private static double[] scaled(double[] amounts, double total) {
        double sum = Arrays.stream(amounts).sum();
        return Arrays.stream(amounts).map(amount -> amount * total / sum).toArray();
    }

    private static double[] pure(int component, double flow) {
        double[] amounts = new double[AXIS.size()];
        amounts[component] = flow;
        return amounts;
    }

    private static FlowStream at(double temperature, double pressure, double[] amounts) {
        return THERMO.atTemperature(temperature, pressure, amounts, SolidInventory.EMPTY);
    }

    private static <T> T on(Supplier<T> test) {
        return MaterialRuntime.with(CATALOG, PACKAGE, test::get);
    }

    private static double[] wall(double temperature) {
        double[] wall = new double[HeatSides.EXCHANGER_CELLS];
        Arrays.fill(wall, temperature);
        return wall;
    }

    /** {@code stream} stating its tags at the axis' defaults, with {@code kgPerKg} kg of hardness per kg of its water. */
    private static FlowStream hard(FlowStream stream, double kgPerKg) {
        var tags = THERMO.tagModel();
        int h = tags.indexOf("hardness"), w = tags.water();
        assertTrue(h >= 0, "the sheet's axis holds the hardness");
        var amounts = stream.amountsView();
        var kg = tags.defaults(amounts).kg();
        kg[h][w] = kgPerKg * amounts[w] * tags.molarMassAt(w);
        return stream.withTags(tags.set(kg));
    }

    /**
     * Scale by hardness on a sheet (batch 2026-12-04-steam-generation, plan 3.7): a water stream stating no tags designs on the
     * intake's 110 mg/kg, the row as before; one stating tags reads its own hardness, so tags without hardness design on 0
     * and 275 mg/kg (tower water at 2.5 cycles) on 2.5 times the row. The hardness is read at the colder end.
     */
    @Test void aSheetsWaterSideDesignsOnTheStreamsOwnHardness() {
        on(() -> {
            var standard = com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.standard(THERMO);
            var in = at(300, 8e5, pure(WATER, 2000));
            var out = at(315, 8e5, pure(WATER, 2000));
            double row = com.wormzjl.icheme.science.integrity.FoulingLaw.PLACEHOLDER_SHARE * com.wormzjl.icheme.science.integrity.FoulingLaw.WATER;
            assertEquals(row, com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.designFouling(standard, in, out, THERMO), 1e-15, "no tags: the intake's 110 mg/kg");
            assertEquals(0, com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.designFouling(standard, hard(in, 0), hard(out, 0), THERMO), "tags without hardness: 0");
            assertEquals(2.5 * row, com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.designFouling(standard, hard(in, 275e-6), hard(out, 275e-6), THERMO), 1e-15, "275 mg/kg: 2.5 times the row");
            assertEquals(2.5 * row, com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.designFouling(standard, hard(in, 275e-6), hard(out, 0), THERMO), 1e-15, "the colder end's, the inlet here");
            assertEquals(2.5 * row, com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.designFouling(standard, hard(out, 0), hard(in, 275e-6), THERMO), 1e-15, "the colder end's, the outlet here");
            return null;
        });
    }

    /** The door's surface for a duty, set on the world's own wall: that surface passes that duty, to the cells' own error. */
    @Test void theDoorsSurfaceIsWhatTheWorldPassesAtThatDuty() {
        on(() -> {
            var hot = at(450, 8e5, scaled(DRY_CRUDE, 300));
            var cold = at(300, 8e5, pure(WATER, 2000));
            var hotSide = ExchangerRating.side(THERMO, hot, 300, 450);
            var coldSide = ExchangerRating.side(THERMO, cold, 300, 450);
            double duty = hot.enthalpy() - at(360, 8e5, scaled(DRY_CRUDE, 300)).enthalpy();
            var rated = ExchangerRating.rate(hotSide, coldSide, duty);
            assertTrue(Double.isFinite(rated.area()) && rated.area() > 0);
            var a = new ExchangerRelay.Stream(hotSide.curve(), hotSide.inlet(), hotSide.massFlow(), new HeatSide(rated.area(), HeatCurve.Films.DEFAULT, wall(350), 0, 0, 1, 1), true);
            var b = new ExchangerRelay.Stream(coldSide.curve(), coldSide.inlet(), coldSide.massFlow(), new HeatSide(rated.area(), HeatCurve.Films.DEFAULT, wall(350), 0, 0, 1, 1), false);
            var wall = ExchangerRelay.wall(a, b, null);
            assertTrue(wall.converged());
            double passed = hotSide.massFlow() * (hotSide.inlet() - ExchangerRelay.outlet(a, wall.temperatures()));
            assertEquals(duty, passed, .01 * duty, "the plan's 0.9 % of eight cells");
            return null;
        });
    }

    /** An air cooler's surface against the world's own march: exact, for both stand on one curve against a flat air. */
    @Test void theCoolersSurfaceIsWhatTheWorldsMarchPasses() {
        on(() -> {
            // From 500 K, above surface coking's window (473 K, WP4s; 470 K before): the crude is rated on FOULED.
            var in = at(500, 8e5, scaled(DRY_CRUDE, 300));
            var out = at(345, 8e5, scaled(DRY_CRUDE, 300));
            var load = AirCoolerSizing.Load.of(in, out, DesignBasis.DEFAULT, THERMO, new MixtureViscosity.Workspace());
            var side = ExchangerRating.side(THERMO, in, Math.min(out.temperature(), HeatSides.AIR_TEMPERATURE), in.temperature());
            // Crude is rated dirty at its design deposit (batch 2026-11-16-fouling-corrosion, WP5): the world's march behind the same deposit.
            assertEquals(com.wormzjl.icheme.science.integrity.FoulingLaw.FOULED, load.fouling(), 1e-15, "a coking crude: FOULED (S5)");
            var fans = side.curve().withFilms(HeatSides.airFilms(1, load.fouling()));
            var world = new AirCooled(load.needed(), HeatSides.AIR.fouled(load.fouling()), 1, null, HeatControl.Limit.NONE);
            double passed = -world.heat(fans, side.inlet(), 1.1 * side.massFlow()), duty = 1.1 * (in.enthalpy() - out.enthalpy());
            assertEquals(duty, passed, .001 * duty);
            return null;
        });
    }

    private static ExchangerSizing.Load load(boolean kettle, FlowStream tubeIn, FlowStream tubeOut, FlowStream shellIn, FlowStream shellOut) {
        return ExchangerSizing.Load.of(kettle, tubeIn, tubeOut, shellIn, shellOut, DesignBasis.DEFAULT, THERMO, new MixtureViscosity.Workspace());
    }

    /**
     * WP5 (plan section 12): each side is rated dirty at its service's design deposit. Crude cooled by water: the water side's
     * 0.000175 m²K/W (half the TEMA tower water under 50 °C, D14; 0.00035 before) and the crude's own, in series with the films, so the surface grows by
     * {@code ΣRf ∫dQ/ΔT}, about {@code 1 + U ΣRf} with U = 1000 W/m²K for two liquid films of 2000; the drops read the narrowed
     * passages. Nitrogen heated by steam is a clean service: deposits 0, the surface the clean rating's, bit for bit.
     */
    @Test void aDirtyServiceSizesOnItsDesignDepositAndACleanOneStaysExact() {
        on(() -> {
            double flow = DesignBasis.DEFAULT.designFlow();
            // From 500 K, in surface coking's window (WP4s; 450 K before, when the crude's own row fouled it).
            var crudeIn = at(500, 8e5, scaled(DRY_CRUDE, 300));
            var crudeOut = at(360, 8e5, scaled(DRY_CRUDE, 300));
            var waterIn = at(300, 8e5, pure(WATER, 20000));
            // The water's outlet takes the crude's heat.
            double taken = crudeIn.enthalpy() - crudeOut.enthalpy(), low = 300, high = 370;
            for (int step = 0; step < 60; step++) {
                double middle = (low + high) / 2;
                if (at(middle, 8e5, pure(WATER, 20000)).enthalpy() - waterIn.enthalpy() < taken) low = middle;
                else high = middle;
            }
            var waterOut = at(low, 8e5, pure(WATER, 20000));
            assertTrue(low < 320, "the water stays a tower water under 50 °C: " + low);
            var dirty = load(false, waterIn, waterOut, crudeIn, crudeOut);
            assertTrue(Double.isFinite(dirty.needed()));
            assertEquals(com.wormzjl.icheme.science.integrity.FoulingLaw.PLACEHOLDER_SHARE * com.wormzjl.icheme.science.integrity.FoulingLaw.WATER, dirty.tubeFouling(), 1e-15, "0.000175, half the anchor 0.00035 (D14)");
            assertEquals(com.wormzjl.icheme.science.integrity.FoulingLaw.FOULED, dirty.shellFouling(), 1e-15, "a coking crude is designed on FOULED (S5; at most 0.0009 before WP4s)");
            var hot = ExchangerRating.side(THERMO, crudeIn, waterIn.temperature(), crudeIn.temperature()).at(flow);
            var cold = ExchangerRating.side(THERMO, waterIn, waterIn.temperature(), crudeIn.temperature()).at(flow);
            double duty = dirty.duty();
            double clean = ExchangerRating.rate(hot, cold, duty).area();
            assertEquals(ExchangerRating.rate(hot.fouled(dirty.shellFouling()), cold.fouled(dirty.tubeFouling()), duty).area(), dirty.needed(), 1e-9 * dirty.needed());
            double sum = dirty.tubeFouling() + dirty.shellFouling(), ratio = dirty.needed() / clean;
            // The unit's own clean U (the WP4s review): the duty-weighted 1 / (1/h_hot + 1/h_cold) of the clean rating,
            // (∫dQ/ΔT) / A_clean, ∫dQ/ΔT read as the area a small uniform deposit adds per m²K/W. A fixed 1000 W/m²K held to 5 %
            // from 450 K; the crude from 500 K (WP4s) is thinner and its U about 1170.
            double probe = 1e-5, integral = (ExchangerRating.rate(hot.fouled(probe), cold, duty).area() - clean) / probe, u = integral / clean;
            assertTrue(u > 500 && u < 2000, "two liquid films of a few thousand W/m²K: U " + u);
            // The rated area grows a little less than linearly in the deposit: 1.79 against 1.82 at U 1211, within 2 %.
            assertEquals(1 + u * sum, ratio, .02 * (1 + u * sum), "1 + U ΣRf on the unit's own clean U " + u + " W/m²K: clean " + clean + " m², dirty " + dirty.needed() + " m²");
            var size = ExchangerSizing.auto(dirty).size();
            assertNotNull(size);
            assertTrue(ExchangerSizing.shellDrop(dirty, size) > SizedPassages.shell(size, dirty.shell()), "the shell's drop reads the narrowed passage");
            assertTrue(size.surface() >= dirty.needed(), "the unit meets its duty dirty");
            // Steam heating nitrogen: no deposit on either side, the clean rating exactly.
            double saturated = 413., pressure = MODEL.saturationPressure(saturated);
            var gasIn = at(300, 5e5, pure(NITROGEN, 100));
            var gasOut = at(380, 5e5, pure(NITROGEN, 100));
            var steamIn = at(saturated + 10, pressure, pure(WATER, 500));
            var steamOut = at(saturated + 5, pressure, pure(WATER, 500));
            var gas = load(false, gasIn, gasOut, steamIn, steamOut);
            assertEquals(0, gas.tubeFouling());
            assertEquals(0, gas.shellFouling());
            var steam = ExchangerRating.side(THERMO, steamIn, gasIn.temperature(), steamIn.temperature()).at(flow);
            var nitrogen = ExchangerRating.side(THERMO, gasIn, gasIn.temperature(), steamIn.temperature()).at(flow);
            assertEquals(ExchangerRating.rate(steam, nitrogen, (gasOut.enthalpy() - gasIn.enthalpy()) * flow).area(), gas.needed());
            // An air cooler on crude: rated behind its design deposit, a larger bare surface than clean.
            var cooler = AirCoolerSizing.Load.of(crudeIn, crudeOut, DesignBasis.DEFAULT, THERMO, new MixtureViscosity.Workspace());
            assertEquals(dirty.shellFouling(), cooler.fouling(), 1e-15);
            var side = ExchangerRating.side(THERMO, crudeIn, HeatSides.AIR_TEMPERATURE, crudeIn.temperature()).at(flow);
            double bare = ExchangerRating.rate(new ExchangerRating.Side(side.curve().withFilms(HeatSides.airFilms(1)), side.massFlow(), side.inlet()),
                    ExchangerRating.Side.sink(HeatSides.AIR_TEMPERATURE), cooler.duty()).area();
            assertTrue(cooler.needed() > bare, "dirty " + cooler.needed() + " m², clean " + bare + " m²");
            return null;
        });
    }

    @Test void eachSideReadsTheDropOfWhatItDoes() {
        on(() -> {
            var saturated = 413.;
            double pressure = MODEL.saturationPressure(saturated);
            var steamIn = at(saturated + 10, pressure, pure(WATER, 500));
            var steamOut = at(saturated - 10, pressure, pure(WATER, 500));
            var cold = at(300, 8e5, scaled(DRY_CRUDE, 300));
            var warm = at(350, 8e5, scaled(DRY_CRUDE, 300));
            var condenser = load(false, cold, warm, steamIn, steamOut);
            assertSame(Limit.EXCHANGER_DROP_LIQUID, condenser.tubeDrop(), "the crude warms");
            assertSame(Limit.EXCHANGER_DROP_GAS, condenser.shellDrop(), "the steam condenses");
            var hot = at(600, 40e5, pure(WATER, 2000));
            var cooler = at(560, 40e5, pure(WATER, 2000));
            var liquid = at(saturated - 20, pressure, pure(WATER, 100));
            var boiled = at(saturated + 5, pressure, pure(WATER, 100));
            var boiler = load(false, liquid, boiled, hot, cooler);
            assertSame(Limit.EXCHANGER_DROP_BOILING, boiler.tubeDrop(), "the water boils");
            var gas = at(300, 5e5, pure(NITROGEN, 100));
            var warmed = at(400, 5e5, pure(NITROGEN, 100));
            assertSame(Limit.EXCHANGER_DROP_GAS, load(false, gas, warmed, hot, cooler).tubeDrop(), "a gas that stays one");
            return null;
        });
    }

    @Test void heatThatCannotCrossHasNoSurface() {
        on(() -> {
            var cold = at(300, 8e5, pure(WATER, 100));
            var warm = at(340, 8e5, pure(WATER, 100));
            var heater = at(330, 8e5, scaled(DRY_CRUDE, 300));
            var cooled = at(320, 8e5, scaled(DRY_CRUDE, 300));
            var cross = load(false, cold, warm, heater, cooled);
            assertEquals(Double.POSITIVE_INFINITY, cross.needed());
            assertEquals(Lamp.RED, ExchangerSizing.auto(cross).rating().lamp());
            assertFalse(ExchangerSizing.auto(cross).rating().reading(Limit.EXCHANGER_HOT_END).met());
            var below = at(290, 8e5, scaled(DRY_CRUDE, 300));
            var colder = at(280, 8e5, scaled(DRY_CRUDE, 300));
            assertEquals(Double.POSITIVE_INFINITY, load(false, cold, warm, below, colder).needed(), "a hot inlet under the cold one");
            return null;
        });
    }

    @Test void coolingWaterReadsItsOutletOnItsColdSide() {
        on(() -> {
            var hot = at(400, 8e5, scaled(DRY_CRUDE, 300));
            var cooler = at(350, 8e5, scaled(DRY_CRUDE, 300));
            var water = at(303, 4e5, pure(WATER, 5000));
            var warm = at(320, 4e5, pure(WATER, 5000));
            assertEquals(320 - 273.15, load(false, water, warm, hot, cooler).waterOut(), 1e-9);
            assertNull(load(false, cooler, hot, at(420, 40e5, pure(WATER, 2000)), at(400, 40e5, pure(WATER, 2000))).waterOut());
            return null;
        });
    }

    /** P3-02 of the 2026-11-13 simplifications: the discharge estimate is on the world's polytropic exponent, (k - 1)/(k x 0.78),
     * so a stage of ratio 3 from 300 K reads 175 degC where the adiabatic exponent (2/7 for a diatomic gas) read 137 degC. */
    @Test void aGassHeatCapacityRatioGivesTheWorldsPolytropicExponent() {
        on(() -> {
            var in = at(300, 2e5, pure(NITROGEN, 100));
            var out = at(300, 6e5, pure(NITROGEN, 100));
            var load = CompressorSizing.Load.of(in, out, DesignBasis.DEFAULT, THERMO, new MixtureViscosity.Workspace());
            assertEquals(2. / 7 / CentrifugalCompressor.DEFAULT_EFFICIENCY, load.exponent(), .005, "a diatomic gas at the world's polytropic efficiency");
            assertEquals(3, load.ratio(), 1e-12);
            assertEquals(0, load.liquid(), 1e-9);
            assertEquals(1.1 * in.state().volume() * 3600, load.flow(), 1e-6);
            assertEquals(CompressorSizing.rate(load, CompressorSizing.auto(load, null).size()), CompressorSizing.auto(load, null).rating());
            return null;
        });
    }

    // ---- The entry point ----

    /** A sheet by hand, as the file holds it. */
    private static final class Sheet {
        private final List<Flowsheet.Unit> units = new ArrayList<>();
        private final List<Flowsheet.Stream> streams = new ArrayList<>();

        Sheet unit(String id, String type, String settings) {
            units.add(new Flowsheet.Unit(id, type, id, 0, 0, new Params(JsonParser.parseString(settings).getAsJsonObject())));
            return this;
        }

        Sheet feed(String id, String unit, String port, double temperature, double pressure, double[] amounts) {
            var ids = new LinkedHashMap<String, Double>();
            for (int i = 0; i < amounts.length; i++) if (amounts[i] > 0) ids.put(AXIS.get(i), amounts[i]);
            streams.add(new Flowsheet.Stream(id, id, null, new Flowsheet.End(unit, port), new Flowsheet.Feed(temperature, pressure, ids, List.of())));
            return this;
        }

        Sheet line(String id, String from, String fromPort, String to, String toPort) {
            streams.add(new Flowsheet.Stream(id, id, new Flowsheet.End(from, fromPort), new Flowsheet.End(to, toPort), null));
            return this;
        }

        Sheet product(String id, String from, String port) {
            streams.add(new Flowsheet.Stream(id, id, new Flowsheet.End(from, port), null, null));
            return this;
        }

        Flowsheet flowsheet() {
            return new Flowsheet(new Flowsheet.Basis(PACKAGE, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT);
        }

        SheetSizing.Sized sized(SheetSizing.Entries entries) {
            var sheet = flowsheet();
            var run = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(sheet, CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
            return on(() -> SheetSizing.pass(sheet, run, THERMO, entries));
        }

        SheetSizing.Sized sized() {
            return sized(SheetSizing.Entries.DEFAULT);
        }
    }

    private static double[] wetCrude(double total) {
        double[] amounts = scaled(DRY_CRUDE, total);
        amounts[WATER] = .3 * total;
        amounts[NITROGEN] = .1 * total;
        return amounts;
    }

    /** A wet crude split in a drum: its oil over a pump, its gas through a compressor, its water to a tank. */
    private static Sheet separator() {
        return new Sheet().unit("D", "drum", "{\"pressure_mode\":\"inlet\"}").unit("P", "pump", "{\"target\":\"rise\",\"rise\":3e5}").unit("C", "compressor", "{\"target\":\"rise\",\"rise\":6e5}")
                .unit("T", "storage_tank", "{}").feed("feed", "D", "in", 340, 3e5, wetCrude(40)).line("oil", "D", "oil", "P", "in").product("oil out", "P", "out").line("gas", "D", "gas", "C", "in")
                .product("gas out", "C", "out").line("water", "D", "water", "T", "in");
    }

    /** What a run that failed, stopped or did not close leaves is no steady state: every item is red on that alone, with no size. */
    @Test void aRunThatIsNotSteadySizesNothing() {
        var sheet = separator().flowsheet();
        for (var run : List.of(FlowsheetRun.none(), FlowsheetRun.refused(new Note(Note.Severity.ERROR, "D", "test", List.of())))) {
            var sized = on(() -> SheetSizing.pass(sheet, run, THERMO, SheetSizing.Entries.DEFAULT));
            assertEquals(sheet.streams().size(), sized.lines().size());
            assertEquals(sheet.units().size(), sized.units().size());
            var items = new ArrayList<Rating>();
            sized.lines().values().forEach(line -> {
                assertNull(line.size());
                items.add(line.rating());
            });
            sized.units().values().forEach(unit -> {
                assertNull(unit.size());
                items.add(unit.rating());
            });
            for (var rating : items) {
                assertEquals(Lamp.RED, rating.lamp());
                assertEquals(List.of(Limit.RUN_STEADY), rating.readings().stream().map(Reading::limit).toList());
            }
        }
    }

    @Test void aSecondLiquidTakesABootedDrum() {
        var size = (DrumSizing.Size) separator().sized().units().get("D").size();
        assertEquals(UnitType.LYING_DRUM, size.type());
        assertTrue(size.boot());
    }

    /** A 2 × 6 m drum's oil leaves beside its saddle, where its flange has room for less than a pipe's largest. */
    @Test void aSizedDrumsNozzleBoundsItsLine() {
        var size = new DrumSizing.Size(UnitType.LYING_DRUM, 2, 6, true);
        var sized = separator().sized(new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of("D", new SheetSizing.UnitEntry(size, null, null, false))));
        var shape = size.shape();
        double bore = PipeSizes.MAX_BORE;
        for (int k = 0; k < shape.nozzles().size(); k++) if (shape.nozzles().get(k).role() == EquipmentShape.Role.LIQUID_OUTLET) bore = NozzleBore.largest(shape, k);
        assertEquals(bore, sized.lines().get("oil").line().nozzle(), 0, "the smaller of its two ends");
        assertTrue(bore < PipeSizes.MAX_BORE, "this boot's outlet stands beside its saddle");
        assertEquals(PipeSizes.MAX_BORE, sized.lines().get("water").line().nozzle(), 0);
        assertEquals(PipeSizes.MAX_BORE, sized.lines().get("feed").line().nozzle(), 0);
    }

    @Test void aSuctionLinesDropFeedsItsPumpsNpsh() {
        var sized = separator().sized();
        var auto = sized.units().get("P").rating().reading(Limit.PUMP_NPSH);
        assertNotNull(auto, "a drum's outlet is no column's: it stands at grade until a height is given");
        var narrow = separator().sized(new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of("oil", new SheetSizing.LineEntry(null, null, new LineSizing.Size(.05, 1))), Map.of())).units().get("P");
        assertTrue(narrow.rating().reading(Limit.PUMP_NPSH).value() < auto.value(), "a narrower line leaves less");
    }

    @Test void aPlayersSizeIsRatedAndAutoFillsTheRest() {
        var fixed = new PumpSizing.Size(.6);
        var sized = separator().sized(new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of("P", new SheetSizing.UnitEntry(fixed, null, null, false))));
        assertEquals(fixed, sized.units().get("P").size());
        assertEquals(Lamp.YELLOW, sized.units().get("P").rating().lamp(), "far under its rated flow");
        assertNotNull(sized.units().get("D").size());
    }

    @Test void aTypeKeyStandsOverTheProposal() {
        var kept = separator().sized(new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of("T", new SheetSizing.UnitEntry(null, UnitType.SPHERE, null, false))));
        assertEquals(UnitType.SPHERE, ((TankSizing.Size) kept.units().get("T").size()).type());
        assertEquals(UnitType.FLOATING_ROOF, ((TankSizing.Size) separator().sized().units().get("T").size()).type(), "water at 340 K under its roof");
    }

    @Test void aCompressorAndATankStandOnTheirStreams() {
        var sized = separator().sized();
        assertEquals(UnitType.PISTON, ((CompressorSizing.Size) sized.units().get("C").size()).type());
        assertNotNull(sized.units().get("C").rating().reading(Limit.COMPRESSOR_DISPLACEMENT));
        assertNotNull(sized.units().get("T").rating().reading(Limit.TANK_HOLD));
    }

    /** Each heater fires at its 30 MW limit, short of an 800 K outlet; set apart, the convection coil's heat comes out of the same 30 MW. */
    @Test void aHeatersCoilsSetApartShareOneDuty() {
        var series = new Sheet().unit("H", "fired_heater", "{\"coils\":\"series\",\"temperature\":800,\"limit\":3e7}").feed("oil", "H", "a", 400, 20e5, scaled(DRY_CRUDE, 300)).product("out", "H", "b").sized();
        assertEquals(33, series.units().get("H").rating().reading(Limit.HEATER_DUTY).low(), 1e-6, "110 % of 30 MW");
        var apart = new Sheet().unit("H", "fired_heater", "{\"coils\":\"apart\",\"temperature\":800,\"convection_temperature\":600,\"limit\":3e7}")
                .feed("oil", "H", "radiant_a", 400, 20e5, scaled(DRY_CRUDE, 300)).feed("steam", "H", "convection_a", 450, 5e5, pure(WATER, 100)).product("hot", "H", "radiant_b").product("superheat", "H", "convection_b").sized();
        assertEquals(33, apart.units().get("H").rating().reading(Limit.HEATER_DUTY).low(), 1e-6);
    }

    @Test void anExchangerAndAKettleStandOnTheirStreams() {
        var sized = new Sheet().unit("E", "exchanger", "{\"target\":\"outlet\",\"side\":\"shell\",\"temperature\":360}").unit("K", "kettle", "{\"target\":\"outlet\",\"side\":\"shell\",\"temperature\":390}")
                .feed("hot", "E", "shell_a", 420, 8e5, scaled(DRY_CRUDE, 300)).feed("water", "E", "tube_a", 303, 4e5, pure(WATER, 10000)).product("hot out", "E", "shell_b").product("water out", "E", "tube_b")
                .feed("steam", "K", "tube_a", 470, 15e5, pure(WATER, 150)).feed("boil", "K", "feed", 380, 2e5, pure(WATER, 80)).product("cond", "K", "tube_b").product("vapour", "K", "gas").product("rest", "K", "liquid").sized();
        var exchanger = sized.units().get("E");
        assertEquals(Lamp.GREEN, exchanger.rating().lamp(), () -> exchanger.rating().toString());
        assertNotNull(exchanger.rating().reading(Limit.EXCHANGER_WATER_OUT));
        var kettle = sized.units().get("K");
        assertTrue(((ExchangerSizing.Size) kettle.size()).kettle());
        assertNotNull(kettle.rating().reading(Limit.KETTLE_FLUX));
    }

    /**
     * C2: a free side that cools is tower water from 25 °C, sized against it, with its water beside the rows: 23.9 kg/s a MW over its
     * full 10 K, back at 35 °C from a hot inlet. A free side that heats has no utility temperature, so it leaves no surface to read.
     */
    @Test void aFreeCoolingSideIsSizedOnTowerWater() {
        var sized = new Sheet().unit("E", "exchanger", "{\"target\":\"outlet\",\"side\":\"shell\",\"temperature\":360}").feed("hot", "E", "shell_a", 420, 8e5, scaled(DRY_CRUDE, 300)).product("out", "E", "shell_b").sized();
        var unit = sized.units().get("E");
        assertTrue(unit.size() instanceof ExchangerSizing.Size, () -> "sized: " + unit.size());
        assertEquals(35, unit.rating().reading(Limit.EXCHANGER_WATER_OUT).value(), 1e-9, "back at 35 °C");
        double duty = on(() -> at(420, 8e5, scaled(DRY_CRUDE, 300)).enthalpy() - at(360, 8e5, scaled(DRY_CRUDE, 300)).enthalpy()) * DesignBasis.DEFAULT.designFlow() / 1e6;
        assertEquals(23.9, unit.rating().values().get(Rating.WATER) / duty, .2, "kg/s per MW over 10 K");
        assertEquals(unit.rating().values().get(Rating.WATER) * 3.6, unit.rating().values().get(Rating.WATER_VOLUME), .01 * unit.rating().values().get(Rating.WATER) * 3.6, "about a tonne a cubic metre");
        var heats = new Sheet().unit("E", "exchanger", "{\"target\":\"outlet\",\"side\":\"shell\",\"temperature\":460}").feed("cold", "E", "shell_a", 420, 8e5, scaled(DRY_CRUDE, 300)).product("out", "E", "shell_b").sized();
        assertNull(heats.units().get("E").size());
        assertEquals(Lamp.NONE, heats.units().get("E").rating().lamp(), "not green: its rows have no input");
    }

    private static SheetSizing.Sized cooled(double outlet, @org.jetbrains.annotations.Nullable UnitType type) {
        var units = type == null ? Map.<String, SheetSizing.UnitEntry>of() : Map.of("A", new SheetSizing.UnitEntry(null, type, null, false));
        return new Sheet().unit("A", "cooler", "{\"target\":\"outlet\",\"temperature\":" + outlet + "}").feed("hot", "A", "a", 420, 8e5, scaled(DRY_CRUDE, 300)).product("out", "A", "b")
                .sized(new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), units));
    }

    /**
     * C2: the Cooler proposes Air at 40 °C and above, Water below; Water is green from 35 °C, yellow under it on its 10 K approach,
     * red at 25 °C, where the run stops it; held on Air, 30 °C is yellow on the air's 15 K. A water cooler from a hot inlet reads
     * what an air cooler ahead of it would take down to 40 °C.
     */
    @Test void aCoolerProposesItsTypeByItsOutlet() {
        assertTrue(cooled(313.15, null).units().get("A").size() instanceof AirCoolerSizing.Size, "air at 40 °C");
        var warm = cooled(310.15, null).units().get("A");
        assertTrue(warm.size() instanceof ExchangerSizing.Size, "water under 40 °C");
        assertEquals(Lamp.GREEN, warm.rating().lamp(), () -> "37 °C on water: " + warm.rating().readings());
        assertTrue(warm.rating().values().get(Rating.AIR_AHEAD) > 0);
        var cool = cooled(303.15, null).units().get("A");
        assertEquals(Lamp.YELLOW, cool.rating().lamp());
        assertFalse(cool.rating().reading(Limit.EXCHANGER_APPROACH).met(), "30 °C is 5 K over the water");
        var cold = cooled(283.15, null).units().get("A");
        assertEquals(Lamp.RED, cold.rating().lamp(), "stopped at 25 °C: needs refrigeration");
        var air = cooled(303.15, UnitType.AIR_COOLER).units().get("A");
        assertTrue(air.size() instanceof AirCoolerSizing.Size, "the key holds the player's type");
        assertFalse(air.rating().reading(Limit.AIR_COOLER_OUTLET).met());
        var water = cooled(340, UnitType.WATER_COOLER).units().get("A");
        assertTrue(water.size() instanceof ExchangerSizing.Size);
        double ahead = on(() -> at(420, 8e5, scaled(DRY_CRUDE, 300)).enthalpy() - at(340, 8e5, scaled(DRY_CRUDE, 300)).enthalpy()) * DesignBasis.DEFAULT.designFlow() / 1e6;
        assertEquals(ahead, water.rating().values().get(Rating.AIR_AHEAD), 1e-6 * ahead, "the whole, where the outlet stands above 40 °C");
    }

    @Test void anAirCoolerStandsOnItsStreamsAndAMixerHasNoSize() {
        var sized = new Sheet().unit("A", "cooler", "{\"target\":\"outlet\",\"temperature\":340}").unit("M", "mixer", "{}").feed("one", "M", "in/1", 420, 8e5, scaled(DRY_CRUDE, 150)).feed("two", "M", "in/2", 420, 8e5, scaled(DRY_CRUDE, 150))
                .line("oil", "M", "out", "A", "a").product("out", "A", "b").sized();
        assertNotNull(sized.units().get("A").size());
        assertNull(sized.units().get("M").size());
        assertEquals(Lamp.NONE, sized.units().get("M").rating().lamp());
    }

    // ---- S4a: the run on sized drops (D19), the facts, Size all ----

    private static FlowsheetRun run(Flowsheet sheet) {
        var run = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(sheet, CATALOG, () -> {
        });
        assertEquals(FlowsheetRun.Status.STEADY, run.status(), () -> "log " + run.log());
        return run;
    }

    /** Crude cooled on cooling water, the water in the tubes. */
    private static Sheet cooler(double water) {
        return new Sheet().unit("E", "exchanger", "{\"target\":\"outlet\",\"side\":\"shell\",\"temperature\":360}").feed("hot", "E", "shell_a", 420, 8e5, scaled(DRY_CRUDE, 300))
                .feed("water", "E", "tube_a", 303, 4e5, pure(WATER, water)).product("hot out", "E", "shell_b").product("water out", "E", "tube_b");
    }

    /** Once a unit has a size, the run reads its law at the run's flow: twice the water loses near four times as much, turbulent. */
    @Test void aSizedDropFollowsTheRunsFlow() {
        var size = new ExchangerSizing.Size(false, 1, 1, 6);
        var facts = SizingFacts.NONE.with("E", SizingFacts.UnitFacts.AUTO.with(size));
        double[] drops = new double[2];
        for (int k = 0; k < 2; k++) {
            var run = run(cooler(10000 * (k + 1)).flowsheet().with(facts));
            var in = run.streams().get("water");
            drops[k] = run.reports().get("E/tube").readings().get("tube_drop");
            assertEquals(on(() -> SizedPassages.tube(size, in, 1, THERMO)), drops[k], 1e-9, "the tubes' own law at the run's flow");
            assertEquals(in.pressure() - drops[k], run.streams().get("water out").pressure(), 1e-6);
        }
        double ratio = drops[1] / drops[0];
        assertTrue(ratio > Math.pow(2, 1.7) && ratio < 4, () -> "twice the flow: " + ratio);
    }

    /** Facts no passage reads move no number: a pump's, a drum's, a type, a line's, the basis. */
    @Test void anUnsizedSheetsRunMovesNoNumber() {
        var plain = separator().flowsheet();
        var facts = SizingFacts.NONE.with("P", SizingFacts.UnitFacts.AUTO.with(new PumpSizing.Size(.3)).with(SizingFacts.Mode.FIXED))
                .with("D", SizingFacts.UnitFacts.AUTO.with(new DrumSizing.Size(UnitType.LYING_DRUM, 2, 6, true))).with("T", SizingFacts.UnitFacts.AUTO.typed(UnitType.SPHERE))
                .with("oil", SizingFacts.LineFacts.AUTO.with(new LineSizing.Size(.1, 1)).lasting(200.)).with(new DesignBasis(1.2, 80, 50));
        var before = run(plain);
        var after = run(plain.with(facts));
        before.streams().forEach((id, stream) -> {
            var other = after.streams().get(id);
            assertEquals(stream.pressure(), other.pressure(), 0, id);
            assertEquals(stream.enthalpy(), other.enthalpy(), 0, id);
            assertArrayEquals(stream.amounts(), other.amounts(), id);
        });
    }

    /** A type key's choice is a fact: Size all proposes in that type, and the rating reads the size it holds. */
    @Test void aTypeKeyIsAFactTheRatingReads() {
        var sheet = separator().flowsheet().with(SizingFacts.NONE.with("T", SizingFacts.UnitFacts.AUTO.with(new TankSizing.Size(UnitType.SPHERE,1,6,6)).with(SizingFacts.Mode.FIXED).typed(UnitType.SPHERE)));
        var run = run(sheet);
        var all = on(() -> com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.sizeAll(sheet, run, THERMO));
        var held = all.sheet().sizing().unit("T");
        assertEquals(UnitType.SPHERE, held.type());
        assertEquals(UnitType.SPHERE, ((TankSizing.Size) held.size()).type());
        assertEquals(held.size(), on(() -> SheetSizing.rate(all.sheet(), run, THERMO)).units().get("T").size());
    }

    /** Size all's one edit: Auto items take the proposal, Fixed items keep theirs, a deleted item's facts go, the sheet it was given stays. */
    @Test void sizeAllTakesAutoAndKeepsFixed() {
        var fixed = new PumpSizing.Size(.6);
        var stale = new DrumSizing.Size(UnitType.LYING_DRUM, 9, 30, true);
        var facts = SizingFacts.NONE.with("P", SizingFacts.UnitFacts.AUTO.with(fixed).with(SizingFacts.Mode.FIXED)).with("D", SizingFacts.UnitFacts.AUTO.with(stale))
                .with("gone", SizingFacts.UnitFacts.AUTO.with(new PumpSizing.Size(.2)));
        var sheet = separator().flowsheet().with(facts);
        var run = run(sheet);
        var all = on(() -> com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.sizeAll(sheet, run, THERMO));
        var applied = all.sheet().sizing();
        assertEquals(fixed, applied.unit("P").size());
        assertEquals(SizingFacts.Mode.FIXED, applied.unit("P").mode());
        assertEquals(all.sized().units().get("D").size(), applied.unit("D").size());
        assertNotEquals(stale, applied.unit("D").size(), "Auto proposes again");
        assertEquals(all.sized().lines().get("oil").size(), applied.line("oil").size());
        assertEquals(SizingFacts.UnitFacts.AUTO, applied.unit("gone"));
        assertEquals(facts, sheet.sizing(), "the sheet it was given stays");
        assertSame(run, all.run(), "no size here moves the run");
    }

    // ---- P3-01: the ejector is sized on the world's capacity at the sheet's motive pressure ----

    /** An ejector tile on nitrogen with a little steam at 20 kPa, to 50 kPa on steam at {@code motive} Pa, its Motive port free. */
    private static Flowsheet ejector(double motive) {
        var load = new LinkedHashMap<String, Double>();
        load.put(FluidMaterialCatalog.NITROGEN, 10.);
        load.put("Water", .5);
        var params = new Params(JsonParser.parseString("{\"discharge\":5e4,\"motive\":" + motive + "}").getAsJsonObject());
        var units = List.of(new Flowsheet.Unit("J", "ejector", "J-101", 0, 0, params));
        var streams = List.of(new Flowsheet.Stream("load", "load", null, new Flowsheet.End("J", com.wormzjl.icheme.science.flowsheet.unit.EjectorUnit.SUCTION),
                        new Flowsheet.Feed(323.15, 2e4, load, List.of())),
                new Flowsheet.Stream("out", "out", new Flowsheet.End("J", com.wormzjl.icheme.science.flowsheet.unit.EjectorUnit.DISCHARGE), null, null));
        return new Flowsheet(new Flowsheet.Basis(PACKAGE, "test", AXIS), units, streams, FlowsheetSolver.Settings.DEFAULT);
    }

    /** The world's set of {@code suction} m bore at 20 kPa on steam at {@code motive} Pa, m³/h. */
    private static double takes(double suction, double motive) {
        return new com.wormzjl.icheme.science.machine.SteamEjector(suction).capacity(2e4, motive, 1) * 3600;
    }

    /**
     * Auto's bore is the smallest whose world set takes the load with its spare at the sheet's motive: on 5 bar steam the set takes
     * 0.41 of what it takes on the door's 10 bar, so the same load needs a wider suction; at 10 bar the size is the one the area at
     * the vacuum speed gave before (finding P3-01).
     */
    @Test void anEjectorIsSizedOnTheWorldsCapacityAtItsMotive() {
        assertEquals(.41, Math.round(100 * com.wormzjl.icheme.science.machine.SteamEjector.motiveShare(5e5)) / 100., 1e-9);
        assertEquals(1, com.wormzjl.icheme.science.machine.SteamEjector.motiveShare(1e6), 1e-12);
        double[] grid = UnitSize.grid(EquipmentShape.Kind.EJECTOR), bores = new double[2], motives = {1e6, 5e5};
        for (int k = 0; k < motives.length; k++) {
            double motive = motives[k];
            var sheet = ejector(motive);
            var run = on(() -> run(sheet));
            var sized = on(() -> SheetSizing.rate(sheet, run, THERMO)).units().get("J");
            double suction = ((EjectorSizing.Size) sized.size()).suction();
            double held = Selection.spared(run.streams().get("load").state().volume() * DesignBasis.DEFAULT.designFlow() * 3600);
            assertTrue(takes(suction, motive) >= held, motive + " Pa: " + suction + " m takes " + takes(suction, motive) + " of the " + held + " m³/h held");
            for (double smaller : grid)
                if (smaller < suction) assertTrue(takes(smaller, motive) < held, motive + " Pa: the smallest that holds the spare, not " + smaller);
            bores[k] = suction;
        }
        double speed = Limit.VACUUM_SPEED.value(.2);
        assertEquals(Math.PI / 4 * bores[0] * bores[0] * speed * 3600, takes(bores[0], 1e6), 1e-9 * takes(bores[0], 1e6), "10 bar: the area at the vacuum speed");
        assertTrue(bores[1] > bores[0], "5 bar steam needs a wider suction: " + bores[1] + " m against " + bores[0]);
    }
}
