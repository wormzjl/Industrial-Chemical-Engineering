package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.DesalterField;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.world.level.block.VesselPorts;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A desalter's field in the engine (batch 2026-11-16-solute-reaction-system, WP6 P2): a 2 by 6 m desalter (12 m² of grids)
 * fed hot crude (pentane with a quarter of water by moles, 393.15 K, 20 bar) through its feed, its oil and brine outlets on
 * 0.05 m lines to 12 bar. Its liquid fills it and its nitrogen dissolves; a powered store then gives the field its law's
 * power at the committed temperature (about 5.1 kW at 120 °C), the liquid gains what the store loses, to one rounding of
 * the store's content, also in the slice its store runs short, and its oil leaves without water. With its store empty, or
 * gas in it, it draws nothing, heats nothing and its oil carries the fine drops' water; in a world whose machines need no
 * power the field stands with no store.
 */
class DesalterFieldWorldTest {
    static final EquipmentShape SMALL = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 2, 6, EquipmentShape.Heading.NORTH, 0);

    static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, y, z);
    }

    /** The desalter placed, fed and drained in {@code w}; its identity. With {@code fed} false no crude comes: it holds its nitrogen. */
    static long desalter(EventPathWorld w, boolean fed) {
        var ports = VesselPorts.of(SMALL, BlockPos.ZERO, p -> at(p.getX(), p.getY(), p.getZ()));
        var cell = ShapeRasterizer.fluidCell(SMALL);
        long id = w.placeDesalter(at(cell.x(), cell.y(), cell.z()), ports, SMALL.fluidGeometry(), SMALL.gridArea());
        double[] crude = new double[w.model.components().size()];
        crude[w.model.components().indexOf("N-pentane")] = .75;
        crude[w.model.components().indexOf("Water")] = .25;
        double[] nitrogen = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG).composition();
        for (var port : ports) {
            var c = port.cell();
            var f = port.face();
            boolean feed = port.port() == PassiveNetwork.PhasePort.BULK, source = feed && fed;
            w.place(c.x() + f.x, c.y() + f.y, c.z() + f.z, Kind.PIPE, PhysicalFluidTopology.Direction.NORTH, feed ? .1 : .05);
            w.place(c.x() + 2 * f.x, c.y() + 2 * f.y, c.z() + 2 * f.z, source ? Kind.GENERATOR : Kind.VOID, PhysicalFluidTopology.Direction.NORTH,
                    source ? new FluidDeviceSpec(1, 393.15, 2e6, crude) : new FluidDeviceSpec(1, 298.15, 1.2e6, nitrogen), feed ? .1 : .05);
        }
        return id;
    }

    static PassiveNetwork.Reservoir node(EventPathWorld w, long id) {
        for (var n : w.coordinator.observe(w.registry.owner(id)).graph().reservoirs()) if (n.id() == id) return n;
        throw new AssertionError("no desalter " + id);
    }

    static PassiveIntervalSolver.Result last(EventPathWorld w, long id) {
        return w.coordinator.lastResult(w.registry.owner(id)).orElseThrow();
    }

    /** The field's heat in a committed slice, J: its energy-only injection's boundary. */
    static double heat(PassiveIntervalSolver.Result result, long id) {
        double joules = 0;
        for (var b : result.boundaries())
            if (b.nodeId() == Separators.fieldKey(id) && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE) {
                for (double n : b.moles()) assertEquals(0, n, "the field moves no material");
                joules += b.totalEnergyJoule();
            }
        return joules;
    }

    @Test
    void aPoweredFieldDrawsItsLawsPowerAndTheLiquidGainsWhatTheStoreLoses() {
        var w = new EventPathWorld();
        var stores = w.separators(ElectricStores.Settings.DEFAULT);
        w.runTo(100);
        long id = desalter(w, true);
        w.beforeSolves = () -> stores.receive(id, 1_000_000, false);
        w.runTo(3000);
        var held = node(w, id);
        assertFalse(FluidThermodynamics.holdsPhase(held.state(), FluidThermodynamics.GAS), "its nitrogen dissolved");
        assertEquals(0, held.inventory().carried().waterInOil(), "the field's 2.2 mm drops settle the water");
        assertTrue(stores.powered(id));
        assertEquals(ElectricStores.Kind.DESALTER, stores.view(id).kind());
        // The refill off: each slice the store's loss is the liquid's gain, until the store runs short and stops.
        w.beforeSolves = () -> {};
        int slices = 0, short_ = 0;
        while (stores.powered(id)) {
            var before = last(w, id);
            double temperature = node(w, id).state().temperature(), joules = stores.fieldJoules(id);
            while (last(w, id) == before) w.tick();
            var slice = last(w, id);
            assertTrue(slice.graph().scheduledTransfers().isEmpty(), "the slice's input is resolved into its committed state");
            double gained = heat(slice, id), lost = joules - stores.fieldJoules(id), law = DesalterField.power(SMALL.gridArea(), temperature);
            if (gained == 0) break;
            assertEquals(gained, lost, Math.ulp(joules), "slice " + slices + ": the store's loss and the liquid's gain");
            double power = gained / slice.advancedSeconds();
            if (power < law * (1 - 1e-9)) short_++;
            else {
                assertEquals(law, power, 1e-9 * law, "the law at the committed temperature");
                assertEquals(5.09, power / 1e3, .05);
            }
            assertEquals(power, stores.view(id).power(), 1e-6 * power);
            slices++;
        }
        assertTrue(slices > 5, "slices on the store: " + slices);
        assertEquals(1, short_, "the slice the store ran short");
        w.runTo(w.ledger.onlineTick() + 400);
        assertFalse(stores.powered(id));
        assertEquals("NO POWER", stores.view(id).status());
        assertEquals(0, heat(last(w, id), id));
        assertTrue(node(w, id).inventory().carried().waterInOil() > .005, "the fine drops' water leaves with the oil: " + node(w, id).inventory().carried());
        w.assertKeptUp("a powered desalter");
    }

    @Test
    void anEmptyStoreOrGasGivesNoFieldAndNoHeat() {
        // No FE: its store stays empty, its unit unpowered.
        var w = new EventPathWorld();
        var stores = w.separators(ElectricStores.Settings.DEFAULT);
        w.runTo(100);
        long id = desalter(w, true);
        w.runTo(3000);
        assertFalse(stores.powered(id));
        assertEquals(0, stores.view(id).power());
        assertEquals(0, heat(last(w, id), id));
        assertTrue(node(w, id).inventory().carried().waterInOil() > .005, "the fine drops' water leaves with the oil: " + node(w, id).inventory().carried());
        // Gas: a full store, but no crude comes and the vessel holds its nitrogen.
        var g = new EventPathWorld();
        var full = g.separators(ElectricStores.Settings.DEFAULT);
        g.runTo(100);
        long gassing = desalter(g, false);
        g.beforeSolves = () -> full.receive(gassing, 1_000_000, false);
        g.runTo(1500);
        assertTrue(full.powered(gassing));
        assertTrue(FluidThermodynamics.holdsPhase(node(g, gassing).state(), FluidThermodynamics.GAS));
        assertEquals(0, full.view(gassing).power(), "gas shorts the grids");
        assertEquals(0, heat(last(g, gassing), gassing));
    }

    @Test
    void aWorldWhoseMachinesNeedNoPowerHoldsTheFieldWithNoStore() {
        var w = new EventPathWorld();
        var stores = w.separators(new ElectricStores.Settings(ElectricStores.Settings.DEFAULT.joulesPerFE(), false));
        w.runTo(100);
        long id = desalter(w, true);
        w.runTo(3000);
        var slice = last(w, id);
        double power = heat(slice, id) / slice.advancedSeconds();
        assertEquals(DesalterField.power(SMALL.gridArea(), node(w, id).state().temperature()), power, .01 * power);
        assertEquals(0, node(w, id).inventory().carried().waterInOil());
        assertEquals(Double.POSITIVE_INFINITY, stores.fieldJoules(id), "it runs free");
    }

    /**
     * A certified desalter (batch 2026-11-24-test-world-desalter, F6): its certificate holds the committed interval, the
     * field's heat resolved into its boundaries, so its replayed graph carries no slice input, it saves, and the next
     * dispatch sets the field once. The certificate held the unresolved interval before: the replay wrote the field's
     * injection into the island's graph and the next dispatch added it again (a duplicate identity).
     */
    @Test
    void aCertifiedFieldReplaysWithNoSliceInput() {
        var w = new EventPathWorld();
        w.separators(new ElectricStores.Settings(ElectricStores.Settings.DEFAULT.joulesPerFE(), false));
        w.runTo(100);
        long id = desalter(w, true);
        w.runTo(3000);
        while (w.coordinator.observe(w.registry.owner(id)).certificate().isEmpty() && w.ledger.onlineTick() < 20_000) w.tick();
        long owner = w.registry.owner(id);
        assertTrue(w.coordinator.observe(owner).certificate().isPresent(), "the fed desalter certifies: " + w.describe(owner));
        w.runTo(w.ledger.onlineTick() + 400);
        var replayed = w.coordinator.snapshot(owner);
        assertTrue(replayed.graph().scheduledTransfers().isEmpty(), "the replayed graph carries no slice input");
        assertFalse(w.entries().isEmpty(), "it saves");
    }

    /**
     * The terminals (WP6 P2): one FE port on a desalter with one transformer, one on each of two; each an occupied cell of
     * the structure (a cell the tank fills whole has no surface and is no block), the first the terminal box's. A port's energy goes to the unit at the structure's fluid cell
     * ({@code TerminalEnergy}), whichever terminal cell it is, so every terminal feeds the one store, the field's.
     */
    @Test
    void everyTerminalCellIsAPortOfTheOneStore() {
        var one = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, EquipmentShape.Heading.NORTH, 0);
        var two = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 24, EquipmentShape.Heading.EAST, 0);
        assertEquals(1, ShapeRasterizer.terminals(one).size());
        assertEquals(2, ShapeRasterizer.terminals(two).size());
        for (var shape : List.of(one, two, SMALL)) {
            var layout = ShapeRasterizer.layout(shape);
            var occupied = new HashSet<>(layout.shell());
            occupied.addAll(layout.interior());
            var terminals = ShapeRasterizer.terminals(shape);
            assertEquals(ShapeRasterizer.terminal(shape), terminals.getFirst());
            for (var cell : terminals) assertTrue(occupied.contains(cell), shape + ": its terminal at " + cell + ", a cell with a surface (a block)");
            assertEquals(terminals.size(), new HashSet<>(terminals).size());
        }
        var w = new EventPathWorld();
        var stores = w.separators(ElectricStores.Settings.DEFAULT);
        w.runTo(100);
        long id = desalter(w, true);
        w.runTo(200);
        assertTrue(stores.receive(id, 1000, false) > 0, "the field's store takes FE");
        assertEquals(ElectricStores.Kind.DESALTER, stores.view(id).kind());
    }
}
