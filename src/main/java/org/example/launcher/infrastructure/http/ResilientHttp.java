package org.example.launcher.infrastructure.http;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

import org.example.launcher.infrastructure.net.ReachableAddresses;

/**
 * Небольшой HTTP/HTTPS-клиент для GET-запросов и скачивания файлов,
 * совместимый с Java 17.
 *
 * <p>В отличие от стандартного {@code HttpClient} и {@code URLConnection}
 * перебирает все адреса хоста в порядке, который вернул
 * {@link ReachableAddresses}: сначала доступные, потом остальные. Поэтому
 * блокировка одного из CDN-адресов (например {@code maven.fabricmc.net})
 * больше не ломает скачивание библиотек и метаданных Fabric.</p>
 *
 * <p>Поддерживает HTTPS с проверкой имени сервера, редиректы, chunked и
 * Content-Length.</p>
 */
public final class ResilientHttp {

    private static final int MAX_REDIRECTS = 8;
    private static final int BUFFER_SIZE = 65536;
    private static final int MAX_LINE_LENGTH = 16384;
    private static final int MAX_HEADERS = 200;
    private static final String USER_AGENT = "MDDLauncher/1.0";

    private ResilientHttp() {
    }

    /** Ответ на GET-запрос с телом в памяти. */
    public static final class Response {
        private final int statusCode;
        private final Map<String, String> headers;
        private final byte[] body;

        private Response(int statusCode, Map<String, String> headers,
                         byte[] body) {
            this.statusCode = statusCode;
            this.headers = headers;
            this.body = body;
        }

        public int statusCode() {
            return statusCode;
        }

        public Map<String, String> headers() {
            return headers;
        }

        public byte[] body() {
            return body;
        }
    }

    @FunctionalInterface
    private interface BodyHandler<T> {
        T handle(InputStream body, Map<String, String> headers)
                throws IOException;
    }

    private record ResponseHead(int statusCode, Map<String, String> headers) {
    }

    /** GET-запрос, тело ответа читается в память. */
    public static Response get(URI uri, Duration timeout) throws IOException {
        return fetch(uri, timeout, Map.of(), (body, headers) -> {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copyBody(body, headers, out);
            return new Response(200, Map.copyOf(headers), out.toByteArray());
        });
    }

    /** GET-запрос, тело ответа возвращается строкой UTF-8. */
    public static String getString(URI uri, Duration timeout)
            throws IOException {
        return new String(get(uri, timeout).body(),
                StandardCharsets.UTF_8);
    }

    /**
     * Скачивает файл в {@code target}. Если при чтении произошёл сбой и
     * остались другие адреса хоста, попытка повторяется с начала файла.
     *
     * @return число записанных байт
     */
    public static long download(URI uri, Path target, Duration timeout)
            throws IOException {
        return fetch(uri, timeout, Map.of(), (body, headers) -> {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (OutputStream out = Files.newOutputStream(target,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE)) {
                return copyBody(body, headers, out);
            }
        });
    }

