package com.wormzjl.icheme.science.assembly;

import com.wormzjl.icheme.science.assembly.AssemblyReport.PortState;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.Blueprint.Slot;
import com.wormzjl.icheme.science.assembly.PortGraph.Fitting;
import com.wormzjl.icheme.science.assembly.PortGraph.NotLoaded;
import com.wormzjl.icheme.science.assembly.PortGraph.OpenEnd;
import com.wormzjl.icheme.science.assembly.PortGraph.Port;
import com.wormzjl.icheme.science.assembly.PortGraph.Racked;
import com.wormzjl.icheme.science.assembly.PortGraph.Unit;
import com.wormzjl.icheme.science.assembly.TestGraph.F;
import com.wormzjl.icheme.science.assembly.TestGraph.Out;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser;
import com.wormzjl.icheme.science.equipment.ColumnComponents.Pump;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.ColumnTrays.Pumparound;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.wormzjl.icheme.science.assembly.ColumnBlueprint.*;
import static com.wormzjl.icheme.science.assembly.TestGraph.*;
import static com.wormzjl.icheme.science.equipment.EquipmentShape.Role.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The assembly matcher on hand-built pipes (batch 2026-10-26-multi-machine-framework, plan sections 5 and 6): every case
 * of the column's design table is complete on its plant built as designed, and each fault a player can build gives its
 * state on the slot it concerns.
 */
class AssemblyMatcherTest {
    private static final int TRAYS = 20, SUMP = TRAYS + 1;

    /** A column plant: its graph and its units by part. */
    private record Plant(ColumnTrays trays, TestGraph graph, Map<String, Unit> units) {
        Unit unit(String part) {
            return Objects.requireNonNull(units.get(part), part);
        }

        AssemblyReport match(Long... taken) {
            return AssemblyMatcher.match(ColumnBlueprint.of(trays), graph, unit("column"), Set.of(taken));
        }
    }

    private static ColumnTrays trays(Condenser condenser, boolean ejector, boolean kettle, List<Integer> steam, Pump reflux, int draws, List<Pump> pumparounds) {
        var drawTrays = List.of(3, 6, 9, 12).subList(0, draws);
        var pas = new ArrayList<Pumparound>();
        for (int i = 0; i < pumparounds.size(); i++) pas.add(new Pumparound(4 + 4 * i, 2 + 4 * i));
        return new ColumnTrays(TRAYS, 10, drawTrays, steam, pas, new ColumnComponents(condenser, reflux, pumparounds, ejector, kettle));
    }

    /** One case of each kind: air cooler, standard pumps, a kettle, two draws, one tray steam stage, two pumparounds. */
    private static ColumnTrays basic() {
        return trays(Condenser.AIR_COOLER, false, true, List.of(18), Pump.STANDARD, 2, List.of(Pump.STANDARD, Pump.STANDARD));
    }

    @Test void aColumnNamesAnExchangerConfigurationMismatch() {
        var old=trays(Condenser.EXCHANGER,false,true,List.of(),Pump.STANDARD,0,List.of());
        var plant=ideal(old);
        assertTrue(plant.match().complete());
        var requested=old.withComponents(old.components().withExchangers(new ColumnComponents.Exchangers(
                com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW,
                com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD,List.of())));
        var report=AssemblyMatcher.match(ColumnBlueprint.of(requested),plant.graph(),plant.unit("column"),Set.of());
        assertEquals(State.CONFIGURATION,report.slot(new Slot("condenser",0)).state());
        assertFalse(report.complete());
    }

