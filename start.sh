#!/bin/sh
set -e

# Auto-wire PostgreSQL JDBC URL for Render Blueprint (DB_HOST/DB_PORT/DB_NAME) or DATABASE_URL
if [ -z "$SPRING_DATASOURCE_URL" ]; then
  if [ -n "$DB_HOST" ]; then
    export SPRING_DATASOURCE_URL="jdbc:postgresql://${DB_HOST}:${DB_PORT:-5432}/${DB_NAME:-ashasaathi}"
    export SPRING_DATASOURCE_DRIVER_CLASS_NAME="org.postgresql.Driver"
    echo "[start] Configured PostgreSQL datasource via DB_HOST=${DB_HOST}:${DB_PORT:-5432}/${DB_NAME:-ashasaathi}"
  elif [ -n "$DATABASE_URL" ]; then
    stripped="${DATABASE_URL#*://}"
    creds="${stripped%%@*}"
    hostpath="${stripped#*@}"
    export SPRING_DATASOURCE_USERNAME="${creds%%:*}"
    export SPRING_DATASOURCE_PASSWORD="${creds#*:}"
    export SPRING_DATASOURCE_URL="jdbc:postgresql://${hostpath}"
    export SPRING_DATASOURCE_DRIVER_CLASS_NAME="org.postgresql.Driver"
    echo "[start] Configured PostgreSQL datasource from DATABASE_URL"
  else
    echo "[start] No PostgreSQL env detected; falling back to local persistent H2 file DB"
  fi
fi

KEY_STATUS="no"
if [ -n "$SARVAM_API_KEY" ]; then KEY_STATUS="yes"; fi
echo "[start] Starting ASHA Saathi on port ${PORT:-8080} (SARVAM_API_KEY set: ${KEY_STATUS})"
exec java -Dserver.port="${PORT:-8080}" -jar /app/app.jar
