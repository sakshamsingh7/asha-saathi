#!/bin/sh
set -e

# Auto-wire PostgreSQL JDBC URL for Render Blueprint (DB_HOST/DB_PORT/DB_NAME) or DATABASE_URL
if [ -z "$SPRING_DATASOURCE_URL" ]; then
  if [ -n "$DB_HOST" ]; then
    export SPRING_DATASOURCE_URL="jdbc:postgresql://${DB_HOST}:${DB_PORT:-5432}/${DB_NAME:-ashasaathi}"
    export SPRING_DATASOURCE_DRIVER_CLASS_NAME="org.postgresql.Driver"
  elif [ -n "$DATABASE_URL" ]; then
    # Parse postgres://user:pass@host[:port]/db into Spring JDBC env vars
    stripped="${DATABASE_URL#*://}"
    creds="${stripped%%@*}"
    hostpath="${stripped#*@}"
    export SPRING_DATASOURCE_USERNAME="${creds%%:*}"
    export SPRING_DATASOURCE_PASSWORD="${creds#*:}"
    export SPRING_DATASOURCE_URL="jdbc:postgresql://${hostpath}"
    export SPRING_DATASOURCE_DRIVER_CLASS_NAME="org.postgresql.Driver"
  fi
fi

exec java -Dserver.port="${PORT:-8080}" -jar /app/app.jar
