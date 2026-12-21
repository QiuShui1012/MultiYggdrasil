package com.qiushui1012.mod.multiyggdrasil.display;

import com.mojang.authlib.GameProfile;
import com.qiushui1012.mod.multiyggdrasil.auth.AuthenticatedSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
//#if MC < 11900
import net.minecraft.network.chat.TextComponent;
//#endif
//#if MC >= 11903
//$$ import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
//#else
import net.minecraft.network.protocol.game.ClientboundPlayerInfoPacket;
//#endif
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

import javax.annotation.Nullable;

/** 来源仅装饰服务端发出的显示组件，保留原有名称、队伍和聊天内容。 */
public final class LoginSourceDisplay {
    private LoginSourceDisplay() {
    }

    private static MutableComponent literal(String text) {
        //#if MC >= 11900
        //$$ return Component.literal(text);
        //#else
        return new TextComponent(text);
        //#endif
    }

    @Nullable
    public static Component tabName(GameProfile profile, @Nullable Team team, @Nullable Component customName, boolean enabled) {
        String source = enabled ? AuthenticatedSource.get(profile) : null;
        if (source == null) {
            return customName;
        }
        // 指定 Tab 名称后客户端不再自动应用队伍样式。
        Component name = customName != null ? customName : PlayerTeam.formatNameForTeam(team, literal(profile.getName()));
        return literal("[" + source + "] ").append(name);
    }

    public static Component chatName(GameProfile profile, Component name, boolean enabled) {
        String source = enabled ? AuthenticatedSource.get(profile) : null;
        return source == null ? name : literal("[" + source + "] ").append(name);
    }

    public static void refreshTab(MinecraftServer server, String name) {
        PlayerList players = server.getPlayerList();
        if (players == null) {
            return;
        }
        ServerPlayer player = players.getPlayerByName(name);
        if (player != null && AuthenticatedSource.get(player.getGameProfile()) != null) {
            //#if MC >= 11903
            //$$ players.broadcastAll(new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, player));
            //#else
            players.broadcastAll(new ClientboundPlayerInfoPacket(ClientboundPlayerInfoPacket.Action.UPDATE_DISPLAY_NAME, player));
            //#endif
        }
    }
}
