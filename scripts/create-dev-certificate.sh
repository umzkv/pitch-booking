#!/bin/sh
# Self-signed certificate for trying the nginx setup on localhost. Use a trusted CA in production.
set -eu
cd "$(dirname "$0")/.."

certs=deploy/nginx/certs
if [ -e "$certs/privkey.pem" ]; then
    echo "$certs already contains a key, leaving it unchanged"
    exit 0
fi

mkdir -p "$certs"
umask 077
openssl req -x509 -newkey rsa:2048 -nodes -days 365 -subj "/CN=localhost" \
    -addext "subjectAltName=DNS:localhost,IP:127.0.0.1" \
    -keyout "$certs/privkey.pem" -out "$certs/fullchain.pem" 2>/dev/null
echo "Certificate created in $certs"
