package com.qiushui1012.mod.multiyggdrasil.config;

import com.qiushui1012.lib.qualia.ini.Ini;
import com.qiushui1012.lib.qualia.ini.IniSection;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

public class ConfigFileTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void migratesLegacyBytesOnceAndReloadsTheEditedFile() throws IOException {
        Path dir = folder.getRoot().toPath();
        Path legacy = dir.resolve(ConfigAgent.LEGACY_FILE_NAME);
        Path current = dir.resolve(ConfigAgent.FILE_NAME);
        byte[] original = ("# 保留注释和换行\r\n[Skin]\r\ntype = OFFICIAL\r\nordinal = 1\r\n"
            + "sessionHost = https://example.org/yggdrasil/sessionserver\r\nunknown = foo").getBytes(StandardCharsets.UTF_8);
        Files.write(legacy, original);
        assertEquals(current, ConfigAgent.prepareConfig(dir));
        assertArrayEquals(original, Files.readAllBytes(current));
        assertEquals("https://example.org/yggdrasil/sessionserver", ConfigAgent.parse(current).getSources().get(0).getSessionRoot());

        byte[] edited = "[bar]\ntype = OFFICIAL\nordinal = 0\n".getBytes(StandardCharsets.UTF_8);
        Files.write(current, edited);
        Path selected = ConfigAgent.prepareConfig(dir);
        assertEquals("bar", ConfigAgent.parse(selected).getSources().get(0).getName());
        assertArrayEquals(edited, Files.readAllBytes(current));
        assertArrayEquals(original, Files.readAllBytes(legacy));
    }

    @Test
    public void preservesMalformedUserInput() throws IOException {
        Path dir = folder.getRoot().toPath();
        Path current = dir.resolve(ConfigAgent.FILE_NAME);
        byte[] malformed = "[foo\nordinal = 1\n".getBytes(StandardCharsets.UTF_8);
        Files.write(current, malformed);
        assertArrayEquals(malformed, Files.readAllBytes(ConfigAgent.prepareConfig(dir)));
    }

    @Test
    public void doesNotMaskAnUnreadableLegacyPathWithDefaults() throws IOException {
        Path dir = folder.getRoot().toPath();
        Path legacy = Files.createDirectory(dir.resolve(ConfigAgent.LEGACY_FILE_NAME));
        assertEquals(legacy, ConfigAgent.prepareConfig(dir));
        assertFalse(Files.exists(dir.resolve(ConfigAgent.FILE_NAME)));
    }

    @Test
    public void createsAUsableTemplateOnFirstStart() throws IOException {
        Path dir = folder.getRoot().toPath().resolve("config");
        Ini template = Ini.parse(ConfigAgent.prepareConfig(dir));
        assertFalse(template.isEmpty());
        for (BaseYggdrasilSource source : YggdrasilConfig.DEFAULT.getSources()) {
            IniSection section = template.sectionOrNull(source.getName());
            assertNotNull(section);
            assertEquals(source.getType().name(), section.getString("type", null));
            assertEquals(source.getOrdinal(), section.getInt("ordinal", -1));
        }
    }
}
