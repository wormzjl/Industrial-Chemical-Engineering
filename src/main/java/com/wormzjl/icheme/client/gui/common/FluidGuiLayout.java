package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;

/** Shared fluid-screen control positions, including the minimum supported 300px GUI width. Moved out of FluidDeviceScreen, where it was nested (finding C9). */
public final class FluidGuiLayout {
    private FluidGuiLayout(){}
    /** The screen's image at the player's scale: 8 px round it, 300 to 790 px wide; short doors scroll. */
    public static int imageWidth(int width){return Math.max(300,Math.min(790,width-16));}
    public static int imageHeight(int height){return Math.max(180,height-16);}
    /** The title strip's keys (TitleStrip.keys): the theme key, and left of it the help key where the page has a tour; the theme key stands where it always did. */
    public static List<Rect> titleKeys(int width,boolean help){return TitleStrip.keys(width,help?2:1);}
    /** The door columns' view on every page: from y {@code DOOR_TOP} to {@code DOOR_FOOT} px above the image's foot. */
    public static final int DOOR_TOP=74,DOOR_FOOT=52;
    public static final int HEIGHT=480;
    /** The door view in a window {@code height} GUI px high. */
    public static int doorView(int height){return imageHeight(height)-DOOR_FOOT-DOOR_TOP;}
    public static boolean fits(int width,int height,java.util.function.IntUnaryOperator tallest){
        return tallest.applyAsInt(imageWidth(width))<=doorView(height);
    }
    public record Slot(int x,int width){}
    /** A display key's width: the short labels (Mole, °C, kPa, /min) with room to spare (owner: the wider keys were "too big"). */
    static final int KEY=40;
    /**
     * Close and Apply at the left, then the display keys at the right, {@link #KEY} px each and 6 px apart: the
     * composition and flow basis, the temperature, pressure and flow-time unit. Close and Apply take what is left
     * up to 50 and 60 px, so Apply ends 4 px before the keys' strip ({@link #softKeys}).
     */
    public static List<Slot> footer(int width) {
        if(width<300)throw new IllegalArgumentException("Fluid GUI width below minimum");
        int[] natural={50,60},minimum={38,40};
        int keys=width-10-(4*KEY+3*6),available=keys-8-6-10,total=natural[0]+natural[1],floor=minimum[0]+minimum[1];
        int[] sizes=natural.clone();
        if(available<total)for(int i=0;i<2;i++)sizes[i]=minimum[i]+(natural[i]-minimum[i])*(available-floor)/(total-floor);
        var slots=new ArrayList<Slot>();slots.add(new Slot(10,sizes[0]));slots.add(new Slot(16+sizes[0],sizes[1]));
        for(int i=0;i<4;i++)slots.add(new Slot(keys+i*(KEY+6),KEY));
        return List.copyOf(slots);
    }
    /**
     * Back to console (control system brief 14, 6.3), a push key of text {@code textWidth} px wide on a screen {@code width} by
     * {@code height}: in the footer row's free gap from {@code left} to {@code right} where it fits, right-aligned there; else on
     * the row above, at the right (Copy keeps the left of that row).
     */
    public static Rect back(int width,int height,int left,int right,int textWidth){
        int w=Math.max(60,textWidth+12);
        if(right-left>=w)return new Rect(right-w,height-27,w,18);
        return new Rect(width-10-w,height-47,w,18);
    }
    /** Copy shares the secondary push slot unless Apply also needs it; then Copy sits on the row above. */
    public static Rect copy(int width,int height,boolean apply){
        if(apply)return new Rect(10,height-47,94,18);
        var slot=footer(width).get(1);
        return new Rect(slot.x(),height-27,slot.width(),18);
    }
    /** The strip the display keys (the footer's basis and units, slots 2 to 5, at {@code height} - 27) sit on: 4 px round them. */
    public static Rect softKeys(int width,int height) {
        var footer=footer(width);var first=footer.get(2);var last=footer.get(5);
        return new Rect(first.x()-4,height-31,last.x()+last.width()+4-(first.x()-4),26);
    }
    /**
     * The Overview's and the machine pages' door column's right edge, the column from x 10 (GUI_TOOLKIT_PLAN.md section
     * 14); its bar from here + 3, the divider at + 13, the tables' HMI screen from + 15. Three px over three eighths of the
     * width: at the design size "Temperature" then stands beside its box.
     */
    public static int side(int width) {
        if(width<300)throw new IllegalArgumentException("Fluid GUI width below minimum");
        return Math.clamp(width*3/8+3,120,190);
    }
    /** {@code count} tabs (at most 5: the DCS console's) sharing the width from x 10, each at most 130 wide. */
    public static List<Slot> tabs(int width,int count) {
        if(width<300||count<1||count>5)throw new IllegalArgumentException("Invalid fluid tabs");
        int size=Math.min(130,(width-20-6*(count-1))/count);var slots=new ArrayList<Slot>();
        for(int i=0;i<count;i++)slots.add(new Slot(10+i*(size+6),size));
        return List.copyOf(slots);
    }
}
