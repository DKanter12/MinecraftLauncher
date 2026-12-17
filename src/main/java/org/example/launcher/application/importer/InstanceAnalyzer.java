package org.example.launcher.application.importer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.example.launcher.domain.model.ModLoaderType;

/**
 * Builds the preview model ({@link ImportAnalysis}) for one detected pack
 * root: format, metadata, content root, icon, counters and warnings/errors.
 */
final class InstanceAnalyzer {

    private static final long MAX_ICON_BYTES = 5L * 1024L * 1024L;

    private InstanceAnalyzer() {
    }

    record IconData(byte[] bytes, String extension) {
    }

    static ImportFormat detectFormat(Path packRoot, boolean archiveSource) {
        if (Files.isRegularFile(packRoot.resolve("modrinth.index.json"))) {
            return ImportFormat.MODRINTH_MRPACK;
        }
        if (Files.isRegularFile(packRoot.resolve("mmc-pack.json"))
                || Files.isRegularFile(packRoot.resolve("instance.cfg"))) {
            return ImportFormat.PRISM_INSTANCE;
        }
        Path profile = packRoot.resolve("profile.json");
        if (Files.isRegularFile(profile) && looksLikeModrinthProfile(profile)) {
            return ImportFormat.MODRINTH_APP;
        }
        Path manifest = packRoot.resolve("manifest.json");
        if (Files.isRegularFile(manifest) && looksLikeCurseForgeManifest(manifest)) {
            return ImportFormat.CURSEFORGE_MANIFEST;
        }
        return archiveSource ? ImportFormat.GENERIC_ZIP : ImportFormat.GENERIC_FOLDER;
    }

    static boolean looksLikeModrinthProfile(Path file) {
        JsonObject obj = readJsonQuietly(file);
        if (obj == null) {
            return false;
        }
        for (String key : new String[]{"game_version", "gameVersion",
                "minecraft_version", "minecraftVersion", "loader",
                "loader_type", "loaderType"}) {
            if (obj.has(key)) {
                return true;
            }
        }
        return false;
    }

    static boolean looksLikeCurseForgeManifest(Path file) {
        JsonObject obj = readJsonQuietly(file);
        if (obj == null) {
            return false;
        }
        JsonElement type = obj.get("manifestType");
        if (type != null && type.isJsonPrimitive()
                && type.getAsString().toLowerCase(Locale.ROOT)
                        .contains("minecraftmodpack")) {
            return true;
        }
        if (obj.has("minecraft") && obj.get("minecraft").isJsonObject()) {
            JsonObject minecraft = obj.getAsJsonObject("minecraft");
            if (minecraft.has("modLoaders") && obj.has("files")) {
                return true;
            }
            if (minecraft.has("version") && obj.has("files")) {
                return true;
            }
        }
        return false;
    }

