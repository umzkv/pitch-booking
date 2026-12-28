#!/bin/sh
# Creates .env with random secrets. Never overwrites an existing file.
set -eu
cd "$(dirname "$0")/.."

if [ -e .env ]; then
    echo ".env already exists, leaving it unchanged"
    exit 0
fi

umask 077
while IFS= read -r line; do
    case "$line" in
        DB_PASSWORD=|JWT_SECRET=|ADMIN_PASSWORD=|RABBITMQ_PASSWORD=)
            echo "$line$(openssl rand -hex 32)" ;;
        *)
            echo "$line" ;;
    esac
done < .env.example > .env
echo ".env created"
