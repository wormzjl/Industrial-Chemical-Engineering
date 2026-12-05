package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.world.inventory.AlarmBeaconMenu;
import com.wormzjl.icheme.world.inventory.ControlMenuCommands;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.level.block.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.util.*;
import java.util.function.Consumer;

/**
 * Server-thread owner. Cable topology is structural; control and publication run only on engine
 * deadlines. The duties sit in package classes: {@link ControlHosts} (the equipment on the data
 * bus), {@link ControlLaw} (one controller's decision), {@link ControlPlans} (the setpoints the
 * engine reads) and {@link ControlPublication} (the operator's view). This class registers the
 * built wiring, queues operator edits and runs the cadence.
 */
public final class ControlService {
    public static final int CADENCE = 100;

    /**
     * A level controller's last decision, for a record (diagnostics only): the online tick it decided at, the tick of the
     * sample it read, its horizon (s, NaN when it held before any decision), whether it held the output in force on a
     * reading that had not advanced, and whether its balance used the volume booked through its actuator.
     */
    public record LevelDecision(long onlineTick, long sampleTick, double horizonSeconds, boolean held, boolean booked) {}

    private final FluidWorldAuthority world;
    private final ControlFacts facts;
    private final ControlHosts hosts;
    private final ControlLaw law;
    private final ControlPlans plans;
    private final ControlPublication publication;
    /** The alarm beacons (batch 2026-11-15-fluid-interfaces, W9). */
    private final ControlAlarms alarms;
    /** The display walls in the world (brief 20): their records follow the panels the players place and remove. */
    private final DisplayWalls walls;
    /** Initial choices for generated screens whose cables have yet to appear on the data bus. */
    private final Map<UUID, GeneratedScreenLink> generatedScreenLinks = new HashMap<>();
    private record GeneratedScreenLink(UUID source, long revision, long until) {}
    /** A console's plotted readings' history (brief 11): state, never saved. */
    private final TrendStore trends = new TrendStore();
    private long driveRevision = -1;
    private final ArrayDeque<Edit> edits = new ArrayDeque<>();
    /** The boxes an operator pressed a push block of at this cadence's edits: due at it (brief 5). */
    private final Set<UUID> pressed = new HashSet<>();
    /** The cadence's inputs, kept for the decision points until the next cadence (the bus changes only there); null before the first. */
    private Map<UUID, ControlInput> inputs;
    /** The islands that committed since the last decision point ({@link #committed}); the boxes on them are due there (brief 4). */
    private final Set<Long> committed = new HashSet<>();
    /** The island that owns a device ({@code registry.owner}); none until the world wires it. */
    private java.util.function.LongFunction<Long> owners = device -> null;
    /** Each box's last status, for the heartbeat rule ({@link ControlDue}). State, never saved. */
    private final Map<UUID, String> statuses = new HashMap<>();
    /** The boxes and the held boxes at the last cadence: a change makes every box due. */
    private Set<UUID> knownPanels = Set.of(), knownHeld = Set.of();
    private boolean started;
    private final ControlDue.Plant due = new ControlDue.Plant() {
        @Override
        public Long owner(long device) {
            return owners.apply(device);
        }

        @Override
        public boolean diverter(long host) {
            var r = world.registrations().get(host);
            return r != null && r.device().kind() == com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.DIVERTER_VALVE;
        }
    };

    /**
     * A queued edit of a box: its settings form, or (brief 3) its program change, or (brief 5) an operator's press of a push
     * block ({@code press}, its block id), which checks no revision. {@code holdOutput} (brief 15): a loop this settings edit
     * switches off keeps its output where its last write put it.
     */
    private record Edit(ControlPanelMenu menu, long sequence, UUID id, long revision, ControlSettings settings, Change program,
                        String press, List<UUID> trends, PlaceEdit place, boolean holdOutput, WallSet wall, StreamEdit stream) {
        Edit(ControlPanelMenu menu, long sequence, UUID id, long revision, ControlSettings settings, Change program, String press,
             List<UUID> trends, PlaceEdit place, boolean holdOutput, WallSet wall) {
            this(menu, sequence, id, revision, settings, program, press, trends, place, holdOutput, wall, null);
        }

        Edit(ControlPanelMenu menu, long sequence, UUID id, long revision, ControlSettings settings, Change program, String press,
             List<UUID> trends, PlaceEdit place, boolean holdOutput) {
            this(menu, sequence, id, revision, settings, program, press, trends, place, holdOutput, null);
        }

        Edit(ControlPanelMenu menu, long sequence, UUID id, long revision, ControlSettings settings, Change program, String press) {
            this(menu, sequence, id, revision, settings, program, press, null, null, false);
        }

        Edit(ControlPanelMenu menu, long sequence, UUID id, long revision, ControlSettings settings, Change program, String press, List<UUID> trends) {
            this(menu, sequence, id, revision, settings, program, press, trends, null, false);
        }

        /** A console's own edit: its chosen readings, a tile's place or a display wall's settings. */
        boolean console() {
            return trends != null || place != null || wall != null || stream != null;
        }
    }

    /**
     * A display wall's own settings (brief 20, {@code WallEdit}): its layout, title, readings in order and framed part of the
     * sheet (null: "Fit all"), as sent; checked at the cadence ({@link #wallRefusal}).
     */
    record WallSet(WallFacts.Layout layout, String title, List<UUID> readings, WallFacts.View view) {
        WallSet {
            Objects.requireNonNull(layout);
            Objects.requireNonNull(title);
            readings = List.copyOf(readings);
        }
    }

    /** A tile's place edit (brief 13): its key and place, or the key alone ({@code place} null) to give it back to the default. */
    record PlaceEdit(String key, ControlFacts.Place place) {}

    /** One independent name or route change, including its reset value (empty name or route). */
    record StreamEdit(String key, String name, List<ControlFacts.Place> route, List<ControlFacts.Place> expectedRoute) {
        boolean matches(Map<String, ControlFacts.StreamStyle> styles) {
            return expectedRoute == null || expectedRoute.equals(styles.getOrDefault(key, ControlFacts.StreamStyle.EMPTY).route());
        }
    }

    /** The answer to a console's trend edit with more readings than a console plots (brief 11). */
    public static final String TOO_MANY_READINGS = "TOO MANY READINGS";

    /** A program edit's program: {@code next}, null to drop it. */
    private record Change(ProgramFacts next) {}

    /**
     * A box's latest valid intent in one cadence (brief 3): its settings form (null: as saved) and, where a program edit set it,
     * its program (null: none, the simple form). The edits of one box in a cadence fold into one: each facet keeps its latest.
     */
    record Intent(ControlSettings settings, boolean programSet, ProgramFacts program, List<UUID> trends, List<PlaceEdit> places,
                  WallSet wall, Map<String, ControlFacts.StreamStyle> streams) {
        static final Intent NONE = new Intent(null, false, null, null, List.of(), null, null);

        Intent settings(ControlSettings next) {
            return new Intent(next, programSet, program, trends, places, wall, streams);
        }

        Intent program(ProgramFacts next) {
            return new Intent(settings, true, next, trends, places, wall, streams);
        }

        /** A console's chosen readings (brief 11): {@code next}, in the order chosen. */
        Intent trends(List<UUID> next) {
            return new Intent(settings, programSet, program, List.copyOf(next), places, wall, streams);
        }

        /** A console's tile place (brief 13), after the cadence's earlier ones. */
        Intent place(PlaceEdit next) {
            var all = new ArrayList<>(places);
            all.add(next);
            return new Intent(settings, programSet, program, trends, List.copyOf(all), wall, streams);
        }

        /** A display wall's settings (brief 20): the latest of the cadence. */
        Intent wall(WallSet next) {
            return new Intent(settings, programSet, program, trends, places, Objects.requireNonNull(next), streams);
        }

        Intent streams(Map<String, ControlFacts.StreamStyle> next) {
            return new Intent(settings, programSet, program, trends, places, wall, next);
        }

        /** Box {@code panel} after this intent, one revision on. */
        ControlFacts.Panel apply(ControlFacts.Panel panel) {
            var nextPlaces = panel.places();
            for (var p : places) nextPlaces = ControlFacts.Panel.placed(nextPlaces, p.key(), p.place());
            var out = panel.edit(settings != null ? settings : panel.settings(), programSet ? program : panel.program(),
                    trends != null ? trends : panel.trends(), nextPlaces, streams != null ? streams : panel.streams());
            return wall == null || !out.isWall() ? out : out.withWall(out.wall().set(wall.layout(), wall.title(), wall.readings(), wall.view()));
        }

        /**
         * Whether box {@code panel}'s loop or program forgets its state: its program changed, or, with no program, its loop's
         * sensor, output, action or switch did. A settings edit of a box with a program changes nothing that runs.
         */
        boolean forgets(ControlFacts.Panel panel) {
            if (programSet) return true;
            if (panel.program() != null || settings == null) return false;
            var before = panel.settings();
            return !Objects.equals(before.sensor(), settings.sensor())
                    || before.output() != settings.output()
                    || before.action() != settings.action()
                    || before.enabled() != settings.enabled();
        }
    }

    public ControlService(FluidWorldAuthority world, ControlFacts facts) {
        this.world = world;
        this.facts = facts;
        world.instruments().allSensors().stream()
                .sorted(IdOrder.by(s -> s.instance()))
                .forEach(facts::identify);
        hosts = new ControlHosts(world, facts);
        plans = new ControlPlans(world, this::savedSetpoints, world::onlineTick);
        law = new ControlLaw(world, hosts, plans);
        // The alarms first (brief 15): the publication lists what they raise; their names are the publication's.
        alarms = new ControlAlarms(world::serverLevel, facts, hosts, law::raised, this::name);
        publication = new ControlPublication(world, facts, hosts, law::values, law::inForce, trends, alarms, device -> owners.apply(device));
        walls = new DisplayWalls(facts, this);
        publication.wallSender((player, wall, view) -> {
            var record = facts.panel(wall);
            var level = record == null ? null : world.serverLevel(record.dimension());
            var to = level == null ? null : level.getServer().getPlayerList().getPlayer(player);
            if (to != null)
                net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(to,
                        new com.wormzjl.icheme.network.ControlNetwork.WallDisplay(record.position(), view, world.onlineTick()));
        });
    }

    /** The most display walls one player watches (brief 20). */
    public static final int WALLS_WATCHED = WallFeed.MAX;
    /** How far a watched wall's origin may be from its watcher at the watch, and while it watches, blocks. */
    static final double WALL_WATCH_REACH = 64, WALL_KEEP_REACH = 112;

