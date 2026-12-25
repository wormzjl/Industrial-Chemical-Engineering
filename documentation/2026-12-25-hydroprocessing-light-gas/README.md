# 2026-12-25 hydroprocessing light gas

Lanes: flowsheet and control (`science/reaction`), runtime (`science/reactor`), thermo (reaction records). Class: PHYSICS. Branch: `claude/frosty-villani-2d3466` (review only).

## Purpose

The mod's hydroprocessing laws make hydrogen sulfide, ammonia and, from hydrocracking, butanes and heavier; no methane, ethane or propane. A recycle gas then stands at 98 % hydrogen where a real one is 80 to 84 %. This batch reviews the gap and proposes how to close it.

## Status

Review written; the owner's choice of form is open. No code.

## Documents

- [LIGHT_GAS_REVIEW.md](LIGHT_GAS_REVIEW.md): the expected behaviour, what the code does, what the missing gas is worth by the mod's own thermal cracking law, and three options (thermal cracking in the catalyst bed; catalytic light gas from read yields; nothing).

## Open items

- Owner: the form (A1, A2, B, C of the review's section 4).
- A literature read of real light gas yields is running; its figures replace the recalled ones.

## History

- 2026-12-25: found while planning the pressure swing adsorption unit (its loops' gas was too pure). Owner: "That's not good". The laws and records read; the review written.
