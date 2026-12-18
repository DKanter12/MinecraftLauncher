package org.example.launcher.application.importer;

import java.util.Locale;

import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.infrastructure.loaders.NeoForgeVersionProvider;

/**
 * Normalizes loader families and version strings from different launchers
 * and manifest formats. Never invents a loader version: it only cleans up
 * explicit metadata.
 */
final class LoaderResolver {

    private LoaderResolver() {
    }

    record ParsedVersionId(ModLoaderType loaderType, String loaderVersion,
                           String minecraftVersion) {
    }

    record CurseForgeLoader(ModLoaderType loaderType, String loaderVersion) {
    }

    static ModLoaderType parseLoaderKey(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim().toLowerCase(Locale.ROOT)
                .replace('_', '-').replace(' ', '-');
        if (v.isEmpty()) {
            return null;
        }
        switch (v) {
            case "vanilla", "minecraft", "net.minecraft", "original", "none" -> {
                return ModLoaderType.VANILLA;
            }
            default -> {
            }
        }
        if (v.contains("intermediary") || v.contains("mappings")
                || v.contains("yarn") || v.contains("parchment")) {
            return null;
        }
        if (v.contains("neoforge")) {
            return ModLoaderType.NEOFORGE;
        }
        if (v.contains("fabric-loader") || v.contains("fabricloader")
                || v.equals("fabric") || v.startsWith("fabric-")) {
            return ModLoaderType.FABRIC;
        }
        if (v.contains("quilt-loader") || v.contains("quiltloader")
                || v.equals("quilt") || v.startsWith("quilt-")) {
            return ModLoaderType.QUILT;
        }
        if (v.contains("forge")) {
            return ModLoaderType.FORGE;
        }
        return null;
    }

    /** Maps an mmc-pack component uid to a loader family. */
    static ModLoaderType parseComponentUid(String uid) {
        if (uid == null) {
            return null;
        }
        String v = uid.trim().toLowerCase(Locale.ROOT);
        if (v.isEmpty()) {
            return null;
        }
        if (v.equals("net.minecraft") || v.equals("minecraft")) {
            return ModLoaderType.VANILLA;
        }
        if (v.contains("intermediary") || v.contains("mappings")
                || v.contains("yarn") || v.contains("parchment")) {
            return null;
        }
        if (v.contains("fabric-loader")) {
            return ModLoaderType.FABRIC;
        }
        if (v.contains("quilt-loader")) {
            return ModLoaderType.QUILT;
        }
        if (v.equals("net.neoforged") || v.startsWith("net.neoforged.")
                || v.contains("neoforge")) {
            return ModLoaderType.NEOFORGE;
        }
        if (v.equals("net.minecraftforge") || v.startsWith("net.minecraftforge.")
                || v.contains("minecraftforge")) {
            return ModLoaderType.FORGE;
        }
        if (v.equals("forge") || v.equals("fabric") || v.equals("quilt")
                || v.equals("vanilla")) {
            return parseLoaderKey(v);
        }
        return null;
    }

    static String normalizeLoaderVersion(ModLoaderType type, String raw,
                                         String minecraftVersion) {
        if (raw == null) {
            return "";
        }
        String v = raw.trim();
        if (v.isEmpty() || type == null || type == ModLoaderType.VANILLA) {
            return "";
        }
        String lower = v.toLowerCase(Locale.ROOT);
        String mc = minecraftVersion == null ? "" : minecraftVersion.trim();
        String mcLower = mc.toLowerCase(Locale.ROOT);
        switch (type) {
            case FABRIC -> {
                for (String prefix : new String[]{"fabric-loader-", "fabric-loader:",
                        "net.fabricmc.fabric-loader:", "fabric-"}) {
                    if (lower.startsWith(prefix)) {
                        v = v.substring(prefix.length());
                        lower = v.toLowerCase(Locale.ROOT);
                        break;
                    }
                }
                if (!mcLower.isEmpty() && lower.endsWith("-" + mcLower)) {
                    String candidate = v.substring(0, v.length() - mc.length() - 1);
                    if (!candidate.isBlank()) {
                        v = candidate;
                    }
                }
            }
            case QUILT -> {
                for (String prefix : new String[]{"quilt-loader-", "quilt-loader:",
                        "org.quiltmc.quilt-loader:", "quilt-"}) {
                    if (lower.startsWith(prefix)) {
                        v = v.substring(prefix.length());
                        lower = v.toLowerCase(Locale.ROOT);
                        break;
                    }
                }
                if (!mcLower.isEmpty() && lower.endsWith("-" + mcLower)) {
                    String candidate = v.substring(0, v.length() - mc.length() - 1);
                    if (!candidate.isBlank()) {
                        v = candidate;
                    }
                }
            }
            case FORGE -> {
                int idx = lower.indexOf("-forge-");
                if (idx >= 0) {
                    v = v.substring(idx + "-forge-".length());
                    lower = v.toLowerCase(Locale.ROOT);
                } else if (lower.startsWith("forge-")) {
                    v = v.substring("forge-".length());
                    lower = v.toLowerCase(Locale.ROOT);
                }
                if (!mcLower.isEmpty() && lower.startsWith(mcLower + "-")) {
                    v = v.substring(mc.length() + 1);
                    lower = v.toLowerCase(Locale.ROOT);
                } else {
                    String derived = minecraftVersionFromForgelike(ModLoaderType.FORGE, v);
                    if (derived != null && v.length() > derived.length() + 1
                            && v.charAt(derived.length()) == '-') {
                        v = v.substring(derived.length() + 1);
                    }
                }
            }
            case NEOFORGE -> {
                int idx = lower.indexOf("-neoforge-");
                if (idx >= 0) {
                    v = v.substring(idx + "-neoforge-".length());
                } else if (lower.startsWith("neoforge-")) {
                    v = v.substring("neoforge-".length());
                } else if (lower.startsWith("neoforge:")) {
                    v = v.substring("neoforge:".length());
                }
                lower = v.toLowerCase(Locale.ROOT);
                if (!mcLower.isEmpty() && lower.startsWith(mcLower + "-")) {
                    String rest = v.substring(mc.length() + 1);
                    if (!rest.isBlank()) {
                        v = rest;
                    }
                } else {
                    String derived = minecraftVersionFromForgelike(ModLoaderType.NEOFORGE, v);
                    if (derived != null && v.length() > derived.length() + 1
                            && v.charAt(derived.length()) == '-') {
                        v = v.substring(derived.length() + 1);
                    }
                }
            }
            default -> {
            }
        }
        return v.trim();
    }