    /**
     * A client's watch of the display walls at {@code watch} (their origins) and its letting go of those at {@code drop} (brief 20):
     * each a wall of the player's dimension within {@link #WALL_WATCH_REACH} blocks; its cached view goes at once, and one a
     * cadence. A read of the station's snapshot: no solve, no event, no forced update.
     */
    public void watchWalls(net.minecraft.server.level.ServerPlayer player, List<net.minecraft.core.BlockPos> watch, List<net.minecraft.core.BlockPos> drop) {
        var dimension = player.level().dimension().location().toString();
        for (var origin : drop) {
            var wall = wallAt(dimension, origin);
            if (wall != null) publication.unwatchWall(player.getUUID(), wall.id());
        }
        for (var origin : watch) {
            var wall = wallAt(dimension, origin);
            if (wall != null && player.distanceToSqr(origin.getCenter()) <= WALL_WATCH_REACH * WALL_WATCH_REACH)
                publication.watchWall(player.getUUID(), wall.id());
        }
    }

    private ControlFacts.Panel wallAt(String dimension, net.minecraft.core.BlockPos origin) {
        for (var p : facts.panels())
            if (p.isWall() && p.dimension().equals(dimension) && p.position().equals(origin)) return p;
        return null;
    }

    /** Whether player {@code player} still watches wall {@code wall}: online, in its dimension, within {@link #WALL_KEEP_REACH}. */
    private boolean keepsWatching(UUID player, UUID wall) {
        var record = facts.panel(wall);
        var level = record == null ? null : world.serverLevel(record.dimension());
        var p = level == null ? null : level.getServer().getPlayerList().getPlayer(player);
        return p != null && p.level() == level && p.distanceToSqr(record.position().getCenter()) <= WALL_KEEP_REACH * WALL_KEEP_REACH;
    }

    /**
     * Running column unit {@code unit}'s saved set points, null for none (control system brief 17: what a first write of its
     * set point is compared with).
     */
    private com.wormzjl.icheme.science.plant.column.Setpoints savedSetpoints(long unit) {
        var column = world.columnUnit(unit);
        return column != null && column.running() ? column.setpoints() : null;
    }

    /**
     * Column unit {@code unit}'s set points with the plans the controllers hold for it at the last cadence in place (brief 17),
     * from its saved {@code saved}; null for no plan. Throws {@link IllegalArgumentException} where the set points refuse a plan.
     */
    public com.wormzjl.icheme.science.plant.column.Setpoints columnSetpoints(long unit, com.wormzjl.icheme.science.plant.column.Setpoints saved) {
        var p = plans.columnPlans(unit);
        return p.isEmpty() ? null : ControlPlans.planned(saved, p);
    }

    /**
     * Column unit {@code unit}'s set points the controllers hold at the last cadence (brief 17, the page's line "Controller:"):
     * each plan in force, SI, by its Operation entry's key ({@link ControlPlans#entryKey}); empty for none, and empty where its saved
     * set points {@code saved} refuse the plans (the column runs on the saved ones: no plan in force, no line).
     */
    public Map<String, Double> columnHeld(long unit, com.wormzjl.icheme.science.plant.column.Setpoints saved) {
        // A column with no plan: nothing held, nothing allocated (brief 23).
        if (plans.columnPlans(unit).isEmpty()) return Map.of();
        try {
            columnSetpoints(unit, saved);
        } catch (IllegalArgumentException refused) {
            return Map.of();
        }
        var out = new java.util.HashMap<String, Double>();
        plans.columnPlans(unit).forEach((key, value) -> out.put(ControlPlans.entryKey(key), value));
        return out;
    }

    /** The plan the controllers hold for host {@code host}'s set point of kind {@code kind} (a converter's, a desalter's) at the last cadence, SI, NaN for none (brief 17). */
    public double setPlan(long host, ControlOutput.Kind kind) {
        var v = plans.setPlan(ControlOutput.of(host, kind));
        return v == null ? Double.NaN : v;
    }

    /** A controller's name on the operator's screens ({@link ControlPublication#name}). */
    private String name(ControlFacts.Panel p) {
        return publication.name(p);
    }

    /** Who reads each tag, by name (brief 10's {@code DcsView.readBy}): a composition channel's page warns before it changes (brief 12). */
    public Map<UUID, List<String>> tagReaders() {
        return DcsView.readBy(facts.panels(), publication::name);
    }

    /** The consoles that plot tag {@code tag} (brief 11's {@code Panel.trends}), by name, in name order. */
    public List<String> plottedOn(UUID tag) {
        return facts.panels().stream().filter(p -> p.trends().contains(tag)).map(publication::name).sorted().toList();
    }

    public ControlFacts facts() {
        return facts;
    }

    /** Restores the engine's hosts from the saved wiring once, on the server thread. */
    public void restoreSavedBindings() {
        hosts.restoreSavedBindings();
    }

    /** The firing the controllers set for still {@code pot} at the last cadence, NaN for none (owner decision O1). */
    /** The feed rate a control loop planned for column unit {@code unit} at the last cadence, mol/s, or NaN for none (W6.3). */
    public double columnFeed(long unit) {
        var v = plans.columnFeed(unit);
        return v == null ? Double.NaN : v;
    }

    public double stillFiring(long pot) {
        var v = plans.firing(pot);
        return v == null ? Double.NaN : v;
    }

    /** The reflux ratio the controllers set for still {@code pot} at the last cadence, NaN for none. */
    public double stillReflux(long pot) {
        var v = plans.reflux(pot);
        return v == null ? Double.NaN : v;
    }

    /** Cable sites whose chunk loaded, by dimension, each queued once until the re-alignment checks it (W5c C2). */
    private final Map<String, ArrayDeque<DataBus.Site>> cableQueue = new HashMap<>();
    private final Set<DataBus.Site> cableQueued = new HashSet<>();
    /** Controllers and consoles whose chunk loaded, by dimension, each queued once (W5c C3). */
    private final Map<String, ArrayDeque<UUID>> panelQueue = new HashMap<>();
    private final Set<UUID> panelQueued = new HashSet<>();

    /**
     * Queues the cables (W5c C2) and the controllers and consoles (C3) of chunk {@code chunk} of
     * {@code dimension} for the re-alignment (registry first).
     */
    public void loadedChunk(String dimension, long chunk) {
        for (var site : facts.cablesIn(dimension, chunk))
            if (cableQueued.add(site)) cableQueue.computeIfAbsent(dimension, k -> new ArrayDeque<>()).add(site);
        for (var id : facts.panelsIn(dimension, chunk))
            if (panelQueued.add(id)) panelQueue.computeIfAbsent(dimension, k -> new ArrayDeque<>()).add(id);
        // The alarm beacons (W9) share the controllers' queue: the re-alignment tells them apart by their facts.
        for (var id : facts.alarmsIn(dimension, chunk))
            if (panelQueued.add(id)) panelQueue.computeIfAbsent(dimension, k -> new ArrayDeque<>()).add(id);
    }

    /** The next controller or console of {@code dimension} the re-alignment checks, taken off its queue, or null. */
    public UUID nextPanel(String dimension) {
        var queue = panelQueue.get(dimension);
        if (queue == null) return null;
        var id = queue.poll();
        if (queue.isEmpty()) panelQueue.remove(dimension);
        if (id != null) panelQueued.remove(id);
        return id;
    }

    /** The next cable of {@code dimension} the re-alignment checks, taken off its queue, or null when none is queued. */
    public DataBus.Site nextCable(String dimension) {
        var queue = cableQueue.get(dimension);
        if (queue == null) return null;
        var site = queue.poll();
        if (queue.isEmpty()) cableQueue.remove(dimension);
        if (site != null) cableQueued.remove(site);
        return site;
    }

    /**
     * Immutable slice inputs. The original device settings remain facts and resume when the
     * controller is off.
     */
    public PassiveNetwork apply(PassiveNetwork graph) {
        return plans.apply(graph);
    }

    public void cable(DataBus.Cable cable) {
        facts.cable(cable);
    }

    public void removeCable(DataBus.Site site) {
        facts.removeCable(site);
    }

    public void loaded(ConduitBlockEntity cable) {
        var existing = facts.cable(cable.cable().site());
        if (existing != null) cable.configure(existing);
        else facts.cable(cable.cable());
        if (cable.getLevel() instanceof net.minecraft.server.level.ServerLevel server)
            com.wormzjl.icheme.world.level.block.LinePieces.queue(
                    server.getServer(), cable.cable().site());
    }

    public void loaded(PipeRackBlockEntity rack) {
        var wires =
                facts.cables().stream()
                        .filter(
                                c ->
                                        c.site().lane() > 0
                                                && c.site()
                                                        .dimension()
                                                        .equals(
                                                                rack.getLevel()
                                                                        .dimension()
                                                                        .location()
                                                                        .toString())
                                                && c.site().cell().equals(rack.getBlockPos()))
                        .toList();
        // Registry first (format 4, W5c C2): a lane whose fact holds no frame learns this cell's (a world saved
        // before), unless another lane of the cell holds another: then this is not the cell the facts know.
        var frame = com.wormzjl.icheme.world.level.block.PipeRackBlock.frame(rack.getBlockState());
        if (wires.stream().anyMatch(c -> c.frame() == null)
                && wires.stream().allMatch(c -> c.frame() == null || c.frame().equals(frame))) {
            var framed = new ArrayList<DataBus.Cable>();
            for (var c : wires) {
                var next = c.frame() == null ? c.withFrame(frame) : c;
                if (next != c) facts.cable(next);
                framed.add(next);
            }
            wires = framed;
        }
        rack.cables(wires);
        if (rack.getLevel() instanceof net.minecraft.server.level.ServerLevel server)
            for (var cable : wires)
                com.wormzjl.icheme.world.level.block.LinePieces.queue(
                        server.getServer(), cable.site());
    }

    public void loaded(ControlPanelBlockEntity box) {
        var dim = box.getLevel().dimension().location().toString();
        // An alarm beacon's facts hold the cell (W9): the controller there stays unregistered, as a beacon in a controller's cell.
        if (alarms.standsAt(dim, box.getBlockPos())) return;
        var panel =
                facts.panels().stream()
                        .filter(
                                p ->
                                        // A built-in controller stands in its host's cell: never taken for a box (brief 7).
                                        // A display wall's record is its panels', never a box's (brief 20).
                                        !p.hosted()
                                                && !p.isWall()
                                                && p.dimension().equals(dim)
                                                && p.position().equals(box.getBlockPos()))
                        .findFirst()
                        .orElse(null);
        if (panel == null) {
            // A copied block must never take over another controller's persistent identity.
            var id = facts.panel(box.identity()) == null ? box.identity() : UUID.randomUUID();
            panel =
                    new ControlFacts.Panel(
                            id, dim, box.getBlockPos(), box.dcs(), 0, ControlSettings.EMPTY);
            facts.panel(panel);
        }
        if (panel.dcs() != box.dcs())
            throw new IllegalStateException("Control panel kind differs from registered facts");
        var port = facts.port(panel.id());
        var mount = DataPorts.panel(box, panel.id());
        if (port == null) {
            port = mount;
            facts.port(port);
        } else {
            var refreshed = DataPorts.remount(port, mount, facts.wired(port.id()));
            if (!refreshed.equals(port)) {
                port = refreshed;
                facts.port(port);
            }
        }
        if (!panel.id().equals(box.identity()) || !port.equals(box.dataPort()))
            box.bind(panel.id(), port);
    }

