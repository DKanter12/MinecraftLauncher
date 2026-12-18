package org.example.launcher.application.importer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.function.BooleanSupplier;

import org.example.launcher.application.build.Build;
import org.example.launcher.application.build.BuildRequest;
import org.example.launcher.domain.model.MinecraftVersion;
import org.example.launcher.domain.model.ModdedProfile;
import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModLoaderVersion;
import org.example.launcher.infrastructure.download.InstallationProgress;
import org.example.launcher.infrastructure.loaders.ModLoaderRegistry;

/**
 * One opened import source: owns the temporary extraction workspace, exposes
 * candidate roots and analysis preview, and executes the import into a new
 * isolated build. Closing the session cleans temporary files only — source
 * files are never moved or altered.
 */
public final class ImportSession implements AutoCloseable {

    private final ImportService service;
    private final Path source;
    private final Path baseDir;
    private final boolean archiveSource;
    private final Path workspace;
    private final List<String> candidateRoots;
    private final Map<String, ImportAnalysis> baseAnalyses = new LinkedHashMap<>();
    private boolean closed;

    ImportSession(ImportService service, Path source, Path baseDir,
                  boolean archiveSource, Path workspace,
                  List<String> candidateRoots) {
        this.service = Objects.requireNonNull(service, "service");
        this.source = Objects.requireNonNull(source, "source");
        this.baseDir = Objects.requireNonNull(baseDir, "baseDir");
        this.archiveSource = archiveSource;
        this.workspace = workspace;
        this.candidateRoots = List.copyOf(candidateRoots);
        if (this.candidateRoots.isEmpty()) {
            throw new IllegalArgumentException("No pack roots detected");
        }
    }

    public Path source() {
        return source;
    }

    public boolean fromArchive() {
        return archiveSource;
    }

    public List<String> candidateRoots() {
        return candidateRoots;
    }

    /** Analyses the default (first) candidate root. */
    public ImportAnalysis analyze() throws IOException {
        ensureOpen();
        return analyzeRoot(candidateRoots.get(0));
    }

    /**
     * Analyses a candidate root found inside the archive/folder. A blank
     * argument means the default candidate root. The returned analysis always
     * carries the full candidate list for selection in the preview.
     */
    public ImportAnalysis analyze(String candidateRoot) throws IOException {
        ensureOpen();
        if (candidateRoot == null || candidateRoot.isBlank()) {
            return analyze();
        }
        String normalized = normalizeRoot(candidateRoot);
        if (!candidateRoots.contains(normalized)) {
            throw new ImportException(LangHelper.tr(
                    "import.error.unknown_candidate", candidateRoot));
        }
        return analyzeRoot(normalized);
    }

    private ImportAnalysis analyzeRoot(String root) throws IOException {
        ImportAnalysis base = baseAnalysis(root);
        List<ImportCandidate> candidates = new ArrayList<>();
        for (String candidate : candidateRoots) {
            ImportAnalysis info;
            try {
                info = candidate.equals(root) ? base : baseAnalysis(candidate);
            } catch (IOException | RuntimeException e) {
                info = null;
            }
            if (info == null) {
                candidates.add(new ImportCandidate(candidate, fallbackNameFor(candidate),
                        ImportFormat.GENERIC_FOLDER, "", null, ""));
            } else {
                candidates.add(new ImportCandidate(candidate, info.name(),
                        info.format(), info.minecraftVersion(),
                        info.loaderType(), info.loaderVersion()));
            }
        }
        return base.withCandidates(candidates);
    }

    private ImportAnalysis baseAnalysis(String root) throws IOException {
        ensureOpen();
        ImportAnalysis cached = baseAnalyses.get(root);
        if (cached != null) {
            return cached;
        }
        Path abs = resolveRootAbsolute(root);
        String fallback = fallbackNameFor(root);
        ImportAnalysis analysis = InstanceAnalyzer.analyze(source, abs, root,
                null, fallback, archiveSource);
        baseAnalyses.put(root, analysis);
        return analysis;
    }

