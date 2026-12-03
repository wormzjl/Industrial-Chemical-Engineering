package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.world.level.block.ControlPanelBlock;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;

import net.minecraft.core.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Physical connectors use the same signed 1/32 m face coordinates as off-centre pipe entries. */
public final class DataPorts {
    private DataPorts() {}

    private record Mount(Vec3 centre, Direction outward) {}

    private static Mount equipmentMount(InstrumentHosts.Host host) {
        if (host.entity() instanceof EquipmentShellBlockEntity shell && shell.shape() != null) {
            var socket = SocketGeometry.data(shell.shape());
            if (socket != null)
                return new Mount(at(socket, shell.origin()), Direction.values()[socket.face()]);
        }
        if (host.pipe()) {
            if (host.entity() instanceof FluidDeviceBlockEntity pipe) {
                var state = pipe.getBlockState();
                var key = fittingKey(pipe);
                var socket =
                        FluidDeviceBlock.hasActuatedValve(state)
                                ? ValveGeometry.actuatedSocket(key)
                                : FluidDeviceBlock.hasPressureValve(state)
                                ? ValveGeometry.socket(key)
                                : FluidDeviceBlock.hasPump(state)
                                                || FluidDeviceBlock.hasCompressor(state)
                                        ? InlineMoverGeometry.socket(
                                                key, FluidDeviceBlock.hasCompressor(state), false)
                                        : null;
                if (socket != null)
                    return new Mount(
                            at(socket, pipe.getBlockPos()), Direction.values()[socket.face()]);
            }
            for (var sensor : host.metadata().sensors())
                for (var mount : Sensor.mounts(host, sensor.kind()))
                    if (mount.id().equals(sensor.key().mount()))
                        return new Mount(
                                mount.point(.14, 0, 0),
                                Direction.getNearest(
                                        mount.right().x, mount.right().y, mount.right().z));
        }
        // A diverter valve (owner decision O2): its socket on a face its pipes leave free, on top
        // for a level inlet.
        if (host.entity() instanceof FluidDeviceBlockEntity valve
                && valve.getBlockState().getBlock() instanceof FluidDeviceBlock block
                && block.kind()
                        == com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind
                                .DIVERTER_VALVE) {
            var inlet = valve.getBlockState().getValue(FluidDeviceBlock.FACING);
            // The face its drawing puts the actuator on (LineGeometry.diverterSocketFace, W6), one rule for both.
            var face = Direction.values()[LineGeometry.diverterSocketFace(inlet.ordinal())];
            return new Mount(
                    valve.getBlockPos()
                            .getCenter()
                            .add(Vec3.atLowerCornerOf(face.getNormal()).scale(.51)),
                    face);
        }
        var mount =
                host.mounts().stream()
                        .filter(m -> !m.top())
                        .findFirst()
                        .orElse(host.mounts().stream().findFirst().orElse(null));
        var outward = mount == null ? Direction.NORTH : mount.face();
        var centre =
                mount == null
                        ? host.entity().getBlockPos().getCenter().add(0, .2, -.51)
                        : mount.centre()
                                .add(
                                        outward.getAxis() == Direction.Axis.X ? 0 : .28,
                                        0,
                                        outward.getAxis() == Direction.Axis.X ? .28 : 0);
        return new Mount(centre, outward);
    }

    public static DataPort equipment(InstrumentHosts.Host host, boolean actuator) {
        var m = equipmentMount(host);
        return create(
                UUID.randomUUID(),
                actuator ? DataPort.Kind.ACTUATOR : DataPort.Kind.SENSOR,
                host.identity(),
                host.entity().getLevel(),
                host.entity().getBlockPos(),
                m.centre(),
                m.outward());
    }

    public static DataPort refresh(
            DataPort old, InstrumentHosts.Host host, java.util.function.Predicate<UUID> wired) {
        var m = equipmentMount(host);
        boolean connected = wired.test(old.id());
        // A wired drum terminal keeps the side it was built on while its socket stays on that side.
        if (connected
                && host.entity() instanceof EquipmentShellBlockEntity shell
                && shell.shape() != null
                && shell.shape().kind() == EquipmentShape.Kind.DRUM) {
            var socket = SocketGeometry.data(shell.shape());
            if (socket != null && socket.face() == old.outward().ordinal())
                m = new Mount(at(socket, shell.origin()), old.outward());
        }
        return remount(
                old,
                create(
                        old.id(),
                        old.kind(),
                        old.host(),
                        host.entity().getLevel(),
                        host.entity().getBlockPos(),
                        m.centre(),
                        m.outward()),
                connected);
    }

