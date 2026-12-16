import os, sys, zipfile, pathlib

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / 'dist' / 'pkg'
OUT.mkdir(parents=True, exist_ok=True)

SKIP_DIRS = {'__pycache__', '.pytest_cache', '.ruff_cache', '.mypy_cache', '.venv', 'venv',
             'node_modules', '.git', 'var', '.idea', '.vscode', '.vite', '.tmpbuild', 'dist-demo'}
SKIP_FILES = {'.env', '.env.local', '.DS_Store'}
SKIP_SUFFIX = ('.pyc', '.pem', '.key', '.log')

def collect(src):
    out = []
    src = pathlib.Path(src)
    for p in sorted(src.rglob('*')):
        if not p.is_file():
            continue
        rel = p.relative_to(src)
        if any(part in SKIP_DIRS for part in rel.parts):
            continue
        if p.name in SKIP_FILES or p.name.endswith(SKIP_SUFFIX):
            continue
        if p.stat().st_size > 60 * 1024 * 1024:
            continue
        out.append(p)
    return out

def build(zip_path, entries):
    n = 0
    with zipfile.ZipFile(zip_path, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for arc, src in entries:
            if src.is_file():
                z.write(src, arc)
                n += 1
            else:
                for f in collect(src):
                    z.write(f, arc + '/' + f.relative_to(src).as_posix())
                    n += 1
    bad = zipfile.ZipFile(zip_path).testzip()
    size = zip_path.stat().st_size
    print(f'[{zip_path.name}] {n} files, {size/1048576:.1f} MB, testzip={bad}')
    return n

def backend():
    top = '交接-邓仕琛-后端-20261209'
    entries = [
        (top + '/交接说明-后端.md', ROOT / 'docs' / '交接说明-后端.md'),
        (top + '/backend', ROOT / 'backend'),
        (top + '/数据库备份/community.sql', ROOT / 'dist' / 'db' / 'community.sql'),
        (top + '/openapi.json', ROOT / 'openapi.json'),
        (top + '/文档/接口清单.md', ROOT / 'docs' / '接口清单.md'),
        (top + '/文档/代码审查-20261208.md', ROOT / 'docs' / '代码审查-20261208.md'),
    ]
    return build(OUT / '交接-邓仕琛-后端-20261209.zip', entries)

def pc():
    top = '交接-杨凯-电脑端-20261209'
    shots = ROOT / 'dist' / 'shots-pc'
    entries = [
        (top + '/交接说明-电脑端.md', ROOT / 'docs' / '交接说明-电脑端.md'),
        (top + '/pc-admin', ROOT / 'pc-admin'),
        (top + '/文档/接口清单.md', ROOT / 'docs' / '接口清单.md'),
    ]
    for p in sorted(shots.glob('*.png')):
        entries.append((top + '/截图/' + p.name, p))
    return build(OUT / '交接-杨凯-电脑端-20261209.zip', entries)

if __name__ == '__main__':
    backend(); pc()