"""Add a directory tree into a .tzst (paths relative to tree root). Usage: add_to_tzst.py <tzst> <tree> [prefix]"""
import sys, io, os, tarfile, zstandard
tz, tree = sys.argv[1], sys.argv[2]
raw = zstandard.ZstdDecompressor().stream_reader(open(tz,'rb')).read()
src = tarfile.open(fileobj=io.BytesIO(raw), mode='r:')
members = [(ti, src.extractfile(ti).read() if ti.isfile() else None) for ti in src]
names = {ti.name.lstrip('./') for ti,_ in members}
sample = members[0][0].name
prefix = './' if sample.startswith('./') else ''
out = io.BytesIO(); dst = tarfile.open(fileobj=out, mode='w:', format=src.format)
for ti, d in members: dst.addfile(ti, io.BytesIO(d) if d is not None else None)
added = 0
for root, dirs, files in os.walk(tree):
    for n in sorted(dirs)+sorted(files):
        p = os.path.join(root, n); rel = os.path.relpath(p, tree)
        if rel in names and os.path.isdir(p): continue
        ti = dst.gettarinfo(p, prefix+rel); ti.uid=ti.gid=0; ti.uname=ti.gname=''
        ti.mode = 0o755 if os.path.isdir(p) else 0o644
        dst.addfile(ti, open(p,'rb') if ti.isfile() else None); added += 1
dst.close()
open(tz,'wb').write(zstandard.ZstdCompressor(level=19, threads=-1).compress(out.getvalue()))
print('added', added, 'prefix', repr(prefix))
