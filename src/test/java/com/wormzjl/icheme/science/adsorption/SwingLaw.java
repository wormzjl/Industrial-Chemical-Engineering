package com.wormzjl.icheme.science.adsorption;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.adsorption.SwingCycle.Feed;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The law check's fixture ({@code node tools/psa-law/law.mjs --fixture}; its format is in {@code tools/psa-law/README.md}) and the bed of a case. */
public final class SwingLaw {
    static final String FIXTURE = "psa-law.json";
    static final JsonObject LAW = read();

    private SwingLaw() {
    }

    /** Runs a new bed to its steady cycle and leaves it there: {@link SwingSteady#solve} with no equalization pressures and no checkpoint. */
    public static SwingSteady.Outcome steady(SwingCycle cycle, SwingBed bed, SwingSettings set, Feed feed) {
        return SwingSteady.solve(cycle, bed, set, feed, null, () -> {
        });
    }

    private static JsonObject read() {
        try (InputStream in = SwingLaw.class.getResourceAsStream(FIXTURE)) {
            return JsonParser.parseReader(new InputStreamReader(Objects.requireNonNull(in, FIXTURE), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    static Stream<Map.Entry<String, JsonElement>> entries(String section) {
        return LAW.getAsJsonObject(section).entrySet().stream();
    }

    static Stream<String> cases() {
        return entries("cases").map(Map.Entry::getKey);
    }

    static JsonObject aCase(String name) {
        return LAW.getAsJsonObject("cases").getAsJsonObject(name);
    }

    /** A number; null is NaN. */
    static double d(JsonObject o, String key) {
        return d(o.get(key));
    }

    private static double d(JsonElement e) {
        return e.isJsonNull() ? Double.NaN : e.getAsDouble();
    }

    static double[] array(JsonObject o, String key) {
        JsonArray a = o.getAsJsonArray(key);
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = d(a.get(i));
        return out;
    }

    static SwingSolid solid(JsonObject c) {
        var a = c.getAsJsonObject("adsorbent");
        var held = a.getAsJsonObject("gases");
        var compounds = c.getAsJsonArray("compounds");
        var gases = new SwingSolid.Gas[compounds.size()];
        for (int i = 0; i < gases.length; i++) {
            var gas = held.getAsJsonObject(compounds.get(i).getAsString());
            if (gas == null) continue;
            var rows = gas.getAsJsonArray("sites");
            double[][] sites = new double[rows.size()][];
            for (int s = 0; s < sites.length; s++) sites[s] = rows.get(s).getAsJsonArray().asList().stream().mapToDouble(JsonElement::getAsDouble).toArray();
            gases[i] = new SwingSolid.Gas(sites, d(gas, "heat"), d(gas, "ldf"));
        }
        return SwingSolid.of(d(a, "bulkDensity"), d(a, "bedVoid"), d(a, "pelletVoid"), d(a, "heatCapacity"), d(a, "pelletDiameter"), d(a, "pelletDensity"), gases);
    }

    static SwingBed bed(JsonObject c) {
        return new SwingBed(d(c, "diameter"), d(c, "height"), c.get("cells").getAsInt(), solid(c), array(c, "heatCapacity"));
    }

    /** A new bed as the law check's cases start: clean adsorbent in the light gas at the low pressure and the feed's temperature. */
    static SwingBed newBed(JsonObject c) {
        var bed = bed(c);
        double[] y = new double[bed.compounds];
        y[light(c)] = 1;
        bed.fill(y, settings(c).low(), feed(c).kelvin());
        return bed;
    }

    static int light(JsonObject c) {
        return c.getAsJsonArray("compounds").asList().indexOf(c.get("light"));
    }

    static Feed feed(JsonObject c) {
        var f = c.getAsJsonObject("feed");
        return new Feed(d(f, "flow"), array(f, "shares"), d(f, "kelvin"));
    }

    static SwingSettings settings(JsonObject c) {
        var s = c.getAsJsonObject("set");
        return new SwingSettings(s.get("beds").getAsInt(), s.get("equalizations").getAsInt(), d(s, "adsorption"), d(s, "purge"), d(s, "high"), d(s, "low"));
    }

    /** Each number within {@code relative} of itself and {@code floor} of its array's largest. NaN meets NaN only. */
    static void near(double[] expected, double[] actual, double relative, double floor, String what) {
        near(expected, actual, relative, floor, 0, what);
    }

    /** As above, and {@code least} in the numbers' own unit. */
    static void near(double[] expected, double[] actual, double relative, double floor, double least, String what) {
        assertEquals(expected.length, actual.length, what);
        double largest = 0;
        for (double x : expected) largest = Math.max(largest, Math.abs(x));
        for (int i = 0; i < expected.length; i++) {
            if (Double.isNaN(expected[i])) assertTrue(Double.isNaN(actual[i]), what + " " + i + ": " + actual[i]);
            else assertEquals(expected[i], actual[i], relative * Math.abs(expected[i]) + floor * largest + least, what + " " + i);
        }
    }

    static void near(double expected, double actual, double relative, String what) {
        near(new double[]{expected}, new double[]{actual}, relative, 0, what);
    }
}
