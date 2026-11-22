# 0.36.0 merge preparation

The release is prepared on `claude/large-column-surface-shader-f22680` against local `main` at `ec5e8cbb1`. The release branch includes the cooling tower’s leaving-water target wording and the Field Guide refresh. The owner selected version 0.36.0.

| Area | Work included |
| --- | --- |
| Equipment and visuals | Combined turbine packages, optional heat recovery, revised combustion engine radiators, paired exchanger bypass, inlet and wiring fixes, and new material finishes |
| Operation | Shared equipment Overviews and composition cards, column comparisons and presets, local first-open pages, and queued edits with the latest valid conflicting setting applied |
| Tutorial | Updated equipment and column tours, guide steps and glossary, including the compact Diagram and Readings panes |
| Formats | Wire protocol `icheme-26`, fluid facts schema 36, assembly store format 3 and shape corpus 18. The separate turbine exhaust kind and old turbine selections are retired. Old exchanger, furnace and column facts in the affected formats are refused. Air cooler duty and independent lengths on air coolers and fired heaters are also refused. See [Formats](../reference/FORMATS.md). |
| Tooling | Source reachability audit flagged six classes. They are reached by the optional JEI, Iris and Distant Horizons integrations. The equipment and tutorial renderers and texture generators are under [tools](../../tools/INDEX.md). |
| Verification | Production, test and GameTest sources compile. Selected facts, assembly store, simulator-design, protocol, exchanger and furnace checks passed. The final lane is stopped. The review-world sources compile, and the focused cooler controls, sizing and save-reader tests pass. Locale parity checks passed for 5,314 keys in each locale. Model checks and a generated-world run are pending. |
