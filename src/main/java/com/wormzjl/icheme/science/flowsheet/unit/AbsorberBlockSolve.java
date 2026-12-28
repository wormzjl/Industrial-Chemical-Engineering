package com.wormzjl.icheme.science.flowsheet.unit;

import com.wormzjl.icheme.science.column.v3.V3AbsorberRun;
import com.wormzjl.icheme.science.column.v3.V3ColumnDisplayResult;
import com.wormzjl.icheme.science.column.v3.V3ColumnOutcome;
import com.wormzjl.icheme.science.flowsheet.Board;
import com.wormzjl.icheme.science.flowsheet.Calculation;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFailure;
import com.wormzjl.icheme.science.flowsheet.Note;
import com.wormzjl.icheme.science.flowsheet.Report;
import com.wormzjl.icheme.science.flowsheet.SheetReactions;
import com.wormzjl.icheme.science.flowsheet.SheetTags;
import com.wormzjl.icheme.science.flowsheet.WiredUnit;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.plant.column.AbsorberColumn;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.SolventFoaming;
import com.wormzjl.icheme.science.plant.column.WaterTrays;
import java.util.List;
import java.util.stream.IntStream;
import org.jetbrains.annotations.Nullable;

import static com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit.BOTTOMS;
import static com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit.FEED;
import static com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit.OVERHEAD;
import static com.wormzjl.icheme.science.flowsheet.unit.ColumnUnit.SOLVENT;

/**
 * The solve of a column without a condenser on a sheet (batch 2026-12-25-amine-absorption, plan step A2.6): a gas under the last tray
 * and a solvent on the top one, through the running column's own solve ({@link AbsorberColumn}). The treated gas leaves at the top and
 * the rich solvent at the bottom with the rest of the moles and of the energy, so both balances close. There is no duty.
 *
 * <p>A running absorber's trays stand on the profile of the solve before and it asks again until they rest. A sheet is a steady state,
 * so each solve here goes on to there. With one stream alone, both pass as they came, as in a plant.</p>
 */
final class AbsorberBlockSolve implements Calculation.Law {
    /** The solves one pass takes to come to rest: a step of the feed took two to six over 756 steps of the running column. */
    private static final int SETTLING = 8;

    private final WiredUnit u;
    private final ColumnDoor door;
    private V3AbsorberRun.@Nullable Lagged lagged;
    /** Whether the trays held water on this run's last pass; null before one, so that a sheet's answer does not hang on the runs before it. */
    private @Nullable Boolean standing;

    AbsorberBlockSolve(WiredUnit u, ColumnDoor door) {
        this.u = u;
        this.door = door;
        var left = u.last() == null ? null : u.last().warm();
        if (left != null && left.absorber() != null && left.current(ColumnUnit.catalogFor(u.thermo(), left.seed().input().componentBasis()))) {
            lagged = left.absorber();
        }
    }

    Calculation calculation() {
        return new Calculation(u.id(), u.id(), List.of(u.wire(FEED), u.wire(SOLVENT)), List.of(u.out(OVERHEAD), u.out(BOTTOMS)), List.of(), List.of(), Calculation.Kind.BLOCK, this);
    }

