TARGET = lcsfamily
OBJS = main.o

USE_KERNEL_LIBS = 1
CFLAGS = -Os -G0 -Wall -fno-builtin -fno-pic
ASFLAGS = $(CFLAGS)
LIBS = -lpspsysmem_kernel_660 -lpspinit_kernel_660

PSPSDK = $(shell psp-config --pspsdk-path)
include $(PSPSDK)/lib/build_prx.mak
