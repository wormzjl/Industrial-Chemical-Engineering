package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import com.wormzjl.icheme.testworld.UnitPermissives;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The programs of the column test world's controller boxes (batch 2026-12-23-test-world-hydroprocessing): each passes the refusal at Apply, on
 * the readings and the drive it names; what each writes on its drive and when its alarm sounds, a scan each 20 s.
 */
class UnitPermissivesTest {
    private static final UUID BOX = new UUID(0, 2);
    private static final long DRIVE = 7;
    private static final ControlInput LEVEL = ControlInput.builtIn(40, 40, "basin_level", Sensor.Kind.LEVEL, "LEVEL"), FLOW = ControlInput.builtIn(41, 41, "flow_rate", Sensor.Kind.FLOW, "MOVER:OUTLET"),
            SPEED = ControlInput.builtIn(41, 41, "shaft_speed", Sensor.Kind.SPEED, "SPEED"),
            TEMPERATURE = ControlInput.builtIn(42, 42, "temperature", Sensor.Kind.TEMPERATURE, "DESALTER:TEMPERATURE");

    private static final PhysicalFluidTopology.Position CELL = new PhysicalFluidTopology.Position("minecraft:overworld", 7, 64, 0);
    private static final ShaftUnit MOTOR = new ShaftUnit(DRIVE, ShaftNetwork.Kind.MOTOR, CELL, 0, List.of(new ShaftUnit.End(CELL, 1, 0, 0, true)), 0, 11e3, 2950, 2, MachineDuty.Drive.VARIABLE,
            ShaftUnit.Settings.DEFAULT, ShaftTrain.Trip.NONE, null);

    /** Every host on the box's cable; the drive alone has a handle. */
    private static final ProgramRun.Plant PLANT = new ProgramRun.Plant() {
        public boolean wired(UUID panel, long host) { return true; }
        public Device device(long host) { return null; }
        public ShaftUnit shaft(long host) { return host == DRIVE ? MOTOR : null; }
        public long columnLoop(long host) { return 0; }
        public boolean reserved(long host) { return false; }
        public List<ControlOutput> channels(long host) { return host == DRIVE ? List.of(ControlOutput.of(DRIVE, ControlOutput.Kind.DRIVE_RUN)) : List.of(); }
        public boolean coupled(long source, long host) { return true; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }
        public Scan.Regulator nativeLaw(UUID key, ControlSettings s, ControlInput sensor, Sensor.Reading reading, ControlOutput output, long unit) { throw new AssertionError("no hold here"); }
        public ProgramRun.Put inForce(ControlOutput output) { return null; }
    };

    /** At each of {@code values} of {@code input} (NaN: no reading) the drive's switch, 1 or 0 ({@code -}: none is written), then {@code !} while the alarm {@code text} sounds. */
    private static String runs(ProgramDraft draft, ControlInput input, String text, double... values) {
        return runs(draft, Map.of(), input, text, values);
    }

    /** {@link #runs(ProgramDraft, ControlInput, String, double...)} with the other readings {@code steady}. */
    private static String runs(ProgramDraft draft, Map<ControlInput, Double> steady, ControlInput input, String text, double... values) {
        var inputs = new HashMap<UUID, ControlInput>();
        inputs.put(input.instance(), input);
        steady.keySet().forEach(other -> inputs.put(other.instance(), other));
        var places = new HashMap<String, ProgramFacts.Place>();
        draft.places().forEach((id, at) -> places.put(id, new ProgramFacts.Place(at[0], at[1])));
        var facts = new ProgramFacts(true, draft.program(), places, draft.handles());
        assertNull(ProgramRun.refusal(PLANT, BOX, facts, inputs));
        var compiled = facts.compile();
        var memory = Scan.Memory.EMPTY;
        var out = new StringBuilder();
        for (double value : values) {
            boolean read = !Double.isNaN(value);
            var reading = new Sensor.Reading(input.instance(), input.kind(), input.channel(), read ? value : 0, read ? value : 0, 100, 100, read ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE);
            var readings = new HashMap<UUID, Sensor.Reading>();
            readings.put(input.instance(), reading);
            steady.forEach((other, x) -> readings.put(other.instance(), new Sensor.Reading(other.instance(), other.kind(), other.channel(), x, x, 100, 100, Instrument.Availability.AVAILABLE)));
            var result = ProgramRun.run(PLANT, BOX, 7, facts, compiled, inputs, readings, memory, 20);
            memory = result.memory();
            out.append(result.writes().isEmpty() ? "-" : ((HandleWrite.Value) result.writes().values().iterator().next()).value() != 0 ? "1" : "0");
            for (var alarm : result.alarms()) {
                assertEquals(text, alarm.text());
                out.append('!');
            }
        }
        return out.toString();
    }

