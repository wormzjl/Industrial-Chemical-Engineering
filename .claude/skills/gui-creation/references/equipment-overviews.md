# Equipment Overview

The drum and storage vessels establish the equipment layout. The column establishes the composition cards and the
industrial rotary control. Reuse the approved controls, layout and card code when moving another equipment family onto it.

- Put Readings and Corrosion on the left, followed by any fitted accessory settings under their own plates. Put
  setpoints on one page with short labels and units after the boxes. A display unit change leaves the command's units
  alone. The column's setpoint controls keep their molar basis. Show a configured value once, in its setpoint control
  when visible. Readings can show the actual measured value from the accepted snapshot.
- Use full-size, regular-weight units beside numeric boxes. Break long compound units at the slash and keep the slash
  with the denominator on the second line. Center the lines against the box and size the shared suffix column to fit
  the widest line.
- Reserve a narrow middle pane for the equipment schematic. Center it vertically in tall panes. Label every reported
  height, including fill and liquid interface heights, and give the datum. Draw actual connections, fitted sensors
  and accessories using the viewed equipment's facts. At compact widths the drawing and Readings can share a pane
  through tabs, with Composition visible beside them.
- Keep plant status scoped to the viewed unit and relevant attached pipelines. Use Normal information detail for
  operating readings and warnings. Detailed mode adds thermodynamic provenance, property-fit advisories and similar
  diagnostic material.
- Reuse `CompositionCard`, `CompositionTable` and the existing stream and clipboard builders. Give each stream a
  visually distinct title with flow, temperature and pressure centered in the heading. A phase tab shows its own
  composition. Use Vapor, Organic phase, Aqueous phase and Dense fluid where applicable. Water stays the name of
  the individual component. Order component rows by normal boiling point and show each component's rate.
- Copy the whole sample as JSON, including temperature, pressure, composition, and the total and component molar
  flow rates for streams. Keep each available phase in the export. Vessel inventory reports amounts instead of rates.
- Use scheduled accepted samples at the physical inlets and outlets. Distinguish a connected port awaiting a sample
  from accepted zero flow. Keep commanded inputs separate from accepted samples. A GUI open, tab press or copy reads
  cached data. Measurements that aren't present stay unavailable.
- Use the shared panel-mounted rotary selector for an existing run control. Keep its original position when replacing
  a different switch. Its bezel sits directly on the panel. Draw the operator's current intent and the amber queued
  pilot while the last accepted readings stay on the glass.

Use the same layout and data builders in the game and software renderer. Inspect light and dark at 464 × 254 and
320 × 240, including scroll positions and a tall pane. Exercise a flowing sample, a zero-flow sample and an unavailable
sample. Check what a reader can inspect and an editor can change.
