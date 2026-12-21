package com.qiushui1012.mod.multiyggdrasil.auth;

import com.google.common.collect.MapMaker;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.PropertyMap;

import javax.annotation.Nullable;
import java.util.concurrent.ConcurrentMap;

/** 登录来源只关联本次认证返回的档案对象，避免经玩家属性包公开来源或复用同名玩家的历史记录。 */
public final class AuthenticatedSource {
    private static final String PROPERTY = "multiyggdrasil:login_source";
    private static final ConcurrentMap<GameProfile, String> SOURCES = new MapMaker().weakKeys().makeMap();

    private AuthenticatedSource() {
    }

    static void copyProperties(GameProfile profile, @Nullable PropertyMap properties) {
        if (properties != null) {
            profile.getProperties().putAll(properties);
        }
        profile.getProperties().removeAll(PROPERTY);
    }

    static void record(GameProfile profile, String name) {
        SOURCES.put(profile, name);
    }

    @Nullable
    public static String get(GameProfile profile) {
        return SOURCES.get(profile);
    }
}
