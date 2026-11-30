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
package com.luxlunae.glk;

import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import androidx.lifecycle.ViewModelProvider;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Point;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;
import android.speech.tts.TextToSpeech;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.appcompat.app.AlertDialog;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import com.luxlunae.fabularium.FabLogger;
import com.luxlunae.fabularium.MainActivity;
import com.luxlunae.fabularium.PreferencesActivity;
import com.luxlunae.fabularium.PreferencesActivity.ParcelableSharedPrefs;
import com.luxlunae.fabularium.R;
import com.luxlunae.fabularium.ui.ComposeActivityHosts;
import com.luxlunae.glk.controller.GLKController;
import com.luxlunae.glk.controller.GLKEvent;
import com.luxlunae.glk.model.GLKModel;
import com.luxlunae.glk.repository.GlkInputRequest;
import com.luxlunae.glk.view.keyboard.GLKKeyboardView;
import com.luxlunae.glk.view.window.GLKNonPairV;
import com.luxlunae.glk.view.window.GLKScreen;
import com.luxlunae.glk.view.window.GLKTextBufferV;
import com.luxlunae.glk.view.window.GLKTextWindowV;
import com.luxlunae.glk.view.window.GLKWindowV;

public class GLKActivity extends FragmentActivity
        implements GLKScreen.GLKScreenResizeCallback, TextToSpeech.OnInitListener {

    private static final int CHECK_TTS_DATA = 1;

    private static final boolean DEBUG_LIFECYCLE = false;
    private static final boolean DEBUG_SOFT_KEYBOARD = false;        // if true, soft keyboard is always shown, even if hard keyboard present
    private static final boolean DEBUG_INPUT_OPS = false;
    @Nullable
    private Thread mController;
    private GLKModel mModel;
    private GLKScreen mScreen;
    @Nullable
    private GLKKeyboardView mKeyboardView;
    @Nullable
    private TextToSpeech mTts;
    // Both of these flags must be true before we start the terp thread
    private boolean mScreenReady = false;
    private boolean mTTSDone = true;
    private boolean mDebuggingMode = false;
    private int mLastViewportWidth = 0;
    private int mLastViewportHeight = 0;

    private static int getBundleSizeInBytes(Bundle bundle) {
        Parcel parcel = Parcel.obtain();
        int size;

        parcel.writeBundle(bundle);
        size = parcel.dataSize();
        parcel.recycle();

        return size;
    }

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
    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        GLKLogger.initialise(this);
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        String gameFormat = intent.getStringExtra(MainActivity.GAME_FORMAT);
        if (gameFormat == null) {
            gameFormat = "";
        }
        String gamePath = intent.getStringExtra(MainActivity.GAME_PATH);

        if ("html".equals(gameFormat)) {
            if (gamePath == null) {
                GLKLogger.error("GLKActivity: intent does not include a game path. Cannot run HTML game.");
                finish();
                return;
            }
            Parcelable p = intent.getParcelableExtra(MainActivity.USER_PREFS);
            ParcelableSharedPrefs sharedPref = (p instanceof ParcelableSharedPrefs) ? (ParcelableSharedPrefs) p : null;
            boolean enableJs = sharedPref == null || sharedPref.getBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_JS, true);
            boolean enableDom = sharedPref == null || sharedPref.getBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_DOM, true);
            boolean enableZoom = sharedPref == null || sharedPref.getBoolean(PreferencesActivity.KEY_PREF_HTML_ENABLE_ZOOM, true);
            boolean displayZoom = sharedPref != null && sharedPref.getBoolean(PreferencesActivity.KEY_PREF_HTML_DISPLAY_ZOOM, false);
            boolean loadOverview = sharedPref != null && sharedPref.getBoolean(PreferencesActivity.KEY_PREF_HTML_LOAD_OVEVIEW, false);
            boolean useWideViewport = sharedPref != null && sharedPref.getBoolean(PreferencesActivity.KEY_PREF_HTML_USE_WIDE_VIEWPORT, false);

            ComposeActivityHosts.attachHtmlContent(
                    this,
                    gamePath,
                    enableJs,
                    enableDom,
                    enableZoom,
                    displayZoom,
                    loadOverview,
                    useWideViewport
            );
            return;
        }

        // The first time this is called it creates a new ViewModel instance
        // When called again during same application lifecycle, it will return pre-existing instance
        mModel = new ViewModelProvider(this).get(GLKModel.class);

        if (savedInstanceState == null) {
            GLKLogger.debug("Creating new GLKActivity...");
            if (gamePath == null) {
                GLKLogger.error("GLKActivity: intent does not include a game path. Cannot run game, sorry.");
                finish();
                return;
            }
            String gameIFID = intent.getStringExtra(MainActivity.GAME_IFID);
            if (gameIFID == null) {
                GLKLogger.warn("GLKActivity: intent does not include a game IFID. Defaulting to ????. Please note this means your game will share its data (including saves) with any other games that don't have an IFID, meaning that you may find incompatible saves for the other games appearing when you type 'restore', etc.");
                gameIFID = "????";
            }

            Parcelable p = intent.getParcelableExtra(MainActivity.USER_PREFS);
            if (!(p instanceof ParcelableSharedPrefs)) {
                GLKLogger.error("GLKActivity: intent does not include user's preferences. Cannot run game, sorry.");
                finish();
                return;
            }

            ParcelableSharedPrefs sharedPref = (ParcelableSharedPrefs) p;
            // 1. Initialise GLKModel (and its embedded GlkSessionRepository)
            mModel.initialise(sharedPref, gamePath, gameFormat, gameIFID);
            mModel.attachToScreen(null);
            mModel.attachToFragmentManager(null);
            mModel.bindActivity(this);

            // 2. Create the controller thread (starts once Compose reports initial viewport bounds + TTS ready)
            mController = GLKController.create(mModel, this);
            mModel.mControllerThread = mController;

            // 3. Initialise TextToSpeech if enabled
            initTtsIfNeeded();

            // 4. Attach Jetpack Compose Material 3 Glk player UI
            Window win = getWindow();
            if (win != null) {
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            }
            ComposeActivityHosts.attachGlkContent(this, mModel, mModel.getSessionRepository());
        } else {
            GLKLogger.debug("Restoring state of GLKActivity...");
            if (mModel != null) {
                mModel.attachToScreen(null);
                mModel.attachToFragmentManager(null);
                mModel.bindActivity(this);
                mController = mModel.mControllerThread;
                if (mController == null) {
                    mController = GLKController.create(mModel, this);
                    mModel.mControllerThread = mController;
                }
                initTtsIfNeeded();
                Window win = getWindow();
                if (win != null) {
                    win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                }
                ComposeActivityHosts.attachGlkContent(this, mModel, mModel.getSessionRepository());
            }
        }
    }

    private void initTtsIfNeeded() {
        if (mModel != null && mModel.mEnableTextToSpeech) {
            mTTSDone = false;
            try {
                Intent checkIntent = new Intent(TextToSpeech.Engine.ACTION_CHECK_TTS_DATA);
                startActivityForResult(checkIntent, CHECK_TTS_DATA);
            } catch (ActivityNotFoundException e) {
                GLKLogger.warn("GLKActivity: no TTS check activity found; disabling TTS for this session.");
                mTts = null;
                mTTSDone = true;
                startControllerIfReady();
            }
        } else {
            mTTSDone = true;
            mTts = null;
        }
    }

    private void startControllerIfReady() {
        if (mController != null && !mController.isAlive() && mScreenReady && mTTSDone) {
            try {
                mController.start();
            } catch (IllegalThreadStateException e) {
                GLKLogger.warn("GLKActivity: controller thread is already started.");
            }
        }
    }

    /**
     * Called after onCreate(Bundle) — or after onRestart() when the activity
     * had been stopped, but is now again being displayed to the user. It will be
     * followed by onResume().
     * <p>
     * Derived classes must call through to the super class's implementation of this
     * method. If they do not, an exception will be thrown.
     * <p>
     * If you override this method you must call through to the superclass implementation.
     */
    @Override
    public void onStart() {
        if (DEBUG_LIFECYCLE) {
            GLKLogger.debug("GLKActivity: onStart()");
        }
        GLKLogger.flush();
        super.onStart();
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
            GLKLogger.debug("GLKActivity: onResume()");
        }
        GLKLogger.flush();
        super.onResume();
    }

    /**
     * Called as part of the activity lifecycle when an activity is going into
     * the background, but has not (yet) been killed. The counterpart to onResume().
     * <p>
     * When activity B is launched in front of activity A, this callback will be invoked on A.
     * B will not be created until A's onPause() returns, so be sure to not do anything lengthy here.
     * <p>
     * This callback is mostly used for saving any persistent state the activity is editing,
     * to present a "edit in place" model to the user and making sure nothing is lost if
     * there are not enough resources to start the new activity without first killing
     * this one. This is also a good place to do things like stop animations and other
     * things that consume a noticeable amount of CPU in order to make the switch to the next
     * activity as fast as possible, or to close resources that are exclusive access such as the camera.
     * <p>
     * In situations where the system needs more memory it may kill paused processes to reclaim
     * resources. Because of this, you should be sure that all of your state is saved by the
     * time you return from this function. In general onSaveInstanceState(Bundle) is used to save
     * per-instance state in the activity and this method is used to store global persistent data
     * (in content providers, files, etc.)
     * <p>
     * After receiving this call you will usually receive a following call to onStop() (after the
     * next activity has been resumed and displayed), however in some cases there will be a
     * direct call back to onResume() without going through the stopped state.
     * <p>
     * Derived classes must call through to the super class's implementation of this method.
     * If they do not, an exception will be thrown.
     * <p>
     * If you override this method you must call through to the superclass implementation.
     */
    @Override
    public void onPause() {
        if (DEBUG_LIFECYCLE) {
            GLKLogger.debug("GLKActivity: onPause()");
        }
        if (mTts != null) {
            int ret = mTts.stop();
            if (ret == TextToSpeech.ERROR) {
                GLKLogger.warn("GLKActivity: error when asking Android to stop text to speech.");
            }
        }
        GLKLogger.flush();
        super.onPause();
    }

    /**
     * Called to retrieve per-instance state from an activity before being killed so that the state
     * can be restored in onCreate(Bundle) or onRestoreInstanceState(Bundle)
     * (the Bundle populated by this method will be passed to both).
     * <p>
     * This method is called before an activity may be killed so that when it comes back
     * some time in the future it can restore its state. For example, if activity B is launched
     * in front of activity A, and at some point activity A is killed to reclaim resources,
     * activity A will have a chance to save the current state of its user interface via this
     * method so that when the user returns to activity A, the state of the user interface
     * can be restored via onCreate(Bundle) or onRestoreInstanceState(Bundle).
     * <p>
     * Do not confuse this method with activity lifecycle callbacks such as onPause(),
     * which is always called when an activity is being placed in the background or
     * on its way to destruction, or onStop() which is called before destruction. One
     * example of when onPause() and onStop() is called and not this method is
     * when a user navigates back from activity B to activity A: there is no
     * need to call onSaveInstanceState(Bundle) on B because that particular
     * instance will never be restored, so the system avoids calling it. An
     * example when onPause() is called and not onSaveInstanceState(Bundle) is
     * when activity B is launched in front of activity A: the system may avoid
     * calling onSaveInstanceState(Bundle) on activity A if it isn't killed during
     * the lifetime of B since the state of the user interface of A will stay intact.
     * <p>
     * The default implementation takes care of most of the UI per-instance state for
     * you by calling onSaveInstanceState() on each view in the hierarchy that has an id,
     * and by saving the id of the currently focused view (all of which is restored by
     * the default implementation of onRestoreInstanceState(Bundle)). If you override
     * this method to save additional information not captured by each individual view,
     * you will likely want to call through to the default implementation, otherwise be
     * prepared to save all of the state of each view yourself.
     * <p>
     * If called, this method will occur before onStop(). There are no guarantees about
     * whether it will occur before or after onPause().
     *
     * @param outState - Bundle in which to place your saved state.
     */
    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (DEBUG_LIFECYCLE) {
            int nBytes = getBundleSizeInBytes(outState);
            GLKLogger.debug("GLKActivity: onSaveInstanceState() => saved bundle is " + nBytes + " bytes.");
            if (nBytes > 400000) {
                // Warn if more than 400KB
                GLKLogger.error("GLKActivity: onSaveInstanceState(): bundle is too large (" + nBytes + " bytes) - expect crash!");
            }
            GLKLogger.flush();
        }
    }

    /**
     * Called when you are no longer visible to the user. You will next receive
     * either onRestart(), onDestroy(), or nothing, depending on later user activity.
     * <p>
     * Derived classes must call through to the super class's implementation of this
     * method. If they do not, an exception will be thrown.
     * <p>
     * If you override this method you must call through to the superclass implementation.
     */
    @Override
    public void onStop() {
        if (DEBUG_LIFECYCLE) {
            GLKLogger.debug("GLKActivity: onStop()");
        }
        GLKLogger.flush();
        super.onStop();
    }

    /**
     * Perform any final cleanup before an activity is destroyed. This can happen either
     * because the activity is finishing (someone called finish() on it, or because the
     * system is temporarily destroying this instance of the activity to save space. You
     * can distinguish between these two scenarios with the isFinishing() method.
     * <p>
     * Note: do not count on this method being called as a place for saving data! For
     * example, if an activity is editing data in a content provider, those edits
     * should be committed in either onPause() or onSaveInstanceState(Bundle), not here.
     * This method is usually implemented to free resources like threads that are
     * associated with an activity, so that a destroyed activity does not leave such
     * things around while the rest of its application is still running. There are
     * situations where the system will simply kill the activity's hosting process
     * without calling this method (or any others) in it, so it should not be used to
     * do things that are intended to remain around after the process goes away.
     * <p>
     * Derived classes must call through to the super class's implementation of this
     * method. If they do not, an exception will be thrown.
     * <p>
     * If you override this method you must call through to the superclass implementation.
     */
    @Override
    public void onDestroy() {
        if (mTts != null) {
            try {
                mTts.stop();
                mTts.shutdown();
            } catch (Exception ignored) {
                // Ignore TTS engine teardown errors during destroy.
            }
            mTts = null;
        }

        // This should only ever be called on UI thread
        if (isFinishing()) {
            GLKLogger.debug("Finishing GLKActivity...");

            // Tell the model to shut down
            if (mModel != null) {
                mModel.bindActivity(null);
                mModel.mControllerThread = null;
                mModel.shutdown();
                mModel = null;
            }

            // Tell the View to shut down
            if (mScreen != null) {
                mScreen.shutdown();
                mScreen = null;
            }

            // We assume by this stage terp and model already shutdown; do a short bounded wait only
            // so a blocked interpreter cannot stall the UI thread into an ANR.
            if (mController != null) {
                mController.interrupt();
                try {
                    mController.join(350);
                    if (mController.isAlive()) {
                        GLKLogger.warn("Game terp thread did not terminate within 350ms; continuing teardown.");
                    } else {
                        GLKLogger.debug("Successfully terminated game terp thread.");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    GLKLogger.debug("Exception raised while terminating game terp thread: " + e.getMessage());
                }
                mController = null;
            }

            GLKLogger.debug("Shutting down logger and finishing...");
            GLKLogger.shutdown();
        } else {
            if (mModel != null) {
                mModel.bindActivity(null);
            }
            GLKLogger.debug("GLKActivity: onDestroy() called by system for recreation/memory reclaim.");
        }
        super.onDestroy();
    }

    /**
     * Called by the system when the device configuration changes
     * while your activity is running. Note that this will only be called
     * if you have selected configurations you would like to handle with
     * the configChanges attribute in your manifest. If any configuration
     * change occurs that is not selected to be reported by that attribute,
     * then instead of reporting it the system will stop and restart the
     * activity (to have it launched with the new configuration).
     * <p>
     * At the time that this function has been called, your Resources object will
     * have been updated to return resource values matching the new configuration.
     *
     * @param newConfig - The new device configuration.
     */
    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);

        // TODO: hide/show on-screen keyboard if the user has
        // connected / disconnected a bluetooth keyboard
    }

    @Override
    public void onScreenSizeChanged(int w, int h, int oldw, int oldh) {
        if (w > 0 && h > 0 && (w != mLastViewportWidth || h != mLastViewportHeight)) {
            mLastViewportWidth = w;
            mLastViewportHeight = h;
            GLKLogger.debug("GLKActivity: screen size set to " + w + " x " + h + " pixels.");
            if (mModel != null) {
                mModel.setScreenSize(new Point(w, h));
            }
            mScreenReady = true;
            startControllerIfReady();
        }
    }

    public void requestForceExitFromCompose() {
        if (mController != null && mController.isAlive()) {
            mModel.getSessionRepository().requestStop(mController);
        } else {
            finish();
        }
    }

    public boolean sendKeyCodes(@NonNull int[] keyCodes, @Nullable int[] keysSent) {
        // Returns TRUE if this triggered an event (char, line, debug); FALSE otherwise
        if (mScreen == null) {
            // can't do anything as can't locate the appropriate window
            return false;
        }
        GLKWindowV v = mScreen.getFocusedWindow();
        return v instanceof GLKNonPairV &&
                sendKeyCodes((GLKNonPairV) v, keyCodes, keysSent);
    }

    public boolean sendKeyCodes(@NonNull GLKNonPairV destView, @NonNull int[] keyCodes, @Nullable int[] keysSent) {
        // Returns TRUE if this triggered an event (char, line, debug); FALSE otherwise
        // You can optionally pass an argument to an array keysSent. When this function returns
        // keysSent[0] will be the number of items of 'keyCodes' that were actually consumed.
        if (DEBUG_INPUT_OPS) {
            FabLogger.debug("GLKScreen: sendKeyCodes: length = " + keyCodes.length +
                    "' => window " + destView.getStreamId());
        }

        int szKeyCodes = keyCodes.length;
        if (szKeyCodes == 0) {
            // nothing to do
            return false;
        }

        // if, after processing the codes below, this event
        // is no longer null we will send it through to the terp
        GLKEvent ev = null;
        GLKTextBufferV tb = (destView instanceof GLKTextBufferV) ?
                (GLKTextBufferV) destView : null;
        GLKTextWindowV twV = (destView instanceof GLKTextWindowV) ?
                (GLKTextWindowV) destView : null;
        int k = 0;

        // process the code sequence
        for (int i = 0; i < szKeyCodes && keyCodes[i] != GLKKeyboardView.NOT_A_KEY; i++) {
            k++;
            int ch = keyCodes[i];

            // if we're currently in debug mode, trap any debug codes
            if (mDebuggingMode) {
                int dbg = 0;
                switch (ch) {
                    case 'S':
                        dbg = GLKConstants.FAB_DEBUG_KEY_SHOW_STREAMS;
                        break;
                    case 'W':
                        dbg = GLKConstants.FAB_DEBUG_KEY_SHOW_WINDOWS;
                        break;
                    case 'M':
                        dbg = GLKConstants.FAB_DEBUG_KEY_MEM_INFO;
                        break;
                    case 'F':
                        dbg = GLKConstants.FAB_DEBUG_KEY_SHOW_STYLES;
                        break;
                }

                if (dbg != 0) {
                    // this is a debug code - trap it
                    if (DEBUG_INPUT_OPS) {
                        FabLogger.debug("GLKActivity: trapping debug key.");
                    }
                    if (tb != null) {
                        ev = new GLKEvent();
                        ev.debugEvent(tb.getStreamId(), dbg);
                        break;
                    }
                }
            }

            // trap other codes
            if (ch == GLKConstants.FAB_KEY_DEBUG) {
                if (mScreen != null) {
                    mDebuggingMode = !mDebuggingMode;
                    Toast.makeText(mScreen.getContext(),
                            "Debugging mode is now ".concat((mDebuggingMode ? "on" : "off")), Toast.LENGTH_SHORT).show();
                }
            } else if (ch == GLKConstants.FAB_KEY_NEXT) {
                if (mKeyboardView != null) {
                    mKeyboardView.moveToNextKeyboard();
                }
            } else {
                // key for the terp
                if (DEBUG_INPUT_OPS) {
                    FabLogger.debug("GLKActivity: translating key to GLKCode...");
                }
                int glkKey = GLKUtils.translateKeyToGLKCode(ch);
                if (glkKey != 0) {
                    if (destView.charRequested()) {
                        // Send this key and stop
                        if (DEBUG_INPUT_OPS) {
                            FabLogger.debug("GLKActivity: focused view has char requested.. sending char event");
                        }
                        ev = new GLKEvent();
                        ev.charEvent(destView.getStreamId(), glkKey);
                        break;
                    } else if (twV != null && twV.lineRequested()) {
                        // This is a text buffer or grid window, so send this key and
                        // continue until we run out of keys to send or we hit a terminator
                        if (DEBUG_INPUT_OPS) {
                            FabLogger.debug("GLKActivity: focused view has line requested.. adding key to buffer");
                        }
                        int len = twV.sendKey(glkKey);
                        if (twV.isTerminator(glkKey)) {
                            // if this character is a terminator then stop
                            // "val2 will be 0 unless input was ended by a special terminator key,
                            // in which case val2 will be the keycode (one of the values passed to glk_set_terminators_line_event())"
                            if (DEBUG_INPUT_OPS) {
                                FabLogger.debug("GLKActivity: key was terminator... sending line event");
                            }
                            ev = new GLKEvent();
                            ev.lineEvent(destView.getStreamId(), len, glkKey == GLKConstants.keycode_Return ? 0 : glkKey);
                            break;
                        }
                    }
                }
            }
        }

        if (keysSent != null && keysSent.length > 0) {
            keysSent[0] = k;
        }

        if (ev != null) {
            if (tb != null && k < szKeyCodes) {
                // We didn't process everything and it was directed at a text buffer window
                // Tell the text buffer window to store the rest and use for future commands
                tb.appendBufferedInput(keyCodes, k, szKeyCodes - k);
            }
            GLKController.postEvent(ev);
            return true;
        }

        return false;
    }

    @Override
    public boolean dispatchKeyEvent(@NonNull KeyEvent event) {
        if (super.dispatchKeyEvent(event)) {
            return true;
        }
        if (mModel != null && mModel.getSessionRepository().getUiState().getValue().getActiveInput() instanceof GlkInputRequest.Char) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && !event.isSystem()) {
                int keyCode = event.getKeyCode();
                int primaryCode;
                switch (keyCode) {
                    case KeyEvent.KEYCODE_DEL:
                        primaryCode = 8;
                        break;
                    case KeyEvent.KEYCODE_TAB:
                        primaryCode = 9;
                        break;
                    case KeyEvent.KEYCODE_ESCAPE:
                        primaryCode = 27;
                        break;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                        primaryCode = 8592;
                        break;
                    case KeyEvent.KEYCODE_DPAD_UP:
                        primaryCode = 8593;
                        break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        primaryCode = 8594;
                        break;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        primaryCode = 8595;
                        break;
                    case KeyEvent.KEYCODE_PAGE_UP:
                        primaryCode = 8670;
                        break;
                    case KeyEvent.KEYCODE_PAGE_DOWN:
                        primaryCode = 8671;
                        break;
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_NUMPAD_ENTER:
                        primaryCode = '\n';
                        break;
                    default:
                        primaryCode = event.getUnicodeChar();
                        break;
                }
                if (primaryCode != 0) {
                    return mModel.getSessionRepository().submitUnicodeChar(primaryCode, null);
                }
            }
        }
        return false;
    }

    @Override
    public void onBackPressed() {
        new AlertDialog.Builder(this)
                .setIcon(android.R.drawable.ic_dialog_alert)
                .setTitle(R.string.glk_force_quit_title)
                .setMessage(R.string.glk_force_quit_message)
                .setPositiveButton(R.string.dialog_yes, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (mController != null) {
                            mController.interrupt();
                        } else {
                            finish();
                        }
                    }

                })
                .setNegativeButton(R.string.dialog_no, null)
                .show();
    }

    /**
     * Called to signal the completion of the TextToSpeech engine initialisation.
     *
     * @param status - SUCCESS or ERROR
     */
    @Override
    public void onInit(int status) {
        if (mModel == null || isFinishing() || isDestroyed()) {
            if (mTts != null) {
                mTts.shutdown();
                mTts = null;
            }
            return;
        }
        if (status == TextToSpeech.ERROR) {
            GLKLogger.error("GLKActivity: Android cannot initialise the text to speech engine. TTS will be disabled for this session.");
            mTts = null;
        } else if (mTts != null) {
            int r = mTts.setLanguage(mModel.mLocale);
            if (r == TextToSpeech.LANG_NOT_SUPPORTED) {
                GLKLogger.error("GLKActivity: Android says the language of your specified locale (" +
                        mModel.mLocale.getLanguage() + ") is not supported for TTS. TTS will be disabled for this session.");
                mTts = null;
            } else if (r == TextToSpeech.LANG_MISSING_DATA) {
                GLKLogger.error("GLKActivity: Android says your device is missing language data for your specified locale (" +
                        mModel.mLocale.getLanguage() + "). TTS will be disabled for this session.");
                mTts = null;
            }
            if (mTts != null) {
                if (mModel.mTtsPitch != 1f) {
                    r = mTts.setPitch(mModel.mTtsPitch);
                    if (r == TextToSpeech.ERROR) {
                        GLKLogger.warn("GLKActivity: Android says it can't set the TTS pitch to " + mModel.mTtsPitch + ".");
                    }
                }
                if (mModel.mTtsRate != 1f) {
                    r = mTts.setSpeechRate(mModel.mTtsRate);
                    if (r == TextToSpeech.ERROR) {
                        GLKLogger.warn("GLKActivity: Android says it can't set the TTS speech rate to " + mModel.mTtsRate + ".");
                    }
                }
            }
            GLKLogger.debug("GLKActivity: successfully initialised text to speech engine with locale '" + mModel.mLocale.getLanguage() + "'.");
        }

        mTTSDone = true;
        if (mScreenReady) {
            if (mController != null) {
                startControllerIfReady();
            } else {
                GLKLogger.error("GLKActivity: onInit (TTS): Cannot start terp as the controller object is null,");
                finish();
            }
        }
    }

    /**
     * If the text to speech engine is enabled and initialised, this command
     * causes it to stop talking.
     */
    public void silence() {
        if (mTts == null) {
            return;
        }
        mTts.stop();
    }

    /**
     * If the text to speech engine is enabled and initialised, queue the
     * supplied text to be read aloud.
     *
     * @param text - text to read aloud.
     */
    public void speakText(String text) {
        if (mTts == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            mTts.speak(text, TextToSpeech.QUEUE_ADD, null, null);
        } else {
            //noinspection deprecation
            mTts.speak(text, TextToSpeech.QUEUE_ADD, null);
        }
    }

    /**
     * Called when an activity you launched exits, giving you the requestCode you started
     * it with, the resultCode it returned, and any additional data from it. The
     * resultCode will be RESULT_CANCELED if the activity explicitly returned that,
     * didn't return any result, or crashed during its operation.
     * <p>
     * You will receive this call immediately before onResume() when your activity is re-starting.
     * <p>
     * This method is never invoked if your activity sets noHistory to true.
     *
     * @param requestCode - The integer request code originally supplied to
     *                    startActivityForResult(), allowing you to identify who this result came from.
     * @param resultCode  - The integer result code returned by the child activity through its setResult().
     * @param data        - An Intent, which can return result data to the caller (various data can be attached to Intent "extras").
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == CHECK_TTS_DATA) {
            // As per recommendation on official Android developer's blog at
            // https://android-developers.googleblog.com/2009/09/introduction-to-text-to-speech-in.html
            if (resultCode == TextToSpeech.Engine.CHECK_VOICE_DATA_PASS) {
                // success, create the TTS instance
                mTts = new TextToSpeech(this, this);
            } else {
                // missing data, install it
                try {
                    Intent installIntent = new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA);
                    startActivity(installIntent);
                } catch (ActivityNotFoundException e) {
                    GLKLogger.warn("GLKActivity: no TTS data installer available; disabling TTS for this session.");
                    mTts = null;
                    mTTSDone = true;
                    startControllerIfReady();
                }
            }
        }
    }
}
