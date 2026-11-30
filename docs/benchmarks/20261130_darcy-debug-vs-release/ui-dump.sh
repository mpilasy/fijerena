#!/bin/bash
# Usage: ui-dump.sh <serial>. Lists the on-screen texts with bounds; F marks the focused node's subtree start.
D=${1:?serial}
adb -s $D shell rm -f /sdcard/u.xml </dev/null
for i in 1 2 3; do adb -s $D shell uiautomator dump /sdcard/u.xml </dev/null 2>&1 | grep -q dumped && break; sleep 1; done
adb -s $D shell cat /sdcard/u.xml </dev/null | python3 -I -c '
import sys,re
s=sys.stdin.read()
for m in re.finditer(r"<node [^>]*>", s):
    n=m.group(0)
    g=lambda a: (re.search(a+r"=\"([^\"]*)\"", n) or [None,""])[1]
    t,d,r,f,b=g("text"),g("content-desc"),g("resource-id"),g("focused"),g("bounds")
    if t or d or f=="true" or r: print(("F " if f=="true" else "  ")+b, r, repr(t[:50]), repr(d[:50]))
'
