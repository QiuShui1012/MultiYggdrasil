package com.qiushui1012.mod.multiyggdrasil.auth;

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
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/** 将配置的认证源接入 Authlib 10 的会话与档案服务，保留原版玩家证书验证。 */
public final class MultiYggdrasilAuthService extends HttpDiscoveryService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final List<BaseYggdrasilSource> sources;
    private final ServicesKeySet servicesKeySet;
    private final List<ServicesKeyInfo> textureKeys;

    public MultiYggdrasilAuthService(MinecraftServicesDiscoveryService discovery, List<BaseYggdrasilSource> sources) {
        super(discovery.getProxy());
        this.sources = sources.stream().filter(MultiYggdrasilAuthService::isUsable).sorted().toList();
        ServicesKeySet vanilla = discovery.getServicesKeySet();
        List<ServicesKeyInfo> propertyKeys = List.of(mojangKey());
        servicesKeySet = type -> type == ServicesKeyType.PROFILE_PROPERTY ? propertyKeys : vanilla.keys(type);
        textureKeys = loadTextureKeys(this.sources);
    }

    private static boolean isUsable(BaseYggdrasilSource source) {
        for (String root : List.of(source.getSessionRoot(), source.getProfilesRoot())) {
            try {
                URI uri = URI.create(root);
                if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || uri.getPort() > 65535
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

    private static List<ServicesKeyInfo> loadTextureKeys(List<BaseYggdrasilSource> sources) {
        List<ServicesKeyInfo> keys = new ArrayList<>();
        for (BaseYggdrasilSource source : sources) {
            if (source instanceof BlessingSkinYggdrasilSource blessing) {
                try {
                    ParseUtil.getPublicKey(blessing.getApiRoot()).ifPresentOrElse(
                        key -> keys.add(MinecraftServicesKeyInfo.parse(key.getEncoded())),
                        () -> LOGGER.warn("Missing texture key for {}", source.getName())
                    );
                } catch (IllegalStateException | IllegalArgumentException | UncheckedIOException e) {
                    LOGGER.warn("Cannot load texture key for {}", source.getName(), e);
                }
            }
        }
        return List.copyOf(keys);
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
        return new MultiYggdrasilMcSessionService(getProxy(), servicesKeySet, textureKeys, sources);
    }
}
