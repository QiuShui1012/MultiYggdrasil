package com.qiushui1012.mod.multiyggdrasil.display;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

public class LoginSourceDisplayTest {
    @Test
    public void keepsTheOriginalNameAndItsFormatting() {
        Component name = Component.literal("[foo] ").append("example").withStyle(ChatFormatting.GREEN);
        assertSame(name, LoginSourceDisplay.decorate(null, name));
        Component labeled = LoginSourceDisplay.decorate("正版", name);
        assertEquals("[正版] [foo] example", labeled.getString());
        assertSame(name, labeled.getSiblings().get(0));
        assertEquals("[foo] example", name.getString());
    }
}
