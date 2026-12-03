package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.Predicate;

/**
 * The column test world's control yard (batch 2026-12-01-control-system, brief 21): a monitoring Control station with a display
 * wall of 7 by 4 panels for the crude unit, and eight control examples in a row with the wall, four west and four east, each on
 * its own pad with an oak sign, its own Control station and its own wall of 4 by 2 panels, each its own island and its own data
 * network. Built once, after the plant, in a fresh world of the preset only ({@link ColumnTestWorld}); a world whose flag says
 * built gets none.
 *
 * <p>Plan view, north up. The plant stands south of the spawn (the spawn faces it), so the yard stands north of the spawn:
 * <pre>
 *   [8][3][2][1]  WWWWWWW  [4][5][6][7]   pads 9 by 12 blocks, 3 apart; each pad's wall at its north edge, screen south
 *                    o      the operator's cell, facing south
 *                    C      the Control station, its front to the north
 *                    S      the spawn
 *   ----------------------- the plant's north edge (S + 4)
 * </pre>
 * A yard that meets the plant's box, the simulator or ground that is not clear moves north as a whole ({@link #place}).
 *
 * <p>The blocks are placed in one pass; what waits on the engine (a committed valve, a bound data socket, a fitted sensor, the
 * plant's start) runs as the yard's jobs, one step each a server tick ({@link Job}). Nothing here computes process state: a job
 * writes the facts and queues the edits a player's screens would. A job's fault is logged and drops that job alone; the plant
 * stands. A world closed before the jobs end does not resume them (logged).
 */
public final class ControlYard {
    private ControlYard() {}

    /** A sign line's width in the game's font, px (a sign's {@code MAX_TEXT_LINE_WIDTH}), and the most characters a line holds. */
    public static final int SIGN_WIDTH = 90, SIGN_CHARACTERS = 15;
    /** The pad's size, blocks west to east and north to south, and the gap between pads and beside the main wall. */
    public static final int PAD_WIDTH = 9, PAD_DEPTH = 12, GAP = 3;
    /** The main wall's size in panels, and the pads' walls'. */
    public static final int WALL_COLUMNS = 7, WALL_ROWS = 4, PAD_WALL_COLUMNS = 4, PAD_WALL_ROWS = 2;
    /** Blocks north of the spawn: the Control station, its operator's cell, the main wall and the pads' south edges. */
    public static final int STATION = 6, OPERATOR = 7, WALL = 8;
    /** The yard's height over the ground that the place rule keeps clear. */
    public static final int HEIGHT = 12;
    /** The most blocks the place rule moves the yard north. */
    public static final int MOST_SHIFT = 128;

    /**
     * The eight examples (owner, 2026-12-03: "name them first"), each with its sign's lines: the name's (one or two), then what
     * to try. {@code east}: east of the main wall; {@code slot}: 0 next to the wall, outward.
     */
    public enum Example {
        LEVEL_HOLD(1, "Level hold", List.of("Level hold"), List.of("Change the", "feed valve:", "level holds"), false, 0),
        PRESSURE_HOLD(2, "Pressure hold", List.of("Pressure hold"), List.of("Change the", "feed valve:", "2 bar holds"), false, 1),
        HIGH_LEVEL_CUTOFF(3, "High-level cutoff", List.of("High-level cutoff"), List.of("Fills, then", "shuts. Press", "Reset in box"), false, 2),
        RATIO(4, "Ratio", List.of("Ratio"), List.of("Change valve", "A: B follows", "at 0.25"), true, 0),
        CASCADE(5, "Cascade", List.of("Cascade"), List.of("Change the", "hot valve:", "cold follows"), true, 1),
        OVERRIDE(6, "Override", List.of("Override"), List.of("Wait: a low", "tank wins", "over heat"), true, 2),
        FILTER_CHANGEOVER(7, "Filter changeover", List.of("Filter", "changeover"), List.of("Close hand", "valve: swaps"), true, 3),
        FILL_AND_DRAIN(8, "Fill and drain cycle", List.of("Fill and drain", "cycle"), List.of("Watch the", "trend"), false, 3);

        public final int number;
        /** The wall's title and the log's name. */
        public final String title;
        public final List<String> name, hints;
        public final boolean east;
        public final int slot;

        Example(int number, String title, List<String> name, List<String> hints, boolean east, int slot) {
            this.number = number;
            this.title = title;
            this.name = name;
            this.hints = hints;
            this.east = east;
            this.slot = slot;
        }

