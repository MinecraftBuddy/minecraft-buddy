#!/bin/bash
# What the image takes of the Gradle build: the buddy's jars for one Minecraft version (not the -sources jars) and the
# version, in build/image/ (the Dockerfile copies that folder to /opt/buddy). Used by docker/build.sh and the workflow.
# The autopilot's jar, the one build.gradle compiles against (autopilotJar), goes into build/image/autopilot/ with its
# licences and NOTICE: the image is a copy of it, so the LGPL-3.0 travels with it.
set -euo pipefail
cd "$(dirname "$0")/.."
MC=${1:-26.3}
v=$(grep '^version=' gradle.properties | cut -d= -f2)
rm -rf build/image && mkdir -p build/image/jars
for j in build/libs/minecraft-buddy-"$v"+mc"$MC".jar modules/*/build/libs/minecraft-buddy-*-"$v"+mc"$MC".jar; do
  [ -f "$j" ] || { echo "missing $j: build first"; exit 1; }
  cp "$j" build/image/jars/
done
ap=$(sed -n "s/^def autopilotJar = file('\(.*\)')$/\1/p" build.gradle)
[ -n "$ap" ] || { echo "build.gradle names no autopilotJar"; exit 1; }
apmc=$(grep '^minecraft_version=' autopilot/gradle.properties | cut -d= -f2)
if [ "$apmc" = "$MC" ]; then
  [ -f "$ap" ] || { echo "missing $ap: build first"; exit 1; }
  mkdir -p build/image/autopilot
  cp "$ap" autopilot/LICENSE autopilot/COPYING autopilot/NOTICE autopilot/LICENSE-* build/image/autopilot/
else
  # a jar for another Minecraft would stop the game from starting
  echo "the autopilot is for Minecraft $apmc, not $MC: the image goes without it"
fi
echo "$v" > build/image/VERSION
ls build/image/jars build/image/autopilot 2>/dev/null || true
