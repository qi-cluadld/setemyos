#!/usr/bin/env python3
"""Build a standalone arm64-v8a system image (GSI style) from the Android 17
arm64 system disk image shipped in the SDK.

The SDK image is a GPT disk whose 'super' partition holds dynamic partitions
(EROFS and/or ext4). We locate the partition that contains the Android system
tree (bin/app_process64 + framework/framework.jar + priv-app), copy it out with
xattrs intact, drop the SetemyOS payload on top, and re-create a plain ext4
image that can be flashed to a device's system partition.

Usage:
    build_arm64_gsi.py --disk system.img --payload system/overlay --out out/system.img
"""
import argparse
import os
import shutil
import struct
import subprocess
import sys
import tempfile

SECTOR = 512
GPT_SUPER_LBA = 4096


def run(cmd, **kw):
    print("+", " ".join(str(c) for c in cmd), flush=True)
    return subprocess.run(cmd, check=True, text=True, **kw)


def gpt_partitions(path):
    with open(path, "rb") as f:
        f.seek(512)
        hdr = f.read(92)
        if hdr[:8] != b"EFI PART":
            raise SystemExit("no GPT header")
        ent_lba = struct.unpack_from("<Q", hdr, 72)[0]
        count = struct.unpack_from("<I", hdr, 80)[0]
        esz = struct.unpack_from("<I", hdr, 84)[0]
        f.seek(ent_lba * SECTOR)
        out = []
        for _ in range(count):
            e = f.read(esz)
            if len(e) < esz or e[:16] == b"\x00" * 16:
                continue
            first, last = struct.unpack_from("<QQ", e, 32)
            name = e[56:128].decode("utf-16le", "ignore").rstrip("\x00")
            out.append((name, first * SECTOR, (last - first + 1) * SECTOR))
        return out


def scan_filesystems(path, start, length, chunk=32 << 20):
    """Return [(offset, kind)] for ext4 / erofs superblocks inside a region."""
    found = []
    with open(path, "rb") as f:
        pos = start
        end = start + length
        prev = b""
        while pos < end:
            f.seek(pos)
            buf = f.read(min(chunk, end - pos))
            if not buf:
                break
            data = prev + buf
            base = pos - len(prev)
            for magic, kind in ((b"\x53\xef", "ext4"), (b"\xe2\xe1\xf5\xe0", "erofs")):
                i = 0
                while True:
                    i = data.find(magic, i)
                    if i < 0:
                        break
                    abs_pos = base + i
                    rel = abs_pos % 4096
                    if kind == "ext4" and rel == 1080:
                        found.append((abs_pos - 1080, kind))
                    elif kind == "erofs" and rel == 1024:
                        found.append((abs_pos - 1024, kind))
                    i += 1
            prev = data[-4096:]
            pos += len(buf)
    return found


def valid_ext4(path, offset):
    try:
        with open(path, "rb") as f:
            f.seek(offset + 1024)
            sb = f.read(1024)
        if len(sb) < 1024 or struct.unpack_from("<H", sb, 0x38)[0] != 0xEF53:
            return False
        blocks = struct.unpack_from("<I", sb, 0x04)[0]
        logbs = struct.unpack_from("<I", sb, 0x18)[0]
        return 0 < blocks < 0x40000000 and logbs <= 6
    except OSError:
        return False


def mount_partition(disk, offset, kind, mnt):
    opts = [f"loop,ro,offset={offset}"]
    if kind == "ext4":
        opts.append("noload")  # skip journal replay on a read-only image
    last = None
    for opt in (",".join(opts), f"loop,ro,offset={offset}"):
        try:
            run(["mount", "-t", kind, "-o", opt, disk, mnt], stdout=subprocess.DEVNULL)
            return
        except subprocess.CalledProcessError as e:
            last = e
    raise last


