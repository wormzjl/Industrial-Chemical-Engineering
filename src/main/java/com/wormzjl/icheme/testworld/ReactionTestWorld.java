package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The world type "IChemE reaction test" (batch 2026-12-23-test-world-hydroprocessing, P7; owner, 2026-12-23: the hydroprocessing
 * units in one world of their own, apart from the column test world): a superflat creative world ({@code
 * data/icheme/worldgen/world_preset/reaction_test.json}) in which the units of {@link #UNITS} are built on the world's first load
 * with their settings and every control on, and come up by themselves side by side (owner, 2026-12-24). A further unit is one more entry of that list.
 *
 * <p>Plan view, north up: the spawn, a process simulator for each unit beside it with the unit's sheet; then each unit's Control
 * station ({@link UnitStation}); then the units' boxes in a row, their north edges in line, and behind it the unit that serves them:
 * <pre>
 *                         S s s s
 *         C                  C                  C
 *   +-- U-300 --+     +-- U-400 --+     +-- U-500 --+
 *             C             C            C
 *       +-- U-700 --+ +-- U-800 --++-- U-600 --+
 * </pre>
 * U-600 regenerates the amine solution the three treat their gas with: {@link TreatingLines} takes it to their absorbers and back. U-800 makes the hydrogen the three loops take, and takes back
 * what they purge: {@link HydrogenLines}. U-700 strips their sour waters and sends the water back to wash their effluents: {@link SourWaterLines}.
 *
 * <p>Its ground has one layer of dirt more than the column test world's: a world is recognised by its layers alone
 * ({@link ColumnTestWorld#isPreset(net.minecraft.server.MinecraftServer, net.minecraft.world.level.chunk.ChunkGenerator,
 * ResourceKey)}), so each of the two keeps out of the other's. What the world does on the server tick is wait for the engine to bind what was
 * built, then queue each unit's settings, once ({@link HydroUnitRig#set}), and cable its station. It waits for nothing of the process and computes none.
 */
public final class ReactionTestWorld {
    private ReactionTestWorld() {}

