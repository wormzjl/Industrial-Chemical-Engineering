package com.wormzjl.icheme.testworld;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.WorldTopologyLedger.LinePaint;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.ProcessSimulatorBlock;
import com.wormzjl.icheme.world.level.block.entity.ProcessSimulatorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The world type "IChemE column test" (batch 2026-11-16-review-plant-sizing, COLUMN_TEST_WORLD.md; owner, 2026-11-17: a
 * world type of the mod, for players): a superflat creative world ({@code data/icheme/worldgen/world_preset/column_test.json},
 * listed in the Create World screen through the {@code minecraft:normal} preset tag) in which the crude unit test plant
 * ({@link CrudeUnitPlant}) is built at spawn on the world's first load, by the review GameTests' own rig, and started in
 * their order ({@code ColumnOperationReviewWorld.aCrudeColumnRuns}). The plant makes its own steam (fuel-fired shell boilers)
 * and cools its own condenser water (an induced-draft tower loop; {@link CrudeUnitPlant.Utilities}). The simulator beside spawn
 * holds the plant's sizing case, whose steam stays a feed row and whose condenser keeps its water rating.
 *
 * <p>East of the crude unit stands a vacuum unit on two thirds of its residue ({@link VacuumUnitPlant}; batch
 * 2026-12-22-test-world-vacuum-unit), started once the crude unit's start has ended; a second simulator holds its sheet. Its
 * residue, steam and cooling water come from generators, so either unit runs whatever the other does.
 *
 * <p>The start is a small state machine on the server tick that only reads published state (registrations, views, the
 * column's phase) and queues the rig's own engine events (device edits, the charge drive's {@code Configure}, the column's
 * start): it never solves or computes process state.
 */
public final class ColumnTestWorld {
    private ColumnTestWorld() {}

    /**
     * Light silver equipment bodies and neutral gray support steel for the refinery and its control yard: a cool neutral
     * gray between the earlier warm pale ivory (#E4E4DA) and RAL 9006 white aluminium (#A1A1A0), the common silver of
     * plant vessels (owner, 2026-12-11: "a bit more metallic"; the satin finish, {@code ReflectionClass.PAINT}, is every paint's).
     */
    private static final Paint EQUIPMENT_PAINT = new Paint(0xC9CBCA, 0xA6ADAE);
    private static final LinePaint PIPE_PAINT = new LinePaint(0xCED1CF, Paint.BARE);

    /** The preset's key. */
    public static final ResourceKey<WorldPreset> PRESET = ResourceKey.create(Registries.WORLD_PRESET, ResourceLocation.fromNamespaceAndPath(com.wormzjl.icheme.IChemE.MOD_ID, "column_test"));
    /** The saved flag's name on the overworld ({@link Flag}): {@code data/icheme_column_test_world.dat} (documentation/reference/FORMATS.md). */
    public static final String DATA = "icheme_column_test_world";
    /** The flag's format ({@code format} in its tag): fields {@code built}, {@code started}, {@code chunks}. */
    public static final int FORMAT = 1;
    /** Online ticks each start step may wait for its condition before the start stops (5 minutes of play). */
    static final int PATIENCE = 6000;
    /** Blocks between the plant's box and the spawn, north of it. */
    static final int SPAWN_GAP = 4;
    /** Blocks between the crude unit's box and the vacuum unit's, east of it. */
    static final int UNIT_GAP = 8;
    /** The start messages' keys under {@code message.icheme.column_test.}: the crude unit's, and the vacuum unit's own. */
    private static final String CRUDE = "", VACUUM = "vacuum_";

    /** Whether this server found the last start cut short by the world's close: each player who joins is told. */
    private static boolean closed;

    /** The start running in this server, or null. */
    private static @Nullable Start running;

    public static void register(IEventBus bus) {
        bus.addListener(ColumnTestWorld::started);
        bus.addListener(ColumnTestWorld::tick);
        bus.addListener(ColumnTestWorld::login);
        bus.addListener(ColumnTestWorld::stopping);
        ControlYard.register(bus);
    }

    /**
     * Whether {@code generator} is this preset's overworld: a flat generator whose settings encode exactly as the preset's
     * (its layers, its biome, no lakes, no features and an empty structure list). The GameTest world's flat preset carries the
     * villages, a player's Classic Flat too; only a flat world rebuilt by hand from an empty-structure preset to these very
     * layers could match, and {@link #started} builds only in a world at game time 0.
     */
    public static boolean isPreset(MinecraftServer server, ChunkGenerator generator) {
        return isPreset(server, generator, PRESET);
    }

    /** {@link #isPreset(MinecraftServer, ChunkGenerator)} for the preset {@code preset}: each test world of the mod asks for its own. */
    static boolean isPreset(MinecraftServer server, ChunkGenerator generator, ResourceKey<WorldPreset> preset) {
        if (!(generator instanceof FlatLevelSource flat)) return false;
        var own = presetSettings(server, preset);
        if (own == null) return false;
        var ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        Optional<JsonElement> a = FlatLevelGeneratorSettings.CODEC.encodeStart(ops, flat.settings()).result(), b = FlatLevelGeneratorSettings.CODEC.encodeStart(ops, own).result();
        return a.isPresent() && a.equals(b);
    }

    /** The preset's overworld flat settings, or null where the preset is not loaded or its overworld is not flat. */
    public static @Nullable FlatLevelGeneratorSettings presetSettings(MinecraftServer server) {
        return presetSettings(server, PRESET);
    }

    /** {@link #presetSettings(MinecraftServer)} of the preset {@code key}. */
    static @Nullable FlatLevelGeneratorSettings presetSettings(MinecraftServer server, ResourceKey<WorldPreset> key) {
        var preset = server.registryAccess().registry(Registries.WORLD_PRESET).flatMap(r -> r.getOptional(key)).orElse(null);
        if (preset == null) return null;
        var stem = preset.overworld().orElse(null);
        return stem != null && stem.generator() instanceof FlatLevelSource f ? f.settings() : null;
    }

    static Flag flag(ServerLevel overworld) {
        return overworld.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Flag::new, Flag::load, null), DATA);
    }

    /** On a fresh world of this preset: the world set up, the plant built at spawn and its start begun. */
    private static void started(ServerStartedEvent event) {
        var server = event.getServer();
        var level = server.overworld();
        if (!isPreset(server, level.getChunkSource().getGenerator())) return;
        var flag = flag(level);
        if (flag.chunks.length > 0) {
            // The world closed during the start: the rig's state was in memory, so the start does not resume.
            IChemE.LOGGER.info("column_test_world step=start not finished before the world closed; finish it by hand (heaters, charge drive, column)");
            closed = true;
            ForcedChunks.unowned(level, flag.chunks);
            flag.chunks = new long[0];
            flag.setDirty();
        }
        if (flag.built) return;
        if (level.getGameTime() != 0) {
            IChemE.LOGGER.info("column_test_world skipped: a superflat world like the preset's that has run before (game time {}) is not built in", level.getGameTime());
            return;
        }
        setUp(server, level);
        flag.built = true;
        flag.setDirty();
        CrudeUnitPlant.Rig rig;
        try {
            rig = build(level, level.getSharedSpawnPos());
        } catch (RuntimeException e) {
            IChemE.LOGGER.error("column_test_world build failed", e);
            return;
        }
        var chunks = new java.util.LinkedHashSet<>(rig.plant.chunks());
        flag.chunks = chunks.stream().mapToLong(ChunkPos::toLong).toArray();
        flag.setDirty();
        spawn(level, rig);
        // The control yard (brief 21), after the plant, beside its spawn; its fault leaves the plant standing.
        ControlYard.build(level, rig, spawnPosition(rig.plant), spawnPosition(rig.plant).offset(2, 0, 2));
        CrudeUnitPlant.Rig vacuum = null;
        try {
            vacuum = buildVacuum(level, rig);
            chunks.addAll(vacuum.plant.chunks());
            flag.chunks = chunks.stream().mapToLong(ChunkPos::toLong).toArray();
            flag.setDirty();
        } catch (RuntimeException e) {
            // Its fault leaves the crude unit standing, and its start going.
            IChemE.LOGGER.error("column_test_world vacuum unit build failed", e);
        }
        var second = vacuum;
        start(rig, second, false, (unit, ok) -> {
            unit.plant.release();
            flag.chunks = unit == rig && second != null ? second.plant.chunks().stream().mapToLong(ChunkPos::toLong).toArray() : new long[0];
            if (unit == rig) flag.started = ok;
            flag.setDirty();
        });
    }

    /**
     * The starts of the crude unit and then, once it has ended either way, of the vacuum unit (null: none), one after the other:
     * each unit's first solves have the workers to themselves. {@code ended} is told each unit's end and whether it came up.
     */
    public static void start(CrudeUnitPlant.Rig crude, @Nullable CrudeUnitPlant.Rig vacuum, boolean paced, java.util.function.BiConsumer<CrudeUnitPlant.Rig, Boolean> ended) {
        begin(new Start(crude, CRUDE, ok -> {
            ended.accept(crude, ok);
            if (vacuum != null) begin(new Start(vacuum, VACUUM, done -> ended.accept(vacuum, done), paced));
        }, paced));
    }

    /** Creative, no daylight, weather or mob cycle, clear weather at noon, players spawned on the spot. */
    static void setUp(MinecraftServer server, ServerLevel level) {
        server.setDefaultGameType(GameType.CREATIVE);
        var rules = level.getGameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        rules.getRule(GameRules.RULE_SPAWN_RADIUS).set(0, server);
        level.setWeatherParameters(12000, 0, false, false);
        level.setDayTime(6000);
    }

    /**
     * The review plant built by the rig's code ({@link CrudeUnitPlant#review}, {@link CrudeUnitPlant#rig(ServerLevel,
     * BlockPos, CrudeUnitPlant.Options)}, {@link CrudeUnitPlant.Rig#build}) with its column's origin on the
     * ground at {@code at}'s x and z; its chunks are held loaded by the build (the rig's {@code hold}) until the start ends.
     * The sizing case is stored in a process simulator in front of the plant.
     */
    public static CrudeUnitPlant.Rig build(ServerLevel level, BlockPos at) {
        var sized = SizingCache.plant(MaterialRuntime.active());
        var rig = build(level, at, CrudeUnitPlant.review(sized));
        try {
            placeSimulator(level, spawnPosition(rig.plant).offset(2, 0, 2), sized.simulatorCase());
        } catch (RuntimeException failure) {
            rig.plant.release();
            throw failure;
        }
        return rig;
    }

    /**
     * The vacuum unit ({@link VacuumUnitPlant}) east of {@code crude}, its box's north edge in line with the crude unit's; its
     * chunks held as {@link #build}'s. Its sheet is stored in a second process simulator beside the first.
     */
    public static CrudeUnitPlant.Rig buildVacuum(ServerLevel level, CrudeUnitPlant.Rig crude) {
        var sized = SizingCache.vacuum(MaterialRuntime.active());
        var options = VacuumUnitPlant.options(sized);
        var below = options.layout().below();
        var rig = build(level, new BlockPos(crude.plant.high.getX() + UNIT_GAP - below.getX(), crude.plant.base.getY(), crude.plant.low.getZ() - below.getZ()), options);
        try {
            placeSimulator(level, spawnPosition(crude.plant).offset(4, 0, 2), sized.simulatorCase());
        } catch (RuntimeException failure) {
            rig.plant.release();
            throw failure;
        }
        return rig;
    }

    /** The plant on explicit rig options, for review tools. */
    public static CrudeUnitPlant.Rig build(ServerLevel level, BlockPos at, CrudeUnitPlant.Options options) {
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
        var base = new BlockPos(at.getX(), ground, at.getZ());
        var rig = CrudeUnitPlant.rig(level, base, options);
        rig.build();
        IChemE.LOGGER.info("column_test_world built origin={} devices={} structures={} box={}..{}", base.toShortString(), rig.plant.devices.size(), rig.plant.structures.size(),
                rig.plant.low.toShortString(), rig.plant.high.toShortString());
        return rig;
    }

    /** Builder with the equipment and pipe finishes shared by the refinery and its control yard. */
    public static PlantBuilder refineryBuilder(ServerLevel level, BlockPos base, BlockPos below, BlockPos above) {
        return new PlantBuilder(level, base, below, above, EQUIPMENT_PAINT, PIPE_PAINT);
    }

    /** A process simulator at {@code at} on clear ground, its screen to the north, holding the sheet {@code caseBody}. */
    static void placeSimulator(ServerLevel level, BlockPos at, byte[] caseBody) {
        if (!level.getBlockState(at).isAir() || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP))
            throw new IllegalStateException("No clear ground for the process simulator at " + at.toShortString());
        var state = ModBlocks.PROCESS_SIMULATOR.get().defaultBlockState().setValue(ProcessSimulatorBlock.FACING, Direction.NORTH);
        if (!level.setBlock(at, state, Block.UPDATE_ALL) || !(level.getBlockEntity(at) instanceof ProcessSimulatorBlockEntity simulator))
            throw new IllegalStateException("The process simulator could not be placed at " + at.toShortString());
        simulator.store().load(caseBody, List.of());
        simulator.setChanged();
    }

    /** The world spawn of the plant {@code plant}: north of its box at the column's x. */
    public static BlockPos spawnPosition(PlantBuilder plant) {
        return new BlockPos(plant.base.getX(), plant.base.getY(), plant.low.getZ() - SPAWN_GAP);
    }

    /** The world spawn north of the plant's box, outside it, at the column's x, facing south at the column. */
    static void spawn(ServerLevel level, CrudeUnitPlant.Rig rig) {
        var at = spawnPosition(rig.plant);
        level.setDefaultSpawnPos(at, 0);
        IChemE.LOGGER.info("column_test_world spawn={} facing=south", at.toShortString());
    }

    /** {@code start} driven by the server tick from the next tick on (the preset's own path; its GameTest's too). */
    public static void begin(Start start) {
        running = start;
    }

    private static void tick(ServerTickEvent.Post event) {
        var start = running;
        // A start's end may begin the next one.
        if (start != null && start.step() && running == start) running = null;
    }

    /** Every player joins a column test world in creative. */
    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (closed && event.getEntity() instanceof ServerPlayer p) p.sendSystemMessage(Component.translatable("message.icheme.column_test.closed"));
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var server = player.getServer();
        if (server == null) return;
        var flag = server.overworld().getDataStorage().get(new SavedData.Factory<>(Flag::new, Flag::load, null), DATA);
        if (flag != null && flag.built && player.gameMode.getGameModeForPlayer() != GameType.CREATIVE) player.setGameMode(GameType.CREATIVE);
    }

    private static void stopping(ServerStoppingEvent event) {
        running = null;
        closed = false;
    }

    /**
     * The rig's start in its GameTest's order ({@code ColumnOperationReviewWorld.aCrudeColumnRuns}), one step a tick at most:
     * the valves installed; 20 ticks; every nozzle joined; the column's multistructure checked complete ({@link
     * CrudeUnitPlant.Rig#complete}, before anything is started: owner, 2026-12-01); with the plant's own utilities (the
     * world's plant, {@link CrudeUnitPlant.Options#utilities}; batch 2026-12-10-test-world-utilities) the UTILITIES step: the
     * boilers' drums set to 5.2 bar (their steam leaving at 5 bar), the motors' power cables laid, the tower's basin at 0.9 of
     * its level and the circulation pump started in flow regulation, then the condenser's water at half its design flow and
     * every drum at its outlet pressure, its set less the outlet's loss, with no trip ({@link CrudeUnitPlant.Rig#utilitiesReady}; its patience counts from the last tick a drum, the
     * basin or the loop's flow rose; the column takes no feed without both, COOLING_SHORT and rule A); the motors' power cables laid
     * ({@link CrudeUnitPlant.Rig#motorsWired}); the reflux and pumparound motors linked to their pumps and set to regulate
     * head ({@link CrudeUnitPlant.Rig#prepareColumnDrives}); the charge pump's train compiled and the charge and wash
     * pumps' targets set ({@link CrudeUnitPlant.Rig#holdCharge}); the heaters at their design set points ({@link CrudeUnitPlant.Rig#light}: a
     * built fired heater fires at 300 °C until then, owner 2026-11-25), the plant validated complete and the column started
     * ({@link CrudeUnitPlant.Rig#start}), then the charge drive started and the crude opened ({@link CrudeUnitPlant.Rig#openCrude}):
     * the column's inlet is never closed (owner, 2026-11-26), so the line behind the desalter runs to the tower from the
     * crude's first tick, not to a dead end. The desalter's own valves hold its pressure and its interface (batch
     * 2026-11-24-test-world-desalter, D1, D4: the rig sets nothing): its pressure valve keeps its outlet shut until it stands at
     * its set. Then the heaters' fuel and power; the desalter full, holding no gas under a taut wall ({@link
     * CrudeUnitPlant.Rig#filled}); the charge line hot (or the rig's {@code HOT_TICKS}); the column past its first solve, the
     * desalter full and warm ({@link CrudeUnitPlant.Rig#cold}: within 10 K of the startup heater's set outlet, owner
     * 2026-11-26) and the column's feed carrying the charge ({@link CrudeUnitPlant.Rig#fed}). A step whose condition does
     * not hold within {@link #PATIENCE} ticks logs {@code column_test_world step=<name> not reached} (with the cold desalter
     * named where it is the cause) and ends the start. The
     * FILL step counts them from the last tick its gas fell to a new low ({@link CrudeUnitPlant.Rig#fillAdvanced}): the fill
     * takes about 4 300 ticks in the paced review (run 34), and in a game the ticks do not wait for the solves.
     */
    public static final class Start {
        public enum Step { VALVES, SETTLE, CHECK, UTILITIES, DRIVE, FUEL, FILL, WARM, FED, DONE, STOPPED }

        final CrudeUnitPlant.Rig rig;
        private final String unit;
        private final Consumer<Boolean> end;
        private final boolean paced;
        private Step step = Step.VALVES;
        private int waited;
        private final String[] failure = {null};

        /** {@code end} is told, once, whether the column started, passed its first solve and took the charge. */
        public Start(CrudeUnitPlant.Rig rig, Consumer<Boolean> end) {
            this(rig, end, false);
        }

        /**
         * {@code paced}: each tick first waits for the solves running on workers ({@link CrudeUnitPlant.Rig#paced}),
         * as the rig's GameTest does: a GameTest server ticks far ahead of the solves. A game runs at 20 ticks a second: unpaced.
         */
        public Start(CrudeUnitPlant.Rig rig, Consumer<Boolean> end, boolean paced) {
            this(rig, CRUDE, end, paced);
        }

        /** {@code unit}: the prefix of its messages' keys ({@link #CRUDE}, {@link #VACUUM}). */
        private Start(CrudeUnitPlant.Rig rig, String unit, Consumer<Boolean> end, boolean paced) {
            this.rig = rig;
            this.unit = unit;
            this.end = end;
            this.paced = paced;
            IChemE.LOGGER.info("column_test_world step=valves waiting");
        }

        public Step state() {
            return step;
        }

        /** One tick of the start; returns whether it has ended (done or stopped). */
        boolean step() {
            if (step == Step.DONE || step == Step.STOPPED) return true;
            if (paced) rig.paced();
            try {
                switch (step) {
                    case VALVES -> {
                        if (rig.plant.valvesInstalled()) next(Step.SETTLE);
                    }
                    case SETTLE -> {
                        if (waited >= 20) {
                            var unjoined = rig.plant.unjoined();
                            if (unjoined != null) failure[0] = "unjoined nozzles: " + unjoined;
                            else next(Step.CHECK);
                        }
                    }
                    case CHECK -> {
                        // The column's multistructure checked before anything is started (owner, 2026-12-01): a start that
                        // stops later leaves it checked. Asked again every 20 ticks while a part is not yet in place.
                        if (waited % 20 == 1 && rig.complete()) next(Step.UTILITIES);
                    }
                    case UTILITIES -> {
                        // The plant's own steam and condenser water before the column (batch 2026-12-10-test-world-utilities):
                        // the motors wired, the basin at its level and the circulation pump started, then the loop's flow and
                        // every drum at its outlet pressure. Its patience counts from the last tick a drum's level or
                        // pressure, the basin's level or the loop's flow rose. Always ready without utilities.
                        if (rig.utilitiesReady()) next(Step.DRIVE);
                        else if (rig.utilityAdvanced()) waited = 0;
                    }
                    case DRIVE -> {
                        if (rig.motorsWired() && rig.chargeDriven() && rig.prepareColumnDrives()) {
                            rig.holdCharge(failure);
                            if (failure[0] == null) rig.light(failure);
                            // The column before the crude: its feed line stands open to the tower from the first tick.
                            if (failure[0] == null) rig.start(failure);
                            if (failure[0] == null && rig.chargeEnd != null) rig.openCrude();
                            if (failure[0] == null) next(Step.FUEL);
                        }
                    }
                    case FUEL -> {
                        if (rig.fueled()) next(Step.FILL);
                    }
                    case FILL -> {
                        if (rig.filled()) next(Step.WARM);
                        else if (rig.fillAdvanced()) waited = 0;
                    }
                    case WARM -> {
                        if (rig.warmed()) next(Step.FED);
                    }
                    case FED -> {
                        if (rig.past() && rig.fed() && rig.filled() && rig.cold() == null) {
                            IChemE.LOGGER.info("column_test_world done t={} column={}", rig.plant.world.onlineTick(), rig.plant.column.origin().toShortString());
                            tell(Component.translatable("message.icheme.column_test." + unit + "started"));
                            finish(Step.DONE);
                            return true;
                        }
                    }
                    default -> {
                    }
                }
            } catch (RuntimeException e) {
                failure[0] = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
            if (failure[0] != null) {
                IChemE.LOGGER.info("column_test_world step={} failed: {}", name(step), failure[0]);
                tell(Component.translatable("message.icheme.column_test." + unit + "stopped", name(step)));
                finish(Step.STOPPED);
                return true;
            }
            if (++waited > PATIENCE) {
                var cold = step == Step.FED ? rig.cold() : step == Step.CHECK ? "not complete: " + rig.plant.faults() : step == Step.UTILITIES ? rig.utilitiesShort() : null;
                if (step == Step.UTILITIES) rig.utilityLines(rig.plant.world.onlineTick());
                if (cold != null) IChemE.LOGGER.info("column_test_world step={} not reached: {}", name(step), cold);
                else IChemE.LOGGER.info("column_test_world step={} not reached", name(step));
                tell(Component.translatable("message.icheme.column_test." + unit + "stopped", name(step)));
                finish(Step.STOPPED);
                return true;
            }
            return false;
        }

        /** {@code text} to every player online, as the mod's other system messages. */
        private void tell(Component text) {
            for (var player : rig.plant.level.getServer().getPlayerList().getPlayers()) player.sendSystemMessage(text);
        }

        private void next(Step to) {
            IChemE.LOGGER.info("column_test_world step={} reached t={} ticks={}", name(step), rig.plant.world.onlineTick(), waited);
            step = to;
            waited = 0;
        }

        private void finish(Step to) {
            step = to;
            end.accept(to == Step.DONE);
        }

        private static String name(Step step) {
            return step.name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * The column test world's flag on the overworld, a saved format of the mod ({@link #DATA}, documentation/reference/FORMATS.md;
     * facts: the build happened once and is never repeated): whether the plant was built (never
     * again), whether its start ended with the column past its first solve and its feed carrying the charge ({@link
     * Start}), and the chunks the build holds loaded until the
     * start ends (released at the next server start if the world closed before).
     */
    static final class Flag extends SavedData {
        boolean built, started;
        long[] chunks = new long[0];

        static Flag load(CompoundTag tag, HolderLookup.Provider registries) {
            var flag = new Flag();
            int format = tag.getInt("format");
            if (format > FORMAT) {
                // A newer flag: the plant stands, so it is never built again; nothing else is read.
                IChemE.LOGGER.info("column_test_world flag format={} newer than {}: read as built", format, FORMAT);
                flag.built = true;
                return flag;
            }
            flag.built = tag.getBoolean("built");
            flag.started = tag.getBoolean("started");
            flag.chunks = tag.getLongArray("chunks");
            return flag;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putInt("format", FORMAT);
            tag.putBoolean("built", built);
            tag.putBoolean("started", started);
            tag.putLongArray("chunks", chunks);
            return tag;
        }
    }
}
