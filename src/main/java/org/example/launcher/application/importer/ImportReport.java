package org.example.launcher.application.importer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.example.launcher.domain.model.ModdedProfile;

/**
 * Итоговый отчёт импорта: созданный профиль (если он успел появиться),
 * счётчики файлов и список критических/некритических замечаний.
 */
public record ImportReport(
        ModdedProfile profile,
        ImportFormat format,
        ImportStage finalStage,
        String sourcePath,
        String packName,
        boolean success,
        boolean cancelled,
        boolean partial,
        int downloaded,
        int copied,
        int skipped,
        int failed,
        int mods,
        int configs,
        int worlds,
        long bytes,
        List<ImportIssue> issues,
        String errorMessage) {

    public ImportReport {
        format = format == null ? ImportFormat.GENERIC_FOLDER : format;
        finalStage = finalStage == null ? ImportStage.ERROR : finalStage;
        sourcePath = sourcePath == null ? "" : sourcePath;
        packName = packName == null ? "" : packName;
        issues = issues == null ? List.of() : List.copyOf(issues);
        errorMessage = errorMessage == null ? "" : errorMessage;
    }

    public boolean hasProfile() {
        return profile != null;
    }

    public List<ImportIssue> warnings() {
        List<ImportIssue> result = new ArrayList<>();
        for (ImportIssue issue : issues) {
            if (!issue.isCritical()) {
                result.add(issue);
            }
        }
        return List.copyOf(result);
    }

    public List<ImportIssue> criticalIssues() {
        List<ImportIssue> result = new ArrayList<>();
        for (ImportIssue issue : issues) {
            if (issue.isCritical()) {
                result.add(issue);
            }
        }
        return List.copyOf(result);
    }

    public boolean hasCriticalIssues() {
        return issues.stream().anyMatch(ImportIssue::isCritical);
    }

    public static ImportReport failed(ImportStage stage,
                                      java.nio.file.Path source,
                                      ImportFormat format,
                                      String packName,
                                      String errorMessage,
                                      List<ImportIssue> issues) {
        List<ImportIssue> all = new ArrayList<>();
        if (issues != null) {
            all.addAll(issues);
        }
        if (all.stream().noneMatch(ImportIssue::isCritical)) {
            all.add(ImportIssue.critical(errorMessage));
        }
        return new ImportReport(null, format, stage,
                source == null ? "" : source.toString(), packName,
                false, false, false, 0, 0, 0, 0, 0, 0, 0, 0,
                all, errorMessage == null ? "" : errorMessage);
    }
}
