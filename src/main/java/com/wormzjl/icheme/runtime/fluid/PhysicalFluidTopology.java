package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.*;

/** Pure adapter from registered block identities to scientific islands; never reads chunks or block entities. */
public final class PhysicalFluidTopology {
    private PhysicalFluidTopology() {}
    public enum Direction {
        DOWN(0,-1,0),UP(0,1,0),NORTH(0,0,-1),SOUTH(0,0,1),WEST(-1,0,0),EAST(1,0,0);
        final int x,y,z;
        Direction(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
    }
    /**
     * A device's place: its block, and for a pipe in a rack its lane (batch 2026-10-26-pipe-laying-system, plan 5.1): 0
     * for the block itself, else one more than the lane's option in its cell (RACK_LAYERS_PLAN I1:
     * a tier lane's first position and side level, a crossing level, or a shared tier). Lanes in one rack cell take different options, so
     * each has its own place.
     */
    public record Position(String dimension,int x,int y,int z,int lane) {
        public Position(String dimension,int x,int y,int z){this(dimension,x,y,z,0);}
        public Position {Objects.requireNonNull(dimension);if(dimension.isBlank())throw new IllegalArgumentException("Missing dimension");if(lane!=0&&lane!=PORT_LANE&&!RackGeometry.isRackLane(lane))throw new IllegalArgumentException("Invalid rack lane "+lane);}
        Position offset(Direction d){return new Position(dimension,Math.addExact(x,d.x),Math.addExact(y,d.y),Math.addExact(z,d.z),lane);}
        public Position withLane(int value){return value==lane?this:new Position(dimension,x,y,z,value);}
    }
    /** A rack lane's places (options) in its cell, and its widest width in positions (RACK_LAYERS_PLAN, RD10). */
    public static final int RACK_PLACES=RackGeometry.PLACES,RACK_WIDTH=4;
    /**
     * The saved place of a running column's port in its cell (batch 2026-10-28-column-operation, plan 4.2): 15,
     * one past the original rack lanes. A port stands in the cell inside a boundary valve, beside the suspended device there, and meets the valve
     * alone ({@link #across}).
     */
    public static final int PORT_LANE=RackGeometry.PORT_LANE;
    /** Whether a rack lane of number lane (option + 1) may be slots positions wide: a tier lane within its four positions, a crossing one wide. */
    public static boolean laneFits(int lane,int slots) {
        if (!RackGeometry.isRackLane(lane)) return false;
        if (RackGeometry.seamSide(lane - 1) >= 0) return slots == 5 || slots == 6;
        return slots >= 1 && slots <= RACK_WIDTH && (lane <= 12 ? (lane - 1) % 4 + slots <= 4 : slots == 1);
    }
    /** A reservoir's phase outlet, a mover's explicitly directed process connection, or a heat side's inlet or outlet. Stable checkpoint codes. */
    public enum ConnectionRole {
        VESSEL(0),SUCTION(1),DISCHARGE(2),INLET(3),OUTLET(4),
        /** A vessel's blanket gas port (batch 2026-11-11-gas-blanketing): the run into it carries the vessel's gas blanketing valve. */
        BLANKET(5),
        /** A vessel's relief port (batch 2026-11-11-gas-blanketing, the pressure safety valve): the run out of it carries the
         * vessel's pressure safety valve, stated from the vessel; with nothing piped to it, a stub to the atmosphere does. */
        RELIEF(6);
        private final int code;
        ConnectionRole(int code){this.code=code;}
        public int code(){return code;}
        public static ConnectionRole fromCode(int code){return switch(code){case 0->VESSEL;case 1->SUCTION;case 2->DISCHARGE;case 3->INLET;case 4->OUTLET;case 5->BLANKET;case 6->RELIEF;default->throw new IllegalArgumentException("Unknown connection role "+code);};}
    }
    /** A multi-cell device's nozzle: the face of {@code cell} where a pipe meets it, its phase class and connection role. */
    public record Port(Position cell,Direction face,PassiveNetwork.PhasePort port,ConnectionRole role) {
        public Port(Position cell,Direction face,PassiveNetwork.PhasePort port){this(cell,face,port,ConnectionRole.VESSEL);}
        public Port{Objects.requireNonNull(cell);Objects.requireNonNull(face);Objects.requireNonNull(port);Objects.requireNonNull(role);}
    }
    /** Where a device meets the next block: one of its cells and the direction out of it. */
    public record Contact(Position cell,Direction direction) {}
    /** An installed pipe cutoff. Codes are part of the checkpoint, independent of enum ordering. */
    public enum Cutoff {
        NONE(0),OPEN(1),CLOSED(2),CHECK(3);
        private final int code;
        Cutoff(int code){this.code=code;}
        public int code(){return code;}
        public Cutoff toggled(){return switch(this){case OPEN->CLOSED;case CLOSED->OPEN;case CHECK->CHECK;case NONE->throw new IllegalStateException("No pipe cutoff installed");};}
        public static Cutoff fromCode(int code){return switch(code){case 0->NONE;case 1->OPEN;case 2->CLOSED;case 3->CHECK;default->throw new IllegalArgumentException("Unknown pipe cutoff "+code);};}
    }
    /**
     * Whether a check valve is a unit boundary (batch 2026-12-25-amine-absorption; the owner: "Builder marks it"), as its builder marks it on its page. {@code NONE}, the behaviour
     * before the field existed: it stands in one network, solved in the step. {@code MARKED}: it parts its line there ({@link CheckCut}). {@code JOINING}: its mark was
     * taken off and it still parts: it takes nothing more, passes what stands in it on, and is {@code NONE} once it holds nothing ({@link CheckCut#join}). Saved by name.
     */
    public enum UnitBoundary { NONE, MARKED, JOINING }
    public static FlowControl.Mover defaultMover(TopologyCompiler.Kind kind){return switch(kind){case PUMP->new FlowControl.Pump(.01,500000);case COMPRESSOR->new FlowControl.Compressor(.05,3);default->throw new IllegalArgumentException("Not a mover");};}
    /** The most ports a vessel registers. */
    public static final int MAXIMUM_PORTS=64;
    /** Every face, in {@link Direction} order: the joints of a hand-placed pipe and of every device that is not a laid pipe. */
    public static final int ALL_FACES=63;
    /**
     * A registered device. One block occupies {@code position} and meets its neighbours through its faces; a vessel with
     * {@code ports} occupies its node cell {@code position} (where its level head is measured from, its lowest inside
     * cell, or a mover's suction cell) and its ports' cells, and meets pipes only at its ports.
     *
     * <p>{@code joints} (batch 2026-10-26-pipe-laying-system): the faces, a bit per {@link Direction} ordinal, a pipe may
     * connect through. A laid pipe has the faces its path uses, so a line laid beside another does not join it; every other
     * device has {@link #ALL_FACES}, the behaviour before the field existed.</p>
     *
     * <p>{@code slots}: a rack lane's width in positions; 0 for every other device. A lane is a plain laid pipe with at most
     * two joints: a rack carries no junction, fitting or gauge (plan 5.2). {@code points}: where a lane meets each of its
     * joint faces, ten bits per face as the transition pipes' offsets pack them (two signed five-bit steps of 1/32 m along
     * the face's in-plane axes); 0 for every other device. Two lanes in neighbouring cells meet where their points on the
     * shared face coincide (RACK_LAYERS_PLAN I2), whatever their racks' facings.</p>
     *
     * <p>{@code held} (batch 2026-11-03-save-corruption, decision S11): the registry could not place the device's block,
     * because another block stands in its cell. It keeps what it holds and joins nothing, as built or not, until the
     * re-alignment places it and releases it. Holding is state: it is saved in the topology unit's state section, never
     * in its facts, and a load from facts releases it until its chunk is re-aligned.</p>
     *
     * <p>{@code unitBoundary}: a check valve's mark ({@link UnitBoundary}), {@code NONE} for every other device.</p>
     */
    public record Device(long id,Position position,TopologyCompiler.Kind kind,Direction facing,
                         PipeResistance.Geometry geometry,FlowControl control,List<Port> ports,boolean generatorEnabled,Cutoff cutoff,boolean inlineFilter,int joints,int slots,long points,HeatUnit heat,
                         long suspendedBy,boolean held,UnitBoundary unitBoundary) {
        /**
         * A device built from the six fields every device states; each other field keeps its default unless set: no ports,
         * a generator switched on (an authoring convenience: world placement switches a generator off explicitly), no
         * cutoff, no inline filter, every face a joint ({@link #ALL_FACES}), no rack lane (0 slots, 0 points), no heat unit
         * (every kind but {@link TopologyCompiler.Kind#HEAT_SIDE}, a burner, a kettle's shell and a still's pot), no running
         * column holding it ({@code suspendedBy} 0), placed ({@code held} false) and no unit boundary. The facts codec states every field and
         * uses the canonical constructor.
         */
        public static Builder builder(long id,Position position,TopologyCompiler.Kind kind,Direction facing,PipeResistance.Geometry geometry,FlowControl control) {
            return new Builder(id,position,kind,facing,geometry,control);
        }
        /** {@link #build} calls the canonical constructor once, so a device is checked whole, never field by field. */
        public static final class Builder {
            private final long id;private final Position position;private final TopologyCompiler.Kind kind;private final Direction facing;
            private final PipeResistance.Geometry geometry;private final FlowControl control;
            private List<Port> ports=List.of();private boolean generatorEnabled=true;private Cutoff cutoff=Cutoff.NONE;private boolean inlineFilter;
            private int joints=ALL_FACES,slots;private long points;private HeatUnit heat;private long suspendedBy;private boolean held;private UnitBoundary unitBoundary=UnitBoundary.NONE;
            private Builder(long id,Position position,TopologyCompiler.Kind kind,Direction facing,PipeResistance.Geometry geometry,FlowControl control) {
                this.id=id;this.position=position;this.kind=kind;this.facing=facing;this.geometry=geometry;this.control=control;
            }
            public Builder ports(List<Port> value){ports=value;return this;}
            public Builder generatorEnabled(boolean value){generatorEnabled=value;return this;}
            public Builder cutoff(Cutoff value){cutoff=value;return this;}
            public Builder inlineFilter(boolean value){inlineFilter=value;return this;}
            public Builder joints(int value){joints=value;return this;}
            public Builder slots(int value){slots=value;return this;}
            public Builder points(long value){points=value;return this;}
            public Builder heat(HeatUnit value){heat=value;return this;}
            public Builder suspendedBy(long value){suspendedBy=value;return this;}
            public Builder held(boolean value){held=value;return this;}
            public Builder unitBoundary(UnitBoundary value){unitBoundary=value;return this;}
            public Device build(){return new Device(id,position,kind,facing,geometry,control,ports,generatorEnabled,cutoff,inlineFilter,joints,slots,points,heat,suspendedBy,held,unitBoundary);}
        }
        public Device {
            if(id<=0)throw new IllegalArgumentException("Physical identities must be positive");
            Objects.requireNonNull(position);Objects.requireNonNull(kind);Objects.requireNonNull(facing);Objects.requireNonNull(geometry);Objects.requireNonNull(control);
            Objects.requireNonNull(cutoff);
            if(Objects.requireNonNull(unitBoundary)!=UnitBoundary.NONE&&cutoff!=Cutoff.CHECK)throw new IllegalArgumentException("Only a check valve is a unit boundary");
            if((joints&~ALL_FACES)!=0)throw new IllegalArgumentException("Invalid pipe joints "+joints);
            // A diverter valve (batch 2026-11-09-batch-distiller) joins its inlet and the one outlet it is set to.
            if(kind==TopologyCompiler.Kind.DIVERTER_VALVE&&(!ports.isEmpty()||diverterOutlet(facing,joints)<0))throw new IllegalArgumentException("A diverter valve joins its inlet and one of its outlets");
            if(joints!=ALL_FACES&&kind!=TopologyCompiler.Kind.DIVERTER_VALVE&&(kind!=TopologyCompiler.Kind.PIPE||!ports.isEmpty()))throw new IllegalArgumentException("Only a laid pipe has explicit joints");
            boolean onPortLane=position.lane()==PORT_LANE;
            // A fired heater's burners own the receiver behind the FUEL port. Older saves register the firebox void.
            boolean burner=heat!=null&&(kind==TopologyCompiler.Kind.VOID||heat.side()==HeatSides.Side.BURNER);
            if(burner&&((kind!=TopologyCompiler.Kind.VOID&&kind!=TopologyCompiler.Kind.RESERVOIR)
                    ||heat.unit()!=HeatSides.Unit.FIRED_HEATER||heat.side()!=HeatSides.Side.BURNER
                    ||heat.partner()==0||heat.partner()==id||!(control instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.BURNER)
                    ||onPortLane||ports.size()!=1||ports.getFirst().port!=PassiveNetwork.PhasePort.BULK||ports.getFirst().role!=ConnectionRole.VESSEL))
                throw new IllegalArgumentException("A fired heater's burner requires one bulk fuel port, a fuel valve and its radiant coil");
            // A flare's tip (batch 2026-11-09-flare-stack): a void behind its gas inlet, its tip's valve its control.
            boolean flare=kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.ControlValve tip&&tip.source()==FlowControl.ValveSource.FLARE;
            if(flare&&(onPortLane||ports.size()!=1||ports.getFirst().port!=PassiveNetwork.PhasePort.BULK||ports.getFirst().role!=ConnectionRole.VESSEL))
                throw new IllegalArgumentException("A flare is a void with one bulk port and its tip limit");
            // A batch still's outlet (batch 2026-11-09-batch-distiller): a generator at its distillate or vent nozzle, its outlet
            // valve its control, on the run out of it.
            boolean outlet=kind==TopologyCompiler.Kind.GENERATOR&&heat==null&&control instanceof FlowControl.ControlValve out&&out.source()==FlowControl.ValveSource.STILL;
            if(outlet&&(onPortLane||ports.size()!=1||ports.getFirst().port!=PassiveNetwork.PhasePort.BULK||ports.getFirst().role!=ConnectionRole.VESSEL))
                throw new IllegalArgumentException("A still's outlet is a generator with one bulk port and its outlet valve");
            // A liquid-fired still's burners: a void behind its FUEL port, the still's fuel valve its control.
            boolean fired=kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.ControlValve fuel&&fuel.source()==FlowControl.ValveSource.STILL;
            if(fired&&(onPortLane||ports.size()!=1||ports.getFirst().port!=PassiveNetwork.PhasePort.BULK||ports.getFirst().role!=ConnectionRole.VESSEL))
                throw new IllegalArgumentException("A still's burners are a void with one bulk port and its fuel valve");
            // A chimney's tip (batch 2026-11-10-chimney): a passive void at the stack's top cell with one bulk port at its gas
            // inlet; its geometry is the stack, the run into it carries it (its column, friction and exit loss).
            boolean chimney=kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.Passive&&!onPortLane&&ports.size()==1;
            if(chimney&&(ports.getFirst().port!=PassiveNetwork.PhasePort.BULK||ports.getFirst().role!=ConnectionRole.VESSEL||ports.getFirst().cell.y()>position.y()))
                throw new IllegalArgumentException("A chimney is a void at its stack's top with one bulk port at or below it");
            // A prime mover's fuel void (batch 2026-11-10-prime-movers): a void behind its FUEL port at its combustor's
            // pressure, its fuel valve its control.
            boolean engine=kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.ControlValve fuelled&&fuelled.source()==FlowControl.ValveSource.ENGINE;
            if(engine&&(onPortLane||ports.size()!=1||ports.getFirst().port!=PassiveNetwork.PhasePort.BULK||ports.getFirst().role!=ConnectionRole.VESSEL))
                throw new IllegalArgumentException("A prime mover's fuel void has one bulk port and its fuel valve");
            // A fluid converter's port (batch 2026-11-12-fluid-conversion): its drain void or its fill generator in the port lane
            // of a cell of its vessel, meeting the vessel through one inside contact, the converter's valve its control; or a
            // liquid hopper (batch 2026-11-15-fluid-interfaces, W4): its fill generator alone, one block with no ports.
            boolean converter=(kind==TopologyCompiler.Kind.VOID||kind==TopologyCompiler.Kind.GENERATOR)&&heat==null&&control instanceof FlowControl.ControlValve conv&&conv.source()==FlowControl.ValveSource.CONVERTER;
            if(converter&&!onPortLane&&!(kind==TopologyCompiler.Kind.GENERATOR&&ports.isEmpty()&&position.lane()==0))throw new IllegalArgumentException("A converter's port stands in its vessel's port lane");
            boolean sink=(burner&&kind==TopologyCompiler.Kind.VOID)||flare||outlet||fired||chimney||engine;
            if(position.lane()==0||onPortLane?slots!=0||points!=0:!laneFits(position.lane(),slots)||(points>>>60)!=0)throw new IllegalArgumentException("Invalid rack lane "+position.lane()+" of "+slots+" positions");
            int seamSide = position.lane() > 0 ? RackGeometry.seamSide(position.lane() - 1) : -1;
            if (seamSide >= 0) {
                int axis = seamSide == Direction.NORTH.ordinal() ? Direction.WEST.ordinal() : Direction.NORTH.ordinal();
                int arms = 3 << axis;
                if (kind != TopologyCompiler.Kind.PIPE || !ports.isEmpty() || (joints & ~arms) != 0 || (arms & 1 << facing.ordinal()) == 0
                        || geometry.diameter() > PipeSizes.MAX_LINE_BORE || slots != RackGeometry.width(PipeSizes.drawn(geometry.diameter())))
                    throw new IllegalArgumentException("A shared rack tier takes one straight fluid pipe");
            }
            if(suspendedBy<0||onPortLane&&suspendedBy!=0)throw new IllegalArgumentException("Invalid column suspension");
            // A column's gas space (batch 2026-12-25-amine-absorption, ABSORBER_GAS_SIDE_PLAN.md section 5): the closed vessel its trays' gas passes, on the port lane, its gas
            // nozzle at its node and its top nozzle, each inside its boundary valve. It is held while its column is stopped.
            boolean gasSpace=onPortLane&&kind==TopologyCompiler.Kind.RESERVOIR;
            if(gasSpace&&(heat!=null||ports.size()!=2||!ports.getFirst().cell.equals(position)||ports.getFirst().port!=PassiveNetwork.PhasePort.BULK||ports.getLast().port!=PassiveNetwork.PhasePort.VAPOR
                    ||ports.getLast().cell.lane()!=PORT_LANE||ports.getLast().cell.equals(position)||ports.stream().anyMatch(p->p.role!=ConnectionRole.VESSEL)))
                throw new IllegalArgumentException("A column's gas space is a vessel with its gas nozzle at its own cell and its top nozzle at another");
            if(held&&onPortLane&&!gasSpace)throw new IllegalArgumentException("A column's port has no block to hold");
            // A column's port (plan 4.2): a void or a generator meeting its valve through one face of its own cell.
            if((onPortLane&&!gasSpace)!=(TopologyCompiler.fixed(kind)&&!ports.isEmpty()&&!sink)
                    ||onPortLane&&!gasSpace&&(ports.size()!=1||!ports.getFirst().cell.equals(position)||ports.getFirst().port!=PassiveNetwork.PhasePort.BULK||ports.getFirst().role!=ConnectionRole.VESSEL))
                throw new IllegalArgumentException("A column port is a void or a generator with one port at its own cell, and only a port has ports of that kind");
            if(slots>0&&(joints==ALL_FACES||Integer.bitCount(joints)>2||cutoff!=Cutoff.NONE||inlineFilter||!(control instanceof FlowControl.Passive)))
                throw new IllegalArgumentException("A rack lane is a plain laid pipe with at most two joints");
            if(inlineFilter&&(kind!=TopologyCompiler.Kind.PIPE||cutoff!=Cutoff.NONE||!(control instanceof FlowControl.Passive)))throw new IllegalArgumentException("Invalid pipe filter accessory");
            if(kind!=TopologyCompiler.Kind.PIPE&&cutoff!=Cutoff.NONE)throw new IllegalArgumentException("Only a pipe has a cutoff accessory");
            boolean valid=switch(kind) {case PUMP->control instanceof FlowControl.Mover mover&&mover.liquid();case COMPRESSOR->control instanceof FlowControl.Mover mover&&!mover.liquid();case VALVE->control instanceof FlowControl.Valve&&!(control instanceof FlowControl.Turbine);case TURBINE->control instanceof FlowControl.Turbine;case EJECTOR->control instanceof FlowControl.Ejector;case PIPE->control instanceof FlowControl.Passive||control instanceof FlowControl.Valve&&!(control instanceof FlowControl.Turbine)||control instanceof FlowControl.Mover;case VOID->burner||flare||fired||engine||converter||control instanceof FlowControl.Passive;case GENERATOR->outlet||converter||control instanceof FlowControl.Passive;case RESERVOIR->burner||control instanceof FlowControl.Passive;default->control instanceof FlowControl.Passive;};
            if(control instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.BURNER&&!burner)throw new IllegalArgumentException("Only a burner has a burner's fuel valve");
            if(control instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.FLARE&&!flare)throw new IllegalArgumentException("Only a flare has a flare's tip limit");
            if(control instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.ENGINE&&!engine)throw new IllegalArgumentException("Only a prime mover's fuel void has its fuel valve");
            if(control instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.STILL&&!outlet&&!fired)throw new IllegalArgumentException("Only a still's outlet or burners have a still's valve");
            if(control instanceof FlowControl.ControlValve valve&&valve.source()==FlowControl.ValveSource.CONVERTER&&!converter)throw new IllegalArgumentException("Only a converter's port has a converter's valve");
            if(!valid)throw new IllegalArgumentException("Device/control mismatch");
            if(control instanceof FlowControl.Valve&&cutoff!=Cutoff.NONE)throw new IllegalArgumentException("A pressure valve cannot carry a cutoff accessory");
            if(kind==TopologyCompiler.Kind.PIPE&&control instanceof FlowControl.Mover&&(cutoff!=Cutoff.NONE||facing.y!=0))throw new IllegalArgumentException("An inline mover needs a horizontal pipe without a cutoff");
            if(kind!=TopologyCompiler.Kind.GENERATOR&&!generatorEnabled)throw new IllegalArgumentException("Only a generator has a source switch");
            ports=List.copyOf(ports);
            // The one-block pump and compressor are gone (batch 2026-10-28-old-mover-removal): a mover is either constructed,
            // with ports, or in-line, a pipe carrying its control.
            if(ports.isEmpty()&&kind==TopologyCompiler.Kind.TURBINE)throw new IllegalArgumentException("A steam turbine is a constructed machine with ports");
            if(ports.isEmpty()&&kind==TopologyCompiler.Kind.EJECTOR)throw new IllegalArgumentException("A steam ejector is a constructed unit with ports");
            if(ports.isEmpty()&&(kind==TopologyCompiler.Kind.PUMP||kind==TopologyCompiler.Kind.COMPRESSOR))throw new IllegalArgumentException("A pump or compressor without ports is an in-line mover: a pipe carrying its control");
            if(ports.isEmpty()&&control instanceof FlowControl.Mover mover&&!mover.enabled())throw new IllegalArgumentException("Only constructed movers have a power switch");
            if(ports.size()>MAXIMUM_PORTS)throw new IllegalArgumentException("Too many device ports: "+ports.size());
            var seen=new HashSet<Contact>();
            int suction=0,discharge=0;
            // A kettle's shell is a reservoir whose heat unit names its tube side (batch 2026-10-27-heat-exchanger-design, W7).
            // A batch still's pot (batch 2026-11-09-batch-distiller) is a reservoir whose heat unit is its fired pot, partnered with nothing.
            boolean pool=kind==TopologyCompiler.Kind.RESERVOIR&&heat!=null&&!burner;
            boolean pot=pool&&heat.unit()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.STILL&&heat.side()==com.wormzjl.icheme.science.equipment.HeatSides.Side.POT&&heat.partner()==0;
            if(pool&&!pot&&(heat.unit()!=com.wormzjl.icheme.science.equipment.HeatSides.Unit.KETTLE||heat.side()!=com.wormzjl.icheme.science.equipment.HeatSides.Side.SHELL||heat.partner()==0||heat.partner()==id))
                throw new IllegalArgumentException("A reservoir's heat unit is a kettle's shell, partnered with its tubes, or a still's pot");
            if(heat!=null&&heat.side()==com.wormzjl.icheme.science.equipment.HeatSides.Side.POT&&!pot)throw new IllegalArgumentException("A still's pot side is a reservoir");
            if(!pool&&!burner&&(kind==TopologyCompiler.Kind.HEAT_SIDE)!=(heat!=null))throw new IllegalArgumentException("A heat side, and only a heat side or a kettle's shell, carries a heat unit");
            if(kind==TopologyCompiler.Kind.HEAT_SIDE&&heat.unit()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.KETTLE&&heat.side()!=com.wormzjl.icheme.science.equipment.HeatSides.Side.TUBE)
                throw new IllegalArgumentException("A kettle's heat side is its tubes");
            if(kind==TopologyCompiler.Kind.HEAT_SIDE) {
                // A side's node is its first inlet's cell, as a mover's is its suction cell (batch 2026-10-27-heat-exchanger-design).
                int inlets=0,outlets=0;
                for(var port:ports) {
                    if(!port.cell.dimension().equals(position.dimension())||!seen.add(new Contact(port.cell,port.face))||port.port!=PassiveNetwork.PhasePort.BULK)throw new IllegalArgumentException("Invalid heat side port");
                    switch(port.role){case INLET->{if(inlets++==0&&!port.cell.equals(position))throw new IllegalArgumentException("A heat side's node must be its first inlet's cell");}case OUTLET->outlets++;default->throw new IllegalArgumentException("A heat side needs inlet and outlet ports");}
                }
                if(inlets==0||outlets==0)throw new IllegalArgumentException("A heat side needs an inlet and an outlet");
                if(heat.partner()==id)throw new IllegalArgumentException("A heat side cannot be its own partner");
            } else for(var port:ports) {
                if(!port.cell.dimension().equals(position.dimension())||!seen.add(new Contact(port.cell,port.face)))throw new IllegalArgumentException("Invalid device port");
                if(port.role==ConnectionRole.INLET&&kind!=TopologyCompiler.Kind.EJECTOR||port.role==ConnectionRole.OUTLET)throw new IllegalArgumentException("Only a heat side has inlet and outlet ports, and an ejector its motive inlet");
                if(kind==TopologyCompiler.Kind.EJECTOR) {
                    // A steam ejector (batch 2026-11-10-steam-ejector-flow): its suction at its node, its motive inlet, its discharge.
                    if(port.port!=PassiveNetwork.PhasePort.BULK)throw new IllegalArgumentException("An ejector needs bulk ports");
                    switch(port.role) {
                        case SUCTION->{suction++;if(!port.cell.equals(position))throw new IllegalArgumentException("An ejector's node must be its suction cell");}
                        case DISCHARGE->discharge++;
                        case INLET->{}
                        default->throw new IllegalArgumentException("An ejector needs suction, motive and discharge ports");
                    }
                } else if(kind==TopologyCompiler.Kind.RESERVOIR) {
                    if(port.role!=ConnectionRole.VESSEL&&port.role!=ConnectionRole.BLANKET&&port.role!=ConnectionRole.RELIEF)throw new IllegalArgumentException("A reservoir needs vessel ports");
                    if(port.role==ConnectionRole.RELIEF&&(port.port!=PassiveNetwork.PhasePort.VAPOR||ports.stream().filter(p->p.role==ConnectionRole.RELIEF).count()>1))throw new IllegalArgumentException("A vessel has one relief port, on its vapour space");
                    if(port.role==ConnectionRole.BLANKET&&(port.port!=PassiveNetwork.PhasePort.VAPOR||ports.stream().filter(p->p.role==ConnectionRole.BLANKET).count()>1))throw new IllegalArgumentException("A vessel has one blanket gas port, on its vapour space");
                } else if(kind==TopologyCompiler.Kind.PUMP||kind==TopologyCompiler.Kind.COMPRESSOR||kind==TopologyCompiler.Kind.TURBINE) {
                    if(port.port!=PassiveNetwork.PhasePort.BULK)throw new IllegalArgumentException("A mover needs bulk ports");
                    switch(port.role) {
                        case SUCTION->{suction++;if(!port.cell.equals(position))throw new IllegalArgumentException("A mover's node must be its suction cell");}
                        case DISCHARGE->discharge++;
                        case VESSEL->throw new IllegalArgumentException("A mover needs suction and discharge ports");
                    }
                } else if(!onPortLane&&!sink)throw new IllegalArgumentException("Only reservoirs, pumps, compressors, heat sides, burners, flares and column ports have ports");
            }
            if(kind==TopologyCompiler.Kind.EJECTOR&&(ports.size()!=3||suction!=1||discharge!=1))throw new IllegalArgumentException("An ejector needs exactly one suction, one motive and one discharge port");
            if(!ports.isEmpty()&&kind!=TopologyCompiler.Kind.RESERVOIR&&kind!=TopologyCompiler.Kind.HEAT_SIDE&&kind!=TopologyCompiler.Kind.EJECTOR&&!onPortLane&&!sink&&(ports.size()!=2||suction!=1||discharge!=1))
                throw new IllegalArgumentException("A mover needs exactly one suction and one discharge port");
        }
        boolean boundary(){return kind==TopologyCompiler.Kind.RESERVOIR||kind==TopologyCompiler.Kind.GENERATOR||kind==TopologyCompiler.Kind.VOID;}
        /** A fired heater's burner registration, including the firebox void used in older saves. */
        public boolean burner(){return heat!=null&&heat.side()==HeatSides.Side.BURNER;}
        /** The burner registration that owns finite fuel inventory. */
        public boolean bufferedBurner(){return kind==TopologyCompiler.Kind.RESERVOIR&&burner();}
        /** Whether this is a flare's tip (batch 2026-11-09-flare-stack): the run into it carries its tip limit. */
        public boolean flare(){return kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.ControlValve v&&v.source()==FlowControl.ValveSource.FLARE;}
        /** Whether this is a chimney's tip (batch 2026-11-10-chimney): the run into it carries its stack, {@link #geometry}. */
        public boolean chimney(){return kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.Passive&&position.lane()!=PORT_LANE&&ports.size()==1;}
        /** A sink open to the atmosphere (C1 B): a flare's or a chimney's tip, at {@code PhaseLayout.atmosphere} of its own height. */
        public boolean atmospheric(){return flare()||chimney();}
        /** Whether this fixed boundary's built-in valve sits on the run into it. */
        public boolean valvedSink(){return (kind==TopologyCompiler.Kind.VOID&&burner())||flare()||stillBurners()||engineFuel()||converterDrain();}
        /** Whether this is a fluid converter's drain (batch 2026-11-12-fluid-conversion): the run into it carries its valve. */
        public boolean converterDrain(){return kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.ControlValve v&&v.source()==FlowControl.ValveSource.CONVERTER;}
        /** Whether this is a fluid converter's fill (batch 2026-11-12-fluid-conversion): the run out of it carries its valve. */
        public boolean converterFill(){return kind==TopologyCompiler.Kind.GENERATOR&&heat==null&&control instanceof FlowControl.ControlValve v&&v.source()==FlowControl.ValveSource.CONVERTER;}
        /** Whether this is a prime mover's fuel void (batch 2026-11-10-prime-movers): the run into it carries its fuel valve. */
        public boolean engineFuel(){return kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.ControlValve v&&v.source()==FlowControl.ValveSource.ENGINE;}
        /** Whether this is a liquid-fired still's burners (batch 2026-11-09-batch-distiller, W4): the run into it carries the still's fuel valve. */
        public boolean stillBurners(){return kind==TopologyCompiler.Kind.VOID&&heat==null&&control instanceof FlowControl.ControlValve v&&v.source()==FlowControl.ValveSource.STILL;}
        /** Whether this is a batch still's outlet (batch 2026-11-09-batch-distiller): the run out of it carries its outlet valve. */
        public boolean stillOutlet(){return kind==TopologyCompiler.Kind.GENERATOR&&heat==null&&control instanceof FlowControl.ControlValve v&&v.source()==FlowControl.ValveSource.STILL;}
        /** Whether this is a batch still's fired pot (batch 2026-11-09-batch-distiller). */
        public boolean stillPot(){return kind==TopologyCompiler.Kind.RESERVOIR&&heat!=null&&heat.unit()==com.wormzjl.icheme.science.equipment.HeatSides.Unit.STILL;}
        /** Includes an installed filter without changing the mechanical host identity. */
        public boolean filter(){return inlineFilter||kind==TopologyCompiler.Kind.FILTER;}
        /** Whether it parts the networks at its own cell: a pipe with a check valve marked a unit boundary ({@link CheckCut}). It is no node of either; it belongs to both. */
        public boolean parts(){return unitBoundary!=UnitBoundary.NONE;}
        /** This check valve with mark {@code value}. */
        public Device withUnitBoundary(UnitBoundary value){return new Device(id,position,kind,facing,geometry,control,ports,generatorEnabled,cutoff,inlineFilter,joints,slots,points,heat,suspendedBy,held,value);}
        /** Mechanical pipes compile through the existing valve or filter law when fitted. */
        public TopologyCompiler.Kind hydraulicKind(){
            if(inlineFilter)return TopologyCompiler.Kind.FILTER;
            // A diverter valve is a pipe through its open pair: its other outlets are shut faces.
            if(kind==TopologyCompiler.Kind.DIVERTER_VALVE)return TopologyCompiler.Kind.PIPE;
            if(kind==TopologyCompiler.Kind.PIPE)return switch(control){case FlowControl.Mover m->m.liquid()?TopologyCompiler.Kind.PUMP:TopologyCompiler.Kind.COMPRESSOR;case FlowControl.Valve v->TopologyCompiler.Kind.VALVE;default->kind;};
            return kind;
        }
        boolean actuator(){var hydraulic=hydraulicKind();return hydraulic==TopologyCompiler.Kind.PUMP||hydraulic==TopologyCompiler.Kind.COMPRESSOR||hydraulic==TopologyCompiler.Kind.VALVE||hydraulic==TopologyCompiler.Kind.TURBINE;}
        /** Copy edits preserve accessories, ports and the independent generator switch. */
        public Device withGeometry(PipeResistance.Geometry value){
            var changed=control;
            if(kind==TopologyCompiler.Kind.PIPE&&control instanceof FlowControl.Machine m&&value.diameter()!=geometry.diameter()) {
                var fixed=com.wormzjl.icheme.science.fluid.network.InlineMovers.design(value.diameter(),m.liquid());changed=new FlowControl.Machine(fixed.law(),1,m.enabled());
            }
            return new Device(id,position,kind,facing,value,changed,ports,generatorEnabled,cutoff,inlineFilter,joints,slots,points,heat,suspendedBy,held,unitBoundary);
        }
        public Device withFacing(Direction value){return new Device(id,position,kind,value,geometry,control,ports,generatorEnabled,cutoff,inlineFilter,joints,slots,points,heat,suspendedBy,held,unitBoundary);}
        public Device withControl(FlowControl value){return new Device(id,position,kind,facing,geometry,value,ports,generatorEnabled,cutoff,inlineFilter,joints,slots,points,heat,suspendedBy,held,unitBoundary);}
        public Device withCutoff(Direction axis,Cutoff value){return new Device(id,position,kind,axis,geometry,control,ports,generatorEnabled,value,inlineFilter,joints,slots,points,heat,suspendedBy,held,value==Cutoff.CHECK?unitBoundary:UnitBoundary.NONE);}
        public Device withInlineFilter(Direction axis,boolean installed){return new Device(id,position,kind,axis,geometry,control,ports,generatorEnabled,cutoff,installed,joints,slots,points,heat,suspendedBy,held,unitBoundary);}
        /** The same device standing at {@code value} with {@code nozzles}: a layout refresh rebuilding a vessel or a machine (decision D7). */
        public Device withPlacement(Position value,List<Port> nozzles){return new Device(id,value,kind,facing,geometry,control,nozzles,generatorEnabled,cutoff,inlineFilter,joints,slots,points,heat,suspendedBy,held,unitBoundary);}
        /** The same pipe with another joint set: a line laid to one of its faces (a tee or an extension). */
        public Device withJoints(int value){return new Device(id,position,kind,facing,geometry,control,ports,generatorEnabled,cutoff,inlineFilter,value,slots,points,heat,suspendedBy,held,unitBoundary);}
        public Device withGeneratorEnabled(boolean value){return new Device(id,position,kind,facing,geometry,control,ports,value,cutoff,inlineFilter,joints,slots,points,heat,suspendedBy,held,unitBoundary);}
        /** The same heat side with {@code value}: a control or transit edit, or a partner found (batch 2026-10-27-heat-exchanger-design). */
        public Device withHeat(HeatUnit value){return new Device(id,position,kind,facing,geometry,control,ports,generatorEnabled,cutoff,inlineFilter,joints,slots,points,value,suspendedBy,held,unitBoundary);}
        /** The same device held by the running column unit {@code unit} (0: released). */
        public Device withSuspendedBy(long unit){return new Device(id,position,kind,facing,geometry,control,ports,generatorEnabled,cutoff,inlineFilter,joints,slots,points,heat,unit,held,unitBoundary);}
        /** The same device held out of the world ({@link #held}), or released. */
        public Device withHeld(boolean value){return new Device(id,position,kind,facing,geometry,control,ports,generatorEnabled,cutoff,inlineFilter,joints,slots,points,heat,suspendedBy,value,unitBoundary);}
        /**
         * Whether a running column holds this device (batch 2026-10-28-column-operation, plan 4.1): it stands where it was,
         * with what it holds, and joins nothing until the column stops; the column's ports take its place at the valves.
         */
        public boolean suspended(){return suspendedBy!=0;}
        /** Whether this is a running column's port (plan 4.2), or a column's gas space ({@link #gasSpace}). */
        public boolean port(){return position.lane()==PORT_LANE;}
        /** Whether this is a column's gas space: the vessel that stands for its gas nozzle's and its top nozzle's ports ({@link ColumnUnit#vessel}). */
        public boolean gasSpace(){return port()&&kind==TopologyCompiler.Kind.RESERVOIR;}
        /** Whether a pipe may connect through {@code direction} at all, whatever its fitting or switch. */
        public boolean jointAt(Direction direction){return (joints>>direction.ordinal()&1)!=0;}
        /** A lane's point on face direction (see points). */
        public int point(Direction direction){return (int)(points>>>10*direction.ordinal()&1023);}
        /** Every cell the registry finds this device at: its own, and its ports'. */
        public Set<Position> cells() {
            var cells=new LinkedHashSet<Position>();cells.add(position);for(var port:ports)cells.add(port.cell);return cells;
        }
        /** Where it meets the next block: each face it connects through, or a vessel's ports. */
        public List<Contact> contacts() { return contacts(false); }
        List<Contact> mechanicalContacts() { return contacts(true); }
        private List<Contact> contacts(boolean built) {
            var contacts = new ArrayList<Contact>(ports.isEmpty() ? 6 : ports.size());
            if (ports.isEmpty()) {
                for (var direction : Direction.values()) {
                    if (built ? mechanicallyConnects(direction) : connects(direction))
                        contacts.add(new Contact(position, direction));
                }
            } else {
                for (var port : ports) contacts.add(new Contact(port.cell, port.face));
            }
            return contacts;
        }
        /** Fixed boundaries with their own equipment Overview, including the block-form hopper. */
        boolean boundaryOverview() {
            return fixed() && ((ports.isEmpty() && !port()) || flare() || chimney());
        }
        /** Whether it meets the next block out of {@code cell} towards {@code outward}. */
        boolean meets(Position cell,Direction outward) {
            if(ports.isEmpty())return cell.equals(position)&&connects(outward);
            for(var port:ports)if(port.face==outward&&port.cell.equals(cell))return true;
            return false;
        }
        /** Static fit, independent of power/cutoff state or whether the neighbouring chunk is loaded. */
        boolean mechanicallyMeets(Position cell,Direction outward) {
            if(ports.isEmpty())return cell.equals(position)&&mechanicallyConnects(outward);
            for(var port:ports)if(port.face==outward&&port.cell.equals(cell))return true;
            return false;
        }
        /**
         * Step 1 of the network reduction stage, connectivity (owner decision D20: only pipes connect): this device, out of
         * its cell {@code from} towards {@code direction}, and {@code other} in the next cell are joined when each meets
         * the other there and at least one of them is a pipe block. Two pieces of equipment side by side (a tank, generator,
         * void, pump, compressor, valve or filter against another) exchange nothing.
         */
        boolean joins(Device other,Position from,Direction direction){return joins(other,from,direction,false);}
        /** As {@link #joins}, as built: whatever its valves', cutoffs' or switches' state (a pipe line, {@link #line}). */
        boolean mechanicallyJoins(Device other,Position from,Direction direction){return joins(other,from,direction,true);}
        private boolean joins(Device other,Position from,Direction direction,boolean built) {
            // A device a running column holds joins nothing (plan 4.1): the column stands in its place. As built, it still does.
            // A port stands in for the pipe block inside its valve (plan 4.2), so it joins the valve as that pipe did.
            if(!built&&(suspended()||other.suspended()))return false;
            // A held device has no block in the world (S11): it joins nothing, as built either.
            if(held||other.held)return false;
            // Across a rack face (see across) the other device stands on another lane of the next cell: it meets there.
            var to=from.offset(direction).withLane(other.position.lane());
            var back=opposite(direction);
            return (built?mechanicallyMeets(from,direction)&&other.mechanicallyMeets(to,back):meets(from,direction)&&other.meets(to,back))
                    &&(kind==TopologyCompiler.Kind.PIPE||other.kind==TopologyCompiler.Kind.PIPE||kind==TopologyCompiler.Kind.DIVERTER_VALVE||other.kind==TopologyCompiler.Kind.DIVERTER_VALVE||port()||other.port())&&lanesMeet(other,direction);
        }
        /**
         * Two lanes meet where their points on the shared face coincide. A lane meets a plain cell only through a transition pipe there (plan
         * 5.2 and 6): a laid plain pipe of at most two joints and no fitting, whose run can bend to the lane's off-centre
         * point.
         */
        private boolean lanesMeet(Device other,Direction direction) {
            if(slots==0&&other.slots==0)return true;
            if(slots>0&&other.slots>0)return point(direction)==other.point(opposite(direction));
            return (slots==0?this:other).transitionPipe();
        }
        /** A pipe that may meet a rack lane: laid, of at most two joints, plain and without fittings. */
        public boolean transitionPipe(){return kind==TopologyCompiler.Kind.PIPE&&ports.isEmpty()&&slots==0&&joints!=ALL_FACES&&Integer.bitCount(joints)<=2&&!actuator()&&!filter()&&cutoff==Cutoff.NONE;}
        /** A generator or a void (owner decision D17): islands meet at it without being joined by it. */
        boolean fixed(){return TopologyCompiler.fixed(kind);}
        /** Off closes a generator's hydraulic contacts; its registered identity and fixed source specification stay put. */
        boolean connects(Direction direction){return generatorEnabled&&cutoff!=Cutoff.CLOSED&&mechanicallyConnects(direction);}
        /** Fitting joints and bore inheritance remain axial even when hydraulic contacts are closed. */
        public boolean mechanicallyConnects(Direction direction){return jointAt(direction)&&(!actuator()&&!filter()&&cutoff==Cutoff.NONE||direction.x*facing.x+direction.y*facing.y+direction.z*facing.z!=0);}
        /** Whether {@code face} of {@code cell} is an ejector's motive inlet: its run ends at the ejector's motive junction. */
        boolean motiveAt(Position cell,Direction face) {
            if(kind!=TopologyCompiler.Kind.EJECTOR)return false;
            for(var port:ports)if(port.cell.equals(cell)&&port.face==face)return port.role==ConnectionRole.INLET;
            return false;
        }
        /** The driven side is the actual discharge nozzle, independent of the node's position and the model's heading. */
        /** Whether the port out of {@code cell} towards {@code face} is this vessel's blanket gas port. */
        boolean blanketAt(Position cell,Direction face) {
            if(kind!=TopologyCompiler.Kind.RESERVOIR)return false;
            for(var port:ports)if(port.cell.equals(cell)&&port.face==face)return port.role==ConnectionRole.BLANKET;
            return false;
        }
        /** Whether the port out of {@code cell} towards {@code face} is this vessel's relief port. */
        boolean reliefPortAt(Position cell,Direction face) {
            if(kind!=TopologyCompiler.Kind.RESERVOIR)return false;
            for(var port:ports)if(port.cell.equals(cell)&&port.face==face)return port.role==ConnectionRole.RELIEF;
            return false;
        }
        /** This vessel's relief port, or null. */
        public Port reliefPort(){for(var port:ports)if(port.role==ConnectionRole.RELIEF)return port;return null;}
        boolean outletAt(Position cell,Direction face) {
            if(kind==TopologyCompiler.Kind.HEAT_SIDE){for(var port:ports)if(port.cell.equals(cell)&&port.face==face)return port.role==ConnectionRole.OUTLET;return false;}
            // An ejector's motive and discharge runs leave its node for its own junctions (batch 2026-11-10-steam-ejector-flow).
            if(kind==TopologyCompiler.Kind.EJECTOR){for(var port:ports)if(port.cell.equals(cell)&&port.face==face)return port.role!=ConnectionRole.SUCTION;return false;}
            if(!actuator())return false;
            if(ports.isEmpty())return cell.equals(position)&&face==facing;
            for(var port:ports)if(port.cell.equals(cell)&&port.face==face)return port.role==ConnectionRole.DISCHARGE;
            return false;
        }
        /**
         * The port a pipe end met out of {@code cell} towards {@code face} compiles to (plan 4.1, default A1 of the
         * phase-ports batch): a vessel's port its declared class; a one-block tank's {@code UP} face the top outlet
         * (VAPOR), {@code DOWN} the bottom outlet (LIQUID), a horizontal face the side outlet (BULK); every other end
         * (generator, void, junction, actuator, filter) BULK.
         */
        public PassiveNetwork.PhasePort portAt(Position cell,Direction face) {
            if(kind!=TopologyCompiler.Kind.RESERVOIR)return PassiveNetwork.PhasePort.BULK;
            for(var port:ports)if(port.face==face&&port.cell.equals(cell))return port.port;
            return face==Direction.UP?PassiveNetwork.PhasePort.VAPOR:face==Direction.DOWN?PassiveNetwork.PhasePort.LIQUID:PassiveNetwork.PhasePort.BULK;
        }
    }
    /**
     * {@code flowDirection}: the local world direction of graph-forward transport; null for synthetic or non-straight mappings. {@code positive}: whether a meter reads the pipe's own way as
     * positive: along its run, and toward the port on a run that ends in an inlet, which passes no other way ({@link #towardInlet}).
     */
    public record View(int islandIndex,long pipeId,boolean forward,double tap,Direction flowDirection,boolean positive) {
        public View(int islandIndex,long pipeId,boolean forward,double tap,Direction flowDirection){this(islandIndex,pipeId,forward,tap,flowDirection,forward);}
        public View(int islandIndex,long pipeId,boolean forward){this(islandIndex,pipeId,forward,.5,null);}
        public View(int islandIndex,long pipeId,boolean forward,double tap){this(islandIndex,pipeId,forward,tap,null);}
    }
    /** A physical device at one end of a compiled pipe. Both ends may be boundary devices. */
    record BoundaryEnd(long device, long pipe) {}

