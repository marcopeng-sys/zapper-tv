package org.nativetv.player.catalogtest;
import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import org.nativetv.player.*;
import java.io.*;
import java.util.*;
/** Exact signed release branding and essential user-facing entry points. */
public final class ReleaseSmokeTest extends CatalogRuntimeTest {
 @Override public void onStart(){
  Bundle done=new Bundle();Activity a=null;
  try{
   a=launch();
   java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
   try(InputStream in=new FileInputStream(a.getApplicationInfo().sourceDir)){
    byte[] bytes=new byte[8192];int n;while((n=in.read(bytes))>=0)if(n>0)digest.update(bytes,0,n);
   }
   StringBuilder hex=new StringBuilder();for(byte b:digest.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
   check(hex.toString().equals("EXPECTED_APK_SHA256"),"installed signed RC SHA256 "+hex);
   check("Zapper TV".contentEquals(a.getApplicationInfo().loadLabel(a.getPackageManager())),"Android app label Zapper TV");
   check("Zapper TV".contentEquals(((TextView)((android.widget.LinearLayout)uiField(a,"panel")).getChildAt(0)).getText()),"visible TV directory title Zapper TV");
   check(rows(a).size()==1&&rows(a).get(0).sample&&uiField(a,"activeJob")==null,"fresh launch local demo only, no autoplay");
   shot(a,"zapper-first-launch.png");
   sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);waitRendered(a);
   check(((Playlist.Entry)uiField(a,"current")).sample,"actual physical OK renders only silent local sample");
   shot(a,"zapper-local-demo.png");
   Object p=uiField(a,"player");
   sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitForIdleSync();
   check((Boolean)uiField(a,"hidden")&&uiField(a,"player")==p,"physical Back fullscreen preserves playback");
   sendKeyDownUpSync(KeyEvent.KEYCODE_0);
   for(int i=0;i<60&&!((TextView)uiField(a,"muteOsd")).getText().toString().contains("MUTED");i++)SystemClock.sleep(100);
   waitForIdleSync();
   TextView osd=(TextView)uiField(a,"muteOsd");
   check(osd.getVisibility()==View.VISIBLE&&osd.getText().toString().contains("MUTED"),"persistent mute OSD from remote 0");
   shot(a,"zapper-mute-osd.png");
   SystemClock.sleep(300);sendKeyDownUpSync(KeyEvent.KEYCODE_0);waitForIdleSync();SystemClock.sleep(2700);waitForIdleSync();
   check(osd.getVisibility()==View.GONE&&uiField(a,"player")==p,"unmute OSD disappears, same player");
   sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();
   check(!(Boolean)uiField(a,"hidden")&&uiField(a,"player")==p,"remote Down opens list without stopping video");
   CatalogStore c=new CatalogStore(a);File f=c.externalFile();
   write(f,"#EXTM3U\n#EXTINF:-1 group-title=\"News\",Fixture A\nhttps://example.invalid/a.m3u8\n#EXTINF:-1,Fixture B\nhttps://example.invalid/b.m3u8\n");
   refresh(a);check(rows(a).size()==2&&uiField(a,"player")==p&&c.lastGood().size()==2,"physical Menu refresh updates catalog without media playback");
   write(f,"#EXTM3U\nhttp://example.invalid/bad\n");refresh(a);
   check(rows(a).size()==2&&c.lastGood().size()==2&&uiField(a,"player")==p,"invalid catalog preserves last-good and current playback");
   sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN);waitForIdleSync();check(((Integer)uiField(a,"browseIndex"))==1&&uiField(a,"player")==p,"physical DPAD browse does not start another stream");
   check(true,"ZAPPER_RELEASE_SMOKE_PASS");
   done.putString("stream","ZAPPER_RELEASE_SMOKE_ALL_PASS\n");finish(Activity.RESULT_OK,done);
  }catch(Throwable t){
   android.util.Log.e("ReleaseSmokeTest","Failed",t);done.putString("stream","FAIL "+t+"\n");finish(Activity.RESULT_CANCELED,done);
  }
 }
}
