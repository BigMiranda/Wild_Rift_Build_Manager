package com.ornnplanner.arena.draft;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** scrcpy kept open, with stand-ins for scrcpy and adb: no phone is touched. */
@EnabledOnOs(OS.WINDOWS)
class PhoneMirrorTest {

    @TempDir
    Path dir;

    private PhoneMirrorService service(String mirror) throws Exception {
        Files.writeString(dir.resolve("espelho-de-teste.cmd"), "@echo off\r\n" + mirror);
        // the phone is on the cable while the file "cabo" exists
        Files.writeString(dir.resolve("adb-de-teste.cmd"), "@echo off\r\necho List of devices attached\r\nif exist \"%~dp0cabo\" echo abc\tdevice\r\n");
        return new PhoneMirrorService(new com.ornnplanner.live.PhoneTools(dir.resolve("espelho-de-teste.cmd").toString(), dir.resolve("adb-de-teste.cmd").toString()), 30);
    }

    private static PhoneMirrorService.State until(PhoneMirrorService s, Predicate<PhoneMirrorService.State> ok) throws InterruptedException {
        for (long end = System.currentTimeMillis() + 15_000; System.currentTimeMillis() < end; Thread.sleep(20)) {
            if (ok.test(s.state())) {
                return s.state();
            }
        }
        return s.state();
    }

    @Test
    void itWaitsForTheCableAndComesBackUntilTheUserClosesTheWindow() throws Exception {
        // ends as a slipped cable (2) twice, then as a closed window (0)
        PhoneMirrorService s = service("echo x>>\"%~dp0vezes\"\r\nfor /f %%c in ('%SystemRoot%\\System32\\find.exe /c \"x\" ^< \"%~dp0vezes\"') do if %%c geq 3 exit 0\r\nexit 2\r\n");
        assertEquals("esperando", s.start().etapa);
        Thread.sleep(300);
        assertFalse(Files.exists(dir.resolve("vezes")), "sem celular no cabo, nada abre");
        Files.writeString(dir.resolve("cabo"), "");
        PhoneMirrorService.State end = until(s, x -> !x.ligado);
        assertFalse(end.ligado, "a janela fechada pelo usuário fica fechada");
        assertEquals(3, Files.readAllLines(dir.resolve("vezes")).size());
    }

    @Test
    void oneThatNeverOpensGivesUpAndSaysWhy() throws Exception {
        Files.writeString(dir.resolve("cabo"), "");
        PhoneMirrorService s = service("exit 1\r\n");
        assertTrue(s.start().ligado);
        PhoneMirrorService.State end = until(s, x -> !x.ligado);
        assertNotNull(end.aviso);
        assertNotNull(new PhoneMirrorService(new com.ornnplanner.live.PhoneTools(dir.resolve("nada.exe").toString(), ""), 30).start().aviso, "sem o scrcpy no lugar dito");
    }
}
