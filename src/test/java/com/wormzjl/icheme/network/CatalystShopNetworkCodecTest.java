package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Set;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

/**
 * The catalyst shop's wire (batch 2026-12-12-catalyst-item-shop, C1.5), in the form of {@code EquipmentNetworkCodecTest}:
 * every payload crosses whole, the ids are distinct, a name longer than a design's name is refused on the wire, and an answer's
 * detail is clipped to what the wire carries.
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
        assertEquals("icheme-44", NetworkProtocol.VERSION);
        var save = new CatalystShopNetwork.SaveDesign(7, "Residue, second bed", DESIGN);
        assertEquals(save, roundTrip(CatalystShopNetwork.SaveDesign.STREAM_CODEC, save));
        var delete = new CatalystShopNetwork.DeleteDesign(7, "Residue, second bed");
        assertEquals(delete, roundTrip(CatalystShopNetwork.DeleteDesign.STREAM_CODEC, delete));
        for (var delivery : CatalystDesign.Delivery.values()) {
            var make = new CatalystShopNetwork.Make(7, DESIGN, 64, delivery);
            assertEquals(make, roundTrip(CatalystShopNetwork.Make.STREAM_CODEC, make));
        }
        var regenerate = new CatalystShopNetwork.Regenerate(7);
        assertEquals(regenerate, roundTrip(CatalystShopNetwork.Regenerate.STREAM_CODEC, regenerate));
        var answer = new CatalystShopNetwork.Answer(7, false, CatalystShopNetwork.REFUSED, "size_metres: in 8.0E-4 to 0.006, got 0.01");
        assertEquals(answer, roundTrip(CatalystShopNetwork.Answer.STREAM_CODEC, answer));
        var ids = Set.of(CatalystShopNetwork.SaveDesign.TYPE.id(), CatalystShopNetwork.DeleteDesign.TYPE.id(), CatalystShopNetwork.Make.TYPE.id(),
                CatalystShopNetwork.Regenerate.TYPE.id(), CatalystShopNetwork.Answer.TYPE.id());
        assertEquals(5, ids.size());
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

    @Test
    void aRefusalsDetailIsClippedToTheWire() {
        var answer = CatalystShopNetwork.Answer.refused(3, CatalystShopNetwork.REFUSED, "y".repeat(1000));
        assertEquals(256, answer.detail().length());
        assertEquals(answer, roundTrip(CatalystShopNetwork.Answer.STREAM_CODEC, answer));
        assertEquals("", CatalystShopNetwork.Answer.refused(3, CatalystShopNetwork.NOT_OPEN, null).detail());
    }
}
