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
import java.util.ArrayList;
import java.util.List;

/** 将配置的认证源接入 Authlib 10 的会话与档案服务，保留原版玩家证书验证。 */
public final class MultiYggdrasilAuthService extends HttpDiscoveryService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final List<BaseYggdrasilSource> sources;
    private final ServicesKeySet servicesKeySet;

    public MultiYggdrasilAuthService(MinecraftServicesDiscoveryService discovery, List<BaseYggdrasilSource> sources) {
        super(discovery.getProxy());
        this.sources = sources.stream().sorted().toList();
        ServicesKeySet vanilla = discovery.getServicesKeySet();
        List<ServicesKeyInfo> propertyKeys = loadPropertyKeys(this.sources);
        // 皮肤站签发的纹理属性和玩家聊天证书使用不同的信任范围。
        servicesKeySet = type -> type == ServicesKeyType.PROFILE_PROPERTY ? propertyKeys : vanilla.keys(type);
    }

    private static List<ServicesKeyInfo> loadPropertyKeys(List<BaseYggdrasilSource> sources) {
        List<ServicesKeyInfo> keys = new ArrayList<>();
        try (InputStream in = MultiYggdrasilAuthService.class.getResourceAsStream("/yggdrasil_session_pubkey.der")) {
            if (in == null) {
                throw new IllegalStateException("Missing bundled Mojang session key");
            }
            keys.add(MinecraftServicesKeyInfo.parse(in.readAllBytes()));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read bundled Mojang session key", e);
        }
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
        return new MultiYggdrasilMcSessionService(getProxy(), servicesKeySet, sources);
    }
}
