package com.qiushui1012.mod.multiyggdrasil;

import dev.anvilcraft.lib.v2.config.Config;
import dev.anvilcraft.lib.v2.config.ConfigManager;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(MultiYggdrasil.MOD_ID)
public class MultiYggdrasilPlatform {
    private static final ServerConfig CONFIG = ConfigManager.register(MultiYggdrasil.MOD_ID, ServerConfig::new);

    @Config(name = MultiYggdrasil.MOD_ID, type = ModConfig.Type.SERVER)
    public static final class ServerConfig {
        public volatile boolean showLoginSource = false;
    }

    public static boolean showLoginSource() {
        return CONFIG.showLoginSource;
    }
}
