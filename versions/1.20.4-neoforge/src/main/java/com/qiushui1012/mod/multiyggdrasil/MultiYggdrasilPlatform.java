/*
 * 移植自 AnvilLib module.config 的布尔配置注册逻辑，使用 NeoForge 原生 SERVER 生命周期。
 * https://github.com/Anvil-Dev/AnvilLib/tree/releases/26.3/module.config
 * Copyright (c) 2024 Gugle, MIT License，见 LICENSE_AnvilLib。
 */
package com.qiushui1012.mod.multiyggdrasil;

//#if MC >= 12005
//$$ import net.neoforged.fml.ModContainer;
//#else
import net.neoforged.fml.ModLoadingContext;
//#endif
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

@Mod(MultiYggdrasil.MOD_ID)
public class MultiYggdrasilPlatform {
    private static final ModConfigSpec.BooleanValue SHOW_LOGIN_SOURCE;
    private static final ModConfigSpec SPEC;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SHOW_LOGIN_SOURCE = builder.define("show_login_source", false);
        SPEC = builder.build();
    }

    //#if MC >= 12005
    //$$ public MultiYggdrasilPlatform(ModContainer container) {
    //$$     container.registerConfig(ModConfig.Type.SERVER, SPEC);
    //#else
    public MultiYggdrasilPlatform() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SPEC);
    //#endif
    }

    public static boolean showLoginSource() {
        return SPEC.isLoaded() && SHOW_LOGIN_SOURCE.get();
    }
}