        /** The sign's four lines (or fewer): the name's, then the hints. */
        public List<String> sign() {
            var out = new ArrayList<>(name);
            out.addAll(hints);
            return List.copyOf(out);
        }
    }

    /** A box of blocks, both corners in it. */
    public record Box(int x0, int y0, int z0, int x1, int y1, int z1) {
        public Box {
            if (x1 < x0 || y1 < y0 || z1 < z0) throw new IllegalArgumentException("An empty box");
        }

        public static Box of(BlockPos a, BlockPos b) {
            return new Box(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()), Math.max(a.getX(), b.getX()),
                    Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        }

        public boolean intersects(Box o) {
            return x0 <= o.x1 && o.x0 <= x1 && y0 <= o.y1 && o.y0 <= y1 && z0 <= o.z1 && o.z0 <= z1;
        }

        public boolean contains(BlockPos p) {
            return p.getX() >= x0 && p.getX() <= x1 && p.getY() >= y0 && p.getY() <= y1 && p.getZ() >= z0 && p.getZ() <= z1;
        }

        /** This box {@code n} blocks larger on every side. */
        public Box grown(int n) {
            return new Box(x0 - n, y0 - n, z0 - n, x1 + n, y1 + n, z1 + n);
        }

        public BlockPos low() {
            return new BlockPos(x0, y0, z0);
        }

        public BlockPos high() {
            return new BlockPos(x1, y1, z1);
        }
    }

    /**
     * An example's pad on the ground, its local cells {@code (lx, lz)}: {@code lx} 0 to 8 west to east, {@code lz} 0 to 11 north
     * to south; its front (the sign, the Control station) at its south edge, toward the plant; its wall at its north edge.
     */
    public record Pad(Example example, Box box) {
        /** The ground cell {@code dy} up at local {@code (lx, lz)}. */
        public BlockPos at(int lx, int dy, int lz) {
            return new BlockPos(box.x0() + lx, box.y0() + dy, box.z0() + lz);
        }

        /** The sign's cell: the pad's south-west corner. */
        public BlockPos sign() {
            return at(0, 0, PAD_DEPTH - 1);
        }

        /** The Control station's lower cell, its front to the south (its operator on the pad's front row). */
        public BlockPos station() {
            return at(1, 0, PAD_DEPTH - 2);
        }

        /** The wall's origin panel (its lower-left, seen from the south): {@code PAD_WALL_COLUMNS} panels east from it. */
        public BlockPos wall() {
            return at(2, 0, 0);
        }
    }

    /**
     * Where the yard stands: {@code shift} blocks north of its own place beside {@code spawn}; the Control station's lower cell,
     * the main wall's origin panel (lower-left seen from the south), the pads in the examples' order, and the box the place rule
     * keeps clear.
     */
    public record Layout(BlockPos spawn, int shift, BlockPos station, BlockPos operator, BlockPos wall, List<Pad> pads, Box yard) {
        public Pad pad(Example example) {
            return pads.get(example.ordinal());
        }

        /** The chunks the yard spans. */
        public List<ChunkPos> chunks() {
            var out = new ArrayList<ChunkPos>();
            for (int x = yard.x0() >> 4; x <= yard.x1() >> 4; x++) for (int z = yard.z0() >> 4; z <= yard.z1() >> 4; z++) out.add(new ChunkPos(x, z));
            return out;
        }
    }

    /** The yard {@code shift} blocks north of its place beside {@code spawn} (on the ground at the spawn's height). */
    public static Layout at(BlockPos spawn, int shift) {
        int sx = spawn.getX(), y = spawn.getY(), sz = spawn.getZ() - shift;
        var station = new BlockPos(sx, y, sz - STATION);
        var operator = new BlockPos(sx, y, sz - OPERATOR);
        int wallZ = sz - WALL;
        var wall = new BlockPos(sx - WALL_COLUMNS / 2, y, wallZ);
        var pads = new ArrayList<Pad>();
        int west = wall.getX() - 1 - GAP, east = wall.getX() + WALL_COLUMNS + GAP;
        for (var e : Example.values()) {
            int x0 = e.east ? east + e.slot * (PAD_WIDTH + GAP) : west - PAD_WIDTH + 1 - e.slot * (PAD_WIDTH + GAP);
            pads.add(new Pad(e, new Box(x0, y, wallZ - PAD_DEPTH + 1, x0 + PAD_WIDTH - 1, y + HEIGHT, wallZ)));
        }
        int x0 = pads.stream().mapToInt(p -> p.box().x0()).min().orElseThrow(), x1 = pads.stream().mapToInt(p -> p.box().x1()).max().orElseThrow();
        var yard = new Box(x0, y, wallZ - PAD_DEPTH + 1, x1, y + HEIGHT, station.getZ());
        return new Layout(spawn, shift, station, operator, wall, List.copyOf(pads), yard);
    }

