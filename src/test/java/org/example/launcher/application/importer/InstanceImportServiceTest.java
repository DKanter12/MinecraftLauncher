package org.example.launcher.application.importer;

import static org.example.launcher.application.importer.ImportTestSupport.FABRIC_VER;
import static org.example.launcher.application.importer.ImportTestSupport.FORGE_VER;
import static org.example.launcher.application.importer.ImportTestSupport.MC;
import static org.example.launcher.application.importer.ImportTestSupport.NEOFORGE_VER;
import static org.example.launcher.application.importer.ImportTestSupport.read;
import static org.example.launcher.application.importer.ImportTestSupport.snapshot;
import static org.example.launcher.application.importer.ImportTestSupport.writeFile;
import static org.example.launcher.application.importer.ImportTestSupport.writeZip;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.example.launcher.application.importer.ImportTestSupport.Harness;
import org.example.launcher.application.importer.ImportTestSupport.RecordingInstallProgress;
import org.example.launcher.application.importer.ImportTestSupport.RecordingProgress;
import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModLoaderVersion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("Universal import: ZIP/folder/launcher formats and metadata")
class InstanceImportServiceTest {

    @TempDir
    Path tempDir;

    private Harness h;

    @BeforeEach
    void setUp() {
        h = new Harness(tempDir);
    }

    @Test
    @DisplayName("generic nested ZIP: .minecraft wrapper, fallback name, mod metadata, manual loader version")
    void importsNestedGenericZip() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        byte[] modJar = ImportTestSupport.fabricModJar("examplemod", MC);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        String contentPrefix = "My Export/.minecraft/";
        entries.put(contentPrefix + "mods/example.jar", modJar);
        entries.put(contentPrefix + "config/client.toml", utf8("client=1"));
        entries.put(contentPrefix + "defaultconfigs/default.toml", utf8("default=1"));
        entries.put(contentPrefix + "saves/World One/level.dat", utf8("level-data"));
        entries.put(contentPrefix + "saves/World One/region/r.0.0.mca", utf8("region-data"));
        entries.put(contentPrefix + "options.txt", utf8("lang:en_us\n"));
        entries.put(contentPrefix + "servers.dat", utf8("servers-data"));
        entries.put(contentPrefix + "optionsshaders.txt", utf8("shader-options"));
        entries.put(contentPrefix + "resourcepacks/rp.zip", utf8("rp-data"));
        entries.put(contentPrefix + "shaderpacks/sp.zip", utf8("sp-data"));
        entries.put(contentPrefix + "datapacks/dp.zip", utf8("dp-data"));
        entries.put(contentPrefix + "screenshots/shot.png", utf8("shot-data"));
        entries.put(contentPrefix + "custom/extra.bin", utf8("extra-data"));
        // Runtime/launcher data that must not be counted or copied.
        entries.put(contentPrefix + "logs/latest.log", utf8("log"));
        entries.put(contentPrefix + "versions/1.21.1/1.21.1.json",
                utf8("{\"id\":\"1.21.1\"}"));
        entries.put(contentPrefix + ".DS_Store", utf8("ds"));
        entries.put(contentPrefix + "Thumbs.db", utf8("thumbs"));
        entries.put(contentPrefix + "__MACOSX/._junk", utf8("junk"));
        entries.put("My Export/outside-minecraft.txt", utf8("not content"));
        List<String> copiedPaths = List.of(
                "mods/example.jar", "config/client.toml",
                "defaultconfigs/default.toml", "saves/World One/level.dat",
                "saves/World One/region/r.0.0.mca", "options.txt",
                "servers.dat", "optionsshaders.txt", "resourcepacks/rp.zip",
                "shaderpacks/sp.zip", "datapacks/dp.zip",
                "screenshots/shot.png", "custom/extra.bin");
        long expectedBytes = 0;
        for (String rel : copiedPaths) {
            expectedBytes += entries.get(contentPrefix + rel).length;
        }

        Path zip = h.sourcePath("My Export.zip", false);
        writeZip(zip, entries);
        Map<String, String> before = snapshot(zip);

        try (ImportSession session = h.service.open(zip)) {
            assertEquals(List.of("My Export"), session.candidateRoots());
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.GENERIC_ZIP, analysis.format());
            assertEquals("My Export", analysis.packRoot());
            assertEquals(".minecraft", analysis.contentRoot());
            assertTrue(analysis.copyContent());
            assertEquals("My Export", analysis.name());
            assertEquals("", analysis.version());
            assertEquals("", analysis.description());
            assertEquals(MC, analysis.minecraftVersion());
            assertEquals(ModLoaderType.FABRIC, analysis.loaderType());
            assertEquals("", analysis.loaderVersion());
            assertFalse(analysis.loaderVersionKnown());
            assertTrue(analysis.needsManualLoader());
            assertFalse(analysis.needsManualMinecraftVersion());
            assertTrue(analysis.components().contains("minecraft:" + MC));
            assertFalse(analysis.components().contains("fabric:" + FABRIC_VER));
            assertEquals(1, analysis.modCount());
            assertEquals(2, analysis.configCount());
            assertEquals(1, analysis.worldCount());
            assertEquals(copiedPaths.size(), analysis.fileCount());
            assertEquals(expectedBytes, analysis.totalBytes());
            assertFalse(analysis.serverOverridesPresent());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertTrue(analysis.warnings().contains(
                    LangHelper.tr("import.warn.loader_version_unknown")));

