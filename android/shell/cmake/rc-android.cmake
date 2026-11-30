# Casca Android do Recompendium: transforma o executável de um port em libmain.so sem mexer no CMake dele.
# Use no configure com o toolchain do NDK:
#   -DCMAKE_PROJECT_INCLUDE=<casca>/cmake/rc-android.cmake
#   -DRC_ANDROID_TARGET=<alvo executável do port>
#   -DRC_SDL2_SOURCE=<SDL2 fonte>  -DSDL2_DIR=<casca>/cmake/sdl2   (ports em SDL2 que usam find_package)
#   (o SDL_main que o SDLActivity procura vem de native/rc_android.c, que chama o main() do port;
#    -DRC_RENAME_MAIN=ON troca main por SDL_main na compilação, se algum port precisar)
if(NOT ANDROID)
    return()
endif()
get_property(_rc_done GLOBAL PROPERTY RC_ANDROID_INCLUDED)
if(_rc_done)
    return()
endif()
set_property(GLOBAL PROPERTY RC_ANDROID_INCLUDED TRUE)
set(RC_ANDROID_DIR "${CMAKE_CURRENT_LIST_DIR}/.." CACHE INTERNAL "")

# native/rc_android.c é C: projetos só C++ precisam da linguagem ligada
enable_language(C)

# find_package(OpenGL) dos ports desktop vira GLES 3 (cmake/modules/FindOpenGL.cmake)
list(PREPEND CMAKE_MODULE_PATH "${CMAKE_CURRENT_LIST_DIR}/modules")

# ferramentas de shader do NDK (glslc) antes das do sistema: o builder não tem Vulkan SDK
file(GLOB _rc_shader_tools "${CMAKE_ANDROID_NDK}/shader-tools/*")
list(PREPEND CMAKE_PROGRAM_PATH ${_rc_shader_tools})

# tudo vai parar num .so: código independente de posição de verdade (TLS incluso), não só PIE
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
add_compile_options(-fPIC)

if(RC_SDL2_SOURCE AND NOT TARGET SDL2::SDL2)
    set(SDL_SHARED ON CACHE BOOL "" FORCE)
    set(SDL_STATIC OFF CACHE BOOL "" FORCE)
    set(SDL_TEST OFF CACHE BOOL "" FORCE)
    add_subdirectory("${RC_SDL2_SOURCE}" "${CMAKE_BINARY_DIR}/rc-sdl2" EXCLUDE_FROM_ALL)
    if(NOT TARGET SDL2::SDL2)
        add_library(SDL2::SDL2 ALIAS SDL2)
    endif()
endif()

# ports em SDL3: -DRC_SDL3_SOURCE=<fonte> -DSDL3_DIR=<casca>/cmake/sdl3 (vira libSDL3.so)
if(RC_SDL3_SOURCE AND NOT TARGET SDL3::SDL3)
    set(SDL_SHARED ON CACHE BOOL "" FORCE)
    set(SDL_STATIC OFF CACHE BOOL "" FORCE)
    set(SDL_TEST_LIBRARY OFF CACHE BOOL "" FORCE)
    add_subdirectory("${RC_SDL3_SOURCE}" "${CMAKE_BINARY_DIR}/rc-sdl3" EXCLUDE_FROM_ALL)
endif()

function(rc_android_finish)
    foreach(t IN LISTS RC_ANDROID_TARGET)
        if(NOT TARGET ${t})
            message(FATAL_ERROR "rc-android: alvo ${t} não existe")
        endif()
        set_target_properties(${t} PROPERTIES OUTPUT_NAME main PREFIX lib SUFFIX .so)
        target_link_options(${t} PRIVATE -shared -Wl,-Bsymbolic)
        target_sources(${t} PRIVATE "${RC_ANDROID_DIR}/native/rc_android.c")
        target_link_libraries(${t} PRIVATE log android)
        if(RC_RENAME_MAIN)
            target_compile_definitions(${t} PRIVATE main=SDL_main)
        endif()
    endforeach()
endfunction()
cmake_language(DEFER DIRECTORY "${CMAKE_SOURCE_DIR}" CALL rc_android_finish)
