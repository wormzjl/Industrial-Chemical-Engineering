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

    /** A console's tabs, in order; Loops first. Pages not built (Trends, Handles, Power) have no tab. */
    public enum Tab {
        LOOPS, TAGS, ALARMS, EQUIPMENT;

        public static Tab of(int ordinal) {
            var all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : LOOPS;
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
        return switch (put.write()) {
            case HandleWrite.Valve v -> switch (put.key().kind()) {
                case VALVE_PRESSURE -> v.law().targetPressure();
                case VALVE_VOLUME_FLOW -> v.law().volumeTarget();
                case VALVE_SWITCH -> v.law().massTarget() > 0 ? 1 : 0;
                default -> v.law().massTarget();
            };
            case HandleWrite.Value v -> v.value();
            case HandleWrite.Outlet o -> o.outlet();
            case HandleWrite.Feed f -> f.molPerSecond();
        };
    }

    /** Whether a cached tag has a signal: a reading whose instrument is not unavailable. */
    public static boolean signal(CompoundTag tag) {
        return tag.contains("value", Tag.TAG_DOUBLE) && !tag.getString("quality").equals("UNAVAILABLE");
    }

    /** A tag's Read by list as the view carries it. */
    static ListTag names(List<String> names) {
        var list = new ListTag();
        for (var n : names) list.add(StringTag.valueOf(n));
        return list;
    }
}