    /** A fixed pollution monitor's load or placement (WP10): its socket and host, kept or made, and its channels listed. */
    public void loaded(PollutionMonitorBlockEntity monitor) {
        hosts.bindMonitor(monitor);
    }

    /** A removed pollution monitor: its socket leaves the facts (a cable to it stays, unwired) and its channels the bus. */
    public void removeMonitor(long host) {
        if (hosts.monitor(host) || hosts.port(host) != null) hosts.removeHost(host);
    }

    /** Rule 3 of the display walls (brief 20): whether a panel facing {@code facing} at {@code cell} would join two walls. */
    public boolean wallJoinsTwo(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos cell, net.minecraft.core.Direction facing) {
        return walls.joinsTwo(level, cell, facing);
    }

    /** A display panel placed at {@code cell}: the wall rules applied around it at once (structural, no engine event). */
    public void wallPlaced(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos cell) {
        walls.placed(level, cell);
    }

    /** The display panel facing {@code facing} at {@code cell} removed: the wall rules applied around it at once. */
    public void wallRemoved(
            net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos cell, net.minecraft.core.Direction facing) {
        walls.removed(level, cell, facing);
    }

    /** Wall record {@code id}'s check when a chunk of its rectangle loads (the re-alignment's turn; registry first). */
    public void checkWall(net.minecraft.server.level.ServerLevel level, UUID id) {
        walls.check(level, id);
    }

    /** A display panel's block entity loaded: it shows its record's place until its wall's check. */
    public void wallLoaded(com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity panel) {
        walls.loaded(panel);
    }

    /** Initial choice for a test-yard screen, with time for its registered cable path to settle. */
    public void pairGeneratedScreen(UUID screenId, UUID sourceId) {
        var screen = facts.panel(screenId);
        var source = facts.panel(sourceId);
        if (screen == null || !screen.isWall() || screen.wall().source() != null || source == null) return;
        if (!pairGeneratedScreen(screen, source))
            generatedScreenLinks.putIfAbsent(screenId, new GeneratedScreenLink(sourceId, screen.revision(), world.onlineTick() + 6L * CADENCE));
    }

    private boolean pairGeneratedScreen(ControlFacts.Panel screen, ControlFacts.Panel source) {
        if (!hosts.canLinkWall(source, screen)) return false;
        facts.panel(screen.linkWall(source.id()));
        IChemE.LOGGER.info("control_yard screen={} source={} paired", screen.id(), source.id());
        return true;
    }

    private void pairGeneratedScreens(long tick) {
        generatedScreenLinks.entrySet().removeIf(entry -> {
            var screen = facts.panel(entry.getKey());
            var pending = entry.getValue();
            var source = facts.panel(pending.source());
            if (screen == null || !screen.isWall() || screen.wall().source() != null
                    || screen.revision() != pending.revision() || source == null) return true;
            if (tick <= pending.until() && pairGeneratedScreen(screen, source)) return true;
            if (tick < pending.until()) return false;
            IChemE.LOGGER.warn("control_yard screen={} could not pair with station={}", screen.id(), source.id());
            return true;
        });
    }

    public void removePanel(UUID id) {
        facts.removePanel(id);
        law.forget(id);
        publication.forget(id);
        trends.forget(id);
        statuses.remove(id);
    }

    /** Wires the island that owns a device (the world's registry), for the commits' due rule (brief 4). */
    public void owners(java.util.function.LongFunction<Long> owner) {
        owners = Objects.requireNonNull(owner);
    }

    /**
     * Islands {@code islands} committed (the world's publication of a round, a registration, a restore or a topology change):
     * marks them only. The boxes they hold scan at the engine's next decision point ({@link #decide}).
     */
    public void committed(Collection<Long> islands) {
        if (!facts.panels().isEmpty()) committed.addAll(islands);
    }

    /**
     * The controllers' step at an engine decision point (brief 4): where islands committed since the last, every running box
     * on one of them scans, in id order, on the cadence's inputs and the committed readings, and the plans commit. Scans and
     * plans only: no edit, no topology change, no publication, no answer; one emptiness test where nothing committed. A box
     * that writes a diverter waits for the cadence ({@link ControlDue}).
     */
    public void decide() {
        if (committed.isEmpty()) return;
        var islands = Set.copyOf(committed);
        committed.clear();
        // Before the first cadence nothing has started: that cadence scans every box.
        if (inputs == null) return;
        var stops = stops();
        var boxes = ControlDue.atCommit(facts.panels(), stops.stopped(), inputs, islands, due);
        if (boxes.isEmpty()) return;
        var ids = new HashSet<UUID>();
        for (var panel : boxes) ids.add(panel.id());
        runControllers(inputs, readings(inputs, boxes, false), ids, false, stops);
    }

    // The alarm beacons (batch 2026-11-15-fluid-interfaces, W9): their duties are ControlAlarms'.
    public void loaded(AlarmBeaconBlockEntity beacon) {
        alarms.loaded(beacon);
    }

    public void removeAlarm(UUID id) {
        alarms.remove(id);
    }

    /** A hand's acknowledgement of beacon {@code id}, queued for the next cadence. */
    public boolean acknowledge(UUID id, Consumer<Boolean> outcome) {
        return alarms.acknowledge(id, outcome);
    }

    public void acknowledge(UUID id) {
        acknowledge(id, ignored -> {});
    }

    public void watch(AlarmBeaconMenu menu) {
        alarms.watch(menu);
    }

    public void unwatch(AlarmBeaconMenu menu) {
        alarms.unwatch(menu);
    }

    public void browse(AlarmBeaconMenu menu, int page) {
        menu.browse(page);
        alarms.replay(menu);
    }

    /** A beacon screen's settings, queued and revision-checked as a controller's. */
    public void edit(AlarmBeaconMenu menu, long sequence, UUID id, long revision, AlarmSettings settings) {
        alarms.edit(menu, sequence, id, revision, settings);
    }

    public void bind(InstrumentHosts.Host host) {
        hosts.bind(host);
    }

    public void bindColumn(EquipmentShellBlockEntity cell) {
        hosts.bindColumn(cell);
    }

    /** {@link ControlHosts#bindCreativeMotor}. */
    public void bindCreativeMotor(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, net.minecraft.core.Direction facing, ShaftUnit unit) {
        hosts.bindCreativeMotor(level, pos, facing, unit);
    }

    public void bindMotor(EquipmentShellBlockEntity cell, ShaftUnit unit) {
        hosts.bindMotor(cell, unit);
    }

    /** Binds a substation's data socket to its buffer unit (control system brief 18). */
    public void bindSubstation(EquipmentShellBlockEntity cell, com.wormzjl.icheme.runtime.fluid.BufferUnit unit) {
        hosts.bindSubstation(cell, unit);
    }

    /** Whether a controller loop planned control valve {@code valve}'s law at the last cadence (its signal comes over the loop's cables). */
    public boolean planned(long valve) {
        return plans.valve(valve) != null;
    }

    /** The input of a controller's valve plan, or its linked Simple loop selection while the first plan is pending. */
    public @org.jetbrains.annotations.Nullable String valveSensorLabel(long valve) {
        if (inputs == null) return null;
        var plan = plans.valve(valve);
        if (plan != null) {
            var active = inputs.get(plan.sensor());
            return inputPresent(active) && (active.host() == valve || hosts.connectedHosts(valve).contains(active.host()))
                    ? active.label(facts) : null;
        }

        var panel = facts.panel(ControlFacts.hosted(valve));
        if (panel == null || panel.program() != null || !panel.settings().enabled() || panel.settings().output() != valve)
            return null;
        var selected = inputs.get(panel.settings().sensor());
        return inputPresent(selected) && hosts.wired(panel.id(), selected.host()) ? selected.label(facts) : null;
    }

    private boolean inputPresent(ControlInput input) {
        return input != null && (input.physical() == null || world.instruments().sensors(input.host()).contains(input.physical()));
    }

    /** Connected physical host IDs, independent of chunk loading and menu subscriptions. */
    /** Shaft unit {@code unit}'s controller's order in force, or null: its own settings act (brief 8). */
    public DriveOrder order(long unit) {
        return plans.drive(unit);
    }

    public Set<Long> connectedHosts(long host) {
        return hosts.connectedHosts(host);
    }

    /**
     * A player opens the Control or Program tab of device {@code host} (brief 7, {@code control_host}): its own controller's
     * menu, the panel made where it is absent (disabled, the simple form, revision 0, acting on its host). A host that may not
     * hold a controller opens nothing. A menu change: no process update.
     */
    public void openHosted(net.minecraft.server.level.ServerPlayer player, long host, net.minecraft.core.BlockPos position) {
        // A running column's boundary valve opens nothing, as a valve its equipment works.
        if (!hosts.hostsController(host)) return;
        // A shaft unit (brief 8) is checked above; a valve by its law.
        var r = world.registrations().get(host);
        var dimension = player.level().dimension().location().toString();
        var panel = hostedPanel(facts, host, true, dimension, position);
        if (panel != null) ControlPanelMenu.openHosted(player, panel, r == null ? titleKey(world.shafts().unit(host)) : deviceTitleKey(r.device()));
    }

    /**
     * A console's Open page (brief 14, 6.2, {@code control_console_open}): tile {@code tile} (and {@code part}) of the plant sheet
     * the console last published opens the equipment's own page, as its block opens it, over the console's data cable; checked at
     * receipt, nothing queued. A refusal is the console's answer to {@code sequence}, a line on its status line. A menu change: no
     * process update.
     */
    public void consoleOpen(net.minecraft.server.level.ServerPlayer player, ControlPanelMenu menu, long sequence, String tile, String part, int unit) {
        var target = ConsoleOpens.target(publication.sheet(menu.panel()), tile, part, unit, h -> hosts.columnMaster(h) != null || hosts.converter(h));
        String refusal = target.refusal() != null ? target.refusal() : ConsoleOpens.open(world, player, target.device());
        if (refusal != null && menu.commands().begin(sequence)) menu.commands().answer(sequence, -1, refusal);
    }

