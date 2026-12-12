# Catalyst and reactor screens: the option sheets

Batch `2026-12-11-catalyst-trickle-bed`, 2026-12-12. The content of the three sets of option sheets the owner picks from before a screen is built: the reactor designer in the process simulator (work plan S2.1), the catalyst shop (C2.1) and the built reactor's Overview (W4.5). They are brought forward so that the picks are in before the build reaches S2, C2 and W4.

- The sheets are prototypes: illustrative data, drawn with the render tool's own rows, no builder, no screen, no `en_us.json` line. After a pick the rows move to the builder of that package and the options leave the tool (`gui-creation` skill, `references/recipes.md` section 1).
- Every sheet: 464 by 254 GUI px, the light and the dark door side by side, the game's font. A column taller than its view is also drawn scrolled to its end.
- Labels are written out in full (no "Temp.", no "ΔT"); units, tags (TI-1, FV-1) and acronym names stay. Boxes 46 px and units in one line down a column (`Column.BOX`, `Column.UNIT`).
- The sample is a diesel hydrotreater on the medium crude's diesel at 6 MPa, 1.67 per hour and 400 Nm³ of gas per m³ of oil. Its numbers are illustrative: a sheet shows a layout, not a result. Where the law check's reference run has the case they are near it (product sulfur about 10 mg/kg at 345 °C on the chelated nickel catalyst, 72 Nm³/m³ of hydrogen, a residue run of 700 h); the diesel run's length and the zone rises are not from a run.
- **The reactor only simulates** (the owner, 2026-12-12: "reactor only do simulation, not solving against a target!"; "it's user's job to setup the reactor and the system only resolves it"). Every entry on these sheets is something the player sets (a size, a catalyst, a flow, a pressure); every other number is what the model gives for that setup. No sheet has a target, a mode that holds a temperature, or a key that sizes the reactor.
- **Inert packing does not count** (the owner, 2026-12-12: "inert packing do not count"; "Reactor top and bottom will include these zones"). Every vessel drawing shows a layer of inert packing above zone 1 and one under the last zone, in a neutral grey ball pattern unlike any catalyst's. It has no number, no callout, no value, no line in a table, and no entry anywhere; the bed height axis starts at the top of zone 1 and ends at the bottom of the last zone. Zone 1 of the sample is a catalyst (a ring with molybdenum and nickel, named "NiMo ring" so that it does not read as packing) and is drawn as the other catalyst zones are.

## 1. The sample every sheet draws

| Item | Value |
|---|---|
| Reactor | R-201, diesel hydrotreater. Inside diameter 2.4 m. Three zones, top to bottom: 2.0 m, 6.0 m, 8.0 m (16.0 m of bed) |
| Catalysts | Zone 1: "NiMo ring" (ring, 4.8 mm, gamma alumina, pore volume 0.80 cm³/g, pore 18 nm, macropores 20 %, molybdenum oxide 6 wt%, nickel oxide 1.5 wt%). Zones 2 and 3: "NiMo trilobe" (trilobe, 1.3 mm, gamma alumina, 0.55 cm³/g, 9.0 nm, molybdenum oxide 20 wt%, nickel oxide 4.5 wt%, phosphorus 1.5 wt%, chelated). Third library entry: "CoMo trilobe" (trilobe, 1.3 mm, molybdenum oxide 15 wt%, cobalt oxide 3.1 wt%) |
| Distributors | Under zone 1: no quench. Under zone 2: quench, valve FV-1, flow set 5200 Nm³/h, opening 46 %, pressure drop 3.1 bar; the stream under it is at 352.0 °C |
| Thermowells | Six points, TI-1 to TI-6, at 1.0, 3.0, 6.0, 8.5, 12.0 and 15.5 m of bed from the top: 346.2, 351.8, 359.6, 353.4, 361.9, 366.3 °C |
| Operating point | Inlet 345.0 °C; outlet 366.8 °C; outlet pressure 60.0 bar; pressure drop 1.9 bar; weighted average bed temperature 357.4 °C; zone rises 1.6, 13.2 and 14.4 K |
| Product | Feed sulfur 1.02 wt%; product sulfur 9.6 mg/kg; nitrogen removed 78 %; hydrogen consumed 71 Nm³/m³ |
| Catalyst life | The setup as it stands, held for 8000 process hours: product sulfur 9.6 mg/kg at the start, 31 after 4000 h, 88 after 8000 h; sulfur activity left 0.62; metals taken up 0.4 g per 100 g; pressure drop 1.9 bar rising to 2.3. Nothing is raised to hold a product: the player sees the drift and changes the setup |
| Temperature profile | From 345.0 °C at the top: 346.6 at 2.0 m; 359.8 at 8.0 m; the quench steps it down to 352.0; 366.8 at 16.0 m (the outlet reading). Curved as a first-order rise: steep at each zone's top, flat at its end |

