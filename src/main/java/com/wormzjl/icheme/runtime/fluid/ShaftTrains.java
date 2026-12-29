package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PassiveStepSolver;
import com.wormzjl.icheme.science.fluid.network.ShaftPlan;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import com.wormzjl.icheme.science.machine.SpeedControl;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import com.wormzjl.icheme.science.machine.SteamTurbine;
import java.util.*;

/**
 * The shaft trains of a world (batch 2026-11-03-rotating-machinery, W3; build plan sections 1, 2 and 5). It owns the
 * compiled trains and their engine state, and is the coordinator's {@link IslandCoordinator.Shafts} hook:
 * <ul>
 * <li>at an island's dispatch, each driven machine's speed share, a frame's displacement and a governor valve's target
 * ({@link #plans}: reads of what the last step decided, no solve);</li>
 * <li>at each commit and replay, the shaft power each machine took and a turbine gave ({@link #booked}: records only);</li>
 * <li>at the coordinator's decision points, one driver step per train per tick for the trains that booked
 * ({@link #decide}); a speed change past {@link ShaftTrain#SPEED_DEADBAND}, a trip, a start or a reset wakes the
 * driven islands ({@link IslandCoordinator#shaftsMoved}).</li>
 * </ul>
 * Parts change only by queued {@link Event}s (block hooks, structures, the debug command, a speed sensor), applied at the
 * tick drain ({@link #apply}); only then do trains recompile. A train is state: its key is its lowest part's identity.
 */
public final class ShaftTrains implements IslandCoordinator.Shafts {
    /** The most queued shaft events; a full queue drops the newest (a command placing a whole field of shafts). */
    public static final int MAXIMUM_EVENTS = 65536;
    /** The heat capacity ratio of steam for a governor's first target, before the turbine has booked (build plan case 2). */
    static final double STEAM_K = 1.3;
    /** How many pipes a governor binding walks upstream of a turbine's inlet at most. */
    static final int GOVERNOR_WALK = 64;

    /** A queued change to the parts. */
    public sealed interface Event permits Put, Remove, Configure, Reset, Governor, CreateInput, Hold {
    }

    /**
     * Part {@code unit} is held, or released (registry first, batch 2026-11-03-save-corruption, W5c C1, option Q1): the
     * re-alignment found another block in its cell, or found its block standing again. A held part joins no train, so its
     * train splits there.
     */
    public record Hold(long unit, boolean on) implements Event {
    }

    /**
     * What a Create coupling at {@code cell} reads of its Create network (W6b, D40): its |rpm| (0 at rest or overstressed)
     * and the stress it may take, su: the network's spare stress plus what the coupling draws already. Queued by the
     * coupling's block entity when Create's speed or spare moves past {@link com.wormzjl.icheme.science.machine.CreateCoupling#moved};
     * engine state, never saved (reading A147).
     */
    public record CreateInput(PhysicalFluidTopology.Position cell, double rpm, double stress,double demand,boolean connected,double actualPower) implements Event {
        public CreateInput(PhysicalFluidTopology.Position cell,double rpm,double stress,double demand,boolean connected){this(cell,rpm,stress,demand,connected,demand);}
        public CreateInput(PhysicalFluidTopology.Position cell,double rpm,double stress){this(cell,rpm,stress,0,true);}
        public CreateInput {
            Objects.requireNonNull(cell);
            if (!(rpm >= 0) || !Double.isFinite(rpm) || !Double.isFinite(stress)||!(demand>=0)||!Double.isFinite(demand)||!(actualPower>=0)||!Double.isFinite(actualPower)||actualPower>demand+1e-6) throw new IllegalArgumentException("Invalid Create input");
        }
    }

    /** A part at {@code position}, built by {@code make} from the identity it keeps (a part of the same kind already there) or takes. */
    public record Put(PhysicalFluidTopology.Position position, ShaftNetwork.Kind kind, java.util.function.LongFunction<ShaftUnit> make) implements Event {
        public Put {
            Objects.requireNonNull(position);
            Objects.requireNonNull(kind);
            Objects.requireNonNull(make);
        }
    }

    /** The part at {@code position} leaves. */
    public record Remove(PhysicalFluidTopology.Position position) implements Event {
        public Remove {
            Objects.requireNonNull(position);
        }
    }

    /** New settings for unit {@code unit}: start, stop, mode, set point, power limit, a gearbox's ratio. */
    public record Configure(long unit, ShaftUnit.Settings settings) implements Event {
        public Configure {
            Objects.requireNonNull(settings);
        }
    }

    /** The player resets unit {@code unit}'s latched trip. */
    public record Reset(long unit) implements Event {
    }

    /** A speed sensor installed on ({@code sensor}) or removed from ({@code null}) the turbine registered as {@code turbine}. */
    public record Governor(long turbine, UUID sensor) implements Event {
    }

    /** What the trains need of the world: a registry edit of a valve's control, a turbine's speed sensor, a shaft block's drawn size. */
    public interface Host {
        void edit(long device, FlowControl.ControlValve control);

        UUID speedSensor(long turbine);

        void resize(PhysicalFluidTopology.Position shaft, int pixels);

        /**
         * The drawn diameter, px, of driven unit {@code unit}'s shaft end, where its train joins it (its built shape's
         * {@code ShapeRasterizer.Shaft#pixels}); 0 where it has no shape (a Create coupling) or none is known.
         */
        default int drawnPixels(ShaftUnit unit) {
            return 0;
        }

        /** The Create coupling at {@code coupling} draws {@code impact} su per rpm on its Create network from now (W6b). */
        default void stress(PhysicalFluidTopology.Position coupling, double impact) {
        }

        /** Hosts connected to a VFD over its data cable. */
        default Set<Long> linked(long motor) { return Set.of(); }
        default void output(PhysicalFluidTopology.Position port,double rpm,double watts) {}
        default void removed(long id) {}
        /** Unit {@code unit}'s controller's order in force (control system brief 8), or null: its own settings act. */
        default DriveOrder order(long unit) { return null; }
        Host NONE = new Host() {
            public void edit(long device, FlowControl.ControlValve control) {
            }

            public UUID speedSensor(long turbine) {
                return null;
            }

            public void resize(PhysicalFluidTopology.Position shaft, int pixels) {
            }
        };
    }

    /**
     * A part as a page shows it (W7; read only): its status word, its train's driver speed (rpm) and its own (rpm), its speed
     * share, the train's demand (W), the shaft power it gives or takes (W), a motor's electric draw or a generator's output
     * (W) and FE per tick, its settings and trip ({@code NO_POWER} too, which is never saved), and a motor's or generator's
     * electric store (W5, reading A67: content, capacity, FE per tick in and out, {@code NO POWER}, {@code UNMETERED}), or null.
     */
    public record View(long unit, ShaftNetwork.Kind kind, String status, double driverSpeed, double speed, double share, double demand, double shaftPower,
                       double electricPower, double energyPerTick, ShaftUnit.Settings settings, ShaftTrain.Trip trip, ElectricStores.View electric) {
    }

    /**
     * A driven machine's duty at its last booking: its flow (m³/s) and discharge pressure (Pa), its set points, and the
     * speed shares that meet them. A machine's shares are two 40-step bisections; they are solved when a regulating driver first
     * reads them, from the booking's own inputs, so a train whose driver holds a set speed never solves them (M-11).
     */
    private static final class Duty {
        final double flow, pressure, setFlow, setPressure;
        /** A machine's law (null for a frame), a frame's law (null for a machine), the booking's head, density and suction
         * pressure, and the heat capacity ratio the solve reads on that suction (M-07: {@code PassiveStepSolver.suctionKappa}). */
        private final com.wormzjl.icheme.science.machine.MachineLaw law;
        private final com.wormzjl.icheme.science.machine.PositiveDisplacement frame;
        private final double head, density, suction, kappa;
        /** The machine's speed share in the booked slice, and the drop of the flow valve that regulated in its series there, Pa
         * ({@link #SHUT} for a shut one, NaN for none, or where the measured flow stood above the set flow). */
        private final double speed, valveDrop;
        private double flowSpeed, pressureSpeed;
        private boolean flowSolved, pressureSolved;
        /** What the machine gives before a check valve that its own line stands shut against, Pa ({@code PipeObservation.onItsMover}); NaN on any other line. */
        double own = Double.NaN;
        /** The driver held the frame below its displacement in the booked slice ({@link FlowControl.Compressor#stalls}). */
        boolean stalled;

        private Duty(double flow, double pressure, double setFlow, double setPressure, com.wormzjl.icheme.science.machine.MachineLaw law,
                     com.wormzjl.icheme.science.machine.PositiveDisplacement frame, double head, double density, double suction, double kappa,
                     double speed, double valveDrop) {
            this.speed = speed;
            this.valveDrop = valveDrop;
            this.flow = flow;
            this.pressure = pressure;
            this.setFlow = setFlow;
            this.setPressure = setPressure;
            this.law = law;
            this.frame = frame;
            this.head = head;
            this.density = density;
            this.suction = suction;
            this.kappa = kappa;
        }

        /** Whether the machine asks the same torque at every speed: every frame, or a machine whose law says so. */
        boolean constantTorque() {
            return frame != null || law != null && law.constantTorque();
        }

        static Duty machine(double flow, double pressure, double setFlow, double setPressure, com.wormzjl.icheme.science.machine.MachineLaw law, double head, double density, double suction, double kappa,
                            double speed, double valveDrop) {
            return new Duty(flow, pressure, setFlow, setPressure, law, null, head, density, suction, kappa, speed, valveDrop);
        }

        static Duty frame(double flow, double pressure, double setFlow, double setPressure, com.wormzjl.icheme.science.machine.PositiveDisplacement law, double head, double suction) {
            return new Duty(flow, pressure, setFlow, setPressure, null, law, head, Double.NaN, suction, Double.NaN, Double.NaN, Double.NaN);
        }

        /**
         * A held member has no hydraulic slice. Its head is reconstructed, not measured: the casing's own curve at the
         * column's modeled flow and the speed share (no density, so {@link #pumpHead} reads the curve). Head regulation on it
         * holds the rated head on that curve (owner decision D5 A of the Codex GUI/runtime review); no discharge pressure
         * of the loop enters it.
         */
        static Duty columnPump(CentrifugalPump pump, double flow, double speed) {
            return machine(flow, Double.NaN, 0, 0, pump, Double.NaN, Double.NaN, Double.NaN, Double.NaN, speed, Double.NaN);
        }

        /** The head, m: measured from the booked rise on its density; a held member's ({@link #columnPump}) reconstructed from its curve. */
        double pumpHead(CentrifugalPump pump) {
            return density > 0 ? head / (density * CentrifugalPump.GRAVITY) : pump.head(flow, speed);
        }

        double flow() { return flow; }
        /** The discharge pressure the drive measures: behind the machine's line, or its own where a check valve parts the two. */
        double pressure() { return Double.isNaN(own) ? pressure : own; }
        /** The discharge pressure a loop on the drive reads beside its sensor's ({@code HoldLaws.drivePressure}): the two stand on one side of a shut check valve. */
        double discharge() { return Double.isNaN(own) ? suction + head : own; }
        double setFlow() { return setFlow; }
        double setPressure() { return setPressure; }

        /** The speed share that delivers the set flow at the booked head; NaN without a set flow. */
        double flowSpeed() {
            if (!flowSolved) {
                flowSpeed = flowShare(setFlow);
                flowSolved = true;
            }
            return flowSpeed;
        }

        /** The speed share that delivers flow {@code set} at the booked head (a controller's order, brief 8): the set flow's own where it is the set flow. */
        double flowSpeed(double set) {
            return set == setFlow ? flowSpeed() : flowShare(set);
        }

        private double flowShare(double set) {
            return !(set > 0) ? Double.NaN : frame != null ? com.wormzjl.icheme.science.machine.SpeedControl.requiredSpeed(frame, set, head)
                    : com.wormzjl.icheme.science.machine.SpeedControl.requiredSpeed(law, set, head, density, suction, kappa, com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED, com.wormzjl.icheme.science.machine.SpeedControl.REGULATED_TOP);
        }

        /** Whether a flow valve in the machine's series stood shut in the booked slice ({@link #SHUT}). */
        boolean valveShut() {
            return law != null && valveDrop == SHUT;
        }

        /**
         * The trim (owner decision D4 of the pump-valve work, "Drive trims the valve"): while a flow valve in the pump's series
         * regulated and the measured flow stood at or below the set flow, the speed share whose curve gives, at the measured
         * flow, the booked rise less the valve's drop with {@link com.wormzjl.icheme.science.machine.SpeedControl#VALVE_TRIM_MARGIN}
         * of it left on the valve: {@code rise(Q, s) (1 - margin) = rise_now - drop}, both in Pa. Never above the booked speed
         * (a valve already under the margin asks for none). A shut flow valve in the series ({@link #SHUT}) passes no flow at any
         * speed, so the speed asked is {@link com.wormzjl.icheme.science.machine.Motor#LOWEST_SPEED}: the same steps down, the
         * measure still the flow, so the valve's opening hands the speed back to the trim or the secant. NaN where no such valve
         * regulated or stood shut: the flow secant decides.
         */
        double trimSpeed() {
            if (law != null && valveDrop == SHUT) return com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED;
            if (law == null || !(valveDrop >= 0) || !(speed > 0)) return Double.NaN;
            double rise = (head - valveDrop) / (1 - com.wormzjl.icheme.science.machine.SpeedControl.VALVE_TRIM_MARGIN);
            return com.wormzjl.icheme.science.machine.SpeedControl.requiredSpeed(law, flow, rise, density, suction, kappa, com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED, speed);
        }

