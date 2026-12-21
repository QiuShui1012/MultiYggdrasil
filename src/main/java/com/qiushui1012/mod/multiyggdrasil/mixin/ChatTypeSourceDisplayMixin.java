package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasilPlatform;
import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ChatType;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import org.jspecify.annotations.Nullable;

@Mixin(ChatType.class)
abstract class ChatTypeSourceDisplayMixin {
    @Inject(
        method = "bind(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/network/chat/ChatType$Bound;",
        at = @At("RETURN"), cancellable = true
    )
    private static void multiyggdrasil$playerName(ResourceKey<ChatType> type, Entity entity, CallbackInfoReturnable<ChatType.Bound> callback) {
        multiyggdrasil$decorate(entity, callback);
    }

    @Inject(
        method = "bind(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/commands/CommandSourceStack;)Lnet/minecraft/network/chat/ChatType$Bound;",
        at = @At("RETURN"), cancellable = true
    )
    private static void multiyggdrasil$commandName(
        ResourceKey<ChatType> type, CommandSourceStack source, CallbackInfoReturnable<ChatType.Bound> callback
    ) {
        multiyggdrasil$decorate(source.getEntity(), callback);
    }

    @Unique
    private static void multiyggdrasil$decorate(@Nullable Entity entity, CallbackInfoReturnable<ChatType.Bound> callback) {
        if (entity instanceof ServerPlayer player) {
            ChatType.Bound bound = callback.getReturnValue();
            var name = LoginSourceDisplay.chatName(player.getGameProfile(), bound.name(), MultiYggdrasilPlatform.showLoginSource());
            if (name != bound.name()) {
                callback.setReturnValue(new ChatType.Bound(bound.chatType(), name, bound.targetName()));
            }
        }
    }
}
