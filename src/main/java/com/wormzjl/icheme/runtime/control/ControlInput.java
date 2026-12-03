package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.instrument.Sensor;

import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * An installed accessory or an equipment-owned channel; neither choice uses a position as identity.
 */
record ControlInput(
        UUID instance,
        long host,
        long source,
        String channel,
        Sensor.Kind kind,
        String role,
        Sensor.Installed physical) {
    record Key(long host, String mount) {}

    ControlInput {
        Objects.requireNonNull(instance);
        Objects.requireNonNull(channel);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(role);
        if (host <= 0 || source < 0 || channel.isBlank() || channel.length() > 160)
            throw new IllegalArgumentException("Invalid control input");
    }

    Key key() {
        return new Key(host, channel);
    }

    static ControlInput installed(Sensor.Installed sensor) {
        return new ControlInput(
                sensor.instance(),
                sensor.key().host(),
                sensor.key().host(),
                sensor.key().mount(),
                sensor.kind(),
                "",
                sensor);
    }

    /** The inputs installed sensor {@code sensor} offers: a composition sensor's channels (brief 6), any other sensor itself. */
    static List<ControlInput> of(Sensor.Installed sensor) {
        if (sensor.kind() != Sensor.Kind.COMPOSITION) return List.of(installed(sensor));
        return sensor.channels().stream().map(c -> channel(sensor, c)).toList();
    }

    /**
     * Channel {@code channel} of composition sensor {@code sensor} (brief 6): its own tag ({@link Sensor.Channel#tag}), read
     * in {@code Dimension.FRACTION}; host and source the sensor's host, the channel the mount and the channel's words.
     */
    static ControlInput channel(Sensor.Installed sensor, Sensor.Channel channel) {
        return new ControlInput(
                channel.tag(sensor.instance()),
                sensor.key().host(),
                sensor.key().host(),
                sensor.key().mount() + "#" + channel.words(),
                Sensor.Kind.COMPOSITION,
                "",
                sensor);
    }

    static ControlInput builtIn(
            long host, long source, String channel, Sensor.Kind kind, String role) {
        var id =
                UUID.nameUUIDFromBytes(
                        ("icheme:equipment-input:" + host + ":" + channel)
                                .getBytes(StandardCharsets.UTF_8));
        return new ControlInput(id, host, source, channel, kind, role, null);
    }

    String label(ControlFacts facts) {
        if (physical == null) return String.format(Locale.ROOT, "%s / %s", hostLabel(), channel.replace('_', ' '));
        // A composition channel (brief 6): the sensor's ID and the channel in words, AT-0003 / TOLUENE OIL VOL.
        if (kind == Sensor.Kind.COMPOSITION)
            for (var c : physical.channels())
                if (c.tag(physical.instance()).equals(instance)) return facts.sensorId(physical.instance()).label() + " / " + c.label();
        return facts.sensorId(instance).label() + " / " + kind.name();
    }

    /**
     * The Tags page's ID of this reading (brief 10): an installed sensor's ID (a composition channel its analyser's), else its
     * equipment's host label ({@link #hostLabel}).
     */
    String tagId(ControlFacts facts) {
        if (physical == null) return hostLabel();
        var id = facts.sensorId(kind == Sensor.Kind.COMPOSITION ? physical.instance() : instance);
        return id == null ? hostLabel() : id.label();
    }

    /**
     * The Tags page's name of this reading (brief 10), in words: an equipment channel's ("tube outlet temperature"), a
     * composition channel's label, else what the sensor reads ("pressure"). Sensors carry no name of their own.
     */
    String tagName() {
        if (physical == null) return channel.replace('_', ' ');
        if (kind == Sensor.Kind.COMPOSITION)
            for (var c : physical.channels()) if (c.tag(physical.instance()).equals(instance)) return c.label();
        return kind.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    /**
     * An equipment channel's host as the operator reads it: {@code EQ-0012}, or a pollution monitor's analyser tag
     * {@code AT-0012} (WP10; the number is its host, as a column's {@code COL-} and a converter's {@code FC-}).
     */
    String hostLabel() {
        return String.format(Locale.ROOT, BuiltInInputs.ofMonitor(this) ? "AT-%04d" : "EQ-%04d", host);
    }
}
