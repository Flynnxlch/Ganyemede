package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import org.junit.jupiter.api.Test;

/** DESIGN-GUI.md §3.2: numbers must not change width when their digits change. */
class FontsTest {

    @Test
    void bothWeightsLoad_withEqualWidthDigits() {
        ThemeManager.loadFonts();

        assertTrue(Font.getFamilies().containsAll(List.of("Inter Tabular", "Inter Tabular Medium")));
        for (String family : List.of("Inter Tabular", "Inter Tabular Medium")) {
            for (char digit = '1'; digit <= '9'; digit++) {
                assertEquals(width(family, "0000"), width(family, String.valueOf(digit).repeat(4)), 0.01, family);
            }
        }
    }

    private static double width(String family, String s) {
        Text t = new Text(s);
        t.setFont(Font.font(family, 14));
        assertEquals(family, t.getFont().getFamily()); // not a silent fallback
        return t.getLayoutBounds().getWidth();
    }
}
