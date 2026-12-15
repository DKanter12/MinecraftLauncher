package org.example.launcher.infrastructure.os;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import com.sun.jna.Callback;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.win32.StdCallLibrary;

/**
 * Принудительно включает тёмную системную рамку (заголовок) окон
 * Windows, независимо от того, светлая или тёмная тема выбрана в
 * системе.
 * <p>
 * Особенность Windows 10: атрибут DWM {@code USE_IMMERSIVE_DARK_MODE}
 * читается при создании системной рамки. Если окно уже показано,
 * одного {@code DwmSetWindowAttribute} недостаточно — нужно ещё
 * пересоздать рамку (кратковременно снять и вернуть стиль заголовка
 * с {@code SWP_FRAMECHANGED}). Для уже видимого окна игры это
 * делается один раз при его появлении.
 */
public final class WindowsWindowTheme {

    /** DWMWA_USE_IMMERSIVE_DARK_MODE (Windows 10 2004+). */
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE = 20;
    /** То же свойство до Windows 10 2004. */
    private static final int DWMWA_USE_IMMERSIVE_DARK_MODE_OLD = 19;

    private static final int GWL_STYLE = -16;
    private static final long WS_CAPTION = 0x00C00000L;
    private static final int SWP_NOSIZE = 0x0001;
    private static final int SWP_NOMOVE = 0x0002;
    private static final int SWP_NOZORDER = 0x0004;
    private static final int SWP_NOACTIVATE = 0x0010;
    private static final int SWP_FRAMECHANGED = 0x0020;

    /** Сколько ждать появления окна игры после старта процесса. */
    private static final long GAME_WINDOW_WATCH_MILLIS =
            TimeUnit.MINUTES.toMillis(5);

    private static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase().contains("win");

    private static final Logger LOG =
            Logger.getLogger(WindowsWindowTheme.class.getName());

    private static volatile DwmApi dwmApi;
    private static volatile User32 user32;
    private static volatile boolean initialized;

    private WindowsWindowTheme() {
    }

    /** Тёмная рамка для окна лаунчера по его заголовку. */
    public static void applyDarkToLauncher(String title) {
        if (!initialize()) return;
        long handle = findWindowByTitle(title);
        if (handle == 0) return;
        boolean changed = ensureDark(handle);
        if (changed) {
            refreshFrame(handle);
            LOG.info("Dark frame applied to launcher window: hwnd=0x"
                    + Long.toHexString(handle));
        }
    }

