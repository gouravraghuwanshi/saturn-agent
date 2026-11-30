#!/usr/bin/env python3
"""Fetches proot (Termux's Android build) into jniLibs for Saturn's optional Linux (Alpine).

proot runs Linux programs from app storage by tracing them, the way Termux's proot-distro does. Android only
lets an app run files from its native library folder, so proot and its loader ship there; Alpine itself is
downloaded on first use (assets/saturn-linux.cjs). Versions are pinned by hash; bump them here on purpose.

proot: GPL-2.0 (source: https://github.com/termux/proot). talloc: LGPL-3.0. libandroid-shmem: BSD-3-Clause.

Usage: python3 -I runtime/fetch-proot.py
"""
import os
import shutil
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import import_termux as t  # noqa: E402  (shared .deb / ELF helpers)

PINNED = [
    ("pool/main/p/proot/proot_5.1.107.102_aarch64.deb", "10a394b585c2fc2b2c8502544f4e5f1be581dc8bfff79e8ba62f16207423e030"),
    ("pool/main/libt/libtalloc/libtalloc_2.5.0_aarch64.deb", "556591f43bb773ad8777e1a29522640866a55f95dab71914418b94a8c58ad5a7"),
    ("pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_aarch64.deb", "0da3a24d558b93c92bcf8d611e0826a99ff96e396b148e6cdf33b47c47c57ff6"),
]
# path inside the Termux prefix -> name in jniLibs
FILES = {
    "bin/proot": "libx_proot.so",
    "libexec/proot/loader": "libx_proot_loader.so",
    "lib/libtalloc.so.2.5.0": "libtalloc2.so",
    "lib/libandroid-shmem.so": "libandroid-shmem.so",
}
RENAMES = {"libtalloc.so.2": "libtalloc2.so"}


def main():
    os.makedirs(os.path.join(t.WORK, "debs"), exist_ok=True)
    root = tempfile.mkdtemp()
    try:
        for filename, sha in PINNED:
            t.extract(t.fetch({"Filename": filename, "SHA256": sha}), root)
        prefix = os.path.join(root, t.TERMUX_PREFIX.lstrip("/"))
        for src, dst in FILES.items():
            data = bytearray(open(os.path.join(prefix, src), "rb").read())
            if t.elf_dynamic(data):
                t.rewrite(data, RENAMES, shells=())
            out = os.path.join(t.JNI, dst)
            open(out, "wb").write(data)
            os.chmod(out, 0o755)
            print(f"{dst} <- {src}")
    finally:
        shutil.rmtree(root)


if __name__ == "__main__":
    main()
