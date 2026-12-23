#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Makes the 31 launcher icons with the day of the month. Takes a folder with Etar's day paths
# (01.txt to 31.txt, the pathData of logo_calendar_dyn_day_NN.xml at v1.0.59) and app/src/main/res.
import re, sys, os
src, res = sys.argv[1], sys.argv[2]
PAGE = "M40,36h28a6,6 0 0 1 6,6v26a6,6 0 0 1 -6,6h-28a6,6 0 0 1 -6,-6v-26a6,6 0 0 1 6,-6z"
HEAD = "M34,42a6,6 0 0 1 6,-6h28a6,6 0 0 1 6,6v6h-40z"
RINGS = "M43,35.5a1.5,1.5 0 0 1 3,0v5a1.5,1.5 0 0 1 -3,0zM62,35.5a1.5,1.5 0 0 1 3,0v5a1.5,1.5 0 0 1 -3,0z"
HDR = '<?xml version="1.0" encoding="utf-8"?>\n<!-- SPDX-License-Identifier: GPL-3.0-or-later. Day numbers from Etar (LineageOS, Apache-2.0). Made by tools/days.py -->\n'
def tokens(d): return re.findall(r'[MLHVCZ]|-?\d*\.?\d+(?:e-?\d+)?', d)
def transform(d, f):
    out=[]; t=tokens(d); i=0; cmd=None; cx=cy=0
    xs=[];ys=[]
    while i<len(t):
        if re.match('[A-Z]',t[i]): cmd=t[i]; i+=1; out.append(cmd)
        if cmd=='Z': continue
        n={'M':2,'L':2,'C':6,'H':1,'V':1}[cmd]
        v=[float(x) for x in t[i:i+n]]; i+=n
        if cmd=='H': v=[f(v[0],cy)[0]] ; cx=None
        elif cmd=='V': v=[f(0,v[0])[1]]
        else:
            p=[]
            for k in range(0,n,2): p+=list(f(v[k],v[k+1]))
            v=p
        out.append(' '.join('%.3f'%x for x in v))
    return ' '.join(out)
def bbox(d):
    t=tokens(d); i=0; cmd=None; xs=[];ys=[]
    while i<len(t):
        if re.match('[A-Z]',t[i]): cmd=t[i]; i+=1
        if cmd=='Z': continue
        n={'M':2,'L':2,'C':6,'H':1,'V':1}[cmd]; v=[float(x) for x in t[i:i+n]]; i+=n
        if cmd=='H': xs.append(v[0])
        elif cmd=='V': ys.append(v[0])
        else: xs+=v[0::2]; ys+=v[1::2]
    return min(xs),max(xs),min(ys),max(ys)
S=0.68; CX, CY = 54, 61.3
for day in range(1,32):
    d=open(os.path.join(src,'%02d.txt'%day)).read().strip()
    x0,x1,y0,y1=bbox(d); mx,my=(x0+x1)/2,(y0+y1)/2
    f=lambda x,y:(CX+(x-mx)*S, CY+(y-my)*S)
    digits=transform(d,f)
    fg=HDR+f'''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#F4F1FF" android:pathData="{PAGE}" />
    <path android:fillColor="#6A60BE" android:pathData="{HEAD}" />
    <path android:fillColor="#FFD27A" android:pathData="{RINGS}" />
    <path android:fillColor="#2E2861" android:pathData="{digits}" />
</vector>
'''
    mono=HDR+f'''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#FFFFFF" android:fillType="evenOdd" android:pathData="{PAGE}{digits}" />
    <path android:fillColor="#FFFFFF" android:pathData="{RINGS}" />
</vector>
'''
    icon=f'''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/calendar_day_{day:02d}_foreground" />
    <monochrome android:drawable="@drawable/calendar_day_{day:02d}_monochrome" />
</adaptive-icon>
'''
    open(os.path.join(res,'drawable',f'calendar_day_{day:02d}_foreground.xml'),'w').write(fg)
    open(os.path.join(res,'drawable',f'calendar_day_{day:02d}_monochrome.xml'),'w').write(mono)
    open(os.path.join(res,'drawable',f'calendar_day_{day:02d}.xml'),'w').write(icon)
items=''.join(f'        <item>@drawable/calendar_day_{d:02d}</item>\n' for d in range(1,32))
open(os.path.join(res,'values','calendar_days.xml'),'w').write(f'''<?xml version="1.0" encoding="utf-8"?>
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->
<resources>
    <!-- The launcher icon with each day of the month, for launchers that show the date (Escale) -->
    <array name="calendar_icons_dynamic" translatable="false">
{items}    </array>
</resources>
''')
print('ok')
