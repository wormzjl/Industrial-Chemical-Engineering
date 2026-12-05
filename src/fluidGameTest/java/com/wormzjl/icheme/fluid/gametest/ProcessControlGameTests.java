package com.wormzjl.icheme.fluid.gametest;

import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.InstrumentHosts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.Positions;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class ProcessControlGameTests {
    private ProcessControlGameTests(){}
    @GameTest(template = "empty", timeoutTicks = 80, batch = "accessory-install")
    public static void aVerticalDrumTakesALevelMeterWithItsTopPipeConnected(GameTestHelper helper) {
        var level = helper.getLevel();
        var world = FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var origin = helper.absolutePos(new BlockPos(4, 2, 4));
        var shape = EquipmentShape.drum(3, 3, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 0);
        EquipmentStructure.place(level, origin, shape, Paint.DEFAULT, shape.sizeY());
        var top = ShapeRasterizer.ports(shape).stream().filter(port -> port.dy() == 1).findFirst().orElseThrow();
        var pipe = origin.offset(top.cell().x() + top.dx(), top.cell().y() + top.dy(), top.cell().z() + top.dz());
        var pipeState = ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING, Direction.UP);
        int faces = world.placedFaces(Positions.of(level, pipe), TopologyCompiler.Kind.PIPE, PhysicalFluidTopology.Direction.UP);
        level.setBlock(pipe, FluidDeviceBlock.withFaces(pipeState, faces), Block.UPDATE_ALL);
        helper.assertTrue(level.getBlockState(pipe).getValue(FluidDeviceBlock.connection(Direction.DOWN)),
                "The test pipe must connect to the drum's top nozzle");

        var node = ShapeRasterizer.fluidCell(shape);
        var host = InstrumentHosts.at(level, origin.offset(node.x(), node.y(), node.z()));
        var mount = Sensor.mounts(host, Sensor.Kind.LEVEL).getFirst();
        helper.assertTrue(BlockPos.betweenClosedStream(mount.bounds()).anyMatch(pipe::equals),
                "The top pipe must occupy a cell crossed by the level meter's preview");
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "LevelMeterFitter"));
        player.setGameMode(GameType.SURVIVAL);
        var meters = new ItemStack(ModItems.DIGITAL_LEVEL_METER.get(), 2);
        player.setItemInHand(InteractionHand.MAIN_HAND, meters);
        var eye = mount.centre().add(mount.normal().scale(1.6));
        player.moveTo(eye.x, eye.y - player.getEyeHeight(), eye.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, mount.centre());
        meters.getItem().use(level, player, InteractionHand.MAIN_HAND);

        var fitted = world.instruments().sensors(host.identity());
        helper.assertTrue(fitted.size() == 1 && fitted.getFirst().kind() == Sensor.Kind.LEVEL
                        && fitted.getFirst().key().mount().equals(mount.id()),
                "The digital level meter did not install beside the top pipe");
        helper.assertTrue(meters.getCount() == 1, "Installing the meter should consume one item");
        meters.getItem().use(level, player, InteractionHand.MAIN_HAND);
        helper.assertTrue(world.instruments().sensors(host.identity()).equals(fitted) && meters.getCount() == 1,
                "A second meter must not replace the first or consume an item");
        helper.assertTrue(level.getBlockState(pipe).is(ModBlocks.FLUID_PIPE.get())
                        && level.getBlockState(pipe).getValue(FluidDeviceBlock.connection(Direction.DOWN)),
                "Installing the level meter changed the top pipe connection");
        helper.succeed();
    }
    @GameTest(template="empty",timeoutTicks=80,batch="sensor-socket")
    public static void removingTheLastPipeSensorRetiresItsSocketButKeepsTheCable(GameTestHelper helper){
        var level=helper.getLevel();var world=FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var pos=helper.absolutePos(new BlockPos(1,2,1));
        level.setBlock(pos,ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING,Direction.WEST),3);
        var pipe=(FluidDeviceBlockEntity)level.getBlockEntity(pos);
        var host=com.wormzjl.icheme.runtime.instrument.InstrumentHosts.at(level,pos);
        var sensor=new com.wormzjl.icheme.runtime.instrument.Sensor.Installed(new Instrument.Key(host.identity(),"pipe_north"),java.util.UUID.randomUUID(),1,com.wormzjl.icheme.runtime.instrument.Sensor.Kind.PRESSURE);
        pipe.instruments().sensors(java.util.List.of(sensor));world.controls().bind(host);
        var port=pipe.instruments().dataPort();helper.assertTrue(port!=null,"Sensor has no data connector");
        var cable=new com.wormzjl.icheme.runtime.control.DataBus.Cable(new com.wormzjl.icheme.runtime.control.DataBus.Site(port.dimension(),port.cell(),0),
                new com.wormzjl.icheme.science.equipment.ConduitGeometry.Key(0,0).connect(port.face().ordinal(),port.u(),port.v()),0,java.util.Map.of(port.face(),port.id()));
        world.controls().cable(cable);
        pipe.instruments().sensors(java.util.List.of());world.controls().bind(host);
        helper.assertTrue(pipe.instruments().dataPort()==null,"Removed sensor left a floating connector");
        helper.assertTrue(pipe.instruments().sensorIds().isEmpty(),"Removed sensor left a displayed ID");
        helper.assertTrue(world.controls().facts().port(port.id())==null,"Removed connector remains registered on the bus");
        helper.assertTrue(world.controls().facts().cable(cable.site()).equals(cable),"Removing a sensor changed the built cable");
        helper.assertTrue(world.controls().facts().sensorId(sensor.instance())!=null,"Historical sensor identity was lost");
        helper.assertTrue(!pipe.getUpdateTag(level.registryAccess()).contains("DataPort"),"Client update retained the removed connector");
        world.controls().bind(host);helper.assertTrue(pipe.instruments().dataPort()==null,"Rebinding recreated the orphan connector");
        world.controls().removeCable(cable.site());level.removeBlock(pos,false);helper.succeed();
    }
    /** The registered modular valve must survive both projected and committed geometry refreshes, with its direction. */
    @GameTest(template="empty",timeoutTicks=1000,batch="fluid-modular-valve")
    public static void modularValveKeepsItsFittingAcrossGeometryRefresh(GameTestHelper helper){
        var level=helper.getLevel();var world=FluidWorldAuthority.find(level.getServer()).orElseThrow();var pos=helper.absolutePos(BlockPos.ZERO);
        level.setBlock(pos,ModBlocks.FLUID_PIPE.get().defaultBlockState().setValue(FluidDeviceBlock.FACING,Direction.WEST),3);
        var entity=(FluidDeviceBlockEntity)level.getBlockEntity(pos);long id=entity.fluidIdentity(),start=world.onlineTick();
        helper.assertTrue(world.installPipePressureValve(id,PhysicalFluidTopology.Direction.EAST),"The valve was not queued");
        world.instruments().legacyInstalled(id,Instrument.Type.PRESSURE_VALVE);
        helper.assertTrue(entity.instruments().dataPort()!=null,"A bare actuator must keep its own data connector without a sensor");
        entity.refreshGeometry(entity.bore(),true);
        helper.assertTrue(FluidDeviceBlock.hasPressureValve(level.getBlockState(pos)),"Projected modular valve lost its physical fitting");
        helper.assertTrue(level.getBlockState(pos).getValue(FluidDeviceBlock.FACING)==Direction.EAST,"Projected valve lost its forward direction");
        boolean[] removed={false};
        helper.succeedWhen(()->{
            if(!removed[0]){
                helper.assertTrue(world.onlineTick()>=start+200,"Waiting for scheduled commits and publication");
                helper.assertTrue(world.committedDevice(id).orElseThrow().control() instanceof FlowControl.ControlValve,"The modular valve was not committed");
                entity.refreshGeometry(entity.bore(),true);
                helper.assertTrue(FluidDeviceBlock.hasPressureValve(level.getBlockState(pos)),"Committed modular valve lost its physical fitting");
                helper.assertTrue(level.getBlockState(pos).getValue(FluidDeviceBlock.FACING)==Direction.EAST,"Committed valve lost its forward direction");
                level.removeBlock(pos,false);removed[0]=true;
            }
            helper.assertTrue(!world.registrations().containsKey(id),"Waiting for cleanup");
        });
    }
}