    /**
     * A console's Add controller (brief 14, 6.4, {@code control_console_controller}): drawn host {@code host} that may hold one and
     * has none gets its own controller, made as {@link #openHosted} makes it (disabled, the simple form, acting on its host); the
     * next view shows it. A second press finds it there and makes no second. A refusal is the answer to {@code sequence}.
     */
    public void consoleController(ControlPanelMenu menu, long sequence, long host) {
        String refusal = ConsoleOpens.controller(publication.sheet(menu.panel()), host, menu.canEdit(), hosts.hostsController(host));
        if (refusal == null) {
            var r = world.registrations().get(host);
            var at = r != null ? r.device().position() : world.shafts().unit(host) != null ? world.shafts().unit(host).position() : null;
            if (at == null || hostedPanel(facts, host, true, at.dimension(), new net.minecraft.core.BlockPos(at.x(), at.y(), at.z())) == null)
                refusal = ConsoleOpens.GONE;
        }
        if (refusal != null && menu.commands().begin(sequence)) menu.commands().answer(sequence, -1, refusal);
    }

    /**
     * Host {@code host}'s own panel in {@code facts}, made where absent with default settings acting on its host; null where a
     * device of control {@code control} may not hold one ({@link ControlHosts#hostsController(Object)}).
     */
    static ControlFacts.Panel hostedPanel(ControlFacts facts, long host, Object control, String dimension, net.minecraft.core.BlockPos position) {
        return hostedPanel(facts, host, ControlHosts.hostsController(control), dimension, position);
    }

    /** {@link #hostedPanel(ControlFacts, long, Object, String, net.minecraft.core.BlockPos)} where {@code hostable} says whether the host may hold one (a shaft unit, brief 8). */
    static ControlFacts.Panel hostedPanel(ControlFacts facts, long host, boolean hostable, String dimension, net.minecraft.core.BlockPos position) {
        if (host <= 0 || !hostable) return null;
        var id = ControlFacts.hosted(host);
        var panel = facts.panel(id);
        if (panel == null) {
            var s = ControlSettings.EMPTY;
            panel = new ControlFacts.Panel(id, dimension, position, false, 0,
                    new ControlSettings(s.name(), false, null, host, s.unit(), s.target(), s.action()), null, host);
            facts.panel(panel);
        }
        return panel;
    }

    /** The hosted screen's title by host kind (brief 8): a valve's (null), a motor's, a turbine's, an engine's, a generator's. */
    static String titleKey(ShaftUnit unit) {
        String key = "gui.icheme.control.built_in";
        if (unit == null) return key;
        return key + switch (unit.kind()) {
            case STEAM_TURBINE, GAS_TURBINE -> ".turbine";
            case COMBUSTION_ENGINE -> ".engine";
            case GENERATOR -> ".generator";
            default -> ".motor";
        };
    }

    /** The hosted screen's title of a registered host (brief 9): a heat side's, a pump's, a compressor's; else a valve's. */
    static String deviceTitleKey(com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device device) {
        String key = "gui.icheme.control.built_in";
        if (device.heat() != null && !(device.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve)) return key + ".heat";
        return key + switch (device.control()) {
            case com.wormzjl.icheme.science.fluid.network.FlowControl.Pump p -> ".pump";
            case com.wormzjl.icheme.science.fluid.network.FlowControl.Compressor c -> ".compressor";
            default -> "";
        };
    }

    /**
     * What a heat side's or an in-line mover's screen shows of its own controller (brief 9, {@link ControlHosts#hostWord}): null
     * for another kind, "" where it may hold one now, else the word why not.
     */
    public String hostWord(long host) {
        return hosts.hostWord(host);
    }

    /** Whether host {@code host} may hold a controller of its own now ({@link ControlHosts#hostsController(long)}). */
    public boolean hostsController(long host) {
        return hosts.hostsController(host);
    }

    /**
     * The name of the controller whose order is in force on shaft unit {@code unit} (brief 8: the machine page's status), or
     * empty: none, or its own settings act.
     */
    public String holder(long unit) {
        // A shaft unit's order (brief 8), a heat side's or an in-line mover's (brief 9).
        boolean heat = plans.heat(unit) != null, mover = plans.mover(unit) != null;
        if (plans.drive(unit) == null && !heat && !mover) return "";
        var holders = ControlPublication.holders(facts.panels(), stopped(), this::stillPot);
        for (var kind : ControlOutput.Kind.values()) {
            if (!(heat ? kind.heat() : mover ? kind.mover() : kind.shaft())) continue;
            var holder = holders.get(Claim.of(ControlOutput.of(unit, kind)));
            if (holder != null) return publication.name(holder);
        }
        return "";
    }

    /**
     * The order a controller holds on heat side {@code side} (brief 9: an exchanger side's fitted bypass reads it where it
     * plans its valves, FluidWorldAuthority#operate), or null: its own control acts.
     */
    public com.wormzjl.icheme.runtime.fluid.HeatOrder heatOrder(long side) {
        return plans.heat(side);
    }

    /** The order a controller holds on in-line mover {@code device} (brief 9), or null: its own settings act. */
    public com.wormzjl.icheme.runtime.fluid.MoverOrder moverOrder(long device) {
        return plans.mover(device);
    }

    /** A removed device: its bindings, and its own controller (brief 7: a built-in controller leaves with its host). */
    public void removeHost(long host) {
        hosts.removeHost(host);
        if (host > 0 && facts.panel(ControlFacts.hosted(host)) != null) removePanel(ControlFacts.hosted(host));
    }

    public void watch(ControlPanelMenu menu) {
        publication.watch(menu);
    }

    public void unwatch(ControlPanelMenu menu) {
        publication.unwatch(menu);
    }

    public void edit(ControlPanelMenu menu, UUID id, long revision, ControlSettings settings) {
        edit(menu, menu.commands().nextRequest(), id, revision, settings);
    }

    public void edit(ControlPanelMenu menu, long sequence, UUID id, long revision, ControlSettings settings) {
        edit(menu, sequence, id, revision, settings, false);
    }

    /**
     * Box {@code id}'s settings edit (brief 15): with {@code holdOutput} ("keep the output") and no hand value sent, a loop the
     * edit leaves switched off keeps its output: from Auto its last write, already off its held value ({@link #capture}); a hand
     * value sent is checked at the cadence (NO DATA LINK, NO SUCH HANDLE, INVALID SETTINGS).
     */
    public void edit(ControlPanelMenu menu, long sequence, UUID id, long revision, ControlSettings settings, boolean holdOutput) {
        admit(new Edit(menu, sequence, id, revision, settings, null, null, null, null, holdOutput));
    }

    /**
     * Box {@code id}'s program edit as the wire carries it (brief 5): {@code program} its saved form, null to drop the program. A
     * tag that does not load is answered {@link #DAMAGED_PROGRAM} at once, never thrown.
     */
    public void programTag(ControlPanelMenu menu, long sequence, UUID id, long revision, CompoundTag program) {
        if (program == null) program(menu, sequence, id, revision, (ProgramFacts) null);
        else {
            var next = read(menu.commands(), sequence, revision, program);
            if (next != null) program(menu, sequence, id, revision, next);
        }
    }

    /** The answer to a program edit whose tag does not load. */
    public static final String DAMAGED_PROGRAM = "DAMAGED PROGRAM";

    /**
     * The program a wire's tag holds ({@link ProgramFacts#load}); where it does not load, null, and request {@code sequence} is
     * answered {@link #DAMAGED_PROGRAM} through {@code commands}.
     */
    static ProgramFacts read(ControlMenuCommands commands, long sequence, long revision, CompoundTag program) {
        try {
            return ProgramFacts.load(program);
        } catch (IllegalArgumentException damaged) {
            if (commands.begin(sequence)) commands.answer(sequence, revision, DAMAGED_PROGRAM);
            return null;
        }
    }

    /**
     * An operator's press of push block {@code block} of box {@code id}'s running program (brief 5): queued with the edits; at the
     * cadence it is pending in the box's memory and the box is due, answered {@code APPLIED}, or {@link ProgramRun#NO_SUCH_BLOCK}
     * where the box runs no program holding that push block.
     */
    public void press(ControlPanelMenu menu, long sequence, UUID id, String block) {
        admit(new Edit(menu, sequence, id, -1, null, null, block));
    }

    /**
     * Box {@code id}'s program edit (brief 3): {@code next} its new program, null to drop it (its settings act again). Queued
     * with the settings edits, in one queue, and checked and answered at the cadence as they are; at Apply the program must
     * compile against what the box's cables reach now, and hold each claim once.
     */
    public void program(ControlPanelMenu menu, long sequence, UUID id, long revision, ProgramFacts next) {
        admit(new Edit(menu, sequence, id, revision, null, new Change(next), null));
    }

    /**
     * A console's chosen readings (brief 11): {@code readings} in the order chosen, queued as the console's own edit and
     * checked and answered at the cadence as a settings edit is: CHANGED on a stale revision, NO DATA LINK for an added
     * reading its bus does not reach, TOO MANY READINGS past {@link ControlFacts.Panel#TRENDS}.
     */
    public void trends(ControlPanelMenu menu, long sequence, long revision, List<UUID> readings) {
        admit(new Edit(menu, sequence, menu.panel(), revision, null, null, null, List.copyOf(readings)));
    }

    /**
     * A display wall's own settings (brief 20, section 4.4): its layout, title, chosen readings and framed part ({@code view},
     * null for "Fit all"). Queued as the wall's own edit and answered at the cadence as a trend edit is ({@link #wallRefusal}).
     */
    public ControlFacts.@org.jetbrains.annotations.Nullable Panel wallSource(UUID wall) {
        return hosts.wallSource(facts.panel(wall));
    }

    public DcsDisplay display(UUID source) {
        return publication.display(source);
    }

    public void display(ControlPanelMenu menu, DcsDisplay display) {
        if (!menu.dcs() || menu.wallSettings() || !menu.stillValid(menu.player()) || display.tab() == DcsView.Tab.WALL) return;
        publication.display(menu.panel(), display);
    }

    /** Changes the display's own source selection without changing its DCS or the process. */
    public void linkWall(ControlPanelMenu menu, long sequence, UUID source, long revision, boolean linked) {
        var commands = menu.commands();
        if (!commands.begin(sequence)) return;
        var wall = facts.panel(menu.panel());
        String result = ColumnCommands.CHANGED;
        if (menu.canEditWall() && wall != null && wall.isWall() && commands.matches(wall.id(), revision, wall.revision())
                && (linked ? hosts.canLinkWall(facts.panel(source), wall) : wall.id().equals(source))) {
            UUID next = linked ? source : null;
            if (!Objects.equals(next, wall.wall().source())) {
                long before = wall.revision();
                wall = wall.linkWall(next);
                facts.panel(wall);
                commands.advanced(wall.id(), before, wall.revision());
            }
            result = ColumnCommands.APPLIED;
        }
        commands.answer(sequence, wall == null ? -1 : wall.revision(), result);
    }

