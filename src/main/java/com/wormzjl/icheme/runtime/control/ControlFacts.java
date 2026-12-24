package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.SearchLaw;

import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.*;
import java.util.*;

/**
 * Registered cable, socket and controller facts persist independently of loaded chunks.
 * Connectivity is rebuilt.
 */
public final class ControlFacts extends SavedData {
    /**
     * The control store's format: 7, the baseline (batch 2026-12-01-control-system, brief 3, owner decision D5: a box's saved
     * program and its cells); another format is refused.
     */
    public static final int FORMAT = 7;
    public static final String NAME = "icheme_control";

    /**
     * A control box or a DCS console: its identity, cell, kind, revision and settings, and a box's saved program (null: the
     * simple form, its settings' one loop). While a box holds a program its settings stay saved and do not act. A console
     * holds no program. The program's running cells are not part of the record ({@link ControlFacts#cells}).
     * <p>
     * {@code host}: the device whose own controller this panel is (brief 7, a built-in controller; 0: a control box or a
     * console). A hosted panel's identity is {@link ControlFacts#hosted}, its cell its host's; it has no block and no socket
     * of its own (its bus endpoint is its host's equipment port), is never held, and leaves with its host. Saved as
     * {@code host} only where not 0; a record without it is a box.
     */
    public record Panel(
            UUID id,
            String dimension,
            BlockPos position,
            boolean dcs,
            long revision,
            ControlSettings settings,
            ProgramFacts program,
            long host,
            List<UUID> trends,
            Map<String, Place> places,
            WallFacts wall,
            Map<String, StreamStyle> streams) {
        private static final Set<String> FIELDS = Set.of("id", "dimension", "position", "dcs", "revision", "settings");
        /** The most readings a console plots (brief 11). */
        public static final int TRENDS = 8;
        /** The most tile places a console keeps (brief 13): a key with no tile stays, the oldest dropped past this. */
        public static final int PLACES = 512;
        /** The most stream labels and routes a console keeps. */
        public static final int STREAM_STYLES = 512;
        /** A tile key's longest form and a place's largest coordinate (design px) on the plant sheet. */
        public static final int KEY_LENGTH = 96, REACH = 1 << 20;

        public Panel {
            trends = trends == null ? List.of() : List.copyOf(trends);
            places = places == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(places));
            streams = streams == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(streams));
            Objects.requireNonNull(id);
            Objects.requireNonNull(dimension);
            Objects.requireNonNull(position);
            Objects.requireNonNull(settings);
            position = position.immutable();
            if (net.minecraft.resources.ResourceLocation.tryParse(dimension) == null
                    || dimension.isBlank()
                    || dimension.length() > 128
                    || revision < 0
                    || host < 0
                    || host != 0 && (dcs || !id.equals(ControlFacts.hosted(host)))
                    || dcs && (settings.enabled() || program != null || settings.hand() != null)
                    // A console's chosen readings (brief 11): at most TRENDS, each once; a box holds none.
                    || trends.size() > TRENDS
                    || new HashSet<>(trends).size() != trends.size()
                    || !dcs && !trends.isEmpty()
                    // A console's tile places (brief 13): at most PLACES, each key short and not blank, each place within REACH.
                    || !dcs && !places.isEmpty()
                    || places.size() > PLACES
                    || places.entrySet().stream().anyMatch(e -> e.getKey().isBlank() || e.getKey().length() > KEY_LENGTH || e.getValue() == null
                            || Math.abs(e.getValue().x()) > REACH || Math.abs(e.getValue().y()) > REACH)
                    || (!dcs || wall != null) && !streams.isEmpty() || streams.size() > STREAM_STYLES
                    || streams.entrySet().stream().anyMatch(e -> !StreamStyle.validKey(e.getKey()) || e.getValue() == null || e.getValue().empty())
                    // A display wall (brief 20) is a console of its own: no box, no built-in controller.
                    || wall != null && (!dcs || host != 0))
                throw new IllegalArgumentException("Invalid control panel");
        }

        public Panel(UUID id, String dimension, BlockPos position, boolean dcs, long revision, ControlSettings settings, ProgramFacts program,
                     long host, List<UUID> trends, Map<String, Place> places, WallFacts wall) {
            this(id, dimension, position, dcs, revision, settings, program, host, trends, places, wall, Map.of());
        }

        /** A panel that is no display wall. */
        public Panel(UUID id, String dimension, BlockPos position, boolean dcs, long revision, ControlSettings settings, ProgramFacts program, long host,
                     List<UUID> trends, Map<String, Place> places) {
            this(id, dimension, position, dcs, revision, settings, program, host, trends, places, null);
        }

        /** A new display wall's record (brief 20): a console at its origin {@code origin} with the wall's facts. */
        public static Panel wall(UUID id, String dimension, BlockPos origin, WallFacts wall) {
            return new Panel(id, dimension, origin, true, 0, ControlSettings.EMPTY, null, 0, List.of(), Map.of(), Objects.requireNonNull(wall));
        }

        /** Whether it is a display wall (brief 20). */
        public boolean isWall() {
            return wall != null;
        }

        /** This display wall moved to origin {@code origin} with facts {@code next} (its shape followed its panels), one revision on. */
        public Panel moved(BlockPos origin, WallFacts next) {
            return new Panel(id, dimension, origin, dcs, Math.addExact(revision, 1), settings, program, host, trends, places, Objects.requireNonNull(next), streams);
        }

        /** This display wall with facts {@code next} at the same revision: the caller's edit counts the revision ({@code ControlService.Intent}). */
        public Panel withWall(WallFacts next) {
            return new Panel(id, dimension, position, dcs, revision, settings, program, host, trends, places, Objects.requireNonNull(next), streams);
        }

        /** This wall with an updated terminal binding, one revision on. */
        public Panel linkWall(@org.jetbrains.annotations.Nullable UUID terminal) {
            return new Panel(id, dimension, position, dcs, Math.addExact(revision, 1), settings, program, host, trends, places,
                    wall.linked(terminal), streams);
        }

        /** A panel with no tile places. */
        public Panel(UUID id, String dimension, BlockPos position, boolean dcs, long revision, ControlSettings settings, ProgramFacts program, long host,
                     List<UUID> trends) {
            this(id, dimension, position, dcs, revision, settings, program, host, trends, Map.of());
        }

        /** A panel with no chosen readings. */
        public Panel(UUID id, String dimension, BlockPos position, boolean dcs, long revision, ControlSettings settings, ProgramFacts program, long host) {
            this(id, dimension, position, dcs, revision, settings, program, host, List.of());
        }

        /** A control box's or a console's panel. */
        public Panel(UUID id, String dimension, BlockPos position, boolean dcs, long revision, ControlSettings settings, ProgramFacts program) {
            this(id, dimension, position, dcs, revision, settings, program, 0);
        }

        /** A panel without a program. */
        public Panel(UUID id, String dimension, BlockPos position, boolean dcs, long revision, ControlSettings settings) {
            this(id, dimension, position, dcs, revision, settings, null);
        }

        /**
         * Whether it holds a hand value (brief 15): a box or a built-in controller with no program, switched off, its settings
         * holding one. Such a loop claims and writes its output as an enabled loop does. A panel with a program never acts on it.
         */
        public boolean holdsHand() {
            return !dcs && program == null && !settings.enabled() && settings.hand() != null;
        }

        /** Whether its equipment hosts it (a built-in controller), not a block of its own. */
        public boolean hosted() {
            return host != 0;
        }

        /** The most blocks its program may hold: a box's {@link Program#LIMIT}, a built-in controller's {@link Program#BUILT_IN_LIMIT}. */
        public int blockLimit() {
            return hosted() ? com.wormzjl.icheme.science.control.Program.BUILT_IN_LIMIT : com.wormzjl.icheme.science.control.Program.LIMIT;
        }

        public Panel edit(ControlSettings next) {
            return edit(next, program);
        }

        /** This panel with settings {@code next} and program {@code nextProgram} (null: the simple form), one revision on. */
        public Panel edit(ControlSettings next, ProgramFacts nextProgram) {
            return edit(next, nextProgram, trends);
        }

        /** This panel with settings {@code next}, program {@code nextProgram} and chosen readings {@code nextTrends}, one revision on. */
        public Panel edit(ControlSettings next, ProgramFacts nextProgram, List<UUID> nextTrends) {
            return edit(next, nextProgram, nextTrends, places);
        }

        /** This panel with settings, program, chosen readings and tile places {@code nextPlaces}, one revision on. */
        public Panel edit(ControlSettings next, ProgramFacts nextProgram, List<UUID> nextTrends, Map<String, Place> nextPlaces) {
            return edit(next, nextProgram, nextTrends, nextPlaces, streams);
        }

        public Panel edit(ControlSettings next, ProgramFacts nextProgram, List<UUID> nextTrends, Map<String, Place> nextPlaces,
                          Map<String, StreamStyle> nextStreams) {
            return new Panel(id, dimension, position, dcs, Math.addExact(revision, 1), next, nextProgram, host, nextTrends, nextPlaces, wall, nextStreams);
        }

        /**
         * An edit is local to one stream: {@code name} or {@code route} null keeps that facet, an empty name gives the stream back
         * to its device label. Saved edits are kept if a line is absent from the current scan. A player's rename and a generated
         * world's stream names both write here.
         */
        public static Map<String, StreamStyle> styled(Map<String, StreamStyle> styles, String key, String name, List<Place> route) {
            var before = styles.getOrDefault(key, StreamStyle.EMPTY);
            var after = new StreamStyle(name == null ? before.name() : name, route == null ? before.route() : route);
            if (after.equals(before)) return styles;
            var out = new LinkedHashMap<>(styles);
            if (after.empty()) out.remove(key);
            else out.put(key, after);
            return out;
        }

        /**
         * {@code places} with tile {@code key} placed at {@code place} (the newest), or given back to the default rule where {@code
         * place} is null; past {@link #PLACES} the oldest is dropped.
         */
        public static Map<String, Place> placed(Map<String, Place> places, String key, Place place) {
            var out = new LinkedHashMap<>(places);
            out.remove(key);
            if (place != null) out.put(key, place);
            var it = out.keySet().iterator();
            while (out.size() > PLACES && it.hasNext()) {
                it.next();
                it.remove();
            }
            return out;
        }

        public CompoundTag save() {
            var t = new CompoundTag();
            t.putUUID("id", id);
            t.putString("dimension", dimension);
            t.putLong("position", position.asLong());
            t.putBoolean("dcs", dcs);
            t.putLong("revision", revision);
            t.put("settings", settings.save());
            if (program != null) t.put("program", program.save());
            if (host != 0) t.putLong("host", host);
            if (!trends.isEmpty()) {
                var list = new ListTag();
                for (var reading : trends) list.add(NbtUtils.createUUID(reading));
                t.put("trends", list);
            }
            if (!places.isEmpty()) {
                var list = new ListTag();
                for (var e : places.entrySet()) {
                    var q = new CompoundTag();
                    q.putString("key", e.getKey());
                    q.putInt("x", e.getValue().x());
                    q.putInt("y", e.getValue().y());
                    list.add(q);
                }
                t.put("places", list);
            }
            if (!streams.isEmpty()) {
                var list = new ListTag();
                for (var entry : streams.entrySet()) {
                    var q = new CompoundTag();
                    q.putString("key", entry.getKey());
                    var style = entry.getValue();
                    if (!style.name().isEmpty()) q.putString("name", style.name());
                    if (!style.route().isEmpty()) q.putIntArray("route", StreamStyle.saveRoute(style.route()));
                    list.add(q);
                }
                t.put("streamStyles", list);
            }
            if (wall != null) t.put("wall", wall.save());
            return t;
        }

        /**
         * A panel's saved tag; {@code program}, {@code host}, {@code trends} (brief 11: a console's chosen readings, absent for
         * none), {@code places} (brief 13: a console's tile places, oldest first, absent for none), {@code streamStyles} (a
         * console's stream labels and routes, absent for none), {@code wall} (brief 20: a
         * display wall's facts, {@link WallFacts}, absent on every other panel) and {@code cells} (read by
         * {@link ControlFacts#load}) are its only optional keys.
         */
        public static Panel load(CompoundTag t) {
            var keys = new HashSet<>(t.getAllKeys());
            keys.remove("program");
            keys.remove("host");
            keys.remove("trends");
            keys.remove("places");
            keys.remove("streamStyles");
            keys.remove("cells");
            keys.remove("wall");
            if (!keys.equals(FIELDS)
                    || !t.hasUUID("id")
                    || !t.contains("dimension", 8)
                    || !t.contains("position", 4)
                    || !t.contains("dcs", 1)
                    || !t.contains("revision", 4)
                    || !t.contains("settings", 10)
                    || t.contains("program") && !t.contains("program", 10)
                    || t.contains("host") && !t.contains("host", 4)
                    || t.contains("trends") && !t.contains("trends", 9)
                    || t.contains("places") && !t.contains("places", 9)
                    || t.contains("streamStyles") && !t.contains("streamStyles", 9)
                    || t.contains("cells") && !t.contains("cells", 9)
                    || t.contains("wall") && !t.contains("wall", 10))
                throw new IllegalArgumentException("Damaged control panel facts");
            return new Panel(
                    t.getUUID("id"),
                    t.getString("dimension").intern(),
                    BlockPos.of(t.getLong("position")),
                    t.getBoolean("dcs"),
                    t.getLong("revision"),
                    ControlSettings.load(t.getCompound("settings")),
                    t.contains("program") ? ProgramFacts.load(t.getCompound("program")) : null,
                    t.getLong("host"),
                    loadTrends(t),
                    loadPlaces(t),
                    t.contains("wall") ? WallFacts.load(t.getCompound("wall")) : null,
                    loadStreamStyles(t));
        }

        private static Map<String, StreamStyle> loadStreamStyles(CompoundTag t) {
            if (!t.contains("streamStyles")) return Map.of();
            var list = t.getList("streamStyles", Tag.TAG_COMPOUND);
            if (list.isEmpty() || list.size() > STREAM_STYLES) throw new IllegalArgumentException("Damaged control stream styles");
            var out = new LinkedHashMap<String, StreamStyle>();
            for (var entry : list) {
                var q = (CompoundTag) entry;
                if (!Set.of("key", "name", "route").containsAll(q.getAllKeys()) || !q.contains("key", Tag.TAG_STRING)
                        || q.contains("name") && (!q.contains("name", Tag.TAG_STRING) || q.getString("name").isEmpty())
                        || q.contains("route") && (!q.contains("route", Tag.TAG_INT_ARRAY) || q.getIntArray("route").length == 0))
                    throw new IllegalArgumentException("Damaged control stream style");
                var style = new StreamStyle(q.getString("name"), StreamStyle.loadRoute(q.getIntArray("route")));
                if (style.empty() || out.put(q.getString("key"), style) != null) throw new IllegalArgumentException("Damaged control stream style");
            }
            return out;
        }

        /** A console's tile places: absent for none; saved only where not empty, so an empty or mistyped list is damage. */
        private static Map<String, Place> loadPlaces(CompoundTag t) {
            if (!t.contains("places")) return Map.of();
            var list = t.getList("places", Tag.TAG_COMPOUND);
            if (list.isEmpty()) throw new IllegalArgumentException("Damaged control panel facts");
            var out = new LinkedHashMap<String, Place>();
            for (var entry : list) {
                var q = (CompoundTag) entry;
                if (!q.getAllKeys().equals(Set.of("key", "x", "y")) || !q.contains("key", 8) || !q.contains("x", 3) || !q.contains("y", 3)
                        || out.put(q.getString("key"), new Place(q.getInt("x"), q.getInt("y"))) != null)
                    throw new IllegalArgumentException("Damaged control panel facts");
            }
            return out;
        }

        /** A console's chosen readings: absent for none; saved only where not empty, so an empty or mistyped list is damage. */
        private static List<UUID> loadTrends(CompoundTag t) {
            if (!t.contains("trends")) return List.of();
            var list = t.getList("trends", Tag.TAG_INT_ARRAY);
            if (list.isEmpty()) throw new IllegalArgumentException("Damaged control panel facts");
            var out = new ArrayList<UUID>();
            for (var entry : list) {
                if (!(entry instanceof IntArrayTag ints) || ints.size() != 4) throw new IllegalArgumentException("Damaged control panel facts");
                out.add(NbtUtils.loadUUID(entry));
            }
            return out;
        }
    }

    /** A tile's place on a console's plant sheet (brief 13), design px. */
    public record Place(int x, int y) {
    }

    /** A stream's name (empty: its device label) and route in its stable orientation, in design pixels. */
    public record StreamStyle(String name, List<Place> route) {
        public static final int MAX_NAME = 48, MAX_ROUTE = 64;
        static final StreamStyle EMPTY = new StreamStyle("", List.of());

        public StreamStyle {
            if (!validName(name) || !validRoute(route)) {
                throw new IllegalArgumentException("Invalid control stream style");
            }
            route = List.copyOf(route);
        }

        boolean empty() {
            return name.isEmpty() && route.isEmpty();
        }

        static boolean validKey(String key) {
            return key != null && !key.isBlank() && key.length() <= Panel.KEY_LENGTH;
        }

        static boolean validName(String name) {
            return name != null && name.length() <= MAX_NAME && name.equals(name.strip()) && name.chars().noneMatch(Character::isISOControl);
        }

        static boolean validRoute(List<Place> route) {
            return route != null && route.size() <= MAX_ROUTE && route.stream().allMatch(point -> point != null
                    && Math.abs((long) point.x()) <= Panel.REACH && Math.abs((long) point.y()) <= Panel.REACH);
        }

        static int[] saveRoute(List<Place> route) {
            var coords = new int[2 * route.size()];
            for (int i = 0; i < route.size(); i++) {
                coords[2 * i] = route.get(i).x();
                coords[2 * i + 1] = route.get(i).y();
            }
            return coords;
        }

        static List<Place> loadRoute(int[] coords) {
            if (coords.length > 2 * MAX_ROUTE || coords.length % 2 != 0) throw new IllegalArgumentException("Invalid control stream route");
            var route = new ArrayList<Place>(coords.length / 2);
            for (int i = 0; i < coords.length; i += 2) route.add(new Place(coords[i], coords[i + 1]));
            return List.copyOf(route);
        }
    }

    /** The tag of the reading {@code channel} (shaft_speed) that the equipment {@code host} gives with no sensor on it. */
    public static UUID builtInTag(long host, String channel) {
        return UUID.nameUUIDFromBytes(("icheme:equipment-input:" + host + ":" + channel).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** The identity of device {@code host}'s own controller (brief 7): one a host, the same in every world. */
    public static UUID hosted(long host) {
        return UUID.nameUUIDFromBytes(("icheme:built-in:" + host).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /**
     * An alarm beacon (batch 2026-11-15-fluid-interfaces, W9, decision A6): its identity, which its data socket shares
     * ({@link DataPort.Kind#ALARM}), its cell and its settings, revision-checked as a panel's. Its active and acknowledged
     * state is engine state, never saved.
     */
    public record Alarm(UUID id, String dimension, BlockPos position, long revision, AlarmSettings settings) {
        private static final Set<String> FIELDS = Set.of("id", "dimension", "position", "revision", "settings");

        public Alarm {
            Objects.requireNonNull(id);
            Objects.requireNonNull(dimension);
            Objects.requireNonNull(position);
            Objects.requireNonNull(settings);
            position = position.immutable();
            if (net.minecraft.resources.ResourceLocation.tryParse(dimension) == null
                    || dimension.isBlank()
                    || dimension.length() > 128
                    || revision < 0)
                throw new IllegalArgumentException("Invalid alarm beacon");
        }

        public Alarm edit(AlarmSettings next) {
            return new Alarm(id, dimension, position, Math.addExact(revision, 1), next);
        }

        public CompoundTag save() {
            var t = new CompoundTag();
            t.putUUID("id", id);
            t.putString("dimension", dimension);
            t.putLong("position", position.asLong());
            t.putLong("revision", revision);
            t.put("settings", settings.save());
            return t;
        }

        public static Alarm load(CompoundTag t) {
            if (!t.getAllKeys().equals(FIELDS)
                    || !t.hasUUID("id")
                    || !t.contains("dimension", 8)
                    || !t.contains("position", 4)
                    || !t.contains("revision", 4)
                    || !t.contains("settings", 10))
                throw new IllegalArgumentException("Damaged alarm beacon facts");
            return new Alarm(
                    t.getUUID("id"),
                    t.getString("dimension").intern(),
                    BlockPos.of(t.getLong("position")),
                    t.getLong("revision"),
                    AlarmSettings.load(t.getCompound("settings")));
        }
    }

    private final Map<DataBus.Site, DataBus.Cable> cables = new HashMap<>();
    private final Map<UUID, DataPort> ports = new HashMap<>();
    private final Set<DataBus.Site> creativePower = new HashSet<>();
    private final Map<UUID, Panel> panels = new HashMap<>();
    /**
     * Each box program's memory cells by block id (brief 3): facts saved in the box's tag, kept beside its {@link Panel} so a
     * scan bumps no revision. Only the cells its program {@linkplain ProgramFacts#keeps keeps}.
     */
    private final Map<UUID, Map<String, double[]>> cells = new HashMap<>();
    /** The alarm beacons (W9), by identity. */
    private final Map<UUID, Alarm> alarms = new HashMap<>();
    /** The cable sites by dimension and chunk: an index of the facts, never saved (registry first, W5c C2). */
    private final Map<String, Map<Long, Set<DataBus.Site>>> cableChunks = new HashMap<>();
    /**
     * The cables the re-alignment found another block standing in (W5c C2, option Q1): the buses leave
     * them out. Engine state, never saved: a chunk load checks them again.
     */
    private final Set<DataBus.Site> held = new HashSet<>();
    /** The controllers and consoles whose cell another block holds (W5c C3): a held controller is off. Never saved. */
    private final Set<UUID> heldPanels = new HashSet<>();

    private static long chunk(BlockPos cell) {
        return net.minecraft.world.level.ChunkPos.asLong(cell.getX() >> 4, cell.getZ() >> 4);
    }

    private void index(DataBus.Site site) {
        cableChunks
                .computeIfAbsent(site.dimension(), k -> new HashMap<>())
                .computeIfAbsent(chunk(site.cell()), k -> new LinkedHashSet<>())
                .add(site);
    }

    private void unindex(DataBus.Site site) {
        var chunks = cableChunks.get(site.dimension());
        var sites = chunks == null ? null : chunks.get(chunk(site.cell()));
        if (sites == null || !sites.remove(site) || !sites.isEmpty()) return;
        chunks.remove(chunk(site.cell()));
        if (chunks.isEmpty()) cableChunks.remove(site.dimension());
    }

    /** The cable sites in chunk {@code chunk} of {@code dimension}. */
    public List<DataBus.Site> cablesIn(String dimension, long chunk) {
        var chunks = cableChunks.get(dimension);
        var sites = chunks == null ? null : chunks.get(chunk);
        return sites == null ? List.of() : List.copyOf(sites);
    }

    /** Whether cable {@code site} is held. */
    public boolean held(DataBus.Site site) {
        return held.contains(site);
    }

    /** The held cable sites. */
    public Set<DataBus.Site> held() {
        return Set.copyOf(held);
    }

    /** Holds or releases cable {@code site}; its bus is rebuilt. Whether that changes it. */
    public boolean hold(DataBus.Site site, boolean on) {
        if (on ? !cables.containsKey(site) || !held.add(site) : !held.remove(site)) return false;
        topologyRevision = Math.addExact(topologyRevision, 1);
        return true;
    }

    /**
     * The controllers and consoles whose position is in chunk {@code chunk} of {@code dimension} (a scan); a display wall
     * (brief 20) where any panel of its rectangle is.
     */
    public List<UUID> panelsIn(String dimension, long chunk) {
        var out = new ArrayList<UUID>();
        for (var p : panels.values())
            if (p.dimension().equals(dimension) && (p.isWall() ? wallChunks(p).contains(chunk) : chunk(p.position()) == chunk)) out.add(p.id());
        return out;
    }

    /** The chunks display wall {@code p}'s rectangle touches. */
    public static Set<Long> wallChunks(Panel p) {
        var out = new HashSet<Long>();
        var rect = p.wall().rect(p.position());
        for (int c = 0; c < rect.cols(); c++)
            for (int r = 0; r < rect.rows(); r++) {
                var cell = rect.cell(c, r);
                out.add(chunk(new BlockPos(cell.x(), cell.y(), cell.z())));
            }
        return out;
    }

    /** Cell {@code cell} as a display panel of {@code wall}'s facing ({@link WallShapes.Panel}). */
    public static com.wormzjl.icheme.science.control.WallShapes.Panel wallPanel(BlockPos cell, WallFacts wall) {
        return new com.wormzjl.icheme.science.control.WallShapes.Panel(cell.getX(), cell.getY(), cell.getZ(), wall.facing().get2DDataValue());
    }

    /** Whether controller or console {@code id} is held. */
    public boolean heldPanel(UUID id) {
        return heldPanels.contains(id);
    }

    /** The held controllers and consoles. */
    public Set<UUID> heldPanels() {
        return Set.copyOf(heldPanels);
    }

    /** Holds or releases controller or console {@code id}. Whether that changes it. */
    public boolean holdPanel(UUID id, boolean on) {
        return on ? panels.containsKey(id) && heldPanels.add(id) : heldPanels.remove(id);
    }

    /** The cables the buses join: all but the held ones. */
    public Collection<DataBus.Cable> standing() {
        if (held.isEmpty()) return cables();
        return cables.values().stream().filter(c -> !held.contains(c.site())).toList();
    }
    private final Map<UUID, SensorId> sensorIds = new HashMap<>();
    private long nextSensorId = 1;

    public SensorId sensorId(UUID instance) {
        return sensorIds.get(instance);
    }

    public void requireSensorIds(
            Collection<com.wormzjl.icheme.runtime.instrument.Sensor.Installed> sensors) {
        for (var sensor : sensors) {
            var id = sensorIds.get(sensor.instance());
            if (id != null && id.kind() != sensor.kind())
                throw new IllegalArgumentException("Sensor identity differs between saved facts");
        }
    }

    public SensorId identify(com.wormzjl.icheme.runtime.instrument.Sensor.Installed sensor) {
        var existing = sensorIds.get(sensor.instance());
        if (existing != null) {
            if (existing.kind() != sensor.kind())
                throw new IllegalArgumentException("Sensor ID kind changed");
            return existing;
        }
        var id = new SensorId(sensor.instance(), nextSensorId, sensor.kind());
        nextSensorId = Math.addExact(nextSensorId, 1);
        sensorIds.put(id.instance(), id);
        setDirty();
        return id;
    }

    private long topologyRevision;

    /**
     * Disposable wiring index; moving or editing a socket does not change the cable endpoint facts.
     */
    private Set<UUID> wiredPorts;

    public boolean wired(UUID port) {
        if (wiredPorts == null) {
            var ids = new HashSet<UUID>();
            for (var cable : cables.values()) ids.addAll(cable.endpoints().values());
            wiredPorts = Set.copyOf(ids);
        }
        return wiredPorts.contains(port);
    }

    public Collection<DataBus.Cable> cables() {
        return List.copyOf(cables.values());
    }

    public Map<UUID, DataPort> ports() {
        if (portsView == null) portsView = Map.copyOf(ports);
        return portsView;
    }

    /**
     * The immutable copies {@link #ports} and {@link #panels} hand out, made once a change (brief 23: about ten reads a cadence
     * each made a copy). Dropped at every change of their map; state, never saved.
     */
    private Map<UUID, DataPort> portsView;
    private List<Panel> panelsView;

    public Set<DataBus.Site> creativePower() {
        return Set.copyOf(creativePower);
    }

    public void creativePower(DataBus.Site site, boolean placed) {
        if (site.lane() != 0) throw new IllegalArgumentException("Creative power belongs to a block");
        if (placed ? creativePower.add(site) : creativePower.remove(site)) changed();
    }


    public Collection<Panel> panels() {
        if (panelsView == null) panelsView = List.copyOf(panels.values());
        return panelsView;
    }

    /** Whether an enabled local controller that is not held names {@code output} as its output (batch 2026-11-15-fluid-interfaces, W7). */
    public boolean loopHolds(long output) {
        return holds(panels.values(), heldPanels, output);
    }

    /**
     * {@link #loopHolds} over {@code panels}, {@code held} the held ones: a console never regulates, and a held controller is
     * off. A box with a saved program holds the hosts of its handles while the program runs; its settings do not act.
     */
    public static boolean holds(Collection<Panel> panels, Set<UUID> held, long output) {
        for (var p : panels) {
            if (p.program() != null) {
                if (!p.dcs() && p.program().enabled() && !held.contains(p.id()))
                    for (var handle : p.program().handles().values())
                        if (handle.host() == output) return true;
            } else if (!p.dcs() && (p.settings().enabled() || p.holdsHand()) && !held.contains(p.id()) && p.settings().output() == output) return true;
        }
        return false;
    }

    public DataBus.Cable cable(DataBus.Site site) {
        return cables.get(site);
    }

    public DataPort port(UUID id) {
        return ports.get(id);
    }

    public Panel panel(UUID id) {
        return panels.get(id);
    }

    public long topologyRevision() {
        return topologyRevision;
    }

    private java.util.function.Consumer<DataBus.Site> lineChanges = site -> {};

    public void lineChanges(java.util.function.Consumer<DataBus.Site> listener) {
        lineChanges = Objects.requireNonNull(listener);
    }

    private void leadChanged(DataPort port) {
        if (port == null) return;
        lineChanges.accept(new DataBus.Site(port.dimension(), port.cell(), 0));
        for (int lane = 1; lane <= com.wormzjl.icheme.science.equipment.RackGeometry.OPTIONS; lane++) {
            var site = new DataBus.Site(port.dimension(), port.cell(), lane);
            var cable = cables.get(site);
            if (cable != null && cable.endpoints().containsValue(port.id())) lineChanges.accept(site);
        }
    }

    public void cable(DataBus.Cable cable) {
        var old = cables.put(cable.site(), cable);
        if (cable.equals(old)) return;
        if (old == null) index(cable.site());
        wiredPorts = null;
        changed();
        lineChanges.accept(cable.site());
    }

    public void removeCable(DataBus.Site site) {
        if (cables.remove(site) != null) {
            unindex(site);
            held.remove(site);
            wiredPorts = null;
            changed();
            lineChanges.accept(site);
        }
    }

    public void port(DataPort port) {
        var old = ports.put(port.id(), port);
        if (port.equals(old)) return;
        portsView = null;
        changed();
        leadChanged(old);
        leadChanged(port);
    }

    public void removePort(UUID id) {
        var old = ports.remove(id);
        if (old != null) {
            portsView = null;
            changed();
            leadChanged(old);
        }
    }

    public void panel(Panel panel) {
        var before = panels.put(panel.id(), panel);
        if (panel.equals(before)) return;
        panelsView = null;
        retainCells(before, panel);
        if (before == null) changed();
        else setDirty();
    }

    /**
     * The cells box {@code after} keeps after an edit from {@code before}: those of the blocks that keep their id and their
     * record class; every other cell goes, and all of them with the program. A hold whose output or handle was changed starts
     * from nothing: its memory was another quantity's.
     */
    private void retainCells(Panel before, Panel after) {
        var held = cells.get(after.id());
        if (held == null) return;
        if (before == null || before.program() == null || after.program() == null) {
            cells.remove(after.id());
            return;
        }
        held.keySet().removeIf(id -> {
            var was = before.program().block(id);
            var is = after.program().block(id);
            return was == null || is == null || was.getClass() != is.getClass()
                    || is instanceof Block.Hold hold && (hold.out() != ((Block.Hold) was).out()
                            || !Objects.equals(ProgramRun.reached(after.program(), hold), ProgramRun.reached(before.program(), (Block.Hold) was)));
        });
        if (held.isEmpty()) cells.remove(after.id());
    }

    /** Box {@code panel}'s program does not run (switched off, held, or its output another's): its holds start anew when it runs again. */
    void stopped(UUID panel) {
        var box = panels.get(panel);
        var held = cells.get(panel);
        if (held == null || box == null || box.program() == null) return;
        boolean any = false;
        for (var e : held.entrySet())
            if (box.program().block(e.getKey()) instanceof Block.Hold) any |= SearchLaw.restart(e.getValue());
        if (any) setDirty();
    }

    /** Box {@code panel}'s saved program cells by block id, copies; empty for none (its blocks start from their initial cells). */
    public Map<String, double[]> cells(UUID panel) {
        var held = cells.get(panel);
        if (held == null) return Map.of();
        var out = new HashMap<String, double[]>();
        held.forEach((id, values) -> out.put(id, values.clone()));
        return out;
    }

    /**
     * Box {@code panel}'s program cells after a scan: those of {@code next} its program keeps. The store is dirty only where
     * they changed, so a plant at rest writes nothing at an autosave.
     */
    public void cells(UUID panel, Map<String, double[]> next) {
        var box = panels.get(panel);
        if (box == null || box.program() == null) return;
        var kept = new HashMap<String, double[]>();
        next.forEach((id, values) -> {
            if (box.program().keeps(id, values)) kept.put(id, values.clone());
        });
        var held = cells.getOrDefault(panel, Map.of());
        boolean same = held.size() == kept.size();
        for (var e : kept.entrySet()) same &= Arrays.equals(e.getValue(), held.get(e.getKey()));
        if (same) return;
        if (kept.isEmpty()) cells.remove(panel);
        else cells.put(panel, kept);
        setDirty();
    }

    public void removePanel(UUID id) {
        if (panels.remove(id) != null) {
            panelsView = null;
            cells.remove(id);
            heldPanels.remove(id);
            removePort(id);
            changed();
        }
    }

    // Batch 2026-11-15-fluid-interfaces, the alarm beacon (W9).
    public Collection<Alarm> alarms() {
        return List.copyOf(alarms.values());
    }

    public Alarm alarm(UUID id) {
        return alarms.get(id);
    }

    /** Registers or edits alarm beacon {@code alarm}; a cell holds one panel or one beacon. */
    public void alarm(Alarm alarm) {
        for (var p : panels.values())
            if (p.dimension().equals(alarm.dimension()) && p.position().equals(alarm.position()))
                throw new IllegalArgumentException("A controller stands in the alarm beacon's cell");
        var before = alarms.put(alarm.id(), alarm);
        if (alarm.equals(before)) return;
        if (before == null) changed();
        else setDirty();
    }

    /** Removes alarm beacon {@code id} and its socket. */
    public void removeAlarm(UUID id) {
        if (alarms.remove(id) != null) {
            removePort(id);
            changed();
        }
    }

    /** The alarm beacons whose cell is in chunk {@code chunk} of {@code dimension} (a scan). */
    public List<UUID> alarmsIn(String dimension, long chunk) {
        var out = new ArrayList<UUID>();
        for (var a : alarms.values()) if (a.dimension().equals(dimension) && chunk(a.position()) == chunk) out.add(a.id());
        return out;
    }

    private void changed() {
        topologyRevision = Math.addExact(topologyRevision, 1);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        tag.putInt("format", FORMAT);
        var wires = new ListTag();
        // In the order of their sites' text, written once a cable.
        cables.values().stream()
                .map(c -> Map.entry(c.site().toString(), c))
                .sorted(Map.Entry.comparingByKey())
                .forEach(e -> wires.add(e.getValue().save()));
        tag.put("cables", wires);
        var sockets = new ListTag();
        ports.values().stream()
                .sorted(IdOrder.by(p -> p.id()))
                .forEach(p -> sockets.add(p.save()));
        tag.put("ports", sockets);
        var boxes = new ListTag();
        panels.values().stream()
                .sorted(IdOrder.by(p -> p.id()))
                .forEach(p -> {
                    var box = p.save();
                    var held = cells.get(p.id());
                    if (held != null && !held.isEmpty()) box.put("cells", p.program().saveCells(held));
                    boxes.add(box);
                });
        tag.put("panels", boxes);
        var ids = new ListTag();
        sensorIds.values().stream()
                .sorted(Comparator.comparingLong(SensorId::number))
                .forEach(id -> ids.add(id.save()));
        tag.put("sensorIds", ids);
        tag.putLong("nextSensorId", nextSensorId);
        var beacons = new ListTag();
        alarms.values().stream()
                .sorted(IdOrder.by(a -> a.id()))
                .forEach(a -> beacons.add(a.save()));
        tag.put("alarms", beacons);
        var sources = new ListTag();
        creativePower.stream()
                .sorted(Comparator.comparing(DataBus.Site::dimension).thenComparing(DataBus.Site::cell))
                .forEach(site -> {
                    var source = new CompoundTag();
                    source.putString("dimension", site.dimension());
                    source.putLong("owner", site.cell().asLong());
                    sources.add(source);
                });
        tag.put("creativePower", sources);
        // The retired power migration's flag: a fact field stays in its record, always true.
        tag.putBoolean("powerReady", true);
        return tag;
    }

    public static ControlFacts load(CompoundTag tag) {
        if (tag.contains("format", 3) && tag.getInt("format") != FORMAT)
            throw new IllegalArgumentException("Control facts format " + tag.getInt("format") + ": this build reads format " + FORMAT + " only"
                    + (tag.getInt("format") < FORMAT ? ", and a store below it is refused whole (start a new world)" : ", so a newer build wrote it"));
        var fields = Set.of("format", "cables", "ports", "panels", "sensorIds", "nextSensorId", "alarms", "creativePower", "powerReady");
        if (!tag.getAllKeys().equals(fields)
                || !tag.contains("format", 3)
                || !tag.contains("alarms", 9)
                || !tag.contains("creativePower", 9) || !tag.contains("powerReady", 1)
                || !tag.contains("cables", 9)
                || !tag.contains("ports", 9)
                || !tag.contains("panels", 9))
            throw new IllegalArgumentException("Unsupported or damaged control facts");
        for (var key : List.of("cables", "ports", "panels")) {
            var list = (ListTag) tag.get(key);
            if (!list.isEmpty() && list.getElementType() != 10)
                throw new IllegalArgumentException("Invalid control facts list: " + key);
        }
        var facts = new ControlFacts();
        var wires = tag.getList("cables", 10);
        var sockets = tag.getList("ports", 10);
        var boxes = tag.getList("panels", 10);
        {
            if (!tag.contains("sensorIds", 9) || !tag.contains("nextSensorId", 4))
                throw new IllegalArgumentException("Missing sensor ID facts");
            var ids = (ListTag) tag.get("sensorIds");
            if (!ids.isEmpty() && ids.getElementType() != 10 || ids.size() > 1_000_000)
                throw new IllegalArgumentException("Invalid sensor ID table");
            long highest = 0;
            var numbers = new HashSet<Long>();
            for (var t : ids) {
                var id = SensorId.load((CompoundTag) t);
                if (facts.sensorIds.put(id.instance(), id) != null || !numbers.add(id.number()))
                    throw new IllegalArgumentException("Duplicate sensor ID");
                highest = Math.max(highest, id.number());
            }
            facts.nextSensorId = tag.getLong("nextSensorId");
            if (facts.nextSensorId <= highest || facts.nextSensorId < 1)
                throw new IllegalArgumentException("Invalid sensor ID counter");
        }
        if (wires.size() > 1_000_000 || sockets.size() > 100_000 || boxes.size() > 100_000)
            throw new IllegalArgumentException("Control facts exceed capacity");
        for (var value : wires) {
            var cable = DataBus.Cable.load((CompoundTag) value);
            if (facts.cables.put(cable.site(), cable) != null)
                throw new IllegalArgumentException("Duplicate cable facts");
            facts.index(cable.site());
        }
        var hosts = new HashSet<Long>();
        for (var value : sockets) {
            var port = DataPort.load((CompoundTag) value);
            if (facts.ports.put(port.id(), port) != null
                    || port.host() > 0 && !port.kind().power() && !hosts.add(port.host()))
                throw new IllegalArgumentException("Duplicate data port facts");
        }
        var positions = new HashSet<String>();
        for (var value : boxes) {
            var panel = Panel.load((CompoundTag) value);
            // A hosted panel stands in its host's cell, never a block's: its key is its host.
            if (facts.panels.put(panel.id(), panel) != null
                    || !positions.add(panel.hosted() ? "host:" + panel.host() : panel.dimension() + ":" + panel.position()))
                throw new IllegalArgumentException("Duplicate controller facts");
            var box = (CompoundTag) value;
            var held = box.contains("cells") ? ProgramFacts.loadCells(panel.program(), (ListTag) box.get("cells")) : Map.<String, double[]>of();
            if (!held.isEmpty()) facts.cells.put(panel.id(), new HashMap<>(held));
        }
        for (var panel : facts.panels.values()) {
            if (panel.hosted()) continue;
            var port = facts.port(panel.id());
            if (port == null
                    || port.kind() != (panel.dcs() ? DataPort.Kind.DCS : DataPort.Kind.CONTROLLER)
                    // A display wall's socket stands on one of its panels (brief 20), a console's at its block.
                    || !(panel.isWall() ? panel.wall().rect(panel.position()).contains(wallPanel(port.owner(), panel.wall()))
                            : port.owner().equals(panel.position()))
                    || !port.dimension().equals(panel.dimension()))
                throw new IllegalArgumentException("Missing or mismatched controller socket");
        }
        {
            var list = (ListTag) tag.get("alarms");
            if (!list.isEmpty() && list.getElementType() != 10 || list.size() > 100_000)
                throw new IllegalArgumentException("Invalid control facts list: alarms");
            for (var value : list) {
                var alarm = Alarm.load((CompoundTag) value);
                var port = facts.port(alarm.id());
                if (facts.alarms.put(alarm.id(), alarm) != null
                        || facts.panels.containsKey(alarm.id())
                        || !positions.add(alarm.dimension() + ":" + alarm.position()))
                    throw new IllegalArgumentException("Duplicate alarm beacon facts");
                if (port == null
                        || port.kind() != DataPort.Kind.ALARM
                        || !port.owner().equals(alarm.position())
                        || !port.dimension().equals(alarm.dimension()))
                    throw new IllegalArgumentException("Missing or mismatched alarm beacon socket");
            }
        }
        {
            var sources = (ListTag) tag.get("creativePower");
            if (!sources.isEmpty() && sources.getElementType() != 10 || sources.size() > 100_000)
                throw new IllegalArgumentException("Invalid creative power facts");
            for (var value : sources) {
                var source = (CompoundTag) value;
                if (!source.getAllKeys().equals(Set.of("dimension", "owner"))
                        || !source.contains("dimension", 8) || !source.contains("owner", 4)
                        || !facts.creativePower.add(new DataBus.Site(source.getString("dimension").intern(),
                                BlockPos.of(source.getLong("owner")), 0)))
                    throw new IllegalArgumentException("Invalid creative power source");
            }
            // The retired power migration's flag: required, its value ignored.
            if (tag.getByte("powerReady") != 0 && tag.getByte("powerReady") != 1)
                throw new IllegalArgumentException("Invalid power migration flag");
        }
        return facts;
    }

    /** Read directly before SavedData can replace an unreadable file with an empty one. */
    public static ControlFacts open(MinecraftServer server) {
        var file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(NAME + ".dat");
        ControlFacts facts;
        if (Files.notExists(file)) {
            facts = new ControlFacts();
            server.overworld().getDataStorage().set(NAME, facts);
            return facts;
        }
        try {
            var root = NbtIo.readCompressed(file, NbtAccounter.create(128L * 1024 * 1024));
            if (!root.contains("data", 10))
                throw new IllegalArgumentException("Missing control facts section");
            facts = load(root.getCompound("data"));
        } catch (NoSuchFileException missing) {
            facts = new ControlFacts();
        } catch (java.io.IOException | RuntimeException damaged) {
            throw new IllegalStateException(
                    "Refusing world with unreadable control facts: " + file, damaged);
        }
        server.overworld().getDataStorage().set(NAME, facts);
        return facts;
    }
}
