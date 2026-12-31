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
 * with their settings and every control on, and come up by themselves side by side (owner, 2026-12-24). A further unit is one more entry of that list
 * and its place on the plot.
 *
 * <p>The units stand on a refinery's plot ({@link RefineryWorld}, {@link RefineryPlot}): each beside its own pipe rack, the main rack between them with the lines from unit to unit
 * ({@link RackLines}), and at the south edge, before the spawn, the control room with their Control stations, the big screens and a process simulator for each. U-600 regenerates the amine solution
 * the three hydroprocessing units treat their gas with, U-700 strips their sour waters and sends the water back to wash their effluents, U-800 makes the hydrogen their loops take and takes back
 * what they purge.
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
    /** Ticks a unit may wait for the engine to bind what was built (5 minutes of play). */
    static final int PATIENCE = 6000;
    /** The messages' keys, and the units' titles', begin so. */
    static final String MESSAGES = "message.icheme.reaction_test.";

    /**
     * A unit of the world.
     *
     * @param name          its number, as the flag, the plot and the log name it
     * @param title         the key of its title, as players read it
     * @param rig           its rig beside its pipe rack, at the block of its battery limit on the rack's centre line; nothing is placed yet
     * @param build         builds the rig: its units, its lines and its valves' bodies
     * @param status        its readings in one line, for the log
     * @param simulatorCase its sheet, for the process simulator in the control room
     * @param trends        the rig's readings its Control station plots
     */
    public record Unit<R extends HydroUnitRig>(String name, String title, BiFunction<ServerLevel, BlockPos, R> rig, Consumer<R> build, Function<R, String> status, Supplier<byte[]> simulatorCase, List<String> trends) {
        public Unit {
            trends = List.copyOf(trends);
        }
    }

    /** The world's units. */
    public static final List<Unit<?>> UNITS = List.of(
            new Unit<HydroDieselRig>("U-300", MESSAGES + "u300", HydroDieselRig::racked, HydroDieselRig::build, HydroDieselRig::status, HydroUnit::simulatorCase,
                    List.of(HydroUnit.HP_SEPARATOR + " pressure", HydroUnit.CHARGE_PUMP + " hydrogen", HydroUnit.MAKEUP, HydroUnit.WASH_WATER, HydroUnit.HP_SEPARATOR + " level",
                            HydroUnit.HP_SEPARATOR + " boot", HydroUnit.LP_SEPARATOR + " level")),
            new Unit<HydroResidueRig>("U-400", MESSAGES + "u400", (level, limit) -> HydroResidueRig.racked(level, limit, List.of()), HydroResidueRig::build, HydroResidueRig::status, HydroResidueUnit::simulatorCase,
                    List.of(LoopAbsorber.PURGE, HydroResidueUnit.MAKEUP, HydroResidueUnit.BYPASS + " temperature", HydroResidueUnit.HOT_SEPARATOR + " level",
                            HydroResidueUnit.COLD_SEPARATOR + " level", HydroResidueUnit.SURGE_DRUM + " level")),
            new Unit<HydroCrackerRig>("U-500", MESSAGES + "u500", (level, limit) -> HydroCrackerRig.racked(level, limit, List.of(), List.of()), HydroCrackerRig::build, HydroCrackerRig::status, HydroCrackerUnit::simulatorCase,
                    List.of(HydroCrackerUnit.TREATER_SEPARATOR + " pressure", HydroCrackerUnit.CHARGE_PUMP + " hydrogen", HydroCrackerUnit.OIL_PUMP + " hydrogen", HydroCrackerUnit.MAKEUP,
                            HydroCrackerUnit.TREATER_SEPARATOR + " level", HydroCrackerUnit.FLASH_DRUM + " level")),
            new Unit<SourWaterRig>("U-700", MESSAGES + "u700", SourWaterRig::racked, SourWaterRig::build, SourWaterRig::status, SourWaterUnit::simulatorCase,
                    List.of(SourWaterUnit.DRUM + " level", SourWaterUnit.STORED, SourWaterUnit.CONDENSATE, SourWaterUnit.WASH_DRUM + " level", SourWaterUnit.SOFT_WATER, SourWaterUnit.WASH, SourWaterUnit.STRIPPED)),
            new Unit<HydrogenRig>("U-800", MESSAGES + "u800", HydrogenRig::racked, HydrogenRig::build, HydrogenRig::status, HydrogenUnit::simulatorCase, List.of(HydrogenUnit.RAW, HydrogenUnit.HEADER)),
            new Unit<TreatingRig>("U-600", MESSAGES + "u600", TreatingRig::racked, TreatingRig::build, TreatingRig::status, TreatingUnit::simulatorCase,
                    List.of(TreatingUnit.FLASH_DRUM + " level", TreatingUnit.FLASH_DRUM + " boot", TreatingUnit.SURGE_DRUM + " level", TreatingUnit.WATER_MAKEUP + " strength", TreatingUnit.SOLUTION_MAKEUP,
                            TreatingUnit.LEAN_PUMPS.get(0).lean(), TreatingUnit.LEAN_PUMPS.get(1).lean(), TreatingUnit.LEAN_PUMPS.get(2).lean())));

    /** A unit that stands, with its Control station (null: its place failed, logged). */
    public static final class Built<R extends HydroUnitRig> {
        public final Unit<R> unit;
        public final R rig;
        private final @Nullable UnitStation station;

        Built(Unit<R> unit, R rig, @Nullable UnitStation station) {
            this.unit = unit;
            this.rig = rig;
            this.station = station;
        }

        /** The unit's readings in one line. */
        public String status() {
            return unit.status().apply(rig) + rig.shares();
        }

        /** Whether its Control station is cabled and shows the unit. */
        public boolean cabled() {
            return station != null && station.cabled;
        }

        /** Where its Control station stands; null without one. */
        public @Nullable BlockPos stationAt() {
            return station == null ? null : station.panel.getBlockPos();
        }

        /** What its Control station's page shows by the names its arrangement has for them, each with the key the page saves it under. */
        public Map<String, String> pageKeys() {
            return rig.pageKeys();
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
            return station == null ? rig.plant.chunks() : station.chunks();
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
        IChemE.LOGGER.info("reaction_test_world spawn={} facing=north", spawn.toShortString());
        begin(level, spawn, false, chunks -> {
            flag.chunks = chunks.stream().mapToLong(ChunkPos::toLong).toArray();
            flag.setDirty();
        }, (unit, in) -> { });
    }

    /**
     * The world as its first load makes it: the plot built with the spawn at {@code spawn}, the control room and the units before the player, then every unit's settings ({@link #set}, which has {@code paced} and
     * {@code ended}). {@code held} is told the chunks held for it, after the build and as each unit's settings are in; none after the last.
     */
    public static RefineryWorld begin(ServerLevel level, BlockPos spawn, boolean paced, Consumer<Collection<ChunkPos>> held, BiConsumer<Built<?>, Boolean> ended) {
        level.setDefaultSpawnPos(spawn, 180);
        var world = RefineryWorld.build(level, spawn, UNITS);
        var left = new ArrayList<>(world.units);
        if (left.isEmpty()) world.release();
        held.accept(world.chunks(left));
        set(world.units, paced, (unit, in) -> {
            left.remove(unit);
            if (left.isEmpty()) world.release();
            held.accept(world.chunks(left));
            ended.accept(unit, in);
        });
        return world;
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
