# -*- coding: utf-8 -*-
"""Build docs/答辩PPT-安卓端.pptx from docs/答辩PPT大纲.md.

Titles and speaker notes come verbatim from the outline; the on-slide bullets are
condensed versions of the outline's 要点 (max 6 per slide, <=40 汉字 each).
"""
import math
import os
import re
import sys

from PIL import Image
from lxml import etree
from pptx import Presentation
from pptx.dml.color import RGBColor
from pptx.enum.shapes import MSO_SHAPE
from pptx.enum.text import MSO_ANCHOR, MSO_AUTO_SIZE, PP_ALIGN
from pptx.oxml.ns import qn
from pptx.util import Emu, Inches, Pt

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUTLINE = os.path.join(ROOT, "docs", "答辩PPT大纲.md")
SHOTS = os.path.join(ROOT, "docs", "assets", "screens")
OUT = os.path.join(ROOT, "docs", "答辩PPT-安卓端.pptx")

NAVY = "0F3D6E"
NAVY_DARK = "092A4D"
GOLD = "C8A24A"
WHITE = "FFFFFF"
INK = "22303F"
MUTED = "5B6B7C"
CARD = "F2F5F9"
LINE = "D6DFEA"
FONT = "Microsoft YaHei"

SW, SH = 13.333, 7.5
M = 0.62
TITLE_TOP = 0.38
RULE_Y = 1.50
BODY_TOP = 1.72
BODY_BOTTOM = 6.90
RIGHT_X = 5.55
RIGHT_W = SW - M - RIGHT_X


def cjk_len(s):
    return len(re.findall(r"[\u4e00-\u9fff]", s))


def parse_outline(path):
    with open(path, encoding="utf-8") as fh:
        text = fh.read()
    chunks = re.split(r"^## (P\d+)[ 　]*(.*)$", text, flags=re.M)
    out = {}
    for i in range(1, len(chunks), 3):
        pid, title, body = chunks[i], chunks[i + 1].strip(), chunks[i + 2]
        m = re.search(r"\*\*讲稿[^\n]*\*\*\s*\n+(.+)", body)
        notes = m.group(1).strip() if m else ""
        out[pid] = {"title": title, "notes": notes}
    return out


# ---------------------------------------------------------------- primitives
def set_run(run, size, color, bold=False, font=FONT):
    f = run.font
    f.size = Pt(size)
    f.bold = bold
    f.color.rgb = RGBColor.from_string(color)
    f.name = font
    rPr = run._r.get_or_add_rPr()
    ea = rPr.find(qn("a:ea"))
    if ea is None:
        ea = etree.SubElement(rPr, qn("a:ea"))
    ea.set("typeface", font)


def noshadow(shape):
    try:
        shape.shadow.inherit = False
    except Exception:
        pass


def rect(slide, x, y, w, h, fill=None, line=None, line_w=1.0, shape=MSO_SHAPE.RECTANGLE):
    shp = slide.shapes.add_shape(shape, Inches(x), Inches(y), Inches(w), Inches(h))
    noshadow(shp)
    if fill:
        shp.fill.solid()
        shp.fill.fore_color.rgb = RGBColor.from_string(fill)
    else:
        shp.fill.background()
    if line:
        shp.line.color.rgb = RGBColor.from_string(line)
        shp.line.width = Pt(line_w)
    else:
        shp.line.fill.background()
    shp.text_frame.word_wrap = True
    return shp


def shape_lines(shp, lines, align=PP_ALIGN.CENTER, anchor=MSO_ANCHOR.MIDDLE,
                pad=(0.08, 0.03)):
    tf = shp.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = Inches(pad[0])
    tf.margin_top = tf.margin_bottom = Inches(pad[1])
    tf.vertical_anchor = anchor
    for idx, item in enumerate(lines):
        text, size, color, bold = item
        p = tf.paragraphs[0] if idx == 0 else tf.add_paragraph()
        p.alignment = align
        p.line_spacing = 1.0
        set_run(p.add_run(), size, color, bold)
        p.runs[0].text = text
    return shp


def textbox(slide, x, y, w, h, anchor=MSO_ANCHOR.TOP):
    tb = slide.shapes.add_textbox(Inches(x), Inches(y), Inches(w), Inches(h))
    tf = tb.text_frame
    tf.word_wrap = True
    tf.margin_left = tf.margin_right = 0
    tf.margin_top = tf.margin_bottom = 0
    tf.vertical_anchor = anchor
    return tb