    /**
     * The plant {@code trays} asks for, piped as designed. The receiver's condensate enters its second side connection;
     * an even pumparound passes its cooler before its pump, and an In-line Pump of an even pumparound sits on its return.
     */
    private static Plant ideal(ColumnTrays trays) {
        var g = new TestGraph();
        var c = trays.components();
        var units = new HashMap<String, Unit>();
        var roles = new ArrayList<>(List.of(VAPOUR_OUTLET, REFLUX, FEED));
        for (int i = 0; i < trays.pumparounds().size(); i++) roles.addAll(List.of(PUMPAROUND_DRAW, RETURN));
        if (c.kettle()) roles.add(VAPOUR_RETURN);
        for (int i = 0; i < trays.draws().size(); i++) roles.add(DRAW);
        for (int i = 0; i < trays.steam().size(); i++) roles.add(STEAM);
        roles.add(BOTTOMS);
        var column = g.unit(Kind.COLUMN, roles.toArray(Role[]::new));
        units.put("column", column);

        var overhead = port(column, VAPOUR_OUTLET);
        if (c.ejector() && !c.vacuumPump()) {
            var ejector = g.unit(Kind.EJECTOR, SUCTION, DISCHARGE, MOTIVE);
            units.put("ejector", ejector);
            g.pipe(overhead, port(ejector, SUCTION));
            g.outside(port(ejector, MOTIVE), valveBack());
            overhead = port(ejector, DISCHARGE);
        }
        Unit condenser;
        Port condensate;
        if (c.condenser() == Condenser.AIR_COOLER) {
            condenser = g.unit(Kind.AIR_COOLER, PROCESS_INLET, PROCESS_OUTLET);
            g.pipe(overhead, port(condenser, PROCESS_INLET));
            condensate = port(condenser, PROCESS_OUTLET);
        } else if (c.condenser() == Condenser.AIR_THEN_WATER) {
            // The air cooler, then the water trim on its shell side (COOLER_MODEL_PLAN.md section 6).
            condenser = g.unit(Kind.AIR_COOLER, PROCESS_INLET, PROCESS_OUTLET);
            g.pipe(overhead, port(condenser, PROCESS_INLET));
            var trim = g.unit(Kind.EXCHANGER, TUBE_INLET, TUBE_OUTLET, SHELL_INLET, SHELL_OUTLET);
            units.put("trim_condenser", trim);
            g.pipe(port(condenser, PROCESS_OUTLET), port(trim, SHELL_INLET));
            condensate = port(trim, SHELL_OUTLET);
        } else {
            condenser = g.unit(Kind.EXCHANGER, TUBE_INLET, TUBE_OUTLET, SHELL_INLET, SHELL_OUTLET);
            g.pipe(overhead, port(condenser, SHELL_INLET));
            condensate = port(condenser, SHELL_OUTLET);
        }
        units.put("condenser", condenser);
        // A service that returns all of its condensate takes any drum: a standing one without a boot here.
        boolean refluxed = !c.overhead().parts();
        var receiver = refluxed ? g.drum(false, false, VAPOUR_OUTLET, LIQUID_OUTLET, SIDE, SIDE) : g.drum(true, true, VAPOUR_OUTLET, LIQUID_OUTLET, BOOT_DRAIN, SIDE, SIDE);
        units.put("receiver", receiver);
        g.pipe(condensate, port(receiver, SIDE, 1));
        if (c.vacuumPump()) {
            var vacuum = g.unit(c.vacuum() == ColumnComponents.Vacuum.DRY_SCREW ? Kind.DRY_SCREW_PUMP : Kind.LIQUID_RING_PUMP, SUCTION, DISCHARGE);
            units.put("vacuum_pump", vacuum);
            g.pipe(port(receiver, VAPOUR_OUTLET), port(vacuum, SUCTION));
            g.outside(port(vacuum, DISCHARGE), valve());
        } else g.outside(port(receiver, VAPOUR_OUTLET), valve());
        // Behind an ejector the receiver stands at the ejector's discharge: its water needs no pump.
        if (refluxed) {
            // No water line.
        } else if (c.vacuumPump()) product(g, c, units, "water_pump", port(receiver, BOOT_DRAIN));
        else g.outside(port(receiver, BOOT_DRAIN), valve());

        if (refluxed) {
            if (c.refluxPump() == Pump.STANDARD) {
                var pump = g.unit(Kind.PUMP, SUCTION, DISCHARGE);
                units.put("reflux_pump", pump);
                g.pipe(port(receiver, LIQUID_OUTLET), port(pump, SUCTION));
                g.pipe(port(pump, DISCHARGE), port(column, REFLUX), valve());
            } else g.pipe(port(receiver, LIQUID_OUTLET), port(column, REFLUX), inlinePump(), valve());
        }
        var refluxBranches = new Out[]{new Out(List.of(valve()), port(column, REFLUX)), new Out(List.of(valve()), null)};
        if (refluxed) {
            // Its pump and valve lead straight to the reflux nozzle, above.
        } else if (c.refluxPump() == Pump.STANDARD) {
            var pump = g.unit(Kind.PUMP, SUCTION, DISCHARGE);
            units.put("reflux_pump", pump);
            g.pipe(port(receiver, LIQUID_OUTLET), port(pump, SUCTION));
            g.tee(port(pump, DISCHARGE), List.of(), refluxBranches);
        } else g.tee(port(receiver, LIQUID_OUTLET), List.of(inlinePump()), refluxBranches);

        // The feed and the steam come in: walked out from the column, their arrows point back along the walk.
        g.outside(port(column, FEED), valveBack());
        for (int i = 0; i < trays.steam().size(); i++) g.outside(port(column, STEAM, i), valveBack());
        for (int i = 0; i < trays.draws().size(); i++) product(g, c, units, "draw_pump" + (i + 1), port(column, DRAW, i));
        for (int i = 0; i < trays.pumparounds().size(); i++) {
            var cooler = g.unit(Kind.EXCHANGER, TUBE_INLET, TUBE_OUTLET, SHELL_INLET, SHELL_OUTLET);
            units.put("pa_cooler" + (i + 1), cooler);
            boolean even = (i + 1) % 2 == 0;
            if (c.pumparoundPumps().get(i) == Pump.IN_LINE) {
                g.pipe(port(column, PUMPAROUND_DRAW, i), port(cooler, SHELL_INLET), even ? new F[0] : new F[]{inlinePump()});
                g.pipe(port(cooler, SHELL_OUTLET), port(column, RETURN, i), even ? new F[]{inlinePump()} : new F[0]);
                continue;
            }
            var pump = g.unit(Kind.PUMP, SUCTION, DISCHARGE);
            units.put("pa_pump" + (i + 1), pump);
            if (even) {
                g.pipe(port(column, PUMPAROUND_DRAW, i), port(cooler, SHELL_INLET));
                g.pipe(port(cooler, SHELL_OUTLET), port(pump, SUCTION));
                g.pipe(port(pump, DISCHARGE), port(column, RETURN, i));
            } else {
                g.pipe(port(column, PUMPAROUND_DRAW, i), port(pump, SUCTION));
                g.pipe(port(pump, DISCHARGE), port(cooler, SHELL_INLET));
                g.pipe(port(cooler, SHELL_OUTLET), port(column, RETURN, i));
            }
        }
        if (c.kettle()) {
            var kettle = g.unit(Kind.KETTLE, TUBE_INLET, TUBE_OUTLET, FEED, VAPOUR_OUTLET, LIQUID_OUTLET);
            units.put("kettle", kettle);
            g.pipe(port(column, BOTTOMS), port(kettle, FEED));
            g.pipe(port(kettle, VAPOUR_OUTLET), port(column, VAPOUR_RETURN));
            product(g, c, units, "bottoms_pump", port(kettle, LIQUID_OUTLET));
        } else product(g, c, units, "bottoms_pump", port(column, BOTTOMS));
        return new Plant(trays, g, units);
    }

