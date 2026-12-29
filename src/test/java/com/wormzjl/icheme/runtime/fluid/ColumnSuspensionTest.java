package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.plant.column.ColumnCycle.Account;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.*;
import org.junit.jupiter.api.Test;
import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import static org.junit.jupiter.api.Assertions.*;

/**
 * A running column's place in the network (batch 2026-10-28-column-operation, C3, plan 4.1 and 4.2): the devices it holds
 * keep what they hold and join nothing, its port inside a boundary valve meets that valve alone, so the port splits the
 * line into islands, and a stop joins the line again with every vessel as it was.
 */
class ColumnSuspensionTest {
    /** Two boundary valves on one inside cell have one place for a port: Start refuses them before anything changes (merge review, finding 12). */
    @Test void twoPortsCannotShareAPlace() {
        var cell=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,0);var other=new PhysicalFluidTopology.Position(EventPathWorld.DIM,1,64,0);
        java.util.function.BiFunction<PhysicalFluidTopology.Position,Long,FluidWorldAuthority.PortSpot> spot=(at,valve)->new FluidWorldAuthority.PortSpot(com.wormzjl.icheme.science.plant.column.Port.DRAW,valve.intValue(),valve,at,PhysicalFluidTopology.Direction.EAST,1e5,300);
        assertTrue(FluidWorldAuthority.sharePlace(java.util.List.of(spot.apply(cell,1L),spot.apply(cell,2L))));
        assertFalse(FluidWorldAuthority.sharePlace(java.util.List.of(spot.apply(cell,1L),spot.apply(other,2L))));
    }
    /** A 3 bar nitrogen generator, a pipe, a valve, a pipe and a tank in a row along x. */
    private static long[] line(EventPathWorld world) {
        long generator=world.place(0,64,0,Kind.GENERATOR,Direction.EAST,new FluidDeviceSpec(1,340,300000,EventPathWorld.nitrogen().composition()),.05);
        long first=world.place(1,64,0,Kind.PIPE,Direction.EAST,.05);
        long valve=world.place(2,64,0,Kind.VALVE,Direction.EAST);
        long inside=world.place(3,64,0,Kind.PIPE,Direction.EAST,.05);
        long tank=world.place(4,64,0,Kind.RESERVOIR,Direction.EAST);
        return new long[]{generator,first,valve,inside,tank};
    }
    private static Set<Long> islandOf(EventPathWorld world,long id) {
        for(var s:world.coordinator.snapshots()) {
            var ids=new HashSet<Long>();for(var n:s.graph().reservoirs())ids.add(n.id());
            if(ids.contains(id))return ids;
        }
        return Set.of();
    }
    private static PassiveNetwork.Inventory inventory(EventPathWorld world,long id) {
        for(var s:world.coordinator.snapshots())for(var n:s.graph().reservoirs())if(n.id()==id)return n.inventory();
        throw new AssertionError("vessel "+id+" has no island");
    }
    private static WorldTopologyLedger.Edit held(EventPathWorld world,long id,long unit) {
        var r=world.registry.registrations().get(id);
        return new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(r.device().withSuspendedBy(unit),r.spec(),r.revision()+1));
    }

    @Test void aRunningColumnsPortSplitsTheLineAndAStopJoinsItAgainWithEveryVesselAsItWas() {
        var world=new EventPathWorld();var ids=line(world);long generator=ids[0],valve=ids[2],inside=ids[3],tank=ids[4];
        world.runTo(400);
        assertTrue(islandOf(world,generator).contains(tank),"one line before the start");
        var before=inventory(world,tank);
        assertTrue(Arrays.stream(before.moles()).sum()>0,"the generator charged the tank");
        // Start: the column holds the inside pipe and the tank; its feed port, a void at 1.5 bar, stands inside the valve.
        long unit=world.ledger.reserve(1);long port=world.ledger.nextIdentity();int m=world.model.componentCount();
        var at=new PhysicalFluidTopology.Position(EventPathWorld.DIM,3,64,0,PhysicalFluidTopology.PORT_LANE);
        var feed=PhysicalFluidTopology.Device.builder(port,at,Kind.VOID,Direction.WEST,world.registry.registrations().get(valve).device().geometry(),new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(at,Direction.WEST,PassiveNetwork.PhasePort.BULK))).build();
        var setpoints=new Setpoints(1,1,320,1,0,new double[0],new double[0],new double[0]);
        world.ledger.column(new ColumnUnit(unit,new PhysicalFluidTopology.Position(EventPathWorld.DIM,4,70,0),true,setpoints,
                List.of(new ColumnUnit.Station(Port.FEED,0,port,valve,Account.empty(m))),ColumnUnit.Totals.empty(m)));
        world.registry.submit(List.of(held(world,inside,unit),held(world,tank,unit),
                new WorldTopologyLedger.Edit(port,new WorldTopologyLedger.Registration(feed,new FluidDeviceSpec(1,330,150000,EventPathWorld.nitrogen().composition()),0))),port+1,null);
        world.runTo(800);
        var running=islandOf(world,generator);
        assertTrue(running.contains(port)&&!running.contains(tank),"the port ends the generator's line: "+running);
        assertEquals(Set.of(tank),islandOf(world,tank),"the held tank stands alone");
        assertTrue(inventory(world,tank).sameContents(before),"the held tank keeps what it held, bit for bit");
        // Stop: the held devices are released and the port leaves.
        var release=new ArrayList<WorldTopologyLedger.Edit>();
        for(long id:new long[]{inside,tank}){var r=world.registry.registrations().get(id);release.add(new WorldTopologyLedger.Edit(id,new WorldTopologyLedger.Registration(r.device().withSuspendedBy(0),r.spec(),r.revision()+1)));}
        release.add(new WorldTopologyLedger.Edit(port,null));
        world.registry.submit(release,world.ledger.nextIdentity(),null);
        world.runTo(820);
        assertTrue(islandOf(world,generator).contains(tank),"one line again after the stop");
        assertTrue(inventory(world,tank).sameContents(before),"the tank comes back with what it held");
        world.assertKeptUp("after the stop");
    }

    private static double pressure(EventPathWorld world,long id) {
        for(var s:world.coordinator.snapshots())for(var n:s.graph().reservoirs())if(n.id()==id)return n.state().pressure();
        throw new AssertionError("vessel "+id+" has no island");
    }
    private static double moles(EventPathWorld world,long id){return Arrays.stream(inventory(world,id).moles()).sum();}
    /**
     * A column's gas space (batch 2026-12-25-amine-absorption, ABSORBER_GAS_SIDE_PLAN.md section 5): one closed vessel stands inside its two gas valves, so the gas passes it from
     * line to line in one island. A stop holds it alone with its gas and joins the line again through what the column held; the next start finds it as it was,
     * in the size it now has; a column that leaves takes it along.
     */
    @Test void aColumnsGasSpacePassesTheGasAndKeepsItWhileItIsStopped() {
        var world=new EventPathWorld();var ids=line(world);long generator=ids[0],valve=ids[2],inside=ids[3],tank=ids[4];
        long out=world.place(5,64,0,Kind.PIPE,Direction.EAST,.05),second=world.place(6,64,0,Kind.VALVE,Direction.EAST),after=world.place(7,64,0,Kind.PIPE,Direction.EAST,.05),far=world.place(8,64,0,Kind.RESERVOIR,Direction.EAST);
        world.runTo(100);
        java.util.function.BiFunction<Integer,Direction,FluidWorldAuthority.PortSpot> spot=(x,to)->new FluidWorldAuthority.PortSpot(x==3?Port.FEED:Port.OFF_GAS,0,x==3?valve:second,new PhysicalFluidTopology.Position(EventPathWorld.DIM,x,64,0),to,101325,298.15);
        var g=world.registry.registrations().get(valve).device().geometry();var nitrogen=EventPathWorld.nitrogen().composition();int m=world.model.componentCount();
        long unit=world.ledger.reserve(1),vessel=world.ledger.nextIdentity();
        var stations=List.of(new ColumnUnit.Station(Port.FEED,0,0,valve,Account.empty(m)),new ColumnUnit.Station(Port.OFF_GAS,0,0,second,Account.empty(m)));
        var column=new ColumnUnit(unit,new PhysicalFluidTopology.Position(EventPathWorld.DIM,4,70,0),true,new Setpoints(1,1,320,1,0,new double[0],new double[0],new double[0]),stations,ColumnUnit.Totals.empty(m)).withVessel(vessel);
        world.ledger.column(column);
        world.registry.submit(List.of(held(world,inside,unit),held(world,tank,unit),held(world,out,unit),new WorldTopologyLedger.Edit(vessel,FluidWorldAuthority.gasSpace(vessel,new FluidWorldAuthority.GasSpace(2,1,null),spot.apply(3,Direction.WEST),spot.apply(5,Direction.EAST),g,nitrogen,null))),vessel+1,null);
        world.runTo(200);var before=inventory(world,tank);double had=moles(world,far);world.runTo(1000);
        var running=islandOf(world,generator);
        assertTrue(running.contains(vessel)&&running.contains(far)&&!running.contains(tank),"one island over the vessel: "+running);
        assertTrue(inventory(world,tank).sameContents(before),"what the column holds stands apart");
        assertEquals(3e5,pressure(world,vessel),.02e5,"it fills with its line");assertTrue(moles(world,far)>had+1,"and passes the gas on");
        // Stop.
        var operation=new ColumnOperation(world.ledger,world.registry,world.coordinator,world.model);
        operation.stop(unit,false,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));
        world.runTo(1020);
        var kept=inventory(world,vessel);
        assertEquals(Set.of(vessel),islandOf(world,vessel),"held, it joins nothing");
        assertTrue(islandOf(world,generator).containsAll(Set.of(tank,far)),"the line goes through what the column held again");
        world.runTo(1400);assertTrue(inventory(world,vessel).sameContents(kept),"and it keeps its gas");
        // A start in a larger shell.
        world.ledger.column(world.ledger.column(unit).withStations(true,stations));
        world.registry.submit(List.of(held(world,inside,unit),held(world,tank,unit),held(world,out,unit),new WorldTopologyLedger.Edit(vessel,FluidWorldAuthority.gasSpace(vessel,new FluidWorldAuthority.GasSpace(3,1,null),spot.apply(3,Direction.WEST),spot.apply(5,Direction.EAST),g,nitrogen,world.registry.registrations().get(vessel)))),world.ledger.nextIdentity(),null);
        world.runTo(1401);
        assertEquals(3,inventory(world,vessel).volume(),0);assertTrue(islandOf(world,generator).contains(vessel));
        world.runTo(2200);assertEquals(3e5,pressure(world,vessel),.02e5);
        // The column is dismantled.
        operation.stop(unit,true,edits->world.registry.submit(edits,world.ledger.nextIdentity(),null));world.runTo(2220);
        assertFalse(world.registry.registrations().containsKey(vessel));assertTrue(islandOf(world,generator).contains(tank));
        world.assertKeptUp("after the column left");
    }
    /** A gas space stands on the port lane with its gas nozzle at its node and its top nozzle at another cell; only it is held there. */
    @Test void aGasSpaceHasItsTwoNozzles() {
        var cell=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,64,0,PhysicalFluidTopology.PORT_LANE);var top=new PhysicalFluidTopology.Position(EventPathWorld.DIM,0,70,0,PhysicalFluidTopology.PORT_LANE);
        var g=new com.wormzjl.icheme.science.fluid.network.PipeResistance.Geometry(1,.1,4.5e-5,0);
        java.util.function.BiFunction<PhysicalFluidTopology.Position,PassiveNetwork.PhasePort,PhysicalFluidTopology.Device> build=(at,phase)->PhysicalFluidTopology.Device.builder(9,cell,Kind.RESERVOIR,Direction.WEST,g,new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(cell,Direction.WEST,PassiveNetwork.PhasePort.BULK),new PhysicalFluidTopology.Port(at,Direction.EAST,phase))).build();
        var space=build.apply(top,PassiveNetwork.PhasePort.VAPOR);
        assertTrue(space.gasSpace()&&space.port()&&space.withHeld(true).held());assertEquals(Set.of(cell,top),space.cells());
        assertThrows(IllegalArgumentException.class,()->build.apply(cell,PassiveNetwork.PhasePort.VAPOR));assertThrows(IllegalArgumentException.class,()->build.apply(top,PassiveNetwork.PhasePort.BULK));
        assertThrows(IllegalArgumentException.class,()->build.apply(top.withLane(0),PassiveNetwork.PhasePort.VAPOR));
    }
}
