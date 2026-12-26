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

  Sulfur runs on both routes; nitrogen, saturation and the oil's acids run on hydrogenation alone.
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
- `effective(D, pellet, d, mesopore)`: the macropores (100 nm) and the mesopores in parallel, over the tortuosity 1.4. `open(pellet, d, mesopore)` is the part of it that no temperature changes.
- `modulus` and `effectiveness`: `tanh φ / φ`, with `tanh` from its exponential and 1 below φ = 1e-6.

A rate constant here is m³ per kg of catalyst per second.

## Activity

`CatalystState` is one bed section's wear, in kg per kg of fresh catalyst: coke, nickel, vanadium, the metal in the pore mouth
layer, the mouth layer's share (0 until the first step), the sintered share, sulfided share and process hours, the reduced
share, and `hardened`: the share of the sites that coke has hardened on.

`Activity.of(pellet, state)` gives:

- what the coke leaves, one for every function: the held coke's cover (0.4 at `CokeLaw.covered(surface)`, 17.9 g per 100 g on 200 m²/g, at most 0.6), times the sites it has not hardened on;
- the mouth layer's fill, and the core and mouth pore diameters as the coke and the deposit narrow them;
- the share the metals cover: of the open pore volume, and at least the mouth layer's;
- `sites`: the share of the fresh sites that works for sulfur, nitrogen, saturation and cracking, times sulfided and unsintered;
- `metalSites`: what the metals' and the asphaltenes' laws read;
- `effective(D, pellet, d)`: the mouth layer and the core in series; `effective(pellet, d)` gives it as a function of `D`, for a march that calls it often.

## Coke

`CokeLaw`:

- `level(pellet, reference, asphaltenes, resins, hydrogenRatio, T)` gives the held coke's `level` and the `hardening` (1/h), with calibration 3's constants:
  - the clearing `r`: the dissolved hydrogen against 380 °C and 12 MPa, times the pellet's sites against the reference catalyst's (1 at most), over 0.965. The sulfide's sites split the hydrogen, which keeps the surface round them clear;
  - the precursors: 0.25 for an oil with neither asphaltenes nor resins, toward 1 for a residue, times 17.7 kJ/mol;
  - `level`: the whole layer (31.7 g per 100 g on 200 m²/g, with the square root of the surface) times the precursors over `1 + r²`. With no hydrogen or no sites it is the whole layer;
  - `hardening`: 7.90e-5 an hour times the precursors over `r + 0.06`.
- `step(coke, level, hours, open)`: the held coke's exact exponential with 60 h toward the level, up or down, or toward full pores where they hold less. More hydrogen takes held coke back.
- `harden(hardened, hardening, hours)`: first order in the sites left. Hydrogen slows it and gives nothing back; a burn does.

## Wear and the burn

- **Inputs.** `Wear.Conditions` carries everything for one step:
  - the temperature, the oil's viscosity and the wetted share;
  - the residence on the bed section and the oil per kg of catalyst over the step;
  - the hours, the held coke's level and the hardening (0 where no oil passes);
  - the three rates (free vanadium, free nickel, asphaltenes) and the clusters' diameter.
- **The deposit's room.** `lay` holds what it lays to the pore volume open in the state at its own oil, since `zoneStep` scales the solve's oil and its pass may be of an earlier state.
- **One step.** `Wear.pass(pellet, state, classes, metal, conditions)`, then `Wear.lay` of that pass.
  - `pass`: each metal class's removal with its effectiveness, and the asphaltenes the bed section converts. A deposit the open pores cannot take is scaled away and stays in the oil.
  - `lay`: the mouth layer's share is set on the first step. Each class lays its deposit over its own shell, and the mouth layer takes its share of each. The metals are counted by metal, the coke goes toward its level and hardens on its share of the sites.
  - What `pass` did not remove (`Pass.removed`, by class) the oil carries to the next bed section.
  - There is no rounding: an item carries its bed section's state exact.
- **`Wear.sinter`.** Above the limit temperature, first order in what is left, (T − limit) / 50 K per 100 h. It never reverses.
- **`Wear.sulfide`.**
  - Above 503.15 K with hydrogen sulfide in the gas, the sulfided share rises toward 1 with 10 h.
  - In hot gas without hydrogen sulfide it falls with 1000 h, and the metal it leaves is `CatalystState.reduced`: neither sulfur nor oxygen.
  - `CatalystState.sulfidedTo(share)` moves the shares: a rise takes the reduced metal first, then the oxide. Activity reads reduced metal as not sulfided.
  - The sulfur moved is what a full catalyst holds (`sulfurByRole(...).total()`) per share: two per base metal atom and one per promoter atom.
