package com.qiushui1012.mod.multiyggdrasil.auth;

import com.google.common.collect.MapMaker;
import com.mojang.authlib.GameProfile;

import java.util.Map;
import javax.annotation.Nullable;

/** 仅在服务端按档案对象身份记录成功的登录，避免同名或同 UUID 的档案继承标识。 */
public final class AuthenticatedSource {
    static final String PROPERTY_NAME = "multiyggdrasil:login_source";
    private static final Map<GameProfile, String> SOURCES = new MapMaker().weakKeys().makeMap();

    private AuthenticatedSource() {
    }

    static void recordLogin(GameProfile profile, String source) {
        SOURCES.put(profile, source);
    }

    @Nullable
    public static String name(GameProfile profile) {
        return SOURCES.get(profile);
    }
}
