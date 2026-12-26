package org.nativetv.player;

import java.util.Locale;

/** Counter delta meter: app/device aggregate, never a claim of video bitrate. */
public final class RxMeter {
    public static final class Rate{
        public final String source;public final double megabitsPerSecond;
        Rate(String source,double rate){this.source=source;megabitsPerSecond=rate;}
        public boolean known(){return !Double.isNaN(megabitsPerSecond);}
        public String label(){return known()?String.format(Locale.ROOT,"%s %.2f Mb/s",source,megabitsPerSecond):"Rx —";}
    }
    private long uid=-1,box=-1,time=-1;
    public void reset(){uid=box=time=-1;}
    public static Rate unknown(){return new Rate("Rx",Double.NaN);}
    public Rate sample(long uidNow,long boxNow,long millis){
        long priorUid=uid,priorBox=box,priorTime=time;uid=uidNow;box=boxNow;time=millis;
        if(priorTime<0||millis<=priorTime)return unknown();
        long dt=millis-priorTime;
        boolean validUid=priorUid>=0&&uidNow>=priorUid,validBox=priorBox>=0&&boxNow>=priorBox;
        // A zero UID delta while native MediaPlayer runs can mean media traffic
        // belongs to the system media process rather than this application.
        if(validUid&&uidNow>priorUid)return new Rate("App Rx",(uidNow-priorUid)*8.0/(dt*1000.0));
        if(validBox)return new Rate("Box Rx",(boxNow-priorBox)*8.0/(dt*1000.0));
        return unknown();
    }
}
