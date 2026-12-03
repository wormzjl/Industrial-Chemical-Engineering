package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A desalter comes with its pressure, temperature and level instruments (owner, 2026-11-27: "For the accessory: built-in P,
 * T, level, optional PSV"): its three probes are built in by the instrument policy, so the accessory wrench fits none of
 * them, they are wired and drawn with it, and its safety valve keeps its reserved flange. A drum keeps its fitted probes.
 */
class DesalterInstrumentsTest {
    @Test
    void everyDesalterIsBuiltWithItsThreeInstrumentsAndKeepsItsSafetyValvesFlange() {
        assertTrue(EquipmentInstruments.automatic(Kind.DESALTER));
        int checked = 0;
        for (var base : ProcessUnitTest.everySize()) {
            if (base.kind() != Kind.DESALTER) continue;
            for (var heading : Heading.values()) {
                var shape = base.withFront(heading);
                var label = shape.diameter() + "x" + shape.tangentLength() + " " + heading;
                var plan = EquipmentInstruments.of(shape);
                assertEquals(List.of("pressure_top", "temperature_top", "level_body"), plan.probes().stream().map(EquipmentInstruments.Probe::id).toList(), label);
                assertEquals(List.of(EquipmentInstruments.Quantity.PRESSURE, EquipmentInstruments.Quantity.TEMPERATURE, EquipmentInstruments.Quantity.LEVEL),
                        plan.probes().stream().map(EquipmentInstruments.Probe::quantity).toList(), label);
                assertTrue(plan.probes().stream().noneMatch(EquipmentInstruments.Probe::manual), label + ": built in");
                assertTrue(plan.probes().stream().allMatch(EquipmentInstruments.Probe::display), label + ": each with its transmitter head");
                // Nothing for the accessory wrench: no probe place, no level place (the vessel mounts, a runtime class, are
                // GaugeAccessoriesTest's).
                assertEquals(List.of(), InstrumentGeometry.sockets(shape), label);
                assertEquals(List.of(), InstrumentGeometry.levelSockets(shape), label);
                // Its safety valve's flange alone stays reserved (no gas blanketing valve on a vessel that runs full).
                assertEquals(List.of("PSV"), plan.reserved().stream().map(EquipmentInstruments.Reservation::purpose).toList(), label);
                // Wired and drawn with the vessel: a cable run for each probe, none unresolved, the heads in the preview.
                var wiring = ShapeRasterizer.instrumentWiring(shape, Set.of(), RenderDetail.NORMAL);
                assertEquals(List.of(), wiring.unresolved(), label);
                assertFalse(wiring.polygons().isEmpty(), label + ": the cables drawn");
                assertTrue(ShapeRasterizer.renderPreview(shape, RenderDetail.NORMAL).stream().anyMatch(p -> p.material() == Mesh.Material.INSTRUMENT_STEEL), label);
                checked++;
            }
        }
        assertTrue(checked >= 8, "desalter sizes checked: " + checked);
    }

    @Test
    void aDrumKeepsTheProbesTheWrenchFits() {
        assertFalse(EquipmentInstruments.automatic(Kind.DRUM));
        int checked = 0;
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            if (shape.kind() != Kind.DRUM) continue;
            checked++;
            var probes = EquipmentInstruments.of(shape).probes();
            assertTrue(probes.stream().allMatch(EquipmentInstruments.Probe::manual), shape.toString());
            // With the composition sensor's sample tap (batch 2026-12-01-control-system; SampleTapTest holds its place).
            assertEquals(Set.of("pressure_top", "temperature_top", "level_body", "sample_tap"), probes.stream().map(EquipmentInstruments.Probe::id).collect(Collectors.toSet()), shape.toString());
            assertFalse(InstrumentGeometry.sockets(shape).isEmpty(), shape.toString());
        }
        assertTrue(checked >= 6, "drums checked: " + checked);
    }
}
