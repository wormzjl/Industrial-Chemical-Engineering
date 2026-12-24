package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.testworld.ColumnTestWorld;
import com.wormzjl.icheme.testworld.CrudeUnitPlant;
import com.wormzjl.icheme.testworld.VacuumUnitPlant;
import static com.wormzjl.icheme.testworld.CrudeUnitPlant.*;
import com.wormzjl.icheme.testworld.CrudeUnitPlant.Options;
import com.wormzjl.icheme.testworld.CrudeUnitPlant.Rig;
import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.ProcessSolveServices;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3PumparoundSpec;
import com.wormzjl.icheme.science.column.v3.V3SideDrawSpec;
import com.wormzjl.icheme.science.column.v3.V3SteamFeedSpec;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnDesign;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.flowsheet.sizing.Proposal;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Rating;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitSize;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor;
import com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialAxis;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A world to try the column's Operation tab in by hand (batch 2026-10-28-column-operation): the default column template
 * (Tia Juana Light: 40 trays, three side draws, three pumparounds, sump steam) at its full feed ({@link #SIZED_SCALE}; the
 * column tests' fixed plant at a sixteenth of its feed on a quarter of its column area), built with a water-cooled condenser (C6b), its receiver, a reflux pump and each pumparound's pump and
 * exchanger. The column's diameter, every unit and the boundary lines' bores are the process simulator's Size all on the same
 * column ({@link #sized}, batch 2026-11-16-review-plant-sizing); the column tests keep the fixed units of {@link Options#REVIEW}. The crude comes from a
 * generator; the steam from the plant's fuel-fired shell boilers and the condenser's water from its induced-draft cooling tower
 * loop (batch 2026-12-10-test-world-utilities, {@code CrudeUnitPlant.Utilities}; the column tests' plants take both from
 * generators, the water into a void: W4, the column owes them their duties); the pumparound coolers' cold sides carry the crude;
 * every product line ends at a void at the atmosphere. The build validates the plant complete, starts the column and
 * leaves it running.
 *
 * <p>Not a gate: its namespace runs only in {@code runReviewWorldServer}, which leaves the world in
 * {@code run/review-world/world} to be copied into a client's {@code saves}.
 */
@GameTestHolder("icheme_review")
@PrefixGameTestTemplate(false)
public final class ColumnOperationReviewWorld {
    private ColumnOperationReviewWorld() {}

    /**
     * The reports of the running column: their number and the online ticks between them. A GameTest server runs its ticks as
     * fast as it can, far ahead of the solves a cycle and its islands wait for (plan section 9), and an island behind the
     * clock plans from the column's past: from the start on, the test holds the server to 20 ticks a second, as a game runs.
     */
    static final int REPORTS = 4, REPORT_TICKS = 600, PREHEAT_REPORTS = 30, STEADY_REPORTS = 3;

    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-operation")
    public static void aCrudeColumnRuns(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-operation")) return;
        runs(helper, review(MaterialRuntime.active()));
    }

    /**
     * The test world's vacuum unit alone (batch 2026-12-22-test-world-vacuum-unit): the crude unit's residue from a generator,
     * at the temperature it leaves the crude unit, through the charge pump and the heater into the column at 10 kPa, held by a
     * steam ejector; built, started and reported as the crude unit is.
     */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-vacuum")
    public static void aVacuumColumnRuns(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-vacuum")) return;
        var catalog = MaterialRuntime.active();
        runs(helper, VacuumUnitPlant.options(com.wormzjl.icheme.testworld.SizingCache.vacuum(catalog)));
    }

    /** The vacuum unit on a dry screw pump, built and started as {@link #aVacuumColumnRuns}'s. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-vacuum-screw")
    public static void aVacuumColumnRunsOnADryScrew(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-vacuum-screw")) return;
        runs(helper, VacuumUnitPlant.options(pumped(ColumnComponents.Vacuum.DRY_SCREW)));
    }

    /** The vacuum unit on a liquid ring pump, built and started as {@link #aVacuumColumnRuns}'s; then the pump stopped and started. */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-vacuum-ring")
    public static void aVacuumColumnRunsOnALiquidRing(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-vacuum-ring")) return;
        runs(helper, VacuumUnitPlant.options(pumped(ColumnComponents.Vacuum.LIQUID_RING)), List.of(
                new Upset("vacuum pump stopped", r -> r.drive(r.vacuumPump, false), r -> r.drive(r.vacuumPump, true))));
    }

    /** The vacuum unit's sizes on a vacuum pump, whose sheet has a pump on the receiver's water too. */
    private static VacuumUnitPlant.Sized pumped(ColumnComponents.Vacuum vacuum) {
        var catalog = MaterialRuntime.active();
        return VacuumUnitPlant.sized(catalog, com.wormzjl.icheme.testworld.SizingCache.plant(catalog).residue(), vacuum);
    }

    /**
     * The vacuum unit worked as a player works it, not only started once in order: the column stopped and started again; its
     * feed rate cut to 60 % and set back; the heater's fuel lost, so the feed comes cold, and back; the charge pump stopped and
     * started; the residue's supply lost and back; the ejector's motive steam lost and back. Each upset stands for {@link #UPSET_TICKS}
     * with no island held, and after it the column runs {@link #STEADY_REPORTS} reports in a row on a solved table again.
     */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-vacuum-use")
    public static void aVacuumUnitComesBackFromEachUpset(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-vacuum-use")) return;
        var catalog = MaterialRuntime.active();
        runs(helper, VacuumUnitPlant.options(com.wormzjl.icheme.testworld.SizingCache.vacuum(catalog)), List.of(
                new Upset("column stopped", r -> AssemblyService.stop(r.plant.level, r.plant.column.origin()), r -> restart(r)),
                new Upset("feed rate at 60 %", r -> rate(r, .6), r -> rate(r, 1)),
                new Upset("heater out of fuel", r -> r.fuels.forEach(f -> r.supply(f, false)), r -> r.fuels.forEach(f -> r.supply(f, true))),
                new Upset("charge pump stopped", r -> r.drive(r.chargePump, false), r -> r.drive(r.chargePump, true)),
                new Upset("supply lost", r -> r.supply(r.feed, false), r -> r.supply(r.feed, true)),
                new Upset("motive steam lost", r -> r.supply(r.motive, false), r -> r.supply(r.motive, true))));
    }

    /** What a player does to a running unit, and how it is undone {@link #UPSET_TICKS} later. */
    private record Upset(String name, java.util.function.Consumer<Rig> down, java.util.function.Consumer<Rig> up) {}

    /** Online ticks an upset stands, and the reports the column has to come back in. */
    private static final int UPSET_TICKS = 1200, RECOVERY_REPORTS = 30;

    private static void restart(Rig rig) {
        String[] refused = {null};
        rig.start(refused);
        if (refused[0] != null) throw new IllegalStateException(refused[0]);
    }

    /** The column's feed rate at {@code share} of its design's, as its Operation tab sets it. */
    private static void rate(Rig rig, double share) {
        var unit = rig.plant.world.column(rig.plant.position(rig.plant.column.origin()));
        var s = unit.setpoints();
        var values = new ArrayList<>(List.of(share * s.designFeedRate(), s.condenserTemperature(), s.refluxRatio(), s.reboilerPerFeed()));
        for (double[] group : List.of(s.steamPerFeed(), s.drawsPerFeed(), s.pumparoundsPerFeed())) for (double v : group) values.add(v);
        var refused = AssemblyService.setpoints(rig.plant.level, rig.plant.column.origin(), values);
        if (refused != null) throw new IllegalStateException(refused);
    }

    /**
     * Both units as the column test world builds and starts them ({@link ColumnTestWorld#build}, {@link ColumnTestWorld#buildVacuum},
     * {@link ColumnTestWorld#start}), side by side, every control on: both come up by themselves ({@link Rig#up}) within {@link #COMES_UP} ticks. From then on both are
     * read every {@link #REPORT_TICKS} ticks: no island is held at any of these reports, and both units hold steady
     * ({@link Rig#held}) at {@link #STEADY_REPORTS} in a row. A single reading would catch a column between two solves, as it is
     * now and then while its feed warms.
     */
    @GameTest(template = "empty", timeoutTicks = Integer.MAX_VALUE, batch = "review-test-world")
    public static void theTestWorldsTwoUnitsRun(GameTestHelper helper) {
        if (ReviewBatch.skipped(helper, "review-test-world")) return;
        var level = helper.getLevel();
        var crude = ColumnTestWorld.build(level, rig(helper, review(MaterialRuntime.active())).plant.base);
        var vacuum = ColumnTestWorld.buildVacuum(level, crude);
        var ended = new java.util.LinkedHashMap<CrudeUnitPlant.Rig, Boolean>();
        long[] since = {-1};
        int[] reports = {0, 0};
        String[] held = {null, null}, late = {null};
        boolean[] came = {false, false};
        var alarms = new java.util.TreeMap<String, long[]>();
        String[] standing = {null};
        ColumnTestWorld.start(crude, vacuum, true, ended::put);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    vacuum.paced();
                    boolean[] up = {crude.up(), vacuum.up()};
                    came[0] |= up[0];
                    came[1] |= up[1];
                    alarms(vacuum, alarms);
                    if (ended.size() == 2 && late[0] == null && !(came[0] && came[1])) late[0] = late(crude, came[0], vacuum, came[1]);
                    if (came[0] && came[1]) {
                        if (since[0] < 0) since[0] = vacuum.plant.world.onlineTick();
                        if (!ended.containsValue(false) && vacuum.plant.world.onlineTick() - since[0] >= (reports[0] + 1L) * REPORT_TICKS) {
                            reports[0]++;
                            String first = crude.held(), second = vacuum.held();
                            var islands = vacuum.heldIslands();
                            if (!islands.isEmpty()) held[0] = islands.toString();
                            held[1] = "crude " + first + ", vacuum " + second;
                            reports[1] = first == null && second == null ? reports[1] + 1 : 0;
                            standing[0] = vacuum.plant.world.controls().raisedAlarms().toString();
                            IChemE.LOGGER.info("review_operation pair report={} steady_in_a_row={} {} alarms={}", reports[0], reports[1], held[1], standing[0]);
                        }
                    }
                    helper.assertTrue(ended.containsValue(false) || late[0] != null || held[0] != null || reports[1] >= STEADY_REPORTS || reports[0] >= RECOVERY_REPORTS, "Waiting for both units to hold steady");
                })
                .thenExecute(() -> {
                    try {
                        helper.assertFalse(ended.containsValue(false), "A start stopped: crude " + ended.get(crude) + ", vacuum " + ended.get(vacuum) + " (column_test_world lines in the log)");
                        helper.assertTrue(late[0] == null, "Not up in " + COMES_UP + " ticks: " + late[0]);
                        helper.assertTrue(held[0] == null, "Held: " + held[0]);
                        helper.assertTrue(reports[1] >= STEADY_REPORTS, "The two units did not hold steady " + STEADY_REPORTS + " reports in a row in " + reports[0] + ": " + held[1]);
                        alarms.forEach((words, at) -> IChemE.LOGGER.info("review_operation alarm \"{}\" first={} last={} readings={}", words, at[0], at[1], at[2]));
                        var programs = alarms.keySet().stream().filter(words -> !words.startsWith("host ")).toList();
                        helper.assertTrue(programs.isEmpty(), "A controller box's alarm sounded in a normal start: " + programs);
                        helper.assertTrue("[]".equals(standing[0]), "Alarms stand on the running units: " + standing[0]);
                    } finally {
                        crude.plant.release();
                        vacuum.plant.release();
                    }
                })
                .thenSucceed();
    }

    /** The control system's raised alarms noted once a cadence: each one's first and last tick and its number of readings. */
    private static void alarms(Rig rig, java.util.Map<String, long[]> noted) {
        long t = rig.plant.world.onlineTick();
        if (t % 100 != 0) return;
        for (var words : rig.plant.world.controls().raisedAlarms()) {
            var at = noted.computeIfAbsent(words, k -> new long[]{t, t, 0});
            at[1] = t;
            at[2]++;
        }
    }

    /** Online ticks from its settings a plant may take to come up by itself: the owner's 5 minutes of play (6,000), and the desalter's fill, which alone takes 5,500, once more. */
    private static final int COMES_UP = 12000;

    /** Which of the two units has not come up {@link #COMES_UP} ticks after its settings, or null. */
    private static @org.jetbrains.annotations.Nullable String late(Rig crude, boolean first, Rig vacuum, boolean second) {
        var out = new ArrayList<String>();
        if (!first && crude.sinceSet() > COMES_UP) out.add("the crude unit (" + crude.held() + ")");
        if (!second && vacuum.sinceSet() > COMES_UP) out.add("the vacuum unit (" + vacuum.held() + ")");
        return out.isEmpty() ? null : String.join(", ", out);
    }

    /** Builds, starts and reports the plant {@code options} describe, and fails where its column never runs {@link #STEADY_REPORTS} reports in a row on a solved table. */
    private static void runs(GameTestHelper helper, Options options) {
        runs(helper, options, List.of());
    }

    /** {@link #runs(GameTestHelper, Options)}, then each of {@code upsets} in turn: every one is tried, and those the unit did not come back from fail the test together. */
    private static void runs(GameTestHelper helper, Options options, List<Upset> upsets) {
        var rig = rig(helper, options);
        var plant = rig.plant;
        String[] failure = {null};
        try {
            rig.build();
        } catch (RuntimeException e) {
            failure[0] = "build: " + e.getMessage();
            IChemE.LOGGER.error("review_operation build failed", e);
        }
        // The test world's own settings (ColumnTestWorld.Start, paced), so the two never drift apart; then the plant comes up by
        // itself (Rig.up) or the test fails after COMES_UP ticks.
        boolean[] ended = {false, false};
        var start = new ColumnTestWorld.Start(rig, ok -> {
            ended[0] = true;
            ended[1] = ok;
        }, true);
        var sequence = helper.startSequence()
                .thenExecute(() -> {
                    if (failure[0] != null) return;
                    rig.spawn();
                    ColumnTestWorld.begin(start);
                })
                .thenWaitUntil(() -> helper.assertTrue(failure[0] != null || ended[0], "Waiting for the column test world's start: " + start.state()))
                .thenExecute(() -> {
                    if (failure[0] == null && !ended[1]) failure[0] = "the start stopped at " + start.state() + " (column_test_world lines in the log)";
                })
                .thenWaitUntil(() -> {
                    if (failure[0] != null) return;
                    rig.paced();
                    if (rig.up()) return;
                    if (rig.sinceSet() > COMES_UP) failure[0] = "not up in " + COMES_UP + " ticks: " + rig.held();
                    helper.assertTrue(failure[0] != null, "Waiting for the plant to come up by itself");
                });
        // The crude unit fills its preheat train before the tower sees a feed: it reports for longer. With a hold
        // (-PreviewHold, batch 2026-12-10-test-world-utilities) it reports every REPORT_TICKS for the whole hold, each report
        // with the plant's steadiness (Rig.held), and fails at the end if any report was off steady.
        int hold = ReviewBatch.hold();
        int reports = hold > 0 ? Math.max(1, hold / REPORT_TICKS) : rig.heater == null ? REPORTS : PREHEAT_REPORTS;
        // Without a hold the reports end early once the column has run on a solved table for STEADY_REPORTS reports in a row.
        int[] steady = {0};
        int[] off = {0};
        String[] firstOff = {null};
        for (int i = 1; i <= reports; i++) {
            int n = i;
            int[] ticks = {0};
            sequence = sequence.thenWaitUntil(() -> helper.assertTrue(failure[0] != null || hold == 0 && steady[0] >= STEADY_REPORTS || rig.paced() && ++ticks[0] >= REPORT_TICKS, "Waiting for the column"))
                    .thenExecute(() -> {
                        if (failure[0] == null && (hold > 0 || steady[0] < STEADY_REPORTS)) steady[0] = rig.report(n) ? steady[0] + 1 : 0;
                        if (failure[0] == null && hold > 0) {
                            var miss = rig.held();
                            if (miss != null && off[0]++ == 0) firstOff[0] = "report " + n + ": " + miss;
                        }
                        if (failure[0] == null && rig.chargeFault != null) failure[0] = rig.chargeFault;
                    });
        }
        sequence.thenExecute(() -> {
            if (failure[0] == null && hold == 0 && steady[0] < STEADY_REPORTS) failure[0] = "the column did not run on a solved table for " + STEADY_REPORTS + " reports in a row in " + reports;
            if (failure[0] == null && hold == 0) failure[0] = rig.held();
            if (failure[0] == null && off[0] > 0) failure[0] = off[0] + " of " + reports + " held reports off steady; the first, " + firstOff[0];
            if (failure[0] == null && upsets.isEmpty() && rig.chargePump != null && !rig.chargeChecked)
                failure[0] = "the charge pump's check was never reached: no report came " + Rig.CHARGE_TICKS + " online ticks after its first flow (first flow at "
                        + (rig.chargeFlowing < 0 ? "none" : "t=" + rig.chargeFlowing) + ")";
        });
        var missed = new ArrayList<String>();
        for (var upset : upsets) {
            long[] since = {-1};
            var held = new java.util.LinkedHashSet<String>();
            int[] tried = {0}, again = {0};
            sequence = sequence.thenExecute(() -> {
                if (failure[0] != null) return;
                since[0] = plant.world.onlineTick();
                IChemE.LOGGER.info("review_operation upset=\"{}\" t={} begins", upset.name(), since[0]);
                try {
                    upset.down().accept(rig);
                } catch (RuntimeException e) {
                    missed.add(upset.name() + ": " + e.getMessage());
                }
            }).thenWaitUntil(() -> {
                if (failure[0] != null) return;
                rig.paced();
                held.addAll(rig.heldIslands());
                helper.assertTrue(plant.world.onlineTick() - since[0] >= UPSET_TICKS, "Upset: " + upset.name());
            }).thenExecute(() -> {
                if (failure[0] != null) return;
                rig.report(0);
                if (!held.isEmpty()) missed.add(upset.name() + ", while it stood: " + held);
                since[0] = plant.world.onlineTick();
                IChemE.LOGGER.info("review_operation upset=\"{}\" t={} ends held={}", upset.name(), since[0], held.size());
                try {
                    upset.up().accept(rig);
                } catch (RuntimeException e) {
                    missed.add(upset.name() + ", undone: " + e.getMessage());
                }
            }).thenWaitUntil(() -> {
                if (failure[0] != null || again[0] >= STEADY_REPORTS || tried[0] >= RECOVERY_REPORTS) return;
                rig.paced();
                if (plant.world.onlineTick() - since[0] >= REPORT_TICKS) {
                    since[0] = plant.world.onlineTick();
                    again[0] = rig.report(++tried[0]) && rig.heldIslands().isEmpty() ? again[0] + 1 : 0;
                }
                helper.assertTrue(again[0] >= STEADY_REPORTS || tried[0] >= RECOVERY_REPORTS, "Coming back from: " + upset.name());
            }).thenExecute(() -> {
                if (failure[0] != null) return;
                var miss = again[0] >= STEADY_REPORTS ? rig.held() : "not back in " + tried[0] + " reports: " + rig.held();
                IChemE.LOGGER.info("review_operation upset=\"{}\" back={} reports={} miss={}", upset.name(), miss == null, tried[0], miss);
                if (miss != null) missed.add(upset.name() + ", after it: " + miss);
            });
        }
        sequence.thenExecute(() -> {
            if (failure[0] == null && !missed.isEmpty()) failure[0] = String.join(" | ", missed);
            plant.release();
            if (failure[0] != null) helper.fail(failure[0]);
        }).thenSucceed();
    }

    /**
     * The plant's rig north of the test's own structure block, on clear ground. The test grid grows east and south from its
     * first test, and the structures of the tests that ran before stay standing: where the test's own row is not the first,
     * the plant's box reaches back over earlier rows. The rig moves north a plant's depth at a time until no block stands
     * above the ground anywhere in its box.
     */
    static Rig rig(GameTestHelper helper) {
        return rig(helper, Options.REVIEW);
    }

    /** {@link #rig(GameTestHelper)} built as {@code options} say, its box and its first place from them. */
    static Rig rig(GameTestHelper helper, Options options) {
        var level = helper.getLevel();
        var layout = options.layout();
        var corner = helper.absolutePos(layout.corner());
        var below = layout.below();
        var above = layout.above();
        for (int k = 0; k <= 16; k++) {
            var at = corner.north(k * (above.getZ() - below.getZ() + 1));
            level.getChunk(at.getX() >> 4, at.getZ() >> 4);
            int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
            if (clear(level, at.offset(below), at.offset(above), ground))
                return CrudeUnitPlant.rig(level, new BlockPos(at.getX(), ground, at.getZ()), options);
        }
        throw new IllegalStateException("No clear ground for the column plant north of " + corner.toShortString());
    }


}
