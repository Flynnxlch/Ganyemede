package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.AdbKeyEvent;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;

/** The quick actions card: phone keys, screenshot, the Record toggle and the Behaviour toggles. */
public class QuickActionsController {

    @FXML private Pane deviceActions;
    @FXML private Button keyBack;
    @FXML private Button keyHome;
    @FXML private Button keyRecents;
    @FXML private Button keyVolumeDown;
    @FXML private Button keyVolumeUp;
    @FXML private Button keyWake;
    @FXML private Button keyPower;
    @FXML private Button screenshot;
    @FXML private ToggleButton record;
    @FXML private Tooltip recordTip;
    @FXML private Label recordHint;
    @FXML private Pane behaviourBox;
    @FXML private Label behaviourHint;
    @FXML private ToggleButton control;
    @FXML private ToggleButton stayAwake;
    @FXML private ToggleButton showTouches;
    @FXML private ToggleButton turnScreenOff;
    @FXML private ToggleButton powerOffOnClose;

    void init(Consumer<AdbKeyEvent> onKey, Runnable onScreenshot, Consumer<Boolean> onRecord,
              SettingsPanelController settings) {
        Map.of(keyBack, AdbKeyEvent.BACK, keyHome, AdbKeyEvent.HOME, keyRecents, AdbKeyEvent.RECENTS,
                keyVolumeDown, AdbKeyEvent.VOLUME_DOWN, keyVolumeUp, AdbKeyEvent.VOLUME_UP,
                keyWake, AdbKeyEvent.WAKE, keyPower, AdbKeyEvent.POWER)
                .forEach((button, key) -> button.setOnAction(e -> onKey.accept(key)));
        screenshot.setOnAction(e -> onScreenshot.run());
        record.setOnAction(e -> onRecord.accept(record.isSelected()));
        settings.mirrorBehaviour(List.of(control, stayAwake, showTouches, turnScreenOff, powerOffOnClose));
    }

    /** A click restarts a running mirror, so the toggles lock while that would do harm. */
    void setBehaviourLock(boolean starting, boolean recording) {
        behaviourBox.setDisable(starting || recording);
        // Tooltips don't show on disabled buttons, so the reason is written out.
        behaviourHint.setText("Locked while recording: a change restarts scrcpy and would split the video.");
        behaviourHint.setVisible(recording);
        behaviourHint.setManaged(recording);
    }

    void fireScreenshot() {
        screenshot.fire();
    }

    void fireRecord() {
        record.fire();
    }

    /**
     * @param usable         adb can talk to the selected device
     * @param recordUnlocked recording is chosen per launch, so it can't change while scrcpy runs
     */
    void update(boolean usable, boolean shooting, boolean armed, boolean recordUnlocked) {
        deviceActions.getChildren().stream().filter(n -> n != record).forEach(n -> n.setDisable(!usable));
        screenshot.setDisable(!usable || shooting);
        record.setDisable(!recordUnlocked);
        record.setSelected(armed);
        String text = armed ? "Recording is on for the next start" : "Record to a file when you start";
        recordTip.setText(text + " (Ctrl+R)");
        record.setAccessibleText(text);
        recordHint.setText(!armed ? "" : recordUnlocked ? "Records when you start" : "Locked while mirroring");
    }
}
