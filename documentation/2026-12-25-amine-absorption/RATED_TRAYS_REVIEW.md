# Rated trays for any water, the returned condensate on the wall, carbon dioxide's ions

2026-12-28, `claude/determined-bhabha-7db0eb`, after the cures of A3. Direct calls only. [M] measured, [R] reasoned. S53, S54 and S55 of the plan's list.

## 1. Every water tray is on the rate law (S54)
**The rule.** Trays that hold water and have a diameter take their gases by `TrayRateLaw`. No amine is asked for, and no kind of column. S4 (strippers and
regenerators on equilibrium trays) is replaced: the law finds their gases film-limited, so leaving them out would have been the switch by column kind.

**What changed**
- The law stands without a base: enhancement 1, two films alone. What a base holds is its loading; a gas that stands as its molecule is the water's.
- Ammonia is a base with a rate, by its record: it takes hydrogen sulfide's proton at once and reacts with carbon dioxide. No code names it.
- `V3RatedTrays`, called at one place (`ColumnSolve.calculate`): a pass on the efficiencies of the last profile, again until they stand within 0.005. A cold
  stripper takes 3 passes, a running one 1. A pass that fails leaves the one before, with a notice.

**What a stripper's trays do** [M] (reference stripper, 1.2 m):

| | Efficiency under the feed | Why |
|---|---|---|
| Ammonia | 0.95 | The gas film alone (S51) |
| Hydrogen sulfide | 0.86 to 0.92 | The ammonia in the water takes its proton at once, so the liquid film hardly counts |
| Carbon dioxide | 0.02 to 0.09 | It must come out of the liquid's film, and reacts slowly. Its volatility is so high that it is stripped all the same, over more trays |

**Moved references** [M]

| | Before | Now |
|---|---|---|
| Water wash, 5 bar, no amine: H2S and CO2 left, mol/s of 5 | 4.008, 4.688 | 4.086, 4.772 |
| The same with 2e-6 of amine | 4.084, 4.770 | 4.084, 4.770 |
| Water wash, 50 bar, no amine | 0.0034, 2.258 | 0.0215, 2.264 |
| The same with 2e-6 of amine | 0.0214, 2.262 | 0.0214, 2.262 |
| Reference stripper, ammonia in the bottoms, mg/kg | 133 | 162 |
| The same with half its sulfide as carbon dioxide | 127 | 289 |
| T-701: ammonia, hydrogen sulfide, mg/kg | 31.4, 0.69 | 53.0, 1.94 |
| T-601: loading | 0.00329 | 0.00334 |
| MEA regenerator: loading | 0.1619 | 0.1619 |
| DEA regenerator: CO2, H2S per amine | 0.0164, 0.0059 | 0.0229, 0.0039 |
| MDEA regenerator: CO2, H2S per amine | 0.0000, 0.0048 | 0.0003, 0.0039 |
| An amine absorber's treated gas, from what counts as loading | | at most 1e-4 of it |

No assertion of a test had to move but the wording of one refusal and one that asked for an amine. The strippers of the tests in V3 itself have no diameter and stay. Oil columns: the same bits.

**Consequences**
- T-701 is still under half of its limit (test `theWaterIsStripped`), but its stored number of 37 mg/kg is older: package T's end.
- A water wash without a diameter is refused, as an amine absorber without one always was.

**Sources.** Rate of ammonia with carbon dioxide: Pinsent, Pearson and Roughton 1956, not read itself but as Valenti and Bonalumi (2018, open, doi 10.5772/intechopen.78545) list it,
1.35e11 and 11,585 cal/mol; the table's printed unit is no second-order one, and per kmol and m3 it gives the 0.107 m3/(mol s) at 5 °C that Kothandaraman's thesis (MIT, 2010) states.
Measured at 0.027 to 0.19 mol/L; a stripper's 100 °C is an extrapolation. Later work at higher ammonia gives a rate that rises faster. Diffusivity: Frank, Kuipers and van Swaaij 1996, Table 4, read.

## 2. The top and the condenser of a column that returns its condensate (S55)
**What the wall met before**: no receiver at all and a dry top, since the parts were read from the products.

**Now**, on water trays: the receiver's water is the one that stands under the off gas at the receiver's temperature (`WaterReader.under`); with the products it is the vapour of the top
tray, whose water stands under that. Both are as much as the reflux. All of it is in what a column saves already, so a reload reads the same and asks no solve.

