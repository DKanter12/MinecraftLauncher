package org.example.launcher.infrastructure.loaders;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.example.launcher.domain.model.ModLoaderType;
import org.example.launcher.domain.model.ModLoaderVersion;

/**
 * Провайдер версий Modrinth: загружает список версий мод-загрузчика
 * по запросу игры.
 * <p>
 * Использует публичный API Modrinth (https://api.modrinth.com).
 * Возвращает версии, совместимые с запрошенной версией Minecraft.
 */
public class ModrinthVersionProvider implements ModLoaderVersionProvider {

    private static final String MODRINTH_API_BASE = "https://api.modrinth.com/v2";

    /** Последоследовательный HttpClient для запросов к Modrinth. */
    private final java.net.http.HttpClient httpClient;

    public ModrinthVersionProvider() {
        this.httpClient = java.net.http.HttpClient.newBuilder()
                .version(java.net.http.HttpClient.Version.HTTP_1_1)
                .build();
    }

    @Override
    public List<ModLoaderVersion> fetchVersions(String minecraftVersion) throws IOException {
        List<ModLoaderVersion> versions = new ArrayList<>();
        try {
            // Ищем моды, совместимые с указанной версией Minecraft
            String searchUrl = MODRINTH_API_BASE + "/search?query=&facet[]=game_versions&facet[]=version_type";
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(searchUrl))
                    .header("User-Agent", "MinecraftLauncher/1.2")
                    .GET()
                    .build();
            java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newBuilder()
                    .version(java.net.http.HttpClient.Version.HTTP_1_1)
                    .build().send(request, java.net.http.HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                return versions;
            }
            String body = response.body();
            // Простой парсинг: ищем игры версии в объектах
            Pattern pattern = Pattern.compile("\"game_versions\":\\s*\\[(.*?)\\]");
            Matcher matcher = pattern.matcher(body);
            if (matcher.find()) {
                String gamesStr = matcher.group(1);
                // Извлекаем отдельные версии игры
                Pattern gamePattern = Pattern.compile("\"(\\d+\\.\\d+([.\\d]+)?)\"");
                Matcher gameMatcher = gamePattern.matcher(gamesStr);
                while (gameMatcher.find()) {
                    String gameVersion = gameMatcher.group(1);
                    if (isCompatible(gameVersion, minecraftVersion)) {
                        // Создаем ModLoaderVersion для совпадающей версии
                        versions.add(new ModLoaderVersion(ModLoaderType.MODRINTH, gameVersion, gameVersion, false, null));
                    }
                }
            }
        } catch (Exception e) {
            // При сетевых ошибках возвращаем пустой список, а не падаем
        }
        return versions;
    }

    /** Проверяет, совпадает ли версия игры с запрашиваемой. */
    private boolean isCompatible(String modVersion, String mcVersion) {
        // Простая сравнительная логика: версии должны начинаться с одинаковых частей
        String[] mcParts = mcVersion.split("\\.");
        String[] modParts = modVersion.split("\\.");
        int compareLen = Math.min(mcParts.length, modParts.length);
        for (int i = 0; i < compareLen; i++) {
            try {
                int mc = Integer.parseInt(mcParts[i]);
                int mod = Integer.parseInt(modParts[i]);
                if (mc != mod) return false;
            } catch (NumberFormatException e) {
                if (!mcParts[i].equals(modParts[i])) return false;
            }
        }
        return true;
    }
}