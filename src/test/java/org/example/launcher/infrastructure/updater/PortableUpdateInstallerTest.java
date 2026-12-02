package org.example.launcher.infrastructure.updater;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PortableUpdateInstallerTest {

    private static final String PROPERTY = "mdd.portableHome";

    @TempDir
    Path tempDir;

    private Path home;

    @BeforeEach
    void setUp() {
        home = tempDir.resolve("MDDLauncher");
        System.setProperty(PROPERTY, home.toString());
    }

    @AfterEach
    void tearDown() {
        System.clearProperty(PROPERTY);
    }

    @Test
    void installedVersionRequiresCompleteLayout() throws IOException {
        assertTrue(PortableUpdateInstaller.installedVersion().isEmpty());

        Path app = Files.createDirectories(home.resolve("app"));
        Files.writeString(app.resolve("launcher.jar"), "jar");
        assertTrue(PortableUpdateInstaller.installedVersion().isEmpty(),
                "version.txt is missing");

        Files.writeString(home.resolve("version.txt"), "1.4\n");
        assertEquals("1.4", PortableUpdateInstaller
                .installedVersion().orElseThrow());
    }

    @Test
    void installCopiesPackageAndKeepsLauncherScript() throws IOException {
        Path stage = Files.createDirectories(tempDir.resolve("stage"));
        Path stageApp = Files.createDirectories(stage.resolve("app"));
        Files.writeString(stageApp.resolve("launcher.jar"), "new");
        Files.writeString(stageApp.resolve("javafx.jar"), "fx");
        Files.writeString(stage.resolve("version.txt"), "1.4");

        // Старая портативная копия со скриптом запуска.
        Path oldApp = Files.createDirectories(home.resolve("app"));
        Files.writeString(oldApp.resolve("launcher.jar"), "old");
        Files.writeString(home.resolve("version.txt"), "1.3");
        Files.createDirectories(home.resolve("bin"));
        Files.writeString(home.resolve("bin").resolve("keep.txt"), "keep");

        Path installed = PortableUpdateInstaller.install(stage, "1.4");

        assertEquals(home, installed);
        assertEquals("new", Files.readString(
                home.resolve("app").resolve("launcher.jar")));
        assertEquals("fx", Files.readString(
                home.resolve("app").resolve("javafx.jar")));
        assertEquals("1.4", Files.readString(
                home.resolve("version.txt")).trim());
        assertTrue(Files.isRegularFile(
                home.resolve("bin").resolve("keep.txt")),
                "unrelated files survive an update");
        assertTrue(Files.isRegularFile(PortableUpdateInstaller
                .launcherScript(home)));
    }

    @Test
    void launcherScriptStartsDesktopLauncherFromClasspath()
            throws IOException {
        PortableUpdateInstaller.writeLauncherScript(home);

        String script = Files.readString(
                PortableUpdateInstaller.launcherScript(home));

        assertTrue(script.contains("start"));
        assertTrue(script.contains("-cp"));
        assertTrue(script.contains(home.resolve("app") + "\\*"));
        assertTrue(script.contains(
                "org.example.launcher.app.DesktopLauncher"));
    }

    @Test
    void installableOnlyWithJars() throws IOException {
        Path stage = tempDir.resolve("stage");
        assertFalse(PortableUpdateInstaller.isInstallable(stage));

        Path app = Files.createDirectories(stage.resolve("app"));
        Files.writeString(app.resolve("readme.txt"), "no jar");
        assertFalse(PortableUpdateInstaller.isInstallable(stage));

        Files.writeString(app.resolve("launcher.jar"), "jar");
        assertTrue(PortableUpdateInstaller.isInstallable(stage));
    }

    @Test
    void restartCommandRunsPortableCopy() throws IOException {
        Path app = Files.createDirectories(home.resolve("app"));
        Files.writeString(app.resolve("launcher.jar"), "jar");
        Files.writeString(home.resolve("version.txt"), "1.4");

        List<String> command = UpdateApplier.restartCommand(home)
                .orElseThrow();

        assertTrue(command.contains("-cp"));
        assertTrue(command.contains(home.resolve("app").toString()
                + java.io.File.separator + "*"));
        assertEquals("org.example.launcher.app.DesktopLauncher",
                command.get(command.size() - 1));
    }

    @Test
    void currentVersionUsesPortableCopyForDevRuns() throws IOException {
        Path app = Files.createDirectories(home.resolve("app"));
        Files.writeString(app.resolve("launcher.jar"), "jar");
        Files.writeString(home.resolve("version.txt"), "1.4");

        assertEquals("1.4", AppVersion.current());
    }
}