        /** The speed share that holds the set discharge pressure at the booked flow; NaN without a set pressure, and for a frame, whose law gives one flow at any pressure. */
        double pressureSpeed() {
            if (!pressureSolved) {
                pressureSpeed = pressureShare(setPressure);
                pressureSolved = true;
            }
            return pressureSpeed;
        }

        /** The speed share that holds discharge pressure {@code set} at the booked flow (a controller's order, brief 8): the set pressure's own where it is the set pressure. */
        double pressureSpeed(double set) {
            return set == setPressure ? pressureSpeed() : pressureShare(set);
        }

        private double pressureShare(double set) {
            return !(set > 0) || law == null ? Double.NaN
                    : com.wormzjl.icheme.science.machine.SpeedControl.requiredSpeed(law, flow, set - suction, density, suction, kappa, com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED, com.wormzjl.icheme.science.machine.SpeedControl.REGULATED_TOP);
        }
    }
    /** One train's engine state. */
    private static final class Run {
        final ShaftNetwork.Train train;
        /**
         * Each driven member's shaft power at its last booking, W, its generator output decided at the last step, W, and its
         * duty sample (M-10: arrays aligned with {@code train.driven()}; a member's slot is its first entry there, a unit that is
         * no driven member keeps nothing and reads 0 or null).
         */
        final double[] power, output;
        final Duty[] duties;
        double available, steamFlow, inlet = Double.NaN, exhaust = Double.NaN, specificWork = Double.NaN, drop = Double.NaN, efficiency = Double.NaN, measured = Double.NaN, target = Double.NaN;
        /** Startup asks for the full passage until a booked steam state supplies the work per kilogram. */
        double admission = FlowControl.Mover.MAXIMUM_VOLUME_FLOW * 1000;
        boolean fresh = true, booked;
        /** Whether the drive had to step down under its set ({@link ShaftTrain#closesIn}), and the network each driven member's machine was last booked on: a topology change makes another. */
        boolean closesIn;
        final long[] lines;
        long stepped = Long.MIN_VALUE;
        String status = "RUNNING";
        double electric, governorPower;
        /** The last step's trip, {@code NO_POWER} included (it is not saved on the unit). */
        ShaftTrain.Trip trip = ShaftTrain.Trip.NONE;
        /** Each generator that stood outside its speed window. */
        final Set<Long> offSpeed = new HashSet<>();

        Run(ShaftNetwork.Train train) {
            this.train = train;
            int n = train.driven().size();
            power = new double[n];
            output = new double[n];
            duties = new Duty[n];
            lines = new long[n];
        }

        /** Unit {@code unit}'s slot: its first entry in {@code train.driven()}, or -1. */
        int slot(long unit) {
            var driven = train.driven();
            for (int i = 0; i < driven.size(); i++) if (driven.get(i).id() == unit) return i;
            return -1;
        }

        double power(long unit) {
            int i = slot(unit);
            return i < 0 ? 0 : power[i];
        }

        void power(long unit, double watts) {
            int i = slot(unit);
            if (i >= 0) power[i] = watts;
        }

        double output(long unit) {
            int i = slot(unit);
            return i < 0 ? 0 : output[i];
        }

        Duty duty(long unit) {
            int i = slot(unit);
            return i < 0 ? null : duties[i];
        }

        /** Member {@code unit}'s machine was booked on network {@code island}; on another than before, its line has changed and what the drive could not do on the old one is forgotten. */
        void line(long unit, long island) {
            int i = slot(unit);
            if (i < 0 || lines[i] == island) return;
            lines[i] = island;
            closesIn = false;
        }

        void duty(long unit, Duty duty) {
            int i = slot(unit);
            if (i >= 0) duties[i] = duty;
        }
    }

    private final WorldTopologyLedger topology;
    private final java.util.function.LongFunction<Long> owner;
    private final IslandCoordinator coordinator;
    private Host host = Host.NONE;
    /** The electric stores (W5): a motor's draw and a generator's output are booked at the train's step. */
    private ElectricStores electric;
    private record PendingEvent(Event event, java.util.function.Consumer<String> completed) {}

    private final ArrayDeque<PendingEvent> events = new ArrayDeque<>();
    private final Map<Long, Run> runs = new TreeMap<>();
    /** Unit identity to its train's key. */
    private final Map<Long, Long> trainOf = new HashMap<>();
    /** A casing's or turbine's fluid device to its unit. */
    private final Map<Long, Long> unitOfDevice = new HashMap<>();
    /** A governor valve's device to its turbine's unit, and back. */
    private final Map<Long, Long> turbineOfValve = new HashMap<>(), valveOfTurbine = new HashMap<>();
    /** The speed share each driven device was last sent, and each governor valve's mass target, kg/s. */
    private final Map<Long, Double> shares = new HashMap<>(), governorTargets = new HashMap<>(), woken = new HashMap<>();
    /** A reciprocating frame's displacement at its design speed, m³/s, from its registration. */
    private final Map<Long, Double> displacements = new HashMap<>();
    /** Each shaft block's drawn size as last set. */
    private final Map<Long, Integer> sizes = new HashMap<>();
    /** Statuses a governor binding left on a turbine ({@code INTERNAL GOVERNOR}: no valve it can work). */
    private final Map<Long, String> bindings = new HashMap<>();
    /** Each Create coupling's last input by its cell (W6b): engine state, rebuilt from the block entity's next report. */
    private final Map<PhysicalFluidTopology.Position, CreateInput> create = new HashMap<>();
    private final Set<Long> createDrivers=new HashSet<>(),createLoads=new HashSet<>();
    /** The stress impact last sent to each coupling unit, su per rpm. */
    private final Map<Long, Double> impacts = new HashMap<>();
    /** Stress units per FE per tick (config {@code create.stressPerFE}). */
    private java.util.function.DoubleSupplier stressPerFE = () -> com.wormzjl.icheme.science.machine.CreateCoupling.STRESS_PER_FE;

    /**
     * @param owner a fluid device's island, or null ({@link PhysicalRegistry#owner})
     */
    public ShaftTrains(WorldTopologyLedger topology, java.util.function.LongFunction<Long> owner, IslandCoordinator coordinator) {
        this.topology = Objects.requireNonNull(topology);
        this.owner = Objects.requireNonNull(owner);
        this.coordinator = Objects.requireNonNull(coordinator);
    }

    /** Installs the electric stores (W5). */
    public void electric(ElectricStores value) {
        electric = Objects.requireNonNull(value);
    }

    /** The electric stores, or null before they are installed. */
    public ElectricStores electric() {
        return electric;
    }

    /** The pumps' health (W10b): books at the islands' commits, closes a failed pump at dispatch. */
    private MachineHealth health;

    /** The fired heaters' burners (batch 2026-11-09-furnace-fuel-power): book at the commits, plan their fuel and limit at dispatch. */
    private FiredHeaters burners;

    /** The flare stacks (batch 2026-11-09-flare-stack): plan their tip limits at dispatch, book what they received. */
    private Flares flares;

    /** Installs the flare stacks. */
    public void flares(Flares value) {
        flares = Objects.requireNonNull(value);
    }

    /** The chimneys (batch 2026-11-10-chimney): book what they released. */
    private Chimneys chimneys;

    /** Installs the chimneys. */
    public void chimneys(Chimneys value) {
        chimneys = Objects.requireNonNull(value);
    }

    /** The pollution releases (batch 2026-11-15-pollution-system, WP4): what each span let into the open air. */
    private Releases releases;

    /** Installs the pollution releases. */
    public void releases(Releases value) {
        releases = Objects.requireNonNull(value);
    }

    /** Installs the fired heaters' burners. */
    public void burners(FiredHeaters value) {
        burners = Objects.requireNonNull(value);
    }

    /** The fuelled prime movers (batch 2026-11-10-prime-movers): their fuel, the power it gives, their coils' gas. */
    private PrimeMovers primeMovers;
    /** A prime mover's steam coil registration, 0 for none. */
    private java.util.function.Function<ShaftUnit, PrimeMovers.Route> routeOf = u -> PrimeMovers.Route.OPEN;
    private boolean routesDirty;
    private final Map<Long, List<Long>> recoveryByIsland = new HashMap<>();

    void exhaustRoutesChanged() { routesDirty = true; }

    void resetRecoveryOwnership() {
        if (primeMovers != null && primeMovers.hasRecoveryRoutes()) routesDirty = true;
    }

    private void refreshExhaustRoutes() {
        if (primeMovers == null) return;
        var previous = new HashSet<>(recoveryByIsland.keySet());
        primeMovers.sync(topology.shafts().values(), routeOf, ShaftTrains::law);
        recoveryByIsland.clear();
        for (long coil : primeMovers.recoveryCoils()) {
            Long island = owner.apply(coil);
            primeMovers.retireRecovery(coil, !topology.active().containsKey(coil), coordinator.now(), coordinator.time());
            if (island != null) recoveryByIsland.computeIfAbsent(island, ignored -> new ArrayList<>()).add(coil);
        }
        previous.addAll(recoveryByIsland.keySet());
        for (long island : previous) coordinator.reconsiderShaftInput(island);
        routesDirty = false;
    }
    /** Each prime mover's fuel target, kg/s, by its fuel void; the targets and coil gas its islands were last woken for. */
    private final Map<Long, Double> fuelTargets = new HashMap<>(), fuelWoken = new HashMap<>();

    /** Installs the prime movers and how a unit finds its steam coil. */
    void primeMovers(PrimeMovers value, java.util.function.Function<ShaftUnit, PrimeMovers.Route> route) {
        primeMovers = Objects.requireNonNull(value);
        routeOf = Objects.requireNonNull(route);
        routesDirty = true;
    }

    /** The prime movers, for their views (reads), or null. */
    double fuelHealth(long id) {
        Double reading = health == null ? null : health.health(id);
        return reading == null ? 1 : reading;
    }

    public PrimeMovers primeMovers() {
        return primeMovers;
    }

    /** A prime mover unit's law: the model of its kind whose net rating it carries, or null. */
    static com.wormzjl.icheme.science.machine.PrimeMover law(ShaftUnit u) {
        var family = u.kind() == ShaftNetwork.Kind.GAS_TURBINE ? com.wormzjl.icheme.science.machine.PrimeMover.Family.GAS_TURBINE : com.wormzjl.icheme.science.machine.PrimeMover.Family.ENGINE;
        var m = com.wormzjl.icheme.science.machine.PrimeMover.ofRating(family, u.ratedPower());
        return m == null ? null : new com.wormzjl.icheme.science.machine.PrimeMover(m);
    }

    /** Installs the pumps' health (W10b). */
    public void health(MachineHealth value) {
        health = Objects.requireNonNull(value);
    }

    /** The walls of constructed equipment (batch 2026-11-16-fouling-corrosion): told of each booked span's result. */
    private Integrity integrity;

    /** Installs the walls (batch 2026-11-16-fouling-corrosion, WP2). */
    public void integrity(Integrity value) {
        integrity = Objects.requireNonNull(value);
    }

    /** The reactions at their sites (batch 2026-11-16-solute-reaction-system, WP4r): told of each booked span's result. */
    private Reactions reactions;

    /** Installs the reactions at their sites (WP4r). */
    public void reactions(Reactions value) {
        reactions = Objects.requireNonNull(value);
    }

    /** Installs the Create stress rate (W6b): stress units one FE per tick trades for. */
    public void stressPerFE(java.util.function.DoubleSupplier value) {
        stressPerFE = Objects.requireNonNull(value);
    }

    /** Watts per stress unit: {@code 20 × J per FE / su per FE} (D7). */
    public double wattsPerStress() {
        double jpf = electric == null ? ElectricStores.Settings.DEFAULT.joulesPerFE() : electric.joulesPerFE();
        return com.wormzjl.icheme.science.machine.CreateCoupling.wattsPerStress(jpf, stressPerFE.getAsDouble());
    }

    /**
     * Queues the removal of every part of {@code kind} (W6b): a world opened without Create lost its couplings' blocks,
     * and a coupling left as a part would stand its train as a second driver (reading A148).
     */
    public void forget(ShaftNetwork.Kind kind) {
        for (var u : topology.shafts().values()) if (u.kind() == kind) queue(new Remove(u.position()));
    }

    /** Installs the world's side, then compiles the saved parts. */
    public void host(Host value) {
        host = Objects.requireNonNull(value);
        compile();
    }

    /** Queues {@code event}; it applies at the next tick drain. */
    public boolean queue(Event event) {
        return queue(event, null);
    }

