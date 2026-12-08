package com.wormzjl.icheme.science.tutorial.cards;

import com.wormzjl.icheme.science.fluid.network.BoilerLaws;
import com.wormzjl.icheme.science.equipment.ShellBoilerDesign;
import com.wormzjl.icheme.science.integrity.FoulingLaw;

/**
 * The card "blowdown"'s numbers (steam generation batch, WP10; STEAM_GENERATION_PLAN.md section 1.3, its balance per kg/s
 * of steam): a 10 bar drum fed intake water at 105 °C, its blowdown set by the dissolved salts' target. With f the feed's
 * dissolved salts and c the target, the blowdown per kg of steam is {@code B = f/(c − f)} (the boiler unit's law at steady
 * state), the feed {@code F = 1 + B}, the cycles {@code c/f}. The hardness all precipitates: {@code F h = (B + κ) H}, so
 * the drum's sludge is {@code H} and a share {@code κ/(B + κ)} of the feed's hardness goes on the wall. The duty per kg/s
 * of steam is {@code (h_g − h_feed) + B (h_f − h_feed)}, the heated area that duty at a heat flux, and the process hours
 * to FOULED {@code FOULED ρ_s k_s A / (κ H)}: they scale as one over the flux. The card shows the chapter's shell boiler
 * at its rating, {@link ShellBoilerDesign#RATED_FLUX} (26 kW/m²); plan 1.3's table is at its reference drum's 40 kW/m²
 * ({@link #PLAN_FLUX}). A stream-heated kettle raises steam at the rate its heat comes in (WP5, choice C), its flux that
 * duty over its tube surface. The law's constants are {@link BoilerLaws}' and
 * {@link FoulingLaw}'s; the enthalpies are the steam tables' at 10 bar (h_g 2778.1, h_f 762.7) and 105 °C (440.2 kJ/kg).
 * No Minecraft type.
 */
public record BlowdownCase(double target, double cycles, double blowdown, double heatLost, double sludge, double deposited, double hoursToFouled) {
    /** The intake water's dissolved salts and hardness, kg per kg of water ({@code fluid_conversion/minecraft/water.json}). */
    public static final double FEED_SALTS = 1.1e-4, FEED_HARDNESS = FoulingLaw.INTAKE_HARDNESS;
    /** The steam tables' enthalpies, J/kg: saturated steam and liquid at 10 bar, the feed at 105 °C. */
    public static final double STEAM = 2778.1e3, LIQUID = 762.7e3, FEED = 440.2e3;
    /** Plan 1.3's reference drum's mean heat flux over its heated surface, W/m² [cand]. */
    public static final double PLAN_FLUX = 40e3;

    /** The case at a dissolved salts target of {@code target} kg/kg on the shell boiler at its rating. */
    public static BlowdownCase of(double target) {
        return of(target, ShellBoilerDesign.RATED_FLUX);
    }

    /** The case at a dissolved salts target of {@code target} kg/kg (above the feed's) and a heat flux of {@code flux} W/m². */
    public static BlowdownCase of(double target, double flux) {
        if (!(target > FEED_SALTS)) throw new IllegalArgumentException("A target above the feed's dissolved salts");
        double b = FEED_SALTS / (target - FEED_SALTS), f = 1 + b, kappa = BoilerLaws.KAPPA;
        double h = f * FEED_HARDNESS / (b + kappa);
        double lost = b * (LIQUID - FEED), duty = STEAM - FEED + lost;
        double area = duty / flux;
        double hours = FoulingLaw.FOULED * BoilerLaws.SCALE_DENSITY * BoilerLaws.SCALE_CONDUCTIVITY * area / (kappa * h) / 3600;
        return new BlowdownCase(target, target / FEED_SALTS, b, lost / duty, h, kappa / (b + kappa), hours);
    }

    /** The case at the slider's {@code control} (0 to 1) across the player's range, {@link BoilerLaws#TDS_MIN} to {@link BoilerLaws#TDS_MAX}. */
    public static BlowdownCase at(double control) {
        return of(BoilerLaws.TDS_MIN + Math.clamp(control, 0, 1) * (BoilerLaws.TDS_MAX - BoilerLaws.TDS_MIN));
    }
}
