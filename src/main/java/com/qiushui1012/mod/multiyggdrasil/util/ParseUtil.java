/*
 * This file uses some codes from authlib-injector project
 * (https://github.com/yushijinhun/authlib-injector/) and has some
 * custom modifications.
 * Below is the License Header from original files.
 *
 *
 * Copyright (C) 2019  Haowei Wen <yushijinhun@gmail.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.qiushui1012.mod.multiyggdrasil.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Optional;

import static java.nio.charset.StandardCharsets.UTF_8;

public class ParseUtil {
    private static final Gson GSON = new GsonBuilder().create();

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_METADATA_BYTES = 1024 * 1024;

    public static String removeNewLines(String input) {
        return input.replace("\n", "")
            .replace("\r", "");
    }

    private static final String PUBLIC_KEY_HEADER = "-----BEGIN PUBLIC KEY-----";
    private static final String PUBLIC_KEY_END = "-----END PUBLIC KEY-----";

    public static byte[] decodePEMPublicKey(String pem) throws IllegalArgumentException {
        pem = removeNewLines(pem);
        if (!pem.startsWith(PUBLIC_KEY_HEADER) || !pem.endsWith(PUBLIC_KEY_END)) {
            throw new IllegalArgumentException("Bad key format");
        }
        return Base64.getDecoder().decode(pem.substring(PUBLIC_KEY_HEADER.length(), pem.length() - PUBLIC_KEY_END.length()));
    }

    public static PublicKey parseX509PublicKey(byte[] encodedKey) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encodedKey));
    }

    public static PublicKey parseSignaturePublicKey(String pem) throws UncheckedIOException {
        try {
            return parseX509PublicKey(decodePEMPublicKey(pem));
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            throw new UncheckedIOException(new IOException("Bad signature public key", e));
        }
    }

    public static Optional<PublicKey> getPublicKey(String url) {
        URI root = URI.create(url);
        for (int attempt = 1; ; attempt++) {
            try {
                return parseMetadataPublicKey(readMetadata(root));
            } catch (JsonParseException e) {
                throw new IllegalStateException("Malformed metadata from " + url, e);
            } catch (IOException e) {
                if (attempt >= MAX_ATTEMPTS) {
                    throw new UncheckedIOException("Cannot load metadata from " + url, e);
                }
                LOGGER.warn("Failed to fetch metadata from {} ({}/{}); retrying", url, attempt, MAX_ATTEMPTS, e);
            }
        }
    }

    /** 公钥和允许的纹理域名须由指定站点发布，禁止重定向到其他信任源。 */
    public static JsonObject readMetadata(URI root) throws IOException {
        if (!"https".equalsIgnoreCase(root.getScheme()) || root.getHost() == null || root.getRawUserInfo() != null) {
            throw new IllegalArgumentException("Expected an HTTPS texture authority");
        }
        HttpURLConnection connection = (HttpURLConnection) root.toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            int status = connection.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) {
                throw new IllegalStateException("Texture authority returned HTTP " + status);
            }
            try (InputStream in = connection.getInputStream()) {
                byte[] bytes = in.readNBytes(MAX_METADATA_BYTES + 1);
                if (bytes.length > MAX_METADATA_BYTES) {
                    throw new IllegalStateException("Texture authority metadata exceeds size limit");
                }
                @Nullable JsonObject metadata = GSON.fromJson(new String(bytes, UTF_8), JsonObject.class);
                if (metadata == null) {
                    throw new IllegalStateException("Empty texture authority metadata");
                }
                return metadata;
            }
        } finally {
            connection.disconnect();
        }
    }

    /** 两种元数据字段都存在时优先使用规范字段，禁止在其格式错误时切换公钥。 */
    public static Optional<PublicKey> parseMetadataPublicKey(JsonObject metadata) {
        String field = metadata.has("signaturePublickey") ? "signaturePublickey" : "signaturePublicKey";
        if (!metadata.has(field)) {
            return Optional.empty();
        }
        JsonElement key = metadata.get(field);
        if (!key.isJsonPrimitive() || !key.getAsJsonPrimitive().isString()) {
            throw new JsonParseException("Expected a PEM string in " + field);
        }
        return Optional.of(parseSignaturePublicKey(key.getAsString()));
    }
}
