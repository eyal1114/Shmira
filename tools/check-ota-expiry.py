#!/usr/bin/env python3
"""Warn before the OTA download link expires. Current Muse file links
expire ~2 days after upload; a permanent host is required (see
docs/ota-permanent-link.md). Exit 1 if the link is temporary."""
import json, pathlib, sys
ota_path = pathlib.Path(__file__).resolve().parent.parent / 'hosting' / 'ota.json'
ota = json.loads(ota_path.read_text())
print('OTA', ota.get('version'), ota.get('url'))
if 'muse.ai/files' in ota.get('url', ''):
    print('WARNING: temporary link - move APK to a permanent host before it expires')
    sys.exit(1)
print('OK: permanent-looking link')
