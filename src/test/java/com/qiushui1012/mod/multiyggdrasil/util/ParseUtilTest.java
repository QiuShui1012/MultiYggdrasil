package com.qiushui1012.mod.multiyggdrasil.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.UncheckedIOException;
import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.util.Base64;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;

public class ParseUtilTest {
    private static PublicKey key;
    private final JsonObject metadata = new JsonObject();

    @BeforeClass
    public static void generateKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        key = generator.generateKeyPair().getPublic();
    }

    private String pem() {
        return "-----BEGIN PUBLIC KEY-----\n" + Base64.getEncoder().encodeToString(key.getEncoded())
            + "\n-----END PUBLIC KEY-----\n";
    }

    @Test
    public void readsDocumentedSpelling() {
        metadata.addProperty("signaturePublickey", pem());
        assertEquals(key, ParseUtil.parseMetadataPublicKey(metadata).orElseThrow(AssertionError::new));
    }

    @Test
    public void readsAlternateSpelling() {
        metadata.addProperty("signaturePublicKey", pem());
        assertEquals(key, ParseUtil.parseMetadataPublicKey(metadata).orElseThrow(AssertionError::new));
    }

    @Test
    public void documentedSpellingTakesPrecedence() {
        metadata.addProperty("signaturePublickey", pem());
        metadata.addProperty("signaturePublicKey", "not a key");
        assertEquals(key, ParseUtil.parseMetadataPublicKey(metadata).orElseThrow(AssertionError::new));
    }

    @Test
    public void absentKeysRemainEmpty() {
        assertFalse(ParseUtil.parseMetadataPublicKey(metadata).isPresent());
    }

    @Test
    public void invalidDocumentedKeyIsNotReplacedByAlternateKey() {
        metadata.addProperty("signaturePublickey", "not a key");
        metadata.addProperty("signaturePublicKey", pem());
        assertThrows(UncheckedIOException.class, () -> ParseUtil.parseMetadataPublicKey(metadata));
    }

    @Test
    public void rejectsNonStringKeysWithoutFallingBack() {
        metadata.addProperty("signaturePublicKey", pem());
        metadata.add("signaturePublickey", JsonNull.INSTANCE);
        assertThrows(JsonParseException.class, () -> ParseUtil.parseMetadataPublicKey(metadata));
        metadata.remove("signaturePublickey");
        metadata.add("signaturePublicKey", new JsonArray());
        assertThrows(JsonParseException.class, () -> ParseUtil.parseMetadataPublicKey(metadata));
    }
}