    /** A liquid product's line out through its valve, under a vacuum behind a pump of the reflux pump's kind. */
    private static void product(TestGraph g, ColumnComponents c, Map<String, Unit> units, String name, Port from) {
        if (!c.ejector()) g.outside(from, valve());
        else if (c.refluxPump() == Pump.IN_LINE) g.outside(from, inlinePump(), valve());
        else {
            var pump = g.unit(Kind.PUMP, SUCTION, DISCHARGE);
            units.put(name, pump);
            g.pipe(from, port(pump, SUCTION));
            g.outside(port(pump, DISCHARGE), valve());
        }
    }

    /**
     * A column on a vacuum pump (batch 2026-12-22-test-world-vacuum-unit): complete with the pump on the receiver's vapour
     * outlet and one before the valve of every liquid product, standard or in-line, on the column's bottoms or a kettle's; a
     * bottoms line without its pump leaves that slot missing alone.
     */
    @Test
    void aColumnOnAVacuumPumpLiftsEveryLiquidProductThroughAPump() {
        for (var vacuum : List.of(ColumnComponents.Vacuum.LIQUID_RING, ColumnComponents.Vacuum.DRY_SCREW))
            for (var reflux : Pump.values())
                for (boolean kettle : new boolean[]{false, true})
                    for (int draws = 0; draws <= 2; draws++) {
                        var design = trays(Condenser.EXCHANGER, true, kettle, kettle ? List.of() : List.of(SUMP), reflux, draws, List.of(Pump.STANDARD));
                        var trays = design.withComponents(design.components().withVacuum(vacuum));
                        var plant = ideal(trays);
                        var report = plant.match();
                        assertTrue(report.complete(), () -> trays + " -> " + report.slots());
                        assertEquals(plant.units().size(), report.members().size(), trays::toString);
                        assertEquals(State.OK, report.slot(BOTTOMS_PUMP).state());
                        if (draws == 2) assertEquals(State.OK, report.slot(drawPump(2)).state());
                    }
        // The same column designed without a vacuum: its lines have no product pumps.
        var atmospheric = ColumnBlueprint.of(basic()).slots();
        assertFalse(atmospheric.contains(BOTTOMS_PUMP) || atmospheric.contains(drawPump(1)), atmospheric::toString);
        // A plant built for an atmospheric column, matched against the vacuum design: the pumps are what it lacks.
        var plain = trays(Condenser.EXCHANGER, false, false, List.of(SUMP), Pump.STANDARD, 1, List.of());
        var built = ideal(plain);
        var asked = trays(Condenser.EXCHANGER, true, false, List.of(SUMP), Pump.STANDARD, 1, List.of());
        var report = AssemblyMatcher.match(ColumnBlueprint.of(asked.withComponents(asked.components().withVacuum(ColumnComponents.Vacuum.LIQUID_RING))), built.graph(), built.unit("column"), Set.of());
        for (var slot : List.of(VACUUM_PUMP, WATER_PUMP, drawPump(1), BOTTOMS_PUMP)) assertSlot(report, slot, State.MISSING);
    }

