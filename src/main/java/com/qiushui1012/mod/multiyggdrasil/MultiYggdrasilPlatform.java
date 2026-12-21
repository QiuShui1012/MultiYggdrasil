package com.qiushui1012.mod.multiyggdrasil;

import com.qiushui1012.mod.multiyggdrasil.config.ConfigAgent;
import com.qiushui1012.mod.multiyggdrasil.config.FabricServerConfig;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

public class MultiYggdrasilPlatform implements ModInitializer {
    private static boolean showLoginSource;

    @Override
    public void onInitialize() {
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER) {
            showLoginSource = FabricServerConfig.load(ConfigAgent.configDir());
        }
    }

    public static boolean showLoginSource() {
        return showLoginSource;
    }
}
