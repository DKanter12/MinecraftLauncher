package org.example.launcher.application.importer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import org.example.launcher.application.build.CreateBuildUseCase;
import org.example.launcher.application.build.MinecraftVersionManager;
import org.example.launcher.domain.model.MinecraftVersion;
import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModLoaderVersion;
import org.example.launcher.domain.model.VersionMetadata;
import org.example.launcher.domain.model.VersionType;
import org.example.launcher.infrastructure.download.InstallationProgress;
import org.example.launcher.infrastructure.download.InstallationResult;
import org.example.launcher.infrastructure.download.InstallationService;
import org.example.launcher.infrastructure.filesystem.FileSystemBuildRepository;
import org.example.launcher.infrastructure.filesystem.GameDirectory;
import org.example.launcher.infrastructure.http.UrlFetcher;
import org.example.launcher.infrastructure.loaders.ModLoaderRegistry;
import org.example.launcher.infrastructure.mojang.VersionMetadataService;

/**
 * Shared test doubles/fixtures for the universal import service tests.
 * Uses the real build-creation pipeline and filesystem repository, with only
 * network/version-download boundaries stubbed.
 */
final class ImportTestSupport {

    static final String MC = "1.21.1";
    static final String MC_OLD = "1.20.1";
    static final String FABRIC_VER = "0.16.9";
    static final String QUILT_VER = "0.26.0";
    static final String FORGE_VER = "47.4.10";
    static final String NEOFORGE_VER = "20.4.10";

    private ImportTestSupport() {
    }

    static final class Harness {
        final Path root;
        final GameDirectory storage;
        final ModLoaderRegistry registry = new ModLoaderRegistry();
        final FileSystemBuildRepository repository;
        final FakeFetcher fetcher = new FakeFetcher();
        final CreateBuildUseCase createBuildUseCase;
        final ImportService service;
        final List<MinecraftVersion> manifestVersions;

        Harness(Path tempDir) {
            this.root = tempDir;
            this.storage = new GameDirectory(tempDir.resolve("home"));
            this.repository = new FileSystemBuildRepository(storage);
            registerProviders();
            VersionMetadataService metadataService = version -> {
                throw new UnsupportedOperationException(
                        "Version metadata download must not be needed in import tests");
            };
            InstallationService installation = (VersionMetadata metadata,
                                                 GameDirectory gameDirectory,
                                                 InstallationProgress progress) -> {
                throw new UnsupportedOperationException(
                        "Version installation must not be needed in import tests");
            };
            MinecraftVersionManager versionManager = new MinecraftVersionManager(
                    metadataService, installation, registry, storage);
            this.createBuildUseCase = new CreateBuildUseCase(
                    versionManager, repository, storage);
            this.service = new ImportService(createBuildUseCase, registry,
                    repository, fetcher);
            this.manifestVersions = List.of(
                    MinecraftVersion.of(MC, VersionType.RELEASE,
                            "2024-08-08T12:00:00+00:00", null),
                    MinecraftVersion.of(MC_OLD, VersionType.RELEASE,
                            "2023-06-12T12:00:00+00:00", null));
        }

        private void registerProviders() {
            registry.register(ModLoaderType.FABRIC,
                    mc -> List.of(loader(ModLoaderType.FABRIC, FABRIC_VER, mc)), null);
            registry.register(ModLoaderType.QUILT,
                    mc -> List.of(loader(ModLoaderType.QUILT, QUILT_VER, mc)), null);
            registry.register(ModLoaderType.FORGE,
                    mc -> List.of(loader(ModLoaderType.FORGE, FORGE_VER, mc)), null);
            registry.register(ModLoaderType.NEOFORGE,
                    mc -> List.of(loader(ModLoaderType.NEOFORGE, NEOFORGE_VER, mc)), null);
        }

        static ModLoaderVersion loader(ModLoaderType type, String loaderVersion,
                                       String minecraftVersion) {
            return new ModLoaderVersion(type, loaderVersion, minecraftVersion,
                    true, null);
        }

        /**
         * Pre-creates the dummy version files checked by
         * {@link MinecraftVersionManager#isVersionDownloaded}, so the real
         * build pipeline works without network access.
         */
        void installVersion(ModLoaderType type, String mc, String loaderVersion)
                throws IOException {
            String versionId;
            if (type == null || type == ModLoaderType.VANILLA) {
                versionId = mc;
            } else {
                versionId = loader(type, loaderVersion, mc).installedVersionId();
            }
            Files.createDirectories(storage.versionMetadata(versionId).getParent());
            Files.writeString(storage.versionMetadata(versionId), "{}",
                    StandardCharsets.UTF_8);
            Files.writeString(storage.clientJar(versionId), "dummy-client-jar",
                    StandardCharsets.UTF_8);
        }

