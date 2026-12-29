package com.wormzjl.icheme.science.column.v3;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Immutable acceptance evidence consumed by the sole future V3 success gate. */
public record V3AcceptanceAudit(List<Check> checks, List<String> advisoryEvidence) {
    static final int MAXIMUM_EVIDENCE = 16;
    private static final int MAXIMUM_LENGTH = 256;
    private static final String WARNING = "Warning: ";

    public V3AcceptanceAudit(List<Check> checks) {
        this(checks, List.of());
    }

    public V3AcceptanceAudit {
        checks = List.copyOf(checks);
        if (checks.isEmpty() || checks.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("A V3 acceptance audit must contain non-null checks");
        }
        advisoryEvidence = List.copyOf(advisoryEvidence);
        if (advisoryEvidence.size() > MAXIMUM_EVIDENCE || advisoryEvidence.stream().anyMatch(
                evidence -> evidence == null || evidence.isBlank() || evidence.length() > MAXIMUM_LENGTH)) {
            throw new IllegalArgumentException("V3 advisory evidence exceeds the bounded contract");
        }
    }

    /** This audit with one more line, by the rule of {@link #with}. */
    V3AcceptanceAudit withNotice(String notice) {
        return new V3AcceptanceAudit(checks, with(advisoryEvidence, notice));
    }

    /** This audit with its checks of {@code family} no longer a condition of it, and {@code notice} said instead. */
    V3AcceptanceAudit without(V3AuditFamily family, String notice) {
        return new V3AcceptanceAudit(checks.stream().filter(check -> !check.hasFamily(family)).toList(), with(advisoryEvidence, notice));
    }

    /**
     * Evidence with one more line, cut at its bounded length. Full evidence takes no plain line. For a warning its last plain
     * line gives way (a package's own lines alone can nearly fill it), and only where all are warnings the last of them does.
     */
    static List<String> with(List<String> evidence, String line) {
        List<String> lines = new ArrayList<>(evidence);
        if (lines.size() >= MAXIMUM_EVIDENCE) {
            if (!line.startsWith(WARNING)) return evidence;
            int plain = lines.size() - 1;
            while (plain >= 0 && lines.get(plain).startsWith(WARNING)) plain--;
            lines.remove(plain < 0 ? lines.size() - 1 : plain);
        }
        lines.add(line.length() <= MAXIMUM_LENGTH ? line : line.substring(0, MAXIMUM_LENGTH));
        return List.copyOf(lines);
    }

    public boolean accepted() {
        return checks.stream().allMatch(Check::passed);
    }

    /** One independently recomputed acceptance condition. */
    public record Check(String family, double value, double limit, boolean passed, String detail) {
        public Check {
            family = bounded(family, "family", 96);
            detail = bounded(detail, "detail", 512);
            if (!Double.isFinite(value) || value < 0.0 || !Double.isFinite(limit) || limit < 0.0) {
                throw new IllegalArgumentException("V3 acceptance metrics must be finite and nonnegative");
            }
        }

        public static Check pass(String family, double value, double limit, String detail) {
            return new Check(family, value, limit, true, detail);
        }

        public static Check fail(String family, double value, double limit, String detail) {
            return new Check(family, value, limit, false, detail);
        }

        /** A passed check of one of the solver's own families, published as the family's text. */
        public static Check pass(V3AuditFamily family, double value, double limit, String detail) {
            return pass(family.text(), value, limit, detail);
        }

        /** A failed check of one of the solver's own families, published as the family's text. */
        public static Check fail(V3AuditFamily family, double value, double limit, String detail) {
            return fail(family.text(), value, limit, detail);
        }

        /** Whether this check's family is {@code family}: its text equals the family's text. */
        public boolean hasFamily(V3AuditFamily family) {
            return this.family.equals(family.text());
        }

        private static String bounded(String value, String name, int maximumLength) {
            value = Objects.requireNonNull(value, name);
            if (value.isBlank() || value.length() > maximumLength) {
                throw new IllegalArgumentException(name + " is blank or exceeds the bounded contract");
            }
            return value;
        }
    }
}
