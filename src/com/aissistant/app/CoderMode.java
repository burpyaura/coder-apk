package com.aissistant.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.aissistant.app.ui.render.AppSheetDialog;
import com.aissistant.app.ui.render.AppSheetDialog.FormSubmitListener;
import com.aissistant.app.ui.theme.AppTheme.ThemePalette;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Coder Mode (Phase 1): drawer Chat/Coder tabs, Linux environment setup,
 * projects in /root/projects, recent sessions and command runner.
 */
public final class CoderMode {

    static final String TAG = "CoderMode";
    static final String PREFS = "coder_prefs";
    static final int SCREEN_CODER = 5;
    static final int RUN_TIMEOUT_SEC = 120;
    static final int TEST_TIMEOUT_SEC = 60;

    private static Activity A;
    private static Context C;
    private static CoderLinux L;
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
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final Object LOG_LOCK = new Object();

    // view state: "home", "test", "session"
    private static String view = "home";

    // setup state
    private static volatile boolean setupRunning;
    private static volatile String setupError;
    private static volatile String setupStatus = "";
    private static volatile String setupLastLine = "";
    private static volatile int setupPercent = -1;

    // home widgets
    private static TextView homeStatus;
    private static TextView homeProgress;
    private static TextView homeButton;
    private static TextView homeLog;

    // test widgets
    private static volatile boolean testRunning;
    private static volatile boolean testStopped;
    private static volatile CoderLinux.RunHandle testHandle;
    private static volatile TextView testOut;
    private static volatile TextView testStatus;
    private static volatile TextView testRunBtn;
    private static volatile TextView testStopBtn;

    // session widgets
    private static volatile boolean sessionRunning;
    private static volatile CoderLinux.RunHandle sessionHandle;
    private static volatile TextView sesOut;
    private static volatile TextView sesStatus;
    private static volatile TextView sesRunBtn;
    private static volatile TextView sesStopBtn;
    private static String sessionProject;
    private static String sessionId;

    private CoderMode() {
    }

    // ------------------------------------------------------------ drawer tabs

