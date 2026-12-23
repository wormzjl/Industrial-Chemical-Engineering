package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.runtime.fluid.ConverterUnit;
import com.wormzjl.icheme.runtime.fluid.Converters;
import com.wormzjl.icheme.runtime.fluid.EquipmentAlarm;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.Blueprint;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.world.inventory.ControlMenuCommands;

import io.netty.buffer.Unpooled;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.RegistryFriendlyByteBuf;

import org.junit.jupiter.api.Test;

import java.nio.file.*;
import java.util.*;

class ControlSystemTest {
    @Test
    void aColumnMemberRemainsReachableUntilItsStoredReportDropsIt() throws Exception {
        var saved = corpus();
        var controller = saved.panels().iterator().next();
        long column = saved.ports().values().stream().filter(p -> p.host() > 0).findFirst().orElseThrow().host();
        var hosts = new ControlHosts(null, saved);
        long placed = new BlockPos(32, 70, 0).asLong();
        var slot = new AssemblyReport.SlotReport(new Blueprint.Slot("condenser", 0), AssemblyReport.State.OK,
                placed, AssemblyReport.NONE, "");
        var report = new AssemblyReport(List.of(slot), List.of(), Set.of(), List.of(placed));
        var shape = EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER, 1.5, 6, EquipmentShape.Heading.NORTH, 2);
        long member = 51, second = 52;
        var binding = new BuiltInInputs.Binding(member, shape, new Position(controller.dimension(), 32, 70, 0),
                List.of(member, second));

        hosts.refreshColumnMembers(column, report, origin -> {
            assertEquals(placed, origin);
            return binding;
        });
        assertEquals(Set.of(column, member, second), hosts.visibleHosts(controller.id()));
        // WP8: a unit on a later node (a kettle's shell, a tower's basin) reads the handles of its equipment's host.
        assertEquals(member, hosts.unitHost(second));
        assertEquals(member, hosts.unitHost(member));
        assertEquals(999_998L, hosts.unitHost(999_998L), "a unit no binding holds is its own host");
        hosts.refreshColumnMembers(column, report, origin -> null);
        assertTrue(hosts.wired(controller.id(), second), "the last binding survives an unavailable member");

