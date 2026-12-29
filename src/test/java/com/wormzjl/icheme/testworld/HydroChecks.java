package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.science.column.v3.V3ColumnCalculator;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.equipment.UnitDesign;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.FlowsheetRun;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.RevisionNotice;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.flowsheet.sizing.ExchangerSizing;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import com.wormzjl.icheme.science.machine.Motor;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Setpoints;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the tests of the reaction test world's units check alike (batch 2026-12-23-test-world-hydroprocessing, P2). */
final class HydroChecks {
    private HydroChecks() {}

    /**
     * A unit's edge: its oil feed, its hydrogen make-up, its reactors, and every stream that carries a flow out. {@code ammonia} is
     * the share of the feed's nitrogen the balance may miss: a loop closes to 1e-4 of its whole flow, which is much beside its trace of ammonia.
     */
    record Edge(String feed, String makeup, double ammonia, List<String> reactors, List<String> out) {
        double moles(HydroSizing.Case at, String component) {
            return out.stream().mapToDouble(s -> at.moles(s, component)).sum();
        }

        double tag(HydroSizing.Case at, String id) {
            return out.stream().mapToDouble(s -> at.tag(s, id)).sum();
        }

        /** The hydrogen sulfide that leaves, free and bound to the absorber's amine, less what the lean solvent brings, mol/s. */
        double sulfide(HydroSizing.Case at) {
            String free = "HydrogenSulfide", bound = TreatingUnit.AMINE + "HydrogenSulfide";
            return moles(at, free) + moles(at, bound) - at.moles(LoopAbsorber.LEAN, free) - at.moles(LoopAbsorber.LEAN, bound);
        }

        /** The hydrogen its reactors take up, mol/s. */
        double reacted(HydroSizing.Case at) {
            return reactors.stream().mapToDouble(r -> at.reading(r, TrickleBedUnit.HYDROGEN_CONSUMED)).sum() / HydroSizing.MODEL.molecularWeights()[HydroSizing.MODEL.components().indexOf("Hydrogen")];
        }
    }

    /** Mass, heat, hydrogen, sulfur and nitrogen in are out, to what the recycle's tolerance (1e-4 of its flow, which is up to twice what comes in) leaves; the metals the catalysts keep are the mass that stays. */
    static void closes(HydroSizing.Case at, Edge edge) {
        var run = at.run();
        assertEquals(FlowsheetRun.Status.STEADY, run.status());
        double kept = 0;
        for (String metal : List.of("vanadium", "nickel")) kept += at.tag(edge.feed(), metal) - edge.tag(at, metal);
        assertEquals(kept, run.massGap(), 2e-5 * run.massIn(), "mass");
        assertEquals(0, run.heatGap(), 1e-4 * run.duties(), "heat");
        double makeup = at.moles(edge.makeup(), "Hydrogen");
        assertEquals(makeup, edge.reacted(at) + edge.moles(at, "Hydrogen"), 1e-3 * makeup, "hydrogen");
        double sulfur = at.tag(edge.feed(), "sulfur") / .032065, nitrogen = at.tag(edge.feed(), "nitrogen") / .014007;
        assertEquals(sulfur, edge.sulfide(at) + (edge.tag(at, "sulfur") + edge.tag(at, "bisulfide")) / .032065, 1e-3 * sulfur, "sulfur");
        // A column's water holds its ammonia as ammonium, counted as nitrogen. Each unit closes nitrogen exactly.
        assertEquals(nitrogen, edge.moles(at, "Ammonia") + (edge.tag(at, "nitrogen") + edge.tag(at, "ammonium")) / .014007, edge.ammonia() * nitrogen, "nitrogen");
    }

    /** Every bed of {@code reactor} warms, by at most {@code most} K, and leaves under 420 °C. */
    static void rises(HydroSizing.Case at, String reactor, int beds, double most) {
        for (int bed = 0; bed < beds; bed++) {
            double rise = at.reading(reactor, TrickleBedUnit.zone(bed, TrickleBedUnit.RISE)), outlet = at.reading(reactor, TrickleBedUnit.zone(bed, TrickleBedUnit.OUTLET));
            assertTrue(rise > 0 && rise <= most, reactor + " bed " + (bed + 1) + " rises " + rise + " K");
            assertTrue(outlet < 693.15, reactor + " bed " + (bed + 1) + " leaves at " + outlet + " K");
        }
    }

