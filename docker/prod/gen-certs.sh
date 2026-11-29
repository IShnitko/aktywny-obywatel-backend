#!/usr/bin/env bash
# =============================================================================
# Faza 6: generator SAMOPODPISANEGO certyfikatu TLS dla środowiska prod-demo
# (docker/prod/certs/server.crt + server.key). ZMIENNE: CERT_CN (domyślnie localhost),
# CERT_DAYS (domyślnie 365).
#
# UWAGA: w prawdziwej produkcji użyj certyfikatu zaufanego CA (Let's Encrypt /
# certbot) — podmień pliki w docker/prod/certs/ i ZOSTAW ten skrypt wyłącznie
# do demo. Certyfikaty nie trafiają do repo (.gitignore).
# =============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
CERT_DIR="$SCRIPT_DIR/certs"
CN="${CERT_CN:-localhost}"
DAYS="${CERT_DAYS:-365}"

mkdir -p "$CERT_DIR"

if [ -f "$CERT_DIR/server.crt" ] && [ -f "$CERT_DIR/server.key" ]; then
  echo "[gen-certs] Certyfikaty istnieją ($CERT_DIR) — pomijam (usuń je, aby wygenerować ponownie)"
  exit 0
fi

echo "[gen-certs] Generuję samopodpisany certyfikat CN=$CN (wygasa po $DAYS dniach)..."
openssl req -x509 -nodes -newkey rsa:2048 \
  -keyout "$CERT_DIR/server.key" \
  -out "$CERT_DIR/server.crt" \
  -days "$DAYS" \
  -subj "/C=PL/O=Aktywny Obywatel/CN=$CN" \
  -addext "subjectAltName=DNS:$CN,DNS:localhost,IP:127.0.0.1"

# nginx w kontenerze non-root (uid 101) musi umieć odczytać klucz przez bind-mount
chmod 644 "$CERT_DIR/server.crt" "$CERT_DIR/server.key"

echo "[gen-certs] Gotowe: $CERT_DIR/server.crt, $CERT_DIR/server.key"
