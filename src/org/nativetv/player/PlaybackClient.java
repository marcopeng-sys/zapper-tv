package org.nativetv.player;
import android.content.*;
import android.os.*;
import android.view.Surface;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Main-process controller. One remote native session; at most one newest pending request.
 * Bind-only, non-exported worker. Close timeout requests self-termination via authenticated
 * Messenger; only confirmed Binder death permits reconnect. No direct system PID kill.
 */
final class PlaybackClient {
    interface Listener {
        void event(int what,Bundle data);
        void retired(boolean confirmed,boolean nativeReleased);
        void disconnected(String reason);
    }
    static final long CLOSE_MS=3500,DEATH_MS=4000;
    private static PlaybackClient shared;
    static synchronized PlaybackClient get(Context c){if(shared==null)shared=new PlaybackClient(c.getApplicationContext());return shared;}
    private final Context context;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Messenger inbound=new Messenger(new Handler(Looper.getMainLooper(),this::received));
    private final AtomicLong ids=new AtomicLong();
    private final ArrayDeque<Long> restarts=new ArrayDeque<>();
    private ServiceConnection connection;
    private Messenger remote;
    private IBinder binder;
    private IBinder.DeathRecipient death;
    private long nonce,bindEpoch;
    private int workerPid;
    private boolean connected,closing,terminating,failedClosed;
    private Request current,pending;
    private static final class Request {
        final long id;final Listener listener;final String uri,sample;final Surface surface;
        final float gain;
        Request(long id,Listener l,String uri,String sample,Surface surface,float gain){this.id=id;listener=l;this.uri=uri;this.sample=sample;this.surface=surface;this.gain=gain;}
    }
    private PlaybackClient(Context c){context=c;}
    long newId(){return ids.incrementAndGet();}
    int pid(){return workerPid;}
    int sessionCount(){return current==null?0:1;}
    long sessionId(){return current==null?0:current.id;}
    int restartCount(){long now=SystemClock.elapsedRealtime();while(!restarts.isEmpty()&&now-restarts.peekFirst()>60000)restarts.removeFirst();return restarts.size();}
    void open(long id,Listener l,String uri,String sample,Surface surface,float gain){
        // UI main thread only. Newest request wins; never open while previous ID is outstanding.
        if(pending!=null){pending.listener.retired(true,true);pending=null;}
        if(failedClosed){l.disconnected("Playback worker did not stop · reopen app");l.retired(false,false);return;}
        pending=new Request(id,l,uri,sample,surface,gain);
        if(current!=null){beginClose(current);return;}
        ensureBound();startPending();
    }
    void close(long id){
        if(pending!=null&&pending.id==id){Request p=pending;pending=null;p.listener.retired(true,true);maybeUnbind();return;}
        if(current!=null&&current.id==id)beginClose(current);
    }
    void command(long id,int what,Bundle b){
        if(current!=null&&current.id==id&&!closing&&connected)send(what,id,b);
    }
    private void ensureBound(){
        if(connection!=null||pending==null||failedClosed)return;
        final long epoch=++bindEpoch;
        ServiceConnection c=new ServiceConnection(){
            @Override public void onServiceConnected(ComponentName name,IBinder service){if(connection!=this||epoch!=bindEpoch)return;
                if(binder!=null&&binder!=service){died(epoch,binder);return;}binder=service;remote=new Messenger(service);connected=false;nonce=SystemClock.elapsedRealtimeNanos()^ids.incrementAndGet();if(nonce==0)nonce=1;
                final IBinder exact=service;death=()->handler.post(()->died(epoch,exact));try{service.linkToDeath(death,0);}catch(RemoteException e){died(epoch,exact);return;}
                Message m=PlaybackProtocol.message(PlaybackProtocol.HELLO,nonce,0,null);m.replyTo=inbound;try{remote.send(m);}catch(RemoteException e){died(epoch,exact);}
            }
            @Override public void onServiceDisconnected(ComponentName name){if(connection==this&&epoch==bindEpoch&&binder!=null&&!binder.isBinderAlive())died(epoch,binder);}
            @Override public void onBindingDied(ComponentName name){if(connection==this&&epoch==bindEpoch&&binder!=null&&!binder.isBinderAlive())died(epoch,binder);}
            @Override public void onNullBinding(ComponentName name){if(connection==this&&epoch==bindEpoch)bindingFailed("Playback worker unavailable");}
        };
        connection=c;
        try{if(!context.bindService(new Intent(context,PlaybackWorkerService.class),c,Context.BIND_AUTO_CREATE)){bindingFailed("Cannot bind playback worker");return;}}
        catch(RuntimeException e){bindingFailed("Cannot bind playback worker");return;}
        handler.postDelayed(()->{if(epoch==bindEpoch&&!connected&&current==null&&pending!=null)bindingFailed("Playback worker connection timeout");},10000);
    }
    private void bindingFailed(String reason){
        Request p=pending;pending=null;unbind();if(p!=null){p.listener.disconnected(reason);p.listener.retired(true,true);}
    }
    private void startPending(){
        if(pending==null||current!=null||!connected||closing||terminating||failedClosed)return;
        Request p=pending;pending=null;
        if(p.surface==null||!p.surface.isValid()){p.listener.disconnected("Video surface unavailable");p.listener.retired(true,true);maybeUnbind();return;}
        current=p;Bundle b=new Bundle();b.putParcelable("surface",p.surface);b.putString("uri",p.uri);b.putString("sample",p.sample);b.putFloat("gain",p.gain);send(PlaybackProtocol.OPEN,p.id,b);
    }
    private void send(int what,long id,Bundle b){
        if(remote==null)return;
        try{remote.send(PlaybackProtocol.message(what,nonce,id,b));}catch(RemoteException e){if(binder!=null&&!binder.isBinderAlive())died(bindEpoch,binder);}
    }
    private boolean received(Message m){
        if(m.sendingUid!=android.os.Process.myUid())return true;
        Bundle b=m.getData();if(b.getLong(PlaybackProtocol.NONCE)!=nonce||remote==null)return true;
        long id=b.getLong(PlaybackProtocol.SESSION);
        if(m.what==PlaybackProtocol.READY){
            String wanted=context.getPackageName()+":playback";
            int pid=b.getInt("pid");if(!wanted.equals(b.getString("process"))||pid<=0||pid==android.os.Process.myPid()){bindingFailed("Unexpected worker identity");return true;}
            workerPid=pid;connected=true;startPending();maybeUnbind();return true;
        }
        if(current==null||current.id!=id)return true;
        if(m.what==PlaybackProtocol.CLOSED){
            if(!closing)return true;Request old=current;current=null;closing=false;terminating=false;failedClosed=false;
            old.listener.retired(true,true);startPending();maybeUnbind();return true;
        }
        if(m.what==PlaybackProtocol.CLOSE_FAILED){if(closing)terminate(current);return true;}
        if(!closing)current.listener.event(m.what,b);return true;
    }
    private void beginClose(Request r){
        if(current!=r||closing)return;closing=true;
        send(PlaybackProtocol.CLOSE,r.id,null);
        handler.postDelayed(()->{if(current==r&&closing&&!terminating)terminate(r);},CLOSE_MS);
    }
    private void terminate(Request r){
        if(current!=r||terminating||failedClosed)return;
        if(restartCount()>=3){failClosed("Playback worker restart limit · reopen app");return;}
        if(binder==null||!binder.isBinderAlive()){if(binder!=null)died(bindEpoch,binder);return;}
        terminating=true;restarts.addLast(SystemClock.elapsedRealtime());
        send(PlaybackProtocol.TERMINATE,r.id,null);
        handler.postDelayed(()->{if(current==r&&terminating){if(binder!=null&&!binder.isBinderAlive())died(bindEpoch,binder);else failClosed("Playback worker did not stop · reopen app");}},DEATH_MS);
    }
    private void failClosed(String reason){
        failedClosed=true;Request old=current,p=pending;pending=null;
        if(old!=null){old.listener.retired(false,false);}
        if(p!=null){p.listener.disconnected(reason);p.listener.retired(false,false);}
        // Keep existing binding until actual death/close; do not open another process on an unconfirmed stop.
    }
    private void died(long epoch,IBinder exact){
        if(epoch!=bindEpoch||binder!=exact)return;
        Request old=current;boolean planned=closing||terminating,counted=terminating;current=null;closing=false;terminating=false;
        unbind();failedClosed=false;
        // Unexpected process death counts against the same rolling budget. A crashing
        // worker must not produce an unlimited rapid bind/death loop before first frame.
        boolean exhausted=!counted&&restartCount()>=3;
        if(!counted&&!exhausted)restarts.addLast(SystemClock.elapsedRealtime());
        if(exhausted){
            failedClosed=true;Request p=pending;pending=null;
            if(old!=null){old.listener.retired(true,false);if(!planned)old.listener.disconnected("Playback worker restart limit · reopen app");}
            if(p!=null){p.listener.disconnected("Playback worker restart limit · reopen app");p.listener.retired(false,false);}
            return;
        }
        if(old!=null){old.listener.retired(true,false);if(!planned)old.listener.disconnected("Playback worker exited");}
        if(pending!=null)ensureBound();
    }
    private void maybeUnbind(){if(current==null&&pending==null&&connection!=null&&!failedClosed)unbind();}
    private void unbind(){
        ServiceConnection c=connection;connection=null;connected=false;workerPid=0;nonce=0;remote=null;
        if(binder!=null&&death!=null)try{binder.unlinkToDeath(death,0);}catch(Exception ignored){}
        binder=null;death=null;bindEpoch++;
        if(c!=null)try{context.unbindService(c);}catch(Exception ignored){}
    }
}