    /** The gas {@code stream} to a reactor holds hydrogen sulfide, which keeps its catalyst sulfided, and at most 0.05 %. */
    static void sulfide(HydroSizing.Case at, String stream) {
        double share = at.moles(stream, "HydrogenSulfide") / at.stream(stream).total();
        assertTrue(share > 0 && share <= 5e-4, () -> stream + " holds " + share * 1e6 + " ppm of hydrogen sulfide");
    }

    /** The absorber takes the loop's whole gas and leaves under {@code ppm} of hydrogen sulfide in it, its solvent loaded to what the three share. */
    static void treats(HydroSizing.Case at, LoopAbsorber absorber, double ppm) {
        String treated = LoopAbsorber.TREATED;
        assertEquals(absorber.pump().flow(), at.stream(LoopAbsorber.LEAN).mass(), .01 * absorber.pump().flow(), "the pump's solvent");
        double left = 1e6 * at.moles(treated, "HydrogenSulfide") / at.stream(treated).total(), loading = at.reading(absorber.tag(), "loading");
        assertTrue(left > 0 && left < ppm, () -> absorber.tag() + " leaves " + left + " ppm of hydrogen sulfide");
        assertEquals(.305, loading, .02, absorber.tag() + "'s rich loading");
    }

    /** The make-up's compression {@code train} of a unit of sizes {@code sized}: no stage leaves over 135 °C, one stage less would, and each frame turns at its set volume on its motor with a fifth to spare. */
    static void compresses(HydroSizing.Case at, MakeupTrain train, HydroUnit.Sized sized, double loop) {
        int n = train.frames().size();
        double ratio = train.discharge() / HydrogenUnit.HEADER_PRESSURE;
        assertEquals(MakeupTrain.MARGIN * loop, train.discharge(), 1e4);
        double over = at.stream(train.last()).pressure() - train.discharge();
        assertTrue(over > 0 && over <= MakeupTrain.COOLER_DROP, () -> "the built coolers lose less than they may, and leave the train " + over + " Pa over its spillback's set");
        for (int k = 0; k < n; k++) {
            String tag = train.frames().get(k);
            double hot = at.stream(MakeupTrain.outOf(k)).temperature(), cold = at.stream(MakeupTrain.into(k)).temperature(), step = at.stream(MakeupTrain.outOf(k)).pressure() / at.stream(MakeupTrain.into(k)).pressure();
            assertTrue(hot < MakeupTrain.HOTTEST, tag + " leaves at " + hot + " K");
            if (n > 1) assertTrue(cold * Math.pow(ratio, Math.log(hot / cold) / Math.log(step) / (n - 1)) > MakeupTrain.HOTTEST, tag + " with a stage less");
            var frame = sized.shape(tag);
            int stage = k;
            var drive = HydroSizing.on(() -> MakeupTrain.drive(stage, at.run().streams(), frame));
            assertTrue(drive.volume() <= UnitDesign.displacement(frame), tag + " turns over its rated speed");
            assertEquals(at.reading(tag, "power"), drive.power() / HydroUnitRig.SPARE, .001 * drive.power(), tag);
            assertTrue(Motor.availablePower(1000 * drive.kilowatts(), drive.base(), drive.speed()) >= 1.2 * drive.power(), () -> tag + " needs " + drive);
        }
    }

    /** The absorber's diameter is the larger of what Size all gives it on fresh and on aged catalyst. */
    static void absorber(LoopAbsorber held, HydroSizing.Case fresh, HydroSizing.Case coked) {
        assertEquals(held.diameter(), Math.max(HydroSizing.diameter(held.tag(), fresh), HydroSizing.diameter(held.tag(), coked)), 0, held.tag());
    }

    /** The loop's purge is 1 % of its recycle {@code recycle}, within a tenth of that, and U-800 has it as {@code unit}'s. */
    static void purges(HydroSizing.Case at, String unit, double recycle) {
        var purge = at.stream(LoopAbsorber.PURGE);
        assertEquals(.01 * recycle, purge.total(), .001 * recycle, "the purge");
        var held = HydrogenUnit.LOOPS.stream().filter(l -> l.unit().equals(unit)).findFirst().orElseThrow();
        held.purge().forEach((id, n) -> assertEquals(n, at.moles(LoopAbsorber.PURGE, id), .02 * n + 1e-3 * purge.total(), id + " in U-800's purge from " + unit));
    }

    static Set<String> warnings(FlowsheetRun run) {
        var out = new TreeSet<String>();
        run.reports().values().forEach(report -> report.notes().stream().filter(n -> n.severity() != Note.Severity.INFO).forEach(n -> out.add(n.subject() + " " + n.key())));
        run.log().forEach(n -> out.add(n.subject() + " " + n.key()));
        return out;
    }

