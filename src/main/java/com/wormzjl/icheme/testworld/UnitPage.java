package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.runtime.control.ControlFacts;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Where a unit's pieces stand on its Control station's Flowsheet, in design px (batch 2026-12-31-reaction-world-dcs-layout): its equipment by the tags, its valves, its tees and the open ends of its lines by
 * their names. The unit's process flow diagram in the reading order of its process simulator's sheet ({@link UnitSheet}), drawn wider: a station shows the valves, the instruments and the lines to the other
 * units too. Every piece the station shows has a place, so none falls back on where its blocks stand.
 */
public record UnitPage(Map<String, ControlFacts.Place> places) {
    private static final String VALVE = "valve ", TEE = "tee ", END = "end ";
    private static final Pattern TAG = Pattern.compile("[a-z]-\\d+");

    public UnitPage {
        places = Collections.unmodifiableMap(new LinkedHashMap<>(places));
    }

    /** The names valve {@code name}, the tee where the line {@code line} begins or ends on another and the open end of the stream {@code stream} have here. */
    static String valve(String name) {
        return VALVE + name;
    }

    static String tee(String line) {
        return TEE + line;
    }

    static String end(String stream) {
        return END + stream;
    }

    /** The name of the first tee of the line {@code line}, which runs from one line to another. */
    static String off(String line) {
        return line + " off";
    }

    /** The cooling water into ({@code in}) or out of the condenser of the column {@code column}. */
    static String water(String column, boolean in) {
        return column + (in ? WATER_IN : WATER_OUT);
    }

    private static final String WATER_IN = " cooling water", WATER_OUT = " cooling water return";

    /** What the page writes on the open end of {@code stream}: a sentence's letters, a unit's tag as it is. */
    static String label(String stream) {
        for (var water : List.of(WATER_IN, WATER_OUT)) if (stream.endsWith(water)) return label(water.strip());
        var small = TAG.matcher(stream.toLowerCase(Locale.ROOT)).replaceAll(tag -> tag.group().toUpperCase(Locale.ROOT));
        return Character.toUpperCase(small.charAt(0)) + small.substring(1);
    }

    /** The places of the tiles of {@code keys}, the page's names with the keys their pieces are saved under ({@link HydroUnitRig#pageKeys}). */
    Map<String, ControlFacts.Place> tiles(Map<String, String> keys) {
        var out = new LinkedHashMap<String, ControlFacts.Place>();
        keys.forEach((name, key) -> {
            if (!name.startsWith(END) && places.containsKey(name)) out.put(key, places.get(name));
        });
        return out;
    }

    /** The name and the place of each open end of {@code keys}, by its key. */
    static Map<String, ControlFacts.StreamStyle> ends(Map<String, String> keys, @Nullable UnitPage page) {
        var out = new LinkedHashMap<String, ControlFacts.StreamStyle>();
        keys.forEach((name, key) -> {
            if (!name.startsWith(END)) return;
            var at = page == null ? null : page.places.get(name);
            out.put(key, new ControlFacts.StreamStyle(label(name.substring(END.length())), at == null ? List.of() : List.of(at)));
        });
        return out;
    }
}
