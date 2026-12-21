package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasilPlatform;
import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ChatSourceDisplayMixin {
    @Shadow
    public ServerPlayer player;

    @ModifyArg(
        method = "handleChat",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/network/chat/TranslatableComponent;<init>(Ljava/lang/String;[Ljava/lang/Object;)V"),
        index = 1
    )
    private Object[] multiyggdrasil$chatName(String key, Object[] args) {
        if ("chat.type.text".equals(key) && args.length > 0 && args[0] instanceof Component) {
            args[0] = LoginSourceDisplay.chatName(player.getGameProfile(), (Component) args[0], MultiYggdrasilPlatform.showLoginSource());
        }
        return args;
    }
}