    static ImportAnalysis analyze(Path source,
                                  Path packRootAbs,
                                  String rootRelative,
                                  ImportFormat format,
                                  String fallbackName,
                                  boolean archiveSource) throws IOException {
        if (format == null) {
            format = detectFormat(packRootAbs, archiveSource);
        }
        Path contentRootAbs = packRootAbs;
        String contentRootRel = "";
        Set<String> excluded = new LinkedHashSet<>();
        List<String> warnings = new ArrayList<>();
        List<String> criticalErrors = new ArrayList<>();
        List<String> components = new ArrayList<>();
        ContentMetrics metrics = new ContentMetrics();
        String name = fallbackName == null ? "" : fallbackName;
        String version = "";
        String description = "";
        String mc = "";
        ModLoaderType loaderType = null;
        String loaderVersion = "";
        boolean loaderVersionKnown = false;
        boolean copyContent = false;
        int remoteFileCount = 0;
        int overrideFileCount = 0;
        int optionalSkipped = 0;
        boolean serverOverridesPresent = false;
        IconData icon = null;

        if (format == ImportFormat.MODRINTH_MRPACK) {
            Path manifestPath = packRootAbs.resolve("modrinth.index.json");
            MrpackManifest manifest = null;
            try {
                String text = Files.readString(manifestPath, StandardCharsets.UTF_8);
                if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                    text = text.substring(1);
                }
                manifest = MrpackManifest.parse(text);
            } catch (ImportException e) {
                criticalErrors.add(e.getMessage() == null
                        ? "Invalid modrinth.index.json" : e.getMessage());
            } catch (IOException e) {
                criticalErrors.add("Could not read modrinth.index.json: "
                        + (e.getMessage() == null ? e.getClass().getSimpleName()
                                : e.getMessage()));
            }
            if (manifest != null) {
                if (!manifest.name().isBlank()) {
                    name = manifest.name().trim();
                }
                version = manifest.versionId();
                description = manifest.summary();
                mc = manifest.minecraftVersion();
                loaderType = manifest.loaderType();
                loaderVersion = manifest.loaderVersion();
                loaderVersionKnown = loaderType == ModLoaderType.VANILLA
                        || (loaderType != null && !loaderVersion.isBlank());
                warnings.addAll(manifest.warnings());
                criticalErrors.addAll(manifest.criticalErrors());
                remoteFileCount = manifest.requiredFiles().size();
                optionalSkipped = manifest.optionalSkipped();

                Path overridesDir = packRootAbs.resolve("overrides");
                Path clientOverridesDir = packRootAbs.resolve("client-overrides");
                for (Path dir : new Path[]{overridesDir, clientOverridesDir}) {
                    if (Files.isDirectory(dir)) {
                        ContentMetrics dirMetrics = new ContentMetrics();
                        walkMetrics(dir, Set.of(), dirMetrics, warnings);
                        metrics.merge(dirMetrics);
                        overrideFileCount += dirMetrics.files;
                    }
                }
                if (Files.isDirectory(overridesDir)) {
                    contentRootRel = "overrides";
                } else if (Files.isDirectory(clientOverridesDir)) {
                    contentRootRel = "client-overrides";
                }
                if (!manifest.requiredFiles().isEmpty()) {
                    ContentMetrics remoteMetrics = new ContentMetrics();
                    for (MrpackManifest.RemoteFile file : manifest.requiredFiles()) {
                        remoteMetrics.add(file.path(), file.fileSize());
                    }
                    metrics.merge(remoteMetrics);
                }
                serverOverridesPresent = hasAnyFile(packRootAbs.resolve("server-overrides"));
                if (serverOverridesPresent) {
                    addWarningOnce(warnings,
                            LangHelper.tr("import.warn.server_overrides"));
                }
                if (loaderType == null) {
                    addWarningOnce(warnings, LangHelper.tr("import.warn.loader_unknown"));
                } else if (loaderType != ModLoaderType.VANILLA
                        && loaderVersion.isBlank()) {
                    addWarningOnce(warnings,
                            LangHelper.tr("import.warn.loader_version_unknown"));
                }
                if (mc.isBlank()) {
                    addWarningOnce(warnings, LangHelper.tr("import.warn.mc_missing"));
                }
                components = ImportPaths.componentsOf(mc, loaderType, loaderVersion);
                icon = findIcon(packRootAbs, contentRootRel.isBlank()
                        ? packRootAbs : packRootAbs.resolve(contentRootRel), true);
            } else {
                icon = findIcon(packRootAbs, packRootAbs, true);
            }
            copyContent = false;
        } else {
            MinecraftVersionResolver.Detected detected =
                    MinecraftVersionResolver.detect(packRootAbs, format, fallbackName);
            contentRootRel = detected.contentRoot() == null ? "" : detected.contentRoot();
            contentRootAbs = resolveExistingDir(packRootAbs, contentRootRel);
            if (contentRootAbs == null) {
                contentRootAbs = packRootAbs;
                contentRootRel = "";
            }
            excluded.addAll(detected.excludedTopLevel());
            name = detected.name().isBlank() ? name : detected.name();
            version = detected.version();
            description = detected.description();
            mc = detected.minecraftVersion();
            loaderType = detected.loaderType();
            loaderVersion = detected.loaderVersion();
            loaderVersionKnown = detected.loaderVersionKnown();
            components = detected.components();
            warnings.addAll(detected.warnings());
            criticalErrors.addAll(detected.criticalErrors());
            remoteFileCount = detected.unsupportedRemoteFiles();
            serverOverridesPresent = detected.serverOverridesPresent();
            copyContent = true;
            walkMetrics(contentRootAbs, excluded, metrics, warnings);
            icon = findIcon(packRootAbs, contentRootAbs, false);
        }

        if (components.isEmpty()) {
            components = ImportPaths.componentsOf(mc, loaderType, loaderVersion);
        }
        if (name.isBlank()) {
            name = "Minecraft";
        }
        List<String> uniqueWarnings = new ArrayList<>(new LinkedHashSet<>(warnings));
        List<String> uniqueCritical = new ArrayList<>(new LinkedHashSet<>(criticalErrors));
        byte[] iconBytes = icon == null ? null : icon.bytes();
        String iconExt = icon == null ? "png" : icon.extension();

