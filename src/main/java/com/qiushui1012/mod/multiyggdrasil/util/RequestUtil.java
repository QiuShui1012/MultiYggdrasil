package com.qiushui1012.mod.multiyggdrasil.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.exceptions.InvalidCredentialsException;
import com.mojang.authlib.exceptions.UserMigratedException;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.authlib.yggdrasil.response.ProfileSearchResultsResponse;
import com.mojang.authlib.yggdrasil.response.Response;
import com.mojang.util.UUIDTypeAdapter;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Validate;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Type;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

//#if MC < 11800
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
//#else
//$$ import com.mojang.logging.LogUtils;
//$$ import org.slf4j.Logger;
//#endif

public class RequestUtil {
    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson gson;

    static {
        final GsonBuilder builder = new GsonBuilder();
        builder.registerTypeAdapter(GameProfile.class, new GameProfileSerializer());
        builder.registerTypeAdapter(PropertyMap.class, new PropertyMap.Serializer());
        builder.registerTypeAdapter(UUID.class, new UUIDTypeAdapter());
        builder.registerTypeAdapter(ProfileSearchResultsResponse.class, new ProfileSearchResultsResponse.Serializer());
        gson = builder.create();
    }

    public static void submit(Proxy proxy, List<URL> urls, Object input) throws AuthenticationException {
        // join 和 validate 用 HTTP 204 表示成功，继续请求会把令牌发给无关来源。
        makeRequest(proxy, urls, input, Response.class, ignored -> true);
    }

    /**
     * 各接口对空响应的约定不同，accepted 也会收到 null。全部来源未命中时保留服务不可用异常，
     * 以便调用方区分服务故障与无效会话。
     */
    @Nullable
    public static <T extends Response> T makeRequest(
        Proxy proxy, List<URL> urls, @Nullable Object input, Class<T> classOfT, Predicate<T> accepted
    ) throws AuthenticationException {
        if (urls.isEmpty()) {
            throw new AuthenticationException("No authentication sources configured");
        }
        @Nullable AuthenticationException failure = null;
        for (URL url : urls) {
            try {
                @Nullable T result = makeRequest(proxy, url, input, classOfT);
                if (accepted.test(result)) {
                    return result;
                }
            } catch (AuthenticationException e) {
                if (!(failure instanceof AuthenticationUnavailableException)) {
                    failure = e;
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
        return null;
    }

    @Nullable
    public static <T extends Response> T makeRequest(Proxy proxy, URL url, @Nullable Object input, Class<T> classOfT) throws AuthenticationException {
        try {
            HttpURLConnection connection = createUrlConnection(proxy, url);
            if (input != null) {
                // 批量档案查询只提交角色名；其余 POST 可能携带密码或令牌，不能重发到重定向地址。
                if (classOfT != ProfileSearchResultsResponse.class) {
                    connection.setInstanceFollowRedirects(false);
                }
                byte[] post = gson.toJson(input).getBytes(StandardCharsets.UTF_8);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setDoOutput(true);
                try (OutputStream stream = connection.getOutputStream()) {
                    stream.write(post);
                }
            }
            @Nullable T result = gson.fromJson(readResponse(connection), classOfT);
            checkError(result);
            return result;
        } catch (final IOException | IllegalStateException | IllegalArgumentException | JsonParseException e) {
            throw new AuthenticationUnavailableException("Cannot contact authentication server", e);
        }
    }

    private static void checkError(@Nullable Response result) throws AuthenticationException {
        if (result == null || StringUtils.isBlank(result.getError())) {
            return;
        }
        if ("UserMigratedException".equals(result.getCause())) {
            throw new UserMigratedException(result.getErrorMessage());
        } else if ("ForbiddenOperationException".equals(result.getError())) {
            throw new InvalidCredentialsException(result.getErrorMessage());
        } else {
            throw new AuthenticationException(result.getErrorMessage());
        }
    }

    private static String readResponse(HttpURLConnection connection) throws IOException, AuthenticationException {
        int status = connection.getResponseCode();
        if (status >= 200 && status < 300) {
            try (InputStream stream = connection.getInputStream()) {
                return IOUtils.toString(stream, StandardCharsets.UTF_8);
            }
        }
        try (@Nullable InputStream stream = connection.getErrorStream()) {
            if (status >= 400 && status < 500) {
                if (stream != null) {
                    checkError(gson.fromJson(IOUtils.toString(stream, StandardCharsets.UTF_8), Response.class));
                }
                throw new AuthenticationException("Authentication request rejected: HTTP " + status);
            }
            throw new IOException("Unexpected HTTP status " + status);
        }
    }

    public static HttpURLConnection createUrlConnection(final Proxy proxy, final URL url) throws IOException {
        Validate.notNull(url);
        LOGGER.debug("Opening connection to {}", url);
        final HttpURLConnection connection = (HttpURLConnection) url.openConnection(proxy);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(15000);
        connection.setUseCaches(false);
        return connection;
    }

    private static class GameProfileSerializer implements JsonSerializer<GameProfile>, JsonDeserializer<GameProfile> {
        @Override
        public GameProfile deserialize(final JsonElement json, final Type typeOfT, final JsonDeserializationContext context) throws JsonParseException {
            final JsonObject object = json.getAsJsonObject();
            @Nullable final UUID id = context.deserialize(object.get("id"), UUID.class);
            @Nullable final String name = context.deserialize(object.get("name"), String.class);
            return new GameProfile(id, name);
        }

        @Override
        public JsonElement serialize(final GameProfile src, final Type typeOfSrc, final JsonSerializationContext context) {
            final JsonObject result = new JsonObject();
            if (src.getId() != null) {
                result.add("id", context.serialize(src.getId()));
            }
            if (src.getName() != null) {
                result.addProperty("name", src.getName());
            }
            return result;
        }
    }
}
