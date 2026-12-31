package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.testworld.HydroUnit;
import com.wormzjl.icheme.testworld.ReactionTestWorld;
import com.wormzjl.icheme.testworld.ReactionTestWorld.Built;
import com.wormzjl.icheme.testworld.RefineryWorld;
import com.wormzjl.icheme.testworld.SourWaterRig;
import com.wormzjl.icheme.testworld.SourWaterUnit;
import com.wormzjl.icheme.testworld.TreatingRig;
import com.wormzjl.icheme.testworld.UnitPages;
import com.wormzjl.icheme.world.inventory.ControlPanelMenu;
import com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/**
 * The reaction test world's own path ({@link ReactionTestWorld#begin}) with all its units as a
 * world to look at (batch 2026-12-23-test-world-hydroprocessing, P7), as {@link ColumnOperationReviewWorld}'s pair is the column
 * test world's: {@code runReviewWorldServer -PreviewBatch=<batch>}. Not a gate.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ReactionReviewWorld {
    private ReactionReviewWorld() {}

    /** Ticks the units may take to stand and their stations to cable: the sockets bind and the queued fittings commit within a few seconds. */
    private static final int BUILD_PATIENCE = 2400;
    /**
     * Online ticks the fitted units are watched over with nothing set, and the last of them, in which no network may solve: a plant
     * that stands idle rests. The ticks before are for settling, whose solves depend on how soon the stations were cabled.
     */
    private static final int WATCHED = 2400, IDLE = 1200;
    /** Online ticks between two reports, and those a unit may take to its marks: twice the 5 minutes of play it is to take. */
    private static final int REPORT = 600, COMES_UP = 12000;
    /** The most saves of the world a run keeps for its first error lines. */
    private static final int ERROR_SAVES = 4;
    /** How far what reaches U-700's drum may lie from what the units let down to it, as a share of it. */
    private static final double SOUR_BAND = .1;

    /**
     * The world's first load up to the settings: every unit built, fitted and its Control station cabled, side by side; then
     * {@link #WATCHED} ticks with nothing set, and what each network takes of the solver in the last {@link #IDLE} of them.
     */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-reaction-build")
    public static void theReactionWorldsUnitsStand(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-reaction-build")) return;
        String[] failure = {null};
        int[] ticks = {0};
        long[] stood = {-1};
        boolean[] settled = {false};
        var world = build(helper, failure);
        var units = world == null ? List.<Built<?>>of() : world.units;
        var fitted = new HashSet<Built<?>>();
        var watch = units.isEmpty() ? null : new RigWatch(units.getFirst().rig);
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) try {
                var first = units.getFirst().rig;
                long now = first.plant.world.onlineTick();
                watch.book();
                for (var unit : units) if (!fitted.contains(unit) && unit.rig.ready()) {
                    fitted.add(unit);
                    ReactionTestWorld.cable(unit);
                }
                if (stood[0] < 0) {
                    if (units.stream().allMatch(u -> u.cabled() && fitted.contains(u))) {
                        stood[0] = now;
                    } else if (++ticks[0] > BUILD_PATIENCE)
                        failure[0] = "still waiting for " + units.stream().filter(u -> !u.cabled() || !fitted.contains(u)).map(u -> u.unit.name() + (fitted.contains(u) ? "'s Control station" : ": " + u.rig.missing())).toList();
                } else if (now - stood[0] >= WATCHED) return;
                else if (!settled[0] && now - stood[0] >= WATCHED - IDLE) {
                    settled[0] = true;
                    watch.work.clear();
                }
            } catch (RuntimeException e) {
                failure[0] = e.toString();
                IChemE.LOGGER.error("reaction_review the build failed", e);
            }
            helper.assertTrue(failure[0] != null, "Waiting for the units");
        }).thenExecute(() -> {
            var wrong = new ArrayList<String>();
            if (failure[0] != null) wrong.add(failure[0]);
            else {
                wrong.addAll(loads(units, watch));
                world.unjoined().forEach((where, what) -> wrong.add(where + ": " + what));
            }
            for (var unit : units) {
                IChemE.LOGGER.info("reaction_review unit={} ticks={} devices={} structures={} chunks={} sockets={} unbound={}", unit.unit.name(), ticks[0], unit.rig.plant.devices.size(), unit.rig.plant.structures.size(),
                        unit.chunks().size(), unit.sockets(), unit.unbound());
                unit.rig.plant.release();
            }
            if (world != null) world.release();
            helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        }).thenSucceed();
    }

    /**
     * The world as its first load makes it ({@link ReactionTestWorld#begin}), until every unit's settings are in, its station is cabled and no chunk is held for it any more. What the units do then is not
     * looked at. Then each station's page is opened once, as a player opens it, and what it is sent written to {@link #SHEETS}, one file a unit: {@code TestWorldSheets} of {@code tools/heat-gui-renders} draws them.
     */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-reaction-start")
    public static void theReactionWorldIsMade(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-reaction-start")) return;
        var ended = new LinkedHashMap<Built<?>, Boolean>();
        int[] held = {0, 0};
        var world = ReactionTestWorld.begin(helper.getLevel(), RackReviewWorld.spawn(helper), true, chunks -> {
            held[0] = Math.max(held[0], chunks.size());
            held[1] = chunks.size();
        }, ended::put);
        var pages = new LinkedHashMap<Built<?>, ControlLoopGameTests.ViewCapture>();
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(ended.size() == world.units.size(), "Waiting for the settings")).thenExecute(() -> {
            for (var unit : world.units) {
                var at = unit.stationAt();
                if (at == null) continue;
                helper.getLevel().getChunk(at);
                var operator = ControlLoopGameTests.operator(helper.getLevel(), at);
                ControlPanelMenu.open(operator.player, at);
                pages.put(unit, operator);
            }
        }).thenWaitUntil(() -> {
            var waiting = pages.entrySet().stream().filter(e -> page(e.getKey(), e.getValue()) == null).map(e -> e.getKey().unit.name()).toList();
            helper.assertTrue(waiting.isEmpty(), "Waiting for the pages of " + waiting);
        }).thenExecute(() -> {
            pages.forEach((unit, operator) -> {
                var page = Objects.requireNonNull(page(unit, operator)).copy();
                var names = new CompoundTag();
                unit.pageKeys().forEach(names::putString);
                page.put("pageKeys", names);
                write(helper, unit.unit.name(), page);
                operator.player.closeContainer();
            });
        }).thenExecute(() -> {
            var wrong = new ArrayList<String>();
            if (world.units.size() < ReactionTestWorld.UNITS.size()) wrong.add("only " + world.units.size() + " units built (refinery_world lines in the log)");
            ended.forEach((unit, in) -> {
                IChemE.LOGGER.info("reaction_review unit={} settings_in={} set_at={} cabled={} sockets={} unbound={}", unit.unit.name(), in, unit.rig.setAt(), unit.cabled(), unit.sockets(), unit.unbound());
                if (!in) wrong.add(unit.unit.name() + "'s settings stopped (reaction_test_world lines in the log)");
                if (!unit.cabled() || !unit.unbound().isEmpty()) wrong.add(unit.unit.name() + "'s Control station is not cabled to all");
            });
            for (var unit : pages.keySet()) {
                var unplaced = new HashSet<>(unit.pageKeys().keySet());
                unplaced.removeAll(UnitPages.of(unit.unit.name()).places().keySet());
                if (!unplaced.isEmpty()) wrong.add(unit.unit.name() + "'s page has no place for " + unplaced);
            }
            world.unjoined().forEach((where, what) -> wrong.add(where + ": " + what));
            if (held[0] == 0 || held[1] != 0) wrong.add(held[1] + " chunks still held of " + held[0]);
            helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        }).thenSucceed();
    }

    /** The folder of the review server's own that {@link #theReactionWorldIsMade} writes the stations' pages to. */
    private static final String SHEETS = "station-sheets";

    /** The latest page of {@code unit}'s station sent to {@code operator} that holds the plant's sheet; null before the first. */
    private static @Nullable CompoundTag page(Built<?> unit, ControlLoopGameTests.ViewCapture operator) {
        if (!(operator.player.level().getBlockEntity(Objects.requireNonNull(unit.stationAt())) instanceof ControlPanelBlockEntity box)) return null;
        for (var view : operator.views.reversed()) if (view.panel().equals(box.identity()) && view.data().contains("plant", Tag.TAG_COMPOUND)) return view.data();
        return null;
    }

    private static void write(GameTestHelper helper, String unit, CompoundTag page) {
        try {
            var folder = Files.createDirectories(helper.getLevel().getServer().getServerDirectory().resolve(SHEETS));
            NbtIo.write(page, folder.resolve(unit + ".nbt"));
            IChemE.LOGGER.info("reaction_review unit={} page written to {}", unit, folder);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What each network did in the last {@link #IDLE} ticks, logged with the unit it lies in; the networks that solved in them or do not rest at the end. */
    private static List<String> loads(List<Built<?>> units, RigWatch watch) {
        var world = units.getFirst().rig.plant.world;
        var out = new ArrayList<String>();
        long[] solves = new long[units.size()];
        for (var s : world.diagnosticSnapshots()) {
            var ids = new HashSet<Long>();
            for (var node : s.graph().reservoirs()) ids.add(node.id());
            for (var pipe : s.graph().pipes()) ids.add(pipe.id());
            int in = 0;
            while (in < units.size() && !lies(units.get(in), ids)) in++;
            var n = watch.work.getOrDefault(s.id(), new long[4]);
            if (in < units.size()) solves[in] += n[0];
            var unit = in < units.size() ? units.get(in).unit.name() : "?";
            IChemE.LOGGER.info("reaction_review load unit={} island={} nodes={} pipes={} solves={} substeps={} rejected={} advanced_without_solve={} status={}", unit, s.id(), s.graph().reservoirs().size(),
                    s.graph().pipes().size(), n[0], n[1], n[2], n[3], s.status());
            var network = "network " + s.id() + " of " + (in < units.size() ? unit : "no unit");
            if (n[0] > 0) out.add(network + " took " + n[0] + " solves in the last " + IDLE + " ticks standing idle");
            if (s.certificate().isEmpty()) {
                IChemE.LOGGER.info("reaction_review awake island={} since={}", s.id(), world.certificationRefusal(s.id()));
                out.add(network + " does not rest: " + s.status());
            }
        }
        for (int i = 0; i < solves.length; i++) IChemE.LOGGER.info("reaction_review load unit={} solves={} in {} ticks", units.get(i).unit.name(), solves[i], IDLE);
        return out;
    }

    private static boolean lies(Built<?> unit, java.util.Set<Long> ids) {
        return unit.rig.plant.devices.stream().anyMatch(at -> unit.rig.plant.world.at(unit.rig.plant.position(at)).map(r -> ids.contains(r.device().id())).orElse(false));
    }

    /**
     * The same build, then the world's own settings: each unit's go in and it reaches all its marks by its own controls. Then the solvent goes round: within {@link UnitRun#SETTLING} ticks every
     * absorber treats its gas, the units' waters go round by U-700, and U-600 and U-700 stand at their sets on {@link UnitRun#REPORTS} reports in a row, and no island is held. Then one wash pump, P-302, is
     * stopped at its box for a report and let run again, and they come back to the same. At the end the longest accepted job of each network, by its counters.
     * A run in which the mod logged an error line is red, whatever its units reached, and says how many of each unit ({@link ErrorLines}); at the first of a kind the world is saved.
     */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-reaction-world")
    public static void theReactionWorldsUnitsStart(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-reaction-world")) return;
        String[] failure = {null};
        var errors = ErrorLines.begin();
        var world = build(helper, failure);
        var units = world == null ? List.<Built<?>>of() : world.units;
        var ended = new LinkedHashMap<Built<?>, Boolean>();
        var left = new LinkedHashMap<Built<?>, java.util.Map<String, java.util.function.BooleanSupplier>>();
        long[] next = {0}, up = {-1};
        // The outage: 0 before it, 1 while the pump stands, 2 after.
        int[] good = {0}, outage = {0}, saves = {0};
        var named = new HashSet<Long>();
        if (failure[0] == null) ReactionTestWorld.set(units, true, ended::put);
        var watch = units.isEmpty() ? null : new RigWatch(units.getFirst().rig);
        helper.startSequence().thenWaitUntil(() -> {
            if (failure[0] == null) {
                long now = units.getFirst().rig.plant.world.onlineTick();
                units.getFirst().rig.tools.paced();
                watch.book();
                watch.keep("joined", now, units.getFirst().rig.tools.heldIslands());
                held(units, now, named);
                var fresh = errors.fresh();
                if (!fresh.isEmpty()) {
                    var said = fresh.stream().map(kind -> kind.what() + " of " + (kind.unit() < 0 ? "no unit" : called(units, kind.unit()))).toList();
                    IChemE.LOGGER.info("reaction_review t={} first error lines {}", now, said);
                    if (saves[0]++ < ERROR_SAVES) watch.save("error", now, said.toString());
                }
                for (var unit : units) if (unit.rig.setAt() >= 0) {
                    left.computeIfAbsent(unit, u -> new LinkedHashMap<>(u.rig.marks())).entrySet().removeIf(mark -> {
                        if (!mark.getValue().getAsBoolean()) return false;
                        IChemE.LOGGER.info("reaction_review unit={} reached \"{}\" t={} since_set={}", unit.unit.name(), mark.getKey(), now, now - unit.rig.setAt());
                        return true;
                    });
                    if (now - unit.rig.setAt() > COMES_UP && !left.get(unit).isEmpty()) failure[0] = unit.unit.name() + " has not reached " + left.get(unit).keySet();
                }
                if (up[0] < 0 && left.size() == units.size() && left.values().stream().allMatch(java.util.Map::isEmpty)) up[0] = now;
                if (now >= next[0]) {
                    next[0] = now + REPORT;
                    if (outage[0] == 1) {
                        outage[0] = 2;
                        up[0] = now;
                        pump(units, true);
                        IChemE.LOGGER.info("reaction_review t={} {} back", now, HydroUnit.WASH_PUMP);
                    } else if (up[0] >= 0) {
                        var misses = misses(units);
                        good[0] = misses.isEmpty() ? good[0] + 1 : 0;
                        IChemE.LOGGER.info("reaction_review t={} treating good={} misses={}", now, good[0], misses);
                        if (good[0] < UnitRun.REPORTS && now - up[0] > UnitRun.SETTLING) failure[0] = "the gas is not treated: " + misses;
                        if (good[0] == UnitRun.REPORTS && outage[0] == 0) {
                            outage[0] = 1;
                            good[0] = 0;
                            pump(units, false);
                            IChemE.LOGGER.info("reaction_review t={} {} off for {} ticks", now, HydroUnit.WASH_PUMP, REPORT);
                        }
                    }
                    for (var unit : units) IChemE.LOGGER.info("reaction_review t={} unit={} set={} {}", now, unit.unit.name(), ended.get(unit), status(unit));
                }
            }
            helper.assertTrue(failure[0] != null || ended.containsValue(false) || good[0] >= UnitRun.REPORTS, "Waiting for the units");
        }).thenExecute(() -> {
            var wrong = new ArrayList<String>();
            if (failure[0] != null) wrong.add(failure[0]);
            else {
                ended.forEach((unit, reached) -> {
                    if (!reached) wrong.add(unit.unit.name() + "'s settings stopped (reaction_test_world lines in the log)");
                });
                var held = units.getFirst().rig.tools.heldIslands();
                if (!held.isEmpty()) wrong.add("held: " + held);
            }
            errors.end();
            errors.byUnit(id -> called(units, id)).forEach((unit, lines) -> {
                IChemE.LOGGER.info("reaction_review errors unit={} lines={}", unit, lines);
                wrong.add(unit + " logged errors " + lines);
            });
            if (watch != null) watch.costs().forEach(line -> IChemE.LOGGER.info("reaction_review cost {}", line));
            if (watch != null) watch.longest.forEach((id, job) -> IChemE.LOGGER.info("reaction_review jobs island={} nodes={} accepted={} longest={} s of the 45, {} of it, to t={} {}", id, job.nodes(), watch.accepted.get(id),
                    job.seconds(), job.seconds() / 45, job.tick(), job.counters()));
            for (var unit : units) {
                IChemE.LOGGER.info("reaction_review end unit={} set={} {}", unit.unit.name(), ended.get(unit), status(unit));
                unit.rig.plant.release();
            }
            if (world != null) world.release();
            helper.assertTrue(wrong.isEmpty(), String.join("; ", wrong));
        }).thenSucceed();
    }

    /** Each network that is held now and was not {@code named} yet, in the log: the lines and the equipment of each unit that lie in it, and what each line carries, kg/s. */
    private static void held(List<Built<?>> units, long now, HashSet<Long> named) {
        var world = units.getFirst().rig.plant.world;
        for (var s : world.diagnosticSnapshots()) {
            if (!s.status().startsWith("HELD") || !named.add(s.id())) continue;
            var in = new ArrayList<String>();
            for (var unit : units) {
                unit.rig.lines.forEach((line, cells) -> {
                    if (cells.stream().anyMatch(at -> world.at(unit.rig.plant.position(line, at)).map(r -> Long.valueOf(s.id()).equals(world.islandOf(r.device().id()))).orElse(false)))
                        in.add(unit.unit.name() + " line \"" + line + "\" " + String.format(java.util.Locale.ROOT, "%.4f", carries(unit, line)));
                });
                unit.rig.units.forEach((tag, vessel) -> {
                    if (world.at(unit.rig.plant.position(vessel.origin())).map(r -> Long.valueOf(s.id()).equals(world.islandOf(r.device().id()))).orElse(false)) in.add(unit.unit.name() + " " + tag);
                });
            }
            IChemE.LOGGER.info("reaction_review t={} held island={} {} holds {}", now, s.id(), s.status(), in);
        }
    }

    private static double carries(Built<?> unit, String line) {
        try {
            return unit.rig.through(line);
        } catch (RuntimeException none) {
            return Double.NaN;
        }
    }

    /** The unit and the tag of the column whose engine unit is {@code id}, or that number. */
    private static String called(List<Built<?>> units, long id) {
        for (var unit : units) for (var vessel : unit.rig.units.entrySet()) {
            var column = unit.rig.plant.world.column(unit.rig.plant.position(vessel.getValue().origin()));
            if (column != null && column.id() == id) return unit.unit.name() + " " + vessel.getKey();
        }
        return "engine unit " + id;
    }

    /** U-300's wash pump stopped at its box, as an operator stops it, or let run. */
    private static void pump(List<Built<?>> units, boolean on) {
        for (var unit : units) if (unit.unit.name().equals("U-300")) new RigWatch(unit.rig).permitted(HydroUnit.WASH_PUMP, on);
    }

    /** What is away from the solvent's duty, each absorber's and all of U-600's, from the waters', each wash's and all of U-700's, each loop's purge and what U-800 takes of them, and what a relief vents. */
    private static List<String> misses(List<Built<?>> units) {
        var out = new ArrayList<String>();
        for (var unit : units) {
            if (unit.rig.absorber != null) out.addAll(unit.rig.absorberMisses());
            out.addAll(unit.rig.ventMisses());
            out.addAll(unit.rig.purgeMisses());
            out.addAll(unit.rig.washMisses());
            if (unit.rig instanceof SourWaterRig water) {
                out.addAll(water.misses());
                double sour = 0, drum = water.crossing(SourWaterUnit.FEED);
                for (var w : SourWaterUnit.WATERS) for (var from : units) if (from.unit.name().equals(w.unit())) sour += from.rig.crossing(w.stream());
                if (!(Math.abs(drum / sour - 1) <= SOUR_BAND)) out.add("D-701 gets " + drum + " kg/s of the units' " + sour);
            }
            if (unit.rig instanceof TreatingRig treating) out.addAll(treating.misses());
        }
        return out;
    }

    /** The world's plot on clear ground, by the world's own build; {@code failure} where not all of it stands. */
    private static @Nullable RefineryWorld build(GameTestHelper helper, String[] failure) {
        try {
            var world = RefineryWorld.build(helper.getLevel(), RackReviewWorld.spawn(helper), ReactionTestWorld.UNITS);
            if (world.units.size() < ReactionTestWorld.UNITS.size()) failure[0] = "only " + world.units.stream().map(u -> u.unit.name()).toList() + " built (refinery_world lines in the log)";
            else if (world.boundaries().isEmpty()) failure[0] = "the lines between the units are missing (refinery_world lines in the log)";
            return world;
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("reaction_review build failed", e);
            return null;
        }
    }

    /** A unit's readings; one that has none yet says so. */
    private static String status(Built<?> unit) {
        try {
            return unit.status();
        } catch (RuntimeException none) {
            return "no reading: " + none;
        }
    }
}