- **`Regeneration.burn(pellet, state, T, hours)`.** Coke, the sites it hardened on, the sulfided and the reduced share go to 0, sintering applies above the limit, and a chelated preparation is standard again. The metals, the mouth layer and the sintered share stay.
- **Plugged and spent.** `Regeneration.freeCarrier(reactions)` is the free metal carriers' diameter: the smallest fixed size of the `demetallation` records (1.5 nm in the catalog), 0 where none has one.
  - `plugged(pellet, state, freeCarrier)`: the state as it stands has its mouth pore at most `freeCarrier / PLUG_RATIO` (0.9, where the hindrance leaves the carriers 3.2e-4 of their diffusivity), or no pore volume open.
  - `spent(pellet, state, freeCarrier)`: still `plugged` after the shop's burn (`SHOP_KELVIN` 723.15 K for `SHOP_HOURS` 12 h), so no burn can open it. The shop refuses to regenerate a spent catalyst, and the Test page's run (`CatalystTrial`) ends at the hour the zone is first `plugged`.
- **Mixing.** `CatalystState.mean(states, masses)`: every deposit, the sintered and sulfided shares and the hours weighted by mass; the mouth share weighted over the parts where it is set. One part, or equal parts, give that state to the bit. A reactor zone's load uses it.

## Bookkeeping for the reactor

Package W3 (part A) gives `ReactorOperation` the masses and gases a zone's catalyst takes or gives, so the ledger closes:

- **Sulfur held.** `Wear.sulfurByRole(design, catalog)` gives what a fully sulfided catalyst holds: the base metal's (two per atom: MoS2, WS2) and the promoter's (one per atom), `SulfurHeld(base, promoter)`, kg per kg.
- **Sulfiding.** `Wear.sulfiding(held, state, to, kg)` gives a `Conversion(made, solid)`: the gases made by compound id, signed, and the catalyst's own mass change, the two summing to 0.
  - A rise on reduced metal, first: Mo + 2 H2S → MoS2 + 2 H2; Ni + H2S → NiS + H2. No water.
  - A rise on the oxide: MoO3 + 2 H2S + H2 → MoS2 + 3 H2O on the base metal; NiO + H2S → NiS + H2O on the promoter. The form on two shares, `sulfiding(held, from, to, kg)`, takes every rise as oxide.
  - A fall in hot gas without hydrogen sulfide: S + H2 → H2S per atom, the metal left reduced.
  - `Regeneration.sulfidingHeat(held, state, to, kg, gasFormation, solids)` is the move's heat; a strip and a rise back sum to 0.
- **A zone's step.** `Wear.zoneStep(pellet, state, classes, pass, solved, hours, ...)` is one step of the unit's cadence: the metals and coke laid from the cycle's bed solve, scaled to the step's hours, then `sinter` and `sulfide` at the zone's temperature. It returns `ZoneStep(state, sulfiding)`.
- **Coke's make-up.** `Regeneration.COKE_CARBON` 0.85 by mass, hydrogen at `COKE_HYDROGEN_PER_CARBON` 1 atom a carbon (`COKE_HYDROGEN`, 0.0713), the rest sulfur (`COKE_SULFUR`, 0.0787; Gualda 1996). Nitrogen is not carried.
- **A burn's step.** `Regeneration.burnStep(pellet, state, kg, carbonDioxide, carbonMonoxide, kelvin, hours, ...)` burns the coke's carbon as the wall's surface steps give it, its hydrogen to water and its sulfur to sulfur dioxide in proportion, and the sulfide in the coke's proportion (all of it with the last coke), the reduced metal turning to its oxide beside it. A carbon within 1e-12 of what the coke holds is the last step. It returns `BurnStep(state, conversion, heat)`, the heat in J at 298.15 K, released above 0. A burn run to its end leaves the state `burn` gives.
- **Solid heats.** `SOLID_HEAT` by phase id, J per mole of sulfur, sulfide to oxide, solids only: molybdenum −255 kJ, tungsten −317 kJ, nickel −158 kJ, cobalt −155 kJ (recalled standard values, to be sourced). `solidHeats(design, catalog)` weights each role's phases by the sulfur they hold, giving `SolidHeats(base, promoter, baseOxide, promoterOxide)`; the last two are the oxides' own formation enthalpies (`OXIDE_HEAT`, recalled as well), for reduced metal.

## The item and the shop

Batch 2026-12-12-catalyst-item-shop (C1), outside `science/`:

- **`world/item/CatalystItem`** (`icheme:catalyst`): 100 kg an item, 64 to a stack. Two components, `ModItems.CATALYST_DESIGN` and `CATALYST_STATE`; equal stacks stack. `CatalystItem.stack` and `fresh` put a normalised state on the item; `whole` says both components are there. A stack with no design is blank.
- **`CatalystDesignCodec`**: the design by value with `CatalystJson`'s keys; at most 8 phases; a value `CatalystDesign.checked` refuses fails the component. No catalog check: the shop and the reactor check the ids.
- **`CatalystStateCodec`**: every field exact; `normal` writes a `-0.0` as `0.0`, so equal states stack. Items of one slice carry one state bit for bit.
- **`CatalystShopBlockEntity`**: at most 32 named designs (`CatalystShopTags`, unread entries kept) and two slots (`CatalystShopSlots`); no update tag. `CatalystShopMenu` gates the actions (its player slots and shift-click are `OwnSlotsMenu`'s, as the feeder's and the loading menu's) and shows its slots only on the screen's Make and Regenerate pages (`showSlots`, `Slot.isActive`); `CatalystShopGeometry` places them in one block under the tabs.
- **`network/CatalystShopNetwork`**: Save design, Delete design, Make, Make adsorbent (`MakeAdsorbent`: a record's id and a count, `AdsorbentItem.stack` into the output slot), Regenerate and Answer, handled at once and answered on every path. `Designs`, the shop's list (at most 32, `writeEntries`/`readEntries`, bounded on both sides), follows every accepted Save and Delete to the players who have the shop open; the menu's opening data carries it too. The server checks a design again (`checked`, `CatalystCatalog.check`, `Pellet.of`). Regenerate is `Regeneration.burn` at `BURN_KELVIN` for `BURN_HOURS`; a spent catalyst is refused.
- **`science/reactor/CatalystTrial`** (C1.6): a design on three standard feeds made of the catalog's cuts by boiling range (diesel 250 to 370 °C, vacuum gas oil 370 to 550 °C, atmospheric residue above 370 °C), each with pure hydrogen, through one 7 m zone 1 m across, held at the feed's temperature (`Held`: the engine's phases, no rise, as a pilot reactor); one `BedSolve` on the fresh sulfided catalyst and its `BedLife` over 20 000 h in 500 h steps, ended where `Regeneration.spent`. A design or solve refusal is a `Refused` with its reason.
- **`client/gui/common/CatalystTestRunner`**: the Test page's thread, on `TrialRunner`, in `SimulatorRunner`'s form: one run at a time, outcomes published trial by trial, stopped by an edit (`cancel`), a new run or `close`. `AdsorbentTestRunner` is the adsorbent's on the same base. It reads and writes no process state and sends nothing.
- **The Test page and the wire.** The Test page runs `CatalystTrial` on the client (no packet). The saved designs travel in the menu's opening data and in `Designs`; a design on the item travels by value in `CatalystDesignCodec`.
- **`client/gui/common/CatalystShopColumn`, `CatalystShopDraft`, `PelletGlass`** (C2, option A): the four pages' rows, the frame's places (a compact screen, under 375 px, shows the door or the glass behind two keys), the draft's entries read exactly back into a design, and the glass: the pellet's section with the metals' reach, one pore to scale with three molecules, the properties and sites table, the Test page's stacked entries. `client/gui/screens/inventory/CatalystShopScreen` puts them on `KitDoor`; a press waits on the column's last row (or the display) until `menu.answer()` changes. The draft is kept when the screen closes; the catalog's reference designs stand under the saved ones; Copy from item reads the catalyst in the hand, then the input slot. Make carries no delivery of its own: it is the design's, set on the Design page.
- **The adsorbent's pages** (batch 2026-12-25-pressure-swing-adsorption, C): `CatalystShopColumn.Product`, two keys in the title strip (`productKeys`), chooses what the shop makes and which pages it has (no Regenerate for an adsorbent). `AdsorbentShopColumn` builds the adsorbent's Design (a process picks its adsorbent), Test and Make rows; `IsothermGlass` draws the feed gases' pure isotherms at 25 °C and the entries of both pages with `PelletGlass.test`. A feed gas with no site or no rate in the record stands under Not adsorbed (`AdsorbentShopColumn.Gases`). The product and the process live in the client beside the draft; nothing of them is saved on the block. The Test page runs `AdsorbentTrial` ([adsorption.md](adsorption.md)) on the client.

## A reactor zone's catalyst

Package W3.1 to W3.3: a trickle-bed reactor's zones hold catalyst as a bulk solid in the unit's facts (`ReactorUnit.Zone`: kg, design, one state), loaded and unloaded as whole items.

- **`runtime/fluid/ReactorCatalyst`**, the authority's holder, over the facts:
  - `capacity(reactor, zone, design)`: floor(π/4 · d² · zone height · the design's bulk density / 100 kg) items.
  - `load` takes whole items up to the capacity, into an empty zone or one holding the same design (the design interned). The zone's state becomes `CatalystState.mean` by mass.
  - `unload` gives up to a stack at the zone's state and takes exactly n × 100 kg; an emptied zone is `Zone.EMPTY`. Items are the mass over 100 kg rounded down; a mass under one item stays, logged.
  - A reactor whose removal is queued takes no load.
  - `running(reactor)`: the last cycle took feed, hydrogen or quench (`Shown.intake()`); it is the only refusal, and every move checks it. A stopped bed holds no heat and no gas in this model, so there is nothing to cool or vent. A reactor with no cycle yet counts as stopped.
  - `zone(reactor, zone)`: an `IItemHandler`, slot 0 insert only, slot 1 extract only. `takeAll` empties every zone into stacks for the removal drop.
  - A reactor not yet booked reads an empty unit through `ReactorCut.unit`.
- **`FluidWorldAuthority`**: `reactorCatalyst`, `reactorZones`, `reactorCatalystItems`, `reactorCatalystCapacity`, `reactorRunning`, `takeReactorCatalyst`. Every load and unload marks the save and calls the hook of `ReactorCatalyst.changed(LongConsumer)`.
- **`world/inventory/ReactorCatalystMenu`** (`icheme:reactor_catalyst`, opening data: origin, reach, unit): (on `BedSlotsMenu`, the base it shares with the adsorber set's menu) the selected zone's input and output slots and the player's 36, placed by `ReactorCatalystGeometry`. Items put in the input go to the zone at once; what it does not take stays, is offered again each tick to the zone selected, and returns on close. A swap key on the output goes through `clicked`, so every way out of that slot takes the items from the zone once (the class note walks each `ClickType`). A menu button selects the zone. Five data slots: zone, zone count, items, whether the reactor runs, capacity.
- **Opening.** `FluidNetwork.openReactorCatalyst(player, origin, reach, unit)` on the server. `reactor_catalyst_open` (a device page's container) is the page's request: the server finds the reactor from the page's own menu and tells a player out of reach to stand at it. Client: `ReactorCatalystScreen.request(container)`.
- **`client/gui/common/ReactorCatalystLayout`, `client/gui/screens/inventory/ReactorCatalystScreen`**: the feeder's door size. Load and Unload groups, the Zone keys under them (two a row, up to the trickle bed's four beds), the Catalyst column (the design's name, items held, capacity), and the message display (`Message`): ready, running, the zone full or holding another design, with what to do in its hover.
- **Removal.** `StructureRegistration.drop` drops every zone's items, whole, when a trickle-bed reactor is removed.

## Tests

| Test | What it holds |
|---|---|
| `CatalystLawFixtureTest` | The fixture (a byte-equal copy of `tools/catalyst-law/catalyst-law.json`, named in its constant `FIXTURE`) at 1e-9: every pellet; the reference design record; effectiveness; the coke levels; the wear case's steps of the one state a zone keeps (the fixture's `slices`, 1); the constants |
| `CatalystDesignTest` | Range refusals name their field; equal designs are equal and read back equal; the texture's two readings and the finished pore volume's floor |
| `WearTest` | 10 000 random steps keep the deposit and coke in the pores; a deposit the pores cannot take stays in the oil; a burn takes coke and sulfide, never metals; sulfiding and its loss |
| `CatalystCatalogTest` | The records ([materials.md](materials.md)) |
| `CatalystComponentCodecTest`, `CatalystShopTagsTest`, `CatalystShopNetworkCodecTest`, GameTest batch `catalyst` | The components' exact round trips; the shop's saved designs and corpus image `compat/catalyst-shop/`; the shop's wire; Make, Regenerate and a save on a world |
| `CatalystBookkeepingTest` | Sulfiding and burn conversions close their mass; the solid heats; `mean` |
| `ReactorCatalystTest`, `ReactorCatalystLayoutTest`, GameTest batch `reactor` (`ReactorCatalystGameTests`) | Capacity, one design a zone, the mean on a load, unload and reload to the bit, no move while it runs; the loading screen's fit and lines; load and unload through the handler on a world and the removal drop |
| `CatalystTrialTest`, `CatalystTestRunnerTest`, `AdsorbentTestRunnerTest`, `CatalystShopColumnTest` | The feeds' cuts; the reference catalyst on the three feeds; a refused design solves nothing; the runner's order, cancel and close; the pages' English lines, fit, unmoved widgets, reader keys, compact panes, the draft's exact read-back and the glass inside its box |

When the law check's fixture changes, run `node tools/catalyst-law/records.mjs` (the catalytic records' constants),
copy the fixture here byte for byte, and rerun these tests.

**Snapshot:** `e88b2d8d1`, 2026-12-26 (batch 2026-12-25-pressure-swing-adsorption).
