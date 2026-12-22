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

    /** The words the hosted titles, the off tabs' hovers, the held status and the new handles show (step 6), in en_us. */
    @Test
    void theNewTitlesHoversAndHandlesHaveTheirWords() throws java.io.IOException {
        com.google.gson.JsonObject lang;
        try (var in = HeatMoverHostTest.class.getResourceAsStream("/assets/icheme/lang/en_us.json")) {
            lang = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        }
        for (var device : java.util.List.of(ControlOutputsTest.FITTED, ControlOutputsTest.PUMP, ControlOutputsTest.COMPRESSOR))
            assertTrue(lang.has(ControlService.deviceTitleKey(device)), ControlService.deviceTitleKey(device));
        for (var word : java.util.List.of("reserved_heat", "reserved_mover", "no_bypass"))
            assertTrue(lang.has("gui.icheme.fluid.control." + word), word);
        assertEquals("Held by %s: %s", lang.get("gui.icheme.fluid.held").getAsString());
        for (var kind : ControlOutput.Kind.values())
            if (kind.heat() || kind.mover())
                assertTrue(lang.has("gui.icheme.control.program.output_kind." + kind.name().toLowerCase(java.util.Locale.ROOT)), kind.name());
    }

    /**
     * A running column's members are reserved (step 2; FluidWorldAuthority.controlReserved checks the column runs): its air
     * condenser's fan sides, its reflux pumps and each pumparound's pumps. A box's loop on one answers OUTPUT RESERVED
     * (ControlLaw), and none of them hosts its own controller (ControlHosts.hostWord: reserved).
     */
    @Test
    void aColumnsFanSidesRefluxAndPumparoundPumpsAreItsReservedMembers() {
        var members = new com.wormzjl.icheme.runtime.fluid.ColumnUnit.Members(java.util.List.of(5L), java.util.List.of(6L), java.util.List.of(java.util.List.of(7L)));
        assertTrue(members.reserves(5), "the air condenser's fan side");
        assertTrue(members.reserves(6), "the reflux pump");
        assertTrue(members.reserves(7), "a pumparound's pump");
        assertFalse(members.reserves(8), "another device");
        var vacuum = new com.wormzjl.icheme.runtime.fluid.ColumnUnit.Members(java.util.List.of(), java.util.List.of(6L), java.util.List.of(),
                java.util.List.of(new com.wormzjl.icheme.runtime.fluid.ColumnUnit.ProductPump(com.wormzjl.icheme.science.plant.column.Port.BOTTOMS, 0, java.util.List.of(9L))));
        assertTrue(vacuum.reserves(9), "a pump a column under vacuum lifts its bottoms with");
        assertFalse(com.wormzjl.icheme.runtime.fluid.ColumnUnit.Members.NONE.reserves(5), "a column with no members");
    }

    @Test
    void theHostsDisplayDataIsBounded() {
        assertEquals("", new FluidNetwork.HostData("", "").word());
        assertEquals("TIC-3", new FluidNetwork.HostData("reserved", "TIC-3").holder());
        assertThrows(NullPointerException.class, () -> new FluidNetwork.HostData(null, ""));
        assertThrows(IllegalArgumentException.class, () -> new FluidNetwork.HostData("", "x".repeat(65)));
    }
}
