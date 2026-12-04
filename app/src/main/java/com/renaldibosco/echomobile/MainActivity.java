package com.renaldibosco.echomobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.Layout;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Echo Mobile: write and run the Echo language on a phone.
 * Three screens: Code (editor + run), Primer (primer designer), Learn (lessons).
 * The Echo engine itself is Python (Chaquopy), bridged through echo_app.py.
 */
public class MainActivity extends Activity {
    // colours
    static final int BG = 0xFF0F1419, PANEL = 0xFF151B23, BAR = 0xFF1C2430, TEXT = 0xFFE6EDF3, DIM = 0xFF8B949E;
    static final int ACCENT = 0xFF238636, TEAL = 0xFF1F6FEB, KEYWORD = 0xFFFF7B72, STRING = 0xFFA5D6FF,
            COMMENT = 0xFF8B949E, NUMBER = 0xFF79C0FF, BIO = 0xFF7EE787, ERROR = 0xFFFF7B72, ERROR_LINE = 0x55FF7B72;

    static final Pattern P_COMMENT = Pattern.compile("#[^\\n]*");
    static final Pattern P_STRING = Pattern.compile("\"\"\"[\\s\\S]*?\"\"\"|\"[^\"\\n]*\"");
    static final Pattern P_NUMBER = Pattern.compile("\\b\\d+(\\.\\d+)?\\b");
    static final Pattern P_KEYWORD = Pattern.compile("\\b(set|to|say|ask|into|if|then|else|end|repeat|times|while|for|each|in|from|step|"
            + "break|continue|define|return|try|catch|fail|use|as|record|fn|add|and|or|not|xor|nand|nor|xnor|"
            + "true|false|nothing|global)\\b");
    static final Pattern P_BIO = Pattern.compile("\\b(bio|math|random|file|json|time|gates|cyber|stats|ml|ai)(?=\\.)"
            + "|(?<=:\\s?)\\b(number|integer|text|boolean|list|map|function|any|dna|rna|protein)\\b"
            + "|(?<=->\\s?)\\b(number|integer|text|boolean|list|map|function|any|dna|rna|protein|nothing)\\b");
    static final Pattern P_ERROR_LINE = Pattern.compile("at line (\\d+)");

    // Word buttons above the keyboard. "|" marks where the cursor goes; "\n" lines get the current indent.
    static final String[][] WORDS = {
            {"⇥", "    "}, {"say", "say |"}, {"set", "set | to "}, {"if", "if | then\n    \nend"},
            {"else", "else\n    |"}, {"for each", "for each | in \n    \nend"}, {"for i", "for i from 1 to |\n    \nend"},
            {"repeat", "repeat | times\n    \nend"}, {"while", "while |\n    \nend"},
            {"define", "define |()\n    return \nend"}, {"end", "end"}, {"bio.", "bio.|"}, {"( )", "(|)"},
            {"\" \"", "\"|\""}, {"[ ]", "[|]"}, {"{ }", "{|}"}, {":", ":"}, {",", ", "}, {".", "."},
            {"==", " == "}, {"->", " -> "}, {"#", "# "},
    };

