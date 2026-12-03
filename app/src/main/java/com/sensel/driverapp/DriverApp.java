package com.sensel.driverapp;

import androidx.multidex.MultiDexApplication;

/**
 * Application subclass initializing global Android 15/16 edge-to-edge inset handling.
 */
public class DriverApp extends MultiDexApplication {

    @Override
    public void onCreate() {
        super.onCreate();
        EdgeToEdgeHelper.install(this);
    }
}