def bullets(slide, items, x, y, w, h, size=18, gap=12.0, color=INK,
            bullet_color=GOLD, line_spacing=1.18, anchor=MSO_ANCHOR.TOP):
    tb = textbox(slide, x, y, w, h, anchor)
    first = True
    for item in items:
        p = tb.text_frame.paragraphs[0] if first else tb.text_frame.add_paragraph()
        first = False
        p.alignment = PP_ALIGN.LEFT
        p.line_spacing = line_spacing
        p.space_after = Pt(gap)
        r1 = p.add_run()
        r1.text = "▪ "
        set_run(r1, size, bullet_color, True)
        r2 = p.add_run()
        r2.text = item
        set_run(r2, size, color, False)
    return tb


def add_pic(slide, path, x, y, w, h):
    pic = slide.shapes.add_picture(path, Inches(x), Inches(y), Inches(w), Inches(h))
    pic.name = os.path.basename(path)
    spPr = pic._element.spPr
    ln = etree.SubElement(spPr, qn("a:ln"))
    ln.set("w", "9525")
    fill = etree.SubElement(ln, qn("a:solidFill"))
    clr = etree.SubElement(fill, qn("a:srgbClr"))
    clr.set("val", LINE)
    return pic


def aspect(path):
    with Image.open(path) as im:
        return im.width / float(im.height)


def panel(slide, box, pad_l=0.06, pad=0.22):
    x0, y0, bw, bh = box
    left = x0 - pad_l
    top = max(y0 - pad, 1.60)
    right = x0 + bw + pad
    bottom = min(y0 + bh + pad, 6.90)
    shp = rect(slide, left, top, right - left, bottom - top, fill=CARD)
    shp.line.fill.background()
    return shp


def fit_row(slide, files, box, gap=0.14, valign="middle"):
    x0, y0, bw, bh = box
    aspects = [aspect(os.path.join(SHOTS, f)) for f in files]
    h = (bw - gap * (len(files) - 1)) / sum(aspects)
    if h > bh:
        h = bh
    widths = [h * a for a in aspects]
    total = sum(widths) + gap * (len(files) - 1)
    x = x0 + (bw - total) / 2.0
    y = y0 if valign == "top" else y0 + (bh - h) / 2.0
    for f, w in zip(files, widths):
        add_pic(slide, os.path.join(SHOTS, f), x, y, w, h)
        x += w + gap
    return h


def fit_grid(slide, files, box, cols, gap=0.14, vgap=0.16):
    x0, y0, bw, bh = box
    rows = [files[i:i + cols] for i in range(0, len(files), cols)]
    n = len(rows)
    rh = (bh - vgap * (n - 1)) / n
    y = y0
    for row in rows:
        fit_row(slide, row, (x0, y, bw, rh), gap=gap)
        y += rh + vgap


def notes(slide, text):
    tf = slide.notes_slide.notes_text_frame
    tf.text = text


def chrome(slide, prs, page, total, foot_left):
    """Title rule, footer, page number."""
    rect(slide, M, RULE_Y, 1.15, 0.055, fill=GOLD)
    textbox(slide, M, 6.98, 8.0, 0.34)
    ft = slide.shapes[-1].text_frame
    p = ft.paragraphs[0]
    set_run(p.add_run(), 18, MUTED)
    p.runs[0].text = foot_left
    tb = textbox(slide, SW - M - 1.4, 6.98, 1.4, 0.34)
    p2 = tb.text_frame.paragraphs[0]
    p2.alignment = PP_ALIGN.RIGHT
    set_run(p2.add_run(), 18, MUTED)
    p2.runs[0].text = "%02d / %d" % (page, total)


def title(slide, text, size=30, x=M, y=TITLE_TOP, w=None, h=1.05,
          color=NAVY, anchor=MSO_ANCHOR.MIDDLE):
    """Write into the slide's real title placeholder, so shapes.title is populated."""
    ph = slide.shapes.title
    ph.left, ph.top = Inches(x), Inches(y)
    ph.width = Inches(w if w is not None else SW - 2 * M)
    ph.height = Inches(h)
    tf = ph.text_frame
    tf.word_wrap = True
    tf.auto_size = MSO_AUTO_SIZE.NONE
    tf.margin_left = tf.margin_right = 0
    tf.margin_top = tf.margin_bottom = 0
    tf.vertical_anchor = anchor
    tf.clear()
    p = tf.paragraphs[0]
    p.alignment = PP_ALIGN.LEFT
    p.line_spacing = 1.05
    set_run(p.add_run(), size, color, True)
    p.runs[0].text = text
    return ph


