package com.qiushui1012.mod.multiyggdrasil.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.authlib.SignatureState;
import com.mojang.authlib.exceptions.MinecraftClientException;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.minecraft.SessionService;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.services.response.MinecraftTexturesPayload;
import com.mojang.logging.LogUtils;
import com.mojang.util.UUIDTypeAdapter;
import com.qiushui1012.mod.multiyggdrasil.auth.TextureAuthority;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** 只在客户端异步加载皮肤时补充本地信任源，保留原版已验证的纹理。 */
public final class ClientTextureTrust {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().registerTypeAdapter(UUID.class, new UUIDTypeAdapter()).create();

    private ClientTextureTrust() {
    }

    public static MinecraftProfileTextures unpackTextures(SessionService original, Property property) {
        MinecraftProfileTextures vanilla;
        try {
            vanilla = original.unpackTextures(property);
        } catch (JsonParseException | IllegalArgumentException | NullPointerException e) {
            // 原版解包器直接读取纹理条目的 URL，损坏的条目可能在额外验签前触发异常。
            LOGGER.debug("Vanilla decoder rejected malformed texture data", e);
            return MinecraftProfileTextures.EMPTY;
        } catch (MinecraftClientException e) {
            LOGGER.debug("Vanilla texture discovery unavailable", e);
            vanilla = MinecraftProfileTextures.EMPTY;
        }
        return resolve(vanilla, property, TextureAuthority::configuredForClient);
    }

    static MinecraftProfileTextures resolve(MinecraftProfileTextures vanilla, Property property, Supplier<List<TextureAuthority>> sources) {
        // Authlib 10 的 EMPTY 也标记为 SIGNED，外置域名被原版拒绝时会返回该空结果。
        if (vanilla.signatureState() == SignatureState.SIGNED && !vanilla.equals(MinecraftProfileTextures.EMPTY)) {
            return vanilla;
        }
        @Nullable String signature = property.signature();
        if (!"textures".equals(property.name()) || signature == null || signature.isEmpty()) {
            return vanilla;
        }
        try {
            String json = new String(Base64.getDecoder().decode(property.value()), StandardCharsets.UTF_8);
            @Nullable MinecraftTexturesPayload payload = GSON.fromJson(json, MinecraftTexturesPayload.class);
            if (payload == null || payload.textures() == null || payload.textures().isEmpty()) {
                return vanilla;
            }
            Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> textures = payload.textures();
            for (var entry : textures.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null || entry.getValue().getUrl() == null) {
                    return vanilla;
                }
            }
            List<String> urls = textures.values().stream().map(MinecraftProfileTexture::getUrl).toList();
            if (TextureAuthority.isTrusted(sources.get(), property.value(), signature, urls)) {
                return new MinecraftProfileTextures(textures.get(MinecraftProfileTexture.Type.SKIN),
                    textures.get(MinecraftProfileTexture.Type.CAPE), textures.get(MinecraftProfileTexture.Type.ELYTRA), SignatureState.SIGNED);
            }
        } catch (JsonParseException | IllegalArgumentException e) {
            LOGGER.debug("Rejected malformed texture data", e);
        }
        return vanilla;
    }
}
