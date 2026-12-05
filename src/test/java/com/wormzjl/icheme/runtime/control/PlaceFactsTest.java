package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.network.ControlNetwork;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

/**
 * A console's tile places on its plant sheet (batch 2026-12-01-control-system, brief 13 step 3): the appended fact {@code places}
 * saved and loaded in its order, absent for none, a box holding none, a key with no tile kept up to 512, the oldest dropped; the
 * edit in one revision; the message's codec; the corpus image.
 */
class PlaceFactsTest {
    private static final String DIM = "minecraft:overworld";
    private static final UUID CONSOLE = new UUID(0, 2);

    private static ControlFacts.Panel console(Map<String, ControlFacts.Place> places) {
        return new ControlFacts.Panel(CONSOLE, DIM, BlockPos.ZERO, true, 4, ControlSettings.EMPTY, null, 0, List.of(), places);
    }

    @Test
    void aConsolesPlacesRoundTripInTheirOrderAndAreSavedOnlyWhereNotEmpty() {
        var places = new LinkedHashMap<String, ControlFacts.Place>();
        places.put("12", new ControlFacts.Place(28, 0));
        places.put("0,64,0", new ControlFacts.Place(112, -56));
        var panel = console(places);
        var loaded = ControlFacts.Panel.load(panel.save());
        assertEquals(panel, loaded);
        assertEquals(List.of("12", "0,64,0"), List.copyOf(loaded.places().keySet()), "oldest first");
        assertFalse(console(Map.of()).save().contains("places"));
        assertEquals(Map.of(), ControlFacts.Panel.load(console(Map.of()).save()).places());
    }

    @Test
    void theCorpusImageLoadsAndABoxOrADamagedListIsRefused() throws Exception {
        var image = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-places.snbt"))));
        var console = image.panel(CONSOLE);
        assertEquals(new ControlFacts.Place(112, 56), console.places().get("0,64,0"));
        assertEquals(new ControlFacts.Place(28, 0), console.places().get("12"));
        assertEquals(console, ControlFacts.Panel.load(console.save()));
        var trends = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-trends.snbt"))));
        assertEquals(Map.of(), trends.panel(CONSOLE).places(), "a record without places has none");
        assertThrows(IllegalArgumentException.class, () -> new ControlFacts.Panel(new UUID(0, 9), DIM, BlockPos.ZERO, false, 0, ControlSettings.EMPTY, null, 0,
                List.of(), Map.of("1", new ControlFacts.Place(0, 0))), "a box places nothing");
        var empty = console(Map.of("1", new ControlFacts.Place(0, 0))).save();
        empty.put("places", new ListTag());
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.Panel.load(empty), "an empty list is never saved");
        var twice = console(Map.of("1", new ControlFacts.Place(0, 0))).save();
        var entry = new CompoundTag();
        entry.putString("key", "1");
        entry.putInt("x", 2);
        entry.putInt("y", 2);
        twice.getList("places", 10).add(entry);
        assertThrows(IllegalArgumentException.class, () -> ControlFacts.Panel.load(twice), "a key twice");
    }

    @Test
    void theEditPlacesAndGivesBackInOneRevisionAndKeepsAtMost512() {
        var before = console(Map.of("1", new ControlFacts.Place(14, 14)));
        var after = ControlService.Intent.NONE.place(new ControlService.PlaceEdit("2", new ControlFacts.Place(28, 0)))
                .place(new ControlService.PlaceEdit("1", null)).apply(before);
        assertEquals(before.revision() + 1, after.revision());
        assertEquals(Map.of("2", new ControlFacts.Place(28, 0)), after.places());
        assertEquals(before.places(), ControlService.Intent.NONE.settings(ControlSettings.EMPTY).apply(before).places(), "a settings edit keeps them");
        Map<String, ControlFacts.Place> many = Map.of();
        for (int i = 0; i <= ControlFacts.Panel.PLACES; i++) many = ControlFacts.Panel.placed(many, "k" + i, new ControlFacts.Place(i, 0));
        assertEquals(ControlFacts.Panel.PLACES, many.size());
        assertFalse(many.containsKey("k0"), "the oldest dropped");
        // Placing a kept key again makes it the newest.
        many = ControlFacts.Panel.placed(many, "k1", new ControlFacts.Place(0, 0));
        many = ControlFacts.Panel.placed(many, "new", new ControlFacts.Place(0, 0));
        assertTrue(many.containsKey("k1"));
        assertFalse(many.containsKey("k2"));
    }

    @Test
    void theMessageRoundTripsAndRefusesALongKey() {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        var sent = new ControlNetwork.TilePlace(7, 42, 5, "0,64,0", false, 112, -56);
        ControlNetwork.TilePlace.CODEC.encode(buf, sent);
        assertEquals(sent, ControlNetwork.TilePlace.CODEC.decode(buf));
        var big = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        assertThrows(RuntimeException.class, () -> ControlNetwork.TilePlace.CODEC.encode(big, new ControlNetwork.TilePlace(7, 43, 5, "k".repeat(97), true, 0, 0)));
    }

    @Test
    void streamDefaultsAndOverridesPersistAndLayoutEditsStayIndependent() throws Exception {
        var image = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-streams.snbt"))));
        var before = image.panel(CONSOLE);
        var stored = before.streams().get("open:10");
        assertEquals("Crude charge", stored.defaultName());
        assertEquals("Feed 1", stored.name());
        assertEquals(List.of(new ControlFacts.Place(14, -28), new ControlFacts.Place(56, 70)), stored.route());

        var renamed = ControlFacts.Panel.styled(before.streams(), "open:10", "", null);
        var moved = ControlFacts.Panel.styled(renamed, "open:10", null, List.of(new ControlFacts.Place(56, 42)));
        var changed = ControlService.Intent.NONE.streams(moved).apply(before);
        assertEquals(before.revision() + 1, changed.revision());
        assertEquals(new ControlFacts.StreamStyle("Crude charge", "", List.of(new ControlFacts.Place(56, 42))), changed.streams().get("open:10"));
        assertEquals(changed, changed.withStreamDefaults(Map.of("open:10", "Don't overwrite")));
        assertEquals(changed, ControlFacts.Panel.load(changed.save()));
        assertFalse(console(Map.of()).save().contains("streamStyles"));
    }

    @Test
    void aGuardedRouteEditComparesTheQueuedRouteAndAllowsAnIndependentRename() {
        String stream = "wire:14";
        var original = List.of(new ControlFacts.Place(-28, 42));
        var styles = ControlFacts.Panel.styled(Map.of(), stream, "Diesel", original);
        var reset = new ControlService.StreamEdit(stream, null, List.of(), original);
        assertTrue(reset.matches(styles));
        var renamed = ControlFacts.Panel.styled(styles, stream, "Diesel product", null);
        assertTrue(reset.matches(renamed));
        var moved = ControlFacts.Panel.styled(renamed, stream, null, List.of(new ControlFacts.Place(14, 42)));
        assertFalse(reset.matches(moved));
        assertTrue(new ControlService.StreamEdit(stream, null, original, List.of()).matches(Map.of()));
    }
}
