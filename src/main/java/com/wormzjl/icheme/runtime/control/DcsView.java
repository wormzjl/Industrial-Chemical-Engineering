package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Program;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.*;

/**
 * A DCS console's pages (batch 2026-12-01-control-system, brief 10): its tabs, a controller's faceplate data ({@code face}) and
 * the Tags page's list, filtered and paged on the server from the publication's cached tags. Display data: a console runs
 * nothing, and every change on it is the queued edit of the controller that owns the value.
 */
public final class DcsView {
    private DcsView() {}

    /** Tags a page of the Tags table. */
    public static final int TAG_PAGE = 64;
    /** The find text's bound, characters. */
    public static final int FIND_LIMIT = 32;

    /** A plain pipe meter shows throughput magnitude. Equipment and valve channels have a directional reference. */
    static Map<UUID, Sensor.Reading> displayReadings(Map<UUID, ControlInput> inputs, Map<UUID, Sensor.Reading> readings) {
        var display = readings;
        for (var reading : readings.values()) {
            if (reading.kind() != Sensor.Kind.FLOW || !reading.mount().startsWith("pipe_")) continue;
            var input = inputs.get(reading.instance());
            if (input == null || input.physical() == null
                    || (Double.compare(reading.value(), 0.0) >= 0 && Double.compare(reading.secondary(), 0.0) >= 0)) continue;
            if (display == readings) display = new HashMap<>(readings);
            display.put(reading.instance(), new Sensor.Reading(reading.instance(), reading.kind(), reading.mount(),
                    Math.abs(reading.value()), Math.abs(reading.secondary()), reading.span(), reading.tick(), reading.availability()));
        }
        return display;
    }

    /**
     * A console's tabs, in order; Flowsheet first. Pages not built (Handles, Power) have no tab. {@code WALL} is no console tab:
     * it marks a display wall's source menu in the menu's opening data ({@link DcsDisplay#WALL_SETTINGS}).
     */
    public enum Tab {
        /** The plant sheet (brief 13): the page a console opens on. */
        FLOWSHEET, TAGS, TRENDS, WALL;

        public static Tab of(int ordinal) {
            var all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : FLOWSHEET;
        }
    }

    /**
     * The Trends page's spans (brief 11): how many points it plots and how many samples of a cadence each point averages. 5
     * minutes: 60 points of 1 sample; 30 minutes: 180 of 2; 2 hours: 240 of 6, the whole ring of {@link TrendStore#SAMPLES}.
     */
    public enum Span {
        FIVE_MINUTES(60, 1), THIRTY_MINUTES(180, 2), TWO_HOURS(240, 6);

        public final int points, per;

        Span(int points, int per) {
            this.points = points;
            this.per = per;
        }

        /** The span in seconds of play: its samples times a cadence of {@code ControlService.CADENCE} online ticks. */
        public int seconds() {
            return (int) Math.round(com.wormzjl.icheme.science.fluid.SimulationTime.playSeconds(points * per * ControlService.CADENCE));
        }

        /** The span of ordinal {@code ordinal}; anything else reads as 5 minutes. */
        public static Span of(int ordinal) {
            var all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : FIVE_MINUTES;
        }
    }

    /** The Tags page's kind keys, in order: each key's sensor kinds. */
    public enum TagKind {
        ALL, PRESSURE, TEMPERATURE, FLOW, LEVEL, SPEED, ANALYSIS, POWER, STATE;

        public static TagKind of(int ordinal) {
            var all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : ALL;
        }

        /** Whether a reading of kind {@code kind} is listed under this key; Analysis covers the analysers and composition sensors. */
        public boolean matches(Sensor.Kind kind) {
            return switch (this) {
                case ALL -> true;
                case PRESSURE -> kind == Sensor.Kind.PRESSURE;
                case TEMPERATURE -> kind == Sensor.Kind.TEMPERATURE;
                case FLOW -> kind == Sensor.Kind.FLOW;
                case LEVEL -> kind == Sensor.Kind.LEVEL;
                case SPEED -> kind == Sensor.Kind.SPEED;
                case ANALYSIS -> kind == Sensor.Kind.ANALYSER || kind == Sensor.Kind.COMPOSITION;
                case POWER -> kind == Sensor.Kind.POWER;
                case STATE -> kind == Sensor.Kind.ALARM;
            };
        }
    }

