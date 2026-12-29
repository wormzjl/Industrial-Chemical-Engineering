package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A flow the solver does not tell from none states no fitting (batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 38). The island of coking seed 441 as it
 * was held: a tank of oil under gas joined to fittings of hot oil and of cold methane, its three supplies shut by their one-way ends, and flows of 1e-38 kg/s in its lines.
 */
class RestingFittingTest {
    private static final FluidThermodynamics MODEL = FluidTestSupport.networkModel();
    private static final Runnable NOOP = () -> {};

    /** {@code stock}: moles, from {@code first} on in the model's order, of a fitting its buffer. {@code energy}: a fitting's, J. */
    private record Node(NodeKind kind, double pressure, double kelvin, double energy, String first, double... stock) {
        double[] moles() {
            var n = new double[MODEL.componentCount()];
            int at = MODEL.components().indexOf(first);
            if (stock.length <= CUTS) System.arraycopy(stock, 0, n, at, stock.length);
            else {
                System.arraycopy(stock, 0, n, at, CUTS);
                for (int k = CUTS; k < stock.length; k++) n[MODEL.components().indexOf(LIGHTS.get(k - CUTS))] = stock[k];
            }
            return n;
        }
    }

    /** Methane and the crude's 18 cuts, then what else the tank holds. */
    private static final int CUTS = 19;
    private static final List<String> LIGHTS = List.of("Nitrogen", "Hydrogen", "Ethylene", "Propylene", "HydrogenSulfide");
    private static final List<Node> NODES = List.of(
            new Node(NodeKind.JUNCTION, 3964047.6466535027, 731.3777024923877, 5651818.758979761, "Methane", 2.821469033794637, 3.705749419331018E-5, 4.2932408727976113E-4, 3.1460873561185E-4, .0011452057886098715, .001027813739271136, .0015631671323537782, .01296609646861204, .013936240345361988, .01948900627413584, .026248411027814673, .034488535837525924, .04792836588320904, .06951482555900133, .1454800883555355, .5025575613145906, 1.3366019626281436, 2.5198648923553484, 1.744094223886837),
            new Node(NodeKind.JUNCTION, 3964047.6466535027, 731.382215697994, 538035.9489346249, "Methane", 1.909124816637266, 3.2624169213457954E-6, 3.787258280075348E-5, 2.7763141981526056E-5, 1.0124905195341761E-4, 9.094074394804265E-5, 1.383282656277438E-4, .0011485713915686052, .001237359854154256, .0017356118582219397, .0023473245305257683, .0031016751014316655, .00434173816963611, .006352912723206133, .013461583011366596, .04724679233464724, .127072959153089, .24005570837401707, .16617628646271299),
            new Node(NodeKind.RESERVOIR, 3964047.6466535027, 738.7368948880682, 0, "Methane", 135.94199035009888, .003616911353946093, .04190727495680151, .030710226464844264, 19.88015836016436, .10033792861910679, 16.194762704908364, 17.926403404929648, 22.293582396054592, 20.79267814601065, 20.441040824040513, 20.70382357290706, 21.25138438063357, 25.31642378439638, 37.18492046284128, 75.39385016891265, 142.4123994938226, 228.1093709000121, 145.28817986599802, 0, 9.742344870002386, 61.435903141706014, 37.92339700105309, .8193278966386763),
            new Node(NodeKind.JUNCTION, 3964047.6466535027, 357.417784190372, 252.39467914125558, "Methane", .15321639723553032, 1.1580760786560693E-11, 1.734160409026897E-10, 1.498492848561013E-10, 5.801906350039877E-10, 6.165801300933332E-10, 9.648129396206475E-10, 9.618539089809491E-9, 1.4302971945338082E-8, 2.7273025350465143E-8, 4.998058940824392E-8, 8.827911008764345E-8, 1.597319301388316E-7, 2.87823801336585E-7, 7.314987139680488E-7, 2.9159884900171288E-6, 8.263805526427572E-6, 1.5731697794692432E-5, 1.089628978704459E-5),
            new Node(NodeKind.GENERATOR, 184797.00946755236, 352.24526460496463, 0, "Water", 53976.89980712586),
            new Node(NodeKind.JUNCTION, 3964047.6466535027, 351.35252281216634, 5525.218046650797, "Methane", 3.8469912429363604),
            new Node(NodeKind.GENERATOR, 374672.29925455357, 338.93286936995685, 0, "Methane", 133.59584694469453),
            new Node(NodeKind.JUNCTION, 3964047.6466535027, 748.8232036758642, 3352661.355006036, "Methane", 1.826840872576206, 2.1833735421545302E-5, 2.529277700511653E-4, 1.8534271779253414E-4, 6.745682017933093E-4, 6.053961369030122E-4, 9.207198222149362E-4, .007636783118378803, .00820743113915959, .011476611872787318, .01545616090762784, .020309058781005352, .028230646188322214, .04097209744968715, .08587461881111201, .29742937848109263, .792701916382259, 1.4950485816689967, 1.0348096999462117),
            new Node(NodeKind.GENERATOR, 278036.99303238775, 753, 0, "Methane", .01593413770496581, .005297353801271654, .061377664273915555, .04497839153984449, .16373451472485814, .1469555294394442, .2235010760556124, 1.853974272062403, 1.992917207508572, 2.7874313879360124, 3.7551468515300597, 4.935938194220685, 6.863533485963758, 9.963479479049214, 20.882188716940625, 72.2924089219585, 192.57679994480083, 363.16745360475085, 251.36742127033753));
    /** From, to, bore (m), and the direction a supply forbids. */
    private static final double[][] LINES = {{0, 8, .05, 1}, {0, 5, .05, 0}, {0, 1, .05, 0}, {1, 7, .05, 0}, {1, 3, .01, 0}, {2, 7, .05, 0}, {3, 6, .01, 1}, {3, 5, .01, 0}, {4, 5, .05, 2}, {7, 8, .05, 1}};

