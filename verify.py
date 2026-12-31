"""Smoke test the ARM64 engine and check any locally supplied flash pairs."""
from pathlib import Path
import hashlib
import re
import subprocess
import sys

root = Path(__file__).resolve().parent
engine = root / 'out/lib/arm64-v8a/libplayer.so'
models = re.findall(r'\{"[^"]+","([^"]+)","(pebble-[^"]+)","([a-f0-9]{64})","([a-f0-9]{64})"\}', (root / 'Player.java').read_text())
assert len(models)==3
listing = subprocess.check_output(['qemu-aarch64',engine,'-M','help'], text=True)
for folder, board, micro, spi in models:
    assert board in listing
    if len(sys.argv)>1:
        for part, expected in [('micro',micro),('spi',spi)]:
            path = Path(sys.argv[1]) / folder / f'qemu_{part}_flash.bin'
            assert hashlib.sha256(path.read_bytes()).hexdigest() == expected, path
    print(board, 'OK')