**A deviation, stated.** The order was to read the solve's own liquids. They are not saved, so a reload would have solved once: `AmineColumnRunTest.aHotCondenserIdlesWithoutATrip` holds it to none. The receiver is an
equilibrium stage, so its water is the solve's to 1 % [M]; the top tray's is less exact, and its rate is within 3 %.

Carbon steel, mm/y [M]:

| | Feed | Bottom | Top, before | Top | Condenser, before | Condenser |
|---|---|---|---|---|---|---|
| T-601 (110 and 60 °C, pH 4.3 and 3.9) | 0.040 | 0.013 | 0 | 0.135 | none | 0.179 |
| T-701 (103 and 85 °C, pH 8.1 and 8.3) | 0.522 | 0.003 | 0 | 0.718 | none | 0.915 |
| Stainless steel, T-601 and T-701 | 0.005, 0.104 | | 0 | 0.001, 0.144 | none | 0.002, 0.183 |

The sheets show it: a column has one rate, its worst spot's, on the Materials tab and in its material's rating. T-601 goes from 0.040 to 0.179, T-701 from 0.522 to 0.915. No row names the spot.
A regenerator of monoethanolamine that gives carbon dioxide reads 2.6 mm/y at its top and 1.1 at its receiver: a carbon dioxide overhead wants stainless steel, as real ones have.

Not covered: an oil column that returns its condensate, whose top reads as before.

## 3. Carbon dioxide's ions in the corrosion law (S53)
Water of ammonia and carbon dioxide at pH 8.00, a full line at 5 bar, carbon steel [M]:

| | CO2 in the water, mol/kg | As its molecule | Rate, ions counted | Rate, molecule alone | Factor | The gas's own pressure over the water | Rate at that |
|---|---|---|---|---|---|---|---|
| 40 °C, 0.3 mol/kg of ammonia | 0.261 | 1.3 % | 0.053 | 0.003 | 19 | 0.145 bar | 0.179 |
| 60 °C, 0.3 | 0.212 | 1.2 % | 0.098 | 0.005 | 19 | 0.161 bar | 0.410 |
| 60 °C, 1.0 | 0.686 | 1.0 % | 0.212 | 0.009 | 22 | 0.411 bar | 0.769 |
| 85 °C, 0.3 | 0.124 | 1.5 % | 0.133 | 0.008 | 17 | 0.154 bar | 0.773 |

The factor is over 2. But the molecule alone at today's measure is no better: a liquid's "partial pressure" here is the share of its moles times the line's pressure, and by that measure 1 % of a gas stands for 0.0002 bar where the water really holds 0.16 bar
under it. Counting the ions lands nearer, by accident [R]. The published law wants that real pressure, and was measured in water whose only acid is the carbon dioxide, so at pH 8 it reads too high.

**The option, not built.** `WaterReader` already solves the water; it can give each gas's pressure over it (`AqueousState.pressure`). `CorrosionStandard.digest` would take that for any gas the records name, in place of the mole share. No gas is named in the walls' package, the ions drop out by themselves, and a full
line reads as a vessel of the same water does. It moves every wet spot without a vapour, hydrogen sulfide's and ammonia's too, whose laws were fitted on today's measure: they would need their anchors again. It also ends A4's other open item (a liquid at 100 bar overstates).

## Tests
64 classes by direct call on the final code. The nine tests that fail are the ones that failed before: `TreatingUnitTest` 3 and `SourWaterUnitTest` 4 (stored numbers, package T; one of them now reads 53 mg/kg for 31), `SimulatorColumnsTest` 1 (the Chinese texts), `FluidCheckpointFormatTest` 1 (a flag that Gradle sets).
New: `V3RatedTraysTest` (3), `TrayRateLawTest.aWaterNeedsNoBase`, `V3AbsorberEfficienciesTest.aTraceOfAmineMovesNoWash`, `FlowsheetSourWaterTest.theReturnedCondensateIsReadOnTheWall`,
`AmineColumnRunTest.theWallMeetsTheReturnedWaterAcrossAReload`. Books of the running columns close as before.

No saved format, wire format or format number moves. Ammonia's record is `ammonia-r2`. Waits for Gradle: the picks of A2, A3, A4, the cures and this together, with `IntegrityGameTests` and `AssemblyGameTests`.