    /** A diverter folded into a pipe, measured from the compiled pipe's first node toward its second. */
    public record DiverterWaypoint(long device,double fraction,boolean firstFacesInlet,int outlet) {}

    public record Island(Set<Long> physicalIds, PassiveNetwork graph, Optional<String> error, Map<BoundaryEnd, Contact> boundaryContacts,
                         Map<Long,List<DiverterWaypoint>> pipeDiverters) {
        public Island(Set<Long> physicalIds, PassiveNetwork graph, Optional<String> error) {
            this(physicalIds, graph, error, Map.of());
        }

        public Island(Set<Long> physicalIds, PassiveNetwork graph, Optional<String> error, Map<BoundaryEnd, Contact> boundaryContacts) {
            this(physicalIds, graph, error, boundaryContacts, Map.of());
        }

        public Island {
            physicalIds = Set.copyOf(physicalIds);
            Objects.requireNonNull(graph);
            Objects.requireNonNull(error);
            boundaryContacts = Map.copyOf(boundaryContacts);
            if(pipeDiverters.isEmpty())pipeDiverters=Map.of();
            else {
                var sortedDiverters=new HashMap<Long,List<DiverterWaypoint>>();
                pipeDiverters.forEach((id,waypoints)->sortedDiverters.put(id,waypoints.stream()
                        .sorted(Comparator.comparingDouble(DiverterWaypoint::fraction).thenComparingLong(DiverterWaypoint::device)).toList()));
                pipeDiverters=Map.copyOf(sortedDiverters);
            }
        }
    }
    /**
     * {@code tankContacts}: for each reservoir, its compiled pipe IDs and the exact nozzle cell and outward face on it.
     */
    public record Compiled(List<Island> islands,Map<Long,List<View>> pipeViews,Map<Long,String> diagnostics,Map<Long,Map<Long,Contact>> tankContacts) {
        public Compiled {
            islands=List.copyOf(islands);var copied=new HashMap<Long,List<View>>();pipeViews.forEach((id,views)->copied.put(id,List.copyOf(views)));pipeViews=Map.copyOf(copied);diagnostics=Map.copyOf(diagnostics);
            var contacts=new HashMap<Long,Map<Long,Contact>>();tankContacts.forEach((id,byPipe)->contacts.put(id,Map.copyOf(byPipe)));tankContacts=Map.copyOf(contacts);
        }

