/*
 * 移植自 AnvilLib module.config 的布尔配置注册逻辑，使用 Forge 原生 SERVER 生命周期。
 * https://github.com/Anvil-Dev/AnvilLib/tree/releases/26.3/module.config
 * Copyright (c) 2024 Gugle, MIT License，见 LICENSE_AnvilLib。
 */
package com.qiushui1012.mod.multiyggdrasil;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
//#if MC >= 12105
//$$ import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
//#else
import net.minecraftforge.fml.ModLoadingContext;
//#endif

@Mod(MultiYggdrasil.MOD_ID)
public class MultiYggdrasilPlatform {
    private static final ForgeConfigSpec.BooleanValue SHOW_LOGIN_SOURCE;
    private static final ForgeConfigSpec SPEC;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        SHOW_LOGIN_SOURCE = builder.define("show_login_source", false);
        SPEC = builder.build();
    }

    //#if MC >= 12105
    //$$ public MultiYggdrasilPlatform(FMLJavaModLoadingContext context) {
    //$$     context.registerConfig(ModConfig.Type.SERVER, SPEC);
    //#else
    public MultiYggdrasilPlatform() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SPEC);
    //#endif
    }

    public static boolean showLoginSource() {
        return SPEC.isLoaded() && SHOW_LOGIN_SOURCE.get();
    }
}
