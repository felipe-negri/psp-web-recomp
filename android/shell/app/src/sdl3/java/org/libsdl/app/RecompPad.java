package org.libsdl.app;

import java.lang.reflect.Method;

/**
 * Controle de toque visto pelo SDL3 como um gamepad Android comum (mesmo caminho de um controle físico).
 * As assinaturas nativas do SDLControllerManager mudaram entre versões do SDL3 (3.2 x 3.4), então as
 * chamadas são resolvidas pelo nome e pelo número de parâmetros.
 */
public final class RecompPad {
    public static final int ID = 0x52430001;
    private static boolean added;
    private static Method down, up;

    private static Method find(String name) {
        for (Method m : SDLControllerManager.class.getDeclaredMethods())
            if (m.getName().equals(name)) { m.setAccessible(true); return m; }
        return null;
    }

    /** Cria o gamepad no SDL; true só na chamada que criou (o runtime ainda não abriu o controle). */
    public static boolean ensure() {
        if (added) return false;
        added = true;
        try {
            Method add = find("nativeAddJoystick");
            if (add.getParameterCount() == 13) // 3.4: ..., button_mask, naxes, axis_mask, nhats, rumble, led, accel, gyro
                add.invoke(null, ID, "Recompendium Touch", "recompendium-touch", 0x045e, 0x028e, 0x7fff, 6, 0x003f, 0,
                        false, false, false, false);
            else // 3.2: ..., button_mask, naxes, axis_mask, nhats, can_rumble
                add.invoke(null, ID, "Recompendium Touch", "recompendium-touch", 0x045e, 0x028e, 0x7fff, 6, 0x003f, 0,
                        false);
            down = find("onNativePadDown");
            up = find("onNativePadUp");
        } catch (Exception e) {
            android.util.Log.e("recompendium", "controle de toque indisponível", e);
        }
        return true;
    }

    public static void button(int keycode, boolean pressed) {
        ensure();
        Method m = pressed ? down : up;
        if (m == null) return;
        try {
            if (m.getParameterCount() == 3) m.invoke(null, ID, keycode, 0);
            else m.invoke(null, ID, keycode);
        } catch (Exception ignored) {
        }
    }

    public static void axis(int index, float value) {
        ensure();
        SDLControllerManager.onNativeJoy(ID, index, value);
    }
}