    public void wall(ControlPanelMenu menu, long sequence, long revision, WallFacts.Layout layout, String title, List<UUID> readings,
                     WallFacts.View view) {
        admit(new Edit(menu, sequence, menu.panel(), revision, null, null, null, null, null, false, new WallSet(layout, title, readings, view)));
    }

    /**
     * A tile's place on a console's plant sheet (brief 13): {@code key} at {@code x}, {@code y}, or, with {@code reset}, given back
     * to the default rule. Queued as the console's own edit and answered as a trend edit is: CHANGED on a stale revision or a key
     * the sheet cannot hold.
     */
    public void place(ControlPanelMenu menu, long sequence, long revision, String key, boolean reset, int x, int y) {
        boolean valid = key != null && !key.isBlank() && key.length() <= ControlFacts.Panel.KEY_LENGTH
                && Math.abs(x) <= ControlFacts.Panel.REACH && Math.abs(y) <= ControlFacts.Panel.REACH;
        if (!valid) {
            if (menu.commands().begin(sequence)) menu.commands().answer(sequence, -1, ColumnCommands.CHANGED);
            return;
        }
        admit(new Edit(menu, sequence, menu.panel(), revision, null, null, null, null, new PlaceEdit(key, reset ? null : new ControlFacts.Place(x, y)), false));
    }

    /** Queue a stream's label or route for its console's next presentation. */
    public void stream(ControlPanelMenu menu, long sequence, long revision, String key, String name, List<ControlFacts.Place> route,
                       List<ControlFacts.Place> expectedRoute) {
        if (!ControlFacts.StreamStyle.validKey(key) || !(name == null
                ? ControlFacts.StreamStyle.validRoute(route) && (expectedRoute == null || ControlFacts.StreamStyle.validRoute(expectedRoute))
                : route == null && expectedRoute == null && ControlFacts.StreamStyle.validName(name))) {
            if (menu.commands().begin(sequence)) menu.commands().answer(sequence, -1, ColumnCommands.CHANGED);
            return;
        }
        admit(new Edit(menu, sequence, menu.panel(), revision, null, null, null, null, null, false, null,
                new StreamEdit(key, name, route == null ? null : List.copyOf(route),
                        expectedRoute == null ? null : List.copyOf(expectedRoute))));
    }

    /** Queues {@code edit}, or answers it at once: CHANGED where its menu may not edit that box, BUSY where the queue is full. */
    private void admit(Edit edit) {
        var menu = edit.menu();
        long sequence = edit.sequence();
        var id = edit.id();
        if (!menu.commands().begin(sequence)) return;
        var panel = facts.panel(id);
        // A console edits only its own chosen readings (brief 11); a box's settings, program or press never a console's.
        if (!menu.canEdit() || !accessible(menu.panel(), id) || panel == null || panel.dcs() != edit.console()
                || facts.heldPanel(id)) {
            menu.commands().answer(sequence, panel == null ? -1 : panel.revision(), ColumnCommands.CHANGED);
        } else if (edits.size() >= 4096) {
            menu.commands().answer(sequence, panel.revision(), ColumnCommands.BUSY);
        } else {
            edits.addLast(edit);
        }
    }

    /** Level controller {@code panel}'s last decision, or null: a read for a run's record. */
    public LevelDecision levelDecision(UUID panel) {
        return law.levelDecision(panel);
    }

    /** Admits a DCS command to the same per-column queue as inputs from the Assembly screen. */
    public void column(ControlPanelMenu menu, long sequence, ColumnCommands.Command command) {
        if (!menu.beginColumn(sequence)) return;
        var console = facts.panel(menu.panel());
        long host = command.host();
        var master = hosts.columnMaster(host);
        String refusal = null;
        if (console == null || !console.dcs() || !menu.dcs()) refusal = ColumnCommands.NOT_A_DCS;
        else if (!menu.canEdit()) refusal = ColumnCommands.CHANGED;
        else if (master == null || facts.heldPanel(console.id()) || !hosts.wired(console.id(), host))
            refusal = ColumnCommands.NO_DATA_LINK;
        else {
            var kind = switch (command.action()) {
                case START -> ColumnOperatorQueue.Action.START;
                case STOP -> ColumnOperatorQueue.Action.STOP;
                case APPLY -> ColumnOperatorQueue.Action.APPLY;
            };
            long instance = world.structureInstance(master);
            boolean admitted;
            if (kind == ColumnOperatorQueue.Action.APPLY) {
                admitted = AssemblyService.queueSetpoints(world, master, menu, command.values(),
                        () -> columnRefusal(console, master, instance, host),
                        result -> menu.answerColumn(sequence, host, result == null ? ColumnCommands.APPLIED : result));
            } else {
                admitted = world.queueColumnSwitch(master, kind, new ColumnOperatorQueue.RunSwitch(() -> {
                    String result = runColumn(console, master, instance, command);
                    return ColumnCommands.APPLIED.equals(result) ? null : result;
                }, result -> menu.answerColumn(sequence, host, result),
                        done -> world.afterColumnTransition(master, () -> {
                            menu.answerColumn(sequence, host, ColumnCommands.APPLIED);
                            done.run();
                        })));
            }
            if (!admitted) refusal = ColumnCommands.BUSY;
        }
        if (refusal != null) menu.answerColumn(sequence, host, refusal);
    }

    private String runColumn(ControlFacts.Panel console, PhysicalFluidTopology.Position master, long instance,
                             ColumnCommands.Command command) {
        String refusal = columnRefusal(console, master, instance, command.host());
        if (refusal != null) return refusal;
        if (command.action() == ColumnCommands.Action.START) {
            var column = world.column(master);
            if (column != null && column.running()) return ColumnCommands.APPLIED;
        }
        var level = world.serverLevel(master.dimension());
        return ColumnCommands.run(true, true, true, command, door(level, new BlockPos(master.x(), master.y(), master.z())));
    }

    private String columnRefusal(ControlFacts.Panel console, PhysicalFluidTopology.Position master, long instance, long host) {
        var current = facts.panel(console.id());
        boolean installed = current != null && current.dcs() && console.dimension().equals(current.dimension())
                && console.position().equals(current.position()) && !facts.heldPanel(console.id());
        if (!installed) return ColumnCommands.NOT_A_DCS;
        if (instance != world.structureInstance(master) || !master.equals(hosts.columnMaster(host))) return ColumnCommands.CHANGED;
        if (world.serverLevel(master.dimension()) == null || !hosts.wired(console.id(), host)) return ColumnCommands.NO_DATA_LINK;
        return null;
    }

    /** Admits DCS and local edits to the same converter queue at packet receipt. */
    public void converter(ControlPanelMenu menu, long sequence, ConverterCommands.Command command) {
        if (!menu.commands().begin(sequence)) return;
        long host = command.host();
        var converter = world.converters().unit(host);
        var registration = world.registrations().get(host);
        String refusal = menu.canEdit() ? converterAccess(menu.panel(), host) : ColumnCommands.CHANGED;
        if (refusal == null && (converter == null || converter.hopper() || registration == null)) refusal = "NO CONVERTER";
        if (refusal == null) {
            double rated = com.wormzjl.icheme.science.equipment.EquipmentShape.converterRate(registration.spec().volume());
            refusal = world.converters().queue(host, settings -> command.settings(settings).clamped(rated),
                    () -> converterAccess(menu.panel(), host),
                    result -> menu.commands().answer(sequence, -1, result == null ? ColumnCommands.APPLIED : result));
        }
        if (refusal != null) menu.commands().answer(sequence, -1, refusal);
    }

    private String converterAccess(UUID console, long host) {
        var station = facts.panel(console);
        if (station == null || !station.dcs()) return ColumnCommands.NOT_A_DCS;
        if (facts.heldPanel(console) || !hosts.converter(host) || !hosts.wired(console, host)) return ColumnCommands.NO_DATA_LINK;
        return null;
    }

    /** A DCS menu's choice of column page. Revisit cached pages without waiting for the engine. */
    public void selectColumn(ControlPanelMenu menu, long host) {
        menu.selectColumn(host);
        publication.replay(menu);
    }

    /**
     * A DCS screen's choice of box (brief 5 item 23): its view then carries that box's program and values. A box the menu does
     * not reach, or one that is gone, is ignored and the selection stays. A replay of the cached view, no process update.
     */
    public void selectBox(ControlPanelMenu menu, UUID id) {
        if (!menu.dcs()) return;
        menu.selectBox(selection(menu.box(), id, box -> facts.panel(box) != null && accessible(menu.panel(), box)));
        publication.replay(menu);
    }

    /** The box a menu shows after it asks for {@code asked}: that box where the menu reaches it, else {@code shown}. */
    static @org.jetbrains.annotations.Nullable UUID selection(@org.jetbrains.annotations.Nullable UUID shown, UUID asked,
                                                              java.util.function.Predicate<UUID> reaches) {
        return reaches.test(asked) ? asked : shown;
    }

    public void browse(ControlPanelMenu menu, int controllers, int devices) {
        menu.browse(controllers, devices);
        publication.replay(menu);
    }

    /**
     * A console's browse (brief 10): its pages, its tab and the Tags page's kind, find text and page; the Trends page's span and
     * whether its picker is open (brief 11); then a replay of cached data.
     */
    public void browse(ControlPanelMenu menu, int controllers, int devices, DcsView.Tab tab, DcsView.TagKind kind, String find, int tagPage,
                       DcsView.Span span, boolean picking, UUID pick, String pickTile, String pickSlot, String pickStream) {
        menu.browse(controllers, devices);
        if (menu.wallSettings()) {
            publication.replay(menu);
            return;
        }
        menu.dcs(tab == DcsView.Tab.WALL ? DcsView.Tab.FLOWSHEET : tab, kind, find, tagPage, span, picking, pick);
        menu.pickEquipment(pickTile, pickSlot);
        menu.pickStream(pickStream);
        publication.replay(menu);
    }

    private boolean accessible(UUID menuPanel, UUID id) {
        var owner = facts.panel(menuPanel);
        return owner != null && !facts.heldPanel(menuPanel)
                && (owner.id().equals(id) || owner.dcs() && hosts.reaches(owner.id(), id));
    }

