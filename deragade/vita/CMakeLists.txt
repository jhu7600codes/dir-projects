cmake_minimum_required(VERSION 3.13)

# vita: cmake -DCMAKE_TOOLCHAIN_FILE=$VITASDK/share/vita.toolchain.cmake
if(DEFINED ENV{VITASDK} AND NOT CMAKE_TOOLCHAIN_FILE)
  set(CMAKE_TOOLCHAIN_FILE "$ENV{VITASDK}/share/vita.toolchain.cmake" CACHE PATH "toolchain file")
endif()

project(deragade CXX C)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(GAME_SRC
  src/game.cpp src/modes.cpp src/editor.cpp src/progress.cpp src/synth.cpp
  src/art.cpp src/renderer.cpp src/online.cpp src/ui.cpp src/editor_ui.cpp
  src/online_ui.cpp src/host.cpp src/sdlgfx.cpp src/log.cpp)

if(VITA)
  include("${VITASDK}/share/vita.cmake" REQUIRED)
  set(VITA_APP_NAME "deragade")
  set(VITA_TITLEID "DRGD00001")
  set(VITA_VERSION "01.20")
  set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -O2 -fno-strict-aliasing")
  add_executable(deragade ${GAME_SRC} src/main.cpp)
  target_include_directories(deragade PRIVATE $ENV{VITASDK}/arm-vita-eabi/include/SDL2)
  target_link_libraries(deragade
    SDL2_ttf freetype bz2 png SDL2 vitaGL vitashark SceShaccCgExt mathneon taihen_stub SceShaccCg_stub
    curl ssl crypto zstd z
    SceDisplay_stub SceCtrl_stub SceAudio_stub SceAudioIn_stub SceSysmodule_stub SceGxm_stub
    SceCommonDialog_stub SceTouch_stub SceHid_stub SceMotion_stub SceAppMgr_stub SceIme_stub
    SceNet_stub SceNetCtl_stub SceHttp_stub SceSsl_stub ScePower_stub SceAppUtil_stub
    SceKernelDmacMgr_stub SceIofilemgr_stub m pthread)
  vita_create_self(eboot.bin deragade UNSAFE)
  vita_create_vpk(deragade.vpk ${VITA_TITLEID} eboot.bin
    VERSION ${VITA_VERSION}
    NAME ${VITA_APP_NAME}
    FILE ${CMAKE_SOURCE_DIR}/sce_sys/icon0.png sce_sys/icon0.png
    FILE ${CMAKE_SOURCE_DIR}/sce_sys/livearea/contents/bg.png sce_sys/livearea/contents/bg.png
    FILE ${CMAKE_SOURCE_DIR}/sce_sys/livearea/contents/startup.png sce_sys/livearea/contents/startup.png
    FILE ${CMAKE_SOURCE_DIR}/sce_sys/livearea/contents/template.xml sce_sys/livearea/contents/template.xml
    FILE ${CMAKE_SOURCE_DIR}/assets/display.ttf assets/display.ttf
    FILE ${CMAKE_SOURCE_DIR}/assets/OFL.txt assets/OFL.txt
    FILE ${CMAKE_SOURCE_DIR}/assets/cacert.pem assets/cacert.pem)
else()
  find_package(PkgConfig REQUIRED)
  pkg_check_modules(SDL2 REQUIRED IMPORTED_TARGET sdl2 SDL2_ttf libcurl)
  find_package(Threads REQUIRED)
  set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -O2 -Wall -Wno-unused-parameter")
  add_library(game STATIC ${GAME_SRC})
  target_link_libraries(game PUBLIC PkgConfig::SDL2 Threads::Threads)
  add_executable(deragade-sdl src/main.cpp)
  target_link_libraries(deragade-sdl game)
  add_executable(smoke tests/smoke.cpp)
  target_include_directories(smoke PRIVATE src)
  target_link_libraries(smoke game)
endif()
