package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.Activity;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import java.util.ArrayList;
import java.util.List;

/**
 * The recording of the tutorial card {@code pore} (batch 2026-12-11-catalyst-trickle-bed, T3): the pores of the shipped
 * NiMo design's pellet over the shop's residue test ({@link CatalystTrial.Feed#ATMOSPHERIC_RESIDUE}, its reference bed, held
 * at its temperature, in its steps), run on past the plug to {@link #SPAN_HOURS}
 * (the deposit has stopped there: the mouth meets the carriers) or to a spent catalyst: at each step the core's and the mouth's pore ({@link Activity}), and the mouth's after the
 * shop's burn. Written by {@code tools/tutorial-recordings/PoreLife}, held to the model by {@code PoreLifeRecordingTest}.
 */
public final class PoreLifeRecorder {
    public static final String DESIGN = "nickel_molybdenum_1994", PACKAGE = "icheme:refinery";
    /** The recording's end, h: the plug is at 11 000 h, and nothing moves after it. */
    public static final double SPAN_HOURS = 14_000;

    private PoreLifeRecorder() {
    }

    /** At {@code hours} on stream: the pores as they stand and the mouth after the shop's burn, m; whether each mouth is plugged. */
    public record Row(double hours, double core, double mouth, double burntMouth, boolean plugged, boolean spent) {
    }

    /** The fresh pellet's pore and the free metal carriers' diameter, m; the rows; why the run ended before {@link #SPAN_HOURS}, or empty. */
    public record Run(double pore, double carrier, List<Row> rows, String ended) {
    }

    private static final class End extends RuntimeException {
        End(String why) {
            super(why, null, false, false);
        }
    }

    public static Run record() {
        var catalog = MaterialCatalog.bundled();
        return MaterialRuntime.with(catalog, PACKAGE, () -> {
            var feed = CatalystTrial.Feed.ATMOSPHERIC_RESIDUE;
            var bed = CatalystTrial.bed(catalog, PACKAGE);
            var pellet = Pellet.of(catalog.catalysts().designs().get(DESIGN).design(), catalog.catalysts());
            var reactor = CatalystTrial.reference(pellet.design(), pellet, feed.pascal);
            var axis = bed.axis();
            // the shop's test's streams (CatalystTrial.test)
            double volume = reactor.zones().getFirst().catalystKilograms() / pellet.bulkDensity(), oil = feed.spaceVelocity * volume / 3600;
            var stream = CatalystTrial.oil(feed, bed, oil * CatalystTrial.standardDensity(feed, bed));
            var gas = BedStream.empty(axis.components().size(), axis.tags().size());
            gas.moles()[axis.hydrogen()] = feed.gasToOil * oil / CatalystTrial.NORMAL_CUBIC_METRE;
            var held = new CatalystTrial.Held(bed.thermo(), feed.kelvin);
            var flash = (Phases) bed.thermo().tp(feed.kelvin, feed.pascal, stream.plus(gas).moles(), () -> {
            });
            var inlet = new BedStream(stream.moles(), stream.tags(), flash.enthalpy());
            var hydrogen = new BedStream(gas.moles(), gas.tags(), 0);
            var catalysts = BedSolve.Catalysts.of(reactor, catalog.catalysts());
            double carrier = Regeneration.freeCarrier(bed.records());
            var rows = new ArrayList<Row>();
            BedLife.Solve solve = (hours, states, mark) -> {
                var state = states.getFirst();
                var now = Activity.of(pellet, state, 1);
                var burnt = Regeneration.burn(pellet, state, Regeneration.SHOP_KELVIN, Regeneration.SHOP_HOURS).state();
                boolean spent = Regeneration.spent(pellet, state, carrier);
                rows.add(new Row(hours, now.corePore(), now.mouthPore(), Activity.of(pellet, burnt, 1).mouthPore(), Regeneration.plugged(pellet, state, carrier), spent));
                if (spent) throw new End("spent");
                var outcome = BedSolve.solve(new BedSolve.Inputs(reactor, catalysts, bed.records(), axis, bed.cuts(), states, inlet, hydrogen, List.of(),
                        CatalystTrial.STEP_HOURS), held, () -> {
                });
                if (outcome instanceof BedSolve.Refused r) throw new End(r.reason());
                var s = (BedSolve.Solved) outcome;
                return new BedLife.Solved(s.passes(), s.conditions(), s.classes(), s.readings());
            };
            String ended = "";
            try {
                BedLife.run(List.of(pellet), List.of(CatalystState.fresh(1)), solve, SPAN_HOURS, CatalystTrial.STEP_HOURS, new double[0], carrier);
            } catch (End end) {
                ended = end.getMessage();
            }
            return new Run(pellet.poreDiameter(), carrier, List.copyOf(rows), ended);
        });
    }

    /** The recording's file: one row a line, the numbers whole. */
    public static String toJson(Run run) {
        var out = new StringBuilder("{\n  \"design\": \"" + DESIGN + "\",\n  \"feed\": \"" + CatalystTrial.Feed.ATMOSPHERIC_RESIDUE.key + "\",\n  \"pore\": " + run.pore()
                + ",\n  \"carrier\": " + run.carrier() + ",\n  \"rows\": [\n");
        for (int i = 0; i < run.rows().size(); i++) {
            var r = run.rows().get(i);
            out.append("    { \"hours\": ").append(r.hours()).append(", \"core\": ").append(r.core()).append(", \"mouth\": ").append(r.mouth()).append(", \"burnt_mouth\": ")
                    .append(r.burntMouth()).append(", \"plugged\": ").append(r.plugged()).append(", \"spent\": ").append(r.spent()).append(i + 1 < run.rows().size() ? " },\n" : " }\n");
        }
        return out.append("  ]\n}\n").toString();
    }
}
