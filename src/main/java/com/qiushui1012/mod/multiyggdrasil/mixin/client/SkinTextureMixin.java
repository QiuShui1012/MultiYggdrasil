package com.qiushui1012.mod.multiyggdrasil.mixin.client;

import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.mojang.authlib.properties.Property;
import com.qiushui1012.mod.multiyggdrasil.client.ClientTextureTrust;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.client.resources.SkinManager$1")
abstract class SkinTextureMixin {
    // 纹理解包位于缓存加载器的后台任务中。按 Authlib 调用定位，避免依赖不同映射下的合成方法名。
    @Redirect(
        method = "*",
        at = @At(
            value = "INVOKE",
            target = "Lcom/mojang/authlib/minecraft/MinecraftSessionService;unpackTextures(Lcom/mojang/authlib/properties/Property;)Lcom/mojang/authlib/minecraft/MinecraftProfileTextures;",
            remap = false
        ),
        remap = false,
        allow = 1
    )
    private static MinecraftProfileTextures multiyggdrasil$unpackTrustedTextures(MinecraftSessionService service, Property property) {
        return ClientTextureTrust.unpack(service, property);
    }
}
