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

On the record as it is. Beds of 6, 3.5, 2 and 2.5, 3.5, 7 m. "Less metal": rings of 4 mm with 3 % MoO3, 0.6 % NiO; trilobes of 2.5 mm with 6 and 0.6 %; trilobes of 1.7 mm with 10 and 2 %.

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
