package com.wormzjl.icheme.science.material;

import com.google.gson.JsonObject;
import java.util.LinkedHashSet;
import java.util.List;
import static com.wormzjl.icheme.science.material.JsonFields.number;
import static com.wormzjl.icheme.science.material.JsonFields.strings;
import static com.wormzjl.icheme.science.material.JsonFields.text;

/**
 * A method's particle factor on an oil liquid's viscosity ({@code liquid_particles}, type {@code mooney_excess_v1}; batch
 * 2026-11-16-solute-reaction-system, WP5v, form A): Mooney's suspension law on the excess of the liquid's asphaltenes and
 * cores over what its cuts hold by default, {@code ln(mu / mu_cuts) = L(phi) - L(phi_default)} with
 * {@code L(phi, T) = [mu](T) phi / (1 - phi / phi_max)}, {@code [mu](T) = einstein + amplitude exp(-(T - reference) / decay)}
 * and {@code phi = min(cap, w rho / particle density)}. Luo and Gu, Fuel 86 (2007) 1069, Table 3; checked on Storm, Barresi
 * and Sheu, Energy and Fuels 9 (1995) 168. A content within {@code defaultBand} of the default (relative) is the default.
 * Transport only: the flash, the volumes and the enthalpies do not read it. A method without the block has no factor.
 *
 * @param tags              the tags whose mass the factor reads, by id
 * @param einstein          [mu]'s floor, Einstein's 2.5
 * @param amplitude         [mu]'s temperature part at the reference
 * @param referenceKelvin   the reference temperature, K
 * @param decayKelvin       the temperature part's decay, K
 * @param maximumPacking    phi_max
 * @param particleDensity   the particles' density, kg/m3
 * @param volumeFractionCap the cap on phi
 * @param defaultBand       the relative band within which a content is the default
 * @param revision          the block's own revision, which the method's identity names
 */
public record LiquidParticles(List<String> tags, double einstein, double amplitude, double referenceKelvin, double decayKelvin,
                              double maximumPacking, double particleDensity, double volumeFractionCap, double defaultBand, String revision) {
    public LiquidParticles {
        tags = List.copyOf(tags);
        if (tags.isEmpty() || new LinkedHashSet<>(tags).size() != tags.size()) throw new IllegalArgumentException("liquid_particles.tags: expected distinct tag ids");
        for (double v : new double[]{einstein, amplitude, referenceKelvin, decayKelvin, maximumPacking, particleDensity, volumeFractionCap})
            if (!(v > 0) || !Double.isFinite(v)) throw new IllegalArgumentException("liquid_particles: expected positive finite constants");
        if (!(volumeFractionCap < maximumPacking)) throw new IllegalArgumentException("liquid_particles.volume_fraction_cap: expected below maximum_packing");
        if (!(defaultBand >= 0) || !(defaultBand < 1)) throw new IllegalArgumentException("liquid_particles.default_band: expected in [0, 1)");
    }

    /** The block of {@code method}, or null where it has none. */
    static LiquidParticles read(JsonObject method) {
        if (!method.has("liquid_particles")) return null;
        var o = method.getAsJsonObject("liquid_particles");
        if (!text(o, "type").equals("mooney_excess_v1")) throw new IllegalArgumentException("liquid_particles.type: unsupported factor");
        text(o, "source");
        return new LiquidParticles(strings(o, "tags", "liquid_particles.tags"), number(o, "einstein"), number(o, "amplitude"), number(o, "reference_kelvin"),
                number(o, "decay_kelvin"), number(o, "maximum_packing"), number(o, "particle_density_kg_per_m3"), number(o, "volume_fraction_cap"),
                number(o, "default_band"), JsonFields.token(text(o, "revision"), "liquid_particles.revision"));
    }
}
