package com.flynnxchh.scrcpygui.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/** Label and value rows. A row is created the first time its label is shown and then updated in place. */
public final class FactGrid extends GridPane {

    private record Row(Label name, Label value) {
    }

    private final Map<String, Row> rows = new LinkedHashMap<>();
    private int nextRow;

    public FactGrid() {
        getStyleClass().add("facts");
        ColumnConstraints names = new ColumnConstraints();
        names.setMinWidth(USE_PREF_SIZE);
        ColumnConstraints values = new ColumnConstraints();
        values.setHgrow(Priority.ALWAYS);
        getColumnConstraints().setAll(names, values);
    }

    void show(String name, String value) {
        row(name).value().setText(value);
    }

    /** Puts a color swatch before the row's label, so the rows are a chart's legend. */
    void mark(String name, String styleClass) {
        Region swatch = new Region();
        swatch.getStyleClass().addAll("legend", styleClass);
        row(name).name().setGraphic(swatch);
    }

    private Row row(String name) {
        return rows.computeIfAbsent(name, n -> {
            Row r = new Row(new Label(n), new Label());
            r.name().getStyleClass().add("fact-label");
            r.value().getStyleClass().add("fact-value");
            r.value().setWrapText(true);
            addRow(nextRow++, r.name(), r.value());
            return r;
        });
    }
}
