# Designed catalysts and the trickle-bed reactor

Purpose: a catalyst the player designs (particle size and form, support, pore size, metal and additive loading) and a trickle-bed reactor of zones, each loaded with its own catalyst, with quench distributors and thermowells, designed in the process simulator and built in the world. The batch's goal is a working hydrotreating and hydrocracking reactor.

Status: **Planned** (2026-12-11). Research and design only; no mod code. The build waits for the owner's word on the design.

Class (`COLLABORATION.md` section 4): PHYSICS. Lanes when built: flowsheet and control (the sheet unit), equipment (the kind's shape), runtime (the cut unit; hot files `FluidWorldAuthority`, `IslandCoordinator`, `FluidFacts`, `FluidCheckpointCodec`), fluid laws (`science/reaction`, new `science/catalyst` and `science/reactor`), thermo (`MaterialCatalog` for the new records), client.

## Documents

| Document | Holds |
|---|---|
| [CATALYST_REACTOR_REVIEW.md](CATALYST_REACTOR_REVIEW.md) | The research: which links from a catalyst's design to its behaviour are published laws and which are fits, the kinetics and trickle-bed correlations read with their sources, the law check on the bundled cuts, the eleven papers the owner fetched and what each gave |
| [CATALYST_REACTOR_PLAN.md](CATALYST_REACTOR_PLAN.md) | The design: the catalyst's descriptor, pellet and wear, the reaction records and their closure, the reactor's solve, table and cycle, the engine side, the simulator path, the screens, formats, work packages, risks |

Tool: [`tools/catalyst-law/`](../../tools/catalyst-law/README.md) (the law check). In the main checkout's git-ignored `research/2026-12-11-catalyst-trickle-bed/`: the research subagents' notes, the transcriptions of the fetched papers (`papers-*.md`), the papers themselves (`papers/`) and the law check's last output.

## The owner's words

- 2026-12-11, the request (in short): a customizable catalyst (particle size, support type, pore size, metal and additive loading) that covers a crude-to-chemicals refinery and common bulk chemicals; its parameters give reactivity, fouling resistance, selectivity and hydrodynamic behaviour ("Tell me if this is feasible with actual or simulated kinetics"); it fouls at a rate that follows its design and may be regenerated; made in a catalyst shop, no survival element at this stage; "The catalyst is an item with NBT tag. 1 item=100kg". A trickle-bed reactor only for now: pilot to mass production scale; zones of their own height, each with its own catalyst; interstage gas distributors for quench, each with a built-in control valve; "Each reactor section is a cached kinetics & thermo & hydrodynamic simulator without actual holdup. It works as a cutoff with buffered input/output, and in case of multiple reactor sections, share in/out whenever possible. Some lag in output is ok but needs to be designed performance friendly"; a built-in thermowell with customizable measurement locations; "Design in simulator before building in-world like the column. Needs to have a good visual interface"; "Lacking compounds needs to be added"; "perform a in-depth research first and tell me how you will design these 2 systems"; "The goal of this batch of work is successful implementation of hydrotreating & hydrocracking reactor".
- 2026-12-11: "I'll fetch any papers you cannot download".
- 2026-12-11, on O1 (the largest operating pressure, 10 or 20 MPa above ambient): "Yes, 20 MPa".
- 2026-12-11, on the papers still marked recalled: "why so much recalled papers?", then "I'll fetch them". The eleven papers arrived the same day.

## History

- 2026-12-11: research and design. Five subagents (Opus, medium): kinetics constants, catalyst structure and deactivation, trickle-bed hydrodynamics, a coverage catalogue, a code survey. The law check `tools/catalyst-law/law.mjs` written and run on the bundled cuts. Review and plan written. Decisions T1 to T11 taken by the main thread (plan section 2.2); O1 to O4 put to the owner (plan section 2.1). No Gradle run; no code.

- 2026-12-11: O1 decided by the owner, 20 MPa. Plan section 12.1 written: what the limit touches in the code (read by the main thread), the boiler drum keeps its own top because its steam table ends at 133 bar, the thermo check runs before the limits move. No code.

- 2026-12-11: the eleven fetched papers read (four subagents, Opus medium, for ten; the main thread for Stangeland 1974 and the constants pages of Korsten and Hoffmann 1996). The law check built again on them; review revision 2, plan revision 2. No Gradle run; no code. What changed:
  - Korsten and Hoffmann's printed constants differ from the reproduction's and belong to a model with a slow gas-liquid transfer; the sulfur law is now fitted on measured points (decision T12).
  - Ma 1994's absolute constants give the sulfur classes and predict Korsten and Hoffmann's pilot within a factor 1.21. Diesel: 17 mg/kg at 345 °C with a well loaded modern catalyst, against the plant's 8 to 14 at 335 to 355 °C.
  - Three sulfur classes for distillates and a bound class for residues: five new tags instead of four, the bound class's carrier open (decision T3).
  - Read hindrance law and deposit density: the catalysts' metal capacities are close to practice with no fill factor. The absolute lives are not settled: no picture of the metals' carriers meets both the one measured plant life and Newson's model.
  - Stangeland's kernel runs on the twelve cuts; Mohanty's printed set reproduces a plant's slate within 5 wt%.
  - Larachi's pressure drop form corrected (the thesis copy was wrong).

## Open items

- The owner's decisions O2 (the reading of "share in and out") and O4 (the build's start; package P0 can run first and waits for nothing).
- Laws to settle in package K0 before their build (plan section 11): the hydrogen order above 10 MPa, the type II factor, the metals' carriers and the end of a run, macropores and the pore-size effect on life, the bound sulfur's memory between reactors, the kernel's parameters from a design, saturation, the coke level.
- Format numbers to reserve before the first code commit: shape fields 21, state 58, protocol `icheme-43`.
- Papers that would settle open fits, checked on Crossref, not yet fetched (review 8.1): Vanrysselberghe and Froment 1996 (10.1021/ie960099b) first; then, known by their titles only, Egorova and Prins 2004 (10.1016/j.jcat.2004.05.002), Niquille-Röthlisberger and Prins 2006 (10.1016/j.jcat.2006.06.009), Yao and others 2012 (10.1039/c2cy20042b).
