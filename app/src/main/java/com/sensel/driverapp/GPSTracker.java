package com.sensel.driverapp;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import android.util.Log;


/**
 * Created by Mallikarjun on 22-10-2015.
 */

public class GPSTracker extends Service implements LocationListener {

    // Get Class Name
    private static String TAG = GPSTracker.class.getName();
    public static String LATLONG = "0,0";
    public static volatile float currentSpeed = 0f;
    public static volatile Location lastLocation = null;

    private static final long GPS_PRIORITY_WINDOW_MS = 30_000L;
    private static final long SPEED_STALE_TIMEOUT_MS = 45_000L;
    private static final long CACHED_GPS_SPEED_MAX_AGE_MS = 30_000L;
    private static final long CACHED_GPS_FRESHNESS_SLACK_MS = 60_000L;
    private static final Object LISTENER_LOCK = new Object();

    private static LocationManager sharedLocationManager = null;
    private static LocationListener sharedListener = null;
    private static boolean registeredGps = false;
    private static boolean registeredNetwork = false;
    private static volatile long lastGpsFixElapsedMs = 0L;
    private static volatile Location prevGpsLocation = null;

    private final Context mContext;
    public static Activity mActivity;
    private static final int MY_PERMISSIONS_REQUEST_READ_CONTACTS = 100;

    // flag for GPS Status
    boolean isGPSEnabled = false;
    private static final int MY_PERMISSIONS_REQUEST_LOCATION = 10;
    // flag for network status
    boolean isNetworkEnabled = false;

    // flag for GPS Tracking is enabled
    boolean isGPSTrackingEnabled = false;

    Location location;
    double latitude;
    double longitude;

    // How many Geocoder should return our GPSTracker
    int geocoderMaxResults = 1;

    // The minimum distance to change updates in meters
    private static final long MIN_DISTANCE_CHANGE_FOR_UPDATES = 5; // 10 meters

    // The minimum time between updates in milliseconds
    private static final long MIN_TIME_BW_UPDATES = 1000 * 10 * 1; // 20 sec

    // Declaring a Location Manager
    protected LocationManager locationManager;

    // Store LocationManager.GPS_PROVIDER or LocationManager.NETWORK_PROVIDER information
    private String provider_info;

    public GPSTracker(Context context) {
        this.mContext = context;

        getLocation();
    }

    /**
     * Ensures a single persistent background location listener is registered for GPS and Network updates.
     */
    public static void startBackgroundTracking(Context context) {
        if (context == null) {
            return;
        }
        Context appContext = context.getApplicationContext();
        if (appContext == null) {
            appContext = context;
        }
        if (!hasLocationPermission(appContext)) {
            return;
        }
        LocationManager lm = (LocationManager) appContext.getSystemService(LOCATION_SERVICE);
        if (lm == null) {
            return;
        }
        ensureSharedUpdatesRegistered(lm);
    }

    /**
     * Unregisters the shared background location listener and resets active speed state.
     */
    public static void stopBackgroundTracking() {
        synchronized (LISTENER_LOCK) {
            if (sharedLocationManager != null && sharedListener != null) {
                try {
                    sharedLocationManager.removeUpdates(sharedListener);
                } catch (Exception ignored) {
                }
            }
            sharedListener = null;
            sharedLocationManager = null;
            registeredGps = false;
            registeredNetwork = false;
            prevGpsLocation = null;
            lastGpsFixElapsedMs = 0L;
            currentSpeed = 0f;
        }
    }

    /**
     * Returns live speed in km/h, clearing stale values when GPS fixes stop arriving.
     */
    public static float getEffectiveSpeed() {
        if (currentSpeed > 0f && lastGpsFixElapsedMs > 0L
                && (SystemClock.elapsedRealtime() - lastGpsFixElapsedMs) > SPEED_STALE_TIMEOUT_MS) {
            currentSpeed = 0f;
        }
        return currentSpeed;
    }

