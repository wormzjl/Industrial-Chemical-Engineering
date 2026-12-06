package com.wormzjl.icheme.runtime.instrument;

import com.wormzjl.icheme.registry.ModItems;
import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.network.FluidNetwork;
import com.wormzjl.icheme.runtime.power.PowerNetwork;
import com.wormzjl.icheme.world.item.*;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

/** Server-thread attachment authority. Static attachment transactions commit immediately; live readings and hydraulic edits retain the engine schedule. */
public final class InstrumentService {
    private final MinecraftServer server;
    private final FluidWorldAuthority world;
    private final Store store;
    private final Map<UUID,ItemStack> exactStacks=new HashMap<>();
    private final Map<UUID,Set<FluidNetwork.InstrumentTarget>> watchers=new HashMap<>();
    private final Map<UUID,Sensor.Reading> sensorSamples=new HashMap<>();
    /** Each composition sensor's partial volume cache and last Analyser card (brief 12): state, never saved. */
    private final Map<UUID,PartialVolumes.Cache> partials=new HashMap<>();
    private final Map<UUID,CompositionCard> cards=new HashMap<>();
    private final Map<UUID,Instrument.Sample> samples=new HashMap<>();

    /** {@code store} is the overworld's, opened by {@link Store#open} before the fluid authority starts anything. */
    public InstrumentService(MinecraftServer server,FluidWorldAuthority world,Store store){this.server=server;this.world=world;this.store=store;}
    /**
     * Whether {@code host} carries an accessory or has one on its way: a pipe fitting, a sensor, a gauge or a pending
     * install. The store is the fact (registry first), so a fitting counts even where its block no longer draws it.
     */
    public boolean occupied(long host){return store.legacy(host)!=null||store.relief(host)!=null||!store.sensors(host).isEmpty()||!store.host(host).isEmpty()||store.pending().stream().anyMatch(p->p.key().host()==host&&p.install());}
    public boolean observes(long host){return watchers.values().stream().anyMatch(set->set.stream().anyMatch(t->t.key().host()==host));}
    public void request(ServerPlayer player,InteractionHand hand,boolean remove){
        if(remove&&requestSensorRemoval(player,hand))return;
        if(player.isSpectator()||!player.mayBuild())return;
        var held=player.getItemInHand(hand);
        GaugeSettings.Kind kind=held.getItem() instanceof GaugeItem g?g.kind():null;
        var vessel=held.is(ModItems.LIQUID_LEVEL_GAUGE.get())?Instrument.Type.LEVEL_GAUGE:held.is(ModItems.GAS_BLANKETING_VALVE.get())?Instrument.Type.BLANKET_VALVE:held.is(ModItems.PRESSURE_SAFETY_VALVE.get())?Instrument.Type.SAFETY_VALVE:null;
        boolean levelGauge=vessel!=null;
        if(!remove&&kind==null&&!levelGauge||remove&&!held.is(ModItems.ACCESSORY_WRENCH.get()))return;
        double reach=player.blockInteractionRange();var hosts=InstrumentHosts.nearby(player.level(),player.getEyePosition(),8);
        var selected=levelGauge?null:InstrumentHosts.select(hosts,player.getEyePosition(),player.getLookAngle(),reach,kind,remove);
        if(!remove&&kind!=null){var pipeHit=InstrumentHosts.pipeSelection(player,kind);if(pipeHit!=null)selected=pipeHit;}
        // A click on a vessel installs at its place out of reach too: its gauge place nearest the click, its fitting's place.
        if(!remove&&kind!=null&&selected==null)selected=InstrumentHosts.clickedMount(player,kind);
        var fitting=levelGauge||remove?InstrumentHosts.selectFitting(hosts,player.getEyePosition(),player.getLookAngle(),reach,remove,vessel):null;
        if(!remove&&levelGauge&&fitting==null)fitting=InstrumentHosts.clickedFitting(player,vessel);
        if(selected!=null&&fitting!=null&&fitting.distance()<selected.distance())selected=null;
        InstrumentHosts.Host host;String mount;UUID instance;Instrument.Type type;GaugeSettings settings=null;
        if(selected!=null){
            host=selected.host();mount=selected.mount().id();
            if(remove){var installed=store.get(new Instrument.Key(host.identity(),mount));if(installed==null)return;instance=installed.instance();type=installed.settings().kind()==GaugeSettings.Kind.PRESSURE?Instrument.Type.PRESSURE:Instrument.Type.TEMPERATURE;}
            else{if(host.occupied(selected.mount())||host.pipe()&&occupied(host.identity()))return;settings=held.get(ModItems.GAUGE_SETTINGS.get());if(settings==null||settings.kind()!=kind)return;instance=UUID.randomUUID();type=kind==GaugeSettings.Kind.PRESSURE?Instrument.Type.PRESSURE:Instrument.Type.TEMPERATURE;}
        }else if(fitting!=null){
            host=fitting.host();mount=fitting.mount().id();
            if(!(remove?InstrumentHosts.reachable(player,host,fitting.mount()):InstrumentHosts.installable(player,host,fitting.mount())))return;
            boolean relief=fitting.mount() instanceof InstrumentHosts.ReliefValve;
            if(remove){var old=relief?store.relief(host.identity()):store.legacy(host.identity());if(old==null)return;instance=old.instance();type=old.type();}
            else{
                // A pipe's safety valve is its only fitting (plan section 5); a drum's stands beside its other fitting.
                if((relief?store.relief(host.identity())!=null||host.pipe()&&occupied(host.identity()):store.legacy(host.identity())!=null)||InstrumentHosts.typeOf(fitting.mount())!=vessel)return;
                instance=UUID.randomUUID();type=vessel;
            }
        }else return;
        if(!permission(player,host,held))return;
        var pending=new Store.Pending(UUID.randomUUID(),player.getUUID(),new Instrument.Key(host.identity(),mount),instance,store.revision(host.identity()),!remove,type,settings,player.level().dimension().location().toString(),host.entity().getBlockPos().asLong(),player.getInventory().selected,hand==InteractionHand.OFF_HAND);
        if(store.queue(pending)){exactStacks.put(pending.request(),held);commit(player,player.serverLevel(),pending);store.finish(pending.request());exactStacks.remove(pending.request());}
    }
    private static boolean permission(ServerPlayer player,InstrumentHosts.Host host,ItemStack held){var pos=host.entity().getBlockPos();return player.mayBuild()&&!player.isSpectator()&&player.serverLevel().mayInteract(player,pos)&&player.mayUseItemAt(pos,Direction.UP,held);}
    public void tick(long tick){if(store.nextDue()==0)store.nextDue(tick+100);if(tick<store.nextDue())return;store.nextDue(tick+100);recoverInvalidSensors();for(var p:store.pending()){var player=server.getPlayerList().getPlayer(p.player());if(player==null)continue;var level=level(p.dimension());if(level==null||!level.hasChunkAt(BlockPos.of(p.position())))continue;commit(player,level,p);store.finish(p.request());exactStacks.remove(p.request());}for(var i:store.installed()){var h=world.instrumentHost(i.key().host());if(h==null)continue;var m=h.mount(i.key().mount());if(m==null||!m.kinds().contains(i.settings().kind())||h.pipe()&&InstrumentHosts.legacy(h.entity().getBlockState())!=null){var removed=store.remove(i.key(),i.instance());if(removed!=null){refund(null,h.entity().getLevel(),h.entity().getBlockPos(),item(removed));samples.remove(i.instance());sync(h);}}}prune();}
    private void commit(ServerPlayer player,ServerLevel level,Store.Pending p){var host=InstrumentHosts.at(level,BlockPos.of(p.position()));if(host==null||host.identity()!=p.key().host()||player.serverLevel()!=level||store.revision(host.identity())!=p.expectedRevision())return;var hand=p.offhand()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;var held=player.getItemInHand(hand);if(!permission(player,host,held))return;if(!p.offhand()&&player.getInventory().selected!=p.slot()||exactStacks.containsKey(p.request())&&held!=exactStacks.get(p.request()))return;
        BlockPos valveHost = null, valvePipe = null;
        if(p.type().vessel()){
            // A safety valve to fit has its outlet toward the player (owner: "outlet should face the user when placed").
            var mount=p.type()==Instrument.Type.SAFETY_VALVE&&p.install()?InstrumentHosts.ReliefValve.of(host,InstrumentHosts.toward(player.getLookAngle())):InstrumentHosts.vesselFitting(host,p.type());
            if(mount==null||!mount.id().equals(p.key().mount())||!(p.install()?InstrumentHosts.installable(player,host,mount):InstrumentHosts.reachable(player,host,mount)))return;
            boolean relief=p.type()==Instrument.Type.SAFETY_VALVE;
            if(p.install()){
                if(!held.is(item(p.type()).getItem())||relief&&host.pipe()&&(InstrumentHosts.legacy(host.entity().getBlockState())!=null||!store.host(host.identity()).isEmpty()||!store.sensors(host.identity()).isEmpty())||store.installFitting(p)==null)return;
                // A gas blanketing valve's inlet becomes the drum's blanket gas port, one queued registry edit; a drum that refuses it keeps no valve.
                if(mount instanceof InstrumentHosts.BlanketValve valve&&!world.blanketValve(host.identity(),valve.port())){store.removeLegacy(host.identity(),p.instance());return;}
                // A safety valve's outlet becomes the drum's relief port, or on a pipe its outlet face, one queued registry edit.
                if(mount instanceof InstrumentHosts.ReliefValve valve&&!(host.pipe()?world.pipeRelief(host.identity(),valve.face()):world.reliefValve(host.identity(),valve.port()))){store.removeRelief(host.identity(),p.instance());return;}
                if(!player.isCreative())held.shrink(1);
            }else{
                var old=relief?store.relief(host.identity()):store.legacy(host.identity());
                if(!held.is(ModItems.ACCESSORY_WRENCH.get())||old==null||old.type()!=p.type()||!old.instance().equals(p.instance()))return;
                var recovered=relief?store.removeRelief(host.identity(),p.instance()):store.removeLegacy(host.identity(),p.instance());if(recovered==null)return;
                if(recovered.type()==Instrument.Type.BLANKET_VALVE)world.blanketValve(host.identity(),null);
                if(recovered.type()==Instrument.Type.SAFETY_VALVE){if(host.pipe())world.pipeRelief(host.identity(),null);else world.reliefValve(host.identity(),null);}
                refund(player,level,host.entity().getBlockPos(),item(recovered));
            }
            if (mount instanceof InstrumentHosts.ReliefValve valve) {
                if (host.pipe()) {
                    valveHost = host.entity().getBlockPos();
                    valvePipe = valveHost.relative(Direction.valueOf(valve.face().name()));
                } else {
                    valvePipe = valvePipe(valve.port());
                }
            } else if (mount instanceof InstrumentHosts.BlanketValve valve) {
                valvePipe = valvePipe(valve.port());
            }
        }else{
            var mount=host.mount(p.key().mount());
            if(p.install()){if((!(held.getItem() instanceof GaugeItem gauge)||gauge.kind()!=p.settings().kind())||!p.settings().equals(held.get(ModItems.GAUGE_SETTINGS.get()))||mount==null||host.occupied(mount)||!mount.kinds().contains(p.settings().kind())||host.pipe()&&!store.host(host.identity()).isEmpty()||!(host.pipe()?InstrumentHosts.pipeReachable(player,host)&&!InstrumentHosts.obstructed(level,host,mount):InstrumentHosts.installable(player,host,mount)))return;if(store.install(p)==null)return;if(!player.isCreative())held.shrink(1);}
            else {if(!held.is(ModItems.ACCESSORY_WRENCH.get()))return;if(p.type()==Instrument.Type.PRESSURE||p.type()==Instrument.Type.TEMPERATURE){if(mount==null||!InstrumentHosts.reachable(player,host,mount))return;var removed=store.remove(p.key(),p.instance());if(removed==null)return;refund(player,level,host.entity().getBlockPos(),item(removed));samples.remove(removed.instance());}else{if(InstrumentHosts.legacy(host.entity().getBlockState())!=p.type()||!(host.entity() instanceof com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity pipe)||InstrumentHosts.PipeAccessory.of(pipe)==null||!InstrumentHosts.reachable(player,host,InstrumentHosts.PipeAccessory.of(pipe))||store.legacy(host.identity())==null||!store.legacy(host.identity()).instance().equals(p.instance())||!world.removePipeAccessory(host.identity(),plateLoss(store.legacy(host.identity()))))return;var recovered=store.removeLegacy(host.identity(),p.instance());if(recovered==null)return;recoverSensors(host.identity(),player,level,host.entity().getBlockPos(),true);clearLegacy(host);refund(player,level,host.entity().getBlockPos(),item(recovered));}}
        }
        sync(host);
        refreshValvePipe(level,valveHost);
        refreshValvePipe(level,valvePipe);
        world.markViewDirty(host.identity());player.inventoryMenu.broadcastChanges();
    }