    public boolean queue(Event event, java.util.function.Consumer<String> completed) {
        Objects.requireNonNull(event);
        if (events.size() >= MAXIMUM_EVENTS) return false;
        events.addLast(new PendingEvent(event, completed));
        return true;
    }

    /** Settings after the edits already admitted for this unit, before any are published. */
    public ShaftUnit.Settings projectedSettings(long unit) {
        var edits = events.descendingIterator();
        while (edits.hasNext()) {
            if (edits.next().event() instanceof Configure edit && edit.unit() == unit) return edit.settings();
        }
        return Objects.requireNonNull(topology.shaft(unit)).settings();
    }

    public boolean hasEvents() {
        return !events.isEmpty();
    }

    /** Applies the queued events, then recompiles and wakes what moved. Called at the tick drain, after the topology's own events. */
    public void apply() {
        if (events.isEmpty()) return;
        boolean recompile = false, resize = false;
        var governors = new ArrayList<Governor>();
        var outcomes = new ArrayList<Runnable>();
        // The parts by cell, kept while the batch applies (a command placing a field of shafts stays linear).
        var index = new HashMap<PhysicalFluidTopology.Position, ShaftUnit>();
        for (var u : topology.shafts().values()) index.put(u.position(), u);
        while (!events.isEmpty()) {
            var pending = events.removeFirst();
            var completed = pending.completed();
            String refusal = null;
            switch (pending.event()) {
                case Put put -> recompile |= put(put, index);
                case Remove remove -> {
                    create.remove(remove.position());
                    var old = index.remove(remove.position());
                    if (old != null) {
                        host.removed(old.id());topology.removeShaft(old.id());
                        recompile = true;
                    }
                }
                case Configure ignored -> {
                    recompile |= configure(pending, outcomes);
                    continue;
                }
                case Reset reset -> {
                    var u = topology.shaft(reset.unit());
                    if (u == null) refusal = "the machine is gone";
                    else if (u.trip() == ShaftTrain.Trip.NONE) refusal = "nothing to reset";
                    else {
                        var cleared = u.withTrip(ShaftTrain.Trip.NONE);
                        topology.shaft(cleared.withState(new ShaftUnit.State(0, Double.NaN, Double.NaN)));
                        fresh(u.id());
                    }
                }
                case Governor governor -> governors.add(governor);
                case Hold hold -> {
                    var u = topology.shaft(hold.unit());
                    if (u == null || u.held() == hold.on()) continue;
                    var next = u.withHeld(hold.on());
                    topology.shaft(next);
                    index.put(next.position(), next);
                    recompile = true;
                }
                case CreateInput input -> {
                    // Create's speed or spare moved (W6b): the coupling's train steps at the next decision point. Its
                    // impact is sent again after it, in case the block entity reloaded since the last one (reading A147).
                    var prior=create.put(input.cell(), input);
                    var u = index.get(input.cell());
                    if (u == null || u.kind() != ShaftNetwork.Kind.CREATE_COUPLING&&u.kind()!=ShaftNetwork.Kind.SHAFT) continue;
                    recompile|=prior==null||prior.connected()!=input.connected();
                    impacts.remove(u.id());
                    fresh(u.id());
                    resize = true;
                }
            }
            if (completed != null) {
                String result = refusal;
                outcomes.add(() -> completed.accept(result));
            }
        }
        if (recompile) compile();
        else if (resize) resize();
        for (var g : governors) bind(g);
        if (!governors.isEmpty()) findGovernors();
        publish();
        outcomes.forEach(Runnable::run);
    }

    /** Resolve the settings before arming any driver. A reset or other event keeps its place between changes. */
    private boolean configure(PendingEvent first, List<Runnable> outcomes) {
        var settings = new LinkedHashMap<Long, ShaftUnit.Settings>();
        var pending = first;
        do {
            var edit = (Configure) pending.event();
            boolean exists = topology.shaft(edit.unit()) != null;
            if (exists) settings.put(edit.unit(), edit.settings());
            var completed = pending.completed();
            if (completed != null) outcomes.add(() -> completed.accept(exists ? null : "the machine is gone"));
            pending = events.peekFirst() != null && events.peekFirst().event() instanceof Configure ? events.removeFirst() : null;
        } while (pending != null);

        boolean recompile = false;
        for (var entry : settings.entrySet()) {
            var u = topology.shaft(entry.getKey());
            var desired = entry.getValue();
            if (u.settings().equals(desired)) continue;
            var next = u.withSettings(desired);
            ran(next, settings(u).running());
            // Starting or resetting arms the driver; only its next power-backed step may turn it.
            if (u.kind().driver() && u.settings().running() != desired.running())
                next = next.withState(new ShaftUnit.State(0, Double.NaN, Double.NaN));
            topology.shaft(next);
            recompile |= u.kind() == ShaftNetwork.Kind.GEARBOX;
            fresh(u.id());
        }
        return recompile;
    }

    private boolean put(Put put, Map<PhysicalFluidTopology.Position, ShaftUnit> index) {
        var old = index.get(put.position());
        long id;
        if (old != null && old.kind() == put.kind()) id = old.id();
        else {
            if (old != null){host.removed(old.id());topology.removeShaft(old.id());}
            id = topology.reserve(1);
        }
        var unit = put.make().apply(id);
        if (unit.id() != id || !unit.position().equals(put.position())) throw new IllegalStateException("A shaft part built at another identity or cell");
        if (old != null && old.kind() == put.kind()) unit = unit.withSettings(old.settings()).withTrip(old.trip()).withState(old.state());
        if (unit.equals(old)) return false;
        topology.shaft(unit);
        index.put(unit.position(), unit);
        return true;
    }

    private ShaftUnit at(PhysicalFluidTopology.Position position) {
        return topology.shaftAt(position);
    }

    /** Marks unit {@code unit}'s train for a step at the next decision point (an edit; a controller's changed order, brief 8). */
    /** The run in force each unit had when its settings or its order last changed (brief 8): a stop is one event whoever orders it. */
    private final Map<Long, Boolean> runInForce = new HashMap<>();

    /**
     * A controller's order on {@code unit} changed (brief 8, FluidWorldAuthority.controlInputsChanged): its train steps fresh, and
     * a run in force that went from running to stopped stops it as a player's stop does ({@link #ran}).
     */
    void ordered(long unit) {
        fresh(unit);
        var u = topology.shaft(unit);
        if (u == null) runInForce.remove(unit);
        else ran(u, runInForce.getOrDefault(unit, u.settings().running()));
    }

    /**
     * Unit {@code u}'s run in force after a change of its settings or its order, {@code before} the one it had: a gas turbine that
     * stops cuts its recovery coil's gas off at this tick and wakes the coil's island (its exhaust ends with its fire).
     */
    private void ran(ShaftUnit u, boolean before) {
        boolean now = settings(u).running();
        runInForce.put(u.id(), now);
        if (!before || now || primeMovers == null || u.kind() != ShaftNetwork.Kind.GAS_TURBINE) return;
        primeMovers.stopRecovery(u.id(), coordinator.now(), coordinator.time());
        long coil = primeMovers.recoveryCoil(u.id());
        Long water = coil == 0 ? null : owner.apply(coil);
        if (water != null) coordinator.reconsiderShaftInput(water);
    }

    void fresh(long unit) {
        var key = trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        if (run != null) run.fresh = true;
    }

    /** Compiles every part into trains; a train with the same key and parts keeps its state. */
    private void compile() {
        var units = topology.shafts();
        var oldLoads=Set.copyOf(createLoads);
        // A held part stands for nothing physical, so its train splits there (W5c C1).
        var parts=new HashMap<Long,ShaftNetwork.Part>();units.values().forEach(u->{if(!u.held())parts.put(u.id(),u.part());});
        // First find physical trains. A real industrial driver owns its train; connected Create endpoints are loads.
        var physical=ShaftNetwork.compile(parts.values());createDrivers.clear();createLoads.clear();
        for(var train:physical) {
            boolean industrial=train.parts().stream().map(units::get).anyMatch(u->u.kind().driver()&&u.kind()!=ShaftNetwork.Kind.CREATE_COUPLING);
            var endpoints=train.parts().stream().map(units::get).filter(u->u.kind()==ShaftNetwork.Kind.CREATE_COUPLING||u.kind()==ShaftNetwork.Kind.SHAFT&&create.containsKey(u.position())&&create.get(u.position()).connected()).sorted(Comparator.comparingLong(ShaftUnit::id)).toList();
            if(industrial)for(var u:endpoints){parts.put(u.id(),parts.get(u.id()).withRole(ShaftNetwork.Role.LOAD,u.designSpeed()));createLoads.add(u.id());}
            else if(endpoints.stream().noneMatch(u->u.kind()==ShaftNetwork.Kind.CREATE_COUPLING)&&!endpoints.isEmpty()) {
                var source=endpoints.getFirst();parts.put(source.id(),parts.get(source.id()).withRole(ShaftNetwork.Role.SOURCE,com.wormzjl.icheme.science.machine.CreateCoupling.DESIGN_SPEED));createDrivers.add(source.id());
            }
        }
        var compiled = ShaftNetwork.compile(parts.values());
        for(long id:oldLoads)if(!createLoads.contains(id)){var u=units.get(id);if(u!=null)host.output(u.position(),0,0);}
        var before = new HashMap<>(runs);
        runs.clear();
        trainOf.clear();
        unitOfDevice.clear();
        displacements.clear();
        for (var train : compiled) {
            var old = before.get(train.key());
            var run = old != null && old.train.equals(train) ? old : new Run(train);
            runs.put(train.key(), run);
            for (long id : train.parts()) trainOf.put(id, train.key());
        }
        for (var u : units.values()) if (u.fluid() != 0) unitOfDevice.put(u.fluid(), u.id());
        refreshExhaustRoutes();
        impacts.keySet().retainAll(units.keySet());
        // A newly registered driver has delivered no power yet. Its set speed is a target, not operating state.
        for (var run : runs.values()) {
            var d = run.train.driver() == 0 ? null : units.get(run.train.driver());
            if (d != null && d.state() == null)
                topology.shaft(d.withState(new ShaftUnit.State(0, Double.NaN, Double.NaN)));
        }
        findGovernors();
        resize();
    }

    /** The governor valves: each turbine's {@code SHAFT_SPEED} valve that its speed sensor works. */
    private void findGovernors() {
        turbineOfValve.clear();
        valveOfTurbine.clear();
        var bySensor = new HashMap<UUID, Long>();
        for (var u : topology.shafts().values())
            if (u.kind() == ShaftNetwork.Kind.STEAM_TURBINE) {
                var sensor = host.speedSensor(u.fluid());
                if (sensor != null) bySensor.put(sensor, u.id());
            }
        if (bySensor.isEmpty()) return;
        for (var r : topology.latest().values())
            if (r.device().control() instanceof FlowControl.ControlValve v && v.source() == FlowControl.ValveSource.SHAFT_SPEED && v.sensor() != null) {
                var turbine = bySensor.get(v.sensor());
                if (turbine != null) {
                    turbineOfValve.put(r.device().id(), turbine);
                    valveOfTurbine.put(turbine, r.device().id());
                }
            }
    }

    /**
     * A speed sensor installed or removed (build plan section 3, reading A25): installed, the nearest control valve upstream
     * of the turbine's inlet, through unbranched pipes in its island, takes source {@code SHAFT_SPEED} and the sensor; a
     * turbine with no such valve, or one whose valve holds its own sensor, keeps its internal admission
     * ({@code INTERNAL GOVERNOR}). Removed, the bound valve returns to source {@code NONE} and keeps its last target.
     */
    private void bind(Governor g) {
        Long unit = unitOfDevice.get(g.turbine());
        // Unbind whatever valve this turbine's old sensor worked.
        Long previous = unit == null ? null : valveOfTurbine.get(unit);
        if (previous != null) {
            var r = topology.latest().get(previous);
            if (r != null && r.device().control() instanceof FlowControl.ControlValve v && v.source() == FlowControl.ValveSource.SHAFT_SPEED
                    && (g.sensor() == null || !g.sensor().equals(v.sensor())))
                host.edit(previous, new FlowControl.ControlValve(FlowControl.ValveSource.NONE, v.targetPressure(), v.massTarget(), v.volumeTarget(), null, Math.addExact(v.revision(), 1)));
        }
        if (unit != null) bindings.remove(unit);
        if (g.sensor() == null || unit == null) return;
        long valve = governorValve(g.turbine());
        var r = valve == 0 ? null : topology.latest().get(valve);
        if (r == null || !(r.device().control() instanceof FlowControl.ControlValve v) || v.sensor() != null && !(v.source() == FlowControl.ValveSource.SHAFT_SPEED && g.sensor().equals(v.sensor()))) {
            bindings.put(unit, "INTERNAL GOVERNOR");
            return;
        }
        if (v.source() == FlowControl.ValveSource.SHAFT_SPEED && g.sensor().equals(v.sensor())) return;
        host.edit(valve, new FlowControl.ControlValve(FlowControl.ValveSource.SHAFT_SPEED, v.targetPressure(), v.massTarget(), v.volumeTarget(), g.sensor(), Math.addExact(v.revision(), 1)));
    }

