# Catalyst: pellet, diffusion, activity, coke and wear

Up: [code guide](README.md)

`science/catalyst/` holds a catalyst as pure code: its design and records ([materials.md](materials.md), the catalyst
records), the pellet a design makes, diffusion in its pores, its activity as it wears, its coke, a bed section's wear over a step
and a burn. No Minecraft or engine class, no property call: the oil's viscosity, its density and the dissolved hydrogen are
arguments. SI inside. The formulas are the law check's (`tools/catalyst-law/law.mjs`), and `CatalystLawFixtureTest`
holds them to its fixture at a relative 1e-9. The run of a zone over time (bed solve, deposit rates, wear) is the
reactor's (`science/reactor`, package K3), not this package's.

## The pellet

`Pellet.of(design, catalog)` gives a `Pellet`, derived and never saved:

- **Texture.** A design's `texture` says what its pore volume, pore diameter and macropore share describe.
  - `support` (the default, a shop design): the oxides take their own volume out of the support's pores, and the surface stays per kg of support (`onSupport`).
  - `finished`: a source printed the finished catalyst's texture.
  - A finished pore volume under 0.15 cm³/g is refused.
- **Densities.** Porosity from the support's skeleton density; pellet and bulk density.
- **Form.** The bed void and the length (volume over outer surface) by form, `Pellet.shape(form)`:
  - sphere, cylinder and trilobe as read;
  - quadrilobe and ring derived as the trilobe is.
- **Sites.** The base metal's cover of one layer (the support's atoms per m²). Its dispersed share is capped at one layer, or 1.6 layers for a chelated preparation, and counted as molybdenum trioxide of equal atoms. It is multiplied by the promoter's curve, whose maximum is at a ratio of 0.3; each promoter oxide is counted by its own formula mass (the phase record).
- **Functions.** `direct`, `hydrogenation` and `hydrogenSulfide` against nickel-molybdenum come from three things:
  - the pair (nickel, cobalt, nickel-tungsten);
  - the preparation and phosphorus, of which the larger counts;
  - for hydrogenation, its own promoter curve and the top layer's share.
- **Cracking activity.** `CatalystSupport.crackingActivity(design)`, relative to amorphous silica-alumina: 0 with no kernel;
  else the kernel's `activity × (zeolite share / reference_share)^share_power` (zeolite Y in alumina 1.35 at 0.2, power
  0.29, CATALYST_COMPOSITION_PLAN.md 3.8). The trickle bed multiplies the hydrocracking record's rate by it.
- **Other fields:**
  - `demetallation`: the sites, which is the law check's form;
  - `acidSites`: mol per kg, the support's acid sites times the share that is not oxide, plus a zeolite's framework aluminium
    (it serves the balance with the metals and the nitrogen, not the cracking rate);
  - `crushStrength`: `σ0 exp(−b ε)`;
  - `limitKelvin`: the support's largest temperature.

## Diffusion and effectiveness

`PoreDiffusion` provides:

- `hindrance(λ)`: `(1 − λ)^3.5`, and 0 from λ = 1.
- `moleculeDiameter(M, ρ)`.
- `bulk(T, μ, d)`: Stokes and Einstein.
- `effective(D, pellet, d, mesopore)`: the macropores (100 nm) and the mesopores in parallel, over the tortuosity 1.4.
- `modulus` and `effectiveness`: `tanh φ / φ`, with `tanh` from its exponential and 1 below φ = 1e-6.

A rate constant here is m³ per kg of catalyst per second.

## Activity

`CatalystState` is one bed section's wear, in kg per kg of fresh catalyst: coke, nickel, vanadium, the metal in the pore mouth
layer, the mouth layer's share (0 until the first step), and the sintered share, sulfided share and process hours.

`Activity.of(pellet, state, cokeReference)` gives:

- the coke's cover, one for every function;
- the mouth layer's fill, and the core and mouth pore diameters as the coke and the deposit narrow them;
- the share the metals cover: of the open pore volume, and at least the mouth layer's;
- `sites`: the share of the fresh sites that works for sulfur, nitrogen, saturation and cracking, times sulfided and unsintered;
- `metalSites`: what the metals' and the asphaltenes' laws read;
- `effective(D, pellet, d)`: the mouth layer and the core in series.

## Coke

`CokeLaw`:

- `level(pellet, reference, asphaltenes, hydrogenRatio, T)` gives the level at the reference condition (the cover is counted against it) and the level at the condition. The level is calibration 3's:
  - the square root of the surface over 200 m²/g;
  - a weak hydrogenation term;
  - a feed term saturating in the asphaltenes;
  - the dissolved hydrogen against 380 °C and 12 MPa, to the power −0.5;
  - 27.1 kJ/mol.
- `start(level)`: three quarters of the level on a fresh bed section.
- `step(coke, level, hours, open)`: the exact exponential toward the level with 60 h, never above the open pore volume.

## Wear and the burn

- **Inputs.** `Wear.Conditions` carries everything for one step:
  - the temperature, the oil's viscosity and the wetted share;
  - the residence on the bed section and the oil per kg of catalyst over the step;
  - the hours, and the coke level and its reference level;
  - the three rates (free vanadium, free nickel, asphaltenes) and the clusters' diameter.
- **One step.** `Wear.step(pellet, state, classes, metal, conditions)` is `pass` then `lay`.
  - `pass`: each metal class's removal with its effectiveness, and the asphaltenes the bed section converts. A deposit the open pores cannot take is scaled away and stays in the oil.
  - `lay`: the mouth layer's share is set on the first step. Each class lays its deposit over its own shell, and the mouth layer takes its share of each. The metals are counted by metal, and the coke goes toward its level.
  - `Step.notRemoved` is what the oil carries to the next bed section.
  - There is no rounding: an item carries its bed section's state exact.