    /**
     * Existing cable face points are built facts. Do not swap a wired connector to another side of
     * its equipment.
     */
    public static DataPort remount(DataPort old, DataPort current, boolean wired) {
        if (wired
                && (old.face() != current.face()
                        || current.centre().distanceToSqr(old.cell().getCenter()) > 25)) return old;
        return new DataPort(
                old.id(),
                current.kind(),
                current.host(),
                current.dimension(),
                current.owner(),
                current.centre(),
                wired ? old.cell() : current.cell(),
                wired ? old.face() : current.face(),
                wired ? old.u() : current.u(),
                wired ? old.v() : current.v());
    }

    public static DataPort panel(ControlPanelBlockEntity panel, UUID identity) {
        var outward = panel.getBlockState().getValue(ControlPanelBlock.FACING).getOpposite();
        var normal = Vec3.atLowerCornerOf(outward.getNormal());
        return create(
                identity,
                panel.dcs() ? DataPort.Kind.DCS : DataPort.Kind.CONTROLLER,
                0,
                panel.getLevel(),
                panel.getBlockPos(),
                panel.getBlockPos()
                        .getCenter()
                        .add(normal.scale((panel.dcs() ? .375 : .3125) + .005)),
                outward);
    }

    /**
     * A display wall's one socket (control system brief 20): a console's ({@code DCS}) on face {@code face} of the panel at
     * {@code owner}, whose screen faces {@code facing}; never the screen. The cabinet is the back {@code DisplayPanelBlock.DEPTH}
     * px of the cell: the back face is the cell's, a side face is centred on the cabinet's depth.
     */
    public static DataPort wall(Level level, BlockPos owner, Direction facing, Direction face, UUID identity) {
        if (face == facing) throw new IllegalArgumentException("A display wall's socket is never on its screen");
        double depth = com.wormzjl.icheme.world.level.block.DisplayPanelBlock.DEPTH / 16;
        var back = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        var normal = Vec3.atLowerCornerOf(face.getNormal());
        var centre = owner.getCenter().add(normal.scale(.5 + .005));
        if (face != facing.getOpposite()) centre = centre.add(back.scale(.5 - depth / 2));
        return create(identity, DataPort.Kind.DCS, 0, level, owner, centre, face);
    }

    /**
     * An alarm beacon's data socket (batch 2026-11-15-fluid-interfaces, W9): on its base's gland, facing out of the beacon
     * as its mounting turns it ({@link AlarmGeometry#socketOutward}).
     */
    public static DataPort alarm(Level level, BlockPos owner, Direction facing, UUID identity) {
        var s = AlarmGeometry.socket(facing.ordinal());
        var outward = Direction.values()[AlarmGeometry.socketOutward(facing.ordinal())];
        var centre =
                new Vec3(owner.getX() + s[0] / 16, owner.getY() + s[1] / 16, owner.getZ() + s[2] / 16)
                        .add(Vec3.atLowerCornerOf(outward.getNormal()).scale(.005));
        return create(identity, DataPort.Kind.ALARM, 0, level, owner, centre, outward);
    }

    /**
     * A creative motor's data socket (PUMP_SPEED_SHUT_VALVE_REVIEW.md, part C): on its terminal box's gland, turned with its
     * shaft's {@code facing} ({@link CreativeMotorGeometry#socket}); an actuator socket of its shaft unit {@code unit}, as a
     * motor's ({@link #motor}).
     */
    public static DataPort creativeMotor(Level level, BlockPos owner, Direction facing, long unit, UUID identity) {
        var s = CreativeMotorGeometry.socket(facing.ordinal());
        var outward = Direction.values()[CreativeMotorGeometry.socketOutward(facing.ordinal())];
        var centre =
                new Vec3(owner.getX() + s[0] / 16, owner.getY() + s[1] / 16, owner.getZ() + s[2] / 16)
                        .add(Vec3.atLowerCornerOf(outward.getNormal()).scale(.005));
        return create(identity, DataPort.Kind.ACTUATOR, unit, level, owner, centre, outward);
    }

    /**
     * A fixed pollution monitor's socket (WP10): on the analyser box's back, opposite its front, as the controller's
     * ({@link #panel}); a sensor socket of host {@code host}.
     */
    public static DataPort monitor(
            com.wormzjl.icheme.world.level.block.entity.PollutionMonitorBlockEntity monitor, long host, UUID identity) {
        var outward =
                monitor.getBlockState()
                        .getValue(com.wormzjl.icheme.world.level.block.PollutionMonitorBlock.FACING)
                        .getOpposite();
        var normal = Vec3.atLowerCornerOf(outward.getNormal());
        return create(
                identity,
                DataPort.Kind.SENSOR,
                host,
                monitor.getLevel(),
                monitor.getBlockPos(),
                monitor.getBlockPos()
                        .getCenter()
                        .add(normal.scale(com.wormzjl.icheme.world.level.block.PollutionMonitorBlock.SOCKET_DEPTH + .005)),
                outward);
    }

