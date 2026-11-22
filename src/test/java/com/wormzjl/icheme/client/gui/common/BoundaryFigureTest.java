package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Connection;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Face;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Flow;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Input;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Instrument;
import com.wormzjl.icheme.client.gui.common.BoundaryFigure.Kind;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoundaryFigureTest {
    private static final Measure MEASURE = Measure.fixed(6);

    @Test void sixFacesRemainIndividuallyClickableInTheCompactPane() {
        var area = new Rect(8, 100, 112, 66);
        var connections = Arrays.stream(Face.values()).map(f -> connection(f, Flow.OUT)).toList();
        var figure = BoundaryFigure.layout(area, new Input(Kind.GENERATOR, connections,
                List.of(new Instrument("FT", List.of("Flowmeter"))), true, List.of()), MEASURE);
        var found = new HashSet<String>();
        boolean instrumentFound = false;
        for (int x = area.x(); x < area.right(); x++) {
            for (int y = area.y(); y < area.bottom(); y++) {
                String key = figure.hit(x, y);
                if (key != null) {
                    found.add(key);
                    assertEquals(List.of(key), figure.tip(x, y));
                } else if (figure.tip(x, y).equals(List.of("Flowmeter"))) {
                    instrumentFound = true;
                }
            }
        }
        assertEquals(new HashSet<>(connections.stream().map(Connection::key).toList()), found);
        assertTrue(instrumentFound);
    }

    @Test void onlyTheAttachedStackInletSelectsAStream() {
        var area = new Rect(10, 20, 102, 114);
        for (var flow : List.of(Flow.IN, Flow.IDLE, Flow.UNAVAILABLE)) {
            var data = new Input(Kind.STEEL_CHIMNEY, List.of(connection(Face.WEST, flow)), List.of(),
                    flow == Flow.IN, List.of("Atmospheric release"));
            var figure = BoundaryFigure.layout(area, data, MEASURE);
            int centreX = area.x() + area.w() / 2, centreY = area.y() + area.h() / 2;
            assertEquals("WEST", figure.hit(centreX - 35, centreY + 24));
            assertNull(figure.hit(centreX + 35, centreY + 24));
            assertNull(figure.hit(centreX, centreY - 36));
            assertEquals(List.of("Atmospheric release"), figure.tip(centreX, centreY - 36));
        }
    }

    @Test void aTallerPaneMovesTheSchematicByHalfItsExtraHeight() {
        var data = new Input(Kind.FLARE, List.of(connection(Face.EAST, Flow.IN)), List.of(), true, List.of("Flaring"));
        var standard = BoundaryFigure.layout(new Rect(10, 20, 102, 114), data, MEASURE);
        var tall = BoundaryFigure.layout(new Rect(10, 20, 102, 360), data, MEASURE);
        assertNotNull(standard.hit(96, 101));
        assertNull(tall.hit(96, 101));
        assertEquals(standard.hit(96, 101), tall.hit(96, 224));
        assertEquals(standard.tip(61, 37), tall.tip(61, 160));
    }

    private static Connection connection(Face face, Flow flow) {
        String key = face.name();
        return new Connection(key, face, flow, key.substring(0, 1), List.of(key));
    }
}
