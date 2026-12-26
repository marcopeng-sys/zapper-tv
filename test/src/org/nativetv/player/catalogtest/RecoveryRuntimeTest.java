package org.nativetv.player.catalogtest;
import android.app.*;
import android.os.*;
import android.view.KeyEvent;
import android.widget.TextView;
import org.nativetv.player.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
public final class RecoveryRuntimeTest extends CatalogRuntimeTest {
    boolean waitFor(java.util.function.BooleanSupplier f,long ms){long end=SystemClock.uptimeMillis()+ms;while(SystemClock.uptimeMillis()<end){if(f.getAsBoolean())return true;SystemClock.sleep(100);}return f.getAsBoolean();}
    Object invokeResult(Object obj,String name){AtomicReference<Object> out=new AtomicReference<>();runOnMainSync(()->{try{java.lang.reflect.Method m=obj.getClass().getDeclaredMethod(name);m.setAccessible(true);out.set(m.invoke(obj));}catch(Exception e){throw new RuntimeException(e);}});return out.get();}
    int pid(Object worker){return(Integer)invokeResult(worker,"pid");}
    int count(Object worker){return(Integer)invokeResult(worker,"sessionCount");}
    int restarts(Object worker){return(Integer)invokeResult(worker,"restartCount");}
    @Override public void onStart(){
        Bundle done=new Bundle();Activity a=null;
        try{
            a=launch();final Activity app=a;
            java.security.MessageDigest d=java.security.MessageDigest.getInstance("SHA-256");try(java.io.InputStream in=new java.io.FileInputStream(a.getApplicationInfo().sourceDir)){byte[] b=new byte[8192];int n;while((n=in.read(b))>=0)if(n>0)d.update(b,0,n);}StringBuilder hex=new StringBuilder();for(byte b:d.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
            check(hex.toString().equals("EXPECTED_APK_SHA256"),"exact installed public RC 2 "+hex);
            final int uiPid=android.os.Process.myPid();Object worker=field(a,"worker");check(count(worker)==0&&pid(worker)==0,"fresh UI has no worker or autoplay");
            Playlist.Entry blocked=new Playlist.Entry("Synthetic blocked provider","content://org.nativetv.player.catalogtest.slow/worker-block",false,"blocked","Fixture");
            Playlist.Entry local=new Playlist.Entry("Synthetic silent fallback","content://org.nativetv.player.catalogtest.slow/edge4x3",false,"local","Fixture");
            Playlist.Entry local2=new Playlist.Entry("Synthetic silent captions","content://org.nativetv.player.catalogtest.slow/caption-fixture",false,"local2","Fixture");
            List<Playlist.Entry> entries=new ArrayList<>();entries.add(blocked);entries.add(local);entries.add(local2);
            invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},entries,"Synthetic worker channels");
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);check(waitFor(()->pid(worker)>0&&count(worker)==1,12000),"worker process bound with one native session");
            int before=pid(worker);check(before!=uiPid,"verified worker PID differs from UI PID");
            Object old=uiField(a,"activeJob");SystemClock.sleep(1500);
            // The worker native thread is actually held in exported synthetic provider setup for 35s.
            // Its main Messenger remains available to handle authenticated CLOSE / TERMINATE.
            long t=SystemClock.elapsedRealtime();
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            check(waitFor(()->restarts(worker)>=1,9000),"unacknowledged native close triggers bounded worker self-termination");
            check(waitFor(()->pid(worker)>0&&pid(worker)!=before,15000),"confirmed Binder death then distinct new worker PID");
            waitRendered(a);check(android.os.Process.myPid()==uiPid,"UI process survived worker restart");
            check(((Playlist.Entry)uiField(a,"current")).identity().equals(local.identity())&&count(worker)==1,"latest requested local item rendered with only one session");
            check((Boolean)field(old,"releaseSucceeded")&&!(Boolean)field(old,"nativeReleased"),"retirement classified as confirmed worker exit, not vendor native release");
            check(SystemClock.elapsedRealtime()-t<25000,"recovery/switch completes inside bounded restart window");
            Object playing=uiField(a,"player");sendKeyDownUpSync(KeyEvent.KEYCODE_0);check(waitFor(()->((Float)field(playing,"appliedVolume"))==0f,5000),"remote native mute ack via IPC");
            check((Boolean)uiField(a,"appMuted"),"UI mute preference retained");
            int healthyPid=pid(worker);int attempts=restarts(worker);
            sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitRendered(a);
            check(((Playlist.Entry)uiField(a,"current")).identity().equals(local2.identity())&&count(worker)==1,"normal remote switch serializes native close/open");
            check(restarts(worker)==attempts&&pid(worker)==healthyPid,"ordinary native close did not restart worker process");
            Object captionJob=uiField(a,"activeJob");check(waitFor(()->!((List)field(captionJob,"captionTracks")).isEmpty(),8000),"actual native publisher-like synthetic tracks cross IPC");
            check(waitFor(()->((Float)field(captionJob,"appliedVolume"))==0f,5000),"mute inherited by next isolated worker session");
            // Explicit pause while next blocked source is preparing must close/kill without new autoplay.
            invoke(a,"selectEntry",new Class<?>[]{Playlist.Entry.class,int.class},blocked,0);
            check(waitFor(()->count(worker)==1&&uiField(app,"player")==null,9000),"new blocked preparation pending");SystemClock.sleep(1000);
            sendKeyDownUpSync(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            check(waitFor(()->count(worker)==0&&pid(worker)==0,15000),"physical pause cancels blocked worker with no new session");
            int pausedStarts=(Integer)uiField(a,"starts");SystemClock.sleep(3000);
            check(uiField(a,"activeJob")==null&&(Integer)uiField(a,"starts")==pausedStarts,"explicit pause prevents unexpected autoplay");
            check(restarts(worker)<=3,"rolling worker restart cap respected");
            final Activity first=a;runOnMainSync(first::finish);waitForIdleSync();
            a=launch();check(field(a,"worker")==worker,"new Activity shares process-wide one-session client");
            check(android.os.Process.myPid()==uiPid,"main process still same after reopen");
            check(true,"TV_ISOLATED_WORKER_PASS");done.putString("stream","TV_ISOLATED_WORKER_ALL_PASS\n");finish(Activity.RESULT_OK,done);
        }catch(Throwable t){android.util.Log.e("RecoveryRuntimeTest","Failed",t);done.putString("stream","FAIL "+t+"\n");finish(Activity.RESULT_CANCELED,done);}
    }
}
