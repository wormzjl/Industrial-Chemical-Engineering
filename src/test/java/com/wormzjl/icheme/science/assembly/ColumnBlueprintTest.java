package com.wormzjl.icheme.science.assembly;

import com.wormzjl.icheme.science.assembly.Blueprint.*;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser;
import com.wormzjl.icheme.science.equipment.ColumnComponents.Pump;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.ColumnTrays.Pumparound;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.wormzjl.icheme.science.assembly.ColumnBlueprint.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The column's blueprint (batch 2026-10-26-multi-machine-framework, plan sections 5.1 and 5.2): which slots and links a
 * saved component design asks for.
 */
class ColumnBlueprintTest {
    private static ColumnTrays trays(ColumnComponents components, List<Integer> draws, List<Integer> steam, List<Pumparound> pumparounds) {
        return new ColumnTrays(20, 10, draws, steam, pumparounds, components);
    }

    private static Link link(Blueprint blueprint, String name) {
        return blueprint.links().stream().filter(l -> l.name().equals(name)).findFirst().orElseThrow(() -> new AssertionError("No link " + name));
    }

    @Test
    void aPlainColumnAsksForItsOverheadSystemTheFeedAndTheBottoms() {
        var blueprint = ColumnBlueprint.of(trays(new ColumnComponents(Condenser.AIR_COOLER, Pump.STANDARD, List.of(), false, true), List.of(), List.of(), List.of()));
        assertEquals(List.of(COLUMN, CONDENSER, RECEIVER, OFFGAS_VALVE, WATER_VALVE, REFLUX_PUMP, REFLUX_TEE, REFLUX_VALVE, DISTILLATE_VALVE, FEED_VALVE,
                REBOILER, BOTTOMS_VALVE), blueprint.slots());
        assertEquals(COLUMN, blueprint.master());
        assertEquals(List.of("overhead", "condensate", "offgas", "water", "oil", "feed", "reboiler", "vapour_return", "bottoms"),
                blueprint.links().stream().map(Link::name).toList());
    }

    /** All of the condensate returned (batch 2026-12-25-amine-absorption): any drum, the condensate all back to the column, two products. */
    @Test
    void aReturnedCondensateLeavesTwoProducts() {
        var c = new ColumnComponents(Condenser.EXCHANGER, Pump.STANDARD, List.of(), false, true).withCondensate(com.wormzjl.icheme.science.equipment.Condensate.RETURNED);
        var blueprint = ColumnBlueprint.of(trays(c, List.of(), List.of(), List.of()));
        assertEquals(List.of(COLUMN, CONDENSER, RECEIVER, OFFGAS_VALVE, REFLUX_PUMP, REFLUX_VALVE, FEED_VALVE, REBOILER, BOTTOMS_VALVE), blueprint.slots());
        assertEquals(List.of("overhead", "condensate", "offgas", "reflux", "feed", "reboiler", "vapour_return", "bottoms"), blueprint.links().stream().map(Link::name).toList());
        assertFalse(((UnitForm) link(blueprint, "condensate").steps().getFirst().form()).lyingWithBoot());
        assertEquals(List.of(OFFGAS_VALVE, BOTTOMS_VALVE), blueprint.links().stream().filter(l -> l.finish() instanceof Outside && !l.upstream()).map(Link::owner).toList());
        assertEquals(new ToPort(new PortSpec(COLUMN, Role.REFLUX, 0)), link(blueprint, "reflux").finish());
    }

