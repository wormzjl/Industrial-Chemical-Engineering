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
