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

    // 配置可能在其他线程重载，统一在服务器线程撤销或添加在线玩家的标识。
    @Inject(method = "tick", at = @At("RETURN"))
    private void multiyggdrasil$refreshTab(CallbackInfo callback) {
        boolean enabled = MultiYggdrasilPlatform.showLoginSource();
        if (enabled == multiyggdrasil$showLoginSource) {
            return;
        }
        multiyggdrasil$showLoginSource = enabled;
        PlayerList list = (PlayerList) (Object) this;
        if (!list.getPlayers().isEmpty()) {
            list.broadcastAll(new ClientboundPlayerInfoUpdatePacket(
                EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME), list.getPlayers()
            ));
        }
    }
}
