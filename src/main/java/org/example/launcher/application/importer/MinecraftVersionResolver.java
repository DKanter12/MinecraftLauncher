package org.example.launcher.application.importer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.example.launcher.domain.model.ModLoaderType;

/**
 * Detects pack metadata (name, Minecraft version, loader family/version,
 * content directory) from launcher files, version JSON files, jars metadata
 * and generic manifests. Never invents an exact loader version from a
 * version range: if metadata only gives constraints, the loader version is
 * left blank so the user chooses it manually.
 */
final class MinecraftVersionResolver {

    private static final String MODRINTH_INDEX = "modrinth.index.json";

    private MinecraftVersionResolver() {
    }

    record Detected(
            String minecraftVersion,
            ModLoaderType loaderType,
            String loaderVersion,
            boolean loaderVersionKnown,
            String name,
            String version,
            String description,
            String contentRoot,
            Set<String> excludedTopLevel,
            List<String> components,
            List<String> warnings,
            List<String> criticalErrors,
            int unsupportedRemoteFiles,
            boolean serverOverridesPresent) {
    }

    private static final class Acc {
        final String fallbackName;
        String mc = "";
        ModLoaderType loaderType;
        String loaderVersion = "";
        boolean loaderUnknownExplicit;
        String name = "";
        String version = "";
        String description = "";
        String contentRoot = "";
        String instanceGameDir = "";
        String cfOverridesDir = "overrides";
        final List<String> warnings = new ArrayList<>();
        final List<String> criticalErrors = new ArrayList<>();
        final Set<String> excludedTopLevel = new LinkedHashSet<>();
        int unsupportedRemoteFiles;
        boolean serverOverridesPresent;

        Acc(String fallbackName) {
            this.fallbackName = fallbackName == null ? "" : fallbackName;
        }
    }

    private record VersionInfo(String mc, ModLoaderType loaderType,
                               String loaderVersion, String name, String version) {
    }

    private static final class ModSignals {
        final Map<String, Integer> mcVotes = new LinkedHashMap<>();
        final Set<ModLoaderType> loaderSignals = EnumSet.noneOf(ModLoaderType.class);
        int jarCount;
        int unreadable;
    }

    static Detected detect(Path packRoot, ImportFormat format, String fallbackName) {
        Acc acc = new Acc(fallbackName);
        if (format == null) {
            format = ImportFormat.GENERIC_FOLDER;
        }
        if (format == ImportFormat.MODRINTH_MRPACK) {
            // MRPACK is handled directly from modrinth.index.json by the analyzer.
            return new Detected("", null, "", false, acc.fallbackName, "", "", "",
                    Set.of(), List.of(), List.of(), List.of(), 0, false);
        }

        switch (format) {
            case PRISM_INSTANCE -> {
                Map<String, String> cfg = readInstanceCfg(packRoot.resolve("instance.cfg"), acc);
                if (!cfg.isEmpty()) {
                    String n = cfg.get("name");
                    if (n != null && !n.isBlank() && acc.name.isBlank()) {
                        acc.name = n.trim();
                    }
                    String v = firstNonBlank(cfg.get("packVersion"), cfg.get("PackVersion"));
                    if (!v.isBlank() && acc.version.isBlank()) {
                        acc.version = v.trim();
                    }
                    String gd = cfg.get("gameDir");
                    if (gd != null && !gd.isBlank()) {
                        acc.instanceGameDir = gd.trim();
                    }
                }
                parseMmcPack(packRoot.resolve("mmc-pack.json"), acc);
                String fromCfg = safeRelativeDir(packRoot, acc.instanceGameDir, acc,
                        "gameDir in instance.cfg");
                if (fromCfg != null) {
                    acc.contentRoot = fromCfg;
                } else if (Files.isDirectory(packRoot.resolve(".minecraft"))) {
                    acc.contentRoot = ".minecraft";
                } else if (Files.isDirectory(packRoot.resolve("minecraft"))) {
                    acc.contentRoot = "minecraft";
                } else {
                    acc.contentRoot = "";
                }
            }
            case MODRINTH_APP -> {
                parseProfileJson(packRoot.resolve("profile.json"), acc, true);
                if (Files.isDirectory(packRoot.resolve("minecraft"))) {
                    acc.contentRoot = "minecraft";
                } else if (Files.isDirectory(packRoot.resolve(".minecraft"))) {
                    acc.contentRoot = ".minecraft";
                } else {
                    acc.contentRoot = "";
                }
            }
            case CURSEFORGE_MANIFEST -> {
                parseCurseForgeManifest(packRoot.resolve("manifest.json"), acc);
                String overrides = safeRelativeDir(packRoot, acc.cfOverridesDir, acc,
                        "overrides in manifest.json");
                if (overrides != null) {
                    acc.contentRoot = overrides;
                } else {
                    acc.contentRoot = "";
                }
            }
            default -> {
                if (Files.isDirectory(packRoot.resolve(".minecraft"))) {
                    acc.contentRoot = ".minecraft";
                } else if (Files.isDirectory(packRoot.resolve("minecraft"))
                        && hasContentMarkers(packRoot.resolve("minecraft"))) {
                    acc.contentRoot = "minecraft";
                } else {
                    acc.contentRoot = "";
                }
                Path versionFile = packRoot.resolve("version.json");
                if (Files.isRegularFile(versionFile)) {
                    parseRootVersionJson(versionFile, acc);
                }
                Path profileFile = packRoot.resolve("profile.json");
                if (Files.isRegularFile(profileFile)) {
                    parseProfileJson(profileFile, acc, false);
                }
            }
        }

        Path contentRootAbs = resolveContentRoot(packRoot, acc.contentRoot);
        if (contentRootAbs == null) {
            acc.contentRoot = "";
            contentRootAbs = packRoot;
        }
        if (acc.contentRoot.isBlank()) {
            for (String meta : new String[]{MODRINTH_INDEX, "manifest.json",
                    "mmc-pack.json", "instance.cfg", "profile.json", "version.json"}) {
                if (Files.isRegularFile(packRoot.resolve(meta))) {
                    acc.excludedTopLevel.add(meta);
                }
            }
        }

        ModSignals modSignals = scanMods(contentRootAbs, acc);
        applyModFallback(acc, modSignals);
        scanVersions(contentRootAbs, packRoot, acc);

        Path serverOverrides = contentRootAbs.resolve("server-overrides");
        if (hasAnyFile(serverOverrides)) {
            acc.serverOverridesPresent = true;
        } else if (!contentRootAbs.equals(packRoot)
                && hasAnyFile(packRoot.resolve("server-overrides"))) {
            acc.serverOverridesPresent = true;
        }
        if (acc.serverOverridesPresent) {
            addWarningOnce(acc, LangHelper.tr("import.warn.server_overrides"));
        }
        if (acc.loaderType == null) {
            addWarningOnce(acc, LangHelper.tr("import.warn.loader_unknown"));
        } else if (acc.loaderType != ModLoaderType.VANILLA
                && acc.loaderVersion.isBlank()) {
            addWarningOnce(acc, LangHelper.tr("import.warn.loader_version_unknown"));
        }
        if (acc.mc.isBlank()) {
            addWarningOnce(acc, LangHelper.tr("import.warn.mc_missing"));
        }

        List<String> warnings = new ArrayList<>(new LinkedHashSet<>(acc.warnings));
        List<String> criticalErrors = new ArrayList<>(new LinkedHashSet<>(acc.criticalErrors));
        List<String> components = ImportPaths.componentsOf(acc.mc, acc.loaderType,
                acc.loaderVersion);
        boolean loaderVersionKnown = acc.loaderType == ModLoaderType.VANILLA
                || (acc.loaderType != null && !acc.loaderVersion.isBlank());
        String name = acc.name.isBlank() ? acc.fallbackName : acc.name;
        return new Detected(acc.mc.trim(),
                acc.loaderType,
                acc.loaderType == null ? "" : acc.loaderVersion.trim(),
                loaderVersionKnown,
                name,
                acc.version,
                acc.description,
                acc.contentRoot,
                Set.copyOf(acc.excludedTopLevel),
                components,
                warnings,
                criticalErrors,
                acc.unsupportedRemoteFiles,
                acc.serverOverridesPresent);
    }

