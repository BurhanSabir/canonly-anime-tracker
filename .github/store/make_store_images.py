"""Makes the images for the Google Play page from the pictures that the "Store images" workflow drew.

Usage: python3 make_store_images.py FOLDER_WITH_PICTURES CHROME_PATH
Needs: pip install playwright pillow. The results go to .github/store/images.
"""
import pathlib
import sys

from PIL import Image
from playwright.sync_api import sync_playwright

HERE = pathlib.Path(__file__).resolve().parent
ROOT = HERE.parent.parent
FONTS = ROOT / "app/src/main/res/font"
OUT = HERE / "images"
pictures = pathlib.Path(sys.argv[1]).resolve()

CSS = f"""
@font-face{{font-family:Display;src:url(file://{FONTS}/inter_display.ttf);font-weight:800}}
@font-face{{font-family:Text;src:url(file://{FONTS}/inter_semibold.ttf);font-weight:600}}
*{{box-sizing:border-box;margin:0}}
body{{font-family:Text;font-weight:600;overflow:hidden;-webkit-font-smoothing:antialiased}}
"""

MARK = """<svg viewBox="0 0 108 108" width="{0}" height="{0}">
<path d="M61.04,40.62 A18,18 0 1 0 61.04,67.38" fill="none" stroke="#fff" stroke-width="11"/>
<rect x="55" y="50.5" width="10.5" height="7" rx="3.5" fill="#FF6B3D"/>
<rect x="69.5" y="34" width="10" height="40" rx="4" fill="#FF6B3D"/></svg>"""

# file, words above it, where the picture starts (in its own pixels)
SHOTS = [
    ("1_home_night", "Know what to<br>watch next", 0),
    ("17_detail_full_night", "Skip the filler,<br>keep the story", 1690),
    ("7_watch_order_night", "Get the watch<br>order right", 0),
    ("5_calendar_night", "See when new<br>episodes air", 0),
    ("10_my_list_night", "One tap after<br>each episode", 0),
    ("11_for_you_night", "Picks from shows<br>you liked", 0),
]


def shot_html(name, words, top):
    width = 860
    scale = width / 1080
    return f"""<style>{CSS}
body{{width:1080px;height:1920px;background:#FF7E57;position:relative}}
h1{{font:800 104px/1.04 Display;letter-spacing:-4px;color:#15171C;padding:92px 0 0 110px}}
.phone{{position:absolute;left:{(1080 - width) // 2 - 16}px;top:400px;width:{width + 32}px;height:1700px;border-radius:76px;
background:#0B0B0D;padding:16px}}
.screen{{width:{width}px;height:1660px;border-radius:60px;overflow:hidden;position:relative;background:{'#1E1913' if top else '#15171C'}}}
.screen img{{position:absolute;left:0;top:{-top * scale:.0f}px;width:{width}px}}
</style><h1>{words}</h1><div class=phone><div class=screen><img src="file://{pictures}/{name}.png"></div></div>"""


ICON = f"<style>{CSS}body{{width:512px;height:512px;background:#0B0B0D}}svg{{display:block;transform:scale(1.32)}}</style>{MARK.format(512)}"

FEATURE = f"""<style>{CSS}
body{{width:1024px;height:500px;background:#15171C;color:#F1F2F5;position:relative}}
.name{{position:absolute;left:64px;top:52px;font:800 40px Display;letter-spacing:-1.5px;display:flex;align-items:center;gap:12px}}
.name i{{width:9px;height:9px;border-radius:5px;background:#FF7E57}} .name b{{width:9px;height:34px;border-radius:4px;background:#FF7E57;margin-left:-6px}}
h1{{position:absolute;left:62px;top:142px;font:800 82px/1.02 Display;letter-spacing:-3.4px}}
.map{{position:absolute;left:64px;top:380px;width:896px;height:44px;display:flex;align-items:center;gap:6px}}
.s{{height:44px;border-radius:7px;background:#FF7E57}} .f{{height:13px;border-radius:7px;background:#505663}}
.big{{position:absolute;right:66px;top:142px;font:800 168px/1 Display;letter-spacing:-9px;color:#FF7E57}}
</style><div class=name>Canonly<i></i><b></b></div><h1>Skip the filler.<br>Follow the story.</h1><div class=big>220</div>
<div class=map><div class=s style="width:96px"></div><div class=s style="width:292px"></div><div class=f style="width:20px"></div>
<div class=s style="width:12px"></div><div class=s style="width:112px"></div><div class=f style="width:20px"></div>
<div class=f style="flex:1"></div><div class=s style="width:14px"></div></div>"""

OUT.mkdir(exist_ok=True)
with sync_playwright() as p:
    browser = p.chromium.launch(executable_path=sys.argv[2], args=["--no-sandbox", "--allow-file-access-from-files"])

    def draw(html, width, height, file, alpha=False):
        source = OUT / "_page.html"
        source.write_text("<!doctype html><meta charset=utf-8>" + html)
        page = browser.new_page(viewport={"width": width, "height": height})
        page.goto(f"file://{source}")
        page.evaluate("document.fonts.ready")
        page.wait_for_timeout(300)
        page.screenshot(path=OUT / file)
        page.close()
        source.unlink()
        image = Image.open(OUT / file).convert("RGBA" if alpha else "RGB")
        assert image.size == (width, height)
        image.save(OUT / file, optimize=True)

    draw(ICON, 512, 512, "icon-512.png", alpha=True)
    draw(FEATURE, 1024, 500, "feature-graphic-1024x500.png")
    for number, (name, words, top) in enumerate(SHOTS, 1):
        draw(shot_html(name, words, top), 1080, 1920, f"screenshot-{number}.png")
    browser.close()
