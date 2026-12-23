package com.flynnxchh.scrcpygui.perf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.util.FakeShell;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AdbShellSessionTest {

    private static final Duration LONG = Duration.ofSeconds(5);

    private final List<FakeShell> opened = new ArrayList<>();
    private final AdbShellSession session = new AdbShellSession(() -> {
        FakeShell s = new FakeShell(c -> c.equals("hang") ? null : c.equals("bare") ? "no newline" : c + "\n");
        opened.add(s);
        return s;
    });

    @Test
    void answersManyCommands_withOneShell() {
        assertEquals(Optional.of("a\n"), session.run("a", LONG));
        assertEquals(Optional.of("no newline"), session.run("bare", LONG));
        assertEquals(Optional.of("b\n"), session.run("b", LONG));
        assertEquals(1, opened.size());
    }

    @Test
    void timeout_killsTheShell_andLaterOpensANewOne() throws Exception {
        assertEquals(Optional.empty(), session.run("hang", Duration.ofMillis(50)));
        assertFalse(opened.get(0).isAlive());
        assertEquals(Optional.empty(), session.run("a", LONG), "not at once: the phone may be gone");
        assertEquals(1, opened.size());
        Thread.sleep(AdbShellSession.REOPEN_DELAY);
        assertEquals(Optional.of("a\n"), session.run("a", LONG));
        assertEquals(2, opened.size());
    }

    @Test
    void close_endsARunningCommand_andOpensNothingAfterwards() throws Exception {
        Thread t = Thread.ofVirtual().start(() -> session.run("hang", LONG));
        while (opened.isEmpty() || opened.get(0).commands.isEmpty()) {
            Thread.sleep(5);
        }
        session.close();
        t.join(2000);
        assertFalse(t.isAlive());
        assertFalse(opened.get(0).isAlive());
        assertEquals(Optional.empty(), session.run("a", LONG));
        assertEquals(1, opened.size());
    }

    @Test
    void quote_isSafeForThePhonesShell() {
        assertEquals("'a b(c)$(reboot)'", AdbShellSession.quote("a b(c)$(reboot)"));
        assertEquals("'it'\\''s'", AdbShellSession.quote("it's"));
        assertTrue(AdbShellSession.quote("").equals("''"));
    }
}
