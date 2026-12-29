package com.wormzjl.icheme.network;

/**
 * The mod's one wire protocol version (codebase review P3-22). Every payload registrar of the mod is opened with it
 * ({@code event.registrar(NetworkProtocol.VERSION)}), one registrar per network class as before.
 *
 * <p>NeoForge negotiates each payload channel (the payload's type id) at login: a channel's version is the string of the
 * registrar it was registered on, and a client and a server whose versions differ on any channel, or that lack a
 * channel the other side requires, are refused with the channels and the reasons listed. So client and server must
 * be built from the same version of the mod. Wire formats need no compatibility work (AGENTS.md): bump this at any
 * change of any payload's bytes, type ids or registration, and change its rows in
 * {@code documentation/reference/FORMATS.md}.</p>
 *
 * <p>History: before {@code icheme-1} each registrar carried its own string ({@code fluid-24}, {@code equipment-23},
 * {@code assembly-6}, {@code machine-4}, {@code control-5}, {@code lines-1}, {@code rotation-1}, {@code tutorial-1},
 * {@code sight-glass-3}, {@code mover-4}, {@code flare-2}, {@code still-1}, {@code instruments-1},
 * {@code pipeline-tool-5} and the process simulator's {@code 3}); the first value differs from all of them. {@code icheme-2}:
 * the pollution map's payloads joined ({@link PollutionMapNetwork}, batch 2026-11-15-pollution-system, WP9).
 * {@code icheme-3}: a steam turbine's inlet class gained LP, declared first, so every class's ordinal on the wire moved
 * (batch 2026-11-15-equipment-visual-design); the conversion rules sync, {@code FluidNetwork.ConversionRulesSync} (batch 2026-11-15-fluid-interfaces, W5), and the alarm beacon's
 * edit and view (same batch, W9). {@code icheme-5} (batch 2026-11-16-fouling-corrosion, WP3; {@code icheme-4} is held by another
 * batch): the constructor's design carries its material of construction. {@code icheme-7} (batch
 * 2026-11-17-three-phase-separator; {@code icheme-6} is held by another batch): a vessel's view carries what its outlets
 * carry beside their own phase. {@code icheme-10} carries placed-column actual and target rates, clean design
 * hydraulics and the accepted solve route on the shared Assembly and DCS view, and correlates Assembly Operation
 * replies with their commands. {@code icheme-11} correlates each queued Assembly and DCS column action with its reply.
 * {@code icheme-12} extends command correlation. {@code icheme-13} identifies the column port in a full-outlet condition.
 * {@code icheme-14} carries placed-column stream compositions, air condenser duty and ejector readings.
 * {@code icheme-15} carries stream temperature, pressure, provenance and phase shares in assembly and DCS column views.
 * {@code icheme-16} carries each phase's component fractions and adds the pumparound return stream role.
 * {@code icheme-17} carries molar and mass rates with the column's composition samples.
 * {@code icheme-18} carries physical vessel nozzle contacts and accepted directional streams in the fluid live view.
 * {@code icheme-19} adds the exact process contacts and accepted streams of standalone fluid boundaries.
 * {@code icheme-20} adds accepted fuel receiver pressure to fired-heater live views.
 * {@code icheme-21} carries exchanger bypass construction, thermal trim commands and both circuits' accepted readings.
 * {@code icheme-22} carries paired exchanger bypass choices and the accepted through-leg valve position.
 * {@code icheme-23} added terminal markers to the original single-valve bypass stations.
 * {@code icheme-24} carried the separate turbine exhaust form. {@code icheme-25} folded the exhaust into the turbine.
 * {@code icheme-26} removes obsolete exchanger bypass choices and requires explicit column design fields.
 * {@code icheme-27} (batch 2026-11-16-solute-reaction-system; it wrote {@code icheme-8} and then its own {@code icheme-10}
 * on its branch): a fluid edit's controls carry {@code contentsOf}, the preset whose contents a generator takes, a fluid
 * menu's presets carry their {@code contents}, and the views carry the solute readings, with {@code icheme-26}'s payloads.
 * {@code icheme-28} (batch 2026-11-27-port-lines-and-desalter-unit, the form of batch 2026-11-24-test-world-desalter, on its
 * branch only): the constructor's design carries a desalter's operating pressure; the desalter's controls' commands.
 * {@code icheme-29} (batch 2026-11-28-engine-equipment-tweaks; {@code icheme-28} is the port-lines batch's, on its branch): the heat page's Clean payload ({@code fluid_clean}) and the
 * column Operation page's {@code CLEAN} action are removed.
 * {@code icheme-30} (the merge of {@code main} 0.37.3 into batch 2026-11-27-port-lines-and-desalter-unit): the two together,
 * the desalter's design and commands of {@code icheme-28} without the Clean payload and action of {@code icheme-29}.
 * {@code icheme-31} (batch 2026-12-01-control-system, brief 5; the owner waived its reservation on {@code main}): a control
 * box's program edit ({@code control_program_edit}), a push block's press ({@code control_program_press}), a DCS menu's choice
 * of box ({@code control_select}) and a valve's own controller opened from its tabs ({@code control_host}, brief 7).
 * {@code icheme-32} (batch 2026-12-01-control-system, brief 17, the owner's decision for the batch): a program's handle names its
 * set point's index ({@code index} in the program edit's saved form and in the view's handle and Outputs rows).
 * {@code icheme-33} (batch 2026-12-01-control-system, brief 20): a display wall's own settings ({@code control_wall}: menu,
 * sequence, revision, layout, title, readings, framed part) and a right-click on a wall ({@code control_wall_open}: origin, kind, key).</p>
 * {@code icheme-34} adds a display wall's DCS source ({@code control_wall_link}) and the terminal's viewport
 * ({@code control_dcs_viewport}); the wall's own settings ({@code control_wall}) leave.
 * {@code icheme-35} carries the Piping Multitool's mode in its menu opening data and settings packet.
 * {@code icheme-36} adds a DCS stream's label or route edit ({@code control_stream}).
 * {@code icheme-37} lets a DCS browse request select a stream and a stream route edit require an expected route.
 * {@code icheme-38} carries the Piping Multitool's rack preference in its menu opening data and settings packet.
 * {@code icheme-39} drops the unread fields of the display wall's payloads and views: the key of {@code control_wall_open},
 * the online tick of {@code control_wall_display},
 * each {@code wallLinks} row's {@code revision}, and a picked stream's ({@code pickStream}) {@code tick} and composition
 * {@code massFraction}; its flows are now the net transport. The wall's own settings payload ({@code control_wall},
 * {@code WallEdit}) was removed in the same batch. A built vessel's plant-sheet tile names each nozzle port's direction.
 * {@code icheme-40} carries an alarm beacon's horn sound ({@code AlarmSound}, by name) in {@code alarm_edit}'s settings and the
 * beacon's settings view.
 * {@code icheme-41} carries a kettle's service ({@code EquipmentShape.Service}, by ordinal) last in the constructor's design
 * ({@code equipment_constructor}).
 * {@code icheme-41} carries each pumparound's cooler kind ({@code ColumnComponents.CoolerKind}, a count then each by its enum) at
 * the end of a column's component choices ({@code ColumnWire.writeChoices}).
 * {@code icheme-42} (batch 2026-12-09-boiler-revision D8) adds a solid fire's feeder: its menu ({@code icheme:feeder}, opening
 * data: origin, reach, unit), {@code feeder_open} (a device page asks for its unit's feeder) and {@code feeder_state} (its
 * readings), and removes the device page's {@code still_fuel} (Load and Take out).
 * {@code icheme-42} (batch 2026-12-09-boiler-revision, on its branch): a boiler's set points on the edit form
 * ({@code FluidNetwork.BoilerSets}) carry its on/off switch in place of the firing limit.
 * {@code icheme-43} (batch 2026-12-12-catalyst-item-shop C1.5, taken on the catalyst batch's branch) adds the catalyst shop's
 * menu ({@code icheme:catalyst_shop}, opening data: its position and its saved designs) and its payloads
 * ({@code CatalystShopNetwork}, with C2's {@code Designs} list kept within the number: it had not left the batch branch).
 * {@code icheme-44} (batch 2026-12-11-catalyst-trickle-bed S1.6, on the catalyst batch's branch): a trickle bed's design travels
 * with its shape: a simulator's sent designs ({@code SentDesignTags}, key {@code Reactor}) and the constructor's draft in its
 * answers ({@code EquipmentConstructorBlockEntity.writeDesign}).
 * {@code icheme-45} (batch 2026-12-12-turbine-duty-mode; {@code icheme-43} and {@code icheme-44} are the catalyst batch's, taken
 * on its branch): a driver's settings append the mode {@code DUTY} ({@code machine_edit}, {@code machine_state}), sent from a
 * turbine's or engine's fluid device page too, and the fluid live data's drive carries the driver's own {@code control}.
 * {@code icheme-46} (the catalyst batch's merge of main 0.43.6, 2026-12-22): {@code icheme-43}, {@code icheme-44} and {@code icheme-45} together.
 * {@code icheme-47} (batch 2026-12-11-catalyst-trickle-bed W3.2): a trickle-bed reactor's catalyst menu ({@code icheme:reactor_catalyst},
 * opening data: origin, reach, unit) and {@code reactor_catalyst_open} (a device page asks for its reactor's catalyst menu).
 * {@code icheme-48} (batch 2026-12-22-catalyst-reactor-cleanup): the catalyst shop's Make carries no delivery beside the design's
 * own, and the reactor's catalyst menu carries whether the reactor runs in place of a refusal's number.
 * {@code icheme-49} (batch 2026-12-23-test-world-hydroprocessing, PG): the fluid menu's controls and edits end with a gas purifier's product
 * pressure set, Pa absolute (null: no purifier).
 * {@code icheme-50} (batch 2026-12-25-catalyst-life): a catalyst item's state ends with the share of its sites under hardened coke
 * ({@code CatalystStateCodec.STREAM_CODEC}, ten doubles).
 * {@code icheme-52} (batch 2026-12-25-pressure-swing-adsorption, taken on its branch; {@code icheme-51} is the amine absorption
 * batch's, on its branch): an adsorber set's adsorbent menu ({@code icheme:adsorber_charge}, opening data: origin, reach, unit) and
 * {@code adsorber_charge_open} (a device page asks for its set's adsorbent menu); the catalyst shop's
 * {@code catalyst_shop_make_adsorbent} (container, adsorbent id, count).
 * {@code icheme-53} (batch 2026-12-25-amine-absorption, its second part; {@code icheme-51} on its branch): a column's input ends with a byte of flags and what they
 * name (1 that its trays hold water, the strong ions and what they are counted per; 2 an absorber's gas; 4 what foams its solvent) and may name total reflux in its specifications; a column's component choices end
 * with where the condensate goes ({@code ColumnWire}); a column's operation view ends with it and with whether its trays hold water ({@code AssemblyNetwork}). An absorber's input
 * names {@code ABSORBER} as its one specification; its set points end with the
 * solvent's flow, kg/s. A check valve's page sends {@code fluid_unit_boundary} (its unit boundary marked or not).
 */
public final class NetworkProtocol {
    /** The version every registrar of the mod carries. */
    public static final String VERSION = "icheme-53";

    private NetworkProtocol() {
    }
}
