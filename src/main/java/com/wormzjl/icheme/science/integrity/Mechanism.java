package com.wormzjl.icheme.science.integrity;

/**
 * The damage mechanisms of a constructed wall (batch 2026-11-16-fouling-corrosion, plan section 6.2): M1 to M7 thin a
 * carbon steel wall at {@link CorrosionLaw#rate} times the material's {@link Metallurgy#factor}; {@link #OVERHEATING} (M8),
 * {@link #HYDROGEN_ATTACK} (M10) and {@link #OXYGEN_FIRE} (M11) act on the material itself, against its own limits;
 * {@link #CORROSIVE_AIR} (M9) acts from outside ({@link CorrosionLaw#outside}); {@link #EROSION} is the particle law
 * ({@link ErosionLaw}). {@link #ACID_CHLORIDE} (M12) is the acid side's attack in free water below pH 5.5 and
 * {@link #SALT_DEPOSIT} (M13) the attack under a heat side's salt in steam ({@link CorrosionLaw#underSalt}), both batch
 * 2026-11-16-solute-reaction-system WP5. {@link #LOADED_AMINE} (M14, batch 2026-12-25-amine-absorption) is the attack of an amine
 * solvent on carbon steel by the acid gas it holds. The status line names the governing one. Saved and sent by name: append-only.
 */
public enum Mechanism {
    SULFIDATION, NAPHTHENIC_ACID, SOUR_WATER, WET_CO2, AMMONIUM_BISULFIDE, ACID_CONDENSATE, AERATED_WATER, OVERHEATING,
    CORROSIVE_AIR, HYDROGEN_ATTACK, OXYGEN_FIRE, EROSION, ACID_CHLORIDE, SALT_DEPOSIT, LOADED_AMINE;

    /** Whether this mechanism needs free water: a heat side reads it at its colder end (WP5). The loaded amine is a liquid at either end and reads both. */
    public boolean wet() {
        return switch (this) {
            case SOUR_WATER, WET_CO2, AMMONIUM_BISULFIDE, ACID_CONDENSATE, AERATED_WATER, ACID_CHLORIDE -> true;
            default -> false;
        };
    }
}