    // ------------------------------------------------------------------
    //  Launcher metadata files
    // ------------------------------------------------------------------

    private static Map<String, String> readInstanceCfg(Path file, Acc acc) {
        Map<String, String> result = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) {
            return result;
        }
        try {
            for (String rawLine : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String line = rawLine;
                if (!line.isEmpty() && line.charAt(0) == '\uFEFF') {
                    line = line.substring(1);
                }
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) {
                    continue;
                }
                int eq = line.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim();
                String value = line.substring(eq + 1).trim();
                if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                    value = value.substring(1, value.length() - 1);
                }
                result.put(key, value);
            }
        } catch (IOException e) {
            addWarningOnce(acc, LangHelper.tr("import.warn.instance_cfg_parse",
                    e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
        return result;
    }

    private static void parseMmcPack(Path file, Acc acc) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        JsonObject obj = readObject(file, acc, "import.warn.mmc_parse");
        if (obj == null) {
            return;
        }
        JsonElement compsEl = obj.get("components");
        if (compsEl == null || !compsEl.isJsonArray()) {
            return;
        }
        String mc = "";
        List<String[]> loaders = new ArrayList<>();
        List<String> unknownComponents = new ArrayList<>();
        for (JsonElement elem : compsEl.getAsJsonArray()) {
            if (!elem.isJsonObject()) {
                continue;
            }
            JsonObject comp = elem.getAsJsonObject();
            String uid = str(comp, "uid", "").trim();
            String version = str(comp, "version", "").trim();
            if (uid.isEmpty()) {
                continue;
            }
            if (uid.equalsIgnoreCase("net.minecraft") || uid.equalsIgnoreCase("minecraft")) {
                if (!version.isEmpty()) {
                    mc = version;
                }
                continue;
            }
            ModLoaderType type = LoaderResolver.parseComponentUid(uid);
            if (type == null || type == ModLoaderType.VANILLA) {
                if (type == null) {
                    unknownComponents.add(uid + (version.isEmpty() ? "" : " " + version));
                }
                continue;
            }
            loaders.add(new String[]{uid, type.name(), version});
        }
        if (!mc.isBlank()) {
            setMc(acc, mc, "mmc-pack.json");
        }
        ModLoaderType foundType = null;
        String foundVersionRaw = "";
        if (!loaders.isEmpty()) {
            String[] first = loaders.get(0);
            foundType = ModLoaderType.valueOf(first[1]);
            foundVersionRaw = first[2];
            for (int i = 1; i < loaders.size(); i++) {
                if (!loaders.get(i)[1].equals(first[1])) {
                    addWarningOnce(acc, LangHelper.tr("import.warn.multiple_loader_components",
                            loaders.get(i)[0]));
                }
            }
        }
        if (foundType != null) {
            String normalized = LoaderResolver.normalizeLoaderVersion(
                    foundType, foundVersionRaw, acc.mc);
            setLoader(acc, foundType, normalized, "mmc-pack.json");
        } else if (!unknownComponents.isEmpty()) {
            acc.loaderUnknownExplicit = true;
            addWarningOnce(acc, LangHelper.tr("import.warn.unknown_loader_component",
                    String.join(", ", unknownComponents)));
        }
    }

    private static boolean parseProfileJson(Path file, Acc acc, boolean reportParseError) {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        JsonObject obj = readObject(file, acc,
                reportParseError ? "import.warn.profile_parse" : null);
        if (obj == null) {
            return false;
        }
        boolean recognised = false;
        String name = str(obj, "name", "").trim();
        if (!name.isEmpty()) {
            recognised = true;
            if (acc.name.isBlank()) {
                acc.name = name;
            }
        }
        String version = str(obj, "version", "").trim();
        if (!version.isEmpty() && acc.version.isBlank()) {
            acc.version = version;
        }
        String desc = str(obj, "description", "").trim();
        if (!desc.isEmpty() && acc.description.isBlank()) {
            acc.description = desc;
        }
        String mc = firstNonBlank(
                str(obj, "game_version", ""),
                str(obj, "gameVersion", ""),
                str(obj, "minecraft_version", ""),
                str(obj, "minecraftVersion", ""),
                str(obj, "mc_version", ""));
        if (!mc.isBlank()) {
            recognised = true;
            setMc(acc, mc.trim(), "profile.json");
        }
        String loaderRaw = firstNonBlank(
                str(obj, "loader", ""),
                str(obj, "loader_type", ""),
                str(obj, "loaderType", ""));
        String loaderVersionRaw = firstNonBlank(
                valueToString(obj.get("loader_version")),
                valueToString(obj.get("loaderVersion")));
        if (!loaderRaw.isBlank()) {
            recognised = true;
            ModLoaderType type = LoaderResolver.parseLoaderKey(loaderRaw);
            if (type == null) {
                acc.loaderUnknownExplicit = true;
                addWarningOnce(acc, LangHelper.tr("import.warn.unknown_loader_metadata",
                        loaderRaw));
            } else {
                String normalized = type == ModLoaderType.VANILLA
                        ? "" : LoaderResolver.normalizeLoaderVersion(type,
                                loaderVersionRaw, acc.mc);
                setLoader(acc, type, normalized, "profile.json");
            }
        }
        return recognised;
    }

    private static boolean parseCurseForgeManifest(Path file, Acc acc) {
        if (!Files.isRegularFile(file)) {
            return false;
        }
        JsonObject obj = readObject(file, acc, "import.warn.cf_parse");
        if (obj == null) {
            return false;
        }
        String name = str(obj, "name", "").trim();
        if (!name.isEmpty() && acc.name.isBlank()) {
            acc.name = name;
        }
        String version = str(obj, "version", "").trim();
        if (!version.isEmpty() && acc.version.isBlank()) {
            acc.version = version;
        }
        String author = str(obj, "author", "").trim();
        String desc = str(obj, "description", "").trim();
        if (!desc.isEmpty()) {
            if (acc.description.isBlank()) {
                acc.description = desc;
            }
        } else if (!author.isEmpty() && acc.description.isBlank()) {
            acc.description = LangHelper.tr("import.cf.by", author);
        }
        String overrides = "overrides";
        if (obj.has("overrides")) {
            if (obj.get("overrides").isJsonPrimitive()) {
                overrides = obj.get("overrides").getAsString().trim();
            } else {
                overrides = "";
            }
        }
        if (!overrides.isEmpty()) {
            try {
                overrides = ImportPaths.validateRelative(overrides);
            } catch (ImportException e) {
                addWarningOnce(acc, LangHelper.tr("import.warn.cf_overrides_unsafe",
                        e.getMessage()));
                overrides = "overrides";
            }
        }
        acc.cfOverridesDir = overrides;

        JsonObject minecraft = obj.has("minecraft") && obj.get("minecraft").isJsonObject()
                ? obj.getAsJsonObject("minecraft") : null;
        String mc = "";
        String loaderId = "";
        if (minecraft != null) {
            mc = str(minecraft, "version", "").trim();
            if (minecraft.has("modLoaders")
                    && minecraft.get("modLoaders").isJsonArray()) {
                JsonArray loaders = minecraft.getAsJsonArray("modLoaders");
                String firstId = "";
                String primaryId = "";
                for (JsonElement elem : loaders) {
                    if (!elem.isJsonObject()) {
                        continue;
                    }
                    JsonObject l = elem.getAsJsonObject();
                    String id = str(l, "id", "").trim();
                    if (id.isEmpty()) {
                        continue;
                    }
                    if (firstId.isEmpty()) {
                        firstId = id;
                    }
                    if (l.has("primary") && l.get("primary").isJsonPrimitive()
                            && l.get("primary").getAsBoolean()) {
                        primaryId = id;
                        break;
                    }
                }
                loaderId = primaryId.isEmpty() ? firstId : primaryId;
            }
        }
        if (!mc.isBlank()) {
            setMc(acc, mc, "manifest.json");
        }
        if (minecraft != null) {
            if (!loaderId.isBlank()) {
                LoaderResolver.CurseForgeLoader cf =
                        LoaderResolver.parseCurseForgeLoaderId(loaderId, acc.mc);
                if (cf.loaderType() == null) {
                    acc.loaderUnknownExplicit = true;
                    addWarningOnce(acc, LangHelper.tr("import.warn.unknown_loader_metadata",
                            loaderId));
                } else {
                    setLoader(acc, cf.loaderType(), cf.loaderVersion(), "manifest.json");
                }
            } else {
                setLoader(acc, ModLoaderType.VANILLA, "", "manifest.json");
            }
        }
        JsonElement files = obj.get("files");
        if (files != null && files.isJsonArray()) {
            int count = files.getAsJsonArray().size();
            if (count > 0) {
                acc.unsupportedRemoteFiles = count;
                addWarningOnce(acc, LangHelper.tr("import.warn.curseforge_files", count));
            }
        }
        return true;
    }

    private static void parseRootVersionJson(Path file, Acc acc) {
        JsonObject obj = readObject(file, acc, "import.warn.version_json_parse");
        if (obj == null) {
            return;
        }
        // Generic fields first (name/version/description and explicit fields)
        String name = str(obj, "name", "").trim();
        if (!name.isEmpty() && acc.name.isBlank()) {
            acc.name = name;
        }
        String version = str(obj, "version", "").trim();
        if (!version.isEmpty() && acc.version.isBlank()) {
            acc.version = version;
        }
        String desc = str(obj, "description", "").trim();
        if (!desc.isEmpty() && acc.description.isBlank()) {
            acc.description = desc;
        }
        String genericMc = firstNonBlank(
                str(obj, "minecraftVersion", ""),
                str(obj, "minecraft_version", ""),
                str(obj, "game_version", ""),
                str(obj, "gameVersion", ""),
                str(obj, "mcVersion", ""),
                str(obj, "mc_version", ""));
        String loaderRaw = firstNonBlank(
                str(obj, "loader", ""),
                str(obj, "loaderType", ""),
                str(obj, "loader_type", ""));
        String loaderVersionRaw = firstNonBlank(
                valueToString(obj.get("loaderVersion")),
                valueToString(obj.get("loader_version")));
        boolean genericFields = !genericMc.isBlank() || !loaderRaw.isBlank();

        if (genericFields) {
            if (!genericMc.isBlank()) {
                setMc(acc, genericMc.trim(), "version.json");
            }
            if (!loaderRaw.isBlank()) {
                ModLoaderType type = LoaderResolver.parseLoaderKey(loaderRaw);
                if (type == null) {
                    acc.loaderUnknownExplicit = true;
                    addWarningOnce(acc, LangHelper.tr("import.warn.unknown_loader_metadata",
                            loaderRaw));
                } else {
                    String normalized = type == ModLoaderType.VANILLA
                            ? "" : LoaderResolver.normalizeLoaderVersion(
                                    type, loaderVersionRaw, acc.mc);
                    setLoader(acc, type, normalized, "version.json");
                }
            } else if (!loaderVersionRaw.isBlank()) {
                // A bare version without a family cannot be applied safely.
                addWarningOnce(acc, LangHelper.tr("import.warn.loader_version_unknown"));
            }
        }

        boolean mojangStyle = obj.has("libraries") || obj.has("inheritsFrom")
                || obj.has("mainClass") || obj.has("minecraftArguments")
                || obj.has("arguments");
        if (mojangStyle) {
            VersionInfo info = parseVersionJsonObject(obj, "version.json");
            applyVersionInfo(acc, info, "version.json", true);
        }
    }

    // ------------------------------------------------------------------
    //  Version JSONs / versions directory
    // ------------------------------------------------------------------

    private static void scanVersions(Path contentRootAbs, Path packRoot, Acc acc) {
        Path versionsDir = contentRootAbs.resolve("versions");
        if (!Files.isDirectory(versionsDir)) {
            versionsDir = packRoot.resolve("versions");
        }
        if (!Files.isDirectory(versionsDir)) {
            return;
        }
        List<VersionInfo> infos = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(versionsDir)) {
            int parsedDirs = 0;
            for (Path child : stream) {
                if (parsedDirs > 128) {
                    break;
                }
                if (Files.isDirectory(child)) {
                    String dirName = child.getFileName().toString();
                    Path json = child.resolve(dirName + ".json");
                    if (!Files.isRegularFile(json)) {
                        json = findSingleJson(child);
                    }
                    if (json == null) {
                        continue;
                    }
                    JsonObject obj = readJsonSilent(json);
                    if (obj != null) {
                        VersionInfo info = parseVersionJsonObject(obj,
                                "versions/" + dirName + "/" + json.getFileName());
                        if (info != null) {
                            infos.add(info);
                            parsedDirs++;
                        }
                    }
                } else if (Files.isRegularFile(child)
                        && child.getFileName().toString().toLowerCase(Locale.ROOT)
                                .endsWith(".json")) {
                    JsonObject obj = readJsonSilent(child);
                    if (obj != null) {
                        VersionInfo info = parseVersionJsonObject(obj,
                                "versions/" + child.getFileName());
                        if (info != null) {
                            infos.add(info);
                        }
                    }
                }
            }
        } catch (IOException e) {
            addWarningOnce(acc, LangHelper.tr("import.warn.versions_read", e.getMessage()));
        }
        applyVersionInfos(acc, infos);
    }

    private static Path findSingleJson(Path dir) {
        Path found = null;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.json")) {
            for (Path p : stream) {
                if (Files.isRegularFile(p)) {
                    if (found != null) {
                        return null; // ambiguous
                    }
                    found = p;
                }
            }
        } catch (IOException e) {
            return null;
        }
        return found;
    }

    private static VersionInfo parseVersionJsonObject(JsonObject obj, String source) {
        if (obj == null) {
            return null;
        }
        String id = str(obj, "id", "").trim();
        String inherits = str(obj, "inheritsFrom", "").trim();
        LoaderResolver.ParsedVersionId parsed =
                LoaderResolver.parseVersionId(id, inherits);
        String mc = !inherits.isBlank() ? inherits : parsed.minecraftVersion();
        if (mc == null) {
            mc = "";
        }
        ModLoaderType libType = null;
        String libVersionRaw = "";
        boolean forgePreference = false;
        JsonElement libsEl = obj.get("libraries");
        if (libsEl != null && libsEl.isJsonArray()) {
            for (JsonElement elem : libsEl.getAsJsonArray()) {
                if (!elem.isJsonObject()) {
                    continue;
                }
                String name = str(elem.getAsJsonObject(), "name", "");
                if (name.isBlank()) {
                    continue;
                }
                String[] parts = name.split(":");
                if (parts.length < 3) {
                    continue;
                }
                String group = parts[0].toLowerCase(Locale.ROOT);
                String artifact = parts[1].toLowerCase(Locale.ROOT);
                String version = parts[2];
                ModLoaderType type = null;
                boolean forgeArtifact = false;
                if (group.contains("fabricmc") && artifact.contains("fabric-loader")) {
                    type = ModLoaderType.FABRIC;
                } else if (group.contains("quiltmc") && artifact.contains("quilt-loader")) {
                    type = ModLoaderType.QUILT;
                } else if (group.contains("neoforged")
                        && (artifact.equals("neoforge") || artifact.equals("loader")
                                || artifact.contains("neoforge"))) {
                    type = ModLoaderType.NEOFORGE;
                } else if (group.contains("minecraftforge")
                        && (artifact.equals("forge") || artifact.equals("fmlloader")
                                || artifact.contains("forge"))) {
                    type = ModLoaderType.FORGE;
                    forgeArtifact = artifact.equals("forge");
                }
                if (type == null) {
                    continue;
                }
                if (libType == null || (type == libType && forgeArtifact && !forgePreference)
                        || (type == libType && !forgeArtifact && libType == ModLoaderType.NEOFORGE)) {
                    libType = type;
                    libVersionRaw = version;
                    if (forgeArtifact) {
                        forgePreference = true;
                    }
                }
            }
        }
        ModLoaderType type = libType;
        String rawVersion = libVersionRaw;
        if (type == null && parsed.loaderType() != null
                && parsed.loaderType() != ModLoaderType.VANILLA) {
            type = parsed.loaderType();
            rawVersion = parsed.loaderVersion();
        }
        String mainClass = str(obj, "mainClass", "").toLowerCase(Locale.ROOT);
        if (type == null && !mainClass.isBlank()) {
            if (mainClass.contains("quiltmc")) {
                type = ModLoaderType.QUILT;
            } else if (mainClass.contains("fabricmc")) {
                type = ModLoaderType.FABRIC;
            } else if (mainClass.contains("neoforged")) {
                type = ModLoaderType.NEOFORGE;
            } else if (mainClass.contains("minecraftforge")) {
                type = ModLoaderType.FORGE;
            }
        }
        if (type == null) {
            type = parsed.loaderType();
        }
        // Derive MC from a Forge/NeoForge version string when no inheritsFrom.
        if (mc.isBlank() && type != null && type != ModLoaderType.VANILLA) {
            String derived = LoaderResolver.minecraftVersionFromForgelike(type, rawVersion);
            if (derived != null) {
                mc = derived;
            } else if (parsed.minecraftVersion() != null
                    && !parsed.minecraftVersion().isBlank()) {
                mc = parsed.minecraftVersion();
            }
        }
        String loaderVersion = "";
        if (type != null && type != ModLoaderType.VANILLA) {
            String base = rawVersion;
            if (base.isBlank() && parsed.loaderType() == type) {
                base = parsed.loaderVersion();
            }
            loaderVersion = LoaderResolver.normalizeLoaderVersion(type, base, mc);
        }
        return new VersionInfo(mc.trim(), type, loaderVersion,
                str(obj, "name", "").trim(), str(obj, "version", "").trim());
    }

    private static void applyVersionInfos(Acc acc, List<VersionInfo> infos) {
        if (infos.isEmpty()) {
            return;
        }
        List<VersionInfo> loaderInfos = new ArrayList<>();
        for (VersionInfo info : infos) {
            if (info.loaderType() != null && info.loaderType() != ModLoaderType.VANILLA) {
                loaderInfos.add(info);
            }
        }
        if (!loaderInfos.isEmpty()) {
            // Filter conflicting entries by already known Minecraft version.
            List<VersionInfo> filtered = new ArrayList<>();
            if (!acc.mc.isBlank()) {
                for (VersionInfo info : loaderInfos) {
                    if (info.mc().isBlank() || info.mc().equalsIgnoreCase(acc.mc)) {
                        filtered.add(info);
                    }
                }
            }
            if (filtered.isEmpty()) {
                filtered = loaderInfos;
            }
            Map<String, VersionInfo> distinct = new LinkedHashMap<>();
            for (VersionInfo info : filtered) {
                String key = info.loaderType().name() + "|" + info.loaderVersion()
                        + "|" + info.mc();
                distinct.putIfAbsent(key, info);
            }
            if (distinct.size() == 1) {
                VersionInfo chosen = distinct.values().iterator().next();
                applyVersionInfo(acc, chosen, "versions/", false);
            } else {
                // If all conflicting loader entries agree on MC, we can still
                // use that; loader version stays unknown (manual choice).
                Set<String> mcs = new LinkedHashSet<>();
                for (VersionInfo info : distinct.values()) {
                    if (!info.mc().isBlank()) {
                        mcs.add(info.mc());
                    }
                }
                if (mcs.size() == 1 && acc.mc.isBlank()) {
                    acc.mc = mcs.iterator().next();
                }
                addWarningOnce(acc, LangHelper.tr("import.warn.multiple_versions",
                        describeVersions(distinct.values())));
            }
            return;
        }
        // Only vanilla version JSONs (or unrecognized loader versions).
        Set<String> mcs = new LinkedHashSet<>();
        for (VersionInfo info : infos) {
            if (!info.mc().isBlank()) {
                mcs.add(info.mc());
            }
        }
        if (mcs.size() == 1) {
            String only = mcs.iterator().next();
            if (acc.mc.isBlank()) {
                acc.mc = only;
            } else if (!acc.mc.equalsIgnoreCase(only)) {
                addWarningOnce(acc, LangHelper.tr("import.warn.mc_conflict",
                        acc.mc, only, "versions/"));
            }
        } else if (mcs.size() > 1) {
            addWarningOnce(acc, LangHelper.tr("import.warn.versions_ambiguous",
                    String.join(", ", mcs)));
        }
    }

    private static void applyVersionInfo(Acc acc, VersionInfo info, String source,
                                         boolean allowOverwriteMissing) {
        if (info == null) {
            return;
        }
        if (!info.mc().isBlank()) {
            if (acc.mc.isBlank()) {
                acc.mc = info.mc();
            } else if (!acc.mc.equalsIgnoreCase(info.mc())) {
                addWarningOnce(acc, LangHelper.tr("import.warn.mc_conflict",
                        acc.mc, info.mc(), source));
            }
        }
        if (info.loaderType() != null && info.loaderType() != ModLoaderType.VANILLA) {
            if (acc.loaderType == ModLoaderType.VANILLA) {
                addWarningOnce(acc, LangHelper.tr("import.warn.loader_conflict",
                        "Vanilla", info.loaderType().displayName() + " "
                                + info.loaderVersion()));
                return;
            }
            if (acc.loaderType == null && !acc.loaderUnknownExplicit) {
                acc.loaderType = info.loaderType();
                acc.loaderVersion = info.loaderVersion();
            } else if (acc.loaderType == info.loaderType()) {
                if (acc.loaderVersion.isBlank() && !info.loaderVersion().isBlank()) {
                    acc.loaderVersion = info.loaderVersion();
                } else if (!acc.loaderVersion.isBlank()
                        && !info.loaderVersion().isBlank()
                        && !acc.loaderVersion.equalsIgnoreCase(info.loaderVersion())) {
                    addWarningOnce(acc, LangHelper.tr("import.warn.loader_conflict",
                            acc.loaderType.displayName() + " " + acc.loaderVersion,
                            info.loaderType().displayName() + " " + info.loaderVersion()));
                }
            } else {
                String current = acc.loaderType == null
                        ? LangHelper.tr("import.warn.loader_unknown")
                        : acc.loaderType.displayName() + " " + acc.loaderVersion;
                addWarningOnce(acc, LangHelper.tr("import.warn.loader_conflict",
                        current,
                        info.loaderType().displayName() + " " + info.loaderVersion()));
            }
        }
        if (acc.name.isBlank() && !info.name().isBlank()) {
            acc.name = info.name();
        }
        if (acc.version.isBlank() && !info.version().isBlank()) {
            acc.version = info.version();
        }
    }

    private static String describeVersions(Iterable<VersionInfo> infos) {
        List<String> labels = new ArrayList<>();
        for (VersionInfo info : infos) {
            labels.add(info.loaderType().displayName() + " " + info.loaderVersion()
                    + (info.mc().isBlank() ? "" : " (MC " + info.mc() + ")"));
        }
        return String.join(", ", labels);
    }

    // ------------------------------------------------------------------
    //  Mods metadata scan
    // ------------------------------------------------------------------

    private static ModSignals scanMods(Path contentRootAbs, Acc acc) {
        ModSignals signals = new ModSignals();
        Path modsDir = contentRootAbs.resolve("mods");
        if (!Files.isDirectory(modsDir)) {
            return signals;
        }
        List<Path> jars = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir)) {
            for (Path child : stream) {
                if (!Files.isRegularFile(child) || Files.isSymbolicLink(child)) {
                    continue;
                }
                String n = child.getFileName().toString().toLowerCase(Locale.ROOT);
                if (n.endsWith(".jar")) {
                    jars.add(child);
                }
            }
        } catch (IOException e) {
            return signals;
        }
        signals.jarCount = jars.size();
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                readModEntry(zip, "fabric.mod.json", signals, "fabric");
                readModEntry(zip, "quilt.mod.json", signals, "quilt");
                readModEntry(zip, "META-INF/neoforge.mods.toml", signals, "neoforge");
                readModEntry(zip, "META-INF/mods.toml", signals, "forge");
                readModEntry(zip, "mcmod.info", signals, "mcmod");
            } catch (IOException | RuntimeException e) {
                signals.unreadable++;
            }
        }
        if (signals.unreadable > 0) {
            addWarningOnce(acc, LangHelper.tr("import.warn.mods_unreadable",
                    signals.unreadable));
        }
        return signals;
    }

    private static void readModEntry(ZipFile zip, String entryName,
                                     ModSignals signals, String kind) {
        ZipEntry entry = zip.getEntry(entryName);
        if (entry == null || entry.isDirectory()) {
            return;
        }
        if (entry.getSize() > 2L * 1024L * 1024L) {
            return;
        }
        String text;
        try {
            byte[] bytes;
            try (var in = zip.getInputStream(entry)) {
                bytes = in.readNBytes(2 * 1024 * 1024);
            }
            text = new String(bytes, StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
        } catch (IOException | RuntimeException e) {
            return;
        }
        try {
            switch (kind) {
                case "fabric" -> {
                    signals.loaderSignals.add(ModLoaderType.FABRIC);
                    JsonElement root = JsonParser.parseString(text);
                    if (root.isJsonObject()) {
                        JsonObject obj = root.getAsJsonObject();
                        JsonObject depends = obj.has("depends")
                                && obj.get("depends").isJsonObject()
                                ? obj.getAsJsonObject("depends") : null;
                        if (depends != null) {
                            addMcConstraint(signals.mcVotes,
                                    str(depends, "minecraft", ""));
                            if (depends.keySet().stream().anyMatch(k ->
                                    k.equalsIgnoreCase("quilt_loader")
                                            || k.equalsIgnoreCase("quilt-loader"))) {
                                signals.loaderSignals.add(ModLoaderType.QUILT);
                            }
                        }
                    }
                }
                case "quilt" -> {
                    signals.loaderSignals.add(ModLoaderType.QUILT);
                    JsonElement root = JsonParser.parseString(text);
                    if (root.isJsonObject()) {
                        JsonObject obj = root.getAsJsonObject();
                        JsonObject ql = obj.has("quilt_loader")
                                && obj.get("quilt_loader").isJsonObject()
                                ? obj.getAsJsonObject("quilt_loader") : null;
                        if (ql != null && ql.has("depends")) {
                            parseQuiltDepends(ql.get("depends"), signals);
                        }
                    }
                }
                case "neoforge", "forge" -> {
                    ModLoaderType type = kind.equals("neoforge")
                            ? ModLoaderType.NEOFORGE : ModLoaderType.FORGE;
                    if (kind.equals("forge") && text.toLowerCase(Locale.ROOT)
                            .contains("neoforge")) {
                        type = ModLoaderType.NEOFORGE;
                    }
                    signals.loaderSignals.add(type);
                    parseModsToml(text, signals);
                }
                case "mcmod" -> {
                    signals.loaderSignals.add(ModLoaderType.FORGE);
                    JsonElement root = JsonParser.parseString(text);
                    if (root.isJsonArray()) {
                        for (JsonElement elem : root.getAsJsonArray()) {
                            collectMcmodInfo(elem, signals);
                        }
                    } else {
                        collectMcmodInfo(root, signals);
                    }
                }
                default -> {
                }
            }
        } catch (RuntimeException ignored) {
            // Broken mod metadata must not abort analysis.
        }
    }

    private static void parseQuiltDepends(JsonElement depends, ModSignals signals) {
        if (depends == null) {
            return;
        }
        if (depends.isJsonArray()) {
            for (JsonElement elem : depends.getAsJsonArray()) {
                parseQuiltDependencyEntry(elem, signals);
            }
        } else if (depends.isJsonObject()) {
            JsonObject obj = depends.getAsJsonObject();
            if (obj.has("id")) {
                parseQuiltDependencyEntry(obj, signals);
            } else {
                for (String key : obj.keySet()) {
                    if (key.equalsIgnoreCase("minecraft")) {
                        addMcConstraint(signals.mcVotes,
                                valueToString(obj.get(key)));
                    }
                }
            }
        }
    }

    private static void parseQuiltDependencyEntry(JsonElement elem,
                                                  ModSignals signals) {
        if (elem == null) {
            return;
        }
        if (elem.isJsonObject()) {
            JsonObject dep = elem.getAsJsonObject();
            String id = str(dep, "id", "");
            if (id.equalsIgnoreCase("minecraft")) {
                addMcConstraint(signals.mcVotes,
                        firstNonBlank(str(dep, "versions", ""),
                                valueToString(dep.get("version"))));
            } else if (id.equalsIgnoreCase("quilt_loader")
                    || id.equalsIgnoreCase("quilt-loader")) {
                signals.loaderSignals.add(ModLoaderType.QUILT);
            }
        } else if (elem.isJsonPrimitive()) {
            addMcConstraint(signals.mcVotes, elem.getAsString());
        }
    }

    private static void parseModsToml(String text, ModSignals signals) {
        // Split dependency blocks; each block has modId and versionRange.
        String[] parts = text.split("\\[\\[dependencies");
        for (int i = 1; i < parts.length; i++) {
            String block = parts[i];
            Matcher idM = Pattern.compile("(?m)^\\s*modId\\s*=\\s*\"([^\"]+)\"")
                    .matcher(block);
            Matcher rangeM = Pattern.compile(
                    "(?m)^\\s*versionRange\\s*=\\s*\"([^\"]*)\"").matcher(block);
            if (!idM.find()) {
                continue;
            }
            String modId = idM.group(1).trim();
            String range = rangeM.find() ? rangeM.group(1) : "";
            if (modId.equalsIgnoreCase("minecraft")) {
                addMcConstraint(signals.mcVotes, range);
            } else if (modId.equalsIgnoreCase("forge")) {
                signals.loaderSignals.add(ModLoaderType.FORGE);
            } else if (modId.equalsIgnoreCase("neoforge")) {
                signals.loaderSignals.add(ModLoaderType.NEOFORGE);
            }
        }
    }

    private static void collectMcmodInfo(JsonElement elem, ModSignals signals) {
        if (elem == null || !elem.isJsonObject()) {
            return;
        }
        JsonObject obj = elem.getAsJsonObject();
        String mc = firstNonBlank(str(obj, "mcversion", ""),
                str(obj, "mcVersion", ""));
        if (!mc.isBlank()) {
            String extracted = extractExactMinecraftVersion(mc);
            if (extracted != null) {
                signals.mcVotes.merge(extracted, 1, Integer::sum);
            }
        }
    }

    private static void addMcConstraint(Map<String, Integer> votes, String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        Set<String> extracted = new LinkedHashSet<>();
        for (String alt : raw.split("\\|\\|")) {
            String v = extractExactMinecraftVersion(alt);
            if (v != null) {
                extracted.add(v);
            }
        }
        if (extracted.size() == 1) {
            votes.merge(extracted.iterator().next(), 1, Integer::sum);
        }
    }

    /**
     * Extracts an unambiguous Minecraft version from a dependency constraint.
     * Only plain versions, {@code =version}, and single/short ranges with a
     * concrete lower bound are accepted; broad ranges and wildcards are
     * ignored to avoid guessing a wrong game version.
     */
    static String extractExactMinecraftVersion(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        while (s.startsWith("=")) {
            s = s.substring(1).trim();
        }
        if (s.isEmpty() || s.contains(" ") || s.contains("*") || s.contains("x")
                || s.contains("X") || s.startsWith(">") || s.startsWith("<")
                || s.startsWith("~") || s.startsWith("^")) {
            return null;
        }
        if (s.matches("\\d+\\.\\d+(?:\\.\\d+)?(?:[-+][A-Za-z0-9._-]+)?")) {
            return s;
        }
        if ((s.startsWith("[") || s.startsWith("("))
                && (s.endsWith("]") || s.endsWith(")"))) {
            String inner = s.substring(1, s.length() - 1).trim();
            if (inner.isEmpty()) {
                return null;
            }
            String[] parts = inner.split(",", -1);
            String lower = parts[0].trim();
            if (!lower.matches("\\d+\\.\\d+(?:\\.\\d+)?")) {
                return null;
            }
            if (parts.length == 1) {
                return lower;
            }
            if (parts.length == 2) {
                // Multi-part version (three components) as lower bound in a
                // Forge range such as [1.20.1,1.20.2) uniquely identifies the
                // game version line.
                if (lower.matches("\\d+\\.\\d+\\.\\d+")) {
                    return lower;
                }
            }
        }
        return null;
    }

    private static void applyModFallback(Acc acc, ModSignals ms) {
        if (!ms.mcVotes.isEmpty()) {
            String top = uniqueTop(ms.mcVotes);
            if (top != null) {
                if (acc.mc.isBlank()) {
                    acc.mc = top;
                } else if (!acc.mc.equalsIgnoreCase(top)) {
                    addWarningOnce(acc, LangHelper.tr("import.warn.mods_mc_conflict",
                            acc.mc, top));
                }
            } else if (acc.mc.isBlank()) {
                addWarningOnce(acc, LangHelper.tr("import.warn.mods_mc_conflict",
                        formatVotes(ms.mcVotes)));
            }
        }
        if (acc.loaderType == ModLoaderType.VANILLA) {
            if (ms.jarCount > 0 && !ms.loaderSignals.isEmpty()) {
                addWarningOnce(acc, LangHelper.tr("import.warn.loader_conflict",
                        "Vanilla", dominantModLoaderLabel(ms.loaderSignals)));
            }
            return;
        }
        if (acc.loaderType != null) {
            if (!ms.loaderSignals.isEmpty()
                    && !ms.loaderSignals.contains(acc.loaderType)
                    && !(acc.loaderType == ModLoaderType.QUILT
                            && ms.loaderSignals.contains(ModLoaderType.FABRIC))) {
                addWarningOnce(acc, LangHelper.tr("import.warn.loader_conflict",
                        acc.loaderType.displayName(),
                        dominantModLoaderLabel(ms.loaderSignals)));
            }
            return;
        }
        if (acc.loaderUnknownExplicit) {
            return;
        }
        if (ms.jarCount == 0) {
            // No mods and no explicit loader metadata: a plain vanilla instance.
            acc.loaderType = ModLoaderType.VANILLA;
            acc.loaderVersion = "";
            return;
        }
        if (ms.loaderSignals.isEmpty()) {
            acc.loaderUnknownExplicit = true;
            acc.warnings.add(LangHelper.tr("import.warn.mods_loader_unknown"));
            return;
        }
        ModLoaderType chosen = chooseModLoader(ms.loaderSignals);
        if (chosen == null) {
            acc.loaderUnknownExplicit = true;
            addWarningOnce(acc, LangHelper.tr("import.warn.mods_loader_conflict",
                    dominantModLoaderLabel(ms.loaderSignals)));
            return;
        }
        acc.loaderType = chosen;
        acc.loaderVersion = "";
    }

    private static ModLoaderType chooseModLoader(Set<ModLoaderType> signals) {
        boolean fabric = signals.contains(ModLoaderType.FABRIC);
        boolean quilt = signals.contains(ModLoaderType.QUILT);
        boolean forge = signals.contains(ModLoaderType.FORGE);
        boolean neo = signals.contains(ModLoaderType.NEOFORGE);
        if ((forge || neo) && (fabric || quilt)) {
            return null;
        }
        if (forge && neo) {
            return null;
        }
        if (quilt) {
            return ModLoaderType.QUILT;
        }
        if (neo) {
            return ModLoaderType.NEOFORGE;
        }
        if (forge) {
            return ModLoaderType.FORGE;
        }
        if (fabric) {
            return ModLoaderType.FABRIC;
        }
        return null;
    }

    private static String dominantModLoaderLabel(Set<ModLoaderType> signals) {
        List<String> names = new ArrayList<>();
        for (ModLoaderType type : signals) {
            names.add(type.displayName());
        }
        return String.join(", ", names);
    }

    private static String uniqueTop(Map<String, Integer> votes) {
        String best = null;
        int bestCount = -1;
        boolean tie = false;
        for (Map.Entry<String, Integer> e : votes.entrySet()) {
            if (e.getValue() > bestCount) {
                best = e.getKey();
                bestCount = e.getValue();
                tie = false;
            } else if (e.getValue() == bestCount) {
                tie = true;
            }
        }
        return tie ? null : best;
    }

    private static String formatVotes(Map<String, Integer> votes) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : votes.entrySet()) {
            parts.add(e.getKey() + " ×" + e.getValue());
        }
        return String.join(", ", parts);
    }

    // ------------------------------------------------------------------
    //  Content root and helpers
    // ------------------------------------------------------------------

    private static boolean hasContentMarkers(Path dir) {
        if (!Files.isDirectory(dir)) {
            return false;
        }
        for (String name : new String[]{"mods", "config", "defaultconfigs", "saves",
                "resourcepacks", "shaderpacks", "datapacks",
                "options.txt", "servers.dat", "optionsshaders.txt"}) {
            if (Files.exists(dir.resolve(name))) {
                return true;
            }
        }
        return false;
    }

    private static String safeRelativeDir(Path packRoot, String raw, Acc acc,
                                          String label) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized;
        try {
            normalized = ImportPaths.validateRelative(raw);
        } catch (ImportException e) {
            addWarningOnce(acc, LangHelper.tr("import.warn.gamedir_unsafe",
                    label + ": " + raw));
            return null;
        }
        try {
            Path resolved = packRoot.resolve(normalized).normalize();
            if (!resolved.startsWith(packRoot.normalize())
                    || !Files.isDirectory(resolved)) {
                return null;
            }
        } catch (RuntimeException e) {
            return null;
        }
        return normalized;
    }

    private static Path resolveContentRoot(Path packRoot, String contentRoot) {
        if (contentRoot == null || contentRoot.isBlank()) {
            return packRoot;
        }
        try {
            Path resolved = ImportPaths.safeResolve(packRoot, contentRoot);
            if (Files.isDirectory(resolved)) {
                return resolved;
            }
        } catch (IOException ignored) {
            // fall back to pack root
        }
        return null;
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

    private static void setMc(Acc acc, String mc, String source) {
        if (mc == null || mc.isBlank()) {
            return;
        }
        String value = mc.trim();
        if (acc.mc.isBlank()) {
            acc.mc = value;
        } else if (!acc.mc.equalsIgnoreCase(value)) {
            addWarningOnce(acc, LangHelper.tr("import.warn.mc_conflict",
                    acc.mc, value, source));
        }
    }

    private static void setLoader(Acc acc, ModLoaderType type, String versionRaw,
                                  String source) {
        if (type == null) {
            acc.loaderUnknownExplicit = true;
            return;
        }
        if (type == ModLoaderType.VANILLA) {
            if (acc.loaderType == null) {
                acc.loaderType = ModLoaderType.VANILLA;
                acc.loaderVersion = "";
            } else if (acc.loaderType != ModLoaderType.VANILLA) {
                addWarningOnce(acc, LangHelper.tr("import.warn.loader_conflict",
                        acc.loaderType.displayName() + " " + acc.loaderVersion,
                        "Vanilla (" + source + ")"));
            }
            return;
        }
        String normalized = LoaderResolver.normalizeLoaderVersion(type, versionRaw, acc.mc);
        if (acc.loaderType == null) {
            acc.loaderType = type;
            acc.loaderVersion = normalized;
            acc.loaderUnknownExplicit = false;
        } else if (acc.loaderType != type) {
            addWarningOnce(acc, LangHelper.tr("import.warn.loader_conflict",
                    acc.loaderType.displayName() + " " + acc.loaderVersion,
                    type.displayName() + " " + normalized + " (" + source + ")"));
        } else if (acc.loaderVersion.isBlank() && !normalized.isBlank()) {
            acc.loaderVersion = normalized;
        } else if (!acc.loaderVersion.isBlank() && !normalized.isBlank()
                && !acc.loaderVersion.equalsIgnoreCase(normalized)) {
            addWarningOnce(acc, LangHelper.tr("import.warn.loader_version_conflict",
                    acc.loaderType.displayName(), acc.loaderVersion, normalized));
        }
    }

    private static void addWarningOnce(Acc acc, String message) {
        if (message != null && !acc.warnings.contains(message)) {
            acc.warnings.add(message);
        }
    }

    private static JsonObject readObject(Path file, Acc acc, String warningKey) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
            JsonElement root = JsonParser.parseString(text);
            if (!root.isJsonObject()) {
                if (warningKey != null) {
                    addWarningOnce(acc, LangHelper.tr(warningKey,
                            "root is not an object"));
                }
                return null;
            }
            return root.getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            if (warningKey != null) {
                addWarningOnce(acc, LangHelper.tr(warningKey,
                        e.getMessage() == null ? e.getClass().getSimpleName()
                                : e.getMessage()));
            }
            return null;
        }
    }

    private static JsonObject readJsonSilent(Path file) {
        try {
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

    private static String str(JsonObject obj, String key, String fallback) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return fallback;
        }
        try {
            return obj.get(key).getAsString();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static String valueToString(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return "";
        }
        if (el.isJsonPrimitive()) {
            try {
                return el.getAsString();
            } catch (RuntimeException e) {
                return "";
            }
        }
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            return firstNonBlank(
                    str(obj, "id", ""),
                    str(obj, "version", ""),
                    str(obj, "loader_version", ""),
                    str(obj, "loaderVersion", ""),
                    str(obj, "value", ""));
        }
        return "";
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
