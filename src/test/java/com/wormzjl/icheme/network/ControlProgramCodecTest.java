package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The Program page's payloads (batch 2026-12-01-control-system, brief 5): each round-trips on {@code icheme-31}. */
class ControlProgramCodecTest {
    private static <T> T roundTrip(StreamCodec<? super RegistryFriendlyByteBuf, T> codec, T payload) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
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
    void theProgramEditAndThePressRoundTrip() {
        assertEquals("icheme-31", NetworkProtocol.VERSION);
        var program = new CompoundTag();
        program.putBoolean("enabled", true);
        program.putString("marker", "kept as sent: the server checks it");
        var edit = new ControlNetwork.ProgramEdit(7, 42, new UUID(3, 4), 11, program);
        assertEquals(edit, roundTrip(ControlNetwork.ProgramEdit.CODEC, edit));
        var drop = new ControlNetwork.ProgramEdit(7, 43, new UUID(3, 4), 12, null);
        assertEquals(drop, roundTrip(ControlNetwork.ProgramEdit.CODEC, drop), "an absent tag drops the program");
        var press = new ControlNetwork.ProgramPress(7, 44, new UUID(3, 4), "reset_button_16");
        assertEquals(press, roundTrip(ControlNetwork.ProgramPress.CODEC, press));
    }

    @Test
    void aPressNamesABlockOfAtMostSixteenCharacters() {
        var press = new ControlNetwork.ProgramPress(7, 44, new UUID(3, 4), "a_block_id_too_long");
        assertThrows(RuntimeException.class, () -> roundTrip(ControlNetwork.ProgramPress.CODEC, press));
    }

    @Test
    void aHostOpenRoundTrips() {
        for (boolean overview : new boolean[] {false, true}) {
            var open = new ControlNetwork.HostOpen(7, 123456789L, overview);
            assertEquals(open, roundTrip(ControlNetwork.HostOpen.CODEC, open));
        }
    }

    @Test
    void aBoxSelectionRoundTrips() {
        var select = new ControlNetwork.BoxSelect(7, new UUID(3, 4));
        assertEquals(select, roundTrip(ControlNetwork.BoxSelect.CODEC, select));
    }
}
