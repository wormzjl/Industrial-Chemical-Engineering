# Furnace fuel buffer review

Both fired heater forms now place a finite receiver behind the existing FUEL nozzle. Its check inlet can charge while the furnace is off and retains the charge if the upstream pressure falls or the line is cut. Its outlet feeds the existing burner control law and fixed firebox pressure. Accepted transfers supply the fuel rate, firing heat and emissions. The retained inventory uses the normal vessel ledger and contains the actual fuel components.

The sizing basis is 60 process seconds at rated firing on methane after charging to 400 kPa absolute at 25 °C. The reference case rated 6.213 MW fired uses a 9.711 m³ receiver. With its supply isolated it burns 7.525 kg in 60 seconds. The lowest average firing over its three accepted 20-second slices is 6.275 MW, including the burner controller's existing one-percent margin. The last receiver pressure is 252.91 kPa absolute. Methane and sensible energy transferred to the firebox match the receiver's inventory loss.

At the default time factor of four the reserve lasts 15 seconds of play at this basis. Pressure, composition and temperature determine the reserve a particular supply can charge. The combustion-air fans still need power.

Fluid facts schema 34 records the receiver as a finite vessel at the existing burner identity. The same receiver charge and internal valve path restore on the exact and facts-only checkpoint paths. A legacy burner stays readable as a void until a queued topology upgrade replaces it with an empty receiver after earlier edits. Its position, port, radiant partner and identity are retained. No additional world cells or client packet fields are needed.

The focused gates cover isolation, inlet direction in both graph orientations, the closed burner valve, recorded mass and energy, both restore paths, the schema 34 corpus, and a queued upgrade following a prior saved edit. The mod, tests and GameTest sources compiled. No live client was opened.
