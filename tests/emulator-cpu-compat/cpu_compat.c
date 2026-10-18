// Debug-emulator workaround for MediaPipe #6293. Never included in release APKs.
// Some Apple Silicon/HVF guests advertise SME without implementing its registers.
#define _GNU_SOURCE
#include <asm/hwcap.h>
#include <dlfcn.h>
#include <errno.h>
#include <sys/auxv.h>
#include <sys/system_properties.h>
#include <string.h>

unsigned long getauxval(unsigned long type) {
    typedef unsigned long (*aux_fn)(unsigned long);
    aux_fn next = (aux_fn)dlsym(RTLD_NEXT, "getauxval");
    if (!next) { errno = ENOENT; return 0; }
    unsigned long value = next(type);
    if (type != AT_HWCAP2) return value;
    char emulator[PROP_VALUE_MAX] = {0};
    __system_property_get("ro.kernel.qemu", emulator);
    if (strcmp(emulator, "1") != 0) return value;
    const unsigned long sme = HWCAP2_SME | HWCAP2_SME_I16I64 | HWCAP2_SME_F64F64 |
        HWCAP2_SME_I8I32 | HWCAP2_SME_F16F32 | HWCAP2_SME_B16F32 |
        HWCAP2_SME_F32F32 | HWCAP2_SME_FA64 | HWCAP2_SME2 | HWCAP2_SME2P1 |
        HWCAP2_SME_I16I32 | HWCAP2_SME_BI32I32 | HWCAP2_SME_B16B16 |
        HWCAP2_SME_F16F16 | HWCAP2_SME_LUTV2 | HWCAP2_SME_F8F16 |
        HWCAP2_SME_F8F32 | HWCAP2_SME_SF8FMA | HWCAP2_SME_SF8DP4 |
        HWCAP2_SME_SF8DP2;
    return value & ~sme;
}