            RecordingProgress progress = new RecordingProgress();
            RecordingInstallProgress installProgress = new RecordingInstallProgress();
            ImportReport report = session.execute(
                    new ImportOptions("", "", null, FABRIC_VER, "",
                            ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, progress, installProgress, () -> false);

            assertNotNull(report.profile());
            assertEquals(ImportFormat.GENERIC_ZIP, report.format());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertFalse(report.cancelled());
            assertEquals("", report.errorMessage());
            assertEquals(0, report.downloaded());
            assertEquals(copiedPaths.size(), report.copied());
            assertEquals(0, report.skipped());
            assertEquals(0, report.failed());
            assertEquals(1, report.mods());
            assertEquals(2, report.configs());
            assertEquals(1, report.worlds());
            assertEquals(expectedBytes, report.bytes());
            assertTrue(report.criticalIssues().isEmpty());
            assertEquals("My Export", report.profile().name());
            assertEquals(ModLoaderType.FABRIC, report.profile().loaderType());
            assertEquals(FABRIC_VER, report.profile().loaderVersion());
            assertEquals(MC, report.profile().minecraftVersion());
            assertEquals(new ModLoaderVersion(ModLoaderType.FABRIC, FABRIC_VER,
                            MC, true, null).installedVersionId(),
                    report.profile().versionId());
            assertEquals(1, h.repository.loadProfiles().size());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertCopied(gameDir, copiedPaths);
            assertArrayEquals(modJar,
                    Files.readAllBytes(gameDir.resolve("mods/example.jar")));
            assertEquals("lang:en_us\n", read(gameDir, "options.txt"));
            assertEquals("level-data",
                    read(gameDir, "saves/World One/level.dat"));
            assertEquals("shot-data", read(gameDir, "screenshots/shot.png"));
            assertEquals("extra-data", read(gameDir, "custom/extra.bin"));
            assertAbsent(gameDir, "logs/latest.log", "versions",
                    ".DS_Store", "Thumbs.db", "__MACOSX",
                    "outside-minecraft.txt", "My Export");

            assertTrue(progress.stages.contains(ImportStage.ANALYZING));
            assertTrue(progress.stages.contains(ImportStage.COPYING));
            assertEquals(ImportStage.COMPLETE,
                    progress.stages.get(progress.stages.size() - 1));
            assertTrue(installProgress.starts.contains(copiedPaths.size()));
            assertTrue(installProgress.completes.stream().anyMatch(r ->
                    r.totalTasks() == copiedPaths.size()
                            && r.downloaded() == copiedPaths.size()
                            && r.failed() == 0));
        }
        assertEquals(before, snapshot(zip));
        assertTrue(Files.isRegularFile(zip));
    }

    @Test
    @DisplayName("multiple candidate roots require explicit selection before execution")
    void requiresExplicitCandidateSelection() throws Exception {
        h.installVersion(ModLoaderType.VANILLA, MC, "");
        Path zip = h.sourcePath("multi-pack.zip", false);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("Wrapper/Pack A/config/a.toml", utf8("from-a"));
        entries.put("Wrapper/Pack B/options.txt", utf8("from-b"));
        writeZip(zip, entries);
        Map<String, String> before = snapshot(zip);

        try (ImportSession session = h.service.open(zip)) {
            assertEquals(List.of("Wrapper/Pack A", "Wrapper/Pack B"),
                    session.candidateRoots());
            ImportAnalysis first = session.analyze();
            assertEquals("Wrapper/Pack A", first.packRoot());
            assertTrue(first.ambiguous());
            assertEquals(2, first.candidates().size());
            assertEquals("Wrapper/Pack A", first.candidates().get(0).root());
            assertEquals("Pack A", first.candidates().get(0).name());
            assertEquals("Wrapper/Pack B", first.candidates().get(1).root());
            assertEquals("Pack B", first.candidates().get(1).name());
            assertEquals("Pack A", first.name());

            ImportAnalysis second = session.analyze("Wrapper/Pack B");
            assertEquals("Wrapper/Pack B", second.packRoot());
            assertEquals("Pack B", second.name());
            assertEquals("", second.contentRoot());
            assertEquals(ImportFormat.GENERIC_ZIP, second.format());
            assertEquals(1, second.fileCount());
            assertTrue(second.ambiguous());
            assertEquals(first.packRoot(), session.analyze("").packRoot());
            assertThrows(ImportException.class,
                    () -> session.analyze("Wrapper/Pack C"));

            ImportReport ambiguous = session.execute(
                    new ImportOptions("", "", null, "", MC,
                            ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(ambiguous.profile());
            assertFalse(ambiguous.success());
            assertFalse(ambiguous.partial());
            assertFalse(ambiguous.cancelled());
            assertTrue(ambiguous.hasCriticalIssues());
            assertFalse(ambiguous.errorMessage().isBlank());
            assertTrue(h.repository.loadProfiles().isEmpty());

            ImportReport unknownRoot = session.execute(
                    new ImportOptions("", "Wrapper/Pack C", null, "", MC,
                            ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(unknownRoot.profile());
            assertFalse(unknownRoot.success());
            assertTrue(unknownRoot.hasCriticalIssues());
            assertTrue(h.repository.loadProfiles().isEmpty());

            ImportReport selected = session.execute(
                    new ImportOptions("", "Wrapper/Pack B", null, "", MC,
                            ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNotNull(selected.profile());
            assertEquals(ImportStage.COMPLETE, selected.finalStage());
            assertTrue(selected.success());
            assertFalse(selected.partial());
            assertEquals(1, selected.copied());
            assertEquals(0, selected.failed());
            assertEquals("Pack B", selected.profile().name());
            assertEquals(ModLoaderType.VANILLA,
                    selected.profile().loaderType());
            assertEquals(MC, selected.profile().minecraftVersion());
            assertEquals(MC, selected.profile().versionId());
            assertEquals(1, h.repository.loadProfiles().size());

            Path gameDir = h.repository.resolveGameDir(selected.profile());
            assertEquals("from-b", read(gameDir, "options.txt"));
            assertFalse(Files.exists(gameDir.resolve("config/a.toml")));
            assertFalse(Files.exists(gameDir.resolve("Wrapper")));
            assertFalse(Files.exists(gameDir.resolve("Pack B")));
        }
        assertEquals(before, snapshot(zip));
    }

    @Test
    @DisplayName("Prism Launcher export ZIP: Forge metadata, gameDir content, exclusions, icon")
    void importsPrismExportArchive() throws Exception {
        h.installVersion(ModLoaderType.FORGE, MC, FORGE_VER);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        byte[] iconBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47,
                10, 20, 30, 40};
        byte[] modJar = ImportTestSupport.plainJar();
        entries.put("Prism Pack/instance.cfg", utf8(
                "InstanceType=OneSix\nname=Prism Pack\npackVersion=2.3.4\n"
                        + "gameDir=.minecraft\n"));
        entries.put("Prism Pack/mmc-pack.json", utf8("""
                {
                  "formatVersion": 1,
                  "components": [
                    { "uid": "net.minecraft", "version": "1.21.1" },
                    { "uid": "net.minecraftforge", "version": "47.4.10" }
                  ]
                }
                """));
        entries.put("Prism Pack/icon.png", iconBytes);

        String prefix = "Prism Pack/.minecraft/";
        entries.put(prefix + "mods/forge-mod.jar", modJar);
        entries.put(prefix + "config/prism.toml", utf8("prism=yes"));
        entries.put(prefix + "defaultconfigs/prism-default.toml", utf8("d=1"));
        entries.put(prefix + "saves/Prism World/level.dat", utf8("prism-world"));
        entries.put(prefix + "saves/Prism World/region/r.0.0.mca",
                utf8("prism-region"));
        entries.put(prefix + "resourcepacks/pack.zip", utf8("rp"));
        entries.put(prefix + "shaderpacks/shader.zip", utf8("shader"));
        entries.put(prefix + "datapacks/dp.zip", utf8("dp"));
        entries.put(prefix + "screenshots/screen.png", utf8("screen"));
        entries.put(prefix + "options.txt", utf8("lang:en_us\n"));
        entries.put(prefix + "servers.dat", utf8("servers"));
        entries.put(prefix + "optionsshaders.txt", utf8("opt-shaders"));
        entries.put(prefix + "unknown/notes.txt", utf8("unknown"));
        // Runtime/launcher data inside the game directory.
        entries.put(prefix + "logs/latest.log", utf8("log"));
        entries.put(prefix + "crash-reports/crash.txt", utf8("crash"));
        entries.put(prefix + "versions/1.21.1/1.21.1.json",
                utf8("{\"id\":\"1.21.1\"}"));
        entries.put(prefix + "libraries/foo/bar.jar", utf8("lib"));
        entries.put(prefix + "assets/indexes/1.21.1.json", utf8("{}"));
        entries.put(prefix + "natives/lwjgl.dll", utf8("native"));
        entries.put(prefix + "webcache/cache.txt", utf8("cache"));
        entries.put(prefix + ".mixin.out/out.txt", utf8("mixin"));
        entries.put(prefix + "server-overrides/config/server.toml",
                utf8("server"));
        entries.put(prefix + "__MACOSX/._file", utf8("mac"));
        entries.put(prefix + ".DS_Store", utf8("ds"));
        entries.put(prefix + "Thumbs.db", utf8("thumbs"));
        entries.put(prefix + "config/.DS_Store", utf8("ds2"));
        // Launcher data outside the game directory.
        entries.put("Prism Pack/logs/launcher.log", utf8("launcher-log"));
        entries.put("Prism Pack/patches/net.minecraftforge.json", utf8("{}"));
        entries.put("Prism Pack/server-overrides/config/server2.toml",
                utf8("server2"));

        List<String> copiedPaths = List.of(
                "mods/forge-mod.jar", "config/prism.toml",
                "defaultconfigs/prism-default.toml",
                "saves/Prism World/level.dat",
                "saves/Prism World/region/r.0.0.mca",
                "resourcepacks/pack.zip", "shaderpacks/shader.zip",
                "datapacks/dp.zip", "screenshots/screen.png",
                "options.txt", "servers.dat", "optionsshaders.txt",
                "unknown/notes.txt");
        long expectedBytes = 0;
        for (String rel : copiedPaths) {
            expectedBytes += entries.get(prefix + rel).length;
        }

        Path zip = h.sourcePath("Prism Pack.zip", false);
        writeZip(zip, entries);
        Map<String, String> before = snapshot(zip);

        try (ImportSession session = h.service.open(zip)) {
            assertEquals(List.of("Prism Pack"), session.candidateRoots());
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.PRISM_INSTANCE, analysis.format());
            assertEquals("Prism Pack", analysis.packRoot());
            assertEquals(".minecraft", analysis.contentRoot());
            assertEquals("Prism Pack", analysis.name());
            assertEquals("2.3.4", analysis.version());
            assertEquals(MC, analysis.minecraftVersion());
            assertEquals(ModLoaderType.FORGE, analysis.loaderType());
            assertEquals(FORGE_VER, analysis.loaderVersion());
            assertTrue(analysis.loaderVersionKnown());
            assertFalse(analysis.needsManualLoader());
            assertTrue(analysis.components().contains("minecraft:" + MC));
            assertTrue(analysis.components().contains("forge:" + FORGE_VER));
            assertEquals(1, analysis.modCount());
            assertEquals(2, analysis.configCount());
            assertEquals(1, analysis.worldCount());
            assertEquals(copiedPaths.size(), analysis.fileCount());
            assertEquals(expectedBytes, analysis.totalBytes());
            assertTrue(analysis.hasIcon());
            assertEquals("png", analysis.iconExtension());
            assertArrayEquals(iconBytes, analysis.iconBytes());
            assertTrue(analysis.serverOverridesPresent());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertTrue(analysis.warnings().contains(
                    LangHelper.tr("import.warn.server_overrides")));

            RecordingProgress progress = new RecordingProgress();
            RecordingInstallProgress installProgress = new RecordingInstallProgress();
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, progress, installProgress, () -> false);

            assertNotNull(report.profile());
            assertEquals(ImportFormat.PRISM_INSTANCE, report.format());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertFalse(report.cancelled());
            assertEquals(0, report.downloaded());
            assertEquals(copiedPaths.size(), report.copied());
            assertEquals(0, report.skipped());
            assertEquals(0, report.failed());
            assertEquals(1, report.mods());
            assertEquals(2, report.configs());
            assertEquals(1, report.worlds());
            assertEquals(expectedBytes, report.bytes());
            assertTrue(report.criticalIssues().isEmpty());
            assertTrue(report.warnings().stream().anyMatch(i ->
                    i.message().equals(
                            LangHelper.tr("import.warn.server_overrides"))));
            assertEquals("Prism Pack", report.profile().name());
            assertEquals(ModLoaderType.FORGE, report.profile().loaderType());
            assertEquals(FORGE_VER, report.profile().loaderVersion());
            assertEquals(MC, report.profile().minecraftVersion());
            assertEquals(new ModLoaderVersion(ModLoaderType.FORGE, FORGE_VER,
                            MC, true, null).installedVersionId(),
                    report.profile().versionId());
            assertEquals(1, h.repository.loadProfiles().size());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertCopied(gameDir, copiedPaths);
            assertEquals("prism=yes", read(gameDir, "config/prism.toml"));
            assertEquals("prism-world",
                    read(gameDir, "saves/Prism World/level.dat"));
            assertArrayEquals(modJar,
                    Files.readAllBytes(gameDir.resolve("mods/forge-mod.jar")));
            assertArrayEquals(iconBytes,
                    Files.readAllBytes(gameDir.resolve("launcher-icon.png")));
            assertAbsent(gameDir, "logs/latest.log", "crash-reports",
                    "versions", "libraries", "assets", "natives", "webcache",
                    ".mixin.out", "server-overrides", "__MACOSX",
                    ".DS_Store", "Thumbs.db", "config/.DS_Store",
                    "instance.cfg", "mmc-pack.json", "patches",
                    "logs/launcher.log", "icon.png");

            assertTrue(progress.stages.contains(ImportStage.COPYING));
            assertEquals(ImportStage.COMPLETE,
                    progress.stages.get(progress.stages.size() - 1));
            assertTrue(installProgress.starts.contains(copiedPaths.size()));
            assertTrue(installProgress.completes.stream().anyMatch(r ->
                    r.totalTasks() == copiedPaths.size()
                            && r.downloaded() == copiedPaths.size()
                            && r.failed() == 0));
        }
        assertEquals(before, snapshot(zip));
    }

    @Test
    @DisplayName("Prism instance folder: NeoForge component, default .minecraft content root")
    void importsPrismFolderWithNeoForge() throws Exception {
        h.installVersion(ModLoaderType.NEOFORGE, MC, NEOFORGE_VER);
        Path folder = h.sourcePath("Prism Folder NeoForge", true);
        writeFile(folder, "instance.cfg",
                "InstanceType=OneSix\nname=Prism Folder NeoForge\n"
                        + "packVersion=5.0\n");
        writeFile(folder, "mmc-pack.json", """
                {
                  "formatVersion": 1,
                  "components": [
                    { "uid": "net.minecraft", "version": "1.21.1" },
                    { "uid": "net.neoforged", "version": "20.4.10" }
                  ]
                }
                """);
        writeFile(folder, ".minecraft/mods/neo.jar",
                ImportTestSupport.plainJar());
        writeFile(folder, ".minecraft/config/neo.toml", "neo=yes");
        writeFile(folder, ".minecraft/options.txt", "lang:en_us\n");
        writeFile(folder, ".minecraft/logs/latest.log", "log");
        Map<String, String> before = snapshot(folder);

        try (ImportSession session = h.service.open(folder)) {
            assertEquals(List.of(""), session.candidateRoots());
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.PRISM_INSTANCE, analysis.format());
            assertEquals("", analysis.packRoot());
            assertEquals(".minecraft", analysis.contentRoot());
            assertEquals("Prism Folder NeoForge", analysis.name());
            assertEquals("5.0", analysis.version());
            assertEquals(MC, analysis.minecraftVersion());
            assertEquals(ModLoaderType.NEOFORGE, analysis.loaderType());
            assertEquals(NEOFORGE_VER, analysis.loaderVersion());
            assertTrue(analysis.loaderVersionKnown());
            assertFalse(analysis.needsManualLoader());
            assertTrue(analysis.components().contains("minecraft:" + MC));
            assertTrue(analysis.components().contains(
                    "neoforge:" + NEOFORGE_VER));
            assertEquals(1, analysis.modCount());
            assertEquals(1, analysis.configCount());
            assertEquals(0, analysis.worldCount());
            assertEquals(3, analysis.fileCount());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertTrue(analysis.warnings().isEmpty());

            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);

            assertNotNull(report.profile());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertEquals(3, report.copied());
            assertEquals(0, report.failed());
            assertEquals(1, report.mods());
            assertEquals(1, report.configs());
            assertEquals("Prism Folder NeoForge", report.profile().name());
            assertEquals(ModLoaderType.NEOFORGE,
                    report.profile().loaderType());
            assertEquals(NEOFORGE_VER, report.profile().loaderVersion());
            assertEquals(MC, report.profile().minecraftVersion());
            assertEquals(new ModLoaderVersion(ModLoaderType.NEOFORGE,
                            NEOFORGE_VER, MC, true, null).installedVersionId(),
                    report.profile().versionId());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertCopied(gameDir, List.of("mods/neo.jar",
                    "config/neo.toml", "options.txt"));
            assertEquals("neo=yes", read(gameDir, "config/neo.toml"));
            assertAbsent(gameDir, "instance.cfg", "mmc-pack.json",
                    "logs/latest.log");
        }
        assertEquals(before, snapshot(folder));
    }

    @Test
    @DisplayName("Modrinth App instance folder: profile.json, minecraft/ content, exclusions, icon")
    void importsModrinthAppFolder() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        Path folder = h.sourcePath("Modrinth App Instance", true);
        writeFile(folder, "profile.json", """
                {
                  "name": "Modrinth App Pack",
                  "version": "1.2.0",
                  "description": "Imported from Modrinth App",
                  "game_version": "1.21.1",
                  "loader": "fabric",
                  "loader_version": "0.16.9"
                }
                """);
        byte[] iconBytes = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47,
                1, 2, 3, 4, 5};
        writeFile(folder, "icon.png", iconBytes);

        String prefix = "minecraft/";
        byte[] modJar = ImportTestSupport.fabricModJar("appmod", MC);
        writeFile(folder, prefix + "mods/app-mod.jar", modJar);
        writeFile(folder, prefix + "config/app.toml", "app=1");
        writeFile(folder, prefix + "defaultconfigs/app-default.toml", "d=2");
        writeFile(folder, prefix + "saves/App World/level.dat", "app-world");
        writeFile(folder, prefix + "resourcepacks/rp.zip", "rp");
        writeFile(folder, prefix + "shaderpacks/sp.zip", "sp");
        writeFile(folder, prefix + "datapacks/dp.zip", "dp");
        writeFile(folder, prefix + "screenshots/shot.png", "shot");
        writeFile(folder, prefix + "options.txt", "lang:en_us\n");
        writeFile(folder, prefix + "servers.dat", "servers");
        writeFile(folder, prefix + "optionsshaders.txt", "opt-shaders");
        writeFile(folder, prefix + "custom/unknown.txt", "unknown");
        // Excluded runtime data.
        writeFile(folder, prefix + "logs/latest.log", "log");
        writeFile(folder, prefix + "crash-reports/crash.txt", "crash");
        writeFile(folder, prefix + "versions/1.21.1/1.21.1.json",
                "{\"id\":\"1.21.1\"}");
        writeFile(folder, prefix + "libraries/lib.jar", "lib");
        writeFile(folder, prefix + "assets/index.json", "{}");
        writeFile(folder, prefix + "natives/native.dll", "native");
        writeFile(folder, prefix + "webcache/cache.bin", "cache");
        writeFile(folder, prefix + ".mixin.out/out.txt", "mixin");
        writeFile(folder, prefix + "server-overrides/config/server.toml",
                "server");
        writeFile(folder, prefix + "__MACOSX/._meta", "mac");
        writeFile(folder, prefix + ".DS_Store", "ds");
        writeFile(folder, prefix + "Thumbs.db", "thumbs");

        List<String> copiedPaths = List.of(
                "mods/app-mod.jar", "config/app.toml",
                "defaultconfigs/app-default.toml",
                "saves/App World/level.dat", "resourcepacks/rp.zip",
                "shaderpacks/sp.zip", "datapacks/dp.zip",
                "screenshots/shot.png", "options.txt", "servers.dat",
                "optionsshaders.txt", "custom/unknown.txt");
        Path contentRoot = folder.resolve("minecraft");
        long expectedBytes = sumSizes(contentRoot, copiedPaths);
        Map<String, String> before = snapshot(folder);

        try (ImportSession session = h.service.open(folder)) {
            assertEquals(List.of(""), session.candidateRoots());
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.MODRINTH_APP, analysis.format());
            assertEquals("", analysis.packRoot());
            assertEquals("minecraft", analysis.contentRoot());
            assertEquals("Modrinth App Pack", analysis.name());
            assertEquals("1.2.0", analysis.version());
            assertEquals("Imported from Modrinth App", analysis.description());
            assertEquals(MC, analysis.minecraftVersion());
            assertEquals(ModLoaderType.FABRIC, analysis.loaderType());
            assertEquals(FABRIC_VER, analysis.loaderVersion());
            assertTrue(analysis.loaderVersionKnown());
            assertFalse(analysis.needsManualLoader());
            assertTrue(analysis.components().contains("minecraft:" + MC));
            assertTrue(analysis.components().contains("fabric:" + FABRIC_VER));
            assertEquals(1, analysis.modCount());
            assertEquals(2, analysis.configCount());
            assertEquals(1, analysis.worldCount());
            assertEquals(copiedPaths.size(), analysis.fileCount());
            assertEquals(expectedBytes, analysis.totalBytes());
            assertTrue(analysis.hasIcon());
            assertArrayEquals(iconBytes, analysis.iconBytes());
            assertTrue(analysis.serverOverridesPresent());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertTrue(analysis.warnings().contains(
                    LangHelper.tr("import.warn.server_overrides")));

            RecordingProgress progress = new RecordingProgress();
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, progress,
                    new RecordingInstallProgress(), () -> false);

            assertNotNull(report.profile());
            assertEquals(ImportFormat.MODRINTH_APP, report.format());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertFalse(report.cancelled());
            assertEquals(0, report.downloaded());
            assertEquals(copiedPaths.size(), report.copied());
            assertEquals(0, report.skipped());
            assertEquals(0, report.failed());
            assertEquals(1, report.mods());
            assertEquals(2, report.configs());
            assertEquals(1, report.worlds());
            assertEquals(expectedBytes, report.bytes());
            assertTrue(report.criticalIssues().isEmpty());
            assertEquals("Modrinth App Pack", report.profile().name());
            assertEquals(ModLoaderType.FABRIC, report.profile().loaderType());
            assertEquals(FABRIC_VER, report.profile().loaderVersion());
            assertEquals(MC, report.profile().minecraftVersion());
            assertEquals(new ModLoaderVersion(ModLoaderType.FABRIC, FABRIC_VER,
                            MC, true, null).installedVersionId(),
                    report.profile().versionId());
            assertEquals(1, h.repository.loadProfiles().size());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertCopied(gameDir, copiedPaths);
            assertEquals("app=1", read(gameDir, "config/app.toml"));
            assertEquals("app-world",
                    read(gameDir, "saves/App World/level.dat"));
            assertArrayEquals(modJar,
                    Files.readAllBytes(gameDir.resolve("mods/app-mod.jar")));
            assertArrayEquals(iconBytes,
                    Files.readAllBytes(gameDir.resolve("launcher-icon.png")));
            assertAbsent(gameDir, "profile.json", "icon.png", "minecraft",
                    "logs/latest.log", "crash-reports", "versions",
                    "libraries", "assets", "natives", "webcache",
                    ".mixin.out", "server-overrides", "__MACOSX",
                    ".DS_Store", "Thumbs.db");
        }
        assertEquals(before, snapshot(folder));
    }

    @Test
    @DisplayName("direct instance folder: preserves worlds/configs/shader settings, skips runtime data")
    void importsDirectFolderPreservingWorldsAndConfigs() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        Path folder = h.sourcePath("Direct Fabric Instance", true);
        writeFile(folder, "version.json", """
                {
                  "id": "fabric-loader-0.16.9-1.21.1",
                  "inheritsFrom": "1.21.1",
                  "mainClass": "net.fabricmc.loader.impl.launch.knot.KnotClient",
                  "libraries": [
                    { "name": "net.fabricmc:fabric-loader:0.16.9" }
                  ],
                  "version": "3.2.1",
                  "description": "Direct folder description"
                }
                """);
        byte[] modJar = ImportTestSupport.fabricModJar("directmod", MC);
        writeFile(folder, "mods/fabric-mod.jar", modJar);
        writeFile(folder, "config/settings.toml", "settings=1");
        writeFile(folder, "config/nested/deep.toml", "deep=1");
        writeFile(folder, "defaultconfigs/default.toml", "default=1");
        writeFile(folder, "options.txt", "lang:en_us\n");
        writeFile(folder, "optionsshaders.txt", "shader-options");
        writeFile(folder, "servers.dat", "servers-data");
        writeFile(folder, "resourcepacks/rp.zip", "rp");
        writeFile(folder, "shaderpacks/sp.zip", "sp");
        writeFile(folder, "shaderpacks/shader-config.toml", "shader-config");
        writeFile(folder, "saves/World A/level.dat", "world-a");
        writeFile(folder, "saves/World A/region/r.0.0.mca", "region-a");
        writeFile(folder, "saves/World A/data/raids.dat", "raids-a");
        writeFile(folder, "saves/World B/level.dat", "world-b");
        writeFile(folder, "datapacks/dp.zip", "dp");
        writeFile(folder, "screenshots/shot1.png", "shot-1");
        writeFile(folder, "screenshots/shot2.png", "shot-2");
        writeFile(folder, "custom/settings.cfg", "custom=1");
        writeFile(folder, "local-notes/readme.txt", "local notes");
        // Metadata/runtime/launcher account files that must not be copied.
        writeFile(folder, "versions/1.21.1/1.21.1.json",
                "{\"id\":\"1.21.1\"}");
        writeFile(folder, "logs/latest.log", "log");
        writeFile(folder, "libraries/lib.jar", "lib");
        writeFile(folder, "assets/index.json", "{}");
        writeFile(folder, "natives/native.dll", "native");
        writeFile(folder, "crash-reports/crash.txt", "crash");
        writeFile(folder, "webcache/cache.bin", "cache");
        writeFile(folder, ".mixin.out/out.txt", "mixin");
        writeFile(folder, "__MACOSX/._meta", "mac");
        writeFile(folder, "server-overrides/config/server.toml", "server");
        writeFile(folder, "launcher_profiles.json", "{}");
        writeFile(folder, "launcher_accounts.json", "{}");
        writeFile(folder, "launcher_profiles_microsoft_store.json", "{}");
        writeFile(folder, "usercache.json", "[]");
        writeFile(folder, "usernamecache.json", "{}");
        writeFile(folder, ".DS_Store", "ds");
        writeFile(folder, "Thumbs.db", "thumbs");
        writeFile(folder, "config/.DS_Store", "ds-config");

        List<String> copiedPaths = List.of(
                "mods/fabric-mod.jar", "config/settings.toml",
                "config/nested/deep.toml", "defaultconfigs/default.toml",
                "options.txt", "optionsshaders.txt", "servers.dat",
                "resourcepacks/rp.zip", "shaderpacks/sp.zip",
                "shaderpacks/shader-config.toml",
                "saves/World A/level.dat",
                "saves/World A/region/r.0.0.mca",
                "saves/World A/data/raids.dat",
                "saves/World B/level.dat", "datapacks/dp.zip",
                "screenshots/shot1.png", "screenshots/shot2.png",
                "custom/settings.cfg", "local-notes/readme.txt");
        long expectedBytes = sumSizes(folder, copiedPaths);
        Map<String, String> before = snapshot(folder);

        try (ImportSession session = h.service.open(folder)) {
            assertEquals(List.of(""), session.candidateRoots());
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.GENERIC_FOLDER, analysis.format());
            assertEquals("", analysis.packRoot());
            assertEquals("", analysis.contentRoot());
            assertEquals("Direct Fabric Instance", analysis.name());
            assertEquals("3.2.1", analysis.version());
            assertEquals("Direct folder description", analysis.description());
            assertEquals(MC, analysis.minecraftVersion());
            assertEquals(ModLoaderType.FABRIC, analysis.loaderType());
            assertEquals(FABRIC_VER, analysis.loaderVersion());
            assertTrue(analysis.loaderVersionKnown());
            assertFalse(analysis.needsManualLoader());
            assertTrue(analysis.components().contains("minecraft:" + MC));
            assertTrue(analysis.components().contains("fabric:" + FABRIC_VER));
            assertEquals(1, analysis.modCount());
            assertEquals(3, analysis.configCount());
            assertEquals(2, analysis.worldCount());
            assertEquals(copiedPaths.size(), analysis.fileCount());
            assertEquals(expectedBytes, analysis.totalBytes());
            assertTrue(analysis.serverOverridesPresent());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertTrue(analysis.warnings().contains(
                    LangHelper.tr("import.warn.server_overrides")));

            RecordingProgress progress = new RecordingProgress();
            RecordingInstallProgress installProgress = new RecordingInstallProgress();
            ImportReport report = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, progress, installProgress, () -> false);

            assertNotNull(report.profile());
            assertEquals(ImportFormat.GENERIC_FOLDER, report.format());
            assertEquals(ImportStage.COMPLETE, report.finalStage());
            assertTrue(report.success());
            assertFalse(report.partial());
            assertFalse(report.cancelled());
            assertEquals(0, report.downloaded());
            assertEquals(copiedPaths.size(), report.copied());
            assertEquals(0, report.skipped());
            assertEquals(0, report.failed());
            assertEquals(1, report.mods());
            assertEquals(3, report.configs());
            assertEquals(2, report.worlds());
            assertEquals(expectedBytes, report.bytes());
            assertTrue(report.criticalIssues().isEmpty());
            assertEquals("Direct Fabric Instance", report.profile().name());
            assertEquals(ModLoaderType.FABRIC, report.profile().loaderType());
            assertEquals(FABRIC_VER, report.profile().loaderVersion());
            assertEquals(MC, report.profile().minecraftVersion());
            assertEquals(new ModLoaderVersion(ModLoaderType.FABRIC, FABRIC_VER,
                            MC, true, null).installedVersionId(),
                    report.profile().versionId());
            assertEquals(ImportService.proposedInstallFolder(
                            ModLoaderType.FABRIC, MC, "Direct Fabric Instance"),
                    report.profile().gameDirPath());
            assertEquals(1, h.repository.loadProfiles().size());

            Path gameDir = h.repository.resolveGameDir(report.profile());
            assertCopied(gameDir, copiedPaths);
            assertArrayEquals(modJar,
                    Files.readAllBytes(gameDir.resolve("mods/fabric-mod.jar")));
            assertEquals("lang:en_us\n", read(gameDir, "options.txt"));
            assertEquals("shader-config",
                    read(gameDir, "shaderpacks/shader-config.toml"));
            assertEquals("world-a", read(gameDir, "saves/World A/level.dat"));
            assertEquals("region-a",
                    read(gameDir, "saves/World A/region/r.0.0.mca"));
            assertEquals("world-b", read(gameDir, "saves/World B/level.dat"));
            assertEquals("shot-1", read(gameDir, "screenshots/shot1.png"));
            assertEquals("shot-2", read(gameDir, "screenshots/shot2.png"));
            assertEquals("custom=1", read(gameDir, "custom/settings.cfg"));
            assertEquals("local notes", read(gameDir, "local-notes/readme.txt"));
            assertAbsent(gameDir, "version.json", "versions",
                    "logs/latest.log", "libraries", "assets", "natives",
                    "crash-reports", "webcache", ".mixin.out", "__MACOSX",
                    "server-overrides", "launcher_profiles.json",
                    "launcher_accounts.json",
                    "launcher_profiles_microsoft_store.json",
                    "usercache.json", "usernamecache.json", ".DS_Store",
                    "Thumbs.db", "config/.DS_Store");

            assertTrue(progress.stages.contains(ImportStage.COPYING));
            assertEquals(ImportStage.COMPLETE,
                    progress.stages.get(progress.stages.size() - 1));
            assertTrue(installProgress.starts.contains(copiedPaths.size()));
            assertTrue(installProgress.completes.stream().anyMatch(r ->
                    r.totalTasks() == copiedPaths.size()
                            && r.downloaded() == copiedPaths.size()
                            && r.failed() == 0));
        }
        assertEquals(before, snapshot(folder));
    }

    @Test
    @DisplayName("unknown loader from unreadable mod JARs requires manual loader type and version")
    void unknownLoaderFromModsRequiresManualChoice() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        Path folder = h.sourcePath("Broken Mods Instance", true);
        writeFile(folder, "version.json", """
                {
                  "name": "Broken Mods Instance",
                  "minecraftVersion": "1.21.1"
                }
                """);
        writeFile(folder, "mods/broken.jar", "this is not a zip archive");
        writeFile(folder, "mods/second.jar", new byte[]{1, 2, 3, 4});
        writeFile(folder, "config/broken.toml", "x=1");
        writeFile(folder, "options.txt", "lang:en_us\n");
        Map<String, String> before = snapshot(folder);

        try (ImportSession session = h.service.open(folder)) {
            assertEquals(List.of(""), session.candidateRoots());
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.GENERIC_FOLDER, analysis.format());
            assertEquals("", analysis.contentRoot());
            assertEquals("Broken Mods Instance", analysis.name());
            assertEquals(MC, analysis.minecraftVersion());
            assertNull(analysis.loaderType());
            assertEquals("", analysis.loaderVersion());
            assertFalse(analysis.loaderVersionKnown());
            assertTrue(analysis.needsManualLoader());
            assertEquals(2, analysis.modCount());
            assertEquals(1, analysis.configCount());
            assertEquals(4, analysis.fileCount());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertTrue(analysis.warnings().contains(
                    LangHelper.tr("import.warn.loader_unknown")));
            assertTrue(analysis.warnings().contains(
                    LangHelper.tr("import.warn.mods_unreadable", 2)));
            assertTrue(analysis.warnings().contains(
                    LangHelper.tr("import.warn.mods_loader_unknown")));

            ImportReport failedWithoutLoader = session.execute(
                    ImportOptions.defaults(), h.manifestVersions,
                    new RecordingProgress(), new RecordingInstallProgress(),
                    () -> false);
            assertNull(failedWithoutLoader.profile());
            assertFalse(failedWithoutLoader.success());
            assertFalse(failedWithoutLoader.partial());
            assertEquals(ImportStage.ERROR, failedWithoutLoader.finalStage());
            assertTrue(failedWithoutLoader.hasCriticalIssues());
            assertFalse(failedWithoutLoader.errorMessage().isBlank());
            assertTrue(h.repository.loadProfiles().isEmpty());

            ImportReport failedWithoutVersion = session.execute(
                    new ImportOptions("", "", ModLoaderType.FABRIC, "", "",
                            ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(failedWithoutVersion.profile());
            assertFalse(failedWithoutVersion.success());
            assertEquals(ImportStage.ERROR, failedWithoutVersion.finalStage());
            assertTrue(failedWithoutVersion.hasCriticalIssues());
            assertTrue(h.repository.loadProfiles().isEmpty());

            ImportReport manual = session.execute(
                    new ImportOptions("", "", ModLoaderType.FABRIC,
                            FABRIC_VER, "", ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNotNull(manual.profile());
            assertEquals(ImportStage.COMPLETE, manual.finalStage());
            assertTrue(manual.success());
            assertFalse(manual.partial());
            assertFalse(manual.cancelled());
            assertEquals(4, manual.copied());
            assertEquals(0, manual.failed());
            assertEquals(2, manual.mods());
            assertEquals(1, manual.configs());
            assertTrue(manual.criticalIssues().isEmpty());
            assertEquals("Broken Mods Instance", manual.profile().name());
            assertEquals(ModLoaderType.FABRIC, manual.profile().loaderType());
            assertEquals(FABRIC_VER, manual.profile().loaderVersion());
            assertEquals(MC, manual.profile().minecraftVersion());
            assertEquals(1, h.repository.loadProfiles().size());

            Path gameDir = h.repository.resolveGameDir(manual.profile());
            assertCopied(gameDir, List.of("mods/broken.jar",
                    "mods/second.jar", "config/broken.toml", "options.txt"));
            assertEquals("this is not a zip archive",
                    read(gameDir, "mods/broken.jar"));
            assertEquals("x=1", read(gameDir, "config/broken.toml"));
            assertAbsent(gameDir, "version.json");
        }
        assertEquals(before, snapshot(folder));
    }

    @Test
    @DisplayName("unavailable loader version is rejected unless chosen manually from providers")
    void unavailableLoaderVersionRequiresManualOverride() throws Exception {
        h.installVersion(ModLoaderType.FABRIC, MC, FABRIC_VER);
        Path folder = h.sourcePath("Unavailable Loader Instance", true);
        writeFile(folder, "profile.json", """
                {
                  "name": "Unavailable Loader Pack",
                  "version": "1.0.0",
                  "description": "Uses missing loader version",
                  "game_version": "1.21.1",
                  "loader": "fabric",
                  "loader_version": "9.9.9"
                }
                """);
        writeFile(folder, "minecraft/config/x.toml", "x=1");
        writeFile(folder, "minecraft/options.txt", "lang:en_us\n");
        Map<String, String> before = snapshot(folder);

        try (ImportSession session = h.service.open(folder)) {
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.MODRINTH_APP, analysis.format());
            assertEquals("Unavailable Loader Pack", analysis.name());
            assertEquals("1.0.0", analysis.version());
            assertEquals("Uses missing loader version",
                    analysis.description());
            assertEquals(MC, analysis.minecraftVersion());
            assertEquals(ModLoaderType.FABRIC, analysis.loaderType());
            assertEquals("9.9.9", analysis.loaderVersion());
            assertTrue(analysis.loaderVersionKnown());
            assertFalse(analysis.needsManualLoader());
            assertEquals(2, analysis.fileCount());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertTrue(analysis.warnings().isEmpty());

            ImportReport failed = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(failed.profile());
            assertFalse(failed.success());
            assertFalse(failed.partial());
            assertEquals(ImportStage.ERROR, failed.finalStage());
            assertTrue(failed.hasCriticalIssues());
            assertFalse(failed.errorMessage().isBlank());
            assertEquals(0, failed.copied());
            assertEquals(0, failed.failed());
            assertTrue(h.repository.loadProfiles().isEmpty());

            ImportReport manual = session.execute(
                    new ImportOptions("", "", ModLoaderType.FABRIC,
                            FABRIC_VER, "", ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNotNull(manual.profile());
            assertEquals(ImportStage.COMPLETE, manual.finalStage());
            assertTrue(manual.success());
            assertFalse(manual.partial());
            assertFalse(manual.cancelled());
            assertEquals(2, manual.copied());
            assertEquals(0, manual.failed());
            assertTrue(manual.criticalIssues().isEmpty());
            assertEquals(ModLoaderType.FABRIC, manual.profile().loaderType());
            assertEquals(FABRIC_VER, manual.profile().loaderVersion());
            assertEquals(MC, manual.profile().minecraftVersion());
            assertEquals(1, h.repository.loadProfiles().size());

            Path gameDir = h.repository.resolveGameDir(manual.profile());
            assertEquals("x=1", read(gameDir, "config/x.toml"));
            assertEquals("lang:en_us\n", read(gameDir, "options.txt"));
            assertAbsent(gameDir, "profile.json", "minecraft");
        }
        assertEquals(before, snapshot(folder));
    }

    @Test
    @DisplayName("missing Minecraft version requires manual selection and validates manifest entry")
    void missingMinecraftVersionRequiresManualChoice() throws Exception {
        h.installVersion(ModLoaderType.VANILLA, MC, "");
        Path folder = h.sourcePath("No Version Instance", true);
        writeFile(folder, "config/client.toml", "client=1");
        writeFile(folder, "options.txt", "lang:en_us\n");
        Map<String, String> before = snapshot(folder);

        try (ImportSession session = h.service.open(folder)) {
            ImportAnalysis analysis = session.analyze();
            assertEquals(ImportFormat.GENERIC_FOLDER, analysis.format());
            assertEquals("", analysis.contentRoot());
            assertEquals("No Version Instance", analysis.name());
            assertEquals("", analysis.minecraftVersion());
            assertTrue(analysis.needsManualMinecraftVersion());
            assertEquals(ModLoaderType.VANILLA, analysis.loaderType());
            assertEquals("", analysis.loaderVersion());
            assertTrue(analysis.loaderVersionKnown());
            assertFalse(analysis.needsManualLoader());
            assertEquals(0, analysis.modCount());
            assertEquals(1, analysis.configCount());
            assertEquals(2, analysis.fileCount());
            assertTrue(analysis.criticalErrors().isEmpty());
            assertTrue(analysis.warnings().contains(
                    LangHelper.tr("import.warn.mc_missing")));

            ImportReport missing = session.execute(ImportOptions.defaults(),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(missing.profile());
            assertFalse(missing.success());
            assertEquals(ImportStage.ERROR, missing.finalStage());
            assertTrue(missing.hasCriticalIssues());
            assertTrue(h.repository.loadProfiles().isEmpty());

            ImportReport unavailable = session.execute(
                    new ImportOptions("", "", null, "", "9.9.9",
                            ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNull(unavailable.profile());
            assertFalse(unavailable.success());
            assertEquals(ImportStage.ERROR, unavailable.finalStage());
            assertTrue(unavailable.hasCriticalIssues());
            assertTrue(h.repository.loadProfiles().isEmpty());

            ImportReport manual = session.execute(
                    new ImportOptions("", "", null, "", MC,
                            ImportOptions.DuplicatePolicy.FAIL),
                    h.manifestVersions, new RecordingProgress(),
                    new RecordingInstallProgress(), () -> false);
            assertNotNull(manual.profile());
            assertEquals(ImportStage.COMPLETE, manual.finalStage());
            assertTrue(manual.success());
            assertFalse(manual.partial());
            assertEquals(2, manual.copied());
            assertEquals(0, manual.failed());
            assertEquals(1, manual.configs());
            assertTrue(manual.criticalIssues().isEmpty());
            assertEquals("No Version Instance", manual.profile().name());
            assertEquals(ModLoaderType.VANILLA,
                    manual.profile().loaderType());
            assertEquals("", manual.profile().loaderVersion());
            assertEquals(MC, manual.profile().minecraftVersion());
            assertEquals(MC, manual.profile().versionId());
            assertEquals(1, h.repository.loadProfiles().size());

            Path gameDir = h.repository.resolveGameDir(manual.profile());
            assertEquals("client=1", read(gameDir, "config/client.toml"));
            assertEquals("lang:en_us\n", read(gameDir, "options.txt"));
        }
        assertEquals(before, snapshot(folder));
    }

    private static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static long sumSizes(Path root, List<String> relativePaths)
            throws IOException {
        long total = 0;
        for (String rel : relativePaths) {
            total += Files.size(root.resolve(rel));
        }
        return total;
    }

    private static void assertCopied(Path gameDir, List<String> relativePaths) {
        for (String rel : relativePaths) {
            assertTrue(Files.isRegularFile(gameDir.resolve(rel)),
                    "Expected imported file: " + rel);
        }
    }

    private static void assertAbsent(Path gameDir, String... relativePaths) {
        for (String rel : relativePaths) {
            assertFalse(Files.exists(gameDir.resolve(rel)),
                    "Path must not be imported: " + rel);
        }
    }
}