    /** {@code find} cut to its bound, trimmed. */
    public static String find(String find) {
        if (find == null) return "";
        var t = find.strip();
        return t.length() > FIND_LIMIT ? t.substring(0, FIND_LIMIT) : t;
    }

    /** Whether tag {@code tag} of the cached list shows under kind {@code kind} and find text {@code find} (in its ID, its name or its host's label, without case). */
    public static boolean shows(CompoundTag tag, TagKind kind, String find) {
        Sensor.Kind sensor;
        try {
            sensor = Sensor.Kind.valueOf(tag.getString("kind"));
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (!kind.matches(sensor)) return false;
        var f = find(find).toLowerCase(Locale.ROOT);
        if (f.isEmpty()) return true;
        for (var key : List.of("id", "name", "on"))
            if (tag.getString(key).toLowerCase(Locale.ROOT).contains(f)) return true;
        return false;
    }

    /**
     * The Tags page a menu shows: of {@code all} (the cached list, sorted by ID), those that show under {@code kind} and
     * {@code find}, page {@code requested} of {@link #TAG_PAGE} (clamped). Writes {@code tags}, {@code tagPage}, {@code tagPages},
     * {@code tagCount} (shown), {@code tagTotal} (all), {@code tagSilent} (all without a signal), {@code tagKind} and
     * {@code tagFind} (what it was built for) into {@code view}.
     */
    public static void page(CompoundTag view, ListTag all, TagKind kind, String find, int requested) {
        var shown = new ListTag();
        int silent = 0;
        for (var t : all) {
            var tag = (CompoundTag) t;
            if (!signal(tag)) silent++;
            if (shows(tag, kind, find)) shown.add(tag);
        }
        int pages = ControlPublication.pageCount(shown, TAG_PAGE);
        int page = Math.clamp(requested, 0, pages - 1);
        view.put("tags", ControlPublication.page(shown, page, TAG_PAGE, null));
        view.putInt("tagPage", page);
        view.putInt("tagPages", pages);
        view.putInt("tagCount", shown.size());
        view.putInt("tagTotal", all.size());
        view.putInt("tagSilent", silent);
        view.putInt("tagKind", kind.ordinal());
        view.putString("tagFind", find(find));
    }

    /**
     * Who reads each tag (the Tags page's Read by): every panel whose settings' sensor is the tag, or whose program has a Tag
     * block on it, by name ({@code names}), in name order, once each.
     */
    public static Map<UUID, List<String>> readBy(Collection<ControlFacts.Panel> panels, java.util.function.Function<ControlFacts.Panel, String> names) {
        var out = new HashMap<UUID, TreeSet<String>>();
        for (var p : panels) {
            if (p.dcs()) continue;
            var name = names.apply(p);
            if (p.settings().sensor() != null) out.computeIfAbsent(p.settings().sensor(), k -> new TreeSet<>()).add(name);
            var program = p.program();
            if (program != null)
                for (var b : program.program().blocks())
                    if (b instanceof Block.Tag tag && tag.tag() != null) out.computeIfAbsent(tag.tag(), k -> new TreeSet<>()).add(name);
        }
        var result = new HashMap<UUID, List<String>>();
        out.forEach((k, v) -> result.put(k, List.copyOf(v)));
        return result;
    }

    /**
     * A loop's faceplate data: {@code reads} (the input tag of its settings' sensor as the row lists it: value, secondary,
     * label, unit, secondUnit, quality), absent with no reading; {@code output} ({@code value}, {@code dimension}, {@code kind}) of the
     * write in force on the handle its settings resolve to, absent where none is in force.
     */
    public static CompoundTag loopFace(CompoundTag sensorInput, ProgramRun.Put inForce) {
        var face = new CompoundTag();
        if (sensorInput != null && sensorInput.contains("value", Tag.TAG_DOUBLE)) {
            var reads = new CompoundTag();
            for (var key : List.of("value", "secondary"))
                if (sensorInput.contains(key, Tag.TAG_DOUBLE)) reads.putDouble(key, sensorInput.getDouble(key));
            for (var key : List.of("label", "unit", "secondUnit", "quality"))
                if (sensorInput.contains(key, Tag.TAG_STRING)) reads.putString(key, sensorInput.getString(key));
            face.put("reads", reads);
        }
        if (inForce != null) {
            double value = value(inForce);
            if (Double.isFinite(value)) {
                var output = new CompoundTag();
                output.putDouble("value", value);
                output.putString("dimension", inForce.key().dimension().name());
                output.putString("kind", inForce.key().kind().name());
                face.put("output", output);
            }
        }
        return face;
    }

    /**
     * A program's faceplate data: its first Entry block's {@code entry} ({@code name}, {@code value}, {@code dimension}) and its
     * first Push block's {@code push} ({@code id}); each absent where the program has none. No program, reading or value list.
     */
    public static CompoundTag programFace(Program program) {
        var face = new CompoundTag();
        if (program == null) return face;
        for (var b : program.blocks())
            if (b instanceof Block.Entry entry) {
                var e = new CompoundTag();
                e.putString("name", entry.id());
                e.putDouble("value", entry.value());
                e.putString("dimension", entry.dimension().name());
                face.put("entry", e);
                break;
            }
        for (var b : program.blocks())
            if (b instanceof Block.Push push) {
                var p = new CompoundTag();
                p.putString("id", push.id());
                face.put("push", p);
                break;
            }
        return face;
    }

    /** The number a write in force stands at, in its handle's unit (SI): a valve's target by its kind, a value, an outlet, a feed rate. */
    static double value(ProgramRun.Put put) {
        return ControlSettings.Hand.value(put.key().kind(), put.write());
    }

    /** Whether a cached tag has a signal: a reading whose instrument is not unavailable. */
    public static boolean signal(CompoundTag tag) {
        return tag.contains("value", Tag.TAG_DOUBLE) && !tag.getString("quality").equals("UNAVAILABLE");
    }

    /**
     * The points a span plots of history {@code history} (oldest first): {@code span.points} points, oldest first, the last
     * ending at the newest sample; each the mean of its {@code span.per} samples that have a signal, {@code NaN} where none has
     * (a gap, and before the history began).
     */
    public static float[] points(float[] history, Span span) {
        var out = new float[span.points];
        int end = history.length;
        for (int j = span.points - 1; j >= 0; j--) {
            double sum = 0;
            int n = 0;
            for (int k = 0; k < span.per; k++) {
                int i = end - (span.points - j) * span.per + k;
                if (i < 0 || i >= end || Float.isNaN(history[i])) continue;
                sum += history[i];
                n++;
            }
            out[j] = n == 0 ? Float.NaN : (float) (sum / n);
        }
        return out;
    }

    /**
     * A console's Trends page (brief 11): {@code span} (ordinal), {@code seconds}, {@code tick} (the online tick of the newest
     * sample) and {@code readings}, per chosen reading in its order: its cached row ({@code info}: {@code instance}, {@code id},
     * {@code name}, {@code on}, {@code unit}, {@code quality}, {@code value}; no value where it has no data link), {@code least}
     * and {@code most} of its points with a signal (absent where none), and {@code points} (float bits, oldest first, {@code NaN}
     * a gap).
     */
    public static CompoundTag trends(ListTag info, Map<UUID, float[]> history, long tick, Span span) {
        var out = new CompoundTag();
        out.putInt("span", span.ordinal());
        out.putInt("seconds", span.seconds());
        out.putLong("tick", tick);
        var readings = new ListTag();
        for (var t : info) {
            var row = ((CompoundTag) t).copy();
            row.remove("readBy");
            var h = history.get(row.getUUID("instance"));
            var points = points(h == null ? new float[0] : h, span);
            var bits = new int[points.length];
            float least = Float.POSITIVE_INFINITY, most = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < points.length; i++) {
                bits[i] = Float.floatToRawIntBits(points[i]);
                if (Float.isNaN(points[i])) continue;
                least = Math.min(least, points[i]);
                most = Math.max(most, points[i]);
            }
            if (least <= most) {
                row.putFloat("least", least);
                row.putFloat("most", most);
            }
            row.putIntArray("points", bits);
            readings.add(row);
        }
        out.put("readings", readings);
        return out;
    }

    /** A tag's Read by list as the view carries it. */
    static ListTag names(List<String> names) {
        var list = new ListTag();
        for (var n : names) list.add(StringTag.valueOf(n));
        return list;
    }
}
