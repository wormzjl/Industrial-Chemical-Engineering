# DONOR-PAYS stage 1: review (in progress)

## Expectations, written before any run


Term at `04a214d69`. Gates in `PlaceholderTakeClosureTest`. Red-before is CLOSURE-0's stored figures: water 0 -> 19.0123 kg with 0 booked, N2 0.80279 mol -> 0 with 0 booked, closure 1055.3 / 47.5. The base is not rerun.

**Every gate asserts three things:**
- placeholders exist at the mint;
- the take fires inside a checked interval, with a bill above zero equal to the buffers it writes;
- every interval closes from its dispatched graph at 1e-12 (components) and 1e-10 (energy).

**G1 — the line** (PlaceholderJunctionTest's rig, bore 0.05 m, water at 358.7 K and 1.8 bar; the root is the generator):
- each fitting's buffer is 0.05 x 968.307 x 1.9635e-3 x 100 = 9.5063 kg;
- the generator pays 2 x 9.5063 = 19.013 kg by one EXCHANGE record (to 1e-9 against the buffers);
- the FLUSH records equal -0.80279 mol N2, the placeholders' ambient;
- worst closure at most 1e-12 / 1e-10, against 1055.3 / 47.5 before.

**G2 — the high-point line at both pumps** (LiquidHighPointTest's placeholder line into the 200 m3 vessel; the root is the generator):
- 5 x 39.16 kg = 195.8 kg from the generator, over one or more take intervals;
- the hydraulics are unchanged: the root is fixed and no state moves;
- pump (.02, 50): top 3,177.8 +- 60 Pa and 42.7997 kg/s (run 1's 42.7997012966472 at slice 25);
- pump (.0125, 26): top about 3,182 Pa and 24.97 kg/s (run 3);
- no hold at either pump.

**G3 — the ring** (CLOSURE-1's rig: 1 m3 tank, 10 kg/s from slice 0, pump started at slice 10, supply shut at 20, three fittings on 0.1 m):
- each fitting sizes at 0.05 x 997 x 7.854e-3 x 100 = 39.15 kg, 117.5 kg in all;
- the tank holds about 10 kg at the pump's start, so it is short by twelve times;
- D5's cap is 0.5 x 10 / 117.5 = 0.0426, so about 1.67 kg per fitting, and the tank drops 10 -> 5 kg by exactly the bill;
- caveat: the fitting before the stopped pump may be reached before the pump starts, while the tank holds less. It is then billed alone against that smaller tank.
- **Prime: expected yes.** A junction's buffer mass enters no hydraulic row; it only sets the mixing lag, 0.05 s at full size and about 2 ms at 1.67 kg. The fittings stand on water's taken state, so the pump's suction sees liquid. Risk: a 2 ms lag is stiff against 0.1 s steps; it is a relaxation row, so I expect it to settle in one step.
- the ring then circulates (more than 1 kg/s) and every interval closes.

**G4 — a CO2 loop on the GameTest's numbers:**
- **The rig.** The read numbers: tank 1 m3 (the default `FluidDeviceSpec` volume, read; the block's own was not found), CO2 charge 9 MPa and 295 K, utilities as fixed wall temperatures of 365 K and 285 K. The assumed ones, not read: bore 0.1 m, `InlineMovers.design(.1, true)` running from slice 0, each tube a 5 m pipe with a `HeatSide` of 1 m2. The ring is tank -> J1 -> pump -> J2 -> heater tube -> J3 -> cooler tube -> J4 -> tank, with the generator charging the tank through a 1 m pipe throughout.
- **The take** comes at the first arrival from the tank, on the CO2 then in it, at the tank's state. Buffers are 0.0393 m3 x rho each, 0.157 m3 x rho in all, against the 0.5 m3 x rho a vessel root may pay at a like density, so s = 1. The vessel's own content may be lower than its density suggests if the arrival comes while it is still being charged; then s < 1.
- **D4:** the tank pays each buffer's whole energy field. A buffer downstream of the heater carries more enthalpy than the tank's stream, so the tank cools. Expected below 1 K. The gate asserts the tank's energy change in the take interval equals minus the bill's energy, minus its wall work, plus what the flows booked, through the interval's closure at 1e-10; the take's own energy is printed.
- at least three ring transits after the take (the transit is the ring's buffers over its flow, not the tank's content), and no hold.
