package com.wormzjl.icheme.fluid.gametest;

import com.google.gson.Gson;
import com.mojang.authlib.GameProfile;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.registry.ModBlocks;
import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.material.MaterialRuntime;
import com.wormzjl.icheme.world.inventory.FluidDeviceMenu;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.*;

/**
 * Engine-owned presentation in the real server: opening replays the last published snapshot when available,
 * and new state arrives on the island bucket; a queued edit is answered on the following bucket, tick
 * for tick; a certified island's status line arrives the same way; and identity binding on a chunk load carries
 * no view. The observations are the engine's own delivery log for each menu and the block entity's view.
 */
@GameTestHolder("icheme_fluid_test")
@PrefixGameTestTemplate(false)
public final class FluidPresentationGameTests {
    private FluidPresentationGameTests() {}
    private static ServerPlayer player(GameTestHelper helper,String name,BlockPos near) {
        var player=FakePlayerFactory.get(helper.getLevel(),new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)),name));
        player.setGameMode(GameType.CREATIVE);player.setPos(near.getX()+1.5,near.getY(),near.getZ()+.5);return player;
    }
    private static FluidDeviceMenu open(ServerPlayer player,BlockPos pos,long identity,int id){var menu=new FluidDeviceMenu(id,player.getInventory(),pos,identity,false);player.containerMenu=menu;return menu;}
    private static void close(ServerPlayer player,FluidDeviceMenu menu){menu.removed(player);player.containerMenu=player.inventoryMenu;}
    private static long identity(GameTestHelper helper,BlockPos pos){return ((FluidDeviceBlockEntity)helper.getLevel().getBlockEntity(pos)).fluidIdentity();}
    /** Waits until the removal events of a test's devices have applied, so no accounting from this test lands in another. */
    private static void assertCleaned(GameTestHelper helper,FluidWorldAuthority world,long... ids) {
        var active=world.capture().world().active();for(long id:ids)helper.assertTrue(!active.containsKey(id),"Waiting for topology cleanup");
    }
    /** The first bucket tick strictly after {@code tick} for a bucket key. */
    private static long nextBucket(long tick,long key){return tick+1+Math.floorMod(key-(tick+1),(long)FluidPresentation.BUCKET_TICKS);}

    /**
     * A never-published device waits for its first bucket. A second opening between buckets replays
     * that cached snapshot immediately, then receives live-only updates at the unchanged deadlines.
     */
    @GameTest(template="empty",timeoutTicks=2000,batch="fluid-presentation-open")
    public static void aMenuOpeningReplaysCachedDataThenFollowsItsIslandsBucket(GameTestHelper helper) {
        var level=helper.getLevel();var world=FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var pos=helper.absolutePos(new BlockPos(0,1,0));level.setBlock(pos,ModBlocks.FLUID_RESERVOIR.get().defaultBlockState(),3);long id=identity(helper,pos);
        var first=player(helper,"PresentationOpenA",pos);var second=player(helper,"PresentationOpenB",pos);
        var a=open(first,pos,id,61);long openedA=world.onlineTick();
        helper.assertTrue(!world.replayOnOpen(a),"A new device has no published snapshot yet");
        helper.assertTrue(world.deliveries(a).isEmpty(),"New state arrived before its first bucket");
        FluidDeviceMenu[] b={null};long[] at={-1,-1};String[] failure={null};
        helper.onEachTick(()->{
            if(failure[0]!=null)helper.fail(failure[0]);
            long now=world.onlineTick();long key=world.presentationKey(id);
            if(at[0]<0) {
                var delivered=world.deliveries(a);if(delivered.isEmpty())return;
                var d=delivered.getFirst();at[0]=d.tick();
                if(d.tick()!=nextBucket(openedA,key)||!d.withStatic()||d.viewOnlineTick()!=d.tick())failure[0]="First delivery "+d+" is not the static and live payload of the first bucket after "+openedA+" for key "+key;
                return;
            }
            if(b[0]==null) {
                if(now<at[0]+30)return;
                close(first,a);helper.assertTrue(world.deliveries(a).isEmpty(),"A closed menu stays subscribed");
                b[0]=open(second,pos,id,62);at[1]=now;
                if(!world.replayOnOpen(b[0]))failure[0]="The second menu did not replay its published snapshot";
                if(!world.deliveries(b[0]).isEmpty())failure[0]="Cached replay was logged as new scheduled state";
                return;
            }
            var delivered=world.deliveries(b[0]);long bucket=nextBucket(at[1],key);
            if(now<bucket&&!delivered.isEmpty())failure[0]="Delivered at "+delivered.getFirst().tick()+" before the bucket "+bucket;
            if(now>=bucket&&!delivered.isEmpty()) {
                var d=delivered.getFirst();
                if(d.tick()!=bucket||d.withStatic()||d.viewOnlineTick()!=bucket)failure[0]="The second menu's first delivery "+d+" is not the bucket "+bucket;
            }
        });
        boolean[] removed={false};
        helper.succeedWhen(()->{
            if(!removed[0]) {
                helper.assertTrue(b[0]!=null&&world.deliveries(b[0]).size()>=2,"Waiting for the second menu's second bucket");
                var delivered=world.deliveries(b[0]);
                helper.assertTrue(delivered.get(1).tick()==delivered.get(0).tick()+FluidPresentation.BUCKET_TICKS&&!delivered.get(1).withStatic(),"The second bucket is not a live-only delivery 100 ticks later: "+delivered);
                close(second,b[0]);level.removeBlock(pos,false);removed[0]=true;
            }
            assertCleaned(helper,world,id);
        });
    }

    @GameTest(template="empty",timeoutTicks=2000,batch="vessel-overview-replay")
    public static void aPlacedDrumPublishesItsNozzlesBeforeTheMenuReplaysThem(GameTestHelper helper) {
        var level=helper.getLevel();
        var world=FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var origin=helper.absolutePos(new BlockPos(4,1,4));
        var shape=EquipmentShape.drum(3,3,EquipmentShape.Orientation.VERTICAL,EquipmentShape.Heading.NORTH,0);
        EquipmentStructure.place(level,origin,shape,Paint.DEFAULT,Integer.MAX_VALUE);
        var nodeCell=ShapeRasterizer.fluidCell(shape);
        var node=origin.offset(nodeCell.x(),nodeCell.y(),nodeCell.z());
        var entity=(EquipmentShellBlockEntity)level.getBlockEntity(node);
        long id=entity.fluidIdentity();
        var ports=ShapeRasterizer.ports(shape);
        var top=ports.stream().max(Comparator.comparingInt(ShapeRasterizer.Port::dy)).orElseThrow();
        var face=Direction.fromDelta(top.dx(),top.dy(),top.dz());
        var nozzle=origin.offset(top.cell().x(),top.cell().y(),top.cell().z());
        var pipe=nozzle.relative(face);
        var source=pipe.relative(face);
        level.setBlock(source,ModBlocks.FLUID_GENERATOR.get().defaultBlockState(),3);
        long sourceId=identity(helper,source);
        var nitrogen=FluidDeviceSpec.nitrogen(MaterialRuntime.active()).composition();
        TankCharge.run(world,sourceId,new FluidDeviceSpec(1,298.15,200000,nitrogen));
        level.setBlock(pipe,ModBlocks.FLUID_PIPE.get().defaultBlockState(),3);
        long pipeId=identity(helper,pipe);
        var player=player(helper,"VesselOverviewReplay",node);
        var early=open(player,node,id,91);
        helper.assertTrue(!world.replayOnOpen(early),"A newly placed drum already had published data");
        close(player,early);

        helper.startSequence().thenWaitUntil(()->{
            var view=entity.lastView();
            helper.assertTrue(view!=null&&view.tank()!=null&&view.tank().nozzles().stream().anyMatch(n->n.entering()!=null),
                    "Waiting for the published drum inlet stream");
        }).thenExecute(()->{
            var published=entity.lastView();
            var nozzles=published.tank().nozzles();
            helper.assertTrue(nozzles.size()==ports.size(),"A registered physical nozzle is missing");
            var cell=new PhysicalFluidTopology.Position(level.dimension().location().toString(),nozzle.getX(),nozzle.getY(),nozzle.getZ());
            var inlet=nozzles.stream().filter(n->n.cell().equals(cell)&&n.face().name().equals(face.name())).findFirst().orElseThrow();
            helper.assertTrue(inlet.connected()&&inlet.sampled()&&inlet.entering()!=null&&inlet.leaving()==null,
                    "The accepted inlet stream was assigned to the wrong nozzle or direction");
            helper.assertTrue(nozzles.stream().filter(n->n!=inlet).noneMatch(FluidView.VesselNozzle::sampled),
                    "An unpiped nozzle acquired an accepted sample");
            var menu=open(player,node,id,92);
            helper.assertTrue(world.replayOnOpen(menu),"Opening did not replay the cached nozzle view");
            helper.assertTrue(world.deliveries(menu).isEmpty()&&entity.lastView()==published,"Opening triggered a scheduled publication");
            close(player,menu);
            level.removeBlock(pipe,false);
            level.removeBlock(source,false);
            var controller=ShapeRasterizer.layout(shape).controller();
            EquipmentTestCleanup.remove(level,origin.offset(controller.x(),controller.y(),controller.z()));
        }).thenWaitUntil(()->assertCleaned(helper,world,id,sourceId,pipeId)).thenSucceed();
    }

    /** A change and an invalid form each carry their own scheduled outcome. */
    @GameTest(template="empty",timeoutTicks=2000,batch="fluid-presentation-edit")
    public static void aQueuedEditIsAcknowledgedOnTheFollowingBucket(GameTestHelper helper) {
        var level=helper.getLevel();var world=FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var pos=helper.absolutePos(new BlockPos(0,1,0));
        level.setBlock(pos,ModBlocks.FLUID_PIPE.get().defaultBlockState(),3);
        long id=identity(helper,pos);
        var player=player(helper,"PresentationEdit",pos);
        var menu=open(player,pos,id,71);
        helper.startSequence()
            .thenWaitUntil(()->helper.assertTrue(!world.deliveries(menu).isEmpty(),"Waiting for the initial publication"))
            .thenExecute(()->{
                var initial=world.registrations().get(id);
                var c=FluidNetwork.Controls.from(initial);
                String json=new Gson().toJson(new FluidNetwork.Controls(c.temperature(),c.pressure(),.04,c.roughness(),c.volumeFlow(),c.maximumAddedPressure(),c.composition()));
                int before=world.deliveries(menu).size();
                FluidNetwork.edit(new FluidNetwork.EditPayload(71,pos,id,initial.revision(),1,json),player);
                FluidNetwork.edit(new FluidNetwork.EditPayload(71,pos,id,initial.revision(),2,"{}"),player);
                helper.assertTrue(world.registrations().get(id).equals(initial),"An edit applied on the packet path");
                helper.assertTrue(world.deliveries(menu).size()==before,"The edit handler delivered a reply");
            })
            .thenWaitUntil(()->{
                var replies=world.deliveries(menu).stream().flatMap(d->d.replies().stream()).toList();
                helper.assertTrue(replies.stream().anyMatch(r->r.command()==1&&r.state()==FluidPresentation.ReplyState.APPLIED),"Waiting for the applied command's reply");
                helper.assertTrue(replies.stream().anyMatch(r->r.command()==2&&r.state()==FluidPresentation.ReplyState.REFUSED),"Waiting for the refused command's reply");
            })
            .thenExecute(()->{
                var key=world.presentationKey(id);
                for(var d:world.deliveries(menu))if(!d.replies().isEmpty())
                    helper.assertTrue(d.tick()%FluidPresentation.BUCKET_TICKS==key%FluidPresentation.BUCKET_TICKS,"Reply delivered outside the device's publication bucket: "+d);
                helper.assertTrue(world.registrations().get(id).device().geometry().diameter()==.04,"Invalid form changed the applied diameter");
                close(player,menu);level.removeBlock(pos,false);
            })
            .thenWaitUntil(()->assertCleaned(helper,world,id))
            .thenSucceed();
    }

    /** The certificate's no-flow and replaying status lines reach an open menu with its island's bucket once the island certifies. */
    @GameTest(template="empty",timeoutTicks=12000,batch="fluid-presentation-status")
    public static void aCertifiedIslandsStatusLineArrivesWithItsBucket(GameTestHelper helper) {
        var level=helper.getLevel();var world=FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var tank=helper.absolutePos(new BlockPos(0,1,0));
        level.setBlock(tank,ModBlocks.FLUID_RESERVOIR.get().defaultBlockState(),3);long tankId=identity(helper,tank);
        // A nitrogen line from 1.5 bar to the atmosphere: steady through-flow.
        var source=helper.absolutePos(new BlockPos(0,1,2));var line=new ArrayList<BlockPos>(List.of(source));
        level.setBlock(source,ModBlocks.FLUID_GENERATOR.get().defaultBlockState(),3);
        for(int x=1;x<=3;x++){var p=source.east(x);level.setBlock(p,ModBlocks.FLUID_PIPE.get().defaultBlockState(),3);line.add(p);}
        var sink=source.east(4);level.setBlock(sink,ModBlocks.FLUID_VOID.get().defaultBlockState(),3);line.add(sink);
        long generator=identity(helper,source);var record=world.registrations().get(generator);var nitrogen=FluidDeviceSpec.nitrogen(com.wormzjl.icheme.science.material.MaterialRuntime.active());
        TankCharge.run(world,generator,new FluidDeviceSpec(1,298.15,150000,nitrogen.composition()));
        var restPlayer=player(helper,"PresentationRest",tank);var steadyPlayer=player(helper,"PresentationSteady",source);
        var rest=open(restPlayer,tank,tankId,81);var steady=open(steadyPlayer,source,generator,82);
        String[] failure={null};
        helper.onEachTick(()->{
            if(failure[0]!=null)helper.fail(failure[0]);
            for(var menu:List.of(rest,steady)){long key=world.presentationKey(menu.identity());
                for(var d:world.deliveries(menu))if(d.tick()%FluidPresentation.BUCKET_TICKS!=key%FluidPresentation.BUCKET_TICKS&&d.tick()>world.onlineTick()-FluidPresentation.BUCKET_TICKS)failure[0]="Delivery off its bucket: "+d+" key "+key;}
        });
        boolean[] removed={false};var lineIds=line.stream().mapToLong(p->identity(helper,p)).toArray();
        helper.succeedWhen(()->{
            if(removed[0]){assertCleaned(helper,world,tankId);assertCleaned(helper,world,lineIds);return;}
            // The lone tank is placed, so it holds nothing (decision D54): its line reads "EMPTY: holds nothing / STEADY: ...".
            var resting=world.deliveries(rest).stream().filter(d->d.status().startsWith("EMPTY: holds nothing / STEADY: no flow since")).findFirst();
            var replaying=world.deliveries(steady).stream().filter(d->d.status().startsWith("STEADY: replaying")&&d.status().contains("kg/s since")&&d.status().contains(", next check at")).findFirst();
            helper.assertTrue(resting.isPresent(),"Waiting for no flow on the lone tank's menu: "+world.deliveries(rest).stream().map(FluidPresentation.Delivery::status).reduce((x,y)->y).orElse("none"));
            helper.assertTrue(replaying.isPresent(),"Waiting for STEADY on the line's menu: "+world.deliveries(steady).stream().map(FluidPresentation.Delivery::status).reduce((x,y)->y).orElse("none"));
            // A certified island's view is previewed at its bucket (it materialises nothing): no lag.
            helper.assertTrue(resting.get().viewCommittedTick()==resting.get().tick(),"The resting view lags: "+resting.get());
            close(restPlayer,rest);close(steadyPlayer,steady);level.removeBlock(tank,false);for(var p:line)level.removeBlock(p,false);removed[0]=true;
            helper.assertTrue(false,"Waiting for topology cleanup");
        });
    }

    /**
     * Identity binding on a chunk load is not an update: the loaded block entity carries its identity and its drawn state
     * and nothing else, no view is built or handed over at the load, and the view arrives with the island's next bucket.
     * The load's marking is a queued server task (49e57860, batch 2026-10-23-fluid-format-reset: a load event may fire
     * before the chunk is visible), and the block entity's onLoad runs on the next level tick, so the mark is read on the
     * next tick. Both arrive after the flush of the tick the reload happened in: a GameTest ticks inside tickChildren,
     * before ServerTickEvent.Post advances the online tick and flushes its bucket. The bucket is therefore the first
     * after the tick the mark is read; counted from the reload's tick, a device whose bucket is the next tick (1 in 100)
     * failed with "No view at the bucket" (batch 2026-11-03-save-corruption, MERGE_REVIEW.md).
     */
    @GameTest(template="empty",timeoutTicks=3000,batch="fluid-presentation-load")
    public static void identityBindingOnAChunkLoadCarriesNoViewData(GameTestHelper helper) {
        var level=helper.getLevel();var world=FluidWorldAuthority.find(level.getServer()).orElseThrow();
        var origin=helper.absolutePos(BlockPos.ZERO);var pos=new BlockPos(((origin.getX()>>4)+112)*16+8,80,(origin.getZ()>>4)*16+8);
        var chunk=new net.minecraft.world.level.ChunkPos(pos);level.setChunkForced(chunk.x,chunk.z,true);level.setBlock(pos,ModBlocks.FLUID_RESERVOIR.get().defaultBlockState(),3);
        long id=((FluidDeviceBlockEntity)level.getBlockEntity(pos)).fluidIdentity();level.setChunkForced(chunk.x,chunk.z,false);
        long[] loadedAt={-1},markedAt={-1};String[] failure={null};boolean[] removed={false};
        helper.onEachTick(()->{
            if(failure[0]!=null)helper.fail(failure[0]);
            if(removed[0])return;
            if(loadedAt[0]<0) {
                if(level.hasChunkAt(pos))return;
                // Reload with a ticket: the block entity loads with its saved identity and only marks itself.
                level.setChunkForced(chunk.x,chunk.z,true);level.getChunk(pos);loadedAt[0]=world.onlineTick();
                var entity=(FluidDeviceBlockEntity)level.getBlockEntity(pos);
                if(entity.fluidIdentity()!=id)failure[0]=(failure[0]==null?"":failure[0]+" | ")+"The reload changed the identity";
                if(entity.lastView()!=null)failure[0]=(failure[0]==null?"":failure[0]+" | ")+"A view was present at the load";
                var tag=entity.getUpdateTag(level.registryAccess());
                // The identity and the drawn state, static like a block state: the bore and faces (batch
                // 2026-10-15-custom-equipment-rendering) and the pipe's accessories (batch 2026-10-24-gauge-accessories); no view data.
                if(!tag.getAllKeys().equals(Set.of("FluidIdentity","Bore","Faces","AccessoryRevision","Instruments","Sensors","SensorIds")))failure[0]=(failure[0]==null?"":failure[0]+" | ")+"The binding update carries more than the identity and the drawn state: "+tag;
                return;
            }
            var entity=(FluidDeviceBlockEntity)level.getBlockEntity(pos);
            if(markedAt[0]<0){markedAt[0]=world.onlineTick();if(!world.viewDirty(id)&&entity.lastView()==null)failure[0]="The load did not mark the device for its bucket";}
            long bucket=nextBucket(markedAt[0],world.presentationKey(id));
            if(world.onlineTick()<bucket&&entity.lastView()!=null)failure[0]="A view arrived at "+entity.lastView().onlineTick()+" before the bucket "+bucket;
            if(world.onlineTick()>=bucket&&(entity.lastView()==null||entity.lastView().onlineTick()!=bucket))failure[0]="No view at the bucket "+bucket+": "+entity.lastView();
        });
        helper.succeedWhen(()->{
            if(!removed[0]) {
                helper.assertTrue(loadedAt[0]>=0,"Waiting for the chunk to unload and reload");
                var entity=(FluidDeviceBlockEntity)level.getBlockEntity(pos);
                helper.assertTrue(entity.lastView()!=null,"Waiting for the bucket");
                level.removeBlock(pos,false);removed[0]=true;
            }
            assertCleaned(helper,world,id);level.setChunkForced(chunk.x,chunk.z,false);
        });
    }
}
