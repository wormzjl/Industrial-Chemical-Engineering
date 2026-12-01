package com.wormzjl.icheme.runtime.instrument;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.control.SensorId;
import com.wormzjl.icheme.science.equipment.EquipmentInstruments;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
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

    private static final Sensor.Channel TOLUENE_OIL_VOLUME = new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.VOLUME, "Toluene");
    private static final Sensor.Channel GAS_MASS = new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.MASS, "");
    private static final Sensor.Channel WATER_CUT_VOLUME = new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, Sensor.Basis.VOLUME, "");
    private static final Sensor.Channel METHANE_ALL_MOLE = new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OVERALL, Sensor.Basis.MOLE, "Methane");

    /** A store with a composition sensor on drum 9's sample tap. */
    private static InstrumentService.Store withSensor(Instrument.Key key, UUID id) {
        var store = new InstrumentService.Store();
        assertNotNull(store.installSensor(key, id, Sensor.Kind.COMPOSITION, 0));
        return store;
    }

    @Test
    void channelsRoundTripInTheStoreAndInTheHostCopy() {
        var key = new Instrument.Key(9, Sensor.SAMPLE_TAP);
        var id = new UUID(0x5e, 7);
        var store = withSensor(key, id);
        long before = store.revision(9);
        var chosen = List.of(TOLUENE_OIL_VOLUME, GAS_MASS, WATER_CUT_VOLUME, METHANE_ALL_MOLE);
        var value = store.channels(key, id, chosen);
        assertEquals(chosen, value.channels());
        assertEquals(before + 1, store.revision(9), "a value change bumps the host's revision");
        assertEquals(store.revision(9), value.revision());
        assertNull(store.channels(key, new UUID(1, 1), List.of(GAS_MASS)), "another instance");
        assertNull(store.channels(new Instrument.Key(9, "level_body"), id, List.of(GAS_MASS)), "no sensor there");
        var saved = store.save(new CompoundTag());
        var loaded = InstrumentService.Store.load(saved);
        assertEquals(value, loaded.sensor(key));
        assertEquals(saved, loaded.save(new CompoundTag()));
        // The host's copy carries the channels too.
        var copy = new Instrument.Metadata();
        copy.sensors(List.of(value));
        var tag = new CompoundTag();
        copy.write(tag);
        var read = new Instrument.Metadata();
        read.read(tag);
        assertEquals(List.of(value), read.sensors());
    }

    @Test
    void aSensorWithoutChannelsSavesAsBeforeAndLoadsWithNone() {
        var key = new Instrument.Key(9, Sensor.SAMPLE_TAP);
        var store = withSensor(key, new UUID(0x5e, 7));
        var saved = store.save(new CompoundTag());
        var record = saved.getList("sensors", 10).getCompound(0);
        assertFalse(record.contains("channels"), "written only when not empty");
        assertEquals(List.of(), InstrumentService.Store.load(saved).sensor(key).channels());
        // An old kind's record is unchanged.
        var pressure = new InstrumentService.Store();
        pressure.installSensor(new Instrument.Key(11, "pipe_north"), new UUID(3, 3), Sensor.Kind.PRESSURE, 0);
        assertEquals(java.util.Set.of("host", "mount", "instance", "revision", "kind"), pressure.save(new CompoundTag()).getList("sensors", 10).getCompound(0).getAllKeys());
    }

    @Test
    void damagedChannelsRefuseTheRecord() {
        var key = new Instrument.Key(9, Sensor.SAMPLE_TAP);
        var id = new UUID(0x5e, 7);
        // The record itself refuses five channels, two equal ones and channels on another kind.
        assertThrows(IllegalArgumentException.class, () -> new Sensor.Installed(key, id, 1, Sensor.Kind.COMPOSITION,
                List.of(TOLUENE_OIL_VOLUME, GAS_MASS, WATER_CUT_VOLUME, METHANE_ALL_MOLE, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.OIL, Sensor.Basis.MOLE, ""))));
        assertThrows(IllegalArgumentException.class, () -> new Sensor.Installed(key, id, 1, Sensor.Kind.COMPOSITION, List.of(GAS_MASS, GAS_MASS)));
        assertThrows(IllegalArgumentException.class, () -> new Sensor.Installed(new Instrument.Key(11, "pipe_north"), id, 1, Sensor.Kind.PRESSURE, List.of(GAS_MASS)));
        assertThrows(IllegalArgumentException.class, () -> new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.LIQUIDS, Sensor.Basis.MASS, ""));
        assertThrows(IllegalArgumentException.class, () -> new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.OIL, Sensor.Basis.MASS, ""));
        assertThrows(IllegalArgumentException.class, () -> new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.MASS, ""));
        var store = withSensor(key, id);
        assertThrows(IllegalArgumentException.class, () -> store.channels(key, id, List.of(GAS_MASS, GAS_MASS)));
        store.channels(key, id, List.of(GAS_MASS, WATER_CUT_VOLUME));
        var saved = store.save(new CompoundTag());
        var fifth = saved.copy();
        var list = fifth.getList("sensors", 10).getCompound(0).getList("channels", 10);
        for (var extra : List.of(TOLUENE_OIL_VOLUME, METHANE_ALL_MOLE, new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.OIL, Sensor.Basis.MOLE, ""))) {
            var t = new CompoundTag();
            t.putString("subject", extra.subject().name());
            t.putString("phase", extra.phase().name());
            t.putString("basis", extra.basis().name());
            t.putString("compound", extra.compound());
            list.add(t);
        }
        assertThrows(IllegalArgumentException.class, () -> InstrumentService.Store.load(fifth), "a fifth channel");
        var equal = saved.copy();
        var pair = equal.getList("sensors", 10).getCompound(0).getList("channels", 10);
        pair.add(pair.getCompound(0).copy());
        assertThrows(IllegalArgumentException.class, () -> InstrumentService.Store.load(equal), "two equal channels");
        var unknown = saved.copy();
        unknown.getList("sensors", 10).getCompound(0).getList("channels", 10).getCompound(0).putString("basis", "WEIGHT");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> InstrumentService.Store.load(unknown)).getMessage().contains("unknown basis WEIGHT"));
        var newer = saved.copy();
        newer.getList("sensors", 10).getCompound(0).getList("channels", 10).getCompound(0).putString("delay", "5 s");
        assertTrue(assertThrows(IllegalArgumentException.class, () -> InstrumentService.Store.load(newer)).getMessage().contains("newer build"));
        var other = new InstrumentService.Store();
        other.installSensor(new Instrument.Key(11, "pipe_north"), new UUID(3, 3), Sensor.Kind.PRESSURE, 0);
        var pressure = other.save(new CompoundTag());
        pressure.getList("sensors", 10).getCompound(0).put("channels", saved.getList("sensors", 10).getCompound(0).getList("channels", 10).copy());
        assertThrows(IllegalArgumentException.class, () -> InstrumentService.Store.load(pressure), "a channel on a pressure sensor");
    }

    @Test
    void aChannelsTagNamesItsSensorAndItsContent() {
        var sensor = new UUID(0x5e, 7);
        assertEquals(UUID.nameUUIDFromBytes(("icheme:composition:" + sensor + ":COMPOUND:OIL:VOLUME:Toluene").getBytes(java.nio.charset.StandardCharsets.UTF_8)), TOLUENE_OIL_VOLUME.tag(sensor));
        assertNotEquals(TOLUENE_OIL_VOLUME.tag(sensor), TOLUENE_OIL_VOLUME.tag(new UUID(0x5e, 8)));
        assertNotEquals(GAS_MASS.tag(sensor), new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.VOLUME, "").tag(sensor));
        assertEquals("TOLUENE OIL VOL", TOLUENE_OIL_VOLUME.label());
        assertEquals("GAS MASS", GAS_MASS.label());
        assertEquals("WATER CUT VOL", WATER_CUT_VOLUME.label());
    }

    @Test
    void itsUnitIsAFractionAndItsLabelAnAnalyser() {
        assertEquals(Sensor.Unit.FRACTION, Sensor.primaryUnit(Sensor.Kind.COMPOSITION));
        assertTrue(Sensor.secondaryUnit(Sensor.Kind.COMPOSITION).isEmpty());
        assertEquals("AT-0003", new SensorId(new UUID(2, 2), 3, Sensor.Kind.COMPOSITION).label());
    }
}