        Path sourcePath(String name, boolean directory) throws IOException {
            Path base = root.resolve("sources");
            Files.createDirectories(base);
            return directory ? Files.createDirectories(base.resolve(name))
                    : base.resolve(name);
        }
    }

    /**
     * Network stub: serves registered payload bytes by URL, records attempts
     * and can fail the first N calls or every call for a URL. Optionally writes
     * a partial file before failing (to verify cleanup) and runs hooks after a
     * successful response.
     */
    static final class FakeFetcher extends UrlFetcher {
        final Map<String, byte[]> payloads = new LinkedHashMap<>();
        final Map<String, Integer> failFirst = new ConcurrentHashMap<>();
        final Set<String> failAlways = ConcurrentHashMap.newKeySet();
        final Map<String, Integer> attempts = new ConcurrentHashMap<>();
        final Map<String, Runnable> afterSuccess = new ConcurrentHashMap<>();
        volatile boolean writePartialOnFailure;

        void registerPayload(String url, byte[] bytes) {
            Objects.requireNonNull(url);
            Objects.requireNonNull(bytes);
            payloads.put(url, bytes.clone());
        }

        int attemptsFor(String url) {
            return attempts.getOrDefault(url, 0);
        }

        void failFirst(String url, int count) {
            failFirst.put(url, count);
        }

        void failAlways(String url) {
            failAlways.add(url);
        }

        void afterSuccess(String url, Runnable hook) {
            afterSuccess.put(url, hook);
        }

        @Override
        public void download(String url, Path target, Duration timeout,
                             ProgressListener progress) throws IOException {
            int attempt = attempts.merge(url, 1, Integer::sum);
            boolean fail = failAlways.contains(url)
                    || attempt <= failFirst.getOrDefault(url, 0);
            if (fail) {
                if (writePartialOnFailure) {
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    Files.writeString(target, "partial-attempt-" + attempt,
                            StandardCharsets.UTF_8);
                }
                throw new IOException("Simulated network failure #" + attempt
                        + " for " + url);
            }
            byte[] bytes = payloads.get(url);
            if (bytes == null) {
                throw new IOException("No fixture payload registered for " + url);
            }
            if (target.getParent() != null) {
                Files.createDirectories(target.getParent());
            }
            Files.write(target, bytes);
            if (progress != null) {
                progress.onProgress(bytes.length, bytes.length);
            }
            Runnable hook = afterSuccess.get(url);
            if (hook != null) {
                hook.run();
            }
        }
    }

    record RemoteEntry(String path, String url, byte[] bytes) {
    }

    /**
     * Builds a valid Modrinth .mrpack archive with a matching
     * {@code modrinth.index.json} and registered fake downloads.
     */
    static final class MrpackBuilder {
        private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

        private final FakeFetcher fetcher;
        final Map<String, byte[]> entries = new LinkedHashMap<>();
        private final JsonArray files = new JsonArray();
        private final Map<String, String> extraDependencies = new LinkedHashMap<>();
        String name = "Test Pack";
        String versionId = "1.0.0";
        String summary = "Test pack summary";
        String mc = MC;
        String loaderKey = "fabric-loader";
        String loaderVersion = FABRIC_VER;
        boolean includeLoader = true;

        MrpackBuilder(FakeFetcher fetcher) {
            this.fetcher = Objects.requireNonNull(fetcher);
        }

        MrpackBuilder name(String value) {
            this.name = value;
            return this;
        }

        MrpackBuilder versionId(String value) {
            this.versionId = value;
            return this;
        }

        MrpackBuilder summary(String value) {
            this.summary = value;
            return this;
        }

        MrpackBuilder mc(String value) {
            this.mc = value;
            return this;
        }

        MrpackBuilder loader(String key, String version) {
            this.loaderKey = key;
            this.loaderVersion = version;
            this.includeLoader = true;
            return this;
        }

        MrpackBuilder noLoader() {
            this.includeLoader = false;
            return this;
        }

        MrpackBuilder dependency(String key, String value) {
            extraDependencies.put(key, value);
            return this;
        }

        RemoteEntry addRemote(String path, String content) {
            return addRemote(path, content.getBytes(StandardCharsets.UTF_8));
        }

        RemoteEntry addRemote(String path, byte[] bytes) {
            return addRemoteCustom(path, bytes, sha1(bytes), sha512(bytes), "required");
        }

