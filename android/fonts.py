# Converts the website's Inter (web/src/fonts/inter-latin.woff2,
# a variable font) into the TTFs the native screens use (core/designsystem/src/main/res/font):
# the three weights the app uses, each drawn for the size it's used at, as static fonts, since Android before 8 can't
# pick a weight from a variable font. Like the website, only Latin: other
# scripts (Japanese above all) come from the phone's own fonts.
#
#   python3 -m venv /tmp/fonts && /tmp/fonts/bin/pip install fonttools brotli
#   /tmp/fonts/bin/python android/fonts.py
import os

from fontTools.subset import Options, Subsetter
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
src = os.path.join(root, "web", "src", "fonts", "inter-latin.woff2")
out = os.path.join(root, "android", "core", "designsystem", "src", "main", "res", "font")

# The website's weights: text a little over regular, a row's title and amount near semibold,
# headings and big figures semibold, drawn for larger sizes (opsz: Inter's shapes for text and for headings differ).
for weight, size, name in [(430, 16, "inter_regular"), (560, 17, "inter_medium"), (600, 28, "inter_semibold")]:
    font = TTFont(src)
    static = instancer.instantiateVariableFont(font, {"wght": weight, "opsz": size})
    options = Options()
    options.layout_features = ["*"]
    subset = Subsetter(options)
    subset.populate(unicodes=list(static.getBestCmap()))
    subset.subset(static)
    static.flavor = None
    static.save(os.path.join(out, name + ".ttf"))