- **`Wear.sinter`.** Above the limit temperature, first order in what is left, (T − limit) / 50 K per 100 h. It never reverses.
- **`Wear.sulfide`.**
  - Above 503.15 K with hydrogen sulfide in the gas, the sulfided share rises toward 1 with 10 h.
  - In hot gas without hydrogen sulfide it falls with 1000 h.
  - The sulfur moved is `sulfurDemand` per share: two per base metal atom and one per promoter atom.
- **`Regeneration.burn(pellet, state, T, hours)`.** Coke and the sulfided share go to 0, sintering applies above the limit, and a chelated preparation is standard again. The metals, the mouth layer and the sintered share stay.
- **`Regeneration.spent`.** True when the pore mouth is closed (the mouth layer full) or no pore volume is open.

## The item and the shop

Batch 2026-12-12-catalyst-item-shop (C1), outside `science/`:

- **`world/item/CatalystItem`** (`icheme:catalyst`): 100 kg an item, 64 to a stack. Two components, `ModItems.CATALYST_DESIGN` and `CATALYST_STATE`; equal stacks stack. `CatalystItem.stack` and `fresh` put a normalised state on the item; `whole` says both components are there. A stack with no design is blank.
- **`CatalystDesignCodec`**: the design by value with `CatalystJson`'s keys; at most 8 phases; a value `CatalystDesign.checked` refuses fails the component. No catalog check: the shop and the reactor check the ids.
- **`CatalystStateCodec`**: every field exact; `normal` writes a `-0.0` as `0.0`, so equal states stack. Items of one slice carry one state bit for bit.
- **`CatalystShopBlockEntity`**: at most 32 named designs (`CatalystShopTags`, unread entries kept) and two slots (`CatalystShopSlots`); no update tag. `CatalystShopMenu` gates the actions and shows its slots only on the screen's Make and Regenerate pages (`showSlots`, `Slot.isActive`); `CatalystShopGeometry` places them in one block under the tabs.
- **`network/CatalystShopNetwork`**: Save design, Delete design, Make, Regenerate and Answer, handled at once and answered on every path. `Designs`, the shop's list (at most 32, `writeEntries`/`readEntries`, bounded on both sides), follows every accepted Save and Delete to the players who have the shop open; the menu's opening data carries it too. The server checks a design again (`checked`, `CatalystCatalog.check`, `Pellet.of`). Regenerate is `Regeneration.burn` at `BURN_KELVIN` for `BURN_HOURS`; a spent catalyst is refused.
- **`science/reactor/CatalystTrial`** (C1.6): a design on three standard feeds made of the catalog's cuts by boiling range (diesel 250 to 370 °C, vacuum gas oil 370 to 550 °C, atmospheric residue above 370 °C), each with pure hydrogen, through one 7 m zone 1 m across, held at the feed's temperature (`Held`: the engine's phases, no rise, as a pilot reactor); one `BedSolve` on the fresh sulfided catalyst and its `BedLife` over 20 000 h in 500 h steps, ended where `Regeneration.spent`. A design or solve refusal is a `Refused` with its reason.
- **`client/gui/common/CatalystTestRunner`**: the Test page's thread, in `SimulatorRunner`'s form: one run at a time, outcomes published feed by feed, stopped by an edit (`cancel`), a new run or `close`. It reads and writes no process state and sends nothing.
- **`client/gui/common/CatalystShopColumn`, `CatalystShopDraft`, `PelletGlass`** (C2, option A): the four pages' rows, the frame's places (a compact screen, under 375 px, shows the door or the glass behind two keys), the draft's entries read exactly back into a design, and the glass: the pellet's section with the metals' reach, one pore to scale with three molecules, the properties and sites table, the Test page's stacked entries. `client/gui/screens/inventory/CatalystShopScreen` puts them on `KitDoor`; a press waits on the column's last row (or the display) until `menu.answer()` changes.

## Tests

| Test | What it holds |
|---|---|
| `CatalystLawFixtureTest` | The fixture (a byte-equal copy of `tools/catalyst-law/catalyst-law.json`, named in its constant `FIXTURE`) at 1e-9: every pellet; the reference design record; effectiveness; the coke levels; the wear case's steps of the one state a zone keeps (the fixture's `slices`, 1); the constants |
| `CatalystDesignTest` | Range refusals name their field; equal designs are equal and read back equal; the texture's two readings and the finished pore volume's floor |
| `WearTest` | 10 000 random steps keep the deposit and coke in the pores; a deposit the pores cannot take stays in the oil; a burn takes coke and sulfide, never metals; sulfiding and its loss |
| `CatalystCatalogTest` | The records ([materials.md](materials.md)) |
| `CatalystComponentCodecTest`, `CatalystShopTagsTest`, `CatalystShopNetworkCodecTest`, GameTest batch `catalyst` | The components' exact round trips; the shop's saved designs and corpus image `compat/catalyst-shop/`; the shop's wire; Make, Regenerate and a save on a world |
| `CatalystTrialTest`, `CatalystTestRunnerTest`, `CatalystShopColumnTest` | The feeds' cuts; the reference catalyst on the three feeds; a refused design solves nothing; the runner's order, cancel and close; the pages' English lines, fit, unmoved widgets, reader keys, compact panes, the draft's exact read-back and the glass inside its box |

When the law check's fixture changes, run `node tools/catalyst-law/records.mjs` (the catalytic records' constants),
copy the fixture here byte for byte, and rerun these tests.

**Snapshot:** 2026-12-21 (batch 2026-12-12-catalyst-records, K2; batch 2026-12-12-catalyst-item-shop, C1, C1.6 and C2).