    /**
     * Следит за процессом игры и включает тёмную рамку всем его
     * окнам верхнего уровня, как только они появляются.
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
        Map<Long, Boolean> frameRefreshed = new HashMap<>();
        while (System.currentTimeMillis() < deadline) {
            if (!isProcessAlive(pid)) return;
            for (long handle : processWindows(pid)) {
                boolean visible = isVisible(handle);
                boolean changed = ensureDark(handle);
                boolean firstSighting = frameRefreshed.putIfAbsent(handle, true) == null;
                // Атрибут мог быть выставлен и до показа окна (тогда рамка
                // уже тёмная), но если окно впервые видно именно сейчас —
                // пересоздаём рамку, чтобы Windows точно перечитала его.
                if (visible && (changed || firstSighting)) {
                    refreshFrame(handle);
                    LOG.info("Dark frame applied to game window: pid=" + pid
                            + " hwnd=0x" + Long.toHexString(handle)
                            + " class=" + className(handle));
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

    /** Все окна верхнего уровня, принадлежащие процессу (и видимые, и скрытые). */
    private static List<Long> processWindows(long pid) {
        List<Long> handles = new ArrayList<>();
        if (user32 == null) return handles;
        EnumWindowsProc callback = (hwnd, data) -> {
            try {
                IntByReference owner = new IntByReference();
                user32.GetWindowThreadProcessId(hwnd, owner);
                if (owner.getValue() == (int) pid) {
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

    private static boolean isVisible(long handle) {
        if (user32 == null) return false;
        try {
            return user32.IsWindowVisible(new Pointer(handle)) != 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static String className(long handle) {
        if (user32 == null) return "";
        try {
            char[] buffer = new char[256];
            int length = user32.GetClassNameW(new Pointer(handle), buffer, buffer.length);
            return length > 0 ? new String(buffer, 0, length) : "";
        } catch (RuntimeException e) {
            return "";
        }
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
            Method getTitle = glassWindow.getMethod("getTitle");
            Method getNativeWindow = glassWindow.getMethod("getNativeWindow");
            Object windows = getWindows.invoke(null);
            if (!(windows instanceof List<?> list)) return 0;
            for (Object window : list) {
                if (window == null) continue;
                if (!title.equals(getTitle.invoke(window))) continue;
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

    /**
     * Включает тёмный атрибут, если он ещё не установлен.
     *
     * @return true, если атрибут был изменён на тёмный
     */
    private static boolean ensureDark(long handle) {
        if (handle == 0 || dwmApi == null) return false;
        Pointer hwnd = new Pointer(handle);
        Integer current = readDark(hwnd);
        if (current != null && current == 1) {
            return false;
        }
        try {
            IntByReference enabled = new IntByReference(1);
            int result = dwmApi.DwmSetWindowAttribute(hwnd,
                    DWMWA_USE_IMMERSIVE_DARK_MODE, enabled, 4);
            if (result != 0) {
                result = dwmApi.DwmSetWindowAttribute(hwnd,
                        DWMWA_USE_IMMERSIVE_DARK_MODE_OLD, enabled, 4);
            }
            return result == 0;
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            return false;
        }
    }

    /** Текущее значение атрибута или null, если прочитать не удалось. */
    private static Integer readDark(Pointer hwnd) {
        if (dwmApi == null) return null;
        try {
            IntByReference value = new IntByReference(0);
            int result = dwmApi.DwmGetWindowAttribute(hwnd,
                    DWMWA_USE_IMMERSIVE_DARK_MODE, value, 4);
            if (result != 0) {
                result = dwmApi.DwmGetWindowAttribute(hwnd,
                        DWMWA_USE_IMMERSIVE_DARK_MODE_OLD, value, 4);
            }
            return result == 0 ? value.getValue() : null;
        } catch (RuntimeException | UnsatisfiedLinkError e) {
            return null;
        }
    }

    /**
     * Пересоздаёт системную рамку уже показанного окна, чтобы Windows
     * перечитала атрибут тёмной темы. Внешний размер окна и фокус не
     * меняются.
     */
    private static void refreshFrame(long handle) {
        if (handle == 0 || user32 == null) return;
        if (Platform.is64Bit()) {
            refreshFrame64(handle);
        } else {
            refreshFrame32(handle);
        }
    }

    private static void refreshFrame64(long handle) {
        Pointer hwnd = new Pointer(handle);
        try {
            Pointer style = user32.GetWindowLongPtrW(hwnd, GWL_STYLE);
            long value = Pointer.nativeValue(style);
            if (value == 0) return;
            long withoutCaption = value & ~WS_CAPTION;
            user32.SetWindowLongPtrW(hwnd, GWL_STYLE, new Pointer(withoutCaption));
            user32.SetWindowPos(hwnd, Pointer.NULL, 0, 0, 0, 0,
                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE
                            | SWP_FRAMECHANGED);
            user32.SetWindowLongPtrW(hwnd, GWL_STYLE, new Pointer(value));
            user32.SetWindowPos(hwnd, Pointer.NULL, 0, 0, 0, 0,
                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE
                            | SWP_FRAMECHANGED);
        } catch (RuntimeException | UnsatisfiedLinkError ignored) {
            // не удалось пересоздать рамку — атрибут уже установлен
        }
    }

    private static void refreshFrame32(long handle) {
        Pointer hwnd = new Pointer(handle);
        try {
            int style = user32.GetWindowLongW(hwnd, GWL_STYLE);
            if (style == 0) return;
            int withoutCaption = style & ~(int) WS_CAPTION;
            user32.SetWindowLongW(hwnd, GWL_STYLE, withoutCaption);
            user32.SetWindowPos(hwnd, Pointer.NULL, 0, 0, 0, 0,
                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE
                            | SWP_FRAMECHANGED);
            user32.SetWindowLongW(hwnd, GWL_STYLE, style);
            user32.SetWindowPos(hwnd, Pointer.NULL, 0, 0, 0, 0,
                    SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE
                            | SWP_FRAMECHANGED);
        } catch (RuntimeException | UnsatisfiedLinkError ignored) {
            // не удалось пересоздать рамку — атрибут уже установлен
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
        } catch (Throwable e) {
            dwmApi = null;
            user32 = null;
            LOG.warning("Dark window frame is unavailable: " + e);
        }
        return dwmApi != null;
    }

    /** Минимальный набор функций dwmapi. */
    public interface DwmApi extends StdCallLibrary {
        int DwmSetWindowAttribute(Pointer hwnd, int attribute,
                IntByReference value, int size);

        int DwmGetWindowAttribute(Pointer hwnd, int attribute,
                IntByReference value, int size);
    }

    /** Минимальный набор функций user32 для обхода и правки окон. */
    public interface User32 extends StdCallLibrary {
        int EnumWindows(EnumWindowsProc callback, Pointer lParam);

        int GetWindowThreadProcessId(Pointer hwnd, IntByReference pid);

        int IsWindowVisible(Pointer hwnd);

        Pointer FindWindowA(String className, String windowName);

        int GetClassNameW(Pointer hwnd, char[] buffer, int maxCount);

        int SetWindowPos(Pointer hwnd, Pointer insertAfter, int x, int y,
                int cx, int cy, int flags);
        Pointer GetWindowLongPtrW(Pointer hwnd, int index);

        Pointer SetWindowLongPtrW(Pointer hwnd, int index, Pointer value);

        int GetWindowLongW(Pointer hwnd, int index);

        int SetWindowLongW(Pointer hwnd, int index, int value);
    }

    /** Колбэк EnumWindows: 1 — продолжать обход. */
    public interface EnumWindowsProc extends Callback {
        int invoke(Pointer hwnd, Pointer lParam);
    }
}
