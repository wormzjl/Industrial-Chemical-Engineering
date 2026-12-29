# The hydroprocessing units against real practice (plan)

2026-12-28. **Status: scope approved, design not made, nothing built.** Owner, 2026-12-28, to the audit of the three units against real
practice: "Add them" — the reactor and flow-scheme corrections join the package that starts when the test world passes. It does not start before,
and it changes nothing of the test world's present proof.

Marks: **[S]** read in the units' sheets and plan (`documentation/2026-12-23-test-world-hydroprocessing/`, `HydroUnit`, `HydroResidueUnit`,
`HydroCrackerUnit` at the plant branch's bfbfb83b7); **[P]** real practice as the main thread knows it, **not yet sourced**: step 0 names an open,
redistributable source for each figure before anything is sized; **[D]** design direction, not sized.

## 1. What the audit found

| # | As built [S] | Real practice [P] | Where it is cured |
|---|---|---|---|
| 1 | The purge valve holds the separator from above; the make-up is a flow program with a pressure trim | The separator's pressure controller works the make-up; the purge is on flow | `ABSORBER_GAS_SIDE_PLAN.md` |
| 2 | The "relief" is a pressure valve to fuel gas 0.5 bar over the set (U-300: 46.5 and 47 bar) | A safety valve stands at the design pressure, some 10 % over the working one, and does not lift in normal running | with 1, section 3 below |
| 3 | The loop absorber holds a pressure of its own | It floats on the loop | `ABSORBER_GAS_SIDE_PLAN.md` |
| 4 | Each quench is a share of the gas flow | Each quench valve holds the inlet temperature of the bed under it | after 6: it needs the gas |
| 5 | Beds alarm at 420 °C and stop the oil at 490 °C; no emergency depressuring | Reactors are designed for some 450 to 480 °C; a runaway is depressured | the limits here; depressuring stays its own package (owner, 2026-11-24) |
| 6 | U-400's largest bed rise 52 K, R-501's 49 to 52 K; 65 % and 55 % of the gas goes in as quench; U-400's space velocity 0.47 /h | Some 15 to 30 K a bed; quench the smaller part of the gas; residue units 0.2 to 0.3 /h | this plan |
| 7 | U-500: D-501's oil is let down to 2 bar and 250 °C, pumped back to 155 bar, and all of it goes to R-502; 11.7 of 26.4 kg/s leaves as unconverted oil | Both stages' oil goes to one fractionator; its bottoms feed the second stage; the unconverted oil goes round, with a small bleed | this plan |
| 8 | U-400: one steam flash drum (D-405, 1.6 bar) is the product section; one reactor vessel holds 21 m of beds | A stripper and a fractionator; several reactors in series | this plan |

Minor, decided in step 0 whether they are built: oil and hydrogen heated apart and meeting in the reactor; piston recycle compressors on U-400 and
U-500; T-501 without side strippers or pumparounds. Left as they are, on purpose: the start within 6,000 ticks, loops built charged, catalyst
loaded presulfided, heaters on one set (owner, 2026-12-02).

## 2. Design directions [D]

**U-400, the reactor section.** More catalyst for the same oil (toward 0.3 /h), in more and shorter beds so that none rises more than the limit step 0
sources, and a recycle large enough that the quench is the smaller part of the gas with a reserve for its temperature loops. Whether that is a second
vessel in series or a larger one is step 0's, by the mod's own vessel limits. The inlet then stands warmer; the exchangers, the air cooler, K-401 and
the make-up train are sized again. R-501 gets the same treatment.

**U-400, the product section.** D-405 becomes a steam stripper column, or a fractionator if the distillate (4.1 kg/s) is worth cutting: step 0 states
both with their products.

**U-500, the scheme.** D-501's and D-503's oil both go to the low-pressure section and T-501. T-501's bottoms feed R-502 on P-502; a bleed leaves. D-502
as an interstage flash and the pumping of the whole oil go. R-502 then takes only unconverted oil, free of ammonia and hydrogen sulfide, and is sized
for the conversion per pass and the recycle that follows from it. **One common gas loop (owner, 2026-12-28: "Common gas loop for U-500"):**
both reactors on one recycle compressor, one cold separator's gas, one loop absorber, one purge and one make-up; K-502, the bleed valve from
D-503 to K-501's suction and the second loop's pressure control go. Step 0 sizes the one compressor for both reactors' gas and quench and
states where each stage's effluent joins the common separator train.

**Limits and relief.** The bed alarm and the oil's stop come down to what step 0 sources for a reactor's design temperature. The relief stands at the
loop's design pressure; a pressure vent, if one is kept, is a high override of the make-up's controller and is named a vent.

## 3. What it touches

`testworld/HydroUnitSheets`, `HydroResidueUnit`, `HydroCrackerUnit`, `HydroResidueRig`, `HydroCrackerRig`, `HydroUnitRig`, `HydroControls`,
`UnitPermissives`; the stored sheets `u400.case` and `u500.case`; the reviews of `src/fluidGameTest` (tags and marks of new equipment); the stored
numbers of `HydroResidueUnitTest`, `HydroCrackerUnitTest`, `HydroReactorWorldTest`, `HydroLoopWorldTest`; the layout golden; the world's plot (more
equipment); the guide's and the tutorial's lines that name these units. No engine law is expected to change: a unit that does not come up is an
engine or control fault and is cured there.

## 4. Order in the package

0. **Design basis.** Each [P] figure with its source. Each unit's sheet sized in the process simulator, fresh and at 1,000 catalyst hours: bed rises,
   quench shares, hydrogen balance, products. The choices above ruled, each open to the owner's veto. No rig is touched before this is read.
1. The absorber's gas side and the make-up on pressure (`ABSORBER_GAS_SIDE_PLAN.md`), with the relief at the design pressure.
2. U-400's reactor section; then its quench on bed temperature.
3. U-400's product column.
4. U-500's scheme; R-501's beds and quench.
5. The rigs, the stored cases and the reviews made again; each unit alone once, then the joined world once.

## 5. Rules that bind it

No start-up sequence: every unit is built with its running sets and controls on and comes up by itself within 6,000 ticks. Equipment only
simulates what is set up. It works however a player builds it: no layout tuned round an engine fault. No maker or grade name. Sources are open and
redistributable, never NIST. One build thread at a time.

## 6. First sizes and the checks of the model (2026-12-29, simulator only; no rig, no catalyst, no record changed)

All *computed* by the process simulator's own units. Scratch: `tmp/r-sizing` (`Chk`, `Iso`, `R400`, `R500`, `Col`).

### 6.1 The gas oil unit of the design basis' section 6 (380 C, 53 bar, 2.66 /h, 2.0 wt% of sulfur)

| | Paper | 1994 catalyst, fresh | at 1,000 h | R-501's catalyst, fresh |
|---|---|---|---|---|
| Sulfur removed | 89 % | 97.4 % | 93.5 % | 99.9 % |
| Heat per mole of sulfur removed | 251 kJ | 259 | 249 | 312 |
| Rise | 20 K | 45 K | 42 K | 55 K |

60 kJ per mole of hydrogen, 4 to 5 moles of hydrogen per mole of sulfur. The rise does not agree, but the paper's 20 K does not carry its own heat: 23.6 mol/s of sulfur at 251 kJ is 5.9 MW, some 40 K on its oil and gas.

### 6.2 The two residue checks of section 7

Eight slices with a cooler between, so near one temperature (the first slice still rises 25 to 60 K). Oil: the test world's residue, its sulfur raised to the source's, 91 to 100 ppm of metals.

| | Source | U-400's catalysts as ordered |
|---|---|---|
| a. 358 C, 143 bar, 0.53 /h, fresh: sulfur removed | 75 to 78 % | 90 % (82 % at 1,000 h) |
| metals removed | 86 % | 67 % |
| hydrogen used, wt% of the feed | 0.75 to 1.0 | **1.77** |
| b. 390 C, 0.17 /h, at 1,000 h: sulfur removed | 93 % | 100 % |
| metals removed | over 90 % | 99.9 % |
| hydrogen used | 1.67 | **2.53** |

58 to 61 kJ per mole of hydrogen in both.

### 6.3 Where it comes from *(read)*

- U-400's desulfurization catalyst is an ordinary one: 15 wt% MoO3, 3.5 wt% NiO, impregnated, trilobes of 1.3 mm, 12 nm pores. The guard and the active grade hold 6 and 10 wt% of molybdenum oxide. None is the shop's most active kind (chelated).
- What sets a design's activity: the metals' share up to one layer (1.6 chelated), the promoter's ratio (best 0.3), the preparation, the surface (pore volume over pore diameter), then pellet size and pores through diffusion.
- A heavier cut reacts slower only in part: the sulfur that resins and asphaltenes hold (`desulfurisation_bound`, fitted on twelve residue points) and the metals' carriers have a size of their own.
- **`saturation` has none**, and its constant is a fit on one light-oil point (13 % of the way at 345 C, 5 MPa, 1.67 /h). The hydrogen of saturation is the excess: 224 of the 280 mol/s in check a go into the oil, desulfurization's own part included.

**Tried in a scratch copy**, saturation's constant alone:

