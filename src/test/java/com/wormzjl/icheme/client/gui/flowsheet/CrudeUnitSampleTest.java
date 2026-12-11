package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.ProcessUnit;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowThermo;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetEngine;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.FlowsheetSolver;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Params;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.sizing.AirCoolerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ColumnSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis;
import com.wormzjl.icheme.science.flowsheet.sizing.DrumSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.HeaterSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Lamp;
import com.wormzjl.icheme.science.flowsheet.sizing.Limit;
import com.wormzjl.icheme.science.flowsheet.sizing.LineSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.PressurePath;
import com.wormzjl.icheme.science.flowsheet.sizing.Proposal;
import com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.Rating;
import com.wormzjl.icheme.science.flowsheet.sizing.Service;
import com.wormzjl.icheme.science.flowsheet.sizing.SheetSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.SizingFacts;
import com.wormzjl.icheme.science.flowsheet.sizing.TankSizing;
import com.wormzjl.icheme.science.flowsheet.sizing.UnitType;
import com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The bundled {@code crude_unit}, its heaters' coils set apart and crossed over on the sheet, on a real steady run, the slow gates of batch 2026-11-02-process-simulator that read it: the
 * runner ({@link SimulatorRunTest}), S1's lines ({@link LineSizingSampleTest}), S2's units ({@link UnitSizingSampleTest}), S3's
 * column ({@link ColumnSizingSampleTest}) and S4a's Size all ({@link SizeAllSampleTest}). One class since batch
 * 2026-11-11-aqueous-solvents ({@code TEST_DUPLICATES_REVIEW.md}, item 2): the five each solved the sample cold in a JVM of
 * their own; here one cold run, one sizing pass and one Size all serve them all.
 */