    private static boolean hasLocationPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission")
    private static void ensureSharedUpdatesRegistered(LocationManager lm) {
        synchronized (LISTENER_LOCK) {
            boolean gpsEnabled = false;
            boolean networkEnabled = false;
            try {
                gpsEnabled = lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
            } catch (Exception ignored) {
            }
            try {
                networkEnabled = lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
            } catch (Exception ignored) {
            }

            if (sharedListener == null) {
                sharedListener = new LocationListener() {
                    @Override
                    public void onLocationChanged(Location loc) {
                        handleSharedLocationChanged(loc);
                    }

                    @Override
                    public void onStatusChanged(String provider, int status, Bundle extras) {
                    }

                    @Override
                    public void onProviderEnabled(String provider) {
                        if (LocationManager.GPS_PROVIDER.equals(provider) && sharedLocationManager != null) {
                            synchronized (LISTENER_LOCK) {
                                registeredGps = false;
                            }
                            ensureSharedUpdatesRegistered(sharedLocationManager);
                        }
                    }

                    @Override
                    public void onProviderDisabled(String provider) {
                        if (LocationManager.GPS_PROVIDER.equals(provider)) {
                            synchronized (LISTENER_LOCK) {
                                registeredGps = false;
                                prevGpsLocation = null;
                                currentSpeed = 0f;
                            }
                        } else if (LocationManager.NETWORK_PROVIDER.equals(provider)) {
                            synchronized (LISTENER_LOCK) {
                                registeredNetwork = false;
                            }
                        }
                    }
                };
            }

            sharedLocationManager = lm;

            if (networkEnabled && !registeredNetwork) {
                try {
                    lm.requestLocationUpdates(
                            LocationManager.NETWORK_PROVIDER,
                            MIN_TIME_BW_UPDATES,
                            MIN_DISTANCE_CHANGE_FOR_UPDATES,
                            sharedListener,
                            Looper.getMainLooper()
                    );
                    registeredNetwork = true;
                    Log.d("Network", "Network Enabled");
                } catch (Exception e) {
                    Log.e(TAG, "Failed to register NETWORK_PROVIDER: " + e.getMessage());
                }
            }

            // Always register GPS_PROVIDER when enabled so driving speed and road accuracy are never skipped.
            if (gpsEnabled && !registeredGps) {
                try {
                    lm.requestLocationUpdates(
                            LocationManager.GPS_PROVIDER,
                            MIN_TIME_BW_UPDATES,
                            MIN_DISTANCE_CHANGE_FOR_UPDATES,
                            sharedListener,
                            Looper.getMainLooper()
                    );
                    registeredGps = true;
                    Log.d("GPS", "GPS Enabled");
                } catch (Exception e) {
                    Log.e(TAG, "Failed to register GPS_PROVIDER: " + e.getMessage());
                }
            }
        }
    }

    private static void handleSharedLocationChanged(Location loc) {
        if (loc == null) {
            return;
        }
        boolean isGpsFix = LocationManager.GPS_PROVIDER.equals(loc.getProvider());
        long nowElapsed = SystemClock.elapsedRealtime();

        if (!isGpsFix) {
            // Do not let noisy cell-tower/Wi-Fi fixes override active GPS road tracking.
            if (lastGpsFixElapsedMs > 0L && (nowElapsed - lastGpsFixElapsedMs) <= GPS_PRIORITY_WINDOW_MS) {
                return;
            }
            lastLocation = loc;
            LATLONG = loc.getLatitude() + "," + loc.getLongitude();
            Log.e("lat", LATLONG + " [" + loc.getProvider() + "]");
            return;
        }

        lastGpsFixElapsedMs = nowElapsed;

        if (loc.hasSpeed()) {
            currentSpeed = (loc.getSpeed() * 3600f) / 1000f;
        } else {
            Location prev = prevGpsLocation;
            if (prev != null && (!loc.hasAccuracy() || loc.getAccuracy() < 30f)) {
                long dtMs = (loc.getElapsedRealtimeNanos() > 0L && prev.getElapsedRealtimeNanos() > 0L)
                        ? (loc.getElapsedRealtimeNanos() - prev.getElapsedRealtimeNanos()) / 1_000_000L
                        : (loc.getTime() - prev.getTime());
                if (dtMs >= 2_000L && dtMs <= 30_000L) {
                    float kmh = (prev.distanceTo(loc) / (dtMs / 1000f)) * 3.6f;
                    if (kmh >= 0f && kmh < 180f) {
                        currentSpeed = kmh;
                    }
                }
            }
        }

        prevGpsLocation = loc;
        lastLocation = loc;
        LATLONG = loc.getLatitude() + "," + loc.getLongitude();
        Log.e("lat", LATLONG + " [" + loc.getProvider() + "]");
    }

