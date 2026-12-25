package com.wormzjl.icheme.science.column.v3;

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

    /**
     * This audit with one more notice, cut at its bounded length. Where the evidence is full the last line that is no warning
     * gives way (a package's own lines alone can nearly fill it), and only among warnings alone the last one does.
     */
    V3AcceptanceAudit withNotice(String notice) {
        List<String> evidence = new java.util.ArrayList<>(advisoryEvidence);
        if (evidence.size() == MAXIMUM_EVIDENCE) {
            int line = evidence.size() - 1;
            while (line > 0 && evidence.get(line).startsWith(WARNING)) line--;
            evidence.remove(evidence.get(line).startsWith(WARNING) ? evidence.size() - 1 : line);
        }
        evidence.add(notice.length() <= MAXIMUM_LENGTH ? notice : notice.substring(0, MAXIMUM_LENGTH));
        return new V3AcceptanceAudit(checks, evidence);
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