    /**
     * One cadence, in order: the bus and the column members, the inputs, the queued edits, the
     * readings, the decisions of the boxes due at a cadence ({@link ControlDue}: every box where the
     * facts changed or at the first cadence, else those on the heartbeat), the setpoints the engine
     * reads, and the publication for open menus. A box on installed sensors decides at the decision
     * point after its islands commit ({@link #decide}).
     */
    public void tick(long tick) {
        if (tick % CADENCE != 0) return;
        if (generatedScreenLinks.isEmpty() && facts.panels().isEmpty() && publication.idle()
                && edits.isEmpty() && plans.isEmpty() && alarms.idle() && !trends.plots())
            return;
        restoreSavedBindings();
        long busRevision = hosts.busRevision();
        boolean busMoved = driveRevision != busRevision;
        if (busMoved) {
            driveRevision = busRevision;
            world.shafts().dataChanged();
        }
        hosts.refreshColumnMembers();
        var sensors = hosts.inputs();
        inputs = sensors;
        boolean edited = applyEdits(sensors);
        alarms.applyEdits(sensors);
        pairGeneratedScreens(tick);
        // Rules 2 and 4: an accepted edit, a box added or removed, the held set or the bus moved, or the first cadence.
        var panels = new HashSet<UUID>();
        for (var panel : facts.panels()) panels.add(panel.id());
        // A built-in controller that yields to a box (brief 7) does not run either: the set moving makes every box due.
        var stops = stops();
        var held = Set.copyOf(stops.stopped());
        boolean changed = !started || edited || busMoved || !panels.equals(knownPanels) || !held.equals(knownHeld);
        started = true;
        knownPanels = panels;
        knownHeld = held;
        var boxes = new ArrayList<>(ControlDue.atCadence(facts.panels(), held, sensors, statuses, changed, due));
        var ids = new HashSet<UUID>();
        for (var panel : boxes) ids.add(panel.id());
        // A box an operator pressed a push block of is due at this cadence too (brief 5).
        for (var id : pressed) {
            var panel = facts.panel(id);
            if (panel != null && ids.add(id) && ControlDue.running(panel, held.contains(id))) boxes.add(panel);
        }
        pressed.clear();
        // A console's plotted readings (brief 11): rings in line with the facts, their hosts read, one sample before the publication.
        trends.prepare(facts.panels(), hosts::visibleHosts);
        var readings = readings(sensors, boxes, true);
        var displayReadings = DcsView.displayReadings(sensors, readings);
        trends.sample(sensors, displayReadings, tick);
        runControllers(sensors, readings, ids, true, stops);
        alarms.run(sensors, readings);
        publication.retainWalls(this::keepsWatching);
        publication.publish(sensors, readings, displayReadings);
        alarms.publish(sensors, readings);
    }

    /** Applies the queued edits; whether one was accepted. */
    private boolean applyEdits(Map<UUID, ControlInput> sensors) {
        if (edits.isEmpty()) return false;
        var accepted = new ControlEditBatch<Intent>();
        while (!edits.isEmpty()) {
            var edit = edits.removeFirst();
            var panel = facts.panel(edit.id());
            var commands = edit.menu().commands();
            if (!accessible(edit.menu().panel(), edit.id()) || panel == null || panel.dcs() != edit.console() || facts.heldPanel(edit.id())
                    // A built-in controller whose host may no longer hold one (brief 7).
                    || panel.hosted() && !hosts.hostsController(panel.host())
                    || edit.press() == null && !commands.matches(edit.id(), edit.revision(), panel.revision())) {
                commands.answer(edit.sequence(), panel == null ? -1 : panel.revision(), ColumnCommands.CHANGED);
                continue;
            }
            if (edit.press() != null) {
                // An operator's press (brief 5): pending in the box's memory, the box due at this cadence.
                boolean held = panel.program() != null && law.press(panel, edit.press());
                if (held) pressed.add(panel.id());
                commands.answer(edit.sequence(), panel.revision(), held ? ColumnCommands.APPLIED : ProgramRun.NO_SUCH_BLOCK);
                continue;
            }
            var prior = accepted.settings(edit.id());
            if (prior == null) prior = Intent.NONE;
            if (edit.stream() != null) {
                var stream = edit.stream();
                var sheet = publication.sheet(panel.id());
                if (panel.isWall() || sheet == null || sheet.streams().stream().noneMatch(line -> line.key().equals(stream.key()))) {
                    commands.answer(edit.sequence(), panel.revision(), ColumnCommands.CHANGED);
                    continue;
                }
                var before = prior.streams() == null ? panel.streams() : prior.streams();
                if (!stream.matches(before)) {
                    commands.answer(edit.sequence(), panel.revision(), ColumnCommands.CHANGED);
                    continue;
                }
                var after = ControlFacts.Panel.styled(before, stream.key(), stream.name(), stream.route());
                if (after.size() > ControlFacts.Panel.STREAM_STYLES) commands.answer(edit.sequence(), panel.revision(), ColumnCommands.BUSY);
                else accepted.accept(edit.id(), panel.revision(), commands, edit.sequence(), prior.streams(after));
                continue;
            }
            if (edit.place() != null) {
                accepted.accept(edit.id(), panel.revision(), commands, edit.sequence(), prior.place(edit.place()));
                continue;
            }
            if (edit.wall() != null) {
                var refusal = wallRefusal(panel, edit.wall(), sensors, hosts.visibleHosts(panel.id()));
                if (refusal != null) commands.answer(edit.sequence(), panel.revision(), refusal);
                else accepted.accept(edit.id(), panel.revision(), commands, edit.sequence(), prior.wall(edit.wall()));
                continue;
            }
            if (edit.trends() != null) {
                var refusal = trendRefusal(panel, edit.trends(), sensors, hosts.visibleHosts(panel.id()));
                if (refusal != null) commands.answer(edit.sequence(), panel.revision(), refusal);
                else accepted.accept(edit.id(), panel.revision(), commands, edit.sequence(), prior.trends(edit.trends()));
                continue;
            }
            if (edit.program() != null) {
                // A program edit (brief 3): its program compiles against what the box reaches now and holds each claim once.
                var next = edit.program().next();
                var refusal = next == null ? null : ProgramRun.refusal(law, panel.id(), next, sensors, panel.blockLimit());
                if (refusal != null) commands.answer(edit.sequence(), panel.revision(), refusal);
                else accepted.accept(edit.id(), panel.revision(), commands, edit.sequence(), prior.program(next));
                continue;
            }
            var after = edit.settings();
            // A manual output (brief 15): a hand value sent is checked; an edit that asks keeps the output (capture). Both read
            // the panel as it stands (this cadence's earlier intent applied), before the run retains the box's writes.
            var standing = prior.apply(panel);
            if (after.hand() != null) {
                var refusal = handRefusal(law, standing, after);
                if (refusal != null) {
                    commands.answer(edit.sequence(), panel.revision(), refusal);
                    continue;
                }
            } else after = keepOutput(standing, after, edit.holdOutput(), plans.last(panel.id()));
            var sensor = sensors.get(after.sensor());
            if (after.enabled()
                    && (sensor == null
                            || !hosts.wired(panel.id(), sensor.key().host())
                            || !hosts.wired(panel.id(), after.output()))) {
                commands.answer(edit.sequence(), panel.revision(), ColumnCommands.NO_DATA_LINK);
                continue;
            }
            accepted.accept(edit.id(), panel.revision(), commands, edit.sequence(), prior.settings(after));
        }
        boolean[] any = {false};
        accepted.apply((id, intent) -> {
            var panel = facts.panel(id);
            if (intent.forgets(panel)) law.forget(id);
            // One revision for the cadence's intent; the cells of the blocks a new program keeps stay (ControlFacts.panel).
            facts.panel(intent.apply(panel));
            any[0] = true;
        });
        return any[0];
    }

    /**
     * Why panel {@code panel} (as it stands this cadence) may not hold settings {@code after}'s hand value (brief 15), or null: a
     * console or a panel with a program ({@link ProgramRun#INVALID_SETTINGS}), its output not on its cables ({@link
     * ProgramRun#NO_DATA_LINK}), a handle its output's host does not offer ({@link ProgramRun#NO_SUCH_HANDLE}), a value the
     * write refuses ({@link ProgramRun#INVALID_SETTINGS}). {@code plant}: {@code ControlLaw} on the world.
     */
    static String handRefusal(ProgramRun.Plant plant, ControlFacts.Panel panel, ControlSettings after) {
        if (panel.dcs() || panel.program() != null) return ProgramRun.INVALID_SETTINGS;
        var output = ControlOutput.of(after.output(), after.hand().kind());
        if (!plant.wired(panel.id(), after.output())) return ProgramRun.NO_DATA_LINK;
        if (!plant.channels(after.output()).contains(output)) return ProgramRun.NO_SUCH_HANDLE;
        if (ProgramRun.write(plant, output, after.hand().value(), output.dimension(), output.id(), panel.revision()) == null)
            return ProgramRun.INVALID_SETTINGS;
        return null;
    }

    /**
     * Settings edit {@code after} as applied (brief 15): sent switched off with {@code holdOutput} and no hand value, it keeps the
     * output ({@link #capture}); else it stands as sent. {@code holdOutput} means "keep the output", one rule for both cases. Where panel {@code standing} runs its loop in Auto on the output settings {@code after} keep (a switch
     * to Hand), its last write to that output's host ({@code last}, the box's writes from its last scan) as a hand value ({@link
     * ControlSettings.Hand#of}): the first write in {@code last} that is no run handle's, a run handle's only where it wrote no
     * other (a simple loop writes one such handle; a drive's mode follows the last of its speed, flow and pressure writes,
     * {@code ControlPlans.order}). Where {@code standing} is switched off on that output, its own hand value, so a second edit
     * sent before the view returns keeps what the first captured; null stays null (a released loop stays released). Null also
     * for another output, a program, no write, or a value a hand value refuses: the edit is a plain switch-off.
     */
    static ControlSettings keepOutput(ControlFacts.Panel standing, ControlSettings after, boolean holdOutput, Map<ControlOutput, HandleWrite> last) {
        if (!holdOutput || after.enabled() || after.hand() != null) return after;
        var kept = capture(standing, after, last);
        return kept == null ? after : after.withHand(kept);
    }

    /** The output {@link #keepOutput} keeps; see there. */
    static ControlSettings.Hand capture(ControlFacts.Panel standing, ControlSettings after, Map<ControlOutput, HandleWrite> last) {
        var before = standing.settings();
        if (standing.program() != null || before.output() != after.output()) return null;
        if (!before.enabled()) return before.hand();
        if (last == null) return null;
        Map.Entry<ControlOutput, HandleWrite> pick = null;
        for (var e : last.entrySet())
            if (e.getKey().host() == after.output() && (pick == null || !isRun(e.getKey().kind()) && isRun(pick.getKey().kind()))) pick = e;
        return pick == null ? null : ControlSettings.Hand.of(pick.getKey(), pick.getValue());
    }

    /** Whether {@code kind} is a run handle (a drive's, a generator's, an in-line mover's). */
    private static boolean isRun(ControlOutput.Kind kind) {
        return kind == ControlOutput.Kind.DRIVE_RUN || kind == ControlOutput.Kind.GENERATOR_RUN || kind == ControlOutput.Kind.MOVER_RUN;
    }