    /** What the first fitting showed as it was held: its oil under the methane that had passed over it, {@link #METHANE} of 9.196 mol. */
    private static final double METHANE = .7593, SHOWN = 9.196;

    /** The island, its tank at {@code share} of the pressure it was held at. */
    private static PassiveNetwork island(double share) {
        var nodes = new ArrayList<PassiveNetwork.Reservoir>();
        for (int k = 0; k < NODES.size(); k++) {
            var node = NODES.get(k);
            var n = node.moles();
            var state = MODEL.flashTP(node.kelvin(), node.pressure(), n, NOOP);
            switch (node.kind()) {
                case JUNCTION -> {
                    if (k == 0) {
                        var shown = n.clone();
                        double oil = PhaseLayout.sum(n) - n[0];
                        for (int c = 0; c < n.length; c++) shown[c] = c == 0 ? METHANE * SHOWN : n[c] / oil * (1 - METHANE) * SHOWN;
                        state = MODEL.flashTP(node.kelvin(), node.pressure(), shown, NOOP);
                    }
                    nodes.add(new PassiveNetwork.Reservoir(k + 1, 0, state, node.kind(), PassiveNetwork.unsizedJunction(state).with(n, node.energy(), SolidInventory.EMPTY)));
                }
                case RESERVOIR -> {
                    double volume = state.volume(), fills = volume / MODEL.flashTP(node.kelvin(), share * node.pressure(), n, NOOP).volume();
                    for (int c = 0; c < n.length; c++) n[c] *= fills;
                    state = MODEL.flashTP(node.kelvin(), share * node.pressure(), n, NOOP);
                    nodes.add(new PassiveNetwork.Reservoir(k + 1, 0, state, node.kind(), new PassiveNetwork.Inventory(volume, n, state.internalEnergy()).withRigid(true)));
                }
                default -> nodes.add(new PassiveNetwork.Reservoir(k + 1, 0, state, node.kind()));
            }
        }
        var pipes = new ArrayList<PassiveNetwork.Pipe>();
        for (var line : LINES)
            pipes.add(new PassiveNetwork.Pipe(100 + pipes.size(), (int) line[0], (int) line[1], List.of(new PipeResistance.Geometry(1, line[2], PipeResistance.DEFAULT_ROUGHNESS_METRES, 0)),
                    new FlowControl.Passive(), 0, null, PassiveNetwork.PhasePort.BULK, PassiveNetwork.PhasePort.BULK, (int) line[3], List.of(), 0));
        return new PassiveNetwork(nodes, pipes);
    }

