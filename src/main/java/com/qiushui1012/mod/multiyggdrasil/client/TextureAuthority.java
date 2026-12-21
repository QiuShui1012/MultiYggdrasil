package com.qiushui1012.mod.multiyggdrasil.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.qiushui1012.lib.qualia.ini.Ini;
import com.qiushui1012.lib.qualia.ini.IniSection;
import com.qiushui1012.mod.multiyggdrasil.config.ConfigAgent;
import com.qiushui1012.mod.multiyggdrasil.config.YggdrasilConfig;
import com.qiushui1012.mod.multiyggdrasil.source.BaseYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.BlessingSkinYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.util.ParseUtil;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.IDN;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 每个客户端信任源的签名公钥和纹理域名必须来自同一份本地指定的 HTTPS 元数据。 */
final class TextureAuthority {
    private static final Logger LOGGER = LogManager.getLogger(TextureAuthority.class);
    private static final int MAX_METADATA_BYTES = 1024 * 1024;
    private final PublicKey key;
    private final Set<String> domains;

    private TextureAuthority(PublicKey key, Set<String> domains) {
        this.key = key;
        this.domains = domains;
    }

    private static final class Configured {
        private static final List<TextureAuthority> SOURCES = load(ConfigAgent.configDir());
    }

    static boolean isTrusted(String value, String signature, Collection<String> urls) {
        return isTrusted(Configured.SOURCES, value, signature, urls);
    }

    static boolean isTrusted(List<TextureAuthority> sources, String value, String signature, Collection<String> urls) {
        if (sources.isEmpty() || urls.isEmpty() || signature.isEmpty()) {
            return false;
        }
        byte[] signed;
        try {
            signed = Base64.getDecoder().decode(signature);
        } catch (IllegalArgumentException e) {
            LOGGER.debug("Malformed texture signature", e);
            return false;
        }
        byte[] payload = value.getBytes(StandardCharsets.UTF_8);
        for (TextureAuthority source : sources) {
            try {
                Signature verifier = Signature.getInstance("SHA1withRSA");
                verifier.initVerify(source.key);
                verifier.update(payload);
                if (verifier.verify(signed) && urls.stream().allMatch(source::allows)) {
                    return true;
                }
            } catch (GeneralSecurityException | IllegalArgumentException e) {
                LOGGER.debug("Rejected invalid external textures", e);
            }
        }
        return false;
    }

    private boolean allows(String url) {
        if (url == null) {
            return false;
        }
        URI uri = URI.create(url);
        if (!("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
            || uri.getHost() == null || uri.getRawUserInfo() != null) {
            return false;
        }
        String host = canonicalHost(uri.getHost());
        if (host.endsWith("bugs.mojang.com") || host.endsWith("education.minecraft.net") || host.endsWith("feedback.minecraft.net")) {
            return false;
        }
        for (String domain : domains) {
            if (domain.startsWith(".") ? host.endsWith(domain) || host.equals(domain.substring(1)) : host.equals(domain)) {
                return true;
            }
        }
        return false;
    }

    private static String canonicalHost(String host) {
        String ascii = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
        if (ascii.isEmpty() || ascii.startsWith(".") || ascii.endsWith(".")) {
            throw new IllegalArgumentException("Invalid texture domain");
        }
        return ascii;
    }

    static Set<URI> configuredRoots(Path directory) throws IOException {
        Path current = directory.resolve(ConfigAgent.FILE_NAME);
        Path legacy = directory.resolve(ConfigAgent.LEGACY_FILE_NAME);
        Set<URI> roots = new LinkedHashSet<>();
        Path selected = Files.notExists(current, LinkOption.NOFOLLOW_LINKS) ? legacy : current;
        // 配置损坏时禁止扩大信任范围；仅在两个文件都不存在时采用内置来源。
        if (Files.notExists(selected, LinkOption.NOFOLLOW_LINKS)) {
            for (BaseYggdrasilSource source : YggdrasilConfig.DEFAULT.getSources()) {
                if (source instanceof BlessingSkinYggdrasilSource) {
                    roots.add(URI.create(((BlessingSkinYggdrasilSource) source).getApiRoot()));
                }
            }
            return roots;
        }
        Ini ini = Ini.parse(selected);
        for (String name : ini.names()) {
            IniSection section = ini.section(name);
            try {
                if (!"BLESSING_SKIN".equalsIgnoreCase(section.getString("type", "")) || !section.has("ordinal")) {
                    continue;
                }
                section.getInt("ordinal", 0);
                String root = section.getString("apiRoot", "");
                URI uri = URI.create(root.endsWith("/") ? root : root + "/");
                if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getRawUserInfo() == null
                    && uri.getRawQuery() == null && uri.getRawFragment() == null) {
                    roots.add(uri);
                } else {
                    LOGGER.warn("Ignoring invalid HTTPS texture authority {}", name);
                }
            } catch (IllegalArgumentException e) {
                LOGGER.warn("Invalid local texture authority {}", name, e);
            }
        }
        return roots;
    }

    static List<TextureAuthority> load(Path directory) {
        Set<URI> roots;
        try {
            roots = configuredRoots(directory);
        } catch (IOException | IllegalArgumentException e) {
            LOGGER.warn("Cannot read local texture authorities from {}", directory, e);
            return Collections.emptyList();
        }
        List<TextureAuthority> sources = new ArrayList<>();
        for (URI root : roots) {
            try {
                sources.add(fetch(root));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Cannot load texture authority {}", root.getHost(), e);
            }
        }
        return sources;
    }

    private static TextureAuthority fetch(URI root) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) root.toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(5000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("Texture authority returned HTTP " + connection.getResponseCode());
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    if (body.size() + count > MAX_METADATA_BYTES) {
                        throw new IOException("Texture authority metadata exceeds size limit");
                    }
                    body.write(buffer, 0, count);
                }
                JsonObject metadata = ParseUtil.GSON.fromJson(body.toString("UTF-8"), JsonObject.class);
                if (metadata == null) {
                    throw new IOException("Empty texture authority metadata");
                }
                return fromMetadata(metadata);
            }
        } finally {
            connection.disconnect();
        }
    }

    static TextureAuthority fromMetadata(JsonObject metadata) {
        PublicKey key = ParseUtil.parseMetadataPublicKey(metadata)
            .orElseThrow(() -> new IllegalArgumentException("Missing texture public key"));
        if (!metadata.has("skinDomains") || !metadata.get("skinDomains").isJsonArray()) {
            throw new IllegalArgumentException("Missing skinDomains");
        }
        Set<String> domains = new LinkedHashSet<>();
        for (JsonElement item : metadata.getAsJsonArray("skinDomains")) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException("Expected a texture domain string");
            }
            String domain = item.getAsString();
            domains.add(domain.startsWith(".") ? "." + canonicalHost(domain.substring(1)) : canonicalHost(domain));
        }
        if (domains.isEmpty()) {
            throw new IllegalArgumentException("Empty skinDomains");
        }
        return new TextureAuthority(key, domains);
    }
}