    /**
     * The place rule: the yard beside {@code spawn}, moved north as a whole, a block at a time, until {@code blocked} refuses
     * neither its box nor anything round it (the plant's box, the simulator, ground that is not clear).
     *
     * @throws IllegalStateException where no place within {@link #MOST_SHIFT} blocks is free
     */
    public static Layout place(BlockPos spawn, Predicate<Box> blocked) {
        for (int shift = 0; shift <= MOST_SHIFT; shift++) {
            var layout = at(spawn, shift);
            if (!blocked.test(layout.yard())) return layout;
        }
        throw new IllegalStateException("No free place for the control yard within " + MOST_SHIFT + " blocks north of " + spawn.toShortString());
    }

    /** The place rule's refusal: the yard's box, a block larger, meets {@code plant} or holds {@code simulator}. */
    public static Predicate<Box> meets(Box plant, BlockPos simulator) {
        return yard -> yard.grown(1).intersects(plant) || yard.grown(1).contains(simulator);
    }

    // ---- the sign's font ---------------------------------------------------------------------------------------------

    /**
     * {@code line}'s width in the game's default font, px: each character's advance (its glyph and the 1 px after it), as the
     * font's ASCII sheet draws them: 2 for {@code ! , . : ; i | '}, 3 for {@code ` l}, 4 for a space and {@code " ( ) * I [ ] t
     * { }}, 5 for {@code < > f k}, 7 for {@code @ ~}, 6 for every other letter, digit and sign.
     */
    public static int signWidth(String line) {
        int w = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            w += switch (c) {
                case '!', ',', '.', ':', ';', 'i', '|', '\'' -> 2;
                case '`', 'l' -> 3;
                case ' ', '"', '(', ')', '*', 'I', '[', ']', 't', '{', '}' -> 4;
                case '<', '>', 'f', 'k' -> 5;
                case '@', '~' -> 7;
                default -> 6;
            };
        }
        return w;
    }

    // ---- the build ---------------------------------------------------------------------------------------------------

    /** A part of the yard that waits on the engine: one step a server tick; true once done. A fault throws. */
    interface Job {
        String name();

        boolean step();
    }

    /** The yard's jobs running in this server, or null. */
    private static @Nullable List<Job> running;

    public static void register(IEventBus bus) {
        bus.addListener(ControlYard::tick);
        bus.addListener(ControlYard::stopping);
    }

    /**
     * The yard beside the plant {@code rig} built, its spawn at {@code spawn} and the simulator at {@code simulator}: placed by
     * the place rule, its chunks held with the plant's in {@code flag} (released with them at the start's end), its blocks
     * placed and its jobs begun. A fault is logged; the plant stands and starts.
     */
    static void build(ServerLevel level, CrudeUnitPlant.Rig rig, ColumnTestWorld.Flag flag, BlockPos spawn, BlockPos simulator) {
        build(level, rig, spawn, simulator, chunks -> hold(level, flag, chunks), () -> flag.chunks.length == 0);
    }

    /**
     * The yard for a GameTest: as the world builds it, its chunks held by the yard itself until its jobs end; {@code startEnded}
     * is true once the plant's start has ended. The layout, or null where the build failed (logged).
     */
    public static @Nullable Layout build(ServerLevel level, CrudeUnitPlant.Rig rig, BlockPos spawn, BlockPos simulator, BooleanSupplier startEnded) {
        return build(level, rig, spawn, simulator, chunks -> keep(level, chunks), startEnded);
    }

    private static @Nullable Layout build(ServerLevel level, CrudeUnitPlant.Rig rig, BlockPos spawn, BlockPos simulator, Consumer<List<ChunkPos>> holder,
                                          BooleanSupplier startEnded) {
        try {
            var plantBox = Box.of(rig.plant.low, rig.plant.high);
            var meets = meets(plantBox, simulator);
            var layout = place(spawn, yard -> meets.test(yard) || !CrudeUnitPlant.clear(level, yard.low(), new BlockPos(yard.x1(), yard.y0(), yard.z1()), yard.y0()));
            holder.accept(layout.chunks());
            var jobs = new ArrayList<Job>();
            for (var pad : layout.pads()) {
                floor(level, pad.box());
                sign(level, pad.sign(), pad.example().sign());
            }
            part(jobs, "monitoring station", () -> YardStation.build(rig, layout, startEnded));
            IChemE.LOGGER.info("control_yard built shift={} station={} wall={} box={}..{} jobs={}", layout.shift(), layout.station().toShortString(),
                    layout.wall().toShortString(), layout.yard().low().toShortString(), layout.yard().high().toShortString(), jobs.size());
            if (!jobs.isEmpty()) running = jobs;
            return layout;
        } catch (RuntimeException failure) {
            IChemE.LOGGER.error("control_yard build failed; the plant stands", failure);
            return null;
        }
    }

    /** Whether the yard's jobs still run in this server. */
    public static boolean busy() {
        return running != null;
    }

    /** One part of the yard built and its job added to {@code jobs}; its fault is logged and leaves the other parts standing. */
    private static void part(List<Job> jobs, String name, Supplier<? extends Job> build) {
        try {
            jobs.add(build.get());
        } catch (RuntimeException failure) {
            IChemE.LOGGER.error("control_yard part={} failed; the rest of the yard goes on", name, failure);
        }
    }

    /** {@code chunks} held loaded with the plant's: added to the flag's kept chunks, which the start's end releases. */
    private static void hold(ServerLevel level, ColumnTestWorld.Flag flag, List<ChunkPos> chunks) {
        var kept = new LinkedHashSet<Long>();
        for (long c : flag.chunks) kept.add(c);
        for (var chunk : chunks) {
            level.setChunkForced(chunk.x, chunk.z, true);
            level.getChunk(chunk.x, chunk.z);
            kept.add(chunk.toLong());
        }
        flag.chunks = kept.stream().mapToLong(Long::longValue).toArray();
        flag.setDirty();
    }

    /** The pad's ground: its top block smooth stone, so the pad reads from the plant's side. */
    private static void floor(ServerLevel level, Box box) {
        for (int x = box.x0(); x <= box.x1(); x++)
            for (int z = box.z0(); z <= box.z1(); z++) level.setBlock(new BlockPos(x, box.y0() - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** An oak sign on its post at {@code at}, its text to the south (toward the plant), waxed so a click does not edit it. */
    static void sign(ServerLevel level, BlockPos at, List<String> lines) {
        level.setBlock(at, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 0), Block.UPDATE_ALL);
        if (!(level.getBlockEntity(at) instanceof SignBlockEntity sign)) throw new IllegalStateException("No sign at " + at.toShortString());
        var text = new SignText();
        for (int i = 0; i < lines.size(); i++) text = text.setMessage(i, Component.literal(lines.get(i)));
        sign.setText(text, true);
        sign.setWaxed(true);
    }

    /** The level whose chunks the jobs hold loaded after the start's end, and those chunks; released when the jobs end or the world closes. */
    private static @Nullable ServerLevel keptLevel;
    private static final Set<Long> kept = new LinkedHashSet<>();

    /** {@code chunks} of {@code level} held loaded until the yard's jobs end: a job that fits, places or reads after the start's end. */
    static void keep(ServerLevel level, Collection<ChunkPos> chunks) {
        keptLevel = level;
        for (var chunk : chunks)
            if (kept.add(chunk.toLong())) {
                level.setChunkForced(chunk.x, chunk.z, true);
                level.getChunk(chunk.x, chunk.z);
            }
    }

    private static void letGo() {
        var level = keptLevel;
        if (level != null) for (long c : kept) level.setChunkForced(ChunkPos.getX(c), ChunkPos.getZ(c), false);
        kept.clear();
        keptLevel = null;
    }

    private static void tick(ServerTickEvent.Post event) {
        var jobs = running;
        if (jobs == null) return;
        jobs.removeIf(job -> {
            try {
                return job.step();
            } catch (RuntimeException failure) {
                IChemE.LOGGER.error("control_yard job={} stopped; the rest of the yard goes on", job.name(), failure);
                return true;
            }
        });
        if (jobs.isEmpty()) {
            running = null;
            letGo();
            IChemE.LOGGER.info("control_yard done");
        }
    }

    private static void stopping(ServerStoppingEvent event) {
        var jobs = running;
        if (jobs != null && !jobs.isEmpty())
            IChemE.LOGGER.info("control_yard not finished before the world closed ({}); finish by hand", String.join(", ", jobs.stream().map(Job::name).toList()));
        running = null;
        letGo();
    }

    static String fmt(double v) {
        return String.format(Locale.ROOT, "%.3g", v);
    }
}
