#!/usr/bin/env python3
"""Download Termux proot + loader + deps and stage them as lib*.so (arm64-v8a).

Usage: python3 scripts/fetch_proot.py <output-dir>

The proot binary is patched in-place (no ELF layout change):
  DT_NEEDED  libtalloc.so.2                       -> libtalloc.so
  DT_RUNPATH /data/data/com.termux/files/usr/lib  -> $ORIGIN
so the Android linker finds libtalloc.so next to libproot.so in nativeLibraryDir.
"""
import hashlib
import io
import lzma
import os
import sys
import tarfile
import urllib.request

BASE = "https://packages.termux.dev/apt/termux-main/pool/main"
DEBS = [
    # (url, sha256, [(tar member, output name)])
    (f"{BASE}/p/proot/proot_5.1.107.105_aarch64.deb",
     "da329490a50b9708d3be17357013cb3cd1c20b84c1849b51d437cb19ea2b1439",
     [("data/data/com.termux/files/usr/bin/proot", "libproot.so"),
      ("data/data/com.termux/files/usr/libexec/proot/loader", "libproot_loader.so")]),
    (f"{BASE}/libt/libtalloc/libtalloc_2.6.0_aarch64.deb",
     "9e1a28ccd53d96cf3f45ee51275f006f642cada4ee551dc38a1a96d4978d753d",
     [("data/data/com.termux/files/usr/lib/libtalloc.so.2.6.0", "libtalloc.so")]),
    (f"{BASE}/liba/libandroid-shmem/libandroid-shmem_0.7_aarch64.deb",
     "0da3a24d558b93c92bcf8d611e0826a99ff96e396b148e6cdf33b47c47c57ff6",
     [("data/data/com.termux/files/usr/lib/libandroid-shmem.so", "libandroid-shmem.so")]),
]

OLD_NEEDED = b"libtalloc.so.2\x00"
NEW_NEEDED = b"libtalloc.so" + b"\x00" * (len(OLD_NEEDED) - len("libtalloc.so"))
OLD_RUNPATH = b"/data/data/com.termux/files/usr/lib\x00"
NEW_RUNPATH = b"$ORIGIN" + b"\x00" * (len(OLD_RUNPATH) - len("$ORIGIN"))
assert len(NEW_NEEDED) == len(OLD_NEEDED)
assert len(NEW_RUNPATH) == len(OLD_RUNPATH)


def ar_members(blob):
    assert blob[:8] == b"!<arch>\n", "not an ar archive"
    i = 8
    while i + 60 <= len(blob):
        hdr = blob[i:i + 60]
        name = hdr[:16].decode().strip()
        size = int(hdr[48:58].decode().strip())
        data = blob[i + 60:i + 60 + size]
        i += 60 + size + (size & 1)
        if name.startswith("data.tar"):
            yield data
            return


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    out = os.path.abspath(sys.argv[1])
    os.makedirs(out, exist_ok=True)
    cache = os.path.join("/tmp", "coder_proot_cache")
    os.makedirs(cache, exist_ok=True)
    for url, sha, members in DEBS:
        deb = os.path.join(cache, os.path.basename(url))
        if not os.path.exists(deb):
            print("download", url)
            with urllib.request.urlopen(url, timeout=120) as r:
                data = r.read()
            open(deb, "wb").write(data)
        data = open(deb, "rb").read()
        got = hashlib.sha256(data).hexdigest()
        assert got == sha, f"sha256 mismatch for {url}: {got}"
        data_tar = next(ar_members(data))
        tf = tarfile.open(fileobj=io.BytesIO(lzma.decompress(data_tar)))
        for member, dest in members:
            src = None
            for m in tf.getmembers():
                if m.name.lstrip("./") == member and m.isfile():
                    src = tf.extractfile(m)
                    break
            assert src is not None, member
            blob = src.read()
            if dest == "libproot.so":
                assert blob.count(OLD_NEEDED) == 1, "libtalloc NEEDED not found once"
                assert blob.count(OLD_RUNPATH) == 1, "RUNPATH not found once"
                blob = blob.replace(OLD_NEEDED, NEW_NEEDED, 1)
                blob = blob.replace(OLD_RUNPATH, NEW_RUNPATH, 1)
            dst = os.path.join(out, dest)
            with open(dst, "wb") as f:
                f.write(blob)
            print("staged", dest, len(blob))
    print("patched libproot.so: NEEDED libtalloc.so, RUNPATH $ORIGIN")


if __name__ == "__main__":
    main()
