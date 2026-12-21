package com.qiushui1012.mod.multiyggdrasil.auth;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.MapMaker;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/** 登录来源只与本次认证返回的档案实例关联，不把来源写入会发给客户端的属性。 */
public final class AuthenticatedSource {
    private static final String PROPERTY = "multiyggdrasil:login_source";
    // weakKeys 按对象身份查找，同一 UUID 的其他会话和普通档案查询不能继承标识。
    private static final Map<GameProfile, String> SOURCES = new MapMaker().weakKeys().makeMap();

    private AuthenticatedSource() {
    }

    static void record(GameProfile profile, String source) {
        SOURCES.put(profile, source);
    }

    @Nullable
    public static String name(GameProfile profile) {
        return SOURCES.get(profile);
    }

    static PropertyMap sanitize(@Nullable PropertyMap properties) {
        if (properties == null) {
            return PropertyMap.EMPTY;
        }
        if (!properties.containsKey(PROPERTY)) {
            return properties;
        }
        ImmutableMultimap.Builder<String, Property> clean = ImmutableMultimap.builder();
        properties.forEach((key, property) -> {
            if (!PROPERTY.equals(key)) {
                clean.put(key, property);
            }
        });
        return new PropertyMap(clean.build());
    }
}
