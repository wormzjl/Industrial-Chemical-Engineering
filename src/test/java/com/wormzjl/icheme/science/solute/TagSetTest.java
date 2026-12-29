package com.wormzjl.icheme.science.solute;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;

/** {@link TagSet} and {@link TagModel} (batch 2026-11-16-solute-reaction-system, WP2a steps 1 and 2). */
class TagSetTest {
    @Test void defaultsAreTheProfileTimesTheCarrierMass() {
        var set = TagSet.defaults(new double[][]{{.01, 0, .5}, {0, .002, 0}}, new double[]{2, 3, 0}, new double[]{.1, .2, .018});
        assertEquals(2, set.tags()); assertEquals(3, set.carriers());
        assertEquals(.01 * 2 * .1, set.get(0, 0)); assertEquals(0, set.get(0, 2), "no moles, no amount");
        assertEquals(.002 * 3 * .2, set.get(1, 1));
        assertEquals(.01 * 2 * .1, set.total(0));
        var none = TagSet.defaults(new double[0][], new double[]{1, 2}, new double[]{.1, .2});
        assertEquals(0, none.tags()); assertEquals(2, none.carriers(), "a model without tags keeps its carriers"); assertTrue(none.zero());
    }

    @Test void plusAddsPerTagAndCarrier() {
        var a = TagSet.of(new double[][]{{1, 2}, {3, 4}}); var b = TagSet.of(new double[][]{{.5, 0}, {0, .25}});
        assertEquals(TagSet.of(new double[][]{{1.5, 2}, {3, 4.25}}), a.plus(b));
        assertThrows(IllegalArgumentException.class, () -> a.plus(TagSet.of(new double[][]{{1, 2, 3}, {1, 2, 3}})));
        assertThrows(IllegalArgumentException.class, () -> a.plus(TagSet.of(new double[][]{{1, 2}})));
    }

    @Test void rescaledKeepsTheContentPerKgAndGivesZeroWhereNothingWasHeld() {
        var set = TagSet.of(new double[][]{{1, 2, 3}});
        var scaled = set.rescaled(new double[]{2, 0, 4}, new double[]{1, 5, 8});
        assertEquals(.5, scaled.get(0, 0)); assertEquals(0, scaled.get(0, 1), "a column without moles before gives 0"); assertEquals(6, scaled.get(0, 2));
        assertThrows(IllegalArgumentException.class, () -> set.rescaled(new double[]{1, 1}, new double[]{1, 1}));
    }