def looks_like_system(root):
    has_proc = (os.path.exists(os.path.join(root, "bin", "app_process64"))
                or os.path.exists(os.path.join(root, "bin", "app_process")))
    return (has_proc
            and os.path.isdir(os.path.join(root, "priv-app"))
            and os.path.isdir(os.path.join(root, "framework")))


def ext4_size(path, offset):
    try:
        with open(path, "rb") as f:
            f.seek(offset + 1024)
            sb = f.read(1024)
        blocks = struct.unpack_from("<I", sb, 0x04)[0]
        logbs = struct.unpack_from("<I", sb, 0x18)[0]
        return blocks * (1024 << logbs)
    except Exception:
        return 0


def probe(root):
    bases = [root, os.path.join(root, "system")]
    found = None
    for base in bases:
        has_proc = (os.path.exists(os.path.join(base, "bin", "app_process64"))
                    or os.path.exists(os.path.join(base, "bin", "app_process")))
        has_fw = os.path.isdir(os.path.join(base, "framework"))
        has_priv = os.path.isdir(os.path.join(base, "priv-app"))
        if has_proc and has_fw and has_priv:
            found = base
            break
    bp = None
    for base in bases:
        cand = os.path.join(base, "build.prop")
        if os.path.exists(cand):
            bp = cand
            break
    flavor = ""
    if bp:
        for line in open(bp, encoding="utf-8", errors="ignore").readlines()[:60]:
            if line.startswith(("ro.build.flavor", "ro.product.name", "ro.system.build")):
                flavor += line.strip() + " "
    return found, flavor.strip()


def find_system_partition(disk, offset, size, work):
    cands = scan_filesystems(disk, offset, size)
    print(f"filesystem candidates: {len(cands)}", flush=True)
    for i, (off, kind) in enumerate(cands):
        if kind == "ext4":
            if not valid_ext4(disk, off) or ext4_size(disk, off) < (200 << 20):
                continue
        mnt = os.path.join(work, f"cand{i}")
        os.makedirs(mnt, exist_ok=True)
        try:
            mount_partition(disk, off, kind, mnt)
        except subprocess.CalledProcessError:
            shutil.rmtree(mnt, ignore_errors=True)
            continue
        try:
            entries = sorted(os.listdir(mnt))
        except OSError as e:
            print(f"  {hex(off)} {kind}: listdir failed {e}", flush=True)
            subprocess.run(["umount", mnt], check=False)
            shutil.rmtree(mnt, ignore_errors=True)
            continue

        base, flavor = probe(mnt)
        print(f"  {hex(off)} {kind}: match={base is not None} flavor={flavor!r} entries={entries[:20]}", flush=True)
        if base:
            print(f"  -> system root at {base}", flush=True)
            return base, mnt

        subprocess.run(["umount", mnt], check=False)
        shutil.rmtree(mnt, ignore_errors=True)
    raise SystemExit("system partition not found")


def copy_tree(src, dst):
    os.makedirs(dst, exist_ok=True)
    run(["cp", "-a", f"{src}/.", dst])


