package com.qiushui1012.mod.multiyggdrasil.config;

import com.mojang.authlib.yggdrasil.YggdrasilEnvironment;
import com.qiushui1012.lib.qualia.ini.Ini;
import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasil;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.BlessingSkinYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.OfficialYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.YggdrasilSourceType;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

    public static Path newConfigPath() {
        return configDir().resolve(FILE_NAME);
    }

    public static Path legacyConfigPath() {
        return configDir().resolve(LEGACY_FILE_NAME);
    }

    /**
     * Locates the configuration file to read. The current file name wins; the
     * legacy name is only consulted when the current file is absent.
     *
     * @return the file that exists, or the current file path when neither exists
     */
    public static Path resolveConfigPath() {
        Path current = newConfigPath();
        if (Files.exists(current)) {
            return current;
        }
        Path legacy = legacyConfigPath();
        if (Files.exists(legacy)) {
            MultiYggdrasil.LOGGER.info("Reading legacy config {}. It will be replaced by {} on next save.", legacy, current);
            return legacy;
        }
        return current;
    }

    public static void save(Path configPath, YggdrasilConfig config) {
        tryMkConfigDirs();
        try (BufferedWriter writer = Files.newBufferedWriter(configPath, StandardCharsets.UTF_8)) {
            for (BaseYggdrasilSource source : config.getSources()) {
                String name = source.getName();
                writer.write('[' + name + ']');
                writer.newLine();

                List<String> lines = source.serialize();
                for (String line : lines) {
                    writer.write(line);
                    writer.newLine();
                }
            }
            MultiYggdrasil.LOGGER.info("Successfully saved config to {}", configPath);
        } catch (IOException e) {
            MultiYggdrasil.LOGGER.warn("Cannot save config to {}.", configPath, e);
        }
    }

    private static void tryMkConfigDirs() {
        Path dir = configDir();
        if (!Files.exists(dir) && !dir.toFile().mkdirs()) {
            MultiYggdrasil.LOGGER.warn("Cannot mk config dirs. Path: {}", dir);
        }
    }

    public static YggdrasilConfig parse(Path configPath) {
        Map<String, Map<String, String>> configRaw;
        try {
            configRaw = Ini.parse(configPath);
        } catch (IOException | IllegalArgumentException e) {
            MultiYggdrasil.LOGGER.warn("Cannot load config {}. Use default config.", configPath, e);
            //#if AUTHLIB >= 31100
            //$$ fetchDefaultPublicKeys();
            //#endif
            return YggdrasilConfig.DEFAULT;
        }

        List<BaseYggdrasilSource> sources = new ArrayList<>();
        for (String name : configRaw.keySet()) {
            Map<String, String> config = configRaw.get(name);
            if (name.contains(".")) MultiYggdrasil.LOGGER.warn("Yggdrasil source key should not contains '.', got {}", name);

            String typeRaw = config.get("type");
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

            String ordinalRaw = config.get("ordinal");
            if (ordinalRaw == null) {
                MultiYggdrasil.LOGGER.warn("The ordinal of Yggdrasil source {} is not set. Skipped.", name);
                continue;
            }
            int ordinal;
            try {
                ordinal = Integer.parseInt(ordinalRaw);
            } catch (NumberFormatException e) {
                MultiYggdrasil.LOGGER.warn("The ordinal of Yggdrasil source {} is not a valid number. Skipped.", name, e);
                continue;
            }

            switch (type) {
                case OFFICIAL:
                    String authHost = trimTrailingSlash(config.get("authHost"), YggdrasilEnvironment.PROD.getAuthHost());
                    String accountsHost = trimTrailingSlash(config.get("accountsHost"), YggdrasilEnvironment.PROD.getAccountsHost());
                    String sessionHost = trimTrailingSlash(config.get("sessionHost"), YggdrasilEnvironment.PROD.getSessionHost());
                    String servicesHost = trimTrailingSlash(config.get("servicesHost"), YggdrasilEnvironment.PROD.getServicesHost());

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
                    String apiRoot = config.get("apiRoot");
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
