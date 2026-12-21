package com.qiushui1012.mod.multiyggdrasil.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.qiushui1012.mod.multiyggdrasil.config.ConfigAgent;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class TextureAuthorityTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    static JsonObject metadata(KeyPair pair, String... domains) {
        JsonObject metadata = new JsonObject();
        String key = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        metadata.addProperty("signaturePublickey", "-----BEGIN PUBLIC KEY-----\n" + key + "\n-----END PUBLIC KEY-----");
        JsonArray hosts = new JsonArray();
        for (String domain : domains) {
            hosts.add(new JsonPrimitive(domain));
        }
        metadata.add("skinDomains", hosts);
        return metadata;
    }

    static String sign(KeyPair pair, String value) throws GeneralSecurityException {
        Signature signer = Signature.getInstance("SHA1withRSA");
        signer.initSign(pair.getPrivate());
        signer.update(value.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(signer.sign());
    }

    @Test
    public void requiresOneAuthorityForTheSignatureAndEveryTexture() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        KeyPair first = generator.generateKeyPair();
        KeyPair second = generator.generateKeyPair();
        List<TextureAuthority> sources = Arrays.asList(
            TextureAuthority.fromMetadata(metadata(first, "example.org", ".foo.example.org")),
            TextureAuthority.fromMetadata(metadata(second, "bar.example.org"))
        );
        String value = Base64.getEncoder().encodeToString("example".getBytes(StandardCharsets.UTF_8));
        String signature = sign(first, value);
        List<String> allowed = Arrays.asList("https://example.org/a", "https://foo.example.org/b", "https://cdn.foo.example.org/c");
        assertTrue(TextureAuthority.isTrusted(sources, value, signature, allowed));
        assertFalse(TextureAuthority.isTrusted(sources, value, sign(second, value), allowed));
        assertFalse(TextureAuthority.isTrusted(sources, value + "A", signature, allowed));
        assertFalse(TextureAuthority.isTrusted(sources, value, "!", allowed));
        assertFalse(TextureAuthority.isTrusted(sources, value, signature, Collections.emptyList()));
        for (String url : Arrays.asList("https://bar.example.org/b", "https://notfoo.example.org/a", "file:///a",
            "https://example.org@foo.example.org/a", "https://example.org./a", "https://example.org.invalid/a", "https://[")) {
            assertFalse(TextureAuthority.isTrusted(sources, value, signature, Arrays.asList(allowed.get(0), url)));
        }
        assertThrows(IllegalArgumentException.class, () -> TextureAuthority.fromMetadata(metadata(first)));
        assertThrows(IllegalArgumentException.class, () -> TextureAuthority.fromMetadata(metadata(first, ".")));
    }

    @Test
    public void preservesValidLocalSourcesWithoutFallingBackOnInvalidEntries() throws IOException {
        Path dir = folder.getRoot().toPath();
        assertFalse(TextureAuthority.configuredRoots(dir).isEmpty());
        Path file = dir.resolve(ConfigAgent.FILE_NAME);
        Files.writeString(file, """
            [foo]
            type = BLESSING_SKIN
            ordinal = invalid
            apiRoot = https://example.net/
            [bar]
            type = BLESSING_SKIN
            ordinal = 1
            apiRoot = https://example.org/
            """);
        assertEquals(Collections.singleton(URI.create("https://example.org/")), TextureAuthority.configuredRoots(dir));
        Files.writeString(file, "");
        assertTrue(TextureAuthority.configuredRoots(dir).isEmpty());
    }

    @Test
    public void onlyUsesLocalHttpsSkinSourcesAndPrefersTheCurrentFile() throws IOException {
        Path dir = folder.getRoot().toPath();
        Path legacy = dir.resolve(ConfigAgent.LEGACY_FILE_NAME);
        Path current = dir.resolve(ConfigAgent.FILE_NAME);
        String source = "[foo]\ntype = BLESSING_SKIN\nordinal = 0\napiRoot = ";
        Files.write(legacy, (source + "https://example.org/api").getBytes(StandardCharsets.UTF_8));
        assertEquals(Collections.singleton(URI.create("https://example.org/api/")), TextureAuthority.configuredRoots(dir));
        for (String root : Arrays.asList("http://example.org/", "https://foo@example.org/", "https://example.org/?bar")) {
            Files.write(current, (source + root).getBytes(StandardCharsets.UTF_8));
            assertTrue(TextureAuthority.configuredRoots(dir).isEmpty());
        }
        Files.write(current, "[foo]\ntype = OFFICIAL\nordinal = 0\napiRoot = https://example.org/".getBytes(StandardCharsets.UTF_8));
        assertTrue(TextureAuthority.configuredRoots(dir).isEmpty());
        Files.write(current, "[foo\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(TextureAuthority.load(dir).isEmpty());
    }
}
