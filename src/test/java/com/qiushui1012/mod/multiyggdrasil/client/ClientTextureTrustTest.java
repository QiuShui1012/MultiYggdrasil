package com.qiushui1012.mod.multiyggdrasil.client;

import com.mojang.authlib.SignatureState;
import com.mojang.authlib.minecraft.InsecurePublicKeyException;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.yggdrasil.ServicesKeySet;
import com.mojang.authlib.yggdrasil.YggdrasilEnvironment;
import com.mojang.authlib.yggdrasil.YggdrasilMinecraftSessionService;
import org.junit.Test;

import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

public class ClientTextureTrustTest {
    private static final String SKIN = "https://example.org/skin";

    private static String value(String cape) {
        String json = "{\"textures\":{\"SKIN\":{\"url\":\"" + SKIN + "\",\"metadata\":{\"model\":\"slim\"}},"
            + "\"CAPE\":{\"url\":\"" + cape + "\"},\"ELYTRA\":{\"url\":\"https://example.org/elytra\"}}}";
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private static class Vanilla extends YggdrasilMinecraftSessionService {
        Vanilla() {
            super(ServicesKeySet.EMPTY, Proxy.NO_PROXY, YggdrasilEnvironment.PROD.getEnvironment());
        }
    }

    @Test
    public void checksOriginalSignatureAndAllTextureUrlsWhenVanillaReturnsEmpty() throws GeneralSecurityException {
        KeyPair keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        List<TextureAuthority> authorities = List.of(TextureAuthority.fromMetadata(TextureAuthorityTest.metadata(keys, "example.org")));
        String good = value("https://example.org/cape");
        String signature = TextureAuthorityTest.sign(keys, good);
        Property property = new Property("textures", good, signature);
        Vanilla vanilla = new Vanilla();
        ClientTextureTrust trust = new ClientTextureTrust(vanilla, () -> authorities);
        MinecraftProfileTextures textures = trust.unpackTextures(property);
        assertEquals(SKIN, textures.skin().getUrl());
        assertEquals("slim", textures.skin().getMetadata("model"));
        assertEquals("https://example.org/cape", textures.cape().getUrl());
        assertEquals("https://example.org/elytra", textures.elytra().getUrl());
        assertEquals(SignatureState.SIGNED, textures.signatureState());
        assertThrows(InsecurePublicKeyException.class, () -> trust.getSecurePropertyValue(property));
        String foreign = value("https://bar.example.org/cape");
        for (Property rejected : List.of(new Property("textures", good), new Property("textures", good, "invalid"),
            new Property("textures", value("https://example.org/other"), signature),
            new Property("textures", foreign, TextureAuthorityTest.sign(keys, foreign)))) {
            assertEquals(vanilla.unpackTextures(rejected), trust.unpackTextures(rejected));
        }
    }

    @Test
    public void keepsSignedAndUnsignedVanillaTexturesWithoutFetchingMetadata() {
        MinecraftProfileTexture skin = new MinecraftProfileTexture(SKIN, Map.of());
        for (SignatureState state : List.of(SignatureState.SIGNED, SignatureState.UNSIGNED)) {
            MinecraftProfileTextures expected = new MinecraftProfileTextures(skin, null, null, state);
            Vanilla vanilla = new Vanilla() {
                @Override
                public MinecraftProfileTextures unpackTextures(Property property) {
                    return expected;
                }
            };
            ClientTextureTrust trust = new ClientTextureTrust(vanilla, () -> {
                throw new AssertionError("原版已签名或未签名的纹理不需要访问外置皮肤站");
            });
            String value = value("https://example.org/cape");
            Property property = state == SignatureState.SIGNED ? new Property("textures", value, "example") : new Property("textures", value);
            assertSame(expected, trust.unpackTextures(property));
        }
    }

    @Test
    public void untrustedTexturesKeepTheOriginalInvalidState() {
        MinecraftProfileTexture skin = new MinecraftProfileTexture(SKIN, Map.of());
        MinecraftProfileTextures invalid = new MinecraftProfileTextures(skin, null, null, SignatureState.INVALID);
        Vanilla vanilla = new Vanilla() {
            @Override
            public MinecraftProfileTextures unpackTextures(Property property) {
                return invalid;
            }
        };
        Property property = new Property("textures", value("https://example.org/cape"), "invalid");
        ClientTextureTrust trust = new ClientTextureTrust(vanilla, List::of);
        assertSame(invalid, trust.unpackTextures(property));
    }

    @Test
    public void malformedTexturesCannotInterruptLoading() {
        ClientTextureTrust trust = new ClientTextureTrust(new Vanilla(), List::of);
        for (String json : List.of("{\"textures\":{\"SKIN\":null}}", "{\"textures\":{\"SKIN\":{\"url\":\"https://[\"}}}")) {
            String value = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            assertSame(MinecraftProfileTextures.EMPTY, trust.unpackTextures(new Property("textures", value, "invalid")));
        }
    }
}