    /**
     * Imports the analysed source into a new build.
     * <p>
     * Handled validation/duplicate/loader/version failures and cancellations
     * are returned as {@link ImportReport} rather than thrown. Once the build
     * profile has been created, critical failures or cancellation keep it as a
     * partial instance ({@code partial == true}).
     */
    public ImportReport execute(ImportOptions options,
                                List<MinecraftVersion> manifestVersions,
                                ImportProgressListener progressListener,
                                InstallationProgress installProgress,
                                BooleanSupplier cancelled) {
        ensureOpen();
        Objects.requireNonNull(options, "options");
        ImportProgressListener progress = progressListener == null
                ? ImportProgressListener.NONE : progressListener;
        InstallationProgress sink = installProgress == null
                ? InstallationProgress.NONE : installProgress;
        BooleanSupplier stop = cancelled == null ? () -> false : cancelled;

        if (stop.getAsBoolean()) {
            return cancelledReport(null, null, options.name(),
                    new ImportAccumulator());
        }

        progress.onStage(ImportStage.ANALYZING,
                LangHelper.tr("import.stage.analyzing"));
        String selectedRoot;
        ImportAnalysis analysis;
        try {
            selectedRoot = selectRootForExecute(options.candidateRoot());
            analysis = analyze(selectedRoot);
        } catch (IOException | RuntimeException e) {
            String reason = messageOf(e);
            ImportAccumulator failed = new ImportAccumulator();
            failed.addIssue(ImportIssue.critical(reason));
            return failedReport(ImportFormat.GENERIC_FOLDER, options.name(),
                    ImportStage.ANALYZING, failed, reason);
        }

        final ImportFormat format = analysis.format();
        ImportAccumulator acc = new ImportAccumulator();
        for (String warning : analysis.warnings()) {
            acc.addIssueOnce(ImportIssue.warning(warning));
        }
        for (String error : analysis.criticalErrors()) {
            acc.addIssueOnce(ImportIssue.critical(error));
        }
        if (analysis.hasCriticalErrors()) {
            progress.onStage(ImportStage.ERROR,
                    LangHelper.tr("import.stage.error"));
            return failedReport(format, analysis.name(), ImportStage.ERROR,
                    acc, acc.firstCriticalMessage());
        }

        String finalName = options.name().isBlank()
                ? analysis.name() : options.name().trim();
        if (finalName.isBlank()) {
            finalName = "Minecraft";
        }
        String minecraftVersion = options.minecraftVersion().isBlank()
                ? analysis.minecraftVersion()
                : options.minecraftVersion().trim();
        ModLoaderType loaderType = options.loaderType() != null
                ? options.loaderType() : analysis.loaderType();
        if (loaderType == null) {
            acc.addIssueOnce(ImportIssue.critical(
                    LangHelper.tr("import.error.loader_unknown")));
            progress.onStage(ImportStage.ERROR,
                    LangHelper.tr("import.stage.error"));
            return failedReport(format, finalName, ImportStage.ERROR, acc,
                    acc.firstCriticalMessage());
        }

        String loaderVersion = "";
        if (loaderType != ModLoaderType.VANILLA) {
            String raw;
            if (!options.loaderVersion().isBlank()) {
                raw = options.loaderVersion().trim();
            } else if (options.loaderType() == null
                    || options.loaderType() == analysis.loaderType()) {
                raw = analysis.loaderVersion();
            } else {
                raw = "";
            }
            loaderVersion = raw.isBlank() ? ""
                    : LoaderResolver.normalizeLoaderVersion(loaderType, raw,
                            minecraftVersion);
            if (loaderVersion.isBlank()) {
                acc.addIssueOnce(ImportIssue.critical(LangHelper.tr(
                        "import.error.loader_version_unknown",
                        loaderType.displayName())));
                progress.onStage(ImportStage.ERROR,
                        LangHelper.tr("import.stage.error"));
                return failedReport(format, finalName, ImportStage.ERROR, acc,
                        acc.firstCriticalMessage());
            }
        }
        if (minecraftVersion.isBlank()) {
            acc.addIssueOnce(ImportIssue.critical(
                    LangHelper.tr("import.error.mc_unknown")));
            progress.onStage(ImportStage.ERROR,
                    LangHelper.tr("import.stage.error"));
            return failedReport(format, finalName, ImportStage.ERROR, acc,
                    acc.firstCriticalMessage());
        }

        List<ModdedProfile> existing;
        try {
            existing = service.buildRepository().loadProfiles();
        } catch (IOException e) {
            String message = LangHelper.tr("import.error.profiles_read",
                    messageOf(e));
            acc.addIssueOnce(ImportIssue.critical(message));
            return failedReport(format, finalName, ImportStage.ERROR, acc,
                    message);
        }
        if (nameExists(finalName, existing)) {
            if (options.duplicatePolicy()
                    == ImportOptions.DuplicatePolicy.AUTO_RENAME) {
                String renamed = uniqueName(finalName, existing);
                acc.addIssueOnce(ImportIssue.info(LangHelper.tr(
                        "import.info.renamed", finalName, renamed)));
                finalName = renamed;
            } else {
                acc.addIssueOnce(ImportIssue.critical(LangHelper.tr(
                        "import.error.duplicate", finalName)));
                progress.onStage(ImportStage.ERROR,
                        LangHelper.tr("import.stage.error"));
                return failedReport(format, finalName, ImportStage.ERROR, acc,
                        acc.firstCriticalMessage());
            }
        }

        MinecraftVersion mcEntry = null;
        if (manifestVersions != null) {
            for (MinecraftVersion candidate : manifestVersions) {
                if (candidate != null
                        && minecraftVersion.equals(candidate.id())) {
                    mcEntry = candidate;
                    break;
                }
            }
        }
        if (mcEntry == null) {
            acc.addIssueOnce(ImportIssue.critical(LangHelper.tr(
                    "import.error.mc_unavailable", minecraftVersion)));
            progress.onStage(ImportStage.ERROR,
                    LangHelper.tr("import.stage.error"));
            return failedReport(format, finalName, ImportStage.ERROR, acc,
                    acc.firstCriticalMessage());
        }

        ModLoaderVersion resolvedLoader = null;
        if (loaderType != ModLoaderType.VANILLA) {
            ModLoaderRegistry.Entry entry =
                    service.modLoaderRegistry().get(loaderType).orElse(null);
            if (entry == null) {
                acc.addIssueOnce(ImportIssue.critical(LangHelper.tr(
                        "import.error.loader_unsupported",
                        loaderType.displayName())));
                progress.onStage(ImportStage.ERROR,
                        LangHelper.tr("import.stage.error"));
                return failedReport(format, finalName, ImportStage.ERROR, acc,
                        acc.firstCriticalMessage());
            }
            List<ModLoaderVersion> available;
            try {
                available = entry.provider().fetchVersions(minecraftVersion);
            } catch (IOException | RuntimeException e) {
                acc.addIssueOnce(ImportIssue.critical(LangHelper.tr(
                        "import.error.loader_fetch", loaderType.displayName(),
                        minecraftVersion, messageOf(e))));
                progress.onStage(ImportStage.ERROR,
                        LangHelper.tr("import.stage.error"));
                return failedReport(format, finalName, ImportStage.ERROR, acc,
                        acc.firstCriticalMessage());
            }
            if (available != null) {
                for (ModLoaderVersion candidate : available) {
                    if (candidate == null
                            || candidate.loaderType() != loaderType
                            || !minecraftVersion.equals(
                                    candidate.minecraftVersion())) {
                        continue;
                    }
                    if (loaderVersion.equalsIgnoreCase(
                            candidate.loaderVersion())) {
                        resolvedLoader = candidate;
                        break;
                    }
                }
            }
            if (resolvedLoader == null) {
                acc.addIssueOnce(ImportIssue.critical(LangHelper.tr(
                        "import.error.loader_version_unavailable",
                        loaderType.displayName(), loaderVersion,
                        minecraftVersion)));
                progress.onStage(ImportStage.ERROR,
                        LangHelper.tr("import.stage.error"));
                return failedReport(format, finalName, ImportStage.ERROR, acc,
                        acc.firstCriticalMessage());
            }
            loaderVersion = resolvedLoader.loaderVersion();
        }

        if (stop.getAsBoolean()) {
            return cancelledReport(null, format, finalName, acc);
        }

        BuildRequest request;
        try {
            Build build = new Build(finalName, minecraftVersion, loaderType,
                    loaderType == ModLoaderType.VANILLA ? "" : loaderVersion);
            request = new BuildRequest(build, mcEntry, resolvedLoader,
                    List.of());
        } catch (RuntimeException e) {
            String message = LangHelper.tr("import.error.create_build",
                    messageOf(e));
            acc.addIssueOnce(ImportIssue.critical(message));
            return failedReport(format, finalName, ImportStage.ERROR, acc,
                    message);
        }

        progress.onStage(ImportStage.INSTALLING_VERSION,
                LangHelper.tr("import.stage.installing_version", finalName));
        ModdedProfile profile;
        try {
            profile = service.createBuildUseCase().createBuild(request, sink);
        } catch (IOException | RuntimeException e) {
            String message = LangHelper.tr("import.error.create_build",
                    messageOf(e));
            acc.addIssueOnce(ImportIssue.critical(message));
            progress.onStage(ImportStage.ERROR,
                    LangHelper.tr("import.stage.error"));
            return failedReport(format, finalName, ImportStage.ERROR, acc,
                    message);
        }

        if (stop.getAsBoolean()) {
            return cancelledReport(profile, format, finalName, acc);
        }

        acc.skipped += Math.max(0, analysis.optionalSkippedCount());
        Path gameDir = service.buildRepository().resolveGameDir(profile);
        try {
            if (format == ImportFormat.MODRINTH_MRPACK) {
                installMrpack(analysis, gameDir, acc, progress, sink, stop);
            } else {
                copyGeneric(analysis, gameDir, acc, progress, sink, stop);
            }
            saveLauncherIcon(analysis, gameDir, acc);
        } catch (ImportCancelledException e) {
            return cancelledReport(profile, format, finalName, acc);
        } catch (IOException | RuntimeException e) {
            String message = LangHelper.tr("import.error.install",
                    messageOf(e));
            acc.addIssue(ImportIssue.critical(message));
            progress.onStage(ImportStage.ERROR, message);
            return partialFailureReport(profile, format, finalName, acc,
                    message);
        }

        boolean success = !acc.hasCriticalIssues();
        boolean partial = acc.failed > 0 || !success;
        String errorMessage = success ? "" : acc.firstCriticalMessage();
        if (success) {
            progress.onStage(ImportStage.COMPLETE,
                    LangHelper.tr("import.complete", finalName));
        } else {
            progress.onStage(ImportStage.ERROR,
                    errorMessage.isBlank()
                            ? LangHelper.tr("import.stage.error")
                            : errorMessage);
        }
        return new ImportReport(profile, format,
                success ? ImportStage.COMPLETE : ImportStage.ERROR,
                source.toString(), finalName, success, false, partial,
                acc.downloaded, acc.copied, acc.skipped, acc.failed,
                acc.metrics.mods, acc.metrics.configs,
                acc.metrics.worlds.size(), acc.metrics.bytes,
                List.copyOf(acc.issues), errorMessage);
    }

