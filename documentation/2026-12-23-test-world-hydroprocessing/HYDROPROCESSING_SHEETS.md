# Hydroprocessing units: the design sheets

The process simulator's sheets behind [HYDROPROCESSING_PLAN.md](HYDROPROCESSING_PLAN.md), as they ran and settled on 2026-12-23. `HydroUnitSheets`
(package P2) is written from them. Tag numbers: `E1` of U-300 is E-301, `R2` of U-500 is R-502, and so on.

How to read a line: `feed <stream> <to> <K> <Pa> <what>`, amounts in mol/s; `crude/DIESEL` is the crude unit's product as its sheet sends it out,
`*0.3333` a share of it, `vac/LVGO+vac/HVGO` both vacuum gas oils mixed. `unit <name> <type> <settings>`; `stream <name> <from> <to>`, `-` for a product.
`guess` is a recycle's first estimate. `SB` splits the effluent round the first exchanger, `MB` joins it again; E3 and E5 of U-500 get the same
bypass in P2. Settings are the simulator's own (K, Pa, mol/s, m; quench in kg/s).

Package PG put a purifier between each purge splitter and its recycle compressor (not in U-500's loop 2) and changed the make-up, the quench sets and U-400's
inlets. The values in force are the constants of `HydroUnit`, `HydroResidueUnit` and `HydroCrackerUnit`.

The coked case of each sheet: `"age_hours":1000` on every reactor, U-400's H1 at 623.15 K, U-500's H1 at 609.15 K.

## Catalysts

| Name | Shape, size | Support | Pore volume, m³/kg | Pore diameter, nm | Large-pore share | Metals, mass share | P2O5 | Preparation |
|---|---|---|---|---|---|---|---|---|
| `HDM` | ring, 3 mm | gamma alumina | 0.0010 | 20 | 0.35 | Mo 0.06, Ni 0.012 | 0 | standard |
| `HDM2` | trilobe, 2 mm | gamma alumina | 0.0009 | 16 | 0.25 | Mo 0.10, Ni 0.02 | 0 | standard |
| `COMO` | trilobe, 1.3 mm | gamma alumina | 0.00075 | 9 | 0 | Mo 0.20, Co 0.045 | 0.03 | chelated |
| `NIMO` | trilobe, 1.3 mm | gamma alumina | 0.00075 | 10 | 0 | Mo 0.20, Ni 0.04 | 0.03 | chelated |
| `NIW_Y` | cylinder, 1.6 mm | zeolite Y on alumina, 20 % zeolite, Si/Al 15 | 0.0006 | 8 | 0 | W 0.18, Ni 0.05 | 0 | standard |

Length 3 times the size, delivered as oxide, loaded presulfided. `residue_desulfurisation` is the mod's own design.

## U-300, diesel hydrodesulfurisation

```
feed OIL P1.in 503.8 3.0e5 crude/DIESEL
unit P1 pump {"target":"outlet","pressure":6.6e6}
stream OIL1 P1.out E1.tube_a
unit E1 exchanger {"target":"outlet","side":"tube","temperature":573.15,"tube_drop":1e5,"shell_drop":0.5e5}
stream OIL2 E1.tube_b H1.a
unit H1 fired_heater {"coils":"series","target":"outlet","temperature":608.15,"radiant_drop":1e5,"convection_drop":0.5e5}
stream OIL3 H1.b R1.feed
unit R1 trickle_bed {"diameter":2.5,"pressure":5e6,"zones":[{"height":3.5,"catalyst":"COMO"},{"height":6.5,"catalyst":"COMO"}],"quench":[{"on":"on","flow":0.085,"capacity":1}],"thermowells":[]}
stream EFF R1.effluent E1.shell_a
stream EFF1 E1.shell_b E2.shell_a
unit E2 exchanger {"target":"outlet","side":"tube","temperature":533.15,"tube_drop":0.5e5,"shell_drop":0.5e5}
stream EFF2 E2.shell_b E3.shell_a
stream EFF2B E3.shell_b MX.in/1
feed WASH MX.in/2 313.15 4.9e6 Water=40
unit MX mixer {"inlets":2}
stream EFF3 MX.out A1.a
unit A1 cooler {"temperature":318.15,"drop":0.5e5}
stream EFF4 A1.b D1.in
unit D1 drum {"pressure_mode":"set","pressure":4.7e6}
stream GAS D1.gas SP.in
stream HPOIL D1.oil V1.a
stream SOUR D1.water -
unit SP splitter {"mode":"flows","outlets":[{"id":"rec","flow":260},{"id":"purge"}]}
stream PURGE SP.out/purge -
stream REC SP.out/rec K1.in
unit K1 compressor {"target":"outlet","pressure":5.4e6}
stream REC1 K1.out M2.in/1
feed MAKEUP M2.in/2 313.15 5.4e6 Hydrogen=30
unit M2 mixer {"inlets":2}
stream TREAT M2.out S2.in
unit S2 splitter {"outlets":[{"id":"q","share":0.12},{"id":"top"}]}
stream QUENCH S2.out/q R1.quench
stream TOP S2.out/top E2.tube_a
stream TOP1 E2.tube_b R1.hydrogen
unit V1 valve {"target":"outlet","pressure":0.7e6}
stream LPF V1.b D2.in
unit D2 drum {}
stream LPGAS D2.gas -
stream LPOIL D2.oil E3.tube_a
unit E3 exchanger {"target":"outlet","side":"tube","temperature":503.15,"tube_drop":0.3e5,"shell_drop":0.5e5}
stream SFEED E3.tube_b T1.feed
unit T1 column {"assay":"","stages":12,"feed_stage":4,"top_pressure":2e5,"stage_drop":700,"diameter":1.5,"condenser":"EXCHANGER","condenser_temperature":313.15,"reflux":2,"reboiler_duty":0,"draws":[],"steam":[{"id":"1","stage":13,"flow":20,"temperature":523.15}],"pumparounds":[]}
stream OFF T1.overhead -
stream NAPH T1.distillate -
stream WAT T1.water -
stream PROD T1.bottoms -
stream LPW D2.water -
guess X GAS 318.15 4.7e6 Hydrogen=275,HydrogenSulfide=3.5
guess X EFF3 495 4.9e6 crude/DIESEL&Hydrogen=275,HydrogenSulfide=5,Water=40
guess X EFF2 495 4.9e6 crude/DIESEL&Hydrogen=275,HydrogenSulfide=5
```

Sizes at the fresh running case (the charge heaters are taken larger, see the plan): P1: discharge 0.125 m; E1: 1 shell 0.75 m, 4 m tubes, standard; H1: 3.0 x 6 m; E2: 1 shell 1.0 m, 5 m tubes, standard; A1: 5.5 x 11 m, 1 parallel x 1 in series; D1: 2.0 x 6 m, boot; K1: piston frame, bore 0.2 m, 2 throws; V1: bore 0.15 m; D2: 2.0 x 6 m; E3: 1 shell 0.75 m, 6 m tubes, standard; T1: 3.0 m, 12 trays; T1/condenser: 1 shell 0.75 m, 3 m tubes, standard; T1/receiver: 2.0 x 5 m, boot; T1/reflux pump: discharge 0.05 m.

## U-400, residue demetallation and desulfurisation

```
feed OIL P1.in 473.15 1.5e5 crude/RESIDUE*0.3333
unit P1 pump {"target":"outlet","pressure":1.62e7}
stream OIL1 P1.out E1.tube_a
unit E1 exchanger {"target":"area","area":169,"tube_drop":2e5,"shell_drop":1e5}
stream OIL2 E1.tube_b H1.a
unit H1 fired_heater {"coils":"series","target":"outlet","temperature":593.15,"radiant_drop":2e5,"convection_drop":1e5}
stream OIL3 H1.b R1.feed
unit R1 trickle_bed {"diameter":4,"pressure":1.5e7,"age_hours":0,"zones":[{"height":7,"catalyst":"HDM"},{"height":4,"catalyst":"HDM2"},{"height":3,"catalyst":"residue_desulfurisation"},{"height":7,"catalyst":"residue_desulfurisation"}],"quench":[{"on":"on","flow":0.3,"capacity":5},{"on":"on","flow":1.2,"capacity":5},{"on":"on","flow":1.9,"capacity":5}],"thermowells":[]}
stream EFF R1.effluent SB.in
unit SB splitter {"outlets":[{"id":"bypass","share":0.7},{"id":"through"}]}
stream EFFB SB.out/bypass MB.in/2
stream EFFT SB.out/through E1.shell_a
stream EFFC E1.shell_b MB.in/1
unit MB mixer {"inlets":2}
stream EFF1 MB.out E2.shell_a
unit E2 exchanger {"target":"outlet","side":"tube","temperature":573.15,"tube_drop":0.5e5,"shell_drop":0.5e5}
stream EFF2 E2.shell_b D1.in
unit D1 drum {"pressure_mode":"set","pressure":1.475e7}
stream HGAS D1.gas MX.in/1
stream HOIL D1.oil V1.a
stream HW D1.water -
feed WASH MX.in/2 313.15 1.475e7 Water=100
unit MX mixer {"inlets":2}
stream HGAS2 MX.out A1.a
unit A1 cooler {"temperature":318.15,"drop":0.5e5}
stream HGAS3 A1.b D2.in
unit D2 drum {"pressure_mode":"set","pressure":1.45e7}
stream GAS D2.gas SP.in
stream COIL D2.oil V2.a
stream SOUR D2.water -
unit SP splitter {"mode":"flows","outlets":[{"id":"rec","flow":950},{"id":"purge"}]}
stream PURGE SP.out/purge -
stream REC SP.out/rec K1.in
unit K1 compressor {"target":"outlet","pressure":1.6e7}
stream REC1 K1.out M2.in/1
feed MAKEUP M2.in/2 313.15 1.6e7 Hydrogen=350
unit M2 mixer {"inlets":2}
stream TREAT M2.out S2.in
unit S2 splitter {"outlets":[{"id":"q","share":0.65},{"id":"top"}]}
stream QUENCH S2.out/q R1.quench
stream TOP S2.out/top E2.tube_a
stream TOP1 E2.tube_b R1.hydrogen
unit V1 valve {"target":"outlet","pressure":0.6e6}
stream HLF V1.b D3.in
unit D3 drum {}
stream HLGAS D3.gas V4.a
stream HLOIL D3.oil V3.a
unit V3 valve {"target":"outlet","pressure":1.6e5}
stream HLO1 V3.b M3.in/1
stream HLW D3.water -
feed STEAM M3.in/2 623.15 1.6e5 Water=60
unit V2 valve {"target":"outlet","pressure":0.6e6}
stream CLF V2.b D4.in
unit D4 drum {}
stream CLGAS D4.gas -
stream CLW D4.water -
stream CLOIL D4.oil V5.a
unit V5 valve {"target":"outlet","pressure":1.6e5}
stream CLO1 V5.b M3.in/3
unit M3 mixer {"inlets":3}
stream SF M3.out D5.in
unit D5 drum {}
stream SGAS D5.gas M4.in/1
stream SW D5.water -
stream PROD D5.oil -
unit V4 valve {"target":"outlet","pressure":1.6e5}
stream HLG1 V4.b M4.in/2
unit M4 mixer {"inlets":2}
stream OVH M4.out A2.a
unit A2 cooler {"temperature":318.15,"drop":0.2e5}
stream OVH1 A2.b D6.in
unit D6 drum {}
stream OFFG D6.gas -
stream DIST D6.oil -
stream SOUR2 D6.water -
guess X GAS 318.15 1.45e7 Hydrogen=950,HydrogenSulfide=100
guess X EFF2 600 1.48e7 crude/RESIDUE*0.3333&Hydrogen=950,HydrogenSulfide=100
```

Sizes at the fresh running case (the charge heaters are taken larger, see the plan): .

## U-500, two-stage hydrocracking of vacuum gas oil

```
feed OIL P1.in 528.15 1.5e5 vac/LVGO+vac/HVGO
unit P1 pump {"target":"outlet","pressure":1.45e7}
stream OIL1 P1.out E1.tube_a
unit E1 exchanger {"target":"area","area":127,"tube_drop":2e5,"shell_drop":1e5}
stream OIL2 E1.tube_b H1.a
unit H1 fired_heater {"coils":"series","target":"outlet","temperature":583.15,"radiant_drop":2e5,"convection_drop":1e5}
stream OIL3 H1.b R1.feed
unit R1 trickle_bed {"diameter":3.5,"pressure":1.35e7,"zones":[{"height":1,"catalyst":"NIMO"},{"height":2,"catalyst":"NIMO"},{"height":4,"catalyst":"NIMO"},{"height":7,"catalyst":"NIMO"}],"quench":[{"on":"on","flow":0.3,"capacity":3},{"on":"on","flow":0.5,"capacity":3},{"on":"on","flow":0.5,"capacity":3}],"thermowells":[]}
stream EFF R1.effluent SB.in
unit SB splitter {"outlets":[{"id":"bypass","share":0.75},{"id":"through"}]}
stream EFFB SB.out/bypass MB.in/2
stream EFFT SB.out/through E1.shell_a
stream EFFC E1.shell_b MB.in/1
unit MB mixer {"inlets":2}
stream EFF1 MB.out E4.shell_a
unit E4 exchanger {"target":"outlet","side":"tube","temperature":573.15,"tube_drop":0.5e5,"shell_drop":0.5e5}
stream EFF2 E4.shell_b E5.shell_a
stream EFF3 E5.shell_b MX.in/1
feed WASH MX.in/2 313.15 1.33e7 Water=100
unit MX mixer {"inlets":2}
stream CF MX.out A1.a
unit A1 cooler {"temperature":318.15,"drop":0.5e5}
stream CF1 A1.b D1.in
unit D1 drum {"pressure_mode":"set","pressure":1.31e7}
stream GAS D1.gas SP1.in
unit SP1 splitter {"mode":"flows","outlets":[{"id":"rec","flow":1000},{"id":"purge"}]}
stream PURGE SP1.out/purge -
stream REC SP1.out/rec M1.in/1
stream COIL D1.oil V1.a
stream SOUR D1.water -
unit M1 mixer {"inlets":2}
stream SUC1 M1.out K1.in
unit K1 compressor {"target":"outlet","pressure":1.42e7}
stream TREAT K1.out S5.in
unit S5 splitter {"outlets":[{"id":"q1","share":0.55},{"id":"t1"}]}
stream Q1 S5.out/q1 R1.quench
stream T1 S5.out/t1 E4.tube_a
stream T11 E4.tube_b R1.hydrogen
unit V1 valve {"target":"outlet","pressure":0.22e6}
stream LF V1.b E5.tube_a
unit E5 exchanger {"target":"outlet","side":"tube","temperature":523.15,"tube_drop":0.2e5,"shell_drop":0.5e5}
stream LF1 E5.tube_b D2.in
unit D2 drum {}
stream LGAS D2.gas -
stream LW D2.water -
stream LOIL D2.oil P2.in
unit P2 pump {"target":"outlet","pressure":1.55e7}
stream S1 P2.out E3.tube_a
unit E3 exchanger {"target":"outlet","side":"tube","temperature":613,"tube_drop":2e5,"shell_drop":1e5}
stream S2 E3.tube_b R2.feed
unit R2 trickle_bed {"diameter":3,"pressure":1.45e7,"zones":[{"height":2.5,"catalyst":"NIW_Y"},{"height":2.5,"catalyst":"NIW_Y"},{"height":2.5,"catalyst":"NIW_Y"},{"height":2.5,"catalyst":"NIW_Y"}],"quench":[{"on":"on","flow":0.15,"capacity":3},{"on":"on","flow":0.15,"capacity":3},{"on":"on","flow":0.15,"capacity":3}],"thermowells":[]}
stream EF2 R2.effluent E3.shell_a
stream EF21 E3.shell_b E2.shell_a
unit E2 exchanger {"target":"outlet","side":"tube","temperature":573,"tube_drop":0.5e5,"shell_drop":0.5e5}
stream EF22 E2.shell_b E6.shell_a
stream EF22B E6.shell_b MY.in/1
feed WASH2 MY.in/2 313.15 1.435e7 Water=60
unit MY mixer {"inlets":2}
stream EF2W MY.out A2.a
unit A2 cooler {"temperature":318.15,"drop":0.5e5}
stream EF23 A2.b D3.in
unit D3 drum {"pressure_mode":"set","pressure":1.42e7}
stream GAS2 D3.gas SP2.in
unit SP2 splitter {"mode":"flows","outlets":[{"id":"rec","flow":1550},{"id":"bleed"}]}
stream BLEED SP2.out/bleed V5.a
unit V5 valve {"target":"outlet","pressure":1.31e7}
stream BLEED1 V5.b M1.in/2
stream REC2 SP2.out/rec K2.in
unit K2 compressor {"target":"outlet","pressure":1.52e7}
stream RECB1 K2.out M2.in/1
stream PF D3.oil V2.a
stream W3 D3.water -
feed MAKEUP M2.in/2 313.15 1.52e7 Hydrogen=360
unit M2 mixer {"inlets":2}
stream TREAT2 M2.out S6.in
unit S6 splitter {"outlets":[{"id":"q2","share":0.12},{"id":"t2"}]}
stream Q2 S6.out/q2 R2.quench
stream T2 S6.out/t2 E2.tube_a
stream T21 E2.tube_b H2.a
unit H2 fired_heater {"coils":"series","target":"outlet","temperature":733,"radiant_drop":1e5,"convection_drop":0.5e5}
stream T22 H2.b R2.hydrogen
unit V2 valve {"target":"outlet","pressure":0.8e6}
stream CLF V2.b D4.in
unit D4 drum {}
stream CLGAS D4.gas -
stream CLW D4.water -
stream PROD D4.oil E6.tube_a
unit E6 exchanger {"target":"outlet","side":"tube","temperature":473.15,"tube_drop":0.5e5,"shell_drop":0.5e5}
stream PRODH E6.tube_b H3.a
unit H3 fired_heater {"coils":"series","target":"outlet","temperature":623.15,"radiant_drop":1.5e5,"convection_drop":1e5}
stream PF3 H3.b T1.feed
unit T1 column {"assay":"","stages":30,"feed_stage":26,"top_pressure":1.6e5,"stage_drop":700,"diameter":2.5,"condenser":"EXCHANGER","condenser_temperature":313.15,"reflux":3,"reboiler_duty":0,"draws":[{"id":"1","tray":10,"flow":22},{"id":"2","tray":18,"flow":22}],"steam":[{"id":"1","stage":31,"flow":50,"temperature":573.15}],"pumparounds":[]}
stream OFF T1.overhead -
stream NAPH T1.distillate -
stream WAT T1.water -
stream UCO T1.bottoms -
stream JET T1.draw/1 -
stream DSL T1.draw/2 -
guess X CF 460 1.33e7 vac/LVGO+vac/HVGO&Hydrogen=1150,HydrogenSulfide=35,Water=100
guess X EF2W 450 1.43e7 vac/LVGO+vac/HVGO&Hydrogen=1870,HydrogenSulfide=2,Water=60
guess X OIL2 568 1.43e7 vac/LVGO+vac/HVGO
guess X EFF 672 1.35e7 vac/LVGO+vac/HVGO&Hydrogen=1150,HydrogenSulfide=38
```

Sizes at the fresh running case (the charge heaters are taken larger, see the plan): .
