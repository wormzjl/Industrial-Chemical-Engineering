// The game's liquid-mixture viscosity with the one-term open pair correction (E12):
// mu = exp(sum_i x_i ln mu_i + G (x_cut^2 - sum_cuts x_i^2)), x mole fractions over every liquid component,
// x_cut the summed mole fraction of crude_pc01..12. G = 0 gives the base rule.
// Since batch 2026-11-16-solute-reaction-system, WP5v (form A, owner: "A, G as today"), an oil liquid's viscosity is the rule's
// times the suspension factor of the excess of its asphaltenes and cores over its cuts' default contents (particleLnFactor);
// G is not refitted.
import {gameLiquid} from './materials.mjs';
import {rackettDensity} from './correlations.mjs';

/**
 * The particle factor's constants: Mooney's form L(phi, T) = [mu](T) phi / (1 - phi / phi_max), with
 * [mu](T) = einstein + amplitude exp(-(T - reference) / decay) fitted to Luo and Gu, Fuel 86 (2007) 1069, Table 3, and
 * phi_max their six values' mean; phi = min(cap, w rho / particle density) (their equation 1). Checked on Storm, Barresi and
 * Sheu, Energy & Fuels 9 (1995) 168. The block liquid_particles of methods/crude_pr78.json holds the same numbers.
 */
export const PARTICLES = Object.freeze({type: 'mooney_excess_v1', tags: ['asphaltenes', 'asphaltene_cores'], einstein: 2.5, amplitude: 15.01, reference_kelvin: 293.15,
  decay_kelvin: 100.4, maximum_packing: 0.668, particle_density_kg_per_m3: 1175, volume_fraction_cap: 0.30, default_band: 1e-4});

/** Mooney's L(phi, T) at volume fraction {@code phi} (capped) and {@code T} K. */
export function mooney(phi, T, p = PARTICLES) {
  const f = Math.min(p.volume_fraction_cap, Math.max(0, phi));
  return (p.einstein + p.amplitude * Math.exp(-(T - p.reference_kelvin) / p.decay_kelvin)) * f / (1 - f / p.maximum_packing);
}

/**
 * ln of the factor of a liquid of density {@code rho} kg/m3 at {@code T} K holding mass share {@code w} of asphaltenes and
 * cores where its cuts hold {@code wDefault} by default: L(phi) - L(phi_default); 0 within the default band.
 */
export function particleLnFactor(w, wDefault, rho, T, p = PARTICLES) {
  if (Math.abs(w - wDefault) <= p.default_band * wDefault) return 0;
  const k = rho / p.particle_density_kg_per_m3;
  return mooney(w * k, T, p) - mooney(wDefault * k, T, p);
}

/** Each component's default kg of the factor's tags per kg ({@code content} of its record; 0 without). */
export const defaultParticles = comps => Object.fromEntries(comps.map(c => [c.name, PARTICLES.tags.reduce((s, t) => s + (c.record.content?.[t] ?? 0), 0)]));

/**
 * ln of the factor of a whole liquid of mass fractions {@code w} holding mass share {@code share} of asphaltenes and cores, at
 * {@code T} K: its default share from the cuts' contents, its density the ideal mix of the Rackett densities.
 */
export function wholeLiquidLnFactor(comps, w, share, T) {
  const d = defaultParticles(comps), wd = comps.reduce((s, c) => s + (w[c.name] || 0) * d[c.name], 0);
  const rho = 1 / comps.reduce((s, c) => s + (w[c.name] || 0) / rackettDensity(c, T), 0);
  return particleLnFactor(share, wd, rho, T);
}

export function pairFraction(comps, x) {
  let xc = 0, x2 = 0;
  for (const c of comps) if (!c.light) { const v = x[c.name] || 0; xc += v; x2 += v * v; }
  return xc * xc - x2;
}
/** Pa s. {@code tables} maps a cut name to the liquid log_table to use ({t, c}); other components use their record. */
export function mixtureViscosity(comps, x, T, G, tables = {}) {
  let s = 0;
  for (const c of comps) { const v = x[c.name] || 0; if (v > 0) s += v * Math.log(gameLiquid(c, T, tables[c.name] ?? c.liq)); }
  return Math.exp(s + G * pairFraction(comps, x));
}
