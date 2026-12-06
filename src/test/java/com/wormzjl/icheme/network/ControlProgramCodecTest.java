package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.control.ControlFacts;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Program page's payloads (batch 2026-12-01-control-system, brief 5): each round-trips on {@code icheme-32}. */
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
        assertEquals("icheme-38", NetworkProtocol.VERSION);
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

    /** A console's browse (brief 10): its tab, the Tags page's kind, find text and page; the find text cut to its bound. */
    @Test
    void aConsolesBrowseRoundTrips() {
        var browse = new ControlNetwork.Browse(7, 2, 1, 1, 3, "hot tank", 4, 2, true);
        assertEquals(browse, roundTrip(ControlNetwork.Browse.CODEC, browse));
        assertEquals(new ControlNetwork.Browse(7, 2, 1, 0, 0, "", 0, 0, false), roundTrip(ControlNetwork.Browse.CODEC, new ControlNetwork.Browse(7, 2, 1)));
        assertEquals(32, new ControlNetwork.Browse(7, 0, 0, 1, 0, "x".repeat(40), 0, 0, false).find().length());
        var stream = new ControlNetwork.Browse(7, 2, 1, 0, 0, "", 0, 0, false, null, "", "", "wire:17");
        assertEquals(stream, roundTrip(ControlNetwork.Browse.CODEC, stream));
    }

    @Test
    void aBoxSelectionRoundTrips() {
        var select = new ControlNetwork.BoxSelect(7, new UUID(3, 4));
        assertEquals(select, roundTrip(ControlNetwork.BoxSelect.CODEC, select));
    }

    @Test
    void aDcsStreamEditRoundTripsItsSingleFacet() {
        for (var edit : List.of(
                new ControlNetwork.StreamEdit(7, 3, 5, "open:10", "Crude charge", null),
                new ControlNetwork.StreamEdit(7, 4, 5, "wire:14", null, List.of(new ControlFacts.Place(-28, 42))),
                new ControlNetwork.StreamEdit(7, 5, 5, "wire:14", null, List.of()),
                new ControlNetwork.StreamEdit(7, 6, 5, "wire:14", null, List.of(), List.of(new ControlFacts.Place(-28, 42))),
                new ControlNetwork.StreamEdit(7, 7, 5, "wire:14", null, List.of(new ControlFacts.Place(-28, 42)), List.of()))) {
            assertEquals(edit, roundTrip(ControlNetwork.StreamEdit.CODEC, edit));
        }
    }
}
