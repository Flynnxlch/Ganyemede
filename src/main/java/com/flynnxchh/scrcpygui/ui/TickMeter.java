package com.flynnxchh.scrcpygui.ui;

import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/** A row of thin ticks filled up to a level, with the value as text beside it (DESIGN-GUI.md §6.7). */
public final class TickMeter extends HBox {

    static final int TICKS = 20;

    private final HBox ticks = new HBox();
    private final Label value = new Label();

    public TickMeter() {
        getStyleClass().add("tick-meter");
        setAlignment(Pos.CENTER_LEFT);
        ticks.getStyleClass().add("ticks");
        for (int i = 0; i < TICKS; i++) {
            Region tick = new Region();
            tick.getStyleClass().add("tick");
            ticks.getChildren().add(tick);
        }
        value.getStyleClass().add("tick-value");
        getChildren().setAll(ticks, value);
    }

    /**
     * @param level 0 to 1; values outside are clamped, and anything above 0 fills at least one tick
     * @param text  the value, e.g. {@code 8 Mbps}; the ticks themselves say nothing to screen readers
     */
    public void show(double level, String text) {
        double l = Math.clamp(level, 0, 1);
        int on = l > 0 ? Math.max(1, (int) Math.round(l * TICKS)) : 0;
        List<Node> all = ticks.getChildren();
        for (int i = 0; i < TICKS; i++) {
            List<String> classes = all.get(i).getStyleClass();
            classes.remove("tick-on");
            if (i < on) {
                classes.add("tick-on");
            }
        }
        value.setText(text);
    }
}
