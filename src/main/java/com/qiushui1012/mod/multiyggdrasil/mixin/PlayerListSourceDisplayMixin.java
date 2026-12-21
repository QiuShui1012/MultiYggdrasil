package com.qiushui1012.mod.multiyggdrasil.mixin;

import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasilPlatform;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.EnumSet;

@Mixin(PlayerList.class)
abstract class PlayerListSourceDisplayMixin {
    @Unique
    private boolean multiyggdrasil$showLoginSource;

    // 配置重载可能在其他线程发生，统一在服务端线程更新在线玩家已缓存的 Tab 名称。
    @Inject(method = "tick", at = @At("TAIL"))
    private void multiyggdrasil$refreshVisibility(CallbackInfo callback) {
        boolean visible = MultiYggdrasilPlatform.showLoginSource();
        if (visible == multiyggdrasil$showLoginSource) {
            return;
        }
        multiyggdrasil$showLoginSource = visible;
        PlayerList list = (PlayerList) (Object) this;
        if (!list.getPlayers().isEmpty()) {
            list.broadcastAll(new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME), list.getPlayers()
            ));
        }
    }
}