        public Map<Long,Map<Long,Direction>> tankFaces() {
            var byTank=new HashMap<Long,Map<Long,Direction>>();
            tankContacts.forEach((id,contacts)->byTank.put(id,faces(contacts)));
            return Map.copyOf(byTank);
        }
    }
    /** Projects the physical contacts to the face-only descriptions used by the outlet readings. */
    static Map<Long,Direction> faces(Map<Long,Contact> contacts) {
        var faces=new HashMap<Long,Direction>();
        contacts.forEach((pipe,contact)->faces.put(pipe,contact.direction()));
        return Map.copyOf(faces);
    }

    /**
     * What {@code from} meets out of {@code cell} towards {@code direction} (batch 2026-10-26-pipe-laying-system, plan 7):
     * for a lane, the plain device in the next cell or the lane there whose point on the shared face is its own; for any
     * other device, the device in the next cell; else, across a rack face, the lane of a rack cell a plain pipe meets, the
     * one jointed back through this face (at most one, plan 5.2). Null when none; {@link Device#joins} decides whether the
     * two join. Where no lane is near, it is the plain lookup of the next cell.
     */
    static <R> R across(java.util.function.Function<Position,R> at,java.util.function.Function<R,Device> device,Device from,Position cell,Direction direction) {
        var next=cell.offset(direction);var back=opposite(direction);
        if(next.lane()!=0) {
            // A lane: the plain device in the next cell, or the lane there whose point on the shared face is this lane's.
            var plain=at.apply(next.withLane(0));if(plain!=null)return plain;
            int point=from.point(direction);
            for(int lane=1;lane<=RackGeometry.OPTIONS;lane++){
                if (!RackGeometry.isRackLane(lane)) continue;
                var candidate=at.apply(next.withLane(lane));
                if(candidate!=null&&device.apply(candidate).jointAt(back)&&device.apply(candidate).point(back)==point)return candidate;
            }
            return null;
        }
        // A running column's port stands in the cell inside its valve, beside the suspended device there (plan 4.2): it is
        // what that cell meets. Joins decide the rest (a port meets through its one face; a suspended device joins nothing).
        // A stopped column's gas space is held there and leaves the cell to the device beside it.
        var port=at.apply(next.withLane(PORT_LANE));
        if(port!=null&&!device.apply(port).held())return port;
        var found=at.apply(next);
        if(found!=null)return found;
        if(from.kind!=TopologyCompiler.Kind.PIPE||!from.ports.isEmpty())return null;
        for(int lane=1;lane<=RackGeometry.OPTIONS;lane++){
            if (!RackGeometry.isRackLane(lane)) continue;
            var candidate=at.apply(next.withLane(lane));
            if(candidate!=null&&device.apply(candidate).jointAt(back))return candidate;
        }
        return null;
    }
    /** The identity of the device the compiled topology joins across this contact, or null. */
    public static <R> Long connectedDevice(java.util.function.Function<Position,R> at,java.util.function.Function<R,Device> device,Device from,Contact contact) {
        var record=across(at,device,from,contact.cell(),contact.direction());
        if(record==null)return null;
        var other=device.apply(record);
        return from.joins(other,contact.cell(),contact.direction())?other.id():null;
    }
    private record Point(double x,double y,double z) {}
    /** Whether {@code device}'s pressure safety valve's outlet leaves {@code cell} towards {@code face}: a vessel's relief port, or a pipe's outlet face. */
    private static boolean guards(Device device,Position cell,Direction face,Map<Long,Relief> reliefs) {
        var relief=reliefs.get(device.id);if(relief==null)return false;
        if(device.kind==TopologyCompiler.Kind.RESERVOIR)return device.reliefPortAt(cell,face);
        return device.kind==TopologyCompiler.Kind.PIPE&&relief.face()==face&&cell.equals(device.position);
    }
    /**
     * The law of the run out of {@code device} at {@code cell} towards {@code face} where the device builds a valve into it,
     * or null: its pressure safety valve's ({@link #guards}, the upstream pressure valve law at its set pressure), or a
     * vessel's built-in outlet valve on the declared port there ({@link OutletValve}).
     */
    private static FlowControl.Valve guardLaw(Device device,Position cell,Direction face,Map<Long,Relief> reliefs,Map<Long,List<OutletValve>> outlets) {
        if(guards(device,cell,face,reliefs))return new FlowControl.PressureValve(reliefs.get(device.id).pressure());
        var valves=outlets.get(device.id);if(valves==null||device.kind!=TopologyCompiler.Kind.RESERVOIR)return null;
        var valve=builtIn(device,cell,face,valves);return valve==null?null:valve.control();
    }
    /** The built-in valve of {@code valves} on {@code device}'s declared port at {@code cell} towards {@code face}: the one of its class and its index among the ports of that class, in the device's order; or null. */
    private static OutletValve builtIn(Device device,Position cell,Direction face,List<OutletValve> valves) {
        var seen=new HashMap<PassiveNetwork.PhasePort,Integer>();
        for(var port:device.ports){int index=seen.merge(port.port,1,Integer::sum)-1;
            if(port.face==face&&port.cell.equals(cell))for(var valve:valves)if(valve.port()==port.port&&valve.index()==index)return valve;}
        return null;
    }
    /**
     * The built-in valve of a cut desalter ({@link DesalterCut#cut}: a vessel with its four built-in valves) on the declared
     * port at {@code cell} towards {@code face}, or null: the island cut stands at each of them.
     */
    private static OutletValve cutNozzle(Device device,Position cell,Direction face,Map<Long,List<OutletValve>> outlets) {
        var valves=outlets.get(device.id);if(valves==null||device.kind!=TopologyCompiler.Kind.RESERVOIR)return null;
        var valve=builtIn(device,cell,face,valves);
        return valve==null||valve.slot()<0?null:valve;
    }

