#!/usr/bin/env bash
# Generates a local root CA + server certificate for the kanban LAN setup.
# Browsers only expose Web Crypto (needed by keycloak-js PKCE) on HTTPS or
# localhost, so serving the app/keycloak over plain HTTP on a LAN IP breaks
# login. The CA cert is copied to frontend/static/ca.crt (served at
# http://<host>:4174/ca.crt) so phones/browsers can install and trust it.
#
# Usage: deploy/generate-certs.sh [LAN_IP]   (default: auto-detected LAN
# IP, falling back to 127.0.0.1 -- so a fresh setup needs no arguments)
set -euo pipefail

IP="${1:-$(hostname -I 2>/dev/null | awk '{print $1}')}"
IP="${IP:-127.0.0.1}"
DIR="$(cd "$(dirname "$0")" && pwd)/certs"
mkdir -p "$DIR"

if [[ -f "$DIR/server.crt" && -f "$DIR/ca.crt" ]]; then
    echo "Certificates already exist in $DIR (delete them to regenerate)."
else
    openssl req -x509 -newkey rsa:2048 -nodes -days 3650 \
        -keyout "$DIR/ca.key" -out "$DIR/ca.crt" \
        -subj "/CN=Johns Kanban Local CA" \
        -addext "basicConstraints=critical,CA:TRUE" \
        -addext "keyUsage=critical,keyCertSign,cRLSign"

    cat > "$DIR/server.ext" <<EXT
subjectAltName=IP:${IP},IP:127.0.0.1,DNS:localhost,DNS:kanban.local
basicConstraints=CA:FALSE
keyUsage=digitalSignature,keyEncipherment
extendedKeyUsage=serverAuth
EXT
    openssl req -newkey rsa:2048 -nodes \
        -keyout "$DIR/server.key" -out "$DIR/server.csr" \
        -subj "/CN=${IP}"
    openssl x509 -req -in "$DIR/server.csr" -days 825 \
        -CA "$DIR/ca.crt" -CAkey "$DIR/ca.key" -CAcreateserial \
        -out "$DIR/server.crt" -extfile "$DIR/server.ext"
    rm -f "$DIR/server.csr" "$DIR/server.ext" "$DIR/ca.srl"
    echo "Generated CA + server certificate for ${IP} in $DIR"
fi

cp "$DIR/ca.crt" "$(dirname "$0")/../frontend/static/ca.crt"
echo "CA certificate copied to frontend/static/ca.crt"
echo "Install it on your phone/browser, then open https://${IP}:4173"
