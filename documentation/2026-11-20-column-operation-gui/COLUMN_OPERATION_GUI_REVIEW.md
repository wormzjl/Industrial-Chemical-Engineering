# Column Operation implementation review

Implemented in the named Column Operation worktree.

| Area | Result |
|---|---|
| Ports | Set or expected flow beside actual flow, with temperature, pressure and buffer fill. A tilde marks product flow projected from the last accepted split. The shared unit keys convert all port flow cells to the selected mole or mass basis. |
| Hydraulics | Total tray pressure drop, peak flooding and limiting tray compare the clean design and the last cycle. The actual flood fraction uses the capacity applied in that cycle. Legacy designs, input-only templates and results at the wrong built diameter show a dash for Design. |
| Integrity | Fouling and Corrosion have separate sections. Clean trays is in Fouling and acts while stopped. Shell loss rate includes erosion when enabled. |
| Solver | Initialization, trigger, age, pending work, requested and accepted differences, refusals and advisories are grouped here. Restored indicates that the saved table has no original initialization route. Age counts online play since acceptance. |
| Settings | One molar form, with units after the value. Wide screens show both panels. Compact screens have a Settings key for the same form. Unit changes retain exact SI drafts and leave an invalid field in its original units for correction. |
| Control | The rotary switch mounts directly on the Control panel in Assembly and DCS. The pointer shows the latest requested position while the amber pilot indicates a waiting command. The screen keeps accepting input. |

The operation view reads cached cycle and accepted design results. The scheduling path and submitted SI setpoints keep their existing engine semantics. Assembly command replies carry the originating menu's sequence. Stop waits for the published stopped position. The saved reference is append-only under equipment shape fields 15, and the common wire registrar uses `icheme-10`.

Software renders of the shipped painters cover both themes at 624 × 344, 464 × 254 and 304 × 224. The selector-only sheet shows the four acknowledgement states. Render commands and paths are in [the render guide](../../tools/heat-gui-renders/README.md).

The focused checks passed across 31 selected classes and 409 distinct tests in the unit, crude-column and equipment tasks. The targeted reruns corrected outdated GUI assertions and the equipment gate classpath. Unit and GameTest sources compiled. Visual verification used offline renders.

## Queued input follow-up

Check parts, Start, Stop, Apply and Clean trays submit to the server immediately. Both column panels share one ordered queue per built location. One command per column runs at each engine bucket, allowing the ledger to finish Stop and the wear event to finish Clean before a later command reaches them. Accepted requests run after the menu closes. Replies identify their commands, and edits made after an Apply remain available for the next one. Process readings still come from the published snapshot.

The Assembly and DCS wire revision is `icheme-11`. All 182 focused tests passed across 14 classes, including consecutive admissions, Stop–Clean–Start order, independent columns, held events, closed sessions, sequenced replies and continued input while the lamp is lit. GameTest sources compiled. Both themes and the minimum panel size were checked in the software renders.

## Outlet names

A full product buffer names the affected port in the Operation status and in the Ports tab's `Outlet full` row. Assembly and DCS share the port-label formatter with the actual and target readings. Fixed outlets read Off-gas, Sour water, Distillate or Bottoms. Side outlets use the design's draw name, such as Draw 2.

The former product number came from the accepted split table's row position. The cycle now also reports the product's port role and draw index, including when the feed passes directly to the bottoms. The `icheme-13` Operation payload carries that identity. The cycle applies its existing throughput and accounting laws.

Offline renders checked the status and the scrolled condition table at 464 × 254 and 304 × 224 in both themes. All 144 focused tests passed across seven classes, covering both cycle paths, the port labels and the shared Assembly and DCS snapshot codec. GameTest sources compiled.
