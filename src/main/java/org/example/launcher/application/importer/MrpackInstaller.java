package org.example.launcher.application.importer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

import org.example.launcher.infrastructure.download.DownloadResult;
import org.example.launcher.infrastructure.download.DownloadTask;
import org.example.launcher.infrastructure.download.InstallationProgress;
import org.example.launcher.infrastructure.download.InstallationResult;
import org.example.launcher.infrastructure.http.UrlFetcher;

/**
 * Downloads the remote files referenced by {@code modrinth.index.json},
 * verifies the declared size and every provided checksum (SHA-1/SHA-512),
 * retries failed attempts/mirrors and reports partial failures. Existing files
 * with a matching checksum are skipped. Cancellation is checked between files
 * and download attempts.
 */
final class MrpackInstaller {

    private static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(5);
    private static final int MAX_ROUNDS = 3;

    private final UrlFetcher fetcher;

    MrpackInstaller(UrlFetcher fetcher) {
        this.fetcher = Objects.requireNonNull(fetcher, "fetcher");
    }

    void install(Path gameDir, MrpackManifest manifest, ImportAccumulator acc,
                 ImportProgressListener progress, InstallationProgress installProgress,
                 BooleanSupplier cancelled) {
        Objects.requireNonNull(gameDir, "gameDir");
        Objects.requireNonNull(manifest, "manifest");
        Objects.requireNonNull(acc, "acc");
        ImportProgressListener listener =
                progress == null ? ImportProgressListener.NONE : progress;
        InstallationProgress sink = installProgress == null
                ? InstallationProgress.NONE : installProgress;
        BooleanSupplier stop = cancelled == null ? () -> false : cancelled;
        List<MrpackManifest.RemoteFile> files = manifest.requiredFiles();

        long totalBytes = 0;
        for (MrpackManifest.RemoteFile file : files) {
            totalBytes += Math.max(0, file.fileSize());
        }
        sink.onStart(files.size(), totalBytes);

        int downloadedLocal = 0;
        int skippedLocal = 0;
        int failedLocal = 0;
        long bytesLocal = 0;
        int index = 0;
        try {
            for (MrpackManifest.RemoteFile file : files) {
                if (stop.getAsBoolean()) {
                    throw new ImportCancelledException();
                }
                String path = file.path();
                Path rawTarget = gameDir.resolve(path).normalize();
                String taskUrl = file.downloads().isEmpty()
                        ? "import:" + path : file.downloads().get(0);
                DownloadTask task = new DownloadTask(taskUrl, rawTarget,
                        file.sha1().isBlank() ? null : file.sha1(),
                        file.fileSize(), ImportPaths.categoryOf(path), path);
                sink.onFileStart(index, task);
                listener.onDetail(LangHelper.tr("import.detail.downloading", path));

                Path target;
                try {
                    target = ImportPaths.safeResolve(gameDir, path);
                } catch (IOException | RuntimeException e) {
                    acc.failed++;
                    failedLocal++;
                    String message = LangHelper.tr("import.error.unsafe_path", path);
                    acc.addIssue(ImportIssue.critical(path, message));
                    sink.onFileComplete(index,
                            DownloadResult.failed(task, message, 0));
                    index++;
                    continue;
                }

                if (matchesExisting(target, file)) {
                    acc.skipped++;
                    skippedLocal++;
                    long size = ImportPaths.sizeOf(target);
                    acc.metrics.add(path, size);
                    sink.onFileComplete(index, DownloadResult.skipped(task));
                    index++;
                    continue;
                }

                IOException lastError = null;
                int attempts = 0;
                boolean ok = false;
                long downloadedBytes = 0;
                for (int round = 0; round < MAX_ROUNDS && !ok; round++) {
                    for (String url : file.downloads()) {
                        if (stop.getAsBoolean()) {
                            throw new ImportCancelledException();
                        }
                        attempts++;
                        try {
                            Path parent = target.getParent();
                            if (parent != null) {
                                Files.createDirectories(parent);
                            }
                            fetcher.download(url, target, DOWNLOAD_TIMEOUT,
                                    (downloaded, total) -> { });
                            verifyFile(target, file);
                            downloadedBytes = Files.size(target);
                            ok = true;
                            break;
                        } catch (IOException | RuntimeException e) {
                            deleteQuietly(target);
                            Path part = target.resolveSibling(
                                    target.getFileName() + ".part");
                            deleteQuietly(part);
                            String reason = e.getMessage() == null
                                    ? e.getClass().getSimpleName()
                                    : e.getMessage();
                            lastError = e instanceof IOException io
                                    ? io : new IOException(reason, e);
                        }
                    }
                }

                if (ok) {
                    acc.downloaded++;
                    downloadedLocal++;
                    bytesLocal += downloadedBytes;
                    acc.metrics.add(path, downloadedBytes);
                    sink.onFileComplete(index, DownloadResult.downloaded(
                            task, downloadedBytes, attempts));
                } else {
                    acc.failed++;
                    failedLocal++;
                    String reason = lastError == null
                            ? "no download URL"
                            : (lastError.getMessage() == null
                                    ? lastError.getClass().getSimpleName()
                                    : lastError.getMessage());
                    String message = LangHelper.tr("import.error.download_file",
                            path, attempts, reason);
                    if (ImportPaths.isCorePath(path)) {
                        acc.addIssue(ImportIssue.critical(path, message));
                    } else {
                        acc.addIssue(ImportIssue.warning(path, message));
                    }
                    sink.onFileComplete(index, DownloadResult.failed(
                            task, message, attempts));
                }
                index++;
            }
            sink.onComplete(new InstallationResult(files.size(), downloadedLocal,
                    skippedLocal, failedLocal, bytesLocal, List.of()));
        } catch (ImportCancelledException e) {
            sink.onComplete(new InstallationResult(files.size(), downloadedLocal,
                    skippedLocal, failedLocal, bytesLocal, List.of()));
            throw e;
        }
    }

    private static boolean matchesExisting(Path target,
                                           MrpackManifest.RemoteFile file) {
        if (!Files.isRegularFile(target) || Files.isSymbolicLink(target)) {
            return false;
        }
        try {
            verifyFile(target, file);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static void verifyFile(Path target, MrpackManifest.RemoteFile file)
            throws IOException {
        if (!Files.isRegularFile(target) || Files.isSymbolicLink(target)) {
            throw new IOException("Downloaded file is missing");
        }
        long size = Files.size(target);
        if (file.fileSize() > 0 && size != file.fileSize()) {
            throw new IOException("Size mismatch (expected " + file.fileSize()
                    + ", got " + size + ")");
        }
        if (!file.sha1().isBlank()) {
            String actual = ImportPaths.digest(target, "SHA-1");
            if (!actual.equalsIgnoreCase(file.sha1())) {
                throw new IOException("SHA-1 mismatch");
            }
        }
        if (!file.sha512().isBlank()) {
            String actual = ImportPaths.digest(target, "SHA-512");
            if (!actual.equalsIgnoreCase(file.sha512())) {
                throw new IOException("SHA-512 mismatch");
            }
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // leftover temporary/target file is harmless and retried next time
        }
    }
}
