#!/usr/bin/env bash
# Start ClassLens and expose it on a public https URL from this machine (Cloudflare quick tunnel).
# The app is password-protected; recordings are processed here and deleted after analysis.
# Usage: APP_PASSWORD=<password> ./scripts/share.sh      (stop with Ctrl+C)
set -euo pipefail
: "${APP_PASSWORD:?Set APP_PASSWORD first, e.g. APP_PASSWORD=mypass ./scripts/share.sh}"
cd "$(dirname "$0")/.."
export APP_PASSWORD
docker compose up -d --build
for _ in $(seq 1 60); do curl -s -o /dev/null -u "x:$APP_PASSWORD" localhost:8080/ && break; sleep 2; done
LOG=$(mktemp)
# keep the machine awake while sharing (otherwise the link dies when it suspends)
INHIBIT=""; command -v systemd-inhibit >/dev/null && INHIBIT="systemd-inhibit --what=sleep:idle --who=classlens --why=sharing"
$INHIBIT cloudflared tunnel --url http://127.0.0.1:8080 --no-autoupdate > "$LOG" 2>&1 &
TUN=$!; trap 'kill $TUN 2>/dev/null; rm -f "$LOG"' EXIT
for _ in $(seq 1 60); do URL=$(grep -o 'https://[a-z0-9-]*\.trycloudflare\.com' "$LOG" | head -1 || true); [ -n "${URL:-}" ] && break; sleep 1; done
# A brand-new tunnel hostname takes a few seconds to appear in DNS. Opening it too early gives
# DNS_PROBE_FINISHED_NXDOMAIN, which browsers cache. So wait until it answers, probing through a public
# DNS-over-HTTPS resolver so this check doesn't poison this machine's own DNS cache.
READY=0
for _ in $(seq 1 60); do
  c=$(curl -s -m 8 --doh-url https://1.1.1.1/dns-query -o /dev/null -w "%{http_code}" -u "x:$APP_PASSWORD" "${URL:-http://invalid}/" || true)
  [ "$c" = 200 ] && READY=1 && break; sleep 2
done
[ "$READY" = 1 ] && sleep 5   # let resolvers everywhere catch up
echo; echo "  Share this link:  ${URL:-<tunnel failed, see cloudflared output>}"; echo "  Password:         $APP_PASSWORD"
[ "$READY" = 1 ] || echo "  (The link was not reachable yet - wait a minute before opening it.)"
echo "  The link changes whenever this script restarts. Keep this terminal open."
echo "  If a browser shows DNS_PROBE_FINISHED_NXDOMAIN, wait a minute and open it in a new private window."; echo
wait $TUN
