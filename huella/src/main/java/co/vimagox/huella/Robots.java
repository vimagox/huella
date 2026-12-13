package co.vimagox.huella;

import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;

import java.lang.reflect.Method;

/**
 * The real pointer and keys, through {@code javafx.scene.robot.Robot}: JavaFX 11 and later, found by reflection.
 * Use it on the UI thread.
 */
final class Robots {

    private static final Class<?> TYPE = type();

    private final Object robot;
    private final Method mouseMove;
    private final Method mouseClick;
    private final Method keyPress;
    private final Method keyRelease;

    private Robots(Object robot) throws ReflectiveOperationException {
        this.robot = robot;
        mouseMove = TYPE.getMethod("mouseMove", double.class, double.class);
        mouseClick = TYPE.getMethod("mouseClick", MouseButton[].class);
        keyPress = TYPE.getMethod("keyPress", KeyCode.class);
        keyRelease = TYPE.getMethod("keyRelease", KeyCode.class);
    }

    private static Class<?> type() {
        try {
            return Class.forName("javafx.scene.robot.Robot");
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    static boolean available() {
        return TYPE != null;
    }

    /** A robot, or null where JavaFX has none. */
    static Robots create() {
        if (TYPE == null) {
            return null;
        }
        try {
            return new Robots(TYPE.getConstructor().newInstance());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** A click with the primary button in the middle of {@code node}, as it shows on the screen. */
    void click(Node node) {
        Bounds b = node.localToScreen(node.getBoundsInLocal());
        if (b == null) {
            throw new IllegalStateException("not on the screen");
        }
        call(mouseMove, b.getMinX() + b.getWidth() / 2, b.getMinY() + b.getHeight() / 2);
        call(mouseClick, (Object) new MouseButton[]{MouseButton.PRIMARY});
    }

    void press(KeyCode code) {
        call(keyPress, code);
    }

    void release(KeyCode code) {
        call(keyRelease, code);
    }

    void type(KeyCode code) {
        press(code);
        release(code);
    }

    private void call(Method m, Object... args) {
        try {
            m.invoke(robot, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the robot failed: " + e.getCause(), e);
        }
    }
}
