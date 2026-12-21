package com.qiushui1012.mod.multiyggdrasil.auth;

import com.mojang.authlib.GameProfile;
import com.qiushui1012.mod.multiyggdrasil.display.LoginSourceDisplay;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.Test;

import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class LoginSourceDisplayTest {
    private final GameProfile profile = new GameProfile(UUID.randomUUID(), "example");
    private final Component custom = Component.literal("foo").withStyle(ChatFormatting.RED);

    @Test
    public void keepsCustomNamesAndTeamFormattingSeparateFromIdentity() {
        Supplier<Component> unused = () -> {
            throw new AssertionError("不需要队伍格式");
        };
        assertSame(custom, LoginSourceDisplay.tabName(profile, custom, true, unused));
        assertNull(LoginSourceDisplay.tabName(profile, null, true, unused));
        AuthenticatedSource.record(profile, "正版");
        assertSame(custom, LoginSourceDisplay.tabName(profile, custom, false, unused));
        assertNull(LoginSourceDisplay.tabName(profile, null, false, unused));
        Component name = LoginSourceDisplay.tabName(profile, custom, true, unused);
        assertNotNull(name);
        assertEquals("[正版] foo", name.getString());
        assertSame(custom, name.getSiblings().getFirst());
        assertEquals("foo", custom.getString());

        Component team = Component.literal("[bar] example!").withStyle(ChatFormatting.BLUE);
        Component withTeam = LoginSourceDisplay.tabName(profile, null, true, () -> team);
        assertNotNull(withTeam);
        assertSame(team, withTeam.getSiblings().getFirst());
        assertEquals("[正版] [bar] example!", withTeam.getString());
        assertEquals("example", profile.name());
    }

    @Test
    public void decoratesOnlyTheAuthenticatedSenderWhenEnabled() {
        assertSame(custom, LoginSourceDisplay.chatName(profile, custom, true));
        AuthenticatedSource.record(profile, "LittleSkin");
        assertSame(custom, LoginSourceDisplay.chatName(profile, custom, false));
        Component decorated = LoginSourceDisplay.chatName(profile, custom, true);
        assertEquals("[LittleSkin] foo", decorated.getString());
        assertSame(custom, decorated.getSiblings().getFirst());
    }
}
