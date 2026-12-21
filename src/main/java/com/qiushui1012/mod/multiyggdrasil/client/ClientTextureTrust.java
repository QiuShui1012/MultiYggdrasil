package com.qiushui1012.mod.multiyggdrasil.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.SignatureState;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.minecraft.InsecurePublicKeyException;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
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
    private final Supplier<List<TextureAuthority>> authorities;

    public ClientTextureTrust(MinecraftSessionService original) {
        this(original, TextureAuthority::configured);
    }

    ClientTextureTrust(MinecraftSessionService original, Supplier<List<TextureAuthority>> authorities) {
        this.original = original;
        this.authorities = authorities;
    }

    @Override
    public MinecraftProfileTextures unpackTextures(Property packedTextures) {
        final MinecraftProfileTextures vanilla;
        try {
            vanilla = original.unpackTextures(packedTextures);
        } catch (NullPointerException | IllegalArgumentException e) {
            LOGGER.debug("Original texture service rejected malformed texture data", e);
            return MinecraftProfileTextures.EMPTY;
        }
        if (vanilla != MinecraftProfileTextures.EMPTY && vanilla.signatureState() == SignatureState.SIGNED) {
            return vanilla;
        }
        MinecraftProfileTextures trusted = trustedTextures(packedTextures);
        return trusted == MinecraftProfileTextures.EMPTY ? vanilla : trusted;
    }

    private MinecraftProfileTextures trustedTextures(Property property) {
        @Nullable String signature = property.signature();
        if (!"textures".equals(property.name()) || signature == null || signature.isBlank()) {
            return MinecraftProfileTextures.EMPTY;
        }
        try {
            String json = new String(Base64.getDecoder().decode(property.value()), StandardCharsets.UTF_8);
            @Nullable MinecraftTexturesPayload payload = GSON.fromJson(json, MinecraftTexturesPayload.class);
            if (payload == null || payload.textures() == null || payload.textures().isEmpty()) {
                return MinecraftProfileTextures.EMPTY;
            }
            List<String> urls = new ArrayList<>();
            for (Map.Entry<MinecraftProfileTexture.Type, MinecraftProfileTexture> entry : payload.textures().entrySet()) {
                @Nullable MinecraftProfileTexture texture = entry.getValue();
                if (entry.getKey() == null || texture == null || texture.getUrl() == null) {
                    return MinecraftProfileTextures.EMPTY;
                }
                urls.add(texture.getUrl());
            }
            if (!TextureAuthority.isTrusted(authorities.get(), property.value(), signature, urls)) {
                return MinecraftProfileTextures.EMPTY;
            }
            Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> textures = payload.textures();
            return new MinecraftProfileTextures(
                textures.get(MinecraftProfileTexture.Type.SKIN),
                textures.get(MinecraftProfileTexture.Type.CAPE),
                textures.get(MinecraftProfileTexture.Type.ELYTRA),
                SignatureState.SIGNED
            );
        } catch (JsonParseException | IllegalArgumentException e) {
            LOGGER.debug("Rejected malformed texture property", e);
            return MinecraftProfileTextures.EMPTY;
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
    public Property getPackedTextures(GameProfile profile) {
        return original.getPackedTextures(profile);
    }

    @Override
    @Nullable
    public ProfileResult fetchProfile(UUID profileId, boolean requireSecure) {
        return original.fetchProfile(profileId, requireSecure);
    }

    @Override
    public String getSecurePropertyValue(Property property) throws InsecurePublicKeyException {
        return original.getSecurePropertyValue(property);
    }
}
