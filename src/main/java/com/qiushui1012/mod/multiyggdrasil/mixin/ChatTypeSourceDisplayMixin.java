package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChatType.class)
abstract class ChatTypeSourceDisplayMixin {
    // 只改绑定时的发送者名称，避免依赖不同版本 ChatType.Bound 的构造参数。
    @Redirect(
        method = "bind(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/network/chat/ChatType$Bound;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getDisplayName()Lnet/minecraft/network/chat/Component;")
    )
    private static Component multiyggdrasil$playerName(Entity entity) {
        Component name = entity.getDisplayName();
        return entity instanceof ServerPlayer player ? LoginSourceDisplay.chatName(player.getGameProfile(), name) : name;
    }

    @Redirect(
        method = "bind(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/commands/CommandSourceStack;)Lnet/minecraft/network/chat/ChatType$Bound;",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/commands/CommandSourceStack;getDisplayName()Lnet/minecraft/network/chat/Component;")
    )
    private static Component multiyggdrasil$commandName(CommandSourceStack source) {
        Component name = source.getDisplayName();
        return source.getEntity() instanceof ServerPlayer player ? LoginSourceDisplay.chatName(player.getGameProfile(), name) : name;
    }
}
