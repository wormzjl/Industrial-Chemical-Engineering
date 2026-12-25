package com.wormzjl.icheme.world.item;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.wormzjl.icheme.science.catalyst.Activity;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystJson;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.Regeneration;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

/**
 * The catalyst item's two components (batch 2026-12-12-catalyst-item-shop, C1.1): a design and a state round trip through
 * JSON, NBT and a byte buffer; the design's saved keys are {@link CatalystJson}'s; a design outside a range or with too many
 * phases fails; absent optional fields read their defaults; a state crosses bit for bit, so items of one slice stack and the laws read the same.
 */
class CatalystComponentCodecTest {
    /** The bundled design records, and one with every optional field set. */
    static List<CatalystDesign> designs() {
        var out = new ArrayList<CatalystDesign>();
        for (var record : MaterialCatalog.bundled().catalysts().designs().values()) out.add(record.design());
        assertFalse(out.isEmpty(), "the bundled design records");
        var d = out.getFirst();
        out.add(new CatalystDesign("Every field", CatalystDesign.Form.QUADRILOBE, d.sizeMetres(), d.lengthRatio(), Optional.of("zeolite_y_alumina"), d.poreVolume(),
                d.poreDiameterMetres(), .2, d.loadings(), new CatalystDesign.Additives(.03, .01, .005), CatalystDesign.Preparation.CHELATED,
                Optional.of(new CatalystDesign.Zeolite(.3, 5.5)), CatalystDesign.Delivery.PRESULFIDED, CatalystDesign.Texture.FINISHED));
        return out;
    }

    private static <T, O> T through(Codec<T> codec, DynamicOps<O> ops, T value) {
        return codec.parse(ops, codec.encodeStart(ops, value).getOrThrow()).getOrThrow();
    }

    private static <T> T through(StreamCodec<ByteBuf, T> codec, T value) {
        var b = Unpooled.buffer();
        try {
            codec.encode(b, value);
            var read = codec.decode(b);
            assertFalse(b.isReadable());
            return read;
        } finally {
            b.release();
        }
    }

    @Test
    void aDesignRoundTripsThroughJsonNbtAndBytes() {
        for (var design : designs()) {
            assertEquals(design, through(CatalystDesignCodec.CODEC, JsonOps.INSTANCE, design), design.name());
            assertEquals(design, through(CatalystDesignCodec.CODEC, NbtOps.INSTANCE, design), design.name());
            assertEquals(design, through(CatalystDesignCodec.STREAM_CODEC, design), design.name());
        }
    }

    /**
     * The component's keys are {@link CatalystJson}'s: the records' reader reads what the component writes (it refuses an
     * unknown key), and the component reads what {@link CatalystJson#write} writes. The component leaves out a field at its
     * default (no additives, a support texture); the records' writer writes it.
     */
    @Test
    void theSavedKeysAreTheRecordsKeys() {
        for (var design : designs()) {
            var json = CatalystDesignCodec.CODEC.encodeStart(JsonOps.INSTANCE, design).getOrThrow().getAsJsonObject();
            assertEquals(design, CatalystJson.design(json, false), design.name());
            assertEquals(design, CatalystDesignCodec.CODEC.parse(JsonOps.INSTANCE, CatalystJson.write(design)).getOrThrow(), design.name());
        }
    }

    @Test
    void absentOptionalFieldsReadTheirDefaults() {
        var design = designs().getFirst();
        var json = CatalystJson.write(design);
        json.remove("texture");
        json.remove("additives");
        var read = CatalystDesignCodec.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(CatalystDesign.Texture.SUPPORT, read.texture());
        assertEquals(CatalystDesign.Additives.NONE, read.additives());
    }

    @Test
    void aDesignOutsideARangeOrWithTooManyPhasesFails() {
        var design = designs().getFirst();
        JsonObject small = CatalystJson.write(design);
        small.addProperty("size_metres", CatalystDesign.SMALLEST_SIZE / 2);
        assertTrue(CatalystDesignCodec.CODEC.parse(JsonOps.INSTANCE, small).isError());
        JsonObject unknownForm = CatalystJson.write(design);
        unknownForm.addProperty("form", "pyramid");
        assertTrue(CatalystDesignCodec.CODEC.parse(JsonOps.INSTANCE, unknownForm).isError());
        JsonObject many = CatalystJson.write(design);
        var phases = new com.google.gson.JsonArray();
        for (int k = 0; k <= CatalystDesign.MOST_PHASES; k++) {
            var p = new JsonObject();
            p.addProperty("phase", "phase_" + k);
            p.addProperty("mass_share", .01);
            phases.add(p);
        }
        many.add("phases", phases);
        assertTrue(CatalystDesignCodec.CODEC.parse(JsonOps.INSTANCE, many).isError());
        JsonObject negative = CatalystJson.write(design);
        negative.getAsJsonArray("phases").get(0).getAsJsonObject().addProperty("mass_share", -.1);
        assertTrue(CatalystDesignCodec.CODEC.parse(JsonOps.INSTANCE, negative).isError());
    }

