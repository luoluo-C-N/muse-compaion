#!/usr/bin/env bash
# 邪王真眼陪看接收服务自愈检查
# 背景：VM 重启/替换后 /etc/systemd/system 里的 muse-companion.service 会丢失，
# 导致 example.com/companion 返回 502。本脚本负责把 unit 装回去并拉起服务。
# 只动 muse-companion 本身，不碰 Tunnel / DNS / 导航页。
#
# 挂接方式（任选其一，推荐 systemd timer，与现有 home-assistant-ensure 同款）：
#   1) systemd timer：写 muse-companion-ensure.service(oneshot, ExecStart=本脚本)
#      + muse-companion-ensure.timer(OnBootSec=30s, OnUnitInactiveSec=1min)，
#      放到 /etc/systemd/system 后 systemctl enable --now muse-companion-ensure.timer
#   2) 或在 VM 恢复流程（如 nav-project/runtime 的恢复脚本）末尾调用本脚本。
# 需要 root 权限安装 unit；无 root 时仅做健康检查并报错退出。
set -u

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
UNIT_SRC="$ROOT/runtime/systemd/muse-companion.service"
UNIT_DST="/etc/systemd/system/muse-companion.service"
HEALTH="http://127.0.0.1:3101/health"

log() { echo "[ensure-companion] $*"; }

health_ok() { curl -fsS -m 5 "$HEALTH" >/dev/null 2>&1; }

if health_ok; then
  log "健康检查正常，什么都不用做"
  exit 0
fi

log "健康检查失败，开始自愈"

if [ ! -f "$UNIT_DST" ]; then
  if [ -f "$UNIT_SRC" ]; then
    log "unit 不存在，从 $UNIT_SRC 安装"
    if ! sudo cp "$UNIT_SRC" "$UNIT_DST"; then
      log "安装 unit 失败（需要 root）"
      exit 1
    fi
    sudo systemctl daemon-reload
  else
    log "找不到 unit 源文件 $UNIT_SRC"
    exit 1
  fi
fi

sudo systemctl enable muse-companion >/dev/null 2>&1 || true
sudo systemctl restart muse-companion

for i in 1 2 3 4 5 6 7 8 9 10; do
  sleep 1
  if health_ok; then
    log "服务已恢复，健康检查正常"
    exit 0
  fi
done

log "重启后健康检查仍失败，请看 journalctl -u muse-companion"
exit 1
