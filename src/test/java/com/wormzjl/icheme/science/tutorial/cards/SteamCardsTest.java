package com.wormzjl.icheme.science.tutorial.cards;

import com.wormzjl.icheme.client.gui.tutorial.cards.Blowdown;
import com.wormzjl.icheme.client.gui.tutorial.cards.WaterCard;
import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The steam chapter's cards (steam generation batch, WP10): the blowdown card's numbers are plan section 1.3's table on the
 * boiler law's constants at the plan's 40 kW/m², and the card's shell boiler at its rating takes the hours as one over its flux, and the boiler unit's measured blowdown at the default target (BUILD_REVIEW.md WP3: 0.038061 of
 * the steam, 110/2890); the water card concentrates both tags as one over the water left.
 */
class SteamCardsTest {
    @Test
    void theDefaultTargetGivesThePlansRow() {
        var k = BlowdownCase.of(BoilerLaws.TDS_DEFAULT, BlowdownCase.PLAN_FLUX);
        assertEquals(27.3, k.cycles(), .05);
        assertEquals(110.0 / 2890, k.blowdown(), 1e-12, "the law at steady state, f/(c − f)");
        assertEquals(.038061, k.blowdown(), 1e-5, "the boiler unit's measured share");
        assertEquals(.005, k.heatLost(), .0005);
        assertEquals(2.2e-3, k.sludge(), .1e-3);
        assertEquals(.28, k.deposited(), .005);
        assertEquals(505, k.hoursToFouled(), 1);
        var shell = BlowdownCase.of(BoilerLaws.TDS_DEFAULT);
        assertEquals(k.hoursToFouled() * BlowdownCase.PLAN_FLUX / com.wormzjl.icheme.science.equipment.ShellBoilerDesign.RATED_FLUX, shell.hoursToFouled(), 1e-9,
                "the card's shell boiler at its rating: the hours as one over the flux");
        assertEquals(k.blowdown(), shell.blowdown(), 0, "the flux moves no balance");
    }

    @Test
    void thePlansOtherTargetsHoldAndAHigherTargetScalesSooner() {
        double[][] rows = {{1500e-6, 13.6, .079, 867}, {2500e-6, 22.7, .046, 577}, {3500e-6, 31.8, .032, 454}};
        for (var row : rows) {
            var k = BlowdownCase.of(row[0], BlowdownCase.PLAN_FLUX);
            assertEquals(row[1], k.cycles(), .05, "cycles at " + row[0]);
            assertEquals(row[2], k.blowdown(), .0005, "blowdown at " + row[0]);
            assertEquals(row[3], k.hoursToFouled(), 1, "hours at " + row[0]);
        }
        var card = new Blowdown();
        double last = Double.POSITIVE_INFINITY, water = Double.POSITIVE_INFINITY;
        for (int i = 0; i < Blowdown.STEPS; i++) {
            var k = card.at(i / (double) (Blowdown.STEPS - 1));
            assertEquals(500e-6 * (i + 1), k.target(), 1e-12, "every 500 mg/kg");
            assertTrue(k.hoursToFouled() < last && k.blowdown() < water);
            last = k.hoursToFouled();
            water = k.blowdown();
        }
        assertThrows(IllegalArgumentException.class, () -> BlowdownCase.of(BlowdownCase.FEED_SALTS));
        assertEquals(.12, Blowdown.MOST_BLOWDOWN, 1e-12, "B_max at the design load");
        assertTrue(card.at(1 / 9.0).blowdown() > Blowdown.MOST_BLOWDOWN && card.at(2 / 9.0).blowdown() < Blowdown.MOST_BLOWDOWN, "500 and 1000 mg/kg pass the valve's limit, 1500 does not");
    }

    @Test
    void theWaterCardConcentratesBothTagsOverTheWaterLeft() {
        assertEquals(0, WaterCard.boiled(0));
        assertEquals(.9, WaterCard.boiled(1), 1e-12);
        assertEquals(1.1e-3, WaterCard.concentrated(BlowdownCase.FEED_HARDNESS, WaterCard.boiled(1)), 1e-12, "ten times the intake's");
        assertEquals(BlowdownCase.FEED_SALTS, BlowdownCase.FEED_HARDNESS, "the intake's two tags, 110 mg/kg each");
    }
}
