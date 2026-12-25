#!/bin/sh
# Starts the app from its Linux package and checks that it opens its books.
#   check-deb.sh <the .deb>
set -eu

work=$(mktemp -d)
app=""
trap '[ -z "$app" ] || kill "$app" 2>/dev/null || true' EXIT

dpkg-deb -x "$1" "$work/root"
bin=$work/root/opt/moneylog/bin/moneylog
[ -x "$bin" ] || { echo "no launcher in the package" >&2; find "$work/root" -maxdepth 5 >&2; exit 1; }

# No graphics card here: draw without one.
SKIKO_RENDER_API=SOFTWARE xvfb-run -a "$bin" --data "$work/data" > "$work/log" 2>&1 &
app=$!
i=0
while [ ! -s "$work/data/moneylog.db" ]; do
    i=$((i + 1))
    if [ "$i" -gt 60 ] || ! kill -0 "$app" 2>/dev/null; then
        cat "$work/log" >&2
        echo "the app did not open its database" >&2
        exit 1
    fi
    sleep 1
done
# It has to stay up, not only to start.
sleep 5
kill -0 "$app" || { cat "$work/log" >&2; exit 1; }
if grep -i "exception" "$work/log"; then exit 1; fi
echo "started from the package after $i s"