def kpi_row(slide, items, x, y, w, h=0.95):
    n = len(items)
    gap = 0.16
    cw = (w - gap * (n - 1)) / n
    cx = x
    for num, label in items:
        shp = rect(slide, cx, y, cw, h, fill=CARD, line=LINE, line_w=0.75)
        shape_lines(shp, [(num, 26, NAVY, True), (label, 14, MUTED, False)],
                    pad=(0.06, 0.05))
        cx += cw + gap


def strip(slide, x, y, w, h, text, size=20, fill=NAVY, color=WHITE):
    shp = rect(slide, x, y, w, h, fill=fill)
    shape_lines(shp, [(text, size, color, True)], pad=(0.2, 0.04))
    return shp

# ---------------------------------------------------------------- slide specs
MAIN_TITLE = "人工智能“进社区”社区场景应用平台"

SPECS = [
    dict(n=1, kind="cover", images=["04-home-collector.png"]),
    dict(n=2, kind="cards", cards=[
        ("01", "收款分散", "卫生费、合作医疗、停车费多头收，款项易进个人账户，事后对不上账"),
        ("02", "抄表靠手", "各居民小组各记本子，抄表、核算、催缴全在线下完成"),
        ("03", "台账滞后", "租金无合同化台账，巡查照片散在个人手机里，事后补录"),
        ("04", "隐患无跟踪", "口头整改、微信群通知，谁在何时到了哪个片区没有记录"),
    ], strip="共同诉求：统一入口 · 统一账号 · 全程留痕 · 数据留在内网"),
    dict(n=3, kind="bullets_images", images=["02-demo-accounts.png"],
         bullets=[
             "7 个安卓角色：收款、抄表、小组会计、居民、承租方、巡查、联防",
             "6 大模块 + 智能体：收款、水电、租金、巡查台账、联防、村务咨询",
             "智能体五件事：答复可溯源、隐患分级、账单核对、台账问答、站内提醒",
             "工作台按角色动态生成；真实 7 账号均单角色，切换只到设计层",
             "四层数据安全：私有化内网、最小权限、不开放后台、操作留痕",
         ], bw=4.6),
    dict(n=4, kind="bullets_images", images=["59-profile.png"],
         bullets=[
             "我承担：29 页、角色路由、网络与鉴权、Design Token 组件库",
             "源码 82 个 Kotlin 文件 / 18,327 行，签名 release 包 12,385,648 字节",
             "交付：v0.8.4（versionCode 31）、接口接入说明、131 条测试用例",
             "安卓覆盖第 4 版契约 47 条业务接口，只按契约实现、不自造字段",
             "协作：邓仕琛后端（Spring Boot）、杨凯 PC 端（Vue 3 + Element Plus）",
         ], bw=6.2),
    dict(n=5, kind="bullets_diagram", bullets=[
        "Kotlin 2.0.21 + Compose（BOM 2024.10）+ Material 3，单 Activity",
        "网络 OkHttp 4.12 + kotlinx-serialization；不用 Retrofit",
        "分层：feature / ui / core 模型 / core 数据 / core 网络",
        "AppContainer 手工装配，不引 Hilt，少一层概念与编译时间",
        "三端一库：App ⇄ /api/v1 ⇄ PC；MySQL / Redis / 文件，全内网",
    ], bw=4.95),
    dict(n=6, kind="bullets_images", images=["53-server-home.png", "54-server-inbox.png"],
         bullets=[
             "一次登录按角色渲染：收款人员只有 2 个模块",
             "角色切换是设计能力：roles 多于一项时「我的」页给胶囊",
             "真实后端 7 个账号均单角色，多角色只作设计说明",
             "三块信息：今日概览、我的工作台、待办提醒（点条目直达）",
             "路由未注册落到统一空态页，不崩",
         ], bw=4.95),
    dict(n=7, kind="bullets_images", images=[
        "56-server-qr-real.png", "70-collection-qr-card.png",
        "58-collection-confirm-qr.png", "55-server-collection-items.png",
        "57-server-collection-records.png"], grid=1, bw=4.7,
         bullets=[
             "事项、账户、人员由 PC 配置下发，移动端只出示与查看",
             "一事项一码：二维码 + 事项编码 + 金额 + 收款方 + 类别",
             "收款码要素卡：码状态、账号尾号、今日笔数一次取回",
             "两个动作：保存收款码图片、转发给缴费人",
             "ZXing 3.5.3 本地生成，纠错 M、白边 1，不联网可直接扫",
         ]),
    dict(n=8, kind="bullets_images", images=[
        "67-accountant-workbench.png", "66-meter-reading-screen.png",
        "74-meter-chips-scroll.png", "75-electric-reading-price.png",
        "19-utility-mine.png"], grid=3, bw=4.75,
         bullets=[
             "管理侧：工作台进度 → 在线抄表 → 账单管理，抄表员只见抄表",
             "四步状态机：抄表 → 会计确认 → 推送 → 缴费，仅待确认可确认",
             "居民侧：我的账单 → 账单详情 → 缴费登记 → 缴费记录",
             "单价后端下发（水 3.80 元/吨、电 0.72 元/度），居民可核对",
             "推送只走站内提醒与待办，不依赖短信、微信",
         ]),
    dict(n=9, kind="bullets_images", images=["16-inspection-categories.png", "17-inspection-new.png"],
         bullets=[
             "四类巡查与频次：日常 / 1–3 个月 / 即时 / 专项",
             "现场取证：多图 + 文字 + 片区楼栋 + 地点，时间随提交入库",
             "隐患四类：通道占用、电线私拉、灭火器过期、违规住人",
             "三级色：低=信息、中=警示、高=危险；AI 只给建议、人复核",
             "编辑后经 savedStateHandle 回传，列表隐患计数即时正确",
         ], bw=5.6),
    dict(n=10, kind="bullets_images", images=["21-patrol-on-duty.png", "22-patrol-checkin.png"],
         bullets=[
             "五页串成一次值班：签到 → 打卡 → 上传 → 签退 → 我的记录",
             "签到自动带入时间、班次（早班 08:00–20:00）与值班片区",
             "打卡与上传累计计数，签退页汇总在岗时长与次数",
             "模块内单例状态：五页共享同一次值班，不会前后矛盾",
             "异常可勾选并填上报说明，形成发现—上报—留痕闭环",
         ], bw=5.6),
    dict(n=11, kind="bullets_images", images=["08-agent-chat.png"],
         bullets=[
             "三个入口都接真接口：/agent/consult、/patrol/suggest、/agent/todos",
             "答复带检索置信度与意图，引用条目（编号 / 标题）可点进详情",
             "未命中直接说「知识库没有匹配条目，建议转人工确认」",
             "隐患建议给类型、等级、置信度与命中词，采纳即回写表单",
             "待办看轨迹（CREATED → ACKED），领取后推到 PROCESSING",
         ], bw=8.2),
    dict(n=12, kind="bullets_images", images=["71-utility-reconciliation.png", "58-network-log.png"],
         bullets=[
             "契约第 4 版：2545 行，编号 1–108 + 追加 A1–A5，另加 /readyz",
             "47 条口径：23 条可直接联调 / 9 条组合路径 / 5 条未提供",
             "新增 33 条全是智能体，安卓可用 10 条已接 8 条，其余标 PC",
             "统一信封判成功不看 HTTP 码，Loadable 三态 + 权限码门控",
             "refresh 单飞、Idempotency-Key 600 秒、502/503/504 退避重试",
         ], bw=5.75),
    dict(n=13, kind="bullets_images", images=["61-release-workbench.png", "62-release-profile.png"],
         bullets=[
             "规模：82 个 .kt / 18,327 行，29 个业务页 + 登录、工作台、待办、我的",
             "交付包：community-ai-android-0.8.4-release.apk，12,385,648 字节",
             "签名：仓库内 keystore（RSA 2048、10000 天），SHA-256 e1b5ec67…",
             "release 与 debug 默认地址不同、签名不同不能覆盖、无 run-as",
             "未开 R8，优先「装了就一定能跑」；连不上给去连接设置入口",
         ], bw=6.0),
    dict(n=14, kind="bullets_diagram", bullets=[
        "部署：私有化内网，App 不内置公网域名，地址现场配置",
        "权限：前端按角色渲染 + 权限码，后端每请求再校验（40301）",
        "令牌：access 6 小时、refresh 30 天一次性轮换；退出即吊销",
        "文件：上传后取 300 秒短时 URL，下载即留痕",
        "审计：登录、查询、修改、导出由后端全量记录，可按人追溯",
    ], bw=5.5, layers=[
        ("01", "部署层", "私有化内网 · 地址现场配置"),
        ("02", "权限层", "按角色渲染 + 权限码 + 后端 40301"),
        ("03", "令牌层", "access 6 小时 · refresh 30 天轮换"),
        ("04", "审计层", "全量留痕 · 文件 300 秒短时链接"),
    ]),
    dict(n=15, kind="bullets_images_top", images=[
        "72-utility-offline-register.png", "73-utility-offline-no-order.png",
        "63-record-utility-workbench.png", "78-notify-banner.png"],
         bullets=[
             "七个后端账号逐个真机登录，install -r 覆盖升级、会话保留",
             "按权限码隐藏入口：巡查整改、联防签到、待抄户数逐块门控",
             "两个狠缺陷：账单 403 顶掉工作台、payer_phone 为 null 判失败",
             "0.7.1–0.8.4 收口：户号横排、提醒轮询、单价后端、智能体三组、口令内联与令牌加密",
             "0.8.4 账单：详情出单价 / 固定费 / 核算周期与「用量 × 单价 = 金额」，列表行出 × ¥3.80/吨",
             "用例 131 条（P0 58 / P1 39 / P2 34）：P0 全通过、crash 空",
         ]),
    dict(n=16, kind="closing", images=[
        "04-home-collector.png", "56-server-qr-real.png", "71-utility-reconciliation.png"],
         bullets=[
             "交付：7 角色 29 页、签名包 12,385,648 字节、47 条业务接口",
             "131 条用例、P0 58 条全通过；13 条写读链路真机实测",
             "三个收获：契约先行、抽象边界、角色驱动",
             "致谢：指导教师、邓仕琛（后端）、杨凯（PC 端）",
         ], strip="请老师批评指正"),
]