    /**
     * A column on a steam ejector (batch 2026-12-22-test-world-vacuum-unit): complete with the ejector's motive steam through a
     * valve and a pump before the valve of every draw and of the bottoms; the receiver's water leaves through its valve alone. A
     * steam line without a valve leaves the motive valve missing alone, and a valve that points away from the nozzle is backwards.
     */
    @Test
    void aColumnOnAnEjectorTakesItsMotiveSteamThroughAValve() {
        for (var condenser : java.util.EnumSet.range(Condenser.AIR_COOLER, Condenser.AIR_THEN_WATER))
            for (boolean kettle : new boolean[]{false, true})
                for (int draws = 0; draws <= 2; draws++) {
                    var trays = trays(condenser, true, kettle, kettle ? List.of() : List.of(SUMP), Pump.STANDARD, draws, List.of(Pump.STANDARD));
                    var plant = ideal(trays);
                    var report = plant.match();
                    assertTrue(report.complete(), () -> trays + " -> " + report.slots());
                    assertEquals(plant.units().size(), report.members().size(), trays::toString);
                    for (var slot : List.of(MOTIVE_VALVE, BOTTOMS_PUMP, WATER_VALVE)) assertEquals(State.OK, report.slot(slot).state());
                    if (draws == 2) assertEquals(State.OK, report.slot(drawPump(2)).state());
                    assertFalse(report.slots().stream().anyMatch(s -> s.slot().equals(WATER_PUMP) || s.slot().equals(VACUUM_PUMP)));
                }
        var trays = trays(Condenser.EXCHANGER, true, false, List.of(SUMP), Pump.STANDARD, 1, List.of());
        var bare = ideal(trays);
        bare.graph().outside(port(bare.unit("ejector"), MOTIVE));
        assertOnly(bare.match(), MOTIVE_VALVE, State.MISSING);
        var turned = ideal(trays);
        turned.graph().outside(port(turned.unit("ejector"), MOTIVE), valve());
        assertOnly(turned.match(), MOTIVE_VALVE, State.VALVE_REVERSED);
    }

