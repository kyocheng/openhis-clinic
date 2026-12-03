#!/usr/bin/env python3
"""把脉云诊所 · 设置示图/布局缩略图 SVG 生成器（可重复执行）"""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "Code/medical2.0/client/src/assets/brand"
FONT = "PingFang SC, Hiragino Sans GB, Microsoft YaHei, sans-serif"
PRIMARY = "#018cb7"
DEEP = "#0b3d4c"
MIST = "#eaf6f9"
AQUA = "#8fd3e0"
WARM = "#f2a65a"

DEFS = f"""
<defs>
  <linearGradient id="bg" x1="0" y1="0" x2="900" y2="540" gradientUnits="userSpaceOnUse">
    <stop offset="0" stop-color="#f8fcfd"/><stop offset="1" stop-color="#dceff4"/>
  </linearGradient>
  <linearGradient id="btn" x1="0" y1="0" x2="0" y2="40" gradientUnits="userSpaceOnUse">
    <stop offset="0" stop-color="#0196c1"/><stop offset="1" stop-color="#01749b"/>
  </linearGradient>
  <filter id="sh" x="-20%" y="-20%" width="140%" height="140%">
    <feDropShadow dx="0" dy="6" stdDeviation="10" flood-color="#0b3d4c" flood-opacity="0.14"/>
  </filter>
</defs>
"""


def text(x, y, s, size=14, fill=DEEP, weight="400", anchor="start", opacity=1):
    return (
        f'<text x="{x}" y="{y}" font-family="{FONT}" font-size="{size}" '
        f'font-weight="{weight}" fill="{fill}" text-anchor="{anchor}" opacity="{opacity}">{s}</text>'
    )


def browser_bar(title="把脉云诊所"):
    return f"""
<rect x="0" y="0" width="900" height="48" fill="#e7f3f6"/>
<circle cx="20" cy="24" r="5" fill="#f2a65a"/><circle cx="38" cy="24" r="5" fill="#8fd3e0"/><circle cx="56" cy="24" r="5" fill="#018cb7" opacity=".45"/>
<rect x="78" y="8" width="250" height="36" rx="9" fill="#ffffff"/>
<rect x="92" y="18" width="16" height="16" rx="4" fill="{PRIMARY}"/>
<path d="M95 27h3l1.4-3.4 2 6.8 1.6-4 1.4 1.1h2.6" fill="none" stroke="#fff" stroke-width="1.1" stroke-linecap="round" stroke-linejoin="round"/>
{text(116, 31, title, 14, DEEP, "500")}
"""


def login_ui(show_brand=True):
    return f"""
<rect x="0" y="48" width="900" height="492" fill="url(#bg)"/>
<circle cx="80" cy="130" r="52" fill="none" stroke="{PRIMARY}" stroke-width="1.2" opacity=".14"/>
<circle cx="80" cy="130" r="76" fill="none" stroke="{PRIMARY}" stroke-width="1" opacity=".08"/>
<path d="M0 402h120l20-26 26 62 22-46 18 10h694" fill="none" stroke="{AQUA}" stroke-width="2.2" opacity=".65"/>
<rect x="180" y="150" width="270" height="300" rx="16" fill="#ffffff" filter="url(#sh)"/>
<g>
  <rect x="406" y="174" width="38" height="38" rx="11" fill="{PRIMARY}"/>
  <path d="M412 193h5l2.2-5.4 3.4 11 2.8-6.6 2.2 1.8h7.4" fill="none" stroke="#fff" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/>
  {text(425, 244, "欢迎回来", 19, DEEP, "600", "middle")}
  {text(425, 266, "登录把脉云诊所，开始今天的门诊", 11, "#5f7a83", "400", "middle")}
  <rect x="212" y="296" width="206" height="26" rx="7" fill="#f7fbfc" stroke="#d9edf2"/>
  <rect x="212" y="334" width="206" height="26" rx="7" fill="#f7fbfc" stroke="#d9edf2"/>
  <rect x="212" y="372" width="206" height="30" rx="8" fill="url(#btn)"/>
  {text(315, 391, "登 录", 11, "#ffffff", "500", "middle")}
</g>
{('<rect x="40" y="82" width="30" height="30" rx="9" fill="' + PRIMARY + '"/><path d="M45 99h4l1.8-4.4 2.8 9 2.2-5 1.8 1.4h6" fill="none" stroke="#fff" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round"/>' + text(80, 102, "把脉云诊所", 20, DEEP, "600") + text(80, 120, "给诊所把把脉", 11, "#5f7a83")) if show_brand else ""}
"""


