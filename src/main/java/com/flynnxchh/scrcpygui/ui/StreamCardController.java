package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.controls.ToggleSwitch;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.settings.Preset;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Hyperlink;

/** The stream settings card: the essentials, as a second view of the Settings page's own controls. */
public class StreamCardController {

    /** The highest quality preset fills the meter; a higher custom bitrate stays full. */
    private static final double FULL_MBPS = 32;

    @FXML private ComboBox<Preset> preset;
    @FXML private ComboBox<Integer> resolution;
    @FXML private ComboBox<Integer> fps;
    @FXML private ComboBox<Integer> quality;
    @FXML private ToggleSwitch audio;
    @FXML private TickMeter meter;
    @FXML private Button apply;
    @FXML private Hyperlink more;

    void init(SettingsPanelController settings, Runnable onMore) {
        settings.mirror(preset, resolution, fps, quality, audio, apply);
        more.setOnAction(e -> onMore.run());
        settings.optionsProperty().addListener((o, was, now) -> showBitRate(now));
        showBitRate(settings.optionsProperty().get());
    }

    private void showBitRate(ScrcpyOptions o) {
        meter.show(o.videoBitRateM() / FULL_MBPS, ""); // the number is in the selected device card, there's no room here
    }
}
