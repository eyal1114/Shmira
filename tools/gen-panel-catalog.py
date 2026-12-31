#!/usr/bin/env python3
"""Backward-compatible wrapper: catalog generation moved to gen-registry.py
(single source data/registry.json for app + panel + server config)."""
import runpy
import sys
from pathlib import Path
sys.argv = [str(Path(__file__).with_name("gen-registry.py"))] + sys.argv[1:]
runpy.run_path(sys.argv[0], run_name="__main__")
