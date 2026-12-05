package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** The active operator's view of a terminal. Kept in memory for display walls and reopened remote sessions. */
public record DcsDisplay(DcsView.Tab tab, DcsView.TagKind kind, String find, int page, DcsView.Span span, boolean picking,
                         @Nullable UUID trend, @Nullable WallFacts.View frame, String pickKind, String pickKey, String pickSlot,
                         int firstTag, TemperatureUnit temperature, PressureUnit pressure, FlowRateUnit flow) {
    public static final DcsDisplay DEFAULT = initial(DcsView.Tab.FLOWSHEET);
    /** Marks the wall's own menu in the existing control-panel opening data. Never a terminal viewport. */
    public static final DcsDisplay WALL_SETTINGS = initial(DcsView.Tab.WALL);
    private static final int KEY = 128, PICK_KIND = 16;

    private static DcsDisplay initial(DcsView.Tab tab) {
        return new DcsDisplay(tab, DcsView.TagKind.ALL, "", 0, DcsView.Span.FIVE_MINUTES, false, null, null, "", "", "", 0,
                TemperatureUnit.KELVIN, PressureUnit.PASCAL, FlowRateUnit.PER_SECOND);
    }

    public DcsDisplay {
        find = DcsView.find(find);
        page = Math.max(0, page);
        firstTag = Math.clamp(firstTag, 0, DcsView.TAG_PAGE - 1);
        if (pickKind.length() > PICK_KIND || pickKey.length() > KEY || pickSlot.length() > KEY)
            throw new IllegalArgumentException("Invalid DCS selection");
    }

    public void write(FriendlyByteBuf b) {
        b.writeVarInt(tab.ordinal());
        b.writeVarInt(kind.ordinal());
        b.writeUtf(find, DcsView.FIND_LIMIT);
        b.writeVarInt(page);
        b.writeVarInt(span.ordinal());
        b.writeBoolean(picking);
        b.writeBoolean(trend != null);
        if (trend != null) b.writeUUID(trend);
        b.writeBoolean(frame != null);
        if (frame != null) {
            b.writeVarInt(frame.x());
            b.writeVarInt(frame.y());
            b.writeVarInt(frame.width());
            b.writeVarInt(frame.height());
        }
        b.writeUtf(pickKind, PICK_KIND);
        b.writeUtf(pickKey, KEY);
        b.writeUtf(pickSlot, KEY);
        b.writeVarInt(firstTag);
        b.writeEnum(temperature);
        b.writeEnum(pressure);
        b.writeEnum(flow);
    }

    public static DcsDisplay read(FriendlyByteBuf b) {
        var tab = DcsView.Tab.of(b.readVarInt());
        var kind = DcsView.TagKind.of(b.readVarInt());
        var find = b.readUtf(DcsView.FIND_LIMIT);
        var page = b.readVarInt();
        var span = DcsView.Span.of(b.readVarInt());
        boolean picking = b.readBoolean();
        var trend = b.readBoolean() ? b.readUUID() : null;
        var frame = b.readBoolean() ? new WallFacts.View(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt()) : null;
        return new DcsDisplay(tab, kind, find, page, span, picking, trend, frame, b.readUtf(PICK_KIND), b.readUtf(KEY), b.readUtf(KEY),
                b.readVarInt(), b.readEnum(TemperatureUnit.class), b.readEnum(PressureUnit.class), b.readEnum(FlowRateUnit.class));
    }

    CompoundTag screen() {
        var tag = new CompoundTag();
        tag.putString("tab", tab.name());
        tag.putInt("spanSeconds", span.seconds());
        tag.putString("pickKind", pickKind);
        tag.putString("pickKey", pickKey);
        tag.putString("pickSlot", pickSlot);
        if (trend != null) tag.putUUID("trend", trend);
        tag.putBoolean("picking", picking);
        tag.putInt("firstTag", firstTag);
        tag.putString("temperatureUnit", temperature.name());
        tag.putString("pressureUnit", pressure.name());
        tag.putString("flowUnit", flow.name());
        return tag;
    }
}
