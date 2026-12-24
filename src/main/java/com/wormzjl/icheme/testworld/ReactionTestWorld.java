package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The world type "IChemE reaction test" (batch 2026-12-23-test-world-hydroprocessing, P7; owner, 2026-12-23: the hydroprocessing
 * units in one world of their own, apart from the column test world): a superflat creative world ({@code
 * data/icheme/worldgen/world_preset/reaction_test.json}) in which the units of {@link #UNITS} are built on the world's first load
 * and started one after the other. A further unit is one more entry of that list.
 *
 * <p>Plan view, north up: the spawn, a process simulator for each unit beside it with the unit's sheet; then each unit's Control
 * station ({@link UnitStation}); then the units' boxes in a row, their north edges in line:
 * <pre>
 *                         S s s s
 *         C                  C                  C
 *   +-- U-300 --+     +-- U-400 --+     +-- U-500 --+
 * </pre>
 *
 * <p>Its ground has one layer of dirt more than the column test world's: a world is recognised by its layers alone
 * ({@link ColumnTestWorld#isPreset(net.minecraft.server.MinecraftServer, net.minecraft.world.level.chunk.ChunkGenerator,
 * ResourceKey)}), so each of the two keeps out of the other's. The starts read published state and queue a player's edits on the
 * server tick ({@link HydroUnitStart}): nothing here solves or computes process state.
 */
public final class ReactionTestWorld {
    private ReactionTestWorld() {}

    /** The preset's key. */
    public static final ResourceKey<WorldPreset> PRESET = ResourceKey.create(Registries.WORLD_PRESET, ResourceLocation.fromNamespaceAndPath(IChemE.MOD_ID, "reaction_test"));
    /** The saved flag's name on the overworld ({@link Flag}): {@code data/icheme_reaction_test_world.dat} (documentation/reference/FORMATS.md). */
    public static final String DATA = "icheme_reaction_test_world";
    /** The flag's format ({@code format} in its tag): fields {@code built}, {@code started}, {@code chunks}. */
    public static final int FORMAT = 1;
    /** Blocks between two units' boxes, and between the spawn and their north edges: the stations stand between. */
    static final int UNIT_GAP = 8, SPAWN_GAP = 8;
    /** The start messages' keys, and the units' titles', begin so. */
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
     * @param steps         its start's steps
     * @param status        its readings in one line, for the log
     * @param simulatorCase its sheet, for the process simulator at spawn
     * @param trends        the rig's readings its Control station plots
     */
    public record Unit<R extends HydroUnitRig>(String name, String title, BlockPos below, BlockPos above, BiFunction<ServerLevel, BlockPos, R> rig, Consumer<R> build,
                                               Function<R, List<HydroUnitStart.Step>> steps, Function<R, String> status, Supplier<byte[]> simulatorCase, List<String> trends) {
        public Unit {
            trends = List.copyOf(trends);
        }
    }

    /** The world's units, west to east, in the order they start. */
    public static final List<Unit<?>> UNITS = List.of(
            new Unit<HydroDieselRig>("U-300", MESSAGES + "u300", HydroDieselRig.BELOW, HydroDieselRig.ABOVE, (level, base) -> HydroDieselRig.of(level, base, true), HydroDieselRig::build,
                    HydroDieselRig::steps, HydroDieselRig::status, HydroUnit::simulatorCase,
                    List.of(HydroUnit.HP_SEPARATOR + " pressure", HydroUnit.COMPRESSOR + " flow", HydroUnit.MAKEUP, HydroUnit.WASH_WATER, HydroUnit.HP_SEPARATOR + " level",
                            HydroUnit.HP_SEPARATOR + " boot", HydroUnit.LP_SEPARATOR + " level")),
            new Unit<HydroResidueRig>("U-400", MESSAGES + "u400", HydroResidueRig.BELOW, HydroResidueRig.ABOVE, (level, base) -> HydroResidueRig.of(level, base, List.of()), HydroResidueRig::build,
                    HydroResidueRig::steps, HydroResidueRig::status, HydroResidueUnit::simulatorCase,
                    List.of(HydroResidueUnit.PURGE, HydroResidueUnit.MAKEUP, HydroResidueUnit.BYPASS + " temperature", HydroResidueUnit.STEAM, HydroResidueUnit.HOT_SEPARATOR + " level",
                            HydroResidueUnit.COLD_SEPARATOR + " level", HydroResidueUnit.STEAM_FLASH + " level", HydroResidueUnit.OVERHEAD_DRUM + " level")),
            new Unit<HydroCrackerRig>("U-500", MESSAGES + "u500", HydroCrackerRig.BELOW, HydroCrackerRig.ABOVE, (level, base) -> HydroCrackerRig.of(level, base, true, List.of(), List.of()), HydroCrackerRig::build,
                    HydroCrackerRig::steps, HydroCrackerRig::status, HydroCrackerUnit::simulatorCase,
                    List.of(HydroCrackerUnit.TREATER_SEPARATOR + " pressure", HydroCrackerUnit.BLEED_VALVE, HydroCrackerUnit.TREATER_COMPRESSOR + " flow", HydroCrackerUnit.MAKEUP,
                            HydroCrackerUnit.TREATER_SEPARATOR + " level", HydroCrackerUnit.GAS_DRUM + " level", HydroCrackerUnit.CRACKER_SEPARATOR + " level", HydroCrackerUnit.FLASH_DRUM + " level")));

