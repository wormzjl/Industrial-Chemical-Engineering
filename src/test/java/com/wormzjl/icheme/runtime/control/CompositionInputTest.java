package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Signal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A composition sensor's channels as control inputs (batch 2026-12-01-control-system, brief 6, section 6.6): each channel a
 * tag a program reads in {@code Dimension.FRACTION}; the simple form refuses it, as it refuses a power.
 */
class CompositionInputTest {
    private static final Sensor.Channel TOLUENE = new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.VOLUME, "Toluene");
    private static final Sensor.Channel GAS = new Sensor.Channel(Sensor.Subject.PHASE, Sensor.Phase.GAS, Sensor.Basis.MASS, "");
    private static final Sensor.Channel CUT = new Sensor.Channel(Sensor.Subject.WATER_CUT, Sensor.Phase.LIQUIDS, Sensor.Basis.VOLUME, "");
    private static final Sensor.Installed SENSOR =
            new Sensor.Installed(new Instrument.Key(9, Sensor.SAMPLE_TAP), new UUID(0x5e, 7), 2, Sensor.Kind.COMPOSITION, List.of(TOLUENE, GAS, CUT));

    /** A plant whose every host is wired. */
    private static final ProgramRun.Plant PLANT = new ProgramRun.Plant() {
        public boolean wired(UUID panel, long host) { return true; }
        public PhysicalFluidTopology.Device device(long host) { return null; }
        public long columnLoop(long host) { return 0; }
        public boolean reserved(long host) { return false; }
        public List<ControlOutput> channels(long host) { return List.of(); }
        public boolean coupled(long source, long host) { return true; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }
        public com.wormzjl.icheme.science.control.Scan.Regulator nativeLaw(UUID key, ControlSettings settings, ControlInput sensor, Sensor.Reading reading,
                                                                           ControlOutput output, long unit) { return null; }
        public ProgramRun.Put inForce(ControlOutput output) { return null; }
    };

    @Test
    void eachChannelIsItsOwnInputWithTheSensorsIdAndTheChannelInWords() {
        var inputs = ControlInput.of(SENSOR);
        assertEquals(3, inputs.size());
        var facts = new ControlFacts();
        var id = facts.identify(SENSOR);
        assertEquals("AT", id.label().substring(0, 2));
        var labels = List.of(" / TOLUENE OIL VOL", " / GAS MASS", " / WATER CUT VOL");
        var channels = List.of(TOLUENE, GAS, CUT);
        for (int i = 0; i < 3; i++) {
            var input = inputs.get(i);
            assertEquals(channels.get(i).tag(SENSOR.instance()), input.instance());
            assertEquals(9, input.host());
            assertEquals(9, input.source());
            assertEquals(Sensor.SAMPLE_TAP + "#" + channels.get(i).words(), input.channel());
            assertEquals(Sensor.Kind.COMPOSITION, input.kind());
            assertSame(SENSOR, input.physical());
            assertEquals(id.label() + labels.get(i), input.label(facts));
        }
        assertEquals(List.of(), ControlInput.of(new Sensor.Installed(SENSOR.key(), SENSOR.instance(), 2, Sensor.Kind.COMPOSITION)), "no channels, no input");
        var pressure = new Sensor.Installed(new Instrument.Key(11, "pipe_north"), new UUID(3, 3), 1, Sensor.Kind.PRESSURE);
        assertEquals(List.of(ControlInput.installed(pressure)), ControlInput.of(pressure), "every other sensor is its own input, as before");
    }

    @Test
    void aProgramReadsAChannelAsAFractionAndTheSimpleFormRefusesIt() {
        var input = ControlInput.channel(SENSOR, TOLUENE);
        var reading = new Sensor.Reading(input.instance(), Sensor.Kind.COMPOSITION, Sensor.SAMPLE_TAP, .217122, 0, 1, 100, Instrument.Availability.AVAILABLE);
        var sensors = Map.of(input.instance(), input);
        var readings = Map.of(input.instance(), reading);
        assertEquals(Dimension.FRACTION, ControlTemplates.dimension(Sensor.Unit.FRACTION));
        assertEquals(Signal.of(.217122, Dimension.FRACTION), ProgramRun.read(PLANT, new UUID(0, 2), sensors, readings, input.instance(), Dimension.FRACTION));
        assertEquals(Signal.of(.217122, Dimension.NUMBER), ProgramRun.read(PLANT, new UUID(0, 2), sensors, readings, input.instance(), Dimension.NUMBER));
        assertFalse(ProgramRun.read(PLANT, new UUID(0, 2), sensors, readings, input.instance(), Dimension.PRESSURE).good());
        var unavailable = Map.of(input.instance(), new Sensor.Reading(input.instance(), Sensor.Kind.COMPOSITION, Sensor.SAMPLE_TAP, 0, 0, 1, 100, Instrument.Availability.UNAVAILABLE));
        assertFalse(ProgramRun.read(PLANT, new UUID(0, 2), sensors, unavailable, input.instance(), Dimension.FRACTION).good());
        // The simple form regulates on no composition, as on no power (ControlLaw.regulated, the place POWER is refused).
        assertFalse(ControlLaw.regulated(Sensor.Kind.COMPOSITION));
        assertFalse(ControlLaw.regulated(Sensor.Kind.POWER));
    }
}
