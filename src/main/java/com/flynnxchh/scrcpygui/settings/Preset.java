package com.flynnxchh.scrcpygui.settings;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;

/** Quick choices for size, fps and bitrate (CLAUDE.md §10). {@code CUSTOM} = the user changed something by hand. */
public enum Preset {
    SMOOTH("Smooth", 1280, 60, 4),
    BALANCED("Balanced", 1920, 60, 8),
    BEST_QUALITY("Best quality", 0, 60, 16),
    LOW_BANDWIDTH("Low bandwidth (Wi-Fi)", 1024, 30, 2),
    CUSTOM("Custom", 0, 0, 0);

    private final String label;
    private final int maxSize;
    private final int maxFps;
    private final int videoBitRateM;

    Preset(String label, int maxSize, int maxFps, int videoBitRateM) {
        this.label = label;
        this.maxSize = maxSize;
        this.maxFps = maxFps;
        this.videoBitRateM = videoBitRateM;
    }

    /** Sets size, fps and bitrate, keeping every other setting. {@code CUSTOM} changes nothing. */
    public ScrcpyOptions applyTo(ScrcpyOptions current) {
        if (this == CUSTOM) {
            return current;
        }
        return current.toBuilder().maxSize(maxSize).maxFps(maxFps).videoBitRateM(videoBitRateM).build();
    }

    public String label() { return label; }
    public int maxSize() { return maxSize; }
    public int maxFps() { return maxFps; }
    public int videoBitRateM() { return videoBitRateM; }

    @Override
    public String toString() {
        return label; // shown by the ComboBox
    }
}
