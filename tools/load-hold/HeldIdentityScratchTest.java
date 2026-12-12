package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/**
 * SCRATCH (P0b of the catalyst work plan, batch 2026-12-12-pressure-limit-20-mpa): never committed under {@code src/test}. It
 * writes the hold-gate captures ({@code src/test/resources/fluid/held/<name>/}) again at a new fluid data identity. The only
 * change is each record token that names a stepped record revision ({@code TOKENS}). Each old and new token has the same
 * length, so every offset and length stays the same. The tool recomputes each island unit's and the topology unit's SHA-256
 * and the core record's manifest with the codec's own functions. It asserts:
 * <ul>
 *   <li>every pack byte that differs is a token's last character;</li>
 *   <li>every core field that differs is a swapped string or a recomputed digest;</li>
 *   <li>the new capture loads {@code EXACT} on today's catalog, as {@code HeldIslandCapturesTest} reloads it.</li>
 * </ul>
 * It writes to {@code tmp/pressure-records/held-out/<name>/} and prints one {@code IDENTITY} line per capture with its
 * counts. Copy each folder over the tracked capture after reading the lines.
 */
class HeldIdentityScratchTest {
    /** The stepped revisions of P0b.2: old token, new token (same length). */
    static final Pattern CUT=Pattern.compile("icheme:crude_pc\\d\\d@crude-regrouped-r1(?![-\\w])"),
            SULFIDE=Pattern.compile("icheme:chemsep_hydrogen_sulfide@chemsep-8\\.3-dwsim-10\\.2\\.5-r1(?![-\\w])");
    static final List<String> CAPTURES=List.of("owner-1801","run1-1808","run1-1808-stopped","report-2056");
    static final Path IN=Path.of("src/test/resources/fluid/held"),OUT=Path.of("tmp/pressure-records/held-out");

    private static void out(String s){System.out.println("IDENTITY "+s);}

    /** {@code s} with every token stepped from -r1 to -r2. */
    static String swap(String s){return SULFIDE.matcher(CUT.matcher(s).replaceAll(m->m.group().substring(0,m.group().length()-1)+"2")).replaceAll(m->m.group().substring(0,m.group().length()-1)+"2");}

    @Test void run() throws Exception {
        EventPathWorld.time=SimulationTime.of(4);
        try{for(var name:CAPTURES)rewrite(name);}finally{EventPathWorld.time=SimulationTime.ONLINE;}
    }