    /**
     * Extracts a Minecraft version encoded in a Forge/NeoForge version string
     * such as {@code 1.20.1-47.2.0} or {@code 21.4.147}; returns {@code null}
     * when the string does not encode one.
     */
    static String minecraftVersionFromForgelike(ModLoaderType type, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String v = raw.trim();
        if (type == ModLoaderType.FORGE) {
            int dash = v.indexOf('-');
            if (dash > 0) {
                String prefix = v.substring(0, dash);
                String rest = v.substring(dash + 1);
                if (!rest.isBlank() && looksLikeMinecraftVersion(prefix)) {
                    return prefix;
                }
            }
            return null;
        }
        if (type == ModLoaderType.NEOFORGE) {
            int dash = v.indexOf('-');
            if (dash > 0) {
                String prefix = v.substring(0, dash);
                String rest = v.substring(dash + 1);
                if (!rest.isBlank() && looksLikeMinecraftVersion(prefix)) {
                    return prefix;
                }
            }
            String decoded = NeoForgeVersionProvider.minecraftVersionOf(v);
            if (decoded != null) {
                return decoded;
            }
            if (dash > 0) {
                decoded = NeoForgeVersionProvider.minecraftVersionOf(v.substring(dash + 1));
                if (decoded != null) {
                    return decoded;
                }
            }
            return null;
        }
        return null;
    }

    private static boolean looksLikeMinecraftVersion(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String v = value.trim();
        if (!Character.isDigit(v.charAt(0))) {
            return false;
        }
        // Must contain a dot: "1.20.1", "26.1"; dripstone-like snapshots
        // ("1.20-pre1") are also accepted.
        return v.contains(".");
    }

