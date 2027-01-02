/*
 * SPDX-FileCopyrightText: 2026 m89wppy (BlueOS)
 * SPDX-License-Identifier: Apache-2.0
 *
 * Based on BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
 * Reusing this code (as it is, changed or renamed)? Keep this notice, copy NOTICE and say
 * "based on BlueOS by m89wppy" with the link in your project's description. See LICENSE.
 */

package org.blueos.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/** The list: who is on the phone, who is in the picked folder. A tap copies her if needed and opens the preview. */
public final class MainActivity extends Activity {
    private static final String TAG = "BlueOSApp";
    private static final int PICK = 1;

    private final Map<String, Importer.Found> found = new HashMap<>();
    private final List<Object> rows = new ArrayList<>();             // String = an id, Integer = a heading
    private Importer importer;
    private EditText search;
    private TextView folder;
    private boolean copying;
    private int scans;

    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return rows.get(i) instanceof Integer ? 0 : 1; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return rows.get(i) instanceof String; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            Object row = rows.get(i);
            if (row instanceof Integer) {
                TextView t = old != null ? (TextView) old : Ui.text(MainActivity.this, "", 13, R.color.accent);
                t.setPadding(dp(24), dp(20), dp(24), dp(6));
                t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setText((Integer) row);
                return t;
            }
            LinearLayout line = (LinearLayout) old;
            if (line == null) {
                line = new LinearLayout(MainActivity.this);
                line.setOrientation(LinearLayout.VERTICAL);
                line.setPadding(dp(24), dp(11), dp(24), dp(11));
                line.addView(Ui.text(MainActivity.this, "", 17, R.color.text));
                line.addView(Ui.text(MainActivity.this, "", 13, R.color.text_soft));
            }
            String id = (String) row;
            ((TextView) line.getChildAt(0)).setText(Library.title(MainActivity.this, id));
            ((TextView) line.getChildAt(1)).setText(id.equals(Prefs.active(MainActivity.this)) ? R.string.state_active
                    : Library.has(MainActivity.this, id) ? R.string.state_here : R.string.state_folder);
            return line;
        }
    };

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.background));
        root.setFocusableInTouchMode(true);                      // not the search field: no keyboard at the start

        TextView title = Ui.text(this, getString(R.string.app_name), 30, R.color.text);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(24), dp(16), dp(24), dp(10));
        root.addView(title);

        search = new EditText(this);
        search.setHint(R.string.search);
        search.setSingleLine();
        search.setTextSize(16);
        search.setTextColor(getColor(R.color.text));
        search.setHintTextColor(getColor(R.color.text_soft));
        search.setBackground(Ui.round(this, getColor(R.color.soft), 24));
        search.setPadding(dp(20), dp(12), dp(20), dp(12));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { fill(); }
        });
        LinearLayout.LayoutParams around = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        around.setMargins(dp(20), 0, dp(20), dp(8));
        root.addView(search, around);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.addHeaderView(top(), null, false);
        TextView credit = Ui.text(this, getString(R.string.credit), 12, R.color.text_soft);
        credit.setPadding(dp(24), dp(28), dp(24), dp(28));
        list.addFooterView(credit, null, false);
        list.setAdapter(adapter);
        list.setOnItemClickListener((l, v, i, n) -> {
            if (l.getItemAtPosition(i) instanceof String) open((String) l.getItemAtPosition(i));
        });
        list.setOnItemLongClickListener((l, v, i, n) -> {
            Object row = l.getItemAtPosition(i);
            if (!(row instanceof String) || Library.BLUECHAN.equals(row) || !Library.has(this, (String) row)) return false;
            askDelete((String) row);
            return true;
        });
        root.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Ui.keepClearOfBars(root, true);
        setContentView(root);
        root.requestFocus();
        fill();
        scan();
    }

    @Override
    protected void onResume() {
        super.onResume();
        fill();
    }

    private View top() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(8), dp(24), 0);
        folder = Ui.text(this, getString(R.string.folder_none), 14, R.color.text_soft);
        box.addView(folder);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, dp(12), 0, dp(6));
        buttons.addView(Ui.button(this, R.string.pick_folder, true, v -> pick()));
        LinearLayout.LayoutParams next = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        next.leftMargin = dp(10);
        buttons.addView(Ui.button(this, R.string.set_wallpaper, false, v -> Ui.openSystemPreview(this)), next);
        box.addView(buttons);
        box.addView(toggle(R.string.voice, R.string.voice_hint, Prefs.VOICE));
        box.addView(toggle(R.string.smooth, R.string.smooth_hint, Prefs.SMOOTH));
        return box;
    }

    private View toggle(int label, int hint, String key) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(4));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(0, 0, dp(16), 0);
        texts.addView(Ui.text(this, getString(label), 16, R.color.text));
        texts.addView(Ui.text(this, getString(hint), 13, R.color.text_soft));
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch s = new Switch(this);
        s.setContentDescription(getString(label));
        s.setChecked(Prefs.of(this).getBoolean(key, false));
        s.setOnCheckedChangeListener((b, on) -> Prefs.of(this).edit().putBoolean(key, on).apply());
        row.addView(s);
        row.setOnClickListener(v -> s.toggle());
        return row;
    }

    // ------------------------------------------------------------ the list

    private void fill() {
        String want = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        TreeSet<String> all = new TreeSet<>(found.keySet());
        all.addAll(Library.copied(this));
        List<String> figures = new ArrayList<>();
        List<String> here = new ArrayList<>();
        List<String> rest = new ArrayList<>();
        for (String id : new String[] {Library.BLUECHAN, Library.ARONA, Library.PLANA}) {
            if ((Library.BLUECHAN.equals(id) || all.contains(id)) && matches(id, want)) figures.add(id);
        }
        for (String id : all) {
            if (Library.isFigure(id) || !matches(id, want)) continue;
            (Library.has(this, id) ? here : rest).add(id);
        }
        Comparator<String> byName = Comparator.comparing((String id) -> Library.title(this, id).toLowerCase(Locale.ROOT))
                .thenComparing(Comparator.naturalOrder());
        Collections.sort(here, byName);
        Collections.sort(rest, byName);
        rows.clear();
        add(R.string.figures, figures);
        add(R.string.lobbies_here, here);
        add(R.string.lobbies_folder, rest);
        adapter.notifyDataSetChanged();
    }

    private void add(int heading, List<String> ids) {
        if (ids.isEmpty()) return;
        rows.add(heading);
        rows.addAll(ids);
    }

    private boolean matches(String id, String want) {
        return want.isEmpty() || Library.title(this, id).toLowerCase(Locale.ROOT).contains(want)
                || id.toLowerCase(Locale.ROOT).contains(want);
    }

    // ------------------------------------------------------------ the folder

    private void pick() {
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), PICK);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.folder_gone, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri picked = data.getData();
        try {
            for (UriPermission old : getContentResolver().getPersistedUriPermissions()) {
                if (!old.getUri().equals(picked)) {
                    getContentResolver().releasePersistableUriPermission(old.getUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION);
                }
            }
            getContentResolver().takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            Log.w(TAG, "the folder can't be remembered", e);
        }
        Prefs.of(this).edit().putString(Prefs.FOLDER, picked.toString()).apply();
        scan();
    }

    private void scan() {
        String saved = Prefs.of(this).getString(Prefs.FOLDER, null);
        if (saved == null) return;
        folder.setText(R.string.folder_reading);
        Importer fresh = new Importer(this, Uri.parse(saved));
        int mine = ++scans;
        new Thread(() -> {
            List<Importer.Found> seen = null;
            try {
                seen = fresh.scan();
            } catch (IOException | RuntimeException e) {          // SecurityException: no longer allowed
                Log.w(TAG, "can't read the folder", e);
            }
            List<Importer.Found> all = seen;
            runOnUiThread(() -> {
                if (isDestroyed() || mine != scans) return;
                found.clear();
                importer = all == null ? null : fresh;
                if (all != null) for (Importer.Found f : all) found.put(f.id, f);
                folder.setText(all == null ? getString(R.string.folder_gone) : all.isEmpty() ? getString(R.string.folder_empty)
                        : getResources().getQuantityString(R.plurals.folder_found, all.size(), all.size()));
                fill();
            });
        }, "BlueOSScan").start();
    }

    // ------------------------------------------------------------ one character

    private void open(String id) {
        if (Library.has(this, id)) {
            startActivity(new Intent(this, PreviewActivity.class).putExtra(PreviewActivity.ID, id));
            return;
        }
        Importer.Found what = found.get(id);
        Importer from = importer;
        if (copying || what == null || from == null) return;
        copying = true;
        String name = Library.title(this, id);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(name)
                .setMessage(getString(R.string.copying)).setCancelable(false).show();
        new Thread(() -> {
            IOException problem = null;
            try {
                from.copy(getApplicationContext(), what, (n, of) ->
                        runOnUiThread(() -> dialog.setMessage(getString(R.string.copying_files, n, of))));
            } catch (IOException e) {
                Log.w(TAG, "can't copy " + id, e);
                problem = e;
            }
            IOException failed = problem;
            runOnUiThread(() -> {
                copying = false;
                if (isDestroyed()) return;
                dialog.dismiss();
                fill();
                if (failed == null) open(id);
                else new AlertDialog.Builder(this).setTitle(name).setMessage(getString(R.string.copy_failed,
                        failed.getMessage())).setPositiveButton(android.R.string.ok, null).show();
            });
        }, "BlueOSCopy").start();
    }

    private void askDelete(String id) {
        new AlertDialog.Builder(this).setTitle(Library.title(this, id)).setMessage(R.string.delete_question)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    SharedPreferences prefs = Prefs.of(this);
                    if (id.equals(Prefs.active(this))) prefs.edit().putString(Prefs.ACTIVE, Library.BLUECHAN).apply();
                    Library.delete(Library.dir(this, id));
                    Scene.forget(id);
                    fill();
                }).show();
    }

    @Override
    protected void onDestroy() {
        scans++;
        super.onDestroy();
    }
}
