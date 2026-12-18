package org.example.launcher.application.importer;

import java.util.ArrayList;
import java.util.List;

/**
 * Mutable accumulator shared by the import stages: file counters, content
 * metrics and diagnostics. Kept separate so a cancelled or partially failed
 * import still reports everything done before the interruption.
 */
final class ImportAccumulator {
    int downloaded;
    int copied;
    int skipped;
    int failed;
    final ContentMetrics metrics = new ContentMetrics();
    final List<ImportIssue> issues = new ArrayList<>();

    void addIssue(ImportIssue issue) {
        if (issue != null) {
            issues.add(issue);
        }
    }

    void addIssueOnce(ImportIssue issue) {
        if (issue != null && !issues.contains(issue)) {
            issues.add(issue);
        }
    }

    boolean hasCriticalIssues() {
        for (ImportIssue issue : issues) {
            if (issue.isCritical()) {
                return true;
            }
        }
        return false;
    }

    String firstCriticalMessage() {
        for (ImportIssue issue : issues) {
            if (issue.isCritical()) {
                return issue.message();
            }
        }
        return "";
    }
}
