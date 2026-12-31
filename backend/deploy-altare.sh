#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

COMPOSE_FILE="docker-compose.altare.yml"
ENV_FILE=".env.altare"
TEMPLATE_FILE="altare.env.example"
BACKUP_DIR="backups"
BACKUP_KEEP=7
INSAR_LOCAL_REL="insar/iran_subsidence_2014_2020.tif"
INSAR_LOCAL_PATH="/data/${INSAR_LOCAL_REL}"

MODE="--quick"
AUTO_INSTALL_DEPS=1

for arg in "$@"; do
  case "$arg" in
    --no-install-deps) AUTO_INSTALL_DEPS=0 ;;
    *) MODE="$arg" ;;
  esac
done

SUDO=""
if [ "$(id -u 2>/dev/null || echo 1)" -ne 0 ] && command -v sudo >/dev/null 2>&1; then
  SUDO="sudo"
fi

DOCKER_BIN=(docker)

usage() {
  cat <<'EOF'
استفاده (راه‌اندازی خودکار بک‌اند زمین‌نگار میراث):
  ./deploy-altare.sh                     راه‌اندازی کامل خودکار با تونل سریع Cloudflare (پیش‌فرض)
  ./deploy-altare.sh --quick             همان حالت سریع (بدون نیاز به دامنه یا حساب Cloudflare)
  ./deploy-altare.sh --named             راه‌اندازی دائمی با دامنه شخصی و TUNNEL_TOKEN
  ./deploy-altare.sh --update            پشتیبان‌گیری، دریافت آخرین نسخه (اگر git باشد)، بازسازی و تست
  ./deploy-altare.sh --status            گزارش زنده سلامت، پروفایل دقت، منابع و دسترس‌پذیری STAC/InSAR
  ./deploy-altare.sh --env               نمایش مجدد آدرس HTTPS، توکن و لینک اتصال سریع اپلیکیشن
  ./deploy-altare.sh --cache-insar       دانلود فایل InSAR ایران روی دیسک سرور برای خواندن فوق‌سریع
  ./deploy-altare.sh --backup            پشتیبان‌گیری امن از دیتابیس SQLite (حفظ ۷ نسخه آخر)
  ./deploy-altare.sh --enable-auto-backup فعال‌سازی پشتیبان‌گیری خودکار روزانه (cron)
  ./deploy-altare.sh --logs              نمایش لاگ زنده سرویس‌ها
  ./deploy-altare.sh --stop              توقف سرویس‌ها (بدون حذف دیتابیس یا کش InSAR)

گزینه کمکی:
  --no-install-deps                      عدم نصب خودکار Docker در صورت نبودن
EOF
}

run_priv() {
  if [ -n "$SUDO" ]; then
    "$SUDO" "$@"
  else
    "$@"
  fi
}

install_docker_if_needed() {
  if command -v docker >/dev/null 2>&1; then
    if ! docker info >/dev/null 2>&1; then
      if [ -n "$SUDO" ] && "$SUDO" docker info >/dev/null 2>&1; then
        DOCKER_BIN=("$SUDO" docker)
      elif command -v systemctl >/dev/null 2>&1; then
        run_priv systemctl enable --now docker >/dev/null 2>&1 || true
        if ! docker info >/dev/null 2>&1 && [ -n "$SUDO" ] && "$SUDO" docker info >/dev/null 2>&1; then
          DOCKER_BIN=("$SUDO" docker)
        fi
      fi
    fi
  fi

  if command -v docker >/dev/null 2>&1 && "${DOCKER_BIN[@]}" compose version >/dev/null 2>&1; then
    return 0
  fi

  if [ "$AUTO_INSTALL_DEPS" -ne 1 ]; then
    echo "خطا: Docker یا docker compose نصب نیست (--no-install-deps فعال است)." >&2
    exit 1
  fi

  if [ "$(uname -s 2>/dev/null || echo unknown)" != "Linux" ]; then
    echo "خطا: نصب خودکار Docker فقط روی Linux پشتیبانی می‌شود." >&2
    exit 1
  fi

  echo "Docker یا افزونه compose یافت نشد؛ در حال نصب خودکار پیش‌نیازها..."
  if ! command -v curl >/dev/null 2>&1; then
    if command -v apt-get >/dev/null 2>&1; then
      run_priv apt-get update -qq
      run_priv apt-get install -y -qq curl ca-certificates
    else
      echo "خطا: curl برای نصب خودکار Docker در دسترس نیست." >&2
      exit 1
    fi
  fi

  if ! command -v docker >/dev/null 2>&1; then
    local installer
    installer="$(mktemp)"
    curl -fsSL https://get.docker.com -o "$installer"
    run_priv sh "$installer"
    rm -f "$installer"
  fi

  if command -v systemctl >/dev/null 2>&1; then
    run_priv systemctl enable --now docker >/dev/null 2>&1 || true
  fi

  if ! docker info >/dev/null 2>&1 && [ -n "$SUDO" ]; then
    DOCKER_BIN=("$SUDO" docker)
  fi

  if ! "${DOCKER_BIN[@]}" compose version >/dev/null 2>&1; then
    if command -v apt-get >/dev/null 2>&1; then
      run_priv apt-get update -qq
      run_priv apt-get install -y -qq docker-compose-plugin || true
    fi
  fi

  if ! "${DOCKER_BIN[@]}" compose version >/dev/null 2>&1; then
    echo "خطا: افزونه docker compose پس از نصب خودکار در دسترس قرار نگرفت." >&2
    exit 1
  fi
  echo "Docker و docker compose با موفقیت آماده شدند."
}

