#!/bin/sh
# SoulTerm getprop shim: reads the real Android properties snapshot taken when this Debian session started.
P=/etc/soulterm-props
if [ ! -r "$P" ]; then echo "getprop: no Android props snapshot (restart the Debian session)" >&2; exit 1; fi
get() {
  k=$(printf '%s' "$1" | sed 's|[].*^$/[]|\\&|g')
  sed -n "s/^\[$k\]: \[\(.*\)\]\$/\1/p" "$P" | head -1
}
case "$1" in
  "")
    for k in ro.product.model ro.product.manufacturer ro.product.brand ro.product.device ro.build.version.release ro.build.version.sdk ro.build.display.id ro.product.cpu.abi ro.build.fingerprint ro.build.type ro.build.tags ro.hardware ro.board.platform ro.boot.verifiedbootstate; do
      v=$(get "$k"); [ -n "$v" ] && echo "[$k]: [$v]"
    done
    echo "(الخصائص الأساسية فقط. getprop -a لعرض كل الخصائص)" >&2
    ;;
  -a|--all) cat "$P" ;;
  *) v=$(get "$1"); if [ -n "$v" ]; then echo "$v"; else echo "$2"; fi ;;
esac
