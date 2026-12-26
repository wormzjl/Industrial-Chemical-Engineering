package com.wormzjl.icheme.world.item;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/**
 * The adsorbent item (batch 2026-12-25-pressure-swing-adsorption, W1): its id component round trips; its name is the
 * adsorbent's, its id where the language has none; its tooltip names each process the adsorbent serves. That two ids do not
 * stack needs a registered item: {@code AdsorberGameTests}.
 */
class AdsorbentItemTest {
    private static String key(Component line) {
        return assertInstanceOf(TranslatableContents.class, line.getContents()).getKey();
    }

    @Test
    void theIdRoundTripsThroughJsonNbtAndBytes() {
        for (var id : MaterialCatalog.bundled().adsorbents().adsorbents().keySet()) {
            var codec = AdsorbentItem.ID_CODEC;
            assertEquals(id, codec.parse(JsonOps.INSTANCE, codec.encodeStart(JsonOps.INSTANCE, id).getOrThrow()).getOrThrow());
            assertEquals(id, codec.parse(NbtOps.INSTANCE, codec.encodeStart(NbtOps.INSTANCE, id).getOrThrow()).getOrThrow());
            var bytes = Unpooled.buffer();
            try {
                AdsorbentItem.ID_STREAM_CODEC.encode(bytes, id);
                assertEquals(id, AdsorbentItem.ID_STREAM_CODEC.decode(bytes));
                assertFalse(bytes.isReadable());
            } finally {
                bytes.release();
            }
        }
    }

    @Test
    void theNameIsTheAdsorbentsAndTheTooltipNamesItsProcesses() throws Exception {
        var catalog = MaterialCatalog.bundled().adsorbents();
        var english = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/icheme/lang/en_us.json"))).getAsJsonObject();
        for (var id : catalog.adsorbents().keySet()) {
            assertTrue(english.has(key(AdsorbentItem.name(id))), id + " has an English name");
            for (var line : AdsorbentItem.lines(id, catalog)) assertTrue(english.has(key(line)), key(line));
        }
        for (var process : catalog.processes().values()) {
            var served = AdsorbentItem.processes(process.adsorbent(), catalog).stream().map(AdsorbentItemTest::key).toList();
            assertTrue(served.contains("gui.icheme.adsorption_process." + process.id()), process.id() + " in " + served);
            for (var key : served) assertTrue(english.has(key), key);
        }
        assertEquals(List.of("gui.icheme.adsorption_process.hydrogen_purification"),
                AdsorbentItem.processes("activated_carbon", catalog).stream().map(AdsorbentItemTest::key).toList(), "only the process that runs on it");
        assertEquals("tooltip.icheme.adsorbent.blank", key(AdsorbentItem.lines("", catalog).getFirst()));
        assertEquals("unknown_solid", ((TranslatableContents) AdsorbentItem.name("unknown_solid").getContents()).getFallback(), "an id with no name shows itself");
        assertEquals(List.of(), AdsorbentItem.lines("unknown_solid", catalog));
    }
}
