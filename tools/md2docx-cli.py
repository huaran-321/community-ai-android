
import re, sys, os
from docx import Document
from docx.shared import Pt, Cm, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.oxml.ns import qn

SRC = sys.argv[1] if len(sys.argv) > 1 else r"D:\AAA1\4\docs\课程设计报告-安卓端.md"
DST = sys.argv[2] if len(sys.argv) > 2 else r"D:\AAA1\4\docs\课程设计报告-安卓端.docx"

doc = Document()

# page setup A4
sec = doc.sections[0]
sec.page_width = Cm(21.0); sec.page_height = Cm(29.7)
sec.left_margin = Cm(2.8); sec.right_margin = Cm(2.6)
sec.top_margin = Cm(2.5); sec.bottom_margin = Cm(2.5)

def set_font(run, name, size, bold=False):
    run.font.name = name
    run.font.size = Pt(size)
    run.bold = bold
    rPr = run._element.get_or_add_rPr()
    rFonts = rPr.find(qn('w:rFonts'))
    if rFonts is None:
        rFonts = rPr.makeelement(qn('w:rFonts'), {})
        rPr.append(rFonts)
    rFonts.set(qn('w:eastAsia'), name)
    rFonts.set(qn('w:ascii'), name)
    rFonts.set(qn('w:hAnsi'), name)

normal = doc.styles['Normal']
normal.font.name = '宋体'
normal.font.size = Pt(10.5)
normal.element.rPr.rFonts.set(qn('w:eastAsia'), '宋体')
normal.paragraph_format.line_spacing = 1.5
normal.paragraph_format.space_after = Pt(3)

def add_para(text, style=None, size=10.5, bold=False, align=None, font='宋体', indent=True):
    p = doc.add_paragraph(style=style)
    p.paragraph_format.line_spacing = 1.5
    if indent and style is None:
        p.paragraph_format.first_line_indent = Pt(21)
    if align is not None:
        p.alignment = align
    # inline bold: **x**
    parts = re.split(r'(\*\*[^*]+\*\*)', text)
    for part in parts:
        if not part:
            continue
        if part.startswith('**') and part.endswith('**'):
            r = p.add_run(part[2:-2]); set_font(r, font, size, True)
            if not bold:
                r.bold = True
        else:
            r = p.add_run(part); set_font(r, font, size, bold)
    return p

lines = open(SRC, encoding='utf-8').read().split('\n')
i = 0
table_rows = []
def flush_table():
    global table_rows
    if not table_rows:
        return
    rows = [r for r in table_rows if not re.fullmatch(r'[\s\-:|]+', r)]
    table_rows = []
    if not rows:
        return
    cells = [[c.strip().replace('**','') for c in r.strip().strip('|').split('|')] for r in rows]
    ncol = max(len(r) for r in cells)
    tb = doc.add_table(rows=0, cols=ncol)
    tb.style = 'Table Grid'
    tb.alignment = WD_TABLE_ALIGNMENT.CENTER
    for ri, row in enumerate(cells):
        row = row + [''] * (ncol - len(row))
        wr = tb.add_row()
        for ci, val in enumerate(row):
            cell = wr.cells[ci]
            cell.text = ''
            para = cell.paragraphs[0]
            para.paragraph_format.line_spacing = 1.15
            para.paragraph_format.space_after = Pt(1)
            run = para.add_run(val)
            set_font(run, '宋体', 9, ri == 0)
    doc.add_paragraph()

