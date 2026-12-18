package org.example.launcher.application.importer;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Shared content counters for analysis preview, copying and mrpack install.
 * Counting rules are identical everywhere, so the preview matches what is
 * actually installed.
 */
final class ContentMetrics {
    int files;
    int mods;
    int configs;
    long bytes;
    final Set<String> worlds = new LinkedHashSet<>();

    void add(String relativePath, long size) {
        if (relativePath == null || relativePath.isBlank()) {
            return;
        }
        String normalized = relativePath.replace('\\', '/');
        files++;
        if (size > 0) {
            bytes += size;
        }
        String top = normalized.contains("/")
                ? normalized.substring(0, normalized.indexOf('/'))
                : normalized;
        switch (top.toLowerCase(Locale.ROOT)) {
            case "mods" -> {
                if (normalized.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                    mods++;
                }
            }
            case "config", "defaultconfigs" -> configs++;
            case "saves" -> {
                String rest = normalized.contains("/")
                        ? normalized.substring(normalized.indexOf('/') + 1) : "";
                if (!rest.isBlank()) {
                    int slash = rest.indexOf('/');
                    String world = slash > 0 ? rest.substring(0, slash) : rest;
                    if (!world.isBlank()) {
                        worlds.add(world);
                    }
                }
            }
            default -> {
            }
        }
    }

    void merge(ContentMetrics other) {
        if (other == null) {
            return;
        }
        files += other.files;
        mods += other.mods;
        configs += other.configs;
        bytes += other.bytes;
        worlds.addAll(other.worlds);
    }
}
