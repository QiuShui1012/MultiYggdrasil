package com.qiushui1012.mod.multiyggdrasil;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;

/**
 * 布尔配置注册移植自 AnvilLib module.config 的 ConfigManager，使用 Forge 的 SERVER 加载和同步机制。
 * https://github.com/Anvil-Dev/AnvilLib/tree/releases/26.3/module.config
 * Copyright (c) 2024 Gugle, MIT License，见 LICENSE_AnvilLib。
 */
@Mod(MultiYggdrasil.MOD_ID)
public class MultiYggdrasilPlatform {
    private static final ForgeConfigSpec SERVER;
    private static final ForgeConfigSpec.BooleanValue SHOW_LOGIN_SOURCE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        SHOW_LOGIN_SOURCE = builder.define("show_login_source", false);
        SERVER = builder.build();
    }

    public MultiYggdrasilPlatform() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SERVER, "multiyggdrasil-server.toml");
    }

    public static boolean showLoginSource() {
        return SERVER.isLoaded() && SHOW_LOGIN_SOURCE.get();
    }
}
