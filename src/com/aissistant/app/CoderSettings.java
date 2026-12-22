package com.aissistant.app;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.aissistant.app.data.Store;
import com.aissistant.app.execution.FastUiDriver;
import com.aissistant.app.ui.render.AppSheetDialog;
import com.aissistant.app.ui.render.AppSheetDialog.FormSubmitListener;
import com.aissistant.app.ui.render.AppSheetDialog.SheetItem;
import com.aissistant.app.ui.theme.AppTheme;
import com.aissistant.app.ui.theme.AppTheme.AccentPreset;
import com.aissistant.app.ui.theme.AppTheme.ThemePalette;

import org.json.JSONArray;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Settings screen redesign: simple text-based list, dark #121212 / mint accent.
 * All values come from the real Store and existing MainActivity helpers/dialogs.
 */
public final class CoderSettings {

    private static Object A;
    private static Context C;
    private static Store S;
    private static ThemePalette P;
    private static int BG;
    private static int FG;
    private static int SEC;
    private static int DIV;
    private static int ACCENT;
    private static int ONACC;
    private static int DANGER;
    private static int OK;
    private static int SURFACE;
    private static boolean LIGHT;
    private static Typeface TF;
    private static Typeface TFM;
    private static String RES_PKG;

    private CoderSettings() {
    }

    // ------------------------------------------------------------------ entry

    public static void show(Object activity) {
        A = activity;
        if (((Boolean) call(A, "requireAppUnlock", new Class<?>[0])).booleanValue()) {
            return;
        }
        C = (Context) A;
        try {
            fset(A, "refreshLocalLibraryUi", null);
        } catch (Throwable ignored) {
        }
        fset(A, "screen", Integer.valueOf(2));
        init();

        LinearLayout shell = (LinearLayout) call(A, "shell", new Class<?>[0]);
        shell.setBackgroundColor(BG);

        View.OnClickListener back = new View.OnClickListener() {
            public void onClick(View v) {
                call(A, "refreshStatus", new Class<?>[0]);
                call(A, "showChat", new Class<?>[0]);
            }
        };
        LinearLayout top = (LinearLayout) call(A, "subScreenTopBar",
                new Class<?>[]{String.class, View.OnClickListener.class, View.class},
                t("common_settings"), back, null);
        styleTopBar(top);
        shell.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(C);
        call(A, "keepScrollActionsAboveSystemBars", new Class<?>[]{ScrollView.class}, sv);
        LinearLayout content = new LinearLayout(C);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(6), dp(24), dp(28));
        sv.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        shell.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        buildContent(content);

        LinearLayout root = (LinearLayout) fget(A, "root");
        root.removeAllViews();
        root.addView(shell, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.requestApplyInsets();
    }

    private static void init() {
        C = (Context) A;
        S = (Store) fget(A, "store");
        P = (ThemePalette) fget(A, "themePalette");
        LIGHT = !P.dark;
        if (LIGHT) {
            BG = P.bg;
            FG = P.fg;
            SEC = P.muted;
            DIV = P.divider;
        } else {
            BG = 0xFF121212;
            FG = 0xFFF1F0EA;
            SEC = 0xFF98978F;
            DIV = 0xFF2C2C2A;
        }
        ACCENT = P.accent;
        ONACC = P.onAccent;
        DANGER = P.danger;
        OK = P.ok;
        SURFACE = P.surfaceElevated;
        if (TF == null) {
            try {
                TF = Typeface.createFromAsset(C.getAssets(), "fonts/figtree.ttf");
            } catch (Throwable e) {
                TF = Typeface.DEFAULT;
            }
            TFM = Typeface.create(TF, Typeface.BOLD);
        }
    }

    // --------------------------------------------------------------- content

