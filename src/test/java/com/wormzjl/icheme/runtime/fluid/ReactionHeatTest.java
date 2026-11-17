package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A connection's reaction heat (batch 2026-11-16-solute-reaction-system, WPK-3): {@code q |flow|} given to what passes it,
 * into the receiver, booked as a {@code REACTION} boundary at the connection; not a side's {@code HEAT}; an island holding
 * one does not certify. Steam with 3 % of air burning coke at 700 °C gives about 69.5 kJ per kg of gas (32 K at
 * 2 200 J/kg K); the steam's gasification at 900 °C takes 76.2 kJ/kg (35 K) (COMBUSTION_PLAN.md 4.1).
 */
class ReactionHeatTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final List<String> COMPOUNDS = List.of("Nitrogen");
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(COMPOUNDS);
    private static final PipeResistance.Geometry RUN = new PipeResistance.Geometry(10, .2, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final long LINE = 5, OUT = 6;
    private static final double BURN = 69.5e3, GASIFY = -76.2e3;

    /** 1 m3 of steam at {@code kelvin} and {@code pressure}. */
    private static FluidThermodynamics.State steam(double kelvin, double pressure) {
        var n = new double[MODEL.componentCount()]; n[n.length - 1] = 1;
        var once = MODEL.flashTP(kelvin, pressure, n, NOOP); n[n.length - 1] /= once.volume();
        return MODEL.flashTP(kelvin, pressure, n, NOOP);
    }
    /** Steam from a generator at {@code kelvin} through connection {@link #LINE} (reaction heat {@code q}) into a junction, then a plain run to a void. */
    private static PassiveNetwork line(double kelvin, double q, boolean shut) {
        var source = steam(kelvin, 2.0e5);
        var nodes = List.of(new PassiveNetwork.Reservoir(1, 0, source, NodeKind.GENERATOR), new PassiveNetwork.Reservoir(2, 0, steam(kelvin, 1.995e5), NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3, 0, steam(kelvin, 1.99e5), NodeKind.VOID));
        var feed = new PassiveNetwork.Pipe(LINE, 0, 1, RUN).withReactionHeat(q);
        return new PassiveNetwork(nodes, List.of(shut ? feed.withForbiddenDirections(3) : feed, new PassiveNetwork.Pipe(OUT, 1, 2, RUN)));
    }
    /** Two closed 1 m3 vessels of steam at 973.15 K, {@code a} and {@code b} Pa, joined by {@link #LINE} from the first to the second. */
    private static PassiveNetwork vessels(double a, double b, double q) {
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, steam(973.15, a)), new PassiveNetwork.Reservoir(2, 0, steam(973.15, b))),
                List.of(new PassiveNetwork.Pipe(LINE, 0, 1, RUN).withReactionHeat(q)));
    }
    private static PassiveIntervalSolver.Result solve(PassiveNetwork graph) {
        return new PassiveIntervalSolver(MODEL).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
    }
    private static double booked(PassiveIntervalSolver.Result result, BoundaryTransfer.Kind kind) {
        double sum = 0;
        for (var b : result.boundaries()) if (b.kind() == kind) { assertEquals(LINE, b.nodeId(), "at the connection"); sum += b.totalEnergyJoule(); }
        return sum;
    }
    private static long count(PassiveIntervalSolver.Result result, BoundaryTransfer.Kind kind) {
        return result.boundaries().stream().filter(b -> b.kind() == kind).count();
    }
    private static double moved(PassiveIntervalSolver.Result result) {
        for (var t : result.pipeTransfers()) if (t.pipeId() == LINE) return t.forward().massKg() + t.reverse().massKg();
        throw new AssertionError("no transfer at the connection");
    }
    /** The energy the island's own nodes gained over {@code result} against what its boundaries booked, J. */
    private static double[] balance(PassiveNetwork before, PassiveIntervalSolver.Result result) {
        double gained = 0, booked = 0, scale = 0;
        for (int n = 0; n < before.reservoirs().size(); n++) {
            if (before.reservoirs().get(n).fixed()) continue;
            gained += result.graph().reservoirs().get(n).inventory().internalEnergy() - before.reservoirs().get(n).inventory().internalEnergy();
        }
        for (var b : result.boundaries()) { booked += b.totalEnergyJoule(); scale = Math.max(scale, Math.abs(b.totalEnergyJoule())); }
        return new double[]{gained, booked, scale};
    }

    // 1 and 2. A burn warms the passing steam; the gasification cools it; booked as REACTION, q times the mass moved.
    @Test void aConnectionsReactionHeatIsBookedAndGivenToThePassingStream() {
        for (double[] c : new double[][]{{973.15, BURN}, {1173.15, GASIFY}}) {
            double kelvin = c[0], q = c[1];
            var without = solve(line(kelvin, 0, false));
            var graph = line(kelvin, q, false);
            var with = solve(graph);
            double moved = moved(with), reacted = booked(with, BoundaryTransfer.Kind.REACTION);
            assertEquals(0, count(without, BoundaryTransfer.Kind.REACTION), "no reaction heat, no booking");
            assertEquals(q * moved, reacted, 1e-12 * Math.abs(q * moved), "q x the mass moved");
            // The island's energy closing over the REACTION boundary exactly: two closed vessels, below (a junction's holdup
            // is a pseudo-boundary of the frozen step, not its inventory).
            double hot = with.graph().reservoirs().get(1).state().temperature(), cold = without.graph().reservoirs().get(1).state().temperature();
            var junction = without.graph().reservoirs().get(1).state();
            double cp = (MODEL.flashTP(cold + 1, junction.pressure(), com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(junction), NOOP).enthalpy() - junction.enthalpy()) / junction.mass();
            System.out.printf(Locale.ROOT, "WPK3_LINE %.2f K, q %.1f J/kg: %.6f kg/s moved %.9e kg over 5 s, REACTION %.9e J (q x moved %.9e); junction %.4f K against %.4f K: %+.3f K (q/cp %+.3f K, cp %.1f J/kg K)%n",
                    kelvin, q, moved / 5, moved, reacted, q * moved, hot, cold, hot - cold, q / cp, cp);
            assertTrue(q > 0 ? hot > cold : hot < cold, "warmer with the burn, cooler with the gasification");
            assertEquals(q / cp, hot - cold, .05 * Math.abs(q / cp), "the stream's temperature moves by q / cp");
        }
    }

    // Pitfall: a fixed receiver. The heat books at the connection; the void's EXCHANGE takes what arrives with it.
    @Test void aFixedReceiversExchangeTakesTheReactionHeat() {
        var nodes = List.of(new PassiveNetwork.Reservoir(1, 0, steam(973.15, 2e5), NodeKind.GENERATOR), new PassiveNetwork.Reservoir(3, 0, steam(973.15, 1.99e5), NodeKind.VOID));
        var with = solve(new PassiveNetwork(nodes, List.of(new PassiveNetwork.Pipe(LINE, 0, 1, RUN).withReactionHeat(BURN))));
        var without = solve(new PassiveNetwork(nodes, List.of(new PassiveNetwork.Pipe(LINE, 0, 1, RUN))));
        double reacted = booked(with, BoundaryTransfer.Kind.REACTION), in = 0, out = 0, in0 = 0, out0 = 0;
        for (var b : with.boundaries()) if (b.kind() == BoundaryTransfer.Kind.EXCHANGE) { if (b.nodeId() == 1) in += b.totalEnergyJoule(); else out += b.totalEnergyJoule(); }
        for (var b : without.boundaries()) if (b.kind() == BoundaryTransfer.Kind.EXCHANGE) { if (b.nodeId() == 1) in0 += b.totalEnergyJoule(); else out0 += b.totalEnergyJoule(); }
        System.out.printf(Locale.ROOT, "WPK3_FIXED generator %.9e J, void %.9e J, REACTION %.9e J: sum %.3e; without: %.9e, %.9e%n", in, out, reacted, in + out + reacted, in0, out0);
        assertEquals(BURN * moved(with), reacted, 1e-12 * reacted);
        assertEquals(0, in + out + reacted, 1e-9 * Math.abs(in), "what the void takes is what left the generator and the reaction heat");
        assertEquals(in, -out - reacted, 1e-9 * Math.abs(in));
    }

    // 3. No flow (a closed valve: the line's fitting mask both ways): no REACTION boundary, the same end state bit for bit as q = 0.
    @Test void aShutConnectionBooksNothingAndChangesNothing() {
        var with = solve(line(973.15, BURN, true));
        var without = solve(line(973.15, 0, true));
        assertEquals(0, with.averageMassFlows()[0], "shut");
        assertEquals(0, count(with, BoundaryTransfer.Kind.REACTION));
        for (int n = 0; n < with.graph().reservoirs().size(); n++) {
            var a = with.graph().reservoirs().get(n); var b = without.graph().reservoirs().get(n);
            assertEquals(b.state().temperature(), a.state().temperature(), 0, "node " + n);
            assertEquals(b.state().pressure(), a.state().pressure(), 0);
            assertEquals(b.inventory().internalEnergy(), a.inventory().internalEnergy(), 0);
            assertArrayEquals(b.inventory().moles(), a.inventory().moles(), 0);
        }
    }

    // 4. The heat goes to the receiver, whichever way the flow runs.
    @Test void theHeatGoesToTheReceiverInEitherDirection() {
        for (boolean reversed : new boolean[]{false, true}) {
            double a = reversed ? 2e5 : 3e5, b = reversed ? 3e5 : 2e5;
            var graph = vessels(a, b, BURN);
            var with = solve(graph); var without = solve(vessels(a, b, 0));
            int receiver = reversed ? 0 : 1, donor = 1 - receiver;
            double reacted = booked(with, BoundaryTransfer.Kind.REACTION);
            var e = balance(graph, with);
            double warmed = with.graph().reservoirs().get(receiver).state().temperature() - without.graph().reservoirs().get(receiver).state().temperature();
            double other = with.graph().reservoirs().get(donor).state().temperature() - without.graph().reservoirs().get(donor).state().temperature();
            System.out.printf(Locale.ROOT, "WPK3_VESSELS %s: REACTION %.6e J (q x moved %.6e); the receiver %+.4f K, the donor %+.6f K against q = 0; energy gained %.9e, booked %.9e%n",
                    reversed ? "reversed" : "forward", reacted, BURN * moved(with), warmed, other, e[0], e[1]);
            assertTrue(reacted > 0);
            assertEquals(BURN * moved(with), reacted, 1e-12 * reacted);
            assertEquals(reacted, e[0], 1e-9 * reacted, "two closed vessels gain exactly the reaction heat");
            // The donor differs a little only because the warmer receiver's pressure cuts the flow it gives.
            assertTrue(warmed > 0 && Math.abs(other) < .1 * warmed, "the receiver takes it: " + warmed + " against " + other);
        }
    }

    // 5. On a heat side, the side's HEAT (what an exchanger's partner reads) is not the reaction heat.
    @Test void aSidesHeatIsNotItsReactionHeat() {
        var water = MODEL.flashTP(350, 3e5, unit(MODEL.componentCount() - 1, 350, 3e5), NOOP);
        var sink = MODEL.flashTP(300, 101_325, unit(MODEL.componentCount() - 1, 300, 101_325), NOOP);
        var side = new HeatSide(2, HeatCurve.Films.DEFAULT, new double[]{300, 300, 300, 300, 300, 300, 300, 300}, 0, 0);
        java.util.function.DoubleFunction<PassiveNetwork> graph = q -> new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, water, NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, water, NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, sink, NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(LINE, 0, 1, new PipeResistance.Geometry(10, .05, .000045, 0)).withHeat(side).withReactionHeat(q), new PassiveNetwork.Pipe(OUT, 1, 2, new PipeResistance.Geometry(10, .05, .000045, 0))));
        var with = solve(graph.apply(BURN)); var without = solve(graph.apply(0));
        double heat = ExchangerCoupling.heat(with, LINE), plain = ExchangerCoupling.heat(without, LINE), reacted = booked(with, BoundaryTransfer.Kind.REACTION);
        System.out.printf(Locale.ROOT, "WPK3_SIDE the side's HEAT %.9e J with q, %.9e J without (%.3e relative); REACTION %.9e J apart%n", heat, plain, Math.abs(heat / plain - 1), reacted);
        assertTrue(plain < 0 && reacted > 0);
        // The side's own heat moves only with the flow, which the warmer junction's pressure cuts; none of the REACTION joules is in it.
        assertEquals(plain, heat, 1e-3 * Math.abs(plain), "the coupling reads the side's own heat");
        assertTrue(Math.abs(heat - plain) < 1e-3 * reacted, "the reaction heat is not in the side's HEAT");
        assertEquals(BURN * moved(with), reacted, 1e-12 * reacted);
    }
    private static double[] unit(int water, double kelvin, double pressure) {
        var n = new double[MODEL.componentCount()]; n[water] = 1;
        n[water] /= MODEL.flashTP(kelvin, pressure, n, NOOP).volume();
        return n;
    }

    // 6. The codec: a graph with the input and a result with the boundary round trip.
    @Test void theReactionHeatAndItsBoundaryRoundTripThroughTheCheckpoint() {
        var graph = line(973.15, BURN, false);
        var result = solve(graph);
        var snapshot = new IslandCoordinator.Snapshot(7, 1, result.graph(), new IslandClock.Snapshot(100, 100, 0, 100), Optional.of(result), "READY");
        var checkpoint = new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry(EventPathWorld.DIM, "icheme:refinery", COMPOUNDS, snapshot)));
        var loaded = FluidCheckpointCodec.decode(FluidCheckpointCodec.encode(checkpoint, 100, key -> MODEL), key -> MODEL).islands().getFirst().snapshot();
        assertEquals(BURN, loaded.graph().pipes().getFirst().reactionHeat(), "the input rides on the graph");
        assertEquals(0, loaded.graph().pipes().get(1).reactionHeat());
        var read = loaded.lastResult().orElseThrow();
        assertEquals(booked(result, BoundaryTransfer.Kind.REACTION), booked(read, BoundaryTransfer.Kind.REACTION), 0, "the boundary bit for bit");
        assertEquals(count(result, BoundaryTransfer.Kind.REACTION), count(read, BoundaryTransfer.Kind.REACTION));
        // The flag byte's two bits: a reaction heat with and without a filter, and a plain run, round trip.
        var base = vessels(3e5, 2e5, 0);
        var filtered = new PassiveNetwork.Pipe(7, 0, 1, RUN).withFilter(InlineFilter.empty());
        var mixed = new PassiveNetwork(base.reservoirs(), List.of(base.pipes().getFirst().withReactionHeat(GASIFY), filtered.withReactionHeat(BURN), new PassiveNetwork.Pipe(8, 0, 1, RUN).withFilter(InlineFilter.empty())));
        var back = roundTrip(mixed).graph().pipes();
        assertEquals(GASIFY, back.get(0).reactionHeat()); assertNull(back.get(0).filter());
        assertEquals(BURN, back.get(1).reactionHeat()); assertEquals(mixed.pipes().get(1).filter(), back.get(1).filter(), "the filter before the heat");
        assertEquals(0, back.get(2).reactionHeat()); assertEquals(mixed.pipes().get(2).filter(), back.get(2).filter());
        // A flag above 3 is refused: the island unit of one plain run, its flag byte set to 4. The byte is the one place where
        // the unit with q = 0 holds 0, the unit with q != 0 holds 2 and all that follows is the same, the heat's 8 bytes between
        // (the state's length before it differs by those 8).
        var plain = image(vessels(3e5, 2e5, 0)); var reacting = image(vessels(3e5, 2e5, BURN));
        var a = CheckpointImages.unitBytes(plain, 7); var b = CheckpointImages.unitBytes(reacting, 7);
        assertEquals(a.length + 8, b.length, "one f64 more");
        int at = -1, found = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] != 0 || b[i] != 2 || !Arrays.equals(a, i + 1, a.length, b, i + 9, b.length)) continue;
            at = i; found++;
        }
        assertEquals(1, found, "one flag byte: 0 for q = 0, 2 for q != 0, the heat after it");
        var bad = a.clone(); bad[at] = 4;
        var damaged = CheckpointImages.withUnit(plain, 7, bad);
        var refused = assertThrows(RuntimeException.class, () -> FluidCheckpointCodec.decode(damaged, key -> MODEL));
        System.out.println("WPK3_FLAG4 refused: " + refused.getMessage());
        assertTrue(String.valueOf(refused.getMessage()).contains("invalid connection flags 4") || refused.getCause() != null && String.valueOf(refused.getCause().getMessage()).contains("invalid connection flags 4"), refused.toString());
    }
    private static FluidCheckpointCodec.Image image(PassiveNetwork graph) {
        var snapshot = new IslandCoordinator.Snapshot(7, 1, graph, new IslandClock.Snapshot(100, 100, 0, 100), Optional.empty(), "READY");
        return FluidCheckpointCodec.encode(new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry(EventPathWorld.DIM, "icheme:refinery", COMPOUNDS, snapshot))), 100, key -> MODEL);
    }
    private static IslandCoordinator.Snapshot roundTrip(PassiveNetwork graph) {
        return FluidCheckpointCodec.decode(image(graph), key -> MODEL).islands().getFirst().snapshot();
    }

    // 6b. The schema-30 corpus image, written by WP2c on state format 53 before WPK-3: its connections read without a reaction heat.
    @Test void anEarlierImagesConnectionsReadWithoutAReactionHeat() throws java.io.IOException {
        var folder = java.nio.file.Path.of("src/test/resources/compat/fluid/schema-30");
        var core = net.minecraft.nbt.NbtIo.readCompressed(folder.resolve("core.dat"), net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        var packs = new HashMap<Long, byte[]>();
        try (var files = java.nio.file.Files.list(folder)) { for (var file : files.toList()) { var name = file.getFileName().toString();
            if (name.startsWith("pack-") && name.endsWith(".bin")) packs.put(Long.parseLong(name.substring(5, name.length() - 4)), java.nio.file.Files.readAllBytes(file)); } }
        var image = new FluidCheckpointCodec.Image(core, packs);
        var network = FluidTestSupport.networkModel();
        // The store sends this image to its facts (the package's property data moved since WP2c). Read unit by unit as a load
        // decodes it, on this build's reader, every island state but one reads, each connection without a reaction heat; the one
        // left holds tags on the axis of 13 the image was written with (14 since the WP4 packages), refused at its nodes, before
        // any connection.
        var route = FluidCheckpointStore.memory(image).load(image.core(), key -> key.on(network), CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS, route.route());
        var index = FluidCheckpointCodec.readCore(image.core());
        var models = new HashMap<FluidCheckpointCodec.PackageKey, FluidThermodynamics>(); for (var key : index.packages()) models.put(key.key(), key.key().on(network));
        int refused = 0, read = 0, pipes = 0, filters = 0; String reason = null;
        for (var row : index.islands()) {
            FluidCheckpointCodec.IslandEntry entry;
            try { entry = FluidCheckpointCodec.island(image.packs().get(row.unit().pack()), row, index.epoch(), index.strings(), models); }
            catch (IllegalArgumentException e) { refused++; if (reason == null) reason = e.getMessage(); continue; }
            read++;
            for (var pipe : entry.snapshot().graph().pipes()) { pipes++; if (pipe.filter() != null) filters++; assertEquals(0, pipe.reactionHeat(), "pipe " + pipe.id()); }
        }
        System.out.printf(Locale.ROOT, "WPK3_CORPUS schema-30 (state format %d): the store's route %s (%s); %d island states read on this build, %d connections (%d with a filter), none with a reaction heat; %d refused before any connection: %s%n",
                core.getInt("StateFormat"), route.route(), route.reason(), read, pipes, filters, refused, reason);
        assertEquals(53, core.getInt("StateFormat"));
        assertTrue(pipes > 0, "the earlier states hold connections");
    }

    // 7. An island with the input does not certify; with q back at 0 it does.
    @Test void anIslandWithAReactionHeatDoesNotCertify() {
        for (double q : new double[]{BURN, 0}) {
            var before = vessels(2e5, 2e5, q);
            var issued = IslandCertificate.issue(new IslandCertificate.Summary(new IslandCertificate.Interval(0, 100, before, solve(before)), MODEL), CertificatePolicy.defaults());
            if (q != 0) assertEquals("a reaction heat on a connection", issued.refusal());
            else assertNotNull(issued.certificate(), issued.refusal());
        }
    }

    // 8. A REACTION plan sets the connection's heat; a slice without one clears it.
    @Test void aReactionPlanSetsAndClearsTheHeat() {
        var plain = vessels(3e5, 2e5, 0);
        var set = ShaftPlan.apply(plain, Map.of(LINE, ShaftPlan.reaction(GASIFY)));
        assertEquals(GASIFY, set.pipes().getFirst().reactionHeat(), "set, either sign");
        assertSame(set, ShaftPlan.apply(set, Map.of(LINE, ShaftPlan.reaction(GASIFY))), "the same plan changes nothing");
        assertEquals(0, ShaftPlan.apply(set, Map.of()).pipes().getFirst().reactionHeat(), "a slice without one sets 0");
        assertSame(plain, ShaftPlan.apply(plain, Map.of()), "none held, none planned: the same graph");
        assertThrows(IllegalArgumentException.class, () -> ShaftPlan.reaction(Double.NaN));
    }
}
