package com.wormzjl.icheme.science.flowsheet;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The column block's door (batch 2026-11-02-process-simulator, plan section 3.11): what needs no solve. {@link FlowsheetColumnTest} holds what does. */
final class FlowsheetColumnDoorTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final String NETWORK = CATALOG.presets().network().packageId();
    private static final V3ColumnInput BASE = com.wormzjl.icheme.science.column.v3.V3ColumnPresets.input(CATALOG.presets().column(CATALOG.presets().network().defaultColumnPreset()), CATALOG);
    private static final List<String> AXIS = FluidThermodynamics.forNetwork(CATALOG, NETWORK).components();

    private static List<String> ports(Params door) {
        return UnitTypes.model("column").ports(door).stream().map(Port::id).toList();
    }

    /** The door carries the plant form alone: what it has no row for is refused, not dropped. */
    @Test void itRefusesWhatItDoesNotCarry() {
        var further = BASE.withFurtherFeeds(List.of(new com.wormzjl.icheme.science.column.v3.V3FeedSpec(1, 400, BASE.feedComponentMolarFlowsMolPerSecond())));
        // An amine column with a reflux ratio: its service returns all of its condensate.
        var amine = BASE.withChemistry(new com.wormzjl.icheme.science.column.v3.V3Chemistry("Monoethanolamine", 0));
        for (var input : List.of(further, amine)) {
            var refused = assertThrows(IllegalArgumentException.class, () -> ColumnDoor.from(input, ColumnComponents.Condenser.AIR_COOLER));
            assertEquals("The column's door has no " + com.wormzjl.icheme.science.equipment.ColumnService.beyond(input), refused.getMessage());
        }
        assertEquals("reflux ratio in amine service", com.wormzjl.icheme.science.equipment.ColumnService.beyond(amine));
    }

    /**
     * A column in amine service (batch 2026-12-25-amine-absorption): the door names its service and gives back the request, and
     * its products are the off gas and the bottoms alone. A template puts the door back in hydrocarbon service.
     */
    @Test void anAmineColumnHasTwoProducts() {
        var full = com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.regenerator(com.wormzjl.icheme.science.column.v3.V3AmineTestInputs.MEA, 30, .45, 0, 373.15, 16, 3, 2e5, 7.5e6);
        // The door names the compounds its feed holds; the test column's basis has two more, at zero.
        double[] flows = full.feedComponentMolarFlowsMolPerSecond();
        int[] held = java.util.stream.IntStream.range(0, flows.length).filter(c -> flows[c] > 0).toArray();
        var input = new V3ColumnInput(full.schemaVersion(), full.packageId(), full.assayId(), new com.wormzjl.icheme.science.column.v3.V3ComponentBasis(java.util.Arrays.stream(held).mapToObj(full.componentBasis()::componentId).toList()),
                java.util.Arrays.stream(held).mapToDouble(c -> flows[c]).toArray(), full.feedTemperatureKelvin(), full.stageCount(), full.feedStageNumber(), full.topPressurePascal(), full.stagePressureDropPascal(),
                full.specifications(), List.of()).withChemistry(full.chemistry());
        var params = ColumnDoor.from(input, ColumnComponents.Condenser.EXCHANGER);
        var door = ColumnDoor.of(params);
        assertEquals(com.wormzjl.icheme.science.equipment.ColumnService.AMINE, door.service());
        assertEquals(List.of("feed", "overhead", "bottoms", "condenser_in", "condenser_out", "reboiler_in", "reboiler_out"), ports(params));
        assertEquals(input, door.solvent(input.packageId(), input.componentBasis().componentIds(), input.feedComponentMolarFlowsMolPerSecond(), 373.15, List.of()));
        var crude = ColumnDoor.of(ColumnDoor.template(params, new com.wormzjl.icheme.science.column.v3.V3ColumnTemplate(0, 20, 10, 320, 2, 3, 1.5, 3, List.of(), List.of(), List.of())));
        assertEquals(com.wormzjl.icheme.science.equipment.ColumnService.HYDROCARBON, crude.service());
        params.json().addProperty("service", "BRINE");
        assertEquals("unit.setting", assertThrows(FlowsheetFailure.class, () -> ColumnDoor.of(params)).key());
    }

    @Test void itsPortsFollowItsDoor() {
        assertFalse(ports(ColumnDoor.from(BASE, ColumnComponents.Condenser.AIR_COOLER)).contains("condenser_in"), "an air cooler has no cooling pair");
        var exchanger = ports(ColumnDoor.from(BASE, ColumnComponents.Condenser.EXCHANGER));
        assertTrue(exchanger.containsAll(List.of("feed", "overhead", "distillate", "water", "bottoms", "condenser_in", "condenser_out", "pa/1/in", "pa/1/out", "steam/1", "draw/1")));
        assertEquals(BASE.pumparounds().size() * 2 + BASE.steamFeeds().size() + BASE.sideDraws().size() + 7, exchanger.size(), "one pair a pumparound, a port a steam or draw row");
        var boiled = ColumnDoor.from(BASE, ColumnComponents.Condenser.AIR_COOLER);
        boiled.json().addProperty("reboiler_duty", 5e6);
        assertTrue(ports(boiled).contains("reboiler_in"), "reboiler duty brings the kettle's tube side");
        assertFalse(ports(ColumnDoor.from(BASE, ColumnComponents.Condenser.AIR_COOLER)).contains("reboiler_in"), "and none brings none");
    }

    @Test void aRowKeepsItsPortWhenAnotherGoes() {
        var door = ColumnDoor.from(BASE, ColumnComponents.Condenser.EXCHANGER);
        door.json().getAsJsonArray("pumparounds").remove(0);
        var ports = ports(door);
        assertFalse(ports.contains("pa/1/in"));
        assertTrue(ports.contains("pa/2/in"), "PA 2 keeps its id");
    }

    @Test void theDoorHoldsWhatTheCalculatorHolds() {
        var door = ColumnDoor.of(ColumnDoor.from(BASE, ColumnComponents.Condenser.EXCHANGER));
        assertEquals(BASE.stageCount(), door.stages());
        assertEquals(BASE.feedStageNumber(), door.feedStage());
        assertEquals(BASE.topPressurePascal(), door.topPressure(), 0);
        assertEquals(BASE.columnDiameterMetres(), door.diameter(), 0);
        assertEquals(BASE.sideDraws().size(), door.draws().size());
        assertEquals(BASE.pumparounds().getFirst().dutyWatts(), door.pumparounds().getFirst().duty(), 0);
        assertEquals(BASE.steamFeeds().getFirst().temperatureKelvin(), door.steam().getFirst().temperature(), 0);
    }

    @Test void twoRowsCannotShareAnId() {
        var door = ColumnDoor.from(BASE, ColumnComponents.Condenser.EXCHANGER);
        door.json().getAsJsonArray("draws").get(1).getAsJsonObject().addProperty("id", "1");
        assertEquals("column.row_id", assertThrows(FlowsheetFailure.class, () -> ColumnDoor.of(door)).key());
    }

    private static Flowsheet.Feed crude(double temperature, double pressure, double waterFlow) {
        var ids = BASE.componentBasis().componentIds();
        var amounts = new LinkedHashMap<String, Double>();
        double[] flows = BASE.feedComponentMolarFlowsMolPerSecond();
        for (int i = 0; i < flows.length; i++) if (flows[i] > 0) amounts.put(ids.get(i), flows[i]);
        if (waterFlow > 0) amounts.put("Water", waterFlow);
        return new Flowsheet.Feed(temperature, pressure, amounts, List.of());
    }

    private static FlowsheetRun alone(Flowsheet.Feed feed) {
        var unit = new Flowsheet.Unit("T", "column", "T", 0, 0, ColumnDoor.from(BASE, ColumnComponents.Condenser.AIR_COOLER));
        var line = new Flowsheet.Stream("feed", "feed", null, new Flowsheet.End("T", "feed"), feed);
        return com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(new Flowsheet(new Flowsheet.Basis(NETWORK, "test", AXIS), List.of(unit), List.of(line), FlowsheetSolver.Settings.DEFAULT), CATALOG, () -> {
        });
    }

    @Test void itRefusesWhatV3CannotTake() {
        var wet = alone(crude(330, 2.7e5, 2000));
        assertEquals(FlowsheetRun.Status.FAILED, wet.status());
        assertEquals("column.liquid_water", wet.log().getFirst().key(), () -> "liquid water has no place on V3's feed: log " + wet.log());
    }
}
