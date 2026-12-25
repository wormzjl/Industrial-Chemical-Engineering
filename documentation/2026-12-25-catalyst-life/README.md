# Catalyst life: the coke law revised

Status: In progress since 2026-12-25, branch `claude/acid-removal` (over the readings branch), not merged.

The owner: "Catalyst is deactivating too fast, current fouling & corrosion is calibrated for 500h operation. Adjust catalyst lifetime accordingly based on actual proportions (and make sure
it's configurable)", "presence of hydrogen should suppress coking, that's the whole point of "hydro"cracking", "seems we are running into a kinetic model issue, you need to dig deeper and
revise the equations and constants", "check it with project's literature used when building the system".

## What changed

- Held coke: a whole layer on the catalyst's surface, cleared by the hydrogen its sites split: `1 / (1 + r²)`. It comes and goes with the conditions.
- Hardened coke: a share of the sites lost for good with time, `1 / (r + 0.06)`, until a burn. New fact `CatalystState.hardened`.
- Precursors: an oil's asphaltenes and resins, a quarter for an oil with neither.
- The cover is counted against the catalyst's surface, not against what the same oil would lay, so a clean oil costs less than a residue.
- Pace: one catalyst year in `catalyst.yearProcessHours` (server config, 500 process hours), everything in its real proportion.

A diesel catalyst: 0.88 of its sites after 10 days (0.57 before), 0.62 after a year, 0.44 after two. The law, its constants, the check against the project's papers (ten met, one near, four not) and the
moved references: [CATALYST_LIFE_REVIEW.md](CATALYST_LIFE_REVIEW.md).

## History

- 2026-12-25: designed, fitted in `tools/catalyst-law/law.mjs`, checked on the project's literature, built.
- 2026-12-25: the test world's units settled again. Aged cases at a year (U-300), 500 h (U-400) and 7,000 h (U-500); no size or bore moves.
