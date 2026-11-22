package com.wormzjl.icheme.client;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.client.fx.state.ClientWatch;
import com.wormzjl.icheme.network.RotationNetwork;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.equipment.VisualRotation;
import com.wormzjl.icheme.world.level.block.CreativeMotorBlock;
import com.wormzjl.icheme.world.level.block.ShaftBlock;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-owned speed snapshots and continuous angles. Discovery only submits immutable positions.
 */
@EventBusSubscriber(modid = IChemE.MOD_ID, value = Dist.CLIENT)
public final class RotationAnimation {
    private static final Set<BlockPos> DISCOVERED = ConcurrentHashMap.newKeySet();
    private static final Set<BlockPos> ROTATING_BLOCKS = new HashSet<>();
    private static final Map<Endpoint, Spin> SPINS = new HashMap<>();
    /** The watched shafts and machine origins and their last published speeds (C11: the one client watch). */
    private static final ClientWatch<BlockPos, RotationNetwork.State> WATCH =
            new ClientWatch<>(RotationNetwork.MAXIMUM_WATCHED, RotationNetwork::request);
    private static ClientLevel world;
    private static int age;

    private static final class Spin {
        final VisualRotation.Clock clock;
        double rpm;
        boolean published;

        Spin() {
            clock = new VisualRotation.Clock();
        }

        Spin(Spin previous) {
            clock = previous.clock.copy();
            rpm = previous.rpm;
            published = previous.published;
        }
    }

    /** A loose shaft, a machine's single coupling, or one of a gearbox's two separate lines. */
    private record Endpoint(BlockPos position, boolean output) {
        private Endpoint {
            position = position.immutable();
        }
    }

    private RotationAnimation() {}

    /** Safe from chunk workers: the client tick alone reads blocks and owns all animation state. */
    public static void discover(BlockPos position) {
        DISCOVERED.add(position.immutable());
    }

    static Set<BlockPos> rotatingBlocks() {
        return Collections.unmodifiableSet(ROTATING_BLOCKS);
    }

    /** Every machine belonging to a shaft train uses that train's published speeds. */
    public static boolean live(EquipmentShape shape) {
        return UnitDesign.shafted(shape.kind());
    }

    /** The last published speed for this machine itself, before any visual clock is shared with its shaft. */
    static double rpm(BlockPos origin) {
        var state = WATCH.state(origin);
        return state == null ? 0 : state.rpm();
    }

    public static void accept(RotationNetwork.State state) {
        var level = Minecraft.getInstance().level;
        if (level == null || level != world || !WATCH.watches(state.position())) return;
        WATCH.accept(state.position(), state);
        update(
                SPINS.computeIfAbsent(new Endpoint(state.position(), false), p -> new Spin()),
                state.rpm(),
                level.getGameTime() / 20.0);
        var output = SPINS.get(new Endpoint(state.position(), true));
        if (output != null) update(output, state.outputRpm(), level.getGameTime() / 20.0);
    }

    private static void update(Spin spin, double rpm, double seconds) {
        spin.clock.at(seconds, MachineAnimation.running() ? spin.rpm : 0);
        spin.rpm = rpm;
        spin.published = true;
    }

    /**
     * Unknown speeds stand still; a stop freezes the current angle rather than returning to an
     * initial pose.
     */
    public static double turns(BlockPos position, double seconds) {
        var spin = SPINS.get(new Endpoint(position, false));
        return spin == null ? 0 : spin.clock.at(seconds, MachineAnimation.running() ? spin.rpm : 0);
    }

