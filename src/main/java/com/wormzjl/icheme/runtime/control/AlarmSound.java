package com.wormzjl.icheme.runtime.control;

import java.util.Locale;

/**
 * An alarm beacon's horn sound (owner jobs, 2026-12-04: the hi-lo {@code alarm_horn} left the game, the owner chose eight), a
 * fact of the beacon's settings ({@link AlarmSettings#sound()}), saved by name. Each plays its own loop,
 * {@code assets/icheme/sounds/<asset>.ogg} (the provenance in {@code tools/process-sounds/README.md}); its label is
 * {@code gui.icheme.alarm_beacon.sound.<key>}. No Minecraft class: the beacon's door and the render tools name it.
 */
public enum AlarmSound {
    /** A DCS console's double beep, 1.6 kHz (own synthesis). */
    BEEPER,
    /** The DIN 33404-3 evacuation sweep, 1200 to 500 Hz each second (E2S tone 9, own synthesis). */
    DIN_SWEEP,
    /** A slow whoop, 500 to 1200 Hz over 3 s then 0.5 s silent (E2S tone 3, own synthesis). */
    SLOW_WHOOP,
    /** An intermittent 1 kHz tone, 1 s on and 1 s off (E2S tone 45, own synthesis). */
    INTERMITTENT,
    /** A workshop's warning alarm (a CC0 recording). */
    WORKSHOP,
    /** A motor siren (a CC0 recording): the default. */
    MOTOR_SIREN,
    /** A crane's warning buzzer (a CC0 recording). */
    CRANE_BUZZER,
    /** An alarm bell (a CC0 recording). */
    BELL;

    /** The sound of a beacon that names none: the motor siren. */
    public static final AlarmSound DEFAULT = MOTOR_SIREN;

    /** Its lower-case name: its label's key part. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Its sound event's and its file's name, {@code alarm_<key>}. */
    public String asset() {
        return "alarm_" + key();
    }

    /** The sound saved as {@code name}: an unknown name (or null) reads as {@link #DEFAULT} (saves.md). */
    public static AlarmSound named(String name) {
        if (name != null)
            for (var s : values())
                if (s.name().equals(name)) return s;
        return DEFAULT;
    }
}
