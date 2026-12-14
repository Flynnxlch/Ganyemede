package com.flynnxchh.scrcpygui.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javafx.css.CssParser;
import org.junit.jupiter.api.Test;
import org.kordamp.ikonli.feather.Feather;

/** DESIGN-GUI.md §3, §8.4: colors live only in the two theme files, weights are 400/500, icons are Feather. */
class StylesCssTest {

    private static final Path RES = Path.of("src/main/resources/com/flynnxchh/scrcpygui");
    private static final Path JAVA = Path.of("src/main/java/com/flynnxchh/scrcpygui");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{3,8}\\b|rgba?\\(");
    private static final Pattern STRING = Pattern.compile("\"(?:[^\"\\\\\\n]|\\\\.)*\"");

    private static List<Path> files(Path dir, String ext) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> p.toString().endsWith(ext)).toList();
        }
    }

    private static String css(String name) throws IOException {
        return Files.readString(RES.resolve("css").resolve(name)).replaceAll("(?s)/\\*.*?\\*/", "");
    }

    @Test
    void colorsOnlyInThemeFiles() throws IOException {
        for (String name : List.of("components.css", "layout.css")) {
            assertFalse(COLOR.matcher(css(name)).find(), "hard-coded color in " + name);
        }
        for (Path fxml : files(RES, ".fxml")) {
            assertFalse(COLOR.matcher(Files.readString(fxml)).find(), "hard-coded color in " + fxml);
        }
        for (Path java : files(JAVA, ".java")) {
            // Only string literals: Javadoc links like {@link #add} look like hex colors.
            STRING.matcher(Files.readString(java)).results().forEach(s ->
                    assertFalse(COLOR.matcher(s.group()).find(), java + ": " + s.group()));
        }
    }

    @Test
    void noBoldWeights() throws IOException {
        for (Path p : files(RES.resolve("css"), ".css")) {
            assertFalse(Pattern.compile("-fx-font-weight:\\s*(bold|[5-9]00)").matcher(css(p.getFileName().toString()))
                    .find(), "use the Inter Tabular Medium family instead of a weight in " + p);
        }
    }

    @Test
    void bothThemesDefineTheSameTokens() throws IOException {
        assertEquals(tokens("theme-dark.css"), tokens("theme-light.css"));
    }

    private static Set<String> tokens(String name) throws IOException {
        return Pattern.compile("(?m)^\\s*(-(?:color|app)-[\\w-]+)\\s*:").matcher(css(name)).results()
                .map(m -> m.group(1)).collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    void appTokensUsedInCss_areDefined() throws IOException {
        Set<String> defined = tokens("theme-dark.css");
        for (String name : List.of("components.css", "layout.css")) {
            Pattern.compile("-app-[\\w-]+").matcher(css(name)).results().forEach(m ->
                    assertTrue(defined.contains(m.group()), m.group() + " in " + name));
        }
    }

    /** JavaFX only logs CSS mistakes at run time and drops the rule. */
    @Test
    void cssParsesWithoutErrors() throws IOException {
        for (Path p : files(RES.resolve("css"), ".css")) {
            CssParser.errorsProperty().clear();
            new CssParser().parse(p.toUri().toURL());
            assertEquals(List.of(), List.copyOf(CssParser.errorsProperty()), p.toString());
        }
    }

    /** A wrong icon name only fails when its screen opens. */
    @Test
    void everyIconLiteralExistsInFeather() throws IOException {
        List<Path> sources = new ArrayList<>(files(RES, ".fxml"));
        sources.addAll(files(JAVA, ".java"));
        Pattern literal = Pattern.compile("iconLiteral=\"([^\"]+)\"|\"((?:fth|md[a-z]{2})-[\\w-]+)\"");
        int n = 0;
        for (Path p : sources) {
            Matcher m = literal.matcher(Files.readString(p));
            while (m.find()) {
                n++;
                Feather.findByDescription(m.group(1) != null ? m.group(1) : m.group(2)); // throws if unknown
            }
        }
        assertTrue(n > 20, "expected to find the icons, found " + n);
    }
}
