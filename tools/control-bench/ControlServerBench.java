package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.network.ControlNetwork;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.AlarmSettings;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.runtime.control.ControlService;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.DataBus;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.control.DcsView;
import com.wormzjl.icheme.runtime.control.ProgramFacts;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.level.block.AlarmBeaconBlock;
import com.wormzjl.icheme.world.level.block.ControlPanelBlock;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.AlarmBeaconBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * The control system's server cost on a real server (tools/control-bench, brief 23, option A): a review GameTest
 * ({@code icheme_review}, batch {@code review-control-bench}) builds one plant of nitrogen lines (a generator, a flowmeter
 * pipe, a pressure pipe, a control valve, a void), its boxes, consoles and beacons on shared data cables, lets the engine run,
 * then times {@code ControlService.tick} and {@code decide} on the server thread with the bench's counters: thread CPU,
 * bytes the server thread allocated, and the bytes of every control view sent. The server is blocked during a timed
 * window, so the engine does not advance there: the readings stand still, the laws' states move.
 *
 * <p>Settings: {@code control-bench.properties} in the game directory ({@code run/review-world/}): {@code plant}
 * (yard, large), {@code phases} (comma list), {@code warm}, {@code measure} (seconds), {@code out} (folder). Run: copy into
 * {@code src/fluidGameTest/java/com/wormzjl/icheme/fluid/gametest/}, delete {@code run/review-world/world}, then
 * {@code ./gradlew runReviewWorldServer -PreviewBatch=review-control-bench --max-workers=4}; remove the copy. Never committed under src/.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ControlServerBench {
    private ControlServerBench() {}

    static final String BATCH = "review-control-bench";

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = BATCH)
    public static void theControlSystemIsBenched(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, BATCH)) return;
        var bench = new Bench(helper);
        // succeedWhen asks each tick and stores nothing ahead; onEachTick would queue one callback for every tick of the timeout.
        helper.succeedWhen(() -> {
            if (!bench.step()) throw new net.minecraft.gametest.framework.GameTestAssertException("the bench runs");
        });
    }

    /**
     * One plant's sizes: simple loops (half flow, half pressure), program boxes, consoles, plotted readings, beacons, sensors on
     * no controller; or, with {@code island} N, one line of N pressure probes (one island) wired to one console: a watched
     * console reads all N hosts of that island at each cadence.
     */
    record Plant(String name, int loops, int programs, int consoles, int plotted, int beacons, int free, int island) {
        static Plant of(String name) {
            return switch (name) {
                case "yard" -> new Plant(name, 5, 4, 9, 4, 2, 30, 0);
                case "large" -> new Plant(name, 120, 60, 4, 8, 20, 400, 0);
                case "island10" -> new Plant(name, 0, 0, 1, 0, 0, 0, 10);
                case "island100" -> new Plant(name, 0, 0, 1, 0, 0, 0, 100);
                default -> throw new IllegalArgumentException("plant " + name);
            };
        }
    }

    /**
     * One line along +x: generator, flowmeter pipe, pipe, pressure pipe, pipe, valve, pipe, void; an island plant's line has
     * {@code pipes} pipes, a pressure probe on each but the last.
     */
    static final class Line {
        final BlockPos at;
        final boolean valved;
        final int pipes;
        long[] ids;
        UUID flow, pressure;
        final List<UUID> probes = new ArrayList<>();

        Line(BlockPos at, boolean valved) {
            this(at, valved, 6);
        }

        Line(BlockPos at, boolean valved, int pipes) {
            this.at = at;
            this.valved = valved;
            this.pipes = pipes;
        }

        int cells() {
            return pipes + 2;
        }

        BlockPos cell(int i) {
            return at.east(i);
        }

        long valve() {
            return ids[5];
        }
    }

    static final class Bench {
        final GameTestHelper helper;
        final ServerLevel level;
        final FluidWorldAuthority world;
        final Properties settings = new Properties();
        final Plant plant;
        final Path out;
        final double warm, measure;
        final List<Line> lines = new ArrayList<>();
        final List<ControlPanelBlockEntity> boxes = new ArrayList<>(), consoles = new ArrayList<>();
        final List<AlarmBeaconBlockEntity> beacons = new ArrayList<>();
        /** The display walls ({@code walls=<n>}, each {@code wallCols} by {@code wallRows} panels): ids and origins, wall w on console w's cable. */
        final List<UUID> wallIds = new ArrayList<>();
        final List<BlockPos> wallOrigins = new ArrayList<>();
        /** Each console's group of lines, boxes and beacons, wired as one cable in this order. */
        final List<List<DataPort>> groups = new ArrayList<>();
        final Set<BlockPos> used = new HashSet<>();
        final StringBuilder report = new StringBuilder();
        int stage, waited;
        /** Lines placed so far (stage 0 places them a chunk at a time: the topology ledger queues at most 4096 events). */
        int placed;
        /** The operator watching a page while the plant settles ({@code running=<page>}), null for none. */
        Capture running;
        int runningFrom;
        long cadence;

        Bench(GameTestHelper helper) {
            this.helper = helper;
            level = helper.getLevel();
            world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
            try (var in = Files.newBufferedReader(Path.of("control-bench.properties"))) {
                settings.load(in);
            } catch (Exception e) {
                throw new IllegalStateException("control-bench.properties in the game directory: " + e);
            }
            var named = Plant.of(settings.getProperty("plant", "yard"));
            // free=<n>: the plant with n sensors on no controller (the scaling budget: 400 against 4000).
            plant = settings.containsKey("free") ? new Plant(named.name() + "-free" + settings.getProperty("free"), named.loops(), named.programs(), named.consoles(),
                    named.plotted(), named.beacons(), Integer.parseInt(settings.getProperty("free")), named.island()) : named;
            out = Path.of(settings.getProperty("out", "control-bench"));
            warm = Double.parseDouble(settings.getProperty("warm", "60"));
            measure = Double.parseDouble(settings.getProperty("measure", "60"));
        }

        static String heap() {
            var r = Runtime.getRuntime();
            return String.format(Locale.ROOT, "heap %d of %d MB", (r.totalMemory() - r.freeMemory()) >> 20, r.maxMemory() >> 20);
        }

        void say(String format, Object... args) {
            String line = String.format(Locale.ROOT, format, args);
            System.out.println("control_bench " + line);
            report.append(line).append('\n');
        }

        /** One tick of the bench; true once its phases are written. */
        boolean step() {
            try {
                switch (stage) {
                    case -1 -> throw new IllegalStateException("control bench: failed at an earlier tick");
                    case 0 -> {
                        // A chunk of lines a step, the next only once the last chunk's ends stand committed.
                        if (lines.isEmpty()) plan();
                        for (int i = Math.max(0, placed - CHUNK); i < placed; i++) {
                            var l = lines.get(i);
                            if (world.committedDevice(l.ids[0]).isEmpty() || world.committedDevice(l.ids[l.cells() - 1]).isEmpty()) {
                                if (++waited % 200 == 0) say("stage 0, tick %d: %d of %d lines placed, the last chunk not committed; %s", waited, placed, lines.size(), heap());
                                return false;
                            }
                        }
                        if (placed < lines.size()) {
                            int to = Math.min(lines.size(), placed + CHUNK);
                            for (int i = placed; i < to; i++) place(lines.get(i));
                            placed = to;
                            return false;
                        }
                        finish();
                        stage = 1;
                        waited = 0;
                    }
                    case 1 -> {
                        // The valves stand committed before a sensor goes on, so no socket moves after it is wired.
                        int open = 0;
                        for (var l : lines)
                            if (l.valved && !world.committedDevice(l.valve()).map(d -> d.control() instanceof FlowControl.ControlValve).orElse(false)) open++;
                        if (open > 0) {
                            if (++waited % 200 == 0) say("stage 1, tick %d: %d valves not committed yet; %s", waited, open, heap());
                            return false;
                        }
                        say("stage 1 done after %d ticks: fitting the sensors; %s", waited, heap());
                        fitAll();
                        stage = 2;
                        waited = 0;
                    }
                    case 2 -> {
                        boolean wait = false;
                        for (var g : groups) for (var p : g) if (p == null) wait = true;
                        if (wait || !portsReady()) {
                            if (++waited % 200 == 0) say("stage 2, tick %d: ports not ready; %s", waited, heap());
                            return false;
                        }
                        say("stage 2 done after %d ticks: wiring; %s", waited, heap());
                        wireAll();
                        say("wired; configuring; %s", heap());
                        configure();
                        say("configured: settling; %s", heap());
                        stage = 3;
                        waited = 0;
                    }
                    case 3 -> {
                        // The engine runs the plant: 30 cadences, the loops settled.
                        if (++waited % 200 == 0) say("settling, tick %d; %s", waited, heap());
                        int settle = Integer.parseInt(settings.getProperty("settle", "3000"));
                        // With running=<page>: an operator watches that page over the last runningTicks of the settling, the
                        // engine running: the views the cadences send to a page that stays open.
                        var page = settings.getProperty("running", "");
                        if (!page.isEmpty() && running == null && waited >= settle - Integer.parseInt(settings.getProperty("runningTicks", "2000"))) {
                            running = open(page);
                            running.reset();
                            runningFrom = waited;
                        }
                        if (waited < settle) return false;
                        if (running != null) {
                            int ticks = waited - runningFrom;
                            say("running %s: %d views sent, %.1f kB, in %d ticks (%d cadences) with the engine running", page, running.views,
                                    running.bytes / 1024.0, ticks, ticks / 100);
                            if (page.equals("walls")) wallOperatorGone(running);
                            else running.player.closeContainer();
                            running = null;
                        }
                        stage = 4;
                        phases();
                        return true;
                    }
                    default -> {
                        return true;
                    }
                }
                return false;
            } catch (Exception | Error e) {
                say("FAILED at stage %d: %s; %s", stage, e, heap());
                e.printStackTrace();
                write();
                stage = -1;
                // Not GameTestAssertException: succeedWhen would take that for "not yet" and ask again.
                throw new IllegalStateException("control bench: " + e, e);
            }
        }

        // ---- The plant ----

        static final int CHUNK = 40;

        /** The plant's lines and its forced chunks; nothing placed yet. */
        void plan() {
            var origin = helper.absolutePos(new BlockPos(4, 1, 4));
            int valved = plant.loops() + 2 * plant.programs();
            int free = (plant.free() + 1) / 2;
            int total = valved + free, perColumn = 40;
            if (plant.island() > 0) lines.add(new Line(origin, false, plant.island() + 1));
            else
                for (int i = 0; i < total; i++)
                    lines.add(new Line(origin.offset(12 * (i / perColumn), 0, 4 * (i % perColumn)), i < valved));
            // Force the area's chunks, as a player standing at the plant would keep them.
            int far = lines.stream().mapToInt(l -> l.at.getX() + l.cells() + 12).max().orElseThrow();
            for (int cx = origin.getX() >> 4; cx <= far >> 4; cx++)
                for (int cz = origin.getZ() >> 4; cz <= (origin.getZ() + 4 * perColumn) >> 4; cz++) level.setChunkForced(cx, cz, true);
        }

        /** Line {@code l}: its blocks, its charge and its valve. */
        void place(Line l) {
            var nitrogen = FluidDeviceSpec.nitrogen(MaterialRuntime.active()).composition();
            {
                level.setBlock(l.cell(0), ModBlocks.FLUID_GENERATOR.get().defaultBlockState(), 3);
                for (int i = 1; i <= l.pipes; i++)
                    level.setBlock(l.cell(i), ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING, Direction.EAST), 3);
                level.setBlock(l.cell(l.pipes + 1), ModBlocks.FLUID_VOID.get().defaultBlockState(), 3);
                l.ids = new long[l.cells()];
                for (int i = 0; i < l.cells(); i++) l.ids[i] = ((FluidDeviceBlockEntity) level.getBlockEntity(l.cell(i))).fluidIdentity();
                TankCharge.run(world, l.ids[0], new FluidDeviceSpec(1, 298.15, 150_000, nitrogen));
                for (int i = 0; i < l.cells(); i++) used.add(l.cell(i));
                if (l.valved) {
                    if (!world.installPipePressureValve(l.valve(), PhysicalFluidTopology.Direction.EAST)) throw new IllegalStateException("valve not queued at " + l.cell(5));
                    world.instruments().legacyInstalled(l.valve(), Instrument.Type.PRESSURE_VALVE);
                    var e = (FluidDeviceBlockEntity) level.getBlockEntity(l.cell(5));
                    e.refreshGeometry(e.bore(), true);
                }
            }
        }

        /** The boxes, consoles and beacons, once every line stands committed. */
        void finish() {
            int valved = plant.loops() + 2 * plant.programs();
            // The boxes: a simple loop beside each of the first lines, a program box beside each pair after them.
            for (int i = 0; i < plant.loops(); i++) boxes.add(panel(lines.get(i).cell(5).south(), false));
            for (int k = 0; k < plant.programs(); k++) boxes.add(panel(lines.get(plant.loops() + 2 * k).cell(5).south(), false));
            // The consoles and beacons beyond the voids.
            // Console c serves lines [groupStart(c), groupStart(c + 1)), each at its first line.
            if (plant.island() > 0) consoles.add(panel(lines.getFirst().at.north(3), true));
            else for (int c = 0; c < plant.consoles(); c++) consoles.add(panel(lines.get(groupStart(c)).cell(9), true));
            for (int b = 0; b < plant.beacons(); b++) {
                var at = lines.get(b * lines.size() / Math.max(1, plant.beacons())).cell(10).above();
                level.setBlock(at, ModBlocks.ALARM_BEACON.get().defaultBlockState().setValue(AlarmBeaconBlock.FACING, Direction.UP), 3);
                var beacon = (AlarmBeaconBlockEntity) level.getBlockEntity(at);
                world.controls().loaded(beacon);
                beacons.add(beacon);
                used.add(at);
            }
            // The walls: wall w above console w's first line, its screen facing south, its origin the lowest westmost panel.
            int walls = Math.min(Integer.parseInt(settings.getProperty("walls", "0")), consoles.size());
            int cols = Integer.parseInt(settings.getProperty("wallCols", "4")), rows = Integer.parseInt(settings.getProperty("wallRows", "2"));
            var dimension = level.dimension().location().toString();
            for (int w = 0; w < walls; w++) {
                var origin = lines.get(groupStart(w)).cell(1).above(3);
                for (int x = 0; x < cols; x++)
                    for (int y = 0; y < rows; y++) {
                        var at = origin.offset(x, y, 0);
                        level.setBlock(at, ModBlocks.DISPLAY_PANEL.get().defaultBlockState()
                                .setValue(com.wormzjl.icheme.world.level.block.DisplayPanelBlock.FACING, Direction.SOUTH), 3);
                        used.add(at);
                    }
                var wall = world.controls().facts().panels().stream()
                        .filter(p -> p.isWall() && p.dimension().equals(dimension) && p.position().equals(origin)).findFirst()
                        .orElseThrow(() -> new IllegalStateException("no wall formed at " + origin));
                wallIds.add(wall.id());
                wallOrigins.add(origin);
            }
            say("plant %s: %d lines (%d valved), %d boxes, %d consoles, %d beacons, %d walls of %d by %d", plant.name(), lines.size(), valved, boxes.size(),
                    consoles.size(), beacons.size(), wallIds.size(), cols, rows);
        }

        /**
         * Console {@code c}'s first line ({@code lines.size()} past the last): the lines split in units (a loop's line, a program's
         * pair, a free line), balanced over the consoles, so a program's two valves share its box's cable.
         */
        int groupStart(int c) {
            if (c >= plant.consoles()) return lines.size();
            var starts = new ArrayList<Integer>();
            for (int i = 0; i < lines.size(); i += i >= plant.loops() && i < plant.loops() + 2 * plant.programs() ? 2 : 1) starts.add(i);
            return starts.get(c * starts.size() / plant.consoles());
        }

        ControlPanelBlockEntity panel(BlockPos at, boolean dcs) {
            var block = dcs ? ModBlocks.DCS.get() : ModBlocks.LOCAL_CONTROLLER.get();
            level.setBlock(at, block.defaultBlockState().setValue(ControlPanelBlock.FACING, Direction.NORTH), 3);
            if (dcs) ModBlocks.DCS.get().complete(level, at);
            var box = (ControlPanelBlockEntity) level.getBlockEntity(at);
            world.controls().loaded(box);
            used.add(at.immutable());
            if (dcs) used.add(at.above().immutable());
            return box;
        }

        void fitAll() {
            if (plant.island() > 0) {
                var l = lines.getFirst();
                for (int i = 1; i <= plant.island(); i++) l.probes.add(fit(l.cell(i), Sensor.Kind.PRESSURE, ModItems.PRESSURE_PROBE.get()));
                return;
            }
            for (var l : lines) {
                l.flow = fit(l.cell(1), Sensor.Kind.FLOW, ModItems.FLOWMETER.get());
                l.pressure = fit(l.cell(3), Sensor.Kind.PRESSURE, ModItems.PRESSURE_PROBE.get());
            }
        }

        UUID fit(BlockPos host, Sensor.Kind kind, net.minecraft.world.item.Item item) {
            var h = InstrumentHosts.at(level, host);
            if (h == null) throw new IllegalStateException("No instrument host at " + host.toShortString());
            var fitter = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "BenchFitter"));
            fitter.setGameMode(GameType.CREATIVE);
            fitter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
            for (var m : Sensor.mounts(h, kind)) {
                var eye = m.centre().add(m.normal().scale(1.6));
                fitter.moveTo(eye.x, eye.y - fitter.getEyeHeight(), eye.z);
                fitter.lookAt(EntityAnchorArgument.Anchor.EYES, m.centre());
                world.instruments().requestSensor(fitter, InteractionHand.MAIN_HAND, kind);
                for (var s : world.instruments().allSensors())
                    if (s.key().host() == h.identity() && s.kind() == kind) return s.instance();
            }
            throw new IllegalStateException("The " + kind + " sensor did not fit on " + host.toShortString());
        }

        DataPort port(BlockPos at) {
            return ((FluidDeviceBlockEntity) level.getBlockEntity(at)).instruments().dataPort();
        }

        boolean portsReady() {
            if (plant.island() > 0) {
                for (int i = 1; i <= plant.island(); i++) if (port(lines.getFirst().cell(i)) == null) return false;
                return consoles.getFirst().dataPort() != null;
            }
            for (var l : lines) if (port(l.cell(1)) == null || port(l.cell(3)) == null || l.valved && port(l.cell(5)) == null) return false;
            for (var b : boxes) if (b.dataPort() == null) return false;
            for (var c : consoles) if (c.dataPort() == null) return false;
            for (var b : beacons) if (b.dataPort() == null) return false;
            return true;
        }

        /** One cable a console's group: the console, then each line's sockets and its box, then the group's beacons. */
        void wireAll() {
            if (plant.island() > 0) {
                var ports = new ArrayList<DataPort>();
                ports.add(consoles.getFirst().dataPort());
                for (int i = 1; i <= plant.island(); i++) ports.add(port(lines.getFirst().cell(i)));
                wire(ports);
                return;
            }
            var boxAt = new HashMap<BlockPos, ControlPanelBlockEntity>();
            for (var b : boxes) boxAt.put(b.getBlockPos(), b);
            for (int c = 0; c < consoles.size(); c++) {
                var ports = new ArrayList<DataPort>();
                ports.add(consoles.get(c).dataPort());
                for (int i = groupStart(c); i < groupStart(c + 1); i++) {
                    var l = lines.get(i);
                    ports.add(port(l.cell(1)));
                    ports.add(port(l.cell(3)));
                    if (l.valved) ports.add(port(l.cell(5)));
                    var box = boxAt.get(l.cell(5).south());
                    if (box != null) ports.add(box.dataPort());
                    for (var b : beacons) if (b.getBlockPos().equals(l.cell(10).above())) ports.add(b.dataPort());
                }
                if (c < wallIds.size()) ports.add(world.controls().facts().port(wallIds.get(c)));
                wire(ports);
            }
        }

        /** Cable facts through {@code ports} in order, on free cells no other cable of the bench holds (ControlLoopGameTests.wire). */
        void wire(List<DataPort> ports) {
            var path = new ArrayList<BlockPos>();
            for (int i = 0; i + 1 < ports.size(); i++) {
                var leg = route(ports.get(i).cell(), ports.get(i + 1).cell());
                if (!path.isEmpty()) leg.remove(0);
                path.addAll(leg);
            }
            var joints = new LinkedHashMap<BlockPos, ConduitGeometry.Key>();
            for (int i = 0; i < path.size(); i++) {
                var cell = path.get(i);
                var key = joints.getOrDefault(cell, new ConduitGeometry.Key(0, 0));
                for (int j : new int[]{i - 1, i + 1})
                    if (j >= 0 && j < path.size() && !path.get(j).equals(cell)) {
                        var s = path.get(j).subtract(cell);
                        key = key.connect(Direction.fromDelta(s.getX(), s.getY(), s.getZ()).ordinal(), 0, 0);
                    }
                joints.put(cell, key);
            }
            var ends = new HashMap<BlockPos, Map<Direction, UUID>>();
            for (var port : ports) {
                joints.put(port.cell(), joints.get(port.cell()).connect(port.face().ordinal(), port.u(), port.v()));
                ends.computeIfAbsent(port.cell(), c -> new EnumMap<>(Direction.class)).put(port.face(), port.id());
            }
            var dimension = level.dimension().location().toString();
            for (var e : joints.entrySet())
                world.controls().cable(new DataBus.Cable(new DataBus.Site(dimension, e.getKey(), 0), e.getValue(), 0, ends.getOrDefault(e.getKey(), Map.of())));
            used.addAll(joints.keySet());
        }

        /** The shortest path of free air cells no bench cable holds, from {@code from} to {@code to}, both included. */
        List<BlockPos> route(BlockPos from, BlockPos to) {
            var previous = new HashMap<BlockPos, BlockPos>();
            var queue = new ArrayDeque<BlockPos>();
            previous.put(from, from);
            queue.add(from);
            while (!queue.isEmpty()) {
                var cell = queue.removeFirst();
                if (cell.equals(to)) {
                    var path = new ArrayList<BlockPos>();
                    for (var c = to; !c.equals(from); c = previous.get(c)) path.add(0, c);
                    path.add(0, from);
                    return path;
                }
                for (var d : Direction.values()) {
                    var next = cell.relative(d);
                    if (previous.containsKey(next) || outside(next, from, to) || next.getY() < from.getY() - 1 || next.getY() > from.getY() + 3) continue;
                    if (!next.equals(to) && (used.contains(next) || !level.getBlockState(next).isAir())) continue;
                    previous.put(next, cell);
                    if (previous.size() > 200_000) throw new IllegalStateException("cable search too wide from " + from + " to " + to);
                    queue.addLast(next);
                }
            }
            throw new IllegalStateException("No free cable path from " + from + " to " + to);
        }

        /** Whether {@code cell} lies outside the search box: the two ends' box, 16 blocks wider on each side in x and z. */
        static boolean outside(BlockPos cell, BlockPos from, BlockPos to) {
            return cell.getX() < Math.min(from.getX(), to.getX()) - 16 || cell.getX() > Math.max(from.getX(), to.getX()) + 16
                    || cell.getZ() < Math.min(from.getZ(), to.getZ()) - 16 || cell.getZ() > Math.max(from.getZ(), to.getZ()) + 16;
        }

        /** Settings as facts (the GameTests' setup form): loops, programs, the consoles' plotted readings, the beacons' alarms. */
        void configure() {
            var facts = world.controls().facts();
            for (int i = 0; i < plant.loops(); i++) {
                var l = lines.get(i);
                boolean flow = i % 2 == 0;
                var box = boxes.get(i);
                var p = facts.panel(box.identity());
                facts.panel(p.edit(new ControlSettings(String.format(Locale.ROOT, flow ? "FIC-%03d" : "PIC-%03d", i), true, flow ? l.flow : l.pressure, l.valve(),
                        flow ? Sensor.Unit.KILOGRAM_PER_SECOND : Sensor.Unit.ABSOLUTE_PASCAL, flow ? .05 : 1.3e5, ControlSettings.Action.OUTLET)));
            }
            for (int k = 0; k < plant.programs(); k++) {
                var a = lines.get(plant.loops() + 2 * k);
                var b = lines.get(plant.loops() + 2 * k + 1);
                var box = boxes.get(plant.loops() + k);
                var p = facts.panel(box.identity());
                facts.panel(p.edit(p.settings(), program(a, b)));
            }
            int c = 0;
            for (var console : consoles) {
                var p = facts.panel(console.identity());
                var plotted = new ArrayList<UUID>();
                // The console's own lines (wireAll's groups), a pressure pen each, up to the plant's count.
                for (int i = groupStart(c); i < groupStart(c + 1) && plotted.size() < plant.plotted(); i++)
                    plotted.add(lines.get(i).pressure);
                facts.panel(p.edit(p.settings(), p.program(), plotted));
                c++;
            }
            for (int i = 0; i < beacons.size(); i++) {
                var l = lines.get(i * lines.size() / beacons.size());
                var id = beacons.get(i).identity();
                facts.alarm(facts.alarm(id).edit(new AlarmSettings(String.format(Locale.ROOT, "PAH-%03d", i), true, AlarmSettings.Source.INPUT, l.pressure,
                        Sensor.Unit.ABSOLUTE_PASCAL, AlarmSettings.Comparison.ABOVE, 1.4e5)));
            }
        }

        /** A cascade (pressure over flow on valve a) and a ratio (valve b follows a's flow): 10 blocks, 3 tags, 2 handles. */
        static ProgramFacts program(Line a, Line b) {
            var outA = ControlOutput.of(a.valve(), ControlOutput.Kind.VALVE_MASS_FLOW);
            var outB = ControlOutput.of(b.valve(), ControlOutput.Kind.VALVE_MASS_FLOW);
            var blocks = List.<Block>of(
                    new Block.Tag("pv", a.pressure, Dimension.PRESSURE),
                    new Block.Constant("sp", Dimension.PRESSURE, 1.3e5),
                    new Block.Hold("outer", 0, .2, Block.Hold.Action.AUTO, Dimension.MASS_FLOW),
                    new Block.Tag("flow", a.flow, Dimension.MASS_FLOW),
                    new Block.Hold("inner", 0, .2, Block.Hold.Action.AUTO, Dimension.MASS_FLOW),
                    new Block.Handle("out", outA.id(), Block.Handle.Fail.HOLD, 0),
                    new Block.Tag("wild", a.flow, Dimension.MASS_FLOW),
                    new Block.Entry("k", Dimension.NUMBER, .5),
                    new Block.Ratio("ratio"),
                    new Block.Handle("out2", outB.id(), Block.Handle.Fail.HOLD, 0));
            var wires = List.of(new Wire("pv", 0, "outer", 0), new Wire("sp", 0, "outer", 1), new Wire("flow", 0, "inner", 0), new Wire("outer", 0, "inner", 1),
                    new Wire("inner", 0, "out", 0), new Wire("wild", 0, "ratio", 0), new Wire("k", 0, "ratio", 1), new Wire("ratio", 0, "out2", 0));
            var places = new HashMap<String, ProgramFacts.Place>();
            for (int i = 0; i < blocks.size(); i++) places.put(blocks.get(i).id(), new ProgramFacts.Place(60 * (i % 5), 40 * (i / 5)));
            return new ProgramFacts(true, new Program(blocks, wires), places, Map.of("out", outA, "out2", outB));
        }

        // ---- The phases ----

        static final com.sun.management.ThreadMXBean THREADS = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

        long nextCadence() {
            if (cadence == 0) cadence = (world.onlineTick() / ControlService.CADENCE + 1) * ControlService.CADENCE;
            else cadence += ControlService.CADENCE;
            return cadence;
        }

        void phases() throws Exception {
            Files.createDirectories(out);
            say("plant %s at online tick %d; %d sensors; warm %.0f s, measure %.0f s; the engine stands still in a timed window", plant.name(), world.onlineTick(),
                    world.instruments().allSensors().size(), warm, measure);
            var all = plant.island() > 0 ? "watched:tags" : "bits,cadence-settled,cadence,watched:flowsheet,watched:tags,watched:trends,watched:box,decide,edit,ram,none";
            for (var phase : settings.getProperty("phases", all).split(",")) {
                say("== %s", phase);
                switch (phase.split(":")[0]) {
                    case "bits" -> bits();
                    case "cadence-settled" -> timed("cadence-settled-" + plant.name(), () -> world.controls().tick(nextCadence()), null);
                    case "cadence" -> timed("cadence-" + plant.name(), () -> {
                        restart();
                        world.controls().tick(nextCadence());
                    }, null);
                    case "watched" -> watched(phase.split(":")[1]);
                    case "decide" -> decide();
                    case "edit" -> edit();
                    case "ram" -> ram();
                    case "none" -> none();
                    default -> throw new IllegalArgumentException(phase);
                }
                write();
            }
        }

        /** The first cadence again ({@code started} false): every running box is due, as where no box is settled. */
        void restart() throws Exception {
            var f = ControlService.class.getDeclaredField("started");
            f.setAccessible(true);
            f.setBoolean(world.controls(), false);
        }

        void write() {
            try {
                Files.createDirectories(out);
                Files.writeString(out.resolve("server-" + plant.name() + ".txt"), report);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        interface Op {
            void run() throws Exception;
        }

        /**
         * {@code op} for {@link #warm} s, then {@link #measure} s, on the server thread: wall time per call (mean, p50, p99), thread
         * CPU per call as the window's total over the calls (Windows counts thread CPU in 15.6 ms steps), allocated bytes per call,
         * GC; with {@code sent} the views' bytes per call.
         */
        void timed(String name, Op op, Capture sent) throws Exception {
            long end = System.nanoTime() + (long) (warm * 1e9);
            int warmCalls = 0;
            do {
                op.run();
                warmCalls++;
            } while (System.nanoTime() < end);
            System.gc();
            var gcs = ManagementFactory.getGarbageCollectorMXBeans();
            long gc0 = gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
            var recording = new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("profile"));
            recording.start();
            if (sent != null) sent.reset();
            long[] cpus = new long[1 << 16];
            int n = 0;
            long alloc0 = THREADS.getCurrentThreadAllocatedBytes(), cpu0 = THREADS.getCurrentThreadCpuTime(), began = System.nanoTime();
            end = began + (long) (measure * 1e9);
            long now = began, calls = 0;
            // At most 2^22 call times kept: when full, every other one goes and only every stride-th call is kept from then on
            // (an op of nanoseconds makes billions of calls in a window).
            int stride = 1;
            do {
                op.run();
                long after = System.nanoTime();
                if (calls++ % stride == 0) {
                    if (n == cpus.length) {
                        if (n < 1 << 22) cpus = Arrays.copyOf(cpus, n * 2);
                        else {
                            for (int i = 0; i < n / 2; i++) cpus[i] = cpus[2 * i];
                            n /= 2;
                            stride *= 2;
                        }
                    }
                    cpus[n++] = after - now;
                }
                now = after;
            } while (now < end);
            long took = now - began, alloc = THREADS.getCurrentThreadAllocatedBytes() - alloc0, cpu = THREADS.getCurrentThreadCpuTime() - cpu0;
            recording.stop();
            recording.dump(out.resolve(name + ".jfr"));
            recording.close();
            var c = Arrays.copyOf(cpus, n);
            Arrays.sort(c);
            say("%s: %d warm-up calls, %d measured in %.1f s (shared machine)", name, warmCalls, n, took / 1e9);
            say("  wall ms: mean %.4f  p50 %.4f  p99 %.4f  max %.4f; thread CPU ms per call %.4f", took / 1e6 / n, c[n / 2] / 1e6, c[Math.min(n - 1, (int) (n * .99))] / 1e6, c[n - 1] / 1e6, cpu / 1e6 / n);
            say("  allocated per call: %.1f kB; GC %d collections", alloc / 1024.0 / n, gcs.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum() - gc0);
            if (sent != null) say("  sent per call: %.0f views, %.1f kB (view tags as NBT); by payload: %s", sent.views / (double) n, sent.bytes / 1024.0 / n, sent.byType(n));
        }

        // ---- Watched pages ----

        /** One open menu: a console on {@code page} (flowsheet, tags, trends, picker), or a box's own page ({@code box}). */
        void watched(String page) throws Exception {
            var capture = open(page);
            timed("watched-" + page + "-" + plant.name(), () -> world.controls().tick(nextCadence()), capture);
            if (page.equals("walls")) wallOperatorGone(capture);
            else capture.player.closeContainer();
        }

        /**
         * An operator among the walls, on the server's player list (the wall feed sends by it and keeps a watcher only while it is
         * online), watching every wall: as a client asks with {@code ControlNetwork.WallWatch}.
         */
        @SuppressWarnings("unchecked")
        Capture wallOperator() throws Exception {
            if (wallIds.isEmpty()) throw new IllegalStateException("no walls: set walls=<n>");
            long x = 0, y = 0, z = 0;
            for (var o : wallOrigins) {
                x += o.getX();
                y += o.getY();
                z += o.getZ();
            }
            int n = wallOrigins.size();
            var capture = operator(new BlockPos((int) (x / n), (int) (y / n), (int) (z / n) + 3));
            var list = level.getServer().getPlayerList();
            ((List<ServerPlayer>) field(list, "players")).add(capture.player);
            ((Map<UUID, ServerPlayer>) field(list, "playersByUUID")).put(capture.player.getUUID(), capture.player);
            world.controls().watchWalls(capture.player, wallOrigins, List.of());
            var feed = field(field(world.controls(), "publication"), "walls");
            int watched = ((Map<?, ?>) field(feed, "byPlayer")).values().stream().mapToInt(s -> ((Set<?>) s).size()).sum();
            say("  %d of %d walls watched; %d views at the watch", watched, n, capture.views);
            capture.reset();
            return capture;
        }

        @SuppressWarnings("unchecked")
        void wallOperatorGone(Capture capture) throws Exception {
            world.controls().watchWalls(capture.player, List.of(), wallOrigins);
            var list = level.getServer().getPlayerList();
            ((List<ServerPlayer>) field(list, "players")).remove(capture.player);
            ((Map<UUID, ServerPlayer>) field(list, "playersByUUID")).remove(capture.player.getUUID());
        }

        /** An operator with page {@code page} open: {@code box} the first program box, else the first console on that tab. */
        Capture open(String page) throws Exception {
            if (page.equals("walls")) return wallOperator();
            var capture = operator(page.equals("box") ? boxes.get(plant.loops()).getBlockPos() : consoles.getFirst().getBlockPos());
            if (page.equals("box")) {
                ControlPanelMenu.open(capture.player, boxes.get(plant.loops()).getBlockPos());
            } else {
                ControlPanelMenu.open(capture.player, consoles.getFirst().getBlockPos());
                var menu = (ControlPanelMenu) capture.player.containerMenu;
                var tab = switch (page) {
                    case "tags" -> DcsView.Tab.TAGS;
                    case "trends", "picker" -> DcsView.Tab.TRENDS;
                    default -> DcsView.Tab.FLOWSHEET;
                };
                world.controls().browse(menu, 0, 0, tab, DcsView.TagKind.ALL, "", 0, DcsView.Span.TWO_HOURS, page.equals("picker"), null, "", "");
            }
            if (!(capture.player.containerMenu instanceof ControlPanelMenu)) throw new IllegalStateException("the menu did not open on " + page);
            return capture;
        }

        Capture operator(BlockPos at) {
            var p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "BenchOperator"), ClientInformation.createDefault());
            var capture = new Capture(p);
            p.setGameMode(GameType.CREATIVE);
            p.moveTo(at.getX() + 1.5, at.getY(), at.getZ() + .5);
            return capture;
        }

        // ---- decide, edit, ram, none ----

        void decide() throws Exception {
            var owners = new ArrayList<Long>();
            @SuppressWarnings("unchecked") var owner0 = (java.util.function.LongFunction<Long>) field(world.controls(), "owners");
            for (var l : lines) if (l.valved) {
                var owner = owner0.apply(l.valve());
                if (owner != null) owners.add(owner);
            }
            if (owners.isEmpty()) throw new IllegalStateException("no island owns a valve");
            var one = List.of(owners.getFirst());
            timed("decide-one-" + plant.name(), () -> {
                world.controls().committed(one);
                world.controls().decide();
            }, null);
            timed("decide-all-" + plant.name(), () -> {
                world.controls().committed(owners);
                world.controls().decide();
            }, null);
            timed("decide-none-" + plant.name(), () -> world.controls().decide(), null);
        }

        /** One queued settings edit and one program edit, each through to its answer at the next cadence; the cadence's own cost is in it. */
        void edit() throws Exception {
            var capture = operator(boxes.getFirst().getBlockPos());
            ControlPanelMenu.open(capture.player, boxes.getFirst().getBlockPos());
            var menu = (ControlPanelMenu) capture.player.containerMenu;
            var id = boxes.getFirst().identity();
            long[] sequence = {100};
            timed("edit-settings-" + plant.name(), () -> {
                var p = world.controls().facts().panel(id);
                var s = p.settings();
                world.controls().edit(menu, ++sequence[0], id, p.revision(),
                        new ControlSettings(s.name(), s.enabled(), s.sensor(), s.output(), s.unit(), s.target() * (sequence[0] % 2 == 0 ? 1.01 : 1 / 1.01), s.action()));
                world.controls().tick(nextCadence());
            }, capture);
            capture.player.closeContainer();
            var program = boxes.get(plant.loops());
            ControlPanelMenu.open(capture.player, program.getBlockPos());
            var pm = (ControlPanelMenu) capture.player.containerMenu;
            var pid = program.identity();
            timed("edit-program-" + plant.name(), () -> {
                var p = world.controls().facts().panel(pid);
                var f = p.program();
                var blocks = new ArrayList<>(f.program().blocks());
                blocks.set(1, new Block.Constant("sp", Dimension.PRESSURE, sequence[0]++ % 2 == 0 ? 1.3e5 : 1.31e5));
                world.controls().program(pm, sequence[0], pid, p.revision(), new ProgramFacts(f.enabled(), new Program(blocks, f.program().wires()), f.places(), f.handles()));
                world.controls().tick(nextCadence());
            }, capture);
            capture.player.closeContainer();
        }

        static long used() throws InterruptedException {
            long best = Long.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                System.gc();
                Thread.sleep(60);
                best = Math.min(best, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
            }
            return best;
        }

        <T> T retained(String what, java.util.function.Supplier<T> make) throws InterruptedException {
            long before = used();
            T kept = make.get();
            long after = used();
            say("  %-58s %9.1f kB", what, (after - before) / 1024.0);
            return kept;
        }

        /** Retained heap of copies: the control facts (save and load), a console's cached publication per page, the trend store's rings. */
        void ram() throws Exception {
            var facts = world.controls().facts();
            var provider = level.registryAccess();
            var saved = facts.save(new CompoundTag(), provider);
            say("control facts saved: %d bytes as NBT", nbtBytes(saved));
            var kept = new ArrayList<Object>();
            kept.add(retained("control facts, a copy (save then load)", () -> ControlFacts.load(saved.copy())));
            var publication = field(world.controls(), "publication");
            var published = (Map<?, ?>) field(publication, "published");
            var cached = published.get(consoles.getFirst().identity());
            if (cached != null) {
                var accessor = cached.getClass().getDeclaredMethod("view");
                accessor.setAccessible(true);
                var view = (CompoundTag) accessor.invoke(cached);
                say("a console's cached snapshot: %d bytes as NBT", nbtBytes(view));
                kept.add(retained("a console's cached snapshot, a copy", view::copy));
            }
            var trends = field(world.controls(), "trends");
            // The rings: one float[SAMPLES] a plotted reading a console, allocated whole at the first sample.
            int rings = 0, samples = 0;
            for (var console : ((Map<?, ?>) field(trends, "consoles")).values())
                for (var ring : ((Map<?, ?>) field(console, "rings")).values()) {
                    rings++;
                    samples = ((float[]) field(ring, "values")).length;
                }
            say("trend store: %d rings of %d floats: %.1f kB of samples", rings, samples, rings * (samples * 4 + 16) / 1024.0);
            if (!wallIds.isEmpty()) {
                var wall = published.get(wallIds.getFirst());
                if (wall != null) {
                    var accessor = wall.getClass().getDeclaredMethod("view");
                    accessor.setAccessible(true);
                    var view = (CompoundTag) accessor.invoke(wall);
                    say("a wall's cached snapshot: %d bytes as NBT; its view (what a watcher is sent): %d bytes", nbtBytes(view),
                            view.contains("wallView") ? nbtBytes(view.getCompound("wallView")) : 0);
                    kept.add(retained("a wall's cached snapshot, a copy", view::copy));
                }
                var p = world.controls().facts().panel(wallIds.getFirst());
                int cols = p.wall().cols(), rows = p.wall().rows();
                say("a wall's picture on a client: %d by %d panels of 128 px, RGBA: %.2f MB", cols, rows, cols * rows * 128 * 128 * 4 / 1048576.0);
            }
            if (kept.isEmpty()) throw new IllegalStateException("nothing measured");
        }

        /** The large plant's sensors and cables with no panel, beacon or watcher: the emptiness test alone. */
        void none() throws Exception {
            for (var b : boxes) world.controls().removePanel(b.identity());
            for (var c : consoles) world.controls().removePanel(c.identity());
            // The walls are DCS stations too: none means none.
            for (var w : wallIds) world.controls().removePanel(w);
            for (var b : beacons) world.controls().removeAlarm(b.identity());
            for (int i = 0; i < 3; i++) world.controls().tick(nextCadence());
            timed("none-" + plant.name(), () -> world.controls().tick(nextCadence()), null);
        }

        static Object field(Object owner, String name) throws Exception {
            for (var t = owner.getClass(); t != null; t = t.getSuperclass())
                try {
                    var f = t.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(owner);
                } catch (NoSuchFieldException next) {
                    // a superclass's
                }
            throw new NoSuchFieldException(name);
        }

        // ---- Results, exactly ----

        /**
         * 20 cadences of every box due, written to {@code bits-<plant>.txt} as their structure (main thread, 2026-12-03, bits A):
         * each box's status, the plans the engine reads (keys, sources, sensors, revisions), a program's cells by shape, and a
         * console's and a box's published views by their keys; ids as stable names (a panel by its position, a sensor by its
         * host and mount). Numbers are masked ({@link #mask}): the engine settles a little differently each run, its solves
         * finishing on worker threads, so two runs of one code agree in this structure and not in the values. A change that must
         * keep results is checked by this file before and after, and by its tests for the values.
         */
        void bits() throws Exception {
            var names = new HashMap<String, String>();
            var facts = world.controls().facts();
            for (var p : facts.panels()) names.put(p.id().toString(), "panel@" + helper.relativePos(p.position()).toShortString());
            for (var s : world.instruments().allSensors()) names.put(s.instance().toString(), "sensor@" + s.key().host() + "/" + s.key().mount());
            for (var b : beacons) names.put(b.identity().toString(), "beacon@" + helper.relativePos(b.getBlockPos()).toShortString());
            var console = operator(consoles.getFirst().getBlockPos());
            ControlPanelMenu.open(console.player, consoles.getFirst().getBlockPos());
            var cm = (ControlPanelMenu) console.player.containerMenu;
            world.controls().browse(cm, 0, 0, DcsView.Tab.TAGS, DcsView.TagKind.ALL, "", 0, DcsView.Span.TWO_HOURS, false, null, "", "");
            var box = operator(boxes.get(plant.loops()).getBlockPos());
            ControlPanelMenu.open(box.player, boxes.get(plant.loops()).getBlockPos());
            console.keep = box.keep = true;
            var text = new StringBuilder();
            for (int k = 0; k < 20; k++) {
                restart();
                long tick = nextCadence();
                world.controls().tick(tick);
                text.append("cadence ").append(k).append('\n');
                var statuses = new TreeMap<String, String>();
                ((Map<?, ?>) field(world.controls(), "statuses")).forEach((id, s) -> statuses.put(names.getOrDefault(id.toString(), id.toString()), String.valueOf(s)));
                statuses.forEach((id, s) -> text.append("status ").append(id).append(" = ").append(mask(s)).append('\n'));
                var plans = field(world.controls(), "plans");
                dumpFields(text, "plans", plans, names);
                for (var p : world.controls().facts().panels())
                    if (p.program() != null) {
                        var cells = new TreeMap<String, String>();
                        world.controls().facts().cells(p.id()).forEach((b, v) -> cells.put(b, v.length + " cells"));
                        text.append("cells ").append(names.get(p.id().toString())).append(' ').append(cells).append('\n');
                    }
                for (var view : console.kept) text.append("console view ").append(snbt(view.data(), names)).append('\n');
                for (var view : box.kept) text.append("box view ").append(snbt(view.data(), names)).append('\n');
                console.kept.clear();
                box.kept.clear();
            }
            console.player.closeContainer();
            box.player.closeContainer();
            Files.writeString(out.resolve("bits-" + plant.name() + ".txt"), text);
            say("bits: %d lines", text.chars().filter(ch -> ch == '\n').count());
        }

        /** A plans object's map fields, sorted by key text, ids named. */
        static void dumpFields(StringBuilder text, String path, Object owner, Map<String, String> names) throws Exception {
            for (var f : owner.getClass().getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                var v = f.get(owner);
                if (v instanceof Map<?, ?> map) {
                    var sorted = new TreeMap<String, String>();
                    map.forEach((k, x) -> sorted.put(name(String.valueOf(k), names), name(String.valueOf(x), names)));
                    text.append(path).append('.').append(f.getName()).append(' ').append(mask(sorted.toString())).append('\n');
                }
            }
        }

        static final java.util.regex.Pattern REAL =
                java.util.regex.Pattern.compile("-?\\d+\\.\\d+(?:[eE]-?\\d+)?[dDfF]?|-?\\d+[eE]-?\\d+[dDfF]?|-?\\d+[dDfF]\\b|NaN|-?Infinity");
        static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

        /** {@code text} with every real number (a double or a float, NaN, an infinity) as {@code #}; integers (ids, revisions, indices, counts) stay. */
        static String mask(String text) {
            return REAL.matcher(text).replaceAll("#");
        }

        static String name(String text, Map<String, String> names) {
            for (var e : names.entrySet()) if (text.contains(e.getKey())) text = text.replace(e.getKey(), e.getValue());
            return text;
        }

        /** A tag as text with its keys sorted and its ids named (UUIDs saved as int arrays are left as they are). */
        static String snbt(Tag tag, Map<String, String> names) {
            if (tag instanceof CompoundTag c) {
                var keys = new ArrayList<>(c.getAllKeys());
                Collections.sort(keys);
                var b = new StringBuilder("{");
                for (var k : keys) {
                    if (c.hasUUID(k)) b.append(k).append(':').append(names.getOrDefault(c.getUUID(k).toString(), c.getUUID(k).toString())).append(',');
                    else b.append(k).append(':').append(snbt(c.get(k), names)).append(',');
                }
                return b.append('}').toString();
            }
            if (tag instanceof ListTag l) {
                var b = new StringBuilder("[");
                for (var t : l) b.append(snbt(t, names)).append(',');
                return b.append(']').toString();
            }
            if (tag instanceof net.minecraft.nbt.StringTag) {
                // A text: an id is named; any other text's digits are masked (labels and values written as text move with the plant).
                var t = tag.getAsString();
                return ID.matcher(t).matches() ? names.getOrDefault(t, t) : "\"" + t.replaceAll("\\d", "#") + "\"";
            }
            if (tag instanceof net.minecraft.nbt.CollectionTag<?> array) return tag.getClass().getSimpleName() + "[" + array.size() + "]";
            return mask(name(tag.toString(), names));
        }
    }

    static int nbtBytes(CompoundTag tag) {
        try {
            var bytes = new ByteArrayOutputStream();
            try (var o = new DataOutputStream(bytes)) {
                net.minecraft.nbt.NbtIo.writeAnyTag(tag, o);
            }
            return bytes.size();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A menu owner's connection that counts the control views it is sent (their tags' NBT bytes) and drops everything. */
    static final class Capture extends ServerGamePacketListenerImpl {
        long views, bytes;
        final Map<String, long[]> types = new TreeMap<>();
        boolean keep;
        final List<ControlNetwork.View> kept = new ArrayList<>();

        Capture(ServerPlayer player) {
            super(player.server, new Connection(PacketFlow.SERVERBOUND) {
                @Override
                public void setListenerForServerboundHandshake(PacketListener listener) {}
            }, player, CommonListenerCookie.createInitial(player.getGameProfile(), false));
        }

        void reset() {
            views = bytes = 0;
            types.clear();
        }

        String byType(int n) {
            var b = new StringBuilder();
            types.forEach((k, v) -> b.append(String.format(Locale.ROOT, "%s %.2f a call, %.1f kB; ", k, v[0] / (double) n, v[1] / 1024.0 / n)));
            return b.toString();
        }

        @Override
        public void tick() {}

        /** Every channel: on the player list (the wall phases) the server asks, as its time sync each 20 ticks does. */
        @Override
        public boolean hasChannel(net.minecraft.resources.ResourceLocation channel) {
            return true;
        }

        @Override
        public void send(Packet<?> packet) {
            send(packet, null);
        }

        @Override
        public void send(Packet<?> packet, PacketSendListener listener) {
            if (!(packet instanceof ClientboundCustomPayloadPacket custom)) return;
            var payload = custom.payload();
            long size = 0;
            if (payload instanceof ControlNetwork.View view) {
                size = 4 + 16 + nbtBytes(view.data());
                views++;
                bytes += size;
                if (keep) kept.add(view);
            } else if (payload instanceof ControlNetwork.WallDisplay wall) {
                // The origin and the tick as at most 8 and 10 bytes; the view as NBT.
                size = 8 + 10 + nbtBytes(wall.view());
                views++;
                bytes += size;
            }
            var row = types.computeIfAbsent(payload.getClass().getSimpleName(), k -> new long[2]);
            row[0]++;
            row[1] += size;
        }

        @Override
        public void disconnect(Component reason) {}
    }
}
