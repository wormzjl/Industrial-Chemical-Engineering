# 2026-12-25 hydroprocessing light gas

Lanes: flowsheet and control (`science/reaction`), runtime (`science/reactor`), thermo (reaction records). Class: PHYSICS. Branch: `claude/acid-removal` (review only; written on `claude/frosty-villani-2d3466`).

## Purpose

The mod's hydroprocessing laws make hydrogen sulfide, ammonia and, from hydrocracking, butanes and heavier; no methane, ethane or propane. A recycle gas then stands at 98 % hydrogen where a real one is 80 to 84 %. This batch reviews the gap and proposes how to close it.

## Status

Review written; the owner's choice of form is open. No code.

## Documents

- [LIGHT_GAS_REVIEW.md](LIGHT_GAS_REVIEW.md): the expected behaviour, what the code does, what the missing gas is worth by the mod's own thermal cracking law, and three options (thermal cracking in the catalyst bed; catalytic light gas from read yields; nothing).

## Open items

- Owner: the form (A1, A2, B, C of the review's section 4).
- The patent tables of the review's section 3a are an agent's extractions: to be checked on the page before a constant is fixed.

## History

- 2026-12-25: found while planning the pressure swing adsorption unit (its loops' gas was too pure). Owner: "That's not good". The laws and records read; the review written.
- 2026-12-25: the literature read returned. Methane and ethane are thermal; clean acid cracking makes propane and mostly isobutane; a fixed-bed residue unit makes 1.6 to 1.9 wt % of C1 to C4 (the mod's thermal law gives 0.8 to 1.2 there); a gas oil hydrotreater 0.04 to 0.35 wt %. Review section 3a added; option B split into the kernel's light end (B1) and a mild cracking term (B2); recommendation A1 with B1.
- 2026-12-25: handed to the thread of the readings, acid removal and catalyst life batches. Section 3b added: the oil's time in each bed and its temperatures from the solver give 0.76 wt % of gas on residue, 0.29 and 0.24 on gas oil, none on diesel.
