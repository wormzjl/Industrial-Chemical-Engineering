package com.wormzjl.icheme.science.math;

/**
 * fdlibm 5.3 {@code cos}, transliterated from {@code s_cos.c}, {@code k_cos.c}, {@code k_sin.c} and the first two ranges of
 * {@code e_rem_pio2.c} (netlib.org/fdlibm, "@(#)s_cos.c 1.3 95/01/18") with the reduced argument in locals instead of an
 * array, so a call allocates nothing: the JDK's own {@code FdLibm.Cos} allocates it at every argument above pi/4, and the
 * cubic's three-root branch takes three cosines (batch 2026-12-23-codebase-optimization). The arithmetic is the C source's
 * operation for operation, so the result is bitwise {@code StrictMath.cos}. Below {@link #END} only: past it the reduction
 * needs the long table of {@code 2/pi}. Used through {@link DeterministicMath#cos}.
 *
 * <pre>
 * ====================================================
 * Copyright (C) 1993 by Sun Microsystems, Inc. All rights reserved.
 *
 * Developed at SunSoft, a Sun Microsystems, Inc. business.
 * Permission to use, copy, modify, and distribute this
 * software is freely granted, provided that this notice
 * is preserved.
 * ====================================================
 * </pre>
 */
final class FdlibmCos {
    private FdlibmCos() {
    }

    private static final double C1 = 0x1.555555555554cp-5;  // 0x3FA55555, 0x5555554C
    private static final double C2 = -0x1.6c16c16c15177p-10; // 0xBF56C16C, 0x16C15177
    private static final double C3 = 0x1.a01a019cb159p-16;  // 0x3EFA01A0, 0x19CB1590
    private static final double C4 = -0x1.27e4f809c52adp-22; // 0xBE927E4F, 0x809C52AD
    private static final double C5 = 0x1.1ee9ebdb4b1c4p-29; // 0x3E21EE9E, 0xBDB4B1C4
    private static final double C6 = -0x1.8fae9be8838d4p-37; // 0xBDA8FAE9, 0xBE8838D4
    private static final double S1 = -0x1.5555555555549p-3; // 0xBFC55555, 0x55555549
    private static final double S2 = 0x1.111111110f8a6p-7;  // 0x3F811111, 0x1110F8A6
    private static final double S3 = -0x1.a01a019c161d5p-13; // 0xBF2A01A0, 0x19C161D5
    private static final double S4 = 0x1.71de357b1fe7dp-19; // 0x3EC71DE3, 0x57B1FE7D
    private static final double S5 = -0x1.ae5e68a2b9cebp-26; // 0xBE5AE5E6, 0x8A2B9CEB
    private static final double S6 = 0x1.5d93a5acfd57cp-33; // 0x3DE5D93A, 0x5ACFD57C
    private static final double INVPIO2 = 0x1.45f306dc9c883p-1; // 53 bits of 2/pi
    private static final double PIO2_1 = 0x1.921fb544p0;    // first 33 bits of pi/2
    private static final double PIO2_1T = 0x1.0b4611a626331p-34; // pi/2 - PIO2_1
    private static final double PIO2_2 = 0x1.0b4611a6p-34;  // second 33 bits of pi/2
    private static final double PIO2_2T = 0x1.3198a2e037073p-69; // pi/2 - (PIO2_1 + PIO2_2)
    private static final double PIO2_3 = 0x1.3198a2ep-69;   // third 33 bits of pi/2
    private static final double PIO2_3T = 0x1.b839a252049c1p-104; // pi/2 - (PIO2_1 + PIO2_2 + PIO2_3)
    /** The high words of {@code n pi/2}, n = 1 to 32: an argument that shares none of them loses no digits to its multiple. */
    private static final int[] NPIO2_HW = {
        0x3FF921FB, 0x400921FB, 0x4012D97C, 0x401921FB, 0x401F6A7A, 0x4022D97C, 0x4025FDBB, 0x402921FB,
        0x402C463A, 0x402F6A7A, 0x4031475C, 0x4032D97C, 0x40346B9C, 0x4035FDBB, 0x40378FDB, 0x403921FB,
        0x403AB41B, 0x403C463A, 0x403DD85A, 0x403F6A7A, 0x40407E4C, 0x4041475C, 0x4042106C, 0x4042D97C,
        0x4043A28C, 0x40446B9C, 0x404534AC, 0x4045FDBB, 0x4046C6CB, 0x40478FDB, 0x404858EB, 0x404921FB,
    };

