package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.equipment.ColumnOperatingPoint;
import com.wormzjl.icheme.science.plant.column.ColumnCycle;
import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.column.ColumnSolve;
import com.wormzjl.icheme.science.plant.column.ColumnStatus;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.Refusal;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.PortConditions;
import com.wormzjl.icheme.science.plant.column.SolventFoaming;
import com.wormzjl.icheme.science.plant.column.SplitTable;
import com.wormzjl.icheme.science.plant.port.PortAccounts;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.column.v3.V3ColumnInspection;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.column.v3.V3NeuralSeed;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport;
import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeTransfer;
import com.wormzjl.icheme.science.fluid.network.PortPlan;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.plant.column.TagSplit;
import com.wormzjl.icheme.science.plant.column.TopSplit;
import com.wormzjl.icheme.science.plant.column.WaterTrays;
import com.wormzjl.icheme.science.column.v3.V3Chemistry;
import com.wormzjl.icheme.science.plant.column.BottomSite;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.jetbrains.annotations.Nullable;

/**
 * The running columns in the network (batch 2026-10-28-column-operation, C4, plan sections 4.3, 4.4, 5 and 9): the islands'
 * ports read their plans here, their bookings land here, and every running column takes a cycle each
 * {@link #CYCLE_TICKS} online ticks. Minecraft-free; the server thread owns it. Arithmetic only: the split table and each
 * product's prices come from a solve on a worker (C5).
 *
 * <p>Conservation (plan 4.4). An inlet's void books what arrives; the account takes exactly that, as spans of online time,
 * and a cycle takes the spans' shares up to its tick. A cycle takes at most what an account holds and puts the same moles,
 * split, into the outlets' accounts; the energy closes on the condenser. An outlet's generator gives what its plan allows,
 * planned from the account's moles booked through the slice start less {@link #fence}; the account is debited by
 * exactly what the island booked, component by component, and its energy by the same share; the difference between the
 * energy the island booked and that share is the condenser's (the column brings the product to the port's state).
 * Solids go round the split (plan 5.2 and 11): a crystal melts as it arrives, booked as its component with its true energy;
 * an inert solid waits at its inlet, a cycle moves what arrived by its tick to the bottoms, and the bottoms' generator gives it.</p>
 */
public final class ColumnOperation implements IslandCoordinator.Ports {
    /** A cycle each 5 s of online time (plan section 5; {@link PortAccounts#CYCLE_TICKS}). */
    public static final int CYCLE_TICKS=PortAccounts.CYCLE_TICKS;
    /**
     * An inlet's account aims at this many cycles of its set rate; an outlet holds this many cycles of design production (plan
     * 4.2): 30 s and 120 s at factor 1. Counts of cycles (batch 2026-11-11-minecraft-time-delta, W3, owner T6), so the
     * accounts answer in the same play time at any time factor: 2 min of feed and 8 min of products at 4.
     */
    public static final int INLET_AIM_CYCLES=6,BUFFER_CYCLES=24;
    /** The share of an outlet's available moles a slice may take: a margin over the valve's regulation tolerance (shared with the desalter unit). */
    static final double TAKE_MARGIN=PortAccounts.TAKE_MARGIN;
    /**
     * The least an outlet's account gives, kg: below it the account holds the round-off its bookings left (a Stop's booking
     * left 1e-17 kg on a full-size column's off-gas, which planned its valve at 4e-17 kg/s and left the island's Newton system
     * singular). The account keeps it until the next production carries it.
     */
    static final double TRACE_KG=1e-9;
    /**
     * The least an outlet's account gives, in cycles of its design production (batch 2026-11-23-drum-island-hold, D2 (b)): below
     * it the account holds what {@link #TAKE_MARGIN} left of a slice that took it, a millionth of the take, and keeps it
     * until the next production carries it. Planned as a stream of its own, 0.0046 mol left of 4 594 was a flow of
     * 1.26e-5 kg/s at the account's whole energy residue, 56 983 J/mol where the stream's is 2 700: its generator went to
     * 728 K, its valve regulated a flow its open line passes a million times over, and its island accepted no step at any
     * size. A fixed mass would not do: the remainder is 0.25 g there and 7 g on an account of 7 t. The design production
     * and not the last credit's: an island behind its column plans with no credit at its fence, as that one did.
     * <p>The same thousandth bounds an inlet (batch 2026-11-23-column-fence-lag, W4): a target under a thousandth of the
     * design feed is no stream and the inlet plans 0. At a fence of 0 a full inlet account's gain, 2 − held/aim, only
     * approaches 0, so a blocked column's feed valve would regulate a vanishing target, the pattern above.</p>
     */
    static final double LEAST_CYCLES=1e-3;

    /** At most one solve per this many online ticks (30 s), except a setpoint edit (plan section 6). */
    static final long SOLVE_SPACING=600;
    /** A solve the worker did not finish (a deadline, a worker failure, a shutdown) is asked once more after this many ticks (30 s, W2): not a refusal. */
    static final long TRANSIENT_WAIT=600;
    /** A new table applies at the second cycle after its trigger (owner Q5). */
    static final long APPLY_TICKS=2*CYCLE_TICKS;
    /** The windows a save keeps beyond the fence: a port island this far behind still reads its plan. */
    static final long KEEP_TICKS=2400;

    /** Where a column's solves go (C5). */
    public interface Solves {
        /** The calculator input of unit {@code unit}'s design, or null where it has none. */
        V3ColumnInput design(ColumnUnit unit);
        /** Why unit {@code unit} has no design to solve ({@link com.wormzjl.icheme.science.plant.column.ColumnPoint}), for the player. */
        default String undesigned(ColumnUnit unit){return Refusal.NO_OPERATING_POINT.text();}
        /** Unit {@code unit}'s condenser, which says what share of its duty the cooling water takes: water-cooled where it has no design. */
        default com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser condenser(ColumnUnit unit){return com.wormzjl.icheme.science.equipment.ColumnComponents.Condenser.EXCHANGER;}
        /** Submits {@code job}; {@code done} gets its outcome on the server thread. False: not admitted now; the same job is asked again at the next decision points until it is (R-ST4). */
        boolean submit(long unit,ColumnSolve.Job job,java.util.function.Consumer<ColumnSolve.Outcome> done);
        /** No solves: a table comes only from {@link #table}. */
        Solves NONE=new Solves(){public V3ColumnInput design(ColumnUnit unit){return null;}public boolean submit(long unit,ColumnSolve.Job job,java.util.function.Consumer<ColumnSolve.Outcome> done){return false;}};
    }
    /**
     * What the water on the trays holds beside its state, as a solve reads it: its strong ions, and the trays' system factor, NaN where no foam is read.
     */
    record Beside(V3Chemistry strong,double factor,double pressure) {
        /** A design's own solvent, clean. */
        static final Beside NONE=new Beside(V3Chemistry.WATER,Double.NaN,Double.NaN);
        /** What the last cycle of {@code r} read. */
        static Beside of(Run r){return new Beside(r.strong,r.foaming==null?Double.NaN:r.foaming.factor(),r.pressure);}
    }
    /** The state a solve was asked of: a drift reference with the components its table holds, and what stood beside it. */
    record Asked(SplitTable.Reference state,boolean[] held,Beside beside) {
        /** The state {@code t} was solved at. */
        static Asked of(SplitTable t) {
            var s=t.solvent();
            double top=t.absorber()?t.products().get(t.product(Port.OFF_GAS,0)).pressure():Double.NaN;
            return new Asked(t.reference(),t.held(),s==null?new Beside(V3Chemistry.WATER,Double.NaN,top):new Beside(s.strong(),s.foaming()==null?Double.NaN:s.foaming().factor(),top));
        }
    }
    /**
     * A solve in flight: why, the cycle that asked and the cycle that applies it, the set points it solves and the state it
     * was given; its outcome once it is done.
     */
    static final class Pending {
        final DriftBands.Trigger trigger;final long tick;final com.wormzjl.icheme.science.plant.column.Setpoints setpoints;final Asked asked;ColumnSolve.Outcome outcome;
        Pending(DriftBands.Trigger trigger,long tick,com.wormzjl.icheme.science.plant.column.Setpoints setpoints,Asked asked){this.trigger=trigger;this.tick=tick;this.setpoints=setpoints;this.asked=asked;}
        long applyAt(){return tick+APPLY_TICKS;}
    }
    /**
     * A state whose solve was refused (W2): no solve is asked again while the state taken is {@link #same the same}. {@code unboiled}:
     * refused because the reboiler does not boil the solvent, which is behind once the feed taken boils, inside the bands or not. {@code notice}: null for a water
     * without a gas, which is no failure.
     */
    record Refused(DriftBands.Trigger trigger,Asked asked,Condition.@Nullable Active notice,boolean unboiled) {}

    /** Heat put in transit to each condenser shell's water at {@code tick}, J (one shell's share): by a cycle, or {@code booked} by an outlet's island, whose job decides when it lands. */
    record Owed(long tick,double joule,boolean booked) {}
    /** The condenser holds at most this many seconds of its design duty its water has not taken, and its water leaves at least this far below the condensate (C6b, plan section 10; U2: the simulator's approach). */
    static final int CONDENSER_HOLD_CYCLES=12;
    static final double APPROACH_KELVIN=com.wormzjl.icheme.science.equipment.HeatSides.WATER_APPROACH;
    /** The heat each condenser shell's water was owed per second by the cycle at {@code tick}, W: what a feed valve the column sets carries (U2). */
    record Duty(long tick,double watts) {}
    /**
     * A duty a running column owes to utility sides through their heat in transit (C6b; W4 of batch
     * 2026-11-10-column-failure-modes): the condenser's cooling water, the reboiler's heating, pumparound {@code index}'s
     * cooler. A heating utility ({@link #gives}) gives the duty, its outlet no colder than the bottoms plus the approach; a
     * cooling one takes it, its outlet no warmer than the condensate's or the draw tray's less the approach. Each reads what is
     * owed it at the duty's rate over its slice ({@link #owedOverSlice}), not a cycle's lump at once (batch
     * 2026-12-08-flow-valve-pocket-hold, O1).
     */
    record Utility(Kind kind,int index) {
        enum Kind { CONDENSER, REBOILER, PUMPAROUND }
        static final Utility CONDENSER=new Utility(Kind.CONDENSER,0),REBOILER=new Utility(Kind.REBOILER,0);
        static Utility pumparound(int j){return new Utility(Kind.PUMPAROUND,j);}
        /** Whether the utility gives the column heat (the reboiler's) rather than takes it. */
        boolean gives(){return kind==Kind.REBOILER;}
        /** +1 where the utility takes the heat owed (the transit is positive), −1 where it gives it. */
        double sign(){return gives()?-1:1;}
    }
    /** What a running unit owes one utility: the heat put in transit, dated, and each cycle's heat rate a side is owed (memory only). */
    static final class Debt {
        final ArrayDeque<Owed> owed=new ArrayDeque<>();
        final ArrayDeque<Duty> rates=new ArrayDeque<>();
    }
    /** Arrivals at an inlet over online ticks {@code start} to {@code end}, with their solids and tags (WP7a, world axis): already in the account, a cycle takes none of it before its time. */
    record Span(long start,long end,Account arrived,SolidInventory solids,TagSet tags) {}
    /** What came by the gas nozzle of an absorber's gas space over online ticks {@code start} to {@code end}: its gas, and the liquid it carried, which falls to the sump; and the pressure there at its end, Pa. */
    record Passed(long start,long end,Account gas,Account liquid,double pressure) {}
    /** The pressure an absorber's liquid ports follow from the cycle at {@code tick} on, Pa. */
    record Stand(long tick,double pascal) {}
    /** What an outlet gave over online ticks {@code start} to {@code end}, mol: already off the account. */
    record Gift(long start,long end,double moles) {}
    /** A cycle's product credited to an outlet at {@code tick}, the solids it moved there and its tags (WP7a, world axis; null: the default profile on its moles). */
    record Credit(long tick,Account product,SolidInventory solids,TagSet tags) {}
    /** An inlet's share of a cycle: its moles on the world list and its tags. */
    record Took(double[] moles,TagSet tags) {}
    /**
     * An account's level after the cycle at {@code tick}, mol, its molar mass, kg/mol, and a rate, mol/s (0: nothing): the one
     * the column demanded of an inlet there, the one an outlet gives from there on ({@link #giveRate}).
     */
    record Level(long tick,double held,double rate,double molarMass) {
        /** The rate, kg/s: what an outlet gives. */
        double kilogramsPerSecond(){return rate*molarMass;}
    }
    /** A running column's state (plan section 12: the split table, the cycle clock, the windows). */
    static final class Run {
        final long unit;
        SplitTable table;
        ColumnUnit.Probes probes;
        boolean rebuildProbes;
        /** Each product's prices at its solved temperature and pressure, J/mol per compound, one row per product in the table's order (ColumnSolve.Solved: its enthalpy per mass times each molar mass). */
        double[][] enthalpy;
        long nextCycle;
        String status="STARTING: waiting for the first solve";
        /** The status as the Operation tab says it (C7), set with {@link #status}; the solve that gave the table, whether warm. */
        com.wormzjl.icheme.science.plant.column.OperationView.Phase phase=com.wormzjl.icheme.science.plant.column.OperationView.Phase.STARTING;DriftBands.Trigger solvedBy;boolean warm;
        /** What the last cycle and the solves found (W1): the step's conditions, then the solve's and the notices. */
        List<Condition.Active> conditions=List.of();
        ColumnCycle.Step last;
        /** The table that booked the last step, for its product order and condenser heat split. */
        SplitTable lastTable;
        /** Each outlet's buffer as the last cycle took it, mol, by device ({@link ColumnOperation#capacity}). Memory only: a reload starts at the table's. */
        final Map<Long,Double> capacities=new HashMap<>();
        /** Duration and tray capacity used for the last step, before this cycle's wear is booked. Presentation only. */
        double lastSeconds,lastTrayCapacity;
        /** The solve in flight, the tick of the last one asked, the warm seed. */
        Pending pending;long lastSolve=Long.MIN_VALUE/2;V3NeuralSeed seed;
        /** The job of the solve in flight while the service refuses it, asked again at each decision point (R-ST4); null once taken. Memory only. */
        ColumnSolve.Job heldJob;
        /** After a solve the worker did not finish, no solve before this tick; whether that solve was already the one retry (W2). */
        long waitUntil=Long.MIN_VALUE/2;boolean retried;
        /** An absorber's: what its last solve left for the next one, and how many solves of one state in a row left their profile unsettled ({@link #PROFILE_SOLVES}). Memory only: a reload's next solve finds its own. */
        com.wormzjl.icheme.science.column.v3.V3AbsorberRun.Lagged lagged;int unsettled;
        final DriftBands.Standing standing=new DriftBands.Standing();
        /** Water trays: what the last cycle's solvent brought beside its compounds, kg per kg of it, and what foams it (null: not known). State: read again each cycle. */
        SolventFoaming.Dirt dirt=SolventFoaming.Dirt.NONE;SolventFoaming foaming;
        /** The design's package, whose {@link ColumnOperation#oilWeights} read its solvent; null until a cycle asks. */
        String oilPackage;
        /** The state whose solve was refused, or null; the requested set points whose solve was refused and why, or null (W2, memory only). */
        Refused refused;com.wormzjl.icheme.science.plant.column.Setpoints refusedSetpoints;Condition.Active setpointRefusal;
        /** Whether the last cycle that took feed took a state inside every band of the solved table in force: a refusal of another state says nothing of it. */
        boolean served;
        /**
         * The state at which the last PUMPAROUND solve came back to the duties the table already had, or null: the duties stand
         * at the last the column solves there, and no other PUMPAROUND solve is asked while the state taken stays inside its
         * bands (batch 2026-12-22-test-world-vacuum-unit). Memory only: a reload asks once more.
         */
        Asked settled;
        /** The design had no operating point the column runs on at the last request, and why; NOT READY while no table stands. Null where it had one. */
        Condition.Active missing;
        /**
         * The compounds of the design's feed on the world list (those with a flow), as the last start's request read the
         * design: what the feed port names for its island ({@link #compounds}, F of batch 2026-11-27-port-lines-and-desalter-unit);
         * none before a design was read. Memory only.
         */
        Set<String> designCompounds=Set.of();
        /**
         * What the stream that brings the trays' liquid held as of the last cycle: the strong ions as water trays count them, and mol per mol of it of a strong
         * acid's anion, of caustic's cation, and of each gas as ions, null where there are none or the cycle counts them as gases. State: read again each cycle.
         */
        V3Chemistry strong=V3Chemistry.WATER;double anion,cation;double[] ions;
        /**
         * Each port the run's first table moves to its stage pressure, by device, until its edit is submitted ({@link #move},
         * WP8 of batch 2026-11-27-port-lines-and-desalter-unit). Memory only: a run restored with its table moves nothing.
         */
        final Map<Long,Double> moves=new LinkedHashMap<>();
        /** The last solve of the state taken found a compound solidifying in the column (FROZEN, owner D6): the cycle takes nothing until a solve of the state taken finds none. Memory only. */
        Condition.Active frozen;
        /** Rule A in force (owner Q1, C1: rule B, with A where a solve fails): a solve of the short steam was refused, so every input is cut together until the steam is no longer short or its shortage leaves the refused state's bands. */
        boolean ruleA;
        /** The cycle that asked the table's solve and the cycle it applied at; V3's own condenser duty there, W; what the accepted solve said beyond its table (FEED_WATER_ROUTED), or null. */
        long tableTick,applied;double solvedCondenser;Condition.Active routed;
        /** What the accepted solve advised (V3's bounded texts, W3 step 5), as ADVISORY notices. Memory only: a reload starts without them. */
        List<Condition.Active> advisories=List.of();
        /**
         * Per utility, the heat booked into its sides' transit, dated (what a side reads through the fence, C6b), and each
         * cycle's heat rate owed to one side (U2, W4). State: a reload starts the rates from the table.
         */
        final Map<Utility,Debt> debts=new HashMap<>();
        Debt debt(Utility utility){return debts.computeIfAbsent(utility,k->new Debt());}
        /** The air condenser's fans at the last cycle, a share of full speed, and their power, W (U2; NaN: no fans known). */
        double fans=Double.NaN,fanPower=Double.NaN;
        /**
         * The sour water's pH at the last cycle (WP7c, plan 7.4 at the receiver; NaN where none was solved). Memory only; read
         * by the Operation page's Reactions table (WP9 P3, OperationView.sourPh).
         */
        double sourPh=Double.NaN;
        /**
         * The bottom's reaction site at the last cycle (WP7d): its residence time, s (0: no site ran), and each bottom record's
         * share (BottomSite.Result.share, in the order of the catalog's bottom records; null: none). Memory only; the Operation page's Reactions table reads it (WP9 P3).
         */
        double residence;double[] conversions;
        /** The fan sides that had no power at the last cycle (W5): their fans stood. Memory only. */
        final Set<Long> unpoweredFans=new HashSet<>();
        final Map<Long,ArrayDeque<Span>> spans=new HashMap<>();
        /** What came to an absorber's gas space ({@link Passed}). Memory only: the first cycle after a load reads the part of it that is known. */
        final ArrayDeque<Passed> passed=new ArrayDeque<>();
        /** The pressure an absorber's gas space stood at as its last cycle ran, Pa, and what its liquid ports follow of it ({@link Stand}). Memory only: the first cycle after a load reads both. */
        double pressure=Double.NaN;final ArrayDeque<Stand> stands=new ArrayDeque<>();
        /** What an absorber's solvent does to the gas that arrives until its next cycle, on the world list ({@link #contact}); null before the first cycle since a load. */
        com.wormzjl.icheme.science.fluid.network.GasContact contact;
        final Map<Long,ArrayDeque<Gift>> gifts=new HashMap<>();
        final Map<Long,ArrayDeque<Credit>> credits=new HashMap<>();
        /** What the last cycle that took of an inlet took, by the inlet's device: the stream the Operation page reads. Memory only: a reload reads what the inlet holds until its first cycle. */
        final Map<Long,Took> took=new HashMap<>();
        final Map<Long,ArrayDeque<Level>> levels=new HashMap<>();
        /** The table the last applied one replaced, for plans dated before it applied. */
        SplitTable before;
        /**
         * Each pumparound's draw liquid as the table's solve sampled it, and the replaced table's (L5 of batch
         * 2026-11-17-column-cold-feed, ColumnSolve.Solved#drawCurves): the stream its cooler meets. Memory only (D6): a reload has
         * none until its first solve, and its coolers read the ceiling alone.
         */
        List<com.wormzjl.icheme.science.fluid.network.HeatCurve> curves=List.of(),curvesBefore=List.of();
        /** Draw-tray oil compositions sampled by the accepted solve, for display only. */
        List<OperationView.Composition> pumparoundCompositions=List.of();
        /** Organic suction densities from the accepted table, reflux first, then the pumparound draws. */
        double[] pumpDensities = new double[0];
        /** The same for each product pump of a column under vacuum, in the members' order. */
        double[] productDensities = new double[0];
        /** The draw curves in force with the table at {@code tick}. */
        List<com.wormzjl.icheme.science.fluid.network.HeatCurve> curvesAt(long tick){return before!=null&&tick<applied?curvesBefore:curves;}
        /**
         * The wall's attack as the last cycle that took feed rated it (WP7g, the column one wall): what governs its worst spot
         * (null for none), whether that spot is wet and its pH (NaN for none). A cycle that takes no feed keeps them (the
         * column stands full). Memory only: after a load none until feed comes.
         */
        com.wormzjl.icheme.science.integrity.Mechanism wallMechanism;
        boolean wallWet;
        double wallPh=Double.NaN;
        /** The governing spot and every spot the last cycle that took feed read (WP7g), for the tests and the diagnostics; never shown or saved. */
        com.wormzjl.icheme.science.integrity.ColumnParts.Part wallPart;
        List<com.wormzjl.icheme.science.integrity.ColumnParts.Read> spots=List.of();
        /** The feed spot the last flash of a taken feed gave (WP7g); a failed flash keeps it. Memory only. */
        com.wormzjl.icheme.science.integrity.ColumnParts.Read feedSpot;
        /** The last cycle's solid mass share and the wall's rate there, its worst spot's (its corrosion, and the solids' erosion at the bottom), mm/y (WP8; WP7g). Memory only. */
        double share,wallRate;
        Run(long unit,long nextCycle){this.unit=unit;this.nextCycle=nextCycle;}
        /** The table in force at {@code tick}. */
        SplitTable tableAt(long tick){return before!=null&&tick<applied?before:table;}
    }

    private final WorldTopologyLedger topology;
    private final PhysicalRegistry registry;
    private final IslandCoordinator coordinator;
    private final double[] weights;
    /** The network's component ids, water last. */
    private final List<String> axis;
    /**
     * The world list's tag axis (WP7a): the stations' tags are on it. An operation built on a bare list (no model) has an axis of
     * no tags on that list, and its stations carry none.
     */
    private final TagModel tags;
    /** The world model (WP7c): the receiver's fugacity coefficients; null on a bare list, where the acid and base gases split as tags. */
    private final FluidThermodynamics thermo;
    /** The catalog's records whose sites hold the column's bottom (WP7d), in the catalog's order; none on a bare list. */
    private final List<com.wormzjl.icheme.science.reaction.Reaction> bottomRecords;
    /** The tag amounts an outlet gave beyond what its account held, each logged {@code OVERDRAWN} (WP7a): a count the tests read. */
    int overdrawnTags;
    /** The moles each account's clamps at 0 made (a generator's debit, an inlet's take), by port device: none in a sound run. */
    final Map<Long,Double> clamped=new HashMap<>();
    /** The moles the accounts' clamps at 0 made, summed over every account: 0 in a sound run (the gates assert it). */
    double clamped(){double sum=0;for(double c:clamped.values())sum+=c;return sum;}
    private void clamp(long device,double moles){if(moles>0)clamped.merge(device,moles,Double::sum);}
    /** The largest relative change of a product's moles by the acid and base gases' split (WP7c), over every cycle: a figure the tests read. */
    double largestMove;
    /**
     * The fence's waits (batch 2026-11-23-column-fence-lag, W0): how often {@link #ready} kept an island from its slice and how
     * often {@link #portsThrough} kept a due cycle from running. Counts the tests read; never saved.
     */
    long readyWaits,throughWaits;
    /** Unit {@code unit}'s sour water pH at its last cycle (WP7c), NaN where none was solved or the unit has not run. */
    double sourPh(long unit){var r=runs.get(unit);return r==null?Double.NaN:r.sourPh;}
    /** Unit {@code unit}'s last cycle as {@code ColumnCycle.step} gave it (before the gases' split), or null. */
    ColumnCycle.Step lastStep(long unit){var r=runs.get(unit);return r==null?null:r.last;}
    /** Unit {@code unit}'s bottom site at its last cycle (WP7d): its residence time, s, 0 where none ran. */
    double residence(long unit){var r=runs.get(unit);return r==null?0:r.residence;}
    /** Unit {@code unit}'s trays' solid share at its last cycle (WP8; with WP7d's deposit). */
    double solidShare(long unit){var r=runs.get(unit);return r==null?0:r.share;}
    private final Map<Long,Run> runs=new TreeMap<>();
    /** Each port device's unit and station, from the ledger's running units. */
    private final Map<Long,Long> portUnits=new HashMap<>();
    /** A utility side's unit and the duty it serves. */
    private record Served(long unit,Utility utility) {}
    /**
     * Each running unit's utility sides, by their connection ({@link PhysicalFluidTopology#sideIdentity}): the sides whose heat
     * partner the column is, its condenser's water (C6b) and its reboiler's and pumparound coolers' utilities (W4).
     */
    private final Map<Long,Served> utilitySides=new HashMap<>();
    private Solves solves=Solves.NONE;
    /** Where this world's column solves go. */
    public void solves(Solves solves){this.solves=Objects.requireNonNull(solves);}
    /**
     * A running column's members' power (W5 of batch 2026-11-10-column-failure-modes, {@code MEMBER_POWER_NOTE.md}): at each
     * cycle a member books what it drew over the span that just ran, then says whether it has power for the next.
     */
    public interface Power {
        /** Whether machines need power (config {@code energy.machinesNeedPower}): without, nothing books and every member has power. */
        boolean needed();
        /** Fan side {@code side}'s bare tube, m². */
        double surface(long side);
        /** Fan side {@code side} ran its fans at {@code fans} of full speed until {@code tick}: books it; whether its store has power. */
        boolean fans(long side,double fans,long tick);
        /**
         * Pump {@code mover} ran at {@code share} of its rated duty until {@code tick}: books its rated shaft power on the
         * liquid it pumps times the share on the train or store. {@code volumeFlow} is the casing's suction volume flow, m³/s:
         * its equal share of the loop's modeled circulation among the loop's parallel casings ({@link #pumps}), or NaN when the
         * column has no estimate. {@code density} is the loop's organic suction liquid's, kg/m³ ({@code Run.pumpDensities}),
         * or NaN with none: the rating's design water then. Returns whether its driver gives power for the next cycle.
         */
        boolean pump(long mover,double share,double volumeFlow,double density,long tick);
        /** No power to book: every member runs free, as before W5. */
        Power NONE=new Power(){public boolean needed(){return false;}public double surface(long side){return 0;}public boolean fans(long side,double fans,long tick){return true;}public boolean pump(long mover,double share,double volumeFlow,double density,long tick){return true;}};
    }
    private Power power=Power.NONE;
    /** Where this world's column members draw their power. */
    public void power(Power power){this.power=Objects.requireNonNull(power);}
    /**
     * The boiler units that cool pumparounds (steam generation batch, plan section 3.5, WP6): a kettle in steam service whose
     * tube side the column holds. Its shell is a boiler unit, no node of any island, standing in the pumparound's utility sides
     * as a cooler's water side does; the column owes it the pumparound's duty through the pair's heat in transit, and the unit
     * takes it at its own cycle ({@link #owed}, {@link #taken}).
     */
    public interface Kettles {
        /** Whether registered device {@code device} is a boiler unit's drum. */
        boolean boiler(long device);
        /** Boiler {@code boiler}'s next cycle not yet run, online tick; {@link Long#MAX_VALUE} where it has no run. */
        long nextCycle(long boiler);
        /** No boiler units: every utility side is an island's. */
        Kettles NONE=new Kettles(){public boolean boiler(long device){return false;}public long nextCycle(long boiler){return Long.MAX_VALUE;}};
    }
    private Kettles kettles=Kettles.NONE;
    /** Where this world's columns find the boiler units on their pumparounds. */
    public void kettles(Kettles kettles){this.kettles=Objects.requireNonNull(kettles);}
    /** The walls' switches and time scales (config {@code corrosion.*}, {@code erosion.*}, {@code fouling.*}), read at each cycle. */
    private java.util.function.Supplier<Integrity.Settings> integrity=()->Integrity.Settings.DEFAULT;
    /** The corrosion standard of a compound list, or null where it cannot be built: no corrosion part (WP8). */
    private java.util.function.Function<List<String>,com.wormzjl.icheme.science.integrity.CorrosionStandard> standards=list->null;
    /** Where this world's columns read the walls' settings and the corrosion standard of the network's list (WP8). */
    public void wear(java.util.function.Supplier<Integrity.Settings> settings,java.util.function.Function<List<String>,com.wormzjl.icheme.science.integrity.CorrosionStandard> standards) {
        this.integrity=Objects.requireNonNull(settings);this.standards=Objects.requireNonNull(standards);
    }

    /** Process time against online time: the coordinator's ({@link IslandCoordinator#time}). */
    private SimulationTime time(){return coordinator.time();}
    /** The process seconds one column cycle advances. */
    private double cycleSeconds(){return time().seconds(CYCLE_TICKS);}
    /**
     * The fence L, online ticks (batch 2026-11-23-column-fence-lag; owner D1, form A: none): a port's or a utility side's slice
     * reads the column as of its start less this, a cycle reads its outlets' and sides' bookings as of its tick less this, and
     * a cycle's new plans wake their islands this far after it. The one quantity every read and wait of the run takes. At 0 a
     * slice reads the column as of its own start and waits ({@link #ready}) until the run has cycled past it, and a cycle waits
     * ({@link #portsThrough}) until every port's and side's island is through its tick: the lag of a read is one cycle plus
     * how late its island is, and every read stays dated by ticks. The batch still keeps its own ({@code Stills.FENCE_TICKS}).
     */
    long fence(){return 0;}
    /** The process seconds of its rate that an inlet aims to hold in its account. */
    double inletAimSeconds(){return INLET_AIM_CYCLES*cycleSeconds();}
    /** The process seconds of its make that a product is buffered for: what its outlet aims at half of, and its room. */
    double bufferSeconds(){return BUFFER_CYCLES*cycleSeconds();}
    double condenserHoldSeconds(){return CONDENSER_HOLD_CYCLES*cycleSeconds();}

    public ColumnOperation(WorldTopologyLedger topology,PhysicalRegistry registry,IslandCoordinator coordinator,List<String> axis,double[] weights) {
        this(topology,registry,coordinator,axis,weights,new TagModel(List.of(),new double[0][],weights,new boolean[0][],nan(weights.length)),null);
    }
    /** The running columns of the world model {@code world}: its list, its molar masses and its tag axis (WP7a). */
    public ColumnOperation(WorldTopologyLedger topology,PhysicalRegistry registry,IslandCoordinator coordinator,FluidThermodynamics world) {
        this(topology,registry,coordinator,world.components(),world.molecularWeights(),world.tagModel(),world);
    }
    private ColumnOperation(WorldTopologyLedger topology,PhysicalRegistry registry,IslandCoordinator coordinator,List<String> axis,double[] weights,TagModel tags,FluidThermodynamics thermo) {
        this.thermo=thermo;
        this.bottomRecords=thermo==null||thermo.catalog()==null?List.of():thermo.catalog().reactions().stream().filter(x->x.sites().contains(com.wormzjl.icheme.science.reaction.Reaction.Site.COLUMN_BOTTOM)).toList();
        this.topology=Objects.requireNonNull(topology);this.registry=Objects.requireNonNull(registry);this.coordinator=Objects.requireNonNull(coordinator);this.weights=weights.clone();this.axis=List.copyOf(axis);if(axis.size()!=weights.length)throw new IllegalArgumentException("One weight per component");
        this.tags=Objects.requireNonNull(tags);if(tags.carrierCount()!=axis.size())throw new IllegalArgumentException("A tag axis on the column's list");
        refresh();
    }
    private static double[] nan(int n){var out=new double[n];Arrays.fill(out,Double.NaN);return out;}
    /**
     * Per compound of the list whether the thermal cracking law's products leave a column's bottom with the off-gas (T3
     * stage 3): the law's gas compounds and hydrogen sulfide; none without a cracking plan.
     */
    private boolean[] crackingGases() {
        var out=new boolean[axis.size()];var plan=tags.cracking();if(plan==null)return out;
        for(var g:plan.table().law().gas()){int i=axis.indexOf(g.compound());if(i>=0)out[i]=true;}
        int h=axis.indexOf(com.wormzjl.icheme.science.solute.CrackingPlan.HYDROGEN_SULFIDE);if(h>=0)out[h]=true;
        return out;
    }
    /** Whether this operation carries tags (WP7a): its axis has tag records. */
    private boolean tagged(){return tags.tagCount()>0;}
    /** {@code set}'s kilograms by tag id, times {@code sign}, for the ledger ({@link WorldTopologyLedger#converted}). */
    private Map<String,Double> byId(TagSet set,int sign){var out=new TreeMap<String,Double>();for(int t=0;t<set.tags();t++){double kg=set.total(t);if(kg!=0)out.merge(tags.tags().get(t).id(),sign*kg,Double::sum);}return out;}
    /** {@code a} less {@code b} on the world tag axis: an account's row keeps its sign, every other row is never below 0. */
    private TagSet less(TagSet a,TagSet b){return tags.adopt(tags.less(a.kg(),b.kg()));}
    /** {@code set} times {@code share} on the world tag axis. */
    private TagSet times(TagSet set,double share){var kg=set.kg();for(var row:kg)for(int c=0;c<row.length;c++)row[c]*=share;return tags.adopt(kg);}
    /** No tags on the world tag axis. */
    private TagSet none(){return tags.adopt(new double[tags.tagCount()][]);}