# ---------------------------------------------------------------- layouts
def slide_cover(slide, spec):
    rect(slide, 0, 0, 7.55, SH, fill=NAVY)
    rect(slide, 7.49, 0, 0.06, SH, fill=GOLD)
    tb = textbox(slide, 0.9, 1.02, 6.2, 0.4)
    set_run(tb.text_frame.paragraphs[0].add_run(), 18, GOLD, True)
    tb.text_frame.paragraphs[0].runs[0].text = "24-S5-204 · 课程设计答辩"
    title(slide, MAIN_TITLE, size=40, x=0.9, y=1.72, w=6.35, h=2.1,
          color=WHITE, anchor=MSO_ANCHOR.TOP)
    rect(slide, 0.9, 3.96, 1.5, 0.06, fill=GOLD)
    sub = textbox(slide, 0.9, 4.22, 6.3, 0.9)
    p = sub.text_frame.paragraphs[0]
    p.line_spacing = 1.2
    set_run(p.add_run(), 22, "C9D6E4", False)
    p.runs[0].text = "安卓移动端设计与实现（7 类角色 · 29 个页面）"
    info = textbox(slide, 0.9, 5.35, 6.3, 1.2)
    for i, line in enumerate(["组号 24-S5-204｜汇报人 开发者",
                              "指导教师（待填）｜2026 年 11 月"]):
        p = info.text_frame.paragraphs[0] if i == 0 else info.text_frame.add_paragraph()
        p.line_spacing = 1.35
        set_run(p.add_run(), 18, "AFC0D2", False)
        p.runs[0].text = line
    tag = textbox(slide, 0.9, 6.72, 6.3, 0.4)
    set_run(tag.text_frame.paragraphs[0].add_run(), 18, GOLD, True)
    tag.text_frame.paragraphs[0].runs[0].text = "Kotlin + Jetpack Compose｜私有化内网部署"
    box = (7.9, 0.55, SW - 0.55 - 7.9, 6.4)
    fit_row(slide, spec["images"], box)


