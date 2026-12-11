package com.lumi.uxpatcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Settings screen: a side menu with one page per area (Theme, Dock, Library, Gamepad, Advanced),
 * and an Apply bar at the bottom that force-stops the patched apps. Saved settings are mirrored to
 * Settings.Global through root.
 */
public class MainActivity extends Activity {

    private static final String TAG = "UXPatcher";
    private static final String VRSHELL = "com.oculus.vrshell";
    private static final String SYSTEMUX = "com.oculus.systemux";

    /** Force-stop order: apps first, VrShell last (it relaunches everything). Quick Settings dies with Settings. */
    private static final List<String> KILL_ORDER = Arrays.asList(
            "com.oculus.vralertservice",
            "com.oculus.panelapp.settings",
            "com.oculus.browser",
            "com.oculus.metacam",
            "com.oculus.hzosgallery",
            "com.oculus.store",
            "com.oculus.tv",
            "com.oculus.helpcenter",
            "com.oculus.systemutilities",
            "com.oculus.socialplatform",
            "com.oculus.horizon",
            SYSTEMUX,
            "com.oculus.panelapp.library",
            "com.oculus.os.vrlockscreen",
            VRSHELL
    );

    // Same palette as Settings Patcher
    private static final int COLOR_BG      = Color.parseColor("#0F0F1A");
    private static final int COLOR_CARD    = Color.parseColor("#1A1A2E");
    private static final int COLOR_ACCENT  = Color.parseColor("#7B68EE");
    private static final int COLOR_LABEL   = Color.parseColor("#B3A6FF");   // lighter accent, readable as small text
    private static final int COLOR_TEXT    = Color.WHITE;
    private static final int COLOR_DIM     = Color.parseColor("#9090B0");
    private static final int COLOR_NAV     = Color.parseColor("#C4C4DC");
    private static final int COLOR_LINE    = Color.parseColor("#22223A");
    private static final int COLOR_KILL    = Color.parseColor("#C62828");
    private static final int COLOR_BUTTON2 = Color.parseColor("#2A2A44");
    private static final int COLOR_SET     = Color.parseColor("#5B4BC4");
    private static final int COLOR_WARN_BG = Color.parseColor("#3D2410");
    private static final int COLOR_WARN_TX = Color.parseColor("#FFCC80");

    private static final int WIDE_DP = 700;
    private static final String KEY_VALUE_ENTRY = "ui_value_entry";
    private static final String KEY_PENDING = "ui_pending_changes";
    private static final String KEY_DEBUG_UNLOCKED = "debug_unlocked";
    private static final String STATE_PAGE = "page";

    // ── Pages ─────────────────────────────────────────────────────────────────────────────
    private static final int PAGE_THEME = 0, PAGE_DOCK = 1, PAGE_LIBRARY = 2, PAGE_GAMEPAD = 3, PAGE_ADVANCED = 4;
    private static final String[] PAGE_NAMES = {"Theme", "Dock", "Library", "Gamepad", "Advanced"};
    private static final String[] PAGE_DESCS = {
            "Colors for the dock, menus and Meta system apps.",
            "What shows on the dock and in what order.",
            "Tabs in the app library.",
            "Gamepad mode in apps. Only shown when gamepad mode is on in the system.",
            "Debug options and how applying works."
    };

    private SharedPreferences prefs;
    private boolean wide;
    private int currentPage = PAGE_THEME;
    private final LinearLayout[] pages = new LinearLayout[PAGE_NAMES.length];
    private final TextView[] navItems = new TextView[PAGE_NAMES.length];
    private TextView pageTitle, pageDesc, pendingText;
    private ScrollView scroll;
    private Button killBtn;
    private View footer;
    private FrameLayout snackHost;
    private View snackView;
    private final Runnable snackHide = this::hideSnack;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = openPrefs();

        if (getActionBar() != null) getActionBar().hide();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().setStatusBarColor(COLOR_BG);
        getWindow().setNavigationBarColor(COLOR_BG);

        wide = getResources().getConfiguration().screenWidthDp >= WIDE_DP;
        final int pad = dp(wide ? 28 : 20);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(COLOR_BG);
        root.setBaselineAligned(false);

        // ── Side menu ─────────────────────────────────────────────────────────────────────
        root.addView(buildNav(), new LinearLayout.LayoutParams(
                dp(wide ? 220 : 170), LinearLayout.LayoutParams.MATCH_PARENT));
        View navLine = new View(this);
        navLine.setBackgroundColor(COLOR_LINE);
        root.addView(navLine, new LinearLayout.LayoutParams(dp(1), LinearLayout.LayoutParams.MATCH_PARENT));

