package com.rieno.gadgetsandgizmos.lib.view;

// Merge current-frame consumers and forget a departed high-quality consumer on the next frame
public final class ViewCaptureDemand{
    private long frame = Long.MIN_VALUE;
    private int width = 16, height = 16, rate = 1;

    public void request(long frame, int width, int height, int resolution, int rate){
        var size = ViewFeedResolution.fit(width, height, resolution);
        if(this.frame != frame){
            this.frame = frame;
            this.width = 16;
            this.height = 16;
            this.rate = 1;
        }
        this.width = Math.max(this.width, size.width());
        this.height = Math.max(this.height, size.height());
        this.rate = Math.max(this.rate, Math.clamp(rate, 1, 60));
    }

    public int width(){ return width; }
    public int height(){ return height; }
    public int rate(){ return rate; }
}