def home_ui():
    return f"""
<rect x="0" y="48" width="900" height="492" fill="#f2f8fa"/>
<rect x="0" y="48" width="900" height="52" fill="{PRIMARY}"/>
<rect x="24" y="58" width="152" height="32" rx="9" fill="#ffffff"/>
<rect x="32" y="64" width="20" height="20" rx="6" fill="{PRIMARY}"/>
<path d="M36 74h3.4l1.6-3.8 2.4 7.6 2-4.6 1.6 1.2h3.4" fill="none" stroke="#fff" stroke-width="1.1" stroke-linecap="round" stroke-linejoin="round"/>
{text(60, 79, "把脉云诊所", 13, DEEP, "600")}
<rect x="210" y="64" width="54" height="8" rx="4" fill="#ffffff" opacity=".8"/>
<rect x="278" y="64" width="54" height="8" rx="4" fill="#ffffff" opacity=".55"/>
<rect x="346" y="64" width="54" height="8" rx="4" fill="#ffffff" opacity=".55"/>
<rect x="0" y="100" width="170" height="440" fill="{DEEP}"/>
<rect x="24" y="126" width="122" height="10" rx="5" fill="#ffffff" opacity=".45"/>
<rect x="24" y="154" width="100" height="8" rx="4" fill="#ffffff" opacity=".28"/>
<rect x="24" y="178" width="112" height="8" rx="4" fill="#ffffff" opacity=".28"/>
<rect x="24" y="202" width="92" height="8" rx="4" fill="#ffffff" opacity=".28"/>
<rect x="24" y="226" width="104" height="8" rx="4" fill="#ffffff" opacity=".28"/>
<rect x="194" y="126" width="240" height="140" rx="12" fill="#ffffff" stroke="#d9edf2"/>
<rect x="458" y="126" width="240" height="140" rx="12" fill="#ffffff" stroke="#d9edf2"/>
<rect x="194" y="292" width="504" height="180" rx="12" fill="#ffffff" stroke="#d9edf2"/>
<path d="M218 408c50 0 60-52 96-52s50 64 92 64 54-36 90-36 44 24 80 24" fill="none" stroke="{AQUA}" stroke-width="3"/>
{text(212, 152, "今日门诊", 13, DEEP, "600")}
{text(476, 152, "待发药", 13, DEEP, "600")}
{text(212, 318, "门诊趋势", 13, DEEP, "600")}
"""


def highlight(x, y, w, h):
    return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="8" fill="none" stroke="{WARM}" stroke-width="3" stroke-dasharray="8 6"/>'


def label(title, desc):
    return f"""
<rect x="0" y="494" width="900" height="46" fill="#ffffff" opacity=".92"/>
{text(28, 521, title, 16, DEEP, "600")}
{text(150, 521, desc, 12, "#5f7a83")}
"""


def help_svg(name, body, hl, title, desc, extra=""):
    svg = (
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 900 540" role="img" '
        f'aria-label="{title}">{DEFS}{body}{hl}{extra}{label(title, desc)}</svg>\n'
    )
    (OUT / "help" / f"{name}.svg").write_text(svg, encoding="utf-8")


