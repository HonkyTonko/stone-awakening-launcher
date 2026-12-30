package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.AppConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.Proxy;
import java.net.URI;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProxyConfigTest {

    private final String previousProxy = System.getProperty(AppConfig.PROP_PROXY);

    @AfterEach
    void restoreProxyProperty() {
        if (previousProxy == null) {
            System.clearProperty(AppConfig.PROP_PROXY);
        } else {
            System.setProperty(AppConfig.PROP_PROXY, previousProxy);
        }
    }

    @Test
    void loopbackHostsAreNeverProxied() {
        assertTrue(ProxyConfig.isLoopbackHost("localhost"));
        assertTrue(ProxyConfig.isLoopbackHost("LOCALHOST"));
        assertTrue(ProxyConfig.isLoopbackHost("app.localhost"));
        assertTrue(ProxyConfig.isLoopbackHost("127.0.0.1"));
        assertTrue(ProxyConfig.isLoopbackHost("127.12.34.56"));
        assertTrue(ProxyConfig.isLoopbackHost("::1"));
        assertTrue(ProxyConfig.isLoopbackHost("[::1]"));
        assertFalse(ProxyConfig.isLoopbackHost("128.0.0.1"));
        assertFalse(ProxyConfig.isLoopbackHost("github.com"));
        assertFalse(ProxyConfig.isLoopbackHost("127.example.com"));
        assertFalse(ProxyConfig.isLoopbackHost(""));

        System.setProperty(AppConfig.PROP_PROXY, "http://127.0.0.1:10809");
        assertTrue(ProxyConfig.resolve(URI.create("http://127.0.0.1:8080/api/login")).isEmpty());
        assertTrue(ProxyConfig.resolve(URI.create("http://localhost:8080/api/login")).isEmpty());
        assertTrue(ProxyConfig.resolve(URI.create("http://[::1]:8080/api/login")).isEmpty());
    }

    @Test
    void parsesProxyAddresses() {
        ProxyConfig.Endpoint bare = ProxyConfig.parseProxy("127.0.0.1:10809");
        assertNotNull(bare);
        assertEquals(Proxy.Type.HTTP, bare.type());
        assertEquals("127.0.0.1", bare.host());
        assertEquals(10809, bare.port());

        ProxyConfig.Endpoint http = ProxyConfig.parseProxy("http://proxy.local:3128");
        assertNotNull(http);
        assertEquals(Proxy.Type.HTTP, http.type());
        assertEquals("proxy.local", http.host());
        assertEquals(3128, http.port());

        assertEquals(80, ProxyConfig.parseProxy("http://proxy.local").port());
        assertEquals(443, ProxyConfig.parseProxy("https://proxy.local").port());

        ProxyConfig.Endpoint socks = ProxyConfig.parseProxy("socks5://127.0.0.1:1080");
        assertNotNull(socks);
        assertEquals(Proxy.Type.SOCKS, socks.type());
        assertEquals(1080, socks.port());

        assertNull(ProxyConfig.parseProxy(""));
        assertNull(ProxyConfig.parseProxy("   "));
        assertNull(ProxyConfig.parseProxy("ftp://host:21"));
        assertNull(ProxyConfig.parseProxy("http://:8080"));
        assertNull(ProxyConfig.parseProxy("not a proxy"));
    }

    @Test
    void noProxyPatternsBypassMatchingHosts() {
        assertTrue(ProxyConfig.isBypassedByNoProxy("example.com", 443, "example.com"));
        assertTrue(ProxyConfig.isBypassedByNoProxy("EXAMPLE.COM", 443, ".example.com"));
        assertTrue(ProxyConfig.isBypassedByNoProxy("api.example.com", 443, ".example.com"));
        assertTrue(ProxyConfig.isBypassedByNoProxy("anything.org", 443, "*"));
        assertTrue(ProxyConfig.isBypassedByNoProxy("example.com", 443, "foo.test, example.com"));
        assertTrue(ProxyConfig.isBypassedByNoProxy("example.com", 80, "example.com:80"));
        assertFalse(ProxyConfig.isBypassedByNoProxy("example.com", 443, "example.com:80"));
        assertFalse(ProxyConfig.isBypassedByNoProxy("notexample.com", 443, "example.com"));
        assertFalse(ProxyConfig.isBypassedByNoProxy("example.com", 443, ""));
        assertFalse(ProxyConfig.isBypassedByNoProxy("example.com", 443, null));
    }

    @Test
    void explicitProxyPropertyOverridesEnvironmentAndSystem() {
        System.setProperty(AppConfig.PROP_PROXY, "http://127.0.0.1:12345");
        Optional<ProxyConfig.Endpoint> endpoint = ProxyConfig.resolve(
                URI.create("https://stone-awakening-accounts.bluescreen120.workers.dev/api/login"));
        assertTrue(endpoint.isPresent());
        assertEquals(Proxy.Type.HTTP, endpoint.get().type());
        assertEquals("127.0.0.1", endpoint.get().host());
        assertEquals(12345, endpoint.get().port());

        System.setProperty(AppConfig.PROP_PROXY, "direct");
        assertTrue(ProxyConfig.resolve(
                URI.create("https://stone-awakening-accounts.bluescreen120.workers.dev/api/login")).isEmpty());

        System.setProperty(AppConfig.PROP_PROXY, "none");
        assertTrue(ProxyConfig.resolve(URI.create("https://raw.githubusercontent.com/a/b")).isEmpty());
    }
}
