# Trickle bed: the reactor's laws (`science/reactor`)

Up: [code guide](README.md) · the catalyst's design, pellet and wear: [materials.md](materials.md) (`science/catalyst`) ·
the catalytic reaction records: [solutes-reactions.md](solutes-reactions.md)

## Read this when

- A trickle bed's design is refused, or a zone holds fewer catalyst items than expected.
- A bed's dissolved hydrogen, pressure gradient, wetting, sulfur rate, saturation or hydrocracking products look wrong.
- You change a law of the bed, its property door, or the law check's fixture the laws are pinned to.

Not here: the catalyst's pellet, activity and wear (`science/catalyst`), the catalytic records' fields
([solutes-reactions.md](solutes-reactions.md)), the engine's flash ([equilibrium-engine.md](equilibrium-engine.md)).

## What it does

A hydrotreater or hydrocracker passes oil and hydrogen down through catalyst zones. The model is pure: no Minecraft class
and no `runtime` class. The reactor only simulates the setup the player made (the owner, 2026-12-12): nothing here looks
for a temperature, a flow or a size that meets a product. Inert packing is not in the model: a zone's bed is the height
its catalyst items fill. Every law is the law check's (`tools/catalyst-law/law.mjs`) and is pinned to its fixture at a
relative 1e-9 by `BedFixtureTest`. SI inside; the papers' units are converted at the constants.

Built so far (K3 part 1, batch 2026-12-12-catalyst-bed-solver): the design, the property door, the solubility, the
hydraulics, the hydrocracking kernel and the rate terms that need no catalyst state. The solve, the table, the cycle, the
bands and the life (`BedKinetics`, `BedSolve`, `BedTable`, `BedCycle`, `BedBands`, `BedLife`) follow in part 2.

## Class map

**`science/reactor/`** ([source](../../../src/main/java/com/wormzjl/icheme/science/reactor/)). Lines at the snapshot.

| Class | Role | Lines |
|---|---|---|
| [`ReactorDesign`](../../../src/main/java/com/wormzjl/icheme/science/reactor/ReactorDesign.java) | The setup: diameter, `Zone` (set height, catalyst design or none, items), `Distributor` (quench on or off, valve capacity), thermowell heights, `Sets` (outlet pressure, each quench valve's flow set); `checked` names the refused field; `itemCapacity` (`floor(zone volume × bulk density / 100 kg)`) and `filledHeight` take the pellet's bulk density | 136 |
| [`BedThermo`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedThermo.java) | The only door to properties: `tp`, `ph`, `standardDensity` (the cuts mixed by volume); a flash answers `Phases` or `Refused` | 38 |
| [`Phases`](../../../src/main/java/com/wormzjl/icheme/science/reactor/Phases.java) | A state's liquid and gas moles, densities, viscosities, enthalpy, temperature, pressure; `partialPressure` (`y_i P`) | 42 |
| [`EngineBedThermo`](../../../src/main/java/com/wormzjl/icheme/science/reactor/EngineBedThermo.java) | `BedThermo` on `FluidThermodynamics` (`equilibriumTP`, `equilibriumPH`, the phase accessors); a null, an engine refusal or an aqueous phase is `Refused` | 92 |
| [`Solubility`](../../../src/main/java/com/wormzjl/icheme/science/reactor/Solubility.java) | Korsten and Hoffmann 1996: dissolved hydrogen and hydrogen sulfide (mol/m³) from the gas's partial pressures; a notice above 380 °C or a gravity above 0.97, never a hold | 91 |
| [`BedHydraulics`](../../../src/main/java/com/wormzjl/icheme/science/reactor/BedHydraulics.java) | Larachi 1991's gradient and saturation, Al-Dahhan and Dudukovic 1995's wetting; Ergun for one phase; surface tension 0.009 N/m | 73 |
| [`StangelandKernel`](../../../src/main/java/com/wormzjl/icheme/science/reactor/StangelandKernel.java) | Stangeland 1974's product rows (Stangeland's and Mohanty's forms), each summing to 1 to the bit in `Row.total`'s order; the cuts' open edges; the two rate curves; hydrogen per kg cracked by the carbon balance | 151 |
| [`RateTerms`](../../../src/main/java/com/wormzjl/icheme/science/reactor/RateTerms.java) | The sulfur law's hydrogen terms (plan T13), the Arrhenius factor, a class's rate on a pellet's functions, saturation's equilibrium share and capacity; the law check's gas constant 8.314462 | 75 |

The three counters `bedSolves`, `bedFlashes` and `bedMarchSteps` are in `science/fluid/diagnostics/SolverDiagnostics`.

## The laws, with their numbers

- **Dissolved gases.** `C = p_i / H`, `H = 22.414e6 / (λ ρ_L)` Pa m³/mol, `λ` eq. 28 (hydrogen, on the temperature and
  the oil's specific gravity: its standard density over 999.016, as the law check reads the 20 °C density) or eq. 29
  (hydrogen sulfide). With no gas phase the liquid holds it all: moles over the liquid's volume.
- **Sulfur terms.** `C_H2^0.45 / (1 + K kS C_H2S (C_ref / C_H2)^0.2)²`, `K` 0.0481 m³/mol at 643.15 K with 2761 J/mol,
  `C_ref` 148.2 mol/m³ (Ma's), `kS` the pellet's metal pair; the records' fields.
- **Hydraulics.** Check 6's two beds: 23.7 and 120 mbar/m, wetting 0.53 and 1 (the fixture's `hydraulics`).
- **Saturation.** `y / (1 − y) = K f²`, a half at 663.15 K and 4 MPa, 62 kJ/mol; capacity half a mole of hydrogen per
  mole of aromatic carbon, the aromatic share `0.4 (2.2 − H/C)`.

## Tests

`BedFixtureTest` (the fixture's `hydraulics`, `kernel`, `sulfurTerms`, `saturation` capacity and equilibrium, the stated
properties' Henry constants, the kernel's carbon), `BedThermoTest` (the engine's round trip and refusal; the tests'
`FixedBedThermo`), `ReactorDesignTest`. The fixture is read from `science/catalyst`'s resource folder.
