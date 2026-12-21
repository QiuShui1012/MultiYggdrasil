package com.qiushui1012.mod.multiyggdrasil.config;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FabricServerConfigTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void requiresExplicitOptInAndPreservesEdits() throws IOException {
        Path dir = folder.getRoot().toPath().resolve("config");
        assertFalse(FabricServerConfig.load(dir));
        Path file = dir.resolve("multiyggdrasil-server.toml");
        assertTrue(Files.isRegularFile(file));
        byte[] edited = "# example\r\nshow_login_source = true  # Tab\r\n".getBytes(StandardCharsets.UTF_8);
        Files.write(file, edited);
        assertTrue(FabricServerConfig.load(dir));
        assertArrayEquals(edited, Files.readAllBytes(file));
    }

    @Test
    public void hidesSourcesOnAmbiguousOrInvalidSettings() throws IOException {
        Path dir = folder.getRoot().toPath();
        Path file = dir.resolve("multiyggdrasil-server.toml");
        for (String setting : new String[]{"", "# show_login_source = true", "show_login_source = false",
            "show_login_source = \"true\"", "show_login_source = true\nshow_login_source = false"}) {
            byte[] original = setting.getBytes(StandardCharsets.UTF_8);
            Files.write(file, original);
            assertFalse(FabricServerConfig.load(dir));
            assertArrayEquals(original, Files.readAllBytes(file));
        }
    }
}
