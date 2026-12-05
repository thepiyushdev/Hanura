package com.hanura.live;

import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

/** Temporary design-system preview. Replaced by the real flow in Step 3. */
public class MainActivity extends AppCompatActivity {

    private final int[] navIds = {R.id.nav_0, R.id.nav_1, R.id.nav_2, R.id.nav_3};
    private final int[] indicatorIds = {R.id.ind_0, R.id.ind_1, R.id.ind_2, R.id.ind_3};
    private final int[] chipIds = {R.id.chip_a, R.id.chip_b, R.id.chip_c};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        for (int i = 0; i < navIds.length; i++) {
            final int index = i;
            findViewById(navIds[i]).setOnClickListener(v -> selectNav(index));
        }
        selectNav(0);

        for (int i = 0; i < chipIds.length; i++) {
            final int index = i;
            findViewById(chipIds[i]).setOnClickListener(v -> selectChip(index));
        }
        selectChip(0);

        // Error state preview (stroke turns error-red)
        findViewById(R.id.preview_input_error).setActivated(true);
    }

    private void selectNav(int index) {
        for (int i = 0; i < navIds.length; i++) {
            boolean active = i == index;
            findViewById(navIds[i]).setSelected(active);
            findViewById(indicatorIds[i]).setVisibility(active ? View.VISIBLE : View.INVISIBLE);
        }
    }

    private void selectChip(int index) {
        for (int i = 0; i < chipIds.length; i++) {
            findViewById(chipIds[i]).setSelected(i == index);
        }
    }
}
