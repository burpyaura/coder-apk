"""Apply the Coder rebrand to a freshly decoded apktool project (work/)."""
import glob
import os

W = os.environ.get("WORK", "work")
OLD = "com.aissistant.app"
NEW = "com.shadowplay.app"


def read(p):
    return open(p, encoding="utf-8").read()


def write(p, s):
    open(p, "w", encoding="utf-8").write(s)


# ---- 1) manifest: package + authority; class names stay com.aissistant.app.* ----
mp = f"{W}/AndroidManifest.xml"
s = read(mp)
s = s.replace(f'package="{OLD}"', f'package="{NEW}"', 1)
s = s.replace(f'android:authorities="{OLD}.attachments"',
              f'android:authorities="{NEW}.attachments"')
write(mp, s)
print("manifest ok")

# ---- 2) smali: dotted package string literals (const-string + .field literals) ----
n = 0
for f in glob.glob(f"{W}/smali/**/*.smali", recursive=True):
    s = read(f)
    if OLD not in s:
        continue
    out = []
    changed = False
    for line in s.splitlines(keepends=True):
        if OLD in line and ("const-string" in line or line.lstrip().startswith(".field")):
            line = line.replace(OLD, NEW)
            changed = True
            n += 1
        out.append(line)
    if changed:
        write(f, "".join(out))
print("smali literals replaced:", n)
assert n > 0

# ---- 3) theme: EMERALD preset -> mint (#3EE6B0), dark/light tints ----
ap = f"{W}/smali/com/aissistant/app/ui/theme/AppTheme$AccentPreset.smali"
s = read(ap)
# these three constants are unique to the EMERALD static initializer
for old, new in [("const v5, -0xf1c5d1", "const v5, -0xf1e0e6"),
                 ("const v6, -0x19090f", "const v6, -0x290a18"),
                 ("const v4, -0xef5c81", "const v4, -0xc11950")]:
    assert s.count(old) == 1, f"{old} count != 1"
    s = s.replace(old, new)
write(ap, s)
print("accent preset ok")

# ---- 4) theme: dark palette surfaces -> neutral blacks ----
tp = f"{W}/smali/com/aissistant/app/ui/theme/AppTheme$ThemePalette.smali"
s = read(tp)
i = s.find("iput p1, p0, Lcom/aissistant/app/ui/theme/AppTheme$ThemePalette;->bg:I")
assert i > 0
repl = [
    ("drawer", "-0xebebec", "-0xf6f6f6"),
    ("surfaceUser", "-0xd9d9da", "-0xeaeaea"),
    ("surfaceCard", "-0xe5e5e6", "-0xeeeeef"),
    ("surfaceElevated", "-0xdededf", "-0xe3e3e4"),
    ("toolBg", "-0xe9e7e4", "-0xf0edef"),
    ("border", "-0xcccccd", "-0xd9d9da"),
    ("divider", "-0xdbdbdc", "-0xe5e5e6"),
]
pos = i
for field, old, new in repl:
    anchor = f"iput p1, p0, Lcom/aissistant/app/ui/theme/AppTheme$ThemePalette;->{field}:I"
    k = s.find(anchor, i)
    assert k > pos, field
    c = s.rfind(f"const p1, {old}", i, k)
    assert c > 0, f"{field}: {old} not found before iput"
    s = s[:c] + f"const p1, {new}" + s[c + len(f"const p1, {old}"):]
    pos = c + len(f"const p1, {new}")
write(tp, s)
print("dark palette ok")

# ---- 5) colors.xml ----
cp = f"{W}/res/values/colors.xml"
s = read(cp)
for old, new in [("#ff3b82f6", "#ff3ee6b0"),
                 ("#ff0b1220", "#ff000000"),
                 ("#ff131c2b", "#ff111111"),
                 ("#ff93a0b8", "#ff9c9c9a"),
                 ("#ffe8edf7", "#ffe6e8ed"),
                 ("#ff1d1f25", "#ff000000")]:
    assert old in s, old
    s = s.replace(old, new)
write(cp, s)
print("colors.xml ok")

# ---- 6) app name -> Coder (all locales that define app_name) ----
for p in glob.glob(f"{W}/res/values*/strings.xml"):
    s = read(p)
    if '<string name="app_name">' in s:
        a = s.find('<string name="app_name">')
        b = s.find("</string>", a)
        s = s[:a] + '<string name="app_name">Coder' + s[b:]
        write(p, s)
        print("app_name ok:", p)

print("patch done")
