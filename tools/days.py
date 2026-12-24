#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Makes the 31 launcher icons with the day of the month: python tools/days.py OpenSans-Bold.ttf app/src/main/res
# Needs fonttools, and a font whose digits are drawn without overlapping parts: the themed icon cuts
# them out of the page with evenOdd, where an overlap would be filled again.
import os, sys
from fontTools.misc.transform import Transform
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

font, res = TTFont(sys.argv[1]), sys.argv[2]
glyphs, cmap = font.getGlyphSet(), font.getBestCmap()
PAGE = "M40,36h28a6,6 0 0 1 6,6v26a6,6 0 0 1 -6,6h-28a6,6 0 0 1 -6,-6v-26a6,6 0 0 1 6,-6z"
HEAD = "M34,42a6,6 0 0 1 6,-6h28a6,6 0 0 1 6,6v6h-40z"
RINGS = "M43,35.5a1.5,1.5 0 0 1 3,0v5a1.5,1.5 0 0 1 -3,0zM62,35.5a1.5,1.5 0 0 1 3,0v5a1.5,1.5 0 0 1 -3,0z"
HDR = '<?xml version="1.0" encoding="utf-8"?>\n<!-- SPDX-License-Identifier: GPL-3.0-or-later. Digits from Open Sans. Made by tools/days.py -->\n'
VECTOR = '''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
'''


def bounds(char):
    pen = BoundsPen(glyphs)
    glyphs[cmap[ord(char)]].draw(pen)
    return pen.bounds


def number(day, height, cy, gap):
    """The digits [height] tall, [gap] apart at their closest, in the middle of the page at [cy]."""
    top, bottom = bounds('1')[3], bounds('1')[1]
    scale = height / (top - bottom)
    x, placed = 0, []
    for char in str(day):
        left, _, right, _ = bounds(char)
        placed.append((char, x - left * scale))
        x += (right - left) * scale + gap
    start = 54 - (x - gap) / 2
    pen = SVGPathPen(glyphs, ntos=lambda n: ('%.2f' % n).rstrip('0').rstrip('.'))
    for char, dx in placed:
        glyphs[cmap[ord(char)]].draw(TransformPen(pen, Transform(scale, 0, 0, -scale, start + dx, cy + height / 2 + bottom * scale)))
    return pen.getCommands()


def save(name, text):
    with open(os.path.join(res, name), 'w') as out:
        out.write(text)


for day in range(1, 32):
    save(f'drawable/calendar_day_{day:02d}_foreground.xml', HDR + VECTOR + f'''    <path android:fillColor="#F4F1FF" android:pathData="{PAGE}" />
    <path android:fillColor="#6A60BE" android:pathData="{HEAD}" />
    <path android:fillColor="#FFD27A" android:pathData="{RINGS}" />
    <path android:fillColor="#2E2861" android:pathData="{number(day, 16, 61, 1.8)}" />
</vector>
''')
    # One colour has no header to leave room for: the number is larger, in the middle of the page.
    save(f'drawable/calendar_day_{day:02d}_monochrome.xml', HDR + VECTOR + f'''    <path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:pathData="{PAGE}{number(day, 18, 56, 2.2)}" />
    <path android:fillColor="#FFFFFF" android:pathData="{RINGS}" />
</vector>
''')
    save(f'drawable/calendar_day_{day:02d}.xml', f'''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/calendar_day_{day:02d}_foreground" />
    <monochrome android:drawable="@drawable/calendar_day_{day:02d}_monochrome" />
</adaptive-icon>
''')
items = ''.join(f'        <item>@drawable/calendar_day_{day:02d}</item>\n' for day in range(1, 32))
save('values/calendar_days.xml', f'''<?xml version="1.0" encoding="utf-8"?>
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
<resources>
    <!-- The launcher icon with each day of the month, for launchers that show the date (Escale) -->
    <array name="calendar_icons_dynamic" translatable="false">
{items}    </array>
</resources>
''')
