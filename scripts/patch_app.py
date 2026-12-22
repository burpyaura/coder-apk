"""Apply the Coder rebrand to a freshly decoded apktool project (work/)."""
import glob
import os
import stat

W = os.environ.get("WORK", "work")
OLD = "com.aissistant.app"
NEW = "com.shadowplay.app"


def read(p):
    return open(p, encoding="utf-8").read()


def write(p, s):
    open(p, "w", encoding="utf-8").write(s)


def replace_once(path, old, new):
    s = read(path)
    assert old in s, f"pattern not found in {path}: {old!r}"
    write(path, s.replace(old, new, 1))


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
    # find the const p1 line just above this iput (same dark block)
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

# ---- 7) redesigned Settings screen: new strings + delegate to CoderSettings ----
CODER_STRINGS_EN = {
    "coder_models_providers": "Models &amp; providers",
    "coder_system_status": "System status",
    "coder_providers_count": "%1$d providers",
    "coder_theme": "Theme",
    "coder_accent_color": "Accent color",
    "coder_language": "Language",
    "coder_thinking": "Thinking",
    "coder_timeout": "Timeout",
    "coder_temperature": "Temperature",
    "coder_run_safe": "Run safe commands",
    "coder_auto_switch": "Auto-switch model",
    "coder_section_agent": "Agent",
    "coder_section_fast_ui": "Fast UI Accelerator",
    "coder_enable_accel": "Enable accelerator",
    "coder_base_url": "Base URL",
    "coder_model": "Model",
    "coder_api_key": "API key",
    "coder_test_connection": "Test connection",
    "coder_custom_instructions": "Custom instructions",
    "coder_reference_history": "Reference chat history",
    "coder_section_privacy": "Privacy &amp; storage",
    "coder_password_open": "Password on app open",
    "coder_clean_storage": "Clean storage",
    "coder_value_not_set": "Not set",
    "coder_seconds": "%1$d s",
    "coder_desc_haptics": "Vibrate on taps and actions.",
    "coder_desc_auto_switch": "Use the next enabled model when connection fails.",
    "coder_desc_fast_ui": "Speed up app navigation with a structured UI endpoint.",
    "coder_desc_app_lock": "Ask for your password when the app opens.",
    "coder_test_prompt": "Tap to test",
    "coder_timeout_hint": "Enter a whole number from 20 to 1800 seconds.",
    "coder_temp_hint": "Enter a whole number from 0 to 100.",
    "coder_err_timeout": "Enter a number from 20 to 1800.",
    "coder_err_temperature": "Enter a number from 0 to 100.",
    "coder_err_url": "Enter a valid http:// or https:// URL.",
    "coder_err_required": "This field is required.",
    "coder_err_apikey": "API key cannot contain spaces.",
    "coder_err_long": "Maximum 4000 characters.",
    "coder_color_emerald": "Mint",
    "coder_color_slate": "Slate",
    "coder_color_indigo": "Indigo",
    "coder_color_amber": "Amber",
    "coder_color_rose": "Rose",
    "coder_color_violet": "Violet",
}
CODER_STRINGS_IN = {
    "coder_models_providers": "Model &amp; penyedia",
    "coder_system_status": "Status sistem",
    "coder_providers_count": "%1$d penyedia",
    "coder_theme": "Tema",
    "coder_accent_color": "Warna aksen",
    "coder_language": "Bahasa",
    "coder_thinking": "Thinking",
    "coder_timeout": "Timeout",
    "coder_temperature": "Temperature",
    "coder_run_safe": "Jalankan perintah aman",
    "coder_auto_switch": "Ganti model otomatis",
    "coder_section_agent": "Agen",
    "coder_section_fast_ui": "Akselerator UI Cepat",
    "coder_enable_accel": "Aktifkan akselerator",
    "coder_base_url": "Base URL",
    "coder_model": "Model",
    "coder_api_key": "Kunci API",
    "coder_test_connection": "Uji koneksi",
    "coder_custom_instructions": "Instruksi khusus",
    "coder_reference_history": "Riwayat obrolan referensi",
    "coder_section_privacy": "Privasi &amp; penyimpanan",
    "coder_password_open": "Kata sandi saat buka app",
    "coder_clean_storage": "Bersihkan penyimpanan",
    "coder_value_not_set": "Belum diatur",
    "coder_seconds": "%1$d dtk",
    "coder_desc_haptics": "Bergetar saat disentuh dan saat aksi.",
    "coder_desc_auto_switch": "Pakai model aktif berikutnya saat koneksi gagal.",
    "coder_desc_fast_ui": "Percepat navigasi app dengan endpoint UI terstruktur.",
    "coder_desc_app_lock": "Minta kata sandi saat app dibuka.",
    "coder_test_prompt": "Ketuk untuk uji",
    "coder_timeout_hint": "Masukkan angka bulat 20 sampai 1800 detik.",
    "coder_temp_hint": "Masukkan angka bulat 0 sampai 100.",
    "coder_err_timeout": "Masukkan angka 20 sampai 1800.",
    "coder_err_temperature": "Masukkan angka 0 sampai 100.",
    "coder_err_url": "Masukkan URL http:// atau https:// yang valid.",
    "coder_err_required": "Kolom ini wajib diisi.",
    "coder_err_apikey": "Kunci API tidak boleh berisi spasi.",
    "coder_err_long": "Maksimal 4000 karakter.",
    "coder_color_emerald": "Mint",
    "coder_color_slate": "Slate",
    "coder_color_indigo": "Indigo",
    "coder_color_amber": "Amber",
    "coder_color_rose": "Rose",
    "coder_color_violet": "Violet",
}


