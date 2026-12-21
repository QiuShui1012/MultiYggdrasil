package com.qiushui1012.mod.multiyggdrasil.auth;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfileRepository;
import com.mojang.authlib.HttpDiscoveryService;
import com.mojang.authlib.minecraft.SessionService;
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import com.mojang.authlib.services.MinecraftServicesKeyInfo;
import com.mojang.authlib.services.ServicesKeyInfo;
import com.mojang.authlib.services.ServicesKeySet;
import com.mojang.authlib.services.ServicesKeyType;
import com.mojang.logging.LogUtils;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.BlessingSkinYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.util.ParseUtil;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.function.Function;

/** 将配置的认证源接入 Authlib 10 的会话与档案服务，保留原版玩家证书验证。 */
public final class MultiYggdrasilAuthService extends HttpDiscoveryService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_METADATA_REQUESTS = 4;
    private final MinecraftServicesDiscoveryService discovery;
    private final List<BaseYggdrasilSource> sources;
    private final ServicesKeySet servicesKeySet;
    private final List<CompletableFuture<@Nullable TextureAuthority>> textureAuthorities;

    public MultiYggdrasilAuthService(MinecraftServicesDiscoveryService discovery, List<BaseYggdrasilSource> sources) {
        super(discovery.getProxy());
        this.discovery = discovery;
        this.sources = sources.stream().filter(MultiYggdrasilAuthService::isUsable).sorted().toList();
        ServicesKeySet vanilla = discovery.getServicesKeySet();
        List<ServicesKeyInfo> propertyKeys = List.of(mojangKey());
        servicesKeySet = type -> type == ServicesKeyType.PROFILE_PROPERTY ? propertyKeys : vanilla.keys(type);
        textureAuthorities = loadTextureAuthorities(this.sources, ParseUtil::readMetadataWithRetries);
    }

    private static boolean isUsable(BaseYggdrasilSource source) {
        // 先检查皮肤站根地址，避免缺失的主机名被后续拼接的服务路径替代。
        List<String> roots = source instanceof BlessingSkinYggdrasilSource blessing
            ? List.of(blessing.getApiRoot(), source.getSessionRoot(), source.getProfilesRoot())
            : List.of(source.getSessionRoot(), source.getProfilesRoot());
        for (String root : roots) {
            try {
                URI uri = URI.create(root);
                if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || uri.getPort() == 0 || uri.getPort() > 65535
                    || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                    LOGGER.warn("Invalid service endpoint for {}", source.getName());
                    return false;
                }
            } catch (IllegalArgumentException e) {
                LOGGER.warn("Malformed service endpoint for {}", source.getName(), e);
                return false;
            }
        }
        return true;
    }

    private static ServicesKeyInfo mojangKey() {
        try (InputStream in = MultiYggdrasilAuthService.class.getResourceAsStream("/yggdrasil_session_pubkey.der")) {
            if (in == null) {
                throw new IllegalStateException("Missing bundled Mojang session key");
            }
            return MinecraftServicesKeyInfo.parse(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read bundled Mojang session key", e);
        }
    }

    static List<CompletableFuture<@Nullable TextureAuthority>> loadTextureAuthorities(
        List<BaseYggdrasilSource> sources, Function<URI, JsonObject> metadata
    ) {
        var workers = Executors.newFixedThreadPool(MAX_METADATA_REQUESTS,
            Thread.ofPlatform().daemon().name("Texture metadata ", 1).factory());
        try {
            return sources.stream()
                .filter(BlessingSkinYggdrasilSource.class::isInstance)
                .map(BlessingSkinYggdrasilSource.class::cast)
                .map(source -> URI.create(source.getApiRoot()))
                .filter(root -> "https".equalsIgnoreCase(root.getScheme()))
                .distinct()
                .map(root -> CompletableFuture.supplyAsync(() -> {
                    try {
                        return TextureAuthority.fromMetadata(metadata.apply(root));
                    } catch (RuntimeException e) {
                        LOGGER.warn("Cannot load texture authority {}", root.getHost(), e);
                        return null;
                    }
                }, workers))
                .toList();
        } finally {
            // close 会等待所有皮肤站的网络重试结束；shutdown 让已提交的任务自行完成后释放线程。
            workers.shutdown();
        }
    }

    public ServicesKeySet getServicesKeySet() {
        return servicesKeySet;
    }

    @Override
    public GameProfileRepository createProfileRepository() {
        return new MultiYggdrasilGameProfileRepo(getProxy(), sources);
    }

    @Override
    public SessionService createMinecraftSessionService() {
        return new MultiYggdrasilMcSessionService(discovery, servicesKeySet, textureAuthorities, sources);
    }
}
