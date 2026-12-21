package com.qiushui1012.mod.multiyggdrasil.auth;

import com.mojang.authlib.Agent;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.ProfileLookupCallback;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.minecraft.MinecraftSessionService;
import com.qiushui1012.mod.multiyggdrasil.util.vap.VersionUtil;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

//#if AUTHLIB >= 40000
//$$ import com.mojang.authlib.yggdrasil.ServicesKeyType;
//$$ import com.mojang.authlib.yggdrasil.YggdrasilServicesKeyInfo;
//$$ import java.net.URL;
//$$ import java.security.KeyPairGenerator;
//$$ import java.util.Base64;
//#endif

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class MultiSourceAuthTest {
    private static final UUID ID = UUID.randomUUID();
    private static final String UUID_TEXT = ID.toString().replace("-", "");
    private static final String PROFILE = "{\"id\":\"" + UUID_TEXT + "\",\"name\":\"example\",\"properties\":[]}";
    private static final String CHECK = "/session/minecraft/hasJoined";
    private static final String JOIN = "/session/minecraft/join";
    private static final String DENIED = "{\"error\":\"ForbiddenOperationException\",\"errorMessage\":\"denied\"}";
    private final List<URI> requests = new CopyOnWriteArrayList<>();
    private final GameProfile player = new GameProfile(ID, "example");
    private HttpServer server;
    private MultiYggdrasilAuthService service;
    private MinecraftSessionService sessions;
    private MultiYggdrasilUserAuth user;

    @Before
    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        reply("/", 503, "");
        server.start();
        String root = "http://127.0.0.1:" + server.getAddress().getPort();
        String first = root + "/first";
        String second = root + "/second";
        String third = root + "/third";
        server.createContext("/publickeys", exchange -> {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        // authlib 在构造认证服务时会异步请求自己的公钥，测试期间也必须限定到回环地址。
        Properties previous = System.getProperties();
        try {
            System.setProperties((Properties) previous.clone());
            System.clearProperty("minecraft.api.env");
            for (String host : Arrays.asList("auth", "account", "session", "services")) {
                System.setProperty("minecraft.api." + host + ".host", root);
            }
            service = new MultiYggdrasilAuthService(Proxy.NO_PROXY, "client", Arrays.asList(
                VersionUtil.createEnv(first, first, first, first, "first"),
                VersionUtil.createEnv(second, second, second, second, "second"),
                VersionUtil.createEnv(third, third, third, third, "third")
            ));
        } finally {
            System.setProperties(previous);
        }
        sessions = service.createMinecraftSessionService();
        user = (MultiYggdrasilUserAuth) service.createUserAuthentication(Agent.MINECRAFT);
    }

    @After
    public void stop() {
        server.stop(0);
    }

    private void reply(String path, int status, String body) {
        server.createContext(path, exchange -> {
            requests.add(exchange.getRequestURI());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
    }

    //#if AUTHLIB >= 40000
    //$$ @Test
    //$$ public void authlibReadsItsOwnKeyResponse() throws Exception {
    //$$     byte[] key = KeyPairGenerator.getInstance("RSA").generateKeyPair().getPublic().getEncoded();
    //$$     reply("/keys", 200, "{\"profilePropertyKeys\":[{\"publicKey\":\"" + Base64.getEncoder().encodeToString(key) + "\"}]}");
    //$$     URL url = new URL("http://127.0.0.1:" + server.getAddress().getPort() + "/keys");
    //$$     assertFalse(YggdrasilServicesKeyInfo.get(url, service)
    //$$         .keys(ServicesKeyType.PROFILE_PROPERTY).isEmpty());
    //$$ }
    //#endif

    @Test
    public void skipsMissingSessionAndResponseWithoutId() throws Exception {
        reply("/first" + CHECK, 204, "");
        reply("/second" + CHECK, 200, "{\"name\":\"example\"}");
        reply("/third" + CHECK, 200, PROFILE);
        assertEquals(player, sessions.hasJoinedServer(new GameProfile(null, "example"), "server", null));
    }

    @Test
    public void stopsAtFirstValidSessionAfterOutage() throws Exception {
        reply("/first" + CHECK, 503, "{}");
        reply("/second" + CHECK, 200, PROFILE);
        assertEquals(player, sessions.hasJoinedServer(player, "server", null));
        assertEquals(2, requests.size());
    }

    @Test
    public void distinguishesMissingSessionFromUnavailableSource() throws Exception {
        reply("/first" + CHECK, 204, "");
        reply("/second" + CHECK, 200, "{}");
        reply("/third" + CHECK, 204, "");
        assertNull(sessions.hasJoinedServer(player, "server", null));
        server.removeContext("/first" + CHECK);
        reply("/first" + CHECK, 503, "{}");
        assertThrows(AuthenticationUnavailableException.class, () -> sessions.hasJoinedServer(player, "server", null));
    }

    @Test
    public void joinStopsOnEmptySuccess() throws Exception {
        reply("/first" + JOIN, 403, DENIED);
        reply("/second" + JOIN, 204, "");
        sessions.joinServer(player, "token", "server");
        assertEquals(2, requests.size());
    }

    @Test
    public void validateStopsOnEmptySuccess() {
        user.loadFromStorage(Collections.singletonMap("accessToken", "token"));
        reply("/first/validate", 204, "");
        assertTrue(user.checkTokenValidity());
        assertEquals(1, requests.size());
    }

    @Test
    public void httpErrorsWithoutYggdrasilFieldsCannotAuthorize() {
        reply("/first", 403, "{}");
        reply("/second", 503, "null");
        reply("/third", 403, DENIED);
        assertThrows(AuthenticationException.class, () -> sessions.joinServer(player, "token", "server"));
        user.loadFromStorage(Collections.singletonMap("accessToken", "token"));
        assertFalse(user.checkTokenValidity());
    }

    @Test
    public void queriesProfileByPathAndSkipsMismatchedId() {
        String path = "/session/minecraft/profile/" + UUID_TEXT;
        reply("/first" + path, 200, PROFILE.replace(UUID_TEXT, UUID.randomUUID().toString().replace("-", "")));
        reply("/second" + path, 200, "{\"name\":\"example\"}");
        reply("/third" + path, 200, PROFILE);
        GameProfile result = sessions.fillProfileProperties(new GameProfile(ID, null), true);
        assertEquals(player, result);
        assertEquals("unsigned=false", requests.get(2).getQuery());
    }

    @Test
    public void skipsEmptyAndIncompleteBatchResults() {
        reply("/first/profiles/minecraft", 204, "");
        reply("/second/profiles/minecraft", 200, "[{\"name\":\"example\"}," + PROFILE.replace("example", "other") + "]");
        reply("/third/profiles/minecraft", 200, "[" + PROFILE + "]");
        List<GameProfile> found = new ArrayList<>();
        service.createProfileRepository().findProfilesByNames(new String[]{"example"}, Agent.MINECRAFT, new ProfileLookupCallback() {
            @Override
            public void onProfileLookupSucceeded(GameProfile profile) {
                found.add(profile);
            }

            @Override
            public void onProfileLookupFailed(GameProfile profile, Exception exception) {
                fail(exception.toString());
            }
        });
        assertEquals(Collections.singletonList(player), found);
    }

    @Test
    public void authenticationAndRefreshRequireValidTokens() throws Exception {
        reply("/first/authenticate", 200, "{\"clientToken\":\"client\"}");
        reply("/second/authenticate", 200, "{\"clientToken\":\"client\",\"accessToken\":\"initial\"}");
        user.setUsername("example");
        user.setPassword("example");
        user.logIn();
        assertEquals("initial", user.getAuthenticatedToken());
        reply("/first/validate", 403, DENIED);
        reply("/second/validate", 403, DENIED);
        reply("/third/validate", 403, DENIED);
        reply("/first/refresh", 200, "{}");
        reply("/second/refresh", 200, "{\"clientToken\":\"client\",\"accessToken\":\"refreshed\"}");
        user.logIn();
        assertEquals("refreshed", user.getAuthenticatedToken());
    }

    @Test
    public void emptyAuthenticationResultsFailExplicitly() {
        reply("/first/authenticate", 204, "");
        reply("/second/authenticate", 204, "");
        reply("/third/authenticate", 204, "");
        user.setUsername("example");
        user.setPassword("example");
        assertThrows(AuthenticationException.class, user::logIn);
        assertFalse(user.isLoggedIn());
    }
}
