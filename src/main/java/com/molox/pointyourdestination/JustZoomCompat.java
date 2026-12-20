package com.molox.pointyourdestination;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.function.BooleanSupplier;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

/**
 * Optional, reflective compatibility with Just Zoom.
 *
 * <p>Just Zoom decides whether it is zooming by reading its own held key in
 * {@code ZoomHandler.isZooming()}. Its FOV, mouse sensitivity, scroll, camera
 * and arm-hiding hooks all gate on that result. While this mod's spyglass zoom
 * is active we keep that binding's down-state cleared, so Just Zoom is ignored
 * completely for that key hold, including the scroll wheel it would otherwise
 * consume. When the spyglass is released we read the physical key state and
 * restore the binding if it is still held, handing control to Just Zoom
 * without requiring another key press. Nothing here is loaded when Just Zoom
 * is absent.</p>
 */
final class JustZoomCompat {
    private static final String ZOOM_HANDLER = "de.keksuccino.justzoom.ZoomHandler";
    private static final String KEY_MAPPINGS = "de.keksuccino.justzoom.KeyMappings";

    private record Integration(MethodHandle isZooming, KeyMapping zoomKey) {
    }

    private static volatile Integration integration = resolve();
    private static boolean spyglassSuppressionActive;

    private JustZoomCompat() {
    }

    static boolean isZooming() {
        Integration current = integration;
        if (current == null || spyglassSuppressionActive) {
            return false;
        }
        try {
            return (boolean) current.isZooming().invokeExact();
        } catch (Throwable t) {
            disable("Could not query Just Zoom state", t);
            return false;
        }
    }

    /**
     * Called once per client tick after the tick has run and before rendering.
     *
     * @param spyglassZoomActive true while the player is using a spyglass and
     *                           this mod's spyglass zoom feature is enabled
     */
    static void updateSuppression(Minecraft mc, boolean spyglassZoomActive) {
        Integration current = integration;
        if (current == null) {
            return;
        }
        if (spyglassZoomActive) {
            suppress(current);
        } else if (spyglassSuppressionActive) {
            restoreOrClear(current, isPhysicallyHeld(mc, current.zoomKey()));
        }
    }

    // Package-private seam: the physical key probe is supplied by the caller so
    // the state machine can be exercised in a normal JVM without GLFW.
    static void updateSuppression(boolean spyglassZoomActive, BooleanSupplier physicalKeyProbe) {
        Integration current = integration;
        if (current == null) {
            return;
        }
        if (spyglassZoomActive) {
            suppress(current);
            return;
        }

        if (spyglassSuppressionActive) {
            restoreOrClear(current, physicalKeyProbe.getAsBoolean());
        }
    }

    private static void suppress(Integration current) {
        KeyMapping zoomKey = current.zoomKey();
        // Key repeats can set the binding down again; clear it every tick for
        // the whole duration of the spyglass use, not only on press.
        zoomKey.setDown(false);
        spyglassSuppressionActive = true;
    }

    private static void restoreOrClear(Integration current, boolean physicallyHeld) {
        if (!spyglassSuppressionActive) {
            return;
        }
        spyglassSuppressionActive = false;

        if (physicallyHeld) {
            KeyMapping zoomKey = current.zoomKey();
            zoomKey.setDown(true);
        }
    }

    private static boolean isPhysicallyHeld(Minecraft mc, KeyMapping mapping) {
        InputConstants.Key key = mapping.getKey();
        long window = mc.getWindow().getWindow();
        if (key.getType() == InputConstants.Type.MOUSE) {
            return GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
        }
        return InputConstants.isKeyDown(window, key.getValue());
    }

    private static Integration resolve() {
        try {
            Class<?> zoomHandler = loadClass(ZOOM_HANDLER);
            Class<?> keyMappings = loadClass(KEY_MAPPINGS);
            MethodHandle handle = MethodHandles.lookup().findStatic(
                    zoomHandler, "isZooming", MethodType.methodType(boolean.class));
            Field keyField = keyMappings.getField("KEY_TOGGLE_ZOOM");
            Object value = keyField.get(null);
            if (!(value instanceof KeyMapping zoomKey)) {
                throw new IllegalStateException("Just Zoom KEY_TOGGLE_ZOOM is not a KeyMapping");
            }
            return new Integration(handle, zoomKey);
        } catch (ClassNotFoundException | NoClassDefFoundError absent) {
            return null;
        } catch (Throwable t) {
            PointYourDestination.LOGGER.warn("[PYD/JustZoom] Optional compatibility could not be initialized.", t);
            return null;
        }
    }

    private static void disable(String message, Throwable error) {
        integration = null;
        spyglassSuppressionActive = false;
        PointYourDestination.LOGGER.warn("[PYD/JustZoom] " + message + "; compatibility is disabled for this session.", error);
    }

    private static Class<?> loadClass(String name) throws ClassNotFoundException {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassNotFoundException contextFailure = null;
        if (contextLoader != null) {
            try {
                return Class.forName(name, false, contextLoader);
            } catch (ClassNotFoundException e) {
                contextFailure = e;
            }
        }
        try {
            return Class.forName(name, false, JustZoomCompat.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            if (contextFailure != null) {
                e.addSuppressed(contextFailure);
            }
            throw e;
        }
    }
}