    /** Choose a gearbox part's nearest coupling so its two ends follow their own operating rpm. */
    public static double turns(
            EquipmentShape shape, BlockPos origin, ProcessUnit.Motion motion, double seconds) {
        if (shape.kind() != EquipmentShape.Kind.GEARBOX) return turns(origin, seconds);
        boolean output = false;
        double nearest = Double.POSITIVE_INFINITY;
        var pivot = motion.pivot();
        for (var end : ShapeRasterizer.shafts(shape)) {
            double dx = pivot[0] - end.cell().x() - .5 - .5 * end.dx(),
                    dy = pivot[1] - end.cell().y() - .5 - .5 * end.dy(),
                    dz = pivot[2] - end.cell().z() - .5 - .5 * end.dz();
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance < nearest) {
                nearest = distance;
                output = end.role() == EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT;
            }
        }
        var spin = SPINS.get(new Endpoint(origin, output));
        return spin == null ? 0 : spin.clock.at(seconds, MachineAnimation.running() ? spin.rpm : 0);
    }

    /**
     * Visual connectivity only: adjacent, coaxial shaft blocks share an angle, including the
     * coupling at either end.
     */
    private static void alignClocks(Map<BlockPos, EquipmentShape> machines) {
        var parents = new HashMap<BlockPos, BlockPos>();
        var axes = new HashMap<BlockPos, Direction.Axis>();
        var creativeOutputs = new HashMap<BlockPos, Direction>();
        for (var position : ROTATING_BLOCKS) {
            var state = world.getBlockState(position);
            if (state.getBlock() instanceof ShaftBlock) {
                parents.put(position, position);
                axes.put(position, state.getValue(ShaftBlock.AXIS));
            } else if (state.getBlock() instanceof CreativeMotorBlock) {
                creativeOutputs.put(position, state.getValue(CreativeMotorBlock.FACING));
            }
        }
        for (var entry : axes.entrySet()) {
            var next =
                    entry.getKey()
                            .relative(
                                    Direction.fromAxisAndDirection(
                                            entry.getValue(), Direction.AxisDirection.POSITIVE));
            if (axes.get(next) != entry.getValue()) continue;
            var a = root(parents, entry.getKey());
            var b = root(parents, next);
            if (a.compareTo(b) < 0) parents.put(b, a);
            else parents.put(a, b);
        }
        var aliases = new LinkedHashMap<Endpoint, Endpoint>();
        // Existing equipment clocks take priority when a newly placed shaft joins them; the whole
        // line then uses it.
        for (var machine : machines.entrySet()) {
            var origin = machine.getKey();
            var shape = machine.getValue();
            for (var end : ShapeRasterizer.shafts(shape)) {
                boolean output =
                        shape.kind() == EquipmentShape.Kind.GEARBOX
                                && end.role() == EquipmentShape.ShaftEnd.Role.DRIVER_OUTPUT;
                var endpoint = new Endpoint(origin, output);
                var block = end.block();
                var position = origin.offset(block.x(), block.y(), block.z());
                int axis = end.dx() != 0 ? 0 : end.dy() != 0 ? 1 : 2;
                var heading = axes.get(position);
                aliases.put(
                        endpoint,
                        heading != null && heading.ordinal() == axis
                                ? new Endpoint(root(parents, position), false)
                                : endpoint);
            }
        }
        for (var motor : creativeOutputs.entrySet()) {
            var position = motor.getKey();
            var facing = motor.getValue();
            var connected = position.relative(facing);
            var endpoint = new Endpoint(position, false);
            aliases.put(endpoint, axes.get(connected) == facing.getAxis()
                    ? new Endpoint(root(parents, connected), false) : endpoint);
        }
        for (var position : axes.keySet())
            aliases.put(
                    new Endpoint(position, false), new Endpoint(root(parents, position), false));
        var lines = new HashMap<Endpoint, Spin>();
        for (var entry : aliases.entrySet()) {
            var previous = SPINS.get(entry.getKey());
            var chosen = lines.get(entry.getValue());
            if (chosen == null || !chosen.published && previous != null && previous.published)
                lines.put(entry.getValue(), previous == null ? new Spin() : previous);
        }
        // Cutting a shaft must split its clock too; both new lines retain the old angle at the cut.
        var claimed = new IdentityHashMap<Spin, Endpoint>();
        for (var entry : lines.entrySet())
            if (claimed.putIfAbsent(entry.getValue(), entry.getKey()) != null)
                entry.setValue(new Spin(entry.getValue()));
        var aligned = new HashMap<Endpoint, Spin>();
        aliases.forEach((endpoint, line) -> aligned.put(endpoint, lines.get(line)));
        SPINS.clear();
        SPINS.putAll(aligned);
    }

    private static BlockPos root(Map<BlockPos, BlockPos> parents, BlockPos position) {
        var at = position;
        while (!at.equals(parents.get(at))) at = parents.get(at);
        while (!position.equals(at)) {
            var next = parents.put(position, at);
            position = next;
        }
        return at;
    }

    private static boolean hasRotatingBlock(BlockPos position) {
        if (!world.hasChunkAt(position)) return false;
        var block = world.getBlockState(position).getBlock();
        return block instanceof ShaftBlock || block instanceof CreativeMotorBlock;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (world != mc.level) {
            WATCH.reset(mc.getConnection() != null);
            ROTATING_BLOCKS.clear();
            SPINS.clear();
            world = mc.level;
            age = 0;
        }
        if (world == null || mc.player == null || mc.getConnection() == null) return;
        for (var position : DISCOVERED)
            if (DISCOVERED.remove(position) && hasRotatingBlock(position))
                ROTATING_BLOCKS.add(position);
        if (age++ % 20 != 0) return;
        ROTATING_BLOCKS.removeIf(p -> !hasRotatingBlock(p));
        var wanted = new HashSet<>(ROTATING_BLOCKS);
        var machines = new TreeMap<BlockPos, EquipmentShape>();
        for (var cell : EquipmentShellBlockEntity.clientMovingCells())
            if (!cell.isRemoved()
                    && cell.getLevel() == world
                    && cell.shape() != null
                    && cell.origin() != null
                    && live(cell.shape())) machines.put(cell.origin(), cell.shape());
        wanted.addAll(machines.keySet());
        alignClocks(machines);
        var point = mc.player.position();
        double range = RotationNetwork.RANGE - 8;
        var near = new ArrayList<BlockPos>();
        for (var p : wanted) if (p.distToCenterSqr(point) <= range * range) near.add(p);
        // The nearest RotationNetwork.MAXIMUM_WATCHED; the watch retries an unanswered one: a freshly
        // placed machine's queued engine registration may not exist yet.
        WATCH.request(
                near,
                Comparator.comparingDouble((BlockPos p) -> p.distToCenterSqr(point))
                        .thenComparingLong(BlockPos::asLong));
    }
}
