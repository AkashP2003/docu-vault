package com.docuvault;

import android.app.Application;
import com.docuvault.lock.AppLock;

public class DocuVaultApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        AppLock.install(this);
    }
}