    /** The nearest valve connection upstream of turbine {@code turbine}'s inlet in its island, through unbranched pipes; 0 for none. */
    private long governorValve(long turbine) {
        Long island = owner.apply(turbine);
        if (island == null) return 0;
        var graph = coordinator.presentation(island).graph();
        return upstreamValve(graph, turbine);
    }

    /** {@link #governorValve} on {@code graph}: the walk, Minecraft-free (tested by ShaftCouplingTest). */
    static long upstreamValve(PassiveNetwork graph, long turbine) {
        int node = -1;
        PassiveNetwork.Pipe from = null;
        for (var p : graph.pipes())
            if (p.control() instanceof FlowControl.Turbine && graph.reservoirs().get(p.first()).id() == turbine) {
                node = p.first();
                from = p;
            }
        if (from == null) return 0;
        for (int step = 0; step < GOVERNOR_WALK; step++) {
            PassiveNetwork.Pipe next = null;
            int count = 0;
            for (var p : graph.pipes())
                if (p != from && (p.first() == node || p.second() == node)) {
                    next = p;
                    count++;
                }
            if (count != 1) return 0;
            if (next.control() instanceof FlowControl.ControlValve) return graph.reservoirs().get(next.first()).id();
            node = next.first() == node ? next.second() : next.first();
            from = next;
        }
        return 0;
    }

    /**
     * Sets each shaft block's drawn size from its train's rated torque there (reading A35): the driver's rating at the shaft's
     * speed. A creative motor has no rating of its own (its power limit is a test setting), so its train, its own shaft stub
     * included, draws the torque of the machines it drives at their drawn sizes ({@link #usersTorque}); a creative motor that
     * drives none draws the default size.
     */
    private void resize() {
        var units = topology.shafts();
        sizes.keySet().retainAll(units.keySet());
        var drawn = new HashSet<Long>();
        for (var run : runs.values()) {
            var d = run.train.driver() == 0 ? null : units.get(run.train.driver());
            double rated = d == null ? 0 : driver(d).limit(), rpm = d == null ? 0 : d.designSpeed();
            boolean creative = d != null && d.kind() == ShaftNetwork.Kind.CREATIVE_MOTOR;
            if (creative || d != null && (d.kind() == ShaftNetwork.Kind.CREATE_COUPLING||createDrivers.contains(d.id()))) rpm = driver(d).setSpeed();
            double users = creative ? usersTorque(run.train, units) : 0;
            for (var e : run.train.shafts().entrySet()) {
                double speed = rpm * e.getValue();
                int pixels = d == null || speed <= 0 || creative && !(users > 0) ? com.wormzjl.icheme.science.equipment.ProcessUnit.SHAFT_DEFAULT_SIZE
                        : creative ? com.wormzjl.icheme.science.equipment.ProcessUnit.shaftPixels(users / e.getValue())
                        : com.wormzjl.icheme.science.equipment.ProcessUnit.shaftPixels(com.wormzjl.icheme.science.equipment.ProcessUnit.torque(rated / 1000, speed));
                var u = units.get(e.getKey());
                if (u != null && !Objects.equals(sizes.put(u.id(), pixels), pixels)) host.resize(u.position(), pixels);
            }
            if (creative) {
                int pixels = users > 0 ? com.wormzjl.icheme.science.equipment.ProcessUnit.shaftPixels(users) : com.wormzjl.icheme.science.equipment.ProcessUnit.SHAFT_DEFAULT_SIZE;
                drawn.add(d.id());
                if (!Objects.equals(sizes.put(d.id(), pixels), pixels)) host.resize(d.position(), pixels);
            }
        }
        // A creative motor that drives no train (alone, or beside a second driver) draws the default stub.
        for (var u : units.values()) {
            if (u.kind() != ShaftNetwork.Kind.CREATIVE_MOTOR || drawn.contains(u.id())) continue;
            int pixels = com.wormzjl.icheme.science.equipment.ProcessUnit.SHAFT_DEFAULT_SIZE;
            if (!Objects.equals(sizes.put(u.id(), pixels), pixels)) host.resize(u.position(), pixels);
        }
    }

    /**
     * The torque at the driver, N·m, of the machines {@code train} drives, each at its drawn shaft size: a member's drawn
     * torque {@code T_m} ({@link com.wormzjl.icheme.science.equipment.ProcessUnit#drawnTorque}) over its speed share
     * {@code r_m}, {@code Σ T_m r_m}; a shaft at share {@code s} carries {@code Σ T_m r_m / s}. With one machine on a
     * direct line every shaft draws that machine's own size. 0 where no member has a drawn size.
     */
    private double usersTorque(ShaftNetwork.Train train, Map<Long, ShaftUnit> units) {
        double torque = 0;
        for (var m : train.driven()) {
            var u = units.get(m.id());
            int pixels = u == null ? 0 : host.drawnPixels(u);
            if (pixels > 0 && m.ratio() > 0) torque += com.wormzjl.icheme.science.equipment.ProcessUnit.drawnTorque(pixels) * m.ratio();
        }
        return torque;
    }

    /** Process time against online time: the coordinator's ({@link IslandCoordinator#time}). */
    public com.wormzjl.icheme.science.fluid.SimulationTime time() {
        return coordinator.time();
    }

    // ---------------- the coordinator's hook ----------------

    @Override
    public Map<Long, ShaftPlan> plans(long island, PassiveNetwork graph) {
        return plans(island, graph, coordinator.committedTick(island));
    }

    @Override
    public Map<Long, ShaftPlan> plans(long island, PassiveNetwork graph, long start) {
        // One map, filled in a fixed order: a later source overwrites an earlier one's plan for the same device (M-08), as
        // the separate maps merged in this order did: fans, burners, prime movers, flares, shares and governors, health.
        var out = new HashMap<Long, ShaftPlan>();
        // The fan units' power (W5): a fan limit for every air cooler and induced tower with a store.
        if (electric != null) electric.plans(graph, out);
        // The burners' fuel valves and radiant coils' limits.
        if (burners != null) burners.plans(graph, out);
        // The prime movers' fuel valves and steam coils' gas.
        if (primeMovers != null) primeMovers.plans(graph, fuelTargets, out, start, fuel -> health != null && health.failed(fuel));
        // The flares' tip limits.
        if (flares != null) flares.plans(island, graph, coordinator.model(island), out);
        if (!shares.isEmpty() || !governorTargets.isEmpty()) for (var pipe : graph.pipes()) {
            long id = graph.reservoirs().get(pipe.first()).id();
            ShaftPlan plan = null;
            Double share = shares.get(id);
            if (share != null) plan = switch (pipe.control()) {
                case FlowControl.Machine m -> new ShaftPlan(ShaftPlan.Kind.SPEED, share);
                case FlowControl.Compressor c -> {
                    double power = share > 0 ? motorPower(id) : 0;
                    offered.put(id, power);
                    yield new ShaftPlan(ShaftPlan.Kind.DISPLACEMENT, displacement(id, c) * share, power);
                }
                default -> null;
            };
            Double target = governorTargets.get(id);
            if (target != null && (pipe.control() instanceof FlowControl.Turbine
                    || pipe.control() instanceof FlowControl.ControlValve v && v.source() == FlowControl.ValveSource.SHAFT_SPEED))
                plan = new ShaftPlan(ShaftPlan.Kind.GOVERNOR, target);
            if (plan != null) out.put(id, plan);
        }
        failures(out, graph);
        return out.isEmpty() ? Map.of() : out;
    }

    /** The health's plans of one dispatch, merged into its map by {@link #failures} (engine state, cleared at each use). */
    private final Map<Long, ShaftPlan> failed = new HashMap<>();

    /**
     * {@code out} with each failed pump of {@code graph} closed (W10b): its {@code FAILED} plan stands in for its speed.
     * A health {@code FAILED 1} (switch a repaired pump back on) never replaces a {@code FAILED 0} already planned: an
     * unpowered in-line pump's store close wins (M-04). A health close {@code FAILED 0} replaces anything.
     */
    private void failures(Map<Long, ShaftPlan> out, PassiveNetwork graph) {
        if (health == null) return;
        failed.clear();
        health.plans(graph, failed);
        for (var e : failed.entrySet()) {
            var planned = out.get(e.getKey());
            if (e.getValue().kind() == ShaftPlan.Kind.FAILED && e.getValue().value() > 0
                    && planned != null && planned.kind() == ShaftPlan.Kind.FAILED && planned.value() == 0) continue;
            out.put(e.getKey(), e.getValue());
        }
        failed.clear();
    }

    /** A frame's displacement at its design speed: its registered control's flow (a dispatch's graph carries the planned one). */
    private double displacement(long device, FlowControl.Compressor dispatched) {
        return displacements.computeIfAbsent(device, d -> {
            var r = topology.latest().get(d);
            return r != null && r.device().control() instanceof FlowControl.Compressor c ? c.requestedVolumeFlow() : dispatched.requestedVolumeFlow();
        });
    }

    /** The power each frame's last dispatch gave its law, W ({@link #motorPower}). */
    private final Map<Long, Double> offered = new HashMap<>();

    /**
     * The shaft power, W, the motor of frame {@code device} can give it at its present speed; 0 with another driver. A motor's current limit is a
     * torque, and a piston's torque does not fall as it slows: there the frame stalls ({@link FlowControl.Compressor}). Every other limit, a gearbox's
     * rating too, is a power, and the train slows until its load fits ({@link ShaftTrain#step}).
     *
     * <p>A frame has what the train's other loads leave, at least an even share. By its share of the load alone a frame that stood
     * shut had half a motor beside an idle one, and never opened on a header that asked for more.
     */
    private double motorPower(long device) {
        Long unit = unitOfDevice.get(device), key = unit == null ? null : trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        var d = run == null ? null : topology.shaft(run.train.driver());
        if (d == null || d.state() == null) return 0;
        var driver = driver(d);
        if (driver.drive() != ShaftTrain.Drive.VARIABLE_MOTOR) return 0;
        double limit = com.wormzjl.icheme.science.machine.Motor.availablePower(driver.limit(), driver.designSpeed(), d.state().speed());
        double others = 0, efficiency = 1;
        for (var m : run.train.driven()) {
            if (m.id() == unit) efficiency = m.efficiency();
            else others += run.power(m.id()) / m.efficiency();
        }
        return efficiency * Math.max(limit / run.train.driven().size(), limit - others);
    }

    /** Whether the frame of casing {@code unit} stalled in its last slice on less than its motor can give it now: its island, at rest on that slice, solves again. */
    private boolean freed(Run run, long unit) {
        var duty = run.duty(unit);
        if (duty == null || !duty.stalled) return false;
        long device = Objects.requireNonNull(topology.shaft(unit)).fluid();
        Double was = offered.get(device);
        return was != null && motorPower(device) > was * (1 + ShaftTrain.SPEED_DEADBAND);
    }

    @Override
    public boolean transientInput(long island) { return recoveryByIsland.containsKey(island); }

    @Override
    public long inputThrough(long island, long tick) {
        var coils = recoveryByIsland.get(island);
        if (coils == null) return Long.MAX_VALUE;
        long limit = Long.MAX_VALUE;
        for (long coil : coils) limit = Math.min(limit, primeMovers.nextGasChange(coil, tick));
        return limit;
    }

    @Override
    public boolean currentInput(long island, PassiveNetwork graph, long tick) {
        var coils = recoveryByIsland.get(island);
        if (coils == null) return true;
        for (var pipe : graph.pipes()) if (pipe.heat() instanceof com.wormzjl.icheme.science.fluid.network.ExhaustCoil gas) {
            long coil = graph.reservoirs().get(pipe.first()).id();
            if (coils.contains(coil) && !gas.equals(primeMovers.recoveryGas(coil,tick))) return false;
        }
        return true;
    }

    @Override
    public boolean sourceReady(long island, long tick) {
        var coils = recoveryByIsland.get(island);
        if (coils == null) return true;
        for (long coil : coils) {
            long source = primeMovers.recoveryFuel(coil);
            Long fuel = source == 0 ? null : owner.apply(source);
            if (fuel != null && fuel != island && !coordinator.reached(fuel, tick)) return false;
        }
        return true;
    }

    @Override
    public void prepare(long island, long tick) {
        var coils = recoveryByIsland.get(island);
        if (coils == null) return;
        for (long coil : coils) {
            long source = primeMovers.recoveryFuel(coil);
            Long fuel = source == 0 ? null : owner.apply(source);
            if (fuel != null && fuel != island) coordinator.through(fuel, tick);
        }
    }

    void settleRecoveryForSave(boolean closing) {
        if (primeMovers != null) primeMovers.settleRecoveryForSave(closing ? coil -> -1 : this::waterAdmitted, coordinator.time());
        for (long island : recoveryByIsland.keySet()) coordinator.reconsiderShaftInput(island);
    }

    private long waterAdmitted(long coil) {
        Long island = owner.apply(coil);
        return island == null ? -1 : coordinator.admittedThrough(island);
    }