    private static void rewrite(String name) throws Exception {
        var dir=IN.resolve(name);
        var root=NbtIo.readCompressed(dir.resolve("icheme_fluid_core.dat"),NbtAccounter.unlimitedHeap());
        var before=root.getCompound("data").copy();
        var core=root.getCompound("data");
        var packs=new TreeMap<Long,byte[]>();var swapped=new TreeMap<Long,byte[]>();int packTokens=0;
        for(long pack:core.getLongArray("Packs")) {
            byte[] old;try(var in=new GZIPInputStream(Files.newInputStream(dir.resolve("icheme_fluid/fluid-"+pack+".pack.gz")))){old=in.readAllBytes();}
            String text=new String(old,java.nio.charset.StandardCharsets.ISO_8859_1);
            var ends=new TreeSet<Integer>();
            for(var p:List.of(CUT,SULFIDE)){var m=p.matcher(text);while(m.find())ends.add(m.end()-1);}
            byte[] now=old.clone();for(int e:ends){assertEquals('1',now[e]);now[e]='2';}
            for(int i=0;i<old.length;i++)if(old[i]!=now[i])assertTrue(ends.contains(i),name+" pack "+pack+": byte "+i+" changed outside a token");
            packTokens+=ends.size();packs.put(pack,old);swapped.put(pack,now);
        }
        // The core: every string swapped, wherever it stands.
        int[] coreStrings={0};swapStrings(core,coreStrings);
        // The units' digests over the swapped packs.
        var islands=core.getCompound("Islands");
        long[] pack=islands.getLongArray("Pack"),offset=islands.getLongArray("Offset");int[] length=islands.getIntArray("Length");
        byte[] digests=islands.getByteArray("SHA256").clone();int islandDigests=0;
        for(int i=0;i<pack.length;i++) {
            byte[] was=FluidCheckpointCodec.sha256(packs.get(pack[i]),(int)offset[i],length[i]);
            assertArrayEquals(was,Arrays.copyOfRange(digests,32*i,32*i+32),name+": the saved island digest "+i+" is its unit's");
            byte[] now=FluidCheckpointCodec.sha256(swapped.get(pack[i]),(int)offset[i],length[i]);
            if(!Arrays.equals(was,now))islandDigests++;
            System.arraycopy(now,0,digests,32*i,32);
        }
        islands.putByteArray("SHA256",digests);
        int topologyDigest=0;
        if(core.get("Topology") instanceof CompoundTag topology) {
            byte[] bytes=swapped.get(topology.getLong("Pack"));
            byte[] was=FluidCheckpointCodec.sha256(packs.get(topology.getLong("Pack")),(int)topology.getLong("Offset"),topology.getInt("Length"));
            assertArrayEquals(was,topology.getByteArray("SHA256"),name+": the saved topology digest is its unit's");
            byte[] now=FluidCheckpointCodec.sha256(bytes,(int)topology.getLong("Offset"),topology.getInt("Length"));
            if(!Arrays.equals(was,now))topologyDigest=1;
            topology.putByteArray("SHA256",now);
        }
        assertArrayEquals(FluidCheckpointCodec.manifest(before),before.getByteArray("SHA256"),name+": the saved manifest is its core's");
        core.putByteArray("SHA256",FluidCheckpointCodec.manifest(core));
        // Every core field that differs is a swapped string or a digest.
        int[] differing={0};compare(before,core,"",differing);
        // It loads as saved on today's data, as the gate reloads it.
        var model=EventPathWorld.timed(FluidTestSupport.networkModel());
        var loaded=FluidCheckpointStore.memory(new FluidCheckpointCodec.Image(core,new HashMap<>(swapped))).load(core,key->key.on(model));
        assertEquals(FluidCheckpointStore.Route.EXACT,loaded.route(),name+": "+loaded.reason());
        // Write.
        var to=OUT.resolve(name);Files.createDirectories(to.resolve("icheme_fluid"));
        NbtIo.writeCompressed(root,to.resolve("icheme_fluid_core.dat"));
        for(var e:swapped.entrySet()) {
            var bytes=new ByteArrayOutputStream();try(var gz=new GZIPOutputStream(bytes)){gz.write(e.getValue());}
            Files.write(to.resolve("icheme_fluid/fluid-"+e.getKey()+".pack.gz"),bytes.toByteArray());
        }
        out(name+": pack tokens "+packTokens+", core strings "+coreStrings[0]+", island digests "+islandDigests+" of "+pack.length
                +", topology digest "+topologyDigest+", manifest 1; core fields differing "+differing[0]+"; loads "+loaded.route());
    }

    private static void swapStrings(Tag tag,int[] count) {
        if(tag instanceof CompoundTag c) {
            for(var key:new ArrayList<>(c.getAllKeys())) {
                var t=c.get(key);
                if(t instanceof StringTag s){String now=swap(s.getAsString());if(!now.equals(s.getAsString())){c.putString(key,now);count[0]++;}}
                else swapStrings(t,count);
            }
        } else if(tag instanceof ListTag l) {
            for(int i=0;i<l.size();i++) {
                var t=l.get(i);
                if(t instanceof StringTag s){String now=swap(s.getAsString());if(!now.equals(s.getAsString())){l.set(i,StringTag.valueOf(now));count[0]++;}}
                else swapStrings(t,count);
            }
        }
    }

    /** Asserts every leaf of {@code b} equals {@code a}'s, its strings swapped, but the three digests. */
    private static void compare(Tag a,Tag b,String path,int[] differing) {
        assertEquals(a.getId(),b.getId(),path);
        if(a instanceof CompoundTag ca&&b instanceof CompoundTag cb) {
            assertEquals(ca.getAllKeys(),cb.getAllKeys(),path);
            for(var key:ca.getAllKeys())compare(ca.get(key),cb.get(key),path+"/"+key,differing);
        } else if(a instanceof ListTag la&&b instanceof ListTag lb) {
            assertEquals(la.size(),lb.size(),path);
            for(int i=0;i<la.size();i++)compare(la.get(i),lb.get(i),path+"["+i+"]",differing);
        } else if(a instanceof StringTag sa) {
            assertEquals(swap(sa.getAsString()),b.getAsString(),path);
            if(!sa.getAsString().equals(b.getAsString()))differing[0]++;
        } else if(a instanceof ByteArrayTag&&!a.equals(b)) {
            assertTrue(path.equals("/SHA256")||path.equals("/Islands/SHA256")||path.equals("/Topology/SHA256"),path+" changed");
            differing[0]++;
        } else assertEquals(a,b,path);
    }
}