def build_help():
    # 项目 logo：登录页左上角
    body = browser_bar() + login_ui()
    help_svg(
        "project-logo",
        body,
        highlight(34, 78, 220, 58),
        "项目 logo",
        "登录页左上角标题旁，建议 174×32 透明 PNG/SVG",
    )
    # 登录框 logo：卡片标题上方
    body = browser_bar() + login_ui()
    help_svg(
        "login-logo",
        body,
        highlight(396, 164, 58, 58),
        "登录框 logo",
        "登录卡片标题上方，建议 152×28 透明 PNG/SVG",
    )
    # 系统主页 logo：首页 header
    body = browser_bar() + home_ui()
    help_svg(
        "sys-logo",
        body,
        highlight(18, 54, 166, 42),
        "系统主页 logo",
        "首页顶部/侧边栏，建议 170×30 透明 PNG/SVG",
    )
    # favicon：浏览器标签
    body = browser_bar() + login_ui(show_brand=False)
    callout = f"""
<rect x="596" y="300" width="250" height="150" rx="14" fill="#ffffff" stroke="#d9edf2" filter="url(#sh)"/>
<rect x="620" y="326" width="62" height="62" rx="16" fill="{PRIMARY}"/>
<path d="M632 357h9l4-10 6 20 5-12 4 2h12" fill="none" stroke="#fff" stroke-width="3.4" stroke-linecap="round" stroke-linejoin="round"/>
{text(700, 350, "浏览器标签页图标", 13, DEEP, "600")}
{text(700, 372, "16×16 / 32×32 / 48×48", 11, "#5f7a83")}
{text(700, 394, "推荐 ICO，自动适配高分屏", 11, "#5f7a83")}
<path d="M612 188 L596 300" stroke="{WARM}" stroke-width="2" stroke-dasharray="5 4"/>
"""
    help_svg(
        "favicon",
        body,
        highlight(88, 14, 26, 24),
        "网站图标",
        "浏览器标签页 favicon，建议 16/32/48 多尺寸 ICO",
        callout,
    )
    # 登录背景：整页
    body = browser_bar() + login_ui()
    help_svg(
        "login-bg",
        body,
        highlight(6, 54, 888, 430),
        "登录页背景图",
        "整页铺满、居中裁切，建议 2560×1440 JPG",
    )
    # 登录配图：左右分栏
    body = browser_bar() + f"""
<rect x="0" y="48" width="900" height="492" fill="url(#bg)"/>
<rect x="120" y="150" width="660" height="300" rx="16" fill="#ffffff" filter="url(#sh)"/>
<rect x="120" y="150" width="380" height="300" rx="16" fill="{PRIMARY}"/>
<path d="M150 330h80l24-40 34 96 28-68 22 12h160" fill="none" stroke="#ffffff" stroke-width="4" stroke-linecap="round" stroke-linejoin="round" opacity=".85"/>
<rect x="540" y="200" width="200" height="30" rx="7" fill="#f7fbfc" stroke="#d9edf2"/>
<rect x="540" y="244" width="200" height="30" rx="7" fill="#f7fbfc" stroke="#d9edf2"/>
<rect x="540" y="288" width="200" height="34" rx="8" fill="url(#btn)"/>
{text(640, 310, "登 录", 12, "#fff", "500", "middle")}
"""
    help_svg(
        "login-graph",
        body,
        highlight(116, 146, 388, 308),
        "登录框配图",
        "左右分栏布局的配图区，建议 690×500 JPG",
    )
    # 系统简称：浏览器标签标题
    body = browser_bar() + login_ui(show_brand=False)
    callout = f"""
<rect x="596" y="300" width="250" height="126" rx="14" fill="#ffffff" stroke="#d9edf2" filter="url(#sh)"/>
<rect x="620" y="322" width="34" height="34" rx="9" fill="{PRIMARY}"/>
<path d="M627 339h6l2.4-5.6 3.6 11 3-6.6 2.4 1.8h8" fill="none" stroke="#fff" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/>
{text(666, 338, "把脉云诊所", 14, DEEP, "600")}
{text(620, 382, "浏览器标题与页签，4–8 个字最佳", 11, "#5f7a83")}
{text(620, 402, "也会用于首页标题兜底", 11, "#5f7a83")}
"""
    help_svg(
        "sys-abbr",
        body,
        highlight(78, 8, 250, 36),
        "系统简称",
        "浏览器标题/页签显示，建议 4–8 个字",
        callout,
    )
    # 系统名称：登录页标题
    body = browser_bar() + login_ui()
    help_svg(
        "sys-name",
        body,
        highlight(78, 86, 158, 34),
        "系统名称",
        "登录页左上角标题，建议 4–8 个字",
    )


def thumb_svg(name, body, folder="layout"):
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 120">{body}</svg>\n'
    (OUT / folder / f"{name}.svg").write_text(svg, encoding="utf-8")


