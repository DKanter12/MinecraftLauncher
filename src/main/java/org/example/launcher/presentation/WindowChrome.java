package org.example.launcher.presentation;

import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

/**
 * Кастомная рамка окна: перетаскивание за шапку, изменение размера
 * за края и двойной клик по шапке для разворачивания.
 * <p>
 * Работает только для окон без системной рамки
 * ({@code StageStyle.UNDECORATED}); кнопки свернуть/развернуть/закрыть
 * находятся в верхней панели {@link MainView}.
 */
public final class WindowChrome {

    private static final double EDGE = 6;

    private WindowChrome() {
    }

    /** Включает перетаскивание и изменение размера для окна. */
    public static void install(Stage stage, Scene scene) {
        double[] drag = new double[2];

        scene.addEventFilter(MouseEvent.MOUSE_MOVED, e -> {
            if (stage.isMaximized()) {
                scene.setCursor(Cursor.DEFAULT);
                return;
            }
            scene.setCursor(cursorFor(e.getSceneX(), e.getSceneY(),
                    scene.getWidth(), scene.getHeight()));
        });

        final double[][] resizeState = new double[1][];
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (stage.isMaximized()) return;
            String mode = edgeMode(e.getSceneX(), e.getSceneY(),
                    scene.getWidth(), scene.getHeight());
            if (mode != null) {
                resizeState[0] = new double[]{e.getScreenX(), e.getScreenY(),
                        stage.getX(), stage.getY(),
                        stage.getWidth(), stage.getHeight()};
                scene.setUserData(mode);
                e.consume();
                return;
            }
            if (isDragRegion(e.getTarget())) {
                if (e.getClickCount() == 2) {
                    stage.setMaximized(!stage.isMaximized());
                    e.consume();
                    return;
                }
                drag[0] = e.getScreenX() - stage.getX();
                drag[1] = e.getScreenY() - stage.getY();
                scene.setUserData("drag");
            }
        });

        scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            Object mode = scene.getUserData();
            if (mode == null) return;
            if ("drag".equals(mode)) {
                if (!stage.isMaximized()) {
                    stage.setX(e.getScreenX() - drag[0]);
                    stage.setY(e.getScreenY() - drag[1]);
                }
                e.consume();
                return;
            }
            double[] start = resizeState[0];
            if (start == null) return;
            double dx = e.getScreenX() - start[0];
            double dy = e.getScreenY() - start[1];
            double x = start[2];
            double y = start[3];
            double w = start[4];
            double h = start[5];
            String m = (String) mode;
            if (m.contains("w")) {
                x += dx;
                w -= dx;
            }
            if (m.contains("e")) {
                w += dx;
            }
            if (m.contains("n")) {
                y += dy;
                h -= dy;
            }
            if (m.contains("s")) {
                h += dy;
            }
            if (w >= stage.getMinWidth() && h >= stage.getMinHeight()) {
                stage.setX(x);
                stage.setY(y);
                stage.setWidth(w);
                stage.setHeight(h);
            }
            e.consume();
        });

        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            scene.setUserData(null);
            resizeState[0] = null;
        });
    }

    private static boolean isDragRegion(Object target) {
        Node node = target instanceof Node n ? n : null;
        while (node != null) {
            if (node instanceof javafx.scene.control.Control) {
                return false;
            }
            if (node.getStyleClass().contains("window-drag")) {
                return true;
            }
            node = node.getParent();
        }
        return false;
    }

    private static Cursor cursorFor(double x, double y, double w, double h) {
        boolean left = x < EDGE;
        boolean right = x > w - EDGE;
        boolean top = y < EDGE;
        boolean bottom = y > h - EDGE;
        if ((left && top) || (right && bottom)) return Cursor.NW_RESIZE;
        if ((right && top) || (left && bottom)) return Cursor.NE_RESIZE;
        if (left) return Cursor.W_RESIZE;
        if (right) return Cursor.E_RESIZE;
        if (top) return Cursor.N_RESIZE;
        if (bottom) return Cursor.S_RESIZE;
        return Cursor.DEFAULT;
    }

    private static String edgeMode(double x, double y, double w, double h) {
        boolean left = x < EDGE;
        boolean right = x > w - EDGE;
        boolean top = y < EDGE;
        boolean bottom = y > h - EDGE;
        if (left && top) return "nw";
        if (right && top) return "ne";
        if (left && bottom) return "sw";
        if (right && bottom) return "se";
        if (left) return "w";
        if (right) return "e";
        if (top) return "n";
        if (bottom) return "s";
        return null;
    }
}
