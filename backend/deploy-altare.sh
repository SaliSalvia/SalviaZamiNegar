#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

COMPOSE_FILE="docker-compose.altare.yml"
ENV_FILE=".env.altare"
TEMPLATE_FILE="altare.env.example"

MODE="${1:---quick}"

usage() {
  cat <<'EOF'
استفاده:
  ./deploy-altare.sh --quick   راه‌اندازی سریع با تونل موقت Cloudflare (بدون نیاز به دامنه)
  ./deploy-altare.sh --named   راه‌اندازی دائمی با دامنه شخصی و TUNNEL_TOKEN
  ./deploy-altare.sh --backup  پشتیبان‌گیری امن از دیتابیس SQLite داخل پوشه backups/
  ./deploy-altare.sh --logs    نمایش لاگ زنده سرویس‌ها
  ./deploy-altare.sh --stop    توقف سرویس‌ها (بدون حذف دیتابیس پایدار)
EOF
}

require_docker() {
  if ! command -v docker >/dev/null 2>&1; then
    echo "خطا: Docker نصب نیست. لطفاً ابتدا Docker را روی ساندباکس Altare نصب کنید." >&2
    exit 1
  fi
  if ! docker compose version >/dev/null 2>&1; then
    echo "خطا: افزونه docker compose در دسترس نیست." >&2
    exit 1
  fi
}

generate_token() {
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -hex 24
  elif command -v python3 >/dev/null 2>&1; then
    python3 -c 'import secrets; print(secrets.token_hex(24))'
  else
    echo "خطا: openssl یا python3 برای تولید توکن امن یافت نشد." >&2
    exit 1
  fi
}

get_env_value() {
  local key="$1"
  local line
  line="$(grep -E "^${key}=" "$ENV_FILE" | tail -n 1 || true)"
  printf '%s' "${line#${key}=}"
}

set_env_value() {
  local key="$1"
  local value="$2"
  local tmp
  tmp="$(mktemp)"
  ENV_KEY="$key" ENV_VAL="$value" awk '
    BEGIN { k = ENVIRON["ENV_KEY"]; v = ENVIRON["ENV_VAL"]; found = 0 }
    index($0, k "=") == 1 { print k "=" v; found = 1; next }
    { print }
    END { if (!found) print k "=" v }
  ' "$ENV_FILE" > "$tmp"
  mv "$tmp" "$ENV_FILE"
  chmod 600 "$ENV_FILE"
}

ensure_env_file() {
  if [ ! -f "$ENV_FILE" ]; then
    cp "$TEMPLATE_FILE" "$ENV_FILE"
    chmod 600 "$ENV_FILE"
    echo "فایل $ENV_FILE از روی نمونه ساخته شد."
  fi
  chmod 600 "$ENV_FILE"

  local token
  token="$(get_env_value "API_BEARER_TOKEN")"
  if [ -z "$token" ]; then
    token="$(generate_token)"
    set_env_value "API_BEARER_TOKEN" "$token"
    echo "توکن امن API_BEARER_TOKEN به‌صورت خودکار تولید شد."
  fi
}

dc() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

case "$MODE" in
  -h|--help)
    usage
    exit 0
    ;;
  --stop)
    require_docker
    dc --profile quick --profile named down
    echo "سرویس‌ها متوقف شدند؛ دیتابیس پایدار داخل Volume حفظ شده است."
    exit 0
    ;;
  --logs)
    require_docker
    dc --profile quick --profile named logs -f --tail=80
    exit 0
    ;;
  --backup)
    require_docker
    mkdir -p backups
    STAMP="$(date -u +%Y%m%d_%H%M%S)"
    DEST="backups/zeminegar_${STAMP}.db"
    docker exec zeminegar-backend python -c \
      "import sqlite3; s=sqlite3.connect('/data/zeminegar.db'); d=sqlite3.connect('/tmp/backup.db'); s.backup(d); d.close(); s.close()"
    docker cp zeminegar-backend:/tmp/backup.db "$DEST"
    docker exec zeminegar-backend rm -f /tmp/backup.db
    chmod 600 "$DEST"
    echo "نسخه پشتیبان امن ذخیره شد: $DEST"
    exit 0
    ;;
  --quick|--named)
    ;;
  *)
    echo "گزینه نامعتبر: $MODE" >&2
    usage
    exit 1
    ;;
