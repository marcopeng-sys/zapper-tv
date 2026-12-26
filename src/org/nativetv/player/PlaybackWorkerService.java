package org.nativetv.player;
import android.app.Service;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.view.Surface;
import java.io.*;
import java.util.*;

/**
 * Native playback lives ONLY in this private :playback process.
 * The main Messenger remains responsive when vendor MediaPlayer calls block on native-thread.
 * TERMINATE is same UID, current connection and session only, and kills this process itself.
 */
public final class PlaybackWorkerService extends Service {
    private final Handler main=new Handler(Looper.getMainLooper());
    private HandlerThread thread,eventThread;
    private Handler nativeHandler,eventHandler;
    private Messenger reply;
    private long nonce;private volatile long session;
    private volatile boolean closing,terminated;
    private volatile MediaPlayer player;
    private Surface surface;
    private boolean nativeStarted;
    private volatile int captionIndex=-1;
    private volatile long captionEpoch;
    private volatile int captionType;
    private volatile String captionMime="";
    private float gain=1f;
    private final Messenger incoming=new Messenger(new Handler(Looper.getMainLooper(),this::receive));
    @Override public void onCreate(){super.onCreate();thread=new HandlerThread("native-playback-control");thread.start();nativeHandler=new Handler(thread.getLooper());eventThread=new HandlerThread("native-playback-events");eventThread.start();eventHandler=new Handler(eventThread.getLooper());}
    @Override public IBinder onBind(Intent i){return incoming.getBinder();}
    private boolean receive(Message m){
        if(m.sendingUid!=android.os.Process.myUid()||terminated)return true;
        Bundle data=m.getData();long n=data.getLong(PlaybackProtocol.NONCE),s=data.getLong(PlaybackProtocol.SESSION);
        if(m.what==PlaybackProtocol.HELLO){
            if(m.replyTo==null||n==0)return true;
            if(session!=0&&nonce!=n)return true;
            reply=m.replyTo;nonce=n;Bundle b=new Bundle();b.putInt("pid",android.os.Process.myPid());b.putString("process",Build.VERSION.SDK_INT>=28?android.app.Application.getProcessName():getApplicationInfo().processName+":playback");emit(PlaybackProtocol.READY,0,b);return true;
        }
        if(nonce==0||nonce!=n||reply==null)return true;
        if(m.what==PlaybackProtocol.OPEN){
            if(session!=0||s==0||closing)return true;
            session=s;closing=false;
            data.setClassLoader(Surface.class.getClassLoader());
            Surface next=data.getParcelable("surface");
            String uri=data.getString("uri"),sample=data.getString("sample");float volume=data.getFloat("gain",1f);
            nativeHandler.post(()->openNative(s,uri,sample,next,volume));return true;
        }
        if(s==0||s!=session)return true;
        if(m.what==PlaybackProtocol.TERMINATE){
            // Termination is allowed only after a CLOSE was received for this exact session.
            if(closing){terminated=true;android.os.Process.killProcess(android.os.Process.myPid());}
            return true;
        }
        if(m.what==PlaybackProtocol.CLOSE){
            if(!closing){closing=true;nativeHandler.post(()->closeNative(s));}return true;
        }
        if(closing)return true;
        switch(m.what){
            case PlaybackProtocol.VOLUME:float v=data.getFloat("gain",1f);nativeHandler.post(()->volumeNative(s,v));break;
            case PlaybackProtocol.PAUSE:boolean pause=data.getBoolean("paused");nativeHandler.post(()->pauseNative(s,pause));break;
            case PlaybackProtocol.POSITION:nativeHandler.post(()->positionNative(s));break;
            case PlaybackProtocol.TRACKS:nativeHandler.post(()->tracksNative(s));break;
            case PlaybackProtocol.SELECT_CAPTION:int index=data.getInt("index",-1);long epoch=data.getLong("epoch");int type=data.getInt("type");String mime=data.getString("mime","");nativeHandler.post(()->selectNative(s,index,epoch,type,mime));break;
        }
        return true;
    }
    private void emit(int what,long s,Bundle b){
        // Called from either thread; all forwarding goes through main, orders CLOSED before next OPEN.
        if(Looper.myLooper()!=Looper.getMainLooper()){main.post(()->emit(what,s,b));return;}
        if(reply==null||terminated)return;
        if(s!=0&&s!=session)return;
        try{reply.send(PlaybackProtocol.message(what,nonce,s,b));}catch(RemoteException ignored){}
    }
    private boolean valid(long s){return player!=null&&session==s&&!closing;}
    private void openNative(long s,String uri,String sample,Surface next,float requested){
        try{
            if(next==null||!next.isValid())throw new IOException("invalid video surface");
            if(player!=null)throw new IOException("previous native player not cleared");
            surface=next;gain=requested==0f?0f:1f;captionIndex=-1;captionEpoch=0;nativeStarted=false;
            // Constructor selects its current Looper for MediaPlayer event delivery.
            // Native control and event dispatch remain separate, while supervisor Messenger
            // remains on service main. A blocked constructor leaves CLOSE unacknowledged,
            // so only the authenticated supervisor can terminate this isolated process.
            java.util.concurrent.CountDownLatch created=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.atomic.AtomicReference<MediaPlayer> ref=new java.util.concurrent.atomic.AtomicReference<>();
            eventHandler.post(()->{try{ref.set(new MediaPlayer());}catch(Exception ignored){}finally{created.countDown();}});
            created.await();MediaPlayer p=ref.get();if(p==null)throw new IOException("native player creation failed");player=p;
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build());
            p.setOnPreparedListener(m->nativeHandler.post(()->{if(!valid(s)||m!=player)return;try{
                m.setSurface(surface);m.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT);m.setVolume(gain,gain);
                int w=m.getVideoWidth(),h=m.getVideoHeight();m.start();nativeStarted=true;
                Bundle b=new Bundle();b.putInt("width",w);b.putInt("height",h);b.putFloat("gain",gain);emit(PlaybackProtocol.PREPARED,s,b);
            }catch(Exception e){error(s,"Cannot start this item");}}));
            p.setOnInfoListener((m,what,extra)->{if(valid(s)){Bundle b=new Bundle();b.putInt("what",what);b.putInt("extra",extra);emit(PlaybackProtocol.INFO,s,b);}return true;});
            p.setOnVideoSizeChangedListener((m,w,h)->{if(valid(s)){Bundle b=new Bundle();b.putInt("width",w);b.putInt("height",h);emit(PlaybackProtocol.SIZE,s,b);}});
            p.setOnErrorListener((m,what,extra)->{if(valid(s))error(s,"Cannot play this item · "+what+"/"+extra);return true;});
            p.setOnCompletionListener(m->{if(valid(s))emit(PlaybackProtocol.COMPLETE,s,null);});
            p.setOnTimedTextListener((m,t)->{if(valid(s)&&captionIndex>=0&&captionType==MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT){caption(s,t==null?"":t.getText(),15000,captionEpoch);}});
            if(Build.VERSION.SDK_INT>=28)p.setOnSubtitleDataListener((m,d)->{
                if(!valid(s)||captionIndex!=d.getTrackIndex()||!"text/vtt".equals(captionMime))return;
                long epoch=captionEpoch;int index=captionIndex;String value=CaptionSupport.webVtt(d.getData());long duration=Math.max(200,Math.min(15000,d.getDurationUs()/1000)),start=d.getStartTimeUs()/1000;
                nativeHandler.post(()->{if(!valid(s)||captionEpoch!=epoch)return;long delay=0;
                    try{long delta=start-m.getCurrentPosition();if(delta>0&&delta<5000)delay=delta;}catch(Exception ignored){}
                    eventHandler.postDelayed(()->{if(valid(s)&&captionIndex==index&&captionEpoch==epoch)caption(s,value,duration,epoch);},delay);
                });
            },eventHandler);
            if(sample!=null){
                if(!"silent-720p.mp4".equals(sample))throw new IOException("unsupported sample");
                try(AssetFileDescriptor a=getAssets().openFd(sample)){p.setDataSource(a.getFileDescriptor(),a.getStartOffset(),a.getLength());}p.setLooping(true);
            }else if(uri!=null&&uri.startsWith("content://"))p.setDataSource(this,Uri.parse(uri));
            else if(Playlist.allowedHttps(uri))p.setDataSource(uri);
            else throw new IOException("unsupported source");
            p.prepareAsync();
        }catch(Exception e){error(s,"Cannot open this item");}
    }
    private void caption(long s,String text,long duration,long epoch){Bundle b=new Bundle();b.putString("text",CaptionSupport.cleanText(text));b.putLong("duration",duration);b.putLong("epoch",epoch);emit(PlaybackProtocol.CAPTION,s,b);}
    private void error(long s,String reason){Bundle b=new Bundle();b.putString("reason",reason);emit(PlaybackProtocol.ERROR,s,b);}
    private void closeNative(long s){
        boolean ok=false;try{
            MediaPlayer m=player;
            if(m!=null){try{m.setOnPreparedListener(null);m.setOnInfoListener(null);m.setOnErrorListener(null);m.setOnCompletionListener(null);m.setOnVideoSizeChangedListener(null);m.setOnTimedTextListener(null);}catch(Exception ignored){}
                if(nativeStarted)try{m.stop();}catch(Exception ignored){}
                try{m.setSurface(null);}catch(Exception ignored){}
                m.release();player=null;
            }
            if(surface!=null){surface.release();surface=null;}nativeStarted=false;ok=true;
        }catch(Exception ignored){}
        final boolean released=ok;main.post(()->{
            if(session!=s)return;
            if(released){emit(PlaybackProtocol.CLOSED,s,null);session=0;closing=false;}
            else emit(PlaybackProtocol.CLOSE_FAILED,s,null);
        });
    }
    private void volumeNative(long s,float v){Bundle b=new Bundle();try{if(!valid(s))return;gain=v==0f?0f:1f;player.setVolume(gain,gain);b.putFloat("gain",gain);b.putBoolean("ok",true);}catch(Exception e){b.putBoolean("ok",false);}emit(PlaybackProtocol.VOLUME_RESULT,s,b);}
    private void pauseNative(long s,boolean pause){try{if(valid(s)){if(pause)player.pause();else player.start();}}catch(Exception e){error(s,"Cannot change playback");}}
    private void positionNative(long s){Bundle b=new Bundle();long p=-1;try{if(valid(s))p=player.getCurrentPosition();}catch(Exception ignored){}b.putLong("position",p);emit(PlaybackProtocol.POSITION_RESULT,s,b);}
    private void tracksNative(long s){ArrayList<Bundle> items=new ArrayList<>();try{if(valid(s))for(CaptionSupport.Track t:CaptionSupport.tracks(player.getTrackInfo())){Bundle b=new Bundle();b.putInt("index",t.index);b.putInt("type",t.type);b.putString("language",t.language);b.putString("mime",t.mime);b.putBoolean("supported",t.supported);items.add(b);}}catch(Exception ignored){}Bundle b=new Bundle();b.putParcelableArrayList("tracks",items);emit(PlaybackProtocol.TRACKS_RESULT,s,b);}
    private void selectNative(long s,int index,long epoch,int type,String mime){boolean ok=false;try{if(!valid(s))return;
        if(captionIndex>=0)try{player.deselectTrack(captionIndex);}catch(Exception ignored){}
        for(int k:new int[]{MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_TIMEDTEXT,MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_SUBTITLE})try{int selected=player.getSelectedTrack(k);if(selected>=0)player.deselectTrack(selected);}catch(Exception ignored){}
        captionIndex=-1;captionEpoch=epoch;if(index>=0){player.selectTrack(index);captionIndex=index;captionType=type;captionMime=mime;}ok=true;
    }catch(Exception ignored){}Bundle b=new Bundle();b.putLong("epoch",epoch);b.putBoolean("ok",ok);emit(PlaybackProtocol.CAPTION_SELECTED,s,b);}
    @Override public void onDestroy(){if(session!=0&&!closing&&nativeHandler!=null){closing=true;long old=session;nativeHandler.post(()->closeNative(old));}if(thread!=null)thread.quitSafely();if(eventThread!=null)eventThread.quitSafely();super.onDestroy();}
}
