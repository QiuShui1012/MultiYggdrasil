package com.qiushui1012.mod.multiyggdrasil.mixin.client;

import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.qiushui1012.mod.multiyggdrasil.client.ClientTextureTrust;
import net.minecraft.client.resources.SkinManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkinManager.class)
abstract class SkinTextureMixin {
    @Shadow
    @Final
    @Mutable
    private MinecraftSessionService sessionService;

    // 仅替换皮肤加载器使用的服务，保留原版异步加载流程和游戏的登录服务。
    @Inject(method = "<init>", at = @At("RETURN"))
    private void multiyggdrasil$trustLocalSkins(CallbackInfo callback) {
        sessionService = new ClientTextureTrust(sessionService);
    }
}
