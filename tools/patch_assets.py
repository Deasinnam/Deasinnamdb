"""Rewrite /data/data/com.winlator -> same-length new package inside every .tzst asset and .so lib.
Usage: python3 -I patch_assets.py <assets_dir> <jnilibs_dir> <old> <new>"""
import sys, os, io, tarfile, zstandard
assets, jnilibs, old, new = sys.argv[1:5]
OLD, NEW = old.encode(), new.encode()
assert len(OLD) == len(NEW)
total = 0
def patch_tzst(path):
    global total
    dctx = zstandard.ZstdDecompressor()
    with open(path, 'rb') as f:
        raw = dctx.stream_reader(f).read()
    src = tarfile.open(fileobj=io.BytesIO(raw), mode='r:')
    out = io.BytesIO()
    dst = tarfile.open(fileobj=out, mode='w:', format=src.format if src.format is not None else tarfile.PAX_FORMAT)
    n = 0
    for ti in src:
        data = None
        if ti.isfile():
            data = src.extractfile(ti).read()
            if OLD in data:
                n += data.count(OLD); data = data.replace(OLD, NEW)
        if (ti.issym() or ti.islnk()) and OLD in ti.linkname.encode():
            ti.linkname = ti.linkname.replace(old, new); n += 1
        dst.addfile(ti, io.BytesIO(data) if data is not None else None)
    dst.close()
    if n:
        cctx = zstandard.ZstdCompressor(level=19, threads=-1)
        with open(path, 'wb') as f:
            f.write(cctx.compress(out.getvalue()))
    print(f'{path}: {n} replacements'); total += n
for root, _, files in os.walk(assets):
    for fn in files:
        if fn.endswith('.tzst'):
            patch_tzst(os.path.join(root, fn))
for root, _, files in os.walk(jnilibs):
    for fn in files:
        p = os.path.join(root, fn)
        b = open(p, 'rb').read()
        if OLD in b:
            print(f'{p}: {b.count(OLD)}'); total += b.count(OLD)
            open(p, 'wb').write(b.replace(OLD, NEW))
print('TOTAL', total)
