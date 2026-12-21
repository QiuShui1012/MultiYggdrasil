package com.qiushui1012.mod.multiyggdrasil;

import dev.anvilcraft.lib.v2.config.Comment;
import dev.anvilcraft.lib.v2.config.Config;
import dev.anvilcraft.lib.v2.config.ConfigManager;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(MultiYggdrasil.MOD_ID)
public class MultiYggdrasilPlatform {
    private static final ServerConfig CONFIG = new ServerConfig();

    public MultiYggdrasilPlatform() {
        ConfigManager.register(MultiYggdrasil.MOD_ID, () -> CONFIG);
    }

    public static boolean showLoginSource() {
        return CONFIG.showLoginSource;
    }

    @Config(name = MultiYggdrasil.MOD_ID, type = ModConfig.Type.SYNCED)
    private static final class ServerConfig {
        @Comment("在 Tab 列表和聊天中显示登录来源")
        private volatile boolean showLoginSource = false;
    }
}
