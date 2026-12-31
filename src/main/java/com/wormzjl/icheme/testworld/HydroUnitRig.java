package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.IChemE;
import com.wormzjl.icheme.runtime.control.ControlOutput;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.client.gui.control.ProgramDraft;
import com.wormzjl.icheme.network.SimulatorResults;
import com.wormzjl.icheme.runtime.assembly.AssemblyService;
import com.wormzjl.icheme.runtime.assembly.AssemblyStore;
import com.wormzjl.icheme.runtime.control.ControlSettings;
import com.wormzjl.icheme.runtime.control.ValveSignal;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ReactorLayout;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.flowsheet.FlowStream;
import com.wormzjl.icheme.science.flowsheet.FlowsheetFile;
import com.wormzjl.icheme.science.flowsheet.SheetBody;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.OperationView.Phase;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.reactor.ReactorDesign;
import com.wormzjl.icheme.world.item.CatalystItem;
import com.wormzjl.icheme.world.level.block.EquipmentStructure.Vessel;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * The pieces a hydroprocessing unit's plant is built from (batch 2026-12-23-test-world-hydroprocessing, P4r), each unit's own
 * layout in a class of its own ({@link HydroDieselRig}). The pieces take their sizes from a unit's {@link HydroUnit.Sized} by tag
 * and name no unit.
 *
 * <p>A layout goes in three passes, so a line laid early never walls in a later one:
 * <ol>
 * <li>the units: {@link #exchanger}, {@link #drum}, {@link #pump}, {@link #compressor}, {@link #heater}, {@link #cooler},
 *     {@link #reactor}. Each keeps its own box clear of lines, an exchanger the space its tube bundle is drawn into too;
 * <li>the leads: {@link #lead} takes a nozzle's straight run, and where the nozzle looks down under its unit the way out
 *     from under it; {@link #edge} the straight run off a generator or a void at the unit's edge. A lead's cells are held;
 * <li>the lines: {@link #line} from lead to lead, {@link #tee} from a lead onto a line, each laid at its bore as the pipe
 *     laying tool lays it, so two lines may pass side by side.
 * </ol>
 * Then the valves ({@link #valve}) and, once they stand, their meters, probes, cables and settings ({@link #fitted}).
 */
public abstract class HydroUnitRig {
    /** What works a valve. */
    public enum Duty {
        /** Its own flowmeter, on a set flow, kg/s: the valve's own set, which a box may work. */
        FLOW,
        /** Its own pressure probe, on the pressure it holds upstream, Pa. */
        PRESSURE,
        /** Its own controller on a drum's body level, by {@link #level}; shut until the plant is set. */
        LEVEL,
        /** An automated shutoff valve, by a program. */
        SHUTOFF
    }

    /** The straight pipes a nozzle or a boundary's line runs before its first bend, at the least. */
    static final int RUN = 2;

    /** Where the safety valve of a separator that works at {@code working} opens, Pa absolute: the working pressure stands at nine tenths of the set over the air's, to the next half bar ({@code HYDROPROCESSING_DESIGN_BASIS.md}). */
    static double relief(double working) {
        return Math.ceil((1 + (working / 1e5 - 1) / .9) * 2) / 2 * 1e5;
    }

    /** The most a pump's level loop asks of it and what a make-up train holds, over the sheet's flow: real equipment's 20 % spare. */
    static final double SPARE = 1.2;

    /** A line's end: its pipes from what it meets, {@code meets}, outward. */
    public record Lead(BlockPos meets, List<BlockPos> cells) {
        public Lead {
            cells = List.copyOf(cells);
        }
    }

    /** An end of a line at the unit's edge that is left for the lines between the units ({@link RackLines}): the free cell they begin at, and the way out of the unit from it. */
    public record End(BlockPos at, Direction out) {
        /** The unit's own last pipe. */
        BlockPos pipe() {
            return at.relative(out.getOpposite());
        }
    }

    /** A valve of the plant: where it stands, its outlet's side, what works it, its own set (kg/s or Pa; 0: shut). */
    public record Valve(BlockPos at, Direction outlet, Duty duty, double set) {
    }

    /** A drum level's loop: the valve that works it, its set, percent of the height; {@code boot}: the water's in its boot, percent of the boot's depth; {@code fills}: the valve lets liquid in, not out. */
    private record Level(String drum, String valve, double percent, boolean boot, boolean fills) {
        String reading() {
            return drum + (boot ? " boot" : " level");
        }
    }

    /** A drum level's loop on the plant's column: the column takes the feed that holds the drum's level, percent of the height, from a controller box. */
    private record FeedLevel(String drum, double percent, BlockPos box) {
    }

    /** A cascade: the temperature read on the pipe {@code probe} sets the flow of valve {@code valve}, {@code least} to {@code most} kg/s; {@code warms}: more flow raises it; from a controller box. */
    private record Cascade(String valve, BlockPos probe, @Nullable BlockPos hotProbe, HydroControls.@Nullable Ahead ahead, double kelvin, double least, double most, boolean warms, BlockPos box) {
        String reading() {
            return valve + " temperature";
        }

        String hot() {
            return valve + " hot side";
        }
    }

    /** Reactor {@code reactor}'s quench valves, on the gas of the compressor {@code compressor}, whose sheet has it at {@code density}, kg/m³: {@link HydroControls#quench}. {@code valve}: the metered valve of the cold gas into the reactor's top, behind the reactor {@code feeder}; both null where there is none. */
    private record Quench(String reactor, String compressor, double density, @Nullable String feeder, @Nullable String valve, List<HydroControls.Quench> valves, BlockPos box) {
        String title() {
            return reactor + " quench";
        }
    }

    /**
     * What lets pump {@code pump} run ({@link HydroControls}), from a controller box: the hydrogen read on the pipe {@code meter} over and under its marks, kg/s, room in the
     * drum {@code drum} behind it and the bed of {@code reactor} not hot, by its thermowells (all null: a low level permissive on the drum {@code holds} alone); {@code holds}: the drum
     * ahead of it, whose level its flow holds at {@code percent}, m³/s at most {@code most} (null: its flow is its page's own; {@code most} 0: the level stops the pump and its flow does not hold it);
     * {@code boot}: that level is the water's in the drum's boot, percent of the boot's depth.
     */
    private record Permit(String pump, @Nullable BlockPos meter, double high, double low, @Nullable String drum, @Nullable String reactor, @Nullable String holds, boolean boot, double percent, double most, @Nullable Bottoms takes, BlockPos box) {
        String reading() {
            return pump + " hydrogen";
        }

        /** The level of the drum ahead of it. */
        String ahead() {
            return holds + (boot ? " boot" : " level");
        }

        /** Whether the pump's flow holds the level of the drum ahead of it. */
        boolean regulates() {
            return holds != null && most > 0;
        }

        String title() {
            return pump + (meter == null ? regulates() ? " low level and flow" : " low level" : holds == null && takes == null ? " permissive" : " permissive and flow");
        }
    }

    /**
     * What lets the wash pump {@code pump} run ({@link HydroControls#lowSuction}), from a controller box: the pressure read on the pipe {@code meter} of its suction line; {@code oil}: the oil pump
     * its flow follows, {@code share} kg for each kg, at most {@code most} kg/s (null: its flow is its page's own).
     */
    private record Wash(String pump, String line, BlockPos meter, @Nullable String oil, double share, double most, BlockPos box) {
        String reading() {
            return pump + " suction pressure";
        }

        String title() {
            return pump + (oil == null ? " low suction" : " low suction and flow");
        }
    }

    /** The skimming of drum {@code drum}'s oil through the automated shutoff valve {@code valve}; from a controller box. */
    private record Skim(String drum, String valve, BlockPos box) {
        String title() {
            return drum + " oil skimming";
        }
    }

    /** A solution's strength read on the pipe {@code sample}, {@code compound}'s share of its water by mass, held at {@code share} by the water through valve {@code valve}, at most {@code most} kg/s; from a controller box. */
    private record Strength(String valve, BlockPos sample, String compound, double share, double most, BlockPos box) {
        String reading() {
            return valve + " strength";
        }
    }

    /** What lets fuel to the heater {@code heater} through the automated shutoff valve {@code shutoff}: the oil read on the pipe {@code meter} over and under its marks, kg/s; from a controller box. */
    private record Fuel(String heater, String shutoff, BlockPos meter, double high, double low, BlockPos box) {
        String reading() {
            return shutoff + " flow";
        }
    }

    /** The low-low level switch of the drum {@code drum}: it shuts the automated shutoff valves {@code shutoffs}, which let {@code what} through; from a controller box. */
    private record LowLow(String drum, List<String> shutoffs, String what, BlockPos box) {
        String title() {
            return drum + " low-low level";
        }
    }

    /** A flow in ratio: valve {@code valve} passes {@code share} kg for each kg through the valves and pumps {@code oils}, at most {@code most} kg/s; from a controller box. */
    private record Ratio(String valve, List<String> oils, double share, double most, BlockPos box) {
    }

    /** A gas loop's make-up: valve {@code valve} by drum {@code drum}'s pressure, held at {@code set}, Pa, with at most {@code most} kg/s; from a controller box. */
    private record Refill(String valve, String drum, double set, double most, @Nullable String purge, BlockPos box) {
        String pressure() {
            return drum + " pressure";
        }
    }

    public final PlantBuilder plant;
    /** The column rig whose helpers the pieces share: power, drives, heaters, supplies. A unit with a column lays it on the same rig. */
    public final CrudeUnitPlant.Rig tools;
    public final HydroUnit.Sized sized;
    public final Map<String, Vessel> units = new LinkedHashMap<>(), motors = new LinkedHashMap<>();
    public final Map<String, List<BlockPos>> lines = new LinkedHashMap<>();
    public final Map<String, Double> bores = new LinkedHashMap<>();
    public final Map<String, Valve> valves = new LinkedHashMap<>();
    /** Each generator and void at the unit's edge by its stream. */
    public final Map<String, BlockPos> ends = new LinkedHashMap<>();
    /** Each end left open for the lines between the units, by its stream. */
    public final Map<String, End> joins = new LinkedHashMap<>();
    /** The tees by the line that begins or ends there on another; a line between two others has its first under {@link UnitPage#off}. */
    final Map<String, BlockPos> joints = new LinkedHashMap<>();
    /** The names, on its station's page, of the ends its networks have at the check valves that part them from other networks, by the key the page saves each under ({@link RackLines}). */
    final Map<String, String> parted = new LinkedHashMap<>();
    /** Whether the unit's solvent, hydrogen and waters come from other units and go back to them: told before the build, their ends are then {@link #joins}. */
    public boolean joined;
    /** The amine absorber in the unit's gas loop; null without one. */
    public @Nullable LoopAbsorber absorber;
    /** The valves of its assembly, each with its outlet, and the pipe its treated gas is read on. */
    private final Map<BlockPos, Direction> assembly = new LinkedHashMap<>();
    private @Nullable BlockPos sampled;
    /** Each reading by what it reads: a valve's own, a drum's level. */
    public final Map<String, UUID> readings = new LinkedHashMap<>();
    private final List<Level> levels = new ArrayList<>();
    private final List<FeedLevel> feeds = new ArrayList<>();
    private final List<Cascade> cascades = new ArrayList<>();
    private final List<Permit> permits = new ArrayList<>();
    private final List<Wash> washes = new ArrayList<>();
    private final List<Quench> quenches = new ArrayList<>();
    private final List<Skim> skims = new ArrayList<>();
    private final List<Strength> strengths = new ArrayList<>();
    private final List<Fuel> fuels = new ArrayList<>();
    private final List<LowLow> lowLows = new ArrayList<>();
    private final List<Ratio> ratios = new ArrayList<>();
    private final List<Refill> refills = new ArrayList<>();
    private final Set<BlockPos> held = new HashSet<>();

    /** A unit whose every vessel is of stainless steel, its column's too, unless {@link CrudeUnitPlant.Rig#overhead} says other: hydrogen sulfide with hydrogen, sour water or a stripper's wet overhead meets each. */
    public HydroUnitRig(PlantBuilder plant, CrudeUnitPlant.Rig tools, HydroUnit.Sized sized) {
        this.plant = plant;
        this.tools = tools;
        this.sized = sized;
        plant.bendCost = CrudeUnitPlant.BEND_COST;
        plant.material = Metallurgy.STAINLESS_STEEL;
    }

    /** A column of the unit with its condenser, receiver and reflux pump: its tag, the plant from its base, and the rig that lays it. */
    record Section(String tag, PlantBuilder plant, CrudeUnitPlant.Rig tools) {
        BlockPos origin() {
            return plant.column.origin();
        }

        com.wormzjl.icheme.science.plant.column.@Nullable OperationView view() {
            return plant.world.columnView(plant.position(origin()));
        }
    }

    /** The columns of a unit of several, each laid from a base of its own ({@link PlantBuilder#beside}); empty where {@link #tools} lays the unit's only one. */
    final List<Section> sections = new ArrayList<>();

    /** The unit's columns with a condenser; none before they are placed. */
    List<Section> columns() {
        return !sections.isEmpty() ? sections : plant.column == null ? List.of() : List.of(new Section(Objects.requireNonNullElse(columnTag(), "the column"), plant, tools));
    }

    /** Every rig that lays or wires a part of the unit. */
    List<CrudeUnitPlant.Rig> rigs() {
        var out = new ArrayList<>(List.of(tools));
        for (var s : sections) out.add(s.tools());
        return out;
    }

    /** The motors of the unit, and the pieces its columns' assemblies take in ({@link CrudeUnitPlant.Rig#members}). */
    List<Vessel> allMotors() {
        var out = new ArrayList<Vessel>();
        for (var rig : rigs()) out.addAll(rig.motors);
        out.addAll(motors.values());
        return out;
    }

    List<BlockPos> members() {
        return rigs().stream().flatMap(rig -> rig.members().stream()).toList();
    }

    // ---- the units -------------------------------------------------------------------------------------------------------

    /** {@code shape} at the offset ({@code x}, {@code y}, {@code z}) from the plant's base, its box clear of the lines. */
    public Vessel place(String tag, EquipmentShape shape, int x, int y, int z) {
        return place(tag, shape, null, x, y, z);
    }

    private Vessel place(String tag, EquipmentShape shape, @Nullable ReactorDesign design, int x, int y, int z) {
        var vessel = plant.place(shape, design, charges.get(tag), x, y, z);
        units.put(tag, vessel);
        int[] e = body(shape);
        plant.keep(vessel.origin().offset(e[0], -y, e[4]), vessel.origin().offset(e[1], e[3], e[5]));
        // Where its data cable comes to its socket.
        for (var at : CrudeUnitPlant.Rig.dataLead(vessel)) {
            held.add(at);
            plant.kept.add(at);
        }
        IChemE.LOGGER.info("hydro_unit_rig {} {} at {} box x {}..{} y {}..{} z {}..{}", tag, CrudeUnitPlant.describe(shape), new BlockPos(x, y, z).toShortString(), x + e[0], x + e[1], y + e[2], y + e[3], z + e[4], z + e[5]);
        return vessel;
    }

    /** By drum, what it is built holding. */
    private final Map<String, com.wormzjl.icheme.runtime.fluid.StartingCharge> charges = new HashMap<>();

    /** Of its set, what a gas space is commissioned at: the rest is room for its first warming. */
    private static final double COMMISSIONED = .97;

    /**
     * The drums {@code drums}, one gas space, are built holding cold hydrogen of the header's at {@link #COMMISSIONED} of {@code set}, Pa: the pressure at which the space
     * first gives gas, as a loop is pressured before its oil. What the oil then pushes out leaves by the relief. Drums that a compressor or a shut valve parts are each
     * charged alone. The lines fill by their first flow, the reactors by the make-up. Called before the drums are placed.
     */
    protected void charged(double set, String... drums) {
        for (var tag : drums) charges.put(tag, cold(tag, set, sized.shape(tag).volume()));
    }

    /** {@code volume} m³ of cold hydrogen of the header's at {@link #COMMISSIONED} of {@code set}, Pa, which {@code tag} is built holding. */
    private com.wormzjl.icheme.runtime.fluid.StartingCharge cold(String tag, double set, double volume) {
        double[] amounts = new double[model().components().size()];
        HydrogenUnit.HYDROGEN.forEach((id, share) -> amounts[model().components().indexOf(id)] = share);
        double density = 1 / model().flashTP(HydrogenUnit.HEADER_TEMPERATURE, COMMISSIONED * set, amounts, () -> { }).volume();
        var moles = new HashMap<String, Double>();
        HydrogenUnit.HYDROGEN.forEach((id, share) -> moles.put(id, share * density * volume));
        IChemE.LOGGER.info("hydro_unit_rig {} built at {} bar with {} kg of hydrogen in {} m3", tag, COMMISSIONED * set / 1e5,
                moles.get("Hydrogen") * model().molecularWeights()[model().components().indexOf("Hydrogen")], volume);
        return new com.wormzjl.icheme.runtime.fluid.StartingCharge(moles, HydrogenUnit.HEADER_TEMPERATURE);
    }

    /** The box of {@code shape}'s own cells, its nozzles' pipes left out: {min x, max x, min y, max y, min z, max z}. */
    static int[] body(EquipmentShape shape) {
        int[] e = {Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE};
        var layout = ShapeRasterizer.layout(shape);
        var cells = new ArrayList<>(layout.shell());
        cells.addAll(layout.interior());
        for (var c : cells) {
            int[] at = {c.x(), c.y(), c.z()};
            for (int k = 0; k < 3; k++) {
                e[2 * k] = Math.min(e[2 * k], at[k]);
                e[2 * k + 1] = Math.max(e[2 * k + 1], at[k]);
            }
        }
        return e;
    }

    // ---- beside its rack -----------------------------------------------------------------------------------------------

    /** The unit's places beside its rack; null: it stands in the row, at the places its rig writes down. */
    @Nullable UnitPlan plan;
    /** The side of the main rack it stands on, and from the plant's base the battery limit on the rack's centre line. */
    private RefineryPlot.Side side = RefineryPlot.Side.EAST;
    private BlockPos limit = BlockPos.ZERO;
    /** What a line that may ride the rack carries. Its tier is the one the unit's plan gave it by its name ({@link PipeRack#tier}); the two are told where it is laid, as the plan's list tells them. */
    static final int LIQUIDS = RackTiers.LIQUIDS, GASES = RackTiers.GASES;

    /** A plant for a unit on {@code side} of the main rack by {@code plan}, {@code limit} its battery limit on its rack's centre line; its base is the origin of {@code column}, or the limit where that is null. */
    static PlantBuilder racked(net.minecraft.server.level.ServerLevel level, UnitPlan plan, RefineryPlot.Side side, BlockPos limit, @Nullable String column) {
        var origin = column == null ? BlockPos.ZERO : plan.origin(side, column);
        return ColumnTestWorld.refineryBuilder(level, limit.offset(origin), plan.low(side).subtract(origin), plan.high(side).subtract(origin).above(TALL));
    }

    /** Over the ground, the height of a unit's box. */
    static final int TALL = 44;

    /** The unit stands by {@code plan}, whose piece {@code column} is the plant's base ({@link #racked(net.minecraft.server.level.ServerLevel, UnitPlan, RefineryPlot.Side, BlockPos, String)}). Told before the build. */
    void stands(UnitPlan plan, RefineryPlot.Side side, @Nullable String column) {
        this.plan = plan;
        this.side = side;
        limit = column == null ? BlockPos.ZERO : BlockPos.ZERO.subtract(plan.origin(side, column));
    }

    /** The unit stands at {@code place} of the world's plot: beside the rack the place has, which reaches over the corridor, its lines to and from the other units left open for {@link RackLines}. Told before the build. */
    void on(RefineryPlot.Place place) {
        if (place.lot.plan().width != Objects.requireNonNull(plan).width) throw new IllegalStateException(place.lot.name() + " was placed beside a rack " + plan.width + " wide, its plot has one of " + place.lot.plan().width);
        rack = place.rack();
        name = place.lot.name();
        joined = true;
        // Where its signal cable leaves, on top of the rack.
        for (var at : place.trunk()) if (plant.inside(at)) plant.reserved.add(at);
    }

    /** The unit's name on the world's plot; null elsewhere. */
    private @Nullable String name;

    /** Where the line between the units that begins or ends at {@code stream}'s end comes on the unit's rack or off it. */
    Set<BlockPos> doors(String stream) {
        if (name == null) return Set.of();
        return rack.doors(UnitPlan.over(RackLines.carriedAs(name, stream)), 2 * rack.column(joins.get(stream).at()) >= rack.width);
    }

    /** The rack, before anything else is built: a unit alone has it over its own ground, a unit in the row none. */
    void rack() {
        if (plan == null) return;
        if (rack == null) rack = plan.rack(side, plant.base.offset(limit), 0, List.of());
        plant.rack(rack);
        // The clear room under it: a line crosses the rack on the level over that, or higher.
        for (var at : rack.under()) if (plant.inside(at)) plant.kept.add(at);
    }

    /** The check valves inside the unit that part it from a network that is not its own, by their names. */
    Map<String, End> unitBoundaries() {
        return Map.of();
    }

    /** Where check valve {@code name} stands and the way it lets the stream through. */
    End checked(String name) {
        return Objects.requireNonNull(checks.get(name), name);
    }

    /** Whether the unit stands beside its rack. */
    boolean racked() {
        return plan != null;
    }

    /** Away from the main rack; in the row to the east. */
    Direction outward() {
        return side == RefineryPlot.Side.WEST ? Direction.WEST : Direction.EAST;
    }

    /** The way {@code tag}'s front looks: a drum's head, an exchanger's channel. */
    Direction front(String tag) {
        return Direction.valueOf(unit(tag).shape().front().name());
    }

    /** What places a piece at the offset ({@code x}, 0, {@code z}), its front to {@code front}. */
    interface Placing {
        void at(Heading front, int x, int z);
    }

    /** From the plant's base, where {@code tag}'s origin stands in the plan. */
    BlockPos placeOf(String tag) {
        return limit.offset(Objects.requireNonNull(plan, "a unit in the row").origin(side, tag));
    }

    /** {@code tag} at its place in the plan, turned as the plan has it. */
    void byPlan(String tag, Placing piece) {
        var plan = Objects.requireNonNull(this.plan, "a unit in the row");
        var at = placeOf(tag);
        piece.at(UnitPlans.front(sized.shape(tag), plan.item(tag).z1() < 0 ? UnitPlan.Row.NORTH : UnitPlan.Row.SOUTH), at.getX(), at.getZ());
    }

    /** The end of the line {@code stream} at the battery limit, {@code across} blocks from the rack's centre line, on the ground: {@link #edge}, or {@code open} between units ({@link #openEdge}). */
    Lead atLimit(String stream, BlockState end, int across, boolean open) {
        var at = limit.offset(UnitPlan.at(side, 1, across));
        // A block short of the pieces' own clear boxes, which reach one into the strip.
        return open ? openEdge(stream, end, at, outward(), UnitPlan.LIMIT - 3) : edge(stream, end, at.getX(), 0, at.getZ(), outward(), UnitPlan.LIMIT - 3);
    }

    /** The end of the line {@code stream} at the unit's far edge, past its rack's end. */
    Lead atFarEnd(String stream, BlockState end, int across) {
        var at = limit.offset(UnitPlan.at(side, Objects.requireNonNull(plan).rack() + UnitPlan.VERGE, across));
        return edge(stream, end, at.getX(), 0, at.getZ(), outward().getOpposite(), 2);
    }

    /** The end of the line {@code stream} straight ahead of the run {@code from}, a pipe between them, where the unit's ground ends there. */
    Lead ahead(String stream, BlockState end, Lead from) {
        var last = from.cells().getLast();
        var way = PlantBuilder.toward(from.meets(), from.cells().getFirst());
        var at = last.relative(way, 2).subtract(plant.base);
        return edge(stream, end, at.getX(), at.getY(), at.getZ(), way.getOpposite(), 1);
    }

    /** From the plant's base, where a controller box of {@code tag} stands: in the row at ({@code x}, 0, {@code z}); beside a rack as {@link #desk(String)} has it. */
    BlockPos desk(String tag, int x, int z) {
        return plan == null ? new BlockPos(x, 0, z) : desk(tag);
    }

    /** The same beside a rack: the free cell nearest to its middle on the side away from the rack. */
    BlockPos desk(String tag) {
        var plan = Objects.requireNonNull(this.plan, "a unit in the row");
        var item = plan.item(tag);
        boolean north = item.z1() < 0;
        int middle = (item.d0() + item.d1()) / 2;
        for (int back = 2; back <= UnitPlan.VERGE; back++) for (int k = 0; k <= UnitPlan.DIRECT; k++) for (int d : new int[]{middle + k, middle - k}) {
            var at = limit.offset(UnitPlan.at(side, d, north ? item.z0() - back : item.z1() + back));
            var cell = plant.base.offset(at);
            if (plant.free(cell, Set.of()) && !plant.kept.contains(cell)) return at;
        }
        throw new IllegalStateException("No room for a controller box by " + tag);
    }

    /** An exchanger with its channel to {@code channel}, high enough that a line leaves its bottom nozzles straight down; beyond its channel the ground its bundle is drawn over stays clear. */
    public Vessel exchanger(String tag, Heading channel, int x, int z) {
        var built = sized.shape(tag);
        int length = (int) Math.round(built.tangentLength());
        var shape = EquipmentShape.designed(built.kind(), built.diameter(), length, channel, built.support() + RUN, built.bank()).withExchangerType(built.exchangerType());
        var vessel = place(tag, shape, x, 0, z);
        int[] e = body(shape);
        var way = Direction.valueOf(channel.name());
        // The bundle comes out at the shell's height, between the tube side's two lines.
        var low = vessel.origin().offset(e[0], shape.support(), e[4]);
        var high = vessel.origin().offset(e[1], e[3] - 1, e[5]);
        plant.keep(low.relative(way, length), high.relative(way, length));
        return vessel;
    }

    /** A lying drum with its head to {@code head} on saddles {@code support} m high: its inlet, gas outlet and oil outlet, and its boot's drain where the size has a boot. */
    public Vessel drum(String tag, Heading head, int support, int x, int z) {
        var built = sized.shape(tag);
        boolean boot = built.boot();
        double d = built.diameter(), length = built.tangentLength();
        return place(tag, EquipmentShape.drum(d, length, EquipmentShape.Orientation.HORIZONTAL, head, support,
                EquipmentShape.defaultConnections(d, length, EquipmentShape.Orientation.HORIZONTAL, support, boot), boot), x, 0, z);
    }

    /** A standing drum on a skirt {@code support} m high: its inlet high on its left as {@code head} looks, its gas outlet on top, its oil outlet at its foot to {@code head}. */
    public Vessel standing(String tag, Heading head, int support, int x, int z) {
        var built = sized.shape(tag);
        double d = built.diameter(), length = built.tangentLength();
        return place(tag, EquipmentShape.drum(d, length, EquipmentShape.Orientation.VERTICAL, head, support,
                EquipmentShape.defaultConnections(d, length, EquipmentShape.Orientation.VERTICAL, support, false)), x, 0, z);
    }

    /** A pump at its duty with a motor on FE beyond its coupling, rated for it ({@link PlantBuilder#motor(Vessel)}). */
    public Vessel pump(String tag, Heading front, int x, int z) {
        var vessel = place(tag, sized.shape(tag).withFront(front), x, 0, z);
        motor(tag, plant.motor(vessel));
        return vessel;
    }

    /**
     * A plunger pump whose drive holds the flow {@code flow}, m³/s at suction ({@link #holds}), against {@code discharge}, Pa, with a motor on FE beyond its coupling: of the pump's own
     * speed, with the torque that pressure asks of it at any speed. A plunger's torque goes with its pressure, not its flow; its pressure is what stands behind it, which a valve on a
     * spillback holds.
     */
    public Vessel plunger(String tag, Heading front, double flow, double discharge, int x, int z) {
        var vessel = place(tag, sized.shape(tag).withFront(front), x, 0, z);
        var law = com.wormzjl.icheme.science.equipment.UnitDesign.plungerPump(vessel.shape());
        double shaft = law.maximumShaftPower() * discharge / law.reliefRise();
        motor(tag, plant.motor(vessel, com.wormzjl.icheme.science.machine.Motor.ratingFor(shaft) / 1000, 8, law.ratedSpeed()));
        holds(tag, flow);
        return vessel;
    }

    /** A compressor frame with a motor on FE of {@code kilowatts} beyond its coupling, of the frame's speed {@code speed}, rpm. */
    public Vessel compressor(String tag, Heading front, double kilowatts, double speed, int x, int z) {
        var vessel = place(tag, sized.shape(tag).withFront(front), x, 0, z);
        motor(tag, plant.motor(vessel, kilowatts, speed > 2000 ? 2 : speed > 1200 ? 4 : speed > 900 ? 6 : 8, speed));
        return vessel;
    }

    private void motor(String tag, Vessel motor) {
        motors.put(tag, motor);
        plant.plinth(motor);
        int[] e = body(motor.shape());
        plant.keep(motor.origin().offset(e[0] - 1, plant.base.getY() - motor.origin().getY(), e[4] - 1), motor.origin().offset(e[1] + 1, e[3] + 1, e[5] + 1));
    }

    /** A fired heater; its fuel line's bore is the sizes' ({@link HydroUnit.Fire}). */
    public Vessel heater(String tag, Heading front, int x, int z) {
        return place(tag, sized.shape(tag).withFront(front), x, 0, z);
    }

    /** An air cooler with its bundle {@code support} m up: a condenser over the drum its condensate runs down to. */
    public Vessel cooler(String tag, Heading front, int support, int x, int z) {
        var built = sized.shape(tag);
        return place(tag, EquipmentShape.designed(built.kind(), built.diameter(), built.tangentLength(), front, support, built.bank()), x, 0, z);
    }

    /** An air cooler. */
    public Vessel cooler(String tag, Heading front, int x, int z) {
        return place(tag, sized.shape(tag).withFront(front), x, 0, z);
    }

    /** The unit's make-up compression; null where it has none. */
    public @Nullable MakeupTrain train;
    /** Each stage's runs: into and out of its frame, into and out of its cooler. */
    private final List<Lead[]> staged = new ArrayList<>();
    /** The valve that holds the train's discharge, and the check valve behind it. */
    static final String SPILLBACK = "MAKE-UP SPILLBACK", MAKEUP_CHECK = "MAKE-UP CHECK";
    /** The blocks between two stages of a make-up train, and what it takes of the ground west of its unit: from the low edge to the first frame, and in all. */
    private static final int STAGES_APART = 24, STAGE_INSET = 14;

    /** The blocks a train takes of the ground from west to east. */
    static int width(MakeupTrain train) {
        return STAGE_INSET + STAGES_APART * train.frames().size() - 4;
    }

    /** Where the unit's make-up comes in, from the base: at the train's west end, {@code z} south, its box's low edge at {@code low}. */
    static BlockPos trainEnd(int low, int z) {
        return new BlockPos(low + 6, 0, z);
    }

    /**
     * The frames and the coolers of {@code train}, beside a rack where the plan has them; in the row west to east from the box's low edge at {@code low}, the coolers north of their frames. Each frame's drive holds the sheet's make-up with {@link #SPARE} at
     * its suction ({@link MakeupTrain#drive}), so a unit draws no more than that from the header.
     */
    void train(MakeupTrain train, Map<String, FlowStream> streams, int low) {
        this.train = train;
        for (int k = 0; k < train.frames().size(); k++) {
            String frame = train.frames().get(k), cooler = train.coolers().get(k);
            int x = low + STAGE_INSET + STAGES_APART * k;
            var drive = MakeupTrain.drive(k, streams, sized.shape(frame));
            if (racked()) {
                byPlan(frame, (front, px, pz) -> compressor(frame, front, drive.kilowatts(), drive.base(), px, pz));
                byPlan(cooler, (front, px, pz) -> cooler(cooler, front, px, pz));
            } else {
                compressor(frame, Heading.NORTH, drive.kilowatts(), drive.base(), x, 22);
                cooler(cooler, Heading.NORTH, x - 2, -16);
            }
            holds(frame, drive.volume());
        }
    }

    /** The train's runs out of its nozzles, before the first line is laid. */
    void trainLeads() {
        for (int k = 0; k < Objects.requireNonNull(train).frames().size(); k++) {
            String frame = train.frames().get(k), cooler = train.coolers().get(k);
            staged.add(new Lead[]{lead(frame, Role.SUCTION), lead(frame, Role.DISCHARGE), lead(cooler, Role.PROCESS_INLET), lead(cooler, Role.PROCESS_OUTLET, front(cooler).getOpposite())});
        }
    }

    /**
     * The train's lines from the header's branch {@code header} through its stages onto the line {@code loop}, a compressor's discharge. Behind the last cooler: the spillback, which holds the discharge and
     * gives the rest back to the first frame; the check valve, so the loop never flows back into the header; the make-up valve, its own set {@code set}, kg/s.
     */
    void trainLines(Lead header, String loop, double set) {
        var from = header;
        int n = Objects.requireNonNull(train).frames().size();
        for (int k = 0; k < n; k++) {
            var stage = staged.get(k);
            line(MakeupTrain.into(k), from, stage[0], sized.bore(MakeupTrain.into(k)), GASES);
            line(MakeupTrain.outOf(k), stage[1], stage[2], sized.bore(MakeupTrain.outOf(k)), GASES);
            from = stage[3];
        }
        String last = train.last(), first = MakeupTrain.into(0);
        tee(last, from, loop, true, sized.bore(last), GASES);
        // It gives back at the header's pressure: the bore the first frame's suction has.
        spillback(SPILLBACK, last, first, sized.bore(first), train.discharge(), GASES);
        var path = lines.get(last);
        int tee = path.size() - 1;
        while (tee > 0 && !tees.contains(path.get(tee))) tee--;
        check(MAKEUP_CHECK, last, tee + 1);
        valve(HydroUnit.MAKEUP, last, false, Duty.FLOW, set);
        gauge(first, train.frames().getFirst() + " flow");
    }

    /** The train in a report: the header at its suction, its discharge, each frame, what goes back. */
    String trainStatus() {
        var out = new StringBuilder();
        var header = reading(MakeupTrain.into(0));
        var discharge = reading(MakeupTrain.outOf(Objects.requireNonNull(train).frames().size() - 1));
        out.append(String.format(java.util.Locale.ROOT, "; make-up from %.2f to %.2f bar, spill %.4f kg/s", header == null ? 0 : header.pressure() / 1e5, discharge == null ? 0 : discharge.pressure() / 1e5, through(SPILLBACK)));
        for (var frame : train.frames()) out.append(String.format(java.util.Locale.ROOT, "; %s %.4f m3/s %s", frame, driven(frame), duty(frame)));
        return out.toString();
    }

    /** An adsorber set, its feed and product headers' ends to {@code front}, its off gas behind. */
    public Vessel purifier(String tag, Heading front, int x, int z) {
        return place(tag, sized.shape(tag).withFront(front), x, 0, z);
    }

    /**
     * A trickle bed as {@code sheet} has it, its quench valves shut; its catalyst goes in later. They have a loop each ({@link #quenches}), which moves a valve from where it stands and leaves it there
     * while its thermowell reads nothing. Built open to the sheet's quench, U-400's passed all the gas its compressor gave: none came to the bed's top, and no thermowell ever read.
     */
    public Vessel reactor(String tag, ReactorDesign sheet, Heading front, int x, int z) {
        var design = new ReactorDesign(sheet.diameterMetres(), sheet.zones(), sheet.distributors(), sheet.thermowells(),
                new ReactorDesign.Sets(sheet.sets().outletPascal(), new double[sheet.sets().quenchKilogramsPerSecond().length]));
        return place(tag, ReactorLayout.shape(design, front, ReactorLayout.leastSupport(design), 0), design, x, 0, z);
    }

    /**
     * The unit's amine absorber {@code absorber} of design {@code input}, its nozzles to {@code front}. It is a column of its own with nothing but its four valves ({@link #valved}): it is
     * started with the plant's settings, takes the gas its line gives and asks the solvent of its design, gas or not.
     */
    public Vessel absorber(LoopAbsorber absorber, V3ColumnInput input, Heading front, int x, int z) {
        this.absorber = absorber;
        return place(absorber.tag(), absorber.shape(input, front), x, 0, z);
    }

    /** The power of the motors, the heaters' burners and the coolers' fans: each a source beside its terminal box, or nearby on a cable. */
    public void powered(String... tags) {
        for (var motor : motors.values()) tools.cabled(motor);
        for (var tag : tags) tools.power(unit(tag));
    }

    public Vessel unit(String tag) {
        var vessel = units.get(tag);
        if (vessel == null) throw new IllegalArgumentException("No " + tag + ": " + units.keySet());
        return vessel;
    }

    // ---- the leads -------------------------------------------------------------------------------------------------------

    /**
     * The run out of {@code tag}'s nozzle {@code role}: {@link #RUN} pipes straight, then, where {@code turns} name a way, that
     * way until it is clear of the unit's box.
     */
    public Lead lead(String tag, Role role, Direction... turns) {
        return lead(unit(tag), role, turns);
    }

    Lead lead(Vessel vessel, Role role, Direction... turns) {
        var out = CrudeUnitPlant.out(vessel, role, 0);
        var at = CrudeUnitPlant.front(vessel, role, 0);
        var meets = at.relative(out.getOpposite());
        var cells = new ArrayList<BlockPos>();
        for (int k = 0; k < RUN; k++) cells.add(at.relative(out, k));
        for (var turn : turns) {
            var last = cells.getLast();
            do cells.add(last = last.relative(turn)); while (plant.kept.contains(last));
        }
        return hold(new Lead(meets, cells), vessel.shape().kind() + " " + role);
    }

    /** The run out of the absorber's nozzle {@code role}, its assembly's valve on the second pipe, straight until it is clear of the column's box. */
    Lead valved(Role role) {
        var vessel = unit(Objects.requireNonNull(absorber).tag());
        var out = CrudeUnitPlant.out(vessel, role, 0);
        var lead = lead(vessel, role, out);
        var at = lead.cells().get(1);
        assembly.put(at, role == Role.FEED || role == Role.REFLUX ? out.getOpposite() : out);
        tees.add(at);
        return lead;
    }

    /** The {@link #edge} of the stream {@code stream} between units, {@code pipes} long; where the unit is {@link #joined} no block stands there: the lines between the units begin at it. */
    Lead openEdge(String stream, BlockState end, BlockPos offset, Direction way, int pipes) {
        if (!joined) return edge(stream, end, offset.getX(), offset.getY(), offset.getZ(), way, pipes);
        var at = plant.base.offset(offset);
        joins.put(stream, new End(at, way.getOpposite()));
        var cells = IntStream.rangeClosed(0, pipes).mapToObj(k -> at.relative(way, k)).toList();
        hold(new Lead(at, cells), stream);
        plant.kept.addAll(doors(stream));
        // The line between the units comes straight up to it.
        if (plant.inside(at.relative(way.getOpposite()))) plant.reserved.add(at.relative(way.getOpposite()));
        return new Lead(at, cells.subList(1, cells.size()));
    }

    /** The run off the boundary block {@code end} (a generator or a void) at the offset ({@code x}, {@code y}, {@code z}), {@code way} into the unit, {@code pipes} long. */
    public Lead edge(String stream, BlockState end, int x, int y, int z, Direction way, int pipes) {
        var at = plant.base.offset(x, y, z);
        if (!plant.level.getBlockState(at).isAir()) throw new IllegalStateException("No room for " + stream + "'s end at " + at.toShortString());
        plant.level.setBlock(at, end, Block.UPDATE_ALL);
        plant.devices.add(at);
        ends.put(stream, at);
        var cells = new ArrayList<BlockPos>();
        for (int k = 1; k <= pipes; k++) cells.add(at.relative(way, k));
        return hold(new Lead(at, cells), stream);
    }

    private Lead hold(Lead lead, String what) {
        for (var at : lead.cells()) {
            if (!plant.inside(at) || !plant.level.getBlockState(at).isAir() || held.contains(at)) throw new IllegalStateException("The run out of " + what + " is blocked at " + at.subtract(plant.base).toShortString() + " from the base");
            held.add(at);
            plant.reserved.add(at);
        }
        return lead;
    }

    /** The feed line a column's rig left open ({@link CrudeUnitPlant.Rig#feedLine}), as an end to lay to. */
    Lead open(BlockPos last, Direction out) {
        plant.reserved.remove(last.relative(out));
        plant.reserved.remove(last);
        return hold(new Lead(last.relative(out.getOpposite()), List.of(last, last.relative(out))), "the open feed line");
    }

    static BlockState generator() {
        return ModBlocks.FLUID_GENERATOR.get().defaultBlockState();
    }

    static BlockState sink() {
        return ModBlocks.FLUID_VOID.get().defaultBlockState();
    }

    // ---- the lines -------------------------------------------------------------------------------------------------------

    /** The line {@code name} from {@code from} to {@code to} at bore {@code bore}, m. */
    public void line(String name, Lead from, Lead to, double bore) {
        // The runs stay reserved from their own line too: it leaves the one's end and comes to the other's.
        lay(name, between(name, from.cells().getLast(), to.cells().getLast(), Set.of(from.meets(), to.meets()), from, to), from.meets(), to.meets(), bore);
    }

    /**
     * The same, by the unit's rack, on the tier its plan gives it, where the two ends lie farther than {@link UnitPlan#DIRECT} apart along it; beside the rack, and in a unit that has none, as {@link #line(String, Lead,
     * Lead, double)}.
     */
    void line(String name, Lead from, Lead to, double bore, int kind) {
        if (rides(from.cells().getLast(), to.cells().getLast())) racked(name, from, to, bore);
        else line(name, from, to, bore);
    }

    private boolean rides(BlockPos a, BlockPos b) {
        return rack != null && Math.abs(rack.station(a) - rack.station(b)) > UnitPlan.DIRECT;
    }

    /** The unit's own pipe rack, which stands before any line is laid; null in a unit that has none. */
    @Nullable PipeRack rack;

    /** The line {@code name} from {@code from} to {@code to} at bore {@code bore}, m, by the unit's rack, on the tier its plan gives it. */
    void racked(String name, Lead from, Lead to, double bore) {
        var by = Objects.requireNonNull(rack, "a unit without a rack");
        PlantBuilder.Way way;
        try {
            way = plant.ride(from.cells().getLast(), to.cells().getLast(), Set.of(from.meets(), to.meets()), bore, List.of(by), List.of(name));
        } catch (IllegalStateException none) {
            throw new IllegalStateException(name + " by the rack: " + none.getMessage(), none);
        }
        var cells = new ArrayList<>(from.cells().subList(0, from.cells().size() - 1));
        var options = new ArrayList<>(Collections.nCopies(cells.size(), -1));
        cells.addAll(way.cells());
        options.addAll(way.options());
        var back = new ArrayList<>(to.cells().subList(0, to.cells().size() - 1));
        Collections.reverse(back);
        cells.addAll(back);
        options.addAll(Collections.nCopies(back.size(), -1));
        if (new HashSet<>(cells).size() != cells.size()) throw new IllegalStateException(name + " crosses its own run");
        lay(name, new PlantBuilder.Way(cells, options), from.meets(), to.meets(), bore);
    }

    /** {@code from}'s cells, the route from its last to {@code to}'s last, and {@code to}'s cells back. */
    private List<BlockPos> between(String name, BlockPos a, BlockPos b, Set<BlockPos> joins, Lead from, Lead to) {
        List<BlockPos> route;
        try {
            route = plant.path(a, b, joins, true);
        } catch (IllegalStateException none) {
            throw new IllegalStateException(name + ": no route from " + a.subtract(plant.base).toShortString() + " to " + b.subtract(plant.base).toShortString() + " from the base");
        }
        var cells = new ArrayList<>(from.cells().subList(0, from.cells().size() - 1));
        cells.addAll(route);
        var back = new ArrayList<>(to.cells().subList(0, to.cells().size() - 1));
        Collections.reverse(back);
        cells.addAll(back);
        if (new HashSet<>(cells).size() != cells.size()) throw new IllegalStateException(name + " crosses its own run");
        return cells;
    }

    private void lay(String name, List<BlockPos> cells, BlockPos before, BlockPos after, double bore) {
        lay(name, PlantBuilder.Way.of(cells), before, after, bore);
    }

    private void lay(String name, PlantBuilder.Way way, BlockPos before, BlockPos after, double bore) {
        var cells = way.cells();
        for (var at : cells) if (tools.largest(at) < bore) throw new IllegalStateException(name + " at " + bore + " m is over its nozzle's " + tools.largest(at));
        plant.lay(name, way, before, after, bore);
        lines.put(name, cells);
        bores.put(name, bore);
        int bends = 0;
        for (int i = 1; i < cells.size() - 1; i++) if (!PlantBuilder.straight(cells, i)) bends++;
        IChemE.LOGGER.info("hydro_unit_rig line=\"{}\" bore={} pipes={} bends={} from {} to {}", name, bore, cells.size(), bends, cells.getFirst().subtract(plant.base).toShortString(), cells.getLast().subtract(plant.base).toShortString());
    }

    /**
     * The line {@code name}, whose stream comes from {@code from} onto the line {@code host}, a tee: on the straight pipe nearest the host's start
     * ({@code first}) or its end that a route reaches, clear of its bends, its valves and its nozzles' runs. The order of a line's
     * tees is the order its stream meets them in.
     */
    public void tee(String name, Lead from, String host, boolean first, double bore) {
        onto(name, from, host, first, bore);
    }

    /** The line {@code name}, whose stream leaves the line {@code host} at a tee as {@link #tee} finds one, and goes to {@code to}. */
    public void branch(String name, String host, Lead to, boolean first, double bore) {
        onto(name, to, host, first, bore);
        lines.put(name, lines.get(name).reversed());
    }

    /** The same by the unit's rack, where the way is long enough. */
    void branch(String name, String host, Lead to, boolean first, double bore, int kind) {
        onto(name, to, host, first, bore, Integer.MAX_VALUE, kind);
        lines.put(name, lines.get(name).reversed());
    }

    /**
     * {@link #branch} to a pump's suction {@code to}, off the line {@code host} that leaves a drum: no pipe of it over the host's first, the drum's outlet. Over that the line
     * would keep its gas, and no pump primes itself on it ({@link #trapped}).
     */
    public void suction(String name, String host, Lead to, boolean first, double bore) {
        onto(name, to, host, first, bore, lines.get(host).getFirst().getY(), null);
        lines.put(name, lines.get(name).reversed());
    }

    /** Lays the line {@code name} from its far end {@code from} to a tee on {@code host}. */
    private void onto(String name, Lead from, String host, boolean first, double bore) {
        onto(name, from, host, first, bore, Integer.MAX_VALUE, null);
    }

    /** {@link #tee(String, Lead, String, boolean, double)} by the unit's rack, where the way is long enough ({@link #line(String, Lead, Lead, double, int)}). */
    void tee(String name, Lead from, String host, boolean first, double bore, int kind) {
        onto(name, from, host, first, bore, Integer.MAX_VALUE, kind);
    }

    /** The same, no pipe of the route over the height {@code top}; {@code kind}: what a line carries that takes the rack on a long way, null: it takes none. */
    private void onto(String name, Lead from, String host, boolean first, double bore, int top, @Nullable Integer kind) {
        var path = lines.get(host);
        var tried = new ArrayList<String>();
        for (int k = RUN; k < path.size() - RUN; k++) {
            int i = first ? k : path.size() - 1 - k;
            if (!clear(path, i)) continue;
            var at = path.get(i);
            var along = PlantBuilder.toward(at, path.get(i + 1)).getAxis();
            for (var side : Direction.values()) {
                var t = at.relative(side);
                if (side.getAxis() == along || t.getY() > top || !plant.free(t, PlantBuilder.around(at))) continue;
                PlantBuilder.Way route;
                try {
                    var start = from.cells().getLast();
                    // A line whose pieces stand near each other goes beside the rack, wherever its tee lies.
                    route = kind != null && rides(start, t) && rack.carries(name) ? plant.ride(start, t, Set.of(from.meets(), at), bore, List.of(rack), List.of(name))
                            : PlantBuilder.Way.of(plant.path(start, t, Set.of(from.meets(), at), true, top));
                } catch (IllegalStateException none) {
                    tried.add(none.getMessage());
                    continue;
                }
                var cells = new ArrayList<>(from.cells().subList(0, from.cells().size() - 1));
                var options = new ArrayList<>(Collections.nCopies(cells.size(), -1));
                cells.addAll(route.cells());
                options.addAll(route.options());
                if (new HashSet<>(cells).size() != cells.size()) {
                    tried.add("a way back through its own first pipes");
                    continue;
                }
                lay(name, new PlantBuilder.Way(cells, options), from.meets(), at, bore);
                tees.add(at);
                joints.put(name, at);
                return;
            }
        }
        throw new IllegalStateException("No tee for " + name + " on " + host + ", " + path.size() + " pipes from " + path.getFirst().toShortString() + " to " + path.getLast().toShortString() + ": " + (tried.isEmpty() ? "no clear pipe with a free side" : String.join("; ", tried)));
    }

    private final Set<BlockPos> tees = new HashSet<>();

    /** Whether pipe {@code i} of {@code path} is straight, no nozzle's run, and it and its neighbours carry no valve and no tee and lie on no rack. */
    private boolean clear(List<BlockPos> path, int i) {
        if (i < 1 || i > path.size() - 2 || !PlantBuilder.straight(path, i)) return false;
        for (int k = i - 1; k <= i + 1; k++) {
            var at = path.get(k);
            if (tees.contains(at) || plant.racked.contains(at) || valves.values().stream().anyMatch(v -> v.at().equals(at))) return false;
        }
        return true;
    }

    /**
     * A bypass round one side of exchanger {@code tag}: a line {@code name} of bore {@code bore} from its inlet's line onto its
     * outlet's, with a metered valve on it, its own set {@code set}, kg/s. The two lines stand already.
     */
    public void bypass(String name, String inlet, String outlet, double bore, double set) {
        valve(name, name, link(name, inlet, outlet, bore), Duty.FLOW, set);
    }

    /**
     * An exchanger's bypass that stands open, {@code name} from {@code inlet} to {@code outlet} as {@link #bypass}, with the metered valve {@code valve} in the
     * exchanger's own leg behind the tee: shut, all goes round; open, the two legs' drops share the stream. For an exchanger that needs little of its stream:
     * a valve in the bypass can send no more round than an open line takes beside the exchanger. The valve stands {@code back} pipes or more from the exchanger; {@code set}, kg/s, is its own set.
     */
    public void throttled(String valve, String name, String inlet, String outlet, double bore, int back, double set) {
        var path = lines.get(inlet);
        int i = path.size() - 1 - back;
        while (i > RUN && (!clear(path, i) || !open(path, i))) i--;
        valve(valve, inlet, path.get(i), Duty.FLOW, set);
        link(name, inlet, outlet, bore, i - 2);
    }

    /** A line {@code name} of bore {@code bore} from the line {@code inlet}, near its end, onto the line {@code outlet}, near its start; both stand already. Its second pipe, straight and free for a valve. */
    public BlockPos link(String name, String inlet, String outlet, double bore) {
        return link(name, inlet, outlet, bore, Integer.MAX_VALUE, LIQUIDS, false);
    }

    /**
     * A pump's spillback: a line {@code name} of bore {@code bore} from the line {@code discharge}, near the pump, onto the line {@code drum}, near its start, with a valve that
     * holds {@code pressure}, Pa, ahead of it. What the pump gives and the discharge's own valve does not take goes back.
     */
    public void spillback(String name, String discharge, String drum, double bore, double pressure) {
        spillback(name, discharge, drum, bore, pressure, LIQUIDS);
    }

    /** The same, a long one by the rack: a compressor's spillback is a gas. */
    void spillback(String name, String discharge, String drum, double bore, double pressure, int kind) {
        valve(name, name, link(name, discharge, drum, bore, 3 * RUN, kind, true), Duty.PRESSURE, pressure);
    }

    /** The mass flow through valve {@code name}, kg/s, as its page shows it. */
    public double through(String name) {
        return Math.abs(plant.world.view(tools.id(valves.get(name).at())).massFlow());
    }

    /** What pump {@code tag} adds, Pa; NaN while it stands. */
    public double rise(String tag) {
        Double rise = plant.world.view(tools.fluidId(unit(tag))).devicePressureChange();
        return rise == null ? Double.NaN : rise;
    }

    /** The same, its tee no later than the pipe {@code last} of the inlet's line, or the first after it that has room. */
    public BlockPos link(String name, String inlet, String outlet, double bore, int last) {
        return link(name, inlet, outlet, bore, last, LIQUIDS, false);
    }

    /** The same, a long one by the rack; its tee no later than the pipe {@code last} of the inlet's line, or the first after it that has room. {@code probed}: a
     * pressure probe goes on top of its valve and looks along the line ({@link #sighted}). */
    private BlockPos link(String name, String inlet, String outlet, double bore, int last, int kind, boolean probed) {
        var from = lines.get(inlet);
        int end = from.size() - 1 - RUN, near = Math.min(last, end);
        var why = new ArrayList<String>();
        for (int tried = 0; tried <= end - RUN; tried++) {
            int i = tried <= near - RUN ? near - tried : RUN + tried;
            if (!clear(from, i)) continue;
            var at = from.get(i);
            var along = PlantBuilder.toward(at, from.get(i + 1)).getAxis();
            for (var side : Direction.values()) {
                if (side.getAxis() == along || probed && side.getAxis() == Direction.Axis.Y) continue;
                var cells = new ArrayList<BlockPos>();
                boolean free = true;
                for (int k = 1; k <= 3 && free; k++) {
                    var cell = at.relative(side, k);
                    free = plant.free(cell, PlantBuilder.around(at.relative(side, k - 1), at.relative(side, k + 1))) && !plant.kept.contains(cell);
                    cells.add(cell);
                }
                if (!free || !open(cells, 1) || probed && !sighted(cells, 1)) continue;
                // The line itself may not rise beside its valve.
                var sight = probed ? List.of(cells.getFirst().above(), cells.getLast().above()).stream().filter(plant.kept::add).toList() : List.<BlockPos>of();
                try {
                    tee(name, new Lead(at, cells), outlet, true, bore, kind);
                } catch (IllegalStateException none) {
                    sight.forEach(plant.kept::remove);
                    why.add(none.getMessage());
                    continue;
                }
                tees.add(at);
                joints.put(UnitPage.off(name), at);
                return at.relative(side, 2);
            }
        }
        throw new IllegalStateException("No line " + name + " from " + inlet + ", " + from.stream().map(BlockPos::toShortString).toList() + ", to " + outlet + ": " + (why.isEmpty() ? "no clear pipe with a free side" : String.join("; ", why)));
    }

    // ---- the valves and their controls ----------------------------------------------------------------------------------

    /** Valve {@code name} on the line {@code line}, its outlet along the stream, on the clear pipe nearest the line's start ({@code first}) or its end, its nozzle's straight run left out. */
    public void valve(String name, String line, boolean first, Duty duty, double set) {
        var path = lines.get(line);
        for (int k = 1; k < path.size() - 1; k++) {
            int i = first ? k : path.size() - 1 - k;
            if (!clear(path, i) || !open(path, i) || duty == Duty.PRESSURE && !sighted(path, i)) continue;
            valve(name, line, path.get(i), duty, set);
            return;
        }
        throw new IllegalStateException("No straight pipe for " + name + " on " + line);
    }

    /** Refuses a rig whose valve {@code name} on the line {@code line} has a tee behind it: a header's back pressure valve stands after everything that lives off the header. */
    void lastOn(String name, String line) {
        var path = lines.get(line);
        for (int i = path.indexOf(valves.get(name).at()) + 1; i < path.size(); i++) if (tees.contains(path.get(i))) throw new IllegalStateException(name + " has a tee of " + line + " behind it, at pipe " + i + " of " + path.size());
    }

    /** The check valves by their names: where each stands, and the way it lets the stream through. */
    private final Map<String, End> checks = new LinkedHashMap<>();

    /** The line {@code name} of the wash pump {@code pump} from its discharge {@code from} onto the effluent's line {@code host} ({@link #tee}), a check valve behind the pump: the loop's gas never comes back through it. */
    void washed(String name, String pump, Lead from, String host, boolean first) {
        tee(name, from, host, first, sized.bore(name));
        check(pump + " CHECK", name);
    }

    /** Check valve {@code name} on the line {@code line}, on the clear pipe nearest the line's start: the stream goes along the line and never back. */
    void check(String name, String line) {
        check(name, line, 1);
    }

    /** The same, on the clear pipe nearest its pipe {@code from} on the way it goes. */
    private void check(String name, String line, int from) {
        var path = lines.get(line);
        for (int i = Math.max(1, from); i < path.size() - 1; i++) {
            if (!clear(path, i) || !open(path, i)) continue;
            checks.put(name, new End(path.get(i), PlantBuilder.toward(path.get(i), path.get(i + 1))));
            return;
        }
        throw new IllegalStateException("No straight pipe for " + name + " on " + line);
    }

    /** Whether a valve on pipe {@code i} of {@code path} can be reached: the cells beside it are free, where its probe and its data socket stand. */
    private boolean open(List<BlockPos> path, int i) {
        var at = path.get(i);
        for (var side : Direction.values()) {
            var beside = at.relative(side);
            if (beside.equals(path.get(i - 1)) || beside.equals(path.get(i + 1)) || side == Direction.DOWN && beside.getY() < plant.base.getY()) continue;
            if (!plant.level.getBlockState(beside).isAir() || plant.kept.contains(beside)) return false;
        }
        return true;
    }

    /** Whether a pressure probe on top of a valve on pipe {@code i} of {@code path} can be reached: it looks along the line, so that lies level there and nothing stands on the pipes beside the valve. */
    private boolean sighted(List<BlockPos> path, int i) {
        for (var beside : List.of(path.get(i - 1), path.get(i + 1))) if (beside.getY() != path.get(i).getY() || !plant.level.getBlockState(beside.above()).isAir()) return false;
        return true;
    }

    /** The cells beside it stay clear of the lines laid after it: its data socket and its probe stand there. */
    private void valve(String name, String line, BlockPos at, Duty duty, double set) {
        var path = lines.get(line);
        int i = path.indexOf(at);
        valves.put(name, new Valve(at, PlantBuilder.toward(at, path.get(i + 1)), duty, set));
        for (var side : Direction.values()) {
            var beside = at.relative(side);
            if (!beside.equals(path.get(i - 1)) && !beside.equals(path.get(i + 1))) plant.kept.add(beside);
            else if (duty == Duty.PRESSURE) plant.kept.add(beside.above());
        }
    }

    /** Drum {@code drum}'s body level held at {@code percent} of its height by valve {@code valve} on its liquid's way out, shut below it. */
    public void level(String drum, String valve, double percent) {
        if (valves.get(valve).duty() != Duty.LEVEL) throw new IllegalArgumentException(valve + " is no level valve");
        levels.add(new Level(drum, valve, percent, false, false));
    }

    /** The water in drum {@code drum}'s boot held at {@code percent} of the boot's depth by valve {@code valve} on its drain, shut below it. */
    public void boot(String drum, String valve, double percent) {
        if (valves.get(valve).duty() != Duty.LEVEL) throw new IllegalArgumentException(valve + " is no level valve");
        levels.add(new Level(drum, valve, percent, true, false));
    }

    /** Drum {@code drum}'s body level held at {@code percent} of its height by valve {@code valve} on a supply that fills it. */
    public void fill(String drum, String valve, double percent) {
        if (valves.get(valve).duty() != Duty.LEVEL) throw new IllegalArgumentException(valve + " is no level valve");
        levels.add(new Level(drum, valve, percent, false, true));
    }

    /**
     * Drum {@code drum}'s body level held at {@code percent} of its height by what the plant's column takes: a controller box at the
     * offset ({@code x}, 0, {@code z}), cabled to the drum and the column. The column's own set feed is the most it takes.
     */
    public void feedLevel(String drum, double percent, int x, int z) {
        feeds.add(new FeedLevel(drum, percent, box(x, z)));
    }

    private BlockPos box(int x, int z) {
        var at = plant.base.offset(x, 0, z);
        if (!plant.level.getBlockState(at).isAir() || plant.kept.contains(at) || plant.reserved.contains(at)) throw new IllegalStateException("No room for a controller box at " + x + ", " + z);
        for (var d : Direction.values()) plant.reserved.add(at.relative(d));
        plant.reserved.add(at);
        return at;
    }

    /** The most a quench valve passes, over its flow at rest: what is left of it is what a hot bed is cooled with. */
    static final double QUENCH_SPARE = 2;
    /** What its loop may add to the flow it passes ahead or take off it, a share of its set. */
    static final double QUENCH_TRIM = .5;

    /** What a kilogram of the oil and a mole of the loop's gas take up for a K, J, and what the quench gas comes at, K (estimated: a diesel to a residue, hydrogen with some light gas, behind its compressor). */
    private static final double OIL_HEAT = 2700, GAS_HEAT = 31, QUENCH_KELVIN = 333;

    /**
     * The quench valves of {@code reactor} hold the temperatures {@code kelvins} at the top of the beds under them, from the top. Each passes its set of {@code flows}, kg/s, where the bed above
     * comes out at its temperature of {@code outlets}, K, and more for each K over it: what the heat of {@code oil} and {@code gas} kg/s, the reactor's, asks of the cold gas, the sheet's stream {@code loop} behind the compressor {@code compressor}. A controller box at
     * the offset ({@code x}, 0, {@code z}).
     */
    public void quenches(String reactor, String compressor, FlowStream loop, double oil, double gas, List<Double> flows, List<Double> outlets, List<Double> kelvins, int x, int z) {
        quenches(reactor, compressor, loop, null, null, oil, gas, flows, outlets, kelvins, null, x, z);
    }

    /**
     * The same, each valve also cooling the bed under it from its temperature of {@code over}, K, at that bed's bottom (null: none). With {@code valve} the first of them is that metered valve, which lets cold
     * gas in ahead of the reactor's first bed, and the bed above it is the last of the reactor {@code feeder}.
     */
    void quenches(String reactor, String compressor, FlowStream loop, @Nullable String feeder, @Nullable String valve, double oil, double gas, List<Double> flows, List<Double> outlets, List<Double> kelvins, @Nullable List<Double> over, int x, int z) {
        if (flows.size() != kelvins.size() || flows.size() != outlets.size() || over != null && over.size() != flows.size()) throw new IllegalArgumentException(flows + ", " + outlets + ", " + kelvins + ", " + over);
        if (valve == null != (feeder == null) || valve != null && valves.get(valve).duty() != Duty.FLOW) throw new IllegalArgumentException(valve + " behind " + feeder);
        double heat = GAS_HEAT * java.util.Arrays.stream(loop.amounts()).sum() / loop.mass();
        quenches.add(new Quench(reactor, compressor, density(loop), feeder, valve, IntStream.range(0, flows.size()).mapToObj(i -> new HydroControls.Quench(
                new HydroControls.Ahead(outlets.get(i), flows.get(i), (oil * OIL_HEAT + gas * heat) / (heat * (kelvins.get(i) - QUENCH_KELVIN)), QUENCH_TRIM * flows.get(i)), kelvins.get(i),
                QUENCH_SPARE * flows.get(i), over == null ? null : over.get(i))).toList(), box(x, z)));
    }

    /** What {@code stream} weighs at the sheet's temperature and pressure, kg/m³. */
    static double density(FlowStream stream) {
        return stream.mass() / model().flashTP(stream.temperature(), stream.pressure(), stream.amounts(), () -> {
        }).volume();
    }

    /** The program of {@code q}'s valves. */
    private ProgramDraft quench(Quench q) {
        long id = vessel(q.reactor());
        var outs = new ArrayList<ControlOutput>();
        var above = new ArrayList<UUID>();
        var under = new ArrayList<UUID>();
        if (q.valve() != null) {
            outs.add(ControlOutput.of(device(q.valve()), ControlOutput.Kind.VALVE_MASS_FLOW));
            above.add(lastWell(Objects.requireNonNull(q.feeder())));
            under.add(com.wormzjl.icheme.runtime.control.ControlFacts.builtInTag(id, "thermowell_1"));
        }
        var bottoms = wells(q.reactor(), true);
        for (int i = 1; i <= bottoms.size(); i++) outs.add(ControlOutput.of(id, ControlOutput.Kind.REACTOR_QUENCH, i));
        above.addAll(bottoms);
        under.addAll(wells(q.reactor(), false));
        // The bottom of the bed under each valve: the next one's bed above, and at last the reactor's own bottom.
        var own = new ArrayList<>(above.subList(1, above.size()));
        own.add(lastWell(q.reactor()));
        return HydroControls.quench(outs, above, under, own, q.valves(), new HydroControls.Loop(casing(q.compressor(), "flow_rate"), q.density()));
    }

    private UUID lastWell(String reactor) {
        long id = vessel(reactor);
        return com.wormzjl.icheme.runtime.control.ControlFacts.builtInTag(id, "thermowell_" + Objects.requireNonNull(plant.world.registrations().get(id)).spec().reactor().wellZones().length);
    }

    /** The thermowells at each quench of {@code reactor}, from the top: the first of the bed under it, or ({@code above}) the last of the bed over it. */
    private List<UUID> wells(String reactor, boolean above) {
        long id = vessel(reactor);
        var zones = Objects.requireNonNull(plant.world.registrations().get(id)).spec().reactor().wellZones();
        var out = new ArrayList<UUID>();
        for (int w = 1; w < zones.length; w++) if (zones[w] != zones[w - 1]) out.add(com.wormzjl.icheme.runtime.control.ControlFacts.builtInTag(id, "thermowell_" + (above ? w : w + 1)));
        return out;
    }

    /** The clear pipe of line {@code line} nearest its start ({@code first}) or its end, taken for the sensor {@code what}. */
    private BlockPos sensed(String line, boolean first, String what) {
        var path = lines.get(line);
        for (int k = 1; k < path.size() - 1; k++) {
            int i = first ? k : path.size() - 1 - k;
            if (!clear(path, i) || !open(path, i)) continue;
            tees.add(path.get(i));
            return path.get(i);
        }
        throw new IllegalStateException("No clear pipe for " + what + " on " + line);
    }

    /**
     * Metered valve {@code valve} worked by a cascade: a temperature probe on the line {@code line} near its start is held at {@code kelvin} by the
     * valve's flow, {@code least} to {@code most} kg/s; {@code warms} where more flow raises the temperature, a valve in the exchanger's own leg
     * ({@link #throttled}). A controller box at the offset ({@code x}, 0, {@code z}).
     */
    public void cascade(String valve, String line, double kelvin, double least, double most, boolean warms, int x, int z) {
        if (valves.get(valve).duty() != Duty.FLOW) throw new IllegalArgumentException(valve + " has no meter");
        cascades.add(new Cascade(valve, sensed(line, true, "a probe"), null, null, kelvin, least, most, warms, box(x, z)));
    }

    /** The same for a valve whose more flow cools, that follows the temperature on the line {@code hot}, by a probe near its start: {@link HydroControls.Ahead}. */
    public void cascade(String valve, String line, double kelvin, String hot, HydroControls.Ahead ahead, double least, double most, int x, int z) {
        if (valves.get(valve).duty() != Duty.FLOW) throw new IllegalArgumentException(valve + " has no meter");
        cascades.add(new Cascade(valve, sensed(line, true, "a probe"), sensed(hot, true, "a probe"), ahead, kelvin, least, most, false, box(x, z)));
    }

    /**
     * Oil pump {@code pump} runs while the hydrogen on the line {@code line} stands, over {@code high} kg/s and not under {@code low}, the drum
     * {@code drum} behind it has room and no thermowell of {@code reactor} is near the bed's limit: {@link HydroControls#permissive}, on from the build. A flowmeter
     * near the line's start; the reactor's data socket; a controller box at the offset ({@code x}, 0, {@code z}). The flow it holds is its page's own ({@link #holds}).
     */
    public void permissive(String pump, String line, double high, double low, String drum, String reactor, int x, int z) {
        permits.add(new Permit(pump, sensed(line, true, "a flowmeter"), high, low, drum, reactor, null, false, 0, 0, null, box(x, z)));
    }

    /** The same, its flow holding the level of the drum {@code ahead} at {@code percent} of its height, at most {@code most} m³/s. */
    public void permissive(String pump, String line, double high, double low, String drum, String reactor, String ahead, double percent, double most, int x, int z) {
        permits.add(new Permit(pump, sensed(line, true, "a flowmeter"), high, low, drum, reactor, ahead, false, percent, most, null, box(x, z)));
    }

    /**
     * What a pump takes of the unit's column's bottoms: {@code share} of what their line {@code line} passes, by a flowmeter near its start, and never over {@code most}, kg/s, through
     * the flow valve {@code valve} behind the pump; it runs once the column makes {@code high}, kg/s, by its own reading, and stands under {@code low}.
     */
    record Bottoms(String line, String valve, double share, double most, double high, double low) {
    }

    /** The permissive of a pump that takes the column's bottoms at a set flow, what they leave going another way: {@link HydroControls.Takes}. */
    void permissive(String pump, String line, double high, double low, String drum, String reactor, Bottoms takes, int x, int z) {
        permits.add(new Permit(pump, sensed(line, true, "a flowmeter"), high, low, drum, reactor, null, false, 0, 0, takes, box(x, z)));
        if (valves.get(takes.valve()).duty() != Duty.FLOW) throw new IllegalArgumentException(takes.valve() + " has no meter");
        gauges.put(takes.line(), sensed(takes.line(), true, "a flowmeter"));
    }

    /** Pump {@code pump} runs while the drum {@code drum} ahead of it holds liquid, its flow, at most {@code most} m³/s, holding that drum's level at {@code percent}: {@link HydroControls#lowLevel}. */
    public void lowLevel(String pump, String drum, double percent, double most, int x, int z) {
        permits.add(new Permit(pump, null, 0, 0, null, null, drum, false, percent, most, null, box(x, z)));
    }

    /** Pump {@code pump} runs while the drum {@code drum} ahead of it holds liquid; what its drive holds is its own ({@link #holds}). A controller box at the offset ({@code x}, 0, {@code z}). */
    public void lowLevel(String pump, String drum, int x, int z) {
        permits.add(new Permit(pump, null, 0, 0, null, null, drum, false, 0, 0, null, box(x, z)));
    }

    /** {@link #lowLevel(String, String, double, double, int, int)} on the water in drum {@code drum}'s boot, {@code percent} of the boot's depth. */
    public void lowBoot(String pump, String drum, double percent, double most, int x, int z) {
        permits.add(new Permit(pump, null, 0, 0, null, null, drum, true, percent, most, null, box(x, z)));
    }

    /**
     * Plunger pump {@code pump} of a wash water runs while its suction line {@code line} stands under pressure, by a transmitter on that line near the pump: {@link HydroControls#lowSuction}. What its
     * drive holds is its own ({@link #plunger}); what it takes is read on the same line. A controller box at the offset ({@code x}, 0, {@code z}).
     */
    public void lowSuction(String pump, String line, int x, int z) {
        lowSuction(pump, line, null, 0, 0, x, z);
    }

    /** The same, its flow {@code share} kg for each kg through the oil pump {@code oil}, at most {@code most} kg/s: without oil the water only fills the lines. */
    public void lowSuction(String pump, String line, @Nullable String oil, double share, double most, int x, int z) {
        washes.add(new Wash(pump, line, sensed(line, false, "a pressure transmitter"), oil, share, most, box(x, z)));
        gauge(line);
    }

    /** The oil on the water of the lying drum {@code drum} leaves through the shutoff valve {@code valve} on its oil outlet, by its two levels: {@link HydroControls#skim}. */
    public void skim(String drum, String valve, int x, int z) {
        if (valves.get(valve).duty() != Duty.SHUTOFF) throw new IllegalArgumentException(valve + " is no shutoff valve");
        skims.add(new Skim(drum, valve, box(x, z)));
    }

    /** The solution on the line {@code line}, read near its end, held at {@code share} of {@code compound} by mass by the water through metered valve {@code valve}, at most {@code most} kg/s: {@link HydroControls#dilute}. */
    public void strength(String valve, String line, String compound, double share, double most, int x, int z) {
        if (valves.get(valve).duty() != Duty.FLOW) throw new IllegalArgumentException(valve + " has no meter");
        strengths.add(new Strength(valve, sensed(line, false, "a composition sensor"), compound, share, most, box(x, z)));
    }

    /** Fuel to the heater {@code heater} through {@code shutoff} while its coil's oil, read near the end of the line {@code line}, passes over {@code high} kg/s, none under {@code low}: {@link HydroControls#fuel}. */
    public void fuel(String heater, String shutoff, String line, double high, double low, int x, int z) {
        if (valves.get(shutoff).duty() != Duty.SHUTOFF) throw new IllegalArgumentException(shutoff + " is no shutoff valve");
        fuels.add(new Fuel(heater, shutoff, sensed(line, false, "a flowmeter"), high, low, box(x, z)));
    }

    /** The shutoff valves {@code shutoffs} shut while the drum {@code drum} holds no oil, so that its gas does not follow it: {@link HydroControls#lowLow}. {@code what}: what they let through, in capitals. */
    public void lowLow(String drum, List<String> shutoffs, String what, int x, int z) {
        for (var valve : shutoffs) if (valves.get(valve).duty() != Duty.SHUTOFF) throw new IllegalArgumentException(valve + " is no shutoff valve");
        lowLows.add(new LowLow(drum, List.copyOf(shutoffs), what, box(x, z)));
    }

    /** Metered valve {@code valve} passes {@code share} kg for each kg that goes through {@code oils}, metered valves by their meters and pumps by their casings' own flow, at most {@code most} kg/s: {@link HydroControls#ratio}. */
    public void ratio(String valve, List<String> oils, double share, double most, int x, int z) {
        ratios.add(new Ratio(valve, List.copyOf(oils), share, most, box(x, z)));
    }

    /** A flowmeter on the line {@code line} near its end, for a line no valve of the unit meters; its reading has the line's name. */
    public void gauge(String line) {
        gauge(line, line);
    }

    /** The same, the reading called {@code reading}. */
    private void gauge(String line, String reading) {
        gauges.put(reading, sensed(line, false, "a flowmeter"));
    }

    private final Map<String, BlockPos> gauges = new LinkedHashMap<>();

    /** The absorber's treated gas, read for its hydrogen sulfide on the line {@code line} near its start: the alarm of the station's board ({@link HydroControls#board}). */
    public void treated(String line) {
        sampled = sensed(line, true, "a composition sensor");
    }

    /** What leaves a loop over its valve's pressure, to the fuel gas main; nothing at rest. */
    static final String RELIEF = "LOOP RELIEF";
    /** The same of a second loop, behind its own safety valve. */
    static final String RELIEF_2 = "SECOND LOOP RELIEF";
    private static final List<String> RELIEFS = List.of(RELIEF, RELIEF_2);

    /**
     * The loop's gas behind its absorber: the line {@code recycle} from {@code treated} to the compressor's suction, and off its start {@link LoopAbsorber#PURGE} to {@code purge}, behind a flow valve set
     * to the sheet's, 1 % of the recycle. What the loop's hydrogen brings and no reaction takes leaves there: nitrogen, carbon monoxide, the light gas the beds make.
     */
    void treatedGas(String recycle, Lead treated, Lead suction, Lead purge, Map<String, FlowStream> streams) {
        line(recycle, treated, suction, sized.bore(recycle));
        branch(LoopAbsorber.PURGE, recycle, purge, true, sized.bore(LoopAbsorber.PURGE), GASES);
    }

    private String treatedReading() {
        return Objects.requireNonNull(absorber).tag() + " treated gas";
    }

    /** The programs of every box and the loop on the column's feed, all on. */
    private void programs() {
        for (var l : feeds) {
            var column = Objects.requireNonNull(socket(columns().getFirst().origin()));
            YardKit.loop(plant.world, panel(l.box()), new ControlSettings(l.drum() + " level", true, readings.get(l.drum() + " level"), column.host(), Sensor.Unit.HEIGHT_PERCENT, l.percent(), ControlSettings.Action.OUTLET));
        }
        for (var c : cascades) program(c.box(), c.ahead() != null ? HydroControls.cascade(readings.get(c.reading()), readings.get(c.hot()), device(c.valve()), c.kelvin(), c.ahead(), c.least(), c.most())
                : HydroControls.cascade(readings.get(c.reading()), readings.get(c.valve()), device(c.valve()), c.kelvin(), c.least(), c.most(), c.warms()), c.valve());
        for (var q : quenches)
            program(q.box(), quench(q), q.title());
        for (var k : permits) {
            long driver = plant.world.shafts().driverOf(tools.fluidId(unit(k.pump()))).id();
            var holds = !k.regulates() ? null : new HydroControls.Holds(readings.get(k.ahead()), k.percent(), k.most());
            program(k.box(), k.meter() == null ? HydroControls.lowLevel(k.pump(), driver, new HydroControls.Drum(k.holds(), readings.get(k.ahead())), holds) : HydroControls.permissive(k.pump(), driver,
                    new HydroControls.Hydrogen(readings.get(k.reading()), k.high(), k.low()), drum(k.drum()), bed(k), holds, takes(k)), k.title());
        }
        for (var w : washes) {
            long driver = plant.world.shafts().driverOf(tools.fluidId(unit(w.pump()))).id();
            program(w.box(), HydroControls.lowSuction(w.pump(), driver, readings.get(w.reading()),
                    w.oil() == null ? null : new HydroControls.Follows(List.of(casing(w.oil(), "flow_rate")), w.share(), w.most(), SourWaterUnit.WATER_DENSITY)), w.title());
        }
        for (var k : skims) program(k.box(), HydroControls.skim(readings.get(k.drum() + " level"), readings.get(k.drum() + " boot"), unit(k.drum()).shape().fluidGeometry().bootDepth(), device(k.valve())), k.title());
        for (var k : strengths) program(k.box(), HydroControls.dilute(readings.get(k.reading()), device(k.valve()), k.share(), k.most()), k.reading());
        for (var f : fuels) program(f.box(), HydroControls.fuel(readings.get(f.reading()), device(f.shutoff()), f.high(), f.low()), f.heater() + " fuel permissive");
        for (var l : lowLows) program(l.box(), HydroControls.lowLow(drum(l.drum()), l.shutoffs().stream().map(this::device).toList(), l.what()), l.title());
        for (var r : ratios) program(r.box(), HydroControls.ratio(r.oils().stream().map(oil -> valves.containsKey(oil) ? readings.get(oil) : casing(oil, "flow_rate")).toList(), device(r.valve()), r.share(), r.most()), r.valve() + " in ratio");
        for (var r : refills) program(r.box(), HydroControls.fill(readings.get(r.pressure()), device(r.valve()), r.set(), r.most(),
                r.purge() == null ? null : new HydroControls.Vent(device(r.purge()), valves.get(r.purge()).set(), r.most())), r.pressure());
    }

    private UUID panel(BlockPos box) {
        return ((com.wormzjl.icheme.world.level.block.entity.ControlPanelBlockEntity) Objects.requireNonNull(plant.level.getBlockEntity(box))).identity();
    }

    private void program(BlockPos box, ProgramDraft draft, String title) {
        YardKit.program(plant.world, panel(box), HydroControls.on(draft), title);
    }

    private long device(String valve) {
        return tools.id(valves.get(valve).at());
    }

    private UUID speed(String machine) {
        return casing(machine, "shaft_speed");
    }

    /** What the casing of {@code machine} reads by itself on {@code channel}. */
    private UUID casing(String machine, String channel) {
        return com.wormzjl.icheme.runtime.control.ControlFacts.builtInTag(vessel(machine), channel);
    }

    /** What {@code k}'s pump takes of the column's bottoms, null where it takes none: the flow their line's meter reads, and the one the column makes. */
    private HydroControls.@Nullable Takes takes(Permit k) {
        var b = k.takes();
        if (b == null) return null;
        long column = Objects.requireNonNull(socket(columns().getFirst().origin())).host();
        return new HydroControls.Takes(readings.get(b.line()), device(b.valve()), com.wormzjl.icheme.runtime.control.ControlFacts.builtInTag(column, "bottoms_flow_rate"), b.share(), b.most(), b.high(), b.low(), "BOTTOMS");
    }

    private HydroControls.Drum drum(String tag) {
        return new HydroControls.Drum(tag, readings.get(tag + " level"));
    }

    /** By a reactor on a pump's oil, the one that takes its effluent; none in most units. */
    private final Map<String, String> series = new HashMap<>();

    /** Reactor {@code second} takes the effluent of {@code first}: what stops the oil to the one watches both, and each has its alarm. Told before the programs are written. */
    void inSeries(String first, String second) {
        series.put(first, second);
    }

    /** The reactors {@code k}'s oil goes through, in its order. */
    private List<String> through(Permit k) {
        var second = series.get(k.reactor());
        return second == null ? List.of(k.reactor()) : List.of(k.reactor(), second);
    }

    /** The reactors whose oil {@code k}'s pump sends, by all their thermowells: a hot zone ahead of a quench is seen too. */
    private HydroControls.Bed bed(Permit k) {
        var tags = through(k);
        return new HydroControls.Bed(String.join(", ", tags), tags.stream().flatMap(tag -> bed(tag).wells().stream()).toList(), limits());
    }

    private HydroControls.Bed bed(String tag) {
        long reactor = vessel(tag);
        int wells = Objects.requireNonNull(plant.world.registrations().get(reactor)).spec().reactor().wellZones().length;
        return new HydroControls.Bed(tag, IntStream.rangeClosed(1, wells).mapToObj(n -> com.wormzjl.icheme.runtime.control.ControlFacts.builtInTag(reactor, "thermowell_" + n)).toList(), limits());
    }

    /** The limits of the unit's reactors. */
    HydroControls.Limits limits() {
        return HydroControls.TREATING;
    }

    /** The board for the unit's station, which reads every drum's level, every reactor's thermowells and the treated gas: {@link HydroControls#board}. */
    ProgramDraft board() {
        var drums = new ArrayList<HydroControls.Drum>();
        for (var tag : units.keySet()) if (readings.containsKey(tag + " level")) drums.add(drum(tag));
        return HydroControls.board(drums, permits.stream().filter(k -> k.reactor() != null).flatMap(k -> through(k).stream()).map(this::bed).toList(),
                sampled == null ? List.of() : List.of(new HydroControls.Treated(absorber.tag(), readings.get(treatedReading()))));
    }

    /** Each drum's body and boot, of those a loop here holds, that stands over a tenth of its set away from it, with its level and its set, percent. */
    public List<String> offLevels() {
        var out = new ArrayList<String>();
        // A supply that fills a drum to under what the drum's outlet holds has nothing to do there.
        for (var l : levels) if (!l.fills() || feeds.stream().noneMatch(f -> f.drum().equals(l.drum()) && f.percent() > l.percent())
                && levels.stream().noneMatch(o -> !o.fills() && !o.boot() && o.drum().equals(l.drum()) && o.percent() > l.percent())) offLevel(out, l.drum(), l.boot(), l.percent());
        for (var l : feeds) offLevel(out, l.drum(), false, l.percent());
        for (var k : permits) if (k.regulates()) offLevel(out, k.holds(), k.boot(), k.percent());
        return out;
    }

    private void offLevel(List<String> out, String drum, boolean boot, double set) {
        double level = levelPercent(drum, boot);
        if (!(Math.abs(level / set - 1) <= .1)) out.add(drum + (boot ? " boot " : " level ") + level + " for " + set);
    }

    /**
     * Metered valve {@code valve} lets gas into a loop and holds drum {@code drum}'s pressure at {@code set}, Pa, with at most {@code most} kg/s ({@link HydroControls#fill}). A controller box at
     * the offset ({@code x}, 0, {@code z}).
     */
    public void refill(String valve, String drum, double set, double most, int x, int z) {
        refill(valve, drum, set, most, null, x, z);
    }

    /** The same box works the loop's purge valve {@code purge} on the same pressure (null: none): over the set it opens beyond its own set flow, up to {@code most} ({@link HydroControls.Vent}). */
    public void refill(String valve, String drum, double set, double most, @Nullable String purge, int x, int z) {
        for (var v : purge == null ? List.of(valve) : List.of(valve, purge)) if (valves.get(v).duty() != Duty.FLOW) throw new IllegalArgumentException(v + " has no meter");
        refills.add(new Refill(valve, drum, set, most, purge, box(x, z)));
    }

    /** The valves' bodies, on the pipes laid; {@link #installed} says when they stand. */
    public void install() {
        // The absorber's go with the column rig's, which has installed its own by now.
        plant.valves.putAll(assembly);
        assembly.forEach(plant::install);
        checks.forEach((name, end) -> plant.installCheck(end.at(), end.out()));
        valves.forEach((name, v) -> {
            if (v.duty() == Duty.SHUTOFF) plant.installShutoff(v.at(), v.outlet());
            else plant.install(v.at(), v.outlet());
            // Its meter or probe and its set at once: a valve with neither stands open, and a drum built under pressure would blow through it.
            fit(name, v);
            IChemE.LOGGER.info("hydro_unit_rig valve=\"{}\" duty={} at {} outlet={}", name, v.duty(), v.at().subtract(plant.base).toShortString(), v.outlet());
        });
    }

    public boolean installed() {
        for (var v : valves.values())
            if (!plant.world.committedDevice(tools.id(v.at())).map(d -> d.control() instanceof FlowControl.ControlValve).orElse(false)) return false;
        return plant.valvesInstalled() && columns().stream().allMatch(column -> column.plant().valvesInstalled());
    }

    private boolean fitted;
    private final Set<String> cabled = new HashSet<>();

    /**
     * Every drum's level sensors, the data cables and the loops on them, once the
     * valves stand; asked again each tick until it returns true, as the sockets bind.
     */
    public boolean fitted() {
        if (!installed()) return false;
        // The motors' power cables come last and end in their sockets' cells: the data cables go round those.
        for (var rig : rigs()) {
            var ends = rig.powerEnds();
            if (ends == null) return false;
            plant.reserved.addAll(ends);
        }
        if (!fitted) {
            for (var l : levels) sensor(l.reading(), l.drum(), l.boot() ? "level_boot" : "level_body");
            for (var l : feeds) {
                if (!readings.containsKey(l.drum() + " level")) sensor(l.drum() + " level", l.drum(), "level_body");
                YardKit.panel(plant, l.box(), Direction.NORTH, false);
            }
            for (var c : cascades) {
                probed(c.probe(), c.reading());
                if (c.hotProbe() != null) probed(c.hotProbe(), c.hot());
                YardKit.panel(plant, c.box(), Direction.NORTH, false);
            }
            for (var r : refills) {
                var id = YardKit.fit(plant, unit(r.drum()).controller(), Sensor.Kind.PRESSURE, "pressure_top", r.pressure());
                if (id == null) throw new IllegalStateException("No pressure sensor for " + r.valve());
                readings.put(r.pressure(), id);
                YardKit.panel(plant, r.box(), Direction.NORTH, false);
            }
            for (var k : permits) {
                if (k.meter() != null) metered(k.meter(), k.reading());
                if (k.drum() != null) sensor(k.drum() + " level", k.drum(), "level_body");
                if (k.holds() != null) sensor(k.ahead(), k.holds(), k.boot() ? "level_boot" : "level_body");
                YardKit.panel(plant, k.box(), Direction.NORTH, false);
            }
            for (var w : washes) {
                pressed(w.meter(), w.reading());
                YardKit.panel(plant, w.box(), Direction.NORTH, false);
            }
            for (var k : skims) {
                sensor(k.drum() + " level", k.drum(), "level_body");
                sensor(k.drum() + " boot", k.drum(), "level_boot");
                YardKit.panel(plant, k.box(), Direction.NORTH, false);
            }
            for (var k : strengths) {
                var tag = YardKit.analysed(plant, k.sample(), new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.AQUEOUS, Sensor.Basis.MASS, k.compound()), k.reading());
                if (tag == null) throw new IllegalStateException("No composition sensor for " + k.reading());
                readings.put(k.reading(), tag);
                YardKit.panel(plant, k.box(), Direction.NORTH, false);
            }
            gauges.forEach((reading, at) -> metered(at, reading));
            if (sampled != null) {
                var tag = YardKit.analysed(plant, sampled, new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.GAS, Sensor.Basis.MOLE, "HydrogenSulfide"), treatedReading());
                if (tag == null) throw new IllegalStateException("No composition sensor for " + treatedReading());
                readings.put(treatedReading(), tag);
            }
            for (var f : fuels) {
                metered(f.meter(), f.reading());
                YardKit.panel(plant, f.box(), Direction.NORTH, false);
            }
            for (var l : lowLows) {
                if (!readings.containsKey(l.drum() + " level")) sensor(l.drum() + " level", l.drum(), "level_body");
                YardKit.panel(plant, l.box(), Direction.NORTH, false);
            }
            for (var r : ratios) YardKit.panel(plant, r.box(), Direction.NORTH, false);
            for (var q : quenches) YardKit.panel(plant, q.box(), Direction.NORTH, false);
            fitted = true;
        }
        // By its valve too: a drum's level may work two, one that fills it and one that lets out what is left over.
        for (var l : levels) if (!wired(l.reading() + " to " + l.valve(), unit(l.drum()).controller(), valves.get(l.valve()).at())) return false;
        for (var l : feeds) if (!wired(l.drum() + " level to the feed", unit(l.drum()).controller(), l.box(), columns().getFirst().origin())) return false;
        for (var c : cascades) {
            var hosts = new ArrayList<>(List.of(c.probe(), valves.get(c.valve()).at(), c.box()));
            if (c.hotProbe() != null) hosts.add(c.hotProbe());
            if (!wired(c.reading(), hosts.toArray(BlockPos[]::new))) return false;
        }
        for (var r : refills) {
            var hosts = new ArrayList<>(List.of(unit(r.drum()).controller(), valves.get(r.valve()).at(), r.box()));
            if (r.purge() != null) hosts.add(valves.get(r.purge()).at());
            if (!wired(r.pressure(), hosts.toArray(BlockPos[]::new))) return false;
        }
        for (var k : permits) {
            var driver = plant.world.shafts().driverOf(tools.fluidId(unit(k.pump())));
            var hosts = new ArrayList<>(List.of(k.box()));
            if (k.meter() != null) hosts.add(k.meter());
            for (var tag : new String[]{k.reactor(), k.drum(), k.holds()}) if (tag != null) hosts.add(unit(tag).controller());
            if (k.reactor() != null && series.containsKey(k.reactor())) hosts.add(unit(series.get(k.reactor())).controller());
            if (k.takes() != null) hosts.addAll(List.of(columns().getFirst().origin(), gauges.get(k.takes().line()), valves.get(k.takes().valve()).at()));
            if (!wired(k.title(), driver == null ? null : tools.drivePort(driver.id()), k.pump() + "'s drive", hosts.toArray(BlockPos[]::new))) return false;
        }
        for (var w : washes) {
            var driver = plant.world.shafts().driverOf(tools.fluidId(unit(w.pump())));
            var hosts = new ArrayList<>(List.of(w.box(), w.meter()));
            if (w.oil() != null) hosts.add(unit(w.oil()).controller());
            if (!wired(w.title(), driver == null ? null : tools.drivePort(driver.id()), w.pump() + "'s drive", hosts.toArray(BlockPos[]::new))) return false;
        }
        for (var q : quenches) {
            var hosts = new ArrayList<>(List.of(unit(q.reactor()).controller(), unit(q.compressor()).controller(), q.box()));
            if (q.valve() != null) hosts.addAll(List.of(valves.get(q.valve()).at(), unit(q.feeder()).controller()));
            if (!wired(q.title(), hosts.toArray(BlockPos[]::new))) return false;
        }
        for (var k : skims) if (!wired(k.title(), unit(k.drum()).controller(), valves.get(k.valve()).at(), k.box())) return false;
        for (var k : strengths) if (!wired(k.reading(), k.sample(), valves.get(k.valve()).at(), k.box())) return false;
        for (var f : fuels) if (!wired(f.reading(), f.meter(), valves.get(f.shutoff()).at(), f.box())) return false;
        for (var l : lowLows) {
            var hosts = new ArrayList<>(List.of(unit(l.drum()).controller(), l.box()));
            for (var valve : l.shutoffs()) hosts.add(valves.get(valve).at());
            if (!wired(l.title(), hosts.toArray(BlockPos[]::new))) return false;
        }
        for (var r : ratios) {
            var hosts = new ArrayList<>(List.of(valves.get(r.valve()).at(), r.box()));
            for (var oil : r.oils()) hosts.add(valves.containsKey(oil) ? valves.get(oil).at() : unit(oil).controller());
            if (!wired(r.valve() + " in ratio", hosts.toArray(BlockPos[]::new))) return false;
        }
        return true;
    }

    /** The flow, m³/s at suction, each pump's and each frame's drive holds: {@link CrudeUnitPlant.Rig#regulate}. */
    private final Map<String, Double> flows = new LinkedHashMap<>();

    /** {@code tag}'s drive to hold {@code flow}, m³/s at suction, while it runs: a pump of {@link #permissive} by its box, any other machine from the build on. */
    public void holds(String tag, double flow) {
        flows.put(tag, flow);
    }

    /** Whether {@code tag}'s drive runs by a box of its own. */
    private boolean permitted(String tag) {
        return permits.stream().anyMatch(k -> k.pump().equals(tag)) || washes.stream().anyMatch(w -> w.pump().equals(tag));
    }

    private boolean built;

    /** Whether the plant stands, its settings still to come: its reactors' catalyst, its fittings, its drives' stop and set, its power and its cables. Asked again each tick until it is so. */
    public boolean ready() {
        if (built) return true;
        fill();
        // The drives are told to stand before they have power, then cabled to their machines.
        for (var f : flows.entrySet()) if (tools.plant.world.shafts().driverOf(tools.fluidId(unit(f.getKey()))) == null) return false;
        boolean driven = true;
        for (var f : flows.entrySet()) driven &= tools.regulate(unit(f.getKey()), f.getValue(), 0);
        boolean wired = fitted();
        for (var rig : rigs()) wired &= rig.motorsWired();
        return built = beds.isEmpty() & wired & driven;
    }

    /** The online tick {@link #set} set the plant at, -1 before. */
    private long setAt = -1;
    private int checked;

    public long setAt() {
        return setAt;
    }

    /**
     * The plant's settings, all at once, as soon as the engine has bound what was built (owner, 2026-12-24: a plant is built with its running sets and
     * every control on, and comes up by itself): the unit's own ({@link #settings}), the level loops, the programs of every box, the machines that no box
     * works, the column. Nothing here reads the process or waits for it. Asked again each tick until it returns true.
     */
    public final boolean set() {
        if (setAt >= 0) return true;
        if (!ready()) return false;
        if ((!columns().isEmpty() || absorber != null) && checked++ % 20 != 0) return false;
        for (var column : columns()) if (!(column.tools().complete() && column.tools().prepareColumnDrives())) return false;
        var open = unjoined();
        if (open != null) throw new IllegalStateException(open);
        if (absorber != null && !absorbs(unit(absorber.tag()))) return false;
        settings();
        if (train != null) for (var cooler : train.coolers()) cools(cooler, MakeupTrain.COOLED);
        controls();
        programs();
        for (var tag : flows.keySet()) if (!permitted(tag)) tools.drive(unit(tag), true);
        for (var column : columns()) {
            String[] refused = {null};
            column.tools().start(refused);
            if (refused[0] != null) throw new IllegalStateException(refused[0]);
        }
        setAt = plant.world.onlineTick();
        IChemE.LOGGER.info("hydro_unit_rig set t={} drums, kg: {}", setAt, stocks());
        return true;
    }

    /** What each vessel holds as published, kg. */
    private String stocks() {
        var weights = model().molecularWeights();
        var out = new ArrayList<String>();
        for (var tag : units.keySet()) {
            var held = unit(tag).shape().kind() == EquipmentShape.Kind.DRUM ? state(tag) : null;
            if (held == null) continue;
            double kilograms = 0;
            for (var phase : held.phaseMoles()) for (int c = 0; c < phase.length; c++) kilograms += phase[c] * weights[c];
            out.add(String.format(java.util.Locale.ROOT, "%s %.3f", tag, kilograms));
        }
        return String.join(", ", out);
    }

    /** What the absorber's Check or Start last refused. */
    private String refused = "";

    /** Whether the absorber {@code vessel} runs: its assembly checked and started as a player does it. Its parts' registrations are engine events, so a Start that comes too early is asked again. */
    private boolean absorbs(Vessel vessel) {
        var entry = AssemblyService.validate(plant.level, vessel.controller());
        if (entry == null || entry.status() != AssemblyStore.Status.COMPLETE) {
            refused = "not complete: " + PlantBuilder.faults(entry);
            return false;
        }
        refused = Objects.requireNonNullElse(AssemblyService.start(plant.level, vessel.origin(), volume -> cold(absorber.tag(), absorber.takesFrom(), volume)), "");
        return refused.isEmpty();
    }

    /** What is set on the unit's own equipment: supplies and voids, coolers, purifiers, heaters. */
    protected abstract void settings();

    /** The arrangement of its station's page; null: the tiles stand as its blocks do. */
    @Nullable UnitPage page() {
        return null;
    }

    /** The tag of the plant's column on the unit's sheet; null: it has none. */
    @Nullable String columnTag() {
        return null;
    }

    /** What its station's page shows by the names its arrangement ({@link UnitPage}) has for them, each with the key the page saves it under: the equipment, the valves, the tees and the lines' open ends. */
    Map<String, String> pageKeys() {
        var out = new LinkedHashMap<String, String>();
        units.forEach((tag, vessel) -> out.put(tag, YardKit.key(vessel.origin())));
        if (!sections.isEmpty() || columnTag() != null) for (var column : columns()) {
            out.put(column.tag(), YardKit.key(column.origin()));
            column.tools().utilities.keySet().forEach(at -> out.put(UnitPage.end(UnitPage.water(column.tag(), !column.tools().sinks.contains(at))), boundaryKey(at)));
        }
        valves.forEach((name, valve) -> out.put(UnitPage.valve(name), Long.toString(tools.id(valve.at()))));
        joints.forEach((line, at) -> out.put(UnitPage.tee(line), com.wormzjl.icheme.runtime.control.PlantSheet.TEE + tools.id(at)));
        ends.forEach((stream, at) -> out.put(UnitPage.end(stream), boundaryKey(at)));
        parted.forEach((key, stream) -> out.put(UnitPage.end(stream), key));
        return out;
    }

    private String boundaryKey(BlockPos at) {
        return com.wormzjl.icheme.runtime.control.PlantSheet.boundaryKey(tools.id(at));
    }

    /** The stream whose line another unit's goes on with at {@code end}. */
    String stream(End end) {
        return joins.entrySet().stream().filter(join -> join.getValue().equals(end)).map(Map.Entry::getKey).findFirst().orElseThrow(() -> new IllegalArgumentException("No stream of " + name + " at " + end));
    }

    /** The line whose pipe {@code at} is. */
    String line(BlockPos at) {
        return lines.entrySet().stream().filter(line -> line.getValue().contains(at)).map(Map.Entry::getKey).findFirst().orElseThrow(() -> new IllegalArgumentException("No line at " + at.toShortString()));
    }

    /** Each reactor's oil at its full rate, kg/s, and the streams the unit makes: what a review asks of it ({@link #marks}). */
    protected abstract Map<String, Double> oils();

    protected abstract List<String> products();

    /** What the unit takes at its full rate, kg/s, which its products are measured against: its first reactor's oil. */
    protected double charge() {
        return oils().values().iterator().next();
    }

    /** The share of its full rate a flow that is set counts as on at (one the plant makes: {@link #RUNNING_FEED}), and the share of the unit's feed a product counts as made at. */
    static final double FULL = .95, MADE = 1e-4;

    /** What a unit reaches on its way up, for a review to watch: the hydrogen at each pump's mark, each reactor's oil at its full rate, the column running, each product, the levels at their sets. */
    public Map<String, java.util.function.BooleanSupplier> marks() {
        var out = new LinkedHashMap<String, java.util.function.BooleanSupplier>();
        for (var k : permits) if (k.meter() != null) out.put("hydrogen to " + k.reactor(), () -> passing(k.meter()) >= k.high());
        for (var w : washes) out.put("wash water by " + w.pump(), () -> passing(gauges.get(w.line())) >= FULL * washed(w));
        double feed = charge();
        oils().forEach((tag, rate) -> out.put("oil on " + tag, () -> {
            var recycle = recycle(tag);
            return oilShare(tag, rate) >= (recycle == null ? FULL : RUNNING_FEED) && (recycle == null || recycleShare(recycle) >= FULL);
        }));
        for (var column : columns()) out.put((sections.isEmpty() ? "the column" : column.tag()) + " on its table", () -> runs(column));
        for (var product : products()) out.put(product, () -> crossing(product) >= MADE * feed);
        if (absorber != null) for (var stream : List.of(LoopAbsorber.LEAN, LoopAbsorber.RICH)) out.put(stream + " of " + absorber.tag(), () -> crossing(stream) >= FULL * absorber.pump().flow());
        out.put("levels at their sets", () -> offLevels().isEmpty());
        return out;
    }

    /** What the wash pump of {@code w} gives at rest, kg/s: its drive's set, or its share of its oil's full rate. */
    private double washed(Wash w) {
        return w.oil() == null ? flows.get(w.pump()) * SourWaterUnit.WATER_DENSITY : w.most();
    }

    /** What a report finds of the unit's wash waters: more than {@link #WASH_BAND} away from their sets at rest. */
    public List<String> washMisses() {
        var out = new ArrayList<String>();
        for (var w : washes) {
            double flow = passing(gauges.get(w.line()));
            if (!(Math.abs(flow / washed(w) - 1) <= WASH_BAND)) out.add(w.pump() + " gives " + flow + " kg/s for " + washed(w));
        }
        return out;
    }

    /** The wash pumps in one line: what each gives, what its suction line reads and what its drive says. */
    String washing() {
        var out = new StringBuilder();
        for (var w : washes) out.append(String.format(java.util.Locale.ROOT, "; %s %.3f kg/s, suction %.2f bar, %s", w.pump(), passing(gauges.get(w.line())), linePressure(w.line()) / 1e5, duty(w.pump())));
        return out.toString();
    }

    /** How far a wash water may lie from its set at rest, as a share of it. */
    static final double WASH_BAND = .05;

    /**
     * The share of its figure on the sheet, by mass, a flow the plant makes counts as on from: a column's feed, the oil of a reactor on a recycle. It moves with the catalyst and the crude: a
     * recycle is F (1 - x) / x, and at x = 39 % a point more turned in a pass takes 4 % off it. A stalled pump or a column that passes its feed lies under it.
     */
    static final double RUNNING_FEED = .75;

    /** What reactor {@code tag}'s pump takes of the column's bottoms; null for a reactor whose oil is set. */
    private @Nullable Bottoms recycle(String tag) {
        return permits.stream().filter(k -> tag.equals(k.reactor())).map(Permit::takes).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** Reactor {@code tag}'s oil in its last cycle over its {@code rate} on the sheet; 0 before a first cycle. */
    private double oilShare(String tag, double rate) {
        return cycle(tag) == null ? 0 : cycle(tag).feedKilogramsPerSecond() / rate;
    }

    /** What the valve of {@code b} passes over what its program sets it to; 0 while the bottoms' line stands. */
    private double recycleShare(Bottoms b) {
        double set = Math.min(b.share() * passing(gauges.get(b.line())), b.most());
        return set > 0 ? passing(valves.get(b.valve()).at()) / set : 0;
    }

    /**
     * Whether {@code column} runs on a solved table, turns no feed away and has its oil: at least {@link #RUNNING_FEED} of its feed on the sheet. A column that takes all that comes, less than
     * its set, runs turned down.
     */
    private boolean runs(Section column) {
        var view = column.view();
        return onTable(view) && fedShare(column, view) >= RUNNING_FEED;
    }

    /** Whether the column of {@code view} runs on a solved table with nothing but its feed to limit it. */
    static boolean onTable(@Nullable OperationView view) {
        if (view == null || view.refused()) return false;
        var phase = view.phase();
        if (phase != Phase.RUNNING && phase != Phase.LIMITED) return false;
        return view.conditions().stream().map(Condition.Active::condition).noneMatch(c -> c == Condition.PASSING
                || c.rank == Condition.Rank.LIMIT && c != Condition.FEED_SHORT);
    }

    /** What {@code column} took in its last cycle over its feed on the sheet, by mass; NaN before a first cycle. */
    private double fedShare(Section column, @Nullable OperationView view) {
        if (view == null) return Double.NaN;
        var model = plant.world.model();
        double sheet = 0;
        for (var part : sized.column(column.tag()).feed().entrySet()) sheet += part.getValue() * model.molecularWeights()[model.components().indexOf(part.getKey())];
        for (var stream : view.streams()) if (stream.port() == Port.FEED) return stream.massRate() / sheet;
        return Double.NaN;
    }

    /** Each column's feed and each reactor's oil as a share of the sheet's, and a recycle as a share of its set, for a review. */
    public String shares() {
        var out = new StringBuilder();
        for (var column : columns()) out.append(String.format(java.util.Locale.ROOT, "; %s takes %.0f %% of its sheet's feed", column.tag(), 100 * fedShare(column, column.view())));
        oils().forEach((tag, rate) -> {
            out.append(String.format(java.util.Locale.ROOT, "; %s takes %.0f %% of its sheet's oil", tag, 100 * oilShare(tag, rate)));
            var recycle = recycle(tag);
            if (recycle != null) out.append(String.format(java.util.Locale.ROOT, ", %s passes %.0f %% of its set", recycle.valve(), 100 * recycleShare(recycle)));
        });
        return out.toString();
    }

    /** What {@link #set} waits for. */
    public String missing() {
        var out = new ArrayList<String>();
        if (built) return columns().stream().map(column -> column.tag() + " complete: " + column.plant().faults() + " ").collect(java.util.stream.Collectors.joining()) + (absorber == null ? "" : absorber.tag() + " started: " + refused);
        if (!beds.isEmpty()) out.add("the units of " + beds.keySet());
        if (!installed()) out.add("the valves");
        else if (!fitted()) out.add("the data socket of " + unbound + ", " + cabled + " cabled");
        for (var rig : rigs()) if (!rig.motorsWired()) out.add("the motors' power");
        for (var f : flows.entrySet()) if (!tools.regulate(unit(f.getKey()), f.getValue(), 0)) out.add(f.getKey() + "'s drive");
        return String.join(", ", out);
    }

    /** The data socket at {@code at}; a column's by the column, whose origin holds no block of its own. */
    private com.wormzjl.icheme.runtime.control.@Nullable DataPort socket(BlockPos at) {
        return columns().stream().anyMatch(column -> at.equals(column.origin())) ? PlantBuilder.port(plant, at, CableMedium.DATA) : YardKit.port(plant, at);
    }

    /** The socket the last {@link #wired} found not yet bound. */
    private String unbound = "";

    /** One data cable through the sockets at {@code hosts}, laid once they are all bound. */
    private boolean wired(String what, BlockPos... hosts) {
        return cabled.contains(what) || cabled(what, new ArrayList<>(), hosts);
    }

    /** {@link #wired(String, BlockPos...)} from the socket {@code first}, {@code name}'s; null: not yet bound. */
    private boolean wired(String what, com.wormzjl.icheme.runtime.control.@Nullable DataPort first, String name, BlockPos... hosts) {
        if (cabled.contains(what)) return true;
        if (first == null) {
            unbound = what + "'s at " + name;
            return false;
        }
        return cabled(what, new ArrayList<>(List.of(first)), hosts);
    }

    private boolean cabled(String what, List<com.wormzjl.icheme.runtime.control.DataPort> ports, BlockPos... hosts) {
        for (var at : hosts) {
            var port = socket(at);
            if (port == null) {
                unbound = what + "'s at " + at.subtract(plant.base).toShortString();
                return false;
            }
            ports.add(port);
        }
        if (YardKit.cable(plant, ports, what) != ports.size()) throw new IllegalStateException("The data cable of " + what + " does not reach every socket");
        cabled.add(what);
        return true;
    }

    /** A flowmeter on the pipe {@code at}, its reading called {@code reading}. */
    private void metered(BlockPos at, String reading) {
        var meter = YardKit.fit(plant, at, Sensor.Kind.FLOW, reading);
        if (meter == null) throw new IllegalStateException("No flowmeter for " + reading);
        readings.put(reading, meter);
    }

    /** A pressure transmitter on the pipe {@code at}, its reading called {@code reading}. */
    private void pressed(BlockPos at, String reading) {
        var probe = YardKit.fit(plant, at, Sensor.Kind.PRESSURE, reading);
        if (probe == null) throw new IllegalStateException("No pressure transmitter for " + reading);
        readings.put(reading, probe);
    }

    /** A temperature probe on the pipe {@code at}, its reading called {@code reading}. */
    private void probed(BlockPos at, String reading) {
        var probe = YardKit.fit(plant, at, Sensor.Kind.TEMPERATURE, reading);
        if (probe == null) throw new IllegalStateException("No temperature probe for " + reading);
        readings.put(reading, probe);
    }

    private void sensor(String reading, String drum, String mount) {
        var id = YardKit.fit(plant, unit(drum).controller(), Sensor.Kind.LEVEL, mount, reading);
        if (id == null) throw new IllegalStateException("No level sensor on " + drum + "'s " + mount);
        readings.put(reading, id);
    }

    private void fit(String name, Valve v) {
        long id = tools.id(v.at());
        var instruments = plant.world.instruments();
        instruments.legacyInstalled(id, v.duty() == Duty.SHUTOFF ? Instrument.Type.ACTUATED_VALVE : Instrument.Type.PRESSURE_VALVE);
        if (plant.level.getBlockEntity(v.at()) instanceof FluidDeviceBlockEntity pipe) pipe.refreshGeometry(pipe.bore(), true);
        switch (v.duty()) {
            case FLOW, LEVEL -> {
                readings.put(name, instruments.installLocalFlowmeter(id));
                flow(name, v.set());
            }
            case PRESSURE -> {
                var probe = YardKit.fit(plant, v.at(), Sensor.Kind.PRESSURE, name);
                if (probe == null) throw new IllegalStateException("No pressure probe on " + name);
                readings.put(name, probe);
                var r = plant.world.registrations().get(id);
                var law = (FlowControl.ControlValve) r.device().control();
                plant.world.edit(id, r.revision(), r.device().withControl(ValveSignal.select(law, probe, Sensor.Kind.PRESSURE, law.source(), v.set(), law.massTarget(), law.volumeTarget())), r.spec());
            }
            case SHUTOFF -> {
            }
        }
    }

    /** Valve {@code name} on the set flow {@code kilogramsPerSecond}, as its page's Apply sets it; 0 shuts it. */
    public void flow(String name, double kilogramsPerSecond) {
        long id = tools.id(valves.get(name).at());
        var r = plant.world.registrations().get(id);
        var law = (FlowControl.ControlValve) r.device().control();
        plant.world.edit(id, r.revision(), r.device().withControl(ValveSignal.select(law, readings.get(name), Sensor.Kind.FLOW, FlowControl.ValveSource.MASS_FLOW, law.targetPressure(),
                kilogramsPerSecond, law.volumeTarget())), r.spec());
    }

    /** The level loops switched on, on their valves' own controllers. */
    private void controls() {
        var dimension = plant.level.dimension().location().toString();
        for (var l : levels) {
            var v = valves.get(l.valve());
            long id = tools.id(v.at());
            YardKit.hosted(plant.world, id, v.at(), dimension, new ControlSettings(l.reading(), true, readings.get(l.reading()), id, Sensor.Unit.HEIGHT_PERCENT, l.percent(), l.fills() ? ControlSettings.Action.INLET : ControlSettings.Action.OUTLET));
        }
    }

    // ---- the boundaries -------------------------------------------------------------------------------------------------

    /** The supply {@code stream} at its line's bore, holding {@code spec}, on or off. */
    public void supply(String stream, FluidDeviceSpec spec, double bore, boolean on) {
        tools.supply(ends.get(stream), bore, spec, on);
    }

    /** The void {@code stream} at its line's bore, at {@code pressure}, Pa. */
    public void sink(String stream, double bore, double pressure, double[] composition) {
        var at = ends.get(stream);
        tools.connect(at, bore);
        long id = tools.id(at);
        var r = plant.world.registrations().get(id);
        plant.world.edit(id, r.revision(), r.device(), new FluidDeviceSpec(1, 298.15, pressure, composition));
    }

    /** The streams of the settled sheet the process simulator of {@code unit} holds: what its supplies give and its absorber is designed on. */
    static Map<String, FlowStream> sheet(String unit, byte[] simulatorCase) {
        try {
            var body = SheetBody.unpack(simulatorCase);
            return SimulatorResults.read(body.results(), FlowsheetFile.read(body.sheet()), model()).run().streams();
        } catch (SheetBody.Refused e) {
            throw new IllegalStateException("The stored sheet of " + unit + " is refused", e);
        }
    }

    /** What {@code stream} is made of, by moles, as a void's composition. */
    static double[] shares(FlowStream stream) {
        return java.util.Arrays.stream(stream.amounts()).map(n -> n / stream.total()).toArray();
    }

    /** The absorber's solvent as its lean pump sends it on the sheet, and the rich flash drum's pressure where the rich solvent ends; nothing where the unit is {@link #joined}. */
    void loopEnds(Map<String, FlowStream> streams) {
        if (joined) return;
        // As U-800's header gives the make-up, and at the pressure its feed takes the purge in at.
        supply(HydroUnit.MAKEUP, source(streams.get(HydroUnit.MAKEUP)), bores.get(HydroUnit.MAKEUP), true);
        sink(LoopAbsorber.PURGE, bores.get(LoopAbsorber.PURGE), HydrogenUnit.RAW_PRESSURE, shares(streams.get(LoopAbsorber.PURGE)));
        supply(LoopAbsorber.LEAN, source(streams.get(LoopAbsorber.LEAN)), bores.get(LoopAbsorber.LEAN), true);
        sink(LoopAbsorber.RICH, bores.get(LoopAbsorber.RICH), TreatingUnit.FLASH_PRESSURE, shares(streams.get(LoopAbsorber.RICH)));
    }

    /**
     * The wash waters {@code washes} and the sour waters {@code sours} where the unit stands alone: a supply of soft water at the wash header's pressure, voids at the sour line's; nothing where the
     * unit is {@link #joined} and {@link RackLines} brings the one and takes the other.
     */
    void waterEnds(List<String> washes, List<String> sours) {
        if (joined) return;
        double[] water = tools.only(MaterialRuntime.active(), "Water");
        for (var wash : washes) supply(wash, new FluidDeviceSpec(1, SourWaterUnit.WASH_TEMPERATURE, SourWaterUnit.WASH_HEADER, water), bores.get(wash), true);
        for (var sour : sours) sink(sour, bores.get(sour), SourWaterUnit.SOUR_HEADER, water);
    }

    /** {@code stream} as a generator's charge at its own temperature and pressure, each tag it states by carrier; one that states none holds its cuts' own contents. */
    public static FluidDeviceSpec source(FlowStream stream) {
        var model = model();
        var ids = model.components();
        var mass = model.molecularWeights();
        var moles = stream.amounts();
        double total = stream.total();
        var contents = new LinkedHashMap<String, Map<String, Double>>();
        if (stream.tags() != null) {
            var kg = stream.tags().kg();
            for (int g = 0; g < kg.length; g++) {
                var by = new LinkedHashMap<String, Double>();
                for (int c = 0; c < moles.length; c++) if (kg[g][c] > 0 && moles[c] > 0) by.put(ids.get(c), kg[g][c] / (moles[c] * mass[c]));
                if (!by.isEmpty()) contents.put(model.tagModel().tags().get(g).id(), by);
            }
        }
        return new FluidDeviceSpec(1, stream.temperature(), stream.pressure(), java.util.Arrays.stream(moles).map(n -> n / total).toArray()).withContents(contents);
    }

    static FluidThermodynamics model() {
        var catalog = MaterialRuntime.active();
        return FluidThermodynamics.forNetwork(catalog, FluidMaterialCatalog.networkPackage(catalog));
    }

    /** A reactor's catalyst: its design's, each zone's in its state of {@code states}. */
    private record Bed(ReactorDesign design, List<CatalystState> states) {
    }

    /** By reactor, the catalyst it is built with and does not hold yet. */
    private final Map<String, Bed> beds = new LinkedHashMap<>();

    /** Reactor {@code tag} is built with its design's catalyst, each zone's in its state of {@code states}; as the test world's fresh catalyst comes where that is empty. */
    protected void filled(String tag, ReactorDesign design, List<CatalystState> states) {
        beds.put(tag, new Bed(design, states.isEmpty() ? Collections.nCopies(design.zones().size(), HydroCatalysts.LOADED) : states));
    }

    /**
     * Fills each reactor's beds as soon as its unit stands: a reactor is loaded and closed before its loop has pressure, and a running one takes no catalyst. A unit
     * stands in the engine's tick that applies its placing. What its nozzles take comes in no sooner than the next, and it runs from its first cycle after that. This
     * is asked in every tick from the build on, so before that next one. A bed that does not take its fill ends the build with its reason.
     */
    private void fill() {
        for (var it = beds.entrySet().iterator(); it.hasNext(); ) {
            var bed = it.next();
            long id = tools.fluidId(unit(bed.getKey()));
            if (plant.world.powerTopology().reactor(id) == null) continue;
            load(bed.getKey(), id, bed.getValue());
            it.remove();
        }
    }

    /** Reactor {@code tag}'s beds filled, a zone's limit of 64 items a call. */
    private void load(String tag, long id, Bed bed) {
        for (int z = 0; z < bed.design().zones().size(); z++) {
            var stack = CatalystItem.stack(bed.design().zones().get(z).catalyst().orElseThrow(), bed.states().get(z), 64);
            for (int left = 0; left == 0; ) left = plant.world.reactorCatalyst(id, z).insertItem(0, stack.copy(), false).getCount();
            int items = plant.world.reactorCatalystItems(id, z), room = plant.world.reactorCatalystCapacity(id, z);
            if (items != room || items == 0) throw new IllegalStateException(tag + "'s zone " + (z + 1) + " holds " + items + " of " + room + " items" + (plant.world.reactorRunning(id) ? ": it runs, and a running reactor takes none" : ""));
        }
        IChemE.LOGGER.info("hydro_unit_rig {} filled t={}", tag, plant.world.onlineTick());
    }

    // ---- the readings ---------------------------------------------------------------------------------------------------

    /** Drum {@code tag}'s contents as published, or null before its first. */
    @Nullable FluidView.State state(String tag) {
        return plant.world.view(tools.fluidId(unit(tag))).state();
    }

    /** Drum {@code tag}'s pressure, Pa; NaN before its first reading. */
    public double pressure(String tag) {
        var state = state(tag);
        return state == null ? Double.NaN : state.pressure();
    }

    /** Drum {@code tag}'s body level, or its boot's ({@code boot}), percent, as its sensor reads it. */
    public double levelPercent(String tag, boolean boot) {
        long id = tools.fluidId(unit(tag));
        var reading = plant.world.instruments().sensorReadings(id, plant.world.view(id)).stream().filter(r -> r.mount().equals(boot ? "level_boot" : "level_body")).findFirst().orElse(null);
        return reading == null ? Double.NaN : reading.secondary();
    }

    /** The share of {@code component} in drum {@code tag}'s gas, by moles. */
    public double gasShare(String tag, String component) {
        var state = state(tag);
        if (state == null) return Double.NaN;
        var gas = state.phaseMoles()[2];
        double total = java.util.Arrays.stream(gas).sum();
        return total > 0 ? gas[model().components().indexOf(component)] / total : Double.NaN;
    }

    /** The sulfur bound in drum {@code tag}'s oil, a mass share of its liquid oil; NaN where none is held. */
    public double boundSulfur(String tag) {
        return bound(tag, "sulfur");
    }

    /** What drum {@code drum}'s oil holds of {@code tag} (sulfur, nitrogen), bound in it: a mass share of its liquid oil; NaN where none is held. */
    public double bound(String drum, String tag) {
        return bound(tools.fluidId(unit(drum)), tag);
    }

    /** {@link #boundSulfur(String)} of the network's node {@code id}: a vessel's, or a unit's port. */
    double boundSulfur(long id) {
        return bound(id, "sulfur");
    }

    private double bound(long id, String tag) {
        for (var snapshot : plant.world.diagnosticSnapshots())
            for (var node : snapshot.graph().reservoirs()) {
                if (node.id() != id || node.empty()) continue;
                var model = plant.world.diagnosticModel(snapshot.id()).tagModel();
                var held = node.inventory().tags() != null ? node.inventory().tags() : model.defaults(node.inventory().moles());
                var mass = plant.world.diagnosticModel(snapshot.id()).molecularWeights();
                var oil = node.state().liquidAmounts();
                double kilograms = 0;
                for (int c = 0; c < oil.length; c++) kilograms += oil[c] * mass[c];
                return kilograms > 0 ? held.total(model.indexOf(tag)) / kilograms : Double.NaN;
            }
        return Double.NaN;
    }

    /** What drum {@code drum} holds of the tag {@code tag}, kg; 0 where it holds nothing. */
    public double heldTag(String drum, String tag) {
        long id = tools.fluidId(unit(drum));
        for (var snapshot : plant.world.diagnosticSnapshots())
            for (var node : snapshot.graph().reservoirs())
                if (node.id() == id && !node.empty() && node.inventory().tags() != null) return node.inventory().tags().total(plant.world.diagnosticModel(snapshot.id()).tagModel().indexOf(tag));
        return 0;
    }

    /** What passes the pipe at {@code at}, kg/s; 0 where nothing has yet. */
    public double passing(BlockPos at) {
        var reading = plant.world.instrumentPipeReading(tools.id(at));
        return reading == null ? 0 : Math.abs(reading.massFlow());
    }

    /** By network, its last booked interval's end and what it moved at each boundary, kg/s. */
    private final Map<Long, Long> bookedTo = new HashMap<>();
    private final Map<Long, Map<Long, Double>> crossed = new HashMap<>();
    private final Map<Long, Double> total = new HashMap<>();
    /** By boundary, what its last interval that moved something carried: the sulfur in its oil and its hydrogen sulfide's, kg/kg of the stream. */
    private final Map<Long, double[]> sulfur = new HashMap<>();

    /**
     * Books each network's last interval, once: called every tick, so the sums and the vessels' readings stand at the same tick.
     * An edit runs a network to its tick and replaces it before the next call, so each interval is booked as it is published too:
     * U-300's feed switched off ran 55 ticks that way, 250 kg of oil. The network that replaces another of the same lines carries
     * its last interval on, so what a boundary moved is booked by the boundary's own last tick. The world has one listener: what the
     * caller counts of its own, {@code also}, is called after the booking (the first call's).
     */
    public void book(java.util.function.BiConsumer<List<com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot>, Map<Long, com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Metrics>> also) {
        if (!watching) plant.world.observe((snapshots, metrics) -> {
            book(snapshots);
            also.accept(snapshots, metrics);
        });
        watching = true;
        var now = plant.world.diagnosticSnapshots();
        book(now);
        var ids = now.stream().map(com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot::id).collect(java.util.stream.Collectors.toSet());
        bookedTo.keySet().retainAll(ids);
        crossed.keySet().retainAll(ids);
    }

    private boolean watching;
    /** By boundary, the last tick booked. */
    private final Map<Long, Long> crossedTo = new HashMap<>();

    private void book(List<com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot> snapshots) {
        for (var snapshot : snapshots) {
            var result = snapshot.lastResult().orElse(null);
            long to = snapshot.clock().committedTick();
            relaxed(snapshot, to);
            if (result == null || !(result.advancedSeconds() > 0) || to <= bookedTo.getOrDefault(snapshot.id(), Long.MIN_VALUE)) continue;
            bookedTo.put(snapshot.id(), to);
            var model = plant.world.diagnosticModel(snapshot.id());
            var mass = model.molecularWeights();
            var rates = new HashMap<Long, Double>();
            var fresh = new java.util.HashSet<Long>();
            for (var b : result.boundaries()) if (to > crossedTo.getOrDefault(b.nodeId(), Long.MIN_VALUE)) fresh.add(b.nodeId());
            for (long node : fresh) crossedTo.put(node, to);
            for (var b : result.boundaries()) {
                var n = b.moles();
                double kilograms = 0;
                for (int c = 0; c < n.length; c++) kilograms += n[c] * mass[c];
                rates.merge(b.nodeId(), kilograms / result.advancedSeconds(), Double::sum);
                if (!fresh.contains(b.nodeId())) continue;
                total.merge(b.nodeId(), kilograms, Double::sum);
                var by = moles.computeIfAbsent(b.nodeId(), id -> new HashMap<>());
                for (int c = 0; c < n.length; c++) if (n[c] != 0) by.merge(model.components().get(c), n[c], Double::sum);
                if (com.wormzjl.icheme.runtime.fluid.UnitPorts.owner(b.nodeId()) == 0 && ends.values().stream().noneMatch(at -> tools.id(at) == b.nodeId())) elsewhere.merge(b.kind().name(), kilograms, Double::sum);
            }
            crossed.put(snapshot.id(), rates);
            carried(snapshot.id(), result, rates, fresh);
        }
    }


    /** A junction's buffer as it was last seen: its amounts by {@code compounds}, at the committed tick {@code at}. */
    private record Buffer(List<String> compounds, double[] moles, long at) {
    }

    private final Map<Long, Buffer> buffers = new HashMap<>();
    private final Map<String, Double> relaxed = new HashMap<>();

    /**
     * The junction term of the network's ledger (owner decision D46): a buffer is no inventory, but what passes it over an interval changes what it is made of, and vessels and boundaries close
     * only with that change. A buffer's fill, by a compile or by what first reaches it, is booked at its fitting, and is taken off here: a compile's with the first interval after it, until when the buffer is as it was.
     */
    private void relaxed(com.wormzjl.icheme.runtime.fluid.IslandCoordinator.Snapshot snapshot, long to) {
        var compounds = plant.world.diagnosticModel(snapshot.id()).components();
        var result = snapshot.lastResult().orElse(null);
        if (result != null && result.advancedSeconds() > 0) {
            for (var node : result.graph().reservoirs()) {
                var last = node.junction() ? buffers.get(node.id()) : null;
                if (last == null || to <= last.at()) continue;
                relaxed(compounds, node.inventory().moles(), 1);
                relaxed(last.compounds(), last.moles(), -1);
            }
            for (var b : result.boundaries()) {
                var last = b.kind() == com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer.Kind.MINT ? buffers.get(b.nodeId()) : null;
                if (last != null && to > last.at()) relaxed(compounds, b.moles(), -1);
            }
        }
        if (result != null) for (var node : snapshot.graph().reservoirs()) if (node.junction()) buffers.put(node.id(), new Buffer(compounds, node.inventory().moles(), to));
    }

    private void relaxed(List<String> compounds, double[] moles, int sign) {
        for (int c = 0; c < moles.length; c++) if (moles[c] != 0) relaxed.merge(compounds.get(c), sign * moles[c], Double::sum);
    }

    /** What the lines' buffers took of {@code compound} from what passed them since the first {@link #book}, mol. */
    public double relaxedMoles(String compound) {
        return relaxed.getOrDefault(compound, 0.0);
    }

    /** By boundary, each compound it gave the plant (above 0) or took since the first {@link #book}, mol. */
    private final Map<Long, Map<String, Double>> moles = new HashMap<>();

    /** The compound {@code compound} that crossed the boundary {@code stream} since the first {@link #book}, mol: above 0 into the plant. */
    public double bookedMoles(String stream, String compound) {
        return moles.getOrDefault(tools.id(ends.get(stream)), Map.of()).getOrDefault(compound, 0.0);
    }

    /** The accounts of the column whose origin is {@code vessel}'s; none while it stands. */
    private List<double[]> columnAccounts(@Nullable Vessel vessel) {
        var unit = vessel == null ? null : plant.world.column(plant.position(vessel.origin()));
        return unit == null ? List.of() : unit.stations().stream().map(s -> s.account().moles()).toList();
    }

    /** What stands in each of the world's check valves, on its way from one network to the next. */
    private List<double[]> checkAccounts() {
        return plant.world.powerTopology().checks().values().stream().map(u -> u.stock().account().moles()).toList();
    }

    /** What the world's check valves hold, kg. */
    public double checksHeld() {
        return kilograms(checkAccounts());
    }

    /** What the drums {@code tags}, the column's accounts and the check valves hold of {@code compound}, mol. */
    public double heldMoles(Iterable<String> tags, String compound) {
        int at = model().components().indexOf(compound);
        double sum = 0;
        for (var tag : tags) {
            var state = state(tag);
            if (state != null) for (var phase : state.phaseMoles()) sum += phase[at];
        }
        for (var column : columns()) for (var moles : columnAccounts(column.plant().column)) sum += moles[at];
        for (var moles : checkAccounts()) sum += moles[at];
        return sum;
    }

    /** By boundary, each tag it gave the plant (above 0) or took since the first {@link #book}, kg. */
    private final Map<Long, Map<String, Double>> tagged = new HashMap<>();

    /** The tag {@code tag} (vanadium, sulfur bound in the oil) that crossed the boundary {@code stream} since the first {@link #book}, kg: above 0 into the plant. */
    public double booked(String stream, String tag) {
        return tagged.getOrDefault(tools.id(ends.get(stream)), Map.of()).getOrDefault(tag, 0.0);
    }

    /** {@code tag}'s last cycle as a reactor, or null before its first. */
    public com.wormzjl.icheme.runtime.fluid.ReactorOperation.@Nullable Shown cycle(String tag) {
        return plant.world.reactors().operation().shown(tools.fluidId(unit(tag)));
    }

    /** Reactor {@code tag}'s hottest thermowell, K; NaN where its last cycle reads none. */
    public double hottest(String tag) {
        var shown = cycle(tag);
        return shown == null || shown.readings() == null ? Double.NaN : java.util.Arrays.stream(shown.readings().wellKelvin()).max().orElse(Double.NaN);
    }

    /** What the nozzles' accounts of the reactor or purifier {@code tag} hold, kg: taken from its lines and not yet worked, or worked and not yet given. */
    public double accounts(String tag) {
        long id = tools.fluidId(unit(tag));
        var reactor = plant.world.powerTopology().reactor(id);
        var purifier = plant.world.powerTopology().purifier(id);
        var held = reactor != null ? reactor.accounts() : purifier != null ? purifier.accounts() : List.<com.wormzjl.icheme.runtime.fluid.DesalterUnit.Held>of();
        var weights = model().molecularWeights();
        double sum = 0;
        for (var nozzle : held) {
            var moles = nozzle.account().moles();
            for (int c = 0; c < moles.length; c++) sum += moles[c] * weights[c];
        }
        return sum;
    }

    /** Where the plant's hydrogen is, kg: each unit's accounts in its nozzles' order, each vessel, the lines. */
    public String hydrogen(List<String> accounts, List<String> vessels) {
        int h = model().components().indexOf("Hydrogen");
        double weight = model().molecularWeights()[h], lines = 0;
        var out = new StringBuilder("H2 kg");
        for (var tag : accounts) {
            long id = tools.fluidId(unit(tag));
            var reactor = plant.world.powerTopology().reactor(id);
            var purifier = plant.world.powerTopology().purifier(id);
            for (var nozzle : reactor != null ? reactor.accounts() : purifier.accounts()) out.append(String.format(java.util.Locale.ROOT, " %s %.1f", tag, nozzle.account().moles()[h] * weight));
        }
        for (var tag : vessels) {
            var state = state(tag);
            double n = 0;
            if (state != null) for (var phase : state.phaseMoles()) n += phase[h];
            out.append(String.format(java.util.Locale.ROOT, " %s %.1f", tag, n * weight));
        }
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            int at = plant.world.diagnosticModel(snapshot.id()).components().indexOf("Hydrogen");
            for (var node : snapshot.graph().reservoirs()) if (at >= 0 && node.junction() && !node.empty() && !node.inventory().placeholder()) lines += node.inventory().moles()[at] * weight;
        }
        return out.append(String.format(java.util.Locale.ROOT, " lines %.1f", lines)).toString();
    }

    /** What the lines' junctions hold in all, kg: the buffers of the network's nodes that are no vessel. */
    public double buffers() {
        double sum = 0;
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            var mass = plant.world.diagnosticModel(snapshot.id()).molecularWeights();
            for (var node : snapshot.graph().reservoirs()) {
                if (!node.junction() || node.empty() || node.inventory().placeholder()) continue;
                // the buffer is the inventory; the node's state is its fluid's properties, at a mass of its own
                var moles = node.inventory().moles();
                for (int c = 0; c < moles.length; c++) sum += moles[c] * mass[c];
                sum += node.inventory().solids().massKg();
            }
        }
        return sum;
    }

    /** The coke on reactor {@code tag}'s catalyst, kg. */
    public double coke(String tag) {
        var reactor = plant.world.view(tools.fluidId(unit(tag))).reactor();
        if (reactor == null) return 0;
        double[] share = reactor.zoneCoke(), catalyst = reactor.catalystKilograms();
        double sum = 0;
        for (int z = 0; z < Math.min(share.length, catalyst.length); z++) sum += share[z] * catalyst[z];
        return sum;
    }

    /** The tags of {@code result}, the sums only at the boundaries {@code fresh}: a network replaced with the same lines carries its last interval on under a new id. */
    private void carried(long network, com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver.Result result, Map<Long, Double> rates, java.util.Set<Long> fresh) {
        var model = plant.world.diagnosticModel(network);
        int tag = model.tagModel().indexOf("sulfur"), gas = model.components().indexOf("HydrogenSulfide");
        var bound = new HashMap<Long, Double>();
        for (var b : result.tagBoundaries()) tagged(b.nodeId(), b.direction(), b.kg(), model, tag, bound, fresh);
        // An interval with no record of its tags, in a network that holds none, carries its cuts' own contents (as PortAccounts reads it): the feed's line.
        if (result.tagBoundaries().isEmpty() && result.graph().reservoirs().stream().allMatch(n -> n.inventory().tags() == null)) for (var b : result.boundaries())
            for (int way = -1; way <= 1; way += 2) {
                double side = way;
                tagged(b.nodeId(), way, model.tagModel().defaults(java.util.Arrays.stream(b.moles()).map(n -> Math.max(0, side * n)).toArray()), model, tag, bound, fresh);
            }
        var free = new HashMap<Long, Double>();
        if (gas >= 0) for (var b : result.boundaries()) free.merge(b.nodeId(), b.moles()[gas] * SULFUR, Double::sum);
        rates.forEach((node, rate) -> {
            double kilograms = Math.abs(rate) * result.advancedSeconds();
            if (kilograms > 0) sulfur.put(node, new double[]{Math.abs(bound.getOrDefault(node, 0.0)) / kilograms, Math.abs(free.getOrDefault(node, 0.0)) / kilograms});
        });
    }

    private void tagged(long node, double way, com.wormzjl.icheme.science.solute.TagSet kg, FluidThermodynamics model, int sulfur, Map<Long, Double> bound,
                        java.util.Set<Long> fresh) {
        bound.merge(node, way * kg.total(sulfur), Double::sum);
        if (!fresh.contains(node)) return;
        var by = tagged.computeIfAbsent(node, id -> new HashMap<>());
        for (int t = 0; t < kg.tags(); t++) by.merge(model.tagModel().tags().get(t).id(), way * kg.total(t), Double::sum);
    }

    /** The oil the drums {@code tags} hold, kg. */
    public double oil(Iterable<String> tags) {
        var mass = plant.world.model().molecularWeights();
        double sum = 0;
        for (var tag : tags) {
            var state = state(tag);
            if (state == null) continue;
            var oil = state.phaseMoles()[0];
            for (int c = 0; c < oil.length; c++) sum += oil[c] * mass[c];
        }
        return sum;
    }

    /** Sulfur, kg/mol. */
    private static final double SULFUR = .03206;

    /**
     * The sulfur in what last crossed the boundary {@code stream}, bound in its oil and as hydrogen sulfide together, kg/kg; NaN before
     * anything has. With no balance booked (a world's own start has none), in what the unit's port gives the stream's line.
     */
    public double sulfur(String stream) {
        if (crossed.isEmpty()) return given(stream);
        var s = sulfur.get(tools.id(ends.get(stream)));
        return s == null ? Double.NaN : s[0] + s[1];
    }

    private double given(String stream) {
        if (!(crossing(stream) > 0)) return Double.NaN;
        long end = tools.id(ends.get(stream));
        for (var snapshot : plant.world.diagnosticSnapshots()) {
            var nodes = snapshot.graph().reservoirs();
            if (nodes.stream().noneMatch(n -> n.id() == end)) continue;
            for (var node : nodes) {
                if (node.kind() != com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind.GENERATOR || node.empty()) continue;
                var model = plant.world.diagnosticModel(snapshot.id());
                var moles = node.inventory().moles();
                var tags = node.inventory().tags() != null ? node.inventory().tags() : model.tagModel().defaults(moles);
                int gas = model.components().indexOf("HydrogenSulfide");
                return (tags.total(model.tagModel().indexOf("sulfur")) + (gas < 0 ? 0 : moles[gas] * SULFUR)) / node.state().mass();
            }
        }
        return Double.NaN;
    }

    /** Of {@link #sulfur}, the dissolved hydrogen sulfide's part, kg/kg. */
    public double dissolvedSulfur(String stream) {
        var s = sulfur.get(tools.id(ends.get(stream)));
        return s == null ? Double.NaN : s[1];
    }

    /** What {@code accounts} hold, kg: a unit's ports keep a cycle's flow or more between its networks and its own cycle. */
    double accounts(List<com.wormzjl.icheme.runtime.fluid.DesalterUnit.Held> accounts) {
        var mass = plant.world.model().molecularWeights();
        double sum = 0;
        for (var held : accounts) {
            var n = held.account().moles();
            for (int c = 0; c < n.length; c++) sum += n[c] * mass[c];
        }
        return sum;
    }

    /** By kind, what the networks booked anywhere but at a supply, a sink or a unit's port, kg: a junction's mint, a vent, a flush. */
    public Map<String, Double> elsewhere() {
        return elsewhere;
    }

    private final Map<String, Double> elsewhere = new java.util.TreeMap<>();

    /** What the plant's columns hold in their accounts, kg; 0 while they stand. */
    public double columnHeld() {
        return columns().stream().mapToDouble(column -> kilograms(columnAccounts(column.plant().column))).sum();
    }

    /** What each column makes of bottoms, kg/s, and what its store of them is: kg, of it water, and the share of its moles that is vapour at its outlet's pressure. */
    String sumps() {
        var out = new StringBuilder();
        for (var column : columns()) {
            var at = plant.position(column.origin());
            var unit = plant.world.column(at);
            var station = unit == null ? null : unit.station(com.wormzjl.icheme.science.plant.column.Port.BOTTOMS, 0);
            var pressure = plant.world.columnInstrument(at, "COLUMN_PORT:BOTTOMS:0", Sensor.Kind.PRESSURE);
            var made = plant.world.columnInstrument(at, "COLUMN_PORT:BOTTOMS:0", Sensor.Kind.FLOW);
            if (station == null || pressure == null || !(station.account().total() > 0)) continue;
            var model = plant.world.model();
            double[] n = station.account().moles();
            int water = model.components().indexOf("Water");
            var state = model.equilibriumPH(500, pressure.value(), station.account().energy(), n.clone(), () -> { });
            out.append(String.format(java.util.Locale.ROOT, "; sump makes %.2f kg/s, holds %.0f kg, water %.1f, %.0f C, vapour %.4f, %.0f kg/m3", made == null ? Double.NaN : made.value(), kilograms(List.of(n)), n[water] * model.molecularWeights()[water],
                    state.temperature() - 273.15, java.util.Arrays.stream(state.vaporAmounts()).sum() / station.account().total(), state.mass() / state.volume()));
        }
        return out.toString();
    }

    /** What the absorber holds in its accounts and in its gas space, kg; 0 before its first start. */
    public double absorberHeld() {
        if (absorber == null) return 0;
        var vessel = unit(absorber.tag());
        var column = plant.world.column(plant.position(vessel.origin()));
        double sum = kilograms(columnAccounts(vessel));
        if (column != null) for (var snapshot : plant.world.diagnosticSnapshots()) {
            var mass = plant.world.diagnosticModel(snapshot.id()).molecularWeights();
            for (var node : snapshot.graph().reservoirs()) {
                if (node.id() != column.vessel() || node.empty()) continue;
                var moles = node.inventory().moles();
                for (int c = 0; c < moles.length; c++) sum += moles[c] * mass[c];
            }
        }
        return sum;
    }

    private double kilograms(List<double[]> accounts) {
        var mass = plant.world.model().molecularWeights();
        double sum = 0;
        for (var n : accounts) for (int c = 0; c < n.length; c++) sum += n[c] * mass[c];
        return sum;
    }

    /** The hydrogen sulfide in the gas that last left the absorber, by moles; NaN while it stands. */
    public double treatedSulfide() {
        var view = absorber == null ? null : plant.world.columnView(plant.position(unit(absorber.tag()).origin()));
        if (view != null) for (var c : view.compositions())
            if (c.kind() == com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind.OFF_GAS && !c.fractions().isEmpty())
                return c.fractions().stream().filter(x -> x.component().equals("HydrogenSulfide")).mapToDouble(x -> x.moleFraction()).sum();
        return Double.NaN;
    }

    /** The absorber in one line: its state, its solvent in and out, kg/s, and what its treated gas holds. */
    String absorbed() {
        var view = plant.world.columnView(plant.position(unit(Objects.requireNonNull(absorber).tag()).origin()));
        return String.format(java.util.Locale.ROOT, "; %s %s %s%s solvent %.3f rich %.3f kg/s, treated gas %.2f ppm H2S", absorber.tag(), view == null ? "stands" : view.phase(),
                view == null ? "" : view.conditions().stream().map(c -> c.condition().name()).toList(), view != null && view.refused() ? " REFUSED " + view.engine() : "", crossing(LoopAbsorber.LEAN), crossing(LoopAbsorber.RICH),
                1e6 * treatedSulfide());
    }

    /** The most a shut relief valve may show, kg/s: a hundredth of the smallest make-up of the three loops is half of it. */
    static final double VENTED_MOST = 1e-3;

    /** What the unit's relief passes at rest: gas a loop is given and does not use. */
    public List<String> ventMisses() {
        return RELIEFS.stream().filter(valves::containsKey).flatMap(r -> vented(Objects.requireNonNull(absorber).unit(), r, passing(valves.get(r).at())).stream()).toList();
    }

    /** A miss where the relief {@code relief} of {@code unit} passes {@code flow} kg/s at rest, or has no reading. */
    static List<String> vented(String unit, String relief, double flow) {
        return flow <= VENTED_MOST ? List.of() : List.of(unit + "'s " + relief + " vents " + flow + " kg/s");
    }

    /** How far a loop's purge at rest may lie from its sheet's rate, as a share of it. */
    static final double PURGE_BAND = .05;

    /** What a report finds of the loop's purge: another rate than its sheet's, which its valve is set to. */
    public List<String> purgeMisses() {
        var valve = valves.get(LoopAbsorber.PURGE);
        return valve == null ? List.of() : purged(Objects.requireNonNull(absorber).unit() + "'s purge", passing(valve.at()), valve.set());
    }

    /** A miss where {@code what} is {@code flow} kg/s and not the sheet's {@code set}, or has no reading. */
    static List<String> purged(String what, double flow, double set) {
        return Math.abs(flow / set - 1) <= PURGE_BAND ? List.of() : List.of(what + " is " + flow + " kg/s for " + set);
    }

    /** The most hydrogen sulfide a treated gas may hold at rest, by moles, and how far its solvent may lie from its set. */
    static final double TREATED_MOST = 10e-6, SOLVENT_BAND = .02;
    /** What an absorber at rest does not show. */
    private static final Set<Condition> AWAY = Set.of(Condition.FEED_SHORT, Condition.NO_POWER, Condition.PASSING, Condition.UNTREATED, Condition.IDLE, Condition.SOLVENT_SHORT, Condition.SOLVE_REFUSED, Condition.FOAMING, Condition.FLOODING, Condition.PRODUCT_FULL);

    /** What a report finds away from the absorber's duty. */
    public List<String> absorberMisses() {
        var out = new ArrayList<String>();
        var view = plant.world.columnView(plant.position(unit(Objects.requireNonNull(absorber).tag()).origin()));
        if (view == null || view.phase() != Phase.RUNNING || view.refused() || view.conditions().stream().anyMatch(c -> AWAY.contains(c.condition())))
            out.add(absorbed().substring(2));
        else if (!(treatedSulfide() <= TREATED_MOST)) out.add(absorber.tag() + "'s treated gas " + 1e6 * treatedSulfide() + " ppm H2S");
        double solvent = crossing(LoopAbsorber.LEAN), asked = absorber.pump().flow();
        if (!(Math.abs(solvent / asked - 1) <= SOLVENT_BAND)) out.add(absorber.tag() + "'s solvent " + solvent + " kg/s for " + asked);
        return out;
    }

    /** What crossed the boundary {@code stream}, kg/s, the mean over its network's last interval: a valve at work moves the flow within one. With no balance booked, the flow its page shows; at a join, what its last pipe passes. */
    public double crossing(String stream) {
        if (joins.containsKey(stream)) return passing(joins.get(stream).pipe());
        long id = tools.id(ends.get(stream));
        if (crossed.isEmpty()) {
            var view = plant.world.view(id);
            return view == null ? 0 : Math.abs(view.massFlow());
        }
        return crossed.values().stream().mapToDouble(rates -> Math.abs(rates.getOrDefault(id, 0.0))).sum();
    }

    /** What crossed the boundary {@code stream} since the first {@link #book}, kg: above 0 into the plant. */
    public double booked(String stream) {
        return total.getOrDefault(tools.id(ends.get(stream)), 0.0);
    }

    /** What the loops' safety valves have let out since the first {@link #book}, kg; 0 for a unit without one. */
    public double relieved() {
        return RELIEFS.stream().filter(ends::containsKey).mapToDouble(r -> -booked(r)).sum();
    }

    /** The reading of line {@code name} at its end: its last pipe that has one, as the pipe at an equipment's nozzle may have none; null before the first. */
    FluidWorldAuthority.@Nullable InstrumentReading reading(String name) {
        for (var at : lines.get(name).reversed()) {
            if (plant.level.getBlockState(at).is(ModBlocks.PIPE_RACK.get())) continue;
            var reading = plant.world.instrumentPipeReading(tools.id(at));
            if (reading != null) return reading;
        }
        return null;
    }

    /** The pressure at the end of line {@code name}, Pa; 0 before its first reading. */
    double linePressure(String name) {
        var reading = reading(name);
        return reading == null ? 0 : reading.pressure();
    }

    /** The temperature of what passes the end of line {@code name}, K; NaN where nothing does. */
    public double temperature(String name) {
        var reading = reading(name);
        return reading == null || !reading.flowing() ? Double.NaN : reading.temperature();
    }

    /** Air cooler {@code tag}'s own control on its outlet's temperature, K, as its page sets it: its louvers and fans hold it. */
    public void cools(String tag, double outlet) {
        for (long id : com.wormzjl.icheme.world.level.block.EquipmentStructure.sideIdentities(plant.level, unit(tag))) {
            var r = plant.world.registrations().get(id);
            if (r == null || r.device().heat() == null) throw new IllegalStateException(tag + " is not registered");
            plant.world.edit(id, r.revision(), r.device().withHeat(r.device().heat().withControl(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, outlet, 0, 1))), r.spec());
        }
    }

    /** What {@code tag}'s drive makes its machine carry, m³/s at suction; 0 while it has none. */
    public double driven(String tag) {
        var driver = plant.world.shafts().driverOf(tools.fluidId(unit(tag)));
        var machine = driver == null ? null : plant.world.shafts().machine(driver.id());
        return machine == null || !Double.isFinite(machine.flow()) ? 0 : machine.flow();
    }

    /** What {@code tag}'s drive gives its machine: rpm and kW, as its page shows them. */
    public String duty(String tag) {
        var driver = plant.world.shafts().driverOf(tools.fluidId(unit(tag)));
        var shown = driver == null ? null : plant.world.shafts().view(driver.id());
        return shown == null ? "no drive" : String.format(java.util.Locale.ROOT, "%.0f rpm %.1f kW %s", shown.driverSpeed(), shown.shaftPower() / 1e3, shown.status());
    }

    private static final Set<Role> PURIFIER_NOZZLES = Set.of(Role.FEED, Role.PRODUCT, Role.REGENERATION_OUTLET);

    /**
     * Why the plant is not joined as drawn, or null: a nozzle with no pipe, a pipe that does not meet its nozzle ({@link
     * PlantBuilder#unjoined}), a pipe of a line that is not joined to the next, or a line or a valve on it that faces against its stream ({@link #backwards}), or a
     * pump's suction that climbs over the vessel it draws from ({@link #trapped}).
     */
    public @Nullable String unjoined() {
        var wrong = new ArrayList<String>();
        units.forEach((tag, vessel) -> {
            for (var p : ShapeRasterizer.ports(vessel.shape())) {
                // A gas purifier works three of its adsorber set's nozzles; the others stay blind.
                if (vessel.shape().kind() == EquipmentShape.Kind.ADSORBER && !PURIFIER_NOZZLES.contains(vessel.shape().nozzles().get(p.nozzle()).role())) continue;
                var at = vessel.origin().offset(p.cell().x() + p.dx(), p.cell().y() + p.dy(), p.cell().z() + p.dz());
                if (!plant.devices.contains(at)) wrong.add(tag + "'s " + vessel.shape().nozzles().get(p.nozzle()).role() + " has no pipe");
            }
        });
        var nozzles = plant.unjoined();
        if (nozzles != null) wrong.add(nozzles);
        unlaid(plant, lines, bores, wrong);
        backwards(wrong);
        trapped(wrong);
        return wrong.isEmpty() ? null : String.join("; ", wrong);
    }

    /**
     * Adds to {@code wrong} each line that does not run as its ends say, from an outlet nozzle or a source to an inlet nozzle or a void, and each valve that does not stand with its outlet along its line.
     * An end left open for the lines between the units says nothing here: they know which way it goes ({@link RackLines#unjoined}).
     */
    private void backwards(List<String> wrong) {
        var takes = new HashMap<BlockPos, Boolean>();
        units.values().forEach(vessel -> {
            for (var p : ShapeRasterizer.ports(vessel.shape())) {
                var in = vessel.shape().nozzles().get(p.nozzle()).role().inlet();
                if (in != null) takes.put(vessel.origin().offset(p.cell().x() + p.dx(), p.cell().y() + p.dy(), p.cell().z() + p.dz()), in);
            }
        });
        ends.values().forEach(at -> {
            boolean sink = plant.level.getBlockState(at).is(ModBlocks.FLUID_VOID.get());
            for (var side : Direction.values()) if (plant.devices.contains(at.relative(side))) takes.put(at.relative(side), sink);
        });
        lines.forEach((name, path) -> {
            if (Boolean.TRUE.equals(takes.get(path.getFirst()))) wrong.add(name + " begins where its stream ends");
            if (Boolean.FALSE.equals(takes.get(path.getLast()))) wrong.add(name + " ends where its stream begins");
            for (int i = 0; i < path.size() - 1; i++) {
                var way = PlantBuilder.toward(path.get(i), path.get(i + 1));
                var device = plant.world.at(plant.position(name, path.get(i))).map(r -> r.device()).orElse(null);
                if (device != null && device.hydraulicKind() == TopologyCompiler.Kind.VALVE && !device.facing().name().equals(way.name()))
                    wrong.add("the valve on " + name + " at " + path.get(i).subtract(plant.base).toShortString() + " gives " + device.facing() + ", its stream goes " + way);
            }
        });
    }

    /**
     * Adds to {@code wrong} each pump whose suction line stands anywhere over the outlet of the vessel it draws from: the way back from the pump, through each tee the line begins at
     * up to its host's own start. The gas over that height stays in the line, and no pump primes itself on it. A line from the unit's edge says nothing here.
     */
    private void trapped(List<String> wrong) {
        var outlets = new HashSet<BlockPos>();
        units.values().forEach(vessel -> {
            for (var p : ShapeRasterizer.ports(vessel.shape())) if (Boolean.FALSE.equals(vessel.shape().nozzles().get(p.nozzle()).role().inlet()))
                outlets.add(vessel.origin().offset(p.cell().x() + p.dx(), p.cell().y() + p.dy(), p.cell().z() + p.dz()));
        });
        units.forEach((tag, vessel) -> {
            if (vessel.shape().kind() != EquipmentShape.Kind.PUMP && vessel.shape().kind() != EquipmentShape.Kind.PLUNGER_PUMP) return;
            var at = CrudeUnitPlant.front(vessel, Role.SUCTION, 0);
            int highest = Integer.MIN_VALUE;
            for (int hops = 0; hops <= lines.size(); hops++) {
                var end = at;
                var line = lines.entrySet().stream().filter(l -> l.getValue().contains(end)).findFirst().orElse(null);
                if (line == null) return;
                for (var cell : line.getValue().subList(0, line.getValue().indexOf(at) + 1)) highest = Math.max(highest, cell.getY());
                var start = line.getValue().getFirst();
                if (outlets.contains(start)) {
                    if (highest > start.getY()) wrong.add(tag + "'s suction climbs " + (highest - start.getY()) + " blocks over the outlet it draws from, at " + start.subtract(plant.base).toShortString() + ", and keeps its gas");
                    return;
                }
                at = tees.stream().filter(t -> t.distManhattan(start) == 1 && !line.getValue().contains(t)).findFirst().orElse(null);
                if (at == null) return;
            }
        });
    }

    /** Adds to {@code wrong} where the pipes of {@code lines} do not stand at their {@code bores}, each joined to the one before it. */
    static void unlaid(PlantBuilder plant, Map<String, List<BlockPos>> lines, Map<String, Double> bores, List<String> wrong) {
        lines.forEach((name, path) -> {
            for (int i = 0; i < path.size(); i++) {
                var r = plant.world.at(plant.position(name, path.get(i))).orElse(null);
                if (r == null) wrong.add(name + " has no pipe at " + path.get(i).toShortString());
                else if (r.device().geometry().diameter() != bores.get(name)) wrong.add(name + " is " + r.device().geometry().diameter() + " m at " + path.get(i).toShortString());
                else if (i > 0 && (r.device().joints() & 1 << PlantBuilder.toward(path.get(i), path.get(i - 1)).ordinal()) == 0) wrong.add(name + " is open at " + path.get(i).toShortString());
            }
        });
    }

    /** What instrument host {@code tag}'s vessel is, 0 while none is bound. */
    public long vessel(String tag) {
        var host = InstrumentHosts.at(plant.level, unit(tag).controller());
        return host == null ? 0 : host.identity();
    }
}
