package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.tutorial.cards.PoreLifeData;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The tutorial card {@code pore}'s recording is the bed solve's and the wear laws' within 1e-9 ({@link PoreLifeRecorder} run again). */
class PoreLifeRecordingTest {
    @Test
    void theRecordingIsTheModel() {
        var now = PoreLifeRecorder.record();
        var file = PoreLifeData.load();
        assertEquals("", now.ended(), "the run reaches its span");
        assertEquals(now.pore(), file.pore(), 1e-9 * now.pore());
        assertEquals(now.carrier(), file.carrier(), 1e-9 * now.carrier());
        assertEquals(now.rows().size(), file.rows().size());
        for (int i = 0; i < now.rows().size(); i++) {
            var a = now.rows().get(i);
            var b = file.rows().get(i);
            String at = a.hours() + " h";
            assertEquals(a.hours(), b.hours(), 1e-9, at);
            assertEquals(a.core(), b.core(), 1e-9 * a.core(), at);
            assertEquals(a.mouth(), b.mouth(), 1e-9 * a.mouth(), at);
            assertEquals(a.burntMouth(), b.burntMouth(), 1e-9 * a.burntMouth(), at);
            assertEquals(a.plugged(), b.plugged(), at);
            assertEquals(a.spent(), b.spent(), at);
        }
    }
}
