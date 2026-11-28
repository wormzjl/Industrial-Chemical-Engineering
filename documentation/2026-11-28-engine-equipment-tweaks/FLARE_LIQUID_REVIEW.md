# A flare burning liquid

The owner, 2026-11-28: "Add some debuff for flare burning liquid (pollution for incomplete combustion) and maybe scale it with viscosity". Three laws were drawn on an option board (scratch, `tmp/flare-liquid/`). The owner chose B: "soot + rain".

## Expected

A flare's knock-out drum keeps liquid out of the stack. When it fails, or a liquid line is routed to a flare, the liquid reaches the tip.

- The gas jet breaks the liquid into drops, and the drops burn in the flame. A drop burns less cleanly than a gas: it smokes.
- A thick liquid breaks into large drops. A large drop does not burn out in the flame. It falls from the tip, burning or not.
- API 521, through its secondary sources, names both effects: smoke, and burning or unburnt liquid falling from the flare.

In numbers, for a flare taking 1 kg/s of propane and 0.1 kg/s of liquid:

| Liquid | Viscosity at the drum | Soot from the liquid | Liquid that falls |
|---|---|---|---|
| Light crude | 10 mPa·s | 4 g/s | none |
| Heavy crude | 100 mPa·s | 8 g/s | none |
| Atmospheric residue | 1000 mPa·s | 5.7 g/s | 52 g/s |
| Vacuum residue | 3000 mPa·s and more | none | all of it, 100 g/s |

The propane alone makes about 3.7 g/s of soot at its soot index. A light crude about doubles the smoke. (The option board gave 5.8 g/s for the residue, with u rounded to 0.52.)

## What the code did

The flare read the gas at the vessel feeding it from the vessel's whole inventory, all phases together.

- A liquid at the tip was burnt as if it were gas: all of its heat, and soot only by the gas law's carbon-to-hydrogen index.
- Nothing fell from the tip. The flare page had no sign that liquid arrived.

## The change

### The law (`Flare`)

Both laws use the oil liquid's viscosity μ at the vessel the run leaves:

- `liquidSoot(μ)`: the share of the burnt liquid's mass that leaves as soot, clamp(0.04 + 0.04 · log10(μ / 10 mPa·s), 0.02, 0.12). That is 2 % at 3.16 mPa·s and below, 4 % at 10 mPa·s, 8 % at 100 mPa·s and 12 % from 1000 mPa·s.
- `unburnt(μ)`: the share of the liquid that does not burn and falls, clamp(log10(μ / 300 mPa·s), 0, 1). That is none below 300 mPa·s, 0.52 at 1000 mPa·s and all of it from 3000 mPa·s.

With no viscosity, a vessel with no oil liquid or a value that is not a number, both laws use a light liquid's values: 2 % soot, all of it burnt.

Sources for the soot anchors:

- Aurell and Gullett (2010), the EPA and NOAA sampling of the Deepwater Horizon in-situ burns: 0.088 kg of particulate per kg of carbon burnt, about 7.6 % of a crude's mass. A second study cited there gives about 4 % of the burnt oil as soot.
- EPA AP-42, section 1.3: residual oil gives about five times the particulate of distillate oil.

The rain thresholds (300 and 3000 mPa·s) are game anchors from the drop estimate on the option board, not measured flare data.

### Booking a span (`Flares`)

`Flares.booked` reads the run into each tip (a flare has one gas inlet, so one run). It takes the run's forward `PipeTransfer` stream, and the transfer's first phase, the hydrocarbon liquid.

- The liquid's mass flow is its mass share of the stream times the run's mean mass flow.
- The viscosity is `phaseCarrierViscosity(OIL)` of the vessel the run leaves, where that vessel holds an oil liquid.
- The unburnt liquid releases no heat. Its heat is taken from its own composition: Σ n·LHV / Σ n·M of the liquid.
- The flame holds only while something burns. A tip that receives only liquid that all falls reads FLAME OUT.
- `View` gains `liquidFlow`. Any liquid flow of at least 1e-6 kg/s raises the new alarm `LIQUID_CARRYOVER`, beside the status alarm.
- `Flares.Liquid` keeps the flow, the viscosity, the two laws and each compound's share of what entered the tip that came as liquid.

### The releases (`Releases`)

At a flare's tip, what left over the span (world list) is split by the liquid shares into liquid L and gas V.

- Flame burning: U = unburnt · L falls; B = L − U burns.
  - CORROSIVE at the tip: the sulphur of V + B, plus the tags' SO2 times the share of the mass that burns.
  - PARTICULATE at the tip: the gas soot index × 1 % of V's carbon, plus `liquidSoot` × B's mass.
  - U goes to the flare's foot by the spill law. Its volatile share goes to the air there, and the rest to the ground.