    /** A unit that stands, with its Control station (null: its place failed, logged). */
    public static final class Built<R extends HydroUnitRig> {
        public final Unit<R> unit;
        public final R rig;
        private final @Nullable UnitStation station;
        private boolean fitted;

        private Built(Unit<R> unit, R rig, @Nullable UnitStation station) {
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

        /** Whether its start has fitted it, all but the process itself: joined, its catalyst in, its level controls on. */
        public boolean fitted() {
            return fitted;
        }

        /** The sockets its Control station's cable joins, and the names of those that were not bound when it was laid. */
        public int sockets() {
            return station == null ? 0 : station.sockets;
        }

        public List<String> unbound() {
            return station == null ? List.of() : station.unbound;
        }

        /** The chunks held for it until its start ends. */
        public List<ChunkPos> chunks() {
            return station == null ? rig.plant.chunks() : station.site.chunks();
        }

        private List<HydroUnitStart.Step> steps() {
            return unit.steps().apply(rig);
        }
    }

    /** The starts running in this server, or null. */
    private static @Nullable Starts running;
    /** The Control stations waiting for their sockets. */
    private static final List<UnitStation> stations = new ArrayList<>();

    public static void register(IEventBus bus) {
        bus.addListener(ReactionTestWorld::started);
        bus.addListener(ReactionTestWorld::tick);
        bus.addListener(ReactionTestWorld::login);
        bus.addListener(ReactionTestWorld::stopping);
    }

    // ---- where things stand ----------------------------------------------------------------------------------------------

    /** The bases of {@code units} in a row from west to east, {@link #UNIT_GAP} blocks between their boxes, the boxes' north edges in line {@link #SPAWN_GAP} south of {@code spawn}, the row centred on its x. */
    static List<BlockPos> bases(List<Unit<?>> units, BlockPos spawn) {
        int width = (units.size() - 1) * UNIT_GAP;
        for (var u : units) width += u.above().getX() - u.below().getX() + 1;
        int west = spawn.getX() - width / 2;
        var out = new ArrayList<BlockPos>();
        for (var u : units) {
            out.add(new BlockPos(west - u.below().getX(), spawn.getY() - u.below().getY(), spawn.getZ() + SPAWN_GAP - u.below().getZ()));
            west += u.above().getX() - u.below().getX() + 1 + UNIT_GAP;
        }
        return out;
    }

    /** The simulator of the unit {@code index}, in a row beside the spawn. */
    static BlockPos simulator(BlockPos spawn, int index) {
        return spawn.offset(2 * (index + 1), 0, 2);
    }

    /** The ground {@code units} take with their spawn at {@code spawn}: the spawn, the simulators, the stations and the boxes. */
    public static ControlYard.Box ground(List<Unit<?>> units, BlockPos spawn) {
        var bases = bases(units, spawn);
        int x0 = spawn.getX(), x1 = simulator(spawn, units.size() - 1).getX(), y1 = spawn.getY(), z1 = spawn.getZ();
        for (int i = 0; i < units.size(); i++) {
            var low = bases.get(i).offset(units.get(i).below());
            var high = bases.get(i).offset(units.get(i).above());
            x0 = Math.min(x0, low.getX());
            x1 = Math.max(x1, high.getX());
            y1 = Math.max(y1, high.getY());
            z1 = Math.max(z1, high.getZ());
        }
        return new ControlYard.Box(x0, spawn.getY(), spawn.getZ(), x1, y1, z1);
    }

    // ---- the world's first load --------------------------------------------------------------------------------------------