    @ParameterizedTest
    @CsvSource({"1, 4", ".46, .4", ".475, 4", ".415, .1", ".7, 4"})
    void aFittingNothingReachesShowsWhatItHolds(double share, double seconds) {
        var island = island(share);
        var result = new PassiveIntervalSolver(MODEL).solve(island, seconds, new PassiveIntervalSolver.Settings(4, 4, 200), NOOP);
        assertEquals(0, result.rejectedSubsteps(), result.rejectionReasons().toString());
        for (double flow : result.averageMassFlows()) assertEquals(0, flow, 1e-2, "the island is at rest");
        var fitting = result.graph().reservoirs().get(0);
        assertFalse(PhaseActiveSet.apart(MODEL, fitting, fitting.state()), "its state is its contents'");
        assertTrue(fitting.state().temperature() > 700, "hot oil, not the methane beside it: " + fitting.state().temperature() + " K");
    }

    /**
     * A fitting of oil and gas at 731 K that is stated with the methane passing over it: split as the oil was, a part of that methane would be a liquid, and there is none at this temperature.
     * It has the phases a flash of what it is stated with gives. {@code own}: the share of its own contents in that.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0, .01, .3, 1})
    void aFittingIsStatedInThePhasesItsContentsHave(double own) {
        var node = NODES.get(1);
        double[] oil = node.moles(), gas = NODES.get(5).moles(), booked = new double[oil.length];
        var state = MODEL.flashTP(node.kelvin(), node.pressure(), oil, NOOP);
        assertTrue(state.liquidSlotVolume() > 0 && state.vaporVolume() > 0);
        for (int c = 0; c < booked.length; c++) booked[c] = own * oil[c] / PhaseLayout.sum(oil) + (1 - own) * gas[c] / PhaseLayout.sum(gas);
        var stated = ConservativeTransport.repartition(MODEL, state, booked);
        assertArrayEquals(booked, PhaseLayout.totalAmounts(stated), 1e-14, "no amount is changed");
        assertEquals(state.temperature(), stated.temperature());
        assertEquals(state.pressure(), stated.pressure());
        if (own < .1) assertEquals(MODEL.flashTP(node.kelvin(), node.pressure(), booked, NOOP).volume(), stated.volume(), 1e-12 * stated.volume(), "the flash's phases");
        if (own == 0) assertEquals(0, stated.liquidSlotVolume(), "methane is no liquid here");
    }

    /**
     * Fittings 0, 1, 3 and 5 are a ring: no order of them balances its flows, and what comes to one differs from what goes on by the solve's residual. One whose liquid stands takes that
     * in or gives it. {@code flow}, kg/s, goes round, {@code off} of it missing where it comes to the standing one, or where it leaves.
     */
    @ParameterizedTest
    @CsvSource({"1e-20,.5,true", "1e-20,.5,false", "1e-9,1e-3,true", "1e-9,1e-3,false", "1e-3,1e-6,true", "1e-3,1e-6,false", "1e-3,1,true", "1e-3,1,false"})
    void aRingOfFittingsIsBookedWhateverItsFlowsLeaveOver(double flow, double off, boolean comes) {
        var graph = island(1);
        int[] ring = {0, 1, 3, 5};
        var states = graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList();
        var full = new ConservativeTransport.Emptying[states.size()];
        full[0] = new ConservativeTransport.Emptying(PassiveNetwork.bufferMass(graph.reservoirs().get(0), MODEL), 0, .0098, 0, 1).standing(states.get(0), 1e-6);
        double[] flows = new double[graph.pipes().size()];
        flows[2] = flows[4] = flows[7] = flow;
        flows[1] = -flow;
        flows[comes ? 1 : 2] *= 1 - off;
        var booked = ConservativeTransport.reconstruct(graph, states, flows, new double[flows.length], 1, MODEL, NOOP, null, false, null, null, full, null, null, null);
        double energy = 0;
        for (int k : ring) energy += booked.inventories().get(k).internalEnergy() - graph.reservoirs().get(k).inventory().internalEnergy();
        assertEquals(0, energy, 1e-8, "J");
        for (int c = 0; c < NODES.get(0).moles().length; c++) {
            double more = 0;
            for (int k : ring) {
                double now = booked.inventories().get(k).moles()[c];
                assertTrue(now >= 0);
                more += now - graph.reservoirs().get(k).inventory().moles()[c];
            }
            assertEquals(0, more, 1e-13, "mol of component " + c);
        }
        if (flow < 1e-10) assertEquals(states.get(0).temperature(), booked.states().get(0).temperature(), "nothing flows: it shows what it showed");
    }
}
