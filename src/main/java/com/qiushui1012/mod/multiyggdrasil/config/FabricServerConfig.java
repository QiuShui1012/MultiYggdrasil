/*
 * 移植自 AnvilLib module.config 的 ConfigRecord、ConfigField 与布尔配置注册逻辑。
 * https://github.com/Anvil-Dev/AnvilLib/tree/releases/26.3/module.config
 * Copyright (c) 2024 Gugle, MIT License，见 LICENSE_AnvilLib。
 */
package com.qiushui1012.mod.multiyggdrasil.config;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fabric 没有 FML 配置总线，专用服务器在启动时读取 SERVER 配置，随原版玩家列表和聊天包同步显示结果。 */
public final class FabricServerConfig {
    private static final Logger LOGGER = LogManager.getLogger(FabricServerConfig.class);
    private static final String KEY = "show_login_source";
    private static final Pattern ENTRY = Pattern.compile(KEY + "\\s*=\\s*(true|false)\\s*(?:#.*)?");

    private FabricServerConfig() {
    }

    /** 只接受独立配置文件中的顶层布尔值，避免格式错误时意外公开认证源。 */
    public static boolean load(Path configDir) {
        Path file = configDir.resolve("multiyggdrasil-server.toml");
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(configDir);
                Files.write(file, Collections.singletonList(KEY + " = false"), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
                return false;
            }
            boolean enabled = false;
            boolean defined = false;
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String text = line.trim();
                if (text.isEmpty() || text.startsWith("#")) {
                    continue;
                }
                Matcher entry = ENTRY.matcher(text);
                if (defined || !entry.matches()) {
                    LOGGER.warn("Invalid or duplicate server setting in {}; login sources will be hidden", file);
                    return false;
                }
                enabled = Boolean.parseBoolean(entry.group(1));
                defined = true;
            }
            return enabled;
        } catch (IOException e) {
            LOGGER.warn("Cannot load server settings from {}; login sources will be hidden", file, e);
            return false;
        }
    }
}
