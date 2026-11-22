# Interaction queue implementation review

The fixes address Q01–Q24 from the [interaction audit](INTERACTION_QUEUE_REVIEW.md). Screens accept valid input while earlier work is pending. The process runtime decides the outcome in the admitted order for each affected target and publishes it on its normal schedule. Closing a screen ends its subscription. Accepted work keeps its target and still runs if the player moves away. Conflicting revisions, replaced structures and full queues produce refusals.

## Findings

| Finding | Implemented change |
|---|---|
| Q01 · Device Apply and Recover | Commands have separate IDs and a shared device queue. Same-menu edits can advance their own revision chain. An intervening edit from another source breaks that chain. The reply updates a submitted draft only if it still matches the player's intent. |
| Q02 · Local and DCS converter order | Both surfaces submit to one per-converter queue at receipt. The converter applies all admitted settings in order and publishes their outcomes individually. |
| Q03 · DCS converter form | The complete form validates before submission. Settings are applied as one edit, and a mode-only result preserves a separate settings draft. |
| Q04 · Column Stop before Start or Clean | Start and Stop retain the column queue until their station topology events finish. The next command can then evaluate the resulting column state. |
| Q05 · Assembly rotary | Each acknowledgement clears its own pending projection. With no pending run command, the rotary follows the published run state even when the column stopped and restarted between snapshots. |
| Q06 · Replaced Assembly target | Deferred requests bind to the original dimension, position and structure instance. The replacement cannot inherit an older request. |
| Q07 · Closing or leaving a control menu | Permissions and reach are checked at admission. Dispatch validates the installed target, applicable revisions and current connectivity. Player movement and menu closure leave accepted work queued. |
| Q08 · Beacon draft | The reply preserves newer typing and advances the revision used by subsequent submits. |
| Q09 · Constructor imports, templates and Build | Replies are correlated to the originating request. A fast Build binds to the selected import and applies deliberate edits made after its preview. Late answers preserve newer draft changes and navigation. |
| Q10 · Machine Apply and Reset | The screen accepts further Apply and Reset commands while pending. The shaft drain returns individual results, including a refusal on saturation or a missing target. The reply cannot overwrite newer typing. |
| Q11 · Controller, DCS and beacon Apply | Submits stay enabled for sequential and independent edits. Per-command outcomes and per-target revision tracking preserve same-menu edits and reject actual conflicts. |
| Q12 · Heat line checks, cleaning and still fuel | Requests run through the same physical target queue as device edits and produce their own terminal results. Fuel action availability follows the submitted intent until the resulting inventory is published. |
| Q13 · Still settings | Firing and reflux apply from the queued device command. |
| Q14 · Constructor maintenance | Target selection remains available during maintenance. Repair and Deconstruct use the same per-origin queue as column commands and recheck the captured structure at dispatch. |
| Q15 · Laying tools | Each pipe, cable and wire request gets a separate ID. The next route starts with a fresh preview immediately. An older reply leaves a newer route intact. |
| Q16 · Control list paging | Repeated Next and Previous start from the user's current selection. Visited pages can be replayed from a published cache. |
| Q17 · Hand diverter | Each turn queues against the projected outlet. The action bar shows admission and the result reports after the ledger event commits. |
| Q18 · Equipment rename | The title field compares typed names with the latest submitted name until replication catches up, so a rapid A → B → A edit sends both changes. |
| Q19 · Reply and snapshot replay | Fluid replies use bounded groups of individually identified outcomes. Machine and Assembly reopen from the last published view, with first-time readings delivered on the normal schedule. |
| Q20 · Datasheet and footer | Datasheet can use synced structure data before the first process reading. Copy Contents and Apply occupy separate slots. |
| Q21 · Maintenance and tool feedback | Repair Kit, pipe resize and beacon acknowledge show queued feedback. Cleaning, resize and alarm acknowledgement report the result after the relevant runtime action. |
| Q22 · Simulator persistence | Background storage, explicit save and design replies are distinct. A design result that arrives after leaving its door is reported with the original unit's name. |
| Q23 · Admin commands and backlog | Shaft updates compose with projected settings. Integrity writes run through the device queue. Pollution add and clear are ordered on the dimension pass. Ledger admission no longer drains the topology inline at its old threshold. |
| Q24 · Recover first capture | The fluid screen refreshes the Recover button when a publication first reports cake at the current registration revision. |

## Verification

- 291 tests across 29 affected classes, chosen from the merge-lane selector. The first pass found a stale byte offset in a constructor codec fixture. The offset and trailing-field assertions were corrected and the affected rerun passed.
- `compileFluidGameTestJava` passed. The modified GameTests cover rapid fluid edits and controller edits surviving menu close, request correlation and simulator persistence. Their server execution remains for the merge lane.
- Offline light and dark renders covered column Operation, constructor maintenance, Alarm Beacon and motors. The shared fluid footer also passed the hit-area check for Copy and Apply at narrow widths.
- Wire protocol `icheme-12` requires matching client and server builds. Saved-world formats are unchanged.
