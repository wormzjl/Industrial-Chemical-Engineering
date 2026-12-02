package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

/**
 * A switched-off loop's hand value (batch 2026-12-01-control-system, brief 15 step 2): the appended fact {@code hand} of
 * {@link ControlSettings}, its refusals, its save and load with and without it, a store without the field, the corpus image, a
 * console refused with one, Auto dropping it, and the value a captured write gives.
 */
class HandFactsTest {
    private static final String DIM = "minecraft:overworld";
    private static final UUID SENSOR = new UUID(0, 3);

    private static ControlSettings off(ControlSettings.Hand hand) {
        return new ControlSettings("FIC-0101", false, SENSOR, 20, Sensor.Unit.KILOGRAM_PER_SECOND, 42, ControlSettings.Action.OUTLET, hand);
    }

    @Test
    void aHandValueRefusesNotANumberAndInfinityButAClosedReflux() {
        assertThrows(IllegalArgumentException.class, () -> new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new ControlSettings.Hand(ControlOutput.Kind.STILL_REFLUX, Double.NEGATIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new ControlSettings.Hand(ControlOutput.Kind.STILL_FIRING, Double.POSITIVE_INFINITY));
        assertThrows(NullPointerException.class, () -> new ControlSettings.Hand(null, 1));
        assertEquals(Double.POSITIVE_INFINITY, new ControlSettings.Hand(ControlOutput.Kind.STILL_REFLUX, Double.POSITIVE_INFINITY).value());
        // A hand value needs an output; it needs no sensor.
        assertThrows(IllegalArgumentException.class, () -> new ControlSettings("", false, null, 0, Sensor.Unit.METRE, 0, ControlSettings.Action.OUTLET,
                new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 1)));
        assertEquals(1, new ControlSettings("", false, null, 20, Sensor.Unit.METRE, 0, ControlSettings.Action.OUTLET,
                new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 1)).hand().value());
    }

    @Test
    void autoHoldsNoHandValue() {
        var hand = new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42);
        var auto = new ControlSettings("FIC-0101", true, SENSOR, 20, Sensor.Unit.KILOGRAM_PER_SECOND, 42, ControlSettings.Action.OUTLET, hand);
        assertNull(auto.hand());
        assertEquals(hand, off(hand).hand());
        assertNull(off(hand).withHand(null).hand());
        assertNull(new ControlSettings("FIC-0101", false, SENSOR, 20, Sensor.Unit.KILOGRAM_PER_SECOND, 42, ControlSettings.Action.OUTLET).hand(),
                "the seven-argument form holds none");
    }

    @Test
    void settingsRoundTripWithAndWithoutAHandValue() {
        var with = off(new ControlSettings.Hand(ControlOutput.Kind.STILL_REFLUX, Double.POSITIVE_INFINITY));
        assertEquals(with, ControlSettings.load(with.save()));
        var without = off(null);
        assertFalse(without.save().contains("hand"), "absent where it holds none");
        assertEquals(without, ControlSettings.load(without.save()));
    }

    @Test
    void aDamagedHandValueIsRefused() {
        var unknown = off(new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42)).save();
        unknown.getCompound("hand").putString("kind", "VALVE_SPEED");
        assertThrows(IllegalArgumentException.class, () -> ControlSettings.load(unknown), "an unknown kind");
        var nan = off(new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42)).save();
        nan.getCompound("hand").putDouble("value", Double.NaN);
        assertThrows(IllegalArgumentException.class, () -> ControlSettings.load(nan), "a refused value");
        var extra = off(new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42)).save();
        extra.getCompound("hand").putInt("more", 1);
        assertThrows(IllegalArgumentException.class, () -> ControlSettings.load(extra), "a key too many");
        var wrong = off(null).save();
        wrong.putDouble("hand", 42);
        assertThrows(IllegalArgumentException.class, () -> ControlSettings.load(wrong), "not a compound");
    }

    @Test
    void theCorpusImageHoldsABoxAndABuiltInControllerInHand() throws Exception {
        var image = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-hand.snbt"))));
        var box = image.panel(new UUID(0, 2));
        assertEquals(new ControlSettings.Hand(ControlOutput.Kind.VALVE_VOLUME_FLOW, .004), box.settings().hand());
        var builtIn = image.panel(ControlFacts.hosted(20));
        assertEquals(new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42), builtIn.settings().hand());
        assertFalse(builtIn.settings().enabled());
        // A store written before the field: no hand value.
        var hosted = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-hosted.snbt"))));
        assertNull(hosted.panel(new UUID(0, 2)).settings().hand());
    }

    @Test
    void aConsoleHoldsNoHandValue() {
        assertThrows(IllegalArgumentException.class, () -> new ControlFacts.Panel(new UUID(0, 9), DIM, BlockPos.ZERO, true, 0,
                new ControlSettings("", false, null, 20, Sensor.Unit.METRE, 0, ControlSettings.Action.OUTLET,
                        new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 1))));
        var tag = new ControlFacts.Panel(new UUID(0, 9), DIM, BlockPos.ZERO, true, 0, ControlSettings.EMPTY).save();
        var settings = tag.getCompound("settings");
        settings.putLong("output", 20);
        var hand = new CompoundTag();
        hand.putString("kind", "VALVE_MASS_FLOW");
        hand.putDouble("value", 1);
        settings.put("hand", hand);
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.Panel.load(tag));
    }

    @Test
    void aCapturedWriteGivesTheValueTheFaceplateShows() {
        var valve = new HandleWrite.Valve(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2e5, 42, .05, SENSOR, 1));
        // The kind is the law's source, whatever handle the write was kept under.
        assertEquals(new ControlSettings.Hand(ControlOutput.Kind.VALVE_MASS_FLOW, 42),
                ControlSettings.Hand.of(ControlOutput.of(20, ControlOutput.Kind.VALVE_VOLUME_FLOW), valve));
        var pressure = new HandleWrite.Valve(new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE, 3e5, 1, .05, SENSOR, 1));
        assertEquals(new ControlSettings.Hand(ControlOutput.Kind.VALVE_PRESSURE, 3e5),
                ControlSettings.Hand.of(ControlOutput.of(20, ControlOutput.Kind.VALVE_PRESSURE), pressure));
        var open = new HandleWrite.Valve(FlowControl.ControlValve.onOff().withMassTarget(1));
        assertEquals(new ControlSettings.Hand(ControlOutput.Kind.VALVE_SWITCH, 1), ControlSettings.Hand.of(ControlOutput.of(20, ControlOutput.Kind.VALVE_SWITCH), open));
        assertEquals(new ControlSettings.Hand(ControlOutput.Kind.STILL_REFLUX, Double.POSITIVE_INFINITY),
                ControlSettings.Hand.of(ControlOutput.of(70, ControlOutput.Kind.STILL_REFLUX), new HandleWrite.Value(Double.POSITIVE_INFINITY)));
        assertEquals(new ControlSettings.Hand(ControlOutput.Kind.DIVERTER_OUTLET, 1),
                ControlSettings.Hand.of(ControlOutput.of(30, ControlOutput.Kind.DIVERTER_OUTLET), new HandleWrite.Outlet(1)));
        assertNull(ControlSettings.Hand.of(ControlOutput.of(70, ControlOutput.Kind.STILL_FIRING), new HandleWrite.Value(Double.NaN)), "refused: no hand value");
        // The faceplate reads the same rule.
        assertEquals(42, DcsView.value(new ProgramRun.Put(ControlOutput.of(20, ControlOutput.Kind.VALVE_MASS_FLOW), valve)));
    }
}
