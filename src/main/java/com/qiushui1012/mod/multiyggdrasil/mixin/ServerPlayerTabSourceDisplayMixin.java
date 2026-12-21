package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasilPlatform;
import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerTabSourceDisplayMixin {
    @Inject(method = "getTabListDisplayName", at = @At("RETURN"), cancellable = true)
    private void multiyggdrasil$displayLoginSource(CallbackInfoReturnable<Component> callback) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        @Nullable Component name = LoginSourceDisplay.tabName(
            player.getGameProfile(), callback.getReturnValue(), MultiYggdrasilPlatform.showLoginSource(),
            () -> PlayerTeam.formatNameForTeam(player.getTeam(), Component.literal(player.getGameProfile().name()))
        );
        if (name != callback.getReturnValue()) {
            callback.setReturnValue(name);
        }
    }
}
