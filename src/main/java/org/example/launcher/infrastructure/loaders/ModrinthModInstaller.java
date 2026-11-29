package org.example.launcher.infrastructure.loaders;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.example.launcher.infrastructure.download.InstallationProgress;
import org.example.launcher.infrastructure.download.InstallationResult;
import org.example.launcher.infrastructure.download.InstallationService;
import org.example.launcher.infrastructure.filesystem.GameDirectory;
import org.example.launcher.domain.model.ModLoaderVersion;
import org.example.launcher.domain.model.VersionMetadata;

import static java.net.http.HttpClient.Version.HTTP_1_1;

/**
 * Установщик модов с Modrinth: скачивает один мод-файл по указанной версии.
 * <p>
 * В отличие от полноценных загрузчиков (Fabric/Forge), установщик Modrinth
 * предназначен для скачивания готовых мод-артефактов и установки их в
 * каталог модов инстанса. Использует публичный API Modrinth.
 */
public class ModrinthModInstaller implements ModLoaderInstaller {

    private static final String MODRINTH_API_BASE = "https://api.modrinth.com/v2";
    private final HttpClient httpClient;

    public ModrinthModInstaller() {
        this.httpClient = java.net.http.HttpClient.newBuilder()
                .version(HTTP_1_1)
                .build();
    }

    @Override
    public ModLoaderInstallResult install(VersionMetadata vanillaMetadata,
                                          ModLoaderVersion loader,
                                          GameDirectory gameDir,
                                          InstallationProgress progress) throws IOException {
        // Modrinth ID моды должен быть передан через специальный параметр
        // или извлечен из версии. Для простота показываем инструкцию.
        String modId = loader.loaderVersion(); // reuse loaderVersion field for mod ID
        if (modId == null || modId.isBlank()) {
            InstallationResult failResult = new InstallationResult(
                    1, 0, 0, 1, 0, List.of());
            return new ModLoaderInstallResult("modrinth", failResult);
        }

        // Attempt to download the mod file from Modrinth
        Path modsDir = gameDir.moddedProfileDir(modId);
        Path targetFile = modsDir.resolve(modId + ".jar");

        try {
            // Поиск файла моды на Modrinth
            String searchUrl = MODRINTH_API_BASE + "/search?query=" + modId + "& facets[]=project_type:mod";
            HttpRequest searchRequest = HttpRequest.newBuilder()
                    .uri(URI.create(searchUrl))
                    .header("User-Agent", "MinecraftLauncher/1.2")
                    .GET()
                    .build();

            HttpResponse<String> searchResponse = httpClient.send(searchRequest,
                    java.net.http.HttpResponse.BodyHandlers.ofString());

            if (searchResponse.statusCode() != 200) {
                InstallationResult failResult = new InstallationResult(
                        1, 0, 0, 1, 0, List.of());
                return new ModLoaderInstallResult("modrinth", failResult);
            }

            // Парсинг результата поиска и поиск подходящей версии
            JsonObject searchJson = JsonParser.parseString(searchResponse.body()).getAsJsonObject();
            var hits = searchJson.getAsJsonArray("hits");
            if (hits == null || hits.size() == 0) {
                InstallationResult failResult = new InstallationResult(
                        1, 0, 0, 1, 0, List.of());
                return new ModLoaderInstallResult("modrinth", failResult);
            }

            // Берем первый результат
            var firstHit = hits.get(0).getAsJsonObject();
            var files = firstHit.getAsJsonArray("files");
            if (files == null || files.size() == 0) {
                InstallationResult failResult = new InstallationResult(
                        1, 0, 0, 1, 0, List.of());
                return new ModLoaderInstallResult("modrinth", failResult);
            }

            // Находим последний файл (обычно это релиз)
            var lastFile = files.get(files.size() - 1).getAsJsonObject();
            String downloadUrl = lastFile.get("url").getAsString();
            String fileName = lastFile.get("filename").getAsString();
            long fileSize = lastFile.get("size").getAsLong();

            // Скачиваем файл
            HttpRequest downloadRequest = HttpRequest.newBuilder()
                    .uri(URI.create(downloadUrl))
                    .header("User-Agent", "MinecraftLauncher/1.2")
                    .timeout(java.time.Duration.ofSeconds(120))
                    .GET()
                    .build();

            HttpResponse<byte[]> downloadResponse = httpClient.send(downloadRequest,
                    java.net.http.HttpResponse.BodyHandlers.ofByteArray());

            if (downloadResponse.statusCode() != 200) {
                InstallationResult failResult = new InstallationResult(
                        1, 0, 0, 1, 0, List.of());
                return new ModLoaderInstallResult("modrinth", failResult);
            }

            // Создаем каталог модов, если его нет
            Files.createDirectories(modsDir);

            // Сохраняем файл
            Path tempFile = targetFile.resolveSibling(targetFile.getFileName() + ".tmp");
            Files.write(tempFile, downloadResponse.body());
            Files.move(tempFile, targetFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);

            // Возвращаем успешный результат
            long downloadedBytes = downloadResponse.body().length;
            InstallationResult successResult = new InstallationResult(
                    1, 1, 0, 0, downloadedBytes, List.of());
            return new ModLoaderInstallResult(modId, successResult);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            InstallationResult failResult = new InstallationResult(
                    1, 0, 0, 1, 0, List.of());
            return new ModLoaderInstallResult("modrinth", failResult);
        }
    }
}