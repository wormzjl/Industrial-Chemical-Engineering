package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.network.AssemblyNetwork;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.fluid.ColumnUnit;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore;
import com.wormzjl.icheme.runtime.control.ColumnCommands;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.ControlService;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A column's life in the world (batch 2026-10-28-column-operation, gates of plan C3, C4 and C6b): on the plant of
 * {@link ColumnOperationReviewWorld}, Start, the column running at its design feed with its ports splitting the islands,
 * its cooling water warmed by Q/(m c_p), a blocked product cutting the feed, Stop keeping the members' contents, and
 * dismantling booking the accounts. One plant takes one column's start, so the stages run in order on it. The test removes
 * what it placed, its result held until the cleanup is done.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ColumnOperationGameTests {
    private ColumnOperationGameTests() {}

    /** A menu open and a view advance no island (merge review, finding 8; code base review R5): a resting island's clock stays
     * where it stands, and the view shows the island at now, from its certificate. */
    @GameTest(template = "empty", timeoutTicks = 10000, batch = "column-read")
    public static void aMenuReadAdvancesNoIsland(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var pos = helper.absolutePos(new BlockPos(0, 1, 0));
        level.setBlock(pos, ModBlocks.FLUID_RESERVOIR.get().defaultBlockState(), 3);
        long device = ((FluidDeviceBlockEntity) level.getBlockEntity(pos)).fluidIdentity();
        java.util.function.LongSupplier committed = () -> world.diagnosticSnapshots().stream().filter(s -> s.graph().reservoirs().stream().anyMatch(n -> n.id() == device)).findFirst().orElseThrow().clock().committedTick();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(world.diagnosticSnapshots().stream().anyMatch(s -> s.certificate().isPresent() && s.graph().reservoirs().stream().anyMatch(n -> n.id() == device)), "Waiting for the tank to certify"))
                .thenIdle(60)
                .thenExecute(() -> {
                    long before = committed.getAsLong();
                    FluidNetwork.opening(world, device);
                    helper.assertTrue(committed.getAsLong() == before, "The read advanced the island past " + before);
                    // A view previews the resting island at now and changes nothing on it (code base review R5).
                    var view = world.view(device);
                    helper.assertTrue(committed.getAsLong() == before, "The view advanced the island past " + before);
                    helper.assertTrue(view.committedTick() > before, "The view should show the island at now, past its committed " + before + ": " + view.committedTick());
                    level.removeBlock(pos, false);
                })
                .thenWaitUntil(() -> helper.assertTrue(!world.capture().world().active().containsKey(device), "Waiting for topology cleanup"))
                .thenSucceed();
    }

    /** Liquid water near 40 C, J/(kg K): the heat balance of the condenser's tubes. */
    private static final double WATER_HEAT_CAPACITY = 4180;
    /** The heat balance's tolerance: the water's specific heat over this range, and a duty that moves a little between cycles. */
    private static final double HEAT_TOLERANCE = .05;
    /** The ticks before the water's balance is read: the fence the heat waits behind, the first cycles' duty washed out, the first short slice. */
    private static final int SETTLE_TICKS = 1100;
    /**
     * The ticks the water's outlet is averaged over, by slice length. A slice takes the 5 s cycles' heat that came due before it,
     * up to what the approach to the condenser allows, and the slices are shorter than the cycles: every fourth to tenth slice
     * takes what is left, some 10 K cooler. The mean closes the balance over those beats; one slice's weight stays small.
     */
    private static final int MEAN_TICKS = 1200;

    private static final class Life {
        final CrudeUnitPlant.Rig rig;
        final String[] failure = {null};
        Map<Long, double[]> before = Map.of();
        Set<Long> members = Set.of();
        double[] accounts;
        double[] destroyed;

        Life(CrudeUnitPlant.Rig rig) {
            this.rig = rig;
        }

        OperationView view() {
            return rig.plant.world.columnView(rig.plant.position(rig.plant.column.origin()));
        }

        ColumnUnit unit() {
            return rig.plant.world.column(rig.plant.position(rig.plant.column.origin()));
        }

        double feedRate(OperationView view) {
            return view.streams().stream().filter(s -> s.port() == Port.FEED).mapToDouble(OperationView.Stream::rate).sum();
        }

        double design() {
            return Arrays.stream(rig.input.feedComponentMolarFlowsMolPerSecond()).sum();
        }

        boolean failed() {
            return failure[0] != null;
        }

        /** Every node's inventory, by device, as the islands hold it now. */
        Map<Long, double[]> contents() {
            // On the world list by compound id: each island runs on its own list, which a Stop may change.
            var result = new HashMap<Long, double[]>();
            var world = rig.plant.world;
            for (var island : world.diagnosticSnapshots()) {
                var own = world.diagnosticModel(island.id());
                for (var node : island.graph().reservoirs())
                    result.put(node.id(), com.wormzjl.icheme.runtime.fluid.IslandSets.amounts(node.inventory().moles(), own, world.model()));
            }
            return result;
        }

        /** Runs {@code step} unless a stage failed, a step's exception its failure. */
        void stage(Runnable step) {
            if (failed()) return;
            try {
                step.run();
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("column_gametest stage failed", e);
            }
        }

        void check(boolean holds, String what) {
            if (!holds && failure[0] == null) failure[0] = what;
        }
    }

    @GameTest(template = "empty", timeoutTicks = 20000, batch = "column-operation")
    public static void aColumnRunsInItsPlantStopsAndLeaves(GameTestHelper helper) {
        var rig = ColumnOperationReviewWorld.rig(helper);
        var life = new Life(rig);
        var plant = rig.plant;
        try {
            rig.build();
        } catch (RuntimeException e) {
            life.failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("column_gametest build failed", e);
        }
        double[] warmed = new double[4];
        var probe = new WarmProbe();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || plant.valvesInstalled(), "Waiting for the valves"))
                .thenIdle(20)
                .thenExecute(() -> life.stage(() -> {
                    life.before = life.contents();
                    rig.start(life.failure);
                    probe.tick(life, "start", false);
                }))
                .thenWaitUntil(() -> {
                    boolean done = life.failed() || rig.paced() && atDesign(life);
                    probe.tick(life, "", false);
                    helper.assertTrue(done, "Waiting for the column at its design feed");
                })
                .thenExecute(() -> life.stage(() -> {
                    running(life);
                    probe.tick(life, "running", true);
                }))
                .thenWaitUntil(() -> {
                    boolean done = life.failed() || rig.paced() && warmedOver(life, warmed);
                    probe.tick(life, warmed[0] == SETTLE_TICKS + 1 ? "windowStart" : done ? "windowEnd" : "", true);
                    helper.assertTrue(done, "Waiting for the cooling water");
                })
                .thenExecute(() -> life.stage(() -> {
                    probe.tick(life, "warms mean=" + warmed[1] / warmed[3] + " ticks=" + warmed[3], true);
                    warms(life, warmed[1] / warmed[3]);
                    // Nothing downstream of the smallest product's valve: its buffer fills and cuts the feed.
                    plant.level.removeBlock(rig.sinks.get(2), false);
                }))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || rig.paced() && limited(life), "Waiting for the full buffer"))
                .thenExecute(() -> life.stage(() -> {
                    cut(life);
                    AssemblyService.stop(plant.level, plant.column.origin());
                }))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || stopped(life), "Waiting for the column to stop"))
                .thenExecute(() -> life.stage(() -> {
                    kept(life);
                    var unit = life.unit();
                    life.accounts = new double[unit.stations().getFirst().account().moles().length];
                    for (var s : unit.stations()) {
                        double[] n = s.account().moles();
                        for (int c = 0; c < n.length; c++) life.accounts[c] += n[c];
                    }
                    life.destroyed = plant.world.capture().world().destroyed().moles();
                }))
                .thenExecute(() -> {
                    var unit = life.failed() ? null : life.unit();
                    plant.remove();
                    if (unit != null) life.stage(() -> life.check(life.unit() == null, "A dismantled column leaves its unit"));
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant to leave"))
                .thenExecute(() -> {
                    life.stage(() -> booked(life));
                    plant.release();
                    if (life.failed()) helper.fail(life.failure[0]);
                })
                .thenSucceed();
    }

    /**
     * Stage 5 of the column failure modes batch (2026-11-10), the server checks stages 1 and 2 left: a DCS on one cable to
     * the column's data socket lists the column; its START runs it at its design, its APPLY of the design's set points and
     * its STOP are answered APPLIED and reach the unit; between them a blocked product raises {@code alarm_blocked} in the
     * DCS menu's publication.
     */
    @GameTest(template = "empty", timeoutTicks = 24000, batch = "column-dcs")
    public static void aDcsListsStartsAppliesStopsAndSeesABlockedProduct(GameTestHelper helper) {
        var rig = ColumnOperationReviewWorld.rig(helper);
        var life = new Life(rig);
        var plant = rig.plant;
        try {
            rig.build();
        } catch (RuntimeException e) {
            life.failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("column_gametest build failed", e);
        }
        BlockPos[] dcs = {null};
        long[] host = {0};
        ControlLoopGameTests.ViewCapture[] operator = {null};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || plant.valvesInstalled(), "Waiting for the valves"))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || PlantBuilder.port(plant, plant.column.origin(), CableMedium.DATA) != null, "Waiting for the column's data socket"))
                .thenExecute(() -> life.stage(() -> {
                    var socket = PlantBuilder.port(plant, plant.column.origin(), CableMedium.DATA);
                    host[0] = socket.host();
                    dcs[0] = consoleCell(plant, socket.cell());
                    var console = ColumnFailureModesReviewWorld.panel(plant, dcs[0], Direction.WEST, true);
                    PlantBuilder.lay(plant, List.of(console.dataPort(), socket), CableMedium.DATA);
                    var entry = AssemblyService.validate(plant.level, plant.controller());
                    life.check(entry != null && entry.status() == AssemblyStore.Status.COMPLETE, "The plant is complete: " + plant.faults());
                    operator[0] = ControlLoopGameTests.operator(plant.level, dcs[0]);
                    ControlPanelMenu.open(operator[0].player, dcs[0]);
                    plant.world.controls().selectColumn(ControlLoopGameTests.menu(helper, operator[0]), host[0]);
                }))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || listed(operator[0], host[0]), "Waiting for the DCS to list the column"))
                .thenExecute(() -> life.stage(() -> command(helper, plant, operator[0], 1, host[0], ColumnCommands.Action.START, List.of())))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || rig.paced() && atDesign(life) && answered(operator[0], 1), "Waiting for the DCS's Start"))
                .thenExecute(() -> life.stage(() -> {
                    life.check(answer(operator[0], 1).equals(ColumnCommands.APPLIED), "START is answered APPLIED: " + answer(operator[0], 1));
                    life.check(life.unit() != null && life.unit().running(), "START reached the unit");
                    var s = com.wormzjl.icheme.science.plant.column.Setpoints.of(java.util.Objects.requireNonNull(rig.design.trays().operating()));
                    var values = new java.util.ArrayList<Double>(List.of(s.feedRate(), s.condenserTemperature(), s.refluxRatio(), s.reboilerPerFeed()));
                    for (double d : s.steamPerFeed()) values.add(d);
                    for (double d : s.drawsPerFeed()) values.add(d);
                    for (double d : s.pumparoundsPerFeed()) values.add(d);
                    command(helper, plant, operator[0], 2, host[0], ColumnCommands.Action.APPLY, values);
                }))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || answered(operator[0], 2), "Waiting for the DCS's Apply"))
                .thenExecute(() -> life.stage(() -> {
                    life.check(answer(operator[0], 2).equals(ColumnCommands.APPLIED), "APPLY is answered APPLIED: " + answer(operator[0], 2));
                    life.check(life.unit().running(), "The column runs on after APPLY");
                    // Nothing downstream of the smallest product's valve: its buffer fills, BLOCKED.
                    plant.level.removeBlock(rig.sinks.get(2), false);
                }))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || rig.paced() && alarmed(operator[0], "BLOCKED"), "Waiting for alarm_blocked on the DCS"))
                .thenExecute(() -> life.stage(() -> command(helper, plant, operator[0], 3, host[0], ColumnCommands.Action.STOP, List.of())))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || answered(operator[0], 3) && stopped(life), "Waiting for the DCS's Stop"))
                .thenExecute(() -> life.stage(() -> life.check(answer(operator[0], 3).equals(ColumnCommands.APPLIED), "STOP is answered APPLIED: " + answer(operator[0], 3))))
                .thenExecute(() -> {
                    if (operator[0] != null) operator[0].player.closeContainer();
                    plant.remove();
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the plant to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (life.failed()) helper.fail(life.failure[0]);
                })
                .thenSucceed();
    }

    /** A restored console can read and run the entire plant while only the console's end of its cable is loaded. */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "column-dcs-unloaded")
    public static void aRestoredDcsRunsAnUnloadedColumnAndItsMembers(GameTestHelper helper) {
        var level = helper.getLevel();
        var remote = helper.absolutePos(BlockPos.ZERO).east(1536);
        level.getChunk(remote);
        var ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, remote.getX(), remote.getZ());
        var rig = CrudeUnitPlant.rig(level, new BlockPos(remote.getX(), ground, remote.getZ()), CrudeUnitPlant.Options.REVIEW);
        var fixture = new RemoteDcs(helper, rig);
        var life = fixture.life;
        var plant = rig.plant;
        life.stage(rig::build);
        helper.onEachTick(fixture::tick);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || plant.valvesInstalled()
                        && PlantBuilder.port(plant, plant.column.origin(), CableMedium.DATA) != null, "Waiting for the plant's valves and data socket"))
                .thenExecute(() -> life.stage(fixture::wire))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || fixture.unloaded(), "Waiting for every remote plant chunk to unload"))
                .thenExecute(() -> life.stage(fixture::open))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || fixture.view() != null, "Waiting for the restored DCS's Operation view"))
                .thenExecute(() -> life.stage(() -> {
                    life.check(listed(fixture.operator, fixture.host), "The wired column is listed from its saved socket");
                    var view = fixture.view();
                    life.check(view.phase() == OperationView.Phase.STOPPED && view.setpoints().feedRate() == fixture.design.feedRate()
                            && life.unit() == null, "The never-started column replays its design without creating an engine unit");
                    var set = fixture.design;
                    var values = new ArrayList<Double>(List.of(fixture.feed, set.condenserTemperature(), set.refluxRatio(), set.reboilerPerFeed()));
                    for (double value : set.steamPerFeed()) values.add(value);
                    for (double value : set.drawsPerFeed()) values.add(value);
                    for (double value : set.pumparoundsPerFeed()) values.add(value);
                    fixture.command(1, ColumnCommands.Action.APPLY, values);
                    fixture.command(2, ColumnCommands.Action.START, List.of());
                    fixture.command(1, ColumnCommands.Action.STOP, List.of());
                    life.check(life.unit() == null, "Both presses queue until the column cadence");
                }))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || answered(fixture.operator, 1) && answered(fixture.operator, 2),
                        "Waiting for the queued remote APPLY and START"))
                .thenExecute(() -> life.stage(() -> {
                    fixture.checkApplied(1, ColumnCommands.Action.APPLY);
                    fixture.checkApplied(2, ColumnCommands.Action.START);
                    var unit = life.unit();
                    life.check(unit != null && unit.running() && unit.setpoints().feedRate() == fixture.feed,
                            "START runs the column with its applied feed rate");
                    if (unit == null || !unit.running()) return;
                    life.check(fixture.view() != null && fixture.view().running(), "The console publishes the running Operation view");
                    life.check(unit.condensers().equals(fixture.condenser), "The remote condenser's water side remains assigned");
                    life.check(unit.utilities().pumparounds().equals(fixture.coolers), "Every remote pumparound's cooling side remains assigned");
                    life.check(unit.members().reflux().equals(fixture.pumps.getFirst())
                            && unit.members().pumparounds().equals(fixture.pumps.subList(1, fixture.pumps.size())),
                            "Every remote constructed pump remains assigned");
                    fixture.command(3, ColumnCommands.Action.STOP, List.of());
                }))
                .thenWaitUntil(() -> helper.assertTrue(life.failed() || answered(fixture.operator, 3), "Waiting for remote STOP"))
                .thenExecute(() -> life.stage(() -> fixture.checkApplied(3, ColumnCommands.Action.STOP)))
                // STOP is acknowledged on the control cadence. The unit stops when its port removals commit.
                .thenWaitUntil(() -> {
                    if (life.failed()) return;
                    var unit = life.unit();
                    var view = fixture.view();
                    helper.assertTrue(unit != null && !unit.running() && view != null && view.phase() == OperationView.Phase.STOPPED,
                            "Waiting for remote STOP to commit and be published");
                })
                .thenExecute(() -> {
                    life.stage(() -> life.check(fixture.view().setpoints().feedRate() == fixture.feed,
                            "STOP is published with the applied setpoints kept"));
                    fixture.clean();
                })
                .thenWaitUntil(() -> helper.assertTrue(plant.removed(), "Waiting for the remote plant to leave"))
                .thenExecute(() -> {
                    plant.release();
                    if (fixture.cabling != null) fixture.cabling.release();
                    if (life.failed()) helper.fail(life.failure[0]);
                })
                .thenSucceed();
    }

    private static final class RemoteDcs {
        final GameTestHelper helper;
        final Life life;
        final PlantBuilder plant;
        final List<ChunkPos> plantChunks;
        PlantBuilder cabling;
        BlockPos console;
        CompoundTag wiring;
        long host;
        ControlLoopGameTests.ViewCapture operator;
        ControlPanelMenu menu;
        ControlService restored;
        Setpoints design;
        double feed;
        List<Long> condenser;
        List<List<Long>> coolers, pumps;

        RemoteDcs(GameTestHelper helper, CrudeUnitPlant.Rig rig) {
            this.helper = helper;
            life = new Life(rig);
            plant = rig.plant;
            plantChunks = plant.chunks();
        }

        void wire() {
            var socket = PlantBuilder.port(plant, plant.column.origin(), CableMedium.DATA);
            host = socket.host();
            var entry = AssemblyService.validate(plant.level, plant.controller());
            life.check(entry != null && entry.status() == AssemblyStore.Status.COMPLETE, "The remote plant is complete: " + plant.faults());
            design = Setpoints.of(life.rig.design.trays().operating());
            feed = design.feedRate() * .75;
            condenser = life.rig.condensers.stream().flatMap(v -> sides(v).stream()).toList();
            coolers = life.rig.coolers.stream().map(this::sides).toList();
            pumps = life.rig.pumps.stream().map(v -> Arrays.stream(EquipmentStructure.sideIdentities(plant.level, v)).boxed().toList()).toList();
            life.check(!condenser.isEmpty() && !coolers.isEmpty() && coolers.stream().allMatch(s -> s.size() == 1)
                    && pumps.size() == coolers.size() + 1 && pumps.stream().allMatch(p -> p.size() == 1 && p.getFirst() > 0),
                    "The loaded plant must have registered utility sides and constructed movers");

            // Forced chunks extend two full-status rings beyond the console. Run the cable beyond those rings.
            console = new BlockPos(plant.high.getX() + 64, plant.base.getY(), socket.cell().getZ());
            cabling = new PlantBuilder(plant.level, console, new BlockPos(socket.cell().getX() - console.getX() - 8, 0, -8),
                    new BlockPos(4, Math.max(12, socket.cell().getY() - console.getY() + 6), 8));
            cabling.hold();
            var box = ColumnFailureModesReviewWorld.panel(cabling, console, Direction.WEST, true);
            var cables = PlantBuilder.lay(cabling, List.of(box.dataPort(), socket), CableMedium.DATA);
            var facts = new ControlFacts();
            facts.panel(plant.world.controls().facts().panel(box.identity()));
            facts.port(box.dataPort());
            facts.port(socket);
            cables.forEach(facts::cable);
            wiring = facts.save(new CompoundTag(), plant.level.registryAccess());
            plant.level.getChunkSource().save(true);
            plant.release();
            var consoleChunk = new ChunkPos(console);
            for (var chunk : cabling.chunks())
                if (!chunk.equals(consoleChunk)) plant.level.setChunkForced(chunk.x, chunk.z, false);
        }

        private List<Long> sides(EquipmentStructure.Vessel vessel) {
            return Arrays.stream(EquipmentStructure.sideIdentities(plant.level, vessel)).filter(id -> id > 0
                    && plant.world.registrations().get(id).device().heat().side() == HeatSides.Side.TUBE).boxed().toList();
        }

        boolean unloaded() {
            return plantChunks.stream().noneMatch(chunk -> plant.level.getForcedChunks().contains(chunk.toLong())
                    || plant.level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null);
        }

        void open() {
            operator = ControlLoopGameTests.operator(plant.level, console);
            ControlPanelMenu.open(operator.player, console);
            menu = ControlLoopGameTests.menu(helper, operator);
            plant.world.controls().unwatch(menu);
            // Start the control service with only the round-tripped facts. It has never seen any of the plant's cells.
            restored = new ControlService(plant.world, ControlFacts.load(wiring));
            restored.selectColumn(menu, host);
            restored.watch(menu);
            life.check(operator.views.isEmpty(), "Opening a cold control service waits for the scheduled publication");
        }

        void tick() {
            if (restored == null || life.failed()) return;
            restored.tick(plant.world.onlineTick());
            life.check(unloaded(), "A DCS publication or command loaded a remote plant chunk");
        }

        OperationView view() {
            if (operator.views.isEmpty()) return null;
            var data = operator.views.getLast().data();
            return data.getLong("column") == host ? AssemblyNetwork.decodeOperation(data.getByteArray("operation")) : null;
        }

        void command(long sequence, ColumnCommands.Action action, List<Double> values) {
            restored.column(menu, sequence, new ColumnCommands.Command(host, action, values));
        }

        void checkApplied(long sequence, ColumnCommands.Action action) {
            String reply = answer(operator, sequence);
            life.check(reply.equals(ColumnCommands.APPLIED), action + " is answered APPLIED: " + reply);
        }

        void clean() {
            if (restored != null) restored.unwatch(menu);
            restored = null;
            if (operator != null) operator.player.closeContainer();
            plant.hold();
            if (cabling != null) {
                cabling.hold();
                cabling.remove();
            }
            plant.remove();
        }
    }

    /** A free cell, with the one above it, on the ground near {@code near}, for a DCS. */
    private static BlockPos consoleCell(PlantBuilder plant, BlockPos near) {
        for (int r = 3; r < 24; r++)
            for (var d : new Direction[]{Direction.WEST, Direction.SOUTH, Direction.NORTH, Direction.EAST}) {
                var at = new BlockPos(near.getX(), plant.base.getY(), near.getZ()).relative(d, r);
                boolean free = true;
                for (var c : List.of(at, at.above(), at.above(2), at.relative(Direction.WEST)))
                    free &= plant.inside(c) && plant.level.getBlockState(c).isAir() && !plant.devices.contains(c) && !plant.reserved.contains(c);
                if (free) return at;
            }
        throw new IllegalStateException("No free ground for the DCS near " + near.toShortString());
    }

    private static void command(GameTestHelper helper, PlantBuilder plant, ControlLoopGameTests.ViewCapture operator, long sequence,
                                long host, ColumnCommands.Action action, List<Double> values) {
        plant.world.controls().column(ControlLoopGameTests.menu(helper, operator), sequence, new ColumnCommands.Command(host, action, values));
        log("dcs command={} host={}", action, host);
    }

    /** Whether the latest view the operator was sent lists the column {@code host}. */
    private static boolean listed(ControlLoopGameTests.ViewCapture operator, long host) {
        if (operator.views.isEmpty()) return false;
        var columns = operator.views.getLast().data().getList("columns", Tag.TAG_COMPOUND);
        for (int i = 0; i < columns.size(); i++) if (columns.getCompound(i).getLong("id") == host) return true;
        return false;
    }

    /** Whether the operator's menu was sent the result of request {@code n}. */
    private static boolean answered(ControlLoopGameTests.ViewCapture operator, long n) {
        return !answer(operator, n).isEmpty();
    }

    private static String answer(ControlLoopGameTests.ViewCapture operator, long request) {
        for (int i = operator.views.size() - 1; i >= 0; i--) {
            var replies = operator.views.get(i).data().getList("columnReplies", Tag.TAG_COMPOUND);
            for (int j = 0; j < replies.size(); j++) {
                var reply = replies.getCompound(j);
                if (reply.getLong("sequence") == request) return reply.getString("reply");
            }
        }
        return "";
    }

    /** Whether the latest view the operator was sent lists the alarm {@code alarm}. */
    private static boolean alarmed(ControlLoopGameTests.ViewCapture operator, String alarm) {
        if (operator.views.isEmpty()) return false;
        var alarms = operator.views.getLast().data().getList("alarms", Tag.TAG_COMPOUND);
        for (int i = 0; i < alarms.size(); i++) if (alarms.getCompound(i).getString("alarm").equals(alarm)) return true;
        return false;
    }

    /** The column past its start, taking its design feed unlimited; a column that cannot get there fails the test. */
    private static boolean atDesign(Life life) {
        var view = life.view();
        if (view == null) return false;
        if (view.phase() == OperationView.Phase.NOT_READY || view.phase() == OperationView.Phase.UPSET) life.failure[0] = "column " + view.phase() + ": " + view.engine();
        return view.phase() == OperationView.Phase.RUNNING && view.binding() == null && view.alpha() == 1 && life.feedRate(view) >= .99 * life.design();
    }

    /** Plan C4: a running column at its design; C3: the ports split the islands, and no flow reaches a member. */
    private static void running(Life life) {
        var view = life.view();
        var unit = life.unit();
        var world = life.rig.plant.world;
        life.check(unit != null && unit.running(), "The column runs");
        life.members = new HashSet<>();
        for (var r : world.registrations().values()) if (r.device().suspendedBy() == unit.id()) life.members.add(r.device().id());
        life.check(life.members.size() > 40, "The column holds its members and the lines between them: " + life.members.size());
        double feed = life.feedRate(view);
        log("feed_mol_s={} design_mol_s={} members={}", feed, life.design(), life.members.size());
        life.check(Math.abs(feed - life.design()) <= .01 * life.design(), "The feed runs at the design rate: " + feed + " of " + life.design());
        for (var s : view.streams()) life.check(s.rate() > 0, "Every stream runs: " + s.port() + s.index());
        var pumparounds = view.compositions().stream()
                .filter(s -> s.kind() == OperationView.CompositionKind.PUMPAROUND_DRAW
                        || s.kind() == OperationView.CompositionKind.PUMPAROUND_RETURN).toList();
        int pumparoundCount = unit.setpoints().pumparoundsPerFeed().length;
        life.check(pumparounds.size() == 2 * pumparoundCount, "Every pumparound publishes a draw and a return");
        for (int i = 0; i < Math.min(pumparoundCount, pumparounds.size() / 2); i++) {
            var draw = pumparounds.get(2 * i);
            var returning = pumparounds.get(2 * i + 1);
            var drawState = draw.state();
            life.check(draw.kind() == OperationView.CompositionKind.PUMPAROUND_DRAW && draw.index() == i
                            && !draw.fractions().isEmpty() && drawState != null && drawState.source() == OperationView.ReadingSource.SOLVED
                            && drawState.temperature() > 0 && drawState.pressure() > 0
                            && drawState.phases().equals(List.of(new OperationView.PhaseShare(OperationView.FluidPhase.ORGANIC, 1, 1, draw.fractions()))),
                    "Each pumparound draw uses the solved temperature, pressure and organic composition");
            var returnState = returning.state();
            life.check(returning.kind() == OperationView.CompositionKind.PUMPAROUND_RETURN && returning.index() == i,
                    "Each return follows its own draw");
            life.check(returnState == null ? returning.fractions().isEmpty()
                            : drawState != null && returning.fractions().equals(draw.fractions())
                                    && returnState.source() == OperationView.ReadingSource.COOLER_MODEL
                                    && returnState.temperature() > 0 && returnState.temperature() <= drawState.temperature() + 1e-9
                                    && Double.isNaN(returnState.pressure()) && returnState.phases().isEmpty(),
                    "A return is unknown or comes from its matching cooler model");
        }

        var ports = new HashSet<Long>();
        for (var s : unit.stations()) ports.add(s.device());
        ports.remove(0L);
        life.check(ports.size() == unit.stations().size(), "Every station stands in the world");
        for (var island : world.diagnosticSnapshots()) {
            int held = 0;
            for (var node : island.graph().reservoirs()) {
                if (ports.contains(node.id())) held++;
                // The condenser's water side stays in the network, the column unit its partner (C6b).
                // A held vessel stands alone with its contents; nothing flows through a member while its column runs.
                if (life.members.contains(node.id()) && node.id() != unit.condenser())
                    life.check(island.graph().pipes().isEmpty(), "A member connects to nothing: " + node.id() + " in island " + island.id() + " with " + island.graph().pipes().size() + " pipes, condenser " + unit.condenser());
            }
            life.check(held <= 1, "Each port has its own island: " + held + " in island " + island.id());
            life.check(!island.status().startsWith("HELD"), "No island holds: " + island.status());
        }
        double taken = unit.totals().taken().total(), produced = unit.totals().produced().total();
        log("taken_mol={} produced_mol={}", taken, produced);
        life.check(taken > 0 && Math.abs(taken - produced) <= 1e-6 * taken, "What the column took it gave: " + taken + " and " + produced);
    }

    /**
     * SINGLE-USE PROBE (batch 2026-12-08-flow-valve-pocket-hold, the warm-up GameTest on O4): logs, per committed slice of
     * the water island (the island holding the water generator), the outlet, the tubes' inlet, the flows, the heat, the
     * transits, the MINT records and the cumulative balances. Reads only ({@code probeObserve}, no flush); the view's flow
     * only from {@code running} on, where the test reads the islands every tick already.
     */
    private static final class WarmProbe {
        Object lastResult;
        long lastTick = -1;
        double cumWater, cumHeat, cumDuty, mintKg, mintJ;
        int mints;
        String lastMarks = "";

        void tick(Life life, String mark, boolean afterRunning) {
            try {
                var rig = life.rig;
                var world = rig.plant.world;
                long generator = rig.id(rig.water);
                var unit = life.unit();
                long condenser = unit == null ? 0 : unit.condenser();
                for (var s : world.probeObserve()) {
                    var g = s.graph();
                    if (g.reservoirs().stream().noneMatch(n -> n.id() == generator)) continue;
                    var r = s.lastResult().orElse(null);
                    boolean fresh = r != null && r != lastResult;
                    if (!fresh && mark.isEmpty()) return;
                    var model = world.diagnosticModel(s.id());
                    double dt = fresh ? r.advancedSeconds() : 0, heatJ = 0, tube = Double.NaN, tOut = Double.NaN, tIn = Double.NaN, mOut = Double.NaN;
                    boolean placeholder = false;
                    long outId = 0;
                    if (fresh) for (var b : r.boundaries()) {
                        if (b.kind() == com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.HEAT) heatJ += b.totalEnergyJoule();
                        if (b.kind() == com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.MINT) {
                            mints++; mintJ += b.totalEnergyJoule();
                            for (int c = 0; c < b.moles().length; c++) mintKg += b.moles()[c] * model.molecularWeight(c);
                        }
                    }
                    for (var p : g.pipes()) if (p.heat() != null && g.reservoirs().get(p.first()).id() == condenser) {
                        var out = g.reservoirs().get(p.second());
                        outId = out.id(); tOut = out.state().temperature(); tIn = g.reservoirs().get(p.first()).state().temperature(); placeholder = out.inventory().placeholder();
                        double m = 0; for (int c = 0; c < out.inventory().moles().length; c++) m += out.inventory().moles()[c] * model.molecularWeight(c);
                        mOut = m;
                    }
                    if (fresh) {
                        var rp = r.graph().pipes();
                        for (int i = 0; i < rp.size(); i++) if (rp.get(i).heat() != null && r.graph().reservoirs().get(rp.get(i).first()).id() == condenser) tube = r.averageMassFlows()[i];
                        if (tube == tube && tOut == tOut && tIn == tIn) cumWater += Math.abs(tube) * WATER_HEAT_CAPACITY * (tOut - tIn) * dt;
                        cumHeat += heatJ;
                    }
                    double duty = Double.NaN;
                    var view = life.view();
                    if (view != null) duty = view.duties().stream().filter(d -> d.kind().name().equals("CONDENSER")).mapToDouble(OperationView.Duty::booked).sum();
                    if (fresh && duty == duty && view.running()) cumDuty += Math.abs(duty) * dt;
                    double viewFlow = afterRunning ? Math.abs(world.view(generator).massFlow()) : Double.NaN;
                    double transit = world.probeTransits().values().stream().mapToDouble(Double::doubleValue).sum();
                    log("warm_probe island={} tick={} dt={} mark={} out={} Tout={} placeholder={} mOut={} Tin={} tube={} viewFlow={} heatJ={} transitJ={} mints={} mintKg={} mintJ={} cumWater={} cumHeat={} cumDuty={} dutyW={} certified={} status={}",
                            s.id(), s.clock().committedTick(), dt, mark.isEmpty() ? "-" : mark, outId, tOut, placeholder, mOut, tIn, tube, viewFlow, heatJ, transit, mints, mintKg, mintJ,
                            cumWater, cumHeat, cumDuty, duty, s.certificate().isPresent(), s.status().length() > 40 ? s.status().substring(0, 40) : s.status());
                    var marks = new StringBuilder();
                    for (var n : g.reservoirs()) if (n.junction()) marks.append(n.id()).append(n.inventory().placeholder() ? "P" : "F").append(' ');
                    if (!marks.toString().equals(lastMarks)) {
                        lastMarks = marks.toString();
                        var nodes = new StringBuilder();
                        for (var n : g.reservoirs()) {
                            double m = 0; for (int c = 0; c < n.inventory().moles().length; c++) m += n.inventory().moles()[c] * model.molecularWeight(c);
                            nodes.append(n.id()).append(':').append(n.kind()).append(n.inventory().placeholder() ? "/P" : "").append(String.format(Locale.ROOT, "/z%.1f/T%.2f/P%.0f/m%.4g ", n.elevation(), n.state().temperature(), n.state().pressure(), m));
                        }
                        var pipes = new StringBuilder();
                        for (var p : g.pipes()) pipes.append(g.reservoirs().get(p.first()).id()).append("->").append(g.reservoirs().get(p.second()).id()).append(p.heat() != null ? "/heat" : "").append(' ');
                        log("warm_probe_nodes tick={} nodes={} pipes={}", s.clock().committedTick(), nodes.toString(), pipes.toString());
                    }
                    if (fresh) lastResult = r;
                    lastTick = s.clock().committedTick();
                    return;
                }
            } catch (RuntimeException e) {
                IChemE.LOGGER.error("warm_probe failed", e);
            }
        }
    }

    /** Counts the settling ticks ({@code warmed[0]}), then sums the tubes' outlet temperature over the slices the water island commits, weighted by their ticks: {@code warmed[1]} the sum, {@code warmed[2]} the last slice's end, {@code warmed[3]} the ticks. */
    private static boolean warmedOver(Life life, double[] warmed) {
        if (++warmed[0] <= SETTLE_TICKS) return false;
        for (var island : life.rig.plant.world.diagnosticSnapshots()) {
            var tubes = outlet(life, island.graph());
            long end = island.clock().committedTick();
            if (tubes == null || end == warmed[2]) continue;
            if (warmed[2] > 0) {
                warmed[1] += tubes.state().temperature() * (end - warmed[2]);
                warmed[3] += end - warmed[2];
            }
            warmed[2] = end;
        }
        return warmed[3] >= MEAN_TICKS;
    }

    /** The node the condenser's heat side discharges into: the water leaves the tubes at its temperature. */
    private static PassiveNetwork.Reservoir outlet(Life life, PassiveNetwork graph) {
        for (var pipe : graph.pipes())
            if (pipe.heat() != null && graph.reservoirs().get(pipe.first()).id() == life.unit().condenser()) return graph.reservoirs().get(pipe.second());
        return null;
    }

    /** The settled column's duties as solved; plan C6b: the water through the condenser's tubes warms by the duty over its flow and heat capacity. */
    private static void warms(Life life, double outletTemperature) {
        var rig = life.rig;
        var world = rig.plant.world;
        for (var d : life.view().duties()) life.check(Math.abs(d.booked() - d.solved()) <= .01 * Math.abs(d.solved()), "A settled duty is booked as solved: " + d.kind() + d.index() + " " + d.booked() + " of " + d.solved());
        double duty = life.view().duties().stream().filter(d -> d.kind().name().equals("CONDENSER")).mapToDouble(OperationView.Duty::booked).sum();
        double flow = Math.abs(world.view(rig.id(rig.water)).massFlow());
        double warm = outletTemperature - CrudeUnitPlant.WATER_TEMPERATURE, expected = Math.abs(duty) / (flow * WATER_HEAT_CAPACITY);
        log("condenser_W={} condenser_K={} water_kg_s={} warm_K={} expected_K={}", duty, life.unit().setpoints().condenserTemperature(), flow, warm, expected);
        life.check(duty < 0 && flow > 0, "The condenser rejects heat to running water: " + duty + " W, " + flow + " kg/s");
        life.check(Math.abs(warm - expected) <= HEAT_TOLERANCE * expected, "The water warms by Q/(m c_p): " + warm + " K, " + expected + " K expected");
        var snapshot = AssemblyService.operation(rig.plant.level, rig.plant.column.origin(), null);
        var coolingWater = snapshot.compositions().stream().filter(s ->
                s.kind() == OperationView.CompositionKind.CONDENSER_WATER_IN
                || s.kind() == OperationView.CompositionKind.CONDENSER_WATER_OUT).toList();
        life.check(coolingWater.size() == 2 && !coolingWater.getFirst().fractions().isEmpty()
                        && coolingWater.getFirst().fractions().equals(coolingWater.getLast().fractions()),
                "The installed condenser publishes the same actual components at its water inlet and outlet");
        var inletState = coolingWater.getFirst().state();
        var outletState = coolingWater.getLast().state();
        life.check(inletState != null && outletState != null
                        && inletState.source() == OperationView.ReadingSource.NOZZLE && outletState.source() == OperationView.ReadingSource.NOZZLE
                        && inletState.temperature() > 0 && outletState.temperature() > inletState.temperature(),
                "The inlet and outlet carry separate port readings, with warmer water leaving the condenser");
    }

    /** The column at its outlet's limit with the feed all but cut; a column that stops instead fails the test. */
    private static boolean limited(Life life) {
        var view = life.view();
        if (view == null) return false;
        if (!view.running()) life.failure[0] = "A blocked product does not stop the column: " + view.phase() + " " + view.engine();
        return view.binding() != null && view.binding().condition() == com.wormzjl.icheme.science.plant.column.Condition.PRODUCT_FULL && view.alpha() < .05;
    }

    /** Plan C3: the blocked product's buffer is full and the feed stands, the column still running. */
    private static void cut(Life life) {
        var view = life.view();
        double held = view.streams().stream().filter(s -> s.port() == Port.DRAW && s.index() == 2).mapToDouble(OperationView.Stream::held).sum();
        log("alpha={} held={} feed_mol_s={}", view.alpha(), held, life.feedRate(view));
        life.check(view.phase() == OperationView.Phase.LIMITED, "The column says it is limited: " + view.phase());
        life.check(held >= .99, "The blocked product's buffer is full: " + held);
    }

    /** The unit stopped and its members back in the islands. */
    private static boolean stopped(Life life) {
        var unit = life.unit();
        if (unit == null || unit.running()) return false;
        var contents = life.contents();
        for (var island : life.rig.plant.world.diagnosticSnapshots()) if (island.status().startsWith("WAITING")) return false;
        return contents.size() > 0;
    }

    /** Plan C3: Start and Stop keep every member's contents. */
    private static void kept(Life life) {
        var after = life.contents();
        double worst = 0;
        int compared = 0;
        for (long member : life.members) {
            double[] was = life.before.get(member), now = after.get(member);
            if (was == null) continue;
            life.check(now != null, "A member keeps its node: " + member);
            if (now == null) continue;
            compared++;
            double total = Arrays.stream(was).sum();
            for (int c = 0; c < was.length; c++) worst = Math.max(worst, Math.abs(was[c] - now[c]) / Math.max(total, 1e-12));
        }
        log("members_compared={} of={} worst={}", compared, life.members.size(), worst);
        life.check(compared > 0, "The members' contents were read");
        life.check(worst <= 1e-9, "Start and Stop keep the members' contents: worst " + worst);
    }

    /** Plan C3: what the accounts held is booked as destroyed, on top of what the plant's removal destroyed. */
    private static void booked(Life life) {
        double[] now = life.rig.plant.world.capture().world().destroyed().moles();
        double held = 0, worst = 0;
        for (int c = 0; c < now.length; c++) {
            held += life.accounts[c];
            worst = Math.max(worst, life.accounts[c] - (now[c] - life.destroyed[c]));
        }
        log("accounts_mol={} short_mol={}", held, worst);
        life.check(held > 0, "The stopped column's accounts held its products");
        life.check(worst <= 1e-9 * held, "Dismantling books every account as destroyed: " + worst + " mol short of " + held);
    }

    private static void log(String format, Object... values) {
        IChemE.LOGGER.info("column_gametest " + format, Arrays.stream(values).map(v -> v instanceof Double d ? (Object) String.format(Locale.ROOT, "%.6g", d) : v).toArray());
    }
}