    private void installMrpack(ImportAnalysis analysis, Path gameDir,
                               ImportAccumulator acc,
                               ImportProgressListener progress,
                               InstallationProgress sink,
                               BooleanSupplier stop) throws IOException {
        Path packRoot = resolveRootAbsolute(analysis.packRoot());
        MrpackManifest manifest;
        try {
            String text = Files.readString(
                    packRoot.resolve("modrinth.index.json"),
                    StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
            manifest = MrpackManifest.parse(text);
        } catch (ImportException e) {
            throw new ImportException(e.getMessage(), e);
        }
        progress.onStage(ImportStage.COPYING,
                LangHelper.tr("import.stage.copying_overrides"));
        Path overrides = packRoot.resolve("overrides");
        if (Files.isDirectory(overrides)) {
            InstanceFileCopier.copyTree(overrides, gameDir, Set.of(), acc,
                    progress, sink, stop);
        }
        Path clientOverrides = packRoot.resolve("client-overrides");
        if (Files.isDirectory(clientOverrides)) {
            InstanceFileCopier.copyTree(clientOverrides, gameDir, Set.of(),
                    acc, progress, sink, stop);
        }
        progress.onStage(ImportStage.DOWNLOADING, LangHelper.tr(
                "import.stage.downloading", manifest.requiredFiles().size()));
        new MrpackInstaller(service.fetcher()).install(gameDir, manifest, acc,
                progress, sink, stop);
    }

    private void copyGeneric(ImportAnalysis analysis, Path gameDir,
                             ImportAccumulator acc,
                             ImportProgressListener progress,
                             InstallationProgress sink,
                             BooleanSupplier stop) throws IOException {
        Path packRoot = resolveRootAbsolute(analysis.packRoot());
        Path contentRoot = packRoot;
        if (!analysis.contentRoot().isBlank()) {
            String rel = ImportPaths.validateRelative(analysis.contentRoot());
            contentRoot = packRoot.resolve(rel).normalize();
            if (!contentRoot.startsWith(packRoot)) {
                throw new ImportException("Unsafe content root: "
                        + analysis.contentRoot());
            }
        }
        Set<String> excluded = new LinkedHashSet<>();
        if (analysis.contentRoot().isBlank()) {
            for (String meta : new String[]{"modrinth.index.json",
                    "manifest.json", "mmc-pack.json", "instance.cfg",
                    "profile.json", "version.json"}) {
                if (Files.isRegularFile(packRoot.resolve(meta))) {
                    excluded.add(meta);
                }
            }
        }
        progress.onStage(ImportStage.COPYING,
                LangHelper.tr("import.stage.copying", analysis.name()));
        InstanceFileCopier.copyTree(contentRoot, gameDir, excluded, acc,
                progress, sink, stop);
    }

    private void saveLauncherIcon(ImportAnalysis analysis, Path gameDir,
                                  ImportAccumulator acc) {
        if (!analysis.hasIcon() || hasLauncherIcon(gameDir)) {
            return;
        }
        try {
            byte[] bytes = analysis.iconBytes();
            if (bytes == null || bytes.length == 0) {
                return;
            }
            String ext = analysis.iconExtension();
            if (ext == null || !ext.matches("[a-z0-9]{1,8}")) {
                ext = "png";
            }
            Path target = ImportPaths.safeResolve(gameDir,
                    "launcher-icon." + ext);
            Files.write(target, bytes, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
        } catch (IOException | RuntimeException e) {
            acc.addIssueOnce(ImportIssue.warning(LangHelper.tr(
                    "import.warn.icon_save", messageOf(e))));
        }
    }

    private static boolean hasLauncherIcon(Path gameDir) {
        for (String name : new String[]{"launcher-icon.png",
                "launcher-icon.jpg", "launcher-icon.jpeg", "icon.png",
                "icon.jpg", "icon.jpeg", "pack.png", "resources/icon.png"}) {
            if (Files.isRegularFile(gameDir.resolve(name))) {
                return true;
            }
        }
        return false;
    }

    private String selectRootForExecute(String requested) throws ImportException {
        String value = requested == null ? "" : requested.trim();
        if (value.isEmpty()) {
            if (candidateRoots.size() == 1) {
                return candidateRoots.get(0);
            }
            throw new ImportException(LangHelper.tr(
                    "import.error.ambiguous_candidates",
                    String.join(", ", candidateRoots)));
        }
        String normalized = normalizeRoot(value);
        if (!candidateRoots.contains(normalized)) {
            throw new ImportException(LangHelper.tr(
                    "import.error.unknown_candidate", requested));
        }
        return normalized;
    }

    private static String normalizeRoot(String root) {
        String normalized = root.replace('\\', '/').trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private Path resolveRootAbsolute(String root) throws ImportException {
        Path base = baseDir.toAbsolutePath().normalize();
        Path abs = root == null || root.isBlank()
                ? base : base.resolve(root).normalize();
        if (!abs.startsWith(base)) {
            throw new ImportException("Unsafe pack root: " + root);
        }
        return abs;
    }

    private String fallbackNameFor(String root) {
        String raw;
        if (root != null && !root.isBlank()) {
            String normalized = root.replace('\\', '/');
            int slash = normalized.lastIndexOf('/');
            raw = slash >= 0 ? normalized.substring(slash + 1) : normalized;
        } else {
            Path fileName = source.getFileName();
            raw = fileName == null ? "Minecraft" : fileName.toString();
            if (!archiveSource) {
                // Folders keep their name as-is.
            } else {
                int dot = raw.lastIndexOf('.');
                if (dot > 0) {
                    raw = raw.substring(0, dot);
                }
            }
        }
        return raw == null || raw.isBlank() ? "Minecraft" : raw;
    }

    private static boolean nameExists(String name, List<ModdedProfile> profiles) {
        for (ModdedProfile profile : profiles) {
            if (profile != null && profile.name() != null
                    && name.trim().equalsIgnoreCase(profile.name().trim())) {
                return true;
            }
        }
        return false;
    }

    private static String uniqueName(String base, List<ModdedProfile> profiles) {
        for (int i = 2; i < 100_000; i++) {
            String candidate = base + " (" + i + ")";
            if (!nameExists(candidate, profiles)) {
                return candidate;
            }
        }
        return base + " (" + System.currentTimeMillis() + ")";
    }

    private ImportReport failedReport(ImportFormat format, String packName,
                                      ImportStage stage, ImportAccumulator acc,
                                      String errorMessage) {
        String message = errorMessage == null || errorMessage.isBlank()
                ? acc.firstCriticalMessage() : errorMessage;
        if (message == null || message.isBlank()) {
            message = LangHelper.tr("import.error.generic");
        }
        List<ImportIssue> issues = new ArrayList<>(acc.issues);
        boolean hasCritical = issues.stream().anyMatch(ImportIssue::isCritical);
        if (!hasCritical) {
            issues.add(ImportIssue.critical(message));
        }
        return new ImportReport(null, format, stage, source.toString(),
                packName == null ? "" : packName, false, false, false,
                acc.downloaded, acc.copied, acc.skipped, acc.failed,
                acc.metrics.mods, acc.metrics.configs,
                acc.metrics.worlds.size(), acc.metrics.bytes,
                issues, message);
    }

    private ImportReport partialFailureReport(ModdedProfile profile,
                                              ImportFormat format,
                                              String packName,
                                              ImportAccumulator acc,
                                              String errorMessage) {
        List<ImportIssue> issues = new ArrayList<>(acc.issues);
        String message = errorMessage == null || errorMessage.isBlank()
                ? "Import failed" : errorMessage;
        if (issues.stream().noneMatch(ImportIssue::isCritical)) {
            issues.add(ImportIssue.critical(message));
        }
        return new ImportReport(profile, format, ImportStage.ERROR,
                source.toString(), packName == null ? "" : packName,
                false, false, true,
                acc.downloaded, acc.copied, acc.skipped, acc.failed,
                acc.metrics.mods, acc.metrics.configs,
                acc.metrics.worlds.size(), acc.metrics.bytes,
                issues, message);
    }

    private ImportReport cancelledReport(ModdedProfile profile,
                                         ImportFormat format,
                                         String packName,
                                         ImportAccumulator acc) {
        String message = LangHelper.tr("import.cancelled");
        acc.addIssueOnce(ImportIssue.warning(message));
        return new ImportReport(profile,
                format == null ? ImportFormat.GENERIC_FOLDER : format,
                ImportStage.CANCELLED, source.toString(),
                packName == null ? "" : packName,
                false, true, profile != null,
                acc.downloaded, acc.copied, acc.skipped, acc.failed,
                acc.metrics.mods, acc.metrics.configs,
                acc.metrics.worlds.size(), acc.metrics.bytes,
                List.copyOf(acc.issues), message);
    }

    private static String messageOf(Throwable error) {
        if (error == null) {
            return "";
        }
        return error.getMessage() == null
                ? error.getClass().getSimpleName() : error.getMessage();
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Import session is closed");
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        baseAnalyses.clear();
        if (workspace != null) {
            ImportPaths.deleteRecursively(workspace);
        }
    }
}
