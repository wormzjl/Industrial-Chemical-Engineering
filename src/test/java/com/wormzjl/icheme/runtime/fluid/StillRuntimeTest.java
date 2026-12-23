package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.column.still.StillColumn;
import com.wormzjl.icheme.science.plant.still.BatchStill;
import com.wormzjl.icheme.science.plant.still.NetworkStageThermo;
import com.wormzjl.icheme.science.plant.still.StillHead;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A batch still in the engine (batch 2026-11-09-batch-distiller, W3 to W5; BATCH_STILL_ENGINE.md), on the island coordinator
 * with {@link Stills} as its port hooks and every island solved at once, as the worker would:
 *
 * <ul>
 * <li>A solid-fired pot of hot water heats at its rating, boils out of its VAPOUR nozzle at its heat over water's latent heat,
 * burns its items' heat at the heater's efficiency and goes out with NO FUEL when the slot is empty.</li>
 * <li>An electric pot waits for power (NO POWER), then heats at its rating and draws its rating over its efficiency.</li>
 * <li>A pentane pot with its column and condenser distils: the head is cooler than the pot, the distillate richer in
 * isopentane than the charge, the water takes the condenser's duty, and every mole is in the pot, an account or a gift.</li>
 * <li>A diverter valve joins its inlet and the one outlet it is set to.</li>
 * </ul>
 */
class StillRuntimeTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final PipeResistance.Geometry STUB = new PipeResistance.Geometry(1, .05, .000045, 0);
    private static final long WATER = 20, POT = 21, DISTILLATE = 22, VENT = 23, BURNERS = 24, FUEL = 5;
    /** A 100 L pot: 0.50 m wide, 0.44 m² heated, 10.9 kW at full firing. */
    private static final double VOLUME = .1;
    /** One item of the solid still's fuel, J. */
    private static final double ITEM = 2e6;

    private static PhysicalFluidTopology.Position at(int x, int y, int z) {
        return new PhysicalFluidTopology.Position("minecraft:overworld", x, y, z);
    }

    private static PhysicalFluidTopology.Device plain(long id, int x, int z, Kind kind) {
        return PhysicalFluidTopology.Device.builder(id, at(x, 0, z), kind, EAST, STUB, new FlowControl.Passive()).build();
    }

    private static PhysicalFluidTopology.Port port(PhysicalFluidTopology.Position cell, PhysicalFluidTopology.Direction face, PassiveNetwork.PhasePort phase, PhysicalFluidTopology.ConnectionRole role) {
        return new PhysicalFluidTopology.Port(cell, face, phase, role);
    }

    /** The pot at (0, 0, 0) as {@code FluidWorldAuthority.placeStill} places it: closed with its VAPOUR nozzle east, or open (its head). */
    private static PhysicalFluidTopology.Device pot(BatchStill.Design design) {
        var ports = design.condenser() ? List.<PhysicalFluidTopology.Port>of() : List.of(port(at(0, 0, 0), EAST, PassiveNetwork.PhasePort.VAPOR, PhysicalFluidTopology.ConnectionRole.VESSEL));
        return PhysicalFluidTopology.Device.builder(POT, at(0, 0, 0), Kind.RESERVOIR, NORTH, STUB, new FlowControl.Passive()).ports(ports).heat(new HeatUnit(HeatSides.Unit.STILL, HeatSides.Side.POT, design.heatedArea(), 0)).build();
    }

    /** The condenser's water side, its inlet at (2, 0, 10) and its outlet at (4, 0, 10), partnered with the pot. */
    private static PhysicalFluidTopology.Device water(BatchStill.Design design) {
        var ports = List.of(port(at(2, 0, 10), WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                port(at(4, 0, 10), EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(WATER, at(2, 0, 10), Kind.HEAT_SIDE, NORTH, new PipeResistance.Geometry(1, .1, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0),
                new FlowControl.Passive()).ports(ports)
                .heat(new HeatUnit(HeatSides.Unit.STILL, HeatSides.Side.WATER, design.condenserArea(), POT)).build();
    }

    /** A liquid still's burners at (3, 0, 40), fed from the west, as {@code FluidWorldAuthority.placeStill} places them: a void carrying the still's fuel valve. */
    private static PhysicalFluidTopology.Device burners() {
        return PhysicalFluidTopology.Device.builder(BURNERS, at(3, 0, 40), Kind.VOID, NORTH, STUB, FlowControl.ControlValve.still())
                .ports(List.of(port(at(3, 0, 40), WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.VESSEL))).build();
    }

    /** A still outlet at (0, 0, {@code z}): a generator carrying the still's valve, its one port east. */
    private static PhysicalFluidTopology.Device outlet(long id, int z) {
        return PhysicalFluidTopology.Device.builder(id, at(0, 0, z), Kind.GENERATOR, NORTH, STUB, FlowControl.ControlValve.still())
                .ports(List.of(port(at(0, 0, z), EAST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.VESSEL))).build();
    }

    private static FluidThermodynamics.State per(FluidThermodynamics model, double[] fractions, double temperature, double pressure) {
        double[] n = fractions.clone();
        double volume = model.flashTP(temperature, pressure, n, () -> {
        }).volume();
        for (int c = 0; c < n.length; c++) n[c] /= volume;
        return model.flashTP(temperature, pressure, n, () -> {
        });
    }

    private static FluidThermodynamics.State water(FluidThermodynamics model, double temperature, double pressure) {
        double[] n = new double[model.componentCount()];
        n[n.length - 1] = 1;
        return per(model, n, temperature, pressure);
    }

    /** The pot's contents: {@code fill} of its volume of {@code liquid} (a cubic metre of it), the rest its vapour. */
    private static PassiveNetwork.Reservoir contents(FluidThermodynamics model, FluidThermodynamics.State liquid, double fill, boolean open) {
        double height = 1.1 * BatchStill.potDiameter(VOLUME);
        double[] n = PhaseLayout.totalAmounts(liquid);
        for (int c = 0; c < n.length; c++) n[c] *= fill * VOLUME;
        var inventory = new PassiveNetwork.Inventory(VOLUME, n, liquid.internalEnergy() * fill * VOLUME, SolidInventory.EMPTY, height, open, VesselGeometry.prism(VOLUME, height));
        return new PassiveNetwork.Reservoir(POT, 0, FluidTestSupport.inventoryState(model, liquid, inventory), PassiveNetwork.NodeKind.RESERVOIR, inventory);
    }

    /** A column solve the rig's worker holds: the tick it was asked in and its answer's delivery. */
    private record Solve(long tick, Runnable done) {
    }

    /**
     * The still's runtime: a coordinator on its own epoch whose worker solves each admitted slice at once (as
     * {@code ExchangerCouplingTest}'s does), the ledger with the still's facts, its electric stores and {@link Stills} as
     * the coordinator's ports. A column solve completes at the next drain, as the worker's would, or {@link #solveLag} ticks
     * after it was asked. An island's jobs may take {@link #lags} ticks, and an island's slices may be {@link #offset} (the
     * determinism gates).
     */
    private static final class Rig {
        final FluidThermodynamics model;
        final long[] epoch = {0};
        final Map<Long, IslandCoordinator.Attempt> attempts = new LinkedHashMap<>();
        final Map<Long, ProcessSolveJobs.FluidIslandCommand> commands = new HashMap<>();
        /** The column solves asked and not yet answered, each with the tick it was asked in. */
        final List<Solve> solved = new ArrayList<>();
        final Map<Long, Long> committed = new HashMap<>(), owners = new HashMap<>();
        /** By node: the heat booked (HEAT boundaries, J) and the moles given (EXCHANGE boundaries) over every committed span. */
        final Map<Long, Double> heat = new HashMap<>();
        final Map<Long, double[]> given = new HashMap<>();
        /** By node: the moles its EXCHANGE boundaries moved over every committed span, signed (a void's intake, a burner's fuel, negative). */
        final Map<Long, double[]> exchanged = new TreeMap<>();
        /** By node: the tags its boundaries moved over every committed span, per tag {@code direction * kg} (into the island positive; WP7b). */
        final Map<Long, double[]> tagged = new TreeMap<>();
        /** By node and boundary kind: the energy booked (J) over every committed span. */
        final Map<String, Double> energies = new TreeMap<>();
        final IslandCoordinator coordinator;
        final WorldTopologyLedger ledger;
        final ElectricStores stores;
        final Stills stills;
        int items, taken, solves;
        /**
         * Each column job as it was queued: the tick its commit landed in, its condenser outlet floor (K) and the end of the pot
         * slice whose commit asked it (its island's committed tick then: a tick of the slice grid, not of the worker's timing).
         */
        final List<double[]> jobs = new ArrayList<>();
        boolean feeding;
        long requests;
        /** By island: the ticks its jobs take to complete (0, the default: within the tick they were dispatched in), a worker's timing. */
        final Map<Long, Integer> lags = new HashMap<>();
        /** The ticks a column solve takes to answer (0, the default: at the next drain), the still's worker's timing. */
        int solveLag;
        /** By request: the tick its job was dispatched in. */
        final Map<Long, Long> submitted = new HashMap<>();
        /** The fences that offset islands' slices ({@link #offset}), by event: each island's, released once it reached it. */
        final Map<UUID, Long> offsets = new LinkedHashMap<>();
        /** By island: each span a certificate's replay booked (its committed tick before and after), in the order they were booked. */
        final Map<Long, List<List<Long>>> replays = new TreeMap<>();
        /** The solve service refuses every still job asked from {@link #refuseFrom} to before {@link #refuseUntil} (at capacity, a machine's load); never by default. */
        long refuseFrom = Long.MAX_VALUE, refuseUntil = Long.MIN_VALUE;
        int refused;
        /** Each column job the service took, by its contents: the pot's moles, its temperature, the reflux and the condenser outlet. */
        final List<List<Object>> asked = new ArrayList<>();

        Rig(FluidThermodynamics model, WorldTopologyLedger.FluidBasis basis, List<PhysicalFluidTopology.Device> devices, Map<Long, PassiveNetwork.Reservoir> states, StillUnit unit) {
            this(model, basis, devices, states, unit, new double[model.componentCount()]);
        }

        /** The rig with the fuels' lower heating values {@code heatingValues} (J/mol, by component): a liquid still's burners fire on them. */
        Rig(FluidThermodynamics model, WorldTopologyLedger.FluidBasis basis, List<PhysicalFluidTopology.Device> devices, Map<Long, PassiveNetwork.Reservoir> states, StillUnit unit, double[] heatingValues) {
            this(model, basis, devices, states, unit, heatingValues, CertificatePolicy.disabled());
        }

        /** The rig with the coordinator's rest and steady-flow certificates under {@code certificates} (off in every other rig). */
        Rig(FluidThermodynamics model, WorldTopologyLedger.FluidBasis basis, List<PhysicalFluidTopology.Device> devices, Map<Long, PassiveNetwork.Reservoir> states, StillUnit unit, double[] heatingValues, CertificatePolicy certificates) {
            this.model = model;
            coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() {
                    return 64 - attempts.size();
                }

                public long nextRequestId() {
                    return ++requests;
                }

                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) {
                    attempts.put(attempt.slice().requestId(), attempt);
                    commands.put(attempt.slice().requestId(), command);
                    submitted.put(attempt.slice().requestId(), epoch[0]);
                    return true;
                }

                public void cancel(long request) {
                    throw new AssertionError("no deadlines here");
                }
            }, this::book, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, certificates).withTime(model.time()), () -> epoch[0]);
            coordinator.onReplayed(changed -> {
                replayed(changed);
                book(changed);
            });
            // The still's devices in the ledger (their specs are not read here: water, on the basis).
            double[] composition = new double[model.componentCount()];
            composition[composition.length - 1] = 1;
            var active = new TreeMap<Long, WorldTopologyLedger.Registration>();
            for (var d : devices)
                if (d.id() == POT || d.id() == WATER || d.id() == DISTILLATE || d.id() == VENT)
                    active.put(d.id(), new WorldTopologyLedger.Registration(d, new FluidDeviceSpec(1, 300, 101325, composition), 0));
            int m = basis.components().size();
            ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), WorldTopologyLedger.MaterialTotal.empty(m), WorldTopologyLedger.MaterialTotal.empty(m), basis));
            ledger.still(unit);
            stores = new ElectricStores(ledger, owners::get, coordinator, () -> ElectricStores.Settings.DEFAULT);
            stills = new Stills(ledger, owners::get, coordinator, island -> model, stores, model.components(), model.tagModel(), model.molecularWeights(), heatingValues);
            stills.fuel(pot -> {
                if (taken >= items) return 0;
                taken++;
                return ITEM;
            });
            stills.solves((pot, island, job, done) -> {
                if (epoch[0] >= refuseFrom && epoch[0] < refuseUntil) {
                    refused++;
                    return false;
                }
                solves++;
                asked.add(List.<Object>of(Arrays.toString(job.pot()), job.temperature(), job.reflux(), job.outlet()));
                jobs.add(new double[]{epoch[0], job.outlet(), coordinator.observe(island).clock().committedTick()});
                solved.add(new Solve(epoch[0], () -> done.accept(StillHead.run(job, model, () -> {
                }))));
                return true;
            });
            stills.refresh();
            coordinator.ports(stills);
            var compiled = PhysicalFluidTopology.compile(devices, states);
            for (int i = 0; i < compiled.islands().size(); i++) {
                long id = i + 1;
                var graph = compiled.islands().get(i).graph();
                for (var r : graph.reservoirs()) owners.put(r.id(), id);
                for (var p : graph.pipes()) {
                    owners.put(p.id(), id);
                    owners.put(p.id() - PhysicalFluidTopology.sideIdentity(0), id);
                }
                coordinator.register(new IslandCoordinator.Snapshot(id, 0, graph, new IslandClock.Snapshot(epoch[0], epoch[0], 0, 100), Optional.empty(), "READY"), model);
                committed.put(id, epoch[0]);
            }
            assertNotNull(owners.get(POT), "the pot is in an island");
        }

        /** Records each replayed span (before {@link #book} moves the committed ticks). */
        void replayed(List<IslandCoordinator.Snapshot> changed) {
            for (var s : changed) {
                long to = s.clock().committedTick(), from = committed.getOrDefault(s.id(), to);
                replays.computeIfAbsent(s.id(), id -> new ArrayList<>()).add(List.of(from, to));
            }
        }

        void book(List<IslandCoordinator.Snapshot> changed) {
            for (var s : changed) {
                long to = s.clock().committedTick(), from = committed.getOrDefault(s.id(), to);
                committed.put(s.id(), to);
                if (to == from || s.lastResult().isEmpty()) continue;
                var result = s.lastResult().orElseThrow();
                double scale = result.advancedSeconds() > 0 ? model.time().seconds(to - from) / result.advancedSeconds() : 0;
                if (Math.abs(scale - 1) < 1e-12) scale = 1;
                var axis = model.tagModel();
                for (var b : result.tagBoundaries()) {
                    var sum = tagged.computeIfAbsent(b.nodeId(), id -> new double[axis.tagCount()]);
                    for (int t = 0; t < sum.length; t++) sum[t] += b.direction() * b.kg().total(t) * scale;
                }
                for (var b : result.boundaries()) {
                    if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.HEAT) heat.merge(b.nodeId(), b.totalEnergyJoule() * scale, Double::sum);
                    energies.merge(b.nodeId() + " " + b.kind(), b.totalEnergyJoule() * scale, Double::sum);
                    if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE) {
                        var sum = given.computeIfAbsent(b.nodeId(), id -> new double[model.componentCount()]);
                        var moved = exchanged.computeIfAbsent(b.nodeId(), id -> new double[model.componentCount()]);
                        var n = b.moles();
                        for (int c = 0; c < n.length; c++) {
                            sum[c] += Math.max(0, n[c]) * scale;
                            moved[c] += n[c] * scale;
                        }
                    }
                }
            }
        }

        /** Whether request {@code request}'s job has taken its island's {@link #lags} by now. */
        private boolean done(long request) {
            return epoch[0] - submitted.get(request) >= lags.getOrDefault(attempts.get(request).islandId(), 0);
        }

        /** Whether column solve {@code solve} has taken {@link #solveLag} by now. */
        private boolean due(Solve solve) {
            return epoch[0] - solve.tick() >= solveLag;
        }

        /**
         * Completes every job whose island's lag has passed and every column solve whose {@link #solveLag} has, pumping after
         * each pass, until none is left to complete this tick.
         */
        void drain() {
            while (solved.stream().anyMatch(this::due) || attempts.keySet().stream().anyMatch(this::done)) {
                for (long request : List.copyOf(attempts.keySet())) {
                    if (!done(request)) continue;
                    var attempt = attempts.remove(request);
                    var command = commands.remove(request);
                    submitted.remove(request);
                    coordinator.completed(attempt, Optional.of((ProcessSolveJobs.FluidIslandSolveResult) command.solve(FluidTestSupport.NEVER)));
                }
                var answered = solved.stream().filter(this::due).toList();
                solved.removeAll(answered);
                answered.forEach(s -> s.done().run());
                coordinator.pump();
            }
        }

        void run(double seconds) {
            long ticks = Math.round(seconds * 20);
            for (long i = 0; i < ticks; i++) {
                epoch[0]++;
                if (feeding) stores.receive(POT, Integer.MAX_VALUE, false);
                if (epoch[0] % ElectricStores.CADENCE == 0) stores.cadence();
                coordinator.tick();
                drain();
                for (var offset : List.copyOf(offsets.entrySet())) {
                    if (!coordinator.aligned(offset.getKey(), Set.of(offset.getValue()))) continue;
                    coordinator.releaseFence(offset.getKey(), Set.of(offset.getValue()));
                    offsets.remove(offset.getKey());
                    coordinator.pump();
                    drain();
                }
            }
        }

        /** Runs tick by tick until the epoch reads {@code tick}. */
        void runTo(long tick) {
            while (epoch[0] < tick) run(.05);
        }

        /**
         * Offsets the slices of device {@code device}'s island by {@code ticks}: a fence ends its first slice there, as an island
         * a topology event formed starts at the event's tick; the fence is released once the island committed through it.
         */
        void offset(long device, long ticks) {
            long island = owners.get(device);
            var event = UUID.randomUUID();
            offsets.put(event, island);
            coordinator.fence(event, ticks, Set.of(island));
        }

        Stills.View view() {
            return stills.view(POT);
        }

        /**
         * An inlet step: generator {@code node}'s island replaced at its committed tick, through a topology event, by its own
         * graph with that generator delivering {@code state} (as {@code ExchangerCouplingTest}'s step).
         */
        void step(long node, FluidThermodynamics.State state) {
            long id = owners.get(node);
            var island = coordinator.snapshot(id);
            var event = UUID.randomUUID();
            long tick = island.clock().committedTick();
            coordinator.fence(event, tick, Set.of(id));
            var nodes = new ArrayList<>(island.graph().reservoirs());
            for (int i = 0; i < nodes.size(); i++)
                if (nodes.get(i).id() == node) nodes.set(i, new PassiveNetwork.Reservoir(node, nodes.get(i).elevation(), state, PassiveNetwork.NodeKind.GENERATOR));
            var graph = new PassiveNetwork(nodes, island.graph().pipes(), island.graph().scheduledTransfers());
            coordinator.topology(Set.of(event), Set.of(id), List.of(new IslandCoordinator.Replacement(id, graph)), model, tick, island.clock().onlineTick(), Map.of(), Set.of(), Map.of(), () -> {
            });
        }

        StillUnit unit() {
            return ledger.still(POT);
        }

        /** The pot's moles as its island last committed them. */
        double[] pot() {
            return potNode().inventory().moles();
        }

        PassiveNetwork.Reservoir potNode() {
            var graph = coordinator.observe(owners.get(POT)).graph();
            return graph.reservoirs().stream().filter(r -> r.id() == POT).findFirst().orElseThrow();
        }
    }

    // ---------------- WP7b: the accounts' tags ----------------

    /** The bundled medium crude: its mole fractions on the network list and its stated contents. */
    private static FluidPresetCatalog.Preset mediumCrude() {
        return FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
    }

    /**
     * A pot still (no column; its condenser, distillate and vent) on the network package's list, its open pot filled to
     * {@code fill} with the medium crude at {@code temperature} and 150 kPa, its contents stated where {@code stated} (else
     * the default profile on its moles).
     */
    private static Rig crudeStill(boolean stated, double fill, double temperature) {
        return crudeStill(stated, false, fill, temperature);
    }

    /** As {@link #crudeStill(boolean, double, double)}; {@code zero}: the pot's tags stated, every one 0 kg. */
    private static Rig crudeStill(boolean stated, boolean zero, double fill, double temperature) {
        var model = FluidTestSupport.networkModel();
        var preset = mediumCrude();
        var x = preset.moleFractions();
        var design = new BatchStill.Design(VOLUME, BatchStill.Heater.SOLID, true, 0);
        var devices = List.of(pot(design),
                plain(1, 0, 10, Kind.GENERATOR), plain(101, 1, 10, Kind.PIPE), water(design), plain(201, 5, 10, Kind.PIPE), plain(2, 6, 10, Kind.VOID),
                outlet(DISTILLATE, 20), plain(301, 1, 20, Kind.PIPE), plain(3, 2, 20, Kind.VOID),
                outlet(VENT, 30), plain(302, 1, 30, Kind.PIPE), plain(4, 2, 30, Kind.VOID));
        var states = new HashMap<Long, PassiveNetwork.Reservoir>();
        var pot = contents(model, per(model, x, temperature, 150_000), fill, true);
        if (zero) {
            var axis = model.tagModel();
            pot = new PassiveNetwork.Reservoir(POT, 0, pot.state(), PassiveNetwork.NodeKind.RESERVOIR, pot.inventory().withTags(axis.set(new double[axis.tagCount()][model.componentCount()])));
        } else if (stated) {
            var spec = new FluidDeviceSpec(1, temperature, 150_000, x).withContents(preset.contents());
            pot = new PassiveNetwork.Reservoir(POT, 0, pot.state(), PassiveNetwork.NodeKind.RESERVOIR, pot.inventory().withTags(spec.stated(model, pot.inventory().moles())));
        }
        states.put(POT, pot);
        states.put(1L, new PassiveNetwork.Reservoir(1, 0, water(model, 288.15, 300_000), PassiveNetwork.NodeKind.GENERATOR));
        states.put(2L, new PassiveNetwork.Reservoir(2, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        for (long d : new long[]{DISTILLATE, VENT})
            states.put(d, new PassiveNetwork.Reservoir(d, 0, per(model, x, 298.15, 150_000), PassiveNetwork.NodeKind.GENERATOR));
        for (long d : new long[]{3, 4})
            states.put(d, new PassiveNetwork.Reservoir(d, 0, per(model, x, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        var basis = new WorldTopologyLedger.FluidBasis(FluidPresetCatalog.NETWORK_PACKAGE, model.components(), "still-test");
        var unit = StillUnit.built(POT, WATER, DISTILLATE, VENT, 0, design, model.componentCount()).withFiring(1);
        var rig = new Rig(model, basis, devices, states, unit);
        rig.items = Integer.MAX_VALUE;
        return rig;
    }

    /** The world's boundary in these rigs: the water's generator and void, the product voids. */
    private static final long[] WORLD_BOUNDARY = {1, 2, 3, 4};

    /**
     * Each tag over the world, kg: the islands' stock (a stock of none stated at its defaults), the stills' accounts, destroyed
     * less constructed, less what crossed the world's boundary into it.
     */
    private static double[] worldTags(Rig rig) {
        var axis = rig.model.tagModel();
        var out = new double[axis.tagCount()];
        for (var s : rig.coordinator.snapshots())
            for (var node : s.graph().reservoirs()) {
                if (node.fixed()) continue;
                var held = node.inventory().tags() != null ? node.inventory().tags() : axis.defaults(node.inventory().moles());
                for (int t = 0; t < out.length; t++) out[t] += held.total(t);
            }
        var accounts = rig.ledger.accountTags(axis);
        var snap = rig.ledger.snapshot();
        for (int t = 0; t < out.length; t++) {
            var id = axis.tags().get(t).id();
            out[t] += accounts.getOrDefault(id, 0.) + snap.destroyed().tagMasses().getOrDefault(id, 0.) - snap.constructed().tagMasses().getOrDefault(id, 0.);
            for (long n : WORLD_BOUNDARY) out[t] -= rig.tagged.getOrDefault(n, new double[out.length])[t];
        }
        return out;
    }

    private static int tag(Rig rig, String id) {
        var axis = rig.model.tagModel();
        for (int t = 0; t < axis.tagCount(); t++) if (axis.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }

    /** An account's tags on the world axis: its stated ones, else its moles' defaults. */
    private static com.wormzjl.icheme.science.solute.TagSet account(Rig rig, AccountTags tags, Account account) {
        var axis = rig.model.tagModel();
        return tags == null ? axis.defaults(account.moles()) : AccountTags.onAxis(tags, axis);
    }

    private static double kg(Rig rig, double[] moles) {
        double kg = 0;
        var mw = rig.model.molecularWeights();
        for (int c = 0; c < moles.length; c++) kg += moles[c] * mw[c];
        return kg;
    }

    /**
     * WP7b: a pot of the medium crude with its contents stated (sulfur, asphaltenes, metals, salt) distils. What boils off is
     * vapour: a bound tag leaves with its carrier's vapour, in the pot's own amount per mole of that carrier, and divides
     * between the distillate and the vent as its carrier does; a dissolved tag stays in the pot, whose residue grows richer in
     * it. Every tag closes over the world; no account is overdrawn.
     */
    @Test
    void aStatedCrudesBoundTagsDistilWithTheirCarriersAndItsDissolvedOnesStayInThePot() {
        var rig = crudeStill(true, .6, 300);
        var axis = rig.model.tagModel();
        var before = worldTags(rig);
        var pot0 = rig.potNode().inventory();
        var tags0 = pot0.tags();
        double liquid0 = rig.model.phaseMass(rig.potNode().state(), FluidThermodynamics.OIL);
        int asph = tag(rig, "asphaltenes"), sulfur = tag(rig, "sulfur");
        rig.run(3000);
        var after = worldTags(rig);
        double worst = 0;
        for (int t = 0; t < before.length; t++) {
            double scale = Math.max(Math.abs(before[t]), 1e-300);
            worst = Math.max(worst, Math.abs(after[t] - before[t]) / scale);
            assertEquals(before[t], after[t], 1e-12 * scale, axis.tags().get(t).id() + " closes over the world");
        }
        var u = rig.unit();
        var head = account(rig, u.headTags(), u.head());
        var vent = account(rig, u.ventingTags(), u.venting());
        var dGave = rig.tagged.getOrDefault(DISTILLATE, new double[axis.tagCount()]);
        var vGave = rig.tagged.getOrDefault(VENT, new double[axis.tagCount()]);
        var dMoles = rig.given.getOrDefault(DISTILLATE, new double[rig.model.componentCount()]);
        var vMoles = rig.given.getOrDefault(VENT, new double[rig.model.componentCount()]);
        double distilled = 0;
        for (int c = 0; c < dMoles.length; c++) distilled += dMoles[c] + vMoles[c] + u.head().moles()[c] + u.venting().moles()[c];
        assertTrue(distilled > 0, "the pot boiled");
        // A bound tag per mole of its carrier: in the pot's own amount, what reached the head (accounts and gifts) per carrier.
        double worstBound = 0;
        var m0 = pot0.moles();
        for (int c = 0; c < m0.length; c++) {
            double arrived = dMoles[c] + vMoles[c] + u.head().moles()[c] + u.venting().moles()[c];
            if (!(arrived > 1e-9) || !(m0[c] > 0) || tags0.get(sulfur, c) == 0) continue;
            double perMole = tags0.get(sulfur, c) / m0[c];
            worstBound = Math.max(worstBound, Math.abs(head.get(sulfur, c) + vent.get(sulfur, c) - perMole * (u.head().moles()[c] + u.venting().moles()[c])) / Math.max(perMole * arrived, 1e-300));
        }
        // The distillate's sulfur (account and gifts) against its mass; the pot's residue's.
        double dKg = kg(rig, dMoles) + kg(rig, u.head().moles()), dS = dGave[sulfur] + head.total(sulfur);
        var potNow = rig.potNode();
        var potTags = potNow.inventory().tags();
        double potKg = kg(rig, potNow.inventory().moles()), potS = potTags.total(sulfur);
        double liquid = rig.model.phaseMass(potNow.state(), FluidThermodynamics.OIL);
        // The dissolved tags: none at the head.
        double atHead = 0, inPot = 0;
        for (int t = 0; t < axis.tagCount(); t++) {
            var kind = axis.tags().get(t);
            if (kind.tagClass() != com.wormzjl.icheme.science.solute.TagKind.TagClass.DISSOLVED || axis.accountAt(t)) continue;
            double here = Math.abs(head.total(t)) + Math.abs(vent.total(t)) + Math.abs(dGave[t]) + Math.abs(vGave[t]);
            atHead += here;
            inPot += potTags.total(t);
            assertEquals(0, here, 1e-15 * Math.max(tags0.total(t), 1e-300), kind.id() + ": a dissolved tag stays in the pot");
        }
        System.out.printf(Locale.ROOT, "WP7B_STILL closure worst %.3e; distilled %.4f mol (%.4f kg distillate); sulfur distillate %.4f wt%%, pot residue %.4f wt%% (charge %.4f wt%%); bound per mole worst %.2e; asphaltenes %.6f -> %.6f kg/kg liquid; dissolved at the head %.3e kg of %.3e; overdrawn %d; pot %.4f -> %.4f kg%n",
                worst, distilled, dKg, 100 * dS / dKg, 100 * potS / potKg, 100 * tags0.total(sulfur) / kg(rig, m0), worstBound, tags0.total(asph) / liquid0, potTags.total(asph) / liquid, atHead, inPot, rig.stills.overdrawnTags, kg(rig, m0), potKg);
        assertTrue(worstBound < 1e-9, "a bound tag leaves with its carrier, in the pot's amount per mole: " + worstBound);
        assertTrue(potTags.total(asph) / liquid > tags0.total(asph) / liquid0, "the residue grows richer in asphaltenes");
        assertEquals(0, rig.stills.overdrawnTags, "no account overdrawn");
    }

    /**
     * WP7b: a pot charged above its shell top spills: the liquid it spills reaches the head with its dissolved tags, and
     * those go to the distillate (the liquid product), none to the vent.
     */
    @Test
    void aSpillCarriesItsDissolvedTagsToTheDistillate() {
        // Above its shell top (OpenVessel.topVolume: the fill height plus 1 m of freeboard, 2.8 times the pot's volume here).
        var rig = crudeStill(true, 2.79, 300);
        var axis = rig.model.tagModel();
        var before = worldTags(rig);
        rig.run(1500);
        double spilled = Math.abs(rig.energies.getOrDefault(POT + " SPILL", 0.));
        var u = rig.unit();
        var head = account(rig, u.headTags(), u.head());
        var vent = account(rig, u.ventingTags(), u.venting());
        var dGave = rig.tagged.getOrDefault(DISTILLATE, new double[axis.tagCount()]);
        var vGave = rig.tagged.getOrDefault(VENT, new double[axis.tagCount()]);
        double toDistillate = 0, toVent = 0;
        for (int t = 0; t < axis.tagCount(); t++) {
            if (axis.tags().get(t).tagClass() != com.wormzjl.icheme.science.solute.TagKind.TagClass.DISSOLVED || axis.accountAt(t)) continue;
            toDistillate += head.total(t) + dGave[t];
            toVent += Math.abs(vent.total(t)) + Math.abs(vGave[t]);
        }
        var after = worldTags(rig);
        double worst = 0;
        // An outlet that gives beyond its account (OVERDRAWN, logged with its moles) makes that excess: the world gains it, by tag.
        double overdrawn = 0;
        for (int t = 0; t < before.length; t++) {
            double made = rig.stills.overdrawn.getOrDefault(axis.tags().get(t).id(), 0.);
            overdrawn += made;
            worst = Math.max(worst, Math.abs(after[t] - before[t] - made) / Math.max(Math.abs(before[t]), 1e-300));
        }
        System.out.printf(Locale.ROOT, "WP7B_SPILL spill energy %.4e J; dissolved tags to the distillate %.6e kg, to the vent %.3e kg; closure %.3e net of %.3e kg overdrawn (%d tags beyond tolerance)%n", spilled, toDistillate, toVent, worst, overdrawn, rig.stills.overdrawnTags);
        assertTrue(spilled > 0, "the brimful pot spilled");
        assertTrue(toDistillate > 0, "the spill's dissolved tags reach the distillate");
        assertEquals(0, toVent, 1e-15 * toDistillate, "none to the vent");
        assertTrue(worst < 1e-12, "every tag closes: " + worst);
    }

    /**
     * WP7b: a still dismantled books its accounts' tags as destroyed by id (an account of none stated made explicit first),
     * and the world's tags close across it.
     */
    @Test
    void aDismantledStillBooksItsAccountsTagsAsDestroyed() {
        var rig = crudeStill(true, .6, 300);
        var axis = rig.model.tagModel();
        rig.run(1500);
        var before = worldTags(rig);
        var accounts = rig.ledger.accountTags(axis);
        var destroyed0 = rig.ledger.snapshot().destroyed().tagMasses();
        assertTrue(accounts.getOrDefault("sulfur", 0.) > 0, "the accounts hold sulfur: " + accounts);
        rig.ledger.removeStill(POT, Stills.explicit(rig.ledger.still(POT), axis));
        var destroyed = rig.ledger.snapshot().destroyed().tagMasses();
        for (var e : accounts.entrySet())
            assertEquals(e.getValue(), destroyed.getOrDefault(e.getKey(), 0.) - destroyed0.getOrDefault(e.getKey(), 0.), 1e-12 * Math.abs(e.getValue()), e.getKey() + " booked destroyed");
        var after = worldTags(rig);
        for (int t = 0; t < before.length; t++)
            assertEquals(before[t], after[t], 1e-12 * Math.max(Math.abs(before[t]), 1e-300), axis.tags().get(t).id() + " closes across the removal");
        System.out.printf(Locale.ROOT, "WP7B_REMOVED sulfur in the accounts %.6e kg, booked %.6e kg%n", accounts.get("sulfur"), destroyed.getOrDefault("sulfur", 0.) - destroyed0.getOrDefault("sulfur", 0.));
        // A still whose account holds moles with no tags stated is refused: its owner states them first.
        int m = rig.model.componentCount();
        var held = new double[m];
        held[0] = 1;
        rig.ledger.still(StillUnit.built(POT, WATER, DISTILLATE, VENT, 0, new BatchStill.Design(VOLUME, BatchStill.Heater.SOLID, true, 0), m).withAccounts(new Account(held, 0), Account.empty(m)));
        assertThrows(IllegalStateException.class, () -> rig.ledger.removeStill(POT, rig.ledger.still(POT)));
    }

    /**
     * A still refreshed onto its layout (a restated structure: {@code FluidWorldAuthority.placeStill} with its former pot,
     * through {@link StillUnit#moved}) keeps every fact: its head's and vent's accounts with their tags, its fire and slots.
     */
    @Test
    void aRefreshedStillKeepsItsAccountsTags() {
        var rig = crudeStill(true, .6, 300);
        rig.run(1500);
        var u = rig.ledger.still(POT);
        assertNotNull(u.headTags(), "the head's tags are stated");
        assertNotNull(u.ventingTags(), "the vent's tags are stated");
        var moved = u.moved(u.id(), u.water(), u.distillate(), u.vent(), u.burners(), new BatchStill.Design(u.volume(), u.heater(), u.condenser(), u.stages()));
        assertEquals(u, moved, "a refresh onto the same layout keeps the still whole");
        var bigger = u.moved(u.id(), u.water(), u.distillate(), u.vent(), u.burners(), new BatchStill.Design(2 * u.volume(), u.heater(), u.condenser(), u.stages()));
        assertSame(u.headTags(), bigger.headTags(), "the head's tags kept");
        assertSame(u.ventingTags(), bigger.ventingTags(), "the vent's tags kept");
        assertEquals(u.head(), bigger.head());
        assertEquals(u.slots(), bigger.slots());
        assertEquals(2 * u.volume(), bigger.volume(), 0);
    }

    /**
     * A still whose pot has left the registry the way the world removes it (in neither the latest nor the active registry)
     * leaves with its accounts' tags stated: the destroyed total gains exactly the head's and the vent's moles, energy and
     * tag masses by id, and nothing throws. Facts of other material than the stored ones are refused.
     */
    @Test
    void aStillWhosePotLeftTheRegistryIsBookedDestroyed() {
        var rig = crudeStill(true, .6, 300);
        var axis = rig.model.tagModel();
        rig.run(1500);
        var leaving = Stills.explicit(rig.ledger.still(POT), axis);
        long next = rig.ledger.nextIdentity();
        var queued = rig.ledger.queue(List.of(new WorldTopologyLedger.Edit(POT, null)), Set.of(POT), next);
        rig.ledger.commit(queued);
        rig.ledger.commit(rig.ledger.applyBatch(List.of(queued.event().id()), List.of(), List.of(), rig.model.molecularWeights(), axis, next));
        assertFalse(rig.ledger.latest().containsKey(POT), "the pot left the latest registry");
        assertFalse(rig.ledger.active().containsKey(POT), "the pot left the active registry");
        assertThrows(IllegalArgumentException.class, () -> rig.ledger.still(leaving), "an install still asks for a registered pot");
        int m = rig.model.componentCount();
        var other = new double[m];
        other[0] = 1;
        assertThrows(IllegalArgumentException.class, () -> rig.ledger.removeStill(POT, leaving.withAccounts(new Account(other, 0), leaving.venting())), "other material is refused");
        assertThrows(IllegalArgumentException.class, () -> rig.ledger.removeStill(POT, null), "no facts are refused");
        var before = rig.ledger.snapshot().destroyed();
        assertSame(leaving, assertDoesNotThrow(() -> rig.ledger.removeStill(POT, leaving)));
        assertNull(rig.ledger.still(POT), "the still is gone");
        var after = rig.ledger.snapshot().destroyed();
        var head = leaving.head().moles();
        var vent = leaving.venting().moles();
        for (int c = 0; c < m; c++) assertEquals(before.moles()[c] + head[c] + vent[c], after.moles()[c], 0, "component " + c);
        assertEquals(before.totalEnergy() + leaving.head().energy() + leaving.venting().energy(), after.totalEnergy(), 0, "energy");
        var expected = new TreeMap<>(before.tagMasses());
        assertNotNull(leaving.headTags(), "the head's tags are stated");
        assertNotNull(leaving.ventingTags(), "the vent's tags are stated");
        for (var tags : new AccountTags[]{leaving.headTags(), leaving.ventingTags()})
            for (var e : tags.byId().entrySet()) {
                double kg = 0;
                for (double x : e.getValue()) kg += x;
                if (kg != 0) expected.merge(e.getKey(), kg, Double::sum);
            }
        assertEquals(expected, after.tagMasses(), "tag masses by id");
        assertTrue(expected.getOrDefault("sulfur", 0.) > before.tagMasses().getOrDefault("sulfur", 0.), "the accounts carried sulfur");
        assertNull(rig.ledger.removeStill(POT, leaving), "a still not stored returns null");
    }

    /**
     * WP7b-1: a pot of the medium crude's cuts whose tags are stated, every one 0 kg (so the tag pass runs), distils: the vent
     * carries no tag, so no booking crosses, and the head and vent accounts hold 0 kg of every tag; each tag over the world
     * stays constant. Before, a missing booking read as a skipped pass and the arrival took its moles' default profile.
     */
    @Test
    void aPotStatedWithNoTagsGivesAHeadWithNoTags() {
        var rig = crudeStill(false, true, .6, 300);
        var axis = rig.model.tagModel();
        var charge = axis.defaults(rig.potNode().inventory().moles());
        var before = worldTags(rig);
        rig.run(3000);
        var after = worldTags(rig);
        var u = rig.unit();
        assertNotNull(u.headTags(), "the head's account is explicit");
        var head = account(rig, u.headTags(), u.head());
        var vent = account(rig, u.ventingTags(), u.venting());
        var dGave = rig.tagged.getOrDefault(DISTILLATE, new double[axis.tagCount()]);
        var vGave = rig.tagged.getOrDefault(VENT, new double[axis.tagCount()]);
        var dMoles = rig.given.getOrDefault(DISTILLATE, new double[rig.model.componentCount()]);
        var vMoles = rig.given.getOrDefault(VENT, new double[rig.model.componentCount()]);
        var arrived = new double[dMoles.length];
        for (int c = 0; c < arrived.length; c++) arrived[c] = dMoles[c] + vMoles[c] + u.head().moles()[c] + u.venting().moles()[c];
        double arrivedKg = kg(rig, arrived);
        assertTrue(arrivedKg > 1, "the pot boiled: " + arrivedKg + " kg");
        double worst = 0, held = 0;
        for (int t = 0; t < axis.tagCount(); t++) {
            double scale = Math.max(charge.total(t), 1e-300);
            worst = Math.max(worst, Math.abs(after[t] - before[t]) / scale);
            assertEquals(before[t], after[t], 1e-12 * scale, axis.tags().get(t).id() + " is constant over the world");
            held += Math.abs(head.total(t)) + Math.abs(vent.total(t)) + Math.abs(dGave[t]) + Math.abs(vGave[t]);
        }
        int sulfur = tag(rig, "sulfur");
        double wouldBe = axis.defaults(arrived).total(sulfur);
        System.out.printf(Locale.ROOT, "WP7B1_ZERO arrived %.4f kg; tags at the head (accounts and gifts) %.3e kg; world drift worst %.3e of the charge's default profile; the default profile's sulfur on what arrived %.6e kg (%.4f wt%%)%n",
                arrivedKg, held, worst, wouldBe, 100 * wouldBe / arrivedKg);
        for (var account : List.of(head, vent)) for (int t = 0; t < axis.tagCount(); t++) assertEquals(0, account.total(t), 0, axis.tags().get(t).id() + " in the still's accounts");
        // The vent's line, at rest, may take the round-off of its flow (1e-21 mol) back from the sink, which holds crude.
        assertTrue(held < 1e-15 * wouldBe, "no tag reaches the head: " + held + " kg");
    }

    private static void print(String what, Rig rig) {
        var v = rig.view();
        System.out.printf(Locale.ROOT, "%s at %.0f s: %s %s, pot %.2f K %.0f %% full, head %.2f K, heat %.2f kW, distillate %.4f kg/s, vent %.4f kg/s, condenser %.2f, R %.2f%n",
                what, rig.epoch[0] / 20.0, v.status(), v.alarms(), v.potTemperature(), 100 * v.filled(), v.headTemperature(), v.heat() / 1e3, v.distillateFlow(), v.ventFlow(), v.condensed(), v.reflux());
    }

    /** A closed still of {@code heater} on the network model, 90 % full of water at 372 K, its VAPOUR line into the air. */
    private static Rig waterStill(BatchStill.Heater heater) {
        return waterStill(heater, 1);
    }

    /** That still under time factor {@code factor} (batch 2026-11-11-minecraft-time-delta). */
    private static Rig waterStill(BatchStill.Heater heater, int factor) {
        var model = FluidTestSupport.networkModel().withTime(com.wormzjl.icheme.science.fluid.SimulationTime.of(factor));
        var design = new BatchStill.Design(VOLUME, heater, false, 0);
        var devices = List.of(pot(design), plain(11, 1, 0, Kind.PIPE), plain(12, 2, 0, Kind.VOID));
        var states = new HashMap<Long, PassiveNetwork.Reservoir>();
        states.put(POT, contents(model, water(model, 372, 150_000), .9, false));
        states.put(12L, new PassiveNetwork.Reservoir(12, 0, per(model, nitrogen(model), 300, 101_325), PassiveNetwork.NodeKind.VOID));
        var unit = StillUnit.built(POT, 0, 0, 0, 0, design, model.componentCount()).withFiring(1);
        return new Rig(model, WorldTopologyLedger.FluidBasis.capture(CATALOG), devices, states, unit);
    }

    private static double[] nitrogen(FluidThermodynamics model) {
        double[] n = new double[model.componentCount()];
        n[model.components().indexOf("Nitrogen")] = 1;
        return n;
    }

    /** W4: the fire burns its items at the heater's efficiency, the pot boils at its heat over the latent heat, and goes out. */
    @Test
    void aSolidFiredPotHeatsBoilsAndGoesOutWhenItsSlotIsEmpty() {
        var rig = waterStill(BatchStill.Heater.SOLID);
        rig.items = 3;
        double rating = rig.unit().design().rating();
        rig.run(60);
        print("solid, heating", rig);
        assertEquals(List.of(), rig.view().alarms(), "the first item lit the fire");
        assertEquals(rating, rig.view().heat(), .01 * rating, "the pot takes its rating at full firing");
        rig.run(60);
        print("solid, boiling", rig);
        var boiling = rig.view();
        assertEquals(BatchStill.Status.DISTILLING, boiling.status(), "the vapour leaves by the VAPOUR nozzle");
        double boilUp = boiling.heat() / Stills.LATENT_CEILING;
        assertEquals(boilUp, boiling.ventFlow(), .2 * boilUp, "the boil-up is the heat over water's latent heat");
        rig.run(240);
        print("solid, out", rig);
        assertEquals(3, rig.taken, "every item burned");
        assertEquals(List.of(EquipmentAlarm.NO_FUEL), rig.view().alarms());
        assertEquals(0, rig.view().heat(), 0, "the fire is out");
        double budget = 3 * ITEM * BatchStill.Heater.SOLID.efficiency();
        assertEquals(0, rig.unit().burning(), 1e-6 * ITEM, "nothing is left burning");
        assertTrue(rig.unit().heated() <= budget * (1 + 1e-9) && rig.unit().heated() > .98 * budget,
                "the pot took the items' heat at the heater's efficiency: " + rig.unit().heated() + " of " + budget);
        assertEquals(rig.unit().heated(), rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(POT), 0.), 1e-3 * budget, "the facts' total is the solver's heat");
        assertTrue(rig.stills.statusLine(POT).contains("NO FUEL"), rig.stills.statusLine(POT));
    }

    /**
     * Fuel on process time (batch 2026-11-11-minecraft-time-delta, W4, owner T4): an item's heat is conserved, so at factors 4
     * and 72 the pot takes the same heat from its three items as at 1, burning through them in a factor's share of the play time.
     */
    @Test
    void aSolidFuelsHeatIsConservedAndBurnsOverProcessTimeAtFactorsFourAndSeventyTwo() {
        for (int factor : new int[]{4, 72}) {
            var rig = waterStill(BatchStill.Heater.SOLID, factor);
            rig.items = 3;
            double rating = rig.unit().design().rating(), budget = 3 * ITEM * BatchStill.Heater.SOLID.efficiency();
            // At factor 1 the three items last about budget / rating of play; here a factor's share of it, plus a few cycles.
            double play = budget / rating / factor + 30;
            rig.run(play);
            assertEquals(3, rig.taken, "factor " + factor + ": every item burned");
            assertEquals(0, rig.view().heat(), 0, "factor " + factor + ": the fire is out within " + play + " s of play");
            assertTrue(rig.unit().heated() <= budget * (1 + 1e-9) && rig.unit().heated() > .98 * budget,
                    "factor " + factor + ": the pot took the items' heat: " + rig.unit().heated() + " of " + budget);
            assertEquals(rig.unit().heated(), rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(POT), 0.), 1e-3 * budget, "the facts' total is the solver's heat");
        }
    }

    /** W4: an electric pot waits for its store (NO POWER), then heats at its rating and draws its rating over its efficiency. */
    @Test
    void anElectricPotWaitsForPowerThenDrawsItsRatingOverItsEfficiency() {
        var rig = waterStill(BatchStill.Heater.ELECTRIC);
        double rating = rig.unit().design().rating();
        rig.run(20);
        print("electric, unpowered", rig);
        assertEquals(List.of(EquipmentAlarm.NO_POWER), rig.view().alarms());
        assertEquals(0, rig.view().heat(), 0, "no power, no heat");
        rig.feeding = true;
        rig.run(60);
        print("electric, powered", rig);
        assertEquals(List.of(), rig.view().alarms(), "the store restarted the heater");
        assertEquals(rating, rig.view().heat(), .01 * rating);
        assertEquals(BatchStill.Heater.ELECTRIC.drawn(rating), rig.stores.view(POT).power(), .01 * rating / BatchStill.Heater.ELECTRIC.efficiency(),
                "it draws its heat over its efficiency");
    }

    /** Owner decision O1: a data-network controller's firing overrides the setting while it runs; the setting resumes when it stops. */
    @Test
    void aControllersFiringOverridesTheSettingUntilItStops() {
        var rig = waterStill(BatchStill.Heater.ELECTRIC);
        rig.feeding = true;
        double rating = rig.unit().design().rating();
        double[] plan = {Double.NaN};
        rig.stills.plans(new Stills.Plans() {
            public double firing(long pot) {
                return plan[0];
            }

            public double reflux(long pot) {
                return Double.NaN;
            }
        });
        rig.run(40);
        assertEquals(rating, rig.view().heat(), .01 * rating, "its own firing, 1");
        plan[0] = .5;
        rig.stills.replanned(POT);
        rig.run(20);
        assertEquals(.5 * rating, rig.view().heat(), .01 * rating, "the controller's half firing");
        assertEquals(.5, rig.stills.firing(POT), 0);
        assertEquals(.5, rig.stills.plannedFiring(POT), 0, "the plan its page's line shows (brief 17)");
        assertEquals(1, rig.unit().firing(), 0, "the setting, a fact, is unchanged");
        plan[0] = Double.NaN;
        rig.stills.replanned(POT);
        rig.run(20);
        assertEquals(rating, rig.view().heat(), .01 * rating, "the setting resumes");
        assertTrue(Double.isNaN(rig.stills.plannedFiring(POT)), "no plan: no line");
        plan[0] = 1;
        assertEquals(1, rig.stills.plannedFiring(POT), 0, "a plan at the setting stands: its line shows, whatever its value (brief 17)");
    }

    /**
     * W3: 60 L of a 50/50 pentane charge in a pot with four trays at reflux 2 and a water-cooled condenser distils. The head
     * is cooler than the pot, the distillate richer in isopentane than the charge, the water takes the condenser's duty, and
     * every mole stands in the pot, the head's accounts or what the outlets gave.
     */
    /** A solid-fired still of 100 L with a 4-tray column and its condenser on 15 °C water, 60 % full of a 50/50 pentane charge at 300 K, reflux 2. */
    private static Rig pentanes() {
        return pentanes(BatchStill.Heater.SOLID);
    }

    /**
     * That still on {@code heater}. A liquid-fired one has its burners at (3, 0, 40) on a line of their own from a generator of
     * isopentane vapour at 400 K and 5 bar (its own island; 45.2 MJ/kg on the network package's record), as
     * {@code FiredHeaterFuelTest}'s burners are fed.
     */
    private static Rig pentanes(BatchStill.Heater heater) {
        return pentanes(heater, CertificatePolicy.disabled());
    }

    /** That still with the coordinator's certificates under {@code certificates}. */
    private static Rig pentanes(BatchStill.Heater heater, CertificatePolicy certificates) {
        var model = FluidThermodynamics.forNetwork(CATALOG, "icheme:refinery").on(List.of("Isopentane", "N-pentane", "Nitrogen"));
        // A fluid basis holds nitrogen, and water last (WorldTopologyLedger.FluidBasis).
        assertEquals(List.of("Isopentane", "N-pentane", "Nitrogen", "Water"), model.components());
        boolean liquid = heater == BatchStill.Heater.LIQUID;
        var design = new BatchStill.Design(VOLUME, heater, true, 4);
        var devices = new ArrayList<>(List.of(pot(design),
                plain(1, 0, 10, Kind.GENERATOR), plain(101, 1, 10, Kind.PIPE), water(design), plain(201, 5, 10, Kind.PIPE), plain(2, 6, 10, Kind.VOID),
                outlet(DISTILLATE, 20), plain(301, 1, 20, Kind.PIPE), plain(3, 2, 20, Kind.VOID),
                outlet(VENT, 30), plain(302, 1, 30, Kind.PIPE), plain(4, 2, 30, Kind.VOID)));
        if (liquid) devices.addAll(List.of(plain(FUEL, 0, 40, Kind.GENERATOR), plain(401, 1, 40, Kind.PIPE), plain(402, 2, 40, Kind.PIPE), burners()));
        var charge = per(model, new double[]{.5, .5, 0, 0}, 300, 150_000);
        var cold = water(model, 288.15, 300_000);
        var states = new HashMap<Long, PassiveNetwork.Reservoir>();
        states.put(POT, contents(model, charge, .6, true));
        states.put(1L, new PassiveNetwork.Reservoir(1, 0, cold, PassiveNetwork.NodeKind.GENERATOR));
        states.put(2L, new PassiveNetwork.Reservoir(2, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        for (long id : new long[]{DISTILLATE, VENT})
            states.put(id, new PassiveNetwork.Reservoir(id, 0, per(model, new double[]{1, 0, 0, 0}, 298.15, 150_000), PassiveNetwork.NodeKind.GENERATOR));
        for (long id : new long[]{3, 4})
            states.put(id, new PassiveNetwork.Reservoir(id, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        if (liquid) {
            states.put(FUEL, new PassiveNetwork.Reservoir(FUEL, 0, per(model, new double[]{1, 0, 0, 0}, 400, 500_000), PassiveNetwork.NodeKind.GENERATOR));
            states.put(BURNERS, new PassiveNetwork.Reservoir(BURNERS, 0, per(model, nitrogen(model), Burners.AIR, Burners.PRESSURE), PassiveNetwork.NodeKind.VOID));
        }
        var basis = new WorldTopologyLedger.FluidBasis("icheme:refinery", model.components(), "still-test");
        var unit = StillUnit.built(POT, WATER, DISTILLATE, VENT, liquid ? BURNERS : 0, design, model.componentCount()).withFiring(1).withReflux(2);
        var heatingValues = liquid ? FluidWorldAuthority.heatingValues(CATALOG, model) : new double[model.componentCount()];
        if (liquid) assertTrue(heatingValues[0] > 3e6, "isopentane burns: " + heatingValues[0] + " J/mol");
        var rig = new Rig(model, basis, devices, states, unit, heatingValues, certificates);
        rig.items = Integer.MAX_VALUE;
        return rig;
    }

    @Test
    void aPentanePotWithItsColumnDistilsIsopentaneFirst() {
        var rig = pentanes();
        double[] start = rig.pot();
        rig.run(240);
        print("pentanes", rig);
        var v = rig.view();
        assertEquals(BatchStill.Status.DISTILLING, v.status(), () -> rig.stills.statusLine(POT));
        assertTrue(rig.solves > 0, "the column solved");
        assertTrue(v.headTemperature() < v.potTemperature(), "the head is cooler than the pot: " + v.headTemperature() + " / " + v.potTemperature());
        assertEquals(1, v.condensed(), 1e-9, "the water keeps up");
        assertEquals(2, v.reflux(), 1e-9, "the column runs at the valve's reflux");
        assertTrue(v.distillateFlow() > 0, "the distillate flows");
        var out = rig.given.getOrDefault(DISTILLATE, new double[4]);
        assertTrue(out[0] > 0 && out[0] > 1.2 * out[1], "the distillate is isopentane-rich: " + Arrays.toString(out));
        assertTrue(rig.unit().condensed() > 0, "the condenser gave its duty to the water");
        assertTrue(rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(WATER), 0.) > 0, "the water side took heat");
        // Every mole: the pot's, the head's accounts and what each outlet gave.
        double[] now = rig.pot(), head = rig.unit().head().moles(), vent = rig.unit().venting().moles(), dGave = out, vGave = rig.given.getOrDefault(VENT, new double[4]);
        for (int c = 0; c < 2; c++) {
            double total = now[c] + head[c] + vent[c] + dGave[c] + vGave[c];
            assertEquals(start[c], total, 1e-6 * start[c], "component " + c + " conserved");
        }
    }

    /**
     * The still's determinism gate (codebase review R-ST1, as the column's {@code ColumnRunTest}): the pentane still with its
     * water island's slices 10 ticks off the pot's and its outlets' (as a topology event would leave them), run twice: its
     * jobs completing in the tick they were dispatched in, and then 7 ticks later on the pot's island, 12 on the distillate's,
     * 4 on the vent's and 5 on the water's (the pot's and the outlets' jobs share a round, which closes with its last). The
     * water's slice from tick 1010 is dispatched at 1110: in the first run the outlets' and the pot's commits of [1000, 1100)
     * landed at 1100, before it; in the second they land at 1112, after it (and before the water's commit at 1115, so every
     * commit keeps its order: only the water's reads move against the others' commits).
     * Before the fence the water read the heat in transit as it stood then (STILL_HEAT_READ_REVIEW: a slice's duty, or none),
     * so its heat differed between the runs. Behind the fence it reads what was owed through its start less 440 ticks, which
     * both runs booked by then: the accounts, the totals, the heat each side booked, what the outlets gave, the heat in
     * transit, the jobs' outlets and the condenser's share are the same bit for bit.
     */
    @Test
    void aStillsWaterDoesNotDependOnWhenItsIslandsJobsComplete() {
        var a = pentanes();
        var b = pentanes();
        a.offset(WATER, 10);
        b.offset(WATER, 10);
        b.lags.put(b.owners.get(POT), 7);
        b.lags.put(b.owners.get(DISTILLATE), 12);
        b.lags.put(b.owners.get(VENT), 4);
        b.lags.put(b.owners.get(WATER), 5);
        assertEquals(4, new HashSet<>(List.of(b.owners.get(POT), b.owners.get(DISTILLATE), b.owners.get(VENT), b.owners.get(WATER))).size(), "four islands");
        // 4820 ticks: both runs have committed every slice that ends by 4810 (the last ones were dispatched at 4800 and 4810).
        a.run(241);
        b.run(241);
        double water = a.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(WATER), 0.);
        System.out.printf(Locale.ROOT, "still determinism gate: the water took %.1f J, the condenser gave %.1f J, the pot took %.1f J, %d jobs%n",
                water, a.unit().condensed(), a.unit().heated(), a.jobs.size());
        assertTrue(water > 0, "the water took the condenser's duty: " + water);
        assertEquals(BatchStill.Status.DISTILLING, a.view().status(), () -> a.stills.statusLine(POT));
        var ua = a.unit();
        var ub = b.unit();
        assertArrayEquals(ua.head().moles(), ub.head().moles(), "the distillate's account");
        assertEquals(ua.head().energy(), ub.head().energy(), "the distillate's account's energy");
        assertArrayEquals(ua.venting().moles(), ub.venting().moles(), "the vent's account");
        assertEquals(ua.venting().energy(), ub.venting().energy(), "the vent's account's energy");
        assertEquals(ua.heated(), ub.heated(), "the heat into the pot");
        assertEquals(ua.condensed(), ub.condensed(), "the condenser's duty");
        assertEquals(ua.burning(), ub.burning(), "the fire");
        assertEquals(a.heat, b.heat, "the heat each side booked, the water's among them");
        assertEquals(a.energies, b.energies, "every boundary's energy");
        assertEquals(a.given.keySet(), b.given.keySet());
        for (var e : a.given.entrySet()) assertArrayEquals(e.getValue(), b.given.get(e.getKey()), "what " + e.getKey() + " gave");
        assertArrayEquals(a.pot(), b.pot(), "the pot");
        assertEquals(a.coordinator.transits(), b.coordinator.transits(), "the heat in transit");
        assertEquals(a.jobs.stream().map(j -> j[1]).toList(), b.jobs.stream().map(j -> j[1]).toList(), "the jobs' condenser outlets");
        assertEquals(a.view().condensed(), b.view().condensed(), "the condenser's share");
        assertEquals(a.view().reflux(), b.view().reflux(), "the reflux it leaves");
    }

    /**
     * The liquid fire's and the column jobs' determinism gate (codebase review R-ST2, in the form of the one above): the
     * pentane still fired from its burners, whose fuel line is an island of its own, run twice on the same slice grids (the
     * water's island 10 ticks off the pot's, the burners' 50): its jobs completing in the tick they were dispatched in, and
     * then 7 ticks later on the pot's island, 12 on the distillate's, 4 on the vent's, 5 on the water's and 60 on the
     * burners', with every column solve answering 150 ticks after it was asked (longer than a slice). Before R-ST2 the runs
     * differed on each of two schedules:
     * <ul>
     * <li>The jobs: a job asked at the pot's commit of the slice to e applies at e + 100. At the commit of the slice to
     * e + 100 the first run had the answer and asked the next job; the second (answer at e + 162) skipped it and asked at the
     * slice to e + 200. Now a job is asked only at a slice that starts at or after the last one's apply tick, whose dispatch
     * waited for that answer: at the slice to e + 200 in both.</li>
     * <li>The fire: the pot read the burners' fire as their last commit left it. Their slice to e + 50 commits at e + 50 in
     * the first run, before the pot's dispatch at e + 100, and at e + 110 in the second, after it. The burners read the pot's
     * answer as the pot's last commit or dispatch left it: the first answer (applying at 200) was promoted at the pot's
     * commit at 200 in the first run and at its dispatch at 300 in the second (it landed at 262), so the burners' slice
     * dispatched at 250 asked fuel in one run only. Now the pot takes the fire booked as of its slice start less the fence
     * and the burners the pot's answer and cut alarms as of theirs, each waiting for the other's island through it.</li>
     * </ul>
     * Stopped at 5920 ticks, where both runs have committed the same slices (the pot's to 5900, the water's to 5910, the
     * burners' to 5850): the accounts, totals, bookings, the fuel burned, the transits, the jobs (the slice that asked each
     * and its outlet) and the share are the same bit for bit.
     */
    @Test
    void aLiquidStillsFireAndJobsDoNotDependOnWhenItsIslandsJobsAndSolvesComplete() {
        var a = pentanes(BatchStill.Heater.LIQUID);
        var b = pentanes(BatchStill.Heater.LIQUID);
        for (var rig : List.of(a, b)) {
            rig.offset(WATER, 10);
            rig.offset(BURNERS, 50);
        }
        b.lags.put(b.owners.get(POT), 7);
        b.lags.put(b.owners.get(DISTILLATE), 12);
        b.lags.put(b.owners.get(VENT), 4);
        b.lags.put(b.owners.get(WATER), 5);
        b.lags.put(b.owners.get(BURNERS), 60);
        b.solveLag = 150;
        assertEquals(b.owners.get(FUEL), b.owners.get(BURNERS), "the fuel line is the burners' island");
        assertEquals(5, new HashSet<>(List.of(b.owners.get(POT), b.owners.get(DISTILLATE), b.owners.get(VENT), b.owners.get(WATER), b.owners.get(BURNERS))).size(), "five islands");
        // The fire reaches the pot about 900 ticks after the solid one's (at 1200, two fences after the first answer, against
        // 300), so 1100 ticks more than the gate above: 5920, between the second run's last commits (the pot's round at 5912, the water's at
        // 5915, the burners' at 5910) and the first run's next ones (the burners' at 5950).
        a.run(296);
        b.run(296);
        double water = a.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(WATER), 0.);
        double[] burned = a.exchanged.getOrDefault(BURNERS, new double[4]);
        double fuel = Math.abs(Arrays.stream(burned).sum()), kilograms = Math.abs(burned[0]) * a.model.molecularWeights()[0];
        System.out.printf(Locale.ROOT, "liquid still determinism gate: the water took %.1f J, the condenser gave %.1f J, the pot took %.1f J, the burners took %.4f mol (%.5f kg) of fuel, %d jobs%n",
                water, a.unit().condensed(), a.unit().heated(), fuel, kilograms, a.jobs.size());
        assertTrue(water > 0, "the water took the condenser's duty: " + water);
        assertTrue(fuel > 0, "the burners burned fuel");
        assertTrue(a.unit().heated() > 0, "the fire heated the pot");
        assertEquals(BatchStill.Status.DISTILLING, a.view().status(), () -> a.stills.statusLine(POT));
        var ua = a.unit();
        var ub = b.unit();
        assertArrayEquals(ua.head().moles(), ub.head().moles(), "the distillate's account");
        assertEquals(ua.head().energy(), ub.head().energy(), "the distillate's account's energy");
        assertArrayEquals(ua.venting().moles(), ub.venting().moles(), "the vent's account");
        assertEquals(ua.venting().energy(), ub.venting().energy(), "the vent's account's energy");
        assertEquals(ua.heated(), ub.heated(), "the heat into the pot");
        assertEquals(ua.condensed(), ub.condensed(), "the condenser's duty");
        assertEquals(a.heat, b.heat, "the heat each side booked, the water's and the pot's among them");
        assertEquals(a.energies, b.energies, "every boundary's energy, the fuel's among them");
        assertEquals(a.exchanged.keySet(), b.exchanged.keySet());
        for (var e : a.exchanged.entrySet()) assertArrayEquals(e.getValue(), b.exchanged.get(e.getKey()), "what " + e.getKey() + " exchanged (the fuel burned at " + BURNERS + ")");
        assertArrayEquals(a.pot(), b.pot(), "the pot");
        assertEquals(a.coordinator.transits(), b.coordinator.transits(), "the heat in transit");
        assertEquals(a.solves, b.solves, "the jobs asked");
        assertEquals(a.jobs.stream().map(j -> List.of(j[2], j[1])).toList(), b.jobs.stream().map(j -> List.of(j[2], j[1])).toList(), "the jobs: the slice that asked each and its condenser outlet");
        assertEquals(a.view().condensed(), b.view().condensed(), "the condenser's share");
        assertEquals(a.view().reflux(), b.view().reflux(), "the reflux it leaves");
    }

    /**
     * The certified partners' determinism gate (codebase review R-ST3, in the form of the two above), with the coordinator's
     * certificates on (the world's defaults). The pentane still with its water island 10 ticks off, run twice. The water
     * flows with no heat yet and certifies at rest at its commit c (both runs alike); its outlets' islands, idle on empty
     * accounts, certify too. In the second run the pot's job of the slice that ends at s, the first pot slice start with
     * s - 440 > c, takes 130 ticks once, so the pot's slice from s is dispatched at s + 130 instead of s + 100.
     * <ul>
     * <li>Before R-ST3 the pot's wait for its water ({@code IslandCoordinator.through}) materialised the certified water to
     * the moment it looked: over [c, s + 100) in the first run, [c, s + 130) in the second, so the replayed spans, and the
     * water's booked amounts and energies split there, differed. Now the wait reads the certificate's reach
     * ({@code reached}) and the water is materialised only at its wakes, fixed ticks: the spans are the same.</li>
     * <li>Before R-ST3 nothing woke a certified outlet: its account filled and nothing flowed, so the water took nothing.
     * Now an arrival wakes the outlets' islands a fence after it.</li>
     * </ul>
     * Stopped at a tick both runs have committed alike: the replayed spans, the accounts, totals, bookings, the transits, the
     * jobs and the share are the same bit for bit.
     */
    @Test
    void aCertifiedStillIslandIsMaterialisedAtTicksThatDoNotDependOnWhenItsIslandsJobsComplete() {
        var a = pentanes(BatchStill.Heater.SOLID, CertificatePolicy.defaults());
        var b = pentanes(BatchStill.Heater.SOLID, CertificatePolicy.defaults());
        a.offset(WATER, 10);
        b.offset(WATER, 10);
        long water = a.owners.get(WATER), pot = a.owners.get(POT);
        long certified = -1;
        while (certified < 0) {
            assertTrue(a.epoch[0] < 2000, "the water island certifies at rest before the pot's duty reaches it");
            a.run(.05);
            b.run(.05);
            var snapshot = a.coordinator.observe(water);
            if (snapshot.certificate().isPresent()) certified = snapshot.clock().committedTick();
        }
        assertTrue(b.coordinator.observe(water).certificate().isPresent(), "both runs alike so far");
        long s = ((certified + Stills.FENCE_TICKS) / 100 + 1) * 100;
        a.runTo(s - 1);
        b.runTo(s - 1);
        b.lags.put(pot, 130);
        a.runTo(s + 130);
        b.runTo(s + 130);
        b.lags.remove(pot);
        long stop = 4820;
        while (stop < s + 1020) stop += 100;
        a.runTo(stop);
        b.runTo(stop);
        double heat = a.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(WATER), 0.);
        System.out.printf(Locale.ROOT, "certified still gate: the water certified at %d, the pot's slice from %d late; the water took %.1f J, %d replayed spans%n",
                certified, s, heat, a.replays.values().stream().mapToInt(List::size).sum());
        assertEquals(a.replays, b.replays, "every certified island was materialised over the same spans");
        assertTrue(a.replays.containsKey(water), "the water island rested on its certificate: " + a.replays.keySet());
        assertTrue(a.given.getOrDefault(DISTILLATE, new double[4])[0] > 0, "the distillate flows: its outlet, certified on an empty account, woke when the account filled");
        assertTrue(heat > 0, "the water took the condenser's duty: " + heat);
        assertEquals(BatchStill.Status.DISTILLING, a.view().status(), () -> a.stills.statusLine(POT));
        var ua = a.unit();
        var ub = b.unit();
        assertArrayEquals(ua.head().moles(), ub.head().moles(), "the distillate's account");
        assertEquals(ua.head().energy(), ub.head().energy(), "the distillate's account's energy");
        assertArrayEquals(ua.venting().moles(), ub.venting().moles(), "the vent's account");
        assertEquals(ua.venting().energy(), ub.venting().energy(), "the vent's account's energy");
        assertEquals(ua.heated(), ub.heated(), "the heat into the pot");
        assertEquals(ua.condensed(), ub.condensed(), "the condenser's duty");
        assertEquals(ua.burning(), ub.burning(), "the fire");
        assertEquals(a.heat, b.heat, "the heat each side booked, the water's among them");
        assertEquals(a.energies, b.energies, "every boundary's energy, the water's source and sink among them");
        assertEquals(a.exchanged.keySet(), b.exchanged.keySet());
        for (var e : a.exchanged.entrySet()) assertArrayEquals(e.getValue(), b.exchanged.get(e.getKey()), "what " + e.getKey() + " exchanged");
        assertArrayEquals(a.pot(), b.pot(), "the pot");
        assertEquals(a.coordinator.transits(), b.coordinator.transits(), "the heat in transit");
        assertEquals(a.jobs.stream().map(j -> List.of(j[2], j[1])).toList(), b.jobs.stream().map(j -> List.of(j[2], j[1])).toList(), "the jobs: the slice that asked each and its condenser outlet");
        assertEquals(a.view().condensed(), b.view().condensed(), "the condenser's share");
        assertEquals(a.view().reflux(), b.view().reflux(), "the reflux it leaves");
    }

    /**
     * The refused job's determinism gate (codebase review R-ST3, in the form of the ones above): the pentane still run twice,
     * the second time on a loaded machine whose solve service refuses every still job asked from tick 1950 to 2229. A job
     * is asked at every second pot commit, so the window holds one job's commit (at 2000 or 2100), and the pot's commit at
     * 2200 asks none (with a job at 2000) or is outside the window's jobs (with one at 2100).
     * <ul>
     * <li>Before R-ST3 the refused job was skipped and a later commit asked one of its own pot. The jobs, their answers and
     * everything after them differed.</li>
     * <li>Now the job is held and asked again at each decision point until the service takes it (at 2230), for the same
     * slice and the same apply tick. The pot's slice that needs its answer waits for it in {@code ready} (with a job at 2000
     * the slice from 2100, due at 2200, is dispatched at 2230), so the second run asks and applies what the first did.</li>
     * </ul>
     * At 4820 ticks the jobs (by their contents), the accounts, totals, bookings, the transits and the share are the same
     * bit for bit.
     */
    @Test
    void aColumnJobTheSolveServiceRefusesIsAskedAgainForTheSameSlice() {
        var a = pentanes();
        var b = pentanes();
        b.refuseFrom = 1950;
        b.refuseUntil = 2230;
        a.run(241);
        b.run(241);
        System.out.printf(Locale.ROOT, "refused job gate: %d refusals, %d jobs, the water took %.1f J%n",
                b.refused, b.solves, a.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(WATER), 0.));
        assertTrue(b.refused > 0, "the service refused a job in the second run");
        assertEquals(0, a.refused, "and none in the first");
        assertEquals(a.asked, b.asked, "the jobs: each pot, temperature, reflux and outlet as its commit asked it");
        assertEquals(a.solves, b.solves, "the jobs asked");
        assertEquals(BatchStill.Status.DISTILLING, a.view().status(), () -> a.stills.statusLine(POT));
        var ua = a.unit();
        var ub = b.unit();
        assertArrayEquals(ua.head().moles(), ub.head().moles(), "the distillate's account");
        assertEquals(ua.head().energy(), ub.head().energy(), "the distillate's account's energy");
        assertArrayEquals(ua.venting().moles(), ub.venting().moles(), "the vent's account");
        assertEquals(ua.venting().energy(), ub.venting().energy(), "the vent's account's energy");
        assertEquals(ua.heated(), ub.heated(), "the heat into the pot");
        assertEquals(ua.condensed(), ub.condensed(), "the condenser's duty");
        assertEquals(ua.burning(), ub.burning(), "the fire");
        assertEquals(a.heat, b.heat, "the heat each side booked");
        assertEquals(a.energies, b.energies, "every boundary's energy");
        assertEquals(a.given.keySet(), b.given.keySet());
        for (var e : a.given.entrySet()) assertArrayEquals(e.getValue(), b.given.get(e.getKey()), "what " + e.getKey() + " gave");
        assertArrayEquals(a.pot(), b.pot(), "the pot");
        assertEquals(a.coordinator.transits(), b.coordinator.transits(), "the heat in transit");
        assertEquals(a.view().condensed(), b.view().condensed(), "the condenser's share");
        assertEquals(a.view().reflux(), b.view().reflux(), "the reflux it leaves");
    }

    /**
     * A liquid-fired still that is lighting shows no NO FUEL alarm (R-ST2): its pot reads the fire as of its fence, so the
     * fuel its burners burn reaches it about two fences after it is asked; the fuel is missing only where a span that asked
     * fuel burned none.
     */
    @Test
    void aLiquidStillThatIsLightingShowsNoFuelAlarm() {
        var rig = pentanes(BatchStill.Heater.LIQUID);
        // 800 ticks: after the first answer (the burners ask fuel from then), before the fire is a fence old at the pot.
        rig.run(40);
        assertEquals(0, rig.unit().heated(), "the fire has not reached the pot yet");
        assertFalse(rig.view().alarms().contains(EquipmentAlarm.NO_FUEL), () -> rig.stills.statusLine(POT));
        rig.run(256);
        assertTrue(rig.unit().heated() > 0, "the fire heated the pot");
        assertFalse(rig.view().alarms().contains(EquipmentAlarm.NO_FUEL), () -> rig.stills.statusLine(POT));
    }

    /**
     * Code review finding 2b: a still that solves a column keeps its fire out until the column's first answer. The boiling
     * pentane still loses its engine state, as at a load: until the first answer the pot takes no heat, the fire's total
     * stands, no mole reaches the head's accounts (which would all go to the vent: the condenser returns its headspace gas)
     * and the still reads HEATING (DISTILLING while its outlet gives what its account held); the slice after the answer the
     * heat is back.
     */
    @Test
    void aBoilingStillsFireWaitsForItsColumnsFirstAnswerAfterALoad() {
        var rig = pentanes();
        rig.run(240);
        assertEquals(BatchStill.Status.DISTILLING, rig.view().status(), () -> rig.stills.statusLine(POT));
        rig.stills.removed(POT);
        int solves = rig.solves;
        double heated = rig.unit().heated();
        double[] head = rig.unit().head().moles(), vent = rig.unit().venting().moles();
        boolean heating = false;
        // 800 ticks, as before R-ST2 (SOLVE_TICKS, which was 100, is gone; a cycle is 100): the first job is asked at the
        // first commit, so the first answer's time does not move.
        long waited = 0, limit = 4 * (Stills.CYCLE_TICKS + Stills.APPLY_TICKS);
        while (Double.isNaN(rig.view().headTemperature())) {
            assertTrue(++waited < limit, "the first answer arrives within " + limit + " ticks");
            rig.run(.05);
            if (!Double.isNaN(rig.view().headTemperature())) break;
            var v = rig.view();
            assertEquals(0, v.heat(), 0, "no heat before the first answer");
            assertEquals(heated, rig.unit().heated(), 0, "the fire's total stands");
            double[] h = rig.unit().head().moles(), n = rig.unit().venting().moles();
            for (int c = 0; c < n.length; c++) {
                assertTrue(n[c] <= vent[c] * (1 + 1e-12), "component " + c + " reaches no vent account: " + n[c] + " after " + vent[c]);
                assertTrue(h[c] <= head[c] * (1 + 1e-12), "component " + c + " reaches no distillate account");
            }
            head = h;
            vent = n;
            // Before its first commit IDLE; then HEATING, or DISTILLING while its outlet still gives what its account held.
            if (v.status() != BatchStill.Status.IDLE) {
                heating = true;
                assertTrue(v.status() == BatchStill.Status.HEATING || v.status() == BatchStill.Status.DISTILLING && v.distillateFlow() > 0, rig.stills.statusLine(POT));
            }
        }
        assertTrue(heating, "the waiting still does not read IDLE");
        assertTrue(rig.solves > solves, "the waiting still asked its column");
        System.out.printf(Locale.ROOT, "finding 2b: the first answer after %d ticks%n", waited);
        rig.run(Stills.CYCLE_TICKS / 20.0);
        assertTrue(rig.view().heat() > 0, "the heat is back after the answer: " + rig.stills.statusLine(POT));
        assertTrue(rig.unit().heated() > heated, "the fire burns again");
    }

    /**
     * The condenser with light ends (CONDENSER_LIGHT_ENDS_REVIEW.md, option c): a pot still with its condenser on 15 °C water,
     * charged with a light oil holding propane. The condenser's outlet stands at the water's inlet plus the approach; the
     * propane it cannot hold there goes to the vent account, richer in it than the distillate; every mole stands in the pot,
     * the head's accounts or what the outlets gave. A warmer water, stepped through a topology event, reaches the next queued
     * job only: the step itself forces no solve, the jobs before it kept the old outlet and those after it take the new.
     */
    @Test
    void aLightOilsGasGoesToTheVentAndTheNextJobTakesTheWatersStep() {
        var model = FluidThermodynamics.forNetwork(CATALOG, "icheme:refinery").on(List.of("Propane", "N-pentane", "N-hexane", "Nitrogen"));
        assertEquals(List.of("Propane", "N-pentane", "Nitrogen", "N-hexane", "Water"), model.components());
        int n = model.componentCount();
        var design = new BatchStill.Design(VOLUME, BatchStill.Heater.SOLID, true, 0);
        var devices = List.of(pot(design),
                plain(1, 0, 10, Kind.GENERATOR), plain(101, 1, 10, Kind.PIPE), water(design), plain(201, 5, 10, Kind.PIPE), plain(2, 6, 10, Kind.VOID),
                outlet(DISTILLATE, 20), plain(301, 1, 20, Kind.PIPE), plain(3, 2, 20, Kind.VOID),
                outlet(VENT, 30), plain(302, 1, 30, Kind.PIPE), plain(4, 2, 30, Kind.VOID));
        var charge = per(model, new double[]{.05, .5, 0, .45, 0}, 300, 150_000);
        var states = new HashMap<Long, PassiveNetwork.Reservoir>();
        states.put(POT, contents(model, charge, .6, true));
        states.put(1L, new PassiveNetwork.Reservoir(1, 0, water(model, 288.15, 300_000), PassiveNetwork.NodeKind.GENERATOR));
        states.put(2L, new PassiveNetwork.Reservoir(2, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        for (long id : new long[]{DISTILLATE, VENT})
            states.put(id, new PassiveNetwork.Reservoir(id, 0, per(model, new double[]{0, 1, 0, 0, 0}, 298.15, 150_000), PassiveNetwork.NodeKind.GENERATOR));
        for (long id : new long[]{3, 4})
            states.put(id, new PassiveNetwork.Reservoir(id, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        var basis = new WorldTopologyLedger.FluidBasis("icheme:refinery", model.components(), "still-test");
        var unit = StillUnit.built(POT, WATER, DISTILLATE, VENT, 0, design, n).withFiring(1);
        var rig = new Rig(model, basis, devices, states, unit);
        rig.items = Integer.MAX_VALUE;
        double[] start = rig.pot();
        rig.run(240);
        print("light oil", rig);
        assertTrue(rig.solves > 0, "the column solved");
        for (var job : rig.jobs)
            assertTrue(job[1] == StillColumn.TOTAL_CONDENSER || Math.abs(job[1] - (288.15 + BatchStill.OUTLET_APPROACH)) < .1,
                    "the outlet: the total condenser's before the water's first record, then the water's inlet (its pipe warms it a little) plus the approach: " + job[1]);
        assertEquals(288.15 + BatchStill.OUTLET_APPROACH, rig.jobs.getLast()[1], .1, "the water's inlet plus the approach");
        var dGave = rig.given.getOrDefault(DISTILLATE, new double[n]);
        double[] vented = rig.unit().venting().moles().clone(), vGave = rig.given.getOrDefault(VENT, new double[n]);
        for (int c = 0; c < n; c++) vented[c] += vGave[c];
        double ventTotal = Arrays.stream(vented).sum(), distilled = Arrays.stream(dGave).sum() + Arrays.stream(rig.unit().head().moles()).sum();
        System.out.printf(Locale.ROOT, "light oil: vented %s, distillate %s, status %s%n", Arrays.toString(vented), Arrays.toString(dGave), rig.view().status());
        assertTrue(vented[0] > 0, "the propane the outlet cannot hold went to the vent account");
        assertTrue(distilled > 0, "the condenser's liquid reached the spout's account");
        assertTrue(vented[0] / ventTotal > dGave[0] / Arrays.stream(dGave).sum(), "the vent is richer in propane than the distillate");
        double[] now = rig.pot(), head = rig.unit().head().moles(), vent = rig.unit().venting().moles();
        for (int c : new int[]{0, 1, 3})
            assertEquals(start[c], now[c] + head[c] + vent[c] + dGave[c] + vGave[c], 1e-6 * start[c], "component " + c + " conserved");
        // The water's step: no solve forced, the next queued job takes it.
        int solves = rig.solves, queued = rig.jobs.size();
        long stepped = rig.epoch[0];
        rig.step(1, water(model, 298.15, 300_000));
        assertEquals(solves, rig.solves, "the step forces no solve");
        rig.run(60);
        assertTrue(rig.jobs.size() > queued, "jobs were queued after the step");
        for (int k = 0; k < queued; k++) assertTrue(rig.jobs.get(k)[1] < 298.15, "a job before the step kept its outlet");
        assertEquals(298.15 + BatchStill.OUTLET_APPROACH, rig.jobs.getLast()[1], .1, "a job after the step: the new water's inlet plus the approach");
        for (var job : rig.jobs.subList(queued, rig.jobs.size()))
            assertTrue(job[0] > stepped, "every later job was queued on the schedule, after the step");
    }

    /** An open still of {@code stages} trays at reflux {@code reflux} on the pilot's ethanol and water, charged with 60 L of a wash at 364 K. */
    private static Rig washStill(int stages, double reflux) {
        return washStill(com.wormzjl.icheme.science.material.PilotAqueousTestCatalog.catalog(), com.wormzjl.icheme.science.material.PilotAqueousTestCatalog.PACKAGE_ID, stages, reflux);
    }

    /** {@link #washStill(int, double)} on {@code id} of {@code catalog}: its view of ethanol and nitrogen, water last, amounts by id. */
    private static Rig washStill(com.wormzjl.icheme.science.material.MaterialCatalog catalog, String id, int stages, double reflux) {
        return washStill(catalog, id, stages, reflux, 1);
    }

    /** {@link #washStill(com.wormzjl.icheme.science.material.MaterialCatalog, String, int, double)} under time factor {@code factor}. */
    private static Rig washStill(com.wormzjl.icheme.science.material.MaterialCatalog catalog, String id, int stages, double reflux, int factor) {
        var model = FluidThermodynamics.forNetwork(catalog, id).on(List.of("Ethanol", "Nitrogen")).withTime(com.wormzjl.icheme.science.fluid.SimulationTime.of(factor));
        assertEquals(java.util.Set.of("Ethanol", "Nitrogen", "Water"), java.util.Set.copyOf(model.components()));
        assertEquals("Water", model.components().getLast());
        int e = model.components().indexOf("Ethanol"), w = model.components().indexOf("Water");
        double[] wash = new double[3], spirit = new double[3];
        wash[e] = WASH;
        wash[w] = 1 - WASH;
        spirit[e] = 1;
        var design = new BatchStill.Design(VOLUME, BatchStill.Heater.SOLID, true, stages);
        var devices = List.of(pot(design),
                plain(1, 0, 10, Kind.GENERATOR), plain(101, 1, 10, Kind.PIPE), water(design), plain(201, 5, 10, Kind.PIPE), plain(2, 6, 10, Kind.VOID),
                outlet(DISTILLATE, 20), plain(301, 1, 20, Kind.PIPE), plain(3, 2, 20, Kind.VOID),
                outlet(VENT, 30), plain(302, 1, 30, Kind.PIPE), plain(4, 2, 30, Kind.VOID));
        var states = new HashMap<Long, PassiveNetwork.Reservoir>();
        states.put(POT, contents(model, per(model, wash, 364, 150_000), .6, true));
        states.put(1L, new PassiveNetwork.Reservoir(1, 0, water(model, 288.15, 300_000), PassiveNetwork.NodeKind.GENERATOR));
        states.put(2L, new PassiveNetwork.Reservoir(2, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        for (long d : new long[]{DISTILLATE, VENT})
            states.put(d, new PassiveNetwork.Reservoir(d, 0, per(model, spirit, 298.15, 150_000), PassiveNetwork.NodeKind.GENERATOR));
        for (long d : new long[]{3, 4})
            states.put(d, new PassiveNetwork.Reservoir(d, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        var basis = new WorldTopologyLedger.FluidBasis(id, model.components(), "still-test");
        var unit = StillUnit.built(POT, WATER, DISTILLATE, VENT, 0, design, model.componentCount()).withFiring(1).withReflux(reflux);
        var rig = new Rig(model, basis, devices, states, unit);
        rig.items = Integer.MAX_VALUE;
        return rig;
    }

    /** A wash of 10 % ethanol by volume: 0.0332 by mole (BatchStillTest). */
    private static final double WASH = .0332;

    /**
     * W4: 60 L of a wash in an open pot (2981 mol, 98.975 ethanol), fired at 10.95 kW from 364 K. It warms to its bubble
     * point at the pot's ambient (about 365.9 K at 102 kPa; 365.72 K at 1 atm), gains its gas there and boils at about
     * 0.27 mol/s, following its bubble point as it strips. Its energy closes: the heat in is the pot's energy gained and what
     * left by its vent. (The network found no gas in an open pot below its height's ambient: W4_WASH_NO_BOIL.md.)
     */
    @Test
    void aWashInAnOpenPotBoilsAtItsBubblePoint() {
        var rig = washStill(0, 0);
        double[] onset = boil(rig);
        assertEquals(365.72, onset[0], .3, "the wash's bubble point");
        assertEquals(.27, onset[1], .03, "the boil-up: the firing over the latent heat");
    }

    /**
     * W6 G10 (batch 2026-11-11-aqueous-solvents): the same wash on the network package {@code icheme:refinery}, whose ethanol is
     * the main record: it boils from the pilot's bubble point (92.57 C at 1 atm, 365.72 K) at the pilot's boil-up.
     */
    @Test
    void aWashOnTheNetworkPackageBoilsAsOnThePilot() {
        var catalog = com.wormzjl.icheme.science.material.MaterialCatalog.bundled();
        String network = catalog.presets().network().packageId();
        assertEquals("icheme:refinery", network);
        double[] onset = boil(washStill(catalog, network, 0, 0));
        double[] pilot = boil(washStill(0, 0));
        System.out.printf(Locale.ROOT, "W6 wash pot on %s: boils from %.4f K at %.5f mol/s (pilot %.4f K, %.5f mol/s)%n", network, onset[0], onset[1], pilot[0], pilot[1]);
        assertEquals(365.72, onset[0], .3, "the wash's bubble point");
        assertEquals(pilot[0], onset[0], 1e-6, "the pilot's onset");
        assertEquals(pilot[1], onset[1], 1e-6 * pilot[1], "the pilot's boil-up");
    }

    /**
     * The merge of main 0.27.1 (MAIN_MERGE_PLAN section 5): the wash of {@link #aWashInAnOpenPotBoilsAtItsBubblePoint} under
     * time factor 4 is fired on process time, so in a quarter of the ticks it takes the heat and boils off what it does in
     * 180 s at factor 1; the view keeps its compounds and its water (withTime on a view). The heat booked trails the run by
     * one cadence (100 ticks of play: 5 s of process time at factor 1, 20 s at 4). The fire waits for the condenser's first
     * answer (code review finding 2b), which comes in the same ticks of play at either factor and takes effect at a slice's
     * dispatch: the pot takes no heat before it, and from the tick the answer shows, the slice already dispatched included,
     * 180 s of process time are booked (3600 ticks at factor 1, 900 at 4). The boil-off agrees within the coarser slices' 5 %.
     */
    @Test
    void aWashAtTimeFactorFourBoilsInAQuarterOfTheTicks() {
        var catalog = com.wormzjl.icheme.science.material.PilotAqueousTestCatalog.catalog();
        String id = com.wormzjl.icheme.science.material.PilotAqueousTestCatalog.PACKAGE_ID;
        int[] factors = {1, 4};
        double[] heat = new double[2], gone = new double[2];
        double rating = Double.NaN;
        for (int k = 0; k < 2; k++) {
            var rig = washStill(catalog, id, 0, 0, factors[k]);
            assertEquals(List.of("Ethanol", "Nitrogen", "Water"), rig.model.components());
            rating = rig.unit().design().rating();
            // 800 ticks, as before R-ST2 (a cycle for the gone SOLVE_TICKS, both 100).
            while (Double.isNaN(rig.view().headTemperature()) && rig.epoch[0] < 4 * (Stills.CYCLE_TICKS + Stills.APPLY_TICKS)) rig.run(.05);
            assertFalse(Double.isNaN(rig.view().headTemperature()), "the condenser answered");
            assertEquals(0, rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(POT), 0.), 0, "no heat before the first answer");
            System.out.printf(Locale.ROOT, "wash at factor %d: the first answer at tick %d%n", factors[k], rig.epoch[0]);
            double start = Arrays.stream(rig.potNode().inventory().moles()).sum();
            rig.run(180.0 / factors[k]);
            heat[k] = rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(POT), 0.);
            gone[k] = start - Arrays.stream(rig.potNode().inventory().moles()).sum();
        }
        System.out.printf(Locale.ROOT, "wash at factors 1 and 4: heat %.1f / %.1f J, boiled %.4f / %.4f mol%n", heat[0], heat[1], gone[0], gone[1]);
        assertEquals(rating * 180, heat[0], 1e-3 * rating * 180, "factor 1: 180 s of firing");
        assertEquals(heat[0], heat[1], 1e-9 * heat[0], "factor 4: the same heat in a quarter of the ticks");
        assertTrue(gone[0] > 10, "the wash boils: " + gone[0] + " mol");
        assertEquals(gone[0], gone[1], .05 * gone[0], "the same boil-off over the same process time");
    }

    /**
     * The pot of {@code rig} fired for 180 s in 10 s slices: the temperature where it gains its gas and its first boil-up, mol/s.
     * It never superheats, follows its bubble point once boiling, and its energy closes (heat in = the pot's gain and what left).
     */
    private static double[] boil(Rig rig) {
        var model = rig.model;
        var start = rig.potNode();
        double u0 = start.inventory().internalEnergy();
        double onset = Double.NaN, released = Double.NaN;
        double[] before = null;
        for (int k = 0; k < 18; k++) {
            rig.run(10);
            var node = rig.potNode();
            var s = node.state();
            boolean gas = FluidThermodynamics.holdsPhase(s, FluidThermodynamics.GAS);
            double[] moles = node.inventory().moles();
            var column = new StillColumn(new NetworkStageThermo(model), s.pressure());
            double bubble = column.bubble(moles, s.temperature()).temperature();
            System.out.printf(Locale.ROOT, "W4 wash pot at %.0f s: %.3f K (bubble %.3f K at %.1f Pa), gas %b, %.3f mol%n", rig.epoch[0] / 20.0, s.temperature(), bubble,
                    s.pressure(), gas, Arrays.stream(moles).sum());
            if (gas && Double.isNaN(onset)) onset = s.temperature();
            else if (gas && Double.isNaN(released)) released = (Arrays.stream(before).sum() - Arrays.stream(moles).sum()) / 10;
            if (gas) assertEquals(bubble, s.temperature(), .5, "the boiling pot follows its bubble point");
            else assertTrue(s.temperature() < bubble + .5, "no superheat: " + s.temperature() + " over " + bubble);
            before = moles;
        }
        System.out.printf(Locale.ROOT, "W4 wash pot: boils from %.3f K, releases %.4f mol/s at first; energies %s%n", onset, released, rig.energies);
        var end = rig.potNode();
        double heat = rig.heat.getOrDefault(PhysicalFluidTopology.sideIdentity(POT), 0.);
        double out = 0;
        for (var e : rig.energies.entrySet()) if (e.getKey().startsWith(POT + " ") && !e.getKey().endsWith("HEAT")) out += e.getValue();
        assertTrue(heat > 0);
        // What leaves the pot is booked negative: its vent and its exchanges.
        assertEquals(end.inventory().internalEnergy() - u0, heat + out, 1e-6 * heat, "the heat in is the pot's energy gained and what left");
        return new double[]{onset, released};
    }

    /**
     * W4: the same wash under four trays at reflux 3: the column carries the pot's water, so the head passes ethanol before
     * water (StillHeadTest: an ethanol share of 0.727 and water's 0.095), and every mole of ethanol and water stands in the
     * pot, the head's accounts or what the outlets gave.
     */
    @Test
    void aWashInAPlacedStillIsRectified() {
        var rig = washStill(4, 3);
        double[] start = rig.pot();
        rig.run(300);
        print("wash", rig);
        var v = rig.view();
        assertEquals(BatchStill.Status.DISTILLING, v.status(), () -> rig.stills.statusLine(POT));
        assertTrue(rig.solves > 0, "the column solved");
        assertTrue(v.headTemperature() < v.potTemperature(), "the head is cooler than the pot: " + v.headTemperature() + " / " + v.potTemperature());
        var head = rig.potNode().inventory().pool().head();
        assertNotNull(head, "the column's head is on the pot");
        System.out.printf(Locale.ROOT, "W4 wash in a still: head ethanol share %.4f, water share %.4f, status %s%n", head.recovery(0), head.recovery(2), rig.stills.statusLine(POT));
        assertEquals(.727, head.recovery(0), .05, "the head passes ethanol as StillHeadTest's");
        assertTrue(head.recovery(0) > 2 * head.recovery(2), "ethanol before water");
        var out = rig.given.getOrDefault(DISTILLATE, new double[3]);
        assertTrue(Arrays.stream(out).sum() > 0, "the distillate flows");
        double[] now = rig.pot(), held = rig.unit().head().moles(), vent = rig.unit().venting().moles(), vGave = rig.given.getOrDefault(VENT, new double[3]);
        for (int c : new int[]{0, 2}) {
            double total = now[c] + held[c] + vent[c] + out[c] + vGave[c];
            assertEquals(start[c], total, 1e-9 * start[c], "component " + c + " conserved");
        }
    }

    /** A diverter valve fed from the west joins the outlet it is set to: east, then south, then north. */
    @Test
    void aDiverterValveJoinsItsInletAndTheOutletItIsSetTo() {
        var model = FluidTestSupport.networkModel();
        var liquid = water(model, 300, 300_000);
        var states = Map.of(1L, new PassiveNetwork.Reservoir(1, 0, liquid, PassiveNetwork.NodeKind.GENERATOR),
                7L, new PassiveNetwork.Reservoir(7, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID),
                9L, new PassiveNetwork.Reservoir(9, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID),
                11L, new PassiveNetwork.Reservoir(11, 0, water(model, 300, 101_325), PassiveNetwork.NodeKind.VOID));
        assertEquals(List.of(EAST, SOUTH, NORTH), PhysicalFluidTopology.diverterOutlets(WEST));
        long[] voids = {7, 9, 11};
        for (int k = 0; k < 3; k++) {
            int joints = PhysicalFluidTopology.diverterJoints(WEST, k);
            assertEquals(k, PhysicalFluidTopology.diverterOutlet(WEST, joints));
            var diverter = PhysicalFluidTopology.Device.builder(5, at(1, 0, 0), Kind.DIVERTER_VALVE, WEST, STUB, new FlowControl.Passive()).joints(joints).build();
            assertEquals(Kind.PIPE, diverter.hydraulicKind(), "a diverter is a pipe through its open pair");
            var devices = List.of(plain(1, 0, 0, Kind.GENERATOR), diverter,
                    plain(6, 2, 0, Kind.PIPE), plain(7, 3, 0, Kind.VOID),
                    PhysicalFluidTopology.Device.builder(8, at(1, 0, 1), Kind.PIPE, SOUTH, STUB, new FlowControl.Passive()).build(), PhysicalFluidTopology.Device.builder(9, at(1, 0, 2), Kind.VOID, SOUTH, STUB, new FlowControl.Passive()).build(),
                    PhysicalFluidTopology.Device.builder(10, at(1, 0, -1), Kind.PIPE, NORTH, STUB, new FlowControl.Passive()).build(), PhysicalFluidTopology.Device.builder(11, at(1, 0, -2), Kind.VOID, NORTH, STUB, new FlowControl.Passive()).build());
            var compiled = PhysicalFluidTopology.compile(devices, states);
            var fed = compiled.islands().stream().map(PhysicalFluidTopology.Island::graph).filter(g -> g.reservoirs().stream().anyMatch(r -> r.id() == 1)).findFirst().orElseThrow();
            for (int j = 0; j < 3; j++) {
                long sink = voids[j];
                assertEquals(j == k, fed.reservoirs().stream().anyMatch(r -> r.id() == sink), "outlet " + k + ": void " + sink);
            }
        }
        assertThrows(IllegalArgumentException.class, () -> PhysicalFluidTopology.Device.builder(5, at(1, 0, 0), Kind.DIVERTER_VALVE, WEST, STUB, new FlowControl.Passive()).build(), "a diverter has one outlet open");
    }

    /** The still's facts survive the fluid facts' write and read: its devices, design, accounts, fire, settings and totals. */
    @Test
    void aStillsFactsRoundTripThroughTheFluidFacts() {
        var model = FluidTestSupport.networkModel();
        int m = model.componentCount();
        var design = new BatchStill.Design(.5, BatchStill.Heater.LIQUID, true, 3);
        double[] held = new double[m], vented = new double[m];
        held[0] = 1.25;
        vented[m - 1] = .5;
        var unit = new StillUnit(POT, WATER, DISTILLATE, VENT, 24, design.volume(), design.heater(), true, 3,
                new Account(held, -4.5e4), new Account(vented, 1.5e3), 0, .65, Double.POSITIVE_INFINITY, 3.2e7, 2.9e7);
        var still = new StillUnit(30, 0, 0, 0, 0, .1, BatchStill.Heater.SOLID, false, 0, Account.empty(m), Account.empty(m), 1.75e6, .4, StillUnit.DEFAULT_REFLUX, 1e5, 0);
        var active = new TreeMap<Long, WorldTopologyLedger.Registration>();
        for (var d : List.of(pot(design), PhysicalFluidTopology.Device.builder(30, at(0, 5, 0), Kind.RESERVOIR, NORTH, STUB, new FlowControl.Passive()).heat(new HeatUnit(HeatSides.Unit.STILL, HeatSides.Side.POT, .4, 0)).build()))
            active.put(d.id(), new WorldTopologyLedger.Registration(d, FluidDeviceSpec.nitrogen(CATALOG), 0));
        var empty = WorldTopologyLedger.Snapshot.empty(CATALOG);
        var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
        ledger.still(unit);
        ledger.still(still);
        var bytes = FluidFacts.world(ledger.snapshot());
        var read = FluidFacts.world(bytes, 0, bytes.length);
        assertEquals(2, read.stills().size());
        for (var expected : List.of(unit, still)) {
            var actual = read.stills().stream().filter(u -> u.id() == expected.id()).findFirst().orElseThrow();
            assertEquals(List.of(expected.water(), expected.distillate(), expected.vent(), expected.burners()), List.of(actual.water(), actual.distillate(), actual.vent(), actual.burners()));
            assertEquals(expected.design(), actual.design());
            assertArrayEquals(expected.head().moles(), actual.head().moles(), 0);
            assertEquals(expected.head().energy(), actual.head().energy(), 0);
            assertArrayEquals(expected.venting().moles(), actual.venting().moles(), 0);
            assertEquals(expected.venting().energy(), actual.venting().energy(), 0);
            assertEquals(List.of(expected.burning(), expected.firing(), expected.reflux(), expected.heated(), expected.condensed()),
                    List.of(actual.burning(), actual.firing(), actual.reflux(), actual.heated(), actual.condensed()), "the fire, the settings and the totals");
        }
        var snapshot = read.snapshot(0, List.of(), solid -> {
            throw new AssertionError("no solids");
        });
        assertEquals(Set.of(POT, 30L), snapshot.stills().keySet(), "the ledger takes them back");
    }
}
