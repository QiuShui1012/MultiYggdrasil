package com.qiushui1012.mod.multiyggdrasil.mixin.client;

import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.qiushui1012.mod.multiyggdrasil.client.ClientTextureTrust;
import net.minecraft.client.resources.SkinManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(SkinManager.class)
abstract class SkinTextureMixin {
    // 仅替换皮肤加载器持有的服务，解包和元数据请求仍在原版纹理加载线程执行。
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static MinecraftSessionService multiyggdrasil$textureTrust(MinecraftSessionService original) {
        return new ClientTextureTrust(original);
    }
}
