package com.qiushui1012.mod.multiyggdrasil;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(MultiYggdrasil.MOD_ID)
public class MultiYggdrasilPlatform {
    /*
     * 布尔配置定义和加载状态检查移植自 AnvilLib module.config 的 ConfigManager 与 ConfigRecord。
     * https://github.com/Anvil-Dev/AnvilLib/tree/releases/26.3/module.config
     * Copyright (c) 2024 Gugle, MIT License，见 LICENSE_AnvilLib。
     */
    private static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.BooleanValue SHOW_LOGIN_SOURCE;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        SHOW_LOGIN_SOURCE = builder.comment("在 Tab 列表和聊天中显示登录来源").define("show_login_source", false);
        SPEC = builder.build();
    }

    public MultiYggdrasilPlatform(FMLJavaModLoadingContext context) {
        context.registerConfig(ModConfig.Type.SERVER, SPEC);
    }

    public static boolean showLoginSource() {
        return SPEC.isLoaded() && Boolean.TRUE.equals(SHOW_LOGIN_SOURCE.get());
    }
}
