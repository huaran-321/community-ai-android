#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""按作业要求生成两个提交包（实训室-姓名-项目名 / -运行包）。

包一（第 1/2/3 项）：项目信息 docx、核心截图、演示视频（含视频说明与脚本）。
包二（第 4/5/6 项）：完整源码（工作区快照，含未提交改动，排除 node_modules/dist/模型）、
数据库备份 community.sql、部署说明-DEPLOY.md、运行说明-RUN.md、可安装 APK。

用法：python tools/package_submit.py [--dry-run]
"""
import argparse
import os
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "dist", "pkg")
DOC_NAME = "c204-开发者-邓仕琛-杨凯-社区智治"
RUN_NAME = "c204-开发者-邓仕琛-杨凯-社区智治-运行包"
VIDEO = os.path.join(ROOT, "dist", "video", "演示视频-社区智治-20261209.mp4")
APK = os.path.join(ROOT, "dist", "community-ai-android-0.8.4-release.apk")
SQL = os.path.join(ROOT, "dist", "db", "community.sql")

SKIP_DIRS = {
    ".git", ".gradle", ".gradle-home", ".kotlin", ".android-home", ".home",
    "node_modules", ".tools", ".secrets", ".ref", ".trash", ".dsh-vision-router",
    "dist", "logs", "_npmcache", ".npmcache", "_pages", "_imgs", ".tmp", "_tmp",
    "runtime", "build", ".cxx", ".externalNativeBuild", ".idea", "captures",
    "wt-android", "dist-demo", ".vite", ".tmpbuild", "preview",
}
SKIP_EXT = (".docx", ".pptx", ".pdf", ".apk", ".aab", ".zip", ".log", ".err",
            ".pem", ".pyc", ".iml", ".hprof")


def add_bytes(z, arcname, data, store=False):
    zi = zipfile.ZipInfo(arcname)
    zi.compress_type = zipfile.ZIP_STORED if store else zipfile.ZIP_DEFLATED
    zi.external_attr = 0o644 << 16
    z.writestr(zi, data)


def doc_entries():
    out = []
    docx = os.path.join(ROOT, "docs", "项目信息-社区智治.docx")
    out.append((DOC_NAME + "/01-项目信息/项目信息-社区智治.docx", docx))
    if os.path.exists(VIDEO):
        out.append((DOC_NAME + "/03-演示视频/演示视频-社区智治-20261209.mp4", VIDEO))
    else:
        sys.exit("缺少演示视频：" + VIDEO)

    n = 0
    for sub in ("shots-clean", "shots-pc"):
        d = os.path.join(ROOT, "dist", sub)
        if not os.path.isdir(d):
            continue
        for name in sorted(os.listdir(d)):
            if not name.lower().endswith(".png"):
                continue
            n += 1
            out.append((DOC_NAME + "/02-项目截图/%s" % name, os.path.join(d, name)))
    if n < 5:
        sys.exit("截图不足 5 张，当前 " + str(n))
    return out


def walk_source():
    items = []
    for base, dirs, files in os.walk(ROOT):
        rel_base = os.path.relpath(base, ROOT).replace(os.sep, "/")
        dirs[:] = [d for d in dirs if d not in SKIP_DIRS]
        for name in files:
            if name.lower().endswith(SKIP_EXT) or name in (".env", ".env.local"):
                continue
            rel = name if rel_base == "." else rel_base + "/" + name
            with open(os.path.join(base, name), "rb") as fh:
                items.append((rel, fh.read()))
    items.sort(key=lambda x: x[0])
    return items


def run_entries():
    out = [(RUN_NAME + "/源码/" + rel, data) for rel, data in walk_source()]
    extras = [
        (RUN_NAME + "/数据库备份/community.sql", SQL),
        (RUN_NAME + "/说明文档/部署说明-DEPLOY.md",
         os.path.join(ROOT, "docs", "部署说明-DEPLOY.md")),
        (RUN_NAME + "/说明文档/运行说明-RUN.md",
         os.path.join(ROOT, "docs", "运行说明-RUN.md")),
    ]
    if os.path.exists(APK):
        extras.append((RUN_NAME + "/APK/community-ai-android-0.8.4-release.apk", APK))
    return out, extras


def build_doc(dry):
    entries = doc_entries()
    total = sum(os.path.getsize(p) for _, p in entries)
    print("[包一 文档+截图+视频] %d 个文件，原始 %.1f MB" % (len(entries), total / 1048576))
    for a, p in entries:
        print("   ", a)
    if dry:
        return
    dst = os.path.join(OUT, DOC_NAME + ".zip")
    with zipfile.ZipFile(dst, "w") as z:
        for a, p in entries:
            store = a.lower().endswith((".mp4", ".png"))
            with open(p, "rb") as fh:
                add_bytes(z, a, fh.read(), store=store)
    print("[包一] ->", dst, "%.1f MB" % (os.path.getsize(dst) / 1048576))


def build_run(dry):
    body, extras = run_entries()
    total = sum(len(d) for _, d in body) + sum(os.path.getsize(p) for _, p in extras)
    print("[包二 源码+数据库+说明] 源码 %d 个文件，合计 %.1f MB" % (len(body), total / 1048576))
    for a, p in extras:
        print("   ", a, "%.1f MB" % (os.path.getsize(p) / 1048576))
    if dry:
        return
    dst = os.path.join(OUT, RUN_NAME + ".zip")
    with zipfile.ZipFile(dst, "w") as z:
        for rel, data in body:
            add_bytes(z, rel, data)
        for a, p in extras:
            store = a.lower().endswith(".apk")
            with open(p, "rb") as fh:
                add_bytes(z, a, fh.read(), store=store)
    print("[包二] ->", dst, "%.1f MB" % (os.path.getsize(dst) / 1048576))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()
    os.makedirs(OUT, exist_ok=True)
    build_doc(args.dry_run)
    build_run(args.dry_run)


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    main()