    /**
     * Why console {@code panel} may not plot {@code readings}, or null: more than {@link ControlFacts.Panel#TRENDS}, a
     * reading twice, or a reading added on none of the hosts its bus reaches ({@code visible}: {@code visibleHosts}, the hosts its Tags page lists). A
     * reading already plotted stays, reached or not, so a removal never fails on another reading's link.
     */
    static String trendRefusal(ControlFacts.Panel panel, List<UUID> readings, Map<UUID, ControlInput> sensors, Set<Long> visible) {
        if (readings.size() > ControlFacts.Panel.TRENDS) return TOO_MANY_READINGS;
        if (new HashSet<>(readings).size() != readings.size()) return ProgramRun.INVALID_SETTINGS;
        for (var reading : readings) {
            if (panel.trends().contains(reading)) continue;
            var sensor = sensors.get(reading);
            if (sensor == null || !visible.contains(sensor.key().host())) return ColumnCommands.NO_DATA_LINK;
        }
        return null;
    }

    /**
     * Why display wall {@code panel} may not take settings {@code set}, or null (brief 20, section 4.4): CHANGED where it is no
     * wall; TOO MANY READINGS past {@link WallFacts#READINGS}; INVALID SETTINGS for a reading twice or a title past {@link
     * WallFacts#TITLE}; NO DATA LINK for an added reading on no host its bus reaches ({@code visible}). A reading it shows
     * already stays, reached or not, as a plotted one does ({@link #trendRefusal}).
     */
    static String wallRefusal(ControlFacts.Panel panel, WallSet set, Map<UUID, ControlInput> sensors, Set<Long> visible) {
        if (!panel.isWall()) return ColumnCommands.CHANGED;
        if (set.readings().size() > WallFacts.READINGS) return TOO_MANY_READINGS;
        if (new HashSet<>(set.readings()).size() != set.readings().size() || set.title().length() > WallFacts.TITLE)
            return ProgramRun.INVALID_SETTINGS;
        for (var reading : set.readings()) {
            if (panel.wall().readings().contains(reading)) continue;
            var sensor = sensors.get(reading);
            if (sensor == null || !visible.contains(sensor.key().host())) return ColumnCommands.NO_DATA_LINK;
        }
        return null;
    }

    /** The Operation actions of the column at its saved {@code origin}. */
    private static ColumnCommands.Door door(ServerLevel level, BlockPos origin) {
        return new ColumnCommands.Door() {
            @Override
            public String start(long host) {
                return AssemblyService.start(level, origin);
            }

            @Override
            public void stop(long host) {
                AssemblyService.stop(level, origin);
            }

            @Override
            public String setpoints(long host, List<Double> values) {
                return AssemblyService.setpoints(level, origin, values);
            }
        };
    }

    /**
     * The readings the due {@code boxes} need and, at a {@code cadence}, the open menus and the beacons; nothing else (brief 4:
     * a decision point reads only its due boxes' hosts).
     */
    private Map<UUID, Sensor.Reading> readings(Map<UUID, ControlInput> sensors, List<ControlFacts.Panel> boxes, boolean cadence) {
        var readings = new HashMap<UUID, Sensor.Reading>();
        var needed = new HashSet<Long>();
        for (var panel : boxes)
            if (panel.program() != null) {
                // A running program reads the tags of its blocks the box's cables reach (brief 3); its settings do not act.
                for (var block : panel.program().program().blocks())
                    if (block instanceof com.wormzjl.icheme.science.control.Block.Tag tag) {
                        var s = sensors.get(tag.tag());
                        if (s != null && hosts.wired(panel.id(), s.key().host())) needed.add(s.key().host());
                    }
            } else if (!panel.holdsHand()) {
                // A held hand value (brief 15) reads nothing.
                var s = sensors.get(panel.settings().sensor());
                if (s != null && hosts.wired(panel.id(), s.key().host()))
                    needed.add(s.key().host());
            }
        if (cadence) {
            publication.watchedHosts(needed);
            alarms.neededHosts(sensors, needed);
            trends.neededHosts(sensors, needed);
        }
        // A pure read of accepted engine presentation; no replay invokes a solve or advances time. One viewer a call: the hosts
        // of one island share its presentation (brief 23).
        var views = new HashMap<Long, FluidView>();
        var viewer = world.viewer();
        for (long host : needed)
            for (var r :
                    world.instruments()
                            .sensorReadings(host, views.computeIfAbsent(host, viewer::apply)))
                readings.put(r.instance(), r);
        for (var input : sensors.values())
            if (input.physical() == null && needed.contains(input.host()))
                readings.put(
                        input.instance(),
                        // A pollution monitor's channel reads the installed pollution field (WP10).
                        BuiltInInputs.ofMonitor(input)
                                ? hosts.readMonitor(input, world.onlineTick())
                                : BuiltInInputs.read(input, world, hosts.binding(input), views, viewer));
        return readings;
    }

    /**
     * What a controller claims: its output, and for a batch still's pot the handle its action names (firing or reflux); a set
     * point its own handle's kind and index (control system brief 17: several of one host's set points each have a holder).
     */
    record Claim(long output, ControlSettings.Action handle, ControlOutput.Kind setpoint, int index) {
        /** A claim of host {@code output}, for a still's pot the handle {@code handle} names. */
        Claim(long output, ControlSettings.Action handle) {
            this(output, handle, null, 0);
        }

        /**
         * A program's claim of handle {@code output} (brief 3): a still's firing as INLET, its reflux as OUTLET; a column's,
         * converter's or desalter's set point by its kind and index, each its own (control system brief 17); else its host.
         */
        static Claim of(ControlOutput output) {
            if (output.kind().setpoint()) return new Claim(output.host(), null, output.kind(), output.index());
            return new Claim(output.host(), switch (output.kind()) {
                case STILL_FIRING -> ControlSettings.Action.INLET;
                case STILL_REFLUX -> ControlSettings.Action.OUTLET;
                default -> null;
            });
        }
    }

    private Claim claim(ControlSettings s) {
        var r = world.registrations().get(s.output());
        return new Claim(s.output(), r != null && r.device().stillPot() ? s.action() : null);
    }

    /** Whether host {@code host} is a batch still's pot. */
    private boolean stillPot(long host) {
        var r = world.registrations().get(host);
        return r != null && r.device().stillPot();
    }

    /**
     * What box {@code panel} claims while it is not held: an enabled program each of its handles' claims; else an enabled
     * loop its output's, for a still's pot ({@code stillPot}) with the handle its action names; else nothing.
     */
    static Set<Claim> claims(ControlFacts.Panel panel, java.util.function.LongPredicate stillPot) {
        if (panel.dcs()) return Set.of();
        if (panel.program() != null) {
            if (!panel.program().enabled()) return Set.of();
            var out = new LinkedHashSet<Claim>();
            for (var block : panel.program().program().blocks())
                if (block instanceof com.wormzjl.icheme.science.control.Block.Handle h) out.add(Claim.of(panel.program().handles().get(h.id())));
            return out;
        }
        var s = panel.settings();
        // A held hand value (brief 15) claims its handle as an enabled loop does: a still's firing and reflux two claims.
        if (panel.holdsHand()) return Set.of(Claim.of(ControlOutput.of(s.output(), s.hand().kind())));
        return s.enabled() ? Set.of(new Claim(s.output(), stillPot.test(s.output()) ? s.action() : null)) : Set.of();
    }

    /**
     * The built-in controllers that yield to a box (brief 7), each with the box it yields to: a hosted panel, not held, where a
     * box (no console, no hosted panel, not held) claims one of the claims the hosted panel holds on its own host. A program
     * yields whole. Two boxes, or two hosted panels of different hosts, on one claim stay a conflict; a hosted panel's claim
     * on another host's handle is a box's claim there and does not yield.
     */
    static Map<UUID, ControlFacts.Panel> yielding(Collection<ControlFacts.Panel> panels, Set<UUID> held, java.util.function.LongPredicate stillPot) {
        var boxes = new HashMap<Claim, ControlFacts.Panel>();
        panels.stream().filter(p -> !p.hosted() && !held.contains(p.id())).sorted(IdOrder.by(p -> p.id()))
                .forEach(p -> claims(p, stillPot).forEach(claim -> boxes.putIfAbsent(claim, p)));
        var out = new HashMap<UUID, ControlFacts.Panel>();
        if (boxes.isEmpty()) return out;
        for (var panel : panels)
            if (panel.hosted() && !held.contains(panel.id()))
                for (var claim : claims(panel, stillPot)) {
                    var box = claim.output() == panel.host() ? boxes.get(claim) : null;
                    if (box != null) {
                        out.put(panel.id(), box);
                        break;
                    }
                }
        return out;
    }

    /** The panels that do not run: the held ones and the built-in controllers that yield to a box ({@link #yielding}). */
    static Set<UUID> stopped(Collection<ControlFacts.Panel> panels, Set<UUID> held, java.util.function.LongPredicate stillPot) {
        return stopped(panels, held, stillPot, host -> true);
    }

    /**
     * The panels that do not run: the held ones, the built-in controllers whose host may not hold one now ({@link #reserved}),
     * and the built-in controllers that yield to a box ({@link #yielding}).
     */
    static Set<UUID> stopped(Collection<ControlFacts.Panel> panels, Set<UUID> held, java.util.function.LongPredicate stillPot,
                             java.util.function.LongPredicate hostable) {
        var reserved = reserved(panels, held, hostable);
        var out = new HashSet<>(held);
        out.addAll(reserved);
        out.addAll(yielding(panels, out, stillPot).keySet());
        return out.size() == held.size() ? held : out;
    }

    /**
     * The built-in controllers, not held, whose host may not hold one now ({@code hostable} false: equipment or a running
     * column came to work the valve). They do not run and hold no claim; they read OUTPUT RESERVED and run again when their
     * host may hold one again.
     */
    static Set<UUID> reserved(Collection<ControlFacts.Panel> panels, Set<UUID> held, java.util.function.LongPredicate hostable) {
        var out = new HashSet<UUID>();
        for (var panel : panels)
            if (panel.hosted() && !held.contains(panel.id()) && !hostable.test(panel.host())) out.add(panel.id());
        return out;
    }

    /** {@link #stopped} on the live facts. */
    private Set<UUID> stopped() {
        return stopped(facts.panels(), facts.heldPanels(), this::stillPot, hosts::hostsController);
    }

    /**
     * {@link #stopped} on the live facts with its parts, made once a cadence or a decision point and handed to
     * {@link #runControllers} (brief 23: it was made twice): the built-in controllers {@link #reserved}, those {@link #yielding}
     * with the box each yields to, and every panel that does not run.
     */
    private record Stops(Set<UUID> reserved, Map<UUID, ControlFacts.Panel> yielding, Set<UUID> stopped) {}