    /** The end of the medium range, about {@code 2^19 pi/2}: the first magnitude whose high word is above 0x413921FB. */
    static final double END = Double.longBitsToDouble(0x413921FC_00000000L);

    /** @param x of a magnitude below {@link #END} */
    static double cos(double x) {
        int hx = high(x);
        int ix = hx & 0x7fffffff;
        if (ix <= 0x3fe921fb) return kernelCos(x, 0.0); // |x| ~<= pi/4
        // x = n pi/2 + (y0 + y1), |y0 + y1| <= pi/4.
        double y0, y1;
        int n;
        if (ix < 0x4002d97c) { // |x| < 3pi/4: n = +-1
            if (hx > 0) {
                double z = x - PIO2_1;
                if (ix != 0x3ff921fb) { // 33+53 bit pi is good enough
                    y0 = z - PIO2_1T;
                    y1 = (z - y0) - PIO2_1T;
                } else {                // near pi/2, use 33+33+53 bit pi
                    z -= PIO2_2;
                    y0 = z - PIO2_2T;
                    y1 = (z - y0) - PIO2_2T;
                }
                n = 1;
            } else {
                double z = x + PIO2_1;
                if (ix != 0x3ff921fb) {
                    y0 = z + PIO2_1T;
                    y1 = (z - y0) + PIO2_1T;
                } else {
                    z += PIO2_2;
                    y0 = z + PIO2_2T;
                    y1 = (z - y0) + PIO2_2T;
                }
                n = -1;
            }
        } else {
            double t = Math.abs(x);
            n = (int) (t * INVPIO2 + 0.5);
            double fn = n;
            double r = t - fn * PIO2_1;
            double w = fn * PIO2_1T; // 1st round good to 85 bit
            y0 = r - w;
            if (n >= 32 || ix == NPIO2_HW[n - 1]) {
                int j = ix >> 20;
                if (j - ((high(y0) >> 20) & 0x7ff) > 16) { // 2nd iteration needed, good to 118
                    t = r;
                    w = fn * PIO2_2;
                    r = t - w;
                    w = fn * PIO2_2T - ((t - r) - w);
                    y0 = r - w;
                    if (j - ((high(y0) >> 20) & 0x7ff) > 49) { // 3rd iteration needed, 151 bits accuracy
                        t = r;
                        w = fn * PIO2_3;
                        r = t - w;
                        w = fn * PIO2_3T - ((t - r) - w);
                        y0 = r - w;
                    }
                }
            }
            y1 = (r - y0) - w;
            if (hx < 0) {
                y0 = -y0;
                y1 = -y1;
                n = -n;
            }
        }
        return switch (n & 3) {
            case 0 -> kernelCos(y0, y1);
            case 1 -> -kernelSin(y0, y1);
            case 2 -> -kernelCos(y0, y1);
            default -> kernelSin(y0, y1);
        };
    }

    /** {@code __kernel_cos}: the cosine of {@code x + y} on {@code [-pi/4, pi/4]}, {@code y} the tail of {@code x}. */
    private static double kernelCos(double x, double y) {
        int ix = high(x) & 0x7fffffff;
        if (ix < 0x3e400000) return 1.0; // |x| < 2^-27
        double z = x * x;
        double r = z * (C1 + z * (C2 + z * (C3 + z * (C4 + z * (C5 + z * C6)))));
        if (ix < 0x3FD33333) return 1.0 - (0.5 * z - (z * r - x * y)); // |x| < 0.3
        double qx = ix > 0x3fe90000 ? 0.28125 : Double.longBitsToDouble((long) (ix - 0x00200000) << 32);
        double hz = 0.5 * z - qx;
        double a = 1.0 - qx;
        return a - (hz - (z * r - x * y));
    }

    /** {@code __kernel_sin} with a tail ({@code iy = 1}): the sine of {@code x + y} on {@code [-pi/4, pi/4]}. */
    private static double kernelSin(double x, double y) {
        if ((high(x) & 0x7fffffff) < 0x3e400000) return x; // |x| < 2^-27
        double z = x * x;
        double v = z * x;
        double r = S2 + z * (S3 + z * (S4 + z * (S5 + z * S6)));
        return x - ((z * (0.5 * y - v * r) - y) - v * S1);
    }

    private static int high(double x) {
        return (int) (Double.doubleToRawLongBits(x) >> 32);
    }
}
