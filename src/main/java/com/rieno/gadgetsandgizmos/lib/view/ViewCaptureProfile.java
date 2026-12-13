package com.rieno.gadgetsandgizmos.lib.view;

// Bound a consumer's camera cost without reducing other displays of the same source
public record ViewCaptureProfile(int maximumRefreshRate, int maximumResolution){
    public static final ViewCaptureProfile DEFAULT = new ViewCaptureProfile(60, 2048);

    public ViewCaptureProfile{
        maximumRefreshRate = Math.clamp(maximumRefreshRate, 1, 60);
        maximumResolution = Math.clamp(maximumResolution, 64, 2048);
    }
}