while i < len(lines):
    line = lines[i].rstrip()
    if line.startswith('|'):
        table_rows.append(line); i += 1; continue
    flush_table()
    if not line.strip():
        i += 1; continue
    if line.startswith('# '):
        p = doc.add_heading(line[2:].strip(), level=0)
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        for r in p.runs:
            set_font(r, '黑体', 22, True); r.font.color.rgb = RGBColor(0,0,0)
        p.paragraph_format.space_before = Pt(24); p.paragraph_format.space_after = Pt(18)
    elif line.startswith('## '):
        doc.add_page_break()
        p = doc.add_heading(line[3:].strip(), level=1)
        for r in p.runs:
            set_font(r, '黑体', 16, True); r.font.color.rgb = RGBColor(0,0,0)
        p.paragraph_format.space_before = Pt(6); p.paragraph_format.space_after = Pt(10)
    elif line.startswith('### '):
        p = doc.add_heading(line[4:].strip(), level=2)
        for r in p.runs:
            set_font(r, '黑体', 13, True); r.font.color.rgb = RGBColor(0,0,0)
        p.paragraph_format.space_before = Pt(10); p.paragraph_format.space_after = Pt(6)
    elif line.startswith('> '):
        p = add_para(line[2:].strip(), size=10, indent=False)
        p.paragraph_format.left_indent = Pt(18)
        for r in p.runs:
            r.font.color.rgb = RGBColor(0x55, 0x55, 0x55)
    elif line.strip() == '---':
        pass
    elif line.startswith('!['):
        m = re.match(r'!\[[^\]]*\]\(([^)]+)\)', line)
        if m:
            img = os.path.normpath(os.path.join(os.path.dirname(SRC), m.group(1).strip()))
            if os.path.exists(img):
                pi = doc.add_paragraph(); pi.alignment = WD_ALIGN_PARAGRAPH.CENTER
                pi.paragraph_format.space_before = Pt(6); pi.paragraph_format.space_after = Pt(2)
                pi.add_run().add_picture(img, width=Cm(6.2))
            else:
                print('MISSING IMAGE', img)
    elif re.match(r'^图 \d+-\d+\u3000', line.strip()):
        p = doc.add_paragraph(); p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.space_after = Pt(10)
        set_font(p.add_run(line.strip()), '宋体', 9)
    elif line.startswith('    '):
        p = add_para(line.strip(), size=9, font='Consolas', indent=False)
        p.paragraph_format.line_spacing = 1.0
        p.paragraph_format.left_indent = Pt(18)
    elif re.match(r'^\d+\.\s', line.strip()) or line.strip().startswith('- '):
        txt = re.sub(r'^(\d+\.\s|-)', '', line.strip())
        p = add_para(txt, style='List Paragraph', indent=False)
        p.paragraph_format.left_indent = Pt(24)
        p.paragraph_format.first_line_indent = Pt(-12)
    else:
        add_para(line.strip())
    i += 1
flush_table()

# ---- 目录（Word 打开时自动更新）----
doc.add_page_break()
tp = doc.add_paragraph()
tp.alignment = WD_ALIGN_PARAGRAPH.CENTER
tr = tp.add_run('目　录'); set_font(tr, '黑体', 16, True)
from docx.oxml import OxmlElement
fp = doc.add_paragraph()
r1 = fp.add_run(); fc = OxmlElement('w:fldChar'); fc.set(qn('w:fldCharType'), 'begin'); r1._r.append(fc)
r2 = fp.add_run(); it = OxmlElement('w:instrText'); it.set(qn('xml:space'), 'preserve'); it.text = 'TOC \\o "1-2" \\h \\z \\u'; r2._r.append(it)
r3 = fp.add_run(); fs2 = OxmlElement('w:fldChar'); fs2.set(qn('w:fldCharType'), 'separate'); r3._r.append(fs2)
r4 = fp.add_run('（目录：在 Word 中按 Ctrl+A 后按 F9 可刷新页码）'); set_font(r4, '宋体', 10.5)
r5 = fp.add_run(); fe = OxmlElement('w:fldChar'); fe.set(qn('w:fldCharType'), 'end'); r5._r.append(fe)

settings = doc.settings.element
uf = settings.find(qn('w:updateFields'))
if uf is None:
    uf = OxmlElement('w:updateFields'); settings.append(uf)
uf.set(qn('w:val'), 'true')

doc.save(DST)

# verify
d2 = Document(DST)
print('paragraphs', len(d2.paragraphs), 'tables', len(d2.tables))
heads = [p.text for p in d2.paragraphs if p.text.startswith(('1 ','2 ','3 ','4 ','5 ','6 ','7 ','8 ','9 ','10 ','附录','参考文献','摘要','Abstract'))][:14]
print(heads)
print('first', d2.paragraphs[0].text[:40])