    /** An empty basin at the build holds the pump and sounds nothing; one that loses its water stops the pump and sounds until it is back; no reading stops the pump. */
    @Test
    void theCirculationPumpStandsOnALowBasinAndSaysSoOnlyAfterItRan() {
        assertEquals("001110!0!11", runs(UnitPermissives.basin(LEVEL.instance(), DRIVE), LEVEL, UnitPermissives.BASIN_LOW, 0, 59, 61, 100, 51, 49, 59, 61, 100));
        assertEquals("101", runs(UnitPermissives.basin(LEVEL.instance(), DRIVE), LEVEL, UnitPermissives.BASIN_LOW, 100, Double.NaN, 100));
    }

    /**
     * An interlock whose meter loses its line stops its pump (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 27: U-300's wash pump ran on when its supply was shut, as its
     * line fell out of every network and no commit had its box scanned). On a network the box waits for that one's commits; on none it is due at every cadence, and its next scan writes the stop.
     */
    @Test
    void anInterlockWhoseMetersLineBelongsToNoNetworkIsScannedAndStopsItsPump() {
        var level = ControlInput.installed(new Sensor.Installed(new com.wormzjl.icheme.runtime.instrument.Instrument.Key(40, "level_body"), new UUID(7, 1), 1, Sensor.Kind.LEVEL));
        var draft = UnitPermissives.basin(level.instance(), DRIVE);
        var places = new HashMap<String, ProgramFacts.Place>();
        draft.places().forEach((id, at) -> places.put(id, new ProgramFacts.Place(at[0], at[1])));
        var box = new ControlFacts.Panel(BOX, "minecraft:overworld", net.minecraft.core.BlockPos.ZERO, false, 1, ControlSettings.EMPTY, new ProgramFacts(true, draft.program(), places, draft.handles()));
        for (boolean joined : new boolean[]{true, false}) {
            var plant = new ControlDue.Plant() {
                public Long owner(long device) { return joined ? 1L : null; }
                public boolean diverter(long host) { return false; }
            };
            assertEquals(joined ? List.of() : List.of(box), ControlDue.atCadence(List.of(box), java.util.Set.of(), Map.of(level.instance(), level), Map.of(BOX, "CONTROLLING"), false, plant));
        }
        assertEquals("10", runs(draft, level, UnitPermissives.BASIN_LOW, 100, Double.NaN).replace("!", ""));
    }

    /** A pump that turns without flow sounds after 120 s and until its flow is back; not in a start's 60 s, and not where it stands. */
    @Test
    void aPumpAgainstAShutLineSoundsWhileItTurns() {
        var draft = UnitPermissives.noFlow(FLOW.instance(), SPEED.instance(), 6);
        assertEquals("-------!-!--", runs(draft, Map.of(SPEED, 1500.0), FLOW, UnitPermissives.PUMP_STILL, 0, 0, 0, 0, 0, 0, 0, 5, 60, 60));
        assertEquals("--------", runs(draft, Map.of(SPEED, 1500.0), FLOW, UnitPermissives.PUMP_STILL, 0, 0, 0, 60, 0, 0, 0, 60));
        assertEquals("----------", runs(draft, Map.of(SPEED, 0.0), FLOW, UnitPermissives.PUMP_STILL, new double[10]));
    }

    /** The desalter fills cold in silence and sounds only when it cools after it was warm. */
    @Test
    void theDesalterIsColdOnlyAfterItWasWarm() {
        assertEquals("-------!-!-", runs(UnitPermissives.desalter(TEMPERATURE.instance()), TEMPERATURE, UnitPermissives.DESALTER_COLD, 298, 350, 380, 389, 391, 380, 377, 380, 389));
    }
}
