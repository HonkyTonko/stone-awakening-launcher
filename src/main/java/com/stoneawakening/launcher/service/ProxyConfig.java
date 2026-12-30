package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.AppConfig;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Определение HTTP-прокси для исходящих запросов лаунчера.
 *
 * <p>Порядок поиска:</p>
 * <ol>
 *   <li>системное свойство {@code stoneawakening.proxy} — адрес прокси или {@code direct};</li>
 *   <li>переменные окружения {@code HTTPS_PROXY}/{@code HTTP_PROXY}/{@code ALL_PROXY}
 *       с учётом {@code NO_PROXY};</li>
 *   <li>системный прокси ОС (Windows: «Параметры прокси» / Internet Settings — например,
 *       Happ в режиме системного прокси; macOS: системные настройки сети).</li>
 * </ol>
 *
 * <p>Локальные адреса ({@code localhost}, {@code 127.0.0.0/8}, {@code ::1}) всегда идут напрямую.</p>
 */
final class ProxyConfig {

    record Endpoint(Proxy.Type type, String host, int port) {
        Proxy toProxy() {
            return new Proxy(type, InetSocketAddress.createUnresolved(host, port));
        }

        String key() {
            return type.name() + "://" + host + ":" + port;
        }
    }

    private ProxyConfig() {
    }

    /**
     * Включает чтение системного прокси ОС через {@link ProxySelector#getDefault()}.
     * Должно вызываться до создания первого {@code HttpClient} / обращения к {@code ProxySelector}.
     */
    static void enableSystemProxies() {
        if (System.getProperty("java.net.useSystemProxies") == null) {
            System.setProperty("java.net.useSystemProxies", "true");
        }
    }

    static Optional<Endpoint> resolve(URI uri) {
        if (uri == null || uri.getHost() == null || uri.getHost().isBlank()
                || isLoopbackHost(uri.getHost())) {
            return Optional.empty();
        }
        String override = trimToNull(System.getProperty(AppConfig.PROP_PROXY));
        if (override != null) {
            if (isDirectValue(override)) {
                return Optional.empty();
            }
            Endpoint endpoint = parseProxy(override);
            if (endpoint != null) {
                return Optional.of(endpoint);
            }
        }
        String noProxy = AppConfig.firstNonBlank(
                System.getenv("NO_PROXY"), System.getenv("no_proxy"));
        if (isBypassedByNoProxy(uri.getHost(), effectivePort(uri), noProxy)) {
            return Optional.empty();
        }
        String envProxy = proxyFromEnvironment(uri.getScheme());
        if (envProxy != null) {
            Endpoint endpoint = parseProxy(envProxy);
            if (endpoint != null) {
                return Optional.of(endpoint);
            }
        }
        return systemProxy(uri);
    }