| | As it is | Half | A tenth | Source |
|---|---|---|---|---|
| a. hydrogen, wt% | 1.77 | 1.50 | 1.12 | 0.75 to 1.0 |
| b. hydrogen, wt% | 2.53 | 2.34 | 1.78 | 1.67 |
| Gas oil check at 1,000 h: sulfur, heat | 93.5 %, 249 kJ | - | 93.3 %, 234 kJ | 89 %, 251 kJ |

With a tenth U-400 at 325 C inlet has rises of 28, 14, 10, 8, 7 and 11 K, 78 K in all, and removes 94 % of the sulfur. A diesel's or a cracker feed's saturation was not looked at under it.

### 6.4 U-400: 390 m3 in two vessels of 4.5 m, six beds, 0.31 /h, 138 bar, 887 Nm3/m3, quench 47 % of the gas

On the record as it is. Beds of 6, 3.5, 2 and 2.5, 3.5, 7 m (as ordered: the second 3 m, 382 m3). "Less metal": rings of 4 mm with 3 % MoO3, 0.6 % NiO; trilobes of 2.5 mm with 6 and 0.6 %; trilobes of 1.7 mm with 10 and 2 %.

| | As ordered, fresh | 1,000 h | Less metal, fresh | 1,000 h |
|---|---|---|---|---|
| Inlet | 290 C | 316 C | 320 C | 350 C |
| Largest rise, sum of six | 30, 159 K | 30, 147 K | 30, 148 K | 29, 124 K |
| Hottest outlet | 401 C | 407 C | 417 C | 413 C |
| Sulfur, vanadium, nickel removed | 99.5, 87, 79 % | 98.7, 83, 71 % | 99.9, 97, 95 % | 96.9, 76, 59 % |
| The three heaviest cuts (from 595 C) turned over | 11 % | 13 % | 23 % | 17 % |

No catalyst meets the ruled 70 to 110 K in all: the heat has to come down first. A lighter catalyst still (2 to 4 % MoO3) runs at 350 C fresh, but at 1,000 h removes 65 % of the sulfur: with few sites the hydrogen no longer clears its coke.

**Product section.** The stripper did not solve in any of some 30 settings: the column model ends on a tray whose liquid and vapour are one fluid. One fractionator with a fired heater ahead of it solves at about 40 % of neighbouring settings, in no pattern. Without the three heaviest cuts
it solved in 6 of 6. It is the column solver's start on a feed with a heavy end, not the design. Where it solves (360 C, 24 trays, reflux 4, 70 mol/s of steam): naphtha 1.6, gas oil 2.4, fuel oil 27.5 kg/s.

### 6.5 U-500 on one loop

26.4 kg/s of gas oil. One compressor of 3,020 mol/s from 130.4 to 142 bar (960 kW), one cold separator, one absorber, one purge.

| | Fresh | 1,000 h |
|---|---|---|
| R-501, 3.5 m, beds 1.8, 2, 2, 6 m: inlet, largest rise, nitrogen left | 318 C, 37 K, 11 ppm | 335 C, 34 K, 10 ppm |
| R-502, 3.5 m, beds 3, 3, 3.5, 4 m: oil inlet, largest rise, turned a pass | 388 C, 8 K, 36 % | 398 C, 4 K, 19 % |
| Oil round R-502, over the feed | 1.51 | 1.46 |
| Bleed, over the feed | 3.0 % | 6.7 % (not closed in on 2.5) |

- R-501's upper two beds hold the 1994 catalyst, the lower two the modern one. With the 1994 one alone 60 ppm of nitrogen is left, and R-502 turns 3 % a pass.
- **The recycle runs away on fixed side draws**: with too little turned a pass T-501's bottoms, and so R-502's feed, grew to 96 and 135 kg/s. Held on a set flow, with the bleed on T-501's level, every sheet closed.
- R-502 on aged catalyst wants more than 398 C at its inlet and has 18 K to its alarm: more catalyst is to be sized.

### 6.6 Proposal: saturation diffuses like every other reaction (withdrawn 2026-12-29: it does not cure the heat)

**The proposal's numbers were wrong.** The hand calculation below gave a diesel's cuts 0.19 to 0.38 of the pellet. The law tool with the term in it *(computed, `tools/catalyst-law/law.mjs`, change kept in `tmp/unbuilt/saturation-pores.patch`)* gives 0.998:
saturation is slow (13 % in 0.6 h), so the molecules reach the whole pellet. The Thiele modulus is 0.08, where the hand calculation had 2.6 to 5.2, most likely a slip of units. The refit moves the constant from 0.2326 to 0.2328 per hour.

| Share of the pellet reached | Each cut as its own molecule (form 1) | Held by resins, 2.6 nm (form 2, all of it) |
|---|---|---|
| Diesel, 345 C | 0.998 | 0.987 |
| Gas oil, 370 C, 12 MPa of hydrogen | 0.98 | 0.91 |
| Residue, 358 C, 12.5 MPa | 0.91 to 0.94 | 0.77 |
| Residue, 390 C | 0.89 to 0.92 | 0.74 |

The trials of 6.3 wanted 0.5 to 0.1 for residue. Hydrogen in check a would fall from 1.77 to about 1.71 wt% with form 1 and to 1.60 at most with form 2 (source: 0.75 to 1.0); in check b from 2.53 to about 2.46 and 2.31 (source: 1.67) *(inferred, a straight line
through the two trials)*.

**Saturation is not all of the misfit** *(inferred from the same line)*. With no saturation at all the checks would still use about 1.05 and 1.70 wt%: they also remove more sulfur than the units did (90 % for 75 to 78, and 100 % for 93).

**What could slow it on residue** *(candidates, none checked)*: nitrogen, resins and asphaltenes held on the hydrogenation sites, which the model counts for cracking but not here; the first order in hydrogen, fitted at 5 MPa and used at 12.5; the capacity of the heavy cuts, which is a fit. Each needs a source first.

What follows is the proposal as it was written; its table of rates does not hold, its table of the equilibrium does.


**What is wrong** *(read)*. The record `saturation` says `"size": "own"`, as the sulfur and nitrogen records do. Their rates go through the pellet's pores: `BedKinetics.constant` takes the molecule's size, the oil's viscosity and the pellet, and slows the rate by the
share of the pellet it reaches. The march of `BedSolve` (lines 1099 to 1108) does not do it for saturation: every cut saturates at the full rate, whatever its size, the pellet's or the oil's viscosity. Its constant, a fit on one light-oil point, hides the diffusion of that oil.

**The form.** No new law, no factor, no switch: saturation takes the same `BedKinetics.constant` as the sulfur and nitrogen classes, with the size its record states.
1. *Own size* (the record as it stands): each cut diffuses as its own molecule.
2. *And bound* (only if 1 does not meet the residue points): the share of a cut's aromatics that its resins and asphaltenes hold diffuses as a resin, 2.63 nm, with the holders `desulfurisation_bound` names. It needs a `bound` part in the saturation record.

The constant is fitted again on the point it rests on: 13 % of the way at 345 C, 5 MPa and 1.67 /h on the reference catalyst.

**What it should give** *(computed by hand from the code's formulas; the oils' viscosities are taken, 0.15 to 0.3 mPa s for the diesel and 0.8 to 1.5 for the residue; no run)*

| | Diesel | Residue's cuts, own size | Held by resins |
|---|---|---|---|
| Reach of the pellet (effectiveness), diesel point | 0.19 to 0.38 | | |
| Constant without diffusion, over today's | 2.7 to 5.2 | | |
| Rate at 358 C, 143 bar over today's | 1 at its point | 0.19 to 0.39 | 0.13 to 0.18 |

The scratch trial of 6.3 wanted between a half and a tenth. So the residue slows by itself, the diesel's point stays, and a larger pellet or a narrower pore slows saturation too, which today it does not.

**Is saturation reversible?** Half *(read)*. It goes toward an equilibrium that falls with temperature, but only upward: `max(0, equilibrium - held)`. Oil that comes hotter than its equilibrium keeps its hydrogen; nothing gives it back. The equilibrium share, for hydrogen at 88 %:

| | 345 C | 390 C | 420 C |
|---|---|---|---|
| 50 bar | 0.86 | 0.55 | 0.31 |
| 138 bar | 0.98 | 0.90 | 0.78 |

A reverse rate is the same expression without the `max`: the heat and the hydrogen change sign with it. It matters where an oil saturated in a cool bed enters a hot one at low pressure: a diesel unit over some 380 C at 50 bar. U-300's hottest well is 319 C, and at 138 bar no cut of U-400 or U-500 comes near
the limit. The cycle's books (`BedCycle` 499 to 503), the table's target and the hydrogen's shortage rule are all written for a one-way step. *Proposed:* its own item, after this one.

**What it moves.** Every reactor with the record: U-300, R-501, R-502, U-400 and any player's.

| | Today, hydrogen used at rest *(computed on the sheets)* | Expected |
|---|---|---|
| U-400 as ordered | 290 mol/s, six rises 159 K in all | less by about a third to a half; with it the rises, so the inlet goes up |
| R-501 | 181 to 187 mol/s | less; gas oil, so nearer the diesel |
| R-502 | 107 mol/s | less on its tungsten catalyst; its cracking stands |
| U-300 | in its stored case | by the pellet's and the oil's distance from the fit point only |

