# Amine absorption: the absorber, the regenerator and the sour water stripper

Status: **Second part merged as 0.47.0 (2026-12-30)**; the first part as 0.45.0 and a load fix as 0.45.1 (2026-12-26). Branch `claude/gallant-bhaskara-bd89db`. What is open stands in the CHANGELOG's 0.47.0 entry.

## Purpose

Remove hydrogen sulfide and carbon dioxide from gas with aqueous amines (MEA, DEA, MDEA): an absorption column, the
amine regenerator and a sour water stripper on the distillation column, the bound gas in the fluid network, amine loss
and corrosion, the units in the reaction test world.

## Owner decisions (2026-12-25)

- In the reaction test world the absorber stands ahead of the placeholder purifier; the purifier stays. A pressure swing
  unit is a later package.
- The distillation column is modified so that it runs the amine regenerator and the sour water stripper.
- Amine loss and corrosion are in scope.
- "Others as recommended": MEA, DEA and MDEA; sieve trays now, packing later; the bound gas as non-volatile compounds
  (not tags), on a kernel measurement first; per-tray efficiencies for hydrogen sulfide and carbon dioxide in the
  absorber; no Claus unit.

## Documents

| Document | Holds |
|---|---|
| [AMINE_ABSORPTION_PLAN.md](AMINE_ABSORPTION_PLAN.md) | The plan: decisions D1 to D9, the checks before a build, the packages and threads, the column's changes with their code sites, the simplifications open to veto |
| [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md) | Two faults of the fluid network that the shared hydrogen unit found: a spillback that stayed shut, a trace of oil that refused a junction its gas; rules, proof, counters |
| [AMINE_ABSORPTION_REVIEW.md](AMINE_ABSORPTION_REVIEW.md) | Review of the first merge into `main`: what merges and what waits, the code reviews, what moves, the merge checklist, what is not verified |
| [WEILAND_PROPERTIES_DATA.md](WEILAND_PROPERTIES_DATA.md) | Weiland 1997 and 1998 as read: density and viscosity correlations with their checks, the measured density, viscosity and heat capacity rows of the single amines |
| [MEASURED_LOADINGS_DATA.md](MEASURED_LOADINGS_DATA.md) | Measured partial pressures of CO2 and H2S over MEA, DEA and MDEA from open sources, with each source's cautions, and measured heats of absorption |
| [TRAY_MASS_TRANSFER_DATA.md](TRAY_MASS_TRANSFER_DATA.md) | Sieve tray transfer units, interface area, enhancement factors and property correlations as read, two worked trays, reported tray efficiencies |
| [FOAMING_SOURCES.md](FOAMING_SOURCES.md) | Foaming of amine solvents as read: system factors, hydrocarbon, solids and salts against foam height, plant events, Fair's entrainment fit, a proposed law |
| [LOSS_CORROSION_SOURCES.md](LOSS_CORROSION_SOURCES.md) | Amine degradation, heat stable salts, losses and corrosion rates as read from 27 sources, with proposed laws |
| [VERSTEEG_KINETICS_DATA.md](VERSTEEG_KINETICS_DATA.md) | Versteeg 1996 as read: the rate of carbon dioxide with MEA, DEA and MDEA, with the two printed equations that contradict the paper's own tables |
| [BOUND_GAS_COMPOUNDS_REVIEW.md](BOUND_GAS_COMPOUNDS_REVIEW.md) | The amines and the bound-gas compounds measured on the kernel: candidates A to C fail, form H passes all but one line for MDEA; section 8: what is in the catalog |
| [DRY_END_REVIEW.md](DRY_END_REVIEW.md) | Why steam with a trace of a bound compound has no answer: the cause in the three-slot flash, the fix as built |
| [SOUR_WATER_IONISATION_REVIEW.md](SOUR_WATER_IONISATION_REVIEW.md) | Hydrogen sulfide in free water (W1): the constant, the check against the sour water law, the column's top, what moved, the recipe for the hydroprocessing units |
| [AMINE_COLUMN_MODEL_REVIEW.md](AMINE_COLUMN_MODEL_REVIEW.md) | Code review of C2 and C4 (the amine property model, the aqueous seed and route): fixes needed, findings F1 to F16 |
| [ABSORBER_COLUMN_REVIEW.md](ABSORBER_COLUMN_REVIEW.md) | Code review of the several feeds (C5), the absorber and its tray efficiencies (A1) and `BoundGas`: findings F1 to F17, claims without a test |
| [VESSEL_EXCHANGE_REVIEW.md](VESSEL_EXCHANGE_REVIEW.md) | Code review of the vessel exchange for bound gas (N1): findings F1 to F12, claims without a test |
| [COLUMN_PLANT_REVIEW.md](COLUMN_PLANT_REVIEW.md) | Code review of the plant's amine service (C6a), the trip rule and loss and corrosion (L1): findings F1 to F15, claims without a test |
| [FOAMING_COLUMN_REVIEW.md](FOAMING_COLUMN_REVIEW.md) | Code review of foaming in the column model (F1a) and the warm start of a salted solvent: findings F1 to F12, claims without a test, points for F1b |
| [COLUMN_PLAYER_SIDE_REVIEW.md](COLUMN_PLAYER_SIDE_REVIEW.md) | Code review of a player's column in amine service (C6a step a4, C6b): findings F1 to F11, the 26 places the absorber's package changes, behaviour without a test |
| [ABSORBER_EQUIPMENT_REVIEW.md](ABSORBER_EQUIPMENT_REVIEW.md) | Review of the absorber as equipment (A2), by reading: 5 defects, 3 risks, 12 notes; the 26 sites of the player's side, each handled or not |
| [SOUR_WATER_SERVICE_REVIEW.md](SOUR_WATER_SERVICE_REVIEW.md) | Review of the sour water service and of the absorber's first solve (T1), by reading: 4 defects, 4 risks, 12 notes; the rulings are in the plan's section 4 |
| [NETWORK_SOLUTE_SURVEY.md](NETWORK_SOLUTE_SURVEY.md) | Survey by reading, 2026-12-26: how the network's solutes, speciation and every other reaction model stand today (tags, records, the plan per compound list, where the laws run, books, formats, the owner's earlier decisions), for the one model of `UNIFIED_AQUEOUS_MODEL_PLAN.md` |
| [UNIFIED_AQUEOUS_MODEL_PLAN.md](UNIFIED_AQUEOUS_MODEL_PLAN.md) | Plan, 2026-12-26: one water chemistry for the whole network and every column, by the owner's rule. Species and reactions as records, one solver, a plan per compound list whose matrix and active set pick the algebra; two links to the phases; where the ions live; simplifications S38 to S44; stages A1 to A6 |
| [UNIFIED_AQUEOUS_A1_REVIEW.md](UNIFIED_AQUEOUS_A1_REVIEW.md) | Review by reading, 2026-12-26, of stage A1 (`science/aqueous`, 41 records): 4 defects, 5 risks, what A2 needs; constants and algebra found right |
| [UNIFIED_AQUEOUS_A2_DESIGN.md](UNIFIED_AQUEOUS_A2_DESIGN.md) | Design, 2026-12-26, before the closure's code, of stage A2 (its section 9: ammonia's Henry record, built): one closure for a vessel, its two bookings, trigger, no answer, what the records replace, the tests that move |
| [UNIFIED_AQUEOUS_A2_REVIEW.md](UNIFIED_AQUEOUS_A2_REVIEW.md) | Review by reading, 2026-12-27, of stage A2 (the network on the one law, 48b693483): 13 findings with their rulings, 11 to fix before its Gradle run; the booking in a live interval found exact |
| [UNIFIED_AQUEOUS_A3_DESIGN.md](UNIFIED_AQUEOUS_A3_DESIGN.md) | Design, 2026-12-27, before code, of stage A3 (the columns on the one law, no service): what goes, water or oil trays by the feeds, the condensate as the player's choice, S41 refuted, the references that move with old and new values, tests, order, six questions |
| [UNIFIED_AQUEOUS_A3_REVIEW.md](UNIFIED_AQUEOUS_A3_REVIEW.md) | Stage A3 as built, 2026-12-27: what changed, what moved with its bound, the strippers' 13 % against the measured points, columns that do not solve, what waits for Gradle |
| [UNIFIED_AQUEOUS_A4_REVIEW.md](UNIFIED_AQUEOUS_A4_REVIEW.md) | Stage A4 as built, 2026-12-28: one pH for walls, contents and column products, the amines' attack as records, what moved, what keeps a pH of its own |
| [UNIFIED_AQUEOUS_A3_CURES_REVIEW.md](UNIFIED_AQUEOUS_A3_CURES_REVIEW.md) | The ten findings of the reading of A3 cured, 2026-12-28: the one floor of an amine solvent, the author's two answers, what moved |
| [UNIFIED_AQUEOUS_A4_CURES_REVIEW.md](UNIFIED_AQUEOUS_A4_CURES_REVIEW.md) | The ten findings of the second reading of A4, S54 and S55 cured, 2026-12-28: a water is read once, where its state is made; the four doubts answered |
| [RATED_TRAYS_REVIEW.md](RATED_TRAYS_REVIEW.md) | Rated trays for any water in every kind of column (S54), the wall under a returned condensate (S55), carbon dioxide's ions in numbers (S53), 2026-12-28 |
| [COLUMN_PROOF_REVIEW.md](COLUMN_PROOF_REVIEW.md) | Stages A2 to A4, S54 and S55 proved under Gradle, 2026-12-28: each failure with its cause and cure, every number that moved, the stored cases made again, the columns' material |
| [SULFUR_DIOXIDE_WATER_REVIEW.md](SULFUR_DIOXIDE_WATER_REVIEW.md) | Sulfur dioxide and the mercaptans in the water chemistry (package W), 2026-12-29: records and sources, what ionises alone, the cubic's solubility, what moved, an older fault of the vessel's closure, four screen faults |
| [COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md) | Faults of the columns on the merged engine, 2026-12-26 and 27 (T-502's table of a surge and T-501's start in sections 4 and 5): T-302's refused solve (the cold seed) and its notice, T-401's flooding notice; what a full treated gas outlet does, with options |
| [NIGHT_FAULTS_REVIEW.md](NIGHT_FAULTS_REVIEW.md) | The column thread's part of the batch review, 2026-12-30: the faults of the joined test world and of coking seed 441 in one table, each with its cause, cure and commit, and what stays open |
| [SUCTION_LINE_REVIEW.md](SUCTION_LINE_REVIEW.md) | P-502 may never lift in U-500 alone, 2026-12-27: a still line keeps the gas it was built with; cause, two runs of one build, options, and the rule as built (S48) |
| [MAKEUP_PRESSURE_REVIEW.md](MAKEUP_PRESSURE_REVIEW.md) | Make-up hydrogen on pressure control, 2026-12-27 (S49): a valve that feeds a gas space holds its pressure; the real practice, the law, its tests, and what a rig's `refill` becomes |
| [ABSORBER_GAS_SIDE_PLAN.md](ABSORBER_GAS_SIDE_PLAN.md) | Plan, 2026-12-27, not built: an absorber's gas side as a vessel of the network, so a recycle loop is one gas space; the five faults of the buffered gas ports, the facts, three options, the steps. Starts when the test world passes (owner) |
| [HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md) | Plan, 2026-12-28, scope approved, not built: the three hydroprocessing units against real practice (bed rises and quench shares, U-500 as a real two-stage unit with its unconverted oil going round, a product column for U-400, relief and bed limits); starts with the absorber's gas side when the test world passes |
| [HOLD_CONTAINMENT_PLAN.md](HOLD_CONTAINMENT_PLAN.md) | Limiting how far a hold spreads, 2026-12-29: units wait for a held network while it is retried and a control acts once on a reading (written, not built or tested); a study of ending a network at a one-way device (a let-down valve with a large pressure drop), its facts read, no options yet |
| [HYDROPROCESSING_DESIGN_BASIS.md](HYDROPROCESSING_DESIGN_BASIS.md) | Design basis, 2026-12-29: step 0 of the realism plan. Real practice for the three hydroprocessing units, each figure with a source that was read (26 sources, one maker's brochure): safety valve set, bed limits, quench, the residue unit's space velocity and vessels, the two-stage cracker's scheme. Section 3 holds the design values; the main thread's rulings on them are in the README's history. |
| [TEST_WORLD_LAYOUT_BASIS.md](TEST_WORLD_LAYOUT_BASIS.md) | Layout basis, 2026-12-29: refinery plot plan practice read from nine sources (rack spine, equipment by the rack, spacing in metres, tiers), and how the reaction world is placed today. Rules, no plot plan. |
| [RACK_STEEL_PLAN.md](RACK_STEEL_PLAN.md) | Plan and record, 2026-12-29: the pipe rack's steel drawn as a real rack (owner: "This looks so wrong", "this shall not happen"). The frame hangs under the floor so no line cuts a girder, a leg is one plain column a side, X-braced bays; the bits a leg reuses; what moved |
| [TEST_WORLD_LAYOUT_PLAN.md](TEST_WORLD_LAYOUT_PLAN.md) | Plan, 2026-12-29, not built: the reaction world as a refinery. One north-south main rack, the hydroprocessing units west of it and U-800, U-600, U-700 east, a unit rack in each unit's centre with two rows of equipment, which lines go on a rack, the code steps L1 to L6, a layout test. The batch's last package. |
| [WATER_CHEMISTRY_REVIEW.md](WATER_CHEMISTRY_REVIEW.md) | Review, 2026-12-29: the one independent review of the whole water chemistry at 358435983 (plan stage A6). Conservation exact in 21,000 random vessels, no wrong constant found; two A findings (one liquid held in two equal slots; a water without an amine can hold its network), the open "due for ever" fault traced (B1), three more B and fifteen C findings. The fixes are ordered in the README's history. |
| [UNIFIED_AQUEOUS_A3_FINDINGS_REVIEW.md](UNIFIED_AQUEOUS_A3_FINDINGS_REVIEW.md) | Stage A3 read by a second reader, 2026-12-28 (a6388b4af against 2cfc2beba): 10 findings with rulings, three a player can reach (a water wash behind an amine absorber passes its gas untreated; caustic beside a trace of amine; an ejector's steam booked to the sump) |
| [UNIFIED_AQUEOUS_A4_FINDINGS_REVIEW.md](UNIFIED_AQUEOUS_A4_FINDINGS_REVIEW.md) | Stage A4, the cures of A3, S54 and S55 read by a second reader, 2026-12-28 (a6388b4af..2f01ad5ba): 10 findings with rulings; the heaviest, a water solved on the client's draw and on the server thread for every view and wall, ruled by one rule (a water is read where its state is made, once) |
| [ABSORBER_RUN_REVIEW.md](ABSORBER_RUN_REVIEW.md) | Review of the running absorber's entry, the 200 bar limit, the start from another duty and the high-pressure flash: F1 to F17 |
| [COLUMN_PLAYER_SIDE_REVIEW.md](COLUMN_PLAYER_SIDE_REVIEW.md) | Review of a column's saved amine state (a4) and the player's side (C6b): F1 to F11, and the 26 places where it assumes a condenser, a reboiler or one feed |
| [TEST_WORLD_TREATING_PLAN.md](TEST_WORLD_TREATING_PLAN.md) | T1: three absorbers, the regeneration unit U-600 and the stripper's place in the reaction test world; controls, water balance, the build's steps |
| [BOTTOM_NOZZLE_DRAW_PLAN.md](BOTTOM_NOZZLE_DRAW_PLAN.md) | S34: what a bottom nozzle draws from a vessel of two liquids (the draw by layer, the owner's D3 B of 2026-11-17); code sites, vessels in numbers, tests that move, proof runs, as built |
| [COLUMN_PLANT_SERVICE_PLAN.md](COLUMN_PLANT_SERVICE_PLAN.md) | Package C6, survey and build plan: how an amine column runs in a plant and on the sheet, the code sites as read, the steps C6a and C6b with their tests, ten questions with a pick |

Tool: [tools/amine-absorption/](../../tools/amine-absorption/README.md). Papers (git-ignored): the main checkout's
`research/2026-12-25-amine-absorption/papers/`.

## History

- 2026-12-25: survey of the column, the speciation law and the unit pattern. The five papers read; the equilibrium law
  of Weiland, Chakravarty and Mather 1993 written as `tools/amine-absorption/dm-law.mjs`. Its Table I is on a kmol
  basis; the scan shows the hydrogen sulfide row's ln T coefficient in the wrong column and no minus sign on the two
  carbonic rows' first constant; both read against Edwards 1978 (ratios 0.73 to 1.06 at 25 and 100 °C).
- 2026-12-25: the column solver read for the regenerator and the stripper (what goes through the thermo interface, the
  condenser's reflux fraction, feeds, the sump, the seeds, the plant side). Plan revision 1. Threads: `amine-kernel`
  (M1), `column-service` (C1, C3).
- 2026-12-25: C1 (`9bd7867b5`, `7526a202a`): the column's route, audit and hydraulics read an interface,
  `V3ColumnProperties`, from one factory; PR78 implements it. A forwarding model gives the crudes' and the water and
  ethanol column's results bit for bit; one without derivatives gives them within the closure.
- 2026-12-25: C3 (`8ecefa6db`): `V3ColumnSpecification.TotalReflux`, the split stated once in `V3Reflux`. Water and
  ethanol with nitrogen, condenser at 320 K, solves cold at 0.885, 1.77 and 3.54 MW with no distillate stream. A ratio
  of 200 still loses 0.18 mol/s of distillate of 102 fed, so it stands 0.14 mol/s off total reflux; the distance falls
  as 1/(1 + R), to 1.4e-7 mol/s at 1e10. Network and door refuse the specification until C6.
- 2026-12-25: plan revision 2. The law against 206 measured points (CO2 over MEA 1.3 to 1.7 times high above a loading
  of 0.25; the published parameters stand, a refit was run and not taken); the tray rate law; the loss and corrosion
  package; a strong anion as an input of the law. Threads: `amine-law` (J1) started.
- 2026-12-25: the amines and the bound-gas compounds measured on the kernel (`AmineProbe`, no change to `src/`); the review holds the verdict
  and, in its section 6, what sets a bound compound's enthalpy.
- 2026-12-25: plan revision 3. The kernel measurement read and merged: form H with an enthalpy offset field (K1), the
  dry end of the flash to be fixed in the engine (H1). The owner: liquid hydrocarbon at the inlet makes foaming part
  of the batch (D10, package F1).
- 2026-12-25: the foaming law set from read sources (plan D10, check M7): the tendency, the system factor, the carry-over.
- 2026-12-25: J1, first half: the equilibrium law as the pure class `science/solute/AmineLaw` with `AmineLawTest`, no caller
  yet. A Newton root on the logarithm of the charge ratio takes at most 50 charge evaluations at the 72 reference states.
  It takes a strong acid's anion (heat stable salts) in the charge balance and the ionic strength,
  and caps the molality its interaction sum reads (extrapolation rule of D1). Compiled and tested (14 tests).
- 2026-12-25: K1. The amines and their bound compounds are in the catalog (`refinery-tier1-r7`), with an optional enthalpy offset in the property
  record and MDEA's acentric factor from its own vapour pressure. H1: the dry end diagnosed, no fix built.
- 2026-12-25: C2 (`7ef675f5d`): `V3Chemistry` on the request and `V3AmineProperties`: apparent components on the axis, the
  law's gas fugacities, the package's enthalpy on the true composition; the liquid's density a method of the property
  model. Numbers by a probe: the gas fugacities within 2.4e-13 of the law; the heat of absorption at
  80 °C and loading 0.3 is 90.6 (MEA), 39.3 (DEA) and 44.3 (MDEA, 45 wt%) kJ/mol of CO2.
- 2026-12-25: C4: the regenerator's own seed (`V3AqueousInitializer`) and route (`V3AqueousRoute`), total reflux, no
  crude rung. MEA 30 wt% at loading 0.45 on 16 trays: lean loadings 0.239, 0.173 and 0.105 at 6, 7.5 and 9 MW (plan:
  0.25, 0.20 and 0.15, up to 0.03 leaner). The sweep of 144 columns solves from the seed alone with MEA, DEA and MDEA,
  the MEA one as a test left out of the lane. Outside the sweep: a duty below the heat that brings the feed to its
  boiling point has no two-phase solution and fails as `NONCONVERGENCE`; a feed above its bubble point fails in 12 of
  72 random columns.
- 2026-12-25: A, C2 and C4 in the lane (`8402e4ce8`): the picks since `f5eeea0c2` pass, 4,037 tests at first and the 13 of
  the amine classes after their catalog joined the column lane's class path; the sweep 144 of 144. A column reads the
  cubic's enthalpy of water, the network adds its steam-table correction (69 to 82 J/mol, 40 to 120 °C): for C6.
  `V3ExactWarmStartSweepTest.physicallyAcceptedLiquidOnlyState…` (left out of the lane) fails, and with the same state
  and check on `91670ae4a`, before C1.
- 2026-12-25: K1, the review fixes of C1 and C3, C2 and C4 merged into the batch branch (`0b91b6eec`). The dry end is
  to be fixed by form A of `DRY_END_REVIEW.md` (a lost reseeded slot starts once more by descent; no answered state moves).
  The sour water law takes `Speciation`'s activity form. One wide test run for the catalog and the flash is the kernel
  thread's, on the merged tree.
- 2026-12-25: H1 built (`8b0e9a504`): a reseed that gains no phase starts it once more by descent. No dry-end state is without an answer, and
  the 7 392 older states are the same to the bit; 91 to 281 kernel evaluations a rescue. The wide test run on the merged tree
  (6 564 tests) failed 57; 44 were recorded lists and one advisory line, corrected and run again. Left: the 13 tests on the column thread's `AmineTestCatalog` (the records it lays over are bundled now) and the two language tests.
- 2026-12-25: C2 and C4 reviewed by reading (`AMINE_COLUMN_MODEL_REVIEW.md`): no PR78 result can move; the model is right; the seed never
  flashes the feed and takes a light gas into its bubble points; the tests stood on the overlay records. Fixes with the column thread.
- 2026-12-25: J2: the sour water law as the pure class `science/solute/SourWaterLaw` with `SourWaterLawTest`, no caller yet;
  the script prints one state in full digits (`point`) and takes strong ions. The ions' activity is
  `Speciation.gamma` at B = 0 in both. Compiled and tested (10 tests; the 20 selected classes pass).
- 2026-12-25: J2 (`SourWaterLaw`) and H1 (the three-slot flash's descent start) merged into the batch branch (`37f2468ce`).
  Threads now: W1 (`amine-kernel`), J3 the tray rate law (`amine-law`), the review's fixes of C2 and C4 in the lane
  (`column-service-property`).
- 2026-12-25: C2 and C4 on the shipped records (K1), `AmineTestCatalog` gone. MEA at 6, 7.5 and 9 MW: lean loadings 0.232,
  0.162 and 0.102 (0.239, 0.173 and 0.105 before the enthalpy offsets). Feeds that flash on their tray solve: the feed's
  flash was the model's own everywhere, the seed ignored its vapour, and tall columns stalled on a short front, which the
  stage grid places; the duty continuation went, never used. A reboiler too small to boil the solvent is refused before
  the solve. Of 220 random columns 61 are refused so, 148 solve and 11 fail; 9 of the 11 have a condenser set hotter than
  the top tray and solve with one at 30 °C.
- 2026-12-25: the findings of `AMINE_COLUMN_MODEL_REVIEW.md` built (F1 to F14). Dissolved light gas is seeded as vapour that
  leaves at the feed tray and stands in no bubble point: of 72 regenerators with 1e-4 to 3e-3 of methane 9 failed before and
  none does now. A rung that throws is a failed rung; two refused Jacobian probes are a failed attempt, not an internal
  error. The flash has a third start, from the split of a mostly gaseous feed: 28 of 5,400 such feeds up to 10 bar do not
  close (33 before). The data revision names the law's shared constants (`AmineLaw.SHARED_REVISION`). Sizing, the operating
  point and the editor refuse a chemistry until C6.
- 2026-12-25: F15, the flash at 7 MPa (no fix, for A1): a loaded solvent is one liquid. A gas-free solvent is called all
  vapour at 40 °C for the three amines, at 70 °C for DEA and MDEA and at 120 °C for MDEA: the cubic has one root there and
  both phases stand on it. At 7 MPa 243 of 1,800 mostly gaseous feeds do not close (275 before).
- 2026-12-25: a condenser set hotter than the overhead idles (owner thread's decision): no duty, no reflux, a notice. The
  reference column at 7.5 MW with its condenser at 120 °C: overhead 73.1 mol/s at 99.9 °C with 30.0 of water and 0.17 of
  amine (45.3, 2.9 and 0 at 50 °C), lean loading 0.159 (0.162). Of the 220 random columns 61 are refused, 157 solve and 2
  fail. Open: 0.02 to 0.5 K below the switch most columns still fail, because the flash of an overhead at its dew point does
  not close (Newton does); it belongs with the flash work of A1. Tests on the merged tree (`041733f78`): the picks against the
  batch tip pass, 3,187 in 462 classes, and the sweep of 216.
- 2026-12-25: the review's fixes of C2 and C4 and the idle condenser merged (`0b879e4ba`). W1 built and parked on its
  branch (plan section 7). Threads now: C5 and A1 (`column-service-property`), J3's tests (`amine-law`), the plant
  side's survey and plan for C6 (`amine-kernel`).
- 2026-12-25: J3: the tray rate law of D6 as the pure class `science/masstransfer/TrayRateLaw` with `TrayRateLawTest` and
  its reference `tray-rate-law.mjs`, no caller yet. On the note's assumptions D6's numbers come out within 3 %; water's
  surface tension, which D6 names, takes 15 % off the MDEA tray's area and 5 % off carbon dioxide into MEA. The interface
  area is a blend of the spray and froth fits from half to twice their switch, where they do not meet.
- 2026-12-25: C6 surveyed and planned (`COLUMN_PLANT_SERVICE_PLAN.md`, no code). A passing column gives its feed no reboiler
  heat today, so a cold amine loop could stay cold; the plan's Q2 answers it.
- 2026-12-25: J3 (`TrayRateLaw`) merged; the C6 survey accepted and its questions answered (plan section 4). Threads
  now: C6a (`amine-kernel`), N1 (`amine-law`), the shared `BoundGas` split, C5 and A1 (`column-service-property`).
- 2026-12-25: the three bound hydrogen sulfide compounds weigh their parts' sum. They were 1.2e-7 kg/mol heavier, because
  the script held its own rounded mass of the gas (0.034081 for 0.03408088); it now reads the gas's record. Their standard
  densities follow, so their molar volumes are unchanged. The records keep their first revision: they are not on `main`.
- 2026-12-25: C6a built: a running column in amine service. The network's rich solvent goes onto the column's apparent axis
  and its products back; an idle condenser closes on the bottoms; a reboiler that cannot boil the solvent heats it as it
  passes. A loop at 6 MW and 40 °C has its first accepted solve after 66 s and is within 1 K of its end after 6 minutes. Left: the saved table (state
  format 59). As built: the plan's section 10.
- 2026-12-25: C5: a column takes several process feeds, each at its stage or the sump (`V3FeedSpec`), so live steam into an
  amine regenerator is a feed of water vapour at the sump. The reference regenerator on 187 mol/s of saturated steam at 3 bar
  and no duty: lean loading 0.156 (0.162 reboiled), 16.1 % more water in the bottoms. A water and ethanol column with a second feed
  above, on and below the first closes strictly. One-feed columns are the same to the bit: 14 columns (crude with draws,
  steam and pumparounds, dry top, aqueous, amine) by a probe on the code before and after. Not solved: a second feed that is nearly all
  vapour above the first in a column without reflux (the trays between are almost dry).
- 2026-12-25: A1.1, the flash by role (closes F15). At 7 MPa and 40, 70 and 120 °C a solvent of each amine is one liquid, gas-free
  or loaded, and a dry gas one vapour. The 7,200 mostly gaseous feeds from 1.2 to 70 bar all close (271 did not), and so do
  35,280 solvents of any loading from 25 to 130 °C over the same pressures; the largest fugacity difference is 1e-12.
- 2026-12-25: the band below the idle switch was a rule, not a flash. The dry trays above a feed drop the pressure, so the
  overhead's dew point lies 0.04 to 0.37 K below the top tray; between the two a condenser cools and condenses nothing, and
  the reflux column that was asked for does not exist. The condenser now idles down to the dew point, with its sensible duty
  (20 to 400 W). The ten columns solve at each of 0.01 to 20 K below the switch, but for one state of one column (random column 190,
  2 K below: the condenser check reads 1.2e-8 against 1e-8, because the trace floor drops 5e-9 mol/s of amine from the drum's
  vapour). Of the 220 random columns 61 are refused, 158 solve and 1 fails; the sweeps solve 432 of 432, the hot feeds 72 of 72.
- 2026-12-25: A1.2 to A1.4, the absorber: Murphree vapour efficiencies on the trays of any column, a column without condenser and
  reboiler, its seed and route. The reference cases are in `V3AbsorberTest`. Of 1,296 absorbers (three amines, three gases, 6 to 20
  trays, 5 to 70 bar, solvent at half to one and a half times the need, gas at 30 and 50 °C, two lean loadings) all solve, strictly
  and at the game's closure, 1,288 of them directly and 8 from fewer trays; at the game's closure 5 Newton iterations at the median. Columns without the new fields are the same to the
  bit: the 14 columns of the probe. A regenerator's lean loading does not know its trays' efficiency (0.001 at a quarter of it):
  its trays are pinched at the feed and its reboiler sets the loading.
- 2026-12-25: A1.5, the efficiencies from `TrayRateLaw` on a column's own profile, in two solves. Hydrogen sulfide into MDEA at 50 bar
  0.83 to 0.90, carbon dioxide 0.043; carbon dioxide into MEA at 2 bar 0.09 to 0.23. The same 1,296 absorbers all solve on them. A
  third pass moves the treated gas by less than 5 % in 1,221; the others are solvents at half the need and hydrogen sulfide
  in ppm beside carbon dioxide (MEA, DEA), up to 62 %. The one tried further (DEA) settles in the fifth pass.
- Against the plan's estimates: carbon dioxide into MEA leaves 9 to 11 % of it, not 1 %. The absorption heat boils water off the hot
  trays and it condenses on the cool ones above, so the middle stands near 89 °C and the solvent there holds the gas back.
  Dissolved methane is five times the plan's 1e-4: the model's Henry constant at 50 °C is 5.2 GPa in water, as measured, and 0.77 GPa
  in 45 wt% MDEA. Hydrogen's is 119 GPa in water, 15 times the measured one, and 10 GPa in that solvent, near the plan's figure by
  chance. Not changed; it sets what a flash drum on the rich line gives off.
- 2026-12-25: tests of C5 and A1 on the merged tree: the picks against the batch tip `0d58310cd` pass, 4,042 in 593 classes, and the
  sweep of 1,296. Game tests and the campaign are the final lane's.
- 2026-12-25: `BoundGas` (`science/solute`), the split of an amine liquid into bound compounds and molecular gas, moved out of
  `V3AmineProperties` for the plant and the vessels to share. The model's numbers are the same to the bit: 96,000 random liquids (three
  amines, gases absent or zero, a strong acid's salt, little water) and the 14 columns of the probe.
- 2026-12-25: C5, A1 and `BoundGas` merged into the batch branch (`303df4972`); their code review started. Threads
  now: the sour water stripper's model (`column-service-property`), the `BoundGas` swap, the trip rule and L1
  (`amine-kernel`), N1's tests (`amine-law`). The format reservation on `main` waits for the owner.
- 2026-12-25: A1.5 again: an absorber's first solve repeats until neither acid gas in the treated gas moves by 5 %, at most five
  passes, with a notice where it still does. The 1,296 absorbers take 2 passes in 849, 3 in 372, 4 in 67 and 5 in 8; two of these
  (MEA at 0.25 on six trays at 70 bar) still alternate by 6 %.
- 2026-12-25: C2b, the sour water stripper's model on `SourWaterLaw` and its seed; the amine model and it share one base, and the
  amine model's numbers are the same to the bit. 10 kg/s of water with 0.30 mol/kg of ammonia and 0.20 of hydrogen sulfide at 95 °C
  on 10 ideal trays at 1.6 bar leaves 573, 155 and 47 mg/kg of ammonia and 68, 15 and 2.9 of hydrogen sulfide at 2.5, 3.0 and 3.5 MW.
  The sulfide is not under 1 mg/kg as estimated: what ammonia is left holds it as bisulfide. 0.01 mol/kg of chloride keeps 295 mg/kg of
  ammonia at 3 MW and 189 at 4.5 (170 is its equal), sodium frees it. The seed carries the ammonia that goes round: the drum at 85 °C
  holds 5.8 mol/kg, and without it 9 columns of a sample of 133 did not converge.
- C2b's sweep at the game's closure: 1,434 of 1,458 strippers solve, 7 Newton iterations at the median; 11 reboilers cannot boil the
  feed and are refused; 13 fail, 6 where 2 MW barely boils an 80 °C feed at 3 bar and 7 on 16 trays under a feed of 105 °C at 1.2 bar,
  which is a vapour there. The picks against `a1fa7349a` pass: 1,829 tests in 305 classes.
- Simplifications of C2b: the ions carry no heat (about 4 % of the duty); they do not lower water's vapour pressure (3.5 % at 1 mol/kg of ammonium bisulfide);
  the strong ions stand at the same strength above the feed, where there are none.
- 2026-12-25: code review of C5, A1 and `BoundGas` (`ABSORBER_COLUMN_REVIEW.md`): 2 defects, 7 risks, 8 cleanups, by
  reading. F1: the floor lift, the splits and the audit judge an absent vapour by the equilibrium row alone, so a tray
  with an efficiency below 1 can lose a gas the row passes on; F2: the efficiency passes seed and call the rate law
  outside admission. Both read in the code by the main thread; sent to `column-service-property`.
- 2026-12-25: N1: loaded solvent in a vessel exchanges its bound gas at an interval's start (`SoluteExchange.boundGas`,
  `BoundGasBalance`, `BoundGasPlan`). The balance is taken at the end temperature, because under a large gas cap one at the
  starting temperature swings. A liquid under half water by moles (MEA above about 77 wt%) is not labelled aqueous, so it
  exchanges nothing and gives no notice. Tests: N1's own picks against `303df4972` pass, 5,534 of 5,535 in 863 classes; the
  one red is `LanguageFilesTest`, which waits for the translation commit. Game tests, the solver regression and the campaign
  are the final lane's.
- 2026-12-25: the plant's amine service on the shared `BoundGas`; a gas that does not settle keeps the feed's share and the first notice names it.
  In amine service the trip weighs the condenser's departure on the reboiler's duty (Q5, B): a loop at 40 °C and 6 MW is at its lean loading
  after 285 s of play instead of 405.
- 2026-12-25: L1. Loaded amine is a corrosion mechanism of carbon steel (15 wt% monoethanolamine at a loading of 0.35 and 100 °C 0.11 mm/y, 30 wt%
  at 0.5 and 110 °C 0.98), read from each wall's own fluid; stainless steel 0.005. Hot solvent loses amine in a regenerator's
  bottom and its reboiler's kettles on the corrosion year's clock, kg for kg into the tag `degraded_amine`: a sump at 125 °C and a
  loading of 0.17 loses at a rate of 79 % of its amine a corrosion year. Everything dissolved in the solvent's water now leaves with the
  lean solvent; the gas had taken 0.24 % of it.
- 2026-12-25: the swap, the trip rule, the corrected bound hydrogen sulfide records and L1 on one tree (`7def93c46`): the picks against
  `0d58310cd` less the two language tests pass, 1,432 filters over four tasks; no numeric reference moved.
- 2026-12-25: N1, C6a, the trip rule and L1 merged into the batch branch (`b04d25e1c`, `a380b3563`); the merged tree is not
  compiled yet. Code review of N1 (`VESSEL_EXCHANGE_REVIEW.md`): 2 defects, 8 risks, 2 cleanups, by reading. F1: `bind`
  takes the amine once per gas with a clamp at zero, so a gas that displaces the other can make amine (read by the main
  thread); F2: the exchange stops outside the law's strength range, where the law extrapolates. Sent to `amine-law`.
  The owner answered "Not yet" on the format reservation: step a4 and C6b wait.
- 2026-12-25: the review of C5, A1 and `BoundGas` is closed: F1 to F17 fixed, the states in its table. Moved values: the least duty of a
  regenerator is read at the mesh's sump pressure, one tray drop lower (30 kg/s of MEA at 0.45 and 50 °C, 16 trays of 700 Pa:
  5.2391 to 5.2328 MW, its boiling point 97.58 to 97.52 °C; a feed at the sump 5.2389 to 5.2325 MW). `BoundGas` answers otherwise only where the
  amine is under 1e-14 mol/kg, so the DEA and MDEA regenerators move by up to 2e-13 of a flow; every crude column of the probe is the
  same to the bit. The sweeps repeat: 1,296 absorbers, 216 regenerators, 1,434 of 1,458 strippers.
  The picks against `aceb630bd` pass with them: 3,461 tests in 507 classes.
- 2026-12-25: C2b and the absorber review's fixes merged (`9ef0eaa60`); the batch tip compiled at `a380b3563` (main and test
  code), not since. Code review of C6a and L1 (`COLUMN_PLANT_REVIEW.md`): 3 defects, 7 risks, 5 cleanups, by reading; all
  latent until a column in a game is in amine service (C6b). F1: a saved amine table reloads as a hydrocarbon one; F2:
  with an unboiled table in force every refusal is cleared each cycle (read by the main thread); F3: a failed set point
  solve is asked again without end. Sent to `amine-kernel`; F6 (warm starts of a salted solvent) to
  `column-service-property` with F1a, foaming in the column model.
- 2026-12-25: N1's review worked off (`VESSEL_EXCHANGE_REVIEW.md`, State column): F1, F2, F4, F6, F9 to F12 fixed, F3, F5,
  F7 and F8 closed with a reason; S29 and S30 added (numbered S27 and S28 on the thread's branch); an island on an older saved list grows by itself.
  The merged tree compiles; the picks against `cd29008a4` less the two language tests pass on `14ee496ff` (6,889 tests in
  1,073 classes over four tasks). Regression, game tests and campaign are due and not run.
- 2026-12-25: F1a, foaming in the column model (`FoamingLaw`, `V3Foaming`, `V3FoamingProfile`), no plant code; and plant review F6, a salted
  solvent starts warm. The recycle gas on MDEA in 1.4 m: 66 % of clean flood reads 73 % on a clean solvent and 111 % on a dirty one (1000 mg/kg of
  oil, 200 of solids, 0.8 % of salts, 0.5 % degraded), whose trays drop 15.2 kPa instead of 7.0 and lose 1.5 % of the gas's mass in solvent instead of 0.02 %.
  Hexane that condenses on the cold trays (20 mol/s in the gas at 60 °C) counts 2.3 g/kg there. The sweep: 648 of 648 solve in 2 to 4 passes; no
  cause lowers the percent of flood; the carry-over is level once the top tray floods. Every column without the record is the same to the bit.
  The picks against `aedbf3f36` pass with the sweep: 3,203 tests in 466 classes. Those against `1bc541496`, which add the merged plant and law
  code, are nearly every test class and have not run.
- Choices of F1a: a crude cut is known by having no group counts, and mercaptans do not count as oil; the condensing gas is split without its water
  and amine at the pressure the rest has; the entrainment fit's lower half is held under its upper half's start (they miss each other by 6 to 23 % at 60 % of
  flood and flow parameters from 0.05); the rate law reads the clean tray's clear liquid, so foam raises no efficiency; the carried share is of the top tray's whole liquid.
- 2026-12-25: the owner's word: the batch as it stands goes into `main` once the plant review's fixes and F1a are merged
  here; merge preparation may start (main is at 0.44.13, a trial merge conflicts in `documentation/INDEX.md` only). The
  vessel review's fixes (`40e364cd2`) and F1a with plant review F6 (`3c14ef0be`) are merged; F1a's code review runs.
- 2026-12-25: W1 built on `claude/amine-kernel-probe-5b4aa4`, not merged: hydrogen sulfide ionises in free water (tag `bisulfide`), a column keeps its own split
  of it. The wide run (6,550 tests) fails in the three hydroprocessing units, whose retune waits for T1, and in the 13 tests on `AmineTestCatalog`.
- 2026-12-26: code review of F1a (`FOAMING_COLUMN_REVIEW.md`): 2 defects, 5 risks, 5 cleanups, by reading and hand
  calculation; conservation, the law's numbers and the column without a record are sound. F1: a later notice erases the
  foaming notice from the 16 lines; F2: the condensing oil is flashed at the authored pressures, not the marched ones.
  Sent to `column-service-property`.
- 2026-12-26: the review of C6a and L1 is closed but F6: F1 to F5 and F7 to F14 fixed, F15 closed, the states in its table. An
  amine column's table is not saved: a reload solves again. The amine holds acid mole for mole (S27) and the sulfide film
  comes and goes in line (S28), both open to the owner's veto. Moved values: carbon steel in water at 60 °C under 1 bar of carbon dioxide with
  1 wt% of MEA 2e-4 to 0.035 mm/y, with 0.5 wt% 1.39 to 0.20; MDEA with hydrogen sulfide alone at a loading of 0.51 0.14 to
  0.06; the heat a 40 °C feed takes to boil on the network's basis 6.344 to 6.329 MW (with the merged sump pressure). The picks since
  `7def93c46`, the merged branches' with them, pass: 6,336 tests (`test` 5,467, `holdGates` 148, `columnGates` 561, `equipmentGates` 160), without the two language tests.
- 2026-12-26: the review of F1a worked off (`6662791fe`, `5f43a1473`): all twelve findings fixed. One march per reading, a
  stop rule that asks the carried solvent too, an accepted solution that outlives a failed pass, notices that keep their
  place. Run: 3,222 tests in 465 classes, 0 failed (picks since `77354cb38`), with the foaming sweep, 648 of 648
  in 2 to 4 solves (432, 95, 121). Game tests due, not run.
- 2026-12-26: merge preparation, first part (`amine-law`): the Field Guide gains one read step (`hydrotreating/amine`) and two
  terms; the code guide's chapters and snapshots of the changed code, less the column chapters; `tools/amine-absorption/` stays.
  Only tests reach `V3AbsorberEfficiencies`, `V3FoamingProfile` and `TrayRateLaw` (`main-reach.pl`).
- 2026-12-26: code guide, `column-operation.md` and `column-run.md` brought to `d6e5eb530`: the amine service, the line counts.
- 2026-12-26: one rule for a full audit on every column (`6f9ecda0e`): a warning takes the place of the last plain line.
  **Moved text**, no number: the medium crude on the world's package in a 5 m column, line 16: old "smallest cooled-tray vapor
  leaving/entering ratio: tray 17 at 0.8587", new "Warning: tray pressure drop is too high: tray 34 is at 163% of flood (drop
  1.84 kPa: dry 1.62, liquid 0.22 kPa); the vapor load is too high for a 5.0 m column; widen the column, or cut feed, steam,
  reboiler duty or reflux". No stored file holds such a line. The column chapters of the code guide are at `6f9ecda0e`.
  Run: 1,726 tests in 277 classes, 0 failed (picks since `ab513ce29`). Game tests due, not run.
- 2026-12-26: the final lane on `024b84476`: 5,805 tests without a failure, the regression exact, the campaign's 68 watch
  seeds with no new hold, 203 of 204 game tests. The red one (`PipeLayingGameTests`, a column nozzle's largest pipe) comes
  from main's 0.44.13 and is fixed on main in 0.44.14 (`2e8b4e4bc`). Main moved to 0.44.14 during the lane: `amine-kernel`
  merges it into the batch (14 conflicts) and runs the picks and that game test's batch on the merged tree.
- 2026-12-26: main 0.44.14 merged in (`fd737df26`, 14 conflicts, both sides kept). A cracking law acts in the catalyst bed as main has it, the
  amine's loss at a column's bottom alone. The three hydroprocessing cases are main's, recorded on the 62 compounds: every mass flow and temperature is
  main's to the bit. The package stays at `refinery-tier1-r7`: main changed no record it names. Moved bound:
  a loaded four-zone reactor keeps 34,920 bytes (main 33,120; nine compounds in 25 arrays add 1,800), so `ReactorMemoryTest` holds it to 35 kB, not 34.
  Run: 5,555 tests (picks since `024b84476`), that one red until its bound moved, then green; 13 game tests of the pipe laying, reactor and purifier batches, all
  green, `aColumnNozzleTakesNoLargerPipeThanItsPlaceClears` among them. The campaign, the exact regression and the other game tests are due, not run.
- 2026-12-26: the batch branch holds main 0.44.14 (`e0b1cdadd`); `ReactorMemoryTest`'s bound moved from 34 to 35 kB for the
  nine compounds. What is left before the merge into `main`: the owner's version.
- 2026-12-26: the owner chose 0.45.0. The first part merges into `main` under that version; the batch goes on with the
  packages that wait for the format numbers (the plan's section 4).
- 2026-12-26: the first part is in `main` as 0.45.0 (`e09b1f9d6`). The owner: the job is half done until a player can build
  the unit, and no part is proposed for a merge again; "reserve them and continue". State format 59, shape fields 22 and
  wire `icheme-51` are reserved on `main` (`bf76304cd`). The second part's order of work is in the plan's section 4.
- 2026-12-26: A2 surveyed and planned (`ABSORBER_EQUIPMENT_PLAN.md`, no code). The column kind stands without its exchangers; its shell has
  the four nozzles. A system factor in `Rooms.trays` would count foam twice. On the loop gas of the three hydroprocessing units an absorber
  of 15 trays leaves 1 to 4 ppm; two of the units stand above the amine model's own 75 bar limit.
- 2026-12-26: `V3AbsorberRun`, the entry for a running absorber: one solve a call on the last profile's efficiencies, condensing oil and
  carry-over, a first solve without one. After a quarter less solvent and a dirty one three calls stand within 0.1 % of a first solve.
- 2026-12-26: the amine column model goes to 200 bar (75 before): the loops of the residue and the cracking unit stand at 145 and 131. On
  their gases 324 of 324 absorbers solve at each of 47, 75, 100, 131, 145, 160 and 199 bar; a top at 200 bar has its sump over the limit.
- 2026-12-26: the 13 sour water strippers no start found solve (`V3AqueousRoute.fromAnotherDuty`). All are real columns: six boil gas alone in
  a sump 6 K under water's boiling point, seven take a feed that is all steam. The last start is the column on another duty. The sweep:
  1,447 of 1,458 solve, 11 are refused because the reboiler cannot boil the feed.
- 2026-12-26: the plan's seven questions are decided (its section 11); the purifier stays downstream of the absorber.
- 2026-12-26: the chemistry's flash on a loop gas. A gas far under its dew point was refused at 131 to 200 bar: the trial liquid held gas at thirty
  times the feed's fugacity. It is now asked per mole of water and amine. Two wrong answers came to light and went: water with 15 % gas from 47 bar up
  was one "vapour" (with its neighbours 530 to 680 of 9,720 mixtures a pressure; the cubic's own liquid water passed for a gas), and hydrogen with 2 % water one "liquid". After:
  no failure on the 9,720 at each of eight pressures from 1.2 to 200 bar, one at 300; one of 155,520 loop gases across their dew point, on the dew
  point itself, is still refused by type. Up to 10 bar no answer moved.
- 2026-12-26: run on the absorber's entry, the 200 bar, the strippers and the flash: the picks since `2944f8e62` (1,805 tests), then those since `5094b5f3f`
  (655), none failed; the sweeps by name: 1,296 absorbers, 216 regenerators, 1,447 of 1,458 strippers. Due, not run: the game tests and the campaign.
- 2026-12-26: the absorber's equipment plan (`ABSORBER_EQUIPMENT_PLAN.md`, on the column thread's branch) accepted with its
  seven questions answered; S31 (the amine model to 200 bar without a pressure term) is new and open to the owner's veto.
- 2026-12-26: the pressure swing batch reported a load defect that 0.45.0's nine compounds expose (a saved batch still with
  tagged accounts; the plan's section 7, first item). Its guard test is left out of the lane and did not run before the merge.
- 2026-12-26: that defect is fixed in `main` as 0.45.1 (`c13fb8a00`, the owner: "Yes, 0.45.1"); the batch branch holds it.
- 2026-12-26: C6a step a4 and C6b merged (`amine-kernel`; 1,653 picked tests pass on its tip), and the column thread's second part
  (the absorber's equipment plan, `V3AbsorberRun`, 200 bar, the flash fix; 769 picked tests pass). Both under review; the state is
  in the plan's section 4.
- 2026-12-26: the column thread's second part reviewed (`ABSORBER_RUN_REVIEW.md`: 2 defects, 8 risks, 7 notes; F1 and the flash's
  fall-back line read in the code by the main thread). S31's figures corrected (the shown pressure reads low by 17 %, not 21 %, at
  145 bar); S32 new.
- 2026-12-26: the player's side reviewed by the column thread (`COLUMN_PLAYER_SIDE_REVIEW.md`: 4 defects, 2 risks, 5 notes) and the test
  world's treating plan written by `amine-kernel` (`TEST_WORLD_TREATING_PLAN.md`); both decided on, the plan's section 4. S33 new.
- 2026-12-26: the owner: "use only 1 active build thread". The packages run one after another from here; the order is in the plan's
  section 4.
- 2026-12-26: the review of the running absorber worked off and merged (`e1754b11e`). Decided: an absorber has no gas set, the player
  sets the solvent's flow in kg/s (`ABSORBER_EQUIPMENT_PLAN.md` section 12).
- 2026-12-26: the hydrocracking unit retuned for W1 holds while it comes up (`amine-kernel`, its branch only). A bottom nozzle's draw of
  two liquids depends on the step; the law to replace it is decided (S34) and built after the absorber. The plan's section 4.
- 2026-12-26: the fixes of the review of the player's side (F1 to F11) merged (`16196ecd9`): a sheet runs again after its amine
  changed, an amine column under vacuum takes a vacuum pump, the feed's target reads the solvent's mass, a template keeps the service,
  and a saved point its service cannot run on says why.
- 2026-12-26: the absorber as equipment in build (`column-service-property`); the owner: it keeps the tray column's model. The plan of
  the bottom nozzle's draw (`BOTTOM_NOZZLE_DRAW_PLAN.md`, on `claude/amine-column-plant`) reviewed: S34 is the draw by layer, the
  owner's D3 B of 2026-11-17.
- 2026-12-26: the owner keeps the full scope (the draw law, W1's retune and the stripper's plant side stay in the batch). The draw
  plan is accepted as revised (`738ea50b0`).
- 2026-12-26: the absorber as equipment merged into the batch branch: a player sets a tray column without a condenser, feeds lean solvent
  at the top and gas under the bottom tray, sets the solvent's flow and starts it. Under review; no client look yet.
- 2026-12-26: the absorber as equipment reviewed (`ABSORBER_EQUIPMENT_REVIEW.md`): 5 defects, 3 risks, 12 notes. Books, wire and engine
  schedule right; a hidden cap at twice the design's gas (F1), oil that comes with the gas leaves at the wrong end (F2). Fixes: the column thread.
- 2026-12-26: the draw by layer (S34) and W1 with the hydrocracking unit's retune proved on `claude/amine-column-plant`; the unit comes
  up with no hold; no new hold among the 68 watch seeds. Not in the batch branch yet.
- 2026-12-26: the absorber's review fixes merged, tested (4,622 tests, ten world test batches). Open from the testing: an absorber's
  first solve fails on a solvent no warmer than its gas (fix in work); `ABSORBER_EQUIPMENT_REVIEW.md` T1 to T3.
- 2026-12-26: W1 with the hydrocracking unit's retune, the draw by layer (S34) and the regeneration unit U-600 (T1.1 to T1.4) merged into
  the batch branch. U-600 comes up by itself; its lean pumps run on a set flow with spillbacks. The sour water service is written, not run.
- 2026-12-26: the sour water service of the tray column (`SOUR_WATER_SERVICE_PLAN.md`, W-a to W-h) and the fix of an absorber's first
  solve on a cold solvent merged, tested by the column thread. The service is in review; its screens are not rendered.
- 2026-12-26: the sour water service reviewed (`SOUR_WATER_SERVICE_REVIEW.md`): 4 defects, 4 risks, 12 notes; books, formats and the engine
  schedule found right. Rulings in the plan; the chloride on the trays is simplification S36. Fixes not written yet.
- 2026-12-26: the three absorbers in the test world (T1.5 to T1.7): sheets, cases and unit tests pass, U-300 comes up; U-400 and U-500
  miss the 6,000 ticks. Causes: the off gas's 24-cycle account (S37, in build) and a gas stop at a new table (in diagnosis).
- 2026-12-26: the owner's rule: one reaction model for any mixture, for the whole network and the columns, its computed set from each
  system's compounds. The service a player sets goes. Survey filed (`NETWORK_SOLUTE_SURVEY.md`); the merged law prototyped in
  `tools/amine-absorption/aqueous-law.mjs`; the plan written (`UNIFIED_AQUEOUS_MODEL_PLAN.md`).
- 2026-12-26: the column thread's branch merged (guide chapter, the sour water review's fixes, S37, the outlet rule; its stored
  results 265 classes, 1,955 tests, 0 failed). Gradle handed to the plant thread with the stripper's rulings (S1 A, S2 B, S3 A,
  S4 A; S5: the 6,000 ticks from the settings in every world, U-700 comes up on its feed drum's charge).
- 2026-12-26: that review worked off (its State column and section 5): a running absorber stands only on efficiencies within 0.005 of those its
  profile implies; the flash decides a phase by a settled fugacity test or refuses; the start from another duty has its own path. The picks since
  `98b43f205` pass (1,901 tests, 277 classes), and by name the sweeps of 1,296 absorbers, 648 foaming ones, 216 regenerators and 1,447 of 1,458 strippers.
- 2026-12-26: C6a step a4 (`a053b1305`) and C6b (`db9e3ed8a` to `98b12d5e8`): a running amine column's table is saved (state 59), and a player sets
  a column's service, sizes it on a sheet, builds it and starts it (shape fields 22, `icheme-51`). As built: `COLUMN_PLANT_SERVICE_PLAN.md`
  section 10.
- 2026-12-26: T1 planned (`TEST_WORLD_TREATING_PLAN.md`, no code). Measured for it: a regenerator on 26.6 kg/s of 45 wt% MDEA, and the water the three
  absorbers take and give. The classes that read saved images ran with their left-out tests on `ef3a07299`: 17 classes, 361 tests, no failure.
- 2026-12-26: W1 merged (`b537c8baa`) and the hydrocracking unit retuned for it (`83febe3bd`): R-502's hydrogen enters at 678 K fresh and 703 K
  aged (733 and 753 before); the three cases are recorded again. In the built world the fresh unit is still held while it comes up; the
  aged one and U-400 pass. The hold and the moved references: `SOUR_WATER_IONISATION_REVIEW.md`, last section. The picks are due, not run.
- 2026-12-26: code review of C6a step a4 and C6b (`COLUMN_PLAYER_SIDE_REVIEW.md`), by reading: 4 defects, 2 risks, 5 notes. A sheet cannot run after
  its amine changed (F1), loses the ejector's steam under vacuum (F2); the feed's target in kg/s reads 4.8 % low (F3); a template drops the service (F4).
- 2026-12-26: the absorber's gas set weighed (`ABSORBER_EQUIPMENT_PLAN.md` section 12): proposed no gas set, the solvent's flow a set of its own;
  open for the main thread's decision before A2.4.
- 2026-12-26: that review's findings fixed (`e3ea05adf`, its State column): in amine service a vacuum column takes a vacuum pump, not a steam ejector
  (S33); a template keeps the service; a saved point its service cannot run on says why (`ColumnPoint`). The picks since `8f1030805` pass (5,106 tests, 741 classes).
- 2026-12-26: the absorber as equipment, A2.1 to A2.7 and F1b (`69309ed3f` to `72d4a5b96`): a column without a condenser and a reboiler is designed on a sheet, built, started and run with its
  gas and its solvent; no new format number. As built: `ABSORBER_EQUIPMENT_PLAN.md` section 13. The solvent ratio's band as ruled (S35): a gas that swings by 20 % asks 0 to 8 solves in 240 cycles
  instead of 40.
- 2026-12-26: S34 planned (`BOTTOM_NOZZLE_DRAW_PLAN.md`, by reading, nothing built). The same day form A gave way to form W, the draw by
  layer: it carries out the settled half of the owner's D3 B of 2026-11-17 (`2026-11-17-dynamic-settling`). Built after the absorber.
- 2026-12-26: S34's code written with its tests and the guide's lines (`amine-kernel`, its branch), in two steps: `PortEnd` with the law as
  it was (`59a1f6ea5`), then the draw by layer (`ae675424a`).
- 2026-12-26: S34 proved (`BOTTOM_NOZZLE_DRAW_PLAN.md` section 11): step 1 with W1's due picks (6,999 tests), the tip's picks, the held job, the
  campaign (the same five holds, none new). U-500 no longer holds. Its rig's D-501 holds 10 %, not 5, so no wash water goes on with the oil; the fresh
  and aged U-500 and U-400 pass in the built world. W1 and its retune are closed.
- 2026-12-26: U-600, the regeneration unit of the reaction test world, written without a build (T1.1 to T1.4 of `TEST_WORLD_TREATING_PLAN.md`, section 3.1:
  sheet, rig, controls, world entry, tests).
- 2026-12-26: the three loop absorbers T-302, T-401 and T-502 on their sheets and in their rigs, and the solvent's lines between the units, written without a build (T1.5 to T1.7 of
  `TEST_WORLD_TREATING_PLAN.md`, section 6.1). The stored cases of U-300 to U-500 hold no absorber until their unit tests make them again.
- 2026-12-26: U-600 built and proved: it comes up by itself in 1,986 ticks and gives lean solvent at a loading of 0.0033; sizes from Size all, `u600.case` stored. The world's
  four units come up side by side. The lean pumps run at a set flow with a spillback that holds their discharge.
- 2026-12-26: a sheet with a solved absorber can be stored: its display holds the asked input (`bdde14f90`). The three absorbers built and proved in part (`TEST_WORLD_TREATING_PLAN.md`,
  section 6.1): sheets, cases, game tests and joints pass, U-300 comes up in 4,829 ticks; U-400 and U-500 miss the 6,000. Open: the off gas's lag in the engine. The joined world has not run.
- 2026-12-26: the review's findings on that absorber (`ABSORBER_EQUIPMENT_REVIEW.md`, its State column) fixed and tested on `adc22ba60`. State 59 gains two foaming
  numbers and keeps its number; the facts image is `schema-37-absorber`. Three older faults found on the way stand open there (T1 to T3): an absorber's first solve
  fails on a solvent no warmer than its gas.
- 2026-12-26: that first solve starts from a warmer solvent (`d023b0dca`), and T3 has its case (`4b9f13780`); both written, not compiled, not run.
- 2026-12-26: the sour water stripper as a player's column planned (`SOUR_WATER_SERVICE_PLAN.md`): a third service of the column; its ions become moles in the inlet's
  account and ions again in the bottoms; no new format number.
- 2026-12-26: its steps W-a to W-f and their tests written (`b11eb6784` to `3e440bca1`), not compiled, not run.
- 2026-12-26: Q1 to Q4 decided as picked. W-g (live steam into the sump), the mass per station in the tests and the salt's notice from Lewis 1969 written, not compiled, not run. The guessed 50 °C is 38.8 °C.
- 2026-12-26: the sour water service and T1 run. On its own branch: every class selected since `767c314e8` passes, 5,753 tests in 849 classes, after four classes failed in the first run and were put right (test lists that gave an absorber the new service, a class missing from the equipment gates' list in `build.gradle`, a `Math.log10`), and the ten column batches of the world tests pass; 16 regenerators' tables and 96 cycles are the same bits as before.
  T1: the diesel treater's first solve settles at every solvent temperature from 25 to 45 °C at 1.0, 1.35 and 2.7 kg/s, in one call each. The stripper's numbers are in its plan, section 8.
- 2026-12-26: the batch branch (W1, the draw by layer, the regeneration unit) merged into the sour water service: a feed whose sulfide comes as bisulfide is stripped as its molecules are. The package's classes run once on the merge.
- 2026-12-26: G1, the Field Guide's chapter "Gas treating": seven read steps, 16 terms, seven advancements; five refusals and warnings of the sheet now say what to do. No Gradle run: the guide's test methods were called directly on the source tree and pass, and the chapter was rendered. Translations wait for the batch's translation commit.
- 2026-12-26: the fixes of `SOUR_WATER_SERVICE_REVIEW.md` written, each its own commit (`SOUR_WATER_SERVICE_PLAN.md`, section 9). No Gradle run: compiled with `javac`, and the touched column classes run on that build pass; an amine column's bits stay. The Gradle run follows the plant thread's.
- 2026-12-26: the salt of a cold off gas is ammonium bisulfide everywhere; the refusals and warnings the batch wrote in Java end with what the player can do; a running absorber or regenerator shows the loading of its bottoms on Basic info, and the guide's term "loading" names it. No Gradle run: compiled with `javac`, the touched classes run on that build.
- 2026-12-26: the review's fixes and G1 run with Gradle; the equipment gates' list lacked the stripper's test inputs. S37 built: an absorber's treated gas is buffered for 4 cycles of its make, not 24.
  `HeavyOilInAGasLineTest` had a valve next to a void, which join nothing; with a pipe between it shows the stop from 10 mg/kg of `crude_pc11` or `crude_pc12`.
  Every class selected since `a1b9ea314` passes but `LanguageFilesTest` (it waits for the translations), and so do the ten column batches of the world tests; amine tables, and a running hydrocarbon column, regenerator and stripper, stay to the bit.
- 2026-12-26: an outlet of any column runs on while its line learns a compound: it gives what the line's list carries, and the rest waits (from the plant thread's `4e5775eaf`).
- 2026-12-26: why the treated gas stopped at a new table: its outlet waited for its line's compound list. First fixed for absorbers alone (`4e5775eaf`), then for every column, as the line above says.
- 2026-12-26: T1.8, the sour water stripper, planned as U-700 with its numbers from the game's own sheet: five waters, 6.4 kg/s, 2.4 MW, 37 mg/kg of ammonia left. Five decisions open (`TEST_WORLD_TREATING_PLAN.md` section 7.1).
- 2026-12-26: on their picks, U-700's sheet, sizes, stored case, unit test, plant and game test written (T1.8b, T1.8c), compiled with javac, not run.
- 2026-12-26: what the four units' waters and the stripper's hold that the one water chemistry must carry at once, read from the stored cases (`TEST_WORLD_TREATING_PLAN.md` section 7.3).
- 2026-12-26: the batch branch merged; U-600 and U-700 pass alone, U-300, U-400, U-500 and the joined world fail on five findings (the plan, section 6.1, "On the merged engine"). U-700's drum is filled to 35 % from storage at the start, so its last mark alone is at 1,901 ticks.
- 2026-12-26: two findings traced and answered in code: a control loop steps at once on a reading that goes away from its set, and its wait ends at its last look (`SearchLaw`); the make-up of U-300, U-400 and U-500 is set at the pressure their absorbers take the gas at (the plan, section 6.1, items 2 and 3).
- 2026-12-26: with the column thread's fixes merged, U-300's review and the joined world pass; U-400 is up at 5,601; U-500's off gas is still late, its absorber keeps a table of a gas surge, and U-400's oil stops for 1,000 ticks in the joined world (the plan, "After the fixes").
- 2026-12-27: T-501's refused solves written out for a direct call; U-400's sheet at 138.1 bar and its make-up's size computed, D-504's level read from the stored runs (the plan, section 6.1).
- 2026-12-27: U-400's sheet stands at the plant's 138.1 bar, U-700's follows it; the hydrogen trips wait two cycles; the joined world passes with U-400 up at 6,201 and U-500 at 6,101. Open: D-401 passes 340 °C by 1.7 K in U-400's hydrogen outage.
- 2026-12-26: `COLUMN_SERVICE_READERS.md`: every reader of a column's service, the texts that name one, and the amine law beside the sour water law.
- 2026-12-26: stage A1 of `UNIFIED_AQUEOUS_MODEL_PLAN.md`: `science/aqueous`, one law for any set of bases and acids, from records and a plan per list of compounds; nothing calls it yet.
- 2026-12-26: the review of stage A1 fixed: homes, capacities, revisions, the passes over a strong acid's film, and each constant's own range.
- 2026-12-26: an absorber's cold seed reads its K against the gas that enters, which solves the refused gases of T-302's outage; the start from a warmer solvent, a cure of the same fault, is removed. A refusal's notice leaves with its state, and gas waiting behind a full outlet is no flood (`COLUMN_FAULTS_REVIEW.md`).
- 2026-12-26: S45: an absorber's gas inlet aims at one cycle of gas, not six, so a line behind it that takes less is felt before it; a full treated gas outlet is a limit only while it holds gas back. An outlet that was shut gives again once its line is open, in every column: a make of round-off held its rate at nothing. All of it and stage A1 run with Gradle.
- 2026-12-26: stage A2 opened: its design note; ammonia takes the aqueous law's Henry constant into its pair with water (dilute, 1.02 and 1.00 of Edwards at 40 and 110 °C, for 0.72; at 5 mol/kg 1.43 and 1.18; kept, S46).
- 2026-12-26: stage A2 written, no Gradle run yet: one water chemistry in every vessel, sheet drum and column receiver (`AqueousExchange`, `AqueousPlan`), its records in the catalog under `materials/aqueous/`, the tag `bicarbonate`. The old network laws and the four ionisation records are gone; the columns' own laws stay until A3. What moved: `UNIFIED_AQUEOUS_A2_DESIGN.md`, section 11.
- 2026-12-27: stage A2 reviewed by reading (`UNIFIED_AQUEOUS_A2_REVIEW.md`): 13 findings ruled, 11 to fix before its Gradle run; the three that weigh most are an ion transfer a replay can lose, a sheet's drum that takes one answer where a vessel repeats, and a `pending` that stays due where nothing moves.
- 2026-12-27: the A2 review's eleven findings fixed, direct calls only (`UNIFIED_AQUEOUS_A2_DESIGN.md`, section 12): a transfer names its closure (`AQUEOUS`), a sheet's drum leaves at rest, nothing is due after a closure that books nothing, `replay-3`.
- 2026-12-27: an absorber asks a solve of a state that has stood, so a surge of gas leaves no table (S47, T-502); a steam column whose feed is liquid without its steam starts from a hotter feed (T-501); the dilute vapour's viscosity stands beside the kernel. Direct calls only ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), sections 4 to 6).
- 2026-12-27: those fixes run on the three units (plan 6.1): T-502's surge is gone, the joined world passes; alone, T-501 still refuses and P-502 may stand on a gas-filled suction. The shared hydrogen unit designed ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-27: main 0.46.0 (pressure swing adsorption) merged into the batch; the state's format is 61, its image and held captures made again.
- 2026-12-27: package T in work: U-800 makes the reaction test world's hydrogen, the three loops lose their purifiers and purge 1 %, the placeholder purifier leaves the simulator. U-300 passes alone. Two engine faults stand in the way of U-800 and U-400, each with a rule proposed (plan 6.1, "On the shared hydrogen").
- 2026-12-27: a column whose draw trays are dry runs without its draws, and what the trays hold says which shares of them are tried; a hotter start's failed draws are not computed twice (T-501, `COLUMN_FAULTS_REVIEW.md` section 5). P-502's still suction line: diagnosis and options (`SUCTION_LINE_REVIEW.md`). Direct calls only.
- 2026-12-27: a still line under a vessel's liquid outlet trades its gas for that liquid (S48, P-502; `StillLines`), and a network line knows its highest point. Direct calls only ([SUCTION_LINE_REVIEW.md](SUCTION_LINE_REVIEW.md), section 4).
- 2026-12-27: two network rules in the code, each with its test: a header's shut spillback opens where more comes than its users take, and a trace of oil no longer refuses a junction its gas ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md)).
- 2026-12-28: a phase that leaves a fitting is struck, and given back where it stands; a heat side reads a liquid of another make at its temperature; U-400's coked test values follow its aged sheet (section 9 there). The lower limit on failed passes was not built: 12 test classes need more. The joined world (joined-9) stands still from tick 4,300; the feed line's failure is traced to a water phase its first fitting is not laid out with.
- 2026-12-28: the still line laid out with what its donors send was tried in the replay and not built (one save better, one three times dearer); the hold at 4,300 is traced to R-502's hydrogen inlet opening with K-502 at rest (section 9 there). The world's own counters and control sets of a cut-off job are kept nowhere.
- 2026-12-28: a job cut off at its limit logs its counters and sets. With them the replay fails as the world does (joined-10): the true jobs fail at K-801's suction, where the spillback holds a set it cannot reach, not on the feed line. A form for it is measured in the replay and not built; a cut-off job's hand-over is described (section 9 there).
- 2026-12-28: a pressure valve that a failed pass runs backwards shuts for the next one. On it the joined world passes with no hold and no job cut off (joined-11), still on the 160 bar header, which the owner has replaced since by a low-pressure header with a make-up compressor in each unit.
- 2026-12-28: the hydrogen supply rebuilt (owner): U-800's header stands at its adsorbers' 22 bar with no compression, and each unit lifts its own make-up in two or three frames ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)). U-800 passes alone and the five units build; the three units have not run on it: how their loops get their first hydrogen is with the owner.
- 2026-12-28: a trial of U-400 alone on its train: 7,300 ticks to fill the empty loop, no hold, no oil before the hydrogen; the relief vents 289 kg as the oil comes ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-28: a trial of the joined world on three trains: no hold, no job cut off, the header at 21.5 to 22 bar; U-400 and U-500 come up, U-300 does not: a fitting filled with wash water swallows its hydrogen, an engine fault, recorded; and the loops' purge valves face backwards in every joined world so far, a rig fault, recorded ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-27: a control valve that feeds a gas space holds that space's pressure (S49; `HoldLaws.fill`, `GasPocket`); PRESSURE: OUTLET ACTION is gone. Direct calls only ([MAKEUP_PRESSURE_REVIEW.md](MAKEUP_PRESSURE_REVIEW.md)). The rigs' make-up programs are the plant thread's to convert.
- 2026-12-27: stage A3 designed, no code (`UNIFIED_AQUEOUS_A3_DESIGN.md`): measured on a scratch overlay, a column of one amine does not move, a sour water stripper leaves 135 mg/kg of ammonia for 155, and a salt on every tray (S41) would keep ammonia out of an acid gas. Six questions are open.
- 2026-12-27: stage A3, steps 1 to 3 (`7390debdd`, `995ad894a` and the commit of this line): one property model, one set of tray rates and one class (`WaterTrays`) for every column whose trays hold water. A column runs on the heavier liquid of what comes to it, whatever it was designed for; an amine column takes live steam; the two service classes are gone. Direct calls only; oil columns to the bit. The sheets of U-600 and U-700 wait for their new stored numbers.
- 2026-12-27: the same law on a compressor's suction line, without a vessel (S49, second part; `GasPocket.drawn`). Direct calls only.
- 2026-12-27: U-800 passes alone; the three units run alone on the shared unit's sheets (plan 6.1): U-300 and U-400 are up in time, U-500 not, for T-502's full gas outlet gives too little. Both forms of S49 were tried on the rigs and taken back: the absorber hides the loop's surplus from them.
- 2026-12-27: the pressure law on a compressor's suction failed its proof on U-300 (0.461 kg/s of make-up against 0.053 used, the rest through the separator's relief): an absorber shows a shortage only behind it and a surplus only ahead of it. The three units keep their make-up programs. Owner: the absorber's gas side is changed after the test world passes ([ABSORBER_GAS_SIDE_PLAN.md](ABSORBER_GAS_SIDE_PLAN.md), from a read-only design study).
- 2026-12-27: a full outlet gives by the make its buffer is of, not by a last make it closed down itself (T-502 behind K-501; `COLUMN_FAULTS_REVIEW.md`, section 7). Direct calls only; U-500 alone is the proof.
- 2026-12-27: stage A3, steps 4 and 5 (`452eed4df`, `f69c8fbe3` and the commit of this line): a column has no service. The player says where the condensate goes (parted by a reflux ratio, or all returned); what the trays hold follows from the feed and is a reading. Clean water goes through a stripper until its gas comes (S52). Formats keep their numbers. Direct calls and software renders only.
- 2026-12-27: stage A3, step 6 (the commit of this line): the old laws are gone, their states pinned in `AqueousLawTest`; an off gas's salt and the gas diffusion volumes are records; `LayeringTest` keeps the water's compounds out of the solvers' code; reviewed in `UNIFIED_AQUEOUS_A3_REVIEW.md`. Direct calls only.
- 2026-12-28: stage A4 (the commit of this line): `WaterReader`, the one law for every reader of a water's pH; ionised gases count in the corrosion law; the amines' attack is a record. Direct calls only.
- 2026-12-28: the ten findings of the reading of A3 (the commit of this line): one floor and one measure for amine and strong ions, the ejector's steam leaves with a water column's distillate, a sheet passes clean water, a start takes the heavier liquid. Direct calls only.
- 2026-12-28: every water tray on the rate law, strippers and regenerators too; the wall meets the receiver's and the top tray's water; carbon dioxide's ions as S53 (the commit of this line, `RATED_TRAYS_REVIEW.md`). Direct calls only.
- 2026-12-28: the ten findings of the second reading (the commit of this line, `UNIFIED_AQUEOUS_A4_CURES_REVIEW.md`): one pH a node, made with its state; a column's pumparounds on the rate law's trays; the hardness is a record. Direct calls only.
- 2026-12-28: the plant thread's branch at 7bcb1d1b5 merged (the commit of this line): package T's test world and its engine cures; a compile keeps the readings, and a kept line brings the gases its ions come back to. The stored cases take the key `condensate`; their results are made again in A5. Direct calls only.
- 2026-12-28: stage A3 (every column on the one water chemistry, on its branch, direct calls only) read by a second reader: 10 findings ruled ([UNIFIED_AQUEOUS_A3_FINDINGS_REVIEW.md](UNIFIED_AQUEOUS_A3_FINDINGS_REVIEW.md)); three share one cause, an amine asked as more than nothing and not as a solvent's worth.
- 2026-12-28: stage A4, the cures of A3 and the rated trays for any water (on their branch, direct calls only) read by a second reader: 10 findings ruled ([UNIFIED_AQUEOUS_A4_FINDINGS_REVIEW.md](UNIFIED_AQUEOUS_A4_FINDINGS_REVIEW.md)); the reader of a water's pH solved on every draw, view and wall.
- 2026-12-28: both faults cured. A branch says which way its stream goes, and the layout check fails a valve that faces backwards ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)). A gas too slow to carry a fitting's liquid along runs over it and is no longer swallowed ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 10, with two simplifications for the owner).
- 2026-12-28: the joined world a second time, with both faults cured: U-300 fills (11,058 ticks) and has all its marks at 16,000 but the off gas; the three purges flow and U-800 takes them; one short hold early on; U-300 and U-400 still take 60 and 245 kg more than their loops hold as they fill ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-28: three traces of that trial, nothing built. The hold is the new rule's (a standing fitting that gets nothing more); the loops' missing hydrogen is mixed by mass into the fittings behind the wash water; U-800's purity is its beds' starting heat ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), sections 11 and 12; [TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-28: sections 11 and 12 built: a standing fitting that gets nothing more shows the gas that last passed; whether arriving gas has room in a fitting is asked by volume, so hydrogen that comes with wash water is no longer kept ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md)).
- 2026-12-28: the joined world a third time, on both: it comes up whole, every mark by 11,931 ticks and three clean reports at 19,744, without a hold; U-300's loop fills in 5,844 ticks (11,058 before). U-400's wash tee still takes in some 100 kg of hydrogen in the first 1,000 ticks, not traced; U-500's relief vents 221 kg ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)). U-800's purity is read against 0.9975.
- 2026-12-28: the three units' own reviews on their trains, with their outages: U-300 and U-500 pass, U-400 stops in its make-up outage with D-401 at 340.7 on 340 °C. Three traces: U-400's wash tee, U-500's relief (its make-up's floor while R-502 is cool) and T-502's LIMITED. New, open: a line's first fill can be given tonnes of false sulfur; U-500 alone stands held twice as its second loop starts ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md), [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), sections 12 and 13).
- 2026-12-28: the false sulfur fixed (ac138a768: a line's first fill takes the contents of what fills it), and the reviews judge an absorber by their own list (f012ff1d5). Traced, not built: U-400's make-up outage (the lost cold gas and an earlier outage, not the quench's program, take D-401 over its limit) and its wash tee (its allowance grows a tenth a step; one form for its three causes) ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), sections 12 and 13, [TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-28: read, nothing built: D-401's 340 °C is the review's own line for the start of thermal cracking, not a wall's limit (the drum is stainless already); U-500's cut-off jobs end where D-503 first gives its surplus to K-501's suction, between K-501 shut and its whole flow; the wash tee's form is an open item ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-28: D-401's 340 °C is a finding at rest and ends no run in an outage (02f5f2eb2); on it U-400 passes its review with every outage, so all three units do on their trains. New, open: ten of its jobs are cut off as the feed returns. The state of package T and what waits for the owner stand at the end of [TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md).
- 2026-12-28: U-400's cut-off jobs at its feed's return traced, nothing built: the oily effluent is marched through E-401 on the heat curve of the gas that stood there, and leaves it hundreds of kelvin over its wall while the flow beside the open bypass turns back ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 14).
- 2026-12-28: a heat side's curve is of the stream that comes in (ba6545abd; section 14 there); section 9's rule for a liquid of another make is gone with it. U-400 passes its review with no job cut off and nothing held, its feed back after 6,000 ticks for 7,800.
- 2026-12-28: each loop drum of the three units is built holding its own hydrogen at rest, 57 to 581 kg ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)). Traced, not cured: U-500 loads its catalyst after gas moves; P-602's suction climbs over its drum ([SUCTION_LINE_REVIEW.md](SUCTION_LINE_REVIEW.md), section 6).
- 2026-12-28: the reactors are filled as the plant is built, a pump's suction stays at or under its drum's outlet, D-401 and D-402 share one charge (4e09a0dbd). U-400, U-600 and U-700 pass alone; U-300 is late and U-500 is held ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md), [NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), sections 15 and 16).
- 2026-12-28: U-500's hold cured in the pressure balance, every loop drum built at 97 % of its set, valves set in the build, an idle loop rests (8a902b14c, b2aa1d2d7, ea2e5ed78). All six units pass alone; the joined world is held by jobs cut off as D-504 fills ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), sections 15 to 17; [TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-28: the owner asked what else in the hydroprocessing units is unrealistic. An audit from the sheets, the control scheme and the constants found eight points; three were already in the next package. Owner: "Add them": the reactor and flow-scheme corrections join it ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md)). Nothing built.
- 2026-12-28: the final joined run stalled: one valve of U-500's low-pressure train asked for more than its line brought, the solver's last rung opened all 16 regulating flow valves of a network of 136 nodes over four units, and the held network's zero readings stopped the oil of all three units. Owner: "the effect is propagating too far"; to the three measures, "Add both": held readings and the study of a split at one-way devices join the next package ([HOLD_CONTAINMENT_PLAN.md](HOLD_CONTAINMENT_PLAN.md)). The valve rule itself is built in the test world's package by the plant thread.
- 2026-12-28: a flow valve short of its set opens alone, no longer with every other of its network (0c18c0827). The joined world, the build review and all six units alone pass ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 17). Open: three jobs still cut off, each passed by itself.
- 2026-12-28: stages A2 to A4 with S54 and S55 merged with the plant and proved under Gradle for the first time: two defects, both on sheets, cured; the cases u300 to u800 and the units' numbers made again (A5); the units' columns of stainless steel ([COLUMN_PROOF_REVIEW.md](COLUMN_PROOF_REVIEW.md)).
- 2026-12-28: T-701 and its overhead of the nickel alloy (ruled); all six units and the joined world pass on the combined code, the joined world with no job cut off; U-400's loop is held in its feed outage, nine jobs, and comes through by itself: a network's, open. Stage A6: the guide's chapter "Gas treating" names the column's own settings, the column's screens drawn ([COLUMN_PROOF_REVIEW.md](COLUMN_PROOF_REVIEW.md)).
- 2026-12-29: a unit waits for a held network while it is retried, and runs on past one no retry passes (ruled; [HOLD_CONTAINMENT_PLAN.md](HOLD_CONTAINMENT_PLAN.md), section 3). The meters of a held network kept their readings all along; the zeros were the units'. The facts for a network that ends at a one-way device are in its section 6. Written, not compiled, no test run.
- 2026-12-29: a control acts once on a reading: a program counts time by its oldest good reading, a unit's channels carry the unit's last cycle's tick, and a held network's rows are marked stale (server side; the drawing waits for the screens to be free). Written, not compiled, no test run.
- 2026-12-29: U-400's hold on the combined code read from its log ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 18): eight of nine lost jobs lie in the feed outage, where the plant only idles on its gas; four candidates, none shown; one replay waits for Gradle.
- 2026-12-29: the absorber's gas side, step 1 of 7 ([ABSORBER_GAS_SIDE_PLAN.md](ABSORBER_GAS_SIDE_PLAN.md), section 8): the contact law, an absorber's table as shares on the arriving gas (`GasContact`, `ContactLaw`). Used by nothing yet. Written, not compiled, no test run.
- 2026-12-29: the absorber's gas side, step 2 of 7: the contact vessel in the network (`ContactExchange`, boundary kinds `CONTACT` and `DRAIN`); no graph holds one yet. [ABSORBER_GAS_SIDE_PLAN.md](ABSORBER_GAS_SIDE_PLAN.md), section 9 has the differences from the plan. Written, not compiled, no test run.
- 2026-12-29: U-700 joined to the reaction test world, the proposal before the build ([TEST_WORLD_TREATING_PLAN.md](TEST_WORLD_TREATING_PLAN.md), section 10); its one-way devices in [HOLD_CONTAINMENT_PLAN.md](HOLD_CONTAINMENT_PLAN.md) 6.6; the absorber plan's ten corrections with their rulings ([ABSORBER_GAS_SIDE_PLAN.md](ABSORBER_GAS_SIDE_PLAN.md), section 10). Documents only.
- 2026-12-29: N1: a test that a live reading trips while another reading of the same program stands. Written, not compiled, no test run.
- 2026-12-29: the design values for the absorber package's steps 3 to 7 beside what the stored runs show: U-400 goes over its new 440 C limit today ([ABSORBER_GAS_SIDE_PLAN.md](ABSORBER_GAS_SIDE_PLAN.md), section 11). Documents only.
- 2026-12-29: the one-way split is closed, no split is built ([HOLD_CONTAINMENT_PLAN.md](HOLD_CONTAINMENT_PLAN.md), section 7). Documents only.
- 2026-12-29: U-700 joined to the reaction test world (N5), written, not compiled and not run: the stripped water goes back as the units' wash water, five sour waters come to its drum; what was chosen and what waits for a run in [TEST_WORLD_TREATING_PLAN.md](TEST_WORLD_TREATING_PLAN.md), section 10.1.
- 2026-12-29: the owner: "finish all above tasks, and before merge try to arrange the equipment like an actual refinery, use pipe racks whenever appropriate. Merge automatically when done". The design basis of the hydroprocessing corrections is read from sources ([HYDROPROCESSING_DESIGN_BASIS.md](HYDROPROCESSING_DESIGN_BASIS.md)). Ruled from it by the main thread, open to the owner's veto: safety valves at working pressure over 0.90 (52.5, 153.5 and 145.5 or 158 bar), never lifting in normal running; bed alarm 416 C and oil stopped at 427 C in U-300 and U-500, 425 and 440 C in U-400, the 490 C trip gone; a bed's rise at most 28 K as the aim; each quench on its bed's inlet temperature, at most half of the reactor's gas; U-400 at 0.32 /h in two vessels and six beds, with a stripper and an atmospheric fractionator; U-500 with one cold high-pressure separation and one recycle compressor, T-501's bottoms to R-502 and a bleed of 2.5 % of the feed. Left as they are: oil and hydrogen heated apart (also real practice), piston recycle machines, T-501 without side strippers, no depressuring (deferred by the owner). Also ruled this night: a unit waits for a network whose hold is still retried (N1), and U-700 is joined to the reaction world as a refinery has it (N5).
- 2026-12-29: the layout package is planned ([TEST_WORLD_LAYOUT_PLAN.md](TEST_WORLD_LAYOUT_PLAN.md)) on real practice read from sources ([TEST_WORLD_LAYOUT_BASIS.md](TEST_WORLD_LAYOUT_BASIS.md)). The one-way split study is closed with no split built: after the waiting rule a hold pauses every network joined by units, split or not, and a failing pass costs the same at 48 and 136 nodes (the facts: section 6 of the hold containment plan on the plant thread's branch). U-700's joining is ruled as the plant thread proposed it: a transfer pump behind the wash water drum, a pump on D-406's boot, each wash pump stopping on its own low suction pressure.
- 2026-12-29: the layout plan's open points answered from the code ([TEST_WORLD_LAYOUT_PLAN.md](TEST_WORLD_LAYOUT_PLAN.md), section 7): how a rack carries a pipe, a cable's length, what the route search can be told. Documents only.
- 2026-12-29: sulfur dioxide and the two mercaptans join the water chemistry; a master ionises alone where its own constant is above 1e-4 mol/kg; the cubic holds all three in water by the law's constants; no number of the six units moved. Three screen faults cured ([SULFUR_DIOXIDE_WATER_REVIEW.md](SULFUR_DIOXIDE_WATER_REVIEW.md)).
- 2026-12-29: N1 runs: its tests pass; a cooling tower acts on its lines' wakes after each cycle it catches up ([HOLD_CONTAINMENT_PLAN.md](HOLD_CONTAINMENT_PLAN.md), section 3); a held network's readings are marked on the consoles and walls.
- 2026-12-29: N5 compiled and sized: the four units' sheets hold on their new equipment, u300, u400, u500 and u700 made again; the reviews in the game follow.
- 2026-12-29: N3 cured: the retry of a cut-off job runs the ticks that job had passed and starts at its smallest step; a stability trial stalled on a saddle leaves it (NETWORK_FAULTS_REVIEW section 19). U-300, U-400 and U-500 pass alone with N5's sizes.
- Three causes that held the joined world from its first minute are fixed: a regulating valve onto a line the solve had shut, a header whose flows balance to 1e-10 past its spillback's set, a retry begun at steps nothing had passed (NETWORK_FAULTS_REVIEW.md section 20)
- Gas side plan, step 3: a column's gas space is a registered vessel with two nozzles, placed at Start, held with its gas at Stop, named by its unit (facts, appended)
- A pump that starts into an empty line fills it where a pass fails, and a refused step's fill leaves the next try where it started: the joined world's hold from tick 3,500 (NETWORK_FAULTS_REVIEW.md section 21)
- Picks since 986553ff0: 2,297 tests, two failures cured (a pump with a dry suction fills no line), one waits for the translation commit
- 2026-12-29: the joined world's third run is cut off at tick 3,300 and holds at 5,325: seven rules against steps that cost too much and a trickle of another gas over standing water (`NETWORK_FAULTS_REVIEW.md` section 22)
- A mover shut before an empty line books the head the line asks, which its drive reads (`NETWORK_FAULTS_REVIEW.md` section 23)
- Steps 4 to 6 of `ABSORBER_GAS_SIDE_PLAN.md`: an absorber's gas passes in the network through its own gas space; the solvent takes from what arrives, floods cut nothing, and the solve and the liquid ports follow the column's pressure
- A make-up that goes round a reactor before its pressure is read is held by a slower balance (`MAKEUP_PRESSURE_REVIEW.md` section 7)
- Step 7 of `ABSORBER_GAS_SIDE_PLAN.md` (section 14): the make-ups on pressure, safety valves, quenches on the beds, new bed limits; U-300 passes alone, U-400 and U-500 wait for their new reactors
- Facts for four rulings, nothing built: what the joined network's jobs cost and a tank as a cut unit (`HOLD_CONTAINMENT_PLAN.md` sections 8, 9), lines that never held anything, the ladder after a failed pass, U-500's marks (`NETWORK_FAULTS_REVIEW.md` sections 24 to 26)
- The make-up law's test and numbers, and the lean pumps against the vent's pressure (`MAKEUP_PRESSURE_REVIEW.md` 7.1, `ABSORBER_GAS_SIDE_PLAN.md` 14): P-604 has 7 % to spare
- D-702's soft water back at 30 %, U-700's marks without the excess (unbuilt); U-500's water in ticks, the plunger drive's creep, a lost signal corrected (`NETWORK_FAULTS_REVIEW.md` 26, `TEST_WORLD_TREATING_PLAN.md` 10.1)
- Written unbuilt after the rulings of 07:43: an unfilled line stands at 1 atm, a plunger pump's drive in one step, an unresolved product refuses the step, the purge on the loop's pressure, D-503's safety valve; a lost signal is not scanned (`NETWORK_FAULTS_REVIEW.md` 27)
- Written unbuilt after the rulings of 07:54: a box whose sensor stands on no network is scanned, a start guess is kept for any refused flash, a motor too small for its line settles (`NETWORK_FAULTS_REVIEW.md` 27)
- 2026-12-29: the one review of the whole water chemistry ([WATER_CHEMISTRY_REVIEW.md](WATER_CHEMISTRY_REVIEW.md)). Ordered from it by the main thread, to the column thread: A1 (equal liquid slots are one), A2 with B1 and B4 (one rule for every water; a move that does not close is halved; the interval's own outcome decides what is due, no solve on the server thread), B2 (one range notice from the law's flag), B3 with C1 (a gas's part in the tray rate law comes from its record), C3 (strong ions in water's activity), C5 to C15 less C2. Not built, stated: no sulfide ion (C4: strong caustic would hold up to twice the hydrogen sulfide; under pH 10 no effect); ammonia's property record keeps revision r1, its sub-record carries the change (C2).
- 2026-12-29: the fixes of that review are built and proved (4,787 tests, both game reviews with no job cut off): equal liquid slots are one; one rule for every water whose move does not close; one range notice; a tray's gases read from their records, those that pass a proton at once on the reversible limit (ruled). T-302 (6.9 ppm on 5), T-601's lean loading and T-701's ammonia now miss their sheets' limits: the plants' sizing ([WATER_CHEMISTRY_FIXES_REVIEW.md](WATER_CHEMISTRY_FIXES_REVIEW.md)).
- 2026-12-29: package R merged; the cures of 07:43 and 07:54 pass their picks; a reactor of the plant is built with its quench valves shut, for U-400's took all of its gas (`NETWORK_FAULTS_REVIEW.md` 28)
- 2026-12-29: T-601, T-302 and T-701 are sized on package R's chemistry, their kettles and A-601 with a fifth to spare; the five cases are made again (`TEST_WORLD_TREATING_PLAN.md` 11)
- 2026-12-29: U-300 alone passes on the new sizes with its three outages (`MAKEUP_PRESSURE_REVIEW.md` 8); first sizes of U-400 and U-500 and the model's checks: the residue uses twice a real unit's hydrogen, by saturation (`HYDROPROCESSING_REALISM_PLAN.md` 6)
- 2026-12-29: the low-low level switch of a drum is written for U-500's new rig (`HydroControls.lowLow`, `HydroUnitRig.lowLow`): one switch shuts the column's feed and its heater's fuel; no rig uses it yet, no Gradle run
- 2026-12-29: the saturation proposal is withdrawn: with the pellet's pores in the law tool a diesel's cuts reach 0.998 of the pellet and a residue's 0.89 to 0.94, so the form cures nothing; the hand calculation behind it was wrong. No code changed.
- 2026-12-29: U-500's sheet and rig on one hydrogen loop are written, compiled and not run; P-502 takes T-501's bottoms at a set flow, never more than the column makes; D-504's low-low level shuts the column's feed and its heater's fuel. Nothing uses them yet ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.8).
- 2026-12-29: proposal for saturation on heavy oil: nitrogen, ammonia and aromatics on the hydrogenation sites, and the last ring slower than the first (Girgis and Gates 1991). Both residue points come in without a fit (0.91 and 1.52 wt% of hydrogen); U-300 would use some 40 % more. Nothing built ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.10).
- 2026-12-29: the owner supplied two papers for the hydroprocessing design basis. Alvarez and Ancheyta 2008 (quenching of a vacuum gas oil hydrotreater) is read and written into the basis as its section 6: one unit's conditions, its quench as a share of the feed gas (13 % for 8 K), its heats of reaction, and two checks of the model that follow (its catalyst's activity, its heat per mole of sulfur). The Lababidi 1998 file holds only the paper's last page and is not used. Documents only, no test run.
- 2026-12-29: the owner: "find something else" (for the Lababidi paper). A second search of open sources is the basis's section 7: a running residue unit's rises (10 to 25 K a reactor, about 70 K in all), 360 C fresh and 420 C at the end of a run, 37 % of the gas as quench in a pilot, two check points for the model's residue catalyst. U-400's rise at rest becomes at most 25 K a bed; its simulator inlet of 290 to 315 C is contradicted. Documents only, no test run.
- 2026-12-29: the storage tank as a cut unit, facts and a proposal, nothing built ([STORAGE_CUT_PLAN.md](STORAGE_CUT_PLAN.md)): the tank's contents can be the one stock between its lines' networks, the sphere stays a network vessel; the absorber table's two looser bounds each have a cure proposed.
- 2026-12-29: the storage tank written as a cut unit, not compiled and not run ([STORAGE_CUT_PLAN.md](STORAGE_CUT_PLAN.md), section 11): its contents are the one account of its nozzles, the sides fill and front and back draw, a full tank overflows and then spills; state format 62.
- 2026-12-29: the check valve as a cut between two networks, facts and a proposal, nothing built ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md)): the side that holds its flow the harder hands the flow over, the other the pressure, by each side's slope from its own solve; a plain lag swings behind a pump and fails before a flow valve.
- 2026-12-29: the check valve's first stage written, not compiled and not run ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), section 13): its law (`CheckLaw`), and each asked port's pressure and slope from the last step's factors (`PortAnswer`).
- 2026-12-29: the storage tank built and proved ([STORAGE_CUT_PLAN.md](STORAGE_CUT_PLAN.md), section 12): the books close to 4e-9 mol, a line rests at a wide-open outlet, a held line comes back past cycles without it. Two faults cured: a tank near dry drifted in temperature on old prices, and a placed tank was refused its starting charge.
- 2026-12-29: the check valve's first stage built and proved ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), section 13): the slope is within 1.5 % of two solves on fresh factors and 8.4 % on kept ones; why two small gas volumes end wrong, and a cure, for a decision before stage 2.
- 2026-12-29: package R merged; the cures of 07:43 and 07:54 pass their picks; a reactor of the plant is built with its quench valves shut, for U-400's took all of its gas (`NETWORK_FAULTS_REVIEW.md` 28)
- 2026-12-29: T-601, T-302 and T-701 are sized on package R's chemistry, their kettles and A-601 with a fifth to spare; the five cases are made again (`TEST_WORLD_TREATING_PLAN.md` 11)
- 2026-12-29: U-300 alone passes on the new sizes with its three outages (`MAKEUP_PRESSURE_REVIEW.md` 8); first sizes of U-400 and U-500 and the model's checks: the residue uses twice a real unit's hydrogen, by saturation (`HYDROPROCESSING_REALISM_PLAN.md` 6)
- 2026-12-29: the low-low level switch of a drum is written for U-500's new rig (`HydroControls.lowLow`, `HydroUnitRig.lowLow`): one switch shuts the column's feed and its heater's fuel; no rig uses it yet, no Gradle run
- 2026-12-29: saturation revision 2: on the sites aromatics, nitrogen and ammonia leave, in two steps, through the pores. Residue points 1.06 and 1.65 wt% of hydrogen against 0.75 to 1.0 and 1.67 read; the gas oil unit 246 kJ per mole of sulfur against 251 (`HYDROPROCESSING_REALISM_PLAN.md` 6.11). U-400 and U-500 as they stand no longer hold their sheets; they are replaced next.
- 2026-12-29: U-300 sized again on saturation revision 2 (make-up 31.3 mol/s for 26.04) and passes alone with its four outages (`HYDROPROCESSING_REALISM_PLAN.md` 6.12). U-800 follows once U-500 and U-400 are sized.
- 2026-12-29: U-500's one-loop sheet settles on saturation revision 2. Finding: hydrocracking hands a cracked cut's resins to its products, so they pile up to 17 % of the recycle oil and cost R-502 some 2.4 times its catalyst; three options for a ruling (`HYDROPROCESSING_REALISM_PLAN.md` 6.13).
- 2026-12-29: On the acid sites a cracked cut's resins crack with it and its asphaltenes stay on it with their metals (option A of `HYDROPROCESSING_REALISM_PLAN.md` 6.13, ruled 13:00). Written and checked with plain Java; the Gradle picks are due.
- 2026-12-29: The layout's unit notes (`TEST_WORLD_LAYOUT_PLAN.md` section 8): every item's place in U-300 to U-800, checked by script against the spacing rules; four points for a ruling. U-400's two-reactor sheet settles fresh, 84 K over six beds (`HYDROPROCESSING_REALISM_PLAN.md` 6.14).
- 2026-12-29: the layout's first steps written, unbuilt: racks with lanes, the plot with the control room, each unit's places from its sizes, U-300's arrangement on the screens; a hanging rack bay loses its concrete feet.
- 2026-12-29: U-400's rig with two reactors, the gas between them and the quench override from each bed's own bottom, unbuilt; its oil stop watches both reactors.
- 2026-12-29: The screens of U-600, U-700 and U-800 arranged, and the three rigs able to stand beside their racks by their plans, unbuilt; the world still builds the row.
- 2026-12-29: The lines between the units on the main rack (`RackLines`), with the list of the twenty check valves of step 8, and U-300 beside its rack, unbuilt.
- 2026-12-29: The racks' widths follow from their lines: the main rack 6 bays, the units' 4 or 5; a line that finds a rack's end taken comes off beside it. Unbuilt.
- 2026-12-29: The piled racks the owner chose, computed: the units' 3 bays and 1 to 4 tiers, the main rack at 2, 3 and 4 bays with 2 tiers (layout plan, section 13); the Java waits for the word.
- 2026-12-29: The racks are narrow and their lines pile up tier on tier (owner): `RackTiers` works the tiers out from the lines, the clear room under every rack is kept, the tees stand beside the main rack. Unbuilt.
- 2026-12-29: The reaction test world on its refinery plot (`RefineryWorld`, batch `review-refinery`) and the stations' tiles by `UnitSheet`. The world still builds the row. Unbuilt.
- 2026-12-29: the check valve's second stage written, not compiled and not run ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), section 14): the pipe parts two networks (`CheckCut`), its stock is a fact, state format 63, two lines on its page; the two gas volumes' cure is in the law. Run since, below.
- 2026-12-29: a control loop reaches across a check valve (the owner: "Control across split"), written, not compiled and not run ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), section 15): flow and pressure loops read each network's part in it, a level counts the valve's stock and takes a quarter of its error back, a twentieth across two or more; two check valves in a row no longer jam; the page says when the loop acts and when its valve passes less than asked.
- 2026-12-29: a check valve parts its line only where its builder marks it a unit boundary (the owner: "Builder marks it"), written, not compiled and not run ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), section 16): plain valves run on the mask of before; marking and unmarking are queued events, and an unmarked valve passes its stock on in about 4 cycles before its two sides are one line.
- 2026-12-29: three additions, written, not compiled and not run ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), sections 15 and 16): between two lines that hold their flow the pressure at a marked check valve stands; a drive on its discharge pressure takes half its correction across two unit boundaries and is refused across more; the Field Guide has the chapter "Splitting a plant" with a card.
- 2026-12-29: the marked check valve built and run ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), section 17): seven faults found and cured, one of them older (a meter next to a unit's inlet read nothing); a steady line rests, a level loop's full correction does not; the pressure before the valve reads a tenth low where the line behind holds the flow. Open: a plain check valve that points back at a running pump holds its network where a flow valve stands behind.
- 2026-12-29: The four units with a rig (U-300, U-600, U-700, U-800) stand beside their piled racks, and on the plot the six lines between them lie on the main rack with their marked check valves; the four stations are bound. Nothing has run there yet. Plan sections 13 and 14.
- 2026-12-29: U-400 and U-500 written beside their racks and with their sheets' arrangements, unbuilt; motors have no tile, so the sheets lose their cells for them. Plan section 15.
- 2026-12-29: U-400 and U-500 at their final sizes, fresh and at 1,000 h: R-502 170 m3 on option A, U-500 on its one-loop sheet and rig, U-800 at 3.2 m for the lower make-up, U-700 on the new waters; U-400's oil yield 96.8 % against the plan's 97 % until its product columns stand.
- 2026-12-29: The pipe rack's steel drawn as a real rack, by the main thread ([RACK_STEEL_PLAN.md](RACK_STEEL_PLAN.md)): the frame hangs under the bay's floor and no line cuts a girder, a leg is one plain column a side, raised lines lie on shoes on the girders, one bay in four of a line of legs is X-braced. Rendered and looked at; no saved fact changes.
- 2026-12-29: The rack's steel made sturdy (owner: "I mean the thickness of the beams", "why different thickness"): girders 8 by 6, one column section of 7 from the ground to the top tier that runs through the frames, heavier braces; a hung frame keeps clear of the lines of the bay under it ([RACK_STEEL_PLAN.md](RACK_STEEL_PLAN.md), points 8 to 10).
- 2026-12-29: The rack's steel made regular, on the owner's notes on twelve placements ("only one support on the turn?", "why so irregular", "why a gap?"): everything on the grid's lines, a girder on every side of every bay, box columns, a leg's columns under its own block, a tower under a turn or a branch, no X on a low rack; the even stations and the girder alignment figures removed ([RACK_STEEL_PLAN.md](RACK_STEEL_PLAN.md)).
- 2026-12-29: why two columns do not start on the residue unit's oils, by reading and a hand model, nothing built ([HEAVY_END_COLUMNS_PLAN.md](HEAVY_END_COLUMNS_PLAN.md)): the cold seed gives a tray the whole feed's composition, which has no vapour root there, so it starts separating nothing; four options, two tests and the baseline runs
- 2026-12-29: the first of them written, not compiled and not run ([HEAVY_END_COLUMNS_PLAN.md](HEAVY_END_COLUMNS_PLAN.md), section 7): a node of the cold seed whose liquid and vapour are one fluid starts from Wilson's K, as the feed flash does
- 2026-12-29: run ([HEAVY_END_COLUMNS_PLAN.md](HEAVY_END_COLUMNS_PLAN.md), section 8): both columns solve; three pinned column tests fail, one of them because the seed's inside flow runs away on 30 trays; ruling asked
- 2026-12-29: why that flow runs away (section 9): the seed's sweeps stop at the first one and leave a straight line of temperatures; a cure without a bound proposed
- 2026-12-29: that cure written and run (section 10): the sweeps go on with constant overflow, both columns solve, the three pins hold, two of them restated
- 2026-12-29: why a plain check valve that points back at a running pump holds its network, by reading, nothing built ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), section 18): two rules close and open the pump in turn, and the check valve's turn never comes; four options and an unbuilt test
- 2026-12-29: its cure written, not compiled and not run (section 18): the solver asks whether a pump's side is sealed again only where a flow valve closes
- 2026-12-29: the pipes beside a shut check valve read their own side's pressure, and a loop with them; written, not compiled and not run (section 18.1)
- 2026-12-29: the pipe between a pump and its shut check valve reads the pump's own side, and the drive's figure with it; no loop of the test worlds reads such a pipe; written, not compiled and not run (section 18.2)
- 2026-12-29: the reversed check valve's cure and both readings run ([CHECK_VALVE_CUT_PLAN.md](CHECK_VALVE_CUT_PLAN.md), section 18.3): no case that passed fails, the readings are right, three cases stay held by a second fault, whose cure is proposed
- 2026-12-29: the second fault cured and run (section 18.4): of two lines with one forbidden flow at a junction the plain one is shut; no network of the four cases is held
- 2026-12-29: U-400 and U-500 stand and join beside their racks; a line that goes onto a rack behind its boundary valve has left the assembly (T-401 was never complete); an absorber's ground written down from its corner, U-300's too.
- 2026-12-29: a left-out junction test is held since `86ed2d3fc` (section 18.5): a standing fitting whose two statements send the gas opposite ways; cured the same day, nothing flows past it in such a step (`PhaseActiveSet.turned`), and the test is back in the lane
- 2026-12-29: a trace of a cut too heavy to move no longer stops a gas's line (T3 of `ABSORBER_EQUIPMENT_REVIEW.md`): the gas leaves a vessel or a source alone and the liquid stays; a fitting keeps the old rule
- 2026-12-29: three compressors in a row before a flow valve are no longer held: a mover on its law starts a pass at the rise its law gives, no longer at none ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 29)
- 2026-12-29: gas rises out of a leg under or level with a line of liquid, and a pump on that leg starts ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 32); a vessel gives liquid to such a line, never its gas
- 2026-12-29: two held cases traced, nothing built: the spillback under its header, and the pump on gas when the water arrives ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), sections 33 and 34)
- 2026-12-29: a machine before an empty line is not asked for what stands past the next machine (`228a97703`); the plant thread's case of three compressors on motors is a left-out test for the column thread.
- 2026-12-29: a bed's pressure drop is its own law at the flow it takes now, and none at rest; all inlets of a bed stand on one flow, and the page reads the same drop.
- 2026-12-29: quench sets are shares of the volume the loop's compressor moves, and a quench opens at once and closes in 200 s of process; U-400 comes to its rest with both reactors under 415 C.
- 2026-12-29: a column's bottoms outlet stands under the liquid in its sump and skirt (the sump's normal level down to the outlet's cell, at the density the solve found); none before the first solve and none under a kettle.
- 2026-12-29: U-500's feed loop had never worked: a motor's power cable had replaced a cell of its data cable. The motors' cable ends are kept free, a cable replaces nothing, and a rig refuses a data cable that no longer joins its sockets. D-504 holds its level, T-501 runs on its table and gives every product; P-502's suction leg stays full of gas (open).
- 2026-12-29: the column audit's own flash of a drum asks the plain flash where liquid and vapour start as one fluid: a fractionator whose naphtha has no light ends is accepted (COLUMN_FAULTS_REVIEW, section 8).
- 2026-12-29: a drum's phase refuses no column any more, and every column whose condenser condenses nothing runs without reflux, its overhead a gas ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 9)
- 2026-12-29: R-502's gas valve is on U-500's sheet as V-502, 0.2 m, holding K-501's header at 138 bar for R-501 ([HYDROPROCESSING_DESIGN_BASIS.md](HYDROPROCESSING_DESIGN_BASIS.md), section 8)
- 2026-12-29: U-400 has its two product columns, T-402 and T-403, sized, built and joined; from cold it misses its mark at 6,000 ticks for two named causes ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.15)
- 2026-12-29: a thermowell stands in the catalyst: a bed that takes nothing goes on reading its last temperature, so U-400's oil stop keeps its signal through a missed cycle
- 2026-12-29: a column whose table does not split its feed runs as one stage: gas to the gas outlet, water to the boot, condensed oil to the distillate, the liquid down ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 9)
- 2026-12-29: U-500 from cold twice on the passing column: all its products run; in one run oil reaches R-502, in the other its recycle pump never primes, for free water boils in T-501's store ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.16)
- 2026-12-29: a pump's suction limit is read at the liquid's own flow, so water that reaches a pump running on gas no longer holds it ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 34)
- 2026-12-29: a machine with a check valve, a second machine or a cooled spillback round it runs; the layout switches off only a loop of lines and valves alone, and says to put a cooler in it ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 35)
- 2026-12-29: The reaction test world a player makes is the refinery plot: six units by their racks, 19 lines between them, the control room; built whole in `review-refinery`, not run with its settings in
- 2026-12-29: The row of the reaction test world is gone, with its line builders and their tests: the plot is the only form. `review-refinery` asks that each of the 20 check valves between the units bears its unit boundary mark; `review-reaction-start` (new) makes the world as its first load does, until all settings are in. U-800's beds are filled to what they hold (992 items since its set is 3.2 m; its GameTest is green). In the joined world the hydrogen loops of U-500 and U-400 go held 500 and 600 ticks after the settings; the column thread has the saves.
- 2026-12-30: A check valve marked a unit boundary never gives over what its upstream line stands at (U-800's import had raised its header from 21.5 to 50 bar), and an empty one no longer takes the line behind it for one that takes nothing (the make-up of U-300 and U-500 had stopped for good): CHECK_VALVE_CUT_PLAN section 19.
- 2026-12-30: The check valve's bound is what its upstream line stands at, not the void's own pressure (the first cure of section 19 bounded too low: control loops across a valve found no rest, and U-700's sour water trickled); a vessel that fills is told from a line that loses: CHECK_VALVE_CUT_PLAN section 19.1.
- 2026-12-30: The lean solvent reaches its absorbers: an empty line that takes nothing at the pressure offered is no low pressure (the check valve had offered 29 bar to an absorber at 46 for good), and the review's marks ask for the solvent's and the acid gas's flows, not their first filling: CHECK_VALVE_CUT_PLAN section 19.2.
- 2026-12-30: The fifth joined run held no network but did not come up: R-502 gets no oil. P-502 draws 17 % of vapour, boiled out of water that T-501's bottoms account never loses; T-502 takes 8 % too much solvent, for a trace of nitrogen moves the whole liquid with it. Both cures are in the column code ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.17). The hydrogen unit's sulfide reading reads the pipe.
- 2026-12-30: The joined review is red on any error line the mod logs, counts them by unit and kind, and saves the world at the first of a kind (at most four saves). The fifth run had 1,384 of them that its report did not name.
- 2026-12-30: The sixth joined run: no network held, no error line, all three absorbers treat at their set solvent, R-502 has its oil. Still red: U-400's product columns get less than their set feed, and U-500's T-501 surges ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.18).
- 2026-12-30: D-501 of U-500 holds 35 %, not 10: at 10 % a third or more of the wash water went on with both stages' oil and boiled in T-501's feed line. A column is on its table only with 90 % of its sheet's feed ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.19).
- 2026-12-30: The seventh joined run, on `f06d55844`: no network held, T-501 runs on its table; red by two check valves whose outlets the solver let stand open over their sets, and by R-502's oil at 34 to 36 of 37.6 kg/s ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.20).
- 2026-12-30: The purges' main before X-801 has a relief to the fuel gas at 28 bar: X-801's ask follows its product, and every other end had a set flow ([TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md)).
- 2026-12-30: The eighth joined run, on `350b00b8c`, is red by one mark, "oil on R-502"; two networks held for a time, and P-502 is starved while T-501's sump fills ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.21).
- 2026-12-30: P-502 takes 98 % of the volume T-501's outlet gives, by a meter on the bottoms' line, no longer of what the column makes ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.22).
- 2026-12-30: The ninth joined run, on `cf4ac69c8`, holds no network and is red by two marks of U-500, "oil on R-502" and "the column on its table" ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.23).
- 2026-12-30: A flow valve behind P-502 lets 98 % of what T-501's outlet gives through to R-502, and a reactor on a recycle counts as on at 90 % of its sheet's oil ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.24).
- 2026-12-30: The tenth joined run, on `acd69aeb1`, holds no network and is red by 0.17 kg/s of R-502's oil, which levels off at its mark ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.25).
- 2026-12-30: A flow the plant makes (a column's feed, the oil of a reactor on a recycle) counts as on at three quarters of its sheet's figure, and a recycle's valve must pass 95 % of its set ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.26).
- 2026-12-30: U-800's flowsheet, `HydrogenUnitSheets`, moves to the tests: the game loads its stored case.
- 2026-12-30: The eleventh joined run, on `2303429e5`, is green: no network held, no error line, every mark reached; R-502's oil settles at 96 % of its sheet, T-402 keeps a solve pending ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.27).
- 2026-12-30: T-402's pending solve traced by reading: one is asked every 600 ticks, as its feed swings 3 to 17 times past the composition band; a mean over 6 cycles is proposed for the next batch ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.28).

## Open items

- The plan's section 7 holds the open items.
- Saturation has no reverse rate, and counts volume where the other rates count kilograms: [HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), section 6.9.
- Strong ammonia water: past 1 mol/kg of molecular ammonia the network's fugacity stands above Edwards' (17 % at 3 mol/kg and 40 °C, 25 % at 5; 11 % at 5 and 110 °C; S46). Known remedy: a local-composition cell for the pair, which needs a source checked at 0 °C and in the hot vapour. No unit of the test world stands there.
- An open amine tank nears its rest by about 0.78 of its last move per start, some 50 starts: at a fixed pressure the held fugacity moves with the amount of the gas phase (finding 6 of `UNIFIED_AQUEOUS_A2_REVIEW.md`). A sheet's drum goes ahead by the secant over its last two answers (`AqueousExchange.Approach`); a vessel would have to remember two starts.
- Near boiling the heat capacity of a vessel that binds gas holds the water's latent heat, so its first move overshoots, 1.5 times at 100 °C (finding 11 there; the size in a hot sump drum not computed).
- S36, open to the owner's veto: the column model holds a strong ion at the sump's molality on every tray (`SOUR_WATER_SERVICE_PLAN.md`, section 8); with a kettle and 0.10 mol/kg of chloride the bottoms read 157 mg/kg of ammonia too much, of 1,920.
- The owner's: no line, sheet or nozzle counts ionised sulfide for the attack of ammonium bisulfide (`CorrosionStandard`), and since W1 most of a sour water's sulfide is an ion: the reference water at 5 bar reads 0.06 mm/year where 0.27 would stand with its ions counted.
- The sour water stripper's salt notice uses Lewis' constant 12 K past its stated 300 K (`SOUR_WATER_SERVICE_PLAN.md`, section 3): a readable table of measured pressures at 20 to 45 °C would check it.
- An edit of nothing but a running source's salts has no effect: `FluidDeviceSpec.equals` leaves `contents` out (T2 of `ABSORBER_EQUIPMENT_REVIEW.md`).
- The gas alone over an immobile liquid (T3 there) widens owner decision D33: open to the owner's veto. Left by it: such a liquid inside a line still shuts it (T3a), a liquid that moves
  stays beside one that does not (T3b), and a line with a trace of `crude_pc12` never rests (T3c).
- A plunger pump whose drive holds a discharge pressure does not answer, and a player gets no word of it. Measured on P-603: its valve set from 14.1 to 17 kg/s, the pump stays at 148 of 300 rpm
  and 14.02 kg/s, the valve wide open, 143.7 bar of rise for a set discharge of 150. `ShaftTrains.Duty.pressureShare` asks for a step of speed under `ShaftTrain.SPEED_DEADBAND` (0.4 % of slip over
  250 bar). The owner's: whether that mode is refused on a plunger pump, with a reason.
- `SoluteExchange` splits a vessel's ions and compounds at the interval's start only: ions that arrive in a hot drum without free water stay ions
  until the next interval, and a part leaves with the oil. Seen at U-500's D-502 with a sixth of D-501's wash water carried over. Not built.
- Refusals older than this batch that name no remedy, not touched: `Refusal`'s, `ColumnDesign.misfit` ("has no free row"), `V3ColumnProblemResolver.STEAM_WITH_WATER_ON_AXIS` and `ColumnSolve`'s "no feed" and "the feed's / the steam's enthalpy has no temperature".
- Table II of Weiland 1993 prints no ion size for a protonated amine; the script takes the carbamate's.
- A loop through a machine with no cooler in it heats without end when nothing goes forward, to 6,000 K, where it is held; a loop through a drum too. The cure is a cooler in the loop. The layout switches off only a loop of lines and valves alone. A trip on the discharge temperature is protection for the day the cooler fails, and belongs to the design pressure and temperature package ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 35).
- A flow valve in a series behind a fitting that fills may pass more than its set for that step: the fitting passes on what it displaces. Read, not seen ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 44).
- P-502 goes in turns where it runs faster than T-501 gives (section 16), and some small legs of heavy oil under a hot supply are still held: the Newton stalls on the suction limit ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 14).
- U-500's P-502 needs T-501's outlet free of vapour ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 31). Liquid that stands in a line over a vessel's gas nozzle stays there: a fitting's fixed mass cannot be exchanged against a vessel's gas (section 32).
- T-402 and T-403 are refused on states of U-400's start: without its steam the feed's vapour is gas no condenser condenses, and the hotter start counts it. The cure is approved, not in the tree ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 9, open rows).
- A reactor bed's pressure drop reaches its inlet one cycle late, so a thick cold oil goes all or nothing. The drop as a resistance in the step is approved, not built ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 35, open rows).
- 2026-12-30: A pump that finds no state on its law or its suction limit stands bound for the solve, and its leg vents: P-502 lifts from all four starts that were held, and both saves of run 8 run on. Direct calls only ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 14).
- 2026-12-30: P-502 is held where it runs faster than T-501 gives: the gas its own pull makes takes its lift. Two options, none built ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 16).
- 2026-12-30: A first fill of 1.5e-19 mol no longer holds its network for a rounding of its tag ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 45).
- 2026-12-30: A flow valve that stands open behind the others' sets regulates where it passes more than its own: one purge gave X-801 all it asked for ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 44).
- 2026-12-30: The night's faults in one review: 14 cures, P-502's fast start without one, and the open items ([NIGHT_FAULTS_REVIEW.md](NIGHT_FAULTS_REVIEW.md)).
- 2026-12-30: A column takes more steam than feed: the check that refused T-501's solves is gone, in the solver and in the design editor ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 15).
- 2026-12-30: P-502 is held when it starts fast on a leg of water: the first oil boils the water and the pump finds no state. A ramp passes. Three options, none built ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 14).
- 2026-12-30: What an outlet's line takes beyond its account is owed and paid by the next cycle's make, so a column's balance closes whatever a line takes ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 13).
- 2026-12-30: A gas that strips a trace out of an absorber's solvent takes that compound alone, never the sump: T-302's and T-502's overdraws are cured in the test; the world has not been run on it ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 12).
- 2026-12-30: A column's store boils what it cannot hold as liquid. T-501's water leaves by the boot and P-502 draws a liquid, checked from the save; the world has not been run on it ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 11).
- 2026-12-30: Coking seed 441: a ring of fittings at rest is booked, its standing fitting's stock taking what the flows leave over. The seed has not been run on it ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 43).
- 2026-12-30: Coking seed 441: booked amounts whose phase has no root are stated as their flash gives them. The seed went on one step and was held by another fault ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 42).
- 2026-12-30: U-500's fourth hold (tick 2932, its wash water's line) is cured: a volume flow is weighed in the fluid that comes. The held intervals pass from the saves; the world has not been run on it ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 41).
- 2026-12-30: The hydrogen header's hold (island 16885) is cured: a full fitting of gas states its header's pressure. The held interval passes from the save with the outlet's plan put in by hand; the world has not been run on it ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 40).
- 2026-12-30: The third hold of the joined world, U-500 as its first oil comes, is cured: a valve's line stands in what comes to the valve, shut or open. The held interval passes from the save; the world has not been run on it ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 39).
- 2026-12-30: Coking seed 441 is cured: a flow of 1e-38 kg/s states no fitting ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), section 38).
- 2026-12-29: The two holds of the joined world's start are cured: what a full fitting displaces and no end takes stays in it (U-500's make-up ring), and a pump on a line that fills in the step has its NPSH limit from the first drop (U-400's wash water). Both pass from three saves of the run; the world itself has not been run on them ([NETWORK_FAULTS_REVIEW.md](NETWORK_FAULTS_REVIEW.md), sections 36 and 37).
- 2026-12-29: L7: the process simulators' flowsheets take their places from `UnitSheet` as the stations' tiles do, on cells arranged again so that nothing overlaps; the six cases made again, their results kept ([TEST_WORLD_LAYOUT_PLAN.md](TEST_WORLD_LAYOUT_PLAN.md), section 14).
- 2026-12-29: the second part merges as 0.47.0 on the owner's word of one hour: both threads frozen at 22:58, their tips `70b06fcd8` and `728819226` in the batch; the final lane runs only what no thread had passed on the same code (`LANE_TIPS`, the owner's rule of the day in `AGENTS.md`); what is open stands in the CHANGELOG's entry. Owed after the merge: the tooling cleanup.
- 2026-12-30: the second part merges as 0.47.0. The eleventh joined run, alone on `2303429e5` to tick 28,855, has all six units at every mark with no network held, no job cut off and no error line, and the world's rest checks hold, also after a pump stood for 600 ticks ([HYDROPROCESSING_REALISM_PLAN.md](HYDROPROCESSING_REALISM_PLAN.md), 6.27). The final lane ran again for each tip made after its thread's last pass (`LANE_TIPS`); the last one on `f2cf13033`. T-402's pending solve and the rest of what is open stand in the CHANGELOG's entry. The line of 2026-12-29 above was written before the joined world had run; no merge was made then.
