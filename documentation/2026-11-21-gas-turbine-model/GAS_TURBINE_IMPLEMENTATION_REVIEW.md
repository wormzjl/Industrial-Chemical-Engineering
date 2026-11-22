# Gas turbine implementation review

## Installed operation

The nine new turbine layouts mate to a separately constructed direct stack or HRSG with stack. Match the facing, duct datum and catalogue rating. The route resolves from persistent structure and fluid registration. Built-in stacks and integrated coils keep their saved layout selections. Reverse water flow in a modular HRSG carries zero recovered heat and reports a reverse-flow condition. The module reads the feedwater and product streams, pressure drop, recovered duty and stack temperature from the committed water interval.

The turbine fuel valve admits the mixture actually offered at the inlet. Accepted vapour components contribute their lower heating value. The accepted liquid and solid mass fractions cause wear through the existing machinery settings. At 100% contamination the erosion rate uses the configured peak erosion life of eight process hours by default. Clean fuel stops that wear. At zero health the plant closes fuel admission and reports failure. Health is saved under the fuel receiver's existing machinery identity.

The simulator rejects fuel beyond the pressure-dependent cap through its named outlet. It warns on a contaminated turbine feed and returns that mixture to the flowsheet. This steady-state design block does not advance machinery health. With adequate combustible feed at 1.10 times combustor pressure, the HD-300 is capped at 91.67 MW.

## Energy, replay and save

Accepted fuel splits into shaft power, casing loss, unused shaft capacity and exhaust. A committed fuel span funds one following window. Identical contiguous windows may extend an existing input once already paid. The water step's temperature and heat capacity are immutable, its rate is capped at the sensible exhaust energy, and the coordinator stops replay at the first change. Accepted water heat debits the dated ledger. Expired, displaced or disconnected unused energy settles to the stack. Saving settles unadmitted windows, and a running water solve keeps its already admitted input until completion. The checkpoint reloads the modular link cold and does not restore a certificate dependent on its transient gas.

## Qualification

- 118 selected tests passed in seven classes, including idle, half-load and rated fuel partition checks for all nine ratings, pressure-limited mixed fuel in the simulator, wear for liquid and solids, a split and retried recovery window, and a bounded certificate materialisation.
- Compiled production and test sources. The new reference icon and nine new layout fixture rows were generated. Existing fixture rows were preserved. The generator also identified unrelated drift in the existing vertical-heater row.
- Auto-review declined the GUI test invocation under the owner's model-testing instruction. Layout and in-game tests were left to the owner. The full hot-gas and water loop, loaded/unloaded parity, restart during an outstanding hot interval and comparative plant dispatch counts have not been exercised.