    /** An absorber (shape fields 22): the four boundary valves on the column's own four nozzles, and nothing on its top. */
    @Test
    void anAbsorberHasItsFourValvesAlone() {
        for (var condensate : com.wormzjl.icheme.science.equipment.Condensate.values()) {
            var trays = trays(new ColumnComponents(Condenser.NONE, Pump.STANDARD, List.of(), false, false).withCondensate(condensate), List.of(), List.of(), List.of());
            trays = new ColumnTrays(20, 21, trays.draws(), trays.steam(), trays.pumparounds(), trays.components());
            var blueprint = ColumnBlueprint.of(trays);
            assertEquals(List.of(COLUMN, FEED_VALVE, SOLVENT_VALVE, OFFGAS_VALVE, BOTTOMS_VALVE), blueprint.slots());
            assertEquals(List.of("feed", "solvent", "offgas", "bottoms"), blueprint.links().stream().map(Link::name).toList());
            assertEquals(List.of(true, true, false, false), blueprint.links().stream().map(Link::upstream).toList());
            var column = EquipmentShape.column(2, trays, EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(2));
            var nozzles = new HashSet<PortSpec>();
            for (var nozzle : column.nozzles()) nozzles.add(new PortSpec(COLUMN, nozzle.role(), 0));
            assertEquals(Set.of(new PortSpec(COLUMN, Role.FEED, 0), new PortSpec(COLUMN, Role.REFLUX, 0), new PortSpec(COLUMN, Role.VAPOUR_OUTLET, 0), new PortSpec(COLUMN, Role.BOTTOMS, 0)), nozzles);
            assertEquals(nozzles, columnPorts(blueprint));
            assertEquals(List.of(), ColumnDesign.misfit(column).stream().toList());
        }
    }

    /**
     * A vacuum top held by a vacuum pump (batch 2026-11-10-vacuum-pump, owner V5): no ejector; the pump of the design's type on the
     * receiver's vapour outlet before the offgas valve, and a pump of the reflux pump's kind on the boot's water before its valve.
     */
    @Test
    void aVacuumPumpStandsOnTheReceiversVapourOutlet() {
        for (var vacuum : List.of(ColumnComponents.Vacuum.LIQUID_RING, ColumnComponents.Vacuum.DRY_SCREW)) {
            var c = new ColumnComponents(Condenser.AIR_COOLER, Pump.IN_LINE, List.of(), true, true).withVacuum(vacuum);
            var blueprint = ColumnBlueprint.of(trays(c, List.of(), List.of(), List.of()));
            assertEquals(List.of(COLUMN, CONDENSER, RECEIVER, VACUUM_PUMP, OFFGAS_VALVE, WATER_PUMP, WATER_VALVE, REFLUX_PUMP, REFLUX_TEE, REFLUX_VALVE, DISTILLATE_VALVE,
                    FEED_VALVE, REBOILER, BOTTOMS_PUMP, BOTTOMS_VALVE), blueprint.slots(), vacuum::name);
            assertEquals(List.of(CONDENSER), link(blueprint, "overhead").steps().stream().map(Step::slot).toList(), "no ejector");
            var offgas = link(blueprint, "offgas");
            assertEquals(List.of(VACUUM_PUMP, OFFGAS_VALVE), offgas.steps().stream().map(Step::slot).toList());
            var pump = (UnitForm) offgas.steps().getFirst().form();
            assertEquals(vacuum == ColumnComponents.Vacuum.DRY_SCREW ? Kind.DRY_SCREW_PUMP : Kind.LIQUID_RING_PUMP, pump.kind());
            assertEquals(Role.SUCTION, pump.in());
            assertEquals(Role.DISCHARGE, pump.out());
            var water = link(blueprint, "water");
            assertEquals(List.of(WATER_PUMP, WATER_VALVE), water.steps().stream().map(Step::slot).toList());
            assertEquals(new FittingForm(PortGraph.Fitting.INLINE_PUMP), water.steps().getFirst().form(), "the reflux pump's kind");
        }
        // An ejector design keeps its ejector, whatever field it was saved with.
        var ejected = ColumnBlueprint.of(trays(new ColumnComponents(Condenser.AIR_COOLER, Pump.STANDARD, List.of(), true, true), List.of(), List.of(), List.of()));
        assertTrue(ejected.slots().contains(EJECTOR));
        assertFalse(ejected.slots().contains(VACUUM_PUMP));
        assertFalse(ejected.slots().contains(WATER_PUMP));
        // The motive steam in through its own valve, whose arrow points back along the walk from the nozzle, and the bottoms out
        // through their pump, a kettle's here (batch 2026-12-22-test-world-vacuum-unit).
        assertEquals(List.of(COLUMN, EJECTOR, CONDENSER, RECEIVER, OFFGAS_VALVE, WATER_VALVE, REFLUX_PUMP, REFLUX_TEE, REFLUX_VALVE, DISTILLATE_VALVE,
                FEED_VALVE, REBOILER, BOTTOMS_PUMP, BOTTOMS_VALVE, MOTIVE_VALVE), ejected.slots());
        var motive = link(ejected, "motive");
        assertEquals(List.of(MOTIVE_VALVE), motive.steps().stream().map(Step::slot).toList());
        assertEquals(link(ejected, "feed").upstream(), motive.upstream());
        assertEquals(List.of(BOTTOMS_PUMP, BOTTOMS_VALVE), link(ejected, "bottoms").steps().stream().map(Step::slot).toList());
        assertEquals(List.of(WATER_VALVE), link(ejected, "water").steps().stream().map(Step::slot).toList());
    }

