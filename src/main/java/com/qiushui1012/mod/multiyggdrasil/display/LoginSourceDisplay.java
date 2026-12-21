package com.qiushui1012.mod.multiyggdrasil.display;

import com.mojang.authlib.GameProfile;
import com.qiushui1012.mod.multiyggdrasil.MultiYggdrasilPlatform;
import com.qiushui1012.mod.multiyggdrasil.auth.AuthenticatedSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;

import javax.annotation.Nullable;

/** 仅装饰发送者和玩家列表的显示组件，保留自定义样式及原始消息。 */
public final class LoginSourceDisplay {
    private LoginSourceDisplay() {
    }

    @Nullable
    private static String source(GameProfile profile) {
        return MultiYggdrasilPlatform.showLoginSource() ? AuthenticatedSource.name(profile) : null;
    }

    public static Component chatName(GameProfile profile, Component name) {
        return decorate(source(profile), name);
    }

    static Component decorate(@Nullable String source, Component name) {
        return source == null ? name : Component.literal("[" + source + "] ").append(name);
    }

    @Nullable
    public static Component tabName(ServerPlayer player, @Nullable Component customName) {
        GameProfile profile = player.getGameProfile();
        @Nullable String source = source(profile);
        if (source == null) {
            return customName;
        }
        // 原版客户端仅在没有自定义 Tab 名称时自动应用队伍样式。
        Component base = customName != null ? customName
            : PlayerTeam.formatNameForTeam(player.getTeam(), Component.literal(profile.getName()));
        return decorate(source, base);
    }

    public static void refreshTab(MinecraftServer server, String playerName) {
        if (!MultiYggdrasilPlatform.showLoginSource()) {
            return;
        }
        @Nullable ServerPlayer player = server.getPlayerList().getPlayerByName(playerName);
        if (player != null && AuthenticatedSource.name(player.getGameProfile()) != null) {
            server.getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(
                ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, player
            ));
        }
    }
}
