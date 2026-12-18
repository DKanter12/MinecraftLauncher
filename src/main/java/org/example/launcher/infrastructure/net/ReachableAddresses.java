package org.example.launcher.infrastructure.net;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicIntegerArray;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * Упорядочивает адреса хоста так, чтобы первыми шли реально доступные.
 *
 * <p>Проблема: у крупных CDN (например {@code maven.fabricmc.net}) несколько
 * A-записей, и часть из них может быть недоступна из конкретной сети (DPI по
 * SNI, блокировка подсети). Стандартный клиент пробует только первый адрес и
 * падает по таймауту, хотя соседний адрес того же хоста отвечает мгновенно.
 * Из-за этого не скачивался fabric-loader и импортированные Fabric-сборки
 * не запускались.</p>
 *
 * <p>Резолвер параллельно проверяет каждый адрес коротким TLS-рукопожатием
 * (на порт 443 с SNI запрошенного хоста) или TCP-соединением и возвращает
 * сначала отвечающие. Результат кэшируется. Если проверка не удалась —
 * порядок остаётся исходным.</p>
 */
public final class ReachableAddresses {

    private static final int PROBE_CONNECT_TIMEOUT_MILLIS = 800;
    private static final int PROBE_READ_TIMEOUT_MILLIS = 900;
    private static final long PROBE_DEADLINE_NANOS = 2_500_000_000L;
    private static final long CACHE_TTL_NANOS = 10L * 60L * 1_000_000_000L;
    private static final int CACHE_LIMIT = 256;

    private static final Map<String, CacheEntry> CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Object> LOCKS = new ConcurrentHashMap<>();

    private record CacheEntry(List<InetAddress> addresses, long expiresAt) {
    }

    private ReachableAddresses() {
    }

    /**
     * Возвращает адреса хоста, ставя доступные первыми. Если у хоста один
     * адрес или проверка не удалась — обычный порядок DNS.
     */
    public static List<InetAddress> resolve(String host, int port, boolean tls)
            throws UnknownHostException {
        List<InetAddress> addresses = List.of(InetAddress.getAllByName(host));
        if (addresses.size() <= 1) {
            return addresses;
        }
        return orderReachable(host, port, tls, addresses);
    }

    private static List<InetAddress> orderReachable(String host, int port,
                                                    boolean tls,
                                                    List<InetAddress> addresses) {
        String key = (host + "|" + port + "|" + (tls ? "tls" : "tcp"))
                .toLowerCase(Locale.ROOT);
        Object lock = LOCKS.computeIfAbsent(key, ignored -> new Object());
        synchronized (lock) {
            long now = System.nanoTime();
            CacheEntry cached = CACHE.get(key);
            if (cached != null && now < cached.expiresAt()
                    && cached.addresses().size() == addresses.size()
                    && addresses.containsAll(cached.addresses())) {
                return cached.addresses();
            }

            int count = addresses.size();
            AtomicIntegerArray reachable = new AtomicIntegerArray(count);
            Thread[] probes = new Thread[count];
            for (int i = 0; i < count; i++) {
                final int index = i;
                final InetAddress address = addresses.get(i);
                Thread probe = new Thread(() -> {
                    if (probeAddress(host, address, port, tls)) {
                        reachable.set(index, 1);
                    }
                }, "mdd-address-probe-" + port);
                probe.setDaemon(true);
                probes[i] = probe;
                probe.start();
            }

            long deadline = System.nanoTime() + PROBE_DEADLINE_NANOS;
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
    }

    /**
     * Проверяет конкретный адрес. Для TLS выполняется полное рукопожатие с
     * SNI нужного хоста: TCP-connect недостаточно, так как DPI может
     * пропускать соединение и обрывать именно TLS.
     */
    private static boolean probeAddress(String host, InetAddress address,
                                        int port, boolean tls) {
        if (tls) {
            try (SSLSocket socket = (SSLSocket) SSLSocketFactory.getDefault()
                    .createSocket()) {
                socket.connect(new InetSocketAddress(address, port),
                        PROBE_CONNECT_TIMEOUT_MILLIS);
                socket.setSoTimeout(PROBE_READ_TIMEOUT_MILLIS);
                SSLParameters parameters = socket.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                try {
                    parameters.setServerNames(
                            List.of(new SNIHostName(host)));
                } catch (IllegalArgumentException ignored) {
                    // IP-литерал или нестандартное имя — SNI не задаём
                }
                socket.setSSLParameters(parameters);
                socket.startHandshake();
                return true;
            } catch (IOException | RuntimeException e) {
                return false;
            }
        }
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(address, port),
                    PROBE_CONNECT_TIMEOUT_MILLIS);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
