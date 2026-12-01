package com.wormzjl.icheme.client.gui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Streams named by what they carry (owner, 2026-12-01: "name the streams better, like water inlet/outlet or oil
 * inlet/outlet. Try not use the directions when possible").
 */
class StreamNamesTest {
    /** Methane, water, a crude cut, kg/mol. */
    private static final List<Double> WEIGHTS = List.of(.016, .018, .189);

    /** A stream takes the name of the phase with 90 % of its mass; a stream no one phase carries, and no flow, is mixed. */
    @Test
    void aStreamIsNamedByThePhaseThatCarriesItsMass() {
        assertEquals(StreamNames.Fluid.OIL, StreamNames.fluid(new double[][]{{0, 0, 1}, {0, .5, 0}, {0, 0, 0}}, WEIGHTS), "0.189 kg of oil to 0.009 of water");
        assertEquals(StreamNames.Fluid.WATER, StreamNames.fluid(new double[][]{{0, 0, 0}, {0, 10, 0}, {0, 0, 0}}, WEIGHTS));
        assertEquals(StreamNames.Fluid.GAS, StreamNames.fluid(new double[][]{{0, 0, 0}, {0, 0, 0}, {1, 0, 0}}, WEIGHTS));
        assertEquals(StreamNames.Fluid.MIXED, StreamNames.fluid(new double[][]{{0, 0, 1}, {0, 5, 0}, {0, 0, 0}}, WEIGHTS), "0.189 kg of oil to 0.09 of water");
        assertEquals(StreamNames.Fluid.MIXED, StreamNames.fluid(new double[3][3], WEIGHTS), "no flow");
        assertEquals("stream.oil_inlet", StreamNames.key(StreamNames.Fluid.OIL, true));
        assertEquals("stream.mixed_outlet", StreamNames.key(StreamNames.Fluid.MIXED, false));
    }

    /** A face names a stream only where two share a name; every key has its English line. */
    @Test
    void aFaceNamesAStreamOnlyWhereTwoShareAName() {
        var texts = new HeatControlColumnTest.Recording();
        var names = StreamNames.names(List.of(
                new StreamNames.Stream("n/in", StreamNames.Fluid.OIL, true, "north"),
                new StreamNames.Stream("s/out", StreamNames.Fluid.WATER, false, "south"),
                new StreamNames.Stream("u/out", StreamNames.Fluid.GAS, false, "up"),
                new StreamNames.Stream("e/out", StreamNames.Fluid.WATER, false, "east")), texts);
        assertEquals(texts.get("stream.oil_inlet"), names.get("n/in"));
        assertEquals(texts.get("stream.gas_outlet"), names.get("u/out"));
        assertEquals(texts.get("stream.where", texts.get("stream.water_outlet"), "south"), names.get("s/out"));
        assertEquals(texts.get("stream.where", texts.get("stream.water_outlet"), "east"), names.get("e/out"));
        for (var fluid : StreamNames.Fluid.values()) for (boolean inlet : new boolean[]{true, false}) texts.get(StreamNames.key(fluid, inlet));
        for (var key : List.of("stream.liquid_outlet", "stream.overflow", "stream.head")) texts.get(key);
        assertEquals(Set.of(), texts.missing);
    }
}
