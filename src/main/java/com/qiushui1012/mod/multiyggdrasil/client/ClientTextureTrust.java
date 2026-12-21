package com.qiushui1012.mod.multiyggdrasil.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.authlib.SignatureState;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.yggdrasil.response.MinecraftTexturesPayload;
import com.mojang.logging.LogUtils;
import com.mojang.util.UUIDTypeAdapter;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/** 原版未验证的纹理必须同时通过同一客户端信任源的签名和域名检查。 */
public final class ClientTextureTrust {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().registerTypeAdapter(UUID.class, new UUIDTypeAdapter()).create();

    private ClientTextureTrust() {
    }

    public static MinecraftProfileTextures unpack(MinecraftSessionService service, Property property) {
        return unpack(property, service::unpackTextures, TextureAuthority::configured);
    }

    static MinecraftProfileTextures unpack(
        Property property, Function<Property, MinecraftProfileTextures> vanilla, Supplier<List<TextureAuthority>> authorities
    ) {
        MinecraftProfileTextures original;
        try {
            original = vanilla.apply(property);
        } catch (JsonParseException | IllegalArgumentException | NullPointerException e) {
            // 原版解包器会在解析空纹理条目或格式错误的签名时抛出异常。
            LOGGER.debug("Rejected malformed client texture property", e);
            return MinecraftProfileTextures.EMPTY;
        }
        String signature = property.signature();
        String value = property.value();
        if (!"textures".equals(property.name()) || signature == null || signature.isBlank() || value == null || value.isBlank()) {
            return original;
        }
        // Authlib 对非原版域名也返回签名状态为 SIGNED 的 EMPTY。
        if (original.signatureState() == SignatureState.SIGNED && !MinecraftProfileTextures.EMPTY.equals(original)) {
            return original;
        }
        MinecraftTexturesPayload payload;
        try {
            String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
            payload = GSON.fromJson(json, MinecraftTexturesPayload.class);
        } catch (JsonParseException | IllegalArgumentException e) {
            LOGGER.debug("Rejected malformed external texture payload", e);
            return original;
        }
        if (payload == null || payload.textures() == null || payload.textures().isEmpty()) {
            return original;
        }
        var textures = payload.textures();
        List<String> urls = new ArrayList<>();
        for (var entry : textures.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue().getUrl() == null) {
                return original;
            }
            urls.add(entry.getValue().getUrl());
        }
        if (!TextureAuthority.isTrusted(authorities.get(), value, signature, urls)) {
            return original;
        }
        return new MinecraftProfileTextures(
            textures.get(MinecraftProfileTexture.Type.SKIN), textures.get(MinecraftProfileTexture.Type.CAPE),
            textures.get(MinecraftProfileTexture.Type.ELYTRA), SignatureState.SIGNED
        );
    }
}
