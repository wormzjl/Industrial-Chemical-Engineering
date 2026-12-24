package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.world.inventory.AlarmBeaconMenu;
import com.wormzjl.icheme.world.level.block.AlarmBeaconBlock;
import com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity;

import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;

import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The alarm beacons' duties at the control cadence (batch 2026-11-15-fluid-interfaces, W9, plan section 5.1): their
 * registration, the queued edits and acknowledgements, each beacon's decision ({@link AlarmLaw}) and the block state that
 * draws it, and the view their open screens replay. The active and acknowledged state lives here only (decision A6).
 */
final class ControlAlarms {
    /** The input choices a beacon's screen shows per page. */
    static final int PAGE = 64;

    private sealed interface Request permits Edit, Acknowledgement, ConsoleAcknowledgement {}
    /** A beacon screen's settings form: the answers go to its menu's {@code commands}. */
    private record Edit(com.wormzjl.icheme.world.inventory.ControlMenuCommands commands, long sequence, UUID id, long revision, AlarmSettings settings)
            implements Request {}
    private record Acknowledgement(UUID id, Consumer<Boolean> outcome) implements Request {}
    /** An operator's acknowledgement at a console (brief 15): alarm {@code alarm}, or every one it lists (null). */
    private record ConsoleAcknowledgement(ControlPanelMenu menu, long sequence, @Nullable UUID alarm) implements Request {}

    /**
     * A raised alarm (brief 15): its id ({@link AlarmBook}) and level, its priority, its label, its words (an equipment alarm
     * channel's alarm word, a program alarm's text); a channel's input and host, or a program alarm's box ({@code panel}).
     */
    record Raised(UUID id, int level, int priority, String label, String words, @Nullable ControlInput input, @Nullable UUID panel, long host) {
        boolean program() {
            return panel != null;
        }
    }

    /** An equipment alarm channel's priority on a console; a program alarm carries its block's. */
    static final int CHANNEL_PRIORITY = 2;

    private final Function<String, ServerLevel> levels;
    private final ControlFacts facts;
    private final ControlHosts hosts;
    /** Each box program's alarms raised at its last scan ({@code ControlLaw#raised}). */
    private final Function<UUID, List<Scan.Raised>> programs;
    /** A controller's name on the operator's screens: its own, else its ID ({@code ControlPublication#name}). */
    private final Function<ControlFacts.Panel, String> names;
    /** One acknowledged state an alarm (brief 15). Engine state, never saved. */
    private final AlarmBook book = new AlarmBook();
    /** Every alarm raised at the last cadence, by id: a console's acknowledgement acts on these. */
    private final Map<UUID, Raised> current = new LinkedHashMap<>();
    /** The beacons a hand acknowledged since the last cadence, on Any alarm or an alarm channel: the book takes them at the cadence. */
    private final List<UUID> handAcknowledged = new ArrayList<>();
    private final Map<UUID, AlarmLaw.State> states = new HashMap<>();
    private final Map<UUID, AlarmLaw.Status> status = new HashMap<>();
    /** Each beacon's last sample in its settings' unit, for its screen; absent with no signal. */
    private final Map<UUID, Double> shown = new HashMap<>();
    private final ArrayDeque<Request> requests = new ArrayDeque<>();
    private final List<Acknowledgement> awaitingDecision = new ArrayList<>();
    private final Set<AlarmBeaconMenu> watchers = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<UUID, CompoundTag> published = new HashMap<>();

    ControlAlarms(Function<String, ServerLevel> levels, ControlFacts facts, ControlHosts hosts) {
        this(levels, facts, hosts, id -> List.of(),
                p -> p.settings().name().isBlank() ? ControlPublication.controllerId(p.id()) : p.settings().name());
    }

    ControlAlarms(Function<String, ServerLevel> levels, ControlFacts facts, ControlHosts hosts, Function<UUID, List<Scan.Raised>> programs,
                  Function<ControlFacts.Panel, String> names) {
        this.levels = levels;
        this.facts = facts;
        this.hosts = hosts;
        this.programs = programs;
        this.names = names;
    }

