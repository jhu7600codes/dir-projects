cmake_minimum_required(VERSION 3.10)

if(NOT DEFINED CMAKE_TOOLCHAIN_FILE)
  if(DEFINED ENV{VITASDK})
    set(CMAKE_TOOLCHAIN_FILE "$ENV{VITASDK}/share/vita.toolchain.cmake" CACHE PATH "toolchain file")
  else()
    message(FATAL_ERROR "please define VITASDK to point to your sdk path")
  endif()
endif()

project(LFVitaH C)
include("$ENV{VITASDK}/share/vita.cmake" REQUIRED)

set(VITA_APP_NAME "LFVitaH")
set(VITA_TITLEID  "LFVH00001")
set(VITA_VERSION  "01.70")

set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -O2 -Wall")

add_executable(${PROJECT_NAME} src/main.c)
target_link_libraries(${PROJECT_NAME} SceDisplay_stub SceCtrl_stub ScePower_stub SceSysmodule_stub ScePromoterUtil_stub SceAppMgr_stub SceNet_stub SceNetCtl_stub)

vita_create_self(${PROJECT_NAME}.self ${PROJECT_NAME} UNSAFE)
# the plugin files in files/ get zipped into the vpk afterwards by the workflow
# (vita-pack-vpk chokes on cheat device's script names with spaces)
vita_create_vpk(${PROJECT_NAME}.vpk ${VITA_TITLEID} ${PROJECT_NAME}.self
  VERSION ${VITA_VERSION}
  NAME ${VITA_APP_NAME}
)
