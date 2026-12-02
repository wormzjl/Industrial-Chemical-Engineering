package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.network.FluidNetwork;

import org.junit.jupiter.api.Test;

/**
 * Which heat sides and in-line movers may hold a controller of their own (batch 2026-12-01-control-system, brief 9 step 5): the
 * kind rule the server and the screens share, the hosted screen's title by host kind, and the display data the device's
 * screen gets.
 */
class HeatMoverHostTest {
    @Test
    void aHeatSideWithAnActuatorAndAnInLineMoverMayHostOneAndNothingElseNew() {
        assertTrue(ControlHosts.hostsController(ControlOutputsTest.FITTED), "the exchanger side whose bypass is fitted");
        assertTrue(ControlHosts.hostsController(ControlOutputsTest.AIR_COOLER));
        assertTrue(ControlHosts.hostsController(ControlOutputsTest.KETTLE_TUBES));
        assertTrue(ControlHosts.hostsController(ControlOutputsTest.PUMP));
        assertTrue(ControlHosts.hostsController(ControlOutputsTest.COMPRESSOR));
        assertFalse(ControlHosts.hostsController(ControlOutputsTest.EXCHANGER), "an exchanger side with no bypass");
        assertFalse(ControlHosts.hostsController(ControlOutputsTest.FITTED_SHELL), "the side the bypass is not on");
        assertFalse(ControlHosts.hostsController(ControlOutputsTest.HEATER), "a fired heater's coil: no handle yet");
        assertFalse(ControlHosts.hostsController(ControlOutputsTest.POT), "a still: not in this brief");
        assertTrue(ControlHosts.hostsController(ControlOutputsTest.CONTROL_VALVE), "a valve keeps its rule");
        assertFalse(ControlHosts.hostsController((com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device) null));
    }

    @Test
    void theHostedTitleNamesTheHostsKind() {
        assertEquals("gui.icheme.control.built_in.heat", ControlService.deviceTitleKey(ControlOutputsTest.FITTED));
        assertEquals("gui.icheme.control.built_in.heat", ControlService.deviceTitleKey(ControlOutputsTest.AIR_COOLER));
        assertEquals("gui.icheme.control.built_in.pump", ControlService.deviceTitleKey(ControlOutputsTest.PUMP));
        assertEquals("gui.icheme.control.built_in.compressor", ControlService.deviceTitleKey(ControlOutputsTest.COMPRESSOR));
        assertEquals("gui.icheme.control.built_in", ControlService.deviceTitleKey(ControlOutputsTest.CONTROL_VALVE), "a valve's, as before");
    }

    @Test
    void theHostsDisplayDataIsBounded() {
        assertEquals("", new FluidNetwork.HostData("", "").word());
        assertEquals("TIC-3", new FluidNetwork.HostData("reserved", "TIC-3").holder());
        assertThrows(NullPointerException.class, () -> new FluidNetwork.HostData(null, ""));
        assertThrows(IllegalArgumentException.class, () -> new FluidNetwork.HostData("", "x".repeat(65)));
    }
}