def slide_cards(slide, spec):
    xs = [M, M + 6.14]
    ys = [BODY_TOP, BODY_TOP + 1.70]
    for idx, (num, head, body) in enumerate(spec["cards"]):
        x = xs[idx % 2]
        y = ys[idx // 2]
        rect(slide, x, y, 5.95, 1.52, fill=CARD, line=LINE, line_w=0.75)
        rect(slide, x + 0.2, y + 0.2, 0.62, 0.62, fill=NAVY)
        bad = slide.shapes[-1]
        shape_lines(bad, [(num, 18, WHITE, True)], pad=(0.02, 0.0))
        th = textbox(slide, x + 1.0, y + 0.16, 4.75, 0.45)
        p = th.text_frame.paragraphs[0]
        set_run(p.add_run(), 20, NAVY, True)
        p.runs[0].text = head
        bd = textbox(slide, x + 1.0, y + 0.64, 4.75, 0.78)
        p = bd.text_frame.paragraphs[0]
        p.line_spacing = 1.15
        set_run(p.add_run(), 18, INK, False)
        p.runs[0].text = body
    strip(slide, M, 5.42, SW - 2 * M, 0.8, spec["strip"])


def slide_bullets_images(slide, spec):
    bw = spec.get("bw", 4.95)
    bullets(slide, spec["bullets"], M, BODY_TOP, bw, BODY_BOTTOM - BODY_TOP)
    x0 = M + bw + 0.18
    box = (x0, BODY_TOP, SW - M - x0, BODY_BOTTOM - BODY_TOP)
    panel(slide, box)
    grid = spec.get("grid", len(spec["images"]))
    if grid >= len(spec["images"]):
        fit_row(slide, spec["images"], box)
    else:
        fit_grid(slide, spec["images"], box, cols=grid)


def slide_bullets_diagram(slide, spec):
    bw = spec.get("bw", 4.95)
    bullets(slide, spec["bullets"], M, BODY_TOP, bw, BODY_BOTTOM - BODY_TOP)
    x0 = M + bw + 0.22
    w = SW - M - x0
    if spec.get("layers"):
        h = 1.02
        gap = 0.22
        total = 4 * h + 3 * gap
        y = BODY_TOP + ((BODY_BOTTOM - BODY_TOP) - total) / 2.0
        for num, head, sub in spec["layers"]:
            shp = rect(slide, x0, y, w, h, fill=CARD, line=LINE, line_w=0.75)
            shape_lines(shp, [(head, 20, NAVY, True), (sub, 18, INK, False)],
                        align=PP_ALIGN.CENTER, pad=(0.12, 0.05))
            rect(slide, x0, y, 0.09, h, fill=GOLD)
            y += h + gap
        return
    bwid = (w - 2 * 0.42) / 3.0
    labels = ["安卓 App（Compose）", "后端 REST（/api/v1）", "PC 管理端（Vue 3）"]
    for i, lab in enumerate(labels):
        bx = x0 + i * (bwid + 0.42)
        shp = rect(slide, bx, BODY_TOP + 0.02, bwid, 0.92, fill=NAVY)
        shape_lines(shp, [(lab, 18, WHITE, True)], pad=(0.06, 0.03))
        if i < 2:
            rect(slide, bx + bwid + 0.08, BODY_TOP + 0.38, 0.26, 0.2,
                 fill=GOLD, shape=MSO_SHAPE.LEFT_RIGHT_ARROW)
    for i in range(3):
        cx = x0 + i * (bwid + 0.42) + bwid / 2.0 - 0.11
        rect(slide, cx, BODY_TOP + 0.98, 0.22, 0.26, fill=GOLD,
             shape=MSO_SHAPE.DOWN_ARROW)
    bar = rect(slide, x0, BODY_TOP + 1.28, w, 0.62, fill=CARD, line=LINE, line_w=0.75)
    shape_lines(bar, [("MySQL · Redis · 文件目录（全部内网）", 18, NAVY, True)],
                pad=(0.1, 0.03))
    layers = ["feature · 界面与导航", "ui · 组件与主题", "core · 会话语义模型",
              "core · 数据（Repository 接口）", "core · 网络（OkHttp + 信封）"]
    lh = 0.5
    lg = 0.12
    y = BODY_TOP + 2.12
    for lab in layers:
        shp = rect(slide, x0, y, w, lh, fill=WHITE, line=LINE, line_w=0.75)
        shape_lines(shp, [(lab, 18, INK, False)], pad=(0.14, 0.02))
        y += lh + lg


def slide_bullets_images_top(slide, spec):
    colw = 5.85
    bullets(slide, spec["bullets"][:3], M, BODY_TOP, colw, 2.55)
    bullets(slide, spec["bullets"][3:], M + colw + 0.35, BODY_TOP, colw, 2.55)
    box = (M, 4.55, SW - 2 * M, 2.30)
    panel(slide, box, pad_l=0.22)
    fit_row(slide, spec["images"], box)


def slide_closing(slide, spec):
    bullets(slide, spec["bullets"], M, BODY_TOP + 0.1, 5.95, 4.3)
    box = (6.95, 1.55, SW - M - 6.95, 4.55)
    panel(slide, box)
    fit_row(slide, spec["images"], box)
    strip(slide, M, 6.34, SW - 2 * M, 0.62, spec["strip"], size=20)


BUILDERS = {
    "cover": slide_cover,
    "cards": slide_cards,
    "bullets_images": slide_bullets_images,
    "bullets_diagram": slide_bullets_diagram,
    "bullets_images_top": slide_bullets_images_top,
    "closing": slide_closing,
}


def build():
    outline = parse_outline(OUTLINE)
    prs = Presentation()
    prs.slide_width = Inches(SW)
    prs.slide_height = Inches(SH)
    total = len(SPECS)
    blank = prs.slide_layouts[5]  # Title Only: keeps a real title placeholder
    for spec in SPECS:
        meta = outline["P%d" % spec["n"]]
        slide = prs.slides.add_slide(blank)
        if spec["kind"] == "cover":
            slide_cover(slide, spec)
        else:
            title(slide, meta["title"])
            chrome(slide, prs, spec["n"], total, "社区智治 · 安卓移动端 · 24-S5-204")
            BUILDERS[spec["kind"]](slide, spec)
        notes(slide, meta["notes"])
    prs.core_properties.title = "人工智能进社区社区场景应用平台 · 安卓移动端答辩"
    prs.core_properties.author = "开发者"
    prs.core_properties.subject = "24-S5-204 课程设计答辩"
    prs.save(OUT)
    print("saved %s  %d bytes" % (OUT, os.path.getsize(OUT)))

# ---------------------------------------------------------------- verification
FORBIDDEN = [r"待补", r"TODO(?!s)", r"[Ll]orem", r"[Xx]{3,}"]
EMU = 914400.0


def sha_map():
    import hashlib
    out = {}
    for f in sorted(os.listdir(SHOTS)):
        if f.lower().endswith(".png"):
            with open(os.path.join(SHOTS, f), "rb") as fh:
                out[hashlib.sha1(fh.read()).hexdigest()] = f
    return out


def est_height(tf, width_in):
    total = 0.0
    for p in tf.paragraphs:
        if not p.runs:
            continue
        size = max([r.font.size.pt for r in p.runs if r.font.size] or [18])
        ls = p.line_spacing if isinstance(p.line_spacing, float) else 1.0
        units = 0.0
        for r in p.runs:
            for ch in r.text:
                units += 1.0 if ord(ch) > 0x2E80 else 0.55
        cap = width_in / (size / 72.0)
        lines = max(1, int(math.ceil(units / cap)))
        total += lines * size / 72.0 * ls * 1.02
        if p.space_after is not None:
            total += p.space_after.pt / 72.0
    return total


def check_fit(prs):
    ok = True
    print()
    print("text fit / overlap check:")
    for idx, slide in enumerate(prs.slides, start=1):
        pics = [s for s in slide.shapes if s.shape_type == 13]
        for s in slide.shapes:
            if s.shape_type == 1 and idx != 1:  # cover is full-bleed, no footer
                if s.top / EMU + s.height / EMU > 6.97:
                    ok = False
                    print("FAIL shape in footer band p%d bottom=%.2f"
                          % (idx, s.top / EMU + s.height / EMU))
            if not (s.has_text_frame and s.text_frame.text.strip()):
                continue
            w = s.width / EMU
            h = s.height / EMU
            if w < 2.5:
                continue
            need = est_height(s.text_frame, w - 0.02)
            if need > h * 1.08:
                ok = False
                print("FAIL overflow p%d need %.2f > box %.2f  %r"
                      % (idx, need, h, s.text_frame.text[:26]))
            for p in pics:
                pl, pt = p.left / EMU, p.top / EMU
                pr, pb = pl + p.width / EMU, pt + p.height / EMU
                sl, st = s.left / EMU, s.top / EMU
                if (sl < pr and pl < sl + w and st < pb and pt < st + h):
                    ok = False
                    print("FAIL text/pic overlap p%d  %r" % (idx, s.text_frame.text[:20]))
    return ok


def verify():
    outline = parse_outline(OUTLINE)
    prs = Presentation(OUT)
    imgs = sha_map()
    ok = True
    print("file: %s  %d bytes (%.2f MB)" % (OUT, os.path.getsize(OUT),
                                            os.path.getsize(OUT) / 1048576.0))
    print("slide size: %.3f x %.3f in" % (prs.slide_width / EMU, prs.slide_height / EMU))
    print("slides: %d" % len(prs.slides))
    if len(prs.slides) != 16:
        ok = False
        print("FAIL slide count")
    rows = []
    all_text = []
    pages_with_pics = 0
    for idx, slide in enumerate(prs.slides, start=1):
        spec = SPECS[idx - 1]
        pics = [s for s in slide.shapes if s.shape_type == 13]
        names = []
        for p in pics:
            key = p.image.sha1
            names.append(imgs.get(key, "?" + key[:8]))
            l, t = p.left / EMU, p.top / EMU
            r, b = l + p.width / EMU, t + p.height / EMU
            inside = (l >= 0 and t >= 0 and r <= 13.333 + 1e-6 and b <= 7.5 + 1e-6)
            if not inside:
                ok = False
                print("FAIL pic outside slide on p%d: %s %.2f,%.2f,%.2f,%.2f"
                      % (idx, names[-1], l, t, r, b))
        if pics:
            pages_with_pics += 1
        # picture overlap
        for i in range(len(pics)):
            for j in range(i + 1, len(pics)):
                a, b2 = pics[i], pics[j]
                ax, ay = a.left, a.top
                bx, by = b2.left, b2.top
                if (ax < bx + b2.width and bx < ax + a.width and
                        ay < by + b2.height and by < ay + a.height):
                    ok = False
                    print("FAIL pic overlap p%d" % idx)
        texts = []
        min_sizes = []
        for s in slide.shapes:
            if s.has_text_frame and s.text_frame.text.strip():
                t = s.text_frame.text.strip()
                texts.append(t)
                for para in s.text_frame.paragraphs:
                    for run in para.runs:
                        if run.text.strip() and run.font.size:
                            min_sizes.append(run.font.size.pt)
                l, t0 = s.left / EMU, s.top / EMU
                r = l + s.width / EMU
                b = t0 + s.height / EMU
                if l < 0 or t0 < 0 or r > 13.34 or b > 7.51:
                    ok = False
                    print("FAIL textbox outside slide p%d: %r" % (idx, t[:20]))
        all_text.extend(texts)
        n = spec["n"]
        if n == 1:
            head = MAIN_TITLE
            have = MAIN_TITLE in "".join(texts)
        else:
            head = outline["P%d" % n]["title"]
            have = head in texts
        if not have:
            ok = False
            print("FAIL title missing p%d: %s" % (n, head))
        note = slide.notes_slide.notes_text_frame.text.strip()
        need = 20 if n == 1 else 40
        if len(note) < need:
            ok = False
            print("FAIL notes short p%d: %d" % (n, len(note)))
        nb = len(spec.get("bullets", spec.get("cards", [])))
        rows.append((n, head, nb, ",".join(names) if names else "—", len(note),
                     min(min_sizes) if min_sizes else 0))
    print("pages with pictures: %d" % pages_with_pics)
    if pages_with_pics < 10:
        ok = False
        print("FAIL fewer than 10 pages with pictures")
    blob = "\n".join(all_text)
    for bad in FORBIDDEN:
        if re.search(bad, blob):
            ok = False
            print("FAIL forbidden text: %r" % bad)
    size = os.path.getsize(OUT)
    if not (1048576 < size < 26214400):
        ok = False
        print("FAIL size out of range")
    print()
    print("%-3s %-46s %-5s %-6s %-6s %s" % ("pg", "title", "pts", "pics", "notes", "minpt"))
    for n, head, nb, names, nlen, mp in rows:
        print("%-3d %-46s %-5d %-6s %-6d %s" % (n, head[:44], nb, names[:28], nlen, mp))
        if n != 1 and (nb < 3 or nb > 6):
            ok = False
            print("FAIL bullet count p%d = %d" % (n, nb))
    print()
    print("bullets CJK length check (limit 40):")
    worst = []
    for spec in SPECS:
        items = spec.get("bullets") or [c[1] + c[2] for c in spec.get("cards", [])]
        for it in items:
            worst.append((cjk_len(it), len(it), it))
    worst.sort(reverse=True)
    for c, ln, it in worst[:5]:
        print("  cjk=%-3d chars=%-3d %s" % (c, ln, it[:34]))
    over = [w for w in worst if w[0] > 40]
    if over:
        ok = False
        print("FAIL %d bullets over 40 cjk" % len(over))
    if not check_fit(prs):
        ok = False
    print()
    print("RESULT: %s" % ("PASS" if ok else "FAIL"))
    return 0 if ok else 1


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "verify":
        sys.exit(verify())
    build()


