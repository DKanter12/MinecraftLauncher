package org.example.launcher.application.importer;

import static org.example.launcher.application.importer.ImportTestSupport.FABRIC_VER;
import static org.example.launcher.application.importer.ImportTestSupport.MC;
import static org.example.launcher.application.importer.ImportTestSupport.read;
import static org.example.launcher.application.importer.ImportTestSupport.snapshot;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.example.launcher.application.importer.ImportTestSupport.FakeFetcher;
import org.example.launcher.application.importer.ImportTestSupport.Harness;
import org.example.launcher.application.importer.ImportTestSupport.MrpackBuilder;
import org.example.launcher.application.importer.ImportTestSupport.RecordingInstallProgress;
import org.example.launcher.application.importer.ImportTestSupport.RecordingProgress;
import org.example.launcher.application.importer.ImportTestSupport.RemoteEntry;
import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModLoaderVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("Universal import: .mrpack archives, downloads, reports")
class ModpackImportServiceTest {

    @TempDir
    Path tempDir;

    private Harness h;

    @BeforeEach
    void setUp() {
        h = new Harness(tempDir);
    }

    @Test
    @DisplayName("normal .mrpack: downloads, overrides, icon, server-overrides skipped, source intact")
    void importsNormalMrpack() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        byte[] iconBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 1, 2, 3, 4};
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Normal Pack")
                .versionId("1.4.2")
                .summary("Normal summary")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        builder.addRemote("mods/sodium.jar", "sodium-bytes");
        builder.addRemote("config/sodium-options.json", "{\"enabled\":true}");
        builder.override("config/override.toml", "override-value")
                .override("options.txt", "lang:en_us\n")
                .clientOverride("config/client.toml", "client-value")
                .serverOverride("config/server-only.toml", "server-value")
                .icon(iconBytes);
        Path pack = builder.write(h.sourcePath("Normal Pack.mrpack", false));
        Map<String, String> before = snapshot(pack);
        List<String> urls = remoteUrls(builder);

        try (ImportSession session = h.service.open(pack)) {
            assertEquals(List.of(""), session.candidateRoots());
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.MODRINTH_MRPACK, analysis.format());
            assertEquals("", analysis.packRoot());
            assertEquals("Normal Pack", analysis.name());
            assertEquals("1.4.2", analysis.version());
            assertEquals("Normal summary", analysis.description());
            assertEquals(MC, analysis.minecraftVersion());
            assertEquals(ModLoaderType.FABRIC, analysis.loaderType());
            assertEquals(FABRIC_VER, analysis.loaderVersion());
            assertTrue(analysis.loaderVersionKnown());
            assertFalse(analysis.needsManualLoader());
            assertTrue(analysis.components().contains("minecraft:" + MC));
            assertTrue(analysis.components().contains("fabric:" + FABRIC_VER));
            assertTrue(analysis.hasIcon());
            assertArrayEquals(iconBytes, analysis.iconBytes());
            assertTrue(analysis.serverOverridesPresent());
            assertEquals(2, analysis.remoteFileCount());
            assertEquals(3, analysis.overrideFileCount());
            assertEquals(1, analysis.modCount());
            assertEquals(3, analysis.configCount());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertFalse(analysis.warnings().isEmpty());

            RecordingProgress progress = new RecordingProgress();
            RecordingInstallProgress installProgress = new RecordingInstallProgress();
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, progress, installProgress, () -> false);

            assertNotNull(report.profile());
            assertEquals(ImportFormat.MODRINTH_MRPACK, report.format());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertEquals(pack.toAbsolutePath().normalize().toString(),
                    report.sourcePath());
            assertEquals("Normal Pack", report.packName());
            assertTrue(report.success());
            assertFalse(report.cancelled());
            assertFalse(report.partial());
            assertEquals("", report.errorMessage());
            assertEquals(2, report.downloaded());
            assertEquals(3, report.copied());
            assertEquals(0, report.skipped());
            assertEquals(0, report.failed());
            assertEquals(1, report.mods());
            assertEquals(3, report.configs());
            assertEquals(0, report.worlds());
            assertTrue(report.bytes() > 0);
            assertTrue(report.criticalIssues().isEmpty());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertEquals("sodium-bytes", read(gameDir, "mods/sodium.jar"));
            assertEquals("{\"enabled\":true}",
                    read(gameDir, "config/sodium-options.json"));
            assertEquals("override-value", read(gameDir, "config/override.toml"));
            assertEquals("lang:en_us\n", read(gameDir, "options.txt"));
            assertEquals("client-value", read(gameDir, "config/client.toml"));
            assertFalse(Files.exists(gameDir.resolve("config/server-only.toml")));
            assertFalse(Files.exists(gameDir.resolve("server-overrides")));
            assertTrue(Files.isRegularFile(gameDir.resolve("launcher-icon.png")));
            assertArrayEquals(iconBytes,
                    Files.readAllBytes(gameDir.resolve("launcher-icon.png")));

            assertEquals("Normal Pack", report.profile().name());
            assertEquals(ModLoaderType.FABRIC, report.profile().loaderType());
            assertEquals(FABRIC_VER, report.profile().loaderVersion());
            assertEquals(MC, report.profile().minecraftVersion());
            assertEquals(new ModLoaderVersion(ModLoaderType.FABRIC, FABRIC_VER,
                            MC, true, null).installedVersionId(),
                    report.profile().versionId());
            assertEquals(ImportService.proposedInstallFolder(
                            ModLoaderType.FABRIC, MC, "Normal Pack"),
                    report.profile().gameDirPath());
            assertTrue(Files.isRegularFile(
                    h.storage.versionMetadata(report.profile().versionId())));
            assertTrue(Files.isRegularFile(
                    h.storage.clientJar(report.profile().versionId())));
            assertEquals(1, h.repository.loadProfiles().size());

            assertTrue(progress.stages.contains(ImportStage.ANALYZING));
            assertTrue(progress.stages.contains(ImportStage.COPYING));
            assertTrue(progress.stages.contains(ImportStage.DOWNLOADING));
            assertEquals(ImportStage.COMPLETE,
                    progress.stages.get(progress.stages.size() - 1));
            assertFalse(progress.details.isEmpty());
            assertTrue(installProgress.starts.contains(2));
            assertTrue(installProgress.completes.stream().anyMatch(r ->
                    r.totalTasks() == 2 && r.downloaded() == 2
                            && r.failed() == 0 && r.skipped() == 0));
            assertTrue(installProgress.fileStarts.size() >= 2);
            assertEquals(installProgress.fileStarts.size(),
                    installProgress.fileCompletes.size());
        }

        for (String url : urls) {
            assertEquals(1, h.fetcher.attemptsFor(url), "URL should be fetched once: " + url);
        }
        assertEquals(before, snapshot(pack));
        assertTrue(Files.isRegularFile(pack));
    }

    @Test
    @DisplayName("large .mrpack: many remote/override files, counters, progress callbacks")
    void importsLargeMrpack() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Large Pack")
                .versionId("9.0.0")
                .summary("Large summary")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        long expectedBytes = 0;
        for (int i = 0; i < 10; i++) {
            String content = "mod-" + i + "-" + "x".repeat(64);
            builder.addRemote("mods/m-" + i + ".jar", content);
            expectedBytes += content.getBytes(StandardCharsets.UTF_8).length;
        }
        for (int i = 0; i < 10; i++) {
            String content = "remote-config-" + i;
            builder.addRemote("config/remote-" + i + ".toml", content);
            expectedBytes += content.getBytes(StandardCharsets.UTF_8).length;
        }
        for (int i = 0; i < 3; i++) {
            String content = "remote-rp-" + i;
            builder.addRemote("resourcepacks/rp-" + i + ".zip", content);
            expectedBytes += content.getBytes(StandardCharsets.UTF_8).length;
        }
        for (int i = 0; i < 3; i++) {
            String content = "remote-shader-" + i;
            builder.addRemote("shaderpacks/sp-" + i + ".zip", content);
            expectedBytes += content.getBytes(StandardCharsets.UTF_8).length;
        }
        for (int i = 0; i < 2; i++) {
            String level = "level-" + i;
            builder.addRemote("saves/world-" + i + "/level.dat", level);
            expectedBytes += level.getBytes(StandardCharsets.UTF_8).length;
            String region = "region-" + i;
            builder.addRemote("saves/world-" + i + "/region/r.0.0.mca", region);
            expectedBytes += region.getBytes(StandardCharsets.UTF_8).length;
        }
        for (int i = 0; i < 2; i++) {
            String content = "datapack-" + i;
            builder.addRemote("datapacks/dp-" + i + ".zip", content);
            expectedBytes += content.getBytes(StandardCharsets.UTF_8).length;
        }
        for (int i = 0; i < 20; i++) {
            String content = "override-" + i;
            builder.override("config/ov-" + i + ".toml", content);
            expectedBytes += content.getBytes(StandardCharsets.UTF_8).length;
        }
        for (int i = 0; i < 4; i++) {
            String content = "local-rp-" + i;
            builder.override("resourcepacks/local-" + i + ".zip", content);
            expectedBytes += content.getBytes(StandardCharsets.UTF_8).length;
        }
        for (int i = 0; i < 2; i++) {
            String content = "local-shader-" + i;
            builder.override("shaderpacks/local-" + i + ".zip", content);
            expectedBytes += content.getBytes(StandardCharsets.UTF_8).length;
        }
        builder.override("saves/local-world/level.dat", "local-level");
        expectedBytes += "local-level".length();
        builder.override("saves/local-world/region/r.0.0.mca", "local-region");
        expectedBytes += "local-region".length();

        Path pack = builder.write(h.sourcePath("Large Pack.mrpack", false));
        Map<String, String> before = snapshot(pack);
        List<String> urls = remoteUrls(builder);
        assertEquals(32, urls.size());

        try (ImportSession session = h.service.open(pack)) {
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.MODRINTH_MRPACK, analysis.format());
            assertEquals(32, analysis.remoteFileCount());
            assertEquals(28, analysis.overrideFileCount());
            assertEquals(10, analysis.modCount());
            assertEquals(30, analysis.configCount());
            assertEquals(3, analysis.worldCount());
            assertTrue(analysis.criticalErrors().isEmpty());

            RecordingProgress progress = new RecordingProgress();
            RecordingInstallProgress installProgress = new RecordingInstallProgress();
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, progress, installProgress, () -> false);

            assertNotNull(report.profile());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertFalse(report.cancelled());
            assertEquals(32, report.downloaded());
            assertEquals(28, report.copied());
            assertEquals(0, report.skipped());
            assertEquals(0, report.failed());
            assertEquals(10, report.mods());
            assertEquals(30, report.configs());
            assertEquals(3, report.worlds());
            assertEquals(expectedBytes, report.bytes());
            assertTrue(report.criticalIssues().isEmpty());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            for (int i = 0; i < 10; i++) {
                assertEquals("mod-" + i + "-" + "x".repeat(64),
                        read(gameDir, "mods/m-" + i + ".jar"));
                assertEquals("override-" + i,
                        read(gameDir, "config/ov-" + i + ".toml"));
            }
            for (int i = 0; i < 2; i++) {
                assertEquals("level-" + i,
                        read(gameDir, "saves/world-" + i + "/level.dat"));
            }
            assertEquals("local-region",
                    read(gameDir, "saves/local-world/region/r.0.0.mca"));

            assertTrue(installProgress.starts.contains(32));
            assertTrue(installProgress.completes.stream().anyMatch(r ->
                    r.totalTasks() == 32 && r.downloaded() == 32
                            && r.failed() == 0));
            assertTrue(installProgress.fileCompletes.size()
                    >= 32 + 28);
            progress.stages.contains(ImportStage.DOWNLOADING);
            assertEquals(ImportStage.COMPLETE,
                    progress.stages.get(progress.stages.size() - 1));
        }

        for (String url : urls) {
            assertEquals(1, h.fetcher.attemptsFor(url));
        }
        assertEquals(before, snapshot(pack));
    }

    @Test
    @DisplayName("overrides: client-overrides win over overrides, downloads win last, server-overrides excluded")
    void appliesOverridePrecedence() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Overrides Pack")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        RemoteEntry shared = builder.addRemote("config/shared.txt", "remote");
        RemoteEntry downloaded = builder.addRemote("config/downloaded-after.txt", "downloaded");
        builder.override("config/shared.txt", "override")
                .override("config/only-override.txt", "only-override")
                .clientOverride("config/shared.txt", "client-override")
                .clientOverride("config/client-only.txt", "client-only")
                .serverOverride("config/server-only.toml", "server-value")
                .serverOverride("config/server-only-2.toml", "server-value-2");
        Path pack = builder.write(h.sourcePath("Overrides Pack.mrpack", false));
        Map<String, String> before = snapshot(pack);

        try (ImportSession session = h.service.open(pack)) {
            ImportAnalysis analysis = session.analyze();
            assertEquals(2, analysis.remoteFileCount());
            assertEquals(4, analysis.overrideFileCount());
            assertTrue(analysis.serverOverridesPresent());
            assertTrue(analysis.criticalErrors().isEmpty());

            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);

            assertNotNull(report.profile());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertEquals(2, report.downloaded());
            assertEquals(4, report.copied());
            assertEquals(0, report.failed());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertEquals("remote", read(gameDir, "config/shared.txt"));
            assertEquals("downloaded", read(gameDir, "config/downloaded-after.txt"));
            assertEquals("only-override", read(gameDir, "config/only-override.txt"));
            assertEquals("client-only", read(gameDir, "config/client-only.txt"));
            assertFalse(Files.exists(gameDir.resolve("config/server-only.toml")));
            assertFalse(Files.exists(gameDir.resolve("config/server-only-2.toml")));
            assertFalse(Files.exists(gameDir.resolve("server-overrides")));
            assertTrue(report.warnings().stream().anyMatch(
                    i -> i.severity() == ImportIssue.Severity.WARNING));
        }
        assertEquals(before, snapshot(pack));
        assertEquals(1, h.fetcher.attemptsFor(shared.url()));
        assertEquals(1, h.fetcher.attemptsFor(downloaded.url()));
    }

    @Test
    @DisplayName("flaky download: partial failure cleanup and retry succeeds")
    void retriesFlakyDownloadAndCleansPartialFiles() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Retry Pack")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        RemoteEntry flaky = builder.addRemote("mods/flaky.jar", "good-flaky");
        RemoteEntry stable = builder.addRemote("config/stable.toml", "stable");
        Path pack = builder.write(h.sourcePath("Retry Pack.mrpack", false));
        h.fetcher.failFirst(flaky.url(), 2);
        h.fetcher.writePartialOnFailure = true;

        try (ImportSession session = h.service.open(pack)) {
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);

            assertNotNull(report.profile());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertFalse(report.cancelled());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertEquals(2, report.downloaded());
            assertEquals(0, report.failed());
            assertTrue(report.criticalIssues().isEmpty());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertEquals("good-flaky", read(gameDir, "mods/flaky.jar"));
            assertEquals("stable", read(gameDir, "config/stable.toml"));
            assertNoPartFiles(gameDir);
        }

        assertEquals(3, h.fetcher.attemptsFor(flaky.url()));
        assertEquals(1, h.fetcher.attemptsFor(stable.url()));
    }

    @Test
    @DisplayName("permanently failing core file: partial report, critical issue, profile kept")
    void reportsPartialFailureForCoreDownload() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Broken Pack")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        RemoteEntry core = builder.addRemote("mods/core.jar", "core-payload");
        RemoteEntry ok = builder.addRemote("config/ok.toml", "ok");
        Path pack = builder.write(h.sourcePath("Broken Pack.mrpack", false));
        h.fetcher.failAlways(core.url());
        h.fetcher.writePartialOnFailure = true;

        try (ImportSession session = h.service.open(pack)) {
            RecordingProgress progress = new RecordingProgress();
            RecordingInstallProgress installProgress = new RecordingInstallProgress();
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, progress, installProgress, () -> false);

            assertNotNull(report.profile());
            assertFalse(report.success());
            assertTrue(report.partial());
            assertFalse(report.cancelled());
            assertEquals(ImportStage.ERROR, report.finalStage());
            assertEquals(1, report.downloaded());
            assertEquals(1, report.failed());
            assertFalse(report.errorMessage().isBlank());
            assertTrue(hasIssue(report.issues(), ImportIssue.Severity.CRITICAL,
                    "mods/core.jar"));
            assertTrue(progress.stages.contains(ImportStage.ERROR));
            assertTrue(installProgress.completes.stream().anyMatch(r ->
                    r.totalTasks() == 2 && r.downloaded() == 1
                            && r.failed() == 1));

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertFalse(Files.exists(gameDir.resolve("mods/core.jar")));
            assertNoPartFiles(gameDir);
            assertEquals("ok", read(gameDir, "config/ok.toml"));
            assertEquals(1, h.repository.loadProfiles().size());
            assertTrue(Files.isRegularFile(h.storage.clientJar(
                    report.profile().versionId())));
        }
        assertEquals(3, h.fetcher.attemptsFor(core.url()));
        assertEquals(1, h.fetcher.attemptsFor(ok.url()));
    }

    @Test
    @DisplayName("non-core download failure: warning only, success with partial flag")
    void nonCoreFailureIsNonCritical() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Warn Pack")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        RemoteEntry ok = builder.addRemote("config/ok.toml", "ok");
        RemoteEntry nonCore = builder.addRemote("custom/notes.txt", "notes");
        Path pack = builder.write(h.sourcePath("Warn Pack.mrpack", false));
        h.fetcher.failAlways(nonCore.url());

        try (ImportSession session = h.service.open(pack)) {
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);

            assertNotNull(report.profile());
            assertTrue(report.success());
            assertTrue(report.partial());
            assertFalse(report.cancelled());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertEquals(1, report.downloaded());
            assertEquals(1, report.failed());
            assertEquals("", report.errorMessage());
            assertTrue(report.criticalIssues().isEmpty());
            assertTrue(hasIssue(report.issues(), ImportIssue.Severity.WARNING,
                    "custom/notes.txt"));

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertEquals("ok", read(gameDir, "config/ok.toml"));
            assertFalse(Files.exists(gameDir.resolve("custom/notes.txt")));
        }
        assertEquals(3, h.fetcher.attemptsFor(nonCore.url()));
        assertEquals(1, h.fetcher.attemptsFor(ok.url()));
    }

    @Test
    @DisplayName("optional and unsupported client files are counted and skipped")
    void skipsOptionalAndUnsupportedFiles() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Optional Pack")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        RemoteEntry required = builder.addRemote("mods/required.jar", "req");
        RemoteEntry optional = builder.addOptionalRemote("mods/optional.jar", "opt");
        RemoteEntry unsupported = builder.addUnsupportedRemote("mods/unsupported.jar", "srv");
        Path pack = builder.write(h.sourcePath("Optional Pack.mrpack", false));

        try (ImportSession session = h.service.open(pack)) {
            ImportAnalysis analysis = session.analyze();
            assertEquals(1, analysis.remoteFileCount());
            assertEquals(2, analysis.optionalSkippedCount());
            assertTrue(analysis.criticalErrors().isEmpty());

            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);

            assertNotNull(report.profile());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertEquals(1, report.downloaded());
            assertEquals(2, report.skipped());
            assertEquals(0, report.failed());
            assertEquals(1, report.mods());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertEquals("req", read(gameDir, "mods/required.jar"));
            assertFalse(Files.exists(gameDir.resolve("mods/optional.jar")));
            assertFalse(Files.exists(gameDir.resolve("mods/unsupported.jar")));
        }
        assertEquals(1, h.fetcher.attemptsFor(required.url()));
        assertEquals(0, h.fetcher.attemptsFor(optional.url()));
        assertEquals(0, h.fetcher.attemptsFor(unsupported.url()));
    }

    @Test
    @DisplayName("checksum verification rejects a mismatching payload and cleans it")
    void rejectsHashMismatch() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Hash Pack")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        RemoteEntry bad = builder.addRemoteWithWrongSha1("mods/bad.jar",
                "actual bytes".getBytes(StandardCharsets.UTF_8));
        RemoteEntry good = builder.addRemote("mods/good.jar", "good bytes");
        Path pack = builder.write(h.sourcePath("Hash Pack.mrpack", false));

        try (ImportSession session = h.service.open(pack)) {
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);

            assertNotNull(report.profile());
            assertFalse(report.success());
            assertTrue(report.partial());
            assertEquals(ImportStage.ERROR, report.finalStage());
            assertEquals(1, report.downloaded());
            assertEquals(1, report.failed());
            assertTrue(hasIssue(report.issues(), ImportIssue.Severity.CRITICAL,
                    "mods/bad.jar"));
            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertFalse(Files.exists(gameDir.resolve("mods/bad.jar")));
            assertNoPartFiles(gameDir);
            assertEquals("good bytes", read(gameDir, "mods/good.jar"));
        }
        assertEquals(3, h.fetcher.attemptsFor(bad.url()));
        assertEquals(1, h.fetcher.attemptsFor(good.url()));
    }

    @Test
    @DisplayName("unsafe path in modrinth.index.json blocks import before profile creation")
    void rejectsUnsafeManifestPath() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Unsafe Manifest")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        builder.addRemote("../escape.txt", "escape");
        builder.override("config/x.toml", "x");
        Path pack = builder.write(h.sourcePath("Unsafe Manifest.mrpack", false));
        Map<String, String> before = snapshot(pack);

        try (ImportSession session = h.service.open(pack)) {
            ImportAnalysis analysis = session.analyze();
            assertTrue(analysis.hasCriticalErrors());
            assertFalse(analysis.criticalErrors().isEmpty());

            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);

            assertNull(report.profile());
            assertFalse(report.success());
            assertFalse(report.partial());
            assertFalse(report.cancelled());
            assertEquals(ImportStage.ERROR, report.finalStage());
            assertTrue(report.hasCriticalIssues());
            assertFalse(report.errorMessage().isBlank());
            assertTrue(h.repository.loadProfiles().isEmpty());
        }
        assertFalse(Files.exists(tempDir.resolve("escape.txt")));
        try (var stream = Files.walk(tempDir)) {
            assertFalse(stream.anyMatch(p -> p.getFileName().toString()
                    .equals("escape.txt")));
        }
        assertEquals(before, snapshot(pack));
    }

    @Test
    @DisplayName("zip-slip entry is rejected while opening the archive")
    void rejectsZipSlipEntry() throws Exception {
        Path zip = h.sourcePath("evil.zip", false);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("../evil.txt", "evil".getBytes(StandardCharsets.UTF_8));
        entries.put("pack/options.txt", "safe".getBytes(StandardCharsets.UTF_8));
        ImportTestSupport.writeZip(zip, entries);
        Map<String, String> before = snapshot(zip);

        assertThrows(ImportException.class, () -> h.service.open(zip));
        assertFalse(Files.exists(tempDir.resolve("evil.txt")));
        assertTrue(h.repository.loadProfiles().isEmpty());
        assertEquals(before, snapshot(zip));
    }

    @Test
    @DisplayName("corrupt, truncated, empty and unsupported sources are rejected")
    void rejectsCorruptEmptyAndUnsupportedSources() throws Exception {
        Path corrupt = h.sourcePath("corrupt.zip", false);
        Files.writeString(corrupt, "this is not a zip archive", StandardCharsets.UTF_8);
        assertThrows(ImportException.class, () -> h.service.open(corrupt));

        Path valid = h.sourcePath("valid-for-truncation.zip", false);
        ImportTestSupport.writeZipText(valid,
                Map.of("pack/config/a.toml", "x"));
        byte[] validBytes = Files.readAllBytes(valid);
        Path truncated = h.sourcePath("truncated.zip", false);
        Files.write(truncated, Arrays.copyOf(validBytes, validBytes.length / 2));
        assertThrows(ImportException.class, () -> h.service.open(truncated));

        Path emptyZip = h.sourcePath("empty.zip", false);
        ImportTestSupport.writeZip(emptyZip, Map.of());
        assertThrows(ImportException.class, () -> h.service.open(emptyZip));

        Path emptyDir = h.sourcePath("empty-folder", true);
        assertThrows(ImportException.class, () -> h.service.open(emptyDir));

        Path unsupported = h.sourcePath("notes.txt", false);
        Files.writeString(unsupported, "hello", StandardCharsets.UTF_8);
        assertThrows(ImportException.class, () -> h.service.open(unsupported));

        Path missing = tempDir.resolve("does-not-exist.mrpack");
        assertThrows(ImportException.class, () -> h.service.open(missing));
        assertTrue(h.repository.loadProfiles().isEmpty());
    }

    @Test
    @DisplayName("duplicate name is rejected; explicit AUTO_RENAME creates 'Name (2)'")
    void duplicateNameFailThenAutoRename() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        h.repository.createProfile(ModLoaderType.VANILLA, "", MC, MC,
                List.of(), "Dup Pack", 0);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Dup Pack")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        builder.addRemote("mods/a.jar", "a");
        builder.override("config/a.toml", "a");
        Path pack = builder.write(h.sourcePath("Dup Pack.mrpack", false));
        Map<String, String> before = snapshot(pack);

        try (ImportSession session = h.service.open(pack)) {
            ImportReport fail = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(fail.profile());
            assertFalse(fail.success());
            assertFalse(fail.partial());
            assertEquals(ImportStage.ERROR, fail.finalStage());
            assertTrue(fail.hasCriticalIssues());
            assertEquals(1, h.repository.loadProfiles().size());

            // Case-insensitive duplicate is rejected too.
            ImportReport caseFail = session.execute(
                    new ImportOptions("dUp PaCk", "", null, "", "",
                            ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(caseFail.profile());
            assertFalse(caseFail.success());
            assertEquals(1, h.repository.loadProfiles().size());

            ImportReport renamed = session.execute(
                    new ImportOptions("Dup Pack", "", null, "", "",
                            ImportOptions.DuplicatePolicy.AUTO_RENAME),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNotNull(renamed.profile());
            assertTrue(renamed.success());
            assertFalse(renamed.partial());
            assertEquals(ImportStage.COMPLETE, renamed.finalStage());
            assertEquals("Dup Pack (2)", renamed.profile().name());
            assertTrue(renamed.issues().stream().anyMatch(
                    i -> i.severity() == ImportIssue.Severity.INFO));
            assertTrue(renamed.criticalIssues().isEmpty());
            assertEquals(2, h.repository.loadProfiles().size());
            assertTrue(h.repository.loadProfiles().stream()
                    .anyMatch(p -> p.name().equals("Dup Pack")
                            && p.loaderType() == ModLoaderType.VANILLA));
            Path gameDir = h.repository.resolveGameDir(renamed.profile());
            assertEquals("a", read(gameDir, "mods/a.jar"));
            assertEquals("a", read(gameDir, "config/a.toml"));
        }
        assertEquals(before, snapshot(pack));
    }

    @Test
    @DisplayName("unknown loader dependency requires manual choice; default fails critically")
    void unknownManifestLoaderRequiresManualChoice() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Unknown Loader Pack")
                .mc(MC)
                .loader("mystery-loader", "1.2.3");
        builder.override("config/x.toml", "x");
        Path pack = builder.write(h.sourcePath("Unknown Loader Pack.mrpack", false));

        try (ImportSession session = h.service.open(pack)) {
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.MODRINTH_MRPACK, analysis.format());
            assertEquals(MC, analysis.minecraftVersion());
            assertNull(analysis.loaderType());
            assertTrue(analysis.needsManualLoader());
            assertFalse(analysis.warnings().isEmpty());
            assertTrue(analysis.criticalErrors().isEmpty());

            ImportReport failed = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(failed.profile());
            assertFalse(failed.success());
            assertEquals(ImportStage.ERROR, failed.finalStage());
            assertTrue(failed.hasCriticalIssues());
            assertTrue(h.repository.loadProfiles().isEmpty());

            ImportReport manual = session.execute(
                    new ImportOptions("", "", ModLoaderType.FABRIC,
                            FABRIC_VER, "", ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNotNull(manual.profile());
            assertTrue(manual.success());
            assertEquals(ImportStage.COMPLETE, manual.finalStage());
            assertEquals(ModLoaderType.FABRIC, manual.profile().loaderType());
            assertEquals(FABRIC_VER, manual.profile().loaderVersion());
            assertEquals(MC, manual.profile().minecraftVersion());
            Path gameDir = h.repository.resolveGameDir(manual.profile());
            assertEquals("x", read(gameDir, "config/x.toml"));
            assertEquals(1, h.repository.loadProfiles().size());
        }
    }

    @Test
    @DisplayName("cancellation before start creates nothing and reports CANCELLED")
    void cancellationBeforeStart() throws Exception {
        Path folder = h.sourcePath("cancel-folder", true);
        ImportTestSupport.writeFile(folder, ".minecraft/config/x.toml", "x");
        Map<String, String> before = snapshot(folder);

        try (ImportSession session = h.service.open(folder)) {
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> true);
            assertNull(report.profile());
            assertTrue(report.cancelled());
            assertFalse(report.success());
            assertFalse(report.partial());
            assertEquals(ImportStage.CANCELLED, report.finalStage());
            assertTrue(h.repository.loadProfiles().isEmpty());
        }
        assertEquals(before, snapshot(folder));
    }

    @Test
    @DisplayName("cancellation mid-download keeps profile and files already imported")
    void cancellationMidImportReportsPartialProgress() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        MrpackBuilder builder = new MrpackBuilder(h.fetcher)
                .name("Cancel Pack")
                .mc(MC)
                .loader("fabric-loader", FABRIC_VER);
        RemoteEntry first = builder.addRemote("mods/first.jar", "first");
        RemoteEntry second = builder.addRemote("mods/second.jar", "second");
        RemoteEntry third = builder.addRemote("config/third.toml", "third");
        Path pack = builder.write(h.sourcePath("Cancel Pack.mrpack", false));
        Map<String, String> before = snapshot(pack);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        h.fetcher.afterSuccess(first.url(), () -> cancelled.set(true));

        try (ImportSession session = h.service.open(pack)) {
            RecordingProgress progress = new RecordingProgress();
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, progress,
                    new RecordingInstallProgress(), cancelled::get);

            assertNotNull(report.profile());
            assertTrue(report.cancelled());
            assertFalse(report.success());
            assertTrue(report.partial());
            assertEquals(ImportStage.CANCELLED, report.finalStage());
            assertEquals(1, report.downloaded());
            assertEquals(0, report.failed());
            assertFalse(progress.stages.contains(ImportStage.COMPLETE));
            assertTrue(report.issues().stream().anyMatch(
                    i -> i.severity() == ImportIssue.Severity.WARNING));

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertEquals("first", read(gameDir, "mods/first.jar"));
            assertFalse(Files.exists(gameDir.resolve("mods/second.jar")));
            assertFalse(Files.exists(gameDir.resolve("config/third.toml")));
            assertEquals(1, h.repository.loadProfiles().size());
            assertTrue(Files.isRegularFile(h.storage.clientJar(
                    report.profile().versionId())));
        }
        assertEquals(1, h.fetcher.attemptsFor(first.url()));
        assertEquals(0, h.fetcher.attemptsFor(second.url()));
        assertEquals(0, h.fetcher.attemptsFor(third.url()));
        assertEquals(before, snapshot(pack));
    }

    private static List<String> remoteUrls(MrpackBuilder builder) {
        List<String> urls = new java.util.ArrayList<>();
        for (var elem : builder.indexJson().getAsJsonArray("files")) {
            var downloads = elem.getAsJsonObject().getAsJsonArray("downloads");
            urls.add(downloads.get(0).getAsString());
        }
        return urls;
    }

    private static boolean hasIssue(List<ImportIssue> issues,
                                    ImportIssue.Severity severity, String path) {
        return issues.stream().anyMatch(i ->
                i.severity() == severity && i.path().equals(path));
    }

    private static void assertNoPartFiles(Path dir) throws IOException {
        try (var stream = Files.walk(dir)) {
            assertEquals(0, stream.filter(p -> p.getFileName().toString()
                    .endsWith(".part")).count());
        }
    }
}
