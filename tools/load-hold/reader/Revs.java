package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** SCRATCH: registrations with a revision above 0 in each pack's topology unit, and each island's compound list. */
public final class Revs {
    public static void main(String[] args) throws Exception {
        var folder=Path.of(args[0]);
        var model=FluidThermodynamics.forNetwork(MaterialCatalog.bundled(),"icheme:refinery").withTime(SimulationTime.of(4));
        var coreTag=net.minecraft.nbt.NbtIo.readCompressed(folder.resolve(FluidCheckpointStore.CORE_NAME),net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompound("data");
        var core=FluidCheckpointCodec.readCore(coreTag);
        var byKey=new HashMap<FluidCheckpointCodec.PackageKey,FluidThermodynamics>();
        for(var p:core.packages()){byKey.put(p.key(),p.key().on(model));System.out.println("RV package "+p.key().packageId()+" wet="+p.key().wet()+" compounds="+(p.key().compounds()==null?"whole":p.key().compounds().size()+" "+p.key().compounds()));}
        for(var row:core.islands())System.out.println("RV core row island="+row.id()+" rev="+row.revision()+" gen="+row.generation()+" online="+row.online()+" committed="+row.committed()+" retry="+row.retry()+" cadence="+row.cadence()+" base="+row.base()+" since="+row.since()+" start="+row.start()+" horizon="+row.horizon());
        var seen=new TreeMap<Long,Map<Long,String>>();
        for(int a=1;a<args.length;a++){long number=Long.parseLong(args[a].split("@")[0]),online=Long.parseLong(args[a].split("@")[1]);
            byte[] d=Files.readAllBytes(folder.resolve(FluidCheckpointStore.UNIT_DIRECTORY).resolve("fluid-"+number+".pack"));var b=ByteBuffer.wrap(d);
            var offsets=new ArrayList<Integer>();
            for(int o=16;o+30<=d.length;o++)if(b.getInt(o)==FluidCheckpointCodec.UNIT_MAGIC&&d[o+4]==FluidCheckpointCodec.UNIT_ENVELOPE)offsets.add(o);
            for(int n=0;n<offsets.size();n++){int o=offsets.get(n),len=(n+1<offsets.size()?offsets.get(n+1):d.length)-o;if(d[o+5]!=2)continue;long gen=b.getLong(o+22);
                var sections=FluidCheckpointCodec.topologySections(d,o,len,gen);var world=FluidCheckpointCodec.topology(d,sections,online,key->{var known=byKey.get(key);return known!=null?known:key.on(model);});
                var m=new TreeMap<Long,String>();
                for(var e:world.active().entrySet()){var r=e.getValue();if(r.revision()>0)m.put(e.getKey(),r.device().kind()+"@"+r.device().position().x()+","+r.device().position().y()+","+r.device().position().z()+" lane="+r.device().position().lane()+" rev="+r.revision()+" suspendedBy="+r.device().suspendedBy());}
                seen.put(number,m);
                System.out.println("RV pack "+number+" nextIdentity="+world.nextIdentity()+" active="+world.active().size()+" revised="+m.size()+" constructed_mol="+StartupReader.sum(world.constructed().moles())+" destroyed_mol="+StartupReader.sum(world.destroyed().moles()));
                for(var e:m.entrySet())System.out.println("RV   pack "+number+" device "+e.getKey()+" "+e.getValue());
            }
        }
    }
}
