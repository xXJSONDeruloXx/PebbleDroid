#!/usr/bin/env bash
set -euo pipefail
root=$(cd "$(dirname "$0")" && pwd)
out=$root/out/lib/arm64-v8a
mkdir -p "$out" "$root/out/assets"
work=$1
mkdir "$work"
cd "$work"

fetch() {
    mkdir "$3"
    curl -fsSL --retry 3 "https://codeload.github.com/$1/tar.gz/$2" | tar xz --strip-components=1 -C "$3"
}
fetch qemu/qemu v10.1.0 src
git clone --filter=blob:none --no-checkout https://github.com/ericmigi/pebble-qemu-wasm.git peb
git -C peb sparse-checkout init --no-cone
git -C peb sparse-checkout set '/hw/' '/include/' '/patches/' '/build.sh'
git -C peb checkout aefa8f180c31c63e3271fbde60ec2021a4878677
for n in keycodemapdb berkeley-softfloat-3 berkeley-testfloat-3; do
    fetch "qemu/$n" "$(awk '/revision/{print $3}' src/subprojects/$n.wrap)" "src/subprojects/$n"
    if [[ -d src/subprojects/packagefiles/$n ]]; then
        cp -r src/subprojects/packagefiles/$n/. src/subprojects/$n/
    fi
done
printf 'CONFIG_PEBBLE=y\nCONFIG_I2C=y\nCONFIG_SSI=y\nCONFIG_UNIMP=y\n' >src/configs/devices/arm-softmmu/default.mak
sed -e "s|^QEMU_SRC=.*|QEMU_SRC=$PWD/src|" -e '/^echo "=== Building ==="/,$d' \
    -e 's@patches/"\*.patch@patches/"pflash*.patch@' peb/build.sh > peb/overlay.sh
bash peb/overlay.sh
test ! -f src/hw/block/pflash_cfi02.c.rej
sed -i "s/^arm_ss.add(when: 'CONFIG_PEBBLE/arm_common_ss.add(when: 'CONFIG_PEBBLE/" src/hw/arm/meson.build
sed -i "s|find_library('fdt',|find_library('fdt', dirs: '$PWD/arm/usr/lib/aarch64-linux-gnu',|" src/meson.build
ln -s ../system/address-spaces.h src/include/exec/address-spaces.h
sed -i '/^int main(int argc/i #include <sys/prctl.h>' src/system/main.c
sed -i '/^    qemu_init(argc/i\    prctl(PR_SET_PDEATHSIG, SIGTERM);' src/system/main.c
mkdir -p lists/partial arm
echo 'deb [arch=arm64] https://ports.ubuntu.com/ubuntu-ports noble main universe' > repo.list
aptargs=(-o APT::Architecture=arm64 -o Dir::Etc::sourcelist="$PWD/repo.list" -o Dir::Etc::sourceparts=- -o Dir::State::lists="$PWD/lists")
apt-get "${aptargs[@]}" update
apt-get "${aptargs[@]}" download libglib2.0-dev libpcre2-dev zlib1g-dev libpixman-1-dev libmount-dev libblkid-dev libselinux1-dev libffi-dev libfdt-dev libmspack-dev
for f in *.deb; do dpkg-deb -x "$f" arm; done

ln -s /usr/bin/pkg-config aarch64-linux-gnu-pkg-config
export PATH=$PWD:$PATH PKG_CONFIG=/usr/bin/pkg-config
export PKG_CONFIG_SYSROOT_DIR=$PWD/arm
export PKG_CONFIG_LIBDIR=$PWD/arm/usr/lib/aarch64-linux-gnu/pkgconfig:$PWD/arm/usr/share/pkgconfig
mkdir build
cd build
../src/configure --target-list=arm-softmmu --cross-prefix=aarch64-linux-gnu- \
    --static --disable-werror --disable-docs --without-default-features \
    --enable-tcg --enable-vnc --enable-pixman --enable-fdt=system --disable-rust \
    --extra-cflags="-I$PKG_CONFIG_SYSROOT_DIR/usr/include -I$PKG_CONFIG_SYSROOT_DIR/usr/include/aarch64-linux-gnu -fPIE" \
    --extra-ldflags="-L$PKG_CONFIG_SYSROOT_DIR/usr/lib/aarch64-linux-gnu -static-pie" --without-default-devices
ninja -j"${JOBS:-8}" qemu-system-arm
aarch64-linux-gnu-strip -o "$out/libplayer.so" qemu-system-arm