    /** Whether {@code input} is an equipment alarm channel a console lists (its role {@code ALARM:}). */
    private static boolean channel(ControlInput input) {
        return input.kind() == Sensor.Kind.ALARM && input.role().startsWith("ALARM:");
    }

    /** An alarm-kind input's level from its reading ({@link AlarmBook#level}): a pollution monitor's gas alarm reads 2 at GAS HIGH. */
    private static int level(ControlInput input, double value) {
        return AlarmBook.level(value, input.role().equals(BuiltInInputs.GAS_ALARM));
    }

    /**
     * The raised alarms of the equipment alarm channels of {@code reached} (null: every host) whose readings are available, by
     * label (priority {@link #CHANNEL_PRIORITY}), then the program alarms of the boxes {@code panels} accepts, by label and text.
     */
    List<Raised> raised(@Nullable Set<Long> reached, Predicate<UUID> panels, Map<UUID, ControlInput> inputs, Map<UUID, Sensor.Reading> readings) {
        return collect(reached, panels, inputs, readings, true);
    }

    /**
     * {@link #raised}'s alarms, sorted only where {@code sorted} (a list that is shown): the raised ones are collected first, so
     * a label is built only for an alarm that is raised.
     */
    private List<Raised> collect(@Nullable Set<Long> reached, Predicate<UUID> panels, Map<UUID, ControlInput> inputs, Map<UUID, Sensor.Reading> readings,
                                 boolean sorted) {
        var channels = new ArrayList<Map.Entry<ControlInput, Raised>>();
        for (var s : inputs.values()) {
            if (!channel(s) || reached != null && !reached.contains(s.key().host())) continue;
            var r = readings.get(s.instance());
            if (r == null || r.availability() != Instrument.Availability.AVAILABLE) continue;
            int level = level(s, r.value());
            if (level == 0) continue;
            channels.add(Map.entry(s, new Raised(s.instance(), level, CHANNEL_PRIORITY, s.hostLabel(), level == 2 ? "GAS_HIGH" : s.role().substring(6), s,
                    null, s.key().host())));
        }
        if (sorted) channels.sort(Comparator.comparing(e -> e.getKey().label(facts)));
        var out = new ArrayList<Raised>();
        for (var e : channels) out.add(e.getValue());
        var programmed = new ArrayList<Raised>();
        for (var p : facts.panels()) {
            if (p.program() == null || !panels.test(p.id())) continue;
            for (var x : programs.apply(p.id()))
                programmed.add(new Raised(AlarmBook.programAlarm(p.id(), x.block()), 1, x.priority(), names.apply(p), x.text(), null, p.id(), 0));
        }
        if (sorted) programmed.sort(Comparator.comparing(Raised::label).thenComparing(Raised::words));
        out.addAll(programmed);
        return out;
    }

    /** Whether raised alarm {@code r} is acknowledged at its level. */
    boolean acknowledged(Raised r) {
        return book.acknowledged(r.id(), r.level());
    }

    /** Every alarm raised at the last cadence, as its host or box and its words. */
    List<String> words() {
        return current.values().stream().map(r -> (r.program() ? r.label() : "host " + r.host()) + " " + r.words()).sorted().toList();
    }

    /** The alarms raised at the last cadence that beacon {@code alarm} reaches: its bus's hosts' channels and the boxes it reaches. */
    private List<Raised> reachedBy(UUID alarm) {
        var reached = hosts.visibleHosts(alarm);
        var out = new ArrayList<Raised>();
        for (var r : current.values())
            if (r.program() ? hosts.reaches(alarm, r.panel()) : reached.contains(r.host())) out.add(r);
        return out;
    }

