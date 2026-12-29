package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;

import java.util.*;
import org.jetbrains.annotations.Nullable;
import java.util.function.Predicate;

/**
 * The operator's view: the menus that asked for it, each controller's status and the last
 * publication a menu replays on opening. A publication is built only at a cadence and only for open
 * menus.
 */
final class ControlPublication {
    /** A cached publication; a console's plotted histories copied at its cadence with the online tick of their newest sample (brief 11). */
    /** A console's snapshot with what its pages read: the topology it was built at, the columns' views, the trend histories, and its plant sheet (null for none). */
    private record Published(CompoundTag view, long topology, Map<Long, byte[]> columns, Map<UUID, float[]> history, long trendTick,
                             @Nullable PlantSheet sheet, Map<String, CompoundTag> streams) {}

    private final FluidWorldAuthority world;
    private final ControlFacts facts;
    private final ControlHosts hosts;
    /** Each console's plant sheet, kept until its revisions move (brief 13). */
    private final Map<UUID, PlantSheet.Cache> plants = new HashMap<>();
    private final Set<ControlPanelMenu> watchers =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<UUID, Published> published = new HashMap<>();
    private final Map<UUID, DcsDisplay> displays = new HashMap<>();
    private final Map<UUID, String> status = new HashMap<>();
    /** A level loop's last decision, null without one. */
    private final java.util.function.Function<UUID, ControlService.LevelDecision> levels;
    /** Each box program's block outputs at its last scan ({@code ControlLaw#values}), null before its first. */
    private final java.util.function.Function<UUID, Map<String, com.wormzjl.icheme.science.control.Signal[]>> values;
    /** The write in force on a handle ({@code ControlLaw#inForce}), for a faceplate's Output (brief 10). */
    private final java.util.function.Function<ControlOutput, ProgramRun.Put> inForce;
    private final TrendStore trends;
    /** The raised alarms and their acknowledged state (brief 15). */
    private final ControlAlarms alarms;
    /** The island that owns a device ({@code registry.owner}, as {@link ControlService#owners} wires it), null for none. */
    private final java.util.function.LongFunction<Long> owners;
    /** The display walls' watchers and their cached views (brief 20). */
    private final WallFeed walls = new WallFeed();
    /** Sends a wall's view to a player ({@code ControlNetwork.WallDisplay}). */
    private WallFeed.Sender wallSender = (player, wall, view) -> {};

    ControlPublication(FluidWorldAuthority world, ControlFacts facts, ControlHosts hosts,
                       java.util.function.Function<UUID, Map<String, com.wormzjl.icheme.science.control.Signal[]>> values,
                       java.util.function.Function<UUID, ControlService.LevelDecision> levels,
                       java.util.function.Function<ControlOutput, ProgramRun.Put> inForce, TrendStore trends, ControlAlarms alarms,
                       java.util.function.LongFunction<Long> owners) {
        this.alarms = alarms;
        this.owners = owners;
        this.world = world;
        this.facts = facts;
        this.hosts = hosts;
        this.values = values;
        this.levels = levels;
        this.inForce = inForce;
        this.trends = trends;
    }

