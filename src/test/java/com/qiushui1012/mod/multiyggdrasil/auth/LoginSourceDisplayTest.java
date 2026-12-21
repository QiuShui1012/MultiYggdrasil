package com.qiushui1012.mod.multiyggdrasil.auth;

import com.mojang.authlib.GameProfile;
import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.network.chat.Component;
//#if MC < 11900
import net.minecraft.network.chat.TextComponent;
//#endif
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.junit.Test;

import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class LoginSourceDisplayTest {
    private final GameProfile player = new GameProfile(UUID.randomUUID(), "example");

    private static Component literal(String text) {
        //#if MC >= 11900
        //$$ return Component.literal(text);
        //#else
        return new TextComponent(text);
        //#endif
    }

    @Test
    public void preservesOriginalNamesWhenDisabledOrUnauthenticated() {
        Component original = literal("foo");
        assertSame(original, LoginSourceDisplay.chatName(player, original, true));
        assertNull(LoginSourceDisplay.tabName(player, null, null, true));
        AuthenticatedSource.record(player, "bar");
        assertSame(original, LoginSourceDisplay.tabName(player, null, original, false));
        assertNull(LoginSourceDisplay.tabName(player, null, null, false));
        assertSame(original, LoginSourceDisplay.chatName(player, original, false));
    }

    @Test
    public void addsTheSourceWithoutChangingCustomNamesOrTeamStyle() {
        AuthenticatedSource.record(player, "正版");
        PlayerTeam team = new PlayerTeam(new Scoreboard(), "foo");
        team.setPlayerPrefix(literal("(foo)"));
        Component original = literal("bar");
        assertEquals("[正版] (foo)example", LoginSourceDisplay.tabName(player, team, null, true).getString());
        assertEquals("[正版] bar", LoginSourceDisplay.tabName(player, team, original, true).getString());
        assertEquals("[正版] bar", LoginSourceDisplay.chatName(player, original, true).getString());
        assertEquals("bar", original.getString());
        assertEquals("example", player.getName());
        assertEquals("[正版] example", LoginSourceDisplay.tabName(player, null, null, true).getString());
    }
}
