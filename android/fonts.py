# Converts the website's Figtree (web/src/fonts/figtree-latin.woff2,
# a variable font) into the TTFs the native screens use (core/designsystem/src/main/res/font):
# the three weights the app uses, as static fonts, since Android before 8 can't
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
src = os.path.join(root, "web", "src", "fonts", "figtree-latin.woff2")
out = os.path.join(root, "android", "core", "designsystem", "src", "main", "res", "font")

# The website's weights: text a little over regular, a row's title and amount near semibold,
# headings and big figures near bold.
for weight, name in [(450, "figtree_regular"), (590, "figtree_medium"), (680, "figtree_semibold")]:
    font = TTFont(src)
    static = instancer.instantiateVariableFont(font, {"wght": weight})
    options = Options()
    options.layout_features = ["*"]
    subset = Subsetter(options)
    subset.populate(unicodes=list(static.getBestCmap()))
    subset.subset(static)
    static.flavor = None
    static.save(os.path.join(out, name + ".ttf"))