        hosts.refreshColumnMembers(column, new AssemblyReport(List.of(), List.of(), Set.of(), List.of()), origin -> null);
        assertEquals(Set.of(column), hosts.visibleHosts(controller.id()));
        assertFalse(hosts.wired(controller.id(), second));
    }

    /** An equipment's channels are kept while its binding is equal, and built again when its shape or a node changes or it returns. */
    @Test
    void anEquipmentsChannelsAreBuiltAgainOnlyWhenItsBindingChanges() {
        var hosts = new ControlHosts(null, new ControlFacts());
        var at = new Position("minecraft:overworld", 32, 70, 0);
        var two = new BuiltInInputs.Binding(51, EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER, 1.5, 6, EquipmentShape.Heading.NORTH, 2), at, List.of(51L, 52L));
        var first = hosts.boundChannels(two);
        assertEquals(BuiltInInputs.channels(two), first);
        assertSame(first, hosts.boundChannels(new BuiltInInputs.Binding(51, EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER, 1.5, 6, EquipmentShape.Heading.NORTH, 2),
                at, List.of(51L, 52L))), "an equal binding made anew");
        var node = new BuiltInInputs.Binding(51, two.shape(), at, List.of(51L, 53L));
        assertEquals(BuiltInInputs.channels(node), hosts.boundChannels(node), "another node behind the shell side");
        assertNotEquals(first, hosts.boundChannels(node));
        var kind = new BuiltInInputs.Binding(51, EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 2, 6, EquipmentShape.Heading.NORTH, 0), at, List.of(51L, 53L));
        assertEquals(BuiltInInputs.channels(kind), hosts.boundChannels(kind), "another equipment on the host");
        var kept = hosts.boundChannels(kind);
        hosts.removeHost(51);
        assertNotSame(kept, hosts.boundChannels(kind), "a removed host keeps nothing");
    }

    /**
     * "Column brings it" (owner, 2026-12-02): a sensor whose host stands on the column's footprint or at a fitting is reached
     * through the column's cable; one outside the footprint is not; a column the bus does not reach brings nothing.
     */
    @Test
    void anInstrumentOnAColumnsInnerLineIsReachedThroughTheColumnsCable() throws Exception {
        var saved = corpus();
        var controller = saved.panels().iterator().next();
        long column = saved.ports().values().stream().filter(p -> p.host() > 0).findFirst().orElseThrow().host();
        var hosts = new ControlHosts(null, saved);
        long placed = new BlockPos(32, 70, 0).asLong(), inner = new BlockPos(33, 71, 0).asLong(), fitting = new BlockPos(34, 72, 0).asLong();
        long outside = new BlockPos(40, 70, 0).asLong();
        var unit = new AssemblyReport.SlotReport(new Blueprint.Slot("condenser", 0), AssemblyReport.State.OK, placed, AssemblyReport.NONE, "");
        var valve = new AssemblyReport.SlotReport(new Blueprint.Slot("reflux_valve", 0), AssemblyReport.State.OK, fitting, AssemblyReport.NONE, "");
        var report = new AssemblyReport(List.of(unit, valve), List.of(), Set.of(placed, inner), List.of(placed));
        long onInner = 61, onFitting = 62, onOutside = 63;
        hosts.refreshColumnMembers(column, report, origin -> null, Map.of(onInner, inner, onFitting, fitting, onOutside, outside));
        var visible = hosts.visibleHosts(controller.id());
        assertTrue(visible.containsAll(Set.of(onInner, onFitting)), "on the footprint and at a fitting: " + visible);
        assertFalse(visible.contains(onOutside), "outside the footprint it needs its own cable");
        // A column the bus does not reach: its inner instruments stay unreached.
        long far = 999_999;
        hosts.refreshColumnMembers(far, new AssemblyReport(List.of(unit), List.of(), Set.of(inner), List.of(placed)), origin -> null, Map.of(64L, inner));
        assertFalse(hosts.visibleHosts(controller.id()).contains(64L), "a column not reached brings nothing");
    }

    @Test
    void anUnloadedBeaconClearsItsAcknowledgementAndRearmsOnTheNextRise() throws Exception {
        var facts = corpus();
        var panel = facts.panels().iterator().next();
        var panelPort = facts.port(panel.id());
        var source = facts.ports().values().stream().filter(p -> p.host() > 0).findFirst().orElseThrow();
        var input = ControlInput.builtIn(source.host(), source.host(), "alarm_no_power", Sensor.Kind.ALARM, "ALARM:NO_POWER");

        facts.removePanel(panel.id());
        facts.port(new DataPort(panelPort.id(), DataPort.Kind.ALARM, 0, panelPort.dimension(), panelPort.owner(),
                panelPort.centre(), panelPort.cell(), panelPort.face(), panelPort.u(), panelPort.v()));
        facts.alarm(new ControlFacts.Alarm(panel.id(), panel.dimension(), panel.position(), 0,
                new AlarmSettings("", true, AlarmSettings.Source.INPUT, input.instance(), Sensor.Unit.METRE,
                        AlarmSettings.Comparison.ABOVE, 0)));
        var saved = ControlFacts.load(facts.save(new CompoundTag(), null));
        var alarms = new ControlAlarms(dimension -> null, saved, new ControlHosts(null, saved));
        var inputs = Map.of(input.instance(), input);
        var raised = new Sensor.Reading(input.instance(), input.kind(), input.channel(), 1, 0, 0, 100,
                Instrument.Availability.AVAILABLE);
        var clear = new Sensor.Reading(input.instance(), input.kind(), input.channel(), 0, 0, 0, 300,
                Instrument.Availability.AVAILABLE);
        alarms.run(inputs, Map.of(input.instance(), raised));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(panel.id()));
        var acknowledgements = new ArrayList<Boolean>();
        assertTrue(alarms.acknowledge(panel.id(), acknowledgements::add));
        assertTrue(acknowledgements.isEmpty());
        alarms.applyEdits(inputs);
        assertTrue(acknowledgements.isEmpty());
        alarms.run(inputs, Map.of(input.instance(), raised));
        assertEquals(List.of(true), acknowledgements);
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(panel.id()));
        alarms.run(inputs, Map.of(input.instance(), clear));
        assertEquals(AlarmLaw.Status.CLEAR, alarms.status(panel.id()));
        alarms.run(inputs, Map.of(input.instance(), raised));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(panel.id()));
    }

    @Test
    void aSavedMotorPortStillReachesItsShaftControlsWithoutTheMotorBlockEntity() throws Exception {
        var facts = corpus();
        var panel = facts.panels().iterator().next();
        var opposite = facts.port(panel.id());
        facts.removePanel(panel.id());
        var port = facts.ports().values().stream().filter(p -> p.host() > 0).findFirst().orElseThrow();
        facts.port(new DataPort(port.id(), DataPort.Kind.ACTUATOR, port.host(), port.dimension(), port.owner(),
                port.centre(), port.cell(), port.face(), port.u(), port.v()));
        long mover = port.host() + 1;
        facts.port(new DataPort(opposite.id(), DataPort.Kind.ACTUATOR, mover, opposite.dimension(), opposite.owner(),
                opposite.centre(), opposite.cell(), opposite.face(), opposite.u(), opposite.v()));
        var saved = ControlFacts.load(facts.save(new CompoundTag(), null));
        var hosts = new ControlHosts(null, saved);
        assertEquals(Set.of(mover), hosts.connectedHosts(port.host()));
    }

    @Test
    void removingASensorSocketLeavesItsCableAndHistoricalIdRoundTrippable() throws Exception {
        var facts = corpus();
        var port =
                facts.ports().values().stream().filter(p -> p.host() > 0).findFirst().orElseThrow();
        var cables = facts.cables();
        facts.removePort(port.id());
        var read = ControlFacts.load(facts.save(new CompoundTag(), null));
        assertNull(read.port(port.id()));
        assertEquals(new HashSet<>(cables), new HashSet<>(read.cables()));
        var panel = read.panels().iterator().next();
        assertTrue(
                new DataBus(read.cables(), read.ports()).hosts(panel.id(), read::port).isEmpty());
    }

    @Test
    void operatorVisibilityContainsOnlyHostsOnItsDataBus() throws Exception {
        var facts = corpus();
        var controller = facts.panels().iterator().next();
        var sensor =
                facts.ports().values().stream().filter(p -> p.host() > 0).findFirst().orElseThrow();
        var other =
                new DataPort(
                        new UUID(0, 800),
                        DataPort.Kind.SENSOR,
                        800,
                        sensor.dimension(),
                        new BlockPos(20, 0, 0),
                        new net.minecraft.world.phys.Vec3(20.5, .5, -.1),
                        new BlockPos(20, 0, -1),
                        Direction.SOUTH,
                        0,
                        0);
        facts.port(other);
        var bus = new DataBus(facts.cables(), facts.ports());
        assertEquals(Set.of(sensor.host()), bus.hosts(controller.id(), facts::port));
        assertFalse(bus.hosts(controller.id(), facts::port).contains(other.host()));
        facts.removeCable(facts.cables().iterator().next().site());
        assertTrue(
                new DataBus(facts.cables(), facts.ports())
                        .hosts(controller.id(), facts::port)
                        .isEmpty());
        assertNotNull(
                facts.port(sensor.id()),
                "Disconnected equipment and its stable IDs remain built facts");
    }

    @Test
    void inventoryCorrectionClosesEitherBalanceInOneInterval() {
        double outlet = InventoryControl.target(110, 100, 3, 115, 5, 5, true);
        assertEquals(100, 110 + (2 - outlet) * 5, 1e-12);
        double inlet = InventoryControl.target(90, 100, 3, 85, 5, 5, false);
        assertEquals(100, 90 + (inlet - 2) * 5, 1e-12);
        assertEquals(0, InventoryControl.target(80, 100, 1, 80, 5, 5, true));
        assertEquals(0, InventoryControl.target(120, 100, 1, 120, 5, 5, false));
    }

    /** A first decision (no earlier sample, NaN) acts on the level error alone: the actuated flow it reads is not the balance
     * (the level loop's draining drum, FEED_STEP_HOLD_REVIEW.md: 0.737 m³/s out on a 0.199 m³/s feed asked 0.667 m³/s). A
     * reading that has not advanced since the earlier sample has no balance over a zero interval: the controller holds
     * the output in force (ControlLaw.level), and the law refuses the sample (LEVEL_LOOP_REVIEW.md). */
    @Test
    void aFirstDecisionActsOnTheLevelErrorAlone() {
        assertEquals(0, InventoryControl.target(.114, 1.555, .737, Double.NaN, 0, 20, true));
        assertEquals((1.555 - .114) / 20, InventoryControl.target(.114, 1.555, .737, Double.NaN, 0, 20, false), 1e-15);
        assertEquals((2 - 1.555) / 20, InventoryControl.target(2, 1.555, .737, Double.NaN, 0, 20, true), 1e-15);
        assertEquals(0, InventoryControl.target(2, 1.555, .737, Double.NaN, 0, 20, false));
        assertThrows(IllegalArgumentException.class, () -> InventoryControl.target(1.555, 3.976, .2, 1.555, 0, 20, true));
    }

    @Test
    void everyControlCorpusRetainsFactsAndConnectivity() throws Exception {
        try (var paths = Files.list(Path.of("src/test/resources/compat/control"))) {
            for (var path : paths.filter(p -> p.toString().endsWith(".snbt")).toList()) {
                var tag = TagParser.parseTag(Files.readString(path));
                var read = ControlFacts.load(tag);
                var saved = read.save(new CompoundTag(), null);
                for (var key : tag.getAllKeys())
                    if (!key.equals("format"))
                        assertEquals(tag.get(key), saved.get(key), path + " / " + key);
                assertEquals(saved, ControlFacts.load(saved).save(new CompoundTag(), null));
                // A box's socket reaches the sensor; a built-in controller has no socket of its own (brief 7).
                var boxes = read.panels().stream().filter(p -> !p.hosted()).toList();
                if (!boxes.isEmpty()) {
                    var panel = boxes.getFirst();
                    // A host's socket on a cable (the hosted image's valve socket has none).
                    var sensor =
                            read.ports().values().stream()
                                    .filter(p -> p.host() > 0 && read.wired(p.id()))
                                    .findFirst()
                                    .orElseThrow();
                    assertTrue(
                            new DataBus(read.cables(), read.ports())
                                    .connected(panel.id(), sensor.id()));
                }
            }
        }
    }

    @Test
    void onlyAnExplicitCreativePlacementCanProvideCreativeFe() throws Exception {
        var current = ControlFacts.load(TagParser.parseTag(Files.readString(
                Path.of("src/test/resources/compat/control/control-7-power.snbt"))));
        var source = new DataBus.Site("minecraft:overworld", BlockPos.ZERO, 0);
        assertEquals(Set.of(source), current.creativePower());
        assertEquals(7, current.port(new UUID(0, 2)).host());
        assertEquals(7, current.port(new UUID(0, 3)).host());
        current.creativePower(source, false);
        assertTrue(ControlFacts.load(current.save(new CompoundTag(), null)).creativePower().isEmpty());
    }

    /** A control store below the baseline format 7 is refused whole; one of a later format was written by a newer build. */
    @Test
    void aStoreBelowTheBaselineOrOfANewerFormatIsRefused() throws Exception {
        var tag = TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-power.snbt")));
        var below = tag.copy();
        below.putInt("format", ControlFacts.FORMAT - 1);
        var refusal = assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(below)).getMessage();
        assertTrue(refusal.contains("refused whole"), refusal);
        var newer = tag.copy();
        newer.putInt("format", ControlFacts.FORMAT + 1);
        refusal = assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(newer)).getMessage();
        assertTrue(refusal.contains("newer build"), refusal);
    }

    @Test
    void sensorIdsSurviveHostChangesAndAreNeverReused() throws Exception {
        var facts =
                ControlFacts.load(
                        TagParser.parseTag(
                                Files.readString(
                                        Path.of(
                                                "src/test/resources/compat/control/control-7-sensor.snbt"))));
        var instance = new UUID(0, 3);
        var before =
                new com.wormzjl.icheme.runtime.instrument.Sensor.Installed(
                        new com.wormzjl.icheme.runtime.instrument.Instrument.Key(10, "level_body"),
                        instance,
                        1,
                        com.wormzjl.icheme.runtime.instrument.Sensor.Kind.LEVEL);
        assertEquals("LT-0012", facts.identify(before).label());
        var moved =
                new com.wormzjl.icheme.runtime.instrument.Sensor.Installed(
                        new com.wormzjl.icheme.runtime.instrument.Instrument.Key(99, "level_body"),
                        instance,
                        2,
                        before.kind());
        assertEquals(facts.identify(before), facts.identify(moved));
        var replacement =
                new com.wormzjl.icheme.runtime.instrument.Sensor.Installed(
                        before.key(), new UUID(0, 4), 3, before.kind());
        assertEquals("LT-0013", facts.identify(replacement).label());
        assertNotEquals(before.instance(), replacement.instance());
        assertEquals(
                facts.sensorId(instance),
                ControlFacts.load(facts.save(new CompoundTag(), null)).sensorId(instance));
    }

    @Test
    void wrongTypeListsDuplicateSocketsAndDamagedNamesRefuseFacts() throws Exception {
        var saved = corpus().save(new CompoundTag(), null);
        var bad = saved.copy();
        var list = new ListTag();
        list.add(StringTag.valueOf("lost cable"));
        bad.put("cables", list);
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(bad));
        var duplicate = saved.copy();
        duplicate.getList("ports", 10).add(duplicate.getList("ports", 10).getCompound(0).copy());
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(duplicate));
        var name = saved.copy();
        name.getList("panels", 10)
                .getCompound(0)
                .getCompound("settings")
                .putString("name", "invalid\nname");
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(name));
    }

    @Test
    void coincidentFacesWithDifferentOffsetsRemainSeparate() {
        var first = new UUID(0, 1);
        var second = new UUID(0, 2);
        var a =
                new DataBus.Cable(
                        new DataBus.Site("minecraft:overworld", BlockPos.ZERO, 0),
                        new ConduitGeometry.Key(0, 0).connect(4, 0, 0).connect(5, 0, 0),
                        0,
                        Map.of(Direction.WEST, first));
        var b =
                new DataBus.Cable(
                        new DataBus.Site("minecraft:overworld", new BlockPos(1, 0, 0), 0),
                        new ConduitGeometry.Key(0, 0).connect(4, 8, 0).connect(5, 8, 0),
                        0,
                        Map.of(Direction.EAST, second));
        var ports =
                Map.of(
                        first,
                        new DataPort(
                                first,
                                DataPort.Kind.SENSOR,
                                1,
                                "minecraft:overworld",
                                new BlockPos(-1, 0, 0),
                                new net.minecraft.world.phys.Vec3(-.1, .5, .5),
                                BlockPos.ZERO,
                                Direction.WEST,
                                0,
                                0),
                        second,
                        new DataPort(
                                second,
                                DataPort.Kind.ACTUATOR,
                                2,
                                "minecraft:overworld",
                                new BlockPos(2, 0, 0),
                                new net.minecraft.world.phys.Vec3(2.1, .75, .5),
                                new BlockPos(1, 0, 0),
                                Direction.EAST,
                                8,
                                0));
        assertFalse(new DataBus(List.of(a, b), ports).connected(first, second));
        var joined = new DataBus.Cable(b.site(), b.geometry().connect(4, 0, 0), 0, b.endpoints());
        assertTrue(new DataBus(List.of(a, joined), ports).connected(first, second));
    }

    private static ControlFacts corpus() throws Exception {
        return ControlFacts.load(
                TagParser.parseTag(
                        Files.readString(
                                Path.of("src/test/resources/compat/control/control-7-sensor.snbt"))));
    }

    @Test
    void wiringIndexFollowsCableEditsWithoutLosingPortFacts() throws Exception {
        var facts = corpus();
        var cable = facts.cables().iterator().next();
        var id = cable.endpoints().values().iterator().next();
        assertTrue(facts.wired(id));
        facts.removeCable(cable.site());
        assertFalse(facts.wired(id));
        assertNotNull(facts.port(id));
        facts.cable(cable);
        assertTrue(facts.wired(id));
        facts.cable(new DataBus.Cable(cable.site(), cable.geometry(), cable.arms(), Map.of()));
        assertFalse(facts.wired(id));
    }

    @Test
    void clientEndpointCopiesRetainBothSocketIdentities() {
        var ports = Map.of(Direction.WEST, new UUID(0, 11), Direction.EAST, new UUID(0, 12));
        assertEquals(ports, DataBus.loadEndpoints(DataBus.saveEndpoints(ports)));
        var invalid = new ListTag();
        invalid.add(StringTag.valueOf("not an endpoint"));
        assertThrows(IllegalArgumentException.class, () -> DataBus.loadEndpoints(invalid));
    }

    @Test
    void remountingCentersUnusedPortsAndPreservesWiredEntryFacts() {
        for (var kind : List.of(DataPort.Kind.CONTROLLER, DataPort.Kind.POWER_INPUT)) {
            var old =
                    new DataPort(
                            new UUID(0, 1),
                            kind,
                            0,
                            "minecraft:overworld",
                            BlockPos.ZERO,
                            new net.minecraft.world.phys.Vec3(.3, .3, -.1),
                            new BlockPos(0, 0, -1),
                            Direction.SOUTH,
                            -7,
                            8);
            var current =
                    new DataPort(
                            new UUID(0, 2),
                            kind,
                            0,
                            old.dimension(),
                            old.owner(),
                            new net.minecraft.world.phys.Vec3(.5, .5, -.1),
                            old.cell(),
                            old.face(),
                            0,
                            0);
            var unused = DataPorts.remount(old, current, false);
            assertEquals(old.id(), unused.id());
            assertEquals(0, unused.u());
            assertEquals(0, unused.v());
            var wired = DataPorts.remount(old, current, true);
            assertEquals(old.id(), wired.id());
            assertEquals(old.cell(), wired.cell());
            assertEquals(old.face(), wired.face());
            assertEquals(old.u(), wired.u());
            assertEquals(old.v(), wired.v());
            assertEquals(current.centre(), wired.centre());
            assertEquals(wired, DataPort.load(wired.save()));
            var otherSide =
                    new DataPort(
                            current.id(),
                            kind,
                            0,
                            current.dimension(),
                            current.owner(),
                            current.centre(),
                            current.cell(),
                            current.face().getOpposite(),
                            0,
                            0);
            assertEquals(
                    old,
                    DataPorts.remount(old, otherSide, true),
                    "A connected terminal stays on its built side until rewired");
        }
    }

    @Test
    void omnidirectionalSupplyRetainsThePrimarySocketAndSavedFaceIdentities() {
        var primary =
                new DataPort(
                        new UUID(0, 600),
                        DataPort.Kind.POWER_OUTPUT,
                        0,
                        "minecraft:overworld",
                        BlockPos.ZERO,
                        new net.minecraft.world.phys.Vec3(1.02, .5, .5),
                        new BlockPos(1, 0, 0),
                        Direction.WEST,
                        0,
                        0);
        var faces = com.wormzjl.icheme.runtime.power.PowerPorts.omnidirectional(primary);
        assertEquals(6, faces.size());
        assertEquals(6, faces.stream().map(DataPort::id).distinct().count());
        assertEquals(
                java.util.EnumSet.allOf(Direction.class),
                faces.stream().map(DataPort::face).collect(java.util.stream.Collectors.toSet()));
        assertSame(
                primary,
                faces.stream().filter(p -> p.id().equals(primary.id())).findFirst().orElseThrow());
        var facts = new ControlFacts();
        faces.forEach(facts::port);
        var read = ControlFacts.load(facts.save(new CompoundTag(), null));
        assertEquals(
                faces,
                com.wormzjl.icheme.runtime.power.PowerPorts.omnidirectional(
                        read.port(primary.id())));
        for (var port : faces) {
            assertEquals(DataPort.Kind.POWER_OUTPUT, port.kind());
            assertEquals(0, port.u());
            assertEquals(0, port.v());
        }
    }

    @Test
    void powerFactsRoundTripAndCannotJoinTheDataBus() throws Exception {
        var facts =
                ControlFacts.load(
                        TagParser.parseTag(
                                Files.readString(
                                        Path.of(
                                                "src/test/resources/compat/control/control-7-power-cable.snbt"))));
        var power =
                new DataBus(
                        facts.cables(),
                        facts.ports(),
                        com.wormzjl.icheme.science.equipment.CableMedium.POWER);
        assertTrue(power.connected(new UUID(0, 1), new UUID(0, 2)));
        assertFalse(
                new DataBus(facts.cables(), facts.ports())
                        .connected(new UUID(0, 1), new UUID(0, 2)));
        assertEquals(
                Set.of(new UUID(0, 1), new UUID(0, 2)),
                power.connected(facts.cables().iterator().next().site()));
        var wires = new ArrayList<>(facts.cables());
        var second = wires.get(1);
        wires.set(
                1,
                new DataBus.Cable(
                        second.site(),
                        new ConduitGeometry.Key(
                                second.geometry().joints(), second.geometry().offsets()),
                        second.arms(),
                        second.endpoints()));
        assertFalse(
                new DataBus(
                                wires,
                                facts.ports(),
                                com.wormzjl.icheme.science.equipment.CableMedium.POWER)
                        .connected(new UUID(0, 1), new UUID(0, 2)));
        assertTrue(
                corpus().cables().stream()
                        .allMatch(
                                c ->
                                        c.geometry().medium()
                                                == com.wormzjl.icheme.science.equipment.CableMedium
                                                        .DATA));
    }
    /** W5c C2 (option Q2): a rack lane keeps its rack cell's frame; a store of a format below the baseline is refused. */
    @Test
    void aRackLanesFrameIsAFact() throws Exception {
        var tag =
                TagParser.parseTag(
                        Files.readString(Path.of("src/test/resources/compat/control/control-7-rack-frame.snbt")));
        var lane =
                ControlFacts.load(tag).cables().stream()
                        .filter(c -> c.site().lane() > 0)
                        .findFirst()
                        .orElseThrow();
        assertEquals(
                new com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.RackFrame(
                        com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST,
                        com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.RackShape.STRAIGHT),
                lane.frame());
        var older = tag.copy();
        older.putInt("format", 3);
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.load(older));
        var three =
                ControlFacts.load(
                        TagParser.parseTag(
                                Files.readString(
                                        Path.of("src/test/resources/compat/control/control-7-power-cable.snbt"))));
        assertTrue(three.cables().stream().allMatch(c -> c.frame() == null), "cable blocks hold no frame");
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new DataBus.Cable(
                                new DataBus.Site(lane.site().dimension(), lane.site().cell(), 0),
                                new ConduitGeometry.Key(48, 0, com.wormzjl.icheme.science.equipment.CableMedium.DATA),
                                0,
                                Map.of(),
                                lane.frame()),
                "a cable block lies in no rack frame");
    }

    /** W5c C2 (option Q1): a held cable leaves the buses, never the facts. */
    @Test
    void aHeldCableLeavesTheBusAndNeverTheFacts() throws Exception {
        var facts =
                ControlFacts.load(
                        TagParser.parseTag(
                                Files.readString(
                                        Path.of("src/test/resources/compat/control/control-7-power-cable.snbt"))));
        var power = com.wormzjl.icheme.science.equipment.CableMedium.POWER;
        var site = facts.cables().iterator().next().site();
        long revision = facts.topologyRevision();
        assertTrue(facts.hold(site, true));
        assertFalse(facts.hold(site, true), "held once");
        assertTrue(facts.topologyRevision() > revision, "the buses are rebuilt");
        assertFalse(new DataBus(facts.standing(), facts.ports(), power).connected(new UUID(0, 1), new UUID(0, 2)));
        assertEquals(2, facts.save(new CompoundTag(), null).getList("cables", 10).size(), "the fact stays");
        assertTrue(facts.hold(site, false));
        assertTrue(new DataBus(facts.standing(), facts.ports(), power).connected(new UUID(0, 1), new UUID(0, 2)));
        assertFalse(facts.hold(new DataBus.Site(site.dimension(), site.cell().above(), 0), true), "no fact, no hold");
    }
    /** W5c C3 (option Q1): a held controller is state, never a fact, and it leaves with its facts. */
    @Test
    void aHeldControllerIsNeverAFact() throws Exception {
        var facts =
                ControlFacts.load(
                        TagParser.parseTag(
                                Files.readString(
                                        Path.of("src/test/resources/compat/control/control-7-sensor.snbt"))));
        var id = facts.panels().iterator().next().id();
        var before = facts.save(new CompoundTag(), null);
        assertTrue(facts.holdPanel(id, true));
        assertFalse(facts.holdPanel(id, true), "held once");
        assertTrue(facts.heldPanel(id));
        assertEquals(before, facts.save(new CompoundTag(), null), "a hold is never saved");
        assertFalse(facts.holdPanel(new UUID(7, 7), true), "no facts, no hold");
        facts.removePanel(id);
        assertFalse(facts.heldPanel(id), "the hold leaves with the controller");
    }

    /**
     * A DCS's column page (W6.2): a console whose bus reaches the column runs Start, the set points and Stop at the column;
     * one with no data link, or a controller box, is refused and the column sees nothing.
     */
    @Test
    void aDcsColumnCommandReachesTheColumnOnlyOverItsDataLink() {
        var calls = new ArrayList<String>();
        var door = new ColumnCommands.Door() {
            @Override public String start(long host) { calls.add("start " + host); return null; }
            @Override public void stop(long host) { calls.add("stop " + host); }
            @Override public String setpoints(long host, List<Double> values) { calls.add("apply " + host + " " + values); return values.isEmpty() ? "the set points do not fit the column's design" : null; }
        };
        var start = new ColumnCommands.Command(12, ColumnCommands.Action.START, List.of());
        assertEquals(ColumnCommands.NO_DATA_LINK, ColumnCommands.run(true, true, false, start, door));
        assertEquals(ColumnCommands.NOT_A_DCS, ColumnCommands.run(false, true, true, start, door));
        assertEquals(ColumnCommands.CHANGED, ColumnCommands.run(true, false, true, start, door));
        assertEquals(List.of(), calls, "a refused command reaches no column");
        assertEquals(ColumnCommands.APPLIED, ColumnCommands.run(true, true, true, start, door));
        assertEquals(ColumnCommands.APPLIED, ColumnCommands.run(true, true, true, new ColumnCommands.Command(12, ColumnCommands.Action.APPLY, List.of(30.0, 318.15)), door));
        assertEquals("the set points do not fit the column's design", ColumnCommands.run(true, true, true, new ColumnCommands.Command(12, ColumnCommands.Action.APPLY, List.of()), door),
                "the column's own refusal is the answer");
        assertEquals(ColumnCommands.APPLIED, ColumnCommands.run(true, true, true, new ColumnCommands.Command(12, ColumnCommands.Action.STOP, List.of()), door));
        assertEquals(List.of("start 12", "apply 12 [30.0, 318.15]", "apply 12 []", "stop 12"), calls);
        assertThrows(IllegalArgumentException.class, () -> new ColumnCommands.Command(12, ColumnCommands.Action.APPLY, Collections.nCopies(65, 1.0)));
    }

    @Test
    void aDcsColumnCommandCarriesItsMenuRequestAndTarget() {
        var command = new ColumnCommands.Command(129, ColumnCommands.Action.APPLY, List.of(30.0, 318.15));
        var sent = new ControlNetwork.ColumnCommand(7, 8193, command);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            ControlNetwork.ColumnCommand.CODEC.encode(buffer, sent);
            assertEquals(sent, ControlNetwork.ColumnCommand.CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    /** A feed-rate loop's plan (W6.3): a flow target over the feed's molar mass; a level loop's volume flow at the feed's density over it. */
    @Test
    void aColumnLoopPlansTheFeedInMolesPerSecond() {
        assertEquals(100, ControlLaw.flowFeed(25, .25), 1e-12, "25 kg/s of a 250 g/mol feed is 100 mol/s");
        assertEquals(0, ControlLaw.flowFeed(-1, .25), 0, "no negative plan");
        assertEquals(80, ControlLaw.levelFeed(.025, 800, .25), 1e-12, "0.025 m³/s at 800 kg/m³ of a 250 g/mol feed is 80 mol/s");
        assertEquals(0, ControlLaw.levelFeed(-.1, 800, .25), 0);
    }

    /**
     * A level loop on a column reads its feed valve's density from the pipe whatever the pipe run's sense (batch
     * 2026-11-10-column-failure-modes, stage 5 case 12: a run compiled against the flow read -9.6 kg/s, and the loop
     * answered NO LEVEL BALANCE while the feed ran).
     */
    @Test
    void aColumnLevelLoopReadsItsFeedValveEitherWay() {
        assertEquals(800, ControlLaw.feedDensity(8, .01), 1e-9);
        assertEquals(800, ControlLaw.feedDensity(-8, -.01), 1e-9, "a run compiled against the flow");
        assertTrue(Double.isNaN(ControlLaw.feedDensity(0, 0)), "nothing flowing: no density");
    }

    @Test
    void aDcsConverterFormChangesEveryFieldTogetherAndKeepsTheMode() {
        var initial = new Converters.Settings(ConverterUnit.Mode.OFF, 5, .05,
                new double[] {Double.NaN, Double.NaN, Double.NaN, Double.NaN});
        var balance = new ConverterCommands.Command(12, ConverterCommands.Action.SET_MODE, ConverterUnit.Mode.BALANCE, List.of());
        var balanced = balance.settings(initial);
        assertEquals(ConverterUnit.Mode.BALANCE, balanced.mode());
        assertEquals(initial.rate(), balanced.rate());
        assertArrayEquals(initial.thresholds(), balanced.thresholds());

        var apply = new ConverterCommands.Command(12, ConverterCommands.Action.APPLY_BALANCE, null, List.of(2.5, .1, .9, .1, -1.0, -1.0));
        var clamped = apply.settings(balanced).clamped(2);
        assertEquals(ConverterUnit.Mode.BALANCE, clamped.mode());
        assertEquals(2, clamped.rate(), 0);
        assertEquals(.1, clamped.deadband());
        assertArrayEquals(new double[] {.9, .1, Double.NaN, Double.NaN}, clamped.thresholds());

        var otherMode = new ConverterCommands.Command(12, ConverterCommands.Action.SET_MODE, ConverterUnit.Mode.TO_FORGE, List.of());
        var rateAndThresholds = new ConverterCommands.Command(12, ConverterCommands.Action.APPLY, null, List.of(1.0, .8, .2, -1.0, -1.0));
        var next = rateAndThresholds.settings(otherMode.settings(clamped)).clamped(2);
        assertEquals(ConverterUnit.Mode.TO_FORGE, next.mode());
        assertEquals(clamped.deadband(), next.deadband(), 0);
        assertEquals(1, next.rate(), 0);
        assertArrayEquals(new double[] {.8, .2, Double.NaN, Double.NaN}, next.thresholds());
        assertEquals(Converters.Settings.MIN_DEADBAND, new Converters.Settings(ConverterUnit.Mode.OFF, 1, 0, new double[4]).clamped(2).deadband(), 0);
        assertEquals(Converters.Settings.MAX_DEADBAND, new Converters.Settings(ConverterUnit.Mode.OFF, 1, 2, new double[4]).clamped(2).deadband(), 0);
        assertThrows(IllegalArgumentException.class, () -> new ConverterCommands.Command(12, ConverterCommands.Action.APPLY, null, List.of(.5)));
        assertThrows(IllegalArgumentException.class, () -> new ConverterCommands.Command(12, ConverterCommands.Action.APPLY, null, List.of(1.0, .8, Double.NaN, -1.0, -1.0)));
        assertThrows(NullPointerException.class, () -> new ConverterCommands.Command(12, ConverterCommands.Action.SET_MODE, null, List.of()));
    }

    @Test
    void onlyThisMenusContiguousEditsAdvanceItsPublishedBaseline() {
        var operator = new ControlMenuCommands();
        var other = new ControlMenuCommands();
        var panel = UUID.randomUUID();
        assertTrue(operator.matches(panel, 6, 6));
        operator.advanced(panel, 6, 7);
        assertTrue(operator.matches(panel, 6, 7));
        assertFalse(other.matches(panel, 6, 7));
        operator.advanced(panel, 7, 8);
        assertTrue(operator.matches(panel, 6, 8));
        other.advanced(panel, 8, 9);
        assertFalse(operator.matches(panel, 6, 9));
        assertTrue(operator.matches(panel, 9, 9));
        operator.advanced(panel, 9, 10);
        assertFalse(operator.matches(panel, 8, 10));
        assertTrue(operator.matches(panel, 9, 10));
    }

    @Test
    void theLastAcceptedFormOwnsTheCadencesSettingsRevision() {
        var first = new ControlMenuCommands();
        var last = new ControlMenuCommands();
        var controller = new UUID(0, 1);
        var otherController = new UUID(0, 2);
        var enabled = new ControlSettings("Loop", true, new UUID(0, 3), 5,
                Sensor.Unit.METRE, 2, ControlSettings.Action.OUTLET);
        var disabled = new ControlSettings("Loop", false, enabled.sensor(), enabled.output(),
                enabled.unit(), enabled.target(), enabled.action());
        var forms = new ControlEditBatch<ControlSettings>();

        forms.accept(controller, 6, first, 1, disabled);
        forms.accept(otherController, 3, first, 2, disabled);
        assertTrue(last.matches(controller, 6, 6));
        forms.accept(controller, 6, last, 1, enabled);

        var written = new HashMap<UUID, ControlSettings>();
        forms.apply((target, settings) -> assertNull(written.put(target, settings)));
        assertEquals(Map.of(controller, enabled, otherController, disabled), written);
        assertEquals(List.of(new ControlMenuCommands.Result(1, 7, ColumnCommands.APPLIED),
                        new ControlMenuCommands.Result(2, 4, ColumnCommands.APPLIED)), first.take());
        assertEquals(List.of(new ControlMenuCommands.Result(1, 7, ColumnCommands.APPLIED)), last.take());
        assertFalse(first.matches(controller, 6, 7));
        assertTrue(last.matches(controller, 6, 7));
        assertTrue(first.matches(otherController, 3, 4));
    }

    @Test
    void cachedListPagingUsesTheRequestedPageAndKeepsTheSelectedChoice() {
        var choices = new ListTag();
        for (int i = 0; i < 7; i++) {
            var choice = new CompoundTag();
            choice.putInt("id", i);
            choices.add(choice);
        }
        assertEquals(3, ControlPublication.pageCount(choices, 3));
        var page = ControlPublication.page(choices, 1, 3, choice -> choice.getInt("id") == 0);
        assertEquals(List.of(3, 4, 5, 0), page.stream().map(choice -> ((CompoundTag) choice).getInt("id")).toList());
        var end = ControlPublication.page(choices, 99, 3, choice -> choice.getInt("id") == 6);
        assertEquals(List.of(6), end.stream().map(choice -> ((CompoundTag) choice).getInt("id")).toList());
    }

    /**
     * A fixed pollution monitor on the data bus (batch 2026-11-15-pollution-system, WP10): its sensor socket lists it on a
     * controller only while a cable links them; its five channels (four indices, the gas alarm) derive from its host alone,
     * so they are the same after the facts' save and load; a monitor placed again at its block takes its socket back. No
     * new fact field: a sensor socket of a host no fluid device holds, as a column's.
     */
    @Test
    void aPollutionMonitorIsListedOnlyOverItsDataLinkAndKeepsItsChannels() throws Exception {
        var facts = corpus();
        var controller = facts.panels().iterator().next();
        var linked = facts.ports().values().stream().filter(p -> p.host() > 0).findFirst().orElseThrow();
        long host = 4321;
        // The monitor's socket in the corpus sensor's place: the same identity and cable entry, the monitor's host.
        facts.port(new DataPort(linked.id(), DataPort.Kind.SENSOR, host, linked.dimension(), linked.owner(), linked.centre(),
                linked.cell(), linked.face(), linked.u(), linked.v()));
        assertEquals(Set.of(host), new DataBus(facts.cables(), facts.ports()).hosts(controller.id(), facts::port));

        var channels = BuiltInInputs.monitor(host);
        assertEquals(List.of("toxic", "combustible", "corrosive", "particulate", "alarm_gas"), channels.stream().map(ControlInput::channel).toList());
        assertEquals(List.of(com.wormzjl.icheme.runtime.instrument.Sensor.Kind.ANALYSER, com.wormzjl.icheme.runtime.instrument.Sensor.Kind.ANALYSER,
                com.wormzjl.icheme.runtime.instrument.Sensor.Kind.ANALYSER, com.wormzjl.icheme.runtime.instrument.Sensor.Kind.ANALYSER,
                com.wormzjl.icheme.runtime.instrument.Sensor.Kind.ALARM), channels.stream().map(ControlInput::kind).toList());
        assertEquals("AT-4321 / toxic", channels.get(0).label(facts));
        assertEquals("AT-4321 / alarm gas", channels.get(4).label(facts));
        assertTrue(channels.stream().allMatch(BuiltInInputs::ofMonitor));
        assertTrue(channels.stream().noneMatch(BuiltInInputs::volumeAvailable), "an index has no volume flow");
        assertEquals(UUID.nameUUIDFromBytes("icheme:equipment-input:4321:toxic".getBytes(java.nio.charset.StandardCharsets.UTF_8)), channels.get(0).instance());

        var read = ControlFacts.load(facts.save(new CompoundTag(), null));
        assertEquals(host, read.port(linked.id()).host());
        assertEquals(channels, BuiltInInputs.monitor(read.port(linked.id()).host()), "the channels' identities survive the save");
        assertEquals(read.port(linked.id()), ControlHosts.monitorPort(read.ports().values(), linked.dimension(), linked.owner(), h -> false),
                "a monitor placed again at its block takes its socket back");
        assertNull(ControlHosts.monitorPort(read.ports().values(), linked.dimension(), linked.owner(), h -> h == host), "never a socket a fluid device holds");
        assertNull(ControlHosts.monitorPort(read.ports().values(), linked.dimension(), linked.owner().above(), h -> false), "nor another block's");

        facts.removeCable(facts.cables().iterator().next().site());
        assertTrue(new DataBus(facts.cables(), facts.ports()).hosts(controller.id(), facts::port).isEmpty(), "no cable, not listed");
        assertNotNull(facts.port(linked.id()), "the socket stays a fact");
    }

    /**
     * A loop on a power reading (control system, brief 2) answers SELECT A MEASUREMENT, as one on an alarm or a pollution
     * index: a power is read and shown, never regulated on. The measurements stay regulated; a power is in W, a POWER in the
     * program's dimensions, with the label JT.
     */
    @Test
    void aLoopOnAPowerReadingAnswersSelectAMeasurement() {
        for (var kind : List.of(Sensor.Kind.POWER, Sensor.Kind.ALARM, Sensor.Kind.ANALYSER))
            assertFalse(ControlLaw.regulated(kind), kind.name());
        for (var kind : List.of(Sensor.Kind.PRESSURE, Sensor.Kind.TEMPERATURE, Sensor.Kind.FLOW, Sensor.Kind.LEVEL, Sensor.Kind.SPEED))
            assertTrue(ControlLaw.regulated(kind), kind.name());
        assertEquals(Sensor.Unit.WATT, Sensor.primaryUnit(Sensor.Kind.POWER));
        assertEquals(com.wormzjl.icheme.science.control.Dimension.POWER, ControlTemplates.dimension(Sensor.Unit.WATT));
        assertEquals("JT-0007", new SensorId(new UUID(0, 9), 7, Sensor.Kind.POWER).label());
        assertFalse(Sensor.supports(Sensor.Kind.POWER, "pipe_top"), "never an installed sensor");
    }

    /** A monitor channel's reading (WP10): the index of its kind, or the alarm's level; 0 and unavailable while pollution is off. */
    @Test
    void aPollutionMonitorReadsItsCubesIndices() {
        var channels = BuiltInInputs.monitor(12);
        var indices = new double[] {1.2, .03, 0, .42};
        var toxic = BuiltInInputs.monitorReading(channels.get(0), indices, true, 400);
        assertEquals(1.2, toxic.value(), 0);
        assertEquals(com.wormzjl.icheme.runtime.instrument.Sensor.Unit.INDEX, toxic.unit());
        assertTrue(toxic.secondaryUnit().isEmpty());
        assertEquals(com.wormzjl.icheme.runtime.instrument.Instrument.Availability.AVAILABLE, toxic.availability());
        assertEquals(.42, BuiltInInputs.monitorReading(channels.get(3), indices, true, 400).value(), 0, "particulate on its own");
        assertEquals(2, BuiltInInputs.monitorReading(channels.get(4), indices, true, 400).value(), 0, "GAS HIGH at 1.2");
        assertEquals(1, BuiltInInputs.monitorReading(channels.get(4), new double[] {0, .1, 0, 0}, true, 400).value(), 0, "GAS at 0.1");
        assertEquals(0, BuiltInInputs.monitorReading(channels.get(4), new double[] {0, .05, 0, 0}, true, 400).value(), 0);
        var off = BuiltInInputs.monitorReading(channels.get(0), new double[4], false, 400);
        assertEquals(0, off.value(), 0);
        assertEquals(com.wormzjl.icheme.runtime.instrument.Instrument.Availability.UNAVAILABLE, off.availability());
        assertEquals("AT-0003", new SensorId(new UUID(0, 9), 3, com.wormzjl.icheme.runtime.instrument.Sensor.Kind.ANALYSER).label());
    }

    /**
     * A converter's level thresholds (W4): either tank at or over its high threshold raises LEVEL HIGH, at or under its low one
     * LEVEL LOW; each clears when the fill crosses back; a threshold of none and an unpublished vessel raise nothing.
     */
    @Test
    void aConverterThresholdRaisesAndClearsItsAlarm() {
        double none = Double.NaN;
        var t = new double[] {.8, .2, none, .1};
        assertEquals(Set.of(), Converters.alarms(Converters.Status.CONVERTING, t, .5, .5));
        assertEquals(Set.of(EquipmentAlarm.LEVEL_HIGH), Converters.alarms(Converters.Status.CONVERTING, t, .8, .5), "the process tank reaches its high threshold");
        assertEquals(Set.of(), Converters.alarms(Converters.Status.CONVERTING, t, .79, .5), "and the alarm clears below it");
        assertEquals(Set.of(EquipmentAlarm.LEVEL_LOW), Converters.alarms(Converters.Status.CONVERTING, t, .5, .1), "the Forge tank reaches its low threshold");
        assertEquals(Set.of(), Converters.alarms(Converters.Status.CONVERTING, t, .5, 1), "the Forge tank has no high threshold");
        assertEquals(Set.of(EquipmentAlarm.LEVEL_LOW, EquipmentAlarm.SOURCE_EMPTY), Converters.alarms(Converters.Status.SOURCE_EMPTY, t, .2, .5));
        assertEquals(Set.of(), Converters.alarms(Converters.Status.IDLE, t, Double.NaN, .5), "no published state raises nothing");
        assertEquals(Set.of(), Converters.alarms(Converters.Status.IDLE, new double[] {none, none, none, none}, 0, 1), "no thresholds raise nothing");
    }

    /**
     * WP8: a controller's plan moves the boiler's cycle's set, never the saved one. The plans reach the cut as
     * FluidWorldAuthority wires them (each kind's plan in force, NaN for none); the drum set is bounded by the least set (the
     * safety valve's least set plus the outlet's 0.2 bar) and the stored set; the plans leave with their holder and the saved sets act again.
     */
    @Test
    void aBoilerPlanMovesTheCyclesSetAndNeverTheSavedOne() {
        long boiler = 50;
        long[] tick = {1000};
        var plans = new ControlPlans(null, unit -> null, () -> tick[0]);
        var cut = new com.wormzjl.icheme.runtime.fluid.BoilerCut.Plans() {
            double plan(long id, ControlOutput.Kind kind) { var v = plans.setPlan(ControlOutput.of(id, kind)); return v == null ? Double.NaN : v; }
            public double pressure(long id) { return plan(id, ControlOutput.Kind.BOILER_PRESSURE); }
            public double tds(long id) { return plan(id, ControlOutput.Kind.BOILER_TDS); }
        };
        var saved = new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Boiler(20, 3.26e6, com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Heater.FUEL,
                10.2e5, 3000e-6, true);
        var spec = new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec(10, 298.15, 101325, new double[]{1}, com.wormzjl.icheme.runtime.fluid.SlurryFeed.NONE, 2.4)
                .withBoiler(saved);
        assertEquals(10.2e5, com.wormzjl.icheme.runtime.fluid.BoilerCut.drumSet(cut, boiler, spec), "no plan: the saved set");
        assertNull(com.wormzjl.icheme.runtime.fluid.BoilerCut.held(cut, boiler, spec));

        var a = new UUID(0, 1);
        plans.scanned(a, Map.of(ControlOutput.of(boiler, ControlOutput.Kind.BOILER_PRESSURE), new HandleWrite.Value(10.1e5),
                ControlOutput.of(boiler, ControlOutput.Kind.BOILER_TDS), new HandleWrite.Value(2500e-6)));
        assertEquals(Set.of(boiler), plans.commit());
        assertEquals(10.1e5, com.wormzjl.icheme.runtime.fluid.BoilerCut.drumSet(cut, boiler, spec));
        assertEquals(2500e-6, com.wormzjl.icheme.runtime.fluid.BoilerCut.tdsSet(cut, boiler, spec));
        assertEquals(new com.wormzjl.icheme.runtime.fluid.FluidView.BoilerHeld(10.1e5, 2500e-6),
                com.wormzjl.icheme.runtime.fluid.BoilerCut.held(cut, boiler, spec));
        assertEquals(saved, spec.boiler(), "the saved sets never move");

        plans.scanned(a, Map.of(ControlOutput.of(boiler, ControlOutput.Kind.BOILER_PRESSURE), new HandleWrite.Value(30e5),
                ControlOutput.of(boiler, ControlOutput.Kind.BOILER_TDS), new HandleWrite.Value(9000e-6)));
        plans.commit();
        assertEquals(10.2e5, com.wormzjl.icheme.runtime.fluid.BoilerCut.drumSet(cut, boiler, spec), "a plan never raises the set above the saved one");
        assertEquals(5000e-6, com.wormzjl.icheme.runtime.fluid.BoilerCut.tdsSet(cut, boiler, spec), 1e-18, "the target's range");
        plans.scanned(a, Map.of(ControlOutput.of(boiler, ControlOutput.Kind.BOILER_PRESSURE), new HandleWrite.Value(1e5)));
        plans.commit();
        // A plan of 1 bar takes the least set, 1.31325 bar (was a plan of 5 bar taking the delivery plus 0.2 bar, 9.2 bar).
        assertEquals(com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.MIN_RELIEF + com.wormzjl.icheme.science.fluid.network.BoilerLaws.OUTLET_LOSS,
                com.wormzjl.icheme.runtime.fluid.BoilerCut.drumSet(cut, boiler, spec), 1e-6, "the least set at the least");

        plans.retain(Set.of());
        plans.commit();
        assertEquals(10.2e5, com.wormzjl.icheme.runtime.fluid.BoilerCut.drumSet(cut, boiler, spec));
        assertEquals(3000e-6, com.wormzjl.icheme.runtime.fluid.BoilerCut.tdsSet(cut, boiler, spec));
        assertNull(com.wormzjl.icheme.runtime.fluid.BoilerCut.held(cut, boiler, spec));
    }

    /**
     * WP8: a controller's plan moves the tower's cycle's blowdown target, never the saved one: bounded to 250 to 5000 mg/kg,
     * the saved target (a saved 0: the default 550 mg/kg) again once the plan leaves with its holder.
     */
    @Test
    void aTowerPlanMovesTheCyclesTargetAndNeverTheSavedOne() {
        long tower = 60;
        var plans = new ControlPlans(null, unit -> null, () -> 1000L);
        com.wormzjl.icheme.runtime.fluid.TowerCut.Plans cut = id -> { var v = plans.setPlan(ControlOutput.of(id, ControlOutput.Kind.TOWER_TDS)); return v == null ? Double.NaN : v; };
        var natural = com.wormzjl.icheme.science.fluid.network.CoolingTower.natural(40);
        var spec = new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec(natural.basinVolume(), 298.15, 101325, new double[]{1},
                com.wormzjl.icheme.runtime.fluid.SlurryFeed.NONE, com.wormzjl.icheme.science.fluid.network.CoolingTower.BASIN_DEPTH, true).withTower(natural);
        assertEquals(550e-6, com.wormzjl.icheme.runtime.fluid.TowerCut.tdsSet(cut, tower, spec), 1e-18, "a saved 0 reads the default");
        spec = spec.withTowerTds(800e-6);
        assertEquals(800e-6, com.wormzjl.icheme.runtime.fluid.TowerCut.tdsSet(cut, tower, spec), "no plan: the saved target");
        assertNull(com.wormzjl.icheme.runtime.fluid.TowerCut.held(cut, tower));

        var a = new UUID(0, 1);
        plans.scanned(a, Map.of(ControlOutput.of(tower, ControlOutput.Kind.TOWER_TDS), new HandleWrite.Value(1500e-6)));
        assertEquals(Set.of(tower), plans.commit());
        assertEquals(1500e-6, com.wormzjl.icheme.runtime.fluid.TowerCut.tdsSet(cut, tower, spec));
        assertEquals(1500e-6, com.wormzjl.icheme.runtime.fluid.TowerCut.held(cut, tower));
        assertEquals(800e-6, spec.towerTarget(), "the saved target never moves");

        plans.scanned(a, Map.of(ControlOutput.of(tower, ControlOutput.Kind.TOWER_TDS), new HandleWrite.Value(100e-6)));
        plans.commit();
        assertEquals(250e-6, com.wormzjl.icheme.runtime.fluid.TowerCut.tdsSet(cut, tower, spec), 1e-18, "the target's range");
        plans.retain(Set.of());
        plans.commit();
        assertEquals(800e-6, com.wormzjl.icheme.runtime.fluid.TowerCut.tdsSet(cut, tower, spec));
        assertNull(com.wormzjl.icheme.runtime.fluid.TowerCut.held(cut, tower));
    }

    /**
     * W4.3: a controller's program on {@code thermowell_3} (the well the page tags TI-3: the lower zone's, though the shape lists it
     * first) holds that temperature with {@code REACTOR_QUENCH} 1, on a running reactor. The first plan is the next cycle's
     * quench; the loop brings the well to its target; the facts keep the stored set throughout, which acts again once the
     * controller lets go.
     */
    @Test
    void aThermowellLoopWorksTheQuenchValveAndNeverTheSavedSet() {
        var rig = new com.wormzjl.icheme.runtime.fluid.ReactorLoopRig();
        long reactor = rig.id();
        double stored = rig.facts().quenchSets()[0];
        var well = BuiltInInputs.reactor(reactor, reactor, rig.facts()).stream().filter(i -> i.channel().equals("thermowell_3")).findFirst().orElseThrow();
        var handle = ControlOutput.of(reactor, ControlOutput.Kind.REACTOR_QUENCH, 1);
        java.util.function.Supplier<Sensor.Reading> read = () -> BuiltInInputs.reactorReading(well, rig.page(), rig.facts(), rig.tick());
        double before = read.get().value(), target = before + 4;
        assertEquals(rig.page().wellKelvin()[2], before, 0, "the lower zone's well, last in the solve's readings");

        var plans = new ControlPlans(null, unit -> null, rig::tick);
        rig.plans((id, k) -> { var v = plans.setPlan(ControlOutput.of(id, ControlOutput.Kind.REACTOR_QUENCH, k + 1)); return v == null ? Double.NaN : v; });
        var hold = com.wormzjl.icheme.science.control.Block.Hold.Action.REVERSE;
        var kelvin = com.wormzjl.icheme.science.control.Dimension.TEMPERATURE;
        var program = new ProgramFacts(true, new com.wormzjl.icheme.science.control.Program(List.of(
                new com.wormzjl.icheme.science.control.Block.Tag("pv", well.instance(), kelvin),
                new com.wormzjl.icheme.science.control.Block.Constant("sp", kelvin, target),
                new com.wormzjl.icheme.science.control.Block.Hold("hold", 0, stored, hold, com.wormzjl.icheme.science.control.Dimension.MASS_FLOW),
                new com.wormzjl.icheme.science.control.Block.Handle("out", handle.id(), com.wormzjl.icheme.science.control.Block.Handle.Fail.HOLD, 0)),
                List.of(new com.wormzjl.icheme.science.control.Wire("pv", 0, "hold", 0), new com.wormzjl.icheme.science.control.Wire("sp", 0, "hold", 1),
                        new com.wormzjl.icheme.science.control.Wire("hold", 0, "out", 0))),
                Map.of("pv", new ProgramFacts.Place(0, 0), "sp", new ProgramFacts.Place(0, 60), "hold", new ProgramFacts.Place(60, 0), "out", new ProgramFacts.Place(120, 0)),
                Map.of("out", handle));
        var plant = new ProgramRun.Plant() {
            public boolean wired(UUID panel, long host) { return host == reactor; }
            public com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device device(long host) { return host == reactor ? rig.device() : null; }
            public long columnLoop(long host) { return 0; }
            public boolean reserved(long host) { return false; }
            public List<ControlOutput> channels(long host) { return ControlOutputs.channels(host, device(host), false, false, false, false, new ControlOutputs.Sets(null, false, false, false, false, rig.facts())); }
            public boolean coupled(long source, long host) { return true; }
            public ControlSettings.Action action(long sensorHost, long host) { return null; }
            public com.wormzjl.icheme.science.control.Scan.Regulator nativeLaw(UUID key, ControlSettings settings, ControlInput sensor, Sensor.Reading reading, ControlOutput output, long unit) {
                throw new AssertionError("the search law holds a reactor's quench");
            }
            public ProgramRun.Put inForce(ControlOutput output) { return null; }
        };
        var box = new UUID(0, 7);
        var compiled = program.compile();
        var memory = com.wormzjl.icheme.science.control.Scan.Memory.EMPTY;
        double plan = Double.NaN, reached = before;
        for (int k = 0; k < 60; k++) {
            var result = ProgramRun.run(plant, box, 1, program, compiled, Map.of(well.instance(), well), Map.of(well.instance(), read.get()), memory, 5);
            memory = result.memory();
            plans.scanned(box, result.writes());
            plans.commit();
            plan = plans.setPlan(handle);
            rig.cycles(1);
            if (k == 0) {
                assertEquals(stored / 2, plan, 0, "the search law's first output: the middle of its range");
                assertEquals(plan, rig.quench(), 1e-12, "the plan is the next cycle's quench");
            }
            assertEquals(stored, rig.facts().quenchSets()[0], 0, "the facts keep the stored set");
            reached = read.get().value();
        }
        System.out.println("REACTOR_LOOP thermowell_3 " + before + " K at " + stored + " kg/s, target " + target + ", reached " + reached + " at " + plan + " kg/s");
        assertEquals(target, reached, .5, "the loop holds the well");
        assertTrue(plan < stored, "a hotter well takes less quench");

        plans.retain(Set.of());
        plans.commit();
        assertNull(plans.setPlan(handle), "the controller let go");
        rig.cycles(20);
        assertEquals(stored, rig.quench(), .01 * stored, "the stored set acts again");
        // the well is where the same reactor stands after as many cycles with no controller (the bed ages meanwhile)
        var alone = new com.wormzjl.icheme.runtime.fluid.ReactorLoopRig();
        alone.cycles(80);
        double own = BuiltInInputs.reactorReading(well, alone.page(), alone.facts(), alone.tick()).value(), released = read.get().value();
        System.out.println("REACTOR_LOOP released " + released + " K, with no controller " + own + " K");
        assertEquals(own, released, 1, "and the well is back");
        rig.sound();
    }

    /**
     * F12 (steam batch review): a steam-service kettle registers its tube sides first and its shell, the drum, after them; its
     * binding's host (node 0, a tube side) offers the whole BOILER group read at the shell, BOIL_DRY among its alarms, and the
     * handles find the same node. A column's pumparound kettle is a member binding of the same shape.
     */
    @Test
    void aSteamServiceKettlesBindingOffersTheBoilerChannelsReadAtItsShell() {
        long tube = 70, tubeOut = 71, shell = 72;
        var dim = "minecraft:overworld";
        var records = new HashMap<Long, com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration>();
        for (long id : List.of(tube, tubeOut, shell)) {
            var kind = id == shell ? com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.RESERVOIR
                    : com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE;
            var device = com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device.builder(id, new Position(dim, (int) id, 64, 0), kind,
                    com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST, new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1, .05, .000045, 0),
                    new com.wormzjl.icheme.science.fluid.network.FlowControl.Passive()).build();
            var spec = new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec(1, 298.15, 101325, new double[]{1});
            if (id == shell) spec = spec.withBoiler(new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Boiler(20, 0,
                    com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Heater.PROCESS, 10.2e5, 3000e-6, true));
            records.put(id, new com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration(device, spec, 0));
        }
        var nodes = List.of(tube, tubeOut, shell);
        assertEquals(shell, ControlHosts.unitNode(nodes, records::get, com.wormzjl.icheme.runtime.fluid.BoilerCut::cut), "the drum behind the tube sides");
        var channels = ControlHosts.Units.of(nodes, records::get).channels(tube);
        assertEquals(BuiltInInputs.boiler(tube, shell, com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Heater.PROCESS), channels, "the whole group, on the host");
        var names = channels.stream().map(ControlInput::channel).toList();
        assertTrue(names.containsAll(List.of("drum_level", "drum_pressure", "tds", "steam_flow", "blowdown_flow", "feed_flow", "alarm_boil_dry")), names.toString());
        var dry = channels.stream().filter(c -> c.channel().equals("alarm_boil_dry")).findFirst().orElseThrow();
        assertEquals(Sensor.Kind.ALARM, dry.kind(), "a beacon lists the host's alarm channels");
        assertEquals("ALARM:BOIL_DRY", dry.role());
        assertEquals(tube, dry.host());
        assertEquals(shell, dry.source(), "read at the shell's page");
        assertTrue(ControlHosts.Units.of(List.of(tube, tubeOut), records::get).equals(ControlHosts.Units.NONE), "no boiler unit, no group");
        assertEquals(channels, ControlHosts.Units.of(List.of(shell), records::get).channels(shell).stream()
                .map(c -> ControlInput.builtIn(tube, c.source(), c.channel(), c.kind(), c.role())).toList(), "the drum's own data port offers the same group");
    }

    /** WP8: two controllers on one boiler set point give OUTPUT CONFLICT; on two different ones each holds its own. */
    @Test
    void twoHoldersOfABoilerSetPointGiveOutputConflict() {
        var set = ControlOutput.of(50, ControlOutput.Kind.BOILER_PRESSURE);
        var tds = ControlOutput.of(50, ControlOutput.Kind.BOILER_TDS);
        var a = boilerBox(new UUID(0, 1), set);
        var b = boilerBox(new UUID(0, 2), tds);
        var counts = ControlService.claimCounts(List.of(a, b), Set.of(), host -> false);
        assertEquals(1, counts.get(ControlService.Claim.of(set)));
        assertEquals(1, counts.get(ControlService.Claim.of(tds)));
        var second = boilerBox(new UUID(0, 2), set);
        assertEquals(2, ControlService.claimCounts(List.of(a, second), Set.of(), host -> false).get(ControlService.Claim.of(set)),
                "two boxes on the drum set: OUTPUT CONFLICT");
    }

    private static ControlFacts.Panel boilerBox(UUID id, ControlOutput handle) {
        var blocks = List.<com.wormzjl.icheme.science.control.Block>of(
                new com.wormzjl.icheme.science.control.Block.Constant("k", com.wormzjl.icheme.science.control.Dimension.NUMBER, 1),
                new com.wormzjl.icheme.science.control.Block.Handle("h", handle.id(), com.wormzjl.icheme.science.control.Block.Handle.Fail.HOLD, 0));
        var program = new ProgramFacts(true, new com.wormzjl.icheme.science.control.Program(blocks, List.of(new com.wormzjl.icheme.science.control.Wire("k", 0, "h", 0))),
                Map.of("k", new ProgramFacts.Place(0, 0), "h", new ProgramFacts.Place(60, 0)), Map.of("h", handle));
        var settings = new ControlSettings("", false, new UUID(0, 9), 50, Sensor.Unit.KILOGRAM_PER_SECOND, 0, ControlSettings.Action.OUTLET, null);
        return new ControlFacts.Panel(id, "minecraft:overworld", BlockPos.ZERO, false, 5, settings, program);
    }
}
