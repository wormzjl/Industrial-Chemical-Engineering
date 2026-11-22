# 0.36.0 merge preparation

The release is prepared on `claude/large-column-surface-shader-f22680` against local `main` at `ec5e8cbb1`. The release branch includes the cooling tower’s leaving-water target wording and the Field Guide refresh. The owner selected version 0.36.0.

| Area | Work included |
| --- | --- |
| Equipment and visuals | Combined turbine packages, optional heat recovery, revised combustion engine radiators, paired exchanger bypass, inlet and wiring fixes, and new material finishes |
| Operation | Shared equipment Overviews and composition cards, column comparisons and presets, local first-open pages, and queued edits with the latest valid conflicting setting applied |
| Tutorial | Updated equipment and column tours, guide steps and glossary, including the compact Diagram and Readings panes |
| Formats | Wire protocol `icheme-25`, fluid facts schema 35, assembly store format 3 and shape corpus 17. The separate turbine exhaust kind and old turbine selections are retired. See [Formats](../reference/FORMATS.md). |
| Tooling | Source reachability audit flagged six classes. They are reached by the optional JEI, Iris and Distant Horizons integrations. The equipment and tutorial renderers and texture generators are under [tools](../../tools/INDEX.md). |
| Verification | Test sources compile. The stale mesh test now compares projected UVs through the current texture-coordinate interface. The final lane records release gate results. |