    /**
     * Parses a version JSON id (or profile/installed version identifier)
     * into loader family, loader version and Minecraft version.
     */
    static ParsedVersionId parseVersionId(String rawId, String knownMc) {
        if (rawId == null || rawId.isBlank()) {
            return new ParsedVersionId(null, "", knownMc == null ? "" : knownMc);
        }
        String id = rawId.trim();
        String lower = id.toLowerCase(Locale.ROOT);
        String mc = knownMc == null ? "" : knownMc.trim();

        if (lower.startsWith("fabric-loader-") || lower.startsWith("fabric-loader:")) {
            String rest = id.substring(id.indexOf('-') >= 0 && id.startsWith("fabric-loader-")
                    ? "fabric-loader-".length() : "fabric-loader:".length());
            return splitLoaderAndMc(ModLoaderType.FABRIC, rest, mc);
        }
        if (lower.startsWith("quilt-loader-") || lower.startsWith("quilt-loader:")) {
            String rest = id.substring(lower.startsWith("quilt-loader-")
                    ? "quilt-loader-".length() : "quilt-loader:".length());
            return splitLoaderAndMc(ModLoaderType.QUILT, rest, mc);
        }
        if (lower.startsWith("forge-")) {
            return new ParsedVersionId(ModLoaderType.FORGE,
                    normalizeLoaderVersion(ModLoaderType.FORGE,
                            id.substring("forge-".length()), mc), mc);
        }
        int forgeIdx = lower.indexOf("-forge-");
        if (forgeIdx > 0) {
            String mcPrefix = id.substring(0, forgeIdx);
            if (!mc.isBlank() && !mcPrefix.equalsIgnoreCase(mc)
                    && looksLikeMinecraftVersion(mcPrefix)) {
                mc = mcPrefix;
            }
            return new ParsedVersionId(ModLoaderType.FORGE,
                    normalizeLoaderVersion(ModLoaderType.FORGE,
                            id.substring(forgeIdx + "-forge-".length()), mc), mc);
        }
        int neoIdx = lower.indexOf("-neoforge-");
        if (neoIdx > 0) {
            String mcPrefix = id.substring(0, neoIdx);
            if (looksLikeMinecraftVersion(mcPrefix)) {
                mc = mcPrefix;
            }
            return new ParsedVersionId(ModLoaderType.NEOFORGE,
                    normalizeLoaderVersion(ModLoaderType.NEOFORGE,
                            id.substring(neoIdx + "-neoforge-".length()), mc), mc);
        }
        if (lower.startsWith("neoforge-")) {
            String ver = normalizeLoaderVersion(ModLoaderType.NEOFORGE,
                    id.substring("neoforge-".length()), mc);
            if (mc.isBlank()) {
                String derived = minecraftVersionFromForgelike(ModLoaderType.NEOFORGE, ver);
                if (derived != null) {
                    mc = derived;
                }
            }
            return new ParsedVersionId(ModLoaderType.NEOFORGE, ver, mc);
        }
        if (lower.startsWith("fabric-")) {
            return splitLoaderAndMc(ModLoaderType.FABRIC,
                    id.substring("fabric-".length()), mc);
        }
        if (lower.startsWith("quilt-")) {
            return splitLoaderAndMc(ModLoaderType.QUILT,
                    id.substring("quilt-".length()), mc);
        }
        // Forge version JSON ids look like "1.20.1-47.4.10" or plain MC ids.
        int dash = id.indexOf('-');
        if (dash > 0 && mc.isBlank()) {
            String prefix = id.substring(0, dash);
            String rest = id.substring(dash + 1);
            if (looksLikeMinecraftVersion(prefix) && !rest.isBlank()
                    && Character.isDigit(rest.charAt(0))) {
                // Could be Forge "<mc>-<forge>" or a snapshot id. A second
                // numeric part with dots strongly suggests Forge.
                if (rest.contains(".")) {
                    return new ParsedVersionId(ModLoaderType.FORGE,
                            normalizeLoaderVersion(ModLoaderType.FORGE, rest, prefix),
                            prefix);
                }
            }
        }
        // Plain Minecraft version id.
        if (lower.matches("\\d+\\.\\d+(?:\\.\\d+)?(?:[-+][a-z0-9._-]+)?")) {
            return new ParsedVersionId(ModLoaderType.VANILLA, "", id);
        }
        return new ParsedVersionId(null, "", mc);
    }

    private static ParsedVersionId splitLoaderAndMc(ModLoaderType type, String rest,
                                                     String knownMc) {
        String value = rest.trim();
        String mc = knownMc == null ? "" : knownMc.trim();
        String loaderVersion;
        if (!mc.isEmpty() && value.toLowerCase(Locale.ROOT)
                .endsWith("-" + mc.toLowerCase(Locale.ROOT))) {
            loaderVersion = value.substring(0, value.length() - mc.length() - 1);
        } else {
            String[] parts = value.split("-");
            String foundMc = mc;
            int cut = -1;
            if (parts.length >= 2) {
                // Find the right-most version-looking suffix that looks like
                // a Minecraft version (digit.digit...).
                for (int i = parts.length - 1; i >= 1; i--) {
                    String suffix = String.join("-",
                            java.util.Arrays.copyOfRange(parts, i, parts.length));
                    if (looksLikeMinecraftVersion(suffix)
                            && suffix.matches("\\d+\\.\\d+(?:\\.\\d+)?(?:[-+][a-z0-9._-]+)?")) {
                        cut = i;
                        foundMc = suffix;
                        break;
                    }
                }
            }
            if (cut > 0) {
                loaderVersion = String.join("-",
                        java.util.Arrays.copyOfRange(parts, 0, cut));
                mc = foundMc;
            } else {
                loaderVersion = value;
            }
        }
        String normalized = normalizeLoaderVersion(type, loaderVersion, mc);
        return new ParsedVersionId(type, normalized, mc);
    }

    /** Parses a CurseForge modLoader id such as {@code fabric-0.15.11}. */
    static CurseForgeLoader parseCurseForgeLoaderId(String id, String mc) {
        if (id == null || id.isBlank()) {
            return new CurseForgeLoader(null, "");
        }
        String value = id.trim();
        int dash = value.indexOf('-');
        if (dash < 0) {
            ModLoaderType type = parseLoaderKey(value);
            return new CurseForgeLoader(type, "");
        }
        String family = value.substring(0, dash);
        String version = value.substring(dash + 1);
        ModLoaderType type = parseLoaderKey(family);
        if (type == null) {
            // The id could itself be an unknown family with dashes.
            return new CurseForgeLoader(null, "");
        }
        if (type == ModLoaderType.VANILLA) {
            return new CurseForgeLoader(ModLoaderType.VANILLA, "");
        }
        return new CurseForgeLoader(type,
                normalizeLoaderVersion(type, version, mc));
    }
}