    private static Flag flag(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Flag::new, Flag::load, null), DATA);
    }

    /** On a fresh world of this preset: the world set up, the units built and their starts begun. */
    private static void started(ServerStartedEvent event) {
        var server = event.getServer();
        var level = server.overworld();
        if (!ColumnTestWorld.isPreset(server, level.getChunkSource().getGenerator(), PRESET)) return;
        var flag = flag(level);
        if (flag.chunks.length > 0) {
            // The world closed during the starts: a rig's state was in memory, so no start resumes.
            IChemE.LOGGER.info("reaction_test_world starts not finished before the world closed; started: {}; the others stand, finish them by hand", flag.started);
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
        level.setDefaultSpawnPos(spawn, 0);
        IChemE.LOGGER.info("reaction_test_world spawn={} facing=south", spawn.toShortString());
        var units = build(level, spawn, UNITS);
        flag.chunks = chunks(units);
        flag.setDirty();
        var left = new ArrayList<>(units);
        start(units, false, (unit, reached) -> {
            left.remove(unit);
            flag.chunks = chunks(left);
            if (reached) flag.started.add(unit.unit.name());
            flag.setDirty();
        });
    }

    private static long[] chunks(Collection<Built<?>> units) {
        var out = new LinkedHashSet<ChunkPos>();
        for (var u : units) out.addAll(u.chunks());
        return out.stream().mapToLong(ChunkPos::toLong).toArray();
    }

    /**
     * {@code units} built beside {@code spawn}, a clear cell on the ground, each with its Control station, and a process simulator
     * with each one's sheet. Each is tried by itself: a fault is logged and leaves the others. Those that stand, their chunks
     * held until their start ends or their plant is released.
     */
    public static List<Built<?>> build(ServerLevel level, BlockPos spawn, List<Unit<?>> units) {
        var bases = bases(units, spawn);
        var out = new ArrayList<Built<?>>();
        for (int i = 0; i < units.size(); i++) try {
            out.add(build(level, bases.get(i), units.get(i)));
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world unit={} build failed", units.get(i).name(), e);
        }
        for (int i = 0; i < units.size(); i++) try {
            ColumnTestWorld.placeSimulator(level, simulator(spawn, i), units.get(i).simulatorCase().get());
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world unit={} simulator failed", units.get(i).name(), e);
        }
        return out;
    }

    private static <R extends HydroUnitRig> Built<R> build(ServerLevel level, BlockPos base, Unit<R> unit) {
        var rig = unit.rig().apply(level, base);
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

    // ---- the starts --------------------------------------------------------------------------------------------------------

    /**
     * The starts of {@code units} on the server tick. Every unit is fitted from the first ticks on, side by side: its first {@link #FITTING}
     * steps, and its Control station's cables. The steps of the process follow one unit after the other, the next once the one before has
     * ended either way: each unit's first solves have the workers to themselves, and a world closed meanwhile holds whole plants at rest.
     * At a unit's end its chunks are let go, the players are told, and {@code ended} is told whether its last step was reached.
     * {@code paced}: {@link HydroUnitStart}'s.
     */
    public static void start(List<Built<?>> units, boolean paced, BiConsumer<Built<?>, Boolean> ended) {
        running = new Starts(units, paced, ended);
    }

    /** {@code unit}'s Control station cabled from the next tick on, once: the unit's own cables and power are laid ({@link HydroUnitRig#ready}). Its start asks this once its first step is reached. */
    public static void cable(Built<?> unit) {
        var station = unit.station;
        if (station == null || station.begun) return;
        station.begun = true;
        stations.add(station);
    }

    /** The steps each unit's start begins with that make it whole and start nothing: its fittings stand; it is joined, its catalyst in, its level controls on. */
    private static final int FITTING = 2;

    private static final class Starts {
        /** The units whose start has not ended; the first has its turn. */
        private final List<Run> runs = new ArrayList<>();
        private final BiConsumer<Built<?>, Boolean> ended;

        Starts(List<Built<?>> units, boolean paced, BiConsumer<Built<?>, Boolean> ended) {
            this.ended = ended;
            for (var unit : units) runs.add(new Run(unit, paced));
        }

        /** Whether {@code run}'s process may start. */
        private boolean turn(Run run) {
            return runs.getFirst() == run;
        }

        boolean has(String unit) {
            return runs.stream().anyMatch(r -> r.unit.unit.name().equals(unit));
        }

        /** One tick; whether every start has ended. */
        boolean tick() {
            for (var run : List.copyOf(runs)) if (run.tick()) {
                runs.remove(run);
                run.end();
                ended.accept(run.unit, run.reached);
            }
            return runs.isEmpty();
        }

        /** One unit's start. */
        private final class Run {
            final Built<?> unit;
            private @Nullable HydroUnitStart start;
            /** Its step, whether its first was reached, and whether its last was. */
            private String step = "not begun";
            private boolean laid;
            boolean reached;

            Run(Built<?> unit, boolean paced) {
                this.unit = unit;
                try {
                    start = new HydroUnitStart(unit.unit.name(), unit.rig, steps(), paced, ok -> {
                        reached = ok;
                        laid |= ok;
                    });
                } catch (RuntimeException e) {
                    IChemE.LOGGER.error("reaction_test_world unit={} has no start", unit.unit.name(), e);
                }
            }

            /** The unit's steps, each noting its name as it begins: a start that has ended no longer says where. The second begins once the first is reached; its turn stands between the fitting and the process. */
            private List<HydroUnitStart.Step> steps() {
                var out = new ArrayList<HydroUnitStart.Step>();
                for (var s : unit.steps()) {
                    if (out.size() == FITTING) out.add(new HydroUnitStart.Step("its turn", () -> unit.fitted = true, () -> turn(this), () -> "the units before it", null, Integer.MAX_VALUE));
                    boolean first = out.isEmpty();
                    out.add(new HydroUnitStart.Step(s.name(), () -> {
                        step = s.name();
                        laid |= !first;
                        s.act().run();
                    }, s.reached(), s.missing(), s.progress(), s.patience()));
                }
                return out;
            }

            /** One tick; whether the start has ended. */
            boolean tick() {
                boolean over = start == null || start.tick();
                if (laid) cable(unit);
                return over;
            }

            void end() {
                // A start that ends before its station has cabled leaves it this tick: the chunks go now.
                if (unit.station != null && stations.remove(unit.station)) ReactionTestWorld.step(unit.station, true);
                unit.rig.plant.release();
                IChemE.LOGGER.info("reaction_test_world unit={} start {} step={} t={}", unit.unit.name(), reached ? "done" : "stopped", step, unit.rig.plant.world.onlineTick());
                var title = Component.translatable(unit.unit.title());
                var text = reached ? Component.translatable(MESSAGES + "started", title) : Component.translatable(MESSAGES + "stopped", title, step);
                for (var player : unit.rig.plant.level.getServer().getPlayerList().getPlayers()) player.sendSystemMessage(text);
            }
        }
    }

    /** One tick of {@code station}; whether it is done. Its fault is logged and leaves the unit's start going. */
    private static boolean step(UnitStation station, boolean last) {
        try {
            return station.step(last);
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("reaction_test_world station at {} stopped; the unit goes on", station.site.base.toShortString(), e);
            return true;
        }
    }

    private static void tick(ServerTickEvent.Post event) {
        var starts = running;
        if (starts != null && starts.tick() && running == starts) running = null;
        stations.removeIf(s -> step(s, false));
    }

    /** The units of {@code flag}'s world whose start neither reached its end nor goes on ({@code going}); none where a newer format wrote the flag: it does not say. */
    static List<Unit<?>> unfinished(Flag flag, Predicate<String> going) {
        if (!flag.built || flag.newer) return List.of();
        return UNITS.stream().filter(u -> !flag.started.contains(u.name()) && !going.test(u.name())).toList();
    }

    /** Every player joins a reaction test world in creative, and is told which units wait for a hand. */
    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var server = player.getServer();
        if (server == null) return;
        var flag = server.overworld().getDataStorage().get(new SavedData.Factory<>(Flag::new, Flag::load, null), DATA);
        if (flag == null) return;
        var starts = running;
        for (var unit : unfinished(flag, name -> starts != null && starts.has(name))) player.sendSystemMessage(Component.translatable(MESSAGES + "unfinished", Component.translatable(unit.title())));
        if (flag.built && player.gameMode.getGameModeForPlayer() != GameType.CREATIVE) player.setGameMode(GameType.CREATIVE);
    }

    private static void stopping(ServerStoppingEvent event) {
        running = null;
        stations.clear();
    }

    /**
     * The reaction test world's flag on the overworld, a saved format of the mod ({@link #DATA}, documentation/reference/FORMATS.md;
     * facts): whether the units were built (never again), the names of those whose start reached its last step, and the chunks
     * held loaded for the units whose start has not ended (released at the next server start if the world closed before).
     */
    static final class Flag extends SavedData {
        boolean built;
        /** Read from a newer format, of which {@link #built} alone is known; not saved. */
        boolean newer;
        final List<String> started = new ArrayList<>();
        long[] chunks = new long[0];

        static Flag load(CompoundTag tag, HolderLookup.Provider registries) {
            var flag = new Flag();
            int format = tag.getInt("format");
            if (format > FORMAT) {
                // A newer flag: the units stand, so they are never built again; nothing else is read.
                IChemE.LOGGER.info("reaction_test_world flag format={} newer than {}: read as built", format, FORMAT);
                flag.built = flag.newer = true;
                return flag;
            }
            flag.built = tag.getBoolean("built");
            for (var name : tag.getList("started", Tag.TAG_STRING)) flag.started.add(name.getAsString());
            flag.chunks = tag.getLongArray("chunks");
            return flag;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putInt("format", FORMAT);
            tag.putBoolean("built", built);
            var names = new ListTag();
            for (var name : started) names.add(StringTag.valueOf(name));
            tag.put("started", names);
            tag.putLongArray("chunks", chunks);
            return tag;
        }
    }
}
