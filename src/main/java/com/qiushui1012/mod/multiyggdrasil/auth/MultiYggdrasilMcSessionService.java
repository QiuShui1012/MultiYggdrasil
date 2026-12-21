package com.qiushui1012.mod.multiyggdrasil.auth;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.Iterables;
import com.google.common.collect.Lists;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.HttpAuthenticationService;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.minecraft.HttpMinecraftSessionService;
import com.mojang.authlib.minecraft.InsecureTextureException;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import com.mojang.authlib.yggdrasil.YggdrasilMinecraftSessionService;
import com.mojang.authlib.yggdrasil.request.JoinMinecraftServerRequest;
import com.mojang.authlib.yggdrasil.response.HasJoinedMinecraftServerResponse;
import com.mojang.authlib.yggdrasil.response.MinecraftProfilePropertiesResponse;
import com.mojang.authlib.yggdrasil.response.MinecraftTexturesPayload;
import com.mojang.util.UUIDTypeAdapter;
import org.apache.commons.io.IOUtils;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.LogManager;
import org.apache.commons.lang3.StringUtils;
import com.qiushui1012.mod.multiyggdrasil.util.ParseUtil;
import com.qiushui1012.mod.multiyggdrasil.util.PublicKeys;
import com.qiushui1012.mod.multiyggdrasil.util.RequestUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.net.InetAddress;
import java.net.URL;
import java.security.PublicKey;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

//#if AUTHLIB < 10600
//$$ import com.qiushui1012.mod.multiyggdrasil.util.vap.Environment;
//#else
import com.mojang.authlib.Environment;
//#endif

public class MultiYggdrasilMcSessionService extends HttpMinecraftSessionService {
    private static final Logger LOGGER = LogManager.getLogger();

    private final List<String> baseUrls = new ArrayList<>();
    private final List<URL> joinUrls = new ArrayList<>();
    private final List<String> sourceNames = new ArrayList<>();

    private final Gson gson = new GsonBuilder().registerTypeAdapter(UUID.class, new UUIDTypeAdapter()).create();
    private final LoadingCache<GameProfile, GameProfile> insecureProfiles = CacheBuilder
        .newBuilder()
        .expireAfterWrite(6, TimeUnit.HOURS)
        .build(new CacheLoader<GameProfile, GameProfile>() {
            @Override
            public @Nonnull GameProfile load(final @Nonnull GameProfile key) {
                return fillGameProfile(key, false);
            }
        });

    public MultiYggdrasilMcSessionService(final YggdrasilAuthenticationService service, final List<Environment> envs) {
        super(service);

        for (Environment env : envs) {
            String baseUrl = env.getSessionHost() + "/session/minecraft/";
            baseUrls.add(baseUrl);

            joinUrls.add(HttpAuthenticationService.constantURL(baseUrl + "join"));
            sourceNames.add(env.getName());
        }

        try {
            PublicKeys.ALL.add(ParseUtil.parseX509PublicKey(IOUtils.toByteArray(
                Objects.requireNonNull(YggdrasilMinecraftSessionService.class.getResourceAsStream("/yggdrasil_session_pubkey.der"))
            )));
        } catch (Exception e) {
            throw new Error("Missing/invalid yggdrasil public key!");
        }
    }

    @Override
    public void joinServer(
        final GameProfile profile,
        final String authenticationToken,
        final String serverId
    ) throws AuthenticationException {
        final JoinMinecraftServerRequest request = new JoinMinecraftServerRequest();
        request.accessToken = authenticationToken;
        request.selectedProfile = profile.getId();
        request.serverId = serverId;

        RequestUtil.submit(getAuthenticationService().getProxy(), joinUrls, request);
    }

