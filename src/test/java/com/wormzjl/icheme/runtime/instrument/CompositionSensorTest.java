package com.wormzjl.icheme.runtime.instrument;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.control.SensorId;
import com.wormzjl.icheme.science.equipment.EquipmentInstruments;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The composition sensor (batch 2026-12-01-control-system, brief 6): where it mounts. On a reservoir it takes the shape's
 * sample tap, a mount no gauge and no other sensor takes; on a pipe it takes the taps a temperature sensor takes.
 */
class CompositionSensorTest {
    private static List<EquipmentShape> reservoirs() {
        var shapes = new java.util.ArrayList<EquipmentShape>();
        for (var heading : EquipmentShape.Heading.values()) {
            shapes.add(EquipmentShape.drum(2, 4, EquipmentShape.Orientation.VERTICAL, heading, EquipmentShape.defaultSupport(2, EquipmentShape.Orientation.VERTICAL)));
            shapes.add(EquipmentShape.drum(2, 6, EquipmentShape.Orientation.HORIZONTAL, heading, EquipmentShape.defaultSupport(2, EquipmentShape.Orientation.HORIZONTAL)));
            shapes.add(EquipmentShape.storage(EquipmentShape.Kind.TANK, 6, 6, heading, 0));
            shapes.add(EquipmentShape.storage(EquipmentShape.Kind.SPHERE, 8, 1, heading, 2));
        }
        return shapes;
    }

    @Test
    void aDrumATankAndASphereEachTakeTheSensorOnTheirSampleTapOnly() {
        var origin = new BlockPos(11, 64, -7);
        int checked = 0;
        for (var shape : reservoirs()) {
            var probe = EquipmentInstruments.of(shape).probes().stream().filter(p -> p.id().equals(Sensor.SAMPLE_TAP)).toList();
            assertEquals(1, probe.size(), shape.toString());
            var mounts = Sensor.sampleMounts(shape, origin);
            assertEquals(1, mounts.size(), shape.toString());
            var mount = mounts.getFirst();
            assertEquals(Sensor.SAMPLE_TAP, mount.id());
            assertEquals(java.util.Set.of(), mount.kinds(), shape + ": no gauge takes the sample tap");
            var c = probe.getFirst().centre();
            assertEquals(origin.getX() + c[0], mount.centre().x, 1e-12);
            assertEquals(origin.getY() + c[1], mount.centre().y, 1e-12);
            assertEquals(origin.getZ() + c[2], mount.centre().z, 1e-12);
            assertTrue(Sensor.supports(Sensor.Kind.COMPOSITION, mount.id()));
            // The sample tap is not among the gauge sockets, and no level mount is it.
            assertTrue(InstrumentHosts.reservoirMounts(shape, origin).stream().noneMatch(m -> m.id().equals(Sensor.SAMPLE_TAP)), shape.toString());
            assertTrue(Sensor.levelMounts(shape, origin).stream().noneMatch(m -> m.id().equals(Sensor.SAMPLE_TAP)), shape.toString());
            assertDoesNotThrow(() -> new Sensor.Installed(new Instrument.Key(5, mount.id()), new UUID(1, 1), 1, Sensor.Kind.COMPOSITION));
            checked++;
        }
        assertEquals(16, checked);
    }

    @Test
    void onAPipeItTakesTheTemperatureSensorsTaps() {
        var mounts = InstrumentHosts.pipeMounts(BlockPos.ZERO, .1, 1 << Direction.NORTH.ordinal() | 1 << Direction.SOUTH.ordinal(), Direction.NORTH);
        assertEquals(4, mounts.size());
        for (var m : mounts) {
            assertTrue(Sensor.supports(Sensor.Kind.COMPOSITION, m.id()), m.id());
            assertEquals(Sensor.supports(Sensor.Kind.TEMPERATURE, m.id()), Sensor.supports(Sensor.Kind.COMPOSITION, m.id()), m.id());
        }
        for (var mount : Instrument.MOUNTS)
            if (!mount.equals(Sensor.SAMPLE_TAP))
                assertEquals(mount.startsWith("pipe_") && !mount.equals("pipe_accessory"), Sensor.supports(Sensor.Kind.COMPOSITION, mount), mount);
    }

    @Test
    void noOldKindTakesTheSampleTap() {
        assertTrue(Instrument.MOUNTS.contains(Sensor.SAMPLE_TAP));
        for (var kind : Sensor.Kind.values()) {
            if (kind == Sensor.Kind.COMPOSITION) continue;
            assertFalse(Sensor.supports(kind, Sensor.SAMPLE_TAP), kind.name());
            assertThrows(IllegalArgumentException.class, () -> new Sensor.Installed(new Instrument.Key(5, Sensor.SAMPLE_TAP), new UUID(1, 1), 1, kind), kind.name());
        }
        assertThrows(IllegalArgumentException.class, () -> new Sensor.Installed(new Instrument.Key(5, "pipe_accessory"), new UUID(1, 1), 1, Sensor.Kind.COMPOSITION));
        assertThrows(IllegalArgumentException.class, () -> new Sensor.Installed(new Instrument.Key(5, "level_body"), new UUID(1, 1), 1, Sensor.Kind.COMPOSITION));
    }

    @Test
    void itsUnitIsAFractionAndItsLabelAnAnalyser() {
        assertEquals(Sensor.Unit.FRACTION, Sensor.primaryUnit(Sensor.Kind.COMPOSITION));
        assertTrue(Sensor.secondaryUnit(Sensor.Kind.COMPOSITION).isEmpty());
        assertEquals("AT-0003", new SensorId(new UUID(2, 2), 3, Sensor.Kind.COMPOSITION).label());
    }
}
