"""导出「不提交、交给同事在他那边落地」的改动包。

用法：python tools/export_pc_patch.py
产物：dist/pkg/pc-admin-整理改动-<日期>.zip
  - pc-admin.patch       git diff --binary 的完整补丁（可 git apply）
  - 新增文件/             patch 表达不了的未跟踪文件，保持相对路径
  - 说明.md              改了什么、怎么落地、怎么自检
"""
from __future__ import annotations

import datetime as dt
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SCOPE = "pc-admin"


def git(*args: str) -> str:
    out = subprocess.run(["git", *args], cwd=ROOT, capture_output=True)
    if out.returncode != 0:
        sys.exit("git " + " ".join(args) + " 失败：" + out.stderr.decode("utf-8", "replace"))
    return out.stdout.decode("utf-8", "replace")


# 构建产物不进补丁：同事在自己机器上npm run build 会重新生成
ARTIFACTS = ("dist-single", "preview", "dist")


def is_artifact(path: str) -> bool:
    parts = path.split("/")
    return len(parts) > 1 and parts[1] in ARTIFACTS


def main() -> None:
    exclude = [":(exclude)" + SCOPE + "/" + a for a in ARTIFACTS]
    patch = git("diff", "--binary", "--", SCOPE, *exclude)
    untracked = [
        p
        for p in git("ls-files", "--others", "--exclude-standard", "--", SCOPE, *exclude).splitlines()
        if p.strip() and not is_artifact(p)
    ]
    if not patch.strip() and not untracked:
        sys.exit("没有可导出的改动（pc-admin 工作区是干净的）")

    day = dt.date.today().strftime("%Y%m%d")
    out_dir = ROOT / "dist" / "pkg"
    out_dir.mkdir(parents=True, exist_ok=True)
    zip_path = out_dir / ("pc-admin-整理改动-" + day + ".zip")

    note = [
        "# pc-admin 整理改动（交给电脑端同学在他那边提交）",
        "",
        "生成时间：" + dt.datetime.now().strftime("%Y-%m-%d %H:%M"),
        "来源：本仓库 D:/AAA1/4 的 pc-admin/ 工作区（**未提交进 git**，远端与本地 HEAD 均不含这些改动）",
        "",
        "## 怎么落地",
        "",
        "    cd <你的仓库根>",
        "    git apply --stat pc-admin.patch      # 先看影响面",
        "    git apply pc-admin.patch             # 打补丁",
        "    cp -r 新增文件/pc-admin/. pc-admin/   # 补上补丁表达不了的 5 个新文件",
        "    cd pc-admin && npm install           # 新增 5 个 devDependencies（eslint / prettier 系）",
        "    npm run lint                         # 应为 0 error",
        "    npm run build:single && npm run build:demo",
        "",
        "## 改了什么（行为不变，除两个真 bug）",
        "",
        "1. **两个真 bug**：TeamRecordPage.vue 缺 import（异常详情抽屉必抛 ReferenceError）、",
        "   LoginPage.vue 的 setInterval 从不清理（卸载后仍每 20 秒跑）。",
        "2. **默认地址收口**：src/api/config.js 的 DEFAULT_BASE 原为已下线的 10.47.37.195:8000，",
        "   改为「取当前页面 origin，回退 127.0.0.1:8000」；localStorage 覆盖通道未动。",
        "3. **词表去重**：BillReviewPage.vue 与 WaterAgentPage.vue 各抄一份的 severity/status/biz 中文词表，",
        "   收口到 src/data/findings.js（字符串一字未改）。",
        "4. **补 demo.html**：vite.demo.config.js 的 input 一直指向它，但仓库从未提交过，build:demo 原本必失败。",
        "5. **lint 基线**：新增 eslint.config.js / .prettierrc / .prettierignore + 4 个 npm script；",
        "   ESLint 基线 32 error → 0 error（no-unused-vars 29、no-undef 1、vue/valid-v-for 1、vue/no-unused-vars 1）。",
        "   **没有**对 2 万行存量代码做批量格式化（prettier --check 仍会报 85 个文件不规范，属预期）。",
        "",
        "## 落地后请顺带确认",
        "",
        "- 后台登录页时钟显示正常（LoginPage 改用 utils/format.dt()，输出与原手写格式逐字节一致）。",
        "- 账单核对页、水电智能体页的下拉选项仍是原来的中文（词表只是换了位置）。",
        "- 巡检记录页点开「异常详情」不再报错。",
        "",
    ]
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("pc-admin.patch", patch)
        z.writestr("说明.md", "\n".join(note))
        for rel in untracked:
            z.write(ROOT / rel, "新增文件/" + rel)
    bad = zipfile.ZipFile(zip_path).testzip()
    print("pc-admin 改动包：", zip_path.name, zip_path.stat().st_size, "字节，补丁", len(patch.splitlines()), "行，新文件", len(untracked), "个，testzip=", bad)


if __name__ == "__main__":
    main()
