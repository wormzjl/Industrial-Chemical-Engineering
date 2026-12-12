package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The support's cracking activity relative to amorphous silica-alumina (CATALYST_COMPOSITION_PLAN.md 3.8; the main thread's
 * derivation of 2026-12-12 with the hydrocracking record's activation energy): zeolite Y in alumina 1.35 at a fifth of the
 * support, times {@code (share / 0.2)^0.29}. At the record's 88.3 kJ/mol, shares 20, 50 and 70 % reach the same conversion at
 * 390, 379.5 and 375 °C (US 7,192,900) within 1 K. Silica-alumina 1; a support with no kernel 0.
 */
class CrackingActivityTest {
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();

    private static CatalystDesign on(String support, Optional<CatalystDesign.Zeolite> zeolite) {
        var d = FixedPlug.design("reference");
        return new CatalystDesign(d.name(), d.form(), d.sizeMetres(), d.lengthRatio(), Optional.of(support), d.poreVolume(), d.poreDiameterMetres(), d.macroporeShare(),
                d.loadings(), d.additives(), d.preparation(), zeolite, d.delivery(), d.texture());
    }

    private static double activity(String support, double share) {
        var design = on(support, share > 0 ? Optional.of(new CatalystDesign.Zeolite(share, 5)) : Optional.empty());
        CatalystCatalogCheck.check(design);
        return CATALOG.catalysts().supports().get(support).crackingActivity(design);
    }

    @Test void theZeolitesShareSetsTheTemperatureOfOneConversion() {
        var law = (Reaction.Catalytic) CATALOG.reactions().stream().filter(r -> r.id().equals("hydrocracking")).findFirst().orElseThrow().law();
        double e = law.activationJoulePerMole(), r = 8.314462, reference = 390 + 273.15;
        assertEquals(1.35, activity("zeolite_y_alumina", .2), 1e-12, "the activity at a fifth of the support");
        double[] shares = {.2, .5, .7}, read = {390, 379.5, 375};
        for (int i = 0; i < shares.length; i++) {
            double relative = activity("zeolite_y_alumina", shares[i]) / activity("zeolite_y_alumina", .2);
            double celsius = 1 / (1 / reference + r * Math.log(relative) / e) - 273.15;
            assertEquals(read[i], celsius, 1, "the temperature of one conversion at a zeolite share of " + shares[i]);
        }
    }

    @Test void silicaAluminaIsTheReferenceAndAluminaDoesNotCrack() {
        assertEquals(1, activity("silica_alumina", 0), 0, "amorphous silica-alumina");
        assertEquals(0, activity("gamma_alumina", 0), 0, "a support with no kernel");
    }

    @Test void aZeoliteSupportWithoutItsBlockIsRefused() {
        var support = CATALOG.catalysts().supports().get("zeolite_y_alumina");
        var e = assertThrows(IllegalArgumentException.class, () -> support.crackingActivity(on("zeolite_y_alumina", Optional.empty())));
        assertTrue(e.getMessage().startsWith("zeolite:"), e.getMessage());
    }

    /** The catalog's own check of a design against the records. */
    private static final class CatalystCatalogCheck {
        static void check(CatalystDesign design) {
            com.wormzjl.icheme.science.catalyst.CatalystCatalog.check(design, CATALOG.catalysts().supports(), CATALOG.catalysts().phases());
        }
    }
}
