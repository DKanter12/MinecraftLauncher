package org.example.launcher.application.importer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import org.example.launcher.domain.model.ModLoaderType;

/**
 * Parsed {@code modrinth.index.json} of an .mrpack archive.
 * Only required client files are exposed for download; optional/unsupported
 * client entries are counted and skipped. Unsafe paths are rejected with
 * {@link ImportException} so a malicious archive cannot escape the target.
 */
public record MrpackManifest(
        String name,
        String versionId,
        String summary,
        String game,
        String minecraftVersion,
        ModLoaderType loaderType,
        String loaderVersion,
        List<RemoteFile> requiredFiles,
        int optionalSkipped,
        List<String> warnings,
        List<String> criticalErrors) {

    /** One remote file referenced by the manifest. */
    public record RemoteFile(
            String path,
            String sha1,
            String sha512,
            long fileSize,
            List<String> downloads) {

        public RemoteFile {
            path = path == null ? "" : path;
            sha1 = sha1 == null ? "" : sha1.toLowerCase(Locale.ROOT);
            sha512 = sha512 == null ? "" : sha512.toLowerCase(Locale.ROOT);
            downloads = downloads == null ? List.of() : List.copyOf(downloads);
        }

        public boolean hasChecksum() {
            return !sha1.isBlank() || !sha512.isBlank();
        }
    }

    public MrpackManifest {
        name = name == null ? "" : name;
        versionId = versionId == null ? "" : versionId;
        summary = summary == null ? "" : summary;
        game = game == null ? "" : game;
        minecraftVersion = minecraftVersion == null ? "" : minecraftVersion.trim();
        loaderVersion = loaderVersion == null ? "" : loaderVersion.trim();
        requiredFiles = requiredFiles == null ? List.of() : List.copyOf(requiredFiles);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        criticalErrors = criticalErrors == null ? List.of() : List.copyOf(criticalErrors);
    }

    public static MrpackManifest parse(String json) throws ImportException {
        if (json == null) {
            throw new ImportException("modrinth.index.json is empty");
        }
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (JsonSyntaxException | IllegalStateException e) {
            throw new ImportException("Invalid modrinth.index.json: " + e.getMessage(), e);
        }
        if (root == null || !root.isJsonObject()) {
            throw new ImportException("Invalid modrinth.index.json: root is not an object");
        }
        return parse(root.getAsJsonObject());
    }

    public static MrpackManifest parse(JsonObject root) throws ImportException {
        List<String> warnings = new ArrayList<>();
        List<String> criticalErrors = new ArrayList<>();
        String name = str(root, "name", "");
        String versionId = str(root, "versionId", "");
        String summary = str(root, "summary", "");
        String game = str(root, "game", "");
        if (!game.isBlank() && !"minecraft".equalsIgnoreCase(game.trim())) {
            criticalErrors.add("Unsupported game in modrinth.index.json: " + game);
        }

        String minecraft = "";
        ModLoaderType loaderType = ModLoaderType.VANILLA;
        String loaderVersion = "";
        JsonObject dependencies = root.has("dependencies")
                && root.get("dependencies").isJsonObject()
                ? root.getAsJsonObject("dependencies") : null;
        if (dependencies == null) {
            criticalErrors.add("modrinth.index.json: dependencies section is missing");
        } else {
            minecraft = str(dependencies, "minecraft", "").trim();
            // Known loader keys; unknown non-empty entries mean a loader we do
            // not recognize (manual selection will be required).
            List<String> unknownLoaderKeys = new ArrayList<>();
            boolean foundLoader = false;
            for (String key : dependencies.keySet()) {
                if (key == null || key.equalsIgnoreCase("minecraft")) {
                    continue;
                }
                if (!dependencies.get(key).isJsonPrimitive()) {
                    continue;
                }
                String value = dependencies.get(key).getAsString().trim();
                ModLoaderType type = LoaderResolver.parseLoaderKey(key);
                if (type == null || type == ModLoaderType.VANILLA) {
                    if (!value.isBlank()) {
                        unknownLoaderKeys.add(key + " " + value);
                    }
                    continue;
                }
                if (!foundLoader) {
                    foundLoader = true;
                    loaderType = type;
                    loaderVersion = value;
                } else {
                    warnings.add(LangHelper.tr("import.warn.multiple_loader_deps", key));
                }
            }
            if (!foundLoader && !unknownLoaderKeys.isEmpty()) {
                loaderType = null;
                loaderVersion = "";
                warnings.add(LangHelper.tr("import.warn.unknown_loader_dependency",
                        String.join(", ", unknownLoaderKeys)));
            }
        }

        if (loaderType != null && loaderType != ModLoaderType.VANILLA) {
            loaderVersion = LoaderResolver.normalizeLoaderVersion(
                    loaderType, loaderVersion, minecraft);
        } else {
            loaderVersion = "";
        }

        List<RemoteFile> required = new ArrayList<>();
        int optionalSkipped = 0;
        JsonElement filesElement = root.get("files");
        if (filesElement == null || !filesElement.isJsonArray()) {
            if (filesElement != null) {
                criticalErrors.add("modrinth.index.json: files is not an array");
            } else {
                warnings.add("modrinth.index.json: no files listed");
            }
        } else {
            JsonArray files = filesElement.getAsJsonArray();
            for (JsonElement elem : files) {
                if (!elem.isJsonObject()) {
                    warnings.add("modrinth.index.json: non-object file entry skipped");
                    continue;
                }
                JsonObject file = elem.getAsJsonObject();
                String rawPath = str(file, "path", "");
                if (rawPath.isBlank()) {
                    criticalErrors.add("modrinth.index.json: file entry without path");
                    continue;
                }
                String path = ImportPaths.validateRelative(rawPath);

                String clientEnv = "required";
                if (file.has("env") && file.get("env").isJsonObject()) {
                    clientEnv = str(file.getAsJsonObject("env"), "client", "required")
                            .trim().toLowerCase(Locale.ROOT);
                }
                if (clientEnv.equals("optional") || clientEnv.equals("unsupported")) {
                    optionalSkipped++;
                    continue;
                }
                if (!clientEnv.isBlank() && !clientEnv.equals("required")) {
                    warnings.add("Unknown env.client value for " + path
                            + ": " + clientEnv + " (treated as required)");
                }

                String sha1 = "";
                String sha512 = "";
                if (file.has("hashes") && file.get("hashes").isJsonObject()) {
                    JsonObject hashes = file.getAsJsonObject("hashes");
                    sha1 = str(hashes, "sha1", "").trim();
                    sha512 = str(hashes, "sha512", "").trim();
                }
                if (sha1.isBlank() && sha512.isBlank()) {
                    criticalErrors.add("Missing checksum for required file: " + path);
                }

                List<String> urls = new ArrayList<>();
                if (file.has("downloads") && file.get("downloads").isJsonArray()) {
                    for (JsonElement urlElem : file.getAsJsonArray("downloads")) {
                        if (urlElem.isJsonPrimitive()) {
                            String url = urlElem.getAsString().trim();
                            if (ImportPaths.isHttpUrl(url)) {
                                urls.add(url);
                            } else if (!url.isBlank()) {
                                warnings.add("Unsupported download URL for " + path + ": " + url);
                            }
                        }
                    }
                }
                if (urls.isEmpty()) {
                    criticalErrors.add("No download URL for required file: " + path);
                }

                long size = 0;
                if (file.has("fileSize") && file.get("fileSize").isJsonPrimitive()) {
                    try {
                        size = Math.max(0, file.get("fileSize").getAsLong());
                    } catch (NumberFormatException ignored) {
                        size = 0;
                    }
                }

                if (!sha1.isBlank() || !sha512.isBlank() || !urls.isEmpty()) {
                    if (sha1.isBlank() && sha512.isBlank()) {
                        continue;
                    }
                    if (urls.isEmpty()) {
                        continue;
                    }
                    required.add(new RemoteFile(path, sha1, sha512, size, urls));
                }
            }
        }

        return new MrpackManifest(name, versionId, summary, game, minecraft,
                loaderType, loaderVersion, required, optionalSkipped,
                warnings, criticalErrors);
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
}
