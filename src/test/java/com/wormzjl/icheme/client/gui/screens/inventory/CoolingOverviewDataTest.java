package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.CoolingFigure.Flow;
import com.wormzjl.icheme.client.gui.common.CoolingFigure.Kind;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoolingOverviewDataTest {
    private static final Texts KEYS = (key, args) -> key;
    private static final FlowRateUnit TIME = FlowRateUnit.PER_SECOND;

    @Test
    void airCoolerPortsFollowAcceptedReverseFlowAndRetainTheirOwnSamples() {
        var adapter = new CoolingOverviewData(Kind.AIR_COOLER, null, KEYS);
        var inlet = port("PROCESS_INLET", 310.0, -1);
        var outlet = port("PROCESS_OUTLET", 325.0, -1);
        var initial = adapter.view(airCooler(0, inlet, outlet), null, TIME, KEYS);
        assertTrue(initial.figure().connections().stream().allMatch(line -> line.flow() == Flow.UNAVAILABLE));
        assertTrue(initial.sources().stream().noneMatch(OverviewSample::sampled));

        var accepted = adapter.view(airCooler(5, inlet, outlet), null, TIME, KEYS);
        assertEquals(List.of(Flow.OUT, Flow.IN), flows(accepted));
        assertSame(inlet, accepted.sources().getFirst().port());
        assertSame(outlet, accepted.sources().getLast().port());
    }

    @Test
    void idlePortHasAnAcceptedZeroRateAndAnUnpopulatedFlowingEndpointHasNoComposition() {
        var adapter = new CoolingOverviewData(Kind.AIR_COOLER, null, KEYS);
        var accepted = adapter.view(airCooler(5, port("PROCESS_INLET", 310.0, 0),
                port("PROCESS_OUTLET", null, 1)), null, TIME, KEYS);
        assertEquals(List.of(Flow.IDLE, Flow.OUT), flows(accepted));
        assertTrue(accepted.sources().getFirst().sampled());
        assertNull(accepted.sources().getFirst().port());
        assertFalse(accepted.sources().getLast().sampled());
    }

    @Test
    void towerReadsItsOwnPhysicalContactsAndFittedLevelTransmitter() {
        var shape = EquipmentShape.unit(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER, 8, 2,
                EquipmentShape.Heading.EAST, 0);
        var vessel = new Vessel(new BlockPos(71, 49, -17), shape);
        var adapter = new CoolingOverviewData(Kind.INDUCED_TOWER, vessel, KEYS);
        var inlet = nozzle(vessel, EquipmentShape.Role.HOT_WATER_INLET, false, false, null, null);
        var inflow = port("LIQUID", 310.0, 1);
        var outflow = port("LIQUID", 300.0, 2);
        var outlet = nozzle(vessel, EquipmentShape.Role.COLD_WATER_OUTLET, true, true, inflow, outflow);
        var geometry = shape.fluidGeometry();
        var basin = new FluidView.Tank(geometry.height(), true, 0, 0, geometry.capacity(),
                null, null, geometry, null, List.of(outlet, inlet));
        var view = new FluidView(1, 1, 100, 100, "", null, 0, List.of()).withTank(basin);
        var installed = new Instrument.Metadata();
        var instance = UUID.fromString("b3b47e5b-9f4e-47e9-b857-932d8be02ded");
        var reading = new Sensor.Reading(instance, Sensor.Kind.LEVEL, "level_body", .6, 0, 1,
                100, Instrument.Availability.AVAILABLE);
        var data = menu(TopologyCompiler.Kind.RESERVOIR, view, List.of(reading));
        var detached = adapter.view(data, installed, TIME, KEYS);
        assertNull(detached.figure().levelTransmitter());

        installed.sensors(List.of(new Sensor.Installed(new Instrument.Key(1, "level_body"), instance, 1, Sensor.Kind.LEVEL)));
        var waiting = adapter.view(menu(TopologyCompiler.Kind.RESERVOIR, view, List.of()), installed, TIME, KEYS);
        assertEquals(List.of("body_level", "overview.waiting"), waiting.figure().levelTransmitter().tooltip());

        var accepted = adapter.view(data, installed, TIME, KEYS);
        assertEquals(List.of(Flow.UNAVAILABLE, Flow.BOTH), flows(accepted));
        assertEquals(List.of("vessel.role.hot_water_inlet", "overview.unconnected"),
                accepted.figure().connections().getFirst().tooltip());
        assertEquals(0.0, accepted.figure().basinFill());
        assertTrue(accepted.sources().getFirst().inventory());
        assertTrue(accepted.sources().getFirst().sampled());
        assertFalse(accepted.sources().get(1).sampled());
        assertSame(inflow, accepted.sources().get(2).port());
        assertSame(outflow, accepted.sources().getLast().port());
        assertEquals("LT", accepted.figure().levelTransmitter().tag());
        assertFalse(accepted.figure().levelTransmitter().tooltip().contains("overview.waiting"));
    }

    private static FluidView.VesselNozzle nozzle(Vessel vessel, EquipmentShape.Role role, boolean connected,
                                                 boolean sampled, FluidView.Port entering, FluidView.Port leaving) {
        var shape = vessel.shape();
        var design = ShapeRasterizer.ports(shape).stream().filter(p -> shape.nozzles().get(p.nozzle()).role() == role)
                .findFirst().orElseThrow();
        var cell = design.cell();
        var at = vessel.origin().offset(cell.x(), cell.y(), cell.z());
        var face = Direction.fromDelta(design.dx(), design.dy(), design.dz());
        var position = new PhysicalFluidTopology.Position("world", at.getX(), at.getY(), at.getZ());
        return new FluidView.VesselNozzle(position, PhysicalFluidTopology.Direction.valueOf(face.name()),
                connected, sampled, entering, leaving);
    }

    private static List<Flow> flows(CoolingOverviewData.Overview accepted) {
        return accepted.figure().connections().stream().map(line -> line.flow()).toList();
    }

    private static FluidView.Port port(String role, Double temperature, double flow) {
        double[] aqueous = {temperature == null ? 0 : Math.abs(flow) / .018};
        return new FluidView.Port(role, temperature, temperature == null ? null : 101325.0, flow,
                new double[][]{{0}, aqueous, {0}}, new double[3]);
    }

    private static FluidNetwork.MenuData airCooler(double seconds, FluidView.Port inlet, FluidView.Port outlet) {
        var heat = new FluidView.Heat("AIR_COOLER", "PROCESS", false, 300, 0,
                .5, 1000.0, null, null, null, null).with("louvers", .5, "NONE", List.of(inlet, outlet), null);
        var view = new FluidView(1, 1, 100, 100, "", null, 0, List.of(), null, seconds, List.of(), null).withHeat(heat);
        return menu(TopologyCompiler.Kind.HEAT_SIDE, view, List.of());
    }

    private static FluidNetwork.MenuData menu(TopologyCompiler.Kind kind, FluidView view, List<Sensor.Reading> sensors) {
        var controls = new FluidNetwork.Controls(300, 101325, .05, .000045, .01, 500000, new double[]{1});
        return new FluidNetwork.MenuData(kind, view, controls, List.of("water"), List.of(), "", Map.of(),
                List.of(.018), sensors, null);
    }
}
