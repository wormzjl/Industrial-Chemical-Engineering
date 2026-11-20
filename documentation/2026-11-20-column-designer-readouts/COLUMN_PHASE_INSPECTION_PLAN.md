# Column phase inspection and Copy proposal

## A. Inline phase selection

The framed stream opens with its overall composition. Its phase shares are selectable. Selecting Vapor, Organic phase or Aqueous phase highlights that phase and changes the component table within the same frame. The phase share above the table is still its share of the whole stream. The selected phase's component rows are normalized within that phase in the chosen mass or mole basis.

The table header names the selected phase. Overall restores the full stream table. Each selection belongs to a stream role and index. A new snapshot refreshes the selected phase, and if the phase has gone away, the frame returns to Overall. At minimum height, scroll just enough after selection to expose the phase table and its first component row. Keep the temperature, pressure and Copy aligned in the stream header.

## B. Dedicated phase view

Selecting a phase opens a phase view in the Compositions glass. The heading names the stream and phase, and Back restores the previous group scroll. The view has space for more component rows at the design size. A is recommended because switching phases stays within the stream frame.

## Copy

Copy in a stream header writes its full overall composition and available temperature and absolute pressure to the existing process clipboard. Copy uses the component IDs and the precise mole fractions from the published snapshot. It uses the underlying K and Pa readings, including any displayed model or solved reference, so a Process Simulator feed can use Paste with T and P. This action is independent of the phase shown or the display basis. If T or P is absent, pasting keeps that destination value and the Copy feedback names the missing condition. Disable Copy when the stream has no composition.

The accepted transfer already records component amounts by phase. Use those to publish phase composition, and reuse the accepted organic-phase fractions for the solved PA draw. Bulk-only column-cycle samples keep their overall table and any independent conditions. The controls read the cached snapshot and never send an engine command or initiate a new flash.

The software mockups are in `tmp/column-phase-inspection-design/preview/`. Layout approval is pending.
