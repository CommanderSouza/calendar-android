/*
 * Copyright (C) 2007 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.calendar;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import com.android.calendar.settings.GeneralPreferences;
import com.android.calendar.settings.ViewDetailsPreferences;

import java.util.Map;
import java.util.WeakHashMap;

import local.escale.theme.EscaleLook;
import local.escale.theme.EscaleLookReceiver;

public class CalendarApplication extends Application implements EscaleLookReceiver.Listener {

    /** What each open screen was drawn with, to redraw it when Escale's look changes. */
    private final Map<Activity, EscaleLook.Look> mDrawnWith = new WeakHashMap<>();
    private int mCurrentNightMode;

    @Override
    public void onCreate() {
        super.onCreate();
        EscaleLook.INSTANCE.apply(this, getResources());
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityPreCreated(Activity activity, Bundle savedInstanceState) {
                // Before the screen makes its theme and views.
                EscaleLook.INSTANCE.apply(activity, activity.getResources());
                mDrawnWith.put(activity, EscaleLook.INSTANCE.getLook());
            }

            @Override
            public void onActivityResumed(Activity activity) {
                // Recreates the screen when Escale's look is not the one it was drawn with.
                EscaleLook.INSTANCE.refresh(activity, mDrawnWith.get(activity));
            }

            @Override
            public void onActivityCreated(Activity activity, Bundle savedInstanceState) {}

            @Override
            public void onActivityStarted(Activity activity) {}

            @Override
            public void onActivityPaused(Activity activity) {}

            @Override
            public void onActivityStopped(Activity activity) {}

            @Override
            public void onActivitySaveInstanceState(Activity activity, Bundle outState) {}

            @Override
            public void onActivityDestroyed(Activity activity) {
                mDrawnWith.remove(activity);
            }
        });
        mCurrentNightMode = getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;

        /*
         * Ensure the default values are set for any receiver, activity,
         * service, etc. of Calendar
         * please increment SHARED_PREFS_VERSION each time the new default value appears
         * in a layout xml file in order to make sure it will be initialized
         */
        final int SHARED_PREFS_VERSION = 1;
        final String VERSION_KEY = "spv";
        SharedPreferences preferences = GeneralPreferences.Companion.getSharedPreferences(this);
        if (preferences.getInt(VERSION_KEY, 0) != SHARED_PREFS_VERSION) {
            GeneralPreferences.Companion.setDefaultValues(this);
            ViewDetailsPreferences.Companion.setDefaultValues(this);
            preferences.edit().putInt(VERSION_KEY, SHARED_PREFS_VERSION).apply();
        }

        // Save the version number, for upcoming 'What's new' screen.  This will be later be
        // moved to that implementation.
        Utils.setSharedPreference(this, GeneralPreferences.KEY_VERSION,
                Utils.getVersionCode(this));

        // Initialize the registry mapping some custom behavior.
        ExtensionsFactory.init(getAssets());
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        EscaleLook.INSTANCE.apply(this, getResources());
        int newNightMode = newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (newNightMode != mCurrentNightMode) {
            mCurrentNightMode = newNightMode;
            Utils.sendUpdateWidgetIntent(this);
        }
    }

    @Override
    public void onEscaleLookChanged() {
        Utils.sendUpdateWidgetIntent(this);
    }
}