    private static BlockPos valvePipe(PhysicalFluidTopology.Port port) {
        return InstrumentHosts.block(port).relative(Direction.valueOf(port.face().name()));
    }

    private static void refreshValvePipe(ServerLevel level, BlockPos position) {
        if (position == null || !level.hasChunkAt(position)
                || !(level.getBlockEntity(position) instanceof FluidDeviceBlockEntity pipe))
            return;
        pipe.refreshGeometry(pipe.bore(), false);
    }
    public void requestSensor(ServerPlayer player,InteractionHand hand,Sensor.Kind kind){
        if(player.isSpectator()||!player.mayBuild())return;
        var hosts=InstrumentHosts.nearby(player.level(),player.getEyePosition(),8);
        InstrumentHosts.Host chosen=null;Instrument.Mount mount=null;double nearest=player.blockInteractionRange();
        var eye=player.getEyePosition();var end=eye.add(player.getLookAngle().scale(nearest));
        for(var host:hosts)for(var m:Sensor.mounts(host,kind)){var hit=m.bounds().clip(eye,end);if(hit.isPresent()&&hit.get().distanceTo(eye)<=nearest){chosen=host;mount=m;nearest=hit.get().distanceTo(eye);}}
        if(player.pick(player.blockInteractionRange(),0,false) instanceof net.minecraft.world.phys.BlockHitResult hit&&hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK){
            var host=InstrumentHosts.at(player.level(),hit.getBlockPos());
            if(host!=null&&(chosen==null||host.pipe()&&chosen.identity()==host.identity())){
                var mounts=Sensor.mounts(host,kind);
                if(!mounts.isEmpty()){
                    chosen=host;
                    var toward=eye.subtract(hit.getBlockPos().getCenter());
                    mount=host.pipe()?mounts.stream().max(Comparator.comparingDouble(m->m.normal().dot(toward))).orElseThrow():mounts.stream().min(Comparator.comparingDouble(m->m.centre().distanceToSqr(eye))).orElseThrow();
                }
            }
        }
        if(chosen==null||mount==null){sensorNotice(player,"unsupported");return;}
        if(!permission(player,chosen,player.getItemInHand(hand)))return;
        boolean pipeTap=chosen.pipe()&&mount.id().startsWith("pipe_");
        if(!InstrumentHosts.aimed(player,chosen,mount)){sensorNotice(player,"reach");return;}
        var key=new Instrument.Key(chosen.identity(),mount.id());
        if(store.sensor(key)!=null||store.get(key)!=null||pipeTap&&occupied(chosen.identity())){sensorNotice(player,"occupied");return;}
        if(InstrumentHosts.obstructed(player.level(),chosen,mount)){sensorNotice(player,"blocked");return;}
        changeSensor(player,hand,chosen,mount,kind,false);
    }
    private boolean requestSensorRemoval(ServerPlayer player,InteractionHand hand){
        if(!player.getItemInHand(hand).is(ModItems.ACCESSORY_WRENCH.get())||player.isSpectator()||!player.mayBuild())return false;
        double reach=player.blockInteractionRange();var eye=player.getEyePosition();var end=eye.add(player.getLookAngle().scale(reach));
        for(var host:InstrumentHosts.nearby(player.level(),eye,8))for(var sensor:store.sensors(host.identity()))for(var mount:Sensor.mounts(host,sensor.kind())){
            if(!mount.id().equals(sensor.key().mount())||mount.bounds().clip(eye,end).isEmpty()||!InstrumentHosts.reachable(player,host,mount))continue;
            changeSensor(player,hand,host,mount,sensor.kind(),true);return true;
        }
        return false;
    }
    /**
     * The player's choice of composition sensor {@code instance}'s channels at {@code key} (brief 6), the server action its
     * page calls: checked as {@link #requestSensor} checks an install (permission, reach, the host's revision
     * {@code expectedRevision}), committed at once (a static attachment fact), the host rebound so the control inputs follow.
     * The readings follow on the engine's schedule. False where it is refused.
     */
    public boolean channels(ServerPlayer player,Instrument.Key key,UUID instance,long expectedRevision,List<Sensor.Channel> channels){
        return channelsAnswer(player,key,instance,expectedRevision,channels)==null;
    }
    /**
     * Why a composition sensor's channels edit is refused (brief 12), checked as an install, the key of its words: a reader
     * ({@code reader}), a sensor changed or gone, or a stale revision ({@code changed}), channels that do not make a valid set
     * ({@code invalid}: a fifth, one twice), a host out of reach ({@code reach}); null where it was committed.
     */
    static String channelsRefusal(boolean mayBuild,Sensor.Installed sensor,UUID instance,long expectedRevision,long revision,List<Sensor.Channel> channels){
        if(!mayBuild)return "message.icheme.sensor.channels.reader";
        if(sensor==null||!sensor.instance().equals(instance)||sensor.kind()!=Sensor.Kind.COMPOSITION||revision!=expectedRevision)return "message.icheme.sensor.channels.changed";
        if(channels.size()>Sensor.CHANNELS||new HashSet<>(channels).size()!=channels.size())return "message.icheme.sensor.channels.invalid";
        return null;
    }
    /** {@link #channels}, its answer the key of why it was refused ({@link #channelsRefusal}), null where committed. */
    public String channelsAnswer(ServerPlayer player,Instrument.Key key,UUID instance,long expectedRevision,List<Sensor.Channel> channels){
        var sensor=store.sensor(key);
        var refusal=channelsRefusal(!player.isSpectator()&&player.mayBuild(),sensor,instance,expectedRevision,store.revision(key.host()),channels);
        if(refusal!=null)return refusal;
        var host=world.instrumentHost(key.host());if(host==null||host.entity().getLevel()!=player.level())return "message.icheme.sensor.channels.reach";
        var mount=Sensor.mounts(host,sensor.kind()).stream().filter(m->m.id().equals(key.mount())).findFirst().orElse(null);
        if(mount==null||!permission(player,host,ItemStack.EMPTY))return "message.icheme.sensor.channels.reach";
        boolean pipeTap=host.pipe()&&mount.id().startsWith("pipe_");
        if(!InstrumentHosts.reachable(player,host,mount)&&!InstrumentHosts.clickedVessel(player,host)
                &&!(pipeTap&&InstrumentHosts.pipeReachable(player,host)))return "message.icheme.sensor.channels.reach";
        Sensor.Installed value;
        try{value=store.channels(key,instance,channels);}catch(IllegalArgumentException refused){return "message.icheme.sensor.channels.invalid";}
        if(value==null)return "message.icheme.sensor.channels.changed";
        for(var old:sensor.channels())if(!value.channels().contains(old))sensorSamples.remove(old.tag(instance));
        sync(host);
        return null;
    }
    /**
     * The Analyser cards of {@code host}'s composition sensors (brief 12), read off {@code view} as their channels are; null
     * where the host has none, so a device without one carries nothing more.
     */
    public List<CompositionCard> cards(long host,FluidView view){
        List<CompositionCard> out=null;
        for(var s:store.sensors(host)){
            if(s.kind()!=Sensor.Kind.COMPOSITION)continue;
            if(out==null){out=new ArrayList<>();}
            var id=world.controls().facts().sensorId(s.instance());
            var readBy=world.controls().tagReaders();
            var by=new ArrayList<List<String>>();var plotted=new ArrayList<List<String>>();
            for(var c:s.channels()){var tag=c.tag(s.instance());by.add(readBy.getOrDefault(tag,List.of()));plotted.add(world.controls().plottedOn(tag));}
            var card=CompositionCard.of(s,store.revision(host),id==null?"":id.label(),by,plotted,view,world.instrumentPipeReading(host),world.model(),world.components(),
                    partials.computeIfAbsent(s.instance(),k->new PartialVolumes.Cache()),cards.get(s.instance()));
            cards.put(s.instance(),card);out.add(card);
        }
        return out==null?null:List.copyOf(out);
    }
    /** Forgets sensor {@code s}'s last readings: its own and its channels'. */
    private void forgetSamples(Sensor.Installed s){partials.remove(s.instance());cards.remove(s.instance());sensorSamples.remove(s.instance());for(var c:s.channels())sensorSamples.remove(c.tag(s.instance()));}
    private static void sensorNotice(ServerPlayer player,String reason){player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.icheme.sensor."+reason),true);}
    /** Physical attachment is immediate; the resulting process edits still enter the engine's queues. */
    private void changeSensor(ServerPlayer player,InteractionHand hand,InstrumentHosts.Host host,Instrument.Mount mount,Sensor.Kind kind,boolean remove){
        var held=player.getItemInHand(hand);
        if(held.isEmpty()||!permission(player,host,held))return;
        var key=new Instrument.Key(host.identity(),mount.id());
        var old=store.sensor(key);Sensor.Installed value;
        if(remove){
            if(!held.is(ModItems.ACCESSORY_WRENCH.get())||old==null)return;
            value=store.removeSensor(key,old.instance());if(value==null)return;
            forgetSamples(value);refund(player,player.serverLevel(),host.entity().getBlockPos(),sensorItem(value.kind()));
        }else{
            if(!(held.getItem() instanceof SensorItem item)||item.kind()!=kind)return;
            value=store.installSensor(key,UUID.randomUUID(),kind,store.revision(host.identity()));
            if(value==null){sensorNotice(player,"occupied");return;}
            if(!player.isCreative())held.shrink(1);
        }
        // Fitting a sensor writes no law: the player selects a valve's sensor on its screen (ValveSignal). Removing one frees the laws that selected it.
        if(remove)release(host.identity(),value.instance());
        if(kind==Sensor.Kind.FLOW){world.flowmeter(host.identity(),!remove);metered(host);}
        // A speed pickup binds or frees its turbine's governor valve through a queued shaft event.
        if(kind==Sensor.Kind.SPEED)governor(host.identity(),remove?null:value.instance());
        sync(host);world.markViewDirty(host.identity());player.inventoryMenu.broadcastChanges();
        sensorNotice(player,remove?"removed":"installed");
    }
    private void editSensorValve(WorldTopologyLedger.Registration record,com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve control){
        var d=record.device();world.edit(d.id(),record.revision(),d.withControl(control),record.spec());
    }
    /**
     * Sensor {@code instance}, on {@code host}, is gone: each control valve that selected it, the host itself or one its data
     * cables reach, loses its sensor by a queued edit and stands open (ValveSignal.released). A valve the cables no longer
     * reach keeps its law and has no signal (ValveSignal.linked).
     */
    private void release(long host,UUID instance){
        var reached=new java.util.TreeSet<Long>(world.controls().connectedHosts(host));reached.add(host);
        for(long id:reached){var record=world.registrations().get(id);
            if(record!=null&&record.device().control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve law){var next=com.wormzjl.icheme.runtime.control.ValveSignal.released(law,instance);if(next!=null)editSensorValve(record,next);}}
    }
    private void recoverSensors(long host,ServerPlayer player,Level level,BlockPos position,boolean drop){for(var sensor:store.sensors(host))if(store.removeSensor(sensor.key(),sensor.instance())!=null){forgetSamples(sensor);release(host,sensor.instance());if(sensor.kind()==Sensor.Kind.FLOW)world.forgetFlowmeter(host);if(sensor.kind()==Sensor.Kind.SPEED)governor(host,null);if(drop)refund(player,level,position,sensorItem(sensor.kind()));}}
    /** Queues turbine {@code host}'s governor binding (W3): {@code sensor} installed, or null removed. */
    private void governor(long host,UUID sensor){world.shafts().queue(new ShaftTrains.Governor(host,sensor));}
    /** The sensors installed on {@code host}: what a control valve's screen lists from it (ValveSignal.choices). */
    public List<Sensor.Installed> sensors(long host){return store.sensors(host);}
    /** The speed pickup installed on turbine {@code host}, or null (W3). */
    public UUID speedSensor(long host){for(var s:store.sensors(host))if(s.kind()==Sensor.Kind.SPEED)return s.instance();return null;}
    private void recoverInvalidSensors(){for(var sensor:store.allSensors()){
        var host=world.instrumentHost(sensor.key().host());if(host==null)continue;
        if(Sensor.mounts(host,sensor.kind()).stream().anyMatch(m->m.id().equals(sensor.key().mount())))continue;
        if(store.removeSensor(sensor.key(),sensor.instance())!=null){forgetSamples(sensor);release(host.identity(),sensor.instance());if(sensor.kind()==Sensor.Kind.FLOW){world.flowmeter(host.identity(),false);metered(host);}if(sensor.kind()==Sensor.Kind.SPEED)governor(host.identity(),null);refund(null,host.entity().getLevel(),host.entity().getBlockPos(),sensorItem(sensor.kind()));sync(host);world.markViewDirty(host.identity());}
    }}
    public static ItemStack sensorItem(Sensor.Kind kind){return new ItemStack(switch(kind){case PRESSURE->ModItems.PRESSURE_PROBE.get();case TEMPERATURE->ModItems.TEMPERATURE_PROBE.get();case FLOW->ModItems.FLOWMETER.get();case LEVEL->ModItems.DIGITAL_LEVEL_METER.get();case SPEED->ModItems.SPEED_SENSOR.get();case COMPOSITION->ModItems.COMPOSITION_SENSOR.get();case ALARM,ANALYSER,POWER->throw new IllegalArgumentException("An alarm, an analyser or a power is an equipment channel");});}
    /** The readings of {@code host}'s sensors; a host with none reads nothing, not even its pipe (code base review R1). */
    public List<Sensor.Reading> sensorReadings(long host,FluidView view){var sensors=store.sensors(host);if(sensors.isEmpty())return List.of();var pipe=world.instrumentPipeReading(host);
        // A body level counts one dense fluid by its liquid-like weight on the server's own state (P2, DenseReadings).
        double dense=view.tank()!=null&&sensors.stream().anyMatch(s->s.kind()==Sensor.Kind.LEVEL)?world.denseWeight(host):Double.NaN;
        var out=new ArrayList<Sensor.Reading>();
        for(var s:sensors){
            // A composition sensor gives one reading a channel, each by its channel's tag (brief 6): a read of committed state.
            if(s.kind()==Sensor.Kind.COMPOSITION){for(var reading:Sensor.readComposition(s,view,pipe,sensorSamples,world.model(),world.components(),partials.computeIfAbsent(s.instance(),k->new PartialVolumes.Cache()))){sensorSamples.put(reading.instance(),reading);out.add(reading);}continue;}
            var reading=s.kind()==Sensor.Kind.SPEED?speedReading(s,view):Sensor.read(s,view,pipe,sensorSamples.get(s.instance()),dense);sensorSamples.put(s.instance(),reading);out.add(reading);
        }
        return List.copyOf(out);}
    /** A speed pickup reads its turbine's shaft speed, rpm, as the trains last decided it (W3): a read of engine state. */
    private Sensor.Reading speedReading(Sensor.Installed s,FluidView view){double rpm=world.shafts().speed(s.key().host());
        return new Sensor.Reading(s.instance(),s.kind(),s.key().mount(),Double.isFinite(rpm)?rpm:0,0,0,view.committedTick(),Double.isFinite(rpm)?Instrument.Availability.AVAILABLE:Instrument.Availability.UNAVAILABLE);}
    private ServerLevel level(String name){return server.getLevel(ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,ResourceLocation.parse(name)));}
    /** A flowmeter installed or removed (W8): an assembly whose walk read that pipe reverts, as for a fitting. */
    private static void metered(InstrumentHosts.Host host){if(host.entity().getLevel() instanceof net.minecraft.server.level.ServerLevel level)com.wormzjl.icheme.runtime.assembly.AssemblyService.metered(level,host.entity().getBlockPos());}
    private void sync(InstrumentHosts.Host host){host.metadata().sensors(store.sensors(host.identity()));host.metadata().set(store.host(host.identity()),store.revision(host.identity()),host.pipe()?null:store.legacy(host.identity()),store.relief(host.identity()),reliefFace(host));world.controls().bind(host);host.entity().setChanged();InstrumentHosts.loaded(host.entity());var l=host.entity().getLevel();var pos=host.entity().getBlockPos();l.sendBlockUpdated(pos,host.entity().getBlockState(),host.entity().getBlockState(),Block.UPDATE_CLIENTS);}
    /** Saved registrations include unloaded valves; reconciliation queues edits without touching their chunks. */
    public void reconcileLegacyValves(){for(var record:List.copyOf(world.registrations().values()))if(record.device().control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.PressureValve legacy)editSensorValve(record,store.convertLegacyValve(record.device().id(),legacy));}
    public java.util.List<Sensor.Installed> allSensors(){return store.allSensors();}
    public void bind(InstrumentHosts.Host host){if(host==null)return;world.controls().bind(host);
        var record=world.registrations().get(host.identity());
        if(host.pipe()&&record!=null&&record.device().control() instanceof com.wormzjl.icheme.science.fluid.network.FlowControl.PressureValve legacy){
            var control=store.convertLegacyValve(host.identity(),legacy);
            editSensorValve(record,control);
        }
        if(!host.metadata().sensors().equals(store.sensors(host.identity()))||!host.metadata().installed().equals(store.host(host.identity()))||!Objects.equals(host.metadata().fitting(),host.pipe()?null:store.legacy(host.identity()))||!Objects.equals(host.metadata().relief(),store.relief(host.identity()))||host.metadata().reliefFace()!=reliefFace(host)||host.metadata().revision()!=store.revision(host.identity()))sync(host);
    }
    /** A safety valve's outlet face, as its registration holds it: a pipe's {@code FluidDeviceSpec#reliefFace}, a drum's relief port's face; null without a valve. */
    private Direction reliefFace(InstrumentHosts.Host host){
        if(store.relief(host.identity())==null)return null;
        var record=world.registrations().get(host.identity());if(record==null)return null;
        var face=host.pipe()?record.spec().reliefFace():record.device().ports().stream().filter(p->p.role()==com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.ConnectionRole.RELIEF).map(com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Port::face).findFirst().orElse(null);
        return face==null?null:Direction.valueOf(face.name());
    }
    public void recoverHost(long id){var host=world.instrumentHost(id);if(host!=null)recover(id,host.entity().getLevel(),host.entity().getBlockPos(),host.pipe()?InstrumentHosts.legacy(host.entity().getBlockState()):null,host.metadata().recoverOnBreak());}
    /** A registration that leaves with no block to stand on (a held device an operator drops): its accessories leave the store, and nothing drops. */
    public void discardHost(long id){recover(id,null,null,null,false);}
    public void recover(long id,Level level,BlockPos position,Instrument.Type legacy,boolean drop){recoverSensors(id,null,level,position,drop);for(var i:store.host(id))if(store.remove(i.key(),i.instance())!=null){if(drop)refund(null,level,position,item(i));samples.remove(i.instance());}var fitting=store.legacy(id);if(fitting!=null&&store.removeLegacy(id,fitting.instance())!=null&&drop)refund(null,level,position,item(fitting));var relief=store.relief(id);if(relief!=null&&store.removeRelief(id,relief.instance())!=null&&drop)refund(null,level,position,item(relief));forget(id);}
    public void legacyInstalled(long host,Instrument.Type type){legacyInstalled(host,type,0);}
    /** Selects a newly built package's valve-mounted flowmeter at a closed mass-flow target. */
    public UUID installLocalFlowmeter(long valve) {
        return installLocalFlowmeter(valve, 0);
    }

