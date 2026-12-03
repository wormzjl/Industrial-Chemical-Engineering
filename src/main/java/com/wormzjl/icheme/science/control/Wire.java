package com.wormzjl.icheme.science.control;

import java.util.Objects;

/** A wire from output pin {@code out} of block {@code from} to input pin {@code in} of block {@code to}, pins counted from 0. */
public record Wire(String from, int out, String to, int in) {
    public Wire {
        Objects.requireNonNull(from);
        Objects.requireNonNull(to);
        if (out < 0 || in < 0) throw new IllegalArgumentException("A wire's pin is counted from 0");
    }
}
