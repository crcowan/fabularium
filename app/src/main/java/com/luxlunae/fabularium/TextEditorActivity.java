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

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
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
import com.google.android.material.tabs.TabLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentStatePagerAdapter;
import androidx.viewpager.widget.PagerAdapter;
import androidx.viewpager.widget.ViewPager;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import com.luxlunae.fabularium.create.ProjectDbHelper;
import com.luxlunae.glk.GLKActivity;
import com.luxlunae.glk.GLKConstants;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TextEditorActivity extends AppCompatActivity {
    public final static String TEXTFILE = "com.luxlunae.fabularium.TEXTFILE";

    public final static String PROJECT_TITLE = "com.luxlunae.fabularium.PROJTITLE";
    public final static String SOURCEFILES = "com.luxlunae.fabularium.SOURCEFILES";
    public final static String COMPILER = "com.luxlunae.fabularium.COMPILER";
    public final static String COMPILER_ARGS = "com.luxlunae.fabularium.COMPILERARGS";
    public final static String PROJECT_TYPE = "com.luxlunae.fabularium.PROJTYPE";
    public final static String GAME_PATH = "com.luxlunae.fabularium.GAMEPATH";
    public final static String GAME_FORMAT = "com.luxlunae.fabularium.GAMEFORMAT";

    private static final boolean DEBUG_LIFECYCLE = false;
    private static final String KEY_DRAFT_TEXT = "text_editor_draft_text";
    private static final int MAX_SAVED_STATE_CHARS = 150000;
    private static final ExecutorService SAVE_EXECUTOR = Executors.newSingleThreadExecutor();

    private File mTextFile;

    private String mProjectTitle;
    private File[] mFiles;
    private TextEditorView mTextEditor;
    private boolean mIdeMode;
    private String mCompiler;
    private String mCompilerArgs;
    private String mGamePath;
    private String mGameFormat;
    private RunProgramResultReceiver mProgResultReceiver;
    private ViewPager mViewPager;
    @Nullable
    private PagerAdapter mPagerAdapter;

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
        mIdeMode = (fName == null);

        if (mIdeMode) {
            String rawSources = intent.getStringExtra(SOURCEFILES);
            if (rawSources == null || rawSources.isEmpty()) {
                Toast.makeText(this, "No source files specified.", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            setContentView(R.layout.ide_layout);
            applySystemBarAndImeInsets();

            String[] filePaths = rawSources.split(ProjectDbHelper.SOURCE_FILE_DELIMITER);
            mFiles = new File[filePaths.length];
            for (int i = 0; i < mFiles.length; i++) {
                mFiles[i] = new File(filePaths[i]);
            }
            mProjectTitle = intent.getStringExtra(PROJECT_TITLE);
            setTitle(mProjectTitle);
            mCompiler = intent.getStringExtra(COMPILER);
            mCompilerArgs = intent.getStringExtra(COMPILER_ARGS);
            mGamePath = intent.getStringExtra(GAME_PATH);
            mGameFormat = intent.getStringExtra(GAME_FORMAT);
            mViewPager = findViewById(R.id.IDEpager);
            TabLayout tabLayout = findViewById(R.id.IDEtabs);
            tabLayout.setupWithViewPager(mViewPager);
            mPagerAdapter = new TextEditorPagerAdapter(getSupportFragmentManager(), mFiles);
            mViewPager.setAdapter(mPagerAdapter);

            Toolbar myToolbar = findViewById(R.id.IDEtoolbar);
            setSupportActionBar(myToolbar);

            setupServiceReceiver(this);
        } else {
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
                AsyncProgressFragment frag = new AsyncProgressFragment();
                getSupportFragmentManager().beginTransaction().add(frag, "frag_loadtext").commit();
                frag.loadTextFile(getResources(), mTextEditor, mTextFile);
            }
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
        if (!mIdeMode && mTextEditor != null) {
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
        inflater.inflate(mIdeMode ? R.menu.texteditor_ide : R.menu.texteditor, menu);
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

    static void saveTextFileAsync(@NonNull Context context, @NonNull File target, @NonNull String content) {
        final Context appCtx = context.getApplicationContext();
        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final String fileName = target.getName();
        SAVE_EXECUTOR.execute(() -> {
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
            if (mIdeMode && mPagerAdapter != null && mViewPager != null) {
                // save the current tab
                int pos = mViewPager.getCurrentItem();
                TextEditorFragment frag = (TextEditorFragment) mPagerAdapter.instantiateItem(mViewPager, pos);
                frag.saveFile();
            } else if (mTextFile != null && mTextEditor != null) {
                Editable editable = mTextEditor.getText();
                saveTextFileAsync(this, mTextFile, (editable != null) ? editable.toString() : "");
            }
            return true;
        } else if (id == R.id.action_compile_textfile) {
            if (mIdeMode) {
                // save the files
              /*  TextEditorFragment frag;
                for (int i = 0; i < mFiles.length; i++) {
                    frag = (TextEditorFragment) mPagerAdapter.instantiateItem(mViewPager, i);
                    frag.saveFile();
                } */

                // now run the compile command
                StringBuilder cmd = new StringBuilder();
                cmd.append(mCompiler).append(" ");

                // append the include / lib paths for system directories
                try {
                    switch (mCompiler) {
                        case "inform":
                            cmd.append("+").append(GLKConstants.getDir(this, GLKConstants.SUBDIR.LIB_INFORM));
                            cmd.append(",").append(GLKConstants.getDir(this, GLKConstants.SUBDIR.INCLUDE_INFORM));
                            cmd.append(" ");
                            break;
                        case "t3make":
                            cmd.append("-FL ").append(GLKConstants.getDir(this, GLKConstants.SUBDIR.LIB_TADS3));
                            cmd.append(" -FI ").append(GLKConstants.getDir(this, GLKConstants.SUBDIR.INCLUDE_TADS3));
                            cmd.append(" -I ").append(GLKConstants.getDir(this, GLKConstants.SUBDIR.LIB_TADS3)).append("/adv3/");
                            cmd.append(" -I ").append(GLKConstants.getDir(this, GLKConstants.SUBDIR.INCLUDE_TADS3)).append("/adv3/en_us/");
                            cmd.append(" ");
                            break;
                        default:
                            // do nothing
                            break;
                    }
                } catch (@NonNull IOException | SecurityException e) {
                    FabLogger.warn("TextEditorActivity: cannot access one or more of the compiler library / include directories. Check you have granted read/write permissions. If you have overridden the default paths, also check Fabularium has read/write access to the paths you have specified.");
                }
                cmd.append(mCompilerArgs);
                Intent intent = new Intent(this, RunProgramService.class);
                intent.putExtra(RunProgramService.CMD_ARGS, cmd.toString());
                intent.putExtra(RunProgramService.CMD_RECEIVER, mProgResultReceiver);
                startService(intent);
            }
            return true;
        } else if (id == R.id.action_run_project) {
            if (mIdeMode) {
                File gameFile = new File(mGamePath);
                if (!gameFile.exists()) {
                    Toast.makeText(this,
                            "The game file " + mGamePath + " doesn't exist. Try compiling the source code first, then run this command again.",
                            Toast.LENGTH_LONG).show();
                } else {
                    Intent intent = new Intent(this, GLKActivity.class);
                    intent.putExtra(MainActivity.GAME_PATH, mGamePath);
                    intent.putExtra(MainActivity.GAME_FORMAT, mGameFormat);
                    intent.putExtra(MainActivity.GAME_IFID, "????");
                    intent.putExtra(MainActivity.USER_PREFS, PreferencesActivity.getReadOnlyPrefs(this));
                    startActivity(intent);
                }
            }
            return true;
        } else if (id == R.id.action_show_line_numbers) {
            item.setChecked(!item.isChecked());

            if (mIdeMode) {
                // save the current tab
                int pos = mViewPager.getCurrentItem();
                TextEditorFragment frag = (TextEditorFragment) mPagerAdapter.instantiateItem(mViewPager, pos);
                frag.toggleLineNumbers();
            } else {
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

    private void setupServiceReceiver(@NonNull final Activity act) {
        mProgResultReceiver = new RunProgramResultReceiver(new Handler());
        mProgResultReceiver.setReceiver(new RunProgramResultReceiver.Receiver() {
            @Override
            public void onReceiveResult(int resultCode, @NonNull Bundle resultData) {
                if (resultCode == Activity.RESULT_OK) {
                    int resultVal = resultData.getInt(RunProgramService.CMD_RESULT);
                    String resMsg = resultData.getString(RunProgramService.CMD_RESULT_MSG);

                    // TODO: Put a TICK or CROSS icon depending on whether
                    // command was successful or not (also consider making title
                    // green or red)
                    AlertDialog.Builder builder = new AlertDialog.Builder(act);
                    builder.setTitle(resultVal != 0 ? "Error" : "Success")
                            .setMessage(resMsg)
                            .setPositiveButton("GOT IT", new DialogInterface.OnClickListener() {
                                public void onClick(DialogInterface dialog, int id) {
                                    // User closed the dialog
                                }
                            })
                            .show();
                }
            }
        });
    }

    public static class TextEditorFragment extends Fragment {
        public static final String ARG_TEXTFILE = "arg_text_file";
        @Nullable
        private File mTextfile;
        @Nullable
        private TextEditorView mTextEditor;

        @Override
        public View onCreateView(@NonNull LayoutInflater inflater,
                                 @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
            mTextEditor = new TextEditorView(getContext());
            Bundle args = getArguments();
            String filePath = (args != null) ? args.getString(ARG_TEXTFILE) : null;
            if (filePath != null) {
                mTextfile = new File(filePath);
                String restoredDraft = (savedInstanceState != null)
                        ? savedInstanceState.getString(KEY_DRAFT_TEXT)
                        : null;
                if (restoredDraft != null) {
                    mTextEditor.setText(restoredDraft);
                } else {
                    FragmentActivity act = getActivity();
                    if (act != null) {
                        AsyncProgressFragment frag = new AsyncProgressFragment();
                        act.getSupportFragmentManager().beginTransaction().add(frag, "frag_loadtext").commit();
                        frag.loadTextFile(act.getResources(), mTextEditor, mTextfile);
                    } else {
                        mTextEditor.setText("<Cannot load file>");
                    }
                }
            }
            return mTextEditor;
        }

        @Override
        public void onSaveInstanceState(@NonNull Bundle outState) {
            super.onSaveInstanceState(outState);
            if (mTextEditor != null) {
                Editable editable = mTextEditor.getText();
                if (editable != null && editable.length() <= MAX_SAVED_STATE_CHARS) {
                    outState.putString(KEY_DRAFT_TEXT, editable.toString());
                }
            }
        }

        private void saveFile() {
            Context ctx = getContext();
            if (mTextfile == null || mTextEditor == null || ctx == null) {
                if (ctx != null) {
                    Toast.makeText(ctx, "Error: could not save", Toast.LENGTH_LONG).show();
                }
                return;
            }
            Editable editable = mTextEditor.getText();
            saveTextFileAsync(ctx, mTextfile, (editable != null) ? editable.toString() : "");
        }

        private void toggleLineNumbers() {
            mTextEditor.toggleLineNumbers();
        }
    }

    private class TextEditorPagerAdapter extends FragmentStatePagerAdapter {
        private final File[] mFiles;

        TextEditorPagerAdapter(FragmentManager fm, File[] files) {
            super(fm);
            mFiles = files;
        }

        @NonNull
        @Override
        public Fragment getItem(int i) {
            Fragment fragment = new TextEditorFragment();
            Bundle args = new Bundle();
            args.putString(TextEditorFragment.ARG_TEXTFILE, mFiles[i].getAbsolutePath());
            fragment.setArguments(args);
            return fragment;
        }

        @Override
        public int getCount() {
            return mFiles.length;
        }

        @NonNull
        @Override
        public CharSequence getPageTitle(int position) {
            return mFiles[position].getName();
        }
    }
}