    /** Whether console {@code owner} lists raised alarm {@code r}: its bus's hosts' channels; its own and the reached boxes' program alarms. */
    private boolean lists(ControlFacts.Panel owner, Set<Long> busHosts, Raised r) {
        return r.program() ? owner.id().equals(r.panel()) || owner.dcs() && hosts.reaches(owner.id(), r.panel()) : busHosts.contains(r.host());
    }

    /**
     * Console {@code owner}'s acknowledgement of alarm {@code alarm} (null: every one it lists), applied in its place in the queue:
     * each alarm it lists that was raised at the last cadence goes in the book at its level. How many it put.
     */
    int acknowledgeListed(ControlFacts.Panel owner, @Nullable UUID alarm) {
        var bus = hosts.busHosts(owner.id());
        int put = 0;
        for (var r : current.values())
            if ((alarm == null || r.id().equals(alarm)) && lists(owner, bus, r)) {
                book.acknowledge(r.id(), r.level());
                put++;
            }
        return put;
    }

    /**
     * An operator's acknowledgement at console {@code menu} (brief 15): alarm {@code alarm}, null for every one the console lists.
     * Queued with the beacons' edits; answered CHANGED at once where the menu is no editor's console, BUSY where the queue is full.
     */
    void acknowledge(ControlPanelMenu menu, long sequence, @Nullable UUID alarm) {
        var commands = menu.commands();
        if (!commands.begin(sequence)) return;
        var owner = facts.panel(menu.panel());
        if (owner == null || !owner.dcs() || !menu.canEdit()) commands.answer(sequence, owner == null ? -1 : owner.revision(), ColumnCommands.CHANGED);
        else if (requests.size() >= 4096) commands.answer(sequence, owner.revision(), ColumnCommands.BUSY);
        else requests.addLast(new ConsoleAcknowledgement(menu, sequence, alarm));
    }

    /** Whether there is nothing to do at a cadence: no beacon, no screen, nothing queued. */
    boolean idle() {
        return facts.alarms().isEmpty() && watchers.isEmpty() && requests.isEmpty() && awaitingDecision.isEmpty();
    }

    /**
     * A beacon block entity loaded: the beacon its cell's facts name, or a new one with empty settings (a copied block never
     * takes another beacon's identity), and its socket, remounted as a controller's. A cell whose facts hold a controller
     * keeps it: the beacon there stays unregistered.
     */
    void loaded(AlarmBeaconBlockEntity beacon) {
        var level = beacon.getLevel();
        var dim = level.dimension().location().toString();
        var pos = beacon.getBlockPos();
        for (var p : facts.panels()) if (p.dimension().equals(dim) && p.position().equals(pos)) return;
        var alarm =
                facts.alarms().stream()
                        .filter(a -> a.dimension().equals(dim) && a.position().equals(pos))
                        .findFirst()
                        .orElse(null);
        if (alarm == null) {
            var id = facts.alarm(beacon.identity()) == null && facts.panel(beacon.identity()) == null ? beacon.identity() : UUID.randomUUID();
            alarm = new ControlFacts.Alarm(id, dim, pos, 0, AlarmSettings.EMPTY);
        }
        var mount = DataPorts.alarm(level, pos, beacon.getBlockState().getValue(AlarmBeaconBlock.FACING), alarm.id());
        var port = facts.port(alarm.id());
        if (port == null) port = mount;
        else port = DataPorts.remount(port, mount, facts.wired(port.id()));
        // The socket first: the facts' loader asks every beacon for its socket.
        if (!port.equals(facts.port(alarm.id()))) facts.port(port);
        facts.alarm(alarm);
        if (!alarm.id().equals(beacon.identity()) || !port.equals(beacon.dataPort())) beacon.bind(alarm.id(), port);
        // The horn's sound at once, on the block entity in hand: a loading chunk may not be found by draw's lookup yet.
        beacon.show(alarm.settings().sound());
        draw(alarm);
    }