    /** The preset's key. */
    public static final ResourceKey<WorldPreset> PRESET = ResourceKey.create(Registries.WORLD_PRESET, ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "reaction_test"));
    /** The saved flag's name on the overworld ({@link Flag}): {@code data/icheme_reaction_test_world.dat} (documentation/reference/FORMATS.md). */
    public static final String DATA = "icheme_reaction_test_world";
    /** The flag's format ({@code format} in its tag): fields {@code built}, {@code chunks}. */
    public static final int FORMAT = 1;
    /** Blocks between two units' boxes, and between the spawn and their north edges: the stations stand between. */
    static final int UNIT_GAP = 8, SPAWN_GAP = 8;
    /** Ticks a unit may wait for the engine to bind what was built (5 minutes of play). */
    static final int PATIENCE = 6000;
    /** The messages' keys, and the units' titles', begin so. */
    static final String MESSAGES = "message.icheme.reaction_test.";

    /**
     * A unit of the world.
     *
     * @param name          its number, as the flag and the log name it
     * @param title         the key of its title, as players read it
     * @param below         its box's low corner from its base
     * @param above         its box's high corner from its base
     * @param rig           its rig at a base; nothing is placed yet
     * @param build         builds the rig: its units, its lines and its valves' bodies
     * @param status        its readings in one line, for the log
     * @param simulatorCase its sheet, for the process simulator at spawn
     * @param trends        the rig's readings its Control station plots
     * @param behind        whether it stands south of the row, a unit that serves the row's ({@link #bases})
     * @param byRack        its rig beside its pipe rack, at the block of its battery limit on the rack's centre line ({@link RefineryWorld}); null: it has none yet
     */
    public record Unit<R extends HydroUnitRig>(String name, String title, BlockPos below, BlockPos above, BiFunction<ServerLevel, BlockPos, R> rig, Consumer<R> build,
                                               Function<R, String> status, Supplier<byte[]> simulatorCase, List<String> trends, boolean behind,
                                               @Nullable BiFunction<ServerLevel, BlockPos, R> byRack) {
        public Unit {
            trends = List.copyOf(trends);
        }

        /** A unit of the row. */
        public Unit(String name, String title, BlockPos below, BlockPos above, BiFunction<ServerLevel, BlockPos, R> rig, Consumer<R> build, Function<R, String> status, Supplier<byte[]> simulatorCase, List<String> trends) {
            this(name, title, below, above, rig, build, status, simulatorCase, trends, false, null);
        }

        /** This unit, which stands behind the row. */
        Unit<R> served() {
            return new Unit<>(name, title, below, above, rig, build, status, simulatorCase, trends, true, byRack);
        }

        /** This unit, whose rig {@code byRack} stands beside its pipe rack. */
        Unit<R> racked(BiFunction<ServerLevel, BlockPos, R> byRack) {
            return new Unit<>(name, title, below, above, rig, build, status, simulatorCase, trends, behind, byRack);
        }

        private int width() {
            return above.getX() - below.getX() + 1;
        }
    }

    /** The world's units: the row's from west to east, then those behind it. */
    public static final List<Unit<?>> UNITS = List.of(
            new Unit<HydroDieselRig>("U-300", MESSAGES + "u300", HydroDieselRig.BELOW, HydroDieselRig.ABOVE, (level, base) -> HydroDieselRig.of(level, base, true), HydroDieselRig::build,
                    HydroDieselRig::status, HydroUnit::simulatorCase,
                    List.of(HydroUnit.HP_SEPARATOR + " pressure", HydroUnit.CHARGE_PUMP + " hydrogen", HydroUnit.MAKEUP, HydroUnit.WASH_WATER, HydroUnit.HP_SEPARATOR + " level",
                            HydroUnit.HP_SEPARATOR + " boot", HydroUnit.LP_SEPARATOR + " level")).racked(HydroDieselRig::racked),
            new Unit<HydroResidueRig>("U-400", MESSAGES + "u400", HydroResidueRig.BELOW, HydroResidueRig.ABOVE, (level, base) -> HydroResidueRig.of(level, base, List.of()), HydroResidueRig::build,
                    HydroResidueRig::status, HydroResidueUnit::simulatorCase,
                    List.of(LoopAbsorber.PURGE, HydroResidueUnit.MAKEUP, HydroResidueUnit.BYPASS + " temperature", HydroResidueUnit.HOT_SEPARATOR + " level",
                            HydroResidueUnit.COLD_SEPARATOR + " level", HydroResidueUnit.SURGE_DRUM + " level")).racked((level, limit) -> HydroResidueRig.racked(level, limit, List.of())),
            new Unit<HydroCrackerRig>("U-500", MESSAGES + "u500", HydroCrackerRig.BELOW, HydroCrackerRig.ABOVE, (level, base) -> HydroCrackerRig.of(level, base, List.of(), List.of()), HydroCrackerRig::build,
                    HydroCrackerRig::status, HydroCrackerUnit::simulatorCase,
                    List.of(HydroCrackerUnit.TREATER_SEPARATOR + " pressure", HydroCrackerUnit.CHARGE_PUMP + " hydrogen", HydroCrackerUnit.OIL_PUMP + " hydrogen", HydroCrackerUnit.MAKEUP,
                            HydroCrackerUnit.TREATER_SEPARATOR + " level", HydroCrackerUnit.FLASH_DRUM + " level")).racked((level, limit) -> HydroCrackerRig.racked(level, limit, List.of(), List.of())),
            new Unit<SourWaterRig>("U-700", MESSAGES + "u700", SourWaterRig.BELOW, SourWaterRig.ABOVE, SourWaterRig::of, SourWaterRig::build, SourWaterRig::status, SourWaterUnit::simulatorCase,
                    List.of(SourWaterUnit.DRUM + " level", SourWaterUnit.STORED, SourWaterUnit.CONDENSATE, SourWaterUnit.WASH_DRUM + " level", SourWaterUnit.SOFT_WATER, SourWaterUnit.WASH, SourWaterUnit.STRIPPED)).served().racked(SourWaterRig::racked),
            new Unit<HydrogenRig>("U-800", MESSAGES + "u800", HydrogenRig.BELOW, HydrogenRig.ABOVE, HydrogenRig::of, HydrogenRig::build, HydrogenRig::status, HydrogenUnit::simulatorCase,
                    List.of(HydrogenUnit.RAW, HydrogenUnit.HEADER)).served().racked(HydrogenRig::racked),
            new Unit<TreatingRig>("U-600", MESSAGES + "u600", TreatingRig.BELOW, TreatingRig.ABOVE, TreatingRig::of, TreatingRig::build, TreatingRig::status, TreatingUnit::simulatorCase,
                    List.of(TreatingUnit.FLASH_DRUM + " level", TreatingUnit.FLASH_DRUM + " boot", TreatingUnit.SURGE_DRUM + " level", TreatingUnit.WATER_MAKEUP + " strength", TreatingUnit.SOLUTION_MAKEUP,
                            TreatingUnit.LEAN_PUMPS.get(0).lean(), TreatingUnit.LEAN_PUMPS.get(1).lean(), TreatingUnit.LEAN_PUMPS.get(2).lean())).served().racked(TreatingRig::racked));

    /** A unit that stands, with its Control station (null: its place failed, logged) and, for the unit that serves the row, the lines between it and the row's. */
    public static final class Built<R extends HydroUnitRig> {
        public final Unit<R> unit;
        public final R rig;
        private final @Nullable UnitStation station;
        /** The lines between the units, with the unit whose chunks hold theirs; null for the others, and where they could not be laid (logged). */
        public @Nullable UnitLines lines;

        Built(Unit<R> unit, R rig, @Nullable UnitStation station) {
            this.unit = unit;
            this.rig = rig;
            this.station = station;
        }

        /** The unit's readings in one line. */
        public String status() {
            return unit.status().apply(rig);
        }

        /** Whether its Control station is cabled and shows the unit. */
        public boolean cabled() {
            return station != null && station.cabled;
        }

        /** The sockets its Control station's cable joins, and the names of those that were not bound when it was laid. */
        public int sockets() {
            return station == null ? 0 : station.sockets;
        }

        public List<String> unbound() {
            return station == null ? List.of() : station.unbound;
        }

        /** The chunks held for it until its settings are in. */
        public List<ChunkPos> chunks() {
            var out = new LinkedHashSet<>(station == null ? rig.plant.chunks() : station.chunks());
            if (lines != null) out.addAll(lines.chunks());
            return List.copyOf(out);
        }
    }

    /** The units whose settings are not all in yet. */
    private static final List<Setting> running = new ArrayList<>();
    /** Whether this server found the last build's settings cut short by the world's close: each player who joins is told. */
    private static boolean closed;
    /** The Control stations waiting for their sockets. */
    private static final List<UnitStation> stations = new ArrayList<>();

    public static void register(IEventBus bus) {
        bus.addListener(ReactionTestWorld::started);
        bus.addListener(ReactionTestWorld::tick);
        bus.addListener(ReactionTestWorld::login);
        bus.addListener(ReactionTestWorld::stopping);
    }

    // ---- where things stand ----------------------------------------------------------------------------------------------

    /**
     * The bases of {@code units}. The row stands from west to east, {@link #UNIT_GAP} blocks between its boxes, the boxes' north edges in line {@link #SPAWN_GAP} south of {@code spawn}, the
     * row centred on its x. The units {@link Unit#behind} it stand in a row of their own, whose north edges lie {@link #SPAWN_GAP} south of the first's southmost and whose east edge is in line
     * with the first's: they take no place in the row, so it stands where it stood without them.
     */
    static List<BlockPos> bases(List<Unit<?>> units, BlockPos spawn) {
        var row = units.stream().filter(u -> !u.behind()).toList();
        int west = spawn.getX() - width(row) / 2, east = west + width(row), north = spawn.getZ() + SPAWN_GAP;
        int depth = row.stream().mapToInt(u -> u.above().getZ() - u.below().getZ() + 1).max().orElse(0);
        int behind = east - width(units.stream().filter(Unit::behind).toList());
        var out = new ArrayList<BlockPos>();
        for (var u : units) {
            int x = u.behind() ? behind : west, z = u.behind() ? north + depth + SPAWN_GAP : north;
            out.add(new BlockPos(x - u.below().getX(), spawn.getY() - u.below().getY(), z - u.below().getZ()));
            if (u.behind()) behind += u.width() + UNIT_GAP;
            else west += u.width() + UNIT_GAP;
        }
        return out;
    }

    /** The blocks {@code row} takes from west to east. */
    private static int width(List<Unit<?>> row) {
        return Math.max(0, row.size() - 1) * UNIT_GAP + row.stream().mapToInt(Unit::width).sum();
    }

    /** The simulator of the unit {@code index}, in a row beside the spawn. */
    static BlockPos simulator(BlockPos spawn, int index) {
        return spawn.offset(2 * (index + 1), 0, 2);
    }

    /** The ground {@code units} take with their spawn at {@code spawn}: the spawn, the simulators, the stations, the boxes, and a gap east of them for the lines between them. */
    public static ControlYard.Box ground(List<Unit<?>> units, BlockPos spawn) {
        var bases = bases(units, spawn);
        int x0 = spawn.getX(), x1 = simulator(spawn, units.size() - 1).getX(), y1 = spawn.getY(), z1 = spawn.getZ();
        for (int i = 0; i < units.size(); i++) {
            var low = bases.get(i).offset(units.get(i).below());
            var high = bases.get(i).offset(units.get(i).above());
            x0 = Math.min(x0, low.getX());
            x1 = Math.max(x1, high.getX() + UNIT_GAP);
            y1 = Math.max(y1, high.getY());
            z1 = Math.max(z1, high.getZ());
        }
        return new ControlYard.Box(x0, spawn.getY(), spawn.getZ(), x1, y1, z1);
    }

    // ---- the world's first load --------------------------------------------------------------------------------------------

    private static Flag flag(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Flag::new, Flag::load, null), DATA);
    }

    /** On a fresh world of this preset: the world set up, the units built, their settings to follow. */
    private static void started(ServerStartedEvent event) {
        var server = event.getServer();
        var level = server.overworld();
        if (!ColumnTestWorld.isPreset(server, level.getChunkSource().getGenerator(), PRESET)) return;
        var flag = flag(level);
        if (flag.chunks.length > 0) {
            // The world closed before the settings were in: a rig's state was in memory, so they do not resume.
            IChemE.LOGGER.info("reaction_test_world a unit's settings were not in before the world closed; set the rest by hand");
            closed = true;
            ForcedChunks.unowned(level, flag.chunks);
            flag.chunks = new long[0];
            flag.setDirty();
        }
        if (flag.built) return;
        if (level.getGameTime() != 0) {
            IChemE.LOGGER.info("reaction_test_world skipped: a superflat world like the preset's that has run before (game time {}) is not built in", level.getGameTime());
            return;
        }
        ColumnTestWorld.setUp(server, level);
        flag.built = true;
        flag.setDirty();
        var at = level.getSharedSpawnPos();
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        var spawn = new BlockPos(at.getX(), level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ()), at.getZ());
        // At the plot's south edge, the control room and the units before the player.
        level.setDefaultSpawnPos(spawn, 180);
        IChemE.LOGGER.info("reaction_test_world spawn={} facing=north", spawn.toShortString());
        var world = RefineryWorld.build(level, spawn, UNITS);
        var left = new ArrayList<>(world.units);
        if (left.isEmpty()) world.release();
        flag.chunks = chunks(world, left);
        flag.setDirty();
        set(world.units, false, (unit, in) -> {
            left.remove(unit);
            if (left.isEmpty()) world.release();
            flag.chunks = chunks(world, left);
            flag.setDirty();
        });
    }

    /** The chunks held while the units {@code left} wait for their settings: theirs, and those of the lines between the units until the last is set. */
    private static long[] chunks(RefineryWorld world, Collection<Built<?>> left) {
        return world.chunks(left).stream().mapToLong(ChunkPos::toLong).toArray();
    }

    /**
     * {@code units} built beside {@code spawn}, a clear cell on the ground, each with its Control station, and a process simulator
     * with each one's sheet; where they are the world's own, the solvent's, the hydrogen's and the water's lines between them. Each is tried by itself: a fault is logged and leaves the others. Those that stand, their
     * chunks held until their settings are in or their plant is released.
     */
    public static List<Built<?>> build(ServerLevel level, BlockPos spawn, List<Unit<?>> units) {
        var bases = bases(units, spawn);
        var out = new ArrayList<Built<?>>();
        boolean joined = units.equals(UNITS);
        for (int i = 0; i < units.size(); i++) try {
            out.add(build(level, bases.get(i), units.get(i), joined));
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world unit={} build failed", units.get(i).name(), e);
        }
        if (joined) for (var unit : out) if (unit.rig instanceof TreatingRig treating) try {
            unit.lines = TreatingLines.join(treating, out.stream().<HydroUnitRig>map(u -> u.rig).filter(rig -> rig != treating).toList());
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world the solvent's lines failed; the units stand", e);
        }
        if (joined) for (var unit : out) if (unit.rig instanceof HydrogenRig hydrogen) try {
            unit.lines = HydrogenLines.join(hydrogen, others(out, unit), east(out));
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world the hydrogen's lines failed; the units stand", e);
        }
        if (joined) for (var unit : out) if (unit.rig instanceof SourWaterRig water) try {
            unit.lines = SourWaterLines.join(water, others(out, unit), east(out));
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world the water's lines failed; the units stand", e);
        }
        for (int i = 0; i < units.size(); i++) try {
            ColumnTestWorld.placeSimulator(level, simulator(spawn, i), units.get(i).simulatorCase().get());
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world unit={} simulator failed", units.get(i).name(), e);
        }
        return out;
    }

    /** The rigs of {@code built} by their units' names, but {@code one}'s. */
    private static Map<String, HydroUnitRig> others(List<Built<?>> built, Built<?> one) {
        var out = new LinkedHashMap<String, HydroUnitRig>();
        for (var other : built) if (other != one) out.put(other.unit.name(), other.rig);
        return out;
    }

    /** The east edge of the ground {@code built} stands on. */
    private static int east(List<Built<?>> built) {
        return built.stream().mapToInt(u -> u.rig.plant.high.getX()).max().orElseThrow();
    }

    private static <R extends HydroUnitRig> Built<R> build(ServerLevel level, BlockPos base, Unit<R> unit, boolean joined) {
        var rig = unit.rig().apply(level, base);
        rig.joined = joined;
        try {
            unit.build().accept(rig);
        } catch (RuntimeException failure) {
            rig.plant.release();
            throw failure;
        }
        UnitStation station = null;
        try {
            station = UnitStation.build(unit.name(), rig, unit.trends());
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world unit={} station failed; the unit stands", unit.name(), e);
        }
        IChemE.LOGGER.info("reaction_test_world unit={} built base={} devices={} structures={} box={}..{}", unit.name(), base.toShortString(), rig.plant.devices.size(), rig.plant.structures.size(),
                rig.plant.low.toShortString(), rig.plant.high.toShortString());
        return new Built<>(unit, rig, station);
    }

    // ---- the settings ------------------------------------------------------------------------------------------------------

    /**
     * The settings of {@code units}, side by side, each as soon as the engine has bound its blocks. Then its station is cabled, its chunks are let go, the players
     * are told, and {@code ended} is told whether its settings all stand. {@code paced}: each tick first waits for the solves running on workers
     * ({@link CrudeUnitPlant.Rig#paced}), as a GameTest server ticks far ahead of them. A game runs at 20 ticks a second: unpaced.
     */
    public static void set(List<Built<?>> units, boolean paced, BiConsumer<Built<?>, Boolean> ended) {
        for (var unit : units) running.add(new Setting(unit, paced, ended));
    }

    /** {@code unit}'s Control station cabled from the next tick on, once: the unit's own cables and power are laid ({@link HydroUnitRig#ready}). */
    public static void cable(Built<?> unit) {
        var station = unit.station;
        if (station == null || station.begun) return;
        station.begun = true;
        stations.add(station);
    }

    /** One unit's settings. */
    private static final class Setting {
        private final Built<?> unit;
        private final boolean paced;
        private final BiConsumer<Built<?>, Boolean> ended;
        private int waited;

        Setting(Built<?> unit, boolean paced, BiConsumer<Built<?>, Boolean> ended) {
            this.unit = unit;
            this.paced = paced;
            this.ended = ended;
        }

        /** One tick; whether it is over: its settings are in and its station has cabled, or they failed. */
        boolean tick() {
            if (paced) unit.rig.tools.paced();
            boolean in = unit.rig.setAt() >= 0;
            String wrong = null;
            if (!in) try {
                in = unit.rig.set();
                if (!in && ++waited > PATIENCE) wrong = "waited " + PATIENCE + " ticks for " + unit.rig.missing();
            } catch (RuntimeException e) {
                IChemE.LOGGER.error("reaction_test_world unit={} settings failed", unit.unit.name(), e);
                wrong = String.valueOf(e.getMessage());
            }
            if (in) {
                cable(unit);
                if (unit.station != null && stations.contains(unit.station)) return false;
            } else if (wrong == null) return false;
            // A unit whose settings failed keeps its station: it is cabled this tick with what is bound, before the chunks go.
            if (unit.station != null && stations.remove(unit.station)) ReactionTestWorld.step(unit.station, true);
            unit.rig.plant.release();
            IChemE.LOGGER.info("reaction_test_world unit={} settings {} t={}", unit.unit.name(), in ? "in" : "stopped: " + wrong, unit.rig.plant.world.onlineTick());
            var text = Component.translatable(MESSAGES + (in ? "started" : "stopped"), Component.translatable(unit.unit.title()));
            for (var player : unit.rig.plant.level.getServer().getPlayerList().getPlayers()) player.sendSystemMessage(text);
            ended.accept(unit, in);
            return true;
        }
    }

    /** One tick of {@code station}; whether it is done. Its fault is logged and leaves the unit going. */
    private static boolean step(UnitStation station, boolean last) {
        try {
            return station.step(last);
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world station at {} stopped; the unit goes on", station.site.base.toShortString(), e);
            return true;
        }
    }

    private static void tick(ServerTickEvent.Post event) {
        stations.removeIf(s -> step(s, false));
        running.removeIf(Setting::tick);
    }

    /** Every player joins a reaction test world in creative, and is told where the world closed before the settings were in. */
    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var server = player.getServer();
        if (server == null) return;
        var flag = server.overworld().getDataStorage().get(new SavedData.Factory<>(Flag::new, Flag::load, null), DATA);
        if (flag == null) return;
        if (closed) player.sendSystemMessage(Component.translatable(MESSAGES + "closed"));
        if (flag.built && player.gameMode.getGameModeForPlayer() != GameType.CREATIVE) player.setGameMode(GameType.CREATIVE);
    }

    private static void stopping(ServerStoppingEvent event) {
        running.clear();
        stations.clear();
        closed = false;
    }

    /**
     * The reaction test world's flag on the overworld, a saved format of the mod ({@link #DATA}, documentation/reference/FORMATS.md;
     * facts): whether the units were built (never again), and the chunks held loaded for the units whose settings are not in yet (released at the next server start if the world closed before).
     */
    static final class Flag extends SavedData {
        boolean built;
        long[] chunks = new long[0];

        static Flag load(CompoundTag tag, HolderLookup.Provider registries) {
            var flag = new Flag();
            int format = tag.getInt("format");
            if (format > FORMAT) {
                // A newer flag: the units stand, so they are never built again; nothing else is read.
                IChemE.LOGGER.info("reaction_test_world flag format={} newer than {}: read as built", format, FORMAT);
                flag.built = true;
                return flag;
            }
            flag.built = tag.getBoolean("built");
            flag.chunks = tag.getLongArray("chunks");
            return flag;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putInt("format", FORMAT);
            tag.putBoolean("built", built);
            tag.putLongArray("chunks", chunks);
            return tag;
        }
    }
}
