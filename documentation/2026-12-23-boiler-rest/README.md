# 2026-12-23 boiler rest

Owner, 2026-12-23: "Do the boiler", the first item left open by [the tower rest batch](../2026-12-23-tower-rest/TOWER_REST_REVIEW.md): a boiler's feedwater line was solved about every other cycle though its load did not change.

- Review: [BOILER_REST_REVIEW.md](BOILER_REST_REVIEW.md).
- Lane: `BoilerOperation` (the feed's, the blowdown's and the fuel's plans), `BoilerLaws.fuel`.
- Saved formats and protocols: no change. Tutorial: no change. Translations: none.
- Tools: none added; the world was measured with `tools/column-soak`.

## History

- 2026-12-23: built on branch `claude/boiler-rest` from `main` 0.44.9 (`c35691bf5`); code `fda3e60fb`. Measured in the column test world over 20,000 ticks; affected tests and 30 server tests pass.
- 2026-12-24: merged into `main` as 0.44.10 (owner: "merge when done"); the final lane passed on `632c10975`.