    private double deliveredLoad(long unit) {
        Long key = trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        var driver = topology.shaft(unit);
        if (run == null || driver == null || driver.state() == null || driver.state().speed() <= 0) return 0;
        double load = 0;
        for (var member : run.train.driven()) {
            var part = topology.shaft(member.id());
            var input = part == null || !createLoads.contains(member.id()) ? null : create.get(part.position());
            load += (input == null ? run.power(member.id()) : input.actualPower()) / member.efficiency();
        }
        return load;
    }

    @Override
    public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {
        if (result.advancedSeconds() <= 0) return;
        // The fans' draw over the span (W5, reading A59).
        if (electric != null) electric.booked(island, start, end, result);
        // The burners' demand, fired heat and fans' draw.
        if (burners != null) burners.booked(island, start, end, result);
        // The prime movers' fired fuel: their trains step on it.
        if (primeMovers != null) for (long unit : primeMovers.booked(start, end, result, coordinator.time(), coordinator.model(island),
                this::deliveredLoad, this::waterAdmitted, health)) {
            long coil = primeMovers.recoveryCoil(unit);
            Long water = coil > 0 ? owner.apply(coil) : null;
            if (water != null) coordinator.reconsiderShaftInput(water);
            Long key = trainOf.get(unit);
            var run = key == null ? null : runs.get(key);
            if (run != null) {
                run.fresh = true;
                run.booked = true;
            }
        }
        // The flares' flow, heat and status.
        if (flares != null) flares.booked(island, start, end, result, coordinator.model(island));
        // The chimneys' release and status.
        if (chimneys != null) {
            chimneys.sync();
            chimneys.booked(start, end, result);
        }
        // What the span let into the open air, after the flares' flame states (it never throws: a fault is logged there).
        if (releases != null) releases.booked(island, start, end, result);
        // The pumps' wear over the span (W10b).
        if (health != null) health.booked(island, start, end, result);
        // The walls keep the island's last result for their next cadence (batch 2026-11-16-fouling-corrosion), and the salt the
        // span booked at heat sides' pipes reaches their walls now (WP4d-3).
        if (integrity != null) integrity.booked(island, start, end, result);
        // The reactions keep it too, for their coefficients at the same cadence (WP4r).
        if (reactions != null) reactions.booked(island, start, end, result);
        if (unitOfDevice.isEmpty()) return;
        var solved = result.graph();
        var flows = result.endpointFlows();
        var heads = result.endpointHeads();
        var average = result.averageMassFlows();
        // The driver pays the shaft power the solve's own function gives (code base review M-01, owner decisions A2 and B1): the
        // slice's average flow, the booked head, the suction's heat capacity ratio and wet share as the solve reads them.
        var model = coordinator.model(island);
        for (int e = 0; e < solved.pipes().size(); e++) {
            var pipe = solved.pipes().get(e);
            var node = solved.reservoirs().get(pipe.first());
            Long unit = unitOfDevice.get(node.id());
            if (unit == null) continue;
            Long key = trainOf.get(unit);
            var run = key == null ? null : runs.get(key);
            if (run == null) continue;
            run.line(unit, island);
            var suction = node.state();
            double density = suction.volume() > 0 ? suction.mass() / suction.volume() : 0;
            switch (pipe.control()) {
                case FlowControl.Machine m -> {
                    double q = density > 0 ? Math.max(0, flows[e]) / density : 0;
                    double kappa = com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.suctionKappa(model, m, suction);
                    double wet = com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.wetShare(model, solved, e, result.advancedSeconds());
                    run.power(unit, com.wormzjl.icheme.science.fluid.network.InlineMovers.shaftPower(m, average[e], heads[e], density, suction.pressure(), kappa, wet));
                    var duty=Duty.machine(q,solved.reservoirs().get(pipe.second()).state().pressure(),m.setFlow(),m.setPressure(),m.law(),heads[e],density,suction.pressure(),kappa,
                            m.speed(),m.setFlow()>0&&q<=m.setFlow()?seriesValveDrop(result,e):Double.NaN);
                    duty.own=ownDischarge(result,pipe.id());
                    run.duty(unit,duty);
                }
                case FlowControl.Compressor c -> {
                    double kappa=com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.suctionKappa(model,c,suction);
                    run.power(unit,com.wormzjl.icheme.science.fluid.network.InlineMovers.shaftPower(c,average[e],heads[e],density,suction.pressure(),kappa,1));
                    var registration=topology.latest().get(node.id());
                    if(density>0&&registration!=null&&registration.device().control() instanceof FlowControl.Compressor design&&design.requestedVolumeFlow()>0){
                        double q=Math.max(0,flows[e])/density,pressure=solved.reservoirs().get(pipe.second()).state().pressure();
                        var law=new com.wormzjl.icheme.science.machine.PositiveDisplacement(design.requestedVolumeFlow(),design.riseLimit(density,suction.pressure(),density,kappa));
                        var duty=Duty.frame(q,pressure,design.setFlow(),design.setPressure(),law,heads[e],suction.pressure());
                        duty.own=ownDischarge(result,pipe.id());
                        duty.stalled=c.stalls(pressure-suction.pressure(),suction.pressure(),kappa);
                        run.duty(unit,duty);
                    }
                }
                case FlowControl.Turbine t -> {
                    double work = 0;
                    for (var b : result.boundaries())
                        if (b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SHAFT && b.nodeId() == pipe.id()) work += b.totalEnergyJoule();
                    run.available = Math.max(0, -work / result.advancedSeconds());
                    run.steamFlow = Math.max(0, average[e]);
                    run.inlet = suction.pressure();
                    run.exhaust = solved.reservoirs().get(pipe.second()).state().pressure();
                    run.specificWork = run.steamFlow > 0 ? run.available / run.steamFlow : Double.NaN;
                    run.efficiency = t.design().efficiency();
                    run.drop = density > 0 ? SteamTurbine.isentropicDrop(suction.pressure(), density, solved.reservoirs().get(pipe.second()).state().pressure(), STEAM_K) : Double.NaN;
                }
                default -> {
                    continue;
                }
            }
            run.fresh = true;
            run.booked = true;
        }
    }

    /**
     * A held casing's shaft power, booked by the running column that holds it (W5 of batch 2026-11-10-column-failure-modes):
     * {@code shaftPower} W stands for its island's booking, and its train steps at once (once a tick at most), its motor
     * drawing from its own store as at any step. True when the train's driver turns with nothing tripped ({@code NO POWER}
     * included); false with no train, a faulted one, or a driver that stands.
     */
    public boolean held(long device, double shaftPower, double volumeFlow) {
        Long unit = unitOfDevice.get(device);
        Long key = unit == null ? null : trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        if (run == null) return false;
        run.power(unit, Math.max(0, shaftPower));
        var registration = topology.active().get(device);
        if (registration != null && registration.device().control() instanceof FlowControl.Machine machine
                && machine.law() instanceof CentrifugalPump pump) {
            run.duty(unit, Duty.columnPump(pump, volumeFlow, share(device)));
        } else {
            run.duty(unit, null);
        }
        run.booked = true;
        long now = coordinator.now();
        if (run.stepped != now) {
            run.fresh = false;
            run.stepped = now;
            if (step(run)) publish(List.of(run));
        }
        if (run.train.fault() != ShaftNetwork.Fault.NONE) return false;
        var d = topology.shaft(run.train.driver());
        return d != null && d.state() != null && d.state().speed() > 0 && run.trip == ShaftTrain.Trip.NONE;
    }

    /** {@link #seriesValveDrop} of a shut flow valve: it takes the whole rise at any speed. */
    static final double SHUT = Double.POSITIVE_INFINITY;
    /** The status clause of a drive idling on a shut flow valve in its pump's series, after its own word ({@code RUNNING / VALVE SHUT}),
     * in the form of {@code NO DATA LINK / LAST SPEED}: the engine's words, which the machine page shows as they are. */
    public static final String VALVE_SHUT = " / VALVE SHUT";

    /**
     * The flow valve (mass or volume flow, any sensor; an automated shutoff valve too) in the booked slice that carries one flow
     * with connection {@code mover} by the junction balances ({@link com.wormzjl.icheme.science.fluid.network.ControlConstraints#inSeries}):
     * where one regulated, its drop, Pa, the valve's own read at the slice's end ({@code PipeObservation.valveDrop}, its node side
     * against its line side); where one stood shut, {@link #SHUT}: closed on its own target of no flow (a player's 0, a shutoff
     * valve shut), not a valve closed by a reverse drive, which a faster pump opens; NaN for none.
     */
    static double seriesValveDrop(PassiveIntervalSolver.Result result, int mover) {
        var graph = result.graph();
        for (int v = 0; v < graph.pipes().size(); v++) {
            if (!(graph.pipes().get(v).control() instanceof FlowControl.ControlValve valve) || valve.pressureControl() || valve.bare()) continue;
            var mode = result.endpointModes().get(v);
            boolean closed = mode == FlowControl.Mode.CLOSED && valve.targetMassFlow(1) == 0;
            if (mode != FlowControl.Mode.VALVE_REGULATING && !closed
                    || !com.wormzjl.icheme.science.fluid.network.ControlConstraints.inSeries(graph, mover, v)) continue;
            // A shut valve passes no flow, so no other valve in the series regulates.
            if (closed) return SHUT;
            long id = graph.pipes().get(v).id();
            for (var o : result.observations()) if (o.pipe() == id && Double.isFinite(o.valveDrop())) return o.valveDrop();
        }
        return Double.NaN;
    }

    @Override
    public void decide() {
        if (routesDirty) {
            refreshExhaustRoutes();
            for (var u : topology.shafts().values()) if (u.kind() == ShaftNetwork.Kind.GAS_TURBINE) fresh(u.id());
        }
        long now = coordinator.now();
        List<Run> moved = null;
        for (var run : runs.values()) {
            if (!run.fresh || run.stepped == now) continue;
            run.fresh = false;
            run.stepped = now;
            if (step(run)) {
                if (moved == null) moved = new ArrayList<>();
                moved.add(run);
            }
        }
        if (moved != null) publish(moved);
    }

    /**
     * The trim (owner D4): a flow valve in the pump's series holds the flow (or, shut, passes none), so the drive lowers its speed
     * share from {@code current} towards {@code trim} ({@link Duty#trimSpeed}) at most one step per decision, never up, a move
     * inside the deadband held; the decision's request is that share, without the flow secant (its measure stays the flow, for
     * when the valve opens).
     */
    private static double trimmed(double trim, double current) {
        double next=Math.max(trim,current-com.wormzjl.icheme.science.machine.SpeedControl.LARGEST_STEP);
        return next>=current||current-next<=ShaftTrain.SPEED_DEADBAND?current:next;
    }

