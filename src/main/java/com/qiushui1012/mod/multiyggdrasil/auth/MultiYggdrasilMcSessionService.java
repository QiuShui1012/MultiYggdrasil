package com.qiushui1012.mod.multiyggdrasil.auth;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.Iterables;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.HttpDiscoveryService;
import com.mojang.authlib.SignatureState;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.exceptions.MinecraftClientException;
import com.mojang.authlib.minecraft.InsecurePublicKeyException;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.minecraft.SessionService;
import com.mojang.authlib.minecraft.client.MinecraftClient;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.authlib.services.ProfileActionType;
import com.mojang.authlib.services.ProfileResult;
import com.mojang.authlib.services.ServicesKeySet;
import com.mojang.authlib.services.ServicesKeyType;
import com.mojang.authlib.services.request.JoinMinecraftServerRequest;
import com.mojang.authlib.services.response.HasJoinedMinecraftServerResponse;
import com.mojang.authlib.services.response.MinecraftProfilePropertiesResponse;
import com.mojang.authlib.services.response.MinecraftTexturesPayload;
import com.mojang.authlib.services.response.ProfileAction;
import com.mojang.logging.LogUtils;
import com.mojang.util.UUIDTypeAdapter;
import com.mojang.util.UndashedUuid;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.net.InetAddress;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/** 依照配置优先级查询会话与档案，每个来源独立处理服务故障。 */
public final class MultiYggdrasilMcSessionService implements SessionService {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final List<BaseYggdrasilSource> sources;
    private final MinecraftClient client;
    private final ServicesKeySet servicesKeySet;
    private final Gson gson = new GsonBuilder().registerTypeAdapter(UUID.class, new UUIDTypeAdapter()).create();
    private final LoadingCache<UUID, Optional<ProfileResult>> insecureProfiles = CacheBuilder
        .newBuilder()
        .expireAfterWrite(6, TimeUnit.HOURS)
        .build(new CacheLoader<>() {
            @Override
            public Optional<ProfileResult> load(final UUID key) {
                return Optional.ofNullable(fetchProfileUncached(key, false));
            }
        });

    MultiYggdrasilMcSessionService(Proxy proxy, ServicesKeySet servicesKeySet, List<BaseYggdrasilSource> sources) {
        client = MinecraftClient.unauthenticated(proxy);
        this.servicesKeySet = servicesKeySet;
        this.sources = List.copyOf(sources);
    }

    private static URL endpoint(BaseYggdrasilSource source, String path) {
        return HttpDiscoveryService.constantURL(source.getSessionRoot() + "/session/minecraft/" + path);
    }

    @Override
    public void joinServer(
        final UUID profileId,
        final String authenticationToken,
        final String serverId
    ) throws AuthenticationException {
        final JoinMinecraftServerRequest request = new JoinMinecraftServerRequest(authenticationToken, profileId, serverId);
        @Nullable AuthenticationException lastFailure = null;
        for (BaseYggdrasilSource source : sources) {
            try {
                client.post(endpoint(source, "join"), request, Void.class);
                return;
            } catch (MinecraftClientException e) {
                lastFailure = e.toAuthenticationException();
            }
        }
        if (lastFailure != null) {
            throw lastFailure;
        }
        throw new AuthenticationUnavailableException("No session servers configured");
    }

    @Nullable
    @Override
    public ProfileResult hasJoinedServer(
        final String profileName,
        final String serverId,
        @Nullable final InetAddress address
    ) throws AuthenticationUnavailableException {
        final Map<String, Object> arguments = new HashMap<>();

        arguments.put("username", profileName);
        arguments.put("serverId", serverId);

        if (address != null) {
            arguments.put("ip", address.getHostAddress());
        }

        final String query = HttpDiscoveryService.buildQuery(arguments);
        @Nullable AuthenticationUnavailableException unavailable = null;
        for (BaseYggdrasilSource source : sources) {
            try {
                URL url = HttpDiscoveryService.concatenateURL(endpoint(source, "hasJoined"), query);
                HasJoinedMinecraftServerResponse response = client.get(url, HasJoinedMinecraftServerResponse.class);
                if (response != null && response.id() != null) {
                    ProfileResult login = profileResult(response.id(), profileName, response.properties(), response.profileActions());
                    AuthenticatedSource.record(login.profile(), source.getName());
                    return login;
                }
            } catch (MinecraftClientException e) {
                if (e.toAuthenticationException() instanceof AuthenticationUnavailableException failure) {
                    unavailable = failure;
                }
                LOGGER.debug("Session check failed at {}", source.getName(), e);
            } catch (IllegalArgumentException e) {
                LOGGER.warn("Invalid session response from {}", source.getName(), e);
            }
        }
        if (unavailable != null) {
            throw unavailable;
        }
        return null;
    }