    /**
     * Stops unit {@code unit} (plan 4.1): one queued event ({@code submit}) releases what it holds and takes its ports out.
     * The unit runs until that event commits ({@link #committed}): its ports stand in their islands until then, and what
     * they take and give is booked. With {@code leaves} (the column was dismantled) its unit then goes, its accounts booked
     * as destroyed. A Start still queued goes first: the event queues behind it. A stop already queued has left nothing to
     * edit, and only takes {@code leaves} on. Every account stays with the unit otherwise.
     */
    public void stop(long unit,boolean leaves,java.util.function.Consumer<List<WorldTopologyLedger.Edit>> submit) {
        var u=topology.column(unit);if(u==null)return;
        if(leaves&&!u.leaving())topology.column(u=u.leave());
        // Its gas space keeps its gas, held, until a Start joins it again; it goes with a column that leaves.
        var edits=new ArrayList<WorldTopologyLedger.Edit>();var space=u.vessel()==0?null:registry.registrations().get(u.vessel());
        if(space!=null&&leaves)edits.add(new WorldTopologyLedger.Edit(u.vessel(),null));
        if(!u.running()){if(leaves){if(!edits.isEmpty())submit.accept(edits);topology.column(explicit(u,tags));topology.removeColumn(unit);}return;}
        if(space!=null&&!leaves&&!space.device().held())edits.add(new WorldTopologyLedger.Edit(u.vessel(),new WorldTopologyLedger.Registration(space.device().withHeld(true),space.spec(),Math.addExact(space.revision(),1))));
        for(var s:u.stations())if(s.device()!=0&&registry.registrations().containsKey(s.device()))edits.add(new WorldTopologyLedger.Edit(s.device(),null));
        for(var r:registry.registrations().values())if(r.device().suspendedBy()==unit)
            edits.add(new WorldTopologyLedger.Edit(r.device().id(),new WorldTopologyLedger.Registration(r.device().withSuspendedBy(0),r.spec(),Math.addExact(r.revision(),1))));
        if(!edits.isEmpty())submit.accept(edits);
        if(!standing(u))stopped(u);
    }
    /** A queued repair or cleaning of a column unit (WP8). */
    private record Request(long unit,java.util.function.Consumer<Integrity.Outcome> reply) {}
    private final ArrayDeque<Request> requests=new ArrayDeque<>();
    /**
     * Queues the Equipment Constructor's repair of column unit {@code unit} (WP8, plan sections 10 and 13.1): an engine event
     * applied at the next tick drain ({@link #apply}). {@link Integrity.Outcome#NOT_IDLE} while it runs,
     * {@link Integrity.Outcome#NOTHING_TO_REPAIR} with no wall lost (or no such unit), else its wall is new
     * ({@link Integrity.Outcome#REPAIRED}). No item.
     */
    public void queueRepair(long unit,java.util.function.Consumer<Integrity.Outcome> reply){requests.add(new Request(unit,Objects.requireNonNull(reply)));}
    public boolean hasEvents(){return !requests.isEmpty();}
    /** Applies the queued repairs, each answered once. A stopped unit has no run: nothing else changes. */
    public void apply() {
        while(!requests.isEmpty()) {
            var q=requests.poll();var u=topology.column(q.unit());Integrity.Outcome outcome;
            if(u==null)outcome=Integrity.Outcome.NOTHING_TO_REPAIR;
            else if(u.running())outcome=Integrity.Outcome.NOT_IDLE;
            else if(u.wallLoss()>0){topology.column(u.withWear(u.trayFouling(),0));outcome=Integrity.Outcome.REPAIRED;}
            else outcome=Integrity.Outcome.NOTHING_TO_REPAIR;
            if(u!=null&&outcome==Integrity.Outcome.REPAIRED)
                com.wormzjl.icheme.IChemE.LOGGER.info("column status={} master={},{},{} unit={}",outcome,u.master().x(),u.master().y(),u.master().z(),u.id());
            q.reply().accept(outcome);
        }
    }
    /** An event committed: a running unit whose ports have all left stops. */
    public void committed() {
        for(var u:List.copyOf(topology.columns().values()))if(u.running()&&!standing(u))stopped(u);
    }
    /** Whether a port of {@code u} stands in its island, or a queued event still places or removes one. */
    private boolean standing(ColumnUnit u) {
        for(var s:u.stations())if(s.device()!=0&&(topology.active().containsKey(s.device())||topology.queued(s.device())))return true;
        return false;
    }
    private void stopped(ColumnUnit u) {
        topology.column(u.withStations(false,u.stations().stream().map(s->s.withDevice(0)).toList()));
        if(u.leaving()){topology.column(explicit(topology.column(u.id()),tags));topology.removeColumn(u.id());}
        refresh();
        com.wormzjl.icheme.IChemE.LOGGER.info("column status=STOPPED master={},{},{} unit={}",u.master().x(),u.master().y(),u.master().z(),u.id());
    }
    /** Reads the ledger's running units again: after a Start, a Stop, a load. A unit that stopped forgets its state. */
    public void refresh() {
        var units=topology.columns();portUnits.clear();var left=new HashSet<>(utilitySides.keySet());utilitySides.clear();
        runs.keySet().removeIf(id->{var u=units.get(id);return u==null||!u.running();});
        for(var u:units.values()) {
            if(!u.running())continue;
            runs.computeIfAbsent(u.id(),id->restore(u));
            for(var s:u.stations())if(s.device()!=0)portUnits.put(s.device(),u.id());
            if(u.vessel()!=0)portUnits.put(u.vessel(),u.id());
            for(var utility:utilities(u))for(long side:sideList(u,utility))utilitySides.put(PhysicalFluidTopology.sideIdentity(side),new Served(u.id(),utility));
        }
        // A side no running unit holds any more is owed nothing from now on: its island, which may rest on the duty it was
        // handed, solves against that, and the next unit that holds it is compared with nothing handed.
        left.removeAll(utilitySides.keySet());
        for(long id:left) {
            long side=id-PhysicalFluidTopology.sideIdentity(0);Long island=registry.owner(side);if(island==null)continue;
            coordinator.portRead(island,side,0);coordinator.portWake(island,coordinator.now());reweigh(side);
        }
        // What a certified neighbour may replay to follows its unit's run ({@link #replayThrough}), which begins or ends here.
        for(var r:runs.values())reweigh(r);
        schedule();
    }
    /**
     * A running unit's run: its saved engine state where it holds one this world can use (the network's axis, an outlet for
     * every product), so a reload takes no solve; otherwise a start. The cycles keep the grid of every unit ({@link PortAccounts#cycleAfter}).
     */
    private Run restore(ColumnUnit u) {
        var r=new Run(u.id(),PortAccounts.cycleAfter(coordinator.now()));var s=u.state();
        if(s==null||!s.table().axis().equals(axis)||missingStation(u,s.table())!=null)return r;
        r.table=s.table();r.enthalpy=s.enthalpy();r.tableTick=s.tableTick();r.applied=s.applied();r.solvedCondenser=s.solvedCondenser();publish(r,List.of(),null);
        r.lastSolve=s.tableTick();r.probes=s.probes();r.rebuildProbes=s.probes()==null&&!s.table().unsolved()&&!s.table().absorber();
        // The draw curves are not saved (D6): a unit whose pumparounds have cooler sides solves once to sample them.
        for(var utility:utilities(u))if(utility.kind()==Utility.Kind.PUMPAROUND&&!sideList(u,utility).isEmpty())r.rebuildProbes=true;
        long last=Long.MIN_VALUE;
        for(var l:s.levels()){r.levels.computeIfAbsent(l.device(),d->new ArrayDeque<>()).addLast(new Level(l.tick(),l.held(),l.rate(),l.molarMass()));last=Math.max(last,l.tick());}
        // Each cycle logs its levels, so the last one's tick says which cycle is next: one that was due when the world was saved runs.
        if(last!=Long.MIN_VALUE)r.nextCycle=PortAccounts.cycleAt(last+CYCLE_TICKS);
        for(var c:s.credits())r.credits.computeIfAbsent(c.device(),d->new ArrayDeque<>()).addLast(new Credit(c.tick(),c.product(),c.solids(),AccountTags.onAxis(c.tags(),tags)));
        return r;
    }
    /**
     * A unit's engine state into the ledger after each cycle, so a save carries it: the windows older than the plans can still
     * read are dropped. A port's plan reads its log as of its slice start less the fence ({@link #inletPlan},
     * {@link #outletPlan}), and a held island's next slice starts at its committed tick however far the cycles ran on past
     * it ({@link IslandCoordinator#through}), so each port's log is kept back to its island's committed tick too
     * ({@link #readFrom}): a late job reads what a prompt one would have (batch 2026-11-24-test-world-desalter, (n1)).
     */
    private void save(Run r) {
        var u=topology.column(r.unit);if(u==null||!u.running())return;
        // Trimmed with or without a table: a resting island plans nothing, so no plan's read drops what is older for it.
        long through=r.nextCycle-fence()-KEEP_TICKS;
        for(var e:r.levels.entrySet())asOf(e.getValue(),Level::tick,Math.min(through,readFrom(e.getKey())));
        for(var e:r.credits.entrySet())asOf(e.getValue(),Credit::tick,Math.min(through,readFrom(e.getKey())));
        if(r.table==null){if(u.state()!=null)topology.column(u.withState(null));return;}
        var levels=new ArrayList<ColumnUnit.State.Level>();
        for(var e:new TreeMap<>(r.levels).entrySet()){for(var l:e.getValue())levels.add(new ColumnUnit.State.Level(e.getKey(),l.tick(),l.held(),l.rate(),l.molarMass()));}
        var credits=new ArrayList<ColumnUnit.State.Credit>();
        for(var e:new TreeMap<>(r.credits).entrySet()){for(var c:e.getValue())credits.add(new ColumnUnit.State.Credit(e.getKey(),c.tick(),c.product(),c.solids(),c.tags()==null?null:AccountTags.of(c.tags(),null,tags)));}
        topology.column(u.withState(new ColumnUnit.State(r.table,r.enthalpy,r.tableTick,r.applied,r.solvedCondenser,levels,credits,r.probes)));
    }
    /** The tick port {@code device}'s next plan reads its log as of: its island's committed tick, less the fence; none for a port no island holds. */
    private long readFrom(long device) {
        Long owner=registry.owner(device);var island=owner==null?null:coordinator.islands.get(owner);
        return island==null?Long.MAX_VALUE:island.clock.committedTick()-fence();
    }
    /** The run of unit {@code unit}, or null. */
    Run run(long unit){return runs.get(unit);}
    /** The last booked speed of a powered air-condenser bank held by this column. */
    double fanSpeed(long unit,long side) {
        var run=runs.get(unit);
        return run==null||run.unpoweredFans.contains(side)||!Double.isFinite(run.fans)?0:run.fans;
    }
    /** The status line of unit {@code unit}: its run's, or STOPPED; with the cooling water its valves pass (U2). */
    public String status(long unit){var r=runs.get(unit);return r==null?"STOPPED":r.status+water(topology.column(unit));}
    /**
     * The cooling water a column's valves pass, for its status (U2): their flow targets as their islands last committed them,
     * kg/s, and the water's regulated outlet, the inlet as read there plus its range under the ceiling, °C; empty where the
     * column sets no valve. A presentation read: it moves no island.
     */
    private String water(ColumnUnit u) {
        if(u==null)return "";
        double flow=0,outlet=Double.NaN,ceiling=Math.max(1,condenserTemperature(u)-APPROACH_KELVIN);int set=0;
        for(long side:sides(u,Utility.CONDENSER)) {
            long id=PhysicalFluidTopology.sideIdentity(side);var operation=coordinator.operation(id);
            Long valveOwner=operation==null||!operation.column()?null:registry.owner(operation.valve()),sideOwner=registry.owner(side);
            if(valveOwner==null||sideOwner==null)continue;
            var graph=coordinator.presentation(valveOwner).graph();
            for(var pipe:graph.pipes())if(pipe.control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve law
                    &&law.source()==com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW&&graph.reservoirs().get(pipe.first()).id()==operation.valve())flow+=law.massTarget();
            var sideGraph=coordinator.presentation(sideOwner).graph();
            for(var pipe:sideGraph.pipes())if(pipe.id()==id)outlet=Math.min(sideGraph.reservoirs().get(pipe.first()).state().temperature()+operation.rise(),ceiling);
            set++;
        }
        return set==0?"":String.format(Locale.ROOT,flow>=10?"; cooling water %.0f kg/s, out at %.1f °C":"; cooling water %.3g kg/s, out at %.1f °C",flow,outlet-273.15);
    }
    /** The last cycle of unit {@code unit}, or null. */
    public ColumnCycle.Step last(long unit){var r=runs.get(unit);return r==null?null:r.last;}
    /**
     * The Operation tab's view of unit {@code unit} at online tick {@code now} (C7, plan section 13): a read of its run's last
     * cycle and table, no solve. Each port's rate over that cycle and its set or expected rate; its temperature (the
     * table's; the feed's moved along the table's slope to the enthalpy taken), the pressure its port holds, and its account
     * against its aim (an inlet: 30 s of its set rate; an outlet: its buffer of design production);
     * the duties booked over the cycle against the table's at the set feed, a pumparound's against its set point's (L2 of
     * batch 2026-11-17-column-cold-feed: the duty the cycle asks of its cooler). Null where the ledger has no such unit.
     */
    OperationView view(long unit,long now) {
        return view(unit,now,null,0);
    }

    /** As above, beside the column's own design {@code design} at {@code diameter} m. */
    OperationView view(long unit,long now,@Nullable ColumnOperatingPoint design,double diameter) {
        var u=topology.column(unit);if(u==null)return null;
        var r=u.running()?runs.get(unit):null;var saved=u.setpoints();var set=setpoints(u);
        var trays=OperationView.Trays.design(design==null?null:design.hydraulicsAt(diameter));
        if(r==null)return new OperationView(OperationView.Phase.STOPPED,List.of(),0,null,
                "STOPPED",false,true,saved,null,List.of(),List.of(),null,trays,wear(u,(Run)null));
        var t=r.table;var step=r.last!=null&&!r.last.tripped()?r.last:null;
        var bookedTable=step==null?null:r.lastTable;
        double seconds=r.lastSeconds;
        // The cycle demands its inlets at the accepted set points (W2); the view shows the requested ones beside them where they differ.
        var demanded=running(u,t);var accepted=t!=null&&!absorber(u)&&set.intensivelyDiffers(t.reference().setpoints())?demanded:null;
        var stations=new ArrayList<>(u.stations());stations.removeIf(s->at(u,s)==0);stations.sort(Comparator.comparing((ColumnUnit.Station s)->s.port()).thenComparingInt(ColumnUnit.Station::index));
        var streams=new ArrayList<OperationView.Stream>();
        var compositions=new ArrayList<OperationView.Composition>();
        // An absorber's gas has no set, so neither its row nor its products' name a target.
        boolean absorber=absorber(u);
        double[][] referenceProducts=t==null||absorber?null:referenceProducts(t);
        // The ejector's motive steam leaves with the products too, the sour water above all: in their buffers and what they are expected to give.
        double[] buffers=t==null?null:buffers(u,t);double motiveRate=motiveRate(u);double[][] ejected=t!=null&&motiveRate>0?t.motive(water(motiveRate)):null;
        int water=axis.indexOf(SplitTable.WATER);
        double[] steamTargets=set.steamPerFeed(),drawTargets=set.drawsPerFeed(),steamDemand=demanded.steamPerFeed();
        OperationView.Ejector ejector=null;
        for(var s:stations) {
            boolean spaced=s.device()==0;
            // The ejector's steam is no stream of the column's balance table: it reads in the ejector's own.
            if(s.port()==Port.MOTIVE) {
                double steam=step==null?Double.NaN:step.motive().total()/seconds,massRate=step==null?Double.NaN:mass(step.motive().moles())/seconds;
                ejector=new OperationView.Ejector(r.probes==null?Double.NaN:r.probes.topPressure(),com.wormzjl.icheme.science.machine.SteamEjector.RATED_DISCHARGE,arriving(s),massRate,steam);
                var nozzle=nozzleComposition(u,s);
                compositions.add(nozzle!=null?nozzle:cycleComposition(s,step==null?null:step.motive(),step,bookedTable,steam,massRate));
                continue;
            }
            double held=Double.NaN,pressure=portPressure(u,r,s);
            double target=Double.NaN,targetMass=Double.NaN;
            Account actual=null;
            int product=t==null||s.port().inlet()?-1:t.product(s.port(),s.index());
            if(s.port().inlet()) {
                boolean feed=s.port()==Port.FEED;
                if(absorber) {
                    if(step!=null)actual=feed?step.feed():step.solvent();
                    double each=feed?0:solventMolarMass(t,s.account());
                    if(!feed)targetMass=set.solventFlow();
                    if(each>0){target=targetMass/each;if(target>0)held=s.account().total()/(inletAimSeconds()*target);}
                } else {
                if(step!=null)actual=feed?step.feed():s.index()<step.steam().size()?step.steam().get(s.index()):null;
                double aim=inletAimSeconds()*(feed?demanded.feedRate():s.index()<steamDemand.length?demanded.feedRate()*steamDemand[s.index()]:0);
                if(aim>0)held=s.account().total()/aim;
                if(feed) {
                    target=set.feedRate();
                    targetMass=target==0?0:target*designFeedMolarMass(design,saved);
                } else if(s.index()<steamTargets.length) {
                    target=set.feedRate()*steamTargets[s.index()];
                    targetMass=target==0?0:water<0?Double.NaN:target*weights[water];
                }
                }
            } else {
                int bookedProduct=bookedTable==null?-1:bookedTable.product(s.port(),s.index());
                if(bookedProduct>=0)actual=step.products().get(bookedProduct);
                if(product>=0&&!spaced) {
                    double capacity=Math.max(buffers[product],r.capacities.getOrDefault(s.device(),0.0));
                    if(capacity>0)held=s.account().total()/capacity;
                }
                if(s.port()==Port.DRAW) {
                    if(s.index()<drawTargets.length) {
                        target=set.feedRate()*drawTargets[s.index()];
                        targetMass=target==0?0:product<0?Double.NaN:target*molar(referenceProducts[product]);
                        if(target>0&&targetMass==0)targetMass=Double.NaN;
                    }
                } else if(referenceProducts!=null) {
                    target=product<0?0:set.feedRate()*Arrays.stream(referenceProducts[product]).sum();
                    targetMass=product<0?0:set.feedRate()*mass(referenceProducts[product]);
                    if(product>=0&&ejected!=null){target+=Arrays.stream(ejected[product]).sum();targetMass+=mass(ejected[product]);}
                }
            }
            boolean absentProduct=!s.port().inlet()&&step!=null&&actual==null;
            double rate=actual!=null?actual.total()/seconds:absentProduct?0:Double.NaN;
            double massRate=actual!=null?mass(actual.moles())/seconds:absentProduct?0:Double.NaN;
            double temperature=portTemperature(t,s.port(),s.index(),product,actual);
            streams.add(new OperationView.Stream(s.port(),s.index(),rate,massRate,target,targetMass,temperature,pressure,held));
            var nozzle=nozzleComposition(u,s);
            if(nozzle!=null&&!nozzle.fractions().isEmpty())compositions.add(nozzle);
            else {
                var cycle=cycleComposition(s,actual,step,bookedTable,rate,massRate);
                compositions.add(nozzle!=null&&cycle.fractions().isEmpty()?nozzle:cycle);
            }
        }
        for(int j=0,n=set.pumparoundsPerFeed().length;j<n;j++) {
            var draw=j<r.pumparoundCompositions.size()?r.pumparoundCompositions.get(j)
                    :new OperationView.Composition(OperationView.CompositionKind.PUMPAROUND_DRAW,j,List.of());
            var returning=pumparoundReturn(u,r,draw);
            var circulation=returning.state();
            var drawState=draw.state();
            if(circulation!=null&&drawState!=null) {
                var stated=new OperationView.StreamState(drawState.temperature(),drawState.pressure(),drawState.source(),drawState.phases(),
                        circulation.molarFlow(),circulation.massFlow());
                draw=new OperationView.Composition(draw.kind(),draw.index(),draw.fractions(),stated);
            }
            compositions.add(draw);
            compositions.add(returning);
        }
        var duties=new ArrayList<com.wormzjl.icheme.science.plant.column.OperationView.Duty>();
        if(t!=null&&!absorber) {
            double f=set.feedRate();
            duties.add(new com.wormzjl.icheme.science.plant.column.OperationView.Duty(com.wormzjl.icheme.science.plant.column.OperationView.DutyKind.CONDENSER,0,step==null?0:step.condenser()/seconds,t.condenserPerFeed()*f+(step==null?0:step.motiveDuty()/seconds)));
            if(set.reboilerPerFeed()!=0)duties.add(new com.wormzjl.icheme.science.plant.column.OperationView.Duty(com.wormzjl.icheme.science.plant.column.OperationView.DutyKind.REBOILER,0,step==null?0:step.reboiler()/seconds,t.reboilerPerFeed()*f));
            var pa=demanded.pumparoundsPerFeed();
            for(int j=0;j<pa.length;j++)duties.add(new com.wormzjl.icheme.science.plant.column.OperationView.Duty(com.wormzjl.icheme.science.plant.column.OperationView.DutyKind.PUMPAROUND,j,
                    step==null||j>=step.pumparounds().length?0:step.pumparounds()[j]/seconds,pa[j]*f));
            // An air condenser's fans (U2): their power at the last cycle, and at the set feed, for the electricity network to come.
            double atSet=t.fans(u.airSurface(),f);
            if(!Double.isNaN(atSet))duties.add(new com.wormzjl.icheme.science.plant.column.OperationView.Duty(com.wormzjl.icheme.science.plant.column.OperationView.DutyKind.FANS,0,
                    step==null||Double.isNaN(r.fanPower)?0:r.fanPower,com.wormzjl.icheme.science.equipment.HeatSides.fanPower(u.airSurface(),atSet)));
        }
        var route=r.solvedBy==null?OperationView.Solve.Route.RESTORED:r.warm?OperationView.Solve.Route.WARM:OperationView.Solve.Route.COLD;
        var solve=t==null||t.untreated()?null:new OperationView.Solve(r.solvedBy,route,SimulationTime.playSeconds(Math.max(0,now-r.applied)));
        if(t!=null&&t.flood().known()&&step!=null&&!step.passing()) {
            double taken=step.feedMoles()/seconds;
            trays=trays.withActual(drop(t,taken),t.flood().fraction(taken)/r.lastTrayCapacity,t.trayNumber(t.flood().tray()));
        }
        var air=u.airSurface()>0?new OperationView.AirCondenser(
                bookedTable==null?Double.NaN:step.condenser()*(1-bookedTable.waterShare())/seconds):null;
        return new OperationView(r.phase,r.conditions,step==null?0:step.alpha(),
                r.pending==null?null:r.pending.trigger,r.status+water(u),true,true,saved,accepted,streams,duties,solve,trays,wear(u,r),
                compositions,air,ejector).withReactions(r.sourPh,bottom(r)).withWater(t!=null&&t.solvent()!=null);
    }

    /**
     * The contents of unit {@code unit}'s streams on {@code axis} (the owner's 2026-11-22 "show the whole stream content below
     * the composition"): each stream's last cycle, an inlet's as the cycle took it (what it holds between two cycles is often
     * nothing; read only before the first), a product's its newest credit; the whole stream's readings ({@code StockContents.of},
     * salt in mg of sodium chloride per kg of oil) and each carrier's own tags. On water trays every liquid is an aqueous one and
     * reads as free water; else the sour water alone, which reads the column's sour pH. An absorber's gases have no port of their
     * own and read none, as a vessel's gas nozzle does. A read of cached cycle data on the presentation bucket: no flash, no
     * solve. Empty where the column does not run or states no tags.
     */
    List<OperationView.Tagged> contents(long unit,com.wormzjl.icheme.science.solute.StockContents.Axis axis) {
        var u=topology.column(unit);var r=u==null||!u.running()?null:runs.get(unit);
        if(r==null||axis.tags().carrierCount()!=this.axis.size()||axis.tags().tagCount()!=tags.tagCount())return List.of();
        var stations=new ArrayList<>(u.stations());stations.removeIf(s->s.device()==0);stations.sort(Comparator.comparing((ColumnUnit.Station s)->s.port()).thenComparingInt(ColumnUnit.Station::index));
        var out=new ArrayList<OperationView.Tagged>();boolean watery=trays(r.table)!=null;
        for(var s:stations) {
            TagSet held;double[] moles;
            if(s.port()==Port.FEED||s.port()==Port.SOLVENT) {
                var took=r.took.get(s.device());
                held=took==null?tagsOf(s):took.tags();moles=took==null?s.account().moles():took.moles();
            } else if(!s.port().inlet()) {
                var log=r.credits.get(s.device());var last=log==null?null:log.peekLast();
                if(last==null||last.tags()==null)continue;
                held=last.tags();moles=last.product().moles();
            } else continue;
            var tagged=tagged(axis,OperationView.CompositionKind.of(s.port()),s.index(),held,moles,s.port()==Port.SOUR_WATER||watery&&!s.port().gas(),s.port()==Port.SOUR_WATER?r.sourPh:Double.NaN);
            if(tagged!=null&&out.size()<OperationView.MAX_TAGGED)out.add(tagged);
        }
        return out;
    }
    /**
     * A stream of {@code moles} holding {@code held} as a view's contents; null where it reads nothing. An aqueous one
     * ({@code free}: the sour water, a liquid of water trays) holds free water: its water is the free water's and its pH is
     * {@code ph} (NaN: none). Every other stream (the off gas's water vapour and its molecular acid among them) passes none.
     */
    private OperationView.@Nullable Tagged tagged(com.wormzjl.icheme.science.solute.StockContents.Axis axis,OperationView.CompositionKind kind,int index,TagSet held,double[] moles,boolean free,double ph) {
        int water=axis.tags().water();var oil=new double[moles.length];double[] aqueous=null;
        for(int c=0;c<moles.length;c++)if(axis.oil()[c])oil[c]=Math.max(0,moles[c]);
        if(free){aqueous=new double[moles.length];aqueous[water]=Math.max(0,moles[water]);}
        var stock=new com.wormzjl.icheme.science.solute.StockContents.Stock(held,moles,oil,aqueous,ph);
        var reading=com.wormzjl.icheme.science.solute.StockContents.of(axis,stock);
        if(reading==null)return null;
        var carriers=new ArrayList<OperationView.Carrier>();
        for(var c:com.wormzjl.icheme.science.solute.StockContents.carriers(axis,stock)) {
            var shares=new ArrayList<OperationView.Share>();
            for(int t=0;t<axis.tags().tagCount()&&shares.size()<OperationView.MAX_TAGS;t++){double v=c.at(t);if(v>0&&Double.isFinite(v))shares.add(new OperationView.Share(axis.tags().tags().get(t).id(),v));}
            if(shares.isEmpty()||carriers.size()>=OperationView.MAX_CARRIERS)continue;
            int i=c.carrier();
            carriers.add(new OperationView.Carrier(this.axis.get(i),shares,i==water));
        }
        return new OperationView.Tagged(kind,index,reading,carriers);
    }

    /** The pressure of the line at inlet {@code station}'s boundary valve, Pa: before the valve, over the last accepted interval; NaN where nothing flows. */
    private double arriving(ColumnUnit.Station station){return before(station,true);}
    /** The same; without {@code flowing}, of a line at rest too. */
    private double before(ColumnUnit.Station station,boolean flowing) {
        Long owner=registry.owner(station.device());
        var result=owner==null?null:coordinator.lastResult(owner).orElse(null);
        if(result==null)return Double.NaN;
        var graph=result.graph();
        // The valve's compiled pipe leaves the node of its own identity, as the port plans read it; its own reading starts behind the valve.
        for(var pipe:graph.pipes())if(pipe.control() instanceof FlowControl.Valve&&graph.reservoirs().get(pipe.first()).id()==station.valve())
            return flowing&&flowingObservation(result,pipe.id(),true)==null?Double.NaN:positiveReading(graph.reservoirs().get(pipe.first()).state().pressure());
        return Double.NaN;
    }

    private @Nullable OperationView.Composition nozzleComposition(ColumnUnit u,ColumnUnit.Station station) {
        long node=at(u,station);Long owner=registry.owner(node);
        if(owner==null)return null;
        var result=coordinator.lastResult(owner).orElse(null);
        if(result==null||!(result.advancedSeconds()>0))return null;
        var graph=result.graph();
        OperationView.Composition zero=null;
        for(var pipe:graph.pipes()) {
            boolean first=graph.reservoirs().get(pipe.first()).id()==node;
            boolean second=graph.reservoirs().get(pipe.second()).id()==node;
            // A gas space's two nozzles are one node's: the gas comes by its bulk end and leaves by the other.
            if(!first&&!second||station.device()==0&&(first?pipe.firstPort():pipe.secondPort())==PassiveNetwork.PhasePort.BULK!=station.port().inlet())continue;
            boolean forward=station.port().inlet()?second:first;
            var transfer=bookedTransfer(result,pipe.id(),forward);
            if(transfer==null)continue;
            var reading=flowingObservation(result,pipe.id(),forward);
            var local=coordinator.model(owner);
            var sample=transferredComposition(OperationView.CompositionKind.of(station.port()),station.index(),local.components(),
                    local.molecularWeights(),transfer.phaseMoles(),reading==null?Double.NaN:reading.temperature(),
                    reading==null?Double.NaN:forward?reading.firstPressure():reading.secondPressure(),result.advancedSeconds());
            if(!sample.fractions().isEmpty())return sample;
            if(sample.state()!=null)zero=sample;
        }
        return zero;
    }

    private OperationView.Composition cycleComposition(ColumnUnit.Station station,@Nullable Account actual,
                                                        @Nullable ColumnCycle.Step step,@Nullable SplitTable table,
                                                        double molarFlow,double massFlow) {
        var kind=OperationView.CompositionKind.of(station.port());
        var fractions=actual==null?List.<OperationView.Fraction>of():fractions(axis,weights,actual.moles());
        if(fractions.isEmpty()&&(molarFlow!=0||massFlow!=0))return new OperationView.Composition(kind,station.index(),fractions);
        double temperature=Double.NaN,pressure=Double.NaN;
        if(table!=null&&actual!=null&&!fractions.isEmpty()) {
            if(station.port()==Port.FEED||step!=null&&step.passing()&&station.port()==Port.BOTTOMS) {
                temperature=table.reference().feedTemperature(actual.energy()/actual.total());
            } else if(station.port()==Port.SOLVENT) {
                temperature=portTemperature(table,Port.SOLVENT,0,-1,actual);
            } else if(station.port()==Port.STEAM) {
                var steam=table.reference().steamTemperatures();
                if(station.index()<steam.length)temperature=steam[station.index()];
            } else {
                int product=table.product(station.port(),station.index());
                if(product>=0) {
                    var booked=table.products().get(product);
                    temperature=booked.temperature();
                    pressure=booked.pressure();
                }
            }
        }
        var state=new OperationView.StreamState(positiveReading(temperature),positiveReading(pressure),
                OperationView.ReadingSource.COLUMN_CYCLE,List.of(),flowReading(molarFlow),flowReading(massFlow));
        return new OperationView.Composition(kind,station.index(),fractions,state);
    }

    static @Nullable PipeTransfer.Stream bookedTransfer(PassiveIntervalSolver.Result result,long pipe,boolean forward) {
        for(var transfer:result.pipeTransfers())if(transfer.pipeId()==pipe)return forward?transfer.forward():transfer.reverse();
        return null;
    }