    private Stops stops() {
        var panels = facts.panels();
        var reserved = reserved(panels, facts.heldPanels(), hosts::hostsController);
        var stopped = new HashSet<>(facts.heldPanels());
        stopped.addAll(reserved);
        var yielding = yielding(panels, stopped, this::stillPot);
        stopped.addAll(yielding.keySet());
        return new Stops(reserved, yielding, stopped);
    }

    /** A yielding built-in controller's status: {@code HELD BY} the box's name, else its controller id. */
    static String heldBy(ControlFacts.Panel box) {
        var name = box.settings().name();
        return "HELD BY " + (name.isBlank() ? ControlPublication.controllerId(box.id()) : name);
    }

    /** How many boxes of {@code panels} that are not {@code held} claim each claim: more than one is a conflict. */
    static Map<Claim, Integer> claimCounts(Collection<ControlFacts.Panel> panels, Set<UUID> held, java.util.function.LongPredicate stillPot) {
        var counts = new HashMap<Claim, Integer>();
        for (var panel : panels)
            if (!held.contains(panel.id()))
                for (var claim : claims(panel, stillPot)) counts.merge(claim, 1, Integer::sum);
        return counts;
    }

    /**
     * Box {@code panel}'s saved program at this cadence (brief 3): its status line; its writes go to {@code next}. A program
     * holding a claim another box holds answers {@code OUTPUT CONFLICT} whole and does not scan; settings a law refuses
     * answer {@code INVALID SETTINGS}; both put each handle's plan in force again.
     */
    private String runProgram(ControlFacts.Panel panel, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings,
                              Map<Claim, Integer> claims, Map<ControlOutput, HandleWrite> next) {
        boolean conflict = false;
        for (var claim : claims(panel, this::stillPot)) conflict |= claims.getOrDefault(claim, 0) > 1;
        ProgramRun.Result result;
        boolean scanned = false;
        if (conflict) result = law.hold(panel, ProgramRun.OUTPUT_CONFLICT);
        else
            try {
                result = law.run(panel, sensors, readings, facts.cells(panel.id()));
                scanned = true;
            } catch (IllegalArgumentException invalid) {
                result = law.hold(panel, ProgramRun.INVALID_SETTINGS);
            }
        next.putAll(result.writes());
        var state = result.status();
        for (var e : result.writes().entrySet())
            if (e.getValue() instanceof HandleWrite.Outlet outlet) {
                var refused = world.divert(e.getKey().host(), outlet.outlet());
                if (refused != null) state += " · " + refused.toUpperCase(Locale.ROOT);
            }
        // The cells are facts: the store is dirty only where a scan changed them.
        if (scanned) facts.cells(panel.id(), ProgramRun.cells(panel.program(), result.memory()));
        return state;
    }

    /**
     * Box {@code panel}'s loop, its settings' form, at one scan: its status line; its write goes to {@code next}. A loop that
     * cannot act keeps the output's last setpoint, unless the output is reserved.
     */
    private String runLoop(ControlFacts.Panel panel, Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings,
                           Map<Claim, Integer> claims, Map<ControlOutput, HandleWrite> next) {
        var setting = panel.settings();
        ControlLaw.Decision decision;
        if (claims.getOrDefault(claim(setting), 0) > 1)
            decision = ControlLaw.Decision.noSetpoint("OUTPUT CONFLICT");
        else
            try {
                decision =
                        law.decide(
                                panel,
                                sensors.get(setting.sensor()),
                                readings.get(setting.sensor()));
            } catch (IllegalArgumentException invalid) {
                decision = ControlLaw.Decision.noSetpoint("INVALID SETTINGS");
            }
        return settle(setting.output(), setting.action() == ControlSettings.Action.INLET, decision, next);
    }

    /**
     * Box {@code panel}'s held hand value at one scan (brief 15): {@code OUTPUT CONFLICT} where another holds its claim, else
     * {@link ControlLaw#hand}; then as a loop's decision ({@link #settle}): a diverter's outlet set, and where it writes nothing
     * and is not reserved, the output's plan in force put again.
     */
    private String runHand(ControlFacts.Panel panel, Map<Claim, Integer> claims, Map<ControlOutput, HandleWrite> next) {
        var s = panel.settings();
        var output = ControlOutput.of(s.output(), s.hand().kind());
        ControlLaw.Decision decision;
        if (claims.getOrDefault(Claim.of(output), 0) > 1) decision = ControlLaw.Decision.noSetpoint(ProgramRun.OUTPUT_CONFLICT);
        else
            try {
                decision = law.hand(panel);
            } catch (IllegalArgumentException invalid) {
                decision = ControlLaw.Decision.noSetpoint(ProgramRun.INVALID_SETTINGS);
            }
        return settle(s.output(), s.hand().kind() == ControlOutput.Kind.STILL_FIRING, decision, next);
    }

    /**
     * A loop's or a held hand value's decision on output host {@code output} at one scan: its status line; its write goes to
     * {@code next}, a diverter's outlet set as an engine edit. One that cannot act keeps the output's last setpoint (a still's
     * firing where {@code firing}, else its reflux), unless the output is reserved.
     */
    private String settle(long output, boolean firing, ControlLaw.Decision decision, Map<ControlOutput, HandleWrite> next) {
        var state = decision.status();
        if (decision.write() != null) next.put(decision.output(), decision.write());
        if (decision.write() instanceof HandleWrite.Outlet outlet) {
            var refused = world.divert(output, outlet.outlet());
            if (refused != null) state += " · " + refused.toUpperCase(Locale.ROOT);
        }
        if (!state.equals("OUTPUT RESERVED") && !decision.sets()) {
            var held = plans.valve(output);
            var thermal = plans.heat(output);
            var still = firing ? plans.firing(output) : plans.reflux(output);
            var drive = plans.driveWrites(output);
            var mover = plans.moverWrites(output);
            if (!mover.isEmpty()) {
                // An in-line mover's order (brief 9) stays as a valve's law does.
                next.putAll(mover);
                state += " · LAST SETPOINT";
            } else if (!drive.isEmpty()) {
                // A drive's order (brief 8) stays as a valve's law does.
                next.putAll(drive);
                state += " · LAST SETPOINT";
            } else if (still != null) {
                next.put(ControlOutput.of(output, firing ? ControlOutput.Kind.STILL_FIRING : ControlOutput.Kind.STILL_REFLUX),
                        new HandleWrite.Value(still));
                state += " · LAST SETPOINT";
            } else if (held != null) {
                next.put(ControlOutput.of(output, ControlOutputs.valveKind(held)), new HandleWrite.Valve(held));
                state += " · LAST SETPOINT";
            } else if (thermal != null) {
                next.put(ControlOutput.of(output, ControlPlans.heatKind(thermal.target())), new HandleWrite.Value(thermal.value()));
                state += " · LAST SETPOINT";
            }
        }
        return state;
    }

    /**
     * The boxes {@code due} decide, in id order (brief 4): at a {@code cadence} also every box that does not run shows OFF or
     * HELD and loses its plans; a box that runs and is not due keeps its plans, its status and its memory. Two controllers on
     * one output conflict (on a still's pot, two on one handle). A diverter valve's outlet is an engine edit of its joints,
     * made only at the cadence: it stays where the controller last set it. After any scan the plans commit, each box's last
     * writes in id order, and the islands whose plans moved wake. At a decision point a scan that throws becomes the box's
     * status (INVALID SETTINGS) and the box keeps its plans: a throw there would break the engine's round.
     */
    private void runControllers(
            Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings, Set<UUID> due, boolean cadence, Stops stops) {
        var reserved = stops.reserved();
        var yielding = stops.yielding();
        var claims = claimCounts(facts.panels(), stops.stopped(), this::stillPot);
        var running = new HashSet<UUID>();
        boolean scanned = false;
        for (var panel :
                facts.panels().stream()
                        .sorted(IdOrder.by(p -> p.id()))
                        .toList()) {
            if (panel.dcs()) continue;
            // A held controller (W5c C3): no block stands for it, so it is off and its output resumes.
            boolean blocked = facts.heldPanel(panel.id());
            if (!ControlDue.running(panel, blocked)) {
                if (cadence) status(panel.id(), blocked ? "HELD" : "OFF");
                continue;
            }
            // A built-in controller whose host may not hold one now (brief 7 review): it does not run and its plans go.
            if (reserved.contains(panel.id())) {
                if (cadence) status(panel.id(), "OUTPUT RESERVED");
                continue;
            }
            // A built-in controller a box holds (brief 7): it does not run and its plans go, as an OFF box's; it resumes by
            // itself at the cadence after the box lets go.
            var box = yielding.get(panel.id());
            if (box != null) {
                if (cadence) status(panel.id(), heldBy(box));
                continue;
            }
            running.add(panel.id());
            if (!due.contains(panel.id())) continue;
            // This box's writes; ControlPlans keeps them by box and splits the union into its plans (the column feeds: the
            // lowest a unit).
            var next = new HashMap<ControlOutput, HandleWrite>();
            String state;
            try {
                // A box with a saved program runs it in place of its loop (brief 3); its settings stay saved and do not act.
                state = panel.program() != null ? runProgram(panel, sensors, readings, claims, next)
                        : panel.holdsHand() ? runHand(panel, claims, next)
                        : runLoop(panel, sensors, readings, claims, next);
            } catch (RuntimeException failed) {
                if (cadence) throw failed;
                com.wormzjl.icheme.IChemE.LOGGER.warn("Control box {} failed its scan at a decision point", panel.id(), failed);
                status(panel.id(), "INVALID SETTINGS");
                continue;
            }
            plans.scanned(panel.id(), next);
            scanned = true;
            FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.controlScans);
            status(panel.id(), state);
        }
        if (cadence) {
            plans.retain(running);
            // A box that does not run raises no alarm (brief 15).
            law.retainRaised(running);
        }
        if (!cadence && !scanned) return;
        var moved = plans.commit();
        FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.controlWrites, moved.size());
        if (FluidRuntimeDiagnostics.ENABLED)
            FluidRuntimeDiagnostics.count(FluidRuntimeDiagnostics.controlWakes,
                    moved.stream().map(owners::apply).filter(Objects::nonNull).distinct().count());
        world.controlInputsChanged(moved);
    }

    /**
     * An operator's acknowledgement at console {@code menu} (brief 15): alarm {@code alarm}, or with {@code all} every alarm the
     * console lists. Queued; at the cadence each such alarm raised then is acknowledged at its level, answered APPLIED, or
     * CHANGED where the menu is no editor's console or none was raised.
     */
    public void acknowledge(ControlPanelMenu menu, long sequence, UUID alarm, boolean all) {
        alarms.acknowledge(menu, sequence, all ? null : alarm);
    }

    /** Box {@code panel}'s status line: shown at the next publication, and read by the heartbeat rule. */
    private void status(UUID panel, String state) {
        publication.status(panel, state);
        statuses.put(panel, state);
    }
}
