package org.example.launcher.infrastructure.os;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import com.sun.jna.Callback;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;

/**
 * Принудительно включает тёмную системную рамку (заголовок) окон
 * Windows, независимо от того, светлая или тёмная тема выбрана в
 * системе.
 * <p>
 * Для лаунчера используется собственное окно JavaFX, для игры —
 * окна запущенного процесса Minecraft. На других ОС и на старых
 * сборках Windows вызовы безопасно игнорируются.
 */
public final class WindowsWindowTheme {

    /** DWMWA_USE_IMMERSIVE_DARK_MODE (Windows 10 2004+). */
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
    /** То же свойство до Windows 10 2004. */
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE_OLD = 19;

    /** Сколько ждать появления окна игры после старта процесса. */
    private static final long GAME_WINDOW_WATCH_MILLIS =
            TimeUnit.MINUTES.toMillis(5);

    private static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase().contains("win");

    private static volatile DwmApi dwmApi;
    private static volatile User32 user32;
    private static volatile boolean initialized;

    private WindowsWindowTheme() {
    }

    /** Тёмная рамка для окна лаунчера по его заголовку. */
    public static void applyDarkToLauncher(String title) {
        if (!initialize()) return;
        long handle = findWindowByTitle(title);
        if (handle != 0) {
            setDark(handle);
        }
    }

    /**
     * Следит за процессом игры и включает тёмную рамку всем его
     * видимым окнам верхнего уровня, как только они появляются.
     */
    public static void applyDarkToProcessWindows(long pid) {
        if (!WINDOWS) return;
        Thread watcher = new Thread(() -> watch(pid),
                "dark-titlebar-" + pid);
        watcher.setDaemon(true);
        watcher.start();
    }

    private static void watch(long pid) {
        if (!initialize()) return;
        long deadline = System.currentTimeMillis() + GAME_WINDOW_WATCH_MILLIS;
        Set<Long> applied = new HashSet<>();
        while (System.currentTimeMillis() < deadline) {
            if (!isProcessAlive(pid)) return;
            for (long handle : processWindows(pid)) {
                if (applied.add(handle)) {
                    setDark(handle);
                }
            }
            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static boolean isProcessAlive(long pid) {
        try {
            return ProcessHandle.of(pid)
                    .map(ProcessHandle::isAlive)
                    .orElse(false);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Видимые окна верхнего уровня, принадлежащие процессу. */
    private static List<Long> processWindows(long pid) {
        List<Long> handles = new ArrayList<>();
        if (user32 == null) return handles;
        EnumWindowsProc callback = (hwnd, data) -> {
            try {
                IntByReference owner = new IntByReference();
                user32.GetWindowThreadProcessId(hwnd, owner);
                if (owner.getValue() == (int) pid
                        && user32.IsWindowVisible(hwnd) != 0) {
                    long handle = Pointer.nativeValue(hwnd);
                    if (handle != 0) handles.add(handle);
                }
            } catch (RuntimeException ignored) {
                // одно окно не должно ломать обход остальных
            }
            return 1;
        };
        try {
            user32.EnumWindows(callback, Pointer.NULL);
        } catch (RuntimeException ignored) {
            // нет доступа к user32 — просто не трогаем окна
        }
        return handles;
    }

    /** Ищет HWND по заголовку: сначала окна JavaFX, затем FindWindow. */
    private static long findWindowByTitle(String title) {
        long handle = findJavaFxWindow(title);
        if (handle != 0) return handle;
        if (user32 == null) return 0;
        try {
            Pointer found = user32.FindWindowA(null, title);
            return Pointer.nativeValue(found);
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /**
     * Берёт нативное окно напрямую из JavaFX (Glass), чтобы не
     * зависеть от заголовка и не поймать чужое окно с тем же именем.
     */
    private static long findJavaFxWindow(String title) {
        try {
            Class<?> glassWindow = Class.forName("com.sun.glass.ui.Window");
            Method getWindows = glassWindow.getMethod("getWindows");
            Method isVisible = glassWindow.getMethod("isVisible");
            Method getTitle = glassWindow.getMethod("getTitle");
            Method getNativeWindow = glassWindow.getMethod("getNativeWindow");
            Object windows = getWindows.invoke(null);
            if (!(windows instanceof List<?> list)) return 0;
            for (Object window : list) {
                if (window == null) continue;
                boolean visible = Boolean.TRUE.equals(
                        isVisible.invoke(window));
                if (!visible || !title.equals(getTitle.invoke(window))) {
                    continue;
                }
                Object nativeWindow = getNativeWindow.invoke(window);
                if (nativeWindow instanceof Number number
                        && number.longValue() != 0) {
                    return number.longValue();
                }
            }
        } catch (Throwable ignored) {
            // внутренний API JavaFX недоступен — используем FindWindow
        }
        return 0;
    }

    private static void setDark(long handle) {
        if (handle == 0 || dwmApi == null) return;
        try {
            Pointer hwnd = new Pointer(handle);
            IntByReference enabled = new IntByReference(1);
            int result = dwmApi.DwmSetWindowAttribute(hwnd,
                    DWMWA_USE_IMMERSIVE_DARK_MODE, enabled, 4);
            if (result != 0) {
                dwmApi.DwmSetWindowAttribute(hwnd,
                        DWMWA_USE_IMMERSIVE_DARK_MODE_OLD, enabled, 4);
            }
        } catch (RuntimeException | UnsatisfiedLinkError ignored) {
            // старые версии Windows просто не поддерживают атрибут
        }
    }

    private static synchronized boolean initialize() {
        if (initialized) {
            return dwmApi != null;
        }
        initialized = true;
        if (!WINDOWS) return false;
        try {
            dwmApi = Native.load("dwmapi", DwmApi.class);
            user32 = Native.load("user32", User32.class);
        } catch (Throwable ignored) {
            dwmApi = null;
            user32 = null;
        }
        return dwmApi != null;
    }

    /** Минимальный набор функций dwmapi. */
    public interface DwmApi extends StdCallLibrary {
        int DwmSetWindowAttribute(Pointer hwnd, int attribute,
                IntByReference value, int size);
    }

    /** Минимальный набор функций user32 для обхода окон процесса. */
    public interface User32 extends StdCallLibrary {
        int EnumWindows(EnumWindowsProc callback, Pointer lParam);

        int GetWindowThreadProcessId(Pointer hwnd, IntByReference pid);

        int IsWindowVisible(Pointer hwnd);

        Pointer FindWindowA(String className, String windowName);
    }

    /** Колбэк EnumWindows: 1 — продолжать обход. */
    public interface EnumWindowsProc extends Callback {
        int invoke(Pointer hwnd, Pointer lParam);
    }
}
