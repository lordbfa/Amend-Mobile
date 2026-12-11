"""Lists the classes in a release APK that call deprecated window APIs, with their original names
(from R8's mapping.txt). Usage: find_calls.py <dexdump output> <mapping.txt>"""
import re, sys
targets = ["Landroid/view/Window;.setStatusBarColor", "Landroid/view/Window;.setNavigationBarColor",
           "Landroid/view/WindowManager$LayoutParams;.layoutInDisplayCutoutMode",
           "Landroid/view/Window;.setNavigationBarDividerColor", "Landroid/view/Window;.setDecorFitsSystemWindows"]
cls = meth = None
hits = {}
for line in open(sys.argv[1], errors="replace"):
    m = re.search(r"Class descriptor\s*:\s*'L([^;]+);'", line)
    if m: cls = m.group(1).replace("/", "."); continue
    m = re.match(r"\s+name\s*:\s*'([^']+)'", line)
    if m: meth = m.group(1); continue
    for t in targets:
        if t in line:
            hits.setdefault((cls, meth), set()).add(t.split(".")[-1].split(";")[-1])
names = {}
cur = None
for line in open(sys.argv[2], errors="replace"):
    m = re.match(r"(\S+) -> (\S+):$", line)
    if m: cur = m.group(2); names[cur] = m.group(1)
for (c, mth), ts in sorted(hits.items(), key=lambda x: str(x)):
    print(f"{c}.{mth}  =  {names.get(c, '?')}  :  {', '.join(sorted(ts))}")