    /** One driver step; true when the train's speed or trip changed. */
    private boolean step(Run run) {
        var train = run.train;
        if (train.fault() != ShaftNetwork.Fault.NONE) {
            run.status = train.fault().name().replace('_', ' ');
            // A coupling on a standing train draws nothing from its Create network (W6b).
            for (long id : train.parts()) {
                var u = topology.shaft(id);
                if (u != null){if(u.kind()==ShaftNetwork.Kind.CREATE_COUPLING||create.containsKey(u.position()))host.output(u.position(),0,0);if(u.kind() == ShaftNetwork.Kind.CREATE_COUPLING) impact(u, 0);}
            }
            return false;
        }
        var d = topology.shaft(train.driver());
        if (d == null) return false;
        long now = coordinator.now();
        var state = d.state() == null ? new ShaftUnit.State(0, Double.NaN, Double.NaN) : d.state();
        // A generator (W5) books its output since its last step and takes the load its store has room for.
        generators(run, state.speed(), now);
        for(var m:train.driven())if(createLoads.contains(m.id())){var u=topology.shaft(m.id());var input=u==null?null:create.get(u.position());run.power(m.id(),input==null?0:input.demand());}
        // A prime mover's supply is the net shaft power its last fired fuel gave; fuel arriving holds an unloaded set at speed.
        boolean prime = d.kind().primeMover() && primeMovers != null;
        boolean damagedInlet = prime && health != null && health.failed(d.fluid());
        if (prime) run.available = damagedInlet ? 0 : primeMovers.available(d.id());
        // A prime mover on a duty (owner 2026-12-12): its generators take at most what the duty and its fuel leave, so it
        // holds its speed; the power the duty asks drives its governor (below).
        double requested = prime ? dutyShare(run, d) : 0;
        double demand = 0;
        for (var m : train.driven()) demand += run.power(m.id()) / m.efficiency();
        Long valve = valveOfTurbine.get(d.id());
        boolean turbine = d.kind() == ShaftNetwork.Kind.STEAM_TURBINE;
        double sent = turbine ? run.admission : valve == null ? 0 : governorTargets.getOrDefault(valve, 0.0);
        boolean steamShort = (turbine || valve != null) && sent > 0 && run.steamFlow < .99 * sent;
        boolean idleSupply = turbine && run.admission == 0 && run.drop > 0;
        String automatic=null;double requestedRpm=Double.NaN;boolean trimmed=false,shut=false;
        // A motor, a creative motor and a steam turbine regulate the driven machine their data cables reach (part C of
        // PUMP_SPEED_SHUT_VALVE_REVIEW.md; the turbine by the owner's decision of 2026-12-21: a control link is physical,
        // nothing is read through the shaft): one path, the trim included. Each step measures afresh; with a word (no
        // casing, no target) nothing is measured and the drive holds its last speed.
        // A controller's order (brief 8): the settings in force, and a speed or duty target in place of the unit's own.
        var own=settings(d);var order=host.order(d.id());
        if(d.kind().regulatesOverDataLink()&&own.mode()!=ShaftTrain.Mode.SPEED) {
            var regulated=regulated(d,train);var casing=regulated.casing();
            automatic=regulated.word();
            run.measured = Double.NaN;
            run.target = Double.NaN;
            if (automatic == null && own.mode() == ShaftTrain.Mode.REGULATE_HEAD) {
                var registration = topology.active().get(casing.fluid());
                var sample = run.duty(casing.id());
                if (registration != null && registration.device().control() instanceof FlowControl.Machine machine
                        && machine.law() instanceof CentrifugalPump pump) {
                    run.target = pump.ratedHead();
                    // The head read back: a booked slice's rise over its density, or for a held column casing a value
                    // reconstructed from the same curve (Duty.columnPump), not measured; it meets the target once the speed does.
                    // Until the first booking, start on the shutoff curve so the pump can make its first duty sample.
                    double flow = sample == null ? 0 : sample.flow();
                    if (sample != null) run.measured = sample.pumpHead(pump);
                    var member = train.driven().stream().filter(part -> part.id() == casing.id()).findFirst().orElseThrow();
                    requestedRpm = SpeedControl.requiredHeadSpeed(pump, flow, run.target) * casing.designSpeed() / member.ratio();
                } else {
                    automatic = "NO DUTY TARGET";
                }
            } else if(automatic==null) {
                var sample=run.duty(casing.id());boolean flow=own.mode()==ShaftTrain.Mode.REGULATE_FLOW;
                run.measured=sample==null?Double.NaN:flow?sample.flow():sample.pressure();
                boolean ordered=order!=null&&order.mode()!=null;
                run.target=sample==null?Double.NaN:ordered?order.target():flow?sample.setFlow():sample.setPressure();
                // An order for no duty (brief 8): the lowest speed, stepped down as the shut valve's trim steps it.
                if(sample!=null&&ordered&&!(run.target>0)){var member=train.driven().stream().filter(m->m.id()==casing.id()).findFirst().orElseThrow();
                    requestedRpm=trimmed(com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED,state.speed()*member.ratio()/casing.designSpeed())*casing.designSpeed()/member.ratio();trimmed=true;}
                else if(!(run.target>0))automatic="NO DUTY TARGET";
                else if(sample!=null){var member=train.driven().stream().filter(m->m.id()==casing.id()).findFirst().orElseThrow();
                    double rated=casing.designSpeed()/member.ratio(),share=flow?sample.flowSpeed(run.target):sample.pressureSpeed(run.target);
                    // A frame's pressure is its line's answer to its flow: the secant on what the last slices measured finds the speed, at most the rated one.
                    if(!flow&&sample.frame!=null)share=SpeedControl.regulate(run.target,state.speed()>0?state.speed()/rated:1,run.measured,state.previousSpeed()/rated,state.previousMeasured(),2,
                            com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED,SpeedControl.REGULATED_TOP);
                    double trim=flow?sample.trimSpeed():Double.NaN;shut=flow&&sample.valveShut();
                    if(Double.isFinite(trim)) {share=trimmed(trim,state.speed()*member.ratio()/casing.designSpeed());trimmed=true;}
                    requestedRpm=share*casing.designSpeed()/member.ratio();}
            }
            // A word holds the last speed: the drive is stepped at it, so a turbine's governor keeps asking the steam that
            // speed needs (below); a drive at rest stays at rest.
            if (automatic != null && state.speed() > 0) requestedRpm = state.speed();
        }
        var measure = prime ? new ShaftTrain.Measure(demand, run.available, false, Double.NaN, Double.NaN, state.previousSpeed(), state.previousMeasured(), !damagedInlet && primeMovers.firing(d.id()))
                : new ShaftTrain.Measure(demand, run.available, steamShort, trimmed ? Double.NaN : run.measured, run.target, state.previousSpeed(), state.previousMeasured(), run.available > 0 || idleSupply);
        // N7: the train's gearboxes limit the driver's power to their ratings (a gearbox rated 0, from an older save, limits nothing).
        double gear = ShaftNetwork.gearLimit(train, id -> {var u = topology.shaft(id); return u == null ? 0 : u.ratedPower();}, run::power);
        measure = measure.withGearLimit(gear).withConstantTorque(!run.closesIn && constantTorque(run, train));
        // A motor needs its live feed and buffered energy: its draw is booked at this step, from its last booking to now, at the
        // power this step decided (reading A59); one that runs short stops here (NO POWER) and restarts on the cadence.
        boolean motor = d.kind() == ShaftNetwork.Kind.MOTOR && electric != null;
        var driver = driver(d, !motor || electric.powered(d.id()));
        if(order!=null&&order.mode()==ShaftTrain.Mode.SPEED)requestedRpm=order.target();
        // The top: a motor's MAXIMUM_RPM, a turbine's and a prime mover's design speed, a creative motor's set speed (its
        // train's design speed with none set).
        if(Double.isFinite(requestedRpm))driver=driver.atSpeed(Math.clamp(requestedRpm,driver.designSpeed()*com.wormzjl.icheme.science.machine.Motor.LOWEST_SPEED,
                driver.drive()==ShaftTrain.Drive.VARIABLE_MOTOR?com.wormzjl.icheme.science.machine.Motor.MAXIMUM_RPM
                        :driver.drive()==ShaftTrain.Drive.TURBINE||driver.drive()==ShaftTrain.Drive.FUEL?driver.designSpeed():driver.setSpeed()));
        var step = ShaftTrain.step(driver, state.speed(), measure);
        if(automatic!=null&&driver.running()&&driver.powered()&&step.trip()==ShaftTrain.Trip.NONE)
            step=new ShaftTrain.Step(Math.min(state.speed(),step.speed()),ShaftTrain.Trip.NONE,automatic+" / LAST SPEED",
                    state.speed()>0?step.governorPower():0,state.speed()>0?step.electricPower():0);
        // A duty whose load waits for fuel (dutyShare): the governor asks the fuel for the whole request, up to the gearboxes'
        // limit, while the generators take only what the fuel already gave; the set says LOW FUEL until the fuel arrives.
        double asked = Math.min(requested, gear);
        if (asked > step.governorPower() * (1 + 1e-9) && step.speed() > 0 && step.trip() == ShaftTrain.Trip.NONE)
            step = new ShaftTrain.Step(step.speed(), step.trip(), "LOW FUEL", asked, step.electricPower());
        if(motor) {
            double actualDemand=0;for(var member:train.driven()) {
                var unit=topology.shaft(member.id());var input=unit==null?null:create.get(unit.position());
                actualDemand+=(createLoads.contains(member.id())?(input==null?0:input.actualPower()):run.power(member.id()))/member.efficiency();
            }
            step=new ShaftTrain.Step(step.speed(),step.trip(),step.status(),step.governorPower(),step.speed()>0?com.wormzjl.icheme.science.machine.Motor.electricPower(actualDemand,d.ratedPower(),d.poles(),true):0);
        }
        if (motor && electric.draw(d.id(), step.electricPower(), now)) step = ShaftTrain.step(driver(d, false), state.speed(), measure);
        run.closesIn = ShaftTrain.closesIn(run.closesIn, state.speed(), step, driver.setSpeed());
        // Publish only finite mechanical capacity left after the internal machines. External demand is booked once above.
        double internal=0;for(var m:train.driven())if(!createLoads.contains(m.id()))internal+=run.power(m.id())/m.efficiency();
        double capacity=driver.drive()==ShaftTrain.Drive.TURBINE?Math.min(driver.limit(),run.available):driver.limit();
        if(driver.drive()==ShaftTrain.Drive.VARIABLE_MOTOR)capacity=com.wormzjl.icheme.science.machine.Motor.availablePower(capacity,driver.designSpeed(),step.speed());
        capacity=Math.min(capacity,gear);
        for(var m:train.driven())if(createLoads.contains(m.id())){var u=topology.shaft(m.id());if(u!=null)host.output(u.position(),step.speed()*m.ratio(),step.speed()>0?Math.max(0,capacity-internal)*m.efficiency()/Math.max(1,train.driven().stream().filter(part->createLoads.contains(part.id())).count()):0);}
        run.trip = step.trip();
        run.status = step.status();
        // The solve held a frame at the rise its motor can lift: the drive stands at its limit, though its speed is the one asked.
        if (run.status.equals("RUNNING")) for (var m : train.driven()) {
            var duty = run.duty(m.id());
            if (duty != null && duty.stalled) run.status = "CURRENT LIMITED";
        }
        // A drive idling on a shut flow valve in its pump's series says so (the trim's lowest speed, not a fault).
        if (shut && step.trip() == ShaftTrain.Trip.NONE && driver.running() && step.speed() > 0) run.status = run.status + VALVE_SHUT;
        if (d.kind() == ShaftNetwork.Kind.STEAM_TURBINE && bindings.containsKey(d.id()) && step.trip() == ShaftTrain.Trip.NONE) run.status = run.status + " / " + bindings.get(d.id());
        run.electric = step.electricPower();
        run.governorPower = step.governorPower();
        // A coupling draws the stress of the power its train takes, at most what its network spares (W6b, D40).
        if (driver.drive() == ShaftTrain.Drive.CREATE)
            impact(d, step.speed() > 0 ? com.wormzjl.icheme.science.machine.CreateCoupling.impact(demand, driver.limit(), driver.setSpeed(), wattsPerStress()) : 0);
        if (turbine || valve != null) {
            double w = run.specificWork > 0 ? run.specificWork : run.efficiency > 0 && run.drop > 0 ? run.efficiency * run.drop : Double.NaN;
            double target = !driver.running() || step.trip() != ShaftTrain.Trip.NONE ? 0
                    : w > 0 ? step.governorPower() / w : FlowControl.Mover.MAXIMUM_VOLUME_FLOW * 1000;
            target = Math.min(target, FlowControl.Mover.MAXIMUM_VOLUME_FLOW * 1000);
            if (turbine) run.admission = target;
            if (valve != null) governorTargets.put(valve, target);
        }
        if (prime) {
            // The governor's feed-forward sets the fuel (owner P11: a lost load cuts it in this step); short, the cause's word.
            fuelTargets.put(d.fluid(), primeMovers.target(d.id(), step.governorPower(),
                    driver.running() && step.trip() == ShaftTrain.Trip.NONE && !damagedInlet));
            if (step.status().equals("LOW FUEL") || driver.running() && !primeMovers.open(d.id()))
                run.status = primeMovers.shortWord(d.id());
        }
        // Only a protection trip is the unit's (it waits for the reset); NO POWER clears itself and is never saved.
        var trip = step.trip().latched() ? step.trip() : ShaftTrain.Trip.NONE;
        boolean changed = Math.abs(step.speed() - state.speed()) > ShaftTrain.SPEED_DEADBAND * Math.max(d.designSpeed(), 1) || trip != d.trip();
        var next = d.withTrip(trip).withState(new ShaftUnit.State(step.speed(), state.speed(), run.measured));
        if (changed) topology.shaft(next);
        boolean freed = false;
        for (var m : train.driven()) freed |= freed(run, m.id());
        return changed || turbine || valve != null || prime || freed;
    }

    /**
     * The train's generators (W5, readings A63, A64): each books the output its last step decided, from its last booking to
     * {@code now}, then, within 5 % of its rated speed, takes as its load what fills its store's room over the next cadence
     * (its rating at most), else no load ({@code OFF SPEED}); its shaft power is that over its efficiency.
     */
    private void generators(Run run, double driverSpeed, long now) {
        for (var m : run.train.driven()) {
            var g = topology.shaft(m.id());
            if (g == null || g.kind() != ShaftNetwork.Kind.GENERATOR) continue;
            if (electric != null) electric.give(g.id(), run.output(g.id()), now);
            boolean on = com.wormzjl.icheme.science.machine.ElectricStore.onSpeed(driverSpeed * m.ratio(), g.designSpeed());
            // W7: a generator switched off takes no load; its output limit (0: none) caps the load its store has room for.
            var s = settings(g);
            double load = on && s.running() && electric != null ? electric.load(g.id(), ElectricStores.CADENCE * coordinator.time().tickSeconds()) : 0;
            if (s.powerLimit() > 0) load = Math.min(load, s.powerLimit());
            if (on) run.offSpeed.remove(g.id());
            else run.offSpeed.add(g.id());
            int slot = run.slot(g.id());
            run.output[slot] = load;
            run.power[slot] = load / com.wormzjl.icheme.science.machine.ElectricStore.generatorEfficiency(g.ratedPower(), g.poles());
        }
    }

