package com.wormzjl.icheme.runtime.instrument;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.world.item.GaugeSettings;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock;
import com.wormzjl.icheme.world.level.block.entity.EquipmentShellBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Digital transmitters. Configuration/identity are facts; readings are accepted engine observations. */
public final class Sensor {
    private Sensor(){}
    /** Saved by name. {@code SPEED} (accessory facts schema 3, batch 2026-11-03-rotating-machinery W3): a steam turbine's
     * speed pickup on its coupling guard, which works its governor valve (owner decision D27). */
    public enum Kind {
        PRESSURE("P"), TEMPERATURE("T"), FLOW("F"), LEVEL("L"), SPEED("N"),
        /** An equipment's alarm (batch 2026-11-09-furnace-fuel-power): 1 while raised, 0 clear; an equipment channel, never an installed sensor. */
        ALARM("A"),
        /** A pollution monitor's hazard index (batch 2026-11-15-pollution-system, WP10): a dimensionless number, 1 at the
         * reference; an equipment channel, never an installed sensor, never a loop's measured value. */
        ANALYSER("Q"),
        /** A machine's power, W (batch 2026-12-01-control-system, brief 2; ISA-5.1's J): a shaft's power or demand, or an
         * electric draw or output; an equipment channel, never an installed sensor, never a loop's measured value. */
        POWER("J"),
        /** A composition sensor, an analyser (batch 2026-12-01-control-system, brief 6; ISA-5.1's A, label {@code AT}): an
         * installed sensor on a reservoir's sample tap or a straight pipe, its readings its channels' fractions. Not
         * {@link #ANALYSER}, the pollution monitor's index. */
        COMPOSITION("X");
        private final String symbol;
        Kind(String symbol){this.symbol=symbol;}
        public String symbol(){return symbol;}
    }
    /** Saved by name (controller settings). {@code INDEX} (WP10): a pollution hazard index, dimensionless. {@code WATT}
     * (control system, brief 2): a power. {@code FRACTION} (brief 6): a composition channel's share, 0 to 1. */
    public enum Unit { ABSOLUTE_PASCAL, KELVIN, KILOGRAM_PER_SECOND, CUBIC_METRE_PER_SECOND, METRE, HEIGHT_PERCENT, REVOLUTIONS_PER_MINUTE, STATE, INDEX, WATT, FRACTION }
    public static Unit primaryUnit(Kind kind){return switch(kind){case PRESSURE->Unit.ABSOLUTE_PASCAL;case TEMPERATURE->Unit.KELVIN;case FLOW->Unit.KILOGRAM_PER_SECOND;case LEVEL->Unit.METRE;case SPEED->Unit.REVOLUTIONS_PER_MINUTE;case ALARM->Unit.STATE;case ANALYSER->Unit.INDEX;case POWER->Unit.WATT;case COMPOSITION->Unit.FRACTION;};}
    public static Optional<Unit> secondaryUnit(Kind kind){return switch(kind){case FLOW->Optional.of(Unit.CUBIC_METRE_PER_SECOND);case LEVEL->Optional.of(Unit.HEIGHT_PERCENT);default->Optional.empty();};}
    /** The speed pickup's mount on a steam turbine's coupling guard. */
    public static final String SPEED_PICKUP="speed_pickup";
    /** A reservoir's sample tap, a composition sensor's mount (brief 6): {@code EquipmentInstruments}' probe of that id. */
    public static final String SAMPLE_TAP="sample_tap";
    /** What a composition channel measures (brief 6); saved by name. */
    public enum Subject { COMPOUND, PHASE, WATER_CUT }
    /** A composition channel's phase, as the view's rows (brief 6); saved by name. {@code LIQUIDS}: the oil and the aqueous liquid. */
    public enum Phase { OIL, AQUEOUS, GAS, LIQUIDS, OVERALL }
    /** A composition channel's basis (brief 6); saved by name. A volume is at the contents' temperature and pressure. */
    public enum Basis { MOLE, MASS, VOLUME }
    /** The most channels one composition sensor holds. */
    public static final int CHANNELS=4;
    /**
     * One number a composition sensor reads, a fraction from 0 to 1 (batch 2026-12-01-control-system, brief 6), a fact the
     * player chose: {@code COMPOUND}, the share of {@code compound} (the view's component id) in {@code phase}, any of the
     * five; {@code PHASE}, the share of {@code phase} (OIL, AQUEOUS or GAS) in all the contents, {@code compound} empty;
     * {@code WATER_CUT}, the aqueous liquid's share of the two liquids, {@code phase} LIQUIDS, {@code compound} empty.
     */
    public record Channel(Subject subject,Phase phase,Basis basis,String compound) {
        public Channel {
            Objects.requireNonNull(subject);Objects.requireNonNull(phase);Objects.requireNonNull(basis);Objects.requireNonNull(compound);
            boolean valid=switch(subject){
                case COMPOUND->!compound.isBlank()&&compound.length()<=64&&compound.indexOf(':')<0&&compound.indexOf('#')<0;
                case PHASE->compound.isEmpty()&&(phase==Phase.OIL||phase==Phase.AQUEOUS||phase==Phase.GAS);
                case WATER_CUT->compound.isEmpty()&&phase==Phase.LIQUIDS;
            };
            if(!valid)throw new IllegalArgumentException("Invalid composition channel "+subject+" "+phase+" "+compound);
        }
        /** The channel's saved words, {@code SUBJECT:PHASE:BASIS:compound}: the content its tag names. */
        public String words(){return subject+":"+phase+":"+basis+":"+compound;}
        /**
         * The channel's tag, a control input's identity: it names the sensor and the content, so a tag survives a reorder and
         * the removal of another channel, and an edited channel is a new tag. The reading and the control input both use it.
         */
        public UUID tag(UUID sensor){return UUID.nameUUIDFromBytes(("icheme:composition:"+sensor+":"+words()).getBytes(java.nio.charset.StandardCharsets.UTF_8));}
        /** The channel in words, as a tag list shows it: {@code TOLUENE OIL VOL}, {@code GAS MASS}, {@code WATER CUT VOL}. */
        public String label(){
            String b=switch(basis){case MOLE->"MOL";case MASS->"MASS";case VOLUME->"VOL";};
            return switch(subject){
                case COMPOUND->compound.toUpperCase(Locale.ROOT)+" "+phase+" "+b;
                case PHASE->phase+" "+b;
                case WATER_CUT->"WATER CUT "+b;
            };
        }
    }
    public record Installed(Instrument.Key key,UUID instance,long revision,Kind kind,List<Channel> channels) {
        public Installed {
            Objects.requireNonNull(key);Objects.requireNonNull(instance);Objects.requireNonNull(kind);
            if(revision<=0||!supports(kind,key.mount()))throw new IllegalArgumentException("Invalid sensor mount");
            channels=List.copyOf(channels);
            if(channels.size()>CHANNELS||new HashSet<>(channels).size()!=channels.size()||!channels.isEmpty()&&kind!=Kind.COMPOSITION)throw new IllegalArgumentException("Invalid sensor channels");
        }
        /** A sensor with no channels: every kind's but a composition sensor's, and a composition sensor's before the player chooses. */
        public Installed(Instrument.Key key,UUID instance,long revision,Kind kind){this(key,instance,revision,kind,List.of());}
    }
    public record Reading(UUID instance,Kind kind,String mount,double value,double secondary,double span,long tick,Instrument.Availability availability) {
        public Unit unit(){return primaryUnit(kind);}
        public Optional<Unit> secondaryUnit(){return Sensor.secondaryUnit(kind);}
        public Reading {
            Objects.requireNonNull(instance);Objects.requireNonNull(kind);Objects.requireNonNull(mount);Objects.requireNonNull(availability);
            if(!Double.isFinite(value)||!Double.isFinite(secondary)||!Double.isFinite(span)||span<0||tick<0)throw new IllegalArgumentException("Invalid sensor reading");
        }
    }
    public static boolean supports(Kind kind,String mount){return switch(kind){
        case PRESSURE->mount.equals("valve_sensor")||mount.startsWith("pipe_")&&!mount.equals("pipe_accessory")||mount.startsWith("pressure_");
        case TEMPERATURE->mount.startsWith("pipe_")&&!mount.equals("pipe_accessory")||mount.startsWith("temperature_");
        case FLOW->mount.equals("valve_sensor")||mount.startsWith("pipe_")&&!mount.equals("pipe_accessory");
        case LEVEL->mount.equals("level_body")||mount.equals("level_boot");
        case SPEED->mount.equals(SPEED_PICKUP);
        case COMPOSITION->mount.equals(SAMPLE_TAP)||mount.startsWith("pipe_")&&!mount.equals("pipe_accessory");
        case ALARM,ANALYSER,POWER->false;
    };}
    /** The places a sensor of {@code kind} may take on {@code host}. A composition sensor: a pipe's taps, as a temperature
     * sensor's; a reservoir's sample tap. */
    public static List<Instrument.Mount> mounts(InstrumentHosts.Host host,Kind kind){
        if(kind==Kind.ANALYSER||kind==Kind.POWER)return List.of();
        if(host.pipe()){
            if(FluidDeviceBlock.hasPressureValve(host.entity().getBlockState())){
                if(kind!=Kind.PRESSURE&&kind!=Kind.FLOW)return List.of();
                var centre=host.entity().getBlockPos().getCenter().add(0,.75,-.18);
                return List.of(new Instrument.Mount("valve_sensor",centre,Direction.NORTH,Set.of(GaugeSettings.Kind.PRESSURE),false,centre.add(0,-.3,0),false,.12));
            }
            if(InstrumentHosts.legacy(host.entity().getBlockState())!=null||kind==Kind.LEVEL||kind==Kind.SPEED)return List.of();
            return host.mounts();
        }
        if(kind==Kind.FLOW||kind==Kind.ALARM)return List.of();
        if(kind==Kind.SPEED)return speedPickup(host);
        if(kind!=Kind.LEVEL&&kind!=Kind.COMPOSITION)return host.mounts().stream().filter(m->supports(kind,m.id())).toList();
        if(!(host.entity() instanceof EquipmentShellBlockEntity shell)||shell.shape()==null||!shell.shape().reservoir())return List.of();
        return kind==Kind.LEVEL?levelMounts(shell.shape(),shell.origin()):sampleMounts(shell.shape(),shell.origin());
    }
    static List<Instrument.Mount> levelMounts(EquipmentShape shape,net.minecraft.core.BlockPos origin){return probeMounts(shape,origin,com.wormzjl.icheme.science.equipment.EquipmentInstruments.Quantity.LEVEL);}
    /** A reservoir's sample tap, the composition sensor's place (brief 6); none where the shape has no clear place for it. */
    static List<Instrument.Mount> sampleMounts(EquipmentShape shape,net.minecraft.core.BlockPos origin){return probeMounts(shape,origin,com.wormzjl.icheme.science.equipment.EquipmentInstruments.Quantity.COMPOSITION);}
    /** {@code host}'s sample tap: a reservoir's, none on a pipe (a pipe's taps are its own mounts). */
    static List<Instrument.Mount> sampleMounts(InstrumentHosts.Host host){return host.pipe()?List.of():mounts(host,Kind.COMPOSITION);}
    private static List<Instrument.Mount> probeMounts(EquipmentShape shape,net.minecraft.core.BlockPos origin,com.wormzjl.icheme.science.equipment.EquipmentInstruments.Quantity quantity){
        return com.wormzjl.icheme.science.equipment.EquipmentInstruments.of(shape).probes().stream().filter(p->p.manual()&&p.quantity()==quantity).map(p->InstrumentHosts.equipmentMount(p,origin)).toList();
    }

