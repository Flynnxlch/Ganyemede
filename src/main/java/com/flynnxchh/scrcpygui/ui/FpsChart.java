package com.flynnxchh.scrcpygui.ui;

import java.util.List;
import java.util.OptionalInt;
import javafx.scene.AccessibleRole;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;

/** The frame rate of the last 60 seconds, with a dashed target line (DESIGN-GUI.md §6.13). Not animated. */
public final class FpsChart extends Region {

    private static final int SECONDS = 60;
    private static final double LINE = 2;
    private static final int MIN_TOP = 30;
    private static final double MIN_HEIGHT = 12;

    private final Canvas canvas = new Canvas();
    // Never visible: a Canvas has no CSS, so these resolve the theme's colors for it.
    private final Label line = new Label();
    private final Label dashes = new Label();
    private List<Integer> perSecond = List.of();
    private OptionalInt target = OptionalInt.empty();

    public FpsChart() {
        getStyleClass().add("fps-chart");
        line.getStyleClass().add("chart-line");
        dashes.getStyleClass().add("chart-target");
        line.setVisible(false);
        dashes.setVisible(false);
        getChildren().setAll(line, dashes, canvas);
        line.textFillProperty().addListener((o, a, b) -> draw());
        dashes.textFillProperty().addListener((o, a, b) -> draw());
        setAccessibleRole(AccessibleRole.IMAGE_VIEW);
        setMinSize(0, 0);
    }

    /** @param fps one value per second, oldest first */
    void show(List<Integer> fps, OptionalInt targetFps) {
        if (fps.equals(perSecond) && targetFps.equals(target)) {
            return;
        }
        perSecond = fps;
        target = targetFps;
        setAccessibleText("Frame rate of the last minute" + (fps.isEmpty() ? "" : ", now " + fps.getLast() + " fps")
                + (targetFps.isPresent() ? ", target " + targetFps.getAsInt() + " fps" : ""));
        draw();
    }

    @Override
    protected void layoutChildren() {
        if (canvas.getWidth() != getWidth() || canvas.getHeight() != getHeight()) {
            canvas.setWidth(getWidth());
            canvas.setHeight(getHeight());
            draw();
        }
    }

    private void draw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        GraphicsContext g = canvas.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);
        if (h < MIN_HEIGHT) {
            return; // squeezed out by a suggestion: a flat line would look like a value
        }
        double top = Math.max(MIN_TOP, 1.15 * Math.max(target.orElse(0),
                perSecond.stream().mapToInt(Integer::intValue).max().orElse(0)));
        g.setLineWidth(1);
        if (target.isPresent()) {
            double y = Math.round(y(target.getAsInt(), top, h)) + 0.5;
            g.setStroke(dashes.getTextFill());
            g.setLineDashes(4, 4);
            g.strokeLine(0, y, w, y);
            g.setLineDashes();
        }
        g.setStroke(line.getTextFill());
        g.setLineWidth(LINE);
        double step = w / (SECONDS - 1);
        double x = w - step * (perSecond.size() - 1); // the newest value is at the right edge
        g.beginPath();
        for (int i = 0; i < perSecond.size(); i++) {
            double y = y(perSecond.get(i), top, h);
            if (i == 0) {
                g.moveTo(x, y);
            } else {
                g.lineTo(x + i * step, y);
            }
        }
        g.stroke();
    }

    private static double y(double fps, double top, double h) {
        return h - LINE - fps / top * (h - 2 * LINE);
    }
}
