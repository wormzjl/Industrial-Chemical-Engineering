package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.world.inventory.ControlMenuCommands;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

/**
 * The alarm beacon's horn sound (owner jobs, 2026-12-04): a fact of its settings saved by name, appended (absent and an unknown name
 * read the motor siren, the default, which is never written); carried by the beacon's edit; applied by the edit queue at the cadence
 * without touching the alarm's state.
 */
class AlarmSoundTest {
    private static final AlarmSettings LEVEL_HIGH =
            new AlarmSettings("DRUM HIGH LEVEL", true, AlarmSettings.Source.INPUT, new UUID(0, 7), Sensor.Unit.HEIGHT_PERCENT, AlarmSettings.Comparison.ABOVE, 80);

    @Test
    void theSoundRoundTripsByNameAndTheDefaultIsNotWritten() {
        assertEquals(AlarmSound.MOTOR_SIREN, AlarmSound.DEFAULT);
        assertEquals(AlarmSound.DEFAULT, LEVEL_HIGH.sound(), "the seven-field settings take the default");
        assertFalse(LEVEL_HIGH.save().contains("sound"), "the default is not written: the images before the field round-trip");
        for (var s : AlarmSound.values()) {
            var settings = LEVEL_HIGH.withSound(s);
            var tag = settings.save();
            assertEquals(s != AlarmSound.DEFAULT, tag.contains("sound"), s.name());
            if (tag.contains("sound")) assertEquals(s.name(), tag.getString("sound"), "saved by name");
            assertEquals(settings, AlarmSettings.load(tag), s.name());
        }
        assertEquals("alarm_motor_siren", AlarmSound.MOTOR_SIREN.asset());
        assertEquals("din_sweep", AlarmSound.DIN_SWEEP.key());
    }

    @Test
    void anAbsentOrUnknownNameReadsTheDefaultAndAWrongTypeRefuses() {
        var absent = LEVEL_HIGH.withSound(AlarmSound.BELL).save();
        absent.remove("sound");
        assertEquals(AlarmSound.DEFAULT, AlarmSettings.load(absent).sound());
        var unknown = LEVEL_HIGH.save();
        unknown.putString("sound", "AMBULANCE");
        assertEquals(AlarmSound.DEFAULT, AlarmSettings.load(unknown).sound(), "an unknown name reads the default (saves.md)");
        assertEquals(AlarmSound.DEFAULT, AlarmSound.named("alarm_bell"), "a name is the constant's, not the asset's");
        assertEquals(AlarmSound.DEFAULT, AlarmSound.named(null));
        var typed = LEVEL_HIGH.save();
        typed.putInt("sound", 7);
        assertThrows(IllegalArgumentException.class, () -> AlarmSettings.load(typed));
    }

    @Test
    void theCorpusImageReadsItsBellAndTheOlderImageTheDefault() throws Exception {
        var bell = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-alarm-sound.snbt"))));
        assertEquals(LEVEL_HIGH.withSound(AlarmSound.BELL), bell.alarm(new UUID(0, 5)).settings());
        var before = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-alarm.snbt"))));
        assertEquals(AlarmSound.DEFAULT, before.alarm(new UUID(0, 5)).settings().sound());
    }

    @Test
    void theBeaconsEditCarriesTheSound() {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        var sent = new ControlNetwork.AlarmEdit(4, 9, new UUID(0, 5), 2, LEVEL_HIGH.withSound(AlarmSound.CRANE_BUZZER));
        ControlNetwork.AlarmEdit.CODEC.encode(buf, sent);
        var read = ControlNetwork.AlarmEdit.CODEC.decode(buf);
        assertEquals(sent, read);
        assertEquals(AlarmSound.CRANE_BUZZER, read.settings().sound());
    }

    /** A temperature on host 10, the beacon ABOVE 400 K on it. */
    private static final ControlInput OUTLET = ControlInput.builtIn(AlarmAcknowledgementTest.HOST, AlarmAcknowledgementTest.HOST, "outlet_temperature",
            Sensor.Kind.TEMPERATURE, "TEMPERATURE");
    private static final AlarmSettings HOT =
            new AlarmSettings("OUTLET HIGH", true, AlarmSettings.Source.INPUT, OUTLET.instance(), Sensor.Unit.KELVIN, AlarmSettings.Comparison.ABOVE, 400);

    private static Map<UUID, Sensor.Reading> outlet(double kelvin) {
        return Map.of(OUTLET.instance(), new Sensor.Reading(OUTLET.instance(), OUTLET.kind(), OUTLET.channel(), kelvin, 0, 0, 100, Instrument.Availability.AVAILABLE));
    }

    /**
     * The edit queue applies a screen's sound at the cadence, one revision on, answered APPLIED; an acknowledged alarm stays
     * acknowledged (a sound changes no condition); a form from no editor is answered CHANGED and applies nothing.
     */
    @Test
    void theEditQueueAppliesTheSoundAndKeepsTheAlarmState() throws Exception {
        var beacon = AlarmAcknowledgementTest.BEACON;
        var facts = AlarmAcknowledgementTest.bus(HOT);
        var alarms = new ControlAlarms(d -> null, facts, new ControlHosts(null, facts));
        var inputs = Map.of(OUTLET.instance(), OUTLET);
        alarms.run(inputs, outlet(450));
        assertEquals(AlarmLaw.Status.ACTIVE, alarms.status(beacon));
        assertTrue(alarms.acknowledge(beacon, ok -> {}));
        alarms.applyEdits(inputs);
        alarms.run(inputs, outlet(450));
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(beacon));

        long revision = facts.alarm(beacon).revision();
        var commands = new ControlMenuCommands();
        alarms.edit(commands, true, 1, beacon, revision, HOT.withSound(AlarmSound.BELL));
        assertEquals(AlarmSound.DEFAULT, facts.alarm(beacon).settings().sound(), "queued, not applied at receipt");
        alarms.applyEdits(inputs);
        assertEquals(HOT.withSound(AlarmSound.BELL), facts.alarm(beacon).settings());
        assertEquals(revision + 1, facts.alarm(beacon).revision());
        assertEquals(List.of(new ControlMenuCommands.Result(1, revision + 1, ColumnCommands.APPLIED)), commands.take());
        alarms.run(inputs, outlet(450));
        assertEquals(AlarmLaw.Status.ACKNOWLEDGED, alarms.status(beacon), "a sound-only edit keeps the alarm's state");
        assertEquals(AlarmSound.BELL, ControlFacts.load(facts.save(new CompoundTag(), null)).alarm(beacon).settings().sound(), "saved with the store");

        alarms.edit(commands, false, 2, beacon, revision + 1, HOT.withSound(AlarmSound.BEEPER));
        alarms.applyEdits(inputs);
        assertEquals(List.of(new ControlMenuCommands.Result(2, revision + 1, ColumnCommands.CHANGED)), commands.take());
        assertEquals(AlarmSound.BELL, facts.alarm(beacon).settings().sound(), "no editor: nothing applied");
    }
}
