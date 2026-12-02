package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Scan;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

/**
 * One acknowledged state an alarm at the cadence (batch 2026-12-01-control-system, brief 15, section 7.5), on one bus: host 10's
 * equipment alarm channels, a box with a program (PDIC-101), a beacon on Any alarm and a console. The example of section 3.2
 * step by step; a gas alarm rising past its acknowledged level; an alarm channel's beacon; a program's Alarm block on a station's
 * list and on the beacon's lamp, cleared when its box stops raising it.
 */
class AlarmAcknowledgementTest {
    private static final String WORLD = "minecraft:overworld";
    private static final UUID BOX = new UUID(0, 2), BEACON = new UUID(0, 5), CONSOLE = new UUID(0, 6);
    private static final long HOST = 10;
    private static final ControlInput NO_FUEL = ControlInput.builtIn(HOST, HOST, "alarm_no_fuel", Sensor.Kind.ALARM, "ALARM:NO_FUEL");
    private static final ControlInput NO_POWER = ControlInput.builtIn(HOST, HOST, "alarm_no_power", Sensor.Kind.ALARM, "ALARM:NO_POWER");
    private static final ControlInput GAS = ControlInput.builtIn(HOST, 0, "alarm_gas", Sensor.Kind.ALARM, BuiltInInputs.GAS_ALARM);

    /** The program image (host 10's sensor socket and the box on one cable) with a beacon's socket and a console's on it. */
    private static ControlFacts bus(AlarmSettings beacon) throws Exception {
        var tag = TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-program.snbt")));
        var cables = tag.getList("cables", 10);
        var ports = tag.getList("ports", 10);
        socket(cables.getCompound(0), ports, BEACON, "ALARM", new BlockPos(1, 0, 1));
        socket(cables.getCompound(1), ports, CONSOLE, "DCS", new BlockPos(2, 0, 1));
        tag.getList("panels", 10).add(new ControlFacts.Panel(CONSOLE, WORLD, new BlockPos(2, 0, 1), true, 0, ControlSettings.EMPTY).save());
        tag.getList("alarms", 10).add(new ControlFacts.Alarm(BEACON, WORLD, new BlockPos(1, 0, 1), 0, beacon).save());
        return ControlFacts.load(tag);
    }

    /** A socket {@code id} on cable {@code cable}'s south face, its block {@code owner}. */
    private static void socket(CompoundTag cable, ListTag ports, UUID id, String kind, BlockPos owner) {
        cable.putInt("joints", cable.getInt("joints") | 1 << 3);
        var end = new CompoundTag();
        end.putString("face", "SOUTH");
        end.put("port", NbtUtils.createUUID(id));
        cable.getList("endpoints", 10).add(end);
        var port = ports.getCompound(0).copy();
        port.put("id", NbtUtils.createUUID(id));
        port.putString("kind", kind);
        port.putLong("host", 0);
        port.putLong("owner", owner.asLong());
        port.putLong("cell", cable.getLong("cell"));
        port.putString("face", "SOUTH");
        port.putDouble("x", owner.getX() + .5);
        port.putDouble("z", owner.getZ() + .09);
        ports.add(port);
    }

    private static final AlarmSettings ANY = new AlarmSettings("", true, AlarmSettings.Source.ANY_ALARM, null, Sensor.Unit.METRE,
            AlarmSettings.Comparison.ABOVE, 0);

