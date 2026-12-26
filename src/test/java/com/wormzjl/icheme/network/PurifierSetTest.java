package com.wormzjl.icheme.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.network.FluidNetwork.PurifierSets;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec;
import com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Purifier;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An adsorber set's settings on its page's edit form (batch 2026-12-25-pressure-swing-adsorption, W1 and W3). */
class PurifierSetTest {
    private static final Purifier HELD = new Purifier(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, .8, 1, false);
    private static final FluidDeviceSpec SPEC = new FluidDeviceSpec(1, 298.15, 101325, new double[]{1}).withPurifier(HELD);

    private static Purifier set(Purifier asked) {
        return FluidNetwork.purifierSet(SPEC, PurifierSets.of(asked), 4).purifier();
    }

    private static PurifierSets sets(double product, double tail, double seconds, double volumes, double purge, int equalizations) {
        return new PurifierSets(product, tail, Purifier.StepMode.TIME, seconds, volumes, purge, equalizations, true);
    }

    private static void refused(String reason, PurifierSets asked, int beds) {
        assertEquals(reason, assertThrows(IllegalArgumentException.class, () -> FluidNetwork.purifierSet(SPEC, asked, beds)).getMessage());
    }

    @Test
    void eachSettingsEditKeepsTheOthers() {
        for (var asked : List.of(new Purifier(60e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, .8, 1, false), new Purifier(145.5e5, 5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, .8, 1, false),
                new Purifier(145.5e5, 2.5e5, Purifier.StepMode.TIME, 240, 2.25, .8, 1, false), new Purifier(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 60, 2.25, .8, 1, false),
                new Purifier(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 1.5, .8, 1, false), new Purifier(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, 1.1, 1, false),
                new Purifier(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, .8, Purifier.MOST_EQUALIZATIONS, false), new Purifier(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, .8, 1, true)))
            assertEquals(asked, set(asked));
        assertEquals(new Purifier(60e5), FluidNetwork.purifierSet(SPEC.withPurifier(Purifier.NONE), PurifierSets.of(new Purifier(60e5)), 4).purifier(), "a new set takes the defaults");
    }

    @Test
    void aSettingOutsideItsRangeIsRefusedWithItsReason() {
        refused("The product pressure set must lie above 0 bar and at most 201 bar", sets(0, 2.5e5, 240, 2.25, .8, 1), 4);
        refused("The product pressure set must lie above 0 bar and at most 201 bar", sets(202e5, 2.5e5, 240, 2.25, .8, 1), 4);
        refused("The tail gas pressure set must be at least 0.05 bar", sets(145.5e5, 4e3, 240, 2.25, .8, 1), 4);
        refused("The adsorption time must lie from 10 to 3600 s", sets(145.5e5, 2.5e5, 9, 2.25, .8, 1), 4);
        refused("The adsorption time must lie from 10 to 3600 s", sets(145.5e5, 2.5e5, Double.NaN, 2.25, .8, 1), 4);
        refused("The feed per step must lie from 0.2 to 20 bed volumes", sets(145.5e5, 2.5e5, 240, .1, .8, 1), 4);
        refused("The purge ratio must lie from 0 to 3", sets(145.5e5, 2.5e5, 240, 2.25, 3.1, 1), 4);
        refused("Missing what ends a step", new PurifierSets(145.5e5, 2.5e5, null, 240, 2.25, .8, 1, true), 4);
    }

    @Test
    void theTailIsHeldToHalfTheProductsPressureWhereEitherIsEdited() {
        refused("The tail gas pressure set must be at most half the product's", sets(145.5e5, 80e5, 240, 2.25, .8, 1), 4);
        refused("The tail gas pressure set must be at most half the product's", sets(4e5, 2.5e5, 240, 2.25, .8, 1), 4);
        assertEquals(72e5, FluidNetwork.purifierSet(SPEC, sets(145.5e5, 72e5, 240, 2.25, .8, 1), 4).purifier().tailSet());
        var narrow = SPEC.withPurifier(new Purifier(2e5));
        assertEquals(.5, FluidNetwork.purifierSet(narrow, PurifierSets.of(new Purifier(2e5, Purifier.TAIL, Purifier.StepMode.TIME, 150, 1.4, .5, -1, true)), 4).purifier().purge(), "the pressures it holds stay as stored");
    }

    @Test
    void theEqualizationsStopAtWhatTheBedsRun() {
        assertEquals(2, FluidNetwork.purifierSet(SPEC, sets(145.5e5, 2.5e5, 240, 2.25, .8, 2), 4).purifier().equalizations());
        refused("4 beds run at most 2 equalizations", sets(145.5e5, 2.5e5, 240, 2.25, .8, 3), 4);
        refused("2 beds run at most 1 equalization", sets(145.5e5, 2.5e5, 240, 2.25, .8, 2), 2);
        refused("4 beds run at most 2 equalizations", sets(145.5e5, 2.5e5, 240, 2.25, .8, -2), 4);
        assertEquals(1, FluidNetwork.purifierSet(SPEC, sets(145.5e5, 2.5e5, 240, 2.25, .8, 1), 0).purifier().equalizations(), "beds not known: the set it holds stands");
    }

    /** Two menus' drafts of one set: each changes only what its player touched. */
    @Test
    void aFormLeavesWhatItsPlayerDidNotTouch() {
        var published = PurifierSets.of(HELD);
        var purge = new PurifierSets(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, 1.5, 1, false);
        var run = new PurifierSets(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, .8, 1, true);
        var both = FluidNetwork.mergeEdits(FluidNetwork.mergeEdits(controls(published), controls(published), controls(purge)), controls(published), controls(run)).purifier();
        assertEquals(new PurifierSets(145.5e5, 2.5e5, Purifier.StepMode.FEED_VOLUME, 240, 2.25, 1.5, 1, true), both);
    }

    private static FluidNetwork.Controls controls(PurifierSets sets) {
        return new FluidNetwork.Controls(300, 101325, .05, .000045, .01, 500000, new double[]{1}).withPurifier(sets);
    }
}