    @Test void refusesARaggedNonFiniteOrNegativeArrayAndCopiesIn() {
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{1, 2}, {3}}));
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{Double.NaN}}));
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{Double.POSITIVE_INFINITY}}));
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{-1e-300}}));
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{1}}, 2));
        var source = new double[][]{{1, 2}};
        var set = TagSet.of(source); source[0][0] = 9;
        assertEquals(1, set.get(0, 0), "of copies");
        set.kg()[0][1] = 9;
        assertEquals(2, set.get(0, 1), "kg() is a copy");
    }

    /**
     * A row of zeros is one shared array (batch 2026-12-23-codebase-optimization): no array given in or out is it, a zero of
     * the other sign keeps its bit, and every operation gives what a row of its own gives.
     */
    @Test void aSharedRowOfZerosIsNeverTheCallersAndKeepsEveryBit() {
        var source = new double[][]{{0, 0}, {1, 2}};
        var set = TagSet.of(source); source[0][1] = 9;
        assertEquals(0, set.get(0, 1), "of copies a row of zeros too");
        set.kg()[0][1] = 9;
        assertEquals(TagSet.of(new double[][]{{0, 0}, {1, 2}}), set, "kg() gives a row of its own");
        assertEquals(TagSet.of(new double[][]{{0, 0}, {3, 4}}), TagSet.adopt(new double[][]{null, {3, 4}}, 2, null), "a null row is zeros");
        assertThrows(IllegalArgumentException.class, () -> TagSet.adopt(new double[][]{{0, 0, 0}}, 2, null));
        assertThrows(IllegalArgumentException.class, () -> TagSet.adopt(new double[][]{{0, -1}}, 2, null));
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{0, 0}, {0}}), "a ragged row of zeros");
        assertEquals(Double.doubleToRawLongBits(-0.), Double.doubleToRawLongBits(TagSet.of(new double[][]{{-0., 0}}).get(0, 0)));
        assertEquals(TagSet.of(new double[][]{{0, 0, 0}, {2, 0, 1}}), set.mapped(new int[]{2, 0}, 3));
        assertEquals(TagSet.of(new double[][]{{0, 0}, {2, 4}}), set.plus(set));
        assertThrows(IllegalStateException.class, () -> set.mapped(new int[]{0, -1}, 1), "an amount of a compound the list lacks");
        assertEquals(TagSet.of(new double[][]{{0, 0}, {.5, 0}}), TagSet.defaults(new double[][]{{0, 0}, {.5, 0}}, new double[]{1, 1}, new double[]{1, 1}));
    }

    @Test void equalityIsOnTheBits() {
        assertEquals(TagSet.of(new double[][]{{1, 2}}), TagSet.of(new double[][]{{1, 2}}));
        assertEquals(TagSet.of(new double[][]{{1, 2}}).hashCode(), TagSet.of(new double[][]{{1, 2}}).hashCode());
        assertNotEquals(TagSet.of(new double[][]{{0., 2}}), TagSet.of(new double[][]{{-0., 2}}), "a zero of the other sign has other bits");
        assertNotEquals(TagSet.of(new double[][]{{1, 2}}), TagSet.of(new double[][]{{1, Math.nextUp(2.)}}));
        assertNotEquals(TagSet.of(new double[0][], 2), TagSet.of(new double[0][], 3), "no tags on different carriers");
    }

    /**
     * A model's tag axis: the catalog's tags, the default profile mapped by compound id onto a view's own conserved order, the
     * molar masses in kg/mol (asserted against {@code State.mass()}), the carriers and the cut bounds.
     */
    @Test void aModelsTagAxisIsTheCatalogsOnItsOwnCompoundsInKgPerMol() {
        var whole = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery");
        var view = whole.on(List.of("Propane", "crude_pc05", "crude_pc11"));
        var axis = view.tagModel();var wholeAxis = whole.tagModel();
        assertEquals(MaterialCatalog.bundled().tags().stream().map(TagKind::id).toList(), axis.tags().stream().map(TagKind::id).toList());
        var components = view.components();assertEquals("Water", components.getLast());
        int sulfur = tagIndex(axis, "sulfur"), salt = tagIndex(axis, "salt"), ammonium = tagIndex(axis, "ammonium");
        for (int c = 0; c < components.size(); c++) {
            int k = whole.components().indexOf(components.get(c));
            for (int t = 0; t < axis.tagCount(); t++) assertEquals(wholeAxis.profileAt(t, k), axis.profileAt(t, c), components.get(c) + " " + axis.tags().get(t).id());
            assertEquals(whole.molecularWeight(k), axis.molarMassAt(c));
        }
        int propane = components.indexOf("Propane"), pc05 = components.indexOf("crude_pc05"), pc11 = components.indexOf("crude_pc11"), water = axis.water();
        assertTrue(axis.profileAt(sulfur, pc11) > 0, "the heavy cut carries sulfur by default");
        assertEquals(0, axis.profileAt(sulfur, water));
        assertTrue(axis.carriesAt(sulfur, pc05)); assertFalse(axis.carriesAt(sulfur, propane), "a compound that is no cut carries no tag");
        assertFalse(axis.carriesAt(sulfur, water)); assertTrue(axis.carriesAt(salt, water)); assertTrue(axis.carriesAt(salt, pc11));
        assertTrue(axis.carriesAt(ammonium, water)); assertFalse(axis.carriesAt(ammonium, pc11));
        assertTrue(Double.isNaN(axis.cutLowerKelvinAt(propane))); assertTrue(Double.isNaN(axis.cutLowerKelvinAt(water)));
        assertTrue(axis.cutLowerKelvinAt(pc11) > axis.cutLowerKelvinAt(pc05) && axis.cutLowerKelvinAt(pc05) >= 0);
        // kg/mol: a state's mass is its moles times these molar masses.
        var n = new double[components.size()]; n[propane] = 2; n[pc05] = 3; n[pc11] = .5; n[water] = 4;
        var state = view.flashTP(330, 5e5, n, () -> {});
        double mass = 0; for (int c = 0; c < n.length; c++) mass += n[c] * axis.molarMassAt(c);
        assertEquals(state.mass(), mass, 1e-12 * mass);
        var defaults = axis.defaults(n);
        assertEquals(axis.profileAt(sulfur, pc11) * .5 * axis.molarMassAt(pc11), defaults.get(sulfur, pc11));
        assertSame(axis, view.tagModel(), "built once per model");
    }

    @Test void aModelWithoutTagRecordsHasAnAxisOfNoTags() {
        var model = TagModel.of(List.of(), new double[0][], new double[]{.1, .018}, new boolean[]{true, false}, new Double[]{300., null});
        assertEquals(0, model.tagCount()); assertEquals(2, model.carrierCount());
        var defaults = model.defaults(new double[]{1, 1});
        assertEquals(0, defaults.tags()); assertEquals(2, defaults.carriers());
    }

    @Test void mappedMovesEachColumnToItsSlotAndRefusesAnAmountTheNewListLacks() {
        var set = TagSet.of(new double[][]{{1, 0, 3}, {.5, 0, .25}});
        // Column 0 to 2, column 1 dropped (it holds 0), column 2 (the water) to the last of four.
        var moved = set.mapped(new int[]{2, -1, 3}, 4);
        assertEquals(TagSet.of(new double[][]{{0, 0, 1, 3}, {0, 0, .5, .25}}), moved);
        assertEquals(4, moved.carriers());
        // And back: the same bits.
        assertEquals(set, moved.mapped(new int[]{-1, -1, 0, 2}, 3));
        var refused = assertThrows(IllegalStateException.class, () -> set.mapped(new int[]{-1, 1, 2}, 3));
        assertTrue(refused.getMessage().contains("of a compound the new list does not carry"), refused.getMessage());
        assertThrows(IllegalArgumentException.class, () -> set.mapped(new int[]{0, 1}, 3), "a map on another axis");
        // A negative zero is a nonzero bit pattern: refused as IslandSets refuses amounts.
        assertThrows(IllegalStateException.class, () -> TagSet.of(new double[][]{{-0.0}}).mapped(new int[]{-1}, 1));
    }

    /** WP4d-1: an account may hold a debt; every other tag is refused below 0; plus, rescaled and mapped keep the sign. */
    @Test void anAccountHoldsADebtAndEveryOtherTagIsRefusedBelowZero() {
        var accounts = new boolean[]{false, true};
        var set = TagSet.of(new double[][]{{1, 2}, {-3, .5}}, 2, accounts);
        assertEquals(-2.5, set.total(1)); assertTrue(set.signed()); assertFalse(set.zero());
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{-1, 2}, {0, 0}}, 2, accounts), "a debt on a tag that is no account");
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{1, 2}, {-3, .5}}, 2), "without the mask a debt is refused");
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{1, 2}, {Double.NEGATIVE_INFINITY, 0}}, 2, accounts));
        assertThrows(IllegalArgumentException.class, () -> TagSet.of(new double[][]{{1, 2}}, 2, accounts), "a mask of another length");
        assertEquals(TagSet.of(new double[][]{{2, 2}, {-2, .5}}, 2, accounts), set.plus(TagSet.of(new double[][]{{1, 0}, {1, 0}})));
        assertEquals(-6, set.rescaled(new double[]{1, 1}, new double[]{2, 1}).get(1, 0), "rescaled keeps the sign");
        assertEquals(-3, set.mapped(new int[]{1, 0}, 2).get(1, 1), "mapped keeps the sign");
        assertTrue(TagSet.of(new double[][]{{0, 0}, {0, 0}}, 2, accounts).zero());
        // The catalog's accounts: the ions of its acids and bases, whether or not a model lists the volatile; WPK-2: and the
        // six compounds' accounts (before: the two ions only).
        var axis = FluidTestSupport.model(MaterialCatalog.bundled(), "icheme:refinery").on(List.of("Nitrogen", "crude_pc05")).tagModel();
        for (int t = 0; t < axis.tagCount(); t++) {
            var id = axis.tags().get(t).id();
            assertEquals(id.equals("acid_chloride") || id.equals("ammonium") || id.equals("bisulfide") || id.equals("bisulfite") || id.endsWith("_mercaptide") || id.equals("bicarbonate") || id.endsWith("_account"), axis.accountAt(t), id);
        }
        var kg = axis.defaults(new double[axis.carrierCount()]).kg(); kg[tagIndex(axis, "ammonium")][axis.water()] = -1e-3;
        assertEquals(-1e-3, axis.set(kg).total(tagIndex(axis, "ammonium")));
        kg[tagIndex(axis, "salt")][axis.water()] = -1e-3;
        assertThrows(IllegalArgumentException.class, () -> axis.set(kg), "salt is no account");
    }

    private static int tagIndex(TagModel model, String id) {
        for (int t = 0; t < model.tagCount(); t++) if (model.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
}
