#!/usr/bin/env bash
# Setup do servidor ATM10: To The Sky no Codespace (4 vCPU / 15 GB)
# Uso: bash setup-servidor.sh <caminho-do-zip>
set -euo pipefail

ZIP="${1:?uso: setup-servidor.sh <caminho-do-zip>}"
DIR="$HOME/atm10sky"

cd "$DIR"
echo "==> Descompactando o server pack..."
unzip -q -o "$ZIP"
ls -la

echo "==> Aceitando EULA e ajustando server.properties..."
cat > eula.txt <<EOF
eula=true
EOF

# RCON liberado apenas localmente (o operador entra via SSH/túnel do codespace)
if ! grep -q "rcon.port" server.properties 2>/dev/null; then
  cat >> server.properties <<EOF
enable-rcon=true
rcon.port=25575
rcon.password=rustboost-test
online-mode=true
view-distance=8
simulation-distance=6
max-players=5
motd=RustBoost 8GB/600mods - bench
EOF
fi

echo "==> JVM args (heap 10G em VM de 15G, flags G1)..."
cat > user_jvm_args.txt <<EOF
-Xmx10G
-Xms10G
-XX:+UseG1GC
-XX:+ParallelRefProcEnabled
-XX:MaxGCPauseMillis=200
-XX:+UnlockExperimentalVMOptions
-XX:+DisableExplicitGC
-XX:G1NewSizePercent=30
-XX:G1MaxNewSizePercent=40
-XX:G1HeapRegionSize=8M
-XX:G1ReservePercent=20
-XX:G1HeapWastePercent=5
-XX:G1MixedGCCountTarget=4
-XX:InitiatingHeapOccupancyPercent=15
-XX:G1MixedGCLiveThresholdPercent=90
-XX:G1RSetUpdatingPauseTimePercent=5
-XX:SurvivorRatio=32
-XX:+PerfDisableSharedMem
-XX:MaxTenuringThreshold=1
-XX:ReservedCodeCacheSize=512M
-XX:+ExitOnOutOfMemoryError
-Xlog:gc*:file=logs/gc.log:time,uptime,level,tags:filecount=3,filesize=10M
-Dfile.encoding=UTF-8
EOF

echo "==> Concluído. Para iniciar: cd ~/atm10sky && bash startserver.sh"
