package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.ExchangerFigure;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExchangerOverviewDataTest {
    @Test
    void aShellMenuReadsTheTubeSideAtItsNozzlesAndTheMixedProductAtTheTee() {
        var feed = port("TUBE_INLET", 375.15, 450_000.0, 6);
        var product = port("TUBE_OUTLET", 419.95, 428_000.0, 6);
        var nozzleInlet = port("TUBE_INLET", 375.15, 449_000.0, 4.92);
        var hotNozzle = port("TUBE_OUTLET", 429.79, 429_000.0, 4.92);
        var shellInlet = port("SHELL_INLET", 437.15, 1_100_000.0, 11.5);
        var shellOutlet = port("SHELL_OUTLET", 424.25, 1_078_000.0, 11.5);
        var tube = new FluidView.ExchangerSide(feed, product, nozzleInlet, hotNozzle, 630_000.0, null,
                null, null, null, 1.08, .18, null, "READY");
        var shell = new FluidView.ExchangerSide(shellInlet, shellOutlet, shellInlet, shellOutlet, -630_000.0, null,
                null, null, null, null, null, null, "NONE");
        var heat = shellMenu(tube, shell, hotNozzle);
        var data = new ExchangerOverviewData(null);
        var overview = overview(data, heat);
        assertEquals(Side.TUBE, data.fittedSide(heat));
        assertEquals(List.of("TUBE_INLET", "TUBE_OUTLET", "SHELL_INLET", "SHELL_OUTLET"),
                overview.sources().stream().map(OverviewSample::key).toList());
        assertSame(product, overview.sources().get(1).port());
        assertSame(shellOutlet, overview.sources().getLast().port());
        assertEquals(ExchangerFigure.Flow.IN, overview.figure().branch().flow());
        var view = new FluidView(1, 0, 0, 0, "", null, 0, List.of()).withHeat(heat);
        // The Tube section reads its own nozzles (owner, 2026-12-01: individual sections); the bypass section the tees.
        assertEquals(429.79, data.readings(view, Side.TUBE).outletKelvin());
        assertEquals(20_000.0, data.readings(view, Side.TUBE).pressureDropPa());
        assertEquals(419.95, data.stream(view).mixedKelvin(), "the mixed product at the outlet tee");
        assertEquals(6.0, data.stream(view).feedFlow(), "the whole stream at the inlet tee");
        assertEquals(-630_000.0, data.readings(view, Side.SHELL).dutyWatt());
    }

    @Test
    void missingMixedProductAndAcceptedZeroFlowHaveDistinctStates() {
        var bodyOutlet = port("TUBE_OUTLET", 429.79, 429_000.0, 4.92);
        var shellIdle = port("SHELL_INLET", null, null, 0);
        var shell = new FluidView.ExchangerSide(shellIdle, null, shellIdle, null, 0.0, null,
                null, null, null, null, null, null, "NONE");
        var heat = shellMenu(null, shell, bodyOutlet);
        var overview = overview(new ExchangerOverviewData(null), heat);
        assertFalse(overview.sources().get(1).sampled());
        assertNull(overview.sources().get(1).port());
        assertTrue(overview.sources().get(2).sampled());
        assertNull(overview.sources().get(2).port());
        assertEquals(ExchangerFigure.Flow.UNAVAILABLE, overview.figure().connections().get(1).flow());
        assertEquals(ExchangerFigure.Flow.IDLE, overview.figure().connections().get(2).flow());
    }

    @Test
    void pairedShellOverviewLabelsAllFourPlantPortsAndReadsTheMixedShellProduct() {
        var feed = port("SHELL_INLET", 410.0, 400_000.0, 10);
        var product = port("SHELL_OUTLET", 375.0, 350_000.0, 10);
        var nozzle = port("SHELL_OUTLET", 367.0, 350_000.0, 8);
        var shell = new FluidView.ExchangerSide(feed, product, feed, nozzle, -630_000.0, null, null, null,
                null, 2.0, .2, .4, "READY", .6);
        var heat = shellMenu(null, shell, nozzle)
                .withExchanger(new FluidView.Exchanger(ExchangerBypass.SHELL_PAIRED, null, shell, HeatUnit.Control.OFF));
        var overview = overview(new ExchangerOverviewData(null), heat);

        assertEquals(List.of("T1", "T2", "S1", "S2"), overview.figure().connections().stream()
                .map(port -> port.label().substring(0, 2)).toList());
        assertTrue(overview.figure().connections().stream().allMatch(ExchangerFigure.Connection::labelledTieIn));
        assertTrue(overview.figure().connections().get(2).inlet());
        assertFalse(overview.figure().connections().get(3).inlet());
        assertSame(product, overview.sources().getLast().port());
        assertEquals("overview.exchanger.exchanger_valve", overview.figure().branch().exchangerValveTip().getFirst());
        assertEquals("overview.exchanger.bypass_valve", overview.figure().branch().valveTip().getFirst());
    }

    private static ExchangerOverviewData.Overview overview(ExchangerOverviewData data, FluidView.Heat heat) {
        return data.view(heat, TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE,
                (key, args) -> key, (key, args) -> key);
    }

    private static FluidView.Heat shellMenu(FluidView.ExchangerSide tube, FluidView.ExchangerSide shell, FluidView.Port oldNozzle) {
        return new FluidView.Heat("EXCHANGER", "SHELL", true, 424.25, -630_000.0, null, null, null,
                null, null, null, "none", null, "NONE", List.of(oldNozzle), null, null)
                .withExchanger(new FluidView.Exchanger(ExchangerBypass.TUBE_PAIRED, tube, shell, HeatUnit.Control.OFF));
    }

    private static FluidView.Port port(String role, Double temperature, Double pressure, double flow) {
        return new FluidView.Port(role, temperature, pressure, flow, new double[3][1], new double[3]);
    }
}
