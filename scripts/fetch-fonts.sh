#!/usr/bin/env bash
# Fetch the 8 bundled font TTFs from Google Fonts (fonts.gstatic.com).
# Font binaries are not committed (text-only repo); run this once after clone,
# CI runs it before every build.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/src/main/res/font
base="https://fonts.gstatic.com/s"
fetch() { curl -fsSL --retry 3 -o "app/src/main/res/font/$1" "$2"; echo "fetched $1"; }
fetch hanken_regular.ttf  "$base/hankengrotesk/v12/ieVq2YZDLWuGJpnzaiwFXS9tYvBRzyFLlZg_f_Ncs2Za4Q.ttf"
fetch hanken_medium.ttf   "$base/hankengrotesk/v12/ieVq2YZDLWuGJpnzaiwFXS9tYvBRzyFLlZg_f_NcgWZa4Q.ttf"
fetch hanken_semibold.ttf "$base/hankengrotesk/v12/ieVq2YZDLWuGJpnzaiwFXS9tYvBRzyFLlZg_f_NcbWFa4Q.ttf"
fetch hanken_bold.ttf     "$base/hankengrotesk/v12/ieVq2YZDLWuGJpnzaiwFXS9tYvBRzyFLlZg_f_NcVGFa4Q.ttf"
fetch outfit_semibold.ttf "$base/outfit/v15/QGYyz_MVcBeNP4NjuGObqx1XmO1I4e6yC4E.ttf"
fetch outfit_bold.ttf     "$base/outfit/v15/QGYyz_MVcBeNP4NjuGObqx1XmO1I4deyC4E.ttf"
fetch redhatmono_medium.ttf "$base/redhatmono/v16/jVyY7nDnA2uf2zVvFAhhzEs-VMSjJpBTfgjwQW_I-7E.ttf"
fetch redhatmono_bold.ttf   "$base/redhatmono/v16/jVyY7nDnA2uf2zVvFAhhzEs-VMSjJpBTfgjwQbrP-7E.ttf"
ls -l app/src/main/res/font/
