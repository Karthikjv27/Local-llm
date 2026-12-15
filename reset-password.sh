#!/usr/bin/env sh
# Sets a new password for the single local Locie account (forgot-password recovery).
# Run from a terminal on the machine that runs Locie.
set -e
cd "$(dirname "$0")"
JAR=target/locie-0.0.1-SNAPSHOT.jar
if [ ! -f "$JAR" ]; then
  echo "Target jar not found. Building the backend first..."
  ./mvnw -q -DskipTests package
fi
exec java -jar "$JAR" --reset-password
