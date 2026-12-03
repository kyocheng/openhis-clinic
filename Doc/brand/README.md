# 把脉云诊所 · 品牌视觉源文件

本目录存放登录页与系统图片资源的**可复现源文件**；生产资源在
`Code/medical2.0/client/src/assets/brand/`。

## 设计 tokens

| 用途 | 值 |
| --- | --- |
| 主色 | `#018CB7` |
| 深色标题/正文 | `#0B3D4C` / `#12333D` |
| 雾面浅青 | `#EAF6F9` |
| 浅青装饰 | `#8FD3E0` |
| 暖色点缀 | `#F2A65A` |
| 次要文字 | `#5F7A83` |
| 字体 | `PingFang SC, Hiragino Sans GB, Microsoft YaHei, sans-serif` |

## 文件

| 文件 | 用途 |
| --- | --- |
| `login-bg.html` | 登录页 2560×1440 背景构图 |
| `login-panel.html` | 登录页 1380×1000 配图构图 |
| `favicon.html` | 512×512 透明 favicon 源 |
| `generate-svgs.py` | 8 张设置示图、3 张布局缩略图、2 张风格缩略图的生成器 |
| `brand-mark.svg` | 品牌标记源（同时复制到生产目录） |
| `brand-logo.svg` | 首页横版 logo 源（同时复制到生产目录） |

## 重新生成

```bash
CHROME="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

# 背景与配图
"$CHROME" --headless --disable-gpu --no-sandbox --hide-scrollbars --no-first-run \
  --user-data-dir=/tmp/dsh-brand --window-size=2560,1440 \
  --screenshot=/tmp/login-bg.png "file://$PWD/Doc/brand/login-bg.html"
"$CHROME" --headless --disable-gpu --no-sandbox --hide-scrollbars --no-first-run \
  --user-data-dir=/tmp/dsh-brand --window-size=1380,1000 \
  --screenshot=/tmp/login-panel.png "file://$PWD/Doc/brand/login-panel.html"

# favicon（透明底）
"$CHROME" --headless --disable-gpu --no-sandbox --hide-scrollbars --no-first-run \
  --user-data-dir=/tmp/dsh-brand --default-background-color=00000000 \
  --window-size=512,512 --screenshot=/tmp/favicon.png "file://$PWD/Doc/brand/favicon.html"

# JPEG 压缩 + favicon ICO
python3 - <<'PY'
from PIL import Image
for src, dst in [("/tmp/login-bg.png", "Code/medical2.0/client/src/assets/brand/login-bg.jpg"),
                 ("/tmp/login-panel.png", "Code/medical2.0/client/src/assets/brand/login-panel.jpg")]:
    Image.open(src).convert("RGB").save(dst, "JPEG", quality=84,
        optimize=True, progressive=True, subsampling=2)
im = Image.open("/tmp/favicon.png").convert("RGBA")
im.save("Code/medical2.0/client/src/assets/brand/favicon.ico",
        sizes=[(16,16),(32,32),(48,48)])
PY

# 示图/缩略图
python3 Doc/brand/generate-svgs.py
```

## 体积基线

- `login-bg.jpg` ≤ 320KB（当前约 150KB）
- `login-panel.jpg` ≤ 180KB（当前约 70KB）
- `favicon.ico` ≤ 8KB（当前约 5.4KB）
- 15 个 SVG 合计 ≤ 120KB

所有图形均为原创矢量/CSS 构图，不含图库水印与版权文字。
