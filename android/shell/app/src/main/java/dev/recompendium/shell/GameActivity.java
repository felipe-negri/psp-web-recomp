package dev.recompendium.shell;

import android.content.pm.ActivityInfo;
import android.content.res.AssetManager;
import android.os.Bundle;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.widget.RelativeLayout;

import org.libsdl.app.SDLActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Activity comum dos ports: copia assets/game para os arquivos privados do app (uma vez por versão do APK),
 * gira com o aparelho, desenha o controle de toque e passa os argumentos do jogo ao main().
 * O runtime abre os arquivos por caminho relativo: o diretório de trabalho é getFilesDir() (ver RC_CWD).
 */
public class GameActivity extends SDLActivity {
    private static final String TAG = "recompendium";
    private TouchPad pad;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try {
            stageAssets();
        } catch (Exception e) {
            Log.e(TAG, "falha ao copiar os arquivos do jogo", e);
        }
        super.onCreate(savedInstanceState);
        if (mLayout != null) {
            // diretório dos arquivos e orientação livres para o runtime (SDL2: SDL_IOS_ORIENTATIONS; SDL3: SDL_ORIENTATIONS)
            nativeSetenv("RC_FILES_DIR", getFilesDir().getAbsolutePath());
            nativeSetenv("SDL_IOS_ORIENTATIONS", "LandscapeLeft LandscapeRight Portrait");
            nativeSetenv("SDL_ORIENTATIONS", "LandscapeLeft LandscapeRight Portrait");
            pad = new TouchPad(this, getString(R.string.rc_pad));
            mLayout.addView(pad, new RelativeLayout.LayoutParams(-1, -1));
        }
    }

    @Override
    protected String[] getLibraries() {
        return getString(R.string.rc_libs).split(",");
    }

    @Override
    protected String[] getArguments() {
        // @FILES@ = pasta dos arquivos do jogo (para runtimes que mudam de diretório sozinhos)
        String a = getString(R.string.rc_args).replace("@FILES@", getFilesDir().getAbsolutePath());
        return a.isEmpty() ? new String[0] : a.split("\\|");
    }

    /** o SDL fixaria a orientação pela forma da janela; o app gira sempre (respeitando a trava do sistema) */
    @Override
    public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_FULL_USER);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (pad != null && isController(e.getDevice())) pad.hideForController();
        return super.dispatchGenericMotionEvent(e);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (pad != null && isController(e.getDevice())) pad.hideForController();
        return super.dispatchKeyEvent(e);
    }

    static boolean isController(InputDevice d) {
        if (d == null) return false;
        int s = d.getSources();
        return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    private void stageAssets() throws Exception {
        long version = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
        File dir = getFilesDir();
        File stamp = new File(dir, ".assets-version");
        if (stamp.exists() && readAll(stamp).equals(Long.toString(version))) return;
        String[] top = getAssets().list("game");
        if (top != null && top.length > 0) copyTree(getAssets(), "game", dir);
        try (OutputStream o = new FileOutputStream(stamp)) { o.write(Long.toString(version).getBytes()); }
    }

    /** só os arquivos do APK são sobrescritos: saves e memory cards ficam */
    private static void copyTree(AssetManager am, String path, File dest) throws Exception {
        String[] children = am.list(path);
        if (children == null || children.length == 0) {
            dest.getParentFile().mkdirs();
            byte[] buf = new byte[1 << 20];
            try (InputStream in = am.open(path); OutputStream out = new FileOutputStream(dest)) {
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            return;
        }
        dest.mkdirs();
        for (String c : children) copyTree(am, path + "/" + c, new File(dest, c));
    }

    private static String readAll(File f) throws Exception {
        try (InputStream in = new FileInputStream(f)) { return new String(in.readAllBytes()).trim(); }
    }
}