def apply_payload(tree, payload):
    """Copy payload/{media,etc,priv-app} over the tree, fix modes/contexts, patch build.prop."""
    for sub in ("media", "etc", "priv-app"):
        src = os.path.join(payload, sub)
        if not os.path.isdir(src):
            continue
        dst = os.path.join(tree, sub)
        os.makedirs(dst, exist_ok=True)
        shutil.copytree(src, dst, dirs_exist_ok=True, copy_function=shutil.copy2)

    added = [
        os.path.join(tree, "media", "bootanimation.zip"),
        os.path.join(tree, "etc", "setemyos"),
        os.path.join(tree, "etc", "permissions", "60-setemyos.xml"),
        os.path.join(tree, "priv-app", "SetemyLauncher"),
        os.path.join(tree, "priv-app", "SetemyShell"),
        os.path.join(tree, "priv-app", "SetemySettings"),
    ]
    for path in added:
        if not os.path.exists(path):
            continue
        if os.path.isdir(path):
            for base, dirs, files in os.walk(path):
                os.chmod(base, 0o755)
                for f in files:
                    os.chmod(os.path.join(base, f), 0o644)
        else:
            os.chmod(path, 0o644)
    setup = os.path.join(tree, "etc", "setemyos", "setup.sh")
    if os.path.exists(setup):
        os.chmod(setup, 0o755)
    # label everything we added so the device's SELinux policy accepts it
    for path in added:
        if os.path.exists(path):
            subprocess.run(["chcon", "-R", "u:object_r:system_file:s0", path], check=False)

    prop = os.path.join(payload, "etc", "setemyos", "setemyos.prop")
    build_prop = os.path.join(tree, "build.prop")
    if os.path.exists(prop) and os.path.exists(build_prop):
        existing = open(build_prop, encoding="utf-8", errors="ignore").read()
        add = []
        for line in open(prop, encoding="utf-8"):
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            key = line.split("=")[0]
            if f"\n{key}=" not in "\n" + existing:
                add.append(line)
        if "control_privapp_permissions" not in existing:
            add.append("ro.control_privapp_permissions=log")
        if add:
            with open(build_prop, "a", encoding="utf-8") as fh:
                fh.write("\n" + "\n".join(add) + "\n")
            print("appended props:", add, flush=True)


def make_image(tree, out, label="system"):
    total = 0
    for base, _, files in os.walk(tree):
        for f in files:
            p = os.path.join(base, f)
            if not os.path.islink(p):
                total += os.path.getsize(p)
    size = int(total * 1.18) + (256 << 20)
    size = max(size, 2 << 30)
    size = (size + (4 << 20) - 1) // (4 << 20) * (4 << 20)
    print(f"tree {total/1e9:.2f} GB -> image {size/1e9:.2f} GB", flush=True)

    if os.path.exists(out):
        os.remove(out)
    run(["mke2fs", "-q", "-t", "ext4", "-b", "4096", "-L", label,
         "-E", "root_owner=0:0", "-d", tree, out, str(size // 1024) + "k"])
    return size


def verify(img):
    run(["e2fsck", "-fn", img])
    mnt = tempfile.mkdtemp()
    try:
        run(["mount", "-o", "loop,ro", img, mnt])
        for probe in ("bin/app_process64", "framework/framework.jar",
                      "priv-app/SetemyLauncher/SetemyLauncher.apk",
                      "media/bootanimation.zip", "etc/setemyos/version"):
            print(" ", probe, "OK" if os.path.exists(os.path.join(mnt, probe)) else "MISSING")
        out = subprocess.run(["getfattr", "-n", "security.selinux",
                              os.path.join(mnt, "bin", "app_process64")],
                             capture_output=True, text=True)
        print("  selinux xattr:", (out.stdout or out.stderr).strip() or "none")
    finally:
        subprocess.run(["umount", mnt], check=False)
        shutil.rmtree(mnt, ignore_errors=True)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--disk", required=True)
    ap.add_argument("--payload", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--work", default=None)
    args = ap.parse_args()

    work = args.work or tempfile.mkdtemp(prefix="setemyos-")
    os.makedirs(work, exist_ok=True)

    parts = gpt_partitions(args.disk)
    print("gpt:", [(n, hex(o), s) for n, o, s in parts], flush=True)
    sup = next((p for p in parts if p[0] == "super"), None)
    if not sup:
        raise SystemExit("no super partition")
    _, off, size = sup

    sys_base, sys_mnt = find_system_partition(args.disk, off, size, work)

    tree = os.path.join(work, "tree")
    try:
        copy_tree(sys_base, tree)
    finally:
        subprocess.run(["umount", sys_mnt], check=False)

    apply_payload(tree, args.payload)
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    make_image(tree, args.out)
    verify(args.out)
    print(f"done: {args.out} ({os.path.getsize(args.out)/1e9:.2f} GB)", flush=True)


if __name__ == "__main__":
    sys.exit(main())
