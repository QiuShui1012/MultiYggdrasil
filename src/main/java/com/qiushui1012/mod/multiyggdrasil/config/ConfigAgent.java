package com.qiushui1012.mod.multiyggdrasil.config;

import com.mojang.authlib.yggdrasil.YggdrasilEnvironment;
import com.qiushui1012.lib.qualia.ini.Ini;
import com.qiushui1012.lib.qualia.ini.IniSection;
import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasil;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.BlessingSkinYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.OfficialYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.YggdrasilSourceType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

//#if AUTHLIB >= 31100
//$$ import com.qiushui1012.mod.multiyggdrasil.auth.MultiYggdrasilServicesKeyInfo;
//$$ import com.qiushui1012.mod.multiyggdrasil.util.ParseUtil;
//$$ import java.security.PublicKey;
//$$ import java.util.Optional;
//#endif

//#if FABRIC
import net.fabricmc.loader.api.FabricLoader;
//#elseif FORGE
//$$ import net.minecraftforge.fml.loading.FMLPaths;
//#elseif NEOFORGE
//$$ import net.neoforged.fml.loading.FMLPaths;
//#endif

public class ConfigAgent {
    public static final String FILE_NAME = "multiyggdrasil.ini";
    public static final String LEGACY_FILE_NAME = "multi-yggdrasil.toml";

    public static Path configDir() {
        //#if FABRIC
        return FabricLoader.getInstance().getConfigDir();
        //#elseif FORGE
        //$$ return FMLPaths.CONFIGDIR.get();
        //#elseif NEOFORGE
        //$$ return FMLPaths.CONFIGDIR.get();
        //#endif
    }

    static Path prepareConfig(Path dir) {
        Path current = dir.resolve(FILE_NAME);
        if (!Files.notExists(current, LinkOption.NOFOLLOW_LINKS)) {
            return current;
        }
        Path legacy = dir.resolve(LEGACY_FILE_NAME);
        boolean migrate = !Files.notExists(legacy, LinkOption.NOFOLLOW_LINKS);
        if (migrate && !Files.isRegularFile(legacy)) {
            return legacy;
        }
        try {
            Files.createDirectories(dir);
            // 避免写入中断留下不完整的新文件，导致下次启动忽略旧配置。
            Path temp = Files.createTempFile(dir, FILE_NAME, ".tmp");
            try {
                if (migrate) {
                    Files.copy(legacy, temp, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    List<String> lines = new ArrayList<>();
                    for (BaseYggdrasilSource source : YggdrasilConfig.DEFAULT.getSources()) {
                        lines.add('[' + source.getName() + ']');
                        lines.addAll(source.serialize());
                    }
                    Files.write(temp, lines, StandardCharsets.UTF_8);
                }
                Files.move(temp, current);
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            MultiYggdrasil.LOGGER.warn("Cannot initialize config {}.", current, e);
            if (migrate && Files.notExists(current)) {
                return legacy;
            }
        }
        return current;
    }

    public static YggdrasilConfig parse(Path configPath) {
        Ini ini;
        try {
            ini = Ini.parse(configPath);
        } catch (IOException | IllegalArgumentException e) {
            MultiYggdrasil.LOGGER.warn("Cannot load config {}. Use default config.", configPath, e);
            //#if AUTHLIB >= 31100
            //$$ fetchDefaultPublicKeys();
            //#endif
            return YggdrasilConfig.DEFAULT;
        }

        List<BaseYggdrasilSource> sources = new ArrayList<>();
        for (String name : ini.names()) {
            IniSection config = ini.section(name);
            if (name.contains(".")) MultiYggdrasil.LOGGER.warn("Yggdrasil source key should not contains '.', got {}", name);

            String typeRaw = config.getString("type", null);
            if (typeRaw == null) {
                MultiYggdrasil.LOGGER.warn("The type of Yggdrasil source {} is not set. Skipped.", name);
                continue;
            }
            YggdrasilSourceType type;
            try {
                type = YggdrasilSourceType.valueOf(typeRaw.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                MultiYggdrasil.LOGGER.warn("The value of Yggdrasil source {}'s type is not valid. Skipped.", name, e);
                continue;
            }

            if (!config.has("ordinal")) {
                MultiYggdrasil.LOGGER.warn("The ordinal of Yggdrasil source {} is not set. Skipped.", name);
                continue;
            }
            int ordinal;
            try {
                ordinal = config.getInt("ordinal", 0);
            } catch (IllegalArgumentException e) {
                MultiYggdrasil.LOGGER.warn("The ordinal of Yggdrasil source {} is not a valid number. Skipped.", name, e);
                continue;
            }

            switch (type) {
                case OFFICIAL:
                    String authHost = trimTrailingSlash(config.getString("authHost", null), YggdrasilEnvironment.PROD.getAuthHost());
                    String accountsHost = trimTrailingSlash(config.getString("accountsHost", null), YggdrasilEnvironment.PROD.getAccountsHost());
                    String sessionHost = trimTrailingSlash(config.getString("sessionHost", null), YggdrasilEnvironment.PROD.getSessionHost());
                    String servicesHost = trimTrailingSlash(config.getString("servicesHost", null), YggdrasilEnvironment.PROD.getServicesHost());

                    sources.add(new OfficialYggdrasilSource(
                        name,
                        authHost,
                        accountsHost,
                        sessionHost,
                        servicesHost,
                        ordinal
                    ));
                    break;
                case BLESSING_SKIN:
                    String apiRoot = config.getString("apiRoot", null);
                    if (apiRoot == null) {
                        MultiYggdrasil.LOGGER.warn("The apiRoot of BlessingSkin Yggdrasil source {} is not set. Skipped.", name);
                        continue;
                    }
                    if (!apiRoot.endsWith("/")) {
                        apiRoot = apiRoot.concat("/");
                    }
                    //#if AUTHLIB >= 31100
                    //$$ ConfigAgent.addPublicKey(name, apiRoot);
                    //#endif
                    sources.add(new BlessingSkinYggdrasilSource(name, apiRoot, ordinal));
            }
        }
        return new YggdrasilConfig(sources);
    }

    private static String trimTrailingSlash(String host, String fallback) {
        if (host == null) {
            host = fallback;
        }
        if (host.endsWith("/") && host.length() > 1) {
            return host.substring(0, host.length() - 1);
        }
        return host;
    }

    //#if AUTHLIB >= 31100
    //$$ private static void fetchDefaultPublicKeys() {
    //$$     for (BaseYggdrasilSource source : YggdrasilConfig.DEFAULT.getSources()) {
    //$$         if (source instanceof BlessingSkinYggdrasilSource blessing) {
    //$$             ConfigAgent.addPublicKey(blessing.getName(), blessing.getApiRoot());
    //$$         }
    //$$     }
    //$$ }
    //$$
    //$$ private static void addPublicKey(String name, String blessingApiRoot) {
    //$$     Optional<PublicKey> key = ParseUtil.getPublicKey(blessingApiRoot);
    //$$     if (key.isEmpty()) {
    //$$         MultiYggdrasil.LOGGER.warn("Cannot fetch key from source {}.", name);
    //$$         return;
    //$$     }
    //$$     MultiYggdrasilServicesKeyInfo.PUBLIC_KEYS.add(key.get());
    //$$     MultiYggdrasil.LOGGER.debug("Successfully fetched public key from source {}.", name);
    //$$ }
    //#endif
}
