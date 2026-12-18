package org.example.launcher.application.importer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.example.launcher.application.build.CreateBuildUseCase;
import org.example.launcher.infrastructure.filesystem.FileSystemBuildRepository;
import org.example.launcher.infrastructure.http.UrlFetcher;
import org.example.launcher.infrastructure.loaders.ModLoaderRegistry;

/**
 * Entry point for universal modpack/instance import. Reuses the launcher's
 * existing build creation pipeline, loader providers and filesystem
 * repository instead of duplicating them.
 */
public class ImportService {

    private final CreateBuildUseCase createBuildUseCase;
    private final ModLoaderRegistry modLoaderRegistry;
    private final FileSystemBuildRepository buildRepository;
    private final UrlFetcher fetcher;

    public ImportService(CreateBuildUseCase createBuildUseCase,
                         ModLoaderRegistry modLoaderRegistry,
                         FileSystemBuildRepository buildRepository,
                         UrlFetcher fetcher) {
        this.createBuildUseCase = Objects.requireNonNull(createBuildUseCase,
                "createBuildUseCase");
        this.modLoaderRegistry = Objects.requireNonNull(modLoaderRegistry,
                "modLoaderRegistry");
        this.buildRepository = Objects.requireNonNull(buildRepository,
                "buildRepository");
        this.fetcher = Objects.requireNonNull(fetcher, "fetcher");
    }

    /**
     * Opens a source folder or a ZIP/.mrpack archive. Archives are safely
     * extracted into a temporary workspace owned by the returned session;
     * the original source is never modified or moved.
     *
     * @throws ImportException for corrupt/unsafe/unsupported/empty sources
     */
    public ImportSession open(Path source) throws IOException {
        Objects.requireNonNull(source, "source");
        if (!Files.exists(source)) {
            throw new ImportException("Source not found: " + source);
        }
        boolean archiveSource;
        Path baseDir;
        Path workspace = null;
        if (Files.isDirectory(source)) {
            archiveSource = false;
            baseDir = source.toAbsolutePath().normalize();
        } else if (Files.isRegularFile(source)) {
            archiveSource = true;
            String name = source.getFileName() == null ? ""
                    : source.getFileName().toString()
                            .toLowerCase(Locale.ROOT);
            if (!name.endsWith(".zip") && !name.endsWith(".mrpack")) {
                throw new ImportException("Unsupported source file: "
                        + source.getFileName());
            }
            try {
                workspace = Files.createTempDirectory("mdd-import-");
            } catch (IOException e) {
                throw new ImportException(
                        "Could not create temporary import folder: "
                                + e.getMessage(), e);
            }
            try {
                ArchiveAnalyzer.extract(source, workspace);
                baseDir = workspace;
            } catch (IOException | RuntimeException e) {
                ImportPaths.deleteRecursively(workspace);
                if (e instanceof ImportException ie) {
                    throw ie;
                }
                if (e instanceof IOException io) {
                    throw io;
                }
                throw new ImportException("Could not open archive: "
                        + (e.getMessage() == null
                                ? e.getClass().getSimpleName()
                                : e.getMessage()), e);
            }
        } else {
            throw new ImportException("Unsupported source: " + source);
        }

        try {
            List<String> roots = ArchiveAnalyzer.findCandidateRoots(
                    baseDir, archiveSource);
            return new ImportSession(this, source.toAbsolutePath().normalize(),
                    baseDir, archiveSource, workspace, roots);
        } catch (IOException | RuntimeException e) {
            ImportPaths.deleteRecursively(workspace);
            if (e instanceof ImportException ie) {
                throw ie;
            }
            if (e instanceof IOException io) {
                throw io;
            }
            throw new ImportException("Could not read source: "
                    + (e.getMessage() == null
                            ? e.getClass().getSimpleName()
                            : e.getMessage()), e);
        }
    }

    CreateBuildUseCase createBuildUseCase() {
        return createBuildUseCase;
    }

    ModLoaderRegistry modLoaderRegistry() {
        return modLoaderRegistry;
    }

    FileSystemBuildRepository buildRepository() {
        return buildRepository;
    }

    UrlFetcher fetcher() {
        return fetcher;
    }

    /**
     * Relative install folder preview for the dialog. Delegates to the same
     * path policy used by the build repository/import validation so the
     * preview matches the real profile location.
     */
    public static String proposedInstallFolder(
            org.example.launcher.domain.model.ModLoaderType loaderType,
            String minecraftVersion, String name) {
        return ImportPaths.proposedFolder(loaderType, minecraftVersion, name);
    }
}
