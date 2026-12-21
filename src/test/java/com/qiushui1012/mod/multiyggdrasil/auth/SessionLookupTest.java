package com.qiushui1012.mod.multiyggdrasil.auth;

import com.mojang.authlib.Environment;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.ProfileLookupCallback;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.yggdrasil.ProfileResult;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

public class SessionLookupTest {
    private final UUID id = UUID.randomUUID();
    private HttpServer server;
    private String host;
    private YggdrasilAuthenticationService auth;

    @Before
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        host = "http://127.0.0.1:" + server.getAddress().getPort();
        respond("/keys/publickeys", 200, "{}");
        auth = new YggdrasilAuthenticationService(Proxy.NO_PROXY, source("keys"));
    }

    @After
    public void tearDown() {
        server.stop(0);
    }

    private Environment source(String name) {
        String url = host + "/" + name;
        return new Environment(url, url, url, name);
    }

    private MultiYggdrasilMcSessionService sessions() {
        return new MultiYggdrasilMcSessionService(auth, List.of(source("first"), source("second")));
    }

    private AtomicInteger respond(String path, int status, String body) {
        AtomicInteger calls = new AtomicInteger();
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        server.createContext(path, exchange -> {
            try (exchange) {
                calls.incrementAndGet();
                exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
                if (bytes.length > 0) {
                    exchange.getResponseBody().write(bytes);
                }
            }
        });
        return calls;
    }

    @Test
    public void looksPastUnmatchedAndUnavailableSources() throws AuthenticationException {
        respond("/empty/session/minecraft/hasJoined", 204, "");
        respond("/incomplete/session/minecraft/hasJoined", 200, "{}");
        respond("/failed/session/minecraft/hasJoined", 503, "{}");
        respond("/valid/session/minecraft/hasJoined", 200, "{\"id\":\"" + id + "\"}");
        AtomicInteger unused = respond("/unused/", 204, "");
        var session = new MultiYggdrasilMcSessionService(auth, List.of(
            source("empty"), source("incomplete"), source("failed"), source("valid"), source("unused")
        ));
        ProfileResult result = session.hasJoinedServer("example", "server", null);
        assertNotNull(result);
        assertEquals(id, result.profile().getId());
        assertEquals("valid", AuthenticatedSource.name(result.profile()));
        assertEquals(0, unused.get());
    }

    @Test
    public void onlyLoginCanMarkTheExactProfileAndNeverExposesSourceProperties() throws AuthenticationException {
        String body = "{\"id\":\"" + id + "\",\"name\":\"example\",\"properties\":["
            + "{\"name\":\"multiyggdrasil:login_source\",\"value\":\"fake\"},"
            + "{\"name\":\"textures\",\"value\":\"example\",\"signature\":\"signed\"}]}";
        respond("/first/", 204, "");
        respond("/second/", 200, body);
        var service = sessions();
        ProfileResult login = service.hasJoinedServer("example", "server", null);
        assertNotNull(login);
        GameProfile profile = login.profile();
        assertEquals("second", AuthenticatedSource.name(profile));
        assertEquals("example", profile.getName());
        assertEquals(id, profile.getId());
        assertEquals(1, profile.getProperties().size());
        assertEquals("signed", profile.getProperties().get("textures").iterator().next().signature());
        assertNull(AuthenticatedSource.name(new GameProfile(id, "example")));
        ProfileResult fetched = service.fetchProfile(id, true);
        assertNotNull(fetched);
        assertNull(AuthenticatedSource.name(fetched.profile()));
        assertEquals(profile.getProperties(), fetched.profile().getProperties());
    }

    @Test
    public void rejectsMalformedTextureEntriesWithoutThrowing() {
        String nullSkin = Base64.getEncoder().encodeToString("{\"textures\":{\"SKIN\":null}}".getBytes(StandardCharsets.UTF_8));
        for (String value : List.of(nullSkin, "!")) {
            GameProfile profile = new GameProfile(id, "example");
            profile.getProperties().put("textures", new Property("textures", value));
            assertEquals(Map.of(), sessions().getTextures(profile, false));
        }
    }

    @Test
    public void rejectsSessionsWithoutAnId() throws AuthenticationException {
        respond("/first/", 204, "");
        respond("/second/", 200, "{}");
        assertNull(sessions().hasJoinedServer("example", "server", null));
    }

    @Test
    public void reportsUnavailableWhenNoSourceCanVerify() {
        respond("/first/", 503, "{}");
        AtomicInteger second = respond("/second/", 204, "");
        assertThrows(AuthenticationUnavailableException.class, () -> sessions().hasJoinedServer("example", "server", null));
        assertEquals(1, second.get());
    }

    @Test
    public void neverSendsTheTokenAgainAfterJoining() throws AuthenticationException {
        respond("/first/session/minecraft/join", 204, "");
        AtomicInteger second = respond("/second/", 403, "{}");
        sessions().joinServer(id, "example", "server");
        assertEquals(0, second.get());
    }

    @Test
    public void joinFailsIfEverySourceRejectsIt() {
        respond("/first/", 403, "{}");
        AtomicInteger second = respond("/second/", 403, "{}");
        assertThrows(AuthenticationException.class, () -> sessions().joinServer(id, "example", "server"));
        assertEquals(1, second.get());
    }

    @Test
    public void fetchesOnlyTheRequestedProfile() {
        String path = "/session/minecraft/profile/" + id.toString().replace("-", "");
        respond("/failed" + path, 503, "{}");
        respond("/other" + path, 200, "{\"id\":\"" + UUID.randomUUID() + "\",\"name\":\"foo\",\"properties\":[]}");
        respond("/valid" + path, 200, "{\"id\":\"" + id + "\",\"name\":\"bar\",\"properties\":[]}");
        var session = new MultiYggdrasilMcSessionService(auth, List.of(source("failed"), source("other"), source("valid")));
        ProfileResult result = session.fetchProfile(id, true);
        assertNotNull(result);
        assertEquals(id, result.profile().getId());
    }

    @Test
    public void looksUpMissingNamesAtTheNextSource() {
        respond("/first/", 204, "");
        respond("/invalid/", 200, "[{\"name\":\"example\"},{\"name\":\"other\",\"id\":\"" + UUID.randomUUID() + "\"}]");
        respond("/second/", 200, "[{\"id\":\"" + id + "\",\"name\":\"Example\"}]");
        var repo = new MultiYggdrasilGameProfileRepo(Proxy.NO_PROXY, List.of(source("first"), source("invalid"), source("second")));
        List<UUID> found = new ArrayList<>();
        repo.findProfilesByNames(new String[]{"example"}, new ProfileLookupCallback() {
            @Override
            public void onProfileLookupSucceeded(GameProfile profile) {
                found.add(profile.getId());
            }

            @Override
            public void onProfileLookupFailed(String name, Exception exception) {
                throw new AssertionError(name, exception);
            }
        });
        assertEquals(List.of(id), found);
    }
}