    /** End-of-interval intensives apply only while the sampled direction is still flowing. */
    static @Nullable com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.PipeObservation flowingObservation(
            PassiveIntervalSolver.Result result,long pipe,boolean forward) {
        for(var reading:result.observations())if(reading.pipe()==pipe&&reading.flowing()
                &&(reading.massFlow()>0)==forward)return reading;
        return null;
    }

    /** Accepted directional transport, in the pipe transfer's organic/aqueous/vapor order and excluding solids. */
    static OperationView.Composition transferredComposition(OperationView.CompositionKind kind,int index,List<String> components,
            double[] weights,double[][] phaseMoles,double temperature,double pressure,double seconds) {
        double[] amounts=new double[weights.length];
        double[] phaseTotals=new double[phaseMoles.length],phaseMasses=new double[phaseMoles.length];
        for(int p=0;p<phaseMoles.length;p++)for(int c=0;c<weights.length;c++) {
            double n=phaseMoles[p][c];
            amounts[c]+=n;
            phaseTotals[p]+=n;
            phaseMasses[p]+=n*weights[c];
        }
        var fractions=fractions(components,weights,amounts);
        double total=Arrays.stream(phaseTotals).sum(),mass=Arrays.stream(phaseMasses).sum();
        double duration=seconds>0&&Double.isFinite(seconds)?seconds:Double.NaN;
        double molarFlow=flowReading(total/duration),massFlow=flowReading(mass/duration);
        if(fractions.isEmpty()) {
            if(molarFlow!=0||massFlow!=0)return new OperationView.Composition(kind,index,fractions);
            var state=new OperationView.StreamState(Double.NaN,Double.NaN,OperationView.ReadingSource.NOZZLE,List.of(),0,0);
            return new OperationView.Composition(kind,index,fractions,state);
        }
        var shares=new ArrayList<OperationView.PhaseShare>();
        OperationView.FluidPhase[] order={OperationView.FluidPhase.ORGANIC,OperationView.FluidPhase.AQUEOUS,OperationView.FluidPhase.VAPOR};
        for(int p=0;p<order.length;p++) {
            if(phaseTotals[p]>0)shares.add(new OperationView.PhaseShare(order[p],phaseTotals[p]/total,phaseMasses[p]/mass,
                    fractions(components,weights,phaseMoles[p])));
        }
        return new OperationView.Composition(kind,index,fractions,new OperationView.StreamState(positiveReading(temperature),
                positiveReading(pressure),OperationView.ReadingSource.NOZZLE,shares,molarFlow,massFlow));
    }

    private static double positiveReading(double value) {
        return value>0&&Double.isFinite(value)?value:Double.NaN;
    }

    private static double flowReading(double value) {
        return value>=0&&Double.isFinite(value)?value:Double.NaN;
    }

    /** Fluid-only fractions of a booked account or pipe transfer, in material-axis order. */
    static List<OperationView.Fraction> fractions(List<String> components,double[] weights,double[] moles) {
        double total=0;
        for(double n:moles)total+=n;
        double mass=PortAccounts.mass(weights,moles);
        if(!(total>0)||!(mass>0)||!Double.isFinite(total)||!Double.isFinite(mass))return List.of();
        var fractions=new ArrayList<OperationView.Fraction>();
        for(int c=0;c<moles.length;c++)if(moles[c]>0)
            fractions.add(new OperationView.Fraction(components.get(c),moles[c]/total,moles[c]*weights[c]/mass));
        return List.copyOf(fractions);
    }

    /** The accepted oil liquid at each draw tray. A prescribed duty has no independently tracked return stream. */
    private List<OperationView.Composition> pumparoundCompositions(@Nullable V3ColumnInspection inspection) {
        if(inspection==null)return List.of();
        var input=inspection.input();var basis=input.componentBasis();
        var samples=new ArrayList<OperationView.Composition>();
        for(var pa:input.pumparounds()) {
            var tray=inspection.nodes().get(pa.drawTray());
            var fractions=fractions(axis,weights,organicLiquid(tray,basis));
            var phases=fractions.isEmpty()?List.<OperationView.PhaseShare>of()
                    :List.of(new OperationView.PhaseShare(OperationView.FluidPhase.ORGANIC,1,1,fractions));
            var state=new OperationView.StreamState(tray.temperatureKelvin(),tray.pressurePascal(),OperationView.ReadingSource.SOLVED,phases);
            samples.add(new OperationView.Composition(OperationView.CompositionKind.PUMPAROUND_DRAW,samples.size(),fractions,state));
        }
        return List.copyOf(samples);
    }

    /**
     * The accepted organic liquid at {@code node}, mole fractions on the world axis with the free water left out (it settles
     * in the draw's or the receiver's boot and is not pumped with the oil); all zero where the node has no liquid. The one
     * reading the draw compositions and the pumps' suction densities share.
     */
    private double[] organicLiquid(V3ColumnInspection.Node node,com.wormzjl.icheme.science.column.v3.V3ComponentBasis basis) {
        var oil=new double[axis.size()];
        if(!(node.liquidMolPerSecond()>0))return oil;
        for(int c=0;c<basis.componentCount();c++) {
            int k=axis.indexOf(basis.componentId(c));
            if(k>=0&&!SplitTable.WATER.equals(axis.get(k)))oil[k]+=node.liquidFractions().get(c);
        }
        return oil;
    }

    /** A single cooler can report its modeled process outlet against the same draw the cooler used. */
    private OperationView.Composition pumparoundReturn(ColumnUnit unit,Run run,OperationView.Composition draw) {
        int index=draw.index();
        var kind=OperationView.CompositionKind.PUMPAROUND_RETURN;
        var sides=unit.utilities().pumparound(index);
        if(sides.size()==1&&index<run.curves.size()&&!draw.fractions().isEmpty()) {
            long side=sides.getFirst();
            var coupled=coordinator.coupled.get(PhysicalFluidTopology.sideIdentity(side));
            var outlet=coupled==null?null:coupled.columnOutlet;
            if(outlet!=null&&outlet.curve()==run.curves.get(index)
                    &&coupled.partner==PhysicalFluidTopology.sideIdentity(partnerOf(side))) {
                double molarMass=0;
                for(var fraction:draw.fractions())molarMass+=fraction.moleFraction()*weights[axis.indexOf(fraction.component())];
                var state=new OperationView.StreamState(outlet.temperature(),Double.NaN,OperationView.ReadingSource.COOLER_MODEL,List.of(),
                        flowReading(outlet.massFlow()/molarMass),outlet.massFlow());
                return new OperationView.Composition(kind,index,draw.fractions(),state);
            }
        }
        return new OperationView.Composition(kind,index,List.of());
    }

    /** The port temperature read by the display and by its instrument, from the accepted table and feed enthalpy. */
    private static double portTemperature(@Nullable SplitTable table,Port port,int index,int product,@Nullable Account actual) {
        if(table==null)return Double.NaN;
        if(port==Port.FEED)
            return table.reference().feedTemperature(actual!=null&&actual.total()>0?actual.energy()/actual.total():Double.NaN);
        if(port==Port.SOLVENT)
            return table.absorber()?table.reference().solvent().temperature(actual!=null&&actual.total()>0?actual.energy()/actual.total():Double.NaN):Double.NaN;
        if(port==Port.STEAM) {
            var steam=table.reference().steamTemperatures();
            return index<steam.length?steam[index]:Double.NaN;
        }
        return product>=0?table.products().get(product).temperature():Double.NaN;
    }

    /** Product component moles per mole of feed for the accepted table's reference composition and steam. */
    private double[][] referenceProducts(SplitTable table) {
        var pooled=table.reference().feedFractions();
        int water=axis.indexOf(SplitTable.WATER);
        if(water>=0)for(double ratio:table.reference().steamRatios())pooled[water]+=ratio;
        return table.split(pooled);
    }

    /**
     * The original design's feed, kg per mole its set points {@code set} count: the design's own moles, but where its trays hold water the
     * network's, whose gas is bound and which are fewer ({@link com.wormzjl.icheme.science.plant.column.Setpoints#of}). An absorber's
     * is its gas, which binds nothing. NaN when unavailable.
     */
    private double designFeedMolarMass(@Nullable ColumnOperatingPoint design,com.wormzjl.icheme.science.plant.column.Setpoints set) {
        if(design==null)return Double.NaN;
        double mass=0;
        for(int c=0;c<design.components().size();c++) {
            double rate=design.feed().get(c);
            if(rate==0)continue;
            int k=axis.indexOf(design.components().get(c));
            if(k<0)return Double.NaN;
            mass+=rate*weights[k];
        }
        return mass/(design.bindsGas()?set.designFeedRate():design.feedRate());
    }
    /**
     * The bottom's reaction site of {@code r}'s last cycle as the Operation page's Reactions table shows it (WP9 P3): its
     * residence time and each bottom record's share by its id, from the cycle's cached result (no solve); null where none ran.
     * A record that acts in both passes sums its shares (BottomSite.Result.share): the table shows at most all of it.
     */
    private com.wormzjl.icheme.science.plant.column.OperationView.Bottom bottom(Run r) {
        if(!(r.residence>0)||r.conversions==null)return null;
        var list=new ArrayList<com.wormzjl.icheme.science.plant.column.OperationView.Conversion>();
        // An amine's loss shows in its own solvent alone; there the crude's records show where they acted.
        var solvent=r.table==null?null:r.table.solvent();
        var amines=solvent==null?List.<WaterTrays.Amine>of():solvent.trays().held(r.table.reference().feedFractions());
        for(int i=0;i<Math.min(r.conversions.length,bottomRecords.size())&&list.size()<com.wormzjl.icheme.science.plant.column.OperationView.Bottom.MAX_RECORDS;i++)
            if(bottomRecords.get(i).law() instanceof com.wormzjl.icheme.science.reaction.Reaction.Degradation law?amines.stream().anyMatch(a->law.amine().equals(a.id())):amines.isEmpty()||r.conversions[i]>0)list.add(new com.wormzjl.icheme.science.plant.column.OperationView.Conversion(bottomRecords.get(i).id(),Double.isFinite(r.conversions[i])?Math.clamp(r.conversions[i],0,1):0));
        return new com.wormzjl.icheme.science.plant.column.OperationView.Bottom(r.residence,list);
    }
    /**
     * {@code u}'s trays and wall as its page shows them (WP8; WP7g, one wall): its facts, the wall left over its material's
     * allowance, the rate of its worst spot as {@code r}'s last cycle that took feed rated it, and that spot's attack (its
     * mechanism, wet and pH). A stopped column ({@code r} null) at no rate and no attack.
     */
    private com.wormzjl.icheme.science.plant.column.OperationView.Wear wear(ColumnUnit u,Run r) {
        double allowance=u.material().allowance(),left=allowance>0?Math.clamp(1-u.wallLoss()/allowance,0,1):0,rate=r==null?0:r.wallRate;
        boolean rated=r!=null&&Double.isFinite(rate)&&rate>0;
        return new com.wormzjl.icheme.science.plant.column.OperationView.Wear(u.trayFouling(),left,rated?rate:0,u.material(),rated?r.wallMechanism:null,rated&&r.wallWet,rated?r.wallPh:Double.NaN);
    }
    /** The role of a column's pressure drop channel, {@code differential_pressure} (W3.3). */
    public static final String DIFFERENTIAL="COLUMN:differential";
    record InstrumentSample(double value,long tick) {}
    ColumnUnit.Probes probes(com.wormzjl.icheme.science.column.v3.V3ColumnInspection accepted,SplitTable table){
        if(accepted==null)return null;
        // The cycle meters total feed, including feed water; V3's component vector is hydrocarbon-only.
        double feed=table.reference().alpha()*table.reference().setpoints().designFeedRate();
        if(!(feed>0))return null;
        // The reader a sheet's column calls too (WP8d, science/plant/column).
        var i=com.wormzjl.icheme.science.plant.column.ColumnPartsInput.inspected(accepted,axis,weights,SplitTable.WATER);if(i==null)return null;
        return new ColumnUnit.Probes(i.topPressure(),i.topTemperature(),i.bottomPressure(),i.bottomTemperature(),i.refluxPressure(),i.refluxTemperature(),i.refluxMass()/feed,i.vapourMass()/feed);
    }
    InstrumentSample instrument(long unit,String role,com.wormzjl.icheme.runtime.instrument.Sensor.Kind kind){
        var u=topology.column(unit);var r=runs.get(unit);if(u==null||r==null||r.table==null||r.last==null)return null;
        // An absorber's reflux nozzle is its solvent inlet, and its vapour outlet its off gas: no reflux and no overhead stand between.
        if(absorber(u)){if(role.equals("REFLUX"))role="COLUMN_PORT:SOLVENT:0";else if(role.startsWith("COLUMN_PORT:VAPOUR_OUTLET"))role="COLUMN_PORT:OFF_GAS:0";}
        // On a trip the cycle took nothing: flows read 0, pressures and temperatures stay the table's (W1.7).
        double value=Double.NaN;long tick=r.applied;
        if(role.equals(DIFFERENTIAL)){if(kind!=com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE)return null;value=drop(unit);}
        else if(role.startsWith("COLUMN:")){
            if(r.probes==null)return null;boolean bottom=role.endsWith("bottom");
            // An absorber's top is its gas space, and its bottom that and the trays' drop.
            if(u.vessel()!=0&&kind==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE)value=gasPressure(u)+(bottom?r.probes.bottomPressure()-r.probes.topPressure():0);
            else value=kind==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE?(bottom?r.probes.bottomPressure():r.probes.topPressure()):(bottom?r.probes.bottomTemperature():r.probes.topTemperature());
        }else if(role.equals("REFLUX")){
            if(r.probes==null)return null;
            if(kind==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE)value=r.probes.refluxPressure();
            else if(kind==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.TEMPERATURE)value=r.probes.refluxTemperature();
            else value=r.probes.refluxPerFeed()*r.last.feedMoles()/cycleSeconds();
        }else if(role.startsWith("COLUMN_PORT:")){
            var parts=role.split(":");int index=Integer.parseInt(parts[2]);
            if(parts[1].equals("VAPOUR_OUTLET")){
                if(r.probes==null)return null;
                if(kind==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE)value=r.probes.topPressure();else if(kind==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.TEMPERATURE)value=r.probes.topTemperature();
                else value=r.probes.vapourPerFeed()*r.last.feedMoles()/cycleSeconds();return Double.isFinite(value)?new InstrumentSample(value,tick):null;
            }
            Port port;try{port=Port.valueOf(parts[1]);}catch(IllegalArgumentException e){return null;}
            var station=u.station(port,index);if(!u.running()||station==null||at(u,station)==0)return null;
            if(kind==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE) {
                value=portPressure(u,r,station);
            } else if(kind==com.wormzjl.icheme.runtime.instrument.Sensor.Kind.TEMPERATURE) {
                int product=port.inlet()?-1:r.table.product(port,index);
                value=portTemperature(r.table,port,index,product,r.last.tripped()?null:port==Port.FEED?r.last.feed():port==Port.SOLVENT?r.last.solvent():null);
            }
            else {ColumnCycle.Account account=null;if(port==Port.FEED)account=r.last.feed();else if(port==Port.SOLVENT)account=r.last.solvent();else if(port==Port.STEAM&&index<r.last.steam().size())account=r.last.steam().get(index);else {int k=r.table.product(port,index);if(k>=0&&k<r.last.products().size())account=r.last.products().get(k);}if(account!=null)value=mass(account.moles())/cycleSeconds();}
        }
        return Double.isFinite(value)?new InstrumentSample(value,tick):null;
    }
    /** Installs a solved split table and its products' prices (J/mol per compound, one row per product) for unit {@code unit} (C5). */
    public void table(long unit,SplitTable table,double[][] enthalpy) {
        var r=runs.get(unit);if(r==null)return;
        if(enthalpy.length!=table.products().size())throw new IllegalArgumentException("One enthalpy row per product");
        var u=topology.column(unit);
        for(var p:table.products())if(u.station(p.port(),p.index())==null)throw new IllegalArgumentException("Product "+p.port()+" "+p.index()+" has no station");
        boolean first=!solved(r);
        r.table=table;r.enthalpy=ColumnSolve.copy(enthalpy);publish(r,List.of(),null);
        if(first)firstTable(r,u,table,null);
    }
    /** A port is moved where its stage pressure stands more than this off its registration's, Pa. */
    static final double MOVE_PASCAL=1;
    /**
     * The run's first table {@code table} (WP8 of batch 2026-11-27-port-lines-and-desalter-unit; the owner's "from the
     * start"): each port of {@code u} is to stand at its stage pressure, the table's drop at its own feed shared over the
     * trays ({@link PortConditions#pressure}); a port more than {@link #MOVE_PASCAL} off it waits in {@link Run#moves}.
     * Nothing where the table has no hydraulics, the unit no design or one tray: the ports keep the start's estimate. A product
     * a column under vacuum pumps out stands behind its pump, on the liquid {@code inspection} solved ({@link ProductDelivery}). The bottoms
     * stand under the liquid in the column's sump and skirt too ({@link ProductDelivery#sumpHead}); the start's estimate has none, for no liquid stands there yet.
     */
    private void firstTable(Run r,ColumnUnit u,SplitTable table,@Nullable V3ColumnInspection inspection) {
        var design=solves.design(u);var flood=table.flood();
        if(design==null||!flood.known()||design.stageCount()<2)return;
        double interval=flood.drop(1)/(design.stageCount()-1);
        if(!(interval>=0)||!Double.isFinite(interval))return;
        for(var s:u.stations()) {
            if(s.device()==0)continue;
            var registration=topology.latest().get(s.device());if(registration==null)continue;
            double density=productDensity(inspection,s.port(),s.index()),stage=PortConditions.pressure(design,interval,s.port(),s.index());
            if(s.port()==Port.BOTTOMS&&topology.structure(u.master()) instanceof WorldTopologyLedger.Structure built)stage+=ProductDelivery.sumpHead(built.shape(),registration.device().position().y()-u.master().y(),density);
            double target=ProductDelivery.pressure(u.members(),this::mover,s.port(),s.index(),stage,density);
            if(target>0&&Double.isFinite(target)&&Math.abs(target-registration.spec().pressure())>MOVE_PASCAL)r.moves.put(s.device(),target);
        }
    }
    /** The mover registered as {@code id}, or null. */
    private @Nullable FlowControl.Mover mover(long id){var r=topology.latest().get(id);return r!=null&&r.device().control() instanceof FlowControl.Mover m?m:null;}
    /**
     * Submits, through {@code submit}, the edit of each port a run's first table moved ({@link #firstTable}): its
     * registration at its next revision at its stage pressure, which initialises its boundary again and recompiles its island
     * on the engine's schedule. The world calls it in the tick the table is installed in, after the cycles, so the edit is
     * queued in that tick (a queued event is saved with the world) and applies when the islands fenced for it align. A port
     * with an event already queued keeps its move until a later call; a port waiting to grow too gets the one edit. A port
     * that left its run is forgotten.
     */
    public void move(java.util.function.Consumer<List<WorldTopologyLedger.Edit>> submit) {
        for(var r:runs.values()) {
            if(r.moves.isEmpty())continue;
            for(var i=r.moves.entrySet().iterator();i.hasNext();) {
                var e=i.next();long device=e.getKey();
                var registration=topology.latest().get(device);
                if(registration==null||!Long.valueOf(r.unit).equals(portUnits.get(device))){i.remove();continue;}
                if(topology.pending(device))continue;
                i.remove();boolean grown=growth.remove(device);
                var spec=registration.spec().withPressure(e.getValue());
                if(spec!=registration.spec()||grown)submit.accept(List.of(new WorldTopologyLedger.Edit(device,new WorldTopologyLedger.Registration(registration.device(),spec,Math.addExact(registration.revision(),1)))));
            }
        }
    }
    /**
     * The set points of unit {@code unit} were applied (W2): a refusal of the ones requested before is forgotten, so the next
     * cycle asks one solve of what now stands. Memory only; the cycle runs on its schedule.
     */
    public void edited(long unit){var r=runs.get(unit);if(r!=null){r.refusedSetpoints=null;r.setpointRefusal=null;}}
    /** What the last cycle of unit {@code unit} and its solves found (W1), or none where it does not run. */
    public List<Condition.Active> conditions(long unit){var r=runs.get(unit);return r==null?List.of():r.conditions;}
    /**
     * The status and phase of {@code r} from what the step found ({@code step}), the solve state and the notices (W1): one
     * list, one formatter (ColumnStatus).
     */
    private void publish(Run r,List<Condition.Active> step,Condition.Active unmetered) {
        var list=new ArrayList<>(step);
        if(r.pending!=null)list.add(new Condition.Active(Condition.OFF_TABLE,r.pending.trigger.name().toLowerCase(Locale.ROOT)));
        if(r.missing!=null)list.add(r.missing);
        // The refusal is remembered, so that its state is not asked again; it is said while the table kept does not serve what the column takes.
        if(r.refused!=null&&r.refused.notice()!=null&&!r.served)list.add(r.refused.notice());
        if(r.frozen!=null&&(r.refused==null||r.refused.notice()!=r.frozen))list.add(r.frozen);
        if(r.setpointRefusal!=null)list.add(r.setpointRefusal);
        var planRefusal=planRefusal(topology.column(r.unit));if(planRefusal!=null)list.add(planRefusal);
        if(r.routed!=null)list.add(r.routed);
        list.addAll(r.advisories);
        if(r.unsettled>=PROFILE_SOLVES)list.add(UNSETTLED);
        if(unmetered!=null)list.add(unmetered);
        wear(topology.column(r.unit),list);
        r.conditions=List.copyOf(list);
        r.status=ColumnStatus.line(r.table!=null,r.conditions,r.last==null?0:r.last.alpha(),r.fans,r.fanPower);
        r.phase=ColumnStatus.phase(r.table!=null,r.conditions);
    }
    /**
     * The notices of {@code u}'s trays and wall into {@code list} (WP8, plan section 13.1): TRAYS FOULED with the capacity
     * left, THIN WALL or WEEPING with the allowance used. A wall that is through is the cycle's LEAKING trip ({@link #leaking}).
     */
    private static void wear(ColumnUnit u,List<Condition.Active> list) {
        if(u==null)return;
        if(com.wormzjl.icheme.science.integrity.ColumnWear.fouled(u.trayFouling())){double c=com.wormzjl.icheme.science.integrity.ColumnWear.capacity(u.trayFouling());
            list.add(new Condition.Active(Condition.TRAYS_FOULED,c,-1,String.format(Locale.ROOT,"trays fouled: %.0f %% of their clean capacity left",100*c)));}
        double allowance=u.material().allowance(),used=allowance>0?u.wallLoss()/allowance:1;
        switch(com.wormzjl.icheme.science.integrity.WallState.stage(u.wallLoss(),allowance)) {
            case THIN->list.add(new Condition.Active(Condition.THIN_WALL,used,-1,String.format(Locale.ROOT,"thin wall: %.0f %% of the corrosion allowance used",100*used)));
            case WEEPING->list.add(new Condition.Active(Condition.WEEPING,used,-1,String.format(Locale.ROOT,"weeping: %.0f %% of the corrosion allowance used",100*used)));
            default->{}
        }
    }
    /**
     * Whether {@code u}'s wall is through and holds the column (WP8): the saved loss at its material's allowance, while
     * corrosion or erosion is on (with both off nothing fails from a wall, as {@link Integrity} does).
     */
    private boolean leaking(ColumnUnit u) {
        var s=integrity.get();
        return (s.corrosion()||s.erosion())&&com.wormzjl.icheme.science.integrity.WallState.stage(u.wallLoss(),u.material().allowance())==com.wormzjl.icheme.science.integrity.WallState.Stage.THROUGH;
    }
    /** The LEAKING trip (WP8): the wall is through; the column takes nothing until the constructor repairs it, stopped. */
    static final Condition.Active LEAKING=new Condition.Active(Condition.LEAKING,1,-1,"the wall is through: stop the column and repair it with the Equipment Constructor");
    /**
     * The spots of {@code u}'s wall as the cycle reads them (WP7e; WP7g, {@link com.wormzjl.icheme.science.integrity.ColumnParts}): the feed as it entered, the
     * table's feed temperature at what the cycle took ({@code feed}) and the port's pressure, with its moles as the network carries them ({@code carried}: a
     * sour water's ions are none) and their tags ({@code feedKg}, kg {@code [tag][carrier]}; null: the static contents); each product of table {@code t} with its moles after the top's split
     * ({@code products}), its solved temperature and pressure, and its tags ({@code shares}, kg {@code [product][tag][carrier]};
     * null: the standard's static contents and no accounts) read as {@link Integrity} reads a stock's; the top at the probes'
     * readings with the reflux, their kg per mol of feed over the distillate oil's molar mass; the bottom at the probes' bottom
     * pressure. Null without the network's standard. A steam inlet is no spot.
     */
    private List<com.wormzjl.icheme.science.integrity.ColumnParts.Read> spots(Run r,SplitTable t,Account feed,double[] carried,double feedPascal,double[][] feedKg,List<Account> products,double[][][] shares,double feedMoles) {
        var standard=standards.apply(axis);
        if(standard==null||standard.size()!=axis.size())return null;
        // The builder a sheet's column calls too (WP8d, science/plant/column).
        var at=com.wormzjl.icheme.science.plant.column.ColumnPartsInput.Tags.of(tags,standard);
        var list=new ArrayList<com.wormzjl.icheme.science.integrity.ColumnParts.Product>();
        // The feed as it entered (WP7g, B): the table's feed temperature at the taken feed's enthalpy and the feed device's
        // pressure, as the page's feed row shows them (the table's products are its outlets alone), flashed there once: its
        // liquid oil and free water wet the wall, its tags on their carriers. A flash that fails keeps the last feed spot.
        boolean flashed=false;
        if(feed.total()>0&&Double.isFinite(feedPascal)&&feedPascal>0&&thermo!=null) {
            double kelvin=t.reference().feedTemperature(feed.energy()/feed.total());
            try {
                com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.count(com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.columnFeedFlashes);
                var state=thermo.flashTP(kelvin,feedPascal,carried.clone(),()->{});
                list.add(com.wormzjl.icheme.science.plant.column.ColumnPartsInput.feed(tags,at,0,carried,kelvin,feedPascal,state.liquidAmountsView().clone(),state.aqueousAmountsView().clone(),feedKg));
                flashed=true;
            } catch(RuntimeException refused) {
                com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.count(com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics.columnFeedFlashFailures);
            }
        }
        for(int k=0;k<t.products().size();k++) {
            var p=t.products().get(k);
            if(p.port().inlet())continue;
            var n=products.get(k).moles();var kg=shares==null?null:shares[k];
            list.add(com.wormzjl.icheme.science.plant.column.ColumnPartsInput.product(tags,at,com.wormzjl.icheme.science.integrity.ColumnParts.Stream.valueOf(p.port().name()),p.index(),n,p.temperature(),p.pressure(),kg));
        }
        com.wormzjl.icheme.science.integrity.ColumnParts.Top top=null;
        // Nothing condenses over an absorber: its top is its off gas.
        if(r.probes!=null&&!t.absorber()) {
            int d=t.product(Port.DISTILLATE,0);
            top=com.wormzjl.icheme.science.plant.column.ColumnPartsInput.top(r.probes.topTemperature(),r.probes.topPressure(),r.probes.refluxPerFeed()*feedMoles,d>=0?products.get(d).moles():null,axis.indexOf(SplitTable.WATER),weights);
            // Water trays: the water at the top, from what is saved of the solve.
            if(t.solvent()!=null)top=com.wormzjl.icheme.science.plant.column.ColumnPartsInput.wet(top,com.wormzjl.icheme.science.plant.column.ColumnPartsInput.overhead(standard.chemistry(),list,r.probes.topTemperature(),
                    r.probes.topPressure(),r.probes.refluxTemperature(),r.probes.refluxPressure(),r.probes.refluxPerFeed()*feedMoles,weights),list);
        }
        var dew=com.wormzjl.icheme.science.plant.column.ColumnPartsInput.dew();
        var read=com.wormzjl.icheme.science.integrity.ColumnParts.read(standard,list,weights,top,r.probes!=null?r.probes.bottomPressure():Double.NaN,dew);
        if(flashed){r.feedSpot=read.getFirst();return read;}
        if(r.feedSpot==null)return read;
        var kept=new ArrayList<com.wormzjl.icheme.science.integrity.ColumnParts.Read>();kept.add(r.feedSpot);kept.addAll(read);
        return kept;
    }
    /** The world tag axis' index of tag {@code id}, -1 for none. */
    private int tag(String id){for(int q=0;q<tags.tagCount();q++)if(tags.tags().get(q).id().equals(id))return q;return -1;}
    /** The set points the cycle runs on: the accepted ones (W2) at the feed rate it takes, the set one or a control loop's plan below it (W6.3). */
    private Setpoints running(ColumnUnit u,SplitTable table){if(absorber(u))return setpoints(u);double rate=feedRate(u);return table==null?setpoints(u).withFeedRate(rate):table.reference().setpoints().withFeedRate(rate);}
    /** A control loop's planned feed rate for a unit, mol/s, NaN for none (W6.3). */
    public interface FeedPlans{double feed(long unit);}
    private FeedPlans feedPlans=unit->Double.NaN;
    public void feedPlans(FeedPlans plans){feedPlans=Objects.requireNonNull(plans);}
    /** The feed rate unit {@code u}'s cycle takes, mol/s: its set rate, or a control loop's plan below it (W6.3). The saved set point does not change. */
    public double feedRate(ColumnUnit u){double set=setpoints(u).feedRate(),plan=feedPlans.feed(u.id());return plan>=0&&plan<set?plan:set;}
    /**
     * A control loop's planned set points for a unit (control system brief 17): its saved ones {@code saved} with each planned
     * value in place, or null for none. Throws {@link IllegalArgumentException} where the set points refuse a plan.
     */
    public interface SetPlans{@Nullable Setpoints plan(long unit,Setpoints saved);}
    private SetPlans setPlans=(unit,saved)->null;
    public void setPlans(SetPlans plans){setPlans=Objects.requireNonNull(plans);}
    /**
     * The set points unit {@code u} runs toward (brief 17): its saved ones with a control loop's plans in place. The saved ones
     * do not change; a plan they refuse is dropped, the saved ones act, and {@link #planRefusal} says so.
     */
    Setpoints setpoints(ColumnUnit u){var saved=u.setpoints();try{var p=setPlans.plan(u.id(),saved);return p==null?saved:p;}catch(IllegalArgumentException e){return saved;}}
    /** The notice of a plan unit {@code u}'s set points refuse (brief 17), or null. */
    private @Nullable Condition.Active planRefusal(@Nullable ColumnUnit u){
        if(u==null)return null;
        try{setPlans.plan(u.id(),u.setpoints());return null;}catch(IllegalArgumentException e){return new Condition.Active(Condition.SETPOINT_REFUSED,"a controller's plan was refused ("+e.getMessage()+"), the saved set points kept");}
    }
    /** The molar mass the feed inlet of unit {@code unit} meters by, kg/mol, or NaN: its last level's (W6.3: a flow loop's planned feed). */
    public double feedMolarMass(long unit){var r=runs.get(unit);var u=topology.column(unit);if(r==null||u==null)return Double.NaN;var s=u.station(Port.FEED,0);var log=s==null?null:r.levels.get(s.device());var last=log==null?null:log.peekLast();return last==null||!(last.molarMass()>0)?Double.NaN:last.molarMass();}
    /**
     * The feed rate a level loop plans for unit {@code unit}, mol/s, so that its feed valve passes {@code asked} mol/s
     * ({@link #inletPlan}): on the account's level after its last cycle, the one the valve reads. Never over the set rate; NaN
     * without a run.
     */
    public double feedPlan(long unit,double asked){
        var r=runs.get(unit);var u=topology.column(unit);var s=u==null?null:u.station(Port.FEED,0);if(r==null||s==null||absorber(u))return Double.NaN;
        var log=r.levels.get(s.device());var last=log==null?null:log.peekLast();
        return last==null?Double.NaN:Math.min(setpoints(u).feedRate(),inletPlan(asked,last.held(),inletAimSeconds()));
    }
    /** The condenser temperature the column runs at: the accepted set point where a table stands, the requested one before (a finding of stage 1: the water's ceiling follows the table in force). */
    private double condenserTemperature(ColumnUnit u){var r=runs.get(u.id());return running(u,r==null?null:r.table).condenserTemperature();}
    /**
     * The column's pressure drop at {@code feedRate} mol/s of feed taken on {@code table}, Pa (W3.3): the solved dry drop by the
     * square of the feed over the table's own, its liquid head as solved; NaN where the table has no hydraulics. Port pressures
     * do not move with it.
     */
    static double drop(SplitTable table,double feedRate){
        var flood=table.flood();if(!flood.known())return Double.NaN;
        double solved=table.reference().alpha()*table.reference().setpoints().designFeedRate();
        return flood.drop(solved>0?feedRate/solved:0);
    }
    /** Unit {@code unit}'s live pressure drop over its trays at the last cycle, Pa, or NaN (W3.3: the tab and the {@code differential_pressure} channel). */
    public double drop(long unit){var r=runs.get(unit);return r==null||r.table==null||r.last==null?Double.NaN:drop(r.table,r.last.feedMoles()/cycleSeconds());}

