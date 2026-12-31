package com.wormzjl.icheme.testworld;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.control.ControlFacts;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.DataBus;
import com.wormzjl.icheme.runtime.control.DataPort;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.runtime.control.ProgramFacts;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.SubBlockRoute;
import com.wormzjl.icheme.world.level.block.entity.ConduitBlockEntity;
import com.wormzjl.icheme.world.level.block.ControlPanelBlock;
import com.wormzjl.icheme.world.level.block.DisplayPanelBlock;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.DisplayPanelBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The control yard's tools ({@link ControlYard}, {@link ControlExamples}): sensors fitted as a player fits them, the data sockets
 * of pipes, units and panels, Control stations, controller boxes and display walls placed as a player places them, and the facts
 * a player's screens would write: a station's trends and arrangement, a wall's pairing, a box's settings or program, a valve's
 * own controller. The facts are written directly into the control facts on the server tick, by the yard's jobs: not through
 * the queued-edit path a screen uses ({@code ControlService.Intent}, applied at the cadence). Each write is what an applied
 * edit leaves, one revision on with nothing computed; the engine reads it at its next cadence. A test world's builder only.
 */
public final class YardKit {
    private YardKit() {}

    /** The sheet arrangement's grid, design px: a tile's cell across and down (the sheet snaps to 14 px, a block is 12). */
    public static final int GRID_X = 84, GRID_Y = 70;

    /** The item a player fits a sensor of {@code kind} from. */
    static Item item(Sensor.Kind kind) {
        return switch (kind) {
            case PRESSURE -> ModItems.PRESSURE_PROBE.get();
            case TEMPERATURE -> ModItems.TEMPERATURE_PROBE.get();
            case FLOW -> ModItems.FLOWMETER.get();
            case LEVEL -> ModItems.DIGITAL_LEVEL_METER.get();
            case COMPOSITION -> ModItems.COMPOSITION_SENSOR.get();
            default -> throw new IllegalArgumentException("The yard fits no " + kind + " sensor");
        };
    }

    /**
     * A sensor of {@code kind} fitted on {@code host} (a pipe or a vessel's cell) as a player fits one: a creative fake player
     * looks at each of the kind's mounts in turn from 1.6 m in front of it and asks for the sensor (the GameTests' way). On a level pipe, whose four mounts stand at one
     * place, it looks down at the pipe, whose side to the eye is the mount taken; those whose data socket has a free cell come first. Its instance, or null with a log line where no mount takes it.
     */
    static @Nullable UUID fit(PlantBuilder plant, BlockPos host, Sensor.Kind kind, String what) {
        return fit(plant, host, kind, null, what);
    }

