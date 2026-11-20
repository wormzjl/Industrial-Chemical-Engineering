# Furnace fuel buffer plan

At steady firing the fuel entering the receiver equals what its valve delivers to the firebox. Isolating the supply lowers the receiver's mass, energy and pressure as fuel flows to the existing firebox pressure boundary. Turning the furnace off closes the burner valve. Incoming fuel can still charge the receiver. A non-return inlet retains that charge when supply pressure falls.

The original built-in valve feeds a void directly from the external fuel line. It has no finite inventory, so any supply loss appears at the burner as soon as the fuel island solves.

The owner chose 60 process seconds at rated firing on methane. Size at 400 kPa absolute and 298.15 K with a drawdown target of 250 kPa absolute, leaving about 49 kPa above burner pressure. Use methane LHV of 50 MJ/kg and an adiabatic ideal-gas estimate for capacity. The existing thermodynamic solver determines actual temperature, pressure and reserve delivered. A furnace firing 6.3 MW consumes about 7.6 kg in a minute. At this basis an adiabatic usable density of about 0.78 kg/m³ gives a receiver of about 10 m³. At the default time factor of four, one minute of process time is 15 seconds of play.

Keep the furnace's burner identity, fuel nozzle, radiant coupling and power store. The finite vessel owns the fuel and the internal valve feeds a separate fixed-pressure sink. Use the fluid ledger for composition and energy and count fuel heat from accepted transfers to the sink. A pre-existing furnace's new vessel begins empty. Upgrading it needs no loaded chunk.

Check a charged receiver at rated demand for the full minute, reduced delivery as pressure drops, Off retaining the charge, and actual mass, component and energy accounting. Exercise disconnect and reload with the same vessel identity, cached runtime state and the certified replay path. Test a fresh furnace and a legacy furnace so the migration preserves existing settings, bindings and queued edits.