## 2. Set 1: the reactor designer (the simulator's unit door)

**Frame.** The simulator's unit door as the desalter's draws it (`SimulatorRender -Donly=desalter`): the title plate "Trickle-bed reactor" and the theme key; a row of tabs; the message display ("Solved."); the door column at the left in its scrolling view (128 px high at this size); the glass at the right; the footer with Close and the display keys (Mole, °C, bar, /h). Tabs, in order: Reactor, Catalyst, Profiles, Catalyst life, Streams, Sizing. The current tab is latched. Six tabs share the row's width; a tab's text never cuts.

The two options differ in what the glass shows. The column is the same in both.

### 2.1 The column, by tab

| Tab | Rows, top to bottom |
|---|---|
| Reactor | Group **Name**: entry "R-201". Group **Vessel**: entry Diameter 2.4 m; entry Outlet pressure 60.0 bar. Group **Zones**: for each zone a setting with steppers "Zone 1 height" 2.0 m, "Zone 2 height" 6.0 m, "Zone 3 height" 8.0 m, each followed by a choice row with the zone's catalyst name (a press opens the Catalyst tab on that zone); a button row "Add zone", "Remove zone". Group **Distributors**: per gap a two-position selector "Under zone 1" Plain / Quench and "Under zone 2" Plain / Quench; under a quench: entry Flow set 5200 Nm³/h, entry Valve capacity 12000 Nm³/h. Group **Thermowells**: setting Points 6; a button "Space evenly"; entry "Selected point" 8.5 m. The selected zone's rows and the selected point carry the kit's selection mark; they are the zone and the point marked on the glass |
| Catalyst | Group **Zone 2** (the selected zone; keys "<" and ">" step through the zones): choice rows of the library, the zone's one marked: "NiMo ring", "NiMo trilobe", "CoMo trilobe"; buttons "Copy from item", "Copy from shop". Group **NiMo trilobe** (the marked design, readings): Form "Trilobe 1.3 mm"; Surface area 244 m²/g; Pore diameter 9.0 nm; Molybdenum oxide 20.0 wt%; Nickel oxide 4.5 wt%; To load 18.6 t (186 items) |
| Profiles | Group **Curve**: six latched keys, two a row: Temperature, Sulfur, Nitrogen, Conversion, Hydrogen pressure, Pressure. Temperature is latched. Group **Bed** (readings): Inlet temperature 345.0 °C; Outlet temperature 366.8 °C; Weighted average bed temperature 357.4 °C; Pressure drop 1.9 bar; Product sulfur 9.6 mg/kg; Hydrogen consumed 71 Nm³/m³ |
| Catalyst life | Group **Span**: a setting Hours shown 8000 h (steps of 1000). Group **At the start** (readings): Product sulfur 9.6 mg/kg; Outlet temperature 366.8 °C; Pressure drop 1.9 bar. Group **After 8000 h** (readings): Product sulfur 88 mg/kg; Sulfur activity left 0.62; Metals taken up 0.4 g per 100 g; Pressure drop 2.3 bar; a line "Catalyst not spent" (or "Zone 1 spent at 6200 h" where a zone's pore mouths close) |

The sheets draw the Reactor, Profiles and Catalyst life tabs. Streams and Sizing are the door's existing tabs and are not drawn; Sizing rates the player's reactor against its limits and has no key that sizes it.

### 2.2 Option A: the vessel fills the glass; curves on their own tab

- **Reactor and Catalyst tabs.** The glass shows the vessel's elevation, centred, its height to scale, its width at twice the height's scale and at least 24 px (a 2.4 by 16 m bed is too thin to read at one scale). Heads at both ends; the feed nozzle on the top head, the effluent on the bottom, the quench nozzle on the side at its distributor. Each zone is a band in its catalyst's colour (one colour per library entry, from the kit's palette). A distributor is a line across the vessel, with a small valve symbol outside the shell where it has a quench. Thermowell points are ticks on the left of the shell with their tags. Callouts at the right of the vessel, one line each, joined by a leader: "Zone 1  2.0 m  NiMo ring", "Zone 2  6.0 m  NiMo trilobe", "FV-1  quench  5200 Nm³/h", "Zone 3  8.0 m  NiMo trilobe". The selected zone has a bright outline.
- **Profiles tab.** The glass is one chart across its whole width: bed height on the horizontal axis (0 m at the left, 16 m at the right), the latched curve on the vertical axis (340 to 370 °C), the zones as faint bands with their numbers on top, the quench's step at 8.0 m, the six thermowell points as dots on the curve with their tags. No vessel.
- **Catalyst life tab.** One chart: process hours on the horizontal axis (0 to the hours shown), the product sulfur on the vertical axis (0 to 100 mg/kg), rising from 9.6 to 88 mg/kg as the catalyst ages at the setup as it stands. A second, fainter curve: the pressure drop (1.9 to 2.3 bar) on its own scale at the right. A zone that is spent inside the span is marked with a vertical line and its hour.