    /** A box's name on the operator's screens where it has none of its own: {@code LC-} and its id's first eight digits. */
    static String controllerId(UUID id) {
        return "LC-" + id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    /**
     * The view of a box program's last scan (brief 5): for each block with outputs, {@code {block, out: [{v, good, dimension}]}}
     * in program order of {@code last}.
     */
    static ListTag values(Map<String, com.wormzjl.icheme.science.control.Signal[]> last) {
        var list = new ListTag();
        for (var e : last.entrySet()) {
            if (e.getValue().length == 0) continue;
            var block = new CompoundTag();
            block.putString("block", e.getKey());
            var out = new ListTag();
            for (var s : e.getValue()) {
                var v = new CompoundTag();
                v.putDouble("v", s.value());
                v.putBoolean("good", s.good());
                v.putString("dimension", s.dimension().name());
                out.add(v);
            }
            block.put("out", out);
            list.add(block);
        }
        return list;
    }

    /**
     * Which box holds each claim now (brief 5): each box of {@code panels} that is not {@code held}, in id order, by its claims
     * ({@link ControlService#claims}); the first holds a claim two hold.
     */
    static Map<ControlService.Claim, ControlFacts.Panel> holders(Collection<ControlFacts.Panel> panels, Set<UUID> held,
                                                                 java.util.function.LongPredicate stillPot) {
        var out = new HashMap<ControlService.Claim, ControlFacts.Panel>();
        panels.stream().filter(p -> !held.contains(p.id())).sorted(IdOrder.by(p -> p.id()))
                .forEach(p -> ControlService.claims(p, stillPot).forEach(claim -> out.putIfAbsent(claim, p)));
        return out;
    }

    /**
     * The handles a host offers, as an output entry of the view lists them (brief 5): each {@code {kind}}, and where a box holds
     * it now its {@code holder} id and {@code holderName} (its name, else its {@link #controllerId}); and its {@code mode}
     * (brief 7): {@code HAND} where no panel holds it (the registry setting acts), {@code AUTO} where its host's own built-in
     * controller does, {@code REMOTE} where a control box does (or another host's built-in controller).
     */
    static ListTag handles(List<ControlOutput> channels, Map<ControlService.Claim, ControlFacts.Panel> holders) {
        return handles(channels, holders, p -> p.settings().name().isBlank() ? controllerId(p.id()) : p.settings().name());
    }

    /** As {@link #handles(List, Map)}, each holder named by {@code names} (brief 8: a built-in controller by its host's label). */
    static ListTag handles(List<ControlOutput> channels, Map<ControlService.Claim, ControlFacts.Panel> holders,
                           java.util.function.Function<ControlFacts.Panel, String> names) {
        var list = new ListTag();
        for (var output : channels) {
            var tag = new CompoundTag();
            tag.putString("kind", output.kind().name());
            if (output.index() != 0) tag.putInt("index", output.index());
            var holder = holders.get(ControlService.Claim.of(output));
            if (holder != null) {
                tag.putUUID("holder", holder.id());
                tag.putString("holderName", names.apply(holder));
            }
            tag.putString("mode", mode(output, holder));
            list.add(tag);
        }
        return list;
    }

    /**
     * The Outputs rows of handles {@code offered} (brief 14, 6.4): each its {@code kind}, and its {@code word}: {@code held} with
     * the holder's bubble key ({@code holder}, its id) and ID ({@code holderId}, by {@code names}); else {@code worked} (column,
     * ratio) where something works it; else {@code hand} (its own setting acts).
     */
    static ListTag outputRows(List<ControlOutput> offered, Map<ControlService.Claim, ControlFacts.Panel> holders,
                              java.util.function.Function<ControlFacts.Panel, String> names, String worked) {
        var list = new ListTag();
        for (var output : offered) {
            var tag = new CompoundTag();
            tag.putString("kind", output.kind().name());
            if (output.index() != 0) tag.putInt("index", output.index());
            var holder = holders.get(ControlService.Claim.of(output));
            if (holder != null) {
                tag.putString("word", "held");
                tag.putString("holder", holder.id().toString());
                tag.putString("holderId", names.apply(holder));
            } else tag.putString("word", worked == null || worked.isEmpty() ? "hand" : worked);
            list.add(tag);
        }
        return list;
    }

    /**
     * The picked equipment's Outputs rows from the cached {@code hostOutputs} (brief 14): tile {@code key}'s hosts', or its part
     * {@code slot}'s devices'; null with nothing picked or a tile the sheet does not draw.
     */
    static @Nullable ListTag pickOutputs(CompoundTag hostOutputs, @Nullable PlantSheet sheet, String key, String slot) {
        var devices = pickedDevices(sheet, key, slot);
        if (devices == null) return null;
        var out = new ListTag();
        for (long h : devices)
            for (var row : hostOutputs.getList(Long.toString(h), Tag.TAG_COMPOUND)) {
                var copy = ((CompoundTag) row).copy();
                copy.putLong("host", h);
                out.add(copy);
            }
        return out;
    }

    /** The picked equipment's devices: tile {@code key}'s hosts, or its part {@code slot}'s; null with nothing picked or not drawn. */
    static @Nullable List<Long> pickedDevices(@Nullable PlantSheet sheet, String key, String slot) {
        if (sheet == null || key == null || key.isEmpty()) return null;
        for (var t : sheet.tiles()) {
            if (!t.key().equals(key)) continue;
            if (slot == null || slot.isEmpty()) return t.hosts();
            for (var p : t.parts()) if ((p.part() + ":" + p.index()).equals(slot)) return p.devices();
            return null;
        }
        return null;
    }

    /** A controller's ID as its bubble shows it: a built-in controller's its host's label, a box's {@link #controllerId}. */
    String bubbleId(ControlFacts.Panel p) {
        return p.hosted() ? label(p.host()) : controllerId(p.id());
    }

    /** Who holds handle {@code output}: {@code holder} null HAND, its host's own built-in controller AUTO, else REMOTE. */
    static String mode(ControlOutput output, ControlFacts.Panel holder) {
        if (holder == null) return "HAND";
        return holder.hosted() && holder.host() == output.host() ? "AUTO" : "REMOTE";
    }

    void watch(ControlPanelMenu menu) {
        watchers.add(menu);
        replay(menu);
    }

    void replay(ControlPanelMenu menu) {
        if (menu.wallSettings()) {
            menu.replay(wallSettingsView(facts, hosts, menu.panel(), menu.devicePage()));
            return;
        }
        var cached = published.get(menu.panel());
        if (cached != null) menu.replay(pageView(menu, cached));
    }

    void unwatch(ControlPanelMenu menu) {
        watchers.remove(menu);
    }

    /** Whether no menu and no wall's watcher asks for a publication. */
    boolean idle() {
        return watchers.isEmpty() && walls.idle();
    }

    /** Where a wall's view goes (the service's network send). */
    void wallSender(WallFeed.Sender sender) {
        wallSender = Objects.requireNonNull(sender);
    }

    DcsDisplay display(UUID source) {
        return displays.getOrDefault(source, DcsDisplay.DEFAULT);
    }

    void display(UUID source, DcsDisplay display) {
        displays.put(source, display);
    }

    /** Replays the linked terminal's cached publication when a client begins watching a wall. */
    boolean watchWall(UUID player, UUID wall) {
        return walls.watch(player, wall, id -> {
            var record = facts.panel(id);
            var source = hosts.wallSource(record);
            return linkedView(record, source, source == null ? null : published.get(source.id()));
        }, wallSender);
    }

    void unwatchWall(UUID player, UUID wall) {
        walls.unwatch(player, wall);
    }

    /** Drops the walls' watchers {@code keep} refuses (a player gone, or too far from the wall). */
    void retainWalls(java.util.function.BiPredicate<UUID, UUID> keep) {
        walls.retain(keep);
    }

    void status(UUID panel, String state) {
        status.put(panel, state);
    }

    /** The plant sheet console {@code panel} last published (null for none): what its Open page may open (brief 14, 6.2). */
    @Nullable PlantSheet sheet(UUID panel) {
        var cached = published.get(panel);
        return cached == null ? null : cached.sheet();
    }

    /** Forgets a removed controller's status and cached publication. */
    void forget(UUID panel) {
        status.remove(panel);
        published.remove(panel);
        plants.remove(panel);
        displays.remove(panel);
        walls.forget(panel);
    }

    /** Adds the hosts each watched menu's bus reaches: the publication shows their readings. */
    void watchedHosts(Set<Long> needed) {
        for (var menu : watchers)
            if (!menu.wallSettings()) needed.addAll(hosts.busHosts(menu.panel()));
        for (var wall : walls.walls()) {
            var source = hosts.wallSource(facts.panel(wall));
            if (source != null) needed.addAll(hosts.busHosts(source.id()));
        }
    }

    void publish(Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings, Map<UUID, Sensor.Reading> displayReadings) {
        // Publication is only built for active requests. Opening a menu only replays this cache.
        watchers.removeIf(m -> !m.stillValid(m.player()) || m.player().containerMenu != m);
        var refreshed = new HashSet<UUID>();
        var streamIslands = new HashMap<Long, Optional<IslandCoordinator.Snapshot>>();
        var pipeDirections = new HashMap<Long, Map<Long, Integer>>();
        for (var menu : watchers) {
            var owner = menu.panel();
            if (menu.wallSettings()) {
                menu.publish(wallSettingsView(facts, hosts, owner, menu.devicePage()));
                continue;
            }
            if (refreshed.add(owner)) refresh(owner, sensors, readings, displayReadings, pipeDirections);
            var current = published.get(owner);
            if (menu.column() > 0) updateColumnView(current, menu.column());
            if (menu.dcs() && menu.dcsTab() == DcsView.Tab.FLOWSHEET) updateStream(current, menu.pickStream(), streamIslands);
            menu.publish(pageView(menu, current));
        }
        walls.publish(id -> facts.panel(id) == null || !facts.panel(id).isWall(), id -> {
            var wall = facts.panel(id);
            var source = hosts.wallSource(wall);
            if (source != null && refreshed.add(source.id())) refresh(source.id(), sensors, readings, displayReadings, pipeDirections);
            return linkedView(wall, source, source == null ? null : published.get(source.id()));
        }, wallSender);
    }

    /** Builds station {@code owner}'s snapshot and caches it with its columns' views, histories and plant sheet. */
    private void refresh(UUID owner, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings,
                         Map<UUID, Sensor.Reading> displayReadings, Map<Long, Map<Long, Integer>> pipeDirections) {
        var previous = published.get(owner);
        long topology = facts.topologyRevision();
        var selected = previous != null && previous.topology() == topology ? previous.columns() : new HashMap<Long, byte[]>();
        var view = snapshot(owner, sensors, readings, displayReadings);
        var plant = plants.get(owner);
        var sheet = plant == null ? null : plant.sheet();
        if (sheet != null) view.put("flowDirections", PlantStreamDetails.flowDirections(sheet, node ->
                pipeDirections.computeIfAbsent(node, id -> PlantStreamDetails.pipeDirections(world.islandShape(id)))));
        published.put(owner, new Published(view, topology, selected, trends.histories(owner), trends.newest(owner),
                sheet, new HashMap<>()));
    }

    /** Sample only requested streams during publication. Opening and browsing replay the resulting cached tag. */
    private void updateStream(Published current, String key, Map<Long, Optional<IslandCoordinator.Snapshot>> islands) {
        var sheet = current.sheet();
        if (sheet == null || key.isEmpty() || current.streams().containsKey(key)) return;
        for (var stream : sheet.streams()) {
            if (!stream.key().equals(key)) continue;
            var node = sheet.pipeNodes().get(stream.pipe());
            var island = node == null ? null : islands.computeIfAbsent(node, id -> Optional.ofNullable(world.acceptedIsland(id))).orElse(null);
            current.streams().put(key, PlantStreamDetails.sample(stream, island, world.components()));
            return;
        }
    }

    /** The wall displays the source DCS presentation over the last process publication. */
    private CompoundTag linkedView(ControlFacts.Panel wall, ControlFacts.@Nullable Panel source, @Nullable Published cached) {
        var view = new CompoundTag();
        if (source == null || cached == null) {
            view.putString("status", wall.wall().source() == null ? "not_linked" : source == null ? "no_link" : "waiting");
            return view;
        }
        var active = display(source.id());
        var root = cached.view();
        view.put("screen", active.screen());
        view.putUUID("source", source.id());
        // Keep the physical size and facing. Framing comes from the DCS viewport.
        var shape = wall.wall();
        view.put("wall", WallFacts.of(shape.facing(), shape.cols(), shape.rows())
                .set(WallFacts.Layout.SHEET_READINGS, "", List.of(), active.frame()).save());
        if (active.tab() == DcsView.Tab.FLOWSHEET) {
            for (var key : List.of("plant", "bubbles", "tileWords", "alarms", "flowDirections"))
                if (root.contains(key)) view.put(key, root.get(key));
            // The console's values (brief B): the readings it records, the strip at the wall's right.
            var values = values(root);
            if (!values.isEmpty()) view.put("values", values);
        }
        if (active.tab() == DcsView.Tab.TAGS || active.picking())
            DcsView.page(view, root.getList("tags", Tag.TAG_COMPOUND), active.kind(), active.find(), active.page());
        if (active.tab() == DcsView.Tab.TRENDS) {
            var trends = DcsView.trends(root.getList("trendInfo", Tag.TAG_COMPOUND), cached.history(), cached.trendTick(), active.span());
            view.put("trends", trends);
        }
        return view;
    }

    /**
     * A console's recorded readings as its Flowsheet page and a linked wall show them (brief B, the values): each chosen reading's
     * Tags row (its ID, name, value, unit, quality and span), in the order recorded; one gone with its {@code instance} only.
     */
    static ListTag values(CompoundTag root) {
        var list = new ListTag();
        for (var t : root.getList("trendInfo", Tag.TAG_COMPOUND))
            if (((CompoundTag) t).hasUUID("instance")) list.add(t.copy());
        return list;
    }

    /** The display's wiring options use topology facts and need no process publication. */
    static CompoundTag wallSettingsView(ControlFacts facts, ControlHosts hosts, UUID wallId, int requestedPage) {
        var view = new CompoundTag();
        var wall = facts.panel(wallId);
        if (wall == null || !wall.isWall() || facts.heldPanel(wallId)) return view;
        var selected = wall.wall().source();
        var candidates = new TreeSet<>(hosts.reached(wallId));
        if (selected != null) candidates.add(selected);
        var rows = new ListTag();
        for (var id : candidates) {
            var terminal = facts.panel(id);
            if (terminal == null || !terminal.dcs() || terminal.isWall() || terminal.hosted()
                    || !terminal.dimension().equals(wall.dimension())) continue;
            boolean linked = id.equals(selected);
            boolean reachable = hosts.canLinkWall(terminal, wall);
            if (!reachable && !linked) continue;
            var row = new CompoundTag();
            row.putUUID("id", id);
            row.putLong("position", terminal.position().asLong());
            row.putString("name", terminal.settings().name());
            row.putBoolean("linked", linked);
            row.putBoolean("reachable", reachable);
            rows.add(row);
        }
        int pages = pageCount(rows, 12);
        view.putLong("wallRevision", wall.revision());
        view.putBoolean("wallLinked", selected != null);
        view.putInt("displayPages", pages);
        view.putInt("displayPage", Math.min(requestedPage, pages - 1));
        view.put("wallLinks", page(rows, requestedPage, 12, row -> row.getBoolean("linked")));
        return view;
    }

    /**
     * Panel {@code p}'s name wherever it shows (brief 8): its own; an unnamed built-in controller its host's label ({@link
     * #label}); an unnamed box {@link #controllerId}.
     */
    String name(ControlFacts.Panel p) {
        var name = p.settings().name();
        return !name.isBlank() ? name : p.hosted() ? label(p.host()) : controllerId(p.id());
    }

    String label(long id) {
        var record = world.registrations().get(id);
        if (record == null) {
            var unit = world.shafts().unit(id);
            return unit == null ? "#" + id : unitLabel(unit.kind(), id);
        }
        if (record.device().control() instanceof FlowControl.ControlValve)
            return String.format(Locale.ROOT, "CV-%04d", id);
        if (record.device().kind()
                == com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.DIVERTER_VALVE)
            return String.format(Locale.ROOT, "DV-%04d", id);
        var heat = record.device().heat();
        if (heat != null)
            return String.format(
                    Locale.ROOT,
                    "%s-%04d / %s",
                    switch (heat.unit()) {
                        case EXCHANGER -> "HX";
                        case KETTLE -> "RB";
                        case AIR_COOLER -> "AC";
                        case FIRED_HEATER -> "FH";
                        case STILL -> "BS";
                        case PRIME_MOVER -> "GT";
                    },
                    id,
                    heat.side());
        // A device by what it is (batch 2026-12-12-dcs-boiler-lines): a pump P- and a compressor K-, a structure's or an
        // in-line one (brief 9's hosts, shown by label on a console's Loops page: brief 10); a shell boiler B-, a cooling
        // tower's basin CT-, a desalter or any other vessel V-; a steam turbine ST-, an ejector EJ-, a filter F-, a hand valve
        // HV-. A creative source or sink, a pipe: its kind and id.
        var spec = record.spec();
        var control = record.device().control();
        var kind = record.device().kind();
        String prefix = kind == com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.GENERATOR
                || kind == com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.VOID ? null
                : control instanceof FlowControl.Pump ? "P" : control instanceof FlowControl.Compressor ? "K"
                : control instanceof FlowControl.Machine m ? m.liquid() ? "P" : "K"
                : control instanceof FlowControl.Valve ? "HV"
                : switch (kind) {
                    case RESERVOIR -> spec.boiler() != null ? "B" : spec.tower() != null ? "CT" : "V";
                    case PUMP -> "P";
                    case COMPRESSOR -> "K";
                    case TURBINE -> "ST";
                    case EJECTOR -> "EJ";
                    case FILTER -> "F";
                    case VALVE -> "HV";
                    default -> null;
                };
        return prefix != null ? String.format(Locale.ROOT, "%s-%04d", prefix, id) : kind.name() + " #" + id;
    }

    /** A shaft unit's label (brief 8): a motor M-, a creative motor CM-, a steam turbine ST-, an engine CE-, a gas turbine GT-, a generator G-, else its kind. */
    static String unitLabel(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind kind, long id) {
        String prefix = switch (kind) {
            case MOTOR -> "M";
            case CREATIVE_MOTOR -> "CM";
            case STEAM_TURBINE -> "ST";
            case COMBUSTION_ENGINE -> "CE";
            case GAS_TURBINE -> "GT";
            case GENERATOR -> "G";
            default -> kind.name();
        };
        return String.format(Locale.ROOT, "%s-%04d", prefix, id);
    }

    static int pageCount(ListTag rows, int size) {
        return Math.max(1, (rows.size() + size - 1) / size);
    }

    static ListTag page(ListTag rows, int requested, int size, Predicate<CompoundTag> pinned) {
        int from = Math.clamp(requested, 0, pageCount(rows, size) - 1) * size;
        int to = Math.min(rows.size(), from + size);
        var page = new ListTag();
        for (int i = from; i < to; i++) page.add(rows.getCompound(i));
        if (pinned != null) {
            for (int i = 0; i < rows.size(); i++) {
                if (!pinned.test(rows.getCompound(i))) continue;
                if (i < from || i >= to) page.add(rows.getCompound(i));
                break;
            }
        }
        return page;
    }

    /** Copies small view fields and shares the immutable cached tags until menu serialization. */
    static CompoundTag without(CompoundTag root, String... excluded) {
        var view = new CompoundTag();
        var omitted = Set.of(excluded);
        for (var key : root.getAllKeys()) if (!omitted.contains(key)) view.put(key, root.get(key));
        return view;
    }

    /**
     * A box's row of a menu's page, its inputs and outputs left for the page to add: every row says whether the box holds a
     * program ({@code holdsProgram}); only the row of the box the menu shows ({@code shown}) carries the program and its values
     * (brief 5 item 23: a page of 32 full programs exceeds the client's NBT quota).
     */
    static CompoundTag row(CompoundTag record, @org.jetbrains.annotations.Nullable UUID shown) {
        var row = without(record, "inputs", "outputs");
        row.putBoolean("holdsProgram", record.contains("program", Tag.TAG_COMPOUND));
        if (!record.getUUID("id").equals(shown)) {
            row.remove("program");
            row.remove("values");
        }
        return row;
    }

    private CompoundTag pageView(ControlPanelMenu menu, Published cached) {
        var root = cached.view();
        var view = without(root, "controllers", "tags", "trendInfo", "trendRevision", "plant", "bubbles", "tileWords", "flowDirections");
        // The Flowsheet page (brief 13): the plant sheet and its instruments' values only while it shows; the recorded readings
        // (instance and ID) and the console's revision, the base of Record's and of a place's edit; a picked recorded reading's last
        // 30 minutes as the Trends page's form.
        if (menu.dcs() && menu.dcsTab() == DcsView.Tab.FLOWSHEET) {
            if (root.contains("plant")) view.put("plant", root.getCompound("plant"));
            if (root.contains("bubbles")) view.put("bubbles", root.getList("bubbles", Tag.TAG_COMPOUND));
            if (root.contains("tileWords")) view.put("tileWords", root.getList("tileWords", Tag.TAG_COMPOUND));
            if (root.contains("flowDirections")) view.put("flowDirections", root.getCompound("flowDirections"));
            var stream = cached.streams().get(menu.pickStream());
            if (stream != null) view.put("pickStream", stream);
            view.put("recorded", values(root));
            view.putLong("trendRevision", root.getLong("trendRevision"));
            var pick = menu.pick();
            if (pick != null) {
                var info = new ListTag();
                for (var t : root.getList("trendInfo", Tag.TAG_COMPOUND))
                    if (((CompoundTag) t).hasUUID("instance") && ((CompoundTag) t).getUUID("instance").equals(pick)) info.add(t);
                if (!info.isEmpty()) {
                    var trend = DcsView.trends(info, cached.history(), cached.trendTick(), DcsView.Span.THIRTY_MINUTES);
                    trend.putUUID("pick", pick);
                    view.put("pickTrend", trend);
                }
            }
            // The picked equipment's own channels and the instruments on it (5.4), from the Tags rows, while one is picked.
            if (!menu.pickTile().isEmpty() && cached.sheet() != null) {
                var picked = PlantReadings.of(cached.sheet(), menu.pickTile(), menu.pickSlot(), root.getList("tags", Tag.TAG_COMPOUND));
                if (picked != null) view.put("pickReadings", picked);
            }
            // Who holds each value a controller may set on it (brief 14, 6.4), from the cached rows, while one is picked.
            var outputs = pickOutputs(root.getCompound("hostOutputs"), cached.sheet(), menu.pickTile(), menu.pickSlot());
            if (outputs != null) view.put("pickOutputs", outputs);
            var devices = pickedDevices(cached.sheet(), menu.pickTile(), menu.pickSlot());
            if (devices != null) {
                var add = new ArrayList<Long>();
                for (long h : root.getLongArray("hostAdd")) if (devices.contains(h)) add.add(h);
                view.putLongArray("pickAdd", add);
            }
        }
        // A console's Tags page (brief 10): filtered and paged here from the cached list, only while the page is shown, or while
        // the Trends page's reading picker, which is the Tags table, is open (brief 11).
        if (menu.dcs() && (menu.dcsTab() == DcsView.Tab.TAGS || menu.dcsTab() == DcsView.Tab.TRENDS && menu.picking()))
            DcsView.page(view, root.getList("tags", Tag.TAG_COMPOUND), menu.tagKind(), menu.tagFind(), menu.tagPage());
        // Its Trends page (brief 11): the chosen readings' points over the menu's span, from the histories cached at the cadence.
        if (menu.dcs() && menu.dcsTab() == DcsView.Tab.TRENDS)
        {
            var trends = DcsView.trends(root.getList("trendInfo", Tag.TAG_COMPOUND), cached.history(), cached.trendTick(), menu.trendSpan());
            trends.putLong("revision", root.getLong("trendRevision"));
            view.put("trends", trends);
        }
        var controllers = root.getList("controllers", Tag.TAG_COMPOUND);
        int pageCount = pageCount(controllers, 32);
        view.putInt("controllerPages", pageCount);
        view.putInt("controllerPage", Math.clamp(menu.controllerPage(), 0, pageCount - 1));
        var visible = new ListTag();
        for (var tag : page(controllers, menu.controllerPage(), 32, null)) {
            var record = (CompoundTag) tag;
            var row = row(record, menu.box());
            var settings = ControlSettings.load(record.getCompound("settings"));
            var inputs = record.getList("inputs", Tag.TAG_COMPOUND);
            var outputs = record.getList("outputs", Tag.TAG_COMPOUND);
            int inputPages = pageCount(inputs, 64);
            int outputPages = pageCount(outputs, 64);
            row.putInt("inputPages", inputPages);
            row.putInt("outputPages", outputPages);
            row.putInt("inputPage", Math.clamp(menu.devicePage(), 0, inputPages - 1));
            row.putInt("outputPage", Math.clamp(menu.devicePage(), 0, outputPages - 1));
            row.put("inputs", page(inputs, menu.devicePage(), 64, input -> input.getUUID("id").equals(settings.sensor())));
            row.put("outputs", page(outputs, menu.devicePage(), 64, output -> output.getLong("id") == settings.output()));
            visible.add(row);
        }
        view.put("controllers", visible);
        var operation = cached.columns().get(menu.column());
        if (operation != null) {
            view.putLong("column", menu.column());
            view.putByteArray("operation", operation);
        }
        return view;
    }

    /**
     * Structural location only; a cached menu publication never loads a chunk or samples the
     * process.
     */
    /**
     * The mount of {@code mounts} an installed sensor's input stands on: its physical sensor's mount (a composition channel's
     * own key names the channel, {@code sample_tap#...}), else its key's; null where none is.
     */
    static Instrument.Mount mount(ControlInput sensor, List<Instrument.Mount> mounts) {
        String id = sensor.physical() != null ? sensor.physical().key().mount() : sensor.key().mount();
        return mounts.stream().filter(m -> m.id().equals(id)).findFirst().orElse(null);
    }

    private void sensorLocation(CompoundTag tag, ControlInput sensor) {
        if (sensor.physical() == null) {
            var binding = hosts.binding(sensor);
            if (binding != null) {
                tag.putLong("equipment", binding.host());
                var o = binding.origin();
                double[] point = null;
                if (sensor.role().startsWith("HEAT:")) {
                    String probe =
                            "temperature_" + sensor.role().substring(5).toLowerCase(Locale.ROOT);
                    point =
                            EquipmentInstruments.of(binding.shape()).probes().stream()
                                    .filter(p -> p.id().equals(probe))
                                    .map(EquipmentInstruments.Probe::centre)
                                    .findFirst()
                                    .orElse(null);
                }
                var position =
                        point == null
                                ? new BlockPos(o.x(), o.y(), o.z())
                                : BlockPos.containing(
                                        o.x() + point[0], o.y() + point[1], o.z() + point[2]);
                tag.putLong("position", position.asLong());
                tag.putBoolean("mountLocated", point != null);
                return;
            }
        }
        long identity = sensor.key().host();
        var host = world.instrumentHost(identity);
        var registration = world.registrations().get(identity);
        if (host != null && !host.pipe()
                || registration != null
                        && registration.device().kind()
                                != com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind
                                        .PIPE) tag.putLong("equipment", identity);
        if (host != null) {
            var mount = mount(sensor, Sensor.mounts(host, sensor.kind()));
            var cell =
                    mount == null
                            ? host.entity().getBlockPos()
                            : BlockPos.containing(mount.centre());
            tag.putLong("position", cell.asLong());
            tag.putBoolean("mountLocated", mount != null);
            return;
        }
        var port = hosts.port(identity);
        if (port != null) {
            tag.putLong("position", port.owner().asLong());
            return;
        }
        if (registration != null) {
            var p = registration.device().position();
            tag.putLong("position", new BlockPos(p.x(), p.y(), p.z()).asLong());
        }
    }

    /**
     * The raised alarms of the equipment on {@code owner}'s data bus (batch 2026-11-09-furnace-fuel-power): each alarm channel
     * raised, with its equipment's place; and (brief 15) the program alarms of the controllers it lists ({@link
     * ControlAlarms#raised}). Each row: {@code id}, {@code acknowledged}, {@code priority}, {@code label}; a channel's {@code
     * alarm} word, {@code instance} and {@code host}, a program alarm's {@code text} and {@code panel}. Not acknowledged first,
     * then by priority, then by label. Read from the readings this publication already took.
     */
    private ListTag alarms(UUID owner, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings) {
        var station = facts.panel(owner);
        boolean dcs = station != null && station.dcs();
        var raised = new ArrayList<>(alarms.raised(hosts.busHosts(owner), p -> p.equals(owner) || dcs && hosts.reaches(owner, p), sensors, readings));
        raised.sort(Comparator.comparing((ControlAlarms.Raised r) -> alarms.acknowledged(r)).thenComparingInt(ControlAlarms.Raised::priority)
                .thenComparing(ControlAlarms.Raised::label));
        var out = new ListTag();
        for (var r : raised) {
            var tag = new CompoundTag();
            tag.putUUID("id", r.id());
            tag.putBoolean("acknowledged", alarms.acknowledged(r));
            tag.putInt("priority", r.priority());
            tag.putString("label", r.label());
            if (r.program()) {
                tag.putString("text", r.words());
                tag.putUUID("panel", r.panel());
            } else {
                // Its instance and host: the Flowsheet page picks its bubble, else its host's tile (brief 13).
                tag.putUUID("instance", r.input().instance());
                tag.putLong("host", r.host());
                // A pollution monitor's one gas alarm reads 2 at GAS HIGH (WP10).
                tag.putString("alarm", r.words());
                sensorLocation(tag, r.input());
            }
            out.add(tag);
        }
        return out;
    }

    /** Marks reading row {@code row} of input {@code s} {@code stale} where its network is held: its value is the last committed interval's. */
    private void stale(CompoundTag row, ControlInput s) {
        if (world.readingHeld(s.source() > 0 ? s.source() : s.host())) row.putBoolean("stale", true);
    }

    /** A reading's row (brief 10): {@code instance}, {@code id}, {@code name}, {@code kind}, {@code unit}, its value and quality where it reads, {@code on}. */
    private CompoundTag tagRow(ControlInput s, Map<UUID, Sensor.Reading> readings) {
        var tag = new CompoundTag();
        tag.putUUID("instance", s.instance());
        tag.putString("id", s.tagId(facts));
        tag.putString("name", s.tagName());
        tag.putString("kind", s.kind().name());
        tag.putString("unit", Sensor.primaryUnit(s.kind()).name());
        var r = readings.get(s.instance());
        if (r != null) {
            tag.putDouble("value", r.value());
            tag.putString("unit", r.unit().name());
            tag.putString("quality", r.availability().name());
            // The instrument's span where it has one (a level's height): a console's value draws its bar (brief B).
            if (r.span() > 0) tag.putDouble("span", r.span());
            stale(tag, s);
        }
        var location = new CompoundTag();
        sensorLocation(location, s);
        if (location.contains("equipment", Tag.TAG_LONG)) tag.putString("on", label(location.getLong("equipment")));
        // Where it reads (brief 13: the Flowsheet's picked equipment lists its own channels by these).
        tag.putLong("host", s.key().host());
        tag.putString("channel", s.key().mount());
        return tag;
    }

    /**
     * A console's chosen readings' rows (brief 11), in their order: a reading its bus reaches as the Tags page's row; one no
     * longer reached without its value (no data link); one gone with its {@code instance} only.
     */
    private ListTag trendInfo(ControlFacts.Panel station, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings) {
        var list = new ListTag();
        var reached = station.trends().isEmpty() ? Set.<Long>of() : hosts.visibleHosts(station.id());
        for (var id : station.trends()) {
            var s = sensors.get(id);
            CompoundTag row;
            if (s == null) {
                row = new CompoundTag();
                row.putUUID("instance", id);
            } else {
                row = tagRow(s, reached.contains(s.key().host()) ? readings : Map.of());
            }
            list.add(row);
        }
        return list;
    }

    /**
     * The settings an air cooler's own controller shows: until an input is chosen, the cooler's own outlet-temperature target
     * supplies the unit and value. A cooler in another mode has no temperature target, so the controller's own settings show, as
     * any controller's with no input does (D10: no invented target).
     */
    static ControlSettings displaySettings(ControlSettings settings, @Nullable HeatUnit heat) {
        if (heat == null || heat.unit() != HeatSides.Unit.AIR_COOLER || settings.sensor() != null
                || heat.control().mode() != HeatUnit.Mode.OUTLET_TEMPERATURE)
            return settings;
        return new ControlSettings(settings.name(), settings.enabled(), null, settings.output(),
                Sensor.Unit.KELVIN, heat.control().target(), settings.action(), settings.hand());
    }

    private CompoundTag snapshot(
            UUID owner,
            Map<UUID, ControlInput> sensors,
            Map<UUID, Sensor.Reading> readings,
            Map<UUID, Sensor.Reading> displayReadings) {
        var root = new CompoundTag();
        var controllers = new ListTag();
        var station = facts.panel(owner);
        if (station == null) return root;
        var connected = hosts.reached(owner);
        var visible =
                facts.panels().stream()
                        .filter(
                                p ->
                                        !p.dcs()
                                                && (p.id().equals(owner)
                                                        || station.dcs()
                                                                && hosts.within(connected, p.id())))
                        .sorted(Comparator.comparing(p -> p.position().toShortString()))
                        .toList();
        // Who holds each handle now, for the pickers' "held by" (brief 5); a built-in controller that yields to a box holds none.
        java.util.function.LongPredicate stillPot = host -> {
            var r = world.registrations().get(host);
            return r != null && r.device().stillPot();
        };
        var holders = holders(facts.panels(), ControlService.stopped(facts.panels(), facts.heldPanels(), stillPot, hosts::hostsController), stillPot);
        // Who reads each tag, for a console's Tags page (brief 10): once a snapshot, from the facts.
        var readBy = station.dcs() ? DcsView.readBy(facts.panels(), this::name) : Map.<UUID, List<String>>of();
        if (station.dcs() && !station.trends().isEmpty()) root.put("trendInfo", trendInfo(station, sensors, displayReadings));
        // The console's revision, the base of its Trends page's edit (brief 11).
        if (station.dcs()) root.putLong("trendRevision", station.revision());
        // The pickers' bases, once a snapshot (brief 23): every input with its label, sorted by label, and every output a loop
        // may drive, by id; each box keeps those its bus reaches, in that order (a stable sort then a filter is the filter then
        // the sort).
        var labels = new HashMap<UUID, String>();
        List<ControlInput> allInputs = List.of();
        List<com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.Registration> allOutputs = List.of();
        if (!visible.isEmpty()) {
            for (var s : sensors.values()) labels.put(s.instance(), s.label(facts));
            allInputs = sensors.values().stream().sorted(Comparator.comparing(s -> labels.get(s.instance()))).toList();
            allOutputs = world.registrations().values().stream()
                    .filter(r -> !r.device().valvedSink()
                            && (r.device().control() instanceof FlowControl.ControlValve
                                    || r.device().heat() != null && r.device().heat().controllable()
                                    // A batch still's pot and a diverter valve (owner decisions O1, O2).
                                    || r.device().stillPot()
                                    || r.device().kind() == com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.DIVERTER_VALVE
                                    // An in-line pump or compressor (brief 9): its run and its set flow, as ControlOutputs lists them.
                                    || BuiltInHosts.mover(r.device().control(), !r.device().ports().isEmpty(), world.shafts().unitOf(r.device().id()))))
                    .sorted(Comparator.comparingLong(r -> r.device().id()))
                    .toList();
        }
        // An input's and an output's row is the same for every controller that reaches it: built once, shared by their lists
        // (batch 2026-12-23-codebase-optimization), and never written after.
        var inputRows = new HashMap<UUID, CompoundTag>();
        var driveRows = new HashMap<Long, CompoundTag>();
        var columnRows = new HashMap<Long, CompoundTag>();
        for (var p : visible) {
            // A box's saved record: its settings and, where it holds one, its program's saved form ("program").
            var row = p.save();
            var hostedDevice = p.hosted() ? world.registrations().get(p.host()) : null;
            if (hostedDevice != null) {
                var shown = displaySettings(p.settings(), hostedDevice.device().heat());
                if (shown != p.settings()) row.put("settings", shown.save());
            }
            row.putString("status", status.getOrDefault(p.id(), "WAITING"));
            row.putString("controllerId", p.hosted() ? label(p.host()) : controllerId(p.id()));
            // The handle the law resolves for the box's settings, by kind: "Open as diagram" draws the form's loop on it. Absent
            // where the law answers with a status instead (no heat outlet for that sensor, no control valve).
            var settings = p.settings();
            ControlOutput resolvedHandle = null;
            if (settings.output() != 0) {
                var registration = world.registrations().get(settings.output());
                var shaft = registration == null ? world.shafts().unit(settings.output()) : null;
                var sensor = settings.sensor() == null ? null : sensors.get(settings.sensor());
                var resolved = shaft != null ? ControlOutputs.drive(settings, sensor, shaft) : ControlOutputs.resolve(settings, sensor,
                        registration == null ? null : registration.device(), world.columnLoop(settings.output(), hosts.columnMaster(settings.output())));
                if (resolved != null) row.putString("handle", resolved.kind().name());
                // Whether check valves stand between the two: the page says when the loop acts.
                if (resolved != null && sensor != null && world.controlAcross(sensor.source(), actuator(resolved))) row.putBoolean("across", true);
                var decided = settings.enabled() ? levels.apply(p.id()) : null;
                if (decided != null && decided.lacking()) row.putBoolean("lacking", true);
                resolvedHandle = resolved;
            }
            if (p.program() != null) {
                var last = values.apply(p.id());
                if (last != null) row.put("values", values(last));
            }
            var hostIds = hosts.visibleHosts(p.id());
            var inputs = new ListTag();
            for (var s : allInputs) {
                if (!hostIds.contains(s.key().host())) continue;
                inputs.add(inputRows.computeIfAbsent(s.instance(), id -> inputRow(s, labels.get(id), readings.get(id))));
            }
            row.put("inputs", inputs);
            // A faceplate's data (brief 10), built from what this snapshot already holds: no program, no list added.
            if (station.dcs()) {
                CompoundTag sensorInput = null;
                for (var t : inputs)
                    if (settings.sensor() != null && ((CompoundTag) t).getUUID("id").equals(settings.sensor())) sensorInput = (CompoundTag) t;
                var face = p.program() != null ? DcsView.programFace(p.program().program())
                        : DcsView.loopFace(sensorInput, resolvedHandle == null ? null : inForce.apply(resolvedHandle));
                row.put("face", face);
            }
            var outputs = new ListTag();
            for (var r : allOutputs) {
                if (!hostIds.contains(r.device().id())) continue;
                outputs.add(driveRows.computeIfAbsent(r.device().id(), id -> outputRow(id, label(id), holders)));
            }
            // A drive and a generator the box reaches are outputs too (brief 8), and a built-in controller's own unit.
            for (long host : hostIds.stream().sorted().toList()) {
                var unit = world.registrations().containsKey(host) ? null : world.shafts().unit(host);
                if (unit == null || !BuiltInHosts.drive(unit.kind())) continue;
                outputs.add(driveRows.computeIfAbsent(host, id -> outputRow(id, label(id), holders)));
            }
            // A column's host is an output too (W6.3): a loop on it plans the column's feed rate.
            for (long host : hosts.columns(p.id())) {
                outputs.add(columnRows.computeIfAbsent(host, id -> outputRow(id, String.format(Locale.ROOT, "COL-%04d", id), holders)));
            }
            row.put("outputs", outputs);
            controllers.add(row);
        }
        root.put("controllers", controllers);
        root.put("alarms", alarms(owner, sensors, readings));
        if (station.dcs()) {
            columns(root, owner);
            converters(root, owner);
            root.put("tags", tags(owner, sensors, displayReadings, readBy));
            // The plant sheet (brief 13): built again only when the topology, what the bus reaches (the reached hosts and the
            // console's revision, which its places move) or a drawn column's stored assembly entry moves (7a), from cached data.
            var reached = hosts.visibleHosts(owner);
            var cache = plants.computeIfAbsent(owner, k -> new PlantSheet.Cache());
            // Its instruments (an installed sensor of a reached host, one a sensor) and the controllers it lists (5.3).
            var instruments = new ArrayList<PlantBubbles.Instrument>();
            var seenSensors = new HashSet<UUID>();
            for (var s : sensors.values())
                if (s.physical() != null && reached.contains(s.key().host()) && seenSensors.add(s.physical().instance()))
                    instruments.add(new PlantBubbles.Instrument(s.instance().toString(), s.tagId(facts), s.tagName(), s.key().host()));
            instruments.sort(Comparator.comparing(PlantBubbles.Instrument::key));
            var listed = new ArrayList<PlantBubbles.Controller>();
            for (var p : visible) {
                var settings = p.settings();
                var tags = new ArrayList<String>();
                var handles = new ArrayList<Long>();
                if (p.program() != null) PlantBubbles.program(p.program(), tags, handles);
                var sensor = settings.sensor() == null ? null : sensors.get(settings.sensor());
                listed.add(new PlantBubbles.Controller(p.id().toString(), p.hosted() ? label(p.host()) : controllerId(p.id()), name(p),
                        settings.sensor() == null ? null : settings.sensor().toString(), sensor == null ? null : sensor.tagId(facts), p.program() != null, tags, handles,
                        settings.output()));
            }
            // Built again when the control facts' topology, what the bus reaches, the console (its places), the listed controllers,
            // the drawn instruments or the fluid world it is made from (PlantSources.key) move, or a drawn column's stored entry is
            // another object (7a). The values themselves are the key, compared with equals: no hash decides a rebuild.
            var key = List.of(facts.topologyRevision(), List.copyOf(new java.util.TreeSet<>(reached)), station.revision(), List.copyOf(listed),
                    List.copyOf(instruments), PlantSources.key(world, owners, reached));
            var sheet = cache.get(key, PlantSources.entries(world, hosts, reached),
                    () -> {
                        var built = PlantSources.sheet(world, hosts, reached, this::label, station.places(), station.streams());
                        return built.with(PlantBubbles.of(built, instruments, listed, world::pipeIds));
                    });
            root.put("plant", cache.saved());
            // Whether a network of the plant drawn is held: what it shows stands since the network's last interval.
            root.putBoolean("held", reached.stream().anyMatch(world::readingHeld));
            // What the cached sheet does not hold, each publication: the movers' state words and the structures' names.
            root.put("tileWords", PlantSources.words(world, hosts, sheet));
            // Who holds each handle of every drawn host (brief 14, 6.4), so a replay reads the picked equipment's from the cache.
            var hostOutputs = new CompoundTag();
            var hostAdd = new ArrayList<Long>();
            var seenHosts = new HashSet<Long>();
            for (var t : sheet.tiles()) {
                var drawn = new ArrayList<>(t.hosts());
                for (var part : t.parts()) drawn.addAll(part.devices());
                for (long h : drawn) {
                    if (!seenHosts.add(h)) continue;
                    var offered = ControlOutputs.offered(world, hosts, h);
                    if (!offered.isEmpty()) hostOutputs.put(Long.toString(h), outputRows(offered, holders, this::bubbleId, hosts.workedBy(h)));
                    // A host that may hold its own controller and has none: the panel's Add controller.
                    if (hosts.hostsController(h) && facts.panel(ControlFacts.hosted(h)) == null) hostAdd.add(h);
                }
            }
            root.put("hostOutputs", hostOutputs);
            root.putLongArray("hostAdd", hostAdd);
            // The drawn instruments' values, every publication.
            var values = new ListTag();
            for (var b : sheet.bubbles()) {
                if (b.controller()) continue;
                var row = new CompoundTag();
                row.putString("key", b.key());
                var r = displayReadings.get(UUID.fromString(b.key()));
                if (r != null) {
                    row.putDouble("value", r.value());
                    row.putString("unit", r.unit().name());
                    row.putString("quality", r.availability().name());
                    var input = sensors.get(r.instance());
                    if (input != null) stale(row, input);
                }
                values.add(row);
            }
            root.put("bubbles", values);
        }
        return root;
    }

    /** The row of input {@code s}, labelled {@code label}, with its reading {@code r} (null: none), as every controller that reaches it lists it. */
    private CompoundTag inputRow(ControlInput s, String label, @Nullable Sensor.Reading r) {
        var in = new CompoundTag();
        in.putUUID("id", s.instance());
        in.putString("label", label);
        sensorLocation(in, s);
        in.putString("kind", s.kind().name());
        in.putString("unit", Sensor.primaryUnit(s.kind()).name());
        Sensor.secondaryUnit(s.kind()).ifPresent(u -> in.putString("secondUnit", u.name()));
        if (r != null) {
            in.putDouble("value", r.value());
            in.putDouble("secondary", r.secondary());
            in.putDouble("span", r.span());
            in.putString("quality", r.availability().name());
            stale(in, s);
            in.putString("unit", r.unit().name());
            if (r.secondaryUnit().isPresent())
                in.putString("secondUnit", r.secondaryUnit().get().name());
        }
        if (s.physical() == null && !BuiltInInputs.volumeAvailable(s))
            in.remove("secondUnit");
        return in;
    }

    /** The device in a network that a loop on handle {@code output} moves: a drive's casing, a column's feed valve, else the host; 0 for a handle whose law asks for no one process. */
    private long actuator(ControlOutput output) {
        return switch (output.kind()) {
            case VALVE_MASS_FLOW, VALVE_VOLUME_FLOW, VALVE_PRESSURE, MOVER_FLOW -> output.host();
            case DRIVE_FLOW, DRIVE_PRESSURE -> {
                var machine = world.shafts().machine(output.host());
                yield machine == null ? 0 : machine.fluid();
            }
            case COLUMN_FEED -> world.columnFeedValve(world.columnLoop(output.host(), hosts.columnMaster(output.host())));
            default -> 0;
        };
    }

    /** The row of output host {@code host}, labelled {@code label}: its handles and who holds each. */
    private CompoundTag outputRow(long host, String label, Map<ControlService.Claim, ControlFacts.Panel> holders) {
        var out = new CompoundTag();
        out.putLong("id", host);
        out.putString("label", label);
        out.put("handles", handles(ControlOutputs.channels(world, hosts, host), holders, this::name));
        return out;
    }

    /**
     * A console's Tags page list (brief 10): every reading of a host its bus reaches ({@code visibleHosts}), sorted by ID: its
     * {@code id}, {@code name}, {@code kind}, reading ({@code value}, {@code unit}, {@code quality}), {@code on} (its equipment's
     * label, absent on a pipe) and {@code readBy}. Cached with the snapshot; menus filter and page it ({@link DcsView#page}).
     */
    private ListTag tags(UUID owner, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings, Map<UUID, List<String>> readBy) {
        var hostIds = hosts.visibleHosts(owner);
        var rows = new ArrayList<CompoundTag>();
        for (var s : sensors.values()) {
            if (!hostIds.contains(s.key().host())) continue;
            var tag = tagRow(s, readings);
            var names = readBy.get(s.instance());
            if (names != null && !names.isEmpty()) tag.put("readBy", DcsView.names(names));
            rows.add(tag);
        }
        rows.sort(Comparator.comparing((CompoundTag t) -> t.getString("id")).thenComparing(t -> t.getString("name")));
        var list = new ListTag();
        list.addAll(rows);
        return list;
    }

    private void columns(CompoundTag root, UUID owner) {
        var list = new ListTag();
        for (long host : hosts.columns(owner)) {
            var master = hosts.columnMaster(host);
            var origin = new BlockPos(master.x(), master.y(), master.z());
            var tag = new CompoundTag();
            tag.putLong("id", host);
            tag.putString("label", String.format(Locale.ROOT, "COL-%04d", host));
            tag.putLong("position", origin.asLong());
            list.add(tag);
        }
        root.put("columns", list);
    }

    /** Retains a visited column's last published Operation view so returning can display it immediately. */
    private void updateColumnView(Published current, long host) {
        var selected = current.view().getList("columns", Tag.TAG_COMPOUND);
        if (selected.stream().noneMatch(tag -> ((CompoundTag) tag).getLong("id") == host)) {
            current.columns().remove(host);
            return;
        }
        var master = hosts.columnMaster(host);
        var level = master == null ? null : world.serverLevel(master.dimension());
        var view = level == null ? null : com.wormzjl.icheme.runtime.assembly.AssemblyService.operation(
                level, new BlockPos(master.x(), master.y(), master.z()), null);
        if (view != null) current.columns().put(host, com.wormzjl.icheme.network.AssemblyNetwork.encodeOperation(view));
        else current.columns().remove(host);
    }

    /**
     * A DCS's converter page (batch 2026-11-12-fluid-conversion, W4): every converter whose data socket its bus reaches,
     * with its next settings (those queued, else its facts), its rated flow, status, direction, booked rate, both tanks'
     * fills and its alarms. A read of facts and of the engine's cached views.
     */
    private void converters(CompoundTag root, UUID owner) {
        var list = new ListTag();
        for (long host : hosts.converters(owner)) {
            var u = world.converters().unit(host);
            var r = world.registrations().get(host);
            var next = world.converters().next(host);
            if (u == null || r == null || next == null) continue;
            var tag = new CompoundTag();
            tag.putLong("id", host);
            tag.putString("label", String.format(Locale.ROOT, "FC-%04d", host));
            tag.putBoolean("closed", u.closed());
            tag.putString("mode", next.mode().name());
            tag.putDouble("rate", next.rate());
            tag.putDouble("rated", com.wormzjl.icheme.science.equipment.EquipmentShape.converterRate(r.spec().volume()));
            tag.putDouble("deadband", next.deadband());
            var t = new ListTag();
            for (double v : next.thresholds()) t.add(net.minecraft.nbt.DoubleTag.valueOf(Double.isNaN(v) ? -1 : v));
            tag.put("thresholds", t);
            tag.putBoolean("pending", world.converters().queued(host));
            var status = world.converters().status(host);
            tag.putString("status", status == null ? "" : status.name());
            tag.putString("direction", world.converters().direction(host).name());
            var rate = world.converters().rate(host);
            tag.putDouble("booked", rate.litres());
            double fill = world.converterFill(host);
            tag.putDouble("icheme", Double.isNaN(fill) ? -1 : fill);
            tag.putDouble("forge", u.forgeFill());
            tag.putString("fluid", u.fluid());
            var rule = world.converters().matched(host);
            tag.putString("rule", rule == null ? "" : rule.id());
            tag.putLong("stored", u.stored());
            tag.putLong("capacity", u.capacity());
            var alarms = new ListTag();
            for (var a : world.converterAlarms(host)) alarms.add(net.minecraft.nbt.StringTag.valueOf(a.name()));
            tag.put("alarms", alarms);
            list.add(tag);
        }
        root.put("converters", list);
    }
}
