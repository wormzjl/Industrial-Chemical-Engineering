package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.ExchangerRelay;
import com.wormzjl.icheme.science.fluid.network.HeatCurve;
import com.wormzjl.icheme.science.plant.column.*;
import com.wormzjl.icheme.science.column.v3.*;

import org.junit.jupiter.api.Test;

import java.util.List;

class ColumnProbeTest {
    @Test
    void nozzlePhaseCompositionsUseTheirOwnAmountsAndBothBases() {
        var sample = ColumnOperation.transferredComposition(OperationView.CompositionKind.FEED, 0,
                List.of("N-butane", "Water", "Nitrogen"), new double[] {.058, .018, .028},
                new double[][] {{2, 0, 0}, {0, 1, 0}, {0, 1, 2}}, 321.25, 133_700, 2);
        var state = sample.state();
        assertNotNull(state);
        assertEquals(OperationView.ReadingSource.NOZZLE, state.source());
        assertEquals(321.25, state.temperature());
        assertEquals(133_700, state.pressure());
        assertEquals(3, state.molarFlow(), 1e-12);
        assertEquals(.104, state.massFlow(), 1e-12);
        assertEquals(List.of(OperationView.FluidPhase.ORGANIC, OperationView.FluidPhase.AQUEOUS, OperationView.FluidPhase.VAPOR),
                state.phases().stream().map(OperationView.PhaseShare::phase).toList());

        var vapor = state.phases().getLast();
        assertEquals(.5, vapor.moleFraction(), 1e-12);
        assertEquals(.074 / .208, vapor.massFraction(), 1e-12);
        assertEquals(List.of("Water", "Nitrogen"), vapor.fractions().stream().map(OperationView.Fraction::component).toList());
        assertEquals(1.0 / 3, vapor.fractions().getFirst().moleFraction(), 1e-12);
        assertEquals(.018 / .074, vapor.fractions().getFirst().massFraction(), 1e-12);
        assertEquals(new OperationView.Fraction("Water", 1, 1), state.phases().get(1).fractions().getFirst());
        assertEquals(2.0 / 6, sample.fractions().get(1).moleFraction(), 1e-12);
        assertEquals(.036 / .208, sample.fractions().get(1).massFraction(), 1e-12);
    }

    @Test
    void noDirectionalTransferInAnAcceptedIntervalPublishesZeroFluidFlow() {
        var sample = ColumnOperation.transferredComposition(OperationView.CompositionKind.FEED, 0,
                List.of("Water"), new double[] {.018}, new double[3][1], 321.25, 133_700, 2);
        var state = sample.state();
        assertNotNull(state);
        assertTrue(sample.fractions().isEmpty());
        assertEquals(0, state.molarFlow());
        assertEquals(0, state.massFlow());
        assertTrue(Double.isNaN(state.temperature()));
        assertTrue(Double.isNaN(state.pressure()));
    }

    @Test
    void coolerOutletUsesAcceptedHeatAndOnlyInterpolatesTheDispatchedCurve() {
        var curve = new HeatCurve(new double[] {0, 100_000, 250_000}, new double[] {300, 350, 450},
                new double[] {100, 100, 100});
        var stream = new ExchangerRelay.ColumnStream(curve, 250_000, 20);
        var read = ExchangerRelay.Read.column(20_000_000, 10, 430, 2_000_000, stream);

        var outlet = ExchangerCoupling.columnOutlet(read, 15_000_000, 10);
        assertNotNull(outlet);
        assertSame(curve, outlet.curve());
        assertEquals(400, outlet.temperature(), 1e-12);
        assertEquals(20, outlet.massFlow(), 1e-12);
        assertNull(ExchangerCoupling.columnOutlet(read, 50_001_000, 10), "outlet below the curve");
        assertNull(ExchangerCoupling.columnOutlet(read, 15_000_000, 0), "zero-duration booking");
        assertEquals(450, ExchangerCoupling.columnOutlet(read, 0, 10).temperature(), "zero heat transfer keeps the inlet temperature");
        assertNull(ExchangerCoupling.columnOutlet(read, -1, 10), "a cooling read cannot project heat in the other direction");
        assertNull(ExchangerCoupling.columnOutlet(null, 15_000_000, 10), "replay has no dispatched stream");

        var side = new ExchangerCoupling.Coupled(1, 2, ExchangerCoupling.SideKind.EXCHANGER);
        side.rememberColumnOutlet(read, 15_000_000, 10);
        side.rememberColumnOutlet(null, 18_000_000, 10);
        assertEquals(outlet, side.columnOutlet, "keep the last matched sample through replay");
        side.rememberColumnOutlet(read, 0, 10);
        assertEquals(450, side.columnOutlet.temperature(), "a new paired zero-duty interval updates the reference");
        side.rememberColumnOutlet(ExchangerRelay.Read.NONE, 0, 10);
        assertNull(side.columnOutlet, "an uncoupled read clears the old modeled stream");
    }