- Flame out: V leaves unburnt at the tip, as before, and all of L goes to the foot by the spill law.
- A liquid's mass is taken from its formula (`formulaMass`, atomic masses of C, H, N, O, S and Cl). For a crude cut, C 50.03 H 76.85 gives 678.4 g/mol against the record's 678 g/mol.

### The alarm

- `EquipmentAlarm.LIQUID_CARRYOVER` ("LIQUID CARRYOVER") is in the `FLARE` list. `BuiltInInputs` therefore gives every flare the control input `alarm_liquid_carryover`.
- `en_us.json` gets `gui.icheme.control.alarm.liquid_carryover`. The batch now needs a translation commit before it merges.
- The flare page's status line shows the alarm's text, as for the other flare alarms. `FluidView.Flare`, the wire record, is unchanged.

## A defect found on the way: the island's list

**Expected.** An island's amounts are on its own compound list, which can be shorter than the world's (`IslandSets`). Every law that takes the world's arrays maps them first (`Stills`, `FiredHeaters`: `PortAccounts.onWorld`).

**The code did (read, not measured).** `Flares` indexed its world-list heating values, molar masses and formulas with the vessel's amounts on the island's list. On an island whose list differs from the world's, the gas's heat, heating value, flame temperature, limit and soot index were read against the wrong compounds.

**The change.** `Flares` takes the world list. `plans` and `booked` take the island and its model and put every amount on the world list before any law. This is the one place the flare reads amounts.

**What moved.** On an island with the world's own list, nothing: `PortAccounts.onWorld` returns the same array. On an island with a shorter list, the flare's numbers are now those of its real gas. No test covers a flare on a shorter list, and no value was measured.

The chimneys (`Chimneys`) take the world's molar masses in the same way. They were not checked or changed; this is a candidate defect, not a verified one.

## What did not move

For a run with no liquid every result is the same arithmetic as before:

- The heat is flow × J/kg.
- OVER CAPACITY compares that heat with the rating.
- The soot is the gas index × 1 % of the carbon.
- The tags' SO2 is booked whole.

## Simplifications

- The burnt part's heat is still taken from the vessel's whole inventory, as before. Only the unburnt part's heat is taken from the liquid's own composition.
- The tags' SO2 is scaled by the share of the mass that burns, not by the tags' own carriers.
- The flame's look (`Flares.Flame.soot`, the shader) is unchanged: a liquid does not make the drawn flame smokier.
- The flowsheet's flare unit (`FlareUnit`) gives no carryover note.

## Tests

- `FlareTest.aLiquidsSootAndUnburntShareFollowItsViscosity`: the anchors of both laws, the guards, and the example's numbers.
- `ReleasesTest.aBurningFlareBooksItsLiquidsSootAndRainsTheUnburntPart` and `aFlareWithItsFlameOutRainsItsLiquid`: the split, the soot and where each part is booked.
- `FlareRuntimeTest.aLiquidAtTheTipRaisesLiquidCarryover`: liquid toluene through a run into the tip. The liquid is read, with the toluene's viscosity, and raises the alarm; a methane run carries none.
- `FlareRuntimeTest` and `ReliefValveWorldTest`: the new signatures.

18 test classes (251 tests) passed: these four, and the direct users of `Flare`, `Flares`, `Releases` and `EquipmentAlarm` in the `affected.mjs select` selection, with its left-out methods excluded. `LanguageFilesTest` and `UnitTextTest` were not run; they wait for the translation commit.

## An open point for the owner: liquid in the exit velocity

**Measured.** In `aLiquidAtTheTipRaisesLiquidCarryover`, 309 kg/s of liquid toluene reaches a 0.3 m tip. The flare reads FLAME OUT, so all of the liquid falls to the foot.

**Why (read).** `Flare.gas` gives the tip's density as an ideal gas of the vessel's whole inventory. A liquid's moles therefore count as gas volume: for toluene, about 230 times the liquid's own. A run that is mostly liquid seems to leave the tip far above its stable velocity, so the flame lifts off.

**Effect.**

- For a gas with a little liquid, the effect is small. 0.1 kg/s of a crude cut (678 g/mol) with 1 kg/s of propane adds 0.65 % to the gas volume.
- A run that is mostly liquid always reads FLAME OUT. Its liquid then falls whole, light or heavy.

**Options.**

- (a) Keep it. A tip flooded with liquid has no gas jet to hold a flame, and the liquid pours out.
- (b) Count only the gas phase in the exit velocity. A light liquid flooding the tip then burns, with its soot, by the new law.

Nothing was changed. The tip's density is the flare's own law from batch 2026-11-09-flare-stack.

## Not verified

- Not seen in game: the alarm on the flare page, and the rain at the foot.
- No test runs a heavy liquid through a tip in the engine. The refinery test package has no compound above about 1 mPa·s, so the unburnt share's effect on heat is covered only by reading.
