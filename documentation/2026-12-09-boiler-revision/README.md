# Boiler revision

Purpose: the owner's review of the 0.42.0 shell boiler and kettle steam generator. One sizing dimension, a safety
valve place, a water holdup that leaves room for the tubes, a boiler figure drawn like the equipment, a feeder with
its own item screen, ash by fuel through an ash port, a liquid fuel buffer, control valves on the model, and the look
and textures from real references.

Status: planning, 2026-12-09, on `claude/boiler-revision` (from main `34fe76e29`, 0.42.0).

## The owner's requests (2026-12-09)

- Shell boiler and kettle in steam service:
  - one dimension in the constructor;
  - a pressure safety valve can be fitted;
  - a realistic water holdup: the water does not fill the whole volume;
  - the GUI's equipment figure carries at least a drum's information, as an actual drawing.
- Boiler model:
  - the solid fuel fired boiler gets a solid (item) port that supports automation, and a feeder with its own screen;
  - each solid fuel has its own ash content, and the ash leaves by dedicated ports;
  - these two apply to the solid fuel fired still as well;
  - details and textures from a good real reference;
  - the control valves of the ports drawn in the 3D model.
- The three heaters are called Solid fuel fired, Liquid fuel fired and Electric.
- The liquid fuel fired boiler's fuel line is easier to reach, and it has a fuel buffer like the fired heaters'.
- Every GUI: a label goes in two lines beside its box when it can (seen on the boiler page, whose Controls and Drum
  labels stand above their boxes).

## Owner decisions (2026-12-09)

| Question | Decision |
|---|---|
| Which equipment the first four points cover | Both the shell boiler and the kettle in steam service, all four |
| The one dimension | The shell's diameter; the length follows it |
| The feeder's screen | An item screen with the player's inventory: fuel and ash slots, the firing, fuel left and ash-pit fill |
| The ash | Fly ash up the stack as particulate; the rest as ash items at the ash port; a full ash pit stops the firing with an alarm |
| Labels in every GUI ("Put text in 2 lines when you can, this applies to all gui") | Beside the box in two lines wherever they fit, wide ratio units broken at the slash; a label that needs three lines goes above its box alone, the rest of its group stays beside (replaces the kit's whole-group rule) |

## Documents

- `BUILD_REVIEW.md`: what was built, with the sweeps, gates and renders (GUI two-line labels first).

(The plan follows.)

## History

- 2026-12-09: batch opened on the owner's review; four readings settled with the owner (table above).
- 2026-12-09: GUI two-line labels (`491f4373a`, branch `claude/gui-two-line-labels-09136a`): each label beside its box
  in two lines where it fits, ratio units broken at the slash, the boiler pane on the overviews' 24 px unit place;
  sweep 1988 to 1218 above-labels; selected gates green; the owner kept the overview pane at 152 px (A); a 4 px gap now stands over a label above its box after a label
  beside its box (`BUILD_REVIEW.md`).
