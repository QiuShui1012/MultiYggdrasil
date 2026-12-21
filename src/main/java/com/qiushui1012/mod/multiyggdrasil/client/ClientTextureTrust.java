package com.qiushui1012.mod.multiyggdrasil.client;

import com.google.common.collect.Iterables;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.minecraft.InsecurePublicKeyException;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTexture.Type;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.yggdrasil.ProfileResult;
import com.mojang.authlib.yggdrasil.response.MinecraftTexturesPayload;
import com.mojang.logging.LogUtils;
import com.mojang.util.UUIDTypeAdapter;
import org.slf4j.Logger;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import javax.annotation.Nullable;

/** 只为客户端皮肤加载器补充本地可信纹理，原会话服务继续处理账号和其他属性。 */
public final class ClientTextureTrust implements MinecraftSessionService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().registerTypeAdapter(UUID.class, new UUIDTypeAdapter()).create();
    private final MinecraftSessionService original;
    private final Supplier<List<TextureAuthority>> sources;

    public ClientTextureTrust(MinecraftSessionService original) {
        this(original, TextureAuthority::configured);
    }

    ClientTextureTrust(MinecraftSessionService original, Supplier<List<TextureAuthority>> sources) {
        this.original = original;
        this.sources = sources;
    }

    @Override
    public Map<Type, MinecraftProfileTexture> getTextures(GameProfile profile, boolean requireSecure) {
        try {
            return original.getTextures(profile, requireSecure);
        } catch (InsecurePublicKeyException.InvalidException e) {
            // 原版通过异常决定是否再次按非安全模式读取，拒绝时保留该分支及其安全标志。
            if (requireSecure) {
                @Nullable Property property = Iterables.getFirst(profile.getProperties().get("textures"), null);
                if (property != null) {
                    Map<Type, MinecraftProfileTexture> textures = trustedTextures(property);
                    if (!textures.isEmpty()) {
                        return textures;
                    }
                }
            }
            throw e;
        } catch (IllegalArgumentException | NullPointerException e) {
            // Authlib 5 的原版回退会直接解码 Base64 并读取每个条目的 URL。
            LOGGER.debug("Rejected malformed textures for {}", profile.getId(), e);
            return Map.of();
        }
    }

    private Map<Type, MinecraftProfileTexture> trustedTextures(Property property) {
        @Nullable String signature = property.signature();
        if (!"textures".equals(property.name()) || signature == null || signature.isBlank()) {
            return Map.of();
        }
        try {
            String json = new String(Base64.getDecoder().decode(property.value()), StandardCharsets.UTF_8);
            @Nullable MinecraftTexturesPayload payload = GSON.fromJson(json, MinecraftTexturesPayload.class);
            if (payload == null || payload.textures() == null || payload.textures().isEmpty()) {
                return Map.of();
            }
            List<String> urls = new ArrayList<>();
            for (Map.Entry<Type, MinecraftProfileTexture> entry : payload.textures().entrySet()) {
                @Nullable MinecraftProfileTexture texture = entry.getValue();
                if (entry.getKey() == null || texture == null || texture.getUrl() == null) {
                    return Map.of();
                }
                urls.add(texture.getUrl());
            }
            return TextureAuthority.isTrusted(sources.get(), property.value(), signature, urls) ? payload.textures() : Map.of();
        } catch (JsonParseException | IllegalArgumentException e) {
            LOGGER.debug("Rejected malformed texture property", e);
            return Map.of();
        }
    }

    @Override
    public void joinServer(UUID profileId, String authenticationToken, String serverId) throws AuthenticationException {
        original.joinServer(profileId, authenticationToken, serverId);
    }

    @Override
    @Nullable
    public ProfileResult hasJoinedServer(String profileName, String serverId, @Nullable InetAddress address)
        throws AuthenticationUnavailableException {
        return original.hasJoinedServer(profileName, serverId, address);
    }

    @Override
    @Nullable
    public ProfileResult fetchProfile(UUID profileId, boolean requireSecure) {
        return original.fetchProfile(profileId, requireSecure);
    }

    @Override
    public String getSecurePropertyValue(Property property) {
        return original.getSecurePropertyValue(property);
    }
}
