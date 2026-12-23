package com.flynnxchh.scrcpygui.ui;

import java.util.LinkedHashMap;
import java.util.Map;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;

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
        Row row = rows.computeIfAbsent(name, n -> {
            Row r = new Row(new Label(n), new Label());
            r.name().getStyleClass().add("fact-label");
            r.value().getStyleClass().add("fact-value");
            r.value().setWrapText(true);
            addRow(nextRow++, r.name(), r.value());
            return r;
        });
        row.value().setText(value);
    }

    /** The shown value, for tests; null if there is no such row. */
    String value(String name) {
        Row r = rows.get(name);
        return r == null ? null : r.value().getText();
    }
}
