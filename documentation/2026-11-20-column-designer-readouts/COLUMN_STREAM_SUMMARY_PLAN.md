# Column composition stream summary proposal

Options rendered for discussion on 2026-11-20. The previews use illustrative values at 464 × 254 and 304 × 224 with both themes.

## Layout options

- **A. Phase columns, recommended.** A shaded header aligns the stream name, temperature and absolute pressure. The next two rows align phase names and percentages in columns, separated by fine rules. The compact preview fits all three phase percentages before scrolling.
- **B. Conditions and phase table.** Temperature and pressure share a narrow column to the left of a phase list. The phase percentages line up with the component percentages. At the minimum height, scroll to see the last phase.

Both options keep the Input, Output, PA and Utilities groups and use the table's muted labels and cyan readings.

Display only fluid phases present in the sample, using Vapor, Organic phase and Aqueous phase. Single-phase examples read Vapor 100% or Organic phase 100%. Keep phase names and percentages associated at every width. The footer's mass or mole selector sets the basis for both percent displays. Use the existing temperature and pressure selectors. Missing samples read as unavailable.

## Stream separation

Compare the layouts on a group with several streams. The recommended version gives each stream a thin frame, its own full-width header and a visible gap above the next stream. The header carries the stream name and aligned temperature and pressure. Its phase split and components sit inside the same frame.

The second version uses the same header and gap with open-sided tables. In both versions a small marker beside the stream name uses the corresponding schematic port color where a port identity exists. The stream name, header and spacing convey the boundary by themselves.

The `sections/` software previews show Off-gas, Aqueous phase and Distillate together, with standard and minimum-size checks for the framed version. The examples are illustrative.

## Reading sources

- The current process component rows describe the last booked column cycle. Its accounts retain component amounts and energy. Some current port pressures are imposed model boundaries and current temperatures can be solved or enthalpy-based references. Qualify model values as such and use the same accepted cycle's table for product references.
- Accepted network transfers already carry phase-by-component amounts. Derive a phase share by summing the accepted moles in each phase or by multiplying each amount by its molecular weight before summing. If the UI shows actual nozzle values, use a consistent nozzle sample for components and phase shares and label the source. A solved-reference phase split can come from work the accepted solve already does. Leave a share unavailable if the stream only has bulk amounts. The GUI replays scheduled snapshots and initiates no flash or solve.
- The PA draw can use the accepted draw tray's temperature, pressure and selected organic-phase sample. The runtime has no independent PA return state.
- Cooling water inlet and outlet use the respective accepted endpoint readings. With parallel units, a shared header can supply its own state. Distinct branch pressures do not produce a representative average. Existing combined cooling water composition alone does not provide separate endpoint state.
- Ejector motive steam uses the accepted upstream state at its nozzle and the accepted motive transfer. A steam or aqueous-component label alone does not identify the stream's phase.

The owner approved the framed stream sections on 2026-11-20. Mixed phases use the aligned columns. The prototype copies and previews are in the worktree's `tmp/column-composition-summary/`. The revised sheets are in its `revised/` folder.
