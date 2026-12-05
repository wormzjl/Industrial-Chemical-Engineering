package com.wormzjl.icheme.science.tutorial.guide;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.tutorial.equipment.EquipmentInfo;
import com.wormzjl.icheme.science.tutorial.films.Films;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads the help tours, {@code assets/icheme/tutorial/tours.json}: page name to {@code {"film": name?, "stops": [{"anchor":
 * key, "wait": bool?}], "show": target?}}. Each target names a guide step or a reference page. An unknown destination
 * or a tour of more than {@link Tour#MAX_STOPS} stops is refused.
 */
public final class TourFile {
    public static final String PATH = "/assets/icheme/tutorial/tours.json";

    private TourFile() {
    }

    /** The tours on the class path, by page, their steps to show checked against the guide on the class path. */
    public static Map<String, Tour> load() {
        return load(GuideFile.load());
    }

    /** The tours on the class path, by page, their steps to show checked against {@code guide} (the client's, read once). */
    public static Map<String, Tour> load(Guide guide) {
        try (InputStream in = TourFile.class.getResourceAsStream(PATH)) {
            if (in == null) throw new IllegalStateException("No " + PATH);
            return read(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject(), Films::has, step -> guide.step(step) != null);
        } catch (IOException e) {
            throw new IllegalStateException("Unreadable " + PATH, e);
        }
    }

    public static Map<String, Tour> read(JsonObject json) {
        var guide = GuideFile.load();
        return read(json, Films::has, step -> guide.step(step) != null);
    }

    /** The tours in {@code json}, their films and steps to show checked by name (code review finding 5: no film is built). */
    public static Map<String, Tour> read(JsonObject json, java.util.function.Predicate<String> films, java.util.function.Predicate<String> steps) {
        var tours = new LinkedHashMap<String, Tour>();
        for (var e : json.entrySet()) {
            var t = GuideFile.object(e.getValue(), "tour " + e.getKey());
            GuideFile.only(t, "tour " + e.getKey(), "film", "stops", "show");
            String film = t.has("film") ? t.get("film").getAsString() : null;
            if (film != null && !films.test(film)) throw new IllegalArgumentException("Unknown film: " + film);
            String show = t.has("show") ? t.get("show").getAsString() : null;
            if (show != null && show.startsWith(Tour.PAGE_TARGET)) {
                // PageFile requires an entry for every equipment kind and admits its declared special item pages.
                String id = show.substring(Tour.PAGE_TARGET.length());
                if (EquipmentInfo.kindOf(id) == null && !PageFile.ITEMS.contains(id))
                    throw new IllegalArgumentException("Unknown reference page to show: " + id);
            } else if (show != null && !steps.test(show)) {
                throw new IllegalArgumentException("Unknown step to show: " + show);
            }
            var stops = new ArrayList<Tour.Stop>();
            for (var element : t.getAsJsonArray("stops")) {
                var s = GuideFile.object(element, "stop of " + e.getKey());
                GuideFile.only(s, "stop of " + e.getKey(), "anchor", "wait");
                stops.add(new Tour.Stop(s.get("anchor").getAsString(), s.has("wait") && s.get("wait").getAsBoolean()));
            }
            tours.put(e.getKey(), new Tour(e.getKey(), stops, film, show));
        }
        return java.util.Collections.unmodifiableMap(tours);
    }
}
