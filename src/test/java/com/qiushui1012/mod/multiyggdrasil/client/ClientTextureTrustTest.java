package com.qiushui1012.mod.multiyggdrasil.client;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.InsecurePublicKeyException;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTexture.Type;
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
import java.util.UUID;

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

    private static GameProfile profile(Property property) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), "example");
        profile.getProperties().put("textures", property);
        return profile;
    }

    @Test
    public void acceptsOnlySignedPayloadsWhoseTexturesShareOneAuthority() throws GeneralSecurityException {
        KeyPair keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        List<TextureAuthority> sources = List.of(TextureAuthority.fromMetadata(TextureAuthorityTest.metadata(keys, "example.org")));
        var vanilla = new YggdrasilMinecraftSessionService(ServicesKeySet.EMPTY, Proxy.NO_PROXY, YggdrasilEnvironment.PROD.getEnvironment()) {
        };
        ClientTextureTrust trust = new ClientTextureTrust(vanilla, () -> sources);
        String good = value("https://example.org/cape");
        String signature = TextureAuthorityTest.sign(keys, good);
        Property property = new Property("textures", good, signature);
        GameProfile profile = profile(property);
        Map<Type, MinecraftProfileTexture> result = trust.getTextures(profile, true);
        assertEquals(SKIN, result.get(Type.SKIN).getUrl());
        assertEquals("slim", result.get(Type.SKIN).getMetadata("model"));
        assertEquals("https://example.org/cape", result.get(Type.CAPE).getUrl());
        assertEquals("https://example.org/elytra", result.get(Type.ELYTRA).getUrl());
        assertSame(property, profile.getProperties().get("textures").iterator().next());
        assertThrows(InsecurePublicKeyException.class, () -> trust.getSecurePropertyValue(property));
        String other = value("https://example.org/other");
        String foreign = value("https://bar.example.org/cape");
        for (Property rejected : List.of(new Property("textures", good), new Property("textures", other, signature),
            new Property("textures", foreign, TextureAuthorityTest.sign(keys, foreign)), new Property("textures", "!", signature))) {
            assertThrows(InsecurePublicKeyException.class, () -> trust.getTextures(profile(rejected), true));
        }
    }

    @Test
    public void rejectsMalformedVanillaFallbackWithoutConsultingSkinSites() {
        var vanilla = new YggdrasilMinecraftSessionService(ServicesKeySet.EMPTY, Proxy.NO_PROXY, YggdrasilEnvironment.PROD.getEnvironment()) {
        };
        ClientTextureTrust trust = new ClientTextureTrust(vanilla, () -> {
            throw new AssertionError("非安全回退不应扩大纹理信任范围");
        });
        String nullSkin = Base64.getEncoder().encodeToString("{\"textures\":{\"SKIN\":null}}".getBytes(StandardCharsets.UTF_8));
        for (String encoded : List.of(nullSkin, "!")) {
            GameProfile malformed = profile(new Property("textures", encoded));
            assertEquals(Map.of(), trust.getTextures(malformed, false));
            assertThrows(InsecurePublicKeyException.MissingException.class, () -> trust.getTextures(malformed, true));
        }
    }

    @Test
    public void preservesVanillaResultsAndDoesNotUpgradeInsecureRequests() {
        Map<Type, MinecraftProfileTexture> expected = Map.of(Type.SKIN, new MinecraftProfileTexture(SKIN, Map.of()));
        var vanilla = new YggdrasilMinecraftSessionService(ServicesKeySet.EMPTY, Proxy.NO_PROXY, YggdrasilEnvironment.PROD.getEnvironment()) {
            @Override
            public Map<Type, MinecraftProfileTexture> getTextures(GameProfile profile, boolean requireSecure) {
                return requireSecure ? expected : Map.of();
            }
        };
        ClientTextureTrust trust = new ClientTextureTrust(vanilla, () -> {
            throw new AssertionError("原版已处理的纹理不应联系外置皮肤站");
        });
        GameProfile profile = profile(new Property("textures", value("https://example.org/cape"), "example"));
        assertSame(expected, trust.getTextures(profile, true));
        assertEquals(Map.of(), trust.getTextures(profile, false));
    }
}