    @Test
    void internalMassReadingsUseTheCyclesTotalFeedBasisIncludingWater() {
        var world = new EventPathWorld();
        var axis = List.of("hc", "Water");
        var ops =
                new ColumnOperation(
                        world.ledger,
                        world.registry,
                        world.coordinator,
                        axis,
                        new double[] {.1, .018});
        var input =
                new V3ColumnInput(
                        1,
                        "test:probe",
                        "test:probe",
                        new V3ComponentBasis(List.of("hc")),
                        new double[] {90},
                        450,
                        0,
                        1,
                        300000,
                        0,
                        List.of(
                                new V3ColumnSpecification.CondenserOutletTemperature(330),
                                new V3ColumnSpecification.OrganicRefluxRatio(1),
                                new V3ColumnSpecification.ReboilerDuty(1000)),
                        List.of());
        var condenser =
                new V3ColumnInspection.Node(330, 300000, 10, 0, 0, 0, List.of(1.), List.of(0.));
        var sump = new V3ColumnInspection.Node(450, 300000, 50, 20, 3, 0, List.of(1.), List.of(1.));
        var accepted =
                new V3ColumnInspection(
                        input,
                        List.of(condenser, sump),
                        new V3AcceptanceAudit(
                                List.of(
                                        V3AcceptanceAudit.Check.pass(
                                                "fixture",
                                                0,
                                                0,
                                                "bounded accepted reading fixture"))));
        var settings =
                new Setpoints(200, 100, 330, 1, 10, new double[0], new double[0], new double[0]);
        var ref =
                new SplitTable.Reference(
                        new double[] {.9, .1},
                        0,
                        30,
                        new double[0],
                        .5,
                        settings,
                        450,
                        new double[0]);
        var table =
                new SplitTable(
                        axis,
                        List.of(
                                new SplitTable.Product(
                                        Port.BOTTOMS, 0, new double[] {1, 1}, 450, 300000)),
                        10,
                        new double[0],
                        -10,
                        ref,
                        new boolean[] {true, true});
        var readings = ops.probes(accepted, table);
        assertNotNull(readings);
        assertEquals(1. / 100, readings.refluxPerFeed(), 1e-12);
        assertEquals(
                (2 + 3 * .018) / 100,
                readings.vapourPerFeed(),
                1e-12,
                "water vapor contributes mass; feed water remains in the cycle denominator");
        assertEquals(330, readings.refluxTemperature());
        assertEquals(450, readings.bottomTemperature());
    }

    /**
     * T6 (batch 2026-11-10-column-failure-modes, W3.3): the live pressure drop equals the solved one at the table's own
     * throughput, and at half that feed its dry part falls by the square while the liquid head stands; a table without
     * hydraulics has no reading.
     */
    @Test
    void theLiveDropIsTheSolvedOneAtTheTablesFeedAndItsDryPartGoesWithTheSquare() {
        var axis = List.of("hc", "Water");
        var settings = new Setpoints(200, 100, 330, 1, 10, new double[0], new double[0], new double[0]);
        // The table solved at half the design rate: 100 mol/s.
        var ref = new SplitTable.Reference(new double[] {.9, .1}, 0, 30, new double[0], .5, settings, 450, new double[0]);
        var bare = new SplitTable(axis, List.of(new SplitTable.Product(Port.BOTTOMS, 0, new double[] {1, 1}, 450, 300000)), 10, new double[0], -10, ref,
                new boolean[] {true, true});
        var table = bare.withFlood(new SplitTable.Flood(.006, 30, false, 6_400, 15_600));
        assertEquals(22_000, ColumnOperation.drop(table, 100), 1e-9, "the solved drop at the table's feed");
        assertEquals(1_600 + 15_600, ColumnOperation.drop(table, 50), 1e-9, "half the feed: a quarter of the dry drop, the liquid head as solved");
        assertEquals(0, ColumnOperation.drop(table, 0), "no vapour, no drop");
        assertTrue(Double.isNaN(ColumnOperation.drop(bare, 100)), "no hydraulics, no reading");
    }
}
