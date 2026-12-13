#!/usr/bin/env bash
set -euo pipefail
umask 077
export LC_ALL=C

host=${RENDER_EXTERNAL_HOSTNAME:?Render must supply the public preview hostname}
port=${PORT:-10000}
label='[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?'
if [[ ${#host} -gt 253 || ! $host =~ ^${label}(\.${label})+$ ]]; then
    echo "Invalid public preview hostname." >&2
    exit 1
fi
if [[ ! $port =~ ^[0-9]{1,5}$ ]] || (( 10#$port < 1024 || 10#$port > 65535 || 10#$port == 8080 )); then
    echo "Invalid gateway port." >&2
    exit 1
fi

# Render can supply credentials as environment variables or mounted secret files.
if [[ -z ${NUTQ_PREVIEW_PASSWORD:-} && -r /etc/secrets/nutq-preview-password ]]; then
    NUTQ_PREVIEW_PASSWORD=$(< /etc/secrets/nutq-preview-password)
fi
if [[ -z ${NUTQ_CLE_SERVEUR:-} && -r /etc/secrets/nutq-engine-key ]]; then
    NUTQ_CLE_SERVEUR=$(< /etc/secrets/nutq-engine-key)
fi
password=${NUTQ_PREVIEW_PASSWORD:?Set NUTQ_PREVIEW_PASSWORD for the private test site}
unset NUTQ_PREVIEW_PASSWORD
if [[ $password == *$'\n'* || $password == *$'\r'* || ${#password} -gt 72 ]]; then
    echo "The preview password must be one line of at most 72 bytes." >&2
    exit 1
fi

# The hosted test requires the real speech engine, including after a restart.
engine_url=${NUTQ_PREVIEW_ENGINE_URL:?Set the external HTTPS speech engine URL}
engine_key=${NUTQ_CLE_SERVEUR:?Set the matching Nutq engine key}
unset NUTQ_PREVIEW_ENGINE_URL NUTQ_CLE_SERVEUR
https_url="^https://${label}(\.${label})+(:[0-9]{1,5})?(/[A-Za-z0-9_./~-]*)?$"
if [[ ! $engine_url =~ $https_url || $engine_key == *$'\r'* || $engine_key == *$'\n'* ]]; then
    echo "Invalid HTTPS speech engine URL or server key." >&2
    exit 1
fi

runtime=$(mktemp -d /tmp/nutq-session.XXXXXXXX)
children=()
cleanup() {
    if (( ${#children[@]} )); then
        kill "${children[@]}" 2>/dev/null || true
        wait "${children[@]}" 2>/dev/null || true
    fi
    rm -rf -- "$runtime"
}
trap cleanup EXIT
trap 'exit 143' TERM
trap 'exit 130' INT

printf '%s\n' "$password" | htpasswd -ciB "$runtime/htpasswd" tester
unset password
mv -fT "$runtime/htpasswd" /tmp/nutq-preview.htpasswd
sed -e "s/__PREVIEW_HOST__/$host/g" -e "s/__PREVIEW_PORT__/$port/g" \
    /opt/nutq/nginx.conf > "$runtime/nginx.conf"

# Start with a fresh H2 database and a private directory for synthetic test
# media. The web application inherits no SMTP, SMS or deployment credentials.
cd "$runtime"
clean_env=(env -i "HOME=$HOME" "PATH=$PATH" LANG=C.UTF-8)
"${clean_env[@]}" "NUTQ_CLE_SERVEUR=$engine_key" \
    java -Xms32m -Xmx192m -Xss512k -XX:+UseSerialGC -XX:ActiveProcessorCount=1 \
    -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=24m -jar /opt/nutq/nutq.jar \
    --server.address=127.0.0.1 --server.port=8080 \
    --server.tomcat.threads.max=16 --server.tomcat.threads.min-spare=2 \
    --server.servlet.session.cookie.secure=true --server.forward-headers-strategy=none \
    --spring.datasource.url=jdbc:h2:mem:nutqpreview \
    --nutq.demo.comptes-actifs=true --nutq.mfa.active=false \
    --nutq.verification.active=true --nutq.verification.demo=false --nutq.apercu.temporaire=true \
    --nutq.moteur.actif=true "--nutq.ai.engine.url=${engine_url%/}" &
children+=("$!")
unset engine_key

"${clean_env[@]}" nginx -c "$runtime/nginx.conf" -g 'daemon off;' &
children+=("$!")
wait -n "${children[@]}"
# Treat any stopped component as a failed container so both can restart.
exit 1
