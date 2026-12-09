// Copyright (C) 2026 The HachimiAOSP Project
// SPDX-License-Identifier: Apache-2.0

package com.android.systemui.tuner;

import static android.view.WindowInsets.Type.displayCutout;
import static android.view.WindowInsets.Type.systemBars;

import android.app.Activity;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Toolbar;

import com.android.systemui.Dependency;
import com.android.systemui.fragments.FragmentService;
import com.android.systemui.res.R;

public class StatusBarTunerActivity extends Activity {

    private static final String TAG_STATUS_BAR_TUNER = "status_bar_tuner";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.tuner_activity);

        Toolbar toolbar = findViewById(R.id.action_bar);
        if (toolbar != null) {
            setActionBar(toolbar);
            toolbar.setOnApplyWindowInsetsListener((v, w) -> {
                final Insets insets = w.getInsets(displayCutout() | systemBars());
                v.setPadding(insets.left, insets.top, insets.right, 0);
                return WindowInsets.CONSUMED;
            });
        }

        View contentFrame = findViewById(R.id.content_frame);
        if (contentFrame != null) {
            contentFrame.setOnApplyWindowInsetsListener((v, w) -> {
                final Insets insets = w.getInsets(displayCutout() | systemBars());
                v.setPadding(insets.left, 0, insets.right, insets.bottom);
                return WindowInsets.CONSUMED;
            });
        }

        if (getFragmentManager().findFragmentByTag(TAG_STATUS_BAR_TUNER) == null) {
            getFragmentManager().beginTransaction()
                    .replace(R.id.content_frame, new StatusBarTunerFragment(), TAG_STATUS_BAR_TUNER)
                    .commit();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Dependency.destroy(FragmentService.class, FragmentService::destroyAll);
    }

    @Override
    public boolean onMenuItemSelected(int featureId, MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onMenuItemSelected(featureId, item);
    }
}