        RemoteEntry addRemoteWithWrongSha1(String path, byte[] servedBytes) {
            return addRemoteCustom(path, servedBytes,
                    sha1("deliberately-wrong-content".getBytes(StandardCharsets.UTF_8)),
                    sha512(servedBytes), "required");
        }

        RemoteEntry addOptionalRemote(String path, String content) {
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            return addRemoteCustom(path, bytes, sha1(bytes), sha512(bytes), "optional");
        }

        RemoteEntry addUnsupportedRemote(String path, String content) {
            byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
            return addRemoteCustom(path, bytes, sha1(bytes), sha512(bytes), "unsupported");
        }

        private RemoteEntry addRemoteCustom(String path, byte[] bytes,
                                            String declaredSha1,
                                            String declaredSha512,
                                            String clientEnv) {
            Objects.requireNonNull(path);
            Objects.requireNonNull(bytes);
            String url = "https://cdn.modrinth.test/" + (files.size() + 1)
                    + "/" + sha1(bytes);
            JsonObject file = new JsonObject();
            file.addProperty("path", path);
            JsonObject hashes = new JsonObject();
            hashes.addProperty("sha1", declaredSha1);
            hashes.addProperty("sha512", declaredSha512);
            file.add("hashes", hashes);
            JsonObject env = new JsonObject();
            env.addProperty("client", clientEnv);
            env.addProperty("server", "required");
            file.add("env", env);
            JsonArray downloads = new JsonArray();
            downloads.add(url);
            file.add("downloads", downloads);
            file.addProperty("fileSize", bytes.length);
            files.add(file);
            fetcher.registerPayload(url, bytes);
            return new RemoteEntry(path, url, bytes.clone());
        }

        MrpackBuilder override(String relativePath, String content) {
            entries.put("overrides/" + relativePath,
                    content.getBytes(StandardCharsets.UTF_8));
            return this;
        }

        MrpackBuilder clientOverride(String relativePath, String content) {
            entries.put("client-overrides/" + relativePath,
                    content.getBytes(StandardCharsets.UTF_8));
            return this;
        }

        MrpackBuilder serverOverride(String relativePath, String content) {
            entries.put("server-overrides/" + relativePath,
                    content.getBytes(StandardCharsets.UTF_8));
            return this;
        }

        MrpackBuilder entry(String archivePath, String content) {
            entries.put(archivePath, content.getBytes(StandardCharsets.UTF_8));
            return this;
        }

        MrpackBuilder entry(String archivePath, byte[] content) {
            entries.put(archivePath, content.clone());
            return this;
        }

        MrpackBuilder icon(byte[] bytes) {
            return entry("icon.png", bytes);
        }

        JsonObject indexJson() {
            JsonObject root = new JsonObject();
            root.addProperty("formatVersion", 1);
            root.addProperty("game", "minecraft");
            root.addProperty("name", name);
            root.addProperty("versionId", versionId);
            root.addProperty("summary", summary);
            JsonObject dependencies = new JsonObject();
            dependencies.addProperty("minecraft", mc);
            if (includeLoader && loaderKey != null && !loaderKey.isBlank()) {
                dependencies.addProperty(loaderKey, loaderVersion);
            }
            for (Map.Entry<String, String> entry : extraDependencies.entrySet()) {
                dependencies.addProperty(entry.getKey(), entry.getValue());
            }
            root.add("dependencies", dependencies);
            root.add("files", files);
            return root;
        }

        Path write(Path destination) throws IOException {
            Map<String, byte[]> zipEntries = new LinkedHashMap<>();
            zipEntries.put("modrinth.index.json",
                    GSON.toJson(indexJson()).getBytes(StandardCharsets.UTF_8));
            zipEntries.putAll(entries);
            return writeZip(destination, zipEntries);
        }
    }