        // ── Page area: header, scrolling page, Apply bar ──────────────────────────────────
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        root.addView(main, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(pad, dp(20), pad, dp(12));
        pageTitle = new TextView(this);
        pageTitle.setTextColor(COLOR_TEXT);
        pageTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        pageTitle.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(pageTitle);
        pageDesc = new TextView(this);
        pageDesc.setTextColor(COLOR_DIM);
        pageDesc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(4);
        header.addView(pageDesc, descLp);
        main.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout pageHost = new LinearLayout(this);
        pageHost.setOrientation(LinearLayout.VERTICAL);
        // bottom room so the last card clears the edge when scrolled to the end
        pageHost.setPadding(pad, dp(4), pad, dp(32));
        scroll.addView(pageHost, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        main.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        for (int i = 0; i < pages.length; i++) {
            pages[i] = new LinearLayout(this);
            pages[i].setOrientation(LinearLayout.VERTICAL);
            pages[i].setVisibility(View.GONE);
            pageHost.addView(pages[i], new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        buildThemePage(pages[PAGE_THEME]);
        buildDockPage(pages[PAGE_DOCK]);
        buildLibraryPage(pages[PAGE_LIBRARY]);
        buildGamepadPage(pages[PAGE_GAMEPAD]);
        buildAdvancedPage(pages[PAGE_ADVANCED]);

        View footLine = new View(this);
        footLine.setBackgroundColor(COLOR_LINE);
        main.addView(footLine, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        footer = buildFooter(pad);
        main.addView(footer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // keep the Apply bar and scroll area above any bottom system bar
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, 0, 0, insets.getSystemWindowInsetBottom());
            return insets;
        });

        snackHost = new FrameLayout(this);
        snackHost.addView(root, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(snackHost);

        // Gamepad stays hidden until checkGamepadMode() finds gamepad mode on
        navItems[PAGE_GAMEPAD].setVisibility(View.GONE);
        int start = savedInstanceState != null ? savedInstanceState.getInt(STATE_PAGE, PAGE_THEME) : PAGE_THEME;
        if (start == PAGE_GAMEPAD) start = PAGE_THEME;   // until the check confirms gamepad mode
        showPage(start);
        updatePending();
        requestRoot();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_PAGE, currentPage);
    }

    @Override
    protected void onResume() {
        super.onResume();
        checkGamepadMode();
    }

    // ── Side menu ─────────────────────────────────────────────────────────────────────────

    private View buildNav() {
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.VERTICAL);
        nav.setPadding(dp(12), dp(20), dp(12), dp(16));

        TextView titleTv = new TextView(this);
        titleTv.setText("UX Patcher");
        titleTv.setTextColor(COLOR_TEXT);
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setPadding(dp(14), 0, dp(14), dp(16));
        nav.addView(titleTv);

        // Easter egg: 7 quick taps on the title shows the debug options under Advanced
        final int[] tapCount = {0};
        final long[] lastTap = {0L};
        titleTv.setOnClickListener(v -> {
            long now = System.currentTimeMillis();
            if (now - lastTap[0] > 700) tapCount[0] = 0;
            lastTap[0] = now;
            if (++tapCount[0] >= 7) {
                tapCount[0] = 0;
                prefs.edit().putBoolean(KEY_DEBUG_UNLOCKED, true).apply();
                if (debugCard != null) debugCard.setVisibility(View.VISIBLE);
                snack("Debug options unlocked under Advanced", false);
            }
        });

        for (int i = 0; i < PAGE_NAMES.length; i++) {
            final int page = i;
            TextView item = new TextView(this);
            item.setText(PAGE_NAMES[i]);
            item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(14), 0, dp(14), 0);
            item.setFocusable(true);
            item.setClickable(true);
            item.setOnClickListener(v -> showPage(page));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
            lp.bottomMargin = dp(4);
            nav.addView(item, lp);
            navItems[i] = item;
        }

        View spacer = new View(this);
        nav.addView(spacer, new LinearLayout.LayoutParams(0, 0, 1f));

        TextView version = new TextView(this);
        version.setText("Version " + versionName());
        version.setTextColor(COLOR_DIM);
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        version.setPadding(dp(14), 0, dp(14), 0);
        nav.addView(version);
        return nav;
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private void showPage(int page) {
        if (page < 0 || page >= pages.length) page = PAGE_THEME;
        currentPage = page;
        for (int i = 0; i < pages.length; i++) {
            boolean sel = i == page;
            pages[i].setVisibility(sel ? View.VISIBLE : View.GONE);
            navItems[i].setTextColor(sel ? COLOR_TEXT : COLOR_NAV);
            navItems[i].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            navItems[i].setBackground(sel ? rounded(COLOR_BUTTON2, 10) : null);
        }
        pageTitle.setText(PAGE_NAMES[page]);
        pageDesc.setText(PAGE_DESCS[page]);
        scroll.scrollTo(0, 0);
        if (page == PAGE_GAMEPAD) loadApps();
    }

    // ── Apply bar ─────────────────────────────────────────────────────────────────────────

    private View buildFooter(int pad) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(pad, dp(12), pad, dp(16));

        pendingText = new TextView(this);
        pendingText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tlp.rightMargin = dp(16);
        bar.addView(pendingText, tlp);

        killBtn = new Button(this);
        killBtn.setText("Apply (restart apps)");
        killBtn.setTextColor(COLOR_TEXT);
        killBtn.setAllCaps(false);
        killBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        killBtn.setTypeface(Typeface.DEFAULT_BOLD);
        killBtn.setBackground(rounded(COLOR_KILL, 8));
        killBtn.setPadding(dp(24), dp(12), dp(24), dp(12));
        killBtn.setOnClickListener(v -> forceStopAllProcesses());
        bar.addView(killBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return bar;
    }

    /** A setting was saved: one more change waits for Apply */
    private void markPending() {
        prefs.edit().putInt(KEY_PENDING, prefs.getInt(KEY_PENDING, 0) + 1).apply();
        updatePending();
    }

    private void updatePending() {
        int n = prefs.getInt(KEY_PENDING, 0);
        pendingText.setText(n == 0 ? "No changes waiting"
                : n == 1 ? "1 change saved, not applied yet"
                : n + " changes saved, not applied yet");
        pendingText.setTextColor(n == 0 ? COLOR_DIM : COLOR_TEXT);
    }

    // ── Theme page ────────────────────────────────────────────────────────────────────────

    private void buildThemePage(LinearLayout page) {
        LinearLayout bgToggleCard = card(page);
        bgToggleCard.setPadding(dp(16), dp(6), dp(16), dp(6));      // one slim row, no section label
        Switch bgSwitch = prefSwitch(bgToggleCard, "Background theming", Prefs.KEY_BG_ENABLED, true);
        ((LinearLayout.LayoutParams) bgSwitch.getLayoutParams()).topMargin = 0;

        // background always has a colour; accent and text can be off (Meta's own)
        colorTargets.add(new ColorTarget("Background", Prefs.KEY_BG, false, 0x000000, "Reset to black"));
        colorTargets.add(new ColorTarget("Accent", Prefs.KEY_ACCENT, true, 0xFFFFFF, "Use Meta default"));
        colorTargets.add(new ColorTarget("Text", Prefs.KEY_TEXT, true, 0xFFFFFF, "Use Meta default"));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        row.setBaselineAligned(false);
        page.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout list = newCard();
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
        for (ColorTarget t : colorTargets) list.addView(t.buildRow());
        LinearLayout.LayoutParams listLp = new LinearLayout.LayoutParams(
                wide ? dp(260) : LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (wide) listLp.rightMargin = dp(10);
        listLp.bottomMargin = dp(10);
        row.addView(list, listLp);

        LinearLayout editor = newCard();
        buildColorEditor(editor);
        LinearLayout.LayoutParams edLp = wide
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        edLp.bottomMargin = dp(10);
        row.addView(editor, edLp);

        selectColor(colorTargets.get(0));
    }

    // ── Colour handling ───────────────────────────────────────────────────────────────────

    /** "#RRGGBB", "RRGGBB", "#RGB", "0xRRGGBB" -> RGB int, or null when it is not a colour. */
    private static Integer parseHex(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.startsWith("#")) t = t.substring(1);
        else if (t.toLowerCase().startsWith("0x")) t = t.substring(2);
        if (t.length() == 3) {
            t = "" + t.charAt(0) + t.charAt(0) + t.charAt(1) + t.charAt(1) + t.charAt(2) + t.charAt(2);
        }
        if (t.length() != 6) return null;
        try {
            return Integer.parseInt(t, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * One colour setting (background, accent or text). The editor's left button resets it to
     * {@code defRgb} (optional == false) or turns it off (stores Prefs.OFF).
     */
    private final class ColorTarget {
        final String name, key, resetText;
        final boolean optional;
        final int defRgb;
        int red, green, blue;
        boolean off;
        LinearLayout row;
        View swatch;
        TextView value;

        ColorTarget(String name, String key, boolean optional, int defRgb, String resetText) {
            this.name = name;
            this.key = key;
            this.optional = optional;
            this.defRgb = defRgb;
            this.resetText = resetText;
            int saved = prefs.getInt(key, optional ? Prefs.OFF : (Prefs.DEFAULT_BG & 0xFFFFFF));
            off = optional && saved == Prefs.OFF;
            int rgb = off ? defRgb : (saved & 0xFFFFFF);
            red = Color.red(rgb);
            green = Color.green(rgb);
            blue = Color.blue(rgb);
        }

        int rgb() { return Color.rgb(red, green, blue); }

        String hex() { return String.format("#%02X%02X%02X", red, green, blue); }

        View buildRow() {
            row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), 0, dp(12), 0);
            row.setMinimumHeight(dp(52));
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> selectColor(this));

            swatch = new View(MainActivity.this);
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(dp(22), dp(22));
            swLp.rightMargin = dp(12);
            row.addView(swatch, swLp);

            TextView label = new TextView(MainActivity.this);
            label.setText(name);
            label.setTextColor(COLOR_TEXT);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            value = new TextView(MainActivity.this);
            value.setTextColor(COLOR_DIM);
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            value.setTypeface(Typeface.MONOSPACE);
            row.addView(value);

            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            refreshRow();
            return row;
        }

        void refreshRow() {
            if (row == null) return;
            GradientDrawable sw = new GradientDrawable();
            sw.setShape(GradientDrawable.OVAL);
            sw.setColor(off ? (rgb() & 0x00FFFFFF) | 0x66000000 : rgb());
            sw.setStroke(dp(1), COLOR_DIM);
            swatch.setBackground(sw);
            value.setText(off ? "Meta default" : hex());
            row.setBackground(this == selected ? rounded(COLOR_BUTTON2, 10) : null);
        }
    }

    private final List<ColorTarget> colorTargets = new ArrayList<>();
    private ColorTarget selected;

    // the one shared colour editor
    private boolean updating;                  // set while the code itself changes the sliders / hex field
    private TextView editorLabel, editorStatus, modeBtn;
    private View preview;
    private EditText hexEdit;
    private Button resetBtn;
    private final Channel[] ch = new Channel[3];

    /** Preview, hex field, R/G/B sliders (or number fields), reset and Set color, for the selected colour */
    private void buildColorEditor(LinearLayout card) {
        editorLabel = sectionLabel(card, "");

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        preview = new View(this);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        pvLp.rightMargin = dp(16);
        head.addView(preview, pvLp);

        LinearLayout hexCol = new LinearLayout(this);
        hexCol.setOrientation(LinearLayout.VERTICAL);
        hexEdit = new EditText(this);
        hexEdit.setTextColor(COLOR_TEXT);
        hexEdit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        hexEdit.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        hexEdit.setGravity(Gravity.CENTER);
        hexEdit.setSingleLine(true);
        hexEdit.setSelectAllOnFocus(true);
        hexEdit.setBackground(rounded(Color.parseColor("#22FFFFFF"), 10));
        hexEdit.setPadding(dp(14), dp(8), dp(14), dp(8));
        hexEdit.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        hexEdit.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        hexEdit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(10)});
        hexEdit.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                if (updating || selected == null) return;
                Integer v = parseHex(e.toString());
                if (v == null) return;                  // still typing
                setRgb(v);
                selected.off = false;
                refreshEditor(false);
            }
        });
        hexEdit.setOnEditorActionListener((v, action, ev) -> {
            hexEdit.clearFocus();
            refreshEditor(true);                        // rewrite as #RRGGBB
            return false;
        });
        hexEdit.setOnFocusChangeListener((v, focus) -> { if (!focus) refreshEditor(true); });
        hexCol.addView(hexEdit, new LinearLayout.LayoutParams(dp(170), LinearLayout.LayoutParams.WRAP_CONTENT));

        editorStatus = new TextView(this);
        editorStatus.setTextColor(COLOR_DIM);
        editorStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(6);
        hexCol.addView(editorStatus, stLp);
        head.addView(hexCol);

        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headLp.bottomMargin = dp(8);
        card.addView(head, headLp);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView modeLabel = new TextView(this);
        modeLabel.setText("RGB");
        modeLabel.setTextColor(COLOR_DIM);
        modeLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        modeRow.addView(modeLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        modeBtn = new TextView(this);
        modeBtn.setTextColor(COLOR_LABEL);
        modeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        modeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        modeBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        modeBtn.setOnClickListener(v -> {
            prefs.edit().putBoolean(KEY_VALUE_ENTRY, !prefs.getBoolean(KEY_VALUE_ENTRY, false)).apply();
            applyMode();
        });
        modeRow.addView(modeBtn);
        card.addView(modeRow);

        ch[0] = slider(card, "Red", 0, Color.parseColor("#EF5350"), v -> { if (!updating && selected != null) { selected.red = v; touched(); } });
        ch[1] = slider(card, "Green", 0, Color.parseColor("#66BB6A"), v -> { if (!updating && selected != null) { selected.green = v; touched(); } });
        ch[2] = slider(card, "Blue", 0, Color.parseColor("#42A5F5"), v -> { if (!updating && selected != null) { selected.blue = v; touched(); } });

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);

        resetBtn = flatButton("", COLOR_BUTTON2);
        resetBtn.setOnClickListener(v -> {
            if (selected == null) return;
            setRgb(selected.defRgb);
            selected.off = selected.optional;
            refreshEditor(true);
            saveColor();
        });
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rl.rightMargin = dp(6);
        buttons.addView(resetBtn, rl);

        Button set = flatButton("Set color", COLOR_SET);
        set.setOnClickListener(v -> {
            if (selected == null) return;
            // use the hex field as typed
            Integer typed = parseHex(hexEdit.getText().toString());
            if (typed != null) setRgb(typed);
            selected.off = false;
            hexEdit.clearFocus();
            refreshEditor(true);
            saveColor();
        });
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        sl.leftMargin = dp(6);
        buttons.addView(set, sl);

        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bl.topMargin = dp(10);
        card.addView(buttons, bl);

        applyMode();
    }

    /** Points the editor at {@code t}. Slider moves not yet set stay with the colour they were made on. */
    private void selectColor(ColorTarget t) {
        selected = t;
        hexEdit.clearFocus();
        setRgb(t.rgb());
        refreshEditor(true);
        for (ColorTarget c : colorTargets) c.refreshRow();
    }

    /** Sliders, or number fields for typing the channel values */
    private void applyMode() {
        boolean typed = prefs.getBoolean(KEY_VALUE_ENTRY, false);
        for (Channel c : ch) {
            c.bar.setVisibility(typed ? View.GONE : View.VISIBLE);
            c.text.setVisibility(typed ? View.GONE : View.VISIBLE);
            c.edit.setVisibility(typed ? View.VISIBLE : View.GONE);
        }
        modeBtn.setText(typed ? "Use sliders" : "Type values");
    }

    /** Moves the sliders to {@code rgb} without firing their listeners, and stores it in the selected colour */
    private void setRgb(int rgb) {
        selected.red = Color.red(rgb);
        selected.green = Color.green(rgb);
        selected.blue = Color.blue(rgb);
        updating = true;
        ch[0].bar.setProgress(selected.red);
        ch[1].bar.setProgress(selected.green);
        ch[2].bar.setProgress(selected.blue);
        updating = false;
    }

    /** A slider moved: custom colour preview, saved on "Set color" */
    private void touched() {
        selected.off = false;
        refreshEditor(true);
    }

    /** @param rewriteHex false while the user types in the hex field */
    private void refreshEditor(boolean rewriteHex) {
        ColorTarget t = selected;
        if (t == null) return;
        String hex = t.hex();

        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(t.off ? (t.rgb() & 0x00FFFFFF) | 0x66000000 : t.rgb());
        d.setStroke(dp(2), COLOR_DIM);
        preview.setBackground(d);

        editorLabel.setText("EDITING: " + t.name.toUpperCase());
        editorStatus.setText(t.off ? "Not applied: Meta's own color is used" : "Custom color");
        resetBtn.setText(t.resetText);
        t.refreshRow();

        if (rewriteHex) {
            String now = hexEdit.getText().toString();
            if (!now.equals(hex)) {
                updating = true;
                hexEdit.setText(hex);
                updating = false;
            }
        }
    }

    private void saveColor() {
        ColorTarget t = selected;
        prefs.edit().putInt(t.key, t.off ? Prefs.OFF : t.rgb() & 0xFFFFFF).apply();
        pushToGlobal();
        markPending();
    }

    private interface IntConsumer { void accept(int v); }

    /** The widgets of one colour channel */
    private static final class Channel {
        SeekBar bar;
        TextView text;
        EditText edit;
    }

    private static int parseChannel(CharSequence cs) {
        try { return Math.min(255, Integer.parseInt(cs.toString().trim())); } catch (NumberFormatException e) { return -1; }
    }

    /** One colour channel: label, value (a number field in value mode) and a 0..255 SeekBar */
    private Channel slider(LinearLayout parent, String label, int start, int tint, IntConsumer onChange) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(rounded(Color.parseColor("#22FFFFFF"), 10));
        box.setPadding(dp(14), dp(10), dp(14), dp(6));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(COLOR_TEXT);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        row.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView value = new TextView(this);
        value.setText(String.valueOf(start));
        value.setTextColor(COLOR_DIM);
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        row.addView(value);

        final SeekBar bar = new SeekBar(this);
        final EditText edit = new EditText(this);
        final boolean[] syncing = new boolean[1];       // set while the code itself writes the number field
        edit.setText(String.valueOf(start));
        edit.setTextColor(COLOR_TEXT);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        edit.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        edit.setGravity(Gravity.CENTER);
        edit.setSingleLine(true);
        edit.setSelectAllOnFocus(true);
        edit.setBackground(rounded(Color.parseColor("#22FFFFFF"), 8));
        edit.setPadding(dp(8), dp(4), dp(8), dp(4));
        edit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        edit.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        edit.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(3)});
        edit.setVisibility(View.GONE);
        edit.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                if (syncing[0]) return;
                int v = parseChannel(e);
                if (v >= 0) bar.setProgress(v);
            }
        });
        edit.setOnEditorActionListener((v, action, ev) -> { edit.clearFocus(); return false; });
        edit.setOnFocusChangeListener((v, focus) -> {
            if (focus) return;
            syncing[0] = true;
            edit.setText(String.valueOf(bar.getProgress()));
            syncing[0] = false;
        });
        row.addView(edit, new LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(row);

        bar.setMax(255);
        bar.setProgress(start);
        ColorStateList tl = ColorStateList.valueOf(tint);
        bar.setProgressTintList(tl);
        bar.setThumbTintList(tl);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#44FFFFFF")));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                value.setText(String.valueOf(p));
                if (parseChannel(edit.getText()) != p) {
                    syncing[0] = true;
                    edit.setText(String.valueOf(p));
                    edit.setSelection(edit.getText().length());
                    syncing[0] = false;
                }
                onChange.accept(p);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        parent.addView(box, lp);
        Channel c = new Channel();
        c.bar = bar;
        c.text = value;
        c.edit = edit;
        return c;
    }

    // ── Dock page ─────────────────────────────────────────────────────────────────────────

    private Switch pctSwitch, iconSwitch;

    private void buildDockPage(LinearLayout page) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        row.setBaselineAligned(false);
        page.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout card = newCard();
        sectionLabel(card, "DOCK BUTTONS");
        prefSwitch(card, "Raise pin limit to " + Config.DOCK_PIN_LIMIT, Prefs.KEY_PIN_LIMIT, true);
        prefSwitch(card, "Hide profile icon", Prefs.KEY_HIDE_PROFILE, false);
        prefSwitch(card, "Hide passthrough button", Prefs.KEY_HIDE_PT, false);
        prefSwitch(card, "Hide notification badge", Prefs.KEY_HIDE_NOTIF_BADGE, false);
        pctSwitch = prefSwitch(card, "Show battery percentage", Prefs.KEY_BATT_PERCENT, true,
                (b, on) -> { if (!on && iconSwitch != null && iconSwitch.isChecked()) iconSwitch.setChecked(false); });
        iconSwitch = prefSwitch(card, "Hide battery icon", Prefs.KEY_HIDE_BATT_ICON, false,
                (b, on) -> { if (on && pctSwitch != null && !pctSwitch.isChecked()) pctSwitch.setChecked(true); });
        if (iconSwitch.isChecked() && !pctSwitch.isChecked()) pctSwitch.setChecked(true);

        LinearLayout order = newCard();
        sectionLabel(order, "BUTTON ORDER");
        prefSwitch(order, "Library button on the left", Prefs.KEY_LIB_FIRST, false);
        prefSwitch(order, "Apps section on the left", Prefs.KEY_APPS_LEFT, false);
        buildOrderList(order);

        LinearLayout.LayoutParams a = wide
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        a.bottomMargin = dp(10);
        if (wide) a.rightMargin = dp(10);
        row.addView(card, a);
        LinearLayout.LayoutParams b = wide
                ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        b.bottomMargin = dp(10);
        row.addView(order, b);
    }

    // ── Dock button order (drag to rearrange) ─────────────────────────────────────────────

    private static final String[] ORDER_TOKENS = {"profile", "qs", "notif", "pt"};
    private static final String[] ORDER_NAMES = {"Profile", "Quick settings", "Notifications", "Passthrough"};
    private final ArrayList<String> dockOrder = new ArrayList<>();
    private LinearLayout orderList;

    private void buildOrderList(LinearLayout card) {
        TextView hint = new TextView(this);
        hint.setText("Left to right on the dock. Drag to rearrange. Profile and Passthrough only show if their hide switches are off.");
        hint.setTextColor(COLOR_DIM);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(8);
        card.addView(hint, hlp);

        dockOrder.clear();
        String saved = prefs.getString(Prefs.KEY_DOCK_ORDER, Prefs.DEFAULT_DOCK_ORDER);
        for (String t : saved.split(",")) {
            t = t.trim();
            if (tokenIndex(t) >= 0 && !dockOrder.contains(t)) dockOrder.add(t);
        }
        if (!dockOrder.contains("profile")) dockOrder.add(0, "profile");
        for (String t : ORDER_TOKENS) if (!dockOrder.contains(t)) dockOrder.add(t);

        orderList = new LinearLayout(this);
        orderList.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, 0);
        card.addView(orderList, lp);
        for (int i = 0; i < dockOrder.size(); i++) {
            TextView row = new TextView(this);
            row.setTextColor(COLOR_TEXT);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackground(rounded(COLOR_BUTTON2, 10));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.setMargins(0, 0, 0, dp(6));
            orderList.addView(row, rlp);
            attachDrag(row, i);
        }
        refreshOrderRows();

        Button reset = flatButton("Reset to default order", COLOR_BUTTON2);
        reset.setOnClickListener(v -> {
            dockOrder.clear();
            dockOrder.addAll(Arrays.asList(ORDER_TOKENS));
            refreshOrderRows();
            saveDockOrder();
        });
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rl.setMargins(0, dp(4), 0, 0);
        card.addView(reset, rl);
    }

    private static int tokenIndex(String token) {
        for (int i = 0; i < ORDER_TOKENS.length; i++) if (ORDER_TOKENS[i].equals(token)) return i;
        return -1;
    }

    private void saveDockOrder() {
        StringBuilder sb = new StringBuilder();
        for (String t : dockOrder) { if (sb.length() > 0) sb.append(','); sb.append(t); }
        prefs.edit().putString(Prefs.KEY_DOCK_ORDER, sb.toString()).apply();
        pushToGlobal();
        markPending();
    }

    private void refreshOrderRows() {
        for (int i = 0; i < orderList.getChildCount(); i++) {
            TextView row = (TextView) orderList.getChildAt(i);
            row.setText("☰   " + ORDER_NAMES[tokenIndex(dockOrder.get(i))]);
            row.setTranslationY(0);
            row.setElevation(0);
            row.setAlpha(1f);
        }
    }

    private void attachDrag(final TextView row, final int index) {
        final float[] downY = new float[1];
        row.setOnTouchListener((v, ev) -> {
            int n = orderList.getChildCount();
            float step = row.getHeight() + dp(6);
            float dy = ev.getRawY() - downY[0];
            float clamped = Math.max(-index * step, Math.min((n - 1 - index) * step, dy));
            int target = Math.max(0, Math.min(n - 1, index + Math.round(clamped / step)));
            switch (ev.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downY[0] = ev.getRawY();
                    orderList.getParent().requestDisallowInterceptTouchEvent(true);
                    row.setElevation(dp(6));
                    row.setAlpha(0.85f);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    row.setTranslationY(clamped);
                    for (int j = 0; j < n; j++) {
                        if (j == index) continue;
                        float shift = 0;
                        if (j > index && j <= target) shift = -step;
                        else if (j < index && j >= target) shift = step;
                        orderList.getChildAt(j).setTranslationY(shift);
                    }
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (ev.getActionMasked() == android.view.MotionEvent.ACTION_UP && target != index) {
                        String moved = dockOrder.remove(index);
                        dockOrder.add(target, moved);
                        saveDockOrder();
                    }
                    refreshOrderRows();
                    return true;
                default:
                    return false;
            }
        });
    }

    // ── Library page ──────────────────────────────────────────────────────────────────────

    private void buildLibraryPage(LinearLayout page) {
        LinearLayout card = card(page);
        card.setPadding(dp(16), dp(6), dp(16), dp(6));
        Switch sw = prefSwitch(card, "Force Unknown Sources tab visible", Prefs.KEY_UNKNOWN_TAB, true);
        ((LinearLayout.LayoutParams) sw.getLayoutParams()).topMargin = 0;
    }

    // ── Gamepad page ──────────────────────────────────────────────────────────────────────

    /** Always allowed by the hook, so not listed */
    private static final Set<String> ALWAYS_ALLOWED = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("com.valvesoftware.steamlink", "com.xbox.pwa")));
    private static final List<String> SYSTEM_PREFIXES = Arrays.asList(
            "com.oculus.", "com.meta.", "com.facebook.", "com.android.");

    private LinearLayout appListBox;
    private TextView appListStatus;
    private boolean appsLoaded;
    private final Set<String> whitelist = new LinkedHashSet<>();

    private void buildGamepadPage(LinearLayout page) {
        LinearLayout toggle = card(page);
        toggle.setPadding(dp(16), dp(6), dp(16), dp(6));
        Switch sw = prefSwitch(toggle, "Enable gamepad unlock", Prefs.KEY_GAMEPAD_UNLOCK, false);
        ((LinearLayout.LayoutParams) sw.getLayoutParams()).topMargin = 0;

        TextView warn = new TextView(this);
        warn.setText("Turning on gamepad mode in an app may break its own navigation. Steam Link and Xbox are always on.");
        warn.setTextColor(COLOR_WARN_TX);
        warn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        warn.setLineSpacing(0, 1.2f);
        warn.setPadding(dp(16), dp(12), dp(16), dp(12));
        warn.setBackground(rounded(COLOR_WARN_BG, 12));
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wlp.bottomMargin = dp(10);
        page.addView(warn, wlp);

        LinearLayout apps = card(page);
        sectionLabel(apps, "ALLOWED APPS");
        appListStatus = new TextView(this);
        appListStatus.setText("Loading apps…");
        appListStatus.setTextColor(COLOR_DIM);
        appListStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        appListStatus.setPadding(0, dp(8), 0, dp(8));
        apps.addView(appListStatus);
        appListBox = new LinearLayout(this);
        appListBox.setOrientation(LinearLayout.VERTICAL);
        apps.addView(appListBox, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

    private static final class AppRow {
        String label, pkg;
        Drawable icon;
    }

    /** Fills the allowed-apps list the first time the Gamepad page opens, off the UI thread */
    private void loadApps() {
        if (appsLoaded) return;
        appsLoaded = true;

        whitelist.clear();
        String csv = prefs.getString(Prefs.KEY_GAMEPAD_WHITELIST, "");
        if (csv != null) {
            for (String p : csv.split(",")) {
                p = p.trim();
                if (!p.isEmpty()) whitelist.add(p);
            }
        }

        final PackageManager pm = getPackageManager();
        new Thread(() -> {
            Intent launch = new Intent(Intent.ACTION_MAIN, null);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(launch, 0);
            Set<String> seen = new HashSet<>();
            final List<AppRow> list = new ArrayList<>();
            for (ResolveInfo ri : resolved) {
                String pkg = ri.activityInfo.packageName;
                if (!seen.add(pkg)) continue;
                if (pkg.equals(Prefs.MODULE_PKG) || ALWAYS_ALLOWED.contains(pkg) || isSystemPrefix(pkg)) continue;
                AppRow r = new AppRow();
                r.pkg = pkg;
                r.label = ri.loadLabel(pm).toString();
                try { r.icon = ri.loadIcon(pm); } catch (Exception e) { r.icon = null; }
                list.add(r);
            }
            Collections.sort(list, (a, b) -> a.label.compareToIgnoreCase(b.label));
            runOnUiThread(() -> showApps(list));
        }, "UXPatcher-apps").start();
    }

    private void showApps(List<AppRow> list) {
        if (isFinishing()) return;
        if (list.isEmpty()) {
            appListStatus.setText("No user-installed apps found.");
            return;
        }
        appListStatus.setVisibility(View.GONE);
        for (AppRow app : list) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));
            row.setMinimumHeight(dp(52));

            ImageView icon = new ImageView(this);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            icon.setImageDrawable(app.icon);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(36), dp(36));
            ilp.rightMargin = dp(12);
            row.addView(icon, ilp);

            LinearLayout text = new LinearLayout(this);
            text.setOrientation(LinearLayout.VERTICAL);
            TextView name = new TextView(this);
            name.setText(app.label);
            name.setTextColor(COLOR_TEXT);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            text.addView(name);
            TextView pkg = new TextView(this);
            pkg.setText(app.pkg);
            pkg.setTextColor(COLOR_DIM);
            pkg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            text.addView(pkg);
            row.addView(text, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            final Switch sw = styledSwitch(null);
            sw.setContentDescription("Allow " + app.label);
            sw.setChecked(whitelist.contains(app.pkg));
            final String p = app.pkg;
            sw.setOnCheckedChangeListener((b, on) -> {
                if (on) whitelist.add(p); else whitelist.remove(p);
                saveWhitelist();
            });
            row.addView(sw);
            row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));

            appListBox.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private void saveWhitelist() {
        StringBuilder sb = new StringBuilder();
        for (String p : whitelist) { if (sb.length() > 0) sb.append(','); sb.append(p); }
        prefs.edit().putString(Prefs.KEY_GAMEPAD_WHITELIST, sb.toString()).apply();
        pushToGlobal();
        markPending();
    }

    private static boolean isSystemPrefix(String pkg) {
        for (String prefix : SYSTEM_PREFIXES) if (pkg.startsWith(prefix)) return true;
        return false;
    }

    /** Re-reads the OS gamepad setting and shows/hides the Gamepad page (runs on every launch/resume) */
    private void checkGamepadMode() {
        new Thread(() -> {
            // Ask the OS config itself, not Singularity's saved toggle
            boolean enabled = runAsRoot(
                    "grep -qiE '^oculus_systemshell:emulated_gamepad_shell_enabled,(.*,)?[[:space:]]*true[[:space:]]*$'" +
                    " /data/data/com.oculus.vrshell/files/deviceconfig_cache_v2.txt", true);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                navItems[PAGE_GAMEPAD].setVisibility(enabled ? View.VISIBLE : View.GONE);
                if (!enabled && currentPage == PAGE_GAMEPAD) showPage(PAGE_THEME);
            });
        }, "UXPatcher-gamepad-check").start();
    }

    // ── Advanced page ─────────────────────────────────────────────────────────────────────

    private LinearLayout debugCard;

    private void buildAdvancedPage(LinearLayout page) {
        debugCard = card(page);
        sectionLabel(debugCard, "DEBUG");
        boolean anyDebug = prefs.getBoolean(Prefs.KEY_DEBUG_BG, false)
                || prefs.getBoolean(Prefs.KEY_DEBUG_DUMP, false)
                || prefs.getBoolean(Prefs.KEY_LOG_PINNING, false);
        Switch debugSwitch = styledSwitch("Debug logging and dumps");
        debugSwitch.setChecked(anyDebug);
        debugSwitch.setOnCheckedChangeListener((b, on) -> {
            prefs.edit()
                    .putBoolean(Prefs.KEY_DEBUG_BG, on)
                    .putBoolean(Prefs.KEY_DEBUG_DUMP, on)
                    .putBoolean(Prefs.KEY_LOG_PINNING, on)
                    .apply();
            pushToGlobal();
            markPending();
        });
        debugCard.addView(debugSwitch, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        hint(debugCard, "Turns on background debugging, layout dumps and dock pinning logs.");
        debugCard.setVisibility(
                anyDebug || prefs.getBoolean(KEY_DEBUG_UNLOCKED, false) ? View.VISIBLE : View.GONE);

        LinearLayout about = card(page);
        sectionLabel(about, "APPLYING CHANGES");
        hint(about, "Changes save right away. Apply restarts the patched Meta apps so they load the new settings.");
    }

    // ── Shared switch helpers ─────────────────────────────────────────────────────────────

    /** A switch in the app's colors. {@code label} may be null for a bare switch. */
    private Switch styledSwitch(String label) {
        Switch sw = new Switch(this);
        if (label != null) sw.setText(label);
        sw.setTextColor(COLOR_TEXT);
        sw.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        sw.setMinHeight(dp(44));
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{COLOR_ACCENT, COLOR_DIM}));
        sw.setTrackTintList(new ColorStateList(states,
                new int[]{Color.parseColor("#557B68EE"), Color.parseColor("#33FFFFFF")}));
        return sw;
    }

    /** A saved on/off switch, showing {@code def} until the user touches it */
    private Switch prefSwitch(LinearLayout card, String label, String key, boolean def) {
        return prefSwitch(card, label, key, def, null);
    }

    /** `after` runs when the switch changes, before the settings are pushed */
    private Switch prefSwitch(LinearLayout card, String label, String key, boolean def,
                              android.widget.CompoundButton.OnCheckedChangeListener after) {
        Switch sw = styledSwitch(label);
        sw.setChecked(prefs.getBoolean(key, def));
        sw.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            if (after != null) after.onCheckedChanged(b, checked);
            pushToGlobal();
            markPending();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, 0);
        card.addView(sw, lp);
        return sw;
    }

    // ── Snackbar ──────────────────────────────────────────────────────────────────────────

    /** A short message bar above the Apply bar; a new one replaces the one showing */
    private void snack(String msg, boolean longer) {
        if (snackHost == null) return;
        if (snackView != null) {
            snackView.animate().cancel();
            snackHost.removeView(snackView);
        }
        snackHost.removeCallbacks(snackHide);

        TextView t = new TextView(this);
        t.setText(msg);
        t.setTextColor(COLOR_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setMaxWidth(dp(520));
        t.setPadding(dp(16), dp(12), dp(16), dp(12));
        t.setBackground(rounded(Color.parseColor("#33334F"), 8));
        t.setElevation(dp(6));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.leftMargin = dp(16);
        lp.rightMargin = dp(16);
        lp.bottomMargin = (footer != null && footer.getHeight() > 0 ? footer.getHeight() : dp(72)) + dp(8);
        snackHost.addView(t, lp);
        t.setAlpha(0f);
        t.setTranslationY(dp(16));
        t.animate().alpha(1f).translationY(0f).setDuration(180).start();
        snackView = t;
        snackHost.postDelayed(snackHide, longer ? 4000 : 2500);
    }

    private void hideSnack() {
        final View v = snackView;
        if (v == null || snackHost == null) return;
        snackView = null;
        v.animate().alpha(0f).translationY(dp(16)).setDuration(150)
                .withEndAction(() -> snackHost.removeView(v)).start();
    }

    // ── Settings storage ──────────────────────────────────────────────────────────────────

    /** World-readable so hooked processes can read it; private if refused */
    @SuppressWarnings("deprecation")
    private SharedPreferences openPrefs() {
        try {
            return getSharedPreferences(Prefs.FILE, Context.MODE_WORLD_READABLE);
        } catch (Throwable t) {
            Log.w(TAG, "MODE_WORLD_READABLE refused (" + t + "), using private prefs + Settings.Global only");
            return getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE);
        }
    }

    /** Mirrors the settings to Settings.Global using root */
    private void pushToGlobal() {
        final String[] cmds = globalCommands();
        new Thread(() -> { for (String c : cmds) runAsRoot(c); }, "UXPatcher-push").start();
    }

    /** `settings put global ...` for every setting */
    private String[] globalCommands() {
        int bg = prefs.getInt(Prefs.KEY_BG, Prefs.DEFAULT_BG) & 0xFFFFFF;
        int accentV = prefs.getInt(Prefs.KEY_ACCENT, Prefs.OFF);
        int textV = prefs.getInt(Prefs.KEY_TEXT, Prefs.OFF);
        String accent = accentV == Prefs.OFF ? "off" : String.valueOf(accentV);
        String text = textV == Prefs.OFF ? "off" : String.valueOf(textV);
        boolean hide = prefs.getBoolean(Prefs.KEY_HIDE_PROFILE, false);
        boolean pinLimit = prefs.getBoolean(Prefs.KEY_PIN_LIMIT, true);
        boolean unknownTab = prefs.getBoolean(Prefs.KEY_UNKNOWN_TAB, true);
        String order = prefs.getString(Prefs.KEY_DOCK_ORDER, Prefs.DEFAULT_DOCK_ORDER).replaceAll("[^a-z,]", "");
        return new String[]{
                "settings put global " + Prefs.G_PIN_LIMIT + " " + (pinLimit ? 1 : 0),
                "settings put global " + Prefs.G_UNKNOWN_TAB + " " + (unknownTab ? 1 : 0),
                "settings put global " + Prefs.G_DOCK_ORDER + " " + order,
                "settings put global " + Prefs.G_APPS_LEFT + " " + (prefs.getBoolean(Prefs.KEY_APPS_LEFT, false) ? 1 : 0),
                "settings put global " + Prefs.G_LIB_FIRST + " " + (prefs.getBoolean(Prefs.KEY_LIB_FIRST, false) ? 1 : 0),
                "settings put global " + Prefs.G_HIDE_PT + " " + (prefs.getBoolean(Prefs.KEY_HIDE_PT, false) ? 1 : 0),
                "settings put global " + Prefs.G_HIDE_BATT_ICON + " " + (prefs.getBoolean(Prefs.KEY_HIDE_BATT_ICON, false) ? 1 : 0),
                "settings put global " + Prefs.G_BATT_PERCENT + " " + (prefs.getBoolean(Prefs.KEY_BATT_PERCENT, true) ? 1 : 0),
                "settings put global " + Prefs.G_BG_ENABLED + " " + (prefs.getBoolean(Prefs.KEY_BG_ENABLED, true) ? 1 : 0),
                "settings put global " + Prefs.G_HIDE_NOTIF_BADGE + " " + (prefs.getBoolean(Prefs.KEY_HIDE_NOTIF_BADGE, false) ? 1 : 0),
                "settings put global " + Prefs.G_BG + " " + bg,
                "settings put global " + Prefs.G_ACCENT + " " + accent,
                "settings put global " + Prefs.G_TEXT + " " + text,
                "settings put global " + Prefs.G_HIDE + " " + (hide ? 1 : 0),
                "settings put global " + Prefs.G_DEBUG_BG + " " + (prefs.getBoolean(Prefs.KEY_DEBUG_BG, false) ? 1 : 0),
                "settings put global " + Prefs.G_DEBUG_DUMP + " " + (prefs.getBoolean(Prefs.KEY_DEBUG_DUMP, false) ? 1 : 0),
                "settings put global " + Prefs.G_LOG_PINNING + " " + (prefs.getBoolean(Prefs.KEY_LOG_PINNING, false) ? 1 : 0),
                "settings put global " + Prefs.G_GAMEPAD_UNLOCK + " " + (prefs.getBoolean(Prefs.KEY_GAMEPAD_UNLOCK, false) ? 1 : 0),
                "settings put global " + Prefs.G_GAMEPAD_WHITELIST + " " + prefs.getString(Prefs.KEY_GAMEPAD_WHITELIST, "")};
    }

    // ── Root / kill ───────────────────────────────────────────────────────────────────────

    /** Asked on open so the root prompt shows now, not on the first Apply */
    private void requestRoot() {
        new Thread(() -> runAsRoot("echo ok"), "UXPatcher-root").start();
    }

    private static List<String> killOrder() {
        return KILL_ORDER;
    }

    private void forceStopAllProcesses() {
        killBtn.setEnabled(false);
        killBtn.setText("Restarting…");
        // latest settings into Settings.Global before the restart
        final String[] cmds = globalCommands();

        new Thread(() -> {
            for (String c : cmds) runAsRoot(c);

            // one root shell, every force-stop started at once (in the background), then wait for all
            List<String> order = killOrder();
            StringBuilder all = new StringBuilder("pids=''; ");
            for (String pkg : order) {
                all.append("am force-stop ").append(pkg).append(" & pids=\"$pids $!\"; ");
            }
            all.append("rc=0; for p in $pids; do wait $p || rc=1; done; exit $rc");
            boolean success = runAsRoot(all.toString());
            int stopped = success ? order.size() : 0, failed = success ? 0 : order.size();
            final int ok = stopped, bad = failed;
            runOnUiThread(() -> {
                killBtn.setEnabled(true);
                killBtn.setText("Apply (restart apps)");
                if (bad == 0) {
                    prefs.edit().putInt(KEY_PENDING, 0).apply();
                    updatePending();
                }
                snack(bad == 0 ? "Applied"
                        : ok + " restarted, " + bad + " failed. Is root granted?", bad != 0);
            });
        }, "UXPatcher-kill").start();
    }

    /** Runs `su -c cmd`. @return true if it exited with 0 */
    private static boolean runAsRoot(String cmd) { return runAsRoot(cmd, false); }

    private static boolean runAsRoot(String cmd, boolean mountMaster) {
        try {
            Process proc = Runtime.getRuntime().exec(mountMaster
                    ? new String[]{"su", "--mount-master", "-c", cmd}
                    : new String[]{"su", "-c", cmd});
            BufferedReader stdout = new BufferedReader(new InputStreamReader(proc.getInputStream()));
            BufferedReader stderr = new BufferedReader(new InputStreamReader(proc.getErrorStream()));
            String line;
            while ((line = stdout.readLine()) != null) Log.d(TAG, "su stdout: " + line);
            while ((line = stderr.readLine()) != null) Log.w(TAG, "su stderr: " + line);
            int exit = proc.waitFor();
            Log.i(TAG, "su cmd=[" + cmd + "] exit=" + exit);
            return exit == 0;
        } catch (Exception e) {
            Log.e(TAG, "runAsRoot failed: " + cmd, e);
            return false;
        }
    }

    // ── View helpers ──────────────────────────────────────────────────────────────────────

    /** A card that is not yet added to a parent */
    private LinearLayout newCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = dp(16);
        card.setPadding(p, p, p, p);
        card.setBackground(rounded(COLOR_CARD, 14));
        return card;
    }

    /** A full-width card added to {@code parent} */
    private LinearLayout card(LinearLayout parent) {
        LinearLayout card = newCard();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        parent.addView(card, lp);
        return card;
    }

    private TextView sectionLabel(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_LABEL);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(6));
        parent.addView(tv, lp);
        return tv;
    }

    private void hint(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(COLOR_DIM);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setLineSpacing(0, 1.2f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        parent.addView(tv, lp);
    }

    private Button flatButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(COLOR_TEXT);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setBackground(rounded(color, 8));
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        return b;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private int dp(int dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                getResources().getDisplayMetrics()));
    }
}