    private record CutConnection(long node, boolean inlet, FlowControl.Valve law) {}

    /**
     * A process nozzle or the fitted relief outlet of a cut unit, or a side of a check valve ({@link Device#parts}): the side it faces away from
     * ends its line in a void, the side it faces starts one at a generator, each on the port valve its cycle plans. A desalter's relief outlet is closed (its pressure valve law,
     * both directions forbidden); a boiler's ({@link Relief#generator}, batch 2026-12-09-boiler-revision, D4) is a generator
     * on the port valve, as its steam outlet.
     */
    private static CutConnection cutConnection(Device device, Position cell, Direction face,
            Map<Long, Relief> reliefs, Map<Long, List<OutletValve>> outlets) {
        if (device.parts()) {
            boolean inlet = face != device.facing;
            return new CutConnection(UnitPorts.identity(device.id, inlet ? UnitPorts.CHECK_INLET : UnitPorts.CHECK_OUTLET, true), inlet, FlowControl.ControlValve.port());
        }
        var valve = cutNozzle(device, cell, face, outlets);
        if (valve != null) {
            return new CutConnection(UnitPorts.identity(device.id, valve.slot(), true), valve.inlet(), FlowControl.ControlValve.port());
        }
        if (guards(device, cell, face, reliefs) && unitVessel(device, outlets)) {
            var relief = reliefs.get(device.id);
            return new CutConnection(UnitPorts.reliefPort(device.id), false, relief.generator() ? FlowControl.ControlValve.port() : new FlowControl.PressureValve(relief.pressure()));
        }
        return null;
    }
    /** Adds the port node {@code cut} names, at {@code cell}, on the state {@code states} holds for it. */
    private static void portNode(CutConnection cut, Position cell, Map<Long, PassiveNetwork.Reservoir> states, List<TopologyCompiler.Node> nodes, Map<Long, Point> points) {
        var state = states.get(cut.node());
        var kind = cut.inlet() ? PassiveNetwork.NodeKind.VOID : PassiveNetwork.NodeKind.GENERATOR;
        if (state == null || state.id() != cut.node() || state.kind() != kind || state.elevation() != cell.y())
            throw new IllegalArgumentException("Missing or incompatible port state " + cut.node());
        nodes.add(new TopologyCompiler.Node(cut.node(), cut.inlet() ? TopologyCompiler.Kind.VOID : TopologyCompiler.Kind.GENERATOR, cell.y()));
        points.put(cut.node(), new Point(cell.x(), cell.y(), cell.z()));
    }
    /**
     * Whether {@code device} is the vessel of a unit that divides the networks (a desalter, a boiler, a reactor, a gas purifier): a
     * vessel with a built-in valve on each of its nozzles. It is no node of any island: its contents are the unit's ({@link DesalterUnit#contents}, say), and
     * each piped nozzle's line ends at its port node ({@link UnitCut}). A pipe at any other of its ports is a dead end.
     */
    static boolean unitVessel(Device device,Map<Long,List<OutletValve>> outlets) {
        var valves=outlets.get(device.id);if(valves==null||device.kind!=TopologyCompiler.Kind.RESERVOIR)return false;
        // A cut unit's nozzles: a desalter's, a boiler's and a reactor's four, a gas purifier's three.
        var seen=new java.util.HashSet<Integer>();
        for(var valve:valves)if(valve.slot()>=0)seen.add(valve.slot());
        return seen.size()>=UnitPorts.FEWEST;
    }
    /** Books link {@code link} as the outlet of {@code device}'s built-in valve where it leaves {@code cell} towards {@code face} ({@link #guardLaw}); false where none does. */
    private static boolean guard(Device device,Position cell,Direction face,Map<Long,Relief> reliefs,Map<Long,List<OutletValve>> outlets,long link,Map<Long,Long> links,Map<Long,FlowControl.Valve> laws,Set<Long> piped,Set<Long> inward) {
        var law=guardLaw(device,cell,face,reliefs,outlets);if(law==null)return false;
        links.put(link,device.id);laws.put(link,law);if(law instanceof FlowControl.PressureValve)piped.add(device.id);
        if(!guards(device,cell,face,reliefs)&&builtIn(device,cell,face,outlets.get(device.id)).inlet())inward.add(link);
        return true;
    }
    public static long filterIdentity(long physicalId){return Long.MIN_VALUE+physicalId;}
    /**
     * {@code node} as its device compiles it: a kettle's shell (W7) carries its pool, keyed as a side would be
     * ({@link #sideIdentity}), partnered with its tubes' connection, over the bundle's surface. A pool the stock already
     * carries with the same facts keeps its slice inputs; any other is compiled idle, at the contents' temperature, and its
     * first slice plans it. Every other node as it is, a pool it carries dropped.
     */
    /**
     * A junction built on {@code seed}, the island's first boundary state: a placeholder where that boundary holds nothing
     * ({@code ambient}: its state is the ambient, a pressure and never a fluid, owner decision D55), which takes what first
     * reaches it (owner, 2026-11-25, option (z4) of batch 2026-11-24-test-world-desalter).
     */
    private static PassiveNetwork.Reservoir junction(long id,double elevation,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State seed,boolean ambient) {
        return ambient?PassiveNetwork.placeholderJunction(id,elevation,seed):new PassiveNetwork.Reservoir(id,elevation,seed,PassiveNetwork.NodeKind.JUNCTION);
    }
    private static PassiveNetwork.Reservoir pooled(Device device,PassiveNetwork.Reservoir node) {
        var held=node.inventory().pool();
        if(device==null||device.heat==null||device.kind!=TopologyCompiler.Kind.RESERVOIR||device.bufferedBurner())
            return held==null?node:new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),node.inventory().withPool(null));
        if(device.stillPot()) {
            // A still's fired pot (batch 2026-11-09-batch-distiller, W3): unfired until its first slice plans it; an open pot vents
            // through its head, which returns nothing until its column first solves.
            var pot=com.wormzjl.icheme.science.fluid.network.Pool.fired(sideIdentity(device.id),device.heat.area(),node.state().temperature(),
                    node.inventory().open()?com.wormzjl.icheme.science.fluid.network.Pool.Head.plain(node.inventory().moles().length):null);
            if(held!=null&&held.shape().equals(pot.shape()))return node;
            return new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),node.inventory().withPool(pot));
        }
        double shell=node.inventory().geometry().diameter(),bundle=com.wormzjl.icheme.science.equipment.HeatSides.kettleBundle(shell);
        // The bundle on the shell's bottom (TEMA K, batch 2026-12-09-boiler-revision D2), its lowest tubes 0.05 Ds up.
        var pool=com.wormzjl.icheme.science.fluid.network.Pool.idle(sideIdentity(device.id),sideIdentity(device.heat.partner()),device.heat.area(),com.wormzjl.icheme.science.equipment.HeatSides.kettleBundleBottom(shell),bundle,
                com.wormzjl.icheme.science.equipment.HeatSides.EXCHANGER_CELLS,node.state().temperature());
        if(held!=null&&held.shape().equals(pool.shape()))return node;
        return new PassiveNetwork.Reservoir(node.id(),node.elevation(),node.state(),node.kind(),node.inventory().withPool(pool));
    }
    /**
     * A diverter valve's outlets (batch 2026-11-09-batch-distiller), for its inlet face {@code inlet}: straight through, then
     * the two faces beside it, turning clockwise seen from above (for a vertical inlet: the north and east faces).
     */
    public static List<Direction> diverterOutlets(Direction inlet) {
        return switch(inlet) {
            case NORTH->List.of(Direction.SOUTH,Direction.WEST,Direction.EAST);
            case SOUTH->List.of(Direction.NORTH,Direction.EAST,Direction.WEST);
            case WEST->List.of(Direction.EAST,Direction.SOUTH,Direction.NORTH);
            case EAST->List.of(Direction.WEST,Direction.NORTH,Direction.SOUTH);
            case UP->List.of(Direction.DOWN,Direction.NORTH,Direction.EAST);
            case DOWN->List.of(Direction.UP,Direction.NORTH,Direction.EAST);
        };
    }
    /** A diverter valve's joints with its inlet at {@code inlet} and outlet {@code outlet} (0 to 2) open. */
    public static int diverterJoints(Direction inlet,int outlet) {
        return 1<<inlet.ordinal()|1<<diverterOutlets(inlet).get(Math.floorMod(outlet,3)).ordinal();
    }
    /** The open outlet (0 to 2) of a diverter valve with its inlet at {@code inlet} and {@code joints}, or -1 where they are not a diverter's. */
    public static int diverterOutlet(Direction inlet,int joints) {
        for(int k=0;k<3;k++)if(joints==diverterJoints(inlet,k))return k;
        return -1;
    }
    /** The compiled pipe of heat side {@code physicalId}: its passage between its inlet node and its outlet junction. */
    public static long sideIdentity(long physicalId){return Long.MIN_VALUE/2+physicalId;}
    /** The compiled pipe of ejector {@code physicalId}'s mover, from its suction node to its discharge junction. */
    public static long ejectorIdentity(long physicalId){return Long.MIN_VALUE/4+physicalId;}
    /**
     * A device's pressure safety valve (batch 2026-11-11-gas-blanketing, PRESSURE_SAFETY_VALVE_PLAN.md section 3): its set
     * pressure, Pa absolute, and on a pipe the face its outlet leaves by (null on a vessel, whose outlet is its relief port).
     * The run out of the outlet carries the existing upstream pressure valve law ({@link FlowControl.PressureValve}), stated
     * from the guarded node; with nothing piped to the outlet, a stub ({@link #RELIEF_STUB}) to a void at the ambient does.
     */
    public record Relief(double pressure,Direction face,boolean generator) {
        public Relief{if(!(pressure>0)||!Double.isFinite(pressure))throw new IllegalArgumentException("Invalid relief set pressure");}
        /**
         * A valve whose host decides its lift (batch 2026-12-09-boiler-revision, D4: a boiler unit's, whose cycle credits what
         * it relieves to its RELIEF account): its outlet's node is a generator that gives that account into the outlet pipe on
         * the port valve its unit plans ({@link FlowControl.ControlValve#port}); false for every other valve.
         */
        public Relief(double pressure,Direction face){this(pressure,face,false);}
    }
    /**
     * A vessel's built-in control valve on one of its outlets (batch 2026-11-24-test-world-desalter, D1 and D2: a desalter's
     * pressure control valve on its desalted-crude outlet, {@code BOOT_HC}, and its interface valve on its brine outlet,
     * {@code BOOT_WATER}; D7, its crude and wash water valves on its two {@code BULK} inlets, {@code index} 0 and 1, each an
     * {@code inlet}: the run's valve half is oriented into the vessel, as a valve passes only from its first end, and the run
     * always splits at a middle junction). The run at the vessel's {@code index}-th declared port of class {@code port}
     * (in the device's port order) carries {@code control}, stated
     * from the vessel, as a pressure safety valve's run carries its valve ({@link Relief}), with the same far-end rules.
     * With nothing piped to the port there is no run and no valve.
     */
    public record OutletValve(PassiveNetwork.PhasePort port,int index,FlowControl.Valve control,boolean inlet,int slot) {
        public OutletValve{java.util.Objects.requireNonNull(port);java.util.Objects.requireNonNull(control);if(index<0||slot<-1||slot>=UnitPorts.SLOTS)throw new IllegalArgumentException("Invalid port index");}
        /**
         * A desalter's built-in valve on the {@code index}-th port of class {@code port}: its cut unit's nozzle slot is the
         * desalter nozzle's ({@link DesalterCut.Nozzle}), -1 for none (steam generation batch, WP3: a boiler's valves state
         * their slots).
         */
        public OutletValve(PassiveNetwork.PhasePort port,int index,FlowControl.Valve control,boolean inlet){this(port,index,control,inlet,desalterSlot(port,index));}
        private static int desalterSlot(PassiveNetwork.PhasePort port,int index){var n=DesalterCut.Nozzle.of(port,index);return n==null?-1:n.ordinal();}
        /** The valve on the first port of class {@code port}, an outlet. */
        public OutletValve(PassiveNetwork.PhasePort port,FlowControl.Valve control){this(port,0,control,false);}
    }
    /**
     * An open relief outlet's stub: 1 m of a 0.1 m bore with an exit loss. At 4 bar it passes about 3.5 kg/s of nitrogen at
     * the network's 100 m/s limit, and about 190 kg/s of water at 3 bar of drop (plan section 1).
     */
    public static final PipeResistance.Geometry RELIEF_STUB=new PipeResistance.Geometry(1,.1,PipeResistance.DEFAULT_ROUGHNESS_METRES,1);
    /** The compiled stub of device {@code physicalId}'s open relief outlet, from its guarded node to its void. */
    public static long reliefIdentity(long physicalId){return Long.MIN_VALUE/16+physicalId;}
    /** The compiled pipe of ejector {@code physicalId}'s nozzle, from its motive junction to its discharge junction: its steam. */
    public static long motiveIdentity(long physicalId){return Long.MIN_VALUE/8+physicalId;}
    /** The fixed firebox boundary compiled behind a buffered burner's internal fuel valve. */
    public static long burnerSinkIdentity(long physicalId){return Long.MIN_VALUE/64+physicalId;}
    private static long burnerPipeIdentity(long physicalId){return Long.MIN_VALUE/32+physicalId;}
    public static Compiled compile(Collection<Device> devices,Map<Long,PassiveNetwork.Reservoir> boundaryStates) {
        return compile(devices,boundaryStates,Map.of(),boundaryStates.entrySet().stream().min(Map.Entry.comparingByKey()).map(e->e.getValue().state()).orElse(null));
    }
    public static Compiled compile(Collection<Device> devices,Map<Long,PassiveNetwork.Reservoir> boundaryStates,Map<Long,InlineFilter> filterStock,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State idleSeed) {return compile(devices,boundaryStates,filterStock,idleSeed,Set.of());}
    public static Compiled compile(Collection<Device> devices,Map<Long,PassiveNetwork.Reservoir> boundaryStates,Map<Long,InlineFilter> filterStock,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State idleSeed,Set<Long> flowmeters) {return compile(devices,boundaryStates,filterStock,idleSeed,flowmeters,Map.of());}
    /** {@code reliefs}: each device's pressure safety valve, by device id ({@link Relief}); {@code idleSeed} is then the ambient an open outlet's void stands at. */
    public static Compiled compile(Collection<Device> devices,Map<Long,PassiveNetwork.Reservoir> boundaryStates,Map<Long,InlineFilter> filterStock,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State idleSeed,Set<Long> flowmeters,Map<Long,Relief> reliefs) {return compile(devices,boundaryStates,filterStock,idleSeed,flowmeters,reliefs,Set.of());}
    /**
     * {@code closedSides} (batch 2026-11-16-fouling-corrosion, WP2): the heat sides whose wall failed (their spec
     * {@code breached}): each one's passage compiles closed both ways, the fitting mask a shut flare tip's line takes
     * ({@code ShaftPlan}, {@code forbiddenDirections} 3), so nothing flows through it and no new solver law enters.
     */
    public static Compiled compile(Collection<Device> devices,Map<Long,PassiveNetwork.Reservoir> boundaryStates,Map<Long,InlineFilter> filterStock,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State idleSeed,Set<Long> flowmeters,Map<Long,Relief> reliefs,Set<Long> closedSides) {
        return compile(devices,boundaryStates,filterStock,idleSeed,flowmeters,reliefs,closedSides,Map.of());
    }
    /**
     * {@code fouling} (batch 2026-11-16-fouling-corrosion, WP5, plan section 12): each fouled heat side's deposit in whole
     * steps of {@link com.wormzjl.icheme.science.integrity.FoulingLaw#STEP} (1 to 20; a side absent is clean). Its passage
     * compiles with its films behind the deposit ({@link HeatUnit#heatSide(double)}) and every channel narrowed by twice
     * the deposit's thickness ({@link PipeResistance.Geometry#narrowed}); a clean side compiles as before, the same law and
     * the same geometry. For each buffered burner, {@code boundaryStates} carries both its receiver and the firebox state
     * at {@link Burners#PRESSURE} under {@link #burnerSinkIdentity(long)}.
     */
    public static Compiled compile(Collection<Device> devices,Map<Long,PassiveNetwork.Reservoir> boundaryStates,Map<Long,InlineFilter> filterStock,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State idleSeed,Set<Long> flowmeters,Map<Long,Relief> reliefs,Set<Long> closedSides,Map<Long,Integer> fouling) {
        return compile(devices,boundaryStates,filterStock,idleSeed,flowmeters,reliefs,closedSides,fouling,Map.of());
    }
    /** {@code outlets} (batch 2026-11-24-test-world-desalter): each vessel's built-in outlet valves, by device id ({@link OutletValve}). */
    public static Compiled compile(Collection<Device> devices,Map<Long,PassiveNetwork.Reservoir> boundaryStates,Map<Long,InlineFilter> filterStock,com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State idleSeed,Set<Long> flowmeters,Map<Long,Relief> reliefs,Set<Long> closedSides,Map<Long,Integer> fouling,Map<Long,List<OutletValve>> outlets) {
        var physical=new TreeMap<Long,Device>();var positions=new HashMap<Position,Device>();var points=new HashMap<Long,Point>();
        var nodes=new ArrayList<TopologyCompiler.Node>();var links=new ArrayList<TopologyCompiler.Link>();var linkOwner=new HashMap<Long,Long>();
        boolean hasDiverters=false;
        for(var d:devices) {
            hasDiverters|=d.kind==TopologyCompiler.Kind.DIVERTER_VALVE;
            if(physical.putIfAbsent(d.id,d)!=null)throw new IllegalArgumentException("Duplicate physical identity or position");
            for(var cell:d.cells())if(positions.putIfAbsent(cell,d)!=null)throw new IllegalArgumentException("Duplicate physical identity or position");
            var p=d.position;points.put(d.id,new Point(p.x,p.y,p.z));
            if(unitVessel(d,outlets)||d.parts())continue;
            nodes.add(new TopologyCompiler.Node(d.id,d.hydraulicKind(),p.y));
            if(d.boundary()) {
                var state=boundaryStates.get(d.id);
                var expected=switch(d.kind){case RESERVOIR->PassiveNetwork.NodeKind.RESERVOIR;case GENERATOR->PassiveNetwork.NodeKind.GENERATOR;case VOID->PassiveNetwork.NodeKind.VOID;default->throw new AssertionError();};
                if(state==null||state.id()!=d.id||state.kind()!=expected||state.elevation()!=p.y)throw new IllegalArgumentException("Missing/incompatible authoritative boundary state");
            }
        }
        long virtual=-1,linkId=1;
        // Keep the exact contact on the reservoir end of each link. Phase classes still follow Device.portAt.
        var tankContacts=new HashMap<Long,Contact>();var tankPorts=new HashMap<Long,PassiveNetwork.PhasePort>();var outletLinks=new HashSet<Long>();
        var boundaryLinks = new HashMap<BoundaryEnd, Contact>();
        var linkDirections=new HashMap<Long,Direction>();var motiveLinks=new HashSet<Long>();var blanketLinks=new HashSet<Long>();
        // A built-in valve's outlet link, to the device it guards, and the valve's law: a pressure safety valve's (batch
        // 2026-11-11-gas-blanketing) or a vessel's outlet valve's (batch 2026-11-24-test-world-desalter). {@code piped}: the
        // devices whose safety valve's outlet is piped, which then take no open stub.
        var reliefLinks=new HashMap<Long,Long>();var guardLaws=new HashMap<Long,FlowControl.Valve>();var piped=new HashSet<Long>();var inwardLinks=new HashSet<Long>();
        for(var d:physical.values())for(var contact:d.contacts()) {
            var direction=contact.direction();var next=contact.cell().offset(direction);
            var other=across(positions::get,x->x,d,contact.cell(),direction);
            if(other==null||other.id<=d.id||!d.joins(other,contact.cell(),direction))continue;
            next=next.withLane(other.position.lane());
            // A line at the desalter ends at its own port node. The cut vessel itself stays outside this island.
            var fromCut = cutConnection(d, contact.cell(), direction, reliefs, outlets);
            var toCut = cutConnection(other, next, opposite(direction), reliefs, outlets);
            if (d.parts() || other.parts()) {
                if (fromCut == null && unitVessel(d, outlets) || toCut == null && unitVessel(other, outlets)) continue;
                // A check valve's side: its line ends at the port node in the valve's cell, over half the valve's own length. A junction stands
                // between it and the neighbour whatever that is: two port nodes on one link would meet no line. A neighbour without a length of
                // its own, a vessel or a boundary, leaves both links to the valve.
                var bare = d.boundary() ? d : other.boundary() ? other : null;
                long middle = virtual--;
                var a = points.get(d.id);
                var b = points.get(other.id);
                var p = new Point((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2);
                points.put(middle, p);
                nodes.add(new TopologyCompiler.Node(middle, TopologyCompiler.Kind.PIPE, p.y));
                for (boolean from : new boolean[] {true, false}) {
                    var side = from ? d : other;
                    var beyond = from ? other : d;
                    var cut = from ? fromCut : toCut;
                    var cell = from ? contact.cell() : next;
                    var face = from ? direction : opposite(direction);
                    if (cut != null) portNode(cut, cell, boundaryStates, nodes, points);
                    long node = cut == null ? side.id : cut.node();
                    var geometry = bare == null ? half(side, beyond) : scaled(boundaryHalf(bare == d ? other : d, bare), .5);
                    links.add(from ? new TopologyCompiler.Link(linkId, node, middle, geometry) : new TopologyCompiler.Link(linkId, middle, node, geometry));
                    linkDirections.put(linkId, direction);
                    if (cut != null) {
                        reliefLinks.put(linkId, node);
                        guardLaws.put(linkId, cut.law());
                        if (cut.inlet()) inwardLinks.add(linkId);
                    } else {
                        if (side.boundaryOverview()) boundaryLinks.put(new BoundaryEnd(side.id, linkId), new Contact(cell, face));
                        if (side.kind == TopologyCompiler.Kind.RESERVOIR) {
                            tankContacts.put(linkId, new Contact(cell, face));
                            tankPorts.put(linkId, side.portAt(cell, face));
                        }
                        if (side.blanketAt(cell, face)) blanketLinks.add(linkId);
                        guard(side, cell, face, reliefs, outlets, linkId, reliefLinks, guardLaws, piped, inwardLinks);
                        if (side.outletAt(cell, face)) outletLinks.add(linkId);
                        if (side.motiveAt(cell, face)) motiveLinks.add(linkId);
                    }
                    linkOwner.put(linkId++, side == bare ? beyond.id : side.id);
                }
                continue;
            }
            if (fromCut != null || toCut != null) {
                boolean vesselFirst = fromCut != null;
                var cut = vesselFirst ? fromCut : toCut;
                var far=vesselFirst?other:d;var vesselCell=vesselFirst?contact.cell():next;var farCell=vesselFirst?next:contact.cell();
                var outward=vesselFirst?direction:opposite(direction);
                portNode(cut, vesselCell, boundaryStates, nodes, points);
                // The line into (an inlet) or out of (an outlet) its port node, the port valve the unit plans on it, the far end's rules kept.
                var farFace=opposite(outward);
                links.add(new TopologyCompiler.Link(linkId,far.id,cut.node(),scaled(far.geometry,.5)));linkDirections.put(linkId,farFace);
                if(far.kind==TopologyCompiler.Kind.RESERVOIR){tankContacts.put(linkId,new Contact(farCell,farFace));tankPorts.put(linkId,far.portAt(farCell,farFace));}
                if(far.blanketAt(farCell,farFace))blanketLinks.add(linkId);if(far.outletAt(farCell,farFace))outletLinks.add(linkId);if(far.motiveAt(farCell,farFace))motiveLinks.add(linkId);
                reliefLinks.put(linkId,cut.node());guardLaws.put(linkId,cut.law());if(cut.inlet())inwardLinks.add(linkId);
                linkOwner.put(linkId++,far.id);
                continue;
            }
            if(unitVessel(d,outlets)||unitVessel(other,outlets))continue;
            if(d.boundary()||other.boundary()) {
                var owner=d.boundary()?other:d;links.add(new TopologyCompiler.Link(linkId,d.id,other.id,boundaryHalf(owner,d.boundary()?d:other)));
                linkDirections.put(linkId,direction);
                if (d.boundaryOverview()) boundaryLinks.put(new BoundaryEnd(d.id, linkId), contact);
                if (other.boundaryOverview())
                    boundaryLinks.put(new BoundaryEnd(other.id, linkId), new Contact(next, opposite(direction)));
                if(d.kind==TopologyCompiler.Kind.RESERVOIR){tankContacts.put(linkId,contact);tankPorts.put(linkId,d.portAt(contact.cell(),direction));}
                else if(other.kind==TopologyCompiler.Kind.RESERVOIR){tankContacts.put(linkId,new Contact(next,opposite(direction)));tankPorts.put(linkId,other.portAt(next,opposite(direction)));}
                if(d.blanketAt(contact.cell(),direction)||other.blanketAt(next,opposite(direction)))blanketLinks.add(linkId);
                if(!guard(d,contact.cell(),direction,reliefs,outlets,linkId,reliefLinks,guardLaws,piped,inwardLinks))guard(other,next,opposite(direction),reliefs,outlets,linkId,reliefLinks,guardLaws,piped,inwardLinks);
                if(d.outletAt(contact.cell(),direction)||other.outletAt(next,opposite(direction)))outletLinks.add(linkId);
                if(d.motiveAt(contact.cell(),direction)||other.motiveAt(next,opposite(direction)))motiveLinks.add(linkId);
                linkOwner.put(linkId++,owner.id);
            } else {
                long middle=virtual--;var a=points.get(d.id);var b=points.get(other.id);var p=new Point((a.x+b.x)/2,(a.y+b.y)/2,(a.z+b.z)/2);
                points.put(middle,p);nodes.add(new TopologyCompiler.Node(middle,TopologyCompiler.Kind.PIPE,p.y));
                guard(d,contact.cell(),direction,reliefs,outlets,linkId,reliefLinks,guardLaws,piped,inwardLinks);
                links.add(new TopologyCompiler.Link(linkId,d.id,middle,half(d,other)));linkDirections.put(linkId,direction);if(d.outletAt(contact.cell(),direction))outletLinks.add(linkId);if(d.motiveAt(contact.cell(),direction))motiveLinks.add(linkId);linkOwner.put(linkId++,d.id);
                guard(other,next,opposite(direction),reliefs,outlets,linkId,reliefLinks,guardLaws,piped,inwardLinks);
                links.add(new TopologyCompiler.Link(linkId,middle,other.id,half(other,d)));linkDirections.put(linkId,direction);if(other.outletAt(next,opposite(direction)))outletLinks.add(linkId);if(other.motiveAt(next,opposite(direction)))motiveLinks.add(linkId);linkOwner.put(linkId++,other.id);
            }
        }
        // A check valve that parts nothing keeps its pressure node, its mask on the runs beside it.
        var kept=new HashSet<Long>();for(var d:physical.values())if(d.cutoff==Cutoff.CHECK&&!d.parts())kept.add(d.id);
        // A pipe carrying a pressure safety valve keeps its pressure node, as an inline check does: the valve reads it.
        for(var d:physical.values())if(d.kind==TopologyCompiler.Kind.PIPE&&!d.parts()&&reliefs.containsKey(d.id)&&reliefs.get(d.id).face()!=null)kept.add(d.id);
        var reliefPipes=new HashSet<Long>();
        var compiled=TopologyCompiler.compile(nodes,links,kept,oneWayOutlets(links,linkDirections,outletLinks,physical));var byLink=new HashMap<Long,TopologyCompiler.Link>();for(var link:links)byLink.put(link.id(),link);
        var diagnostics=new HashMap<Long,String>();
        for(long link:compiled.deadEndLinks())diagnostics.put(linkOwner.get(link),"NO FLOW: dead-end pipe");
        for(long link:compiled.unanchoredLinks())diagnostics.put(linkOwner.get(link),"NO FLOW: no reservoir or boundary");
        compiled.switchedOff().forEach((mover,loop)->diagnostics.put(mover,loop?"ERROR: switched off, for what this machine discharges can come back to its own suction through lines and valves alone and would heat without end; put a cooler in that loop, behind the machine or in the return line"
                :"ERROR: this machine needs one line at its suction and one at its discharge"));
        var groups=new ArrayList<>(compiled.islands());var included=new HashSet<Long>();groups.forEach(included::addAll);
        for(var d:physical.values())if(d.boundary()&&!included.contains(d.id)&&!unitVessel(d,outlets))groups.add(Set.of(d.id));
        var retained=new HashMap<Long,TopologyCompiler.Node>();for(var node:compiled.retainedNodes())retained.put(node.id(),node);
        var islands=new ArrayList<Island>();var views=new HashMap<Long,List<View>>();var pipeIdentities=new HashSet<Long>();var contacts=new HashMap<Long,Map<Long,Contact>>();
        // Groups share only fixed boundaries (a generator or a void belongs to every group that reaches it, owner decision
        // D17), so each run belongs to the group of its first node that is not a fixed boundary: an end, or else the node
        // its first segment leads to (a run between two fixed boundaries passes through at least one pipe block, since two
        // boundaries side by side never connect). Bucketed once, in run order, so assembling the islands reads every run once.
        var groupOf=new HashMap<Long,Integer>();for(int g=0;g<groups.size();g++)for(long id:groups.get(g))if(!fixedBoundary(physical.get(id)))groupOf.put(id,g);
        var runsOf=new ArrayList<List<TopologyCompiler.Run>>(groups.size());for(int g=0;g<groups.size();g++)runsOf.add(new ArrayList<>());
        for(var run:compiled.runs()) {
            long owner=!fixedBoundary(physical.get(run.first()))?run.first():!fixedBoundary(physical.get(run.second()))?run.second():other(byLink.get(run.segments().getFirst().linkId()),run.first());
            Integer g=groupOf.get(owner);if(g!=null)runsOf.get(g).add(run);
        }
        for(int group=0;group<groups.size();group++) {
            var members=groups.get(group);
            var boundaries=members.stream().filter(boundaryStates::containsKey).sorted().toList();
            if(boundaries.isEmpty()){for(long id:members)if(physical.containsKey(id))diagnostics.put(id,"NO FLOW: no reservoir or boundary");continue;}
            // A junction is built with the island's first boundary state as a placeholder; its start
            // guess is decided where it is minted, the island's fixed point (PassiveNetwork.mintJunctions,
            // decision D54), and never with any boundary's stock. One the mint leaves undriven is a placeholder holding the
            // ambient whatever it was built on (batch 2026-12-08-flow-valve-pocket-hold, O4, the hold of hold-fuzz seed 156).
            // Solids are stock: carrying them over mints the generator's whole charge of particles on
            // every junction the compiler creates, on every topology edit, including the junction on
            // the far side of a filter edge, where no connection can ever deliver them. See
            // documentation/FULL_TANK_SOLIDS_EVENT.md.
            // Owner, 2026-11-25, option (z4) of batch 2026-11-24-test-world-desalter (brought by batch
            // 2026-11-27-port-lines-and-desalter-unit): where that boundary holds nothing, its state is the ambient, a pressure
            // and never a fluid (D55), so each junction built on it, a virtual one too, is a placeholder, which takes what first
            // reaches it (junction, PassiveNetwork.placeholderJunction).
            // A cut desalter's port node stands at the ambient too (DesalterCut.boundaries; batch 2026-11-26-desalter-unit, step
            // 5): its state is a pressure, never what its account gives, and it is its island's first boundary. That pressure is the port's own and no other
            // line's: what is built on either stands at 1 atm ({@code idleSeed}; batch 2026-12-25-amine-absorption, NETWORK_FAULTS_REVIEW.md section 24: an empty
            // water header stood at the 50 bar of a reactor's outlet, and opened its spillback at 5).
            var first=boundaryStates.get(boundaries.getFirst());boolean ambient=first.empty()||UnitPorts.owner(first.id())!=0;
            var boundarySeed=ambient&&idleSeed!=null?idleSeed:first.state();
            var seed=boundarySeed.solids().empty()?boundarySeed:boundarySeed.withSolids(com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY);
            var reservoirs=new ArrayList<PassiveNetwork.Reservoir>();var indices=new HashMap<Long,Integer>();
            var fuelReceivers=new LinkedHashMap<Integer,Device>();
            for(long id:new TreeSet<>(members))if(retained.containsKey(id)) {
                indices.put(id,reservoirs.size());var node=retained.get(id);var boundary=boundaryStates.get(id);
                var device=physical.get(id);
                if(device!=null&&device.bufferedBurner())fuelReceivers.put(reservoirs.size(),device);
                reservoirs.add(boundary!=null?pooled(device,boundary):junction(id,node.elevation(),seed,ambient));
            }
            var pipes=new ArrayList<PassiveNetwork.Pipe>();int islandIndex=islands.size();var positiveFilterEdges=new HashMap<Long,Set<Long>>();var motiveEdges=new HashMap<Long,Set<Long>>();
            var boundaryContacts = new HashMap<BoundaryEnd, Contact>();
            Map<Long,List<DiverterWaypoint>> pipeDiverters=hasDiverters?new HashMap<>():Map.of();
            for(var run:runsOf.get(group)) {
                // A passive return to the same zero-holdup node has no driving pressure or owned stock.
                if(run.first()==run.second()){for(var segment:run.segments())diagnostics.put(linkOwner.get(segment.linkId()),"NO FLOW: passive return loop");continue;}
                var start=physical.get(run.first());var end=physical.get(run.second());
                var startLink=byLink.get(run.segments().getFirst().linkId());var endLink=byLink.get(run.segments().getLast().linkId());
                boolean fromStart=start!=null&&start.actuator()&&outletLinks.contains(startLink.id()),fromEnd=end!=null&&end.actuator()&&outletLinks.contains(endLink.id());
                var startPort=endPort(start,startLink,tankPorts);var endPort=endPort(end,endLink,tankPorts);
                var sections=run.segments().stream().map(TopologyCompiler.Segment::geometry).toList();
                int a=indices.get(run.first()),b=indices.get(run.second());
                int firstPipe = pipes.size();
                long pipeId=runIdentity(run,linkOwner,0);if(!pipeIdentities.add(pipeId))throw new IllegalStateException("Compiled pipe identity collision");
                // A vessel's blanket gas port (batch 2026-11-11-gas-blanketing): the run into it carries the vessel's gas
                // blanketing valve, stated toward the vessel, as the run into a firebox carries its fuel valve.
                boolean padStart=start!=null&&start.kind==TopologyCompiler.Kind.RESERVOIR&&blanketLinks.contains(startLink.id()),padEnd=end!=null&&end.kind==TopologyCompiler.Kind.RESERVOIR&&blanketLinks.contains(endLink.id());
                boolean burnerStart=start!=null&&start.valvedSink()||padStart,burnerEnd=end!=null&&end.valvedSink()||padEnd;
                boolean outletStart=start!=null&&(start.stillOutlet()||start.converterFill()),outletEnd=end!=null&&(end.stillOutlet()||end.converterFill());
                Long guardStart=reliefLinks.get(startLink.id()),guardEnd=reliefLinks.get(endLink.id());
                // The guarded end is a device, or a cut desalter's port node (no device: DesalterCut.port).
                boolean reliefStart=guardStart!=null&&guardStart==run.first(),reliefEnd=!reliefStart&&guardEnd!=null&&guardEnd==run.second();
                if(reliefStart||reliefEnd) {
                    // A pressure safety valve's outlet run (batch 2026-11-11-gas-blanketing): the upstream pressure valve law,
                    // stated from the node it guards; a vessel's built-in outlet valve's run (batch 2026-11-24-test-world-desalter)
                    // carries that valve's law the same way. A far end with a built-in valve of its own (a firebox, a blanketed vessel) or
                    // a driving end keeps its own half, as two driven ends do. A flare's open tip regulates nothing (owner D6): the
                    // run into it is one line, valve, pipe and tip bore, as into a chimney; split at a junction, both halves of one
                    // bore reached the velocity cap together and left the junction's pressure undetermined.
                    var guarded=reliefStart?start:end;var far=reliefStart?end:start;var farLink=reliefStart?endLink:startLink;var guardedLink=reliefStart?startLink:endLink;
                    int from=reliefStart?a:b,to=reliefStart?b:a;var fromPort=reliefStart?startPort:endPort;var farPort=reliefStart?endPort:startPort;
                    var valve=(FlowControl)guardLaws.get(guardedLink.id());
                    // The cut desalter has a prescribed pressure and no overpressure discharge account; a boiler's relief
                    // outlet gives its RELIEF account on its port valve (D4), as its steam outlet does.
                    int reliefCut = closed(reservoirs.get(from).id(), valve);
                    // Both ends on port nodes (a check valve beside a unit's nozzle or another check valve, one unit's outlet piped to another's
                    // inlet): each keeps its own valve, on its own half.
                    var farValve=reliefStart&&guardEnd!=null&&guardEnd==run.second()?(FlowControl)guardLaws.get(farLink.id()):null;
                    boolean farInward=farValve!=null&&inwardLinks.contains(farLink.id());
                    boolean farSink=farInward||far!=null&&(far.valvedSink()&&!far.flare()||far.kind==TopologyCompiler.Kind.RESERVOIR&&blanketLinks.contains(farLink.id()));
                    boolean farDriven=farValve!=null&&!farInward||far!=null&&(far.stillOutlet()||far.actuator()&&outletLinks.contains(farLink.id()));
                    // A desalter's inlet valve (D7) passes into the vessel: its half runs from the middle junction to it.
                    boolean inward=inwardLinks.contains(guardedLink.id());
                    if(farSink||farDriven||inward) {
                        int middle=reservoirs.size();reservoirs.add(junction(virtual--,.5*(reservoirs.get(a).elevation()+reservoirs.get(b).elevation()),seed,ambient));
                        var halves=sections.stream().map(g->scaled(g,.5)).toList();
                        if(inward){pipes.add(new PassiveNetwork.Pipe(pipeId,middle,from,halves.reversed(),valve).withPorts(PassiveNetwork.PhasePort.BULK,fromPort).withActuatorArea(halves.getLast().area()));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,!reliefStart,Half.LEAVES);}
                        else{pipes.add(new PassiveNetwork.Pipe(pipeId,from,middle,halves,valve).withPorts(fromPort,PassiveNetwork.PhasePort.BULK).withActuatorArea(halves.getFirst().area()).withForbiddenDirections(reliefCut));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,reliefStart,Half.ENTERS);}
                        reliefPipes.add(pipeId);
                        if(guarded!=null&&guarded.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(guarded.id,k->new HashMap<>()).put(pipeId,tankContacts.get(guardedLink.id()));
                        pipeId=runIdentity(run,linkOwner,1);if(!pipeIdentities.add(pipeId))throw new IllegalStateException("Compiled pipe identity collision");
                        if(farValve!=null)reliefPipes.add(pipeId);
                        if(farSink&&(!inward||farInward)) {
                            pipes.add(new PassiveNetwork.Pipe(pipeId,middle,to,halves,farInward?farValve:far.valvedSink()?far.control:FlowControl.ControlValve.blanket()).withPorts(PassiveNetwork.PhasePort.BULK,farPort).withActuatorArea(halves.getLast().area()));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,reliefStart,Half.LEAVES);
                        } else {
                            if(farValve!=null){pipes.add(new PassiveNetwork.Pipe(pipeId,to,middle,halves,farValve).withPorts(farPort,PassiveNetwork.PhasePort.BULK).withActuatorArea(halves.getFirst().area()).withForbiddenDirections(closed(reservoirs.get(to).id(),farValve)));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,!reliefStart,Half.ENTERS);}
                            else if(far==null||!farDriven&&!farSink){pipes.add(new PassiveNetwork.Pipe(pipeId,to,middle,halves,new FlowControl.Passive()).withPorts(farPort,PassiveNetwork.PhasePort.BULK));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,!reliefStart,Half.ENTERS);}
                            else{pipes.add(new PassiveNetwork.Pipe(pipeId,to,middle,halves,far.stillOutlet()?far.control:control(far,compiled.switchedOff().keySet())).withPorts(farPort,PassiveNetwork.PhasePort.BULK).withActuatorArea(halves.getFirst().area()));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,!reliefStart,Half.ENTERS);}
                        }
                        if(far!=null&&far.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(far.id,k->new HashMap<>()).put(pipeId,tankContacts.get(farLink.id()));
                    } else {
                        // A chimney's stack (batch 2026-11-10-chimney), or a flare's tip bore (owner D6), is the last section of the run into its tip.
                        if(far!=null&&(far.chimney()||far.flare())){var all=new ArrayList<>(sections);if(reliefStart)all.add(far.geometry());else all.addFirst(far.geometry());sections=List.copyOf(all);}
                        pipes.add(new PassiveNetwork.Pipe(pipeId,from,to,sections,valve).withPorts(fromPort,farPort)
                                .withForbiddenDirections(reliefCut | checkRestrictions(start,end,startLink,endLink,points,reliefEnd)).withActuatorArea((reliefStart?sections.getFirst():sections.getLast()).area()));
                        mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,reliefStart);reliefPipes.add(pipeId);
                        if(start!=null&&start.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(start.id,k->new HashMap<>()).put(pipeId,tankContacts.get(startLink.id()));
                        if(end!=null&&end.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(end.id,k->new HashMap<>()).put(pipeId,tankContacts.get(endLink.id()));
                    }
                } else if((outletStart||outletEnd)&&!(burnerStart||burnerEnd)) {
                    // A batch still's outlet (batch 2026-11-09-batch-distiller): the run out of its generator carries its outlet
                    // valve, stated from it; a valve, pump or compressor driving the run's other end keeps its own half.
                    var outlet=outletStart?start:end;var far=outletStart?end:start;var farLink=outletStart?endLink:startLink;
                    int from=outletStart?a:b,to=outletStart?b:a;var farPort=outletStart?endPort:startPort;
                    boolean driven=far!=null&&far.actuator()&&outletLinks.contains(farLink.id());
                    if(driven) {
                        int middle=reservoirs.size();reservoirs.add(junction(virtual--,.5*(reservoirs.get(a).elevation()+reservoirs.get(b).elevation()),seed,ambient));
                        var halves=sections.stream().map(g->scaled(g,.5)).toList();
                        pipes.add(new PassiveNetwork.Pipe(pipeId,from,middle,halves,outlet.control).withActuatorArea(halves.getFirst().area()));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,outletStart,Half.ENTERS);
                        pipeId=runIdentity(run,linkOwner,1);if(!pipeIdentities.add(pipeId))throw new IllegalStateException("Compiled pipe identity collision");
                        pipes.add(new PassiveNetwork.Pipe(pipeId,to,middle,halves,control(far,compiled.switchedOff().keySet())).withPorts(farPort,PassiveNetwork.PhasePort.BULK));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,!outletStart,Half.ENTERS);
                    } else {
                        pipes.add(new PassiveNetwork.Pipe(pipeId,from,to,sections,outlet.control).withPorts(PassiveNetwork.PhasePort.BULK,farPort)
                                .withForbiddenDirections(checkRestrictions(start,end,startLink,endLink,points,outletEnd)).withActuatorArea((outletStart?sections.getFirst():sections.getLast()).area()));
                        mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,outletStart);
                        // A converter's fill meets its vessel directly (batch 2026-11-12-fluid-conversion): the run is that tank's connection.
                        if(far!=null&&far.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(far.id,k->new HashMap<>()).put(pipeId,tankContacts.get(farLink.id()));
                    }
                } else if(burnerStart||burnerEnd) {
                    // A fired heater's burners (batch 2026-11-09-furnace-fuel-power) or a flare's tip (2026-11-09-flare-stack): the run into the firebox carries the
                    // burners' fuel valve, stated toward it; a valve, pump or compressor driving the run's other end keeps its
                    // own half, as two driven ends do.
                    var burner=burnerEnd?end:start;var feeder=burnerEnd?start:end;var feederLink=burnerEnd?startLink:endLink;
                    var sinkValve=burner.valvedSink()?burner.control:FlowControl.ControlValve.blanket();var sinkPort=burnerEnd?endPort:startPort;
                    int sink=burnerEnd?b:a,source=burnerEnd?a:b;var sourcePort=burnerEnd?startPort:endPort;
                    // A flare's tip bore is the run's last section (owner D6), as a chimney's stack is: an open tip passes what the
                    // pressure behind it drives through it.
                    if(burner.flare()){var all=new ArrayList<>(sections);if(burnerEnd)all.add(burner.geometry());else all.addFirst(burner.geometry());sections=List.copyOf(all);}
                    boolean driven=feeder!=null&&feeder.actuator()&&outletLinks.contains(feederLink.id());
                    if(driven) {
                        int middle=reservoirs.size();reservoirs.add(junction(virtual--,.5*(reservoirs.get(a).elevation()+reservoirs.get(b).elevation()),seed,ambient));
                        var halves=sections.stream().map(g->scaled(g,.5)).toList();
                        pipes.add(new PassiveNetwork.Pipe(pipeId,source,middle,halves,control(feeder,compiled.switchedOff().keySet())).withPorts(sourcePort,PassiveNetwork.PhasePort.BULK));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,burnerEnd,Half.ENTERS);
                        pipeId=runIdentity(run,linkOwner,1);if(!pipeIdentities.add(pipeId))throw new IllegalStateException("Compiled pipe identity collision");
                        pipes.add(new PassiveNetwork.Pipe(pipeId,middle,sink,halves,sinkValve).withPorts(PassiveNetwork.PhasePort.BULK,sinkPort).withActuatorArea(halves.getLast().area()));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,burnerEnd,Half.LEAVES);
                        // The half into a blanketed vessel is that vessel's connection: its face, as any tank connection has.
                        if(burner.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(burner.id,k->new HashMap<>()).put(pipeId,tankContacts.get((burnerEnd?endLink:startLink).id()));
                    } else {
                        pipes.add(new PassiveNetwork.Pipe(pipeId,source,sink,sections,sinkValve).withPorts(sourcePort,sinkPort)
                                .withForbiddenDirections(checkRestrictions(start,end,startLink,endLink,points,burnerStart)).withActuatorArea((burnerEnd?sections.getLast():sections.getFirst()).area()));
                        mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,burnerEnd);
                        // Either end may be a tank: a blanketed vessel, or a tank feeding the valve or the burners.
                        if(start!=null&&start.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(start.id,k->new HashMap<>()).put(pipeId,tankContacts.get(startLink.id()));
                        if(end!=null&&end.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(end.id,k->new HashMap<>()).put(pipeId,tankContacts.get(endLink.id()));
                    }
                } else {
                    if(start!=null&&start.chimney()||end!=null&&end.chimney()) {
                        // A chimney's stack (batch 2026-11-10-chimney) is the last section of the run into its tip.
                        var all=new ArrayList<>(sections);if(end!=null&&end.chimney())all.add(end.geometry());else all.addFirst(start.geometry());sections=List.copyOf(all);
                    }
                    if(fromStart&&fromEnd) {
                        int middle=reservoirs.size();reservoirs.add(junction(virtual--,.5*(reservoirs.get(a).elevation()+reservoirs.get(b).elevation()),seed,ambient));
                        var halves=sections.stream().map(g->scaled(g,.5)).toList();
                        pipes.add(new PassiveNetwork.Pipe(pipeId,a,middle,halves,control(start,compiled.switchedOff().keySet())).withPorts(startPort,PassiveNetwork.PhasePort.BULK));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,true,Half.ENTERS);
                        pipeId=runIdentity(run,linkOwner,1);if(!pipeIdentities.add(pipeId))throw new IllegalStateException("Compiled pipe identity collision");
                        pipes.add(new PassiveNetwork.Pipe(pipeId,b,middle,halves,control(end,compiled.switchedOff().keySet())).withPorts(endPort,PassiveNetwork.PhasePort.BULK));mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,false,Half.ENTERS);
                    } else {
                        // The ports follow the ends through the swap: a run driven from its end is stated from b to a.
                        pipes.add(new PassiveNetwork.Pipe(pipeId,fromEnd?b:a,fromEnd?a:b,sections,fromStart?control(start,compiled.switchedOff().keySet()):fromEnd?control(end,compiled.switchedOff().keySet()):new FlowControl.Passive())
                                .withPorts(fromEnd?endPort:startPort,fromEnd?startPort:endPort)
                                .withForbiddenDirections(checkRestrictions(start,end,startLink,endLink,points,fromEnd)));
                        mapViews(views,run,linkOwner,linkDirections,physical,islandIndex,pipeId,!fromEnd);
                        // A tank is never an actuator, so only a run with at most one driven end has a tank end.
                        if(start!=null&&start.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(start.id,k->new HashMap<>()).put(pipeId,tankContacts.get(startLink.id()));
                        if(end!=null&&end.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(end.id,k->new HashMap<>()).put(pipeId,tankContacts.get(endLink.id()));
                    }
                }
                // Where the run climbs over both its ends; both halves of one a valve splits take the whole run's highest point.
                if(run.crest()>Math.max(reservoirs.get(a).elevation(),reservoirs.get(b).elevation()))for(int p=firstPipe;p<pipes.size();p++)pipes.set(p,pipes.get(p).withCrest(run.crest()));
                // A vessel stands at its own block's height for every pressure; what runs down out of it on its own starts at its nozzle's.
                nozzled(pipes,firstPipe,a,reservoirs.get(a),start,startLink,tankContacts);nozzled(pipes,firstPipe,b,reservoirs.get(b),end,endLink,tankContacts);
                if(guardStart!=null&&guardStart==run.first()&&inwardLinks.contains(startLink.id()))towardInlet(views,run,linkOwner,pipes,firstPipe);
                if(hasDiverters)mapDiverters(pipeDiverters,run,byLink,linkDirections,physical,pipes,firstPipe,a,b);
                // Each end of the run on a device's own junction moves there, whatever law the run carries: the run's pipe at that end.
                ownJunction(start,startLink,run.first(),endPipe(pipes,firstPipe,a),points,outletLinks,motiveLinks,positiveFilterEdges,motiveEdges);
                ownJunction(end,endLink,run.second(),endPipe(pipes,firstPipe,b),points,outletLinks,motiveLinks,positiveFilterEdges,motiveEdges);
                // A valve can split a run. The pipe actually incident to each physical end owns its contact.
                recordBoundaryContact(boundaryContacts, boundaryLinks.get(new BoundaryEnd(run.first(), startLink.id())),
                        run.first(), a, pipes, firstPipe);
                recordBoundaryContact(boundaryContacts, boundaryLinks.get(new BoundaryEnd(run.second(), endLink.id())),
                        run.second(), b, pipes, firstPipe);
            }
            // An open relief outlet (batch 2026-11-11-gas-blanketing): nothing is piped to it, so the valve relieves through a
            // stub to the atmosphere, a void at the ambient ({@code idleSeed}) where the outlet stands. What enters it is booked
            // there, as at every void.
            for(long id:new TreeSet<>(members)) {
                var device=physical.get(id);var relief=reliefs.get(id);
                if(device==null||relief==null||piped.contains(id)||!indices.containsKey(id))continue;
                Direction face;PassiveNetwork.PhasePort port;int y;
                if(device.kind==TopologyCompiler.Kind.RESERVOIR){var p=device.reliefPort();if(p==null)continue;face=p.face;port=p.port;y=p.cell.y()+face.y;}
                else if(device.kind==TopologyCompiler.Kind.PIPE&&relief.face()!=null){face=relief.face();port=PassiveNetwork.PhasePort.BULK;y=device.position.y()+face.y;}
                else continue;
                if(idleSeed==null)throw new IllegalArgumentException("An open relief outlet needs the ambient's state");
                int sink=reservoirs.size();reservoirs.add(new PassiveNetwork.Reservoir(virtual--,y,idleSeed,PassiveNetwork.NodeKind.VOID));
                long stub=reliefIdentity(id);if(!pipeIdentities.add(stub))throw new IllegalStateException("Compiled pipe identity collision");
                pipes.add(new PassiveNetwork.Pipe(stub,indices.get(id),sink,List.of(RELIEF_STUB),new FlowControl.PressureValve(relief.pressure())).withPorts(port,PassiveNetwork.PhasePort.BULK).withActuatorArea(RELIEF_STUB.area()));
                reliefPipes.add(stub);
                if(device.kind==TopologyCompiler.Kind.RESERVOIR)contacts.computeIfAbsent(id,k->new HashMap<>()).put(stub,new Contact(device.reliefPort().cell(),face));
            }
            // A filter's cake and a heat side's passage each own a pipe between the device's node and a junction of their own
            // (batch 2026-10-27-heat-exchanger-design: the side's junction stands at its outlet).
            for(long id:new TreeSet<>(members))if(physical.containsKey(id)&&(physical.get(id).filter()||physical.get(id).kind==TopologyCompiler.Kind.HEAT_SIDE)){
                int negative=indices.get(id),positive=reservoirs.size();var device=physical.get(id);
                boolean side=device.kind==TopologyCompiler.Kind.HEAT_SIDE;
                double elevation=side?device.ports.stream().filter(p->p.role==ConnectionRole.OUTLET).findFirst().orElseThrow().cell.y:device.position.y;
                reservoirs.add(junction(virtual--,elevation,seed,ambient));
                var positiveEdges=positiveFilterEdges.getOrDefault(id,Set.of());
                for(int i=0;i<pipes.size();i++){var p=pipes.get(i);if(positiveEdges.contains(p.id()))pipes.set(i,moved(p,p.first()==negative?positive:p.first(),p.second()==negative?positive:p.second()));}
                long identity=side?sideIdentity(id):filterIdentity(id);
                // The side's heat law (W5: an air cooler against its air) rides on its passage; a side waiting for its partner has none.
                // A fouled side (WP5): its films behind the deposit, its passage narrowed by it; a clean side as it was.
                int level=side?fouling.getOrDefault(id,0):0;double rf=level*com.wormzjl.icheme.science.integrity.FoulingLaw.STEP;
                var own=side?new PassiveNetwork.Pipe(identity,negative,positive,level==0?device.geometry:device.geometry.narrowed(com.wormzjl.icheme.science.integrity.FoulingLaw.thickness(rf)))
                        .withHeat(level==0?device.heat.heatSide():device.heat.heatSide(rf))
                        :new PassiveNetwork.Pipe(identity,negative,positive,device.geometry).withFilter(filterStock.getOrDefault(id,InlineFilter.empty()));
                // A heat side whose wall failed (WP2): its passage closed both ways, a fitting's restriction.
                pipes.add(side&&closedSides.contains(id)?own.withForbiddenDirections(3):own);
                views.put(id,List.of(new View(islandIndex,identity,true)));
            }
            // A steam ejector (batch 2026-11-10-steam-ejector-flow): its mover from its suction node to its discharge junction,
            // and its nozzle's throat from its motive junction to the same, the equivalent throat whose velocity cap passes its
            // steam (EJECTOR_FLOW_PLAN.md section 2.4; the owner's 100 m/s cap, no choke law).
            for(long id:new TreeSet<>(members))if(physical.containsKey(id)&&physical.get(id).kind==TopologyCompiler.Kind.EJECTOR){
                var device=physical.get(id);var ejector=(FlowControl.Ejector)device.control;
                int suctionNode=indices.get(id),discharge=reservoirs.size(),motive=discharge+1;
                reservoirs.add(junction(virtual--,device.ports.stream().filter(p->p.role==ConnectionRole.DISCHARGE).findFirst().orElseThrow().cell.y,seed,ambient));
                reservoirs.add(junction(virtual--,device.ports.stream().filter(p->p.role==ConnectionRole.INLET).findFirst().orElseThrow().cell.y,seed,ambient));
                var leaving=positiveFilterEdges.getOrDefault(id,Set.of());var arriving=motiveEdges.getOrDefault(id,Set.of());
                for(int i=0;i<pipes.size();i++){var p=pipes.get(i);int to=leaving.contains(p.id())?discharge:arriving.contains(p.id())?motive:-1;if(to<0)continue;
                    pipes.set(i,moved(p,p.first()==suctionNode?to:p.first(),p.second()==suctionNode?to:p.second()));}
                pipes.add(new PassiveNetwork.Pipe(ejectorIdentity(id),suctionNode,discharge,List.of(ejectorBody(ejector)),ejector));
                pipes.add(new PassiveNetwork.Pipe(motiveIdentity(id),motive,discharge,List.of(ejectorNozzle(ejector)),FlowControl.ControlValve.ejector()));
                views.put(id,List.of(new View(islandIndex,ejectorIdentity(id),true)));
            }
            if(!fuelReceivers.isEmpty()) {
                // The fuel nozzle admits fuel but cannot return the receiver's stock to a depressurized supply.
                for(int e=0;e<pipes.size();e++) {
                    var pipe=pipes.get(e);
                    int forbidden=pipe.forbiddenDirections();
                    if(fuelReceivers.containsKey(pipe.first()))forbidden|=1;
                    if(fuelReceivers.containsKey(pipe.second()))forbidden|=2;
                    if(forbidden!=pipe.forbiddenDirections())pipes.set(e,pipe.withForbiddenDirections(forbidden));
                }
                // Compile the internal valve even when the FUEL nozzle has no external connection.
                for(var entry:fuelReceivers.entrySet()) {
                    var receiver=entry.getValue();
                    long sinkId=burnerSinkIdentity(receiver.id),pipeId=burnerPipeIdentity(receiver.id);
                    var firebox=boundaryStates.get(sinkId);
                    if(firebox==null||firebox.id()!=sinkId||firebox.kind()!=PassiveNetwork.NodeKind.VOID||firebox.elevation()!=receiver.position.y)
                        throw new IllegalArgumentException("Missing or incompatible firebox state for burner "+receiver.id);
                    if(!pipeIdentities.add(pipeId))throw new IllegalStateException("Compiled pipe identity collision");
                    int sink=reservoirs.size();
                    reservoirs.add(firebox);
                    int forbidden=receiver.held||receiver.suspendedBy!=0?3:2;
                    pipes.add(new PassiveNetwork.Pipe(pipeId,entry.getKey(),sink,receiver.geometry,receiver.control).withForbiddenDirections(forbidden));
                }
            }
            // A check valve is no node, and belongs to the network of each of its sides.
            var ids=new TreeSet<Long>();for(long id:members){var valve=physical.containsKey(id)?null:physical.get(UnitPorts.device(id));if(physical.containsKey(id)||valve!=null&&valve.parts())ids.add(valve==null?id:valve.id);}
            Optional<String> error=ids.stream().filter(compiled.switchedOff()::containsKey).findFirst().map(id->diagnostics.get(id));
            for(int e=0;e<pipes.size();e++){var pipe=pipes.get(e);if(pipe.control() instanceof FlowControl.Valve&&!reliefPipes.contains(pipe.id())){var actuator=physical.get(reservoirs.get(pipe.first()).id());if(actuator!=null)pipes.set(e,pipe.withActuatorArea(actuator.geometry().area()));}}
            for(int p=0;p<pipes.size();p++){
                var pipe=pipes.get(p);var measurementPoints=new ArrayList<PassiveNetwork.Pipe.ObservationPoint>();
                for(long host:flowmeters){var device=physical.get(host);if(device==null)continue;
                    if(device.actuator()&&reservoirs.get(pipe.first()).id()==host&&pipe.control() instanceof FlowControl.Valve){
                        measurementPoints.add(new PassiveNetwork.Pipe.ObservationPoint(host,0,device.position().y(),false));continue;
                    }
                    if(device.actuator())continue;
                    for(var view:views.getOrDefault(host,List.of()))if(view.islandIndex()==islandIndex&&view.pipeId()==pipe.id()&&Double.isFinite(view.tap()))
                        measurementPoints.add(new PassiveNetwork.Pipe.ObservationPoint(host,view.tap(),device.position().y(),!view.positive()));
                }
                if(!measurementPoints.isEmpty())pipes.set(p,pipe.withObservationPoints(measurementPoints));
            }
            islands.add(new Island(ids, new PassiveNetwork(reservoirs, pipes), error, boundaryContacts, pipeDiverters));
        }
        for(var d:physical.values())if(d.kind==TopologyCompiler.Kind.PIPE&&!views.containsKey(d.id))diagnostics.putIfAbsent(d.id,"NO FLOW: unconnected pipe");
        // An unconnected filter still owns its cake. Equal fixed property ports have exactly zero flow
        // and no finite fluid ownership; they keep the filter's simulation clock available for later edits. A filter on a
        // dead-end branch (owner decision D18, NetworkReduction step 2) is one of them: its cake stays, frozen, until a
        // topology event gives its branch a destination.
        for(var device:physical.values())if(device.filter()&&!views.containsKey(device.id)){
            boolean deadEnd=diagnostics.containsKey(device.id);
            if(idleSeed==null)throw new IllegalArgumentException("Disconnected filter needs a zero-flow property seed");
            long identity=filterIdentity(device.id);int island=islands.size();double y=device.position.y;
            var dormant=new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(virtual--,y,idleSeed,PassiveNetwork.NodeKind.GENERATOR),new PassiveNetwork.Reservoir(virtual--,y,idleSeed,PassiveNetwork.NodeKind.VOID)),
                    List.of(new PassiveNetwork.Pipe(identity,0,1,device.geometry).withFilter(filterStock.getOrDefault(device.id,InlineFilter.empty())).withBlockedDirections(3)));
            islands.add(new Island(Set.of(device.id),dormant,Optional.empty()));views.put(device.id,List.of(new View(island,identity,true)));diagnostics.put(device.id,deadEnd?"NO FLOW: dead-end filter":"NO FLOW: disconnected filter");
        }
        return new Compiled(islands,views,diagnostics,contacts);
    }
    private static void recordBoundaryContact(Map<BoundaryEnd, Contact> contacts, Contact contact, long device,
                                              int node, List<PassiveNetwork.Pipe> pipes, int firstPipe) {
        if (contact == null) return;
        for (int i = firstPipe; i < pipes.size(); i++) {
            var pipe = pipes.get(i);
            if (pipe.first() == node || pipe.second() == node) {
                contacts.put(new BoundaryEnd(device, pipe.id()), contact);
                return;
            }
        }
    }

    /** Restrictions are in the run's traversal order, then swapped with a discharge-driven end. */
    private static int checkRestrictions(Device start,Device end,TopologyCompiler.Link first,TopologyCompiler.Link last,Map<Long,Point> points,boolean reversed) {
        int mask=0;
        if(start!=null&&start.cutoff==Cutoff.CHECK)mask|=positiveSide(start,points.get(other(first,start.id)))?2:1;
        if(end!=null&&end.cutoff==Cutoff.CHECK)mask|=positiveSide(end,points.get(other(last,end.id)))?1:2;
        return reversed?((mask&1)<<1)|((mask&2)>>1):mask;
    }
    /** Both directions of the run out of a unit's safety outlet {@code node} that gives nothing of its own (a desalter's, on its pressure valve's law); none otherwise. */
    private static int closed(long node, FlowControl valve) {
        return UnitPorts.reliefOwner(node) != 0 && !(valve instanceof FlowControl.ControlValve) ? 3 : 0;
    }
    private static long other(TopologyCompiler.Link link,long id){return link.first()==id?link.second():link.first();}
    /** Pipe {@code p} between nodes {@code first} and {@code second}, everything else kept: a run end moved onto a device's own junction. */
    /** States on the pipe of {@code pipes} from {@code from} on that joins vessel {@code device} at node {@code node} the height of the nozzle {@code link} meets, where that is not the vessel's own; any other device has none. */
    private static void nozzled(List<PassiveNetwork.Pipe> pipes,int from,int node,PassiveNetwork.Reservoir vessel,Device device,TopologyCompiler.Link link,Map<Long,Contact> nozzles) {
        if(device==null||device.kind!=TopologyCompiler.Kind.RESERVOIR||!nozzles.containsKey(link.id()))return;
        double height=nozzles.get(link.id()).cell().y();if(height==vessel.elevation())return;
        for(int p=from;p<pipes.size();p++){var pipe=pipes.get(p);if(pipe.first()==node||pipe.second()==node)pipes.set(p,pipe.withNozzle(height));}
    }
    private static PassiveNetwork.Pipe moved(PassiveNetwork.Pipe p,int first,int second){return new PassiveNetwork.Pipe(p.id(),first,second,p.sections(),p.control(),p.blockedDirections(),p.filter(),p.firstPort(),p.secondPort(),p.forbiddenDirections(),p.observationPoints(),p.actuatorArea(),p.heat(),p.reactionHeat(),p.crest(),p.nozzle());}
    /** The id of the first of the run's pipes, from {@code firstPipe} on, with an end at node {@code node}: the pipe at that end of a run a valve split. */
    private static long endPipe(List<PassiveNetwork.Pipe> pipes,int firstPipe,int node) {
        for(int i=firstPipe;i<pipes.size();i++)if(pipes.get(i).first()==node||pipes.get(i).second()==node)return pipes.get(i).id();
        throw new IllegalStateException("A compiled run has no pipe at its end");
    }
    /**
     * Books pipe {@code pipeId}, the run's pipe at its end {@code runEnd} on {@code device} through {@code link}, onto the
     * device's own junction where that end leaves one: a filter's positive side, a heat side's outlet, an ejector's
     * discharge; an ejector's motive run ends at its motive junction. Every run end is booked here, whatever law its run
     * carries (batch 2026-11-24-test-world-desalter, e1): a run from a heat side's outlet into a vessel's built-in inlet valve,
     * or into a firebox's burners or a vessel's blanket valve, leaves the side's outlet junction, as a plain run does.
     */
    private static void ownJunction(Device device,TopologyCompiler.Link link,long runEnd,long pipeId,Map<Long,Point> points,Set<Long> outletLinks,Set<Long> motiveLinks,Map<Long,Set<Long>> positiveFilterEdges,Map<Long,Set<Long>> motiveEdges) {
        if(device==null)return;
        if(device.filter()&&positiveSide(device,points.get(other(link,runEnd))))positiveFilterEdges.computeIfAbsent(device.id,k->new HashSet<>()).add(pipeId);
        if(device.kind==TopologyCompiler.Kind.HEAT_SIDE&&outletLinks.contains(link.id()))positiveFilterEdges.computeIfAbsent(device.id,k->new HashSet<>()).add(pipeId);
        if(device.kind==TopologyCompiler.Kind.EJECTOR&&outletLinks.contains(link.id()))(motiveLinks.contains(link.id())?motiveEdges:positiveFilterEdges).computeIfAbsent(device.id,k->new HashSet<>()).add(pipeId);
    }
    /**
     * The port a run end compiles to: at a tank, the port its link leaves the tank by ({@link Device#portAt}); every other
     * end BULK. A run of one link from a junction into a tank has that link at both ends; only the tank's end is a port.
     */
    private static PassiveNetwork.PhasePort endPort(Device end,TopologyCompiler.Link link,Map<Long,PassiveNetwork.PhasePort> tankPorts) {
        return end!=null&&end.kind==TopologyCompiler.Kind.RESERVOIR?tankPorts.getOrDefault(link.id(),PassiveNetwork.PhasePort.BULK):PassiveNetwork.PhasePort.BULK;
    }
    /** A generator or a void: a boundary whose state nothing in the network changes, shared by every island that reaches it. */
    static boolean fixedBoundary(Device device){return device!=null&&device.fixed();}
    static Direction opposite(Direction d){return switch(d){case DOWN->Direction.UP;case UP->Direction.DOWN;case NORTH->Direction.SOUTH;case SOUTH->Direction.NORTH;case WEST->Direction.EAST;case EAST->Direction.WEST;};}
    /**
     * The pipe line through pipe {@code start} (the pipeline tool's sneak-use), as a plant's line runs from one item of
     * equipment to the next: the pipes its runs reach through mechanical joints, its valves open or closed. A tee belongs
     * to the run it continues: the line goes straight through a junction (a pipe of three or more joints) and stops before
     * one it would enter from the side, so a branch is a line of its own. An inline pump or compressor is a machine between
     * two lines and belongs to neither. From a junction the line takes each straight run through it. A rack lane is a
     * pipe like any other: the line meets its neighbours as the network does ({@link #across}, {@link Device#joins}), so
     * it runs along its lane and through a transition pipe, and parallel lanes stay apart. Returns the pipes in walk
     * order, {@code start} first, or null when there are more than {@code limit}.
     */
    static List<Device> line(java.util.function.Function<Position,Device> at,Device start,int limit) {
        var line=new ArrayList<Device>(List.of(start));
        if(start.control() instanceof FlowControl.Mover)return line;
        var seen=new HashSet<>(Set.of(start.id()));
        // Each step: the next device of the line and the direction the line goes on in to reach it.
        var steps=new ArrayDeque<Map.Entry<Device,Direction>>();
        var first=joints(at,start);
        for(var e:first.entrySet())if(first.size()<3||first.containsKey(opposite(e.getKey())))steps.add(Map.entry(e.getValue(),e.getKey()));
        while(!steps.isEmpty()) {
            var step=steps.poll();var next=step.getKey();var d=step.getValue();
            if(next.kind!=TopologyCompiler.Kind.PIPE||next.control() instanceof FlowControl.Mover||seen.contains(next.id()))continue;
            var joints=joints(at,next);boolean junction=joints.size()>2;
            if(junction&&!joints.containsKey(d))continue;
            seen.add(next.id());line.add(next);if(line.size()>limit)return null;
            if(junction)steps.add(Map.entry(joints.get(d),d));
            else for(var e:joints.entrySet())if(e.getKey()!=opposite(d))steps.add(Map.entry(e.getValue(),e.getKey()));
        }
        return line;
    }
    /** The neighbours pipe {@code pipe} meets mechanically, by face, whatever its valves' or switches' state. */
    private static Map<Direction,Device> joints(java.util.function.Function<Position,Device> at,Device pipe) {
        var joints=new EnumMap<Direction,Device>(Direction.class);
        for(var d:Direction.values()) {
            if(!pipe.mechanicallyConnects(d))continue;
            var other=across(at,x->x,pipe,pipe.position(),d);
            if(other==null||!pipe.mechanicallyJoins(other,pipe.position(),d))continue;
            // Each must meet the other: a plain pipe meets one lane across a rack face (across), not every lane jointed to it.
            var back=across(at,x->x,other,other.ports().isEmpty()?other.position():pipe.position().offset(d),opposite(d));
            if(back!=null&&back.id()==pipe.id())joints.put(d,other);
        }
        return joints;
    }
    /**
     * The faces {@code device} meets a neighbour through as built (batch 2026-11-09-drawn-connections), a bit per
     * {@link Direction} ordinal: each face it connects through mechanically where the device {@link #across} finds there
     * {@link Device#mechanicallyJoins} it, as {@link #compile} links them, whatever valves, cutoffs and switches say. A
     * running column's ports are left out, so a column that starts or stops changes nothing here. A block draws joined
     * exactly these faces: the drawing has no rule of its own. A device with ports meets pipes at its ports, which its own
     * cells draw, so it has none here. Reads the registry alone, never a block.
     */
    public static int builtFaces(java.util.function.Function<Position,Device> at,Device device) {
        return builtFaces(at,device,(cell,outward)->false);
    }
    /**
     * {@link #builtFaces(java.util.function.Function,Device)}, a pipe also joined through a face where no device stands
     * across it but a structure's nozzle does ({@code nozzle}: whether a cell is the flange cell of a nozzle that faces
     * the given way, {@code StructureNozzles#faces}; batch 2026-11-16-review-plant-sizing, NOZZLE_JOIN_REVIEW.md): a
     * structure that is no fluid device, a column, has no registration, so only its nozzles say where a pipe meets it. The
     * pipe joins it as it would a device: through a joint of its own. A rack lane and a device with ports never do.
     * Where no device stands across the face, a hidden port in the next cell's port lane that joins back through it does
     * too (batch 2026-12-10-test-world-utilities): a cooling tower's MAKEUP and BLOWDOWN nozzles are served by outer ports
     * in their own cells' port lane, a fluid device's nozzles that no registration's ports and no structure record name. A
     * running column's port shares its cell with the valve it holds, which keeps deciding.
     * Nothing the network compiles reads this: islands and joins are unchanged.
     */
    public static int builtFaces(java.util.function.Function<Position,Device> at,Device device,java.util.function.BiPredicate<Position,Direction> nozzle) {
        if(!device.ports.isEmpty())return 0;
        java.util.function.Function<Position,Device> built=p->p.lane()==PORT_LANE?null:at.apply(p);
        boolean meetsNozzles=device.kind==TopologyCompiler.Kind.PIPE&&device.position.lane()==0;
        int faces=0;
        for(var d:Direction.values()) {
            if(!device.mechanicallyConnects(d))continue;
            var other=across(built,x->x,device,device.position,d);
            if(other!=null?device.mechanicallyJoins(other,device.position,d):meetsNozzles&&(nozzle.test(device.position.offset(d),opposite(d))||hiddenPortMeets(at,device,d)))faces|=1<<d.ordinal();
        }
        return faces;
    }
    /** Whether a hidden port stands in the port lane of the cell beyond {@code device}'s face {@code d} and joins it back there. */
    private static boolean hiddenPortMeets(java.util.function.Function<Position,Device> at,Device device,Direction d) {
        var port=at.apply(device.position.offset(d).withLane(PORT_LANE));
        return port!=null&&device.mechanicallyJoins(port,device.position,d);
    }
    /** Independent edits must not renumber a different island's last-interval debug history. */
    private static long runIdentity(TopologyCompiler.Run run,Map<Long,Long> owners,int part) {
        long hash=0xcbf29ce484222325L;hash=(hash^run.first())*0x100000001b3L;hash=(hash^run.second())*0x100000001b3L;
        for(var segment:run.segments())hash=(hash^owners.get(segment.linkId()))*0x100000001b3L;
        hash=(hash^part)*0x100000001b3L;return (hash&Long.MAX_VALUE)==0?1:hash&Long.MAX_VALUE;
    }
    private static FlowControl control(Device device,Set<Long> switchedOff) {
        if(device.control instanceof FlowControl.Pump pump&&switchedOff.contains(device.id))return new FlowControl.Pump(0,pump.maximumAddedPressure());
        if(device.control instanceof FlowControl.Compressor compressor&&switchedOff.contains(device.id))return compressor.withDisplacement(0);
        if(device.control instanceof FlowControl.Machine machine&&switchedOff.contains(device.id))return machine.withSpeed(0);
        return device.control;
    }
    /** The link by which flow leaves each mover and each inline check valve ({@link TopologyCompiler#compile}). */
    private static Map<Long,Long> oneWayOutlets(List<TopologyCompiler.Link> links,Map<Long,Direction> directions,Set<Long> outletLinks,Map<Long,Device> physical) {
        var outlets=new HashMap<Long,Long>();
        for(var link:links)for(boolean first:new boolean[]{true,false}) {
            var d=physical.get(first?link.first():link.second());if(d==null)continue;
            var kind=d.hydraulicKind();boolean mover=kind==TopologyCompiler.Kind.PUMP||kind==TopologyCompiler.Kind.COMPRESSOR,check=d.cutoff==Cutoff.CHECK&&!d.parts();
            var out=directions.get(link.id());if(out!=null&&!first)out=opposite(out);
            if(mover?outletLinks.contains(link.id()):check&&out==d.facing)outlets.put(d.id,link.id());
        }
        return outlets;
    }
    private static boolean positiveSide(Device device,Point neighbor){var p=device.position;var d=device.facing;return (neighbor.x-p.x)*d.x+(neighbor.y-p.y)*d.y+(neighbor.z-p.z)*d.z>0;}
    /**
     * A device's half of its link to {@code line}: half its own geometry, except that a pump, compressor or valve takes the
     * bore and roughness of the pipe it is joined to (owner decision 2026-10-16, batch 2026-10-15-custom-equipment-rendering:
     * their nozzles match the line, as on a plant). It keeps its own length and minor loss. Equal bores give the old doubles.
     */
    private static PipeResistance.Geometry half(Device device,Device line) {
        var g=device.geometry;
        // A heat side's geometry is its passage, which its own pipe carries ({@link #sideIdentity}); its nozzles are 1 m stubs
        // at the line's bore, as an actuator's are.
        if(device.kind==TopologyCompiler.Kind.HEAT_SIDE||device.kind==TopologyCompiler.Kind.EJECTOR)g=new PipeResistance.Geometry(1,line.geometry.diameter(),line.geometry.roughness(),0);
        if(device.kind!=TopologyCompiler.Kind.PIPE&&device.actuator()&&line.kind==TopologyCompiler.Kind.PIPE)g=new PipeResistance.Geometry(g.length(),line.geometry.diameter(),line.geometry.roughness(),g.minorLoss());
        return scaled(g,.5);
    }
    /** An ejector's body as a section, suction to discharge: 1 m at its suction's bore. */
    static PipeResistance.Geometry ejectorBody(FlowControl.Ejector ejector) {
        return new PipeResistance.Geometry(1,ejector.design().suction(),PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    }
    /** An ejector's motive valve's section: 1 m at its motive nozzle's bore ({@link com.wormzjl.icheme.science.machine.SteamEjector#motiveBore}). */
    static PipeResistance.Geometry ejectorNozzle(FlowControl.Ejector ejector) {
        return new PipeResistance.Geometry(1,ejector.design().motiveBore(),PipeResistance.DEFAULT_ROUGHNESS_METRES,0);
    }
    /**
     * A boundary's link: half its neighbour's geometry, as always, with a generator's own minor loss on top where it has one
     * (a gas intake's or a water intake's entry loss, batch 2026-11-15-fluid-interfaces, W2), and a one-block sink's (a
     * passive void without ports: a waste outfall's exit loss, batch 2026-11-18-water-intake-outfall). Every other generator
     * and one-block sink has none, and a vessel's or a structure's sink link is its neighbour's half as before: bit for bit.
     */
    private static PipeResistance.Geometry boundaryHalf(Device owner,Device boundary) {
        var half=scaled(owner.geometry,.5);
        boolean sink=boundary.kind==TopologyCompiler.Kind.VOID&&boundary.heat==null&&boundary.control instanceof FlowControl.Passive&&boundary.ports.isEmpty()&&boundary.position.lane()==0;
        double own=boundary.kind==TopologyCompiler.Kind.GENERATOR||sink?boundary.geometry.minorLoss():0;
        return own>0?new PipeResistance.Geometry(half.length(),half.diameter(),half.roughness(),half.minorLoss()+own,half.channels()):half;
    }
    private static PipeResistance.Geometry scaled(PipeResistance.Geometry g,double fraction){return new PipeResistance.Geometry(g.length()*fraction,g.diameter(),g.roughness(),g.minorLoss()*fraction,g.channels());}

    /** Records the diverter nodes a run folded. A split run's physical midpoint divides its waypoints between the generated pipes. */
    private static void mapDiverters(Map<Long,List<DiverterWaypoint>> result,TopologyCompiler.Run run,Map<Long,TopologyCompiler.Link> links,
                                     Map<Long,Direction> directions,Map<Long,Device> physical,List<PassiveNetwork.Pipe> pipes,int firstPipe,
                                     int firstNode,int secondNode) {
        boolean split=pipes.size()>firstPipe+1;
        var first=pipes.get(firstPipe);
        var second=split?pipes.get(firstPipe+1):first;
        if(split&&first.first()!=firstNode&&first.second()!=firstNode){
            var swap=first;
            first=second;
            second=swap;
        }
        double total=run.segments().stream().mapToDouble(s->s.geometry().length()).sum();
        double distance=0;
        for(var segment:run.segments()) {
            distance+=segment.geometry().length();
            var link=links.get(segment.linkId());
            long next=segment.forward()?link.second():link.first();
            var device=physical.get(next);
            if(next==run.second()||device==null||device.kind!=TopologyCompiler.Kind.DIVERTER_VALVE)continue;
            double fraction=distance/total;
            boolean firstHalf=!split||fraction<=.5;
            var pipe=firstHalf?first:second;
            boolean forward=firstHalf?pipe.first()==firstNode:pipe.second()==secondNode;
            if(split)fraction=firstHalf?fraction*2:(fraction-.5)*2;
            if(!forward)fraction=1-fraction;
            var direction=directions.get(segment.linkId());
            if(direction==null)continue;
            var entering=segment.forward()?opposite(direction):direction;
            boolean firstFacesInlet=(entering==device.facing)==forward;
            var waypoint=new DiverterWaypoint(next,fraction,firstFacesInlet,diverterOutlet(device.facing,device.joints));
            result.computeIfAbsent(pipe.id(),id->new ArrayList<>()).add(waypoint);
        }
    }

    /**
     * A run that starts at an inlet's port is stated against its only flow: a meter on it reads that flow as positive all the same. A flow loop whose meter stood before a unit's inlet, or before a check
     * valve once it was marked, refused it as a reverse flow.
     */
    private static void towardInlet(Map<Long,List<View>> views,TopologyCompiler.Run run,Map<Long,Long> owners,List<PassiveNetwork.Pipe> pipes,int firstPipe) {
        var own=new HashSet<Long>();for(var pipe:pipes.subList(firstPipe,pipes.size()))own.add(pipe.id());
        var devices=new HashSet<Long>();for(var segment:run.segments())devices.add(owners.get(segment.linkId()));
        for(long id:devices){var list=views.get(id);if(list!=null)list.replaceAll(v->own.contains(v.pipeId())?new View(v.islandIndex(),v.pipeId(),v.forward(),v.tap(),v.flowDirection(),!v.forward()):v);}
    }

    /** Which half of a run its pipe is: the whole of it, the half that enters its middle junction, or the one that leaves it for a unit's inlet, a burner or a marked check valve. */
    private enum Half {
        NONE,ENTERS,LEAVES;
        /** Where a place at {@code tap} of the run, along the pipe's own way, stands on the pipe; NaN on the other half. The pipes next to an inlet once read nothing: both halves were taken for ones that enter. */
        double tap(double tap) {
            return switch(this) {
                case NONE -> tap;
                case ENTERS -> tap<=.5?tap*2:Double.NaN;
                case LEAVES -> tap>=.5?tap*2-1:Double.NaN;
            };
        }
    }
    private static void mapViews(Map<Long,List<View>> views,TopologyCompiler.Run run,Map<Long,Long> owners,Map<Long,Direction> linkDirections,Map<Long,Device> physical,int island,long pipe,boolean forward) {mapViews(views,run,owners,linkDirections,physical,island,pipe,forward,Half.NONE);}
    private static void mapViews(Map<Long,List<View>> views,TopologyCompiler.Run run,Map<Long,Long> owners,Map<Long,Direction> linkDirections,Map<Long,Device> physical,int island,long pipe,boolean forward,Half half) {
        double total=run.segments().stream().mapToDouble(s->s.geometry().length()).sum(),cursor=0;var spans=new LinkedHashMap<Long,double[]>();
        var directions=new HashMap<Long,Direction>();
        for(var segment:run.segments()){
            long id=owners.get(segment.linkId());double start=cursor;cursor+=segment.geometry().length();var span=spans.get(id);if(span==null)spans.put(id,new double[]{start,cursor});else span[1]=cursor;
            var direction=linkDirections.get(segment.linkId());if(segment.forward()!=forward)direction=opposite(direction);
            // A corner has two local tangents and cannot carry a sight glass. Keep one mapping without inventing a direction.
            if(!directions.containsKey(id))directions.put(id,direction);else if(directions.get(id)!=direction)directions.put(id,null);
        }
        for(var segment:run.segments()) {
            long id=owners.get(segment.linkId());if(physical.get(id).kind!=TopologyCompiler.Kind.PIPE)continue;
            var span=spans.get(id);double tap=(span[0]+span[1])/(2*total);if(!forward)tap=1-tap;tap=half.tap(tap);var entry=new View(island,pipe,forward,tap,directions.get(id));var list=views.computeIfAbsent(id,ignored->new ArrayList<>());if(!list.contains(entry))list.add(entry);
        }
    }
}