    public static void attachDrawer(Activity a, ViewGroup root, ViewGroup column) {
        try {
            A = a;
            C = a;
            init();
            LinearLayout tabs = new LinearLayout(C);
            tabs.setOrientation(LinearLayout.HORIZONTAL);
            tabs.setGravity(Gravity.CENTER_VERTICAL);
            int sbh = 0;
            try {
                int id = C.getResources().getIdentifier("status_bar_height", "dimen", "android");
                if (id > 0) {
                    sbh = C.getResources().getDimensionPixelSize(id);
                }
            } catch (Throwable ignored) {
            }
            tabs.setPadding(dp(20), sbh + dp(10), dp(20), dp(6));
            tabs.setBackgroundColor(P.bg);

            String last = prefs().getString("last_tab", "chat");
            LinearLayout chatTab = tabView("Chat", "chat".equals(last),
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            saveTab("chat");
                            dismissDrawer();
                            goChat();
                        }
                    });
            LinearLayout coderTab = tabView("Coder", "coder".equals(last),
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            saveTab("coder");
                            dismissDrawer();
                            if (A != null) {
                                show(A);
                            }
                        }
                    });
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp1.setMarginEnd(dp(8));
            tabs.addView(chatTab, lp1);
            tabs.addView(coderTab, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            column.addView(tabs, 0);
            // The original drawer header already pads for the status bar; trim it
            // because the tab bar above it now clears the status bar.
            if (column.getChildCount() > 1) {
                View hdr = column.getChildAt(1);
                if (hdr instanceof ViewGroup) {
                    ViewGroup g = (ViewGroup) hdr;
                    g.setPadding(g.getPaddingLeft(), dp(4), g.getPaddingRight(), g.getPaddingBottom());
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "attachDrawer failed", e);
        }
    }

    private static LinearLayout tabView(String label, boolean selected, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(C);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.setMinimumHeight(dp(36));
        t.setClickable(true);
        if (selected) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(ACCENT);
            g.setCornerRadius(dp(18));
            t.setBackground(g);
        } else {
            t.setBackground(ripple());
        }
        t.setContentDescription(label);
        TextView tv = tx(label, 14f, selected ? ONACC : SEC, selected);
        tv.setSingleLine(true);
        t.addView(tv);
        t.setOnClickListener(click);
        return t;
    }

    private static void dismissDrawer() {
        try {
            Object pw = fget(A, "sessionDrawer");
            if (pw instanceof PopupWindow) {
                ((PopupWindow) pw).dismiss();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void goChat() {
        try {
            saveTab("chat");
            call(A, "showChat", new Class<?>[0]);
        } catch (Throwable e) {
            Log.w(TAG, "goChat failed", e);
        }
    }

    // ------------------------------------------------------------ lifecycle

    public static void onStart(Activity a) {
        try {
            A = a;
            C = a;
            init();
            Object s = fget(a, "screen");
            int scr = s instanceof Integer ? ((Integer) s).intValue() : 0;
            if (scr == 0 && "coder".equals(prefs().getString("last_tab", "chat"))) {
                show(a);
            }
        } catch (Throwable e) {
            Log.w(TAG, "onStart failed", e);
        }
    }

    public static boolean onBack(Activity a) {
        try {
            Object s = fget(a, "screen");
            if (s instanceof Integer && ((Integer) s).intValue() == SCREEN_CODER) {
                A = a;
                C = a;
                stopActiveRuns();
                if ("home".equals(view)) {
                    goChat();
                } else {
                    show(a);
                }
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void stopActiveRuns() {
        if (testRunning || testHandle != null) {
            testStopped = true;
            CoderLinux.RunHandle h = testHandle;
            if (h != null) {
                h.stop();
            }
        }
        if (sessionRunning || sessionHandle != null) {
            CoderLinux.RunHandle h = sessionHandle;
            if (h != null) {
                h.stop();
            }
        }
    }

    // ------------------------------------------------------------------ init

    private static void init() {
        C = A;
        P = (ThemePalette) fget(A, "themePalette");
        L = new CoderLinux(C);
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

    private static void installShell(LinearLayout shell) {
        LinearLayout root = (LinearLayout) fget(A, "root");
        root.removeAllViews();
        root.addView(shell, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.requestApplyInsets();
    }

    // ------------------------------------------------------------ home screen

    public static void show(Object activity) {
        A = (Activity) activity;
        C = A;
        init();
        fset(A, "screen", Integer.valueOf(SCREEN_CODER));
        view = "home";
        clearWidgetRefs();

        LinearLayout shell = (LinearLayout) call(A, "shell", new Class<?>[0]);
        shell.setBackgroundColor(BG);
        View.OnClickListener back = new View.OnClickListener() {
            public void onClick(View v) {
                goChat();
            }
        };
        LinearLayout top = (LinearLayout) call(A, "subScreenTopBar",
                new Class<?>[]{String.class, View.OnClickListener.class, View.class},
                "Coder", back, null);
        styleTopBar(top);
        shell.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ScrollView sv = new ScrollView(C);
        call(A, "keepScrollActionsAboveSystemBars", new Class<?>[]{ScrollView.class}, sv);
        LinearLayout content = new LinearLayout(C);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(6), dp(20), dp(28));
        sv.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        shell.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        buildHome(content);
        installShell(shell);
        updateHomeViews();
    }

    private static void clearWidgetRefs() {
        homeStatus = null;
        homeProgress = null;
        homeButton = null;
        homeLog = null;
        testOut = null;
        testStatus = null;
        testRunBtn = null;
        testStopBtn = null;
        sesOut = null;
        sesStatus = null;
        sesRunBtn = null;
        sesStopBtn = null;
    }

    private static void buildHome(LinearLayout content) {
        content.addView(tx("Linux environment", 15f, FG, true));
        homeStatus = tx("", 13f, SEC, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(5);
        content.addView(homeStatus, slp);

        homeProgress = tx("", 12f, SEC, false);
        homeProgress.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(5);
        content.addView(homeProgress, plp);

        homeLog = tx("", 11f, SEC, false);
        homeLog.setTypeface(Typeface.MONOSPACE);
        homeLog.setSingleLine(true);
        homeLog.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(5);
        content.addView(homeLog, llp);

        homeButton = button("Set up Linux", true);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(14);
        homeButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (setupRunning) {
                    return;
                }
                if (L.isReady()) {
                    showTest();
                } else {
                    startSetup();
                }
            }
        });
        content.addView(homeButton, blp);
        content.addView(divider());

        content.addView(section("PROJECTS"));
        TextView newBtn = button("New project", true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = dp(4);
        newBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openNewProject();
            }
        });
        content.addView(newBtn, nlp);

        List<String> projects = L.listProjects();
        if (projects.isEmpty()) {
            TextView empty = tx("No projects yet. Tap New project to create one.", 13f, SEC, false);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            elp.topMargin = dp(10);
            content.addView(empty, elp);
        } else {
            for (final String name : projects) {
                content.addView(row(name, "/root/projects/" + name, new View.OnClickListener() {
                    public void onClick(View v) {
                        openSession(name, null);
                    }
                }));
            }
        }

        content.addView(section("RECENT SESSIONS"));
        JSONArray arr = sessions();
        if (arr.length() == 0) {
            TextView empty = tx("No sessions yet.", 13f, SEC, false);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            elp.topMargin = dp(10);
            content.addView(empty, elp);
        } else {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) {
                    continue;
                }
                final String project = o.optString("project", "");
                final String id = o.optString("id", "");
                String lastCmd = o.optString("last", "");
                long ts = o.optLong("ts", 0);
                String sub = (lastCmd.length() == 0 ? "No command yet" : "$ " + lastCmd)
                        + (ts > 0 ? "  \u00b7  " + timeAgo(ts) : "");
                content.addView(row(project, sub, new View.OnClickListener() {
                    public void onClick(View v) {
                        openSession(project, id);
                    }
                }));
            }
        }
    }

    private static void updateHomeViews() {
        if (homeStatus == null) {
            return;
        }
        if (L.isReady()) {
            homeStatus.setText("Linux is ready");
            homeStatus.setTextColor(OK);
            homeProgress.setText("Alpine Linux, Python, Node.js and Git are installed in app storage.");
            homeProgress.setTextColor(SEC);
            homeLog.setText("");
            homeButton.setText("Test setup");
            homeButton.setEnabled(true);
            homeButton.setAlpha(1f);
        } else if (setupRunning) {
            homeStatus.setText("Setting up Linux...");
            homeStatus.setTextColor(ACCENT);
            String st = setupStatus == null || setupStatus.length() == 0 ? "Starting..." : setupStatus;
            homeProgress.setText(st);
            homeProgress.setTextColor(SEC);
            homeLog.setText(setupLastLine == null ? "" : setupLastLine);
            homeButton.setText("Setting up...");
            homeButton.setEnabled(false);
            homeButton.setAlpha(0.6f);
        } else if (setupError != null) {
            homeStatus.setText("Setup failed");
            homeStatus.setTextColor(DANGER);
            homeProgress.setText(setupError);
            homeProgress.setTextColor(DANGER);
            homeLog.setText("");
            homeButton.setText("Retry setup");
            homeButton.setEnabled(true);
            homeButton.setAlpha(1f);
        } else {
            homeStatus.setText("Not set up yet");
            homeStatus.setTextColor(SEC);
            homeProgress.setText("Downloads Alpine Linux and installs Python, Node.js, Git, npm and OpenSSH client inside the app.");
            homeProgress.setTextColor(SEC);
            homeLog.setText("");
            homeButton.setText("Set up Linux");
            homeButton.setEnabled(true);
            homeButton.setAlpha(1f);
        }
    }

    // ---------------------------------------------------------------- setup

    private static void startSetup() {
        if (setupRunning) {
            return;
        }
        setupRunning = true;
        setupError = null;
        setupPercent = -1;
        setupStatus = "Starting...";
        setupLastLine = "";
        updateHomeViews();
        final CoderLinux linux = L;
        Thread t = new Thread(new Runnable() {
            public void run() {
                CoderLinux.Progress pg = new CoderLinux.Progress() {
                    public void status(final String text, final int percent) {
                        setupStatus = text;
                        if (percent >= 0) {
                            setupPercent = percent;
                        }
                        UI.post(new Runnable() {
                            public void run() {
                                updateHomeViews();
                            }
                        });
                    }

                    public void log(final String line) {
                        Log.i(TAG, "setup: " + line);
                        if (line != null && line.trim().length() > 0) {
                            setupLastLine = line.trim();
                            UI.post(new Runnable() {
                                public void run() {
                                    updateHomeViews();
                                }
                            });
                        }
                    }
                };
                try {
                    String miss = linux.missingNativeLib();
                    if (miss != null) {
                        throw new Exception("Missing native lib: " + miss);
                    }
                    linux.prepareDirs();
                    linux.downloadArchive(pg);
                    linux.extractRootfs(pg);
                    linux.writeResolvConf();
                    int code = linux.installPackages(pg, 900);
                    if (code != 0) {
                        throw new Exception("Package install failed (exit " + code + ")");
                    }
                    linux.markReady();
                    setupRunning = false;
                    UI.post(new Runnable() {
                        public void run() {
                            if (A != null && "home".equals(view)) {
                                show(A);
                            }
                        }
                    });
                } catch (Throwable e) {
                    Log.w(TAG, "setup failed", e);
                    setupRunning = false;
                    setupError = e.getMessage() == null ? e.toString() : e.getMessage();
                    UI.post(new Runnable() {
                        public void run() {
                            updateHomeViews();
                        }
                    });
                }
            }
        }, "coder-setup");
        t.start();
    }

    // ------------------------------------------------------------- projects

    private static void openNewProject() {
        final EditText et = AppSheetDialog.styledInput(C, P, "Project name");
        et.setTypeface(TF);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        AppSheetDialog.showForm(C, P, "New project",
                "Project folder in /root/projects. Use letters, numbers, - and _.",
                et, "Create", false, "Cancel", new FormSubmitListener() {
                    public boolean onSubmit(Dialog dialog) {
                        String name = et.getText().toString().trim();
                        if (!CoderLinux.validProjectName(name)) {
                            et.setError("Invalid name. Use letters, numbers, - or _.");
                            et.requestFocus();
                            return false;
                        }
                        if (!L.createProject(name)) {
                            et.setError("Project already exists or cannot be created.");
                            et.requestFocus();
                            return false;
                        }
                        openSession(name, null);
                        return true;
                    }
                }, null);
    }

    // ---------------------------------------------------------- test screen

    private static void showTest() {
        view = "test";
        fset(A, "screen", Integer.valueOf(SCREEN_CODER));
        clearWidgetRefs();

        LinearLayout shell = (LinearLayout) call(A, "shell", new Class<?>[0]);
        shell.setBackgroundColor(BG);
        View.OnClickListener back = new View.OnClickListener() {
            public void onClick(View v) {
                show(A);
            }
        };
        LinearLayout top = (LinearLayout) call(A, "subScreenTopBar",
                new Class<?>[]{String.class, View.OnClickListener.class, View.class},
                "Test setup", back, null);
        styleTopBar(top);
        shell.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout body = new LinearLayout(C);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(8), dp(16), dp(14));
        shell.addView(body, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        ScrollView sv = new ScrollView(C);
        sv.setFillViewport(true);
        testOut = new TextView(C);
        testOut.setTypeface(Typeface.MONOSPACE);
        testOut.setTextColor(LIGHT ? FG : 0xFFD8D6CE);
        testOut.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        testOut.setTextIsSelectable(true);
        testOut.setLineSpacing(dp(2), 1f);
        testOut.setPadding(dp(10), dp(10), dp(10), dp(10));
        testOut.setBackground(roundBg(LIGHT ? SURFACE : 0xFF1B1B1B, 10, 0));
        sv.addView(testOut, new ScrollView.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        body.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        testStatus = tx("", 12f, SEC, false);
        LinearLayout.LayoutParams stlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stlp.topMargin = dp(8);
        body.addView(testStatus, stlp);

        LinearLayout btnRow = new LinearLayout(C);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        testRunBtn = button("Run test", true);
        testStopBtn = button("Stop", false);
        testStopBtn.setEnabled(false);
        testStopBtn.setAlpha(0.5f);
        LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        r2.setMarginStart(dp(8));
        btnRow.addView(testRunBtn, r1);
        btnRow.addView(testStopBtn, r2);
        LinearLayout.LayoutParams brlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        brlp.topMargin = dp(10);
        body.addView(btnRow, brlp);

        testRunBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (testRunning) {
                    return;
                }
                if (!L.isReady()) {
                    show(A);
                    return;
                }
                startTest();
            }
        });
        testStopBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                testStopped = true;
                CoderLinux.RunHandle h = testHandle;
                if (h != null) {
                    h.stop();
                }
                if (testStatus != null) {
                    testStatus.setText("Stopping...");
                }
            }
        });

        installShell(shell);
        if (L.isReady()) {
            startTest();
        } else {
            testOut.setText("Linux is not set up yet.\nGo back and tap Set up Linux.");
            testStatus.setText("Not set up");
            testRunBtn.setText("Go to setup");
        }
    }

    private static void startTest() {
        if (testRunning) {
            return;
        }
        testRunning = true;
        testStopped = false;
        testHandle = null;
        testOut.setText("");
        testRunBtn.setEnabled(false);
        testRunBtn.setAlpha(0.6f);
        testRunBtn.setText("Running...");
        testStopBtn.setEnabled(true);
        testStopBtn.setAlpha(1f);
        testStatus.setText("Running...");
        testStatus.setTextColor(SEC);
        final CoderLinux linux = L;
        Thread t = new Thread(new Runnable() {
            public void run() {
                String[] cmds = {"python3 --version", "node --version", "git --version"};
                boolean allOk = true;
                for (String cmd : cmds) {
                    if (testStopped) {
                        break;
                    }
                    append(testOut, "$ " + cmd + "\n");
                    postTestStatus("Running: " + cmd, SEC);
                    final CoderLinux.RunHandle h = linux.start(cmd, "/root",
                            new CoderLinux.RunListener() {
                                public void output(String line) {
                                    append(testOut, "  " + line + "\n");
                                }
                            });
                    testHandle = h;
                    if (h == null) {
                        append(testOut, "  Failed to start proot\n");
                        allOk = false;
                        break;
                    }
                    try {
                        h.await(TEST_TIMEOUT_SEC);
                    } catch (InterruptedException ignored) {
                    }
                    if (h.timedOut) {
                        append(testOut, "[timeout after " + TEST_TIMEOUT_SEC + "s]\n");
                        allOk = false;
                    } else if (h.stopped()) {
                        append(testOut, "[stopped]\n");
                        allOk = false;
                    } else {
                        append(testOut, "[exit " + h.exitCode() + "]\n");
                        if (h.exitCode() != 0) {
                            allOk = false;
                        }
                    }
                }
                testHandle = null;
                final boolean ok = allOk && !testStopped;
                final boolean stopped = testStopped;
                testRunning = false;
                UI.post(new Runnable() {
                    public void run() {
                        if (testStatus == null) {
                            return;
                        }
                        testStatus.setText(stopped ? "Stopped" : (ok ? "All checks passed" : "Some checks failed"));
                        testStatus.setTextColor(stopped ? SEC : (ok ? OK : DANGER));
                        testRunBtn.setText("Run again");
                        testRunBtn.setEnabled(true);
                        testRunBtn.setAlpha(1f);
                        testStopBtn.setEnabled(false);
                        testStopBtn.setAlpha(0.5f);
                    }
                });
            }
        }, "coder-test");
        t.start();
    }

    private static void postTestStatus(final String s, final int color) {
        UI.post(new Runnable() {
            public void run() {
                if (testStatus != null) {
                    testStatus.setText(s);
                    testStatus.setTextColor(color);
                }
            }
        });
    }

    // ---------------------------------------------------------- session screen

    private static void openSession(String project, String id) {
        sessionProject = project;
        sessionId = id;
        view = "session";
        fset(A, "screen", Integer.valueOf(SCREEN_CODER));
        clearWidgetRefs();

        LinearLayout shell = (LinearLayout) call(A, "shell", new Class<?>[0]);
        shell.setBackgroundColor(BG);
        View.OnClickListener back = new View.OnClickListener() {
            public void onClick(View v) {
                stopSessionRun();
                show(A);
            }
        };
        LinearLayout top = (LinearLayout) call(A, "subScreenTopBar",
                new Class<?>[]{String.class, View.OnClickListener.class, View.class},
                project, back, null);
        styleTopBar(top);
        shell.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout body = new LinearLayout(C);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(8), dp(14), dp(12));
        shell.addView(body, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        ScrollView sv = new ScrollView(C);
        sv.setFillViewport(true);
        sesOut = new TextView(C);
        sesOut.setTypeface(Typeface.MONOSPACE);
        sesOut.setTextColor(LIGHT ? FG : 0xFFD8D6CE);
        sesOut.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        sesOut.setTextIsSelectable(true);
        sesOut.setLineSpacing(dp(2), 1f);
        sesOut.setPadding(dp(10), dp(10), dp(10), dp(10));
        sesOut.setBackground(roundBg(LIGHT ? SURFACE : 0xFF1B1B1B, 10, 0));
        sv.addView(sesOut, new ScrollView.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        body.addView(sv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        String old = readSessionLog(id);
        if (old.length() == 0) {
            old = "Project: /root/projects/" + project + "\nRun a command below.\n";
        }
        sesOut.setText(old);

        LinearLayout inputRow = new LinearLayout(C);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText input = new EditText(C);
        input.setTypeface(TF);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        input.setTextColor(FG);
        input.setHintTextColor(SEC);
        input.setHint("Command, e.g. python3 app.py");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setPadding(dp(12), dp(11), dp(12), dp(11));
        input.setBackground(roundBg(LIGHT ? SURFACE : 0xFF1B1B1B, 10, DIV));
        inputRow.addView(input, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sesRunBtn = button("Run", true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.setMarginStart(dp(8));
        inputRow.addView(sesRunBtn, rlp);
        LinearLayout.LayoutParams irlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        irlp.topMargin = dp(8);
        body.addView(inputRow, irlp);

        LinearLayout statusRow = new LinearLayout(C);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        sesStatus = tx("Ready", 12f, SEC, false);
        statusRow.addView(sesStatus, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        sesStopBtn = button("Stop", false);
        sesStopBtn.setEnabled(false);
        sesStopBtn.setAlpha(0.5f);
        statusRow.addView(sesStopBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        srlp.topMargin = dp(8);
        body.addView(statusRow, srlp);

        sesRunBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                runSessionCommand(input.getText().toString());
            }
        });
        sesStopBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                CoderLinux.RunHandle h = sessionHandle;
                if (h != null) {
                    h.stop();
                }
                if (sesStatus != null) {
                    sesStatus.setText("Stopping...");
                }
            }
        });

        installShell(shell);
    }

    private static void stopSessionRun() {
        CoderLinux.RunHandle h = sessionHandle;
        if (h != null) {
            h.stop();
        }
    }

    private static void runSessionCommand(String raw) {
        final String cmd = raw == null ? "" : raw.trim();
        if (cmd.length() == 0 || sessionRunning) {
            return;
        }
        if (sessionProject == null || sessionProject.length() == 0) {
            return;
        }
        if (!L.isReady()) {
            append(sesOut, "Linux is not set up yet. Go back and tap Set up Linux.\n");
            return;
        }
        if (sessionId == null) {
            sessionId = createSession(sessionProject, cmd);
        } else {
            touchSession(sessionId, sessionProject, cmd);
        }
        final String sid = sessionId;
        final String project = sessionProject;
        final CoderLinux linux = L;
        sessionRunning = true;
        append(sesOut, "$ " + cmd + "\n");
        appendLog(sid, "$ " + cmd + "\n");
        if (sesRunBtn != null) {
            sesRunBtn.setEnabled(false);
            sesRunBtn.setAlpha(0.6f);
        }
        if (sesStopBtn != null) {
            sesStopBtn.setEnabled(true);
            sesStopBtn.setAlpha(1f);
        }
        if (sesStatus != null) {
            sesStatus.setText("Running (timeout " + RUN_TIMEOUT_SEC + "s)...");
            sesStatus.setTextColor(SEC);
        }
        Thread t = new Thread(new Runnable() {
            public void run() {
                final CoderLinux.RunHandle h = linux.start(cmd,
                        "/root/projects/" + project, new CoderLinux.RunListener() {
                            public void output(String line) {
                                append(sesOut, line + "\n");
                                appendLog(sid, line + "\n");
                            }
                        });
                sessionHandle = h;
                if (h == null) {
                    append(sesOut, "Failed to start proot.\n");
                    appendLog(sid, "Failed to start proot.\n");
                    finishSessionRun("Failed to start", DANGER);
                    return;
                }
                try {
                    h.await(RUN_TIMEOUT_SEC);
                } catch (InterruptedException ignored) {
                }
                String footer;
                int color;
                if (h.timedOut) {
                    footer = "[timeout after " + RUN_TIMEOUT_SEC + "s]";
                    color = DANGER;
                } else if (h.stopped()) {
                    footer = "[stopped]";
                    color = SEC;
                } else {
                    footer = "[exit " + h.exitCode() + "]";
                    color = h.exitCode() == 0 ? OK : DANGER;
                }
                append(sesOut, footer + "\n");
                appendLog(sid, footer + "\n");
                finishSessionRun(footer, color);
            }
        }, "coder-cmd");
        t.start();
    }

    private static void finishSessionRun(final String status, final int color) {
        sessionRunning = false;
        sessionHandle = null;
        UI.post(new Runnable() {
            public void run() {
                if (sesStatus != null) {
                    sesStatus.setText(status);
                    sesStatus.setTextColor(color);
                }
                if (sesRunBtn != null) {
                    sesRunBtn.setEnabled(true);
                    sesRunBtn.setAlpha(1f);
                }
                if (sesStopBtn != null) {
                    sesStopBtn.setEnabled(false);
                    sesStopBtn.setAlpha(0.5f);
                }
            }
        });
    }

    // -------------------------------------------------------------- sessions

    private static SharedPreferences prefs() {
        return C.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static void saveTab(String tab) {
        prefs().edit().putString("last_tab", tab).apply();
    }

    private static JSONArray sessions() {
        try {
            return new JSONArray(prefs().getString("sessions", "[]"));
        } catch (Throwable e) {
            return new JSONArray();
        }
    }

    private static void saveSessions(JSONArray arr) {
        prefs().edit().putString("sessions", arr.toString()).apply();
    }

    private static String createSession(String project, String cmd) {
        String id = "s" + System.currentTimeMillis();
        JSONArray arr = new JSONArray();
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("project", project);
            o.put("last", cmd);
            o.put("ts", System.currentTimeMillis());
            arr.put(o);
            JSONArray old = sessions();
            for (int i = 0; i < old.length() && i < 9; i++) {
                arr.put(old.get(i));
            }
        } catch (Throwable ignored) {
        }
        saveSessions(arr);
        return id;
    }

    private static void touchSession(String id, String project, String last) {
        JSONArray old = sessions();
        JSONArray arr = new JSONArray();
        try {
            JSONObject cur = new JSONObject();
            cur.put("id", id);
            cur.put("project", project);
            cur.put("last", last);
            cur.put("ts", System.currentTimeMillis());
            arr.put(cur);
            for (int i = 0; i < old.length() && arr.length() < 10; i++) {
                JSONObject o = old.optJSONObject(i);
                if (o == null || id.equals(o.optString("id", ""))) {
                    continue;
                }
                arr.put(o);
            }
        } catch (Throwable ignored) {
        }
        saveSessions(arr);
    }

    private static File sessionLogFile(String id) {
        return new File(L.sessionsDir, id + ".log");
    }

    private static String readSessionLog(String id) {
        if (id == null) {
            return "";
        }
        File f = sessionLogFile(id);
        if (!f.isFile()) {
            return "";
        }
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                bo.write(buf, 0, n);
                if (bo.size() > 200000) {
                    break;
                }
            }
            in.close();
            String s = new String(bo.toByteArray(), StandardCharsets.UTF_8);
            if (s.length() > 100000) {
                s = s.substring(s.length() - 100000);
            }
            return s;
        } catch (Throwable e) {
            return "";
        }
    }

    private static void appendLog(String id, String s) {
        if (id == null) {
            return;
        }
        synchronized (LOG_LOCK) {
            FileOutputStream o = null;
            try {
                o = new FileOutputStream(sessionLogFile(id), true);
                o.write(s.getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) {
            } finally {
                if (o != null) {
                    try {
                        o.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private static String timeAgo(long ts) {
        try {
            return new SimpleDateFormat("MMM d, HH:mm", Locale.US).format(new Date(ts));
        } catch (Throwable e) {
            return "";
        }
    }

    // ------------------------------------------------------------- widgets

    private static LinearLayout row(String title, String sub, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(C);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(54));
        r.setPadding(dp(4), dp(8), dp(4), dp(8));
        r.setBackground(ripple());
        r.setClickable(true);
        r.setOnClickListener(click);
        LinearLayout col = new LinearLayout(C);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(tx(title, 15f, FG, false));
        if (sub != null && sub.length() > 0) {
            TextView s = tx(sub, 12f, SEC, false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            slp.topMargin = dp(2);
            col.addView(s, slp);
        }
        r.addView(col, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(tx("\u203A", 18f, SEC, false));
        return r;
    }

    private static TextView button(String label, boolean primary) {
        TextView b = tx(label, 14f, primary ? ONACC : FG, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(18), dp(11), dp(18), dp(11));
        GradientDrawable g = new GradientDrawable();
        g.setColor(primary ? ACCENT : SURFACE);
        g.setCornerRadius(dp(10));
        b.setBackground(g);
        b.setClickable(true);
        return b;
    }

    private static TextView section(String label) {
        TextView v = tx(label, 12f, SEC, true);
        v.setLetterSpacing(0.06f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(24);
        lp.bottomMargin = dp(6);
        v.setLayoutParams(lp);
        return v;
    }

    private static View divider() {
        View v = new View(C);
        v.setBackgroundColor(DIV);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(18);
        lp.bottomMargin = dp(4);
        v.setLayoutParams(lp);
        return v;
    }

    private static GradientDrawable roundBg(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) {
            g.setStroke(dp(1), strokeColor);
        }
        return g;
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
                    } else if (k instanceof android.widget.ImageView) {
                        ((android.widget.ImageView) k)
                                .setImageTintList(android.content.res.ColorStateList.valueOf(FG));
                    }
                }
            } else {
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

    private static void toast(final String s) {
        UI.post(new Runnable() {
            public void run() {
                if (C != null) {
                    Toast.makeText(C, s, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    // --------------------------------------------------------------- output

    private static void append(final TextView tv, final String s) {
        if (tv == null) {
            return;
        }
        UI.post(new Runnable() {
            public void run() {
                tv.append(s);
                try {
                    ViewParent p = tv.getParent();
                    if (p instanceof ScrollView) {
                        ((ScrollView) p).fullScroll(View.FOCUS_DOWN);
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    // ------------------------------------------------------------- plumbing

    private static RippleDrawable ripple() {
        return (RippleDrawable) call(A, "ripple",
                new Class<?>[]{int.class, int.class, int.class}, 0, 0, 0);
    }

    private static int dp(float v) {
        return (int) (v * C.getResources().getDisplayMetrics().density + 0.5f);
    }

    private static Object fget(Object o, String name) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (Exception e) {
            throw new RuntimeException("CoderMode field " + name, e);
        }
    }

    private static void fset(Object o, String name, Object value) {
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.set(o, value);
        } catch (Exception e) {
            throw new RuntimeException("CoderMode set " + name, e);
        }
    }

    private static Object call(Object o, String name, Class<?>[] sig, Object... args) {
        try {
            Method m = o.getClass().getDeclaredMethod(name, sig);
            m.setAccessible(true);
            return m.invoke(o, args);
        } catch (Exception e) {
            throw new RuntimeException("CoderMode call " + name, e);
        }
    }
}
