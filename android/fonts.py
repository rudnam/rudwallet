# Converts the website's Hanken Grotesk (web/src/fonts/hanken-grotesk-latin.woff2,
# a variable font) into the TTFs the native screens use (core/designsystem/src/main/res/font):
# the three weights the app uses, as static fonts, since Android before 8 can't
# pick a weight from a variable font. Like the website, only Latin: other
# scripts (Japanese above all) come from the phone's own fonts. The bullet is
# left out too: this font's is square, and hidden amounts are round dots.
#
#   python3 -m venv /tmp/fonts && /tmp/fonts/bin/pip install fonttools brotli
#   /tmp/fonts/bin/python android/fonts.py
import os

from fontTools.subset import Options, Subsetter
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
src = os.path.join(root, "web", "src", "fonts", "hanken-grotesk-latin.woff2")
out = os.path.join(root, "android", "core", "designsystem", "src", "main", "res", "font")
BULLET = 0x2022

# The website's weights: text a little over regular, headings and figures a little over semibold.
for weight, name in [(450, "hanken_regular"), (530, "hanken_medium"), (640, "hanken_semibold")]:
    font = TTFont(src)
    static = instancer.instantiateVariableFont(font, {"wght": weight})
    options = Options()
    options.layout_features = ["*"]
    subset = Subsetter(options)
    subset.populate(unicodes=[c for c in static.getBestCmap() if c != BULLET])
    subset.subset(static)
    static.flavor = None
    static.save(os.path.join(out, name + ".ttf"))
