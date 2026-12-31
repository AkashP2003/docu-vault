package com.docuvault.lock;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import com.docuvault.R;
import com.docuvault.ui.Ui;
import com.google.android.material.button.MaterialButton;

/** Covers the app until the phone's owner is confirmed. */
public class LockActivity extends AppCompatActivity {
    private BiometricPrompt prompt;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        root.setGravity(Gravity.CENTER);
        root.setFitsSystemWindows(true);
        root.setBackgroundColor(Ui.color(this, R.color.canvas));
        root.setPadding(Ui.dp(this, 32), 0, Ui.dp(this, 32), 0);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_vault);
        logo.setBackgroundResource(R.drawable.bg_brand);
        logo.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        root.addView(logo, new LinearLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 88)));
        root.addView(Ui.centered(Ui.text(this, "DocuVault is locked", 22, true, R.color.ink)), Ui.below(this, 24));
        root.addView(Ui.centered(Ui.text(this, "Use your fingerprint, face or screen lock to continue.", 15, false, R.color.muted)), Ui.below(this, 8));
        MaterialButton unlock = Ui.primaryButton(this, "Unlock");
        unlock.setOnClickListener(v -> authenticate());
        root.addView(unlock, Ui.below(this, 32));
        setContentView(root);

        prompt = new BiometricPrompt(this, ContextCompat.getMainExecutor(this), new BiometricPrompt.AuthenticationCallback() {
            @Override public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                AppLock.markUnlocked();
                finish();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { moveTaskToBack(true); }
        });
        if (state == null) authenticate();
    }

    private void authenticate() {
        if (!AppLock.isAvailable(this)) {
            // Without a screen lock there is nothing to check; do not shut the owner out.
            AppLock.setEnabled(this, false);
            AppLock.markUnlocked();
            Toast.makeText(this, "App lock turned off because this phone has no screen lock.", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        prompt.authenticate(new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock DocuVault")
                .setAllowedAuthenticators(AppLock.AUTHENTICATORS)
                .build());
    }
}
