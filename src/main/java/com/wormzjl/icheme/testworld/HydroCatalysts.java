package com.wormzjl.icheme.testworld;

import com.wormzjl.icheme.science.catalyst.CatalystCatalog;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.catalyst.CatalystDesign.Additives;
import com.wormzjl.icheme.science.catalyst.CatalystDesign.Delivery;
import com.wormzjl.icheme.science.catalyst.CatalystDesign.Form;
import com.wormzjl.icheme.science.catalyst.CatalystDesign.Loading;
import com.wormzjl.icheme.science.catalyst.CatalystDesign.Preparation;
import com.wormzjl.icheme.science.catalyst.CatalystDesign.Texture;
import com.wormzjl.icheme.science.catalyst.CatalystDesign.Zeolite;
import com.wormzjl.icheme.science.catalyst.CatalystState;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The reaction test world's own catalysts (batch 2026-12-23-test-world-hydroprocessing, P2): six designs in code, with the values
 * of {@code HYDROPROCESSING_SHEETS.md}, "Catalysts". Not catalog records and not in the Catalyst Shop: a record needs a source for
 * each value and changes every player's shop. Each is checked by the design's own ranges ({@link CatalystDesign#checked}) as the
 * class loads, and against a catalog's supports and phases by {@link #check}. Pellets three times as long as wide, delivered as oxide;
 * the reactors are loaded presulfided ({@link #LOADED}).
 *
 * <p>The keys are the names the sheets' reactor zones give ({@code "catalyst"} of a zone row), and the library names of a
 * {@link Flowsheet}'s catalysts.
 */
public final class HydroCatalysts {
    private HydroCatalysts() {}

    /** Residue demetallation guard: open-pore molybdenum rings, 5 mm, 30 nm pores, 40 % of the pore volume in large pores: little metal, so that the first bed takes metals and rises some 12 K. */
    public static final String GUARD = "HDM";
    /** Residue demetallation, the active grade below the guard: molybdenum trilobes, 3 mm, 25 nm pores. */
    public static final String ACTIVE_HDM = "HDM2";
    /** Residue desulfurisation: nickel-molybdenum trilobes, 1.7 mm, 11 nm pores, two thirds of the metal of the catalog's grade: with that one the bed under the metals beds rises over 25 K. */
    public static final String RESIDUE = "HDS";
    /** Ultra-low-sulfur diesel: chelated cobalt-molybdenum on alumina, 1.3 mm trilobes, 9 nm pores. U-300's two beds. */
    public static final String COMO = "COMO";
    /** Gas oil pretreatment: chelated nickel-molybdenum on alumina, 1.3 mm trilobes, 10 nm pores. */
    public static final String NIMO = "NIMO";
    /** Hydrocracking: nickel-tungsten on alumina with 20 % zeolite Y (Si/Al 15), 1.6 mm cylinders, 8 nm pores. */
    public static final String NIW_Y = "NIW_Y";

    /** Each pellet's length over its size. */
    public static final double LENGTH_RATIO = 3;
    /** A reactor's zones as they are loaded: fresh, fully sulfided (presulfided catalyst). */
    public static final CatalystState LOADED = CatalystState.fresh(1);

    /** The designs by key, in the sheets document's order, each checked. */
    public static final Map<String, CatalystDesign> DESIGNS = designs();

    private static Map<String, CatalystDesign> designs() {
        var out = new LinkedHashMap<String, CatalystDesign>();
        out.put(GUARD, design("HDM guard", Form.RING, 5e-3, "gamma_alumina", 1.0e-3, 30e-9, .4, List.of(new Loading("molybdenum", .02)), 0,
                Preparation.STANDARD, null));
        out.put(ACTIVE_HDM, design("HDM active", Form.TRILOBE, 3e-3, "gamma_alumina", .9e-3, 25e-9, .3, List.of(new Loading("molybdenum", .03)), 0,
                Preparation.STANDARD, null));
        out.put(RESIDUE, design("residue HDS", Form.TRILOBE, 1.7e-3, "gamma_alumina", .6e-3, 11e-9, 0, List.of(new Loading("molybdenum", .10), new Loading("nickel", .02)), 0,
                Preparation.STANDARD, null));
        out.put(COMO, design("CoMo ULSD", Form.TRILOBE, 1.3e-3, "gamma_alumina", .75e-3, 9e-9, 0, List.of(new Loading("molybdenum", .20), new Loading("cobalt", .045)), .03,
                Preparation.CHELATED, null));
        out.put(NIMO, design("NiMo HT", Form.TRILOBE, 1.3e-3, "gamma_alumina", .75e-3, 10e-9, 0, List.of(new Loading("molybdenum", .20), new Loading("nickel", .04)), .03,
                Preparation.CHELATED, null));
        out.put(NIW_Y, design("NiW on Y", Form.CYLINDER, 1.6e-3, "zeolite_y_alumina", .6e-3, 8e-9, 0, List.of(new Loading("tungsten", .18), new Loading("nickel", .05)), 0,
                Preparation.STANDARD, new Zeolite(.2, 15)));
        return Collections.unmodifiableMap(out);
    }

    private static CatalystDesign design(String name, Form form, double size, String support, double poreVolume, double poreDiameter, double macropores, List<Loading> loadings,
                                         double phosphorus, Preparation preparation, Zeolite zeolite) {
        return CatalystDesign.checked(new CatalystDesign(name, form, size, LENGTH_RATIO, Optional.of(support), poreVolume, poreDiameter, macropores, loadings,
                new Additives(phosphorus, 0, 0), preparation, Optional.ofNullable(zeolite), Delivery.OXIDE, Texture.SUPPORT));
    }

    /** The design of {@code key}. @throws IllegalArgumentException for a key it does not hold */
    public static CatalystDesign design(String key) {
        var design = DESIGNS.get(key);
        if (design == null) throw new IllegalArgumentException("No test world catalyst " + key + ": " + DESIGNS.keySet());
        return design;
    }

    /** A sheet's catalyst library of {@code keys}, in their order. */
    public static List<Flowsheet.Catalyst> library(String... keys) {
        var out = new ArrayList<Flowsheet.Catalyst>();
        for (String key : keys) out.add(new Flowsheet.Catalyst(key, design(key)));
        return List.copyOf(out);
    }

    /** Every design against {@code catalog}'s supports and phases ({@link CatalystCatalog#check}); a refusal names the key. */
    public static void check(CatalystCatalog catalog) {
        for (var entry : DESIGNS.entrySet()) {
            try {
                CatalystCatalog.check(entry.getValue(), catalog.supports(), catalog.phases());
            } catch (IllegalArgumentException refused) {
                throw new IllegalArgumentException(entry.getKey() + ": " + refused.getMessage(), refused);
            }
        }
    }
}
