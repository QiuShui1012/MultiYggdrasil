package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasilPlatform;
import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

//#if MC >= 11900
//$$ import net.minecraft.commands.CommandSourceStack;
//$$ import net.minecraft.network.chat.ChatType;
//$$ import net.minecraft.resources.ResourceKey;
//$$ import net.minecraft.world.entity.Entity;
//$$ import org.spongepowered.asm.mixin.injection.Inject;
//$$ import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//$$
//$$ @Mixin(ChatType.class)
//$$ abstract class ChatSourceDisplayMixin {
//$$     @Inject(
//$$         method = "bind(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/network/chat/ChatType$Bound;",
//$$         at = @At("RETURN"), cancellable = true
//$$     )
//$$     private static void multiyggdrasil$chatName(ResourceKey<ChatType> key, Entity entity, CallbackInfoReturnable<ChatType.Bound> callback) {
//$$         if (entity instanceof ServerPlayer player) {
//$$             multiyggdrasil$decorate(player, callback);
//$$         }
//$$     }
//$$
//$$     @Inject(
//$$         method = "bind(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/commands/CommandSourceStack;)Lnet/minecraft/network/chat/ChatType$Bound;",
//$$         at = @At("RETURN"), cancellable = true
//$$     )
//$$     private static void multiyggdrasil$commandName(
//$$         ResourceKey<ChatType> key, CommandSourceStack source, CallbackInfoReturnable<ChatType.Bound> callback
//$$     ) {
//$$         if (source.getEntity() instanceof ServerPlayer player) {
//$$             multiyggdrasil$decorate(player, callback);
//$$         }
//$$     }
//$$
//$$     private static void multiyggdrasil$decorate(ServerPlayer player, CallbackInfoReturnable<ChatType.Bound> callback) {
//$$         ChatType.Bound bound = callback.getReturnValue();
//$$         Component name = LoginSourceDisplay.chatName(player.getGameProfile(), bound.name(), MultiYggdrasilPlatform.showLoginSource());
//$$         if (name != bound.name()) {
//$$             callback.setReturnValue(new ChatType.Bound(bound.chatType(), name, bound.targetName()));
//$$         }
//$$     }
//$$ }
//#else
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ChatSourceDisplayMixin {
    @Shadow
    public ServerPlayer player;

    @ModifyArg(
        //#if MC >= 11700
        //$$ method = "handleChat(Lnet/minecraft/server/network/TextFilter$FilteredText;)V",
        //#else
        method = "handleChat(Ljava/lang/String;)V",
        //#endif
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
//#endif
