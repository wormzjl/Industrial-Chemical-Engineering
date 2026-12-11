# Designed catalysts and the trickle-bed reactor

Purpose: a catalyst the player designs (particle size and form, support, pore size, metal and additive loading) and a trickle-bed reactor of zones, each loaded with its own catalyst, with quench distributors and thermowells, designed in the process simulator and built in the world. The batch's goal is a working hydrotreating and hydrocracking reactor.

Status: **Planned** (2026-12-11). Research and design only; no mod code. The build waits for the owner's word on the design.

Class (`COLLABORATION.md` section 4): PHYSICS. Lanes when built: flowsheet and control (the sheet unit), equipment (the kind's shape), runtime (the cut unit; hot files `FluidWorldAuthority`, `IslandCoordinator`, `FluidFacts`, `FluidCheckpointCodec`), fluid laws (`science/reaction`, new `science/catalyst` and `science/reactor`), thermo (`MaterialCatalog` for the new records), client.

## Documents

| Document | Holds |
|---|---|
| [CATALYST_REACTOR_REVIEW.md](CATALYST_REACTOR_REVIEW.md) | The research: which links from a catalyst's design to its behaviour are published laws and which are fits, the kinetics and trickle-bed correlations read with their sources, the law check on the bundled cuts, the eleven papers the owner fetched and what each gave |
| [CATALYST_REACTOR_PLAN.md](CATALYST_REACTOR_PLAN.md) | The design: the catalyst's descriptor, pellet and wear, the reaction records and their closure, the reactor's solve, table and cycle, the engine side, the simulator path, the screens, formats, work packages, risks |
| [CATALYST_COMPOSITION_PLAN.md](CATALYST_COMPOSITION_PLAN.md) | The catalyst's composition in full: the six parts of a recipe, where each enters the rate law, the reads behind each factor, limits and warnings of the shop, reference recipes, the law check's composition sweeps, the records |

Tool: [`tools/catalyst-law/`](../../tools/catalyst-law/README.md) (the law check). In the main checkout's git-ignored `research/2026-12-11-catalyst-trickle-bed/`: the research subagents' notes, the transcriptions of the fetched papers (`papers-*.md`), the papers themselves (`papers/`) and the law check's last output.

## The owner's words

- 2026-12-11, the request (in short): a customizable catalyst (particle size, support type, pore size, metal and additive loading) that covers a crude-to-chemicals refinery and common bulk chemicals; its parameters give reactivity, fouling resistance, selectivity and hydrodynamic behaviour ("Tell me if this is feasible with actual or simulated kinetics"); it fouls at a rate that follows its design and may be regenerated; made in a catalyst shop, no survival element at this stage; "The catalyst is an item with NBT tag. 1 item=100kg". A trickle-bed reactor only for now: pilot to mass production scale; zones of their own height, each with its own catalyst; interstage gas distributors for quench, each with a built-in control valve; "Each reactor section is a cached kinetics & thermo & hydrodynamic simulator without actual holdup. It works as a cutoff with buffered input/output, and in case of multiple reactor sections, share in/out whenever possible. Some lag in output is ok but needs to be designed performance friendly"; a built-in thermowell with customizable measurement locations; "Design in simulator before building in-world like the column. Needs to have a good visual interface"; "Lacking compounds needs to be added"; "perform a in-depth research first and tell me how you will design these 2 systems"; "The goal of this batch of work is successful implementation of hydrotreating & hydrocracking reactor".
- 2026-12-11: "I'll fetch any papers you cannot download".
- 2026-12-11, on O1 (the largest operating pressure, 10 or 20 MPa above ambient): "Yes, 20 MPa".
- 2026-12-11, on the papers still marked recalled: "why so much recalled papers?", then "I'll fetch them". The eleven papers arrived the same day.
- 2026-12-11: "not enough details on the catalyst composition", then "how do they affect the reaction kinetics?" and "what else need downloading?". Twelve more papers arrived the same day, then four more (three of the review's list and the fluorine and boron paper).
- 2026-12-11: "Catalyst from different vendor or prepared by different research groups will deviate from each other, but do you think you can arrive at a model that will at least gives something reasonable?" Answered: yes, within about a factor 2 in rate (about 20 K), the spread the papers show between vendors.
- 2026-12-11: "The pressure basically changes the H2 solubility in hydrocarbon, your model should be based on liquid phase H2 concentration instead of pressure".
- 2026-12-11, on switching the law check and the documents to the concentration form: "Yes, switch now". Two papers on hydrogen solubility arrived with it (Lal 1999, Cai 2001).
- 2026-12-11: "Higher H2 pressure leads to less coking, check if your model says that". It did not: the law check's coke level followed the surface and the feed only.

## History

- 2026-12-11: research and design. Five subagents (Opus, medium): kinetics constants, catalyst structure and deactivation, trickle-bed hydrodynamics, a coverage catalogue, a code survey. The law check `tools/catalyst-law/law.mjs` written and run on the bundled cuts. Review and plan written. Decisions T1 to T11 taken by the main thread (plan section 2.2); O1 to O4 put to the owner (plan section 2.1). No Gradle run; no code.

- 2026-12-11: O1 decided by the owner, 20 MPa. Plan section 12.1 written: what the limit touches in the code (read by the main thread), the boiler drum keeps its own top because its steam table ends at 133 bar, the thermo check runs before the limits move. No code.

- 2026-12-11: the eleven fetched papers read (four subagents, Opus medium, for ten; the main thread for Stangeland 1974 and the constants pages of Korsten and Hoffmann 1996). The law check built again on them; review revision 2, plan revision 2. No Gradle run; no code. What changed:
  - Korsten and Hoffmann's printed constants differ from the reproduction's and belong to a model with a slow gas-liquid transfer; the sulfur law is now fitted on measured points (decision T12).
  - Ma 1994's absolute constants give the sulfur classes and predict Korsten and Hoffmann's pilot within a factor 1.21. Diesel: 4 mg/kg at 345 °C with a well loaded chelated catalyst (10 mg/kg near 338 °C), against the plant's 8 to 14 at 335 to 355 °C.
  - Three sulfur classes for distillates and a bound class for residues: five new tags instead of four, the bound class's carrier open (decision T3).
  - Read hindrance law and deposit density: the catalysts' metal capacities are close to practice with no fill factor. The absolute lives are not settled: no picture of the metals' carriers meets both the one measured plant life and Newson's model.
  - Stangeland's kernel runs on the twelve cuts; Mohanty's printed set reproduces a plant's slate within 5 wt%.
  - Larachi's pressure drop form corrected (the thesis copy was wrong).
- 2026-12-11: the composition written out (CATALYST_COMPOSITION_PLAN.md) after the owner's two questions. Two subagents (Opus, medium) read compositions against performance in patents and open papers; then the owner's twelve further papers were read (four subagents, Opus medium; the main thread for Kobayashi 2007 and for the page checks of the numbers used). The law check got composition laws (finished texture from the support and the oxides, the layer cap, the pair's two functions, phosphorus, a chelated preparation), check 7 (sweeps and read recipes), check 4c (the kernel by acid support, inside its valid range) and a comparison of check 3 with measured ageing.
  - Found on the pages: a subagent's 4.2e-6 for dibenzothiophene's hydrogenation route is 4.2e-8 in the paper. Three papers did not hold what the fetch list said (Kabe 1992: no energies; Topsøe 2007: no type II factor; Stangeland and Kittrell 1972: nothing on the kernel's parameters).
  - Not agreeing with measurements, stated in the review: the end of a run (the model's sulfur activity outlives its metals' activity ten times; 23 measured runs end them together).
- 2026-12-11: the third set of four papers read (the main thread: Vanrysselberghe and Froment 1996 and Egorova and Prins' tables; two subagents, Opus medium: the Prins pair and Yao 2012). Check 1 now tests other forms of the hydrogen and hydrogen sulfide terms on the pilot's sixteen points, and calibration 1 tests them on Ma's own rows. The law is unchanged: two forms repair the pressure row, none does better overall, and the data disagree on which (review, check 1 and section 8.2). The review's claim that the 1996 paper would settle the gap above 10 MPa was wrong.
- 2026-12-11: after the owner's remark on dissolved hydrogen, the sulfur law tested in dissolved-concentration terms (order 0.25 in dissolved hydrogen, hydrogen sulfide relative to hydrogen): it repairs the pilot's pressure row to 30 MPa and fits the residue points better; the whole law check was run on it (`LAW_FORM=conc`) and other results move by under 6 %. Plan decisions T5 (rewritten) and T13 take it for the build; the script's default and this revision's numbers stay on the earlier form until K0.
- 2026-12-11: on the owner's word the law check's sulfur law is the form in dissolved-concentration terms, and every law-check number in the review, the composition plan and the plan is from a run on it (a subagent, Opus medium, resynced the numbers from the old and new outputs; the main thread checked a sample and settled the sentences it flagged). The coke level now falls with the dissolved hydrogen and rises with temperature (review check 3d). The two solubility papers confirm the correlation's linearity to 25 MPa and its size within 20 % on a gas oil and an atmospheric residue (review 8.3).
  - Found in review after the switch and corrected the same day: one constant of check 1 was left in the old units (the factor for the gas oil with its cuts' resins is 7.2, not 3.1); the coke's cover of the sites was counted against the hydrogen-adjusted level, so less coke did not give more activity.
  - The cost of the switch, stated in the review's check 1: the law gives the pilot's pressure row but only 1.3 and 1.2 for the gas rate's effect, where the paper measures 2.1 and 3.5 and the earlier form gave 2.0 and 1.8. The two powers are K0's joint fit.

## Open items

- The owner's decisions O2 (the reading of "share in and out") and O4 (the build's start; package P0 can run first and waits for nothing).
- Laws to settle in package K0 before their build (plan section 11): the pairs' constants fitted together, the coke level's power in hydrogen, nitrogen on the sulfur reactions, the route shares and the promoter by route, the end of a run against Dautzenberg's measurements, the metals' carriers and the end of a run, macropores and the pore-size effect on life, the bound sulfur's memory between reactors, the kernel's parameters from a design, saturation, the coke level.
- Format numbers to reserve before the first code commit: shape fields 21, state 58, protocol `icheme-43`.
- Not yet read (open access; the page reader was refused): González-Cortés and others 2015 (10.1007/s13203-015-0097-y) and Li and others 2015 (10.1007/s13203-015-0124-z).
