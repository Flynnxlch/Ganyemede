import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Starts the app through the Maven Wrapper and shows progress instead of Maven's own output. Used by run.bat and
 * run.sh ("java launcher/Launcher.java"), not part of the app. Only redraws the current line, because old Windows
 * consoles have no cursor movement.
 */
public class Launcher {

    /** Printed by App once its window is open. */
    private static final String OPEN = "scrcpy GUI is open.";
    private static final int WIDTH = 30;
    private static final int KEPT_LINES = 40;
    private static final String[] ART = {
        "",
        "      .---------.              .-----------------------------.",
        "      |   ___   |              |  scrcpy GUI           _ o x |",
        "      |         |              |-----------------------------|",
        "      |  .   .  |              |                             |",
        "      |    ^    |   ------->   |          .       .          |",
        "      |  \\___/  |              |              ^              |",
        "      |         |              |          \\_______/          |",
        "      |    O    |              |                             |",
        "      '---------'              '-----------------------------'",
        "       your phone                       __|_____|__",
        "",
    };

    private enum Step {
        PREPARE("Preparing", 5), COPY("Copying files", 1), COMPILE("Compiling", 7);

        final String label;
        final double seconds; // roughly how long it takes, for the estimate inside the step

        Step(String label, double seconds) {
            this.label = label;
            this.seconds = seconds;
        }
    }

    private final PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
    private final Deque<String> lastLines = new ArrayDeque<>();
    private Step step = Step.PREPARE;
    private long stepStart = System.nanoTime();
    private int downloads;
    private boolean opening; // the build is done, the app is starting
    private boolean animating = true;
    private int shown; // characters on the line being redrawn
    private int frame;

    public static void main(String[] args) throws Exception {
        System.exit(new Launcher().run());
    }

    private int run() throws IOException, InterruptedException {
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        // ".\", because Windows can be set not to run programs from the current folder.
        Process maven = new ProcessBuilder(windows ? List.of("cmd", "/c", ".\\mvnw.cmd", "javafx:run")
                : List.of("sh", "./mvnw", "javafx:run"))
                .redirectErrorStream(true).redirectInput(ProcessBuilder.Redirect.INHERIT).start();
        out.println("Java " + Runtime.version().feature() + " found: " + System.getProperty("java.home"));
        out.println("[1/2] Building the app");
        Thread ticker = new Thread(this::animate);
        ticker.setDaemon(true);
        ticker.start();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(maven.getInputStream(),
                Charset.forName(System.getProperty("native.encoding"))))) {
            for (String line; (line = r.readLine()) != null; ) {
                read(line);
            }
        }
        int code = maven.waitFor();
        finish(code);
        return code;
    }

    private synchronized void read(String line) {
        if (opening) {
            if (line.equals(OPEN)) {
                animating = false;
                redraw("");
                out.println("The app is open. Its messages appear below.");
            } else if (!line.startsWith("[INFO]")) {
                redraw("");
                out.println(line);
            }
            return;
        }
        lastLines.add(line);
        if (lastLines.size() > KEPT_LINES) {
            lastLines.remove();
        }
        if (line.contains("Downloaded from ")) {
            downloads++;
        } else if (line.contains("--- resources:")) {
            enter(Step.COPY);
        } else if (line.contains("--- compiler:")) {
            enter(Step.COMPILE);
        } else if (line.contains("--- javafx:")) {
            endLine(bar(100));
            opening = true;
            out.println();
            out.println("[2/2] Opening the app");
            for (String art : ART) {
                out.println(art);
            }
        }
    }

    private void enter(Step next) {
        endLine(bar(100));
        step = next;
        stepStart = System.nanoTime();
    }

    private void animate() {
        while (true) {
            synchronized (this) {
                if (!animating) {
                    return;
                }
                redraw(opening ? stream() : bar(estimate()));
            }
            try {
                Thread.sleep(120);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Maven doesn't report percentages, so inside a step this is a guess that slows down and never reaches 100. */
    private int estimate() {
        double t = (System.nanoTime() - stepStart) / 1e9;
        return (int) (99 * (1 - Math.exp(-t / step.seconds)));
    }

    private String bar(int percent) {
        int full = percent * WIDTH / 100;
        return String.format("  %-14s[%s%s] %3d%%%s", step.label, "\u25A0".repeat(full), "\u25A1".repeat(WIDTH - full),
                percent, step == Step.PREPARE && downloads > 0 ? "  " + downloads + " files downloaded" : "");
    }

    /** Small packets travelling from the phone to the PC. */
    private String stream() {
        StringBuilder s = new StringBuilder("      phone ");
        for (int i = 0; i < 36; i++) {
            s.append((i - frame % 6 + 6) % 6 < 2 ? '=' : ' ');
        }
        frame++;
        return s + " PC   please wait";
    }

    private void redraw(String text) {
        out.print("\r" + text + " ".repeat(Math.max(0, shown - text.length())) + (text.isEmpty() ? "\r" : ""));
        out.flush();
        shown = text.length();
    }

    private void endLine(String text) {
        redraw(text);
        out.println();
        shown = 0;
    }

    private synchronized void finish(int code) {
        animating = false;
        if (code == 0) {
            redraw("");
            return;
        }
        if (opening) {
            redraw("");
            out.println();
            out.println("The app stopped with an error, exit code " + code + ". See the messages above.");
            return;
        }
        endLine(bar(estimate()) + "  failed");
        out.println();
        lastLines.stream().filter(l -> !l.startsWith("[INFO]")).forEach(out::println);
        out.println();
        out.println("The app could not be built, so it was not started. Exit code " + code + ". See the messages above.");
        out.println("On a first start, check your internet connection and run this again.");
    }
}
