#!/bin/bash
echo "==================================="
echo "  SpikeTrade Professional Launcher"
echo "  100% Java Application"
echo "==================================="
echo ""
echo "Starting SpikeTrade..."
echo ""

cd "$(dirname "$0")"

./gradlew run

echo ""
echo "SpikeTrade has exited."
