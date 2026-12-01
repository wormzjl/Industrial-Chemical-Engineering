package com.wormzjl.icheme.client.gui.common;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * A stream's name by the fluid it carries and the way it goes (owner, 2026-12-01: "name the streams better, like water
 * inlet/outlet or oil inlet/outlet. Try not use the directions when possible"): Oil outlet, Water inlet, Gas outlet; a stream
 * no one phase carries is an Inlet or an Outlet. A face or a side names a stream only where two would share a name.
 * Minecraft-free.
 */
public final class StreamNames {
    /** The share of a stream's mass one phase carries for the stream to take its name. */
    static final double NAMING_SHARE = .9;

    private StreamNames() {
    }

    /** What a stream carries: the organic liquid, the aqueous liquid, the gas, or no one phase. */
    public enum Fluid { OIL, WATER, GAS, MIXED }

    /**
     * The fluid of a stream whose phases carry {@code phaseMoles} (organic, aqueous, vapour; mol/s of each component) of
     * components of {@code weights} (kg/mol): the phase with 90 % of its mass, else mixed; mixed for no flow.
     */
    public static Fluid fluid(double[][] phaseMoles, List<Double> weights) {
        double[] mass = new double[3];
        double total = 0;
        for (int p = 0; p < 3 && p < phaseMoles.length; p++) {
            for (int c = 0; c < phaseMoles[p].length && c < weights.size(); c++) mass[p] += phaseMoles[p][c] * weights.get(c);
            total += mass[p];
        }
        if (!(total > 0)) return Fluid.MIXED;
        for (int p = 0; p < 3; p++) if (mass[p] >= NAMING_SHARE * total) return Fluid.values()[p];
        return Fluid.MIXED;
    }

    /** The name's text key under {@code gui.icheme.fluid.}: {@code stream.oil_inlet} … {@code stream.mixed_outlet}. */
    public static String key(Fluid fluid, boolean inlet) {
        return "stream." + fluid.name().toLowerCase(Locale.ROOT) + (inlet ? "_inlet" : "_outlet");
    }

    /** A stream to name: its sample's key, the fluid it carries, its way, and where it joins (a face) for a shared name. */
    public record Stream(String key, Fluid fluid, boolean inlet, String where) {
    }

    /** Each stream's name by its key, a shared name with where it joins. */
    public static java.util.Map<String, String> names(List<Stream> streams, HeatControlColumn.Texts texts) {
        var names = streams.stream().map(s -> texts.get(key(s.fluid(), s.inlet()))).toList();
        var shown = distinct(names, streams.stream().map(Stream::where).toList(), texts);
        var out = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < streams.size(); i++) out.put(streams.get(i).key(), shown.get(i));
        return out;
    }

    /**
     * {@code names} with {@code where[i]} added to each name two or more share ("Oil outlet (north)"), the others as they are.
     */
    public static List<String> distinct(List<String> names, List<String> where, HeatControlColumn.Texts texts) {
        var count = new HashMap<String, Integer>();
        for (var name : names) count.merge(name, 1, Integer::sum);
        var out = new ArrayList<String>(names.size());
        for (int i = 0; i < names.size(); i++) {
            var name = names.get(i);
            out.add(count.get(name) > 1 ? texts.get("stream.where", name, where.get(i)) : name);
        }
        return List.copyOf(out);
    }
}
