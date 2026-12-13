#!/usr/bin/env sh
# https://github.com/mjansson/lua_lib/blob/master/lua/luajit/build-ios.sh
set -e

LUAJIT=.
DEVDIR=`xcode-select -print-path`
HOST_ARCH=`uname -m`
IOSSDKVER=8.0
SIMVER=8.1
IOSDIR=$DEVDIR/Platforms
IOSBIN=$DEVDIR/Toolchains/XcodeDefault.xctoolchain/usr/bin/

BUILD_DIR=$LUAJIT/lib/ios

rm -rf $BUILD_DIR
mkdir -p $BUILD_DIR
rm -f *.a

echo "########## Building for arm64 (iOS) ##########"
ISDKF="-arch arm64 -isysroot $IOSDIR/iPhoneOS.platform/Developer/SDKs/iPhoneOS.sdk -miphoneos-version-min=$IOSSDKVER"
make -j -C $LUAJIT HOST_CC="xcrun clang -m64 -arch $HOST_ARCH" CC="clang" CFLAGS=-fPIC CROSS=$IOSBIN TARGET_FLAGS="$ISDKF" TARGET_CFLAGS="-DLJ_NO_SYSTEM=1" TARGET_SYS=iOS clean
make -j -C $LUAJIT HOST_CC="xcrun clang -m64 -arch $HOST_ARCH" CC="clang" CFLAGS=-fPIC CROSS=$IOSBIN TARGET_FLAGS="$ISDKF" TARGET_CFLAGS="-DLJ_NO_SYSTEM=1" TARGET_SYS=iOS amalg
mkdir -p $BUILD_DIR/arm-device
mv $LUAJIT/src/libluajit.a $BUILD_DIR/arm-device/libluajit.a

echo "########## Building for arm64 (iOS simulator) ##########"
ISDKF="-arch arm64 -isysroot $IOSDIR/iPhoneSimulator.platform/Developer/SDKs/iPhoneSimulator.sdk -mios-simulator-version-min=$SIMVER"
make -j -C $LUAJIT HOST_CC="xcrun clang -m64 -arch $HOST_ARCH" CC="clang" CFLAGS=-fPIC CROSS=$IOSBIN TARGET_FLAGS="$ISDKF" TARGET_CFLAGS="-DLJ_NO_SYSTEM=1" TARGET_SYS=iOS clean
make -j -C $LUAJIT HOST_CC="xcrun clang -m64 -arch $HOST_ARCH" CC="clang" CFLAGS=-fPIC CROSS=$IOSBIN TARGET_FLAGS="$ISDKF" TARGET_CFLAGS="-DLJ_NO_SYSTEM=1" TARGET_SYS=iOS amalg
mkdir -p $BUILD_DIR/arm-simulator
mv $LUAJIT/src/libluajit.a $BUILD_DIR/arm-simulator/libluajit.a

echo "########## Building for x86_64 (iOS simulator) ##########"
ISDKF="-arch x86_64 -isysroot $IOSDIR/iPhoneSimulator.platform/Developer/SDKs/iPhoneSimulator.sdk -mios-simulator-version-min=$SIMVER"
make -j -C $LUAJIT HOST_CC="xcrun clang -m64 -arch $HOST_ARCH" CC="clang" CFLAGS=-fPIC CROSS=$IOSBIN TARGET_FLAGS="$ISDKF" TARGET_CFLAGS="-DLJ_NO_SYSTEM=1" TARGET_SYS=iOS clean
make -j -C $LUAJIT HOST_CC="xcrun clang -m64 -arch $HOST_ARCH" CC="clang" CFLAGS=-fPIC CROSS=$IOSBIN TARGET_FLAGS="$ISDKF" TARGET_CFLAGS="-DLJ_NO_SYSTEM=1" TARGET_SYS=iOS amalg
mkdir -p $BUILD_DIR/x86-simulator
mv $LUAJIT/src/libluajit.a $BUILD_DIR/x86-simulator/libluajit.a

ls $BUILD_DIR/*/
