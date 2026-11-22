# Boundary Overview review

The shared Overview is used by the fluid generator, fluid void, gas intake, water intake, liquid hopper, waste outfall, flare stack, steel stack and brick chimney. Each retains its existing process controls and specialized readings. The generator's editable feed composition is labeled Recipe. For an editor, the configured temperature and pressure are shown in the setpoint fields once. A read-only view can display the corresponding values without fields.

The centered schematic shows local attached pipe faces and published instruments. Flow arrows use accepted transport, with different marks for idle and unavailable. Selecting a contact brings its card into view. Compact panels share the left area between the figure and Readings. Composition stays visible on the right. The card and JSON export use the column and vessel framework for conditions, component ordering, available phases and total and component flow rates.

Each sample comes from the physical contact's own island and its accepted interval. The contact records and lists are bounded in wire protocol `icheme-19`. The engine uses the same solver, transport and save format. The flare and chimney cards describe process inlet transport. The tip provides its own readings to the drawing. Inlet pressure stays unavailable when only tip pressure was published.

The figure and panel render with the same layout and row builders as the game. Twenty sheets include both themes, the standard and minimum sizes, a tall steel stack and a minimum-width generator reader. The fourteen existing vessel sheets matched their reference images.

The affected topology, codec, figure and panel selection passed 214 tests. The final duplicate-setpoint check added one test, and its class and the shared vessel layout class passed again with the final pane widths. All 141 required headless GameTests passed on the final source.
