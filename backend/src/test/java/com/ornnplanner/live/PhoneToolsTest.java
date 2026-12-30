package com.ornnplanner.live;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** adb's server is ended only when it knows of no phone (a stand-in for adb: no phone is touched). */
@EnabledOnOs(OS.WINDOWS)
class PhoneToolsTest {

    @TempDir
    Path dir;

    private boolean ended(String listed) throws Exception {
        Path adb = dir.resolve("adb-de-teste.cmd");
        Files.writeString(adb, "@echo off\r\nif %1==kill-server (echo x>\"%~dp0fim\") else (echo List of devices attached" + listed + ")\r\n");
        Files.deleteIfExists(dir.resolve("fim"));
        new PhoneTools("", adb.toString()).lookAgain(adb);
        return Files.exists(dir.resolve("fim"));
    }

    @Test
    void anotherPhoneInUseIsLeftAlone() throws Exception {
        assertTrue(ended(""));
        assertFalse(ended("& echo abc\tdevice"));
        assertFalse(ended("& echo abc\tunauthorized"));
    }
}