    EditText editor;
    TextView output, status, primerResult;
    EditText template, minBox, maxBox, tmBox;
    ScrollView outputScroll;
    Button runBtn;
    Button[] tabs = new Button[3];
    View[] screens = new View[3];
    Handler ui = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    String currentName = "main", primerCode = "";
    volatile boolean running = false, stopRequested = false;
    final StringBuilder pending = new StringBuilder();
    boolean flushScheduled = false;
    PyObject app;
    final Runnable highlighter = this::highlight;
    final Runnable snapshot = this::takeSnapshot;
    boolean highlighting = false, restoring = false;
    final ArrayDeque<String> history = new ArrayDeque<>();
    int errorLine = -1;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        prefs = getSharedPreferences("echo", MODE_PRIVATE);
        if (!Python.isStarted()) Python.start(new AndroidPlatform(this));
        app = Python.getInstance().getModule("echo_app");
        buildUi();
        String saved = prefs.getString("code", null);
        currentName = prefs.getString("name", "main");
        if (saved == null) { saved = app.callAttr("lesson", 0).toString(); currentName = "lesson1"; }
        setCode(saved);
        template.setText(prefs.getString("template", ""));
        showTab(prefs.getInt("tab", 0));
        updateStatus("Ready. Tap ▶ Run.");
    }

    @Override
    protected void onPause() {
        super.onPause();
        prefs.edit().putString("code", editor.getText().toString()).putString("name", currentName)
                .putString("template", template.getText().toString()).apply();
    }

    @Override
    public void onBackPressed() {
        if (screens[0].getVisibility() != View.VISIBLE) showTab(0);
        else super.onBackPressed();
    }

    // ------------------------------------------------------------------ small helpers
    int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    Button button(String text, View.OnClickListener l, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setTextSize(14);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setBackground(round(color, 8));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    HorizontalScrollView row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        for (View v : views) r.addView(v);
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        h.addView(r);
        h.setBackgroundColor(BAR);
        h.setPadding(dp(4), 0, dp(4), 0);
        return h;
    }

    TextView label(String text, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    EditText field(String hint, String value, boolean number) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(DIM);
        e.setText(value);
        e.setTextColor(TEXT);
        e.setTextSize(14);
        e.setSingleLine(true);
        e.setBackground(round(PANEL, 6));
        e.setPadding(dp(10), dp(8), dp(10), dp(8));
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        return e;
    }

    // ------------------------------------------------------------------ layout
    void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        TextView title = label("Echo Mobile", 18, TEXT, true);
        title.setPadding(dp(14), dp(10), dp(14), dp(2));
        root.addView(title);
        status = label("", 12, DIM, false);
        status.setPadding(dp(14), 0, dp(14), dp(6));
        root.addView(status);

        FrameLayout content = new FrameLayout(this);
        screens[0] = buildCode();
        screens[1] = buildPrimer();
        screens[2] = buildLearn();
        for (View s : screens) content.addView(s, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // bottom tabs
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackgroundColor(BAR);
        String[] names = {"⌨  Code", "🧬  Primer", "📘  Learn"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b = button(names[i], v -> showTab(idx), BAR);
            b.setTextSize(15);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(4), dp(4), dp(4), dp(4));
            nav.addView(b, lp);
            tabs[i] = b;
        }
        root.addView(nav);
        setContentView(root);
    }

    void showTab(int i) {
        for (int k = 0; k < 3; k++) {
            screens[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
            tabs[k].setBackground(round(k == i ? TEAL : BAR, 8));
        }
        prefs.edit().putInt("tab", i).apply();
        if (i == 0) updateStatus(running ? "Running…" : "Ready. Tap ▶ Run.");
        else if (i == 1) status.setText("Primer designer  ·  paste a DNA template");
        else status.setText("Lessons  ·  tap one to open it in the editor");
    }

    View buildCode() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        runBtn = button("▶ Run", v -> runOrStop(), ACCENT);
        box.addView(row(runBtn,
                button("↶ Undo", v -> undo(), PANEL),
                button("Examples", v -> showExamples(), PANEL),
                button("Files", v -> showFiles(), PANEL),
                button("Save", v -> saveAs(), PANEL),
                button("New", v -> newFile(), PANEL),
                button("Check", v -> checkCode(), PANEL),
                button("Format", v -> formatCode(), PANEL),
                button("→ Java", v -> convert(true), PANEL),
                button("→ Python", v -> convert(false), PANEL),
                button("Guide", v -> showGuide(), PANEL),
                button("AI key", v -> aiSettings(), PANEL),
                button("Share", v -> shareCode(), PANEL)));

        editor = new EditText(this);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(14);
        editor.setTextColor(TEXT);
        editor.setBackgroundColor(PANEL);
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setPadding(dp(12), dp(10), dp(12), dp(10));
        editor.setHorizontallyScrolling(false);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        editor.setImeOptions(0x10000000 /* IME_FLAG_NO_PERSONALIZED_LEARNING */);
        editor.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                if (highlighting) return;
                ui.removeCallbacks(highlighter);
                ui.postDelayed(highlighter, 350);
                if (!restoring) { ui.removeCallbacks(snapshot); ui.postDelayed(snapshot, 700); }
            }
        });
        box.addView(editor, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f));

        List<View> keys = new ArrayList<>();
        for (final String[] w : WORDS) {
            Button b = button(w[0], v -> insertSnippet(w[1]), BG);
            if (Character.isLetter(w[0].charAt(0))) b.setTextColor(KEYWORD);
            keys.add(b);
        }
        box.addView(row(keys.toArray(new View[0])));

        output = new TextView(this);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextSize(13);
        output.setTextColor(TEXT);
        output.setTextIsSelectable(true);
        output.setPadding(dp(12), dp(10), dp(12), dp(10));
        outputScroll = new ScrollView(this);
        outputScroll.setBackgroundColor(0xFF0A0D12);
        outputScroll.addView(output);
        box.addView(outputScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.85f));
        return box;
    }

    View buildPrimer() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(12), dp(8), dp(12), dp(12));

        box.addView(label("DNA template (FASTA or plain A C G T)", 13, DIM, false));
        template = new EditText(this);
        template.setTypeface(Typeface.MONOSPACE);
        template.setTextSize(12);
        template.setTextColor(TEXT);
        template.setHint("Paste your sequence here…");
        template.setHintTextColor(DIM);
        template.setGravity(Gravity.TOP | Gravity.START);
        template.setBackground(round(PANEL, 8));
        template.setPadding(dp(10), dp(8), dp(10), dp(8));
        template.setMinLines(4);
        template.setMaxLines(7);
        template.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.setMargins(0, dp(4), 0, dp(6));
        box.addView(template, tl);

        LinearLayout settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.HORIZONTAL);
        minBox = field("min bp", "100", true);
        maxBox = field("max bp", "1000", true);
        tmBox = field("Tm °C", "60", true);
        String[] names = {"Product min", "Product max", "Tm target"};
        EditText[] boxes = {minBox, maxBox, tmBox};
        for (int i = 0; i < 3; i++) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(label(names[i], 11, DIM, false));
            col.addView(boxes[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(2), 0, dp(2), 0);
            settings.addView(col, lp);
        }
        box.addView(settings);

        box.addView(row(
                button("🧬 Design primers", v -> designPrimers(), ACCENT),
                button("Paste", v -> pasteTemplate(), PANEL),
                button("GFP example", v -> template.setText(app.callAttr("gfp").toString()), PANEL),
                button("Clear", v -> { template.setText(""); primerResult.setText(""); primerCode = ""; }, PANEL)));

        primerResult = new TextView(this);
        primerResult.setTypeface(Typeface.MONOSPACE);
        primerResult.setTextSize(12);
        primerResult.setTextColor(TEXT);
        primerResult.setTextIsSelectable(true);
        primerResult.setPadding(dp(12), dp(10), dp(12), dp(10));
        ScrollView sc = new ScrollView(this);
        sc.setBackground(round(0xFF0A0D12, 8));
        sc.addView(primerResult);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        rl.setMargins(0, dp(6), 0, dp(6));
        box.addView(sc, rl);

        box.addView(row(
                button("Copy primers", v -> copyPrimers(), PANEL),
                button("Share", v -> shareText(primerResult.getText().toString(), "Primers"), PANEL),
                button("⌨ Open as Echo code", v -> openPrimerCode(), TEAL)));
        return box;
    }

    View buildLearn() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(8), dp(12), dp(12));
        TextView intro = label("Echo is your own programming language with English-like words, made for biology. "
                + "Tap a lesson: it opens in the editor. Press ▶ Run, read the result, then change the code and run again.", 13, DIM, false);
        intro.setPadding(dp(4), 0, dp(4), dp(8));
        list.addView(intro);
        List<PyObject> titles = app.callAttr("lesson_titles").asList();
        for (int i = 0; i < titles.size(); i++) {
            final int idx = i;
            Button b = button(titles.get(i).toString(), v -> openLesson(idx), PANEL);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setTextSize(15);
            b.setPadding(dp(16), dp(14), dp(16), dp(14));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(4), 0, dp(4));
            list.addView(b, lp);
        }
        Button ex = button("More: built-in examples (bio, cyber, ml …)", v -> { showTab(0); showExamples(); }, TEAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, dp(4));
        list.addView(ex, lp);
        ScrollView sc = new ScrollView(this);
        sc.addView(list);
        return sc;
    }

    // ------------------------------------------------------------------ editor
    void setCode(String code) {
        restoring = true;
        editor.setText(code);
        restoring = false;
        history.clear();
        history.push(code);
        errorLine = -1;
        highlight();
    }

    void takeSnapshot() {
        String now = editor.getText().toString();
        if (history.isEmpty() || !history.peek().equals(now)) {
            history.push(now);
            while (history.size() > 60) history.removeLast();
        }
    }

    void undo() {
        String now = editor.getText().toString();
        if (!history.isEmpty() && history.peek().equals(now)) history.pop();
        if (history.isEmpty()) { toast("Nothing to undo"); history.push(now); return; }
        String prev = history.peek();
        restoring = true;
        editor.setText(prev);
        editor.setSelection(Math.min(prev.length(), Math.max(0, editor.getSelectionStart())));
        restoring = false;
    }

    /** Insert a word or a small block at the cursor, keeping the current indentation. */
    void insertSnippet(String snippet) {
        Editable e = editor.getText();
        int a = Math.max(editor.getSelectionStart(), 0), b = Math.max(editor.getSelectionEnd(), 0);
        int start = Math.min(a, b), end = Math.max(a, b);
        int lineStart = start;
        while (lineStart > 0 && e.charAt(lineStart - 1) != '\n') lineStart--;
        StringBuilder indent = new StringBuilder();
        for (int i = lineStart; i < e.length() && e.charAt(i) == ' '; i++) indent.append(' ');
        String text = snippet.replace("\n", "\n" + indent);
        int cursor = text.indexOf('|');
        text = text.replace("|", "");
        e.replace(start, end, text);
        editor.setSelection(start + (cursor >= 0 ? cursor : text.length()));
    }

    void updateStatus(String s) { status.setText(currentName + ".echo  ·  " + s); }

    void highlight() {
        highlighting = true;
        Editable e = editor.getText();
        for (ForegroundColorSpan sp : e.getSpans(0, e.length(), ForegroundColorSpan.class)) e.removeSpan(sp);
        for (BackgroundColorSpan sp : e.getSpans(0, e.length(), BackgroundColorSpan.class)) e.removeSpan(sp);
        if (e.length() < 60000) {
            String t = e.toString();
            paint(e, P_NUMBER.matcher(t), NUMBER);
            paint(e, P_KEYWORD.matcher(t), KEYWORD);
            paint(e, P_BIO.matcher(t), BIO);
            paint(e, P_STRING.matcher(t), STRING);
            paint(e, P_COMMENT.matcher(t), COMMENT);
        }
        highlighting = false;
    }

    void paint(Editable e, Matcher m, int color) {
        while (m.find()) e.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    /** Mark the line an error points to and move the cursor there. */
    void showErrorLine(int line) {
        Editable e = editor.getText();
        String t = e.toString();
        int start = 0;
        for (int n = 1; n < line; n++) {
            int nl = t.indexOf('\n', start);
            if (nl < 0) return;
            start = nl + 1;
        }
        int end = t.indexOf('\n', start);
        if (end < 0) end = t.length();
        highlighting = true;
        int spanEnd = Math.min(t.length(), Math.max(end, start + 1));
        if (start < spanEnd) e.setSpan(new BackgroundColorSpan(ERROR_LINE), start, spanEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        highlighting = false;
        editor.setSelection(start);
        final int pos = start;
        editor.post(() -> {
            Layout layout = editor.getLayout();
            if (layout != null) editor.scrollTo(0, Math.max(0, layout.getLineTop(layout.getLineForOffset(pos)) - dp(40)));
        });
        toast("Problem on line " + line);
    }

    // ------------------------------------------------------------------ running
    void runOrStop() {
        if (running) { stopRequested = true; updateStatus("Stopping…"); return; }
        final String code = editor.getText().toString();
        highlight();
        output.setText("");
        running = true;
        stopRequested = false;
        errorLine = -1;
        runBtn.setText("■ Stop");
        updateStatus("Running…");
        final Bridge bridge = new Bridge();
        final String provider = prefs.getString("ai_provider", ""), key = prefs.getString("ai_key", ""),
                model = prefs.getString("ai_model", "");
        bridge.startMillis = System.currentTimeMillis();
        Thread t = new Thread(null, () -> app.callAttr("run", code, bridge, getFilesDir().getAbsolutePath(), provider, key, model),
                "echo-run", 256L * 1024 * 1024);
        t.start();
    }

    /** Called from Python. Public methods are visible to the interpreter. */
    public class Bridge {
        long startMillis;
        boolean failed = false;

        public void say(String text) { append(text + "\n", false); }

        public void error(String text) {
            failed = true;
            Matcher m = P_ERROR_LINE.matcher(text);
            if (m.find()) {
                final int line = Integer.parseInt(m.group(1));
                ui.post(() -> { errorLine = line; showErrorLine(line); });
            }
            append(text + "\n", true);
        }

        public boolean stopRequested() { return stopRequested; }

        public String ask(final String prompt) {
            flush();
            final String[] answer = {""};
            final CountDownLatch latch = new CountDownLatch(1);
            ui.post(() -> {
                final EditText input = new EditText(MainActivity.this);
                input.setSingleLine(true);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(prompt.trim())
                        .setView(input)
                        .setCancelable(false)
                        .setPositiveButton("OK", (d, w) -> { answer[0] = input.getText().toString(); latch.countDown(); })
                        .setNegativeButton("Stop", (d, w) -> { stopRequested = true; latch.countDown(); })
                        .show();
            });
            try { latch.await(); } catch (InterruptedException ignored) {}
            append(prompt + answer[0] + "\n", false);
            return answer[0];
        }

        public void done() {
            flush();
            final long ms = System.currentTimeMillis() - startMillis;
            ui.post(() -> {
                running = false;
                runBtn.setText("▶ Run");
                updateStatus((failed ? "Stopped with a problem" : "Done") + " in " + ms + " ms");
            });
        }
    }

    void append(String text, boolean isError) {
        synchronized (pending) {
            if (isError) pending.append("\u0001").append(text).append("\u0002");
            else pending.append(text);
            if (!flushScheduled) { flushScheduled = true; ui.postDelayed(this::flush, 80); }
        }
    }

    void flush() {
        final String chunk;
        synchronized (pending) {
            chunk = pending.toString();
            pending.setLength(0);
            flushScheduled = false;
        }
        if (chunk.isEmpty()) return;
        ui.post(() -> {
            int i = 0;
            while (i < chunk.length()) {
                int s = chunk.indexOf('\u0001', i);
                if (s < 0) { output.append(chunk.substring(i)); break; }
                output.append(chunk.substring(i, s));
                int e = chunk.indexOf('\u0002', s);
                if (e < 0) e = chunk.length();
                android.text.SpannableString sp = new android.text.SpannableString(chunk.substring(s + 1, e));
                sp.setSpan(new ForegroundColorSpan(ERROR), 0, sp.length(), 0);
                output.append(sp);
                i = e + 1;
            }
            if (output.length() > 200000) {
                CharSequence t = output.getText();
                output.setText(t.subSequence(t.length() - 150000, t.length()));
            }
            outputScroll.post(() -> outputScroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    // ------------------------------------------------------------------ primer screen
    void designPrimers() {
        final String t = template.getText().toString();
        final String lo = minBox.getText().toString(), hi = maxBox.getText().toString(), tm = tmBox.getText().toString();
        primerResult.setText("Designing…");
        new Thread(() -> {
            List<PyObject> r = app.callAttr("design", t, lo, hi, tm).asList();
            final String text = r.get(0).toString(), code = r.get(1).toString();
            ui.post(() -> {
                primerResult.setText(text);
                primerCode = code;
                if (text.startsWith("Error") || code.isEmpty()) primerResult.setTextColor(ERROR);
                else primerResult.setTextColor(TEXT);
            });
        }).start();
    }

    void pasteTemplate() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
            CharSequence c = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            template.setText(c);
        } else toast("Clipboard is empty");
    }

    void copyPrimers() {
        String r = primerResult.getText().toString();
        Matcher m = Pattern.compile("5'-([ACGT]+)-3'").matcher(r);
        StringBuilder sb = new StringBuilder();
        String[] names = {"Forward", "Reverse"};
        int n = 0;
        while (m.find() && n < 2) sb.append(names[n++]).append(": 5'-").append(m.group(1)).append("-3'\n");
        if (n == 0) { toast("Design primers first"); return; }
        copy(sb.toString());
    }

    void openPrimerCode() {
        if (primerCode.isEmpty()) { toast("Design primers first"); return; }
        setCode(primerCode);
        currentName = "primers";
        output.setText("");
        showTab(0);
        toast("This is the Echo code for your primers. Tap ▶ Run");
    }

    // ------------------------------------------------------------------ lessons
    void openLesson(int i) {
        setCode(app.callAttr("lesson", i).toString());
        currentName = "lesson" + (i + 1);
        output.setText("");
        showTab(0);
        updateStatus("Lesson opened. Tap ▶ Run, then change it.");
    }

    // ------------------------------------------------------------------ files
    File dir() {
        File d = new File(getFilesDir(), "programs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    void showExamples() {
        final List<PyObject> names = app.callAttr("examples").asList();
        final String[] items = new String[names.size()];
        for (int i = 0; i < items.length; i++) items[i] = names.get(i).toString();
        new AlertDialog.Builder(this).setTitle("Examples").setItems(items, (d, w) -> {
            setCode(app.callAttr("example", items[w]).toString());
            currentName = items[w];
            output.setText("");
            updateStatus("Example loaded. Tap ▶ Run.");
        }).show();
    }

    void showFiles() {
        final String[] files = dir().list((d, n) -> n.endsWith(".echo"));
        if (files == null || files.length == 0) { toast("No saved programs yet. Use Save."); return; }
        Arrays.sort(files);
        new AlertDialog.Builder(this).setTitle("Your programs").setItems(files, (d, w) -> {
            try {
                File f = new File(dir(), files[w]);
                byte[] data = new byte[(int) f.length()];
                try (FileInputStream in = new FileInputStream(f)) {
                    int off = 0;
                    while (off < data.length) { int r = in.read(data, off, data.length - off); if (r < 0) break; off += r; }
                }
                setCode(new String(data, StandardCharsets.UTF_8));
                currentName = files[w].substring(0, files[w].length() - 5);
                updateStatus("Opened.");
            } catch (Exception e) { toast("Can't open: " + e.getMessage()); }
        }).setNegativeButton("Close", null).show();
    }

    void saveAs() {
        final EditText name = new EditText(this);
        name.setText(currentName);
        name.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle("Save as").setView(name).setPositiveButton("Save", (d, w) -> {
            String n = name.getText().toString().trim().replaceAll("[^A-Za-z0-9_\\- ]", "");
            if (n.isEmpty()) n = "program";
            try (FileOutputStream out = new FileOutputStream(new File(dir(), n + ".echo"))) {
                out.write(editor.getText().toString().getBytes(StandardCharsets.UTF_8));
                currentName = n;
                updateStatus("Saved.");
            } catch (Exception e) { toast("Can't save: " + e.getMessage()); }
        }).setNegativeButton("Cancel", null).show();
    }

    void newFile() {
        new AlertDialog.Builder(this).setMessage("Start a new program? Unsaved changes will be lost.")
                .setPositiveButton("New", (d, w) -> {
                    setCode("# My Echo program\nsay \"Hello!\"\n");
                    currentName = "main";
                    output.setText("");
                    updateStatus("New program.");
                })
                .setNegativeButton("Cancel", null).show();
    }

    void shareCode() { shareText(editor.getText().toString(), currentName + ".echo"); }

    void shareText(String text, String subject) {
        if (text.trim().isEmpty()) { toast("Nothing to share yet"); return; }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, subject);
        i.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(i, "Share"));
    }

    // ------------------------------------------------------------------ tools
    void convert(boolean java) {
        String code = editor.getText().toString();
        String cls = currentName.replaceAll("[^A-Za-z0-9_]", "");
        final String result = java ? app.callAttr("to_java", code, cls.isEmpty() ? "Program" : cls).toString()
                : app.callAttr("to_python", code).toString();
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(java ? "Echo → Java" : "Echo → Python")
                .setView(codeView(result))
                .setPositiveButton("Copy", (d, w) -> copy(result))
                .setNeutralButton("Share", (d, w) -> shareText(result, "Code"));
        if (java) b.setNegativeButton("Copy runtime", (d, w) -> copy(app.callAttr("java_runtime").toString()));
        else b.setNegativeButton("Close", null);
        b.show();
    }

    View codeView(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextSize(11);
        t.setTextIsSelectable(true);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        HorizontalScrollView h = new HorizontalScrollView(this);
        h.addView(t);
        ScrollView s = new ScrollView(this);
        s.addView(h);
        return s;
    }

    void checkCode() {
        final String code = editor.getText().toString();
        String report = app.callAttr("check", code).toString();
        highlight();
        if (report.isEmpty()) { toast("No problems found ✓"); return; }
        Matcher m = P_ERROR_LINE.matcher(report);
        if (m.find()) showErrorLine(Integer.parseInt(m.group(1)));
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Check").setView(codeView(report))
                .setPositiveButton("OK", null);
        if (app.callAttr("needs_upgrade", code).toBoolean())
            b.setNeutralButton("Upgrade to Echo 2", (d, w) -> {
                setCode(app.callAttr("upgrade", code).toString());
                toast("Upgraded. Press Check again.");
            });
        b.show();
    }

    void formatCode() {
        String code = editor.getText().toString();
        String result = app.callAttr("format", code).toString();
        if (result.startsWith("Error ")) {
            new AlertDialog.Builder(this).setTitle("Can't format yet").setMessage(result).setPositiveButton("OK", null).show();
            return;
        }
        if (result.equals(code)) { toast("Already formatted ✓"); return; }
        int pos = Math.min(editor.getSelectionStart(), result.length());
        editor.setText(result);
        editor.setSelection(Math.max(0, pos));
        toast("Formatted");
    }

    void showGuide() {
        new AlertDialog.Builder(this).setTitle("Echo guide")
                .setView(codeView(app.callAttr("reference").toString()))
                .setPositiveButton("Close", null).show();
    }

    void aiSettings() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(8), dp(18), 0);
        final String[] providers = {"claude", "gemini", "openai"};
        final Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, providers));
        sp.setSelection(Math.max(0, Arrays.asList(providers).indexOf(prefs.getString("ai_provider", "claude"))));
        final EditText key = new EditText(this);
        key.setHint("API key");
        key.setText(prefs.getString("ai_key", ""));
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText model = new EditText(this);
        model.setHint("Model (optional)");
        model.setText(prefs.getString("ai_model", ""));
        TextView note = new TextView(this);
        note.setText("Your key is saved only on this phone. Nothing is sent until your program uses the ai module.");
        note.setTextSize(12);
        box.addView(sp);
        box.addView(key);
        box.addView(model);
        box.addView(note);
        new AlertDialog.Builder(this).setTitle("AI key").setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    prefs.edit().putString("ai_provider", providers[sp.getSelectedItemPosition()])
                            .putString("ai_key", key.getText().toString().trim())
                            .putString("ai_model", model.getText().toString().trim()).apply();
                    toast("AI settings saved");
                })
                .setNeutralButton("Remove key", (d, w) -> { prefs.edit().remove("ai_key").apply(); toast("Key removed"); })
                .setNegativeButton("Cancel", null).show();
    }

    void copy(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("echo", text));
        toast("Copied");
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