    public static DataPort power(
            UUID id,
            DataPort.Kind kind,
            Level level,
            BlockPos owner,
            Vec3 centre,
            Direction outward) {
        if (!kind.power()) throw new IllegalArgumentException("Not a power port");
        return create(id, kind, 0, level, owner, centre, outward);
    }

    private static DataPort create(
            UUID id,
            DataPort.Kind kind,
            long host,
            Level level,
            BlockPos owner,
            Vec3 centre,
            Direction outward) {
        int axis = outward.getAxis().ordinal();
        var cell = leadCell(centre, outward);
        var first = cell;
        // Only clear cells belonging to this casting. An unrelated wall must remain an obstacle,
        // never become a long invisible jump to the first empty cell beyond it. The complete lead
        // is checked by LinePlacement.
        var casting =
                level.getBlockEntity(owner) instanceof EquipmentShellBlockEntity shell
                        ? shell
                        : null;
        for (int step = 0;
                step < 8 && level.hasChunkAt(cell) && !level.getBlockState(cell).canBeReplaced();
                step++) {
            var be = level.getBlockEntity(cell);
            boolean own =
                    cell.equals(owner)
                            || casting != null
                                    && be instanceof EquipmentShellBlockEntity shell
                                    && casting.origin().equals(shell.origin())
                                    && Objects.equals(casting.shape(), shell.shape());
            if (!own) break;
            cell = cell.relative(outward);
        }
        if (centre.distanceToSqr(cell.getCenter()) > 16) cell = first;
        double[] local = {
            centre.x - cell.getX() - .5, centre.y - cell.getY() - .5, centre.z - cell.getZ() - .5
        };
        int u = (int) Math.clamp(Math.round(local[(axis + 1) % 3] * 32), -14, 14),
                v = (int) Math.clamp(Math.round(local[(axis + 2) % 3] * 32), -14, 14);
        return new DataPort(
                id,
                kind,
                host,
                level.dimension().location().toString(),
                owner,
                centre,
                cell,
                outward.getOpposite(),
                u,
                v);
    }

    /**
     * The line key an inline fitting's sockets are placed by: the pipe's run, joints and size
     * (the socket geometry reads only the run and the size).
     */
    public static LineGeometry.Key fittingKey(FluidDeviceBlockEntity pipe) {
        var state = pipe.getBlockState();
        return new LineGeometry.Key(
                pipe.kind(),
                state.getValue(FluidDeviceBlock.FACING).ordinal(),
                FluidDeviceBlock.connectionMask(state),
                PipeSizes.code(PipeSizes.outside(pipe.bore())),
                0,
                0,
                false);
    }

    /** A socket datum in world coordinates, for an owner whose local frame starts at {@code origin}. */
    /**
     * The first cell a cable enters a socket centred at {@code centre} facing {@code outward} by: the cell just beyond the gland's
     * face. A gland may overlap its neighbouring pipe face, but an empty overhang cell must not put the entry behind it. A port
     * steps on from here through its own casting's cells ({@link #create}).
     */
    public static BlockPos leadCell(Vec3 centre, Direction outward) {
        var normal = Vec3.atLowerCornerOf(outward.getNormal());
        var ahead = centre.add(normal.scale(-.075));
        int axis = outward.getAxis().ordinal();
        int boundary =
                outward.getAxisDirection() == Direction.AxisDirection.POSITIVE
                        ? (int) Math.ceil(ahead.get(outward.getAxis()))
                        : (int) Math.floor(ahead.get(outward.getAxis())) - 1;
        return new BlockPos(
                axis == 0 ? boundary : (int) Math.floor(centre.x),
                axis == 1 ? boundary : (int) Math.floor(centre.y),
                axis == 2 ? boundary : (int) Math.floor(centre.z));
    }

    public static Vec3 at(SocketGeometry.Socket socket, BlockPos origin) {
        return new Vec3(
                socket.x() + origin.getX(), socket.y() + origin.getY(), socket.z() + origin.getZ());
    }

    public static int packed(DataPort port) {
        return (port.u() & 31) | ((port.v() & 31) << 5);
    }
}
