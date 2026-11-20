# Column phase inspection and Copy proposal

## Inline phase selection

Each framed stream opens on the **Whole stream** tab. Its overall composition uses the main panel's full-width table. The phase shares sit beside Whole stream as tabs. Selecting Vapor, Organic phase or Aqueous phase highlights that phase and shows a recessed, labeled composition table inside the same stream frame. The phase tab shows its share of the whole stream. The selected phase's component rows are normalized within that phase in the chosen mass or mole basis.

Whole stream stays in the first tab slot and restores the overall table. Each selection belongs to a stream role and index. A new snapshot refreshes the selected phase, and if the phase has gone away, the frame returns to Whole stream. Keep the temperature, pressure and Copy aligned in the stream header. At minimum height, put the phase names and percentages on one line per tab where they fit. Let longer labels or additional phases wrap onto a second tab row. After selection, scroll just far enough to expose the table heading and first component row.

## Earlier alternative

The dedicated phase view used the whole Compositions glass, with Back returning to the previous group scroll. The inline design keeps the stream context while switching phases.

## Copy

Copy in a stream header writes its full overall composition and available temperature and absolute pressure to the existing process clipboard. Copy uses the component IDs and the precise mole fractions from the published snapshot. It uses the underlying K and Pa readings, including any displayed model or solved reference, so a Process Simulator feed can use Paste with T and P. This action is independent of the phase shown or the display basis. If T or P is absent, pasting keeps that destination value and the Copy feedback names the missing condition. Disable Copy when the stream has no composition.

The accepted transfer already records component amounts by phase. Use those to publish phase composition, and reuse the accepted organic-phase fractions for the solved PA draw. Bulk-only column-cycle samples keep their overall table and any independent conditions. The controls read the cached snapshot and never send an engine command or initiate a new flash.

## Pumparound draw and return

In Compositions → PA, group the cards by pumparound number. Show **PA 1 draw** (column outlet into the process loop) followed by **PA 1 return** (process loop outlet back into the column), then the next pair. Use the matching column nozzle color for each card. Each stream has its own P/T, Whole stream and available phase views, and Copy. Where the header is narrow, put P/T on the line below the stream name. Cooling-medium streams are outside this pair.

The prescribed-duty column supplies a solved draw reference. The process-side cooler may supply the outlet reference. For one attached cooler, take its matching accepted utility-side heat and the exact heat curve and design circulation used at dispatch. The outlet enthalpy is inlet enthalpy minus heat removed per circulated mass in that interval. Interpolate the already computed curve for temperature and reuse the matching modeled stream's bulk composition. Display **Ref.** with a hover that names the cooler model. Outlet pressure and phase composition stay unavailable. Leave the return card visible with **No process return sample** and disabled Copy when the inputs do not match or there is no single cooler sample. Return-tray conditions describe the mixed tray.

The design mockups are in `tmp/column-phase-inspection-design/preview/`. The rendered implementation is in `tmp/column-phase-inspection-design/shipped/`. Both themes include the standard and minimum layouts and the scrolled state.
