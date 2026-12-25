package com.wormzjl.icheme.client.gui.common.kit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/** Numbers as the process screens write them. */
public final class Format {
    private Format() {
    }

    /** One decimal; three significant figures below 0.05 (and not zero). */
    public static String number(double value) {
        return String.format(Locale.ROOT, value != 0 && Math.abs(value) < 0.05 ? "%.3g" : "%.1f", value);
    }

    /** The 7-segment digits a meter's window holds ({@link Column#BOX}), a minus sign one of them. */
    public static final int METER_DIGITS = 5;

    /**
     * {@code value} as an entry too narrow for it shows it at rest: a decimal number without the zeros that end it, one
     * decimal kept (10.200000 to 10.2); anything else as it is. What the player set is never rounded.
     */
    public static String entry(String value) {
        int point = value.indexOf('.'), end = value.length();
        if (point <= 0) return value;
        for (int i = value.charAt(0) == '-' ? 1 : 0; i < value.length(); i++)
            if (i != point && (value.charAt(i) < '0' || value.charAt(i) > '9')) return value;
        while (end > point + 2 && value.charAt(end - 1) == '0') end--;
        return value.substring(0, end);
    }

    /**
     * {@code value} as a meter shows it: a decimal number of more than {@link #METER_DIGITS} digits is rounded to the
     * decimals its window has room for (1.58594 to 1.5859, 101.3250 to 101.33), so it reads in the same digits as the
     * meters beside it; anything else as it is. A whole part wider than the window keeps every digit.
     */
    public static String meter(String value) {
        int point = value.indexOf('.');
        if (point <= 0 || value.length() - 1 <= METER_DIGITS) return value;
        for (int i = value.charAt(0) == '-' ? 1 : 0; i < value.length(); i++)
            if (i != point && (value.charAt(i) < '0' || value.charAt(i) > '9')) return value;
        var number = new BigDecimal(value);
        String shown = number.setScale(Math.max(0, METER_DIGITS - point), RoundingMode.HALF_UP).toPlainString();
        // Rounding may carry into one more whole digit (9.99996 to 10.0000): one decimal fewer then.
        int carried = shown.indexOf('.');
        return carried > point ? number.setScale(Math.max(0, METER_DIGITS - carried), RoundingMode.HALF_UP).toPlainString() : shown;
    }
}
