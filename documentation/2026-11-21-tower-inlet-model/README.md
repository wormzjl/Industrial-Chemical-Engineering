# Cooling tower inlet models

Status — In progress since 2026-11-21. The model changes are on the batch branch.

The induced-draft and natural-draft tower each have one hot-water inlet. The factory inlet probe formerly generated a cap, a reinforced root, a cable drop and a wiring branch. Removing that entry from `EquipmentInstruments` clears the inlet in the placed model, constructor preview and native drawings. Both towers retain the basin temperature probe, basin level head and their wiring. The dashboard and control channels still read accepted inlet conditions from the process stream.

## History

- 2026-11-21. Removed the inlet hardware from both tower styles. Added Normal and Low native drawing cases and a regression that checks the inlet and retained basin hardware in both profiles. The standard induced-draft drawing dropped from 1,864 to 1,767 polygons and the natural-draft drawing from 2,679 to 2,565. The removed polygons were instrument steel and conduit. Restricted the earlier wiring lift to pipe and fitting surfaces, keeping curved equipment panels free of gaps while the wiring stays above flow badges. All 77 targeted tests passed.
