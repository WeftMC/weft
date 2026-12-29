#!/usr/bin/env bash
# Makes weft-server/src/main/resources/weft/join-classes.txt: the classes that the server first needs when players join.
#
#   scripts/join-classes.sh <log> > weft-server/src/main/resources/weft/join-classes.txt
#
# <log> comes from a server that ran without the list, on which players joined and moved around:
#   java -Dweft.join.classes=false -Xlog:class+init=info:file=<log>:uptime ...
# Without the queues of Netty for older Java (jctools): on Java 25 Netty takes others, and starting them makes the JVM warn of sun.misc.Unsafe.
set -euo pipefail
LC_ALL=C awk -F"'" '/ Initializing / { if ($2 ~ /ClientIntentionPacket/) joined = 1; if (joined) print $2 }' "$1" | tr / . \
  | grep -E '^(net\.minecraft|io\.papermc|org\.(bukkit|spigotmc|apache\.commons)|com\.(destroystokyo|mojang|velocitypowered|google\.common)|ca\.spottedleaf|it\.unimi|io\.netty|net\.kyori|weft)\.' \
  | grep -v 'Lambda\|\$\$\|[+]0x\|\.jctools\.' | LC_ALL=C sort -u