    /**
     * A column in amine service (batch 2026-12-25-amine-absorption): complete with any drum, its reflux pump and valve straight to
     * the reflux nozzle and two product valves, off gas and bottoms; a reflux line without its valve leaves that slot missing alone.
     */
    @Test
    void aColumnThatReturnsAllOfItsCondensateIsComplete() {
        for (var condenser : java.util.EnumSet.range(Condenser.AIR_COOLER, Condenser.AIR_THEN_WATER))
            for (var vacuum : new ColumnComponents.Vacuum[] {null, ColumnComponents.Vacuum.LIQUID_RING, ColumnComponents.Vacuum.EJECTOR})
                for (var reflux : Pump.values()) {
                    var design = trays(condenser, vacuum != null, true, List.of(), reflux, 0, List.of());
                    var components = design.components().withCondensate(com.wormzjl.icheme.science.equipment.Condensate.RETURNED);
                    var trays = design.withComponents(vacuum == null ? components : components.withVacuum(vacuum));
                    var plant = ideal(trays);
                    var report = plant.match();
                    assertTrue(report.complete(), () -> trays + " -> " + report.slots());
                    assertTrue(report.ports().stream().noneMatch(p -> p.state() == PortState.NEEDED), () -> trays + " -> " + report.ports());
                    assertEquals(plant.units().size(), report.members().size(), trays::toString);
                    assertEquals(List.of(), report.slots().stream().filter(s -> List.of(WATER_VALVE, WATER_PUMP, REFLUX_TEE, DISTILLATE_VALVE).contains(s.slot())).toList());
                }
        var design = trays(Condenser.EXCHANGER, false, true, List.of(), Pump.STANDARD, 0, List.of());
        var bare = ideal(design.withComponents(design.components().withCondensate(com.wormzjl.icheme.science.equipment.Condensate.RETURNED)));
        bare.graph().cut(port(bare.unit("reflux_pump"), DISCHARGE));
        assertSlot(bare.match(), REFLUX_VALVE, State.MISSING);
        assertSlot(bare.match(), OFFGAS_VALVE, State.OK);
    }

    private static void assertSlot(AssemblyReport report, Slot slot, State state) {
        assertEquals(state, report.slot(slot).state(), () -> slot + " in " + report.slots());
    }

    private static PortState portState(AssemblyReport report, Unit unit, Role role, int ordinal) {
        return report.ports().stream().filter(p -> p.unit() == unit.origin() && p.role() == role && p.ordinal() == ordinal).findFirst()
                .orElseThrow(() -> new AssertionError("No port " + role + " " + ordinal)).state();
    }

    /** Every slot in place except {@code faulty}, which has {@code state}. */
    private static void assertOnly(AssemblyReport report, Slot faulty, State state) {
        for (var s : report.slots())
            assertEquals(s.slot().equals(faulty) ? state : State.OK, s.state(), () -> s.slot() + " in " + report.slots());
    }

    @Test
    void everyCaseOfTheDesignTableIsCompleteOnItsPlantBuiltAsDesigned() {
        // Plan section 5.5: condenser x top pressure x column bottom with tray steam x reflux pump x draws x pumparound pumps.
        var bottoms = List.<Map.Entry<Boolean, List<Integer>>>of(Map.entry(true, List.of()), Map.entry(true, List.of(18)), Map.entry(true, List.of(17, 18)),
                Map.entry(true, List.of(SUMP)), Map.entry(true, List.of(18, SUMP)), Map.entry(false, List.of(SUMP)), Map.entry(false, List.of(18, SUMP)));
        var pumpSets = new ArrayList<List<Pump>>();
        for (int n = 0; n <= ColumnTrays.MAX_PUMPAROUNDS; n++)
            for (int bits = 0; bits < 1 << n; bits++) {
                var pumps = new ArrayList<Pump>();
                for (int i = 0; i < n; i++) pumps.add((bits >> i & 1) == 1 ? Pump.IN_LINE : Pump.STANDARD);
                pumpSets.add(pumps);
            }
        int cases = 0;
        for (var condenser : java.util.EnumSet.range(Condenser.AIR_COOLER, Condenser.AIR_THEN_WATER))
            for (boolean ejector : new boolean[]{false, true})
                for (var bottom : bottoms)
                    for (var reflux : Pump.values())
                        for (int draws = 0; draws <= ColumnTrays.MAX_DRAWS; draws++)
                            for (var pumps : pumpSets) {
                                var trays = trays(condenser, ejector, bottom.getKey(), bottom.getValue(), reflux, draws, pumps);
                                var plant = ideal(trays);
                                var report = plant.match();
                                assertTrue(report.complete(), () -> trays + " -> " + report.slots());
                                assertTrue(report.ports().stream().noneMatch(p -> p.state() == PortState.NEEDED), () -> trays + " -> " + report.ports());
                                assertEquals(plant.units().size(), report.members().size(), trays::toString);
                                cases++;
                            }
        assertEquals(8680 * 3 / 2, cases);
    }