Tests that hold a number of it: `CatalystLawFixtureTest` and `BedFixtureTest` with `tools/catalyst-law/law.mjs` and its fixture (the law check gets the same term), `BedSolveAnchorsTest`, `BedShiftTest`, `FixedPlugTest`, `CatalyticRecordTest`, `HydroReactorWorldTest`, `HydroLoopWorldTest`,
the three units' tests, and the stored cases u300 to u700. No saved format changes: a table is solved again on the record's new revision.

**Order when Gradle is back:** the form and the refit in a scratch copy; checks a and b of 6.2 and the gas oil unit of 6.1 on it; form 2 only if hydrogen stays over 1.0 or 1.67 wt%; then the four units' figures. Then the owner.

**The metals.** In check a the ordered load removes 67 % and the lighter one 59 %, at the same temperature: the 97 % of vanadium in 6.4 came with a 30 K hotter inlet, not with the rings. U-400's first beds already hold demetallization grades: rings of 3 mm with 20 nm pores and a third of
large pores, then 16 nm trilobes, 9 of 24 m. *Proposed:* keep them; look again once the heat allows the ruled inlet.

### 6.7 The product columns that do not solve: the two smallest cases (for the column thread)

Scratch class: `tmp/r-sizing/Col.java` (package `com.wormzjl.icheme.testworld`; `bash tmp/r-sizing/res.sh Col "makeup=345;frac=0" "<settings>"`). The column is the simulator's `column` unit, steam at 300 C under the last tray, condenser at 45 C, a tray's drop 7 mbar. The feed is both of U-400's oils, 31.5 kg/s:

| mol/s | | mol/s | | mol/s | |
|---|---|---|---|---|---|
| Hydrogen | 1.048 | crude_pc01 | 0.614 | crude_pc08 | 17.06 |
| Hydrogen sulfide | 0.325 | crude_pc02 | 0.925 | crude_pc09 | 12.82 |
| Methane, ethane, propane | 0.094, 0.116, 0.177 | crude_pc03 | 0.867 | crude_pc10 | 6.434 |
| N-butane, n-pentane | 0.204, 0.515 | crude_pc04 | 0.843 | crude_pc11 | 3.011 |
| Ammonia, water | 0.061, 0.035 | crude_pc05 | 1.234 | crude_pc12 | 1.623 |
| Carbon monoxide | 0.004 | crude_pc06, pc07 | 14.79, 19.13 | | |

| | S: a stripper | F: a fractionator |
|---|---|---|
| Fails | feed 311 C at 3.3 bar; 8 trays, feed on 3, top 3 bar, reflux 1, steam 60 mol/s, no draw (`frac=0;sn=8;sf=3`) | feed 360 C at 3.3 bar; 24 trays, feed on 20, top 1.6 bar, **reflux 2**, steam 70 mol/s, no draw (`one=1;th=360;tcold=360;gasoil=0;fr=2`) |
| Message | "The fresh V3 acceptance audit rejected the converged candidate" | "Stage continuation stalled at 4 stages after 4 Newton iterations; maximum scaled residual 3.43: a point that sank below its support floor left the Newton system singular" |
| Where it ends | Newton converges (residuals under 1e-13) on a tray 2 whose liquid and vapour are one fluid, a trivial root; the flash finds 0.8 to 2.5 % vapour there. The condenser's check fails too | in the first step of the stage ladder, not on the 24 trays |
| Solves beside it | none of the stripper's own. The nearest: 24 trays, feed on 20, top 1.6 bar, feed 360 C, reflux 2, steam 70 (`frac=0;sn=24;sf=20;sp=1.6;th=360;tcold=360;ss=70;sr=2`) | the same at **reflux 4** (`one=1;th=360;tcold=360;gasoil=0;fr=4`) |

The first solving case of S has the settings F fails on. The two differ in the pressure the class gives the feed ahead of the tray (1.9 and 3.3 bar), and so in its flash: an answer that hangs on so little is a start's, not a column's. Without crude_pc10 to pc12 the fractionator solved in 6 of 6 neighbours, with them in 3 of 6.
The cause is not established.

### 6.8 U-500's sheet and rig on one loop: written, not run

`HydroCrackerSheet` and `HydroCrackerLoopRig` compile; nothing uses them, so the game and every test of U-500 are as before. The old rig's readings and reports move over with the swap.

- **The bleed and T-501's level.** A column publishes no level: its bottoms outlet gives what it makes by the level it holds *(read, `ColumnOperation.giveRate`)*. So the bleed's valve holds the pressure of P-502's suction line and passes what P-502 leaves, and the outlet itself keeps the level.
- **P-502** takes its set flow, 1.5 times the feed, but at most 98 % of what T-501 makes (`HydroControls.Takes`). It starts at 30 % of its set and stops at 15 %. Without this it would empty its suction line while the column still makes little, as at every start.
- **The gas:** K-501's discharge goes whole toward R-502; R-501's gas is behind a flow valve and both quenches come off it.
- **D-504's low-low level** shuts XV-504 on its oil and XV-503 on H-503's fuel.
- **T-501 stands on a skirt of 10 m:** P-502 asks some 6 m *(computed from the old pump's 3.8 m at half the flow)*.

To do once the simulator may run, in this order: the sheet settled fresh and at 1,000 h; R-502's catalyst (350 m3 is a hand estimate; bleed 2.5 to 3 % at 398 C at most); Size all; the thermowells' temperatures for the quench loops; E-501's bypass share; the rig laid (its places are for the old sizes: A-501
and R-502 grow); then `HydroCrackerUnit`, the hydrogen, sour water and treating lines, the reviews and the stored case go over to it.

### 6.9 Open: saturation goes one way only

Oil hotter than its equilibrium keeps its hydrogen. The reverse rate is not built in this batch (ruled 2026-12-29). It matters where an oil saturated in a cool bed enters a hot one at low pressure, a diesel unit over some 380 C at 50 bar: the equilibrium share there is 0.55 at 390 C and 0.31 at 420 C, against 0.86 at 345 C. At 138 bar it is 0.98, 0.90 and 0.78.
A second point *(read)*: the rate is taken per volume of bed and shared over the catalyst by the pellet's own bulk density, so a light, wide-pored grade saturates as much per cubic metre as a dense one at equal sites. The sulfur and nitrogen rates count kilograms.

### 6.10 Proposal: what holds back saturation on a heavy oil (built: 6.11)

**The three candidates.**

| | In the code *(read)* | Verdict |
|---|---|---|
| a. Nitrogen on the hydrogenation sites | Saturation has no such term. Only cracking has one (`RateTerms.nitrogenInhibition`), in the same form | Real, printed in the literature; cures check a, not check b |
| b. The sulfur step's hydrogen counted twice | What sulfur's hydrogen leaves on the oil goes on `hydrogen_taken`, which the next zone's saturation starts from. Only inside one zone the two do not see each other | Small; not pursued |
| c. Which rings saturate | Every aromatic carbon of a cut saturates at one rate | Real: the last ring of a system is slower by more than ten times. With a it cures check b too |

**Source** for both: Girgis and Gates, Ind. Eng. Chem. Res. 30 (1991) 2021, a review; the paper is in the catalyst batch's folder. Its two laws:
- *Sites* (page 2046, Lo 1981; naphthalene over nickel-molybdenum, 350 C, 35 atm): `k / (1 + 2.7 C_aromatics + 1000 C_nitrogen + 400 C_ammonia)`, in L/mol of liquid. The three constants were read on the page.
- *Rings* (page 2025, Sapre and Gates 1981; cobalt-molybdenum, 325 C, 75 atm): naphthalene to tetralin 5.78e-5 L/(g s), tetralin onward 1.8e-6 together, 0.031 of it; benzene is at 0.049. The constants come from the batch's notes of the figures; the text says "an order of magnitude".

**The form.** One rate for every oil, in the record: the site term above, and two steps in a row. The first 0.4 of a cut's capacity (naphthalene's 2 of 5 moles of hydrogen) saturates at the full rate, the rest at 0.031 of it once the first is done. No new tag and no saved field: the share held says which step a cut is at.
The one fitted constant stays on its one point (13 % at 345 C, 5 MPa, 1.67 /h) and goes from 0.233 to 5.74 per hour. The pores' step of `tmp/unbuilt/saturation-pores.patch` goes in with it; it was not in this trial, and at the higher constant it may count for more.

**Numbers** *(computed with a scratch copy of the law tool: one temperature, the whole bed; the simulator's own runs of 6.2 gave 1.77 and 2.53 for today's a and b)*. All hydrogen, wt% of the oil:

| | Today | Sites alone | Rings alone | Both | Source |
|---|---|---|---|---|---|
| a. residue, 358 C, 0.53 /h | 1.89 | 0.93 | 1.39 | **0.91** | 0.75 to 1.0 |
| b. residue, 390 C, 0.17 /h | 2.28 | 2.25 | 1.63 | **1.52** | 1.67 |
| U-400 near its ruled point, 400 C, 0.32 /h | 2.20 | 2.20 | 1.59 | 1.50 | |
| Gas oil unit, 380 C, 53 bar | 0.45 | 0.40 | 0.45 | 0.41 | within a fifth of today's, which met the 251 kJ |
| R-501 | 1.67 | 1.75 | 1.10 | 1.10 | |
| R-502, 10 ppm of nitrogen | 1.25 | 1.58 | 0.91 | 0.97 | |
| U-300 | 0.26 | 0.45 | 0.25 | **0.36** | |

