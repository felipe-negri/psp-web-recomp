/*
 * Compilar junto no libmain.so de cada port (Recompendium, casca Android).
 * Ao carregar a biblioteca: diretório de trabalho = arquivos privados do app (onde o GameActivity copiou
 * assets/game), e stderr/stdout vão para rc-runtime.log ali (no Android eles não aparecem em lugar nenhum).
 */
#include <stdio.h>
#include <string.h>
#include <unistd.h>

__attribute__((constructor)) static void rc_android_init(void) {
    char pkg[256] = {0};
    FILE *f = fopen("/proc/self/cmdline", "rb");
    if (!f) return;
    size_t n = fread(pkg, 1, sizeof pkg - 1, f);
    fclose(f);
    pkg[n] = 0;
    char *colon = strchr(pkg, ':');
    if (colon) *colon = 0;
    char dir[320];
    snprintf(dir, sizeof dir, "/data/data/%s/files", pkg);
    if (chdir(dir) != 0) return;
    if (freopen("rc-runtime.log", "w", stderr)) setvbuf(stderr, NULL, _IONBF, 0);
    if (freopen("rc-runtime.log", "a", stdout)) setvbuf(stdout, NULL, _IOLBF, 0);
}

/*
 * O SDLActivity procura SDL_main no libmain.so. Ports que incluem o SDL_main.h já viram SDL_main sozinhos
 * (a definição deles ganha desta, que é fraca); os outros têm um main() comum, chamado daqui.
 */
extern int main(int argc, char **argv) __attribute__((weak));
__attribute__((weak, visibility("default"))) int SDL_main(int argc, char **argv) {
    return main ? main(argc, argv) : 1;
}

/* glibc define __data_start e o bionic não; sondas de depuração de alguns runners (rb_probe) o referenciam */
__attribute__((weak)) char __data_start[1];