    private static <T> T fetch(URI original, Duration timeout,
                               Map<String, String> extraHeaders,
                               BodyHandler<T> handler) throws IOException {
        URI uri = original;
        for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
            String scheme = uri.getScheme() == null ? ""
                    : uri.getScheme().toLowerCase(Locale.ROOT);
            boolean tls = scheme.equals("https");
            if (!tls && !scheme.equals("http")) {
                throw new IOException("Unsupported URL scheme: " + uri);
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                throw new IOException("URL has no host: " + uri);
            }
            int port = uri.getPort() != -1 ? uri.getPort()
                    : (tls ? 443 : 80);

            List<InetAddress> addresses =
                    ReachableAddresses.resolve(host, port, tls);
            IOException last = null;
            URI redirectTo = null;
            for (InetAddress address : addresses) {
                try (Socket socket = openSocket(host, port, tls, address,
                        timeout);
                     BufferedInputStream in = new BufferedInputStream(
                             socket.getInputStream(), BUFFER_SIZE)) {
                    OutputStream out = socket.getOutputStream();
                    writeRequest(out, uri, host, port, scheme, extraHeaders);
                    out.flush();

                    ResponseHead head = readHead(in, uri);
                    if (isRedirect(head.statusCode())) {
                        String location = head.headers().get("location");
                        if (location == null || location.isBlank()) {
                            throw new IOException("HTTP " + head.statusCode()
                                    + " redirect without Location: " + uri);
                        }
                        try {
                            redirectTo = uri.resolve(location.trim());
                        } catch (IllegalArgumentException e) {
                            throw new IOException("Invalid redirect Location '"
                                    + location + "' from " + uri, e);
                        }
                        break;
                    }
                    if (head.statusCode() != 200) {
                        throw new IOException("HTTP " + head.statusCode()
                                + " for " + uri);
                    }
                    return handler.handle(in, head.headers());
                } catch (IOException e) {
                    last = e;
                }
            }
            if (redirectTo != null) {
                uri = redirectTo;
                continue;
            }
            throw new IOException("Failed to fetch " + uri
                    + (last != null && last.getMessage() != null
                    ? ": " + last.getMessage() : ""), last);
        }
        throw new IOException("Too many redirects for " + original);
    }

    private static Socket openSocket(String host, int port, boolean tls,
                                     InetAddress address, Duration timeout)
            throws IOException {
        long timeoutMillis = Math.max(1L, timeout.toMillis());
        int connectTimeout = (int) Math.min(10_000L, timeoutMillis);
        int handshakeTimeout = (int) Math.min(8_000L, timeoutMillis);
        int readTimeout = (int) Math.min(30_000L, timeoutMillis);
        Socket plain = new Socket();
        try {
            plain.connect(new InetSocketAddress(address, port),
                    connectTimeout);
            plain.setSoTimeout(tls ? handshakeTimeout : readTimeout);
            if (!tls) {
                return plain;
            }
            SSLSocket ssl = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory
                    .getDefault()).createSocket(plain, host, port, true);
            SSLParameters parameters = ssl.getSSLParameters();
            parameters.setEndpointIdentificationAlgorithm("HTTPS");
            try {
                parameters.setServerNames(List.of(new SNIHostName(host)));
            } catch (IllegalArgumentException ignored) {
                // IP-литерал или нестандартное имя — SNI не задаём
            }
            ssl.setSSLParameters(parameters);
            ssl.setSoTimeout(readTimeout);
            ssl.startHandshake();
            return ssl;
        } catch (IOException | RuntimeException e) {
            try {
                plain.close();
            } catch (IOException ignored) {
            }
            if (e instanceof IOException io) {
                throw io;
            }
            throw new IOException(e);
        }
    }

    private static void writeRequest(OutputStream out, URI uri, String host,
                                     int port, String scheme,
                                     Map<String, String> extraHeaders)
            throws IOException {
        String target = uri.getRawPath();
        if (target == null || target.isEmpty()) {
            target = "/";
        }
        String query = uri.getRawQuery();
        if (query != null) {
            target += "?" + query;
        }
        boolean defaultPort = (scheme.equals("https") && port == 443)
                || (scheme.equals("http") && port == 80);
        String hostHeader = host;
        if (hostHeader.contains(":") && !hostHeader.startsWith("[")) {
            hostHeader = "[" + hostHeader + "]";
        }
        if (!defaultPort) {
            hostHeader += ":" + port;
        }

        StringBuilder request = new StringBuilder();
        request.append("GET ").append(target).append(" HTTP/1.1\r\n");
        request.append("Host: ").append(hostHeader).append("\r\n");
        request.append("User-Agent: ").append(USER_AGENT).append("\r\n");
        request.append("Accept: */*\r\n");
        request.append("Accept-Encoding: identity\r\n");
        request.append("Connection: close\r\n");
        for (Map.Entry<String, String> header : extraHeaders.entrySet()) {
            String name = header.getKey();
            if (name == null || header.getValue() == null
                    || name.equalsIgnoreCase("Host")
                    || name.equalsIgnoreCase("Connection")
                    || name.equalsIgnoreCase("Content-Length")) {
                continue;
            }
            request.append(name).append(": ")
                    .append(header.getValue()).append("\r\n");
        }
        request.append("\r\n");
        out.write(request.toString()
                .getBytes(StandardCharsets.ISO_8859_1));
    }

    private static ResponseHead readHead(InputStream in, URI uri)
            throws IOException {
        while (true) {
            String statusLine = readLine(in);
            if (statusLine == null) {
                throw new EOFException("Connection closed before response: "
                        + uri);
            }
            String[] parts = statusLine.trim().split("\\s+", 3);
            if (parts.length < 2 || !parts[0].startsWith("HTTP/")) {
                throw new IOException("Invalid HTTP status line: "
                        + statusLine);
            }
            int statusCode;
            try {
                statusCode = Integer.parseInt(parts[1]);
            } catch (NumberFormatException e) {
                throw new IOException("Invalid HTTP status code: "
                        + statusLine, e);
            }
            Map<String, String> headers = new HashMap<>();
            for (int i = 0; i < MAX_HEADERS; i++) {
                String line = readLine(in);
                if (line == null) {
                    throw new EOFException("Connection closed in headers: "
                            + uri);
                }
                if (line.isEmpty()) {
                    break;
                }
                int colon = line.indexOf(':');
                if (colon <= 0) {
                    continue;
                }
                String name = line.substring(0, colon).trim()
                        .toLowerCase(Locale.ROOT);
                String value = line.substring(colon + 1).trim();
                headers.put(name, value);
            }
            if (statusCode >= 100 && statusCode < 200) {
                // Промежуточный ответ (например, 100 Continue) — читаем дальше
                continue;
            }
            return new ResponseHead(statusCode, headers);
        }
    }

    private static boolean isRedirect(int statusCode) {
        return statusCode == 301 || statusCode == 302 || statusCode == 303
                || statusCode == 307 || statusCode == 308;
    }

    private static long copyBody(InputStream in, Map<String, String> headers,
                                 OutputStream out) throws IOException {
        String transferEncoding = headers.get("transfer-encoding");
        if (transferEncoding != null && transferEncoding
                .toLowerCase(Locale.ROOT).contains("chunked")) {
            return copyChunked(in, out);
        }
        String contentLength = headers.get("content-length");
        if (contentLength != null) {
            try {
                long expected = Long.parseLong(contentLength.trim());
                if (expected >= 0) {
                    return copyExactly(in, out, expected);
                }
            } catch (NumberFormatException ignored) {
                // Некорректный Content-Length — читаем до закрытия
            }
        }
        return copyUntilEof(in, out);
    }

    private static long copyExactly(InputStream in, OutputStream out,
                                    long length) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long remaining = length;
        long total = 0;
        while (remaining > 0) {
            int read = in.read(buffer, 0,
                    (int) Math.min(buffer.length, remaining));
            if (read == -1) {
                throw new EOFException("Unexpected end of HTTP body: read "
                        + total + " of " + length + " bytes");
            }
            out.write(buffer, 0, read);
            remaining -= read;
            total += read;
        }
        return total;
    }

    private static long copyUntilEof(InputStream in, OutputStream out)
            throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            total += read;
        }
        return total;
    }

    private static long copyChunked(InputStream in, OutputStream out)
            throws IOException {
        long total = 0;
        while (true) {
            String sizeLine = readLine(in);
            if (sizeLine == null) {
                throw new EOFException("Unexpected end of chunked response");
            }
            int semicolon = sizeLine.indexOf(';');
            String sizeText = (semicolon >= 0
                    ? sizeLine.substring(0, semicolon) : sizeLine).trim();
            long chunkSize;
            try {
                chunkSize = Long.parseLong(sizeText, 16);
            } catch (NumberFormatException e) {
                throw new IOException("Invalid chunk size: " + sizeLine, e);
            }
            if (chunkSize == 0) {
                while (true) {
                    String trailer = readLine(in);
                    if (trailer == null || trailer.isEmpty()) {
                        break;
                    }
                }
                return total;
            }
            total += copyExactly(in, out, chunkSize);
            String terminator = readLine(in);
            if (terminator == null || !terminator.isEmpty()) {
                throw new IOException("Malformed chunked response");
            }
        }
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        int b;
        while ((b = in.read()) != -1) {
            if (b == '\n') {
                int length = line.length();
                if (length > 0 && line.charAt(length - 1) == '\r') {
                    line.setLength(length - 1);
                }
                return line.toString();
            }
            if (line.length() >= MAX_LINE_LENGTH) {
                throw new IOException("HTTP header line too long");
            }
            line.append((char) (b & 0xFF));
        }
        if (line.length() == 0) {
            return null;
        }
        int length = line.length();
        if (length > 0 && line.charAt(length - 1) == '\r') {
            line.setLength(length - 1);
        }
        return line.toString();
    }
}
