package com.wormzjl.icheme.runtime.control;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Port;
import com.wormzjl.icheme.science.flowsheet.UnitTypes;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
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
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * A DCS's plant sheet (batch 2026-12-01-control-system, brief 13 sections 5.1, 5.2 and 7a): the equipment a console's bus
 * reaches as tiles and the compiled pipes between them as streams, display data made again from cached facts whenever the
 * topology, the control facts or a drawn column's stored assembly moves, never saved. No Minecraft class but NBT.
 *
 * <p>{@link #build} takes the tiles ({@link Spec}) and each island's compiled graph ({@link Island}): its nodes, each a tile's
 * node (with a port where every run on it meets one: a heat side's end, an in-line device's end, a column's valve), an open end
 * (a device the bus does not reach, a source, a sink) or none (a plain fitting or a junction, folded); and its runs, each with
 * the model port it meets at a tile's node. A node that is no tile with three or more runs is a tee; one with two passes its
 * stream on; one with one ends it open. A run with both ends in one tile (a column's footprint, a heater's crossover) is no
 * stream; a run that meets a tile at no model port ends open there.
 *
 * @param hidden   how many tiles, streams and bubbles the plant had past {@link #MAX_TILES}, {@link #MAX_STREAMS} and {@code
 *                 PlantBubbles.MAX}, not drawn
 * @param bubbles  its instruments and controllers (5.3)
 * @param streamOf each compiled pipe a drawn stream folds, to that stream's id: where a sensor on a pipe stands (server only)
 * @param inner    each compiled pipe inside one tile (a column's footprint) with the two nodes its run joins (server only)
 * @param pipeNodes a physical device on each stream pipe's island, used to look up accepted data (server only)
 * @param pipeForward whether each stream walks its representative pipe from its first to its second node (server only)
 */
public record PlantSheet(List<Tile> tiles, List<Stream> streams, int hidden, List<PlantBubbles.Bubble> bubbles, Map<Long, String> streamOf,
                         Map<Long, Inner> inner, Map<Long, Long> pipeNodes, Map<String, Boolean> pipeForward) {
    public static final int MAX_TILES = 256, MAX_STREAMS = 512;
    /** The default place's scale (design px a block) and its snap, {@code SheetLayout.PITCH}. */
    public static final int BLOCK = 12, SNAP = 14;
    /** A tee's key starts so: a junction's {@code tee:<node>}, a port's {@code tee:<tile key>:<port>}; its id is its key. */
    public static final String TEE = "tee:";
    public static final PlantSheet EMPTY = new PlantSheet(List.of(), List.of(), 0);

    public PlantSheet {
        tiles = List.copyOf(tiles);
        streams = List.copyOf(streams);
        bubbles = List.copyOf(bubbles);
        streamOf = Map.copyOf(streamOf);
        inner = Map.copyOf(inner);
        pipeNodes = Map.copyOf(pipeNodes);
        pipeForward = Map.copyOf(pipeForward);
    }

    public PlantSheet(List<Tile> tiles, List<Stream> streams, int hidden, List<PlantBubbles.Bubble> bubbles,
                      Map<Long, String> streamOf, Map<Long, Inner> inner) {
        this(tiles, streams, hidden, bubbles, streamOf, inner, Map.of(), Map.of());
    }

    public PlantSheet(List<Tile> tiles, List<Stream> streams, int hidden) {
        this(tiles, streams, hidden, List.of(), Map.of(), Map.of());
    }

    PlantSheet withPipeNodes(Map<Long, Long> nodes) {
        return new PlantSheet(tiles, streams, hidden, bubbles, streamOf, inner, nodes, pipeForward);
    }

    /**
     * A pipe inside tile {@code tile}: the node ids at its run's two ends and the column slots ({@code part:index}) those nodes
     * belong to, "" where a node is no slot's (7a: a sensor on the line between two fittings stands between their parts).
     */
    public record Inner(String tile, long a, long b, String slotA, String slotB) {
        public Inner(String tile, long a, long b) {
            this(tile, a, b, "", "");
        }
    }

    /**
     * This sheet with the words a publication sends beside it (`PlantSources.words`: per tile key its state word, its name and
     * its parts' state words by slot), over the cached sheet's; a tile the words do not name keeps its own.
     */
    public PlantSheet withWords(ListTag words) {
        if (words.isEmpty()) return this;
        var byKey = new HashMap<String, CompoundTag>();
        for (var w : words) byKey.put(((CompoundTag) w).getString("key"), (CompoundTag) w);
        var out = new ArrayList<Tile>(tiles.size());
        for (var t : tiles) {
            var w = byKey.get(t.key());
            if (w == null) {
                out.add(t);
                continue;
            }
            var partState = new HashMap<String, String>();
            for (var p : w.getList("parts", Tag.TAG_COMPOUND)) partState.put(((CompoundTag) p).getString("slot"), ((CompoundTag) p).getString("state"));
            var parts = new ArrayList<Part>(t.parts().size());
            for (var p : t.parts())
                parts.add(new Part(p.part(), p.index(), p.devices(), p.labels(), partState.getOrDefault(p.part() + ":" + p.index(), p.state())));
            out.add(new Tile(t.id(), t.key(), w.contains("name") ? w.getString("name") : t.name(), t.type(), t.variant(), t.params(), t.hosts(),
                    w.contains("state") ? w.getString("state") : t.state(), t.x(), t.y(), t.placed(), parts));
        }
        return new PlantSheet(out, streams, hidden, bubbles, streamOf, inner, pipeNodes, pipeForward);
    }

    /** This sheet with {@code bubbles}, and what they did not draw counted. */
    public PlantSheet with(PlantBubbles.Result bubbles) {
        return new PlantSheet(tiles, streams, hidden + bubbles.hidden(), bubbles.bubbles(), streamOf, inner, pipeNodes, pipeForward);
    }

    /**
     * A tile: its id on the sheet (an equipment's label stem, a tee's key), its key (a structure's origin
     * {@code "x,y,z"}, a device's id, as text: what a place is saved under), the player's name or "", its type and variant
     * ({@link PlantKinds.Kind}), its model's params, the devices it stands for, its state word ("" where none), its place in
     * design px and whether the player placed it, and a column's parts (7a: what fills each slot of its assembly).
     */
    public record Tile(String id, String key, String name, String type, @Nullable UnitType variant, Params params, List<Long> hosts, String state,
                       int x, int y, boolean placed, List<Part> parts) {
        public Tile {
            Objects.requireNonNull(id);
            Objects.requireNonNull(key);
            Objects.requireNonNull(name);
            Objects.requireNonNull(type);
            Objects.requireNonNull(params);
            hosts = List.copyOf(hosts);
            Objects.requireNonNull(state);
            parts = List.copyOf(parts);
        }
    }

    /** A column's slot that holds something (7a): its part and index, the devices and labels it stands for, its state word. */
    public record Part(String part, int index, List<Long> devices, List<String> labels, String state) {
        public Part {
            devices = List.copyOf(devices);
            labels = List.copyOf(labels);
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

    /**
     * A stream from upstream to downstream. Its drawn id follows the leading pipe; its presentation key
     * and canonical route orientation stay with the physical stream when its direction reverses.
     */
    public record Stream(String id, End from, End to, long pipe, String key, String name,
                         List<Flowsheet.Point> route, boolean routeReversed) {
        public Stream {
            route = List.copyOf(route);
        }

        public Stream(String id, End from, End to, long pipe) {
            this(id, from, to, pipe, id, boundaryName(from, to), List.of(), false);
        }

        public Stream withPresentation(String name, List<Flowsheet.Point> route) {
            return new Stream(id, from, to, pipe, key, name, route, routeReversed);
        }

        /** The device label a stream shows with no name of its own, the one a reset returns to. */
        public String defaultName() {
            return boundaryName(from, to);
        }

        private static String boundaryName(End from, End to) {
            return !from.isOpen() || from.name().isEmpty() ? to.name() : from.name();
        }
    }

    /** The presentation key of an unambiguous boundary reservoir, also used by generated worlds to seed names. */
    public static String boundaryKey(long node) {
        return "open:" + node;
    }

    /**
     * A tile to draw: its key, id, name, kind, params, hosts, state, the world's x and z of its lowest device, and a column's
     * parts.
     */
    public record Spec(String key, String id, String name, PlantKinds.Kind kind, Params params, List<Long> hosts, String state, int x, int z,
                       List<Part> parts) {
        public Spec(String key, String id, String name, PlantKinds.Kind kind, Params params, List<Long> hosts, String state, int x, int z) {
            this(key, id, name, kind, params, hosts, state, x, z, List.of());
        }
    }

    /**
     * A compiled node: the tile key it belongs to (null: a fitting or a junction, folded; "" an open end, with {@code name} its
     * pill's), for a port node the model port every run on it meets, and the column slot ({@code part:index}) it belongs to: a
     * unit member's, or a fitting's for both its pipe's end nodes (null where none, 7a).
     */
    public record Node(long id, @Nullable String tile, @Nullable String port, String name, @Nullable String slot) {
        public Node(long id, @Nullable String tile, @Nullable String port, String name) {
            this(id, tile, port, name, null);
        }

        public static Node fold(long id) {
            return new Node(id, null, null, "");
        }

        public static Node open(long id, String name) {
            return new Node(id, "", null, name);
        }
    }

    /**
     * A compiled run between two of its island's nodes: its id, its ends' indices, the model port it meets at each end where that
     * end is a tile's node (null otherwise, or where the nozzle has no model port), and its last published mass flow, positive
     * from {@code first} to {@code second} (NaN where none).
     */
    public record Run(long id, int first, int second, @Nullable String firstPort, @Nullable String secondPort, double flow, int leg) {
        public Run(long id, int first, int second, @Nullable String firstPort, @Nullable String secondPort, double flow) {
            this(id, first, second, firstPort, secondPort, flow, 0);
        }

        String streamId() {
            return leg == 0 ? Long.toString(id) : id + ":" + leg;
        }
    }

    /** One island's compiled graph. */
    public record Island(List<Node> nodes, List<Run> runs) {
    }

    /** An open node's name marks a source ({@code ">"}: its run leaves it) or a sink ({@code "<"}: its run enters it). */
    public static final String SOURCE = ">", SINK = "<";

    /** The sheet of {@code specs} over {@code islands}, the player's {@code places} over the default rule. */
    public static PlantSheet build(List<Spec> specs, List<Island> islands, Map<String, ControlFacts.Place> places) {
        return build(specs, islands, places, Map.of());
    }

    public static PlantSheet build(List<Spec> specs, List<Island> islands, Map<String, ControlFacts.Place> places,
                                   Map<String, ControlFacts.StreamStyle> styles) {
        var bySpec = new LinkedHashMap<String, Spec>();
        var ordered = new ArrayList<>(specs);
        ordered.sort(Comparator.comparing(Spec::id).thenComparing(Spec::key));
        int hidden = 0;
        for (var spec : ordered) {
            if (spec.kind().pill() || bySpec.containsKey(spec.key())) continue;
            if (bySpec.size() == MAX_TILES) hidden++;
            else bySpec.put(spec.key(), spec);
        }
        var builder = new Builder(bySpec, styles);
        for (var island : islands) builder.island(island);
        hidden += builder.hidden;
        return new PlantSheet(builder.tiles(places), builder.streams, hidden, List.of(), builder.streamOf, builder.inner, Map.of(), builder.pipeForward);
    }

    public static PlantSheet build(List<Spec> specs, List<Island> islands) {
        return build(specs, islands, Map.of());
    }

    private static final class Builder {
        final Map<String, Spec> specs;
        final Map<String, ControlFacts.StreamStyle> styles;
        final Set<String> tees = new HashSet<>();
        final Map<String, List<String>> neighbours = new HashMap<>();
        final Map<String, String> mixerBefore = new HashMap<>();
        /** The two pieces the streams of each piece in a line (a valve, a filter) join it to, by its key. */
        final Map<String, List<String>> beside = new HashMap<>();
        final List<Stream> streams = new ArrayList<>();
        final Map<Long, String> streamOf = new HashMap<>();
        final Map<Long, Inner> inner = new HashMap<>();
        final Map<String, Boolean> pipeForward = new HashMap<>();
        int hidden;

        Builder(Map<String, Spec> specs, Map<String, ControlFacts.StreamStyle> styles) {
            this.specs = specs;
            this.styles = styles;
        }

        /** A walked chain's end: a tile key and port (port null: the tile at no model port), a tee's node, or open with a name. */
        record Raw(@Nullable String key, @Nullable String port, String name, int tee, long node) {
            Raw(@Nullable String key, @Nullable String port, String name, int tee) {
                this(key, port, name, tee, 0);
            }

            boolean open() {
                return key == null && tee < 0;
            }
        }

        /** A walked chain with the traversal of its first and last pipes relative to the compiled graph. */
        record Chain(Raw a, Raw b, List<Run> pipes, double flow, boolean firstForward, boolean lastForward) {
            Chain reversed() {
                return new Chain(b, a, pipes.reversed(), -flow, !lastForward, !firstForward);
            }

            Chain ends(Raw from, Raw to) {
                return new Chain(from, to, pipes, flow, firstForward, lastForward);
            }
        }

        void island(Island island) {
            var nodes = island.nodes();
            var byNode = new HashMap<Integer, List<Integer>>();
            for (int r = 0; r < island.runs().size(); r++) {
                var run = island.runs().get(r);
                byNode.computeIfAbsent(run.first(), k -> new ArrayList<>()).add(r);
                byNode.computeIfAbsent(run.second(), k -> new ArrayList<>()).add(r);
            }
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
                    var pipes = new ArrayList<Run>();
                    int at = start, run = r;
                    var first = island.runs().get(r);
                    boolean firstForward = first.first() == start;
                    double flow = firstForward ? first.flow() : -first.flow();
                    var a = raw(nodes, start, first.first() == start ? first.firstPort() : first.secondPort(), tee);
                    Raw b;
                    boolean lastForward;
                    while (true) {
                        visited.add(run);
                        var x = island.runs().get(run);
                        pipes.add(x);
                        lastForward = x.first() == at;
                        int next = lastForward ? x.second() : x.first();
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
                    chains.add(new Chain(a, b, pipes, flow, firstForward, lastForward));
                }
            }
            emit(nodes, chains);
        }

        Raw raw(List<Node> nodes, int index, @Nullable String runPort, int[] tee) {
            var n = nodes.get(index);
            if (tee[index] >= 0) return new Raw(null, null, "", index, n.id());
            if (n.tile() == null || n.tile().isEmpty()) return new Raw(null, null, n.name(), -1, n.id());
            // A tile past the bound: its streams end open there.
            if (!specs.containsKey(n.tile())) return new Raw(null, null, "", -1, n.id());
            return new Raw(n.tile(), n.port() != null ? n.port() : runPort, "", -1, n.id());
        }

        /** +1 where {@code port} of {@code key}'s model takes flow in, -1 where it sends flow out, 0 where its direction is free. */
        int sense(@Nullable String key, @Nullable String port) {
            if (key == null || port == null) return 0;
            var spec = specs.get(key);
            var auxiliary = spec == null ? null : PlantKinds.auxiliaryPortDirection(spec.kind().type(), port);
            if (auxiliary != null) return auxiliary == Port.Direction.IN ? 1 : -1;
            var model = spec == null ? null : UnitTypes.model(spec.kind().type());
            if (model == null) return 0;
            try {
                for (var p : model.ports(spec.params()))
                    if (p.id().equals(port)) return p.direction() == Port.Direction.IN ? 1 : -1;
                // A passage's ends take their design direction on a column, a fired heater or an inline device with ends
                // named from its facing. A reversed flow shows as the flow's sign on the stream.
                String type = spec.kind().type();
                boolean directed = type.equals("column") || type.equals("fired_heater") || PlantKinds.end(type, true, 1) != null;
                for (var p : model.passages(spec.params())) {
                    if (p.a().equals(port)) return directed ? 1 : 0;
                    if (p.b().equals(port)) return directed ? -1 : 0;
                }
            } catch (RuntimeException e) {
                return 0;
            }
            return 0;
        }

        String id(@Nullable String key) {
            return key == null ? "" : specs.get(key).id();
        }

        Chain teeStub(Raw from, Raw to) {
            return new Chain(from, to, List.of(), Double.NaN, false, false);
        }

        /**
         * The tees joined, through tees alone, to at least one drawn tile: an island is the whole connected network, and a tee among
         * devices the console does not reach is not drawn (nor counted in {@code hidden}).
         */
        static Set<Integer> joined(List<Chain> chains) {
            var links = new HashMap<Integer, List<Integer>>();
            var seen = new HashSet<Integer>();
            var queue = new ArrayDeque<Integer>();
            for (var c : chains) {
                if (c.a().key() != null && Objects.equals(c.a().key(), c.b().key())) continue;
                int ta = c.a().tee(), tb = c.b().tee();
                if (ta >= 0 && tb >= 0) {
                    links.computeIfAbsent(ta, k -> new ArrayList<>()).add(tb);
                    links.computeIfAbsent(tb, k -> new ArrayList<>()).add(ta);
                } else if (ta >= 0 && c.b().key() != null && seen.add(ta)) queue.add(ta);
                else if (tb >= 0 && c.a().key() != null && seen.add(tb)) queue.add(tb);
            }
            while (!queue.isEmpty())
                for (int next : links.getOrDefault(queue.remove(), List.of())) if (seen.add(next)) queue.add(next);
            return seen;
        }

        void emit(List<Node> nodes, List<Chain> chains) {
            var slotOf = new HashMap<Long, String>();
            for (var n : nodes) if (n.slot() != null) slotOf.putIfAbsent(n.id(), n.slot());
            var joined = joined(chains);
            var directed = new ArrayList<Chain>();
            for (var c : chains) {
                if (insideTile(c)) {
                    for (var pipe : c.pipes())
                        inner.put(pipe.id(), new Inner(specs.get(c.a().key()).id(), c.a().node(), c.b().node(), slotOf.getOrDefault(c.a().node(), ""),
                                slotOf.getOrDefault(c.b().node(), "")));
                    continue;
                }
                // A run at a tee no drawn tile reaches through tees: neither drawn nor counted.
                if (c.a().tee() >= 0 && !joined.contains(c.a().tee()) || c.b().tee() >= 0 && !joined.contains(c.b().tee())) continue;
                // A tile met at no model port: the stream ends open there.
                if (c.a().key() != null && c.a().port() == null) c = c.ends(new Raw(null, null, "", -1, c.a().node()), c.b());
                if (c.b().key() != null && c.b().port() == null) c = c.ends(c.a(), new Raw(null, null, "", -1, c.b().node()));
                if (c.a().open() && c.b().open()) continue;
                // Directions: the roles first (from an outlet to an inlet; a source's run leaves it, a sink's enters it), then the
                // flow when the sheet is built, then the lower id to the higher.
                int forward;
                int sa = sense(c.a().key(), c.a().port()), sb = sense(c.b().key(), c.b().port());
                if (sa < 0 || sb > 0) forward = 1;
                else if (sa > 0 || sb < 0) forward = -1;
                else if (pill(c.a()) != 0) forward = pill(c.a());
                else if (pill(c.b()) != 0) forward = -pill(c.b());
                else if (Double.isFinite(c.flow()) && c.flow() != 0) forward = c.flow() > 0 ? 1 : -1;
                else forward = id(c.a().key()).compareTo(id(c.b().key())) <= 0 ? 1 : -1;
                directed.add(forward > 0 ? c : c.reversed());
            }
            // Tees: a mixer where one stream leaves, a splitter where one enters or where neither decides.
            var atTee = new LinkedHashMap<Integer, List<Integer>>();
            for (int i = 0; i < directed.size(); i++) {
                var c = directed.get(i);
                if (c.a().tee() >= 0) atTee.computeIfAbsent(c.a().tee(), k -> new ArrayList<>()).add(i);
                if (c.b().tee() >= 0 && c.b().tee() != c.a().tee()) atTee.computeIfAbsent(c.b().tee(), k -> new ArrayList<>()).add(i);
            }
            var resolved = new ArrayList<>(directed);
            var added = new ArrayList<Chain>();
            for (var entry : atTee.entrySet()) {
                int node = entry.getKey();
                var list = entry.getValue();
                int in = 0, out = 0;
                for (int i : list) {
                    if (resolved.get(i).b().tee() == node) in++;
                    if (resolved.get(i).a().tee() == node) out++;
                }
                String key = TEE + nodes.get(node).id();
                if (in > 1 && out > 1) {
                    // Both sides branch. A mixer and splitter preserve each run's direction through the one physical junction.
                    String splitter = key + ":out";
                    addTee(key, "mixer", in + 1);
                    addTee(splitter, "splitter", out + 1);
                    mixerBefore.put(splitter, key);
                    int inlet = 0, outlet = 0;
                    for (int i : list) {
                        var c = resolved.get(i);
                        if (c.b().tee() == node) {
                            var end = new Raw(key, PlantKinds.end("mixer", true, ++inlet), "", -1);
                            resolved.set(i, c.ends(c.a(), end));
                            neighbour(key, c.a().key());
                        } else {
                            var end = new Raw(splitter, PlantKinds.end("splitter", false, ++outlet), "", -1);
                            resolved.set(i, c.ends(end, c.b()));
                            neighbour(splitter, c.b().key());
                        }
                    }
                    added.add(teeStub(new Raw(key, "out", "", -1), new Raw(splitter, "in", "", -1)));
                    continue;
                }
                String type = out == 1 && in > 1 ? "mixer" : "splitter";
                addTee(key, type, list.size());
                // At zero flow a reversible passage may leave a splitter with no inferred inlet.
                int fallbackTrunk = in == 0 ? list.stream().filter(i -> {
                    var far = resolved.get(i).b();
                    return sense(far.key(), far.port()) <= 0 && pill(far) >= 0;
                }).findFirst().orElse(list.getFirst()) : -1;
                int branch = 0;
                boolean trunkTaken = false;
                for (int i : list) {
                    var c = resolved.get(i);
                    boolean into = c.b().tee() == node;
                    boolean trunk = type.equals("mixer") ? !into : i == fallbackTrunk || into && !trunkTaken;
                    if (trunk) trunkTaken = true;
                    // A splitter's branches leave it; its trunk enters it. A mixer's branches enter it; its trunk leaves it.
                    boolean shouldEnter = type.equals("mixer") != trunk;
                    if (into != shouldEnter) c = c.reversed();
                    String port = PlantKinds.end(type, type.equals("splitter") == trunk, trunk ? 1 : ++branch);
                    var end = new Raw(key, port, "", -1);
                    c = c.a().tee() == node ? c.ends(end, c.b()) : c.ends(c.a(), end);
                    resolved.set(i, c);
                    neighbour(key, c.a().key() == null || c.a().key().equals(key) ? c.b().key() : c.a().key());
                }
            }
            // Two streams on one port: a mixer before an inlet, a splitter after an outlet (a free end by its streams' sense).
            var onPort = new LinkedHashMap<String, List<Integer>>();
            for (int i = 0; i < resolved.size(); i++) {
                var c = resolved.get(i);
                if (c.a().key() != null && !tees.contains(c.a().key())) onPort.computeIfAbsent(c.a().key() + "\u0000" + c.a().port(), k -> new ArrayList<>()).add(i);
                if (c.b().key() != null && !tees.contains(c.b().key())) onPort.computeIfAbsent(c.b().key() + "\u0000" + c.b().port(), k -> new ArrayList<>()).add(i);
            }
            for (var entry : onPort.entrySet()) {
                var list = entry.getValue();
                if (list.size() < 2) continue;
                var parts = entry.getKey().split("\u0000", 2);
                String tile = parts[0], port = parts[1];
                int into = 0;
                for (int i : list) if (tile.equals(resolved.get(i).b().key()) && port.equals(resolved.get(i).b().port())) into++;
                boolean mixer = into * 2 >= list.size();
                String type = mixer ? "mixer" : "splitter";
                String key = TEE + specs.get(tile).key() + ":" + port;
                addTee(key, type, list.size() + 1);
                int branch = 0;
                for (int i : list) {
                    var c = resolved.get(i);
                    boolean atTo = tile.equals(c.b().key()) && port.equals(c.b().port());
                    // A mixer's branches are its inlets (upstream ends), a splitter's its outlets.
                    var end = new Raw(key, PlantKinds.end(type, mixer, ++branch), "", -1);
                    resolved.set(i, atTo ? c.ends(c.a(), end) : c.ends(end, c.b()));
                    neighbour(key, atTo ? c.a().key() : c.b().key());
                }
                var trunkEnd = new Raw(key, mixer ? "out" : "in", "", -1);
                var tileEnd = new Raw(tile, port, "", -1);
                added.add(mixer ? teeStub(trunkEnd, tileEnd) : teeStub(tileEnd, trunkEnd));
                neighbour(key, tile);
            }
            resolved.addAll(added);
            var boundaryUses = new HashMap<Long, Integer>();
            for (var c : resolved) {
                if (c.a().open()) boundaryUses.merge(c.a().node(), 1, Integer::sum);
                if (c.b().open()) boundaryUses.merge(c.b().node(), 1, Integer::sum);
            }
            for (var c : resolved) {
                if (streams.size() == MAX_STREAMS) {
                    hidden++;
                    continue;
                }
                var pipe = c.pipes().isEmpty() ? null : c.pipes().getFirst();
                // A tee's stub: its tee's key and the port it leaves the tee by, so an unrelated tee moves no id.
                boolean atA = c.a().key() != null && tees.contains(c.a().key());
                String id = pipe != null ? pipe.streamId() : (atA ? c.a().key() + ":" + c.a().port() : c.b().key() + ":" + c.b().port());
                streams.add(stream(c, id, pipe == null ? 0 : pipe.id(), boundaryUses));
                if (c.a().key() != null && c.b().key() != null) {
                    beside.computeIfAbsent(c.a().key(), k -> new ArrayList<>()).add(c.b().key());
                    beside.computeIfAbsent(c.b().key(), k -> new ArrayList<>()).add(c.a().key());
                }
                if (pipe != null) pipeForward.put(id, c.firstForward());
                for (var p : c.pipes()) {
                    if (p.leg() == 0) streamOf.put(p.id(), id);
                    else streamOf.putIfAbsent(p.id(), id);
                }
            }
        }

        /** Give a boundary its reservoir's identity; parallel leads to that reservoir keep distinct routes. */
        private Stream stream(Chain c, String id, long pipe, Map<Long, Integer> boundaryUses) {
            var from = end(c.a());
            var to = end(c.b());
            var boundary = c.a().open() ? c.a() : c.b().open() ? c.b() : null;
            String boundaryKey = boundary == null || boundary.node() == 0 ? "" : boundaryKey(boundary.node());
            String key;
            if (!boundaryKey.isEmpty() && boundaryUses.get(boundary.node()) == 1) {
                key = boundaryKey;
            } else if (c.pipes().isEmpty()) {
                key = "stub:" + id;
            } else {
                var canonical = c.pipes().stream().min(Comparator.comparingLong(Run::id).thenComparingInt(Run::leg)).orElseThrow();
                key = "wire:" + canonical.streamId();
            }
            var style = styles.getOrDefault(key, ControlFacts.StreamStyle.EMPTY);
            String name = style.name().isEmpty() ? Stream.boundaryName(from, to) : style.name();
            // The open pill is always first in the canonical route. For a connected line, choose by physical tile and port.
            boolean reversed = boundary != null ? c.b().open() : anchor(c.a()).compareTo(anchor(c.b())) > 0;
            var route = reversed ? style.route().reversed() : style.route();
            return new Stream(id, from, to, pipe, key, name,
                    route.stream().map(point -> new Flowsheet.Point(point.x(), point.y())).toList(), reversed);
        }

        private static String anchor(Raw end) {
            return end.key() + ":" + end.port();
        }

        /** The column and heater symbols can each show a physical pipe between two of their exposed nozzles. */
        private boolean insideTile(Chain chain) {
            var from = chain.a();
            var to = chain.b();
            if (from.key() == null || !from.key().equals(to.key())) return false;
            String type = specs.get(from.key()).kind().type();
            boolean externalPorts = type.equals("column") || type.equals("fired_heater");
            return !externalPorts || from.port() == null || to.port() == null || from.port().equals(to.port());
        }

        void addTee(String key, String type, int runs) {
            // Its id is its key (a junction's node, or a tile's key and port): no tag, and the same whatever tees come before it.
            specs.put(key, new Spec(key, key, "", new PlantKinds.Kind(type, null, type.toUpperCase(Locale.ROOT)), PlantKinds.tee(type, runs),
                    List.of(), "", 0, 0));
            tees.add(key);
        }

        /** Whether {@code s} is a piece of its line: a valve or a filter. */
        private static boolean inLine(Spec s) {
            return s.kind().type().equals("valve") || s.kind().type().equals("filter");
        }

        /** An equipment beside a piece in a line, and how many streams away it is. */
        private record Reach(String key, int streams) {
        }

        /**
         * The place of the piece in a line {@code key} on a sheet the player arranged: between the equipment at its line's two ends, as far along as it is by its streams; beside the one where the other end is
         * open. Null where the player placed neither.
         */
        private @Nullable SheetPosition along(String key, Map<String, ControlFacts.Place> places, Map<String, SheetPosition> positions) {
            var ends = new ArrayList<Reach>();
            for (var next : beside.getOrDefault(key, List.of())) {
                var reach = reach(key, next);
                if (reach != null) ends.add(reach);
            }
            if (ends.stream().noneMatch(end -> places.containsKey(end.key()))) return null;
            var a = positions.get(ends.getFirst().key());
            if (ends.size() == 1) return new SheetPosition(a.x() + 4 * SNAP * ends.getFirst().streams(), a.y());
            var b = positions.get(ends.get(1).key());
            double share = (double) ends.getFirst().streams() / (ends.getFirst().streams() + ends.get(1).streams());
            return new SheetPosition(a.x() + share * (b.x() - a.x()), a.y() + share * (b.y() - a.y()));
        }

        /** The equipment nearest to {@code key} from {@code first} on, through tees and pieces in the line; null where it ends open. */
        private @Nullable Reach reach(String key, String first) {
            var seen = new HashSet<>(List.of(key));
            var queue = new ArrayDeque<>(List.of(new Reach(first, 1)));
            while (!queue.isEmpty()) {
                var at = queue.remove();
                if (!seen.add(at.key())) continue;
                if (!tees.contains(at.key()) && !inLine(specs.get(at.key()))) return at;
                for (var next : beside.getOrDefault(at.key(), List.of())) queue.add(new Reach(next, at.streams() + 1));
            }
            return null;
        }

        void neighbour(String tee, @Nullable String key) {
            if (key != null && !key.equals(tee)) neighbours.computeIfAbsent(tee, k -> new ArrayList<>()).add(key);
        }

        /** +1 where {@code r} is a source's open end (its run leaves it), -1 a sink's, 0 otherwise. */
        int pill(Raw r) {
            if (!r.open()) return 0;
            if (r.name().startsWith(SOURCE)) return 1;
            if (r.name().startsWith(SINK)) return -1;
            return 0;
        }

        End end(Raw r) {
            if (r.key() == null) return End.open(r.name().startsWith(SOURCE) || r.name().startsWith(SINK) ? r.name().substring(1) : r.name());
            return new End(specs.get(r.key()).id(), r.port(), "");
        }

        /**
         * The tiles with their places (5.2): the player's where saved; else the lowest device's x and z, 12 design px a block from
         * the least x and z of the drawn tiles, snapped to 14 px. An automatic tee follows its neighbours on the sheet; so does a
         * valve or a filter between pieces of which the player placed one, whose blocks' place says nothing on that sheet any more.
         */
        List<Tile> tiles(Map<String, ControlFacts.Place> places) {
            int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            for (var s : specs.values())
                if (!tees.contains(s.key())) {
                    minX = Math.min(minX, s.x());
                    minZ = Math.min(minZ, s.z());
                }
            int x0 = minX == Integer.MAX_VALUE ? 0 : minX, z0 = minZ == Integer.MAX_VALUE ? 0 : minZ;
            var positions = new HashMap<String, SheetPosition>();
            for (var s : specs.values()) {
                var place = places.get(s.key());
                if (place != null) {
                    positions.put(s.key(), new SheetPosition(place.x(), place.y()));
                } else if (!tees.contains(s.key())) {
                    positions.put(s.key(), new SheetPosition((s.x() - (double) x0) * BLOCK, (s.z() - (double) z0) * BLOCK));
                }
            }
            var inLine = new HashMap<String, SheetPosition>();
            for (var s : specs.values()) {
                if (!inLine(s) || places.containsKey(s.key())) continue;
                var along = along(s.key(), places, positions);
                if (along != null) inLine.put(s.key(), along);
            }
            positions.putAll(inLine);
            for (var s : specs.values()) {
                if (positions.containsKey(s.key())) continue;
                var adjacent = neighbours.getOrDefault(s.key(), List.of());
                var heights = new double[adjacent.size()];
                double x = 0, y = 0;
                int n = 0;
                boolean arranged = false;
                for (var k : adjacent) {
                    var position = positions.get(k);
                    if (position == null) continue;
                    x += position.x();
                    y += position.y();
                    heights[n] = position.y();
                    n++;
                    arranged |= places.containsKey(k);
                }
                if (n > 0) {
                    x /= n;
                    y /= n;
                    if (arranged) {
                        // An equipment symbol's origin can be far above its nozzle. An outlying origin
                        // should not pull a junction away from the rows shared by the other neighbours.
                        Arrays.sort(heights, 0, n);
                        y = (heights[(n - 1) / 2] + heights[n / 2]) / 2;
                    }
                }
                var upstream = positions.get(mixerBefore.get(s.key()));
                if (upstream != null) x = Math.max(x, upstream.x() + 4 * SNAP);
                positions.put(s.key(), new SheetPosition(x, y));
            }
            // A nozzle its role leaves to the plant (a drum's side, a tank's bottom) points the way its drawn stream runs (D12).
            var used = new HashMap<String, Map<String, Port.Direction>>();
            for (var stream : streams) {
                if (!stream.from().isOpen()) used.computeIfAbsent(stream.from().tile(), k -> new HashMap<>()).put(stream.from().port(), Port.Direction.OUT);
                if (!stream.to().isOpen()) used.computeIfAbsent(stream.to().tile(), k -> new HashMap<>()).put(stream.to().port(), Port.Direction.IN);
            }
            var out = new ArrayList<Tile>();
            for (var s : specs.values()) {
                var place = places.get(s.key());
                var position = positions.get(s.key());
                int x = place != null ? place.x() : snap(position.x());
                int y = place != null ? place.y() : snap(position.y());
                var params = PlantKinds.used(s.params(), used.getOrDefault(s.id(), Map.of()));
                out.add(new Tile(s.id(), s.key(), s.name(), s.kind().type(), s.kind().variant(), params, s.hosts(), s.state(), x, y, place != null, s.parts()));
            }
            return out;
        }

        private record SheetPosition(double x, double y) {}
    }

    static int snap(double px) {
        return (int) Math.round(px / SNAP) * SNAP;
    }

    // ---- NBT (display data on the wire inside a console's view) ----

    public CompoundTag save() {
        var root = new CompoundTag();
        var t = new ListTag();
        for (var tile : tiles) {
            var q = new CompoundTag();
            q.putString("id", tile.id());
            q.putString("key", tile.key());
            if (!tile.name().isEmpty()) q.putString("name", tile.name());
            q.putString("type", tile.type());
            if (tile.variant() != null) q.putString("variant", tile.variant().name());
            if (tile.params().json().size() > 0) q.putString("params", tile.params().json().toString());
            q.putLongArray("hosts", tile.hosts().stream().mapToLong(Long::longValue).toArray());
            if (!tile.state().isEmpty()) q.putString("state", tile.state());
            q.putInt("x", tile.x());
            q.putInt("y", tile.y());
            if (tile.placed()) q.putBoolean("placed", true);
            if (!tile.parts().isEmpty()) {
                var parts = new ListTag();
                for (var p : tile.parts()) {
                    var pq = new CompoundTag();
                    pq.putString("part", p.part());
                    pq.putInt("index", p.index());
                    pq.putLongArray("devices", p.devices().stream().mapToLong(Long::longValue).toArray());
                    var labels = new ListTag();
                    for (var l : p.labels()) labels.add(StringTag.valueOf(l));
                    pq.put("labels", labels);
                    if (!p.state().isEmpty()) pq.putString("state", p.state());
                    parts.add(pq);
                }
                q.put("parts", parts);
            }
            t.add(q);
        }
        root.put("tiles", t);
        var s = new ListTag();
        for (var stream : streams) {
            var q = new CompoundTag();
            q.putString("id", stream.id());
            end(q, "from", stream.from());
            end(q, "to", stream.to());
            if (stream.pipe() != 0) q.putLong("pipe", stream.pipe());
            if (!stream.key().equals(stream.id())) q.putString("key", stream.key());
            if (!stream.name().equals(Stream.boundaryName(stream.from(), stream.to()))) q.putString("name", stream.name());
            if (!stream.route().isEmpty())
                q.putIntArray("route", ControlFacts.StreamStyle.saveRoute(stream.route().stream()
                        .map(p -> new ControlFacts.Place(p.x(), p.y())).toList()));
            if (stream.routeReversed()) q.putBoolean("routeReversed", true);
            s.add(q);
        }
        root.put("streams", s);
        if (hidden > 0) root.putInt("hidden", hidden);
        if (!bubbles.isEmpty()) root.put("bubbles", PlantBubbles.save(bubbles));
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
            var parts = new ArrayList<Part>();
            for (var pe : q.getList("parts", Tag.TAG_COMPOUND)) {
                var pq = (CompoundTag) pe;
                var devices = new ArrayList<Long>();
                for (long d : pq.getLongArray("devices")) devices.add(d);
                var labels = new ArrayList<String>();
                for (var l : pq.getList("labels", Tag.TAG_STRING)) labels.add(l.getAsString());
                parts.add(new Part(pq.getString("part"), pq.getInt("index"), devices, labels, pq.getString("state")));
            }
            tiles.add(new Tile(q.getString("id"), q.getString("key"), q.getString("name"), q.getString("type"), variant, params, hosts, q.getString("state"),
                    q.getInt("x"), q.getInt("y"), q.getBoolean("placed"), parts));
        }
        var streams = new ArrayList<Stream>();
        for (var e : root.getList("streams", Tag.TAG_COMPOUND)) {
            var q = (CompoundTag) e;
            var from = end(q.getCompound("from"));
            var to = end(q.getCompound("to"));
            String id = q.getString("id"), fallback = Stream.boundaryName(from, to);
            streams.add(new Stream(id, from, to, q.getLong("pipe"), q.contains("key") ? q.getString("key") : id,
                    q.contains("name") ? q.getString("name") : fallback,
                    ControlFacts.StreamStyle.loadRoute(q.getIntArray("route")).stream().map(p -> new Flowsheet.Point(p.x(), p.y())).toList(),
                    q.getBoolean("routeReversed")));
        }
        return new PlantSheet(tiles, streams, root.getInt("hidden"), PlantBubbles.load(root.getList("bubbles", Tag.TAG_COMPOUND)), Map.of(), Map.of());
    }

    private static End end(CompoundTag t) {
        return new End(t.getString("tile"), t.getString("port"), t.getString("name"));
    }

    /**
     * Builds a console's sheet once a key (the values the sheet is made from, compared with {@code equals}: no hash decides a
     * rebuild) and a set of drawn columns' stored entries (compared by reference, 7a: a validation and a revert each make a new
     * entry), and counts the builds.
     */
    public static final class Cache {
        private @Nullable List<?> key = null;
        private List<Object> entries = null;
        private PlantSheet sheet = EMPTY;
        private @Nullable CompoundTag saved;
        private int builds;

        public PlantSheet get(List<?> key, List<?> entries, java.util.function.Supplier<PlantSheet> build) {
            if (!key.equals(this.key) || !same(entries)) {
                sheet = build.get();
                saved = null;
                builds++;
                this.key = List.copyOf(key);
                this.entries = new ArrayList<>(entries);
            }
            return sheet;
        }

        public PlantSheet get(List<?> key, java.util.function.Supplier<PlantSheet> build) {
            return get(key, List.of(), build);
        }

        private boolean same(List<?> next) {
            if (entries == null || entries.size() != next.size()) return false;
            for (int i = 0; i < next.size(); i++) if (entries.get(i) != next.get(i)) return false;
            return true;
        }

        public int builds() {
            return builds;
        }

        /** The last built sheet's tag ({@link PlantSheet#save}), written once a build: shared by the views, never written after. */
        public CompoundTag saved() {
            if (saved == null) saved = sheet.save();
            return saved;
        }

        /** The sheet last built. */
        public PlantSheet sheet() {
            return sheet;
        }
    }
}
