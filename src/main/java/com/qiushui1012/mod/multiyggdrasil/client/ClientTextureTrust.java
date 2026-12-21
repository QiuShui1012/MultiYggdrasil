package com.qiushui1012.mod.multiyggdrasil.client;

import com.google.common.collect.Iterables;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
//#if AUTHLIB < 40000
import com.mojang.authlib.minecraft.InsecureTextureException;
//#endif
//#if AUTHLIB >= 31100
//$$ import com.mojang.authlib.minecraft.InsecurePublicKeyException;
//#endif
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTexture.Type;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.yggdrasil.response.MinecraftTexturesPayload;
import com.mojang.util.UUIDTypeAdapter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/** 仅在原版安全纹理查询失败时尝试本地皮肤站，登录和普通档案请求始终由原服务处理。 */
public final class ClientTextureTrust implements MinecraftSessionService {
    private static final Logger LOGGER = LogManager.getLogger(ClientTextureTrust.class);
    private static final Gson GSON = new GsonBuilder().registerTypeAdapter(UUID.class, new UUIDTypeAdapter()).create();
    private final MinecraftSessionService original;

    public ClientTextureTrust(MinecraftSessionService original) {
        this.original = original;
    }

    @Override
    public Map<Type, MinecraftProfileTexture> getTextures(GameProfile profile, boolean requireSecure) {
        if (!requireSecure) {
            return original.getTextures(profile, false);
        }
        try {
            Map<Type, MinecraftProfileTexture> vanilla = original.getTextures(profile, true);
            if (!vanilla.isEmpty()) {
                return vanilla;
            }
        //#if AUTHLIB >= 40000
        //$$ } catch (InsecurePublicKeyException | IllegalArgumentException e) {
        //#else
        } catch (InsecureTextureException | IllegalArgumentException e) {
        //#endif
            LOGGER.debug("Vanilla rejected the skin for {}; checking local authorities", profile.getId(), e);
        }
        Property property = Iterables.getFirst(profile.getProperties().get("textures"), null);
        return unpack(property, (texture, urls) -> TextureAuthority.isTrusted(texture.getValue(), texture.getSignature(), urls));
    }

    static Map<Type, MinecraftProfileTexture> unpack(@Nullable Property property, BiPredicate<Property, List<String>> trusted) {
        if (property == null || !"textures".equals(property.getName()) || property.getValue() == null
            || !property.hasSignature() || property.getSignature().isEmpty()) {
            return Collections.emptyMap();
        }
        try {
            String json = new String(Base64.getDecoder().decode(property.getValue()), StandardCharsets.UTF_8);
            MinecraftTexturesPayload payload = GSON.fromJson(json, MinecraftTexturesPayload.class);
            if (payload == null || payload.getTextures() == null || payload.getTextures().isEmpty()) {
                return Collections.emptyMap();
            }
            Map<Type, MinecraftProfileTexture> textures = payload.getTextures();
            List<String> urls = new ArrayList<>();
            for (Map.Entry<Type, MinecraftProfileTexture> entry : textures.entrySet()) {
                MinecraftProfileTexture texture = entry.getValue();
                if (entry.getKey() == null || texture == null || texture.getUrl() == null) {
                    return Collections.emptyMap();
                }
                urls.add(texture.getUrl());
            }
            return trusted.test(property, urls) ? textures : Collections.emptyMap();
        } catch (IllegalArgumentException | JsonParseException e) {
            LOGGER.debug("Rejected malformed texture payload", e);
            return Collections.emptyMap();
        }
    }

    @Override
    public void joinServer(GameProfile profile, String token, String serverId) throws AuthenticationException {
        original.joinServer(profile, token, serverId);
    }

    @Override
    @Nullable
    public GameProfile hasJoinedServer(GameProfile user, String serverId, @Nullable InetAddress address) throws AuthenticationUnavailableException {
        return original.hasJoinedServer(user, serverId, address);
    }

    //#if AUTHLIB >= 31100
    //$$ @Override
    //$$ public String getSecurePropertyValue(Property property) throws InsecurePublicKeyException {
    //$$     return original.getSecurePropertyValue(property);
    //$$ }
    //#endif

    @Override
    public GameProfile fillProfileProperties(GameProfile profile, boolean requireSecure) {
        return original.fillProfileProperties(profile, requireSecure);
    }
}