def build_thumbs():
    def frame(inner):
        return (
            f'<rect x="0" y="0" width="120" height="120" rx="14" fill="{MIST}"/>'
            f'<rect x="10" y="10" width="100" height="100" rx="9" fill="#ffffff" stroke="#d9edf2"/>'
            f"{inner}"
        )

    thumb_svg(
        "simple-center",
        frame(
            f'<rect x="10" y="26" width="100" height="68" fill="url(#bg)"/>'
            f'<path d="M10 76h24l6-9 6 18 6-11 5 2h37" fill="none" stroke="{AQUA}" stroke-width="1.6"/>'
            f'<rect x="40" y="38" width="40" height="46" rx="5" fill="#ffffff" stroke="#d9edf2"/>'
            f'<rect x="52" y="46" width="16" height="3" rx="1.5" fill="{DEEP}" opacity=".8"/>'
            f'<rect x="48" y="56" width="24" height="6" rx="3" fill="#f7fbfc" stroke="#d9edf2"/>'
            f'<rect x="48" y="66" width="24" height="6" rx="3" fill="#f7fbfc" stroke="#d9edf2"/>'
            f'<rect x="48" y="76" width="24" height="6" rx="3" fill="{PRIMARY}"/>'
        ),
    )
    thumb_svg(
        "left-graph",
        frame(
            f'<rect x="24" y="28" width="72" height="64" rx="5" fill="#ffffff" stroke="#d9edf2"/>'
            f'<rect x="24" y="28" width="40" height="64" rx="5" fill="{PRIMARY}"/>'
            f'<path d="M30 68h8l4-7 5 15 4-10 4 2h9" fill="none" stroke="#fff" stroke-width="1.6" opacity=".9"/>'
            f'<rect x="72" y="40" width="18" height="4" rx="2" fill="#e7f3f6"/>'
            f'<rect x="72" y="50" width="18" height="8" rx="3" fill="#f7fbfc" stroke="#d9edf2"/>'
            f'<rect x="72" y="62" width="18" height="8" rx="3" fill="#f7fbfc" stroke="#d9edf2"/>'
            f'<rect x="72" y="74" width="18" height="8" rx="3" fill="{PRIMARY}"/>'
        ),
    )
    thumb_svg(
        "right-graph",
        frame(
            f'<rect x="24" y="28" width="72" height="64" rx="5" fill="#ffffff" stroke="#d9edf2"/>'
            f'<rect x="56" y="28" width="40" height="64" rx="5" fill="{PRIMARY}"/>'
            f'<path d="M62 68h8l4-7 5 15 4-10 4 2h9" fill="none" stroke="#fff" stroke-width="1.6" opacity=".9"/>'
            f'<rect x="30" y="40" width="18" height="4" rx="2" fill="#e7f3f6"/>'
            f'<rect x="30" y="50" width="18" height="8" rx="3" fill="#f7fbfc" stroke="#d9edf2"/>'
            f'<rect x="30" y="62" width="18" height="8" rx="3" fill="#f7fbfc" stroke="#d9edf2"/>'
            f'<rect x="30" y="74" width="18" height="8" rx="3" fill="{PRIMARY}"/>'
        ),
    )
    thumb_svg(
        "up-down",
        frame(
            f'<rect x="14" y="14" width="92" height="14" rx="4" fill="{PRIMARY}"/>'
            f'<rect x="20" y="19" width="18" height="4" rx="2" fill="#ffffff"/>'
            f'<rect x="14" y="34" width="92" height="62" rx="4" fill="#f4fafb"/>'
            f'<rect x="22" y="42" width="34" height="22" rx="3" fill="#ffffff" stroke="#d9edf2"/>'
            f'<rect x="62" y="42" width="34" height="22" rx="3" fill="#ffffff" stroke="#d9edf2"/>'
            f'<rect x="22" y="70" width="74" height="18" rx="3" fill="#ffffff" stroke="#d9edf2"/>'
        ),
        folder="style",
    )
    thumb_svg(
        "left-right",
        frame(
            f'<rect x="14" y="14" width="92" height="12" rx="3" fill="{PRIMARY}"/>'
            f'<rect x="14" y="26" width="24" height="70" rx="3" fill="{DEEP}"/>'
            f'<rect x="44" y="26" width="62" height="70" rx="3" fill="#f4fafb"/>'
            f'<rect x="54" y="46" width="20" height="3" rx="1.5" fill="{DEEP}" opacity=".7"/>'
            f'<rect x="50" y="56" width="40" height="8" rx="3" fill="#ffffff" stroke="#d9edf2"/>'
            f'<rect x="50" y="66" width="40" height="8" rx="3" fill="#ffffff" stroke="#d9edf2"/>'
        ),
        folder="style",
    )


if __name__ == "__main__":
    build_help()
    build_thumbs()
    print("generated", len(list((OUT / "help").glob("*.svg"))), "help svgs")
    print("generated", len(list((OUT / "layout").glob("*.svg"))), "layout svgs")
    print("generated", len(list((OUT / "style").glob("*.svg"))), "style svgs")
