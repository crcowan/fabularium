/*
 * Copyright (C) 2018 Tim Cadogan-Cowper.
 *
 * This file is part of Fabularium.
 *
 * Fabularium is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Fabularium; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package com.luxlunae.fabularium;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.ref.WeakReference;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TextEditorActivity extends AppCompatActivity {
    public final static String TEXTFILE = "com.luxlunae.fabularium.TEXTFILE";

    private static final boolean DEBUG_LIFECYCLE = false;
    private static final String KEY_DRAFT_TEXT = "text_editor_draft_text";
    private static final int MAX_SAVED_STATE_CHARS = 150000;
    private static final ExecutorService IO_EXECUTOR = Executors.newSingleThreadExecutor();

    private File mTextFile;
    private TextEditorView mTextEditor;

    /**
     * Called when the activity is starting. This is where most initialization should go:
     * calling setContentView(int) to inflate the activity's UI, using findViewById(int)
     * to programmatically interact with widgets in the UI, calling
     * managedQuery(android.net.Uri, String[], String, String[], String) to
     * retrieve cursors for data being displayed, etc.
     * <p>
     * You can call finish() from within this function, in which case onDestroy()
     * will be immediately called without any of the rest of the activity lifecycle (onStart(), onResume(), onPause(), etc) executing.
     * <p>
     * Derived classes must call through to the super class's implementation of this method. If they do not, an exception will be thrown.
     * <p>
     * This method must be called from the main thread of your app.
     * <p>
     * If you override this method you must call through to the superclass implementation.
     *
     * @param savedInstanceState -  If the activity is being re-initialized after previously being shut down
     *                           then this Bundle contains the data it most recently supplied in
     *                           onSaveInstanceState(Bundle). Note: Otherwise it is null.
     */
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        String fName = intent.getStringExtra(TEXTFILE);
        if (fName == null || fName.isEmpty()) {
            Toast.makeText(this, "No file specified.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setContentView(R.layout.text_editor_layout);
        applySystemBarAndImeInsets();
        mTextEditor = findViewById(R.id.SingleTextEditor);
        mTextFile = new File(fName);
        setTitle(mTextFile.getName());

        Toolbar myToolbar = findViewById(R.id.IDEtoolbar);
        setSupportActionBar(myToolbar);

        String restoredDraft = (savedInstanceState != null) ? savedInstanceState.getString(KEY_DRAFT_TEXT) : null;
        if (restoredDraft != null) {
            mTextEditor.setText(restoredDraft);
        } else {
            loadTextFileAsync(mTextEditor, mTextFile);
        }
    }

    private void applySystemBarAndImeInsets() {
        ViewGroup content = findViewById(android.R.id.content);
        if (content != null && content.getChildCount() > 0) {
            View root = content.getChildAt(0);
            ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
                v.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
                return insets;
            });
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mTextEditor != null) {
            Editable editable = mTextEditor.getText();
            if (editable != null && editable.length() <= MAX_SAVED_STATE_CHARS) {
                outState.putString(KEY_DRAFT_TEXT, editable.toString());
            }
        }
    }

    /**
     * Initialize the contents of the Activity's standard options menu. You should place your menu
     * items in to menu.
     * <p>
     * This is only called once, the first time the options menu is displayed. To update the
     * menu every time it is displayed, see onPrepareOptionsMenu(Menu).
     * <p>
     * The default implementation populates the menu with standard system menu items. These are
     * placed in the CATEGORY_SYSTEM group so that they will be correctly ordered with
     * application-defined menu items. Deriving classes should always call through to the base
     * implementation.
     * <p>
     * You can safely hold on to menu (and any items created from it), making modifications to it
     * as desired, until the next time onCreateOptionsMenu() is called.
     * <p>
     * When you add items to the menu, you can implement the Activity's
     * onOptionsItemSelected(MenuItem) method to handle them there.
     *
     * @param menu - The options menu in which you place your items.
     * @return You must return true for the menu to be displayed; if you return false
     * it will not be shown.
     */
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuInflater inflater = getMenuInflater();
        inflater.inflate(R.menu.texteditor, menu);
        return true;
    }

    /**
     * Called after onRestoreInstanceState(Bundle), onRestart(), or onPause(),
     * for your activity to start interacting with the user. This is a good place
     * to begin animations, open exclusive-access devices (such as the camera), etc.
     * <p>
     * Keep in mind that onResume is not the best indicator that your activity is
     * visible to the user; a system window such as the keyguard may be in front.
     * Use onWindowFocusChanged(boolean) to know for certain that your activity is
     * visible to the user (for example, to resume a game).
     * <p>
     * Derived classes must call through to the super class's implementation of this
     * method. If they do not, an exception will be thrown.
     * <p>
     * If you override this method you must call through to the superclass implementation.
     */
    @Override
    public void onResume() {
        if (DEBUG_LIFECYCLE) {
            FabLogger.debug("TextEditorActivity: onResume()");
        }
        FabLogger.flush();
        super.onResume();
    }

    @Override
    public void onPause() {
        if (DEBUG_LIFECYCLE) {
            FabLogger.debug("TextEditorActivity: onPause()");
        }
        FabLogger.flush();
        super.onPause();
    }

    private void loadTextFileAsync(@NonNull TextEditorView view, @NonNull File textFile) {
        final WeakReference<TextEditorView> viewRef = new WeakReference<>(view);
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        IO_EXECUTOR.execute(() -> {
            String loadedText = null;
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(new FileInputStream(textFile), StandardCharsets.UTF_8))) {
                StringBuilder sb = new StringBuilder();
                CharBuffer cb = CharBuffer.allocate(2048);
                while (reader.read(cb) != -1) {
                    cb.flip();
                    sb.append(cb);
                    cb.clear();
                }
                loadedText = sb.toString();
            } catch (IOException e) {
                FabLogger.error("Couldn't load file '" + textFile.getAbsolutePath() + "': " + e.getMessage());
            } catch (OutOfMemoryError e) {
                FabLogger.error("Couldn't load file '" + textFile.getAbsolutePath() + "' - out of memory!");
            }
            final String resultText = loadedText;
            mainHandler.post(() -> {
                TextEditorView targetView = viewRef.get();
                if (targetView != null && !isFinishing() && !isDestroyed()) {
                    targetView.setText(resultText != null ? resultText : "<Cannot load file>");
                }
            });
        });
    }

    static void saveTextFileAsync(@NonNull Context context, @NonNull File target, @NonNull String content) {
        final Context appCtx = context.getApplicationContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final String fileName = target.getName();
        IO_EXECUTOR.execute(() -> {
            try (BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(new FileOutputStream(target), StandardCharsets.UTF_8))) {
                writer.write(content);
                writer.flush();
                mainHandler.post(() -> Toast.makeText(appCtx, "Saved " + fileName, Toast.LENGTH_SHORT).show());
            } catch (IOException e) {
                mainHandler.post(() -> Toast.makeText(appCtx, "Error: could not save " + fileName, Toast.LENGTH_LONG).show());
            }
        });
    }

    /**
     * This hook is called whenever an item in your options menu is selected. The default
     * implementation simply returns false to have the normal processing happen (calling the
     * item's Runnable or sending a message to its Handler as appropriate). You can use this
     * method for any items for which you would like to do processing without those other facilities.
     *
     * Derived classes should call through to the base class for it to perform the default menu handling.
     *
     * @param item - The menu item that was selected.
     *
     * @return Return false to allow normal menu processing to proceed, true to consume it here.
     */
    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_save_textfile) {
            if (mTextFile != null && mTextEditor != null) {
                Editable editable = mTextEditor.getText();
                saveTextFileAsync(this, mTextFile, (editable != null) ? editable.toString() : "");
            }
            return true;
        } else if (id == R.id.action_show_line_numbers) {
            item.setChecked(!item.isChecked());
            if (mTextEditor != null) {
                mTextEditor.toggleLineNumbers();
            }
            return true;
        } else if (id == R.id.action_goto_line) {
            Toast.makeText(this, "TODO: goto line", Toast.LENGTH_LONG).show();
            return super.onOptionsItemSelected(item);
        } else {
            // If we got here, the user's action was not recognized.
            // Invoke the superclass to handle it.
            return super.onOptionsItemSelected(item);
        }
    }
}