    /** The next cycle deadline: the earliest cycle still ahead. A cycle already due waits for its ports' bookings, which run it
     * at the next decision point ({@link #booked}, {@link #decide}); one a cycle later looks again, since a port's island that
     * stopped (a hold) books nothing. */
    private void schedule() {
        long now=coordinator.now(),next=Long.MAX_VALUE;
        for(var r:runs.values())next=Math.min(next,r.nextCycle>now?r.nextCycle:now+CYCLE_TICKS);
        coordinator.schedule(IslandScheduler.Kind.COLUMN_CYCLE,next,this::due);
    }
    /** Runs the wakes due, then every cycle that is due and whose inlets have booked through its tick, then schedules the next. */
    private void due() {
        // A solve answered at once from a cycle reaches done() inside this pass: one pass at a time.
        if(cycling)return;cycling=true;
        try {
            long now=coordinator.now();
            // The wakes first: an island acts on its new plan as of the wake's tick before a cycle's wait can materialise it past it.
            coordinator.flushPortWakes();
            // After each cycle its wakes, dated at its own tick, act before the next cycle's wait (portsThrough, this unit's or
            // another's) can materialise a certified port island past that tick on its old plan.
            for(var r:List.copyOf(runs.values()))while(r.nextCycle<=now&&portsThrough(r,r.nextCycle)&&applied(r,r.nextCycle)){cycle(r,r.nextCycle);r.nextCycle+=CYCLE_TICKS;save(r);coordinator.flushPortWakes();reweigh(r);}
        } finally{cycling=false;}
        schedule();
    }
    private boolean cycling;

    // ---------------- what a cycle moved, and its wakes ----------------

    /**
     * Dates a wake at {@code tick} for the island that holds utility side {@code device} where its last plan read another heat
     * than {@code now}: past the share the units' valves pass, and {@code trace} in the value's unit. What a
     * plan read is the island's state ({@link IslandCoordinator#portRead}), so a rest outlives a load, and what a cycle moves
     * is measured from the plan the island rests on, however many cycles ago. An island that read nothing yet (a plan before
     * its first cycle, a save of a build before this) solves against it.
     *
     * <p>Until batch 2026-12-23-engine-rest-rhythm every cycle woke every port's and side's island, moved or not, so none of a
     * running column's neighbours ever rested.</p>
     */
    private void woken(long device,double now,double trace,boolean anew,long tick) {
        Long island=registry.owner(device);if(island==null)return;
        Double was=coordinator.portReaders(device).get(island);
        if(anew||was==null||UnitCut.moved(was,now,trace))coordinator.portWake(island,tick);
    }
    /** After {@code r}'s cycle, or its start, each certified island of its ports and sides is weighed again: its replay may now reach the next cycle ({@link #replayThrough}). */
    private void reweigh(Run r) {
        var u=topology.column(r.unit);if(u==null)return;
        for(var s:u.stations())if(s.device()!=0)reweigh(s.device());
        if(u.vessel()!=0)reweigh(u.vessel());
        for(var utility:utilities(u))for(long side:sideList(u,utility))reweigh(side);
    }
    private void reweigh(long device){Long owner=registry.owner(device);var island=owner==null?null:coordinator.islands.get(owner);if(island!=null&&island.certificate!=null)coordinator.reconsider(island);}

    // ---------------- solves (plan section 6) ----------------

    /**
     * Whether the cycle at {@code tick} may run: no solve applies there, or its outcome is in and applied now. A solve
     * applies at the second cycle after its trigger whenever it finishes, so a table never depends on the worker's timing;
     * the solve deadline bounds the wait (a deadline that expires is a failed solve), and a solve the service refused waits
     * for its room ({@link #resend}, R-ST4).
     *
     * <p>A refused solve is not asked again on its own (W2): a refused set point stays refused while the unit's set points
     * equal it (rule A for a refused short steam), a refused state while the state taken stays inside its bands. A solve the
     * worker did not finish is asked once more after {@link #TRANSIENT_WAIT}; a second such failure is a refusal.</p>
     */
    private boolean applied(Run r,long tick) {
        var p=r.pending;if(p==null||p.applyAt()>tick)return true;
        if(p.outcome==null)return false;
        r.pending=null;
        var u=topology.column(r.unit);
        // A compound solidifies in the column (owner D6): no table is installed and the old one stops; the cycle takes nothing
        // until a solve of the state taken finds none, a state inside this one's bands not asked again. Requested set points
        // that would freeze it are refused as any set points whose solve fails: the accepted ones stay.
        if(p.outcome instanceof ColumnSolve.Frozen f) {
            r.retried=false;
            if(p.trigger==DriftBands.Trigger.SETPOINT&&!absorber(u)){r.refusedSetpoints=p.setpoints;r.setpointRefusal=new Condition.Active(Condition.SETPOINT_REFUSED,"the setpoint solve found "+f.text()+", the accepted set points kept");return true;}
            r.frozen=new Condition.Active(Condition.FROZEN,f.text());
            r.refused=new Refused(p.trigger,p.asked,r.frozen,false);r.served=false;
            return true;
        }
        String refused=p.outcome instanceof ColumnSolve.Solved s?missingStation(u,s.table()):null;
        if(p.outcome instanceof ColumnSolve.Solved s&&refused==null) {
            boolean first=!solved(r);
            r.settled=p.trigger==DriftBands.Trigger.PUMPAROUND&&!first&&Arrays.equals(r.table.reference().pumparounds(),s.table().reference().pumparounds())?p.asked:null;
            r.before=r.table;r.table=s.table();r.curvesBefore=r.curves;r.curves=s.drawCurves();r.enthalpy=s.enthalpy();r.seed=s.seed();r.probes=probes(s.inspection(),s.table());r.rebuildProbes=false;r.tableTick=p.tick;r.applied=tick;r.solvedCondenser=s.solvedCondenser();r.solvedBy=p.trigger;r.warm=s.route().contains("warm");
            r.pumparoundCompositions=pumparoundCompositions(s.inspection());
            r.pumpDensities = u.members().none() ? new double[0] : pumpDensities(s.inspection());
            r.productDensities = u.members().products().stream().mapToDouble(x -> productDensity(s.inspection(), x.port(), x.index())).toArray();
            r.routed=s.note().isEmpty()?null:new Condition.Active(Condition.FEED_WATER_ROUTED,s.note());
            r.advisories=s.advisories().stream().map(a->new Condition.Active(Condition.ADVISORY,a)).toList();
            r.lagged=s.lagged();r.unsettled=s.settled()?0:p.trigger==DriftBands.Trigger.PROFILE?r.unsettled+1:1;
            r.refused=null;r.retried=false;r.frozen=null;
            if(first)firstTable(r,u,s.table(),s.inspection());
            // The requested set points are in force: no refusal of them stands.
            if(p.trigger==DriftBands.Trigger.SETPOINT||p.trigger==DriftBands.Trigger.START){r.refusedSetpoints=null;r.setpointRefusal=null;}
            // Only a solve of the short steam itself lifts rule A: one at A's own state says nothing of B's.
            if(p.trigger==DriftBands.Trigger.STEAM_RATIO)r.ruleA=false;
            return true;
        }
        var failed=(ColumnSolve.Failed)(refused==null?p.outcome:new ColumnSolve.Failed(refused));
        // The worker did not finish it (a deadline, a worker failure, a shutdown): once more after a wait, not a refusal.
        if(failed.transientFailure()&&!r.retried){r.retried=true;r.waitUntil=tick+TRANSIENT_WAIT;return true;}
        r.retried=false;
        // Water trays with no solved column in force: the reboiler heats a water it cannot boil, which goes through to the
        // bottoms (ColumnCycle.pass), at the set points the solve was asked with.
        // Water without a gas is no failure: that column is its answer, over a solved one too, until a gas comes.
        boolean solved=solved(r),unboiled=(failed.gasless()||!solved)&&failed.unboiled()!=null&&missingStation(u,failed.unboiled())==null;
        if(unboiled)unboiled(r,p,failed.unboiled(),tick);
        String text=!solved?Refusal.FIRST_SOLVE.text(failed.reason())
                :String.format(Locale.ROOT,"the %s solve failed (%s), the table of %d s of play ago kept",p.trigger.name().toLowerCase(Locale.ROOT),failed.reason(),(tick-r.tableTick)/20);
        // An absorber's solvent runs at its new flow whatever the solve says: its refusal is of that state, as any other.
        if(p.trigger==DriftBands.Trigger.SETPOINT&&!unboiled&&!absorber(u)){r.refusedSetpoints=p.setpoints;r.setpointRefusal=new Condition.Active(Condition.SETPOINT_REFUSED,text);return true;}
        // A start's state knows no slope, so no enthalpy band; the unboiled column's reference is the same state with it.
        r.refused=new Refused(p.trigger,unboiled?new Asked(r.table.reference(),p.asked.held(),p.asked.beside()):p.asked,failed.gasless()?null:new Condition.Active(Condition.SOLVE_REFUSED,text),unboiled&&!failed.gasless());r.served=false;
        // A solve of a changed steam ratio was refused (zero steam without a reboiler, the draw wall): rule A, the inputs cut together.
        if(p.trigger==DriftBands.Trigger.STEAM_RATIO&&!failed.gasless())r.ruleA=true;
        return true;
    }
    /** Whether {@code r} has a solved table in force: not where it waits for its first, an absorber's two streams passing each other, nor where its solvent does not boil. */
    private static boolean solved(Run r){return r.table!=null&&!r.table.unsolved();}
    /** Puts {@code table}, a column whose solvent does not boil ({@link SplitTable#unboiled}), in force from the cycle at {@code tick}: nothing of a solved one stands beside it. */
    private void unboiled(Run r,Pending p,SplitTable table,long tick) {
        var prices=new double[table.products().size()][axis.size()];for(var row:prices)Arrays.fill(row,table.reference().feedEnthalpy());
        r.settled=null;r.before=r.table;r.table=table;r.enthalpy=prices;r.curvesBefore=r.curves;r.curves=List.of();r.probes=null;r.rebuildProbes=false;
        r.tableTick=p.tick;r.applied=tick;r.solvedCondenser=0;r.solvedBy=p.trigger;r.warm=false;
        r.pumparoundCompositions=List.of();r.pumpDensities=new double[0];r.productDensities=new double[0];r.routed=null;r.advisories=List.of();
        r.refusedSetpoints=null;r.setpointRefusal=null;
    }
    /**
     * Takes what the outlets of {@code stations} owe off the cycle's {@code products} and their tags, before these join the accounts; what is left stays owed. Returns what was paid: it was
     * made, and the lines have it already.
     */
    private Account repay(SplitTable t,List<ColumnUnit.Station> stations,List<Account> products,TagSplit.@Nullable Result shares) {
        var all=Account.empty(weights.length);
        for(int k=0;k<products.size();k++) {
            var s=station(stations,t.products().get(k).port(),t.products().get(k).index());if(s.device()==0||s.owed()==null)continue;
            var owed=s.owed().account();var left=owed.moles();var n=products.get(k).moles();var pays=new double[n.length];double sum=0;
            for(int i=0;i<n.length;i++){pays[i]=Math.min(left[i],n[i]);left[i]-=pays[i];sum+=pays[i];}
            var paid=new Account(pays,owed.total()>0?owed.energy()*sum/owed.total():owed.energy());
            products.set(k,products.get(k).less(paid));all=all.plus(paid);
            var tag=s.owed().tags()==null?null:AccountTags.onAxis(s.owed().tags(),tags).kg();
            if(tag!=null&&shares!=null)for(int q=0;q<tag.length;q++)for(int c=0;c<tag[q].length;c++){double kg=Math.min(tag[q][c],Math.max(0,shares.products()[k][q][c]));tag[q][c]-=kg;shares.products()[k][q][c]-=kg;}
            stations.set(stations.indexOf(s),s.withOwed(owed(left,owed.energy()-paid.energy(),tag)));
        }
        return all;
    }
    /** What a station owes, null for nothing: {@code moles} with {@code energy}, and {@code kg} of tags (null: none). */
    private ColumnUnit.@Nullable Owed owed(double[] moles,double energy,double @Nullable [][] kg) {
        boolean any=false;for(double n:moles)any|=n>0;
        var set=kg==null?null:tags.set(kg);boolean tagged=set!=null&&!set.zero();
        return any||tagged?new ColumnUnit.Owed(new Account(moles,any?energy:0),tagged?AccountTags.of(set,null,tags):null):null;
    }
    /** A cycle's settled store ({@link ColumnCycle#settle}) and the tags that stay in it; null without tags. */
    private record Settling(ColumnCycle.Settled liquid,@Nullable TagSet tags) {}
    /**
     * Column {@code u}'s bottoms account once the cycle's {@code products} joined it, as the liquid its flash leaves; null where it is that liquid. What rises joins the cycle's other
     * products and their tags here, each carrier's share of its tags with it by the split's own rule; what the water carries is salt and ions, and stays.
     */
    private @Nullable Settling settle(ColumnUnit u,SplitTable t,Setpoints set,List<ColumnUnit.Station> stations,List<Account> products,TagSplit.@Nullable Result shares) {
        int bottom=t.product(Port.BOTTOMS,0);var s=bottom<0?null:station(stations,Port.BOTTOMS,0);if(s==null||s.device()==0)return null;
        var store=s.account().plus(products.get(bottom));var liquid=ColumnCycle.settle(t,store,flash(u,t,set,null));if(liquid==null)return null;
        for(int k=0;k<products.size();k++)if(liquid.rose().get(k).total()>0&&station(stations,t.products().get(k).port(),t.products().get(k).index()).device()==0)return null;
        TagSet stay=null;
        if(shares!=null) {
            var moles=new double[products.size()][];for(int k=0;k<moles.length;k++)moles[k]=(k==bottom?liquid.store():liquid.rose().get(k)).moles();
            var pool=tagsOf(s).plus(tags.set(shares.products()[bottom])).kg();var dissolved=new double[pool.length][axis.size()];int water=axis.size()-1;
            for(int q=0;q<pool.length;q++){dissolved[q][water]=pool[q][water];pool[q][water]=0;}
            var split=TagSplit.split(tags,pool,store.moles(),moles,bottom);
            for(int k=0;k<moles.length;k++)if(k!=bottom)for(int q=0;q<split.products()[k].length;q++)for(int c=0;c<split.products()[k][q].length;c++)shares.products()[k][q][c]+=split.products()[k][q][c];
            stay=tags.set(split.products()[bottom]).plus(tags.set(split.kept())).plus(tags.set(dissolved));
        }
        for(int k=0;k<products.size();k++)if(liquid.rose().get(k).total()>0)products.set(k,products.get(k).plus(liquid.rose().get(k)));
        return new Settling(liquid,stay);
    }
    /** The flashes of a passing cycle of {@code u} on {@code t}, {@code ions} what of its feed came as ions. A condenser its table gives no duty takes none here. */
    private ColumnCycle.Flash flash(ColumnUnit u,SplitTable t,Setpoints set,@Nullable Account ions) {
        var design=solves.design(u);int sump=t.product(Port.BOTTOMS,0);
        if(thermo==null||design==null||sump<0)return ColumnCycle.Flash.LIQUID;
        return new com.wormzjl.icheme.science.plant.column.StageFlash(thermo,design.topPressurePascal(),t.products().get(sump).pressure(),t.condenserPerFeed()<0?set.condenserTemperature():0,t.reference().feedTemperature(),ions);
    }
    /** A product of {@code table} the unit has no outlet for, as a refusal, or null. */
    private static String missingStation(ColumnUnit u,SplitTable table) {
        for(var p:table.products())if(u.station(p.port(),p.index())==null)return Refusal.NO_NOZZLE.text(p.port().name().toLowerCase(Locale.ROOT));
        return null;
    }
    /**
     * Asks a solve at the cycle at {@code tick} for {@code trigger}, of the state {@code state} (null: the design's at the set
     * rate): one in flight per column, at most one per {@link #SOLVE_SPACING} except a setpoint edit or a start, none before
     * an unfinished solve's wait, none of a state inside the bands of a refused one. A SETPOINT or START solve takes the
     * unit's requested set points, every other the accepted ones with the unit's feed rate (W2).
     */
    private void request(Run r,ColumnUnit u,long tick,DriftBands.Trigger trigger,ColumnCycle.Step state) {
        if(r.pending!=null||tick<r.waitUntil)return;
        // An absorber's start is asked of what it took, so a refused one is asked again as any other solve.
        boolean urgent=trigger==DriftBands.Trigger.SETPOINT||trigger==DriftBands.Trigger.START&&!(r.refused!=null&&absorber(u));
        if(!urgent&&tick<r.lastSolve+SOLVE_SPACING)return;
        var design=solves.design(u);
        if(design==null){r.missing=new Condition.Active(Condition.SOLVE_REFUSED,solves.undesigned(u));return;}
        r.missing=null;
        if(absorber(u)){absorb(r,u,tick,trigger,state,design);return;}
        // A start (no state: the first start, a restart, a rebuildProbes solve) solves at the design's stage pressures; a
        // taken state at its ports' registered pressures (WP8 of batch 2026-11-27-port-lines-and-desalter-unit).
        boolean start=state==null;
        ColumnSolve.Taken taken;boolean[] read=null;
        if(state==null) {
            taken=designTaken(u,design);
            var feed=taken.feed();var compounds=new java.util.TreeSet<String>();for(int i=0;i<feed.length;i++)if(feed[i]>0)compounds.add(axis.get(i));
            r.designCompounds=Set.copyOf(compounds);
            // The start solves the design's feed on its feed island's list (ColumnSolve.solve). Its state is that feed, holding
            // only the compounds the island carries ((r3)): a refused start is asked again once the island carries more of
            // them, or once the feed's composition or rate leaves the bands. An island short of them grows (F, V2).
            read=feedCarries(u);
            state=state(read==null?taken:new ColumnSolve.Taken(on(read,feed),taken.feedEnthalpy(),taken.steam()));
            if(read!=null&&!carries(read,feed))growth.add(u.station(Port.FEED,0).device());
        } else taken=taken(r,state,design);
        var setpoints=urgent?setpoints(u):running(u,r.table);
        double designDemand=time().seconds(u.setpoints().designFeedRate()*CYCLE_TICKS);
        boolean[] held;if(read!=null)held=read;else if(r.table!=null)held=r.table.held();else{held=new boolean[weights.length];Arrays.fill(held,true);}
        // A start is of the design's own solvent, whatever the last cycle read.
        var beside=start?Beside.NONE:Beside.of(r);
        if(trigger!=DriftBands.Trigger.SETPOINT&&r.refused!=null&&same(r,r.refused.asked(),beside,setpoints,state,designDemand))return;
        if(trigger==DriftBands.Trigger.PUMPAROUND&&r.settled!=null&&same(r,r.settled,beside,setpoints,state,designDemand))return;
        var pending=new Pending(trigger,tick,setpoints,new Asked(DriftBands.reference(state,designDemand,setpoints,r.table==null?0:r.table.reference().enthalpySlope()),held,beside));
        double[] duties=setpoints.pumparoundsPerFeed();var fallbacks=List.<double[]>of();
        if(!urgent&&r.table!=null) {
            double[] step=relaxed(r.table,setpoints,state),standing=r.table.reference().pumparounds();
            // A pumparound band left where the relaxed duties are the table's own (each at its floor or its set point): a
            // solve would give the same table, so none is asked.
            if(trigger==DriftBands.Trigger.PUMPAROUND&&Arrays.equals(step,standing))return;
            fallbacks=standing.length==duties.length?List.of(step,duties,standing):List.of(step,duties);
            duties=reached(step,setpoints,state);
        }
        double feedPressure=ColumnSolve.Job.stagePressure(design,design.feedStageNumber());double[] steamPressures=ColumnSolve.Job.steamPressures(design);
        if(!start){feedPressure=registered(u,Port.FEED,0,feedPressure);for(int j=0;j<steamPressures.length;j++)steamPressures[j]=registered(u,Port.STEAM,j,steamPressures[j]);}
        var job=new ColumnSolve.Job(trigger,design,setpoints,taken,trigger==DriftBands.Trigger.START?null:r.seed,solves.condenser(u),duties,feedPressure,steamPressures,fallbacks,r.table==null?1:drawShare(r.table))
                .standing(start||r.table==null?null:r.table.solvent()!=null);
        submit(r,pending,job,tick);
    }
    /** Puts {@code pending} in flight as of the cycle at {@code tick} and submits its {@code job}. */
    private void submit(Run r,Pending pending,ColumnSolve.Job job,long tick) {
        // In flight before the submission: a solver may answer at once. A solve the service refuses (at capacity, a machine's
        // load) is not dropped: it is held and asked again at each decision point until it is taken (resend), and the cycle it
        // applies at waits for its outcome (applied), so the table applied is the one this cycle asked on a quiet machine
        // (codebase review R-ST4).
        r.pending=pending;r.lastSolve=tick;
        if(!solves.submit(r.unit,job,outcome->done(r,pending,outcome))){r.heldJob=job;refusedSolves.add(r.unit);}
    }
    /** Two shares of a side draw closer than this are the same draw. */
    private static final double DRAW_BAND=.01;
    /** The share of its set points' side draws {@code table} was solved at ({@link ColumnSolve#lowered}): the least of its draws' per mole of feed over its set point's. */
    static double drawShare(SplitTable table) {
        double[] set=table.reference().setpoints().drawsPerFeed();double share=1;
        for(int j=0;j<set.length;j++){int k=table.product(Port.DRAW,j);if(set[j]>0&&k>=0)share=Math.min(share,table.perFeed(k)/set[j]);}
        return share>1-DRAW_BAND||!(share>0)?1:share;
    }
    /** Port {@code port} number {@code index}'s registered pressure, Pa, or {@code otherwise} where it has no station or registration. */
    private double registered(ColumnUnit u,Port port,int index,double otherwise) {
        var s=u.station(port,index);var registration=s==null||s.device()==0?null:topology.active().get(s.device());
        double p=registration==null?Double.NaN:registration.spec().pressure();
        return p>0&&Double.isFinite(p)?p:otherwise;
    }
    /** The relaxation of a pumparound's duty toward what its cycle booked (L4 of batch 2026-11-17-column-cold-feed, decision D4). */
    static final double PUMPAROUND_RELAXATION=.5;
    /** A duty to solve at is at least this share of its set point: V3 refuses a pumparound of no duty (L4). */
    static final double PUMPAROUND_FLOOR=1e-6;
    /**
     * Each pumparound's duty per mole of feed for a solve of {@code state} on {@code table} (L4): where the state booked it
     * inside {@link DriftBands#PUMPAROUND} of the duty the table was solved at, that duty, unchanged; else that duty moved
     * {@link #PUMPAROUND_RELAXATION} of the way to the booked, never past the set point of {@code setpoints} and at least
     * {@link #PUMPAROUND_FLOOR} of it. A state with no duties booked (a trip's, a pass's) keeps the table's.
     */
    static double[] relaxed(SplitTable table,Setpoints setpoints,ColumnCycle.Step state) {
        double[] set=setpoints.pumparoundsPerFeed(),out=new double[set.length],solvedAt=table.reference().pumparounds(),booked=state.pumparounds();
        double fed=state.feedMoles();
        for(int j=0;j<out.length;j++) {
            double at=j<solvedAt.length?solvedAt[j]:set[j],b=j<booked.length&&fed>0?booked[j]/fed:at;
            if(!(Math.abs(b-at)>DriftBands.PUMPAROUND*Math.max(Math.abs(b),Math.abs(at)))){out[j]=at;continue;}
            double q=at+PUMPAROUND_RELAXATION*(b-at);
            // Column sign: a cooler's duty is negative; its magnitude between the floor and the set point.
            out[j]=set[j]<0?Math.min(PUMPAROUND_FLOOR*set[j],Math.max(set[j],q)):set[j]>0?Math.max(PUMPAROUND_FLOOR*set[j],Math.min(set[j],q)):0;
        }
        return out;
    }
    /**
     * The duties to ask first for a solve of {@code state} whose relaxed ones are {@code step} (batch
     * 2026-12-22-test-world-vacuum-unit): where the state booked a pumparound inside {@link DriftBands#PUMPAROUND} of its
     * step, the booked duty itself, else the step. A relaxation ended on its last step stood inside the band for good, up to
     * 5 % off what the cooler takes; the step is the solve's first fallback where the booked duty does not solve.
     */
    static double[] reached(double[] step,Setpoints setpoints,ColumnCycle.Step state) {
        double[] set=setpoints.pumparoundsPerFeed(),out=step.clone(),booked=state.pumparounds();double fed=state.feedMoles();
        for(int j=0;j<out.length&&j<booked.length&&fed>0;j++) {
            // The booked duty as a share of its set point, on it within rounding; a set point of no duty has none.
            double share=set[j]==0?Double.NaN:booked[j]/fed/set[j],at=step[j]/set[j];
            if(!(Math.abs(share-at)<=DriftBands.PUMPAROUND*Math.max(share,at))||Math.abs(share-at)<=ROUNDING)continue;
            out[j]=share>=1-ROUNDING?set[j]:Math.max(PUMPAROUND_FLOOR,share)*set[j];
        }
        return out;
    }
    /** Two pumparound duties closer than this share of the set point are the same duty. */
    private static final double ROUNDING=1e-9;
    /** The units whose solve in flight the service refused ({@link Run#heldJob}), in unit order. */
    private final Set<Long> refusedSolves=new TreeSet<>();
    /**
     * Asks again for each solve the service refused (R-ST4): the same job for the same pending solve, so it applies at the
     * cycle it was asked for, until the service takes it. The service's room is freed by the completions of the jobs it
     * holds (islands, columns, stills), none of which waits for a column's cycle, so the wait ends. A unit that stopped, or
     * whose solve went, is forgotten.
     */
    private void resend() {
        for(long unit:List.copyOf(refusedSolves)) {
            var r=runs.get(unit);refusedSolves.remove(unit);
            if(r==null||r.heldJob==null||r.pending==null||r.pending.outcome!=null){if(r!=null)r.heldJob=null;continue;}
            // Taken off before the submission: an answer at once runs the cycles, which may hold a solve of their own.
            var job=r.heldJob;var pending=r.pending;r.heldJob=null;
            if(!solves.submit(unit,job,outcome->done(r,pending,outcome))){r.heldJob=job;refusedSolves.add(unit);}
        }
    }
    /**
     * Whether {@code state} with {@code beside}, at set points {@code setpoints}, is the state {@code asked} a solve was asked of: the same
     * intensive set points, no band of {@link DriftBands#check} left (a compound that solve did not hold now fed, the composition, the steam
     * ratios, the pumparounds' duties, the throughput), and nothing {@link #drifted} beside them.
     */
    private static boolean same(Run r,Asked asked,Beside beside,Setpoints setpoints,ColumnCycle.Step state,double designDemand) {
        return !asked.state().setpoints().intensivelyDiffers(setpoints)&&DriftBands.check(asked.state(),asked.held(),state,designDemand).isEmpty()
                &&(r.table==null||drifted(r.table,asked,beside,state)==null);
    }
    /**
     * Which compounds of the world list the feed's island carries ({@link #feedIsland}), or null where it is in none yet (the
     * solve service then holds the job, R-ST4).
     */
    private boolean[] feedCarries(ColumnUnit u) {
        Long island=feedIsland(u);
        if(island==null)return null;
        var own=coordinator.model(island).components();var carried=new boolean[weights.length];
        for(int i=0;i<carried.length;i++)carried[i]=own.contains(axis.get(i));
        return carried;
    }
    /** {@code rates} on the world list, each compound {@code carried} does not carry at 0. */
    static double[] on(boolean[] carried,double[] rates){var out=rates.clone();for(int i=0;i<out.length;i++)if(!carried[i])out[i]=0;return out;}
    /** Whether {@code carried} carries every compound of {@code rates} with a rate. */
    static boolean carries(boolean[] carried,double[] rates){for(int i=0;i<rates.length;i++)if(rates[i]>0&&!carried[i])return false;return true;}
    /** A state given as rates (the design's at a start) as one cycle's take, for the bands. */
    private ColumnCycle.Step state(ColumnSolve.Taken taken) {
        double seconds=cycleSeconds();double[] feed=taken.feed();double total=0;
        for(int i=0;i<feed.length;i++){feed[i]*=seconds;total+=feed[i];}
        int water=weights.length-1;var steam=new ArrayList<Account>();
        for(var s:taken.steam()){var n=new double[weights.length];n[water]=Math.max(0,s.rate()*seconds);steam.add(new Account(n,Double.isFinite(s.enthalpy())?s.enthalpy()*n[water]:0));}
        return new ColumnCycle.Step(1,new Account(feed,Double.isFinite(taken.feedEnthalpy())?taken.feedEnthalpy()*total:0),steam,List.of(),0,new double[0],0,0,List.of());
    }
    /** A solve's outcome, on the server thread: a cycle waiting for it runs now. */
    private void done(Run r,Pending pending,ColumnSolve.Outcome outcome) {
        if(runs.get(r.unit)!=r||r.pending!=pending)return;
        pending.outcome=outcome;
        if(r.nextCycle<=coordinator.now()&&r.nextCycle>=pending.applyAt())due();
    }
    /** The design's own feed and steam at the set rate, on the network's axis (a start, before anything was taken). */
    private ColumnSolve.Taken designTaken(ColumnUnit u,V3ColumnInput design) {
        double[] feed=new double[weights.length];
        double[] flows=design.feedComponentMolarFlowsMolPerSecond();double total=0;for(double f:flows)total+=f;
        // The design's solvent as the network carries it, its gas bound: the unit's set points are per mole of that.
        boolean water=design.chemistry()!=null;
        if(water) {
            for(int c=0;c<flows.length;c++){int i=axis.indexOf(design.componentBasis().componentId(c));if(i>=0)feed[i]+=flows[c];}
            feed=WaterTrays.on(thermo.catalog(),axis).network(feed,design.feedTemperatureKelvin(),V3Chemistry.WATER);total=Arrays.stream(feed).sum();
        }
        double scale=total>0&&setpoints(u).feedRate()>0?setpoints(u).feedRate()/total:1;
        if(water)for(int i=0;i<feed.length;i++)feed[i]*=scale;
        else for(int c=0;c<flows.length;c++){int i=axis.indexOf(design.componentBasis().componentId(c));if(i>=0)feed[i]+=flows[c]*scale;}
        var steam=new ArrayList<ColumnSolve.Steam>();
        double rate=total*scale;double[] ratios=setpoints(u).steamPerFeed();
        for(int j=0;j<design.steamFeeds().size();j++)steam.add(new ColumnSolve.Steam(j<ratios.length?ratios[j]*rate:0,design.steamFeeds().get(j).temperatureKelvin(),Double.NaN));
        return new ColumnSolve.Taken(feed,Double.NaN,steam);
    }
    /** What the cycle {@code step} of {@code r} took, as rates over the cycle, with what {@code r} read of its ions and its dirt. */
    private ColumnSolve.Taken taken(Run r,ColumnCycle.Step step,V3ColumnInput design) {
        double seconds=cycleSeconds();var feed=step.feed().moles();
        int water=weights.length-1;var steam=new ArrayList<ColumnSolve.Steam>();
        for(int j=0;j<step.steam().size();j++) {
            var a=step.steam().get(j);var n=a.moles();double w=n[water];
            // A steam port's hydrocarbons are split as feed (plan section 11).
            for(int i=0;i<n.length;i++)if(i!=water)feed[i]+=n[i];
            double hint=j<design.steamFeeds().size()?design.steamFeeds().get(j).temperatureKelvin():400;
            steam.add(new ColumnSolve.Steam(w/seconds,hint,w>0?a.energy()/a.total():Double.NaN));
        }
        double total=0;for(double n:feed)total+=n;
        double energy=step.feed().energy();
        for(int i=0;i<feed.length;i++)feed[i]/=seconds;
        double fed=step.feedMoles()/seconds;
        return new ColumnSolve.Taken(feed,total>0?energy/step.feed().total():Double.NaN,steam,r.anion*fed,r.cation*fed,
                r.table==null||r.table.solvent()==null?SolventFoaming.Dirt.NONE:r.dirt.times(mass(step.feed().moles())/seconds),null,scaled(r.ions,fed));
    }
    /** {@code each} times {@code by}, null for null. */
    private static double @Nullable [] scaled(double @Nullable [] each,double by) {
        if(each==null)return null;
        var out=each.clone();for(int i=0;i<out.length;i++)out[i]*=by;return out;
    }
    /** Whether every inlet island of {@code r} has booked through {@code tick} and every outlet's through the fence the cycle reads its room at (plan section 9). */
    private boolean portsThrough(Run r,long tick) {
        var u=topology.column(r.unit);
        for(var s:u.stations()) {
            if(s.device()==0)continue;
            Long owner=registry.owner(s.device());
            if(owner!=null&&!coordinator.through(owner,s.port().inlet()?tick:tick-fence())){throughWaits++;return false;}
        }
        // An absorber's gas space: what its solvent took by the tick is the cycle's.
        if(u.vessel()!=0){Long owner=registry.owner(u.vessel());if(owner!=null&&!coordinator.through(owner,tick)){throughWaits++;return false;}}
        // The utility sides (the condenser's water, W4: the reboiler's and the pumparound coolers'), through the fence the cycle reads their transit at.
        for(var utility:utilities(u))for(long side:sideList(u,utility)){Long owner=registry.owner(side);if(owner!=null&&!coordinator.through(owner,tick-fence())){throughWaits++;return false;}}
        // A boiler unit on a pumparound (WP6): every take it dated before the tick is in (its cycles before the tick have run). A
        // take at the tick itself comes after this cycle, which it reads (owed): one wait strict, the other not, so they never
        // wait on each other at one tick.
        for(var utility:utilities(u))if(utility.kind()==Utility.Kind.PUMPAROUND)for(long side:sideList(u,utility))
            if(kettles.boiler(side)&&kettles.nextCycle(side)<tick){throughWaits++;return false;}
        return true;
    }

