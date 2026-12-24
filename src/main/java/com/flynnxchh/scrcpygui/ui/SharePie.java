package com.flynnxchh.scrcpygui.ui;

import java.util.List;
import java.util.stream.DoubleStream;
import java.util.stream.Stream;
import javafx.geometry.HPos;
import javafx.geometry.VPos;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;

/** App / other / free as a pie, or a text while there are no values (DESIGN-GUI.md §6.13). Not animated. */
public final class SharePie extends Region {

    private final List<Arc> slices = Stream.of("share-app", "share-other", "share-free").map(style -> {
        Arc a = new Arc();
        a.setType(ArcType.ROUND);
        a.getStyleClass().addAll("pie-slice", style);
        return a;
    }).toList();
    private final Label missing = new Label();

    public SharePie() {
        missing.getStyleClass().add("row-subtitle");
        missing.setWrapText(true);
        getChildren().setAll(slices);
        getChildren().add(missing);
        setAccessibleRole(AccessibleRole.IMAGE_VIEW);
        setMinSize(0, 110);
        setPrefSize(150, 150);
    }

    /** Clockwise from the top, in proportion to their sum. */
    void show(double app, double other, double free) {
        double[] v = {app, other, free};
        double sum = DoubleStream.of(v).sum();
        double start = 90;
        for (int i = 0; i < v.length; i++) {
            Arc a = slices.get(i);
            double extent = sum <= 0 ? 0 : -360 * v[i] / sum;
            a.setStartAngle(start);
            a.setLength(extent);
            a.setVisible(extent != 0); // an empty slice would still draw its outline
            start += extent;
        }
        missing.setText("");
        setAccessibleText("App " + PerfText.percent(app) + ", other " + PerfText.percent(other) + ", free "
                + PerfText.percent(free));
    }

    void showMissing(String text) {
        slices.forEach(a -> a.setVisible(false));
        missing.setText(text);
        setAccessibleText(text);
    }

    /** Degrees of the visible slices, for tests. */
    List<Double> angles() {
        return slices.stream().map(a -> a.isVisible() ? -a.getLength() : 0).toList();
    }

    @Override
    protected void layoutChildren() {
        double radius = Math.max(0, Math.min(getWidth(), getHeight()) / 2 - 1);
        for (Arc a : slices) {
            a.setCenterX(getWidth() / 2);
            a.setCenterY(getHeight() / 2);
            a.setRadiusX(radius);
            a.setRadiusY(radius);
        }
        layoutInArea(missing, 0, 0, getWidth(), getHeight(), 0, HPos.CENTER, VPos.CENTER);
    }
}