    @Override public void solve(Board board, Report report) {
        var thermo = u.thermo();
        if (com.wormzjl.icheme.science.equipment.ColumnComponents.ejectorRequired(door.topPressure()))
            throw new FlowsheetFailure("column.absorber_vacuum");
        // Particles ride the solvent to the bottoms; a crystal melts into the stream that brings it.
        var inert = new ColumnBlockSolve.Solids(thermo);
        var gas = inert.fluid(board.stream(u.wire(FEED)), report);
        var solvent = inert.fluid(board.stream(u.wire(SOLVENT)), report);
        double above = door.pressure(1), below = door.pressure(door.stages() + 1);
        if (gas.empty() || solvent.empty()) {
            // A tear's first pass has one of the two; a sheet that ends so says it.
            if (!gas.empty()) report.note(Note.warning(u.id(), "column.no_solvent"));
            if (!solvent.empty()) report.note(Note.warning(u.id(), "column.no_gas"));
            var up = gas.empty() ? gas : thermo.heated(board.stream(u.wire(FEED)), 0, Math.min(gas.pressure(), above));
            u.write(board, report, OVERHEAD, up);
            u.write(board, report, BOTTOMS, solvent.empty() ? solvent : thermo.heated(board.stream(u.wire(SOLVENT)), 0, Math.min(solvent.pressure(), below)));
            leave(report);
            return;
        }
        if (gas.pressure() < below) report.note(Note.warning(u.id(), "column.inlet_pressure", FEED));
        if (solvent.pressure() < above) report.note(Note.warning(u.id(), "column.inlet_pressure", SOLVENT));
        report.start(lagged == null ? Report.Start.LEARNED : Report.Start.LAST);
        // The solvent's ions are its gases on water trays, at a molecule's enthalpy in it: the running column's reading.
        boolean water = WaterTrays.hold(thermo.model(), thermo.packageId(), solvent.amounts(), java.util.Objects.requireNonNull(solvent.state()), Double.NaN, standing, thermo.checkpoint());
        // Profiles of the other liquid are state on another basis.
        if (lagged != null && lagged.profile().input().chemistry() != null != water) lagged = null;
        standing = water;
        if (!water && WaterTrays.holdsAmine(thermo.axis(), solvent.amounts())) throw new FlowsheetFailure("column.unserved");
        double[] lean = solvent.amounts();
        double brought = solvent.enthalpy();
        var took = solvent;
        var model = thermo.tagModel();
        var freed = water ? WaterTrays.freed(model.aqueous(), solvent.tags(), lean.length) : null;
        if (freed != null && !freed.none()) {
            double joined = WaterTrays.on(thermo.axis()).dissolved(thermo.model(), freed, solvent.amounts(), solvent.temperature(), solvent.pressure()), mass = 0;
            for (int i = 0; i < lean.length; i++) {
                lean[i] += freed.moles()[i];
                mass += freed.moles()[i] * thermo.molarMass(i);
            }
            brought += joined;
            report.enters(mass, joined);
            took = solvent.withTags(model.adopt(model.less(solvent.tags().kg(), freed.kg())));
        }
        var answer = answer(gas, solvent, lean, brought, water, above, below, inert.held().massKg());
        var accepted = (V3ColumnOutcome.Success) answer.outcome();
        if (!answer.settled()) report.note(Note.warning(u.id(), "column.trays_unsettled"));
        var notice = answer.salting() != null ? Note.warning(u.id(), "column.salt_treated", String.valueOf(answer.salting().kelvin()), String.valueOf(answer.salting().point())) : ColumnBlockSolve.notice(u.id(), answer.notice());
        if (notice != null) report.note(notice);

        var table = answer.table();
        var met = table.meet(gas.amounts(), lean);
        var treated = table.products().get(table.product(Port.OFF_GAS, 0));
        var rich = table.products().get(table.product(Port.BOTTOMS, 0));
        var up = thermo.at(AbsorberColumn.treated(thermo.model(), treated, met.top(), thermo.checkpoint()));
        double entered = gas.enthalpy() + brought;
        var down = thermo.atEnthalpy(rich.pressure(), entered - up.enthalpy() + inert.enthalpy(), met.bottom(), rich.temperature(), inert.held());
        for (var out : List.of(up, down)) {
            var solid = ColumnSolve.frozen(thermo.model(), out.temperature(), out.pressure(), out.amountsView(), out.enthalpy(), thermo.checkpoint());
            if (solid != null) throw ColumnBlockSolve.failure(solid.compound(), out == up ? OVERHEAD : BOTTOMS, out.temperature(), solid.crystal());
        }
        var cold = accepted.result().inspection().map(i -> ColumnSolve.coldestTray(thermo.model(), i, Math.min(up.temperature(), down.temperature()), thermo.checkpoint())).orElse(null);
        if (cold != null) throw ColumnBlockSolve.failure(cold.compound(), cold.node(), cold.temperature(), cold.solid().crystal());

        // The tags: the sump's records, then what is dissolved goes down with the solvent and the rest where its compound goes.
        var bottom = SheetReactions.bottom(thermo, SheetTags.mix(thermo, List.of(gas, took)), List.of(up, down), 1, door.diameter(), report);
        if (bottom.bottoms() != down) report.leaves(0, down.enthalpy() - bottom.bottoms().enthalpy());
        var tagged = water ? SheetTags.water(thermo, bottom.pooled(), List.of(up, bottom.bottoms()), report, table, new int[] {table.product(Port.OFF_GAS, 0), table.product(Port.BOTTOMS, 0)}, 1)
                : SheetTags.contact(thermo, bottom.pooled(), up, bottom.bottoms());
        u.write(board, report, OVERHEAD, tagged.get(0));
        u.write(board, report, BOTTOMS, tagged.get(1));
        report.display(V3ColumnDisplayResult.fromAccepted(accepted));
        leave(report);
        report.reading("feed_temperature", table.reference().feedTemperature());
        report.reading("solvent_temperature", table.reference().solvent().temperature());
        double loading = WaterTrays.loading(thermo.axis(), met.bottom());
        if (water && !Double.isNaN(loading)) report.reading("loading", loading);
    }

    /** The solve on {@code gas} and {@code solvent}, whose moles are {@code lean} and bring {@code watts} with its ions as gases. */
    private AbsorberColumn.Answer answer(FlowStream gas, FlowStream solvent, double[] lean, double watts, boolean water, double above, double below, double particles) {
        var thermo = u.thermo();
        try {
            var design = door.absorber(thermo.packageId(), thermo.axis(), gas.amounts(), gas.temperature(), lean, solvent.temperature(), water);
            double[] charge = water ? WaterTrays.charges(thermo.tagModel().aqueous(), solvent.tags()) : new double[2];
            var dirt = SolventFoaming.Dirt.of(thermo.tagModel(), solvent.tags(), 1, particles);
            var catalog = ColumnUnit.catalogFor(thermo, water);
            int[] at = IntStream.range(0, thermo.axis().size()).toArray();
            var set = Setpoints.absorber(gas.total(), solvent.mass());
            AbsorberColumn.Answer answer = null;
            for (int k = 0; k < SETTLING && (answer == null || !answer.settled()); k++) {
                answer = AbsorberColumn.solve(thermo.model(), catalog, thermo.axis(), at, design, set, new AbsorberColumn.Inlet(gas.amounts(), gas.enthalpy(), below, gas.temperature()),
                        new AbsorberColumn.Inlet(lean, watts, above, solvent.temperature()), water, charge[0], charge[1], dirt, lagged, thermo.checkpoint());
                if (!(answer.outcome() instanceof V3ColumnOutcome.Success)) throw new FlowsheetFailure("column.failed", ((V3ColumnOutcome.Failure) answer.outcome()).summary());
                lagged = answer.next();
            }
            return answer;
        } catch (IllegalArgumentException | com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException refused) {
            throw new FlowsheetFailure("column.failed", String.valueOf(refused.getMessage()));
        }
    }

    private void leave(Report report) {
        if (lagged != null) report.warm(new Report.Warm(lagged.profile(), Double.NaN, java.util.Map.of(), lagged));
    }
}