    static void products(Map<String, HydroUnit.Product> held, Map<String, HydroUnit.Product> now) {
        assertEquals(held.keySet(), now.keySet());
        held.forEach((name, product) -> {
            var is = now.get(name);
            assertEquals(product.mass(), is.mass(), .01 * product.mass(), name);
            assertEquals(product.temperature(), is.temperature(), .5, name);
            assertEquals(product.pressure(), is.pressure(), .01 * product.pressure(), name);
            assertEquals(product.sulfur(), is.sulfur(), .02 * product.sulfur() + 1e-9, name);
        });
    }

    /** Each of {@code units} holds {@link HydroUnit#DESIGN_MARGIN} over the surface it needs, and a kettle its flux as far under its limit. */
    static void spare(HydroSizing.Case at, String... units) {
        for (String unit : units) {
            int read = 0;
            for (var r : at.sized().units().get(unit).rating().readings()) switch (r.limit()) {
                case EXCHANGER_SURFACE, AIR_COOLER_SURFACE -> {
                    read++;
                    assertTrue(r.value() >= HydroUnit.DESIGN_MARGIN * r.low(), () -> unit + ": " + r);
                }
                case KETTLE_FLUX -> assertTrue(HydroUnit.DESIGN_MARGIN * r.value() <= r.high(), () -> unit + ": " + r);
                default -> {
                }
            }
            assertEquals(1, read, unit);
        }
    }

    /** {@code again}, sized now, is {@code held}. */
    static void sizes(HydroUnit.Sized held, HydroUnit.Sized again) {
        assertEquals(held.units(), again.units());
        assertEquals(held.lines(), again.lines());
        assertEquals(held.pumps().keySet(), again.pumps().keySet());
        held.pumps().forEach((tag, pump) -> {
            assertEquals(pump.flow(), again.pumps().get(tag).flow(), .01 * pump.flow(), tag);
            assertEquals(pump.head(), again.pumps().get(tag).head(), .01 * pump.head(), tag);
        });
        assertEquals(held.fires().keySet(), again.fires().keySet());
        held.fires().forEach((tag, fire) -> {
            assertEquals(fire.duty(), again.fires().get(tag).duty(), .01 * fire.duty(), tag);
            assertEquals(fire.fuelBore(), again.fires().get(tag).fuelBore(), tag);
        });
        assertEquals(held.columns().size(), again.columns().size());
        again.columns().forEach((tag, now) -> {
            var column = held.column(tag);
            // A column whose load stands at the edge of a size is held at the next: T-501's gives 3.5 or 4 m on a load that moves by 0.2 %.
            assertTrue(Set.of(0., .5).contains(column.diameter() - now.diameter()), () -> tag + ": " + column.diameter() + " m, sized " + now.diameter());
            assertEquals(column.condenserWater(), now.condenserWater(), tag);
            assertEquals(column.feedTemperature(), now.feedTemperature(), .5, tag);
            assertEquals(column.feed().keySet(), now.feed().keySet(), tag);
            column.feed().forEach((id, n) -> assertEquals(n, now.feed().get(id), .01 * n + 1e-4, tag + " " + id));
        });
        products(held.fresh(), again.fresh());
        products(held.coked(), again.coked());
    }

    /** An exchanger's bypass shares, worked out again on its built surface: {@code hot} parts round it, {@code in} leaves its tubes as {@code out} at the set temperature. */
    static void bypass(HydroUnit.Bypass held, HydroUnit.Sized sized, String tag, HydroSizing.Case fresh, HydroSizing.Case coked, String hot, String in, String out) {
        bypass(held, sized, tag, fresh, coked, hot, in, out, 0);
    }

    /** {@link #bypass(HydroUnit.Bypass, HydroUnit.Sized, String, HydroSizing.Case, HydroSizing.Case, String, String, String)} where the set stands {@code warmer} K higher on old catalyst. */
    static void bypass(HydroUnit.Bypass held, HydroUnit.Sized sized, String tag, HydroSizing.Case fresh, HydroSizing.Case coked, String hot, String in, String out, double warmer) {
        var size = (ExchangerSizing.Size) sized.size(tag);
        assertEquals(held.set(), fresh.stream(out).temperature(), .01, tag);
        assertEquals(held.set() + warmer, coked.stream(out).temperature(), .01, tag);
        assertEquals(held.freshClean(), HydroSizing.bypass(fresh, size, hot, in, out, false), .01, tag + " fresh, clean");
        assertEquals(held.freshFouled(), HydroSizing.bypass(fresh, size, hot, in, out, true), .01, tag + " fresh, fouled");
        assertEquals(held.cokedClean(), HydroSizing.bypass(coked, size, hot, in, out, false), .01, tag + " coked, clean");
        assertEquals(held.cokedFouled(), HydroSizing.bypass(coked, size, hot, in, out, true), .01, tag + " coked, fouled");
    }