    /**
     * A pumparound cooled by a kettle in steam service (steam generation batch, WP6, plan section 3.5): its cooler step asks for a
     * kettle the pumparound passes through its tubes, its shell's nozzles the boiler unit's, with an exchanger filling it as the
     * wrong kind; the other pumparound's step keeps its exchanger alone, as before the kind.
     */
    @Test
    void aPumparoundKettleTakesThePumparoundThroughItsTubes() {
        var c = new ColumnComponents(Condenser.AIR_COOLER, Pump.STANDARD, List.of(Pump.STANDARD, Pump.STANDARD), false, true)
                .withCoolerKinds(List.of(ColumnComponents.CoolerKind.KETTLE));
        assertEquals(List.of(ColumnComponents.CoolerKind.KETTLE, ColumnComponents.CoolerKind.EXCHANGER), c.coolerKinds(), "fitted to the pumparounds");
        var blueprint = ColumnBlueprint.of(trays(c, List.of(), List.of(), List.of(new Pumparound(5, 3), new Pumparound(9, 7))));
        var loops = blueprint.links().stream().filter(l -> l.name().equals("pumparound")).toList();
        assertEquals(2, loops.size());
        var kettle = loops.get(0).steps().get(1);
        assertEquals(pumparoundCooler(1), kettle.slot());
        var form = (UnitForm) kettle.form();
        assertEquals(Kind.KETTLE, form.kind());
        assertEquals(Role.TUBE_INLET, form.in());
        assertEquals(Role.TUBE_OUTLET, form.out());
        assertEquals(java.util.Set.of(Role.FEED, Role.VAPOUR_OUTLET, Role.LIQUID_OUTLET), form.utilities(), "the boiler unit's nozzles");
        assertEquals(1, kettle.family().size(), "an exchanger fills it as the wrong kind");
        assertEquals(Kind.EXCHANGER, ((UnitForm) kettle.family().getFirst()).kind());
        var cooler = loops.get(1).steps().get(1);
        assertEquals(Kind.EXCHANGER, ((UnitForm) cooler.form()).kind());
        assertTrue(cooler.family().isEmpty(), "an exchanger's step as before the kind");
        var plain = ColumnBlueprint.of(trays(new ColumnComponents(Condenser.AIR_COOLER, Pump.STANDARD, List.of(Pump.STANDARD, Pump.STANDARD), false, true),
                List.of(), List.of(), List.of(new Pumparound(5, 3), new Pumparound(9, 7))));
        assertEquals(loops.get(1), plain.links().stream().filter(l -> l.name().equals("pumparound")).toList().get(1), "the exchanger's loop is unchanged");
    }

