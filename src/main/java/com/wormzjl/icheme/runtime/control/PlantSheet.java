package com.wormzjl.icheme.runtime.control;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.UnitTypes;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * A DCS's plant sheet (batch 2026-12-01-control-system, brief 13 section 5.1): the equipment a console's bus reaches as tiles
 * and the compiled pipes between them as streams, display data made again from cached facts whenever the topology or the
 * control facts move, never saved. No Minecraft class but NBT.
 *
 * <p>{@link #build} takes the tiles ({@link Spec}) and each island's compiled graph ({@link Island}): its nodes, each a tile's
 * node, a tile's port node (a heat side's or an in-line device's end), an open end (a device the bus does not reach, a source,
 * a sink) or none (a plain fitting or a junction, folded); and its runs, each with the model port it meets at a tile's node.
 * A node that is no tile with three or more runs is a tee; one with two passes its stream on; one with one ends it open.
 *
 * @param cut whether the plant had more tiles or streams than a sheet carries ({@link #MAX_TILES}, {@link #MAX_STREAMS})
 */
public record PlantSheet(List<Tile> tiles, List<Stream> streams, boolean cut) {
    public static final int MAX_TILES = 256, MAX_STREAMS = 512;
    public static final PlantSheet EMPTY = new PlantSheet(List.of(), List.of(), false);

    public PlantSheet {
        tiles = List.copyOf(tiles);
        streams = List.copyOf(streams);
    }

    /**
     * A tile: its id on the sheet (an equipment's label stem, a tee's {@code TEE-n}), the player's name or "", its type and
     * variant ({@link PlantKinds.Kind}), its model's params, the devices it stands for, its state word ("" where none) and its
     * place: the world's block x and z until the sheet's places are laid (step 3).
     */
    public record Tile(String id, String name, String type, @Nullable UnitType variant, Params params, List<Long> hosts, String state, int x, int y) {
        public Tile {
            Objects.requireNonNull(id);
            Objects.requireNonNull(name);
            Objects.requireNonNull(type);
            Objects.requireNonNull(params);
            hosts = List.copyOf(hosts);
            Objects.requireNonNull(state);
        }
    }

    /** A stream's end: a tile's id and the model port it meets, or an open end ({@code tile} "") with the name its pill shows. */
    public record End(String tile, String port, String name) {
        public static End open(String name) {
            return new End("", "", name);
        }

        public boolean isOpen() {
            return tile.isEmpty();
        }
    }

    /** A stream, from its upstream end to its downstream end, and the compiled pipes it folds. */
    public record Stream(String id, End from, End to, List<Long> pipes) {
        public Stream {
            pipes = List.copyOf(pipes);
        }
    }

    /** A tile to draw: its key (the structure's origin or the device's id), its id, name, kind, params, hosts, state, world x and z. */
    public record Spec(String key, String id, String name, PlantKinds.Kind kind, Params params, List<Long> hosts, String state, int x, int z) {
    }

    /**
     * A compiled node: the tile key it belongs to (null: a fitting or a junction, folded; "" an open end, with {@code name} its
     * pill's), and for a port node the model port every run on it meets.
     */
    public record Node(long id, @Nullable String tile, @Nullable String port, String name, int x, int z) {
        public static Node fold(long id, int x, int z) {
            return new Node(id, null, null, "", x, z);
        }

        public static Node open(long id, String name) {
            return new Node(id, "", null, name, 0, 0);
        }
    }

    /**
     * A compiled run between two of its island's nodes: its id, its ends' indices, the model port it meets at each end where that
     * end is a tile's node (null otherwise, or where the nozzle has no model port: the run then ends open there), and its last
     * published mass flow, positive from {@code first} to {@code second} (NaN where none).
     */
    public record Run(long id, int first, int second, @Nullable String firstPort, @Nullable String secondPort, double flow) {
    }

    /** One island's compiled graph. */
    public record Island(List<Node> nodes, List<Run> runs) {
    }

    /** The sheet of {@code specs} over {@code islands}. */
    public static PlantSheet build(List<Spec> specs, List<Island> islands) {
        var bySpec = new LinkedHashMap<String, Spec>();
        var ordered = new ArrayList<>(specs);
        ordered.sort(Comparator.comparing(Spec::id).thenComparing(Spec::key));
        boolean cut = false;
        for (var spec : ordered) {
            if (spec.kind().pill()) continue;
            if (bySpec.size() == MAX_TILES) {
                cut = true;
                break;
            }
            bySpec.putIfAbsent(spec.key(), spec);
        }
        var builder = new Builder(bySpec);
        for (var island : islands) builder.island(island);
        cut |= builder.cut;
        return new PlantSheet(builder.tiles(), builder.streams, cut);
    }

    private static final class Builder {
        final Map<String, Spec> specs;
        final Map<String, Tile> tees = new LinkedHashMap<>();
        final List<Stream> streams = new ArrayList<>();
        boolean cut;
        int teeCount;

        Builder(Map<String, Spec> specs) {
            this.specs = specs;
        }

        /** A walked chain's end before its direction is known: a tile key and port, a tee's node, or open with a name. */
        record Raw(@Nullable String key, @Nullable String port, String name, int tee) {
            boolean open() {
                return key == null && tee < 0;
            }
        }

        /** A walked chain: its two ends, its pipes, its flow along the walk (first run's sign), the tee nodes it meets. */
        record Chain(Raw a, Raw b, List<Long> pipes, double flow) {
        }

        void island(Island island) {
            var nodes = island.nodes();
            var byNode = new HashMap<Integer, List<Integer>>();
            for (int r = 0; r < island.runs().size(); r++) {
                var run = island.runs().get(r);
                byNode.computeIfAbsent(run.first(), k -> new ArrayList<>()).add(r);
                byNode.computeIfAbsent(run.second(), k -> new ArrayList<>()).add(r);
            }
            // A node is a terminal where it is a tile's (a tile the sheet holds), an open end, or a fitting meeting three or more runs.
            var terminal = new boolean[nodes.size()];
            var tee = new int[nodes.size()];
            for (int i = 0; i < nodes.size(); i++) {
                var n = nodes.get(i);
                int degree = byNode.getOrDefault(i, List.of()).size();
                tee[i] = n.tile() == null && degree >= 3 ? i : -1;
                terminal[i] = n.tile() != null || degree != 2;
            }
            var visited = new HashSet<Integer>();
            var chains = new ArrayList<Chain>();
            for (int start = 0; start < nodes.size(); start++) {
                if (!terminal[start]) continue;
                for (int r : byNode.getOrDefault(start, List.of())) {
                    if (visited.contains(r)) continue;
                    var pipes = new ArrayList<Long>();
                    int at = start, run = r;
                    var first = island.runs().get(r);
                    double flow = first.first() == start ? first.flow() : -first.flow();
                    var a = raw(nodes, start, first.first() == start ? first.firstPort() : first.secondPort(), tee);
                    Raw b;
                    while (true) {
                        visited.add(run);
                        var x = island.runs().get(run);
                        pipes.add(x.id());
                        int next = x.first() == at ? x.second() : x.first();
                        if (terminal[next] || next == start) {
                            b = raw(nodes, next, x.first() == next ? x.firstPort() : x.secondPort(), tee);
                            break;
                        }
                        int previous = run;
                        at = next;
                        run = byNode.get(next).stream().filter(o -> o != previous).findFirst().orElse(previous);
                        if (visited.contains(run)) {
                            b = raw(nodes, next, null, tee);
                            break;
                        }
                    }
                    chains.add(new Chain(a, b, pipes, flow));
                }
            }
            // A loop with no terminal (pipes only) has no tile: nothing to draw.
            emit(nodes, chains);
        }

        Raw raw(List<Node> nodes, int index, @Nullable String runPort, int[] tee) {
            var n = nodes.get(index);
            if (tee[index] >= 0) return new Raw(null, null, "", index);
            if (n.tile() == null || n.tile().isEmpty()) return new Raw(null, null, n.name(), -1);
            if (!specs.containsKey(n.tile())) {
                cut |= !n.tile().isEmpty();
                return new Raw(null, null, "", -1);
            }
            String port = n.port() != null ? n.port() : runPort;
            // A nozzle with no model port ends the stream open at its tile.
            if (port == null) return new Raw(null, null, "", -1);
            return new Raw(n.tile(), port, "", -1);
        }

        /** +1 where {@code port} of {@code key}'s model takes flow in, -1 where it sends flow out, 0 where its direction is free. */
        int sense(@Nullable String key, @Nullable String port) {
            if (key == null || port == null) return 0;
            var spec = specs.get(key);
            var model = spec == null ? null : UnitTypes.model(spec.kind().type());
            if (model == null) return 0;
            try {
                for (var p : model.ports(spec.params()))
                    if (p.id().equals(port)) return p.direction() == Port.Direction.IN ? 1 : -1;
            } catch (RuntimeException e) {
                return 0;
            }
            return 0;
        }

        String id(@Nullable String key) {
            return key == null ? "" : specs.get(key).id();
        }

        void emit(List<Node> nodes, List<Chain> chains) {
            // Directions: the roles first (from an outlet to an inlet; a source's run leaves it, a sink's enters it), then the flow
            // when the sheet is built, then the lower id to the higher.
            var directed = new ArrayList<Chain>();
            for (var c : chains) {
                if (c.a().key() != null && Objects.equals(c.a().key(), c.b().key())) continue; // inside one tile
                if (c.a().open() && c.b().open()) continue;
                int forward = 0;
                int sa = sense(c.a().key(), c.a().port()), sb = sense(c.b().key(), c.b().port());
                if (sa < 0 || sb > 0) forward = 1;
                else if (sa > 0 || sb < 0) forward = -1;
                else if (pill(nodes, c.a()) != 0) forward = pill(nodes, c.a());
                else if (pill(nodes, c.b()) != 0) forward = -pill(nodes, c.b());
                else if (Double.isFinite(c.flow()) && c.flow() != 0) forward = c.flow() > 0 ? 1 : -1;
                else forward = id(c.a().key()).compareTo(id(c.b().key())) <= 0 ? 1 : -1;
                directed.add(forward > 0 ? c : new Chain(c.b(), c.a(), c.pipes().reversed(), -c.flow()));
            }
            // Tees: a mixer where one stream leaves, a splitter where one enters, a splitter where neither.
            var atTee = new LinkedHashMap<Integer, List<Integer>>();
            for (int i = 0; i < directed.size(); i++) {
                var c = directed.get(i);
                if (c.a().tee() >= 0) atTee.computeIfAbsent(c.a().tee(), k -> new ArrayList<>()).add(i);
                if (c.b().tee() >= 0) atTee.computeIfAbsent(c.b().tee(), k -> new ArrayList<>()).add(i);
            }
            var resolved = new ArrayList<>(directed);
            for (var entry : atTee.entrySet()) {
                int node = entry.getKey();
                var list = entry.getValue();
                int in = 0, out = 0;
                for (int i : list) {
                    if (directed.get(i).b().tee() == node) in++;
                    if (directed.get(i).a().tee() == node) out++;
                }
                String type = out == 1 && in > 1 ? "mixer" : "splitter";
                String key = "tee:" + nodes.get(node).id();
                String teeId = String.format(Locale.ROOT, "TEE-%d", ++teeCount);
                var n = nodes.get(node);
                specs.put(key, new Spec(key, teeId, "", new PlantKinds.Kind(type, null, type.toUpperCase(Locale.ROOT)),
                        PlantKinds.tee(type, list.size()), List.of(), "", n.x(), n.z()));
                int branch = 0;
                boolean single = false;
                for (int i : list) {
                    var c = resolved.get(i);
                    boolean into = c.b().tee() == node;
                    // A mixer's one outlet and a splitter's one inlet; with neither, the splitter's first inbound stream is its inlet and
                    // the rest leave it.
                    boolean trunk = type.equals("mixer") ? !into : into && !single;
                    if (trunk) single = true;
                    String port = PlantKinds.end(type, type.equals("splitter") == trunk, trunk ? 1 : ++branch);
                    var end = new Raw(key, port, "", -1);
                    if (type.equals("splitter") && !trunk && into) c = new Chain(c.b(), c.a(), c.pipes().reversed(), -c.flow()); // forced out
                    if (type.equals("mixer") && trunk && into) c = new Chain(c.b(), c.a(), c.pipes().reversed(), -c.flow());
                    c = c.a().tee() == node ? new Chain(end, c.b(), c.pipes(), c.flow()) : new Chain(c.a(), end, c.pipes(), c.flow());
                    resolved.set(i, c);
                }
            }
            // Two streams on one port: a mixer before an inlet, a splitter after an outlet (a passage's end by its streams' sense).
            var onPort = new LinkedHashMap<String, List<Integer>>();
            for (int i = 0; i < resolved.size(); i++) {
                var c = resolved.get(i);
                if (c.a().key() != null) onPort.computeIfAbsent(c.a().key() + "\u0000" + c.a().port(), k -> new ArrayList<>()).add(i);
                if (c.b().key() != null) onPort.computeIfAbsent(c.b().key() + "\u0000" + c.b().port(), k -> new ArrayList<>()).add(i);
            }
            var added = new ArrayList<Chain>();
            for (var entry : onPort.entrySet()) {
                var list = entry.getValue();
                if (list.size() < 2) continue;
                var parts = entry.getKey().split("\u0000", 2);
                String tile = parts[0], port = parts[1];
                int into = 0;
                for (int i : list) if (tile.equals(resolved.get(i).b().key()) && port.equals(resolved.get(i).b().port())) into++;
                boolean mixer = into * 2 >= list.size();
                String type = mixer ? "mixer" : "splitter";
                String key = "tee:" + tile + ":" + port;
                String teeId = String.format(Locale.ROOT, "TEE-%d", ++teeCount);
                var host = specs.get(tile);
                specs.put(key, new Spec(key, teeId, "", new PlantKinds.Kind(type, null, type.toUpperCase(Locale.ROOT)),
                        PlantKinds.tee(type, list.size() + 1), List.of(), "", host.x(), host.z()));
                int branch = 0;
                for (int i : list) {
                    var c = resolved.get(i);
                    boolean atTo = tile.equals(c.b().key()) && port.equals(c.b().port());
                    var end = new Raw(key, PlantKinds.end(type, !mixer, ++branch), "", -1);
                    resolved.set(i, atTo ? new Chain(c.a(), end, c.pipes(), c.flow()) : new Chain(end, c.b(), c.pipes(), c.flow()));
                }
                var trunkEnd = new Raw(key, PlantKinds.end(type, mixer ? false : true, 1), "", -1);
                var tileEnd = new Raw(tile, port, "", -1);
                added.add(mixer ? new Chain(trunkEnd, tileEnd, List.of(), Double.NaN) : new Chain(tileEnd, trunkEnd, List.of(), Double.NaN));
            }
            resolved.addAll(added);
            for (var c : resolved) {
                if (streams.size() == MAX_STREAMS) {
                    cut = true;
                    return;
                }
                streams.add(new Stream("S" + (streams.size() + 1), end(c.a()), end(c.b()), c.pipes()));
            }
        }

        /** +1 where {@code r} is a source's open end (its run leaves it), -1 a sink's, 0 otherwise. */
        int pill(List<Node> nodes, Raw r) {
            if (!r.open()) return 0;
            if (r.name().startsWith(SOURCE)) return 1;
            if (r.name().startsWith(SINK)) return -1;
            return 0;
        }

        End end(Raw r) {
            if (r.key() == null) return End.open(r.name().replaceFirst("^[<>]", ""));
            return new End(specs.get(r.key()).id(), r.port(), "");
        }

        List<Tile> tiles() {
            var out = new ArrayList<Tile>();
            for (var s : specs.values())
                out.add(new Tile(s.id(), s.name(), s.kind().type(), s.kind().variant(), s.params(), s.hosts(), s.state(), s.x(), s.z()));
            return out;
        }
    }

    /** An open node's name marks a source ({@code ">"}: its run leaves it) or a sink ({@code "<"}: its run enters it). */
    public static final String SOURCE = ">", SINK = "<";

    // ---- NBT (display data on the wire inside a console's view) ----

    public CompoundTag save() {
        var root = new CompoundTag();
        var t = new ListTag();
        for (var tile : tiles) {
            var q = new CompoundTag();
            q.putString("id", tile.id());
            if (!tile.name().isEmpty()) q.putString("name", tile.name());
            q.putString("type", tile.type());
            if (tile.variant() != null) q.putString("variant", tile.variant().name());
            if (tile.params().json().size() > 0) q.putString("params", tile.params().json().toString());
            q.putLongArray("hosts", tile.hosts().stream().mapToLong(Long::longValue).toArray());
            if (!tile.state().isEmpty()) q.putString("state", tile.state());
            q.putInt("x", tile.x());
            q.putInt("y", tile.y());
            t.add(q);
        }
        root.put("tiles", t);
        var s = new ListTag();
        for (var stream : streams) {
            var q = new CompoundTag();
            q.putString("id", stream.id());
            end(q, "from", stream.from());
            end(q, "to", stream.to());
            s.add(q);
        }
        root.put("streams", s);
        if (cut) root.putBoolean("cut", true);
        return root;
    }

    private static void end(CompoundTag q, String key, End e) {
        var t = new CompoundTag();
        if (!e.tile().isEmpty()) {
            t.putString("tile", e.tile());
            t.putString("port", e.port());
        }
        if (!e.name().isEmpty()) t.putString("name", e.name());
        q.put(key, t);
    }

    public static PlantSheet load(CompoundTag root) {
        var tiles = new ArrayList<Tile>();
        for (var e : root.getList("tiles", Tag.TAG_COMPOUND)) {
            var q = (CompoundTag) e;
            UnitType variant = null;
            if (q.contains("variant")) try {
                variant = UnitType.valueOf(q.getString("variant"));
            } catch (IllegalArgumentException ignored) {
                // An unknown variant draws the tile's own symbol.
            }
            var params = q.contains("params") ? new Params(JsonParser.parseString(q.getString("params")).getAsJsonObject()) : Params.none();
            var hosts = new ArrayList<Long>();
            for (long h : q.getLongArray("hosts")) hosts.add(h);
            tiles.add(new Tile(q.getString("id"), q.getString("name"), q.getString("type"), variant, params, hosts, q.getString("state"), q.getInt("x"), q.getInt("y")));
        }
        var streams = new ArrayList<Stream>();
        for (var e : root.getList("streams", Tag.TAG_COMPOUND)) {
            var q = (CompoundTag) e;
            streams.add(new Stream(q.getString("id"), end(q.getCompound("from")), end(q.getCompound("to")), List.of()));
        }
        return new PlantSheet(tiles, streams, root.getBoolean("cut"));
    }

    private static End end(CompoundTag t) {
        return new End(t.getString("tile"), t.getString("port"), t.getString("name"));
    }

    /** Builds a console's sheet once a topology revision and control facts revision, and counts the builds. */
    public static final class Cache {
        private long topology = Long.MIN_VALUE, facts = Long.MIN_VALUE;
        private PlantSheet sheet = EMPTY;
        private int builds;

        public PlantSheet get(long topology, long facts, java.util.function.Supplier<PlantSheet> build) {
            if (topology != this.topology || facts != this.facts) {
                sheet = build.get();
                builds++;
                this.topology = topology;
                this.facts = facts;
            }
            return sheet;
        }

        public int builds() {
            return builds;
        }
    }

    /** The tile ids a set of hosts is drawn on. */
    public Set<String> tilesOf(Set<Long> hosts) {
        var out = new HashSet<String>();
        for (var t : tiles) for (long h : t.hosts()) if (hosts.contains(h)) out.add(t.id());
        return out;
    }
}