### 2.3 Option B: the vessel as a strip, the curve beside it on one height axis

- **Every tab but Catalyst life.** The glass has two parts. Left, a strip about 70 px wide: the same vessel as in A, standing, with its bands, distributor lines, valve symbol and thermowell ticks, no callouts. Right, the rest of the glass: a chart whose vertical axis is the bed height, aligned with the vessel (the top of zone 1 level with the top of the chart), and whose horizontal axis is the latched curve's value. The zones' bands continue faintly across the chart, so a kink in the curve lies beside the distributor that causes it. Thermowell points are dots on the curve at the height of their ticks.
- **Reactor tab.** The chart's place holds the callouts of option A, each at its zone's height ("2.0 m  NiMo ring"), and the temperature curve drawn faintly behind them.
- **Profiles tab.** The curve at full strength, its axis labelled ("Temperature, °C", ticks at 345, 355, 365), the outlet value written at the curve's end.
- **Catalyst life tab.** As option A's: the whole glass is the chart against process hours.

**Picked: B** (the owner, 2026-12-12: "Yes, B, A, B", on the redrawn sheets). Recommended: B. A plant's reactor display puts the bed temperatures beside the vessel for the same reason: the reader sees where each zone and each quench acts without reading an axis of metres.

### 2.4 Sheets of set 1

| File | Shows |
|---|---|
| `reactor-designer-a-reactor` | Option A, Reactor tab, zone 2 selected |
| `reactor-designer-a-profiles` | Option A, Profiles tab, Temperature |
| `reactor-designer-b-reactor` | Option B, Reactor tab, zone 2 selected |
| `reactor-designer-b-profiles` | Option B, Profiles tab, Temperature |
| `reactor-designer-catalyst-life` | The Catalyst life tab (the same in both options) |
| `reactor-designer-catalyst` | The Catalyst tab's column, on option B's glass |

## 3. Set 2: the catalyst shop

**Frame.** A screen of its own at 464 by 254, in the constructor's form: the title plate "Catalyst shop" and the theme key; a row of four tabs (Design, Test, Make, Regenerate); the message display (the design's name and state: "NiMo trilobe: ready to make"); the door column at the left, about 190 px wide, in its scrolling view; the glass at the right; the footer with Close at the left and, on Design, the push buttons "Copy from item" and "Save design" (Save design primary).

