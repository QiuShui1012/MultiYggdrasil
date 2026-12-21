package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasilPlatform;
import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

//#if FORGE
//$$ import net.minecraft.server.MinecraftServer;
//$$ import org.spongepowered.asm.mixin.Unique;
//$$ import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#endif

@Mixin(ServerPlayer.class)
abstract class ServerPlayerTabSourceDisplayMixin {
    @Inject(method = "getTabListDisplayName", at = @At("RETURN"), cancellable = true)
    private void multiyggdrasil$tabName(CallbackInfoReturnable<Component> callback) {
        ServerPlayer player = (ServerPlayer) (Object) this;
        Component name = LoginSourceDisplay.tabName(
            player.getGameProfile(), player.getTeam(), callback.getReturnValue(), MultiYggdrasilPlatform.showLoginSource()
        );
        if (name != callback.getReturnValue()) {
            callback.setReturnValue(name);
        }
    }

    //#if FORGE
    //$$ @Unique
    //$$ private boolean multiyggdrasil$sourceVisible;
    //$$
    //$$ // Forge 配置可能在文件监听线程重新加载，必须在服务端线程更新在线玩家的 Tab。
    //$$ @Inject(method = "tick", at = @At("TAIL"))
    //$$ private void multiyggdrasil$onConfigChange(CallbackInfo callback) {
    //$$     boolean enabled = MultiYggdrasilPlatform.showLoginSource();
    //$$     if (enabled != multiyggdrasil$sourceVisible) {
    //$$         multiyggdrasil$sourceVisible = enabled;
    //$$         ServerPlayer player = (ServerPlayer) (Object) this;
    //$$         MinecraftServer server = player.getServer();
    //$$         if (server != null) {
    //$$             LoginSourceDisplay.refreshTab(server, player.getGameProfile().getName());
    //$$         }
    //$$     }
    //$$ }
    //#endif
}