esac

require_docker
ensure_env_file

PROFILE="quick"
if [ "$MODE" = "--named" ]; then
  PROFILE="named"
  EXISTING_TUNNEL_TOKEN="$(get_env_value "TUNNEL_TOKEN")"
  if [ -z "$EXISTING_TUNNEL_TOKEN" ]; then
    read -r -s -p "مقدار TUNNEL_TOKEN کلودفلر را وارد کنید (نمایش داده نمی‌شود): " INPUT_TOKEN
    echo ""
    if [ -z "$INPUT_TOKEN" ]; then
      echo "خطا: TUNNEL_TOKEN برای حالت --named الزامی است." >&2
      exit 1
    fi
    set_env_value "TUNNEL_TOKEN" "$INPUT_TOKEN"
  fi
fi

# فقط پروفایل انتخاب‌شده فعال باشد تا دو تونل هم‌زمان اجرا نشوند
if [ "$PROFILE" = "quick" ]; then
  dc --profile named stop tunnel-named >/dev/null 2>&1 || true
else
  dc --profile quick stop tunnel-quick >/dev/null 2>&1 || true
fi

echo "در حال ساخت و اجرای سرویس زمین‌نگار میراث (حالت: $PROFILE)..."
dc --profile "$PROFILE" up -d --build

echo "در حال انتظار برای آماده شدن /health ..."
for _ in $(seq 1 30); do
  STATUS="$(docker inspect -f '{{.State.Health.Status}}' zeminegar-backend 2>/dev/null || true)"
  if [ "$STATUS" = "healthy" ]; then
    break
  fi
  sleep 2
done

STATUS="$(docker inspect -f '{{.State.Health.Status}}' zeminegar-backend 2>/dev/null || true)"
if [ "$STATUS" != "healthy" ]; then
  echo "هشدار: سرویس هنوز healthy نشده است (وضعیت: ${STATUS:-unknown}). لاگ را با ./deploy-altare.sh --logs بررسی کنید." >&2
  exit 1
fi

TOKEN_VAL="$(get_env_value "API_BEARER_TOKEN")"

echo ""
echo "=========================================================="
echo "  بک‌اند زمین‌نگار میراث با موفقیت روی Altare اجرا شد!"
echo "=========================================================="
if [ "$PROFILE" = "quick" ]; then
  QUICK_URL=""
  for _ in $(seq 1 18); do
    QUICK_URL="$(dc --profile quick logs tunnel-quick 2>&1 | grep -Eo 'https://[a-z0-9-]+\.trycloudflare\.com' | tail -n 1 || true)"
    if [ -n "$QUICK_URL" ]; then
      break
    fi
    sleep 2
  done
  if [ -n "$QUICK_URL" ]; then
    echo "آدرس HTTPS (تونل سریع Cloudflare):"
    echo "  $QUICK_URL"
  else
    echo "آدرس trycloudflare هنوز در لاگ ظاهر نشده است؛ چند ثانیه دیگر اجرا کنید:"
    echo "  docker compose --env-file .env.altare -f docker-compose.altare.yml --profile quick logs tunnel-quick"
  fi
  echo ""
  echo "توجه: آدرس تونل سریع ممکن است با ری‌استارت کانتینر تغییر کند."
  echo "برای آدرس دائمی، پس از گرفتن دامنه از دستور ./deploy-altare.sh --named استفاده کنید."
else
  echo "تونل دائمی Cloudflare فعال است؛ از دامنه HTTPS تنظیم‌شده در داشبورد Cloudflare استفاده کنید."
fi
echo ""
echo "توکن Bearer (در اپلیکیشن اندروید -> تنظیمات سرور وارد کنید):"
echo "  $TOKEN_VAL"
echo "=========================================================="