    /** Whether an alarm beacon's facts stand in cell {@code pos} of {@code dimension}. */
    boolean standsAt(String dimension, net.minecraft.core.BlockPos pos) {
        for (var a : facts.alarms()) if (a.dimension().equals(dimension) && a.position().equals(pos)) return true;
        return false;
    }

    void remove(UUID id) {
        facts.removeAlarm(id);
        states.remove(id);
        status.remove(id);
        shown.remove(id);
        published.remove(id);
    }

    /** Admits a hand's acknowledgement and reports the resulting decision at the cadence. */
    boolean acknowledge(UUID id, Consumer<Boolean> outcome) {
        if (facts.alarm(id) == null || requests.size() >= 4096) return false;
        requests.addLast(new Acknowledgement(id, outcome));
        return true;
    }

    void edit(AlarmBeaconMenu menu, long sequence, UUID id, long revision, AlarmSettings settings) {
        edit(menu.commands(), menu.alarm().equals(id) && menu.canEdit(), sequence, id, revision, settings);
    }

    /**
     * A settings form for beacon {@code id} from a screen whose answers go to {@code commands}, {@code editor} where its player may
     * edit that beacon: queued, applied at the cadence ({@link #applyEdits}); answered CHANGED at once for no beacon or no editor,
     * BUSY where the queue is full.
     */
    void edit(com.wormzjl.icheme.world.inventory.ControlMenuCommands commands, boolean editor, long sequence, UUID id, long revision, AlarmSettings settings) {
        if (!commands.begin(sequence)) return;
        var alarm = facts.alarm(id);
        if (alarm == null || !editor) {
            commands.answer(sequence, alarm == null ? -1 : alarm.revision(), ColumnCommands.CHANGED);
        } else if (requests.size() >= 4096) {
            commands.answer(sequence, alarm.revision(), ColumnCommands.BUSY);
        } else {
            requests.addLast(new Edit(commands, sequence, id, revision, settings));
        }
    }

    void watch(AlarmBeaconMenu menu) {
        watchers.add(menu);
        replay(menu);
    }

    void replay(AlarmBeaconMenu menu) {
        var cached = published.get(menu.alarm());
        if (cached != null) menu.replay(pageView(cached, menu.inputPage()));
    }

    void unwatch(AlarmBeaconMenu menu) {
        watchers.remove(menu);
    }

    /** Folds valid settings forms, processing each acknowledgement at its place in the beacon's queue. */
    void applyEdits(Map<UUID, ControlInput> inputs) {
        if (requests.isEmpty()) return;
        var accepted = new ControlEditBatch<AlarmSettings>();
        var settingsAtLastAcknowledgement = new HashMap<UUID, AlarmSettings>();
        while (!requests.isEmpty()) {
            var request = requests.removeFirst();
            if (request instanceof ConsoleAcknowledgement c) {
                // Each alarm the console lists that was raised at the last cadence goes in the book at its level.
                var owner = facts.panel(c.menu().panel());
                int put = owner != null && owner.dcs() && c.menu().canEdit() ? acknowledgeListed(owner, c.alarm()) : 0;
                c.menu().commands().answer(c.sequence(), owner == null ? -1 : owner.revision(), put > 0 ? ColumnCommands.APPLIED : ColumnCommands.CHANGED);
                continue;
            }
            if (request instanceof Acknowledgement ack) {
                var after = accepted.settings(ack.id());
                if (after != null) {
                    var before = settingsAtLastAcknowledgement.put(ack.id(), after);
                    resetChangedState(ack.id(), before == null ? facts.alarm(ack.id()).settings() : before, after);
                }
                states.computeIfPresent(ack.id(), (id, state) -> AlarmLaw.acknowledge(state));
                handAcknowledged.add(ack.id());
                awaitingDecision.add(ack);
                continue;
            }
            var edit = (Edit) request;
            var alarm = facts.alarm(edit.id());
            var commands = edit.commands();
            if (alarm == null || !commands.matches(edit.id(), edit.revision(), alarm.revision())) {
                commands.answer(edit.sequence(), alarm == null ? -1 : alarm.revision(), ColumnCommands.CHANGED);
                continue;
            }
            var after = edit.settings();
            if (after.enabled() && after.source() == AlarmSettings.Source.INPUT) {
                var input = inputs.get(after.sensor());
                if (input == null || !hosts.wired(alarm.id(), input.key().host())) {
                    commands.answer(edit.sequence(), alarm.revision(), ColumnCommands.NO_DATA_LINK);
                    continue;
                }
            }
            accepted.accept(edit.id(), alarm.revision(), commands, edit.sequence(), after);
        }
        accepted.apply((id, after) -> {
            var alarm = facts.alarm(id);
            resetChangedState(id, settingsAtLastAcknowledgement.getOrDefault(id, alarm.settings()), after);
            facts.alarm(alarm.edit(after));
        });
    }

