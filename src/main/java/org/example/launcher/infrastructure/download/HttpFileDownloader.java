package org.example.launcher.infrastructure.download;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Objects;

import org.example.launcher.infrastructure.http.ResilientHttp;

/**
 * Скачивает файлы по URL во временный {@code .part} и атомарно переносит
 * готовый файл на место. Использует {@link ResilientHttp}, который перебирает
 * все адреса хоста (сначала доступные), поэтому блокировка одного CDN-адреса
 * не ломает загрузку библиотек Fabric.
 */
public class HttpFileDownloader implements FileDownloader {

    private static final String TEMP_SUFFIX = ".part";
    private static final Duration DEFAULT_TIMEOUT = Duration.ofMinutes(5);

    private final Duration requestTimeout;

    public HttpFileDownloader() {
        this(DEFAULT_TIMEOUT);
    }

    public HttpFileDownloader(HttpClient ignored) {
        this(ignored, DEFAULT_TIMEOUT);
    }

    public HttpFileDownloader(HttpClient ignored, Duration requestTimeout) {
        this(requestTimeout);
    }

    private HttpFileDownloader(Duration requestTimeout) {
        this.requestTimeout = Objects.requireNonNull(requestTimeout);
    }

    @Override
    public long download(String url, Path targetPath) throws IOException {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(targetPath, "targetPath");

        Path parent = targetPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path tempFile = targetPath.resolveSibling(
                targetPath.getFileName() + TEMP_SUFFIX);

        try {
            URI uri;
            try {
                uri = URI.create(url);
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid URL: " + url, e);
            }
            long size = ResilientHttp.download(uri, tempFile,
                    requestTimeout);
            Files.move(tempFile, targetPath,
                    StandardCopyOption.REPLACE_EXISTING);
            return size;
        } catch (IOException e) {
            deleteQuietly(tempFile);
            throw e;
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }
}
