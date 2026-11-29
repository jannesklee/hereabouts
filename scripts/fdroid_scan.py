"""Runs fdroidserver's source scanner on one folder. Used by fdroid-scan.sh.

The scanner prints each problem it finds (prebuilt binaries, non-free
libraries such as Google Play services, unknown Maven repositories, ...).
Exits with 1 if there is at least one.
"""
import logging
import sys

from fdroidserver import common, metadata, scanner

logging.basicConfig(format='%(levelname)s: %(message)s', level=logging.WARNING)
common.config = common.read_config()
common.options = type('Options', (), {'verbose': False, 'refresh': False, 'json': False})()

problems = scanner.scan_source(sys.argv[1], metadata.Build())
print(f'F-Droid scanner: {problems} problem(s)')
sys.exit(1 if problems else 0)