    private void resetChangedState(UUID id, AlarmSettings before, AlarmSettings after) {
        if (!Objects.equals(before.sensor(), after.sensor())
                || before.source() != after.source()
                || before.comparison() != after.comparison()
                || before.enabled() != after.enabled()) states.remove(id);
    }

    /** Adds the hosts whose readings the beacons and their open screens need this cadence. */
    void neededHosts(Map<UUID, ControlInput> inputs, Set<Long> needed) {
        for (var alarm : facts.alarms()) {
            var s = alarm.settings();
            if (!s.enabled()) continue;
            if (s.source() == AlarmSettings.Source.ANY_ALARM) needed.addAll(hosts.visibleHosts(alarm.id()));
            else {
                var input = inputs.get(s.sensor());
                if (input != null && hosts.wired(alarm.id(), input.key().host())) needed.add(input.key().host());
            }
        }
        for (var menu : watchers) needed.addAll(hosts.visibleHosts(menu.alarm()));
    }

    /**
     * Every registered beacon decides after the loops. A standing beacon draws the resulting state,
     * and any hand acknowledgements get the result of that decision.
     */
    void run(Map<UUID, ControlInput> inputs, Map<UUID, Sensor.Reading> readings) {
        // The alarms raised now (brief 15), and the book settled on what was read: an alarm-kind input read this cadence at its
        // level (0 clear), a program alarm raised at 1; an id whose input or raised block is gone leaves the book.
        current.clear();
        // No order is read from current: collected unsorted, no label built for an alarm that is not raised.
        for (var r : collect(null, p -> true, inputs, readings, false)) current.put(r.id(), r);
        var read = new HashMap<UUID, Integer>();
        for (var s : inputs.values())
            if (s.kind() == Sensor.Kind.ALARM) {
                var r = readings.get(s.instance());
                if (r != null && r.availability() == Instrument.Availability.AVAILABLE) read.put(s.instance(), level(s, r.value()));
            }
        for (var r : current.values()) if (r.program()) read.put(r.id(), r.level());
        book.settle(read, id -> inputs.containsKey(id) || current.containsKey(id));
        // A hand at a beacon on Any alarm acknowledges every raised alarm it reaches; on an alarm channel, that channel.
        for (var id : handAcknowledged) {
            var alarm = facts.alarm(id);
            if (alarm == null || !alarm.settings().enabled()) continue;
            if (alarm.settings().source() == AlarmSettings.Source.ANY_ALARM) {
                if (facts.wired(id)) for (var r : reachedBy(id)) book.acknowledge(r.id(), r.level());
                continue;
            }
            var input = inputs.get(alarm.settings().sensor());
            var sample = sample(alarm, inputs, readings);
            if (input != null && sample != null && sample.alarmChannel() && level(input, sample.value()) > 0)
                book.acknowledge(input.instance(), level(input, sample.value()));
        }
        handAcknowledged.clear();
        for (var alarm : facts.alarms().stream().sorted(IdOrder.by(a -> a.id())).toList()) {
            var s = alarm.settings();
            AlarmLaw.Status decided;
            Double value = null;
            if (!s.enabled()) {
                decided = AlarmLaw.Status.OFF;
                states.remove(alarm.id());
            } else if (s.source() == AlarmSettings.Source.ANY_ALARM) {
                // Any alarm (brief 15): active while one it reaches is not acknowledged; it keeps no state of its own.
                var reached = facts.wired(alarm.id()) ? reachedBy(alarm.id()) : List.<Raised>of();
                decided = AlarmLaw.any(facts.wired(alarm.id()), !reached.isEmpty(), reached.stream().anyMatch(r -> !acknowledged(r)));
                if (decided != AlarmLaw.Status.NO_SIGNAL) value = reached.isEmpty() ? 0.0 : 1.0;
                states.remove(alarm.id());
            } else {
                var sample = sample(alarm, inputs, readings);
                if (sample != null) value = sample.value();
                if (sample != null && sample.alarmChannel() && Double.isFinite(sample.value())) {
                    // An alarm channel (brief 15): active while raised, acknowledged by the book's state of that channel.
                    var input = inputs.get(s.sensor());
                    int level = level(input, sample.value());
                    decided = level == 0 ? AlarmLaw.Status.CLEAR : book.acknowledged(input.instance(), level) ? AlarmLaw.Status.ACKNOWLEDGED : AlarmLaw.Status.ACTIVE;
                    states.remove(alarm.id());
                } else {
                    // A measurement against a threshold keeps its own state (AlarmLaw.decide).
                    var decision = AlarmLaw.decide(s, sample, states.getOrDefault(alarm.id(), AlarmLaw.State.NONE));
                    if (decision.state().equals(AlarmLaw.State.NONE)) states.remove(alarm.id());
                    else states.put(alarm.id(), decision.state());
                    decided = decision.status();
                }
            }
            status.put(alarm.id(), decided);
            if (value == null) shown.remove(alarm.id());
            else shown.put(alarm.id(), value);
            draw(alarm);
        }
        for (var request : awaitingDecision)
            request.outcome().accept(status(request.id()) == AlarmLaw.Status.ACKNOWLEDGED);
        awaitingDecision.clear();
    }

