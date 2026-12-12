package com.wormzjl.icheme.science.catalyst;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * An active phase record (kind {@code catalyst_phases}, batch 2026-12-12-catalyst-records, K1; CATALYST_REACTOR_PLAN.md 3.1):
 * the form it is loaded as (an oxide; a noble metal as the metal), that form's molar mass (kg/mol) and density (kg/m³), its
 * role and the functions it gives. Pure data, SI. Its {@code revision} names its values.
 */
public record CatalystPhase(String id, String revision, String source, String formula, double molarMass, double density, Role role, Set<Function> functions) {
    /** A base metal, a promoter of one, or a noble metal (reduced, never sulfided with a pair). JSON its name in lower case. */
    public enum Role { BASE, PROMOTER, NOBLE }
    /** What a site does: the direct route, hydrogenation, demetallation, acid cracking. JSON its name in lower case. */
    public enum Function { DIRECT, HYDROGENATION, DEMETALLATION, ACID }

    public CatalystPhase {
        CatalystJson.record(id, revision, source);
        Objects.requireNonNull(role);
        if (formula == null || formula.isBlank()) throw new IllegalArgumentException("formula: the loaded form's formula");
        CatalystJson.positive("molar_mass_kg_per_mol", molarMass);
        CatalystJson.positive("density_kg_per_m3", density);
        if (functions.isEmpty()) throw new IllegalArgumentException("functions: at least one");
        functions = Set.copyOf(EnumSet.copyOf(functions));
    }
}
