#!/bin/sh
# Takes the website's phone screenshots into docs/assets/shots/: the lower third of Calculator
# without and with Kinn (before/after.webp, 600 x 450) and Kinn's Corner radius page (radius.webp,
# 600 wide). Usage: tools/shots.sh <adb serial>; Kinn's accessibility service must be on.
# Uses screenrecord, since screencap misses Kinn's overlay. Changes demo mode and Use Kinn for
# the run and puts both back on exit; the recordings are deleted from the phone and the Mac.
set -eu
serial=$1
root=$(cd "$(dirname "$0")/.." && pwd)
out=$root/docs/assets/shots
work=$(mktemp -d)
clip=/sdcard/Download/kinn-shot.mp4
ui=/sdcard/Download/kinn-ui.xml
on() { adb -s "$serial" shell "$@"; }

# "x y checked" of the row showing this text (its checkable container if it has one).
spot() {
    on uiautomator dump "$ui" >/dev/null
    adb -s "$serial" pull -q "$ui" "$work/ui.xml"
    python3 -I - "$work/ui.xml" "$1" <<'EOF'
import re, sys
xml, want = open(sys.argv[1], encoding='utf-8').read(), sys.argv[2]
nodes = [dict(re.findall(r'([\w-]+)="([^"]*)"', n)) for n in re.findall(r'<node [^>]*>', xml)]
box = lambda n: [int(v) for v in re.findall(r'\d+', n['bounds'])]
text = next((n for n in nodes if n.get('text') == want), None)
if text is None: sys.exit(f'"{want}" is not on screen')
t = box(text)
rows = [n for n in nodes if n.get('checkable') == 'true' and (b := box(n))[0] <= t[0] and b[1] <= t[1] and b[2] >= t[2] and b[3] >= t[3]]
n = rows[0] if rows else text
x0, y0, x1, y1 = box(n)
print((x0 + x1) // 2, (y0 + y1) // 2, n.get('checked', 'false'))
EOF
}

kinn() { on am start -n studio.facta.chin/.Main >/dev/null; sleep 2; }
calculator() { on am start -n com.google.android.calculator/com.android.calculator2.Calculator >/dev/null; sleep 2; }

# Turns Use Kinn to true or false, from Kinn's main page.
use() {
    row=$(spot "Use Kinn")
    set -- "$1" $row
    [ "$4" = "$1" ] && return
    on input tap "$2" "$3"
    sleep 1
    [ "$(spot "Use Kinn" | cut -d' ' -f3)" = "$1" ] || { echo "Use Kinn didn't switch to $1" >&2; exit 1; }
}

# Records two seconds and keeps the last frame as $work/<name>.png.
grab() {
    on screenrecord --bit-rate 40000000 --time-limit 2 "$clip"
    adb -s "$serial" pull -q "$clip" "$work/$1.mp4"
    ffmpeg -loglevel error -y -sseof -0.3 -i "$work/$1.mp4" -frames:v 1 -update 1 "$work/$1.png"
}

allowed=$(on settings get global sysui_demo_allowed)
was=
restore() {
    on am broadcast -a com.android.systemui.demo -e command exit >/dev/null || true
    if [ "$allowed" = null ]; then on settings delete global sysui_demo_allowed >/dev/null; else on settings put global sysui_demo_allowed "$allowed"; fi
    if [ -n "$was" ]; then kinn; use "$was"; fi
    on rm -f "$clip" "$ui"
    rm -rf "$work"
    on input keyevent KEYCODE_HOME
}
trap restore EXIT
trap 'exit 1' INT TERM

on settings put global sysui_demo_allowed 1
demo() { on am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
demo enter
demo clock -e hhmm 1000
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4
demo network -e mobile show -e datatype none -e level 4
demo notifications -e visible false
on cmd statusbar collapse

kinn
was=$(spot "Use Kinn" | cut -d' ' -f3)
if grep -q 'text="Calculator"' "$work/ui.xml"; then echo "Calculator is a hidden app in Kinn; untick it first" >&2; exit 1; fi

use false
calculator
grab before
kinn
use true
calculator
grab after
kinn
row=$(spot "Corner radius")
set -- $row
on input tap "$1" "$2"
sleep 1.5
grab radius

# Calculator's lower third (4:3 of the 1280 px width); the radius page whole, its status bar
# painted over with the page's own colour so no notification icons show.
mkdir -p "$out"
for name in before after; do
    magick "$work/$name.png" -gravity south -crop 1280x960+0+0 +repage -resize 600x450 "$work/$name-small.png"
    cwebp -quiet -q 90 -m 6 "$work/$name-small.png" -o "$out/$name.webp"
done
bar=$(magick "$work/radius.png" -format "%[pixel:p{20,200}]" info:)
magick "$work/radius.png" -fill "$bar" -draw "rectangle 0,0 1280,150" -resize 600x "$work/radius-small.png"
cwebp -quiet -q 90 -m 6 "$work/radius-small.png" -o "$out/radius.webp"
ls -l "$out"
