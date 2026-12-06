# GUI tutorial audit

## Screen coverage

The audit found 14 IChemE screen classes. Thirteen have a `?` help marker and the film player is itself a tutorial. Transient dialogs belong to their host screen. The current manifest has 74 tours, 357 stops and 47 authored destinations. Shared equipment tours can also resolve the guide reference for the equipment being viewed.

| Area | Help brought up to date | Field Guide destination |
| --- | --- | --- |
| Control and DCS | Program, its template picker, DCS trend scales and pointer values, and manual display wall pairing on Displays | Program, Control Station and Display Wall steps |
| Process Simulator | Unit and stream inspectors, feed Overview, Composition and Solids, and all four column editor pages. Updated the sheet, sizing, materials and import directions | Simulator run, sizing, materials and sending designs, plus relevant crude and column steps |
| Piping Multitool | A tour for each of Pipe, Data cable, Power, Pipe Resize and Paint. Paint covers both pipe runs and assembled equipment | Construction chapter’s connections step |
| Equipment | Separate pump suction and discharge, active and passive cooling tower behavior, Fluid Generator, Electric Desalter, and ordinary vessel readings | The relevant equipment page or operating lesson where available |
| Field Guide and construction | Items tab, Construction Structure and Operation, and the Equipment Constructor's design picker and simulator import | Item descriptions, construction lesson, operating lesson and simulator import step |

## Link behavior

The final stop shows **Show me** when the tour has a related guide step, equipment reference or film. A text-only step opens at its own row. Closing the lesson returns to the screen that launched it. Opening a linked lesson from the simulator preserves the live run session. The Equipment Constructor saves its draft and can still save later edits after returning.

## Verification

- `testClasses` compiled the mod and its test fixtures.
- The six affected GUI and guide test classes passed 51 tests, including screen inventory, stop placement and guide destinations.
- The tutorial software renderer generated 52 sheets. The Displays, Program, Paint and natural-draft tower previews were inspected in light and dark themes across regular and compact layouts.
- The software checks did not exercise live Minecraft navigation. New tutorial wording was authored in English for the batch translation pass.

## Constructor opening crash

The December 6 client crash occurred while the constructor was creating its help button and loading the shared tour catalog. Adding the rack snap stop in `3c9b380d1` had taken the Piping Multitool's Pipe tour to eight stops, above the seven-stop validation limit. The English tour now explains custom colors and bare steel together. Snap to Pipe Rack and Save each still have a stop.

Four focused tests passed for the bundled catalog, destinations, multitool anchors and constructor anchors. The offline renderer produced 52 sheets, including the seven-stop Pipe tour and the constructor's design picker. The graphical client was not relaunched.
