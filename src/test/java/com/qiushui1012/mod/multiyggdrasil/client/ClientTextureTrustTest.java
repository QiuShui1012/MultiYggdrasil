package com.qiushui1012.mod.multiyggdrasil.client;

import com.mojang.authlib.SignatureState;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import com.qiushui1012.mod.multiyggdrasil.auth.TextureAuthority;
import com.qiushui1012.mod.multiyggdrasil.auth.TextureAuthorityTest;
import org.junit.Test;

import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

public class ClientTextureTrustTest {
    @Test
    public void restoresExternalTexturesAfterVanillaReturnsSignedEmpty() throws GeneralSecurityException {
        KeyPair pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        TextureAuthority source = TextureAuthority.fromMetadata(TextureAuthorityTest.metadata(pair, "example.org"));
        String json = """
            {"textures":{"SKIN":{"url":"https://example.org/a","metadata":{"model":"slim"}},
                         "CAPE":{"url":"https://example.org/b"},"ELYTRA":{"url":"https://example.org/c"}}}
            """;
        String value = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        Property property = new Property("textures", value, TextureAuthorityTest.sign(pair, value));
        MinecraftProfileTextures result = ClientTextureTrust.resolve(MinecraftProfileTextures.EMPTY, property, () -> List.of(source));
        assertEquals(SignatureState.SIGNED, result.signatureState());
        assertNotNull(result.skin());
        assertEquals("slim", result.skin().getMetadata("model"));
        assertNotNull(result.cape());
        assertEquals("https://example.org/b", result.cape().getUrl());
        assertNotNull(result.elytra());
        assertEquals("https://example.org/c", result.elytra().getUrl());
        String changed = Base64.getEncoder().encodeToString(json.replace("/b", "/foo").getBytes(StandardCharsets.UTF_8));
        assertSame(MinecraftProfileTextures.EMPTY, ClientTextureTrust.resolve(MinecraftProfileTextures.EMPTY,
            new Property("textures", changed, property.signature()), () -> List.of(source)));
    }

    @Test
    public void handlesInvalidEntriesInTheOriginalDecoder() {
        var session = MinecraftServicesDiscoveryService.createOffline(Proxy.NO_PROXY)
            .createMinecraftSessionService();
        String json = "{\"textures\":{\"SKIN\":null}}";
        String value = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        assertSame(MinecraftProfileTextures.EMPTY, ClientTextureTrust.unpackTextures(session, new Property("textures", value)));
    }

    @Test
    public void leavesVanillaAndUnsignedTexturesUntouchedWithoutLoadingMetadata() {
        Supplier<List<TextureAuthority>> unused = () -> {
            throw new AssertionError("Unexpected metadata request");
        };
        MinecraftProfileTexture skin = new MinecraftProfileTexture("https://textures.minecraft.net/texture/abc", Map.of());
        MinecraftProfileTextures verified = new MinecraftProfileTextures(skin, null, null, SignatureState.SIGNED);
        assertSame(verified, ClientTextureTrust.resolve(verified, new Property("textures", "foo", "bar"), unused));
        MinecraftProfileTextures unsigned = new MinecraftProfileTextures(skin, null, null, SignatureState.UNSIGNED);
        assertSame(unsigned, ClientTextureTrust.resolve(unsigned, new Property("textures", "foo"), unused));
        assertSame(unsigned, ClientTextureTrust.resolve(unsigned, new Property("textures", "!", "bar"), unused));
    }
}
