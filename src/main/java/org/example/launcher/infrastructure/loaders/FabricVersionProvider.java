package org.example.launcher.infrastructure.loaders;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import org.example.launcher.domain.model.ModLoaderVersion;
import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.infrastructure.common.JsonStrings;
import org.example.launcher.infrastructure.http.ResilientHttp;

/**
 * Поставщик {@link ModLoaderVersionProvider} для Fabric Loader на официальном
 * Fabric meta API ({@code https://meta.fabricmc.net}).
 * <p>
 * {@code GET /v2/versions/loader/{game_version}} возвращает по одной записи на
 * совместимую версию загрузчика, каждая с версией загрузчика, сборкой и
 * флагом стабильности плюс целевые intermediary-мэппинги.
 */
public class FabricVersionProvider implements ModLoaderVersionProvider {

    public static final String DEFAULT_META_URL =
            "https://meta.fabricmc.net/v2/versions/loader/";

    /** Перечисляет версии игры, поддерживаемые Fabric (релизы + снапшоты). */
    public static final String DEFAULT_GAME_VERSIONS_URL =
            "https://meta.fabricmc.net/v2/versions/game";

    private final String metaUrl;
    private final String gameVersionsUrl;

    public FabricVersionProvider() {
        this(DEFAULT_META_URL);
    }

    public FabricVersionProvider(String metaUrl) {
        this(metaUrl, DEFAULT_GAME_VERSIONS_URL);
    }

    public FabricVersionProvider(String metaUrl, String gameVersionsUrl) {
        this(metaUrl, gameVersionsUrl, null);
    }

    public FabricVersionProvider(String metaUrl, String gameVersionsUrl,
                                 HttpClient ignored) {
        this.metaUrl = metaUrl.endsWith("/") ? metaUrl : metaUrl + "/";
        this.gameVersionsUrl = gameVersionsUrl;
    }

    @Override
    public List<ModLoaderVersion> fetchVersions(String minecraftVersion) throws IOException {
        URI uri = URI.create(metaUrl + minecraftVersion);
        String body = sendWithRetry(uri,
                "Fabric versions for MC " + minecraftVersion);
        List<ModLoaderVersion> versions = parseVersions(body, minecraftVersion);
        if (versions.isEmpty()) {
            throw new IOException("No Fabric Loader versions found for MC "
                    + minecraftVersion + " - the version may be unsupported");
        }
        return versions;
    }

    @Override
    public java.util.Set<String> fetchSupportedMinecraftVersions() throws IOException {
        String body = sendWithRetry(URI.create(gameVersionsUrl),
                "Fabric game version list");
        return parseGameVersions(body);
    }

    /**
     * Отправляет запрос с одной повторной попыткой при transient-сбоях
     * сети (таймаут, обрыв соединения): Fabric meta иногда отвечает
     * дольше обычного — без ретрая импорт падал целиком.
     */
    private String sendWithRetry(URI uri, String action)
            throws IOException {
        IOException last = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            if (attempt > 1) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException(
                            "Interrupted while fetching " + action, e);
                }
            }
            try {
                return ResilientHttp.getString(uri, Duration.ofSeconds(30));
            } catch (IOException e) {
                last = e;
            }
        }
        throw new IOException("Failed to fetch " + action, last);
    }

    /**
     * Разбирает JSON списка игровых версий Fabric meta. Выставлен для юнит-
     * тестирования.
     * <p>
     * Форма ответа: {@code [{"version":"1.21.4","stable":true},
     * …]} — каждая версия, на которую ставится Fabric.
     */
    public java.util.Set<String> parseGameVersions(String json) throws IOException {
        java.util.Set<String> result = new java.util.HashSet<>();
        JsonElement rootElem;
        try {
            rootElem = JsonParser.parseString(json);
        } catch (JsonSyntaxException e) {
            throw new IOException("Failed to parse Fabric game version JSON", e);
        }
        if (!rootElem.isJsonArray()) {
            throw new IOException("Fabric game version JSON is not an array");
        }
        for (JsonElement elem : rootElem.getAsJsonArray()) {
            if (!elem.isJsonObject()) continue;
            String version = getStr(elem.getAsJsonObject(), "version");
            if (version != null && !version.isBlank()) {
                result.add(version);
            }
        }
        return result;
    }

    /**
     * Разбирает JSON списка загрузчиков Fabric meta. Выставлен для юнит-тестирования.
     * <p>
     * Форма ответа: {@code [{"loader": {"version": "0.16.9",
     * "stable": true, "build": 10}, "intermediary": {...}}, …]}
     */
    public List<ModLoaderVersion> parseVersions(String json, String minecraftVersion)
            throws IOException {
        List<ModLoaderVersion> result = new ArrayList<>();
        JsonElement rootElem;
        try {
            rootElem = JsonParser.parseString(json);
        } catch (JsonSyntaxException e) {
            throw new IOException("Failed to parse Fabric meta JSON", e);
        }
        if (!rootElem.isJsonArray()) {
            throw new IOException("Fabric meta JSON is not an array");
        }

        for (JsonElement elem : rootElem.getAsJsonArray()) {
            if (!elem.isJsonObject()) continue;
            JsonObject entry = elem.getAsJsonObject();
            if (!entry.has("loader") || !entry.get("loader").isJsonObject()) continue;

            JsonObject loader = entry.getAsJsonObject("loader");
            String version = getStr(loader, "version");
            if (version == null || version.isBlank()) continue;
            boolean stable = loader.has("stable") && loader.get("stable").getAsBoolean();

            result.add(new ModLoaderVersion(
                    ModLoaderType.FABRIC, version, minecraftVersion, stable, null));
        }
        return result;
    }

    private static String getStr(JsonObject obj, String key) {
        return JsonStrings.getStringOrNull(obj, key);
    }
}
