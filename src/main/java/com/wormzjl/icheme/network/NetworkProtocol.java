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
 * 2026-11-17-three-phase-separator): a vessel's view carries what its outlets carry beside their own phase.
 * {@code icheme-8} (batch 2026-11-16-solute-reaction-system, WP3b): a fluid edit's controls carry {@code contentsOf}, the
 * preset whose contents a generator takes, and a fluid menu's presets carry their {@code contents}; that value stayed on
 * the batch's branch. {@code icheme-9} (release 0.35.3): the furnace snapshot carries the partner coil duty, the radiant
 * duty limit, the fouling resistance and the wall condition. {@code icheme-10}: {@code icheme-8}'s payloads with
 * {@code icheme-9}'s.</p>
 */
public final class NetworkProtocol {
    /** The version every registrar of the mod carries. */
    public static final String VERSION = "icheme-10";

    private NetworkProtocol() {
    }
}