    /**
     * {@code rooms} with the members' power for the cycle at {@code tick} (W5, {@code MEMBER_POWER_NOTE.md}): each fan side
     * books its fans over the span that just ran (its last speed, 0 where it had no power), then says whether its store has
     * power; banks without hold their surface at natural draught. Each pump books its rated shaft power on its loop's liquid at
     * the last cycle's share; one without power stops the cycle (NO_POWER, share 0). With machines that need no power, or no members, as it was.
     */
    private ColumnCycle.Rooms powered(Run r,ColumnUnit u,SplitTable t,long tick,ColumnCycle.Rooms rooms) {
        if(!power.needed()||u.members().none()){r.unpoweredFans.clear();return rooms;}
        double last=Double.isNaN(r.fans)?0:r.fans;
        var unpowered=new HashSet<Long>();
        for(long side:u.members().fans())if(!power.fans(side,r.unpoweredFans.contains(side)?0:last,tick))unpowered.add(side);
        r.unpoweredFans.clear();r.unpoweredFans.addAll(unpowered);
        // Each pump books its rated shaft power on its loop's liquid at the last cycle's share; one whose driver gives none stops the cycle.
        double share=r.last==null||r.last.tripped()?0:r.last.alpha();
        var stopped=new ArrayList<Integer>();
        double reflux = r.pumpDensities.length > 0 ? r.pumpDensities[0] : Double.NaN;
        if (!pumps(power, u.members().reflux(), share, refluxVolumeFlow(r), reflux, tick)) stopped.add(ColumnUnit.Members.REFLUX_PUMP);
        for (int j = 0; j < u.members().pumparounds().size(); j++) {
            var modeled = share > 0 ? drawStream(r, u, t, Utility.pumparound(j), tick) : null;
            double density = j + 1 < r.pumpDensities.length ? r.pumpDensities[j + 1] : Double.NaN;
            double flow = share <= 0 ? 0 : modeled == null ? Double.NaN : modeled.massFlow() / density;
            if (!pumps(power, u.members().pumparound(j), share, flow, density, tick)) stopped.add(ColumnUnit.Members.pumparoundPump(j));
        }
        // Under vacuum, the pumps the products leave through: without one of them the column cannot hold its vacuum or empties nowhere.
        for (int k = 0; k < u.members().products().size(); k++) {
            var product = u.members().products().get(k);
            double density = k < r.productDensities.length ? r.productDensities[k] : Double.NaN;
            if (!pumps(power, product.movers(), share, productVolumeFlow(r, product, density), density, tick)) stopped.add(u.members().productPump(k));
        }
        double natural=Math.min(u.airSurface(),surface(u,unpowered));
        if(!(natural>0)&&stopped.isEmpty())return rooms;
        return rooms.withPower(natural>0?t.airFeed(u.airSurface()-natural,natural):rooms.airFeed(),natural>0,stopped.stream().mapToInt(Integer::intValue).toArray());
    }
    /** The volume flow of the product {@code pump} lifted over the last cycle, m³/s; NaN with no density of it, 0 where the cycle made none. */
    private double productVolumeFlow(Run run, ColumnUnit.ProductPump pump, double density) {
        if (run.last == null || run.last.tripped() || !(run.last.feedMoles() > 0) || run.lastTable == null) return 0;
        int row = run.lastTable.product(pump.port(), pump.index());
        return row < 0 ? 0 : mass(run.last.products().get(row).moles()) / (run.lastSeconds * density);
    }
    /** The pump is upstream of the distillate tee, so it handles both condensate returned and product withdrawn. */
    private double refluxVolumeFlow(Run run) {
        if (run.last == null || run.last.tripped() || !(run.last.feedMoles() > 0)) return 0;
        if (run.probes == null || run.pumpDensities.length == 0 || run.lastTable == null) return Double.NaN;
        int distillate = run.lastTable.product(Port.DISTILLATE, 0);
        double product = distillate < 0 ? 0 : mass(run.last.products().get(distillate).moles());
        double condensate = run.probes.refluxPerFeed() * run.last.feedMoles() + product;
        return condensate / (run.lastSeconds * run.pumpDensities[0]);
    }

    /**
     * A pump at the condenser and one at each draw use the accepted organic liquid ({@link #organicLiquid}, the free water
     * left out as the draw compositions leave it) without a new flash.
     */
    private double[] pumpDensities(@Nullable V3ColumnInspection inspection) {
        if (thermo == null || inspection == null) return new double[0];
        var input = inspection.input();
        var densities = new double[1 + input.pumparounds().size()];
        for (int i = 0; i < densities.length; i++) densities[i] = organicDensity(inspection, i == 0 ? 0 : input.pumparounds().get(i - 1).drawTray());
        return densities;
    }
    /** The density of the organic liquid at node {@code node}, kg/m³, or NaN where it has none. */
    private double organicDensity(V3ColumnInspection inspection, int node) {
        var at = inspection.nodes().get(node);
        if (inspection.input().chemistry() != null) return solventDensity(inspection, at);
        var oil = organicLiquid(at, inspection.input().componentBasis());
        if (!(Arrays.stream(oil).sum() > 0)) return Double.NaN;
        var empty = new double[oil.length];
        var liquid = thermo.state(at.temperatureKelvin(), at.pressurePascal(), empty, oil, empty);
        return thermo.liquidPhaseDensity(liquid, FluidThermodynamics.State.LIQUID);
    }
    /** The density of the whole liquid at node {@code at} of a column on water trays, its water with it, kg/m³, or NaN where it has none. */
    private double solventDensity(V3ColumnInspection inspection, V3ColumnInspection.Node at) {
        if (!(at.liquidMolPerSecond() > 0)) return Double.NaN;
        var basis = inspection.input().componentBasis();
        var liquid = new double[axis.size()];
        for (int c = 0; c < basis.componentCount(); c++) liquid[axis.indexOf(basis.componentId(c))] = at.liquidFractions().get(c);
        var none = new double[liquid.length];
        var bound = WaterTrays.on(thermo.catalog(), axis).network(liquid, at.temperatureKelvin(), V3Chemistry.WATER);
        return thermo.liquidPhaseDensity(thermo.state(at.temperatureKelvin(), at.pressurePascal(), none, none, bound), FluidThermodynamics.State.AQUEOUS);
    }
    /** The density of the liquid product {@code port} number {@code index} as {@code inspection} solved it, kg/m³; NaN for water, a gas, or with no inspection: the design liquid stands for it. */
    private double productDensity(@Nullable V3ColumnInspection inspection, Port port, int index) {
        if (thermo == null || inspection == null) return Double.NaN;
        var draws = inspection.input().sideDraws();
        return switch (port) {
            case DISTILLATE -> organicDensity(inspection, 0);
            case DRAW -> index < draws.size() ? organicDensity(inspection, draws.get(index).trayNumber()) : Double.NaN;
            case BOTTOMS -> organicDensity(inspection, inspection.nodes().size() - 1);
            default -> Double.NaN;
        };
    }

    /**
     * Each of a loop's pumps books power on {@code power}. The casings stand in parallel on one loop (owner decision D6 A
     * of the Codex GUI/runtime review): each takes an equal share of the loop's modeled circulation {@code loopFlow}, m³/s,
     * so their flows sum to the loop's. NaN stays NaN: with no estimate, {@link Power#pump} falls back on the casing's rating.
     * Each pumps the loop's liquid: {@code density}, kg/m³ (NaN: none), reaches every casing whole.
     */
    static boolean pumps(Power power,List<Long> movers,double share,double loopFlow,double density,long tick) {
        boolean all = true;
        double perPump = loopFlow / movers.size();
        for (long mover : movers) all &= power.pump(mover, share, perPump, density, tick);
        return all;
    }
    /** The bare tube of {@code u}'s fan sides in {@code sides}, m². */
    private double surface(ColumnUnit u,Set<Long> sides) {
        double out=0;for(long side:u.members().fans())if(sides.contains(side))out+=power.surface(side);
        return out;
    }

    /** The water trays of {@code t}'s column, or null for a column on oil or without a table. */
    private static @Nullable WaterTrays trays(@Nullable SplitTable t) {
        return t==null?null:t.absorber()?t.reference().solvent().trays():t.solvent()==null?null:t.solvent().trays();
    }

    /** One cycle at online tick {@code tick} (plan section 5). */
    private void cycle(Run r,long tick) {
        var u=topology.column(r.unit);
        // WP7a: a station of none stated becomes explicit at its first cycle, its moles' default profile.
        if(tagged()&&u.stations().stream().anyMatch(ColumnUnit.Station::implicitTags))topology.column(u=explicit(u,tags));
        var stations=new ArrayList<>(u.stations());
        // What each inlet had by the tick: its account less what arrived after it, an interval across the tick shared by time.
        var available=new HashMap<Long,Account>();var waiting=new HashMap<Long,SolidInventory>();var availableTags=new HashMap<Long,TagSet>();
        for(var s:u.stations()) {
            long device=at(u,s);if(!s.port().inlet()||device==0)continue;
            var later=Account.empty(weights.length);var laterSolids=SolidInventory.EMPTY;var laterTags=none();var queue=r.spans.get(device);
            if(queue!=null) {
                while(!queue.isEmpty()&&queue.peekFirst().end()<=tick)queue.removeFirst();
                for(var span:queue){double share=span.start()>=tick?1:(span.end()-tick)/(double)(span.end()-span.start());later=later.plus(span.arrived().part(share));laterSolids=laterSolids.plus(span.solids().scale(share));laterTags=laterTags.plus(times(span.tags(),share));}
            }
            var held=s.account().less(later);available.put(device,held);waiting.put(device,laterSolids);
            // WP7a: the tags as of the tick, as the moles: what the station holds less each later span's by the same share; a
            // station of none stated, the default profile on its moles as of the tick.
            availableTags.put(device,s.tags()==null?tags.defaults(held.moles()):less(tagsOf(s),laterTags));
        }
        var totals=u.totals();
        if(absorber(u)&&u.vessel()==0) {
            // Started by a version whose absorbers had two gas ports: what it holds stays, and the next Start builds its gas space.
            r.last=null;r.missing=new Condition.Active(Condition.SOLVE_REFUSED,"stop the column and start it again: it has no gas space yet");
            publish(r,List.of(),levels(r,u,setpoints(u),available,tick,false));return;
        }
        if(leaking(u)) {
            // The wall is through (LEAKING, WP8): the inlets close, as on a trip, and no solve is asked; only the constructor's
            // repair of the stopped column lifts it. Derived from the saved loss, so a reload holds it too.
            r.last=null;r.share=0;r.wallRate=0;
            publish(r,List.of(LEAKING),levels(r,u,running(u,r.table),available,tick,false));return;
        }
        if(r.table==null&&!(absorber(u)&&untreated(r,u,tick))) {
            if(!absorber(u))request(r,u,tick,DriftBands.Trigger.START,null);
            publish(r,List.of(),levels(r,u,setpoints(u),available,tick,false));return;
        }
        // Old rebuildable state has no accepted probe snapshot. Rebuild on the ordinary engine deadline, keeping its table meanwhile.
        if(r.rebuildProbes)request(r,u,tick,DriftBands.Trigger.START,null);
        var t=r.table;var feedStation=station(stations,Port.FEED,0);
        long feedDevice=feedStation==null?0:at(u,feedStation);
        // Of an absorber, what its solvent caught of the gas since the last cycle: the gas goes by in its gas space.
        var feedAvailable=feedDevice==0?Account.empty(weights.length):available.get(feedDevice);
        var solventStation=station(stations,Port.SOLVENT,0);
        var solventAvailable=solventStation==null?Account.empty(weights.length):available.get(solventStation.device());
        // The stream that brings the trays' liquid: an absorber's solvent, else the feed.
        var bringer=t.absorber()?solventStation:feedStation;var brought=t.absorber()?solventAvailable:feedAvailable;
        var solvent=t.solvent();var trays=trays(t);WaterTrays.Freed freed=null;
        r.ions=null;r.anion=r.cation=0;
        if(tagged()&&bringer!=null&&bringer.device()!=0&&brought.moles()[axis.size()-1]>0) {
            var held=availableTags.get(bringer.device());var charge=WaterTrays.charges(tags.aqueous(),held);
            freed=WaterTrays.freed(tags.aqueous(),held,axis.size());
            if(freed.none())freed=null;
            // Oil trays leave the ions to the receiver ({@link TopSplit}); a solve that finds water on them takes them as gases.
            else if(solvent==null){r.ions=scaled(freed.moles(),1/brought.total());freed=null;}
            else {
                // Ions have no moles: what the station held of them by the tick is its gas from here on, as the column's rows, bands and balances
                // count it. The station keeps its ions but those of what the cycle takes (below).
                brought=brought.plus(new Account(freed.moles(),freed.energy(solvent::arriving)));available.put(bringer.device(),brought);
                availableTags.put(bringer.device(),less(held,tags.set(freed.kg())));
                if(t.absorber())solventAvailable=brought;else feedAvailable=brought;
            }
            r.anion=charge[0]/brought.total();r.cation=charge[1]/brought.total();
            if(trays!=null)r.strong=trays.strong(charge[0],charge[1],brought.moles());
        }
        var steam=new ArrayList<Account>();
        for(int j=0;j<setpoints(u).steamPerFeed().length;j++){var s=station(stations,Port.STEAM,j);steam.add(s==null?Account.empty(weights.length):available.get(s.device()));}
        // The ejector's motive steam: what its account gives of the steam the ejector draws over the cycle.
        var motiveStation=station(stations,Port.MOTIVE,0);double drawn=motiveRate(u)*cycleSeconds();
        var motive=drawn>0?motive(u,available.get(motiveStation.device()),drawn,condensed(t)):ColumnCycle.Motive.NONE;
        double[] room=new double[t.products().size()],buffer=buffers(u,t),holds=new double[room.length];
        for(int k=0;k<room.length;k++) {
            var p=t.products().get(k);var s=station(stations,p.port(),p.index());if(s.device()==0)continue;
            // The account as of the fence: what the outlet gave after it is given back, a slice across it by time. Every slice
            // that started before it has booked (the cycle waited, portsThrough), so the room does not follow when jobs complete.
            double held=s.account().total()+givenSince(r,s.device(),tick-fence()),capacity=capacity(buffer[k],r.capacities.get(s.device()),held);
            r.capacities.put(s.device(),capacity);holds[k]=held;
            room[k]=Math.max(0,capacity-held);
        }
        var energy=r.enthalpy;
        // The cycle runs on the accepted set points with the unit's feed rate (W2): a requested one waits for its solve.
        var set=running(u,t);double designDemand=time().seconds(u.setpoints().designFeedRate()*CYCLE_TICKS);
        if(r.frozen!=null) {
            // A compound solidifies in the column (FROZEN): the inlets close, as on a trip, and a solve of the state the column
            // is given, or of requested set points the player moved, may lift it.
            r.last=null;
            if(r.refusedSetpoints!=null&&setpoints(u).intensivelyDiffers(r.refusedSetpoints)){r.refusedSetpoints=null;r.setpointRefusal=null;}
            if(feedAvailable.total()>0&&(!t.absorber()||solventAvailable.total()>0)) {
                var given=t.absorber()?contact(r,t,set,feedAvailable,solventAvailable,Double.MAX_VALUE,1,tick):attempted(set,feedAvailable,steam);
                var trigger=r.refusedSetpoints==null&&setpoints(u).intensivelyDiffers(t.reference().setpoints())?DriftBands.Trigger.SETPOINT
                        :DriftBands.check(t.reference(),t.held(),given,designDemand).map(DriftBands.Crossing::trigger).orElse(DriftBands.Trigger.CLOSURE);
                request(r,u,tick,trigger,given);
            }
            publish(r,List.of(),levels(r,u,set,available,tick,false));return;
        }
        double seconds=cycleSeconds(),clean=com.wormzjl.icheme.science.integrity.ColumnWear.capacity(u.trayFouling());ColumnCycle.Step ran;
        if(t.absorber())ran=contact(r,t,set,feedAvailable,solventAvailable,room[t.product(Port.BOTTOMS,0)],clean,tick);
        else {
        // Each duty passes no more than its utility has room for (C6b, W4): the heat owed as of the fence against its hold. An
        // air condenser holds at most what its built banks take with their fans at full speed (U2): past it, the column is limited.
        var pas=new double[t.pumparoundPerFeed().length];for(int j=0;j<pas.length;j++)pas[j]=room(r,u,t,Utility.pumparound(j),tick);
        // Fouled trays flood at their capacity left (WP8): 1 for clean trays, the cycle as before.
        var rooms=powered(r,u,t,tick,new ColumnCycle.Rooms(room(r,u,t,Utility.CONDENSER,tick),room(r,u,t,Utility.REBOILER,tick),pas,t.airFeed(u.airSurface())))
                .withTrays(clean);
        ColumnCycle.ProductEnergy priced=(k,n)->{double e=0;var h=energy[k];for(int i=0;i<n.length;i++)e+=n[i]*h[i];return e;};
        double whole=u.setpoints().designFeedRate()*bufferSeconds();
        var pass=new ColumnCycle.Pass(flash(u,t,set,freed==null?null:new Account(freed.moles(),freed.energy(solvent::arriving))),holds,whole);
        var b=ColumnCycle.step(t,set,seconds,feedAvailable,steam,room,rooms,motive,priced,pass,false);
        // Rule A stays while the steam is short and its shortage inside the bands of the refused state; then rule B tries once more. A
        // cycle that passes splits nothing a short steam could spoil.
        if(r.ruleA&&(b.passing()||Condition.find(b.conditions(),Condition.STEAM_SHORT)==null||r.refused==null||!same(r,r.refused.asked(),Beside.of(r),set,b,designDemand)))r.ruleA=false;
        ran=kettleService(u,r.ruleA?ColumnCycle.step(t,set,seconds,feedAvailable,steam,room,rooms,motive,priced,pass,true):b);
        // The buffers it passed into, as the next table finds them.
        if(ran.passing()&&ran.feedMoles()>0)for(int k=0;k<room.length;k++){var s=station(stations,t.products().get(k).port(),t.products().get(k).index());if(s.device()!=0)r.capacities.merge(s.device(),whole*ran.products().get(k).total()/ran.feedMoles(),Math::max);}
        }
        if(trays!=null) {
            var took=t.absorber()?ran.solvent():ran.feed();
            foaming(r,u,t,took,ran.feed(),took.total()>0?SolventFoaming.Dirt.of(tags,tagged()?availableTags.get(bringer.device()):null,took.total()/brought.total(),bringer.solids().less(waiting.get(bringer.device())).massKg()):SolventFoaming.Dirt.NONE);
        }
        final var step=noted(r,ran);
        r.last=step;
        r.lastTable=t;
        r.lastSeconds=seconds;
        r.lastTrayCapacity=clean;
        // The fans at the feed the cycle took, and their power by the cube of their speed (HeatSides.fanPower). Banks without
        // power (W5) hold what natural draught holds; the powered ones the rest. A passing cycle owes the condenser what its one stage gave it: counted as the feed whose overhead gives as much.
        double natural=Math.min(u.airSurface(),surface(u,r.unpoweredFans)),driven=u.airSurface()-natural,airTaken=step.passing()?t.condenserPerFeed()<0?(step.condenser()-step.motiveDuty())/t.condenserPerFeed()/seconds:0:step.feedMoles()/seconds;
        // The motive steam's heat, as the feed whose overhead gives as much.
        if(step.motiveDuty()<0&&t.condenserPerFeed()<0)airTaken+=step.motiveDuty()/t.condenserPerFeed()/seconds;
        if(natural>0)airTaken=Math.max(0,airTaken-t.airFeed(0,natural));
        r.fans=natural>0&&!(driven>0)?(Double.isNaN(t.fans(u.airSurface(),airTaken))?Double.NaN:0):t.fans(driven,airTaken);
        r.fanPower=Double.isNaN(r.fans)?Double.NaN:com.wormzjl.icheme.science.equipment.HeatSides.fanPower(driven,r.fans);
        if(step.tripped()) {
            // A table with no bottoms to pass the feed to (every other trip passes, ColumnCycle.step): the inlets close, a solve
            // of the state the column was given may lift it. Where rule B's steam is short the solve is the steam's, whose refusal brings rule A;
            // else of the first band the state left, else the closure's.
            if(feedAvailable.total()>0) {
                var given=attempted(set,feedAvailable,steam);
                var trigger=Condition.find(step.conditions(),Condition.STEAM_SHORT)!=null?DriftBands.Trigger.STEAM_RATIO
                        :DriftBands.check(t.reference(),t.held(),given,designDemand).map(DriftBands.Crossing::trigger).orElse(DriftBands.Trigger.CLOSURE);
                request(r,u,tick,trigger,given);
            }
            publish(r,step.conditions(),levels(r,u,set,available,tick,false));return;
        }
        // WP7a: the tags the cycle took, by the same uniform share of each inlet as its moles (Account.part), split into the
        // products by plan 5.4's rule (TagSplit); what has no product to go to stays at the feed.
        TagSplit.Result tagShares=null;
        var products=new ArrayList<>(step.products());r.sourPh=Double.NaN;r.residence=0;r.conversions=null;double deposit=0;
        // The compounds the tower took apart and bound again, moles made and used at no energy of their own: the heat of absorption stands
        // in the bound compounds' enthalpy, which the products' prices hold. Any amine counts here, whichever stream brought it: it is what closes the books.
        var bound=solvent==null||step.passing()?null:rebound(t,trays,step);
        int waterRow=axis.size()-1;
        if(bound!=null)topology.converted(bound,0,Map.of());
        double passed=brought.total()>0?(t.absorber()?step.solvent().total():step.feedMoles())/brought.total():0;
        if(freed!=null) {
            // The ions of what the cycle takes become their gas in the inlet, at the molecule's enthalpy in the solved feed, so the feed keeps
            // its temperature: an ion carries none in the network. A rounding more than taken stays in the inlet, so the take never passes what is there.
            int i=stations.indexOf(bringer);double part=Math.min(1,(1+1e-12)*passed);
            var gas=new Account(freed.moles(),freed.energy(solvent::arriving)).part(part);var gone=times(tags.set(freed.kg()),part);
            bringer=bringer.withAccount(bringer.account().plus(gas)).withTags(AccountTags.of(less(tagsOf(bringer),gone),bringer.tags(),tags));
            if(t.absorber())solventStation=bringer;else feedStation=bringer;
            stations.set(i,bringer);topology.converted(gas.moles(),gas.energy(),byId(gone,1));
        }
        if(tagged()) {
            var pooled=new double[tags.tagCount()][axis.size()];var pooledMoles=new double[axis.size()];
            // On water trays the ejector's steam meets none of what they hold: what it carries goes with it ({@link SplitTable#motive}).
            int beside=solvent==null?-1:t.product(Port.DISTILLATE,0);TagSet besideTags=null;
            for(int j=-1;j<=steam.size()+1;j++) {
                // The ejector's motive steam after the steams: it joins the overhead, and its tags leave as its moles do. An absorber's solvent last.
                boolean ejected=j==steam.size();
                var s=j<0?feedStation:ejected?motiveStation:j>steam.size()?solventStation:station(stations,Port.STEAM,j);long device=s==null?0:at(u,s);if(device==0)continue;
                var have=available.get(device);var took=taken(step,s);
                double share=have.total()>0?took.total()/have.total():0;if(!(share>0))continue;
                var taken=times(availableTags.get(device),share);var kg=taken.kg();
                r.took.put(device,new Took(took.moles(),taken));
                if(ejected&&beside>=0)besideTags=taken;
                else {
                    for(int q=0;q<kg.length;q++)for(int c=0;c<kg[q].length;c++)pooled[q][c]+=kg[q][c];
                    var n=took.moles();for(int c=0;c<n.length;c++)pooledMoles[c]+=n[c];
                }
                int i=stations.indexOf(s);stations.set(i,s.withTags(AccountTags.of(less(tagsOf(s),taken),s.tags(),tags)));
            }
            if(bound!=null)for(int c=0;c<bound.length;c++)pooledMoles[c]=Math.max(0,pooledMoles[c]+bound[c]);
            var productMoles=new double[t.products().size()][];for(int k=0;k<productMoles.length;k++)productMoles[k]=step.products().get(k).moles();
            // WP7d (plan 7.2, 8.2, 8.5): what the cycle sends to the bottoms stands in the sump for its residence time, the
            // normal level's volume over the bottoms' volume flow, and the bottom's records act on it (BottomSite) before
            // TopSplit reads the acid it made and TagSplit the cores and fines. The site's result is applied here, in one
            // place: its tags' net consumption and its heat through the ledger (no moles), the heat off the bottoms' energy,
            // the deposit into the trays' solid share below. T3 stage 3: the cracking's change of moles joins it here, as
            // TopSplit's block moves its compounds: the law's gases (and hydrogen sulfide) to the off-gas where the table has
            // one, the rest in the bottoms, each at its product's price; the ledger books the moles made and their energy less
            // the heat the cracking took.
            int bottom=t.product(Port.BOTTOMS,0);
            if(bottom>=0&&!step.passing()&&t.sump().known()&&!bottomRecords.isEmpty()) {
                var bm=productMoles[bottom];double n=0;for(double v:bm)n+=v;
                double tau=t.sump().residence(n,cycleSeconds());
                if(tau>0) {
                    var site=BottomSite.apply(tags,bottomRecords,pooled,pooledMoles,bm,t.products().get(bottom).temperature(),
                            new com.wormzjl.icheme.science.reaction.Reaction.Hold(tau,tau*kettlePools(u)/t.sump().volume(),com.wormzjl.icheme.science.integrity.WallState.HOURS_PER_YEAR/integrity.get().yearProcessHours()),solvent(t,bm));
                    pooled=site.pooled();r.residence=tau;r.conversions=site.share();deposit=site.depositKg();
                    var consumed=new TreeMap<String,Double>();
                    for(int q=0;q<site.consumed().length;q++)if(site.consumed()[q]!=0)consumed.merge(tags.tags().get(q).id(),site.consumed()[q],Double::sum);
                    var made=new double[axis.size()];double joule=-site.heat();
                    // An absorber's treated gas has no account: what forms in its sump leaves with the solvent.
                    int offGas=t.absorber()?-1:t.product(Port.OFF_GAS,0);var gases=crackingGases();
                    for(int c=0;c<made.length;c++) {
                        double d=site.moles()[c];if(d==0)continue;
                        int k=offGas>=0&&gases[c]?offGas:bottom;var a=products.get(k);var m=a.moles();m[c]+=d;
                        products.set(k,new Account(m,a.energy()+d*r.enthalpy[k][c]));joule+=d*r.enthalpy[k][c];made[c]+=d;productMoles[k][c]+=d;pooledMoles[c]+=d;
                    }
                    if(site.heat()!=0){var a=products.get(bottom);products.set(bottom,new Account(a.moles(),a.energy()-site.heat()));}
                    topology.converted(made,joule,consumed);
                }
            }
            // WP7c (plan 7.4, 8.3): the acid and base gases leave at the top and split on the sour water in the receiver; their
            // rows do not reach TagSplit. The products below are the step's with the compounds moved (energy at each product's
            // own price); the conversion is booked in the ledger.
            var plan=tags.aqueous();TopSplit.Result top=null;
            // In water on the trays a strong acid does not distil: it stands in the bottoms' water, and so does all else dissolved there
            // (degraded amine, neutral salts).
            double[] salts=null;double[][] water=null;
            if(solvent!=null&&bottom>=0) {
                // The gases left with the trays' rows. What a liquid product holds of them is ionised again there, at the molecule's enthalpy in it:
                // the share the solve found, or, of a feed that passed no tray, all that arrived as ions, at the price it came at.
                plan=null;salts=WaterTrays.stays(tags,pooled);water=new double[products.size()][tags.tagCount()];
                var back=new double[axis.size()];var made=new double[tags.tagCount()][axis.size()];double joule=0;boolean ionised=false;
                var chemistry=tags.aqueous();
                for(int k=0;k<products.size()&&chemistry!=null;k++) {
                    if(t.products().get(k).port()==Port.OFF_GAS)continue;
                    var a=products.get(k);var n=a.moles();double[] ions;double left=0;
                    if(!step.passing())ions=solvent.ions(k,n);
                    else {ions=new double[n.length];if(freed!=null&&k==bottom)for(int c=0;c<n.length;c++)ions[c]=Math.min(n[c],freed.moles()[c]*Math.min(1,passed));}
                    for(int m:chemistry.tagged()) {
                        int c=chemistry.compound(m);double x=chemistry.strong(m)?0:ions[c];if(!(x>0))continue;
                        double kg=x*chemistry.molarMass(m);
                        n[c]-=x;back[c]-=x;left+=x*(step.passing()?solvent.arriving(c):solvent.leaving(k,c));water[k][chemistry.tag(m)]+=kg;made[chemistry.tag(m)][waterRow]+=kg;ionised=true;
                    }
                    products.set(k,new Account(n,a.energy()-left));productMoles[k]=n.clone();joule-=left;
                }
                if(ionised)topology.converted(back,joule,byId(tags.set(made),-1));
            } else if(t.absorber()) {
                // An absorber has no receiver for a top to split on: what is dissolved goes down with the solvent, where there is one.
                plan=null;
                if(productMoles[bottom][waterRow]>0)salts=WaterTrays.stays(tags,pooled);
            }
            if(plan!=null&&thermo!=null) {
                int gas=t.product(Port.OFF_GAS,0),liquid=t.product(Port.DISTILLATE,0),sour=t.product(Port.SOUR_WATER,0);
                double kelvin=sour<0?Double.NaN:t.products().get(sour).temperature(),pascal=sour<0?Double.NaN:t.products().get(sour).pressure();
                var phases=new double[][]{gas<0?null:productMoles[gas],liquid<0?null:productMoles[liquid],sour<0?null:productMoles[sour]};var vapour=new boolean[]{true,false,false};
                top=TopSplit.split(plan,pooled,pooledMoles,productMoles,t,gas,liquid,sour,kelvin,
                        compound->com.wormzjl.icheme.science.fluid.network.SoluteExchange.fugacityPerMole(thermo,kelvin,pascal,compound,phases,vapour),weights[plan.water()]);
                pooled=top.rest();r.sourPh=top.pH();
                var made=new double[axis.size()];double joule=0;var consumed=new TreeMap<String,Double>();
                for(int k=0;k<products.size();k++) {
                    var a=products.get(k);var n=a.moles();double e=a.energy(),change=0;boolean moved=false;
                    for(int c=0;c<n.length;c++) {
                        double d=top.change()[k][c];if(d==0)continue;
                        n[c]=top.after()[k][c];e+=d*r.enthalpy[k][c];joule+=d*r.enthalpy[k][c];made[c]+=d;change+=Math.abs(d);moved=true;
                    }
                    if(moved){products.set(k,new Account(n,e));if(a.total()>0)largestMove=Math.max(largestMove,change/a.total());}
                }
                for(int m:plan.tagged())consumed.merge(tags.tags().get(plan.tag(m)).id(),top.consumed()[m],Double::sum);
                topology.converted(made,joule,consumed);
            }
            if(besideTags!=null){var n=step.motive().moles();for(int c=0;c<n.length;c++)productMoles[beside][c]=Math.max(0,productMoles[beside][c]-n[c]);}
            // What an absorber's cycle takes leaves at the bottom, all of it: the treated gas took its own tags on in the network.
            tagShares=t.absorber()?sunk(pooled,products.size(),bottom):TagSplit.split(tags,pooled,pooledMoles,productMoles,bottom);
            if(besideTags!=null){var kg=besideTags.kg();for(int q=0;q<kg.length;q++)for(int c=0;c<kg[q].length;c++)tagShares.products()[beside][q][c]+=kg[q][c];}
            if(top!=null) {
                var shares=tagShares.products();var rows=top.tags();
                for(int k=0;k<shares.length;k++)for(int q=0;q<shares[k].length;q++)for(int c=0;c<shares[k][q].length;c++)shares[k][q][c]+=rows[k][q][c];
                var left=tagShares.kept();for(int q=0;q<left.length;q++)for(int c=0;c<left[q].length;c++)left[q][c]+=top.kept()[q][c];
            }
            if(salts!=null)for(int q=0;q<salts.length;q++)tagShares.products()[bottom][q][waterRow]+=salts[q];
            if(water!=null)for(int k=0;k<water.length;k++)for(int q=0;q<water[k].length;q++)tagShares.products()[k][q][waterRow]+=water[k][q];
            var kept=tags.set(tagShares.kept());
            // What has no product to go to stays at the inlet that holds what dissolves it: an absorber's solvent, else the feed.
            if(bringer!=null&&!kept.zero()){int i=stations.indexOf(station(stations,bringer.port(),bringer.index()));var s=stations.get(i);stations.set(i,s.withTags(AccountTags.of(tagsOf(s).plus(kept),s.tags(),tags)));}
        }
        // What the cycle left of the ions is no gas of the station's.
        if(freed!=null)available.put(bringer.device(),brought.less(new Account(freed.moles(),freed.energy(solvent::arriving)).part(Math.max(0,1-passed))));
        for(var s:stations) {
            var taken=taken(step,s);
            if(taken!=null&&at(u,s)!=0)clamp(at(u,s),PortAccounts.beyond(s.account().moles(),taken.moles()));
        }
        replace(stations,Port.FEED,0,a->a.less(step.fromFeed()).plus(step.stays()));
        if(drawn>0)replace(stations,Port.MOTIVE,0,a->a.less(step.motive()));
        if(solventStation!=null)replace(stations,Port.SOLVENT,0,a->a.less(step.solvent()));
        for(int j=0;j<steam.size();j++){var taken=step.steam().get(j);replace(stations,Port.STEAM,j,a->a.less(taken));}
        for(var e:available.entrySet())for(var s:stations)if(s.port().inlet()&&at(u,s)==e.getKey()){var taken=taken(step,s);if(taken!=null)e.setValue(e.getValue().less(taken));}
        // Every solid that arrived by the tick goes to the bottoms (plan 5.2); a table with no bottoms leaves them at the inlet.
        var solids=SolidInventory.EMPTY;
        if(t.product(Port.BOTTOMS,0)>=0)for(int i=0;i<stations.size();i++){var s=stations.get(i);var later=s.port().inlet()?waiting.get(at(u,s)):null;if(later!=null&&!s.solids().empty()){solids=solids.plus(s.solids().less(later));stations.set(i,s.withSolids(later));}}
        var paid=repay(t,stations,products,tagShares);
        var settled=settle(u,t,set,stations,products,tagShares);
        for(int k=0;k<t.products().size();k++) {
            var p=t.products().get(k);var product=products.get(k);var moved=p.port()==Port.BOTTOMS&&p.index()==0?solids:SolidInventory.EMPTY;
            var s=station(stations,p.port(),p.index());if(s.device()==0)continue;
            // The product's tags (WP7a) join its station's before its moles do: a station of none stated is its moles' default first.
            var share=tagShares==null?null:tags.set(tagShares.products()[k]);
            if(share!=null){int i=stations.indexOf(s);stations.set(i,s.withTags(AccountTags.of(tagsOf(s).plus(share),s.tags(),tags)));}
            replace(stations,p.port(),p.index(),a->a.plus(product));
            if(!moved.empty())stations.set(stations.indexOf(station(stations,p.port(),p.index())),station(stations,p.port(),p.index()).withSolids(s.solids().plus(moved)));
            if(product.total()>0||!moved.empty()||share!=null&&!share.zero())r.credits.computeIfAbsent(s.device(),d->new ArrayDeque<>()).addLast(new Credit(tick,product,moved,share));
        }
        var in=step.taken();
        // An absorber's treated gas is none of the cycle's: it went by.
        var out=Account.empty(weights.length);for(int k=0;k<products.size();k++)if(!t.absorber()||k==t.product(Port.BOTTOMS,0))out=out.plus(products.get(k));
        out=out.plus(paid);
        double condensed=step.condenser();
        if(settled!=null) {
            // What boiled out of the store is in the products above; it leaves the store, and so does the heat the condenser took of it.
            for(var p:settled.liquid().rose())out=out.less(p);
            out=new Account(out.moles(),out.energy()+settled.liquid().condenser());condensed+=settled.liquid().condenser();
            int i=stations.indexOf(station(stations,Port.BOTTOMS,0));var s=stations.get(i).withAccount(settled.liquid().store());
            stations.set(i,settled.tags()==null?s:s.withTags(AccountTags.of(settled.tags(),s.tags(),tags)));
        }
        double pumparounds=0;for(double q:step.pumparounds())pumparounds+=q;
        totals=new ColumnUnit.Totals(totals.taken().plus(in).less(step.stays()),totals.produced().plus(out),totals.reboiler()+step.reboiler(),totals.condenser()+condensed,totals.pumparounds()+pumparounds);
        // The trays foul and the wall is lost with the solid share of what the cycle took (WP8, plan section 13.1), booked in
        // the same update as the totals.
        var settings=integrity.get();
        // The bottom's tray deposit (WP7d, plan 8.5) counts as solid the cycle took.
        r.share=com.wormzjl.icheme.science.integrity.ColumnWear.share(solids.massKg()+deposit,mass(step.feed().moles())+mass(step.solvent().moles()));
        double fouling=settings.fouling()?com.wormzjl.icheme.science.integrity.ColumnWear.foul(u.trayFouling(),r.share,seconds,settings.asymptoteProcessHours()*3600):u.trayFouling();
        // WP7g: the column is one wall, lost at its worst spot's rate (ColumnParts.rating): the feed as it entered, the bottom, the
        // draws, the top and the condenser on the fluid each sees, read from this cycle's own feed, products and tags when it
        // took feed; a cycle that took none keeps the last spots' corrosion. The solids erode the bottom spot alone, at this
        // cycle's own share (none on a cycle that took no feed), added to it before the largest is taken, every cycle. Without
        // the network's standard the bottom's erosion alone.
        if(step.feedMoles()>0) {
            double[][] feedKg=null;var carried=step.feed().moles();
            if(tagged()&&feedDevice!=0&&feedAvailable.total()>0) {
                double part=step.fromFeed().total()/feedAvailable.total();var held=availableTags.get(feedDevice);
                // What came as ions wets the nozzle as ions, as it did the pipe.
                if(freed!=null&&!t.absorber()){held=held.plus(tags.set(freed.kg()));var gas=freed.moles();for(int i=0;i<gas.length;i++)carried[i]=Math.max(0,carried[i]-part*gas[i]);}
                feedKg=times(held,part).kg();
            }
            var registration=feedDevice==0?null:topology.active().get(feedDevice);
            var spots=spots(r,t,step.feed(),carried,t.absorber()?gasPressure(u):registration==null?Double.NaN:registration.spec().pressure(),feedKg,products,tagShares==null?null:tagShares.products(),step.feedMoles());
            r.spots=spots==null?List.of():spots;
        }
        double eroded=settings.erosion()&&step.feedMoles()+step.solvent().total()>0?com.wormzjl.icheme.science.integrity.ColumnWear.solids(u.material(),r.share):0;
        var rating=r.spots.isEmpty()?new com.wormzjl.icheme.science.integrity.ColumnParts.Rating(null,eroded,eroded>0?com.wormzjl.icheme.science.integrity.Mechanism.EROSION:null,false,Double.NaN)
                :com.wormzjl.icheme.science.integrity.ColumnParts.rating(r.spots,u.material(),settings.corrosion(),p->p.kind()==com.wormzjl.icheme.science.integrity.ColumnParts.Kind.BOTTOM?eroded:0);
        r.wallRate=rating.rate();r.wallMechanism=rating.mechanism();r.wallWet=rating.wet();r.wallPh=rating.ph();r.wallPart=rating.part();
        double loss=com.wormzjl.icheme.science.integrity.ColumnWear.lose(u.wallLoss(),r.wallRate,seconds,settings.yearProcessHours(),WorldTopologyLedger.IntegrityFacts.MAX_LOSS);
        topology.column(u.withStations(true,stations).withTotals(totals).withWear(fouling,loss));
        // The totals book every duty whole; each utility is owed its duty (W4), the condenser's water its share, the air the rest
        // (COOLER_MODEL_PLAN.md section 6). A duty with no utility side is the column's own, in the totals alone.
        owed(r,u,tick,Utility.CONDENSER,-condensed*t.waterShare());
        owed(r,u,tick,Utility.REBOILER,-step.reboiler());
        for(int j=0;j<step.pumparounds().length;j++)owed(r,u,tick,Utility.pumparound(j),-step.pumparounds()[j]);
        var unmetered=levels(r,u,set,available,tick,true);
        // A refusal of set points the player has since moved from is forgotten: what now stands is solved once.
        if(r.refusedSetpoints!=null&&setpoints(u).intensivelyDiffers(r.refusedSetpoints)){r.refusedSetpoints=null;r.setpointRefusal=null;}
        // The state that did not boil is behind: this one does, inside its bands or not. Any other refusal stands by its bands.
        // A passing cycle (L1) took no steam, or what its sump condensed: its solve is of the state it was given.
        var given=step.passing()?attempted(set,feedAvailable,steam):step;
        if(r.refused!=null&&r.refused.unboiled()&&t.unboiled()&&step.feedMoles()>0&&ColumnCycle.boils(t,step.feed(),given.steam(),given.feedMoles()))r.refused=null;
        // Rule A holds the inputs inside the bands itself: its short steam is still refused.
        if(step.feedMoles()>0)r.served=solved(r)&&!r.ruleA&&!step.passing()&&DriftBands.check(t,given,designDemand).isEmpty()&&beside(r,t,step)==null;
        // A new solve where the state taken left the table's bands, or the requested set points moved from the accepted ones
        // and were not refused (plan section 6, W2); a passing cycle's is as a trip's, the closure's where no band was left.
        // An absorber's first solve takes the set points as they stand, once both of its streams run.
        DriftBands.Trigger trigger=!t.untreated()&&r.refusedSetpoints==null&&setpoints(u).intensivelyDiffers(t.reference().setpoints())?DriftBands.Trigger.SETPOINT
                :DriftBands.asks(t,given,designDemand,r.standing,step.passing()?DriftBands.Trigger.CLOSURE:beside(r,t,step)).map(DriftBands.Crossing::trigger).orElse(null);
        // An absorber's solve takes both of its streams (V3 refuses one by its kind): what stands serves until they are there.
        if(trigger!=null&&step.feedMoles()>0&&(!t.absorber()||step.solvent().total()>0))request(r,u,tick,trigger,given);
        publish(r,step.conditions(),unmetered);
    }
    /** The amines of {@code bottoms} (mol), for the loss of {@code t}'s hot hold-up; none on oil trays. */
    private static List<BottomSite.Solvent> solvent(SplitTable t,double[] bottoms) {
        double litres=Arrays.stream(bottoms).sum()*t.sump().molarVolume()*1000;
        return t.solvent()==null||!(litres>0)?List.of():t.solvent().trays().held(bottoms).stream().map(a->new BottomSite.Solvent(a.id(),a.place(),a.moles(),a.carbonated(),a.moles()/litres)).toList();
    }
    /** The liquid in the reboiler's kettles, m³: each shell's pool to the top of its bundle, less the tubes; 0 without a kettle. */
    double kettlePools(ColumnUnit u) {
        double volume=0;
        for(long side:u.utilities().reboiler()) {
            var shell=topology.active().get(partnerOf(side));
            if(shell==null||shell.device().heat()==null||shell.device().heat().unit()!=com.wormzjl.icheme.science.equipment.HeatSides.Unit.KETTLE||shell.spec().geometry()==null)continue;
            volume+=com.wormzjl.icheme.science.equipment.HeatSides.kettlePool(shell.spec().geometry());
        }
        return volume;
    }
    /** What {@code step}'s products hold of the amines, the gases they bind and what these make less what it took, mol per compound of the axis. */
    private double @Nullable [] rebound(SplitTable t,WaterTrays trays,ColumnCycle.Step step) {
        var took=new ArrayList<>(List.of(step.fromFeed(),step.motive(),step.solvent()));took.addAll(step.steam());
        if(took.stream().noneMatch(a->trays.amines(a.moles())>0))return null;
        var made=new double[axis.size()];
        for(int c:trays.reacting()) {
            double n=0;
            for(var a:took)n-=a.moles()[c];
            n+=step.stays().moles()[c];
            for(int k=0;k<step.products().size();k++)if(!t.absorber()||k!=t.product(Port.OFF_GAS,0))n+=step.products().get(k).moles()[c];
            made[c]=n;
        }
        return made;
    }
    /** What {@code step} took from station {@code s}, or null where it takes nothing from it. */
    private static @Nullable Account taken(ColumnCycle.Step step,ColumnUnit.Station s) {
        return switch(s.port()) {
            case FEED->s.index()==0?step.fromFeed():null;
            case STEAM->s.index()<step.steam().size()?step.steam().get(s.index()):null;
            case MOTIVE->step.motive();
            case SOLVENT->step.solvent();
            default->null;
        };
    }
    /**
     * The motive steam unit {@code u}'s steam ejector draws while the column runs, mol/s
     * ({@link com.wormzjl.icheme.science.machine.SteamEjector#ratedSteam} at the design's top pressure), whatever the column
     * feeds; 0 for a column without one.
     */
    private double motiveRate(ColumnUnit u) {
        var s=u.station(Port.MOTIVE,0);var held=u.members().lifting(Port.OFF_GAS,0);
        if(s==null||s.device()==0||held.isEmpty())return 0;
        var design=solves.design(u);int water=axis.indexOf(SplitTable.WATER);
        return design!=null&&water>=0&&mover(held.getFirst()) instanceof FlowControl.Ejector ejector?ejector.design().ratedSteam(design.topPressurePascal())/weights[water]:0;
    }
    /**
     * Each product's buffer, mol: {@link #bufferSeconds} of its make at the design feed rate, and of the motive steam that
     * leaves with it (the receiver behind an ejector takes both). An absorber has the one, its sump's, of its solvent's set flow.
     */
    private double[] buffers(ColumnUnit u,SplitTable t) {
        double rate=u.setpoints().designFeedRate();
        double[] out=new double[t.products().size()];
        if(absorber(u)) {
            double each=solventMolarMass(t,u.station(Port.SOLVENT,0).account());
            out[t.product(Port.BOTTOMS,0)]=each>0?setpoints(u).solventFlow()/each*bufferSeconds():0;return out;
        }
        double motive=motiveRate(u);double[][] with=motive>0?t.motive(water(motive*bufferSeconds())):null;
        for(int k=0;k<out.length;k++)out[k]=rate*bufferSeconds()*t.perFeed(k)+(with==null?0:Arrays.stream(with[k]).sum());
        return out;
    }
    /**
     * The buffer an outlet that holds {@code held} mol has: {@code buffer}, the table's in force, or the one it had {@code before} (null: none)
     * while it still holds more than the table's. A receiver does not shrink when the column makes less of its product: what it
     * holds leaves first, and only what comes on top of the old level fills it.
     */
    static double capacity(double buffer,@Nullable Double before,double held){return before!=null&&held>buffer?Math.max(before,buffer):buffer;}
    /** {@code moles} of water on the axis. */
    private double[] water(double moles) {
        var out=new double[weights.length];out[axis.indexOf(SplitTable.WATER)]=moles;
        return out;
    }
    /** What a motive account holding {@code held} gives of the {@code drawn} mol the ejector of {@code u} draws over a cycle, and what the ejector needs, for the status line. */
    private ColumnCycle.Motive motive(ColumnUnit u,Account held,double drawn,double condensed) {
        double share=Math.min(1,held.total()/drawn);
        return new ColumnCycle.Motive(held.part(share<1?1:drawn/held.total()),share,String.format(Locale.ROOT,"the ejector needs %.2f kg/s of steam at %.0f kPa or more",
                drawn*weights[axis.indexOf(SplitTable.WATER)]/cycleSeconds(),com.wormzjl.icheme.science.machine.SteamEjector.LEAST_MOTIVE/1000),condensed);
    }
    /** J/mol of water where an ejector's steam condenses into the distillate of water trays ({@link SplitTable#motive}); NaN where {@code t}'s prices are water's own. */
    private double condensed(SplitTable t) {
        int k=t.solvent()==null||thermo==null?-1:t.product(Port.DISTILLATE,0);if(k<0)return Double.NaN;
        var p=t.products().get(k);double[] none=new double[weights.length];
        return thermo.state(p.temperature(),p.pressure(),none,none,water(1)).enthalpy();
    }
    /** The state a tripped cycle was given: the feed it holds at the set rate, the steam at its ratios (both of {@code set}). */
    private ColumnCycle.Step attempted(Setpoints set,Account feed,List<Account> steam) {
        double seconds=cycleSeconds(),demand=set.feedRate()*seconds;
        var feedTaken=feed.part(Math.min(1,demand/feed.total()));
        var steamTaken=new ArrayList<Account>();double[] ratios=set.steamPerFeed();
        for(int j=0;j<steam.size();j++){var s=steam.get(j);double want=ratios[j]*feedTaken.total();steamTaken.add(s.total()>0?s.part(Math.min(1,want/s.total())):s);}
        return new ColumnCycle.Step(1,feedTaken,steamTaken,List.of(),0,new double[0],0,0,List.of());
    }
    /**
     * Each port's level after the cycle at {@code tick}, and its rate from there: what the column demands of an inlet (none:
     * {@code demanding} false), what an outlet gives ({@link #giveRate}). The plans of the slices from the tick (plus the fence)
     * on read them; the island whose plan they move solves from there ({@link #woken}), as does a utility side's whose heat the
     * cycle moved ({@link #handed}), and all of them at the cycle a new table applies at.
     */
    private Condition.Active levels(Run r,ColumnUnit u,Setpoints set,Map<Long,Account> available,long tick,boolean demanding) {
        Condition.Active unmetered=null;boolean anew=r.applied==tick;
        // The accounts as this cycle left them: {@code u} may be the unit it found.
        var left=topology.column(r.unit);
        for(var s:left.stations()) {
            if(s.device()==0)continue;
            var log=r.levels.computeIfAbsent(s.device(),d->new ArrayDeque<>());
            if(!s.port().inlet()) {
                var credits=r.credits.get(s.device());var made=credits==null?null:credits.peekLast();
                double total=s.account().total(),held=total+givenSince(r,s.device(),tick-fence()),molarMass=molar(s.account().moles());
                int product=r.table==null?-1:r.table.product(s.port(),s.index());
                // Round-off, or what the take margin left, is no stream (outletPlan).
                double least=product<0?0:least(u,r.table,product);boolean stream=held*molarMass>TRACE_KG&&!(held<least);
                var level=new Level(tick,held,stream?giveRate(made,held*molarMass,bufferSeconds(),product<0?0:buffers(u,r.table)[product]*molarMass)/molarMass:0,molarMass);log.addLast(level);
                long start=tick+fence();var owner=registry.owner(s.device());
                coordinator.portPlanned(owner,s.device(),anew,start,n->outletPlan(owner,left,r,s,n,new IslandClock.Slice(start,start+CYCLE_TICKS,1)));
                continue;
            }
            // An empty account has no composition yet: its valve meters the design's feed, or water for the steam (not the
            // port's own contents, which before the first arrival are whatever filled the pipe).
            double molarMass=molar(available.get(s.device()).moles());
            if(s.port()==Port.SOLVENT)molarMass=solventMolarMass(r.table,available.get(s.device()));
            else if(!(molarMass>0)){int water=axis.indexOf(SplitTable.WATER);molarMass=s.port()==Port.FEED?(r.table==null?0:molar(r.table.reference().feedFractions())):water<0?0:weights[water];}
            double rate=!demanding?0:switch(s.port()){case FEED->set.feedRate();case MOTIVE->motiveRate(u);
                case SOLVENT->molarMass>0?set.solventFlow()/molarMass:0;default->set.feedRate()*set.steamPerFeed()[s.index()];};
            // Nothing to meter by (steam on an axis without water): the inlet demands nothing, and the status line says why.
            if(rate>0&&!(molarMass>0)){rate=0;unmetered=new Condition.Active(Condition.UNMETERED,0,s.index(),String.format(Locale.ROOT,"the %s inlet takes nothing: no molar mass to meter it by",s.port().name().toLowerCase(Locale.ROOT)));}
            var level=new Level(tick,available.get(s.device()).total(),rate,molarMass);log.addLast(level);
            double target=inletTarget(level,inletAimSeconds(),u.setpoints().designFeedRate());
            coordinator.portPlanned(registry.owner(s.device()),s.device(),anew,tick+fence(),n->new PortPlan(n.id(),s.valve(),target,0,null).at(follows(r,left,s.device(),tick)));
        }
        for(var utility:utilities(u))for(long side:sides(u,utility))woken(side,handed(r,u,utility,side,tick),1,anew,tick+fence());
        if(u.vessel()!=0)meets(r,u,demanding,anew,tick);
        return unmetered;
    }
    /** The latest entry of {@code log} at or before {@code through}, after dropping every older one, or null. */
    private static <T> T asOf(ArrayDeque<T> log,java.util.function.ToLongFunction<T> tick,long through) {
        if(log==null)return null;
        while(log.size()>1){var it=log.iterator();it.next();if(tick.applyAsLong(it.next())<=through)log.removeFirst();else break;}
        var first=log.peekFirst();return first!=null&&tick.applyAsLong(first)<=through?first:null;
    }
    private static ColumnUnit.Station station(List<ColumnUnit.Station> stations,Port port,int index) {
        for(var s:stations)if(s.port()==port&&s.index()==index)return s;
        return null;
    }
    private static void replace(List<ColumnUnit.Station> stations,Port port,int index,java.util.function.UnaryOperator<Account> change) {
        for(int i=0;i<stations.size();i++){var s=stations.get(i);if(s.port()==port&&s.index()==index){stations.set(i,s.withAccount(change.apply(s.account())));return;}}
    }

