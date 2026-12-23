package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.ui.DeviceStatus.Filter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import javafx.animation.Interpolator;
import javafx.animation.RotateTransition;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.EventTarget;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

/** The device manager card: filters, the selection (kept by serial) and one {@link DeviceRow} per listed device. */
public class DevicePanelController {

    /** Below this card width, "Pair device" shrinks to its icon so the header never clips. */
    private static final double NARROW = 620;

    @FXML private VBox card;
    @FXML private SegmentedControl connection;
    @FXML private MenuButton filterButton;
    @FXML private Button refreshButton;
    @FXML private FontIcon refreshIcon;
    @FXML private Button pairButton;
    @FXML private ScrollPane scroll;
    @FXML private VBox rowBox;
    @FXML private VBox empty;
    @FXML private Label emptyTitle;
    @FXML private Button emptyPair;
    @FXML private Label noMatch;

    private final ObservableList<Device> devices = FXCollections.observableArrayList();
    private final ReadOnlyObjectWrapper<Device> selected = new ReadOnlyObjectWrapper<>();
    private final Map<String, DeviceRow> rows = new LinkedHashMap<>();
    private DeviceRow.Actions actions;
    private Function<Device, DeviceStatus> status;
    private Predicate<Device> canStart;
    private Runnable onOpen;
    private Filter.State stateFilter = Filter.State.ALL;
    private String query = "";

    @FXML
    private void initialize() {
        ToggleGroup group = new ToggleGroup();
        for (Filter.State s : Filter.State.values()) {
            RadioMenuItem item = new RadioMenuItem(s.label);
            item.setToggleGroup(group);
            item.setSelected(s == stateFilter);
            item.setOnAction(e -> {
                stateFilter = s;
                filterButton.getStyleClass().remove("filtering");
                if (s != Filter.State.ALL) {
                    filterButton.getStyleClass().add("filtering");
                }
                filterButton.setAccessibleText("Filter by state: " + s.label);
                refresh();
            });
            filterButton.getItems().add(item);
        }
        connection.selectedIndexProperty().addListener((o, a, b) -> refresh());
        card.widthProperty().addListener((o, a, w) -> pairButton.setText(w.doubleValue() < NARROW ? "" : "Pair device"));
        rowBox.addEventHandler(KeyEvent.KEY_PRESSED, this::onKey);
    }

    /**
     * @param canStart whether Start would work for a device right now
     * @param onOpen   a row was double-clicked; it is already selected
     */
    void init(DeviceRow.Actions actions, Function<Device, DeviceStatus> status, Predicate<Device> canStart,
              Runnable onOpen) {
        this.onOpen = onOpen;
        this.actions = actions;
        this.status = status;
        this.canStart = canStart;
    }

    /** Null disables the buttons: the tools aren't ready. */
    void setAdbActions(Runnable onRefresh, Runnable onPair) {
        refreshButton.setDisable(onRefresh == null);
        refreshButton.setOnAction(e -> {
            if (!Motion.reduced()) {
                RotateTransition turn = new RotateTransition(Motion.STATUS, refreshIcon);
                turn.setFromAngle(0);
                turn.setToAngle(360);
                turn.setInterpolator(Interpolator.EASE_OUT);
                turn.play();
            }
            onRefresh.run();
        });
        for (Button b : List.of(pairButton, emptyPair)) {
            b.setDisable(onPair == null);
            b.setOnAction(e -> onPair.run());
        }
    }

    void fireRefresh() {
        refreshButton.fire();
    }

    void setQuery(String text) {
        query = text;
        refresh();
    }

    ReadOnlyObjectProperty<Device> selected() {
        return selected.getReadOnlyProperty();
    }

    void select(Device d) {
        selected.set(d); // MainController refreshes the rows along with the other cards
    }

    /** Live view of the list, for a window that stays open while phones come and go. */
    ObservableList<Device> liveDevices() {
        return devices;
    }

    /** The same serial stays selected, or the selection clears if it disconnected. Call {@link #refresh} after. */
    void setDevices(List<Device> now) {
        devices.setAll(now);
        emptyTitle.setText("No devices found"); // until the first answer it says "Looking for devices…"
        Device before = selected.get();
        selected.set(before == null ? null : now.stream().filter(d -> d.serial().equals(before.serial()))
                .findFirst().orElse(null));
    }

    /** Brings every row up to date. Rows are reused, so a running status animation isn't cut. */
    void refresh() {
        Filter filter = new Filter(query, Filter.Connection.values()[connection.selectedIndexProperty().get()],
                stateFilter);
        List<Node> shown = new ArrayList<>();
        rows.keySet().retainAll(devices.stream().map(Device::serial).toList());
        for (Device d : devices) {
            DeviceStatus s = status.apply(d);
            DeviceRow row = rows.computeIfAbsent(d.serial(), k -> newRow(d));
            row.update(d, s, canStart.test(d), selected.get() != null && selected.get().serial().equals(d.serial()));
            if (filter.matches(d, s)) {
                shown.add(row);
            }
        }
        if (!rowBox.getChildren().equals(shown)) {
            rowBox.getChildren().setAll(shown);
        }
        show(scroll, !shown.isEmpty());
        show(empty, devices.isEmpty());
        show(noMatch, shown.isEmpty() && !devices.isEmpty());
    }

    private DeviceRow newRow(Device d) {
        DeviceRow row = new DeviceRow(d, actions);
        row.setOnMousePressed(e -> {
            row.requestFocus();
            select(row.device());
        });
        row.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !onButton(e.getTarget())) {
                onOpen.run();
            }
        });
        return row;
    }

    /** Clicking Start and then Stop quickly isn't a double click on the row. */
    private static boolean onButton(EventTarget target) {
        for (Node n = target instanceof Node t ? t : null; n != null && !(n instanceof DeviceRow); n = n.getParent()) {
            if (n instanceof Button) {
                return true;
            }
        }
        return false;
    }

    /** Up and Down move through the rows, Enter and Space select the focused one. */
    private void onKey(KeyEvent e) {
        if (!(e.getTarget() instanceof DeviceRow row)) {
            return; // a button inside the row handles its own keys
        }
        int step = switch (e.getCode()) {
            case UP -> -1;
            case DOWN -> 1;
            case ENTER, SPACE -> 0;
            default -> 2;
        };
        if (step == 2) {
            return;
        }
        e.consume();
        List<Node> all = rowBox.getChildren();
        DeviceRow target = (DeviceRow) all.get(Math.clamp(all.indexOf(row) + step, 0, all.size() - 1));
        target.requestFocus();
        select(target.device());
        double hidden = rowBox.getHeight() - scroll.getViewportBounds().getHeight();
        if (hidden > 0) { // centers the row as far as the list allows
            double center = target.getBoundsInParent().getCenterY() - scroll.getViewportBounds().getHeight() / 2;
            scroll.setVvalue(Math.clamp(center / hidden, 0, 1));
        }
    }

    private static void show(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }
}