class CrudeUnitSampleTest {
    /** The sample, solved once, cold, on the caller with no progress, counting its checkpoints: what every other run here must equal. */
    private static final class Sample {
        static final Flowsheet SHEET = SheetFixture.sample();
        /** How many checkpoints {@link #RUN} met: a cold run's. */
        static final AtomicInteger COLD = new AtomicInteger();
        static final FlowsheetRun RUN = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(SHEET, SheetFixture.CATALOG, COLD::incrementAndGet);
        static final FlowThermo THERMO = new FlowThermo(SheetFixture.FLUIDS.model(), SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
        });
    }

    /** Why a number moved in batch 2026-12-10-test-world-utilities. */
    private static final String H = "batch 2026-12-11-crude-heater-outlet (H-101's coils leave at 2.9 bar)";
    private static final String W = "the column's steam from the plant's own boilers, saturated at 425.0 K (D6, D8, D9 of batch 2026-12-10-test-world-utilities), where a typed feed brought it at 533.15 K: the bottoms leave 4.7 K colder";

    /** The cooling tower loop's units (D6, D7 of batch 2026-12-10-test-world-utilities): the tower and its circulating pump. */
    private static final java.util.Set<String> LOOP_UNITS = java.util.Set.of("CT-101", "P-103");

    /** Whether {@code stream} belongs to the tower loop: it starts or ends at the tower or its pump. */
    private static boolean loop(Flowsheet.Stream stream) {
        return stream.from() != null && LOOP_UNITS.contains(stream.from().unit()) || stream.to() != null && LOOP_UNITS.contains(stream.to().unit());
    }

    /** The ids of the sample's tower loop streams. */
    private static java.util.Set<String> loopStreams() {
        return Sample.SHEET.streams().stream().filter(CrudeUnitSampleTest::loop).map(Flowsheet.Stream::id).collect(java.util.stream.Collectors.toSet());
    }

    /** A fired heater's duty, both coils (W). */
    private static double heaterDuty(FlowsheetRun run, String heater) {
        return new SheetResults(Sample.SHEET, run).reading(heater, "duty");
    }

    /** The vapour share at a fired heater's outlet, its radiant coil's. */
    private static double radiantVapour(FlowsheetRun run, String heater) {
        return new SheetResults(Sample.SHEET, run).part(heater, "radiant", "vapour");
    }

    /** The notes of both coils of a fired heater. */
    private static List<Note> heaterNotes(FlowsheetRun run, String heater) {
        var notes = new ArrayList<Note>();
        for (var coil : List.of("/convection", "/radiant")) notes.addAll(run.reports().get(heater + coil).notes());
        return notes;
    }

    /** The sample's sizing pass at the default entries. */
    private static final class Sized {
        static final SheetSizing.Sized PASS = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> SheetSizing.pass(Sample.SHEET, Sample.RUN, Sample.THERMO, SheetSizing.Entries.DEFAULT));
    }

    /** The sample's Size all. */
    private static final class All {
        static final SheetSizing.SizeAll ALL = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.sizeAll(Sample.SHEET, Sample.RUN, Sample.THERMO));
    }

    /**
     * The run half on the crude unit (W7 of batch 2026-11-02-process-simulator), a slow gate: Stop deep inside a column on the game's own path,
     * bound by a count of checkpoints and not by a clock; the same digits on the run thread, beside another run, and with nobody listening;
     * progress and the Log against what the loop did; Solve alone on a real column.
     */
    @Nested
    class SimulatorRunTest {
        private static final Flowsheet SAMPLE = Sample.SHEET;
        /** How many checkpoints {@link #ONE} met: a cold run's. */
        private static final AtomicInteger COLD = Sample.COLD;
        /** The run on its own, on the caller, with no progress: what every other run here must equal. */
        private static final FlowsheetRun ONE = Sample.RUN;

        private static void ended() throws InterruptedException {
            for (var thread : Thread.getAllStackTraces().keySet())
                if (thread.getName().equals(SimulatorRunner.THREAD)) {
                    thread.join(TimeUnit.MINUTES.toMillis(3));
                    assertFalse(thread.isAlive(), "the run thread ended");
                }
        }

        /** Every number of a run's streams, to the bit. */
        private static void same(FlowsheetRun expected, FlowsheetRun actual) {
            assertEquals(expected.status(), actual.status());
            assertEquals(expected.streams().keySet(), actual.streams().keySet());
            for (var id : expected.streams().keySet()) {
                var a = expected.streams().get(id);
                var b = actual.streams().get(id);
                assertArrayEquals(a.amountsView(), b.amountsView(), id);
                assertEquals(Double.doubleToLongBits(a.temperature()), Double.doubleToLongBits(b.temperature()), id);
                assertEquals(Double.doubleToLongBits(a.pressure()), Double.doubleToLongBits(b.pressure()), id);
                assertEquals(Double.doubleToLongBits(a.enthalpy()), Double.doubleToLongBits(b.enthalpy()), id);
            }
            assertEquals(expected.loops(), actual.loops());
        }

        /** A wrapper that hears every checkpoint and every word of progress. */
        private static class Ear implements SimulatorRunner.Engine {
            final List<Thread> threads = Collections.synchronizedList(new ArrayList<>());
            final List<String> heard = Collections.synchronizedList(new ArrayList<>());

            void at() {
                threads.add(Thread.currentThread());
            }

            @Override public FlowsheetRun run(Flowsheet sheet, MaterialCatalog catalog, Runnable checkpoint, FlowsheetRun last, FlowsheetSolver.Progress progress) {
                return FlowsheetEngine.run(sheet, catalog, () -> {
                    at();
                    checkpoint.run();
                }, last, new FlowsheetSolver.Progress() {
                    @Override public void calculation(int pass, int passes, String unit) {
                        heard.add(pass + "/" + passes + " " + unit);
                        progress.calculation(pass, passes, unit);
                    }

                    @Override public void start(Report.Start start) {
                        heard.add(start.name());
                        progress.start(start);
                    }
                });
            }

            @Override public FlowsheetRun alone(Flowsheet sheet, String unit, MaterialCatalog catalog, Runnable checkpoint, Map<String, FlowStream> streams, FlowsheetSolver.Progress progress) {
                return SimulatorRunner.Engine.REAL.alone(sheet, unit, catalog, checkpoint, streams, progress);
            }
        }

        /** The whole sample, a column's display with it, fits a block's body and comes back; the printed times are what a run's end and an opening cost the client. */
        @Test
        void theSamplesResultsFitTheBodyAndComeBack() throws Exception {
            byte[] sheet = com.wormzjl.icheme.science.flowsheet.FlowsheetFile.write(SAMPLE);
            var finished = new SimulatorHost.Finished(SAMPLE, ONE, 1);
            long start = System.nanoTime();
            byte[] results = com.wormzjl.icheme.network.SimulatorResults.fitted(finished, SAMPLE, sheet);
            long fitted = System.nanoTime();
            com.wormzjl.icheme.network.SimulatorResults.fitted(finished, SAMPLE, sheet);
            long warm = System.nanoTime();
            byte[] body = com.wormzjl.icheme.science.flowsheet.SheetBody.pack(sheet, results);
            long packed = System.nanoTime();
            var unpacked = com.wormzjl.icheme.science.flowsheet.SheetBody.unpack(body);
            var back = com.wormzjl.icheme.network.SimulatorResults.read(unpacked.results(), SAMPLE, SheetFixture.FLUIDS.model());
            long read = System.nanoTime();
            System.out.printf("SAMPLE_BODY sheet=%d results=%d packed=%d fit_ms=%.1f again_ms=%.1f pack_ms=%.1f read_ms=%.1f%n", sheet.length, results.length, body.length, (fitted - start) / 1e6, (warm - fitted) / 1e6, (packed - warm) / 1e6, (read - packed) / 1e6);
            assertTrue(body.length <= com.wormzjl.icheme.science.flowsheet.SheetBody.MAX_PACKED);
            assertTrue(ONE.reports().values().stream().anyMatch(report -> report.display() != null), "the sample has a column to show");
            assertEquals(ONE.reports().keySet(), back.run().reports().keySet());
            for (var id : ONE.reports().keySet()) assertEquals(ONE.reports().get(id).display(), back.run().reports().get(id).display(), id);
            assertNotNull(ONE.reports().get("T-101").warm(), "the run leaves where its column ended");
            for (var report : back.run().reports().values()) assertNull(report.warm(), "which is client memory only: the stored run starts its columns from the learned start");
            assertEquals(ONE.status(), back.run().status());
            assertEquals(ONE.streams().keySet(), back.run().streams().keySet());
        }

        /**
         * Two claims on one pair of runs (until 2026-11-12 two tests, {@code theDigitsAreTheSameOnTheRunThreadAndBesideAnotherRun} and
         * {@code progressRunsInOrderAndTheLogFollowsTheLoop}): the same digits on the run thread and beside another run, the one
         * listened to and the plain one; and on the listened one, progress in order and the Log against what the loop did.
         */
        @Test
        void theDigitsAreTheSameBesideAnotherRunAndProgressRunsInOrderAndTheLogFollowsTheLoop() throws InterruptedException {
            var ear = new Ear();
            var runner = new SimulatorRunner(() -> SheetFixture.CATALOG, ear);
            var plain = new SimulatorRunner(() -> SheetFixture.CATALOG);
            runner.run(SAMPLE);
            plain.run(SAMPLE);
            ended();
            same(ONE, plain.last().run());
            var finished = runner.last();
            same(ONE, finished.run());
            for (var thread : ear.threads) assertEquals(SimulatorRunner.THREAD, thread.getName());

            // Two loops since the tower loop joined the sample (D6, D7 of batch 2026-12-10-test-world-utilities): the bottoms
            // tear's, then the cold water tear's. Passes go up within a loop; the next loop starts again at its first.
            int pass = 0, tower = 0;
            var lasts = new ArrayList<Integer>();
            for (var said : ear.heard) {
                if (said.equals("LEARNED") || said.equals("LAST")) {
                    assertEquals(tower++ == 0 ? "LEARNED" : "LAST", said, "a cold start, then its last state");
                    continue;
                }
                int at = Integer.parseInt(said.substring(0, said.indexOf('/')));
                assertEquals(FlowsheetSolver.Settings.DEFAULT.maxPasses(), Integer.parseInt(said.substring(said.indexOf('/') + 1, said.indexOf(' '))));
                if (at > 0 && at < pass) {
                    assertEquals(1, at, () -> "a loop starts at its first pass: " + ear.heard);
                    lasts.add(pass);
                    pass = 0;
                }
                assertTrue(at == 0 || at >= pass, () -> "passes only go up within a loop: " + ear.heard);
                if (at > 0) pass = at;
            }
            lasts.add(pass);
            var loops = finished.run().loops();
            var loop = loops.getFirst();
            assertEquals(loops.stream().map(FlowsheetRun.Loop::passes).toList(), lasts, "each loop's last pass heard is its last");
            assertEquals(List.of(List.of("bottoms"), List.of("cold water")), loops.stream().map(FlowsheetRun.Loop::tears).toList());
            assertEquals(loop.passes(), tower, "one solve of the column a pass of its loop");

            var editor = SheetFixture.editor(SAMPLE);
            var texts = new SheetFixture.Texts();
            var x = new SheetContext(editor, SheetState.of(editor.sheet(), finished), SheetUnits.DEFAULT, texts, SheetFixture.M, SheetFixture.FLUIDS, SimulatorHost.NONE, java.util.List.of());
            var lines = ResultsPage.logLines(x).stream().map(ResultsPage.Line::text).toList();
            assertTrue(texts.missing.isEmpty(), texts.missing.toString());
            assertTrue(lines.getFirst().startsWith("Order: "), lines.getFirst());
            assertTrue(lines.getFirst().contains("with tear " + loop.tears().getFirst()), lines.getFirst());
            assertTrue(lines.getFirst().contains("then the loop P-103, T-101/condenser, CT-101/makeup utility, CT-101 with tear cold water"), lines.getFirst());
            assertTrue(lines.getFirst().contains("T-101/pa 1"), lines.getFirst());
            assertFalse(lines.getFirst().contains("CRUDE"), "a source is no step");
            var passes = lines.stream().filter(line -> line.startsWith("Pass ")).toList();
            assertEquals(loops.stream().mapToInt(FlowsheetRun.Loop::passes).sum(), passes.size(), lines.toString());
            int index = 0;
            for (var each : loops)
                for (int k = 1; k <= each.passes(); k++, index++) {
                    // A pass that heated nothing says its time alone: "Pass 1, 0.0 s." (the tower loop's first, on an empty tear).
                    var said = passes.get(index);
                    assertTrue(said.startsWith("Pass " + k + ": ") || said.startsWith("Pass " + k + ", "), said);
                }
            assertTrue(passes.getFirst().contains("T-101 from its learned start"), passes.getFirst());
            assertTrue(passes.get(1).contains("T-101 from its last state"), passes.get(1));
            assertTrue(passes.get(1).contains("moved"), passes.get(1));
            assertTrue(passes.getFirst().contains("came out at"), passes.getFirst());
            assertTrue(lines.stream().anyMatch(line -> line.contains("closed in " + loop.passes() + " passes")), lines.toString());
            assertTrue(lines.stream().anyMatch(line -> line.startsWith("Hot sides checked") && line.contains("T-101/pa 1") && line.contains("T-101/pa 3")), lines.toString());
        }

        /** Stops at the {@code at}th checkpoint; says whether a column was on the stack, and how many checkpoints came after. */
        private record Stopped(FlowsheetRun run, boolean inColumn, int after) {
        }

        private static Stopped stopAt(int at) throws InterruptedException {
            var seen = new AtomicInteger();
            var inColumn = new AtomicBoolean();
            var after = new AtomicInteger();
            var runner = new SimulatorRunner[1];
            runner[0] = new SimulatorRunner(() -> SheetFixture.CATALOG, new SimulatorRunner.Engine() {
                @Override public FlowsheetRun run(Flowsheet sheet, MaterialCatalog catalog, Runnable checkpoint, FlowsheetRun last, FlowsheetSolver.Progress progress) {
                    return FlowsheetEngine.run(sheet, catalog, () -> {
                        int n = seen.incrementAndGet();
                        if (n == at) {
                            inColumn.set(Arrays.stream(Thread.currentThread().getStackTrace()).anyMatch(frame -> frame.getClassName().contains("V3ColumnCalculator")));
                            runner[0].stop();
                        }
                        if (n > at) after.incrementAndGet();
                        checkpoint.run();
                    }, last, progress);
                }

                @Override public FlowsheetRun alone(Flowsheet sheet, String unit, MaterialCatalog catalog, Runnable checkpoint, Map<String, FlowStream> streams, FlowsheetSolver.Progress progress) {
                    return SimulatorRunner.Engine.REAL.alone(sheet, unit, catalog, checkpoint, streams, progress);
                }
            });
            runner[0].run(SAMPLE);
            ended();
            return new Stopped(runner[0].last().run(), inColumn.get(), after.get());
        }

        @Test
        void stopReachesInsideAColdColumnOnTheGamesPath() throws InterruptedException {
            int deep = 0;
            // Spread through the first pass, whose cold column takes most of a run's checkpoints.
            for (double share : new double[]{.05, .15, .3}) {
                var stopped = stopAt((int) (COLD.get() * share));
                assertEquals(FlowsheetRun.Status.STOPPED, stopped.run().status(), "never FAILED");
                assertTrue(stopped.run().log().stream().noneMatch(note -> note.severity() == Note.Severity.ERROR), () -> "a stop blames nothing: " + stopped.run().log());
                assertFalse(stopped.run().outcomes().containsValue(FlowsheetRun.Outcome.FAILED));
                assertTrue(stopped.after() <= 8, () -> stopped.after() + " checkpoints after Stop");
                if (stopped.inColumn()) {
                    deep++;
                    assertNull(stopped.run().reports().get("T-101"), "a stopped column left no report");
                }
                assertEquals(FlowsheetRun.Outcome.SOLVED, stopped.run().outcomes().get("P-101"), "what finished stays");
            }
            assertTrue(deep >= 2, "Stop came inside the column " + deep + " times");
        }

        /**
         * A run from a steady one starts the column where its solve there ended (owner 2026-11-04, P2): the same answer to the loop's
         * tolerance, in a fraction of a cold run's checkpoints. Stop's cold copy starts it from the learned start.
         */
        @Test
        void aRunFromASteadyOneStartsTheColumnWhereItEnded() {
            var starts = Collections.synchronizedList(new ArrayList<Report.Start>());
            FlowsheetSolver.Progress heard = new FlowsheetSolver.Progress() {
                @Override public void calculation(int pass, int passes, String unit) {
                }

                @Override public void start(Report.Start start) {
                    starts.add(start);
                }
            };
            var warm = new AtomicInteger();
            var next = FlowsheetEngine.run(SAMPLE, SheetFixture.CATALOG, warm::incrementAndGet, ONE, heard);
            assertEquals(FlowsheetRun.Status.STEADY, next.status(), () -> "log " + next.log());
            assertEquals(Report.Start.LAST, starts.getFirst(), "its first solve starts where the steady run's ended");
            double flow = 0, temperature = 0;
            for (var id : ONE.streams().keySet()) {
                var a = ONE.streams().get(id);
                var b = next.streams().get(id);
                if (a.empty() && b.empty()) continue;
                // The tower's makeup closes its basin on the cold water tear (D7 of batch 2026-12-10-test-world-utilities), so it
                // carries that tear's closure, which the flow tolerance reads on the circulation: its scale is the circulation's
                // (measured 0.0244 kg/s on 724, 3.4e-5; 1.3e-3 of the makeup's own 18.4 kg/s).
                double scale = id.equals("MAKEUP WATER") ? ONE.streams().get("cold water").mass() : a.mass();
                flow = Math.max(flow, Math.abs(b.mass() - a.mass()) / Math.max(scale, 1e-9));
                temperature = Math.max(temperature, Math.abs(b.temperature() - a.temperature()));
            }
            System.out.printf("WARM_START checkpoints=%d cold=%d flow_rel=%.3g temperature_K=%.3g%n", warm.get(), COLD.get(), flow, temperature);
            assertTrue(warm.get() < COLD.get() / 2, () -> warm.get() + " checkpoints against a cold run's " + COLD.get());
            // The band: the warm solve's closure, 0.1 % of a row's own scale, and ten times the loop's 0.01 K (measured 4e-7 and 2e-5 K).
            assertTrue(flow < 1e-3, "flow moved by " + flow);
            assertTrue(temperature < .1, "temperature moved by " + temperature + " K");

            starts.clear();
            var probe = FlowsheetEngine.run(SAMPLE, SheetFixture.CATALOG, () -> {
                if (!starts.isEmpty()) throw new java.util.concurrent.CancellationException();
            }, ONE.cold(), heard);
            assertEquals(FlowsheetRun.Status.STOPPED, probe.status());
            assertEquals(List.of(Report.Start.LEARNED), starts, "Stop's cold copy starts the column from the learned start");
        }

        @Test
        void solveAloneHoldsAColumnOnTheStreamItHas() throws InterruptedException {
            var runner = new SimulatorRunner(() -> SheetFixture.CATALOG);
            var editor = SheetFixture.editor(SAMPLE);
            // The steady sample as a block hands it back: Solve alone reads its streams from the last run, which this is.
            assertSame(SAMPLE, editor.sheet());
            runner.restore(new SimulatorHost.Finished(SAMPLE, ONE, 1));
            var ran = runner.last();
            assertSame(ONE, ran.run());
            var json = editor.unit("T-101").params().json().deepCopy();
            json.addProperty("reflux", json.get("reflux").getAsDouble() * 1.05);
            assertTrue(editor.setParams("T-101", new Params(json), null));
            var door = new SheetContext(editor, SheetState.of(editor.sheet(), ran), SheetUnits.DEFAULT, new SheetFixture.Texts(), SheetFixture.M, SheetFixture.FLUIDS, new SimulatorHost() {
                @Override public SimulatorRunner runner() {
                    return runner;
                }
            }, List.of());
            var solve = ColumnDoors.door(door, "T-101", new Door.View()).footer().stream().filter(b -> b.key().equals("solve")).findFirst().orElseThrow();
            assertTrue(door.state().stale("charge"), "in a loop the edit greys the column's own feed");
            assertTrue(solve.active(), () -> "and it still has that stream: " + solve.hint());
            runner.alone(editor.sheet(), "T-101");
            ended();
            var alone = runner.last();
            assertEquals(FlowsheetRun.Status.STEADY, alone.alone().status(), () -> String.valueOf(alone.alone().why()));
            var state = SheetState.of(editor.sheet(), alone);
            assertFalse(state.stale("T-101"));
            assertFalse(state.stale("KERO"), "its products are known");
            assertTrue(state.stale("RESIDUE"), "what follows has not run on them");
            assertTrue(state.stale("E-101"), "nor has the loop back to it");
            assertTrue(state.stale("charge"), "its feed is on that loop, and held as it was");
            assertFalse(state.steady());
            assertEquals(ran.run().streams().get("charge").temperature(), alone.run().streams().get("charge").temperature(), "held");
            assertNotEquals(ran.run().streams().get("NAPHTHA").total(), alone.run().streams().get("NAPHTHA").total(), "the door's new reflux took");
            assertNotNull(alone.run().reports().get("T-101").display(), "the door's Results pages read it");
        }
    }

    /**
     * S1's gate on a real steady run of the sample (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} section 5), a slow gate:
     * the 22 lines on the sheet take the run's bore, count and deciding limit, on the service the plan's rule gives. Its ten member
     * lines (Overhead, Receiver out, Pump out, Reflux, the PA draws and returns) stay for S3, which owns the circulation they need.
     *
     * <p>Since batch 2026-11-24-test-world-desalter the sample is the test world's crude unit: storage crude at 1.5 bar, two preheat
     * coolers, the startup heater H-102, the wash tee M-101 and the desalter V-101, then PA 3's cooler, E-101 and H-101 straight to
     * the column. The table is that run's. Before it the sample's 21 lines held the probe's {@code sizing-sample.tsv} (S-1 to S-10,
     * CWS and CWR, a feed valve and a residue air cooler).
     */
    @Nested
    class LineSizingSampleTest {
        /**
         * A line of {@code sizing-sample.tsv}.
         *
         * @param drop bar/100 m
         */
        private record Probe(String line, Service service, double bore, int runs, Limit decides, Lamp lamp, double drop) {
            Probe(String line, Service service, double bore, Limit decides, double drop) {
                this(line, service, bore, 1, decides, Lamp.GREEN, drop);
            }
        }

        private static final List<Probe> PROBE = List.of(new Probe("CRUDE", Service.SUCTION_BOILING, .5, Limit.SUCTION_BOILING_SPEED, .021),
                new Probe("crude 1", Service.LIQUID, .3, Limit.LIQUID_SPEED, .243), new Probe("crude 2", Service.LIQUID, .3, Limit.LIQUID_SPEED, .201),
                // D7 (batch 2026-11-24-test-world-desalter, "S1 two ports"): M-101 and "warmed crude" gone; "desalter feed" runs
                // from H-102 into V-101's crude inlet and carries no wash water (0.094 before, with it).
                new Probe("crude 3", Service.LIQUID, .35, Limit.LIQUID_SPEED, .086), new Probe("H-102 preheat", Service.LIQUID, .35, Limit.LIQUID_SPEED, .086),
                new Probe("desalter feed", Service.LIQUID, .35, Limit.LIQUID_SPEED, .086), new Probe("desalted crude", Service.LIQUID, .35, Limit.LIQUID_SPEED, .086),
                new Probe("WASH WATER", Service.SUCTION_COLD, .15, Limit.SUCTION_COLD_SPEED, .016), new Probe("wash", Service.WATER, .1, Limit.WATER_SPEED, .123),
                new Probe("BRINE", Service.WATER, .1, Limit.WATER_SPEED, .114), new Probe("crude 4", Service.LIQUID, .35, Limit.LIQUID_SPEED, .085),
                new Probe("crude 5", Service.LIQUID, .35, Limit.LIQUID_SPEED, .086), new Probe("H-101 preheat", Service.TWO_PHASE, .4, Limit.TWO_PHASE_MOMENTUM, .154),
                // Batch 2026-12-11-crude-heater-outlet (H-101's coils leave at 2.9 bar): the crossover 0.35 m, 0.161, and the charge 0.6 m,
                // 0.085, before; the bottoms 0.010 and the residue 0.187 before; the tower loop below moved with the circulation, 723.8 to
                // 812.1 kg/s: cold water 0.6 m, 0.025, cooling water 0.6 m, 0.093, warm water 0.042, makeup 0.078, the tower's blowdown
                // 0.075 m on WATER_DROP, 0.448; the offgas 0.072 on GAS_DROP, the naphtha 0.184, the water 0.286 and the AGO 0.008 before.
                new Probe("charge", Service.TWO_PHASE, .8, Limit.TWO_PHASE_MOMENTUM, .050),
                new Probe("bottoms", Service.DRAW, .45, Limit.DRAW_SPEED, .009), new Probe("RESIDUE", Service.LIQUID, .25, Limit.LIQUID_SPEED, .181),
                // The plant's own utilities (D6, D7 of batch 2026-12-10-test-world-utilities): two shell boilers into the column's
                // steam, saturated (STEAM_SUPERHEATED at 0.096 while a typed feed brought it at 533.15 K), and the tower loop. The
                // basin's water, which carries air, reads as a boiling suction: 812 kg/s takes two runs of 0.7 m, yellow on the one-run row.
                // Batch 2026-12-11-boiler-one-pressure (one drum pressure): the drums at 5.2 bar blow down to 5.0 bar, so the blowdown
                // hardly flashes (it flashed from 10.2 bar to 5 bar before) and runs under 3 m/s in the least bore: yellow, green before; 0.074 bar/100 m, 0.718 before.
                new Probe("BOILER FEED 1", Service.WATER, .075, Limit.WATER_SPEED, .080), new Probe("B-101 steam", Service.STEAM_SATURATED, .2, Limit.STEAM_SATURATED_SPEED, .151),
                new Probe("BLOWDOWN 1", Service.TWO_PHASE, .025, 1, Limit.TWO_PHASE_SPEED, Lamp.YELLOW, .074), new Probe("BOILER FEED 2", Service.WATER, .075, Limit.WATER_SPEED, .080),
                new Probe("B-102 steam", Service.STEAM_SATURATED, .2, Limit.STEAM_SATURATED_SPEED, .151), new Probe("BLOWDOWN 2", Service.TWO_PHASE, .025, 1, Limit.TWO_PHASE_SPEED, Lamp.YELLOW, .074),
                new Probe("STEAM", Service.STEAM_SATURATED, .3, Limit.STEAM_SATURATED_SPEED, .074),
                new Probe("cold water", Service.SUCTION_BOILING, .7, 2, Limit.LINE_RUNS, Lamp.YELLOW, .014), new Probe("cooling water", Service.WATER, .7, Limit.WATER_SPEED, .053),
                new Probe("warm water", Service.WATER, .7, Limit.WATER_SPEED, .053), new Probe("MAKEUP WATER", Service.WATER, .15, Limit.WATER_SPEED, .098),
                new Probe("TOWER BLOWDOWN", Service.WATER, .1, Limit.WATER_SPEED, .132), new Probe("OFFGAS", Service.GAS, .2, Limit.GAS_SPEED, .063),
                new Probe("NAPHTHA", Service.LIQUID, .1, Limit.LIQUID_SPEED, .225), new Probe("WATER", Service.WATER, .075, Limit.WATER_DROP, .287),
                new Probe("KERO", Service.DRAW, .25, Limit.DRAW_SPEED, .008), new Probe("DIESEL", Service.DRAW, .25, Limit.DRAW_SPEED, .012),
                new Probe("AGO", Service.DRAW, .2, Limit.DRAW_SPEED, .009));

        @Test
        void theSheetsLinesEqualTheProbes() {
            var sheet = Sample.SHEET;
            var run = Sample.RUN;
            assertEquals(FlowsheetRun.Status.STEADY, run.status());
            assertEquals(sheet.streams().size(), PROBE.size(), "every line on the sheet");
            var thermo = Sample.THERMO;
            var scratch = new MixtureViscosity.Workspace();
            MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
                for (var probe : PROBE) {
                    var stream = stream(sheet, probe.line());
                    var flow = run.streams().get(stream.id());
                    var service = Service.of(flow, Service.Ends.of(sheet, stream), thermo, null);
                    var line = LineSizing.Line.of(flow, service, DesignBasis.DEFAULT, thermo, PipeSizes.MAX_BORE, null, scratch);
                    var choice = LineSizing.auto(line);
                    var size = choice.size();
                    var closest = choice.rating().closest();
                    assertEquals(probe.service(), service, probe.line());
                    assertEquals(probe.bore(), size.bore(), probe.line());
                    assertEquals(probe.runs(), size.runs(), probe.line());
                    assertEquals(probe.decides(), closest.limit(), probe.line());
                    assertEquals(probe.lamp(), choice.rating().lamp(), probe.line());
                    assertEquals(probe.drop(), LineSizing.drop(line, size, 100), .0006, probe.line() + ": the table holds three places");
                }
                return null;
            });
        }

        private static Flowsheet.Stream stream(Flowsheet sheet, String name) {
            for (var stream : sheet.streams()) if (stream.name().equals(name)) return stream;
            throw new AssertionError(name);
        }
    }

    /**
     * S2's gate on a real steady run of the sample (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} section 4), a slow gate: the
     * sheet's units take the run's size and closest limit. T-101 and its ten members (the condenser, the receiver, the reflux pump,
     * three pumparound coolers and their pumps, and the member lines) are S3's, in {@link ColumnSizingSampleTest}.
     *
     * <p>Since batch 2026-11-24-test-world-desalter the sample is the test world's crude unit, and every value is that run's. P-102
     * is the wash pump and V-101 the desalter; H-102, the startup heater, is idle in the steady run and takes no size. H-101's spare
     * reads the desalter's path to the column's feed. The old sample's feed valve V-101, residue air cooler E-102 and diesel pump
     * P-102 have no counterpart.
     */
    @Nested
    class UnitSizingSampleTest {
        /** Probe values stand in the table's printed places. */
        private static final double TENTH = .05, ONE = .5, HUNDREDTH = .005;

        private static SheetSizing.Sized alone;
        private static FlowsheetRun run;
        private static FlowThermo thermo;
        private static Flowsheet sheet;

        @BeforeAll
        static void sizeTheSample() {
            sheet = Sample.SHEET;
            run = Sample.RUN;
            assertEquals(FlowsheetRun.Status.STEADY, run.status());
            thermo = Sample.THERMO;
            alone = Sized.PASS;
        }

        /** Heat that a mean capacity would spread evenly, on a stream whose capacity rises: the upper half of its range holds more. */
        private static void itsCapacityRises(String stream, double high, double low) {
            var flow = run.streams().get(stream);
            MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
                double top = thermo.atTemperature(high, flow.pressure(), flow.amountsView(), flow.solids()).enthalpy(), middle = thermo.atTemperature((high + low) / 2, flow.pressure(), flow.amountsView(), flow.solids()).enthalpy();
                double bottom = thermo.atTemperature(low, flow.pressure(), flow.amountsView(), flow.solids()).enthalpy();
                assertTrue(top - middle > 1.05 * (middle - bottom), stream);
                return null;
            });
        }

        private static double read(Rating rating, Limit limit) {
            return rating.reading(limit).value();
        }

        private static void closest(Rating rating, Limit limit) {
            assertEquals(Lamp.GREEN, rating.lamp());
            assertSame(limit, rating.closest().limit());
        }

        @Test
        void p101() {
            var unit = alone.units().get("P-101");
            // Auto takes the smallest bore whose rated flow holds the design flow with its 20 % spare (PUMP_DRIVE_FLOW_REVIEW.md,
            // option B): 876 m³/h, so 0.35 m (1039 m³/h) at 70 % of it; it took 0.30 m (763 m³/h) at 96 % before.
            assertEquals(new PumpSizing.Size(.35), unit.size());
            closest(unit.rating(), Limit.PUMP_RATED);
            assertEquals(70.3, read(unit.rating(), Limit.PUMP_RATED), ONE);
            assertEquals(730, read(unit.rating(), Limit.PUMP_FLOW), ONE);
            assertEquals(212.3, read(unit.rating(), Limit.PUMP_HEAD), ONE, "204.0 at 18.8 bar before P-101 took its 20 % spare at 19.5 bar (WP7 step 1 of batch 2026-11-27-port-lines-and-desalter-unit); 171 before the charge pump's outlet rose to 18.8 bar (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 71 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter): the crude stands in storage at 1.5 bar, not 8");
            assertEquals(11.03, read(unit.rating(), Limit.PUMP_NPSH), TENTH, "a feed stands at grade, so no height is missing; 87.39 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
        }

        /** P-102 pumps the wash water from its generator's 4 bar to the charge's 16 bar, 5 % of the crude by mass. */
        @Test
        void p102PumpsTheWashWater() {
            var unit = alone.units().get("P-102");
            assertEquals(new PumpSizing.Size(.065), unit.size(), "65 mm (batch 2026-12-04-test-world-pump-control, owner P2); 50 mm before, the least bore");
            assertEquals(Lamp.GREEN, unit.rating().lamp(), "yellow before: 50 mm ran it at 149.3 %, over the lamp's 120 %");
            assertEquals(88.3, read(unit.rating(), Limit.PUMP_RATED), ONE, "149.3 at 50 mm before");
            assertEquals(31.65, read(unit.rating(), Limit.PUMP_FLOW), TENTH);
            assertEquals(122.7, read(unit.rating(), Limit.PUMP_HEAD), ONE);
            assertEquals(40.49, read(unit.rating(), Limit.PUMP_NPSH), TENTH, "cold water at 4 bar");
        }

        /**
         * E-101 heats the desalted crude, past PA 3's cooler, on the column's bottoms. Auto takes the least surface that holds 1.2 ×
         * the dirty need on the services' design deposit. Before batch 2026-11-24-test-world-desalter it heated S-4 from the old
         * sample's three coolers: a 2.00 m shell with 6 m tubes, 1800 m² on a need of 1416.1.
         */
        @Test
        void e101() {
            var unit = alone.units().get("E-101");
            assertEquals(new ExchangerSizing.Size(false, 1, 1.25, 12), unit.size(), "1.50 × 9 m before " + W + "; 2.00 × 6 m before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            closest(unit.rating(), Limit.EXCHANGER_SURFACE);
            var surface = unit.rating().reading(Limit.EXCHANGER_SURFACE);
            assertEquals(1406.25, surface.value(), ONE, "1518.75 before " + W + "; 1800 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            assertEquals(1167.6, surface.low(), ONE, "the curves' surface on the design deposit, FOULED on both sides; 1160.8 before " + H + "; 1203.4 before " + W + "; 1202.7 before (heat: P-101's extra 15.4 kW of shaft work at 19.5 bar warms the crude 0.040 K ahead of V-101, WP7 step 1 of batch 2026-11-27-port-lines-and-desalter-unit); 1197.4 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 1416.1 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            assertEquals(468.9, probesSurface(), ONE, "one LMTD at U 1000, from the same streams; 466.8 before " + H + "; 485.5 before " + W + "; 483.5 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 575.0 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            assertEquals(75.92, read(unit.rating(), Limit.EXCHANGER_HOT_END), TENTH, "73.74 before " + H + "; 75.42 before " + W + "; 75.08 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(41.19, read(unit.rating(), Limit.EXCHANGER_COLD_END), TENTH, "41.37 before the charge pump's heat (0.16 K at V-101) and V-101's set (0.04 K) warmed the crude (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(41.18, read(unit.rating(), Limit.EXCHANGER_APPROACH), TENTH, "41.36 before the charge pump's heat (0.16 K at V-101) and V-101's set (0.04 K) warmed the crude (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(20.4, read(unit.rating(), Limit.EXCHANGER_OVER_NEED), ONE, "21.1 before " + H + "; 26.3 on 1.50 × 9 m before " + W + "; 26.8 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 27.1 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            var drops = unit.rating().readings().stream().filter(reading -> reading.limit() == Limit.EXCHANGER_DROP_LIQUID).toList();
            assertEquals(.481, drops.get(0).value(), HUNDREDTH, "the tube side; 0.197 on 1.50 × 9 m before " + W + "; 0.050 on 2.00 × 6 m before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            assertEquals(.186, drops.get(1).value(), HUNDREDTH, "the shell side; 0.192 before " + H + "; 0.077 on 1.50 × 9 m before " + W + "; 0.019 on 2.00 × 6 m before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
        }

        /**
         * D13 of batch 2026-11-16-fouling-corrosion: a liquid's film follows its viscosity, conductivity and heat capacity, so E-101's
         * clean need on the crude and the bottoms rises above the reference film's, and the same design deposit weighs less against
         * it. The sizing's dirty need is this clean curve behind the services' design deposits.
         */
        @Test
        void theViscousFilmRaisesTheCleanNeeds() {
            MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
                var s = run.streams();
                double flow = DesignBasis.DEFAULT.designFlow();
                var standard = com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.standard(thermo);
                var crudeIn = s.get("crude 4"); var crudeOut = s.get("crude 5"); var residueIn = s.get("bottoms"); var residueOut = s.get("RESIDUE");
                var hot = com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating.side(thermo, residueIn, crudeIn.temperature(), residueIn.temperature()).at(flow);
                var cold = com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating.side(thermo, crudeIn, crudeIn.temperature(), residueIn.temperature()).at(flow);
                double duty = Math.abs(crudeOut.enthalpy() - crudeIn.enthalpy()) * flow;
                double clean = com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating.rate(hot, cold, duty).area();
                double dirty = com.wormzjl.icheme.science.flowsheet.unit.ExchangerRating.rate(hot.fouled(com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.designFouling(standard, residueIn, residueOut, thermo)),
                        cold.fouled(com.wormzjl.icheme.science.flowsheet.metallurgy.SheetMetallurgy.designFouling(standard, crudeIn, crudeOut, thermo)), duty).area();
                assertEquals(alone.units().get("E-101").rating().reading(Limit.EXCHANGER_SURFACE).low(), dirty, 1e-9 * dirty, "the sizing's need is this one");
                assertEquals(702.7, clean, .5, "E-101 clean; 697.7 before " + H + "; 721.3 before " + W + "; 718.0 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
                assertTrue(clean < dirty, "E-101 clean " + clean);
                System.out.printf(Locale.ROOT, "D13 NEEDS\tE-101 clean %.1f dirty %.1f factor %.3f%n", clean, dirty, dirty / clean);
                return null;
            });
        }

        private static double probesSurface() {
            var s = run.streams();
            double hotIn = s.get("bottoms").temperature(), hotOut = s.get("RESIDUE").temperature(), coldIn = s.get("crude 4").temperature(), coldOut = s.get("crude 5").temperature();
            double a = hotIn - coldOut, b = hotOut - coldIn;
            return 1.1 * (s.get("bottoms").enthalpy() - s.get("RESIDUE").enthalpy()) / (1000 * (a - b) / Math.log(a / b));
        }

        @Test
        void e101KeptOneStepDownIsRatedByTheSameRule() {
            var kept = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> SheetSizing.pass(sheet, run, thermo,
                    new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of("E-101", new SheetSizing.UnitEntry(new ExchangerSizing.Size(false, 1, .75, 6), null, null, false))))).units().get("E-101");
            assertEquals(new ExchangerSizing.Size(false, 1, .75, 6), kept.size());
            assertEquals(Lamp.RED, kept.rating().lamp());
            assertSame(Limit.EXCHANGER_SURFACE, kept.rating().closest().limit());
            assertEquals(253, read(kept.rating(), Limit.EXCHANGER_SURFACE), ONE);
            var drops = kept.rating().readings().stream().filter(reading -> reading.limit() == Limit.EXCHANGER_DROP_LIQUID).toList();
            assertEquals(1.81, drops.get(0).value(), HUNDREDTH, "1.80 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter); 1.51 before surface coking (WP4s) narrowed the crude's tubes less (FOULED, not 0.00045 hot crude); 1.76 before the halved end deposits (D14) narrowed the tubes less; 1.29 before O4's crude viscosity; 1.31 before the design deposit (WP5 of batch 2026-11-16-fouling-corrosion) narrowed the tubes");
            assertEquals(Lamp.YELLOW, drops.get(0).lamp());
            assertEquals(.557, drops.get(1).value(), HUNDREDTH, "0.576 before " + H + "; 0.568 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter); 0.552 before surface coking (WP4s); 0.715 before the halved end deposits (D14) narrowed the residue's side less; 0.41 before O4's crude viscosity, 0.44 before condenser carry-over (E31); 0.432 before the design deposit (WP5) narrowed the residue's side");
        }

        /**
         * S4c: the bare duty sets the type and the one cabin; the spare sets the size, the least that holds 1.2 × the bare duty.
         * The cabin's spare is the desalter's path's, to H-101's set outlet: what its pass valves take of the charge pump's pressure (to the column's feed before batch 2026-12-11-crude-heater-outlet).
         * Before batch 2026-11-24-test-world-desalter: 11.0 × 45 m on 96.6 MW, a bare 80.39, and the spare of P-101's path to the
         * old feed valve's set outlet.
         */
        @Test
        void h101TakesACabin() {
            var unit = alone.units().get("H-101");
            assertEquals(new HeaterSizing.Size(UnitType.CABIN_HEATER, 1, 12, 48), unit.size());
            closest(unit.rating(), Limit.HEATER_DUTY);
            var duty = unit.rating().reading(Limit.HEATER_DUTY);
            assertEquals(112.7, duty.value(), TENTH);
            assertEquals(88.70, duty.low(), TENTH, "84.12 before " + H + ", H-101 firing 76.48 MW, not 80.64; 82.75 before " + W + ", H-101 firing 76.48 MW, not 75.21; 81.78 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(path("V-101").spare(), read(unit.rating(), Limit.HEATER_SPARE), 0, "its path's spare, to H-101's set (to T-101's feed before " + H + ")");
            assertTrue(path("V-101").set());
            assertEquals("H-101", path("V-101").end(), "T-101 before " + H);
            assertEquals("H-101", path("V-101").taker(), "the pass valves take the rest");
        }

        /**
         * V-101, the desalter, settles the wash water out of the warm crude: Auto takes the least plan area whose oil layer settles
         * to a number of 15, in the band's 110 to 150 °C, on 5 % wash water. P-101's path ends at its inlet, which holds no set
         * pressure, and the desalter's own path runs on to H-101's set outlet.
         */
        @Test
        void v101SettlesTheWashWater() {
            var unit = alone.units().get("V-101");
            assertEquals(new com.wormzjl.icheme.science.flowsheet.sizing.DesalterSizing.Size(4.5, 11), unit.size());
            closest(unit.rating(), Limit.DESALTER_SETTLE);
            assertEquals(15.14, read(unit.rating(), Limit.DESALTER_SETTLE), HUNDREDTH, "15.13 before the charge pump's heat (0.16 K at V-101) and V-101's set (0.04 K) warmed the crude (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(122.36, read(unit.rating(), Limit.DESALTER_COLD), TENTH, "122.3 before (heat: P-101's extra 15.4 kW of shaft work at 19.5 bar warms the crude 0.040 K ahead of V-101, WP7 step 1 of batch 2026-11-27-port-lines-and-desalter-unit); 122.1 before the charge pump's heat (0.16 K at V-101) and V-101's set (0.04 K) warmed the crude (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(4.955, read(unit.rating(), Limit.DESALTER_WASH_LOW), HUNDREDTH);
            assertEquals(21.86, read(unit.rating(), Limit.DESALTER_POWER), TENTH, "21.79 before the charge pump's heat (0.16 K at V-101) and V-101's set (0.04 K) warmed the crude (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(35.32, unit.rating().reading(Limit.DESALTER_POWER).high(), TENTH, "the transformer's rating");
            var readings = run.reports().get("V-101").readings();
            assertEquals(.901, readings.get("salt_removed"), .001);
            assertEquals(.01307, readings.get("chloride_removed"), 1e-5);
            assertTrue(path("P-101").set(), "V-101 holds its own set (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertNull(path("P-101").taker());
            assertEquals("V-101", path("P-101").end());
        }

        /**
         * H-102, the startup heater, fires the crude to 130 °C while the column is cold. In the steady run the coolers bring the
         * crude to it at 131.4 °C, over its set outlet: it burns nothing, says so, and takes no size.
         */
        @Test
        void h102IdlesInTheSteadyRun() {
            var unit = alone.units().get("H-102");
            assertNull(unit.size());
            assertEquals(Lamp.NONE, unit.rating().lamp());
            assertEquals(0, heaterDuty(run, "H-102"), 1e-3);
            assertTrue(heaterNotes(run, "H-102").stream().anyMatch(note -> note.key().equals("heater.cools")), () -> heaterNotes(run, "H-102").toString());
            assertTrue(run.streams().get("crude 3").temperature() > com.wormzjl.icheme.testworld.CrudeUnitPlant.STARTUP_OUTLET);
        }

        private static com.wormzjl.icheme.science.flowsheet.sizing.PressurePath path(String start) {
            return alone.paths().stream().filter(path -> path.start().equals(start)).findFirst().orElseThrow();
        }

        /** The plan's what-if: the sample has no storage tile, so each product stands for the liquid one would hold. */
        private static TankSizing.Load tile(String stream) {
            return MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> TankSizing.Load.of(run.streams().get(stream), FlowStream.empty(thermo.axis().size()), null, DesignBasis.DEFAULT, thermo));
        }

        @Test
        void theUnstabilisedNaphthaTakesASphereAndTheResidueARoof() {
            var naphtha = tile("NAPHTHA");
            // W5 D1 of batch 2026-11-11-aqueous-solvents: the column flashes on the network's derived pairs, so the receiver's naphtha is again at the network's bubble point of its own drum (2.3186 while the column
            // flashed on the authored matrix and the network on the derived pairs, W3b).
            assertEquals(2.2989, naphtha.bubble(), 2.2989 * .0005, "both bisect to a ratio of 1.0005, from other bounds; 2.3186 with the column on the authored matrix (W3b to W5a)");
            assertEquals(new TankSizing.Size(UnitType.SPHERE, 1, 15, 1), TankSizing.auto(naphtha, null).size(), "14 m before " + H + "; 15 m before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter); 17 m on Tia Juana; the medium grade makes less naphtha (O3); 14 m before condenser carry-over (E31)");
            var residue = tile("RESIDUE");
            assertEquals(.0191, residue.bubble(), .0005, "the residue's bubble pressure at its 200 °C; 0.0214 before " + H + "; under 0.015 on the old sample's residue, cooled to 45 °C");
            assertEquals(new TankSizing.Size(UnitType.FLOATING_ROOF, 1, 31, 19), TankSizing.auto(residue, null).size(), "30 × 18 m on the old sample's residue, cooled to 45 °C");
        }

        @Test
        void everyLineStandsSizedInSheetOrder() {
            assertEquals(sheet.streams().stream().map(Flowsheet.Stream::id).toList(), alone.lines().keySet().stream().limit(34).toList(), "the block's member lines come after (23 before the plant's own utilities, D6 of batch 2026-12-10-test-world-utilities; 21 with the heaters' coils in series; 22 before M-101 left the sample)");
            assertEquals(.8, alone.lines().get("charge").size().bore(), "0.6 m before " + H);
            assertEquals(Lamp.GREEN, alone.lines().get("charge").rating().lamp());
        }

        @Test
        void stopReachesItBetweenItems() {
            var asked = new AtomicInteger();
            var stopping = new FlowThermo(SheetFixture.FLUIDS.model(), SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
                if (asked.incrementAndGet() == 5) throw new CancellationException();
            });
            MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> assertThrows(CancellationException.class, () -> SheetSizing.pass(sheet, run, stopping, SheetSizing.Entries.DEFAULT)));
        }
    }

    /**
     * S3's gate on a real steady run of the sample (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} sections 3.4 to 3.6 and 4),
     * a slow gate: T-101 by real solves at its trial diameters, its ten members and ten member lines against the probe's
     * {@code sizing-sample.tsv}, Stop inside a trial, and the re-run at a new diameter. Since batch 2026-11-24-test-world-desalter
     * the sample is the test world's crude unit and the values are its run's; the old sample's diesel pump P-102 has no counterpart.
     *
     * <p>Floods carry a tolerance of 0.5 % of flood: the column's learned start and hydraulic correction run on wall-clock budgets, which can
     * move the last digits on a loaded machine, and no gate here measures time.
     */
    @Nested
    class ColumnSizingSampleTest {
        private static final double FLOOD = .5, ONE = .5, HUNDREDTH = .005, TENTH = .05;
        private static final String T = "T-101";

        private static Flowsheet sheet;
        private static FlowsheetRun run;
        private static FlowThermo thermo;
        private static SheetSizing.Sized sized;

        @BeforeAll
        static void sizeTheSample() {
            sheet = Sample.SHEET;
            run = Sample.RUN;
            assertEquals(FlowsheetRun.Status.STEADY, run.status());
            thermo = Sample.THERMO;
            sized = Sized.PASS;
            for (var e : sized.units().entrySet()) System.out.println("UNIT\t" + e.getKey() + "\t" + e.getValue().size() + "\t" + text(e.getValue().rating()));
            for (var e : sized.lines().entrySet()) System.out.println("LINE\t" + e.getKey() + "\t" + e.getValue().line().service() + "\t" + e.getValue().size() + "\t" + text(e.getValue().rating()));
        }

        private static SheetSizing.Sized size(Flowsheet sheet, FlowsheetRun run, FlowThermo thermo, SheetSizing.Entries entries) {
            return MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> SheetSizing.pass(sheet, run, thermo, entries));
        }

        private static String text(Rating rating) {
            var out = new StringBuilder(rating.lamp().toString());
            for (var r : rating.readings()) out.append(String.format(Locale.ROOT, " %s=%.4g[%.4g,%.4g]", r.limit(), r.value(), r.low(), r.high()));
            return out.toString();
        }

        private static SheetSizing.SizedUnit unit(String member) {
            return sized.units().get(SheetSizing.member(T, member));
        }

        private static SheetSizing.SizedLine line(String member) {
            return sized.lines().get(SheetSizing.member(T, member));
        }

        private static double read(Rating rating, Limit limit) {
            return rating.reading(limit).value();
        }

        private static void closest(Rating rating, Limit limit) {
            assertEquals(Lamp.GREEN, rating.lamp(), () -> text(rating));
            assertSame(limit, rating.closest().limit(), () -> text(rating));
        }

        @Test
        void theColumnTakesEightMetres() {
            var column = sized.units().get(T);
            assertEquals(8.0, ((ColumnSizing.Size) column.size()).diameter(), "7.5 m before " + H + "; 8.0 m before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            closest(column.rating(), Limit.COLUMN_FLOOD);
            assertEquals(74.19, read(column.rating(), Limit.COLUMN_FLOOD), FLOOD, "78.54 on 7.5 m before " + H + "; 77.26 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 70.7 on 8.0 m before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            assertEquals(40, read(column.rating(), Limit.COLUMN_TRAYS));
        }

        @Test
        void sevenMetresFloodsPastTheShould() {
            var size = ((ColumnSizing.Size) sized.units().get(T).size());
            var kept = size(sheet, run, thermo, new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of(T, new SheetSizing.UnitEntry(new ColumnSizing.Size(7.0, size.layout()), null, null, false))));
            var rating = kept.units().get(T).rating();
            assertEquals(Lamp.YELLOW, rating.lamp(), () -> text(rating));
            assertEquals(96.2, read(rating, Limit.COLUMN_FLOOD), FLOOD, "89.8 before " + H + "; 88.7 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 80.3 on 7.5 m against 8.0 m before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            assertEquals(1, read(rating, Limit.COLUMN_SOLVES));
            // At one traffic flood goes as one over the area: 74.19 × (8 / 7)² is 96.9 (77.26 × (7.5 / 7)² was 88.7 on 7.5 m before
            // batch 2026-12-11-crude-heater-outlet, H-101's coils leave at 2.9 bar).
            assertEquals(read(sized.units().get(T).rating(), Limit.COLUMN_FLOOD) * 64 / 49, read(rating, Limit.COLUMN_FLOOD), 1);
        }

        /**
         * The probe's 3 × 1.25 × 4 m rested on the top tray's vapour flashed by the world at V3's temperature, 19 % of it liquid and so
         * denser; that inlet holds less heat than V3's condenser takes out. Heated back by that duty, the inlet is the gas the column
         * sends, faster through the shell. Auto enlarges shells before adding them, retaining excess surface as an advisory.
         * A kept size stands at its door's count (S3b): the probe's
         * shells on a door of three, and the same size on a door of one, which is short of surface. On the medium crude grade (O3 of
         * batch 2026-11-04-open-thermo-data) with condenser carry-over (E31 of that batch) the condenser takes less: one crossflow
         * shell of 2.00 × 6 m on the curves' 509 m² (2.25 × 7 m on 781 m² on Tia Juana), and the widest single standard shell,
         * 2.50 × 8 m, now meets the gas drop too; Auto's crossflow shell is the least surface that meets every limit.
         * Since the condenser sizes on its services' design deposit (WP5 of batch 2026-11-16-fouling-corrosion) the curves need
         * 766 m², not 509: Auto's shell stands, and the probe's three shells, 1406 m², now hold 83 % over the need, under the 100 %
         * advisory, so they rate GREEN, not YELLOW. Since the end deposits are half the TEMA anchors (D14 of that batch) the curves
         * need 640 m², not 766, a design factor of 1.26 on the clean 509: Auto's shell stands, and the probe's three shells hold
         * 118 % over the need, over the 100 % advisory again, so they rate YELLOW. Since the liquid film follows conductivity and
         * heat capacity (D15 of that batch) the cooling water's film is 5000 W/m²K, not 2000: the curves need 424 m², not 640.
         * Auto's shell stands. The door's one 1.25 × 4 m shell, 469 m², now holds its 432 m² and rates YELLOW on its drops, not RED.
         */
        @Test
        void theCondenserIsSetByItsShellDrop() {
            var condenser = unit("condenser");
            assertEquals(new ExchangerSizing.Size(false, 1, 2.25, 7, com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW), condenser.size(), "qualify scale-up before scaling out; on the tower's reference water, 864 kg/s; 2.0 × 6 m before " + H);
            assertEquals(Lamp.YELLOW, condenser.rating().lamp());
            assertTrue(condenser.rating().reading(Limit.EXCHANGER_DROP_GAS).met());
            assertTrue(condenser.rating().reading(Limit.EXCHANGER_DROP_LIQUID).met());
            assertTrue(condenser.rating().reading(Limit.EXCHANGER_SURFACE).met());
            assertFalse(condenser.rating().reading(Limit.EXCHANGER_OVER_NEED).met());
            assertEquals(404.9, condenser.rating().reading(Limit.EXCHANGER_SURFACE).low(), 8, "386.2 before " + H + "; 423.9 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter); 640 before the conductive film (D15); 766 before the halved end deposits (D14); 509 before the design deposit (WP5)");
            assertTrue(condenser.rating().reading(Limit.EXCHANGER_SURFACE).value() >= 1.2*condenser.rating().reading(Limit.EXCHANGER_SURFACE).low());
            var single = new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of(SheetSizing.member(T, "condenser"), new SheetSizing.UnitEntry(new ExchangerSizing.Size(false, 1, 2.5, 8), null, null, false)));
            var singleRating = size(sheet, run, thermo, single).units().get(SheetSizing.member(T, "condenser")).rating();
            assertTrue(singleRating.reading(Limit.EXCHANGER_DROP_GAS).met(), "the widest single standard shell meets the drop on the medium crude; it lost too much on Tia Juana");
            var probe = new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of(SheetSizing.member(T, "condenser"), new SheetSizing.UnitEntry(new ExchangerSizing.Size(false, 3, 1.25, 4), null, null, false)));
            var three = size(door(sheet, json -> json.addProperty("condenser_units", 3)), run, thermo, probe).units().get(SheetSizing.member(T, "condenser"));
            assertEquals(new ExchangerSizing.Size(false, 3, 1.25, 4), three.size());
            var kept = three.rating();
            assertEquals(Lamp.YELLOW, kept.lamp(), () -> "GREEN before the halved end deposits (D14): " + text(kept));
            assertEquals(.151, read(kept, Limit.EXCHANGER_DROP_GAS), HUNDREDTH, "0.127 before " + H + "; 0.12 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 0.13 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter); over 0.20 on Tia Juana (O3)");
            var one = size(sheet, run, thermo, probe).units().get(SheetSizing.member(T, "condenser"));
            assertEquals(new ExchangerSizing.Size(false, 1, 1.25, 4), one.size(), "the door's one shell");
            assertEquals(Lamp.YELLOW, one.rating().lamp(), () -> "RED, short of surface, before the conductive film (D15): " + text(one.rating()));
        }

        /** The probe held the boot as a cylinder, 7.0 min; the world's boot has its head too, and holds 7.7. The drum is the same. */
        @Test
        void theReceiversBootSetsIt() {
            var receiver = unit("receiver");
            assertEquals(new DrumSizing.Size(UnitType.LYING_DRUM, 4, 10, true), receiver.size());
            closest(receiver.rating(), Limit.DRUM_BOOT_HOLD);
            assertEquals(7.73, read(receiver.rating(), Limit.DRUM_BOOT_HOLD), TENTH, "7.8 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
        }

        /** What the world's flash makes of the top tray's vapour at V3's own temperature: printed for the batch's report. */
        @Test
        void theTopTraysVapourAsTheWorldFlashesIt() {
            var inspection = run.reports().get(T).display().inspection().orElseThrow();
            var top = inspection.nodes().get(1);
            var ids = inspection.input().componentBasis().componentIds();
            var axis = thermo.axis();
            double[] amounts = new double[axis.size()];
            for (int i = 0; i < ids.size(); i++) if (axis.indexOf(ids.get(i)) >= 0) amounts[axis.indexOf(ids.get(i))] += top.vaporFractions().get(i) * top.vaporMolPerSecond();
            amounts[axis.size() - 1] += top.waterVaporMolPerSecond();
            double[] flash = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
                var state = thermo.atTemperature(top.temperatureKelvin(), top.pressurePascal(), amounts, com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY);
                return new double[]{state.mass(), thermo.model().vaporMass(state.state()), TestPhases.waterLiquid(state.state()), state.temperature()};
            });
            var overhead = line("overhead");
            System.out.printf(Locale.ROOT, "TOP\t%.2f K\tvapour %.4f of %.3f kg/s\twater liquid %.4f mol/s\toverhead line %s at %.4g kg/m3%n", flash[3], flash[1], flash[0], flash[2], overhead.line().service(), overhead.line().density());
            assertSame(Service.GAS, overhead.line().service(), "heated back by the condenser's duty, the overhead is a gas in the world too");
        }

        @Test
        void theRefluxPumpRunsNearItsTop() {
            var pump = unit("reflux pump");
            assertEquals(new PumpSizing.Size(.2), pump.size());
            closest(pump.rating(), Limit.PUMP_RATED);
            assertEquals(84.2, read(pump.rating(), Limit.PUMP_RATED), ONE, "76.2 before " + H + "; 74.5 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 78 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter); 119 on Tia Juana; the medium crude grade refluxes less (O3); 74 before condenser carry-over (E31)");
        }

        /**
         * S4c: Auto holds 1.2 × the need where a size can. PA 1 and PA 2 need 222 and 223 m², so 267 m² with the spare: 4 m tubes,
         * 300 m², where the least that held the bare need was 3 m, 225 m². PA 3's 225 m² already holds 1.2 × its 117. On the medium
         * crude grade (O3 of batch 2026-11-04-open-thermo-data) the needs are 202, 240 and 153 m², 242, 288 and 184 with the spare: the
         * same coolers and pumps. With condenser carry-over (E31 of that batch) PA 1 needs 198 m², 238 with the spare.
         * Since the coolers size on their services' design deposit (WP5 of batch 2026-11-16-fouling-corrosion) the dirty needs are
         * 290, 348 and 270 m², not 198, 240 and 153, 348, 417 and 324 with the spare: PA 1 and PA 3 take 1.00 × 5 m, 375 m², not 4 m
         * and 3 m tubes, and PA 2 a 1.25 m shell with 4 m tubes, 469 m², not 1.00 × 4 m. The pumps stand.
         * Since a liquid's film follows its viscosity (D13 of that batch) the cold crude's film is lower: the dirty needs are 400,
         * 385 and 271 m², not 290, 348 and 270, 480, 462 and 325 with the spare: PA 1 takes a 1.25 m shell with 5 m tubes, 586 m²,
         * not 1.00 × 5 m; PA 2 and PA 3 stand. The pumps stand.
         * Since the end deposits are half the TEMA anchors (D14 of that batch) the dirty needs are 354, 330 and 212 m², not 400,
         * 385 and 271, 425, 396 and 254 with the spare: PA 1 and PA 2 take 1.00 × 6 m, 450 m², not 1.25 × 5 m and 1.25 × 4 m,
         * and PA 3 1.00 × 4 m, 300 m², not 1.00 × 5 m. The pumps stand.
         * Since the film follows the oils' conductivity and heat capacity too (D15 of that batch) both oils' films fall: the dirty
         * needs are 450, 399 and 242 m², not 354, 330 and 212, 540, 479 and 291 with the spare: PA 1 and PA 2 take a 1.25 m shell
         * with 5 m tubes, 586 m², not 1.00 × 6 m; PA 3 stands. The pumps stand.
         */
        @Test
        void eachPumparoundTakesItsCoolerAndPump() {
            // Before the conductive film (D15): needs 354.5, 330.1, 211.5; 1.00 × 6, 1.00 × 6 and 1.00 × 4 m, 450, 450 and 300 m².
            // Before the halved end deposits (D14): needs 400.4, 385.2, 271.2; 1.25 × 5, 1.25 × 4 and 1.00 × 5 m, 585.9, 468.8 and 375 m².
            // Before the viscous film (D13): needs 290, 348, 270; PA 1 1.00 × 5 m, 375 m².
            // Surface coking (WP4s) decides the needs, surfaces, shells and tubes: PA 1 and PA 2 cool below the record's 473 K and
            // carry no oil deposit; PA 3 from above it is designed on FOULED. The pumps take the smallest bore that holds their flow
            // with the 20 % spare (option B of PUMP_DRIVE_FLOW_REVIEW.md): PA 1 and PA 2 one bore larger than before it (0.25 and
            // 0.30 m at 109 and 107 %).
            // Before batch 2026-11-24-test-world-desalter: needs 404.0, 343.8, 257.6; PA 3 1.00 × 5 m, 375 m²; pumps at 75.5, 78.8, 92 %.
            // Before batch 2026-12-11-crude-heater-outlet (H-101's coils leave at 2.9 bar): needs 422.8, 354.1, 246.4; PA 1 1.00 × 7 m,
            // 525 m²; pumps at 75.8, 79.0, 92.2 %.
            double[] needs = {381.7, 332.5, 228.5}, rated = {75.0, 79.0, 91.3}, pumps = {.3, .35, .25}, surfaces = {468.75, 450, 300}, shells = {1.25, 1, 1};
            int[] tubes = {4, 6, 4};
            for (int i = 0; i < 3; i++) {
                var cooler = unit("pa " + (i + 1) + " cooler");
                assertEquals(new ExchangerSizing.Size(false, 1, shells[i], tubes[i]), cooler.size(), "PA " + (i + 1));
                assertEquals(surfaces[i], read(cooler.rating(), Limit.EXCHANGER_SURFACE), ONE);
                assertEquals(needs[i], cooler.rating().reading(Limit.EXCHANGER_SURFACE).low(), needs[i] * .02, "PA " + (i + 1) + ": the curves' need on the design deposit");
                var pump = unit("pa " + (i + 1) + " pump");
                assertEquals(new PumpSizing.Size(pumps[i]), pump.size(), "PA " + (i + 1));
                closest(pump.rating(), Limit.PUMP_RATED);
                assertEquals(rated[i], read(pump.rating(), Limit.PUMP_RATED), ONE);
            }
        }

        @Test
        void theMemberLinesTakeTheProbesBores() {
            // O3 of batch 2026-11-04-open-thermo-data: on the medium crude grade the overhead, receiver outlet and pump outlet take one
            // bore less than the probe's .8, .35 and .25.
            // The overhead 0.7 m before batch 2026-12-11-crude-heater-outlet (H-101's coils leave at 2.9 bar).
            Object[][] probe = {{"overhead", Service.GAS, .8}, {"receiver out", Service.SUCTION_BOILING, .3}, {"pump out", Service.LIQUID, .2}, {"reflux", Service.LIQUID, .2},
                    {"pa 1 draw", Service.DRAW, .5}, {"pa 1 return", Service.LIQUID, .3}, {"pa 2 draw", Service.DRAW, .6}, {"pa 2 return", Service.LIQUID, .3},
                    {"pa 3 draw", Service.DRAW, .45}, {"pa 3 return", Service.LIQUID, .25}};
            var wrong = new ArrayList<String>();
            for (var row : probe) {
                var line = line((String) row[0]);
                if (line.line().service() != row[1] || line.size().bore() != (double) row[2] || line.size().runs() != 1 || line.rating().lamp() != Lamp.GREEN)
                    wrong.add(row[0] + ": " + line.line().service() + " " + line.size() + " " + text(line.rating()));
            }
            assertTrue(wrong.isEmpty(), String.join("\n", wrong));
            assertEquals(44, sized.lines().size(), "34 sheet lines and 10 members (33 with 23 sheet lines before the plant's own utilities, D6 of batch 2026-12-10-test-world-utilities; 31 with the heaters' coils in series, before the crossovers H-101 preheat and H-102 preheat; 22 and 10 before M-101 left the sample)");
        }

        @Test
        void theBlocksMembersStandUnderIt() {
            var ids = List.copyOf(sized.units().keySet());
            int at = ids.indexOf(T);
            assertEquals(List.of("condenser", "receiver", "reflux pump", "pa 1 cooler", "pa 1 pump", "pa 2 cooler", "pa 2 pump", "pa 3 cooler", "pa 3 pump"),
                    ids.subList(at + 1, at + 10).stream().map(id -> id.substring(T.length() + 1)).toList());
        }

        /** Stop reaches a trial: the sticky stop the run thread sets throws at the first checkpoint inside the column solver. */
        @Test
        void stopReachesATrial() {
            var inside = new boolean[1];
            var stopping = new FlowThermo(SheetFixture.FLUIDS.model(), SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
                if (StackWalker.getInstance().walk(frames -> frames.anyMatch(f -> f.getClassName().contains("V3ColumnCalculator")))) {
                    inside[0] = true;
                    throw new CancellationException();
                }
            });
            var size = (ColumnSizing.Size) sized.units().get(T).size();
            var entries = new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of(T, new SheetSizing.UnitEntry(new ColumnSizing.Size(8.5, size.layout()), null, null, false)));
            assertThrows(CancellationException.class, () -> size(sheet, run, stopping, entries));
            assertTrue(inside[0]);
        }

        /**
         * No process number moves but a column's: Size all from a door at 9.0 m takes the same sizes as from 7.5 m, and its one re-run,
         * on 7.5 m and those sizes' drops, is the 7.5 m sheet's Size all run.
         */
        @Test
        void aNewDiameterMovesTheProcessOnlyThroughTheColumn() {
            var wide = door(sheet, 9);
            var wideRun = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(wide, SheetFixture.CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, wideRun.status());
            var resized = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.sizeAll(wide, wideRun, thermo));
            var plain = All.ALL;
            assertEquals(8.0, ((ColumnSizing.Size) resized.sized().units().get(T).size()).diameter(), "7.5 m before " + H);
            assertEquals(8.0, resized.sheet().units().stream().filter(u -> u.id().equals(T)).findFirst().orElseThrow().params().number("diameter"), "7.5 m before " + H);
            assertEquals(plain.sheet().sizing(), resized.sheet().sizing(), "the same sizes from either door");
            assertEquals(FlowsheetRun.Status.STEADY, resized.run().status());
            // The tower loop's flows follow the circulation Size all sets before its pass from the condenser's duty in the run it
            // starts with (D7 of batch 2026-12-10-test-world-utilities), which the 9.0 m door moves by 0.16 %: they move through the column.
            var loop = loopStreams();
            for (var stream : plain.run().streams().entrySet()) {
                if (loop.contains(stream.getKey())) continue;
                var again = resized.run().streams().get(stream.getKey());
                assertEquals(stream.getValue().temperature(), again.temperature(), .05, stream.getKey());
                assertEquals(stream.getValue().total(), again.total(), 1e-4 * Math.max(1, stream.getValue().total()), stream.getKey());
            }
            closest(resized.sized().units().get(T).rating(), Limit.COLUMN_FLOOD);
            assertEquals(read(plain.sized().units().get(T).rating(), Limit.COLUMN_FLOOD), read(resized.sized().units().get(T).rating(), Limit.COLUMN_FLOOD), FLOOD);
        }

        /**
         * An air-cooled condenser is S2's air cooler on the overhead; the cooling water's lines go with the exchanger. The sample's
         * overhead needs 1949 m² of bare surface at air 25 °C, more than the world's largest bank holds, 1468: one bank is red on its
         * surface, and Auto takes the fewest banks in parallel that condense it (S3b), two, each carrying half the overhead. On the medium
         * crude grade (O3 of batch 2026-11-04-open-thermo-data) it needs 1327 m², 1592 with the spare: still two banks. With condenser carry-over (E31 of that
         * batch) it needs 1265 m², 1518 with the spare: still two banks. On the test world's crude unit (batch 2026-11-24-test-world-desalter)
         * it needs 1236 m².
         */
        @Test
        void anAirCooledCondenserTakesAnAirCooler() {
            // An air cooler has no water passage: the tower loop goes with it (D6, D7 of batch 2026-12-10-test-world-utilities).
            var air = withoutLoop(door(sheet, json -> json.addProperty("condenser", "AIR_COOLER")));
            var airRun = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(air, SheetFixture.CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, airRun.status(), () -> airRun.log().toString());
            var airSized = size(air, airRun, thermo, SheetSizing.Entries.DEFAULT);
            var condenser = airSized.units().get(SheetSizing.member(T, "condenser"));
            System.out.println("AIR\t" + condenser.size() + "\t" + text(condenser.rating()));
            var banks = assertInstanceOf(AirCoolerSizing.Size.class, condenser.size());
            assertEquals(new AirCoolerSizing.Size(3.5, 7, new ProcessUnit.Bank(5, 4), 1), banks, "6 bays of 3 before " + H);
            assertNotEquals(Lamp.RED, condenser.rating().lamp(), () -> text(condenser.rating()));
            assertEquals(1354, condenser.rating().reading(Limit.AIR_COOLER_SURFACE).low(), 10, "1269 before " + H + "; 1236 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 1265 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            // A door that keeps only one bay per train is short of surface.
            var smaller = new AirCoolerSizing.Size(banks.width(), banks.length(), new ProcessUnit.Bank(banks.bank().parallel(), 1), 1);
            var kept = size(air, airRun, thermo, new SheetSizing.Entries(DesignBasis.DEFAULT, Map.of(), Map.of(SheetSizing.member(T, "condenser"), new SheetSizing.UnitEntry(smaller, null, null, false))))
                    .units().get(SheetSizing.member(T, "condenser"));
            assertEquals(smaller, kept.size(), "the fixed bank retains its dimensions");
            assertEquals(Lamp.RED, kept.rating().lamp(), () -> text(kept.rating()));
            assertSame(Limit.AIR_COOLER_SURFACE, kept.rating().closest().limit(), () -> text(kept.rating()));
            // Size all writes the count to the door, which the design then asks the assembly for.
            var applied = Proposal.applied(air, airSized);
            var door = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(applied.units().stream().filter(u -> u.id().equals(T)).findFirst().orElseThrow().params());
            assertEquals(1, door.units().condenser());
            assertNotNull(airSized.units().get(SheetSizing.member(T, "reflux pump")).size());
        }

        /**
         * The owner (C2 addendum): "it's pointless to use twin cooler config if you don't need to cool below 40C". The sample's T-101
         * held on air then water at its own 59 °C receiver gives its trim no duty in the run, so sizing proposes Air, gives the trim the
         * smallest exchanger and reads it yellow on the one Should row, never red.
         */
        @Test
        void aTwinCondenserAboveTheSplitLeavesItsTrimIdle() {
            var twin = door(sheet, json -> json.addProperty("condenser", "AIR_THEN_WATER"));
            var twinRun = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(twin, SheetFixture.CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, twinRun.status(), () -> twinRun.log().toString());
            var readings = twinRun.reports().get(T).readings();
            assertEquals(0, readings.get("condenser_water"), 1e-6 * readings.get("condenser"), "no trim duty above the split");
            var twinSized = size(twin, twinRun, thermo, SheetSizing.Entries.DEFAULT);
            assertEquals(com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser.AIR_COOLER, twinSized.condensers().get(T));
            var trim = twinSized.units().get(SheetSizing.member(T, SheetSizing.TRIM));
            System.out.println("TWIN IDLE\t" + trim.size() + "\t" + text(trim.rating()));
            assertEquals(ExchangerSizing.smallest(), trim.size());
            assertEquals(Lamp.YELLOW, trim.rating().reading(Limit.TWIN_IDLE).lamp(), () -> text(trim.rating()));
            assertEquals(Lamp.YELLOW, trim.rating().lamp(), () -> text(trim.rating()));
            var air = twinSized.units().get(SheetSizing.member(T, "condenser"));
            assertInstanceOf(AirCoolerSizing.Size.class, air.size());
            assertNull(air.rating().reading(Limit.TWIN_IDLE));
            assertNotEquals(Lamp.RED, air.rating().lamp(), () -> text(air.rating()));
        }

        /**
         * A column with reboiler duty boils its bottom tray's liquid in S2's kettle, on what its reboiler pair brings: water at 160 bar
         * and 800 K, condensing at 620 K over the 600 K the kettle's liquid boils up to, as steam at 20 bar is not. Its flow is the
         * one whose condensing gives the duty. At 100 bar until D11 of batch 2026-12-10-test-world-utilities: it condenses at 584 K,
         * over the bottoms but under the kettle's boiling liquid, since the plant's own saturated steam left the bottoms 4.7 K colder.
         */
        @Test
        void aReboiledColumnTakesAKettle() {
            var kettled = kettled(160e5);
            var kettleRun = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(kettled, SheetFixture.CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, kettleRun.status(), () -> kettleRun.log().toString());
            assertTrue(kettleRun.reports().get(T + "/reboiler utility").notes().stream().noneMatch(note -> note.key().equals("column.steam_low")));
            assertTrue(kettleRun.streams().get("HPS").mass() < .5 * HPS_TYPED, () -> "the duty's flow, not the typed " + HPS_TYPED + ": " + kettleRun.streams().get("HPS").mass());
            var reboiler = size(kettled, kettleRun, thermo, SheetSizing.Entries.DEFAULT).units().get(SheetSizing.member(T, "reboiler"));
            assertInstanceOf(ExchangerSizing.Size.class, reboiler.size());
            assertTrue(((ExchangerSizing.Size) reboiler.size()).kettle());
            assertNotNull(reboiler.rating().reading(Limit.KETTLE_FLUX), () -> text(reboiler.rating()));
            System.out.println("KETTLE\t" + reboiler.size() + "\t" + text(reboiler.rating()));
            assertNotEquals(Lamp.RED, reboiler.rating().lamp(), () -> text(reboiler.rating()));
        }

        /**
         * D11 of batch 2026-12-10-test-world-utilities: water at 100 bar and 800 K condenses at 583.9 K, over the bottoms (583.0 K)
         * but under the 599.9 K the kettle's liquid boils up to. Its condensing cannot boil the kettle, so it keeps its typed flow
         * with {@code column.steam_low} and gives its superheat alone; the kettle's cold end stays positive and never reads red.
         * Before D11 the rule held the steam over the bottoms only: it cut the flow to 2.45 kg/s, condensing at 583.9 K, and the
         * sized kettle's cold end read -0.7 K, red.
         */
        @Test
        void steamUnderTheKettlesBoilingKeepsItsTypedFlow() {
            var kettled = kettled(100e5);
            var kettleRun = com.wormzjl.icheme.science.flowsheet.FlowsheetRuns.run(kettled, SheetFixture.CATALOG, () -> {
            });
            assertEquals(FlowsheetRun.Status.STEADY, kettleRun.status(), () -> kettleRun.log().toString());
            var notes = kettleRun.reports().get(T + "/reboiler utility").notes();
            assertTrue(notes.stream().anyMatch(note -> note.key().equals("column.steam_low")), notes::toString);
            assertEquals(HPS_TYPED, kettleRun.streams().get("HPS").mass(), 1e-9 * HPS_TYPED, "its typed flow");
            var reboiler = size(kettled, kettleRun, thermo, SheetSizing.Entries.DEFAULT).units().get(SheetSizing.member(T, "reboiler"));
            System.out.println("KETTLE LOW\t" + reboiler.size() + "\t" + text(reboiler.rating()));
            assertTrue(read(reboiler.rating(), Limit.EXCHANGER_COLD_END) > 0, () -> text(reboiler.rating()));
            assertNotEquals(Lamp.RED, reboiler.rating().lamp(), () -> text(reboiler.rating()));
        }

        /** The typed flow of {@link #kettled}'s steam, kg/s: 1500 mol/s of water. */
        private static final double HPS_TYPED = 1500 * Sample.THERMO.waterMass();

        /** The sample with 5 MW of reboiler duty, its kettle on a water-only feed of 1500 mol/s at {@code pressure} Pa and 800 K. */
        private static Flowsheet kettled(double pressure) {
            var reboiled = door(sheet, json -> json.addProperty("reboiler_duty", 5e6));
            var streams = new ArrayList<>(reboiled.streams());
            var amounts = new java.util.LinkedHashMap<String, Double>();
            amounts.put("Water", 1500.);
            streams.add(new Flowsheet.Stream("HPS", "HPS", null, new Flowsheet.End(T, "reboiler_a"), new Flowsheet.Feed(800, pressure, amounts, List.of())));
            streams.add(new Flowsheet.Stream("HPC", "HPC", new Flowsheet.End(T, "reboiler_b"), null, null));
            return new Flowsheet(reboiled.basis(), reboiled.units(), streams, reboiled.settings(), reboiled.sizing(), reboiled.unknown());
        }

        /** {@code sheet} without the tower loop: its tower, its pump and every stream that starts or ends at them. */
        private static Flowsheet withoutLoop(Flowsheet sheet) {
            var units = sheet.units().stream().filter(unit -> !LOOP_UNITS.contains(unit.id())).toList();
            var streams = sheet.streams().stream().filter(stream -> !loop(stream)).toList();
            return new Flowsheet(sheet.basis(), units, streams, sheet.settings(), sheet.sizing(), sheet.unknown());
        }

        /** {@code sheet} with T-101's door at {@code diameter}. */
        private static Flowsheet door(Flowsheet sheet, double diameter) {
            return door(sheet, json -> json.addProperty("diameter", diameter));
        }

        /** {@code sheet} with T-101's door changed by {@code change}, and without the streams {@code dropped}. */
        private static Flowsheet door(Flowsheet sheet, java.util.function.Consumer<com.google.gson.JsonObject> change, String... dropped) {
            var units = new ArrayList<Flowsheet.Unit>();
            for (var unit : sheet.units()) {
                if (!unit.id().equals(T)) {
                    units.add(unit);
                    continue;
                }
                var json = unit.params().json().deepCopy();
                change.accept(json);
                units.add(new Flowsheet.Unit(unit.id(), unit.type(), unit.name(), unit.x(), unit.y(), new Params(json), unit.unknown()));
            }
            var streams = sheet.streams().stream().filter(stream -> !List.of(dropped).contains(stream.id())).toList();
            return new Flowsheet(sheet.basis(), units, streams, sheet.settings(), sheet.sizing(), sheet.unknown());
        }
    }

    /**
     * S4a's gate on a real steady run of the sample (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} sections 3.1, 3.6 and
     * 3.11), a slow gate: the pressure paths against the probe's stair in {@code sizing-sample.tsv}, Size all's one re-run on the sized
     * drops as section 3.11 gives it, nothing sized twice, and a rating with no trial column.
     */
    @Nested
    class SizeAllSampleTest {
        /** The probe's stair stands in its printed hundredths. */
        private static final double HUNDREDTH = .005;

        private static Flowsheet sheet;
        private static FlowsheetRun run;
        private static FlowThermo thermo;
        private static SheetSizing.Sized proposal;
        private static SheetSizing.SizeAll all;

        @BeforeAll
        static void sizeTheSample() {
            sheet = Sample.SHEET;
            run = Sample.RUN;
            assertEquals(FlowsheetRun.Status.STEADY, run.status());
            thermo = Sample.THERMO;
            proposal = Sized.PASS;
            all = All.ALL;
            for (var path : proposal.paths()) {
                System.out.printf(Locale.ROOT, "PATH\t%s -> %s\tfrom %.2f head %.2f to %.2f %s\tavailable %.2f lost %.2f spare %.2f%s%n", path.start(), path.end(), path.from(), path.head(), path.to(),
                        path.set() ? "set" : "delivered", path.available(), path.lost(), path.spare(), path.taker() == null ? "" : "\ttaker " + path.taker());
                for (var step : path.steps()) System.out.printf(Locale.ROOT, "STEP\t%s\t%s\t%.3f\t%.3f%n", step.item(), step.passage(), step.lost(), step.typed());
            }
            var before = run.streams();
            var after = all.run().streams();
            System.out.printf(Locale.ROOT, "RUN\tcharge %.3f -> %.3f bar\tcharge %.2f -> %.2f C\tH-101 %.3f -> %.3f MW\tvapour %.4f -> %.4f\tstatus %s passes %d%n", before.get("charge").pressure() / 1e5,
                    after.get("charge").pressure() / 1e5, before.get("charge").temperature() - 273.15, after.get("charge").temperature() - 273.15, heaterDuty(run, "H-101") / 1e6,
                    heaterDuty(all.run(), "H-101") / 1e6, radiantVapour(run, "H-101"), radiantVapour(all.run(), "H-101"),
                    all.run().status(), all.run().loops().isEmpty() ? 0 : all.run().loops().get(0).passes());
            all.run().reports().forEach((id, report) -> report.readings().forEach((key, value) -> {
                if (key.endsWith("drop") || key.equals("coils")) System.out.printf(Locale.ROOT, "SIZED\t%s\t%s\t%.4f bar%n", id, key, value / 1e5);
            }));
        }

        private static PressurePath path(SheetSizing.Sized sized, String start) {
            return sized.paths().stream().filter(path -> path.start().equals(start)).findFirst().orElseThrow();
        }

        /**
         * P-101's path: from the charge pump's 16 bar through PA 1's and PA 2's coolers and the startup heater to the desalter, whose
         * inlet holds no set pressure, so the path has no taker. The desalter's path goes on through PA 3's cooler, E-101 and H-101's
         * coils to H-101's set outlet, 2.9 bar, whose pass valves take what that path leaves: H-101's spare. A path from H-101's outlet
         * carries the charge to the column's feed, which holds its pressure. Before batch 2026-12-11-crude-heater-outlet (H-101's coils
         * leave at 2.9 bar) the desalter's path ran on through the charge to the column's feed and lost 2.01 bar.
         *
         * <p>Before batch 2026-11-24-test-world-desalter the sample's P-101 path ran from 14.00 bar through three coolers, E-101 and
         * H-101 to the old feed valve V-101, which held a set 2.80 bar and took the rest; it lost 3.36 bar.
         */
        @Test
        void p101sPathEndsAtTheDesalter() {
            var path = path(proposal, "P-101");
            String[] items = {"crude 1", "T-101/pa 1 cooler", "crude 2", "T-101/pa 2 cooler", "crude 3", "H-102", "H-102 preheat", "H-102", "desalter feed"};
            // H-102's coils lose their typed 0.5 and 0.3 bar: no size, and no fire, but the crude still passes them.
            // D7: "warmed crude" (0.043) gone with M-101; "desalter feed" 0.047 with the wash water, 0.043 without.
            // H-102's coils at their built drops: 0.80 before WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit).
            // Coils set apart (review D1 of batch 2026-12-04-test-world-pump-control): convection 1.34, the crossover 0.043, radiant
            // 1.06; 2.40 for both coils as one step while they stood in series.
            // PA 1's cooler 0.582 on 1.00 × 7 m before batch 2026-12-11-crude-heater-outlet (H-101's coils leave at 2.9 bar): 1.25 × 4 m.
            double[] lost = {.121, .218, .101, .557, .043, 1.34, .043, 1.06, .043};
            assertEquals(List.of(items), path.steps().stream().map(PressurePath.Step::item).toList());
            for (int i = 0; i < lost.length; i++) assertEquals(lost[i], path.steps().get(i).lost(), HUNDREDTH, items[i]);
            assertEquals(3.53, path.lost(), HUNDREDTH, "3.89 before " + H + "; 3.85 before the crossover H-102 preheat (0.043) stood between the coils (review D1 of batch 2026-12-04-test-world-pump-control); 2.25 before H-102's coils took their built drops (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit); 2.29 before M-101 left the sample");
            assertEquals(19.50, path.from(), HUNDREDTH, "18.80 before P-101 took its 20 % spare at 19.5 bar (WP7 step 1 of batch 2026-11-27-port-lines-and-desalter-unit); 16.00 before the charge pump's outlet rose to 18.8 bar (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertTrue(path.set(), "V-101 holds its own set (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit): the path ended at its free inlet before");
            assertNull(path.taker());
            var on = path(proposal, "V-101");
            String[] onward = {"desalted crude", "T-101/pa 3 cooler", "crude 4", "E-101", "crude 5", "H-101", "H-101 preheat", "H-101"};
            // H-101 0.763 and the charge 0.034 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit): more of the charge flashes in its coils.
            // Coils set apart (review D1 of batch 2026-12-04-test-world-pump-control): convection 0.220, the two-phase crossover 0.080,
            // radiant 0.832, each coil's law at its own flow and outlet; 0.870 for both coils as one step while they stood in series.
            // E-101 0.143 on 1.50 × 9 m before the column's steam came from the plant's own boilers (D6, D8, D9 of batch
            // 2026-12-10-test-world-utilities): the colder bottoms need less surface, 1.25 × 12 m, whose longer, narrower tubes lose more.
            // H-101's coils run from the pass valves to the set 2.9 bar, two-phase and faster (batch 2026-12-11-crude-heater-outlet): the
            // path ends at H-101's set. Convection 0.220, the crossover 0.080, radiant 0.832 and the charge 0.042 to T-101's feed before.
            double[] onwardLost = {.043, .361, .043, .348, .043, .738, .077, 3.086};
            assertEquals(List.of(onward), on.steps().stream().map(PressurePath.Step::item).toList());
            for (int i = 0; i < onwardLost.length; i++) assertEquals(onwardLost[i], on.steps().get(i).lost(), HUNDREDTH, onward[i]);
            assertEquals(4.74, on.lost(), HUNDREDTH, "2.01 to T-101's feed before " + H + "; 1.81 with E-101 on 1.50 × 9 m before " + W + "; 1.54 while H-101's coils stood in series (review D1 of batch 2026-12-04-test-world-pump-control); 1.43 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertTrue(on.set());
            assertEquals("H-101", on.end(), "T-101 before " + H);
            assertEquals("H-101", on.taker(), "the pass valves take the rest");
            assertEquals(2.90, on.to(), HUNDREDTH, "H-101's set; 2.69 at the column's feed tray before " + H + "; 2.68 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(on.from() - on.to() - on.lost(), on.spare(), 1e-12);
            var charge = path(proposal, "H-101");
            assertEquals(List.of("charge"), charge.steps().stream().map(PressurePath.Step::item).toList());
            assertEquals(.025, charge.steps().get(0).lost(), HUNDREDTH);
            assertEquals(2.90, charge.from(), HUNDREDTH, "H-101's set outlet");
            assertTrue(charge.set());
            assertEquals("T-101", charge.end());
            assertEquals(2.69, charge.to(), HUNDREDTH, "the column's feed tray");
        }

        /**
         * The residue's path: the sump's head with the doors' drops through E-101 to a product nothing holds. Before batch
         * 2026-11-24-test-world-desalter it ran on through the air cooler E-102 (steps S-9, E-101, S-10, E-102, RESIDUE) and lost 0.330 bar.
         */
        @Test
        void theResiduesPathIsTheProbes() {
            var residue = proposal.paths().stream().filter(p -> p.start().equals("T-101") && p.end().equals("RESIDUE")).findFirst().orElseThrow();
            assertEquals(List.of("bottoms", "E-101", "RESIDUE"), residue.steps().stream().map(PressurePath.Step::item).toList());
            double[] lost = {.005, .146, .094}; // E-101 0.0585 on 1.50 × 9 m before the plant's own steam (D6, D8, D9 of batch 2026-12-10-test-world-utilities)
            for (int i = 0; i < lost.length; i++) assertEquals(lost[i], residue.steps().get(i).lost(), HUNDREDTH, residue.steps().get(i).item());
            assertEquals(.483, residue.head(), HUNDREDTH);
            assertEquals(2.41, residue.to(), HUNDREDTH, "2.40 before " + H);
            assertEquals(.783, residue.available(), HUNDREDTH);
            assertEquals(.237, residue.lost(), HUNDREDTH, "0.245 before " + H + "; 0.157 with E-101 on 1.50 × 9 m before " + W + "; 0.330 before the test world's crude unit became the sample (batch 2026-11-24-test-world-desalter)");
            assertFalse(residue.set());
            assertSame(com.wormzjl.icheme.science.flowsheet.sizing.Rating.NONE, residue.rating());
        }

        /**
         * Section 3.11: the sized units lose what their sizes lose at the run's flow where the doors typed their drops, and the sheet
         * still closes. With no feed valve the charge reaches the column at H-101's set outlet; how much of it has flashed follows
         * the coil's outlet pressure, which the column's feed holds.
         *
         * <p>Before batch 2026-11-24-test-world-desalter the old sample's S-6 stood at 5.00 bar before sizing and 11.59 after, the
         * furnace fired 73.05 and 67.74 MW at a vapour share of 0.67 and 0.425, and the feed reached the column across V-101 at 358.5
         * and 347.49 °C.
         */
        @Test
        void theSampleSizedMovesAsThePlanSays() {
            var before = run.streams();
            var after = all.run().streams();
            assertEquals(FlowsheetRun.Status.STEADY, all.run().status());
            assertEquals(2.90, before.get("charge").pressure() / 1e5, HUNDREDTH, "H-101's set; 6.11 before " + H + "; 7.10 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(2.90, after.get("charge").pressure() / 1e5, .15, "H-101's set holds across Size all; 12.97 before " + H + ", where the sized units lost less than the doors' typed drops; 13.13 before " + W);
            assertEquals(80.64, heaterDuty(run, "H-101") / 1e6, HUNDREDTH, "76.48 before " + H + "; 75.21 before " + W + ", which gives E-101 less to give the crude; 75.22 before (heat: P-101's extra 15.4 kW of shaft work at 19.5 bar warms the crude 0.040 K ahead of V-101, WP7 step 1 of batch 2026-11-27-port-lines-and-desalter-unit); 74.35 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(80.64, heaterDuty(all.run(), "H-101") / 1e6, .1, "71.94 before " + H + "; 70.66 before " + W);
            assertEquals(365.0, before.get("charge").temperature() - 273.15, .1);
            assertEquals(365.0, after.get("charge").temperature() - 273.15, .1, "H-101's set outlet");
            assertEquals(.766, radiantVapour(run, "H-101"), HUNDREDTH, "0.624 before " + H + "; 0.586 before V-101 held its set in the typed-drop run, 99 kPa under its old remainder (WP6 (i) of batch 2026-11-27-port-lines-and-desalter-unit)");
            assertEquals(.766, radiantVapour(all.run(), "H-101"), HUNDREDTH, "the same set outlet; 0.384 before " + H + ", when less of it flashed at the sized coils' higher outlet");
        }

        /** Nothing is sized twice: every Auto item holds the size Size all proposed, and that is the size its rating reads. */
        @Test
        void sizeAllAppliesTheProposalAndRatesIt() {
            var facts = all.sheet().sizing();
            proposal.units().forEach((id, unit) -> {
                if (unit.size() == null || !unit.size().fact() || unit.size() instanceof ColumnSizing.Size || unit.size() instanceof com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing.Size) return;
                // Size all's pass runs on the circulation it set first (D7 of batch 2026-12-10-test-world-utilities), not this run's.
                // The condenser's tubes carry the loop's water, so it follows the circulation too: the unsized run sends the tower's
                // reference water, 864 kg/s on three 12 m cells, where Size all sets 812.1 kg/s from the condenser's duty, and the two
                // fall on two sides of a shell step (2.25 x 7 m against 2.0 x 6 m). 768 kg/s on six 8 m cells gave the same shell before
                // batch 2026-12-11-crude-heater-outlet (H-101's coils leave at 2.9 bar).
                if (LOOP_UNITS.contains(id) || id.equals(SheetSizing.member("T-101", "condenser"))) {
                    assertEquals(facts.unit(id).size(), all.sized().units().get(id).size(), id);
                    return;
                }
                assertEquals(unit.size(), facts.unit(id).size(), id);
                assertEquals(SizingFacts.Mode.AUTO, facts.unit(id).mode(), id);
                assertEquals(unit.size(), all.sized().units().get(id).size(), id);
            });
            var loop = loopStreams();
            proposal.lines().forEach((id, line) -> {
                // The tower loop's lines carry the circulation Size all set before its pass (D7 of batch 2026-12-10-test-world-utilities):
                // warm water takes 0.6 m on its 723.8 kg/s, where this run's 724.9, the tower's reference water, took 0.7.
                if (!loop.contains(id)) assertEquals(line.size(), facts.line(id).size(), id);
                assertEquals(facts.line(id).size(), all.sized().lines().get(id).size(), id);
            });
            assertEquals(SizingFacts.NONE, sheet.sizing(), "the sheet it was given stays as it was");
        }

        /**
         * Auto's member counts and configurations reach the door. The low-dP condenser qualifies as one shell,
         * which the assembly asks for and builds (at most {@code ColumnComponents.MAX_UNITS}); each cooler keeps one shell.
         */
        @Test
        void theScaledUpCondensersCountReachesTheDoor() {
            var door = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(all.sheet().units().stream().filter(u -> u.id().equals("T-101")).findFirst().orElseThrow().params());
            assertEquals(new com.wormzjl.icheme.science.equipment.ColumnComponents.Units(1, 1, List.of(1, 1, 1)), door.units());
            var choices = door.choices();
            assertEquals(1, choices.units().condenser(), "a design the calculator and the assembly take");
            assertEquals(com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW,choices.exchangers().condenser());
            assertEquals(1, com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(sheet.units().stream().filter(u -> u.id().equals("T-101")).findFirst().orElseThrow().params()).units().condenser(),
                    "the sheet it was given keeps its door");
        }

        /**
         * Send to block stores the column at its door's diameter with its member counts, the low-dP condenser, and every
         * unit with a shape but the valve, each reading back whole as the block keeps it.
         */
        @Test
        void sendToBlockStoresTheColumnAtItsDoorsDiameterWithItsMemberCounts() {
            var designs = SheetSizing.designs(all.sheet(), all.sized());
            var door = com.wormzjl.icheme.science.flowsheet.unit.ColumnDoor.of(all.sheet().units().stream().filter(u -> u.id().equals("T-101")).findFirst().orElseThrow().params());
            var column = designs.stream().filter(d -> d.column() != null).findFirst().orElseThrow();
            assertEquals("T-101", column.tag());
            assertEquals(door.diameter(), column.column().diameter(), 1e-12);
            assertEquals(door.units(), column.column().components().units());
            var condenser = designs.stream().filter(d -> d.member().equals("condenser")).findFirst().orElseThrow();
            assertEquals(1, condenser.count());
            assertEquals(com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW,condenser.shape().exchangerType());
            var imported=com.wormzjl.icheme.world.level.block.entity.EquipmentConstructorBlockEntity.Design.DEFAULT.landed(condenser);
            assertEquals(condenser.shape().exchangerType(),imported.exchangerType());
            assertEquals(condenser.shape().diameter(),imported.diameter());
            assertEquals((int)condenser.shape().tangentLength(),imported.tangentLength());
            assertEquals(door.exchangers(),column.column().components().exchangers());
            long shaped = all.sized().units().values().stream().filter(u -> u.size() != null && !(u.size() instanceof com.wormzjl.icheme.science.flowsheet.sizing.ValveSizing.Size)).count();
            assertEquals(shaped, designs.size());
            var read = com.wormzjl.icheme.world.level.block.entity.SentDesignTags.read(com.wormzjl.icheme.world.level.block.entity.SentDesignTags.write(designs, List.of()));
            assertTrue(read.whole(), read.repairs().toString());
            assertEquals(designs, read.designs());
        }

        /** Send to block sends each pump as the Build list shows it: with its duty and its design speed (owner item 3). */
        @Test
        void sendToBlockSendsEachPumpWithItsDutyAndSpeed() {
            var designs = SheetSizing.designs(all.sheet(), all.sized());
            int pumps = 0;
            for (var entry : all.sized().units().entrySet()) {
                if (!(entry.getValue().size() instanceof com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing.Size)) continue;
                var built = com.wormzjl.icheme.science.flowsheet.sizing.PumpSizing.built(entry.getValue());
                String id = entry.getKey(), tag = id.contains("/") ? id.substring(0, id.indexOf('/')) : id;
                var name = all.sheet().units().stream().filter(u -> u.id().equals(tag)).findFirst().map(u -> u.name()).orElse(tag);
                assertTrue(designs.stream().anyMatch(d -> d.tag().equals(name) && d.shape().duty().equals(built.duty())), id + " goes with its duty");
                if (!built.duty().equals(com.wormzjl.icheme.science.flowsheet.sizing.UnitSize.built(entry.getValue().size()).duty())) pumps++;
            }
            assertTrue(pumps > 0, "a sent pump differs from its bore-only shape");
        }

        /** A run that has just ended rates every size with no trial column: each column reads its own run's trays. */
        @Test
        void aRatingSolvesNoColumn() {
            var solved = new AtomicBoolean();
            var watching = new FlowThermo(SheetFixture.FLUIDS.model(), SheetFixture.CATALOG, SheetFixture.NETWORK, () -> {
                if (StackWalker.getInstance().walk(frames -> frames.anyMatch(f -> f.getClassName().contains("V3ColumnCalculator")))) solved.set(true);
            });
            var rated = MaterialRuntime.with(SheetFixture.CATALOG, SheetFixture.NETWORK, () -> SheetSizing.rate(all.sheet(), all.run(), watching));
            assertFalse(solved.get());
            assertEquals(all.sized().units().keySet(), rated.units().keySet());
            all.sized().units().forEach((id, unit) -> assertEquals(unit.size(), rated.units().get(id).size(), id));
        }
    }
}