    /** The passage valve starts with a volume target at the line's velocity cap so it can supply the first feed reading. */
    public void installOpenLocalFlowmeter(long valve) {
        var geometry = world.registrations().get(valve).device().geometry();
        double volume = Math.min(com.wormzjl.icheme.science.fluid.network.FlowControl.Mover.MAXIMUM_VOLUME_FLOW,
                geometry.area() * world.model().maximumVelocityMetresPerSecond());
        installLocalFlowmeter(valve, volume);
    }

    private UUID installLocalFlowmeter(long valve, double initialVolume) {
        var key = new Instrument.Key(valve, "valve_sensor");
        var device = world.registrations().get(valve).device();
        var law = (com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve) device.control();
        var sensor = store.installSensor(key, UUID.randomUUID(), Sensor.Kind.FLOW, store.revision(valve));
        if (sensor == null) throw new IllegalStateException("The new valve's flowmeter mount is occupied");
        world.flowmeter(valve, true);
        var source = initialVolume > 0 ? com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.VOLUME_FLOW
                : com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.MASS_FLOW;
        var selected = com.wormzjl.icheme.runtime.control.ValveSignal.select(law, sensor.instance(), Sensor.Kind.FLOW,
                source, law.targetPressure(), 0, initialVolume > 0 ? initialVolume : law.volumeTarget());
        editSensorValve(world.registrations().get(valve), selected);
        bind(world.instrumentHost(valve));
        return sensor.instance();
    }
    /** An installed pipe fitting's record, with an orifice plate's bore ratio ({@code ratio}, else 0). */
    public void legacyInstalled(long host,Instrument.Type type,double ratio){store.installLegacy(host,type,ratio);if(type==Instrument.Type.PRESSURE_VALVE){store.modular.add(host);store.setDirty();}bind(world.instrumentHost(host));}
    /** The type of the pipe fitting the store holds for {@code host}, or null: the fact a pipe block's fitting is drawn from. */
    public Instrument.Type fitting(long host){var f=store.legacy(host);return f==null?null:f.type();}
    /** The loss coefficient fitting {@code f} adds to its pipe: an orifice plate's K, else 0. */
    private static double plateLoss(Instrument.Fitting f){return f!=null&&f.type()==Instrument.Type.ORIFICE?com.wormzjl.icheme.science.fluid.network.Orifice.loss(f.ratio()):0;}
    /** The orifice plate's bore ratio on pipe {@code host}, or 0 where it carries none. */
    public double orificeRatio(long host){var f=store.legacy(host);return f!=null&&f.type()==Instrument.Type.ORIFICE?f.ratio():0;}
    public void recoverLegacy(long host,Level level,BlockPos position){var old=store.legacy(host);if(old!=null&&store.removeLegacy(host,old.instance())!=null){refund(null,level,position,item(old));bind(world.instrumentHost(host));}}
    private static void clearLegacy(InstrumentHosts.Host host) {
        var entity = host.entity();
        var level = entity.getLevel();
        var pos = entity.getBlockPos();
        var old = entity.getBlockState();
        var state = old.setValue(FluidDeviceBlock.SIGHT_GLASS, false)
                .setValue(FluidDeviceBlock.SHUTOFF, FluidDeviceBlock.Shutoff.NONE)
                .setValue(FluidDeviceBlock.PRESSURE_CONTROL, false)
                .setValue(FluidDeviceBlock.INLINE_FILTER, false)
                .setValue(FluidDeviceBlock.INLINE_MOVER, FluidDeviceBlock.InlineMover.NONE);
        state = FluidDeviceBlock.connectedState(state, level, pos);
        if (level.setBlock(pos, state, Block.UPDATE_ALL)
                && FluidDeviceBlock.hasMover(old) && level instanceof ServerLevel serverLevel) {
            PowerNetwork.removed(serverLevel, pos);
            host.metadata().powerPort(null);
        }
        if (entity instanceof com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity pipe)
            pipe.refreshGeometry(pipe.bore(), true);
    }
    public static ItemStack item(Instrument.Installed i){var stack=item(i.settings().kind()==GaugeSettings.Kind.PRESSURE?Instrument.Type.PRESSURE:Instrument.Type.TEMPERATURE);stack.set(ModItems.GAUGE_SETTINGS.get(),i.settings());return stack;}
    public static ItemStack item(Instrument.Type type){return new ItemStack(switch(type){case LEVEL_GAUGE->ModItems.LIQUID_LEVEL_GAUGE.get();case BLANKET_VALVE->ModItems.GAS_BLANKETING_VALVE.get();case SAFETY_VALVE->ModItems.PRESSURE_SAFETY_VALVE.get();case PRESSURE->ModItems.PRESSURE_GAUGE.get();case TEMPERATURE->ModItems.TEMPERATURE_GAUGE.get();case SIGHT_GLASS->ModItems.PIPELINE_SIGHT_GLASS.get();case SHUTOFF->ModItems.PIPELINE_SHUTOFF_VALVE.get();case CHECK->ModItems.PIPELINE_CHECK_VALVE.get();case PRESSURE_VALVE->ModItems.PRESSURE_CONTROL_VALVE.get();case FILTER->ModItems.INLINE_FILTER.get();case PUMP->ModItems.FLUID_PUMP.get();case COMPRESSOR->ModItems.FLUID_COMPRESSOR.get();case ORIFICE->ModItems.ORIFICE_PLATE.get();case ACTUATED_VALVE->ModItems.AUTOMATED_SHUTOFF_VALVE.get();});}
    /** The item a fitting record refunds: an orifice plate keeps its bore ratio. */
    public static ItemStack item(Instrument.Fitting f){var stack=item(f.type());if(f.type()==Instrument.Type.ORIFICE)stack.set(ModItems.ORIFICE_SETTINGS.get(),f.ratio());return stack;}
    private static void refund(ServerPlayer player,Level level,BlockPos pos,ItemStack stack){if(player!=null){if(player.getInventory().add(stack))return;player.drop(stack,false);}else Block.popResource(level,pos,stack);}
    public void watch(ServerPlayer player,List<FluidNetwork.InstrumentTarget> add,List<FluidNetwork.InstrumentTarget> remove){var set=watchers.computeIfAbsent(player.getUUID(),k->new HashSet<>());for(var t:remove){set.remove(t);world.instrumentObservationChanged(t.key().host());}for(var t:add){if(set.size()>=64||!valid(player,t))continue;set.add(t);world.instrumentObservationChanged(t.key().host());var sample=samples.get(t.instance());if(sample!=null)FluidNetwork.sendInstrument(player,t,sample,world.onlineTick());}}
    private boolean valid(ServerPlayer p,FluidNetwork.InstrumentTarget t){var i=store.get(t.key());var host=world.instrumentHost(t.key().host());var mount=host==null?null:host.mount(t.key().mount());return i!=null&&i.instance().equals(t.instance())&&host!=null&&host.entity().getLevel()==p.serverLevel()&&host.entity().getBlockPos().equals(t.position())&&mount!=null&&mount.centre().distanceToSqr(p.position())<=128*128;}
    private void prune(){var hosts=new HashSet<Long>();for(var it=watchers.entrySet().iterator();it.hasNext();){var e=it.next();var p=server.getPlayerList().getPlayer(e.getKey());e.getValue().removeIf(t->{boolean remove=p==null||p.hasDisconnected()||!valid(p,t);if(remove)hosts.add(t.key().host());return remove;});if(e.getValue().isEmpty())it.remove();}hosts.forEach(world::instrumentObservationChanged);}
    public void forget(long id){var removed=store.host(id);removed.forEach(i->samples.remove(i.instance()));for(var set:watchers.values())set.removeIf(t->t.key().host()==id);world.instrumentObservationChanged(id);}
    public void publish(long id,FluidView view){var host=world.instrumentHost(id);if(host==null)return;bind(host);for(var i:store.host(id)){var mount=host.mount(i.key().mount());if(mount==null)continue;long tick=view.committedTick();Instrument.Sample sample;
        if(host.pipe()){var reading=world.instrumentPipeReading(id);if(i.settings().kind()==GaugeSettings.Kind.PRESSURE)sample=reading!=null&&Double.isFinite(reading.pressure())?new Instrument.Sample(reading.pressure(),tick,Instrument.Availability.AVAILABLE):Instrument.Sample.unavailable(tick);else sample=Instrument.Sample.temperature(reading!=null&&reading.flowing()&&world.onlineTick()-tick<=100?reading.temperature():null,samples.get(i.instance()),tick);}
        else if(i.settings().kind()==GaugeSettings.Kind.TEMPERATURE)sample=view.state()!=null?new Instrument.Sample(view.state().temperature(),tick,Instrument.Availability.AVAILABLE):Instrument.Sample.unavailable(tick);
        else {Double pressure=view.tank()==null?null:mount.top()?view.tank().topPressure():view.tank().bottomPressure();sample=pressure==null?Instrument.Sample.unavailable(tick):new Instrument.Sample(pressure,tick,Instrument.Availability.AVAILABLE);}
        samples.put(i.instance(),sample);var target=new FluidNetwork.InstrumentTarget(host.entity().getBlockPos(),i.key(),i.instance());for(var e:watchers.entrySet())if(e.getValue().contains(target)){var player=server.getPlayerList().getPlayer(e.getKey());if(player!=null&&valid(player,target))FluidNetwork.sendInstrument(player,target,sample,world.onlineTick());}
    }}

