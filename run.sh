#!/bin/sh
# Starts scrcpy GUI from this folder through the Maven Wrapper (Linux).
# Needs JDK 21 or newer. It installs nothing and never uses sudo: it only checks and prints instructions.

# Work from this script's own folder, wherever it is started from (the quotes keep spaces in paths intact).
cd "$(dirname "$0")" || exit 1

if [ "$(uname -s)" != "Linux" ]; then
  echo "This launcher only supports Linux. On Windows, use run.bat. Other systems are not supported."
  exit 1
fi

# Find javac the way the Maven Wrapper finds Java: JAVA_HOME first, then PATH.
# javac, not java: a JRE alone can't compile the app.
if [ -n "$JAVA_HOME" ]; then
  JAVAC="$JAVA_HOME/bin/javac"
else
  JAVAC=$(command -v javac 2>/dev/null)
fi

install_help() {
  echo "Install JDK 21 or newer (a JDK, not only a JRE), then run this again. See README.md for details."
  echo "  Debian 13 / Ubuntu 22.04 or newer: sudo apt install openjdk-21-jdk"
  echo "  Fedora 43: sudo dnf install java-21-openjdk-devel"
  echo "  Fedora 44 or newer: sudo dnf install java-25-openjdk-devel"
  echo "  Arch: sudo pacman -S jdk21-openjdk"
  echo "  Other: https://adoptium.net"
}

if [ -z "$JAVAC" ] || [ ! -x "$JAVAC" ]; then
  if [ -n "$JAVA_HOME" ]; then
    echo "No javac in JAVA_HOME ($JAVA_HOME). It must point to a JDK 21 or newer."
  else
    echo "No Java compiler (javac) found on PATH."
  fi
  install_help
  exit 1
fi

# "javac 21.0.5" gives 21; the old style "javac 1.8.0_402" gives 1, which is too old as well.
FOUND=$("$JAVAC" -version 2>&1 | head -n 1)
MAJOR=$(echo "$FOUND" | sed -n 's/^javac \([0-9][0-9]*\).*/\1/p')
if [ -z "$MAJOR" ] || [ "$MAJOR" -lt 21 ]; then
  echo "Found \"$FOUND\" ($JAVAC), but JDK 21 or newer is needed."
  install_help
  exit 1
fi

echo
echo "  scrcpy GUI is starting. Please wait and don't start it again: the app window opens by itself."
echo "  Keep this terminal open while you use the app. Closing it can close the app too."
echo
if [ ! -d target/classes ]; then
  echo "First start: downloading Maven and the app's libraries. This needs internet and can take a few minutes."
fi

# The java of the same JDK as javac: on PATH they can be different versions.
JAVA="$(dirname "$(readlink -f "$JAVAC")")/java"
[ -x "$JAVA" ] || JAVA=java
# Launcher.java runs the Maven Wrapper and draws the progress; its exit code becomes this script's exit code.
exec "$JAVA" launcher/Launcher.java
