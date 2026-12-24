package com.wormzjl.icheme.client.gui.screens.inventory;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn.Texts;
import com.wormzjl.icheme.client.gui.common.ProcessEquipmentFigure.Kind;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProcessOverviewDataTest {
    private static final Texts KEYS = (key, values) -> key;

    @Test
    void localKindHasAnOverviewBeforeTheFirstPublication() {
        var pipe = ProcessOverviewData.of(TopologyCompiler.Kind.PIPE).view(null, null, null, Double.NaN, KEYS, KEYS);
        assertEquals(Kind.PIPE, pipe.figure().kind());
        assertFalse(pipe.sources().getFirst().sampled());
        assertEquals(Kind.SAFETY_VALVE, ProcessOverviewData.safetyValve().view(null, null, null, Double.NaN, KEYS, KEYS).figure().kind());
        var filter = ProcessOverviewData.of(TopologyCompiler.Kind.FILTER).view(null, null, null, Double.NaN, KEYS, KEYS);
        assertTrue(filter.sources().getFirst().inventory());
        assertFalse(filter.sources().getFirst().sampled());
        assertEquals(Kind.KETTLE, ProcessOverviewData.kettle().view(null, null, null, Double.NaN, KEYS, KEYS).figure().kind());
        assertEquals(Kind.STILL, ProcessOverviewData.still().view(null, null, null, Double.NaN, KEYS, KEYS).figure().kind());
    }

    /** 4 kg forward and 2 kg back over 2 s: the meter's net 1 kg/s and 10 mol/s, not the 3 kg/s that passed. */
    @Test
    void divertingPipeShowsTheNetTransportOfAReversingIntervalAndDoesNotClaimPortConditions() {
        var transfer = new PipeTransfer(7, vapor(4, 40), vapor(2, 20));
        var data = menu(TopologyCompiler.Kind.PIPE,
                view(2, List.of(transfer)).withPipeInfo(FluidView.PipeInfo.empty(1)));
        var model = ProcessOverviewData.of(TopologyCompiler.Kind.DIVERTER_VALVE).view(data, null, "East", Double.NaN, KEYS, KEYS);
        var source = model.sources().getFirst();
        assertTrue(source.sampled());
        assertEquals(1, source.port().massFlow());
        assertEquals(10, source.port().phaseMoles()[2][0]);
        assertNull(source.port().temperature());
        assertNull(source.port().pressure());
        assertEquals("East", model.figure().runningValue());
    }

    @Test
    void connectedPipeAtZeroFlowCanBeCopiedWhileMissingTransportCannot() {
        var model = ProcessOverviewData.of(TopologyCompiler.Kind.PIPE);
        var idle = new FluidView.PipeInfo(vapor(0, 0),
                List.of(new FluidView.PipeConnection(7, 0, 0, 0, false)), false, false,
                new FluidView.Reading(305, 240000, false));
        var data = menu(TopologyCompiler.Kind.PIPE, view(2, List.of()).withPipeInfo(idle));
        var sample = model.view(data, null, null, Double.NaN, KEYS, KEYS).sources().getFirst();
        assertTrue(sample.sampled());
        assertEquals(0, sample.port().massFlow());
        assertEquals(240000, sample.port().pressure());
        var waiting = menu(TopologyCompiler.Kind.PIPE, view(0, List.of()).withPipeInfo(idle));
        var unavailable = model.view(waiting, null, null, Double.NaN, KEYS, KEYS).sources().getFirst();
        assertFalse(unavailable.sampled());
        assertNull(unavailable.port());
    }

    @Test
    void ejectorSuctionUsesOnlyItsOwnAcceptedPassage() {
        var suction = new PipeTransfer(PhysicalFluidTopology.ejectorIdentity(1), vapor(6, 60), vapor(0, 0));
        var other = new PipeTransfer(8, vapor(9, 90), vapor(0, 0));
        var model = ProcessOverviewData.of(TopologyCompiler.Kind.EJECTOR);
        var accepted = model.view(menu(TopologyCompiler.Kind.EJECTOR, view(2, List.of(other, suction))), null, null, Double.NaN, KEYS, KEYS);
        assertEquals(3, accepted.sources().getFirst().port().massFlow());
        assertTrue(accepted.sources().getFirst().sampled());
        assertFalse(accepted.sources().get(1).sampled());
        assertFalse(accepted.sources().get(2).sampled());
        var missing = model.view(menu(TopologyCompiler.Kind.EJECTOR, view(2, List.of(other))), null, null, Double.NaN, KEYS, KEYS);
        assertFalse(missing.sources().getFirst().sampled());
    }

    @Test
    void aPumpShowsItsTwoFlangesWithTheirOwnAcceptedConditions() {
        var componentRates = new double[][]{{0}, {20}, {0}};
        var volumeRates = new double[]{0, .01, 0};
        var suction = new FluidView.Port("BULK", 300.0, 160000.0, .36, componentRates, volumeRates);
        var discharge = new FluidView.Port("BULK", 300.0, 420000.0, .36, componentRates, volumeRates);
        var cell = new PhysicalFluidTopology.Position("minecraft:overworld", 0, 0, 0);
        var accepted = view(2, List.of(new PipeTransfer(7, vapor(4, 40), vapor(0, 0)))).withBoundaryNozzles(List.of(
                new FluidView.VesselNozzle(cell, PhysicalFluidTopology.Direction.WEST, true, true, suction, null),
                new FluidView.VesselNozzle(cell, PhysicalFluidTopology.Direction.EAST, true, true, null, discharge)));
        var model = ProcessOverviewData.of(TopologyCompiler.Kind.PUMP);
        var sources = model.view(menu(TopologyCompiler.Kind.PUMP, accepted), null, null, Double.NaN, KEYS, KEYS).sources();
        assertEquals(List.of("SUCTION", "DISCHARGE"), sources.stream().map(OverviewSample::key).toList());
        assertEquals(160000.0, sources.getFirst().port().pressure().doubleValue());
        assertEquals(420000.0, sources.getLast().port().pressure().doubleValue());

        var waiting = model.view(null, null, null, Double.NaN, KEYS, KEYS).sources();
        assertEquals(2, waiting.size());
        assertTrue(waiting.stream().noneMatch(OverviewSample::sampled));
    }

    @Test
    void aGasPurifierShowsItsThreeWorkingNozzlesAndNoOther() {
        var shape = com.wormzjl.icheme.testworld.HydroResidueUnit.SIZED.shape(com.wormzjl.icheme.testworld.HydroResidueUnit.PURIFIER);
        var overview = ProcessOverviewData.of(new com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel(net.minecraft.core.BlockPos.ZERO, shape), net.minecraft.core.BlockPos.ZERO).view(null, null, null, Double.NaN, KEYS, KEYS);
        assertEquals(Kind.PURIFIER, overview.figure().kind());
        var ports = overview.figure().ports();
        assertEquals(java.util.Set.of("vessel.role.feed", "vessel.role.product", "purifier.off_gas"), ports.stream().map(p -> p.label()).collect(java.util.stream.Collectors.toSet()));
        assertEquals(List.of("vessel.role.feed"), ports.stream().filter(p -> p.inlet()).map(p -> p.label()).toList());
        assertEquals(3, ports.size());
    }

    private static PipeTransfer.Stream vapor(double mass, double moles) {
        return new PipeTransfer.Stream(mass, new double[][]{{0}, {0}, {moles}}, new double[]{0, 0, moles * .01});
    }

    private static FluidView view(double seconds, List<PipeTransfer> history) {
        return new FluidView(1, 1, 100, 100, "", null, 0, history, null, seconds, List.of(), null);
    }

    private static FluidNetwork.MenuData menu(TopologyCompiler.Kind kind, FluidView view) {
        var controls = new FluidNetwork.Controls(300, 101325, .05, .000045, .01, 500000, new double[]{1});
        return new FluidNetwork.MenuData(kind, view, controls, List.of("water"), List.of(), "", Map.of(), List.of(.018015));
    }
}