    // ---------------- an absorber's two streams (package A2 of batch 2026-12-25-amine-absorption) ----------------

    /** Whether {@code u} is an absorber: a solvent enters on its top tray. */
    static boolean absorber(ColumnUnit u){return u.station(Port.SOLVENT,0)!=null;}
    /** Kg per mol of {@code held}; of the solvent the table {@code t} was made for while the inlet has held none, 0 without either. */
    private double solventMolarMass(@Nullable SplitTable t,Account held){double own=molar(held.moles());return own>0?own:t==null||!t.absorber()?0:molar(t.reference().solvent().fractions());}
    /**
     * The registered device that stands for station {@code s} of {@code u}: its port, or the gas space for the gas inlet and the treated gas of an absorber,
     * whose nozzles are the vessel's; 0 for none.
     */
    private static long at(ColumnUnit u,ColumnUnit.Station s) {
        return s.device()!=0||!u.running()?s.device():s.index()==0&&(s.port()==Port.FEED||s.port()==Port.OFF_GAS)&&absorber(u)?u.vessel():0;
    }
    /** The network {@code u}'s feed comes to, whose compounds its solve reads: its feed port's, or an absorber's gas space's; null while it is in none. */
    @Nullable Long feedIsland(ColumnUnit u){var s=u.station(Port.FEED,0);long node=s==null?0:at(u,s);return node==0?null:registry.owner(node);}
    /** What an absorber's gas space has to move, Pa, before its liquid ports follow: each move solves their islands again. */
    static final double FOLLOW_PASCAL=20_000;
    /**
     * The pressure port {@code node} of {@code u} stands at from the cycle through {@code through} on, Pa: an absorber's solvent inlet and its bottoms stand as far
     * off the pressure they were placed at as its gas space off the design's, so the solvent's pump and the sump's outlet feel the tower. NaN, the node's own, for
     * any other column and before the first cycle.
     */
    private double follows(@Nullable Run r,ColumnUnit u,long device,long through) {
        if(r==null||u.vessel()==0)return Double.NaN;
        return follows(u,device,asOf(r.stands,Stand::tick,through));
    }
    private double follows(ColumnUnit u,long device,@Nullable Stand stand) {
        var placed=topology.active().get(device);var design=solves.design(u);
        if(stand==null||placed==null||design==null)return Double.NaN;
        // The lowest a port stands at: a tower that has lost its pressure.
        return Math.max(LEAST_PASCAL,placed.spec().pressure()+stand.pascal()-Math.max(1,Math.round(design.topPressurePascal()/FOLLOW_PASCAL))*FOLLOW_PASCAL);
    }
    private static final double LEAST_PASCAL=10_000;
    /** The pressure at station {@code s} of running {@code u}, Pa, as its column's readings show it: its port's, which an absorber's follow, or its gas space's; NaN without one. */
    private double portPressure(ColumnUnit u,@Nullable Run r,ColumnUnit.Station s) {
        if(s.device()==0)return at(u,s)==0?Double.NaN:gasPressure(u);
        double follows=r==null||u.vessel()==0?Double.NaN:follows(u,s.device(),r.stands.peekLast());
        if(!Double.isNaN(follows))return follows;
        var registration=topology.active().get(s.device());return registration==null?Double.NaN:registration.spec().pressure();
    }
    /** The pressure in {@code u}'s gas space as its island last ended a slice, Pa; what it was built at before the first. */
    private double gasPressure(ColumnUnit u) {
        Long owner=registry.owner(u.vessel());var result=owner==null?null:coordinator.lastResult(owner).orElse(null);
        if(result!=null)for(var node:result.graph().reservoirs())if(node.id()==u.vessel())return positiveReading(node.state().pressure());
        var registration=topology.active().get(u.vessel());return registration==null?Double.NaN:registration.spec().pressure();
    }
    /**
     * One cycle of an absorber on table {@code t} ({@link ColumnCycle#contact}): what its solvent {@code caught} of the gas since the last one and the solvent at its
     * set flow, for the bottoms; the gas that arrived meanwhile and what the contact in force let by of it, for its load, its table and the page.
     */
    private ColumnCycle.Step contact(Run r,SplitTable t,Setpoints set,Account caught,Account solvent,double room,double trays,long tick) {
        double each=solventMolarMass(t,solvent),seconds=cycleSeconds();var came=arrived(r,tick);var gas=came.gas();
        r.pressure=came.pressure();var stood=r.stands.peekLast();
        if(stood==null||Math.abs(r.pressure-stood.pascal())>=FOLLOW_PASCAL)r.stands.addLast(new Stand(tick,Math.max(1,Math.round(r.pressure/FOLLOW_PASCAL))*FOLLOW_PASCAL));
        var met=met(r);var treated=gas;
        if(met!=null&&gas.total()>0) {
            var took=met.take(gas.moles(),gas.energy());var n=gas.moles();for(int i=0;i<n.length;i++)n[i]=Math.max(0,n[i]-took.moles()[i]);
            treated=new Account(n,gas.energy()-took.energy());
        }
        return ColumnCycle.contact(t,seconds,gas.plus(came.liquid()),treated,caught,solvent,each>0?set.solventFlow()/each*seconds:0,room,trays);
    }
    /**
     * What came by the gas nozzle over the cycle that ends at {@code tick}. Of a cycle whose first part a load forgot, the part it knows at its own
     * rate; of one it knows nothing of, what the cycle before it had.
     */
    private Passed arrived(Run r,long tick) {
        long from=tick-CYCLE_TICKS;while(!r.passed.isEmpty()&&r.passed.peekFirst().end()<=from)r.passed.removeFirst();
        var gas=Account.empty(weights.length);var liquid=gas;double known=0,pressure=Double.NaN;
        for(var p:r.passed) {
            double over=Math.min(p.end(),tick)-Math.max(p.start(),from);if(!(over>0))continue;
            double share=over/(p.end()-p.start());known+=over;pressure=p.pressure();gas=gas.plus(p.gas().part(share));liquid=liquid.plus(p.liquid().part(share));
        }
        if(!(known>0)){var last=last(r,Port.FEED);return new Passed(from,tick,last==null?gas:last,liquid,gasPressure(topology.column(r.unit)));}
        double whole=CYCLE_TICKS/Math.min(known,CYCLE_TICKS);return new Passed(from,tick,times(gas,whole),times(liquid,whole),pressure);
    }
    /** What the last cycle logged of an absorber's gas ({@link Port#FEED}) or of the solvent it took, as a load restores it; null for none. */
    private @Nullable Account last(Run r,Port port) {
        var u=topology.column(r.unit);var log=r.credits.get(at(u,u.station(port,0)));var last=log==null?null:log.peekLast();
        return last==null?null:last.product();
    }
    /** What the solvent does to the arriving gas since the last cycle; after a load, by the table and what that cycle logged. Null where no cycle has run. */
    private com.wormzjl.icheme.science.fluid.network.@Nullable GasContact met(Run r) {
        if(r.contact==null&&r.table!=null){var gas=last(r,Port.FEED);var solvent=last(r,Port.SOLVENT);if(gas!=null&&solvent!=null)r.contact=law(r,gas,solvent);}
        return r.contact;
    }
    /** What {@code solvent} does to {@code gas} on the table in force, one cycle's of each; where no gas came, to the gas the table was made for. */
    private com.wormzjl.icheme.science.fluid.network.GasContact law(Run r,Account gas,Account solvent) {
        var t=r.table;
        return com.wormzjl.icheme.science.plant.column.ContactLaw.of(t,com.wormzjl.icheme.science.plant.column.ContactLaw.met(t,gas.moles(),cycleSeconds()),solvent.moles(),r.enthalpy[t.product(Port.OFF_GAS,0)]);
    }
    /**
     * Sets what the solvent does to the gas from the cycle at {@code tick} on: what the last step's solvent does to its gas; nothing where the cycle takes none
     * ({@code demanding} false). The gas space's island solves again from there where it moved ({@link #moved}): what it took by the old shares is booked and closes
     * whatever they were.
     */
    private void meets(Run r,ColumnUnit u,boolean demanding,boolean anew,long tick) {
        var step=demanding?r.last:null;var was=met(r);
        if(step!=null) {
            r.credits.computeIfAbsent(u.vessel(),d->new ArrayDeque<>()).addLast(new Credit(tick,step.feed(),SolidInventory.EMPTY,null));
            r.credits.computeIfAbsent(u.station(Port.SOLVENT,0).device(),d->new ArrayDeque<>()).addLast(new Credit(tick,step.solvent(),SolidInventory.EMPTY,null));
        }
        var now=step==null||r.table==null?com.wormzjl.icheme.science.fluid.network.GasContact.none(weights.length):law(r,step.feed(),step.solvent());
        if(was!=null&&!anew&&!moved(was,now))return;
        r.contact=now;Long island=registry.owner(u.vessel());if(island!=null&&!now.equals(was))coordinator.portWake(island,tick+fence());
    }
    /** The least a share of a contact moves that its island is told of: of the compound's arrivals, and of what stays of it (a treated gas holds parts per million). */
    static final double SHARE_MOVES=1e-3,TRACE_MOVES=1e-2,TRACE_SHARE=1e-6;
    /** Whether contact {@code b} stands off {@code a} by more than an island at rest is woken for. */
    private static boolean moved(com.wormzjl.icheme.science.fluid.network.GasContact a,com.wormzjl.icheme.science.fluid.network.GasContact b) {
        double[] kept=a.kept(),now=b.kept(),given=a.given(),gives=b.given(),price=a.price(),costs=b.price();
        for(int c=0;c<kept.length;c++) {
            double d=Math.abs(now[c]-kept[c]);if(d>SHARE_MOVES||d>TRACE_MOVES*kept[c]+TRACE_SHARE||Math.abs(gives[c]-given[c])>TRACE_MOVES*given[c]+TRACE_SHARE||price[c]!=costs[c])return true;
        }
        return Math.abs(a.bypass()-b.bypass())>SHARE_MOVES;
    }
    /** An absorber's gas space takes what its solvent does to the gas that arrives as a slice input, on its island's own list. */
    @Override public PassiveNetwork dispatch(long island,PassiveNetwork graph,IslandClock.Slice slice) {
        List<PassiveNetwork.Reservoir> nodes=null;
        for(int i=0;i<graph.reservoirs().size()&&!portUnits.isEmpty();i++) {
            var node=graph.reservoirs().get(i);Long unit=portUnits.get(node.id());if(unit==null||topology.column(unit).vessel()!=node.id())continue;
            var r=runs.get(unit);var met=r==null?null:met(r);
            var own=coordinator.model(island).components();var none=com.wormzjl.icheme.science.fluid.network.GasContact.none(own.size());
            var planned=node.inventory().withContact(met==null?none:onIsland(own,met));
            if(planned==node.inventory())continue;
            if(nodes==null)nodes=new ArrayList<>(graph.reservoirs());
            nodes.set(i,new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),planned));
        }
        return nodes==null?graph:new PassiveNetwork(nodes,graph.pipes(),graph.scheduledTransfers());
    }
    /** {@code met} on an island's own list: what the solvent would give of a compound the island does not carry stays in the solvent. */
    private com.wormzjl.icheme.science.fluid.network.GasContact onIsland(List<String> own,com.wormzjl.icheme.science.fluid.network.GasContact met) {
        if(own.equals(axis))return met;
        double[] kept=new double[own.size()],given=new double[own.size()],price=new double[own.size()],k=met.kept(),g=met.given(),p=met.price();
        for(int c=0;c<kept.length;c++){int i=axis.indexOf(own.get(c));kept[c]=k[i];given[c]=g[i];price[c]=p[i];}
        return new com.wormzjl.icheme.science.fluid.network.GasContact(kept,given,price,met.bypass());
    }
    /** Every tag of {@code pooled} in product {@code bottom} of {@code products}. */
    private TagSplit.Result sunk(double[][] pooled,int products,int bottom) {
        var all=new double[products][tags.tagCount()][axis.size()];for(int q=0;q<pooled.length;q++)all[bottom][q]=pooled[q].clone();
        return new TagSplit.Result(all,new double[tags.tagCount()][axis.size()]);
    }
    /**
     * Puts an absorber's first table in force ({@link SplitTable#untreated}): its gas and its solvent pass each other from the first cycle, so
     * the solvent's loop fills and the gas's runs whichever comes first, and the solve is asked once both have run for {@link DriftBands#HEAVIER_STANDING}
     * cycles. Its scales (the buffers, the stand-in of an inlet that has held nothing) are the design's. False without a design.
     */
    private boolean untreated(Run r,ColumnUnit u,long tick) {
        var design=solves.design(u);
        if(design==null){r.missing=new Condition.Active(Condition.SOLVE_REFUSED,solves.undesigned(u));return false;}
        r.missing=null;
        var gas=design.furtherFeeds().getFirst();var trays=design.chemistry()==null?null:WaterTrays.on(thermo.catalog(),axis);
        double[] up=onList(design,gas.componentMolarFlowsMolPerSecond().stream().mapToDouble(Double::doubleValue).toArray()),down=onList(design,design.feedComponentMolarFlowsMolPerSecond());
        if(trays!=null)down=trays.network(down,design.feedTemperatureKelvin(),V3Chemistry.WATER);
        double g=Arrays.stream(up).sum(),s=Arrays.stream(down).sum();
        // A stream none of whose compounds this world has (a data pack took them away) is no reference.
        if(!(g>0)||!(s>0)){r.missing=new Condition.Active(Condition.SOLVE_REFUSED,"this world has none of the compounds of the design's "+(g>0?"solvent":"gas")+": build the column from another design");return false;}
        for(int i=0;i<up.length;i++){up[i]/=g;down[i]/=s;}
        var reference=new SplitTable.Reference(up,0,0,new double[0],1,setpoints(u),gas.temperatureKelvin(),new double[0],new double[0],
                new SplitTable.Reference.Entering(s/g,down,0,0,design.feedTemperatureKelvin(),trays));
        r.table=SplitTable.untreated(axis,reference,design.topPressurePascal(),ColumnSolve.Job.stagePressure(design,design.stageCount()));
        r.enthalpy=new double[r.table.products().size()][axis.size()];r.tableTick=tick;r.applied=tick;
        return true;
    }
    /** {@code flows} of {@code design}'s components on the network's list; one it does not carry is left out. */
    private double[] onList(V3ColumnInput design,double[] flows) {
        var out=new double[axis.size()];
        for(int c=0;c<flows.length;c++){int i=axis.indexOf(design.componentBasis().componentId(c));if(i>=0)out[i]+=flows[c];}
        return out;
    }
    /** Asks an absorber's solve of the gas and the solvent the cycle {@code state} took, at the pressure in its gas space ({@link #request}). */
    private void absorb(Run r,ColumnUnit u,long tick,DriftBands.Trigger trigger,ColumnCycle.Step state,V3ColumnInput built) {
        // At the pressure the column stands at: its gas space's, not the design's.
        var design=r.pressure>0?built.withTopPressure(r.pressure):built;
        var set=setpoints(u);var like=r.table.reference();double designDemand=time().seconds(u.setpoints().designFeedRate()*CYCLE_TICKS);
        if(r.refused!=null&&same(r,r.refused.asked(),Beside.of(r),set,state,designDemand))return;
        double seconds=cycleSeconds();double[] gas=state.feed().moles(),lean=state.solvent().moles();var held=new boolean[gas.length];
        for(int i=0;i<gas.length;i++){held[i]=gas[i]+lean[i]>0;gas[i]/=seconds;lean[i]/=seconds;}
        double entered=state.solvent().total()/seconds;
        var taken=new ColumnSolve.Taken(gas,state.feed().energy()/state.feedMoles(),List.of(),r.anion*entered,r.cation*entered,r.dirt.times(mass(lean)),
                new ColumnSolve.Taken.Solvent(lean,state.solvent().energy()/state.solvent().total()),scaled(r.ions,entered));
        var job=ColumnSolve.Job.absorber(trigger,design,set,taken,ColumnSolve.Job.stagePressure(design,PortConditions.feedStage(design)),design.topPressurePascal(),r.lagged).standing(r.table.untreated()?null:like.solvent().trays()!=null);
        submit(r,new Pending(trigger,tick,set,new Asked(DriftBands.reference(state,designDemand,set,like),held,Beside.of(r))),job,tick);
    }
    /**
     * The jobs of one state, the first with those that settle it, an absorber's trays may take. A job goes on for five passes
     * ({@code V3AbsorberEfficiencies.solveOn}), where a step took 6 at the most and what the fifth left open was under 1 % of the treated gas's acid gas
     * (probe of 756 steps, {@code ABSORBER_RUN_REVIEW.md} section 5): a second job is rare.
     */
    static final int PROFILE_SOLVES=5;
    private static final Condition.Active UNSETTLED=new Condition.Active(Condition.ADVISORY,"the trays' profile did not settle in "+PROFILE_SOLVES+" solves: the last one stands");
    /** What asks a solve inside every band of {@link DriftBands#check}: what {@link #drifted} from the solved solvent, or a profile the last solve left unsettled. */
    private static DriftBands.@Nullable Trigger beside(Run r,SplitTable t,ColumnCycle.Step step) {
        var trigger=t.solvent()==null&&!t.absorber()?null:drifted(t,Asked.of(t),Beside.of(r),step);
        return trigger!=null?trigger:r.unsettled>0&&r.unsettled<PROFILE_SOLVES?DriftBands.Trigger.PROFILE:null;
    }
    /**
     * What of {@code step}'s solvent, {@code now} beside it, stands off the state {@code asked} by a band {@link DriftBands#check} does not read, or
     * null: the pressure an absorber stands at, the strong ions, the gases the water holds, the foam the trays stand on. {@code t} is the table in force; any
     * other column on oil trays has nothing beside its state.
     */
    private static DriftBands.@Nullable Trigger drifted(SplitTable t,Asked asked,Beside now,ColumnCycle.Step step) {
        var then=asked.beside();
        if(Math.abs(now.pressure()-then.pressure())>DriftBands.PRESSURE_BAND*then.pressure())return DriftBands.Trigger.PRESSURE;
        if(t.solvent()==null)return null;
        var trays=t.solvent().trays();
        if(strong(then.strong(),now.strong(),trays.strongBand((t.absorber()?step.solvent():step.feed()).moles()))||gases(t,trays,asked.state(),step))return DriftBands.Trigger.COMPOSITION;
        return Math.abs(now.factor()-then.factor())>DriftBands.SYSTEM_FACTOR?DriftBands.Trigger.FOAMING:null;
    }
    /** Whether the strong ions {@code now} stand off {@code then}'s by their {@code band} ({@link WaterTrays#strongBand}). */
    private static boolean strong(V3Chemistry then,V3Chemistry now,double band) {
        return Math.abs(now.strongAnion()-then.strongAnion())>band||Math.abs(now.strongCation()-then.strongCation())>band;
    }
    /** Whether the gases the feed's water holds stand off those of {@code asked} ({@link DriftBands#SOUR_GAS}); an amine absorber's load has bands of its own ({@link DriftBands#LOADING}). */
    private static boolean gases(SplitTable t,WaterTrays trays,SplitTable.Reference asked,ColumnCycle.Step step) {
        var then=t.absorber()?asked.solvent().fractions():asked.feedFractions();
        return !(t.absorber()&&trays.holdsAmine(then))&&trays.drift((t.absorber()?step.solvent():step.feed()).moles(),then)>DriftBands.SOUR_GAS;
    }
    /** Each package's compounds' weights as foaming oils ({@link com.wormzjl.icheme.science.column.v3.V3Foaming#oilWeights}) on this world's list: one array for all its units. */
    private final Map<String,double[]> oilWeights=new HashMap<>();
    /** Reads what foams the solvent {@code took} with its {@code dirt} (kg), and an absorber's {@code gas} beside it, against the one table {@code t} was solved with; a cycle that took none keeps the last. */
    private void foaming(Run r,ColumnUnit u,SplitTable t,Account took,Account gas,SolventFoaming.Dirt dirt) {
        if(!(took.total()>0))return;
        double kilograms=mass(took.moles());
        r.dirt=dirt.times(1/kilograms);var solved=t.solvent()==null?null:t.solvent().foaming();
        if(solved==null||thermo==null){r.foaming=null;return;}
        if(r.oilPackage==null){var design=solves.design(u);if(design==null){r.foaming=solved;return;}r.oilPackage=design.packageId();}
        var oils=oilWeights.computeIfAbsent(r.oilPackage,id->com.wormzjl.icheme.science.column.v3.V3Foaming.oilWeights(thermo.catalog(),id,axis));
        var then=t.absorber()?t.reference().solvent().fractions():t.reference().feedFractions();
        r.foaming=solved.on(took.moles(),then,dirt,oils,weights);
        if(t.absorber())r.foaming=r.foaming.withGas(gas.moles(),t.reference(),kilograms,oils,weights);
    }
    /** {@code step} with a solvent that foams beside it. */
    private static ColumnCycle.Step noted(Run r,ColumnCycle.Step step) {
        if(r.table.solvent()==null||r.foaming==null||!r.foaming.foams())return step;
        var notes=new ArrayList<>(step.conditions());notes.add(new Condition.Active(Condition.FOAMING,r.foaming.kept(),-1,r.foaming.text()));
        return step.withConditions(notes);
    }

    // ---------------- the islands' ports (IslandCoordinator.Ports) ----------------

    /** The fence (plan section 9): every cycle through {@code start - L} has run for each port the island holds, whose plans read it. */
    @Override public boolean ready(long island,PassiveNetwork graph,long start) {
        if(portUnits.isEmpty()&&utilitySides.isEmpty())return true;
        for(var node:graph.reservoirs()) {
            Long unit=portUnits.get(node.id());if(unit==null)continue;
            var r=runs.get(unit);if(r!=null&&r.nextCycle<=start-fence()){readyWaits++;return false;}
        }
        for(var p:graph.pipes()){var served=utilitySides.get(p.id());var r=served==null?null:runs.get(served.unit());if(r!=null&&r.nextCycle<=start-fence()){readyWaits++;return false;}}
        return true;
    }
    /**
     * A certified port's or side's island replays to its unit's next cycle and not past one that has not run, as every unit's
     * does ({@link UnitCut#replayThrough}): a cycle that moves its plan then wakes it as of the cycle's own tick, whatever
     * asked for its state in between.
     */
    @Override public long replayThrough(long island,PassiveNetwork graph,long committed) {
        long through=Long.MAX_VALUE;
        if(!portUnits.isEmpty())for(var node:graph.reservoirs())through=Math.min(through,replayThrough(portUnits.get(node.id()),committed));
        if(!utilitySides.isEmpty())for(var p:graph.pipes()){var served=utilitySides.get(p.id());through=Math.min(through,replayThrough(served==null?null:served.unit(),committed));}
        return through;
    }
    private long replayThrough(@Nullable Long unit,long committed) {
        var r=unit==null?null:runs.get(unit);if(r==null)return Long.MAX_VALUE;
        long next=r.nextCycle+fence();return next>=committed?next:next+Math.ceilDiv(committed+1-next,CYCLE_TICKS)*(long)CYCLE_TICKS;
    }
    /** The tick of {@code r}'s last cycle at or before {@code through}. */
    private static long lastCycle(Run r,long through){return r.nextCycle-Math.ceilDiv(r.nextCycle-through,CYCLE_TICKS)*(long)CYCLE_TICKS;}
    @Override public Map<Long,PortPlan> plans(long island,PassiveNetwork graph,IslandClock.Slice slice) {
        if(portUnits.isEmpty())return Map.of();
        Map<Long,PortPlan> plans=null;
        for(var node:graph.reservoirs()) {
            Long unit=portUnits.get(node.id());if(unit==null)continue;
            var u=topology.column(unit);var r=runs.get(unit);ColumnUnit.Station s=null;
            for(var st:u.stations())if(st.device()==node.id())s=st;
            if(s==null)continue;
            if(plans==null)plans=new HashMap<>();
            var level=r==null||s.port().inlet()?null:asOf(r.levels.get(s.device()),Level::tick,slice.startTick()-fence());
            var plan=s.port().inlet()?inletPlan(island,u,r,s,node,slice):outletPlan(island,u,r,s,node,slice);
            if(level!=null)coordinator.portRead(island,s.device(),plan.massTarget());
            plans.put(node.id(),plan);
        }
        return plans==null?Map.of():plans;
    }
    /**
     * An inlet's valve (plan 4.3, FC): the rate the column demanded at its last cycle through the slice start less the fence,
     * corrected by the account's level after that cycle against {@link #inletAimSeconds} of that rate. Read as of the
     * fence, so the plan does not depend on when the island's job is dispatched (plan section 9). A target under
     * {@link #LEAST_CYCLES} of the design feed is no stream: the valve closes on an account that stands full.
     */
    private PortPlan inletPlan(long island,ColumnUnit u,Run r,ColumnUnit.Station s,PassiveNetwork.Reservoir node,IslandClock.Slice slice) {
        var level=r==null?null:asOf(r.levels.get(s.device()),Level::tick,slice.startTick()-fence());
        double target=inletTarget(level,inletAimSeconds(),u.setpoints().designFeedRate());
        if(level!=null)coordinator.portRead(island,s.device(),target);
        return new PortPlan(node.id(),s.valve(),target,0,null).at(follows(r,u,s.device(),slice.startTick()-fence()));
    }
    /**
     * An inlet's mass target, kg/s, from its {@code level} (null: none): the demanded rate, mol/s, times the gain
     * clamp(1 + (aim − held)/aim, 0, 2) on an aim of {@code aimSeconds} of that rate, times the molar mass; 0 under
     * {@link #LEAST_CYCLES} of the design feed {@code designFeedRate}, mol/s, at that molar mass (W4 of batch
     * 2026-11-23-column-fence-lag).
     */
    static double inletTarget(Level level,double aimSeconds,double designFeedRate) {
        if(level==null||!(level.rate()>0)||!(level.molarMass()>0))return 0;
        double aim=level.rate()*aimSeconds,gain=Math.max(0,Math.min(2,1+(aim-level.held())/aim));
        double target=level.rate()*gain*level.molarMass();
        return target<LEAST_CYCLES*designFeedRate*level.molarMass()?0:target;
    }
    /**
     * {@link #inletTarget} the other way: the demanded rate, mol/s, at which an inlet's valve passes {@code asked} mol/s on an
     * account that holds {@code held} mol. The gain's two bounds never act on it: a rate r passes 2 r − held/{@code aimSeconds},
     * at most 2 r on an empty account and never under 0 for {@code asked} of 0 or more. A plan taken as the flow itself would
     * reach the valve with its changes doubled.
     */
    static double inletPlan(double asked,double held,double aimSeconds){return (Math.max(0,asked)+held/aimSeconds)/2;}
    /**
     * An outlet's generator and valve (plan 4.3, LC): the account's moles booked through the slice start less the fence, at
     * the account's own enthalpy per mole as of the fence (L0 of batch 2026-11-17-column-cold-feed: a product leaves at the
     * energy its account holds, the product's solved temperature the guess); the valve takes the production of the last
     * cycle through the fence corrected by the account's fill as that cycle left it ({@link #giveRate}, logged there: every
     * slice of a cycle plans one rate, as the cut units' do), and never more than those moles over the slice. The account's
     * energy is its fluid's on the network's datum, as the island books a generator's: its solids are their own inventory,
     * and an inlet's crystals were melted into the feed's fluid before the cycle split it ({@link #melted}).
     */
    private PortPlan outletPlan(long island,ColumnUnit u,Run r,ColumnUnit.Station s,PassiveNetwork.Reservoir node,IslandClock.Slice slice) {return given(island,u,r,s,node,slice).at(follows(r,u,s.device(),slice.startTick()-fence()));}
    /** {@link #outletPlan} at the pressure the port was placed at. */
    private PortPlan given(long island,ColumnUnit u,Run r,ColumnUnit.Station s,PassiveNetwork.Reservoir node,IslandClock.Slice slice) {
        long fence=slice.startTick()-fence();
        var available=s.account().moles();var solids=s.solids();var log=r==null?null:r.credits.get(s.device());
        double energy=s.account().energy();
        var made=r==null?null:asOf(log,Credit::tick,fence);
        // WP7a: the tags as of the fence, from the credits log as the moles (never today's contents on the fence's moles).
        var held=tagged()?tagsOf(s):null;
        if(log!=null)for(var c:log)if(c.tick()>fence){
            if(held!=null)held=less(held,c.tags()!=null?c.tags():tags.defaults(c.product().moles()));
            PortAccounts.less(available,c.product().moles());solids=solids.less(c.solids());energy-=c.product().energy();
        }
        double total=0;for(double n:available)total+=n;
        if(!(mass(available)>TRACE_KG))total=0;
        double temperature=node.state().temperature();
        var table=r==null?null:r.tableAt(fence);
        var level=r==null?null:asOf(r.levels.get(s.device()),Level::tick,fence);
        // What the take margin left of the last take is not a stream ({@link #LEAST_CYCLES}): under a thousandth of the design
        // production of one cycle, the account's capacity over its cycles (the room a cycle fills, {@code cycle}).
        int product=table==null?-1:table.product(s.port(),s.index());
        double least=product<0?0:least(u,table,product);if(total<least)total=0;
        if(table!=null)for(var p:table.products())if(p.port()==s.port()&&p.index()==s.index())temperature=p.temperature();
        if(!(total>0))return PortAccounts.idle(node,s.valve());
        // The port gives on its island's own compound list (V2): a product compound the island does not carry yet first grows
        // the island (a topology event, queued on the engine's tick, grow). Until then the port gives what the list carries of its account,
        // at that share of its rate, and the rest waits in the account at its own enthalpy.
        var mine=onIsland(island,available);double share=1;
        if(mine==null) {
            growth.add(s.device());
            var rest=waiting(r,s,island,available,energy);double whole=mass(available);
            PortAccounts.less(available,rest.moles());energy-=rest.energy();total=0;for(double n:available)total+=n;
            share=mass(available)/whole;mine=total>0&&share*whole>TRACE_KG?onIsland(island,available):null;
            if(mine==null)return PortAccounts.idle(node,s.valve());
        }
        // The tags of the carriers it plans moles of (a carrier with none keeps its tags in the account), on the island's axis.
        var model=coordinator.model(island);
        var planned=held==null?null:PortAccounts.tagsOnIsland(model.components(),axis,held.rescaled(available,available),model.tagModel());
        // No cycle has left the account's level in the log yet (a load of a build before it): the account as it stands.
        double mass=mass(available),cap=mass/slice.seconds(time())*TAKE_MARGIN,rate=share*(level!=null?level.kilogramsPerSecond():giveRate(made,mass/share,bufferSeconds(),product<0?0:buffers(u,table)[product]*mass/total));
        double target=Math.min(cap,rate);
        var plan=new PortPlan(node.id(),s.valve(),target,temperature,mine,solids,Double.isFinite(energy/total)?energy/total:Double.NaN,planned,cap,Math.min(1,target/cap));
        // A solvent's column gives what it makes, as the cut units' outlets do: the account's own makeup, set at each wake, swung by
        // the deadband and back, and the rich solvent's line never came to rest (batch 2026-12-25-amine-absorption).
        return made!=null&&table!=null&&(table.absorber()||table.solvent()!=null)&&solids.empty()&&made.solids().empty()?credited(plan,island,made,available,held,temperature,target*slice.seconds(time())):plan;
    }
    /**
     * What of {@code moles} at {@code energy} in outlet {@code s}'s account the list of island {@code island} lacks, at its own
     * enthalpy: the price of the table in force, and before a solved one the account's mean.
     */
    private Account waiting(@Nullable Run r,ColumnUnit.Station s,long island,double[] moles,double energy) {
        var list=coordinator.model(island).components();var rest=new double[moles.length];double total=0,joule=0;
        int product=r==null||r.table==null||r.table.untreated()?-1:r.table.product(s.port(),s.index());
        for(double n:moles)total+=n;
        for(int i=0;i<moles.length;i++)if(moles[i]!=0&&!list.contains(axis.get(i))){rest[i]=moles[i];joule+=moles[i]*(product<0?energy/total:r.enthalpy[product][i]);}
        return new Account(rest,joule);
    }
    /** {@code plan} at the makeup of the last credit {@code made} where that is within the deadband of it ({@link UnitCut#give}), {@code kg} of the account's {@code available} mol and {@code held} tags given; else {@code plan}. */
    private PortPlan credited(PortPlan plan,long island,Credit made,double[] available,com.wormzjl.icheme.science.solute.@Nullable TagSet held,double temperature,double kg) {
        var n=made.product().moles();double total=made.product().total(),mass=mass(n);
        var mine=mass>TRACE_KG?onIsland(island,n):null;if(mine==null)return plan;
        var its=held==null?null:made.tags()!=null?made.tags():tags.defaults(n);var model=coordinator.model(island);
        var carried=its==null?null:PortAccounts.tagsOnIsland(model.components(),axis,its.rescaled(n,n),model.tagModel());
        double share=UnitCut.share(kg,mass,new UnitCut.Contents(available,0,SolidInventory.EMPTY,held),new UnitCut.Contents(n,0,SolidInventory.EMPTY,its));
        var given=new PortPlan(plan.node(),plan.valve(),plan.massTarget(),temperature,mine,plan.solids(),made.product().energy()/total,carried,plan.most(),share);
        return com.wormzjl.icheme.science.fluid.network.PassiveStepSolver.stands(given,mass,plan)?given:plan;
    }
    /** The mol of {@code t}'s {@code product} in a cycle under which it is no stream: a thousandth ({@link #LEAST_CYCLES}) of its make at the design feed. */
    private double least(ColumnUnit u,SplitTable t,int product){return LEAST_CYCLES*u.setpoints().designFeedRate()*cycleSeconds()*t.perFeed(product);}
    /**
     * What an outlet gives from the cycle that left {@code held} kg in its account, kg/s: what the last credit {@code made} over
     * a cycle, by the account's fill against half its buffer of {@code seconds} ({@link PortAccounts#outletRate}). An account that holds more than
     * the whole buffer of that make was filled by a larger one: a line that took less, or nothing, closed the column down to what it took, or the feed fell.
     * It gives by the make its {@code buffer}, kg, is of. By the last make alone a full account and a choked column hold each other
     * down: the column makes what left, and the outlet gives twice what was made (U-500's T-502, 2026-12-27).
     */
    private double giveRate(@Nullable Credit made,double held,double seconds,double buffer) {
        double produced=made==null?0:mass(made.product().moles())/cycleSeconds();
        if(held>produced*seconds)produced=Math.max(produced,buffer/seconds);
        return produced>0?PortAccounts.outletRate(produced,held,produced*seconds/2,Double.POSITIVE_INFINITY):held/cycleSeconds();
    }
    /**
     * The ports whose islands must grow (V2): an outlet before it gives its account, the feed inlet before its island
     * carries the design's feed (F); queued edits, applied on the engine's tick.
     */
    private final Set<Long> growth=new LinkedHashSet<>();
    /**
     * Queues, through {@code submit}, an edit of every port whose account holds a compound its island does not carry (its
     * registration at its next revision, which recompiles its island on the engine's schedule with the compounds the port
     * delivers, {@link #compounds}); a port with an event already queued waits for it. Nothing when none is waiting. A port
     * its run's first table moved ({@link #move}) is moved by the same edit.
     */
    public void grow(java.util.function.Consumer<List<WorldTopologyLedger.Edit>> submit) {
        if(growth.isEmpty())return;
        var waiting=List.copyOf(growth);growth.clear();
        for(long device:waiting) {
            var r=topology.latest().get(device);if(r==null||topology.pending(device))continue;
            Long unit=portUnits.get(device);var run=unit==null?null:runs.get(unit);Double moved=run==null?null:run.moves.remove(device);
            var spec=moved==null?r.spec():r.spec().withPressure(moved);
            submit.accept(List.of(new WorldTopologyLedger.Edit(device,new WorldTopologyLedger.Registration(r.device(),spec,Math.addExact(r.revision(),1)))));
        }
    }
    /**
     * The compounds port {@code device} names for its island's list (V2). An outlet: those its account holds, and Water
     * whatever the account holds now (W3b option A: a column's steam and its feed's water reach every product, so the
     * island is wet from the column's start, not from its first wet product). The feed inlet: its design feed's compounds
     * as the last start's request read them (F of batch 2026-11-27-port-lines-and-desalter-unit): the column solves its
     * start on the feed island's model, so that island carries the design's feed before any of it arrives.
     */
    public Set<String> compounds(long device) {
        Long unit=portUnits.get(device);if(unit==null)return Set.of();var u=topology.column(unit);if(u==null)return Set.of();
        var found=new HashSet<String>();
        // An absorber's gas leaves with the water its solvent gives it.
        if(device==u.vessel())found.add(SplitTable.WATER);
        for(var st:u.stations()) {
            if(st.device()!=device)continue;
            if(st.port()==Port.FEED){var r=runs.get(unit);if(r!=null)found.addAll(r.designCompounds);}
            if(st.port().inlet())continue;
            found.add(SplitTable.WATER);var n=st.account().moles();for(int i=0;i<n.length;i++)if(n[i]>0)found.add(axis.get(i));
        }
        return found;
    }
    /** {@code moles} on the world list on island {@code island}'s own list, or null where it holds a compound the island does not carry. */
    private double[] onIsland(long island,double[] moles){return PortAccounts.onIsland(coordinator.model(island).components(),axis,moles);}
    /** {@code moles} on island {@code island}'s own list on the world list (the accounts'). */
    private double[] onWorld(long island,double[] moles){return PortAccounts.onWorld(island,coordinator.model(island).components(),axis,moles);}
    private double mass(double[] moles){return PortAccounts.mass(weights,moles);}
    private double molar(double[] moles){double t=0;for(double n:moles)t+=n;return t>0?mass(moles)/t:0;}
    /** What the island's ports gave and took over {@code start} to {@code end} (plan 4.4). */
    @Override public void booked(long island,PassiveNetwork graph,long start,long end,PassiveIntervalSolver.Result result) {
        if(portUnits.isEmpty()||end<=start)return;
        Map<Long,double[]> moles=null;Map<Long,Double> energy=null;Map<Long,SolidInventory> solids=null;
        for(var b:result.boundaries()) {
            if(!crosses(b.kind(),b.nodeId()))continue;
            if(moles==null){moles=new HashMap<>();energy=new HashMap<>();solids=new HashMap<>();}
            var sum=moles.computeIfAbsent(b.nodeId(),id->new double[weights.length]);var n=onWorld(island,b.moles());for(int i=0;i<n.length;i++)sum[i]+=n[i];
            energy.merge(b.nodeId(),b.totalEnergyJoule(),Double::sum);solids.merge(b.nodeId(),b.solids(),SolidInventory::plus);
        }
        // WP7a: the tags each port took (an inlet's void, direction -1) or gave (an outlet's generator, +1), on the world axis.
        // A solvent both takes from its gas and gives to it: what it gives is apart ({@code gave}).
        Map<Long,TagSet> moved=new HashMap<>(),gave=new HashMap<>();
        if(moles!=null&&tagged()) {
            var own=coordinator.model(island).components();
            for(var b:result.tagBoundaries()) {
                if(!crosses(b.kind(),b.nodeId()))continue;
                var kg=PortAccounts.tagsOnWorld(island,own,axis,b.kg(),tags);
                (b.kind()==ConservativeTransport.BoundaryTransfer.Kind.CONTACT&&b.direction()>0?gave:moved).merge(b.nodeId(),kg,TagSet::plus);
            }
            // An island whose every stock is at its defaults skips the tag pass (TagTransport.run): what crossed a port is
            // its moles at the default profile.
            boolean defaults=result.tagBoundaries().isEmpty();
            if(defaults)for(var node:result.graph().reservoirs())if(node.inventory().tags()!=null){defaults=false;break;}
            if(defaults)for(var e:moles.entrySet()) {
                var n=e.getValue().clone();boolean contact=topology.column(portUnits.get(e.getKey())).vessel()==e.getKey();var up=new double[n.length];
                for(int i=0;i<n.length;i++){if(contact)up[i]=Math.max(0,n[i]);n[i]=contact?Math.max(0,-n[i]):Math.abs(n[i]);}
                moved.put(e.getKey(),tags.defaults(n));if(contact)gave.put(e.getKey(),tags.defaults(up));
            }
        }
        if(moles!=null)credit(island,moles,energy,solids,moved,gave,start,end);
        for(var node:result.graph().reservoirs()){Long unit=portUnits.get(node.id());var r=unit==null?null:runs.get(unit);if(r!=null&&topology.column(unit).vessel()==node.id())passed(r,island,node.id(),start,end,result);}
        // A cycle waiting on this island's bookings may run, whether or not anything moved: at the decision point that follows,
        // never here, inside the island's materialisation (defect 5 of batch 2026-11-11-drum-operation-holds).
        for(var r:runs.values())bookedWhileDue|=r.nextCycle<=coordinator.now();
    }
    /** Whether a boundary of {@code kind} at {@code node} is a running column's: a port's exchange, or what the solvent of its gas space takes, gives and lets fall. */
    private boolean crosses(ConservativeTransport.BoundaryTransfer.Kind kind,long node) {
        Long unit=portUnits.get(node);if(unit==null)return false;
        return topology.column(unit).vessel()==node?kind==ConservativeTransport.BoundaryTransfer.Kind.CONTACT||kind==ConservativeTransport.BoundaryTransfer.Kind.DRAIN
                :kind==ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE;
    }
    private static Account times(Account a,double factor){if(factor==1)return a;var n=a.moles();for(int i=0;i<n.length;i++)n[i]*=factor;return new Account(n,a.energy()*factor);}
    /** Logs what came to gas space {@code vessel} by its gas nozzle over {@code start} to {@code end}: each phase at the enthalpy it has where it came from. */
    private void passed(Run r,long island,long vessel,long start,long end,PassiveIntervalSolver.Result result) {
        var graph=result.graph();var model=coordinator.model(island);var gas=Account.empty(weights.length);var liquid=gas;
        for(int e=0;e<graph.pipes().size();e++) {
            var pipe=graph.pipes().get(e);boolean first=graph.reservoirs().get(pipe.first()).id()==vessel,second=graph.reservoirs().get(pipe.second()).id()==vessel;
            if(!first&&!second||(first?pipe.firstPort():pipe.secondPort())!=PassiveNetwork.PhasePort.BULK)continue;
            var came=bookedTransfer(result,pipe.id(),second);if(came==null||!(came.massKg()>0))continue;
            var from=graph.reservoirs().get(first?pipe.second():pipe.first()).state();
            // A transfer lists its liquids first, a state its gas.
            int[] phases={FluidThermodynamics.OIL,FluidThermodynamics.AQUEOUS,FluidThermodynamics.GAS};
            for(int p=0;p<phases.length;p++) {
                var moles=onWorld(island,came.phaseMoles()[p]);double kg=mass(moles);if(!(kg>0))continue;
                var part=new Account(moles,kg*(FluidThermodynamics.holdsPhase(from,phases[p])?model.phaseSpecificEnthalpy(from,phases[p],null):from.enthalpy()/from.mass()));
                if(phases[p]==FluidThermodynamics.GAS)gas=gas.plus(part);else liquid=liquid.plus(part);
            }
        }
        double pressure=Double.NaN;for(var node:graph.reservoirs())if(node.id()==vessel)pressure=node.state().pressure();
        r.passed.addLast(new Passed(start,end,gas,liquid,pressure));
    }
    /** Whether a port's island booked while a cycle was due, since the last decision point. */
    private boolean bookedWhileDue;
    @Override public void decide() {
        // The solves the service refused, asked again (resend); the wakes kept for islands behind their ticks. At every
        // decision point; an answer at once, or a materialisation, may make a cycle due.
        if(!cycling&&!refusedSolves.isEmpty())resend();
        if(!cycling)coordinator.flushPortWakes();
        if(!bookedWhileDue)return;bookedWhileDue=false;due();bookedWhileDue=false;
    }
    /** Books what the ports gave and took over {@code start} to {@code end}: an inlet's arrivals as a span, an outlet's gift as a debit. */
    private void credit(long island,Map<Long,double[]> moles,Map<Long,Double> energy,Map<Long,SolidInventory> solids,Map<Long,TagSet> moved,Map<Long,TagSet> returned,long start,long end) {
        for(var e:moles.entrySet()) {
            long device=e.getKey();long unit=portUnits.get(device);var u=topology.column(unit);var r=runs.get(unit);
            if(device==u.vessel()){caught(u,r,e.getValue(),energy.get(device),solids.get(device),moved.get(device),returned.get(device),start,end);continue;}
            ColumnUnit.Station s=null;for(var st:u.stations())if(st.device()==device)s=st;
            if(s==null)continue;
            double joule=energy.get(device);var n=e.getValue();var solid=solids.get(device);
            if(s.port().inlet()) {
                // A void takes: its booking is what left the island, negative.
                var arrived=new double[n.length];for(int i=0;i<n.length;i++)arrived[i]=Math.max(0,-n[i]);
                var account=melted(arrived,-joule,solid);var inert=solid.withoutCrystals();
                // In the account at once (a fact), and a span the cycles take it by (state); its tags with them (WP7a): a station
                // of none stated becomes explicit, its moles' default first.
                var came=tagged()?moved.getOrDefault(device,none()):null;
                var port=withPort(u,s,s.account().plus(account),s.solids().plus(inert));
                if(came!=null)port=withTags(port,s,tagsOf(s).plus(came));
                topology.column(port);
                if(r!=null)r.spans.computeIfAbsent(device,d->new ArrayDeque<>()).addLast(new Span(start,end,account,inert,came==null?none():came));
            } else {
                // A generator gives: debit exactly that, component by component; the energy by the same share of the account, or of the
                // part of it that the island's list carries ({@link #outletPlan}).
                var port=s.port();var whole=s.account();
                var rest=onIsland(island,whole.moles())==null?waiting(r,s,island,whole.moles(),whole.energy()):null;
                var there=rest==null?whole:whole.less(rest);
                var debit=PortAccounts.debit(there,n,(i,held,g)->com.wormzjl.icheme.IChemE.LOGGER.error("column status=OVERDRAWN unit={} port={} component={} held={} given={}",unit,port,i,held,g));
                double given=debit.moles(),debited=debit.energy();var account=rest==null?debit.account():debit.account().plus(rest);clamp(device,debit.clamped());
                var t=u.totals();
                // WP7a: the tags the generator gave, as its moles: off the account, an account row signed, every other never
                // below 0 (beyond what it held: OVERDRAWN, with the tag).
                var gave=tagged()?moved.get(device):null;
                TagSet left=null;
                // What the line took beyond the account is owed, at the energy it left with: the next cycle's make pays it ({@link #repay}).
                double[] had0=there.moles(),beyond=s.owed()==null?new double[n.length]:s.owed().account().moles();
                for(int i=0;i<n.length;i++)beyond[i]+=Math.max(0,Math.max(0,n[i])-had0[i]);
                double lent=given>0?joule*debit.clamped()/given:0;var tagsOwed=s.owed()==null||s.owed().tags()==null||!tagged()?null:AccountTags.onAxis(s.owed().tags(),tags).kg();
                if(gave!=null) {
                    var had=tagsOf(s);
                    for(int q=0;q<tags.tagCount();q++)for(int c=0;c<axis.size();c++) {
                        double h=had.get(q,c),g=gave.get(q,c);
                        if(!tags.accountAt(q)&&g>Math.max(0,h)){if(tagsOwed==null)tagsOwed=new double[tags.tagCount()][axis.size()];tagsOwed[q][c]+=g-Math.max(0,h);}
                        if(!tags.accountAt(q)&&g>h*(1+1e-9)+1e-12)overdrawnTags++;
                        if(!tags.accountAt(q)&&g>h*(1+1e-9)+1e-12)com.wormzjl.icheme.IChemE.LOGGER.error("column status=OVERDRAWN unit={} port={} tag={} carrier={} held={} given={}",unit,port,tags.tags().get(q).id(),c,h,g);
                    }
                    left=less(had,gave);
                }
                u=withPort(u,s,account,s.solids().less(solid));if(left!=null)u=withTags(u,s,left);
                if(s.owed()!=null||debit.clamped()>0||tagsOwed!=null)u=withOwed(u,s,owed(beyond,(s.owed()==null?0:s.owed().account().energy())+lent,tagsOwed));
                joule-=lent;
                u=u.withTotals(new ColumnUnit.Totals(t.taken(),t.produced(),t.reboiler(),t.condenser()+(joule-debited),t.pumparounds()));
                topology.column(u);
                if(r!=null)r.gifts.computeIfAbsent(device,d->new ArrayDeque<>()).addLast(new Gift(start,end,given));
                if(r!=null&&water(r,s,start))owe(r,u,end,Utility.CONDENSER,-(joule-debited),true);
            }
        }
    }
    /**
     * Books what the solvent of {@code u}'s gas space took of the gas and what fell to its sump over {@code start} to {@code end} ({@code moles} and {@code joule}, below 0
     * for what left the network): into the gas inlet's account, which the next cycle makes the bottoms of. What the gas stripped beyond what it gave comes out of that account, where the
     * last cycle left it ({@link ColumnCycle.Step#stays}); of a gas that came faster than that, out of the solvent's. It takes that compound alone, its amine left behind. Never the
     * bottoms': what they hold is the rich solvent's line's, whose slice was planned on it. What neither had, the station owes ({@link ColumnUnit.Owed}): what the gas brings next pays it.
     */
    void caught(ColumnUnit u,@Nullable Run r,double[] moles,double joule,SolidInventory solid,@Nullable TagSet came,@Nullable TagSet gave,long start,long end) {
        var feed=u.station(Port.FEED,0);var crystals=melted(new double[moles.length],0,solid);var inert=solid.withoutCrystals();
        double[] net=crystals.moles(),waits=feed.account().moles();for(int i=0;i<net.length;i++)net[i]-=moles[i];
        // What no liquid had for the gas before, first of all.
        double most=0;for(double v:moles)most+=Math.abs(v);
        if(feed.owed()!=null){var o=feed.owed().account().moles();for(int i=0;i<net.length;i++)net[i]-=o[i];}
        var owes=new double[net.length];double brought=crystals.energy()-joule,beyond=0;var with=tagged()?came==null?none():came:null;
        var trays=r==null||r.table==null?null:r.table.reference().solvent().trays();
        var s=u.station(Port.SOLVENT,0);double[] lean=s.account().moles(),before=lean.clone();double each=s.account().total()>0?s.account().energy()/s.account().total():0,given=0;
        for(int i=0;i<net.length;i++)if(net[i]<0) {
            double asks=-net[i],own=Math.min(waits[i],asks);waits[i]-=own;asks-=own;net[i]=0;
            if(!(asks>0))continue;
            double took;if(trays!=null)took=trays.strip(lean,i,asks);else{took=Math.min(lean[i],asks);lean[i]-=took;}
            given+=took;before[i]-=took;owes[i]=Math.max(0,asks-took);beyond+=owes[i];
        }
        if(given>0) {
            // What its bonds let go is one amine and one gas again.
            var freed=new double[lean.length];for(int i=0;i<freed.length;i++)freed[i]=lean[i]-before[i];
            if(trays!=null)topology.converted(freed,0,Map.of());
            u=withPort(u,s,new Account(lean,s.account().energy()-given*each),s.solids());brought+=given*each;
        }
        if(feed.owed()!=null||beyond>0)u=withOwed(u,feed,owed(owes,0,null));
        // A share of the stream that counts as dust ({@link PortPlan#DUST}) is owed as any, and no error.
        if(beyond>PortPlan.DUST*Math.max(1,most)){clamp(u.vessel(),beyond);com.wormzjl.icheme.IChemE.LOGGER.error("column status=OVERDRAWN unit={} port=GAS_SPACE given={}",u.id(),beyond);}
        var span=new Account(net,brought);
        u=withPort(u,feed,new Account(waits,feed.account().energy()).plus(span),feed.solids().plus(inert));if(with!=null){var tags=tagsOf(feed).plus(with);u=withTags(u,feed,gave==null?tags:less(tags,gave));}
        topology.column(u);
        if(r!=null)r.spans.computeIfAbsent(u.vessel(),d->new ArrayDeque<>()).addLast(new Span(start,end,span,inert,with==null?none():with));
    }
    /**
     * Whether the condenser's cooling water takes outlet {@code s}'s booking difference over the slice from {@code start}: where
     * the port offered its product, at the temperature its plan gave (the table's as of the fence), below the table's
     * {@link SplitTable#waterBelow}; the air (the totals alone) otherwise. Before any table, the water.
     */
    private boolean water(Run r,ColumnUnit.Station s,long start) {
        var table=r.tableAt(start-fence());if(table==null)return true;
        int k=table.product(s.port(),s.index());
        return table.waterTakes(k<0?Double.NaN:table.products().get(k).temperature());
    }
    /** What an inlet took, {@code moles} and {@code joule}, with the crystals of {@code solids} melted into it: each its component, with a population's stored sensible energy made true by its offset (plan section 11, D61). */
    Account melted(double[] moles,double joule,SolidInventory solids) {
        double[] arrived=moles.clone();double energy=joule;
        for(var p:solids.crystals()){var crystal=p.material().crystal();int c=axis.indexOf(crystal.component());arrived[c]+=p.massKg()/weights[c];energy+=p.massKg()*crystal.energyOffset();}
        return new Account(arrived,energy);
    }
    /** What outlet {@code device} gave after {@code fence}, mol: a span across the fence by time; what is older is dropped. State: a reload starts it empty. */
    private double givenSince(Run r,long device,long fence) {
        var queue=r.gifts.get(device);if(queue==null)return 0;
        while(!queue.isEmpty()&&queue.peekFirst().end()<=fence)queue.removeFirst();
        double later=0;for(var g:queue)later+=g.start()>=fence?g.moles():g.moles()*(g.end()-fence)/(double)(g.end()-g.start());
        return later;
    }
    /**
     * The heat one side of {@code utility} was owed per second by the last cycle at or before {@code through}, W: read as of the
     * fence, so a plan does not depend on when its job runs. Before any such cycle (a start, a reload) the table's duty at the
     * set feed, shared by the sides.
     */
    private double rate(Run r,ColumnUnit u,Utility utility,long through) {
        Duty last=null;var debt=r.debts.get(utility);if(debt!=null)for(var d:debt.rates)if(d.tick()<=through)last=d;
        if(last!=null)return last.watts();
        int units=Math.max(1,sides(u,utility).size());
        return r.table==null?0:Math.max(0,utility.sign()*-perFeed(r.table,utility)*setpoints(u).feedRate())/units;
    }
    /** {@code utility}'s duty per mole of feed in {@code t}, J (column sign: into the column); the condenser's its water's share. */
    private static double perFeed(SplitTable t,Utility utility) {
        return switch(utility.kind()) {
            case CONDENSER->t.condenserWaterPerFeed();
            case REBOILER->t.reboilerPerFeed();
            case PUMPAROUND->utility.index()<t.pumparoundPerFeed().length?t.pumparoundPerFeed()[utility.index()]:0;
        };
    }
    /**
     * The temperature {@code utility}'s outlet stops at, K (C6b, W4): a cooling side's ceiling, the condensate's (the accepted
     * condenser temperature) or the draw tray's (as {@code t} solved it) less the approach, at least 1 K; the reboiler's floor,
     * the bottoms' plus the approach.
     */
    private double bound(ColumnUnit u,SplitTable t,Utility utility) {
        return switch(utility.kind()) {
            case CONDENSER->Math.max(1,condenserTemperature(u)-APPROACH_KELVIN);
            case REBOILER->t.bottomsTemperature()+APPROACH_KELVIN;
            case PUMPAROUND->Math.max(1,t.drawTemperature(utility.index())-APPROACH_KELVIN);
        };
    }
    /** The heat partner of the registered side {@code side}, or 0. */
    private long partnerOf(long side) {
        if(side==0)return 0;var r=registry.registrations().get(side);
        return r==null||r.device().heat()==null?0:r.device().heat().partner();
    }
    /** {@code u}'s utilities that may have sides: the condenser, the reboiler, each pumparound of its set points. */
    private static List<Utility> utilities(ColumnUnit u) {
        var out=new ArrayList<Utility>(List.of(Utility.CONDENSER,Utility.REBOILER));
        for(int j=0;j<u.utilities().pumparounds().size();j++)out.add(Utility.pumparound(j));
        return out;
    }
    /** {@code u}'s sides of {@code utility} as its facts name them. */
    private static List<Long> sideList(ColumnUnit u,Utility utility) {
        return switch(utility.kind()) {
            case CONDENSER->u.condensers();
            case REBOILER->u.utilities().reboiler();
            case PUMPAROUND->u.utilities().pumparound(utility.index());
        };
    }
    /** {@code u}'s sides of {@code utility} that have a heat partner: those its duty goes to. */
    private List<Long> sides(ColumnUnit u,Utility utility) {
        var out=new ArrayList<Long>();
        for(long side:sideList(u,utility))if(partnerOf(side)!=0)out.add(side);
        return out;
    }
    /**
     * The heat {@code utility} can still take (or give) at the cycle at {@code tick}, J (C6b, W4): its hold,
     * {@link #CONDENSER_HOLD_CYCLES} of its duty per feed at the design rate, less its units times the fullest unit's transit
     * as of the fence (identical units in parallel share the duty equally, S3b, so the fullest bounds the whole), what outlets
     * booked after the fence left out. Unbounded where it has no side: the duty is the column's own.
     */
    private double room(Run r,ColumnUnit u,SplitTable t,Utility utility,long tick) {
        var sides=sides(u,utility);
        if(sides.isEmpty())return Double.POSITIVE_INFINITY;
        // A pumparound's kettle in reboiler service (WP6): a kettle on a pumparound is a steam generator; one built for a
        // reboiler raises no steam, so it takes none of the duty (PUMPAROUND_SHORT, its notice naming the service).
        if(utility.kind()==Utility.Kind.PUMPAROUND&&reboilerKettle(u,utility))return 0;
        var debt=r.debts.get(utility);double owed=0;
        for(long side:sides) {
            double held=coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(side),PhysicalFluidTopology.sideIdentity(partnerOf(side)),tick-fence());
            if(debt!=null)for(var o:debt.owed)if(o.booked()&&o.tick()>tick-fence())held-=o.joule();
            owed=Math.max(owed,utility.sign()*held);
        }
        // The water's hold is of its own share: an air-then-water condenser's trim takes part of the duty (COOLER_MODEL_PLAN.md section 6).
        // A pumparound's hold is of the duty its set point asks (L2): a table solved at a cut duty leaves its cooler the same hold.
        double[] asked=running(u,t).pumparoundsPerFeed();
        double duty=utility.kind()==Utility.Kind.PUMPAROUND&&utility.index()<asked.length?asked[utility.index()]:perFeed(t,utility);
        return condenserHoldSeconds()*Math.abs(duty)*u.setpoints().designFeedRate()-sides.size()*owed;
    }
    /**
     * Whether a side of {@code utility} is a kettle's shell not in steam service (WP6): a kettle's shell side that is no boiler
     * unit ({@link BoilerCut#cut}), as one built for a reboiler registers.
     */
    private boolean reboilerKettle(ColumnUnit u,Utility utility) {
        for(long side:sides(u,utility)) {
            var reg=topology.active().get(side);var heat=reg==null?null:reg.device().heat();
            if(heat!=null&&heat.unit()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.KETTLE&&heat.side()==com.wormzjl.icheme.science.equipment.HeatSides.Side.SHELL&&!BoilerCut.cut(reg))return true;
        }
        return false;
    }
    /** {@code step} with each short pumparound whose kettle is in reboiler service named so in its notice (WP6). */
    private ColumnCycle.Step kettleService(ColumnUnit u,ColumnCycle.Step step) {
        List<Condition.Active> out=null;
        for(int i=0;i<step.conditions().size();i++) {
            var c=step.conditions().get(i);
            if(c.condition()!=Condition.PUMPAROUND_SHORT||!reboilerKettle(u,Utility.pumparound(c.index())))continue;
            if(out==null)out=new ArrayList<>(step.conditions());
            out.set(i,new Condition.Active(c.condition(),c.value(),c.index(),String.format(Locale.ROOT,
                    "pumparound %d's kettle is in reboiler service, not steam service: it takes %.0f %% of its duty, the condenser the rest",c.index()+1,100*c.value()),c.outlet()));
        }
        return out==null?step:step.withConditions(out);
    }
    /** A cycle's {@code joule} owed to {@code utility} at {@code tick} (column sign reversed), and each side's heat rate for a valve the column sets (U2). */
    private void owed(Run r,ColumnUnit u,long tick,Utility utility,double joule) {
        owe(r,u,tick,utility,joule,false);
        var sides=sides(u,utility);if(sides.isEmpty())return;
        var rates=r.debt(utility).rates;
        rates.addLast(new Duty(tick,Math.max(0,utility.sign()*joule)/cycleSeconds()/sides.size()));
        PortAccounts.keep(rates,Duty::tick,tick-fence()-KEEP_TICKS);
    }
    /**
     * Books {@code joule} (J) into the transit of {@code utility}'s sides at {@code tick}, an equal share into each (S3b:
     * identical units in parallel take equal shares, so each passes its share of the duty). The record keeps one side's share.
     */
    private void owe(Run r,ColumnUnit u,long tick,Utility utility,double joule,boolean booked) {
        var sides=sides(u,utility);
        if(joule==0||sides.isEmpty())return;
        // An outlet's booking difference lands when its island's job completes, and no wait orders a side's slice after it.
        // So it is dated, and moves what its sides are handed, at the first cycle not yet run at or after the slice's end (batch
        // 2026-11-23-column-fence-lag, W2, option A): that cycle waits for every outlet through its tick, and a side's slice
        // at or after it waits for the cycle (ready), so every read of it is fenced by those waits at a fence of 0.
        if(booked&&tick>r.nextCycle)tick=r.nextCycle+Math.ceilDiv(tick-r.nextCycle,CYCLE_TICKS)*(long)CYCLE_TICKS;
        else if(booked)tick=r.nextCycle;
        double share=joule/sides.size();
        for(long side:sides)coordinator.owe(PhysicalFluidTopology.sideIdentity(side),PhysicalFluidTopology.sideIdentity(partnerOf(side)),share);
        var owed=r.debt(utility).owed;
        owed.addLast(new Owed(tick,share,booked));
        PortAccounts.keep(owed,Owed::tick,tick-fence()-KEEP_TICKS);
    }
    /**
     * A coupled side whose partner a running column holds (C6b, W4): a utility side reads the heat the column owes it as of
     * its slice start less the fence (the transit now, less what the column booked after that), its outlet stopped at its
     * bound: a cooling side's (the condenser's water, a pumparound cooler's) below the condensate or the draw tray by the
     * approach, the reboiler's heating above the bottoms by the approach. Every utility side (the condenser's water, the
     * reboiler's heating, a pumparound's cooler) reads at most the rate the column asks of it over the slice ({@link
     * #owedOverSlice}, on the heat's magnitude); the rest stays owed (batch 2026-12-08-flow-valve-pocket-hold, O1). A
     * side of a member the column holds otherwise moves no heat (a member whose Start found no utility side, or a save before
     * W4: its duty is the column's own).
     */
    @Override public com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read heatRead(long side,long partner,long start,double seconds,double transit) {
        var served=utilitySides.get(side);var r=served==null?null:runs.get(served.unit());
        var table=r==null?null:r.tableAt(start-fence());
        if(r!=null&&(table!=null||served.utility().kind()==Utility.Kind.CONDENSER)) {
            var utility=served.utility();var debt=r.debts.get(utility);
            // What this plan reads, as the last cycle left it: the next cycles are compared with it (levels).
            long device=side-PhysicalFluidTopology.sideIdentity(0);Long island=registry.owner(device);
            if(island!=null)coordinator.portRead(island,device,handed(r,topology.column(served.unit()),utility,device,lastCycle(r,start-fence())));
            double due=transit;if(debt!=null)for(var o:debt.owed)if(o.tick()>start-fence())due-=o.joule();
            var u=topology.column(served.unit());
            // The heat a valve the column sets carries (U2): the side's share of the last cycle's duty through the fence, and a
            // backlog beyond a cycle's lump and the slice over the hold.
            double rate=rate(r,u,utility,start-fence()),excess=Math.max(0,utility.sign()*due-rate*(seconds+cycleSeconds()));
            double asked=rate+excess/condenserHoldSeconds();
            // Every utility side is owed its heat at the duty's rate: a cycle's lump is on the books at once, the condenser's
            // water, the reboiler's heating and a pumparound's cooler each move it over the cycle, as the equipment exchanges
            // heat continuously. The rest stays owed; a backlog raises the rate asked (excess). On the heat's magnitude: the
            // reboiler's due is negative (its side gives).
            due=utility.sign()*owedOverSlice(utility.sign()*due,asked,seconds);
            double bound=utility.kind()==Utility.Kind.CONDENSER?Math.max(1,condenserTemperature(u)-APPROACH_KELVIN):bound(u,table,utility);
            return utility.gives()?com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read.heating(due,seconds,bound,asked)
                    :com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read.column(due,seconds,bound,asked,drawStream(r,u,table,utility,start-fence()));
        }
        var held=registry.registrations().get(partner-PhysicalFluidTopology.sideIdentity(0));
        return held!=null&&held.device().suspended()?com.wormzjl.icheme.science.fluid.network.ExchangerRelay.Read.NONE:null;
    }
    /**
     * The heat owed to one side of {@code utility}, {@code side}, as of the cycle at {@code tick}, J, on the heat's magnitude
     * ({@link Utility#sign}): the pair's transit less every owe and take dated after it, and the part of it one cycle hands
     * over at the duty's rate and a backlog's ({@link #owedOverSlice}).
     */
    private Handed owedAt(Run r,ColumnUnit u,Utility utility,long side,long tick) {
        double due=coordinator.transitAsOf(PhysicalFluidTopology.sideIdentity(side),PhysicalFluidTopology.sideIdentity(partnerOf(side)),tick-fence());
        var debt=r.debts.get(utility);if(debt!=null)for(var o:debt.owed)if(o.tick()>tick-fence())due-=o.joule();
        due*=utility.sign();
        double seconds=cycleSeconds(),rate=rate(r,u,utility,tick-fence()),excess=Math.max(0,due-rate*2*seconds);
        return new Handed(due,owedOverSlice(due,rate+excess/condenserHoldSeconds(),seconds));
    }
    private record Handed(double due,double cycle) {}
    /** What the cycle at {@code tick} hands {@code side} per second, W ({@link #owedAt}): what its island's plan reads of the column between two tables. */
    private double handed(Run r,ColumnUnit u,Utility utility,long side,long tick){return owedAt(r,u,utility,side,tick).cycle()/cycleSeconds();}
    /**
     * The heat's magnitude a utility side (the condenser's water, the reboiler's heating, a pumparound's cooler) is handed over
     * a slice of {@code seconds}, J: what is due ({@code due}, signed by {@link Utility#sign}), at most the rate the column asks
     * of it ({@code asked}, W: its share of the last cycle's duty, plus a backlog over the hold). A due below it, or negative
     * (more taken or given than owed), passes whole.
     */
    static double owedOverSlice(double due,double asked,double seconds){return Math.min(due,asked*seconds);}
    /**
     * A pumparound cooler's other stream (L5 of batch 2026-11-17-column-cold-feed): the draw liquid on the curve its table's
     * solve sampled, entering at the draw tray's temperature as {@code table} solved it, at the design circulation (decision D3:
     * the duty its set point asks at the design feed over a {@link com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis#paFall}
     * fall, the sizer's), all as of {@code fence}. Null for any other utility, or where no curve is known (a reload before its
     * solve): the ceiling alone bounds the heat, as before L5.
     */
    private com.wormzjl.icheme.science.fluid.network.ExchangerRelay.ColumnStream drawStream(Run r,ColumnUnit u,SplitTable table,Utility utility,long fence) {
        if(utility.kind()!=Utility.Kind.PUMPAROUND||table==null)return null;
        var curves=r.curvesAt(fence);int j=utility.index();
        if(j>=curves.size()||curves.get(j)==null)return null;
        var curve=curves.get(j);double[] asked=running(u,table).pumparoundsPerFeed();
        double draw=table.drawTemperature(j),fall=Math.min(com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis.DEFAULT.paFall(),draw-curve.temperature(0));
        double drop=curve.enthalpyAt(draw)-curve.enthalpyAt(draw-fall),duty=j<asked.length?Math.abs(asked[j])*u.setpoints().designFeedRate():0;
        if(!(drop>0)||!(duty>0)||!(fall>0))return null;
        return new com.wormzjl.icheme.science.fluid.network.ExchangerRelay.ColumnStream(curve,curve.enthalpyAt(draw),duty*fall/(drop*com.wormzjl.icheme.science.flowsheet.sizing.DesignBasis.DEFAULT.paFall()));
    }
    /**
     * What a pumparound owes a boiler unit at the unit's cycle (WP6): {@code owed}, the heat due as of the tick, J (the pair's
     * transit less every owe and take dated after it, {@link #heatRead}'s arithmetic); {@code most}, what one cycle hands over at
     * the duty's rate, J (the lesser of {@code owed} and the rate asked over a cycle, {@link #owedOverSlice}: the side's share of
     * the last cycle's duty, plus a backlog over the hold); {@code draw}, the draw tray's temperature as the table in force
     * solved it, K; {@code stream}, the pumparound's own stream on the curve its table's solve sampled ({@link #drawStream}: the
     * draw liquid entering at the draw tray, at the design circulation), null where no curve is known; {@code seconds}, one
     * cycle's process seconds.
     */
    public record Due(double owed,double most,double draw,@org.jetbrains.annotations.Nullable com.wormzjl.icheme.science.fluid.network.ExchangerRelay.ColumnStream stream,double seconds) {}
    /**
     * Boiler {@code boiler}'s due from the pumparound it cools as of online tick {@code tick} (WP6), or null where no running
     * column owes it (no pumparound names it, or its column has no table yet): the unit then takes nothing.
     */
    public @org.jetbrains.annotations.Nullable Due owed(long boiler,long tick) {
        var served=utilitySides.get(PhysicalFluidTopology.sideIdentity(boiler));
        if(served==null||served.utility().kind()!=Utility.Kind.PUMPAROUND)return null;
        var r=runs.get(served.unit());var table=r==null?null:r.tableAt(tick-fence());
        if(table==null)return null;
        var utility=served.utility();var u=topology.column(served.unit());
        var owed=owedAt(r,u,utility,boiler,tick);
        return new Due(owed.due(),Math.max(0,owed.cycle()),table.drawTemperature(utility.index()),drawStream(r,u,table,utility,tick-fence()),cycleSeconds());
    }
    /** Whether a column holds boiler {@code boiler}'s shell as a pumparound's side (WP6): its heat is the pumparound's. */
    public boolean serves(long boiler) {
        var served=utilitySides.get(PhysicalFluidTopology.sideIdentity(boiler));
        return served!=null&&served.utility().kind()==Utility.Kind.PUMPAROUND;
    }
    /**
     * Whether boiler {@code boiler}'s cycle at online tick {@code tick} may read what its column owes it (WP6): the unit then
     * reads every owe dated at or before the tick. It waits only while a running column that can owe heat has a cycle due at or
     * before the tick. A column that is not running, or not yet cycling, owes nothing, and the drum cycles on with no heat:
     * no run; or no table in force and none due to apply by the tick (a first solve refused, or not yet asked: no pending, or
     * one applying after the tick). A first solve due to apply by the tick with no answer yet is waited for, so a take depends on
     * ticks only, not on when a worker answered.
     */
    public boolean cycledThrough(long boiler,long tick) {
        var served=utilitySides.get(PhysicalFluidTopology.sideIdentity(boiler));
        var r=served==null?null:runs.get(served.unit());
        if(r==null||r.nextCycle>tick-fence())return true;
        return r.table==null&&(r.pending==null||r.pending.applyAt()>tick-fence());
    }
    /**
     * Boiler {@code boiler} took {@code joule} (J, at least 0) of its pumparound's heat at online tick {@code tick} (WP6): out of
     * the pair's transit, and one owe of its negative dated at the tick, as an outlet's booking makes ({@link #owe}), so a read
     * as of an earlier tick (a cycle's room, {@link #room}) gives it back. A column cycle waiting on the unit looks again.
     */
    public void taken(long boiler,long tick,double joule) {
        if(!(joule>=0)||!Double.isFinite(joule))throw new IllegalArgumentException("Invalid heat taken: "+joule);
        var served=utilitySides.get(PhysicalFluidTopology.sideIdentity(boiler));
        if(served==null||served.utility().kind()!=Utility.Kind.PUMPAROUND)return;
        bookedWhileDue=true;
        var r=runs.get(served.unit());
        if(r==null||joule==0)return;
        coordinator.owe(PhysicalFluidTopology.sideIdentity(boiler),PhysicalFluidTopology.sideIdentity(partnerOf(boiler)),-joule);
        var owed=r.debt(served.utility()).owed;
        owed.addLast(new Owed(tick,-joule,true));
        PortAccounts.keep(owed,Owed::tick,tick-fence()-KEEP_TICKS);
    }
    /**
     * What a kettle boiling at {@code saturation} (K) takes of {@code due} over one cycle, J (WP6, plan section 3.5; the main
     * thread's D2 C): the pumparound's stream cools on its curve from the draw tray down to T_sat plus {@link #APPROACH_KELVIN}
     * at its circulation, and the kettle takes the lesser of {@link Due#most} and what that cooling gives over the cycle. Nothing
     * while T_sat plus the approach reaches the draw tray. Without a curve (a reload before its solve) the draw tray alone bounds
     * it, as a cooler's ceiling does. What it leaves stays owed: the pumparound's room fills, and the cycle books what it takes
     * (PUMPAROUND_SHORT, a notice, by the cooler's rule).
     */
    public static double kettleTakes(@org.jetbrains.annotations.Nullable Due due,double saturation) {
        if(due==null||!(due.most()>0)||!Double.isFinite(saturation))return 0;
        double floor=saturation+APPROACH_KELVIN;
        if(!(floor<due.draw()))return 0;
        var stream=due.stream();
        if(stream==null)return due.most();
        double gives=stream.massFlow()*(stream.inlet()-stream.curve().enthalpyAt(floor))*due.seconds();
        return Math.max(0,Math.min(due.most(),gives));
    }
    /** {@code u} with station {@code s}'s tags (by its port and index) set to {@code set} on the world tag axis (WP7a). */
    private ColumnUnit withTags(ColumnUnit u,ColumnUnit.Station s,TagSet set) {
        var next=new ArrayList<ColumnUnit.Station>();for(var st:u.stations())next.add(st.port()==s.port()&&st.index()==s.index()?st.withTags(AccountTags.of(set,st.tags(),tags)):st);
        return u.withStations(u.running(),next);
    }

    // ---------------- the stations' tags: the one conversion between the record (by id) and the world tag axis (WP7a) ----------------

    /**
     * The live total of the units' account tags by tag id, kg, for the world's closure ({@link WorldTopologyLedger#accountTags}):
     * the column stations' (WP7a) and the batch stills' (WP7b), an account of none stated at its moles' default profile.
     */
    public Map<String,Double> accountTags(){return topology.accountTags(tags);}
    /** Station {@code s}'s tags on the world tag axis: its stated ones; none stated, the default profile on its moles. */
    private TagSet tagsOf(ColumnUnit.Station s){return s.tags()==null?tags.defaults(s.account().moles()):AccountTags.onAxis(s.tags(),tags);}
    /**
     * {@code u} with every station of none stated that holds moles made explicit, its moles' default profile on {@code axis}
     * (WP7a): before its unit leaves ({@link WorldTopologyLedger#removeColumn} books by id and refuses one that is not) and at
     * its first cycle. An axis of no tags states none.
     */
    static ColumnUnit explicit(ColumnUnit u,TagModel axis) {
        if(u==null||axis.tagCount()==0||u.stations().stream().noneMatch(ColumnUnit.Station::implicitTags))return u;
        var next=new ArrayList<ColumnUnit.Station>();
        for(var s:u.stations())next.add(s.implicitTags()?s.withTags(AccountTags.of(axis.defaults(s.account().moles()),null,axis)):s);
        return u.withStations(u.running(),next);
    }
    private static ColumnUnit withOwed(ColumnUnit u,ColumnUnit.Station s,ColumnUnit.@Nullable Owed owed) {
        return u.withStations(u.running(),u.stations().stream().map(st->st.port()==s.port()&&st.index()==s.index()?st.withOwed(owed):st).toList());
    }
    private static ColumnUnit withPort(ColumnUnit u,ColumnUnit.Station s,Account account,SolidInventory solids) {
        var next=new ArrayList<ColumnUnit.Station>();for(var st:u.stations())next.add(st==s||st.port()==s.port()&&st.index()==s.index()?st.withAccount(account).withSolids(solids):st);
        return u.withStations(u.running(),next);
    }
}