### 3.1 The Design tab's column (the same in both options)

- Group **Form**: five latched keys, Sphere, Cylinder, Trilobe, Quadrilobe, Ring (Trilobe latched); entry Size 1.3 mm; entry Length ratio 3.0.
- Group **Support**: a choice row "Gamma alumina" (a press lists the supports).
- Group **Texture**: entry Pore volume 0.55 cm³/g; entry Pore diameter 9.0 nm; entry Macropore share 0 %.
- Group **Metals**: entry Molybdenum oxide 20.0 wt%; entry Nickel oxide 4.5 wt%; a button "Add metal".
- Group **Additives**: entry Phosphorus 1.5 wt%; a button "Add additive".
- Group **Preparation**: a two-position selector Standard / Chelated (Chelated); a two-position selector Oxide / Presulfided (Oxide).
- The last row is the warning line, empty on the sheet, with its room kept.

### 3.2 Option A: the pellet and one pore, the table under them

- Top of the glass, left: the pellet's cross-section (a trilobe outline, filled), with a scale bar "1.3 mm" and, as a darker rim, the shell the metals reach (a rim about a fifth of a lobe deep), labelled "Metals reach".
- Top of the glass, right: one pore in section, a channel between two walls, with a scale bar "9.0 nm", and three round molecules drawn to the pore's scale, each labelled: "Sulfur compound 0.8 nm", "Free metal 1.5 nm", "Asphaltene 5 nm". The asphaltene fills more than half the channel.
- Under them, across the glass, a table on bands: Surface area 244 m²/g; Pellet density 1200 kg/m³; Bulk density 690 kg/m³; Porosity 0.62; Crush strength 1.4 MPa; Monolayer cover 0.54. Then four bars under the heading "Sites": Direct desulfurisation, Hydrogenation, Demetallation, Acid cracking (lengths 0.74, 1.00, 0.35, 0.05 of the bar). The table scrolls in the glass where it does not fit.

### 3.3 Option B: the pore large, the table beside it

- Left two thirds of the glass: the pore drawn large, across the whole part, the same three labelled molecules inside it to scale, and a thin layer on each wall labelled "Deposit" to show how the pore narrows. A scale bar "9.0 nm". No cross-section: the form shows only on its keys.
- Right third: the table and the bars of option A as one narrow column, values under their names where a line is too long.

**Picked: A** (the owner, 2026-12-12: "Yes, B, A, B", on the redrawn sheets). Recommended: A. The cross-section carries the second idea the player needs beside the pore's width: how far into a pellet of this size and form the reaction reaches.

### 3.4 The Test tab (one sheet, the same in both options)

