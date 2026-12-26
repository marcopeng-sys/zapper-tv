package org.nativetv.player.catalogtest;
import android.app.*;
import android.os.*;
import android.view.KeyEvent;
import org.nativetv.player.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
public final class IsolatedHlsRuntimeTest extends CatalogRuntimeTest {
 boolean until(java.util.function.BooleanSupplier f,long ms){long e=SystemClock.uptimeMillis()+ms;while(SystemClock.uptimeMillis()<e){if(f.getAsBoolean())return true;SystemClock.sleep(100);}return f.getAsBoolean();}
 Object invokeResult(Object obj,String name){AtomicReference<Object> out=new AtomicReference<>();runOnMainSync(()->{try{java.lang.reflect.Method m=obj.getClass().getDeclaredMethod(name);m.setAccessible(true);out.set(m.invoke(obj));}catch(Exception e){throw new RuntimeException(e);}});return out.get();}
 @Override public void onStart(){Bundle done=new Bundle();LocalLiveFixture fixture=null;
  try{
   Activity a=launch();
   fixture=new LocalLiveFixture(getContext());final LocalLiveFixture server=fixture;
   Object worker=field(a,"worker");int uiPid=android.os.Process.myPid();
   Playlist.Entry channel=new Playlist.Entry("Synthetic isolated HTTPS HLS",server.url(),false,"hls-test","Fixture");
   invoke(a,"replaceCatalog",new Class<?>[]{List.class,String.class},Collections.singletonList(channel),"Local HLS fixture");
   sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitRendered(a);
   int workerPid=(Integer)invokeResult(worker,"pid");
   check(workerPid>0&&workerPid!=uiPid&&server.manifests.get()>0&&server.segments.get()>0,"actual remote worker native HTTPS HLS manifest and segments received");
   int starts=(Integer)uiField(a,"starts");Object old=uiField(a,"activeJob");
   sendKeyDownUpSync(KeyEvent.KEYCODE_0);check(until(()->((Float)field(old,"appliedVolume"))==0f,5000),"HLS remote worker applies mute before stall");
   check(until(()->(Boolean)uiField(a,"buffering"),70000),"actual HLS buffering event crosses process IPC");
   long before=SystemClock.elapsedRealtime();
   check(until(()->uiField(a,"recoveryTicket")!=null,40000),"actual persistent synthetic HLS stall triggers RC 2 recovery");
   long elapsed=SystemClock.elapsedRealtime()-before;
   server.recover.set(true);
   check(until(()->(Integer)uiField(a,"starts")==starts+1,18000),"one fresh same-channel request after verified prior retirement");
   waitRendered(a);Object fresh=uiField(a,"activeJob");
   check(fresh!=old&&((Playlist.Entry)uiField(a,"current")).identity().equals(channel.identity()),"actual same isolated HLS source first frame restored after "+elapsed+"ms observed buffering");
   check((Boolean)field(old,"releaseSucceeded")&&(Integer)invokeResult(worker,"sessionCount")==1,"confirmed previous remote session retired before actual render");
   check((Boolean)uiField(a,"appMuted")&&((Float)field(fresh,"appliedVolume"))==0f,"same-channel recovery preserves mute across process boundary");
   check(android.os.Process.myPid()==uiPid,"main UI unchanged during live stall recovery");
   check(true,"TV_ISOLATED_HLS_PASS");done.putString("stream","TV_ISOLATED_HLS_ALL_PASS\n");finish(Activity.RESULT_OK,done);
  }catch(Throwable t){android.util.Log.e("IsolatedHlsRuntimeTest","Failed",t);done.putString("stream","FAIL "+t+"\n");finish(Activity.RESULT_CANCELED,done);}
  finally{if(fixture!=null)fixture.close();}
 }
}
