#!/usr/bin/env bash
# Compiles only what changed since the last full build and writes a runnable server jar in seconds.
#
#   scripts/quick-jar.sh <server-dir> <out.jar>
#
# <server-dir> is a directory where the paperclip jar of the last full build has run once: it holds the
# unpacked server jar (versions/) and all libraries (libraries/). Changed files are found through git in the
# three source trees and in the API (its classes come before the jar of the API on the class path). Use `./gradlew createMojmapPaperclipJar` for anything you publish.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
server="$(cd "$1" && pwd)"; out="$2"
# Java 25: the one that Gradle has downloaded for the full build, unless JAVA_HOME says another
java_home="${JAVA_HOME:-$(ls -d "${GRADLE_USER_HOME:-$HOME/.gradle}"/jdks/eclipse_adoptium-25-*/*/Contents/Home 2>/dev/null | head -1)}"
[ -x "$java_home/bin/javac" ] || { echo "no Java 25 found, set JAVA_HOME"; exit 1; }
base="$(ls "$server"/versions/*/*.jar | head -1)"
cp="$base:$(find "$server/libraries" -name '*.jar' | tr '\n' ':')"
# compile-only, so not among the server's libraries
annotations="$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/org.jetbrains/annotations" -name 'annotations-2*.jar' ! -name '*-sources.jar' | sort | tail -1)"
[ -n "$annotations" ] || { echo "org.jetbrains:annotations is not in the Gradle cache, run a full build once"; exit 1; }
cp="$cp$annotations"
work="$(mktemp -d)"; trap 'rm -rf "$work"' EXIT
list="$work/files"; : > "$list"
mc="$root/weft-server/src/minecraft/java"; ps="$root/paper-server"; api="$root/paper-api"
# The tag "weft-built" in each source tree marks what the last full build contained (see the end of this file).
for tree in "$mc" "$ps" "$api"; do
  { git -C "$tree" -c core.quotepath=off diff --name-only --diff-filter=d weft-built
    git -C "$tree" -c core.quotepath=off ls-files --others --exclude-standard; } | grep '\.java$' | grep -v '/src/test/\|^src/test/' \
    | while read -r f; do printf '"%s/%s"\n' "$tree" "$f"; done >> "$list" || true
done
# javac reads the bounds of Definition<?, ..> from the class file of this one otherwise than from its source, and PaperConfigurations does not compile then (stock Paper's neither).
f="$ps/src/main/java/io/papermc/paper/configuration/mapping/InnerClassFieldDiscoverer.java"; grep -qF "$f" "$list" || printf '"%s"\n' "$f" >> "$list"
find "$root/weft-server/src/main/java" -name '*.java' | while read -r f; do printf '"%s"\n' "$f"; done >> "$list"
mkdir "$work/classes"
if ! "$java_home/bin/javac" -proc:none -nowarn -encoding UTF-8 --release 25 -parameters -g -Xlint:none -Xmaxerrs 50 \
  -cp "$cp" -d "$work/classes" "@$list" > "$work/log" 2>&1; then
  grep -v '^Note:' "$work/log"; echo "compile failed"; exit 1
fi
cp "$base" "$out.tmp"
cp -R "$root/weft-server/src/main/resources/." "$work/classes/"
"$java_home/bin/jar" uf "$out.tmp" -C "$work/classes" .
mv "$out.tmp" "$out"
echo "$(grep -c . "$list") files compiled into $out"
# After a full build, move the tags:  git -C weft-server/src/minecraft/java tag -f weft-built; git -C paper-server tag -f weft-built; git -C paper-api tag -f weft-built
