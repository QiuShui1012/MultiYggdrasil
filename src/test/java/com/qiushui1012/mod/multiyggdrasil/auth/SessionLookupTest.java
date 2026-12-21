package com.qiushui1012.mod.multiyggdrasil.auth;

import com.mojang.authlib.ProfileLookupCallback;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.minecraft.InsecurePublicKeyException;
import com.mojang.authlib.minecraft.MinecraftProfileTextures;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import com.mojang.authlib.services.MinecraftServicesKeyInfo;
import com.mojang.authlib.services.ProfileResult;
import com.mojang.authlib.services.ServicesKeySet;
import com.mojang.authlib.services.ServicesKeyType;
import com.qiushui1012.mod.multiyggdrasil.source.BlessingSkinYggdrasilSource;
import com.qiushui1012.mod.multiyggdrasil.source.OfficialYggdrasilSource;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class SessionLookupTest {
    private final UUID id = UUID.randomUUID();
    private HttpServer server;
    private String host;

    @Before
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        host = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @After
    public void tearDown() {
        server.stop(0);
    }

    private OfficialYggdrasilSource source(String name) {
        String url = host + "/" + name;
        return new OfficialYggdrasilSource(name, url, url, url, 0);
    }

    private MultiYggdrasilMcSessionService sessions() {
        return new MultiYggdrasilMcSessionService(Proxy.NO_PROXY, ServicesKeySet.EMPTY, List.of(), List.of(source("first"), source("second")));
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
        var session = new MultiYggdrasilMcSessionService(Proxy.NO_PROXY, ServicesKeySet.EMPTY, List.of(), List.of(
            source("empty"), source("incomplete"), source("failed"), source("valid"), source("unused")
        ));
        ProfileResult result = session.hasJoinedServer("example", "server", null);
        assertNotNull(result);
        assertEquals(id, result.profile().id());
        assertEquals(0, unused.get());
    }

    @Test
    public void recordsOnlyVerifiedSessionsAndStripsClaimedSources() throws AuthenticationException {
        String response = "{\"id\":\"" + id + "\",\"name\":\"example\",\"properties\":["
            + "{\"name\":\"multiyggdrasil:login_source\",\"value\":\"fake\"},"
            + "{\"name\":\"textures\",\"value\":\"original\",\"signature\":\"signed\"}]}";
        respond("/failed/session/minecraft/hasJoined", 503, "{}");
        respond("/second/", 200, response);
        respond("/third/", 200, response);
        var session = new MultiYggdrasilMcSessionService(Proxy.NO_PROXY, ServicesKeySet.EMPTY, List.of(), List.of(source("failed"), source("second")));
        var login = session.hasJoinedServer("example", "server", null);
        assertNotNull(login);
        var profile = login.profile();
        assertEquals("second", AuthenticatedSource.name(profile));
        assertEquals(id, profile.id());
        assertEquals("example", profile.name());
        assertEquals(1, profile.properties().size());
        assertEquals("signed", profile.properties().get("textures").iterator().next().signature());

        var other = new MultiYggdrasilMcSessionService(Proxy.NO_PROXY, ServicesKeySet.EMPTY, List.of(), List.of(source("third")));
        var next = other.hasJoinedServer("example", "server", null);
        assertNotNull(next);
        assertEquals("third", AuthenticatedSource.name(next.profile()));
        ProfileResult lookup = other.fetchProfile(id, true);
        assertNotNull(lookup);
        assertEquals(profile.properties(), lookup.profile().properties());
        assertNull(AuthenticatedSource.name(lookup.profile()));
        assertEquals("second", AuthenticatedSource.name(profile));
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
    public void neverForwardsJoinToARedirectTarget() throws AuthenticationException {
        server.createContext("/first/session/minecraft/join", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Location", host + "/redirect");
                exchange.sendResponseHeaders(307, -1);
            }
        });
        AtomicInteger redirect = respond("/redirect", 204, "");
        AtomicInteger second = respond("/second/session/minecraft/join", 204, "");
        sessions().joinServer(id, "example", "server");
        assertEquals(0, redirect.get());
        assertEquals(1, second.get());
    }

    @Test
    public void ignoresInvalidSourcesBeforeSessionAndNameLookup() throws AuthenticationException {
        var invalid = new OfficialYggdrasilSource("foo", "file:///example", host, "bad host", 0);
        var service = new MultiYggdrasilAuthService(MinecraftServicesDiscoveryService.createOffline(Proxy.NO_PROXY),
            List.of(invalid, source("second")));
        respond("/second/", 200, "{\"id\":\"" + id + "\",\"name\":\"example\"}");
        var login = service.createMinecraftSessionService().hasJoinedServer("example", "server", null);
        assertNotNull(login);
        assertEquals("second", AuthenticatedSource.name(login.profile()));
        assertEquals(id, service.createProfileRepository().findProfileByName("example").orElseThrow().id());
    }

    @Test
    public void rejectsMalformedTextureEntriesWithoutDiscardingTheSession() {
        var sessions = sessions();
        for (String skin : List.of("null", "{}", "{\"url\":\"https://[\"}")) {
            String json = "{\"textures\":{\"SKIN\":" + skin + "}}";
            String value = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            assertSame(MinecraftProfileTextures.EMPTY, sessions.unpackTextures(new Property("textures", value)));
        }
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
        var session = new MultiYggdrasilMcSessionService(Proxy.NO_PROXY, ServicesKeySet.EMPTY, List.of(), List.of(source("failed"), source("other"), source("valid")));
        ProfileResult result = session.fetchProfile(id, true);
        assertNotNull(result);
        assertEquals(id, result.profile().id());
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
            public void onProfileLookupSucceeded(String name, UUID profileId) {
                found.add(profileId);
            }

            @Override
            public void onProfileLookupFailed(String name, Exception exception) {
                throw new AssertionError(name, exception);
            }
        });
        assertEquals(List.of(id), found);
    }

    @Test
    public void singleNameLookupContinuesAfterAnEmptyResponse() {
        respond("/first/", 204, "");
        respond("/second/", 200, "{\"id\":\"" + id + "\",\"name\":\"example\"}");
        var repo = new MultiYggdrasilGameProfileRepo(Proxy.NO_PROXY, List.of(source("first"), source("second")));
        assertEquals(id, repo.findProfileByName("example").orElseThrow().id());
    }

    @Test
    public void restrictsExternalKeysToTextures() throws GeneralSecurityException {
        var pair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var key = MinecraftServicesKeyInfo.parse(pair.getPublic().getEncoded());
        var session = new MultiYggdrasilMcSessionService(Proxy.NO_PROXY, ServicesKeySet.EMPTY, List.of(key), List.of());
        Signature signer = Signature.getInstance("SHA1withRSA");
        signer.initSign(pair.getPrivate());
        signer.update("example".getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getEncoder().encodeToString(signer.sign());
        assertEquals("example", session.getSecurePropertyValue(new Property("textures", "example", signature)));
        assertThrows(InsecurePublicKeyException.InvalidException.class,
            () -> session.getSecurePropertyValue(new Property("foo", "example", signature)));
    }

    @Test
    public void ordersSourcesAndKeepsPlayerCertificateKeysSeparate() throws AuthenticationException {
        var first = new OfficialYggdrasilSource("bar", host + "/bar", host, host, -1);
        var service = new MultiYggdrasilAuthService(MinecraftServicesDiscoveryService.createOffline(Proxy.NO_PROXY),
            List.of(source("foo"), first));
        AtomicInteger unused = respond("/foo/", 204, "");
        respond("/bar/session/minecraft/hasJoined", 200, "{\"id\":\"" + id + "\"}");
        ProfileResult result = service.createMinecraftSessionService().hasJoinedServer("example", "server", null);
        assertNotNull(result);
        assertEquals(id, result.profile().id());
        assertEquals(0, unused.get());
        assertTrue(service.getServicesKeySet().keys(ServicesKeyType.PROFILE_KEY).isEmpty());
        assertEquals(1, service.getServicesKeySet().keys(ServicesKeyType.PROFILE_PROPERTY).size());
    }

    @Test
    public void looksUpNamesUsingTheConfiguredSourceRoutes() {
        var skin = new BlessingSkinYggdrasilSource("bar", host + "/bar/", 1);
        var repo = new MultiYggdrasilGameProfileRepo(Proxy.NO_PROXY, List.of(source("foo"), skin));
        AtomicInteger missing = respond("/foo/users/profiles/minecraft/example", 204, "");
        respond("/bar/profiles/minecraft/example", 200, "{\"id\":\"" + id + "\",\"name\":\"Example\"}");
        assertEquals(id, repo.findProfileByName("example").orElseThrow().id());
        assertEquals(1, missing.get());
    }
}