    /**
     * Overworld saved data {@value #DATA_NAME}: the installed instruments, the pipe fittings and the slot tombstones (facts),
     * and the accepted, uncommitted player operations with the retry deadline (state). {@link AccessoryFacts} gives the
     * records and their rules.
     */
    public static final class Store extends SavedData {
        public static final String DATA_NAME="icheme_accessories";
        public record Pending(UUID request,UUID player,Instrument.Key key,UUID instance,long expectedRevision,
                              boolean install,Instrument.Type type,GaugeSettings settings,String dimension,long position,int slot,boolean offhand) {
            public Pending{
                Objects.requireNonNull(request);Objects.requireNonNull(player);Objects.requireNonNull(key);Objects.requireNonNull(instance);Objects.requireNonNull(type);Objects.requireNonNull(dimension);
                boolean dial=type==Instrument.Type.PRESSURE||type==Instrument.Type.TEMPERATURE;
                if(expectedRevision<0||slot<0||slot>8||net.minecraft.resources.ResourceLocation.tryParse(dimension)==null||install&&dial&&settings==null)throw new IllegalArgumentException("Invalid accessory operation");
                if(install&&!dial&&!type.vessel()||settings!=null&&(!dial||(type==Instrument.Type.PRESSURE)!=(settings.kind()==GaugeSettings.Kind.PRESSURE)))throw new IllegalArgumentException("Accessory settings mismatch");
                if(dial){
                    if(key.mount().equals("tank_level")||key.mount().equals("pipe_accessory")||key.mount().startsWith("pressure_")&&type!=Instrument.Type.PRESSURE||key.mount().startsWith("temperature_")&&type!=Instrument.Type.TEMPERATURE)throw new IllegalArgumentException("Invalid dial mount");
                }else if(!key.mount().equals(Instrument.Fitting.mount(type)))throw new IllegalArgumentException("Invalid fitting mount");
            }
        }
        private long nextDue;
        public long nextDue(){return nextDue;}
        public void nextDue(long tick){if(tick<0)throw new IllegalArgumentException("Invalid accessory deadline");nextDue=tick;setDirty();}
        private final Map<Instrument.Key,Sensor.Installed> sensors=new LinkedHashMap<>();
        private final Set<Long> modular=new LinkedHashSet<>();
        Set<Long> modular(){return Set.copyOf(modular);}
        com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve convertLegacyValve(long host,com.wormzjl.icheme.science.fluid.network.FlowControl.PressureValve legacy){
            var key=new Instrument.Key(host,"valve_sensor");var sensor=sensor(key);
            if(!modular.contains(host)&&sensor==null)sensor=installSensor(key,UUID.randomUUID(),Sensor.Kind.PRESSURE,revision(host));
            modular.add(host);setDirty();
            var source=sensor!=null&&sensor.kind()==Sensor.Kind.FLOW?com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.VOLUME_FLOW:com.wormzjl.icheme.science.fluid.network.FlowControl.ValveSource.PRESSURE;
            return new com.wormzjl.icheme.science.fluid.network.FlowControl.ControlValve(source,legacy.targetPressure(),1,.01,sensor==null?null:sensor.instance(),revision(host));
        }
        public Sensor.Installed sensor(Instrument.Key key){return sensors.get(key);}
        public List<Sensor.Installed> allSensors(){return List.copyOf(sensors.values());}
        public List<Sensor.Installed> sensors(long host){var held=byHost.get(host);return held==null?List.of():List.copyOf(held);}
        /**
         * The installed sensors by host, each host's in the order of {@link #sensors} (control brief 23: a host's sensors without a
         * scan of every sensor): state kept in step with every change of {@link #sensors}, never saved.
         */
        private final Map<Long,List<Sensor.Installed>> byHost=new HashMap<>();
        /** Puts {@code value} at {@code key} in the sensors and their index: a new key last, a changed one in its place, as the map keeps them. */
        private Sensor.Installed putSensor(Instrument.Key key,Sensor.Installed value){
            var old=sensors.put(key,value);var held=byHost.computeIfAbsent(key.host(),h->new ArrayList<>());
            if(old==null)held.add(value);else for(int i=0;i<held.size();i++)if(held.get(i).key().equals(key)){held.set(i,value);break;}
            return old;
        }
        private void dropSensor(Instrument.Key key){
            if(sensors.remove(key)==null)return;var held=byHost.get(key.host());
            held.removeIf(s->s.key().equals(key));if(held.isEmpty())byHost.remove(key.host());
        }
        public Sensor.Installed installSensor(Instrument.Key key,UUID instance,Sensor.Kind kind,long expectedRevision){
            if(revision(key.host())!=expectedRevision||sensors.containsKey(key)||host(key.host()).stream().anyMatch(g->g.key().equals(key)))return null;
            var fitting=legacy(key.host());
            if(key.mount().equals("valve_sensor")?(fitting==null||fitting.type()!=Instrument.Type.PRESSURE_VALVE):
                    key.mount().startsWith("pipe_")&&(fitting!=null||reliefs.containsKey(key.host())||!host(key.host()).isEmpty()||!sensors(key.host()).isEmpty()))return null;
            long revision=Math.addExact(revision(key.host()),1);var value=new Sensor.Installed(key,instance,revision,kind);advance(key.host());putSensor(key,value);if(key.mount().equals("valve_sensor"))modular.add(key.host());setDirty();return value;
        }
        /**
         * Composition sensor {@code instance} at {@code key} reads {@code channels} (brief 6): its record replaced, at the host's
         * next revision; null where the sensor there is not that instance. Channels the record refuses throw.
         */
        public Sensor.Installed channels(Instrument.Key key,UUID instance,List<Sensor.Channel> channels){
            var old=sensors.get(key);if(old==null||!old.instance().equals(instance))return null;
            var value=new Sensor.Installed(key,instance,Math.addExact(revision(key.host()),1),old.kind(),channels);
            advance(key.host());putSensor(key,value);setDirty();return value;
        }
        public Sensor.Installed removeSensor(Instrument.Key key,UUID instance){var old=sensors.get(key);if(old==null||!old.instance().equals(instance))return null;dropSensor(key);advance(key.host());setDirty();return old;}
        private final Map<Instrument.Key,Instrument.Installed> installed=new LinkedHashMap<>();
        private final Map<Long,Instrument.Fitting> legacy=new LinkedHashMap<>();
        public Instrument.Fitting legacy(long host){return legacy.get(host);}
        /** Each host's pressure safety valve (batch 2026-11-11-gas-blanketing): beside a drum's other fitting, or a pipe's only one. */
        private final Map<Long,Instrument.Fitting> reliefs=new LinkedHashMap<>();
        public Instrument.Fitting relief(long host){return reliefs.get(host);}
        public Instrument.Fitting removeRelief(long host,UUID instance){var old=reliefs.get(host);if(old==null||!old.instance().equals(instance))return null;advance(host);reliefs.remove(host);setDirty();return old;}
        public Instrument.Fitting installLegacy(long host,Instrument.Type type){return installLegacy(host,type,0);}
        /** {@link #installLegacy(long,Instrument.Type)} with the fitting's {@code ratio}: an orifice plate's bore ratio, else 0. */
        public Instrument.Fitting installLegacy(long host,Instrument.Type type,double ratio){var held=type==Instrument.Type.SAFETY_VALVE?reliefs:legacy;var old=held.get(host);if(old!=null){if(old.type()!=type)throw new IllegalStateException("Occupied accessory slot");return old;}if(!canFit(host,type))throw new IllegalStateException("Occupied accessory host");var value=new Instrument.Fitting(new Instrument.Key(host,Instrument.Fitting.mount(type)),UUID.randomUUID(),Math.addExact(revision(host),1),type,ratio);revisions.put(host,value.revision());held.put(host,value);setDirty();return value;}
        private boolean canFit(long host,Instrument.Type type){return type.vessel()?host(host).stream().noneMatch(i->i.key().mount().startsWith("pipe_"))&&sensors(host).stream().noneMatch(i->i.key().mount().startsWith("pipe_")):host(host).isEmpty()&&sensors(host).isEmpty();}
        public Instrument.Fitting installFitting(Pending p){
            var held=p.type()==Instrument.Type.SAFETY_VALVE?reliefs:legacy;
            if(!p.equals(pending.get(p.request()))||!p.install()||!p.type().vessel()||p.expectedRevision()!=revision(p.key().host())||held.containsKey(p.key().host())||!canFit(p.key().host(),p.type()))return null;
            var value=new Instrument.Fitting(p.key(),p.instance(),advance(p.key().host()),p.type());held.put(p.key().host(),value);setDirty();return value;
        }
        public Instrument.Fitting removeLegacy(long host,UUID instance){var old=legacy.get(host);if(old==null||!old.instance().equals(instance))return null;advance(host);legacy.remove(host);setDirty();return old;}
        private final Map<Long,Long> revisions=new LinkedHashMap<>();
        private final Map<UUID,Pending> pending=new LinkedHashMap<>();
        public Collection<Instrument.Fitting> fittings(){var all=new ArrayList<>(legacy.values());all.addAll(reliefs.values());return List.copyOf(all);}
        public Collection<Instrument.Installed> installed(){return List.copyOf(installed.values());}
        public Instrument.Installed get(Instrument.Key key){return installed.get(key);}
        public List<Instrument.Installed> host(long host){return installed.values().stream().filter(i->i.key().host()==host).toList();}
        public long revision(long host){return revisions.getOrDefault(host,0L);}
        Map<Long,Long> revisions(){return Map.copyOf(revisions);}
        public List<Pending> pending(){return List.copyOf(pending.values());}
        public boolean queue(Pending p){if(pending.containsKey(p.request)||p.expectedRevision!=revision(p.key.host())||pending.size()>=4096||pending.values().stream().anyMatch(v->v.key.equals(p.key)))return false;pending.put(p.request,p);setDirty();return true;}
        public void finish(UUID request){if(pending.remove(request)!=null)setDirty();}
        public Instrument.Installed install(Pending p){if(p.type().vessel()||!p.equals(pending.get(p.request))||!p.install||revision(p.key.host())!=p.expectedRevision||installed.containsKey(p.key)||sensors.containsKey(p.key)||!sensors(p.key.host()).isEmpty()&&p.key.mount().startsWith("pipe_")||legacy.containsKey(p.key.host())&&(legacy.get(p.key.host()).type()!=Instrument.Type.LEVEL_GAUGE||p.key.mount().startsWith("pipe_"))||reliefs.containsKey(p.key.host())&&p.key.mount().startsWith("pipe_")||p.key.mount().startsWith("pipe_")&&!host(p.key.host()).isEmpty())return null;long rev=Math.addExact(revision(p.key.host()),1);var i=new Instrument.Installed(p.key,p.instance,rev,p.settings);revisions.put(p.key.host(),rev);installed.put(p.key,i);setDirty();return i;}
        public Instrument.Installed remove(Instrument.Key key,UUID instance){var old=installed.get(key);if(old==null||!old.instance().equals(instance))return null;advance(key.host());installed.remove(key);setDirty();return old;}
        public void changed(long host){advance(host);setDirty();}
        private long advance(long host){long next=Math.addExact(revision(host),1);revisions.put(host,next);return next;}
        @Override public CompoundTag save(CompoundTag t,HolderLookup.Provider provider){return save(t);}
        public CompoundTag save(CompoundTag t) {
            t.putInt("format",AccessoryFacts.SCHEMA);
            var list=new ListTag();installed.values().forEach(i->list.add(AccessoryFacts.installed(i)));t.put("installed",list);
            var fittings=new ListTag();legacy.values().forEach(f->fittings.add(AccessoryFacts.fitting(f)));reliefs.values().forEach(f->fittings.add(AccessoryFacts.fitting(f)));t.put("fittings",fittings);
            var revs=new ListTag();revisions.forEach((id,rev)->revs.add(AccessoryFacts.revision(id,rev)));t.put("revisions",revs);
            var probes=new ListTag();sensors.values().forEach(s->probes.add(Sensor.save(s)));t.put("sensors",probes);
            var converted=new ListTag();modular.forEach(id->{var v=new CompoundTag();v.putLong("host",id);converted.add(v);});t.put("modular_valves",converted);
            t.putInt("state_format",AccessoryFacts.STATE);t.putLong("next_due",nextDue);
            var events=new ListTag();pending.values().forEach(p->events.add(AccessoryFacts.pending(p)));t.put("pending",events);
            return t;
        }
        public static Store load(CompoundTag t,HolderLookup.Provider ignored){return load(t);}
        /**
         * A saved store: facts this build cannot read (another schema than the baseline, a field from a newer build, a damaged or conflicting
         * record) throw; state it cannot use (another state format, a record that does not validate) is dropped, the
         * facts kept.
         */
        public static Store load(CompoundTag t) {
            var root=new AccessoryFacts.Fields(t,"accessory store");int schema=root.i32("format");
            if(schema!=AccessoryFacts.SCHEMA)throw root.invalid("facts schema "+schema+" cannot be read: this build reads schema "+AccessoryFacts.SCHEMA+" only, "
                    +(schema>AccessoryFacts.SCHEMA?"so a newer build wrote it":"and a store below it is refused whole (start a new world)"));
            var s=new Store();
            for(var r:root.list("revisions")){var e=AccessoryFacts.revision(r);if(s.revisions.put(e.getKey(),e.getValue())!=null)throw root.invalid("two revisions of host "+e.getKey());}
            for(var v:root.list("installed")){var i=AccessoryFacts.installed(v);long host=i.key().host();
                if(i.revision()>s.revision(host)||i.key().mount().startsWith("pipe_")&&!s.host(host).isEmpty()||s.host(host).stream().anyMatch(existing->existing.key().mount().startsWith("pipe_"))||s.installed.put(i.key(),i)!=null)
                    throw root.invalid("the gauge at "+i.key()+" conflicts with its host's records");}
            for(var v:root.list("fittings")){var f=AccessoryFacts.fitting(v);long host=f.key().host();
                if(f.revision()>s.revision(host)||!s.canFit(host,f.type())||(f.type()==Instrument.Type.SAFETY_VALVE?s.reliefs:s.legacy).put(host,f)!=null)throw root.invalid("the fitting on host "+host+" conflicts with its host's records");}
            var instances=new HashSet<UUID>();s.installed.values().forEach(i->instances.add(i.instance()));s.legacy.values().forEach(i->instances.add(i.instance()));s.reliefs.values().forEach(i->{if(!instances.add(i.instance()))throw root.invalid("two fittings of one instance");});
            for(var v:root.list("sensors")){var sensor=Sensor.load(v);long host=sensor.key().host();
                var fitting=s.legacy(host);
                if(!instances.add(sensor.instance())||sensor.revision()>s.revision(host)||s.putSensor(sensor.key(),sensor)!=null||s.host(host).stream().anyMatch(g->g.key().equals(sensor.key()))||
                        sensor.key().mount().equals("valve_sensor")&&(fitting==null||fitting.type()!=Instrument.Type.PRESSURE_VALVE)||
                        sensor.key().mount().startsWith("pipe_")&&(fitting!=null||s.reliefs.containsKey(host)||!s.host(host).isEmpty()||s.sensors(host).size()>1))
                    throw root.invalid("sensor conflicts with host "+host);
            }
            for(var v:root.list("modular_valves")){var f=new AccessoryFacts.Fields(v,"modular valve");long id=f.i64("host");f.end();if(id<=0||!s.modular.add(id))throw root.invalid("invalid modular valve");}
            root.claim("state_format","next_due","pending");root.end();
            try{s.state(new AccessoryFacts.Fields(t,"accessory state"));}
            catch(IllegalArgumentException|NullPointerException dropped) {
                s.nextDue=0;s.pending.clear();com.wormzjl.icheme.IChemE.LOGGER.warn("accessory_store status=STATE_DROPPED detail={}",dropped.getMessage());
            }
            return s;
        }
        /** Reads the state beside the facts; state it cannot use throws, and the caller drops it. */
        private void state(AccessoryFacts.Fields f) {
            int format=f.i32("state_format");if(format!=AccessoryFacts.STATE)throw f.invalid("state format "+format+": this build reads state format "+AccessoryFacts.STATE);
            long due=f.i64("next_due");if(due<0)throw f.invalid("deadline "+due);nextDue=due;
            var events=f.list("pending");if(events.size()>4096)throw f.invalid("too many operations");
            for(var v:events){var p=AccessoryFacts.pending(v);
                if(p.expectedRevision()>revision(p.key().host())||pending.values().stream().anyMatch(existing->existing.key().equals(p.key()))||pending.put(p.request,p)!=null)throw f.invalid("the operation "+p.request()+" conflicts with the store");}
        }
        /**
         * The overworld's store. A world without one starts empty. A store this build cannot read refuses the world
         * (AGENTS.md, "Saves and data formats"), its file left as it is: the server does not start, and nothing replaces
         * the installed accessories.
         */
        public static Store open(MinecraftServer server) {
            var store=read(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data").resolve(DATA_NAME+".dat"));
            server.overworld().getDataStorage().set(DATA_NAME,store);return store;
        }
        /** The store saved at {@code file}, an empty one when there is none; one this build cannot read throws, the file untouched. */
        static Store read(java.nio.file.Path file) {
            CompoundTag saved;
            try{saved=NbtIo.readCompressed(file,NbtAccounter.unlimitedHeap());}
            catch(java.nio.file.NoSuchFileException absent){return new Store();}
            catch(java.io.IOException|RuntimeException failure){throw refused(file,failure);}
            try{return load(saved.getCompound("data"));}catch(RuntimeException failure){throw refused(file,failure);}
        }
        private static IllegalStateException refused(java.nio.file.Path file,Exception failure) {
            return new IllegalStateException("The accessory store cannot be read: "+failure.getMessage()+". Refusing to open the world and replace its accessories: "+file,failure);
        }
    }
}