    /**
     * A fuelled prime mover {@code d} on a duty ({@link ShaftTrain.Mode#DUTY} in its settings in force, owner 2026-12-12):
     * the load its generators decided ({@link #generators}) is cut, in one proportion for all of them, so their shaft power
     * with the train's other machines' (each over its member efficiency, as the step's demand sums it) is at most the duty.
     * A set that merely capped its power below its generators' load would slow off their speed window and hunt; the cap
     * belongs at the load, as a grid-tied set's load set point is. Output and shaft power scale together: no energy is made.
     * The other machines are not cut: a load over the duty slows the train ({@code ShaftTrain}'s {@code DUTY LIMITED}).
     * The cap is also the net shaft power the set's last fired fuel gave ({@code run.available}): a generator is never
     * credited more than its fuel paid for while the fuel follows a load step or a start (review of codex/turbine-duty,
     * 2026-12-21). A stopped or tripped set gives its generators nothing. Returns the shaft power the duty asks (the
     * train's load at most the duty, before the cut), for the governor; 0 for a set not on a duty.
     */
    private double dutyShare(Run run, ShaftUnit d) {
        if (d.trainDrive() != ShaftTrain.Drive.FUEL || createDrivers.contains(d.id()) || settings(d).mode() != ShaftTrain.Mode.DUTY) return 0;
        var driver = driver(d);
        double duty = driver.running() && d.trip() == ShaftTrain.Trip.NONE ? driver.limit() : 0, generators = 0, others = 0;
        var members = new HashSet<Long>();
        for (var m : run.train.driven()) {
            var u = topology.shaft(m.id());
            double shaft = run.power(m.id()) / m.efficiency();
            if (u != null && u.kind() == ShaftNetwork.Kind.GENERATOR) {
                if (members.add(m.id())) generators += shaft;
            } else others += shaft;
        }
        double share = dutyShare(Math.min(duty, Math.max(0, run.available)), generators, others);
        if (share < 1) for (long id : members) {
            int slot = run.slot(id);
            run.output[slot] *= share;
            run.power[slot] *= share;
        }
        return dutyRequest(duty, generators, others);
    }

    /** Whether all of the train's load asks the same torque at every speed: each driven part that takes power is a machine whose last booking says so. */
    private static boolean constantTorque(Run run, ShaftNetwork.Train train) {
        boolean any = false;
        for (var m : train.driven()) {
            if (!(run.power(m.id()) > 0)) continue;
            var duty = run.duty(m.id());
            if (duty == null || !duty.constantTorque()) return false;
            any = true;
        }
        return any;
    }

    /**
     * The one share a duty leaves the generators of its train ({@link #dutyShare(Run, ShaftUnit)}): their shaft power
     * {@code generators} W is cut so it and the other machines' {@code others} W are at most {@code cap} W (the duty, or
     * less, the power the set's fuel gave); 1 where it already is, 0 where the others alone take the cap or more.
     */
    static double dutyShare(double cap, double generators, double others) {
        double room = Math.max(0, cap - others);
        return generators > room ? room / generators : 1;
    }

    /** The shaft power a duty {@code duty} W asks for its train's load (its generators' and the others', W, before a cut). */
    static double dutyRequest(double duty, double generators, double others) {
        return Math.min(duty, generators + others);
    }

    /**
     * The presentation cadence (W5, readings A60, A62): a stopped motor whose store holds one slice of its rated draw
     * restarts; a motor not stepped for a cadence (its islands at rest) books its last draw to now, and stops when that runs
     * its store short; a train with a generator steps again, for its generators' output and load. Each marks its train for
     * a step at the next decision point; nothing here solves.
     */
    public void cadence() {
        if (electric == null) return;
        long now = coordinator.now();
        for (var run : runs.values()) {
            if (run.train.fault() != ShaftNetwork.Fault.NONE) continue;
            var d = topology.shaft(run.train.driver());
            if (d == null) continue;
            if (d.kind() == ShaftNetwork.Kind.MOTOR) {
                if (!electric.bookedWithin(d.id(), now) && electric.draw(d.id(), run.electric, now)) run.fresh = true;
                if (electric.disconnect(d.id()) || electric.restart(d.id())) run.fresh = true;
            }
            for (var m : run.train.driven()) {
                var g = topology.shaft(m.id());
                if (g != null && g.kind() == ShaftNetwork.Kind.GENERATOR && !electric.bookedWithin(g.id(), now)) run.fresh = true;
            }
        }
    }

    /**
     * Unit {@code u}'s settings in force (control system brief 8): its own, with its controller's order over them. Every read
     * that decides something goes through here (step, driver, generators, the dispatch plans, the view's STOPPED word); an
     * edit and the view's settings keep the unit's own.
     */
    private ShaftUnit.Settings settings(ShaftUnit u) {
        var order = host.order(u.id());
        return order == null ? u.settings() : order.over(u.settings(), u.kind() == ShaftNetwork.Kind.GENERATOR);
    }

    /** A driver's regulated machine (brief 8): the one driven casing its data cables reach, or the word why there is none. */
    private record Regulated(ShaftUnit casing, String word) {}

    /**
     * The machine motor, creative motor or steam turbine {@code d} regulates on {@code train} (part C of PUMP_SPEED_SHUT_VALVE_REVIEW.md):
     * the one driven casing whose fluid device its data cables reach; none {@code NO DATA LINK}, several {@code MULTIPLE
     * DUTIES}. {@code step} and the control law ({@link #machine}) share it. Its cables are those of its data socket's host: a
     * driver built as fluid equipment (a steam turbine) has its socket on its structure, whose host is its fluid device
     * ({@code ControlHosts}' equipment binding); a motor's and a creative motor's socket is keyed by their unit.
     */
    private Regulated regulated(ShaftUnit d, ShaftNetwork.Train train) {
        var linked=host.linked(d.fluid()>0?d.fluid():d.id());
        var candidates=train.driven().stream().map(m->topology.shaft(m.id())).filter(Objects::nonNull).filter(u->u.fluid()>0&&linked.contains(u.fluid())).toList();
        return candidates.size()==1?new Regulated(candidates.getFirst(),null):new Regulated(null,candidates.isEmpty()?"NO DATA LINK":"MULTIPLE DUTIES");
    }

    /** What the mover on connection {@code pipe} gives before a check valve its line stands shut against, Pa; NaN where nothing parts them. */
    private static double ownDischarge(com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result result, long pipe) {
        for (var row : result.observations()) if (row.pipe() == pipe) return row.shutEnd() == 1 ? row.firstPressure() : Double.NaN;
        return Double.NaN;
    }

    /**
     * The machine a motor's or creative motor's controller regulates (brief 8; read only): its casing's unit and fluid device,
     * and at its last booking (the duty sample its own regulation measures; NaN with none) its flow, m3/s, discharge
     * pressure, Pa, and suction density, kg/m3; or the word why there is none ({@code NO DATA LINK}, {@code MULTIPLE DUTIES}).
     * The discharge pressure is the casing's own outlet, its suction plus the booked rise, as its curve gives it: a controller's
     * order is turned to a speed on that curve ({@code Duty.pressureSpeed}). The far node of the casing's line (a header, a
     * void) sits the line's friction lower, and a fixed one never answers the speed: an order based on it held no integral
     * action and walked the pump down to its dead head. Before a shut check valve it is the casing's own at no flow, not the
     * pressure behind the valve: a sensor between the two reads the same.
     */
    public record Machine(long casing, long fluid, double flow, double pressure, double density, String word) {}

    /** The machine driver {@code driver} regulates, or null where it is no motor or creative motor. */
    public Machine machine(long driver) {
        var d = topology.shaft(driver);
        if (d == null || d.kind() != ShaftNetwork.Kind.MOTOR && d.kind() != ShaftNetwork.Kind.CREATIVE_MOTOR) return null;
        Long key = trainOf.get(driver);
        var run = key == null ? null : runs.get(key);
        var regulated = run == null || run.train.driver() != driver ? new Regulated(null, "NO DATA LINK") : regulated(d, run.train);
        if (regulated.word() != null) return new Machine(0, 0, Double.NaN, Double.NaN, Double.NaN, regulated.word());
        var sample = run.duty(regulated.casing().id());
        return new Machine(regulated.casing().id(), regulated.casing().fluid(), sample == null ? Double.NaN : sample.flow(),
                sample == null ? Double.NaN : sample.discharge(), sample == null ? Double.NaN : sample.density, null);
    }

    /** Whether shaft unit {@code unit} and the casing of fluid device {@code device} turn on one train (brief 8). */
    public boolean sameTrain(long unit, long device) {
        Long part = unitOfDevice.get(device);
        Long key = part == null ? null : trainOf.get(part);
        return key != null && key.equals(trainOf.get(unit));
    }

    /** The step's driver for unit {@code d}. */
    private ShaftTrain.Driver driver(ShaftUnit d) {
        return driver(d, true);
    }

    /** The step's driver for unit {@code d}, with power ({@code powered}) or without. */
    private ShaftTrain.Driver driver(ShaftUnit d, boolean powered) {
        var drive = createDrivers.contains(d.id())?ShaftTrain.Drive.CREATE:d.trainDrive();
        if (drive == null) drive = ShaftTrain.Drive.CREATIVE;
        double design = d.designSpeed() > 0 ? d.designSpeed() : ShaftTrain.CREATIVE_SPEED;
        var s = settings(d);
        // A creative motor turns at its set speed, rpm, or with none at its train's design speed (creativeSpeed): its own
        // design speed, its share's base (ShaftTrain.regulated) and its lowest speed's.
        double setPoint = s.setPoint();
        if (drive == ShaftTrain.Drive.CREATIVE) {
            design = setPoint > 0 ? setPoint : creativeSpeed(d);
            setPoint = design;
        }
        if (drive == ShaftTrain.Drive.CREATE) {
            // A Create coupling (W6b, D40): Create's |rpm| and the power of the stress it may take; no settings of its own.
            var in = create.get(d.position());
            double rpm = in == null ? 0 : in.rpm(), limit = in == null ? 0 : Math.max(0, in.stress()) * wattsPerStress();
            return new ShaftTrain.Driver(drive, 0, d.designSpeed() > 0 ? d.designSpeed() : com.wormzjl.icheme.science.machine.CreateCoupling.DESIGN_SPEED, 0, true,
                    ShaftTrain.Mode.SPEED, rpm, limit, ShaftTrain.Trip.NONE, true);
        }
        return new ShaftTrain.Driver(drive, d.ratedPower(), design, d.poles(), s.running(), s.mode(), setPoint, s.powerLimit(), d.trip(), powered);
    }

    /**
     * The speed, rpm, of creative motor {@code d} with no set speed (reading A19, which chose 2950 rpm when every pump turned at
     * it): its train's first driven machine's design speed over its ratio, so that machine turns at its design speed; {@link
     * ShaftTrain#CREATIVE_SPEED} with no train, no driven machine or one with no design speed. A second driven machine of another
     * design speed turns at its own share of that.
     */
    public double creativeSpeed(ShaftUnit d) {
        Long key = trainOf.get(d.id());
        var run = key == null ? null : runs.get(key);
        if (run == null || run.train.fault() != ShaftNetwork.Fault.NONE || run.train.driven().isEmpty()) return ShaftTrain.CREATIVE_SPEED;
        var member = run.train.driven().getFirst();
        var unit = topology.shaft(member.id());
        return unit == null || !(unit.designSpeed() > 0) || !(member.ratio() > 0) ? ShaftTrain.CREATIVE_SPEED : unit.designSpeed() / member.ratio();
    }

    /** The set speed, rpm, of driver {@code unit} (a creative motor's with none: {@link #creativeSpeed}), NaN for no such driver. */
    public double setSpeed(long unit) {
        var d = topology.shaft(unit);
        return d == null || !d.kind().driver() ? Double.NaN : driver(d).setSpeed();
    }

    /**
     * Sends coupling {@code u} its stress impact, su per rpm, when it moved past {@link com.wormzjl.icheme.science.machine.CreateCoupling#impactMoved}
     * (W6b): at the train's step, the engine's decision point, never on Create's tick.
     */
    private void impact(ShaftUnit u, double impact) {
        Double sent = impacts.get(u.id());
        if (sent != null && !com.wormzjl.icheme.science.machine.CreateCoupling.impactMoved(sent, impact)) return;
        impacts.put(u.id(), impact);
        host.stress(u.position(), impact);
    }

    /** Sends each driven device its new share, and wakes the islands whose share or governor target moved: every unit (after events and a compile). */
    private void publish() {
        publish(null);
    }

