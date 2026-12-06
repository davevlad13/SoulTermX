#!/system/bin/sh
# SoulTerm: start the Debian rootfs through proot. Usage: debian [command...]
export LD_LIBRARY_PATH="@LIB@:@NATIVE@"
export PROOT_LOADER="@NATIVE@/libproot-loader.so"
export PROOT_TMP_DIR="@TMP@"
@NOSECCOMP@
unset LD_PRELOAD
ROOT="@ROOT@"
FAKE="@FAKE@"
if [ ! -x "$ROOT/bin/bash" ] && [ ! -e "$ROOT/usr/bin/bash" ]; then
  echo "Debian غير مثبت. افتح تبويب Debian وثبّته."
  exit 1
fi
EXTRA=""
[ -d /storage/emulated/0 ] && EXTRA="$EXTRA -b /storage/emulated/0:/sdcard"
# Use the real /proc files when Android lets us read them; fall back to fakes only for unreadable ones.
# Android hides /proc/stat from apps. Build a live one so top/ps get sane CPU deltas. Cosmetic only:
# every value read here is validated, and any failure just skips this (Debian must always start).
PU=/proc/uptime
isint() { case "$1" in ''|*[!0-9]*) return 1;; *) return 0;; esac; }
num() { n=$1; while [ "${n#0}" != "$n" ] && [ ${#n} -gt 1 ]; do n=${n#0}; done; isint "$n" || n=0; echo "$n"; }
# centiseconds from "123.45"; prints nothing and returns 1 if it does not look like a number
centi() {
  case "$1" in *.*.*|''|*[!0-9.]*) return 1;; esac
  ip=${1%.*}; fp=${1#*.}; [ "$fp" = "$1" ] && fp=00
  [ -z "$ip" ] && ip=0
  fp=${fp}00; fp=${fp%${fp#??}}
  isint "$ip" || return 1; isint "$fp" || return 1
  num "$ip$fp"
}
NCPU=$(grep -c '^processor' /proc/cpuinfo 2>/dev/null)
isint "$NCPU" || NCPU=8
[ "$NCPU" -lt 1 ] && NCPU=8
[ "$NCPU" -gt 64 ] && NCPU=64
T0=$(date +%s 2>/dev/null); isint "$T0" || T0=0
gen_stat() {
  UPTXT=$(cat "$PU" 2>/dev/null)
  set -- $UPTXT
  upc=$(centi "$1"); idc=$(centi "$2")
  if ! isint "$upc" || ! isint "$idc"; then
    # /proc/uptime unreadable: use wall-clock time since launch, idle split unknown (all counted idle)
    now=$(date +%s 2>/dev/null); isint "$now" || now=$T0
    upc=$(( (now - T0 + 1000) * 100 )); idc=$((upc * NCPU))
  fi
  tot=$((upc * NCPU)); busy=$((tot - idc)); [ "$busy" -lt 0 ] && busy=0
  {
    echo "cpu  $busy 0 0 $idc 0 0 0 0 0 0"
    i=0; while [ $i -lt $NCPU ]; do echo "cpu$i $((busy / NCPU)) 0 0 $((idc / NCPU)) 0 0 0 0 0 0"; i=$((i + 1)); done
    echo "intr 0"; echo "ctxt 140223"; echo "btime $((T0 - 1000))"; echo "processes 772"; echo "procs_running 1"; echo "procs_blocked 0"
  } > "$STATF.tmp" 2>/dev/null && mv "$STATF.tmp" "$STATF" 2>/dev/null
}
for f in loadavg stat uptime version vmstat; do
  if ! cat "/proc/$f" >/dev/null 2>&1; then
    if [ "$f" = stat ]; then
      STATF="$FAKE/stat.$$"
      gen_stat 2>/dev/null
      if [ -s "$STATF" ]; then
        EXTRA="$EXTRA -b $STATF:/proc/stat"
        MYPID=$$
        ( while kill -0 $MYPID 2>/dev/null; do gen_stat 2>/dev/null; sleep 1; done; rm -f "$STATF" "$STATF.tmp" ) >/dev/null 2>&1 &
      elif [ -f "$FAKE/stat" ]; then
        EXTRA="$EXTRA -b $FAKE/stat:/proc/stat"
      fi
    else
      EXTRA="$EXTRA -b $FAKE/$f:/proc/$f"
    fi
  fi
done
# Real Android properties for the Debian side (snapshot at session start) + getprop shim
mkdir -p "$ROOT/usr/local/bin" 2>/dev/null
/system/bin/getprop > "$ROOT/etc/soulterm-props" 2>/dev/null
cp "@SHIM@" "$ROOT/usr/local/bin/getprop" 2>/dev/null && chmod 755 "$ROOT/usr/local/bin/getprop"
if [ "$#" -eq 0 ]; then set -- /bin/bash --login; fi
# Accept both "debian /bin/bash -lc cmd" and "debian -lc cmd": a leading flag means bash was implied.
case "$1" in -*) set -- /bin/bash "$@" ;; esac
exec "@NATIVE@/libproot.so" --kill-on-exit --link2symlink --sysvipc -0 -r "$ROOT" \
  -b /dev -b /proc -b /sys \
  -b /dev/urandom:/dev/random \
  -b /proc/self/fd:/dev/fd \
  -b "$ROOT/tmp:/dev/shm" \
  $EXTRA \
  -w /root \
  /usr/bin/env -i HOME=/root LANG=C.UTF-8 TERM="${TERM:-xterm-256color}" \
  PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:/usr/games \
  "$@"
