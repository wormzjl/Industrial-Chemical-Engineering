package com.wormzjl.icheme.science.reactor;

import java.util.Arrays;

/**
 * One numbering of a trickle-bed reactor's thermowells, for its pages' tags (TI-n) and its control channels
 * ({@code thermowell_<n>}): n from 1 at the bed's top, down, by depth (a well's zone, then its depth in that zone, no deeper than
 * the zone's height). Two wells at one depth keep the shape's order between them. The bed's solve publishes its wells' readings
 * zone by zone, each zone's in the shape's order ({@code BedSolve.wells}); {@link #reading} maps a tag number to its place in
 * them, so a page and a channel read the same well. Pure: plain values, no Minecraft classes.
 */
public final class WellNumbers {
    private WellNumbers() {
    }

    /** Each well's tag number, by its place in the shape's list: from 1 at the bed's top, down. */
    public static int[] numbers(double[] zoneHeights, int[] wellZones, double[] wellDepths) {
        if (wellZones.length != wellDepths.length) throw new IllegalArgumentException("one depth a well");
        Integer[] down = order(wellZones.length);
        // A stable sort: a tie keeps the shape's order.
        Arrays.sort(down, (a, b) -> {
            int zone = Integer.compare(wellZones[a], wellZones[b]);
            return zone != 0 ? zone : Double.compare(depth(zoneHeights, wellZones[a], wellDepths[a]), depth(zoneHeights, wellZones[b], wellDepths[b]));
        });
        int[] number = new int[down.length];
        for (int i = 0; i < down.length; i++) number[down[i]] = i + 1;
        return number;
    }

    /** Each well's place in the solve's readings, by its place in the shape's list: zone by zone, each zone's in the shape's order. */
    public static int[] readings(int[] wellZones) {
        Integer[] order = order(wellZones.length);
        Arrays.sort(order, (a, b) -> Integer.compare(wellZones[a], wellZones[b]));
        int[] reading = new int[order.length];
        for (int i = 0; i < order.length; i++) reading[order[i]] = i;
        return reading;
    }

    /** The place in the solve's readings of the well tagged TI-{@code n}; -1 where no well has that number. */
    public static int reading(int n, double[] zoneHeights, int[] wellZones, double[] wellDepths) {
        int[] number = numbers(zoneHeights, wellZones, wellDepths), reading = readings(wellZones);
        for (int j = 0; j < number.length; j++) if (number[j] == n) return reading[j];
        return -1;
    }

    private static double depth(double[] zoneHeights, int zone, double depth) {
        double height = zone >= 0 && zone < zoneHeights.length ? zoneHeights[zone] : Double.POSITIVE_INFINITY;
        return Math.min(depth, height);
    }

    private static Integer[] order(int n) {
        Integer[] order = new Integer[n];
        for (int j = 0; j < n; j++) order[j] = j;
        return order;
    }
}
