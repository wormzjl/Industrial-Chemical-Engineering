package com.wormzjl.icheme.science.tutorial.cards;

import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The recorded pores of the card {@code pore} (batch 2026-12-11-catalyst-trickle-bed), {@code pore_life.json}: the shipped
 * NiMo design's pellet over the Catalyst Shop's residue test, written offline from the bed solve and the wear laws by
 * {@code tools/tutorial-recordings/PoreLife}, held to them by {@code PoreLifeRecordingTest}. Read once; no Minecraft type.
 */
public final class PoreLifeData {
    public static final String PATH = "/assets/icheme/tutorial/recordings/pore_life.json";

    /**
     * After {@code hours} on stream: the diameters, m, of the pore's core (narrowed by coke) and of its mouth (by coke and
     * metals), and of the mouth after the shop's burn; whether the mouth is plugged, and whether a burn leaves it so.
     */
    public record Row(double hours, double core, double mouth, double burntMouth, boolean plugged, boolean spent) {
    }

    /** The fresh pore and the smallest metal carrier, m, and the rows in time, evenly spaced. */
    public record Life(double pore, double carrier, List<Row> rows) {
        /** The first plugged row's hours; NaN for none. */
        public double pluggedHours() {
            return rows.stream().filter(Row::plugged).mapToDouble(Row::hours).findFirst().orElse(Double.NaN);
        }
    }

    private static Life loaded;

    private PoreLifeData() {
    }

    public static synchronized Life load() {
        if (loaded != null) return loaded;
        try (var in = PoreLifeData.class.getResourceAsStream(PATH)) {
            var root = JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in, PATH), StandardCharsets.UTF_8)).getAsJsonObject();
            var rows = new ArrayList<Row>();
            for (var e : root.getAsJsonArray("rows")) {
                var o = e.getAsJsonObject();
                rows.add(new Row(o.get("hours").getAsDouble(), o.get("core").getAsDouble(), o.get("mouth").getAsDouble(), o.get("burnt_mouth").getAsDouble(),
                        o.get("plugged").getAsBoolean(), o.get("spent").getAsBoolean()));
            }
            loaded = new Life(root.get("pore").getAsDouble(), root.get("carrier").getAsDouble(), List.copyOf(rows));
            return loaded;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