        return new ImportAnalysis(source, format, rootRelative == null ? "" : rootRelative,
                contentRootRel, copyContent, name, version, description,
                iconBytes, iconExt, mc, loaderType, loaderVersion,
                loaderVersionKnown, components, List.of(),
                metrics.mods, metrics.configs, metrics.worlds.size(),
                metrics.files, metrics.bytes,
                remoteFileCount, overrideFileCount, optionalSkipped,
                serverOverridesPresent, uniqueWarnings, uniqueCritical);
    }

    private static Path resolveExistingDir(Path packRoot, String relative) {
        if (relative == null || relative.isBlank()) {
            return packRoot;
        }
        try {
            String validated = ImportPaths.validateRelative(relative);
            Path root = packRoot.toAbsolutePath().normalize();
            Path resolved = root.resolve(validated).normalize();
            if (!resolved.startsWith(root) || !Files.isDirectory(resolved)) {
                return null;
            }
            return resolved;
        } catch (ImportException | RuntimeException e) {
            return null;
        }
    }

    private static void walkMetrics(Path root, Set<String> excluded,
                                    ContentMetrics metrics, List<String> warnings) {
        if (root == null || !Files.isDirectory(root)) {
            return;
        }
        Path absoluteRoot = root.toAbsolutePath().normalize();
        try {
            Files.walkFileTree(absoluteRoot, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir,
                                                         BasicFileAttributes attrs) {
                    if (dir.equals(absoluteRoot)) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (Files.isSymbolicLink(dir)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    String rel = relative(absoluteRoot, dir);
                    if (ImportPaths.isExcludedPath(rel, excluded)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file,
                                                 BasicFileAttributes attrs) {
                    if (attrs.isSymbolicLink() || Files.isSymbolicLink(file)) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (!attrs.isRegularFile()) {
                        return FileVisitResult.CONTINUE;
                    }
                    String rel = relative(absoluteRoot, file);
                    if (ImportPaths.isExcludedPath(rel, excluded)) {
                        return FileVisitResult.CONTINUE;
                    }
                    metrics.add(rel, attrs.size());
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    addWarningOnce(warnings, LangHelper.tr("import.warn.scan_failed",
                            relative(absoluteRoot, file)));
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            addWarningOnce(warnings, LangHelper.tr("import.warn.scan_failed",
                    e.getMessage() == null ? e.getClass().getSimpleName()
                            : e.getMessage()));
        }
    }

    private static String relative(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }

    private static boolean hasAnyFile(Path dir) {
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

    private static IconData findIcon(Path packRoot, Path contentRoot,
                                     boolean mrpack) {
        List<Path> candidates = new ArrayList<>();
        if (contentRoot != null) {
            for (String name : new String[]{"icon.png", "icon.jpg", "icon.jpeg",
                    "icon.webp", "icon.gif", "pack.png", "pack.jpg"}) {
                candidates.add(contentRoot.resolve(name));
            }
            candidates.add(contentRoot.resolve("resources/icon.png"));
        }
        if (packRoot != null) {
            for (String name : new String[]{"icon.png", "icon.jpg", "icon.jpeg",
                    "icon.webp", "icon.gif", "pack.png", "pack.jpg"}) {
                candidates.add(packRoot.resolve(name));
            }
            candidates.add(packRoot.resolve("resources/icon.png"));
            if (mrpack) {
                for (String sub : new String[]{"overrides", "client-overrides"}) {
                    for (String name : new String[]{"icon.png", "icon.jpg",
                            "icon.jpeg", "pack.png"}) {
                        candidates.add(packRoot.resolve(sub).resolve(name));
                    }
                    candidates.add(packRoot.resolve(sub).resolve("resources/icon.png"));
                }
            }
        }
        Set<Path> seen = new LinkedHashSet<>();
        for (Path candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            Path normalized = candidate.toAbsolutePath().normalize();
            if (!seen.add(normalized)) {
                continue;
            }
            try {
                if (!Files.isRegularFile(normalized) || Files.isSymbolicLink(normalized)) {
                    continue;
                }
                String ext = ImportPaths.extensionOf(normalized.getFileName().toString());
                if (ext.isEmpty()) {
                    continue;
                }
                long size = Files.size(normalized);
                if (size <= 0 || size > MAX_ICON_BYTES) {
                    continue;
                }
                return new IconData(Files.readAllBytes(normalized), ext);
            } catch (IOException ignored) {
                // try next icon candidate
            }
        }
        return null;
    }

    private static void addWarningOnce(List<String> warnings, String message) {
        if (message != null && !warnings.contains(message)) {
            warnings.add(message);
        }
    }

    private static JsonObject readJsonQuietly(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
            JsonElement root = JsonParser.parseString(text);
            return root.isJsonObject() ? root.getAsJsonObject() : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }
}