    @Nullable
    @Override
    public Property getPackedTextures(final GameProfile profile) {
        return Iterables.getFirst(profile.properties().get("textures"), null);
    }

    @Override
    public MinecraftProfileTextures unpackTextures(final Property packedTextures) {
        final String value = packedTextures.value();
        final SignatureState signatureState = getPropertySignatureState(packedTextures);

        final MinecraftTexturesPayload result;
        try {
            final String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
            result = gson.fromJson(json, MinecraftTexturesPayload.class);
        } catch (final JsonParseException | IllegalArgumentException e) {
            LOGGER.error("Could not decode textures payload", e);
            return MinecraftProfileTextures.EMPTY;
        }

        if (result == null || result.textures() == null || result.textures().isEmpty()) {
            return MinecraftProfileTextures.EMPTY;
        }

        final Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> textures = result.textures();
        for (final Map.Entry<MinecraftProfileTexture.Type, MinecraftProfileTexture> entry : textures.entrySet()) {
            final String url = entry.getValue().getUrl();
            if (!TextureUrlChecker.isAllowedTextureDomain(url)) {
                LOGGER.error("Textures payload contains blocked domain: {}", url);
                return MinecraftProfileTextures.EMPTY;
            }
        }

        return new MinecraftProfileTextures(
            textures.get(MinecraftProfileTexture.Type.SKIN),
            textures.get(MinecraftProfileTexture.Type.CAPE),
            textures.get(MinecraftProfileTexture.Type.ELYTRA),
            signatureState
        );
    }

    @Nullable
    @Override
    public ProfileResult fetchProfile(final UUID profileId, final boolean requireSecure) {
        if (!requireSecure) {
            return insecureProfiles.getUnchecked(profileId).orElse(null);
        }

        return fetchProfileUncached(profileId, true);
    }

    @Override
    public String getSecurePropertyValue(Property property) throws InsecurePublicKeyException {
        return switch (getPropertySignatureState(property)) {
            case UNSIGNED ->
                throw new InsecurePublicKeyException.MissingException("Missing signature from \"" + property.name() + "\"");
            case INVALID ->
                throw new InsecurePublicKeyException.InvalidException("Property \"" + property.name() + "\" has been tampered with (signature invalid)");
            case SIGNED -> property.value();
        };
    }

    private SignatureState getPropertySignatureState(final Property property) {
        if (!property.hasSignature()) {
            return SignatureState.UNSIGNED;
        }
        if (servicesKeySet.keys(ServicesKeyType.PROFILE_PROPERTY).stream().noneMatch(key -> key.validateProperty(property))) {
            return SignatureState.INVALID;
        }
        return SignatureState.SIGNED;
    }

    @Nullable
    private ProfileResult fetchProfileUncached(final UUID profileId, final boolean requireSecure) {
        String path = "profile/" + UndashedUuid.toString(profileId) + "?unsigned=" + !requireSecure;
        for (BaseYggdrasilSource source : sources) {
            try {
                URL url = endpoint(source, path);
                MinecraftProfilePropertiesResponse response = client.get(url, MinecraftProfilePropertiesResponse.class);
                if (response == null || !profileId.equals(response.id()) || response.name() == null || response.name().isBlank()) {
                    continue;
                }
                return profileResult(profileId, response.name(), response.properties(), response.profileActions());
            } catch (MinecraftClientException | IllegalArgumentException e) {
                LOGGER.warn("Couldn't look up profile {} at {}", profileId, source.getName(), e);
            }
        }
        return null;
    }

    private static ProfileResult profileResult(UUID id, String name, @Nullable PropertyMap properties, Set<ProfileAction> actions) {
        GameProfile profile = new GameProfile(id, name, AuthenticatedSource.sanitize(properties));
        Set<ProfileActionType> types = actions.stream().map(ProfileAction::type).collect(Collectors.toSet());
        return new ProfileResult(profile, types);
    }
}
