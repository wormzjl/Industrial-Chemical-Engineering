package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

/**
 * SCRATCH (batch 2026-12-25-pressure-swing-adsorption, W2): never committed under {@code src/test}. It writes the hold-gate
 * captures ({@code src/test/resources/fluid/held/<name>/}) again at this build's state format, where the format step changed
 * nothing a capture holds (61 to 62: the storage tanks' units end the topology, and no capture has one). Each unit's format number, one
 * byte before the state's length, is stepped, and the units' port nodes take their identities of today; the units' digests, the core's {@code StateFormat} and its manifest follow. It
 * asserts that nothing else changes and that the capture loads {@code EXACT}. A step that changes an island's or another
 * captured unit's state cannot be written this way. Output: {@code tmp/held-format/<name>/}.
 */
class HeldFormatScratchTest {
    static final int FROM=61,TO=FluidCheckpointCodec.VERSION;
    static final Path IN=Path.of("src/test/resources/fluid/held"),OUT=Path.of("tmp/held-format");

    @Test void run() throws Exception {
        EventPathWorld.time=SimulationTime.of(4);
        try{for(var name:List.of("owner-1801","run1-1808","run1-1808-stopped","report-2056"))rewrite(name);}finally{EventPathWorld.time=SimulationTime.ONLINE;}
    }

    /** The place of the format's byte in the unit {@code [from, to)}: the state it names, its length after it, ends the unit. */
    private static int format(byte[] bytes,int from,int to) {
        var places=new ArrayList<Integer>();
        for(int i=from;i<to-1;i++) {
            if(bytes[i]!=FROM)continue;
            long length=0;int at=i+1,shift=0;
            while(at<to&&shift<35){int b=bytes[at++];length|=(long)(b&127)<<shift;shift+=7;if(b>=0)break;}
            if(at+length==to)places.add(i);
        }
        assertEquals(1,places.size(),"one place reads as the format: "+places);
        return places.getFirst();
    }

    /**
     * With format 62 a unit has sixteen slots of port nodes, four before: each port node an island's state names, unit and slot as they were, by its
     * identity of today. How many there were.
     */
    private static int renumber(byte[] bytes,int from,int to) {
        var view=java.nio.ByteBuffer.wrap(bytes);int found=0;
        for(int i=from;i+8<=to;i++) {
            long x=view.getLong(i)-UnitPorts.BASE;
            if(x<8||x>=8*10_000L||x%2!=0)continue;
            view.putLong(i,UnitPorts.identity(x/8,(int)(x%8)/2,true));found++;i+=7;
        }
        return found;
    }

    private static void rewrite(String name) throws Exception {
        var dir=IN.resolve(name);
        var root=NbtIo.readCompressed(dir.resolve("icheme_fluid_core.dat"),NbtAccounter.unlimitedHeap());
        var core=root.getCompound("data");
        assertEquals(FROM,core.getInt("StateFormat"));
        assertArrayEquals(FluidCheckpointCodec.manifest(core),core.getByteArray("SHA256"),name+": the saved manifest is its core's");
        var packs=new HashMap<Long,byte[]>();
        for(long pack:core.getLongArray("Packs"))try(var in=new GZIPInputStream(Files.newInputStream(dir.resolve("icheme_fluid/fluid-"+pack+".pack.gz")))){packs.put(pack,in.readAllBytes());}
        var islands=core.getCompound("Islands");
        long[] pack=islands.getLongArray("Pack"),offset=islands.getLongArray("Offset");int[] length=islands.getIntArray("Length");
        byte[] digests=islands.getByteArray("SHA256").clone();
        int ports=0;
        for(int i=0;i<pack.length;i++) {
            byte[] bytes=packs.get(pack[i]);int from=(int)offset[i];
            assertArrayEquals(FluidCheckpointCodec.sha256(bytes,from,length[i]),Arrays.copyOfRange(digests,32*i,32*i+32),name+": the saved digest of island unit "+i);
            bytes[format(bytes,from,from+length[i])]=(byte)TO;ports+=renumber(bytes,from,from+length[i]);
            System.arraycopy(FluidCheckpointCodec.sha256(bytes,from,length[i]),0,digests,32*i,32);
        }
        islands.putByteArray("SHA256",digests);
        var topology=core.getCompound("Topology");
        byte[] bytes=packs.get(topology.getLong("Pack"));int from=(int)topology.getLong("Offset"),size=topology.getInt("Length");
        assertArrayEquals(FluidCheckpointCodec.sha256(bytes,from,size),topology.getByteArray("SHA256"),name+": the saved topology digest");
        bytes[format(bytes,from,from+size)]=(byte)TO;
        topology.putByteArray("SHA256",FluidCheckpointCodec.sha256(bytes,from,size));
        core.putInt("StateFormat",TO);
        core.putByteArray("SHA256",FluidCheckpointCodec.manifest(core));
        var model=EventPathWorld.timed(FluidThermodynamics.forNetwork(FluidTestSupport.beforeTheAmines(),FluidPresetCatalog.NETWORK_PACKAGE));
        var loaded=com.wormzjl.icheme.science.material.MaterialRuntime.with(FluidTestSupport.beforeTheAmines(),FluidPresetCatalog.NETWORK_PACKAGE,
                ()->FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core,packs)).load(core,key->key.on(model)));
        assertEquals(FluidCheckpointStore.Route.EXACT,loaded.route(),name+": "+loaded.reason());
        var to=OUT.resolve(name);Files.createDirectories(to.resolve("icheme_fluid"));
        NbtIo.writeCompressed(root,to.resolve("icheme_fluid_core.dat"));
        for(var e:packs.entrySet()) {
            var out=new ByteArrayOutputStream();try(var gz=new GZIPOutputStream(out)){gz.write(e.getValue());}
            Files.write(to.resolve("icheme_fluid/fluid-"+e.getKey()+".pack.gz"),out.toByteArray());
        }
        System.out.println("FORMAT "+name+": "+pack.length+" island units and the topology from "+FROM+" to "+TO+", "+ports+" port nodes renumbered; loads "+loaded.route());
    }
}