def insert_strings(path, table):
    s = read(path)
    add = []
    for name, val in table.items():
        if f'name="{name}"' in s:
            continue
        add.append(f'    <string name="{name}">{val}</string>')
    if add:
        s = s.replace("</resources>", "\n".join(add) + "\n</resources>", 1)
        write(path, s)
    return len(add)


print("strings added:", insert_strings(f"{W}/res/values/strings.xml", CODER_STRINGS_EN),
      insert_strings(f"{W}/res/values-in/strings.xml", CODER_STRINGS_IN))

# Replace the old card-based showSettings() with a delegate to the new screen.
mp = f"{W}/smali/com/aissistant/app/MainActivity.smali"
s = read(mp)
start = s.find(".method private showSettings()V")
assert start > 0
end = s.find(".end method", start)
assert end > 0
new_method = (".method private showSettings()V\n"
              "    .locals 1\n"
              "    invoke-static {p0}, Lcom/aissistant/app/CoderSettings;->show(Ljava/lang/Object;)V\n"
              "    return-void\n")
s = s[:start] + new_method + s[end:]
write(mp, s)
print("showSettings delegated to CoderSettings")

# ---- 8) targetSdk 30 (required for Indus / PhonePe Appstore) ----
apkyml = f"{W}/apktool.yml"
s = read(apkyml)
if "targetSdkVersion: 35" in s:
    s = s.replace("targetSdkVersion: 35", "targetSdkVersion: 30")
    write(apkyml, s)
assert "targetSdkVersion: 30" in read(apkyml)
print("targetSdk 30 ok")

# ---- 9) Coder Mode smali hooks (drawer tabs, startup tab, back key) ----
mp = f"{W}/smali/com/aissistant/app/MainActivity.smali"
s = read(mp)

# 9a) remember last tab: after initial showChat() in onCreate
if "CoderMode;->onStart" not in s:
    a = s.find(".method protected onCreate(")
    assert a > 0
    b = s.find(".end method", a)
    assert b > 0
    block = s[a:b]
    needle = "invoke-direct {p0}, Lcom/aissistant/app/MainActivity;->showChat()V"
    k = block.find(needle)
    assert k > 0, "showChat in onCreate not found"
    end = k + len(needle)
    hook = ("\n\n    invoke-static {p0}, Lcom/aissistant/app/CoderMode;->onStart(Landroid/app/Activity;)V")
    s = s[:a + end] + hook + s[a + end:]
    print("onCreate hook ok")

# 9b) back key: CoderMode handles back when screen == 5
if "CoderMode;->onBack" not in s:
    a = s.find(".method public onBackPressed()V")
    assert a > 0
    b = s.find(".end method", a)
    block = s[a:b]
    needle = "iget v0, p0, Lcom/aissistant/app/MainActivity;->screen:I"
    k = block.find(needle)
    assert k > 0, "screen read in onBackPressed not found"
    hook = ("invoke-static {p0}, Lcom/aissistant/app/CoderMode;->onBack(Landroid/app/Activity;)Z\n\n"
            "    move-result v0\n\n"
            "    if-eqz v0, :cond_coder_back\n\n"
            "    return-void\n\n"
            "    :cond_coder_back\n\n    ")
    pos = a + k
    s = s[:pos] + hook + s[pos:]
    print("onBackPressed hook ok")

# 9c) drawer tabs: insert Chat / Coder tabs at top of the drawer column
if "CoderMode;->attachDrawer" not in s:
    a = s.find(".method private openSessionDrawer()V")
    assert a > 0
    b = s.find(".end method", a)
    block = s[a:b]
    needle = "const/16 v0, 0x154"
    k = block.find(needle)
    assert k > 0, "drawer popup anchor not found"
    # v2 = popup root (keep it), v0/v1 are free here; move the column (v28) to v1
    hook = ("move-object/from16 v0, v13\n\n"
            "    move-object/from16 v1, v28\n\n"
            "    invoke-static {v0, v2, v1}, Lcom/aissistant/app/CoderMode;->attachDrawer(Landroid/app/Activity;Landroid/view/ViewGroup;Landroid/view/ViewGroup;)V\n\n    ")
    pos = a + k
    s = s[:pos] + hook + s[pos:]
    print("drawer tabs hook ok")

write(mp, s)

print("patch done")
