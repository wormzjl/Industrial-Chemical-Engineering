package com.wormzjl.icheme.world.item;

/** The operation selected in the Piping Multitool settings. */
public enum PipelineToolMode {
    PIPE, DATA, POWER, RESIZE, PAINT;

    public boolean editing() {
        return this == RESIZE || this == PAINT;
    }

    public boolean usesBore() {
        return this == PIPE || this == RESIZE;
    }

    public boolean usesPaint() {
        return this == PIPE || this == PAINT;
    }
}