    private static void buildContent(LinearLayout content) {
        final int iconModels = drawable("ic_cpu_20");
        final int iconStatus = drawable("ic_info_20");

        // 1. Models & providers
        content.addView(valueRow(t("coder_models_providers"),
                t("coder_providers_count", Integer.valueOf(countProviders())),
                SEC, iconModels, new View.OnClickListener() {
                    public void onClick(View v) {
                        fset(A, "lastModelsScrollY", Integer.valueOf(0));
                        call(A, "showModels", new Class<?>[0]);
                    }
                }));

        // 2. System status (red when action is needed)
        String statusText;
        int statusColor = SEC;
        int attention = 0;
        String root = t("root_checking");
        try {
            Object snap = call(A, "captureReadinessSnapshot", new Class<?>[0]);
            Class<?> adv = Class.forName("com.aissistant.app.runtime.UiReadinessAdvisor");
            Method ev = adv.getDeclaredMethod("evaluate", snap.getClass());
            ev.setAccessible(true);
            Object report = ev.invoke(null, snap);
            Method ac = report.getClass().getDeclaredMethod("attentionCount");
            ac.setAccessible(true);
            attention = ((Integer) ac.invoke(report)).intValue();
            String rs = (String) fget(A, "rootStatus");
            if (rs != null && rs.trim().length() > 0) {
                root = rs;
            }
        } catch (Throwable ignored) {
        }
        if (attention > 0) {
            statusText = t("readiness_settings_card_issues", Integer.valueOf(attention), root);
            statusColor = DANGER;
        } else {
            statusText = t("readiness_settings_card_ready", root);
        }
        content.addView(valueRow(t("coder_system_status"), statusText, statusColor, iconStatus,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        call(A, "showSystemReadinessSheet", new Class<?>[0]);
                    }
                }));

        // Single divider below the top two rows
        content.addView(divider());

        // ------------------------------------------------------- Appearance
        content.addView(section(t("settings_section_appearance")));

        content.addView(valueRow(t("coder_theme"), themeValue(), SEC, 0, new View.OnClickListener() {
            public void onClick(View v) {
                openThemeSheet();
            }
        }));

        content.addView(accentRow());

        content.addView(valueRow(t("coder_language"), languageValue(), SEC, 0, new View.OnClickListener() {
            public void onClick(View v) {
                openLanguageSheet();
            }
        }));

        content.addView(toggleRow(t("settings_haptics"), t("coder_desc_haptics"), S.hapticsEnabled(),
                new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton button, boolean checked) {
                        S.setHapticsEnabled(checked);
                    }
                }));

        // ------------------------------------------------------------ Agent
        content.addView(section(t("coder_section_agent")));

        content.addView(valueRow(t("coder_thinking"), thinkingValue(), SEC, 0, new View.OnClickListener() {
            public void onClick(View v) {
                openThinkingSheet();
            }
        }));

        content.addView(valueRow(t("coder_timeout"), t("coder_seconds", Integer.valueOf(S.timeoutSec())),
                SEC, 0, new View.OnClickListener() {
                    public void onClick(View v) {
                        openTimeoutSheet();
                    }
                }));

        content.addView(valueRow(t("coder_temperature"), String.valueOf(S.temperature()),
                SEC, 0, new View.OnClickListener() {
                    public void onClick(View v) {
                        openTemperatureSheet();
                    }
                }));

        content.addView(toggleRow(t("coder_run_safe"), t("settings_auto_help"), S.autoRun(),
                new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton button, boolean checked) {
                        S.save(S.temperature(), S.timeoutSec(), checked, S.thinking(), S.modelFallbackEnabled());
                    }
                }));

        content.addView(toggleRow(t("coder_auto_switch"), t("coder_desc_auto_switch"), S.modelFallbackEnabled(),
                new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton button, boolean checked) {
                        S.setModelFallbackEnabled(checked);
                    }
                }));

        // ------------------------------------------------ Fast UI Accelerator
        content.addView(section(t("coder_section_fast_ui")));

        content.addView(toggleRow(t("coder_enable_accel"), t("coder_desc_fast_ui"), S.fastUiEnabled(),
                new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton button, boolean checked) {
                        S.setFastUiEnabled(checked);
                    }
                }));

        content.addView(valueRow(t("coder_base_url"), urlValue(S.fastUiBaseUrl()), SEC, 0,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openBaseUrlSheet();
                    }
                }));

        content.addView(valueRow(t("coder_model"), urlValue(S.fastUiModel()), SEC, 0,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openModelSheet();
                    }
                }));

        content.addView(valueRow(t("coder_api_key"), apiKeyValue(), SEC, 0,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openApiKeySheet();
                    }
                }));

        content.addView(testRow());

        // -------------------------------------------------- Personalization
        content.addView(section(t("settings_section_personalization")));

        String ci = S.customInstructions();
        if (ci == null) {
            ci = "";
        }
        String ciValue = ci.trim().length() == 0 ? t("coder_value_not_set")
                : ci.replace('\n', ' ').trim();
        content.addView(valueRow(t("coder_custom_instructions"), ciValue, SEC, 0,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        openCustomInstructionsSheet();
                    }
                }));

        content.addView(toggleRow(t("coder_reference_history"), t("settings_reference_chat_history_help"),
                S.referenceChatHistory(), new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton button, boolean checked) {
                        S.setReferenceChatHistory(checked);
                    }
                }));

        // -------------------------------------------------- Privacy & storage
        content.addView(section(t("coder_section_privacy")));

        content.addView(toggleRow(t("coder_password_open"), t("coder_desc_app_lock"), S.appLockEnabled(),
                new CompoundButton.OnCheckedChangeListener() {
                    public void onCheckedChanged(CompoundButton button, boolean checked) {
                        boolean enabled = S.appLockEnabled();
                        if (checked == enabled) {
                            return;
                        }
                        if (checked) {
                            call(A, "passwordSetupDialog", new Class<?>[0]);
                        } else {
                            call(A, "disableAppLockDialog", new Class<?>[0]);
                        }
                        // Keep the switch on the real saved state until the dialog succeeds.
                        button.setChecked(enabled);
                    }
                }));

        content.addView(valueRow(t("coder_clean_storage"), storageValue(), SEC, 0,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        call(A, "showStorageCleanupDialog", new Class<?>[0]);
                    }
                }));
    }

    // ------------------------------------------------------------ row views

    private static LinearLayout rowBase() {
        LinearLayout r = new LinearLayout(C);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(52));
        // Horizontal padding (24dp) is applied once by the content column.
        r.setPadding(0, dp(8), 0, dp(8));
        return r;
    }

    private static LinearLayout valueRow(String label, String value, int valueColor, int icon,
            View.OnClickListener click) {
        LinearLayout r = rowBase();
        if (icon != 0) {
            ImageView iv = new ImageView(C);
            iv.setImageResource(icon);
            iv.setImageTintList(ColorStateList.valueOf(FG));
            iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(20), dp(20));
            ip.setMarginEnd(dp(12));
            r.addView(iv, ip);
        }
        TextView l = tx(label, 15f, FG, false);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView v = tx(value == null ? "" : value, 14f, valueColor, false);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.END);
        v.setMaxWidth(dp(190));
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vp.setMarginStart(dp(16));
        r.addView(v, vp);
        if (click != null) {
            r.setClickable(true);
            r.setBackground(ripple());
            r.setOnClickListener(click);
            r.setContentDescription(label + (value == null || value.length() == 0 ? "" : ", " + value));
        }
        return r;
    }

    private static LinearLayout accentRow() {
        final String label = t("coder_accent_color");
        LinearLayout r = rowBase();
        r.setClickable(true);
        r.setBackground(ripple());
        TextView l = tx(label, 15f, FG, false);
        r.addView(l, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        View dot = new View(C);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(ACCENT);
        dot.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(16), dp(16));
        lp.setMarginStart(dp(16));
        r.addView(dot, lp);
        r.setContentDescription(label);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openAccentSheet();
            }
        });
        return r;
    }

    private static LinearLayout toggleRow(String label, String desc, boolean checked,
            CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout r = rowBase();
        r.setPadding(0, dp(12), 0, dp(12));
        r.setClickable(true);
        r.setBackground(ripple());

        LinearLayout left = new LinearLayout(C);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(tx(label, 15f, FG, false));
        if (desc != null && desc.length() > 0) {
            TextView d = tx(desc, 12f, SEC, false);
            d.setLineSpacing(dp(2), 1f);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dlp.topMargin = dp(3);
            left.addView(d, dlp);
        }
        r.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final Switch sw = new Switch(C);
        sw.setText("");
        sw.setChecked(checked);
        styleToggle(sw);
        sw.setContentDescription(label);
        sw.setOnCheckedChangeListener(listener);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.setMarginStart(dp(12));
        r.addView(sw, slp);

        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                sw.toggle();
            }
        });
        return r;
    }

    private static LinearLayout testRow() {
        LinearLayout r = rowBase();
        r.setClickable(true);
        r.setBackground(ripple());
        r.addView(tx(t("coder_test_connection"), 15f, FG, false),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView v = tx(t("coder_test_prompt"), 13f, SEC, false);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.END);
        v.setMaxWidth(dp(190));
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vp.setMarginStart(dp(16));
        r.addView(v, vp);
        r.setOnClickListener(new View.OnClickListener() {
            public void onClick(View view) {
                final String url = S.fastUiBaseUrl() == null ? "" : S.fastUiBaseUrl().trim();
                final String model = S.fastUiModel() == null ? "" : S.fastUiModel().trim();
                final String key = S.fastUiApiKey() == null ? "" : S.fastUiApiKey().trim();
                if (url.length() == 0 || model.length() == 0 || key.length() == 0) {
                    v.setTextColor(SEC);
                    v.setText(t("settings_fast_ui_test_missing"));
                    return;
                }
                v.setTextColor(SEC);
                v.setText(t("settings_fast_ui_testing"));
                final int okColor = OK;
                final int errColor = DANGER;
                new Thread(new Runnable() {
                    public void run() {
                        FastUiDriver.TestResult tr = null;
                        try {
                            tr = FastUiDriver.testConnection(
                                    new FastUiDriver.Config(url, model, key), null);
                        } catch (Throwable ignored) {
                        }
                        final FastUiDriver.TestResult res = tr;
                        new Handler(Looper.getMainLooper()).post(new Runnable() {
                            public void run() {
                                if (res != null && res.ok) {
                                    v.setTextColor(okColor);
                                    v.setText(t("settings_fast_ui_test_ok", res.servedModel,
                                            Long.valueOf(res.latencyMs)));
                                } else {
                                    String err = res == null ? "" : res.error;
                                    v.setTextColor(errColor);
                                    v.setText(t("settings_fast_ui_test_failed", err == null ? "" : err));
                                }
                            }
                        });
                    }
                }).start();
            }
        });
        return r;
    }

    private static TextView section(String label) {
        TextView v = tx(label, 12f, SEC, true);
        v.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(24);
        lp.bottomMargin = dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    private static View divider() {
        View v = new View(C);
        v.setBackgroundColor(DIV);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    private static void styleTopBar(LinearLayout top) {
        top.setBackgroundColor(BG);
        for (int i = 0; i < top.getChildCount(); i++) {
            View c = top.getChildAt(i);
            if (c instanceof ViewGroup) {
                c.setBackgroundColor(BG);
                ViewGroup g = (ViewGroup) c;
                for (int j = 0; j < g.getChildCount(); j++) {
                    View k = g.getChildAt(j);
                    if (k instanceof TextView) {
                        TextView tv = (TextView) k;
                        tv.setTextColor(FG);
                        tv.setTypeface(TFM);
                    } else if (k instanceof ImageView) {
                        ((ImageView) k).setImageTintList(ColorStateList.valueOf(FG));
                    }
                }
            } else {
                // Hide the top bar divider: only one divider belongs in this screen.
                c.setVisibility(View.GONE);
            }
        }
    }

    private static TextView tx(CharSequence s, float sp, int color, boolean medium) {
        TextView v = new TextView(C);
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setTypeface(medium ? TFM : TF);
        v.setIncludeFontPadding(false);
        return v;
    }

    private static void styleToggle(Switch sw) {
        int offTrack = LIGHT ? SURFACE : 0xFF3A3A38;
        int[][] states = new int[][]{{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{ONACC, SEC}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{ACCENT, offTrack}));
    }

    // -------------------------------------------------------------- sheets

    private interface ChoiceAction {
        void onPick(int index);
    }

    private static void choiceSheet(String title, String[] labels, int selected,
            final ChoiceAction action) {
        List<SheetItem> items = new ArrayList<SheetItem>();
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            items.add(new SheetItem(i, labels[i], "", 0, i == selected ? "\u2713" : "", false,
                    new Runnable() {
                        public void run() {
                            action.onPick(idx);
                        }
                    }));
        }
        AppSheetDialog.showActionSheet(C, P, title, "", items);
    }

    private static void openThemeSheet() {
        String[] labels = {t("settings_theme_oled"), t("settings_theme_light")};
        String cur = S.themeMode();
        int sel = "light".equalsIgnoreCase(cur) ? 1 : 0;
        choiceSheet(t("coder_theme"), labels, sel, new ChoiceAction() {
            public void onPick(int index) {
                applyTheme(index == 1 ? "light" : "oled");
            }
        });
    }

    private static void applyTheme(String mode) {
        S.setThemeMode(mode);
        call(A, "applyThemePalette", new Class<?>[0]);
        call(A, "buildChatScreen", new Class<?>[0]);
        call(A, "updateSubtitle", new Class<?>[0]);
        refresh();
    }

    private static void openAccentSheet() {
        final Dialog[] holder = new Dialog[1];
        LinearLayout box = new LinearLayout(C);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(16), dp(24), dp(20));
        TextView title = tx(t("coder_accent_color"), 17f, FG, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = dp(8);
        box.addView(title, tlp);

        final String current = S.accentPreset();
        final AccentPreset[] presets = AccentPreset.values();
        for (int i = 0; i < presets.length; i++) {
            final AccentPreset preset = presets[i];
            final String id = preset.id();
            boolean sel = id.equals(current);
            LinearLayout r = new LinearLayout(C);
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(52));
            r.setPadding(dp(4), dp(8), dp(4), dp(8));
            r.setBackground(ripple());
            r.setClickable(true);
            View dot = new View(C);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(preset.color());
            dot.setBackground(g);
            r.addView(dot, new LinearLayout.LayoutParams(dp(16), dp(16)));
            TextView name = tx(colorName(id), 15f, FG, sel);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            nlp.setMarginStart(dp(14));
            r.addView(name, nlp);
            if (sel) {
                r.addView(tx("\u2713", 15f, ACCENT, true));
            }
            r.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (holder[0] != null) {
                        holder[0].dismiss();
                    }
                    S.setAccentPreset(id);
                    call(A, "applyThemePalette", new Class<?>[0]);
                    call(A, "buildChatScreen", new Class<?>[0]);
                    call(A, "updateSubtitle", new Class<?>[0]);
                    refresh();
                }
            });
            box.addView(r, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        holder[0] = AppSheetDialog.showCustomSheet(C, P, true, box, null, null);
    }

    private static void openLanguageSheet() {
        final String[] codes = {"system", "id", "en"};
        String[] labels = {t("settings_language_system"), t("settings_language_indonesian"),
                t("settings_language_english")};
        String cur = S.languageMode();
        int sel = 0;
        for (int i = 0; i < codes.length; i++) {
            if (codes[i].equals(cur)) {
                sel = i;
            }
        }
        choiceSheet(t("coder_language"), labels, sel, new ChoiceAction() {
            public void onPick(int index) {
                call(A, "applyLanguageMode", new Class<?>[]{String.class}, codes[index]);
            }
        });
    }

    private static void openThinkingSheet() {
        String[] labels = {t("thinking_auto"), t("thinking_off"), t("thinking_low"),
                t("thinking_high")};
        int cur = S.thinking();
        if (cur < 0 || cur > 3) {
            cur = 0;
        }
        choiceSheet(t("coder_thinking"), labels, cur, new ChoiceAction() {
            public void onPick(int index) {
                S.save(S.temperature(), S.timeoutSec(), S.autoRun(), index, S.modelFallbackEnabled());
                refresh();
            }
        });
    }

    private static void openTimeoutSheet() {
        final EditText et = formInput("20", String.valueOf(S.timeoutSec()), InputType.TYPE_CLASS_NUMBER);
        AppSheetDialog.showForm(C, P, t("coder_timeout"), t("coder_timeout_hint"), et,
                t("common_save"), false, t("common_cancel"), new FormSubmitListener() {
                    public boolean onSubmit(Dialog dialog) {
                        Integer v = parseInt(et.getText().toString());
                        if (v == null || v.intValue() < 20 || v.intValue() > 1800) {
                            et.setError(t("coder_err_timeout"));
                            et.requestFocus();
                            return false;
                        }
                        S.save(S.temperature(), v.intValue(), S.autoRun(), S.thinking(),
                                S.modelFallbackEnabled());
                        refresh();
                        return true;
                    }
                }, null);
    }

    private static void openTemperatureSheet() {
        final EditText et = formInput("30", String.valueOf(S.temperature()),
                InputType.TYPE_CLASS_NUMBER);
        AppSheetDialog.showForm(C, P, t("coder_temperature"), t("coder_temp_hint"), et,
                t("common_save"), false, t("common_cancel"), new FormSubmitListener() {
                    public boolean onSubmit(Dialog dialog) {
                        Integer v = parseInt(et.getText().toString());
                        if (v == null || v.intValue() < 0 || v.intValue() > 100) {
                            et.setError(t("coder_err_temperature"));
                            et.requestFocus();
                            return false;
                        }
                        S.save(v.intValue(), S.timeoutSec(), S.autoRun(), S.thinking(),
                                S.modelFallbackEnabled());
                        refresh();
                        return true;
                    }
                }, null);
    }

    private static void openBaseUrlSheet() {
        final EditText et = formInput(t("settings_fast_ui_base_url_hint"),
                S.fastUiBaseUrl() == null ? "" : S.fastUiBaseUrl(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        AppSheetDialog.showForm(C, P, t("coder_base_url"),
                t("settings_fast_ui_base_url_hint"), et, t("common_save"), false,
                t("common_cancel"), new FormSubmitListener() {
                    public boolean onSubmit(Dialog dialog) {
                        String v = et.getText().toString().trim();
                        if (!validUrl(v)) {
                            et.setError(t("coder_err_url"));
                            et.requestFocus();
                            return false;
                        }
                        S.setFastUiBaseUrl(v);
                        refresh();
                        return true;
                    }
                }, null);
    }

    private static void openModelSheet() {
        final EditText et = formInput(t("settings_fast_ui_model_hint"),
                S.fastUiModel() == null ? "" : S.fastUiModel(), InputType.TYPE_CLASS_TEXT);
        AppSheetDialog.showForm(C, P, t("coder_model"), t("settings_fast_ui_model_hint"), et,
                t("common_save"), false, t("common_cancel"), new FormSubmitListener() {
                    public boolean onSubmit(Dialog dialog) {
                        String v = et.getText().toString().trim();
                        if (v.length() == 0) {
                            et.setError(t("coder_err_required"));
                            et.requestFocus();
                            return false;
                        }
                        S.setFastUiModel(v);
                        refresh();
                        return true;
                    }
                }, null);
    }

    private static void openApiKeySheet() {
        final EditText et = formInput(t("settings_fast_ui_api_key_hint"),
                S.fastUiApiKey() == null ? "" : S.fastUiApiKey(),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout box = new LinearLayout(C);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(et, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final ImageButton show = iconButton("ic_visibility_20", t("cd_show_api_key"));
        final ImageButton copy = iconButton("ic_copy_20", t("code_copy"));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(dp(44), dp(44));
        bp.setMarginStart(dp(4));
        box.addView(show, bp);
        LinearLayout.LayoutParams bp2 = new LinearLayout.LayoutParams(dp(44), dp(44));
        bp2.setMarginStart(dp(2));
        box.addView(copy, bp2);

        final boolean[] visible = {false};
        show.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                visible[0] = !visible[0];
                int type = InputType.TYPE_CLASS_TEXT
                        | (visible[0] ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        : InputType.TYPE_TEXT_VARIATION_PASSWORD);
                et.setInputType(type);
                et.setTypeface(TF);
                et.setSelection(et.getText().length());
                int icon = drawable(visible[0] ? "ic_visibility_off_20" : "ic_visibility_20");
                if (icon != 0) {
                    show.setImageResource(icon);
                }
                show.setContentDescription(t(visible[0] ? "cd_hide_api_key" : "cd_show_api_key"));
            }
        });
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String key = et.getText().toString().trim();
                try {
                    ClipboardManager cm = (ClipboardManager) C.getSystemService(
                            Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("API key", key));
                    Toast.makeText(C, t("code_copied"), Toast.LENGTH_SHORT).show();
                } catch (Throwable ignored) {
                }
            }
        });

        AppSheetDialog.showForm(C, P, t("coder_api_key"), t("settings_fast_ui_api_key_hint"), box,
                t("common_save"), false, t("common_cancel"), new FormSubmitListener() {
                    public boolean onSubmit(Dialog dialog) {
                        String v = et.getText().toString().trim();
                        if (containsWhitespace(v)) {
                            et.setError(t("coder_err_apikey"));
                            et.requestFocus();
                            return false;
                        }
                        S.setFastUiApiKey(v);
                        refresh();
                        return true;
                    }
                }, null);
    }

    private static void openCustomInstructionsSheet() {
        EditText et = AppSheetDialog.styledInput(C, P, t("settings_custom_instructions_hint"));
        et.setTypeface(TF);
        et.setSingleLine(false);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setMinLines(4);
        et.setMaxLines(8);
        et.setGravity(Gravity.TOP | Gravity.START);
        et.setHorizontallyScrolling(false);
        String cur = S.customInstructions();
        if (cur == null) {
            cur = "";
        }
        et.setText(cur);
        et.setSelection(et.getText().length());
        final EditText fet = et;
        AppSheetDialog.showForm(C, P, t("coder_custom_instructions"),
                t("settings_custom_instructions_hint"), fet, t("common_save"), false,
                t("common_cancel"), new FormSubmitListener() {
                    public boolean onSubmit(Dialog dialog) {
                        String v = fet.getText().toString();
                        if (v.length() > 4000) {
                            fet.setError(t("coder_err_long"));
                            fet.requestFocus();
                            return false;
                        }
                        S.setCustomInstructions(v);
                        refresh();
                        return true;
                    }
                }, null);
    }

    private static EditText formInput(String hint, String initial, int inputType) {
        EditText et = AppSheetDialog.styledInput(C, P, hint);
        et.setTypeface(TF);
        et.setInputType(inputType);
        if (initial != null) {
            et.setText(initial);
            et.setSelection(et.getText().length());
        }
        return et;
    }

    private static ImageButton iconButton(String drawableName, String cd) {
        ImageButton b = new ImageButton(C);
        int res = drawable(drawableName);
        if (res != 0) {
            b.setImageResource(res);
        }
        b.setImageTintList(ColorStateList.valueOf(SEC));
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        b.setBackground(ripple());
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        b.setContentDescription(cd);
        return b;
    }

    // --------------------------------------------------------------- values

    private static String themeValue() {
        return "light".equalsIgnoreCase(S.themeMode()) ? t("settings_theme_light")
                : t("settings_theme_oled");
    }

    private static String thinkingValue() {
        int v = S.thinking();
        if (v == 1) {
            return t("thinking_off");
        }
        if (v == 2) {
            return t("thinking_low");
        }
        if (v == 3) {
            return t("thinking_high");
        }
        return t("thinking_auto");
    }

    private static String languageValue() {
        String cur = S.languageMode();
        if ("id".equals(cur)) {
            return t("settings_language_indonesian");
        }
        if ("en".equals(cur)) {
            return t("settings_language_english");
        }
        return t("settings_language_system");
    }

    private static String urlValue(String v) {
        if (v == null || v.trim().length() == 0) {
            return t("coder_value_not_set");
        }
        return v.trim();
    }

    private static String apiKeyValue() {
        String k = S.fastUiApiKey();
        if (k == null || k.trim().length() == 0) {
            return t("coder_value_not_set");
        }
        return "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022";
    }

    private static String colorName(String id) {
        if (id == null) {
            return "";
        }
        return t("coder_color_" + id.toLowerCase(Locale.US));
    }

    private static String storageValue() {
        try {
            Class<?> sm = Class.forName("com.aissistant.app.StorageMaintenance");
            Method mb = sm.getDeclaredMethod("managedBytes", File.class);
            mb.setAccessible(true);
            long bytes = ((Long) mb.invoke(null, C.getFilesDir())).longValue();
            Method hm = sm.getDeclaredMethod("human", long.class);
            hm.setAccessible(true);
            Object human = hm.invoke(null, Long.valueOf(bytes));
            return human == null ? "" : String.valueOf(human);
        } catch (Throwable e) {
            return "";
        }
    }

    private static int countProviders() {
        try {
            JSONArray arr = (JSONArray) call(A, "providers", new Class<?>[0]);
            return arr == null ? 0 : arr.length();
        } catch (Throwable e) {
            return 0;
        }
    }

    // ----------------------------------------------------------- validation

    private static Integer parseInt(String s) {
        if (s == null) {
            return null;
        }
        s = s.trim();
        if (s.length() == 0) {
            return null;
        }
        try {
            return Integer.valueOf(Integer.parseInt(s));
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean validUrl(String s) {
        if (s == null) {
            return false;
        }
        s = s.trim();
        String low = s.toLowerCase(Locale.US);
        boolean scheme = (low.startsWith("http://") && s.length() > 7)
                || (low.startsWith("https://") && s.length() > 8);
        if (!scheme || containsWhitespace(s)) {
            return false;
        }
        String rest = low.startsWith("https://") ? s.substring(8) : s.substring(7);
        int slash = rest.indexOf('/');
        String host = slash >= 0 ? rest.substring(0, slash) : rest;
        return host.length() > 0;
    }

    private static boolean containsWhitespace(String s) {
        if (s == null) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (Character.isWhitespace(s.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------- plumbing

    private static void refresh() {
        call(A, "showSettings", new Class<?>[0]);
    }

    private static RippleDrawable ripple() {
        return (RippleDrawable) call(A, "ripple",
                new Class<?>[]{int.class, int.class, int.class}, 0, 0, 0);
    }

    private static int dp(float v) {
        return (int) (v * C.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static String resPkg() {
        if (RES_PKG == null) {
            String pkg = null;
            try {
                Resources r = C.getResources();
                int labelRes = C.getApplicationInfo().labelRes;
                if (labelRes != 0) {
                    pkg = r.getResourcePackageName(labelRes);
                }
            } catch (Throwable ignored) {
            }
            if (pkg == null || pkg.length() == 0) {
                pkg = "com.aissistant.app";
            }
            RES_PKG = pkg;
        }
        return RES_PKG;
    }

    private static int drawable(String name) {
        return C.getResources().getIdentifier(name, "drawable", resPkg());
    }

    private static String t(String name, Object... args) {
        try {
            Resources r = C.getResources();
            int id = r.getIdentifier(name, "string", resPkg());
            if (id == 0) {
                return name;
            }
            return (String) call(A, "uiText", new Class<?>[]{int.class, Object[].class},
                    Integer.valueOf(id), args);
        } catch (Throwable e) {
            return name;
        }
    }

    private static Object fget(Object o, String name) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (Exception e) {
            throw new RuntimeException("CoderSettings field " + name, e);
        }
    }

    private static void fset(Object o, String name, Object value) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(o, value);
        } catch (Exception e) {
            throw new RuntimeException("CoderSettings set " + name, e);
        }
    }

    private static Object call(Object o, String name, Class<?>[] sig, Object... args) {
        try {
            Method m = o.getClass().getDeclaredMethod(name, sig);
            m.setAccessible(true);
            return m.invoke(o, args);
        } catch (Exception e) {
            throw new RuntimeException("CoderSettings call " + name, e);
        }
    }
}