    @Test
    void theColumnAloneLeavesEveryOtherSlotMissingAndItsLinePortsNeeded() {
        var g = new TestGraph();
        var column = g.unit(Kind.COLUMN, VAPOUR_OUTLET, REFLUX, FEED, PUMPAROUND_DRAW, RETURN, PUMPAROUND_DRAW, RETURN, VAPOUR_RETURN, DRAW, DRAW, STEAM, BOTTOMS);
        var report = AssemblyMatcher.match(ColumnBlueprint.of(basic()), g, column, Set.of());
        for (var s : report.slots()) assertEquals(s.slot().equals(COLUMN) ? State.OK : State.MISSING, s.state(), s.slot()::toString);
        for (var p : report.ports()) assertEquals(PortState.NEEDED, p.state(), () -> p.role() + " " + p.ordinal());
        assertEquals(List.of(column.origin()), report.members());
        assertFalse(report.complete());
    }

    @Test
    void aPartlyConnectedUnitIsFoundAndItsFreePortStaysNeeded() {
        var plant = ideal(basic());
        plant.graph().cut(port(plant.unit("receiver"), BOOT_DRAIN));
        var report = plant.match();
        assertOnly(report, WATER_VALVE, State.MISSING);
        assertEquals(PortState.NEEDED, portState(report, plant.unit("receiver"), BOOT_DRAIN, 0));
        assertEquals(PortState.CONNECTED, portState(report, plant.unit("receiver"), SIDE, 1));
        assertEquals(PortState.UNUSED, portState(report, plant.unit("receiver"), SIDE, 0));
    }

    @Test
    void anOverheadPipeThatStopsShortIsAnOpenEndAtItsLastBlock() {
        var plant = ideal(basic());
        long end = plant.graph().end(port(plant.unit("column"), VAPOUR_OUTLET), OpenEnd::new, 4);
        var report = plant.match();
        assertSlot(report, CONDENSER, State.OPEN_END);
        assertEquals(end, report.slot(CONDENSER).at());
        // The rest of the overhead system is not reached from the column, so it is missing.
        assertSlot(report, RECEIVER, State.MISSING);
        assertSlot(report, REFLUX_PUMP, State.MISSING);
        assertSlot(report, FEED_VALVE, State.OK);
    }

    @Test
    void aLineIntoAnUnloadedChunkIsNotChecked() {
        var plant = ideal(basic());
        plant.graph().end(port(plant.unit("column"), DRAW, 1), last -> new NotLoaded(last + 1), 2);
        assertOnly(plant.match(), drawValve(2), State.NOT_LOADED);
    }

    @Test
    void aRefluxPumpTurnedRoundIsOnTheWrongPortAndTheLineGoesOnThroughIt() {
        var plant = ideal(basic());
        var g = plant.graph();
        var pump = plant.unit("reflux_pump");
        g.pipe(port(plant.unit("receiver"), LIQUID_OUTLET), port(pump, DISCHARGE));
        g.tee(port(pump, SUCTION), List.of(), new Out(List.of(valve()), port(plant.unit("column"), REFLUX)), new Out(List.of(valve()), null));
        var report = plant.match();
        assertOnly(report, REFLUX_PUMP, State.WRONG_PORT);
        assertEquals("backwards", report.slot(REFLUX_PUMP).detail());
    }

    @Test
    void aPumparoundOnItsCoolersTubeSideIsOnTheWrongPort() {
        var plant = ideal(basic());
        var g = plant.graph();
        var cooler = plant.unit("pa_cooler1");
        g.pipe(port(plant.unit("pa_pump1"), DISCHARGE), port(cooler, TUBE_INLET));
        g.pipe(port(cooler, TUBE_OUTLET), port(plant.unit("column"), RETURN, 0));
        g.cut(port(cooler, SHELL_INLET));
        g.cut(port(cooler, SHELL_OUTLET));
        var report = plant.match();
        assertOnly(report, pumparoundCooler(1), State.WRONG_PORT);
        assertEquals("TUBE_INLET", report.slot(pumparoundCooler(1)).detail());
        assertEquals(PortState.CONNECTED, portState(report, cooler, TUBE_INLET, 0));
        assertEquals(PortState.UNUSED, portState(report, cooler, SHELL_OUTLET, 0));
    }

