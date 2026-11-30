package com.rieno.gadgetsandgizmos.lib.client.tutorial;

import com.rieno.gadgetsandgizmos.lib.tutorial.GuidedTutorial;

// A tutorial target in GUI pixels of the screen it belongs to.
public record TutorialRegion(int x, int y, int width, int height){
    public TutorialRegion{
        width = Math.max(0, width); height = Math.max(0, height);
    }
    public int right(){ return x + width; }
    public int bottom(){ return y + height; }
    public boolean empty(){ return width <= 0 || height <= 0; }
    public boolean contains(double px, double py){ return px >= x && py >= y && px < x + width && py < y + height; }
    public TutorialRegion inflate(int amount){ return new TutorialRegion(x - amount, y - amount, width + amount*2, height + amount*2); }
    // Clip this region to the visible screen
    public TutorialRegion clip(int screenWidth, int screenHeight){
        int left = Math.clamp(x, 0, screenWidth), top = Math.clamp(y, 0, screenHeight);
        return new TutorialRegion(left, top, Math.clamp(right(), 0, screenWidth) - left, Math.clamp(bottom(), 0, screenHeight) - top);
    }
    public TutorialRegion union(TutorialRegion other){
        if(other == null || other.empty()) return this;
        if(empty()) return other;
        int left = Math.min(x, other.x), top = Math.min(y, other.y);
        return new TutorialRegion(left, top, Math.max(right(), other.right()) - left, Math.max(bottom(), other.bottom()) - top);
    }
    public static TutorialRegion of(GuidedTutorial.Rect rect, int screenWidth, int screenHeight){
        var ref = rect.reference();
        int width = ref == null ? screenWidth : ref.width(), height = ref == null ? screenHeight : ref.height();
        int x = (int)Math.round(rect.x()*width + (ref == null ? 0 : (screenWidth - width)*ref.horizontal()));
        int y = (int)Math.round(rect.y()*height + (ref == null ? 0 : (screenHeight - height)*ref.vertical()));
        int right = (int)Math.round((rect.x() + rect.width())*width + (ref == null ? 0 : (screenWidth - width)*ref.horizontal()));
        int bottom = (int)Math.round((rect.y() + rect.height())*height + (ref == null ? 0 : (screenHeight - height)*ref.vertical()));
        return new TutorialRegion(x, y, Math.max(1, right - x), Math.max(1, bottom - y));
    }
    // Keep the GUI size and distance to the nearest screen edge or centre when the viewport changes.
    public GuidedTutorial.Rect relative(int screenWidth, int screenHeight){
        double horizontal = alignment(x + width/2.0, screenWidth), vertical = alignment(y + height/2.0, screenHeight);
        return fraction(screenWidth, screenHeight).withReference(Math.max(1, screenWidth), Math.max(1, screenHeight), horizontal, vertical);
    }
    private static double alignment(double centre, int size){ return centre < size/3.0 ? 0 : centre > size*2.0/3 ? 1 : 0.5; }
    // Convert to a scale-independent data region
    public GuidedTutorial.Rect fraction(int screenWidth, int screenHeight){
        var clipped = clip(screenWidth, screenHeight);
        double w = Math.max(1, screenWidth), h = Math.max(1, screenHeight);
        double left = Math.min(clipped.x/w, 1 - 1/w), top = Math.min(clipped.y/h, 1 - 1/h);
        return new GuidedTutorial.Rect(left, top, Math.min(1 - left, Math.max(1, clipped.width)/w),
                Math.min(1 - top, Math.max(1, clipped.height)/h));
    }
}
