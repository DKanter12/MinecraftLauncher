package org.example.launcher.application.importer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * Safe ZIP extraction (rejects zip-slip/path traversal, verifies entry sizes
 * and CRCs) and pack root discovery inside archives/folders.
 */
final class ArchiveAnalyzer {

    private static final int MAX_SCAN_DEPTH = 6;

    private static final Set<String> PRUNED_DIRS = Set.of(
            "mods", "config", "defaultconfigs", "saves", "resourcepacks",
            "shaderpacks", "datapacks", "logs", "crash-reports", "libraries",
            "assets", "versions", "natives", "__macosx", ".git", "node_modules",
            "overrides", "client-overrides", "server-overrides", "webcache",
            ".cache", "cache", "temp", "tmp");

    private static final String[] CONTENT_MARKERS = {
            "mods", "config", "defaultconfigs", "saves", "resourcepacks",
            "shaderpacks", "datapacks", "options.txt", "servers.dat",
            "optionsshaders.txt"};

    private static final String[] METADATA_MARKERS = {
            "modrinth.index.json", "mmc-pack.json", "instance.cfg",
            "profile.json", "version.json", "manifest.json"};

    private ArchiveAnalyzer() {
    }

    /**
     * Extracts {@code archive} into an empty destination directory. Rejects
     * unsafe paths and corrupted entries/archives.
     */
    static void extract(Path archive, Path destination) throws ImportException {
        Path destRoot = destination.toAbsolutePath().normalize();
        try {
            Files.createDirectories(destRoot);
        } catch (IOException e) {
            throw new ImportException("Could not create temporary import folder: "
                    + e.getMessage(), e);
        }
        int extractedFiles = 0;
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            byte[] buffer = new byte[65536];
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String rawName = entry.getName();
                if (rawName == null || rawName.isEmpty()) {
                    continue;
                }
                boolean directory = entry.isDirectory() || rawName.endsWith("/")
                        || rawName.endsWith("\\");
                if (directory) {
                    String trimmed = rawName;
                    while (trimmed.endsWith("/") || trimmed.endsWith("\\")) {
                        trimmed = trimmed.substring(0, trimmed.length() - 1);
                    }
                    if (trimmed.isEmpty()) {
                        continue;
                    }
                    String rel = ImportPaths.validateRelative(trimmed);
                    Path target = safeTarget(destRoot, rel);
                    Files.createDirectories(target);
                    continue;
                }
                String rel = ImportPaths.validateRelative(rawName);
                Path target = safeTarget(destRoot, rel);
                Path parent = target.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                long expectedSize = entry.getSize();
                long expectedCrc = entry.getCrc();
                long copied = 0;
                CRC32 crc = new CRC32();
                try (InputStream in = zip.getInputStream(entry);
                     OutputStream out = Files.newOutputStream(target,
                             StandardOpenOption.CREATE,
                             StandardOpenOption.TRUNCATE_EXISTING,
                             StandardOpenOption.WRITE)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        out.write(buffer, 0, read);
                        crc.update(buffer, 0, read);
                        copied += read;
                    }
                } catch (ZipException e) {
                    throw new ImportException("Corrupt archive entry " + rawName
                            + ": " + e.getMessage(), e);
                } catch (IOException e) {
                    throw new ImportException("Could not extract archive entry "
                            + rawName + ": " + e.getMessage(), e);
                }
                if (expectedSize >= 0 && copied != expectedSize) {
                    throw new ImportException("Corrupt archive entry (size mismatch): "
                            + rawName);
                }
                if (expectedCrc >= 0 && crc.getValue() != expectedCrc) {
                    throw new ImportException("Corrupt archive entry (CRC mismatch): "
                            + rawName);
                }
                extractedFiles++;
            }
        } catch (ImportException e) {
            throw e;
        } catch (ZipException e) {
            throw new ImportException("Corrupt archive: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName()
                            : e.getMessage()), e);
        } catch (IOException e) {
            throw new ImportException("Could not read archive: "
                    + (e.getMessage() == null ? e.getClass().getSimpleName()
                            : e.getMessage()), e);
        }
        if (extractedFiles == 0) {
            throw new ImportException("Archive is empty: "
                    + archive.getFileName());
        }
    }

    private static Path safeTarget(Path destRoot, String relative) throws ImportException {
        Path target = destRoot.resolve(relative).normalize();
        if (!target.startsWith(destRoot)) {
            throw new ImportException("Unsafe path in archive: " + relative);
        }
        return target;
    }

    /**
     * Finds pack root candidates relative to {@code baseDir}. An empty string
     * denotes {@code baseDir} itself. Usually returns one root; if the source
     * contains several independent packs, all are returned.
     */
    static List<String> findCandidateRoots(Path baseDir, boolean archiveSource)
            throws ImportException {
        Path root = baseDir.toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            throw new ImportException("Source folder not found: " + baseDir);
        }
        List<String> roots = new ArrayList<>();
        if (qualifiesAsRoot(root)) {
            roots.add("");
        } else {
            scanNested(root, root, 0, roots);
        }
        if (roots.isEmpty() && hasAnyRegularFile(root)) {
            roots.add("");
        }
        if (roots.isEmpty()) {
            throw new ImportException(archiveSource
                    ? "Archive is empty" : "Folder is empty: " + baseDir);
        }
        roots.sort(Comparator
                .comparingInt((String r) -> r.isEmpty() ? 0 : r.split("/").length)
                .thenComparing(Comparator.naturalOrder()));
        return roots;
    }

    private static void scanNested(Path baseRoot, Path dir, int depth,
                                   List<String> out) {
        if (depth > MAX_SCAN_DEPTH) {
            return;
        }
        List<Path> children = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path child : stream) {
                children.add(child);
            }
        } catch (IOException e) {
            return;
        }
        children.sort(Comparator.comparing(p -> p.getFileName().toString()
                .toLowerCase(Locale.ROOT)));
        for (Path child : children) {
            if (!Files.isDirectory(child) || Files.isSymbolicLink(child)) {
                continue;
            }
            String name = child.getFileName().toString().toLowerCase(Locale.ROOT);
            if (PRUNED_DIRS.contains(name) || name.startsWith(".")) {
                continue;
            }
            if (depth + 1 > MAX_SCAN_DEPTH) {
                continue;
            }
            if (qualifiesAsRoot(child)) {
                out.add(relativePath(baseRoot, child));
            } else {
                scanNested(baseRoot, child, depth + 1, out);
            }
        }
    }

    private static boolean qualifiesAsRoot(Path dir) {
        if (!Files.isDirectory(dir)) {
            return false;
        }
        for (String meta : METADATA_MARKERS) {
            Path file = dir.resolve(meta);
            if (!Files.isRegularFile(file)) {
                continue;
            }
            if (meta.equals("manifest.json")) {
                if (InstanceAnalyzer.looksLikeCurseForgeManifest(file)) {
                    return true;
                }
            } else if (meta.equals("profile.json")) {
                if (InstanceAnalyzer.looksLikeModrinthProfile(file)) {
                    return true;
                }
            } else {
                return true;
            }
        }
        for (String marker : CONTENT_MARKERS) {
            if (Files.exists(dir.resolve(marker))) {
                return true;
            }
        }
        // Generic exports sometimes wrap the game directory in .minecraft/ or
        // minecraft/ without launcher metadata.
        for (String wrapper : new String[]{".minecraft", "minecraft"}) {
            Path child = dir.resolve(wrapper);
            if (Files.isDirectory(child) && hasContentMarker(child)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasContentMarker(Path dir) {
        for (String marker : CONTENT_MARKERS) {
            if (Files.exists(dir.resolve(marker))) {
                return true;
            }
        }
        return false;
    }

    static boolean hasAnyRegularFile(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) {
            return false;
        }
        try (var stream = Files.walk(dir, 8)) {
            return stream.anyMatch(p -> Files.isRegularFile(p)
                    && !Files.isSymbolicLink(p));
        } catch (IOException e) {
            return false;
        }
    }

    private static String relativePath(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }
}