    @Test
    void aStandingDrumIsTheWrongKindOfReceiver() {
        var plant = ideal(basic());
        var g = plant.graph();
        var drum = g.drum(false, false, VAPOUR_OUTLET, LIQUID_OUTLET, SIDE);
        g.pipe(port(plant.unit("condenser"), PROCESS_OUTLET), port(drum, SIDE));
        g.outside(port(drum, VAPOUR_OUTLET), valve());
        g.pipe(port(drum, LIQUID_OUTLET), port(plant.unit("reflux_pump"), SUCTION));
        var report = plant.match();
        assertSlot(report, RECEIVER, State.WRONG_KIND);
        assertEquals("DRUM_STANDING", report.slot(RECEIVER).detail());
        // A standing drum has no boot to drain the water; the rest of the line is found through it.
        assertSlot(report, WATER_VALVE, State.MISSING);
        assertSlot(report, OFFGAS_VALVE, State.OK);
        assertSlot(report, REFLUX_PUMP, State.OK);
        assertSlot(report, REFLUX_VALVE, State.OK);
    }

    @Test
    void externalFeedAndProductRunsAreInspectedOnlyUpToTheValveForInvalidation() {
        var plant = ideal(basic());
        var g = plant.graph();
        var feed = port(plant.unit("column"), FEED);
        var draw = port(plant.unit("column"), DRAW, 0);
        g.outside(feed, other(), valveBack(), other());
        g.outside(draw, valve(), other(), valve());
        var report = plant.match();
        assertTrue(report.complete());
        for (var port : List.of(feed, draw)) {
            var run = g.run(port);
            var valve = run.elements().stream().filter(e -> e.kind() == Fitting.CONTROL_VALVE).findFirst().orElseThrow();
            for (int i = 0; i < run.positions().size(); i++)
                assertEquals(i <= valve.pipesBefore(), report.footprint().contains(run.positions().get(i)));
        }
    }

    @Test
    void aFeedValvePointingOutOfTheColumnIsReversed() {
        var plant = ideal(basic());
        plant.graph().outside(port(plant.unit("column"), FEED), valve());
        var report = plant.match();
        assertOnly(report, FEED_VALVE, State.VALVE_REVERSED);
        assertEquals("backwards", report.slot(FEED_VALVE).detail());
    }

    @Test
    void aValveBeforeTheCondenserIsExtraAndOneBeyondABoundaryValveIsOutside() {
        var plant = ideal(basic());
        var g = plant.graph();
        g.pipe(port(plant.unit("column"), VAPOUR_OUTLET), port(plant.unit("condenser"), PROCESS_INLET), valve());
        g.outside(port(plant.unit("column"), DRAW, 0), valve(), valve(), other());
        var report = plant.match();
        assertOnly(report, CONDENSER, State.EXTRA_VALVE);
        assertEquals("CONTROL_VALVE", report.slot(CONDENSER).detail());
    }

    @Test
    void anEjectorAfterTheCondenserIsInTheWrongOrder() {
        var plant = ideal(trays(Condenser.AIR_COOLER, true, true, List.of(18), Pump.STANDARD, 0, List.of()));
        var g = plant.graph();
        var condenser = plant.unit("condenser");
        var ejector = plant.unit("ejector");
        g.pipe(port(plant.unit("column"), VAPOUR_OUTLET), port(condenser, PROCESS_INLET));
        g.pipe(port(condenser, PROCESS_OUTLET), port(ejector, SUCTION));
        g.pipe(port(ejector, DISCHARGE), port(plant.unit("receiver"), SIDE, 1));
        assertOnly(plant.match(), EJECTOR, State.WRONG_ORDER);
    }

