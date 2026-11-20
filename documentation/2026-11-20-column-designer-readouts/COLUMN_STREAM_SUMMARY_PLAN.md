# Column composition stream summary proposal

Options rendered for discussion on 2026-11-20. The previews use illustrative values at 464 × 254 and 304 × 224 with both themes.

## Layout options

- **A. Inline summary, recommended.** Keep Input, Output, PA and Utilities. Put temperature and absolute pressure beside each named stream, then show its phase shares above the existing bulk component table. A short window shows the summary first and the component rows scroll below it.
- **B. Stream selector.** Keep the same groups and give each a stream picker. Display the selected stream's state, phase shares and components. A picker helps reach a distant outlet in a group with several long component lists.

Display only fluid phases present in the sample, using Vapor, Organic phase and Aqueous phase. Single-phase examples read Vapor 100% or Organic phase 100%. Phase labels wrap together with their percentages where needed. The footer's mass or mole selector sets the basis for both percent displays. Use the existing temperature and pressure selectors. Missing samples read as unavailable.

## Reading sources

- The current process component rows describe the last booked column cycle. Its accounts retain component amounts and energy. Some current port pressures are imposed model boundaries and current temperatures can be solved or enthalpy-based references. Qualify model values as such and use the same accepted cycle's table for product references.
- Accepted network transfers already carry phase-by-component amounts. Derive a phase share by summing the accepted moles in each phase or by multiplying each amount by its molecular weight before summing. If the UI shows actual nozzle values, use a consistent nozzle sample for components and phase shares and label the source. A solved-reference phase split can come from work the accepted solve already does. Leave a share unavailable if the stream only has bulk amounts. The GUI replays scheduled snapshots and initiates no flash or solve.
- The PA draw can use the accepted draw tray's temperature, pressure and selected organic-phase sample. The runtime has no independent PA return state.
- Cooling water inlet and outlet use the respective accepted endpoint readings. With parallel units, a shared header can supply its own state. Distinct branch pressures do not produce a representative average. Existing combined cooling water composition alone does not provide separate endpoint state.
- Ejector motive steam uses the accepted upstream state at its nozzle and the accepted motive transfer. A steam or aqueous-component label alone does not identify the stream's phase.

Approval of a layout is pending. The prototype copies and previews are in the worktree's `tmp/column-composition-summary/`.