    /** A state round trips bit for bit, a thin pore mouth's share and metal included, and the laws read the same from it. */
    @Test
    void aStateRoundTripsExact() {
        var worn = new CatalystState(.1234, .0311, .0687, .004, .0234, .33, .96, 1234.56789);
        for (var state : List.of(CatalystState.fresh(0), CatalystState.fresh(1), worn, new CatalystState(.0011, .0003, .0007, 1e-5, .0123, 0, 0, .25))) {
            assertEquals(state, through(CatalystStateCodec.CODEC, JsonOps.INSTANCE, state));
            assertEquals(state, through(CatalystStateCodec.CODEC, NbtOps.INSTANCE, state));
            assertEquals(state, through(CatalystStateCodec.STREAM_CODEC, state));
        }
        var record = MaterialCatalog.bundled().catalysts().designs().get(CatalystItem.REFERENCE);
        var pellet = Pellet.of(record.design(), MaterialCatalog.bundled().catalysts());
        var back = through(CatalystStateCodec.CODEC, NbtOps.INSTANCE, worn);
        assertEquals(Activity.of(pellet, worn).mouthFill(), Activity.of(pellet, back).mouthFill());
        double carrier = Regeneration.freeCarrier(MaterialCatalog.bundled().reactions());
        assertEquals(Regeneration.spent(pellet, worn, carrier), Regeneration.spent(pellet, back, carrier));
        assertEquals(Regeneration.plugged(pellet, worn, carrier), Regeneration.plugged(pellet, back, carrier));
    }

    /** The reduced share (final review FR-15) round trips; at 0 it is left out, so an item made before the field reads 0 and stacks with a new one. */
    @Test
    void aStateWithNoReducedShareReadsNone() {
        var stripped = new CatalystState(.1, .01, .02, .003, .2, .1, .8, 700, .15, 0);
        assertEquals(stripped, through(CatalystStateCodec.CODEC, NbtOps.INSTANCE, stripped));
        assertEquals(stripped, through(CatalystStateCodec.STREAM_CODEC, stripped));
        var old = CatalystStateCodec.CODEC.encodeStart(JsonOps.INSTANCE, new CatalystState(.1, .01, .02, .003, .2, .1, .8, 700)).getOrThrow().getAsJsonObject();
        assertFalse(old.has(CatalystStateCodec.REDUCED), "the item as it was saved before the field: " + old);
        assertEquals(new CatalystState(.1, .01, .02, .003, .2, .1, .8, 700, 0, 0), CatalystStateCodec.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow());
        old.addProperty(CatalystStateCodec.REDUCED, .3);
        assertTrue(CatalystStateCodec.CODEC.parse(JsonOps.INSTANCE, old).isError(), "more reduced than is not sulfided");
    }

    /** The share of the sites under hardened coke (batch 2026-12-25-catalyst-life) round trips; at 0 it is left out, so an item made before the field reads 0. */
    @Test
    void aStateWithNoHardenedShareReadsNone() {
        var aged = new CatalystState(.1, .01, .02, .003, .2, .1, .8, 700, .15, .37);
        assertEquals(aged, through(CatalystStateCodec.CODEC, NbtOps.INSTANCE, aged));
        assertEquals(aged, through(CatalystStateCodec.STREAM_CODEC, aged));
        var old = CatalystStateCodec.CODEC.encodeStart(JsonOps.INSTANCE, new CatalystState(.1, .01, .02, .003, .2, .1, .8, 700, .15, 0)).getOrThrow().getAsJsonObject();
        assertFalse(old.has(CatalystStateCodec.HARDENED), "the item as it was saved before the field: " + old);
        assertEquals(0, CatalystStateCodec.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow().hardened());
        old.addProperty(CatalystStateCodec.HARDENED, 1.2);
        assertTrue(CatalystStateCodec.CODEC.parse(JsonOps.INSTANCE, old).isError(), "more than all sites");
    }

    /** Equal states compare equal and encode equal; a state one bit apart in the mouth's share does not; -0.0 and 0.0 are one state. */
    @Test
    void equalStatesAreEqualAndOneBitApartAreNot() {
        var a = new CatalystState(.101, .021, .049, .004, .0234, .25, 1, 500);
        var same = new CatalystState(.101, .021, .049, .004, .0234, .25, 1, 500);
        assertEquals(CatalystStateCodec.CODEC.encodeStart(NbtOps.INSTANCE, a).getOrThrow(), CatalystStateCodec.CODEC.encodeStart(NbtOps.INSTANCE, same).getOrThrow());
        assertEquals(CatalystStateCodec.normal(a), CatalystStateCodec.normal(same));
        var bit = new CatalystState(.101, .021, .049, .004, Math.nextUp(.0234), .25, 1, 500);
        assertNotEquals(CatalystStateCodec.normal(a), CatalystStateCodec.normal(bit));
        var negative = new CatalystState(-0.0, 0, 0, 0, 0, 0, 1, 0);
        assertNotEquals(negative, CatalystState.fresh(1), "records compare doubles by bits");
        assertEquals(CatalystState.fresh(1), CatalystStateCodec.normal(negative));
        assertEquals(CatalystState.fresh(1), through(CatalystStateCodec.STREAM_CODEC, negative));
        assertEquals(CatalystStateCodec.normal(a), CatalystStateCodec.normal(CatalystStateCodec.normal(a)));
    }

    @Test
    void aStateOutOfRangeFails() {
        var json = CatalystStateCodec.CODEC.encodeStart(JsonOps.INSTANCE, CatalystState.fresh(1)).getOrThrow().getAsJsonObject();
        json.addProperty(CatalystStateCodec.SULFIDED, 1.5);
        assertTrue(CatalystStateCodec.CODEC.parse(JsonOps.INSTANCE, json).isError());
        json.addProperty(CatalystStateCodec.SULFIDED, 1);
        json.addProperty(CatalystStateCodec.COKE, -.01);
        assertTrue(CatalystStateCodec.CODEC.parse(JsonOps.INSTANCE, json).isError());
    }
}
