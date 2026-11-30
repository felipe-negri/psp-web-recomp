# Android não tem OpenGL de desktop: find_package(OpenGL) dos ports desktop resolve para o GLES 3 do NDK.
add_library(OpenGL::GL INTERFACE IMPORTED)
set_target_properties(OpenGL::GL PROPERTIES INTERFACE_LINK_LIBRARIES "GLESv3;EGL")
add_library(OpenGL::OpenGL ALIAS OpenGL::GL)
set(OPENGL_FOUND TRUE)
set(OpenGL_FOUND TRUE)
set(OPENGL_LIBRARIES GLESv3 EGL)
set(OPENGL_gl_LIBRARY GLESv3)
set(OPENGL_INCLUDE_DIR "")
