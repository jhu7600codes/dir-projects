TARGET = lfh
OBJS = main.o

CFLAGS = -O2 -G0 -Wall
LIBS = -lpspdebug -lpspctrl
BUILD_PRX = 1

EXTRA_TARGETS = EBOOT.PBP
PSP_EBOOT_TITLE = Liberty Family Helper

PSPSDK = $(shell psp-config --pspsdk-path)
include $(PSPSDK)/lib/build.mak
