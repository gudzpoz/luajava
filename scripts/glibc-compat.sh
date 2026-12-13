#!/usr/bin/env bash
set -euo pipefail

# (Somehow) automates finding the versions of symbols
PLATFORMS=(
    LJ_TARGET_ARM64
    LJ_TARGET_ARM
    LJ_64
    LJ_32
)

function find_symbols {
    libs=($(eval echo \${$1[@]}))
    symbols=($(eval echo \${$2[@]}))
    started=""
    for i in ${!PLATFORMS[@]}; do
        if [ -n "$started" ]; then
            echo "#elif ${PLATFORMS[$i]}"
        else
            echo "#if ${PLATFORMS[$i]}"
            started=true
        fi
        for map in ${symbols[@]}; do
            symbol="${map##*,}"
            result=$(nm --dynamic --with-symbol-versions "${libs[$i]}" \
                | grep --word-regexp "$symbol" \
                | grep --invert-match '@@' \
                | head --lines=1 \
                | awk -F'@' '{ print $2 }')
            if [ -z "$result" ]; then
                result=$(nm --dynamic --with-symbol-versions "${libs[$i]}" \
                    | grep --word-regexp "$symbol" \
                    | grep '@@' \
                    | awk -F'@' '{ print $3 }')
            fi
            echo "__asm__(\".symver ${map}@${result}\");"
        done
    done
    echo "#endif"
}

# This is accustomed to Arch Linux paths.
GLIBC_MATH_LIBS=(
    /usr/aarch64-linux-gnu/lib/libm.so.6
    /usr/arm-linux-gnueabihf/lib/libm.so.6
    /usr/lib/libm.so.6
    /usr/lib32/libm.so.6
)

USED_MATH_SYMBOLS=(
    exp,exp
    log,log
    log2,log2
    pow,pow
    fmod,fmod
)

find_symbols GLIBC_MATH_LIBS USED_MATH_SYMBOLS

# This is accustomed to Arch Linux paths.
GLIBC_DL_LIBS=(
    /usr/aarch64-linux-gnu/lib/libc.so.6
    /usr/arm-linux-gnueabihf/lib/libc.so.6
    /usr/lib/libc.so.6
    /usr/lib32/libc.so.6
)

USED_DL_SYMBOLS=(
    dlclose,dlclose
    dlerror,dlerror
    dlopen,dlopen
    dlsym,dlsym
    __isoc23_fscanf,fscanf
    __isoc23_strtoul,strtoul
    __isoc23_strtoull,strtoull
)

find_symbols GLIBC_DL_LIBS USED_DL_SYMBOLS
