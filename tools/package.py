#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""构建两份提交包（c204-开发者-社区智治 / -运行包）。

注意：按作业要求最终提交的两个包由 tools/package_submit.py 生成（包一含演示视频与截图，
包二为工作区快照源码 + 数据库 + 说明）；本脚本保留报告/交接用的旧打包流程与视频单包逻辑。

用法：
  python tools/package.py --dry-run   # 只打印清单与体积，不落盘
  python tools/package.py             # 在 dist/pkg/ 下生成两个 zip
源码包范围：git 整仓，剔除 *.docx / *.pptx / *.pdf（交付物单独放，避免重复占体积）。
"""
import argparse, io, os, subprocess, sys, zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "dist", "pkg")
DOC_NAME = "c204-开发者-社区智治"
VIDEO_NAME = "c204-开发者-社区智治-演示视频"
RUN_NAME = "c204-开发者-社区智治-运行包"
EXCLUDE_EXT = (".docx", ".pptx", ".pdf")


def git_archive_tree():
    """返回 [(arcname, bytes)]，来自 git archive master。"""
    raw = subprocess.run(["git", "archive", "--format=zip", "master"],
                         cwd=ROOT, capture_output=True, check=True).stdout
    items = []
    with zipfile.ZipFile(io.BytesIO(raw)) as z:
        for info in z.infolist():
            if info.is_dir():
                continue
            if info.filename.lower().endswith(EXCLUDE_EXT):
                continue
            items.append((info.filename, z.read(info)))
    return items


def shot_files():
    out = []
    for sub in ("shots-clean", "shots-pc"):
        d = os.path.join(ROOT, "dist", sub)
        if os.path.isdir(d):
            for n in sorted(os.listdir(d)):
                if n.lower().endswith(".png"):
                    out.append(os.path.join(d, n))
    return out


def add_bytes(z, arcname, data):
    zi = zipfile.ZipInfo(arcname)
    zi.compress_type = zipfile.ZIP_DEFLATED
    zi.external_attr = 0o644 << 16
    z.writestr(zi, data)


def add_file(z, arcname, path):
    with open(path, "rb") as f:
        add_bytes(z, arcname, f.read())


def build_doc_pkg(dry):
    entries = []
    docx = os.path.join(ROOT, "docs", "项目信息-社区智治.docx")
    entries.append(("%s/01-项目信息-社区智治.docx" % DOC_NAME, docx))
    entries.append(("%s/03-演示视频/演示视频脚本-社区智治.md" % DOC_NAME,
                    os.path.join(ROOT, "docs", "演示视频脚本-社区智治.md")))
    for p in shot_files():
        entries.append(("%s/02-项目截图/%s" % (DOC_NAME, os.path.basename(p)), p))
    total = sum(os.path.getsize(p) for _, p in entries)
    print("[文档包] %d 个文件, 原始 %.1f MB" % (len(entries), total / 1048576))
    for a, p in entries:
        print("   ", a)
    if dry:
        return
    dst = os.path.join(OUT_DIR, DOC_NAME + ".zip")
    with zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as z:
        for a, p in entries:
            add_file(z, a, p)
    print("[文档包] ->", dst, "%.1f MB" % (os.path.getsize(dst) / 1048576))


def build_run_pkg(dry):
    tree = git_archive_tree()
    total = sum(len(d) for _, d in tree)
    print("[运行包] 源码 %d 个文件, 原始 %.1f MB（已剔除 docx/pptx/pdf）"
          % (len(tree), total / 1048576))
    extras = [
        ("%s/数据库备份/community.sql" % RUN_NAME, os.path.join(ROOT, "dist", "db", "community.sql")),
        ("%s/部署说明-DEPLOY.md" % RUN_NAME, os.path.join(ROOT, "docs", "部署说明-DEPLOY.md")),
        ("%s/运行说明-RUN.md" % RUN_NAME, os.path.join(ROOT, "docs", "运行说明-RUN.md")),
    ]
    APK_NAME = "community-ai-android-0.8.4-release.apk"
    apk = os.path.join(ROOT, "dist", APK_NAME)
    if os.path.exists(apk):
        extras.append(("%s/APK/%s" % (RUN_NAME, APK_NAME), apk))
    for a, p in extras:
        print("   ", a, "%.1f MB" % (os.path.getsize(p) / 1048576))
    if dry:
        print("   （源码树略，见 git ls-tree master）")
        return
    dst = os.path.join(OUT_DIR, RUN_NAME + ".zip")
    with zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as z:
        for name, data in tree:
            add_bytes(z, "%s/源码/%s" % (RUN_NAME, name), data)
        for a, p in extras:
            add_file(z, a, p)
    print("[运行包] ->", dst, "%.1f MB" % (os.path.getsize(dst) / 1048576))


def build_video_pkg(dry):
    video = os.path.join(ROOT, "dist", "video", "演示视频-社区智治-20261209.mp4")
    if not os.path.exists(video):
        print("[视频包] 跳过：dist/video/演示视频-社区智治-20261209.mp4 不存在")
        return
    entries = [
        ("%s/demo/演示视频-社区智治-20261209.mp4" % VIDEO_NAME, video),
        ("%s/视频说明-社区智治.md" % VIDEO_NAME, os.path.join(ROOT, "docs", "视频说明-社区智治.md")),
        ("%s/演示视频脚本-社区智治.md" % VIDEO_NAME,
         os.path.join(ROOT, "docs", "演示视频脚本-社区智治.md")),
    ]
    print("[视频包] %d 个文件, 原始 %.1f MB" % (len(entries),
                                          sum(os.path.getsize(p) for _, p in entries) / 1048576))
    for a, p in entries:
        print("   ", a, "%.1f MB" % (os.path.getsize(p) / 1048576))
    if dry:
        return
    dst = os.path.join(OUT_DIR, VIDEO_NAME + ".zip")
    with zipfile.ZipFile(dst, "w") as z:
        for a, p in entries:
            if a.endswith(".mp4"):
                z.write(p, a, compress_type=zipfile.ZIP_STORED)
            else:
                z.write(p, a, compress_type=zipfile.ZIP_DEFLATED)
    print("[视频包] ->", dst, "%.1f MB" % (os.path.getsize(dst) / 1048576))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()
    os.makedirs(OUT_DIR, exist_ok=True)
    build_doc_pkg(args.dry_run)
    build_run_pkg(args.dry_run)
    build_video_pkg(args.dry_run)


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    main()
