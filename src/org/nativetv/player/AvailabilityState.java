package org.nativetv.player;
/** Reachability hints only, never a claim a stream can play. */
public final class AvailabilityState {
    public static final long GRAY_TTL=15*60*1000L, MISS_WINDOW=30*60*1000L;
    private int definitiveMisses;
    private long lastMiss, headGrayUntil, playbackGrayUntil;
    private boolean reachable,playbackTimeout;
    public void head(int status,long now){
        if(status>=200&&status<300){definitiveMisses=0;reachable=true;headGrayUntil=0;return;}
        if(status==404||status==410){
            if(now-lastMiss>MISS_WINDOW)definitiveMisses=0;
            definitiveMisses=Math.min(2,definitiveMisses+1);lastMiss=now;reachable=false;
            if(definitiveMisses>=2)headGrayUntil=now+GRAY_TTL;
        } // timeout, redirects, 403, 405, 429 etc. remain unknown, not failure
    }
    public void playbackError(long now){playbackError(now,false);}
    public void playbackError(long now,boolean timeout){reachable=false;playbackTimeout=timeout;playbackGrayUntil=now+GRAY_TTL;}
    public void playbackSuccess(){definitiveMisses=0;headGrayUntil=0;playbackGrayUntil=0;playbackTimeout=false;reachable=true;}
    public boolean gray(long now){return headGrayUntil>now||playbackGrayUntil>now;}
    public String hint(long now){return playbackGrayUntil>now?(playbackTimeout?"Playback timeout":"Playback failed"):headGrayUntil>now?"Not reachable (HEAD)":"";}
    public boolean reachable(){return reachable;}
}
