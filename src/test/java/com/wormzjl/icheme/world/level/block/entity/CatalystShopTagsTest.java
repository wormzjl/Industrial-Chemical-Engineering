package com.wormzjl.icheme.world.level.block.entity;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.science.catalyst.CatalystJson;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import org.junit.jupiter.api.Test;

/**
 * The designs a catalyst shop keeps (batch 2026-12-12-catalyst-item-shop, C1.3) are facts: they write and read back whole, an
 * entry this build cannot read is kept and written back, never dropped, and every corpus image reads as it was saved.
 */
class CatalystShopTagsTest {
    private static final Path CORPUS = Path.of("src/test/resources/compat/catalyst-shop");

    private static List<CatalystShopTags.Entry> entries() {
        var out = new ArrayList<CatalystShopTags.Entry>();
        for (var record : MaterialCatalog.bundled().catalysts().designs().values()) out.add(new CatalystShopTags.Entry(record.id(), record.design()));
        return out;
    }

    @Test
    void designsWriteAndReadBackWhole() {
        var entries = entries();
        var read = CatalystShopTags.read(CatalystShopTags.write(entries, List.of()));
        assertEquals(entries, read.designs());
        assertTrue(read.unread().isEmpty() && read.repairs().isEmpty(), read.repairs().toString());
    }

    /** A design out of range, a missing design and a second entry of one name are kept unread, in order after the readable ones, and written back. */
    @Test
    void anEntryNotReadIsKeptAndWrittenBack() {
        var entries = entries();
        var list = CatalystShopTags.write(entries, List.of());
        var broken = list.getCompound(0).copy();
        broken.putString(CatalystShopTags.NAME, "Broken");
        broken.getCompound(CatalystShopTags.DESIGN).putDouble("size_metres", 1);
        var missing = new CompoundTag();
        missing.putString(CatalystShopTags.NAME, "Missing");
        var twice = list.getCompound(1).copy();
        list.add(broken);
        list.add(missing);
        list.add(twice);
        var read = CatalystShopTags.read(list);
        assertEquals(entries, read.designs());
        assertEquals(List.of(broken, missing, twice), read.unread());
        assertEquals(3, read.repairs().size());
        var again = CatalystShopTags.read(CatalystShopTags.write(read.designs(), read.unread()));
        assertEquals(read.designs(), again.designs());
        assertEquals(read.unread(), again.unread());
    }

    @Test
    void aNameOutsideItsLengthIsRefused() {
        var design = entries().getFirst().design();
        assertThrows(IllegalArgumentException.class, () -> new CatalystShopTags.Entry(" ", design));
        assertThrows(IllegalArgumentException.class, () -> new CatalystShopTags.Entry("x".repeat(65), design));
    }

    /** Every corpus image's saved entry reads with no repair, to the design recorded beside it in the records' JSON form. */
    @Test
    void everyCorpusImageReadsAsItWasSaved() throws IOException, com.mojang.brigadier.exceptions.CommandSyntaxException {
        int images = 0;
        try (var files = Files.list(CORPUS)) {
            for (var file : files.sorted().toList())
                for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) continue;
                    var entry = TagParser.parseTag(line);
                    var list = new ListTag();
                    list.add(entry.getCompound("Saved"));
                    var read = CatalystShopTags.read(list);
                    assertEquals(List.of(), read.repairs(), file + ": " + line);
                    var expected = CatalystJson.design(JsonParser.parseString(entry.getString("Expected")).getAsJsonObject(), false);
                    assertEquals(expected, read.designs().getFirst().design(), file.toString());
                    assertEquals(entry.getCompound("Saved").getString(CatalystShopTags.NAME), read.designs().getFirst().name());
                    images++;
                }
        }
        assertTrue(images >= 2, "the corpus images: " + images);
    }
}