require_docker() {
  install_docker_if_needed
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

url_encode() {
  local raw="$1"
  if command -v python3 >/dev/null 2>&1; then
    python3 -c 'import sys, urllib.parse; print(urllib.parse.quote(sys.argv[1], safe=""))' "$raw"
  else
    printf '%s' "$raw" | sed -e 's/%/%25/g' -e 's/:/%3A/g' -e 's/\//%2F/g' -e 's/?/%3F/g' -e 's/&/%26/g' -e 's/=/%3D/g'
  fi
}

get_env_value() {
  local key="$1"
  local line
  line="$(grep -E "^${key}=" "$ENV_FILE" 2>/dev/null | tail -n 1 || true)"
  line="${line%$'\r'}"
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

detect_host_ram_mb() {
  if [ -r /proc/meminfo ]; then
    awk '/^MemTotal:/ { printf "%d", $2 / 1024; exit }' /proc/meminfo
  elif command -v free >/dev/null 2>&1; then
    free -m | awk '/^Mem:/ { print $2; exit }'
  else
    echo "4096"
  fi
}

set_if_empty() {
  local key="$1"
  local value="$2"
  local existing
  existing="$(get_env_value "$key")"
  if [ -z "$existing" ]; then
    set_env_value "$key" "$value"
    return 0
  fi
  return 1
}

apply_hardware_profile() {
  local ram_mb profile_name changed=0
  ram_mb="$(detect_host_ram_mb)"
  if ! [[ "$ram_mb" =~ ^[0-9]+$ ]]; then
    ram_mb=4096
  fi

  if [ "$ram_mb" -ge 3000 ]; then
    profile_name="دقت بالا متعادل (رم ${ram_mb}MB — Altare 4 GiB)"
    set_if_empty "BACKEND_MEM_LIMIT" "3072m" && changed=$((changed + 1)) || true
    set_if_empty "BACKEND_MEM_RESERVATION" "512m" && changed=$((changed + 1)) || true
    set_if_empty "S2_GRID_SIZE" "96" && changed=$((changed + 1)) || true
    set_if_empty "INSAR_GRID_SIZE" "64" && changed=$((changed + 1)) || true
    set_if_empty "TARGET_GRID_SIZE" "96" && changed=$((changed + 1)) || true
    set_if_empty "MAX_AOI_WIDTH_METERS" "10000" && changed=$((changed + 1)) || true
    set_if_empty "GDAL_CACHEMAX" "512" && changed=$((changed + 1)) || true
    set_if_empty "OMP_NUM_THREADS" "2" && changed=$((changed + 1)) || true
    set_if_empty "OPENBLAS_NUM_THREADS" "2" && changed=$((changed + 1)) || true
  elif [ "$ram_mb" -ge 1500 ]; then
    profile_name="متعادل (رم ${ram_mb}MB)"
    set_if_empty "BACKEND_MEM_LIMIT" "1280m" && changed=$((changed + 1)) || true
    set_if_empty "BACKEND_MEM_RESERVATION" "384m" && changed=$((changed + 1)) || true
    set_if_empty "S2_GRID_SIZE" "64" && changed=$((changed + 1)) || true
    set_if_empty "INSAR_GRID_SIZE" "48" && changed=$((changed + 1)) || true
    set_if_empty "TARGET_GRID_SIZE" "64" && changed=$((changed + 1)) || true
    set_if_empty "MAX_AOI_WIDTH_METERS" "7500" && changed=$((changed + 1)) || true
    set_if_empty "GDAL_CACHEMAX" "256" && changed=$((changed + 1)) || true
    set_if_empty "OMP_NUM_THREADS" "2" && changed=$((changed + 1)) || true
    set_if_empty "OPENBLAS_NUM_THREADS" "2" && changed=$((changed + 1)) || true
  else
    profile_name="سبک ضد-OOM (رم ${ram_mb}MB)"
    set_if_empty "BACKEND_MEM_LIMIT" "420m" && changed=$((changed + 1)) || true
    set_if_empty "BACKEND_MEM_RESERVATION" "192m" && changed=$((changed + 1)) || true
    set_if_empty "S2_GRID_SIZE" "48" && changed=$((changed + 1)) || true
    set_if_empty "INSAR_GRID_SIZE" "32" && changed=$((changed + 1)) || true
    set_if_empty "TARGET_GRID_SIZE" "64" && changed=$((changed + 1)) || true
    set_if_empty "MAX_AOI_WIDTH_METERS" "5000" && changed=$((changed + 1)) || true
    set_if_empty "GDAL_CACHEMAX" "64" && changed=$((changed + 1)) || true
    set_if_empty "OMP_NUM_THREADS" "1" && changed=$((changed + 1)) || true
    set_if_empty "OPENBLAS_NUM_THREADS" "1" && changed=$((changed + 1)) || true
  fi

  if [ "$changed" -gt 0 ]; then
    echo "پروفایل سخت‌افزاری خودکار اعمال شد: $profile_name"
  fi
}

backfill_default_env_vars() {
  local added=0
  local line key val existing
  while IFS= read -r line || [ -n "$line" ]; do
    line="${line%$'\r'}"
    case "$line" in
      ""|\#*) continue ;;
    esac
    key="${line%%=*}"
    val="${line#*=}"
    if [ -z "$key" ] || [ -z "$val" ]; then
      continue
    fi
    # Never auto-fill secret keys from the template file.
    case "$key" in
      API_BEARER_TOKEN|TUNNEL_TOKEN|GOOGLE_APPLICATION_CREDENTIALS_JSON|AGENTMAIL_*) continue ;;
    esac
    existing="$(get_env_value "$key")"
    if [ -z "$existing" ]; then
      set_env_value "$key" "$val"
      added=$((added + 1))
    fi
  done < "$TEMPLATE_FILE"
  if [ "$added" -gt 0 ]; then
    echo "تعداد $added متغیر پیش‌فرض دقت و کیفیت به‌صورت خودکار در $ENV_FILE تکمیل شد."
  fi
}

ensure_env_file() {
  if [ ! -f "$ENV_FILE" ]; then
    cp "$TEMPLATE_FILE" "$ENV_FILE"
    chmod 600 "$ENV_FILE"
    echo "فایل $ENV_FILE از روی نمونه بهینه ساخته شد."
    # Clear hardware-sized keys once so apply_hardware_profile sets exact host match.
    for k in BACKEND_MEM_LIMIT BACKEND_MEM_RESERVATION S2_GRID_SIZE INSAR_GRID_SIZE TARGET_GRID_SIZE MAX_AOI_WIDTH_METERS GDAL_CACHEMAX OMP_NUM_THREADS OPENBLAS_NUM_THREADS; do
      set_env_value "$k" ""
    done
  fi
  chmod 600 "$ENV_FILE"

  apply_hardware_profile
  backfill_default_env_vars

  local token
  token="$(get_env_value "API_BEARER_TOKEN")"
  if [ -z "$token" ]; then
    token="$(generate_token)"
    set_env_value "API_BEARER_TOKEN" "$token"
    echo "توکن امن API_BEARER_TOKEN به‌صورت خودکار تولید شد."
  fi
}

dc() {
  "${DOCKER_BIN[@]}" compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

extract_quick_url() {
  dc --profile quick logs tunnel-quick 2>&1 \
    | grep -Eo 'https://[a-z0-9-]+\.trycloudflare\.com' \
    | tail -n 1 || true
}

verify_remote_health() {
  local base_url="$1"
  local attempt
  for attempt in $(seq 1 8); do
    if command -v curl >/dev/null 2>&1 && curl -fsS --max-time 8 "${base_url}/health" >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  return 1
}

run_self_checks() {
  echo "در حال بررسی خودکار سرویس و منابع ماهواره‌ای..."
  local health_json stac_url insar_url
  health_json="$("${DOCKER_BIN[@]}" exec zeminegar-backend curl -fsS --max-time 6 http://127.0.0.1:8000/health 2>/dev/null || true)"
  if [ -n "$health_json" ]; then
    echo "  [OK] سلامت محلی سرور: $health_json"
  else
    echo "  [WARN] پاسخ JSON از /health دریافت نشد."
  fi

  stac_url="$(get_env_value "STAC_API_URL")"
  if [ -n "$stac_url" ]; then
    if "${DOCKER_BIN[@]}" exec zeminegar-backend curl -fsS --max-time 8 "$stac_url" >/dev/null 2>&1; then
      echo "  [OK] اتصال به Sentinel-2 STAC برقرار است."
    else
      echo "  [WARN] بررسی اولیه STAC با تأخیر/خطا مواجه شد (ممکن است اینترنت خروجی کند باشد)."
    fi
  fi

  insar_url="$(get_env_value "INSAR_VELOCITY_TIFF_URL")"
  if [ -z "$insar_url" ] || [ "$insar_url" = "none" ]; then
    echo "  [INFO] لایه نشست زمین InSAR غیرفعال است."
  elif [[ "$insar_url" == /* ]] || [[ "$insar_url" == file://* ]]; then
    local local_p="${insar_url#file://}"
    if "${DOCKER_BIN[@]}" exec zeminegar-backend test -s "$local_p" 2>/dev/null; then
      echo "  [OK] فایل محلی InSAR روی دیسک سرور آماده است: $local_p"
    else
      echo "  [WARN] فایل محلی InSAR یافت نشد ($local_p). برای دریافت خودکار: ./deploy-altare.sh --cache-insar"
    fi
  else
    if "${DOCKER_BIN[@]}" exec zeminegar-backend curl -fsIL --max-time 8 "$insar_url" >/dev/null 2>&1; then
      echo "  [OK] منبع راه دور InSAR در دسترس است."
    else
      echo "  [INFO] پاسخ HEAD از منبع راه دور InSAR دریافت نشد؛ در صورت نیاز: ./deploy-altare.sh --cache-insar"
    fi
  fi
}

print_connection_summary() {
  local profile="$1"
  local token_val quick_url pairing_link
  token_val="$(get_env_value "API_BEARER_TOKEN")"

  echo ""
  echo "=========================================================="
  echo "  بک‌اند زمین‌نگار میراث آماده اتصال است!"
  echo "=========================================================="
  if [ "$profile" = "quick" ]; then
    quick_url=""
    for _ in $(seq 1 18); do
      quick_url="$(extract_quick_url)"
      if [ -n "$quick_url" ]; then
        break
      fi
      sleep 2
    done
    if [ -n "$quick_url" ]; then
      echo "آدرس HTTPS (تونل سریع Cloudflare):"
      echo "  $quick_url"
      if verify_remote_health "$quick_url"; then
        echo "وضعیت تونل: [OK] اتصال HTTPS از اینترنت تأیید شد."
      else
        echo "وضعیت تونل: [INFO] تونل تازه ساخته شده؛ ممکن است چند ثانیه طول بکشد."
      fi
      pairing_link="zeminegar://connect?url=$(url_encode "$quick_url")&token=$(url_encode "$token_val")"
      echo ""
      echo "لینک اتصال سریع (کپی کنید و در اپ -> تنظیمات سرور -> جای‌گذاری سریع بزنید):"
      echo "  $pairing_link"
    else
      echo "آدرس trycloudflare هنوز در لاگ ظاهر نشده است؛ چند ثانیه دیگر اجرا کنید:"
      echo "  ./deploy-altare.sh --env"
    fi
    echo ""
    echo "توجه: آدرس تونل سریع ممکن است با ری‌استارت کانتینر تغییر کند."
    echo "برای آدرس دائمی، پس از گرفتن دامنه از ./deploy-altare.sh --named استفاده کنید."
  else
    echo "تونل دائمی Cloudflare فعال است؛ از دامنه HTTPS تنظیم‌شده در داشبورد Cloudflare استفاده کنید."
    echo "فرمت لینک اتصال سریع (دامنه خود را جایگزین YOUR_DOMAIN کنید):"
    echo "  zeminegar://connect?url=https%3A%2F%2FYOUR_DOMAIN&token=$(url_encode "$token_val")"
  fi
  echo ""
  echo "توکن Bearer:"
  echo "  $token_val"
  echo "=========================================================="
}

run_backup() {
  mkdir -p "$BACKUP_DIR"
  local stamp dest
  stamp="$(date -u +%Y%m%d_%H%M%S)"
  dest="${BACKUP_DIR}/zeminegar_${stamp}.db"
  "${DOCKER_BIN[@]}" exec zeminegar-backend python -c \
    "import os, sqlite3; p='/data/zeminegar.db'; os.path.exists(p) or exit(2); s=sqlite3.connect(p); d=sqlite3.connect('/tmp/backup.db'); s.backup(d); d.close(); s.close()"
  "${DOCKER_BIN[@]}" cp zeminegar-backend:/tmp/backup.db "$dest"
  "${DOCKER_BIN[@]}" exec zeminegar-backend rm -f /tmp/backup.db
  chmod 600 "$dest"
  # Retain only the newest BACKUP_KEEP backups to protect the 15 GiB disk.
  ls -1t "${BACKUP_DIR}"/zeminegar_*.db 2>/dev/null | tail -n +"$((BACKUP_KEEP + 1))" | xargs -r rm -f || true
  echo "نسخه پشتیبان امن ذخیره شد: $dest"
}

wait_for_healthy() {
  echo "در حال انتظار برای آماده شدن /health ..."
  local status=""
  for _ in $(seq 1 40); do
    status="$("${DOCKER_BIN[@]}" inspect -f '{{.State.Health.Status}}' zeminegar-backend 2>/dev/null || true)"
    if [ "$status" = "healthy" ]; then
      return 0
    fi
    sleep 2
  done
  echo "هشدار: سرویس هنوز healthy نشده است (وضعیت: ${status:-unknown}). لاگ را با ./deploy-altare.sh --logs بررسی کنید." >&2
  return 1
}

cache_insar_locally() {
  ensure_env_file
  local avail_kb url
  avail_kb="$(df -Pk . | awk 'NR==2 { print $4 }')"
  if [[ "$avail_kb" =~ ^[0-9]+$ ]] && [ "$avail_kb" -lt 2097152 ]; then
    echo "خطا: فضای آزاد دیسک کمتر از ۲ گیگابایت است؛ دریافت محلی InSAR متوقف شد." >&2
    exit 1
  fi
  url="$(get_env_value "INSAR_VELOCITY_TIFF_URL")"
  if [ -z "$url" ] || [ "$url" = "none" ] || [[ "$url" == /* ]] || [[ "$url" == file://* ]]; then
    url="https://zenodo.org/records/10815578/files/Iran_subsidence_rate_2014-2020_Sentinel-1_InSAR_desc_v1.0.0.tif?download=1"
  fi
  echo "در حال دانلود فایل InSAR ایران داخل Volume دائمی سرور..."
  "${DOCKER_BIN[@]}" exec -e INSAR_DL_URL="$url" -e INSAR_DST="$INSAR_LOCAL_PATH" zeminegar-backend python -c "
import os, pathlib, urllib.request, rasterio
dst = pathlib.Path(os.environ['INSAR_DST'])
dst.parent.mkdir(parents=True, exist_ok=True)
tmp = dst.with_suffix('.part')
urllib.request.urlretrieve(os.environ['INSAR_DL_URL'], tmp)
with rasterio.open(tmp) as src:
    assert src.width > 0 and src.height > 0
tmp.replace(dst)
print('Downloaded & verified:', dst, dst.stat().st_size, 'bytes')
"
  set_env_value "INSAR_VELOCITY_TIFF_URL" "$INSAR_LOCAL_PATH"
  echo "مسیر محلی InSAR ثبت شد؛ در حال بازراه‌اندازی سبک سرویس..."
  local active_profile="quick"
  if "${DOCKER_BIN[@]}" ps --format '{{.Names}}' | grep -q '^zeminegar-tunnel-named$'; then
    active_profile="named"
  fi
  dc --profile "$active_profile" up -d backend
  wait_for_healthy
  run_self_checks
}

enable_auto_backup() {
  if ! command -v crontab >/dev/null 2>&1; then
    echo "خطا: ابزار cron روی این محیط نصب نیست." >&2
    exit 1
  fi
  local line="15 3 * * * cd \"$SCRIPT_DIR\" && ./deploy-altare.sh --backup >> \"$SCRIPT_DIR/backups/auto_backup.log\" 2>&1"
  mkdir -p "$BACKUP_DIR"
  local current
  current="$(crontab -l 2>/dev/null || true)"
  if printf '%s\n' "$current" | grep -Fq "deploy-altare.sh --backup"; then
    echo "پشتیبان‌گیری خودکار روزانه از قبل فعال است."
    return 0
  fi
  (printf '%s\n' "$current"; printf '%s\n' "$line") | sed '/^$/N;/^\n$/D' | crontab -
  echo "پشتیبان‌گیری خودکار روزانه ساعت 03:15 UTC فعال شد (نگهداری ۷ نسخه آخر)."
}

case "$MODE" in
  -h|--help)
    usage
    exit 0
    ;;
  --stop)
    require_docker
    dc --profile quick --profile named down
    echo "سرویس‌ها متوقف شدند؛ دیتابیس پایدار و کش InSAR داخل Volume حفظ شده‌اند."
    exit 0
    ;;
  --logs)
    require_docker
    dc --profile quick --profile named logs -f --tail=80
    exit 0
    ;;
  --backup)
    require_docker
    run_backup
    exit 0
    ;;
  --enable-auto-backup)
    enable_auto_backup
    exit 0
    ;;
  --cache-insar)
    require_docker
    cache_insar_locally
    exit 0
    ;;
  --env)
    require_docker
    if [ ! -f "$ENV_FILE" ]; then
      echo "فایل $ENV_FILE هنوز ساخته نشده است؛ ابتدا ./deploy-altare.sh را اجرا کنید." >&2
      exit 1
    fi
    if "${DOCKER_BIN[@]}" ps --format '{{.Names}}' | grep -q '^zeminegar-tunnel-named$'; then
      print_connection_summary "named"
    else
      print_connection_summary "quick"
    fi
    exit 0
    ;;
  --status)
    require_docker
    dc --profile quick --profile named ps
    run_self_checks
    df -h . | tail -n 1 | awk '{ print "  [DISK] فضای کل: "$2" · مصرف‌شده: "$3" · آزاد: "$4" ("$5")" }'
    exit 0
    ;;
  --update)
    require_docker
    ensure_env_file
    if "${DOCKER_BIN[@]}" ps --format '{{.Names}}' | grep -q '^zeminegar-backend$'; then
      run_backup || true
    fi
    if command -v git >/dev/null 2>&1 && git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
      echo "در حال بررسی به‌روزرسانی کد از git..."
      git pull --ff-only || echo "هشدار: git pull انجام نشد؛ با کد محلی ادامه می‌دهیم."
      ensure_env_file
    fi
    if "${DOCKER_BIN[@]}" ps --format '{{.Names}}' | grep -q '^zeminegar-tunnel-named$'; then
      MODE="--named"
    else
      MODE="--quick"
    fi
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
  if [ -z "$EXISTING_TUNNEL_TOKEN" ] && [ -n "${TUNNEL_TOKEN:-}" ]; then
    set_env_value "TUNNEL_TOKEN" "$TUNNEL_TOKEN"
    EXISTING_TUNNEL_TOKEN="$TUNNEL_TOKEN"
    echo "مقدار TUNNEL_TOKEN از متغیر محیطی شل ثبت شد."
  fi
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

wait_for_healthy
run_self_checks
print_connection_summary "$PROFILE"
