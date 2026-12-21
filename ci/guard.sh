#!/usr/bin/env bash
# ด่านก่อนสร้าง APK (Klui สั่ง 21 ธ.ค. 2569: "You must not miss any features ... wait for each other")
# 1. กิ่งที่จะสร้างต้องมีตัวหลักล่าสุด (origin/main) อยู่ในประวัติครบ ไม่งั้นงานของห้องอื่นที่รวมไปแล้วอาจหาย
# 2. ทุกบรรทัดใน ci/must-keep.txt ต้องยังเจอในไฟล์ ไม่งั้นฟีเจอร์นั้นหาย
# ใช้ใน CI (.github/workflows/build.yml ก่อนทำอย่างอื่น) และรันมือก่อนส่ง APK ได้: bash ci/guard.sh
# ตั้ง GUARD_SKIP_MAIN=1 เพื่อข้ามข้อ 1 (ใช้ในเทสของด่านเท่านั้น)
set -u
cd "$(dirname "$0")/.."
fail=0

if [ "${GUARD_SKIP_MAIN:-0}" != "1" ]; then
  if ! git fetch --quiet origin main 2>/dev/null; then
    echo "::error::ดึง origin/main ไม่ได้ จึงตรวจไม่ได้ว่ากิ่งนี้มีตัวหลักล่าสุดไหม (ไม่ปล่อยผ่านโดยไม่รู้)"
    fail=1
  elif ! git merge-base --is-ancestor FETCH_HEAD HEAD; then
    missing=$(git log --oneline HEAD..FETCH_HEAD | head -20)
    echo "::error::กิ่งนี้ยังไม่มีตัวหลักล่าสุด ต้องรวม origin/main เข้ากิ่งก่อน แล้วค่อยสร้าง APK ใหม่ สิ่งที่ขาด:"
    echo "$missing"
    fail=1
  else
    echo "ok: กิ่งนี้มี origin/main ล่าสุดครบ"
  fi
fi

count=0
while IFS= read -r line || [ -n "$line" ]; do
  case "$line" in ''|'#'*) continue ;; esac
  name=$(printf '%s' "$line" | awk -F' [|] ' '{print $1}')
  file=$(printf '%s' "$line" | awk -F' [|] ' '{print $2}')
  text=$(printf '%s' "$line" | awk -F' [|] ' '{print $3}')
  if [ -z "$name" ] || [ -z "$file" ] || [ -z "$text" ]; then
    echo "::error::บรรทัดใน ci/must-keep.txt อ่านไม่ได้: $line"
    fail=1; continue
  fi
  count=$((count + 1))
  if [ ! -f "$file" ]; then
    echo "::error::ฟีเจอร์หาย [$name]: ไม่มีไฟล์ $file"
    fail=1
  elif ! grep -qF -- "$text" "$file"; then
    echo "::error::ฟีเจอร์หาย [$name]: ใน $file ไม่เจอ \"$text\""
    fail=1
  fi
done < ci/must-keep.txt

if [ "$fail" -ne 0 ]; then
  echo "ด่านไม่ผ่าน: ไม่สร้าง APK (ตรวจแล้ว $count ฟีเจอร์)"
  exit 1
fi
echo "ด่านผ่าน: ครบทั้ง $count ฟีเจอร์"