    /**
     * An air-then-water condenser (COOLER_MODEL_PLAN.md section 6): the overhead passes the air cooler's banks, then the
     * water trim's shells, and ends there; the condensate starts after the trim. The trim's water sides cool the condenser.
     */
    @Test
    void anAirThenWaterCondenserRunsItsAirCoolerThenItsTrim() {
        for (boolean ejector : new boolean[]{false, true}) {
            var units = ColumnComponents.Units.ONE.withCondenser(3).withTrim(2);
            var blueprint = ColumnBlueprint.of(trays(new ColumnComponents(Condenser.AIR_THEN_WATER, Pump.STANDARD, List.of(), ejector, true, units), List.of(), List.of(), List.of()));
            int at = blueprint.slots().indexOf(CONDENSER);
            assertEquals(TRIM_CONDENSER, blueprint.slots().get(at + 1), "the trim's slot after the condenser's");
            var overhead = link(blueprint, "overhead");
            assertEquals(ejector ? List.of(EJECTOR, CONDENSER, TRIM_CONDENSER) : List.of(CONDENSER, TRIM_CONDENSER), overhead.steps().stream().map(Step::slot).toList());
            assertEquals(TRIM_CONDENSER, overhead.owner());
            var air = overhead.steps().get(ejector ? 1 : 0);
            var trim = overhead.steps().getLast();
            assertEquals(new UnitForm(Kind.AIR_COOLER, false, Role.PROCESS_INLET, Role.PROCESS_OUTLET, Set.of()), air.form(), "the air cooler passes the overhead on");
            assertEquals(3, air.count());
            assertEquals(Kind.EXCHANGER, ((UnitForm) air.family().getFirst()).kind(), "an exchanger fills the air cooler's slot as the wrong kind");
            var water = (UnitForm) trim.form();
            assertEquals(Kind.EXCHANGER, water.kind());
            assertEquals(Role.SHELL_INLET, water.in());
            assertNull(water.out(), "the overhead link ends at the trim");
            assertEquals(Set.of(Role.TUBE_INLET, Role.TUBE_OUTLET), water.utilities());
            assertEquals(2, trim.count());
            assertEquals(Start.after(TRIM_CONDENSER), link(blueprint, "condensate").start());
        }
        assertNull(ColumnBlueprint.waterCooled(Condenser.AIR_COOLER));
        assertEquals(CONDENSER, ColumnBlueprint.waterCooled(Condenser.EXCHANGER));
        assertEquals(TRIM_CONDENSER, ColumnBlueprint.waterCooled(Condenser.AIR_THEN_WATER));
        // The other condensers take no trim, whatever its count.
        for (var other : List.of(Condenser.AIR_COOLER, Condenser.EXCHANGER)) {
            var blueprint = ColumnBlueprint.of(trays(new ColumnComponents(other, Pump.STANDARD, List.of(), false, true, ColumnComponents.Units.ONE.withTrim(4)), List.of(), List.of(), List.of()));
            assertFalse(blueprint.slots().contains(TRIM_CONDENSER), other::name);
            assertEquals(Start.after(CONDENSER), link(blueprint, "condensate").start(), other::name);
        }
    }

    /**
     * The column's ports its links start from or end at, tee branches included. Owner answer Q9 (a): these are exactly the
     * nozzles of the column built from the same design, so no nozzle stays without a line and no line lacks its nozzle.
     */
    @Test
    void theBlueprintNamesEveryNozzleOfTheBuiltColumnAndNoOther() {
        var pumparounds = List.of(new Pumparound(5, 3), new Pumparound(9, 7));
        for (boolean kettle : new boolean[]{true, false})
            for (var steam : List.of(List.of(21), List.of(18, 21)))
                for (var draws : List.of(List.<Integer>of(), List.of(4, 12))) {
                    var components = new ColumnComponents(Condenser.AIR_COOLER, Pump.STANDARD, List.of(Pump.STANDARD, Pump.IN_LINE), false, kettle);
                    var trays = trays(components, draws, steam, pumparounds);
                    var column = EquipmentShape.column(4, trays, EquipmentShape.Heading.NORTH, EquipmentShape.minimumSkirt(4));
                    assertEquals(List.of(), ColumnDesign.misfit(column).stream().toList(), trays::toString);
                    var nozzles = new HashSet<PortSpec>();
                    var seen = new EnumMap<Role, Integer>(Role.class);
                    for (var nozzle : column.nozzles()) nozzles.add(new PortSpec(COLUMN, nozzle.role(), seen.merge(nozzle.role(), 1, Integer::sum) - 1));
                    assertEquals(nozzles, columnPorts(ColumnBlueprint.of(trays)), trays::toString);
                    assertEquals(kettle, seen.containsKey(Role.VAPOUR_RETURN), trays::toString);
                }
    }

    private static Set<PortSpec> columnPorts(Blueprint blueprint) {
        var ports = new HashSet<PortSpec>();
        for (var link : blueprint.links()) {
            if (link.start().slot().equals(COLUMN)) ports.add(new PortSpec(COLUMN, link.start().role(), link.start().ordinal()));
            var finishes = new ArrayList<Finish>(List.of(link.finish()));
            for (var step : link.steps()) if (step.form() instanceof TeeForm tee) for (var branch : tee.branches()) finishes.add(branch.finish());
            for (var finish : finishes) if (finish instanceof ToPort to && to.port().slot().equals(COLUMN)) ports.add(to.port());
        }
        return ports;
    }
}
