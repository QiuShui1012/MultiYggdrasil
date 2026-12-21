package com.qiushui1012.mod.multiyggdrasil.mixin.client;

import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.qiushui1012.mod.multiyggdrasil.client.ClientTextureTrust;
import net.minecraft.client.resources.SkinManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(SkinManager.class)
abstract class SkinTextureMixin {
    // 原版皮肤加载已在线程池执行，装饰会在相同后台线程中触发元数据加载。
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static MinecraftSessionService multiyggdrasil$textureTrust(MinecraftSessionService original) {
        return new ClientTextureTrust(original);
    }
}