    /**
     * The case stored at {@code path} is {@code sheet}, settled, on the catalog's data; {@code run}, where it is given, is what the sheet
     * gives now, and a stale case is then made again in the build folder, to copy over the resource once its change is understood.
     */
    static void stored(String path, Flowsheet sheet, FlowsheetRun run) throws Exception {
        if (HydroUnit.class.getResource(path) == null) throw stale(path, "resource is missing", sheet, run);
        var body = SheetBody.unpack(HydroUnit.simulatorCase(path));
        if (!Arrays.equals(FlowsheetFile.write(sheet), body.sheet())) throw stale(path, "sheet is not the unit's at its sizes", sheet, run);
        var stored = SimulatorResults.read(body.results(), sheet, HydroSizing.MODEL);
        if (stored == null) throw stale(path, "results do not read", sheet, run);
        assertEquals(RevisionNotice.tokens(sheet, HydroSizing.CATALOG), stored.ranOn());
        assertEquals(FlowsheetRun.Status.STEADY, stored.run().status());
        if (run == null) return;
        for (var stream : run.streams().entrySet()) {
            double was = stored.run().streams().get(stream.getKey()).mass(), is = stream.getValue().mass();
            if (Math.abs(was - is) > 2e-3 * is) throw stale(path, "stream " + stream.getKey() + " was " + was + " kg/s and is " + is, sheet, run);
        }
    }

    private static AssertionError stale(String path, String why, Flowsheet sheet, FlowsheetRun run) throws IOException {
        if (run == null) return new AssertionError("The stored case's " + why + ". The test that runs the sheet makes it again.");
        var at = Path.of("build", "hydro-cases", Path.of(path).getFileName().toString());
        Files.createDirectories(at.getParent());
        Files.write(at, HydroSizing.on(() -> CrudeUnitPlant.simulatorCase(sheet, run, HydroSizing.thermo())));
        return new AssertionError("The stored case's " + why + ". Made again: " + at.toAbsolutePath());
    }

    /** A column's design solves at the sheet's feed, which is {@link HydroUnit#DESIGN_MARGIN} under the most it takes. */
    static void solvesAtTheSheetsFeed(V3ColumnInput input, HydroUnit.Column column) {
        var set = Setpoints.of(ColumnOperatingPoint.of(input));
        double feed = column.feed().values().stream().mapToDouble(n -> n).sum();
        assertEquals(HydroUnit.DESIGN_MARGIN * feed, set.designFeedRate(), 1e-9 * feed);
        assertEquals(feed, set.withFeedRate(feed).feedRate());
        var solved = assertInstanceOf(ColumnSolve.Solved.class, solve(input, feed / set.designFeedRate(), set));
        assertEquals("", solved.note());
        assertArrayEquals(new double[0], solved.table().reference().pumparounds());
    }

    private static ColumnSolve.Outcome solve(V3ColumnInput design, double share, Setpoints set) {
        var basis = design.componentBasis();
        var ids = basis.componentIds().stream().filter(id -> !id.equals("Water")).toList();
        var model = HydroSizing.MODEL.on(ids, true);
        var axis = model.whole().components();
        double[] feed = new double[axis.size()];
        double total = 0;
        for (int c = 0; c < basis.componentCount(); c++) {
            double n = share * design.feedComponentMolarFlowsMolPerSecond()[c];
            if (n > 0) feed[axis.indexOf(basis.componentId(c))] = n;
            total += n;
        }
        double pressure = ColumnSolve.Job.stagePressure(design, design.feedStageNumber());
        double enthalpy = model.whole().flashTP(design.feedTemperatureKelvin(), pressure, feed.clone(), () -> {
        }).enthalpy() / total;
        var steam = design.steamFeeds().stream().map(s -> new ColumnSolve.Steam(share * s.molarFlowMolPerSecond(), s.temperatureKelvin(), Double.NaN)).toList();
        return ColumnSolve.run(new ColumnSolve.Job(DriftBands.Trigger.ENTHALPY, design, set, new ColumnSolve.Taken(feed, enthalpy, steam), null, ColumnComponents.Condenser.EXCHANGER,
                set.pumparoundsPerFeed(), pressure, ColumnSolve.Job.steamPressures(design), List.of()), model, V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO, () -> {
        });
    }
}
