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
        return new TutorialRegion((int)Math.round(rect.x()*screenWidth), (int)Math.round(rect.y()*screenHeight),
                Math.max(1, (int)Math.round(rect.width()*screenWidth)), Math.max(1, (int)Math.round(rect.height()*screenHeight)));
    }
    // Convert to a scale-independent data region
    public GuidedTutorial.Rect fraction(int screenWidth, int screenHeight){
        var clipped = clip(screenWidth, screenHeight);
        double w = Math.max(1, screenWidth), h = Math.max(1, screenHeight);
        double left = Math.min(clipped.x/w, 0.999), top = Math.min(clipped.y/h, 0.999);
        return new GuidedTutorial.Rect(left, top, Math.clamp(Math.max(1, clipped.width)/w, 0.001, 1 - left),
                Math.clamp(Math.max(1, clipped.height)/h, 0.001, 1 - top));
    }
}
