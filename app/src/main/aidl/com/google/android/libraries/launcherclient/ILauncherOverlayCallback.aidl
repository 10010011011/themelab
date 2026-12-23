// What the Google app tells the launcher about its panel. From Lawnchair (Apache 2.0).
package com.google.android.libraries.launcherclient;

interface ILauncherOverlayCallback {
    oneway void overlayScrollChanged(float progress);
    oneway void overlayStatusChanged(int status);
}
