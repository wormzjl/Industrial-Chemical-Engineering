package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.FurnaceFigure.Connection;
import com.wormzjl.icheme.client.gui.common.FurnaceFigure.Flow;
import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FurnaceOverviewDataTest {
    private static final Texts KEYS = (key, args) -> key;
    private static final FlowRateUnit TIME = FlowRateUnit.PER_SECOND;
    private static final List<String> PROCESS = List.of("CONVECTION_INLET", "CONVECTION_OUTLET",
            "RADIANT_INLET", "RADIANT_OUTLET");
    private final FurnaceOverviewData adapter = new FurnaceOverviewData(EquipmentShape.unit(
            EquipmentShape.Kind.CABIN_HEATER, 6, 12, EquipmentShape.Heading.WEST, 3), KEYS);

    @Test
    void roleOrderAndSignedPublishedFlowsAreIdenticalFromEitherCoil() {
        var coldIn = port("CONVECTION_INLET", 305.0, -2);
        var coldOut = port("CONVECTION_OUTLET", 417.0, -2);
        var hotIn = port("RADIANT_INLET", 540.0, 1);
        var hotOut = port("RADIANT_OUTLET", 613.0, 1);
        var cold = adapter.view(view("CONVECTION", 5, List.of(coldIn, coldOut, hotIn, hotOut)),
                TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, TIME, KEYS);
        var hot = adapter.view(view("RADIANT", 11, List.of(hotIn, hotOut, coldIn, coldOut)),
                TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, TIME, KEYS);
        assertEquals(cold, hot);
        assertEquals(PROCESS, cold.sources().stream().map(OverviewSample::key).toList());
        assertEquals(List.of(Flow.OUT, Flow.IN, Flow.IN, Flow.OUT, Flow.UNAVAILABLE, Flow.UNAVAILABLE),
                cold.figure().connections().stream().map(Connection::flow).toList());
        assertSame(hotOut, cold.sources().getLast().port());
    }

    @Test
    void acceptedPartnerZeroAndFlowWithoutCompositionSurviveAnUnavailableViewedInterval() {
        var ports = List.of(port("RADIANT_INLET", null, 0), port("RADIANT_OUTLET", null, 0));
        var partner = adapter.view(view("CONVECTION", 0, ports),
                TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, TIME, KEYS);
        assertEquals(List.of(Flow.UNAVAILABLE, Flow.UNAVAILABLE, Flow.IDLE, Flow.IDLE,
                Flow.UNAVAILABLE, Flow.UNAVAILABLE), partner.figure().connections().stream().map(Connection::flow).toList());
        assertFalse(partner.sources().getFirst().sampled());
        assertTrue(partner.sources().getLast().sampled());
        assertNull(partner.sources().getLast().port());

        var incomplete = adapter.view(view("CONVECTION", 0, List.of(port("RADIANT_OUTLET", null, 1))),
                TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, TIME, KEYS);
        assertEquals(Flow.OUT, incomplete.figure().connections().get(3).flow());
        assertFalse(incomplete.sources().getLast().sampled());
    }

    @Test
    void combustionConnectionsHaveCardsOnlyForPublishedSamples() {
        var waiting = adapter.view(null,
                TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, TIME, KEYS);
        assertEquals(PROCESS, waiting.sources().stream().map(OverviewSample::key).toList());
        var fuel = port("FUEL", 302.0, 1);
        var published = adapter.view(view("RADIANT", 11, List.of(fuel)),
                TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, TIME, KEYS);
        assertEquals("FUEL", published.sources().getLast().key());
        assertSame(fuel, published.sources().getLast().port());
        assertEquals(Flow.IN, published.figure().connections().get(4).flow());
        assertEquals(Flow.UNAVAILABLE, published.figure().connections().get(5).flow());
    }

    @Test
    void nozzleHoverShowsPublishedTemperatureAndPressureInTheSelectedUnits() {
        var outlet = port("RADIANT_OUTLET", 613.0, 1);
        var idle = port("RADIANT_INLET", null, 0);
        var published = adapter.view(view("RADIANT", 11, List.of(idle, outlet)),
                TemperatureUnit.KELVIN, PressureUnit.BAR, TIME, KEYS);
        assertEquals(List.of("vessel.role.radiant_outlet", "overview.direction_out", "613.0 K", "1.013250 bar"),
                published.figure().connections().get(3).tooltip());
        assertEquals(List.of("vessel.role.radiant_inlet", "overview.no_flow"),
                published.figure().connections().get(2).tooltip());
    }

    private static FluidView view(String side, double seconds, List<FluidView.Port> ports) {
        var heat = new FluidView.Heat("FIRED_HEATER", side, true, 300, 0,
                null, null, 0.0, 625.0, null, null).with("burners", null, "NONE", ports, null)
                .withPartnerCoil(new FluidView.Coil(0, null, null, null));
        return new FluidView(1, 1, 100, 100, "", null, 0, List.of(), null, seconds, List.of(), null).withHeat(heat);
    }

    private static FluidView.Port port(String role, Double temperature, double flow) {
        double[] aqueous = {temperature == null ? 0 : Math.abs(flow) / .018};
        return new FluidView.Port(role, temperature, temperature == null ? null : 101325.0, flow,
                new double[][]{{0}, aqueous, {0}}, new double[3]);
    }
}
