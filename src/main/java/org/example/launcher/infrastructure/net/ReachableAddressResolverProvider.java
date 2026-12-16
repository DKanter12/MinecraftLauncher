package org.example.launcher.infrastructure.net;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolver.LookupPolicy;
import java.net.spi.InetAddressResolverProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.stream.Stream;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Системный резолвер DNS, который ставит реально работающие адреса хоста
 * первыми.
 *
 * <p>Проблема: у крупных CDN (например {@code maven.fabricmc.net}) несколько
 * A-записей, и часть из них может быть недоступна из конкретной сети (DPI по
 * SNI, блокировка подсети). {@code HttpClient} пробует только первый адрес из
 * результата резолвера, и весь запрос падает по таймауту, хотя соседний адрес
 * того же хоста отвечает мгновенно. Из-за этого не скачивался fabric-loader
 * и импортированные Fabric-сборки не запускались.</p>
 *
 * <p>Резолвер параллельно проверяет каждый адрес коротким TLS-рукопожатием
 * (на порт 443 с SNI запрошенного хоста) и возвращает сначала отвечающие.
 * Результат кэшируется. Если проверка не удалась — порядок остаётся
 * исходным, так что хуже стандартного поведения не становится.</p>
 */
public final class ReachableAddressResolverProvider
        extends InetAddressResolverProvider {

    private static final int PROBE_PORT = 443;
    private static final int PROBE_TIMEOUT_MILLIS = 600;
    private static final long PROBE_DEADLINE_NANOS = 1_300_000_000L;
    private static final long CACHE_TTL_NANOS = 10L * 60L * 1_000_000_000L;
    private static final int CACHE_LIMIT = 256;

    private static final Map<String, CacheEntry> CACHE = new ConcurrentHashMap<>();

    private record CacheEntry(List<InetAddress> addresses, long expiresAt) {
    }

    @Override
    public InetAddressResolver get(Configuration configuration) {
        InetAddressResolver builtin = configuration.builtinResolver();
        return new InetAddressResolver() {
            @Override
            public Stream<InetAddress> lookupByName(String host, LookupPolicy policy)
                    throws UnknownHostException {
                List<InetAddress> resolved = builtin.lookupByName(host, policy).toList();
                if (resolved.size() <= 1) {
                    return resolved.stream();
                }
                return orderReachable(host, resolved).stream();
            }

            @Override
            public String lookupByAddress(byte[] addr) throws UnknownHostException {
                return builtin.lookupByAddress(addr);
            }
        };
    }

    @Override
    public String name() {
        return "mdd-reachable-address-resolver";
    }

    private static List<InetAddress> orderReachable(String host,
                                                    List<InetAddress> addresses) {
        String key = host.toLowerCase(java.util.Locale.ROOT);
        long now = System.nanoTime();
        CacheEntry cached = CACHE.get(key);
        if (cached != null && now < cached.expiresAt()
                && cached.addresses().size() == addresses.size()) {
            return cached.addresses();
        }

        int count = addresses.size();
        AtomicIntegerArray reachable = new AtomicIntegerArray(count);
        Thread[] probes = new Thread[count];
        for (int i = 0; i < count; i++) {
            final int index = i;
            final InetAddress address = addresses.get(i);
            Thread probe = new Thread(() -> {
                if (tlsReachable(host, address)) {
                    reachable.set(index, 1);
                }
            }, "mdd-dns-probe-" + index);
            probe.setDaemon(true);
            probes[i] = probe;
            probe.start();
        }

        long deadline = now + PROBE_DEADLINE_NANOS;
        for (Thread probe : probes) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                break;
            }
            try {
                probe.join(Math.max(1L, remaining / 1_000_000L));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        List<InetAddress> ordered = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            if (reachable.get(i) == 1) {
                ordered.add(addresses.get(i));
            }
        }
        if (ordered.isEmpty()) {
            return addresses;
        }
        for (int i = 0; i < count; i++) {
            if (reachable.get(i) == 0) {
                ordered.add(addresses.get(i));
            }
        }
        if (CACHE.size() >= CACHE_LIMIT) {
            CACHE.clear();
        }
        CACHE.put(key, new CacheEntry(List.copyOf(ordered),
                System.nanoTime() + CACHE_TTL_NANOS));
        return ordered;
    }

    /**
     * Полное TLS-рукопожатие с конкретным IP-адресом и SNI нужного хоста:
     * TCP-connect для определения недоступности мало — DPI может пропускать
     * соединение и обрывать именно TLS-рукопожатие.
     */
    private static boolean tlsReachable(String host, InetAddress address) {
        try (SSLSocket socket = (SSLSocket) SSLSocketFactory.getDefault()
                .createSocket()) {
            socket.connect(new InetSocketAddress(address, PROBE_PORT),
                    PROBE_TIMEOUT_MILLIS);
            socket.setSoTimeout(PROBE_TIMEOUT_MILLIS);
            SSLParameters parameters = socket.getSSLParameters();
            parameters.setServerNames(List.of(new SNIHostName(host)));
            parameters.setEndpointIdentificationAlgorithm("HTTPS");
            socket.setSSLParameters(parameters);
            socket.startHandshake();
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
