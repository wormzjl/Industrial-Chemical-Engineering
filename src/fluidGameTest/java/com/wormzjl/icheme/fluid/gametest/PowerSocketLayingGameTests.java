package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.testworld.PlantBuilder;
import com.wormzjl.icheme.world.item.PipelineToolMode;
import com.wormzjl.icheme.world.level.block.ControlPanelBlock;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.LineAnchors;
import com.wormzjl.icheme.world.level.block.LineLaying;
import com.wormzjl.icheme.world.level.block.LineTarget;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.*;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class PowerSocketLayingGameTests {
    private PowerSocketLayingGameTests() {}

    /**
     * A power cable from a creative supply and a data cable from a controller each lay to an air cooler's glands on its
     * leg's service case, at every heading. The FE gland's lead slants to its entry (its datum is off the cable grid);
     * that slant is no clash with the case it stands on.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "power-socket-laying")
    public static void cablesLayToAnAirCoolersGlandsAtEveryHeading(GameTestHelper helper) {
        var design = UnitDesign.of(EquipmentShape.Kind.AIR_COOLER);
        double size = design.minSize();
        var failures = new ArrayList<String>();
        var sequence = helper.startSequence();
        for (var heading : EquipmentShape.Heading.values())
            sequence = cycle(helper, sequence, cooler(size, heading, ProcessUnit.Bank.ONE), heading.toString(), true, failures);
        sequence.thenExecute(() -> helper.assertTrue(failures.isEmpty(), "Cables refused at the air cooler: " + failures)).thenSucceed();
    }

    /**
     * The cable previews to both glands of an air cooler of every bay width at every heading, and of a bank of three bays
     * and a bank of two by two; the glands' datums move with the bay, so their leads slant or run straight.
     */
    @GameTest(template = "empty", timeoutTicks = 6000, batch = "power-socket-sizes")
    public static void cablesReachTheGlandsOfEveryAirCoolerSize(GameTestHelper helper) {
        var design = UnitDesign.of(EquipmentShape.Kind.AIR_COOLER);
        var failures = new ArrayList<String>();
        var sequence = helper.startSequence();
        for (var heading : EquipmentShape.Heading.values()) {
            for (double size : design.sizes())
                sequence = cycle(helper, sequence, cooler(size, heading, ProcessUnit.Bank.ONE), size + " m " + heading, false, failures);
            for (var bank : List.of(new ProcessUnit.Bank(3, 1), new ProcessUnit.Bank(2, 2)))
                sequence = cycle(helper, sequence, cooler(design.minSize(), heading, bank), bank + " " + heading, false, failures);
        }
        sequence.thenExecute(() -> helper.assertTrue(failures.isEmpty(), "Cables refused at the air cooler: " + failures)).thenSucceed();
    }

    /**
     * A power cable laid from a creative supply three cells west of and one below an air cooler's FE gland: its face points
     * are the ones {@link SubBlockRoute#solve} chooses for the laid run, every two laid cells meet at one point, and the
     * gland stays bound.
     */
    @GameTest(template = "empty", timeoutTicks = 1200, batch = "power-socket-route")
    public static void aPowerCableTakesTheRoutersPointsFromTheGland(GameTestHelper helper) {
        var level = helper.getLevel();
        var authority = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var facts = authority.controls().facts();
        var shape = cooler(UnitDesign.of(EquipmentShape.Kind.AIR_COOLER).minSize(), EquipmentShape.Heading.NORTH, ProcessUnit.Bank.ONE);
        var origin = helper.absolutePos(new BlockPos(2, 3, 14));
        var hold = new PlantBuilder(level, origin, new BlockPos(-20, -3, -20),
                new BlockPos(shape.sizeX() + 20, shape.sizeY() + 4, shape.sizeZ() + 20));
        DataPort[] port = new DataPort[1];
        BlockPos[] supply = new BlockPos[1];
        BlockPos[] owner = new BlockPos[1];
        List<BlockPos> laid = new ArrayList<>();
        String[] failure = new String[1];
        helper.startSequence()
                .thenExecute(() -> {
                    hold.hold();
                    EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, shape.sizeY());
                    var first = ShapeRasterizer.layout(shape).shell().getFirst();
                    owner[0] = origin.offset(first.x(), first.y(), first.z());
                })
                .thenWaitUntil(() -> {
                    port[0] = socket(level, facts, origin, CableMedium.POWER);
                    helper.assertTrue(port[0] != null, "Waiting for the cooler's power socket");
                })
                .thenExecute(() -> {
                    supply[0] = port[0].cell().relative(Direction.WEST, 3).below();
                    level.setBlock(supply[0], ModBlocks.CREATIVE_POWER.get().defaultBlockState(), 3);
                })
                .thenWaitUntil(() -> helper.assertTrue(source(facts, supply[0], CableMedium.POWER) != null, "Waiting for the supply's socket"))
                .thenExecute(() -> {
                    try {
                        var gland = socket(level, facts, origin, CableMedium.POWER);
                        // The supply's port that opens east, towards the gland's column (its cable cell is east of it).
                        var source = facts.ports().values().stream()
                                .filter(p -> p.kind().medium() == CableMedium.POWER && p.owner().equals(supply[0])
                                        && p.face() == Direction.WEST)
                                .findFirst().orElse(null);
                        failure[0] = source == null ? "the supply has no port opening east" : lay(level, gland, source, CableMedium.POWER, laid);
                        if (failure[0] == null) failure[0] = routeFailure(authority, gland, source, laid);
                    } finally {
                        for (var cell : laid) EquipmentTestCleanup.remove(level, cell);
                        EquipmentTestCleanup.remove(level, supply[0]);
                        EquipmentTestCleanup.remove(level, owner[0]);
                    }
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getBlockState(owner[0]).isAir(), "Waiting for the removal"))
                .thenExecute(() -> {
                    hold.release();
                    helper.assertTrue(failure[0] == null, String.valueOf(failure[0]));
                })
                .thenSucceed();
    }

    /** Null where the laid run takes the points {@link SubBlockRoute#solve} gives it, or what differs. */
    private static String routeFailure(FluidWorldAuthority authority, DataPort gland, DataPort source, List<BlockPos> path) {
        var cables = new HashMap<BlockPos, com.wormzjl.icheme.runtime.control.DataBus.Cable>();
        for (var c : authority.controls().facts().cables())
            if (c.site().lane() == 0 && path.contains(c.site().cell())) cables.put(c.site().cell(), c);
        int n = path.size();
        var routeText = path.stream().map(BlockPos::toShortString).toList() + " (gland face " + gland.face() + " u " + gland.u()
                + " v " + gland.v() + ", source face " + source.face() + ")";
        if (n < 2 || !path.getLast().equals(gland.cell())) return "the route does not end at the gland's cell: " + routeText;
        if (cables.size() != n) return "laid " + cables.size() + " cables for " + n + " cells: " + routeText;
        var entry = cables.get(gland.cell());
        if ((entry.geometry().joints() & 1) == 0) return "the entry cell has no joint down: " + routeText;
        if (!com.wormzjl.icheme.runtime.control.CableConnections.binds(entry, gland)) return "the gland's cable does not bind it";
        int[] in = new int[n], out = new int[n];
        for (int i = 0; i < n; i++) {
            in[i] = i == 0 ? source.face().ordinal() : towards(path.get(i), path.get(i - 1)).ordinal();
            out[i] = i == n - 1 ? gland.face().ordinal() : towards(path.get(i), path.get(i + 1)).ordinal();
        }
        for (int i = 0; i + 1 < n; i++) {
            var face = Direction.from3DDataValue(out[i]);
            if (!com.wormzjl.icheme.runtime.control.CableConnections.meets(cables.get(path.get(i)), face, cables.get(path.get(i + 1))))
                return "cables " + path.get(i).toShortString() + " and " + path.get(i + 1).toShortString() + " do not meet";
        }
        int first = (int) (cables.get(path.getFirst()).geometry().offsets() >> 10 * in[0]) & 1023;
        int last = (gland.u() & 31) | (gland.v() & 31) << 5;
        var expected = SubBlockRoute.solve(in, out, first, last, CableMedium.POWER.outside());
        int down = (int) entry.geometry().offsets() & 1023;
        if (in[n - 1] != 0) return "the route does not enter the gland's cell from below: " + routeText;
        com.wormzjl.icheme.IChemE.LOGGER.info("power_socket_route path={} solved={} entry down point={}", routeText, Arrays.toString(expected), down);
        if (down != expected[n - 2]) return "the entry cell's down point is " + down + ", the router gives " + expected[n - 2];
        for (int i = 0; i + 1 < n; i++) {
            int laid = (int) (cables.get(path.get(i)).geometry().offsets() >> 10 * out[i]) & 1023;
            if (laid != expected[i]) return "the point after cell " + i + " is " + laid + ", the router gives " + expected[i] + ": " + routeText;
        }
        return null;
    }

    private static Direction towards(BlockPos from, BlockPos to) {
        for (var d : Direction.values()) if (from.relative(d).equals(to)) return d;
        throw new IllegalArgumentException(from + " does not touch " + to);
    }

    private static EquipmentShape cooler(double size, EquipmentShape.Heading heading, ProcessUnit.Bank bank) {
        var design = UnitDesign.of(EquipmentShape.Kind.AIR_COOLER);
        int length = design.defaultLength(size);
        return EquipmentShape.designed(EquipmentShape.Kind.AIR_COOLER, size, length, heading, design.defaultSupport(size, length), bank);
    }

    /**
     * The cable previews to every gland of every equipment kind at every heading: each designed kind at its least size, an
     * electric batch still, a standing and a lying drum, and a small column.
     */
    @GameTest(template = "empty", timeoutTicks = 40000, batch = "socket-every-equipment")
    public static void cablesReachTheGlandsOfEveryEquipment(GameTestHelper helper) {
        var failures = new ArrayList<String>();
        var sequence = helper.startSequence();
        for (var heading : EquipmentShape.Heading.values())
            for (var entry : equipment(heading).entrySet())
                sequence = cycle(helper, sequence, entry.getValue(), entry.getKey() + " " + heading, false, failures);
        sequence.thenExecute(() -> helper.assertTrue(failures.isEmpty(), failures.size() + " cable ends refused: " + String.join(" | ", failures))).thenSucceed();
    }

    private static Map<String, EquipmentShape> equipment(EquipmentShape.Heading heading) {
        var out = new LinkedHashMap<String, EquipmentShape>();
        for (var kind : EquipmentShape.Kind.values()) {
            if (!kind.designed()) continue;
            var d = UnitDesign.of(kind);
            double size = d.minSize();
            int length = d.defaultLength(size);
            out.put(kind.name(), EquipmentShape.designed(kind, size, length, heading, d.defaultSupport(size, length), ProcessUnit.Bank.ONE));
        }
        out.put("BATCH_STILL electric", out.get("BATCH_STILL").withStill(
                new BatchStillOptions(BatchStillOptions.Heater.ELECTRIC, BatchStillOptions.DEFAULT.condenser(), BatchStillOptions.DEFAULT.stages())));
        out.put("DRUM standing", EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.VERTICAL, heading, 2,
                EquipmentShape.defaultConnections(1.5, 4, EquipmentShape.Orientation.VERTICAL, 2, false)));
        out.put("DRUM lying", EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, heading, 2,
                EquipmentShape.defaultConnections(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, 2, true), true));
        var components = new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of(), false, false);
        out.put("COLUMN", EquipmentShape.column(2, new ColumnTrays(8, 4, List.of(), List.of(9), List.of(), components), heading,
                EquipmentShape.minimumSkirt(2)));
        return out;
    }

    /** Ticks a cycle waits for a socket the shape's service plan draws to register before it reports it missing. */
    private static final int REGISTRATION_TICKS = 200;

    /**
     * Places {@code shape} with its chunks held, a creative supply and a controller five cells out from each gland its
     * service plan draws, previews a cable from each (and lays it where {@code lay}), then removes everything; a refusal,
     * a gland whose socket never registers or a shape that cannot be placed is added to {@code failures}.
     */
    private static GameTestSequence cycle(GameTestHelper helper, GameTestSequence sequence, EquipmentShape shape, String name,
            boolean lay, List<String> failures) {
        var level = helper.getLevel();
        var facts = FluidWorldAuthority.find(level.getServer()).orElseThrow().controls().facts();
        var origin = helper.absolutePos(new BlockPos(2, 3, 14));
        var media = new ArrayList<CableMedium>();
        for (var medium : CableMedium.values()) if (SocketGeometry.of(shape, medium) != null) media.add(medium);
        var hold = new PlantBuilder(level, origin, new BlockPos(-20, -3, -20),
                new BlockPos(shape.sizeX() + 20, shape.sizeY() + 4, shape.sizeZ() + 20));
        Map<CableMedium, DataPort> unit = new EnumMap<>(CableMedium.class);
        Map<CableMedium, BlockPos> station = new EnumMap<>(CableMedium.class);
        List<BlockPos> laid = new ArrayList<>();
        BlockPos[] owner = new BlockPos[1];
        int[] waited = {0};
        return sequence
                .thenExecute(() -> {
                    hold.hold();
                    try {
                        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, shape.sizeY());
                        var first = ShapeRasterizer.layout(shape).shell().getFirst();
                        owner[0] = origin.offset(first.x(), first.y(), first.z());
                    } catch (RuntimeException e) {
                        failures.add(name + ": not placed: " + e.getMessage());
                    }
                    waited[0] = 0;
                })
                .thenWaitUntil(() -> {
                    if (owner[0] == null) return;
                    for (var medium : media) unit.put(medium, socket(level, facts, origin, medium));
                    helper.assertTrue(!unit.containsValue(null) || ++waited[0] > REGISTRATION_TICKS, "Waiting for the sockets: " + name);
                })
                .thenExecute(() -> {
                    for (var medium : media) {
                        var port = unit.get(medium);
                        if (port == null) {
                            if (owner[0] != null) failures.add(name + " " + medium + ": the gland's socket never registered");
                            continue;
                        }
                        var outward = port.face().getOpposite();
                        var at = stand(level, port.cell(), outward);
                        station.put(medium, at);
                        level.setBlock(at, medium == CableMedium.POWER
                                ? ModBlocks.CREATIVE_POWER.get().defaultBlockState()
                                : ModBlocks.LOCAL_CONTROLLER.get().defaultBlockState().setValue(ControlPanelBlock.FACING, outward), 3);
                    }
                    waited[0] = 0;
                })
                .thenWaitUntil(() -> {
                    boolean all = station.entrySet().stream().allMatch(e -> source(facts, e.getValue(), e.getKey()) != null);
                    helper.assertTrue(all || ++waited[0] > REGISTRATION_TICKS, "Waiting for the sources' sockets: " + name);
                })
                .thenExecute(() -> {
                    for (var e : station.entrySet()) {
                        var medium = e.getKey();
                        // Read again, as a player's click does: just after one structure replaces another at this origin, the
                        // socket first found can be a leftover of the one before (its registration already gone, its owner
                        // cell now the new structure's), cleared a few ticks later.
                        var port = socket(level, facts, origin, medium);
                        if (port == null) {
                            failures.add(name + " " + medium + ": the gland's socket was unregistered");
                            continue;
                        }
                        var source = source(facts, e.getValue(), medium);
                        var failure = source == null ? "the " + medium + " source never registered"
                                : lay ? lay(level, port, source, medium, laid) : preview(level, port, source, medium);
                        if (failure != null) failures.add(name + " " + medium + ": " + failure);
                    }
                    for (var cell : laid) EquipmentTestCleanup.remove(level, cell);
                    for (var at : station.values()) EquipmentTestCleanup.remove(level, at);
                    if (owner[0] != null) EquipmentTestCleanup.remove(level, owner[0]);
                })
                .thenWaitUntil(() -> helper.assertTrue(owner[0] == null || level.getBlockState(owner[0]).isAir(), "Waiting for the removal: " + name))
                .thenExecute(hold::release);
    }

    /**
     * A free cell for a cable's far end in front of a gland whose cable enters at {@code entry} facing {@code outward}: 5 to
     * 16 cells out and up to 4 to a side, with the cell behind it, towards the gland, free too.
     */
    private static BlockPos stand(ServerLevel level, BlockPos entry, Direction outward) {
        var side = outward.getClockWise();
        for (int out = 5; out <= 16; out++)
            for (int across : new int[] {2, -2, 0, 4, -4}) {
                var at = entry.relative(outward, out).relative(side, across);
                if (level.getBlockState(at).isAir() && level.getBlockState(at.relative(outward.getOpposite())).isAir()) return at;
            }
        return entry.relative(outward, 5).relative(side, 2);
    }

    /** Previews a cable from {@code source} to {@code port}; null, or why it was refused. */
    private static String preview(ServerLevel level, DataPort port, DataPort source, CableMedium medium) {
        var design = LineLaying.search(level, end(source), end(port), LayingTestCommands.settings(medium));
        if (design.refusal() == null) return null;
        var o = port.owner();
        var at = port.centre().subtract(o.getX(), o.getY(), o.getZ());
        var entry = port.cell().subtract(o);
        String lead = "unresolved";
        if (design.start() != null && design.end() != null)
            lead = LineLaying.leads(design.start(), design.end()).stream()
                    .filter(l -> l.owner().equals(o))
                    .map(l -> l.points().size() + " points")
                    .findFirst().orElse("none");
        var settings = LayingTestCommands.settings(medium);
        var a = LineAnchors.resolve(level, end(source), settings);
        var b = LineAnchors.resolve(level, end(port), settings);
        return String.format(Locale.ROOT,
                "preview refused: %s (source end %s, gland end %s; socket %.3f %.3f %.3f from its owner, outward %s, entry %s holding %s, lead %s; source %s outward %s, entry %s holding %s)",
                describe(design.refusal()), a.anchor() == null ? a.refusal() : "ok", b.anchor() == null ? b.refusal() : "ok",
                at.x, at.y, at.z, port.face().getOpposite(), entry.toShortString(), level.getBlockState(port.cell()).getBlock().getDescriptionId(), lead,
                source.owner().subtract(o).toShortString(), source.face().getOpposite(), source.cell().subtract(o).toShortString(),
                level.getBlockState(source.cell()).getBlock().getDescriptionId());
    }

    /** Previews and lays a cable from {@code source} to {@code port} as a player does; null, or why it failed. */
    private static String lay(ServerLevel level, DataPort port, DataPort source, CableMedium medium, List<BlockPos> laid) {
        var design = LineLaying.search(level, end(source), end(port), LayingTestCommands.settings(medium));
        if (design.refusal() != null) return "preview refused: " + describe(design.refusal());
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "GlandLaying"));
        player.setGameMode(GameType.CREATIVE);
        var tool = new ItemStack(ModItems.PIPE_LAYING_TOOL.get());
        tool.set(ModItems.PIPE_LAYING_MODE.get(), medium == CableMedium.POWER ? PipelineToolMode.POWER : PipelineToolMode.DATA);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var eye = port.centre().add(Vec3.atLowerCornerOf(port.face().getOpposite().getNormal()).scale(2.5));
        player.setPos(eye.x, eye.y - player.getEyeHeight(), eye.z);
        var path = design.route().cells().stream().map(LayingTestCommands::block).toList();
        var refusal = LayingTestCommands.lay(player, InteractionHand.MAIN_HAND, end(source), end(port), path, design.route().options(), medium);
        if (refusal != null) return "lay refused: " + describe(refusal);
        laid.addAll(path);
        var cable = FluidWorldAuthority.find(level.getServer()).orElseThrow().controls().facts().cables().stream()
                .filter(c -> c.site().cell().equals(port.cell()) && c.site().lane() == 0)
                .findFirst().orElse(null);
        if (cable == null || !port.id().equals(cable.endpoints().get(port.face()))) return "the laid cable is not bound to the gland";
        return null;
    }

    private static DataPort socket(ServerLevel level, ControlFacts facts, BlockPos origin, CableMedium medium) {
        return facts.ports().values().stream()
                .filter(p -> p.kind().medium() == medium
                        && level.hasChunkAt(p.owner())
                        && level.getBlockEntity(p.owner()) instanceof EquipmentShellBlockEntity shell
                        && origin.equals(shell.origin()))
                .findFirst().orElse(null);
    }

    private static DataPort source(ControlFacts facts, BlockPos station, CableMedium medium) {
        var outward = facts.ports().values().stream()
                .filter(p -> p.kind().medium() == medium && p.owner().equals(station))
                .toList();
        return outward.isEmpty() ? null : outward.getFirst();
    }

    private static LineTarget end(DataPort p) {
        return new LineTarget(p.id(), p.owner(), p.face().getOpposite(), new Vec3(.5, .5, .5), 0);
    }

    private static String describe(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getKey() + Arrays.toString(t.getArgs()) : c.getString();
    }
}