    /** {@link #fit(PlantBuilder, BlockPos, Sensor.Kind, String)} on the mount {@code mount} alone, as {@code level_boot} for the water in a drum's boot (null: the first that takes it). */
    static @Nullable UUID fit(PlantBuilder plant, BlockPos host, Sensor.Kind kind, @Nullable String mount, String what) {
        var level = plant.level;
        level.getChunk(host);
        var h = InstrumentHosts.at(level, host);
        if (h == null) {
            IChemE.LOGGER.warn("control_yard sensor={} kind={} at={}: no instrument host there", what, kind, host.toShortString());
            return null;
        }
        for (var s : plant.world.instruments().allSensors())
            if (s.key().host() == h.identity() && s.kind() == kind && (mount == null || s.key().mount().equals(mount))) return s.instance();
        var fitter = FakePlayerFactory.get(level, FITTER);
        fitter.setGameMode(GameType.CREATIVE);
        fitter.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item(kind)));
        var tried = new ArrayList<String>();
        var mounts = new ArrayList<>(Sensor.mounts(h, kind));
        if (h.pipe()) mounts.sort(Comparator.comparing(m -> !level.getBlockState(socketCell(m)).canBeReplaced()));
        for (var m : mounts) {
            if (mount != null && !m.id().equals(mount)) continue;
            for (var eye : h.pipe() && level(m, host) ? DOWN : FRONT) {
                look(fitter, m, eye);
                plant.world.instruments().requestSensor(fitter, InteractionHand.MAIN_HAND, kind);
                for (var s : plant.world.instruments().allSensors())
                    if (s.key().host() == h.identity() && s.kind() == kind && (mount == null || s.key().mount().equals(mount))) {
                        IChemE.LOGGER.info("control_yard sensor={} kind={} at={} mount={} instance={}", what, kind, host.toShortString(), s.key().mount(), s.instance());
                        return s.instance();
                    }
            }
            var seen = level.clip(new net.minecraft.world.level.ClipContext(fitter.getEyePosition(), m.centre(), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, fitter));
            tried.add(m.id() + " at " + m.centre() + " to " + m.normal() + ", in sight " + level.getBlockState(seen.getBlockPos()).getBlock() + " at " + seen.getBlockPos().toShortString());
        }
        IChemE.LOGGER.warn("control_yard sensor={} kind={} at={}: no mount took it; mounts {}", what, kind, host.toShortString(), tried);
        return null;
    }

    /**
     * A composition sensor fitted on {@code host} as {@link #fit(PlantBuilder, BlockPos, Sensor.Kind, String)} fits one, reading the one channel {@code channel}, chosen on its page by the same
     * player from the same place. The channel's tag, which a program reads, or null with a log line where no mount takes it or the channel is refused.
     */
    static @Nullable UUID analysed(PlantBuilder plant, BlockPos host, Sensor.Channel channel, String what) {
        var instance = fit(plant, host, Sensor.Kind.COMPOSITION, what);
        var h = instance == null ? null : InstrumentHosts.at(plant.level, host);
        if (h == null) return null;
        var sensor = plant.world.instruments().sensors(h.identity()).stream().filter(s -> s.instance().equals(instance)).findFirst().orElseThrow();
        var fitter = FakePlayerFactory.get(plant.level, FITTER);
        for (var m : Sensor.mounts(h, Sensor.Kind.COMPOSITION)) if (m.id().equals(sensor.key().mount())) look(fitter, m);
        var refused = plant.world.instruments().channelsAnswer(fitter, sensor.key(), instance, h.metadata().revision(), List.of(channel));
        if (refused != null) {
            IChemE.LOGGER.warn("control_yard sensor={} at={}: channel {} refused: {}", what, host.toShortString(), channel.words(), refused);
            return null;
        }
        return channel.tag(instance);
    }

    /** Who fits the sensors. */
    private static final GameProfile FITTER = new GameProfile(new UUID(0x6963686d79617264L, 21), "ControlYardFitter");

    /** Where the fitter's eye tries, m: before the mount and over it. */
    private static final double[][] FRONT = {{1.6, 0}}, DOWN = {{1, .9}, {.5, .9}, {.3, 1.2}, {1.6, 0}};

    /** Whether {@code mount} stands over the middle of the pipe {@code host}: a level one's. */
    private static boolean level(com.wormzjl.icheme.runtime.instrument.Instrument.Mount mount, BlockPos host) {
        var off = mount.centre().subtract(host.getCenter());
        return Math.abs(off.x) + Math.abs(off.z) < 1e-6;
    }

    /** The cell the data socket of a sensor on a pipe's {@code mount} looks into: it stands on the mount's right ({@code DataPorts}). */
    private static BlockPos socketCell(com.wormzjl.icheme.runtime.instrument.Instrument.Mount mount) {
        var right = mount.right();
        return com.wormzjl.icheme.runtime.control.DataPorts.leadCell(mount.point(.14, 0, 0), Direction.getNearest(right.x, right.y, right.z));
    }

    /** {@code fitter} 1.6 m in front of {@code mount}, looking at it. */
    private static void look(net.minecraft.server.level.ServerPlayer fitter, com.wormzjl.icheme.runtime.instrument.Instrument.Mount mount) {
        look(fitter, mount, FRONT[0]);
    }

    private static void look(net.minecraft.server.level.ServerPlayer fitter, com.wormzjl.icheme.runtime.instrument.Instrument.Mount mount, double[] from) {
        var eye = mount.centre().add(mount.normal().scale(from[0])).add(0, from[1], 0);
        fitter.moveTo(eye.x, eye.y - fitter.getEyeHeight(), eye.z);
        fitter.lookAt(EntityAnchorArgument.Anchor.EYES, mount.centre());
    }

    /**
     * The data socket at {@code at}: a pipe's (its instruments'), a panel's, a beacon's or a display panel's (the wall's, on its
     * origin panel), else the socket of the unit whose cell it is; null while none is bound.
     */
    static @Nullable DataPort port(PlantBuilder plant, BlockPos at) {
        var e = plant.level.getBlockEntity(at);
        if (e instanceof FluidDeviceBlockEntity pipe) return pipe.instruments().dataPort();
        if (e instanceof DataPort.Owner owner && !(e instanceof EquipmentShellBlockEntity)) return owner.dataPort();
        if (e instanceof EquipmentShellBlockEntity shell) return PlantBuilder.port(plant, shell.origin(), CableMedium.DATA);
        return null;
    }

    /** A Control station ({@code dcs}, two blocks high) or a controller box at {@code at}, its front to {@code facing}. */
    static ControlPanelBlockEntity panel(PlantBuilder plant, BlockPos at, Direction facing, boolean dcs) {
        var level = plant.level;
        var block = dcs ? ModBlocks.DCS.get() : ModBlocks.LOCAL_CONTROLLER.get();
        level.setBlock(at, block.defaultBlockState().setValue(ControlPanelBlock.FACING, facing), Block.UPDATE_ALL);
        if (dcs) ModBlocks.DCS.get().complete(level, at);
        if (!(level.getBlockEntity(at) instanceof ControlPanelBlockEntity box)) throw new IllegalStateException("No control panel at " + at.toShortString());
        plant.world.controls().loaded(box);
        plant.devices.add(at.immutable());
        if (dcs) plant.devices.add(at.above().immutable());
        return box;
    }

    /**
     * A display wall of {@code cols} by {@code rows} panels with its origin (lower-left seen from the front) at {@code origin},
     * its screens to {@code facing}: the panels placed one by one as a player places them, so the wall rules form it.
     */
    static void wall(PlantBuilder plant, BlockPos origin, int cols, int rows, Direction facing) {
        var right = Direction.fromDelta(facing.getStepZ(), 0, -facing.getStepX());
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) {
                var at = origin.relative(right, c).above(r);
                var state = ModBlocks.DISPLAY_PANEL.get().defaultBlockState().setValue(DisplayPanelBlock.FACING, facing);
                // As a player's placement: the panel takes its joins to the left and below from its placed neighbours.
                plant.level.setBlock(at, Block.updateFromNeighbourShapes(state, plant.level, at), Block.UPDATE_ALL);
                plant.devices.add(at.immutable());
            }
    }

    /** The record of the wall whose origin panel stands at {@code origin}, or null while it forms no wall. */
    static @Nullable UUID wallRecord(PlantBuilder plant, BlockPos origin) {
        return plant.level.getBlockEntity(origin) instanceof DisplayPanelBlockEntity panel && panel.origin() ? panel.wall() : null;
    }

    /**
     * The reading an equipment's built-in channel {@code channel} offers over socket {@code port} (its id as
     * {@code ControlInput.builtIn} makes it from the socket's host).
     */
    public static UUID builtIn(DataPort port, String channel) {
        return UUID.nameUUIDFromBytes(("icheme:equipment-input:" + port.host() + ":" + channel).getBytes(StandardCharsets.UTF_8));
    }

    /** {@code ports} with no null, each once, in order. */
    static List<DataPort> present(List<@Nullable DataPort> ports) {
        var out = new ArrayList<DataPort>();
        var seen = new HashSet<UUID>();
        for (var p : ports) if (p != null && seen.add(p.id())) out.add(p);
        return out;
    }

    /**
     * One data cable through {@code ports} as a player lays one, with branches ({@link CableTree}): the first socket starts it,
     * each next socket the nearest to the cable laid so far, joined by the shortest run of free cells (air inside the plant's
     * box, at or above its base, not reserved). A socket whose cell holds something other than air or a data cable, or that no
     * free run reaches, is left out with a log line. A cell already holding a data cable (a drive's cable on a pump's socket)
     * keeps its joints and sockets and gains the new ones: the laying tool's way of running a second line into a cable a
     * player laid before. Returns the number of sockets joined (0 where fewer than two are).
     */
    static int cable(PlantBuilder plant, List<DataPort> ports, String what) {
        return cable(plant, ports, null, what);
    }

    /** A data cable along {@code cells}, each beside the one before it, with no socket on it yet: what brings a unit's signals to a station far from it. The cables of both its ends join it. */
    static void trunk(PlantBuilder plant, List<BlockPos> cells) {
        var links = new LinkedHashMap<BlockPos, Set<Direction>>();
        for (var at : cells) {
            if (!plant.level.getBlockState(at).isAir()) throw new IllegalStateException("No room for a signal cable at " + at.toShortString());
            links.put(at, EnumSet.noneOf(Direction.class));
        }
        for (int i = 1; i < cells.size(); i++) {
            var way = PlantBuilder.toward(cells.get(i - 1), cells.get(i));
            links.get(cells.get(i - 1)).add(way);
            links.get(cells.get(i)).add(way.getOpposite());
        }
        lay(plant, List.of(), links);
    }

    /**
     * The same, begun at {@code trunk}, an end of a cable that lies already ({@link #trunk(PlantBuilder, List)}) and the cell before it on that cable; null: at the first socket. Only this box is searched, however
     * far the trunk goes.
     */
    static int cable(PlantBuilder plant, List<DataPort> ports, CableTree.@Nullable Socket trunk, String what) {
        var level = plant.level;
        var free = new ArrayList<DataPort>();
        for (var p : ports) {
            var state = level.getBlockState(p.cell());
            if (state.isAir() || state.is(ModBlocks.DATA_CABLE.get())) free.add(p);
            else IChemE.LOGGER.warn("control_yard cable={} leaves out the socket at {}: its cell holds {}", what, p.cell().toShortString(), state.getBlock());
        }
        int far = trunk == null ? 0 : 1;
        if (free.size() + far < 2) return 0;
        var sockets = new ArrayList<CableTree.Socket>();
        if (trunk != null) sockets.add(trunk);
        for (var p : free) sockets.add(new CableTree.Socket(p.cell(), p.cell().relative(p.face())));
        var plan = CableTree.plan(sockets, c -> plant.inside(c) && c.getY() >= plant.base.getY() && !plant.reserved.contains(c) && level.getBlockState(c).isAir(), c -> laid(level, c));
        var joined = new HashSet<>(plan.joined());
        for (int i = 0; i < free.size(); i++)
            if (!joined.contains(i + far))
                IChemE.LOGGER.warn("control_yard cable={} leaves out the socket at {}: no free cable path", what, free.get(i).cell().toShortString());
        var order = new ArrayList<DataPort>();
        for (int i : plan.joined()) if (i >= far) order.add(free.get(i - far));
        if (order.size() + far < 2) return 0;
        var cells = lay(plant, order, plan.links());
        IChemE.LOGGER.info("control_yard cable={} sockets={} cells={}", what, order.size(), cells.size());
        plant.cables.put(what, new Cabling(List.copyOf(order), List.copyOf(cells)));
        severed(plant, "after " + what);
        return order.size();
    }

    /**
     * The column, then every other unit of the plant in the order placed whose shape has a data socket (owner, 2026-12-11:
     * "Data cable should connect to all equipment in the test world"): the heaters, exchangers, coolers and condensers, the
     * desalter, the pumps and their motors, the boilers and the cooling tower. A drum the built column holds has no socket
     * of its own ({@code ControlHosts}: the column's carries its readings); a sensor fitted on it brings its connector, which
     * a station cables as the sensor's.
     */
    static List<Vessel> dataUnits(PlantBuilder plant) {
        var out = new ArrayList<Vessel>();
        if (plant.column != null) out.add(plant.column);
        for (var v : plant.structures) {
            if (v == plant.column || ShapeRasterizer.services(v.shape()).data() == null) continue;
            if (v.shape().kind() == EquipmentShape.Kind.DRUM && AssemblyService.columnHolds(plant.level, v.origin())) continue;
            out.add(v);
        }
        return out;
    }

    /** Unit {@code unit}'s socket named for the log: its kind and its origin. */
    static String socketName(Vessel unit) {
        return unit.shape().kind().name().toLowerCase(java.util.Locale.ROOT) + " at " + unit.origin().toShortString();
    }

    /**
     * The cells where a plant's start ends the power cables of {@code motors}: each motor's power socket, null where not yet
     * bound. A power cable laid into a cell holding a data cable would replace it, so a station's cable keeps out of them; the
     * start's data cable joins it ({@code PlantBuilder.lay}).
     */
    static List<@Nullable BlockPos> powerEnds(PlantBuilder plant, Collection<Vessel> motors) {
        var out = new ArrayList<@Nullable BlockPos>();
        for (var motor : motors) {
            var port = PlantBuilder.port(plant, motor.origin(), CableMedium.POWER);
            out.add(port == null ? null : port.cell());
        }
        return out;
    }

    /** What {@link #cableBound} did: the sockets its cable joins, and the names of those not bound. */
    record Cabled(int sockets, List<String> unbound) {}

    /**
     * A station's cable ({@link #cable}, called {@code what}) through those of {@code ports} that are bound, after {@code waited}
     * ticks; the others logged by their {@code names} under {@code station}. Clear of the {@code powerEnds} bound.
     */
    static Cabled cableBound(PlantBuilder site, String station, List<@Nullable DataPort> ports, List<String> names, List<@Nullable BlockPos> powerEnds, int waited, String what) {
        return cableBound(site, station, ports, null, names, powerEnds, waited, what);
    }

    /** The same from {@code trunk}, an end of the cable that brings the signals there ({@link #cable(PlantBuilder, List, CableTree.Socket, String)}); null: from the first socket. */
    static Cabled cableBound(PlantBuilder site, String station, List<@Nullable DataPort> ports, CableTree.@Nullable Socket trunk, List<String> names, List<@Nullable BlockPos> powerEnds, int waited, String what) {
        for (var end : powerEnds) if (end != null) site.reserved.add(end);
        var bound = present(ports);
        var unbound = new ArrayList<String>();
        if (bound.size() < ports.size()) {
            for (int i = 0; i < ports.size(); i++) if (ports.get(i) == null) unbound.add(names.get(i));
            IChemE.LOGGER.warn("control_yard {}: {} of {} sockets bound after {} ticks; cabling those; unbound: {}", station, bound.size(), ports.size(), waited,
                    String.join(", ", unbound));
        }
        return new Cabled(cable(site, bound, trunk, what), List.copyOf(unbound));
    }

    /** A data cable as laid: the sockets it joined and its cells. */
    record Cabling(List<DataPort> sockets, List<BlockPos> cells) {
    }

    /**
     * Refuses a plant one of whose data cables no longer joins every socket it was laid through: what was built or laid since has cut it. Read off the cable blocks by the law the controllers' own bus goes by.
     */
    static void severed(PlantBuilder plant, String when) {
        var cables = new HashMap<BlockPos, DataBus.Cable>();
        var ports = new HashMap<UUID, DataPort>();
        for (var c : plant.cables.values()) {
            for (var p : c.sockets()) ports.put(p.id(), p);
            // With the cable it was joined to, a trunk laid by another ({@link #trunk}).
            var next = new java.util.ArrayDeque<>(c.cells());
            while (!next.isEmpty()) {
                var at = next.poll();
                if (cables.containsKey(at) || !(plant.level.getBlockEntity(at) instanceof ConduitBlockEntity cable) || cable.geometry().medium() != CableMedium.DATA) continue;
                cables.put(at, cable.cable());
                for (var d : laid(plant.level, at)) next.add(at.relative(d));
            }
        }
        var bus = new DataBus(cables.values(), ports);
        plant.cables.forEach((what, c) -> {
            var first = c.sockets().getFirst();
            for (var p : c.sockets()) if (!bus.connected(first.id(), p.id())) {
                var gone = c.cells().stream().filter(at -> !cables.containsKey(at)).map(at -> at.toShortString() + " holds " + plant.level.getBlockState(at).getBlock()).toList();
                throw new IllegalStateException("The data cable of " + what + " is cut between " + first.cell().toShortString() + " and " + p.cell().toShortString() + ", " + when + ": " + gone);
            }
        });
    }

    /** The joints of the data cable block at {@code cell}; none where there is none. */
    private static Set<Direction> laid(net.minecraft.world.level.Level level, BlockPos cell) {
        if (!(level.getBlockEntity(cell) instanceof ConduitBlockEntity cable) || cable.geometry().medium() != CableMedium.DATA) return Set.of();
        var out = EnumSet.noneOf(Direction.class);
        for (var d : Direction.values()) if ((cable.geometry().joints() & 1 << d.ordinal()) != 0) out.add(d);
        return out;
    }

    /** The cable blocks of {@code links} with the sockets {@code ports}' joints; a cell already holding a data cable keeps its own. */
    private static List<BlockPos> lay(PlantBuilder plant, List<DataPort> ports, Map<BlockPos, Set<Direction>> links) {
        var level = plant.level;
        var joints = new LinkedHashMap<BlockPos, ConduitGeometry.Key>();
        var ends = new HashMap<BlockPos, Map<Direction, UUID>>();
        var kept = new HashMap<BlockPos, ConduitBlockEntity>();
        for (var e : links.entrySet()) {
            var cell = e.getKey();
            var key = new ConduitGeometry.Key(0, 0, CableMedium.DATA);
            if (level.getBlockEntity(cell) instanceof ConduitBlockEntity old && old.geometry().medium() == CableMedium.DATA) {
                kept.put(cell, old);
                key = old.geometry();
                var held = new EnumMap<Direction, UUID>(Direction.class);
                held.putAll(old.cable().endpoints());
                ends.put(cell, held);
            }
            for (var d : e.getValue()) key = key.connect(d.ordinal(), 0, 0);
            joints.put(cell, key);
        }
        for (var p : ports) {
            joints.put(p.cell(), joints.getOrDefault(p.cell(), new ConduitGeometry.Key(0, 0, CableMedium.DATA)).connect(p.face().ordinal(), p.u(), p.v()));
            ends.computeIfAbsent(p.cell(), c -> new EnumMap<>(Direction.class)).put(p.face(), p.id());
        }
        carry(joints, ports, kept.keySet());
        var dimension = level.dimension().location().toString();
        for (var entry : joints.entrySet()) {
            var cable = new DataBus.Cable(new DataBus.Site(dimension, entry.getKey(), 0), entry.getValue(), 0, ends.getOrDefault(entry.getKey(), Map.of()));
            var old = kept.get(entry.getKey());
            if (old != null) old.configure(cable);
            else PlantBuilder.place(plant, cable, ModBlocks.DATA_CABLE.get());
        }
        return new ArrayList<>(joints.keySet());
    }

    /**
     * The face points of the plain chain of two-joint cells each socket starts, chosen as the laying tool chooses them
     * ({@link SubBlockRoute#solve}). A chain ends before a junction, a kept cable or a cell with a second socket, at
     * that cell's point, or at the next socket's cell, with that socket's point.
     */
    private static void carry(Map<BlockPos, ConduitGeometry.Key> joints, List<DataPort> ports, Set<BlockPos> kept) {
        var at = new HashMap<BlockPos, List<DataPort>>();
        for (var p : ports) at.computeIfAbsent(p.cell(), c -> new ArrayList<>()).add(p);
        var done = new HashSet<UUID>();
        for (var p : ports) {
            if (!done.add(p.id())) continue;
            var cells = new ArrayList<BlockPos>();
            var in = new ArrayList<Integer>();
            var out = new ArrayList<Integer>();
            int first = (p.u() & 31) | (p.v() & 31) << 5, last = 0;
            var cur = p.cell();
            int face = p.face().ordinal();
            while (true) {
                var key = joints.get(cur);
                var here = at.getOrDefault(cur, List.of());
                boolean plain = key != null && Integer.bitCount(key.joints()) == 2 && (key.joints() & 1 << face) != 0
                        && !kept.contains(cur) && !cells.contains(cur);
                boolean start = cur.equals(p.cell());
                if (!plain || (start ? here.size() != 1 : here.size() > 1)) {
                    if (!start) last = key == null ? 0 : (int) (key.offsets() >> 10 * face) & 1023;
                    break;
                }
                int leave = Integer.numberOfTrailingZeros(key.joints() & ~(1 << face));
                if (!start && here.size() == 1) {
                    var q = here.getFirst();
                    if (q.face().ordinal() != leave) {
                        last = (int) (key.offsets() >> 10 * face) & 1023;
                        break;
                    }
                    done.add(q.id());
                    cells.add(cur);
                    in.add(face);
                    out.add(leave);
                    last = (q.u() & 31) | (q.v() & 31) << 5;
                    break;
                }
                cells.add(cur);
                in.add(face);
                out.add(leave);
                cur = cur.relative(Direction.from3DDataValue(leave));
                face = leave ^ 1;
            }
            if (cells.size() < 2) continue;
            var between = SubBlockRoute.solve(in.stream().mapToInt(i -> i).toArray(),
                    out.stream().mapToInt(i -> i).toArray(), first, last, CableMedium.DATA.outside());
            for (int i = 0; i < between.length; i++) {
                int u = signed5(between[i] & 31), v = signed5(between[i] >> 5 & 31);
                joints.put(cells.get(i), joints.get(cells.get(i)).connect(out.get(i), u, v));
                joints.put(cells.get(i + 1), joints.get(cells.get(i + 1)).connect(in.get(i + 1), u, v));
            }
        }
    }

    private static int signed5(int value) {
        return value >= 16 ? value - 32 : value;
    }

    // ---- facts, as the cadence applies a screen's edit -------------------------------------------------------------

    private static ControlFacts.Panel panelFacts(FluidWorldAuthority world, UUID id) {
        var p = world.controls().facts().panel(id);
        if (p == null) throw new IllegalStateException("No control panel " + id);
        return p;
    }

    /**
     * The generated station's trends, tile places and stream names: each registered source's or sink's name is saved as its
     * stream's own name, as a player's rename writes it, so a reset gives the stream back to its device label.
     */
    static void console(PlantBuilder plant, UUID id, List<UUID> trends, Map<String, ControlFacts.Place> places,
                        Map<BlockPos, String> names) {
        console(plant.world, id, trends, places, named(plant, id, names));
    }

    /** The same with the streams' names, and the places of their open ends where they have one, by their keys ({@link PlantSheet#boundaryKey}). */
    static void console(FluidWorldAuthority world, UUID id, List<UUID> trends, Map<String, ControlFacts.Place> places, Map<String, ControlFacts.StreamStyle> styles) {
        var p = panelFacts(world, id);
        var kept = trends.stream().distinct().limit(ControlFacts.Panel.TRENDS).toList();
        var streams = p.streams();
        for (var e : styles.entrySet()) streams = ControlFacts.Panel.styled(streams, e.getKey(), e.getValue().name(), e.getValue().route());
        world.controls().facts().panel(p.edit(p.settings(), p.program(), kept, places, streams));
    }

    /** {@code names}, by the blocks their streams end at, as console {@code id} saves them. */
    static Map<String, ControlFacts.StreamStyle> named(PlantBuilder plant, UUID id, Map<BlockPos, String> names) {
        var out = new java.util.LinkedHashMap<String, ControlFacts.StreamStyle>();
        names.forEach((at, name) -> {
            var boundary = plant.world.at(plant.position(at));
            if (boundary.isPresent()) out.put(PlantSheet.boundaryKey(boundary.get().device().id()), new ControlFacts.StreamStyle(name, List.of()));
            else IChemE.LOGGER.warn("control_yard station={} stream={} at={}: no registered boundary", id, name, at.toShortString());
        });
        return out;
    }

    static String lineLabel(String line) {
        return Character.toUpperCase(line.charAt(0)) + line.substring(1);
    }

    /**
     * Wall {@code id} linked to the terminal {@code source} it mirrors, one revision on, as a player's Link sets it. The wall shows
     * the terminal only while its bus reaches it ({@code ControlService.wallSource} checks on every read); else "no link".
     */
    static void pairWall(FluidWorldAuthority world, UUID id, UUID source) {
        var p = panelFacts(world, id);
        if (!p.isWall()) throw new IllegalStateException("Panel " + id + " is no display wall");
        world.controls().facts().panel(p.linkWall(source));
    }

    /** Box {@code id}'s settings, its program dropped, one revision on. */
    static void settings(FluidWorldAuthority world, UUID id, ControlSettings settings) {
        var p = panelFacts(world, id);
        world.controls().facts().panel(p.edit(settings, null));
    }

    /** Box {@code id}'s program, one revision on. */
    static void program(FluidWorldAuthority world, UUID id, ProgramFacts program) {
        var p = panelFacts(world, id);
        world.controls().facts().panel(p.edit(p.settings(), program));
    }

    /** {@link #program(FluidWorldAuthority, UUID, ProgramFacts)} in a box called {@code name}. */
    static void program(FluidWorldAuthority world, UUID id, ProgramFacts program, String name) {
        var p = panelFacts(world, id);
        var s = p.settings();
        world.controls().facts().panel(p.edit(new ControlSettings(name, s.enabled(), s.sensor(), s.output(), s.unit(), s.target(), s.action(), s.hand()), program));
    }

    /** Controller box {@code id} holding {@code settings}, as its Control tab's Apply sets them. */
    static void loop(FluidWorldAuthority world, UUID id, ControlSettings settings) {
        world.controls().facts().panel(panelFacts(world, id).edit(settings, null));
    }

    /**
     * Valve {@code valve}'s own controller (at {@code at}) holding {@code settings}: made as its Control tab makes it at the first
     * open (off, the simple form, acting on its valve), then edited as its Apply does. Refused where the valve may hold none.
     */
    static UUID hosted(FluidWorldAuthority world, long valve, BlockPos at, String dimension, ControlSettings settings) {
        if (!world.controls().hostsController(valve)) throw new IllegalStateException("Valve " + valve + " may hold no controller of its own");
        var id = ControlFacts.hosted(valve);
        var p = world.controls().facts().panel(id);
        if (p == null) {
            var s = ControlSettings.EMPTY;
            p = new ControlFacts.Panel(id, dimension, at, false, 0, new ControlSettings(s.name(), false, null, valve, s.unit(), s.target(), s.action()), null, valve);
            world.controls().facts().panel(p);
        }
        world.controls().facts().panel(p.edit(settings, null));
        return id;
    }

    // ---- the sheet's arrangement -------------------------------------------------------------------------------------

    /**
     * A sheet arranged once (brief 21): each tile key of {@code plan} (its world x and z) on a grid of {@link #GRID_X} by
     * {@link #GRID_Y} design px, at the cell nearest its plan place at 12 px a block from the plan's north-west corner; a cell
     * taken goes to the next free one east on its row. The plan's order stays: a tile a cell or more east (south) of another
     * stays east (south) of it, or on a later cell of the same row. Keys in order of their plan place, north first.
     */
    public static Map<String, ControlFacts.Place> arrange(Map<String, int[]> plan) {
        var out = new LinkedHashMap<String, ControlFacts.Place>();
        if (plan.isEmpty()) return out;
        int x0 = plan.values().stream().mapToInt(p -> p[0]).min().orElseThrow(), z0 = plan.values().stream().mapToInt(p -> p[1]).min().orElseThrow();
        var keys = new ArrayList<>(plan.keySet());
        keys.sort(Comparator.<String>comparingInt(k -> plan.get(k)[1]).thenComparingInt(k -> plan.get(k)[0]).thenComparing(k -> k));
        var taken = new HashSet<Long>();
        for (var k : keys) {
            var p = plan.get(k);
            int cx = (int) Math.round((p[0] - x0) * 12.0 / GRID_X), cy = (int) Math.round((p[1] - z0) * 12.0 / GRID_Y);
            while (!taken.add(((long) cy << 32) | (cx & 0xffffffffL))) cx++;
            out.put(k, new ControlFacts.Place(cx * GRID_X, cy * GRID_Y));
        }
        return out;
    }

    /** A tile's key on the sheet: a unit's its origin ({@code PlantSources.key}), a device's its fluid id. */
    public static String key(BlockPos origin) {
        return origin.getX() + "," + origin.getY() + "," + origin.getZ();
    }

    /** The plan place of {@code origin}: its x and z. */
    static int[] plan(BlockPos origin) {
        return new int[] {origin.getX(), origin.getZ()};
    }

    static Map<String, int[]> plan(List<BlockPos> units, Map<Long, BlockPos> devices) {
        var out = new LinkedHashMap<String, int[]>();
        for (var u : units) out.put(key(u), plan(u));
        for (var e : devices.entrySet()) out.put(Long.toString(e.getKey()), plan(e.getValue()));
        return out;
    }
}