    @Test
    void aBranchBeforeTheFeedValveIsBranched() {
        var plant = ideal(basic());
        long tee = plant.graph().tee(port(plant.unit("column"), FEED), List.of(), new Out(List.of(valveBack()), null), new Out(List.of(valveBack()), null));
        var report = plant.match();
        assertOnly(report, FEED_VALVE, State.BRANCHED);
        assertEquals(tee, report.slot(FEED_VALVE).at());
    }

    @Test
    void theRefluxTeesBranchesAreTakenByWhereTheyGo() {
        var plant = ideal(basic());
        // The distillate branch first: the matcher assigns branches by their ends, not their order.
        plant.graph().tee(port(plant.unit("reflux_pump"), DISCHARGE), List.of(), new Out(List.of(valve()), null),
                new Out(List.of(valve()), port(plant.unit("column"), REFLUX)));
        assertTrue(plant.match().complete());
    }

    @Test
    void aRefluxLineWithoutItsTeeLeavesTheTeeAndBothValvesMissing() {
        var plant = ideal(basic());
        plant.graph().pipe(port(plant.unit("reflux_pump"), DISCHARGE), port(plant.unit("column"), REFLUX), valve());
        var report = plant.match();
        // The valve on the way is extra, but the missing tee outranks it.
        assertSlot(report, REFLUX_TEE, State.MISSING);
        assertEquals("returns:REFLUX", report.slot(REFLUX_TEE).detail());
        assertSlot(report, REFLUX_VALVE, State.MISSING);
        assertSlot(report, DISTILLATE_VALVE, State.MISSING);
    }

    @Test
    void aCondenserAnotherAssemblyHoldsIsShared() {
        var plant = ideal(basic());
        var report = plant.match(plant.unit("condenser").origin());
        assertSlot(report, CONDENSER, State.SHARED);
        assertSlot(report, RECEIVER, State.MISSING);
        assertFalse(report.members().contains(plant.unit("condenser").origin()));
    }

    @Test
    void anOutsideLineEndsOpenOnlySixteenBlocksBeyondItsValve() {
        var plant = ideal(basic());
        var draw = port(plant.unit("column"), DRAW, 0);
        plant.graph().end(draw, OpenEnd::new, AssemblyMatcher.EXTERNAL_REACH - 2, valve());
        assertTrue(plant.match().complete());
        long end = plant.graph().end(draw, OpenEnd::new, AssemblyMatcher.EXTERNAL_REACH - 3, valve());
        var report = plant.match();
        assertOnly(report, drawValve(1), State.OPEN_END);
        assertEquals(end, report.slot(drawValve(1)).at());
    }

    /** A product goes onto a pipe rack right behind its valve; a line inside the assembly may not. */
    @Test
    void anOutsideLineMayGoOntoARackRightBehindItsValve() {
        var plant = ideal(basic());
        plant.graph().end(port(plant.unit("column"), DRAW, 0), Racked::new, 1, valve());
        assertTrue(plant.match().complete());
        long rack = plant.graph().end(port(plant.unit("column"), VAPOUR_OUTLET), Racked::new, 4);
        var report = plant.match();
        assertSlot(report, CONDENSER, State.MISSING);
        assertEquals("rack", report.slot(CONDENSER).detail());
        assertEquals(rack, report.slot(CONDENSER).at());
    }

    @Test
    void anInlinePumpWhereTheDesignHasAStandardPumpIsTheWrongKind() {
        var plant = ideal(basic());
        plant.graph().tee(port(plant.unit("receiver"), LIQUID_OUTLET), List.of(inlinePump()), new Out(List.of(valve()), port(plant.unit("column"), REFLUX)),
                new Out(List.of(valve()), null));
        var report = plant.match();
        assertOnly(report, REFLUX_PUMP, State.WRONG_KIND);
        assertEquals("INLINE_PUMP", report.slot(REFLUX_PUMP).detail());
    }

    @Test
    void theSamePipesGiveTheSameReport() {
        var plant = ideal(basic());
        plant.graph().cut(port(plant.unit("receiver"), VAPOUR_OUTLET));
        var report = plant.match();
        assertEquals(report, plant.match());
        var feed = plant.graph().run(port(plant.unit("column"), FEED));
        assertTrue(report.footprint().contains(feed.positions().getFirst()));
        assertFalse(report.footprint().contains(feed.positions().getLast()));
    }
}
