package com.wormzjl.icheme.client.gui.tutorial.cards;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.tutorial.GuidePage;
import com.wormzjl.icheme.science.display.DisplayUnit;
import com.wormzjl.icheme.science.integrity.CorrosionLaw;
import com.wormzjl.icheme.science.tutorial.cards.CrudeContentsData;
import com.wormzjl.icheme.science.tutorial.guide.GuideFile;
import com.wormzjl.icheme.science.tutorial.guide.Progress;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The card contents (batch 2026-11-16-solute-reaction-system, WP9 P6): its rows are a vessel's Contents table's (the page's
 * labels, units and digits) on the recording's medium crude; every row has its line and its numbers come from the recording
 * and the corrosion law, temperatures in the client's unit; the rows are pressable and the step is done when all were; at
 * the design size and in the 320 by 240 window (the guide's 312 by 232) the table and every row's line stand inside the
 * drawing, uncut.
 */
class ContentsCardTest {
    private static final Measure M = Measure.fixed(6);
    private static final Map<String, String> LANG = lang();

    private static Map<String, String> lang() {
        try {
            var json = JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/icheme/lang/en_us.json"))).getAsJsonObject();
            var out = new HashMap<String, String>();
            for (var e : json.entrySet()) out.put(e.getKey(), e.getValue().getAsString());
            return out;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static final Function<String, String> TR = key -> {
        assertTrue(LANG.containsKey(key), "an English line for " + key);
        return LANG.get(key);
    };

    @Test
    void theRowsAreThePagesTableOfTheRecordedCrude() {
        var card = new Contents();
        assertEquals(List.of("salt", "hydrolysable", "sulfur", "asphaltenes", "resins", "nickel", "vanadium"), card.rows().stream().map(Contents.Row::id).toList());
        // As a generator of the medium crude's preset shows them (StockContentsTest.aGeneratorShowsWhatItMakes: 1.50, 15.0, 40.0, 4.00, 150.0).
        assertEquals(List.of("150.0 mg/kg", "15.2 mg/kg", "1.50 wt%", "4.00 wt%", "6.00 wt%", "15.0 mg/kg", "40.0 mg/kg"), card.rows().stream().map(Contents.Row::shown).toList());
        for (var key : card.textKeys()) TR.apply(key);
        assertEquals("medium_crude", CrudeContentsData.load().crude());
    }

    @Test
    void everyLineCarriesTheModelsNumbers() {
        assertTrue(new Contents().line(2, new Card.State(0, 0, 0, -1, Set.of(), Card.temperature(DisplayUnit.TemperatureUnit.KELVIN)), TR).contains("503 K"));
        var card = new Contents();
        var data = CrudeContentsData.load();
        var celsius = Card.State.of(0, 0);
        String salt = card.line(0, celsius, TR), sulfur = card.line(2, celsius, TR), asphaltenes = card.line(3, celsius, TR);
        assertTrue(salt.contains(String.format(java.util.Locale.ROOT, "pH %.2f", data.column().topPh())) && salt.contains(String.format(java.util.Locale.ROOT, "%.1f mm/y", data.column().topRate())), salt);
        assertTrue(sulfur.contains(Card.CELSIUS.apply(CorrosionLaw.sulfidationOnset())), sulfur);
        assertTrue(sulfur.contains(String.format(java.util.Locale.ROOT, "%.2f mm/y", data.column().bottomRate())) && sulfur.contains(String.format(java.util.Locale.ROOT, "%.1f kg", data.so2PerKgSulfur())), sulfur);
        assertTrue(asphaltenes.contains(Card.CELSIUS.apply(data.crackingKelvin())), asphaltenes);
        assertEquals("230 °C", Card.CELSIUS.apply(CorrosionLaw.sulfidationOnset()), "503 K");
        assertEquals("340 °C", Card.CELSIUS.apply(data.crackingKelvin()), "613 K");
        // In the client's unit: kelvin names no Celsius.
        var kelvin = new Card.State(0, 0, 0, -1, Set.of(), Card.temperature(DisplayUnit.TemperatureUnit.KELVIN));
        for (int i = 0; i < card.rows().size(); i++) {
            String line = card.line(i, kelvin, TR);
            assertFalse(line.contains("%s") || line.contains("°C"), line);
        }
    }

    @Test
    void theRowsArePressableAndTheStepIsDoneWhenAllWere() {
        var card = new Contents();
        assertEquals(Card.Control.NONE, card.control());
        assertFalse(card.done(0, Set.of(0, 1, 2, 3, 4, 5)));
        assertTrue(card.done(0, Set.of(0, 1, 2, 3, 4, 5, 6)));
        var guide = GuideFile.load();
        assertEquals(new com.wormzjl.icheme.science.tutorial.guide.Guide.Card(Contents.NAME), guide.step("crude/contents").media());
    }

    @Test
    void theTableAndEveryLineStandInsideTheDrawingUncut() {
        var card = new Contents();
        for (int[] size : new int[][]{{GuidePage.DESIGN_WIDTH, GuidePage.DESIGN_HEIGHT}, {312, 232}}) {
            var place = GuidePage.place(new GuidePage.Input(GuideFile.load(), Progress.NONE, "crude", "crude/contents"), size[0], size[1], M, TR, "Light panel").card();
            assertNotNull(place, "the card opens");
            var area = place.drawing();
            var hits = card.hits(area, 0);
            assertEquals(card.rows().size(), hits.size());
            int nameW = 0, valueW = 0;
            for (var r : card.rows()) {
                nameW = Math.max(nameW, M.width(TR.apply(r.labelKey())) + 12);
                valueW = Math.max(valueW, M.width(r.shown()));
            }
            // Names written out in full (owner, 2026-12-01): where a name and its value do not share the line, the rows hold
            // the names alone, each whole, and the pressed row's line leads with its value.
            boolean beside = card.beside(area.w(), M, TR);
            assertEquals(4 + nameW + 4 + valueW <= area.w() - 8, beside);
            assertTrue(4 + nameW <= area.w() - 8, size[0] + ": the name column fits");
            assertTrue(beside || size[0] < GuidePage.DESIGN_WIDTH, "names and values side by side at the design size");
            for (int i = 0; i < hits.size(); i++) {
                assertTrue(hits.get(i).rect().inside(area), size[0] + ": row " + i);
                for (int j = 0; j < i; j++) assertFalse(hits.get(i).rect().overlaps(hits.get(j).rect()));
            }
            int room = area.bottom() - (hits.getLast().rect().bottom() + 4);
            for (int i = 0; i < card.rows().size(); i++) {
                String text = card.text(Card.State.of(0, 0).withHit(i), beside, TR);
                if (!beside) assertTrue(text.startsWith(card.rows().get(i).shown()), "the value leads the line");
                int lines = M.wrap(text, area.w() - 8).size();
                assertTrue(lines * 10 - 2 <= room, size[0] + ": row " + i + "'s line, " + lines + " lines in " + room + " px, drawing " + area + ": " + M.wrap(text, area.w() - 8));
            }
        }
    }
}