    /** Rotating units expose their internal pickup through the equipment channel catalog. */
    static List<Instrument.Mount> speedPickup(InstrumentHosts.Host host){
        return List.of();
    }
    public static Reading read(Installed sensor,FluidView view,FluidWorldAuthority.InstrumentReading pipe){return read(sensor,view,pipe,null);}
    public static Reading read(Installed sensor,FluidView view,FluidWorldAuthority.InstrumentReading pipe,Reading previous){return read(sensor,view,pipe,previous,Double.NaN);}
    /** A sensor's reading of {@code view}; a body level counts one dense fluid by its liquid-like weight {@code dense} (NaN for none: {@link com.wormzjl.icheme.runtime.fluid.DenseReadings#levelVolume}). */
    public static Reading read(Installed sensor,FluidView view,FluidWorldAuthority.InstrumentReading pipe,Reading previous,double dense){
        long tick=view.committedTick();double value=0,second=0,span=0;var quality=Instrument.Availability.UNAVAILABLE;
        if(sensor.kind()==Kind.PRESSURE&&sensor.key().mount().equals("valve_sensor")&&view.state()!=null){
            value=view.state().pressure();quality=Instrument.Availability.AVAILABLE;
        }else if(sensor.kind()==Kind.TEMPERATURE&&view.heat()!=null){
            if(pipe!=null&&pipe.flowing()&&view.heat().outletTemperature()>0){value=view.heat().outletTemperature();quality=Instrument.Availability.AVAILABLE;}
            else if(previous!=null&&previous.availability()!=Instrument.Availability.UNAVAILABLE){value=previous.value();tick=previous.tick();quality=Instrument.Availability.NO_FLOW;}
        }else if(pipe!=null){
            switch(sensor.kind()){
                case PRESSURE->{value=sensor.key().mount().equals("valve_sensor")&&view.state()!=null?view.state().pressure():pipe.pressure();quality=Instrument.Availability.AVAILABLE;}
                case TEMPERATURE->{if(pipe.flowing()){value=pipe.temperature();quality=Instrument.Availability.AVAILABLE;}else if(previous!=null&&previous.availability()!=Instrument.Availability.UNAVAILABLE){value=previous.value();tick=previous.tick();quality=Instrument.Availability.NO_FLOW;}}
                case FLOW->{value=pipe.massFlow();second=pipe.volumeFlow()==null?0:pipe.volumeFlow();quality=pipe.volumeFlow()==null?Instrument.Availability.UNAVAILABLE:Instrument.Availability.AVAILABLE;}
                default->{}
            }
        }else if(view.tank()!=null){
            var tank=view.tank();var state=view.state();
            switch(sensor.kind()){
                case PRESSURE->{var p=sensor.key().mount().equals("pressure_top")?tank.topPressure():tank.bottomPressure();if(p!=null){value=p;quality=Instrument.Availability.AVAILABLE;}}
                case TEMPERATURE->{if(state!=null){value=state.temperature();quality=Instrument.Availability.AVAILABLE;}}
                case LEVEL->{
                    var g=tank.geometry();boolean boot=sensor.key().mount().equals("level_boot");
                    span=boot?g.bootDepth():g.height();
                    if(state!=null){double v=boot?state.phaseVolumes()[1]+state.solids().volume()*state.phaseVolumes()[1]/Math.max(1e-300,state.phaseVolumes()[0]+state.phaseVolumes()[1]):com.wormzjl.icheme.runtime.fluid.DenseReadings.levelVolume(state,dense);value=v==0?0:g.heightAt(v)+(boot?g.bootDepth():0);}
                    second=span>0?100*value/span:0;quality=Instrument.Availability.AVAILABLE;
                }
                default->{}
            }
        }
        return new Reading(sensor.instance(),sensor.kind(),sensor.key().mount(),value,second,span,tick,quality);
    }
    /**
     * A composition sensor's readings, one a channel (brief 6): {@code instance} the channel's tag, the value its fraction
     * ({@link CompositionReading}), span 1. A vessel reads its state at the state's temperature and pressure; a pipe its
     * passing contents at the pipe reading's, and without flow keeps each channel's last value as {@code NO_FLOW}, as a
     * temperature sensor does. A channel whose last sample ({@code previous}, by tag) is available at the view's committed
     * tick keeps it: no evaluation runs twice for one committed state. A volume channel's partial volumes are evaluated
     * once a row for all the channels ({@link PartialVolumes#of}); a row the model refuses reads as
     * unavailable. A sensor without channels gives no reading.
     */
    public static List<Reading> readComposition(Installed sensor,FluidView view,FluidWorldAuthority.InstrumentReading pipe,Map<UUID,Reading> previous,
                                                com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,List<String> axis){
        return readComposition(sensor,view,pipe,previous,model,axis,new PartialVolumes.Cache());
    }
    /** {@link #readComposition} with the sensor's partial volume cache, the one its Analyser card shares (brief 12). */
    public static List<Reading> readComposition(Installed sensor,FluidView view,FluidWorldAuthority.InstrumentReading pipe,Map<UUID,Reading> previous,
                                                com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics model,List<String> axis,PartialVolumes.Cache cache){
        if(sensor.kind()!=Kind.COMPOSITION||sensor.channels().isEmpty())return List.of();
        long tick=view.committedTick();String mount=sensor.key().mount();
        double[][] moles=null;double[] volumes=null;double t=0,p=0;boolean stopped=false;
        if(mount.startsWith("pipe_")){
            var info=view.pipeInfo();
            if(pipe==null||!pipe.flowing()||info==null)stopped=true;
            else{moles=info.contents().phaseMoles();volumes=info.contents().phaseVolumes();t=pipe.temperature();p=pipe.pressure();}
        }else if(view.state()!=null){var state=view.state();moles=state.phaseMoles();volumes=state.phaseVolumes();t=state.temperature();p=state.pressure();}
        if(moles!=null&&(moles.length!=3||moles[0].length!=axis.size()))moles=null;
        double[] weights=moles==null?null:model.molecularWeights();
        java.util.function.IntFunction<double[]> partial=moles==null?r->null:cache.rows(model,tick,t,p,moles);
        var out=new ArrayList<Reading>();
        for(var channel:sensor.channels()){
            var tag=channel.tag(sensor.instance());var last=previous.get(tag);Reading reading;
            if(stopped)reading=last!=null&&last.availability()!=Instrument.Availability.UNAVAILABLE?new Reading(tag,Kind.COMPOSITION,mount,last.value(),0,1,last.tick(),Instrument.Availability.NO_FLOW)
                    :new Reading(tag,Kind.COMPOSITION,mount,0,0,1,tick,Instrument.Availability.UNAVAILABLE);
            else if(last!=null&&last.availability()==Instrument.Availability.AVAILABLE&&last.tick()==tick)reading=last;
            else{
                double value=moles==null?Double.NaN:CompositionReading.value(channel,moles,volumes,weights,axis,partial);
                reading=Double.isFinite(value)?new Reading(tag,Kind.COMPOSITION,mount,value,0,1,tick,Instrument.Availability.AVAILABLE)
                        :new Reading(tag,Kind.COMPOSITION,mount,0,0,1,tick,Instrument.Availability.UNAVAILABLE);
            }
            out.add(reading);
        }
        return List.copyOf(out);
    }
    static CompoundTag save(Installed value){
        var t=new CompoundTag();t.putLong("host",value.key().host());t.putString("mount",value.key().mount());t.putUUID("instance",value.instance());t.putLong("revision",value.revision());t.putString("kind",value.kind().name());
        // A composition sensor's channels (brief 6), written only when there are any: a sensor without them saves as before.
        if(!value.channels().isEmpty()){var list=new net.minecraft.nbt.ListTag();for(var c:value.channels()){var r=new CompoundTag();r.putString("subject",c.subject().name());r.putString("phase",c.phase().name());r.putString("basis",c.basis().name());r.putString("compound",c.compound());list.add(r);}t.put("channels",list);}
        return t;
    }
    static Installed load(CompoundTag tag){
        var f=new AccessoryFacts.Fields(tag,"sensor");long host=f.i64("host");String mount=f.mount("mount");var id=f.uuid("instance");long rev=f.i64("revision");String name=f.text("kind");
        // Added after the baseline (brief 6): absent, no channels, the behaviour before the field.
        var channels=new ArrayList<Channel>();for(var r:f.list("channels",List.of()))channels.add(channel(r));f.end();
        return f.valid("sensor",()->new Installed(new Instrument.Key(host,mount),id,rev,Kind.valueOf(name),channels));
    }
    private static Channel channel(CompoundTag tag){
        var f=new AccessoryFacts.Fields(tag,"composition channel");var subject=f.name("subject","subject",Subject.class);var phase=f.name("phase","phase",Phase.class);var basis=f.name("basis","basis",Basis.class);String compound=f.text("compound");f.end();
        return f.valid("channel",()->new Channel(subject,phase,basis,compound));
    }
}