    /** This beacon's last cadence, OFF before its first decision. */
    AlarmLaw.Status status(UUID id) {
        return status.getOrDefault(id, AlarmLaw.Status.OFF);
    }

    /**
     * Replay a cached decision on a matching block in an already loaded chunk, and the horn's sound its settings name (owner jobs,
     * 2026-12-04: display data on the block entity, sent to the clients with its update tag only when it changes).
     */
    private void draw(ControlFacts.Alarm alarm) {
        var level = levels.apply(alarm.dimension());
        var pos = alarm.position();
        var chunk = level == null ? null : level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return;
        var state = chunk.getBlockState(pos);
        if (!state.is(ModBlocks.ALARM_BEACON.get())
                || !(chunk.getBlockEntity(pos) instanceof AlarmBeaconBlockEntity beacon)
                || !beacon.identity().equals(alarm.id())) return;
        beacon.show(alarm.settings().sound());
        var lamp = drawn(status(alarm.id()));
        if (state.getValue(AlarmBeaconBlock.STATE) != lamp)
            level.setBlock(pos, state.setValue(AlarmBeaconBlock.STATE, lamp), Block.UPDATE_ALL);
    }

    /** What the block shows for {@code status}. */
    static AlarmBeaconBlock.Shown drawn(AlarmLaw.Status status) {
        return switch (status) {
            case ACTIVE -> AlarmBeaconBlock.Shown.ACTIVE;
            case ACKNOWLEDGED -> AlarmBeaconBlock.Shown.ACKNOWLEDGED;
            default -> AlarmBeaconBlock.Shown.CLEAR;
        };
    }