    private static Sensor.Reading reading(ControlInput input, double value) {
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), value, 0, 0, 100, Instrument.Availability.AVAILABLE);
    }

    private static Map<UUID, Sensor.Reading> read(double fuel, double power) {
        return Map.of(NO_FUEL.instance(), reading(NO_FUEL, fuel), NO_POWER.instance(), reading(NO_POWER, power));
    }

    private static final Map<UUID, ControlInput> INPUTS = Map.of(NO_FUEL.instance(), NO_FUEL, NO_POWER.instance(), NO_POWER, GAS.instance(), GAS);

    /**
     * Section 3.2: NO FUEL rises, the lamp is ACTIVE; a hand acknowledges, ACKNOWLEDGED; NO POWER rises too, ACTIVE again (before
     * brief 15: it stayed ACKNOWLEDGED, the beacon kept one flag for "any alarm raised"); a console acknowledges NO POWER,
     * ACKNOWLEDGED; both clear, CLEAR.
     */
    @Test
    void theExampleOfTheBriefStepByStep() throws Exception {
        var facts = bus(ANY);
        var hosts = new ControlHosts(null, facts);
        assertTrue(hosts.visibleHosts(BEACON).contains(HOST) && hosts.busHosts(CONSOLE).contains(HOST), "one bus");
        var alarms = new ControlAlarms(d -> null, facts, hosts);
        alarms.run(INPUTS, read(1, 0));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(BEACON));
        var outcomes = new ArrayList<Boolean>();
        assertTrue(alarms.acknowledge(BEACON, outcomes::add));
        alarms.applyEdits(INPUTS);
        alarms.run(INPUTS, read(1, 0));
        assertEquals(List.of(true), outcomes);
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(BEACON));
        alarms.run(INPUTS, read(1, 1));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(BEACON), "the second alarm announces itself");
        // The console lists both, NO FUEL acknowledged; it acknowledges NO POWER.
        var listed = alarms.raised(hosts.busHosts(CONSOLE), p -> false, INPUTS, read(1, 1));
        assertEquals(List.of("EQ-0010 NO_FUEL true", "EQ-0010 NO_POWER false"),
                listed.stream().map(r -> r.label() + " " + r.words() + " " + alarms.acknowledged(r)).toList());
        assertEquals(1, alarms.acknowledgeListed(facts.panel(CONSOLE), NO_POWER.instance()));
        alarms.run(INPUTS, read(1, 1));
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(BEACON));
        alarms.run(INPUTS, read(0, 0));
        assertEquals(AlarmLaw.Status.CLEAR, alarms.status(BEACON));
        // A new rise after the clear announces itself again.
        alarms.run(INPUTS, read(1, 0));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(BEACON));
        assertEquals(0, alarms.acknowledgeListed(facts.panel(CONSOLE), NO_POWER.instance()), "NO POWER is clear: nothing to acknowledge");
    }

    /** The console's Acknowledge packet (step 6) carries one alarm or none (every alarm the console lists). */
    @Test
    void theAcknowledgePacketRoundTrips() {
        for (var sent : List.of(new com.wormzjl.icheme.network.ControlNetwork.AlarmAcknowledge(3, 41, Optional.of(NO_POWER.instance())),
                new com.wormzjl.icheme.network.ControlNetwork.AlarmAcknowledge(3, 42, Optional.empty()))) {
            var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), net.minecraft.core.RegistryAccess.EMPTY);
            com.wormzjl.icheme.network.ControlNetwork.AlarmAcknowledge.CODEC.encode(buf, sent);
            assertEquals(sent, com.wormzjl.icheme.network.ControlNetwork.AlarmAcknowledge.CODEC.decode(buf));
        }
    }

    /** A pollution monitor's gas alarm acknowledged at 1 that rises to GAS HIGH (2) is ACTIVE again; back at 1, acknowledged. */
    @Test
    void aGasAlarmRisingPastItsAcknowledgedLevelAnnouncesItselfAgain() throws Exception {
        var facts = bus(new AlarmSettings("", true, AlarmSettings.Source.INPUT, GAS.instance(), Sensor.Unit.METRE, AlarmSettings.Comparison.ABOVE, 0));
        var alarms = new ControlAlarms(d -> null, facts, new ControlHosts(null, facts));
        var outcomes = new ArrayList<Boolean>();
        alarms.run(INPUTS, Map.of(GAS.instance(), reading(GAS, 1)));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(BEACON));
        alarms.acknowledge(BEACON, outcomes::add);
        alarms.applyEdits(INPUTS);
        alarms.run(INPUTS, Map.of(GAS.instance(), reading(GAS, 1)));
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(BEACON));
        alarms.run(INPUTS, Map.of(GAS.instance(), reading(GAS, 2)));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(BEACON), "GAS HIGH is not acknowledged");
        alarms.run(INPUTS, Map.of(GAS.instance(), reading(GAS, 1)));
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(BEACON), "back at the level acknowledged");
        // The console lists it as GAS HIGH at 2.
        var high = alarms.raised(null, p -> false, INPUTS, Map.of(GAS.instance(), reading(GAS, 2)));
        assertEquals(List.of("GAS_HIGH 2"), high.stream().map(r -> r.words() + " " + r.level()).toList());
    }

    /** An alarm acknowledged at the console and then not read for a cadence (no screen, no beacon) stays acknowledged. */
    @Test
    void anAlarmNotReadStaysAcknowledged() throws Exception {
        var facts = bus(ANY);
        var hosts = new ControlHosts(null, facts);
        var alarms = new ControlAlarms(d -> null, facts, hosts);
        alarms.run(INPUTS, read(1, 0));
        assertEquals(1, alarms.acknowledgeListed(facts.panel(CONSOLE), null));
        alarms.run(INPUTS, Map.of());
        alarms.run(INPUTS, read(1, 0));
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(BEACON));
        // Its input gone: forgotten, and announced again when it comes back.
        alarms.run(Map.of(), Map.of());
        alarms.run(INPUTS, read(1, 0));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(BEACON));
    }

    /**
     * A program's Alarm block raised (PDIC-101's): on a station's list with its priority and text, on the beacon's lamp (ACTIVE),
     * acknowledged at the console; gone, and the beacon CLEAR, when its box stops raising it (switched off: ControlLaw drops
     * what a box that does not run raised).
     */
    @Test
    void aProgramAlarmReachesTheListAndTheLampAndClearsWithItsBox() throws Exception {
        var facts = bus(ANY);
        var hosts = new ControlHosts(null, facts);
        var raised = new HashMap<UUID, List<Scan.Raised>>();
        var alarms = new ControlAlarms(d -> null, facts, hosts, id -> raised.getOrDefault(id, List.of()),
                p -> p.settings().name());
        raised.put(BOX, List.of(new Scan.Raised("hi", 1, "DIFFERENTIAL PRESSURE HIGH")));
        alarms.run(INPUTS, read(0, 0));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(BEACON));
        assertTrue(hosts.reaches(CONSOLE, BOX));
        var listed = alarms.raised(hosts.busHosts(CONSOLE), p -> hosts.reaches(CONSOLE, p), INPUTS, read(0, 0));
        assertEquals(1, listed.size());
        var alarm = listed.getFirst();
        assertEquals(AlarmBook.programAlarm(BOX, "hi"), alarm.id());
        assertEquals(List.of("PDIC-101", "DIFFERENTIAL PRESSURE HIGH", 1, BOX), List.of(alarm.label(), alarm.words(), alarm.priority(), alarm.panel()));
        assertTrue(alarm.program());
        assertEquals(1, alarms.acknowledgeListed(facts.panel(CONSOLE), alarm.id()));
        alarms.run(INPUTS, read(0, 0));
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(BEACON));
        // The box stops: nothing raised, the beacon clear, and a new rise announces itself.
        raised.clear();
        alarms.run(INPUTS, read(0, 0));
        assertEquals(AlarmLaw.Status.CLEAR, alarms.status(BEACON));
        raised.put(BOX, List.of(new Scan.Raised("hi", 1, "DIFFERENTIAL PRESSURE HIGH")));
        alarms.run(INPUTS, read(0, 0));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(BEACON));
        // A station that does not reach the box does not list it.
        assertTrue(alarms.raised(Set.of(), p -> false, INPUTS, read(0, 0)).isEmpty());
    }

    /**
     * A program held at OUTPUT CONFLICT or INVALID SETTINGS does not scan: its last scan's alarms stand while it is held, as its
     * last setpoint does; once the box stops running they go.
     */
    @Test
    void aHeldProgramKeepsItsLastScansAlarms() throws Exception {
        var box = bus(ANY).panel(BOX);
        var law = new ControlLaw(null, null, new ControlPlans(null));
        var last = List.of(new Scan.Raised("hi", 1, "DIFFERENTIAL PRESSURE HIGH"));
        law.keepRaised(BOX, last);
        for (var status : List.of(ProgramRun.OUTPUT_CONFLICT, ProgramRun.INVALID_SETTINGS)) {
            law.hold(box, status);
            assertEquals(last, law.raised(BOX), status + ": the last scan's alarm stands");
        }
        law.retainRaised(Set.of());
        assertTrue(law.raised(BOX).isEmpty(), "a box that does not run raises nothing");
    }
}