- Column: group **Test** with a push button "Run test" and a line "Fresh catalyst, sulfided"; group **Feed** with three latched keys Diesel, Vacuum gas oil, Vacuum residue (Diesel latched) and readings: Temperature 350 °C; Pressure 60 bar; Space velocity 1.7 /h. The conditions are the test's own and fixed: nothing is solved for.
- Glass: a table, one line a feed, on bands. Columns: Feed; Sulfur removed, %; Nitrogen removed, %; Metals removed, %; Effectiveness; Sulfur removed after 2000 h, %; Spent after, h. Rows: Diesel 99.9, 100, (none), 0.82, 99.7, not in 20 000. Vacuum gas oil 96.5, 88, (none), 0.64, 93.1, not in 20 000. Vacuum residue 58, 22, 41, 0.31, 37, 2600 (pore mouths closed). Where a word is wider than its column the table stacks (the kit's rule).

### 3.5 Sheets of set 2

| File | Shows |
|---|---|
| `catalyst-shop-a-design` | Option A, Design tab |
| `catalyst-shop-b-design` | Option B, Design tab |
| `catalyst-shop-test` | The Test tab |

## 4. Set 3: the built reactor's Overview

**Frame.** The device screen's equipment Overview as the shell boiler's draws it (`GuiPrototypes -Donly=boiler-overview-built`): the title plate "Trickle-bed reactor" with the name R-201; tabs Overview, Quench, Catalyst, Datasheet; the message display ("Running"); three panes (the door column at the left in its scrolling view, a schematic glass in the middle, a second glass at the right); the footer with Close, Apply and the display keys.

### 4.1 The column (the same in both options)

- Group **Readings**: Inlet temperature 345.0 °C; Outlet temperature 366.8 °C; Weighted average bed temperature 357.4 °C; Pressure drop 1.9 bar; Hydrogen consumed 71 Nm³/m³; Feed 212.0 m³/h.
- Group **Quench**: for FV-1 the setting Flow set 5200 Nm³/h, and readings Flow 5200 Nm³/h; Opening 46 %; Valve pressure drop 3.1 bar; Temperature under it 352.0 °C. No mode: the valve holds a flow, and a controller on a thermowell moves the set where the player wires one.
- Group **Corrosion**: as the boiler's (allowance left 98.0 %, rate 0.05 mm/y, mechanism "High-temperature sulfidation", material "Chromium-molybdenum steel").

### 4.2 Option A: the standard three panes

- Middle glass: the vessel's elevation (as set 1's strip) with the feed, hydrogen, quench and effluent connections named, and each thermowell's reading written beside its tick: "TI-1 346.2 °C" to "TI-6 366.3 °C".
- Right glass: the Composition cards of every equipment Overview, stepped with "<" and ">": Feed, Hydrogen, Quench, Effluent (the first card shown: Feed, 212.0 m³/h, 345.0 °C, 61.9 bar, whole stream, with a few cut rows).

### 4.3 Option B: the bed beside the vessel, compositions one press away

- Middle glass, wider than in A (about 150 px; the right glass narrows): the vessel's strip at the left and the live temperature profile beside it on the same height axis, as set 1's option B: the thermowell readings as dots joined by a line, each dot's value written beside it, the quench's step visible.
- Right glass, stepped with "<" and ">" between **Bed** and the four Composition cards. Bed is shown first: a table, one line a zone: "Zone 1  NiMo ring  rise 1.6 K  activity" with a bar (0.97), "Zone 2  NiMo trilobe  rise 13.2 K" bar 0.91, "Zone 3  NiMo trilobe  rise 14.4 K" bar 0.94; under them "Pressure drop 1.9 of 6.0 bar" as a bar.

**Picked: B** (the owner, 2026-12-12: "Yes, B, A, B", on the redrawn sheets). Recommended: B. An operator's first questions are the bed temperatures and the catalyst's state; a stream's composition is a press away, as on every other unit.

### 4.4 Sheets of set 3

| File | Shows |
|---|---|
| `reactor-overview-a` | Option A, opened and with its column scrolled to its end |
| `reactor-overview-b` | Option B, opened and with its column scrolled to its end |

## 5. What the picks decide

**The picks** (the owner, 2026-12-12: "Yes, B, A, B", on the redrawn sheets): the reactor designer B (the vessel as a strip, the curve beside it on one height axis), the catalyst shop A (the pellet and one pore, the table under them), the built reactor's Overview B (the bed beside the vessel, compositions one press away). The sheets are rendered by `tools/heat-gui-renders/CatalystScreenOptions.java` (`GuiPrototypes -Donly=catalyst-screens` or as its README states); the screens are built from the picked options, and the options not picked leave the tool with the first screen that ships.

| Pick | Decides | Package |
|---|---|---|
| Set 1, A or B | `ReactorGlass` and `ReactorElevation`: one drawing or a strip with a chart on a shared height axis | S2.3 |
| Set 2, A or B | `PelletGlass`: the cross-section with a small pore, or the pore alone | C2.2 |
| Set 3, A or B | `ReactorFigure` and the right glass of `ReactorColumn`'s page: cards only, or a Bed table before them | W4.6 |

A remark on any sheet (a label, a row, a missing reading) is taken with the pick and written here before the package's brief.
