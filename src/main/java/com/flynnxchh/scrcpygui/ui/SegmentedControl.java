package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.controls.ToggleLabel;
import javafx.beans.NamedArg;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.event.EventHandler;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Skin;
import javafx.scene.input.KeyEvent;
import javafx.util.Duration;

/**
 * AtlantaFX's segmented control (the selected pill slides, styled in components.css) plus what it lacks: Tab
 * focus, so its arrow, Home and End keys are reachable, always exactly one selected segment, and reduced motion.
 */
public final class SegmentedControl extends atlantafx.base.controls.SegmentedControl {

    private final ReadOnlyIntegerWrapper selectedIndex = new ReadOnlyIntegerWrapper(0);

    /** @param labels comma-separated, so FXML can pass it: {@code <SegmentedControl labels="All, USB, Wi-Fi"/>} */
    public SegmentedControl(@NamedArg("labels") String labels) {
        super(labels.split(",\\s*"));
        animationDurationProperty().bind(Bindings.when(Motion.reducedProperty())
                .then(Duration.ZERO).otherwise(Motion.SEGMENT));
        setFocusTraversable(true);
        getSegments().forEach(s -> s.setFocusTraversable(false)); // one Tab stop, arrows move inside
        setAccessibleRole(AccessibleRole.RADIO_BUTTON);
        getToggleGroup().selectToggle(getSegments().get(0));
        announce();
        getToggleGroup().selectedToggleProperty().addListener((o, was, now) -> {
            if (now == null) {
                was.setSelected(true);
            } else {
                selectedIndex.set(getSegments().indexOf((ToggleLabel) now));
                announce();
            }
        });
    }

    /** AtlantaFX's key handler consumes every key, which would trap Tab here. */
    @Override
    protected Skin<?> createDefaultSkin() {
        Skin<?> skin = super.createDefaultSkin(); // sets the handler
        EventHandler<? super KeyEvent> keys = getOnKeyPressed();
        setOnKeyPressed(e -> {
            if (e.getCode().isNavigationKey()) {
                keys.handle(e);
            }
        });
        return skin;
    }

    public void select(int index) {
        getToggleGroup().selectToggle(getSegments().get(index));
    }

    public ReadOnlyIntegerProperty selectedIndexProperty() {
        return selectedIndex.getReadOnlyProperty();
    }

    private void announce() {
        setAccessibleText(getSegments().get(selectedIndex.get()).getText());
    }
}