    @Override
    @Nullable
    public GameProfile hasJoinedServer(
        final GameProfile user,
        final String serverId,
        @Nullable final InetAddress address
    ) throws AuthenticationUnavailableException {
        final Map<String, Object> arguments = new HashMap<>();

        arguments.put("username", user.getName());
        arguments.put("serverId", serverId);

        if (address != null) {
            arguments.put("ip", address.getHostAddress());
        }

        String query = HttpAuthenticationService.buildQuery(arguments);
        @Nullable AuthenticationUnavailableException unavailable = null;
        for (int i = 0; i < baseUrls.size(); i++) {
            URL check = HttpAuthenticationService.constantURL(baseUrls.get(i) + "hasJoined");
            try {
                HasJoinedMinecraftServerResponse response = RequestUtil.makeRequest(
                    getAuthenticationService().getProxy(), HttpAuthenticationService.concatenateURL(check, query),
                    null, HasJoinedMinecraftServerResponse.class
                );
                if (response == null || response.getId() == null) {
                    continue;
                }
                GameProfile result = new GameProfile(response.getId(), user.getName());
                AuthenticatedSource.copyProperties(result, response.getProperties());
                AuthenticatedSource.record(result, sourceNames.get(i));
                return result;
            } catch (AuthenticationUnavailableException e) {
                unavailable = e;
            } catch (AuthenticationException e) {
                LOGGER.debug("Session check rejected by {}", sourceNames.get(i), e);
            }
        }
        if (unavailable != null) {
            throw unavailable;
        }
        return null;
    }

    @Override
    public Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> getTextures(
        final GameProfile profile,
        final boolean requireSecure
    ) {
        final Property textureProperty = Iterables.getFirst(profile.getProperties().get("textures"), null);

        if (textureProperty == null) {
            return new HashMap<>();
        }

        if (requireSecure) {
            if (!textureProperty.hasSignature()) {
                LOGGER.error("Signature is missing from textures payload");
                throw new InsecureTextureException("Signature is missing from textures payload");
            }

            if (!isSignatureValid(textureProperty)) {
                LOGGER.error("Textures payload has been tampered with (signature invalid)");
                throw new InsecureTextureException("Textures payload has been tampered with (signature invalid)");
            }
        }

        final MinecraftTexturesPayload result;
        try {
            final String json = new String(Base64.getDecoder().decode(textureProperty.getValue()), StandardCharsets.UTF_8);
            result = gson.fromJson(json, MinecraftTexturesPayload.class);
        } catch (final JsonParseException e) {
            LOGGER.error("Could not decode textures payload", e);
            return new HashMap<>();
        }

        if (result == null || result.getTextures() == null) {
            return new HashMap<>();
        }

        return result.getTextures();
    }

    private static boolean isSignatureValid(final Property property) {
        for (final PublicKey key : PublicKeys.ALL) {
            if (property.isSignatureValid(key)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public GameProfile fillProfileProperties(final GameProfile profile, final boolean requireSecure) {
        if (profile.getId() == null) {
            return profile;
        }

        if (!requireSecure) {
            return insecureProfiles.getUnchecked(profile);
        }

        return fillGameProfile(profile, true);
    }

    protected GameProfile fillGameProfile(final GameProfile profile, final boolean requireSecure) {
        try {
            String path = "profile/" + UUIDTypeAdapter.fromUUID(profile.getId()) + "?unsigned=" + !requireSecure;
            final MinecraftProfilePropertiesResponse response = RequestUtil.makeRequest(
                getAuthenticationService().getProxy(),
                Lists.transform(baseUrls, base -> HttpAuthenticationService.constantURL(base + path)),
                null,
                MinecraftProfilePropertiesResponse.class,
                value -> value != null && profile.getId().equals(value.getId()) && StringUtils.isNotBlank(value.getName())
            );
            if (response == null) {
                LOGGER.debug("Couldn't fetch profile properties for {} as the profile does not exist", profile);
                return profile;
            }
            final GameProfile result = new GameProfile(response.getId(), response.getName());
            AuthenticatedSource.copyProperties(result, response.getProperties());
            AuthenticatedSource.copyProperties(profile, response.getProperties());
            LOGGER.debug("Successfully fetched profile properties for {}", profile);
            return result;
        } catch (final AuthenticationException e) {
            LOGGER.warn("Couldn't look up profile properties for {}", profile, e);
            return profile;
        }
    }

    @Override
    public YggdrasilAuthenticationService getAuthenticationService() {
        return (YggdrasilAuthenticationService) super.getAuthenticationService();
    }
}

