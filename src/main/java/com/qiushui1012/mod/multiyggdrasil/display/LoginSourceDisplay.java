package com.qiushui1012.mod.multiyggdrasil.display;

import com.mojang.authlib.GameProfile;
import com.qiushui1012.mod.multiyggdrasil.auth.AuthenticatedSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;

import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/** 只装饰发送给客户端的显示名，保留计分板队伍、登录身份和签名消息。 */
public final class LoginSourceDisplay {
    private LoginSourceDisplay() {
    }

    @Nullable
    public static Component tabName(GameProfile profile, @Nullable Component customName, boolean enabled, Supplier<Component> teamName) {
        @Nullable String source = enabled ? AuthenticatedSource.name(profile) : null;
        if (source == null) {
            return customName;
        }
        // 指定 Tab 名称后客户端不再自行套用队伍样式，只有缺少自定义名时才读取当前队伍格式。
        return prepend(source, customName != null ? customName : teamName.get());
    }

    public static Component chatName(GameProfile profile, Component name, boolean enabled) {
        @Nullable String source = enabled ? AuthenticatedSource.name(profile) : null;
        return source == null ? name : prepend(source, name);
    }

    private static Component prepend(String source, Component name) {
        return Component.literal("[" + source + "] ").append(name);
    }

    public static void refreshTab(MinecraftServer server, String name) {
        PlayerList players = server.getPlayerList();
        @Nullable ServerPlayer player = players.getPlayerByName(name);
        if (player != null && AuthenticatedSource.name(player.getGameProfile()) != null) {
            players.broadcastAll(new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, player));
        }
    }
}