    static Path writeZip(Path destination, Map<String, byte[]> entries)
            throws IOException {
        Path parent = destination.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(destination))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                if (entry.getValue() != null && entry.getValue().length > 0) {
                    zip.write(entry.getValue());
                }
                zip.closeEntry();
            }
        }
        return destination;
    }

    static Path writeZipText(Path destination, Map<String, String> entries)
            throws IOException {
        Map<String, byte[]> bytes = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : entries.entrySet()) {
            bytes.put(entry.getKey(), entry.getValue().getBytes(StandardCharsets.UTF_8));
        }
        return writeZip(destination, bytes);
    }

    static void writeFile(Path root, String relativePath, String content)
            throws IOException {
        writeFile(root, relativePath, content.getBytes(StandardCharsets.UTF_8));
    }

    static void writeFile(Path root, String relativePath, byte[] content)
            throws IOException {
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(root.normalize())) {
            throw new IllegalArgumentException("Fixture path escapes root: " + relativePath);
        }
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        Files.write(target, content);
    }

    static void writeTextFile(Path file, String content) throws IOException {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    static byte[] zipBytes(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                if (entry.getValue() != null && entry.getValue().length > 0) {
                    zip.write(entry.getValue());
                }
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /** A tiny valid JAR ZIP containing fabric.mod.json metadata. */
    static byte[] fabricModJar(String modId, String mcVersion) throws IOException {
        String json = "{\"schemaVersion\":1,\"id\":\"" + modId
                + "\",\"version\":\"1.0.0\",\"depends\":{\"minecraft\":\""
                + mcVersion + "\"}}";
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("fabric.mod.json", json.getBytes(StandardCharsets.UTF_8));
        entries.put("META-INF/MANIFEST.MF",
                "Manifest-Version: 1.0\n".getBytes(StandardCharsets.UTF_8));
        return zipBytes(entries);
    }

    /** A tiny valid JAR ZIP without loader metadata. */
    static byte[] plainJar() throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("META-INF/MANIFEST.MF",
                "Manifest-Version: 1.0\n".getBytes(StandardCharsets.UTF_8));
        entries.put("data.txt", "jar-data".getBytes(StandardCharsets.UTF_8));
        return zipBytes(entries);
    }

    static String sha1(byte[] bytes) {
        return digest(bytes, "SHA-1");
    }

    static String sha1(String text) {
        return sha1(text.getBytes(StandardCharsets.UTF_8));
    }

    static String sha512(byte[] bytes) {
        return digest(bytes, "SHA-512");
    }

    static String sha256(byte[] bytes) {
        return digest(bytes, "SHA-256");
    }

    private static String digest(byte[] bytes, String algorithm) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance(algorithm).digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Content snapshot of a source file/folder (path -&gt; hash or directory
     * marker). Comparing snapshots before/after import proves the source is
     * only read and never modified/moved.
     */
    static Map<String, String> snapshot(Path source) throws IOException {
        Map<String, String> result = new TreeMap<>();
        if (Files.isRegularFile(source)) {
            result.put("<file>", sha256(Files.readAllBytes(source)));
            return result;
        }
        if (!Files.isDirectory(source)) {
            return result;
        }
        try (var stream = Files.walk(source)) {
            for (Path path : stream.sorted().toList()) {
                if (path.equals(source)) {
                    continue;
                }
                String rel = source.relativize(path).toString().replace('\\', '/');
                if (Files.isDirectory(path)) {
                    result.put(rel + "/", "<dir>");
                } else if (Files.isRegularFile(path)) {
                    result.put(rel, sha256(Files.readAllBytes(path)));
                }
            }
        }
        return result;
    }

    static String read(Path root, String relativePath) throws IOException {
        return Files.readString(root.resolve(relativePath), StandardCharsets.UTF_8);
    }

    static byte[] readBytes(Path root, String relativePath) throws IOException {
        return Files.readAllBytes(root.resolve(relativePath));
    }

    static String base64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    static List<String> toStrings(JsonArray array) {
        List<String> result = new ArrayList<>();
        array.forEach(e -> result.add(e.getAsString()));
        return result;
    }

    /** Collects import progress and installation progress callbacks. */
    static final class RecordingProgress implements ImportProgressListener {
        final List<ImportStage> stages = new ArrayList<>();
        final List<String> stageMessages = new ArrayList<>();
        final List<String> details = new ArrayList<>();

        @Override
        public void onStage(ImportStage stage, String message) {
            if (stage != null) {
                stages.add(stage);
                stageMessages.add(message == null ? "" : message);
            }
        }

        @Override
        public void onDetail(String message) {
            details.add(message == null ? "" : message);
        }
    }

    static final class RecordingInstallProgress implements InstallationProgress {
        final List<Integer> starts = new ArrayList<>();
        final List<Long> startBytes = new ArrayList<>();
        final List<Integer> fileStarts = new ArrayList<>();
        final List<Integer> fileCompletes = new ArrayList<>();
        final List<InstallationResult> completes = new ArrayList<>();

        @Override
        public void onStart(int totalTasks, long totalBytes) {
            starts.add(totalTasks);
            startBytes.add(totalBytes);
        }

        @Override
        public void onFileStart(int taskIndex,
                                org.example.launcher.infrastructure.download.DownloadTask task) {
            fileStarts.add(taskIndex);
        }

        @Override
        public void onFileComplete(int taskIndex,
                                   org.example.launcher.infrastructure.download.DownloadResult result) {
            fileCompletes.add(taskIndex);
        }

        @Override
        public void onComplete(InstallationResult result) {
            completes.add(result);
        }
    }
}
