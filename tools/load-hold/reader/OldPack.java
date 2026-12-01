package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** SCRATCH (tmp/column-startup-world, never committed): decodes an older pack with the final core's string table. Prints only.
 * args: dataFolder packNumber onlineTick [id=committed ...] [detail=id ...] */
public final class OldPack {
    static void out(String s){System.out.println("OP "+s);}
    public static void main(String[] args) throws Exception {
        var folder=Path.of(args[0]);long number=Long.parseLong(args[1]);long online=Long.parseLong(args[2]);
        var committedOf=new HashMap<Long,Long>();var detail=new HashSet<Long>();boolean pipes=false;
        for(int i=3;i<args.length;i++){if(args[i].equals("pipes")){pipes=true;continue;}var kv=args[i].split("=");if(kv[0].equals("detail"))detail.add(Long.parseLong(kv[1]));else committedOf.put(Long.parseLong(kv[0]),Long.parseLong(kv[1]));}
        var time=SimulationTime.of(4);
        var model=FluidThermodynamics.forNetwork(MaterialCatalog.bundled(),"icheme:refinery").withTime(time);
        var coreTag=net.minecraft.nbt.NbtIo.readCompressed(folder.resolve(FluidCheckpointStore.CORE_NAME),net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompound("data");
        var core=FluidCheckpointCodec.readCore(coreTag);
        var byKey=new HashMap<FluidCheckpointCodec.PackageKey,FluidThermodynamics>();
        for(var p:core.packages())byKey.put(p.key(),p.key().on(model));
        out("core epoch="+core.epoch()+" packs="+Arrays.toString(core.packs())+" packages="+core.packages().size());
        byte[] d=Files.readAllBytes(folder.resolve(FluidCheckpointStore.UNIT_DIRECTORY).resolve("fluid-"+number+".pack"));var b=ByteBuffer.wrap(d);
        var offsets=new ArrayList<Integer>();
        for(int o=16;o+30<=d.length;o++)if(b.getInt(o)==FluidCheckpointCodec.UNIT_MAGIC&&d[o+4]==FluidCheckpointCodec.UNIT_ENVELOPE)offsets.add(o);
        WorldTopologyLedger.Snapshot world=null;var islands=new ArrayList<FluidCheckpointCodec.IslandEntry>();
        for(int n=0;n<offsets.size();n++){int o=offsets.get(n),len=(n+1<offsets.size()?offsets.get(n+1):d.length)-o;int kind=d[o+5];long id=b.getLong(o+6),rev=b.getLong(o+14),gen=b.getLong(o+22);
            if(kind==2){
                try{var sections=FluidCheckpointCodec.topologySections(d,o,len,gen);world=FluidCheckpointCodec.topology(d,sections,online,key->{var known=byKey.get(key);return known!=null?known:key.on(model);});out("topology gen="+gen+" decoded at online "+online);}
                catch(RuntimeException e){out("topology gen="+gen+" FAILED "+e);}
                continue;}
            long[] guesses=committedOf.containsKey(id)?new long[]{committedOf.get(id)}:new long[]{online};
            for(long committed:guesses){
                var row=new FluidCheckpointCodec.IndexRow(id,rev,gen,online,committed,0,20,FluidCheckpointCodec.AWAKE,0,0,0,new FluidCheckpointCodec.UnitRef(number,o,len,FluidCheckpointCodec.sha256(d,o,len)));
                try{var e=FluidCheckpointCodec.island(d,row,online,core.strings(),byKey);islands.add(e);out("  "+StartupReader.summary(e.snapshot()).replace("clock=","(clock guessed) clock="));}
                catch(RuntimeException e){out("  island "+id+" rev="+rev+" gen="+gen+" committed guess "+committed+" FAILED "+String.valueOf(e).replaceAll("(.{300}).*","$1"));}
            }
        }
        if(world!=null){
            out("world tick="+world.onlineTick()+" events="+world.events().size()+" active="+world.active().size());
            for(var e:world.events())out("  queued event "+String.valueOf(e).replaceAll("(.{400}).*","$1"));
            var owner=new HashMap<Long,Long>();
            for(var e:islands){var s=e.snapshot();for(var r:s.graph().reservoirs())owner.put(r.id(),s.id());for(var p:s.graph().pipes())owner.put(p.id(),s.id());}
            for(var c:world.columns().values()){
                out("column="+c.id()+" running="+c.running()+" state="+(c.state()!=null)+" feedRate="+c.setpoints().feedRate()+" design="+c.setpoints().designFeedRate());
                for(var st:c.stations()){var r=st.device()==0?null:world.active().get(st.device());
                    out(String.format(Locale.ROOT,"  station %s[%d] device=%d island=%s account_mol=%.6g energy_J=%.6g registered=%s rev=%s",st.port(),st.index(),st.device(),owner.get(st.device()),
                            StartupReader.sum(st.account().moles()),st.account().energy(),r==null?"-":String.format(Locale.ROOT,"%.3fkPa/%.2fK",r.spec().pressure()/1e3,r.spec().temperature()),r==null?"-":String.valueOf(r.revision())));}
                out(String.format(Locale.ROOT,"  totals taken_mol=%.6g produced_mol=%.6g condenser=%.4g pumparounds=%.4g",StartupReader.sum(c.totals().taken().moles()),StartupReader.sum(c.totals().produced().moles()),c.totals().condenser(),c.totals().pumparounds()));
                var s=c.state();if(s==null)continue;
                long lastCredit=-1;for(var cr:s.credits())lastCredit=Math.max(lastCredit,cr.tick());long lastLevel=-1;for(var lv:s.levels())lastLevel=Math.max(lastLevel,lv.tick());
                out("  state table_tick="+s.tableTick()+" applied="+s.applied()+" last credit tick="+lastCredit+" last level tick="+lastLevel+" levels="+s.levels().size()+" credits="+s.credits().size());
            }
            for(var u:world.desalters().values()){out("desalter="+u.id()+" state="+String.valueOf(u.state()).replaceAll("compounds=\\[[^\\]]*\\]","compounds=[..]").replaceAll("(.{700}).*","$1"));
                for(int i=0;i<u.accounts().size();i++)out(String.format(Locale.ROOT,"  account %d mol=%.6g energy=%.6g",i,StartupReader.sum(u.accounts().get(i).account().moles()),u.accounts().get(i).account().energy()));
                out(String.format(Locale.ROOT,"  contents mol=%.6g",StartupReader.sum(u.contents().account().moles())));}
            for(var sh:world.shafts().values())out("  shaft "+String.valueOf(sh).replaceAll("(.{420}).*","$1"));
            for(var st:world.stores().entrySet())out("  store "+st.getKey()+" "+String.valueOf(st.getValue()).replaceAll("(.{200}).*","$1"));
        }
        for(var e:islands){var s=e.snapshot();if(!detail.contains(s.id()))continue;var g=s.graph();var last=s.lastResult().orElse(null);
            out("== detail "+StartupReader.summary(s));
            if(last!=null)out("   last result: accepted="+last.acceptedSubsteps()+" rejected="+last.rejectedSubsteps()+" reasons="+last.rejectionReasons());
            for(int i=0;i<g.reservoirs().size();i++){var r=g.reservoirs().get(i);var st=r.state();
                out(String.format(Locale.ROOT,"   node %d id=%d %s z=%.2f P=%.2fkPa T=%.2fK m=%.5gkg V=%.4g vap=%.4g %s",i,r.id(),r.kind(),r.elevation(),st.pressure()/1e3,st.temperature(),st.mass(),st.volume(),st.vaporVolume(),world==null?"":StartupReader.where(world,r.id())));}
            for(int k=0;k<g.pipes().size();k++){var p=g.pipes().get(k);
                if(p.control() instanceof FlowControl.Passive&&p.heat()==null&&!pipes)continue;
                out(String.format(Locale.ROOT,"   pipe %d id=%d %d->%d %s heat=%s avg=%.6g kg/s mode=%s %s",k,p.id(),p.first(),p.second(),String.valueOf(p.control()).replaceAll("(.{300}).*","$1"),p.heat()==null?"-":String.valueOf(p.heat()).replaceAll("(.{200}).*","$1"),
                        last==null?Double.NaN:last.averageMassFlows()[k],last==null?"-":String.valueOf(last.endpointModes().get(k)),world==null?"":StartupReader.where(world,p.id())));}
        }
    }
}
