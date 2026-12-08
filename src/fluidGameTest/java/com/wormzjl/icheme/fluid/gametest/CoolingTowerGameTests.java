package com.wormzjl.icheme.fluid.gametest;

import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.equipment.*;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** One placed bank is one conserved open basin, with independent inlet port roles. */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class CoolingTowerGameTests {
    private CoolingTowerGameTests() {}
    @GameTest(template="empty",timeoutTicks=400,batch="cooling-tower")
    public static void parallelCellsRegisterAsOneEmptyOpenBasin(GameTestHelper helper){
        var shape=EquipmentShape.unit(EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER,8,2,EquipmentShape.Heading.NORTH,0).withTowerBank(new TowerBank(2,1));
        var origin=helper.absolutePos(new BlockPos(1,1,1));var level=helper.getLevel();
        EquipmentStructure.place(level,origin,shape,Paint.DEFAULT,shape.sizeY());
        var cell=ShapeRasterizer.fluidCell(shape);var node=origin.offset(cell.x(),cell.y(),cell.z());
        var position=new PhysicalFluidTopology.Position(level.dimension().location().toString(),node.getX(),node.getY(),node.getZ());
        var world=FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var unit=new java.util.HashSet<Long>();var pipes=new java.util.ArrayList<Long>();
        helper.startSequence().thenWaitUntil(()->{
            var registration=world.at(position).orElseThrow();
            helper.assertTrue(registration.spec().open(),"The basin is open to the atmosphere");
            helper.assertTrue(registration.spec().tower().cells()==2,"Both parallel cells share this basin");
            helper.assertTrue(registration.spec().volume()==128,"Capacity comes from both cell footprints");
            // Two bank nozzles and the inside contacts of the unit's inner ports (WP7): its makeup and blowdown nozzles are its hidden ports'.
            helper.assertTrue(registration.device().ports().size()==4,"Two bank nozzles and two inside contacts");
            var devices=world.towerDevices(registration.device().id());
            helper.assertTrue(devices.size()==5,"The basin and its four hidden ports: "+devices);
            unit.addAll(devices);
            helper.assertTrue(registration.device().ports().stream().anyMatch(p->p.port()==PassiveNetwork.PhasePort.SPRAY),"Hot return is an atmospheric spray inlet");
        })
        // One line from the blowdown nozzle to the makeup nozzle joins the two outer ports, off the basin (WP7: the join, not the
        // block's presence; a dead-end pipe belongs to no island). It runs one row out from the wall, clear of the outlet's
        // nozzle between them. The inner pair stand in the basin's island.
        .thenExecute(()->{
            var nozzles=shape.nozzles();var outs=new java.util.ArrayList<BlockPos>();net.minecraft.core.Direction out=null;
            for(var port:ShapeRasterizer.ports(shape)){
                var role=nozzles.get(port.nozzle()).role();
                if(role!=EquipmentShape.Role.WATER&&role!=EquipmentShape.Role.BLOWDOWN)continue;
                outs.add(origin.offset(port.cell().x()+port.dx(),port.cell().y()+port.dy(),port.cell().z()+port.dz()));
                out=net.minecraft.core.Direction.fromDelta(port.dx(),port.dy(),port.dz());
            }
            helper.assertTrue(outs.size()==2&&out!=null,"Two unit nozzles: "+outs.size());
            BlockPos a=outs.get(0),b=outs.get(1);var run=net.minecraft.core.Direction.getNearest(Integer.signum(b.getX()-a.getX()),Integer.signum(b.getY()-a.getY()),Integer.signum(b.getZ()-a.getZ()));
            helper.assertTrue(b.subtract(a).distManhattan(BlockPos.ZERO)==Math.abs(b.get(run.getAxis())-a.get(run.getAxis())),"The nozzles share a wall row");
            var cells=new java.util.ArrayList<BlockPos>();cells.add(a);
            for(var c=a.relative(out);;c=c.relative(run)){cells.add(c);if(c.equals(b.relative(out)))break;}
            cells.add(b);
            for(var c:cells)pipes.add(world.place(new PhysicalFluidTopology.Position(level.dimension().location().toString(),c.getX(),c.getY(),c.getZ()),
                    com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,PhysicalFluidTopology.Direction.valueOf((c.equals(a)||c.equals(b)?out:run).name())).device().id());
        })
        .thenWaitUntil(()->{
            long basin=world.at(position).orElseThrow().device().id();Long basinIsland=world.islandOf(basin);
            helper.assertTrue(basinIsland!=null,"The basin is on an island");
            long inner=unit.stream().filter(id->id!=basin&&basinIsland.equals(world.islandOf(id))).count();
            helper.assertTrue(inner==2,"The makeup's generator and the blowdown's void stand in the basin's island: "+inner);
            Long line=world.islandOf(pipes.getFirst());
            helper.assertTrue(line!=null&&!line.equals(basinIsland),"The line is an island off the basin's "+basinIsland+": "+line);
            for(long pipe:pipes)helper.assertTrue(line.equals(world.islandOf(pipe)),"Every pipe of the line in one island: "+pipe+"@"+world.islandOf(pipe));
            long outer=unit.stream().filter(id->id!=basin&&line.equals(world.islandOf(id))).count();
            helper.assertTrue(outer==2,"The line joins the makeup's void and the blowdown's generator: "+outer+"; the unit's islands "+unit.stream().map(id->id+"@"+world.islandOf(id)).toList());
        })
        .thenExecute(()->{for(long pipe:pipes)world.remove(pipe);})
        // The bank leaves with its registration: GameTest areas are not cleared between batches, and a later test needs a
        // world with no registration (FluidHarnessGameTests' cleanup check; the basin stayed as a live island before).
        .thenExecute(()->EquipmentTestCleanup.remove(level,node))
        .thenWaitUntil(()->helper.assertTrue(world.at(position).isEmpty(),"Waiting for the basin's registration to leave"))
        .thenWaitUntil(()->helper.assertTrue(unit.stream().noneMatch(world.registrations()::containsKey),"Waiting for the hidden ports to leave with it"))
        .thenSucceed();
    }
}
