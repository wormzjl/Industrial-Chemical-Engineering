# Package B: the booking from the step's start (2026-12-30)

`ConservativeTransport` now gives a step's end state from the step's flows and its start state. Nothing in production calls it yet (package C will). Marks: **[M]** measured, **[R]** read in the code, **[C]** candidate.

## Summary

- `reconstruct(..., boolean fromStart)`, `guideAtEnd` and `bookFromStart` are in `ConservativeTransport`; `StandaloneBookingTest` holds five tests; `tools/engine-probe` books its fallback step with `bookFromStart`.
- **On an exact step's own flows** (`-Dsur.check`, 122 steps of the 19 saved jobs) the booking from the start ends within 0.047 K of the exact booking in every fitting and within 1.04e-5 in every vessel's amount; none is refused. It takes 5 bookings a step on average [M].
- **On the model's flows, every fourth step forced:** 19 of 19 jobs solved, 23 forced steps, none refused; vessels within 0.68 % in pressure and 0.43 % in amount, flows within 5.31 % [M]. These are the prototype's numbers.
- **B6, the 2 K bound:** the booking meets it. The forced runs do not: single fittings end 2.5 to 75 K off, for causes outside the booking (table below).
- With `fromStart` false nothing moves: the 19 exact runs end in the same bits as at `ecac5661d` (1,229 nodes, every connection's flow) [M].

## Where it differs from the brief, and why

| Brief | Built | Reason |
|---|---|---|
| The streams' divisors by the fixed point z ← z S/A, at most 60 sweeps | A Newton step on 1/S for all streams together, same stop (1e-14) and cap | Where far more gas passes a vessel than it holds, S hardly answers to z and the fixed point stalls: the test's tank, swept by nitrogen for 4 s, was refused after 60 sweeps [M]. Same equations, same solution |
| Copies of the streams and of a contact's loss, added back to the right-hand side | Those terms never enter the right-hand side | Taking two streams out and adding them back leaves rounding: 7e-148 mol of a crude cut in a drum that neither held nor received it, which its closure refused on four forced steps of island 16883 [M] |
| `rounds`+1 bookings (the prototype: 3) | `rounds` is the most; they end where a booking agrees with its guide: each fitting's record within 100 J/kg of its state, each vessel within 0.1 % in temperature and pressure | B6's cause, below. The probe allows 12 |
| A vessel is closed from the guide | Where that is refused, the vessel's own equilibrium at what it was booked (`InventoryEquilibrium.solve`) | Three steps of islands 16898 were refused from the start's phases [M] |

## B6: the cause of the fittings that were off

- **In the booking: too few rounds.** A fitting passes up to about a thousand times what it holds, and its record takes that many times any change of what arrives between two bookings. `guideAtEnd` leaves a phase stream, a heat side and a machine's work out of its coupling, so those change from round to round. With two rounds, on exact flows, single fittings ended up to 721 K off (behind the coolers between the compressors of island 16860); with four 48 K, with eight 0.93 K [M]. The enthalpy solve can stay in `guideAtEnd`.
- The prototype's forced runs hid most of this: the exact steps after a forced one repair the fitting.

What is left in the forced runs, all for package C:

| Island | Fitting | Off, K | Cause |
|---|---|---|---|
| 16860 (two saves) | 6831 and five beside it | 7.3 | The model's flow through the compressors: 2.80 kg/s against 2.36, the discharge 6.5 % higher [M] |
| 16985 (`joined-5801`) | 6806, -14378, 10414 | 12.2 | The model's flows on a 4 s step: 5.79 kg/s into the line and 1.13 out of it, against 5.79 throughout [M] |
| 16883, 16882 | 5710 | 75 | A placeholder on a shut leg. The forced step books it nothing; a later exact step gives it its first fill, which the exact run never does [M]. C3 keeps the last resort off a step with a placeholder |
| 16985 (`joined-8052`) | -14378 | 2.5 | Flows agree to 0.03 %. The coil's curve is taken once, on the first pass; the exact step takes it again for the donor it ends with [C] |

## For package C

- Call `bookFromStart` with `rounds` 12. Its cost is bookings, each with some sweeps of one factorization a component: compressors in a row take up to about 11 a step, most islands 3 to 7.
- `pressures` holds NaN for a vessel. A fitting under 100 Pa is shown at its own pressure.
- `-Dsur.check=true` tells the booking's error from the model's on any saved job.

## Tests

See the batch README's history line for the run. The contact-vessel test (brief, B4.3) is in: the fixture is `ContactExchangeTest`'s plant with a fitting before the vessel. The test of the unchanged booking compares the two entries bit for bit; the comparison with the start commit is the probe's.
