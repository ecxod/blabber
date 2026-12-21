#!/usr/bin/env python3
"""Check every packaged 64-bit Android library for 16 KB ELF LOAD alignment."""
import argparse
import json
from pathlib import Path
import struct
import zipfile


def load_alignments(data):
    if len(data) < 64 or data[:4] != b'\x7fELF' or data[5] not in (1, 2):
        raise ValueError('Invalid ELF header')
    order = '<' if data[5] == 1 else '>'
    if data[4] == 2:
        offset = struct.unpack_from(order + 'Q', data, 32)[0]
        stride, count = struct.unpack_from(order + 'HH', data, 54)
        layout = order + 'IIQQQQQQ'
    elif data[4] == 1:
        offset = struct.unpack_from(order + 'I', data, 28)[0]
        stride, count = struct.unpack_from(order + 'HH', data, 42)
        layout = order + 'IIIIIIII'
    else:
        raise ValueError('Unsupported ELF class')
    if not count or stride < struct.calcsize(layout) or offset + stride * count > len(data):
        raise ValueError('Invalid ELF program headers')
    alignments = []
    for index in range(count):
        header = struct.unpack_from(layout, data, offset + index * stride)
        if header[0] == 1:  # PT_LOAD
            alignments.append(header[7])
    if not alignments:
        raise ValueError('ELF has no LOAD segments')
    return alignments


def verify(path):
    libraries = []
    with zipfile.ZipFile(path) as archive:
        for name in sorted(archive.namelist()):
            if not name.endswith('.so') or not any('/' + abi + '/' in name for abi in ('arm64-v8a', 'x86_64')):
                continue
            alignments = load_alignments(archive.read(name))
            libraries.append({'path': name, 'loadAlignments': alignments,
                              'supports16KB': all(value >= 16384 for value in alignments)})
    if not libraries:
        raise ValueError('No packaged 64-bit Android native libraries found')
    return {'artifact': str(path), 'supports16KB': all(item['supports16KB'] for item in libraries),
            'libraries': libraries}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('artifact', type=Path)
    args = parser.parse_args()
    report = verify(args.artifact)
    print(json.dumps(report, indent=2))
    raise SystemExit(0 if report['supports16KB'] else 1)


if __name__ == '__main__':
    main()
