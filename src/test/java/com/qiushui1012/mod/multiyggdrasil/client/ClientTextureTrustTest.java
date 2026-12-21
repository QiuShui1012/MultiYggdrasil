package com.qiushui1012.mod.multiyggdrasil.client;

import com.mojang.authlib.SignatureState;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.properties.Property;
import org.junit.BeforeClass;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

public class ClientTextureTrustTest {
    private static KeyPair pair;
    private static List<TextureAuthority> authorities;

    @BeforeClass
    public static void prepare() throws GeneralSecurityException {
        pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        authorities = List.of(TextureAuthority.fromMetadata(TextureAuthorityTest.metadata(pair, "example.org")));
    }

    private static Property signed(String textures) throws GeneralSecurityException {
        String json = "{\"textures\":{" + textures + "}}";
        String encoded = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        return new Property("textures", encoded, TextureAuthorityTest.sign(pair, encoded));
    }

    private static MinecraftProfileTextures unpack(Property property, MinecraftProfileTextures original) {
        return ClientTextureTrust.unpack(property, ignored -> original, () -> authorities);
    }

    @Test
    public void neverReplacesAnAcceptedVanillaTexture() {
        MinecraftProfileTexture skin = new MinecraftProfileTexture("https://textures.minecraft.net/texture/foo", Map.of());
        MinecraftProfileTextures vanilla = new MinecraftProfileTextures(skin, null, null, SignatureState.SIGNED);
        Property property = new Property("textures", "foo", "bar");
        assertSame(vanilla, ClientTextureTrust.unpack(property, ignored -> vanilla, () -> {
            throw new AssertionError("原版已接受纹理，无需查询外置来源");
        }));
    }

    @Test
    public void validatesExternalSkinsIncludingCapesAndElytraWhenVanillaReturnsEmpty() throws GeneralSecurityException {
        Property packed = signed("""
            "SKIN":{"url":"https://example.org/foo","metadata":{"model":"slim"}},
            "CAPE":{"url":"https://example.org/bar"},"ELYTRA":{"url":"https://example.org/xxx"}
            """);
        MinecraftProfileTextures result = unpack(packed, MinecraftProfileTextures.EMPTY);
        assertEquals(SignatureState.SIGNED, result.signatureState());
        assertNotNull(result.skin());
        assertNotNull(result.cape());
        assertNotNull(result.elytra());
        assertEquals("slim", result.skin().getMetadata("model"));
        assertEquals("https://example.org/foo", result.skin().getUrl());
        assertEquals("https://example.org/bar", result.cape().getUrl());
        assertEquals("https://example.org/xxx", result.elytra().getUrl());
    }

    @Test
    public void rejectsInvalidSignaturesAndAllTexturesWhenOneDomainIsUnknown() throws GeneralSecurityException {
        String skin = "\"SKIN\":{\"url\":\"https://example.org/foo\"}";
        Property valid = signed(skin);
        Property foreign = signed(skin + ",\"CAPE\":{\"url\":\"https://example.net/foo\"}");
        MinecraftProfileTextures invalid = new MinecraftProfileTextures(null, null, null, SignatureState.INVALID);
        for (Property property : List.of(foreign, signed("\"SKIN\":null"), signed(""), new Property("textures", valid.value()),
            new Property("textures", "!", "!"), new Property("textures", valid.value(), foreign.signature()),
            new Property("foo", valid.value(), valid.signature()))) {
            assertSame(invalid, unpack(property, invalid));
            assertSame(MinecraftProfileTextures.EMPTY, unpack(property, MinecraftProfileTextures.EMPTY));
        }
        assertNotNull(unpack(valid, invalid).skin());
    }

    @Test
    public void preservesVanillaUnsignedAndInvalidResultsWithoutGrantingTrust() throws GeneralSecurityException {
        MinecraftProfileTexture skin = new MinecraftProfileTexture("https://textures.minecraft.net/texture/foo", Map.of());
        MinecraftProfileTextures unsigned = new MinecraftProfileTextures(skin, null, null, SignatureState.UNSIGNED);
        MinecraftProfileTextures invalid = new MinecraftProfileTextures(skin, null, null, SignatureState.INVALID);
        Property foreign = signed("\"SKIN\":{\"url\":\"https://example.net/foo\"}");
        Property noSignature = new Property("textures", foreign.value());
        assertSame(unsigned, ClientTextureTrust.unpack(noSignature, ignored -> unsigned, () -> {
            throw new AssertionError("未签名属性不应触发外置信任查询");
        }));
        assertSame(invalid, unpack(foreign, invalid));
        assertSame(invalid, unpack(new Property("textures", foreign.value(), "!"), invalid));
    }
}