    /**
     * {@link #publish()} for the members of {@code stepped} only, or of every unit when null (M-09). A step that changes what
     * this reads (a driver's speed or trip, a turbine's admission, a governor valve's target, a fuel target) returns true and
     * its train is published at once, so a train not stepped holds what the last publication left: its shares and targets,
     * recomputed, would wake nothing. The unit set changes only through events, whose publication covers every unit.
     */
    private void publish(List<Run> stepped) {
        var units = topology.shafts();
        Collection<ShaftUnit> members = units.values();
        if (stepped != null) {
            var some = new ArrayList<ShaftUnit>();
            for (var run : stepped) for (long id : run.train.parts()) {
                var u = units.get(id);
                if (u != null) some.add(u);
            }
            members = some;
        }
        var next = new HashMap<Long, Double>();
        var wake = new TreeSet<Long>();
        for (var u : members) {
            if (u.kind() != ShaftNetwork.Kind.CASING || u.fluid() == 0) continue;
            next.put(u.fluid(), share(u, units));
            Long key = trainOf.get(u.id());
            var run = key == null ? null : runs.get(key);
            if (run != null && freed(run, u.id())) owners(u.fluid(), wake);
        }
        for (var e : next.entrySet()) {
            Double old = shares.get(e.getKey());
            if (old == null || Math.abs(old - e.getValue()) > ShaftTrain.SPEED_DEADBAND || (old == 0) != (e.getValue() == 0)) owners(e.getKey(), wake);
        }
        if (stepped == null) {
            for (long gone : shares.keySet()) if (!next.containsKey(gone)) owners(gone, wake);
            shares.clear();
            offered.keySet().retainAll(next.keySet());
        }
        shares.putAll(next);
        var governors = new HashSet<Long>();
        for (var u : members) {
            if (u.kind() != ShaftNetwork.Kind.STEAM_TURBINE || u.fluid() == 0) continue;
            var key = trainOf.get(u.id());
            var run = key == null ? null : runs.get(key);
            boolean open = run != null && run.train.fault() == ShaftNetwork.Fault.NONE && settings(u).running() && u.trip() == ShaftTrain.Trip.NONE;
            governorTargets.put(u.fluid(), open ? run.admission : 0);
            governors.add(u.fluid());
        }
        Collection<Long> targets;
        if (stepped == null) {
            governors.addAll(turbineOfValve.keySet());
            governorTargets.keySet().retainAll(governors);
            woken.keySet().retainAll(governorTargets.keySet());
            targets = List.copyOf(governorTargets.keySet());
        } else {
            // The stepped turbines' targets, and the valves their drivers' steps set.
            for (var run : stepped) {
                Long valve = valveOfTurbine.get(run.train.driver());
                if (valve != null && governorTargets.containsKey(valve)) governors.add(valve);
            }
            targets = governors;
        }
        for (long k : targets) {
            // A governor target outside the valve's deadband of the one its island was last woken for wakes it (reading A26).
            double target = governorTargets.get(k);
            Double old = woken.get(k);
            if (old != null && !outsideDeadband(old, target)) continue;
            woken.put(k, target);
            owners(k, wake);
        }
        // A prime mover's changed fuel target wakes its fuel island. A set off its train, stopped or faulted, asks for no fuel.
        if (primeMovers != null) {
            var fuels = new HashSet<Long>();
            for (var u : units.values()) {
                if (!u.kind().primeMover() || u.fluid() == 0) continue;
                var key = trainOf.get(u.id());
                var run = key == null ? null : runs.get(key);
                boolean open = run != null && run.train.fault() == ShaftNetwork.Fault.NONE && run.train.driver() == u.id() && settings(u).running();
                if (!open) fuelTargets.put(u.fluid(), 0.0);
                fuels.add(u.fluid());
            }
            fuelTargets.keySet().retainAll(fuels);
            fuelWoken.keySet().retainAll(fuels);
            for (var e : fuelTargets.entrySet()) {
                Double old = fuelWoken.get(e.getKey());
                if (old != null && !outsideDeadband(old, e.getValue())) continue;
                fuelWoken.put(e.getKey(), e.getValue());
                owners(e.getKey(), wake);
            }
        }
        if (!wake.isEmpty()) coordinator.shaftsMoved(wake);
    }

    private void owners(long device, Set<Long> wake) {
        Long island = owner.apply(device);
        if (island != null) wake.add(island);
    }

    /** Casing {@code u}'s speed share: its train's driver speed times its ratio over its design speed; 0 without a working train. */
    private double share(ShaftUnit u, Map<Long, ShaftUnit> units) {
        Long key = trainOf.get(u.id());
        var run = key == null ? null : runs.get(key);
        if (run == null || run.train.fault() != ShaftNetwork.Fault.NONE || u.designSpeed() <= 0) return 0;
        var d = units.get(run.train.driver());
        if (d == null || d.state() == null) return 0;
        for (var m : run.train.driven()) if (m.id() == u.id()) return d.state().speed() * m.ratio() / u.designSpeed();
        return 0;
    }

    // ---------------- presentation (reads only) ----------------

    /** Whether fluid device {@code device} is a casing or turbine of a shaft unit. */
    public boolean unitOf(long device) {
        return unitOfDevice.containsKey(device);
    }

    /** The speed share sent to driven device {@code device}, or 0. */
    public double share(long device) {
        return shares.getOrDefault(device, 0.0);
    }

    /** The shaft speed at turbine {@code device}'s coupling, rpm (its speed sensor's reading), or NaN for none. */
    public double speed(long device) {
        Long unit = unitOfDevice.get(device);
        var v = unit == null ? null : view(unit);
        return v == null ? Double.NaN : v.speed();
    }

    /** The unit at {@code position}, or null. */
    public ShaftUnit unitAt(PhysicalFluidTopology.Position position) {
        return at(position);
    }

    /** Part {@code unit} as a page shows it, or null. */
    public View view(long unit) {
        var u = topology.shaft(unit);
        if (u == null) return null;
        Long key = trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        var store = electric == null ? null : electric.view(unit);
        if (run == null) return new View(unit, u.kind(), worn(u, u.held() ? "HELD" : u.kind() == ShaftNetwork.Kind.SHAFT ? "LOOSE" : "NO DRIVER", false), 0, 0, 0, 0, 0, 0, 0, u.settings(), u.trip(), store);
        var train = run.train;
        var d = train.driver() == 0 ? null : topology.shaft(train.driver());
        double driverSpeed = train.fault() == ShaftNetwork.Fault.NONE && d != null && d.state() != null ? d.state().speed() : 0;
        double factor = 1, demand = 0;
        for (var m : train.driven()) demand += run.power(m.id()) / m.efficiency();
        for (var m : train.driven()) if (m.id() == unit) factor = m.ratio();
        if (train.shafts().containsKey(unit)) factor = train.shafts().get(unit);
        String status = train.fault() != ShaftNetwork.Fault.NONE ? train.fault().name().replace('_', ' ')
                : d != null && d.trip() != ShaftTrain.Trip.NONE ? u.kind().driver() ? ShaftTrain.tripped(d.trip()) : "DRIVER TRIPPED" : run.status;
        // A generator outside its speed window takes no load (W5, reading A64).
        if (u.kind() == ShaftNetwork.Kind.GENERATOR && train.fault() == ShaftNetwork.Fault.NONE && run.offSpeed.contains(unit)) status = "OFF SPEED";
        // A generator switched off on its page (W7) takes no load.
        if (u.kind() == ShaftNetwork.Kind.GENERATOR && train.fault() == ShaftNetwork.Fault.NONE && !settings(u).running()) status = "STOPPED";
        // A motor's or generator's store from a save before W5 runs free until wired (A73): the notice, non-blocking.
        if (store != null && "UNMETERED".equals(store.status()) && u.kind() == ShaftNetwork.Kind.MOTOR) status = status + " / UNMETERED";
        status = worn(u, status, status.equals(run.status));
        double speed = driverSpeed * factor, share = u.designSpeed() > 0 ? speed / u.designSpeed() : 0;
        double shaft = u.kind().driver() ? demand : run.power(unit);
        double power = u.kind() == ShaftNetwork.Kind.MOTOR ? run.electric : u.kind() == ShaftNetwork.Kind.GENERATOR ? run.output(unit) : 0;
        double jpf = electric == null ? ElectricStores.Settings.DEFAULT.joulesPerFE() : electric.joulesPerFE();
        var trip = u.trip() != ShaftTrain.Trip.NONE || !u.kind().driver() ? u.trip() : run.trip;
        return new View(unit, u.kind(), status, driverSpeed, speed, share, demand, shaft, power, power / jpf / 20, u.settings(), trip, store);
    }

    /**
     * Part {@code u}'s {@code status} with its worn device's health word (M-16): {@code FAILED} before every train word, a
     * fault word ({@code CAVITATION}, {@code GAS}, {@code LIQUID}) in place of the train's own run word only ({@code running}).
     */
    private String worn(ShaftUnit u, String status, boolean running) {
        if (health == null || u.fluid() <= 0) return status;
        String word = health.status(u.fluid());
        return "FAILED".equals(word) || running && !word.isEmpty() ? word : status;
    }

    /** Every shaft unit as the ledger holds it (a read). */
    public void dataChanged(){
        var wake=new TreeSet<Long>();
        for(var run:runs.values()){run.fresh=true;for(var member:run.train.driven()){var u=topology.shaft(member.id());if(u!=null&&u.fluid()>0)owners(u.fluid(),wake);}}
        if(!wake.isEmpty())coordinator.shaftsMoved(wake);
    }
    public List<ShaftUnit> units() {
        return List.copyOf(topology.shafts().values());
    }

    /** The size shaft block {@code unit} was last drawn at, or the default before its train drew it (a read; the re-alignment places a lost block at it). */
    public int drawnSize(long unit) {
        return sizes.getOrDefault(unit, com.wormzjl.icheme.science.equipment.ProcessUnit.SHAFT_DEFAULT_SIZE);
    }

    /** Unit {@code unit} as the ledger holds it, or null (a read; W7's pages). */
    public ShaftUnit unit(long unit) {
        return topology.shaft(unit);
    }

    /** Gearbox {@code unit}'s ratio as its train compiled it (its own, or the auto ratio, reading A20); 0 for another part or none. */
    public double ratio(long unit) {
        Long key = trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        return run == null ? 0 : run.train.ratios().getOrDefault(unit, 0.0);
    }

    /** The driver of the train that drives fluid device {@code device} (a casing), or null for none (W7: the casing's Drive group). */
    public ShaftUnit driverOf(long device) {
        Long unit = unitOfDevice.get(device);
        Long key = unit == null ? null : trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        if (run == null || run.train.driver() == 0) return null;
        return topology.shaft(run.train.driver());
    }

    /** The shaft unit of fluid device {@code device} (a casing or a turbine), or null. */
    public ShaftUnit unitOfDevice(long device) {
        Long unit = unitOfDevice.get(device);
        return unit == null ? null : topology.shaft(unit);
    }

    /** A turbine's steam at its last booking: flow, kg/s; inlet and exhaust pressure, Pa. */
    public record Steam(double flow, double inlet, double exhaust) {
    }

    /** Turbine unit {@code unit}'s steam at its train's last booking, or null for another part or before its first (W7's page). */
    public Steam steam(long unit) {
        var u = topology.shaft(unit);
        Long key = trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        if (u == null || u.kind() != ShaftNetwork.Kind.STEAM_TURBINE || run == null || run.train.driver() != unit || !run.booked) return null;
        return new Steam(run.steamFlow, run.inlet, run.exhaust);
    }

    /** A Create coupling as the engine holds it (W6b): Create's |rpm|, the stress it may take (su), the impact last sent (su per rpm, NaN for none). */
    public record Coupling(double rpm, double stress, double impact) {
    }

    /** Coupling unit {@code unit}'s Create input and the impact last sent, or null for another part or none (a read). */
    public ShaftNetwork.Kind kindOf(long unit){var u=topology.shaft(unit);return u!=null&&createDrivers.contains(unit)?ShaftNetwork.Kind.CREATE_COUPLING:u==null?null:u.kind();}
    public Coupling coupling(long unit) {
        var u = topology.shaft(unit);
        if (u == null || kindOf(unit) != ShaftNetwork.Kind.CREATE_COUPLING) return null;
        var in = create.get(u.position());
        return new Coupling(in == null ? 0 : in.rpm(), in == null ? 0 : in.stress(), impacts.getOrDefault(unit, Double.NaN));
    }

    /**
     * The speed of the first driven machine (its lowest identity) of the train that driver unit {@code unit} drives, rpm, at
     * the train's last step: the driver's speed times that machine's ratio behind its gearboxes (W6b's page; a read). NaN for
     * a part that drives no train or a train with no driven machine; 0 for a standing or faulted train.
     */
    public double drivenSpeed(long unit) {
        Long key = trainOf.get(unit);
        var run = key == null ? null : runs.get(key);
        if (run == null || run.train.driver() != unit || run.train.driven().isEmpty()) return Double.NaN;
        var first = run.train.driven().getFirst();
        for (var m : run.train.driven()) if (m.id() < first.id()) first = m;
        var d = topology.shaft(unit);
        double speed = run.train.fault() == ShaftNetwork.Fault.NONE && d != null && d.state() != null ? d.state().speed() : 0;
        return speed * first.ratio();
    }

    /** The governor valve's fluid device that turbine unit {@code unit}'s speed sensor works, or 0 for none. */
    public long governorOf(long unit) {
        return valveOfTurbine.getOrDefault(unit, 0L);
    }

    /** Every unit, for the debug command's list. */
    public List<View> views() {
        var out = new ArrayList<View>();
        for (long id : new TreeSet<>(topology.shafts().keySet())) out.add(view(id));
        return out;
    }

    /** Whether the governor target moved by more than the valve deadband. */
    static boolean outsideDeadband(double a, double b) {
        return Math.abs(a - b) > PassiveStepSolver.VALVE_DEADBAND * Math.max(a, b) + 1e-9;
    }
}
