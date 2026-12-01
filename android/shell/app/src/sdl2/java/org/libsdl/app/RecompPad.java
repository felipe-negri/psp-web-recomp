package org.libsdl.app;

/** Controle de toque visto pelo SDL2 como um gamepad Android comum (mesmo caminho de um controle físico). */
public final class RecompPad {
    public static final int ID = 0x52430001;
    private static boolean added;

    /** Cria o gamepad no SDL; true só na chamada que criou (o runtime ainda não abriu o controle). */
    public static boolean ensure() {
        if (added) return false;
        added = true;
        // 16 botões principais (A B X Y BACK GUIDE START L3 R3 L1 R1 D-pad) e 6 eixos (2 analógicos + gatilhos)
        SDLControllerManager.nativeAddJoystick(ID, "Recompendium Touch", "recompendium-touch",
                0x045e, 0x028e, false, 0x7fff, 6, 0x003f, 0, 0);
        return true;
    }

    public static void button(int keycode, boolean down) {
        ensure();
        if (down) SDLControllerManager.onNativePadDown(ID, keycode);
        else SDLControllerManager.onNativePadUp(ID, keycode);
    }

    public static void axis(int index, float value) {
        ensure();
        SDLControllerManager.onNativeJoy(ID, index, value);
    }
}
