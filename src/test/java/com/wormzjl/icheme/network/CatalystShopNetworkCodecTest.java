package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.world.level.block.entity.CatalystShopTags;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

/**
 * The catalyst shop's wire (batch 2026-12-12-catalyst-item-shop, C1.5), in the form of {@code EquipmentNetworkCodecTest}:
 * every payload crosses whole, the ids are distinct, a name longer than a design's name is refused on the wire, the designs'
 * list is bounded on both sides, and an answer's detail is clipped to what the wire carries.
 */
class CatalystShopNetworkCodecTest {
    private static final CatalystDesign DESIGN = MaterialCatalog.bundled().catalysts().designs().values().iterator().next().design();

    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T payload) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buffer, payload);
            var read = codec.decode(buffer);
            assertEquals(0, buffer.readableBytes());
            return read;
        } finally {
            buffer.release();
        }
    }

    @Test
    void everyPayloadRoundTrips() {
        assertEquals("icheme-52", NetworkProtocol.VERSION);
        var save = new CatalystShopNetwork.SaveDesign(7, "Residue, second bed", DESIGN);
        assertEquals(save, roundTrip(CatalystShopNetwork.SaveDesign.STREAM_CODEC, save));
        var delete = new CatalystShopNetwork.DeleteDesign(7, "Residue, second bed");
        assertEquals(delete, roundTrip(CatalystShopNetwork.DeleteDesign.STREAM_CODEC, delete));
        var make = new CatalystShopNetwork.Make(7, DESIGN, 64);
        assertEquals(make, roundTrip(CatalystShopNetwork.Make.STREAM_CODEC, make));
        var adsorbent = new CatalystShopNetwork.MakeAdsorbent(7, "carbon_molecular_sieve", 64);
        assertEquals(adsorbent, roundTrip(CatalystShopNetwork.MakeAdsorbent.STREAM_CODEC, adsorbent));
        var regenerate = new CatalystShopNetwork.Regenerate(7);
        assertEquals(regenerate, roundTrip(CatalystShopNetwork.Regenerate.STREAM_CODEC, regenerate));
        var answer = new CatalystShopNetwork.Answer(7, false, CatalystShopNetwork.REFUSED, "size_metres: in 8.0E-4 to 0.006, got 0.01");
        assertEquals(answer, roundTrip(CatalystShopNetwork.Answer.STREAM_CODEC, answer));
        var designs = new CatalystShopNetwork.Designs(7, java.util.List.of(new CatalystShopTags.Entry("Residue, second bed", DESIGN), new CatalystShopTags.Entry("Spare", DESIGN)));
        assertEquals(designs, roundTrip(CatalystShopNetwork.Designs.STREAM_CODEC, designs));
        var none = new CatalystShopNetwork.Designs(7, java.util.List.of());
        assertEquals(none, roundTrip(CatalystShopNetwork.Designs.STREAM_CODEC, none));
        var ids = Set.of(CatalystShopNetwork.SaveDesign.TYPE.id(), CatalystShopNetwork.DeleteDesign.TYPE.id(), CatalystShopNetwork.Make.TYPE.id(), CatalystShopNetwork.MakeAdsorbent.TYPE.id(),
                CatalystShopNetwork.Regenerate.TYPE.id(), CatalystShopNetwork.Answer.TYPE.id(), CatalystShopNetwork.Designs.TYPE.id());
        assertEquals(7, ids.size());
        assertEquals("icheme:catalyst_shop_make_adsorbent", CatalystShopNetwork.MakeAdsorbent.TYPE.id().toString());
    }

    @Test
    void aNameLongerThanADesignsNameIsRefused() {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeVarInt(7);
            buffer.writeUtf("x".repeat(CatalystDesign.LONGEST_NAME + 1));
            assertThrows(DecoderException.class, () -> CatalystShopNetwork.DeleteDesign.STREAM_CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    /** An adsorbent id of the longest length crosses; one character more is refused on both sides. */
    @Test
    void anAdsorbentIdOverTheMostFailsBothWays() {
        int most = CatalystShopNetwork.LONGEST_ADSORBENT;
        assertEquals(64, most);
        var whole = new CatalystShopNetwork.MakeAdsorbent(7, "x".repeat(most), 1);
        assertEquals(whole, roundTrip(CatalystShopNetwork.MakeAdsorbent.STREAM_CODEC, whole));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            assertThrows(io.netty.handler.codec.EncoderException.class, () -> CatalystShopNetwork.MakeAdsorbent.STREAM_CODEC.encode(buffer, new CatalystShopNetwork.MakeAdsorbent(7, "x".repeat(most + 1), 1)));
            buffer.clear();
            buffer.writeVarInt(7);
            buffer.writeUtf("x".repeat(most + 1));
            buffer.writeVarInt(1);
            assertThrows(DecoderException.class, () -> CatalystShopNetwork.MakeAdsorbent.STREAM_CODEC.decode(buffer));
        } finally {
            buffer.release();
        }
    }

    /** The designs' list is bounded on both sides: over {@link CatalystShopTags#MOST} entries, or an entry the design check refuses. */
    @Test
    void aListOverTheMostOrARefusedEntryFailsBothWays() {
        var many = new java.util.ArrayList<CatalystShopTags.Entry>();
        for (int i = 0; i <= CatalystShopTags.MOST; i++) many.add(new CatalystShopTags.Entry("Design " + i, DESIGN));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            assertThrows(io.netty.handler.codec.EncoderException.class, () -> CatalystShopNetwork.writeEntries(buffer, many));
            buffer.clear();
            buffer.writeVarInt(CatalystShopTags.MOST + 1);
            assertThrows(DecoderException.class, () -> CatalystShopNetwork.readEntries(buffer));
            // An entry out of its ranges: a size of 9 mm, written past the check as a forged list would be.
            var d = DESIGN;
            var wide = new CatalystDesign(d.name(), d.form(), 9e-3, d.lengthRatio(), d.support(), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(),
                    d.loadings(), d.additives(), d.preparation(), d.zeolite(), d.delivery(), d.texture());
            assertThrows(io.netty.handler.codec.EncoderException.class, () -> CatalystShopNetwork.writeEntries(buffer, java.util.List.of(new CatalystShopTags.Entry("Wide", wide))));
            buffer.clear();
            buffer.writeVarInt(1);
            buffer.writeUtf("Wide", CatalystDesign.LONGEST_NAME);
            com.wormzjl.icheme.world.item.CatalystDesignCodec.STREAM_CODEC.encode(buffer, wide);
            assertThrows(DecoderException.class, () -> CatalystShopNetwork.readEntries(buffer));
        } finally {
            buffer.release();
        }
    }

    @Test
    void aRefusalsDetailIsClippedToTheWire() {
        var answer = CatalystShopNetwork.Answer.refused(3, CatalystShopNetwork.REFUSED, "y".repeat(1000));
        assertEquals(256, answer.detail().length());
        assertEquals(answer, roundTrip(CatalystShopNetwork.Answer.STREAM_CODEC, answer));
        assertEquals("", CatalystShopNetwork.Answer.refused(3, CatalystShopNetwork.NOT_OPEN, null).detail());
    }
}