    /**
     * Try to get my current location by GPS or Network Provider
     */
    public String getLocation() {
        try {
            if (mContext == null) {
                return latitude + "," + longitude;
            }
            Context appContext = mContext.getApplicationContext();
            if (appContext == null) {
                appContext = mContext;
            }

            locationManager = (LocationManager) appContext.getSystemService(LOCATION_SERVICE);
            if (locationManager == null) {
                return latitude + "," + longitude;
            }

            // getting GPS status
            isGPSEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER);

            // getting network status
            isNetworkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);

            if (!isGPSEnabled && !isNetworkEnabled) {
                // no location provider is enabled
            } else {
                if (!hasLocationPermission(appContext)) {
                    Activity activityRef = (mContext instanceof Activity) ? (Activity) mContext : mActivity;
                    if (activityRef != null) {
                        ActivityCompat.requestPermissions(
                                activityRef,
                                new String[]{Manifest.permission.ACCESS_FINE_LOCATION},
                                MY_PERMISSIONS_REQUEST_LOCATION
                        );
                    }
                } else {
                    ensureSharedUpdatesRegistered(locationManager);

                    Location netLoc = null;
                    Location gpsLoc = null;
                    if (isNetworkEnabled) {
                        try {
                            netLoc = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                        } catch (Exception ignored) {
                        }
                    }
                    if (isGPSEnabled) {
                        try {
                            gpsLoc = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                        } catch (Exception ignored) {
                        }
                    }

                    Location bestLoc = null;
                    if (gpsLoc != null && (netLoc == null || gpsLoc.getTime() >= netLoc.getTime() - CACHED_GPS_FRESHNESS_SLACK_MS)) {
                        bestLoc = gpsLoc;
                    } else if (netLoc != null) {
                        bestLoc = netLoc;
                    } else if (lastLocation != null) {
                        bestLoc = lastLocation;
                    }

                    if (bestLoc != null) {
                        location = bestLoc;
                        latitude = bestLoc.getLatitude();
                        longitude = bestLoc.getLongitude();

                        if (lastLocation == null || bestLoc.getTime() >= lastLocation.getTime()) {
                            lastLocation = bestLoc;
                            LATLONG = latitude + "," + longitude;
                        }

                        if (LocationManager.GPS_PROVIDER.equals(bestLoc.getProvider())
                                && bestLoc.hasSpeed()
                                && (System.currentTimeMillis() - bestLoc.getTime()) <= CACHED_GPS_SPEED_MAX_AGE_MS) {
                            currentSpeed = (bestLoc.getSpeed() * 3600f) / 1000f;
                            lastGpsFixElapsedMs = SystemClock.elapsedRealtime();
                        }
                    }
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
        return latitude + "," + longitude;
    }


    @Override
    public void onLocationChanged(Location location) {
        handleSharedLocationChanged(location);
        if (location != null && LocationManager.GPS_PROVIDER.equals(location.getProvider())) {
            this.location = location;
            latitude = location.getLatitude();
            longitude = location.getLongitude();
        }
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle extras) {
    }

    @Override
    public void onProviderEnabled(String provider) {
    }

    @Override
    public void onProviderDisabled(String provider) {
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}