Neither residue point was used in any fit; both land inside the fifth that was asked.

**What it does to the units.** U-400, R-501 and R-502 use a third, a third and a fifth less hydrogen and give so much less heat. **U-300 uses some 40 % more**: once its little nitrogen is gone the sites are free. Its rises, its quench and its make-up are to be looked at again.

**How firm it is.**
- The paper says itself that quantitative agreement between laboratories is lacking. Ho 1984 gives constants a thousand times weaker (0.9 and 0.085 L/mol): with them check a stays at 1.31. The form is sound, the size of Lo's constant is one laboratory's.
- With 710 instead of 1000 (indole, the same page) a and b move by 0.03 at most; with the ring ratio at 0.049, by 0.1.
- The site constants have no temperature in the source. The 0.4 takes naphthalene for every aromatic; three rings (0.57) give b 1.74.
- Check b was run with 0.6 of the sites left at 1,000 h, taken, not computed. The model still strips a residue of nearly all its nitrogen at b; no source was at hand for that.

**Cost.** One division per march call and the ammonia dissolved in the oil, which needs its solubility (hydrogen sulfide's was taken here). A change of the record `saturation` to revision 2 with new fields; every table with it is solved again. The law tool, its fixture and the tests named in 6.6 move.

*Proposed:* build both together with the pores' step. The other way is to keep the model, size U-400 on it and state its heat as an open fault.

### 6.11 Built: saturation, revision 2

**The expression** (`BedKinetics.saturation`, `BedSolve`'s march, `law.mjs satRate`). With `y` the share of a cut's capacity held and `eq` the equilibrium's:

`dy/dt = a(k) max(0, min(eq, 0.4) - y) + a(0.031 k) max(0, eq - y)`

- `k` is the record's constant on the zone's temperature, dissolved hydrogen and hydrogenation function, times `1 / (1 + aromatics + K (N + 0.4 A))`. That is `RateTerms.nitrogenInhibition`, cracking's own term, with one argument more for what else holds the sites (none for cracking).
- `a(k)` is `k` through the pellet's pores with the cut's own molecule; each step diffuses at its own constant.
- The rate is one expression and has no jump at 0.4: there only its slope changes. No step runs back (open item, 6.9).
- Every number is a field of the record: `nitrogen_constant`, and in `saturation` `first_step_share`, `later_steps_rate`, `ammonia_weight`, `aromatics_constant`. Sources stand in the record.
- `BedBands` asks a new table when the nitrogen at the inlet moves what is left of these sites by 5 %, as it did for cracking (`BedBands.sites`).

**The march and the table.** A march at a tolerance a hundred times finer (1e-6 for 1e-4: 133,039 steps for 13,578 on checks a and b together) moves the hydrogen by less than 1e-5 of itself and no reading in its first four digits *(measured)*. The table has no grid in the share held: it stores each zone's extent, and the next zone starts from the oil's own `hydrogen_taken` *(read)*.

**Ammonia: cracking's way against Lo's.** Lo's 400 is for ammonia dissolved in the oil. The cracking term counts all of it, the gas's too. In the law tool, all hydrogen in wt%: check a 0.91 against 0.89; check b **1.37 against 1.54**, 11 % less. That is more than the tenth named in the ruling, and it is built cracking's way as ruled. With no ammonia at all b is 1.56.

**The constant** is solved in the law tool on its one point, with the nitrogen leaving beside it: 7.49 per hour on free sites, before diffusion (0.233 as it acted before).

**Checks** *(measured on the simulator)*:

| | Before | Now | Source |
|---|---|---|---|
| a. residue, 358 C, 143 bar, 0.53 /h, hydrogen | 1.77 wt% | **1.06** | 0.75 to 1.0 |
| b. residue, 390 C, 0.17 /h, 1,000 h, hydrogen | 2.53 wt% | **1.65** | 1.67 |
| a / b sulfur removed | | 88.6 / 100.0 % | |
| a / b metals removed | | 63.9 / 99.7 % | |
| a / b nitrogen removed | | 69 / 99.9 % | see below |
| Gas oil unit, 1,000 h, sulfur removed | 93.5 % | 93.5 % | |
| Gas oil unit, heat per mole of sulfur | 249 kJ | **246 kJ** | 251 kJ |

Point a on catalyst 1,000 h old gives 0.93 wt%. The simulator's beds warm as they react, the law tool's do not: hence 1.65 here and 1.37 there.

**The units** *(measured on the simulator, at their old settings but for U-300's make-up)*:

| | Before | Now |
|---|---|---|
| U-300 hydrogen reacted, fresh / a year old | 17 / about 13.6 mol/s (make-up less purge and dissolved gas) | 22.2 / 17.1 mol/s |
| U-300 rises, fresh | 8.6 and 4.3 K | 10.6 and 6.2 K |
| U-300 product sulfur, fresh / a year old | 0.03 / 0.7 ppm | 0.02 / 0.56 ppm |
| R-401 (the unit that stands), first bed's rise | 38.4 K | 18.4 K |
| R-501 (the unit that stands), first bed's rise | 48.8 K | 33.9 K |

The sheets of U-400 and U-500 that stand do not hold on this model: U-400 runs colder and removes less, and U-500's column asks more side draw than there is oil. Both are replaced next (6.5, 6.8); until then their unit tests and stored cases fail.

**Moved references.** The fixture: `saturation/plug` hydrogen 2.538 to 2.159 mol/kg, `plugOffReference` 2.475 to 2.176 (bound 1e-9), and the new cases `sites` and `rates`; no other number of the fixture moved. The tutorial card's `pore_life.json` is recorded again: the pore's core at 500 h 6.629 to 6.640 nm, the end states the same (plugged at 13,000 h; bound 1e-9).

**The gaps to the published units, as they stand** (the owner, 2026-12-29: "every crude is different so it's normal that they are different"). The units are checks of size, not targets: no constant was
tuned and no term added to close a gap.
- Hydrogen: a 1.06 for 0.75 to 1.0 wt%, b 1.65 for 1.67.
- Sulfur: a loses 88.6 % for 75 to 78, b 100 for 93. Metals: a loses 63.9 % for 86, b 99.7 for over 90. Recorded, not chased.
- Between laboratories the site constants differ a thousand times (Lo 1981 against Ho 1984), and the source itself says that agreement in numbers is lacking.

**What the physics does not force:**
- Lo's constant is one laboratory's. Ho 1984 gives a thousand times less; check a then stands at 1.31 in the law tool.
- The site constants have no temperature.
- Naphthalene's 0.4 stands for every aromatic; three rings (0.57) give b 1.74 in the law tool.
- The aged state at check b, 1,000 h of the model's own wear, is taken.
- The model takes 69 % and 99.9 % of a residue's nitrogen at a and b. The catalyst batch's notes hold no figure for these two points. The nearest *(read off Alvarez and Ancheyta's figure 5, in `law.mjs`)*: a residue of 5,960 ppm at 98 bar and 0.25 /h loses 43 % at 380 C and 63 % at 400 C. At b the model may take too much.

### 6.12 U-300 on revision 2

Make-up 31.3 mol/s fresh and 26.1 at a year old (26.04 and 22.6 before): what reacts, 6.5 mol/s dissolved in the oil, and 1 % of the recycle for the purge. The recycle, the inlet (335 C), the beds and the quench sets stay.

| | Before | Now |
|---|---|---|
| E-303 | 7 m tubes | 6 m |
| A-301 | 3.5 x 7 m, 1 path, 3 rows | 2 x 4 m, 3 paths, 4 rows |
| A-302, A-303 | 1.5 x 3 m, 2 rows; 2 x 4 m, 1 row | 1.5 x 3 m, 3 rows, both |
| Line `make-up 1` | 50 mm | 75 mm |

Every size is green but the condenser's, which is the smallest shell there is. At a year old E-302 is green again.

**In the game alone** *(measured, `review-hydro-diesel`)*: it comes up by itself, its last product at tick 3,757 of 6,000 allowed; four outages of 600 ticks are ridden through with no network held; the hottest thermowell is 326 C on the way up and 320 C at rest (alarm 416 C). Mass closes to 1.2e-4 of the feed.
**The wash water's outage:** P-302's drive stops 101 ticks after the header is shut and starts again after it opens. The box stops it on a *low* suction reading (1.0 bar). A *lost* reading came only at tick 500, before the pump had run; so the drive's stop on a lost signal is still shown by the direct test alone.

**Which outage loses the signal** *(read, `PhysicalRegistry.pipeReading`, `Sensor.read`; not run)*. None of a supply's: a pressure is read on every pipe its network has solved once, with flow
or without, so a shut header reads low, not lost. The reading is gone only where the network has no solved interval yet with that pipe in it (what tick 500 showed), or where the
meter or its cable is gone. So the run that shows the stop is one that cuts the cable of P-302's suction meter while the pump turns, and puts it back.

U-800's sheet, sizes and stored case follow the three units' make-up; they are made again once, after U-500 and U-400. Until then `HydrogenUnitTest` fails in three of its tests.

### 6.13 U-500's sheet on one loop settles; and a finding: the resins of a cracked cut do not crack (ruled 13:00: option A, as built below)

**The sheet** *(measured on the simulator, revision 2; `HydroCrackerSheet`)*. The fresh sheet is steady; the one at 1,000 h has closed in its amounts, not yet in its contents.

| | Fresh | 1,000 h |
|---|---|---|
| R-501, 3.5 m, beds 1.8, 2, 2, 6 m: oil inlet | 345 C | 355 C |
| rises, sum | 26, 9, 14, 9; 58 K | 26, 8, 13, 10; 56 K |
| sulfur and nitrogen left | 17 and 14 ppm | 18 and 14 ppm |
| R-502, 4 m, beds 4, 4.5, 5, 5 m (232 m3): bed inlet | 354 C | 394 C |
| rises, sum | 6, 7, 9, 10; 33 K | 6, 7, 8, 8; 29 K |
| turned a pass | 31 % | 36 % |
| Oil round R-502, over the feed | 1.52 | 1.5 |
| Bleed, over the feed | 2.7 % | 2.8 % |
| Make-up | 281 mol/s | about 279 |

**The finding.** Hydrocracking hands a cracked kilogram's tags to its product cuts by mass *(read, `BedCycle.crack`)*. For `resins` that means the resin outlives its own molecule: on the fresh sheet a kilogram of the light naphtha cut `crude_pc01` holds 1.4 kg of resins, more than itself *(measured)*. Nothing in the unit takes resins away but the bleed, so the recycle oil comes to 17 % of resins (6.9 kg/s of them) on a feed that brings about 0.2 kg/s.

**What it costs.** Resins make coke (`CokeLaw.precursors`). R-502 alone, at 1,000 h, one inlet of 388 C *(measured)*: 32 % turned a pass as it is; **61 %** with 0.03 of those resins. Fresh, both turn 69 %. So some 2.4 times of R-502's catalyst is there for resins that a real reactor would have cracked: about 100 m3 would do for 232.

**What the physics says.** `resins` is a share of the cut's own mass: heavy polar molecules. A molecule that cracks into naphtha is naphtha. Real recycle oil does gather heavy aromatics, at parts per million to tenths of a percent, and a bleed of a few percent is there for them.

| Option | Law | U-500 | Others |
|---|---|---|---|
| **A** (proposed) | On the acid sites a cracked kilogram's resins crack with it: the products hold none, the cut's mass is unchanged. `asphaltenes` and the metals bound in them stay on the cut that cracked; their own records take them | R-502 at about 100 m3; the sheet closes in fewer passes | U-400 turns 5 % of its cuts, R-501 2 %: small. Every player's hydrocracker lives longer with a recycle |
| B | Resins stay on the heavy cut, as they do in thermal cracking | the same pile-up, no resins in the products | |
| C | As it is | 232 m3, the pile-up stated as an open fault | none |

A changes no record and no saved field; it moves results of any bed that hydrocracks an oil with resins.

**As built** (option A; `BedCycle.crack`, `BedCycle.crackable`, `BedSolve`'s crackables). Checked with plain Java on two new tests, the three older ones of `BedCycleConservationTest`, and 34 methods of six
other bed test classes, all passing *(measured before the 13:02 order; the Gradle picks are due)*.
- **On the acid sites** the cut's resins crack in the same share as the rest of what can crack, and are resins no more; the cut's mass is as before. Asphaltenes, their cores, coke fines and
  what a coil had already cracked are no part of what cracks there, and stay on the cut; so do the metals bound in the asphaltenes.
- **Every atom:** the tag `resins` is a share of the cut's own mass, so its carbon and hydrogen are in the products already. Sulfur, nitrogen, acids and the free metals of the cracked part follow
  the product cuts by mass, as before. Bound metals stay with the asphaltenes. `BedCycleConservationTest` closes them on a cut of 60 % resins and 30 % asphaltenes.
- **The invariant:** `noCutHoldsMoreResinsAndAsphaltenesThanItself`, 900 cycles of both crackings, cuts of up to 95 % of both, extents to a thousandfold. It holds for cracking alone. Desulfurisation takes
  a cut's sulfur and leaves its resins as they were, so a cut that is nearly all resins and asphaltenes can pass itself by that sulfur: 0.3 % in the one case met. Not changed.
- **By heat the resins stay**, as before: there they have a law of their own (`resin_reaction`, to cores), which a bed does not run.
- **The simplification:** a cut's resins crack as readily as the rest of it. Real recycle oil still gathers heavy aromatics made in the reactor, parts per million to tenths of a per cent; the model makes none, so
  its bleed has less to do than a real one. Open item, not built.
- **Still to measure:** R-502's size and share a pass at 1,000 h, the recycle oil's resins, R-501, and every moved reference.

### 6.14 U-400's sheet with two reactors on revision 2

Written: the two reactors, the gas between them, both quench lines, the hydrogen exchanger ahead of the oil's, the catalysts of section 6.4's lighter form (`HydroCatalysts.GUARD`, `ACTIVE_HDM`, `RESIDUE`).
Its products are still the steam flash: the columns wait for the solver's cure.

| Fresh, whole sheet, steady in 39 passes *(measured, option A in)* | |
|---|---|
| Catalyst | 374 m3 in two vessels of 4.5 m, 0.32 /h; beds 4, 3.2, 4.3 and 2, 3, 7 m |
| Separator | 138 bar |
| Inlet | 356 C |
| Rises | 12, 15, 14 and 19, 12, 12 K; 84 K in all |
| Hottest outlet | 403 C (alarm 425 C) |
| Quench and gas between, of the loop's gas | 38 % |
| Sulfur left in the oil behind R-402 | 78 ppm |
| Hydrogen used | 166 mol/s |
| Purge | 9 mol/s |
| Fuel oil, distillate | 28.4 and 2.4 kg/s |

The case at 1,000 h was running when the order of 13:02 came and was stopped: no figure. Not done: that case, its make-up (170 mol/s is an estimate), Size all, the rig, the stored case.

**The rig with both reactors** (2026-12-29, unbuilt; still in the row, it is turned to its rack in layout step L3).

- R-401, then R-402; the effluent meets E-402 (hydrogen) first, then E-401 with its bypass. Off K-401's discharge: the gas between the reactors behind a metered valve, and a quench line to each reactor.
- One controller a reactor (`HydroControls.quench`). R-402's also works the valve between the reactors: it follows R-401's last bed and holds the top of R-402's first.
- **The override** (ruled 11:07): each valve passes the larger of what its loop asks and what the bottom of the bed under it asks once that is 10 K over its temperature at rest. The gain is the heat balance the loop's
  own lead uses. The hottest bed then stands at 413 C before it is overcooled, 12 K under the alarm.
- P-401 stops on the thermowells of both reactors, and each reactor has its alarm. With R-401's alone, the hottest bed of the unit would not have stopped the oil.

It cannot be built yet: the stored case has no streams of R-402. **To set from the new case and the first run**, all still the old unit's or estimates: `SIZED` and the lines of the new names, `HYDROGEN_STANDS` and `_GONE`,
`BYPASS_AHEAD`, `_OWN`, `_LEAST`, `_MOST`, `FEED_VOLUME`, `RECYCLE_VOLUME`, `COMPRESSOR_KILOWATTS`, `WARM_HYDROGEN`, `FIRST_COKE`, `STEAM_SHARE`, and the beds' temperatures (the sheet's today, not the thermowells').
Whether twice its flow at rest is enough for a quench valve on the way up is for the run.

### 6.15 U-400 with its two product columns, as sized (2026-12-29)

T-402 strips the sulfide and the naphtha out of both oils with steam; its oil gathers in D-405, P-402 sends it through H-402 into T-403, which makes distillate and fuel oil. The steam flash, its air cooler, drum and pumps are gone.

| New *(computed, Size all)* | |
|---|---|
| T-402, T-403 | 3.0 m each, 8 and 24 trays; H-402 7.85 MW; D-405 2.0 x 7 m; P-402 0.15 m, 142 m3/h at 36 m |
| Condensers | 0.75 x 3 m and 1.0 x 3 m |
| Off the green, by name | T-402's reflux pump (the smallest there is), T-403's condenser (over its need), two lines of boiling oil in two runs |

| Moved references | Old | New | Bound |
|---|---|---|---|
| Fuel oil | 28.6 kg/s | 27.05 | 10 % |
| Distillate | 2.36 kg/s | 2.79 | 10 % |
| Naphtha | none | 1.14 kg/s | 10 % |
| Oils, limit 97 % | 96.9 % of the feed | 99.2 % of the feed less the sulfur that left it | the basis changed, not the number |
| U-700: ammonia, sulfide in | 6.410, 6.216 mol/s | 6.445, 6.313 | 0.01 |
| U-700: ammonia left in the water | 46 mg/kg | 51 | 4; the limit is 0.6 of the ruled one |
| U-700: water left over | 0.91 kg/s | 0.96 | 0.02 |
| `ReactorCutTest`: the inlets of a bed at rest, over its outlet (moved with the drop's own law, `404cc7a00`) | 0 Pa, the quench shut | 0 Pa, the quench running | 1e-6, now 100 Pa |
| `ReactorCutTest`: the drop on a feed raised from 0.5 to 8 kg/s | only rises | rises to 109 kPa at 7 kg/s, then falls to 105, for more oil dissolves more of the same hydrogen | the last at least 0.9 of the peak, one turn |

The case at 1,000 h: 26.75 kg/s of fuel oil, 2.81 of distillate, 1.36 of naphtha; sulfur, vanadium, nickel removed 95.8, 76.1, 57.2 %; rises 4.0, 5.5, 5.7 and 22.6, 14.5, 15.6 K, hottest 406 C.

**In the game** *(measured, two runs from cold)*. Built and joined: 23 units, 51 lines. All products run, but the unit misses its mark at 6,000 ticks: neither column is on its table. Two causes, both with an owner:
R-402's drop on the first cold oil stops the feed pump for some 900 ticks (section 8 of the design basis), and T-402's solves on the states of its start are refused (the column thread).

### 6.16 U-500 from cold on the passing column (2026-12-29, two runs of one build but for a status line)

*Measured.* The unit starts by itself and makes every product, but misses its mark at 6,000 ticks from the settings: "oil on R-502", which asks 95 % of the recycle at rest.

| | Run 1 | Run 2 |
|---|---|---|
| Oil on R-501; the drums' levels at their sets | 1,701; 2,886 | 1,701; 2,801 |
| Unconverted oil, column water, naphtha | 2,888, 3,342, 3,571 | 2,801, 3,285, 3,387 |
| Jet fuel and diesel; off gas | 4,072; 4,542 | 3,987; 4,385 |
| P-502 | turns at 4,201 and primes at 4,701 | turns at 4,301 and never primes |
| Oil on R-502 | 27.9 kg/s at 5,901, 37.2 at the end | none |

- **Why** *(measured in run 2)*: T-501's store takes 16 to 63 kg of free water from the first cold, wet cycles, which one stage sends down with the liquid. Until some 120 C it is a liquid (858 to 897 kg/m3). When hot oil comes the water boils
  in the store: 13 to 28 % of its moles are vapour, the outlet's stream is 57 kg/m3, and 190 kg/m3 at the end of the run. The store loses the water only with what its outlet gives.
- **A real sump** boils that water off when it heats, and it leaves by the top.
- P-502's flow is near an edge: the same start primes it or not.

**Open at the freeze of 22:43**
- T-501's store: built 2026-12-30. Every column's store is flashed once its bottoms joined it ([COLUMN_FAULTS_REVIEW.md](COLUMN_FAULTS_REVIEW.md), section 11).
- A bed's drop as a resistance in the step: the plant's part follows the column thread's.
- U-400 from cold a second time, on the thermowell's rule, the passing column and the start solves to come. Its first two runs miss their marks (6.15).
- The runs at 1,000 h of U-400 and U-500 in the game. The cases are computed (6.15; 6.13).
- U-600, U-700 and U-800 run to rest on the shared rig. They are built and joined only.
- `HydroDieselUnitTest.theUnitIsSizedAgainAndHoldsCokedCatalyst`, left out of the lane, fails on a stored size (methane 4.44e-4 against 6.79e-4).

### 6.17 Why R-502 gets no oil in the joined world, and U-500's solvent over its set (2026-12-30, the fifth joined run's end state)

**P-502** turns and passes nothing. *Measured* on the state at tick 12,700:

| | Value |
|---|---|
| Bottoms at the column's outlet, 2.53 bar and 306 C | 8.7 % vapour by volume |
| At the tee over the pump, 4 m higher, 2.26 bar | 17.4 % |
| Share of its head a centrifugal pump keeps there (`GasEntrainment.headShare`) | 0.034 |
| Rise it can give at 2,344 rpm, and what is asked | 3.7 and 134 bar |
| Water in the bottoms; what the same oil dissolves at 1.6 bar | 1.67 and 0.88 mol % |

- It is not vapour-locked: its suction stands 0.12 bar over its limit at no flow. It stays shut at 100 % speed too. With half the water there is no vapour from 1.6 bar up.
- The skirt, the pump's size and its drive are not at fault. T-501's bottoms account takes up the water of the first cold cycles and is never flashed (6.16). The water, 48.8 kg at tick 3,069, was still 25.0 kg at 12,669.
- Cure, in the column code: the account is flashed at the sump's pressure each cycle.

**T-502 takes 7.17 kg/s of lean solvent for a set of 6.64.** Its gas strips the nitrogen dissolved in the solvent. `ColumnOperation.caught` takes a share of the whole liquid account for it, so solvent leaves the inlet's account beside the set flow. *Measured*: 0.2326 mol of nitrogen to the gas and 0.0196 with the rich solvent in 20 s; the lean brings 0.2522 at 7.17 kg/s, 0.2336 at its set. *Read, not traced*: that `caught` is the path. Cure, in the column code: the compound leaves alone.

**The same fault makes liquid from nothing.** *Measured* in the fifth run's log: 1,382 lines `OVERDRAWN` at the bottoms of T-302 and T-502, some 700 and 1,870 kg given that the accounts did not hold; none at T-401. *Read*: the share is up to the whole bottoms account, taken after the outlet's plan was made on it. It covers T-302's rich solvent, 0.6 to 1.1 kg/s over its lean from tick 9,669 on. *Candidate* for its lost treating (78.8 ppm at the end): the liquid put back counts against a full sump's room, and the cycle's own solvent is cut.

X-801's tail gas showed no hydrogen sulfide reading: the rig read a line's block as a vessel. It reads the pipe's contents now; not yet seen in a run.

### 6.18 The sixth joined run: the amine circuit stands, two units' fractionators do not (2026-12-30, on `bea70900f`)

*Measured*, to tick 12,700 of the world. No network held, no error line of the mod. Red: "U-400 has not reached [T-402 on its table, T-403 on its table]". Every other mark of the six units was reached.

| Absorber | Lean solvent, set, kg/s | Treated gas, limit 10 ppm H2S |
|---|---|---|
| T-302 | 1.321, 1.320 | 1.6 |
| T-401 | 14.107, 14.106 | 0.6 |
| T-502 | 6.643, 6.643 | 0.7 |

U-600: rich loading 0.289, reboiler 6.57 MW, acid gas 0.782 kg/s of 0.908, both still rising. X-801's tail gas: 0.1 ppm H2S.

- **P-502** needs no change. Its box orders the flow and its drive finds the speed on the density at the suction: 79 % was right for the cold water in its leg. The drive went from 2,428 to 2,843 rpm by itself as hot oil came; oil on R-502 at tick 7,600.
- **U-400.** From tick 9,673 neither product column is refused or passing. Both are `LIMITED`, for they get less than their set feed: T-402 takes 29.5 kg/s, where its three oils make 31.0 on the sheet. The reactors take in some 35.4 kg/s and give 32.3. The fresh catalyst holds 4.7 t of coke, laid in some 10 h of its own clock, which is 2.2 kg/s on average. *Candidate*: that coke is the whole gap; the rate at the end was not measured.
- **U-500's T-501 does not run steadily**, though its mark was reached at tick 1,200, before any oil. The cause is in 6.19.

### 6.19 Why T-501's feed ran short and then surged: D-501 held its oil too low (2026-12-30)

*Expected*: D-501 parts the wash water from both stages' oil, 66 kg/s; D-504 gives T-501 that oil dry, and the line has room to spare.

*It did*: with R-502's oil on, D-501 drained 1.0 to 1.4 of the 2.75 kg/s of wash water, and up to 1.9 kg/s left T-501's top beside its own steam. By T-501's products its line passed some 44 kg/s at tick 9,073, and D-504 filled by the other 22.

**The cause** *(computed by the law of the running drum, `Separation`, on the sheet's streams)*. The drops need N of 1 or more: their speed times the oil's plan area, over the oil's flow. D-501's size was chosen half full. The rig held 10 %, set when 26 kg/s came.

| D-501's level | 10 % | 20 % | 25 % | 30 % | **35 %** | 50 % |
|---|---|---|---|---|---|---|
| N at the sheet's flow | 0.64 | 0.90 | 1.00 | 1.09 | **1.16** | 1.34 |
| N at the design flow, 1.1 of it | 0.58 | 0.82 | 0.91 | 0.99 | **1.06** | 1.22 |

D-301 (3.6 at its 25 %) and D-402 (81 at its 2.5 %) settle well.

**What the water does** *(measured, the end state of the sixth run marched on by itself, the inlet valve wide open)*:

| The feed line | Passes, kg/s |
|---|---|
| Dry, the oil out of E-506 at 200 to 220 C (the sheet: 260) | 125 |
| 3 % of water, out of E-506 at 155 C, the end state's | 71 to 78 |
| 3 % of water, out of E-506 at 225 C | 31 after 20 s, 50 after 100 s |

The water boils in E-506 and fills the line with steam. When less came, the line opened and D-504's surplus went through at 106 kg/s; H-503 has 19.8 MW, enough for the sheet's 66 kg/s off E-506's 260 C, so it gave some 250 C. The level loop on the column's feed asked for the right thing all the time.

**Built**: D-501 holds 35 %, `HydroCrackerRig.SEPARATOR_LEVEL`, held to the law by `HydroCrackerUnitTest.theWashWaterSettlesAtTheSeparatorsLevel`. It takes some 14 t more oil to fill, about 2,700 ticks of the treater's oil. No loop, valve or size changed. *Not run in the world yet.*

**The mark "on its table"** (ruled 02:06): a solved table, nothing refused or passed, no limit but a short feed, and at least 90 % of the sheet's feed by mass. A review says each column's share.

### 6.20 The seventh joined run, on `f06d55844`: red, by a check valve's outlet and one mark (2026-12-30)

| Asked | Result |
|---|---|
| Builds; settings in | yes; all six units |
| Comes up by itself | not wholly: every mark but "oil on R-502" |
| Runs to rest | not shown: the review ends at tick 12,700 |
| Networks held | none |
| Error lines | 33, all "check status=OVERDRAWN": valve 16481 (U-400's purge) 17 at tick 3,900, valve 16417 (U-500's purge) 16 at tick 4,700 |

**Columns at the end** (share of the sheet's feed, phase): T-301 100 % running; T-402 102 % and T-403 91 % limited by a short feed; T-501 86 % running; T-601 100 % running; T-701 88 % running. The marks were reached at ticks 5,385, 7,457, 5,857, 8,257, 7,228 and 4,428; T-501 and T-701 are under the mark's 90 % again at the end.

**Loops** (lean solvent, its set, kg/s; H2S in the treated gas, ppm): T-302 1.321, 1.320, 1.7; T-401 14.107, 14.106, 0.6; T-502 6.740, 6.643, 0.9. U-600: rich loading 0.313, reboiler 6.55 MW, acid gas 0.871 kg/s. X-801's tail gas 0.1 ppm.

**T-501 runs on its table**: with D-501 at 35 % it makes 8.5 kg/s of jet fuel and 10.7 of diesel at the end, both still rising; the sixth run ended at 1.9 and 2.5.

**The mark that is missing**: R-502's oil counts from 95 % of its full rate, some 37.6 of 39.6 kg/s. It came between ticks 6,043 and 6,643 and stood between 34.0 and 36.2 kg/s from tick 9,600 on. T-501's sump makes 34.6 to 36.8 kg/s and the bleed takes up to 2.6 of it. *Candidate*: fresh catalyst turns more of the oil in one pass than the sheet's, so less goes round.

**The overdrawn valves** *(measured: both saved networks solved again by themselves give the same flows)*. The purges of U-300, U-400 and U-500 and the raw hydrogen meet in one main before X-801. All five have a set flow, one more than the main's balances leave free, so one valve has to stand open. `ControlConstraints.standing` picks it once, before the solve, as if every other valve passed its set.

| | Tick 3,900 | Tick 4,700 |
|---|---|---|
| The main | 79 bar | 143 bar |
| X-801 asks, kg/s | 0.3614 | 0.1126 |
| Shut, for the main stands above them | raw hydrogen, U-300, U-500 | raw hydrogen, U-300, U-400 |
| Picked to stand open | U-400's purge, set 0.2852 | U-500's purge, set 0.0984 |
| It passes, over what the valve held | 1.265 | 1.142 |

With the others shut the open one brings all that X-801 asks, over its set and over its stock, and `DeviceModes.nextMode` lets a valve that stands pass more than its set. Asked again without the shut valves, the same rule picks X-801's inlet to stand open and the purge to regulate, in both saves. The rule dates from 24 December (`6e022c7b7`); neither it nor `CheckCut` changed since the sixth run. The solver's cure is the column thread's (ruled 02:47); the main's relief is in [TEST_WORLD_HYDROGEN_PLAN.md](TEST_WORLD_HYDROGEN_PLAN.md).

### 6.21 The eighth joined run, on `350b00b8c`: red, by one mark; two networks held for a time (2026-12-30)

*Measured.* Every mark was reached but U-500's "oil on R-502" (36.0 of the 37.6 kg/s it needs, at tick 12,648). No OVERDRAWN and no other error line of a column or network.

| Network | Held | Status | Cause |
|---|---|---|---|
| U-600's rich solvent line (16968) | from 4,500, flows again by 4,801 | the first fill's bound on a tag | a guard without a floor, on 1.5e-19 mol; the column thread's |
| U-500's recycle oil line (16985) | from 5,700, runs on by 6,048 | Newton line search stalled | P-502 starts on a leg with steam (COLUMN_FAULTS_REVIEW 14) |
| the same | from 7,700 to after 9,048 | the solve limit, then an active-set cycle | P-502's suction is drawn dry, below |

**P-502 is starved while T-501's sump fills.** *Read*: P-502's program asks for at most 98 % of the flow T-501's bottoms outlet reads, which is what the column makes. *Measured*: the outlet gives less while the sump
fills. *Computed* from the sump's kilograms, over 600 ticks to tick 7,848: made 29.3 kg/s, 8.7 to the sump, 20.6 left; P-502 may ask 28.7. In the save at 7,801 it takes all of the 22.8 the outlet gives, its
suction is at 0.55 bar for the 2.07 the bleed holds, and the bleed is shut.

*Measured* by a trace of the saved job's passes: the pump changes between its law and its suction limit in 1,288 of 3,746 steps from one pass to the next, the bottoms' valve between regulating and open in 510,
the bleed's valve in 174. The leg's junctions change between oil and oil with vapour. The job is the same with and without `1475c83ad`.

The relief on the purges' main passed 0.158 kg/s at tick 4,248 and 0.020 at 4,848, and nothing at the other readings.

### 6.22 P-502 takes its share of what T-501's outlet gives (2026-12-30)

P-502 asks for 98 % of the volume a flowmeter reads at the start of the bottoms' line, at most its set flow. The meter stands ahead of the bleed's tee. A cable takes it to the pump's box. The pump still
starts and stands on what the column makes: behind a standing pump the meter reads the bleed alone.

- **The loop is not its own reference.** The outlet's valve sets the flow while the bleed holds the line at 2.07 bar and takes what the pump leaves. Behind a standing pump the bleed passes 4.6 to
  5.4 kg/s; the pump takes that, the bleed passes as much again, and so on up to what the outlet gives.
- **A volume, not a mass.** The drive holds a volume. A first form turned kg/s into m³/s at the sheet's 747 kg/m³. The first oil is at 860 to 890, so 98 % of it was some 113 %, and the leg stayed dry
  (*computed* on `joined-5801`).

*Computed* on `a3088d514`: the saved jobs chained in slices of 20 s, the drive's speed from the pump's curve at the booked head, as the engine sets it.

| Save | Before | With the program |
|---|---|---|
| `joined-7801` (the outlet gives 23.4 kg/s) | bound and running in turns, 17.2 on the mean | 22.9 to R-502 and 0.47 to the bleed from the fourth slice; suction 2.29 bar; 3 passes a slice |
| `joined-5801`, what the outlet gives rising from 5.8 to 24 | the suction dry in every slice but one | dry in the first slices, 2.3 bar from the fifth; 23.5 to R-502 and 0.48 to the bleed at the end |
| both, the pump made to stand for three slices | | back at its flow within six slices |
| `joined-4600` | held | runs on |

The figures before are at a make of 29.3 and 26 kg/s, with the speed from the pressures at the pump's two fittings.

### 6.23 The ninth joined run, on `cf4ac69c8`: red, by two marks of U-500; no network held (2026-12-30)

*Measured.* No hold, no job cut off, no error line of a column or network; the run took 7 minutes, the eighth 24. Every mark was reached but U-500's "oil on R-502" (34.1 of the 37.6 kg/s it needs, at tick
12,655) and "the column on its table" (T-501 at 86 % of its feed for the 90 it needs; the eighth run reached it at 12,685). The relief on the purges' main passed 0.140 kg/s at tick 4,255 and 0.007 at 4,855.

**The recycle oil builds up slowly.** T-501's feed is the fresh oil and what R-502 gives back, so R-502's oil, T-501's feed and the make rise together. *Computed*, an exponential through the last five readings:

| Run | R-502's oil at the end, kg/s | It rises to | Time constant, ticks | It passes 37.6 at tick |
|---|---|---|---|---|
| 8 | 36.0 | 38.3 | 2,500 | 15,700 |
| 9 | 34.1 | 37.3 | 3,000 | not on this fit |

**P-502's new program cost oil on the way up.** Between ticks 6,055 and 7,255 the bleed passed 4.8 to 5.5 kg/s, and at 6,655 P-502 turned at 2,495 rpm and gave 0.06 kg/s. The bleed took 2.8 t in the run, 1.3 t in
the eighth. While the outlet gives little more than the bleed can pass, the bleed can take it all; the saves chained in 6.22 did not show this. The cause is in 6.24.

### 6.24 A flow valve behind P-502, and the mark of a reactor on a recycle (2026-12-30)

**Why P-502 stood.** *Read*: its drive takes its speed from the pump's curve at the head and the density of the slice before. *Measured*: T-501's sump warmed from 118 to 238 °C between ticks 6,055 and 6,655
and its oil went from 855 to 789 kg/m³, some 1 % in each slice. *Computed*: at 789 kg/m³ the pump lifts at 2,503 rpm and gives 5.35 kg/s at 2,516. Oil 1 % lighter takes that flow to nothing; at 23 kg/s
it takes 1.7. At 6,655 it turned at 2,495 rpm. The meter then read the bleed's flow alone, and the ask stayed small.

**The valve.** "OIL TO R-502" stands behind the pump. The program sets it to 98 % of the mass the meter at T-501's outlet reads, at most the sheet's flow. The drive keeps its page's set flow, and the engine's
trim leaves 5 % of the pump's rise on the valve: more than the oil loses in a slice. This replaces 6.22's volume for the drive.

*Computed*, the saved jobs chained with the drive's trim rule:

| Save | The drive holds the flow (6.22) | The valve holds it |
|---|---|---|
| `joined-5902`, the oil warming as in the run | 0.08 kg/s at 2,481 rpm in the seventh slice; the bleed takes 1,224 of 4,395 kg | the ask in 16 of 20 slices, never under 3.2 kg/s; the bleed takes 433 of 4,591 kg |
| `joined-7801` | 22.9 kg/s, 0.47 to the bleed | the same, from the second slice |

**The mark.** A reactor's oil counts as on at 95 % of its sheet's rate where it is set. A reactor on a recycle takes what the plant makes, and counts as on at 90 %, as a column does on its feed: 35.6 kg/s for
R-502. The share is open to the owner's veto.

### 6.25 The tenth joined run, on `acd69aeb1`: red, by 0.17 kg/s of R-502's oil; no network held (2026-12-30)

*Measured.* No hold, no job cut off, no error line of a column or network, 8 minutes. Every mark was reached but U-500's "oil on R-502": 35.47 kg/s at tick 12,664 for the 35.64 it needs, 89.6 % of the sheet's
39.6. T-501 was on its table at 9,657 (the eighth run: 12,685). The relief on the purges' main passed 0.124 kg/s at tick 4,264.

| Tick | P-502, m³/s | rpm | R-502's oil, kg/s | Bleed, kg/s |
|---|---|---|---|---|
| 6,064 | 0.0044 | 2,435 | 3.81 | 1.11 |
| 6,664 | 0.0127 | 2,532 | 10.22 | 0.94 |
| 7,264 | 0.0211 | 2,629 | 16.09 | 0.77 |
| 7,864 | 0.0259 | 2,705 | 19.52 | 0.78 |

The bleed took 1.2 t in the run, 2.8 t in the ninth: the valve works.

**R-502's oil was still rising when the run ended**, by 0.26 kg/s in the last 600 ticks. An exponential through the last five readings ends at 35.7, 90 % of the sheet; the eleventh run (6.27), 16,000 ticks longer,
shows that reading was wrong: the oil goes on to 38.3 kg/s.

U-400's charge held 32.1 kg/s from tick 8,464 to the end. T-402 took 87 to 104 % of its feed and stood off its table at each reading, T-403 87 to 90 %.

### 6.26 One rule for the marks (2026-12-30)

A recycle is R = F (1 - x) / x, with F the fresh oil and x what a pass turns. At the sheet's x = 39 % a point more takes 4 % off R. So a mark at 90 or 95 % of the sheet tests the sheet's conversion, and how far
the loop has filled when the time runs out. The tenth run's 90 % was the second, not a settled flow (6.27).

- **A flow that is set** (a charge, a wash, a valve's set) counts as on at 95 % of its set, as before.
- **A flow the plant makes** (a column's feed, the oil of a reactor on a recycle) counts as on at three quarters of its sheet's figure. The two 90 % of before are gone.
- **A reactor on a recycle** also needs its recycle's set held: "OIL TO R-502" passes 95 % of what the program sets it to, 98 % of the outlet meter's reading and at most the sheet's flow.

Each review line states each column's and each reactor's share of the sheet, and the recycle's share of its set. The three quarters is open to the owner's veto.

### 6.27 The eleventh joined run, on `2303429e5`: green (2026-12-30)

*Measured.* Alone on the machine, 11 minutes, to tick 28,855. No network held, no job cut off, no error line. All six units reached all their marks, the last "oil on R-502" at tick 9,801. The world's own checks
(gas treated, waters round by U-700, U-600 and U-700 at their sets) held on three reports in a row from 21,655. P-302 was then stopped from 22,855 to 23,455, and they held again on three from 27,655. What took
the time was water: D-702 filled from 31 to 45 % of its height between 10,255 and 18,655.

| Tick | P-502, m³/s | rpm | R-502's oil, kg/s | Share of the sheet | Bleed, kg/s |
|---|---|---|---|---|---|
| 6,055 | 0.0085 | 2,435 | 7.25 | 18 % | 0.54 |
| 6,655 | 0.0178 | 2,635 | 13.86 | 35 % | 0.71 |
| 7,255 | 0.0243 | 2,635 | 18.46 | 46 % | 0.73 |
| 7,855 | 0.0296 | 2,712 | 22.26 | 56 % | 1.05 |
| 9,655 | 0.0393 | 2,782 | 29.40 | 74 % | 0.90 |
| 13,855 | 0.0476 | 2,846 | 35.83 | 90 % | 0.81 |
| 19,255 | 0.0508 | 2,846 | 38.26 | 96 % | 0.79 |
| 28,855 | 0.0508 | 2,846 | 38.35 | 96 % | 0.78 |

**R-502's oil settles at 96 % of the sheet**, near tick 19,000, and stays between 38.2 and 38.4 kg/s. *Computed*: the loop then turns 39.8 % on a pass; the sheet has 39 %. The valve passes 95 to 100 % of its set from
6,055 on.

**T-402 keeps asking solves.** From tick 3,655 each of the 43 readings shows it "off its table", with a solve pending, and its feed goes between 94 and 108 % of the sheet's after 19,000. The readings are 600 ticks
apart, as its solves are, so all of them fell inside a pending solve (6.28); it is not off its table all the time. T-403 takes 92 to 93 % and shows the same at 4 of its readings.
U-400's charge held 32.1 kg/s throughout.

### 6.28 Why T-402 always has a solve pending (2026-12-30, by reading; nothing built)

**Each solve ends, and the next is asked as soon as it may be.** *Read*: a solve is applied 200 ticks after it is asked (`ColumnOperation.APPLY_TICKS`), and the next may be asked 600 ticks after the last
(`SOLVE_SPACING`). *Read from the end states of runs 5 to 11*: T-402's table was asked 200 to 700 ticks before the end in each. In run 11 the last was asked at 28,100 and applied at 28,300. All 43 readings, at 55
ticks past a multiple of 600, fell in the window from 500 to 700: the solves came one behind the other for 25,000 ticks, and a solve was pending a third of the time. (*Inferred* from the phase; no line logs a solve.)

**What asks.** *Read*: the feed of one cycle, 100 ticks, against the table's: the sum of the differences of its mole fractions over 0.005, or 1 K of its enthalpy (`DriftBands`). *Computed* from the saves, on T-402's
feed line:

| Save | Ticks since the table was asked | Composition off the table (band 0.005) | Hydrogen, mole fraction, off the table |
|---|---|---|---|
| `joined-7801` | 600 | 0.020 | +0.004 |
| `joined-7926` | 700 | 0.051 | -0.020 |
| `joined-8052` | 200 | 0.016 | +0.004 |
| end of run 10 | 200 | 0.071 | +0.029 |
| end of run 11 | 700 | 0.087 | +0.035 |

So the feed stands 3 to 17 times outside the band, also where the table is 200 ticks old.

**Where the swing comes from.** The line carries D-403's oil, with about 1 % hydrogen by moles, and D-403's gas, which brings the feed's hydrogen to some 20 %. Between `joined-7801` and `joined-7926` the oil went
from 25.9 to 28.1 kg/s and the gas from 0.49 to 0.46. The level valve moves the oil to hold D-403 within 24.9 to 25.3 % of its height. *Candidate* for what moves the drum's inflow: R-402's last bed, whose outlet read
369 to 405 °C after 19,000.

**What the column runs on meanwhile.** *Read*: the last solved table. Its rows split what the cycle takes, component by component, and sum to one, so mass and energy close. *Computed*: two tables 600 ticks apart send 3.27 and
3.47 % of the same feed to the distillate, 0.05 kg/s of 26. The cost is a solve every 600 ticks for a column that never settles, not a wrong balance.

**Proposal, for the next batch.**

1. *The engine's*: a column that is no absorber asks on the mean of its feed over the last 6 cycles, not on one, and solves that mean. An absorber already waits for a state that stands (`DriftBands.Standing`). Physics: the
   trays and the sump hold minutes of feed, so one cycle's swing is no new state. A drift, such as U-400's naphtha from 0.87 to 1.11 kg/s in 4,200 ticks, still asks.
2. *First, measure it*: whether the mean stays inside 0.005 is not known. T-402's feed is to be logged each cycle in a joined run.
3. *The plant's, if the mean still leaves the band*: a looser level loop on D-403, which lets the level move and the oil flow stand, as is usual ahead of a column.
4. *The review's*: readings at a step that is no multiple of 600.

Ruled out: a wider band, which would leave real changes unsolved in every column.
