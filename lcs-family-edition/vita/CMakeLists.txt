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
set(VITA_VERSION  "01.00")

set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -O2 -Wall")

add_executable(${PROJECT_NAME} src/main.c)
target_link_libraries(${PROJECT_NAME} SceDisplay_stub SceCtrl_stub)

vita_create_self(${PROJECT_NAME}.self ${PROJECT_NAME})
# every file under files/ goes into the vpk at the same path (cheat device has subfolders)
file(GLOB_RECURSE BUNDLE RELATIVE ${CMAKE_CURRENT_SOURCE_DIR} ${CMAKE_CURRENT_SOURCE_DIR}/files/*)
set(BUNDLE_ARGS "")
foreach(f ${BUNDLE})
  list(APPEND BUNDLE_ARGS FILE ${CMAKE_CURRENT_SOURCE_DIR}/${f} ${f})
endforeach()

vita_create_vpk(${PROJECT_NAME}.vpk ${VITA_TITLEID} ${PROJECT_NAME}.self
  VERSION ${VITA_VERSION}
  NAME ${VITA_APP_NAME}
  ${BUNDLE_ARGS}
)
