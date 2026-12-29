package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.integrity.Metallurgy;
import com.wormzjl.icheme.science.fluid.thermo.FluidMaterialCatalog;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.plant.still.BatchStill;
import net.minecraft.nbt.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import static org.junit.jupiter.api.Assertions.*;
import com.wormzjl.icheme.science.fluid.thermo.TestPhases;

/**
 * Backward compatibility of the fluid checkpoint (AGENTS.md, "Saves and data formats"; batch 2026-10-26-backward-compat):
 * a world whose state this build cannot use is rebuilt from its facts with every vessel's contents, every filter's cake,
 * the registry and the ledger exactly as saved; a changed property basis restates the contents and books the energy; a
 * facts section this build cannot read, or a save below the baseline schema, refuses the world; and every corpus image
 * under {@code compat/fluid/} still rebuilds to the totals it was written with.
 */
class FluidFactsCompatTest {
    private static final MaterialCatalog CATALOG=EventPathWorld.CATALOG;
    private static final String PACKAGE=FluidMaterialCatalog.networkPackage(CATALOG);
    private final FluidThermodynamics model=FluidTestSupport.networkModel();

    /**
     * Two vessels filled from a 3 bar, 340 K nitrogen generator through a filtered line, the generator then removed: a
     * closed line of two charged vessels, still exchanging, at its 600th tick.
     */
    private EventPathWorld world() {
        var world=new EventPathWorld();
        long generator=world.place(0,64,0,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,340,300000,FluidDeviceSpec.nitrogen(CATALOG).composition()),.05);
        for(int x=1;x<=3;x++)world.place(x,64,0,Kind.PIPE,Direction.EAST,.05);
        long first=world.place(4,64,0,Kind.RESERVOIR,Direction.EAST);
        for(int x=5;x<=6;x++)world.place(x,64,0,Kind.PIPE,Direction.EAST,.05);
        world.place(7,64,0,Kind.RESERVOIR,Direction.EAST);
        // Facts schema 2: a pipe laid beside the line with its joints along the line, so it does not join it.
        world.placeLaid(2,64,1,Direction.EAST,.05,1<<Direction.WEST.ordinal()|1<<Direction.EAST.ordinal());
        // And a rack lane on positions 2 and 3 of a rack facing east beside the second vessel's line: the lane field of a
        // position, the width and the points it meets its neighbours at.
        int along=1<<Direction.WEST.ordinal()|1<<Direction.EAST.ordinal();
        long points=RackGeometry.points(new RackGeometry.Rack(5,RackGeometry.STRAIGHT),new RackGeometry.Lane(2,2,along,along,PipeSizes.code(PipeSizes.outside(.1))));
        world.placeLane(5,64,1,3,2,points,Direction.EAST,.1,along);
        world.runTo(20);assertTrue(world.registry.installPipeFilter(generator+2,Direction.EAST));world.runTo(400);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(generator,null)),world.ledger.nextIdentity(),null);world.runTo(600);
        world.assertKeptUp("the saved line");
        var stock=contents(new FluidCheckpointCodec.Checkpoint(world.entries()));
        assertTrue(Arrays.stream(((PassiveNetwork.Inventory)stock.get(first)).moles()).sum()>10,"the generator charged the vessels: "+stock.get(first));
        return world;
    }
    private EventPathWorld corpusWorld(){
        var world=world();var g=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7);
        world.place(20,64,0,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(g.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(CATALOG).composition(),SlurryFeed.NONE,g.height(),false,g,null),.05);
        long valve=world.place(22,64,0,Kind.VALVE,Direction.EAST);
        var r=world.registry.registrations().get(valve);var d=r.device();
        var control=new FlowControl.ControlValve(FlowControl.ValveSource.VOLUME_FLOW,200000,1,.02,new UUID(1,2),1);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(valve,new WorldTopologyLedger.Registration(d.withControl(control),r.spec(),r.revision()+1))),world.ledger.nextIdentity(),null);
        // Facts schema 5: an exchanger's tube and shell sides, partners, each a passage of many channels, one with a
        // control and heat in transit (every field away from its default).
        long tube=world.ledger.nextIdentity(),shell=tube+1;var spec=FluidDeviceSpec.nitrogen(CATALOG);
        var tubeSide=heatSide(tube,30,0,HeatSides.tubePassage(1,6),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,450,shell,
                new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE,330,280,.25),1234.5));
        var shellSide=heatSide(shell,30,4,HeatSides.shellPassage(1,6),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,450,tube));
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(tube,new WorldTopologyLedger.Registration(tubeSide,spec,0)),new WorldTopologyLedger.Edit(shell,new WorldTopologyLedger.Registration(shellSide,spec,0))),shell+1,null);
        // Facts schema 8 (S3b): a second condenser shell in parallel, its tube the column's second water side. Schema 9 (U2):
        // its water flow is the column's (the COLUMN mode).
        long tube2=world.ledger.nextIdentity(),shell2=tube2+1;
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(tube2,new WorldTopologyLedger.Registration(heatSide(tube2,34,0,HeatSides.tubePassage(1,6),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,450,shell2)
                        .withControl(new HeatUnit.Control(HeatUnit.Mode.COLUMN,0,0,0))),spec,0)),
                new WorldTopologyLedger.Edit(shell2,new WorldTopologyLedger.Registration(heatSide(shell2,34,4,HeatSides.shellPassage(1,6),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,450,tube2)),spec,0))),shell2+1,null);
        world.runTo(700);
        // Facts schema 6: a running column unit, a pipe it holds, and its feed port, a void inside the feed valve.
        long pipe=world.place(40,64,0,Kind.PIPE,Direction.EAST,.05);long feedValve=world.place(41,64,0,Kind.VALVE,Direction.EAST);world.runTo(720);
        long unit=world.ledger.reserve(1);
        // Facts schema 21 (W4): the reboiler's utility side and two pumparounds' cooler sides, the first none, the second two
        // units in parallel. Identities the facts name; this world places no structure, so they are not registered.
        long utility=world.ledger.reserve(3);
        // Facts schema 21 (W5): the members, two fan sides, a reflux pump and the second pumparound's pump; identities only.
        long member=world.ledger.reserve(7);
        long port=world.ledger.nextIdentity();int m=model.componentCount();
        var held=new double[m];held[0]=3.5;held[m-1]=.25;
        var at=new PhysicalFluidTopology.Position(EventPathWorld.DIM,40,64,0,PhysicalFluidTopology.PORT_LANE);
        var feed=PhysicalFluidTopology.Device.builder(port,at,Kind.VOID,Direction.EAST,world.registry.registrations().get(feedValve).device().geometry(),new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(at,Direction.EAST,PassiveNetwork.PhasePort.BULK))).build();
        var setpoints=new com.wormzjl.icheme.science.plant.column.Setpoints(10,8,320,2.5,1e4,new double[]{.3},new double[]{.1},new double[]{-2e4});
        var account=new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(held,-1.2e6);
        world.ledger.column(new ColumnUnit(unit,new PhysicalFluidTopology.Position(EventPathWorld.DIM,40,70,0),true,setpoints,
                // Facts schema 37 (WP7a): the account's tags by id, salt on the water and a tag id this catalog does not have, kept.
                List.of(new ColumnUnit.Station(com.wormzjl.icheme.science.plant.column.Port.FEED,0,port,feedValve,account,new com.wormzjl.icheme.science.fluid.state.SolidInventory(List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(model.solid("icheme:demo_particle"),com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("100"),1.5))))
                        .withTags(stationTags(m))),
                new ColumnUnit.Totals(account,com.wormzjl.icheme.science.plant.column.ColumnCycle.Account.empty(m),2e5,-3e5,-1e4),List.of(tube,tube2),null,false,
                // Facts schema 9 (U2): the air condenser's bare tube.
                1234.5,new ColumnUnit.Utilities(List.of(utility),List.of(List.of(),List.of(utility+1,utility+2))),
                // Appended inside facts schema 37 (batch 2026-12-22-test-world-vacuum-unit): the pumps a column under vacuum lifts its products with.
                new ColumnUnit.Members(List.of(member,member+1),List.of(member+2),List.of(List.of(),List.of(member+3)),List.of(
                        new ColumnUnit.ProductPump(com.wormzjl.icheme.science.plant.column.Port.OFF_GAS,0,List.of(member+4)),
                        new ColumnUnit.ProductPump(com.wormzjl.icheme.science.plant.column.Port.DRAW,1,List.of(member+5,member+6)))),
                // Facts schema 29 (WP8): fouled trays and a thinned stainless steel wall.
                .6,1.25,Metallurgy.STAINLESS_STEEL));
        var held0=world.registry.registrations().get(pipe);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(pipe,new WorldTopologyLedger.Registration(held0.device().withSuspendedBy(unit),held0.spec(),held0.revision()+1)),
                new WorldTopologyLedger.Edit(port,new WorldTopologyLedger.Registration(feed,new FluidDeviceSpec(1,330,260000,FluidDeviceSpec.nitrogen(CATALOG).composition()),0))),port+1,null);
        // Facts schema 7: a tower's bank and control on a basin; schema 37 appended (steam generation batch, WP7): its blowdown target, 800 mg/kg.
        var tower=CoolingTower.induced(8,2,3,2).withControl(CoolingTower.Mode.TARGET_TEMPERATURE,.4,299);
        long basin=world.place(50,64,0,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(tower.basinVolume(),298.15,101325,
            FluidDeviceSpec.water(CATALOG).composition(),SlurryFeed.NONE,CoolingTower.BASIN_DEPTH,true).withTower(tower).withTowerTds(800e-6),.05);
        towerUnit(world,basin);
        world.runTo(800);
        shafts(world);
        world.runTo(820);
        stores(world);
        world.runTo(840);
        health(world);
        world.runTo(860);
        // Facts schema 15: the build facts, the laid pipe painted on one side, the rack lane on both, and a drum's shape and paint.
        var registered=world.registry.registrations().values();
        long laid=registered.stream().filter(x->x.device().position().lane()==0&&x.device().joints()!=PhysicalFluidTopology.ALL_FACES).findFirst().orElseThrow().device().id();
        long lane=registered.stream().filter(x->rackLane(x.device().position())).findFirst().orElseThrow().device().id();
        world.ledger.paint(laid,new WorldTopologyLedger.LinePaint(0x2271B3,Paint.BARE));
        world.ledger.paint(lane,new WorldTopologyLedger.LinePaint(0xE25303,0xF7B500));
        world.ledger.structure(new PhysicalFluidTopology.Position(EventPathWorld.DIM,60,64,0),WorldTopologyLedger.Structure.of(
                EquipmentShape.drum(2,6,EquipmentShape.Orientation.HORIZONTAL,EquipmentShape.Heading.EAST,EquipmentShape.defaultSupport(2,EquipmentShape.Orientation.HORIZONTAL)),
                new Paint(0x587246,0x383E42),"V-101 Flash drum"));
        // Facts schema 15: the rack lane's rack frame, the straight rack facing east it was laid on.
        world.ledger.rack(lane,new WorldTopologyLedger.RackFrame(Direction.EAST,WorldTopologyLedger.RackShape.STRAIGHT));
        // Facts schema 15, last: the laid pipe's name (W5c C4), with a letter outside ASCII.
        world.ledger.name(laid,"Feed é line");
        // One retired block awaiting physical cleanup in a sleeping chunk (schema 33).
        var breakAt=new PhysicalFluidTopology.Position(EventPathWorld.DIM,3000,64,3000);
        world.ledger.rupture(breakAt,world.ledger.reserve(1));
        world.ledger.rupture(breakAt,world.ledger.reserve(1));
        stills(world);
        world.runTo(880);
        ejector(world);
        world.runTo(890);
        vacuumPumps(world);
        world.runTo(900);
        primeMovers(world);
        world.runTo(910);
        blanketed(world);
        world.runTo(920);
        relieved(world);
        world.runTo(930);
        converted(world);
        world.runTo(940);
        breached(world);
        world.runTo(945);
        intake(world);
        hopper(world);
        phases(world);
        walls(world);
        world.runTo(world.ledger.onlineTick()+20);
        pipeFittings(world);
        plungerPumps(world);
        tagged(world);
        demisters(world);
        desalterUnit(world);
        towerLane(world);
        substation(world);
        gridSeamLanes(world);
        boilerUnit(world);
        reactorUnit(world);
        purifierUnit(world);
        world.runTo(world.ledger.onlineTick()+20);return world;
    }
    /** A rack lane's position: a lane number that is not a running column's port ({@code PORT_LANE}), seam lanes 16 and 17 included. */
    private static boolean rackLane(PhysicalFluidTopology.Position position) {
        return position.lane()!=0&&position.lane()!=PhysicalFluidTopology.PORT_LANE;
    }
    /**
     * Fluid facts schema 37, appended (batch 2026-12-04-test-world-pump-control, the grid rack): a 0.95 m line on six
     * positions in the north–south seam (option 15, registry lane 16) and a 0.8 m line on five in the east–west seam
     * (option 16, registry lane 17), each with its rack frame, whose shape {@code GRID} is saved by name with the north
     * basis. The image {@code schema-37-grid} holds them.
     */
    private static void gridSeamLanes(EventPathWorld world) {
        var grid=new RackGeometry.Rack(RackGeometry.GRID_FACING,RackGeometry.GRID);
        var frame=new WorldTopologyLedger.RackFrame(Direction.NORTH,WorldTopologyLedger.RackShape.GRID);
        var wide=RackGeometry.seamLane(Direction.WEST.ordinal(),PipeSizes.drawn(PipeSizes.MAX_LINE_BORE));
        long northSouth=world.placeLane(10,70,10,wide.option()+1,wide.width(),RackGeometry.points(grid,wide),Direction.NORTH,PipeSizes.MAX_LINE_BORE,wide.arms());
        world.ledger.rack(northSouth,frame);
        var smaller=RackGeometry.seamLane(Direction.NORTH.ordinal(),PipeSizes.drawn(.8));
        long eastWest=world.placeLane(10,70,14,smaller.option()+1,smaller.width(),RackGeometry.points(grid,smaller),Direction.EAST,.8,smaller.arms());
        world.ledger.rack(eastWest,frame);
    }
    /**
     * Fluid facts schema 37, appended (batch 2026-12-01-control-system, brief 18): a 2.5 MW substation's buffer unit at its
     * origin, and its electric store, metered and part full.
     */
    private static void substation(EventPathWorld world) {
        long id=world.ledger.reserve(1);
        world.ledger.buffer(new BufferUnit(id,new PhysicalFluidTopology.Position(EventPathWorld.DIM,-40,64,-80),2.5e6));
        var stores=new HashMap<>(world.ledger.stores());
        stores.put(id,new com.wormzjl.icheme.science.machine.ElectricStore.Facts(3.75e8,true));
        world.ledger.stores(stores);
    }
    /**
     * Fluid facts schema 37, appended (batch 2026-12-01-equipment-visual-refinements, VERTICAL_RACK_PLAN section 5): a 10"
     * lane rising straight through a vertical rack facing north, on positions 1 and 2, and its rack frame, whose shape
     * {@code VERTICAL} is saved by name.
     */
    private static void towerLane(EventPathWorld world) {
        int along=1<<Direction.DOWN.ordinal()|1<<Direction.UP.ordinal();
        var rack=new RackGeometry.Rack(2,RackGeometry.VERTICAL);
        long points=RackGeometry.points(rack,new RackGeometry.Lane(RackGeometry.option(1,RackGeometry.TIER),2,along,along,PipeSizes.code(PipeSizes.outside(.25))));
        long lane=world.placeLane(6,70,6,2,2,points,Direction.UP,.25,along);
        world.ledger.rack(lane,new WorldTopologyLedger.RackFrame(Direction.NORTH,WorldTopologyLedger.RackShape.VERTICAL));
    }
    /**
     * Facts schema 37 (batch 2026-11-26-desalter-unit, option O-e (e1)): a desalter unit with no set pressure, so it takes and
     * gives nothing; its crude account and its contents hold water and nitrogen with salt on the water, the contents after
     * the accounts in the unit's record.
     */
    private static void desalterUnit(EventPathWorld world) {
        var shape=EquipmentShape.unit(EquipmentShape.Kind.DESALTER,2,6,EquipmentShape.Heading.NORTH,0);
        var origin=new net.minecraft.core.BlockPos(0,64,-80);
        var ports=com.wormzjl.icheme.world.level.block.VesselPorts.of(shape,origin,p->new PhysicalFluidTopology.Position(EventPathWorld.DIM,p.getX(),p.getY(),p.getZ()));
        var cell=com.wormzjl.icheme.science.equipment.ShapeRasterizer.fluidCell(shape);
        long id=world.placeDesalter(new PhysicalFluidTopology.Position(EventPathWorld.DIM,origin.getX()+cell.x(),origin.getY()+cell.y(),origin.getZ()+cell.z()),ports,shape.fluidGeometry(),shape.gridArea());
        world.runTo(world.ledger.onlineTick()+20);
        var list=world.model.components();int water=list.indexOf("Water"),nitrogen=list.indexOf("Nitrogen");
        double[] crude=new double[list.size()],held=new double[list.size()],crudeSalt=new double[list.size()],heldSalt=new double[list.size()];
        crude[water]=120;crude[nitrogen]=3;crudeSalt[water]=.3;
        held[water]=5000;held[nitrogen]=40;heldSalt[water]=2.5;
        var unit=world.ledger.desalter(id);if(unit==null)unit=DesalterUnit.empty(id,list.size());
        var none=com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        unit=unit.with(DesalterCut.Nozzle.CRUDE,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(crude,-3.4e7),none,new AccountTags(new TreeMap<>(Map.of("salt",crudeSalt)))))
                .withContents(new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(held,-1.4e9),none,new AccountTags(new TreeMap<>(Map.of("salt",heldSalt)))));
        world.ledger.desalter(unit);
    }
    /**
     * Fluid facts schema 37, appended (batch 2026-12-04-steam-generation, WP3): a fired boiler, 1 m³, its boiler facts in its
     * spec (2 MW, fuel, set 1020 kPa, 3000 mg/kg, limit 0.9; the old delivery slot, 1000 kPa, now written as the
     * outlet, the same 1000 kPa, and read and not used, batch 2026-12-11-boiler-one-pressure), and its unit: its feedwater account and its
     * drum hold water with dissolved salts and hardness on the water, its wall 0.25 kg of scale and its burning item 1.5 MJ.
     * The image {@code schema-37-boilers} holds them. Appended (WP4): the boiler is solid-fired and its slot holds five coal
     * items (its {@code fuelStack}); the image {@code schema-37-boiler-slot} holds it. Appended (batch 2026-12-09-boiler-revision
     * D7): its first fuel slot empty (written "", the field after it read as the second slot), five coal items in the second,
     * two ash items and 12.5 kg of ash in its pit; the image {@code schema-37-feeder} holds it.
     * Appended (batch 2026-12-09-boiler-revision, D3): its drum a 1.2 m by 4 m shell boiler's, a flat cylinder with its
     * internals' band (0 to 0.9 m at 0.522); the image {@code schema-37-internals} holds it. Appended (batch
     * 2026-12-09-boiler-revision, D4): a safety valve on its top at its default set (11.22 bar), and 12.5 mol of steam in its
     * RELIEF account, the fifth; the image {@code schema-37-relief} holds it, every image before it a unit of four accounts.
     */
    /**
     * A trickle-bed reactor (facts schema 37 appended, batch 2026-12-11-catalyst-trickle-bed W2.8): its facts away from their
     * defaults (two zones of other heights and loads, a quench valve and its set, two thermowells, the outlet set and both
     * port steps), its two zones' catalyst (a used one and a partly stripped one), and its four accounts: the cut with its sulfur, the
     * hydrogen, the quench and the effluent with its hydrogen sulfide. The image {@code schema-37-reduced} holds it; appended
     * (batch 2026-12-25-catalyst-life): the used zone's share of sites under hardened coke, the image {@code schema-37-hardened}.
     */
    private static void reactorUnit(EventPathWorld world) {
        var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,-130);
        var faces=List.of(Direction.WEST,Direction.EAST,Direction.SOUTH,Direction.NORTH);
        var ports=new ArrayList<PhysicalFluidTopology.Port>();
        for(var n:ReactorCut.Nozzle.values())ports.add(new PhysicalFluidTopology.Port(node,faces.get(n.ordinal()),n.port()));
        var x=new FluidDeviceSpec.Reactor(.6,new double[]{1.5,2},1,new double[]{.02},new int[]{0,1},new double[]{.5,.75},true,60e5,new double[]{.015},2e4,4e4);
        long id=world.placeReactor(node,ports,ReactorWorldClosureTest.SHELL,x);
        world.runTo(world.ledger.onlineTick()+20);
        var list=world.model.components();int h2=list.indexOf("Hydrogen"),h2s=list.indexOf("HydrogenSulfide"),cut=list.indexOf(ReactorWorldClosureTest.cut(world));
        double[] feed=new double[list.size()],feedSulfur=new double[list.size()],gas=new double[list.size()],quench=new double[list.size()],out=new double[list.size()];
        feed[cut]=12.5;feedSulfur[cut]=.04;gas[h2]=310;quench[h2]=45;out[cut]=3.25;out[h2]=120;out[h2s]=.6;
        var none=com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        var design=ReactorWorldClosureTest.design();
        var unit=ReactorUnit.empty(id,list.size(),2)
                .withZones(List.of(new ReactorUnit.Zone(150,design,new com.wormzjl.icheme.science.catalyst.CatalystState(.08,.002,.003,.001,.4,.05,.9,1200,0,.21)),
                        new ReactorUnit.Zone(200,design,com.wormzjl.icheme.science.catalyst.CatalystState.fresh(1).sulfidedTo(.75))))
                .with(ReactorCut.Nozzle.FEED,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(feed,-4.2e6),none,new AccountTags(new TreeMap<>(Map.of("sulfur",feedSulfur)))))
                .with(ReactorCut.Nozzle.HYDROGEN,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(gas,2.7e6),none,null))
                .with(ReactorCut.Nozzle.QUENCH,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(quench,3.9e5),none,null))
                .with(ReactorCut.Nozzle.EFFLUENT,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(out,-1.1e6),none,null));
        world.ledger.reactor(unit);
    }
    /** The world the newest image holds: the corpus world with an absorber beside it. */
    private EventPathWorld newestWorld() {
        var world=corpusWorld();absorberUnit(world);
        world.placeCharged(CHARGED,List.of(new PhysicalFluidTopology.Port(CHARGED,Direction.EAST,PassiveNetwork.PhasePort.BULK)),2,3,false,StartingChargeTest.CHARGE);
        world.runTo(world.ledger.onlineTick()+20);gasSpaces(world);storageTank(world);checkValve(world);return world;
    }
    /**
     * A storage tank (facts schema 37 appended, batch 2026-12-25-amine-absorption): its mark, and its contents, water with a little nitrogen and salt. The image
     * {@code schema-37-storage-tank} holds it.
     */
    private static void storageTank(EventPathWorld world) {
        var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,-300);
        long id=world.placeStorage(node,List.of(new PhysicalFluidTopology.Port(node,Direction.EAST,PassiveNetwork.PhasePort.BULK),new PhysicalFluidTopology.Port(node,Direction.WEST,PassiveNetwork.PhasePort.LIQUID),
                new PhysicalFluidTopology.Port(node.offset(Direction.UP),Direction.NORTH,PassiveNetwork.PhasePort.OVERFLOW)),VesselGeometry.round(VesselGeometry.Form.CYLINDER,4,3,0,0),null);
        world.runTo(world.ledger.onlineTick()+20);
        int m=world.model.componentCount();var held=new double[m];held[m-1]=4e5;held[world.model.components().indexOf("Nitrogen")]=3;
        world.ledger.storage(new StorageUnit(id,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(held,-1.2e8),com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,stationTags(m)),null));
    }
    /** Two check valves (facts schema 37 appended, batch 2026-12-25-amine-absorption): a unit boundary something stands in, water with salt, and a plain one. The image {@code schema-37-check-valve} holds them. */
    private static void checkValve(EventPathWorld world) {
        long id=0;for(int x=0;x<3;x++){long pipe=world.place(x,64,-320,Kind.PIPE,Direction.EAST,.05);if(x==1)id=pipe;}
        long plain=0;for(int x=0;x<3;x++){long pipe=world.place(x,64,-324,Kind.PIPE,Direction.EAST,.05);if(x==1)plain=pipe;}
        world.registry.installPipeValve(id,Direction.EAST,PhysicalFluidTopology.Cutoff.CHECK);world.unitBoundary(id,true);
        world.registry.installPipeValve(plain,Direction.EAST,PhysicalFluidTopology.Cutoff.CHECK);world.runTo(world.ledger.onlineTick()+20);
        int m=world.model.componentCount();var held=new double[m];held[m-1]=2500;
        world.ledger.check(new CheckUnit(id,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(held,-7.5e5),com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY,stationTags(m)),null));
    }
    /** The check valves and whether each is a unit boundary, by name. */
    private static String boundaries(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(CheckCut.fitted(r))text.append(text.isEmpty()?"":";").append(r.device().id()).append('=').append(r.device().unitBoundary());
        return text.toString();
    }
    /** The check valves something stands in, as {@link #storages}. */
    private static String checks(WorldTopologyLedger.Snapshot world,List<String> axis) {
        var text=new StringBuilder();
        for(var u:new TreeMap<>(world.checks()).values()) {
            var h=u.stock();if(h.empty())continue;
            text.append(text.isEmpty()?"":";").append(u.id()).append('=').append(Arrays.toString(onto(h.account().moles(),world.basis().components(),axis))).append('@').append(h.account().energy());
            for(var t:new TreeMap<>(h.tags()==null?Map.<String,double[]>of():h.tags().byId()).entrySet())text.append('/').append(t.getKey()).append('=').append(Arrays.toString(onto(t.getValue(),world.basis().components(),axis)));
        }
        return text.toString();
    }
    /** The storage tanks: by unit, its contents' moles on {@code axis}, energy and tags, by component id. */
    private static String storages(WorldTopologyLedger.Snapshot world,List<String> axis) {
        var text=new StringBuilder();
        for(var u:new TreeMap<>(world.storages()).values()) {
            var h=u.contents();
            text.append(text.isEmpty()?"":";").append(u.id()).append('=').append(world.active().get(u.id()).spec().storage()).append('|').append(Arrays.toString(onto(h.account().moles(),world.basis().components(),axis))).append('@').append(h.account().energy());
            for(var t:new TreeMap<>(h.tags()==null?Map.<String,double[]>of():h.tags().byId()).entrySet())text.append('/').append(t.getKey()).append('=').append(Arrays.toString(onto(t.getValue(),world.basis().components(),axis)));
        }
        return text.toString();
    }
    /**
     * A floating-roof tank of a world saved before its unit (batch 2026-12-25-amine-absorption, ruling 7) was a vessel of its line's network: the load marks it, and what its vessel
     * row held is the unit's, to the mole and the joule. An open vessel with no overflow, a converter's or a basin's, stays a vessel.
     */
    @Test void aTankSavedAsAVesselIsAUnitWithItsContents() {
        var world=new EventPathWorld();var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,0);var plain=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,20);
        long tank=world.placeVessel(node,List.of(new PhysicalFluidTopology.Port(node,Direction.EAST,PassiveNetwork.PhasePort.LIQUID),new PhysicalFluidTopology.Port(node,Direction.WEST,PassiveNetwork.PhasePort.LIQUID),
                new PhysicalFluidTopology.Port(node.offset(Direction.UP).offset(Direction.UP),Direction.NORTH,PassiveNetwork.PhasePort.OVERFLOW)),6,2,true);
        long open=world.placeVessel(plain,List.of(new PhysicalFluidTopology.Port(plain,Direction.EAST,PassiveNetwork.PhasePort.LIQUID)),6,2,true);
        for(int z:new int[]{0,20}){world.place(1,64,z,Kind.PIPE,Direction.WEST,.05);world.place(2,64,z,Kind.GENERATOR,Direction.WEST,StorageRig.water(0),.05);}
        world.runTo(1000);world.assertKeptUp("two open vessels");
        var held=StartingChargeTest.vessel(world,tank).inventory();assertTrue(Arrays.stream(held.moles()).sum()>1e3,"it holds water: "+held);
        var image=image(world);var core=FluidCheckpointCodec.readCore(image.core());var w=savedFacts(image);
        var placed=new ArrayList<FluidFacts.Placed>();
        for(var row:core.islands()){var pack=image.packs().get(row.unit().pack());placed.add(new FluidFacts.Placed(FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id()),row.committed()));}
        // The same facts ended before the storage tanks' section, as an older build wrote them.
        var older=new FluidFacts.World(w.nextIdentity(),w.basis(),w.registrations(),w.constructed(),w.destroyed(),w.recoveries(),w.restated(),w.columns(),w.shafts(),w.stores(),w.health(),w.builds(),w.stills(),w.converters(),w.integrity(),w.desalters(),w.buffers(),w.boilers(),w.towers(),w.reactors(),w.purifiers(),null,List.of());
        var rebuilt=FluidFacts.rebuild(older,placed,core.epoch(),key->key.on(model),CATALOG,true,"test");
        assertTrue(rebuilt.world().active().get(tank).spec().storage(),"the tank is marked");assertFalse(rebuilt.world().active().get(open).spec().storage(),"the other is not");
        var unit=rebuilt.world().storages().get(tank);
        assertArrayEquals(held.moles(),unit.contents().account().moles(),"every mole");assertEquals(held.internalEnergy(),unit.contents().account().energy(),1e-9*Math.abs(held.internalEnergy()),"every joule");
        assertEquals(Set.of(tank),rebuilt.world().storages().keySet());
        var nodes=new HashSet<Long>();for(var e:rebuilt.checkpoint().islands())for(var n:e.snapshot().graph().reservoirs())nodes.add(n.id());
        assertFalse(nodes.contains(tank),"no network has it for a node");assertTrue(nodes.contains(open),"the other's has");
        var again=new EventPathWorld(1,rebuilt.world(),rebuilt.checkpoint().islands());again.storages();again.runTo(again.ledger.onlineTick()+600);again.assertKeptUp("after the load");
        assertEquals(tank,again.storages.unit(tank).id());assertEquals(0,again.storages.overdrawn());
    }
    /**
     * Two columns' gas spaces (facts schema 37 appended, batch 2026-12-25-amine-absorption): a running column's, between its two gas valves, and a stopped one's, held. The image
     * {@code schema-37-gas-space} holds them.
     */
    private static void gasSpaces(EventPathWorld world) {
        for(int k=0;k<2;k++) {
            int z=-240-10*k;
            for(int x=0;x<7;x++)world.place(x,64,z,x==1||x==5?Kind.VALVE:Kind.PIPE,Direction.EAST,.05);
            world.runTo(world.ledger.onlineTick()+20);
            var spots=new ArrayList<FluidWorldAuthority.PortSpot>();int m=world.model.componentCount();
            for(int side=0;side<2;side++) {
                int at=side==0?1:5;long valve=world.registry.registrations().values().stream().filter(r->r.device().position().equals(new PhysicalFluidTopology.Position(EventPathWorld.DIM,at,64,z))).findFirst().orElseThrow().device().id();
                spots.add(new FluidWorldAuthority.PortSpot(side==0?com.wormzjl.icheme.science.plant.column.Port.FEED:com.wormzjl.icheme.science.plant.column.Port.OFF_GAS,0,valve,new PhysicalFluidTopology.Position(EventPathWorld.DIM,side==0?2:4,64,z),side==0?Direction.WEST:Direction.EAST,101325,298.15));
            }
            long unit=world.ledger.reserve(1),vessel=world.ledger.nextIdentity();
            var stations=spots.stream().map(s->new ColumnUnit.Station(s.port(),0,0,s.valve(),com.wormzjl.icheme.science.plant.column.ColumnCycle.Account.empty(m))).toList();
            world.ledger.column(new ColumnUnit(unit,new PhysicalFluidTopology.Position(EventPathWorld.DIM,3,70,z),true,new com.wormzjl.icheme.science.plant.column.Setpoints(1,1,320,1,0,new double[0],new double[0],new double[0]),stations,ColumnUnit.Totals.empty(m)).withVessel(vessel));
            var edits=new ArrayList<WorldTopologyLedger.Edit>();
            for(int x=2;x<5;x++){int at=x;var r=world.registry.registrations().values().stream().filter(p->p.device().position().equals(new PhysicalFluidTopology.Position(EventPathWorld.DIM,at,64,z))).findFirst().orElseThrow();
                edits.add(new WorldTopologyLedger.Edit(r.device().id(),new WorldTopologyLedger.Registration(r.device().withSuspendedBy(unit),r.spec(),r.revision()+1)));}
            edits.add(new WorldTopologyLedger.Edit(vessel,FluidWorldAuthority.gasSpace(vessel,new FluidWorldAuthority.GasSpace(2,1,StartingChargeTest.CHARGE),spots.getFirst(),spots.getLast(),
                    world.registry.registrations().get(spots.getFirst().valve()).device().geometry(),FluidDeviceSpec.nitrogen(CATALOG).composition(),null)));
            world.registry.submit(edits,vessel+1,null);world.runTo(world.ledger.onlineTick()+20);
            if(k==1){new ColumnOperation(world.ledger,world.registry,world.coordinator,world.model).stop(unit,false,e->world.registry.submit(e,world.ledger.nextIdentity(),null));world.runTo(world.ledger.onlineTick()+20);}
        }
    }
    /** Every column's gas space, its running switch and whether the space is held. */
    private static String spaces(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var u:new TreeMap<>(world.columns()).values())if(u.vessel()!=0){var d=world.active().get(u.vessel()).device();text.append(text.isEmpty()?"":";").append(u.id()).append("=").append(u.vessel()).append(":").append(u.running()).append(":held=").append(d.held()).append(":").append(d.ports().size());}
        return text.toString();
    }
    /** A column's gas space keeps its gas, its nozzles and its column over both loads; a stopped column's is held again though holding is no fact, a running one's is not. */
    @Test void aColumnsGasSpaceSurvivesBothLoads() {
        var world=new EventPathWorld();gasSpaces(world);var units=world.ledger.columns().values().stream().sorted(Comparator.comparingLong(ColumnUnit::id)).toList();
        String said=spaces(world.ledger.snapshot());assertTrue(said.contains("true:held=false")&&said.contains("false:held=true"),said);
        var saved=image(world);
        for(var again:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,core->core.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG))) {
            var ledger=again.world().orElseThrow();assertEquals(said,spaces(ledger),again.route().toString());
            var reloaded=new EventPathWorld(1,ledger,again.checkpoint().islands());
            for(var u:units)assertTrue(StartingChargeTest.vessel(reloaded,u.vessel()).inventory().sameContents(StartingChargeTest.vessel(world,u.vessel()).inventory()),again.route()+": its gas");
            assertEquals(1,reloaded.coordinator.snapshots().stream().filter(s->s.graph().reservoirs().stream().anyMatch(n->n.id()==units.getLast().vessel())).findFirst().orElseThrow().graph().reservoirs().size(),"the held one joins nothing");
        }
    }
    /**
     * A vessel placed holding a charge (facts schema 37 appended, batch 2026-12-25-amine-absorption): the image {@code schema-37-starting-charge} holds one, its registration naming the
     * charge still, as one whose placing has not applied does. No world saves it so among its facts (the application takes it off, and a placing that waits is state): the image is
     * the field's reading.
     */
    private static final PhysicalFluidTopology.Position CHARGED=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,-190);
    private FluidCheckpointCodec.Image newestImage() {
        var world=newestWorld();var saved=world.ledger.snapshot();var active=new HashMap<>(saved.active());
        active.replaceAll((id,r)->r.device().position().equals(CHARGED)?new WorldTopologyLedger.Registration(r.device(),r.spec(),r.revision(),StartingChargeTest.CHARGE):r);
        var named=new WorldTopologyLedger.Snapshot(saved.onlineTick(),saved.nextIdentity(),active,saved.events(),saved.constructed(),saved.destroyed(),saved.basis(),saved.recoveries(),saved.restated(),saved.columns(),saved.shafts(),saved.stores(),saved.health(),
                saved.builds(),saved.stills(),saved.converters(),saved.integrity(),saved.desalters(),saved.buffers(),saved.boilers(),saved.towers(),saved.reactors(),saved.purifiers(),saved.storages(),saved.checks());
        var store=FluidCheckpointStore.memory();store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(world.entries()),Optional.of(named),world.ledger.onlineTick(),key->key.on(model)));
        return store.image();
    }
    /** Every registration that names a starting charge: its amounts and its temperature. */
    private static String charged(Collection<WorldTopologyLedger.Registration> registrations) {
        var text=new StringBuilder();
        for(var r:registrations.stream().sorted(Comparator.comparingLong(r->r.device().id())).toList())if(r.charge()!=null)text.append(text.isEmpty()?"":";").append(r.device().id()).append("=").append(new TreeMap<>(r.charge().moles())).append("@").append(r.charge().temperature());
        return text.toString();
    }
    /**
     * A charged vessel saved while its placing waits is placed holding it after the load, booked once; saved once it stands, it holds the same after an exact load and after a
     * rebuild from its facts, and neither gives it a second charge.
     */
    @Test void aChargedVesselTakesItsChargeOnceWhateverIsLoaded() {
        var world=new EventPathWorld();
        long drum=world.placeCharged(CHARGED,List.of(new PhysicalFluidTopology.Port(CHARGED,Direction.EAST,PassiveNetwork.PhasePort.BULK)),2,3,false,StartingChargeTest.CHARGE);
        var queued=load(image(world),key->key.on(model),CATALOG);assertEquals(FluidCheckpointStore.Route.EXACT,queued.route(),queued.reason());
        assertEquals(StartingChargeTest.CHARGE,queued.world().orElseThrow().events().getFirst().edits().getFirst().replacement().charge(),"the queue saves it");
        var opened=new EventPathWorld(1,queued.world().orElseThrow(),queued.checkpoint().islands());var mints=new StartingChargeTest.Mints(opened);
        opened.runTo(100);opened.assertKeptUp("the charged drum");
        assertEquals(1,mints.count.get(drum),"booked once");
        var held=StartingChargeTest.vessel(opened,drum).inventory();assertArrayEquals(StartingChargeTest.amounts(opened),held.moles(),1e-9);
        var saved=image(opened);assertEquals("",charged(opened.ledger.active().values()));
        for(var again:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,core->core.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG))) {
            var ledger=again.world().orElseThrow();assertEquals("",charged(ledger.active().values()),again.route()+": an applied registration names none");
            var reloaded=new EventPathWorld(1,ledger,again.checkpoint().islands());var second=new StartingChargeTest.Mints(reloaded);
            assertTrue(StartingChargeTest.vessel(reloaded,drum).inventory().sameContents(held),again.route()+": as it was saved");
            reloaded.runTo(reloaded.ledger.onlineTick()+200);
            assertArrayEquals(held.moles(),StartingChargeTest.vessel(reloaded,drum).inventory().moles(),1e-9,again.route().toString());
            assertNull(second.count.get(drum),again.route()+": nothing more is booked");
        }
    }
    /**
     * A running absorber (facts schema 37 appended, batch 2026-12-25-amine-absorption, A2): its solvent's set flow, and its gas and solvent
     * inlets with what they hold, a cycle of the reference unit's streams. The image {@code schema-37-absorber} holds it.
     */
    private static void absorberUnit(EventPathWorld world) {
        var plant=com.wormzjl.icheme.science.plant.column.AbsorberTestCase.treater();var list=world.model.components();
        long[] valves=new long[2];
        for(int line=0;line<2;line++) {
            world.place(40,64,-200-4*line,Kind.PIPE,Direction.EAST,.05);valves[line]=world.place(41,64,-200-4*line,Kind.VALVE,Direction.EAST);
        }
        world.runTo(world.ledger.onlineTick()+20);
        long unit=world.ledger.reserve(1),first=world.ledger.nextIdentity();
        var edits=new ArrayList<WorldTopologyLedger.Edit>();var stations=new ArrayList<ColumnUnit.Station>();
        for(int line=0;line<2;line++) {
            var at=new PhysicalFluidTopology.Position(EventPathWorld.DIM,40,64,-200-4*line,PhysicalFluidTopology.PORT_LANE);
            var port=PhysicalFluidTopology.Device.builder(first+line,at,Kind.VOID,Direction.EAST,world.registry.registrations().get(valves[line]).device().geometry(),new FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(at,Direction.EAST,PassiveNetwork.PhasePort.BULK))).build();
            edits.add(new WorldTopologyLedger.Edit(first+line,new WorldTopologyLedger.Registration(port,new FluidDeviceSpec(1,320,47e5,FluidDeviceSpec.nitrogen(CATALOG).composition()),0)));
            var moles=onto(line==0?plant.gas():plant.solvent(),com.wormzjl.icheme.science.plant.column.AbsorberTestCase.AXIS,list);
            for(int i=0;i<moles.length;i++)moles[i]*=5;
            stations.add(new ColumnUnit.Station(line==0?com.wormzjl.icheme.science.plant.column.Port.FEED:com.wormzjl.icheme.science.plant.column.Port.SOLVENT,0,first+line,valves[line],
                    new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(moles,line==0?-1.5e5:-4.9e7)));
        }
        world.ledger.column(new ColumnUnit(unit,new PhysicalFluidTopology.Position(EventPathWorld.DIM,40,70,-200),true,plant.setpoints(),stations,ColumnUnit.Totals.empty(list.size())));
        world.registry.submit(edits,first+2,null);
    }
    /** A gas purifier (facts schema 37 appended, batch 2026-12-23-test-world-hydroprocessing, PG): its set pressure and its three accounts. The image {@code schema-37-purifiers} holds it. Appended (batch 2026-12-25-pressure-swing-adsorption, W1): a tail set, steps by feed volume and the other sequencer settings off their defaults, 12 items of activated carbon and a holdup of two compounds; the image {@code schema-37-adsorber}. */
    private static void purifierUnit(EventPathWorld world) {
        var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,-160);
        var faces=List.of(Direction.SOUTH,Direction.NORTH,Direction.EAST);
        var ports=new ArrayList<PhysicalFluidTopology.Port>();
        for(var n:PurifierCut.Nozzle.values())ports.add(new PhysicalFluidTopology.Port(node,faces.get(n.ordinal()),n.port()));
        long id=world.placePurifier(node,ports,ReactorWorldClosureTest.SHELL,145.5e5);
        world.runTo(world.ledger.onlineTick()+20);
        var r=world.registry.registrations().get(id);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(r.device(),r.spec().withPurifier(SEQUENCED),r.revision()+1))),world.ledger.nextIdentity(),null);
        world.runTo(world.ledger.onlineTick()+20);
        var list=world.model.components();int h2=list.indexOf("Hydrogen"),h2s=list.indexOf("HydrogenSulfide");
        double[] feed=new double[list.size()],product=new double[list.size()],offGas=new double[list.size()];
        feed[h2]=900;feed[h2s]=20;product[h2]=850;product[h2s]=.02;offGas[h2]=9.5;offGas[h2s]=19;
        var none=com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        double[] held=new double[list.size()];held[h2]=4200;held[h2s]=310;
        world.ledger.purifier(PurifierUnit.empty(id,list.size()).withCharge(new PurifierUnit.Charge("activated_carbon",1200)).withHoldup(new PurifierUnit.Holdup(held,-6.5e6))
                .with(PurifierCut.Nozzle.FEED,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(feed,1.5e5),none,null))
                .with(PurifierCut.Nozzle.PRODUCT,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(product,5.5e5),none,null))
                .with(PurifierCut.Nozzle.REGENERATION_OUTLET,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(offGas,-3.8e5),none,null)));
    }
    /** The corpus world's sequencer settings, every one off its default. */
    private static final FluidDeviceSpec.Purifier SEQUENCED=new FluidDeviceSpec.Purifier(145.5e5,2.5e5,FluidDeviceSpec.Purifier.StepMode.FEED_VOLUME,240,2.25,.8,1,false);
    /** The gas purifiers: by unit, its product's set pressure, then each account in nozzle order, its moles and energy; its settings, charge and holdup where they are not a set's saved before them. */
    private static String purifiers(WorldTopologyLedger.Snapshot world){return purifiers(world,world.basis().components());}
    /** The same with every account and holdup on {@code axis}, by component id: a corpus image is compared on its own saved axis, as its stills are. */
    private static String purifiers(WorldTopologyLedger.Snapshot world,List<String> axis) {
        var text=new StringBuilder();
        for(var e:new TreeMap<>(world.purifiers()).entrySet()) {
            if(text.length()>0)text.append(';');
            text.append(e.getKey()).append('=').append(world.active().get(e.getKey()).spec().purifier().productSet());
            for(var h:e.getValue().accounts())text.append('|').append(Arrays.toString(onto(h.account().moles(),world.basis().components(),axis))).append('@').append(h.account().energy()).append(h.tags()==null?"":h.tags().totals().toString());
            var spec=world.active().get(e.getKey()).spec().purifier();var u=e.getValue();
            if(!spec.equals(new FluidDeviceSpec.Purifier(spec.productSet())))text.append('/').append(spec);
            if(!u.charge().equals(PurifierUnit.Charge.NONE))text.append('/').append(u.charge());
            if(!u.holdup().equals(PurifierUnit.Holdup.NONE))text.append("/held=").append(Arrays.toString(onto(u.holdup().moles(),world.basis().components(),axis))).append('@').append(u.holdup().energy());
        }
        return text.toString();
    }
    /**
     * The trickle-bed reactors (facts schema 37 appended, W2.8): by unit, its facts (diameter, zone heights, quench
     * mask, valves, thermowells, designed, outlet set, quench sets, port steps), each zone's catalyst kilograms, whether it
     * holds the bundled cobalt-molybdenum design, and its state, then each account in nozzle order, its moles, energy and tags.
     */
    private static String reactors(WorldTopologyLedger.Snapshot world){return reactors(world,world.basis().components());}
    /** The same with every account on {@code axis}, by component id: a corpus image is compared on its own saved axis, as its stills are. */
    private static String reactors(WorldTopologyLedger.Snapshot world,List<String> axis) {
        var text=new StringBuilder();var bundled=ReactorWorldClosureTest.design();
        for(var e:new TreeMap<>(world.reactors()).entrySet()) {
            if(text.length()>0)text.append(';');
            var r=world.active().get(e.getKey());var x=r==null?null:r.spec().reactor();
            text.append(e.getKey()).append('=');
            if(x!=null)text.append(x.diameter()).append(Arrays.toString(x.zoneHeights())).append(x.quenchMask())
                    .append(Arrays.toString(x.valveCapacities())).append(Arrays.toString(x.wellZones())).append(Arrays.toString(x.wellDepths())).append(x.designed())
                    .append('@').append(x.outletSet()).append(Arrays.toString(x.quenchSets())).append(x.inletStep()).append(',').append(x.quenchStep());
            for(var z:e.getValue().zones())text.append('|').append(z.catalystKilograms()).append(z.design()==null?"none":z.design().equals(bundled)?"bundled":"other")
                    // The reduced share (final review FR-15) and the hardened one (batch 2026-12-25-catalyst-life) are appended: named only
                    // where a zone holds some, as an older image has none.
                    .append(String.valueOf(z.state()).replace(", hardened=0.0]","]").replace(", reduced=0.0]","]"));
            for(var h:e.getValue().accounts())text.append('|').append(Arrays.toString(onto(h.account().moles(),world.basis().components(),axis))).append('@').append(h.account().energy()).append(h.tags()==null?"":h.tags().totals().toString());
        }
        return text.toString();
    }
    private static void boilerUnit(EventPathWorld world) {
        var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,-100);
        var faces=List.of(Direction.WEST,Direction.NORTH,Direction.SOUTH,Direction.EAST);
        var ports=new ArrayList<PhysicalFluidTopology.Port>();
        for(var n:BoilerCut.Nozzle.values())if(n.declared())ports.add(new PhysicalFluidTopology.Port(node,faces.get(n.ordinal()),n.port()));
        // Its safety valve (batch 2026-12-09-boiler-revision, D4): its outlet a relief port on the top, at its default set.
        ports.add(new PhysicalFluidTopology.Port(node,Direction.UP,PassiveNetwork.PhasePort.VAPOR,PhysicalFluidTopology.ConnectionRole.RELIEF));
        long id=world.placeBoiler(node,ports,com.wormzjl.icheme.science.fluid.network.VesselGeometry.round(com.wormzjl.icheme.science.fluid.network.VesselGeometry.Form.HORIZONTAL_CYLINDER,1.2,4,0,0).withInternals(0,.9,.522),
                new FluidDeviceSpec.Boiler(20,2e6,FluidDeviceSpec.Heater.SOLID,10.2e5,3000e-6,true));
        world.runTo(world.ledger.onlineTick()+20);
        var placed=world.registry.registrations().get(id);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(placed.device(),placed.spec().withRelief(Placement.fittedRelief(placed.spec()),null),placed.revision()+1))),world.ledger.nextIdentity(),null);
        world.runTo(world.ledger.onlineTick()+20);
        var list=world.model.components();int water=list.indexOf("Water");
        double[] feed=new double[list.size()],held=new double[list.size()],feedSalt=new double[list.size()],heldSalt=new double[list.size()],heldHard=new double[list.size()];
        feed[water]=300;feedSalt[water]=.0006;held[water]=32000;heldSalt[water]=1.7;heldHard[water]=1.1;
        double[] relieved=new double[list.size()];relieved[water]=12.5;
        var none=com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        var unit=BoilerUnit.empty(id,list.size())
                .with(BoilerCut.Nozzle.FEEDWATER,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(feed,-1.1e7),none,new AccountTags(new TreeMap<>(Map.of("dissolved_salts",feedSalt)))))
                .with(BoilerCut.Nozzle.RELIEF,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(relieved,3.0e6),none,null))
                .withContents(new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(held,-1.0e9),none,new AccountTags(new TreeMap<>(Map.of("dissolved_salts",heldSalt,"hardness",heldHard)))))
                .withScale(.25).withHeatLeft(1.5e6)
                .withSlots(new ItemSlots(List.of("","{count:5,id:\"minecraft:coal\"}",""),List.of("{count:2,id:\"icheme:ash\"}",""),12.5));
        world.ledger.boiler(unit);
    }
    /**
     * A tower's makeup and blowdown unit (facts schema 37 appended, steam generation batch WP7): its four hidden port devices
     * in the port lane beside the basin, and accounts that hold makeup water with its hardness and blowdown water with its
     * dissolved salts. The image {@code schema-37-towers} holds it.
     */
    private static void towerUnit(EventPathWorld world,long basin) {
        var ids=new long[4];var faces=List.of(Direction.EAST,Direction.WEST,Direction.EAST,Direction.WEST);var kinds=List.of(Kind.VOID,Kind.GENERATOR,Kind.VOID,Kind.GENERATOR);
        for(int k=0;k<4;k++) {
            long id=world.ledger.nextIdentity();var cell=new PhysicalFluidTopology.Position(EventPathWorld.DIM,60+k,64,0).withLane(PhysicalFluidTopology.PORT_LANE);
            var device=PhysicalFluidTopology.Device.builder(id,cell,kinds.get(k),faces.get(k),new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1,.1,com.wormzjl.icheme.science.fluid.network.PipeResistance.DEFAULT_ROUGHNESS_METRES,0),com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve.converter())
                    .ports(List.of(new PhysicalFluidTopology.Port(cell,faces.get(k),PassiveNetwork.PhasePort.BULK))).build();
            world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,new FluidDeviceSpec(1,298.15,k%2==0?TowerCut.VOID_PRESSURE:TowerCut.GENERATOR_PRESSURE,FluidDeviceSpec.water(CATALOG).composition()),0))),id+1,null);
            ids[k]=id;
        }
        world.runTo(world.ledger.onlineTick()+20);
        var list=world.model.components();int water=list.indexOf("Water");var none=com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY;
        double[] makeup=new double[list.size()],hard=new double[list.size()],out=new double[list.size()],salt=new double[list.size()];
        makeup[water]=2500;hard[water]=.005;out[water]=1200;salt[water]=.012;
        var unit=TowerUnit.empty(basin,ids[0],ids[1],ids[2],ids[3],list.size())
                .with(TowerUnit.Account.MAKEUP,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(makeup,-7.1e7),none,new AccountTags(new TreeMap<>(Map.of("hardness",hard)))))
                .with(TowerUnit.Account.OUT,new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(out,-3.4e7),none,new AccountTags(new TreeMap<>(Map.of("dissolved_salts",salt)))));
        world.ledger.tower(unit);
    }
    /** The tower units (facts schema 37, WP7): by unit, its four ports, then each account in order, its moles, energy and tags by id. */
    private static String towerUnits(WorldTopologyLedger.Snapshot world){return towerUnits(world,world.basis().components());}
    /** The same with every account on {@code axis}, by component id: a corpus image is compared on its own saved axis, as its stills are. */
    private static String towerUnits(WorldTopologyLedger.Snapshot world,List<String> axis) {
        var text=new StringBuilder();
        for(var u:new TreeMap<>(world.towers()).values()) {
            if(text.length()>0)text.append(';');
            text.append(u.id()).append('=').append(u.makeupIn()).append(',').append(u.makeupGive()).append(',').append(u.blowdownTake()).append(',').append(u.blowdownOut());
            for(var h:u.accounts())text.append('|').append(Arrays.toString(onto(h.account().moles(),world.basis().components(),axis))).append('@').append(h.account().energy()).append(h.tags()==null?"":h.tags().totals().toString());
        }
        return text.toString();
    }
    /** Each tower's blowdown target, kg/kg, by vessel (facts schema 37 appended, steam generation batch WP7). The image {@code schema-37-towers} holds one at 800 mg/kg. */
    private static String towers(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(r.spec().tower()!=null){if(text.length()>0)text.append(';');text.append(r.device().id()).append('=').append(r.spec().towerTarget());}
        return text.toString();
    }
    /**
     * The boiler units (facts schema 37, WP3): by unit, each account in nozzle order then the contents, its moles, energy and tags
     * by id, then its scale and heat left, and (WP4) its slot where it holds one. The RELIEF account (batch
     * 2026-12-09-boiler-revision, D4) is left out of the accounts and named after them where it holds anything (an image written
     * before it reads it empty).
     */
    private static String boilers(WorldTopologyLedger.Snapshot world){return boilers(world,world.basis().components());}
    /** The same with every account on {@code axis}, by component id: a corpus image is compared on its own saved axis, as its stills are. */
    private static String boilers(WorldTopologyLedger.Snapshot world,List<String> axis) {
        var text=new StringBuilder();
        for(var e:new TreeMap<>(world.boilers()).entrySet()) {
            if(text.length()>0)text.append(';');
            text.append(e.getKey()).append('=');
            var holdings=new ArrayList<>(e.getValue().holdings());
            var relief=holdings.remove(BoilerCut.Nozzle.RELIEF.ordinal());
            for(int k=0;k<holdings.size();k++) {
                var h=holdings.get(k);
                if(k>0)text.append('|');
                text.append(Arrays.toString(onto(h.account().moles(),world.basis().components(),axis))).append('@').append(h.account().energy()).append(h.tags()==null?"":h.tags().totals().toString());
            }
            if(Arrays.stream(relief.account().moles()).anyMatch(n->n!=0)||relief.account().energy()!=0)
                text.append("/relief=").append(Arrays.toString(onto(relief.account().moles(),world.basis().components(),axis))).append('@').append(relief.account().energy());
            text.append('/').append(e.getValue().scaleKg()).append('/').append(e.getValue().heatLeft());
            if(e.getValue().fuelStack()!=null)text.append("/fuel=").append(e.getValue().fuelStack());
            // D7: the other slots and the pit where any holds something (an image written before them reads them empty).
            var slots=e.getValue().slots();
            if(slots!=null&&!slots.equals(ItemSlots.of(slots.first())))text.append("/slots=").append(slots);
            var b=world.active().get(e.getKey());
            if(b!=null)text.append('/').append(b.spec().boiler());
        }
        return text.toString();
    }
    /** The substations' buffer units (facts schema 37, brief 18): by identity, its origin and its rated power, W. */
    private static String buffers(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var u:new TreeMap<>(world.buffers()).values()) {
            if(text.length()>0)text.append(';');
            var p=u.position();text.append(u.id()).append('=').append(p.x()).append(',').append(p.y()).append(',').append(p.z()).append('/').append(u.ratedPower());
        }
        return text.toString();
    }
    /** The desalter units' holdings (facts schema 37): by unit, each account in nozzle order then the contents, its moles, energy and tags by id. */
    private static String desalters(WorldTopologyLedger.Snapshot world){return desalters(world,world.basis().components());}
    /** The same with every account on {@code axis}, by component id: a corpus image is compared on its own saved axis, as its stills are. */
    private static String desalters(WorldTopologyLedger.Snapshot world,List<String> axis) {
        var text=new StringBuilder();
        for(var e:new TreeMap<>(world.desalters()).entrySet()) {
            if(text.length()>0)text.append(';');
            text.append(e.getKey()).append('=');
            var holdings=e.getValue().holdings();
            for(int k=0;k<holdings.size();k++) {
                var h=holdings.get(k);
                if(k>0)text.append('|');
                text.append(Arrays.toString(onto(h.account().moles(),world.basis().components(),axis))).append('@').append(h.account().energy()).append(h.tags()==null?"":h.tags().totals().toString());
            }
        }
        return text.toString();
    }
    /**
     * Facts schema 30 (batch 2026-11-17-three-phase-separator): a standing drum, 1 m by 3 m, with a demister in its spec's
     * vessel geometry. Every other vessel has none.
     */
    private static void demisters(EventPathWorld world) {
        var g=VesselGeometry.round(VesselGeometry.Form.VERTICAL_DRUM,1,3,0,0).withDemister(true);
        world.place(138,64,0,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(g.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(CATALOG).composition(),SlurryFeed.NONE,g.height(),false,g,null),.05);
    }
    /** The vessels whose geometry has a demister: what schema 30 carries. */
    private static long demisters(WorldTopologyLedger.Snapshot world){return world.active().values().stream().filter(r->r.spec().geometry().demister()).count();}
    /** Each vessel with internals (facts schema 37 appended, batch 2026-12-09-boiler-revision D3): by device, its form, capacity and band. */
    private static String internals(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values()) {
            var g=r.spec().geometry();if(!g.internals())continue;
            if(text.length()>0)text.append(';');
            text.append(r.device().id()).append('=').append(g.form()).append('/').append(g.capacity()).append('/').append(g.internalsLow()).append('/').append(g.internalsHigh()).append('/').append(g.internalsShare());
        }
        return text.toString();
    }
    /**
     * Facts schema 30: a spec's demister survives an exact load and a facts-only rebuild, and round-trips the facts record;
     * an image written before it (schema 29) reads every vessel without one.
     */
    @Test void aDemisterSurvivesBothLoads() throws IOException {
        var world=corpusWorld();var saved=image(world);
        assertEquals(1,demisters(world.ledger.snapshot()));
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG))) {
            assertEquals(1,demisters(restored.world().orElseThrow()),"the demister is a fact: "+restored.route());
            assertEquals(1,restored.checkpoint().islands().stream().flatMap(e->e.snapshot().graph().reservoirs().stream()).filter(n->n.inventory().geometry().demister()).count(),
                    "the engine's vessel carries it: "+restored.route());
        }
        var registration=world.ledger.active().values().stream().filter(r->r.spec().geometry().demister()).findFirst().orElseThrow();
        var section=FluidFacts.section(f->FluidFacts.registration(f,registration));
        var read=FluidFacts.read(section,0,section.length,"a drum with a demister",r->FluidFacts.registration(r));
        assertEquals(registration.spec(),read.spec());assertTrue(read.spec().geometry().demister());
    }
    /**
     * Facts schema 37 (batch 2026-11-16-solute-reaction-system, WP2c): a 1.5 bar water generator whose spec states 1 g of
     * salt per kg of water fills a nitrogen tank on each side; the east one is then removed, so the destroyed total books
     * its salt. The generator stays, its spec's contents a fact of the registry.
     */
    private static void tagged(EventPathWorld world) {
        double[] nitrogen=FluidDeviceSpec.nitrogen(CATALOG).composition();int z=-50;
        world.place(0,64,z,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(1,298.15,101325,nitrogen),.05);
        world.place(1,64,z,Kind.PIPE,Direction.EAST,.05);
        world.place(2,64,z,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,298.15,150000,FluidDeviceSpec.water(CATALOG).composition()).withContents(Map.of("salt",Map.of("Water",1e-3))),.05);
        world.place(3,64,z,Kind.PIPE,Direction.EAST,.05);
        long second=world.place(4,64,z,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(1,298.15,101325,nitrogen),.05);
        world.runTo(world.ledger.onlineTick()+200);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(second,null)),world.ledger.nextIdentity(),null);
        world.runTo(world.ledger.onlineTick()+20);
    }
    /**
     * What facts schema 37 carries: the vessels that hold explicit tags and their kilograms per tag id, the two totals' tag
     * masses, and every spec that states contents, by identity.
     */
    private String tags(WorldTopologyLedger.Snapshot ledger,FluidCheckpointCodec.Checkpoint checkpoint) {
        int vessels=0;var held=new TreeMap<String,Double>();
        for(var entry:checkpoint.islands()) {
            var axis=entry.key().on(model).tagModel();
            for(var n:entry.snapshot().graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR&&n.inventory().tags()!=null) {
                vessels++;for(int t=0;t<axis.tagCount();t++){double kg=n.inventory().tags().total(t);if(kg!=0)held.merge(axis.tags().get(t).id(),kg,Double::sum);}
            }
        }
        var contents=new TreeMap<Long,Object>();for(var r:ledger.active().values())if(!r.spec().contents().isEmpty())contents.put(r.device().id(),r.spec().contents());
        return "vessels "+vessels+" "+held+"; constructed "+new TreeMap<>(ledger.constructed().tagMasses())+"; destroyed "+new TreeMap<>(ledger.destroyed().tagMasses())+"; contents "+contents;
    }
    /** {@link #tags} of an image written before facts schema 37: no vessel holds tags, no total books any, no spec states contents. */
    private static final String NO_TAGS="vessels 0 {}; constructed {}; destroyed {}; contents {}";
    /**
     * Facts schema 28 (batch 2026-11-15-supercritical-fluids, S8): a plunger pump casing, a PP-10 (10 m³/h at 300 rpm, relief
     * rise 25 MPa) with a set flow, and a PP-100 switched off (the {@code plunger_pump} law a new name in the four fields every
     * law carries; no pipe meets them). A liquid law: without its own case it would be saved as a centrifugal pump.
     */
    private static void plungerPumps(EventPathWorld world) {
        long small=world.ledger.nextIdentity(),large=small+1;var spec=FluidDeviceSpec.nitrogen(CATALOG);
        var smallLaw=com.wormzjl.icheme.science.machine.PlungerPump.of(com.wormzjl.icheme.science.machine.PlungerPump.model(2));
        var largeLaw=com.wormzjl.icheme.science.machine.PlungerPump.of(com.wormzjl.icheme.science.machine.PlungerPump.model(4));
        world.registry.submit(List.of(
                new WorldTopologyLedger.Edit(small,new WorldTopologyLedger.Registration(machine(small,110,240,Kind.PUMP,new FlowControl.Machine(smallLaw,0,true,.002,0)),spec,0)),
                new WorldTopologyLedger.Edit(large,new WorldTopologyLedger.Registration(machine(large,110,244,Kind.PUMP,new FlowControl.Machine(largeLaw,0,false,0,0)),spec,0))),large+1,null);
    }
    /** The plunger pump casings, each its identity, displacement (m³/s), relief rise (Pa), rated speed, switch and set flow, in identity order: what schema 28 carries. */
    private static String plungerPumps(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(r.device().control() instanceof FlowControl.Machine m&&m.law() instanceof com.wormzjl.icheme.science.machine.PlungerPump p){
            if(!text.isEmpty())text.append(";");text.append(r.device().id()).append("=").append(p.displacement()).append("/").append(p.reliefRise()).append("/").append(p.ratedSpeed()).append("/").append(m.enabled()).append("/").append(m.setFlow());}
        return text.toString();
    }
    /** A plunger pump casing's facts (schema 28) survive an exact load and a facts-only rebuild as a plunger pump. */
    @Test void aPlungerPumpsFactsSurviveBothExactAndFactsOnlyLoads(){
        var world=corpusWorld();var saved=image(world);var expected=plungerPumps(world.ledger.snapshot());
        assertEquals(2,expected.split(";").length,"the corpus world has two plunger pumps: "+expected);
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG)))
            assertEquals(expected,plungerPumps(restored.world().orElseThrow()),restored.route()+": the plunger pumps as saved");
    }
    @Test void gasAndWaterIntakesKeepTheirOwnBlockKindOnRead() {
        var position = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 0, 64, -40);
        var intake = Placement.intake(8, position, Direction.EAST, .05, model);
        var gasBytes = FluidFacts.section(f -> FluidFacts.registration(f, intake));
        var gas = FluidFacts.read(gasBytes, 0, gasBytes.length, "gas intake", r -> FluidFacts.registration(r));
        assertTrue(FluidWorldAuthority.gasIntake(gas));
        assertFalse(FluidWorldAuthority.waterIntake(gas));
        assertArrayEquals(gasBytes, FluidFacts.section(f -> FluidFacts.registration(f, gas)));

        var water = Placement.waterIntake(9, position, Direction.EAST, .05, CATALOG, false);
        var waterBytes = FluidFacts.section(f -> FluidFacts.registration(f, water));
        var back = FluidFacts.read(waterBytes, 0, waterBytes.length, "water intake", r -> FluidFacts.registration(r));
        assertEquals(water.spec(), back.spec());
        assertEquals(water.device(), back.device());
        assertTrue(FluidWorldAuthority.waterIntake(back));
        assertFalse(FluidWorldAuthority.gasIntake(back));
        assertFalse(back.device().generatorEnabled());
    }
    /** Facts schema 27 (batch 2026-11-15-fluid-interfaces, W2): a gas intake, the atmosphere as a generator ({@code ambient}), on a dead-end pipe. */
    private static void intake(EventPathWorld world) {
        long id=world.ledger.nextIdentity();
        var record=Placement.intake(id,new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,-40),Direction.EAST,.05,world.model);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,record)),id+1,null);
        world.place(1,64,-40,Kind.PIPE,Direction.EAST,.05);
    }
    /**
     * Facts schema 27 (batch 2026-11-15-fluid-interfaces, W4): a liquid hopper, a converter's fill port on its own
     * ({@link ConverterUnit#hopper}), on a dead-end pipe, its Forge tank holding 2 500 mB of water.
     */
    private static void hopper(EventPathWorld world) {
        long id=world.ledger.nextIdentity();
        var record=Placement.hopper(id,new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,-42),Direction.EAST,.05,FluidDeviceSpec.nitrogen(world.catalog).composition());
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,record)),id+1,null);
        world.place(1,64,-42,Kind.PIPE,Direction.EAST,.05);
        world.ledger.converter(ConverterUnit.hopper(id,Placement.HOPPER_RATE,Placement.HOPPER_CAPACITY).withTank("minecraft:water",2500,0));
    }
    /**
     * Facts schema 29 (batch 2026-11-16-fouling-corrosion, WP2): a closed 3 m3 stainless steel vessel (its spec's
     * {@code metallurgy}) with 0.4 mm of its wall lost; the breached vessel wrecked with 1.25 mm lost; the first heat side
     * fouled to 0.0007 m²K/W. Every other device is new and clean and carries no entry.
     */
    private static void walls(EventPathWorld world) {
        long stainless=world.place(134,64,0,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(3,298.15,101325,FluidDeviceSpec.nitrogen(CATALOG).composition()).withMetallurgy(Metallurgy.STAINLESS_STEEL),.05);
        long blasted=world.ledger.active().values().stream().filter(r->r.spec().breached()).mapToLong(r->r.device().id()).min().orElseThrow();
        long side=world.ledger.active().values().stream().filter(r->r.device().kind()==Kind.HEAT_SIDE).mapToLong(r->r.device().id()).min().orElseThrow();
        world.ledger.integrity(Map.of(stainless,new WorldTopologyLedger.IntegrityFacts(.4,0,false),blasted,new WorldTopologyLedger.IntegrityFacts(1.25,0,true),
                side,new WorldTopologyLedger.IntegrityFacts(0,.0007,false)));
    }
    /** The walls' facts in identity order, and every spec of another material than carbon steel: what schema 29 carries. */
    private static String walls(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var e:new TreeMap<>(world.integrity()).entrySet()){if(!text.isEmpty())text.append(";");var w=e.getValue();text.append(e.getKey()).append("=").append(w.wallLoss()).append("/").append(w.fouling()).append("/").append(w.wrecked());}
        for(var r:new TreeMap<>(world.active()).values())if(r.spec().metallurgy()!=Metallurgy.CARBON_STEEL){if(!text.isEmpty())text.append(";");text.append(r.device().id()).append(":").append(r.spec().metallurgy());}
        return text.toString();
    }
    /**
     * Facts schema 29: the walls' facts and a spec's material survive an exact load and a facts-only rebuild; a registration
     * of another material round-trips the facts record; an older image reads every wall new and clean and every spec carbon
     * steel; a damaged entry (a negative loss, a deposit above the cap, a duplicate device) refuses the section.
     */
    /**
     * A desalter's grid plan area (batch 2026-11-16-solute-reaction-system, WP6 P2), in facts schema 37: a spec
     * with grids round-trips the facts record and differs from one without; the schema-36 image (main's last before the field; the earlier images hold
     * an exchanger without a saved bypass, which schema 36 refuses) reads every spec without grids.
     */
    @Test void aDesaltersGridAreaRoundTrips() throws IOException {
        var world=corpusWorld();
        var vessel=world.ledger.active().values().stream().filter(r->r.device().kind()==Kind.RESERVOIR).findFirst().orElseThrow();
        var desalter=new WorldTopologyLedger.Registration(vessel.device(),vessel.spec().withGridArea(56),vessel.revision());
        var section=FluidFacts.section(f->FluidFacts.registration(f,desalter));
        var read=FluidFacts.read(section,0,section.length,"a desalter's registration",r->FluidFacts.registration(r));
        assertEquals(desalter.spec(),read.spec());assertEquals(56,read.spec().gridArea());
        assertNotEquals(vessel.spec(),desalter.spec(),"the grids are part of the spec's identity");
        assertThrows(IllegalArgumentException.class,()->vessel.spec().withGridArea(-1));
    }
    /**
     * A desalter's controls (batch 2026-11-24-test-world-desalter, D0 to D2), after the spec record's optional mark in facts
     * schema 37: its shape's operating pressure and both set points round-trip the facts record and are part of the spec's
     * identity; a desalter with none writes the record it wrote before the fields (the corpus image reads every spec with
     * none); a value out of range is refused.
     */
    @Test void aDesaltersControlsRoundTrip() throws IOException {
        var world=corpusWorld();
        var vessel=world.ledger.active().values().stream().filter(r->r.device().kind()==Kind.RESERVOIR).findFirst().orElseThrow();
        var bare=new WorldTopologyLedger.Registration(vessel.device(),vessel.spec().withGridArea(56),vessel.revision());
        var set=new WorldTopologyLedger.Registration(vessel.device(),bare.spec().withDesalter(1.421e6,1.3e6,.4),vessel.revision());
        var section=FluidFacts.section(f->FluidFacts.registration(f,set));
        var read=FluidFacts.read(section,0,section.length,"a desalter's registration",r->FluidFacts.registration(r));
        assertEquals(set.spec(),read.spec());assertEquals(1.421e6,read.spec().operatingPressure());assertEquals(1.3e6,read.spec().desalterPressure());assertEquals(.4,read.spec().interfaceHeight());
        assertEquals(1.3e6,read.spec().controlPressure(),"the player's set over the shape's");
        assertNotEquals(bare.spec(),set.spec(),"the controls are part of the spec's identity");
        var plain=FluidFacts.section(f->FluidFacts.registration(f,bare));
        assertTrue(plain.length<=section.length-3*8,"a desalter with none writes no field: "+plain.length+" of "+section.length);
        assertEquals(bare.spec(),FluidFacts.read(plain,0,plain.length,"a desalter's registration",r->FluidFacts.registration(r)).spec());
        assertEquals(0,bare.spec().controlPressure());assertEquals(0,bare.spec().interfaceSet(),"no controls without an operating pressure");
        assertThrows(IllegalArgumentException.class,()->bare.spec().withDesalter(5e4,0,0));
        assertThrows(IllegalArgumentException.class,()->bare.spec().withDesalter(1.4e6,0,.9*bare.spec().levelHeight()));
    }
    @Test void wallFactsAndMaterialsSurviveBothLoads() throws IOException {
        var world=corpusWorld();var saved=image(world);var expected=walls(world.ledger.snapshot());
        assertFalse(expected.isEmpty());
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG)))
            assertEquals(expected,walls(restored.world().orElseThrow()),"the walls are facts: "+restored.route());
        var registration=world.ledger.active().values().stream().filter(r->r.spec().metallurgy()==Metallurgy.STAINLESS_STEEL).findFirst().orElseThrow();
        var section=FluidFacts.section(f->FluidFacts.registration(f,registration));
        var read=FluidFacts.read(section,0,section.length,"a stainless registration",r->FluidFacts.registration(r));
        assertEquals(registration.spec(),read.spec());assertEquals(Metallurgy.STAINLESS_STEEL,read.spec().metallurgy());
        assertNotEquals(registration.spec(),registration.spec().withMetallurgy(Metallurgy.CARBON_STEEL),"the material is part of the spec's identity");
        // The section alone: a valid entry reads; a damaged one refuses as its neighbours do.
        var good=FluidFacts.section(f->new IntegritySection().write(f,world.ledger.snapshot()));
        var builder=FluidFacts.World.builder();FluidFacts.read(good,0,good.length,"walls",r->{new IntegritySection().read(r,builder);return null;});
        for(var damaged:List.<java.util.function.Consumer<FluidFacts.Fields>>of(
                f->f.list(List.of(1L),(q,id)->q.count(id).f64(-1).f64(0).bool(false)),
                f->f.list(List.of(1L),(q,id)->q.count(id).f64(0).f64(.01).bool(false)),
                f->f.list(List.of(1L),(q,id)->q.count(id).f64(WorldTopologyLedger.IntegrityFacts.MAX_LOSS*2).f64(0).bool(false)),
                f->f.list(List.of(0L),(q,id)->q.count(id).f64(1).f64(0).bool(false)),
                f->f.list(List.of(1L,1L),(q,id)->q.count(id).f64(1).f64(0).bool(false)))) {
            var bytes=FluidFacts.section(damaged);
            assertThrows(IllegalArgumentException.class,()->FluidFacts.read(bytes,0,bytes.length,"damaged walls",r->{new IntegritySection().read(r,FluidFacts.World.builder());return null;}));
        }
    }
    /**
     * Facts schema 29, WP8: a column unit's tray fouling, wall loss and material survive an exact load and a facts-only
     * rebuild; a unit written before them (schema 27) is a clean, new carbon steel column; a material this build does not
     * know refuses the section.
     */
    @Test void aColumnsWearSurvivesBothLoads() throws IOException {
        var world=corpusWorld();var saved=image(world);var unit=world.ledger.columns().values().iterator().next();
        assertEquals(.6,unit.trayFouling(),0);assertEquals(1.25,unit.wallLoss(),0);assertEquals(Metallurgy.STAINLESS_STEEL,unit.material());
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG))) {
            var back=restored.world().orElseThrow().columns().get(unit.id());
            assertEquals(.6,back.trayFouling(),0,restored.route().toString());assertEquals(1.25,back.wallLoss(),0);assertEquals(Metallurgy.STAINLESS_STEEL,back.material());
        }
        // The section alone: the unit reads back; its material renamed to one this build does not know refuses it.
        var good=FluidFacts.section(f->new ColumnFacts().write(f,world.ledger.snapshot()));
        var builder=FluidFacts.World.builder();FluidFacts.read(good,0,good.length,"columns",r->{new ColumnFacts().read(r,builder);return null;});
        var name="STAINLESS_STEEL".getBytes(java.nio.charset.StandardCharsets.UTF_8);int at=-1;
        for(int i=0;i+name.length<=good.length&&at<0;i++)if(java.util.Arrays.equals(good,i,i+name.length,name,0,name.length))at=i;
        assertTrue(at>=0,"the material is saved by name");
        var damaged=good.clone();damaged[at+name.length-1]='X';
        assertThrows(IllegalArgumentException.class,()->FluidFacts.read(damaged,0,damaged.length,"damaged columns",r->{new ColumnFacts().read(r,FluidFacts.World.builder());return null;}));
    }
    /** Facts schema 26 (batch 2026-11-15-pollution-system, WP6b): a closed 4 m3 vessel a blast breached, standing open to the air. */
    private static long breached(EventPathWorld world) {
        return world.place(130,64,0,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(4,298.15,101325,FluidDeviceSpec.nitrogen(CATALOG).composition()).withBreached(true),.05);
    }
    /** The breached vessels' identities, in identity order: what schema 26 carries. */
    private static String breached(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(r.spec().breached()){if(!text.isEmpty())text.append(";");text.append(r.device().id());}
        return text.toString();
    }
    /**
     * Facts schema 26 (WP6b): a breached vessel's spec survives an exact load and a facts-only rebuild, its rebuilt vessel
     * open, not rigid and without a gas blanket, while it stays built closed; its registration round-trips the facts record;
     * and the schema-25 image, written before the field, reads every vessel whole.
     */
    @Test void aBreachedVesselSurvivesBothLoads() throws IOException {
        var world=corpusWorld();var saved=image(world);var active=world.ledger.snapshot().active();
        var registration=active.values().stream().filter(r->r.spec().breached()).findFirst().orElseThrow();long id=registration.device().id();
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG))) {
            var r=restored.world().orElseThrow().active().get(id);
            assertTrue(r.spec().breached()&&!r.spec().open()&&r.spec().vented(),"the breach is a fact: "+restored.route());
            var node=restored.checkpoint().islands().stream().flatMap(e->e.snapshot().graph().reservoirs().stream()).filter(n->n.id()==id).findFirst().orElseThrow();
            assertTrue(node.inventory().open()&&!node.inventory().rigid()&&node.inventory().blanket()==0,"the breached vessel stands open: "+restored.route());
        }
        var section=FluidFacts.section(f->FluidFacts.registration(f,registration));
        var read=FluidFacts.read(section,0,section.length,"a breached registration",r->FluidFacts.registration(r));
        assertEquals(registration.spec(),read.spec());assertTrue(read.spec().breached());
        assertNotEquals(registration.spec(),registration.spec().withBreached(false),"the breach is part of the spec's identity");
    }
    /** The vessels {@link #phases} fills: nitrogen over water, oil over water under their gas, boiling water, and oil over water in a blanketed drum with a pressure safety valve. */
    private long wetNitrogen,oilOverWater,boiling,guardedOil;
    /**
     * Facts schema 25 (batch 2026-11-11-aqueous-solvents, W3b step 6; 24 before the merge of main 0.28.0): three slack 20 m3 vessels, each fed for 5 s by its
     * own generator, then cut off: wet nitrogen (a gas over an aqueous liquid that holds dissolved nitrogen), wet crude
     * (a gas, an oil and an aqueous liquid) and water from 380 K at 1.5 bar (one compound, boiling at the ambient pressure).
     * A fourth, fed wet crude the same way, is a closed drum with a gas blanketing valve (1.35 bar) and a pressure safety
     * valve (4.5 bar) on its gas ports (main's schemas 22 and 23): both liquids under a blanket and a relief set pressure.
     */
    private void phases(EventPathWorld world) {
        double[] nitrogen=FluidDeviceSpec.nitrogen(CATALOG).composition(),water=FluidDeviceSpec.water(CATALOG).composition(),wet=nitrogen.clone();
        for(int c=0;c<wet.length;c++)wet[c]+=water[c];
        var crude=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(FluidTestSupport.oneCubicMetreState(model,FluidTestSupport.Mixture.WET_CRUDE,298.15,120000));
        var feeds=List.of(new FluidDeviceSpec(1,298.15,120000,wet),new FluidDeviceSpec(1,298.15,120000,crude),new FluidDeviceSpec(1,380,150000,water));
        var generators=new ArrayList<WorldTopologyLedger.Edit>();var tanks=new long[3];
        for(int k=0;k<3;k++) {
            int z=200+4*k;
            generators.add(new WorldTopologyLedger.Edit(world.place(0,64,z,Kind.GENERATOR,Direction.EAST,feeds.get(k),.05),null));
            for(int x=1;x<=2;x++)world.place(x,64,z,Kind.PIPE,Direction.EAST,.05);
            tanks[k]=world.place(3,64,z,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(20,298.15,101325,nitrogen),.05);
        }
        {
            int z=216;
            generators.add(new WorldTopologyLedger.Edit(world.place(0,64,z,Kind.GENERATOR,Direction.EAST,feeds.get(1),.05),null));
            for(int x=1;x<=2;x++)world.place(x,64,z,Kind.PIPE,Direction.EAST,.05);
            long id=world.ledger.nextIdentity();var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,3,64,z);
            var g=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7);
            var ports=List.of(new PhysicalFluidTopology.Port(node,Direction.WEST,PassiveNetwork.PhasePort.LIQUID),
                    new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM,3,68,z),Direction.EAST,PassiveNetwork.PhasePort.VAPOR,PhysicalFluidTopology.ConnectionRole.BLANKET),
                    new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM,3,68,z+3),Direction.UP,PassiveNetwork.PhasePort.VAPOR,PhysicalFluidTopology.ConnectionRole.RELIEF));
            var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,Direction.EAST,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
            var spec=new FluidDeviceSpec(g.capacity(),298.15,101325,nitrogen,SlurryFeed.NONE,g.height(),false,g,null,135000).withRelief(450000,null);
            world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
            guardedOil=id;
        }
        world.runTo(world.ledger.onlineTick()+100);
        world.registry.submit(generators,world.ledger.nextIdentity(),null);world.runTo(world.ledger.onlineTick()+40);
        wetNitrogen=tanks[0];oilOverWater=tanks[1];boiling=tanks[2];
    }
    /** Every vessel state of a checkpoint on the world list, by device identity. */
    private Map<Long,FluidThermodynamics.State> states(FluidCheckpointCodec.Checkpoint checkpoint) {
        var out=new TreeMap<Long,FluidThermodynamics.State>();
        for(var entry:checkpoint.islands()) {
            var own=entry.key().on(model);
            for(var n:entry.snapshot().graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR)out.put(n.id(),IslandSets.paddedNode(n,own,model).state());
        }
        return out;
    }
    /**
     * Facts schema 25: a vessel row carries its oil and aqueous slots, so a rebuild from the facts alone gives every vessel
     * the three slots of its saved state bit for bit: the gas over water with its dissolved nitrogen, the oil over water,
     * the one compound in two phases, the empty vessel and the rigid one. The exact load compares every row with the
     * live state (FluidFacts.disagreement), so its route proves they agree.
     */
    @Test void aVesselsThreeSlotsRebuildFromItsFactsBitForBit() {
        var world=corpusWorld();var image=image(world);
        var exact=load(image,key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.EXACT,exact.route(),"the facts agree with the state: "+exact.reason());
        var rebuilt=load(edited(image,core->core.putInt("StateFormat",FluidCheckpointCodec.VERSION+1)),key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS,rebuilt.route());
        var saved=states(exact.checkpoint());var read=states(rebuilt.checkpoint());
        assertEquals(saved.keySet(),read.keySet());
        for(var e:saved.entrySet()) {
            var a=e.getValue();var b=read.get(e.getKey());String vessel="vessel "+e.getKey();
            assertEquals(a.temperature(),b.temperature(),vessel);assertEquals(a.pressure(),b.pressure(),vessel);
            assertArrayEquals(a.vaporAmountsView(),b.vaporAmountsView(),vessel+" vapour");
            assertArrayEquals(a.liquidAmountsView(),b.liquidAmountsView(),vessel+" oil");
            assertArrayEquals(a.aqueousAmountsView(),b.aqueousAmountsView(),vessel+" aqueous");
        }
        int w=model.componentCount()-1,n2=com.wormzjl.icheme.science.material.MaterialTestBasis.NITROGEN;
        var gas=saved.get(wetNitrogen);double[] wetLiquid=gas.liquidAmountsView(),wetAqueous=gas.aqueousAmountsView();
        assertTrue(gas.vaporAmountsView()[n2]>0&&wetLiquid[w]+wetAqueous[w]>0&&wetLiquid[n2]+wetAqueous[n2]>0,"a gas over water with dissolved nitrogen: "+gas);
        var three=saved.get(oilOverWater);
        assertTrue(Arrays.stream(three.vaporAmountsView()).sum()>0&&Arrays.stream(three.liquidAmountsView()).sum()>0&&Arrays.stream(three.aqueousAmountsView()).sum()>0,"three phases: "+three);
        var guarded=saved.get(guardedOil);var guard=world.ledger.snapshot().active().get(guardedOil).spec();
        assertTrue(Arrays.stream(guarded.liquidAmountsView()).sum()>0&&Arrays.stream(guarded.aqueousAmountsView()).sum()>0&&guard.blanket()==135000&&guard.relief()==450000,"both liquids under a blanket and a relief set pressure: "+guarded);
        var one=saved.get(boiling);double steam=one.vaporAmountsView()[w],liquid=one.liquidAmountsView()[w]+one.aqueousAmountsView()[w];
        assertTrue(steam>0&&liquid>0,"water in two phases: "+one);
        var stock=contents(exact.checkpoint());
        assertEquals(steam+liquid,Arrays.stream(((PassiveNetwork.Inventory)stock.get(boiling)).moles()).sum(),1e-9*(steam+liquid),"one compound");
        assertTrue(stock.values().stream().anyMatch(v->v instanceof PassiveNetwork.Inventory i&&Arrays.stream(i.moles()).sum()==0),"an empty vessel");
        assertTrue(rigid(exact.checkpoint())>0,"a rigid vessel");
        var core=FluidCheckpointCodec.readCore(image.core());
        for(var row:core.islands()) {
            var pack=image.packs().get(row.unit().pack());var facts=FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id());
            for(var v:facts.vessels())assertTrue(v.oil()!=null&&v.aqueous()!=null&&v.oil().length==v.moles().length,"vessel "+v.id()+" carries its two liquid slots");
        }
    }
    /** An island section of one vessel row, {@code slots} fields after its {@code rigid} and nothing more (a row without its tag field), then no filter and no drift. */
    private byte[] vesselRow(double[] moles,double[] liquid,double[] vapor,double waterLiquid,double waterVapor,double[]... slots) {
        return FluidFacts.section(f->f.text("minecraft:overworld").text(CORPUS_PACKAGE).list(model.components(),(c,id)->c.text(id.toString())).list(List.of(1L),(q,id)->{
            q.i64(id).f64(1).f64(1).bool(false).doubles(moles).f64(-5e4).list(List.of(),(s,none)->{});
            q.f64(300).f64(101325).doubles(liquid).doubles(vapor).f64(waterLiquid).f64(waterVapor).f64(90000).bool(false);
            for(var slot:slots)q.doubles(slot);}).list(List.of(),(q,none)->{}).list(List.of(),(q,none)->{}));
    }
    /**
     * A row that ends at its {@code rigid}, without its slot fields, was written below the baseline and is refused. A row
     * with the fields states them as written, whatever the summed fields say. A row with one slot of two, a slot off the axis
     * or a negative amount is damaged.
     */
    @Test void aRowWithoutTheSlotFieldsIsRefusedAndOneWithThemReadsAsWritten() {
        int w=model.componentCount()-1;
        var wet=FluidTestSupport.oneCubicMetreState(model,FluidTestSupport.Mixture.WET_CRUDE,300,101325);var split=FluidThermodynamics.legacySplit(wet);
        double[] moles=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(wet),liquid=split.liquid(),vapor=split.vapor(),oil=wet.liquidAmountsView().clone(),aqueous=wet.aqueousAmountsView().clone();
        double waterLiquid=split.waterLiquid(),waterVapor=split.waterVapor();
        assertTrue(Arrays.stream(oil).sum()>0&&aqueous[w]>0&&waterVapor>0,"an oil, an aqueous liquid and a wet gas: "+wet);
        var older=vesselRow(moles,liquid,vapor,waterLiquid,waterVapor);
        var refusal=assertThrows(IllegalArgumentException.class,()->FluidFacts.island(older,0,older.length,"an older row")).getMessage();
        assertTrue(refusal.contains("below the baseline"),refusal);
        var current=taggedRow(moles,liquid,vapor,waterLiquid,waterVapor,oil,aqueous,Map.of());
        var now=FluidFacts.island(current,0,current.length,"a current row").vessels().getFirst().state(model);
        assertArrayEquals(oil,now.liquidAmountsView());assertArrayEquals(aqueous,now.aqueousAmountsView());
        assertArrayEquals(wet.vaporAmountsView(),now.vaporAmountsView());
        var negative=aqueous.clone();negative[w]=-1e-9;
        for(var damaged:List.of(vesselRow(moles,liquid,vapor,waterLiquid,waterVapor,oil),taggedRow(moles,liquid,vapor,waterLiquid,waterVapor,oil,new double[w],Map.of()),taggedRow(moles,liquid,vapor,waterLiquid,waterVapor,oil,negative,Map.of())))
            assertThrows(IllegalArgumentException.class,()->FluidFacts.island(damaged,0,damaged.length,"a damaged row"));
    }
    /**
     * Facts schema 20 (batch 2026-11-10-prime-movers): a 300 MW heavy-duty gas turbine's fuel void at its combustor's
     * pressure (control valve source {@code ENGINE}) and its steam coil (heat unit {@code PRIME_MOVER}, side {@code EXHAUST}),
     * its shaft unit ({@code GAS_TURBINE}) naming the fuel void, on a 400 MW two-pole generator; a 20 MW medium-speed
     * engine's fuel void and unit ({@code COMBUSTION_ENGINE}) on a 25 MW twelve-pole generator at 500 rpm. No pipe meets them.
     */
    private void primeMovers(EventPathWorld world) {
        long fuel=world.ledger.nextIdentity(),coil=fuel+1,engine=fuel+2;
        var gt=com.wormzjl.icheme.science.machine.PrimeMover.models(com.wormzjl.icheme.science.machine.PrimeMover.Family.GAS_TURBINE).getLast();
        var ms=com.wormzjl.icheme.science.machine.PrimeMover.models(com.wormzjl.icheme.science.machine.PrimeMover.Family.ENGINE).getLast();
        var voidAt=(java.util.function.Function<Integer,PhysicalFluidTopology.Device>)z->{var p=new PhysicalFluidTopology.Position(EventPathWorld.DIM,120,64,z);
            return PhysicalFluidTopology.Device.builder(z==0?fuel:engine,p,Kind.VOID,Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),FlowControl.ControlValve.engine())
                    .ports(List.of(new PhysicalFluidTopology.Port(p,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.VESSEL))).build();};
        var cold=new PhysicalFluidTopology.Position(EventPathWorld.DIM,124,64,0); var hot=new PhysicalFluidTopology.Position(EventPathWorld.DIM,124,64,3);
        var side=PhysicalFluidTopology.Device.builder(coil,cold,Kind.HEAT_SIDE,Direction.NORTH,new PipeResistance.Geometry(30,.9,1.5e-6,0),new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(cold,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.INLET),
                        new PhysicalFluidTopology.Port(hot,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.OUTLET)))
                .heat(new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.PRIME_MOVER,com.wormzjl.icheme.science.equipment.HeatSides.Side.EXHAUST,53000,0)).build();
        var air=FluidDeviceSpec.nitrogen(CATALOG).composition();
        world.registry.submit(List.of(
                new WorldTopologyLedger.Edit(fuel,new WorldTopologyLedger.Registration(voidAt.apply(0),new FluidDeviceSpec(1,298.15,gt.combustor(),air),0)),
                new WorldTopologyLedger.Edit(coil,new WorldTopologyLedger.Registration(side,FluidDeviceSpec.water(CATALOG),0)),
                new WorldTopologyLedger.Edit(engine,new WorldTopologyLedger.Registration(voidAt.apply(6),new FluidDeviceSpec(1,298.15,101325,air),0))),engine+1,null);
        world.runTo(905);
        var none=ShaftUnit.Settings.DEFAULT;var trip=com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;var fixed=com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED;
        double gtNet=new com.wormzjl.icheme.science.machine.PrimeMover(gt).ratedNet(),msNet=new com.wormzjl.icheme.science.machine.PrimeMover(ms).ratedNet();
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GAS_TURBINE,at(121,0),0,List.of(end(121,0,1,true)),fuel,gtNet,3000,0,fixed,
                new ShaftUnit.Settings(true,com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED,.98,0,0),trip,null));
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR,at(122,0),0,List.of(end(122,0,-1,false)),0,4e8,3000,2,fixed,none,trip,null));
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.COMBUSTION_ENGINE,at(121,6),0,List.of(end(121,6,1,true)),engine,msNet,500,0,fixed,none,trip,null));
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR,at(122,6),0,List.of(end(122,6,-1,false)),0,2.5e7,500,12,fixed,none,trip,null));
    }
    /** The prime movers' fuel voids, each its identity and pressure (Pa), in identity order: what schema 20 carries. */
    private static String primeMovers(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(r.device().engineFuel()){if(!text.isEmpty())text.append(";");text.append(r.device().id()).append("=").append(r.spec().pressure());}
        return text.toString();
    }
    /**
     * Facts schema 19 (batch 2026-11-10-vacuum-pump): two vacuum pump casings, a two-stage liquid ring of 500 m³/h at
     * 1450 rpm and a dry screw of 650 m³/h at 2950 rpm, with a set flow and a switch away from their defaults (the
     * {@code vacuum_pump} law a new name, its type by name; no pipe meets them).
     */
    private void vacuumPumps(EventPathWorld world) {
        long ring=world.ledger.nextIdentity(),screw=ring+1;var spec=FluidDeviceSpec.nitrogen(CATALOG);
        var ringLaw=new com.wormzjl.icheme.science.machine.VacuumPump(com.wormzjl.icheme.science.machine.VacuumPump.Type.LIQUID_RING_TWO_STAGE,500/3600.,1450);
        var screwLaw=new com.wormzjl.icheme.science.machine.VacuumPump(com.wormzjl.icheme.science.machine.VacuumPump.Type.DRY_SCREW,650/3600.,2950);
        world.registry.submit(List.of(
                new WorldTopologyLedger.Edit(ring,new WorldTopologyLedger.Registration(machine(ring,110,0,Kind.COMPRESSOR,new FlowControl.Machine(ringLaw,0,true,.05,0)),spec,0)),
                new WorldTopologyLedger.Edit(screw,new WorldTopologyLedger.Registration(machine(screw,110,4,Kind.COMPRESSOR,new FlowControl.Machine(screwLaw,0,false,0,0)),spec,0))),screw+1,null);
    }
    /** The vacuum pump casings, each its identity, type, capacity (m³/s), rated speed, switch and set flow, in identity order: what schema 19 carries. */
    private static String vacuumPumps(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(r.device().control() instanceof FlowControl.Machine m&&m.law() instanceof com.wormzjl.icheme.science.machine.VacuumPump v){
            if(!text.isEmpty())text.append(";");text.append(r.device().id()).append("=").append(v.type()).append("/").append(v.capacity()).append("/").append(v.ratedSpeed()).append("/").append(m.enabled()).append("/").append(m.setFlow());}
        return text.toString();
    }
    /**
     * Facts schema 16 (batch 2026-11-09-batch-distiller, W3 and W4): a batch still's pot, a solid-fired still with its
     * condenser and four trays, every field away from its default: its head's accounts, the heat left in its burning item,
     * its firing, a closed reflux valve and its totals. Its water side and outlets are identities the facts name; this world
     * places no structure, so they are not registered. And a diverter valve fed from the west, set to its third outlet
     * (its joints, a schema 2 field; its kind a new name).
     */
    /**
     * Facts schema 17 (batch 2026-11-10-steam-ejector-flow): a steam ejector of 0.1 m suction, its suction, motive and
     * discharge ports in a row (its kind and control new names; no pipe meets it).
     */
    private void ejector(EventPathWorld world) {
        long id=world.ledger.nextIdentity();
        var suction=new PhysicalFluidTopology.Position(EventPathWorld.DIM,100,64,2);
        var ports=List.of(new PhysicalFluidTopology.Port(suction,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.SUCTION),
                new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM,100,64,0),Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.INLET),
                new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM,100,64,4),Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.DISCHARGE));
        var device=PhysicalFluidTopology.Device.builder(id,suction,Kind.EJECTOR,Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),
                new FlowControl.Ejector(new com.wormzjl.icheme.science.machine.SteamEjector(.1))).ports(ports).build();
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,FluidDeviceSpec.nitrogen(CATALOG),0))),id+1,null);
    }
    /** The steam ejectors, each its identity and rated load (kg/s), in identity order: what schema 17 carries. */
    /** Facts schema 22: a drum with a gas blanketing valve, its set pressure and its blanket gas port beside its outlet. */
    private static void blanketed(EventPathWorld world) {
        long id=world.ledger.nextIdentity();var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,90,64,8);
        var g=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7);
        var ports=List.of(new PhysicalFluidTopology.Port(node,Direction.NORTH,PassiveNetwork.PhasePort.LIQUID),
                new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM,90,68,8),Direction.WEST,PassiveNetwork.PhasePort.VAPOR,PhysicalFluidTopology.ConnectionRole.BLANKET));
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(g.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(CATALOG).composition(),SlurryFeed.NONE,g.height(),false,g,null,135000);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
    }
    /** Facts schema 23: a blanketed drum with a pressure safety valve on its relief port, and a pipe carrying one, its outlet up. */
    private static void relieved(EventPathWorld world) {
        long id=world.ledger.nextIdentity();var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,96,64,8);
        var g=VesselGeometry.round(VesselGeometry.Form.HORIZONTAL_DRUM,2,6,2.0/3,.7);
        var ports=List.of(new PhysicalFluidTopology.Port(node,Direction.NORTH,PassiveNetwork.PhasePort.LIQUID),
                new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM,96,68,8),Direction.WEST,PassiveNetwork.PhasePort.VAPOR,PhysicalFluidTopology.ConnectionRole.BLANKET),
                new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM,96,68,11),Direction.UP,PassiveNetwork.PhasePort.VAPOR,PhysicalFluidTopology.ConnectionRole.RELIEF));
        var device=PhysicalFluidTopology.Device.builder(id,node,Kind.RESERVOIR,Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).ports(ports).build();
        var spec=new FluidDeviceSpec(g.capacity(),298.15,101325,FluidDeviceSpec.nitrogen(CATALOG).composition(),SlurryFeed.NONE,g.height(),false,g,null,135000).withRelief(450000,null);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(device,spec,0))),id+1,null);
        world.place(100,64,8,Kind.PIPE,Direction.EAST,FluidDeviceSpec.nitrogen(CATALOG).withRelief(250000,Direction.UP),.05);
    }
    /**
     * Facts schema 24 (batch 2026-11-12-fluid-conversion): a fluid converter on an open tank, every field away from its
     * default, its Forge tank holding a fluid no mod registers (kept as its string). Its ports and valves are identities the
     * facts name; this world places no structure, so they are not registered.
     */
    private static void converted(EventPathWorld world) {
        var node=new PhysicalFluidTopology.Position(EventPathWorld.DIM,104,64,8);
        long vessel=world.placeVessel(node,List.of(new PhysicalFluidTopology.Port(node,Direction.EAST,PassiveNetwork.PhasePort.LIQUID)),4,2,true);
        long ports=world.ledger.reserve(4);
        world.ledger.converter(new ConverterUnit(vessel,ports,ports+1,ports+2,ports+3,false,ConverterUnit.Mode.BALANCE,4,.1,new double[]{.9,Double.NaN,.8,.1},
                64000,"gone:fluid",1200,.375,"gone:fluid",2.5));
    }
    /** Each fluid converter: its devices, settings, Forge tank, remainder and account. */
    /**
     * Facts schema 27 (batch 2026-11-15-fluid-interfaces, W6 and W7): between two nitrogen vessels, a pipe with a restriction
     * orifice plate (its K in the pipe's minor loss, a geometry fact since schema 1) and an automated shutoff valve, closed
     * by hand (the source {@code ON_OFF}, its mass target 0).
     */
    private void pipeFittings(EventPathWorld world) {
        double[] nitrogen=FluidDeviceSpec.nitrogen(CATALOG).composition();int z=230;
        world.place(0,64,z,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(1,298.15,150000,nitrogen),.05);
        long plate=world.place(1,64,z,Kind.PIPE,Direction.EAST,.05),valve=world.place(2,64,z,Kind.PIPE,Direction.EAST,.05);
        world.place(3,64,z,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(1,298.15,101325,nitrogen),.05);
        world.runTo(world.ledger.onlineTick()+20);
        assertTrue(world.registry.installPipeOrifice(plate,Direction.EAST,.35));
        assertTrue(world.registry.installPipeActuatedValve(valve,Direction.EAST));
        world.runTo(world.ledger.onlineTick()+20);
        assertTrue(world.registry.toggleActuatedValve(valve));
        world.runTo(world.ledger.onlineTick()+20);
    }
    /** Each pipe with a minor loss, and each automated shutoff valve with its mass target (schema 27). */
    private static String fittings(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values()){var d=r.device();
            if(d.kind()==Kind.PIPE&&d.geometry().minorLoss()>0)text.append(text.isEmpty()?"":";").append(d.id()).append(" K ").append(d.geometry().minorLoss());
            if(d.control() instanceof FlowControl.ControlValve v&&v.onOffValve())text.append(text.isEmpty()?"":";").append(d.id()).append(" ON_OFF ").append(v.massTarget());}
        return text.toString();
    }
    private static String converted(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var u:new TreeMap<>(world.converters()).values()){if(!text.isEmpty())text.append(";");
            text.append(u.id()).append("=").append(u.drain()).append("/").append(u.drainValve()).append("/").append(u.fill()).append("/").append(u.fillValve()).append("/").append(u.closed())
                .append("/").append(u.mode()).append("/").append(u.maxRate()).append("/").append(u.deadband()).append("/").append(Arrays.toString(u.thresholds()))
                .append("/").append(u.capacity()).append("/").append(u.fluid()).append("/").append(u.stored()).append("/").append(u.remainder()).append("/").append(u.accountFluid()).append("/").append(u.account());}
        return text.toString();
    }
    /** Each pressure safety valve: its set pressure and its outlet (a vessel's relief port, or a pipe's face). */
    private static String relieved(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(r.spec().relief()>0){if(!text.isEmpty())text.append(";");
            var port=r.device().reliefPort();
            text.append(r.device().id()).append("=").append(r.spec().relief()).append("/").append(port!=null?port.cell().x()+","+port.cell().y()+","+port.cell().z()+" "+port.face()+" "+port.port():"face "+r.spec().reliefFace());}
        return text.toString();
    }
    /** Each blanketed vessel: its set pressure and its blanket gas port. */
    private static String blanketed(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(r.spec().blanket()>0){if(!text.isEmpty())text.append(";");
            var port=r.device().ports().stream().filter(p->p.role()==PhysicalFluidTopology.ConnectionRole.BLANKET).findFirst().orElse(null);
            text.append(r.device().id()).append("=").append(r.spec().blanket()).append("/").append(port==null?"none":port.cell().x()+","+port.cell().y()+","+port.cell().z()+" "+port.face()+" "+port.port());}
        return text.toString();
    }
    private static String ejectors(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values())if(r.device().control() instanceof FlowControl.Ejector e){if(!text.isEmpty())text.append(";");text.append(r.device().id()).append("=").append(e.design().suction());}
        return text.toString();
    }
    private void stills(EventPathWorld world) {
        long water=world.ledger.reserve(1),pot=world.ledger.nextIdentity();int m=model.componentCount();
        var design=new BatchStill.Design(.5,BatchStill.Heater.SOLID,true,4);
        var at=new PhysicalFluidTopology.Position(EventPathWorld.DIM,90,64,0);double height=1.1*design.diameter();
        var device=PhysicalFluidTopology.Device.builder(pot,at,Kind.RESERVOIR,Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive()).heat(new HeatUnit(HeatSides.Unit.STILL,HeatSides.Side.POT,design.heatedArea(),0)).build();
        var spec=new FluidDeviceSpec(design.volume(),298.15,101325,FluidDeviceSpec.nitrogen(CATALOG).composition(),SlurryFeed.NONE,height,true,VesselGeometry.prism(design.volume(),height),null);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(pot,new WorldTopologyLedger.Registration(device,spec,0))),pot+1,null);
        world.runTo(870);
        long distillate=world.ledger.reserve(1),vent=world.ledger.reserve(1);
        var held=new double[m];held[0]=1.25;held[m-1]=.5;var vented=new double[m];vented[1]=.125;
        world.ledger.still(new StillUnit(pot,water,distillate,vent,0,design.volume(),design.heater(),true,4,
                new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(held,-4.5e4),new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(vented,1.5e3),
                1.75e6,.65,Double.POSITIVE_INFINITY,3.2e7,2.9e7,
                // D7 (batch 2026-12-09-boiler-revision): three fuel slots, two ash slots and the pit's ash under one item.
                new ItemSlots(List.of("{id:\"minecraft:coal\",count:17}","{id:\"minecraft:charcoal\",count:9}","{id:\"minecraft:coal\",count:3}"),
                        List.of("{id:\"icheme:ash\",count:64}","{id:\"icheme:ash\",count:7}"),37.5),
                // Facts schema 37 (WP7b): the head account's tags by id, salt on its water and a tag id this catalog does not have; the vent's none stated.
                stationTags(m),null));
        long diverter=world.ledger.nextIdentity();
        var valve=PhysicalFluidTopology.Device.builder(diverter,new PhysicalFluidTopology.Position(EventPathWorld.DIM,94,64,0),Kind.DIVERTER_VALVE,Direction.WEST,
                new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),new FlowControl.Passive())
                .joints(PhysicalFluidTopology.diverterJoints(Direction.WEST,2)).build();
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(diverter,new WorldTopologyLedger.Registration(valve,FluidDeviceSpec.nitrogen(CATALOG),0))),diverter+1,null);
    }
    /**
     * Facts schema 12 (batch 2026-11-03-rotating-machinery W10b): the pumps' health, the first pump worn to 0.73, the
     * second (where the corpus has one) failed at 0; every other pump is new and carries no entry.
     */
    private void health(EventPathWorld world) {
        var pumps=world.ledger.active().values().stream().filter(MachineHealth::pump).map(r->r.device().id()).sorted().toList();
        var health=new HashMap<Long,Double>();
        health.put(pumps.get(0),.73);
        if(pumps.size()>1)health.put(pumps.get(1),0.);
        world.ledger.health(health);
    }
    /**
     * Facts schema 11 (batch 2026-11-03-rotating-machinery W5): an air cooler side with its four fans, and the electric
     * stores: the 30 kW motor's metered and part full, the 1 MW motor's metered and empty, the tower's unmetered (a store
     * from a save before W5, owner decision A73) with what it took before it was metered (none).
     */
    private void stores(EventPathWorld world) {
        long cooler=world.ledger.nextIdentity();var spec=FluidDeviceSpec.nitrogen(CATALOG);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(cooler,new WorldTopologyLedger.Registration(heatSide(cooler,70,0,HeatSides.airCoolerPassage(3,6,com.wormzjl.icheme.science.equipment.ProcessUnit.Bank.ONE),
                new HeatUnit(HeatSides.Unit.AIR_COOLER,HeatSides.Side.PROCESS,120,0).withFans(4)),spec,0))),cooler+1,null);
        world.runTo(830);
        var stores=new HashMap<Long,com.wormzjl.icheme.science.machine.ElectricStore.Facts>();
        var motors=world.ledger.shafts().values().stream().filter(u->u.kind()==com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR).sorted(Comparator.comparingLong(ShaftUnit::id)).toList();
        stores.put(motors.get(0).id(),new com.wormzjl.icheme.science.machine.ElectricStore.Facts(4.5e5,true));
        stores.put(motors.get(1).id(),com.wormzjl.icheme.science.machine.ElectricStore.Facts.EMPTY);
        stores.put(cooler,new com.wormzjl.icheme.science.machine.ElectricStore.Facts(1234.5,true));
        for(var r:world.ledger.active().values())if(r.spec().tower()!=null)stores.put(r.device().id(),com.wormzjl.icheme.science.machine.ElectricStore.Facts.UNMETERED);
        world.ledger.stores(stores);
    }
    /**
     * Facts schema 10 (batch 2026-11-03-rotating-machinery W3): a pump casing on its curve driven by a 30 kW motor over
     * three shafts, the motor tripped on overload; a 1 MW motor, a gearbox set to 4.27 and a centrifugal compressor casing;
     * a steam turbine with its governor valve ({@code SHAFT_SPEED}) on a shaft; a creative motor on its own shaft. Every
     * new field is away from its default somewhere: a set flow and a set pressure, settings, a ratio, a trip.
     */
    private void shafts(EventPathWorld world) {
        var spec=FluidDeviceSpec.nitrogen(CATALOG);var water=FluidDeviceSpec.water(CATALOG);
        long pump=world.ledger.nextIdentity(),compressor=pump+1,turbine=pump+2;
        var pumpLaw=new com.wormzjl.icheme.science.machine.CentrifugalPump(100/3600.,80,.7,2950);
        var compressorLaw=new com.wormzjl.icheme.science.machine.CentrifugalCompressor(2.0,150000,.78);
        world.registry.submit(List.of(
                new WorldTopologyLedger.Edit(pump,new WorldTopologyLedger.Registration(machine(pump,60,0,Kind.PUMP,new FlowControl.Machine(pumpLaw,0,true,.02,0)),water,0)),
                new WorldTopologyLedger.Edit(compressor,new WorldTopologyLedger.Registration(machine(compressor,60,4,Kind.COMPRESSOR,new FlowControl.Machine(compressorLaw,0,true,0,4e5)),spec,0)),
                new WorldTopologyLedger.Edit(turbine,new WorldTopologyLedger.Registration(machine(turbine,60,8,Kind.TURBINE,new FlowControl.Turbine(com.wormzjl.icheme.science.machine.SteamTurbine.rated(55e3))),water,0))),turbine+1,null);
        world.runTo(805);
        long governor=world.place(58,64,8,Kind.VALVE,Direction.EAST);world.runTo(810);
        var r=world.registry.registrations().get(governor);
        var valve=new FlowControl.ControlValve(FlowControl.ValveSource.SHAFT_SPEED,200000,.1056,.01,new UUID(3,4),2);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(governor,new WorldTopologyLedger.Registration(r.device().withControl(valve),r.spec(),r.revision()+1))),world.ledger.nextIdentity(),null);
        var none=ShaftUnit.Settings.DEFAULT;var trip=com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE;var fixed=com.wormzjl.icheme.science.equipment.MachineDuty.Drive.FIXED;
        // Train 1: motor (61,64,0) east into shafts at 62..64, into the pump casing's end at 65; tripped on overload.
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR,at(61,0),0,List.of(end(61,0,1,true)),0,30e3,2950,2,fixed,
                new ShaftUnit.Settings(true,com.wormzjl.icheme.science.machine.ShaftTrain.Mode.REGULATE_FLOW,.9,0,0),com.wormzjl.icheme.science.machine.ShaftTrain.Trip.OVERLOAD,null));
        for(int x=62;x<=64;x++)world.ledger.shaft(ShaftUnit.shaft(world.ledger.reserve(1),at(x,1),0));
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING,at(65,1),0,List.of(end(65,1,-1,false)),pump,0,2950,0,fixed,none,trip,null));
        // Train 2: a 1 MW motor, a gearbox at 4.27, a centrifugal compressor casing.
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR,at(61,4),0,List.of(end(61,4,1,true)),0,1e6,2950,2,
                com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE,none,trip,null));
        world.ledger.shaft(ShaftUnit.shaft(world.ledger.reserve(1),at(62,4),0));
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GEARBOX,at(63,4),0,List.of(end(63,4,-1,false),end(63,4,1,true)),0,1e6,0,0,fixed,
                new ShaftUnit.Settings(true,com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED,0,0,4.27),trip,null));
        world.ledger.shaft(ShaftUnit.shaft(world.ledger.reserve(1),at(64,4),0));
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CASING,at(65,4),0,List.of(end(65,4,-1,false)),compressor,0,12597,0,fixed,none,trip,null));
        // Train 3: the steam turbine on a shaft; train 4: a creative motor at 1500 rpm and 50 kW on its shaft.
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE,at(61,8),0,List.of(end(61,8,1,true)),turbine,55e3,6000,0,fixed,none,trip,null));
        world.ledger.shaft(ShaftUnit.shaft(world.ledger.reserve(1),at(62,8),0));
        world.ledger.shaft(new ShaftUnit(world.ledger.reserve(1),com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR,at(61,12),0,List.of(end(61,12,1,true)),0,0,
                com.wormzjl.icheme.science.machine.ShaftTrain.CREATIVE_SPEED,0,com.wormzjl.icheme.science.equipment.MachineDuty.Drive.VARIABLE,new ShaftUnit.Settings(true,com.wormzjl.icheme.science.machine.ShaftTrain.Mode.SPEED,1500,5e4,0),trip,null));
        world.ledger.shaft(ShaftUnit.shaft(world.ledger.reserve(1),at(62,12),0));
    }
    private static PhysicalFluidTopology.Position at(int x,int z){return new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,66,z);}
    private static ShaftUnit.End end(int x,int z,int dx,boolean output){return new ShaftUnit.End(at(x,z),dx,0,0,output);}
    /** A shaft-driven machine (W3) at row {@code z}: its suction port at {@code x}, its discharge two cells east. */
    private static PhysicalFluidTopology.Device machine(long id,int x,int z,Kind kind,FlowControl control) {
        var inlet=new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,64,z);var outlet=new PhysicalFluidTopology.Position(EventPathWorld.DIM,x+2,64,z);
        var ports=List.of(new PhysicalFluidTopology.Port(inlet,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.SUCTION),
                new PhysicalFluidTopology.Port(outlet,Direction.EAST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.DISCHARGE));
        return PhysicalFluidTopology.Device.builder(id,inlet,kind,Direction.NORTH,new PipeResistance.Geometry(1,.05,PipeResistance.DEFAULT_ROUGHNESS_METRES,0),control).ports(ports).build();
    }
    private static PhysicalFluidTopology.Device heatSide(long id,int x,int z,PipeResistance.Geometry passage,HeatUnit heat) {
        var inlet=new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,64,z);var outlet=new PhysicalFluidTopology.Position(EventPathWorld.DIM,x+2,64,z);
        var ports=List.of(new PhysicalFluidTopology.Port(inlet,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.INLET),
                new PhysicalFluidTopology.Port(outlet,Direction.EAST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.OUTLET));
        return PhysicalFluidTopology.Device.builder(id,inlet,Kind.HEAT_SIDE,Direction.NORTH,passage,new FlowControl.Passive()).ports(ports).heat(heat).build();
    }
    private FluidCheckpointCodec.Image image(EventPathWorld world) {
        var checkpoint=new FluidCheckpointCodec.Checkpoint(world.entries());
        var store=FluidCheckpointStore.memory();store.commit(store.prepare(checkpoint,Optional.of(world.ledger.snapshot()),world.ledger.onlineTick(),key->key.on(model)));
        return store.image();
    }
    private static FluidCheckpointCodec.Image edited(FluidCheckpointCodec.Image image,java.util.function.Consumer<CompoundTag> edit) {
        var core=image.core().copy();edit.accept(core);CheckpointImages.reseal(core);return new FluidCheckpointCodec.Image(core,image.packs());
    }
    private static FluidCheckpointStore.Loaded load(FluidCheckpointCodec.Image image,java.util.function.Function<FluidCheckpointCodec.PackageKey,FluidThermodynamics> models,MaterialCatalog catalog) {
        return FluidCheckpointStore.memory(image).load(image.core(),models,catalog);
    }
    /** Every vessel's inventory on the world list (each island's by compound id, V3) and every filter's cake, by device identity. */
    private Map<Long,Object> contents(FluidCheckpointCodec.Checkpoint checkpoint) {
        var out=new TreeMap<Long,Object>();
        for(var entry:checkpoint.islands()) {
            var graph=entry.snapshot().graph();var own=entry.key().on(model);
            for(var n:graph.reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR)assertNull(out.put(n.id(),IslandSets.paddedNode(n,own,model).inventory()),"vessel "+n.id()+" in two islands");
            for(var p:graph.pipes())if(p.filter()!=null)assertNull(out.put(p.id()-Long.MIN_VALUE,p.filter()),"filter "+p.id()+" in two islands");
        }
        return out;
    }
    /**
     * Prints, per vessel of a corpus image, what its load restated: the saved temperature, the amounts by compound, the
     * saved and the restated energy (a material data change books the difference, AGENTS.md). Returns the restated energy.
     */
    private double printRestated(String name,FluidCheckpointCodec.Image image,FluidCheckpointStore.Loaded loaded) {
        var core=FluidCheckpointCodec.readCore(image.core());var saved=new TreeMap<Long,FluidFacts.Vessel>();var axes=new HashMap<Long,List<String>>();
        for(var row:core.islands()){var pack=image.packs().get(row.unit().pack());var facts=FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id());
            for(var v:facts.vessels()){saved.put(v.id(),v);axes.put(v.id(),facts.components());}}
        for(var e:loaded.checkpoint().islands())for(var n:e.snapshot().graph().reservoirs()) {
            var v=saved.get(n.id());if(v==null||n.kind()!=PassiveNetwork.NodeKind.RESERVOIR)continue;
            var amounts=new StringBuilder();var axis=axes.get(n.id());
            for(int c=0;c<axis.size();c++)if(v.moles()[c]!=0)amounts.append(' ').append(axis.get(c)).append('=').append(v.moles()[c]);
            System.out.println("corpus "+name+" vessel "+n.id()+": T "+v.temperature()+" K, P "+v.pressure()+" Pa, water liquid "+v.waterLiquid()
                    +" vapour "+v.waterVapor()+" mol,"+amounts+"; U "+v.energy()+" -> "+n.inventory().internalEnergy()+" J");
        }
        double booked=loaded.world().orElseThrow().restated().energy();
        System.out.println("corpus "+name+": the load books "+booked+" J");
        return booked;
    }
    /** Amounts on the axis {@code components} on the world list, by compound id. */
    private double[] onWorld(double[] amounts,List<String> components) {
        var world=model.components();var out=new double[world.size()];
        for(int c=0;c<amounts.length;c++){int to=world.indexOf(components.get(c));if(to>=0)out[to]=amounts[c];else assertEquals(0,amounts[c],components.get(c)+" is off the world list");}
        return out;
    }
    /** Every vessel's moles summed on the world list: each island's amounts mapped by compound id (V3). */
    private double[] moles(FluidCheckpointCodec.Checkpoint checkpoint,int components) {
        var total=new double[components];
        for(var entry:checkpoint.islands())for(var n:entry.snapshot().graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR){var m=IslandSets.amounts(n.inventory().moles(),entry.key().on(model),model);for(int c=0;c<components;c++)total[c]+=m[c];}
        return total;
    }

    @Test void anotherStateFormatRebuildsTheWorldFromItsFactsWithEveryVesselExactlyAsSaved() {
        var world=world();var image=image(world);var saved=world.ledger.snapshot();
        var exact=load(image,key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.EXACT,exact.route(),"this build's own checkpoint loads exactly");
        var rebuilt=load(edited(image,core->core.putInt("StateFormat",FluidCheckpointCodec.VERSION+1)),key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS,rebuilt.route());assertTrue(rebuilt.reason().contains("state format "+(FluidCheckpointCodec.VERSION+1)),rebuilt.reason());
        assertEquals(contents(exact.checkpoint()),contents(rebuilt.checkpoint()),"every vessel's inventory and every filter's cake, bit for bit");
        var ledger=rebuilt.world().orElseThrow();
        assertEquals(saved.active(),ledger.active(),"the registry: devices, settings, specs and revisions");
        assertTrue(ledger.events().isEmpty(),"pending events are state: dropped (owner decision D5)");
        assertArrayEquals(saved.constructed().moles(),ledger.constructed().moles());assertEquals(saved.constructed().totalEnergy(),ledger.constructed().totalEnergy());
        assertArrayEquals(saved.destroyed().moles(),ledger.destroyed().moles());assertEquals(saved.basis(),ledger.basis());
        assertEquals(WorldTopologyLedger.Restated.NONE,ledger.restated(),"nothing restated: the basis did not change");
        long epoch=FluidCheckpointCodec.epoch(image.core());assertEquals(epoch,ledger.onlineTick());
        assertEquals(saved.nextIdentity()+rebuilt.checkpoint().islands().size(),ledger.nextIdentity(),"rebuilt islands take new identities from the ledger's counter");
        for(var entry:rebuilt.checkpoint().islands()) {
            var s=entry.snapshot();
            assertTrue(s.status().startsWith("WAITING: rebuilt from saved facts (state format"),s.status());
            assertEquals(new IslandClock.Snapshot(epoch,epoch,0,FluidFacts.REBUILT_CADENCE),s.clock(),"awake at the epoch, no debt");
            assertTrue(s.certificate().isEmpty()&&s.lastResult().isEmpty()&&s.fences().isEmpty());
        }
        // The rebuilt world runs as a loaded one does, its stock conserved, and saves to an exact checkpoint again.
        var reloaded=new EventPathWorld(1,ledger,rebuilt.checkpoint().islands());
        reloaded.runTo(epoch+300);reloaded.assertKeptUp("the rebuilt line");
        var before=moles(rebuilt.checkpoint(),model.componentCount());var after=moles(new FluidCheckpointCodec.Checkpoint(reloaded.entries()),model.componentCount());
        for(int c=0;c<before.length;c++)assertEquals(before[c],after[c],1e-9*Math.max(1,Math.abs(before[c])),"component "+c+" conserved by the rebuilt line");
        var again=image(reloaded);assertEquals(FluidCheckpointStore.Route.EXACT,load(again,key->key.on(model),CATALOG).route());
    }

    /**
     * Another time factor (batch 2026-11-11-minecraft-time-delta, W1): a world solved at factor 1 and opened at 4 rebuilds
     * its islands from their facts, nothing restated: every vessel's contents and filter's cake, the ledger and the online
     * tick as saved; its solved intervals and certificates are state and go. A save at 4 names its factor, so a load at 1
     * rebuilds the same way.
     */
    @Test void anotherTimeFactorRebuildsTheIslandsFromTheirFactsKeepingContentsLedgerAndOnlineTick() {
        var world=world();var image=image(world);var saved=world.ledger.snapshot();
        var fourfold=FluidThermodynamics.forNetwork(CATALOG,PACKAGE,FluidThermodynamics.DEFAULT_MAXIMUM_VELOCITY,model.traceTruncation().cutoffMoleFraction(),model.solidSettings,com.wormzjl.icheme.science.fluid.SimulationTime.of(4));
        assertNotEquals(model.revision(),fourfold.revision(),"the factor is part of the model's revision");
        assertEquals(model.thermodynamicRevision(),fourfold.thermodynamicRevision(),"but not of the property reference the contents are read against");
        var exact=load(image,key->key.on(model),CATALOG);assertEquals(FluidCheckpointStore.Route.EXACT,exact.route());
        var opened=load(image,key->key.on(fourfold),CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS,opened.route());assertTrue(opened.reason().contains("time factor changed from 1 to 4"),opened.reason());
        assertEquals(contents(exact.checkpoint()),contents(opened.checkpoint()),"every vessel's inventory and every filter's cake, bit for bit");
        var ledger=opened.world().orElseThrow();
        assertEquals(saved.active(),ledger.active(),"the registry: devices, settings, specs and revisions");
        assertArrayEquals(saved.constructed().moles(),ledger.constructed().moles());assertEquals(saved.constructed().totalEnergy(),ledger.constructed().totalEnergy());
        assertArrayEquals(saved.destroyed().moles(),ledger.destroyed().moles());assertEquals(saved.basis(),ledger.basis());
        assertEquals(WorldTopologyLedger.Restated.NONE,ledger.restated(),"nothing restated: the property data did not change");
        long epoch=FluidCheckpointCodec.epoch(image.core());assertEquals(epoch,ledger.onlineTick(),"the online tick as saved");
        for(var entry:opened.checkpoint().islands()) {
            var s=entry.snapshot();assertTrue(s.status().startsWith("WAITING: rebuilt from saved facts (the time factor"),s.status());
            assertTrue(s.certificate().isEmpty()&&s.lastResult().isEmpty(),"solved intervals and certificates are state");
        }
        // A save under the factor names it; the other way round rebuilds too.
        var checkpoint=new FluidCheckpointCodec.Checkpoint(world.entries());
        var store=FluidCheckpointStore.memory();store.commit(store.prepare(checkpoint,Optional.of(world.ledger.snapshot()),world.ledger.onlineTick(),key->key.on(fourfold)));
        var four=store.image();
        assertEquals(4,four.core().getList("Packages",Tag.TAG_COMPOUND).getCompound(0).getInt("TimeScale"));
        assertFalse(image.core().getList("Packages",Tag.TAG_COMPOUND).getCompound(0).contains("TimeScale"),"factor 1 writes no field: its core record is as before");
        var back=load(four,key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS,back.route());assertTrue(back.reason().contains("time factor changed from 4 to 1"),back.reason());
        assertEquals(contents(exact.checkpoint()),contents(back.checkpoint()));
    }

    /**
     * A changed property basis (here the energy reference's revision) restates every vessel: its moles, volume and
     * temperature are kept, the current data gives its energy and pressure, and the ledger books the energy difference.
     */
    @Test void aChangedBasisRestatesEveryVesselKeepingItsAmountsAndTemperatureAndBooksTheEnergy() {
        var world=world();var image=image(world);var exact=load(image,key->key.on(model),CATALOG);
        var changed=edited(image,core->{var entry=((ListTag)core.get("Packages")).getCompound(0);entry.putString("EnergyRevision",entry.getString("EnergyRevision")+"-retired");});
        var restated=load(changed,key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS,restated.route());assertTrue(restated.reason().contains("property data of package "+PACKAGE+" changed"),restated.reason());
        var before=new TreeMap<Long,PassiveNetwork.Reservoir>();var after=new TreeMap<Long,PassiveNetwork.Reservoir>();
        var exactOwn=new HashMap<Long,List<String>>();var restatedOwn=new HashMap<Long,List<String>>();
        for(var e:exact.checkpoint().islands())for(var n:e.snapshot().graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR){before.put(n.id(),n);exactOwn.put(n.id(),e.key().on(model).components());}
        for(var e:restated.checkpoint().islands())for(var n:e.snapshot().graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR){after.put(n.id(),n);restatedOwn.put(n.id(),e.key().on(model).components());}
        assertEquals(before.keySet(),after.keySet());double energy=0;
        for(long id:before.keySet()) {
            var a=before.get(id);var b=after.get(id);
            assertArrayEquals(onWorld(a.inventory().moles(),exactOwn.get(id)),onWorld(b.inventory().moles(),restatedOwn.get(id)),"vessel "+id+": its moles are kept exactly");
            assertEquals(a.inventory().volume(),b.inventory().volume());assertEquals(a.inventory().solids(),b.inventory().solids());
            assertEquals(a.state().temperature(),b.state().temperature(),1e-9*a.state().temperature(),"vessel "+id+": its temperature is kept");
            assertEquals(a.state().pressure(),b.state().pressure(),1e-6*a.state().pressure(),"vessel "+id+": the same data gives the same pressure");
            energy+=b.inventory().internalEnergy()-a.inventory().internalEnergy();
        }
        var booked=restated.world().orElseThrow().restated();
        assertEquals(energy,booked.energy(),1e-9*Math.max(1,Math.abs(energy)),"the ledger books the energy difference");
        assertTrue(booked.removedMoles().isEmpty()&&booked.removedSolids().isEmpty(),"the data still has every component");
        assertEquals(WorldTopologyLedger.FluidBasis.capture(CATALOG),restated.world().orElseThrow().basis());
    }

    /**
     * A component the property data no longer has: its amounts leave the vessels and the ledger books them by id, the
     * islands' status line names them, and every other amount is kept on the current axis.
     */
    @Test void aComponentTheDataNoLongerHasIsBookedAsRemovedAndNamedOnTheStatusLine() {
        var image=image(world());var core=FluidCheckpointCodec.readCore(image.core());
        var t=core.topology();var topologyPack=image.packs().get(t.pack());
        var world=FluidCheckpointCodec.worldFacts(topologyPack,FluidCheckpointCodec.topologySections(topologyPack,(int)t.offset(),t.length(),core.topologyGeneration()));
        // The saved island's axis has one more component, "Retired", which every vessel holds 2.5 mol of.
        var placed=new ArrayList<FluidFacts.Placed>();var kept=new TreeMap<Long,double[]>();int vessels=0;
        for(var row:core.islands()) {
            var pack=image.packs().get(row.unit().pack());var facts=FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id());
            var components=new ArrayList<>(facts.components());components.add("Retired");
            var widened=facts.vessels().stream().map(v->{var moles=Arrays.copyOf(v.moles(),v.moles().length+1);moles[moles.length-1]=2.5;kept.put(v.id(),onWorld(v.moles(),facts.components()));
                return new FluidFacts.Vessel(v.id(),v.volume(),v.levelHeight(),v.open(),moles,v.energy(),v.solids(),v.temperature(),v.pressure(),v.liquid(),v.vapor(),v.waterLiquid(),v.waterVapor(),v.hydrocarbonPressure(),v.rigid(),
                        Arrays.copyOf(v.oil(),moles.length),Arrays.copyOf(v.aqueous(),moles.length),null);}).toList();
            vessels+=widened.size();
            placed.add(new FluidFacts.Placed(new FluidFacts.Island(facts.dimension(),facts.packageId(),components,widened,facts.filters(),null),row.committed()));
        }
        var rebuilt=FluidFacts.rebuild(world,placed,core.epoch(),key->key.on(model),CATALOG,true,"test");
        assertEquals(Map.of("Retired",2.5*vessels),rebuilt.world().restated().removedMoles(),"the ledger books the removed component by id");
        for(var entry:rebuilt.checkpoint().islands()) {
            assertTrue(entry.snapshot().status().contains("removed by the property data: Retired "+(2.5*vessels)+" mol"),entry.snapshot().status());
            var own=entry.key().on(model).components();
            for(var n:entry.snapshot().graph().reservoirs())if(kept.containsKey(n.id()))assertArrayEquals(kept.get(n.id()),onWorld(n.inventory().moles(),own),"vessel "+n.id()+": every other amount is kept");
        }
    }

    /** A component the data no longer has leaves a column's account too: the ledger and the status line book it (merge review, finding 5). */
    @Test void aComponentRemovedFromAColumnAccountIsBooked() {
        var image=image(corpusWorld());var core=FluidCheckpointCodec.readCore(image.core());
        var t=core.topology();var topologyPack=image.packs().get(t.pack());
        var world=FluidCheckpointCodec.worldFacts(topologyPack,FluidCheckpointCodec.topologySections(topologyPack,(int)t.offset(),t.length(),core.topologyGeneration()));
        var ids=new ArrayList<>(world.basis().components());int retired=ids.size()-1;ids.add(retired,"Retired");
        java.util.function.BiFunction<double[],Double,double[]> widen=(n,held)->{var w=new double[n.length+1];System.arraycopy(n,0,w,0,retired);w[retired]=held;w[n.length]=n[retired];return w;};
        var registrations=new ArrayList<WorldTopologyLedger.Registration>();
        for(var r:world.registrations()){var s=r.spec();registrations.add(new WorldTopologyLedger.Registration(r.device(),new FluidDeviceSpec(s.volume(),s.temperature(),s.pressure(),widen.apply(s.composition(),0.),s.solids(),s.levelHeight(),s.open(),s.geometry(),s.tower()).withPurifier(s.purifier()),r.revision()));}
        java.util.function.Function<WorldTopologyLedger.MaterialTotal,WorldTopologyLedger.MaterialTotal> total=m->new WorldTopologyLedger.MaterialTotal(widen.apply(m.moles(),0.),m.totalEnergy(),m.solidMasses());
        var placed=new ArrayList<FluidFacts.Placed>();
        for(var row:core.islands()){var pack=image.packs().get(row.unit().pack());placed.add(new FluidFacts.Placed(FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id()),row.committed()));}
        // The same world with and without the retired component in its account: what the ledger books for it is the difference.
        // So for the adsorber set's beds: the component in their holdup (batch 2026-12-25-pressure-swing-adsorption, W1).
        java.util.function.BiFunction<Double,Double,FluidFacts.Rebuilt> restated=(retiring,adsorbed)->{
        var columns=new ArrayList<ColumnUnit>();
        for(var u:world.columns()) {
            columns.add(new ColumnUnit(u.id(),u.master(),u.running(),u.setpoints(),u.stations().stream().map(s->s.withAccount(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(widen.apply(s.account().moles(),retiring),s.account().energy()))
                    .withTags(s.tags()==null?null:new AccountTags(new TreeMap<>(s.tags().byId().entrySet().stream().collect(java.util.stream.Collectors.toMap(Map.Entry::getKey,e->widen.apply(e.getValue(),0.))))))).toList(),
                    new ColumnUnit.Totals(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(widen.apply(u.totals().taken().moles(),0.),u.totals().taken().energy()),
                            new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(widen.apply(u.totals().produced().moles(),0.),u.totals().produced().energy()),u.totals().reboiler(),u.totals().condenser(),u.totals().pumparounds()),u.condensers()));
        }
        var wide=FluidFacts.World.builder().nextIdentity(world.nextIdentity()).basis(new WorldTopologyLedger.FluidBasis(world.basis().packageId(),ids,world.basis().revision())).registrations(registrations).constructed(total.apply(world.constructed())).destroyed(total.apply(world.destroyed()))
                .recoveries(world.recoveries()).restated(world.restated()).columns(columns).shafts(world.shafts()).stores(world.stores()).health(world.health()).builds(world.builds()).purifiers(world.purifiers().stream().map(u->new PurifierUnit(u.id(),u.accounts().stream().map(h->new DesalterUnit.Held(new com.wormzjl.icheme.science.plant.column.ColumnCycle.Account(widen.apply(h.account().moles(),0.),h.account().energy()),h.solids(),null)).toList(),
                        u.charge(),new PurifierUnit.Holdup(widen.apply(u.holdup().moles(),adsorbed),u.holdup().energy()),null)).toList()).build();
        return FluidFacts.rebuild(wide,placed,core.epoch(),key->key.on(model),CATALOG,true,"test");
        };
        var rebuilt=restated.apply(1.5,0.);
        assertEquals(Map.of("Retired",1.5),rebuilt.world().restated().removedMoles(),"the ledger books the removed component by id");
        for(var entry:rebuilt.checkpoint().islands())assertTrue(entry.snapshot().status().contains("Retired 1.5 mol"),entry.snapshot().status());
        // An account has no temperature, so the component leaves with its molar share of the energy (owner 2026-11-02, finding 5, option A).
        var before=world.columns().iterator().next().stations().getFirst().account();double share=1.5/(before.total()+1.5),leaves=share*before.energy();
        for(var u:rebuilt.world().columns().values())assertEquals(before.energy()-leaves,u.stations().getFirst().account().energy(),1e-9*Math.abs(before.energy()),"the rest keeps its specific energy");
        assertEquals(-leaves,rebuilt.world().restated().energy()-restated.apply(0.,0.).world().restated().energy(),1e-6,"the ledger books what left");
        var set=world.purifiers().getFirst();var beds=restated.apply(0.,500.);var after=beds.world().purifiers().get(set.id());
        assertEquals(new PurifierUnit.Charge("activated_carbon",1200),after.charge(),"the charge is on no list");
        assertArrayEquals(set.holdup().moles(),after.holdup().moles(),"the holdup's other components stand");
        double all=Arrays.stream(set.holdup().moles()).sum(),adsorbedLeaves=500/(all+500)*set.holdup().energy();
        assertEquals(set.holdup().energy()-adsorbedLeaves,after.holdup().energy(),1e-9*Math.abs(set.holdup().energy()),"the holdup keeps its specific energy");
        assertEquals(Map.of("Retired",500.),beds.world().restated().removedMoles(),"the ledger books what left the beds");
        assertEquals(-adsorbedLeaves,beds.world().restated().energy()-restated.apply(0.,0.).world().restated().energy(),1e-6,"and its energy");
    }
    /** Queued events do not survive the facts path: a unit's queued Start, Stop or removal settles on what stands (merge review, finding 15). */
    @Test void aColumnsQueuedEventsSettleOnWhatStands() {
        var stoppedHolding=corpusWorld();var unit=stoppedHolding.ledger.columns().values().iterator().next();
        stoppedHolding.ledger.column(unit.withStations(false,unit.stations().stream().map(s->s.withDevice(0)).toList()));
        var settled=load(edited(image(stoppedHolding),core->core.putInt("StateFormat",FluidCheckpointCodec.VERSION+1)),key->key.on(model),CATALOG).world().orElseThrow();
        assertEquals(0,suspended(settled),"a stopped unit holds nothing");
        assertTrue(unit.stations().stream().noneMatch(s->settled.active().containsKey(s.device())),"its ports left");
        assertFalse(settled.columns().get(unit.id()).running());

        var unplaced=corpusWorld();var u=unplaced.ledger.columns().values().iterator().next();
        unplaced.ledger.column(u.withStations(true,u.stations().stream().map(s->s.withDevice(s.device()+1000)).toList()));
        var started=load(edited(image(unplaced),core->core.putInt("StateFormat",FluidCheckpointCodec.VERSION+1)),key->key.on(model),CATALOG).world().orElseThrow();
        assertEquals(0,suspended(started),"a Start whose ports never stood holds nothing");
        assertFalse(started.columns().get(u.id()).running());

        var leaving=corpusWorld();var v=leaving.ledger.columns().values().iterator().next();double[] destroyed=leaving.ledger.snapshot().destroyed().moles();
        leaving.ledger.column(v.leave());
        var left=load(edited(image(leaving),core->core.putInt("StateFormat",FluidCheckpointCodec.VERSION+1)),key->key.on(model),CATALOG).world().orElseThrow();
        assertFalse(left.columns().containsKey(v.id()),"a dismantled column leaves");
        assertEquals(0,suspended(left));
        assertEquals(Arrays.stream(destroyed).sum()+v.stations().getFirst().account().total(),Arrays.stream(left.destroyed().moles()).sum(),1e-9,"its accounts are destroyed");
        assertEquals(1.5,left.destroyed().solidMasses().values().stream().mapToDouble(Double::doubleValue).sum(),0,"and its solids (merge review, finding 10)");

        var running=corpusWorld();var w=running.ledger.columns().values().iterator().next();
        assertTrue(load(edited(image(running),core->core.putInt("StateFormat",FluidCheckpointCodec.VERSION+1)),key->key.on(model),CATALOG).world().orElseThrow().columns().get(w.id()).running(),"a unit whose devices stand keeps running");
    }
    // ---------------- the world basis by compound ids (batch 2026-11-04-refinery-compounds, W4) ----------------

    private static final String NETWORK_RECORD="data/icheme/materials/packages/refinery.json";
    /**
     * The bundled catalog with its network package's record written out (no {@code extends}) as {@code compounds} of its
     * own list, under id {@code id}; the network configuration follows it (no column preset names the network package
     * since W6). A shorter list holds no crude assay, so the network then offers only its pure presets. Each of the
     * package's compounds keeps its dataset in the package (CO2 names its crude_pr78 dataset, not its default, since O11);
     * a compound new to the list takes its default.
     */
    /** {@code list} as a package's compound entries: each of {@code pkg}'s compounds with its dataset there, any other by id. */
    static com.google.gson.JsonArray entries(com.wormzjl.icheme.science.material.MaterialCatalog.Package pkg,List<String> list) {
        var entries=new com.google.gson.JsonArray();
        for(String compound:list) {
            int i=pkg.components().indexOf(compound);
            if(i<0){entries.add(compound);continue;}
            var entry=new com.google.gson.JsonObject();entry.addProperty("id",compound);entry.addProperty("properties",pkg.properties().get(i).id());entries.add(entry);
        }
        return entries;
    }
    private static MaterialCatalog network(String id,java.util.function.UnaryOperator<List<String>> compounds) {
        var resources=new HashMap<>(MaterialCatalog.bundled().resources());var whole=CATALOG.requirePackage(PACKAGE).components();
        var record=com.google.gson.JsonParser.parseString(resources.get(NETWORK_RECORD)).getAsJsonObject();record.remove("extends");
        var list=compounds.apply(new ArrayList<>(whole));
        record.add("components",entries(CATALOG.requirePackage(PACKAGE),list));
        record.addProperty("id",id);resources.put(NETWORK_RECORD,record.toString());
        String network="data/icheme/materials/networks/default.json";
        if(!list.containsAll(whole)) {
            var config=com.google.gson.JsonParser.parseString(resources.get(network)).getAsJsonObject();
            config.add("fluid_presets",new com.google.gson.Gson().toJsonTree(List.of("water","nitrogen")));resources.put(network,config.toString());
        }
        for(var path:List.of(network)) {
            var named=com.google.gson.JsonParser.parseString(resources.get(path)).getAsJsonObject();assertEquals(PACKAGE,named.get("package").getAsString(),path);
            named.addProperty("package",id);resources.put(path,named.toString());
        }
        var catalog=MaterialCatalog.parse(resources);assertEquals(id,FluidMaterialCatalog.networkPackage(catalog));return catalog;
    }
    /** The network package under another id, its compounds and records unchanged; the old id names no package. */
    static MaterialCatalog renamed() {
        var catalog=network("icheme:network_renamed",ids->ids);
        assertThrows(IllegalArgumentException.class,()->catalog.requirePackage(PACKAGE));
        assertEquals(CATALOG.fluidRevision(PACKAGE),catalog.fluidRevision("icheme:network_renamed"),"the same physics under another id");
        return catalog;
    }
    /** The network package without {@code compound}. */
    static MaterialCatalog lacking(String compound){return network(PACKAGE,ids->{assertTrue(ids.remove(compound),compound);return ids;});}
    private static FluidThermodynamics networkModel(MaterialCatalog catalog){return FluidThermodynamics.forNetwork(catalog,FluidMaterialCatalog.networkPackage(catalog));}

    /**
     * A world with no islands whose state format and basis change together: the load names the state format, and its facts
     * restate onto the current basis all the same, the ledger's totals mapped by compound id onto the current network
     * package, whether that package was renamed or lost a compound (VARYING_COMPONENTS_REVIEW, W4; the inferred failure at
     * {@code FluidFacts.rebuild}, which took the saved basis whenever the package table had no island to flag a change).
     */
    @Test void aWorldWithNoIslandsRestatesOntoTheCurrentBasisWhenItsStateFormatChangesToo() {
        var basis=WorldTopologyLedger.FluidBasis.capture(CATALOG);var ids=basis.components();
        double[] built=new double[ids.size()],gone=new double[ids.size()];
        built[ids.indexOf("Nitrogen")]=5;built[ids.indexOf("Propane")]=2;built[ids.indexOf("Water")]=1;gone[ids.indexOf("Propane")]=.5;
        var saved=new WorldTopologyLedger.Snapshot(1200,7,Map.of(),List.of(),new WorldTopologyLedger.MaterialTotal(built,-4e5),new WorldTopologyLedger.MaterialTotal(gone,-1e5),basis);
        var store=FluidCheckpointStore.memory();store.commit(store.prepare(new FluidCheckpointCodec.Checkpoint(List.of()),Optional.of(saved),saved.onlineTick(),key->key.on(model)));
        var image=edited(store.image(),core->core.putInt("StateFormat",FluidCheckpointCodec.VERSION+1));
        for(var catalog:List.of(lacking("Propane"),renamed())) {
            var current=networkModel(catalog);
            var loaded=load(image,key->key.on(current),catalog);
            assertEquals(FluidCheckpointStore.Route.FACTS,loaded.route());assertTrue(loaded.reason().contains("state format "+(FluidCheckpointCodec.VERSION+1)),loaded.reason());
            assertTrue(loaded.checkpoint().islands().isEmpty());
            var ledger=loaded.world().orElseThrow();ledger.basis().requireCurrent(catalog);
            assertEquals(WorldTopologyLedger.FluidBasis.capture(catalog),ledger.basis(),"the world names the current network package");
            var now=ledger.basis().components();
            for(int c=0;c<ids.size();c++) {
                int to=now.indexOf(ids.get(c));
                if(to>=0){assertEquals(built[c],ledger.constructed().moles()[to],ids.get(c)+" constructed");assertEquals(gone[c],ledger.destroyed().moles()[to],ids.get(c)+" destroyed");}
            }
            assertEquals(saved.constructed().totalEnergy(),ledger.constructed().totalEnergy());assertEquals(saved.nextIdentity(),ledger.nextIdentity());
        }
    }

    /**
     * The world basis is checked by compound ids and fluid identity, never by package id (a vessel of nitrogen, methane and
     * propane saved by this build). Under a catalog whose network package has another id, its compounds and
     * records unchanged, the image loads as it loads under the bundled one, by the same route to the same contents, and
     * names the current package; a save of this build's data keeps its state there. Under a catalog whose package lacks
     * propane, the world restates: the propane leaves, booked by id and named on the island's status line, and every
     * other amount is kept.
     */
    @Test void theWorldBasisIsCheckedByCompoundIdsNotByPackageId() throws IOException {
        var image=image(propaneWorld());var renamedCatalog=renamed();var renamedModel=networkModel(renamedCatalog);
        var bundled=load(image,key->key.on(model),CATALOG);var renamed=load(image,key->key.on(renamedModel),renamedCatalog);
        assertEquals(bundled.route(),renamed.route(),renamed.reason());
        assertEquals(contents(bundled.checkpoint()),contents(renamed.checkpoint()),"every vessel, bit for bit");
        assertEquals(WorldTopologyLedger.FluidBasis.capture(renamedCatalog),renamed.world().orElseThrow().basis(),"the world names the current network package");
        assertEquals(bundled.world().orElseThrow().restated(),renamed.world().orElseThrow().restated());
        // A save of this build's data keeps its state under the renamed package, and saves again under the new id.
        var fresh=image(propaneWorld());var store=FluidCheckpointStore.memory(fresh);var kept=store.load(fresh.core(),key->key.on(renamedModel),renamedCatalog);
        assertEquals(FluidCheckpointStore.Route.EXACT,kept.route(),kept.reason());
        assertEquals(contents(load(fresh,key->key.on(model),CATALOG).checkpoint()),contents(kept.checkpoint()));
        assertEquals("icheme:network_renamed",kept.world().orElseThrow().basis().packageId());
        // The world saves its islands as the authority does, on the current package: every unit is written again under the
        // new id (a unit is reused only for the package it names), and the save loads exactly.
        var islands=new FluidCheckpointCodec.Checkpoint(kept.checkpoint().islands().stream().map(e->new FluidCheckpointCodec.IslandEntry(e.dimension(),"icheme:network_renamed",e.compounds(),e.wet(),e.snapshot())).toList());
        store.commit(store.prepare(islands,kept.world(),FluidCheckpointCodec.epoch(fresh.core()),key->key.on(renamedModel)));var again=store.image();
        var resaved=FluidCheckpointCodec.readCore(again.core());
        assertEquals(List.of("icheme:network_renamed"),resaved.packages().stream().map(FluidCheckpointCodec.PackageRecord::packageId).toList());
        var t=resaved.topology();var topologyPack=again.packs().get(t.pack());
        assertEquals("icheme:network_renamed",FluidCheckpointCodec.worldFacts(topologyPack,FluidCheckpointCodec.topologySections(topologyPack,(int)t.offset(),t.length(),resaved.topologyGeneration())).basis().packageId());
        var reloaded=load(again,key->key.on(renamedModel),renamedCatalog);
        assertEquals(FluidCheckpointStore.Route.EXACT,reloaded.route(),reloaded.reason());assertEquals(contents(kept.checkpoint()),contents(reloaded.checkpoint()));

        // Without propane: it leaves the world, booked by id; every other amount is kept.
        var lackingCatalog=lacking("Propane");var lackingModel=networkModel(lackingCatalog);var core=FluidCheckpointCodec.readCore(image.core());
        var saved=new TreeMap<Long,FluidFacts.Vessel>();List<String> axis=null;double propane=0;
        for(var row:core.islands()){var pack=image.packs().get(row.unit().pack());var facts=FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id());
            axis=facts.components();for(var v:facts.vessels()){saved.put(v.id(),v);propane+=v.moles()[axis.indexOf("Propane")];}}
        assertTrue(propane>1,"the image's vessels hold propane: "+propane);
        var restated=load(image,key->key.on(lackingModel),lackingCatalog);
        assertEquals(FluidCheckpointStore.Route.FACTS,restated.route());
        var ledger=restated.world().orElseThrow();assertEquals(WorldTopologyLedger.FluidBasis.capture(lackingCatalog),ledger.basis());
        assertEquals(Map.of("Propane",propane),ledger.restated().removedMoles(),"the ledger books the removed propane by id");
        var now=lackingModel.components();int vessels=0;
        for(var entry:restated.checkpoint().islands()) {
            assertTrue(entry.snapshot().status().contains("removed by the property data: Propane "+propane+" mol"),entry.snapshot().status());
            for(var n:entry.snapshot().graph().reservoirs()) {
                var v=saved.get(n.id());if(v==null)continue;vessels++;var held=IslandSets.amounts(n.inventory().moles(),entry.key().on(lackingModel),lackingModel);
                for(int c=0;c<axis.size();c++){int to=now.indexOf(axis.get(c));if(to>=0)assertEquals(v.moles()[c],held[to],"vessel "+n.id()+": "+axis.get(c)+" kept");}
            }
        }
        assertEquals(saved.size(),vessels);
    }
    /** A 2 m3 vessel charged from a generator of 70 % nitrogen, 20 % methane and 10 % propane at 300 K and 5 bar, the generator then removed. */
    private EventPathWorld propaneWorld() {
        var world=new EventPathWorld();var ids=WorldTopologyLedger.FluidBasis.capture(CATALOG).components();var n=new double[ids.size()];
        n[ids.indexOf("Nitrogen")]=.7;n[ids.indexOf("Methane")]=.2;n[ids.indexOf("Propane")]=.1;
        long generator=world.place(0,64,0,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,300,5e5,n),.05);
        for(int x=1;x<=2;x++)world.place(x,64,0,Kind.PIPE,Direction.EAST,.05);
        world.place(3,64,0,Kind.RESERVOIR,Direction.EAST,new FluidDeviceSpec(2,298.15,101325,FluidDeviceSpec.nitrogen(CATALOG).composition()),.05);
        world.runTo(400);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(generator,null)),world.ledger.nextIdentity(),null);world.runTo(600);
        world.assertKeptUp("the propane line");
        return world;
    }

    /** A facts section is read by every later build: one this build cannot read refuses the world, its files kept. */
    /**
     * W3 (plan section 5.2): the heat an exchanger holds in transit is a fact of its sides. A save writes the coordinator's
     * value into the side with the lower identity and 0 into the other; a load reads the two back as their sum; the facts
     * round-trip it. A removed unit books it as destroyed energy.
     */
    @Test void anExchangersHeatInTransitIsAFactOfItsSides() {
        var world=corpusWorld();var saved=world.ledger.snapshot();
        // The tube that holds the transit: the corpus's second condenser shell (schema 8) holds none.
        long tube=saved.active().values().stream().filter(r->r.device().heat()!=null&&r.device().heat().side()==HeatSides.Side.TUBE&&r.device().heat().transitJoule()!=0).findFirst().orElseThrow().device().id();
        long shell=saved.active().get(tube).device().heat().partner(),pair=PhysicalFluidTopology.sideIdentity(Math.min(tube,shell));
        assertEquals(Map.of(pair,1234.5),saved.heatTransits(),"a load reads the transit the facts carry");
        var written=saved.withHeatTransits(Map.of(pair,-42.25));
        assertEquals(-42.25,written.active().get(Math.min(tube,shell)).device().heat().transitJoule(),"the lower side holds it");
        assertEquals(0,written.active().get(Math.max(tube,shell)).device().heat().transitJoule(),"the other side 0");
        assertSame(written,written.withHeatTransits(written.heatTransits()),"an unchanged transit writes nothing new");
        var decoded=FluidCheckpointCodec.decodeTopology(FluidCheckpointCodec.encodeTopology(written),written.onlineTick(),key->key.on(model));
        assertEquals(Map.of(pair,-42.25),decoded.heatTransits(),"the facts round-trip it");
        double before=world.ledger.snapshot().destroyed().totalEnergy();world.ledger.removedHeat(-42.25);
        assertEquals(before-42.25,world.ledger.snapshot().destroyed().totalEnergy(),1e-9,"a removed unit books it as destroyed energy");
    }
    @Test void aFactsSectionThisBuildCannotReadOrASaveBelowTheBaselineRefusesTheWorld() {
        var world=world();var image=image(world);long island=world.coordinator.snapshots().getFirst().id();
        var unit=CheckpointImages.unitBytes(image,island);
        // The facts schema follows the 30-byte header: a later schema was written by a newer build.
        var later=unit.clone();later[FluidCheckpointCodec.UNIT_HEADER]=(byte)(FluidFacts.SCHEMA+1);
        var refusal=assertThrows(FluidCheckpointCodec.Unreadable.class,()->load(CheckpointImages.withUnit(image,island,later),key->key.on(model),CATALOG)).getMessage();
        assertTrue(refusal.contains("facts schema "+(FluidFacts.SCHEMA+1))&&refusal.contains("newer build"),refusal);
        // A lower schema was written below the baseline: refused whole, the files kept, never read with defaults.
        var lower=unit.clone();lower[FluidCheckpointCodec.UNIT_HEADER]=(byte)(FluidFacts.SCHEMA-1);
        refusal=assertThrows(FluidCheckpointCodec.Unreadable.class,()->load(CheckpointImages.withUnit(image,island,lower),key->key.on(model),CATALOG)).getMessage();
        assertTrue(refusal.contains("facts schema "+(FluidFacts.SCHEMA-1))&&refusal.contains("refused whole"),refusal);
        var core=image.core().copy();core.putInt("FactsSchema",FluidFacts.SCHEMA-1);CheckpointImages.reseal(core);
        var below=new FluidCheckpointCodec.Image(core,image.packs());
        refusal=assertThrows(FluidCheckpointCodec.Unreadable.class,()->load(below,key->key.on(model),CATALOG)).getMessage();
        assertTrue(refusal.contains("refused whole"),refusal);
        // A device kind this build does not know (a renamed constant without its alias) refuses the world too.
        var topology=image.core().getCompound("Topology");var pack=image.packs().get(topology.getLong("Pack"));int offset=(int)topology.getLong("Offset");
        var bytes=CheckpointImages.renamed(Arrays.copyOfRange(pack,offset,offset+topology.getInt("Length")),"RESERVOIR","RESERVOIX");
        var packs=new HashMap<>(image.packs());var copy=pack.clone();System.arraycopy(bytes,0,copy,offset,bytes.length);packs.put(topology.getLong("Pack"),copy);
        var renamedCore=image.core().copy();renamedCore.getCompound("Topology").putByteArray("SHA256",FluidCheckpointCodec.sha256(bytes));CheckpointImages.reseal(renamedCore);
        refusal=assertThrows(FluidCheckpointCodec.Unreadable.class,()->load(new FluidCheckpointCodec.Image(renamedCore,packs),key->key.on(model),CATALOG)).getMessage();
        assertTrue(refusal.contains("unknown Kind RESERVOIX"),refusal);
    }
    /** Fields are append-only and a record holds every field of the baseline: one that ends before a field was written below
     * the baseline and refuses, but past its {@link FluidFacts.Record#optional} mark a missing field reads its default (a
     * field written only when it holds something, or appended after the baseline); a record with a field this build does not
     * read was written by a newer build. */
    @Test void aMissingFieldRefusesUnlessMarkedOptionalAndAnExtraFieldRefuses() {
        var shorter=FluidFacts.section(f->f.f64(1).name(Kind.PIPE));
        var refusal=assertThrows(IllegalArgumentException.class,()->FluidFacts.read(shorter,0,shorter.length,"a short record",r->List.of(r.f64(0),r.name(Kind.class,null),r.f64(7)))).getMessage();
        assertTrue(refusal.contains("below the baseline facts schema "+FluidFacts.SCHEMA),refusal);
        assertEquals(List.of(1.0,Kind.PIPE,7.0),FluidFacts.read(shorter,0,shorter.length,"an optional field",r->List.of(r.f64(0),r.name(Kind.class,null),r.optional().f64(7))));
        var newer=FluidFacts.section(f->f.f64(1).name(Kind.PIPE).text("appended"));
        assertTrue(assertThrows(IllegalArgumentException.class,()->FluidFacts.read(newer,0,newer.length,"a newer record",r->List.of(r.f64(0),r.name(Kind.class,null)))).getMessage().contains("newer build"));
    }

    // ---------------- the corpus: one image per facts schema ----------------

    private void crossflow(EventPathWorld world) {
        var type=com.wormzjl.icheme.science.equipment.ExchangerType.CROSSFLOW;
        long tube=world.ledger.nextIdentity(),shell=tube+1;var spec=FluidDeviceSpec.nitrogen(CATALOG);
        world.registry.submit(List.of(
                new WorldTopologyLedger.Edit(tube,new WorldTopologyLedger.Registration(heatSide(tube,80,0,type.tubePassage(1.5,6),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,1012.5,shell).withExchangerType(type).withTransit(73)),spec,0)),
                new WorldTopologyLedger.Edit(shell,new WorldTopologyLedger.Registration(heatSide(shell,80,4,type.shellPassage(1.5,6),new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,1012.5,tube).withExchangerType(type)),spec,0))),shell+1,null);
        world.runTo(world.ledger.onlineTick()+20);
    }

    private static final Path CORPUS=Path.of("src/test/resources/compat/fluid");
    /** The newest corpus image: this build's facts schema with every section and name appended to it so far (an adsorber set's settings, charge and holdup, an absorber's solvent flow and inlets, a starting charge, a column's gas space, a storage tank, a check valve's stock last). */
    private static final String NEWEST="schema-37-check-valve";
    /** A package label for hand-written facts rows. */
    private static final String CORPUS_PACKAGE="icheme:tjl20_methane_nitrogen";
    /**
     * The sequencer's limits (batch 2026-12-25-pressure-swing-adsorption, W1): each setting refuses a value outside them; a product set
     * alone always stands, with the one default tail pressure, and a tail pressure stands beside any product set.
     */
    @Test void aPurifiersSettingsRefuseValuesOutsideTheirLimits() {
        var time=FluidDeviceSpec.Purifier.StepMode.TIME;
        for(double set:new double[]{0,1,8e3,2e5,3e5,145.5e5}) {
            var p=new FluidDeviceSpec.Purifier(set);
            assertEquals(1.5e5,p.tailSet(),set+": "+p);
        }
        assertEquals(1e5,SEQUENCED.withProductSet(1e5).productSet());assertEquals(2.5e5,SEQUENCED.withProductSet(1e5).tailSet(),"a product set under the tail set stands");
        for(double[] bad:new double[][]{{4e3,150,1.4,1.2,-1},{Double.POSITIVE_INFINITY,150,1.4,1.2,-1},{1.5e5,9,1.4,1.2,-1},{1.5e5,3601,1.4,1.2,-1},{1.5e5,150,.1,1.2,-1},{1.5e5,150,21,1.2,-1},{1.5e5,150,1.4,-.1,-1},{1.5e5,150,1.4,3.1,-1},{1.5e5,150,1.4,1.2,-2},{1.5e5,150,1.4,1.2,5},{Double.NaN,150,1.4,1.2,-1}})
            assertThrows(IllegalArgumentException.class,()->new FluidDeviceSpec.Purifier(20e5,bad[0],time,bad[1],bad[2],bad[3],(int)bad[4],true),Arrays.toString(bad));
        assertThrows(IllegalArgumentException.class,()->new PurifierUnit.Charge("",100));assertThrows(IllegalArgumentException.class,()->new PurifierUnit.Charge("activated_carbon",-1));
    }
    /** A batch still's facts (schema 16) survive an exact load and a facts-only rebuild, every field as saved. */
    @Test void aBatchStillsFactsSurviveBothExactAndFactsOnlyLoads(){
        var world=corpusWorld();var saved=image(world);var expected=stills(world.ledger.snapshot());
        assertFalse(expected.isEmpty(),"the corpus world has a still");
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG)))
            assertEquals(expected,stills(restored.world().orElseThrow()),restored.route()+": the still as saved");
    }
    /** A solid boiler's item slots (D7: the first fuel slot empty, coal in the second, ash and a remainder) survive an exact load and a facts-only rebuild. */
    @Test void aBoilersItemSlotsSurviveBothExactAndFactsOnlyLoads(){
        var world=corpusWorld();var saved=image(world);var expected=boilers(world.ledger.snapshot());
        assertTrue(expected.contains("/fuel=/slots="),"the corpus boiler's first slot is empty and its other slots hold items: "+expected);
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG)))
            assertEquals(expected,boilers(restored.world().orElseThrow()),restored.route()+": the boiler as saved");
    }
    /**
     * A boiler's on/off switch (batch 2026-12-09-boiler-revision, the owner: "remove that limit %", "add a on/off switch"), in
     * the field that held the firing limit: a boiler switched off is saved 0 and reads off on both routes. A saved share above
     * 0 reads on: every corpus image's boiler was saved at a limit of 0.9 and reads on (their expected readings).
     */
    @Test void aBoilerSwitchedOffReadsOffOnBothLoads(){
        var world=corpusWorld();
        long id=world.registry.registrations().entrySet().stream().filter(e->e.getValue().spec().boiler()!=null).mapToLong(Map.Entry::getKey).findFirst().orElseThrow();
        var r=world.registry.registrations().get(id);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(r.device(),r.spec().withBoiler(r.spec().boiler().withOn(false)),r.revision()+1))),world.ledger.nextIdentity(),null);
        world.runTo(world.ledger.onlineTick()+20);
        assertFalse(world.registry.registrations().get(id).spec().boiler().on(),"switched off");
        var saved=image(world);
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG)))
            assertEquals(List.of(false),restored.world().orElseThrow().active().values().stream().filter(x->x.spec().boiler()!=null).map(x->x.spec().boiler().on()).toList(),restored.route()+": off as saved");
    }
    @Test void towerSettingsSurviveBothExactAndFactsOnlyLoads(){
        var world=corpusWorld();var saved=image(world);
        for(var restored:List.of(load(saved,key->key.on(model),CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG))){
            var towers=restored.world().orElseThrow().active().values().stream().map(r->r.spec().tower()).filter(java.util.Objects::nonNull).toList();
            assertEquals(List.of(CoolingTower.induced(8,2,3,2).withControl(CoolingTower.Mode.TARGET_TEMPERATURE,.4,299)),towers);
            // WP7 of the steam generation batch: the blowdown target rides with the tower's controls.
            assertEquals(List.of(800e-6),restored.world().orElseThrow().active().values().stream().filter(r->r.spec().tower()!=null).map(r->r.spec().towerTarget()).toList(),restored.route()+": the blowdown target");
        }
    }

    /**
     * Two islands on different compound lists (batch 2026-11-04-refinery-compounds, V3), nitrogen with methane and nitrogen
     * with ethane, whose package table names each island's list. A save loads exactly, each island on its own list with
     * every vessel's amounts as saved, bit for bit; its facts rebuild the same two lists to the same contents.
     */
    @Test void twoIslandsOnDifferentListsLoadEachOnItsOwnList() throws IOException {
        var image=image(setsWorld());var core=FluidCheckpointCodec.readCore(image.core());
        var saved=new TreeMap<Long,FluidFacts.Vessel>();var axes=new HashMap<Long,List<String>>();
        for(var row:core.islands()){var pack=image.packs().get(row.unit().pack());var facts=FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id());
            for(var v:facts.vessels()){saved.put(v.id(),v);axes.put(v.id(),facts.components());}}
        var stored=load(image,key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.EXACT,stored.route(),stored.reason());
        var lists=stored.checkpoint().islands().stream().map(e->Set.copyOf(e.compounds())).collect(java.util.stream.Collectors.toSet());
        assertEquals(Set.of(Set.of("Nitrogen","Methane"),Set.of("Nitrogen","Ethane")),lists,"each island on its own list");
        int vessels=0;double energy=0,booked=0;var world=model.components();
        for(var entry:stored.checkpoint().islands())for(var n:entry.snapshot().graph().reservoirs()) {
            var v=saved.get(n.id());if(v==null)continue;vessels++;energy+=Math.abs(v.energy());booked+=n.inventory().internalEnergy()-v.energy();
            var held=IslandSets.amounts(n.inventory().moles(),entry.key().on(model),model);var axis=axes.get(n.id());
            for(int c=0;c<axis.size();c++)assertEquals(v.moles()[c],held[world.indexOf(axis.get(c))],"vessel "+n.id()+": "+axis.get(c)+", bit for bit");
        }
        assertEquals(saved.size(),vessels,"every vessel loads");
        var restated=stored.world().orElseThrow().restated();
        assertTrue(restated.removedMoles().isEmpty()&&restated.removedSolids().isEmpty(),"nothing removed");
        assertEquals(0,booked,"every vessel's energy as saved");
        var rebuilt=load(edited(image,c->c.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS,rebuilt.route());
        assertEquals(lists,rebuilt.checkpoint().islands().stream().map(e->Set.copyOf(e.compounds())).collect(java.util.stream.Collectors.toSet()),"the facts rebuild each island on the same list");
        assertEquals(contents(stored.checkpoint()),contents(rebuilt.checkpoint()),"every vessel, bit for bit");
    }
    /** Two lines, each a pair of 1 m3 vessels charged from a generator of nitrogen with methane, or with ethane, at 300 K and 3 bar, the generators then removed. */
    private EventPathWorld setsWorld() {
        var world=new EventPathWorld();var ids=model.components();var generators=new ArrayList<Long>();
        for(var other:List.of("Methane","Ethane")) {
            int z=generators.size()*4;var n=new double[ids.size()];n[ids.indexOf("Nitrogen")]=.5;n[ids.indexOf(other)]=.5;
            generators.add(world.place(0,64,z,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,300,3e5,n),.05));
            for(int x=1;x<=3;x++)world.place(x,64,z,Kind.PIPE,Direction.EAST,.05);
            world.place(4,64,z,Kind.RESERVOIR,Direction.EAST);for(int x=5;x<=6;x++)world.place(x,64,z,Kind.PIPE,Direction.EAST,.05);world.place(7,64,z,Kind.RESERVOIR,Direction.EAST);
        }
        world.runTo(400);for(long g:generators)world.registry.submit(List.of(new WorldTopologyLedger.Edit(g,null)),world.ledger.nextIdentity(),null);
        world.runTo(600);world.assertKeptUp("the two lines");
        return world;
    }
    @Test void aQueuedRuptureAndAnOrdinaryRemovalKeepTheirDifferentIntentsAfterRestart() {
        var world = new EventPathWorld();
        long ruptured = world.place(0, 64, 0, Kind.RESERVOIR, Direction.EAST);
        long ordinary = world.place(8, 64, 0, Kind.PIPE, Direction.EAST);
        world.runTo(20);
        var position = world.ledger.active().get(ruptured).device().position();
        var rupture = new WorldTopologyLedger.Edit(ruptured, null, true);
        var removal = new WorldTopologyLedger.Edit(ordinary, null);
        var queued = world.registry.submit(List.of(rupture, removal), world.ledger.nextIdentity(), null);
        world.ledger.rupture(position, ruptured);

        var restored = load(image(world), key -> key.on(model), CATALOG);
        assertEquals(FluidCheckpointStore.Route.EXACT, restored.route(), restored.reason());
        var saved = restored.world().orElseThrow();
        assertEquals(Map.of(position, Set.of(ruptured)), saved.builds().ruptures());
        assertEquals(List.of(queued), saved.events());
        assertTrue(saved.events().getFirst().edits().getFirst().rupture());
        assertFalse(saved.events().getFirst().edits().getLast().rupture());

        var reopened = new EventPathWorld(1, saved, restored.checkpoint().islands());
        reopened.runTo(40);
        assertTrue(reopened.ledger.events().isEmpty());
        assertEquals(1, reopened.committedRemovals.stream().filter(ids -> ids.contains(ruptured)).count());
        assertEquals(1, reopened.committedRemovals.stream().filter(ids -> ids.contains(ordinary)).count());
    }

    @Test void pendingRupturesSurviveRestart() throws IOException {
        var saved=image(corpusWorld());
        var position=new PhysicalFluidTopology.Position(EventPathWorld.DIM,3000,64,3000);
        var exact=load(saved,key->key.on(model),CATALOG).world().orElseThrow().builds().ruptures();
        assertEquals(2,exact.get(position).size());
    }

    @Test void aFurnaceReceiverKeepsItsChargeOnBothCheckpointRoutes() {
        var world = furnaceBufferWorld();
        var receiver = world.ledger.active().values().stream().filter(r -> r.device().bufferedBurner()).findFirst().orElseThrow();
        long id = receiver.device().id();
        var before = image(world);
        var exact = load(before, key -> key.on(model), CATALOG);
        assertEquals(FluidCheckpointStore.Route.EXACT, exact.route(), exact.reason());
        var facts = load(edited(before, core -> core.putInt("StateFormat", Integer.MAX_VALUE)), key -> key.on(model), CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS, facts.route(), facts.reason());
        var charge = assertInstanceOf(PassiveNetwork.Inventory.class, contents(exact.checkpoint()).get(id));
        assertTrue(charge.moles()[model.components().indexOf("Methane")] > 0);
        for (var restored : List.of(exact, facts)) {
            assertEquals(charge, contents(restored.checkpoint()).get(id), "the saved vessel keeps its components and energy");
            assertEquals(receiver, restored.world().orElseThrow().active().get(id));
            var island = restored.checkpoint().islands().stream().map(e -> e.snapshot().graph())
                    .filter(graph -> graph.reservoirs().stream().anyMatch(node -> node.id() == id)).findFirst().orElseThrow();
            var outlet = island.pipes().stream().filter(p -> p.control() instanceof FlowControl.ControlValve v
                    && v.source() == FlowControl.ValveSource.BURNER).findFirst().orElseThrow();
            assertEquals(id, island.reservoirs().get(outlet.first()).id());
            assertEquals(PhysicalFluidTopology.burnerSinkIdentity(id), island.reservoirs().get(outlet.second()).id());
        }
    }

    @Test void aSavedFurnaceFireboxWithoutAReceiverIsRefused() {
        long id = 1;
        var cell = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 2, 64, 0);
        var inlet = new PhysicalFluidTopology.Port(cell, Direction.WEST, PassiveNetwork.PhasePort.BULK,
                PhysicalFluidTopology.ConnectionRole.VESSEL);
        var burner = PhysicalFluidTopology.Device.builder(id, cell, Kind.VOID, Direction.NORTH,
                        new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0),
                        FlowControl.ControlValve.burner())
                .ports(List.of(inlet)).heat(new HeatUnit(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.BURNER, 100, id + 1)).build();
        var registration = new WorldTopologyLedger.Registration(burner, FluidDeviceSpec.nitrogen(CATALOG), 0);
        var section = FluidFacts.section(f -> FluidFacts.registration(f, registration));
        var error = assertThrows(IllegalArgumentException.class,
                () -> FluidFacts.read(section, 0, section.length, "old firebox", r -> FluidFacts.registration(r)));
        assertTrue(error.getMessage().contains("furnace burner without a fuel receiver"), error.getMessage());
    }

    /** A fresh receiver filled from a methane source, then isolated and saved with its internal valve shut. */
    private EventPathWorld furnaceBufferWorld() {
        var world = new EventPathWorld();
        var methane = new double[model.componentCount()];
        methane[model.components().indexOf("Methane")] = 1;
        var nitrogen = FluidDeviceSpec.nitrogen(CATALOG).composition();
        int y = 64;
        long supply = world.place(0,y,0,Kind.GENERATOR,Direction.EAST,
                new FluidDeviceSpec(1,Burners.RESERVE_FILL_TEMPERATURE,Burners.RESERVE_FILL_PRESSURE,methane),.15);
        long line = world.place(1,y,0,Kind.PIPE,Direction.EAST,.15);
        long id = world.ledger.nextIdentity();
        var cell = new PhysicalFluidTopology.Position(EventPathWorld.DIM,2,y,0);
        var inlet = new PhysicalFluidTopology.Port(cell,Direction.WEST,PassiveNetwork.PhasePort.BULK,PhysicalFluidTopology.ConnectionRole.VESSEL);
        var heat = new HeatUnit(HeatSides.Unit.FIRED_HEATER,HeatSides.Side.BURNER,100,id+1);
        var receiver = FluidWorldAuthority.bufferedBurner(id,cell,List.of(inlet),heat,nitrogen,
                com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL,0);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(id,receiver)),id+1,null);
        world.runTo(400);
        world.registry.submit(List.of(new WorldTopologyLedger.Edit(supply,null),new WorldTopologyLedger.Edit(line,null)),world.ledger.nextIdentity(),null);
        world.runTo(500);
        world.assertKeptUp("an isolated furnace receiver");
        return world;
    }

    void writeExchangerBypassFixture(Path target) throws IOException {
        write(image(exchangerBypassWorld(List.of(EquipmentShape.ExchangerBypass.NONE,
                EquipmentShape.ExchangerBypass.TUBE_PAIRED,EquipmentShape.ExchangerBypass.SHELL_PAIRED))),target);
    }

    /** The installed bypass policies and their durable trim and ownership facts. */
    private EventPathWorld exchangerBypassWorld(List<EquipmentShape.ExchangerBypass> policies) {
        var world=world();
        var spec=FluidDeviceSpec.water();
        for(var policy:policies) {
            int x=100+40*policy.ordinal();
            var shape=EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER,2,8,EquipmentShape.Heading.NORTH,4)
                    .withExchangerBypass(policy);
            var origin=new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,64,0);
            var route=com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.of(shape);
            var ids=new ArrayList<Long>();
            var edits=new ArrayList<WorldTopologyLedger.Edit>();
            long tube=world.ledger.nextIdentity(),shell=tube+1;
            var tubeUnit=new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.TUBE,90,shell)
                    .withExchangerBypass(policy).withControl(new HeatUnit.Control(HeatUnit.Mode.RATIO,.75,0,0));
            var shellUnit=new HeatUnit(HeatSides.Unit.EXCHANGER,HeatSides.Side.SHELL,90,tube).withExchangerBypass(policy);
            if(tubeUnit.fittedBypass())tubeUnit=tubeUnit.withTrim(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE,320,289,.25));
            if(shellUnit.fittedBypass())shellUnit=shellUnit.withTrim(new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE,330,0,.4));
            edits.add(new WorldTopologyLedger.Edit(tube,new WorldTopologyLedger.Registration(
                    heatSide(tube,x,-5,HeatSides.tubePassage(2,8),tubeUnit),spec,0)));
            edits.add(new WorldTopologyLedger.Edit(shell,new WorldTopologyLedger.Registration(
                    heatSide(shell,x,-9,HeatSides.shellPassage(2,8),shellUnit),spec,0)));
            long next=shell+1;
            UUID meter=null;
            var supports=new ArrayList<Long>();
            if(route!=null) {
                meter=new UUID(1,policy.ordinal());
                for(var pipe:route.pipes()) {
                    var cell=pipe.cell();
                    var at=new PhysicalFluidTopology.Position(origin.dimension(),origin.x()+cell.x(),origin.y()+cell.y(),origin.z()+cell.z());
                    FlowControl law=new FlowControl.Passive();
                    if(cell.equals(route.valve()))law=new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW,0,meter,1);
                    if(cell.equals(route.exchangerValve()))
                        law=new FlowControl.ControlValve(FlowControl.ValveSource.VOLUME_FLOW,200_000,0,.5,new UUID(2,policy.ordinal()),1);
                    var device=PhysicalFluidTopology.Device.builder(next,at,Kind.PIPE,Direction.valueOf(pipe.facing().name()),
                            new PipeResistance.Geometry(1,route.bore(),PipeResistance.DEFAULT_ROUGHNESS_METRES,0),law)
                            .joints(pipe.joints()).build();
                    edits.add(new WorldTopologyLedger.Edit(next,new WorldTopologyLedger.Registration(device,spec,0)));
                    ids.add(next++);
                }
                for(var support:route.supports())supports.add(net.minecraft.core.BlockPos.asLong(support.x(),support.y(),support.z()));
            }
            world.registry.submit(edits,next,null);
            world.ledger.structure(origin,WorldTopologyLedger.Structure.of(shape,Paint.DEFAULT,
                    "Exchanger "+policy,ids,meter,supports));
        }
        world.runTo(630);
        return world;
    }

    @Test void pairedExchangerPoliciesKeepBothRegisteredValvesAndIndependentTrimThroughBothLoads() throws IOException {
        var installed=image(exchangerBypassWorld(List.of(EquipmentShape.ExchangerBypass.TUBE_PAIRED,EquipmentShape.ExchangerBypass.SHELL_PAIRED)));
        for(var data:List.of(installed,edited(installed,core->core.putInt("StateFormat",Integer.MAX_VALUE)))) {
            var saved=load(data,key->key.on(model),CATALOG).world().orElseThrow();
            var units=saved.active().values().stream().map(r->r.device().heat()).filter(Objects::nonNull).toList();
            int count=0;
            for(var structure:saved.builds().structures().values()) {
                var policy=structure.shape().exchangerBypass();
                if(!policy.fitted())continue;
                count++;
                var route=com.wormzjl.icheme.science.equipment.ExchangerBypassRoute.of(structure.shape());
                assertEquals(route.pipes().size(),structure.bypassPipes().size());
                var controls=List.of(saved.active().get(structure.bypassPipes().get(route.valveIndex())).device().control(),
                        saved.active().get(structure.bypassPipes().get(route.exchangerValveIndex())).device().control());
                var bypass=assertInstanceOf(FlowControl.ControlValve.class,controls.getFirst());
                var passage=assertInstanceOf(FlowControl.ControlValve.class,controls.getLast());
                assertEquals(structure.bypassMeter(),bypass.sensor());
                assertNotNull(passage.sensor());
                assertNotEquals(bypass.sensor(),passage.sensor());
                assertEquals(FlowControl.ValveSource.VOLUME_FLOW,passage.source());
                var fitted=units.stream().filter(u->u.exchangerBypass()==policy&&u.fittedBypass()).findFirst().orElseThrow();
                assertEquals(HeatUnit.Mode.OUTLET_TEMPERATURE,fitted.trim().mode());
                assertEquals(policy.tube()?320:330,fitted.trim().target(),"each side's own trim");
                assertEquals(0,((HeatSide)fitted.heatSide()).bypass());
                assertTrue(units.stream().anyMatch(u->u.exchangerBypass()==policy&&u.control().mode()==HeatUnit.Mode.RATIO));
            }
            assertEquals(2,count);
        }
    }

    /**
     * Every corpus image rebuilds from its facts to the registry, vessel count and stock it was written with. The corpus
     * holds one image per facts schema from the baseline on; the image of this build's schema must exist (AGENTS.md: a
     * facts-schema change adds one); when it is missing the test writes it under {@code build/compat/fluid/} to be copied
     * into the corpus. A section appended to the current schema adds an image beside it and leaves it as it was (rules/saves.md:
     * a facts change adds a corpus image): {@code schema-37-buffers} holds the buffer units (control system brief 18), and
     * {@code schema-37}, written before them, reads none; {@code schema-37-grid} holds a grid rack's seam lanes (registry
     * positions in the rack's lanes); {@code schema-37-internals} a shell boiler's drum with its internals (batch
     * 2026-12-09-boiler-revision, D3), every image before it none; {@code schema-37-relief} a boiler's safety valve and its RELIEF
     * account (D4), every image before it a boiler unit of four accounts, read with RELIEF empty; {@code schema-37-reactors} a
     * trickle-bed reactor, its facts, its zones' catalyst and its four accounts (batch 2026-12-11-catalyst-trickle-bed, W2.8),
     * every image before it none; {@code schema-37-reduced} a zone's catalyst with a reduced share (final review FR-15), every
     * image before it a share of 0; {@code schema-37-product-pumps} a column's pumps on its products (batch
     * 2026-12-22-test-world-vacuum-unit), every image before it none; {@code schema-37-purifiers} a gas purifier, its set pressure and
     * its three accounts (batch 2026-12-23-test-world-hydroprocessing, PG), every image before it none; {@code schema-37-hardened}
     * a zone's catalyst with sites under hardened coke (batch 2026-12-25-catalyst-life), every image before it a share of 0;
     * {@code schema-37-adsorber} an adsorber set's sequencer settings, charge and holdup (batch 2026-12-25-pressure-swing-adsorption,
     * W1), every image before it the default settings and neither of the two; {@code schema-37-absorber}
     * an absorber's solvent flow and its solvent inlet (batch 2026-12-25-amine-absorption), every image before it none; the adsorber set's fields too;
     * {@code schema-37-starting-charge} a registration that names the charge its vessel is placed with (the same batch), every image before it none: the
     * vessel holds what its row says, and no load gives it the charge; {@code schema-37-gas-space} a running and a stopped column with a gas space (the same
     * batch), every image before it none; {@code schema-37-storage-tank} a storage tank's mark and its contents (the same batch), every image before it none;
     * {@code schema-37-check-valve} what stands in a check valve and which ones are unit boundaries (the same batch), every image before it nothing and none.
     */
    @Test void everyCorpusImageRebuildsFromItsFactsToItsRecordedTotals() throws IOException {
        assertTrue(NEWEST.equals("schema-"+FluidFacts.SCHEMA)||NEWEST.startsWith("schema-"+FluidFacts.SCHEMA+"-"),"the newest corpus image "+NEWEST+" is of facts schema "+FluidFacts.SCHEMA);
        var current=CORPUS.resolve(NEWEST);
        if(!Files.isDirectory(current)) {
            var written=Path.of("build/compat/fluid/"+NEWEST);
            // Schema 37 (batch 2026-11-16-solute-reaction-system): the corpus world, its salted tank, its still's tagged head and its
            // column's tagged feed station (schema 36's image is the exchanger bypass fixture); written again by batch
            // 2026-11-26-desalter-unit with its desalter unit, its accounts and contents with salt.
            write(newestImage(),written);
            fail("No corpus image "+NEWEST+" of facts schema "+FluidFacts.SCHEMA+": copy "+written.toAbsolutePath()+" to "+current);
        }
        try(var images=Files.list(CORPUS)) {
            for(var folder:images.sorted().toList()) {
                var image=read(folder);var expected=new Properties();try(var in=Files.newBufferedReader(folder.resolve("expected.properties"))){expected.load(in);}
                var factsOnly=edited(image,core->core.putInt("StateFormat",Integer.MAX_VALUE));
                var rebuilt=load(factsOnly,key->key.on(model),CATALOG);
                assertEquals(FluidCheckpointStore.Route.FACTS,rebuilt.route(),folder.toString());
                var ledger=rebuilt.world().orElseThrow();
                printRestated(folder.getFileName().toString(),image,rebuilt);
                assertEquals(Integer.parseInt(expected.getProperty("registrations")),ledger.active().size(),folder+": registrations");
                assertEquals(Long.parseLong(expected.getProperty("laid","0")),ledger.active().values().stream().filter(r->r.device().joints()!=PhysicalFluidTopology.ALL_FACES).count(),folder+": laid pipes");
                assertEquals(Long.parseLong(expected.getProperty("lanes","0")),ledger.active().values().stream().filter(r->rackLane(r.device().position())).count(),folder+": rack lanes");
                assertEquals(Long.parseLong(expected.getProperty("shaped","0")),shaped(ledger),folder+": shaped vessels");
                assertEquals(Long.parseLong(expected.getProperty("controlValves","0")),controlValves(ledger),folder+": control valves");
                assertEquals(expected.getProperty("heatSides",""),heatSides(ledger),folder+": heat sides");
                assertEquals(Long.parseLong(expected.getProperty("suspended","0")),suspended(ledger),folder+": suspended devices");
                assertEquals(expected.getProperty("columns",""),columns(ledger),folder+": column units");
                assertEquals(expected.getProperty("spaces",""),spaces(ledger),folder+": columns' gas spaces");
                assertEquals(expected.getProperty("shafts",""),shafts(ledger),folder+": shaft units");
                assertEquals(expected.getProperty("stores",""),stores(ledger),folder+": electric stores");
                assertEquals(expected.getProperty("health",""),health(ledger),folder+": pump health");
                assertEquals(expected.getProperty("builds",""),builds(ledger),folder+": build facts");
                // W6 of batch 2026-11-11-aqueous-solvents: the accounts on the image's own saved axis, by component id, as recorded.
                assertEquals(expected.getProperty("stills",""),stills(ledger,savedBasis(image)),folder+": batch stills");
                assertEquals(expected.getProperty("ejectors",""),ejectors(ledger),folder+": steam ejectors");
                assertEquals(expected.getProperty("blanketed",""),blanketed(ledger),folder+": gas blanketing valves");
                assertEquals(expected.getProperty("relieved",""),relieved(ledger),folder+": pressure safety valves");
                assertEquals(expected.getProperty("converters",""),converted(ledger),folder+": fluid converters");
                if(expected.getProperty("fittings")!=null)assertEquals(expected.getProperty("fittings"),fittings(ledger),folder+": pipe fittings");
                assertEquals(expected.getProperty("breached",""),breached(ledger),folder+": breached vessels");
                assertEquals(expected.getProperty("walls",""),walls(ledger),folder+": walls");
                assertEquals(Long.parseLong(expected.getProperty("demisters","0")),demisters(ledger),folder+": demisters");
                // An image written before a vessel's internals (batch 2026-12-09-boiler-revision, D3) reads every vessel without them.
                assertEquals(expected.getProperty("internals",""),internals(ledger),folder+": vessel internals");
                // Every unit's accounts on the image's own saved axis, as the stills' are: a compound added since (the amines of 0.45.0)
                // lengthens the current axis and must not change an image's lines.
                assertEquals(expected.getProperty("desalters",""),desalters(ledger,savedBasis(image)),folder+": desalter units");
                // An image written before the reactors (batch 2026-12-11-catalyst-trickle-bed, W2.8) reads no reactor unit.
                assertEquals(expected.getProperty("reactors",""),reactors(ledger,savedBasis(image)),folder+": reactor units");
                // An image written before the buffers section (control system brief 18) reads no buffer unit.
                assertEquals(expected.getProperty("purifiers",""),purifiers(ledger,savedBasis(image)),folder+": gas purifiers");
                for(var u:ledger.purifiers().values()) {
                    boolean appended=folder.endsWith("schema-37-adsorber")||folder.endsWith("schema-37-absorber")||folder.endsWith("schema-37-starting-charge")||folder.endsWith("schema-37-gas-space")||folder.endsWith("schema-37-storage-tank")||folder.endsWith("schema-37-check-valve");
                    assertEquals(appended?SEQUENCED:new FluidDeviceSpec.Purifier(145.5e5),ledger.active().get(u.id()).spec().purifier(),folder+": sequencer settings");
                    assertEquals(appended?new PurifierUnit.Charge("activated_carbon",1200):PurifierUnit.Charge.NONE,u.charge(),folder+": adsorbent charge");
                    assertEquals(appended,!u.holdup().equals(PurifierUnit.Holdup.NONE),folder+": holdup");
                }
                assertEquals(expected.getProperty("storages",""),storages(ledger,savedBasis(image)),folder+": storage tanks");
                assertEquals(expected.getProperty("checks",""),checks(ledger,savedBasis(image)),folder+": check valves");
                // An image written before a check valve's mark reads every one plain.
                if(expected.getProperty("boundaries")!=null)assertEquals(expected.getProperty("boundaries"),boundaries(ledger),folder+": unit boundaries");
                else assertFalse(boundaries(ledger).contains("MARKED")||boundaries(ledger).contains("JOINING"),folder+": no unit boundary");
                assertEquals(expected.getProperty("buffers",""),buffers(ledger),folder+": buffer units");
                assertEquals(expected.getProperty("charged",""),charged(savedFacts(image).registrations()),folder+": starting charges");
                assertEquals("",charged(ledger.active().values()),folder+": no load gives a vessel its charge again");
                // An image written before the boilers section (steam generation batch, WP3) reads no boiler unit.
                // An image written before the boiler's one pressure (0.43.2, S1) names the delivery setting the spec no longer has.
                assertEquals(expected.getProperty("boilers","").replaceAll("delivery=[^,]*, ",""),boilers(ledger,savedBasis(image)),folder+": boiler units");
                // An image written before the towers' blowdown target (steam generation batch, WP7) reads the default, 550 mg/kg, on every tower.
                // An image written before the tower units (steam generation batch, WP7) reads none.
                assertEquals(expected.getProperty("towerUnits",""),towerUnits(ledger,savedBasis(image)),folder+": tower units");
                if(expected.getProperty("towers")!=null)assertEquals(expected.getProperty("towers"),towers(ledger),folder+": tower blowdown targets");
                else for(var r:ledger.active().values())if(r.spec().tower()!=null)assertEquals(com.wormzjl.icheme.science.fluid.network.TowerLaws.TDS_DEFAULT,r.spec().towerTarget(),folder+": tower "+r.device().id()+" reads the default target");
                long vessels=rebuilt.checkpoint().islands().stream().flatMap(e->e.snapshot().graph().reservoirs().stream()).filter(n->n.kind()==PassiveNetwork.NodeKind.RESERVOIR).count();
                assertEquals(Long.parseLong(expected.getProperty("rigid","0")),rigid(rebuilt.checkpoint()),folder+": rigid vessels");
                assertEquals(expected.getProperty("vacuumPumps",""),vacuumPumps(ledger),folder+": vacuum pumps");
                assertEquals(expected.getProperty("primeMovers",""),primeMovers(ledger),folder+": prime movers");
                assertEquals(expected.getProperty("plungerPumps",""),plungerPumps(ledger),folder+": plunger pumps");
                assertEquals(expected.getProperty("tags",NO_TAGS),tags(ledger,rebuilt.checkpoint()),folder+": tags");
                if(expected.getProperty("tags")==null)for(var e:rebuilt.checkpoint().islands())for(var n:e.snapshot().graph().reservoirs())assertNull(n.inventory().tags(),folder+": node "+n.id()+" holds no tags");
                assertEquals(Long.parseLong(expected.getProperty("vessels")),vessels,folder+": vessels");
                double total=Arrays.stream(moles(rebuilt.checkpoint(),model.componentCount())).sum();
                assertEquals(Double.parseDouble(expected.getProperty("moles")),total,1e-12*total,folder+": stock");
            }
        }
    }
    private void write(FluidCheckpointCodec.Image image,Path folder) throws IOException {
        Files.createDirectories(folder);NbtIo.writeCompressed(image.core(),folder.resolve("core.dat"));
        for(var pack:image.packs().entrySet())Files.write(folder.resolve("pack-"+pack.getKey()+".bin"),pack.getValue());
        var loaded=load(image,key->key.on(model),CATALOG);var props=new Properties();
        props.setProperty("registrations",Integer.toString(loaded.world().orElseThrow().active().size()));
        props.setProperty("laid",Long.toString(loaded.world().orElseThrow().active().values().stream().filter(r->r.device().joints()!=PhysicalFluidTopology.ALL_FACES).count()));
        props.setProperty("lanes",Long.toString(loaded.world().orElseThrow().active().values().stream().filter(r->rackLane(r.device().position())).count()));
        props.setProperty("shaped",Long.toString(shaped(loaded.world().orElseThrow())));
        props.setProperty("controlValves",Long.toString(controlValves(loaded.world().orElseThrow())));
        props.setProperty("heatSides",heatSides(loaded.world().orElseThrow()));
        props.setProperty("suspended",Long.toString(suspended(loaded.world().orElseThrow())));
        props.setProperty("columns",columns(loaded.world().orElseThrow()));
        props.setProperty("spaces",spaces(loaded.world().orElseThrow()));
        props.setProperty("shafts",shafts(loaded.world().orElseThrow()));
        props.setProperty("stores",stores(loaded.world().orElseThrow()));
        props.setProperty("health",health(loaded.world().orElseThrow()));
        props.setProperty("builds",builds(loaded.world().orElseThrow()));
        props.setProperty("stills",stills(loaded.world().orElseThrow()));
        props.setProperty("ejectors",ejectors(loaded.world().orElseThrow()));
        props.setProperty("blanketed",blanketed(loaded.world().orElseThrow()));
        props.setProperty("relieved",relieved(loaded.world().orElseThrow()));
        props.setProperty("converters",converted(loaded.world().orElseThrow()));
        props.setProperty("fittings",fittings(loaded.world().orElseThrow()));
        props.setProperty("breached",breached(loaded.world().orElseThrow()));
        props.setProperty("walls",walls(loaded.world().orElseThrow()));
        props.setProperty("demisters",Long.toString(demisters(loaded.world().orElseThrow())));
        props.setProperty("desalters",desalters(loaded.world().orElseThrow()));
        props.setProperty("reactors",reactors(loaded.world().orElseThrow()));
        props.setProperty("purifiers",purifiers(loaded.world().orElseThrow()));
        props.setProperty("charged",charged(savedFacts(image).registrations()));
        props.setProperty("storages",storages(loaded.world().orElseThrow(),loaded.world().orElseThrow().basis().components()));
        props.setProperty("boundaries",boundaries(loaded.world().orElseThrow()));
        props.setProperty("checks",checks(loaded.world().orElseThrow(),loaded.world().orElseThrow().basis().components()));
        props.setProperty("buffers",buffers(loaded.world().orElseThrow()));
        props.setProperty("boilers",boilers(loaded.world().orElseThrow()));
        props.setProperty("internals",internals(loaded.world().orElseThrow()));
        props.setProperty("towers",towers(loaded.world().orElseThrow()));
        props.setProperty("towerUnits",towerUnits(loaded.world().orElseThrow()));
        props.setProperty("vessels",Long.toString(contents(loaded.checkpoint()).values().stream().filter(v->v instanceof PassiveNetwork.Inventory).count()));
        props.setProperty("rigid",Long.toString(rigid(loaded.checkpoint())));
        props.setProperty("vacuumPumps",vacuumPumps(loaded.world().orElseThrow()));
        props.setProperty("primeMovers",primeMovers(loaded.world().orElseThrow()));
        props.setProperty("plungerPumps",plungerPumps(loaded.world().orElseThrow()));
        // What a facts-only load of this image gives, as the test reads it.
        var facts=load(edited(image,core->core.putInt("StateFormat",Integer.MAX_VALUE)),key->key.on(model),CATALOG);
        props.setProperty("tags",tags(facts.world().orElseThrow(),facts.checkpoint()));
        props.setProperty("moles",Double.toString(Arrays.stream(moles(loaded.checkpoint(),model.componentCount())).sum()));
        try(var out=Files.newBufferedWriter(folder.resolve("expected.properties"))){props.store(out,"Facts schema "+FluidFacts.SCHEMA+" corpus image, state format "+FluidCheckpointCodec.VERSION);}
    }
    /** The vessels whose wall is rigid (schema 18, batch 2026-11-10-rigid-reservoir). */
    private static long rigid(FluidCheckpointCodec.Checkpoint checkpoint) {
        return checkpoint.islands().stream().flatMap(e->e.snapshot().graph().reservoirs().stream()).filter(n->n.kind()==PassiveNetwork.NodeKind.RESERVOIR&&n.inventory().rigid()).count();
    }
    /** Every heat side and every passage of more than one channel, in identity order: what schema 5 carries. */
    private static String heatSides(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var r:new TreeMap<>(world.active()).values()) {
            var g=r.device().geometry();var h=r.device().heat();if(h==null&&g.channels()==1)continue;
            if(!text.isEmpty())text.append(";");
            text.append(r.device().id()).append(":").append(g.channels());
            if(h!=null)text.append(":").append(h.unit()).append(":").append(h.side()).append(":").append(h.area()).append(":").append(h.partner()).append(":").append(h.control()).append(":").append(h.transitJoule());
            // Schema 11: an air cooler's fans, written only where known, as an older image has none.
            if(h!=null&&h.fanCount()>0)text.append(":fans=").append(h.fanCount());
            if(h!=null&&h.exchangerType()!=com.wormzjl.icheme.science.equipment.ExchangerType.STANDARD)text.append(":type=").append(h.exchangerType());
            if(h!=null&&h.physicalBypassOnly())text.append(":bypass=").append(h.exchangerBypass()).append(":trim=").append(h.trim());
        }
        return text.toString();
    }
    private static long suspended(WorldTopologyLedger.Snapshot world){return world.active().values().stream().filter(r->r.device().suspended()).count();}

    /** Every column unit, in identity order: what schema 6 carries. */
    /** The corpus column's feed account tags (schema 37): 1 g of salt on its water, 2 g of a retired tag on its first compound. */
    private static AccountTags stationTags(int m) {
        var salt=new double[m];salt[m-1]=1e-3;var retired=new double[m];retired[0]=2e-3;
        return new AccountTags(new TreeMap<>(Map.of("salt",salt,"retired_tag",retired)));
    }
    private static String columns(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var u:new TreeMap<>(world.columns()).values()) {
            if(!text.isEmpty())text.append(";");
            text.append(u.id()).append(":").append(u.running()).append(":").append(u.setpoints().feedRate()).append(":").append(u.totals().taken().total()).append(":condenser=").append(u.condenser());
            // Inside schema 37 (batch 2026-12-25-amine-absorption): an absorber's solvent flow, written only where there is one, as an older image has none.
            if(u.setpoints().absorber())text.append(":solvent=").append(u.setpoints().solventFlow());
            // Schema 8: the further water sides, written only where there are some, as an older image has none.
            if(u.condensers().size()>1)text.append(":condensers=").append(u.condensers());
            // Schema 9: the air condenser's surface, written only where there is one, as an older image has none.
            if(u.airSurface()>0)text.append(":air=").append(u.airSurface());
            // Schema 21: the utility sides, written only where there are some, as an older image has none.
            if(!u.utilities().none())text.append(":reboiler=").append(u.utilities().reboiler()).append(":pumparounds=").append(u.utilities().pumparounds());
            // Schema 21: the members, written only where there are some, as an older image has none.
            if(!u.members().none())text.append(":fans=").append(u.members().fans()).append(":reflux=").append(u.members().reflux()).append(":pumps=").append(u.members().pumparounds());
            // Inside schema 37 (batch 2026-12-22-test-world-vacuum-unit): the product pumps, written only where there are some, as an older image has none.
            for(var p:u.members().products())text.append(":lift=").append(p.port()).append(p.index()).append("/").append(p.movers());
            // Schema 29 (WP8): the trays' fouling, the wall's loss and the material, written only away from a clean, new carbon
            // steel column, as an older image reads one.
            if(u.trayFouling()!=0||u.wallLoss()!=0||u.material()!=Metallurgy.CARBON_STEEL)text.append(":fouling=").append(u.trayFouling()).append(":loss=").append(u.wallLoss()).append(":material=").append(u.material());
            // Inside schema 37 (WP7e): the further parts of the wall, written only where there are some, as an older image has none.
            for(var s:u.stations()) {
                text.append(":").append(s.port()).append(s.index()).append("=").append(s.device()).append("/").append(s.valve()).append("/").append(s.account().total()).append("/").append(s.account().energy()).append("/").append(s.solids().massKg());
                // Schema 37 (WP7a): the account's tags by id, kg summed over its compounds, written only where stated, as an older image has none.
                if(s.tags()!=null){var parts=new ArrayList<String>();s.tags().byId().forEach((id,a)->{double kg=0;for(double x:a)kg+=x;parts.add(id+"="+kg);});text.append("/tags=").append(parts);}
            }
        }
        return text.toString();
    }
    /** Every line paint in identity order, then every structure in origin order (schema 8), then every rack frame in identity order (schema 9). */
    private static String builds(WorldTopologyLedger.Snapshot world) {
        var parts=new ArrayList<String>();
        for(var e:new TreeMap<>(world.builds().paints()).entrySet())parts.add(e.getKey()+":"+Integer.toHexString(e.getValue().primary())+"/"+Integer.toHexString(e.getValue().secondary()));
        var structures=new ArrayList<>(world.builds().structures().entrySet());structures.sort(Comparator.comparing(e->e.getKey().toString()));
        for(var e:structures){var p=e.getKey();var s=e.getValue();parts.add(p.x()+","+p.y()+","+p.z()+":"+s.shape().kind()+":"+s.shape().diameter()+"x"+s.shape().tangentLength()+":"+Integer.toHexString(s.paint().body())+"/"+Integer.toHexString(s.paint().structure())+(s.name().isEmpty()?"":":"+s.name()));}
        for(var e:new TreeMap<>(world.builds().racks()).entrySet())parts.add(e.getKey()+":"+e.getValue().facing()+"/"+e.getValue().shape());
        for(var e:new TreeMap<>(world.builds().names()).entrySet())parts.add(e.getKey()+"=\""+e.getValue()+"\"");
        return String.join(";",parts);
    }
    /** The build facts survive an exact load and a load from facts alone (batch 2026-11-03-save-corruption). */
    @Test void buildFactsSurviveBothExactAndFactsOnlyLoads() {
        var world=corpusWorld();var builds=world.ledger.snapshot().builds();var saved=image(world);
        assertEquals(2,builds.paints().size());assertEquals(1,builds.structures().size());assertEquals(4,builds.racks().size());
        assertTrue(builds.racks().containsValue(new WorldTopologyLedger.RackFrame(Direction.NORTH,WorldTopologyLedger.RackShape.VERTICAL)),"a vertical rack's frame");
        assertTrue(builds.racks().containsValue(new WorldTopologyLedger.RackFrame(Direction.NORTH,WorldTopologyLedger.RackShape.GRID)),"a grid rack's frame");
        for(var restored:List.of(load(saved,key->model,CATALOG),load(edited(saved,tag->tag.putInt("StateFormat",Integer.MAX_VALUE)),key->model,CATALOG)))
            assertEquals(builds,restored.world().orElseThrow().builds(),restored.route().toString());
    }
    /** A structure whose shape does not read is a damaged fact: the topology's facts refuse. */
    @Test void aStructureWhoseShapeDoesNotReadRefuses() {
        var ledger=new WorldTopologyLedger(WorldTopologyLedger.Snapshot.empty(CATALOG));
        var drum=EquipmentShape.drum(2,6,EquipmentShape.Orientation.HORIZONTAL,EquipmentShape.Heading.EAST,EquipmentShape.defaultSupport(2,EquipmentShape.Orientation.HORIZONTAL));
        ledger.structure(new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,0),new WorldTopologyLedger.Structure(drum,Paint.DEFAULT,"{Kind:\"drum\"",""));
        var bytes=FluidFacts.world(ledger.snapshot());
        var refusal=assertThrows(IllegalArgumentException.class,()->FluidFacts.world(bytes,0,bytes.length)).getMessage();
        assertTrue(refusal.contains("does not read"),refusal);
    }
    private static long shaped(WorldTopologyLedger.Snapshot world){return world.active().values().stream().filter(r->r.spec().geometry().form()!=VesselGeometry.Form.PRISM).count();}
    /**
     * What schema 10 carries (W3): the machines on their curves, the turbines, the governor valves, the trips and the shaft
     * units by kind with their settings, as {@code machines=2;turbines=1;speedValves=1;trips=1;units=...}; empty for none.
     */
    private static String shafts(WorldTopologyLedger.Snapshot world) {
        long machines=world.active().values().stream().filter(r->r.device().control() instanceof FlowControl.Machine).count();
        long turbines=world.active().values().stream().filter(r->r.device().control() instanceof FlowControl.Turbine).count();
        long speedValves=world.active().values().stream().filter(r->r.device().control() instanceof FlowControl.ControlValve v&&v.source()==FlowControl.ValveSource.SHAFT_SPEED).count();
        long trips=world.shafts().values().stream().filter(u->u.trip()!=com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE).count();
        if(machines+turbines+speedValves+world.shafts().size()==0)return "";
        var units=new StringBuilder();
        for(var u:new TreeMap<>(world.shafts()).values()) {
            if(!units.isEmpty())units.append(",");
            units.append(u.kind().name().toLowerCase(Locale.ROOT)).append(u.fluid()!=0?"@"+u.fluid():"");
            if(!u.settings().equals(ShaftUnit.Settings.DEFAULT))units.append("[").append(u.settings().mode()).append(" ").append(u.settings().setPoint()).append(" ").append(u.settings().powerLimit()).append(" ").append(u.settings().ratio()).append("]");
        }
        return "machines="+machines+";turbines="+turbines+";speedValves="+speedValves+";trips="+trips+";units="+units;
    }
    /**
     * What schema 11 carries (W5): every electric store, by unit, as {@code id=joules/metered}.
     */
    private static String stores(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var e:new TreeMap<>(world.stores()).entrySet()) {
            if(!text.isEmpty())text.append(";");
            text.append(e.getKey()).append("=").append(e.getValue().joules()).append("/").append(e.getValue().metered());
        }
        return text.toString();
    }
    /** What schema 16 carries: each batch still by its pot, its devices, design, accounts, fire, settings and totals. */
    private static String stills(WorldTopologyLedger.Snapshot world) {
        return stills(world,world.basis().components());
    }
    /** The saved world basis's compound ids of {@code image}, as its facts wrote them. */
    private static List<String> savedBasis(FluidCheckpointCodec.Image image){return savedFacts(image).basis().components();}
    private static FluidFacts.World savedFacts(FluidCheckpointCodec.Image image) {
        var core=FluidCheckpointCodec.readCore(image.core());var t=core.topology();var topologyPack=image.packs().get(t.pack());
        return FluidCheckpointCodec.worldFacts(topologyPack,FluidCheckpointCodec.topologySections(topologyPack,(int)t.offset(),t.length(),core.topologyGeneration()));
    }
    /** {@code amounts} on the current axis {@code from}, projected by id onto {@code axis}; an amount of an id off {@code axis} fails. */
    private static double[] onto(double[] amounts,List<String> from,List<String> axis) {
        var out=new double[axis.size()];
        for(int i=0;i<amounts.length;i++){int at=axis.indexOf(from.get(i));if(at>=0)out[at]=amounts[i];else assertEquals(0.0,amounts[i],from.get(i)+" is not on the saved axis");}
        return out;
    }
    /** The batch stills' facts with their accounts on {@code axis}, by component id. */
    private static String stills(WorldTopologyLedger.Snapshot world,List<String> axis) {
        var from=world.basis().components();
        var text=new StringBuilder();
        for(var u:new TreeMap<>(world.stills()).values()) {
            if(!text.isEmpty())text.append(";");
            text.append(u.id()).append("=").append(u.water()).append("/").append(u.distillate()).append("/").append(u.vent()).append("/").append(u.burners())
                    .append(",").append(u.volume()).append("/").append(u.heater()).append("/").append(u.condenser()).append("/").append(u.stages())
                    .append(",").append(Arrays.toString(onto(u.head().moles(),from,axis))).append("@").append(u.head().energy()).append(",").append(Arrays.toString(onto(u.venting().moles(),from,axis))).append("@").append(u.venting().energy())
                    .append(",").append(u.burning()).append("/").append(u.firing()).append("/").append(u.reflux()).append("/").append(u.heated()).append("/").append(u.condensed());
            if(u.fuelStack()!=null)text.append(",fuel=").append(u.fuelStack());
            if(u.slots()!=null&&!u.slots().equals(ItemSlots.of(u.fuelStack())))text.append(",slots=").append(u.slots());
            // Schema 37 (WP7b): the accounts' tags by id, kg, written only where stated, as an older image has none.
            if(u.headTags()!=null)text.append(",headTags=").append(u.headTags().totals());
            if(u.ventingTags()!=null)text.append(",ventTags=").append(u.ventingTags().totals());
        }
        return text.toString();
    }
    /** What schema 12 carries (W10b): every pump below full health, by device, as {@code id=health}. */
    private static String health(WorldTopologyLedger.Snapshot world) {
        var text=new StringBuilder();
        for(var e:new TreeMap<>(world.health()).entrySet()) {
            if(!text.isEmpty())text.append(";");
            text.append(e.getKey()).append("=").append(e.getValue());
        }
        return text.toString();
    }
    private static long controlValves(WorldTopologyLedger.Snapshot world){return world.active().values().stream().filter(r->r.device().control() instanceof FlowControl.ControlValve).count();}
    private static FluidCheckpointCodec.Image read(Path folder) throws IOException {
        var core=NbtIo.readCompressed(folder.resolve("core.dat"),NbtAccounter.unlimitedHeap());var packs=new HashMap<Long,byte[]>();
        try(var files=Files.list(folder)){for(var file:files.toList()){var name=file.getFileName().toString();
            if(name.startsWith("pack-")&&name.endsWith(".bin"))packs.put(Long.parseLong(name.substring(5,name.length()-4)),Files.readAllBytes(file));}}
        return new FluidCheckpointCodec.Image(core,packs);
    }

    // ---------------- tags (batch 2026-11-16-solute-reaction-system, WP2c: facts schema 37) ----------------

    /**
     * Facts schema 37: the corpus world's salted tank keeps its tags through an exact load and a facts-only rebuild, the
     * generator its spec's contents, and the destroyed total the salt of the tank removed.
     */
    @Test void aVesselsTagsAndAGeneratorsContentsSurviveBothLoads() {
        var world=corpusWorld();var image=image(world);
        var exact=load(image,key->key.on(model),CATALOG);assertEquals(FluidCheckpointStore.Route.EXACT,exact.route(),exact.reason());
        var rebuilt=load(edited(image,core->core.putInt("StateFormat",FluidCheckpointCodec.VERSION+1)),key->key.on(model),CATALOG);
        assertEquals(FluidCheckpointStore.Route.FACTS,rebuilt.route());
        var saved=tags(world.ledger.snapshot(),new FluidCheckpointCodec.Checkpoint(world.entries()));
        assertEquals(saved,tags(exact.world().orElseThrow(),exact.checkpoint()),"an exact load");
        assertEquals(saved,tags(rebuilt.world().orElseThrow(),rebuilt.checkpoint()),"a facts-only rebuild");
        assertTrue(saved.startsWith("vessels 1 {")&&saved.contains("salt=")&&saved.contains("contents {")&&!saved.endsWith("contents {}"),saved);
        var destroyed=world.ledger.snapshot().destroyed().tagMasses();
        assertTrue(destroyed.getOrDefault("salt",0.0)>0,"the removed tank's salt is booked destroyed: "+destroyed);
        assertEquals(destroyed,rebuilt.world().orElseThrow().destroyed().tagMasses());
        assertEquals(world.ledger.snapshot().constructed().tagMasses(),rebuilt.world().orElseThrow().constructed().tagMasses());
        var specs=rebuilt.world().orElseThrow().active().values().stream().filter(r->!r.spec().contents().isEmpty()).toList();
        assertEquals(1,specs.size());assertEquals(Map.of("salt",Map.of("Water",1e-3)),specs.getFirst().spec().contents(),"the generator's stated contents");
    }

    /** One vessel row as {@link #vesselRow} writes it with both slots, then its tags field: {@code tags} by id. */
    private byte[] taggedRow(double[] moles,double[] liquid,double[] vapor,double waterLiquid,double waterVapor,double[] oil,double[] aqueous,Map<String,double[]> tags) {
        return FluidFacts.section(f->f.text("minecraft:overworld").text(CORPUS_PACKAGE).list(model.components(),(c,id)->c.text(id.toString())).list(List.of(1L),(q,id)->{
            q.i64(id).f64(1).f64(1).bool(false).doubles(moles).f64(-5e4).list(List.of(),(s,none)->{});
            q.f64(300).f64(101325).doubles(liquid).doubles(vapor).f64(waterLiquid).f64(waterVapor).f64(90000).bool(false).doubles(oil).doubles(aqueous);
            q.list(List.of(new TreeMap<>(tags)),(e,held)->e.list(held.entrySet(),(g,tag)->g.text(tag.getKey()).doubles(tag.getValue())));}).list(List.of(),(q,none)->{}).list(List.of(),(q,none)->{}));
    }
    /**
     * A row that ends at its aqueous slot was written below the baseline and is refused. A row whose tag field is empty reads
     * no tags (null, the vessel's default contents); a row with the field reads its tags by id; a present, empty tag set
     * reads explicitly none. A tag off the island's axis or with a
     * non-finite amount is damaged; a negative amount reads (WP4d-1: an account's debt), and the rebuild's tag axis refuses
     * it on any other tag ({@link #aDebtOnAnAccountRebuildsWithItsSignAndANegativeSaltIsRefused}).
     */
    @Test void aVesselRowWithoutTheTagFieldIsRefusedAndOneWithItReadsThemById() {
        int w=model.componentCount()-1;
        var wet=FluidTestSupport.oneCubicMetreState(model,FluidTestSupport.Mixture.WET_CRUDE,300,101325);var split=FluidThermodynamics.legacySplit(wet);
        double[] moles=com.wormzjl.icheme.science.fluid.solver.PhaseLayout.totalAmounts(wet),liquid=split.liquid(),vapor=split.vapor(),oil=wet.liquidAmountsView().clone(),aqueous=wet.aqueousAmountsView().clone();
        double waterLiquid=split.waterLiquid(),waterVapor=split.waterVapor();
        var older=vesselRow(moles,liquid,vapor,waterLiquid,waterVapor,oil,aqueous);
        assertThrows(IllegalArgumentException.class,()->FluidFacts.island(older,0,older.length,"a row without its tag field"));
        var salt=new double[moles.length];salt[w]=2.5e-3;
        var row=taggedRow(moles,liquid,vapor,waterLiquid,waterVapor,oil,aqueous,Map.of("salt",salt));
        var read=FluidFacts.island(row,0,row.length,"a tagged row").vessels().getFirst().tags();
        assertEquals(Set.of("salt"),read.keySet());assertArrayEquals(salt,read.get("salt"));
        var none=taggedRow(moles,liquid,vapor,waterLiquid,waterVapor,oil,aqueous,Map.of());
        assertEquals(Map.of(),FluidFacts.island(none,0,none.length,"an explicitly empty row").vessels().getFirst().tags(),"present and empty: explicitly none");
        var negative=salt.clone();negative[0]=-1e-9;
        for(var damaged:List.of(taggedRow(moles,liquid,vapor,waterLiquid,waterVapor,oil,aqueous,Map.of("salt",new double[w]))))
            assertThrows(IllegalArgumentException.class,()->FluidFacts.island(damaged,0,damaged.length,"a damaged row"));
        var signed=taggedRow(moles,liquid,vapor,waterLiquid,waterVapor,oil,aqueous,Map.of("salt",negative));
        assertArrayEquals(negative,FluidFacts.island(signed,0,signed.length,"a signed row").vessels().getFirst().tags().get("salt"),"the row reads its sign; the axis judges it");
    }

    /**
     * A tag id the data no longer has (WP2 decision D-p): its kilograms leave the vessels and the ledger books them by id in
     * {@code removedTags}, the islands' status line names them, and a tag the data has is kept by id.
     */
    @Test void aTagTheDataNoLongerHasIsRestatedAwayIntoRemovedTags() {
        var image=image(world());var core=FluidCheckpointCodec.readCore(image.core());
        var t=core.topology();var topologyPack=image.packs().get(t.pack());
        var world=FluidCheckpointCodec.worldFacts(topologyPack,FluidCheckpointCodec.topologySections(topologyPack,(int)t.offset(),t.length(),core.topologyGeneration()));
        // Every vessel holds .5 kg of "unobtainium" and .25 kg of salt, both on its nitrogen.
        var placed=new ArrayList<FluidFacts.Placed>();int vessels=0;
        for(var row:core.islands()) {
            var pack=image.packs().get(row.unit().pack());var facts=FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id());
            int n2=facts.components().indexOf("Nitrogen");
            var tagged=facts.vessels().stream().map(v->{var gone=new double[v.moles().length];gone[n2]=.5;var salt=new double[v.moles().length];salt[n2]=.25;
                return new FluidFacts.Vessel(v.id(),v.volume(),v.levelHeight(),v.open(),v.moles(),v.energy(),v.solids(),v.temperature(),v.pressure(),v.liquid(),v.vapor(),v.waterLiquid(),v.waterVapor(),v.hydrocarbonPressure(),v.rigid(),
                        v.oil(),v.aqueous(),Map.of("unobtainium",gone,"salt",salt));}).toList();
            vessels+=tagged.size();
            placed.add(new FluidFacts.Placed(new FluidFacts.Island(facts.dimension(),facts.packageId(),facts.components(),tagged,facts.filters(),null),row.committed()));
        }
        assertTrue(vessels>0);
        var rebuilt=FluidFacts.rebuild(world,placed,core.epoch(),key->key.on(model),CATALOG,true,"test");
        var restated=rebuilt.world().restated();
        assertEquals(Map.of("unobtainium",.5*vessels),restated.removedTags(),"the ledger books the removed tag by id");
        assertTrue(restated.removedMoles().isEmpty()&&restated.removedSolids().isEmpty());
        int salt=-1;for(int k=0;k<model.tagModel().tagCount();k++)if(model.tagModel().tags().get(k).id().equals("salt"))salt=k;
        int kept=0;
        for(var entry:rebuilt.checkpoint().islands()) {
            assertTrue(entry.snapshot().status().contains("tag unobtainium "+(.5*vessels)+" kg"),entry.snapshot().status());
            for(var n:entry.snapshot().graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR){assertEquals(.25,n.inventory().tags().total(salt),0,"vessel "+n.id()+" keeps its salt");kept++;}
        }
        assertEquals(vessels,kept);
        // Saved and read back, the restated totals keep the removed tag.
        var again=load(image(new EventPathWorld(1,rebuilt.world(),rebuilt.checkpoint().islands())),key->key.on(model),CATALOG);
        assertEquals(restated.removedTags(),again.world().orElseThrow().restated().removedTags());
    }

    /**
     * WP4d-1: the facts' tag amounts take a debt on an account (acid_chloride) and keep its sign through a rebuild; a debt of a
     * tag the data no longer has is removed with its sign; a negative amount on another tag (salt) is refused by the rebuild.
     */
    @Test void aDebtOnAnAccountRebuildsWithItsSignAndANegativeSaltIsRefused() {
        var image=image(world());var core=FluidCheckpointCodec.readCore(image.core());
        var t=core.topology();var topologyPack=image.packs().get(t.pack());
        var world=FluidCheckpointCodec.worldFacts(topologyPack,FluidCheckpointCodec.topologySections(topologyPack,(int)t.offset(),t.length(),core.topologyGeneration()));
        java.util.function.Function<Map<String,Double>,List<FluidFacts.Placed>> placed=amounts->{
            var out=new ArrayList<FluidFacts.Placed>();
            for(var row:core.islands()) {
                var pack=image.packs().get(row.unit().pack());var facts=FluidCheckpointCodec.islandFacts(pack,FluidCheckpointCodec.islandSections(pack,row),row.id());
                int n2=facts.components().indexOf("Nitrogen");
                var tagged=facts.vessels().stream().map(v->{var map=new TreeMap<String,double[]>();amounts.forEach((id,kg)->{var a=new double[v.moles().length];a[n2]=kg;map.put(id,a);});
                    return new FluidFacts.Vessel(v.id(),v.volume(),v.levelHeight(),v.open(),v.moles(),v.energy(),v.solids(),v.temperature(),v.pressure(),v.liquid(),v.vapor(),v.waterLiquid(),v.waterVapor(),v.hydrocarbonPressure(),v.rigid(),
                            v.oil(),v.aqueous(),map);}).toList();
                out.add(new FluidFacts.Placed(new FluidFacts.Island(facts.dimension(),facts.packageId(),facts.components(),tagged,facts.filters(),null),row.committed()));
            }
            return out;
        };
        var rebuilt=FluidFacts.rebuild(world,placed.apply(Map.of("acid_chloride",-.25,"unobtainium",-.5)),core.epoch(),key->key.on(model),CATALOG,true,"test");
        int acid=-1;for(int k=0;k<model.tagModel().tagCount();k++)if(model.tagModel().tags().get(k).id().equals("acid_chloride"))acid=k;
        int kept=0;
        for(var entry:rebuilt.checkpoint().islands())for(var n:entry.snapshot().graph().reservoirs())if(n.kind()==PassiveNetwork.NodeKind.RESERVOIR){assertEquals(-.25,n.inventory().tags().total(acid),0,"vessel "+n.id()+" keeps its debt");kept++;}
        assertTrue(kept>0);
        assertEquals(-.5*kept,rebuilt.world().restated().removedTags().get("unobtainium"),1e-12,"a removed debt keeps its sign");
        assertThrows(IllegalArgumentException.class,()->FluidFacts.rebuild(world,placed.apply(Map.of("salt",-.25)),core.epoch(),key->key.on(model),CATALOG,true,"test"),"salt is no account");
    }

    /**
     * A certified island's facts hold its base and drift; rebuilt at a committed tick past the base, each vessel's tags are
     * its base's at the committed moles, the content per kg of each carrier kept (WP2 decision D-m). Here a vessel of 4 mol
     * nitrogen and 2 mol water, 4 g and 2 g of salt on them, drifts by +2 and -1 mol per interval of 20 ticks; at half an
     * interval past the base it holds 5 and 1.5 mol, so 5 g and 1.5 g of salt. A carrier with no base moles (methane) keeps
     * its amount.
     */
    @Test void aCertifiedIslandsFactsRebuildWithItsBasesContentPerKg() {
        var components=List.of("Nitrogen","Methane","Water");
        var vessel=new FluidFacts.Vessel(7,1,1,false,new double[]{4,0,2},-1e4,List.of(),300,101325,new double[3],new double[]{4,0,0},2,0,90000,false,null,null,
                Map.of("salt",new double[]{4e-3,1e-3,2e-3}));
        var drift=new FluidFacts.Drift(100,20,Map.of(7L,new double[]{2,0,-1}),Map.of(7L,-50.0));
        var island=new FluidFacts.Island("minecraft:overworld",CORPUS_PACKAGE,components,List.of(vessel),List.of(),drift);
        var base=island.at(100).getFirst();
        assertSame(vessel.tags(),base.tags(),"at the base tick, the base's tags as saved");
        var half=island.at(110).getFirst();
        assertArrayEquals(new double[]{5,0,1.5},half.moles());
        var salt=half.tags().get("salt");
        assertEquals(5e-3,salt[0],1e-18,"nitrogen: 4 g at 4 mol, 5 g at 5 mol");
        assertEquals(1e-3,salt[1],0,"methane: no base moles, its amount kept");
        assertEquals(1.5e-3,salt[2],1e-18,"water: 2 g at 2 mol, 1.5 g at 1.5 mol");
        assertArrayEquals(new double[]{4e-3,1e-3,2e-3},vessel.tags().get("salt"),"the saved facts are not changed");
    }
}
