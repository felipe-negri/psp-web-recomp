# recompendium-android-shell

Casca Android comum dos ports do Recompendium: cada fork compila o jogo recompilado como `libmain.so`
(SDL2 ou SDL3) e usa esta casca para virar APK.

- `cmake/rc-android.cmake`: injetado com `-DCMAKE_PROJECT_INCLUDE`, transforma o executável do port em
  `libmain.so` sem mexer no CMake dele (PIC, `-shared`, SDL2 como subprojeto, OpenGL de desktop vira GLES 3).
- `native/rc_android.c`: entra no `libmain.so`; diretório de trabalho = arquivos do app, log em `rc-runtime.log`,
  `SDL_main` que chama o `main()` do port.
- `app/`: app Gradle; copia `assets/game` para o armazenamento do app, gira com o aparelho e desenha um
  controle de toque com o layout do console, entregue ao SDL como gamepad (controle USB/Bluetooth também funciona).
- `build-apk.sh` monta o APK; `setup.sh` baixa o SDL2.

Só código: nenhuma ROM, BIOS ou chave.