    /** Разбирает адрес прокси вида {@code host:port}, {@code http://host:port}, {@code socks5://...}. */
    static Endpoint parseProxy(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (!value.contains("://")) {
            value = "http://" + value;
        }
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            Proxy.Type type;
            int defaultPort;
            switch (scheme) {
                case "http", "https" -> {
                    type = Proxy.Type.HTTP;
                    defaultPort = scheme.equals("https") ? 443 : 80;
                }
                case "socks", "socks4", "socks4a", "socks5", "socks5h" -> {
                    type = Proxy.Type.SOCKS;
                    defaultPort = 1080;
                }
                default -> {
                    return null;
                }
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return null;
            }
            int port = uri.getPort() > 0 ? uri.getPort() : defaultPort;
            if (port < 1 || port > 65535) {
                return null;
            }
            return new Endpoint(type, host, port);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static boolean isDirectValue(String raw) {
        if (raw == null) {
            return false;
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        return value.equals("direct") || value.equals("none") || value.equals("off")
                || value.equals("no") || value.equals("0") || value.equals("false");
    }

    static boolean isLoopbackHost(String host) {
        if (host == null) {
            return false;
        }
        String h = stripBrackets(host.trim());
        String lower = h.toLowerCase(Locale.ROOT);
        if (lower.equals("localhost") || lower.endsWith(".localhost")) {
            return true;
        }
        if (lower.equals("::1") || lower.equals("0:0:0:0:0:0:0:1")
                || lower.startsWith("::ffff:127.")) {
            return true;
        }
        String[] parts = h.split("\\.", -1);
        if (parts.length == 4) {
            int[] numbers = new int[4];
            for (int i = 0; i < 4; i++) {
                if (parts[i].isEmpty() || !parts[i].chars().allMatch(Character::isDigit)) {
                    return false;
                }
                try {
                    numbers[i] = Integer.parseInt(parts[i]);
                } catch (NumberFormatException e) {
                    return false;
                }
                if (numbers[i] < 0 || numbers[i] > 255) {
                    return false;
                }
            }
            return numbers[0] == 127;
        }
        return false;
    }

    /** Проверяет, попадает ли хост/порт под список исключений NO_PROXY. */
    static boolean isBypassedByNoProxy(String host, int port, String noProxy) {
        if (host == null || noProxy == null || noProxy.isBlank()) {
            return false;
        }
        String target = stripBrackets(host.trim()).toLowerCase(Locale.ROOT);
        for (String rawEntry : noProxy.split("[,\\s]+")) {
            String entry = rawEntry.trim();
            if (entry.isEmpty()) {
                continue;
            }
            if (entry.equals("*")) {
                return true;
            }
            entry = entry.toLowerCase(Locale.ROOT);
            int schemeAt = entry.indexOf("://");
            if (schemeAt >= 0) {
                entry = entry.substring(schemeAt + 3);
            }
            int slashAt = entry.indexOf('/');
            if (slashAt >= 0) {
                entry = entry.substring(0, slashAt);
            }
            int entryPort = -1;
            String entryHost = entry;
            if (entry.startsWith("[")) {
                int close = entry.indexOf(']');
                if (close > 0) {
                    entryHost = entry.substring(1, close);
                    if (close + 1 < entry.length() && entry.charAt(close + 1) == ':') {
                        entryPort = parsePort(entry.substring(close + 2));
                    }
                }
            } else {
                int colon = entry.lastIndexOf(':');
                if (colon > 0 && entry.indexOf(':') == colon) {
                    int parsed = parsePort(entry.substring(colon + 1));
                    if (parsed > 0) {
                        entryPort = parsed;
                        entryHost = entry.substring(0, colon);
                    }
                }
            }
            if (entryHost.startsWith(".")) {
                entryHost = entryHost.substring(1);
            }
            if (entryHost.isEmpty()) {
                continue;
            }
            boolean hostMatches = target.equals(entryHost) || target.endsWith("." + entryHost);
            if (!hostMatches) {
                continue;
            }
            if (entryPort > 0 && port > 0 && entryPort != port) {
                continue;
            }
            return true;
        }
        return false;
    }

    private static String proxyFromEnvironment(String scheme) {
        String https = AppConfig.firstNonBlank(System.getenv("HTTPS_PROXY"), System.getenv("https_proxy"));
        String http = AppConfig.firstNonBlank(System.getenv("HTTP_PROXY"), System.getenv("http_proxy"));
        String all = AppConfig.firstNonBlank(System.getenv("ALL_PROXY"), System.getenv("all_proxy"));
        if ("https".equalsIgnoreCase(scheme)) {
            return firstNonBlank(https, all);
        }
        return firstNonBlank(http, all);
    }

    private static Optional<Endpoint> systemProxy(URI uri) {
        enableSystemProxies();
        try {
            ProxySelector selector = ProxySelector.getDefault();
            if (selector == null) {
                return Optional.empty();
            }
            List<Proxy> proxies = selector.select(uri);
            if (proxies == null) {
                return Optional.empty();
            }
            for (Proxy proxy : proxies) {
                if (proxy == null) {
                    continue;
                }
                if (proxy.type() == Proxy.Type.DIRECT) {
                    return Optional.empty();
                }
                if (proxy.address() instanceof InetSocketAddress address) {
                    String host = address.getHostString();
                    int port = address.getPort();
                    if (host != null && !host.isBlank() && port > 0) {
                        return Optional.of(new Endpoint(proxy.type(), host, port));
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // не удалось определить системный прокси — работаем напрямую
        }
        return Optional.empty();
    }

    private static int effectivePort(URI uri) {
        if (uri.getPort() > 0) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static int parsePort(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String stripBrackets(String host) {
        if (host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    private static String firstNonBlank(String first, String second) {
        if (first != null && !first.isBlank()) {
            return first.trim();
        }
        if (second != null && !second.isBlank()) {
            return second.trim();
        }
        return null;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