    /**
     * Beacon {@code alarm}'s sample in its settings' unit, or null where there is no signal (decision A4): its socket on no
     * bus, its input not on the bus, a reading that is not available, a unit the reading does not give.
     */
    private AlarmLaw.Sample sample(ControlFacts.Alarm alarm, Map<UUID, ControlInput> inputs, Map<UUID, Sensor.Reading> readings) {
        var s = alarm.settings();
        if (!s.enabled() || s.source() == AlarmSettings.Source.ANY_ALARM) return null;
        var input = inputs.get(s.sensor());
        if (input == null || !hosts.wired(alarm.id(), input.key().host())) return null;
        var r = readings.get(input.instance());
        if (r == null || r.availability() != Instrument.Availability.AVAILABLE) return null;
        if (input.kind() == Sensor.Kind.ALARM) return new AlarmLaw.Sample(r.value(), true);
        if (input.physical() == null && s.unit() == Sensor.Unit.CUBIC_METRE_PER_SECOND && !BuiltInInputs.volumeAvailable(input))
            return null;
        if (s.unit() == r.unit()) return new AlarmLaw.Sample(r.value(), false);
        if (r.secondaryUnit().filter(u -> u == s.unit()).isPresent()) return new AlarmLaw.Sample(r.secondary(), false);
        return null;
    }

    /** The open screens' views, built at the cadence only, and cached for the next opening's replay. */
    void publish(Map<UUID, ControlInput> inputs, Map<UUID, Sensor.Reading> readings) {
        watchers.removeIf(m -> !m.stillValid(m.player()) || m.player().containerMenu != m);
        for (var menu : watchers) {
            var view = view(menu.alarm(), inputs, readings);
            if (view == null) continue;
            published.put(menu.alarm(), view);
            menu.publish(pageView(view, menu.inputPage()));
        }
    }

    private static CompoundTag pageView(CompoundTag root, int requested) {
        var view = ControlPublication.without(root, "inputs");
        var inputs = root.getList("inputs", Tag.TAG_COMPOUND);
        int pages = ControlPublication.pageCount(inputs, PAGE);
        view.putInt("inputPages", pages);
        view.putInt("inputPage", Math.clamp(requested, 0, pages - 1));
        var sensor = AlarmSettings.load(root.getCompound("settings")).sensor();
        view.put("inputs", ControlPublication.page(inputs, requested, PAGE, input -> input.getUUID("id").equals(sensor)));
        return view;
    }

    private CompoundTag view(UUID id, Map<UUID, ControlInput> inputs, Map<UUID, Sensor.Reading> readings) {
        var alarm = facts.alarm(id);
        if (alarm == null) return null;
        var root = alarm.save();
        var st = status.get(alarm.id());
        root.putString("status", st == null ? "WAITING" : st.name());
        var value = shown.get(alarm.id());
        if (value != null) root.putDouble("value", value);
        root.putString("beaconId", "AL-" + alarm.id().toString().substring(0, 8).toUpperCase(Locale.ROOT));
        root.putBoolean("onBus", facts.wired(alarm.id()));
        var reached = hosts.visibleHosts(alarm.id());
        var choices =
                inputs.values().stream()
                        .filter(s -> reached.contains(s.key().host()))
                        .sorted(Comparator.comparing(s -> s.label(facts)))
                        .toList();
        var list = new ListTag();
        for (var s : choices) {
            var in = new CompoundTag();
            in.putUUID("id", s.instance());
            in.putString("label", s.label(facts));
            in.putString("kind", s.kind().name());
            in.putString("unit", Sensor.primaryUnit(s.kind()).name());
            Sensor.secondaryUnit(s.kind()).ifPresent(u -> in.putString("secondUnit", u.name()));
            if (s.physical() == null && !BuiltInInputs.volumeAvailable(s)) in.remove("secondUnit");
            var r = readings.get(s.instance());
            if (r != null) {
                in.putDouble("value", r.value());
                in.putDouble("secondary", r.secondary());
                in.putString("quality", r.availability().name());
            }
            list.add(in);
        }
        root.put("inputs", list);
        return root;
    }
}
