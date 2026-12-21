#!/usr/bin/env node
// ด่านก่อนสั่งสร้าง APK (Klui สั่ง 21 ธ.ค. 2569 "Should this be in the hook?" ตอบ Yes)
// PreToolUse ของ Bash: ถ้าคำสั่งกำลังจะสั่ง workflow Build APK (gh workflow run หรือ gh api .../dispatches)
// ให้รัน ci/guard.sh ก่อน ไม่ผ่านก็ปิดทาง (exit 2) และบอก AI ว่าขาดอะไร
// ตัวเดียวกันนี้รันซ้ำใน CI (ขั้นแรกของ build.yml) ถ้าห้องข้ามด่านนี้ CI ก็ยังหยุด
'use strict';
const { spawnSync } = require('child_process');
const path = require('path');

let raw = '';
process.stdin.on('data', d => { raw += d; });
process.stdin.on('end', () => {
  let cmd = '';
  try { cmd = String((JSON.parse(raw).tool_input || {}).command || ''); } catch (e) { process.exit(0); }
  const dispatch = /gh\s+workflow\s+run\b/.test(cmd) || /gh\s+api\b[^\n]*\/dispatches\b/.test(cmd);
  if (!dispatch || /guard\.sh/.test(cmd)) process.exit(0);
  const root = process.env.CLAUDE_PROJECT_DIR || process.cwd();
  const r = spawnSync('bash', [path.join(root, 'ci', 'guard.sh')], { cwd: root, encoding: 'utf8' });
  if (r.status === 0) process.exit(0);
  process.stderr.write('ไม่สั่งสร้าง APK: ด่าน ci/guard.sh ไม่ผ่าน (กิ่งไม่มีตัวหลักล่าสุด หรือฟีเจอร์ใน ci/must-keep.txt หาย)\n'
    + (r.stdout || '') + (r.stderr || '')
    + '\nรวม origin/main เข้ากิ่งนี้ก่อน หรือคืนฟีเจอร์ที่หาย แล้วลองใหม่ ห้ามแก้ must-keep.txt เพื่อให้ผ่านโดยไม่มี OK ของ Klui\n');
  process.exit(2);
});
