package org.example.launcher.application.importer;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;

import org.example.launcher.infrastructure.download.DownloadResult;
import org.example.launcher.infrastructure.download.DownloadTask;
import org.example.launcher.infrastructure.download.InstallationProgress;
import org.example.launcher.infrastructure.download.InstallationResult;

/**
 * Copies a prepared instance/content tree into the freshly created game
 * directory. The source is only ever read; paths are validated against the
 * target, symlinks are skipped, launcher metadata/runtime directories are
 * filtered by {@link ImportPaths#isExcludedPath}. Per-file failures become
 * critical issues for core content (mods/configs/saves/options) and
 * non-critical warnings for optional/unknown files.
 */
final class InstanceFileCopier {

    private InstanceFileCopier() {
    }

    private record Entry(Path source, String relative, long size) {
    }

    static void copyTree(Path sourceRoot, Path targetRoot,
                         Set<String> excludedTopLevel,
                         ImportAccumulator acc,
                         ImportProgressListener progress,
                         InstallationProgress installProgress,
                         BooleanSupplier cancelled) throws IOException {
        Objects.requireNonNull(sourceRoot, "sourceRoot");
        Objects.requireNonNull(targetRoot, "targetRoot");
        Objects.requireNonNull(acc, "acc");
        ImportProgressListener listener =
                progress == null ? ImportProgressListener.NONE : progress;
        InstallationProgress sink =
                installProgress == null ? InstallationProgress.NONE : installProgress;
        BooleanSupplier stop = cancelled == null ? () -> false : cancelled;

        Path src = sourceRoot.toAbsolutePath().normalize();
        Path dst = targetRoot.toAbsolutePath().normalize();
        if (!Files.isDirectory(src)) {
            throw new ImportException("Content folder not found: " + sourceRoot);
        }
        if (dst.startsWith(src) || src.startsWith(dst)) {
            throw new ImportException("Source and target folders overlap: "
                    + src + " / " + dst);
        }
        Files.createDirectories(dst);

        List<Entry> plan = new ArrayList<>();
        Files.walkFileTree(src, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir,
                                                     BasicFileAttributes attrs) {
                if (dir.equals(src)) {
                    return FileVisitResult.CONTINUE;
                }
                if (attrs.isSymbolicLink() || Files.isSymbolicLink(dir)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                String rel = relative(src, dir);
                if (ImportPaths.isExcludedPath(rel, excludedTopLevel)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file,
                                             BasicFileAttributes attrs) {
                String rel = relative(src, file);
                if (attrs.isSymbolicLink() || Files.isSymbolicLink(file)) {
                    acc.skipped++;
                    acc.addIssueOnce(ImportIssue.warning(rel,
                            LangHelper.tr("import.warn.symlink_skipped", rel)));
                    return FileVisitResult.CONTINUE;
                }
                if (!attrs.isRegularFile()) {
                    return FileVisitResult.CONTINUE;
                }
                if (ImportPaths.isExcludedPath(rel, excludedTopLevel)) {
                    return FileVisitResult.CONTINUE;
                }
                plan.add(new Entry(file, rel, Math.max(0, attrs.size())));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) {
                String rel = relative(src, file);
                acc.addIssueOnce(ImportIssue.warning(rel,
                        LangHelper.tr("import.warn.scan_failed", rel)));
                return FileVisitResult.CONTINUE;
            }
        });

        long totalBytes = 0;
        for (Entry entry : plan) {
            totalBytes += entry.size();
        }
        sink.onStart(plan.size(), totalBytes);

        int copiedLocal = 0;
        int failedLocal = 0;
        long bytesLocal = 0;
        int index = 0;
        try {
            for (Entry entry : plan) {
                if (stop.getAsBoolean()) {
                    throw new ImportCancelledException();
                }
                DownloadTask task = new DownloadTask("import:" + entry.relative,
                        dst.resolve(entry.relative), null, entry.size,
                        ImportPaths.categoryOf(entry.relative), entry.relative);
                sink.onFileStart(index, task);
                listener.onDetail(LangHelper.tr("import.detail.copying",
                        entry.relative));
                try {
                    Path target = ImportPaths.safeResolve(dst, entry.relative);
                    Path parent = target.getParent();
                    if (parent != null) {
                        Files.createDirectories(parent);
                    }
                    Files.copy(entry.source, target,
                            StandardCopyOption.REPLACE_EXISTING,
                            StandardCopyOption.COPY_ATTRIBUTES);
                    acc.copied++;
                    copiedLocal++;
                    acc.metrics.add(entry.relative, entry.size);
                    bytesLocal += entry.size;
                    sink.onFileComplete(index, DownloadResult.downloaded(
                            task, entry.size, 1));
                } catch (IOException | RuntimeException e) {
                    acc.failed++;
                    failedLocal++;
                    String reason = e.getMessage() == null
                            ? e.getClass().getSimpleName() : e.getMessage();
                    String message = LangHelper.tr("import.error.copy_file",
                            entry.relative, reason);
                    if (ImportPaths.isCorePath(entry.relative)) {
                        acc.addIssue(ImportIssue.critical(entry.relative, message));
                    } else {
                        acc.addIssue(ImportIssue.warning(entry.relative, message));
                    }
                    sink.onFileComplete(index, DownloadResult.failed(
                            task, message, 1));
                }
                index++;
            }
            sink.onComplete(new InstallationResult(plan.size(), copiedLocal, 0,
                    failedLocal, bytesLocal, List.of()));
        } catch (ImportCancelledException e) {
            sink.onComplete(new InstallationResult(plan.size(), copiedLocal, 0,
                    failedLocal, bytesLocal, List.of()));
            throw e;
        }
    }

    private static String relative(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }
}
