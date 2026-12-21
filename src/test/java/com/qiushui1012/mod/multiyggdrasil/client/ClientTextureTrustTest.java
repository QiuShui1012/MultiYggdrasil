package com.qiushui1012.mod.multiyggdrasil.client;

import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTexture.Type;
import com.mojang.authlib.properties.Property;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ClientTextureTrustTest {
    private static String encode(String capeHost) {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"https://example.org/skin\",\"metadata\":{\"model\":\"slim\"}},"
            + "\"CAPE\":{\"url\":\"https://" + capeHost + "/cape\"}}}";
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    public void onlyAcceptsFullyTrustedTextureSets() throws GeneralSecurityException {
        KeyPair pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        TextureAuthority authority = TextureAuthority.fromMetadata(TextureAuthorityTest.metadata(pair, "example.org"));
        BiPredicate<Property, List<String>> trust = (texture, urls) -> TextureAuthority.isTrusted(
            Collections.singletonList(authority), texture.getValue(), texture.getSignature(), urls
        );
        String value = encode("example.org");
        Property texture = new Property("textures", value, TextureAuthorityTest.sign(pair, value));
        Map<Type, MinecraftProfileTexture> valid = ClientTextureTrust.unpack(texture, trust);
        assertEquals("slim", valid.get(Type.SKIN).getMetadata("model"));
        assertEquals("https://example.org/cape", valid.get(Type.CAPE).getUrl());
        String mixed = encode("foo.example.org");
        assertTrue(ClientTextureTrust.unpack(new Property("textures", mixed, TextureAuthorityTest.sign(pair, mixed)), trust).isEmpty());
        assertTrue(ClientTextureTrust.unpack(new Property("textures", value, TextureAuthorityTest.sign(pair, mixed)), trust).isEmpty());
    }

    @Test
    public void rejectsUnsignedOrMalformedPropertiesWithoutFetchingMetadata() {
        BiPredicate<Property, List<String>> unexpected = (texture, urls) -> {
            fail("Unexpected texture authority request");
            return false;
        };
        String value = encode("example.org");
        assertTrue(ClientTextureTrust.unpack(null, unexpected).isEmpty());
        assertTrue(ClientTextureTrust.unpack(new Property("textures", value), unexpected).isEmpty());
        assertTrue(ClientTextureTrust.unpack(new Property("textures", value, ""), unexpected).isEmpty());
        assertTrue(ClientTextureTrust.unpack(new Property("textures", "!", "foo"), unexpected).isEmpty());
        assertTrue(ClientTextureTrust.unpack(new Property("foo", value, "bar"), unexpected).isEmpty());
    }
}
